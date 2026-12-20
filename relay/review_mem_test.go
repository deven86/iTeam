package main

import "runtime"

type runtimeMem = runtime.MemStats

func readMem(m *runtime.MemStats) { runtime.ReadMemStats(m) }
func gc()                         { runtime.GC(); runtime.GC() }
