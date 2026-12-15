# iTeam roadmap — requested 27 Nov 2026 (Devendra)
Rule: whatever iOS has, Android must have too (full UI/UX). Android look: violet, rounded cards,
group-task cards (ref: task app), graphs with card effect (ref: Zenvest).

## Batch 1 (27 Nov) — done
- [x] Chats: "waiting to sync" moved to Settings; replaced by latest 10 unseen activities (tap = open, next one slides in)
- [x] iOS + Android TestFlight/APK with relay bridge, Violet Android look

## Batch 2 — notifications & speed (27 Nov: push live, instant media, link fix, presence done)
- [x] Apple push from relay (needs APNs .p8 key: Key ID + Team ID) → instant iPhone alerts for Android messages
- [ ] Android: instant FCM (done) — verify on device
- [x] Media: send instantly as a preview, full photo/document downloads only when tapped (both)
- [x] Online dot (red, as requested) + last seen + now playing in chat header — Android parity

## Batch 3 — backup + adding people (both)
- [x] Android encrypted backup & restore (Google Drive / any "Save to" app), daily auto backup
- [x] Paste-link add iPhone⇄Android (fix), Nearby across platforms, QR (works)
- [x] Share a contact (Recommend a contact on Android, tap to add)
- [x] Group join consent: "members can see and add you; private messages only after they're added"
- [x] @mention suggestions in groups (both)
- [x] Broadcast list (up to 200 people)

## Batch 4 — Android dashboards (match iOS)
- [x] Tasks dashboard with violet group-task cards + weekly chart
- [x] Attendance dashboard  - [x] Finance + violet tiles in all modules
- [x] Android Settings: Google wording; backup to Google Drive / other

## Batch 5 — modules
- [x] Attendance: admin daily QR (new every day), punch in/out by scanning, selfie (both)
- [x] Tasks yearly repeat with reminders: 1 month, 15 days, 1 week, 1 day, 1 hour before; after expiry 1 day,
      daily till renewed, 1 week, 15 days, 1 month — multi-select
- [x] X and O real-time (board checks every 2 s on both)
- [x] Above mini: last seen / online now / recent activity strip (scroll or tabs, tappable)

## Batch 6 — onboarding
- [x] Appearance setup step
- [x] "How to add members" step

## Batch 7 — 27 Nov list
- [x] Attendance: punch-in AND punch-out selfie kept; owner sets "keep photos" (default 60 days), auto-delete daily (both)
- [x] Android activity strip above chats (like iPhone)
- [x] iOS chat list: tighter spacing; mini between Chats/Rooms and the filters; add-person icon instead of scanner
- [x] Gym (iOS): manual walk/run/cycle entry; walk that "disappeared" fix; body tests from iLife (full)
- [x] Mind: keep music playing when phone locks (background audio), Live Activity timer, ask to turn on Focus/DND, manual meditation entry
- [x] Recently asked questions (FAQ) in Settings
- [x] Group join: show "members (incl. future) can see/add you; private chat only after they add you" — check exact wording at accept
- [x] Invite to iTeam (share sheet + link) everywhere
- [ ] (needs relay update) Crush: secret hearts, counter + "revealed" list with both timestamps, match blast (18+ only, private)
- [ ] Referral badges (5 active users / 1, 3, 10 active teams) — no cash; count only active users
- [x] Smart "recommend iTeam" prompts (first task done, group made, project finished, 1 week active) — once each
- [x] "Has iTeam helped?" → share / invite team / App Store review (Apple's review prompt)
- [ ] Referral analytics on our server (invites, opens, joins, active users/team, teams from referrals, 7/30-day retention, K = new active teams per team)
- [x] Attendance QR scan code re-check
- [x] Digital business card with team-invite QR
- [x] "Made with iTeam" footer on all PDFs/shares (switch off per export) + "Continue this work in iTeam" link
- [x] iTeam Moments (iOS; Android later) (milestones, project done, monthly recap, anniversary, welcome, streaks)
- [ ] Rooms: welcome/sample posts — must be clearly labelled "iTeam Team / sample", NOT fake users (Apple 1.1.6 / 5.6)
- [x] Trademark check (no "WhatsApp"/Apple marks in name, icon, screenshots, ads)

## Batch 8 — 27–29 Nov (small first, then big)
### Step 1 — small fixes
- [x] Reinstalled user can't receive messages (stale saved chat key) — re-add clears it (both)
- [x] Android: links clickable + preview; recommendation "Add" button clickable
- [x] Android: Recommend contact in ＋ menu
- [x] Attendance owner setting: QR type Live 30 s / Today / Both
- [x] Attendance: punch photos viewable by admin (Android detail + iOS)
- [x] Attendance: admin changes logged with admin's name in group ("marked present by X")
- [x] Rename button opens photo picker (fix)
- [x] Archive: tapping arrow/module crashes (fix)
- [x] Stock: "Issued to" → pick iTeam user; Builder CRM → pick iTeam user
- [x] Admin adding Android user as employee — invite never arrives (fix)
- [x] Update available banner (App Store / APK version check)
### Step 2 — medium
- [x] Attachments open on tap + "Open case file / documents" freeze (Law, Building & infra, machines, vakalatnama)
- [x] After backup/restore: chats show only "hi", profile photo missing (fix restore)
- [x] Android attendance employee detail page (days present/absent, in/out times + photos) like iOS
- [x] Attendance visits: employee asks admin approval to go out during work hours
- [x] Tasks: add / remove members of a group task after creating it (both)
- [x] Resign from company (removed from all modules); owner "remove from all modules"; archive company (both)
- [x] Android backgrounds: photo wallpaper, colours, themes (like iOS)
- [x] Permissions screen at start (notifications, camera, location, photos, contacts) + later in Settings
- [x] Delete messages/photos/videos to free iCloud space
- [x] Owner panel: search user, ban with reason shown to the user
### Step 3 — big
- [x] Backup: compress; choose all / photos / videos / text; other cloud providers
- [x] New modules: Research; Laundry (in Home)

## Next batch (from "Generate units" PDF, 29 Nov) — waiting for more items from Devendra
- [ ] Builder › Generate units: add Toilet type; "Other" lets you type a custom type name
- [ ] Builder survey: a clear label on every field so each number is understandable
- [ ] Owner panel: search by unique user code; show each user's photo; show email / Apple ID (relay address if "Hide my email")
- [ ] Settings › My details: photo on top, details below
- [ ] Builder & Infra: people added to a project team get a line in their chat; check every other "added to …" place too
- [ ] Hindi + Marathi: remaining ~1,680 phrases (488 done)

## Pipeline — Attendance: Punch Audit Log + Health check (added 15 Dec 2026, both iOS + Android)
Why: staff (e.g. college users) report "punching not working / showing absent", "punched out 1 minute after punch-in", and "everyone shows Late". These are silent logic/config faults, not crashes, so nothing tells us what went wrong.
- [ ] **Punch log** — record EVERY punch attempt (success and failure) on the phone: phone time vs trusted time (relay/NTP), time zone, QR type (Live 30 s / Today) and QR age, scan result, selfie ok, GPS accuracy + distance from office (vs radius), app foreground/background, permissions, battery saver, sync state, result + reason code
- [ ] **"Why" on every status** — store how each day's status was worked out, e.g. "Late: duty 9:00 + 15 min grace, punch 9:22 by phone clock (phone 7 min fast)"; admin taps a status to see it
- [ ] **Attendance Health (admin)** — automatic flags: punch-out within 5 min of punch-in (double scan / toggle), >50% of staff late or absent on one day (rule / duty-time problem), phone clock >2 min off, punch saved on phone but not synced, GPS accuracy poor or outside radius, repeated failed scans
- [ ] **"Report a problem" button** on the punch screen — sends the last 20 log entries to the admin instead of WhatsApp complaints
- [ ] **Correction request** via Approvals — employee asks "mark present 9:05, machine/app fault", admin approves with note (already logged as "marked present by X")
- [ ] Use trusted time for punches, not only the phone clock (phone clock can be changed or wrong)
- [ ] Logs stay on device, sync to company admins only; auto-delete with the "keep photos" period
Check first (likely causes): duty time + grace (default 15) per company; second scan within minutes being taken as punch-out; phone clock / time zone; unsynced punches showing absent on admin side.

## Big projects (need a plan + your OK first)
- [ ] In-app voice/video calls on our server (WebRTC + TURN; server bandwidth cost grows with use)
- [ ] Web app
- [x] Feature map FEATURES.md
- [ ] Hindi + Marathi: system done (l10n/ table → iOS String Catalog + Android assets); batch 1 of ~12 translated (setup, chats, settings). Next: remaining ~1,975 phrases, then phrases with numbers/names in them
- [ ] Later: all Indian languages + French, German, Russian, etc.

## Last
- [ ] App Store submission (after testing)
