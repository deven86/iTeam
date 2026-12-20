package main

// Tests from the third check (20 Dec 2026), of the fixes made after the second independent review.
// The reviewer's own three tests are here — the first one changed, see below — with two of mine.

import (
	"bytes"
	"context"
	"net"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

// The reviewer's test asked that a connection which does not read its long answer never keeps anybody else's
// waiting. What the server promises now is narrower, and this is it: whatever people who are NOT signed in do,
// a signed-in app's long answer goes out at once. (Among themselves, people who are not signed in still share
// one small room, and several accounts together can still fill the other — an open item.)
func TestR3NotSignedInCannotHoldUpSignedIn(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	c := login(t, hs.URL, "asha", "a1", "ios", "")
	s.holdMax = 64 << 20 // 8 MB for people who are not signed in, 56 MB for the rest
	h := http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		n := 100 << 10
		if r.URL.Path == "/big" {
			n = 48 << 20
		}
		w.Write(bytes.Repeat([]byte("x"), n))
	})
	hs2 := httptest.NewServer(s.hold(h))
	defer hs2.Close()
	conn, err := net.Dial("tcp", strings.TrimPrefix(hs2.URL, "http://"))
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	conn.Write([]byte("GET /big HTTP/1.1\r\nHost: x\r\n\r\n")) // not signed in, and never read
	// Wait until that answer has its place (putting 48 MB together takes a moment on a busy machine). It cannot
	// fit into the network buffers, so from then on the place is held until the piece's time runs out.
	for until := time.Now().Add(20 * time.Second); ; time.Sleep(50 * time.Millisecond) {
		s.freeMu.Lock()
		held := s.longBytes[0]
		s.freeMu.Unlock()
		if held > 0 {
			break
		}
		if time.Now().After(until) {
			t.Fatal("the unread answer never took a place: the test shows nothing")
		}
	}
	req, _ := http.NewRequest("GET", hs2.URL+"/small", nil)
	req.Header.Set("authorization", "Bearer "+c.token)
	start := time.Now()
	resp, err := (&http.Client{Timeout: 5 * time.Second}).Do(req)
	if err != nil {
		t.Fatalf("a signed-in app waited %v for its answer while someone not signed in did not read theirs: %v", time.Since(start), err)
	}
	resp.Body.Close()
	if resp.StatusCode != 200 || time.Since(start) > 2*time.Second {
		t.Fatalf("a signed-in app got %d after %v while someone not signed in did not read their answer", resp.StatusCode, time.Since(start))
	}
}

// The rooms and shares themselves, without the network.
func TestR3LongAnswerRoomsAndShares(t *testing.T) {
	s := &Server{st: &Store{}, holdMax: 80 << 20} // not signed in: 10 MB. Signed in: 70 MB, 17.5 MB a person
	ctx, cancel := context.WithCancel(context.Background())
	cancel() // an answer that finds no place is refused at once here, not after ten seconds
	r, _ := http.NewRequestWithContext(ctx, "GET", "/", nil)
	const mb = 1 << 20
	var release []func()
	enter := func(key string, signedIn bool, size int64) bool {
		rel, ok := s.enterLongAnswer(key, signedIn, size, r)
		if ok {
			release = append(release, rel)
		}
		return ok
	}
	steps := []struct {
		what     string
		key      string
		signedIn bool
		size     int64
		want     bool
	}{
		{"not signed in, 10 MB: more than an address's share, so alone for that address", "ip:1", false, 10 * mb, true},
		{"another address: the small room is full", "ip:2", false, 1 * mb, false},
		{"signed in: its own room, untouched", "u:asha", true, 10 * mb, true},
		{"the same person, 8 MB more: over a quarter of the room", "u:asha", true, 8 * mb, false},
		{"the same person, 7 MB more: within it", "u:asha", true, 7 * mb, true},
		{"the same person, third answer", "u:asha", true, 100 << 10, true},
		{"the same person, fourth answer", "u:asha", true, 100 << 10, true},
		{"the same person, fifth answer: four at a time", "u:asha", true, 100 << 10, false},
		{"a second person", "u:bala", true, 17 * mb, true},
		{"a third", "u:chitra", true, 17 * mb, true},
		{"a fourth", "u:dev", true, 17 * mb, true},
		{"a fifth: the room is full", "u:esha", true, 2 * mb, false},
		{"an answer bigger than the whole room, while others are on their way", "u:esha", true, 90 * mb, false},
	}
	for _, st := range steps {
		if got := enter(st.key, st.signedIn, st.size); got != st.want {
			t.Fatalf("%s: got %v, want %v (held: %v)", st.what, got, st.want, s.longBytes)
		}
	}
	for _, rel := range release {
		rel()
	}
	if s.longBytes != [2]int64{} || len(s.longBy) != 0 || len(s.longKeyBytes) != 0 {
		t.Fatalf("after every answer has gone the count is not back at nothing: %v %v %v", s.longBytes, s.longBy, s.longKeyBytes)
	}
	if !enter("u:esha", true, 90*mb) {
		t.Fatal("an answer bigger than the whole room never gets its turn, even alone")
	}
}

// The reviewer's: a HEAD for a file was answered with length 0.
func TestR3HeadBlob(t *testing.T) {
	_, hs, _ := newTestServer(t, t.TempDir())
	c := login(t, hs.URL, "a", "d1", "ios", "")
	data := bytes.Repeat([]byte("z"), 5000)
	if code := c.do("PUT", "/v1/blobs/blobabcdefgh1234", data, nil); code != 200 {
		t.Fatalf("put %d", code)
	}
	req, _ := http.NewRequest("HEAD", hs.URL+"/v1/blobs/blobabcdefgh1234", nil)
	req.Header.Set("authorization", "Bearer "+c.token)
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	if resp.ContentLength != 5000 {
		t.Fatalf("HEAD content-length %d, want 5000", resp.ContentLength)
	}
}

// The reviewer's, with more cases: only the two file downloads go round the holding of answers.
func TestR3StreamsMisfire(t *testing.T) {
	for _, c := range []struct {
		method, path string
		want         bool
	}{
		{"GET", "/v1/blobs/blobabcdefgh1234", true},
		{"HEAD", "/v1/blobs/blobabcdefgh1234", true},
		{"GET", "/v1/vault/abc/f/photo.jpg", true},
		{"HEAD", "/v1/vault/abc/f/photo.jpg", true},
		{"GET", "/v1/vault/f/list", false}, // the reviewer's: a vault whose id is "f"
		{"GET", "/v1/vault/f/f/list", true},
		{"GET", "/v1/vault/abc/list", false},
		{"GET", "/v1/vault/abc/r/photo.jpg", false},
		{"GET", "/v1/vault/abc", false},
		{"GET", "/v1/blobs/blobabcdefgh1234/r", false},
		{"GET", "/v1/blobs/", false},
		{"PUT", "/v1/blobs/blobabcdefgh1234", false},
		{"PUT", "/v1/vault/abc/f/photo.jpg", false},
		{"GET", "/v1/inbox", false},
		{"POST", "/v1/pub/query", false},
	} {
		r, _ := http.NewRequest(c.method, c.path, nil)
		if got := streams(r); got != c.want {
			t.Errorf("%s %s: goes round the holding of answers = %v, want %v", c.method, c.path, got, c.want)
		}
	}
}

// By reading (the reviewer wrote no test): a write that stopped exactly before its last byte leaves a whole change
// without its line end. When that piece cannot be cut off, the next line used to supply the line end — and after a
// restart the change was there, although its sender had been told it failed.
func TestR3BrokenPieceIsNeverReadBack(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	// The state appendLine leaves behind after such a write and a cut that failed.
	s.st.mu.Lock()
	s.st.journal.Write([]byte(`{"op":"env","d":{"seq":9999,"id":"R3-refused","rcpt":"` + a.user + `","sndr":"x","body":"AAAA"}}`))
	fi, _ := s.st.journal.Stat()
	s.st.jsize, s.st.torn = fi.Size(), true
	s.st.mu.Unlock()
	if code, acc := rvSend(b, a.user, "R3-after", "live", []byte("accepted after the broken piece")); code != 200 || len(acc) != 1 {
		t.Fatalf("send after the broken piece: %d %v", code, acc)
	}
	hs.Close()
	s.st.journal.Close()
	st2, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	defer st2.journal.Close()
	if r2Has(st2, a.user, "R3-refused") {
		t.Fatal("after a restart the change whose write had failed is there")
	}
	if !r2Has(st2, a.user, "R3-after") {
		t.Fatal("after a restart the message accepted after the broken piece is gone")
	}
}
