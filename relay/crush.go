package main

// Crush (A29, 13 Dec 2026): secret hearts between room members — 18+ only, private.
//   - A person who confirmed they are 18 or older can send a secret heart to another member (at most 20 at a time).
//   - The other person sees only a count ("3 people have a crush on you"), never who — unless they heart back.
//   - When both have hearted each other it is a match: both see the other's name and both times (sent / received).
//   - Withdrawing a heart is always possible and leaves no trace. Kept in its own file, never in public records.

import (
	"encoding/json"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"sync"
	"time"
)

const crushMaxSent = 20

type crushBook struct {
	Hearts map[string]map[string]int64 `json:"hearts"` // from -> to -> unix ms
	Adult  map[string]int64            `json:"adult"`  // user -> when they confirmed 18+
}

var (
	crushMu   sync.Mutex
	crushData *crushBook
)

func (s *Server) crushFile() string { return filepath.Join(s.st.dir, "crush.json") }

// crushLoad: callers hold crushMu.
func (s *Server) crushLoad() *crushBook {
	if crushData != nil {
		return crushData
	}
	b := &crushBook{Hearts: map[string]map[string]int64{}, Adult: map[string]int64{}}
	if raw, err := os.ReadFile(s.crushFile()); err == nil {
		_ = json.Unmarshal(raw, b)
		if b.Hearts == nil {
			b.Hearts = map[string]map[string]int64{}
		}
		if b.Adult == nil {
			b.Adult = map[string]int64{}
		}
	}
	crushData = b
	return b
}

func (s *Server) crushSave(b *crushBook) error {
	raw, err := json.Marshal(b)
	if err != nil {
		return err
	}
	tmp := s.crushFile() + ".tmp"
	if err := os.WriteFile(tmp, raw, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, s.crushFile())
}

type crushMatch struct {
	User   string `json:"user"`
	Mine   int64  `json:"mine"`   // when I sent mine
	Theirs int64  `json:"theirs"` // when they sent theirs
}

func (s *Server) crushState(b *crushBook, me string) map[string]any {
	received := 0
	var matches []crushMatch
	for from, to := range b.Hearts {
		if at, ok := to[me]; ok && from != me {
			if mine, both := b.Hearts[me][from]; both {
				matches = append(matches, crushMatch{User: from, Mine: mine, Theirs: at})
			} else {
				received++
			}
		}
	}
	sort.Slice(matches, func(i, j int) bool { return max(matches[i].Mine, matches[i].Theirs) > max(matches[j].Mine, matches[j].Theirs) })
	sent := []map[string]any{}
	for to, at := range b.Hearts[me] {
		sent = append(sent, map[string]any{"to": to, "at": at})
	}
	sort.Slice(sent, func(i, j int) bool { return sent[i]["at"].(int64) > sent[j]["at"].(int64) })
	if matches == nil {
		matches = []crushMatch{}
	}
	return map[string]any{"adult": b.Adult[me] > 0, "received": received, "sent": sent, "matches": matches, "max": crushMaxSent}
}

// GET /v1/crush — my count, my sent hearts and my matches.
func (s *Server) crushGet(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	crushMu.Lock()
	defer crushMu.Unlock()
	writeJSON(w, 200, s.crushState(s.crushLoad(), a.user))
}

// POST /v1/crush {"adult":true} confirms 18+; {"to":"<user>"} sends a heart; {"to":"<user>","remove":true} withdraws it.
func (s *Server) crushPost(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		Adult  bool   `json:"adult"`
		To     string `json:"to"`
		Remove bool   `json:"remove"`
	}
	if err := readJSON(r, 4096, &in); err != nil {
		fail(w, 400, "bad request")
		return
	}
	crushMu.Lock()
	defer crushMu.Unlock()
	b := s.crushLoad()
	now := time.Now().UnixMilli()
	matched := false
	switch {
	case in.Adult && in.To == "":
		if b.Adult[a.user] == 0 {
			b.Adult[a.user] = now
		}
	case in.To != "" && in.Remove:
		delete(b.Hearts[a.user], in.To)
	case in.To != "":
		if b.Adult[a.user] == 0 {
			fail(w, 403, "confirm you are 18 or older first")
			return
		}
		if in.To == a.user || len(in.To) > 80 {
			fail(w, 400, "bad request")
			return
		}
		// Not every iPhone in a room has signed in to the relay yet, so any well-formed account ID is accepted;
		// a heart to an ID nobody uses simply never matches.
		if !idRe.MatchString(in.To) {
			fail(w, 400, "bad request")
			return
		}
		if b.Hearts[a.user] == nil {
			b.Hearts[a.user] = map[string]int64{}
		}
		if _, had := b.Hearts[a.user][in.To]; !had {
			if len(b.Hearts[a.user]) >= crushMaxSent {
				fail(w, 429, "you can have 20 hearts at a time — withdraw one first")
				return
			}
			b.Hearts[a.user][in.To] = now
			_, matched = b.Hearts[in.To][a.user]
		}
	default:
		fail(w, 400, "bad request")
		return
	}
	if err := s.crushSave(b); err != nil {
		fail(w, 500, "could not save")
		return
	}
	out := s.crushState(b, a.user)
	out["matched"] = matched
	writeJSON(w, 200, out)
}

// crushForget removes everything about a deleted account.
func (s *Server) crushForget(user string) {
	crushMu.Lock()
	defer crushMu.Unlock()
	b := s.crushLoad()
	delete(b.Hearts, user)
	delete(b.Adult, user)
	for _, to := range b.Hearts {
		delete(to, user)
	}
	_ = s.crushSave(b)
}
