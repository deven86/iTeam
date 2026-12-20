package main

// Public records: the few CloudKit public-database record types that Android (on the relay)
// must share with everyone — Nearby, rooms and room messages — plus crash reports, which only
// the owner may read. Records use CloudKit's JSON shape ({recordName, recordType, fields,
// created{timestamp,userRecordName}}) so both apps parse them like CloudKit records.

import (
	"encoding/json"
	"log"
	"net/http"
	"sort"
	"strings"
	"time"
)

var ownerEmails = map[string]bool{"deven86@me.com": true, "deven86@icloud.com": true, "deven86@mac.com": true}

// The owner's Google accounts (Android signs in with Google). Google has checked the address before we see it.
var ownerGoogle = map[string]bool{"deven86@gmail.com": true, "devenlegal@gmail.com": true, "iteamchatpro@gmail.com": true}

// type -> days kept (0 = kept for good: room chats since 11 Dec 2026, text only)
var pubTypes = map[string]int{"Nearby": 2, "Room": 3650, "RoomMember": 3650, "RoomMsg": 0, "Crash": 60, "Complaint": 365, "ComplaintNote": 365, "ModuleRequest": 365, "Referral": 3650, "Theme": 3650, "OfferVote": 365}

type PubRec struct {
	Type     string                     `json:"type"`
	ID       string                     `json:"id"`
	Owner    string                     `json:"owner"`
	Fields   map[string]json.RawMessage `json:"fields"`
	Created  time.Time                  `json:"created"`
	Modified time.Time                  `json:"modified"`
	// cv: field values in the form requests compare them in, worked out the first time each is asked for
	// (guarded by the store's lock; never saved). Every request used to decode the fields of every record again
	// with the lock held — over half a second for one account's notes, measured by the independent review.
	cv map[string]string
	// …and as plain text (pubField). A map of its own: kept in cv under "t:"+name, a query on a field that was
	// really called "t:assignee" wrote over a note's assignee until the next restart (second review).
	ct map[string]string
}

// canon: one field's value as compact JSON ("null" when the record has no such field).
func (p *PubRec) canon(f string) string {
	if v, ok := p.cv[f]; ok {
		return v
	}
	var x struct {
		Value any `json:"value"`
	}
	json.Unmarshal(p.Fields[f], &x)
	b, _ := json.Marshal(x.Value)
	if p.cv == nil {
		p.cv = map[string]string{}
	}
	p.cv[f] = string(b)
	return string(b)
}

func (p *PubRec) ck() map[string]any {
	return map[string]any{"recordName": p.ID, "recordType": p.Type, "fields": p.Fields,
		"created":  map[string]any{"timestamp": p.Created.UnixMilli(), "userRecordName": p.Owner},
		"modified": map[string]any{"timestamp": p.Modified.UnixMilli(), "userRecordName": p.Owner}}
}

// POST /v1/pub/save {operations:[CloudKit modify operations]}
func (s *Server) pubSave(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		Operations []struct {
			OperationType string `json:"operationType"`
			Record        struct {
				RecordType string                     `json:"recordType"`
				RecordName string                     `json:"recordName"`
				Fields     map[string]json.RawMessage `json:"fields"`
			} `json:"record"`
		} `json:"operations"`
	}
	if err := readJSON(r, 2<<20, &in); err != nil || len(in.Operations) > 200 {
		fail(w, 400, "bad request")
		return
	}
	// Not signed in: a few small crash reports and nothing else (20 Dec 2026). A stranger could post 2 MB at a time,
	// for ever; every report stayed in memory and came back after a restart — enough to stop the server for everyone.
	if a.user == "" {
		if len(in.Operations) > pubMaxAnonOps {
			fail(w, 400, "bad request")
			return
		}
		// The whole request is checked before any of it is kept (found by the independent review: four good reports
		// followed by one refused line were kept without the trimming below ever running).
		for _, op := range in.Operations {
			if op.Record.RecordType != "Crash" || op.OperationType == "delete" || op.OperationType == "forceDelete" {
				fail(w, 401, "sign in needed")
				return
			}
		}
	}
	st := s.st
	st.mu.Lock()
	defer st.mu.Unlock()
	// However this request ends, the crash reports are cut back to their limits (the oldest go).
	crashFrom := ""
	if a.user == "" {
		crashFrom = "anon"
	}
	defer func() {
		if crashFrom != "" {
			s.trimCrashLocked(crashFrom)
		}
	}()
	isOwner := a.user != "" && st.idents["owner:"+a.user] != ""
	now := time.Now().UTC()
	var out []map[string]any
	// Something new for the owner in this request (a grievance, a module request): his iPhone is told once, at the end.
	forOwner := ""
	defer func() {
		if forOwner != "" {
			s.alertOwnerLocked(forOwner)
		}
	}()
	for _, op := range in.Operations {
		rec := op.Record
		if op.OperationType == "forceDelete" || op.OperationType == "delete" {
			if a.user == "" {
				continue
			}
			for t := range pubTypes {
				k := t + "|" + rec.RecordName
				if p := st.pubs[k]; p != nil && (p.Owner == a.user || isOwner) {
					st.write("unpub", k)
				}
			}
			continue
		}
		if _, ok := pubTypes[rec.RecordType]; !ok {
			fail(w, 400, "record type not allowed: "+rec.RecordType)
			return
		}
		// Not signed in to the relay (an iPhone that never met an Android user): crash reports only.
		if a.user == "" && rec.RecordType != "Crash" {
			fail(w, 401, "sign in needed")
			return
		}
		if rec.RecordName == "" {
			rec.RecordName = randID(16)
		}
		k := rec.RecordType + "|" + rec.RecordName
		who := a.user
		if who == "" {
			who = "anon"
			rec.RecordName = randID(16) // anonymous reports can never overwrite anything
		}
		k = rec.RecordType + "|" + rec.RecordName
		p := &PubRec{Type: rec.RecordType, ID: rec.RecordName, Owner: who, Fields: rec.Fields, Created: now, Modified: now}
		// The owner copying old iCloud room messages keeps their original time (field "_at", ms).
		if raw, ok := rec.Fields["_at"]; ok && rec.RecordType == "RoomMsg" && st.idents["owner:"+a.user] != "" {
			var at struct {
				Value int64 `json:"value"`
			}
			if json.Unmarshal(raw, &at) == nil && at.Value > 0 && at.Value < now.UnixMilli() {
				p.Created = time.UnixMilli(at.Value).UTC()
			}
			delete(p.Fields, "_at")
		}
		// Rooms are chat only: no pictures are kept for rooms or room members.
		if rec.RecordType == "Room" || rec.RecordType == "RoomMember" {
			delete(p.Fields, "photo")
		}
		var oldSize int64
		isNew := st.pubs[k] == nil
		if old := st.pubs[k]; old != nil {
			if old.Owner != a.user {
				fail(w, 403, "not yours")
				return
			}
			oldSize = pubSize(old)
			p.Created = old.Created
			if op.OperationType == "update" || op.OperationType == "forceUpdate" {
				merged := map[string]json.RawMessage{}
				for f, v := range old.Fields {
					merged[f] = v
				}
				for f, v := range rec.Fields {
					merged[f] = v
				}
				p.Fields = merged
			}
		}
		// How big one record may be, and how much one account and all accounts together may keep: public records
		// live in memory, so without these a single account could use it all up.
		size := pubSize(p)
		limit := int64(pubMaxRecord)
		switch {
		case a.user == "":
			limit = pubMaxAnonRec
		case rec.RecordType == "Crash":
			limit = pubMaxCrash
		}
		if size > limit {
			fail(w, 413, "too large")
			return
		}
		// Crash reports have a room of their own and are never refused for space: the oldest go instead (see
		// trimCrashLocked). Everything else is counted without them, per account and in all — so neither a phone
		// that keeps crashing, nor a stranger, nor a wave of crashes after a bad release can use up the room for
		// rooms and grievances.
		if rec.RecordType == "Crash" {
			crashFrom = who
		} else {
			if !isOwner && st.pubByOwner[a.user]-st.crashByOwner[a.user]-oldSize+size > s.pubUserQuota() {
				fail(w, codeAccountFull, "this account has reached its space for rooms and room messages")
				return
			}
			if st.pubBytes-st.crashBytes-oldSize+size > s.pubQuota() {
				log.Printf("public records are full (%d MB): a %s record was refused", (st.pubBytes-st.crashBytes)>>20, rec.RecordType)
				fail(w, codeServerFull, "the server is full, try again later")
				return
			}
		}
		if err := st.write("pub", p); err != nil {
			fail(w, 500, "storage") // not kept: the app must not be told it was saved
			return
		}
		out = append(out, p.ck())
		if isNew && !isOwner {
			switch rec.RecordType {
			case "Complaint":
				forOwner = "New grievance from a user. Open Settings → Admin panel → Grievances."
			case "ModuleRequest":
				if forOwner == "" {
					forOwner = "New module request from a user."
				}
			}
		}
	}
	writeJSON(w, 200, map[string]any{"records": out})
}

// ownerAlertEvery: at most one alert to the owner in this time, however many grievances arrive. His panel shows all.
const ownerAlertEvery = 10 * time.Minute

// alertOwnerLocked tells the owner's iPhone that something is waiting for him. Grievances from Android and PC are
// kept here, and he saw them only when he happened to open his panel — while every user is promised an answer
// within a day. The alert says nothing of what was written. Caller holds st.mu.
//
// It goes out as the "test" kind on purpose: that is the one kind whose text the iPhone app shows as it is, in every
// version in use (any other kind is treated as a chat message and its text replaced). Android shows no text for a
// notification from the server, and the owner's panel is on iPhone only, so only iPhones are told.
func (s *Server) alertOwnerLocked(text string) {
	if s.pushes == nil || time.Since(s.ownerAlertAt) < ownerAlertEvery {
		return
	}
	for key, user := range s.st.idents {
		if !strings.HasPrefix(key, "owner:") {
			continue
		}
		for _, d := range s.st.devByUser[user] {
			if d.PushToken == "" || d.Platform != "ios" {
				continue
			}
			dc := *d
			select {
			case s.pushes <- pushJob{dev: &dc, msg: PushMsg{Conv: "test", Sndr: user, Loud: true, Text: text}}:
				s.ownerAlertAt = time.Now()
			default: // queue full: he sees it when he opens the panel
			}
		}
	}
}

// trimCrashLocked keeps crash reports within their own room by dropping the oldest: the newest pubMaxAnon from
// apps that are not signed in ("anon"), the newest pubMaxCrashOne of one account, and crashQuota() in all.
// Caller holds st.mu. The walk over all reports happens only when a limit is actually passed.
func (s *Server) trimCrashLocked(owner string) {
	st := s.st
	oldestFirst := func(keep func(*PubRec) bool) []*PubRec {
		var list []*PubRec
		for _, p := range st.pubByType["Crash"] {
			if keep(p) {
				list = append(list, p)
			}
		}
		sort.Slice(list, func(i, j int) bool {
			if !list[i].Created.Equal(list[j].Created) {
				return list[i].Created.Before(list[j].Created)
			}
			return list[i].ID < list[j].ID
		})
		return list
	}
	max := pubMaxCrashOne
	if owner == "anon" {
		max = pubMaxAnon
	}
	if st.crashCount[owner] <= max && st.crashBytes <= s.crashQuota() {
		return
	}
	// One disk flush for everything that goes (the first time after an update there can be many).
	st.beginBatch()
	defer st.endBatch()
	if st.crashCount[owner] > max {
		mine := oldestFirst(func(p *PubRec) bool { return p.Owner == owner })
		for i := 0; i < len(mine)-max; i++ {
			st.write("unpub", mine[i].Type+"|"+mine[i].ID)
		}
	}
	if st.crashBytes > s.crashQuota() {
		for _, p := range oldestFirst(func(*PubRec) bool { return true }) {
			if st.crashBytes <= s.crashQuota() {
				break
			}
			st.write("unpub", p.Type+"|"+p.ID)
		}
	}
}

// pubField: the text of one field of a public record ("" when it has none, or it is not text).
func pubField(p *PubRec, name string) string {
	if v, ok := p.ct[name]; ok {
		return v
	}
	var t string
	if c := p.canon(name); len(c) >= 2 && c[0] == '"' {
		json.Unmarshal([]byte(c), &t)
	}
	if p.ct == nil {
		p.ct = map[string]string{}
	}
	p.ct[name] = t
	return t
}

// maySeePub: complaints (report a person, grievances) and the notes on them are private to the people involved
// (20 Dec 2026): whoever made it, whoever it names or is assigned to, and the server's owner. Before, anyone — even
// without signing in — could list every complaint with its text. assigned: the complaints this person may read;
// trusted: whether a note was written by someone who may read its complaint. Every other record type is public.
func maySeePub(p *PubRec, user string, isOwner bool, assigned map[string]bool, trusted func(*PubRec) bool) bool {
	switch p.Type {
	case "Complaint":
		return isOwner || (user != "" && (p.Owner == user || pubField(p, "user") == user || assigned[p.ID]))
	case "ComplaintNote":
		if isOwner {
			return true
		}
		if user == "" {
			return false
		}
		if p.Owner == user {
			return true // my own note
		}
		return (pubField(p, "user") == user || pubField(p, "assignee") == user) && trusted != nil && trusted(p)
	case "ModuleRequest":
		// "Request a module": an idea with the sender's name and contact, for the owner. Android and PC have sent
		// these here all along and were refused ("record type not allowed"), so none ever arrived.
		return isOwner || (user != "" && p.Owner == user)
	}
	return true
}

// POST /v1/pub/query {recordType, eq:{field:value}, since(ms), limit}
func (s *Server) pubQuery(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		RecordType string         `json:"recordType"`
		Eq         map[string]any `json:"eq"`
		Since      int64          `json:"since"`
		Before     int64          `json:"before"` // only records made before this time (ms): page back through history
		Limit      int            `json:"limit"`
		Keys       []string       `json:"keys"` // only these fields (lists skip big ones)
		IDs        []string       `json:"ids"`  // only these records
	}
	if err := readJSON(r, 1<<16, &in); err != nil {
		fail(w, 400, "bad request")
		return
	}
	if _, ok := pubTypes[in.RecordType]; !ok {
		fail(w, 400, "record type not allowed")
		return
	}
	if in.Limit <= 0 || in.Limit > 500 {
		in.Limit = 200
	}
	st := s.st
	st.mu.Lock()
	defer st.mu.Unlock()
	isOwner := a.user != "" && st.idents["owner:"+a.user] != ""
	if in.RecordType == "Crash" && !isOwner {
		fail(w, 403, "owner only")
		return
	}
	// Complaints and their notes: who may read which. A note hands a complaint on, or reaches the person it names,
	// only when it was written by someone who may already read that complaint — the owner, the person who made
	// it, or someone it was handed to before. (A note anyone could write must neither open a complaint to its
	// writer nor appear in the complainant's list as if it were an answer.)
	var assigned map[string]bool     // complaints this person may read
	var trusted func(n *PubRec) bool // was this note written by someone who may read its complaint?
	if (in.RecordType == "Complaint" || in.RecordType == "ComplaintNote") && a.user != "" && !isOwner {
		byComplaint := map[string][]*PubRec{}
		for _, n := range st.pubByType["ComplaintNote"] {
			byComplaint[pubField(n, "complaint")] = append(byComplaint[pubField(n, "complaint")], n)
		}
		readersOf := map[string]map[string]bool{}
		readers := func(cid string) map[string]bool {
			if r, ok := readersOf[cid]; ok {
				return r
			}
			r := map[string]bool{}
			if c := st.pubs["Complaint|"+cid]; c != nil {
				r[c.Owner] = true
				if u := pubField(c, "user"); u != "" {
					r[u] = true
				}
				for grew := true; grew; {
					grew = false
					for _, n := range byComplaint[cid] {
						to := pubField(n, "assignee")
						if to != "" && !r[to] && (r[n.Owner] || st.idents["owner:"+n.Owner] != "") {
							r[to], grew = true, true
						}
					}
				}
			}
			readersOf[cid] = r
			return r
		}
		trusted = func(n *PubRec) bool {
			return st.idents["owner:"+n.Owner] != "" || readers(pubField(n, "complaint"))[n.Owner]
		}
		if in.RecordType == "Complaint" {
			assigned = map[string]bool{}
			for cid := range byComplaint {
				if readers(cid)[a.user] {
					assigned[cid] = true
				}
			}
		}
	}
	// What is asked for, written once in the form it is compared in (it was written again for every record).
	want := make(map[string]string, len(in.Eq))
	for f, v := range in.Eq {
		b, _ := json.Marshal(v)
		want[f] = string(b)
	}
	var ids map[string]bool
	if len(in.IDs) > 0 {
		ids = make(map[string]bool, len(in.IDs))
		for _, id := range in.IDs {
			ids[id] = true
		}
	}
	var list []*PubRec
	// Only the records of this type are looked at (every public record of every type used to be walked, with the
	// one lock held, each time anyone opened a room).
	for _, p := range st.pubByType[in.RecordType] {
		if (in.Since > 0 && p.Created.UnixMilli() <= in.Since) || (in.Before > 0 && p.Created.UnixMilli() >= in.Before) {
			continue
		}
		if ids != nil && !ids[p.ID] {
			continue
		}
		if !maySeePub(p, a.user, isOwner, assigned, trusted) {
			continue
		}
		if p.Type == "Nearby" {
			var u struct {
				Value int64 `json:"value"`
			}
			if json.Unmarshal(p.Fields["until"], &u) == nil && u.Value > 0 && u.Value < time.Now().UnixMilli() {
				continue
			}
		}
		ok := true
		for f, wb := range want {
			if wb != p.canon(f) {
				ok = false
				break
			}
		}
		if ok {
			list = append(list, p)
		}
	}
	sort.Slice(list, func(i, j int) bool { return list[i].Created.After(list[j].Created) })
	if len(list) > in.Limit {
		list = list[:in.Limit]
	}
	// One answer carries pubMaxAnswer of records at most, the newest: it is put together with the lock held and
	// waits in memory until it has been collected.
	var sum int64
	for i, p := range list {
		if sum += pubSize(p); sum > pubMaxAnswer && i > 0 {
			list = list[:i]
			break
		}
	}
	out := make([]map[string]any, 0, len(list))
	for _, p := range list {
		rec := p.ck()
		if len(in.Keys) > 0 {
			f := map[string]json.RawMessage{}
			for _, k := range in.Keys {
				if v, ok := p.Fields[k]; ok {
					f[k] = v
				}
			}
			rec["fields"] = f
		}
		out = append(out, rec)
	}
	writeJSON(w, 200, map[string]any{"records": out, "owner": isOwner})
}

// prunePubs drops expired public records; called from housekeeping.
func (s *Server) prunePubs() {
	st := s.st
	st.mu.Lock()
	defer st.mu.Unlock()
	for k, p := range st.pubs {
		if days := pubTypes[p.Type]; days > 0 && time.Since(p.Modified) > time.Duration(days)*24*time.Hour {
			st.write("unpub", k)
		}
	}
}

// POST /v1/me/owner {idToken}: an already signed-in iPhone proves it is the owner's Apple ID.
func (s *Server) meOwner(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	var in struct {
		IDToken string `json:"idToken"`
	}
	if err := readJSON(r, 1<<16, &in); err != nil || s.apple == nil {
		fail(w, 400, "bad request")
		return
	}
	id, err := s.apple.Verify(in.IDToken)
	if err != nil || !ownerEmails[strings.ToLower(id.Email)] {
		fail(w, 403, "not the owner")
		return
	}
	st := s.st
	st.mu.Lock()
	defer st.mu.Unlock()
	if st.idents["owner:"+a.user] == "" {
		st.write("ident", identOp{Key: "owner:" + a.user, User: a.user})
	}
	writeJSON(w, 200, map[string]any{"owner": true})
}
