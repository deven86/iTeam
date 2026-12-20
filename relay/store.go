package main

// Store: everything the relay keeps, in memory, made durable with an append-only
// journal (journal.log) plus a periodic snapshot (snapshot.json). Small by design:
// accounts, public keys, push tokens and encrypted envelopes waiting for delivery.
// Encrypted files (blobs) live as plain files under blobs/.

import (
	"bufio"
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"sync"
	"sync/atomic"
	"syscall"
	"time"
)

type User struct {
	ID      string     `json:"id"`
	Name    string     `json:"name"`
	PubKey  string     `json:"pubkey"`
	Pic     []byte     `json:"pic,omitempty"`
	Plus    bool       `json:"plus,omitempty"`
	QR      string     `json:"qr,omitempty"`
	Seen    *time.Time `json:"seen,omitempty"`
	Created time.Time  `json:"created"`
	// Recovery PIN (15 Dec 2026): the person's security key, locked on their phone with a key made from their PIN.
	// The server keeps the locked copy and a check value; it never sees the PIN or the key, and never sends
	// these fields to anyone but the signed-in owner who shows the right check value.
	KeyBox    string     `json:"keybox,omitempty"`
	KeyTag    string     `json:"keytag,omitempty"`
	KeyFails  int        `json:"keyfails,omitempty"`
	KeyFailAt *time.Time `json:"keyfailat,omitempty"`
}

type Device struct {
	ID        string `json:"id"`
	UserID    string `json:"user"`
	Platform  string `json:"platform"` // ios | android
	PushToken string `json:"push,omitempty"`
	Sandbox   bool   `json:"sandbox,omitempty"`
	Cursor    int64  `json:"cursor"`
	// Lanes (19 Dec 2026): a phone that reads live items and bulk data apart keeps a second place in the queue for
	// the bulk lane. Older apps have one place (Cursor) for everything.
	Bulk       int64     `json:"bulk,omitempty"`
	Lanes      bool      `json:"lanes,omitempty"`
	LastActive time.Time `json:"active"`
	Ver        string    `json:"ver,omitempty"`    // app version, for the owner's counts (12 Dec 2026)
	Region     string    `json:"region,omitempty"` // the phone's region setting (IN, US…), not nationality
}

type Session struct {
	Hash     string    `json:"hash"` // sha256 of the bearer token; the token itself is never stored
	UserID   string    `json:"user"`
	DeviceID string    `json:"device"`
	Created  time.Time `json:"created"`
}

type Envelope struct {
	Seq  int64  `json:"seq"`
	ID   string `json:"id"`
	Rcpt string `json:"rcpt"`
	Sndr string `json:"sndr"`
	Conv string `json:"conv"`
	Kind int    `json:"kind"`
	Loud bool   `json:"loud"`
	// Lane: "bulk" for repairs, replays and history; "live" or empty for everything else (see isBulk).
	Lane string `json:"lane,omitempty"`
	// Body is set while the message travels (the request, the journal line). Once the message is kept, its body is
	// in a file of its own (envs/…) and Body is nil: see stash. (16 Dec 2026: every waiting body was held in memory
	// and rewritten into the snapshot each time — 876 MB for 66 users on a 1 GB server.)
	Body    []byte    `json:"body,omitempty"`
	Size    int       `json:"size,omitempty"` // length of the body when it is in its file
	Hint    []byte    `json:"hint,omitempty"`
	Created time.Time `json:"created"`
}

type BlobMeta struct {
	ID      string    `json:"id"`
	Owner   string    `json:"owner"`
	Size    int64     `json:"size"`
	Created time.Time `json:"created"`
}

type snapshot struct {
	Seq      int64                `json:"seq"`
	Users    map[string]*User     `json:"users"`
	Idents   map[string]string    `json:"idents"` // "apple:<sub>" / "google:<sub>" -> userID
	Devices  map[string]*Device   `json:"devices"`
	Sessions map[string]*Session  `json:"sessions"`
	Envs     []*Envelope          `json:"envs"`
	Blobs    map[string]*BlobMeta `json:"blobs"`
	Pubs     map[string]*PubRec   `json:"pubs,omitempty"`
}

type op struct {
	Op string          `json:"op"`
	D  json.RawMessage `json:"d"`
}

type Store struct {
	mu       sync.Mutex
	dir      string
	seq      int64
	users    map[string]*User
	idents   map[string]string
	devices  map[string]*Device
	sessions map[string]*Session
	inbox    map[string][]*Envelope // rcpt -> envelopes ordered by seq
	envIDs   map[string]bool
	blobs    map[string]*BlobMeta
	pubs     map[string]*PubRec // public records (Nearby, rooms, crash reports) keyed by type|id
	// Look-ups kept beside the maps above (20 Dec 2026), so nothing has to walk every device or every public record
	// while the lock is held: a person's devices, the public records of one type, and how much each person stores.
	devByUser  map[string]map[string]*Device
	pubByType  map[string]map[string]*PubRec
	pubBytes   int64
	pubByOwner map[string]int64
	// Crash reports are counted a second time on their own: they have a room of their own (see trimCrashLocked), so
	// they can never use up the room for rooms, grievances and everything else people do on purpose.
	crashBytes   int64
	crashByOwner map[string]int64
	crashCount   map[string]int
	blobByOwner  map[string]int64
	lazy         bool        // lines written without a disk flush since the last one (see writeLazy)
	written      int64       // journal lines written so far (guarded by mu)
	synced       int64       // lines known to be on the disk (atomic; for tests and measurements)
	syncMu       sync.Mutex  // held around every flush of the journal (always taken after mu)
	torn         bool        // the file ends in the middle of a line: the next line must start on a line of its own
	dead         atomic.Bool // a flush failed: see stop
	onStop       func(error)
	journal      *os.File
	jsize        int64
	waiters      map[string][]chan struct{} // userID -> long-poll waiters
	unsynced     bool                       // body files written since the last snapshot
	batch        int                        // beginBatch depth
	dirty        bool                       // journal lines not flushed yet (inside a batch)
}

var errNotFound = errors.New("not found")

func OpenStore(dir string) (*Store, error) {
	for _, d := range []string{dir, filepath.Join(dir, "blobs"), filepath.Join(dir, "backups"), filepath.Join(dir, "envs")} {
		if err := os.MkdirAll(d, 0o700); err != nil {
			return nil, err
		}
	}
	s := &Store{dir: dir}
	s.reset()
	moved := 0 // bodies found inside an older snapshot and moved to files of their own
	if f, err := os.Open(filepath.Join(dir, "snapshot.json")); err == nil {
		snap, err := readSnapshotEach(f, func(e *Envelope) {
			if e.Body != nil && s.stash(e) == nil {
				moved++
			}
		})
		f.Close()
		if err != nil {
			return nil, fmt.Errorf("snapshot: %w", err)
		}
		s.load(snap)
	} else if !os.IsNotExist(err) {
		return nil, err
	}
	good, err := s.replay()
	if err != nil {
		return nil, err
	}
	f, err := os.OpenFile(filepath.Join(dir, "journal.log"), os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o600)
	if err != nil {
		return nil, err
	}
	st, _ := f.Stat()
	s.journal, s.jsize = f, st.Size()
	// A half-written last line (a power cut in the middle of a write) is cut off, so the next line is not glued to it.
	if st.Size() > good {
		if err := f.Truncate(good); err != nil {
			s.torn = true
		} else {
			s.jsize = good
			log.Printf("journal: cut off %d bytes of a half-written last line", st.Size()-good)
		}
	}
	if moved > 0 {
		// The older snapshot (bodies inside) stays beside the new one, once, in case this version has to be taken back.
		bak := filepath.Join(dir, "snapshot.with-bodies.bak")
		if _, err := os.Stat(bak); os.IsNotExist(err) {
			os.Link(filepath.Join(dir, "snapshot.json"), bak)
		}
		log.Printf("moved %d message bodies out of the snapshot into files", moved)
		if err := s.snapshotLocked(); err != nil {
			return nil, fmt.Errorf("snapshot after moving bodies: %w", err)
		}
	}
	return s, nil
}

// envPath is the file that holds one waiting message's body.
func (s *Store) envPath(seq int64) string {
	return filepath.Join(s.dir, "envs", fmt.Sprintf("%02x", seq&0xff), strconv.FormatInt(seq, 10))
}

// stash writes a message's body to its own file and drops it from memory. If the file cannot be written the body
// simply stays in memory (and in the snapshot), as before.
func (s *Store) stash(e *Envelope) error {
	if e.Body == nil {
		return nil
	}
	p := s.envPath(e.Seq)
	// 20 Dec 2026 (found by the independent review): a file of the same length used to be taken as this message's
	// body. After a power cut a number can be given out again, and a file left by the lost message — if it happened
	// to be as long — was then delivered as the new message. The bytes are compared now.
	if old, err := os.ReadFile(p); err != nil || !bytes.Equal(old, e.Body) {
		if err := os.MkdirAll(filepath.Dir(p), 0o700); err != nil {
			return err
		}
		if err := os.WriteFile(p+".tmp", e.Body, 0o600); err != nil {
			os.Remove(p + ".tmp")
			return err
		}
		if err := os.Rename(p+".tmp", p); err != nil {
			return err
		}
		s.unsynced = true
	}
	e.Size, e.Body = len(e.Body), nil
	return nil
}

// bodySize is the length of a message's body, wherever it is kept.
// bulkMin: a silent change bigger than this, from an app that does not say its lane, is bulk (repairs and replays are
// 32 KB to 1 MB; a text, a comment or a record change is under 2 KB, a photo message under 32 KB).
const bulkMin = 32 << 10

// isBulk: delivered after every live item, and never pushed. Key shares (kind 1) and anything loud are always live.
func (e *Envelope) isBulk() bool {
	if e.Kind == 1 || e.Loud {
		return false
	}
	if e.Lane != "" {
		return e.Lane == "bulk"
	}
	return e.bodySize() > bulkMin
}

func (e *Envelope) bodySize() int {
	if e.Body != nil {
		return len(e.Body)
	}
	return e.Size
}

// body reads a message's body (from memory if it is still there, else from its file). No lock needed for the file.
func (s *Store) body(seq int64, inMemory []byte) ([]byte, error) {
	if inMemory != nil {
		return inMemory, nil
	}
	return os.ReadFile(s.envPath(seq))
}

func (s *Store) reset() {
	s.users = map[string]*User{}
	s.idents = map[string]string{}
	s.devices = map[string]*Device{}
	s.sessions = map[string]*Session{}
	s.inbox = map[string][]*Envelope{}
	s.envIDs = map[string]bool{}
	s.blobs = map[string]*BlobMeta{}
	s.pubs = map[string]*PubRec{}
	s.waiters = map[string][]chan struct{}{}
	s.devByUser = map[string]map[string]*Device{}
	s.pubByType = map[string]map[string]*PubRec{}
	s.pubByOwner = map[string]int64{}
	s.blobByOwner = map[string]int64{}
	s.pubBytes = 0
	s.crashByOwner = map[string]int64{}
	s.crashCount = map[string]int{}
	s.crashBytes = 0
}

// ---- the look-ups: every change to devices, public records and files goes through these ----

func (s *Store) setDevice(d *Device) {
	if old := s.devices[d.ID]; old != nil && old.UserID != d.UserID {
		s.unindexDevice(old)
	}
	s.devices[d.ID] = d
	m := s.devByUser[d.UserID]
	if m == nil {
		m = map[string]*Device{}
		s.devByUser[d.UserID] = m
	}
	m[d.ID] = d
}

func (s *Store) unindexDevice(d *Device) {
	if m := s.devByUser[d.UserID]; m != nil {
		delete(m, d.ID)
		if len(m) == 0 {
			delete(s.devByUser, d.UserID)
		}
	}
}

func (s *Store) delDevice(id string) {
	if d := s.devices[id]; d != nil {
		s.unindexDevice(d)
		delete(s.devices, id)
	}
}

// pubSize: about how much memory one public record takes.
func pubSize(p *PubRec) int64 {
	n := 160 + len(p.ID) + len(p.Type) + len(p.Owner)
	for k, v := range p.Fields {
		n += len(k) + len(v) + 48
	}
	return int64(n)
}

func (s *Store) setPub(p *PubRec) {
	k := p.Type + "|" + p.ID
	s.delPub(k)
	s.pubs[k] = p
	m := s.pubByType[p.Type]
	if m == nil {
		m = map[string]*PubRec{}
		s.pubByType[p.Type] = m
	}
	m[k] = p
	sz := pubSize(p)
	s.pubBytes += sz
	s.pubByOwner[p.Owner] += sz
	if p.Type == "Crash" {
		s.crashBytes += sz
		s.crashByOwner[p.Owner] += sz
		s.crashCount[p.Owner]++
	}
}

func (s *Store) delPub(k string) {
	old := s.pubs[k]
	if old == nil {
		return
	}
	sz := pubSize(old)
	s.pubBytes -= sz
	if s.pubByOwner[old.Owner] -= sz; s.pubByOwner[old.Owner] <= 0 {
		delete(s.pubByOwner, old.Owner)
	}
	if old.Type == "Crash" {
		s.crashBytes -= sz
		if s.crashByOwner[old.Owner] -= sz; s.crashByOwner[old.Owner] <= 0 {
			delete(s.crashByOwner, old.Owner)
		}
		if s.crashCount[old.Owner]--; s.crashCount[old.Owner] <= 0 {
			delete(s.crashCount, old.Owner)
		}
	}
	delete(s.pubByType[old.Type], k)
	delete(s.pubs, k)
}

func (s *Store) setBlob(b *BlobMeta) {
	s.delBlob(b.ID)
	s.blobs[b.ID] = b
	s.blobByOwner[b.Owner] += b.Size
}

func (s *Store) delBlob(id string) {
	old := s.blobs[id]
	if old == nil {
		return
	}
	if s.blobByOwner[old.Owner] -= old.Size; s.blobByOwner[old.Owner] <= 0 {
		delete(s.blobByOwner, old.Owner)
	}
	delete(s.blobs, id)
}

func (s *Store) load(snap *snapshot) {
	s.seq = snap.Seq
	if snap.Users != nil {
		s.users = snap.Users
	}
	if snap.Idents != nil {
		s.idents = snap.Idents
	}
	for _, d := range snap.Devices {
		s.setDevice(d)
	}
	if snap.Sessions != nil {
		s.sessions = snap.Sessions
	}
	for _, b := range snap.Blobs {
		s.setBlob(b)
	}
	for _, p := range snap.Pubs {
		s.setPub(p)
	}
	for _, e := range snap.Envs {
		s.inbox[e.Rcpt] = append(s.inbox[e.Rcpt], e)
		s.envIDs[e.ID] = true
	}
}

// replay applies journal lines written after the last snapshot. A torn last line
// (power cut mid-write) is ignored; everything before it is kept.
// It returns how many bytes of the file are whole lines.
func (s *Store) replay() (good int64, err error) {
	f, err := os.Open(filepath.Join(s.dir, "journal.log"))
	if os.IsNotExist(err) {
		return 0, nil
	}
	if err != nil {
		return 0, err
	}
	defer f.Close()
	r := bufio.NewReaderSize(f, 1<<20)
	for {
		line, err := r.ReadBytes('\n')
		if len(line) > 0 && line[len(line)-1] == '\n' {
			good += int64(len(line))
			var o op
			if json.Unmarshal(line, &o) == nil {
				s.apply(o)
			}
		}
		if err == io.EOF {
			return good, nil
		}
		if err != nil {
			return good, err
		}
	}
}

// beginBatch / endBatch (group commit, 19 Dec 2026): journal lines written in between reach the disk with one flush at
// endBatch — a 300-message send was 300 flushes. Caller holds s.mu for the whole batch and answers only afterwards.
func (s *Store) beginBatch() { s.batch++ }

func (s *Store) endBatch() error {
	if s.batch > 0 {
		s.batch--
	}
	if s.batch == 0 && s.dirty {
		s.dirty = false
		return s.syncJournal()
	}
	return nil
}

// write journals an operation and applies it. Caller holds s.mu.
func (s *Store) write(name string, v any) error {
	d, err := json.Marshal(v)
	if err != nil {
		return err
	}
	line, _ := json.Marshal(op{Op: name, D: d})
	if err := s.appendLine(line); err != nil {
		return err
	}
	if s.batch > 0 {
		s.dirty = true
	} else if err := s.syncJournal(); err != nil {
		return err
	}
	s.apply(op{Op: name, D: d})
	return nil
}

// appendLine adds one line to the journal. Caller holds s.mu.
// 20 Dec 2026 (found by the independent review): when a write stopped part-way — a full disk — the piece that did get
// written stayed at the end of the file, and the next line was glued to it. That next change was accepted, and gone
// after the following restart. Now the piece is cut off again; if even that fails, the next line starts on a line of
// its own, so only the broken piece is unreadable.
func (s *Store) appendLine(line []byte) error {
	// jsize is what must never be cut: every byte this program has counted. Anything in the file beyond it is the
	// rest of a write that stopped part-way, and is cut off. If it cannot be cut it stays, as a broken line of its
	// own — and is counted from then on. (Second review, 20 Dec 2026: it was left uncounted, so a later cut that
	// did work took the same number of bytes off the end of a line that had been accepted in between.)
	if fi, err := s.journal.Stat(); err == nil && fi.Size() != s.jsize {
		if fi.Size() < s.jsize {
			s.jsize = fi.Size()
		} else if s.journal.Truncate(s.jsize) != nil {
			s.jsize = fi.Size()
			s.torn = true
		}
	}
	if s.torn {
		// "!" first, so that the broken piece can never be read back as a line: a write that stopped exactly before
		// its last byte left a whole change without its line end, and the line end alone would have completed a
		// change whose sender had been told it failed (third check, 20 Dec 2026).
		line = append([]byte("!\n"), line...)
	}
	line = append(line, '\n')
	n, err := s.journal.Write(line)
	if err != nil || n != len(line) {
		if err == nil {
			err = io.ErrShortWrite
		}
		// Take back what did go out. When that works the file ends where it ended before (torn or not, as it
		// was); when it does not, what went out is counted and the file ends in the middle of a line.
		if s.journal.Truncate(s.jsize) != nil {
			s.torn = true
			if fi, e := s.journal.Stat(); e == nil && fi.Size() > s.jsize {
				s.jsize = fi.Size()
			}
		}
		return err
	}
	s.torn = false
	s.written++
	s.jsize += int64(len(line))
	return nil
}

// syncJournal flushes the journal to the disk. Caller holds s.mu. Every earlier line goes with it.
func (s *Store) syncJournal() error {
	s.syncMu.Lock()
	err := s.journal.Sync()
	s.syncMu.Unlock()
	if err != nil {
		s.stop(err)
		return err
	}
	s.lazy = false
	s.noteSynced(s.written)
	return nil
}

// stop: the journal could not be flushed to the disk. What is in memory may not be on the disk, so from here on
// nothing is handed out and nothing is accepted: every request is answered "try again" (hold.go), and the program
// ends so that it starts again from what the disk really holds (onStop, set in main.go; the service restarts by
// itself). It used to carry on: the message stayed collectable, and the same send tried again was confirmed
// although its flush had failed (second review, 20 Dec 2026; the server before the audit did not even notice).
func (s *Store) stop(err error) {
	if s.dead.CompareAndSwap(false, true) {
		log.Printf("the journal could not be flushed to the disk: %v", err)
		if s.onStop != nil {
			s.onStop(err)
		}
	}
}

func (s *Store) stopped() bool { return s.dead.Load() }

func (s *Store) noteSynced(n int64) {
	for {
		old := atomic.LoadInt64(&s.synced)
		if n <= old || atomic.CompareAndSwapInt64(&s.synced, old, n) {
			return
		}
	}
}

// writeLazy journals a change whose loss in a power cut does no harm: a device's place in its queue ("ack": the
// messages are simply handed out again, and the apps ignore what they already have), "last seen", and the removal of
// messages every device has already collected. It is written at once but reaches the disk with the next flush — the
// next ordinary write, or flushLazy a moment later. (20 Dec 2026: every acknowledgement cost a disk flush with the
// one lock held, which was half of all the flushes under load.)
func (s *Store) writeLazy(name string, v any) error {
	d, err := json.Marshal(v)
	if err != nil {
		return err
	}
	line, _ := json.Marshal(op{Op: name, D: d})
	if err := s.appendLine(line); err != nil {
		return err
	}
	s.lazy = true
	s.apply(op{Op: name, D: d})
	return nil
}

// flushLazy puts lazily written lines on the disk. Called every couple of seconds.
func (s *Store) flushLazy() {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.lazy && s.batch == 0 {
		s.syncJournal()
	}
}

type delEnvs struct {
	Rcpt   string    `json:"rcpt"`
	UpTo   int64     `json:"upto"`   // delete seq <= upto
	Before time.Time `json:"before"` // and/or created before
	// Lanes: UpTo counts for live items only, and Bulk for bulk ones (older lines: UpTo for all).
	Bulk  int64 `json:"bulk,omitempty"`
	Lanes bool  `json:"lanes,omitempty"`
}

// drops: does this deletion remove e?
func (x delEnvs) drops(e *Envelope) bool {
	if !x.Before.IsZero() && e.Created.Before(x.Before) {
		return true
	}
	upTo := x.UpTo
	if x.Lanes && e.isBulk() {
		upTo = x.Bulk
	}
	return upTo > 0 && e.Seq <= upTo
}

type ackOp struct {
	Device string    `json:"device"`
	Cursor int64     `json:"cursor"`
	Bulk   int64     `json:"bulk,omitempty"`
	Lanes  bool      `json:"lanes,omitempty"`
	At     time.Time `json:"at"`
	Ver    string    `json:"ver,omitempty"`
	Region string    `json:"region,omitempty"`
}

type seenOp struct {
	User string     `json:"user"`
	Seen *time.Time `json:"seen"`
}

type identOp struct {
	Key  string `json:"key"`
	User string `json:"user"`
}

func (s *Store) apply(o op) {
	switch o.Op {
	case "user":
		var u User
		if json.Unmarshal(o.D, &u) == nil {
			s.users[u.ID] = &u
		}
	case "seen":
		var x seenOp
		if json.Unmarshal(o.D, &x) == nil {
			if u := s.users[x.User]; u != nil {
				u.Seen = x.Seen
			}
		}
	case "ident":
		var x identOp
		if json.Unmarshal(o.D, &x) == nil {
			s.idents[x.Key] = x.User
		}
	case "device":
		var d Device
		if json.Unmarshal(o.D, &d) == nil {
			s.setDevice(&d)
		}
	case "undevice":
		var id string
		if json.Unmarshal(o.D, &id) == nil {
			s.delDevice(id)
		}
	case "ack":
		var x ackOp
		if json.Unmarshal(o.D, &x) == nil {
			if d := s.devices[x.Device]; d != nil {
				if x.Lanes && !d.Lanes {
					// Everything up to its old single place was already collected, bulk included.
					d.Lanes, d.Bulk = true, d.Cursor
				}
				if x.Cursor > d.Cursor {
					d.Cursor = x.Cursor
				}
				if x.Bulk > d.Bulk {
					d.Bulk = x.Bulk
				}
				d.LastActive = x.At
				if x.Ver != "" {
					d.Ver = x.Ver
				}
				if x.Region != "" {
					d.Region = x.Region
				}
			}
		}
	case "session":
		var x Session
		if json.Unmarshal(o.D, &x) == nil {
			s.sessions[x.Hash] = &x
		}
	case "unsession":
		var h string
		if json.Unmarshal(o.D, &h) == nil {
			delete(s.sessions, h)
		}
	case "env":
		var e Envelope
		if json.Unmarshal(o.D, &e) == nil && !s.envIDs[e.ID] {
			if e.Seq > s.seq {
				s.seq = e.Seq
			}
			s.inbox[e.Rcpt] = append(s.inbox[e.Rcpt], &e)
			s.envIDs[e.ID] = true
			if err := s.stash(&e); err != nil {
				log.Printf("message body kept in memory (could not write its file): %v", err)
			}
		}
	case "delenvs":
		var x delEnvs
		if json.Unmarshal(o.D, &x) == nil {
			s.dropEnvs(x)
		}
	case "blob":
		var b BlobMeta
		if json.Unmarshal(o.D, &b) == nil {
			s.setBlob(&b)
		}
	case "unblob":
		var id string
		if json.Unmarshal(o.D, &id) == nil {
			s.delBlob(id)
		}
	case "pub":
		var x PubRec
		if json.Unmarshal(o.D, &x) == nil {
			s.setPub(&x)
		}
	case "unpub":
		var k string
		if json.Unmarshal(o.D, &k) == nil {
			s.delPub(k)
		}
	case "deluser":
		var id string
		if json.Unmarshal(o.D, &id) == nil {
			s.dropUser(id)
		}
	}
}

func (s *Store) dropEnvs(x delEnvs) {
	list := s.inbox[x.Rcpt]
	keep := list[:0]
	for _, e := range list {
		if x.drops(e) {
			delete(s.envIDs, e.ID)
			os.Remove(s.envPath(e.Seq))
		} else {
			keep = append(keep, e)
		}
	}
	if len(keep) == 0 {
		delete(s.inbox, x.Rcpt)
	} else {
		s.inbox[x.Rcpt] = keep
	}
}

func (s *Store) dropUser(id string) {
	delete(s.users, id)
	for k, v := range s.idents {
		if v == id {
			delete(s.idents, k)
		}
	}
	for k := range s.devByUser[id] {
		delete(s.devices, k)
	}
	delete(s.devByUser, id)
	for k, x := range s.sessions {
		if x.UserID == id {
			delete(s.sessions, k)
		}
	}
	for _, e := range s.inbox[id] {
		delete(s.envIDs, e.ID)
		os.Remove(s.envPath(e.Seq))
	}
	delete(s.inbox, id)
	for k, b := range s.blobs {
		if b.Owner == id {
			s.delBlob(k)
			os.Remove(s.blobPath(k))
		}
	}
	// What the person published goes with the account (20 Dec 2026): room messages and memberships, the Nearby card,
	// the theme with the birthday, the invite code, votes. Complaints and crash reports stay for the people who
	// handle them.
	rooms := map[string]bool{}
	for k, p := range s.pubs {
		if p.Owner != id {
			continue
		}
		if p.Type == "Room" {
			rooms[p.ID] = true
		}
		if personalPub[p.Type] || p.Type == "Room" {
			s.delPub(k)
		}
	}
	// Rooms the person opened go too, with what is in them (second review, 20 Dec 2026). Left behind they belonged
	// to nobody and counted against nobody, so opening rooms, deleting the account and signing in again filled
	// the room that everybody shares.
	if len(rooms) > 0 {
		for _, t := range []string{"RoomMember", "RoomMsg"} {
			for k, p := range s.pubByType[t] {
				if rooms[pubField(p, "room")] {
					s.delPub(k)
				}
			}
		}
	}
}

// personalPub: public record types that are removed with their owner's account.
var personalPub = map[string]bool{"Nearby": true, "RoomMember": true, "RoomMsg": true, "Theme": true, "Referral": true, "OfferVote": true, "ModuleRequest": true}

func hashToken(t string) string {
	h := sha256.Sum256([]byte(t))
	return hex.EncodeToString(h[:])
}

func (s *Store) blobPath(id string) string { return filepath.Join(s.dir, "blobs", id) }

// readSnapshot reads a snapshot piece by piece. (14 Dec 2026: the file had grown to 224 MB; reading it whole and
// decoding it in one go needed several times that in memory, and the 1 GB server killed the relay on start-up.)
func readSnapshot(r io.Reader) (*snapshot, error) { return readSnapshotEach(r, nil) }

// readSnapshotEach calls each (if given) for every waiting message as it is read, before the next one is read:
// that is where a body from an older snapshot is moved to its file, so the bodies are never all in memory together.
func readSnapshotEach(r io.Reader, each func(*Envelope)) (*snapshot, error) {
	dec := json.NewDecoder(bufio.NewReaderSize(r, 1<<20))
	snap := &snapshot{}
	if t, err := dec.Token(); err != nil || t != json.Delim('{') {
		return nil, fmt.Errorf("not a snapshot (%v)", err)
	}
	for dec.More() {
		k, err := dec.Token()
		if err != nil {
			return nil, err
		}
		switch k {
		case "seq":
			err = dec.Decode(&snap.Seq)
		case "users":
			err = dec.Decode(&snap.Users)
		case "idents":
			err = dec.Decode(&snap.Idents)
		case "devices":
			err = dec.Decode(&snap.Devices)
		case "sessions":
			err = dec.Decode(&snap.Sessions)
		case "blobs":
			err = dec.Decode(&snap.Blobs)
		case "pubs":
			err = dec.Decode(&snap.Pubs)
		case "envs":
			var t json.Token
			if t, err = dec.Token(); err != nil {
				return nil, err
			}
			if t == nil { // "envs": null
				continue
			}
			if t != json.Delim('[') {
				return nil, errors.New("envs is not a list")
			}
			for dec.More() {
				e := &Envelope{}
				if err = dec.Decode(e); err != nil {
					return nil, err
				}
				if each != nil {
					each(e)
				}
				snap.Envs = append(snap.Envs, e)
			}
			_, err = dec.Token()
		default:
			var skip json.RawMessage
			err = dec.Decode(&skip)
		}
		if err != nil {
			return nil, err
		}
	}
	return snap, nil
}

// snapshotLocked writes a full snapshot and empties the journal. Caller holds s.mu.
// The waiting messages are written one at a time, so the whole file is never held in memory.
func (s *Store) snapshotLocked() error {
	var envs []*Envelope
	for _, l := range s.inbox {
		envs = append(envs, l...)
	}
	sort.Slice(envs, func(i, j int) bool { return envs[i].Seq < envs[j].Seq })
	tmp := filepath.Join(s.dir, "snapshot.json.tmp")
	f, err := os.OpenFile(tmp, os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0o600)
	if err != nil {
		return err
	}
	w := bufio.NewWriterSize(f, 1<<20)
	part := func(name string, v any, first bool) error {
		b, err := json.Marshal(v)
		if err != nil {
			return err
		}
		if !first {
			w.WriteByte(',')
		}
		fmt.Fprintf(w, "%q:", name)
		_, err = w.Write(b)
		return err
	}
	w.WriteByte('{')
	err = part("seq", s.seq, true)
	for _, p := range []struct {
		n string
		v any
	}{{"users", s.users}, {"idents", s.idents}, {"devices", s.devices}, {"sessions", s.sessions}, {"blobs", s.blobs}} {
		if err == nil {
			err = part(p.n, p.v, false)
		}
	}
	// Public records one at a time, like the messages below: written as one piece, the whole table was held in
	// memory several times over for a moment (measured by the independent review).
	if err == nil {
		w.WriteString(`,"pubs":{`)
		first := true
		for k, p := range s.pubs {
			var kb, pb []byte
			if kb, err = json.Marshal(k); err != nil {
				break
			}
			if pb, err = json.Marshal(p); err != nil {
				break
			}
			if !first {
				w.WriteByte(',')
			}
			first = false
			w.Write(kb)
			w.WriteByte(':')
			if _, err = w.Write(pb); err != nil {
				break
			}
		}
		w.WriteByte('}')
	}
	if err == nil {
		w.WriteString(`,"envs":[`)
		for i, e := range envs {
			var b []byte
			if b, err = json.Marshal(e); err != nil {
				break
			}
			if i > 0 {
				w.WriteByte(',')
			}
			if _, err = w.Write(b); err != nil {
				break
			}
		}
		w.WriteString("]}")
	}
	if err == nil {
		err = w.Flush()
	}
	if err == nil {
		err = f.Sync()
	}
	f.Close()
	if err != nil {
		os.Remove(tmp)
		return err
	}
	// The bodies written since the last snapshot must be on the disk before the journal (which still has them) is emptied.
	if s.unsynced {
		syscall.Sync()
		s.unsynced = false
	}
	if err := os.Rename(tmp, filepath.Join(s.dir, "snapshot.json")); err != nil {
		return err
	}
	if err := s.journal.Truncate(0); err != nil {
		return err
	}
	s.jsize = 0
	s.lazy = false
	s.noteSynced(s.written) // everything written so far is in the snapshot, and that is on the disk
	return nil
}

func (s *Store) Compact() error {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.snapshotLocked()
}

func (s *Store) Close() error {
	s.mu.Lock()
	defer s.mu.Unlock()
	err := s.snapshotLocked()
	s.journal.Close()
	return err
}

// notify wakes long-poll waiters for a user. Caller holds s.mu.
func (s *Store) notify(userID string) {
	for _, c := range s.waiters[userID] {
		close(c)
	}
	delete(s.waiters, userID)
}

func (s *Store) wait(userID string) chan struct{} {
	c := make(chan struct{})
	s.waiters[userID] = append(s.waiters[userID], c)
	return c
}

func (s *Store) unwait(userID string, c chan struct{}) {
	l := s.waiters[userID]
	for i, x := range l {
		if x == c {
			s.waiters[userID] = append(l[:i], l[i+1:]...)
			break
		}
	}
	if len(s.waiters[userID]) == 0 {
		delete(s.waiters, userID)
	}
}
