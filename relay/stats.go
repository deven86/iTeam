package main

// Owner-only counts for the admin panel (12 Dec 2026): how many people use iTeam through this server,
// on which phones, how many are new and active, from which phone regions and on which app versions.
// Only what the server already holds for running chats: name, join date, last seen, device platform,
// app version and the phone's region setting. No email, age or nationality is kept.

import (
	"net/http"
	"regexp"
	"sort"
	"strings"
	"time"
)

var (
	verRe    = regexp.MustCompile(`^[0-9][0-9A-Za-z.\-+ ()]{0,23}$`)
	regionRe = regexp.MustCompile(`^[A-Z]{2}$`)
)

// clientMeta reads the app version and phone region the apps send with each request (both optional).
func clientMeta(r *http.Request) (ver, region string) {
	ver = strings.TrimSpace(r.Header.Get("X-iTeam-Version"))
	if !verRe.MatchString(ver) {
		ver = ""
	}
	region = strings.ToUpper(strings.TrimSpace(r.Header.Get("X-iTeam-Region")))
	if !regionRe.MatchString(region) {
		region = ""
	}
	return
}

type statUser struct {
	ID       string     `json:"id"`
	Name     string     `json:"name"`
	Joined   time.Time  `json:"joined"`
	Seen     *time.Time `json:"seen,omitempty"`
	Platform string     `json:"platform"`
	Region   string     `json:"region,omitempty"`
	Ver      string     `json:"ver,omitempty"`
}

func (s *Server) adminStats(w http.ResponseWriter, r *http.Request, a ctxAuth) {
	st := s.st
	st.mu.Lock()
	defer st.mu.Unlock()
	if st.idents["owner:"+a.user] == "" {
		fail(w, 403, "only the owner can see this")
		return
	}
	now := time.Now().UTC()
	week, month := now.Add(-7*24*time.Hour), now.Add(-30*24*time.Hour)
	type agg struct {
		platform, region, ver string
		active                time.Time
	}
	per := map[string]*agg{}
	for _, d := range st.devices {
		g := per[d.UserID]
		if g == nil {
			g = &agg{}
			per[d.UserID] = g
		}
		if d.LastActive.After(g.active) {
			g.active = d.LastActive
			if d.Region != "" {
				g.region = d.Region
			}
			if d.Ver != "" {
				g.ver = d.Ver
			}
		}
		switch {
		case g.platform == "":
			g.platform = d.Platform
		case g.platform != d.Platform && d.Platform != "":
			g.platform = "both"
		}
	}
	total, android, ios, none, active7, new7, new30 := 0, 0, 0, 0, 0, 0, 0
	byRegion, byVer, byDay := map[string]int{}, map[string]int{}, map[string]int{}
	users := make([]statUser, 0, len(st.users))
	for _, u := range st.users {
		total++
		g := per[u.ID]
		su := statUser{ID: u.ID, Name: u.Name, Joined: u.Created, Seen: u.Seen, Platform: "none"}
		last := u.Created
		if u.Seen != nil && u.Seen.After(last) {
			last = *u.Seen
		}
		if g != nil {
			su.Platform, su.Region, su.Ver = g.platform, g.region, g.ver
			if g.active.After(last) {
				last = g.active
			}
		}
		switch su.Platform {
		case "android":
			android++
		case "ios":
			ios++
		case "both":
			android++
			ios++
		default:
			none++
		}
		if last.After(week) {
			active7++
		}
		if u.Created.After(week) {
			new7++
		}
		if u.Created.After(month) {
			new30++
			byDay[u.Created.Format("2006-01-02")]++
		}
		if su.Region != "" {
			byRegion[su.Region]++
		} else {
			byRegion["?"]++
		}
		if su.Platform == "android" || su.Platform == "both" {
			if su.Ver != "" {
				byVer[su.Ver]++
			} else {
				byVer["?"]++
			}
		}
		users = append(users, su)
	}
	sort.Slice(users, func(i, j int) bool { return users[i].Joined.After(users[j].Joined) })
	if len(users) > 2000 {
		users = users[:2000]
	}
	writeJSON(w, 200, map[string]any{
		"total": total, "android": android, "ios": ios, "noDevice": none,
		"active7": active7, "new7": new7, "new30": new30,
		"byRegion": byRegion, "androidVersions": byVer, "newByDay": byDay, "users": users, "at": now,
	})
}
