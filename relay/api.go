package main

// HTTP API used by the iPhone/iPad and Android apps. JSON in and out; []byte fields
// travel as standard base64. Every call except /v1/login needs "Authorization: Bearer <token>".

import (
	"bytes"
	"compress/gzip"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"io"
	"log"
	"net"
	"net/http"
	"os"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"time"
	"unicode/utf8"
)

const (
	maxEnvelope   = 1 << 20 // encrypted event body (iCloud allows about 1 MB; 256 KB here refused the iPhone's larger changes with "size")
	maxHint       = 4 << 10
	maxPic        = 300 << 10
	maxBlob       = 100 << 20 // one encrypted file
	maxBatch      = 300
	envelopeTTL   = 30 * 24 * time.Hour
	blobTTL       = 45 * 24 * time.Hour
	// 23 Dec 2026: 14 days (it was 60). A phone or PC nobody has opened for two weeks no longer makes the server keep
	// everything for it while the same person collects on another device: about half of what was waiting on the
	// server was for such devices. A person with ONE device, or with none in use, is not affected: their items wait
	// the full 30 days as before.
	deviceIdleTTL = 14 * 24 * time.Hour
)

var idRe = regexp.MustCompile(`^[A-Za-z0-9_.:\-]{4,120}$`)

type Server struct {
	st          *Store
	apple       *Provider
	google      *Provider
	dev         bool // allows provider "dev" logins for local testing only
	pushes      chan<- pushJob
	pusher      Pusher // for the "send me a test notification" button (sent at once, with the result)
	started     time.Time
	statusToken string

	linkMu sync.Mutex
	links  map[string]linkCode

	limiter *limiter

	ck     *CloudKitReader
	claims claims

	// quietAt: when each device last got a push for a silent change (guarded by st.mu). Apple and Google throttle apps
	// that send many pushes nobody sees, which then delays the real alerts too (19 Dec 2026).
	quietAt map[string]time.Time
	// When the owner was last told that a grievance or module request is waiting (see alertOwnerLocked); under st.mu.
	ownerAlertAt time.Time

	pairOnce sync.Once
	pairs    *pairings

	speedOnce sync.Once
	speedS    *speedStats

	// Limits (20 Dec 2026). Zero means "use the default" — see limits.go.
	minFreeBytes int64         // files are refused when the disk has less than this free
	blobUserMax  int64         // files one account may keep on the server at a time
	pubUserMax   int64         // public records (rooms, room messages…) one account may keep
	pubMax       int64         // all public records together (they live in memory)
	crashMax     int64         // all crash reports together (kept apart; the oldest go)
	noLimit      bool          // RELAY_DEV only: no request limit, for load tests on a test machine
	bigSends     chan struct{} // how many large sends are read into memory at once
	bigByUser    map[string]int
	longBy       map[string]int       // requester -> long answers on their way (see hold.go); under freeMu
	longKeyBytes map[string]int64     // …their size, per requester…
	longBytes    [2]int64             // …and all together: [0] people who are not signed in, [1] signed in
	holdMax      int64                // tests: the budget for long answers
	pendAll      int64                // all of pend together
	pend         map[string]int64     // account -> bytes of files on their way or in unfinished uploads
	parts        map[string]*partAcct // unfinished resumable upload (its file) -> whose, how much
	freeMu       sync.Mutex
	freeAt       time.Time
	freeLast     int64
}

// quietEvery: at most one push for silent changes per device in this time; the app collects the rest when opened.
const quietEvery = 10 * time.Minute

type linkCode struct {
	user    string
	expires time.Time
}

func randID(n int) string {
	b := make([]byte, n)
	rand.Read(b)
	return base64.RawURLEncoding.EncodeToString(b)
}

func writeJSON(w http.ResponseWriter, code int, v any) {
	w.Header().Set("content-type", "application/json")
	w.WriteHeader(code)
	json.NewEncoder(w).Encode(v)
}

func fail(w http.ResponseWriter, code int, msg string) {
	writeJSON(w, code, map[string]string{"error": msg})
}

func readJSON(r *http.Request, limit int64, v any) error {
	return json.NewDecoder(io.LimitReader(r.Body, limit)).Decode(v)
}

func clientIP(r *http.Request) string {
	h, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return h
}

func (s *Server) Routes() http.Handler {
	m := http.NewServeMux()
	m.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) { w.Write([]byte("ok")) })
	m.HandleFunc("GET /status", s.status)
	m.HandleFunc("POST /v1/login", s.login)
	m.HandleFunc("POST /v1/claim/start", s.claimStart)
	m.HandleFunc("POST /v1/logout", s.auth(s.logout))
	m.HandleFunc("POST /v1/link", s.auth(s.link))
	m.HandleFunc("POST /v1/pair/start", s.pairStart)
	m.HandleFunc("GET /v1/pair/{id}", s.pairWait)
	m.HandleFunc("POST /v1/pair/{id}/approve", s.auth(s.pairApprove))
	m.HandleFunc("PUT /v1/me/profile", s.auth(s.putProfile))
	m.HandleFunc("PUT /v1/me/seen", s.auth(s.putSeen))
	m.HandleFunc("PUT /v1/me/device", s.auth(s.putDevice))
	m.HandleFunc("POST /v1/me/testpush", s.auth(s.testPush))
	m.HandleFunc("POST /v1/me/number", s.auth(s.nextNumber))
	m.HandleFunc("DELETE /v1/me", s.auth(s.deleteMe))
	m.HandleFunc("GET /v1/me/keybox", s.auth(s.keyboxInfo))
	m.HandleFunc("PUT /v1/me/keybox", s.auth(s.keyboxPut))
	m.HandleFunc("POST /v1/me/keybox/open", s.auth(s.keyboxOpen))
	m.HandleFunc("DELETE /v1/me/keybox", s.auth(s.keyboxDelete))
	m.HandleFunc("POST /v1/profiles", s.auth(s.profiles))
	m.HandleFunc("POST /v1/send", s.auth(s.send))
	m.HandleFunc("POST /v1/pub/save", s.optAuth(s.pubSave))
	m.HandleFunc("POST /v1/me/owner", s.auth(s.meOwner))
	m.HandleFunc("GET /v1/admin/stats", s.auth(s.adminStats))
	m.HandleFunc("GET /v1/crush", s.auth(s.crushGet))
	m.HandleFunc("POST /v1/crush", s.auth(s.crushPost))
	m.HandleFunc("POST /v1/pub/query", s.optAuth(s.pubQuery))
	m.HandleFunc("POST /v1/vault/new", s.optAuth(s.vaultNew))
	m.HandleFunc("GET /v1/vault/{id}", s.vaultInfo)
	m.HandleFunc("GET /v1/vault/{id}/list", s.vaultList)
	m.HandleFunc("PUT /v1/vault/{id}/f/{name}", s.vaultPut)
	m.HandleFunc("GET /v1/vault/{id}/r/{name}", s.vaultResumeInfo)
	m.HandleFunc("PUT /v1/vault/{id}/r/{name}", s.vaultResumePut)
	m.HandleFunc("GET /v1/vault/{id}/f/{name}", s.vaultGet)
	m.HandleFunc("DELETE /v1/vault/{id}/f/{name}", s.vaultDelete)
	m.HandleFunc("GET /v1/inbox", s.auth(s.inboxH))
	m.HandleFunc("POST /v1/ack", s.auth(s.ack))
	m.HandleFunc("PUT /v1/blobs/{id}", s.auth(s.putBlob))
	m.HandleFunc("GET /v1/blobs/{id}/r", s.auth(s.blobResumeInfo))
	m.HandleFunc("PUT /v1/blobs/{id}/r", s.auth(s.blobResumePut))
	m.HandleFunc("GET /v1/blobs/{id}", s.auth(s.getBlob))
	// hold is outermost: the "slow down" answer of the limit goes through it too, so that no answer is ever written
	// with a deadline left over from an earlier answer on the same connection.
	return s.hold(s.limit(m))
}

func (s *Server) limit(h http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		cost := 1.0
		if r.URL.Path == "/v1/login" || r.URL.Path == "/v1/claim/start" || r.URL.Path == "/v1/pair/start" {
			cost = 10
		}
		// Per signed-in device (19 Dec 2026), not per internet address: a whole office on one Wi-Fi shared one limit.
		// 20 Dec 2026: only for a session that really exists. Any "Bearer …" text used to count as a device, so a
		// made-up token on every request got a fresh allowance each time and the limit did nothing for sign-in,
		// linking, crash reports and the other calls that need no sign-in.
		key := "ip:" + limitIP(r)
		signedIn := false
		if h := r.Header.Get("Authorization"); strings.HasPrefix(h, "Bearer ") && len(h) > 27 {
			th := hashToken(strings.TrimPrefix(h, "Bearer "))
			s.st.mu.Lock()
			_, signedIn = s.st.sessions[th]
			s.st.mu.Unlock()
			if signedIn {
				key = "t:" + th[:16]
			}
		}
		if !signedIn && r.URL.Path == "/v1/pub/save" {
			cost = 10 // crash reports from apps that are not signed in
		}
		if !s.noLimit && !s.limiter.allow(key, cost) {
			s.speed().count(&s.speed().refused)
			fail(w, 429, "slow down")
			return
		}
		w.Header().Set("x-content-type-options", "nosniff")
		h.ServeHTTP(w, r)
	})
}

type ctxAuth struct {
	user   string
	device string
	hash   string
}

type authedFunc func(w http.ResponseWriter, r *http.Request, a ctxAuth)

func (s *Server) auth(f authedFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		tok := strings.TrimPrefix(r.Header.Get("authorization"), "Bearer ")
		if tok == "" || tok == r.Header.Get("authorization") {
			fail(w, 401, "sign in needed")
			return
		}
		h := hashToken(tok)
		s.st.mu.Lock()
		ses := s.st.sessions[h]
		var a ctxAuth
		if ses != nil {
			a = ctxAuth{user: ses.UserID, device: ses.DeviceID, hash: h}
			if d := s.st.devices[ses.DeviceID]; d != nil {
				ver, reg := clientMeta(r)
				if time.Since(d.LastActive) > time.Hour || (ver != "" && ver != d.Ver) || (reg != "" && reg != d.Region) {
					s.st.writeLazy("ack", ackOp{Device: d.ID, Cursor: d.Cursor, At: time.Now().UTC(), Ver: ver, Region: reg})
				}
			}
		}
		s.st.mu.Unlock()
		if ses == nil {
			fail(w, 401, "signed out")
			return
		}
		f(w, r, a)
	}
}

// optAuth: like auth, but a missing or stale token just means "not signed in" (a.user == "").
func (s *Server) optAuth(f authedFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		var a ctxAuth
		if tok := strings.TrimPrefix(r.Header.Get("authorization"), "Bearer "); tok != "" && tok != r.Header.Get("authorization") {
			h := hashToken(tok)
			s.st.mu.Lock()
			if ses := s.st.sessions[h]; ses != nil {
				a = ctxAuth{user: ses.UserID, device: ses.DeviceID, hash: h}
			}
			s.st.mu.Unlock()
		}
		f(w, r, a)
	}
}

// ---------- login ----------

type deviceIn struct {
	ID        string `json:"id"`
	Platform  string `json:"platform"`
	PushToken string `json:"pushToken"`
	Sandbox   bool   `json:"sandbox"`
}

func (s *Server) login(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Provider string   `json:"provider"`
		IDToken  string   `json:"idToken"`
		LinkCode string   `json:"linkCode"`
		Device   deviceIn `json:"device"`
		Claim    *claimIn `json:"claim"`
	}
	if err := readJSON(r, 64<<10, &in); err != nil {
		fail(w, 400, "bad request")
		return
	}
	var key string
	var ownerLogin bool
	switch in.Provider {
	case "apple", "google":
		p := s.apple
		if in.Provider == "google" {
			p = s.google
		}
		if p == nil || len(p.Audiences) == 0 {
			fail(w, 400, in.Provider+" sign-in is not set up")
			return
		}
		id, err := p.Verify(in.IDToken)
		if err != nil {
			fail(w, 401, "sign-in failed: "+err.Error())
			return
		}
		key = in.Provider + ":" + id.Sub
		em := strings.ToLower(id.Email)
		ownerLogin = (in.Provider == "apple" && ownerEmails[em]) || (in.Provider == "google" && ownerGoogle[em])
	case "key":
		// 19 Dec 2026: every iPhone joins the server by itself, with no Apple sign-in sheet. Its own identity key
		// (the one that already protects its messages) proves the iTeam ID through the claim below.
		if in.Claim == nil {
			fail(w, 400, "key sign-in needs a claim")
			return
		}
	case "dev":
		if !s.dev || in.IDToken == "" {
			fail(w, 400, "unknown provider")
			return
		}
		key = "dev:" + in.IDToken
	default:
		fail(w, 400, "unknown provider")
		return
	}
	// 18 Dec 2026: "windows" is the PC app (desktop/). It has no push; it collects while it is open.
	if in.Device.Platform != "ios" && in.Device.Platform != "android" && in.Device.Platform != "windows" {
		fail(w, 400, "device.platform must be ios, android or windows")
		return
	}
	if !idRe.MatchString(in.Device.ID) {
		in.Device.ID = randID(12)
	}

	// iPhone bridge: keep the existing iTeam (iCloud) ID, proven with its identity key.
	var legacyID string
	var legacyProfile *ckProfile
	if in.Claim != nil {
		id, p, err := s.verifyClaim(in.Claim)
		if err != nil {
			fail(w, 401, err.Error())
			return
		}
		legacyID, legacyProfile = id, p
		if in.Provider == "key" {
			key = "key:" + legacyID
		}
	}

	// Link code (from "Move my account") attaches this new login to an existing account.
	var linkUser string
	if in.LinkCode != "" {
		s.linkMu.Lock()
		lc, ok := s.links[in.LinkCode]
		if ok {
			delete(s.links, in.LinkCode)
		}
		s.linkMu.Unlock()
		if !ok || time.Now().After(lc.expires) {
			fail(w, 400, "move code expired — make a new one on your old phone")
			return
		}
		linkUser = lc.user
	}

	st := s.st
	st.mu.Lock()
	defer st.mu.Unlock()
	userID, known := st.idents[key]
	isNew := false
	if legacyID != "" {
		if known && userID != legacyID {
			fail(w, 409, "this Apple ID is already linked to another iTeam account")
			return
		}
		u := User{ID: legacyID, Created: time.Now().UTC()}
		if old := st.users[legacyID]; old != nil {
			u = *old
		} else {
			isNew = true
		}
		u.Name, u.PubKey, u.Pic = legacyProfile.Name, legacyProfile.PubKey, legacyProfile.Pic
		st.write("user", u)
		userID = legacyID
		if !known {
			st.write("ident", identOp{Key: key, User: userID})
		}
	} else if linkUser != "" {
		if known && userID != linkUser {
			fail(w, 409, "this login already belongs to another iTeam account")
			return
		}
		if st.users[linkUser] == nil {
			fail(w, 400, "account not found")
			return
		}
		userID = linkUser
		if !known {
			st.write("ident", identOp{Key: key, User: userID})
		}
	} else if !known {
		userID = "u_" + randID(15)
		isNew = true
		st.write("user", User{ID: userID, Created: time.Now().UTC()})
		st.write("ident", identOp{Key: key, User: userID})
	}
	// A device id belongs to one account. Someone else's id is replaced.
	if d := st.devices[in.Device.ID]; d != nil && d.UserID != userID {
		in.Device.ID = randID(12)
	}
	dev := Device{ID: in.Device.ID, UserID: userID, Platform: in.Device.Platform,
		PushToken: in.Device.PushToken, Sandbox: in.Device.Sandbox, LastActive: time.Now().UTC()}
	if old := st.devices[dev.ID]; old != nil {
		// The same phone signing in again keeps its whole place in the queue. 20 Dec 2026: only Cursor was kept, so
		// the bulk lane's place was forgotten; the phone's next acknowledgement then moved it up to the live place
		// and every bulk item it had not read yet (history, repairs, replays) was deleted. Data loss, fixed here.
		dev.Cursor, dev.Bulk, dev.Lanes, dev.Ver, dev.Region = old.Cursor, old.Bulk, old.Lanes, old.Ver, old.Region
		if dev.PushToken == "" {
			dev.PushToken, dev.Sandbox = old.PushToken, old.Sandbox // signing in before the push token is known must not wipe it
		}
	}
	st.write("device", dev)
	tok := randID(32)
	if ownerLogin && st.idents["owner:"+userID] == "" {
		st.write("ident", identOp{Key: "owner:" + userID, User: userID})
	}
	st.write("session", Session{Hash: hashToken(tok), UserID: userID, DeviceID: dev.ID, Created: time.Now().UTC()})
	writeJSON(w, 200, map[string]any{"token": tok, "userID": userID, "deviceID": dev.ID, "isNew": isNew})
}

func (s *Server) logout(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	s.st.mu.Lock()
	s.st.beginBatch()
	s.st.write("unsession", a.hash)
	// A phone that signed out gets no more notifications for this account (its push token stayed on the device
	// record, so it kept being notified after signing out).
	// Only when this was the device's last session: a phone that signs in again at once has a new session and a
	// new token by the time its old sign-out arrives, and that token has to stay (second review, 20 Dec 2026).
	other := false
	for h, x := range s.st.sessions {
		if x.DeviceID == a.device && h != a.hash {
			other = true
			break
		}
	}
	if d := s.st.devices[a.device]; d != nil && d.PushToken != "" && !other {
		nd := *d
		nd.PushToken = ""
		s.st.write("device", nd)
	}
	s.st.endBatch()
	s.st.mu.Unlock()
	writeJSON(w, 200, map[string]bool{"ok": true})
}

func (s *Server) link(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	code := strings.ToUpper(randID(9))
	code = strings.NewReplacer("-", "X", "_", "Y").Replace(code)
	s.linkMu.Lock()
	for k, v := range s.links {
		if time.Now().After(v.expires) {
			delete(s.links, k)
		}
	}
	s.links[code] = linkCode{user: a.user, expires: time.Now().Add(10 * time.Minute)}
	s.linkMu.Unlock()
	writeJSON(w, 200, map[string]any{"code": code, "expiresIn": 600})
}

// ---------- profile & presence ----------

type profileOut struct {
	UserID string     `json:"userID"`
	Name   string     `json:"name"`
	PubKey string     `json:"pubkey"`
	Pic    []byte     `json:"pic,omitempty"`
	Plus   bool       `json:"plus"`
	QR     string     `json:"qr,omitempty"`
	Seen   *time.Time `json:"seen,omitempty"`
}

func (s *Server) putProfile(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		Name   *string `json:"name"`
		PubKey *string `json:"pubkey"`
		Pic    *[]byte `json:"pic"`
		Plus   *bool   `json:"plus"`
		QR     *string `json:"qr"`
	}
	if err := readJSON(r, maxPic*2, &in); err != nil {
		fail(w, 400, "bad request")
		return
	}
	s.st.mu.Lock()
	defer s.st.mu.Unlock()
	u := *s.st.users[a.user]
	if in.Name != nil {
		u.Name = trim(*in.Name, 80)
	}
	if in.PubKey != nil {
		u.PubKey = trim(*in.PubKey, 200)
	}
	if in.Pic != nil {
		if len(*in.Pic) > maxPic {
			fail(w, 413, "photo too large")
			return
		}
		u.Pic = *in.Pic
	}
	if in.Plus != nil {
		u.Plus = *in.Plus
	}
	if in.QR != nil {
		u.QR = trim(*in.QR, 120)
	}
	s.st.write("user", u)
	writeJSON(w, 200, map[string]bool{"ok": true})
}

// trim cuts s to at most n bytes, never in the middle of a character (a Marathi or Hindi letter is three bytes;
// cutting inside one left a broken character at the end of a long name).
func trim(s string, n int) string {
	if len(s) <= n {
		return s
	}
	for n > 0 && !utf8.RuneStart(s[n]) {
		n--
	}
	return s[:n]
}

// putSeen: the app shares "last seen" only when the user allows it; null hides it.
func (s *Server) putSeen(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		Seen *time.Time `json:"seen"`
	}
	if err := readJSON(r, 1024, &in); err != nil {
		fail(w, 400, "bad request")
		return
	}
	if in.Seen != nil {
		t := time.Now().UTC() // server clock, not the phone's
		in.Seen = &t
	}
	s.st.mu.Lock()
	s.st.writeLazy("seen", seenOp{User: a.user, Seen: in.Seen})
	s.st.mu.Unlock()
	writeJSON(w, 200, map[string]bool{"ok": true})
}

func (s *Server) putDevice(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		PushToken string `json:"pushToken"`
		Sandbox   bool   `json:"sandbox"`
	}
	if err := readJSON(r, 4096, &in); err != nil {
		fail(w, 400, "bad request")
		return
	}
	s.st.mu.Lock()
	defer s.st.mu.Unlock()
	d := s.st.devices[a.device]
	if d == nil {
		fail(w, 404, "device not found")
		return
	}
	nd := *d
	nd.PushToken, nd.Sandbox, nd.LastActive = trim(in.PushToken, 300), in.Sandbox, time.Now().UTC()
	s.st.write("device", nd)
	writeJSON(w, 200, map[string]bool{"ok": true})
}

func (s *Server) profiles(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		IDs      []string `json:"ids"`
		SeenOnly bool     `json:"seenOnly"`
	}
	if err := readJSON(r, 64<<10, &in); err != nil || len(in.IDs) > 500 {
		fail(w, 400, "bad request")
		return
	}
	s.st.mu.Lock()
	defer s.st.mu.Unlock()
	out := []profileOut{}
	asked := map[string]bool{}
	for _, id := range in.IDs {
		if asked[id] {
			continue // one id 500 times, each time with its picture, made a 200 MB answer
		}
		asked[id] = true
		u := s.st.users[id]
		if u == nil || u.PubKey == "" {
			continue
		}
		// The iTeam Plus ✓ is public (shown next to the name), so it comes with "seen" too (20 Dec 2026).
		p := profileOut{UserID: u.ID, Seen: u.Seen, Plus: u.Plus}
		if !in.SeenOnly {
			p.Name, p.PubKey, p.Pic, p.Plus, p.QR = u.Name, u.PubKey, u.Pic, u.Plus, u.QR
		}
		out = append(out, p)
	}
	writeJSON(w, 200, map[string]any{"profiles": out})
}

// ---------- mailbox ----------

type envIn struct {
	ID   string `json:"id"`
	Rcpt string `json:"rcpt"`
	Conv string `json:"conv"`
	Kind int    `json:"kind"`
	Loud bool   `json:"loud"`
	Body []byte `json:"body"`
	Hint []byte `json:"hint"`
	// Hold: the sender has no other way to reach this person (an Android phone writing to an iPhone user), so if
	// they have not connected to this server yet the message may wait for them. iPhones do not ask for it: their
	// messages also travel through iCloud.
	Hold bool `json:"hold"`
	// Lane: "bulk" (repairs, replays, history) or "live". Empty: decided by size (see Envelope.isBulk).
	Lane string `json:"lane"`
}

func (s *Server) send(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		Envelopes []envIn `json:"envelopes"`
	}
	// A large send is read into memory whole (up to 32 MB of text, and again decoded). Only a few at a time, so a
	// handful of phones catching up together cannot use up the server's memory (20 Dec 2026).
	if r.ContentLength < 0 || r.ContentLength > 1<<20 {
		release, ok := s.enterBigSend(a.user, r)
		if !ok {
			fail(w, 503, "busy, try again")
			return
		}
		defer release()
		// It has to keep arriving (see patient): a connection that sends nothing cannot hold its place.
		rc := http.NewResponseController(w)
		r.Body = &patient{r: r.Body, rc: rc, start: time.Now()}
		defer rc.SetReadDeadline(time.Time{})
	}
	if err := readJSON(r, 32<<20, &in); err != nil {
		if stalled(err) {
			// Not the app's mistake: it is told to try again, not that its request was wrong.
			fail(w, 503, "the send stopped arriving, try again")
			return
		}
		fail(w, 400, "bad request")
		return
	}
	// Messages keep flowing after files are refused: they stop only when the disk is almost completely full.
	if free := s.diskFreeCached(); free >= 0 && free < s.minFree()/4 {
		fail(w, 507, "the server's disk is full")
		return
	}
	if len(in.Envelopes) == 0 || len(in.Envelopes) > maxBatch {
		fail(w, 400, "send 1 to 300 envelopes")
		return
	}
	accepted := []string{}
	held := []string{} // accepted, but waiting for someone who has not connected yet
	failed := map[string]string{}
	var jobs []pushJob
	s.st.mu.Lock()
	// One disk flush for the whole send (group commit), still before anyone is answered.
	s.st.beginBatch()
	for _, e := range in.Envelopes {
		switch {
		case !idRe.MatchString(e.ID):
			failed[e.ID] = "bad id"
			continue
		case s.st.users[e.Rcpt] == nil && !(e.Hold && s.holdForLaterLocked(e.Rcpt)):
			failed[e.ID] = "unknown recipient"
			continue
		case len(e.Body) == 0 || len(e.Body) > maxEnvelope || len(e.Hint) > maxHint:
			failed[e.ID] = "size"
			continue
		case s.st.envIDs[e.ID]:
			accepted = append(accepted, e.ID) // retry of something we already have
			continue
		}
		s.st.seq++
		lane := ""
		if e.Lane == "bulk" || e.Lane == "live" {
			lane = e.Lane
		}
		env := Envelope{Seq: s.st.seq, ID: e.ID, Rcpt: e.Rcpt, Sndr: a.user, Conv: trim(e.Conv, 120),
			Kind: e.Kind, Loud: e.Loud, Lane: lane, Body: e.Body, Hint: e.Hint, Created: time.Now().UTC()}
		if err := s.st.write("env", env); err != nil {
			failed[e.ID] = "storage"
			continue
		}
		accepted = append(accepted, e.ID)
		if s.st.users[e.Rcpt] == nil {
			held = append(held, e.ID)
		}
		s.st.notify(e.Rcpt)
		// Pushes only for what a person should notice: an alert for loud items, at most one quiet wake-up per device
		// every 10 minutes for silent changes, and none for bulk data (it is collected when the app is open).
		if env.isBulk() {
			s.speed().count(&s.speed().bulkHeld)
			continue
		}
		for _, d := range s.st.devByUser[e.Rcpt] {
			if d.PushToken != "" && d.ID != a.device {
				if !e.Loud {
					if s.quietAt == nil {
						s.quietAt = map[string]time.Time{}
					}
					if t, ok := s.quietAt[d.ID]; ok && time.Since(t) < quietEvery {
						s.speed().count(&s.speed().quietHeld)
						continue
					}
					s.quietAt[d.ID] = time.Now()
				}
				dc := *d
				jobs = append(jobs, pushJob{dev: &dc, msg: PushMsg{Conv: env.Conv, Sndr: a.user, Hint: e.Hint, Loud: e.Loud}})
			}
		}
	}
	// On the disk before the lock is let go: nobody can be handed a message, or told "accepted" for a repeated one,
	// that a power cut could still take back. (A flush shared between sends, outside the lock, was tried in this
	// audit and taken out again after the independent review: a receiver could collect a message a moment before
	// it was on the disk, and after a power cut the next message would have reused its number and been skipped.)
	err := s.st.endBatch()
	s.st.mu.Unlock()
	if err != nil {
		log.Printf("journal flush: %v", err)
		fail(w, 500, "storage") // the app sends again; what was already kept is recognised by its id
		return
	}
	for _, j := range jobs {
		select {
		case s.pushes <- j:
		default: // queue full: the message is still delivered on next open
		}
	}
	writeJSON(w, 200, map[string]any{"accepted": accepted, "failed": failed, "held": held})
}

// holdForLaterLocked: may a message wait for someone who has not connected to this server yet? (16 Dec 2026)
// An iPhone user who has not turned the server on yet has an iCloud id (it does not start with "u_"); the first time
// they connect, they claim that id and receive what waited. Before this the message was refused ("unknown
// recipient") and never reached them. Limits, so nobody can fill the disk: 1,000 waiting per such id, 100,000 in all.
// Ids made by this server ("u_…") that are not users are deleted accounts: nothing waits for those.
func (s *Server) holdForLaterLocked(rcpt string) bool {
	if !idRe.MatchString(rcpt) || strings.HasPrefix(rcpt, "u_") || len(s.st.inbox[rcpt]) >= maxHeldPerID {
		return false
	}
	held := 0
	for id, l := range s.st.inbox {
		if s.st.users[id] == nil {
			held += len(l)
		}
	}
	return held < maxHeldTotal
}

const (
	maxHeldPerID  = 1000
	maxHeldTotal  = 100000
	maxInboxBytes = 16 << 20 // bodies in one answer to "what is waiting for me"
	maxBulkBytes  = 4 << 20  // bulk bodies in one answer: the live lane is never held up behind a big catch-up
	// maxOldBytes: one answer to an app without lanes (iPhone up to build 196, Android up to 1.0.479). 16 MB took longer
	// than the iPhone's 60-second limit on a slow mobile line, so a phone with a big backlog asked again and again and never
	// got past it (20 Dec 2026: one iPhone 4,699 envelopes / 742 MB behind). Old apps ask again at once while more is waiting.
	maxOldBytes = 4 << 20
)

type envOut struct {
	Seq     int64     `json:"seq"`
	ID      string    `json:"id"`
	Sndr    string    `json:"sndr"`
	Conv    string    `json:"conv"`
	Kind    int       `json:"kind"`
	Loud    bool      `json:"loud"`
	Body    []byte    `json:"body"`
	Created time.Time `json:"created"`
	Lane    string    `json:"lane,omitempty"`
}

// inboxH returns envelopes newer than ?after=<seq>. With ?wait=<seconds> (max 55) it
// holds the request open until something arrives — instant delivery without WebSockets.
//
// Lanes (19 Dec 2026), asked for with ?lanes=1: live items (texts, comments, record changes, key shares) and bulk
// data (repairs, replays, history) are read apart, each with its own place in the queue: ?after= for live and ?bulk=
// for bulk. ?lane=live answers only live items (the app's live line); ?lane=bulk only bulk, at most 4 MB at a time;
// no ?lane: live first, then bulk with the room left. A new comment never waits behind a 700 MB catch-up again.
func (s *Server) inboxH(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	q := r.URL.Query()
	after, _ := strconv.ParseInt(q.Get("after"), 10, 64)
	limit, _ := strconv.Atoi(q.Get("limit"))
	if limit <= 0 || limit > 500 {
		limit = 200
	}
	wait, _ := strconv.Atoi(q.Get("wait"))
	if wait > 55 {
		wait = 55
	}
	lanes := q.Get("lanes") == "1"
	lane := q.Get("lane")
	bulkAfter, bulkErr := strconv.ParseInt(q.Get("bulk"), 10, 64)
	deadline := time.Now().Add(time.Duration(wait) * time.Second)
	for {
		s.st.mu.Lock()
		d := s.st.devices[a.device]
		if after == 0 && d != nil {
			after = d.Cursor
		}
		if lanes && (bulkErr != nil || bulkAfter == 0) && d != nil {
			if d.Lanes {
				bulkAfter = d.Bulk
			} else {
				bulkAfter = d.Cursor
			}
		}
		out := []envOut{}
		more, bulkMore := false, false
		total := 0
		list := s.st.inbox[a.user]
		if !lanes {
			for _, e := range list {
				if e.Seq <= after {
					continue
				}
				// One answer holds at most 4 MB of bodies (and always at least one message); the phone asks for the rest.
				if len(out) == limit || (len(out) > 0 && total+e.bodySize() > maxOldBytes) {
					more = true
					break
				}
				total += e.bodySize()
				lane := ""
				if e.isBulk() {
					lane = "bulk"
				}
				out = append(out, envOut{e.Seq, e.ID, e.Sndr, e.Conv, e.Kind, e.Loud, e.Body, e.Created, lane})
			}
		} else {
			if lane != "bulk" {
				for _, e := range list {
					if e.Seq <= after || e.isBulk() {
						continue
					}
					if len(out) == limit || (len(out) > 0 && total+e.bodySize() > maxInboxBytes) {
						more = true
						break
					}
					total += e.bodySize()
					out = append(out, envOut{e.Seq, e.ID, e.Sndr, e.Conv, e.Kind, e.Loud, e.Body, e.Created, ""})
				}
			}
			if lane != "live" && !more {
				bt, nb := 0, 0
				for _, e := range list {
					if e.Seq <= bulkAfter || !e.isBulk() {
						continue
					}
					if len(out) == limit || (nb > 0 && bt+e.bodySize() > maxBulkBytes) {
						bulkMore = true
						break
					}
					bt += e.bodySize()
					nb++
					out = append(out, envOut{e.Seq, e.ID, e.Sndr, e.Conv, e.Kind, e.Loud, e.Body, e.Created, "bulk"})
				}
			}
		}
		if len(out) > 0 || wait <= 0 || time.Now().After(deadline) {
			s.st.mu.Unlock()
			if len(out) > 0 {
				created := make([]time.Time, len(out))
				for i := range out {
					created[i] = out[i].Created
				}
				s.speed().handedOut(a.device, out, created)
			}
			// The bodies are read from their files here, outside the lock, so nobody else waits on the disk.
			for i := range out {
				b, err := s.st.body(out[i].Seq, out[i].Body)
				if err != nil {
					// Expired a moment ago, or its file is gone: it goes out empty so the phone's place in the
					// queue still moves past it (leaving it out would make the phone ask for it for ever).
					log.Printf("message %d has no body file: %v", out[i].Seq, err)
					b = []byte{}
				}
				out[i].Body = b
			}
			res := map[string]any{"envelopes": out, "more": more}
			if lanes {
				res["lanes"], res["bulkMore"] = true, bulkMore
			}
			writeJSONz(w, r, 200, res)
			return
		}
		c := s.st.wait(a.user)
		s.st.mu.Unlock()
		select {
		case <-c:
		case <-time.After(time.Until(deadline)):
		case <-r.Context().Done():
			s.st.mu.Lock()
			s.st.unwait(a.user, c)
			s.st.mu.Unlock()
			return
		}
		s.st.mu.Lock()
		s.st.unwait(a.user, c)
		s.st.mu.Unlock()
	}
}

// writeJSONz: like writeJSON, gzipped when the app accepts it (the bodies travel as base64 text, a third bigger
// than the data; gzip takes most of that back).
func writeJSONz(w http.ResponseWriter, r *http.Request, code int, v any) {
	if !strings.Contains(r.Header.Get("Accept-Encoding"), "gzip") {
		writeJSON(w, code, v)
		return
	}
	// 20 Dec 2026, from a profile under load: a new compressor was made for every answer (a few hundred KB of
	// memory each, cleared and then thrown away), which kept the server busy collecting garbage — most of its
	// processor time. Compressors are now reused, and an answer under 1 KB ("nothing new") is sent as it is.
	buf := jsonBufs.Get().(*bytes.Buffer)
	buf.Reset()
	defer func() {
		if buf.Cap() <= 1<<20 {
			jsonBufs.Put(buf) // a rare 16 MB answer is not kept around
		}
	}()
	if err := json.NewEncoder(buf).Encode(v); err != nil {
		fail(w, 500, "encoding")
		return
	}
	w.Header().Set("content-type", "application/json")
	w.Header().Add("vary", "accept-encoding")
	if buf.Len() < 1024 {
		w.WriteHeader(code)
		w.Write(buf.Bytes())
		return
	}
	w.Header().Set("content-encoding", "gzip")
	w.WriteHeader(code)
	gz := gzipWriters.Get().(*gzip.Writer)
	gz.Reset(w)
	gz.Write(buf.Bytes())
	gz.Close()
	gz.Reset(io.Discard) // do not keep this answer's connection alive through the pool
	gzipWriters.Put(gz)
}

var (
	gzipWriters = sync.Pool{New: func() any { z, _ := gzip.NewWriterLevel(io.Discard, gzip.BestSpeed); return z }}
	jsonBufs    = sync.Pool{New: func() any { return new(bytes.Buffer) }}
)

// ack: "this device has safely stored everything up to seq". Once every device of the
// user has acked an envelope, it is deleted from the server.
func (s *Server) ack(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		UpTo  int64 `json:"upTo"`
		Bulk  int64 `json:"bulk"`
		Lanes bool  `json:"lanes"`
	}
	if err := readJSON(r, 1024, &in); err != nil {
		fail(w, 400, "bad request")
		return
	}
	s.st.mu.Lock()
	// Never past what exists: a wrong number from an app would otherwise put this device ahead of every message
	// still to come, and each one would be deleted before the device saw it.
	if in.UpTo > s.st.seq {
		in.UpTo = s.st.seq
	}
	if in.Bulk > s.st.seq {
		in.Bulk = s.st.seq
	}
	if in.UpTo < 0 {
		in.UpTo = 0
	}
	if in.Bulk < 0 {
		in.Bulk = 0
	}
	s.st.writeLazy("ack", ackOp{Device: a.device, Cursor: in.UpTo, Bulk: in.Bulk, Lanes: in.Lanes, At: time.Now().UTC()})
	s.cleanUserLocked(a.user, time.Now())
	s.st.mu.Unlock()
	writeJSON(w, 200, map[string]bool{"ok": true})
}

// cleanUserLocked deletes envelopes every active device has acked, and anything past the TTL.
func (s *Server) cleanUserLocked(user string, now time.Time) {
	minLive, minBulk := int64(-1), int64(-1)
	lanes := false
	for _, d := range s.st.devByUser[user] {
		if now.Sub(d.LastActive) > deviceIdleTTL {
			continue
		}
		b := d.Cursor
		if d.Lanes {
			b, lanes = d.Bulk, true
		}
		if minLive < 0 || d.Cursor < minLive {
			minLive = d.Cursor
		}
		if minBulk < 0 || b < minBulk {
			minBulk = b
		}
	}
	list := s.st.inbox[user]
	if len(list) == 0 {
		return
	}
	x := delEnvs{Rcpt: user, Before: now.Add(-envelopeTTL), Lanes: lanes}
	if minLive > 0 {
		x.UpTo = minLive
	}
	if minBulk > 0 {
		x.Bulk = minBulk
	}
	for _, e := range list {
		if x.drops(e) {
			s.st.writeLazy("delenvs", x)
			return
		}
	}
}

// ---------- encrypted files ----------

func (s *Server) putBlob(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	id := r.PathValue("id")
	if !idRe.MatchString(id) {
		fail(w, 400, "bad id")
		return
	}
	s.st.mu.Lock()
	existing := s.st.blobs[id]
	s.st.mu.Unlock()
	if existing != nil {
		if existing.Owner != a.user {
			fail(w, 409, "id taken")
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true, "size": existing.Size})
		return
	}
	release, code, msg := s.reserveFile(a.user, r.ContentLength)
	if msg != "" {
		fail(w, code, msg)
		return
	}
	defer release()
	tmp := s.st.blobPath(id) + ".part" + randID(4)
	f, err := os.OpenFile(tmp, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0o600)
	if err != nil {
		fail(w, 500, "storage")
		return
	}
	n, err := io.Copy(f, io.LimitReader(r.Body, maxBlob+1))
	f.Sync()
	f.Close()
	if err != nil || n == 0 || n > maxBlob {
		os.Remove(tmp)
		if n > maxBlob {
			fail(w, 413, "file too large (100 MB max)")
		} else {
			fail(w, 400, "upload failed")
		}
		return
	}
	if err := os.Rename(tmp, s.st.blobPath(id)); err != nil {
		os.Remove(tmp)
		fail(w, 500, "storage")
		return
	}
	s.st.mu.Lock()
	werr := s.st.write("blob", BlobMeta{ID: id, Owner: a.user, Size: n, Created: time.Now().UTC()})
	s.st.mu.Unlock()
	if werr != nil {
		fail(w, 500, "storage") // not recorded: the app must not be told the file is kept
		return
	}
	writeJSON(w, 200, map[string]any{"ok": true, "size": n})
}

// getBlob: files are encrypted with a per-file key only chat members have, and ids are
// random, so any signed-in user may fetch by id (same as CloudKit today).
func (s *Server) getBlob(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	id := r.PathValue("id")
	s.st.mu.Lock()
	b := s.st.blobs[id]
	s.st.mu.Unlock()
	if b == nil || !idRe.MatchString(id) {
		fail(w, 404, "file expired or not found")
		return
	}
	w.Header().Set("content-type", "application/octet-stream")
	http.ServeFile(w, r, s.st.blobPath(id))
}

// ---------- account ----------

func (s *Server) deleteMe(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	s.st.mu.Lock()
	s.st.write("deluser", a.user)
	s.st.mu.Unlock()
	s.crushForget(a.user)
	log.Printf("account deleted")
	writeJSON(w, 200, map[string]bool{"ok": true})
}

// ---- Recovery PIN: the locked copy of a person's security key

const (
	keyboxMax      = 2 << 10
	keyboxTries    = 10 // wrong PINs allowed in a row
	keyboxLockTime = 24 * time.Hour
)

func tagHash(tag string) string {
	h := sha256.Sum256([]byte("iteam-keybox-tag:" + tag))
	return hex.EncodeToString(h[:])
}

// keyboxInfo: is a locked key saved for me? (Never the key itself.)
func (s *Server) keyboxInfo(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	s.st.mu.Lock()
	u := s.st.users[a.user]
	set := u != nil && u.KeyBox != ""
	s.st.mu.Unlock()
	writeJSON(w, 200, map[string]bool{"set": set})
}

// keyboxPut: a phone that holds the key saves (or replaces) its locked copy.
func (s *Server) keyboxPut(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		Box string `json:"box"`
		Tag string `json:"tag"`
	}
	if err := readJSON(r, keyboxMax*2, &in); err != nil || in.Box == "" || len(in.Box) > keyboxMax || len(in.Tag) < 32 || len(in.Tag) > 200 {
		fail(w, 400, "bad request")
		return
	}
	s.st.mu.Lock()
	defer s.st.mu.Unlock()
	u := *s.st.users[a.user]
	u.KeyBox, u.KeyTag, u.KeyFails, u.KeyFailAt = in.Box, tagHash(in.Tag), 0, nil
	s.st.write("user", u)
	writeJSON(w, 200, map[string]bool{"ok": true})
}

// keyboxOpen: hands the locked copy to its owner when the check value made from the PIN is right.
// Ten wrong tries in a row lock it for a day, so a six-digit PIN cannot be guessed through the server.
func (s *Server) keyboxOpen(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		Tag string `json:"tag"`
	}
	if err := readJSON(r, 4<<10, &in); err != nil || in.Tag == "" {
		fail(w, 400, "bad request")
		return
	}
	s.st.mu.Lock()
	defer s.st.mu.Unlock()
	u := *s.st.users[a.user]
	if u.KeyBox == "" {
		fail(w, 404, "none")
		return
	}
	now := time.Now()
	if u.KeyFails >= keyboxTries && u.KeyFailAt != nil {
		if now.Sub(*u.KeyFailAt) < keyboxLockTime {
			writeJSON(w, 429, map[string]any{"error": "locked", "minutes": int(keyboxLockTime.Minutes() - now.Sub(*u.KeyFailAt).Minutes())})
			return
		}
		u.KeyFails = 0
	}
	if subtle.ConstantTimeCompare([]byte(tagHash(in.Tag)), []byte(u.KeyTag)) != 1 {
		u.KeyFails++
		u.KeyFailAt = &now
		s.st.write("user", u)
		writeJSON(w, 403, map[string]any{"error": "wrong", "left": keyboxTries - u.KeyFails})
		return
	}
	if u.KeyFails != 0 {
		u.KeyFails, u.KeyFailAt = 0, nil
		s.st.write("user", u)
	}
	writeJSON(w, 200, map[string]string{"box": u.KeyBox})
}

// keyboxDelete: forget the locked copy (the person switched the recovery PIN off, or started again with a new key).
func (s *Server) keyboxDelete(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	s.st.mu.Lock()
	defer s.st.mu.Unlock()
	u := *s.st.users[a.user]
	u.KeyBox, u.KeyTag, u.KeyFails, u.KeyFailAt = "", "", 0, nil
	s.st.write("user", u)
	writeJSON(w, 200, map[string]bool{"ok": true})
}

// testPush (19 Dec 2026): Settings → Notifications → "Send me a test notification". Pushes to each of my devices now and
// says what Apple / Google answered, so a phone that gets no notifications shows where they stop.
func (s *Server) testPush(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	s.st.mu.Lock()
	var devs []Device
	for _, d := range s.st.devByUser[a.user] {
		devs = append(devs, *d)
	}
	s.st.mu.Unlock()
	out := []map[string]any{}
	for i := range devs {
		d := devs[i]
		res := map[string]any{"platform": d.Platform, "thisDevice": d.ID == a.device, "hasToken": d.PushToken != ""}
		switch {
		case d.PushToken == "":
			res["result"] = "no push token from this device yet"
		case s.pusher == nil:
			res["result"] = "push is not set up on the server"
		default:
			gone, err := s.pusher.Send(&d, PushMsg{Conv: "test", Sndr: a.user, Loud: true, Text: "Test notification ✓ — notifications work on this device"})
			switch {
			case err != nil:
				res["result"] = "error: " + err.Error()
			case gone:
				res["result"] = "Apple / Google say this device's token is no longer valid"
			default:
				res["result"] = "sent"
			}
		}
		out = append(out, res)
	}
	writeJSON(w, 200, map[string]any{"devices": out})
}
