package main

// Document numbers (19 Dec 2026): receipts, payment vouchers and bills get their number from here, so a number is
// handed out exactly once, even when the owner's phone and PC issue at the same moment. A counter belongs to the
// signed-in account and is named by the app, e.g. "personal|R|2026". A name starting "co|" is a company's counter,
// shared by everyone who issues in that company (shop bills made by staff at the counter), e.g. "co|c123|R|2026".
// The app sends the highest number it already knows (floor), so numbers issued before this existed are never reused.

import (
	"encoding/json"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"sync"
)

const counterMaxJump = 1_000_000

var (
	counterMu   sync.Mutex
	counterData map[string]map[string]int64 // user → name → last number handed out
	counterRe   = regexp.MustCompile(`^[A-Za-z0-9._:|-]{1,120}$`)
)

func (s *Server) counterFile() string { return filepath.Join(s.st.dir, "counters.json") }

// counterLoad: callers hold counterMu.
func (s *Server) counterLoad() map[string]map[string]int64 {
	if counterData != nil {
		return counterData
	}
	m := map[string]map[string]int64{}
	if raw, err := os.ReadFile(s.counterFile()); err == nil {
		_ = json.Unmarshal(raw, &m)
	}
	counterData = m
	return m
}

func (s *Server) counterSave(m map[string]map[string]int64) error {
	raw, err := json.Marshal(m)
	if err != nil {
		return err
	}
	tmp := s.counterFile() + ".tmp"
	f, err := os.OpenFile(tmp, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o600)
	if err != nil {
		return err
	}
	if _, err := f.Write(raw); err != nil {
		f.Close()
		return err
	}
	if err := f.Sync(); err != nil {
		f.Close()
		return err
	}
	f.Close()
	return os.Rename(tmp, s.counterFile())
}

// POST /v1/me/number {name, floor} → {number}: the next number, above both the last one handed out and floor.
func (s *Server) nextNumber(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		Name  string `json:"name"`
		Floor int64  `json:"floor"`
	}
	if err := readJSON(r, 4096, &in); err != nil || !counterRe.MatchString(in.Name) || in.Floor < 0 || in.Floor > 1e12 {
		fail(w, 400, "bad request")
		return
	}
	counterMu.Lock()
	defer counterMu.Unlock()
	m := s.counterLoad()
	owner := a.user
	if strings.HasPrefix(in.Name, "co|") {
		owner = "*"
	}
	if m[owner] == nil {
		m[owner] = map[string]int64{}
	}
	last := m[owner][in.Name]
	// floor is "the highest number I already used", so a company's numbers carry on from its old papers. It may run
	// ahead of the server's count by a year of busy issuing, not by a billion: one wrong (or hostile) request could
	// otherwise push a company's receipts to a twelve-digit number for good — numbers never go back (20 Dec 2026).
	if in.Floor > last+counterMaxJump {
		fail(w, 400, "that number is too far ahead of the last one issued")
		return
	}
	n := max(last, in.Floor) + 1
	m[owner][in.Name] = n
	if err := s.counterSave(m); err != nil {
		m[owner][in.Name] = last
		fail(w, 500, "could not save the number")
		return
	}
	writeJSON(w, 200, map[string]any{"number": n})
}
