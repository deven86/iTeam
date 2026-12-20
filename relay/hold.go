package main

import (
	"bytes"
	"errors"
	"io"
	"net"
	"net/http"
	"os"
	"strconv"
	"strings"
	"time"
)

// Answers are sent only after the handler has returned.
//
// Many handlers write their answer with the store's lock held, and writing to the network can wait for the other
// side: one client that asked for a long list and then did not read it stopped the whole server, for as long as it
// liked, without signing in. (Found by the second independent review, 20 Dec 2026. The server before the audit
// did the same.) So every answer except a file download is collected in memory first and sent after the handler
// is done, which is after it has let go of the lock. A long answer goes out in pieces, each of which has to be
// taken within half a minute, and only a few long answers are on their way to one requester at a time.

type held struct {
	http.ResponseWriter
	code int
	buf  bytes.Buffer
}

func (h *held) WriteHeader(code int) {
	if h.code == 0 {
		h.code = code
	}
}

func (h *held) Write(p []byte) (int, error) {
	if h.code == 0 {
		h.code = 200
	}
	return h.buf.Write(p)
}

// Unwrap lets http.NewResponseController reach the connection (a large send sets its own reading deadline).
func (h *held) Unwrap() http.ResponseWriter { return h.ResponseWriter }

const (
	holdSmall    = 64 << 10         // an answer up to this size needs no place
	holdStep     = 64 << 10         // a long answer goes out in pieces of this size…
	holdPerKey   = 4                // long answers on their way to one person (or one address) at a time…
	holdKeyShare = 4                // …which together take a quarter of their room at most (one answer always may go)
	holdAnon     = 8                // people who are not signed in share an eighth of the budget, apart from the rest
	holdWait     = 10 * time.Second // how long an answer waits for a place before the app is told to try again
)

// holdStepTime: …each piece of a long answer has to be taken within this time. (A variable only so that a test can
// shorten it; nothing else changes it.)
var holdStepTime = 30 * time.Second

// holdBudget: long answers that may be waiting in memory to be collected, all together.
func (s *Server) holdBudget() int64 {
	if s.holdMax > 0 {
		return s.holdMax
	}
	return envMB("RELAY_ANSWER_MAX_MB", 128)
}

// streams: a file download — exactly GET (or HEAD) /v1/blobs/{id} and /v1/vault/{id}/f/{name}. It goes from the disk
// to the network as it is read, with no lock held, and is never kept in memory. (Third check, 20 Dec 2026: the
// match was looser — a vault whose id is "f" made its list count as a download — and a HEAD for a file was
// answered with length 0.)
func streams(r *http.Request) bool {
	if r.Method != "GET" && r.Method != "HEAD" {
		return false
	}
	p := strings.Split(r.URL.EscapedPath(), "/") // "", "v1", …  — cut the way the routes are matched
	return (len(p) == 4 && p[1] == "v1" && p[2] == "blobs" && p[3] != "") ||
		(len(p) == 6 && p[1] == "v1" && p[2] == "vault" && p[4] == "f" && p[3] != "" && p[5] != "")
}

// requester: the signed-in person when the session is real, else the address — and which of the two it is.
// By person and not by device or session: one account signing in again and again would get fresh places each time.
func (s *Server) requester(r *http.Request) (key string, signedIn bool) {
	if h := r.Header.Get("Authorization"); strings.HasPrefix(h, "Bearer ") && len(h) > 27 {
		th := hashToken(strings.TrimPrefix(h, "Bearer "))
		user := ""
		s.st.mu.Lock()
		if se := s.st.sessions[th]; se != nil {
			user, signedIn = se.UserID, true
		}
		s.st.mu.Unlock()
		if signedIn {
			return "u:" + user, true
		}
	}
	return "ip:" + limitIP(r), false
}

// enterLongAnswer waits for a place for one long answer.
//
// Two rooms (third check, 20 Dec 2026). There was one, and a few addresses that asked for long lists without
// signing in and then read them slowly, or not at all, held all of it: everyone else's catch-up was told "busy".
// Now people who are not signed in have a small room of their own, and nothing they do keeps an answer to a
// signed-in app waiting. Inside a room one requester gets a quarter at most, so it takes several accounts to fill
// it (accounts are free to make — that much is still possible, and is on the list of open items).
func (s *Server) enterLongAnswer(key string, signedIn bool, size int64, r *http.Request) (release func(), ok bool) {
	room, which := s.holdBudget()/holdAnon, 0
	if signedIn {
		room, which = s.holdBudget()-room, 1
	}
	until := time.Now().Add(holdWait)
	for {
		s.freeMu.Lock()
		if s.longBy == nil {
			s.longBy, s.longKeyBytes = map[string]int{}, map[string]int64{}
		}
		// One answer always gets its turn: alone for its requester when it is bigger than a requester's share, and
		// alone in the room when it is bigger than the room.
		mine, all := s.longKeyBytes[key], s.longBytes[which]
		if s.longBy[key] < holdPerKey && (mine == 0 || mine+size <= room/holdKeyShare) && (all == 0 || all+size <= room) {
			s.longBy[key]++
			s.longKeyBytes[key] += size
			s.longBytes[which] += size
			s.freeMu.Unlock()
			return func() {
				s.freeMu.Lock()
				if s.longBy[key]--; s.longBy[key] <= 0 {
					delete(s.longBy, key)
					delete(s.longKeyBytes, key)
				} else {
					s.longKeyBytes[key] -= size
				}
				s.longBytes[which] -= size
				s.freeMu.Unlock()
			}, true
		}
		s.freeMu.Unlock()
		if time.Now().After(until) || r.Context().Err() != nil {
			return nil, false
		}
		time.Sleep(25 * time.Millisecond)
	}
}

func (s *Server) hold(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		rc := http.NewResponseController(w)
		if s.st.stopped() {
			// The journal could not be flushed: nothing is handed out or accepted until the program has started again.
			rc.SetWriteDeadline(time.Now().Add(holdStepTime))
			w.Header().Set("x-content-type-options", "nosniff")
			fail(w, 503, "storage, try again")
			return
		}
		if streams(r) {
			rc.SetWriteDeadline(time.Time{}) // no deadline left over from an earlier answer on this connection
			next.ServeHTTP(w, r)
			return
		}
		h := &held{ResponseWriter: w}
		next.ServeHTTP(h, r)
		if h.code == 0 {
			h.code = 200
		}
		body := h.buf.Bytes()
		if len(body) > holdSmall {
			key, signedIn := s.requester(r)
			release, ok := s.enterLongAnswer(key, signedIn, int64(len(body)), r)
			if !ok {
				s.speed().count(&s.speed().busy)
				w.Header().Del("content-encoding")
				rc.SetWriteDeadline(time.Now().Add(holdStepTime))
				fail(w, 503, "busy, try again")
				return
			}
			defer release()
		}
		if h.code != 204 && h.code != 304 {
			w.Header().Set("content-length", strconv.Itoa(len(body)))
		}
		rc.SetWriteDeadline(time.Now().Add(holdStepTime))
		w.WriteHeader(h.code)
		for len(body) > 0 {
			n := len(body)
			if n > holdStep {
				n = holdStep
			}
			rc.SetWriteDeadline(time.Now().Add(holdStepTime))
			if _, err := w.Write(body[:n]); err != nil {
				return
			}
			body = body[n:]
		}
	})
}

// A large send may take as long as it needs while it keeps arriving — a phone on a slow line — and ends when
// nothing has come for bigSendIdle, or when after its first minute it has been slower than bigSendSlowest on
// average. (The first version gave the whole send one deadline worked out from its stated size: a 1 MB send
// arriving at 8 KB a second was cut off and refused, and a connection that stated 32 MB and sent nothing kept its
// place for 28 minutes. Second independent review.)
const (
	bigSendFirst   = 10 * time.Second // for the first of it to arrive (a connection that only said how much it would send)
	bigSendIdle    = 45 * time.Second // between one piece and the next
	bigSendSlowest = 2 << 10          // bytes a second, on average, after the first minute
)

var errTooSlow = errors.New("the send is arriving too slowly")

type patient struct {
	r     io.ReadCloser
	rc    *http.ResponseController
	start time.Time
	n     int64
}

func (p *patient) Read(b []byte) (int, error) {
	if el := time.Since(p.start); el > time.Minute && float64(p.n) < el.Seconds()*bigSendSlowest {
		return 0, errTooSlow
	}
	wait := bigSendIdle
	if p.n == 0 {
		wait = bigSendFirst
	}
	p.rc.SetReadDeadline(time.Now().Add(wait))
	n, err := p.r.Read(b)
	p.n += int64(n)
	return n, err
}

func (p *patient) Close() error { return p.r.Close() }

// stalled: reading the request ended because it stopped arriving, not because it was wrong.
func stalled(err error) bool {
	var ne net.Error
	return errors.Is(err, errTooSlow) || errors.Is(err, os.ErrDeadlineExceeded) || (errors.As(err, &ne) && ne.Timeout())
}
