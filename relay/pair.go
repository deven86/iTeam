package main

import (
	"encoding/base64"
	"net/http"
	"strconv"
	"sync"
	"time"
)

// ---------- Linking a new computer or phone to an account (19 Dec 2026) ----------
//
// Like WhatsApp Web: the new device shows a QR code holding a one-time id and its public key; a phone already signed
// in to the account scans it and approves. The phone hands over the account's security key sealed for that public
// key (X25519 → HKDF-SHA256 → ChaCha20-Poly1305): the server only passes the sealed box on and never sees the key.
// The new device gets its own session and device in the account — the same account on iPhone, Android and PC.

const pairTTL = 5 * time.Minute

type pairing struct {
	secretHash string
	pub        string // base64 of the new device's 32-byte X25519 public key
	deviceID   string
	platform   string
	expires    time.Time
	done       map[string]any // set when approved: token, userID, deviceID, from, box
	taken      bool           // a phone is approving it right now (done follows a moment later)
	ip         string
	wake       chan struct{}
}

type pairings struct {
	mu sync.Mutex
	m  map[string]*pairing
}

func (s *Server) pairStore() *pairings {
	s.pairOnce.Do(func() { s.pairs = &pairings{m: map[string]*pairing{}} })
	return s.pairs
}

// pairStart (no sign-in): the new device asks for a one-time id to show as a QR code.
func (s *Server) pairStart(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Pub    string `json:"pub"`
		Device struct {
			ID       string `json:"id"`
			Platform string `json:"platform"`
		} `json:"device"`
	}
	if err := readJSON(r, 4096, &in); err != nil {
		fail(w, 400, "bad request")
		return
	}
	if k, err := base64.StdEncoding.DecodeString(in.Pub); err != nil || len(k) != 32 {
		fail(w, 400, "bad key")
		return
	}
	switch in.Device.Platform {
	case "windows", "mac", "linux", "android", "ios":
	default:
		fail(w, 400, "bad platform")
		return
	}
	ps := s.pairStore()
	ps.mu.Lock()
	defer ps.mu.Unlock()
	ip, mine := limitIP(r), 0
	for k, p := range ps.m {
		if time.Now().After(p.expires) {
			delete(ps.m, k)
		} else if p.ip == ip {
			mine++
		}
	}
	// A few codes per address: one address asking over and over used to be able to take all 1,000 places, and
	// nobody else could link a computer for the next five minutes.
	if len(ps.m) > 1000 || mine >= maxPairsPerIP {
		fail(w, 503, "busy, try again in a minute")
		return
	}
	id, secret := randID(12), randID(32)
	dev := trim(in.Device.ID, 64)
	if dev == "" {
		dev = randID(12)
	}
	ps.m[id] = &pairing{secretHash: hashToken(secret), pub: in.Pub, deviceID: dev, platform: in.Device.Platform,
		expires: time.Now().Add(pairTTL), wake: make(chan struct{}), ip: ip}
	writeJSON(w, 200, map[string]any{"pair": id, "secret": secret, "expiresIn": int(pairTTL.Seconds())})
}

// pairWait (no sign-in, the secret from pairStart): waits up to ?wait= seconds (max 25) for the phone's approval.
func (s *Server) pairWait(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	wait, _ := strconv.Atoi(r.URL.Query().Get("wait"))
	if wait < 0 || wait > 25 {
		wait = 25
	}
	ps := s.pairStore()
	ps.mu.Lock()
	p := ps.m[id]
	if p == nil || p.secretHash != hashToken(r.URL.Query().Get("secret")) {
		ps.mu.Unlock()
		fail(w, 404, "no such link request")
		return
	}
	if p.done == nil && !p.taken && time.Now().After(p.expires) {
		delete(ps.m, id)
		ps.mu.Unlock()
		fail(w, 410, "the code expired — show a new one")
		return
	}
	if p.done != nil {
		delete(ps.m, id)
		ps.mu.Unlock()
		writeJSON(w, 200, p.done)
		return
	}
	c := p.wake
	ps.mu.Unlock()
	select {
	case <-c:
	case <-time.After(time.Duration(wait) * time.Second):
	case <-r.Context().Done():
		return
	}
	ps.mu.Lock()
	defer ps.mu.Unlock()
	if p.done != nil {
		delete(ps.m, id)
		writeJSON(w, 200, p.done)
		return
	}
	writeJSON(w, 200, map[string]any{"waiting": true})
}

// pairApprove (signed in, on the phone that scanned the code): adds the new device to my account and leaves it the
// sealed security key. The public key must be the one in the QR code, so a swapped request cannot be approved.
func (s *Server) pairApprove(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		Pub  string `json:"pub"`
		From string `json:"from"`
		Box  string `json:"box"`
	}
	if err := readJSON(r, 64<<10, &in); err != nil || in.From == "" || in.Box == "" {
		fail(w, 400, "bad request")
		return
	}
	id := r.PathValue("id")
	ps := s.pairStore()
	ps.mu.Lock()
	p := ps.m[id]
	if p == nil || time.Now().After(p.expires) || p.done != nil || p.taken {
		ps.mu.Unlock()
		fail(w, 410, "this code expired — show a new one on the computer")
		return
	}
	if p.pub != in.Pub {
		ps.mu.Unlock()
		fail(w, 400, "the code does not match")
		return
	}
	// Taken now, so a second phone scanning the same code cannot approve it too. 20 Dec 2026: this used to be marked
	// by setting an empty answer; a computer that asked in the instant before the real answer was ready was handed
	// that empty answer, the code was used up, and the link failed although the phone said it had worked.
	p.taken = true
	ps.mu.Unlock()

	st := s.st
	st.mu.Lock()
	devID := p.deviceID
	if d := st.devices[devID]; d != nil && d.UserID != a.user {
		devID = randID(12)
	}
	dev := Device{ID: devID, UserID: a.user, Platform: p.platform, LastActive: time.Now().UTC()}
	if old := st.devices[devID]; old != nil {
		dev.Cursor, dev.Bulk, dev.Lanes, dev.Ver, dev.Region = old.Cursor, old.Bulk, old.Lanes, old.Ver, old.Region
	}
	st.write("device", dev)
	tok := randID(32)
	st.write("session", Session{Hash: hashToken(tok), UserID: a.user, DeviceID: devID, Created: time.Now().UTC()})
	st.mu.Unlock()

	ps.mu.Lock()
	p.done = map[string]any{"token": tok, "userID": a.user, "deviceID": devID, "from": in.From, "box": in.Box}
	close(p.wake)
	ps.mu.Unlock()
	writeJSON(w, 200, map[string]any{"ok": true, "platform": p.platform})
}
