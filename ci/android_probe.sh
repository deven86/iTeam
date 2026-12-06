#!/bin/bash
# Android walk-through in an emulator (run by .github/workflows/android-probe.yml).
# Installs the test build, starts it in sample mode with no internet, takes a picture at every step and keeps the
# crash log. A screen that crashes or freezes is written down and the walk goes on from the next screen.
set -u
PKG=com.jondhale.iteam.next
ACT=com.jondhale.iteam.MainActivity
APK=$(ls android/app/build/outputs/apk/debug/*.apk | head -1)
OUT=probe_android; mkdir -p "$OUT"
echo "apk: $APK" | tee "$OUT/result.txt"
adb install -g -r "$APK" >> "$OUT/result.txt" 2>&1 || { cat "$OUT/result.txt"; exit 1; }
adb shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || true
adb shell settings put system screen_off_timeout 1800000 >/dev/null 2>&1 || true
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb logcat -c

start() { adb shell am start -n "$PKG/$ACT" --ez probe true --ei from "$1" >/dev/null 2>&1; }
ack()   { adb shell "run-as $PKG sh -c 'echo $1 > files/probe_ack.txt'" >/dev/null 2>&1; }
step()  { adb shell "run-as $PKG cat files/probe_step.txt" 2>/dev/null | tr -d '\r'; }

last=""; same=0; crashes=0; frozen=0; shots=0
start 0
SECONDS=0
while [ $SECONDS -lt 1500 ]; do
  sleep 0.7
  pid=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r')
  cur=$(step)
  n=${cur%% *}; name=${cur#* }
  case "$n" in ''|*[!0-9]*) n="" ;; esac
  if [ -z "$pid" ]; then
    crashes=$((crashes + 1))
    echo "CRASH  step ${n:-?} ${name:-(before the first step)}" | tee -a "$OUT/result.txt"
    adb logcat -d -b crash > "$OUT/crash_${n:-start}.txt" 2>/dev/null
    adb logcat -d -t 400 > "$OUT/log_at_crash_${n:-start}.txt" 2>/dev/null
    adb logcat -c
    [ $crashes -gt 30 ] && { echo "too many crashes, stopping" | tee -a "$OUT/result.txt"; break; }
    start $(( ${n:--1} + 1 )); sleep 4; last="$cur"; same=0      # wait for a new step, not the one that crashed
    continue
  fi
  [ -z "$n" ] && { same=$((same + 1)); [ $same -gt 120 ] && { echo "never started" | tee -a "$OUT/result.txt"; break; }; continue; }
  if [ "$cur" != "$last" ]; then
    last="$cur"; same=0
    [ "$name" = "END" ] && { echo "END reached" | tee -a "$OUT/result.txt"; break; }
    sleep 1.6                                   # let the screen draw
    file=$(printf '%03d' "$n")_$(echo "$name" | tr ' /' '__').png
    adb exec-out screencap -p > "$OUT/$file" 2>/dev/null && shots=$((shots + 1))
    echo "ok     step $n $name" >> "$OUT/result.txt"
    ack "$n"
  else
    same=$((same + 1))
    if [ $same -gt 45 ]; then                   # half a minute on one step: frozen (or a system "not responding" box)
      frozen=$((frozen + 1))
      echo "FROZEN step $n $name" | tee -a "$OUT/result.txt"
      adb exec-out screencap -p > "$OUT/frozen_$(printf '%03d' "$n").png" 2>/dev/null
      adb logcat -d -t 400 > "$OUT/log_at_freeze_$n.txt" 2>/dev/null
      adb shell am force-stop "$PKG"; sleep 1
      start $(( n + 1 )); sleep 4; last="$cur"; same=0
    fi
  fi
done
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null

# Is everything still there after the app is closed and opened again? (The store is written in the background.)
sleep 2
adb shell am force-stop "$PKG"; adb logcat -c; sleep 1
start 9999; sleep 9
adb logcat -d -s PROBE > "$OUT/restart.txt" 2>/dev/null
a=$(grep "store at end: " "$OUT/logcat.txt" | tail -1 | sed 's/.*store at end: //' | tr -d '\r')
b=$(grep "store at start: " "$OUT/restart.txt" | tail -1 | sed 's/.*store at start: //' | tr -d '\r')
if [ -n "$a" ] && [ "$a" = "$b" ]; then echo "KEPT after closing and reopening: $a" | tee -a "$OUT/result.txt"
else echo "LOST after closing and reopening: before [$a] after [$b]" | tee -a "$OUT/result.txt"; fi
grep -E "PROBE|FATAL EXCEPTION|AndroidRuntime|ANR in" "$OUT/logcat.txt" | tail -n 400 > "$OUT/probe_lines.txt" || true
echo "pictures: $shots · crashes: $crashes · frozen: $frozen · seconds: $SECONDS" | tee -a "$OUT/result.txt"
exit 0
