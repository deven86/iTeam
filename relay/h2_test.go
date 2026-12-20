package main

// The live server speaks HTTP/2 to the apps (TLS on port 443); every other test in this folder speaks HTTP/1.1.
// The third check said so under "what I could not check". These two run the same server over HTTP/2: an ordinary
// conversation from end to end, and the case the holding of answers exists for — an answer nobody reads.

import (
	"bytes"
	"fmt"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

// h2 starts the handler behind TLS with HTTP/2 and makes the test helpers (client.do, login, rvSend) use it.
func h2(t *testing.T, h http.Handler) *httptest.Server {
	hs := httptest.NewUnstartedServer(h)
	hs.EnableHTTP2 = true
	hs.StartTLS()
	old := http.DefaultClient
	http.DefaultClient = hs.Client()
	t.Cleanup(func() { hs.Close(); http.DefaultClient = old })
	return hs
}

type h2Inbox struct {
	Envelopes []struct {
		Seq  int64  `json:"seq"`
		ID   string `json:"id"`
		Body []byte `json:"body"`
	} `json:"envelopes"`
	More bool `json:"more"`
}

func TestAuditOverHTTP2(t *testing.T) {
	s, plain, _ := newTestServer(t, t.TempDir())
	plain.Close()
	hs := h2(t, s.Routes())
	// It really is HTTP/2.
	resp, err := http.DefaultClient.Get(hs.URL + "/healthz")
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.ProtoMajor != 2 {
		t.Fatalf("the test server answered with %s, not HTTP/2", resp.Proto)
	}
	a := login(t, hs.URL, "asha", "a1", "ios", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")

	// 1. A short message, there and acknowledged.
	if code, acc := rvSend(b, a.user, "H2-short", "live", []byte("hello over HTTP/2")); code != 200 || len(acc) != 1 {
		t.Fatalf("short send: %d %v", code, acc)
	}
	var in h2Inbox
	if code := a.do("GET", "/v1/inbox?after=0", nil, &in); code != 200 || len(in.Envelopes) != 1 || string(in.Envelopes[0].Body) != "hello over HTTP/2" {
		t.Fatalf("short fetch: %d %+v", code, in)
	}
	last := in.Envelopes[0].Seq
	if code := a.do("POST", "/v1/ack", map[string]any{"upTo": last}, nil); code != 200 {
		t.Fatalf("ack: %d", code)
	}

	// 2. A long answer (several pieces of 64 KB, a place in the room): six messages of 50 KB in one fetch.
	for k := 0; k < 6; k++ {
		id := fmt.Sprintf("H2-long-%d", k)
		if code, acc := rvSend(b, a.user, id, "live", rvBody(id, 50<<10)); code != 200 || len(acc) != 1 {
			t.Fatalf("send %s: %d %v", id, code, acc)
		}
	}
	in = h2Inbox{}
	if code := a.do("GET", fmt.Sprintf("/v1/inbox?after=%d", last), nil, &in); code != 200 || len(in.Envelopes) != 6 {
		t.Fatalf("long fetch: %d, %d messages", code, len(in.Envelopes))
	}
	for _, e := range in.Envelopes {
		if !bytes.Equal(e.Body, rvBody(e.ID, 50<<10)) {
			t.Fatalf("%s came back with a different body (%d bytes)", e.ID, len(e.Body))
		}
		last = e.Seq
	}
	a.do("POST", "/v1/ack", map[string]any{"upTo": last}, nil)

	// 3. A large send (over 1 MB: the patient reader, with its reading deadlines) and its fetch.
	envs := []map[string]any{}
	for k := 0; k < 3; k++ {
		id := fmt.Sprintf("H2-big-%d", k)
		envs = append(envs, map[string]any{"id": id, "rcpt": a.user, "conv": "c", "kind": 2, "lane": "live", "body": rvBody(id, 395<<10)})
	}
	var sr struct {
		Accepted []string `json:"accepted"`
	}
	if code := b.do("POST", "/v1/send", map[string]any{"envelopes": envs}, &sr); code != 200 || len(sr.Accepted) != 3 {
		t.Fatalf("large send: %d %v", code, sr.Accepted)
	}
	in = h2Inbox{}
	if code := a.do("GET", fmt.Sprintf("/v1/inbox?after=%d", last), nil, &in); code != 200 || len(in.Envelopes) != 3 {
		t.Fatalf("fetch after the large send: %d, %d messages", code, len(in.Envelopes))
	}
	for _, e := range in.Envelopes {
		if !bytes.Equal(e.Body, rvBody(e.ID, 395<<10)) {
			t.Fatalf("%s came back with a different body (%d bytes)", e.ID, len(e.Body))
		}
		last = e.Seq
	}
	a.do("POST", "/v1/ack", map[string]any{"upTo": last}, nil)

	// 4. A file: up, down whole, and its length asked for with HEAD.
	file := rvBody("H2-file", 300<<10)
	if code := b.do("PUT", "/v1/blobs/blobh2abcdefgh12", file, nil); code != 200 {
		t.Fatalf("file up: %d", code)
	}
	var back []byte
	if code := a.do("GET", "/v1/blobs/blobh2abcdefgh12", nil, &back); code != 200 || !bytes.Equal(back, file) {
		t.Fatalf("file down: %d, %d bytes of %d", code, len(back), len(file))
	}
	req, _ := http.NewRequest("HEAD", hs.URL+"/v1/blobs/blobh2abcdefgh12", nil)
	req.Header.Set("authorization", "Bearer "+a.token)
	if resp, err := http.DefaultClient.Do(req); err != nil || resp.ContentLength != int64(len(file)) {
		t.Fatalf("HEAD for the file: %v, length %d", err, resp.ContentLength)
	}

	// 5. Waiting for a message: the answer comes when the message does, not when the wait runs out.
	got := make(chan h2Inbox, 1)
	t0 := time.Now()
	go func() {
		var w h2Inbox
		a.do("GET", fmt.Sprintf("/v1/inbox?after=%d&wait=20", last), nil, &w)
		got <- w
	}()
	time.Sleep(300 * time.Millisecond)
	if code, acc := rvSend(b, a.user, "H2-woken", "live", []byte("wake up")); code != 200 || len(acc) != 1 {
		t.Fatalf("send to the waiting device: %d %v", code, acc)
	}
	select {
	case w := <-got:
		if len(w.Envelopes) != 1 || w.Envelopes[0].ID != "H2-woken" || time.Since(t0) > 5*time.Second {
			t.Fatalf("the waiting device got %+v after %v", w.Envelopes, time.Since(t0))
		}
	case <-time.After(10 * time.Second):
		t.Fatal("the waiting device was not woken by the message")
	}
}

// An answer nobody reads, over HTTP/2: it gives its place back when its piece is not taken in time, and the same
// connection goes on working for everything else (over HTTP/1.1 the whole connection ends; here only that request).
func TestAuditUnreadLongAnswerOverHTTP2(t *testing.T) {
	old := holdStepTime
	holdStepTime = time.Second
	t.Cleanup(func() { holdStepTime = old })
	s := &Server{st: &Store{}, holdMax: 512 << 20}
	hs := h2(t, s.hold(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		n := 100 << 10
		if r.URL.Path == "/big" {
			n = 48 << 20 // more than the 4 MB an HTTP/2 client takes in without anybody reading
		}
		w.Write(bytes.Repeat([]byte("x"), n))
	})))
	resp, err := http.DefaultClient.Get(hs.URL + "/big")
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close() // never read
	if resp.ProtoMajor != 2 {
		t.Fatalf("answered with %s, not HTTP/2", resp.Proto)
	}
	time.Sleep(300 * time.Millisecond)
	s.freeMu.Lock()
	held := s.longBytes[0]
	s.freeMu.Unlock()
	if held == 0 {
		t.Fatal("the unread answer holds no place: the test shows nothing")
	}
	// Another request on the same connection is answered meanwhile…
	t0 := time.Now()
	r2, err := http.DefaultClient.Get(hs.URL + "/small")
	if err != nil || r2.StatusCode != 200 || time.Since(t0) > 2*time.Second {
		t.Fatalf("a second request beside the unread answer: %v after %v", err, time.Since(t0))
	}
	r2.Body.Close()
	// …and the unread one gives its place back by itself.
	for until := time.Now().Add(8 * time.Second); ; {
		s.freeMu.Lock()
		held = s.longBytes[0]
		s.freeMu.Unlock()
		if held == 0 {
			break
		}
		if time.Now().After(until) {
			t.Fatalf("an answer nobody reads still holds %d bytes eight seconds after its piece was due within one", held)
		}
		time.Sleep(100 * time.Millisecond)
	}
	// The connection is still good.
	r3, err := http.DefaultClient.Get(hs.URL + "/small")
	if err != nil || r3.StatusCode != 200 {
		t.Fatalf("after the unread answer was given up: %v", err)
	}
	r3.Body.Close()
}
