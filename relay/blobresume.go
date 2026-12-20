package main

import (
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"sync"
	"time"
)

// Resumable files (19 Dec 2026), like Signal's and Telegram's: a big file goes up in pieces, and after a dropped
// connection the phone asks how much arrived and carries on from there instead of starting again.
//   GET /v1/blobs/{id}/r                 → {"have": bytes} (or {"done": true, "size"} when the file is complete)
//   PUT /v1/blobs/{id}/r?offset=N[&last=1] → appends one piece at exactly N; last=1 completes the file.
// Each person's partial file is their own; complete, it becomes an ordinary file (same rules as PUT /v1/blobs/{id}).

var resumeLocks sync.Map // id → *sync.Mutex

func (s *Server) resumePath(id, user string) string {
	return s.st.blobPath(id) + ".resume." + hashToken(user)[:12]
}

func (s *Server) blobResumeInfo(w http.ResponseWriter, r *http.Request, a ctxAuth) {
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
		writeJSON(w, 200, map[string]any{"done": true, "size": existing.Size})
		return
	}
	var have int64
	if fi, err := os.Stat(s.resumePath(id, a.user)); err == nil {
		have = fi.Size()
	}
	writeJSON(w, 200, map[string]any{"have": have})
}

func (s *Server) blobResumePut(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	id := r.PathValue("id")
	if !idRe.MatchString(id) {
		fail(w, 400, "bad id")
		return
	}
	offset, err := strconv.ParseInt(r.URL.Query().Get("offset"), 10, 64)
	if err != nil || offset < 0 || offset > maxBlob {
		fail(w, 400, "bad offset")
		return
	}
	last := r.URL.Query().Get("last") == "1"
	s.st.mu.Lock()
	existing := s.st.blobs[id]
	s.st.mu.Unlock()
	if existing != nil {
		if existing.Owner != a.user {
			fail(w, 409, "id taken")
			return
		}
		writeJSON(w, 200, map[string]any{"done": true, "size": existing.Size})
		return
	}
	release, code, msg := s.reserveFile(a.user, r.ContentLength)
	if msg != "" {
		fail(w, code, msg)
		return
	}
	defer release()
	mu, _ := resumeLocks.LoadOrStore(id+a.user, &sync.Mutex{})
	mu.(*sync.Mutex).Lock()
	defer mu.(*sync.Mutex).Unlock()
	p := s.resumePath(id, a.user)
	if err := os.MkdirAll(filepath.Dir(p), 0o700); err != nil {
		fail(w, 500, "storage")
		return
	}
	f, err := os.OpenFile(p, os.O_CREATE|os.O_WRONLY|os.O_APPEND, 0o600)
	if err != nil {
		fail(w, 500, "storage")
		return
	}
	fi, _ := f.Stat()
	if fi.Size() != offset {
		f.Close()
		writeJSON(w, 409, map[string]any{"error": "wrong offset", "have": fi.Size()})
		return
	}
	n, err := io.Copy(f, io.LimitReader(r.Body, maxBlob+1-offset))
	f.Sync()
	f.Close()
	total := offset + n
	s.partGrew(p, a.user, n) // what is on the disk counts against the account until the upload is finished
	if total > maxBlob {
		os.Remove(p)
		s.partDone(p)
		fail(w, 413, "file too large (100 MB max)")
		return
	}
	if err != nil {
		// Whatever arrived stays; the phone asks how much and carries on.
		writeJSON(w, 202, map[string]any{"have": total})
		return
	}
	if !last {
		writeJSON(w, 200, map[string]any{"have": total})
		return
	}
	if total == 0 {
		fail(w, 400, "empty file")
		return
	}
	if err := os.Rename(p, s.st.blobPath(id)); err != nil {
		fail(w, 500, "storage")
		return
	}
	s.st.mu.Lock()
	s.st.write("blob", BlobMeta{ID: id, Owner: a.user, Size: total, Created: time.Now().UTC()})
	s.st.mu.Unlock()
	s.partDone(p) // it is a finished file now, counted as one
	resumeLocks.Delete(id + a.user)
	writeJSON(w, 200, map[string]any{"done": true, "size": total})
}

// cleanResumes removes partial files nobody finished within two days.
func (s *Server) cleanResumes() {
	list, _ := filepath.Glob(filepath.Join(s.st.dir, "blobs", "*.resume.*"))
	for _, p := range list {
		if fi, err := os.Stat(p); err == nil && time.Since(fi.ModTime()) > 48*time.Hour {
			os.Remove(p)
			s.partDone(p)
		}
	}
}
