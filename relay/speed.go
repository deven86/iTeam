package main

import (
	"context"
	"encoding/json"
	"os"
	"path/filepath"
	"sort"
	"sync"
	"time"
)

// Speed figures (19 Dec 2026), counts and times only — never ids, names or contents. Every 5 minutes they go to
// speed.json in the data folder, which the read-only speed check prints:
//   - how long items waited on the server before a device collected them, per lane (p50 / p90 / p95 / max);
//   - pushes sent (alerts, quiet wake-ups) and held back (quiet ones within 10 minutes, bulk);
//   - requests refused by the rate limit.
type speedStats struct {
	mu                  sync.Mutex
	live, bulk          []float64 // seconds, the latest 2,000 of each
	seen                map[string]struct{}
	seenAt              time.Time
	loud, quiet         int64
	quietHeld, bulkHeld int64
	refused             int64
	busy                int64 // long answers told "busy, try again": no place within ten seconds (hold.go)
	since               time.Time
}

func (s *Server) speed() *speedStats {
	s.speedOnce.Do(func() { s.speedS = &speedStats{seen: map[string]struct{}{}, since: time.Now(), seenAt: time.Now()} })
	return s.speedS
}

// handedOut: a device collected these (first time per device and item).
func (st *speedStats) handedOut(device string, items []envOut, created []time.Time) {
	st.mu.Lock()
	defer st.mu.Unlock()
	if time.Since(st.seenAt) > 15*time.Minute {
		st.seen, st.seenAt = map[string]struct{}{}, time.Now()
	}
	for i, e := range items {
		k := device + ":" + itoa(e.Seq)
		if _, ok := st.seen[k]; ok {
			continue
		}
		st.seen[k] = struct{}{}
		w := time.Since(created[i]).Seconds()
		if e.Lane == "bulk" {
			st.bulk = keepLast(append(st.bulk, w), 2000)
		} else {
			st.live = keepLast(append(st.live, w), 2000)
		}
	}
}

func (st *speedStats) count(p *int64) { st.mu.Lock(); *p++; st.mu.Unlock() }

func keepLast(a []float64, n int) []float64 {
	if len(a) > n {
		return append([]float64(nil), a[len(a)-n:]...)
	}
	return a
}

func pct(a []float64) map[string]any {
	if len(a) == 0 {
		return map[string]any{"n": 0}
	}
	b := append([]float64(nil), a...)
	sort.Float64s(b)
	at := func(p float64) float64 { return b[int(p*float64(len(b)-1))] }
	return map[string]any{"n": len(b), "p50": at(0.5), "p90": at(0.9), "p95": at(0.95), "max": b[len(b)-1]}
}

func (st *speedStats) snapshot() map[string]any {
	st.mu.Lock()
	defer st.mu.Unlock()
	return map[string]any{"updated": time.Now().UTC(), "since": st.since.UTC(),
		"waitSeconds": map[string]any{"live": pct(st.live), "bulk": pct(st.bulk)},
		"pushes":      map[string]int64{"alerts": st.loud, "quiet": st.quiet, "quietHeldBack": st.quietHeld, "bulkNotPushed": st.bulkHeld},
		"refused429":  st.refused,
		"busy503":     st.busy}
}

// speedLoop writes speed.json every 5 minutes.
func (s *Server) speedLoop(ctx context.Context, dir string) {
	t := time.NewTicker(5 * time.Minute)
	defer t.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-t.C:
			b, _ := json.MarshalIndent(s.speed().snapshot(), "", "  ")
			p := filepath.Join(dir, "speed.json")
			if os.WriteFile(p+".tmp", b, 0o600) == nil {
				os.Rename(p+".tmp", p)
			}
		}
	}
}

func itoa(n int64) string {
	if n == 0 {
		return "0"
	}
	var b [20]byte
	i := len(b)
	neg := n < 0
	if neg {
		n = -n
	}
	for n > 0 {
		i--
		b[i] = byte('0' + n%10)
		n /= 10
	}
	if neg {
		i--
		b[i] = '-'
	}
	return string(b[i:])
}
