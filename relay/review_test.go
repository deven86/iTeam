package main

// Independent review tests (20 Dec 2026). Each test states the property the server should have; a FAILING test is a
// finding. Nothing here talks to anything but 127.0.0.1.

import (
	"bytes"
	"compress/gzip"
	"crypto/sha256"
	"encoding/json"
	"fmt"
	"io"
	"math/rand"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

// ---------- helpers ----------

// rvState: everything the store holds, in a form two stores can be compared by.
type rvState struct {
	Seq      int64
	Users    map[string]string
	Idents   map[string]string
	Devices  map[string]string
	Sessions map[string]string
	Inbox    map[string][]string
	Blobs    map[string]string
	Pubs     map[string]string
}

// rvSnapshotLocked: caller holds st.mu.
func rvSnapshotLocked(st *Store) rvState {
	x := rvState{Seq: st.seq, Users: map[string]string{}, Idents: map[string]string{}, Devices: map[string]string{},
		Sessions: map[string]string{}, Inbox: map[string][]string{}, Blobs: map[string]string{}, Pubs: map[string]string{}}
	for id, u := range st.users {
		seen := ""
		if u.Seen != nil {
			seen = u.Seen.UTC().Format(time.RFC3339Nano)
		}
		x.Users[id] = fmt.Sprintf("%s|%s|%s|%v|%s", u.Name, u.PubKey, seen, u.Plus, u.KeyTag)
	}
	for k, v := range st.idents {
		x.Idents[k] = v
	}
	for id, d := range st.devices {
		x.Devices[id] = fmt.Sprintf("%s|%s|push=%s|cur=%d|bulk=%d|lanes=%v|act=%d|%s|%s", d.UserID, d.Platform, d.PushToken, d.Cursor, d.Bulk, d.Lanes, d.LastActive.UnixNano(), d.Ver, d.Region)
	}
	for h, s := range st.sessions {
		x.Sessions[h] = s.UserID + "|" + s.DeviceID
	}
	for u, l := range st.inbox {
		for _, e := range l {
			x.Inbox[u] = append(x.Inbox[u], fmt.Sprintf("%d:%s:%s:%d:%s:%d", e.Seq, e.ID, e.Sndr, e.bodySize(), e.Lane, e.Kind))
		}
	}
	for id, b := range st.blobs {
		x.Blobs[id] = fmt.Sprintf("%s|%d", b.Owner, b.Size)
	}
	for k, p := range st.pubs {
		f, _ := json.Marshal(p.Fields)
		x.Pubs[k] = fmt.Sprintf("%s|%s|%d|%d", p.Owner, f, p.Created.UnixNano(), p.Modified.UnixNano())
	}
	return x
}

// rvDiff says where two states differ ("" when they are the same).
func rvDiff(a, b rvState) string {
	var out []string
	if a.Seq != b.Seq {
		out = append(out, fmt.Sprintf("seq %d vs %d", a.Seq, b.Seq))
	}
	cmp := func(name string, x, y any) {
		if !reflect.DeepEqual(x, y) {
			xj, _ := json.Marshal(x)
			yj, _ := json.Marshal(y)
			if len(xj) > 600 {
				xj = append(xj[:600], "…"...)
			}
			if len(yj) > 600 {
				yj = append(yj[:600], "…"...)
			}
			out = append(out, fmt.Sprintf("%s differ:\n   memory: %s\n   replay: %s", name, xj, yj))
		}
	}
	cmp("users", a.Users, b.Users)
	cmp("idents", a.Idents, b.Idents)
	cmp("devices", a.Devices, b.Devices)
	cmp("sessions", a.Sessions, b.Sessions)
	cmp("inbox", a.Inbox, b.Inbox)
	cmp("blobs", a.Blobs, b.Blobs)
	cmp("pubs", a.Pubs, b.Pubs)
	return strings.Join(out, "\n")
}

// rvLookupsLocked checks every look-up against the table it is kept beside. Caller holds st.mu.
func rvLookupsLocked(st *Store) error {
	n := 0
	for u, m := range st.devByUser {
		if len(m) == 0 {
			return fmt.Errorf("devByUser keeps an empty entry for %s", u)
		}
		for id, d := range m {
			n++
			if st.devices[id] != d || d.UserID != u || d.ID != id {
				return fmt.Errorf("devByUser[%s][%s] does not match devices", u, id)
			}
		}
	}
	if n != len(st.devices) {
		return fmt.Errorf("%d devices in devByUser, %d in devices", n, len(st.devices))
	}
	np := 0
	var pb int64
	by := map[string]int64{}
	for typ, m := range st.pubByType {
		for k, p := range m {
			np++
			if st.pubs[k] != p || p.Type != typ || k != p.Type+"|"+p.ID {
				return fmt.Errorf("pubByType[%s][%s] does not match pubs", typ, k)
			}
		}
	}
	for _, p := range st.pubs {
		pb += pubSize(p)
		by[p.Owner] += pubSize(p)
	}
	if np != len(st.pubs) {
		return fmt.Errorf("%d records in pubByType, %d in pubs", np, len(st.pubs))
	}
	if pb != st.pubBytes {
		return fmt.Errorf("pubBytes %d, records add up to %d", st.pubBytes, pb)
	}
	if !reflect.DeepEqual(by, map[string]int64(st.pubByOwner)) && !(len(by) == 0 && len(st.pubByOwner) == 0) {
		return fmt.Errorf("pubByOwner %v, records add up to %v", st.pubByOwner, by)
	}
	bb := map[string]int64{}
	for _, b := range st.blobs {
		bb[b.Owner] += b.Size
	}
	for u, v := range bb {
		if v == 0 {
			delete(bb, u)
		}
	}
	if !reflect.DeepEqual(bb, map[string]int64(st.blobByOwner)) && !(len(bb) == 0 && len(st.blobByOwner) == 0) {
		return fmt.Errorf("blobByOwner %v, files add up to %v", st.blobByOwner, bb)
	}
	ids := 0
	for _, l := range st.inbox {
		for i, e := range l {
			ids++
			if !st.envIDs[e.ID] {
				return fmt.Errorf("envelope %s is waiting but not in envIDs", e.ID)
			}
			if i > 0 && l[i-1].Seq >= e.Seq {
				return fmt.Errorf("inbox of %s is not in seq order", e.Rcpt)
			}
		}
	}
	if ids != len(st.envIDs) {
		return fmt.Errorf("%d envelopes waiting, %d ids remembered", ids, len(st.envIDs))
	}
	return nil
}

// rvCopyData copies a data folder as a power cut would leave it: journal.log cut to journalBytes (-1: all of it).
func rvCopyData(t *testing.T, src, dst string, journalBytes int64) {
	t.Helper()
	err := filepath.Walk(src, func(p string, fi os.FileInfo, err error) error {
		if err != nil {
			return nil // a file removed while walking
		}
		rel, _ := filepath.Rel(src, p)
		if fi.IsDir() {
			return os.MkdirAll(filepath.Join(dst, rel), 0o700)
		}
		b, err := os.ReadFile(p)
		if err != nil {
			return nil
		}
		if rel == "journal.log" && journalBytes >= 0 && int64(len(b)) > journalBytes {
			b = b[:journalBytes]
		}
		return os.WriteFile(filepath.Join(dst, rel), b, 0o600)
	})
	if err != nil {
		t.Fatal(err)
	}
}

func rvBody(id string, n int) []byte {
	h := sha256.Sum256([]byte(id))
	return bytes.Repeat(h[:], n/32+1)[:n]
}

type rvResp struct {
	code int
	hdr  http.Header
	body []byte
}

func rvDo(t *testing.T, method, url, token string, hdr map[string]string, body io.Reader) rvResp {
	t.Helper()
	req, _ := http.NewRequest(method, url, body)
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	for k, v := range hdr {
		req.Header.Set(k, v)
	}
	resp, err := http.DefaultTransport.RoundTrip(req)
	if err != nil {
		t.Fatalf("%s %s: %v", method, url, err)
	}
	defer resp.Body.Close()
	b, _ := io.ReadAll(resp.Body)
	return rvResp{resp.StatusCode, resp.Header, b}
}

func rvSend(c *client, to string, id, lane string, body []byte) (int, []string) {
	var sr struct {
		Accepted []string          `json:"accepted"`
		Failed   map[string]string `json:"failed"`
	}
	code := c.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": id, "rcpt": to, "conv": "c", "kind": 2, "lane": lane, "body": body}}}, &sr)
	return code, sr.Accepted
}

// ---------- 1. sends + fetches + acknowledgements + snapshots + sweeps, all at once (run with -race) ----------

type rvDevice struct {
	mu       sync.Mutex
	c        *client
	live     int64
	bulk     int64
	got      map[string]int
	badBody  int
	emptyBod int
}

func (d *rvDevice) client() *client {
	d.mu.Lock()
	defer d.mu.Unlock()
	return d.c
}

// drain reads both lanes like the apps do and acknowledges. Returns how many new envelopes came.
func (d *rvDevice) drain(wait int) int {
	c := d.client()
	n := 0
	for pass := 0; pass < 50; pass++ {
		var in struct {
			Envelopes []envOut `json:"envelopes"`
			More      bool     `json:"more"`
			BulkMore  bool     `json:"bulkMore"`
		}
		q := fmt.Sprintf("/v1/inbox?lanes=1&lane=live&after=%d&limit=50", d.live)
		if wait > 0 && pass == 0 {
			q += fmt.Sprintf("&wait=%d", wait)
		}
		if code := c.do("GET", q, nil, &in); code != 200 {
			return n
		}
		more := in.More
		for _, e := range in.Envelopes {
			d.take(e, false)
			n++
		}
		in.Envelopes, in.More = nil, false
		if code := c.do("GET", fmt.Sprintf("/v1/inbox?lanes=1&lane=bulk&after=%d&bulk=%d&limit=50", d.live, d.bulk), nil, &in); code != 200 {
			return n
		}
		for _, e := range in.Envelopes {
			d.take(e, true)
			n++
		}
		c.do("POST", "/v1/ack", map[string]any{"upTo": d.live, "bulk": d.bulk, "lanes": true}, nil)
		if !more && !in.BulkMore {
			break
		}
	}
	return n
}

func (d *rvDevice) take(e envOut, bulk bool) {
	d.mu.Lock()
	defer d.mu.Unlock()
	if bulk {
		if e.Seq > d.bulk {
			d.bulk = e.Seq
		}
	} else if e.Seq > d.live {
		d.live = e.Seq
	}
	d.got[e.ID]++
	if len(e.Body) == 0 {
		d.emptyBod++
	} else if !bytes.Equal(e.Body, rvBody(e.ID, len(e.Body))) {
		d.badBody++
	}
}

func TestReviewConcurrentSendAckCompact(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	s.noLimit = true
	const users, perUser = 10, 40
	people := make([][]*rvDevice, users)
	ids := make([]string, users)
	for i := range people {
		n := 1
		if i%3 == 0 {
			n = 2
		}
		for k := 0; k < n; k++ {
			c := login(t, hs.URL, fmt.Sprintf("rv1-%d", i), fmt.Sprintf("rv1-dev-%d-%d", i, k), "android", "")
			people[i] = append(people[i], &rvDevice{c: c, got: map[string]int{}})
			ids[i] = c.user
		}
	}
	var expMu sync.Mutex
	expected := make([]map[string]bool, users) // per recipient: ids the server accepted
	for i := range expected {
		expected[i] = map[string]bool{}
	}
	stop := make(chan struct{})
	var bg, senders sync.WaitGroup

	// Snapshots, lazy flushes and sweeps the whole time.
	bg.Add(1)
	go func() {
		defer bg.Done()
		for i := 0; ; i++ {
			select {
			case <-stop:
				return
			default:
			}
			switch i % 3 {
			case 0:
				if err := s.st.Compact(); err != nil {
					t.Errorf("compact: %v", err)
				}
			case 1:
				s.st.flushLazy()
			case 2:
				s.sweep(time.Now())
			}
			time.Sleep(3 * time.Millisecond)
		}
	}()
	// Receivers.
	for i := range people {
		for _, d := range people[i] {
			bg.Add(1)
			go func(d *rvDevice) {
				defer bg.Done()
				for {
					select {
					case <-stop:
						return
					default:
					}
					d.drain(1)
				}
			}(d)
		}
	}
	// A phone that signs in again in the middle (same device id): it must keep its place in both lanes.
	bg.Add(1)
	go func() {
		defer bg.Done()
		for n := 0; ; n++ {
			select {
			case <-stop:
				return
			case <-time.After(40 * time.Millisecond):
			}
			i := n % users
			d := people[i][0]
			old := d.client()
			c := login(t, hs.URL, fmt.Sprintf("rv1-%d", i), old.dev, "android", "")
			d.mu.Lock()
			d.c = c
			d.mu.Unlock()
		}
	}()
	// Senders.
	for i := range people {
		senders.Add(1)
		go func(i int) {
			defer senders.Done()
			r := rand.New(rand.NewSource(int64(i) * 7919))
			for n := 0; n < perUser; n++ {
				envs := []map[string]any{}
				batch := 1 + r.Intn(4)
				type one struct {
					id string
					to int
				}
				var sentNow []one
				for k := 0; k < batch; k++ {
					to := r.Intn(users)
					id := fmt.Sprintf("RV1-%d-%d-%d", i, n, k)
					size := 60 + r.Intn(900)
					lane := "live"
					switch r.Intn(10) {
					case 0:
						lane = "bulk"
					case 1:
						lane, size = "", 40<<10 // no lane said: bulk by its size
					}
					envs = append(envs, map[string]any{"id": id, "rcpt": ids[to], "conv": "c", "kind": 2, "lane": lane, "body": rvBody(id, size)})
					sentNow = append(sentNow, one{id, to})
				}
				var sr struct {
					Accepted []string          `json:"accepted"`
					Failed   map[string]string `json:"failed"`
				}
				if code := people[i][0].client().do("POST", "/v1/send", map[string]any{"envelopes": envs}, &sr); code != 200 {
					t.Errorf("send: %d", code)
					continue
				}
				if len(sr.Failed) > 0 {
					t.Errorf("send refused: %v", sr.Failed)
				}
				acc := map[string]bool{}
				for _, id := range sr.Accepted {
					acc[id] = true
				}
				expMu.Lock()
				for _, o := range sentNow {
					if acc[o.id] {
						expected[o.to][o.id] = true
					}
				}
				expMu.Unlock()
				if r.Intn(3) == 0 {
					time.Sleep(time.Duration(r.Intn(4)) * time.Millisecond)
				}
			}
		}(i)
	}
	senders.Wait()

	// Everything accepted must reach every device of its recipient.
	deadline := time.Now().Add(30 * time.Second)
	for {
		missing := 0
		expMu.Lock()
		for i := range people {
			for _, d := range people[i] {
				d.mu.Lock()
				for id := range expected[i] {
					if d.got[id] == 0 {
						missing++
					}
				}
				d.mu.Unlock()
			}
		}
		expMu.Unlock()
		if missing == 0 || time.Now().After(deadline) {
			break
		}
		time.Sleep(50 * time.Millisecond)
	}
	close(stop)
	bg.Wait()
	for i := range people { // one last acknowledgement from everyone, nothing else running
		for _, d := range people[i] {
			d.drain(0)
		}
	}
	total, lost, twice, bad, empty := 0, 0, 0, 0, 0
	for i := range people {
		for _, d := range people[i] {
			for id := range expected[i] {
				total++
				switch n := d.got[id]; {
				case n == 0:
					lost++
				case n > 1:
					twice++
				}
			}
			for id := range d.got {
				if !expected[i][id] {
					t.Errorf("a device got %s, which was not sent to it", id)
				}
			}
			bad += d.badBody
			empty += d.emptyBod
		}
	}
	t.Logf("copies expected %d, lost %d, twice %d, wrong body %d, empty body %d", total, lost, twice, bad, empty)
	if lost > 0 || twice > 0 || bad > 0 || empty > 0 {
		t.Fatalf("lost %d, twice %d, wrong body %d, empty body %d of %d", lost, twice, bad, empty, total)
	}
	s.st.mu.Lock()
	if err := rvLookupsLocked(s.st); err != nil {
		t.Errorf("look-ups after the run: %v", err)
	}
	waiting := 0
	for _, l := range s.st.inbox {
		waiting += len(l)
	}
	mem := rvSnapshotLocked(s.st)
	s.st.mu.Unlock()
	if waiting != 0 {
		t.Errorf("%d envelopes are still kept although every device acknowledged everything", waiting)
	}
	left := 0
	filepath.Walk(filepath.Join(dir, "envs"), func(p string, fi os.FileInfo, err error) error {
		if err == nil && !fi.IsDir() {
			left++
		}
		return nil
	})
	if left != 0 {
		t.Errorf("%d body files left behind in envs/ after everything was collected", left)
	}
	// As after a crash of the program (the disk kept everything): the journal and snapshot give the same state back.
	crash := t.TempDir()
	s.st.mu.Lock()
	rvCopyData(t, dir, crash, -1)
	s.st.mu.Unlock()
	st2, err := OpenStore(crash)
	if err != nil {
		t.Fatal(err)
	}
	defer st2.journal.Close()
	if d := rvDiff(mem, rvSnapshotLocked(st2)); d != "" {
		t.Errorf("the state after a restart is not the state in memory:\n%s", d)
	}
	if err := rvLookupsLocked(st2); err != nil {
		t.Errorf("look-ups after a restart: %v", err)
	}
}

// ---------- 2. a restart in the middle of traffic gives back exactly what was in memory ----------

func TestReviewReplayEqualsMemoryMidStream(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	s.noLimit = true
	const users = 6
	cl := make([]*client, users)
	for i := range cl {
		cl[i] = login(t, hs.URL, fmt.Sprintf("rv2-%d", i), fmt.Sprintf("rv2-dev-%d", i), "android", "")
	}
	stop := make(chan struct{})
	var wg sync.WaitGroup
	for i := range cl {
		wg.Add(1)
		go func(i int) {
			defer wg.Done()
			r := rand.New(rand.NewSource(int64(i) + 99))
			c := cl[i]
			var live, bulk int64
			for n := 0; ; n++ {
				select {
				case <-stop:
					return
				default:
				}
				switch r.Intn(12) {
				case 0, 1, 2, 3, 4:
					id := fmt.Sprintf("RV2-%d-%d", i, n)
					lane := "live"
					if r.Intn(5) == 0 {
						lane = "bulk"
					}
					rvSend(c, cl[r.Intn(users)].user, id, lane, rvBody(id, 50+r.Intn(500)))
				case 5, 6, 7:
					var in struct {
						Envelopes []envOut `json:"envelopes"`
					}
					c.do("GET", fmt.Sprintf("/v1/inbox?lanes=1&after=%d&bulk=%d&limit=20", live, bulk), nil, &in)
					for _, e := range in.Envelopes {
						if e.Lane == "bulk" {
							bulk = max(bulk, e.Seq)
						} else {
							live = max(live, e.Seq)
						}
					}
					c.do("POST", "/v1/ack", map[string]any{"upTo": live, "bulk": bulk, "lanes": true}, nil)
				case 8:
					c.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "forceReplace",
						"record": map[string]any{"recordType": "RoomMsg", "recordName": fmt.Sprintf("rv2-%d-%d", i, r.Intn(6)), "fields": map[string]any{"text": map[string]any{"value": strings.Repeat("x", r.Intn(200))}}}}}}, nil)
				case 9:
					c.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "forceDelete",
						"record": map[string]any{"recordName": fmt.Sprintf("rv2-%d-%d", i, r.Intn(6))}}}}, nil)
				case 10:
					c.do("PUT", "/v1/me/seen", map[string]any{"seen": time.Now()}, nil)
					c.do("PUT", fmt.Sprintf("/v1/blobs/RV2-blob-%d-%d", i, r.Intn(4)), rvBody("blob", 10+r.Intn(100)), nil)
				case 11:
					c.do("PUT", "/v1/me/profile", map[string]any{"name": fmt.Sprintf("P%d-%d", i, n), "pubkey": "K"}, nil)
				}
			}
		}(i)
	}
	fails := 0
	for round := 0; round < 25 && fails < 3; round++ {
		time.Sleep(25 * time.Millisecond)
		if round%4 == 3 {
			if err := s.st.Compact(); err != nil {
				t.Fatal(err)
			}
		}
		if round%5 == 2 {
			s.st.flushLazy()
		}
		// The world stops for an instant: what is in memory, and the files as they are right now.
		crash := t.TempDir()
		s.st.mu.Lock()
		mem := rvSnapshotLocked(s.st)
		lookErr := rvLookupsLocked(s.st)
		rvCopyData(t, dir, crash, -1)
		s.st.mu.Unlock()
		if lookErr != nil {
			t.Errorf("round %d: look-ups in memory: %v", round, lookErr)
			fails++
		}
		st2, err := OpenStore(crash)
		if err != nil {
			t.Fatalf("round %d: reopening: %v", round, err)
		}
		if d := rvDiff(mem, rvSnapshotLocked(st2)); d != "" {
			t.Errorf("round %d: a restart does not give back what was in memory:\n%s", round, d)
			fails++
		}
		if err := rvLookupsLocked(st2); err != nil {
			t.Errorf("round %d: look-ups after the restart: %v", round, err)
			fails++
		}
		// And every waiting message still has its body.
		for u, l := range st2.inbox {
			for _, e := range l {
				b, err := st2.body(e.Seq, e.Body)
				if err != nil || !bytes.Equal(b, rvBody(e.ID, len(b))) || len(b) != e.bodySize() {
					t.Errorf("round %d: message %s for %s lost its body after the restart (%v)", round, e.ID, u, err)
					fails++
					break
				}
			}
		}
		st2.journal.Close()
	}
	close(stop)
	wg.Wait()
}

// ---------- 3. the look-ups after a long run of random changes, including ones only an old journal could hold ----------

func TestReviewLookupsRandomOps(t *testing.T) {
	dir := t.TempDir()
	st, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	r := rand.New(rand.NewSource(20261220))
	usersN := []string{"u_a", "u_b", "u_c", "u_d", "legacy1"}
	types := []string{"Nearby", "Room", "RoomMember", "RoomMsg", "Crash", "Complaint", "ComplaintNote", "Theme"}
	pick := func(l []string) string { return l[r.Intn(len(l))] }
	seq := int64(0)
	for step := 0; step < 6000; step++ {
		st.mu.Lock()
		switch r.Intn(16) {
		case 0:
			st.write("user", User{ID: pick(usersN), Name: "n"})
		case 1, 2:
			// The same device id under another account: the API never does this, an old journal might.
			st.write("device", Device{ID: fmt.Sprintf("dev%d", r.Intn(8)), UserID: pick(usersN), Platform: "ios", Cursor: int64(r.Intn(50)), LastActive: time.Now().UTC()})
		case 3:
			st.write("undevice", fmt.Sprintf("dev%d", r.Intn(10))) // sometimes one that is not there
		case 4, 5, 6:
			f := map[string]json.RawMessage{}
			for k := 0; k < r.Intn(4); k++ {
				f[fmt.Sprintf("f%d", k)] = json.RawMessage(fmt.Sprintf(`{"value":%q}`, strings.Repeat("y", r.Intn(300))))
			}
			st.write("pub", &PubRec{Type: pick(types), ID: fmt.Sprintf("r%d", r.Intn(12)), Owner: pick(append(usersN, "anon")), Fields: f, Created: time.Now().UTC(), Modified: time.Now().UTC()})
		case 7:
			st.write("unpub", pick(types)+"|"+fmt.Sprintf("r%d", r.Intn(14)))
		case 8, 9:
			st.write("blob", BlobMeta{ID: fmt.Sprintf("blob%d", r.Intn(10)), Owner: pick(usersN), Size: int64(1 + r.Intn(5000)), Created: time.Now().UTC()})
		case 10:
			st.write("unblob", fmt.Sprintf("blob%d", r.Intn(12)))
		case 11:
			if r.Intn(6) == 0 {
				st.write("deluser", pick(usersN))
			}
		case 12, 13:
			seq++
			st.seq = seq
			id := fmt.Sprintf("E%d", seq)
			st.write("env", Envelope{Seq: seq, ID: id, Rcpt: pick(usersN), Sndr: "x", Body: rvBody(id, 20), Created: time.Now().UTC()})
		case 14:
			st.writeLazy("ack", ackOp{Device: fmt.Sprintf("dev%d", r.Intn(8)), Cursor: int64(r.Intn(int(seq) + 1)), At: time.Now().UTC(), Lanes: r.Intn(2) == 0})
			st.writeLazy("delenvs", delEnvs{Rcpt: pick(usersN), UpTo: int64(r.Intn(int(seq) + 1))})
		case 15:
			if r.Intn(40) == 0 {
				if err := st.snapshotLocked(); err != nil {
					t.Fatal(err)
				}
			}
		}
		err := rvLookupsLocked(st)
		st.mu.Unlock()
		if err != nil {
			t.Fatalf("step %d: %v", step, err)
		}
	}
	st.mu.Lock()
	mem := rvSnapshotLocked(st)
	st.mu.Unlock()
	st.journal.Close() // as after a crash: journal + last snapshot
	st2, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	if err := rvLookupsLocked(st2); err != nil {
		t.Fatalf("after a restart from the journal: %v", err)
	}
	if d := rvDiff(mem, rvSnapshotLocked(st2)); d != "" {
		t.Fatalf("restart from the journal differs from memory:\n%s", d)
	}
	if err := st2.Close(); err != nil {
		t.Fatal(err)
	}
	st3, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	defer st3.journal.Close()
	if err := rvLookupsLocked(st3); err != nil {
		t.Fatalf("after a restart from the snapshot: %v", err)
	}
	if d := rvDiff(mem, rvSnapshotLocked(st3)); d != "" {
		t.Fatalf("restart from the snapshot differs from memory:\n%s", d)
	}
}

// ---------- 4. "on the disk before anyone is answered or notified" ----------

// After a power cut that lost a journal line but not the body file written for it, the next message that gets the
// same number is delivered with the OLD body when both happen to be the same length (stash only compares sizes).
func TestReviewStaleBodyAfterPowerCut(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	c := login(t, hs.URL, "chitra", "c1", "android", "")
	fi, _ := os.Stat(filepath.Join(dir, "journal.log"))
	durable := fi.Size()
	if code, acc := rvSend(b, a.user, "RV4-old", "live", rvBody("RV4-old", 300)); code != 200 || len(acc) != 1 {
		t.Fatalf("send: %d", code)
	}
	crash := t.TempDir()
	s.st.mu.Lock()
	rvCopyData(t, dir, crash, durable) // the journal line of RV4-old was not flushed; its body file is there
	s.st.mu.Unlock()
	hs.Close()
	_, hs2, _ := newTestServer(t, crash)
	a.base, c.base = hs2.URL, hs2.URL
	want := rvBody("RV4-new", 300)
	if code, acc := rvSend(c, a.user, "RV4-new", "live", want); code != 200 || len(acc) != 1 {
		t.Fatalf("send after the restart: %d", code)
	}
	var in auditLane
	a.do("GET", "/v1/inbox?lanes=1&lane=live&after=0&limit=200", nil, &in)
	if len(in.Envelopes) != 1 || in.Envelopes[0].ID != "RV4-new" {
		t.Fatalf("inbox after the restart: %+v", in.Envelopes)
	}
	if !bytes.Equal(in.Envelopes[0].Body, want) {
		old := bytes.Equal(in.Envelopes[0].Body, rvBody("RV4-old", 300))
		t.Fatalf("RV4-new was delivered with the wrong body (it is the body of the lost RV4-old: %v)", old)
	}
}

// ---------- 5. a power cut right after an acknowledgement that deleted messages (lazy "ack" + "delenvs") ----------

func TestReviewLazyDeleteThenPowerCut(t *testing.T) {
	for _, tc := range []struct {
		name     string
		snapshot bool // were the messages already only in the snapshot (their journal lines gone)?
	}{{"journal still has the messages", false}, {"messages only in the snapshot", true}} {
		t.Run(tc.name, func(t *testing.T) {
			dir := t.TempDir()
			s, hs, _ := newTestServer(t, dir)
			a := login(t, hs.URL, "asha", "a1", "android", "")
			b := login(t, hs.URL, "bala", "b1", "android", "")
			for i := 1; i <= 4; i++ {
				id := fmt.Sprintf("RV5-%d", i)
				rvSend(b, a.user, id, "live", rvBody(id, 120))
			}
			if tc.snapshot {
				if err := s.st.Compact(); err != nil {
					t.Fatal(err)
				}
			}
			s.st.flushLazy()
			fi, _ := os.Stat(filepath.Join(dir, "journal.log"))
			durable := fi.Size()
			// The phone reads three of the four and acknowledges them: the server deletes those three (lazily).
			var in auditLane
			a.do("GET", "/v1/inbox?lanes=1&lane=live&after=0&limit=3", nil, &in)
			_, top := auditIDs(in)
			if len(in.Envelopes) != 3 {
				t.Fatalf("fetch: %d", len(in.Envelopes))
			}
			a.do("POST", "/v1/ack", map[string]any{"upTo": top, "bulk": 0, "lanes": true}, nil)
			s.st.mu.Lock()
			lazy, left := s.st.lazy, len(s.st.inbox[a.user])
			s.st.mu.Unlock()
			if !lazy || left != 1 {
				t.Fatalf("setup: lazy %v, left %d", lazy, left)
			}
			// Power cut before the lazy lines are flushed. The three body files are already unlinked.
			crash := t.TempDir()
			s.st.mu.Lock()
			rvCopyData(t, dir, crash, durable)
			s.st.mu.Unlock()
			hs.Close()
			s2, hs2, _ := newTestServer(t, crash)
			a.base = hs2.URL
			s2.st.mu.Lock()
			back, cur := len(s2.st.inbox[a.user]), s2.st.devices[a.dev].Cursor
			s2.st.mu.Unlock()
			t.Logf("after the restart: %d messages on the server again, the device's place on the server is %d (the phone holds %d)", back, cur, top)
			// (a) the phone asks from its own place, as both apps do: only the unread one, whole.
			in = auditLane{}
			a.do("GET", fmt.Sprintf("/v1/inbox?lanes=1&lane=live&after=%d&limit=200", top), nil, &in)
			if len(in.Envelopes) != 1 || in.Envelopes[0].ID != "RV5-4" || !bytes.Equal(in.Envelopes[0].Body, rvBody("RV5-4", 120)) {
				t.Fatalf("asking from the phone's own place: %+v", in.Envelopes)
			}
			// (b) a phone that lost its own place asks from the server's: the three come again.
			in = auditLane{}
			a.do("GET", "/v1/inbox?lanes=1&lane=live&after=0&limit=200", nil, &in)
			empty, whole := 0, 0
			for _, e := range in.Envelopes[:len(in.Envelopes)-1] {
				switch {
				case len(e.Body) == 0:
					empty++
				case bytes.Equal(e.Body, rvBody(e.ID, 120)):
					whole++
				default:
					t.Errorf("%s came back with a wrong body", e.ID)
				}
			}
			t.Logf("asking from the server's place: %d envelopes; of the 3 already collected, %d whole and %d with an EMPTY body", len(in.Envelopes), whole, empty)
			if len(in.Envelopes) != 4 {
				t.Fatalf("expected the three collected messages again plus the unread one, got %d", len(in.Envelopes))
			}
			if last := in.Envelopes[3]; last.ID != "RV5-4" || !bytes.Equal(last.Body, rvBody("RV5-4", 120)) {
				t.Fatalf("the message the phone had NOT acknowledged came back damaged: %s, %d bytes", last.ID, len(last.Body))
			}
			if tc.snapshot && empty != 3 {
				t.Errorf("expected the 3 collected messages to come back empty in the snapshot case, got %d empty", empty)
			}
			if !tc.snapshot && whole != 3 {
				t.Errorf("expected the 3 collected messages to come back whole from the journal, got %d whole", whole)
			}
			// The next acknowledgement clears them again.
			a.do("POST", "/v1/ack", map[string]any{"upTo": top, "bulk": 0, "lanes": true}, nil)
			s2.st.mu.Lock()
			left = len(s2.st.inbox[a.user])
			s2.st.mu.Unlock()
			if left != 1 {
				t.Fatalf("%d messages left after acknowledging again, want 1", left)
			}
		})
	}
}

// ---------- 6. complaints: who can read them ----------

func rvPubSave(c *client, op, typ, name string, fields map[string]any) (int, string) {
	f := map[string]any{}
	for k, v := range fields {
		f[k] = map[string]any{"value": v}
	}
	rec := map[string]any{"recordType": typ, "fields": f}
	if name != "" {
		rec["recordName"] = name
	}
	var out struct {
		Records []struct {
			RecordName string `json:"recordName"`
		} `json:"records"`
	}
	code := c.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": op, "record": rec}}}, &out)
	if len(out.Records) > 0 {
		return code, out.Records[0].RecordName
	}
	return code, ""
}

func rvPubQuery(c *client, q map[string]any) []map[string]any {
	var out struct {
		Records []map[string]any `json:"records"`
	}
	c.do("POST", "/v1/pub/query", q, &out)
	return out.Records
}

func TestReviewComplaintPrivacyProbes(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	asha := login(t, hs.URL, "asha", "a1", "android", "")       // complains
	chitra := login(t, hs.URL, "chitra", "c1", "android", "")   // is assigned the complaint by the owner
	mallory := login(t, hs.URL, "mallory", "m1", "android", "") // has nothing to do with it
	owner := login(t, hs.URL, "owner", "o1", "ios", "")
	s.st.mu.Lock()
	s.st.write("ident", identOp{Key: "owner:" + owner.user, User: owner.user})
	s.st.mu.Unlock()
	anon := &client{t: t, base: hs.URL}
	code, cid := rvPubSave(asha, "create", "Complaint", "", map[string]any{"user": asha.user, "name": "Asha", "cat": "Abuse / safety", "text": "SECRET-TEXT"})
	if code != 200 || cid == "" {
		t.Fatalf("complaint: %d", code)
	}
	code, nid := rvPubSave(owner, "create", "ComplaintNote", "", map[string]any{"complaint": cid, "user": asha.user, "assignee": chitra.user, "note": "SECRET-NOTE", "status": "Open"})
	if code != 200 {
		t.Fatalf("note: %d", code)
	}

	t.Run("people involved can read", func(t *testing.T) {
		for who, c := range map[string]*client{"the complainant": asha, "the assignee": chitra, "the owner": owner} {
			if n := len(rvPubQuery(c, map[string]any{"recordType": "Complaint"})); n != 1 {
				t.Errorf("%s sees %d complaints, want 1", who, n)
			}
			if n := len(rvPubQuery(c, map[string]any{"recordType": "ComplaintNote", "eq": map[string]any{"complaint": cid}})); n != 1 {
				t.Errorf("%s sees %d notes, want 1", who, n)
			}
		}
		// What the Android app asks: my complaints, by my id.
		if n := len(rvPubQuery(asha, map[string]any{"recordType": "Complaint", "eq": map[string]any{"user": asha.user}})); n != 1 {
			t.Errorf("the complainant's own list (eq user) has %d, want 1", n)
		}
	})

	t.Run("an outsider cannot read through any filter", func(t *testing.T) {
		for who, c := range map[string]*client{"another member": mallory, "someone not signed in": anon} {
			for name, q := range map[string]map[string]any{
				"plain":         {"recordType": "Complaint", "limit": 500},
				"ids":           {"recordType": "Complaint", "ids": []string{cid}},
				"keys":          {"recordType": "Complaint", "keys": []string{"text"}},
				"eq user":       {"recordType": "Complaint", "eq": map[string]any{"user": asha.user}},
				"eq text":       {"recordType": "Complaint", "eq": map[string]any{"text": "SECRET-TEXT"}},
				"since":         {"recordType": "Complaint", "since": 1},
				"before":        {"recordType": "Complaint", "before": time.Now().Add(time.Hour).UnixMilli()},
				"notes plain":   {"recordType": "ComplaintNote", "limit": 500},
				"notes by id":   {"recordType": "ComplaintNote", "ids": []string{nid}},
				"notes eq":      {"recordType": "ComplaintNote", "eq": map[string]any{"complaint": cid}},
				"notes eq user": {"recordType": "ComplaintNote", "eq": map[string]any{"user": asha.user}},
			} {
				if recs := rvPubQuery(c, q); len(recs) != 0 {
					t.Errorf("%s reads %d record(s) with the %q query", who, len(recs), name)
				}
			}
		}
	})

	t.Run("an outsider cannot change or delete it", func(t *testing.T) {
		for _, op := range []string{"create", "update", "forceUpdate", "forceReplace"} {
			if code, _ := rvPubSave(mallory, op, "Complaint", cid, map[string]any{"user": mallory.user, "text": "mine now"}); code != 403 {
				t.Errorf("%s on someone else's complaint: %d, want 403", op, code)
			}
			if code, _ := rvPubSave(mallory, op, "ComplaintNote", nid, map[string]any{"assignee": mallory.user}); code != 403 {
				t.Errorf("%s on someone else's note: %d, want 403", op, code)
			}
		}
		for _, id := range []string{cid, nid} {
			mallory.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "forceDelete", "record": map[string]any{"recordName": id}}}}, nil)
			anon.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "delete", "record": map[string]any{"recordName": id}}}}, nil)
		}
		if n := len(rvPubQuery(owner, map[string]any{"recordType": "Complaint"})); n != 1 {
			t.Errorf("the complaint was deleted by someone who does not own it")
		}
		if n := len(rvPubQuery(owner, map[string]any{"recordType": "ComplaintNote"})); n != 1 {
			t.Errorf("the note was deleted by someone who does not own it (%d left)", n)
		}
		if recs := rvPubQuery(asha, map[string]any{"recordType": "Complaint"}); len(recs) != 1 || !strings.Contains(fmt.Sprint(recs[0]["fields"]), "SECRET-TEXT") {
			t.Errorf("the complaint's text was changed")
		}
	})

	// Assignment is read from ANY ComplaintNote that names a person as assignee — and any signed-in account may
	// write a ComplaintNote. So whoever knows (or once knew) a complaint's record name can assign it to themselves.
	t.Run("an outsider cannot assign the complaint to themselves", func(t *testing.T) {
		if code, _ := rvPubSave(mallory, "create", "ComplaintNote", "", map[string]any{"complaint": cid, "assignee": mallory.user}); code != 200 {
			t.Skipf("the server refused the note (%d): nothing to check", code)
		}
		recs := rvPubQuery(mallory, map[string]any{"recordType": "Complaint"})
		if len(recs) != 0 {
			t.Fatalf("an account with no part in the complaint wrote a note naming itself as assignee and now reads the complaint: %v", recs[0]["fields"])
		}
	})
}

// ---------- 7. crash reports from apps that are not signed in: the cap of 500 ----------

func TestReviewAnonCrashCapCannotBeSkipped(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	s.noLimit = true
	anon := &client{t: t, base: hs.URL}
	crash := func(text string) map[string]any {
		return map[string]any{"operationType": "create", "record": map[string]any{"recordType": "Crash", "fields": map[string]any{"detail": map[string]any{"value": text}}}}
	}
	// Four reports and then one operation the server refuses: the request ends before the trimming step.
	bad := map[string]any{"operationType": "create", "record": map[string]any{"recordType": "Nearby", "fields": map[string]any{}}}
	for i := 0; i < 250; i++ {
		anon.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{crash("a"), crash("b"), crash("c"), crash("d"), bad}}, nil)
	}
	s.st.mu.Lock()
	n := 0
	for _, p := range s.st.pubByType["Crash"] {
		if p.Owner == "anon" {
			n++
		}
	}
	s.st.mu.Unlock()
	if n > pubMaxAnon {
		t.Errorf("%d crash reports from apps that are not signed in are kept; the cap is %d (each request carried 4 reports and one refused operation, which skips the trimming)", n, pubMaxAnon)
	}

	// What it leads to: all public records together have one ceiling, so a stranger can fill it and nobody can post
	// in a room any more — and the trimming that would make room only runs after a successful anonymous save.
	s.pubMax = s.st.pubBytes + (200 << 10)                  // 200 KB of room left
	for _, size := range []int{30 << 10, 4 << 10, 400, 1} { // big ones first, then smaller, until nothing fits
		for i := 0; i < 60; i++ {
			text := strings.Repeat("x", size)
			if anon.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{crash(text), crash(text), crash(text), crash(text), bad}}, nil) == 507 {
				break
			}
		}
	}
	member := login(t, hs.URL, "asha", "a1", "android", "")
	if code, _ := rvPubSave(member, "create", "RoomMsg", "", map[string]any{"room": "r1", "text": "hello everybody"}); code != 200 {
		t.Errorf("after a stranger's crash reports filled the space for public records, a signed-in member's room message is refused (%d)", code)
	}
	// An honest crash report from an app that is not signed in cannot get in either, so the trimming never runs.
	if code := anon.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{crash("a real crash, 300 bytes " + strings.Repeat("y", 300))}}, nil); code != 200 {
		t.Errorf("an honest anonymous crash report is refused too (%d), so nothing ever trims the pile", code)
	}
	s.st.mu.Lock()
	n = 0
	for _, p := range s.st.pubByType["Crash"] {
		if p.Owner == "anon" {
			n++
		}
	}
	free := s.pubMax - s.st.pubBytes
	s.st.mu.Unlock()
	t.Logf("anonymous crash reports kept at the end: %d; room left for all public records: %d bytes", n, free)
}

// ---------- 8. the file space of one account ----------

func TestReviewFileSpaceCannotBeSkipped(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	a := login(t, hs.URL, "asha", "a1", "android", "")
	s.blobUserMax = 10_000
	onDisk := func() (n int64) {
		list, _ := os.ReadDir(filepath.Join(dir, "blobs"))
		for _, e := range list {
			if fi, err := e.Info(); err == nil {
				n += fi.Size()
			}
		}
		return
	}
	t.Run("unfinished resumable uploads", func(t *testing.T) {
		for i := 0; i < 10; i++ {
			if code := a.do("PUT", fmt.Sprintf("/v1/blobs/RV8-part-%d/r?offset=0", i), bytes.Repeat([]byte("p"), 4000), nil); code != 200 {
				t.Logf("piece %d: %d", i, code)
			}
		}
		if n := onDisk(); n > 10_000 {
			t.Errorf("an account allowed 10,000 bytes holds %d bytes of unfinished resumable uploads on the server's disk (they are not counted, and stay for 2 days)", n)
		}
	})
	t.Run("a resumable upload that ends past the space", func(t *testing.T) {
		for i, last := range []string{"", "", "&last=1"} {
			a.do("PUT", fmt.Sprintf("/v1/blobs/RV8-three/r?offset=%d%s", i*4000, last), bytes.Repeat([]byte("q"), 4000), nil)
		}
		s.st.mu.Lock()
		used := s.st.blobByOwner[a.user]
		s.st.mu.Unlock()
		if used > 10_000 {
			t.Errorf("finished files of the account add up to %d, the space is 10,000 (each piece is checked alone, the whole never)", used)
		}
	})
	t.Run("uploads at the same moment", func(t *testing.T) {
		b := login(t, hs.URL, "bala", "b1", "android", "")
		var wg sync.WaitGroup
		gate := make(chan struct{})
		for i := 0; i < 8; i++ {
			wg.Add(1)
			go func(i int) {
				defer wg.Done()
				pr, pw := io.Pipe()
				go func() {
					pw.Write(bytes.Repeat([]byte("z"), 2000))
					<-gate // all eight have passed the check before any of them finishes
					pw.Write(bytes.Repeat([]byte("z"), 2000))
					pw.Close()
				}()
				req, _ := http.NewRequest("PUT", hs.URL+fmt.Sprintf("/v1/blobs/RV8-same-%d", i), pr)
				req.ContentLength = 4000
				req.Header.Set("Authorization", "Bearer "+b.token)
				resp, err := http.DefaultClient.Do(req)
				if err == nil {
					resp.Body.Close()
				}
			}(i)
		}
		time.Sleep(300 * time.Millisecond)
		close(gate)
		wg.Wait()
		s.st.mu.Lock()
		used := s.st.blobByOwner[b.user]
		s.st.mu.Unlock()
		if used > 10_000 {
			t.Errorf("eight uploads started together: the account now keeps %d bytes, its space is 10,000 (the space is checked before the upload and not again when it is kept)", used)
		}
	})
}

// A disk with nothing free reports 0 free bytes — which the checks read as "unknown" and let everything through.
func TestReviewFullDiskIsNotUnknown(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	s.freeMu.Lock()
	s.freeAt, s.freeLast = time.Now().Add(time.Hour), 0 // statfs says: 0 bytes available
	s.freeMu.Unlock()
	if code := a.do("PUT", "/v1/blobs/RV8-full-disk", []byte("data"), nil); code == 200 {
		t.Errorf("a file was accepted with 0 bytes free on the disk (0 is taken to mean \"unknown\")")
	}
	if code, _ := rvSend(a, b.user, "RV8-full-msg", "live", []byte("hi")); code == 200 {
		t.Errorf("a message was accepted with 0 bytes free on the disk")
	}
}

// ---------- 9. the request limit ----------

func TestReviewLimiter(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	s.limiter = newLimiter(20, 120) // the real server's numbers

	// An office behind one address: 40 phones sign in in the same second.
	ok, slow := 0, 0
	for i := 0; i < 40; i++ {
		code := (&client{t: t, base: hs.URL}).do("POST", "/v1/login", map[string]any{"provider": "dev", "idToken": fmt.Sprintf("office-%d", i),
			"device": map[string]any{"id": fmt.Sprintf("office-dev-%d", i), "platform": "android"}}, nil)
		switch code {
		case 200:
			ok++
		case 429:
			slow++
		}
	}
	t.Logf("40 sign-ins at once from one address: %d accepted, %d told to slow down (then 2 a second)", ok, slow)
	if ok < 12 || ok > 14 {
		t.Errorf("expected about 12 sign-ins from one address before the limit, got %d", ok)
	}
	// The address is now used up. People already signed in on the same address must not notice.
	for i := 0; i < 60; i++ {
		if code := a.do("GET", "/v1/inbox", nil, nil); code != 200 {
			t.Fatalf("a signed-in phone was refused (%d) because others on its address used the address's allowance", code)
		}
	}
	// …and one signed-in phone using up its own allowance does not slow another one down.
	refused := 0
	for i := 0; i < 200; i++ {
		if a.do("GET", "/v1/inbox", nil, nil) == 429 {
			refused++
		}
	}
	if refused == 0 {
		t.Errorf("a signed-in phone made 260 requests in a burst and was never slowed")
	}
	if code := b.do("GET", "/v1/inbox", nil, nil); code != 200 {
		t.Errorf("another signed-in phone on the same address was refused (%d)", code)
	}
	// A signed-out token counts with the address again (so it cannot be used for a fresh allowance).
	b.do("POST", "/v1/logout", nil, nil)
	if code := b.do("GET", "/v1/inbox", nil, nil); code != 429 && code != 401 {
		t.Errorf("a signed-out token: %d", code)
	}

	// IPv6: one home or mobile connection (/64) is one address; IPv4 stays per address.
	for _, c := range []struct {
		a, b string
		same bool
	}{
		{"[2001:db8:1:2:aaaa::1]:5000", "[2001:db8:1:2:bbbb:cccc:dddd:9]:6000", true},
		{"[2001:db8:1:2::1]:5000", "[2001:db8:1:3::1]:5000", false},
		{"10.0.0.1:1", "10.0.0.2:1", false},
		{"10.0.0.1:1", "10.0.0.1:2", true},
	} {
		x, y := limitIP(&http.Request{RemoteAddr: c.a}), limitIP(&http.Request{RemoteAddr: c.b})
		if (x == y) != c.same {
			t.Errorf("limitIP(%s)=%s, limitIP(%s)=%s: same=%v, want %v", c.a, x, c.b, y, x == y, c.same)
		}
	}
}

// ---------- 10. vault: an upload that does not say its size ----------

func TestReviewVaultChunkedReplace(t *testing.T) {
	dir := t.TempDir()
	if diskFree(dir) < 6<<30 {
		t.Skip("needs 6 GB free on the test disk (the vault always leaves 3 GB)")
	}
	t.Setenv("RELAY_VAULT_KEY", "review-setup-key")
	_, hs, _ := newTestServer(t, dir)
	var v struct{ Vault, Access string }
	if code := (&client{t: t, base: hs.URL}).do("POST", "/v1/vault/new", map[string]any{"name": "Review", "quotaGB": 1, "setupKey": "review-setup-key"}, &v); code != 200 {
		t.Fatalf("vault: %d", code)
	}
	// The vault (1 GB) already holds one backup of almost 1 GB (a file with a hole: it takes no real space).
	old := filepath.Join(dir, "vault", v.Vault, "f", "phone.itbackup")
	f, err := os.Create(old)
	if err != nil {
		t.Fatal(err)
	}
	if err := f.Truncate(1<<30 - 1<<20); err != nil {
		t.Fatal(err)
	}
	f.Close()
	put := func(chunked bool) int {
		body := bytes.Repeat([]byte("B"), 2<<20) // the new backup: 2 MB, replacing the old one under the same name
		req, _ := http.NewRequest("PUT", hs.URL+"/v1/vault/"+v.Vault+"/f/phone.itbackup", io.MultiReader(bytes.NewReader(body)))
		if chunked {
			req.ContentLength = -1
		} else {
			req.ContentLength = int64(len(body))
		}
		req.Header.Set("X-Vault-Access", v.Access)
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer resp.Body.Close()
		io.Copy(io.Discard, resp.Body)
		return resp.StatusCode
	}
	chunked := put(true)
	known := put(false)
	t.Logf("replacing a 1023 MB file with a 2 MB one in a 1 GB vault: without a stated size %d, with a stated size %d", chunked, known)
	if known != 200 {
		t.Fatalf("the control upload (size stated) failed: %d", known)
	}
	if chunked != 200 {
		t.Errorf("the same upload without a stated size was refused (%d): the room left is worked out without taking off the file it replaces", chunked)
	}
}

// ---------- 11. large sends: only four at a time ----------

func TestReviewBigSendGateCanBeHeld(t *testing.T) {
	if testing.Short() {
		t.Skip("takes 20 seconds")
	}
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	slow := login(t, hs.URL, "slow", "s1", "android", "")
	host := strings.TrimPrefix(hs.URL, "http://")
	// Four connections that announce a 2 MB send and then send almost nothing (a phone on a dead-slow line, or on purpose).
	for i := 0; i < 4; i++ {
		conn, err := net.Dial("tcp", host)
		if err != nil {
			t.Fatal(err)
		}
		defer conn.Close()
		fmt.Fprintf(conn, "POST /v1/send HTTP/1.1\r\nHost: %s\r\nAuthorization: Bearer %s\r\nContent-Type: application/json\r\nContent-Length: %d\r\n\r\n{\"envelopes\":[", host, slow.token, 2<<20)
	}
	deadline := time.Now().Add(5 * time.Second)
	// One account now holds at most bigSendPerUser places, however many connections it opens.
	for len(s.bigSendGate()) < bigSendPerUser {
		if time.Now().After(deadline) {
			t.Fatalf("only %d of the %d places one account may hold were taken", len(s.bigSendGate()), bigSendPerUser)
		}
		time.Sleep(10 * time.Millisecond)
	}
	// A small message still goes.
	if code, _ := rvSend(a, b.user, "RV11-small", "live", []byte("hi")); code != 200 {
		t.Errorf("a small message during the hold-up: %d", code)
	}
	// A real large send (history for a new device: two 700 KB pieces) from somebody else.
	envs := []map[string]any{}
	for k := 0; k < 2; k++ {
		id := fmt.Sprintf("RV11-big-%d", k)
		envs = append(envs, map[string]any{"id": id, "rcpt": b.user, "conv": "c", "kind": 2, "lane": "bulk", "body": rvBody(id, 700<<10)})
	}
	t0 := time.Now()
	code := a.do("POST", "/v1/send", map[string]any{"envelopes": envs}, nil)
	took := time.Since(t0).Round(100 * time.Millisecond)
	if code != 200 {
		t.Errorf("four connections that send nothing kept everybody's large sends out: another person's 1.9 MB send got %d after %v (nothing limits how long a large send may take to arrive)", code, took)
	}
}

// ---------- 12. answers: reused compressors and buffers ----------

func TestReviewAnswersUnderLoad(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	s.noLimit = true
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	sizes := []int{1, 10, 300, 700, 2000, 9000, 70_000, 400_000}
	var seqs []int64
	for i, n := range sizes {
		id := fmt.Sprintf("RV12-%d", i)
		if code, acc := rvSend(b, a.user, id, "live", rvBody(id, n)); code != 200 || len(acc) != 1 {
			t.Fatalf("send: %d", code)
		}
	}
	s.st.mu.Lock()
	for _, e := range s.st.inbox[a.user] {
		seqs = append(seqs, e.Seq)
	}
	s.st.mu.Unlock()
	var wg sync.WaitGroup
	var checked, zipped, plain atomic.Int64
	for g := 0; g < 12; g++ {
		wg.Add(1)
		go func(g int) {
			defer wg.Done()
			r := rand.New(rand.NewSource(int64(g)))
			for n := 0; n < 60; n++ {
				after := int64(0)
				if k := r.Intn(len(seqs) + 2); k > 0 {
					if k > len(seqs) {
						after = seqs[len(seqs)-1] // nothing new: the short answer
					} else {
						after = seqs[k-1]
					}
				}
				limit := 1 + r.Intn(8)
				hdr := map[string]string{"Accept-Encoding": "gzip"}
				if r.Intn(5) == 0 {
					hdr = nil // an app that does not take gzip
				}
				req, _ := http.NewRequest("GET", fmt.Sprintf("%s/v1/inbox?after=%d&limit=%d", hs.URL, after, limit), nil)
				req.Header.Set("Authorization", "Bearer "+a.token)
				tr := &http.Transport{DisableCompression: true}
				for k, v := range hdr {
					req.Header.Set(k, v)
				}
				resp, err := tr.RoundTrip(req)
				if err != nil {
					t.Errorf("request: %v", err)
					return
				}
				raw, _ := io.ReadAll(resp.Body)
				resp.Body.Close()
				tr.CloseIdleConnections()
				body := raw
				if enc := resp.Header.Get("Content-Encoding"); enc == "gzip" {
					if hdr == nil {
						t.Errorf("a gzip answer for an app that did not ask for it")
					}
					zr, err := gzip.NewReader(bytes.NewReader(raw))
					if err != nil {
						t.Errorf("bad gzip: %v", err)
						return
					}
					if body, err = io.ReadAll(zr); err != nil {
						t.Errorf("cut-off gzip: %v", err)
						return
					}
					zipped.Add(1)
					if len(body) < 1024 {
						t.Errorf("a %d-byte answer was compressed", len(body))
					}
				} else {
					plain.Add(1)
					if enc != "" {
						t.Errorf("content-encoding %q", enc)
					}
					if hdr != nil && len(body) >= 1024 {
						t.Errorf("a %d-byte answer was not compressed for an app that takes gzip", len(body))
					}
				}
				if ct := resp.Header.Get("Content-Type"); ct != "application/json" {
					t.Errorf("content-type %q", ct)
				}
				var in struct {
					Envelopes []envOut `json:"envelopes"`
				}
				if err := json.Unmarshal(body, &in); err != nil {
					t.Errorf("answer is not JSON (%d bytes): %v", len(body), err)
					return
				}
				var want []int64
				total := 0
				for i, q := range seqs {
					if q > after && len(want) < limit && (len(want) == 0 || total+sizes[i] <= maxOldBytes) {
						want = append(want, q)
						total += sizes[i]
					}
				}
				if len(in.Envelopes) != len(want) {
					t.Errorf("after=%d limit=%d: %d envelopes, want %d", after, limit, len(in.Envelopes), len(want))
				}
				for _, e := range in.Envelopes {
					if !bytes.Equal(e.Body, rvBody(e.ID, len(e.Body))) || len(e.Body) == 0 {
						t.Errorf("%s arrived with a damaged body (%d bytes)", e.ID, len(e.Body))
					}
				}
				checked.Add(1)
			}
		}(g)
	}
	wg.Wait()
	t.Logf("%d answers checked: %d compressed, %d plain", checked.Load(), zipped.Load(), plain.Load())
}

// ---------- 13. forgetting old devices ----------

func TestReviewSweepKeepsPhonesInUse(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	a := login(t, hs.URL, "asha", "a-phone", "android", "")
	a2 := login(t, hs.URL, "asha", "a-tablet", "android", "")
	b := login(t, hs.URL, "bala", "b-phone", "android", "")
	age := func(c *client, days int) {
		s.st.mu.Lock()
		d := *s.st.devices[c.dev]
		d.LastActive = time.Now().Add(-time.Duration(days) * 24 * time.Hour)
		s.st.write("device", d)
		s.st.mu.Unlock()
	}
	// A phone last counted 179 days ago that does nothing but hold a request open: that alone keeps it.
	age(a, 179)
	if code := a.do("GET", "/v1/inbox?wait=0", nil, nil); code != 200 {
		t.Fatal(code)
	}
	// A tablet nobody opened for 181 days, and a phone used a minute ago.
	age(a2, 181)
	s.sweep(time.Now().Add(48 * time.Hour))
	s.st.mu.Lock()
	_, phone := s.st.devices[a.dev]
	_, tablet := s.st.devices[a2.dev]
	_, other := s.st.devices[b.dev]
	lookErr := rvLookupsLocked(s.st)
	s.st.mu.Unlock()
	if !phone {
		t.Errorf("a phone that was holding a request open was forgotten")
	}
	if tablet {
		t.Errorf("a tablet unused for 181 days was kept")
	}
	if !other {
		t.Errorf("another person's phone was forgotten")
	}
	if lookErr != nil {
		t.Error(lookErr)
	}
	if code := a.do("GET", "/v1/inbox", nil, nil); code != 200 {
		t.Errorf("the phone in use was signed out by the sweep (%d)", code)
	}
	if code := a2.do("GET", "/v1/inbox", nil, nil); code != 401 {
		t.Errorf("the forgotten tablet's session still works (%d)", code)
	}
	// Nothing waiting for the person is lost by forgetting the tablet, and the tablet can sign in again and read on.
	rvSend(b, a.user, "RV13-1", "live", []byte("still here"))
	a3 := login(t, hs.URL, "asha", "a-tablet", "android", "")
	var in auditLane
	a3.do("GET", "/v1/inbox?lanes=1&lane=live&after=0&limit=200", nil, &in)
	if ids, _ := auditIDs(in); len(ids) != 1 {
		t.Errorf("the tablet signing in again reads %v", ids)
	}
	// It all survives a restart (the "undevice" line, and the lazy line that refreshed the phone).
	s.st.flushLazy()
	crash := t.TempDir()
	s.st.mu.Lock()
	mem := rvSnapshotLocked(s.st)
	rvCopyData(t, dir, crash, -1)
	s.st.mu.Unlock()
	st2, err := OpenStore(crash)
	if err != nil {
		t.Fatal(err)
	}
	defer st2.journal.Close()
	if d := rvDiff(mem, rvSnapshotLocked(st2)); d != "" {
		t.Errorf("after a restart:\n%s", d)
	}
}

// ---------- 14. signing in again: the other ways a device can come back ----------

func TestReviewSignInAgainPaths(t *testing.T) {
	_, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a-phone", "android", "")
	b := login(t, hs.URL, "bala", "b-phone", "android", "")
	send := func(id, lane string) {
		t.Helper()
		if code, acc := rvSend(b, a.user, id, lane, []byte("x-"+id)); code != 200 || len(acc) != 1 {
			t.Fatalf("send %s: %d", id, code)
		}
	}
	fetch := func(c *client, q string) (ids []string, top int64) {
		var in auditLane
		c.do("GET", "/v1/inbox?"+q, nil, &in)
		return auditIDs(in)
	}
	// An older app (one place for everything) reads and acknowledges.
	send("RV14-live-1", "live")
	send("RV14-bulk-2", "bulk")
	ids, x := fetch(a, "after=0&limit=200")
	if len(ids) != 2 {
		t.Fatalf("old app: %v", ids)
	}
	a.do("POST", "/v1/ack", map[string]any{"upTo": x}, nil)
	// More arrives; the app is updated (lanes) and signs in again with the same device id.
	send("RV14-bulk-3", "bulk")
	send("RV14-live-4", "live")
	a2 := login(t, hs.URL, "asha", a.dev, "android", "")
	ids, top := fetch(a2, fmt.Sprintf("lanes=1&lane=live&after=%d&limit=200", x))
	if len(ids) != 1 || ids[0] != "RV14-live-4" {
		t.Fatalf("live lane after the update: %v", ids)
	}
	// The apps start the bulk lane at the place they had (bulkSeq = seq) and say so.
	a2.do("POST", "/v1/ack", map[string]any{"upTo": top, "bulk": x, "lanes": true}, nil)
	if ids, _ = fetch(a2, fmt.Sprintf("lanes=1&lane=bulk&after=%d&bulk=%d&limit=200", top, x)); len(ids) != 1 || ids[0] != "RV14-bulk-3" {
		t.Errorf("bulk lane after the update (place given): %v, want [RV14-bulk-3]", ids)
	}
	// …and when the app gives no bulk place, the server's own must not skip the unread bulk item either.
	if ids, _ = fetch(a2, fmt.Sprintf("lanes=1&lane=bulk&after=%d&limit=200", top)); len(ids) != 1 || ids[0] != "RV14-bulk-3" {
		t.Errorf("bulk lane after the update (server's place): %v, want [RV14-bulk-3]", ids)
	}
	// A brand-new second device gets everything still waiting, in both lanes, and holds it until it has acknowledged.
	send("RV14-live-5", "live")
	send("RV14-bulk-6", "bulk")
	n := login(t, hs.URL, "asha", "a-new-tablet", "android", "")
	_, top5 := fetch(a2, fmt.Sprintf("lanes=1&lane=live&after=%d&limit=200", top))
	_, top6 := fetch(a2, fmt.Sprintf("lanes=1&lane=bulk&after=%d&bulk=%d&limit=200", top5, x))
	a2.do("POST", "/v1/ack", map[string]any{"upTo": top5, "bulk": top6, "lanes": true}, nil) // the first device has everything now
	live, _ := fetch(n, "lanes=1&lane=live&limit=200")
	bulk, _ := fetch(n, "lanes=1&lane=bulk&limit=200")
	if fmt.Sprint(live) != "[RV14-live-5]" || fmt.Sprint(bulk) != "[RV14-bulk-3 RV14-bulk-6]" {
		t.Errorf("a new device reads live %v and bulk %v; want [RV14-live-5] and [RV14-bulk-3 RV14-bulk-6] (the first device's acknowledgement must not delete what the new one has not read)", live, bulk)
	}
}

// ---------- 16. the space one account has for public records: exactly at the edge, create and update ----------

func TestReviewPubQuotaEdges(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	save := func(op, name, text string) int {
		code, _ := rvPubSave(a, op, "RoomMsg", name, map[string]any{"text": text})
		return code
	}
	if save("create", "rv16-a", strings.Repeat("a", 1000)) != 200 {
		t.Fatal("first save")
	}
	s.st.mu.Lock()
	one := s.st.pubByOwner[a.user]
	s.st.mu.Unlock()
	s.pubUserMax = 2*one + 10 // room for two such records and ten bytes
	if code := save("create", "rv16-b", strings.Repeat("b", 1000)); code != 200 {
		t.Errorf("a second record that fits was refused (%d)", code)
	}
	if code := save("create", "rv16-c", "c"); code != 413 {
		t.Errorf("a third record past the space was accepted (%d)", code)
	}
	// Replacing a record with one of the same size is not "more".
	if code := save("forceReplace", "rv16-a", strings.Repeat("A", 1000)); code != 200 {
		t.Errorf("replacing a record with one of the same size was refused (%d)", code)
	}
	// Growing by exactly the ten bytes left is allowed; one more is not.
	if code := save("forceReplace", "rv16-a", strings.Repeat("A", 1010)); code != 200 {
		t.Errorf("growing to exactly the limit was refused (%d)", code)
	}
	if code := save("forceReplace", "rv16-b", strings.Repeat("b", 1001)); code != 413 {
		t.Errorf("growing one byte past the limit was accepted (%d)", code)
	}
	// An update that adds a field is counted with what the record already holds.
	if code, _ := rvPubSave(a, "update", "RoomMsg", "rv16-b", map[string]any{"more": strings.Repeat("m", 500)}); code != 413 {
		t.Errorf("an update that adds 500 bytes past the limit was accepted (%d)", code)
	}
	// Deleting gives the space back.
	a.do("POST", "/v1/pub/save", map[string]any{"operations": []map[string]any{{"operationType": "forceDelete", "record": map[string]any{"recordName": "rv16-a"}}}}, nil)
	if code := save("create", "rv16-d", strings.Repeat("d", 900)); code != 200 {
		t.Errorf("after deleting a record its space was not given back (%d)", code)
	}
	s.st.mu.Lock()
	err := rvLookupsLocked(s.st)
	used := s.st.pubByOwner[a.user]
	s.st.mu.Unlock()
	if err != nil {
		t.Error(err)
	}
	if used > s.pubUserMax {
		t.Errorf("the account holds %d bytes of public records, its space is %d", used, s.pubUserMax)
	}
}

// ---------- measurement (RV_MEM=1): how much memory do public records at their ceiling really take? ----------

func TestReviewPubCeilingMemory(t *testing.T) {
	if os.Getenv("RV_MEM") == "" {
		t.Skip("set RV_MEM=1 to measure")
	}
	heap := func() uint64 {
		var m runtimeMem
		readMem(&m)
		return m.HeapAlloc
	}
	for _, tc := range []struct {
		name string
		size int
	}{{"31 KB crash reports", 31 << 10}, {"300-byte room messages", 300}} {
		st, err := OpenStore(t.TempDir())
		if err != nil {
			t.Fatal(err)
		}
		gc()
		before := heap()
		ceiling := int64(256 << 20)
		text := strings.Repeat("x", tc.size)
		n := 0
		for st.pubBytes < ceiling {
			n++
			// As apply() does it: the record is decoded from its journal line.
			line, _ := json.Marshal(&PubRec{Type: "RoomMsg", ID: randID(16), Owner: "u_" + randID(15),
				Fields: map[string]json.RawMessage{"room": json.RawMessage(`{"value":"r1"}`), "text": json.RawMessage(fmt.Sprintf(`{"value":%q}`, text))}, Created: time.Now().UTC(), Modified: time.Now().UTC()})
			var p PubRec
			json.Unmarshal(line, &p)
			st.setPub(&p)
		}
		gc()
		live := heap() - before
		// A snapshot (every time the journal passes 32 MB, and once a day for the backup).
		var peak atomic.Uint64
		stop := make(chan struct{})
		go func() {
			for {
				select {
				case <-stop:
					return
				default:
				}
				if h := heap(); h > peak.Load() {
					peak.Store(h)
				}
				time.Sleep(2 * time.Millisecond)
			}
		}()
		t0 := time.Now()
		if err := st.Compact(); err != nil {
			t.Fatal(err)
		}
		took := time.Since(t0)
		close(stop)
		fi, _ := os.Stat(filepath.Join(st.dir, "snapshot.json"))
		t.Logf("%s: %d records counted as %d MB take %d MB of memory; one snapshot took %v with the lock held, peaked at %d MB of heap, and wrote a %d MB file",
			tc.name, n, st.pubBytes>>20, live>>20, took.Round(10*time.Millisecond), (peak.Load()-before)>>20, fi.Size()>>20)
		st.journal.Close()
		st.reset()
		gc()
	}
}

// ---------- 17. shutting down in the middle of sends: whatever was answered "accepted" is there afterwards ----------

func TestReviewAcceptedSurvivesClose(t *testing.T) {
	for round := 0; round < 5; round++ {
		dir := t.TempDir()
		s, hs, _ := newTestServer(t, dir)
		s.noLimit = true
		const n = 8
		cl := make([]*client, n)
		for i := range cl {
			cl[i] = login(t, hs.URL, fmt.Sprintf("rv17-%d", i), fmt.Sprintf("rv17-dev-%d", i), "android", "")
		}
		var mu sync.Mutex
		accepted := map[string]string{} // id -> recipient
		var wg sync.WaitGroup
		stop := make(chan struct{})
		for i := range cl {
			wg.Add(1)
			go func(i int) {
				defer wg.Done()
				for k := 0; ; k++ {
					select {
					case <-stop:
						return
					default:
					}
					id := fmt.Sprintf("RV17-%d-%d-%d", round, i, k)
					to := cl[(i+1+k)%n].user
					if code, acc := rvSend(cl[i], to, id, "live", rvBody(id, 100)); code == 200 && len(acc) == 1 {
						mu.Lock()
						accepted[id] = to
						mu.Unlock()
					}
				}
			}(i)
		}
		time.Sleep(time.Duration(30+20*round) * time.Millisecond)
		if err := s.st.Close(); err != nil { // as main() does after its 10 seconds of grace, with requests still running
			t.Fatal(err)
		}
		time.Sleep(20 * time.Millisecond)
		close(stop)
		wg.Wait()
		hs.Close()
		st2, err := OpenStore(dir)
		if err != nil {
			t.Fatal(err)
		}
		missing := 0
		for id, to := range accepted {
			found := false
			for _, e := range st2.inbox[to] {
				if e.ID == id {
					b, err := st2.body(e.Seq, e.Body)
					found = err == nil && bytes.Equal(b, rvBody(id, 100))
				}
			}
			if !found {
				missing++
			}
		}
		st2.journal.Close()
		if missing > 0 {
			t.Fatalf("round %d: %d of %d envelopes answered \"accepted\" are not there after the shutdown", round, missing, len(accepted))
		}
	}
}

// ---------- 18. a journal write that fails half-way (disk full) must not cost the NEXT message ----------

// Not new in this change, but the disk floor was added to keep the journal writable, so it belongs here: when a
// write stops half-way, the piece stays in the file without its line end and the next good line is glued to it.
func TestReviewHalfWrittenLineCostsTheNextOne(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	// What a full disk leaves behind: the first part of a line (as TestTornJournal does, but not at the very end).
	s.st.mu.Lock()
	s.st.journal.Write([]byte(`{"op":"env","d":{"seq":99,"id":"HALF","rcpt":"x","body":"AAAA`))
	s.st.mu.Unlock()
	// Space is freed; the next message is written, flushed and answered "accepted".
	if code, acc := rvSend(b, a.user, "RV18-after", "live", []byte("I was accepted")); code != 200 || len(acc) != 1 {
		t.Fatalf("send: %d", code)
	}
	hs.Close()
	s.st.journal.Close()
	st2, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	defer st2.journal.Close()
	if n := len(st2.inbox[a.user]); n != 1 {
		t.Fatalf("after a restart the accepted message is gone (%d waiting): its journal line was glued to the half-written one before it", n)
	}
}

// ---------- measurement (RV_MEASURE=1): with the real disk and nothing held back, how often does the recipient hold a
// message before its journal line is flushed? ----------

// ---------- 19. complaints, second round (the hand-over rule of the newer commit) ----------

func TestReviewComplaintHandOver(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	asha := login(t, hs.URL, "asha", "a1", "android", "")
	chitra := login(t, hs.URL, "chitra", "c1", "android", "")
	dev := login(t, hs.URL, "dev", "d1", "android", "")
	m1 := login(t, hs.URL, "mallory", "m1", "android", "")
	m2 := login(t, hs.URL, "mallory-2", "m2", "android", "")
	owner := login(t, hs.URL, "owner", "o1", "ios", "")
	s.st.mu.Lock()
	s.st.write("ident", identOp{Key: "owner:" + owner.user, User: owner.user})
	s.st.mu.Unlock()
	_, cid := rvPubSave(asha, "create", "Complaint", "", map[string]any{"user": asha.user, "text": "SECRET-TEXT"})
	sees := func(c *client) bool { return len(rvPubQuery(c, map[string]any{"recordType": "Complaint"})) == 1 }
	// Two accounts that name each other, and one that names a real reader, get nothing.
	rvPubSave(m1, "create", "ComplaintNote", "", map[string]any{"complaint": cid, "assignee": m2.user})
	rvPubSave(m2, "create", "ComplaintNote", "", map[string]any{"complaint": cid, "assignee": m1.user})
	rvPubSave(m1, "create", "ComplaintNote", "", map[string]any{"complaint": cid, "assignee": asha.user, "user": m1.user})
	if sees(m1) || sees(m2) {
		t.Errorf("two outsiders who named each other in notes can read the complaint")
	}
	// The owner hands it to chitra, chitra hands it on to dev: both read it, in whatever order the notes are looked at.
	rvPubSave(owner, "create", "ComplaintNote", "", map[string]any{"complaint": cid, "user": asha.user, "assignee": chitra.user, "note": "please look"})
	rvPubSave(chitra, "create", "ComplaintNote", "", map[string]any{"complaint": cid, "user": asha.user, "assignee": dev.user, "note": "over to you"})
	for i := 0; i < 20; i++ {
		if !sees(chitra) || !sees(dev) || !sees(asha) || !sees(owner) {
			t.Fatalf("someone the complaint was handed to cannot read it (try %d)", i)
		}
		if sees(m1) || sees(m2) {
			t.Fatalf("an outsider reads the complaint (try %d)", i)
		}
	}
	// What an outsider who knows the complaint's name can still do: put a note into the complainant's own list.
	rvPubSave(m1, "create", "ComplaintNote", "", map[string]any{"complaint": cid, "user": asha.user, "status": "Closed", "note": "FORGED: we will not look into this"})
	for _, n := range rvPubQuery(asha, map[string]any{"recordType": "ComplaintNote", "eq": map[string]any{"complaint": cid}}) {
		if strings.Contains(fmt.Sprint(n["fields"]), "FORGED") {
			t.Errorf("the complainant's list of replies shows a note written by an outsider (status \"Closed\"); nothing marks it as not from the team")
		}
	}
}

// measurement (RV_MEASURE=1): how long does one "my complaints" request hold the one lock when one account has
// filled its space with notes?
func TestReviewMeasureComplaintQuery(t *testing.T) {
	if os.Getenv("RV_MEASURE") == "" {
		t.Skip("set RV_MEASURE=1 to measure")
	}
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "asha", "a1", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	_, cid := rvPubSave(a, "create", "Complaint", "", map[string]any{"user": a.user, "text": "x"})
	// One account's whole space (32 MB) as small notes on its own complaint, put in as apply() would.
	s.st.mu.Lock()
	n := 0
	for s.st.pubByOwner[a.user] < s.pubUserQuota() {
		n++
		line, _ := json.Marshal(&PubRec{Type: "ComplaintNote", ID: randID(16), Owner: a.user, Created: time.Now().UTC(), Modified: time.Now().UTC(),
			Fields: map[string]json.RawMessage{"complaint": json.RawMessage(fmt.Sprintf(`{"value":%q}`, cid)), "assignee": json.RawMessage(fmt.Sprintf(`{"value":"u_%d"}`, n))}})
		var p PubRec
		json.Unmarshal(line, &p)
		s.st.setPub(&p)
	}
	s.st.mu.Unlock()
	t0 := time.Now()
	const asks = 5
	for i := 0; i < asks; i++ {
		rvPubQuery(b, map[string]any{"recordType": "Complaint"})
	}
	per := time.Since(t0) / asks
	t.Logf("%d notes from one account (its whole 32 MB): one \"my complaints\" request from any signed-in account takes %v, all of it with the lock held; the limit allows 20 such requests a second",
		n, per.Round(time.Millisecond))
}
