// Load and correctness test for the iTeam relay.
//
// It only ever talks to a relay on this machine (127.0.0.1 / localhost) that was started with RELAY_DEV=1 —
// it refuses any other address, so it can never be pointed at the real server by mistake.
//
//	RELAY_DEV=1 RELAY_DATA=/tmp/r RELAY_ADDR=127.0.0.1:8099 go run .        (in relay/)
//	go run ./loadtest -url http://127.0.0.1:8099 -users 100 -seconds 20     (in relay/)
//
// Each simulated person behaves like the apps: one request held open for instant delivery, a fetch when it fires,
// an acknowledgement after the fetch, messages to one person or to a small group, and now and then a photo
// (upload, message, download by the receiver). A share of people use two devices; a share of held-open requests are
// dropped and reconnected, like a phone changing networks.
//
// It reports how long things took and, more important, proves that nothing was lost and nothing arrived twice.
package main

import (
	"bytes"
	"context"
	"crypto/rand"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"flag"
	"fmt"
	"io"
	mrand "math/rand"
	"net/http"
	"net/url"
	"os"
	"sort"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

var (
	base      = flag.String("url", "http://127.0.0.1:8099", "relay to test (this machine only)")
	users     = flag.Int("users", 50, "people online at the same time")
	seconds   = flag.Int("seconds", 20, "how long they keep sending")
	everyMs   = flag.Int("every", 2000, "each person sends about once in this many milliseconds")
	groupPct  = flag.Int("group", 20, "percent of messages that go to a group of 8")
	photoPct  = flag.Int("photo", 5, "percent of messages that carry a photo")
	photoKB   = flag.Int("photokb", 300, "size of one photo in KB")
	twoDevPct = flag.Int("twodev", 20, "percent of people who use two devices")
	dropPct   = flag.Int("drop", 10, "percent of held-open requests that are cut and reconnected")
	jsonOut   = flag.String("json", "", "also write the result to this file")
	// The relay before 20 Dec 2026 counted its sign-in limit per bearer token without checking the token, so a made-up
	// token on each sign-in skipped the limit. Only for measuring that older build; the fixed relay ignores it.
	oldLimit = flag.Bool("oldlimit", false, "sign in the way that slipped past the old relay's sign-in limit")
	outages  = flag.Bool("outages", false, "the server is stopped and started on purpose during this run: failed requests are expected")
	run      = hex.EncodeToString(randBytes(4))
)

func randBytes(n int) []byte { b := make([]byte, n); rand.Read(b); return b }

type stat struct {
	mu sync.Mutex
	v  []float64
}

func (s *stat) add(d time.Duration) {
	s.mu.Lock()
	s.v = append(s.v, float64(d.Microseconds())/1000)
	s.mu.Unlock()
}
func (s *stat) pct() map[string]any {
	s.mu.Lock()
	defer s.mu.Unlock()
	if len(s.v) == 0 {
		return map[string]any{"n": 0}
	}
	sort.Float64s(s.v)
	at := func(p float64) float64 { return float64(int(s.v[int(float64(len(s.v)-1)*p)]*10)) / 10 }
	return map[string]any{"n": len(s.v), "p50": at(0.50), "p95": at(0.95), "p99": at(0.99), "max": at(1)}
}

var (
	client    = &http.Client{Transport: &http.Transport{MaxIdleConns: 20000, MaxIdleConnsPerHost: 20000, IdleConnTimeout: 90 * time.Second}}
	sendLat   stat // one send call, as the sender sees it
	deliver   stat // from "send" until the receiving device has it
	photoUp   stat // one photo upload
	photoSeen stat // from the start of the upload until the receiver has the photo's bytes
	fetchLat  stat
	ackLat    stat
	errs      atomic.Int64
	badBody   atomic.Int64
	badPhoto  atomic.Int64
	limited   atomic.Int64
	reconnect atomic.Int64
	sentCount atomic.Int64
	errMu     sync.Mutex
	errKinds  = map[string]int{}

	expMu    sync.Mutex
	expected = map[string]int{} // envelope id + "|" + device -> times it must arrive (always 1)
	gotMu    sync.Mutex
	got      = map[string]int{}
)

func noteErr(kind string) {
	errs.Add(1)
	errMu.Lock()
	errKinds[kind]++
	errMu.Unlock()
}

type device struct {
	user, id, token string
	cursor          int64
}

func call(ctx context.Context, d *device, method, path string, body any, raw []byte) (map[string]any, int, error) {
	var rd io.Reader
	if raw != nil {
		rd = bytes.NewReader(raw)
	} else if body != nil {
		b, _ := json.Marshal(body)
		rd = bytes.NewReader(b)
	}
	req, _ := http.NewRequestWithContext(ctx, method, *base+path, rd)
	if d != nil && d.token != "" {
		req.Header.Set("Authorization", "Bearer "+d.token)
	} else if *oldLimit {
		req.Header.Set("Authorization", "Bearer "+hex.EncodeToString(randBytes(20)))
	}
	resp, err := client.Do(req)
	if err != nil {
		return nil, 0, err
	}
	defer resp.Body.Close()
	b, _ := io.ReadAll(resp.Body)
	var out map[string]any
	json.Unmarshal(b, &out)
	if resp.StatusCode == 429 {
		limited.Add(1)
	}
	return out, resp.StatusCode, nil
}

func getRaw(ctx context.Context, d *device, path string) ([]byte, int, error) {
	req, _ := http.NewRequestWithContext(ctx, "GET", *base+path, nil)
	req.Header.Set("Authorization", "Bearer "+d.token)
	resp, err := client.Do(req)
	if err != nil {
		return nil, 0, err
	}
	defer resp.Body.Close()
	b, err := io.ReadAll(resp.Body)
	return b, resp.StatusCode, err
}

// A message body: 8 bytes of send time, the envelope's own id, then (for a photo) the photo's id, then padding to a
// normal size. The id inside the body is how a body delivered under the wrong envelope is caught.
func body(id, photo string) []byte {
	b := make([]byte, 8, 500)
	binary.BigEndian.PutUint64(b, uint64(time.Now().UnixNano()))
	b = append(b, byte(len(id)))
	b = append(b, id...)
	b = append(b, byte(len(photo)))
	b = append(b, photo...)
	return append(b, randBytes(300)...)
}

// open reads a body back: when it was sent, whose envelope it belongs to, and its photo.
func open(raw []byte) (sentAt time.Time, id, photo string, ok bool) {
	if len(raw) < 10 {
		return
	}
	n := int(raw[8])
	if len(raw) < 9+n+1 {
		return
	}
	id = string(raw[9 : 9+n])
	m := int(raw[9+n])
	if len(raw) < 10+n+m {
		return
	}
	return time.Unix(0, int64(binary.BigEndian.Uint64(raw[:8]))), id, string(raw[10+n : 10+n+m]), true
}

func receive(ctx context.Context, d *device, wg *sync.WaitGroup) {
	defer wg.Done()
	for ctx.Err() == nil {
		// Held open, like the apps (limit=1 only wakes; the fetch below collects).
		wctx, cancel := context.WithCancel(ctx)
		if mrand.Intn(100) < *dropPct {
			go func() { time.Sleep(time.Duration(200+mrand.Intn(3000)) * time.Millisecond); cancel() }()
		}
		o, code, err := call(wctx, d, "GET", fmt.Sprintf("/v1/inbox?after=%d&limit=1&wait=20&lanes=1&lane=live", d.cursor), nil, nil)
		dropped := wctx.Err() != nil && ctx.Err() == nil
		cancel()
		if ctx.Err() != nil {
			return
		}
		if dropped {
			reconnect.Add(1)
			continue
		}
		if err != nil || code != 200 {
			if code != 429 {
				noteErr(fmt.Sprintf("wait %d", code))
			}
			time.Sleep(300 * time.Millisecond)
			continue
		}
		if l, _ := o["envelopes"].([]any); len(l) == 0 {
			continue
		}
		fetch(ctx, d)
	}
}

func fetch(ctx context.Context, d *device) {
	for ctx.Err() == nil {
		t0 := time.Now()
		o, code, err := call(ctx, d, "GET", fmt.Sprintf("/v1/inbox?lanes=1&lane=live&after=%d&limit=200", d.cursor), nil, nil)
		if err != nil || code != 200 {
			if ctx.Err() == nil && code != 429 {
				noteErr(fmt.Sprintf("fetch %d", code))
			}
			return
		}
		fetchLat.add(time.Since(t0))
		list, _ := o["envelopes"].([]any)
		now := time.Now()
		for _, x := range list {
			e, _ := x.(map[string]any)
			seq := int64(e["seq"].(float64))
			if seq > d.cursor {
				d.cursor = seq
			}
			id, _ := e["id"].(string)
			if !strings.HasPrefix(id, "L"+run) {
				continue
			}
			// A copy counts as arrived only when its body is whole and is this envelope's own body: an empty or a
			// swapped body is a lost message, whatever the envelope says. (The first version counted the envelope
			// before it looked at the body — pointed out by the independent review.)
			raw, _ := base64.StdEncoding.DecodeString(e["body"].(string))
			sentAt, inner, photoRef, ok := open(raw)
			if !ok {
				badBody.Add(1)
				noteErr("empty or cut body")
				continue
			}
			if inner != id {
				badBody.Add(1)
				noteErr("body of another message")
				continue
			}
			gotMu.Lock()
			got[id+"|"+d.id]++
			gotMu.Unlock()
			deliver.add(now.Sub(sentAt))
			if photoRef != "" {
				// A photo: fetch its bytes, as the app does before it can show it.
				parts := strings.SplitN(photoRef, "@", 2)
				b, code, err := getRaw(ctx, d, "/v1/blobs/"+parts[0])
				if err != nil || code != 200 || len(b) != *photoKB<<10 {
					if ctx.Err() == nil {
						badPhoto.Add(1)
						noteErr(fmt.Sprintf("photo download %d", code))
					}
				} else if len(parts) == 2 {
					var ns int64
					fmt.Sscan(parts[1], &ns)
					photoSeen.add(time.Since(time.Unix(0, ns)))
				}
			}
		}
		if len(list) > 0 {
			t1 := time.Now()
			if _, code, err := call(ctx, d, "POST", "/v1/ack", map[string]any{"upTo": d.cursor, "bulk": 0, "lanes": true}, nil); err != nil || code != 200 {
				if ctx.Err() == nil && code != 429 {
					noteErr(fmt.Sprintf("ack %d", code))
				}
			} else {
				ackLat.add(time.Since(t1))
			}
		}
		if more, _ := o["more"].(bool); !more {
			return
		}
	}
}

func main() {
	flag.Parse()
	u, err := url.Parse(*base)
	if err != nil || (u.Hostname() != "127.0.0.1" && u.Hostname() != "localhost") {
		fmt.Println("This test only runs against a relay on this machine (127.0.0.1). It never touches a real server.")
		os.Exit(2)
	}
	ctx := context.Background()

	// Sign everybody in (the test-only "dev" sign-in, which the real server refuses).
	people := make([][]*device, *users)
	var wg sync.WaitGroup
	sem := make(chan struct{}, 64)
	var loginFail atomic.Int64
	for i := range people {
		n := 1
		if mrand.Intn(100) < *twoDevPct {
			n = 2
		}
		people[i] = make([]*device, n)
		for k := 0; k < n; k++ {
			wg.Add(1)
			sem <- struct{}{}
			go func(i, k int) {
				defer wg.Done()
				defer func() { <-sem }()
				d := &device{id: fmt.Sprintf("lt%s-%d-%d", run, i, k)}
				for try := 0; try < 8; try++ {
					o, code, err := call(ctx, nil, "POST", "/v1/login", map[string]any{"provider": "dev", "idToken": fmt.Sprintf("lt-%s-%d", run, i),
						"device": map[string]any{"id": d.id, "platform": "android"}}, nil)
					if err == nil && code == 200 {
						d.token, _ = o["token"].(string)
						d.user, _ = o["userID"].(string)
						d.id, _ = o["deviceID"].(string)
						break
					}
					time.Sleep(time.Duration(400*(try+1)) * time.Millisecond) // the sign-in limit: slow down and try again
				}
				if d.token == "" {
					loginFail.Add(1)
				}
				people[i][k] = d
			}(i, k)
		}
	}
	wg.Wait()
	if loginFail.Load() > 0 {
		fmt.Printf("%d sign-ins failed — is the relay running with RELAY_DEV=1?\n", loginFail.Load())
		os.Exit(1)
	}
	// A profile with a key, so each person can be written to.
	for i := range people {
		wg.Add(1)
		sem <- struct{}{}
		go func(i int) {
			defer wg.Done()
			defer func() { <-sem }()
			call(ctx, people[i][0], "PUT", "/v1/me/profile", map[string]any{"name": fmt.Sprintf("Person %d", i), "pubkey": base64.StdEncoding.EncodeToString(randBytes(32))}, nil)
		}(i)
	}
	wg.Wait()
	devices := 0
	for _, p := range people {
		devices += len(p)
	}

	rctx, stopReceivers := context.WithCancel(ctx)
	var rwg sync.WaitGroup
	for _, p := range people {
		for _, d := range p {
			rwg.Add(1)
			go receive(rctx, d, &rwg)
		}
	}
	time.Sleep(time.Second)

	// Everybody sends.
	photo := randBytes(*photoKB << 10)
	start := time.Now()
	end := start.Add(time.Duration(*seconds) * time.Second)
	var swg sync.WaitGroup
	for i := range people {
		swg.Add(1)
		go func(i int) {
			defer swg.Done()
			me := people[i][0]
			r := mrand.New(mrand.NewSource(int64(i) + time.Now().UnixNano()))
			time.Sleep(time.Duration(r.Intn(*everyMs)) * time.Millisecond)
			for n := 0; time.Now().Before(end); n++ {
				to := []int{}
				size := 1
				if r.Intn(100) < *groupPct {
					size = 8
				}
				for len(to) < size && len(to) < *users-1 {
					j := r.Intn(*users)
					if j != i {
						to = append(to, j)
					}
				}
				photoRef := ""
				if r.Intn(100) < *photoPct {
					id := fmt.Sprintf("B%s-%d-%d", run, i, n)
					t0 := time.Now()
					if _, code, err := call(ctx, me, "PUT", "/v1/blobs/"+id, nil, photo); err != nil || code != 200 {
						noteErr(fmt.Sprintf("photo upload %d", code))
					} else {
						photoUp.add(time.Since(t0))
						photoRef = fmt.Sprintf("%s@%d", id, t0.UnixNano())
					}
				}
				envs := []map[string]any{}
				for k, j := range to {
					id := fmt.Sprintf("L%s-%d-%d-%d", run, i, n, k)
					envs = append(envs, map[string]any{"id": id, "rcpt": people[j][0].user, "conv": "c", "kind": 2, "loud": true,
						"body": base64.StdEncoding.EncodeToString(body(id, photoRef))})
					expMu.Lock()
					for _, d := range people[j] {
						expected[id+"|"+d.id] = 1
					}
					expMu.Unlock()
				}
				t0 := time.Now()
				o, code, err := call(ctx, me, "POST", "/v1/send", map[string]any{"envelopes": envs}, nil)
				if err != nil || code != 200 {
					noteErr(fmt.Sprintf("send %d", code))
					// Not accepted: nobody is waiting for these.
					expMu.Lock()
					for k, j := range to {
						for _, d := range people[j] {
							delete(expected, fmt.Sprintf("L%s-%d-%d-%d|%s", run, i, n, k, d.id))
						}
					}
					expMu.Unlock()
				} else {
					sendLat.add(time.Since(t0))
					sentCount.Add(int64(len(envs)))
					if f, _ := o["failed"].(map[string]any); len(f) > 0 {
						noteErr("send refused")
					}
				}
				time.Sleep(time.Duration(*everyMs/2+r.Intn(*everyMs)) * time.Millisecond)
			}
		}(i)
	}
	swg.Wait()
	took := time.Since(start)

	// Let the last messages arrive (up to 30 s), then count what is missing or doubled.
	deadline := time.Now().Add(30 * time.Second)
	missing := 0
	for {
		missing = 0
		expMu.Lock()
		gotMu.Lock()
		for k := range expected {
			if got[k] == 0 {
				missing++
			}
		}
		gotMu.Unlock()
		expMu.Unlock()
		if missing == 0 || time.Now().After(deadline) {
			break
		}
		time.Sleep(500 * time.Millisecond)
	}
	stopReceivers()
	rwg.Wait()
	doubled := 0
	gotMu.Lock()
	for _, n := range got {
		if n > 1 {
			doubled++
		}
	}
	gotMu.Unlock()

	res := map[string]any{
		"people": *users, "devices": devices, "seconds": int(took.Seconds()),
		"messagesSent": sentCount.Load(), "copiesExpected": len(expected), "lost": missing, "arrivedTwice": doubled,
		"wrongOrEmptyBody": badBody.Load(), "photosNotFetched": badPhoto.Load(),
		"perSecond": float64(int(float64(sentCount.Load())/took.Seconds()*10)) / 10,
		"errors":    errs.Load(), "errorKinds": errKinds, "slowDown429": limited.Load(), "reconnects": reconnect.Load(),
		"sendMs": sendLat.pct(), "deliveryMs": deliver.pct(), "fetchMs": fetchLat.pct(), "ackMs": ackLat.pct(),
		"photoUploadMs": photoUp.pct(), "photoSeenMs": photoSeen.pct(),
	}
	b, _ := json.MarshalIndent(res, "", " ")
	fmt.Println(string(b))
	if *jsonOut != "" {
		os.WriteFile(*jsonOut, b, 0o644)
	}
	// Not clean: anything lost, doubled, delivered with a wrong body, a photo that could not be fetched — or, unless
	// the run is one that takes the server down on purpose (-outages), any failed request at all.
	if missing > 0 || doubled > 0 || badBody.Load() > 0 || badPhoto.Load() > 0 || (!*outages && errs.Load() > 0) {
		os.Exit(1)
	}
}
