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
# The emulator's own home screen app sometimes stops answering on a slow machine; its "isn't responding" box would
# cover the pictures. Such boxes are hidden (iTeam's own crashes and freezes are still caught: see below).
adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1 || true
adb shell settings put global anr_show_background 0 >/dev/null 2>&1 || true
# Three buttons at the bottom (Back, Home, Recents), as most Samsung phones have: a form's Save button must stay above them.
adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton >/dev/null 2>&1 || true
adb shell cmd overlay disable com.android.internal.systemui.navbar.gestural >/dev/null 2>&1 || true
sleep 3
echo "android: $(adb shell getprop ro.build.version.release | tr -d '\r') (sdk $(adb shell getprop ro.build.version.sdk | tr -d '\r')) · nav: $(adb shell settings get secure navigation_mode | tr -d '\r') (0 = three buttons)" | tee -a "$OUT/result.txt"
adb logcat -c

# ONLY="module_legal,finance": a design check of just those screens (no button pressing, no restart check).
ONLY="${ONLY:-}"
start() { if [ -n "$ONLY" ]; then adb shell am start -n "$PKG/$ACT" --ez probe true --ei from "$1" --es only "$ONLY" >/dev/null 2>&1; else adb shell am start -n "$PKG/$ACT" --ez probe true --ei from "$1" >/dev/null 2>&1; fi; }
ack()   { adb shell "run-as $PKG sh -c 'echo $1 > files/probe_ack.txt'" >/dev/null 2>&1; }
step()  { adb shell "run-as $PKG cat files/probe_step.txt" 2>/dev/null | tr -d '\r'; }

# JUST="office_map": one quick pressing check only (see below); the long walk through every screen is skipped.
JUST="${JUST:-}"
walk() {
last=""; same=0; crashes=0; frozen=0; shots=0; up=0; t0=0
start 0
SECONDS=0
while [ $SECONDS -lt 1500 ]; do
  sleep 0.7
  pid=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r')
  cur=$(step)
  n=${cur%% *}; name=${cur#* }
  case "$n" in ''|*[!0-9]*) n="" ;; esac
  # Android takes a moment to start the app: no process in the first 25 s after a start is not a crash.
  if [ -n "$pid" ]; then up=1; elif [ $up -eq 0 ] && [ $((SECONDS - t0)) -lt 25 ]; then continue; fi
  if [ -z "$pid" ]; then
    crashes=$((crashes + 1))
    echo "CRASH  step ${n:-?} ${name:-(before the first step)}" | tee -a "$OUT/result.txt"
    adb logcat -d -b crash > "$OUT/crash_${n:-start}.txt" 2>/dev/null
    adb logcat -d -t 400 > "$OUT/log_at_crash_${n:-start}.txt" 2>/dev/null
    adb logcat -c
    [ $crashes -gt 30 ] && { echo "too many crashes, stopping" | tee -a "$OUT/result.txt"; break; }
    start $(( ${n:--1} + 1 )); sleep 4; last="$cur"; same=0; up=0; t0=$SECONDS      # wait for a new step, not the one that crashed
    continue
  fi
  [ -z "$n" ] && { same=$((same + 1)); [ $same -gt 120 ] && { echo "never started" | tee -a "$OUT/result.txt"; break; }; continue; }
  if [ "$cur" != "$last" ]; then
    last="$cur"; same=0
    [ "$name" = "END" ] && { echo "END reached" | tee -a "$OUT/result.txt"; break; }
    sleep 1.6                                   # let the screen draw
    adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1 || true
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
      start $(( n + 1 )); sleep 4; last="$cur"; same=0; up=0; t0=$SECONDS
    fi
  fi
done
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null
if [ -n "$ONLY" ]; then
  grep -E "PROBE|FATAL EXCEPTION|AndroidRuntime" "$OUT/logcat.txt" | tail -n 200 > "$OUT/probe_lines.txt" || true
  rm -f "$OUT/logcat.txt"
  echo "design check · pictures: $shots · crashes: $crashes · frozen: $frozen · seconds: $SECONDS" | tee -a "$OUT/result.txt"
  exit 0
fi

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
}
[ -z "$JUST" ] && walk

# ---- Part 2: press real buttons (make a record, add to it, edit it, make a PDF) ---------------------------------
ui()    { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb exec-out cat /sdcard/ui.xml > "$OUT/ui.xml" 2>/dev/null; }
shot()  { adb exec-out screencap -p > "$OUT/press_$1.png" 2>/dev/null; }
alive() { [ -n "$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r')" ]; }
press() {   # press "words" [which]
  ui
  if grep -q "isn't responding" "$OUT/ui.xml" 2>/dev/null; then   # a system box over the screen: answer "Wait"
    w=$(python3 ci/ui_find.py "$OUT/ui.xml" "Wait"); [ -n "$w" ] && adb shell input tap $w; sleep 1; ui
    grep -q "iTeam" "$OUT/ui.xml" && grep -q "isn't responding" "$OUT/ui.xml" && echo "ANR: iTeam not responding" | tee -a "$OUT/result.txt"
  fi
  xy=$(python3 ci/ui_find.py "$OUT/ui.xml" "$1" "${2:-0}"); n=0
  while [ -z "$xy" ] && [ $n -lt 4 ]; do   # not on the screen: look further down the page
    adb shell input swipe 540 1500 540 700 250; sleep 0.8; ui; xy=$(python3 ci/ui_find.py "$OUT/ui.xml" "$1" "${2:-0}"); n=$((n+1)); done
  if [ -n "$xy" ]; then adb shell input tap $xy; echo "pressed  $1" >> "$OUT/result.txt"
  else echo "NOT FOUND to press: $1" | tee -a "$OUT/result.txt"; shot "missing_$(echo "$1" | tr -c 'A-Za-z0-9' '_')"
       echo "   on screen: $(grep -o 'text="[^"]*"\|content-desc="[^"]*"' "$OUT/ui.xml" | grep -v '=""' | cut -d'"' -f2 | head -40 | tr '\n' '|')" >> "$OUT/result.txt"; fi
  sleep 1.3
}
seen()  {   # looks on the screen, then further down the page (lists sit under the summary and the guide)
  ui; n=0
  while ! python3 ci/ui_find.py "$OUT/ui.xml" "$1" >/dev/null && [ $n -lt 5 ]; do adb shell input swipe 540 1500 540 700 250; sleep 0.8; ui; n=$((n+1)); done
  if python3 ci/ui_find.py "$OUT/ui.xml" "$1" >/dev/null; then echo "seen     $1" >> "$OUT/result.txt"; else echo "NOT SEEN: $1" | tee -a "$OUT/result.txt"; shot "notseen_$(echo "$1" | tr -c 'A-Za-z0-9' '_')"; fi
}
typed() { adb shell input text "$1"; sleep 0.8; }
open_page() { adb shell am force-stop "$PKG"; adb logcat -c; adb shell am start -n "$PKG/$ACT" --ez probe true --es page "$1" >/dev/null 2>&1; sleep 7; }
check() { if alive; then echo "still running after: $1" >> "$OUT/result.txt"; else echo "CRASH during: $1" | tee -a "$OUT/result.txt"; adb logcat -d -b crash > "$OUT/crash_press_$(echo "$1" | tr -c 'A-Za-z0-9' '_').txt" 2>/dev/null; fi; }

# ---- JUST=office_map: the whole-screen pages, on their own (quick) -----------------------------------------------
# Attendance → Rules & settings → "Choose the office on a map": opened for a company with no office, moved, the office
# set, opened again, and opened with no internet. The map's pictures come from the internet, so the internet is turned
# on for this and off again. Then every other whole-screen page: top, bottom (the last rows must clear the buttons
# bar) and a question opened from one of them (it must slide up above the page).
if [ "$JUST" = "office_map" ]; then
  back() { adb shell input keyevent KEYCODE_BACK; sleep 0.9; }
  down() { adb shell input swipe 540 1700 540 500 200; sleep 0.7; }
  echo "--- office map ---" >> "$OUT/result.txt"
  adb shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || true; sleep 8
  echo "internet: $(adb shell ping -c 1 -W 4 unpkg.com 2>&1 | grep -c '1 received\|1 packets received')" >> "$OUT/result.txt"
  open_page company
  press "Rules & settings"; sleep 1
  press "Choose the office on a map"; sleep 14; shot m1_map_no_office; check "opening the map (no office saved)"
  ui; cp "$OUT/ui.xml" "$OUT/ui_map.xml"
  if python3 ci/ui_find.py "$OUT/ui.xml" "Set the office here" >/dev/null; then echo "seen     Set the office here" >> "$OUT/result.txt"; else echo "NOT SEEN: Set the office here" | tee -a "$OUT/result.txt"; fi
  adb shell input swipe 540 1100 300 850 500; sleep 2.5; shot m2_map_moved; check "moving the map"
  press "Set the office here"; sleep 1.5; shot m3_office_set; check "setting the office"
  press "Choose the office on a map"; sleep 12; shot m4_map_with_office; check "opening the map (office saved)"
  back; sleep 1; shot m5_closed_map
  adb shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || true; sleep 4
  adb shell am force-stop "$PKG"; adb shell "run-as $PKG rm -rf cache" >/dev/null 2>&1 || true     # no kept copy of the map
  open_page company
  press "Rules & settings"; sleep 1
  press "Choose the office on a map"; sleep 11; shot m6_map_no_internet; check "opening the map with no internet"
  ui; if python3 ci/ui_find.py "$OUT/ui.xml" "The map needs internet" >/dev/null; then echo "seen     The map needs internet" >> "$OUT/result.txt"; else echo "NOT SEEN: The map needs internet" | tee -a "$OUT/result.txt"; fi
  echo "--- whole-screen pages ---" >> "$OUT/result.txt"
  open_page company
  press "Meera Joshi"; sleep 1; shot p1_person; down; down; down; shot p1b_person_bottom; check "a person's page"; back
  open_page company
  press "Rules & settings"; sleep 1; shot p2_rules; press "Close this company"; sleep 1; shot p2b_rules_question; check "a question over the rules page"; back
  sleep 0.5; shot p2c_rules_bottom; back
  press "Working hours"; sleep 1; shot p3_working_hours; check "working hours"; back
  press "Leaderboard"; sleep 1; shot p4_leaderboard; check "leaderboard"; back
  shot p4b_back_on_company
  open_page finance
  press "Finance Pro"; sleep 1; shot p5_finance_pro; down; down; down; down; shot p5b_finance_pro_bottom; check "Finance Pro"; back
  open_page finance
  press "Loan & EMI calculator"; sleep 1; shot p6_emi; down; down; down; down; down; down; shot p6b_emi_bottom; check "EMI calculator"; back
  open_page khata
  press "Counter sale"; sleep 1; shot p7_counter_sale; down; down; shot p7b_counter_sale_bottom; check "counter sale"; back
  adb logcat -d > "$OUT/logcat.txt" 2>/dev/null
  grep -E "PROBE|FATAL EXCEPTION|ANR in|chromium" "$OUT/logcat.txt" | tail -n 120 > "$OUT/probe_lines.txt" || true
  rm -f "$OUT/logcat.txt"
  echo "office map check done" | tee -a "$OUT/result.txt"
  exit 0
fi

# ---- JUST=new10dec: the three things added on 10 Dec 2026, looked at once (quick) ------------------------------
# A trail connection disconnected (and shown as "Disconnected"), the tips pop-up with Yes → the steps, and a work on
# today's roster opened to its punch-in part. The camera itself is not pressed here.
if [ "$JUST" = "new10dec" ]; then
  back() { adb shell input keyevent KEYCODE_BACK; sleep 0.9; }
  echo "--- new on 10 Dec ---" >> "$OUT/result.txt"
  open_page tasks; shot n1_tasks
  press "Call the supplier"; sleep 1.5; shot n2_task
  seen "Disconnect a connection"; shot n3_trail
  press "Disconnect a connection"; sleep 1; shot n4_cut_list; check "opening the disconnect list"
  press "Disconnect" -1; sleep 1; shot n5_cut_ask; check "asking before disconnecting"
  press "Disconnect" -1; sleep 2.5; shot n6_cut_done; check "disconnecting a connection"
  seen "Disconnected"; shot n7_trail_after
  open_page tips; sleep 3; shot n8_tip; check "showing a tip"
  seen "Play X and O"
  press "Yes, show me"; sleep 1; shot n9_tip_steps; check "opening the steps of a tip"
  seen "Pick a contact"
  press "Close"; sleep 0.8
  open_page tips; sleep 3
  press "Share iTeam"; sleep 1.5; shot n10_tip_share; check "opening the share popup from a tip"
  open_page roster; sleep 1; shot n11_roster
  press "10:00 AM – 12:00 PM"; sleep 1.5; shot n11b_roster_person      # Everyone → that person's day
  press "Site visit Kalyan"; sleep 1.5; shot n12_roster_work; check "opening a work on the roster"
  seen "Punch in: take a photo"; shot n13_roster_punch
  adb logcat -d > "$OUT/logcat_press.txt" 2>/dev/null
  grep -E "FATAL EXCEPTION|AndroidRuntime" "$OUT/logcat_press.txt" | head -20 >> "$OUT/result.txt" || true
  echo "--- new on 10 Dec done ---" | tee -a "$OUT/result.txt"
  exit 0
fi

# ---- JUST=heavy: a store as big as a busy company's phone (16 Dec 2026) ------------------------------------------
# Fills the store (600 contacts with photos, 8,000 messages, 52,000 records), saves it, closes the app and opens it
# again: how long the save and the opening take, whether everything is still there, and whether the screen answers.
if [ "$JUST" = "heavy" ]; then
  echo "--- heavy ---" >> "$OUT/result.txt"
  adb shell am start -n "$PKG/$ACT" --ez probe true --ei heavy 1 --es page chats >/dev/null 2>&1
  n=0; while [ $n -lt 150 ]; do h=$(adb shell "run-as $PKG cat files/probe_heavy.txt" 2>/dev/null | tr -d '\r'); [ -n "$h" ] && break; sleep 2; n=$((n+1)); done
  echo "${h:-HEAVY: no result after 300 s}" | tee -a "$OUT/result.txt"
  adb shell "run-as $PKG ls -la files" 2>/dev/null | grep "data" >> "$OUT/result.txt"
  for round in 1 2; do
    adb shell am force-stop "$PKG"; adb logcat -c; sleep 1
    adb shell am start -W -n "$PKG/$ACT" --ez probe true --es page chats 2>/dev/null | grep -E "TotalTime|WaitTime" | tr '\n' ' ' | sed "s/^/start $round (first picture on screen): /" | tee -a "$OUT/result.txt"; echo >> "$OUT/result.txt"
    sleep 1; shot "h${round}_1s_after_start"
    n=0; while [ $n -lt 90 ]; do o=$(adb logcat -d -s PROBE 2>/dev/null | grep "store opened in" | tail -1 | sed 's/.*store opened/store opened/' | tr -d '\r'); [ -n "$o" ] && break; sleep 1; n=$((n+1)); done
    echo "start $round: ${o:-the store did not open within 90 s}" | tee -a "$OUT/result.txt"
    adb logcat -d -s PROBE 2>/dev/null | grep "store at start" | tail -1 | sed 's/.*store at start/   holds/' | tr -d '\r' | tee -a "$OUT/result.txt"
    sleep 6; shot "h${round}_chats"; check "opening with a large store (start $round)"
    # the screen must answer while the big store is being saved: press around
    adb shell input tap 540 1200; sleep 2; shot "h${round}_tap"; adb shell input keyevent KEYCODE_BACK; sleep 1
    adb shell input swipe 540 1500 540 600 200; sleep 1; shot "h${round}_scrolled"
    adb logcat -d -s PROBE 2>/dev/null | grep "READS after" | tail -1 | sed 's/.*READS after/   chats: reads after/' | tr -d '\r' | tee -a "$OUT/result.txt"
  done
  adb logcat -d > "$OUT/logcat_press.txt" 2>/dev/null
  # The heaviest screens, each opened on its own with the large store: what they read, and whether they answer.
  for pg in attendance stock finance builder tasks; do
    adb shell am force-stop "$PKG"; adb logcat -c; adb shell am start -n "$PKG/$ACT" --ez probe true --es page $pg >/dev/null 2>&1
    sleep 17; shot "h3_page_$pg"; check "opening $pg with a large store"
    adb shell input swipe 540 1500 540 700 200; sleep 2
    adb logcat -d -s PROBE 2>/dev/null | grep "READS after" | tail -1 | sed "s/.*READS after/   $pg: reads after/" | tr -d '\r' | tee -a "$OUT/result.txt"
    adb logcat -d >> "$OUT/logcat_press.txt" 2>/dev/null
  done
  grep -E "FATAL EXCEPTION|AndroidRuntime|ANR in $PKG|OutOfMemory" "$OUT/logcat_press.txt" | head -20 >> "$OUT/result.txt" || true
  grep -c "ANR in $PKG" "$OUT/logcat_press.txt" | sed 's/^/times the app stopped answering (ANR): /' | tee -a "$OUT/result.txt"
  echo "--- heavy done ---" | tee -a "$OUT/result.txt"
  exit 0
fi

# ---- JUST=reqattach: Stock → Raise requirement has "Attach photos or papers" (11 Dec 2026, quick) -------------------
if [ "$JUST" = "reqattach" ]; then
  echo "--- reqattach ---" >> "$OUT/result.txt"
  open_page stock; sleep 20; open_page stock; shot r1_stock
  press "Raise"; sleep 1.5; shot r2_form; check "opening the raise form"
  seen "Attach photos or papers"; seen "Take photo"; seen "Choose files"
  adb shell input swipe 540 1500 540 900 300; sleep 1; shot r3_form_bottom
  adb logcat -d > "$OUT/logcat_press.txt" 2>/dev/null
  grep -E "FATAL EXCEPTION|AndroidRuntime" "$OUT/logcat_press.txt" | head -20 >> "$OUT/result.txt" || true
  echo "--- reqattach done ---" | tee -a "$OUT/result.txt"
  exit 0
fi

# ---- JUST=festive: the Christmas and New Year Home theme on several clocks (quick) --------------------------------
# ---- JUST=playcut: the Play version (built with ITEAM_PLAY=1) must show nothing medical -----------------------------
if [ "$JUST" = "playcut" ]; then
  echo "--- playcut ---" >> "$OUT/result.txt"
  clear_box() { for k in 1 2 3; do ui; grep -q "isn.*t responding" "$OUT/ui.xml" || return 0; w=$(python3 ci/ui_find.py "$OUT/ui.xml" "Close app"); [ -n "$w" ] && adb shell input tap $w; sleep 2; done; }
  look() {   # look <name>: reads the whole page while scrolling down and writes any medical word it finds
    : > "$OUT/words_$1.txt"
    for k in 0 1 2 3 4 5 6 7; do ui; [ $k -lt 4 ] && shot "c_$1_$k"; grep -o 'text="[^"]*"' "$OUT/ui.xml" | grep -v 'text=""' >> "$OUT/words_$1.txt"; adb shell input swipe 540 1600 540 600 300; sleep 0.8; done
    sort -u -o "$OUT/words_$1.txt" "$OUT/words_$1.txt"; n=$(wc -l < "$OUT/words_$1.txt")
    bad=$(grep -iE 'clinic|doctor|patient|medicine|prescri|vaccin|diagnos|"care"|ilife|💊|🩺' "$OUT/words_$1.txt" | tr '\n' ' ')
    if [ -n "$bad" ]; then echo "MEDICAL on $1: $bad" | tee -a "$OUT/result.txt"; else echo "clean    $1 ($n texts read)" | tee -a "$OUT/result.txt"; fi; check "$1"; }
  open_page plain; sleep 25; clear_box; open_page hub; clear_box; look hub
  for p in store myday kids gym care doctor clinic; do open_page $p; clear_box; look $p; done
  open_page hub; clear_box; press "Settings"; look settings
  adb logcat -d > "$OUT/logcat_press.txt" 2>/dev/null
  grep -E "FATAL EXCEPTION" "$OUT/logcat_press.txt" | head -20 >> "$OUT/result.txt" || true
  echo "--- playcut done ---" | tee -a "$OUT/result.txt"
  exit 0
fi

# ---- JUST=play: pictures for the Play Store listing, and Rooms: rules, report, block, unblock ---------------------
if [ "$JUST" = "play" ]; then
  echo "--- play ---" >> "$OUT/result.txt"
  adb shell settings put global sysui_demo_allowed 1 >/dev/null 2>&1
  demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null 2>&1; }
  demo enter; demo clock -e hhmm 1000; demo network -e airplane hide; demo network -e wifi show -e level 4 -e fully true; demo battery -e level 100 -e plugged false; demo notifications -e visible false
  open_page() { adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/$ACT" --ez probe true --ez pretty true --es page "$1" >/dev/null 2>&1; sleep 7; clear_box; }
  clear_box() { for k in 1 2 3; do ui; grep -q "isn.*t responding" "$OUT/ui.xml" || return 0; w=$(python3 ci/ui_find.py "$OUT/ui.xml" "Close app"); [ -n "$w" ] && adb shell input tap $w; sleep 2; done; }
  open_page plain; sleep 25; clear_box
  for p in chats chat team tasks attendance company finance legal societies events meetings crm; do open_page $p; sleep 2; shot "s_$p"; check "page $p"; done
  open_page room; sleep 1; shot r1_rules; press "I am 18 or older and I agree to these rules"; press "Continue"; sleep 2; shot r2_after_rules
  press "Continue"; sleep 7; shot r3_room; check "the room"
  press "⋮" 2; shot r4_menu; press "Spam or scam"; shot r5_reason
  press "Only block"; sleep 2; shot r6_blocked; check "blocking"
  open_page roomlist; sleep 1; shot r7_list; press "Unblock"; shot r8_unblocked; check "unblocking"
  open_page roomdm; sleep 1; shot r9_private; press "Report / Block"; shot r10_private_menu; check "private chat"
  adb logcat -d > "$OUT/logcat_press.txt" 2>/dev/null
  grep -E "FATAL EXCEPTION|AndroidRuntime" "$OUT/logcat_press.txt" | head -20 >> "$OUT/result.txt" || true
  echo "--- play done ---" | tee -a "$OUT/result.txt"
  exit 0
fi

if [ "$JUST" = "festive" ]; then
  echo "--- festive ---" >> "$OUT/result.txt"
  open_page plain; sleep 25
  for d in 2026-12-25T08:30:00 2026-12-25T21:30:00 2026-12-31T23:59:30 2027-01-01T11:00:00 2027-01-05T21:00:00 2027-01-16T09:00:00; do
    n=$(echo "$d" | tr -c 'A-Za-z0-9\n' '_'); open_page "festive:$d"; sleep 3; shot "f_${n}_a"; sleep 8; shot "f_${n}_b"; check "festive $d"
    if [ "$d" = "2026-12-31T23:59:30" ]; then sleep 4; shot "f_${n}_c"; sleep 8; shot "f_${n}_d"; sleep 5; shot "f_${n}_e"; check "midnight"; fi
  done
  adb logcat -d > "$OUT/logcat_press.txt" 2>/dev/null
  grep -E "FATAL EXCEPTION|AndroidRuntime" "$OUT/logcat_press.txt" | head -20 >> "$OUT/result.txt" || true
  echo "--- festive done ---" | tee -a "$OUT/result.txt"
  exit 0
fi

# ---- JUST=designs: Loom, Living Glass, Shape and Calm, by day and by night (26 Dec 2026) ----------------------------
if [ "$JUST" = "designs" ]; then
  echo "--- designs ---" >> "$OUT/result.txt"
  clear_box() { for k in 1 2 3; do ui; grep -q "isn.*t responding" "$OUT/ui.xml" || return 0; w=$(python3 ci/ui_find.py "$OUT/ui.xml" "Close app"); [ -n "$w" ] && adb shell input tap $w; sleep 2; done; }
  open_page plain; sleep 25; clear_box
  # By day with the movement on, by night with it off (the switch in Android's own settings), so both are run.
  for l in loom living shape calm; do for n in false true; do
    [ $n = false ] && adb shell settings put global animator_duration_scale 1 || adb shell settings put global animator_duration_scale 0
    open_look() { adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/$ACT" --ez probe true --ez pretty true --es look $l --ez dark $n --es page "$1" >/dev/null 2>&1; sleep 7; clear_box; }
    tm=day; [ $n = true ] && tm=night
    for p in ${ONLY:-today chats team tasks chatlist appearance finance}; do [ $n = true ] && [ $p = finance ] && continue; [ $n = true ] && [ $p = appearance ] && continue; open_look $p; sleep 2; shot "d_${l}_${tm}_$p"; check "$l $tm $p"
      case $p in chatlist|tasks) adb shell input swipe 540 1700 540 500 300; sleep 2; shot "d_${l}_${tm}_${p}2";; esac; done
  done; done
  adb logcat -d > "$OUT/logcat_press.txt" 2>/dev/null
  grep -E "FATAL EXCEPTION|AndroidRuntime" "$OUT/logcat_press.txt" | head -20 >> "$OUT/result.txt" || true
  echo "--- designs done ---" | tee -a "$OUT/result.txt"
  exit 0
fi

# ---- JUST=wonders: the "Wonders of the World" Home screen theme (quick) ------------------------------------------
# Each of the ten scenes held on its own, the whole-day preview (two pictures, six seconds apart), and the chat list
# with the theme behind it (the scene for the emulator's clock).
if [ "$JUST" = "wonders" ]; then
  echo "--- wonders ---" >> "$OUT/result.txt"
  open_page wonderhome; sleep 25          # the first start makes the sample records; wait for it once
  for i in 1 2 3 4 5 6 7 8 9 10; do open_page wonder$i; sleep 2; shot "w$(printf %02d $i)"; check "scene $i"; done
  open_page wondertour; sleep 3; shot w11_tour_a; sleep 6; shot w12_tour_b; check "the whole-day preview"
  open_page wonderhome; sleep 3; shot w13_home; check "the chat list with the theme"
  adb logcat -d > "$OUT/logcat_press.txt" 2>/dev/null
  grep -E "FATAL EXCEPTION|AndroidRuntime" "$OUT/logcat_press.txt" | head -20 >> "$OUT/result.txt" || true
  echo "--- wonders done ---" | tee -a "$OUT/result.txt"
  exit 0
fi

echo "--- pressing buttons ---" >> "$OUT/result.txt"
adb shell settings put secure show_ime_with_hard_keyboard 0 >/dev/null 2>&1 || true     # no on-screen keyboard over the buttons
open_page legal
press "New matter"; shot a1_new_matter
press "@edit"; typed "Pressed%smatter"
press "Save"; check "saving a new matter"
seen "Pressed matter"; shot a2_matter_saved
press "Pressed matter"; shot a3_matter_open
press "Hearing"; shot a4_add_hearing
press "@edit"; typed "Arguments"
press "Save"; check "saving a hearing"
seen "Arguments"; shot a5_hearing_saved
press "Edit"; shot a6_edit_matter
press "Save"; check "saving an edited matter"
seen "Pressed matter"
press "Connect to a meeting"; shot a7_connect; check "opening Connect"
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 1
shot a8_back_on_module; seen "Pressed matter"

open_page lawdiary
press "PDF"; sleep 3; shot b1_cause_list_pdf; check "making the cause list PDF"
seen "Send in an iTeam chat"
press "Cancel"

open_page khata
press "New customer"; press "@edit"; typed "Pressed%scustomer"; press "Save"; check "saving a customer"
seen "Pressed customer"; shot c1_customer_saved

# Written to disk? Close, reopen, look again.
sleep 2; open_page legal
seen "Pressed matter"; shot d1_after_reopen
# ---- Part 3: open the forms and inner pages (pictures for the design check and the guide book) ------------------
back()  { adb shell input keyevent KEYCODE_BACK; sleep 0.9; }
form()  { press "$1"; sleep 0.6; shot "$2"; check "opening $2"; back; }     # press a button, picture the form, close it
echo "--- forms ---" >> "$OUT/result.txt"
open_page attendance; shot f01_attendance_home
form "Apply leave" f02_leave_form
form "Request a visit" f03_visit_form
press "Punch in"; sleep 3; shot f04_punch_in; check "punching in"; back
open_page attendance; shot f05_after_punch
open_page company
form "Meera Joshi" f06_person
form "Add person" f07_add_person
form "Rules & settings" f08_rules
form "Working hours" f09_working_hours
form "Leaderboard" f10_leaderboard
open_page finance
press "Income" -1; sleep 0.6; shot f11_income_form; check "opening the income form"; back
press "Expense" -1; sleep 0.6; shot f12_expense_form; check "opening the expense form"; back
press "Finance Pro"; sleep 1; shot f31_finance_pro; check "opening Finance Pro"; back
press "Loan & EMI calculator"; sleep 1; shot f32_emi_calculator; check "opening the EMI calculator"; back
open_page stock
press "Cement (OPC 53)"; sleep 1; shot f13_stock_item; check "opening a stock item"; form "Stock entry" f14_stock_entry; back
open_page stock
form "New item" f15_new_item
form "Raise" f16_raise_requirement
open_page crm; form "New lead" f17_new_lead
open_page builder; form "New project" f18_new_project
open_page societies; form "New society" f19_new_society
open_page gym; form "Add person" f20_gym_person
open_page meetings; form "Schedule" f21_schedule_meeting
open_page events; form "New event" f22_new_event
open_page procurement; form "New purchase requisition" f23_new_requisition
open_page khata; form "Counter sale" f24_counter_sale
open_page tasks; shot f25_tasks
open_page chat; shot f26_chat; press "Attach"; sleep 0.6; shot f27_chat_attach; back
open_page profile; shot f28_my_details
# The keyboard: is the box being typed in, and the Save button, still in view above it?
adb shell settings put secure show_ime_with_hard_keyboard 1 >/dev/null 2>&1 || true
open_page legal
press "New matter"; press "@edit" 2; sleep 2.5; shot f29_keyboard_over_form; check "typing with the keyboard open"
adb shell input text "Thane"; sleep 1; shot f30_keyboard_typed
back; back
adb shell settings put secure show_ime_with_hard_keyboard 0 >/dev/null 2>&1 || true
echo "--- forms done ---" >> "$OUT/result.txt"

adb logcat -d > "$OUT/logcat_press.txt" 2>/dev/null
grep -E "FATAL EXCEPTION|AndroidRuntime" "$OUT/logcat_press.txt" | head -20 >> "$OUT/result.txt" || true
echo "--- pressing done ---" | tee -a "$OUT/result.txt"
exit 0
