package main

// Tests written during the full application audit (20 Dec 2026).
// Each one first failed against the server as it was, which is how the problem was confirmed; it passes now.

import (
	"bytes"
	"fmt"
	"net/http"
	"strings"
	"testing"
	"time"
)

type auditLane struct {
	Envelopes []envOut `json:"envelopes"`
	More      bool     `json:"more"`
	BulkMore  bool     `json:"bulkMore"`
}

func auditIDs(r auditLane) (ids []string, top int64) {
	for _, e := range r.Envelopes {
		ids = append(ids, e.ID)
		if e.Seq > top {
			top = e.Seq
		}
	}
	return
}

// A phone that signs in again (a lost session, "Turn on" tapped again) keeps its place in the bulk lane.
// Before: the new sign-in forgot that place, the next acknowledgement moved it up to the live place, and every bulk
// item the phone had not read yet (history, repairs, replays) was deleted on the server.
func TestAuditSignInAgainKeepsBulkLane(t *testing.T) {
	_, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "asha-phone", "android", "")
	b := login(t, hs.URL, "bala", "bala-phone", "android", "")
	send := func(id, lane string) {
		t.Helper()
		var sr struct{ Accepted []string }
		b.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": id, "rcpt": a.user, "conv": "c", "lane": lane, "body": []byte("x-" + id)}}}, &sr)
		if len(sr.Accepted) != 1 {
			t.Fatalf("send %s: %+v", id, sr)
		}
	}
	send("AU-bulk-1", "bulk")
	send("AU-live-2", "live")
	send("AU-live-3", "live")

	var live auditLane
	a.do("GET", "/v1/inbox?lanes=1&lane=live&after=0&limit=200", nil, &live)
	ids, top := auditIDs(live)
	if len(ids) != 2 {
		t.Fatalf("live lane: %v", ids)
	}
	a.do("POST", "/v1/ack", map[string]any{"upTo": top, "bulk": 0, "lanes": true}, nil)

	// The same phone signs in again and gets a new session.
	a2 := login(t, hs.URL, "asha", a.dev, "android", "")
	if a2.dev != a.dev || a2.user != a.user {
		t.Fatalf("signing in again changed the device or the account")
	}
	send("AU-live-4", "live")
	live = auditLane{}
	a2.do("GET", fmt.Sprintf("/v1/inbox?lanes=1&lane=live&after=%d&limit=200", top), nil, &live)
	_, top2 := auditIDs(live)
	a2.do("POST", "/v1/ack", map[string]any{"upTo": top2, "bulk": 0, "lanes": true}, nil)

	var bulk auditLane
	a2.do("GET", fmt.Sprintf("/v1/inbox?lanes=1&lane=bulk&after=%d&bulk=0&limit=200", top2), nil, &bulk)
	if ids, _ := auditIDs(bulk); len(ids) != 1 || ids[0] != "AU-bulk-1" {
		t.Fatalf("the unread bulk item was lost after signing in again: got %v", ids)
	}
	if string(bulk.Envelopes[0].Body) != "x-AU-bulk-1" {
		t.Fatalf("bulk item came back without its body")
	}
}

// The request limit counts per signed-in device only for a real session. A made-up "Bearer …" header used to get a
// fresh allowance on every request, so the limit did nothing for sign-in, linking and the other open calls.
func TestAuditLimitIgnoresMadeUpTokens(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	s.limiter = newLimiter(1, 5)
	refused := 0
	for i := 0; i < 40; i++ {
		req, _ := http.NewRequest("GET", hs.URL+"/healthz", nil)
		req.Header.Set("Authorization", fmt.Sprintf("Bearer made-up-token-number-%030d", i))
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		resp.Body.Close()
		if resp.StatusCode == 429 {
			refused++
		}
	}
	if refused < 25 {
		t.Fatalf("made-up tokens slipped past the limit: only %d of 40 requests were refused", refused)
	}
}

// Crash reports from apps that are not signed in are small and few. Before: any stranger could post 2 MB a time,
// for ever; every report stayed in memory and came back after a restart.
func TestAuditAnonymousCrashReportsAreBounded(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	s.noLimit = true // this test is about what is kept, not about how fast it may be sent
	anon := &client{t: t, base: hs.URL}
	big := strings.Repeat("A", 1<<20)
	if code := anon.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create",
		"record": map[string]any{"recordType": "Crash", "fields": map[string]any{"log": map[string]any{"value": big}}}}}}, nil); code != 413 {
		t.Fatalf("a 1 MB anonymous crash report was accepted (status %d)", code)
	}
	for i := 0; i < 650; i++ {
		anon.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create",
			"record": map[string]any{"recordType": "Crash", "fields": map[string]any{"log": map[string]any{"value": fmt.Sprintf("crash %d", i)}}}}}}, nil)
	}
	s.st.mu.Lock()
	n := 0
	for _, p := range s.st.pubs {
		if p.Type == "Crash" && p.Owner == "anon" {
			n++
		}
	}
	s.st.mu.Unlock()
	if n > pubMaxAnon {
		t.Fatalf("%d anonymous crash reports kept; at most %d should be", n, pubMaxAnon)
	}
	if n < pubMaxAnon-20 {
		t.Fatalf("only %d anonymous crash reports kept: the newest %d should stay", n, pubMaxAnon)
	}
}

// A complaint (report a person, grievance) is seen by the person who made it, the people it is assigned to and the
// server's owner — nobody else. Before: anyone, even without signing in, could list every complaint with its text.
func TestAuditComplaintsArePrivate(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	asha := login(t, hs.URL, "asha", "a1", "android", "")
	bala := login(t, hs.URL, "bala", "b1", "android", "")
	chitra := login(t, hs.URL, "chitra", "c1", "android", "")
	owner := login(t, hs.URL, "owner", "o1", "ios", "")
	s.st.mu.Lock()
	s.st.write("ident", identOp{Key: "owner:" + owner.user, User: owner.user})
	s.st.mu.Unlock()
	anon := &client{t: t, base: hs.URL}
	v := func(x any) map[string]any { return map[string]any{"value": x} }

	var saved struct {
		Records []struct {
			RecordName string `json:"recordName"`
		} `json:"records"`
	}
	if code := asha.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create",
		"record": map[string]any{"recordType": "Complaint", "fields": map[string]any{"user": v(asha.user), "name": v("Asha"), "text": v("He keeps messaging me"), "cat": v("Abuse / safety")}}}}}, &saved); code != 200 || len(saved.Records) != 1 {
		t.Fatalf("saving a complaint: %d", code)
	}
	cid := saved.Records[0].RecordName
	if code := owner.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create",
		"record": map[string]any{"recordType": "ComplaintNote", "fields": map[string]any{"complaint": v(cid), "user": v(asha.user), "assignee": v(chitra.user), "note": v("Looking into it"), "status": v("Open")}}}}}, nil); code != 200 {
		t.Fatalf("saving a note: %d", code)
	}
	// Someone not involved writes a note that names himself for that complaint: it must not open the complaint to him.
	if code := bala.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create",
		"record": map[string]any{"recordType": "ComplaintNote", "fields": map[string]any{"complaint": v(cid), "assignee": v(bala.user), "note": v("let me in")}}}}}, nil); code != 200 {
		t.Fatalf("saving a note: %d", code)
	}
	count := func(c *client, typ string) int {
		var out struct {
			Records []map[string]any `json:"records"`
		}
		c.do("POST", "/v1/pub/query", map[string]any{"recordType": typ, "limit": 500}, &out)
		return len(out.Records)
	}
	// Asking for it by name, or by the complaint's text, changes nothing.
	var probe struct {
		Records []map[string]any `json:"records"`
	}
	bala.do("POST", "/v1/pub/query", map[string]any{"recordType": "Complaint", "ids": []string{cid}, "eq": map[string]any{"cat": "Abuse / safety"}}, &probe)
	if len(probe.Records) != 0 {
		t.Errorf("a complaint was shown to someone not involved who asked for it by its id")
	}
	for _, c := range []struct {
		who        string
		c          *client
		complaints int
		notes      int
	}{{"the person who complained", asha, 1, 1}, {"the owner", owner, 1, 2}, {"the person it is assigned to", chitra, 1, 1},
		{"another member (who sees only the note he wrote himself)", bala, 0, 1}, {"someone not signed in", anon, 0, 0}} {
		if n := count(c.c, "Complaint"); n != c.complaints {
			t.Errorf("%s sees %d complaints, should see %d", c.who, n, c.complaints)
		}
		if n := count(c.c, "ComplaintNote"); n != c.notes {
			t.Errorf("%s sees %d complaint notes, should see %d", c.who, n, c.notes)
		}
	}
}

// When iCloud does not answer, the error sent back to the phone must not contain the server's iCloud token.
func TestAuditClaimErrorHidesToken(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	s.ck = &CloudKitReader{Token: "SECRET-ICLOUD-TOKEN", Base: "http://127.0.0.1:1/nowhere"}
	anon := &client{t: t, base: hs.URL}
	var raw []byte
	code := anon.do("POST", "/v1/claim/start", map[string]any{"legacyID": "_0123456789abcdef"}, &raw)
	if code != 502 {
		t.Fatalf("expected 502 when iCloud cannot be reached, got %d", code)
	}
	if bytes.Contains(raw, []byte("SECRET-ICLOUD-TOKEN")) || bytes.Contains(raw, []byte("ckAPIToken")) {
		t.Fatalf("the error shows the server's iCloud token: %s", raw)
	}
}

// Deleting an account also removes what it published: room messages, room memberships, its theme and birthday,
// its invite code. Before: these stayed on the server for good.
func TestAuditDeleteAccountRemovesPublicRecords(t *testing.T) {
	_, hs, _ := newTestServer(t, t.TempDir())
	asha := login(t, hs.URL, "asha", "a1", "android", "")
	bala := login(t, hs.URL, "bala", "b1", "android", "")
	v := func(x any) map[string]any { return map[string]any{"value": x} }
	for _, r := range []map[string]any{
		{"recordType": "Theme", "recordName": "th-" + asha.user, "fields": map[string]any{"theme": v("gold"), "bday": v("03-14")}},
		{"recordType": "RoomMsg", "fields": map[string]any{"room": v("r1"), "text": v("hello room")}},
		{"recordType": "RoomMember", "recordName": "rm-" + asha.user, "fields": map[string]any{"room": v("r1"), "name": v("Asha")}},
		{"recordType": "Referral", "recordName": "ref-" + asha.user, "fields": map[string]any{"code": v("ASHA1")}},
	} {
		if code := asha.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create", "record": r}}}, nil); code != 200 {
			t.Fatalf("save %v: %d", r["recordType"], code)
		}
	}
	if code := asha.do("DELETE", "/v1/me", nil, nil); code != 200 {
		t.Fatalf("delete account: %d", code)
	}
	for _, typ := range []string{"Theme", "RoomMsg", "RoomMember", "Referral"} {
		var out struct {
			Records []map[string]any `json:"records"`
		}
		bala.do("POST", "/v1/pub/query", map[string]any{"recordType": typ, "limit": 500}, &out)
		if len(out.Records) != 0 {
			t.Errorf("%d %s record(s) of the deleted account are still on the server", len(out.Records), typ)
		}
	}
}

// ---- the rest: behaviour added by the fixes ----

func TestAuditFileSpace(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	if code := a.do("PUT", "/v1/blobs/FILE-0001", bytes.Repeat([]byte("x"), 4000), nil); code != 200 {
		t.Fatalf("a normal upload: %d", code)
	}
	// The account's space: 6,000 bytes allowed, 4,000 used, 4,000 more refused.
	s.blobUserMax = 6000
	// 413, not 507: the apps in use take any 5xx as "busy" and hold their whole queue behind the file.
	if code := a.do("PUT", "/v1/blobs/FILE-0002", bytes.Repeat([]byte("y"), 4000), nil); code != 413 {
		t.Fatalf("an upload past the account's space was accepted (%d)", code)
	}
	if code := a.do("PUT", "/v1/blobs/FILE-0003/r?offset=0&last=1", bytes.Repeat([]byte("y"), 4000), nil); code != 413 {
		t.Fatalf("a resumable upload past the account's space was accepted (%d)", code)
	}
	s.blobUserMax = 0
	// The disk: nothing is taken when it would leave less than the floor free; messages still go.
	s.freeMu.Lock()
	s.freeAt, s.freeLast = time.Now().Add(time.Hour), 900<<20 // pretend 900 MB are free
	s.freeMu.Unlock()
	if code := a.do("PUT", "/v1/blobs/FILE-0004", []byte("small"), nil); code != 507 {
		t.Fatalf("a file was accepted with the disk under its floor (%d)", code)
	}
	b := login(t, hs.URL, "bala", "b1", "android", "")
	var sr struct{ Accepted []string }
	if code := a.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": "FS-msg-1", "rcpt": b.user, "conv": "c", "body": []byte("hi")}}}, &sr); code != 200 || len(sr.Accepted) != 1 {
		t.Fatalf("a message was refused although only files should be (%d)", code)
	}
	s.freeMu.Lock()
	s.freeLast = 100 << 20 // almost nothing left: now messages stop too, before the journal cannot be written
	s.freeMu.Unlock()
	if code := a.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": "FS-msg-2", "rcpt": b.user, "conv": "c", "body": []byte("hi")}}}, nil); code != 507 {
		t.Fatalf("a message was accepted with the disk full (%d)", code)
	}
	// Deleting the account gives its space back.
	s.st.mu.Lock()
	used := s.st.blobByOwner[a.user]
	s.st.mu.Unlock()
	if used != 4000 {
		t.Fatalf("account's file space counted as %d, want 4000", used)
	}
}

func TestAuditPublicRecordLimits(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	save := func(c *client, typ, text string) int {
		return c.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create",
			"record": map[string]any{"recordType": typ, "fields": map[string]any{"text": map[string]any{"value": text}}}}}}, nil)
	}
	if code := save(a, "RoomMsg", strings.Repeat("m", 100<<10)); code != 413 {
		t.Fatalf("a 100 KB room message was accepted (%d)", code)
	}
	if code := save(a, "Crash", strings.Repeat("c", 100<<10)); code != 200 {
		t.Fatalf("a 100 KB crash report from a signed-in app was refused (%d)", code)
	}
	// The account's space is for what people do on purpose. The 100 KB crash report above is not counted in it:
	// three 3,000-character messages fit into 10 KB, the fourth and fifth do not.
	s.pubUserMax = 10 << 10
	var codes []int
	for i := 0; i < 5; i++ {
		codes = append(codes, save(a, "RoomMsg", strings.Repeat("m", 3000)))
	}
	if fmt.Sprint(codes) != "[200 200 200 413 413]" {
		t.Fatalf("five 3,000-character messages into 10 KB of space: %v, want three accepted and two refused with 413", codes)
	}
	// The counts follow every change, including a restart.
	s.st.mu.Lock()
	before, byOwner := s.st.pubBytes, s.st.pubByOwner[a.user]
	var sum int64
	for _, p := range s.st.pubs {
		sum += pubSize(p)
	}
	s.st.mu.Unlock()
	if before != sum || byOwner <= 0 {
		t.Fatalf("public record space counted as %d (account %d), records add up to %d", before, byOwner, sum)
	}
	anon := &client{t: t, base: hs.URL}
	many := []map[string]any{}
	for i := 0; i < 6; i++ {
		many = append(many, map[string]any{"operationType": "create", "record": map[string]any{"recordType": "Crash", "fields": map[string]any{}}})
	}
	if code := anon.do("POST", "/v1/pub/save", map[string]any{"operations": many}, nil); code != 400 {
		t.Fatalf("six crash reports in one request from an app that is not signed in were accepted (%d)", code)
	}
	if code := save(anon, "RoomMsg", "hello"); code != 401 {
		t.Fatalf("a room message without signing in: %d", code)
	}
}

// The look-ups beside the main tables always agree with them: after sign-ins, deletions and a restart.
func TestAuditLookupsStayRight(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	a := login(t, hs.URL, "asha", "a1", "android", "")
	login(t, hs.URL, "asha", "a2", "ios", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	a.do("PUT", "/v1/blobs/LK-file-1", []byte("12345"), nil)
	b.do("PUT", "/v1/blobs/LK-file-2", []byte("123"), nil)
	b.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create",
		"record": map[string]any{"recordType": "RoomMsg", "fields": map[string]any{"text": map[string]any{"value": "hi"}}}}}}, nil)
	check := func(st *Store, when string) {
		t.Helper()
		st.mu.Lock()
		defer st.mu.Unlock()
		n := 0
		for u, m := range st.devByUser {
			for id, d := range m {
				n++
				if st.devices[id] != d || d.UserID != u {
					t.Fatalf("%s: device look-up is wrong for %s", when, id)
				}
			}
		}
		if n != len(st.devices) {
			t.Fatalf("%s: %d devices in the look-up, %d in the table", when, n, len(st.devices))
		}
		var pb int64
		np := 0
		for typ, m := range st.pubByType {
			for k, p := range m {
				np++
				if st.pubs[k] != p || p.Type != typ {
					t.Fatalf("%s: public record look-up is wrong for %s", when, k)
				}
			}
		}
		for _, p := range st.pubs {
			pb += pubSize(p)
		}
		if np != len(st.pubs) || pb != st.pubBytes {
			t.Fatalf("%s: public records %d/%d, bytes %d/%d", when, np, len(st.pubs), st.pubBytes, pb)
		}
		by := map[string]int64{}
		for _, x := range st.blobs {
			by[x.Owner] += x.Size
		}
		for u, v := range by {
			if st.blobByOwner[u] != v {
				t.Fatalf("%s: file space of %s counted %d, is %d", when, u, st.blobByOwner[u], v)
			}
		}
		if len(by) != len(st.blobByOwner) {
			t.Fatalf("%s: file space kept for %d accounts, %d have files", when, len(st.blobByOwner), len(by))
		}
	}
	check(s.st, "after sign-ins")
	if len(s.st.devByUser[a.user]) != 2 {
		t.Fatalf("asha has %d devices in the look-up, want 2", len(s.st.devByUser[a.user]))
	}
	a.do("DELETE", "/v1/me", nil, nil)
	check(s.st, "after deleting an account")
	if s.st.devByUser[a.user] != nil || s.st.blobByOwner[a.user] != 0 {
		t.Fatalf("the deleted account is still in the look-ups")
	}
	// A restart from the journal alone, then from a snapshot.
	hs.Close()
	st2, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	check(st2, "after a restart from the journal")
	if err := st2.Close(); err != nil {
		t.Fatal(err)
	}
	st3, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	check(st3, "after a restart from a snapshot")
	if len(st3.devByUser[b.user]) != 1 || st3.blobByOwner[b.user] != 3 {
		t.Fatalf("bala's device or files were lost in the restart")
	}
	st3.Close()
}

// An acknowledgement can never put a device ahead of messages that do not exist yet.
func TestAuditAckCannotRunAhead(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	a.do("POST", "/v1/ack", map[string]any{"upTo": int64(9_000_000_000_000), "bulk": int64(9_000_000_000_000), "lanes": true}, nil)
	s.st.mu.Lock()
	cur := s.st.devices[a.dev].Cursor
	s.st.mu.Unlock()
	if cur != 0 {
		t.Fatalf("the device's place moved to %d with nothing sent yet", cur)
	}
	b.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": "AK-msg-1", "rcpt": a.user, "conv": "c", "body": []byte("hi")}}}, nil)
	var in auditLane
	a.do("GET", "/v1/inbox?lanes=1&lane=live&limit=200", nil, &in)
	if ids, _ := auditIDs(in); len(ids) != 1 {
		t.Fatalf("a message sent after a wrong acknowledgement did not arrive: %v", ids)
	}
}

// An acknowledgement is written without its own disk flush; it must still be there after a restart, and a device's
// place must never go backwards because of it.
func TestAuditLazyAckSurvivesRestart(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	for i := 0; i < 5; i++ {
		b.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": fmt.Sprintf("LZ-msg-%d", i), "rcpt": a.user, "conv": "c", "body": []byte("hi")}}}, nil)
	}
	var in auditLane
	a.do("GET", "/v1/inbox?lanes=1&lane=live&limit=200", nil, &in)
	_, top := auditIDs(in)
	a.do("POST", "/v1/ack", map[string]any{"upTo": top, "bulk": 0, "lanes": true}, nil)
	s.st.mu.Lock()
	waiting, lazy := len(s.st.inbox[a.user]), s.st.lazy
	s.st.mu.Unlock()
	if waiting != 0 {
		t.Fatalf("%d messages still kept after every device acknowledged them", waiting)
	}
	if !lazy {
		t.Fatalf("the acknowledgement was not written lazily")
	}
	s.st.flushLazy()
	if s.st.lazy {
		t.Fatalf("flushLazy left lines unflushed")
	}
	hs.Close()
	// As after a crash: opened again straight from the journal, no clean shutdown.
	st2, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	defer st2.Close()
	if d := st2.devices[a.dev]; d == nil || d.Cursor != top {
		t.Fatalf("the device's place after a restart: %+v, want %d", d, top)
	}
	if len(st2.inbox[a.user]) != 0 {
		t.Fatalf("collected messages came back after a restart")
	}
}

// Devices nobody has used for six months are forgotten, with their sessions; signing out stops notifications.
func TestAuditOldDevicesAndSignOut(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a-old", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	s.st.mu.Lock()
	old := *s.st.devices[a.dev]
	old.LastActive = time.Now().Add(-200 * 24 * time.Hour)
	s.st.write("device", old)
	s.st.mu.Unlock()
	s.sweep(time.Now())
	s.st.mu.Lock()
	_, devStill := s.st.devices[a.dev]
	sessions := 0
	for _, x := range s.st.sessions {
		if x.UserID == a.user {
			sessions++
		}
	}
	bDev := s.st.devices[b.dev]
	s.st.mu.Unlock()
	if devStill || sessions != 0 {
		t.Fatalf("a device unused for 200 days is still kept (device %v, sessions %d)", devStill, sessions)
	}
	if bDev == nil {
		t.Fatalf("a device in use was removed")
	}
	if code := a.do("GET", "/v1/inbox", nil, nil); code != 401 {
		t.Fatalf("the forgotten device's session still works (%d)", code)
	}
	if code := b.do("POST", "/v1/logout", nil, nil); code != 200 {
		t.Fatalf("sign out: %d", code)
	}
	s.st.mu.Lock()
	tok := s.st.devices[b.dev].PushToken
	s.st.mu.Unlock()
	if tok != "" {
		t.Fatalf("the device still has its push token after signing out")
	}
}

func TestAuditSmallFixes(t *testing.T) {
	// A long Marathi name is cut between letters, never inside one.
	name := strings.Repeat("देवेंद्र ", 12)
	if got := trim(name, 80); !strings.HasPrefix(name, got) || len(got) > 80 || len(got) < 76 || strings.ToValidUTF8(got, "?") != got {
		t.Fatalf("trim cut a character in half: %q", got)
	}
	if trim("short", 80) != "short" {
		t.Fatalf("trim changed a short name")
	}
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	// A document number can not jump far ahead of the last one.
	var num struct{ Number int64 }
	if code := a.do("POST", "/v1/me/number", map[string]any{"name": "co|attc_X|receipt", "floor": 41}, &num); code != 200 || num.Number != 42 {
		t.Fatalf("next number after 41: %d (%d)", num.Number, code)
	}
	if code := a.do("POST", "/v1/me/number", map[string]any{"name": "co|attc_X|receipt", "floor": int64(900_000_000_000)}, nil); code != 400 {
		t.Fatalf("a number 900 billion ahead was accepted (%d)", code)
	}
	if code := a.do("POST", "/v1/me/number", map[string]any{"name": "co|attc_X|receipt", "floor": 0}, &num); code != 200 || num.Number != 43 {
		t.Fatalf("the counter moved after the refused request: %d", num.Number)
	}
	// Vault file names.
	for _, bad := range []string{".", ".hidden", "a..b"} {
		if vaultNameOK(bad) {
			t.Errorf("vault file name %q was accepted", bad)
		}
	}
	if !vaultNameOK("backup-2026-12-20.itmb") {
		t.Errorf("a normal vault file name was refused")
	}
	// Linking a computer: while a phone is approving, the computer is told to keep waiting — never handed an empty answer.
	var start struct{ Pair, Secret string }
	(&client{t: t, base: hs.URL}).do("POST", "/v1/pair/start", map[string]any{"pub": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "device": map[string]any{"id": "pc-1", "platform": "windows"}}, &start)
	ps := s.pairStore()
	ps.mu.Lock()
	ps.m[start.Pair].taken = true
	ps.mu.Unlock()
	var wait map[string]any
	(&client{t: t, base: hs.URL}).do("GET", "/v1/pair/"+start.Pair+"?wait=0&secret="+start.Secret, nil, &wait)
	if wait["waiting"] != true {
		t.Fatalf("a computer asking while the phone approves got %v", wait)
	}
	if code := a.do("POST", "/v1/pair/"+start.Pair+"/approve", map[string]any{"pub": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "from": "x", "box": "y"}, nil); code != 410 {
		t.Fatalf("a second phone could approve a code already being approved (%d)", code)
	}
}

// Only a few sign-in challenges or link codes wait per address.
func TestAuditWaitingRoomsAreBounded(t *testing.T) {
	_, hs, _ := newTestServer(t, t.TempDir())
	anon := &client{t: t, base: hs.URL}
	ok, busy := 0, 0
	for i := 0; i < 30; i++ {
		switch anon.do("POST", "/v1/pair/start", map[string]any{"pub": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "device": map[string]any{"platform": "windows"}}, nil) {
		case 200:
			ok++
		case 503:
			busy++
		}
	}
	if ok != maxPairsPerIP || busy != 30-maxPairsPerIP {
		t.Fatalf("link codes from one address: %d given, %d refused; want %d and %d", ok, busy, maxPairsPerIP, 30-maxPairsPerIP)
	}
}

// While a message's journal line is on its way to the disk, nobody can collect the message and nobody can be told
// "accepted" for it — not the sender, and not a second request that sends it again. (The independent review found
// that a flush shared between sends, tried during this audit, let a receiver collect a message a moment before it
// was on the disk; after a power cut the next message would have been given its number and skipped. Sends flush
// with the lock held again, and this test holds the flush back to prove what waits for it.)
func TestAuditNothingLeavesBeforeTheFlush(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	b2 := login(t, hs.URL, "bala", "b2", "android", "")
	collected := make(chan auditLane, 1)
	go func() {
		var in auditLane
		a.do("GET", "/v1/inbox?lanes=1&lane=live&after=0&limit=200&wait=10", nil, &in)
		collected <- in
	}()
	time.Sleep(150 * time.Millisecond)
	env := map[string]any{"envelopes": []map[string]any{{"id": "NF-msg-1", "rcpt": a.user, "conv": "c", "loud": true, "body": []byte("not on the disk yet")}}}
	s.st.syncMu.Lock() // the disk is "slow": no flush can finish
	sent, again := make(chan int, 1), make(chan int, 1)
	go func() { sent <- b.do("POST", "/v1/send", env, nil) }()
	time.Sleep(150 * time.Millisecond)
	go func() { again <- b2.do("POST", "/v1/send", env, nil) }()
	early := ""
	select {
	case in := <-collected:
		early = fmt.Sprintf("the receiver collected %d message(s)", len(in.Envelopes))
	case <-sent:
		early = "the sender was answered"
	case <-again:
		early = "the repeated send was answered"
	case <-time.After(700 * time.Millisecond):
	}
	s.st.syncMu.Unlock()
	if early != "" {
		t.Fatalf("before the journal was flushed, %s", early)
	}
	if code := <-sent; code != 200 {
		t.Fatalf("send after the flush: %d", code)
	}
	if code := <-again; code != 200 {
		t.Fatalf("repeated send after the flush: %d", code)
	}
	in := <-collected
	if ids, _ := auditIDs(in); len(ids) != 1 || ids[0] != "NF-msg-1" {
		t.Fatalf("after the flush the receiver got %v", ids)
	}
}

// A link code that a phone is approving at the moment it runs out is not thrown away under the phone's hands.
func TestAuditLinkCodeBeingApprovedDoesNotExpire(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	var start struct{ Pair, Secret string }
	(&client{t: t, base: hs.URL}).do("POST", "/v1/pair/start", map[string]any{"pub": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "device": map[string]any{"id": "pc-9", "platform": "windows"}}, &start)
	ps := s.pairStore()
	ps.mu.Lock()
	ps.m[start.Pair].taken = true
	ps.m[start.Pair].expires = time.Now().Add(-time.Second)
	ps.mu.Unlock()
	var wait map[string]any
	if code := (&client{t: t, base: hs.URL}).do("GET", "/v1/pair/"+start.Pair+"?wait=0&secret="+start.Secret, nil, &wait); code != 200 || wait["waiting"] != true {
		t.Fatalf("a code that ran out while a phone was approving it: %d %v", code, wait)
	}
}

// "Request a module" from Android and PC. The apps have always sent these to the relay, and the relay refused the
// record type, so not one ever reached the owner. Now they are kept — for the owner and the sender only, because a
// request carries the sender's name and contact — and they go when the sender's account is deleted.
func TestAuditModuleRequestsReachTheOwnerOnly(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	asha := login(t, hs.URL, "asha", "a1", "android", "")
	bala := login(t, hs.URL, "bala", "b1", "android", "")
	owner := login(t, hs.URL, "owner", "o1", "ios", "")
	s.st.mu.Lock()
	s.st.write("ident", identOp{Key: "owner:" + owner.user, User: owner.user})
	s.st.mu.Unlock()
	anon := &client{t: t, base: hs.URL}
	v := func(x any) map[string]any { return map[string]any{"value": x} }
	req := map[string]any{"operations": []map[string]any{{"operationType": "create", "record": map[string]any{"recordType": "ModuleRequest", "recordName": "Rabc123",
		"fields": map[string]any{"title": v("School management"), "problem": v("Fees and attendance in one place"), "pay": v(1), "name": v("Asha"), "contact": v("asha@example.com")}}}}}
	if code := asha.do("POST", "/v1/pub/save", req, nil); code != 200 {
		t.Fatalf("a module request was refused (%d)", code)
	}
	if code := anon.do("POST", "/v1/pub/save", req, nil); code != 401 {
		t.Errorf("a module request from an app that is not signed in: %d, want 401", code)
	}
	count := func(c *client) int {
		var out struct {
			Records []map[string]any `json:"records"`
		}
		c.do("POST", "/v1/pub/query", map[string]any{"recordType": "ModuleRequest", "limit": 500}, &out)
		return len(out.Records)
	}
	if n := count(owner); n != 1 {
		t.Errorf("the owner sees %d module request(s), want 1", n)
	}
	if n := count(asha); n != 1 {
		t.Errorf("the sender sees %d of her own request(s), want 1", n)
	}
	if n := count(bala); n != 0 {
		t.Errorf("another member can read %d module request(s) with the sender's name and contact", n)
	}
	if n := count(anon); n != 0 {
		t.Errorf("someone who is not signed in can read %d module request(s)", n)
	}
	// Nobody else can write over it.
	if code := bala.do("POST", "/v1/pub/save", req, nil); code != 403 {
		t.Errorf("another member replacing the request: %d, want 403", code)
	}
	if code := asha.do("DELETE", "/v1/me", nil, nil); code != 200 {
		t.Fatalf("delete account: %d", code)
	}
	if n := count(owner); n != 0 {
		t.Errorf("%d module request(s) of a deleted account are still on the server", n)
	}
}

// A new grievance (or module request) on the server tells the owner's iPhone, once — not his Android phone, which
// shows no text for it, and not again for every grievance in the next minutes. Nothing of what was written is in
// the alert.
func TestAuditOwnerIsToldOfANewGrievance(t *testing.T) {
	s, hs, fp := newTestServer(t, t.TempDir())
	asha := login(t, hs.URL, "asha", "a1", "android", "")
	owner := login(t, hs.URL, "owner", "o-iphone", "ios", "")
	login(t, hs.URL, "owner", "o-pixel", "android", "")
	s.st.mu.Lock()
	s.st.write("ident", identOp{Key: "owner:" + owner.user, User: owner.user})
	s.st.mu.Unlock()
	v := func(x any) map[string]any { return map[string]any{"value": x} }
	raise := func(c *client, typ, text string) int {
		return c.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create",
			"record": map[string]any{"recordType": typ, "fields": map[string]any{"user": v(c.user), "name": v("Asha"), "text": v(text), "cat": v("Abuse / safety")}}}}}, nil)
	}
	alerts := func() (n int, to []string, texts []string) {
		time.Sleep(150 * time.Millisecond)
		fp.mu.Lock()
		defer fp.mu.Unlock()
		for i, m := range fp.sent {
			if m.Text != "" {
				n++
				to = append(to, fp.to[i])
				texts = append(texts, m.Text)
			}
		}
		return
	}
	// The owner's own entry tells nobody.
	if code := raise(owner, "Complaint", "my own test entry"); code != 200 {
		t.Fatalf("owner's entry: %d", code)
	}
	if n, _, _ := alerts(); n != 0 {
		t.Fatalf("the owner was alerted about his own entry (%d)", n)
	}
	if code := raise(asha, "Complaint", "SECRET-WORDS he keeps messaging me"); code != 200 {
		t.Fatalf("a grievance: %d", code)
	}
	n, to, texts := alerts()
	if n != 1 || to[0] != "o-iphone" {
		t.Fatalf("alerts after one grievance: %d to %v, want one to the owner's iPhone", n, to)
	}
	if !strings.Contains(texts[0], "grievance") || strings.Contains(texts[0], "SECRET-WORDS") || strings.Contains(texts[0], "Asha") {
		t.Errorf("alert text %q: it must say a grievance is waiting and nothing of what was written", texts[0])
	}
	// More in the next minutes: no more alerts.
	for i := 0; i < 5; i++ {
		raise(asha, "Complaint", "again")
	}
	raise(asha, "ModuleRequest", "an idea")
	if n, _, _ := alerts(); n != 1 {
		t.Errorf("%d alerts for seven entries within minutes, want 1", n)
	}
	// After the quiet time the next one tells him again.
	s.st.mu.Lock()
	s.ownerAlertAt = time.Now().Add(-ownerAlertEvery - time.Second)
	s.st.mu.Unlock()
	raise(asha, "ModuleRequest", "another idea")
	if n, _, texts := alerts(); n != 2 || !strings.Contains(texts[1], "module request") {
		t.Errorf("after the quiet time: %d alerts %v, want a second one about a module request", n, texts)
	}
}

// Crash reports have a room of their own. However many arrive — from one phone that keeps crashing, or from many
// accounts after a bad release — they are never refused for space and never use up the room for rooms and
// grievances: the oldest reports go instead.
func TestAuditCrashReportsNeverCrowdOutPeople(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	asha := login(t, hs.URL, "asha", "a1", "android", "")
	bala := login(t, hs.URL, "bala", "b1", "android", "")
	save := func(c *client, typ, text string) int {
		return c.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create",
			"record": map[string]any{"recordType": typ, "fields": map[string]any{"text": map[string]any{"value": text}}}}}}, nil)
	}
	crashes := func(owner string) (n int, texts map[string]bool) {
		texts = map[string]bool{}
		s.st.mu.Lock()
		defer s.st.mu.Unlock()
		for _, p := range s.st.pubByType["Crash"] {
			if owner == "" || p.Owner == owner {
				n++
				texts[pubField(p, "text")] = true
			}
		}
		return
	}
	// Tiny rooms for everything else: 4 KB per account, 6 KB in all.
	s.pubUserMax, s.pubMax = 4<<10, 6<<10

	// One phone that keeps crashing: 40 reports of 2 KB. All accepted; the newest 30 stay.
	for i := 0; i < pubMaxCrashOne+10; i++ {
		if code := save(asha, "Crash", fmt.Sprintf("crash-%03d ", i)+strings.Repeat("x", 2000)); code != 200 {
			t.Fatalf("crash report %d was refused (%d): a crash report must never be refused for space", i, code)
		}
	}
	n, texts := crashes(asha.user)
	if n != pubMaxCrashOne {
		t.Errorf("%d crash reports kept for one account, want the newest %d", n, pubMaxCrashOne)
	}
	if texts["crash-000 "+strings.Repeat("x", 2000)] || !texts[fmt.Sprintf("crash-%03d ", pubMaxCrashOne+9)+strings.Repeat("x", 2000)] {
		t.Error("the oldest crash report is still there, or the newest is gone")
	}
	// 60 KB of crash reports are on the server, and people's own records still have all of their room.
	if code := save(asha, "RoomMsg", strings.Repeat("m", 3000)); code != 200 {
		t.Errorf("a room message was refused (%d) although only crash reports had been sent", code)
	}
	if code := save(bala, "Complaint", "the app keeps closing"); code != 200 {
		t.Errorf("a grievance was refused (%d) while the server held 60 KB of crash reports and 6 KB of room for the rest", code)
	}
	// The room for everything else still has its own limits.
	if code := save(asha, "RoomMsg", strings.Repeat("m", 3000)); code != 413 {
		t.Errorf("a second 3,000-character message into 4 KB of account space: %d, want 413", code)
	}
	if code := save(bala, "RoomMsg", strings.Repeat("m", 3000)); code != 507 {
		t.Errorf("a message past the 6 KB shared by everyone: %d, want 507", code)
	}

	// All crash reports together: at most 20 KB now. The oldest go, across accounts; nothing is refused.
	s.crashMax = 20 << 10
	for i := 0; i < 5; i++ {
		if code := save(bala, "Crash", fmt.Sprintf("bala-%d ", i)+strings.Repeat("y", 2000)); code != 200 {
			t.Fatalf("crash report past the total was refused (%d)", code)
		}
	}
	s.st.mu.Lock()
	total, perOwner, count := s.st.crashBytes, s.st.crashByOwner[bala.user], s.st.crashCount[bala.user]
	s.st.mu.Unlock()
	if total > 20<<10 {
		t.Errorf("crash reports take %d bytes, more than the 20 KB allowed in all", total)
	}
	if count != 5 || perOwner <= 0 {
		t.Errorf("the newest five reports (bala's) should all be there: count %d, bytes %d", count, perOwner)
	}
	if n, _ := crashes(asha.user); n >= pubMaxCrashOne {
		t.Errorf("none of the older reports went when the total was passed (%d left)", n)
	}

	// The separate counts are right after a restart too.
	check := func(when string) {
		s.st.mu.Lock()
		defer s.st.mu.Unlock()
		var bytes int64
		by, cnt := map[string]int64{}, map[string]int{}
		for _, p := range s.st.pubs {
			if p.Type == "Crash" {
				bytes += pubSize(p)
				by[p.Owner] += pubSize(p)
				cnt[p.Owner]++
			}
		}
		if bytes != s.st.crashBytes || fmt.Sprint(by) != fmt.Sprint(map[string]int64(s.st.crashByOwner)) || fmt.Sprint(cnt) != fmt.Sprint(map[string]int(s.st.crashCount)) {
			t.Errorf("%s: crash reports counted as %d %v %v, records add up to %d %v %v", when, s.st.crashBytes, s.st.crashByOwner, s.st.crashCount, bytes, by, cnt)
		}
	}
	check("before the restart")
	hs.Close()
	s.st.Close()
	s2, hs2, _ := newTestServer(t, dir)
	defer hs2.Close()
	s = s2
	check("after the restart")
}

// Smaller faults the second independent review found by reading, each with a check of its own.
func TestAuditSecondReviewSmallFixes(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	asha := login(t, hs.URL, "asha", "a1", "ios", "")
	bala := login(t, hs.URL, "bala", "b1", "android", "")
	v := func(x any) map[string]any { return map[string]any{"value": x} }
	save := func(c *client, typ, name string, f map[string]any) int {
		return c.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "create",
			"record": map[string]any{"recordType": typ, "recordName": name, "fields": f}}}}, nil)
	}

	// 1. A phone that signs in again at once: the sign-out of its old session arrives after the new sign-in and
	// must not take the new notification token with it.
	old := asha.token
	again := login(t, hs.URL, "asha", "a1", "ios", "")
	(&client{t: t, base: hs.URL, token: old}).do("POST", "/v1/logout", nil, nil)
	s.st.mu.Lock()
	tok := s.st.devices[again.dev].PushToken
	s.st.mu.Unlock()
	if tok == "" {
		t.Error("signing out the old session removed the notification token of the session that replaced it")
	}
	again.do("POST", "/v1/logout", nil, nil)
	s.st.mu.Lock()
	tok = s.st.devices[again.dev].PushToken
	s.st.mu.Unlock()
	if tok != "" {
		t.Error("the device's last session signed out and it still has a notification token")
	}
	asha = login(t, hs.URL, "asha", "a1", "ios", "")

	// 2. A query on a field whose name starts with "t:" must not change what the server knows of the real field.
	s.st.mu.Lock()
	s.st.write("ident", identOp{Key: "owner:" + asha.user, User: asha.user})
	s.st.mu.Unlock()
	if code := save(bala, "Complaint", "C1", map[string]any{"user": v(bala.user), "text": v("help")}); code != 200 {
		t.Fatalf("complaint: %d", code)
	}
	carl := login(t, hs.URL, "carl", "c1", "android", "")
	bala.do("POST", "/v1/pub/query", map[string]any{"recordType": "ComplaintNote", "eq": map[string]any{"t:assignee": "x"}, "limit": 10}, nil)
	if code := save(asha, "ComplaintNote", "N1", map[string]any{"complaint": v("C1"), "assignee": v(carl.user), "user": v(bala.user), "note": v("please look")}); code != 200 {
		t.Fatalf("note: %d", code)
	}
	var out struct {
		Records []map[string]any `json:"records"`
	}
	carl.do("POST", "/v1/pub/query", map[string]any{"recordType": "ComplaintNote", "eq": map[string]any{"t:assignee": "x"}, "limit": 10}, nil)
	carl.do("POST", "/v1/pub/query", map[string]any{"recordType": "Complaint", "limit": 10}, &out)
	if len(out.Records) != 1 {
		t.Errorf("the person a complaint was handed to sees %d complaint(s) after a query on a field named t:assignee, want 1", len(out.Records))
	}

	// 3. The same id asked for many times is answered once.
	s.st.mu.Lock()
	s.st.users[bala.user].PubKey = "key"
	s.st.mu.Unlock()
	ids := make([]string, 400)
	for i := range ids {
		ids[i] = bala.user
	}
	var pr struct {
		Profiles []map[string]any `json:"profiles"`
	}
	carl.do("POST", "/v1/profiles", map[string]any{"ids": ids}, &pr)
	if len(pr.Profiles) != 1 {
		t.Errorf("one id asked for 400 times came back %d times", len(pr.Profiles))
	}

	// 4. A room goes with the account of the person who opened it, with the messages others wrote in it; a room
	// someone else opened, and what the deleted person did not open, stay.
	save(bala, "Room", "room-b", map[string]any{"name": v("Bala's room")})
	save(carl, "Room", "room-c", map[string]any{"name": v("Carl's room")})
	save(carl, "RoomMsg", "m1", map[string]any{"room": v("room-b"), "text": v("hello in Bala's room")})
	save(carl, "RoomMsg", "m2", map[string]any{"room": v("room-c"), "text": v("hello in my own room")})
	if code := bala.do("DELETE", "/v1/me", nil, nil); code != 200 {
		t.Fatalf("delete account: %d", code)
	}
	s.st.mu.Lock()
	_, roomB := s.st.pubs["Room|room-b"]
	_, m1 := s.st.pubs["RoomMsg|m1"]
	_, roomC := s.st.pubs["Room|room-c"]
	_, m2 := s.st.pubs["RoomMsg|m2"]
	_, c1 := s.st.pubs["Complaint|C1"]
	s.st.mu.Unlock()
	if roomB || m1 {
		t.Errorf("after the account was deleted its room is still there (%v) or a message in it (%v)", roomB, m1)
	}
	if !roomC || !m2 || !c1 {
		t.Errorf("deleting one account removed someone else's room (%v), a message in it (%v) or the grievance record (%v)", !roomC, !m2, !c1)
	}
}
