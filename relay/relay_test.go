package main

import (
	"bytes"
	"crypto"
	"crypto/aes"
	"crypto/cipher"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/binary"
	"encoding/json"
	"encoding/pem"
	"fmt"
	"io"
	"math/big"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"
)

type fakePusher struct {
	mu   sync.Mutex
	sent []PushMsg
	to   []string
}

func (f *fakePusher) Send(d *Device, m PushMsg) (bool, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.sent = append(f.sent, m)
	f.to = append(f.to, d.ID)
	return false, nil
}

func newTestServer(t *testing.T, dir string) (*Server, *httptest.Server, *fakePusher) {
	st, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	fp := &fakePusher{}
	s := &Server{st: st, dev: true, started: time.Now(), links: map[string]linkCode{},
		limiter: newLimiter(1000, 1000), statusToken: "secret", apple: NewApple(nil), google: NewGoogle(nil),
		claims: claims{m: map[string]*claimChallenge{}}}
	s.pushes = startPushWorkers(fp, 1, func(string) {})
	hs := httptest.NewServer(s.Routes())
	t.Cleanup(hs.Close)
	return s, hs, fp
}

type client struct {
	t     *testing.T
	base  string
	token string
	user  string
	dev   string
}

func (c *client) do(method, path string, in any, out any) int {
	c.t.Helper()
	var body io.Reader
	if b, ok := in.([]byte); ok {
		body = bytes.NewReader(b)
	} else if in != nil {
		b, _ := json.Marshal(in)
		body = bytes.NewReader(b)
	}
	req, _ := http.NewRequest(method, c.base+path, body)
	if c.token != "" {
		req.Header.Set("authorization", "Bearer "+c.token)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		c.t.Fatal(err)
	}
	defer resp.Body.Close()
	rb, _ := io.ReadAll(resp.Body)
	if out != nil {
		if bp, ok := out.(*[]byte); ok {
			*bp = rb
		} else {
			json.Unmarshal(rb, out)
		}
	}
	return resp.StatusCode
}

func login(t *testing.T, base, who, devID, platform, linkCode string) *client {
	c := &client{t: t, base: base}
	var out struct {
		Token, UserID, DeviceID string
		IsNew                   bool
	}
	code := c.do("POST", "/v1/login", map[string]any{"provider": "dev", "idToken": who, "linkCode": linkCode,
		"device": map[string]any{"id": devID, "platform": platform, "pushToken": "tok-" + devID}}, &out)
	if code != 200 {
		t.Fatalf("login %s: %d", who, code)
	}
	c.token, c.user, c.dev = out.Token, out.UserID, out.DeviceID
	return c
}

type inboxResp struct {
	Envelopes []envOut `json:"envelopes"`
	More      bool     `json:"more"`
}

func TestEndToEnd(t *testing.T) {
	dir := t.TempDir()
	s, hs, fp := newTestServer(t, dir)
	ira := login(t, hs.URL, "ira", "ira-iphone", "ios", "")
	kabir := login(t, hs.URL, "kabir", "kabir-pixel", "android", "")
	if ira.user == kabir.user {
		t.Fatal("same user")
	}
	// Same login again = same account.
	if again := login(t, hs.URL, "ira", "ira-iphone", "ios", ""); again.user != ira.user {
		t.Fatal("login not stable")
	}
	if c := ira.do("PUT", "/v1/me/profile", map[string]any{"name": "Ira", "pubkey": "PUBKEY-IRA"}, nil); c != 200 {
		t.Fatal("profile", c)
	}
	kabir.do("PUT", "/v1/me/profile", map[string]any{"name": "Kabir", "pubkey": "PUBKEY-KABIR"}, nil)
	var prof struct{ Profiles []profileOut }
	kabir.do("POST", "/v1/profiles", map[string]any{"ids": []string{ira.user, "nobody"}}, &prof)
	if len(prof.Profiles) != 1 || prof.Profiles[0].Name != "Ira" || prof.Profiles[0].PubKey != "PUBKEY-IRA" {
		t.Fatalf("profiles %+v", prof)
	}

	// Long-poll: Kabir waits, Ira sends, Kabir gets it at once.
	got := make(chan inboxResp, 1)
	go func() {
		var r inboxResp
		kabir.do("GET", "/v1/inbox?wait=10", nil, &r)
		got <- r
	}()
	time.Sleep(200 * time.Millisecond)
	var sr struct {
		Accepted []string
		Failed   map[string]string
	}
	start := time.Now()
	ira.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{
		{"id": "EV01", "rcpt": kabir.user, "conv": "c1", "kind": 1, "loud": true, "body": []byte("cipher-1"), "hint": []byte("h")},
		{"id": "EV02", "rcpt": "u_nobody", "conv": "c1", "kind": 1, "body": []byte("x")},
	}}, &sr)
	if len(sr.Accepted) != 1 || sr.Failed["EV02"] == "" {
		t.Fatalf("send %+v", sr)
	}
	select {
	case r := <-got:
		if len(r.Envelopes) != 1 || string(r.Envelopes[0].Body) != "cipher-1" || r.Envelopes[0].Sndr != ira.user {
			t.Fatalf("inbox %+v", r)
		}
		if time.Since(start) > 2*time.Second {
			t.Fatal("long poll too slow")
		}
	case <-time.After(5 * time.Second):
		t.Fatal("long poll never woke")
	}
	// Sender cannot be faked: server sets sndr from the login.
	time.Sleep(100 * time.Millisecond)
	fp.mu.Lock()
	if len(fp.sent) != 1 || !fp.sent[0].Loud || fp.to[0] != "kabir-pixel" {
		t.Fatalf("push %+v %v", fp.sent, fp.to)
	}
	fp.mu.Unlock()

	// Retrying the same id is accepted once, not duplicated.
	ira.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": "EV01", "rcpt": kabir.user, "body": []byte("cipher-1")}}}, &sr)
	var r inboxResp
	kabir.do("GET", "/v1/inbox", nil, &r)
	if len(r.Envelopes) != 1 {
		t.Fatalf("dup %d", len(r.Envelopes))
	}

	// Kabir's second device (tablet, moved with a code) must also receive before deletion.
	var lk struct{ Code string }
	kabir.do("POST", "/v1/link", nil, &lk)
	tab := login(t, hs.URL, "kabir-on-apple", "kabir-ipad", "ios", lk.Code)
	if tab.user != kabir.user {
		t.Fatal("move my account failed")
	}
	if c := (&client{t: t, base: hs.URL}).do("POST", "/v1/login", map[string]any{"provider": "dev", "idToken": "x", "linkCode": lk.Code,
		"device": map[string]any{"id": "d", "platform": "ios"}}, nil); c != 400 {
		t.Fatal("link code reused", c)
	}
	seq := r.Envelopes[0].Seq
	kabir.do("POST", "/v1/ack", map[string]any{"upTo": seq}, nil)
	s.st.mu.Lock()
	n := len(s.st.inbox[kabir.user])
	s.st.mu.Unlock()
	if n != 1 {
		t.Fatal("deleted before the tablet got it")
	}
	tab.do("GET", "/v1/inbox?after=0", nil, &r)
	if len(r.Envelopes) != 1 {
		t.Fatalf("tablet inbox %d", len(r.Envelopes))
	}
	tab.do("POST", "/v1/ack", map[string]any{"upTo": seq}, nil)
	s.st.mu.Lock()
	n = len(s.st.inbox[kabir.user])
	s.st.mu.Unlock()
	if n != 0 {
		t.Fatal("not deleted after every device got it")
	}

	// Encrypted file.
	file := bytes.Repeat([]byte("Z"), 300000)
	if c := ira.do("PUT", "/v1/blobs/B123456", file, nil); c != 200 {
		t.Fatal("blob put", c)
	}
	if c := kabir.do("PUT", "/v1/blobs/B123456", []byte("evil"), nil); c != 409 {
		t.Fatal("blob overwrite allowed", c)
	}
	var fb []byte
	kabir.do("GET", "/v1/blobs/B123456", nil, &fb)
	if !bytes.Equal(fb, file) {
		t.Fatal("blob mismatch")
	}

	// Presence.
	ira.do("PUT", "/v1/me/seen", map[string]any{"seen": time.Now()}, nil)
	kabir.do("POST", "/v1/profiles", map[string]any{"ids": []string{ira.user}, "seenOnly": true}, &prof)
	if prof.Profiles[0].Seen == nil || prof.Profiles[0].Name != "" {
		t.Fatal("seen")
	}

	// Unauthenticated.
	if c := (&client{t: t, base: hs.URL}).do("GET", "/v1/inbox", nil, nil); c != 401 {
		t.Fatal("no auth allowed")
	}

	// Status page.
	var st []byte
	(&client{t: t, base: hs.URL}).do("GET", "/status?token=secret", nil, &st)
	if !strings.Contains(string(st), "Accounts") {
		t.Fatal("status")
	}

	// Restart: everything survives (journal replay), then again from snapshot.
	ira.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": "EV03", "rcpt": kabir.user, "body": []byte("after-restart")}}}, nil)
	s.st.journal.Close()
	_, hs2, _ := newTestServer(t, dir)
	kabir.base = hs2.URL
	kabir.do("GET", "/v1/inbox", nil, &r)
	if len(r.Envelopes) != 1 || string(r.Envelopes[0].Body) != "after-restart" {
		t.Fatalf("after restart %+v", r)
	}
	s2, _ := OpenStore(dir)
	s2.Close() // writes snapshot, empties journal
	s3, _ := OpenStore(dir)
	if s3.users[ira.user] == nil || s3.users[ira.user].Name != "Ira" || len(s3.inbox[kabir.user]) != 1 || s3.blobs["B123456"] == nil {
		t.Fatal("snapshot lost data")
	}
	s3.journal.Close()

	// Delete account removes everything of that user.
	_, hs4, _ := newTestServer(t, dir)
	ira.base = hs4.URL
	ira.do("DELETE", "/v1/me", nil, nil)
	if c := ira.do("GET", "/v1/inbox", nil, nil); c != 401 {
		t.Fatal("token alive after delete")
	}
	if _, err := os.Stat(filepath.Join(dir, "blobs", "B123456")); !os.IsNotExist(err) {
		t.Fatal("file kept after delete")
	}
}

func TestTornJournal(t *testing.T) {
	dir := t.TempDir()
	st, _ := OpenStore(dir)
	st.mu.Lock()
	st.write("user", User{ID: "u1", Name: "A"})
	st.mu.Unlock()
	st.journal.Write([]byte(`{"op":"user","d":{"id":"u2"`)) // power cut mid-line
	st.journal.Close()
	st2, err := OpenStore(dir)
	if err != nil || st2.users["u1"] == nil || st2.users["u2"] != nil {
		t.Fatalf("torn journal: %v", err)
	}
}

func TestExpiry(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	a := login(t, hs.URL, "a", "a1", "ios", "")
	b := login(t, hs.URL, "b", "b1", "ios", "")
	a.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": "EV01", "rcpt": b.user, "body": []byte("x")}}}, nil)
	a.do("PUT", "/v1/blobs/BLOB0001", []byte("data"), nil)
	s.sweep(time.Now().Add(31 * 24 * time.Hour))
	if len(s.st.inbox[b.user]) != 0 {
		t.Fatal("old envelope kept")
	}
	s.sweep(time.Now().Add(46 * 24 * time.Hour))
	if s.st.blobs["BLOB0001"] != nil {
		t.Fatal("old file kept")
	}
	if err := s.backup([]byte("k")); err != nil {
		t.Fatal(err)
	}
	if m, _ := filepath.Glob(filepath.Join(s.st.dir, "backups", "*.enc2")); len(m) != 1 {
		t.Fatal("no encrypted backup")
	}
}

// ---------- Apple / Google token checks ----------

func signRS(t *testing.T, k *rsa.PrivateKey, kid string, claims map[string]any) string {
	h, _ := json.Marshal(map[string]string{"alg": "RS256", "kid": kid})
	c, _ := json.Marshal(claims)
	in := b64u(h) + "." + b64u(c)
	sum := sha256.Sum256([]byte(in))
	sig, _ := rsa.SignPKCS1v15(rand.Reader, k, crypto.SHA256, sum[:])
	return in + "." + b64u(sig)
}

func TestAppleVerify(t *testing.T) {
	k, _ := rsa.GenerateKey(rand.Reader, 2048)
	jw := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		json.NewEncoder(w).Encode(map[string]any{"keys": []map[string]string{{"kid": "K1", "kty": "RSA",
			"n": b64u(k.N.Bytes()), "e": b64u(big.NewInt(int64(k.E)).Bytes())}}})
	}))
	defer jw.Close()
	p := NewApple([]string{"com.jondhale.iteam"})
	p.JWKSURL = jw.URL
	now := time.Now().Unix()
	good := map[string]any{"iss": "https://appleid.apple.com", "aud": "com.jondhale.iteam", "sub": "001.abc", "iat": now, "exp": now + 600}
	id, err := p.Verify(signRS(t, k, "K1", good))
	if err != nil || id.Sub != "001.abc" {
		t.Fatalf("good token: %v", err)
	}
	bad := func(name string, mod func(m map[string]any)) {
		m := map[string]any{}
		for k, v := range good {
			m[k] = v
		}
		mod(m)
		if _, err := p.Verify(signRS(t, k, "K1", m)); err == nil {
			t.Errorf("%s accepted", name)
		}
	}
	bad("other app", func(m map[string]any) { m["aud"] = "com.evil.app" })
	bad("expired", func(m map[string]any) { m["exp"] = now - 3600 })
	bad("wrong issuer", func(m map[string]any) { m["iss"] = "https://evil.example" })
	other, _ := rsa.GenerateKey(rand.Reader, 2048)
	if _, err := p.Verify(signRS(t, other, "K1", good)); err == nil {
		t.Error("forged signature accepted")
	}
	g := NewGoogle([]string{"123.apps.googleusercontent.com"})
	g.JWKSURL = jw.URL
	gc := map[string]any{"iss": "https://accounts.google.com", "aud": "123.apps.googleusercontent.com", "sub": "g1", "iat": now, "exp": now + 600}
	if _, err := g.Verify(signRS(t, k, "K1", gc)); err != nil {
		t.Fatalf("google: %v", err)
	}
}

// ---------- push ----------

func TestAPNsAndFCM(t *testing.T) {
	dir := t.TempDir()
	ek, _ := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	der, _ := x509.MarshalPKCS8PrivateKey(ek)
	os.WriteFile(filepath.Join(dir, "k.p8"), pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der}), 0o600)
	var gotPath, gotType, gotAuth string
	var gotBody map[string]any
	ap := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotPath, gotType, gotAuth = r.URL.Path, r.Header.Get("apns-push-type"), r.Header.Get("authorization")
		json.NewDecoder(r.Body).Decode(&gotBody)
		if strings.HasSuffix(r.URL.Path, "/dead") {
			w.WriteHeader(410)
		}
	}))
	defer ap.Close()
	a, err := NewAPNs(filepath.Join(dir, "k.p8"), "KEYID", "TEAMID", "com.jondhale.iteam")
	if err != nil {
		t.Fatal(err)
	}
	a.Host = ap.URL
	if _, err := a.Send(&Device{PushToken: "abc"}, PushMsg{Conv: "c", Sndr: "u", Hint: []byte("h"), Loud: true}); err != nil {
		t.Fatal(err)
	}
	if gotPath != "/3/device/abc" || gotType != "alert" || gotBody["hint"] != base64.StdEncoding.EncodeToString([]byte("h")) {
		t.Fatalf("apns request %s %s %v", gotPath, gotType, gotBody)
	}
	// JWT is a valid ES256 signature by our key.
	parts := strings.Split(strings.TrimPrefix(gotAuth, "bearer "), ".")
	sig, _ := base64.RawURLEncoding.DecodeString(parts[2])
	sum := sha256.Sum256([]byte(parts[0] + "." + parts[1]))
	if !ecdsa.Verify(&ek.PublicKey, sum[:], new(big.Int).SetBytes(sig[:32]), new(big.Int).SetBytes(sig[32:])) {
		t.Fatal("apns jwt signature invalid")
	}
	if gone, _ := a.Send(&Device{PushToken: "dead"}, PushMsg{}); !gone {
		t.Fatal("410 not treated as gone")
	}

	rk, _ := rsa.GenerateKey(rand.Reader, 2048)
	rder, _ := x509.MarshalPKCS8PrivateKey(rk)
	var fcmData map[string]any
	fs := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/token" {
			r.ParseForm()
			parts := strings.Split(r.Form.Get("assertion"), ".")
			sig, _ := base64.RawURLEncoding.DecodeString(parts[2])
			sum := sha256.Sum256([]byte(parts[0] + "." + parts[1]))
			if rsa.VerifyPKCS1v15(&rk.PublicKey, crypto.SHA256, sum[:], sig) != nil {
				w.WriteHeader(401)
				return
			}
			fmt.Fprint(w, `{"access_token":"AT","expires_in":3600}`)
			return
		}
		if r.Header.Get("authorization") != "Bearer AT" || r.URL.Path != "/v1/projects/proj/messages:send" {
			w.WriteHeader(403)
			return
		}
		json.NewDecoder(r.Body).Decode(&fcmData)
	}))
	defer fs.Close()
	sa, _ := json.Marshal(map[string]string{"project_id": "proj", "client_email": "x@proj.iam", "token_uri": fs.URL + "/token",
		"private_key": string(pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: rder}))})
	os.WriteFile(filepath.Join(dir, "sa.json"), sa, 0o600)
	f, err := NewFCM(filepath.Join(dir, "sa.json"))
	if err != nil {
		t.Fatal(err)
	}
	f.BaseURL = fs.URL
	if _, err := f.Send(&Device{PushToken: "fcmtok"}, PushMsg{Conv: "c", Loud: true}); err != nil {
		t.Fatal(err)
	}
	msg := fcmData["message"].(map[string]any)
	if msg["token"] != "fcmtok" || msg["data"].(map[string]any)["loud"] != "1" {
		t.Fatalf("fcm body %v", fcmData)
	}
}

func TestPubRecords(t *testing.T) {
	_, srv, _ := newTestServer(t, t.TempDir())
	tok := login(t, srv.URL, "alice", "d1", "android", "").token
	post := func(path, tok string, body any) (int, map[string]any) {
		b, _ := json.Marshal(body)
		req, _ := http.NewRequest("POST", srv.URL+path, bytes.NewReader(b))
		if tok != "" {
			req.Header.Set("authorization", "Bearer "+tok)
		}
		r, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer r.Body.Close()
		var o map[string]any
		json.NewDecoder(r.Body).Decode(&o)
		return r.StatusCode, o
	}
	rec := map[string]any{"operationType": "forceReplace", "record": map[string]any{"recordType": "RoomMsg", "recordName": "m1",
		"fields": map[string]any{"room": map[string]any{"value": "in"}, "rcpt": map[string]any{"value": "all"}}}}
	if c, _ := post("/v1/pub/save", tok, map[string]any{"operations": []any{rec}}); c != 200 {
		t.Fatalf("save %d", c)
	}
	if c, _ := post("/v1/pub/save", "", map[string]any{"operations": []any{rec}}); c != 401 {
		t.Fatalf("anon room save should fail, got %d", c)
	}
	c, o := post("/v1/pub/query", "", map[string]any{"recordType": "RoomMsg", "eq": map[string]any{"room": "in"}})
	if c != 200 || len(o["records"].([]any)) != 1 {
		t.Fatalf("query %d %v", c, o)
	}
	crash := map[string]any{"operationType": "create", "record": map[string]any{"recordType": "Crash", "fields": map[string]any{"text": map[string]any{"value": "boom"}}}}
	if c, _ := post("/v1/pub/save", "", map[string]any{"operations": []any{crash}}); c != 200 {
		t.Fatalf("anon crash save %d", c)
	}
	if c, _ := post("/v1/pub/query", tok, map[string]any{"recordType": "Crash"}); c != 403 {
		t.Fatalf("crash read must be owner only, got %d", c)
	}
}

func TestRoomHistoryAndVault(t *testing.T) {
	_, srv, _ := newTestServer(t, t.TempDir())
	tok := login(t, srv.URL, "alice", "d1", "android", "").token
	do := func(method, path, tok string, hdr map[string]string, body []byte) (int, []byte) {
		req, _ := http.NewRequest(method, srv.URL+path, bytes.NewReader(body))
		if tok != "" {
			req.Header.Set("authorization", "Bearer "+tok)
		}
		for k, v := range hdr {
			req.Header.Set(k, v)
		}
		r, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer r.Body.Close()
		b, _ := io.ReadAll(r.Body)
		return r.StatusCode, b
	}
	// Room messages: kept for good, and paged back with "before".
	for i := 0; i < 3; i++ {
		rec := map[string]any{"operationType": "forceReplace", "record": map[string]any{"recordType": "RoomMsg", "recordName": fmt.Sprintf("m%d", i),
			"fields": map[string]any{"room": map[string]any{"value": "in"}, "rcpt": map[string]any{"value": "all"}}}}
		b, _ := json.Marshal(map[string]any{"operations": []any{rec}})
		if c, _ := do("POST", "/v1/pub/save", tok, nil, b); c != 200 {
			t.Fatalf("save %d", c)
		}
		time.Sleep(5 * time.Millisecond)
	}
	if pubTypes["RoomMsg"] != 0 {
		t.Fatal("room messages must be kept for good")
	}
	b, _ := json.Marshal(map[string]any{"recordType": "RoomMsg", "eq": map[string]any{"room": "in"}, "limit": 1})
	_, body := do("POST", "/v1/pub/query", "", nil, b)
	var o struct {
		Records []struct {
			RecordName string `json:"recordName"`
			Created    struct {
				Timestamp int64 `json:"timestamp"`
			} `json:"created"`
		} `json:"records"`
	}
	json.Unmarshal(body, &o)
	if len(o.Records) != 1 || o.Records[0].RecordName != "m2" {
		t.Fatalf("newest first: %s", body)
	}
	b, _ = json.Marshal(map[string]any{"recordType": "RoomMsg", "eq": map[string]any{"room": "in"}, "before": o.Records[0].Created.Timestamp, "limit": 5})
	_, body = do("POST", "/v1/pub/query", "", nil, b)
	json.Unmarshal(body, &o)
	if len(o.Records) != 2 || o.Records[0].RecordName != "m1" {
		t.Fatalf("page back: %s", body)
	}

	// Vault: nobody but the owner or a setup-key holder may make one.
	if c, _ := do("POST", "/v1/vault/new", tok, nil, []byte(`{"name":"Acme"}`)); c != 403 {
		t.Fatalf("vault by a stranger: %d", c)
	}
	t.Setenv("RELAY_VAULT_KEY", "setup-123")
	c, body := do("POST", "/v1/vault/new", "", nil, []byte(`{"name":"Acme","quotaGB":1,"setupKey":"setup-123"}`))
	var v struct{ Vault, Access string }
	json.Unmarshal(body, &v)
	if c != 200 || v.Vault == "" || v.Access == "" {
		t.Fatalf("vault new %d %s", c, body)
	}
	acc := map[string]string{"X-Vault-Access": v.Access}
	if c, _ := do("PUT", "/v1/vault/"+v.Vault+"/f/data-1.bin", "", map[string]string{"X-Vault-Access": "wrong"}, []byte("x")); c != 403 {
		t.Fatalf("wrong access must fail: %d", c)
	}
	if c, _ := do("PUT", "/v1/vault/"+v.Vault+"/f/data-1.bin", "", acc, []byte("sealed bytes")); c != 200 {
		t.Fatalf("put %d", c)
	}
	if c, _ := do("PUT", "/v1/vault/"+v.Vault+"/f/..%2Fmeta.json", "", acc, []byte("x")); c == 200 {
		t.Fatal("path escape must fail")
	}
	if c, got := do("GET", "/v1/vault/"+v.Vault+"/f/data-1.bin", "", acc, nil); c != 200 || string(got) != "sealed bytes" {
		t.Fatalf("get %d %q", c, got)
	}
	// Resumable upload: two pieces, a wrong offset is refused, then the whole file is there.
	if c, _ := do("PUT", "/v1/vault/"+v.Vault+"/r/big.bin?offset=0&total=10", "", acc, []byte("hello")); c != 200 {
		t.Fatalf("resume piece 1: %d", c)
	}
	if c, got := do("GET", "/v1/vault/"+v.Vault+"/r/big.bin", "", acc, nil); c != 200 || !strings.Contains(string(got), `"have":5`) {
		t.Fatalf("resume info %d %s", c, got)
	}
	if c, _ := do("PUT", "/v1/vault/"+v.Vault+"/r/big.bin?offset=3&total=10", "", acc, []byte("xx")); c != 409 {
		t.Fatalf("wrong offset must be refused: %d", c)
	}
	if c, _ := do("PUT", "/v1/vault/"+v.Vault+"/r/big.bin?offset=5&total=10", "", acc, []byte("world")); c != 200 {
		t.Fatalf("resume piece 2: %d", c)
	}
	if c, got := do("GET", "/v1/vault/"+v.Vault+"/f/big.bin", "", acc, nil); c != 200 || string(got) != "helloworld" {
		t.Fatalf("resumed file %d %q", c, got)
	}
	do("DELETE", "/v1/vault/"+v.Vault+"/f/big.bin", "", acc, nil)
	if c, got := do("GET", "/v1/vault/"+v.Vault+"/list", "", acc, nil); c != 200 || !strings.Contains(string(got), "data-1.bin") {
		t.Fatalf("list %d %s", c, got)
	}
	if c, got := do("GET", "/v1/vault/"+v.Vault, "", acc, nil); c != 200 || !strings.Contains(string(got), `"files":1`) {
		t.Fatalf("info %d %s", c, got)
	}
	if c, _ := do("DELETE", "/v1/vault/"+v.Vault+"/f/data-1.bin", "", acc, nil); c != 200 {
		t.Fatalf("delete %d", c)
	}
}

func TestAdminStats(t *testing.T) {
	s, srv, _ := newTestServer(t, t.TempDir())
	own := login(t, srv.URL, "owner", "o1", "ios", "")
	a := login(t, srv.URL, "asha", "a1", "android", "")
	login(t, srv.URL, "ravi", "r1", "android", "")
	get := func(tok string, hdr map[string]string) (int, map[string]any) {
		req, _ := http.NewRequest("GET", srv.URL+"/v1/admin/stats", nil)
		req.Header.Set("authorization", "Bearer "+tok)
		for k, v := range hdr {
			req.Header.Set(k, v)
		}
		r, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer r.Body.Close()
		var out map[string]any
		_ = json.NewDecoder(r.Body).Decode(&out)
		return r.StatusCode, out
	}
	if c, _ := get(a.token, map[string]string{"X-iTeam-Version": "1.0.336", "X-iTeam-Region": "in"}); c != 403 {
		t.Fatal("non-owner saw stats", c)
	}
	s.st.mu.Lock()
	s.st.write("ident", identOp{Key: "owner:" + own.user, User: own.user})
	s.st.mu.Unlock()
	c, out := get(own.token, nil)
	if c != 200 {
		t.Fatal("owner stats", c)
	}
	if out["total"].(float64) != 3 || out["android"].(float64) != 2 || out["ios"].(float64) != 1 || out["new7"].(float64) != 3 {
		t.Fatalf("counts: %v", out)
	}
	if out["byRegion"].(map[string]any)["IN"].(float64) != 1 {
		t.Fatalf("region: %v", out["byRegion"])
	}
	if out["androidVersions"].(map[string]any)["1.0.336"].(float64) != 1 {
		t.Fatalf("versions: %v", out["androidVersions"])
	}
}

func TestCrush(t *testing.T) {
	crushData = nil
	_, srv, _ := newTestServer(t, t.TempDir())
	a := login(t, srv.URL, "asha", "a1", "android", "")
	r := login(t, srv.URL, "ravi", "r1", "ios", "")
	var st map[string]any
	if c := a.do("POST", "/v1/crush", map[string]any{"to": r.user}, &st); c != 403 {
		t.Fatal("heart before 18+ confirm", c)
	}
	a.do("POST", "/v1/crush", map[string]any{"adult": true}, nil)
	if c := a.do("POST", "/v1/crush", map[string]any{"to": a.user}, nil); c != 400 {
		t.Fatal("self heart", c)
	}
	if c := a.do("POST", "/v1/crush", map[string]any{"to": r.user}, &st); c != 200 || st["matched"].(bool) {
		t.Fatal("heart", c, st)
	}
	r.do("GET", "/v1/crush", nil, &st)
	if st["received"].(float64) != 1 || len(st["matches"].([]any)) != 0 {
		t.Fatalf("ravi sees: %v", st)
	}
	r.do("POST", "/v1/crush", map[string]any{"adult": true}, nil)
	r.do("POST", "/v1/crush", map[string]any{"to": a.user}, &st)
	if !st["matched"].(bool) || len(st["matches"].([]any)) != 1 || st["received"].(float64) != 0 {
		t.Fatalf("match: %v", st)
	}
	a.do("GET", "/v1/crush", nil, &st)
	m := st["matches"].([]any)[0].(map[string]any)
	if m["user"] != r.user || m["mine"].(float64) == 0 || m["theirs"].(float64) == 0 {
		t.Fatalf("asha match: %v", st)
	}
	a.do("POST", "/v1/crush", map[string]any{"to": r.user, "remove": true}, nil)
	r.do("GET", "/v1/crush", nil, &st)
	if len(st["matches"].([]any)) != 0 || st["received"].(float64) != 0 {
		t.Fatalf("after withdraw: %v", st)
	}
}

// The snapshot is written and read piece by piece: what comes back must be what was there.
func TestSnapshotStream(t *testing.T) {
	dir := t.TempDir()
	st, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	st.mu.Lock()
	st.users["u_a"] = &User{ID: "u_a", Name: "A \"quoted\" name", PubKey: "k"}
	st.devices["d1"] = &Device{ID: "d1", UserID: "u_a", Cursor: 7}
	for i := 1; i <= 300; i++ {
		st.seq++
		e := &Envelope{Seq: st.seq, ID: fmt.Sprintf("e%d", i), Rcpt: "u_a", Sndr: "u_b", Conv: "d_x", Body: bytes.Repeat([]byte{byte(i)}, 5000), Created: time.Now().UTC()}
		st.inbox["u_a"] = append(st.inbox["u_a"], e)
		st.envIDs[e.ID] = true
	}
	if err := st.snapshotLocked(); err != nil {
		t.Fatal(err)
	}
	st.mu.Unlock()
	st2, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	if st2.seq != 300 || len(st2.inbox["u_a"]) != 300 || st2.users["u_a"].Name != "A \"quoted\" name" || st2.devices["d1"].Cursor != 7 {
		t.Fatalf("snapshot did not come back whole: seq %d, %d messages", st2.seq, len(st2.inbox["u_a"]))
	}
	if b, _ := st2.body(300, st2.inbox["u_a"][299].Body); len(b) != 5000 || b[0] != byte(300%256) {
		t.Fatal("message body changed")
	}
	// the old one-piece format still loads
	var snap snapshot
	raw, _ := os.ReadFile(filepath.Join(dir, "snapshot.json"))
	if err := json.Unmarshal(raw, &snap); err != nil || len(snap.Envs) != 300 {
		t.Fatalf("not plain JSON any more: %v", err)
	}
}

// An encrypted backup can be opened again with the key.
func TestBackupOpens(t *testing.T) {
	var buf bytes.Buffer
	c, err := newChunkSealer(&buf, []byte("k"))
	if err != nil {
		t.Fatal(err)
	}
	plain := bytes.Repeat([]byte("iteam backup "), 300000) // several pieces
	c.Write(plain[:1234])
	c.Write(plain[1234:])
	if err := c.Close(); err != nil {
		t.Fatal(err)
	}
	k := sha256.Sum256([]byte("k"))
	blk, _ := aes.NewCipher(k[:])
	g, _ := cipher.NewGCM(blk)
	b := buf.Bytes()
	nonce, b := b[:12], b[12:]
	var out []byte
	for i := uint32(0); len(b) > 0; i++ {
		l := binary.BigEndian.Uint32(b[:4])
		n := append([]byte(nil), nonce...)
		binary.BigEndian.PutUint32(n[8:], binary.BigEndian.Uint32(n[8:])+i)
		p, err := g.Open(nil, n, b[4:4+l], nil)
		if err != nil {
			t.Fatalf("piece %d: %v", i, err)
		}
		out = append(out, p...)
		b = b[4+l:]
	}
	if !bytes.Equal(out, plain) {
		t.Fatal("backup differs after opening")
	}
}

// A snapshot written by the earlier program (one JSON value) must load in the new reader.
func TestOldSnapshotLoads(t *testing.T) {
	now := time.Now().UTC()
	old := snapshot{Seq: 9, Users: map[string]*User{"u_a": {ID: "u_a", Name: "A", PubKey: "k", Seen: &now}}, Idents: map[string]string{"google:1": "u_a"},
		Devices: map[string]*Device{"d": {ID: "d", UserID: "u_a", Cursor: 3, LastActive: now}}, Sessions: map[string]*Session{"h": {Hash: "h", UserID: "u_a", DeviceID: "d", Created: now}},
		Envs:  []*Envelope{{Seq: 8, ID: "e8", Rcpt: "u_a", Sndr: "u_b", Body: []byte{1, 2, 3}, Hint: []byte("h"), Created: now}, {Seq: 9, ID: "e9", Rcpt: "u_a", Sndr: "u_b", Body: []byte{4}, Created: now}},
		Blobs: map[string]*BlobMeta{"b": {ID: "b", Owner: "u_a", Size: 5, Created: now}}}
	for _, v := range []snapshot{old, {Seq: 1}} {
		raw, _ := json.Marshal(v)
		got, err := readSnapshot(bytes.NewReader(raw))
		if err != nil {
			t.Fatal(err)
		}
		back, _ := json.Marshal(got)
		if !bytes.Equal(raw, back) {
			t.Fatalf("differs:\n%s\n%s", raw, back)
		}
	}
}

// Recovery PIN: the locked key comes back only for the right check value, survives a restart,
// never appears in a profile, and locks after ten wrong tries.
func TestKeybox(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	ira := login(t, hs.URL, "ira", "ira-pixel", "android", "")
	kabir := login(t, hs.URL, "kabir", "kabir-pixel", "android", "")
	ira.do("PUT", "/v1/me/profile", map[string]any{"name": "Ira", "pubkey": "PUB"}, nil)
	var info struct{ Set bool }
	ira.do("GET", "/v1/me/keybox", nil, &info)
	if info.Set {
		t.Fatal("set before saving")
	}
	good := strings.Repeat("a", 44)
	if c := ira.do("PUT", "/v1/me/keybox", map[string]any{"box": "LOCKED-KEY", "tag": good}, nil); c != 200 {
		t.Fatal("put", c)
	}
	var out struct {
		Box  string
		Left int
	}
	if c := ira.do("POST", "/v1/me/keybox/open", map[string]any{"tag": strings.Repeat("b", 44)}, &out); c != 403 || out.Left != keyboxTries-1 || out.Box != "" {
		t.Fatal("wrong tag", c, out)
	}
	if c := ira.do("POST", "/v1/me/keybox/open", map[string]any{"tag": good}, &out); c != 200 || out.Box != "LOCKED-KEY" {
		t.Fatal("open", c, out)
	}
	// Somebody else gets nothing of it: not by opening, not in my profile.
	if c := kabir.do("POST", "/v1/me/keybox/open", map[string]any{"tag": good}, nil); c != 404 {
		t.Fatal("other user", c)
	}
	var raw map[string]any
	kabir.do("POST", "/v1/profiles", map[string]any{"ids": []string{ira.user}}, &raw)
	if b, _ := json.Marshal(raw); strings.Contains(string(b), "LOCKED-KEY") || strings.Contains(strings.ToLower(string(b)), "keytag") {
		t.Fatal("keybox leaked in a profile")
	}
	// Survives a restart.
	hs.Close()
	s.st.Close()
	_, hs2, _ := newTestServer(t, dir)
	ira2 := login(t, hs2.URL, "ira", "ira-pixel", "android", "")
	out.Box = ""
	if c := ira2.do("POST", "/v1/me/keybox/open", map[string]any{"tag": good}, &out); c != 200 || out.Box != "LOCKED-KEY" {
		t.Fatal("after restart", c, out)
	}
	for i := 0; i < keyboxTries; i++ {
		ira2.do("POST", "/v1/me/keybox/open", map[string]any{"tag": "wrong-wrong-wrong-wrong-wrong-wrong-wrong"}, nil)
	}
	if c := ira2.do("POST", "/v1/me/keybox/open", map[string]any{"tag": good}, nil); c != 429 {
		t.Fatal("not locked after ten wrong tries", c)
	}
}

// 16 Dec 2026: a waiting message's body is kept in a file of its own, not in memory and not in the snapshot.
// It still arrives whole, survives a restart (journal, then snapshot), and its file goes when the message is collected.
func TestBodiesInFiles(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	ira := login(t, hs.URL, "ira", "ira-iphone", "ios", "")
	kabir := login(t, hs.URL, "kabir", "kabir-pixel", "android", "")
	big := bytes.Repeat([]byte{7}, 300_000)
	var sr struct {
		Accepted []string
		Failed   map[string]string
	}
	ira.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{
		{"id": "Ebig1", "rcpt": kabir.user, "conv": "d_x", "body": big}, {"id": "Esmall", "rcpt": kabir.user, "conv": "d_x", "body": []byte("hello")}}}, &sr)
	if len(sr.Accepted) != 2 {
		t.Fatalf("send: %+v", sr)
	}
	s.st.mu.Lock()
	for _, e := range s.st.inbox[kabir.user] {
		if e.Body != nil || e.Size == 0 {
			t.Fatalf("body of %s still in memory (size %d)", e.ID, e.Size)
		}
	}
	first := s.st.inbox[kabir.user][0].Seq
	s.st.mu.Unlock()
	if fi, err := os.Stat(s.st.envPath(first)); err != nil || fi.Size() != 300_000 {
		t.Fatalf("body file: %v", err)
	}
	check := func(c *client, what string) {
		var r inboxResp
		c.do("GET", "/v1/inbox", nil, &r)
		if len(r.Envelopes) != 2 || !bytes.Equal(r.Envelopes[0].Body, big) || string(r.Envelopes[1].Body) != "hello" {
			t.Fatalf("%s: inbox did not bring the bodies back (%d messages)", what, len(r.Envelopes))
		}
	}
	check(kabir, "at once")
	// Restart with the bodies only in the journal, then again after a snapshot: both must serve them.
	s.st.journal.Close()
	hs.Close()
	s, hs, _ = newTestServer(t, dir)
	kabir.base = hs.URL
	check(kabir, "after a restart (journal)")
	if err := s.st.Compact(); err != nil {
		t.Fatal(err)
	}
	raw, _ := os.ReadFile(filepath.Join(dir, "snapshot.json"))
	if len(raw) > 100_000 {
		t.Fatalf("the snapshot still holds the bodies: %d bytes", len(raw))
	}
	s.st.journal.Close()
	hs.Close()
	s, hs, _ = newTestServer(t, dir)
	kabir.base = hs.URL
	check(kabir, "after a restart (snapshot)")
	// Collected: the message and its file go.
	var r inboxResp
	kabir.do("GET", "/v1/inbox", nil, &r)
	kabir.do("POST", "/v1/ack", map[string]any{"upTo": r.Envelopes[1].Seq}, nil)
	if _, err := os.Stat(s.st.envPath(first)); !os.IsNotExist(err) {
		t.Fatal("the body file stayed after the message was collected")
	}
	// A long queue is handed over in pieces of at most 16 MB.
	var envs []map[string]any
	for i := 0; i < 40; i++ {
		envs = append(envs, map[string]any{"id": fmt.Sprintf("Epiece%d", i), "rcpt": kabir.user, "conv": "d_x", "body": bytes.Repeat([]byte{byte(i)}, 900_000)})
	}
	for i := 0; i < 40; i += 10 {
		ira.base = hs.URL
		ira.do("POST", "/v1/send", map[string]any{"envelopes": envs[i : i+10]}, &sr)
	}
	got, after := 0, int64(0)
	for n := 0; n < 10; n++ {
		var p inboxResp
		kabir.do("GET", fmt.Sprintf("/v1/inbox?after=%d", after), nil, &p)
		size := 0
		for _, e := range p.Envelopes {
			size += len(e.Body)
			after = e.Seq
		}
		if size > 17<<20 {
			t.Fatalf("one answer held %d bytes", size)
		}
		got += len(p.Envelopes)
		if !p.More {
			break
		}
	}
	if got != 40 {
		t.Fatalf("got %d of 40 in pieces", got)
	}
}

// A snapshot written by the version before (bodies inside it) is taken over: bodies move to files, the snapshot
// shrinks, the old one is kept beside it once, and everything is still delivered.
func TestOldSnapshotBodiesMove(t *testing.T) {
	dir := t.TempDir()
	now := time.Now().UTC()
	old := snapshot{Seq: 3, Users: map[string]*User{"u_a": {ID: "u_a", Name: "A", PubKey: "k"}},
		Devices: map[string]*Device{"d": {ID: "d", UserID: "u_a", LastActive: now}},
		Envs: []*Envelope{{Seq: 2, ID: "e2", Rcpt: "u_a", Sndr: "u_b", Body: bytes.Repeat([]byte{2}, 200_000), Created: now},
			{Seq: 3, ID: "e3", Rcpt: "u_a", Sndr: "u_b", Body: []byte("three"), Hint: []byte("h"), Created: now}}}
	raw, _ := json.Marshal(old)
	os.WriteFile(filepath.Join(dir, "snapshot.json"), raw, 0o600)
	st, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	if len(st.inbox["u_a"]) != 2 || st.inbox["u_a"][0].Body != nil || st.inbox["u_a"][0].Size != 200_000 {
		t.Fatalf("bodies were not moved out of memory")
	}
	if b, err := st.body(2, nil); err != nil || len(b) != 200_000 || b[0] != 2 {
		t.Fatalf("body 2: %v", err)
	}
	if b, _ := st.body(3, nil); string(b) != "three" {
		t.Fatal("body 3")
	}
	now2, _ := os.ReadFile(filepath.Join(dir, "snapshot.json"))
	bak, _ := os.ReadFile(filepath.Join(dir, "snapshot.with-bodies.bak"))
	if len(now2) > 10_000 || !bytes.Equal(bak, raw) {
		t.Fatalf("snapshot %d bytes, kept copy %d bytes (want %d)", len(now2), len(bak), len(raw))
	}
	st.journal.Close()
	st2, err := OpenStore(dir) // and it opens again from the small snapshot
	if err != nil || len(st2.inbox["u_a"]) != 2 || string(st2.inbox["u_a"][1].Hint) != "h" {
		t.Fatalf("second open: %v", err)
	}
	if b, _ := st2.body(2, nil); len(b) != 200_000 {
		t.Fatal("body 2 after the second open")
	}
}

// A message for an iPhone user who has not connected to this server yet waits for them (it used to be refused as
// "unknown recipient"); it is delivered when they connect. Nothing waits for an id of a deleted account.
func TestHeldForLater(t *testing.T) {
	dir := t.TempDir()
	s, hs, _ := newTestServer(t, dir)
	ira := login(t, hs.URL, "ira", "ira-iphone", "ios", "")
	var sr struct {
		Accepted []string
		Held     []string
		Failed   map[string]string
	}
	ira.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{
		{"id": "Eheld1", "rcpt": "_legacy0123456789", "conv": "d_x", "body": []byte("for later"), "hold": true},
		{"id": "Enohold", "rcpt": "_legacy0123456789", "conv": "d_x", "body": []byte("an iPhone's copy: iCloud carries it")},
		{"id": "Egone1", "rcpt": "u_deletedaccount1", "conv": "d_x", "body": []byte("nobody"), "hold": true}}}, &sr)
	if len(sr.Accepted) != 1 || sr.Accepted[0] != "Eheld1" || len(sr.Held) != 1 || sr.Failed["Egone1"] != "unknown recipient" || sr.Failed["Enohold"] != "unknown recipient" {
		t.Fatalf("send: %+v", sr)
	}
	// They connect: the same id becomes a user with a device, and the message is there.
	s.st.mu.Lock()
	s.st.write("user", User{ID: "_legacy0123456789", Name: "Late", PubKey: "k"})
	s.st.mu.Unlock()
	s.st.mu.Lock()
	n := len(s.st.inbox["_legacy0123456789"])
	var body []byte
	if n == 1 {
		body, _ = s.st.body(s.st.inbox["_legacy0123456789"][0].Seq, nil)
	}
	s.st.mu.Unlock()
	if n != 1 || string(body) != "for later" {
		t.Fatalf("held message: %d waiting, body %q", n, body)
	}
	// The limit per id.
	s.st.mu.Lock()
	for i := 0; i < maxHeldPerID; i++ {
		s.st.inbox["_flood0123456789"] = append(s.st.inbox["_flood0123456789"], &Envelope{Seq: int64(900000 + i), ID: fmt.Sprintf("f%d", i), Rcpt: "_flood0123456789", Size: 1, Created: time.Now()})
	}
	s.st.mu.Unlock()
	ira.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": "Eflood1", "rcpt": "_flood0123456789", "conv": "d_x", "body": []byte("x"), "hold": true}}}, &sr)
	if sr.Failed["Eflood1"] != "unknown recipient" {
		t.Fatalf("limit per id not kept: %+v", sr)
	}
	// Old waiting messages for an id nobody claimed go after the usual 30 days.
	s.sweep(time.Now().Add(31 * 24 * time.Hour))
	s.st.mu.Lock()
	left := len(s.st.inbox["_legacy0123456789"]) + len(s.st.inbox["_flood0123456789"])
	s.st.mu.Unlock()
	if left != 0 {
		t.Fatalf("%d held messages left after 31 days", left)
	}
}

// Lanes (19 Dec 2026): live items come first and apart from bulk data; bulk is never pushed; silent changes push
// at most once per device every 10 minutes; each lane keeps its own place in the queue.
func TestLanes(t *testing.T) {
	_, hs, fp := newTestServer(t, t.TempDir())
	ira := login(t, hs.URL, "ira", "ira-iphone", "ios", "")
	kabir := login(t, hs.URL, "kabir", "kabir-pixel", "android", "")
	big := make([]byte, 40<<10)
	var sr struct{ Accepted []string }
	ira.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{
		{"id": "LN01", "rcpt": kabir.user, "conv": "c1", "body": big},                                    // bulk by size
		{"id": "LN02", "rcpt": kabir.user, "conv": "c1", "body": []byte("small")},                        // live, quiet
		{"id": "LN03", "rcpt": kabir.user, "conv": "c1", "loud": true, "body": big, "hint": []byte("h")}, // loud: live
		{"id": "LN04", "rcpt": kabir.user, "conv": "c1", "lane": "live", "body": big},                    // said live
		{"id": "LN05", "rcpt": kabir.user, "conv": "c1", "lane": "bulk", "body": []byte("replay")},       // said bulk
		{"id": "LN06", "rcpt": kabir.user, "conv": "c1", "kind": 1, "body": big},                         // key share: live
	}}, &sr)
	if len(sr.Accepted) != 6 {
		t.Fatalf("send %+v", sr)
	}
	type laneResp struct {
		Envelopes []envOut `json:"envelopes"`
		More      bool     `json:"more"`
		BulkMore  bool     `json:"bulkMore"`
		Lanes     bool     `json:"lanes"`
	}
	ids := func(r laneResp) (out []string, maxSeq int64) {
		for _, e := range r.Envelopes {
			out = append(out, e.ID)
			if e.Seq > maxSeq {
				maxSeq = e.Seq
			}
		}
		return
	}
	var live laneResp
	kabir.do("GET", "/v1/inbox?lanes=1&lane=live", nil, &live)
	got, liveMax := ids(live)
	if !live.Lanes || fmt.Sprint(got) != "[LN02 LN03 LN04 LN06]" {
		t.Fatalf("live lane %v %+v", got, live.Lanes)
	}
	var bulk laneResp
	kabir.do("GET", "/v1/inbox?lanes=1&lane=bulk", nil, &bulk)
	got, bulkMax := ids(bulk)
	if fmt.Sprint(got) != "[LN01 LN05]" || bulk.Envelopes[0].Lane != "bulk" {
		t.Fatalf("bulk lane %v", got)
	}
	// Pushes: one quiet wake-up (LN02), one alert (LN03); none for bulk, none for the second silent change.
	time.Sleep(150 * time.Millisecond)
	fp.mu.Lock()
	n, loud := len(fp.sent), 0
	for _, m := range fp.sent {
		if m.Loud {
			loud++
		}
	}
	fp.mu.Unlock()
	if n != 2 || loud != 1 {
		t.Fatalf("pushes %d (loud %d), want 2 (1)", n, loud)
	}
	// Collecting the live lane leaves the bulk lane waiting.
	kabir.do("POST", "/v1/ack", map[string]any{"upTo": liveMax, "lanes": true}, nil)
	var all laneResp
	kabir.do("GET", "/v1/inbox?lanes=1", nil, &all)
	if got, _ := ids(all); fmt.Sprint(got) != "[LN01 LN05]" {
		t.Fatalf("after live ack %v", got)
	}
	// Another device with an app without lanes still gets what is left, in order (the collected live items are gone).
	kabirPC := login(t, hs.URL, "kabir", "kabir-pc", "windows", "")
	var old inboxResp
	kabirPC.do("GET", "/v1/inbox", nil, &old)
	if len(old.Envelopes) != 2 || old.Envelopes[0].ID != "LN01" || old.Envelopes[1].ID != "LN05" {
		t.Fatalf("old app %+v", old.Envelopes)
	}
	kabir.do("POST", "/v1/ack", map[string]any{"upTo": liveMax, "bulk": bulkMax, "lanes": true}, nil)
	kabir.do("GET", "/v1/inbox?lanes=1", nil, &all)
	if len(all.Envelopes) != 0 {
		t.Fatalf("after both acks %+v", all.Envelopes)
	}
}

// Linking a PC to an iPhone account with a QR code (19 Dec 2026).
func TestPairing(t *testing.T) {
	_, hs, _ := newTestServer(t, t.TempDir())
	ira := login(t, hs.URL, "ira", "ira-iphone", "ios", "")
	pc := &client{t: t, base: hs.URL}
	pub := base64.StdEncoding.EncodeToString(make([]byte, 32))
	var st struct{ Pair, Secret string }
	if c := pc.do("POST", "/v1/pair/start", map[string]any{"pub": pub, "device": map[string]string{"id": "pc-1", "platform": "windows"}}, &st); c != 200 || st.Pair == "" {
		t.Fatalf("start %d %+v", c, st)
	}
	var w map[string]any
	if c := pc.do("GET", "/v1/pair/"+st.Pair+"?wait=0&secret="+st.Secret, nil, &w); c != 200 || w["waiting"] != true {
		t.Fatalf("wait %d %v", c, w)
	}
	if c := pc.do("GET", "/v1/pair/"+st.Pair+"?wait=0&secret=wrong", nil, nil); c != 404 {
		t.Fatalf("wrong secret %d", c)
	}
	if c := ira.do("POST", "/v1/pair/"+st.Pair+"/approve", map[string]string{"pub": "other", "from": "f", "box": "b"}, nil); c != 400 {
		t.Fatalf("mismatched key approved: %d", c)
	}
	if c := ira.do("POST", "/v1/pair/"+st.Pair+"/approve", map[string]string{"pub": pub, "from": "f", "box": "b"}, nil); c != 200 {
		t.Fatalf("approve %d", c)
	}
	if c := ira.do("POST", "/v1/pair/"+st.Pair+"/approve", map[string]string{"pub": pub, "from": "f", "box": "b"}, nil); c != 410 {
		t.Fatalf("second approve %d", c)
	}
	var done struct{ Token, UserID, DeviceID, From, Box string }
	if c := pc.do("GET", "/v1/pair/"+st.Pair+"?wait=0&secret="+st.Secret, nil, &done); c != 200 || done.UserID != ira.user || done.Token == "" || done.Box != "b" {
		t.Fatalf("result %d %+v", c, done)
	}
	if c := pc.do("GET", "/v1/pair/"+st.Pair+"?wait=0&secret="+st.Secret, nil, nil); c != 404 {
		t.Fatalf("result handed out twice: %d", c)
	}
	linked := &client{t: t, base: hs.URL, token: done.Token, user: done.UserID}
	if c := linked.do("GET", "/v1/inbox", nil, nil); c != 200 {
		t.Fatalf("linked PC cannot read the inbox: %d", c)
	}
}

// Resumable files (19 Dec 2026): pieces at exact offsets, a wrong offset is refused with what arrived, last=1 completes.
func TestBlobResume(t *testing.T) {
	_, hs, _ := newTestServer(t, t.TempDir())
	ira := login(t, hs.URL, "ira", "ira-iphone", "ios", "")
	kabir := login(t, hs.URL, "kabir", "kabir-pixel", "android", "")
	id := "B1234567-89AB-CDEF-0123-456789ABCDEF"
	var info map[string]any
	ira.do("GET", "/v1/blobs/"+id+"/r", nil, &info)
	if info["have"] != float64(0) {
		t.Fatalf("info %v", info)
	}
	if c := ira.do("PUT", "/v1/blobs/"+id+"/r?offset=0", []byte("hello"), nil); c != 200 {
		t.Fatalf("piece 1 %d", c)
	}
	if c := ira.do("PUT", "/v1/blobs/"+id+"/r?offset=2", []byte("zz"), nil); c != 409 {
		t.Fatalf("wrong offset %d", c)
	}
	ira.do("GET", "/v1/blobs/"+id+"/r", nil, &info)
	if info["have"] != float64(5) {
		t.Fatalf("after piece 1 %v", info)
	}
	if c := ira.do("PUT", "/v1/blobs/"+id+"/r?offset=5&last=1", []byte("world"), &info); c != 200 || info["done"] != true {
		t.Fatalf("last piece %d %v", c, info)
	}
	var got []byte
	if c := kabir.do("GET", "/v1/blobs/"+id, nil, &got); c != 200 || string(got) != "helloworld" {
		t.Fatalf("read back %d %q", c, got)
	}
	if c := kabir.do("PUT", "/v1/blobs/"+id+"/r?offset=0&last=1", []byte("x"), nil); c != 409 {
		t.Fatalf("someone else's id %d", c)
	}
}
