package main

// Company vault ("Private server"): a company's archive kept on a server it chooses, with no expiry.
// The phone encrypts everything before upload with a key the server never receives; the server
// only stores named files for each vault and checks the vault's access code.
//
// A vault is made by the server's owner (signed in as the owner account) or by anyone who has the
// server's setup key (RELAY_VAULT_KEY, printed by the install script on a company's own server).
// The app then keeps one line, "iteam-vault:<host>/<vaultID>#<access>.<key>": the part after "#"
// stays on the phones; only the access code's hash is on the server.
//
//   POST   /v1/vault/new                {name, quotaGB?, setupKey?}  -> {vault, access}
//   GET    /v1/vault/{id}               (X-Vault-Access)             -> {name, used, quota, files, updated}
//   PUT    /v1/vault/{id}/f/{name}      (X-Vault-Access) body = encrypted file
//   GET    /v1/vault/{id}/f/{name}      (X-Vault-Access)
//   DELETE /v1/vault/{id}/f/{name}      (X-Vault-Access)
//   GET    /v1/vault/{id}/list?prefix=  (X-Vault-Access)             -> {files:[{name,size,at}]}

import (
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"sync"
	"syscall"
	"time"
)

const (
	// One encrypted file (a full phone backup). 13 Dec 2026: was 2 GB and refused the owner's backup ("file too big");
	// the space (quota) and the free disk now decide, so a big phone backup fits when there is room.
	vaultMaxFile      = 64 << 30
	vaultDiskReserve  = 3 << 30 // always leave this much free on the server's disk
	vaultDefaultQuota = 10      // GB, unless the maker asks for another size
	vaultMaxQuota     = 500
)

var (
	vaultIDRe   = regexp.MustCompile(`^v[a-z0-9]{15}$`)
	vaultNameRe = regexp.MustCompile(`^[A-Za-z0-9._-]{1,120}$`)
	vaultMu     sync.Mutex // one change to a vault's files at a time (sizes stay right)
)

type vaultMeta struct {
	ID         string    `json:"id"`
	Name       string    `json:"name"`
	AccessHash string    `json:"accessHash"`
	QuotaGB    int       `json:"quotaGB"`
	MadeBy     string    `json:"madeBy"`
	Created    time.Time `json:"created"`
}

func (s *Server) vaultDir(id string) string { return filepath.Join(s.st.dir, "vault", id) }

// vaultRandID: n characters from a-z and 0-9.
func vaultRandID(n int) string {
	const abc = "abcdefghijklmnopqrstuvwxyz0123456789"
	b := make([]byte, n)
	rand.Read(b)
	for i := range b {
		b[i] = abc[int(b[i])%len(abc)]
	}
	return string(b)
}

func hashAccess(a string) string {
	h := sha256.Sum256([]byte("iteam-vault|" + a))
	return hex.EncodeToString(h[:])
}

func (s *Server) vaultLoad(id string) (*vaultMeta, error) {
	if !vaultIDRe.MatchString(id) {
		return nil, errNotFound
	}
	b, err := os.ReadFile(filepath.Join(s.vaultDir(id), "meta.json"))
	if err != nil {
		return nil, errNotFound
	}
	var m vaultMeta
	if json.Unmarshal(b, &m) != nil {
		return nil, errNotFound
	}
	return &m, nil
}

// vaultCheck returns the vault when the request carries its access code.
func (s *Server) vaultCheck(w http.ResponseWriter, r *http.Request) *vaultMeta {
	m, err := s.vaultLoad(r.PathValue("id"))
	got := hashAccess(r.Header.Get("X-Vault-Access"))
	if err != nil || r.Header.Get("X-Vault-Access") == "" || subtle.ConstantTimeCompare([]byte(got), []byte(m.AccessHash)) != 1 {
		fail(w, 403, "wrong vault or access code")
		return nil
	}
	return m
}

func (s *Server) vaultUsed(id string) (used int64, files int, updated time.Time) {
	entries, _ := os.ReadDir(filepath.Join(s.vaultDir(id), "f"))
	for _, e := range entries {
		if fi, err := e.Info(); err == nil && !strings.Contains(e.Name(), ".part") {
			used += fi.Size()
			files++
			if fi.ModTime().After(updated) {
				updated = fi.ModTime()
			}
		}
	}
	return
}

// POST /v1/vault/new
func (s *Server) vaultNew(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		Name     string `json:"name"`
		QuotaGB  int    `json:"quotaGB"`
		SetupKey string `json:"setupKey"`
	}
	if err := readJSON(r, 1<<14, &in); err != nil {
		fail(w, 400, "bad request")
		return
	}
	s.st.mu.Lock()
	isOwner := a.user != "" && s.st.idents["owner:"+a.user] != ""
	s.st.mu.Unlock()
	key := os.Getenv("RELAY_VAULT_KEY")
	byKey := key != "" && in.SetupKey != "" && subtle.ConstantTimeCompare([]byte(key), []byte(in.SetupKey)) == 1
	if !isOwner && !byKey {
		fail(w, 403, "only this server's owner (or someone with its setup key) can make a vault")
		return
	}
	if in.QuotaGB <= 0 {
		in.QuotaGB = vaultDefaultQuota
	}
	if in.QuotaGB > vaultMaxQuota {
		in.QuotaGB = vaultMaxQuota
	}
	name := strings.TrimSpace(in.Name)
	if name == "" || len(name) > 80 {
		name = "Company"
	}
	id := "v" + vaultRandID(15)
	access := randID(32)
	m := vaultMeta{ID: id, Name: name, AccessHash: hashAccess(access), QuotaGB: in.QuotaGB, MadeBy: a.user, Created: time.Now().UTC()}
	if err := os.MkdirAll(filepath.Join(s.vaultDir(id), "f"), 0o700); err != nil {
		fail(w, 500, "disk")
		return
	}
	b, _ := json.Marshal(m)
	if err := os.WriteFile(filepath.Join(s.vaultDir(id), "meta.json"), b, 0o600); err != nil {
		fail(w, 500, "disk")
		return
	}
	writeJSON(w, 200, map[string]any{"vault": id, "access": access, "quotaGB": m.QuotaGB, "name": name})
}

// GET /v1/vault/{id}
func (s *Server) vaultInfo(w http.ResponseWriter, r *http.Request) {
	m := s.vaultCheck(w, r)
	if m == nil {
		return
	}
	used, files, updated := s.vaultUsed(m.ID)
	writeJSON(w, 200, map[string]any{"name": m.Name, "used": used, "quota": int64(m.QuotaGB) << 30, "files": files, "updated": updated.UnixMilli()})
}

// PUT /v1/vault/{id}/f/{name}
func (s *Server) vaultPut(w http.ResponseWriter, r *http.Request) {
	m := s.vaultCheck(w, r)
	if m == nil {
		return
	}
	name := r.PathValue("name")
	if !vaultNameOK(name) || strings.Contains(name, ".part") {
		fail(w, 400, "bad file name")
		return
	}
	if r.ContentLength > vaultMaxFile {
		fail(w, 413, "file too big")
		return
	}
	// Refuse early (before receiving gigabytes) when it cannot fit in this space or on the disk.
	if r.ContentLength > 0 {
		vaultMu.Lock()
		used, _, _ := s.vaultUsed(m.ID)
		vaultMu.Unlock()
		var old int64
		if fi, err := os.Stat(filepath.Join(s.vaultDir(m.ID), "f", name)); err == nil {
			old = fi.Size()
		}
		if used-old+r.ContentLength > int64(m.QuotaGB)<<30 {
			writeJSON(w, 507, map[string]any{"error": "the vault is full", "used": used, "quota": int64(m.QuotaGB) << 30, "need": r.ContentLength})
			return
		}
		if free := diskFree(s.vaultDir(m.ID)); free >= 0 && free-vaultDiskReserve < r.ContentLength {
			fail(w, 507, "the server's disk is full")
			return
		}
	}
	dir := filepath.Join(s.vaultDir(m.ID), "f")
	tmp := filepath.Join(dir, name+".part"+randID(4))
	f, err := os.OpenFile(tmp, os.O_CREATE|os.O_WRONLY|os.O_EXCL, 0o600)
	if err != nil {
		fail(w, 500, "disk")
		return
	}
	// An upload that does not say its size is stopped as soon as it passes the vault's space or the room on the disk
	// (it used to be received whole — up to 64 GB — and only then checked).
	room := int64(vaultMaxFile)
	if r.ContentLength <= 0 {
		vaultMu.Lock()
		used, _, _ := s.vaultUsed(m.ID)
		vaultMu.Unlock()
		var old int64 // the copy this upload replaces makes room for it
		if fi, err := os.Stat(filepath.Join(dir, name)); err == nil {
			old = fi.Size()
		}
		if q := int64(m.QuotaGB)<<30 - (used - old); q < room {
			room = q
		}
		if free := diskFree(dir); free >= 0 && free-vaultDiskReserve < room {
			room = free - vaultDiskReserve
		}
		if room < 0 {
			room = 0
		}
	}
	n, err := io.Copy(f, io.LimitReader(r.Body, room+1))
	if err == nil {
		err = f.Sync() // on the disk before it replaces the older copy
	}
	f.Close()
	if err != nil || n > room {
		os.Remove(tmp)
		if n > room {
			fail(w, 507, "the vault or the server's disk is full")
		} else {
			fail(w, 400, "upload failed")
		}
		return
	}
	vaultMu.Lock()
	defer vaultMu.Unlock()
	used, _, _ := s.vaultUsed(m.ID)
	var old int64
	if fi, err := os.Stat(filepath.Join(dir, name)); err == nil {
		old = fi.Size()
	}
	if used-old+n > int64(m.QuotaGB)<<30 {
		os.Remove(tmp)
		fail(w, 507, "the vault is full")
		return
	}
	if err := os.Rename(tmp, filepath.Join(dir, name)); err != nil {
		os.Remove(tmp)
		fail(w, 500, "disk")
		return
	}
	writeJSON(w, 200, map[string]any{"ok": true, "size": n})
}

// Resumable upload (19 Dec 2026): a phone on a shaky connection sends a big backup in pieces and, after a drop,
// carries on from what the server already has instead of starting again.
//
//	GET /v1/vault/{id}/r/{name}                      -> {have}
//	PUT /v1/vault/{id}/r/{name}?offset=N&total=T     body = the next piece; when have == total the file is complete.
//
// The piece-in-progress is "<name>.part.resume" (the sweep removes one left for over 24 hours).
func (s *Server) vaultResumeInfo(w http.ResponseWriter, r *http.Request) {
	m := s.vaultCheck(w, r)
	if m == nil {
		return
	}
	name := r.PathValue("name")
	if !vaultNameOK(name) || strings.Contains(name, ".part") {
		fail(w, 400, "bad file name")
		return
	}
	var have int64
	if fi, err := os.Stat(filepath.Join(s.vaultDir(m.ID), "f", name+".part.resume")); err == nil {
		have = fi.Size()
	}
	writeJSON(w, 200, map[string]any{"have": have})
}

func (s *Server) vaultResumePut(w http.ResponseWriter, r *http.Request) {
	m := s.vaultCheck(w, r)
	if m == nil {
		return
	}
	name := r.PathValue("name")
	if !vaultNameOK(name) || strings.Contains(name, ".part") {
		fail(w, 400, "bad file name")
		return
	}
	offset, err1 := strconv.ParseInt(r.URL.Query().Get("offset"), 10, 64)
	total, err2 := strconv.ParseInt(r.URL.Query().Get("total"), 10, 64)
	if err1 != nil || err2 != nil || offset < 0 || total <= 0 || total > vaultMaxFile || offset >= total {
		fail(w, 400, "bad offset or total")
		return
	}
	dir := filepath.Join(s.vaultDir(m.ID), "f")
	part := filepath.Join(dir, name+".part.resume")
	vaultMu.Lock()
	var have int64
	if fi, err := os.Stat(part); err == nil {
		have = fi.Size()
	}
	if have != offset {
		vaultMu.Unlock()
		writeJSON(w, 409, map[string]any{"error": "offset does not match", "have": have})
		return
	}
	if offset == 0 {
		used, _, _ := s.vaultUsed(m.ID)
		var old int64
		if fi, err := os.Stat(filepath.Join(dir, name)); err == nil {
			old = fi.Size()
		}
		if used-old+total > int64(m.QuotaGB)<<30 {
			vaultMu.Unlock()
			writeJSON(w, 507, map[string]any{"error": "the vault is full", "used": used, "quota": int64(m.QuotaGB) << 30, "need": total})
			return
		}
		if free := diskFree(s.vaultDir(m.ID)); free >= 0 && free-vaultDiskReserve < total {
			vaultMu.Unlock()
			fail(w, 507, "the server's disk is full")
			return
		}
	}
	f, err := os.OpenFile(part, os.O_CREATE|os.O_WRONLY|os.O_APPEND, 0o600)
	vaultMu.Unlock()
	if err != nil {
		fail(w, 500, "disk")
		return
	}
	// Whatever arrives before a drop is kept: the next try asks how much the server has and goes on from there.
	n, cerr := io.Copy(f, io.LimitReader(r.Body, total-offset))
	f.Sync()
	f.Close()
	have = offset + n
	if cerr != nil && have < total {
		writeJSON(w, 202, map[string]any{"have": have})
		return
	}
	if have < total {
		writeJSON(w, 200, map[string]any{"have": have})
		return
	}
	vaultMu.Lock()
	defer vaultMu.Unlock()
	if err := os.Rename(part, filepath.Join(dir, name)); err != nil {
		fail(w, 500, "disk")
		return
	}
	writeJSON(w, 200, map[string]any{"ok": true, "have": have, "size": have})
}

// GET /v1/vault/{id}/f/{name}
func (s *Server) vaultGet(w http.ResponseWriter, r *http.Request) {
	m := s.vaultCheck(w, r)
	if m == nil {
		return
	}
	name := r.PathValue("name")
	if !vaultNameOK(name) {
		fail(w, 400, "bad file name")
		return
	}
	p := filepath.Join(s.vaultDir(m.ID), "f", name)
	if _, err := os.Stat(p); err != nil {
		fail(w, 404, "not found")
		return
	}
	w.Header().Set("Content-Type", "application/octet-stream")
	http.ServeFile(w, r, p)
}

// DELETE /v1/vault/{id}/f/{name}
func (s *Server) vaultDelete(w http.ResponseWriter, r *http.Request) {
	m := s.vaultCheck(w, r)
	if m == nil {
		return
	}
	name := r.PathValue("name")
	if !vaultNameOK(name) {
		fail(w, 400, "bad file name")
		return
	}
	os.Remove(filepath.Join(s.vaultDir(m.ID), "f", name))
	writeJSON(w, 200, map[string]any{"ok": true})
}

// GET /v1/vault/{id}/list?prefix=
func (s *Server) vaultList(w http.ResponseWriter, r *http.Request) {
	m := s.vaultCheck(w, r)
	if m == nil {
		return
	}
	prefix := r.URL.Query().Get("prefix")
	entries, _ := os.ReadDir(filepath.Join(s.vaultDir(m.ID), "f"))
	out := []map[string]any{}
	for _, e := range entries {
		if strings.Contains(e.Name(), ".part") || !strings.HasPrefix(e.Name(), prefix) {
			continue
		}
		if fi, err := e.Info(); err == nil {
			out = append(out, map[string]any{"name": e.Name(), "size": fi.Size(), "at": fi.ModTime().UnixMilli()})
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i]["name"].(string) < out[j]["name"].(string) })
	writeJSON(w, 200, map[string]any{"files": out})
}

// vaultNameOK: a plain file name. "." and names starting with a dot are refused (20 Dec 2026): "." passed the
// pattern and pointed at the vault's folder itself.
func vaultNameOK(name string) bool {
	return vaultNameRe.MatchString(name) && !strings.Contains(name, "..") && !strings.HasPrefix(name, ".")
}

// vaultSweep removes half-written uploads older than a day (a phone that lost its connection).
func (s *Server) vaultSweep() {
	ids, _ := os.ReadDir(filepath.Join(s.st.dir, "vault"))
	for _, v := range ids {
		dir := filepath.Join(s.st.dir, "vault", v.Name(), "f")
		files, _ := os.ReadDir(dir)
		for _, f := range files {
			if fi, err := f.Info(); err == nil && strings.Contains(f.Name(), ".part") && time.Since(fi.ModTime()) > 24*time.Hour {
				os.Remove(filepath.Join(dir, f.Name()))
			}
		}
	}
}

// diskFree: bytes free on the disk holding dir; -1 when it cannot be told. (It used to answer 0 for "cannot be
// told", so a disk with nothing left at all was taken for one whose size is unknown, and uploads went ahead.)
func diskFree(dir string) int64 {
	var st syscall.Statfs_t
	if err := syscall.Statfs(dir, &st); err != nil {
		return -1
	}
	return int64(st.Bavail) * int64(st.Bsize)
}
