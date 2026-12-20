package main

// Where does the time go? Set RELAY_PPROF=127.0.0.1:6060 in the server's settings and Go's standard profiler answers
// on that address — on the server itself only (reach it through SSH). It is off unless that setting is there, and an
// address that is not this machine's own is refused, so it can never be opened to the internet by a typing mistake.

import (
	"log"
	"net"
	"net/http"
	"net/http/pprof"
	"time"
)

func startProfiler(addr string) {
	if addr == "" {
		return
	}
	host, _, err := net.SplitHostPort(addr)
	if ip := net.ParseIP(host); err != nil || ip == nil || !ip.IsLoopback() {
		log.Printf("RELAY_PPROF must be an address of this machine, like 127.0.0.1:6060 — the profiler stays off")
		return
	}
	m := http.NewServeMux()
	m.HandleFunc("/debug/pprof/", pprof.Index)
	m.HandleFunc("/debug/pprof/profile", pprof.Profile)
	m.HandleFunc("/debug/pprof/trace", pprof.Trace)
	m.HandleFunc("/debug/pprof/symbol", pprof.Symbol)
	srv := &http.Server{Addr: addr, Handler: m, ReadHeaderTimeout: 10 * time.Second}
	go func() {
		if err := srv.ListenAndServe(); err != nil {
			log.Printf("profiler: %v", err)
		}
	}()
}
