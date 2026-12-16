package main

import (
	"bufio"
	"crypto/rand"
	"encoding/base64"
	"fmt"
	"os"
	"path/filepath"
	"testing"
	"time"
)

// A snapshot as large as the live server's on 16 Dec 2026 (10,000 waiting messages, about 870 MB of text), written the
// old way, and the first start of the new server on it. Run by hand:
//
//	RELAY_BIG=/tmp/bigrelay go test -run TestBigWrite -count=1 .      (makes the file)
//	go test -c -o /tmp/relay.test . && RELAY_BIG=/tmp/bigrelay /usr/bin/time -v /tmp/relay.test -test.run TestBigOpen
func TestBigWrite(t *testing.T) {
	dir := os.Getenv("RELAY_BIG")
	if dir == "" {
		t.Skip("set RELAY_BIG to a folder")
	}
	os.RemoveAll(dir)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		t.Fatal(err)
	}
	f, err := os.Create(filepath.Join(dir, "snapshot.json"))
	if err != nil {
		t.Fatal(err)
	}
	w := bufio.NewWriterSize(f, 1<<20)
	fmt.Fprint(w, `{"seq":20000,"users":{`)
	for i := 0; i < 66; i++ {
		if i > 0 {
			fmt.Fprint(w, ",")
		}
		fmt.Fprintf(w, `"u_%d":{"id":"u_%d","created":"2026-12-01T00:00:00Z"}`, i, i)
	}
	fmt.Fprint(w, `},"idents":{},"devices":{},"sessions":{},"envs":[`)
	buf := make([]byte, 1<<20)
	rand.Read(buf)
	now := time.Now().UTC().Format(time.RFC3339Nano)
	for i := 0; i < 10000; i++ {
		n := 40_000 + (i%10)*5_000 // 40–85 KB
		if i%100 == 0 {
			n = 1_000_000 // a few as big as the largest seen (1016 KB)
		}
		if i > 0 {
			fmt.Fprint(w, ",")
		}
		fmt.Fprintf(w, `{"seq":%d,"id":"E%d","rcpt":"u_%d","sndr":"u_%d","conv":"g_x","kind":0,"loud":false,"body":"%s","created":"%s"}`,
			10000+i, i, i%27, (i+1)%66, base64.StdEncoding.EncodeToString(buf[:n]), now)
	}
	fmt.Fprint(w, `],"blobs":{}}`)
	if err := w.Flush(); err != nil {
		t.Fatal(err)
	}
	f.Close()
	st, _ := os.Stat(filepath.Join(dir, "snapshot.json"))
	t.Logf("old-style snapshot: %d MB", st.Size()>>20)
}

func TestBigOpen(t *testing.T) {
	dir := os.Getenv("RELAY_BIG")
	if dir == "" {
		t.Skip("set RELAY_BIG to a folder")
	}
	t0 := time.Now()
	st, err := OpenStore(dir)
	if err != nil {
		t.Fatal(err)
	}
	waiting := 0
	for _, l := range st.inbox {
		waiting += len(l)
	}
	t.Logf("opened in %v: %d waiting messages", time.Since(t0).Round(time.Millisecond), waiting)
	snap, _ := os.Stat(filepath.Join(dir, "snapshot.json"))
	bak, berr := os.Stat(filepath.Join(dir, "snapshot.with-bodies.bak"))
	t.Logf("snapshot now %d KB; old one kept: %v (%d MB)", snap.Size()>>10, berr == nil, func() int64 {
		if berr != nil {
			return 0
		}
		return bak.Size() >> 20
	}())
	// every body can be read back, at its full length
	var total int64
	for _, l := range st.inbox {
		for _, e := range l {
			b, err := st.body(e.Seq, nil)
			if err != nil || len(b) != e.Size {
				t.Fatalf("body of %d: err=%v len=%d size=%d", e.Seq, err, len(b), e.Size)
			}
			total += int64(len(b))
		}
	}
	t.Logf("all bodies read back: %d MB", total>>20)
}
