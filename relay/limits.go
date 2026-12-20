package main

// Limits that keep one person — signed in or not — from using up the server's disk or memory (20 Dec 2026).
// Before these, any signed-in account could upload files until the disk was full, and anyone at all could post
// crash reports until the memory was: either stopped iTeam for everybody.
//
// Each has a default and can be changed in the server's settings file (megabytes):
//   RELAY_MIN_FREE_MB   1024   files are refused when the disk has less than this free (messages: a quarter of it)
//   RELAY_BLOB_USER_MB  5120   files one account may keep on the server at a time (they expire after 45 days)
//   RELAY_PUB_USER_MB   8      public records (rooms, room messages, …) one account may keep
//   RELAY_PUB_MAX_MB    64     all public records together — they are held in memory, and a snapshot needs
//                              several times their size for a moment (measured by the independent review:
//                              at 256 MB a snapshot took about 1 GB and 3 seconds — too much for a 1 GB server)

import (
	"net"
	"net/http"
	"os"
	"strconv"
	"time"
)

const (
	pubMaxRecord   = 64 << 10  // one public record (a room message is a few hundred bytes)
	pubMaxCrash    = 256 << 10 // one crash report
	pubMaxAnonRec  = 96 << 10  // one crash report from an app that is not signed in (the apps send up to 60,000 characters)
	pubMaxAnon     = 200       // crash reports kept from apps that are not signed in (the newest stay)
	pubMaxAnonOps  = 5         // … and how many one request may bring
	pubMaxCrashOne = 30        // crash reports kept from one account (the newest stay)
	pubMaxAnswer   = 8 << 20   // records in one answer to a query
	maxClaims      = 500       // sign-in challenges waiting at once
	maxClaimsPerIP = 10
	maxPairsPerIP  = 10
	deviceGoneTTL  = 180 * 24 * time.Hour // a device unused this long is forgotten, with its sessions
)

func envMB(k string, def int64) int64 {
	if v, err := strconv.ParseInt(os.Getenv(k), 10, 64); err == nil && v > 0 {
		return v << 20
	}
	return def << 20
}

func (s *Server) minFree() int64 {
	if s.minFreeBytes > 0 {
		return s.minFreeBytes
	}
	return envMB("RELAY_MIN_FREE_MB", 1024)
}

func (s *Server) blobQuota() int64 {
	if s.blobUserMax > 0 {
		return s.blobUserMax
	}
	return envMB("RELAY_BLOB_USER_MB", 5120)
}

func (s *Server) pubUserQuota() int64 {
	if s.pubUserMax > 0 {
		return s.pubUserMax
	}
	return envMB("RELAY_PUB_USER_MB", 8)
}

func (s *Server) pubQuota() int64 {
	if s.pubMax > 0 {
		return s.pubMax
	}
	return envMB("RELAY_PUB_MAX_MB", 64)
}

// crashQuota: all crash reports together. They are kept apart from everything else and, when this is passed, the
// oldest go: a wave of crashes after a bad release must never stop people from using rooms or raising a grievance.
func (s *Server) crashQuota() int64 {
	if s.crashMax > 0 {
		return s.crashMax
	}
	return envMB("RELAY_CRASH_MAX_MB", 32)
}

const (
	bigSendSlots   = 8 // large sends being read into memory at the same time
	bigSendPerUser = 2 // … and by one account (two of its devices catching up together)
)

func (s *Server) bigSendGate() chan struct{} {
	s.freeMu.Lock()
	defer s.freeMu.Unlock()
	if s.bigSends == nil {
		s.bigSends = make(chan struct{}, bigSendSlots)
	}
	return s.bigSends
}

// enterBigSend lets a large send in, or says no. One account holds at most two places, so a single account (or a
// phone on a dead-slow line) cannot keep everybody else's large sends out; send() also sets a time limit on the
// body arriving. (Both found by the independent review: four connections that sent nothing held all four places.)
func (s *Server) enterBigSend(user string, r *http.Request) (release func(), ok bool) {
	gate := s.bigSendGate()
	s.freeMu.Lock()
	if s.bigByUser == nil {
		s.bigByUser = map[string]int{}
	}
	if s.bigByUser[user] >= bigSendPerUser {
		s.freeMu.Unlock()
		return nil, false
	}
	s.bigByUser[user]++
	s.freeMu.Unlock()
	leave := func() {
		s.freeMu.Lock()
		if s.bigByUser[user]--; s.bigByUser[user] <= 0 {
			delete(s.bigByUser, user)
		}
		s.freeMu.Unlock()
	}
	select {
	case gate <- struct{}{}:
		return func() { <-gate; leave() }, true
	case <-time.After(20 * time.Second):
	case <-r.Context().Done():
	}
	leave()
	return nil, false
}

// diskFreeCached: free bytes on the data disk, looked up at most once a second (-1 when it cannot be told).
func (s *Server) diskFreeCached() int64 {
	s.freeMu.Lock()
	defer s.freeMu.Unlock()
	if time.Since(s.freeAt) > time.Second {
		s.freeLast, s.freeAt = diskFree(s.st.dir), time.Now()
	}
	return s.freeLast
}

// How a refusal for space is answered. An account at its own limit gets 413: the apps in use treat every 5xx as
// "the server is busy" and try the same thing again — Android and PC hold everything else in their queue behind
// it — so with 507 an account at its limit could not have sent anything at all, not even text, until its old files
// ran out. With 413 the app gives that one file up and carries on. The server itself being full stays 507: that
// passes, and waiting for it loses nothing.
const (
	codeAccountFull = 413
	codeServerFull  = 507
)

// reserveFile sets aside room for size more bytes from this account, or says why it cannot (msg "" when it can).
// size < 0: the app did not say how big the file is; the largest allowed file is assumed.
// The room is set aside the moment it is checked, and counts files on their way and unfinished resumable uploads
// as well as finished files. (Found by the independent review: uploads that passed the check together, and pieces
// of unfinished uploads, were not counted, so an account could hold far more than its space.)
// Call release when the upload is over, whether it worked or not.
func (s *Server) reserveFile(user string, size int64) (release func(), code int, msg string) {
	if size < 0 || size > maxBlob {
		size = maxBlob
	}
	free := s.diskFreeCached()
	s.st.mu.Lock()
	used := s.st.blobByOwner[user]
	s.st.mu.Unlock()
	s.freeMu.Lock()
	defer s.freeMu.Unlock()
	// Room promised to uploads that are on their way counts too: several arriving together each saw the same free
	// disk and all passed (second review, 20 Dec 2026).
	if free >= 0 && free-s.pendAll-size < s.minFree() {
		return nil, codeServerFull, "the server's disk is full"
	}
	if s.pend == nil {
		s.pend = map[string]int64{}
	}
	if used+s.pend[user]+size > s.blobQuota() {
		return nil, codeAccountFull, "this account has reached its file space on the server; files are removed after 45 days"
	}
	s.pend[user] += size
	s.pendAll += size
	return func() { s.unpend(user, size) }, 0, ""
}

func (s *Server) unpend(user string, n int64) {
	s.freeMu.Lock()
	if s.pend[user] -= n; s.pend[user] <= 0 {
		delete(s.pend, user)
	}
	if s.pendAll -= n; s.pendAll < 0 {
		s.pendAll = 0
	}
	s.freeMu.Unlock()
}

// partGrew: n more bytes of an unfinished resumable upload are on the disk; they count against the account until
// the upload is finished (partDone) or thrown away. Unfinished uploads from before a restart are not counted.
func (s *Server) partGrew(path, user string, n int64) {
	s.freeMu.Lock()
	if s.parts == nil {
		s.parts = map[string]*partAcct{}
	}
	if s.pend == nil {
		s.pend = map[string]int64{}
	}
	p := s.parts[path]
	if p == nil {
		p = &partAcct{user: user}
		s.parts[path] = p
	}
	p.n += n
	s.pend[user] += n
	s.pendAll += n
	s.freeMu.Unlock()
}

// partDone: the unfinished upload at path is finished or gone.
func (s *Server) partDone(path string) {
	s.freeMu.Lock()
	p := s.parts[path]
	delete(s.parts, path)
	s.freeMu.Unlock()
	if p != nil {
		s.unpend(p.user, p.n)
	}
}

type partAcct struct {
	user string
	n    int64
}

// limitIP: the address a request is counted under. A home or mobile IPv6 connection owns a whole /64, so those are
// counted together — otherwise one device could pick a new address for every request.
func limitIP(r *http.Request) string {
	h := clientIP(r)
	ip := net.ParseIP(h)
	if ip == nil || ip.To4() != nil {
		return h
	}
	return ip.Mask(net.CIDRMask(64, 128)).String()
}
