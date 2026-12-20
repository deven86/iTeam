package main

// Second-round independent review (20 Dec 2026) of commit 86b81b7. As in review_test.go: every test states a property
// the server should have, and a FAILING test is a finding. Nothing here talks to anything but 127.0.0.1.
//
// Slow tests (over a minute) run only with REVIEW2_SLOW=1.

import (
	"bytes"
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"testing"
	"time"
)

// r2Has: is an envelope with this id waiting for this user in the store?
func r2Has(st *Store, user, id string) bool {
	for _, e := range st.inbox[user] {
		if e.ID == id {
			return true
		}
	}
	return false
}

// ---------- A1. a truncation that fails must not cost a later, accepted line ----------

// appendLine cuts a half-written piece off the journal. When that cut fails it marks the journal "torn" and starts
// the next line on a line of its own — but it does not count the piece that stayed in the file. From then on jsize is
// shorter than the file by the length of the piece, and the first cut that works removes that many bytes from the
// end of the file: the tail of a line that was written, flushed and answered "accepted". The line after it is glued
// to what is left, so both are gone after a restart.
//
// The cut is made to fail here with the append-only attribute (chattr +a), standing in for any error from
// ftruncate (EIO, ENOMEM, a copy-on-write disk that is full): appending still works, cutting does not.
func TestReview2FailedCutLaterRemovesAnAcceptedLine(t *testing.T) {
	dir := t.TempDir()
	jpath := filepath.Join(dir, "journal.log")
	s, hs, _ := newTestServer(t, dir)
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	if out, err := exec.Command("chattr", "+a", jpath).CombinedOutput(); err != nil {
		t.Skipf("cannot make truncation fail here (chattr +a: %v %s)", err, out)
	}
	t.Cleanup(func() { exec.Command("chattr", "-a", jpath).Run() })
	// What a write that stops part-way leaves behind (exactly as review_test.go's test 18 does it).
	s.st.mu.Lock()
	s.st.journal.Write([]byte(`{"op":"env","d":{"seq":99,"id":"HALF","rcpt":"x","body":"AAAA`))
	s.st.mu.Unlock()
	// 1: accepted while the piece cannot be cut off.
	if code, acc := rvSend(b, a.user, "R2-first", "live", []byte("accepted while the cut failed")); code != 200 || len(acc) != 1 {
		t.Fatalf("first send: %d %v", code, acc)
	}
	s.st.mu.Lock()
	fi, _ := s.st.journal.Stat()
	behind := fi.Size() - s.st.jsize
	s.st.mu.Unlock()
	// Cutting works again.
	if out, err := exec.Command("chattr", "-a", jpath).CombinedOutput(); err != nil {
		t.Fatalf("chattr -a: %v %s", err, out)
	}
	// 2: accepted after that.
	if code, acc := rvSend(b, a.user, "R2-second", "live", []byte("accepted after the cut worked again")); code != 200 || len(acc) != 1 {
		t.Fatalf("second send: %d %v", code, acc)
	}
	hs.Close()
	s.st.journal.Close() // the process stops without a final snapshot (a crash, a kill)
	st2, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	defer st2.journal.Close()
	first, second := r2Has(st2, a.user, "R2-first"), r2Has(st2, a.user, "R2-second")
	if !first || !second {
		t.Fatalf("after a restart: first accepted message there=%v, second there=%v (after the failed cut the store believed the journal was %d bytes shorter than it was; the next cut took those bytes off the end of an accepted line)", first, second, behind)
	}
}

// ---------- A2. a flush that fails must not leave the messages collectable, nor a repeat "accepted" ----------

// send() applies each message to memory as it is written and flushes once at the end. When that flush fails the
// sender is told 500 — but the messages stay in the receivers' inboxes, and the sender's retry is answered
// "accepted" from the list of known ids without any flush having worked. That is the state the first review failed:
// a message handed out, and acknowledged, that a power cut can still take back (and whose number is then reused).
//
// The journal is swapped for a pipe: writes work, fsync does not (EINVAL), standing in for any fsync error.
func TestReview2FailedFlushStillHandsOutAndAccepts(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	pr, pw, err := os.Pipe()
	if err != nil {
		t.Fatal(err)
	}
	defer pr.Close()
	s.st.mu.Lock()
	real := s.st.journal
	s.st.journal = pw
	s.st.mu.Unlock()
	defer func() {
		s.st.mu.Lock()
		s.st.journal = real
		s.st.mu.Unlock()
		pw.Close()
	}()
	code, _ := rvSend(b, a.user, "R2-noflush", "live", []byte("never known to be on the disk"))
	if code != 500 {
		t.Skipf("the flush did not fail on this system (send answered %d)", code)
	}
	var in inboxResp
	a.do("GET", "/v1/inbox?after=0&limit=10", nil, &in)
	code2, acc2 := rvSend(b, a.user, "R2-noflush", "live", []byte("never known to be on the disk"))
	s.st.mu.Lock()
	written, synced := s.st.written, s.st.synced
	s.st.mu.Unlock()
	if len(in.Envelopes) != 0 || (code2 == 200 && len(acc2) == 1) {
		t.Fatalf("after a flush that failed (lines written %d, known on disk %d): the receiver collected %d message(s); the same send again was answered %d accepted=%v",
			written, synced, len(in.Envelopes), code2, acc2)
	}
}

// ---------- C1. a phone on a slow line: its large send is cut off and answered 400 ----------

// The time allowed for a large send is one minute plus a second for every 20 KB of the stated size, counted from
// the start, however steadily the body is arriving. A 1.05 MB send gets 111 seconds, so anything under about
// 9.5 KB/s is cut off (5 MB: 316 s, 16.6 KB/s; 32 MB: 28 minutes, 19.3 KB/s) and answered 400 "bad request" — a
// permanent refusal to the apps (main had no limit: the send simply took as long as it took).
func TestReview2SlowPhoneLargeSend(t *testing.T) {
	if os.Getenv("REVIEW2_SLOW") != "1" {
		t.Skip("takes two and a half minutes: run with REVIEW2_SLOW=1")
	}
	_, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	envs := []map[string]any{}
	for k := 0; k < 2; k++ {
		id := fmt.Sprintf("R2-slow-%d", k)
		envs = append(envs, map[string]any{"id": id, "rcpt": b.user, "conv": "c", "kind": 2, "lane": "bulk", "body": rvBody(id, 395<<10)})
	}
	body, _ := json.Marshal(map[string]any{"envelopes": envs})
	if len(body) <= 1<<20 {
		t.Fatalf("body is %d bytes: not a large send", len(body))
	}
	host := strings.TrimPrefix(hs.URL, "http://")
	conn, err := net.Dial("tcp", host)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	fmt.Fprintf(conn, "POST /v1/send HTTP/1.1\r\nHost: %s\r\nAuthorization: Bearer %s\r\nContent-Type: application/json\r\nContent-Length: %d\r\nConnection: close\r\n\r\n", host, a.token, len(body))
	t0 := time.Now()
	// 8 KB every second: a steady 2G line. The whole body takes about 2 minutes 15 seconds.
	go func() {
		for off := 0; off < len(body); off += 8 << 10 {
			end := off + 8<<10
			if end > len(body) {
				end = len(body)
			}
			if _, err := conn.Write(body[off:end]); err != nil {
				return
			}
			time.Sleep(time.Second)
		}
	}()
	conn.SetReadDeadline(time.Now().Add(4 * time.Minute))
	buf := make([]byte, 4096)
	n, _ := conn.Read(buf)
	status := strings.SplitN(string(buf[:n]), "\r\n", 2)[0]
	took := time.Since(t0).Round(time.Second)
	if !strings.Contains(status, " 200 ") {
		t.Fatalf("a %d KB send arriving steadily at 8 KB/s was answered %q after %v (the allowance is 60 s + size/20 KB s from the start, whatever is arriving)", len(body)>>10, status, took)
	}
}

// ---------- C2. eight connections from four accounts keep every large send out ----------

// One account may hold two of the eight places, and a connection may take a minute plus a second for every 20 KB
// it SAYS it will send before it is dropped: 28 minutes for a stated 32 MB, with not one byte arriving. Four
// accounts therefore hold all eight places for 28 minutes at a time, and can take them again at once. Everybody
// else's large send waits 20 seconds and gets 503 — which Android and PC take as "busy" and hold their whole queue
// behind, and which the iPhone counts as one of its five tries.
func TestReview2FourAccountsHoldEveryLargeSend(t *testing.T) {
	if testing.Short() {
		t.Skip("takes 20 seconds")
	}
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	host := strings.TrimPrefix(hs.URL, "http://")
	for i := 0; i < bigSendSlots/bigSendPerUser; i++ {
		m := login(t, hs.URL, fmt.Sprintf("idle-%d", i), fmt.Sprintf("idle-dev-%d", i), "android", "")
		for k := 0; k < bigSendPerUser; k++ {
			conn, err := net.Dial("tcp", host)
			if err != nil {
				t.Fatal(err)
			}
			defer conn.Close()
			fmt.Fprintf(conn, "POST /v1/send HTTP/1.1\r\nHost: %s\r\nAuthorization: Bearer %s\r\nContent-Type: application/json\r\nContent-Length: %d\r\n\r\n", host, m.token, 32<<20)
		}
	}
	deadline := time.Now().Add(5 * time.Second)
	for len(s.bigSendGate()) < bigSendSlots {
		if time.Now().After(deadline) {
			t.Skipf("only %d of %d places were taken", len(s.bigSendGate()), bigSendSlots)
		}
		time.Sleep(10 * time.Millisecond)
	}
	envs := []map[string]any{}
	for k := 0; k < 2; k++ {
		id := fmt.Sprintf("R2-big-%d", k)
		envs = append(envs, map[string]any{"id": id, "rcpt": b.user, "conv": "c", "kind": 2, "lane": "bulk", "body": rvBody(id, 700<<10)})
	}
	t0 := time.Now()
	code := a.do("POST", "/v1/send", map[string]any{"envelopes": envs}, nil)
	if code != 200 {
		t.Errorf("eight connections from four accounts, sending nothing, kept another person's 1.9 MB send out: %d after %v; each may hold its place for %v",
			code, time.Since(t0).Round(time.Second), time.Minute+time.Duration((32<<20)/(20<<10))*time.Second)
	}
}

// ---------- C3. the room everybody shares can be filled for good by one person ----------

// One account may keep RELAY_PUB_USER_MB of public records, all accounts together RELAY_PUB_MAX_MB (eight times
// that). Rooms are kept when their maker's account is deleted, and deleting the account and signing in again gives
// a new account with a fresh allowance: one person fills the shared room in eight rounds. Nothing ever empties it
// again by itself (a Room is kept ten years, a room message for good), and from then on every public record from
// everybody — a room message, a Nearby card, a grievance, a module request — is answered 507.
func TestReview2OnePersonFillsTheSharedRoom(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	s.noLimit = true
	s.pubUserMax, s.pubMax = 64<<10, 512<<10 // the same 1:8 as the defaults (8 MB and 64 MB)
	victim := login(t, hs.URL, "victim", "v1", "android", "")
	if code, _ := rvPubSave(victim, "create", "Complaint", "", map[string]any{"user": victim.user, "text": "before"}); code != 200 {
		t.Fatalf("a grievance before: %d", code)
	}
	pad := strings.Repeat("x", 6<<10)
	rounds := 0
	for ; rounds < 40; rounds++ {
		m := login(t, hs.URL, "mallory", "m1", "android", "") // the same person every time
		saved := 0
		for i := 0; i < 20; i++ {
			code, _ := rvPubSave(m, "create", "Room", fmt.Sprintf("room-%d-%d", rounds, i), map[string]any{"name": "r", "about": pad})
			if code != 200 {
				break
			}
			saved++
		}
		m.do("DELETE", "/v1/me", nil, nil)
		if saved == 0 {
			break
		}
	}
	code, _ := rvPubSave(victim, "create", "Complaint", "", map[string]any{"user": victim.user, "text": "after"})
	s.st.mu.Lock()
	total := s.st.pubBytes
	s.st.mu.Unlock()
	if code != 200 {
		t.Fatalf("one person, deleting the account and signing in again %d times, left %d KB of rooms behind (one account's allowance is %d KB); another person's grievance is now answered %d",
			rounds, total>>10, s.pubUserQuota()>>10, code)
	}
}

// ---------- X1 (also on main): an answer written with the one lock held ----------

// pubQuery, pubSave, profiles and adminStats write their answer to the network before they let go of the store's
// lock. A client that asks for a large answer and does not read it holds the lock for as long as it likes: every
// other request — sign-in check, send, inbox, acknowledge — waits behind it. /v1/pub/query needs no sign-in.
// This is the same on main; it is here because the limits added in this change do not close it.
func TestReview2UnreadAnswerHoldsTheLock(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	s.noLimit = true
	a := login(t, hs.URL, "asha", "a1", "android", "")
	m := login(t, hs.URL, "mallory", "m1", "android", "")
	// Mallory keeps 6 MB of room messages (inside one account's 8 MB).
	pad := strings.Repeat("x", 60<<10)
	for i := 0; i < 100; i++ {
		if code, _ := rvPubSave(m, "create", "RoomMsg", fmt.Sprintf("big-%d", i), map[string]any{"room": "r1", "text": pad}); code != 200 {
			t.Fatalf("saving record %d: %d", i, code)
		}
	}
	// Anyone, not signed in, asks for them and does not read the answer.
	host := strings.TrimPrefix(hs.URL, "http://")
	d := net.Dialer{Control: func(network, address string, c syscall.RawConn) error {
		return c.Control(func(fd uintptr) { syscall.SetsockoptInt(int(fd), syscall.SOL_SOCKET, syscall.SO_RCVBUF, 4096) })
	}}
	conn, err := d.Dial("tcp", host)
	if err != nil {
		t.Fatal(err)
	}
	q := []byte(`{"recordType":"RoomMsg","limit":500}`)
	fmt.Fprintf(conn, "POST /v1/pub/query HTTP/1.1\r\nHost: %s\r\nContent-Type: application/json\r\nContent-Length: %d\r\n\r\n%s", host, len(q), q)
	time.Sleep(500 * time.Millisecond)
	// Somebody else sends an ordinary message.
	done := make(chan int, 1)
	go func() {
		body, _ := json.Marshal(map[string]any{"envelopes": []map[string]any{{"id": "R2-while-held", "rcpt": a.user, "conv": "c", "body": []byte("hi")}}})
		req, _ := http.NewRequest("POST", hs.URL+"/v1/send", bytes.NewReader(body))
		req.Header.Set("Authorization", "Bearer "+a.token)
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			done <- 0
			return
		}
		resp.Body.Close()
		done <- resp.StatusCode
	}()
	var code int
	select {
	case code = <-done:
	case <-time.After(5 * time.Second):
		code = -1
	}
	conn.Close() // lets the server go
	if code == -1 {
		<-done
		t.Fatalf("one connection that asked for a 6 MB list of room messages and did not read it stopped the whole server: an ordinary send from somebody else had no answer after 5 seconds")
	}
	if code != 200 {
		t.Fatalf("send: %d", code)
	}
}
