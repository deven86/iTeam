package main

import (
	"sync"
	"testing"
)

func TestNextNumberUniqueAndAboveFloor(t *testing.T) {
	dir := t.TempDir()
	_, ts, _ := newTestServer(t, dir)
	a := login(t, ts.URL, "owner", "d1", "ios", "")
	var out struct{ Number int64 }
	if c := a.do("POST", "/v1/me/number", map[string]any{"name": "c1|R|2026", "floor": 7}, &out); c != 200 || out.Number != 8 {
		t.Fatalf("got %d %d", c, out.Number)
	}
	// many at once: every number different
	seen := map[int64]bool{}
	var mu sync.Mutex
	var wg sync.WaitGroup
	for i := 0; i < 30; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			var o struct{ Number int64 }
			a.do("POST", "/v1/me/number", map[string]any{"name": "c1|R|2026", "floor": 0}, &o)
			mu.Lock()
			if seen[o.Number] {
				t.Errorf("duplicate %d", o.Number)
			}
			seen[o.Number] = true
			mu.Unlock()
		}()
	}
	wg.Wait()
	if c := a.do("POST", "/v1/me/number", map[string]any{"name": "bad name!", "floor": 0}, nil); c != 400 {
		t.Fatalf("bad name accepted: %d", c)
	}
	// a company counter is shared between people; a personal one is not
	b := login(t, ts.URL, "staff", "d2", "android", "")
	var x, y struct{ Number int64 }
	a.do("POST", "/v1/me/number", map[string]any{"name": "co|c9|B|2026"}, &x)
	b.do("POST", "/v1/me/number", map[string]any{"name": "co|c9|B|2026"}, &y)
	if x.Number != 1 || y.Number != 2 {
		t.Fatalf("company counter not shared: %d %d", x.Number, y.Number)
	}
	b.do("POST", "/v1/me/number", map[string]any{"name": "c1|R|2026"}, &y)
	if y.Number != 1 {
		t.Fatalf("personal counter leaked: %d", y.Number)
	}
	// kept after a restart
	counterData = nil
	if a.do("POST", "/v1/me/number", map[string]any{"name": "c1|R|2026"}, &out); out.Number != 39 {
		t.Fatalf("after reload got %d", out.Number)
	}
}
