package main

import (
	"fmt"
	"testing"
	"time"
)

// 23 Dec 2026: a second device nobody opened for more than 14 days does not keep collected messages on the server;
// one opened 13 days ago still does; and a person whose only device is idle keeps everything.
func TestIdleDeviceDoesNotHoldMessages(t *testing.T) {
	s, hs, _ := newTestServer(t, t.TempDir())
	phone := login(t, hs.URL, "asha", "a-phone", "android", "")
	tablet := login(t, hs.URL, "asha", "a-tablet", "android", "")
	b := login(t, hs.URL, "bala", "b1", "android", "")
	age := func(c *client, days int) {
		s.st.mu.Lock()
		d := *s.st.devices[c.dev]
		d.LastActive = time.Now().Add(-time.Duration(days) * 24 * time.Hour)
		s.st.write("device", d)
		s.st.mu.Unlock()
	}
	waiting := func(user string) int {
		s.st.mu.Lock()
		defer s.st.mu.Unlock()
		return len(s.st.inbox[user])
	}
	round := func(tag string) {
		for i := 0; i < 3; i++ {
			b.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": fmt.Sprintf("ID-%s-%d", tag, i), "rcpt": phone.user, "conv": "c", "body": []byte("hi")}}}, nil)
		}
		var in auditLane
		phone.do("GET", "/v1/inbox?lanes=1&lane=live&limit=200", nil, &in)
		_, top := auditIDs(in)
		phone.do("POST", "/v1/ack", map[string]any{"upTo": top, "bulk": 0, "lanes": true}, nil)
	}
	age(tablet, 13)
	round("a")
	if n := waiting(phone.user); n != 3 {
		t.Fatalf("tablet opened 13 days ago: %d waiting, want 3 kept for it", n)
	}
	age(tablet, 15)
	round("b")
	if n := waiting(phone.user); n != 0 {
		t.Fatalf("tablet unused for 15 days: %d still waiting, want 0", n)
	}
	// Only device, idle: nothing is removed.
	for i := 0; i < 2; i++ {
		phone.do("POST", "/v1/send", map[string]any{"envelopes": []map[string]any{{"id": fmt.Sprintf("ID-c-%d", i), "rcpt": b.user, "conv": "c", "body": []byte("hi")}}}, nil)
	}
	age(b, 20)
	s.st.mu.Lock()
	s.cleanUserLocked(b.user, time.Now())
	s.st.mu.Unlock()
	if n := waiting(b.user); n != 2 {
		t.Fatalf("a person whose only device is idle lost messages: %d waiting, want 2", n)
	}
}
