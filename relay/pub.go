package main

// Public records: the few CloudKit public-database record types that Android (on the relay)
// must share with everyone — Nearby, rooms and room messages — plus crash reports, which only
// the owner may read. Records use CloudKit's JSON shape ({recordName, recordType, fields,
// created{timestamp,userRecordName}}) so both apps parse them like CloudKit records.

import (
	"encoding/json"
	"net/http"
	"sort"
	"strings"
	"time"
)

var ownerEmails = map[string]bool{"deven86@me.com": true, "deven86@icloud.com": true, "deven86@mac.com": true}

// The owner's Google accounts (Android signs in with Google). Google has checked the address before we see it.
var ownerGoogle = map[string]bool{"deven86@gmail.com": true, "devenlegal@gmail.com": true, "iteamchatpro@gmail.com": true}

// type -> days kept (0 = kept for good: room chats since 11 Dec 2026, text only)
var pubTypes = map[string]int{"Nearby": 2, "Room": 3650, "RoomMember": 3650, "RoomMsg": 0, "Crash": 60, "Complaint": 365, "ComplaintNote": 365, "Referral": 3650, "Theme": 3650, "OfferVote": 365}

type PubRec struct {
	Type     string                     `json:"type"`
	ID       string                     `json:"id"`
	Owner    string                     `json:"owner"`
	Fields   map[string]json.RawMessage `json:"fields"`
	Created  time.Time                  `json:"created"`
	Modified time.Time                  `json:"modified"`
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
	st := s.st
	st.mu.Lock()
	defer st.mu.Unlock()
	now := time.Now().UTC()
	var out []map[string]any
	for _, op := range in.Operations {
		rec := op.Record
		if op.OperationType == "forceDelete" || op.OperationType == "delete" {
			if a.user == "" {
				continue
			}
			for k, p := range st.pubs {
				if p.ID == rec.RecordName && (p.Owner == a.user || st.idents["owner:"+a.user] != "") {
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
		if old := st.pubs[k]; old != nil {
			if old.Owner != a.user {
				fail(w, 403, "not yours")
				return
			}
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
		st.write("pub", p)
		out = append(out, p.ck())
	}
	writeJSON(w, 200, map[string]any{"records": out})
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
	if in.RecordType == "Crash" && (a.user == "" || st.idents["owner:"+a.user] == "") {
		fail(w, 403, "owner only")
		return
	}
	var list []*PubRec
	for _, p := range st.pubs {
		if p.Type != in.RecordType || (in.Since > 0 && p.Created.UnixMilli() <= in.Since) || (in.Before > 0 && p.Created.UnixMilli() >= in.Before) {
			continue
		}
		if len(in.IDs) > 0 && !contains(in.IDs, p.ID) {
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
		for f, want := range in.Eq {
			var v struct {
				Value any `json:"value"`
			}
			json.Unmarshal(p.Fields[f], &v)
			wb, _ := json.Marshal(want)
			vb, _ := json.Marshal(v.Value)
			if string(wb) != string(vb) {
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
	writeJSON(w, 200, map[string]any{"records": out, "owner": a.user != "" && st.idents["owner:"+a.user] != ""})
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

