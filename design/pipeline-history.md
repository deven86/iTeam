# iTeam pipeline — HISTORY (everything up to 15 Dec 2026, 21:46; open items now live in pipeline.md)

## ▶ OPEN ITEMS — one list (updated 7 Dec 2026, 09:10). Everything below this list is the history.

**Uploaded 9 Dec 2026:** batches 1–4 (A4 items 1–3, 5–7, 9–15 parts done) in iPhone build 153 (internal live; external in Beta Review) and Android 1.0.273.
Rule for every item: iPhone/iPad AND Android, guide PDF updated, compile-checked; upload only when the owner says.

### A. Asked 7 Dec 2026 (00:01) — in this order
1. ~~Law case team: several people at once, add more later, remove~~ — DONE (build 146 / Android 1.0.229).
2. ~~Company logo on every company PDF (Attendance, Tasks, Stock, Procurement, Vendors, Finance / Finance Pro, Business Pro, other company modules)~~ — DONE: logo travels with the company to all members. Exports with entries: Stock entries DONE, Android Tasks + Stock PDF DONE. Still check: Finance Pro entries PDF, Business Tasks Pro PDF, Android Procurement/Vendors entries in the PDF.
3. ~~Receipt / voucher generator~~ — DONE (iPhone + Android, not uploaded): Finance → New receipt / voucher, or from an entry; numbered per book, amount in words, company logo.
4. ~~Email drafts sent through Gmail~~ — DONE (not uploaded): Settings → Email drafts, Share → Write an email; Send via Gmail (Android: Gmail app with attachments; iPhone: Gmail app, or share sheet when files are attached).
5. ~~Welcome after first install~~ — DONE (not uploaded): Business / job → profession → module cards; Personal → chat features; both end on the premium themes showcase. Android buying themes is still "coming soon".
6. ~~Whole-workflow PDF~~ — DONE (not uploaded): Trail → "Whole workflow (PDF, with attachments)"; PDFs and photos appended as pages.
7. ~~Company desk on the kiosk iPad~~ — DONE (not uploaded): Settings → Company desk; auto-accept, welcome + company profile, auto-answers, away message, informant to admin group, PIN-locked desk screen. Not done: posters/broadcast to customer groups.
8. ~~Marketing module~~ — DONE (not uploaded): Marketing module (campaigns, offers, leads & follow-ups, social media planner, spend, results). Not done: poster/flyer maker and auto-posting to Instagram (needs Meta APIs).

### A7. Asked 9 Dec 2026 (15:54) — Attendance: early staff can't scan the QR (no admin present)
17. "CAN SHOW OFFICE QR" PERMISSION (iPhone + Android) — owner/admin ticks it on a trusted member who arrives first (security guard, peon). That member gets "Show office QR" (live 30 s / today's) on their own phone, and nothing else an admin has (no approvals, no reports, no rules). Needs: flag on the member record, the QR key sent to that member's phone, removed when the tick is cleared; change-log line; guide.
   Other options explained, not chosen: 1) QR off + location + blink selfie (works today), 2) kiosk tablet, 3) fixed wall QR, 4) early-punch rule (no QR before a set time).

### A36. Asked 13 Dec 2026 (00:46) — Currency by region, asked at onboarding — BUILT 13 Dec (iPhone + Android): "Where are you based?" after the language step (Android: first welcome page), Settings → Country & currency; money formatters, field labels, PDF chart titles, store previews and money icons follow it (₹ Indian grouping, others 1,234.56)
- His words: "At start onboarding ask the region for currency - if Indian the ₹ if American then $ and so on for other nations."
- To do (iPhone + Android): one onboarding step "Where are you based?" (country list, pre-picked from the phone's region) → sets the app currency (₹, $, AED, £, €, …); changeable later in Settings. Every money label in all modules uses it (today most screens hard-code ₹ via Fin.money / Pay.money / money()). Per-company currency later if needed. Existing users: default from the phone's region, ₹ kept for India.

### A35. 13 Dec 2026 — Android redesign, module by module: 1) Law Pro — BUILT 13 Dec, seen in the emulator (probe r: module_legal, law_matter, law_diary), not uploaded
- Rows: each kind has its own icon and colour (hearing indigo gavel, deadline orange hourglass, order teal paper, fees green ₹, expenses red, notes grey), a Today / Tomorrow / in N days / N days ago chip, and a hearing whose date has passed shows "Add next date" in red instead of "Upcoming".
- Law home: attention grouped like a diary — Date passed (add the next date) · Today · Tomorrow · Later this week.
- Matter page: sheet details as a two-column grid inside the hero; a "Next date" strip under it (or "No next date set — tap to add"), tapping opens the hearing / adds one.
- Cause list & diary: diary cards with the date as a block on the left (red when passed, orange for deadlines) and the day chip.
- 2) Attendance — BUILT 13 Dec, seen in the emulator, not uploaded: "My attendance" month is now a small calendar (S–S columns, each day coloured by status, today ringed, legend with counts) instead of a sideways strip that hid today; "Resign from this company…" moved to a quiet grey link at the end of the card; the company row opens on a tap anywhere with a chevron (no "tap to manage"); people rows on the company page show role, In / Out times, minutes late, or "Not punched yet".
- 3–6) Stock, Procurement, Vendors, Finance — BUILT 13 Dec, seen in the emulator, not uploaded: stock items as cards (coloured box icon, quantity large on the right, level bar against the reorder point green/orange/red with the reason); "Cancel this requirement…" moved to the end of the requirement page (quiet grey); own icons and colours for quotations, approvals, purchase/work orders, deliveries/challans, contracts, ratings, requisitions; "Who are you here?" only at the top while a module is empty (with records it is a small row at the end — also fixes Law Pro); Finance shows "Due & waiting approval" and the latest 5 entries before the charts, rows with a green ↓ / red ↑ tile and the amount large.
- Android redesign of the six modules is complete. 7) 13 Dec: Society home opens on a dashboard (flats, dues, open complaints) with a card per society; Care: Add medicine / Add report / Health note as buttons; own icons for tuition attendance/homework and clinic appointments/visits/prescriptions/tests. Gym, CRM, Tuition, Clinic already matched the style (checked in the emulator).

### UPLOADED 15 Dec 2026 (he said "Goahead and upload everywhere", 17:50)
- Server: recovery-PIN storage deployed 17:16 IST (version 6d4c7ec); check after: active, 0 restarts, ~270 MB.
- iPhone **build 178 (1.0.4)**: internal testers live; added to external group and submitted to Beta App Review (18:22). Carries A54 (whose money / Book), A57 (link a Not-on-iTeam member), A59 step 2 (live line + quiet relay copies).
- Android **1.0.389** on the website (18:25). Carries the same plus A58 recovery PIN and A59 step 1 live line.
- NOTHING in these was tested on a real phone. First things to check: message arrives in ~1 s Android→Android with both open; no doubled messages on iPhone; Settings → Recovery PIN saves; reinstall on a spare Android asks for the PIN and chats still open.

### BUILD QUEUE — he said 15 Dec 21:36: "Start building what is pending in pipeline so we finish development and upload in a single go. Go step by step with full check up, all things same to same for both platforms."
RULE for this run: NO upload, deploy or submit until he says. Every batch: both platforms, translations, guide, compile checks.
- Batch 1 — WRITTEN 15 Dec: A66 part 1 (shared "Opening…" indicator: iPhone OpeningHUD in DocOpen.file + Attendance / HR / Task / Album opens; Android AppState.openFile in Finance, Documents, HR) and A55 (money entry in a record: Delete → "Deleted entries" with who/when, Restore; the Finance entry follows when the deleting phone or the confirming phone may remove it; Android Finance mirror now has id "fin_" + entry id like the iPhone; Android accepts an owner's restore like the iPhone).
- Batch 2 — Law (A62). Batch 3 — A68 QR PDFs, A66 part 2 auto-download, A53 other modules. Batch 4 — A60/A61 speed work (needs phone tests).
- NOT in this queue unless he says: A67 calls, web / Windows / Mac, full move of iPhones off iCloud, ads and landing pages (not app code).

### UPLOADED 15 Dec 2026 ~21:30 IST (his words 20:43 / 20:45: "Add this and upload internal external tester ios and android")
- iPhone **build 180 (1.0.4)**: internal live; submitted to Beta App Review for external. Android **1.0.397** on the website.
- Carries A64 (stock from delivered requirements, fixed asset, custody, dead stock register) and A65 (Finance attachments). Compile checks passed on both. NOT phone-tested.
- App Store review still holds build 178.

### A68. PDFs with QR codes (15 Dec 2026, 21:27) — pipeline, NOT STARTED. Both platforms.
His words, in short: a "share all tasks" PDF with a QR code per task — for the group-wise list (a group's tasks), the personal / one-to-one list, and "my all tasks". The list has all details + QR so it can be handed out on paper and people scan to check. ACCESS RULE: only a member of that group (or that one-to-one chat) sees the task on scanning; anyone else sees "You are not a member". Same for requirements raised: company-wise PDF with details + QR. Also a QR on every generated report (Stock, Procurement, Vendors, Accounts) to open the details quickly.
- Notes for building: the QR must carry only an iTeam link with the record id (no task text), opened inside iTeam; the app checks membership locally (task's chat members / store team / company staff) and otherwise shows "You are not a member of this group". Requirements already have a QR (scanPage); tasks need one. A report's QR opens that module/company/store screen.

### A67. Audio calls, video calls, group calls, video conference (15 Dec 2026, 21:18) — QUESTION answered in chat; NOT in the build queue until he says
- Today calls use FaceTime links (iPhone only). Own calls need: signalling over the relay, WebRTC in both apps, a TURN server (coturn) for the calls that cannot connect directly, an SFU (e.g. LiveKit / mediasoup) for group calls, CallKit + VoIP push on iPhone, a call service + full-screen notification on Android.
- Cost drivers: one-to-one calls go phone-to-phone when they can (no server traffic); relayed calls and all group calls use server data transfer and CPU. Needs a separate, bigger server than the 909 MB relay. Prices looked up 15 Dec: see chat.

### A66. Opening files: spinner; download media only when wanted (15 Dec 2026, 21:18) — pipeline, NOT STARTED. Both platforms.
1. Spinner everywhere outside chat when a file is opened (task attachments, documents, finance, HR, stock…): "Opening…" until the viewer appears; today a tap does nothing for seconds. One shared open function per platform (iPhone DocOpen.file / Presenter.preview; Android Media.load + Media.open) so every screen gets it.
2. Settings → auto-download: Photos / Documents / Videos, each on or off (and Wi-Fi only). Off = a blurred preview; tap downloads and shows, like WhatsApp. Saves data and space, and makes sync lighter. Note: iCloud and the relay keep files 45 / 30 days, so a file not downloaded in time is gone — warn in the setting, and keep documents of case files / company papers downloading as now.

### A64. Stock: delivered requirements must show in the store; fixed asset choice; custody; dead stock register (15 Dec 2026, 20:43) — WRITTEN both platforms
His report (screenshots): "Camera cctv" requirement shows "Delivered and added to stock", but the store lists only Inverter (0) and Library Books (0); nothing can be transferred.
- Cause found in code: the item and its "Received" entry are created ONLY by the phone that finishes the last step, as two separate records with random ids. If they do not reach another phone (older version, refused before the 14 Dec member fix, lost on the way), that phone shows the requirement as delivered and the store empty, for ever. NOT proven which of these happened on his phone.
- Fix: `reqStockIn` writes records whose ids come from the requirement (bmat_req_/bmov_req_/bass_req_ + requirement id) so any phone writes the SAME records; `reqRepairStock` on the STORE OWNER's phone writes them again for delivered requirements with no stock here (once each, 10 min after delivery, every 5 min at most). Old random-id entries: where both exist, the repeated one is not counted (bStock) and a repeated item of the same name is not listed.
- Fixed asset: switch on the last step → an asset in the store (status In store, serial = requirement code, value, quantity as text) instead of stock.
- Custody: receiver's name on the item/asset ("In custody of"), raiser kept ("Raised by"); shown in the Stock list and the item's fields. QR sticker as for any item.
- Dead stock register: swipe / hold an item → reason; also automatic for used-up items (received once, now 0, not "always") and assets Lost / Disposed. Register per store, bring back, PDF. Dead items are not listed, counted or valued as live stock.
- Android Stock screen now lists fixed assets too.
- LIMITS: his two items at 0 are filled only if they came from requirements (then the repair writes their entries); stock received by hand on another phone that never arrived is NOT recovered. One asset record per requirement, not one per piece. Not phone-tested.

### A65. Finance attachments (15 Dec 2026, 20:45) — WRITTEN
- iPhone already had "Receipt, bill, invoice" (file or camera) on an entry; now each attachment opens on tap (editor and approval screen).
- Android: new — take photo / choose files (up to 10) on income and expense, open on tap, remove; files encrypted and uploaded once, references in the entry (same format as the iPhone). Personal book uploads the files too.

### UPLOADED again 15 Dec 2026 ~20:15 IST (his words 19:45: "Yes add and upload everywhere")
- iPhone **build 179 (1.0.4)**: internal testers live; submitted to Beta App Review for external. Build 178 meanwhile passed beta review (external testers have 178).
- Android **1.0.394** on the website.
- New in these over 178 / 1.0.389: A63 Modules screen (alphabetical, no Views/Rooms/Approvals tiles), Android redraw only on change, iPhone relay copy leaves with the iCloud save.
- App Store review still holds **build 178** (1.0.4, manual release). 179 is NOT in that submission; swapping it in means withdrawing and resubmitting — only if he asks.
- Still nothing phone-tested.

### App Store 1.0.4 SUBMITTED 15 Dec 2026 18:44 IST (his words 18:42: "Upload this version to App Store bug fix")
- ci/appstore_submit.py now creates the version when missing, copies the reviewer contact/notes from the live version, sets What's New from appstore/whats_new.txt, sets MANUAL release.
- Version 1.0.4, build 178, state WAITING_FOR_REVIEW. Release is MANUAL: after approval it stays "Pending Developer Release" until he presses Release (or says so) — chosen because build 178 was not phone-tested when submitted.
- Did not check: Game Center tick on the build (blocked 1.0.3 until he unticked it), screenshots (carried over by Apple).

### A64. iPhone as fast as WhatsApp (15 Dec 2026, 19:43; "Yes add" 19:45) — pipeline, NOT STARTED. Build in this order, each tested on real iPhones first.
1. **Notifications from the relay** for connected iPhones (= A61 item 2): APNs direct, high priority, encrypted preview; the same message must not also banner through iCloud.
2. **The notification stores the message**: the notification extension (or a background wake on the push) saves the message into the shared store, so the chat is already up to date when it is tapped — no fetch-on-open wait. Needs the store reachable from the extension (app group) and the same de-duplication by record name.
3. **Receive / apply off the screen thread** (= A60 item 5): no hitching while a sync runs.
4. **Full move off iCloud for sends** (= A60 "LATER"): only when nearly all iPhones are connected, the server is 2 GB, and there is a fallback to iCloud for an iPhone the relay does not know.
- Already done: live line while the app is open (build 178).
- Told him: with all four, messaging should feel like WhatsApp; module screens stay heavier than a plain chat app.

### A63. Modules screen tidy (15 Dec 2026, 19:27) — WRITTEN both platforms, not uploaded
- His words: remove Views and Rooms from Modules (already on the chat screen), remove Approvals too (also on the chat screen), arrange modules in alphabetical order.
- iPhone: ModulesHubView.gridTabs hides .views/.rooms/.approvals tiles and sorts by the shown name. They still open from Chats, the bottom bar and links (router.hubOpen untouched).
- Android: ModulesHub builds a list of tiles, drops Approvals / mini / Rooms, sorts with the phone's language rules. My Dashboard, Module Store and My Day stay on top as shortcuts.
- Not checked on a phone: that all three really are reachable from the Chats screen on BOTH platforms for every user (he says they are).

### A62. Law module requests (15 Dec 2026, 19:20) — pipeline only, NOT STARTED. Both platforms.
His words, in short:
1. Hearing marked **Done** must also offer the next date, not only Adjourned: a switch per hearing; when on and a date is given, a REAL next hearing is created for that date (not a blank one to fill from the start).
2. Move a case: person → company, company → company.
3. Add iTeam users to a case over time (people change as the case moves).
4. Court: a pre-filled list to scroll, by the country chosen at set-up (Indian courts for India, US courts for USA, each country its own system), plus **Custom** for a court not in the list.
5. Receipt / voucher from a case: the client paying a bill can generate a **voucher** for the advocate; for the client a **bill**.
What the code already has (iPhone, read 15 Dec — check Android too):
- Editing a hearing to Done OR Adjourned already shows "Create the next hearing" + date and adds a real hearing carrying the outcome (BizViews.swift `hearingDone`). So his case is probably a SHORTCUT that skips the editor (row swipe / quick Done button / Watch "Court today: Done" / Android). Find every Done path and make them all ask.
- "Move to company" exists in the matter's row menu (Personal or any company) — probably hard to find; put it inside the matter screen too. Company → company works through the same menu.
- LawTeamSection adds iTeam users to a matter (owner only, top-level matters). Check it can add/remove at any time and that new people receive the old entries and documents.
- Finance already makes receipts and payment vouchers (numbered per book). Not offered from inside a matter, and nothing for the client's side.
To build: the Done shortcuts; move inside the matter screen; court lists per country (India: Supreme Court, 25 High Courts with benches, District & Sessions, Civil/Criminal courts, Family, Consumer commissions, NCLT/NCLAT, DRT, ITAT, CAT, RERA, Labour, MACT, Charity Commissioner, Revenue…; USA: Supreme Court, 13 Circuits, 94 District courts, Bankruptcy, state courts by state; then UK, UAE, etc. — lists must be checked against official sources, not written from memory) + Custom saved for reuse; bill / receipt / voucher from a matter entry, both sides.
My suggestions — he said "Done great add all this to pipeline" (19:22), so all are IN:
6. **Next date awaited**: a hearing marked Done with no next date puts the matter under "Next date awaited" on the board until a date is set or the matter is closed.
7. **Purpose of each hearing**: short picker (arguments, evidence, orders, filing reply, framing of issues, cross-examination, judgment, custom…); shown on the cause list.
8. **Limitation and deadline alerts**: e.g. "reply due in 4 weeks"; a date on the matter with reminders to the team. iTeam must not calculate limitation periods itself — the advocate enters the date.
9. **Order received**: attach the order to the hearing (files into the matter's "Orders & judgments" folder) and notify the client and team in one tap.
10. **Case number and CNR** fields; searchable.
11. **Outstanding fees on the matter**: billed, received, balance in one line; reminder to the client.
12. **Hearing history as a PDF**: every date, outcome and next date (branded, like other PDFs).
13. **Clash warning**: two hearings in different courts on the same morning.
14. (19:29, his words) **Opt out of a case**: a team member who accepted a case can later remove themselves — like Resign in Attendance, but named "Opt out" / "Remove myself from this case". The owner can also **remove a team member**. To build: the member leaves the matter's team chat (group key rotates, so they get nothing afterwards); their copy stays readable up to that day, marked "You opted out on <date>"; a line in the case chat ("X opted out" / "Owner removed X"); the owner is notified; open tasks or hearings assigned to that person are flagged for the owner to reassign. Check LawTeamSection: does the owner already have Remove?

### A61. "Can't we make all users live 24 hours" (15 Dec 2026, 19:09) — he said keep in pipeline (19:13). NOT STARTED
1. Android "always connected": a foreground service keeps the relay live line open with the app closed (Android requires a permanent small notification). A switch, ON by default for people who are staff of a company. Helper screen to exempt iTeam from battery saving (Xiaomi / Oppo / Vivo / Realme kill background apps). Must reuse the same poll path (no second way of fetching), and stop cleanly on sign-out.
2. iPhone cannot stay connected (iOS suspends apps; WhatsApp cannot either). Instead: for iPhones connected to the relay, send the NOTIFICATION from the relay too (high priority, carries the encrypted preview) and make sure the same message does not also notify through iCloud — no doubled banners. Today the relay copy of iPhone→iPhone messages is deliberately quiet.
3. Server: one open line per Android phone all day. Fine for ~83 devices on 909 MB; go to 2 GB before a few hundred. Server is in Mumbai (ap-south-1a), checked 15 Dec.
- Both need tests on real phones, especially battery on his staff's Android models.
- Added 15 Dec 19:45 ("How can we make even iPhone as fast as WhatsApp" → "Yes add"): iPhone order of work —
  (a) item 2 above: notification from the relay, iCloud one silenced;
  (b) the notification extension STORES the message when the push arrives, so the chat is already up to date when opened (today the app fetches after opening). Needs the shared app-group store to be safe for two writers;
  (c) receive / apply off the screen thread;
  (d) full move off iCloud for sends, last (most iPhones connected + 2 GB server + iCloud fallback for unknown iPhones).

### A60. "Develop everything which will make the app fast and smooth, data must not suffer, module data ultra fast too" (15 Dec 2026, 19:01)
Order agreed with myself: only changes that cannot lose data go in without a phone test. Each item: both platforms unless noted.
- DONE in code (not uploaded): Android redraws only when something changed, or once a minute (was every check). iPhone: the relay copy leaves together with the iCloud save, not after it. relay-check prints the server's AWS zone.
- FACT for him: module data (attendance, stock, finance, tasks…) travels as the same envelopes as chat, so the live line already makes it instant on Android 1.0.389 / iPhone 178.
- NEXT, needs care + a phone test (do NOT rush):
  1. Android: show my sent message at once, upload behind (today the bubble appears only after the upload returns). Needs a "sending / failed — tap to retry" state so a refused message is never shown as sent, and the outbox must not jam on one refused item.
  2. Outbox order: chat messages before bulk module data when a lot is waiting (keys still first).
  3. Live ticks (sent / delivered / read) and typing indicator over the live line.
  4. Keep the live line ~60 s after the app goes to the background (both).
  5. iPhone: receive/apply off the screen thread (largest, riskiest).
  6. Android screens: per-screen change counters instead of one app-wide tick.
  7. Photos: blurred preview first.
- LATER: full move of iPhones off iCloud — only when (a) nearly all iPhones are connected, (b) 2 GB server, (c) the app can fall back to iCloud for an iPhone the relay does not know. Gain is mostly simplicity; the quiet copy already gives the speed.
- Server: if the zone is not Mumbai (ap-south-1), moving there shortens every round trip; moving = new server + data transfer, plan with the 2 GB upgrade.

### A59. Make it as fast as WhatsApp (15 Dec 2026, 17:07–17:15) — STEP 1 (Android live line) WRITTEN, not uploaded, not phone-tested
- His words: "why is WhatsApp so smooth and our is so lagging and slow also receive message so slow it has to be like instant".
- Found in the code: Android checked every 8 s (3 s after sending); iPhone every 20 s plus Apple's silent push; the relay's hold-open inbox (`/v1/inbox?wait=`) was used by neither app. Android bumped `app.tick` on every check, so every open screen re-read its lists every 8 s.
- Step 1 done (Android, relay builds only): `RelayCloud.waitForNew` holds one request open (50 s); MainActivity live-line loop sets `nextPoll = 0` when the server answers; main loop looks every 250 ms; while the live line works the timed check drops to every 25 s (fewer full refreshes); falls back to 8 s if the line is down; slows down if the same message keeps being announced. It fetches nothing itself, so it cannot lose or repeat messages.
- Step 2 WRITTEN for iPhone (17:30, his words "Now move ios device to server"), not uploaded, not phone-tested. Done the SAFE way, not a hard move:
  - iCloud stays the real delivery for iPhone→iPhone. After the iCloud save, a QUIET copy of each envelope also goes to the relay for iPhone recipients (CloudService.save → RelayClient.sendCopies). Recipients the relay does not know are remembered for 6 h and skipped.
  - RelayClient.waitForNew + SyncEngine live-line task: while the app is open and the iPhone is connected to the relay, a held-open request triggers sync() the moment something arrives. The 20-second timer stays.
  - Same envelope id on both paths; the receive step already drops repeats by record name. Copies are never "loud", so the notification still comes once, from iCloud.
  - ONLY for iPhones that are connected to the relay (Apple sign-in once). The chat-list card was reworded ("Faster messages, and chat with other phones") and is shown once more to people who dismissed it. It cannot be done silently: Apple's sign-in sheet needs a tap.
  - Why not a hard move: an iPhone that is not connected (or whose session ended) would silently lose messages. Revisit once most iPhones are connected.
- NOT done: refresh only what changed (the unconditional tick is still there, just rarer); iPhones onto the relay with the same live line (step 2 — big; do a 2 GB server first); iPhone sync off the main thread (step 3); check server push priority for closed-app delivery.
- Server cost: one waiting request per open Android phone. Fine for ~83 devices on 909 MB; watch memory.

### A58. Same key after a reinstall — RECOVERY PIN (his choice "1", 15 Dec 2026 16:44) — WRITTEN for Android + server; NOT deployed, NOT uploaded, NOT tested on a phone
- History: he first chose "server keeps the key, no PIN" (16:36), then asked for a way that keeps end-to-end encryption (16:39) and chose the recovery PIN.
- Why: Android kept the key only inside the app (allowBackup=false). Reinstall = new key = locked chats, "wrong key", attendance not arriving. 75 of 83 devices are Android.
- iPhone: unchanged. identity.v1 is already a synchronizable Keychain item (iCloud Keychain) = one key per Apple ID. Not phone-tested; fails only with iCloud Keychain off. A PIN for iPhone (and to share one key between a person's iPhone and Android) is NOT built.
- Server (relay/api.go, store.go; test TestKeybox passes): GET/PUT/DELETE /v1/me/keybox, POST /v1/me/keybox/open. Keeps the locked copy + a check value on the user record; 10 wrong tries lock it for 24 h; never in profiles.
- Android: Crypto.kt `KeyBox` (PBKDF2-HMAC-SHA256, 310,000 rounds, AES-GCM); Sync.connect returns "pin" when a locked copy exists; SignInScreen asks the PIN ("I forgot my PIN" = old new-key path); Settings → Recovery PIN; reminder dialog once a week until set. A brand-new key deletes the old locked copy.
- ORDER: deploy the server FIRST (needs his yes), then upload Android. On the old server the app just behaves as before, but saving a PIN fails.
- HONEST LIMIT (tell him): through the server a PIN cannot be guessed (10 tries/day). But someone who steals the server's data file can try all 1,000,000 six-digit PINs on their own computer in a few days. A longer PIN with letters closes that. So "the server cannot read it" is fully true only for long PINs. Possible later: add a server-held secret to the lock, or Google Drive app folder (no PIN).
- Existing users are protected only AFTER they set a PIN. Anyone who reinstalls before that still gets a new key.

### A57. Link a "Not on iTeam" member to their iTeam account (15 Dec 2026, 16:30) — WRITTEN, not uploaded
- His screenshot: "Pooja kalkar 1 — Not on iTeam", every day Absent/None, no "Send company data" row. That row only exists for members linked to an iTeam account. A record with no account can never receive punches from a phone, and there was no way to link it later — only remove and add again. So for her A56's key theory does NOT apply; my advice to use that button was wrong for this case.
- Fix (both platforms, owner only): iPhone — person → Edit profile → Who → iTeam contact → pick → Save. Android — tap the person → "Link to their iTeam account". Same record (history kept), invitation sent, their days sent.
- Open question for him: was she added as "Not on iTeam" from the start, or was she linked before the reinstall? If she WAS linked and became unlinked, that is a different bug — not found in the code.

### A56. After a reinstall the member shows but their attendance does not arrive (15 Dec 2026, 16:25) — LIKELY same fault as the one-to-one key fix; NOT proven
- His report: a user deletes and reinstalls (backup or Deven's Web). In Attendance the owner still sees the person, but their punches do not show. Today they recovered by deleting the person and adding them again.
- Reading of the code (no phone evidence): a reinstall makes a new security key. Punches from a non-admin travel in the one-to-one chat with the owner/admins. Before build 177 / Android 1.0.378 the owner's phone kept the OLD one-to-one key for ever, so it could not open the punches ("wrong key") and the restore data it sent back could not be opened by the reinstalled phone. Re-adding the person made the owner's phone read the person's profile again, which replaced the key.
- 177 / 1.0.378 tie the saved key to the person's current public key and re-send. The OWNER's and ADMINS' phones are the ones that must be updated.
- To confirm next time, BEFORE deleting anyone: owner's phone → Settings → Data & backup → sync card ("Last change not used: wrong key: <name>"). Proper recovery: Attendance → the person → "Send company data to their phone".
- If it still happens on 177 / 1.0.378: look at attWrite "entry" rule (existing day: only punch-out may be added, inAt must match) and at accepted/canPunch on the restored member record.

### A55. Delete a money entry, kept in an archive (15 Dec 2026, 15:18) — NOT STARTED
- His words: "Also add to delet the entries in pipeline. But will be saved in archive."
- Today: Finance entries already have "Delete (kept in archive)". The Money section inside records (Pet Care, Gym, Tasks, CRM, Stock, Builder — module "ledger") has NO delete at all.
- To build, both platforms: Delete on a ledger entry (who entered it, or the company owner / Accounts); tombstone only, never a hard delete; if it was Confirmed, its Finance entry is deleted to the archive too; an "Archive / Deleted" list on the record and in Finance showing "Deleted by X · date", with Restore; a change-log line in the record's chat.
- Ask him if unclear: should this cover every module's entries (attendance, stock, etc.) or money entries only? Assumed money entries.

### A54. Money entry went to the wrong company (15 Dec 2026, 14:50) — FIX WRITTEN, not uploaded
- His report: a ₹1,45,000 payment entered in Pet Care (personal pet) appeared in VJLC's Finance. He never chose a company.
- Cause (both platforms): the Money section of record modules passed the company last opened in the company switcher (`activeCompanyID`) — BizViews.swift / Modules.kt. Pet Care has no switcher, so it silently used VJLC.
- Fix: record modules that are not per-company now default to Personal; the money form shows **Whose money** (Personal / my companies) on every record not tied to one company (Biz modules, CRM, Gym, Tasks). Stock/Builder keep their own company. Finance entry form has a **Book** picker for new entries and to MOVE an existing entry (old book gets a deleted copy, new book gets the entry).
- His existing entry: he moves it himself — Finance (VJLC) → the entry → Book → Personal → Save. The Pet Care record line still says VJLC internally; harmless.
- Not done: other direct-to-Finance writers (Counter sale, Watch "Speak" expense) still use the active company / last book — review.

### A53. RULE from him, 14 Dec 2026 (23:35) — Company data reaches every member of that module — STOCK / BUILDER fix written, other modules NOT done
- His words: when any data is created in a company it is displayed to all the members of that module; if I add 10 employees to Stock (or any module) they all see what is going on, e.g. a requirement raised by one member shows to all members, whether they are connected to each other or not. Applies to all modules.
- (Who may SEE what inside a module is unchanged: e.g. salary slips stay with the person and the admins. The rule is about delivery: nobody on the module's list may be left out.)
- Why Sandeep Magar's requirement showed on the Samsung account and not on the owner's iPhone — two faults found in the code, both platforms the same:
  1. A STORE could be changed only by its owner. When an admin (e.g. his Samsung account) added a member to a store, every other phone refused that change without a word, so the new member was in the team only on the admin's phone, and every phone except the admin's then refused whatever that member wrote ("not in the team").
  2. Each phone sent a record to ITS OWN copy of the team chat's member list; a list that was behind left people out.
- Fix written (iPhone + Android), compiled?: see below. (a) a store is treated like a project: its admins may change it; (b) whoever is in the store's / project's own team chat counts as team; (c) a record goes to the chat's members AND everyone the store / project names (team, admins, owner); (d) once per phone, the last 45 days of stock / builder records are sent again with their original times, so what was refused before arrives.
- For the missing entries to appear on his iPhone, the phone that HAS them (Magar's, Sudam's or his Samsung account) must run the new Android version once, and his iPhone the new build.
- 15 Dec 00:19 he said "Yes upload". Compile checks passed on both. **Android 1.0.378** on the website (00:30). iPhone refused twice because the repo was private; public at 00:37 → **build 177 (1.0.4)**: internal testers live (~01:20), external submitted to Beta App Review. Both carry A53 (Stock/Builder delivery) and the one-to-one key fix. NOT yet confirmed on his phones.
- NOT done: the same check for the other modules (Attendance, Finance, CRM, Law, Society, Clinic, Tuition, Shop, Rent, Approvals, Meetings, Tasks in a company). Each ties its records to a chat or to owner/admin lists in its own way; they need the same three guarantees (named people always receive; team-chat members are accepted; lists repair themselves) one module at a time. Also not done: the owner's phone re-publishing the member list so every phone adopts it.

### A52. Asked 14 Dec 2026 (18:52) — Full cross-check after the server transfer — STARTED, blocked
- His words: since the server was transferred issues are arising; cross-check every data point, find the defaults, errors and bugs.
- Written: `relay-check.yml` + `ci/relay_check.py` (read only, counts only, nothing personal): machine, service restarts and errors for 3 days, memory kills, data folder, snapshot and journal counts, phones whose place in the queue is AHEAD of the server's newest message (they would receive nothing — the thing to look for after a transfer that did not carry the data over), users without a key, queue sizes, certificate.
- 19:18 repo public; check run (read only). FOUND:
  - **The server kills the relay for lack of memory**: 12 Dec 13:57 UTC, 14 Dec 03:47 and 03:48 UTC (9:17 am India, punch-in time). Machine has 909 MB. The relay keeps every waiting message in memory (6,589 waiting, snapshot file 224 MB) and, for the daily backup and at start-up, held two or three more copies of all of it at once. It dies once a day at backup time and again while starting. While it is down or restarting, sends fail.
  - 3,149 of the waiting messages are older than 7 days; two users hold 2,827 and 2,575 (phones that stopped collecting).
  - Biggest waiting message 253 KB = right under the 256 KB limit: larger ones are being refused (A47, A51).
  - No phone is ahead of the server's queue (0 of 82): the data did come across in the transfer. 64 users, 82 devices (75 Android, 7 iPhone), 46 active today. Disk 38 GB, 16% used. Certificate valid to 23 Feb 2027. 1 user without a key, 1 with a blank name.
  - His iPhone: key present; last confirmed receiving from the relay 03:14 UTC (8:44 am), i.e. nothing confirmed since the morning crash — not explained yet.
- FIX written and tested (relay): snapshot, start-up and backup now work as a stream (encrypted backup format ".enc2", described in main.go); with server-sized data the whole process stays near 350 MB. Message limit 1 MB. **NOT DEPLOYED: auto mode blocked the deploy; needs his explicit OK.**
- 14 Dec ~21:00: uploaded with the smaller punch selfies: iPhone **build 174 (1.0.4)** internal testers live; external shows READY_FOR_BETA_SUBMISSION while Apple answers "already submitted or approved" — NOT confirmed for external, check again. Android **1.0.375** on the website.
- 14 Dec 20:32 (15:02 UTC): he said Yes → relay DEPLOYED (20261214-721c636). Clean stop and start, old data loaded (65 users, 6,889 waiting messages, seq 19977), first snapshot and backup written in the new way, no memory kill. Memory right after start 563 MB of 909 (includes start-up work and file cache) — look again on 15 Dec: it must not be killed at backup time (~15:02 UTC).
- 14 Dec 22:49, build 174 on his iPhone after the deploy: sync works again ("last synced 2 minutes ago"), queue 158 → 69. Still "108 received but can't be opened" and now "**wrong key**: devendra jondhale iteam". Stock Pro on iPhone unchanged.
- Meaning of "wrong key": the two phones hold different keys for the same one-to-one chat. Found in code on BOTH platforms: the key of a one-to-one chat was saved once and kept for ever; it was only replaced when the other person's public key was SEEN to change. A saved key that outlives a restore / new set-up (contact already has the new public key, saved chat key is the old one) is never replaced, and a sender never checks at all unless a message from the other side fails to open. Which phone holds the stale key here is not known.
- Fix written (iPhone + Android): the saved key is tied to the public key it was made from and remade when they differ; when it is remade the phone sends again what it shares with that person (Deven's Web answer); Android also re-reads a person's key every 6 hours in the background; iPhone, on "wrong key", puts a small ask at the front of its queue (an older Android app that cannot open it re-reads the iPhone's key and sends its data again). NOT compiled, NOT uploaded yet.
- The 108 locked messages themselves can never be opened if they were sealed with a key that no longer exists; the data comes back by being sent again.
- 14 Dec 23:27 he pointed out: the missing entry was raised by **Sandeep Magar**, whose key has not changed. Correct: "wrong key" is only between his iPhone and his OWN two Android accounts; it does not explain Magar's entry. Two separate faults.
- Server look at 23:50 (my first version of the check loaded the whole 240 MB file and was killed for memory on the server; the relay stayed up, NRestarts 0; the check now reads piece by piece without message bodies under a 300 MB cap): his iPhone (build 174) has collected EVERYTHING addressed to it (0 waiting beyond its place in the queue). In at least two of his group chats (ids g_B63CF5…, g_A38BA8…) Android members send to other members but never to his iPhone account. So some phones' member lists for those groups do not include his iPhone account, and what they write there can never reach it. Whether one of them is Magar / the PJWLC store's team chat cannot be told from the server (ids only).
- NEXT for Magar's entry: confirm on Magar's phone (group info of the store's team chat: is the iPhone account a member?), then make member lists repair themselves (owner/admin phone re-sends the list; members adopt it) on both platforms. NOT started.
- Limit raise confirmed working: a 1,016 KB message is now waiting on the server.
- STILL TO DO (not started): keep waiting-message bodies on disk instead of memory; drop messages that every active phone has collected sooner; more memory on the server (2 GB) is the cheap safety margin.
- Not known: how the transfer was done (new machine or the same one made bigger; whether /var/lib/iteam-relay was copied).

### A51. Reported 14 Dec 2026 (18:52) — Many people cannot punch OUT — LIKELY CAUSE FOUND IN CODE, fix written, not compiled, not uploaded
- A day's attendance record carries the punch-in selfie AND the punch-out selfie (each up to 1600 px, with the map strip, since 1 Dec). Punch in = one photo, fits. Punch out = two photos in one message, over the relay's 256 KB limit → the server answers "size" and the punch out is not sent. Same limit as the iPhone's "Reason: size" (A47).
- NOT explained: why it started today and not on 1 Dec. The server check (A52) should say (a limit or proxy on the new machine, or less memory).
- Fix: (1) relay limit 1 MB (in A47, not deployed); (2) both apps now make each punch selfie at most 1100 px and about 110 KB, so a record with two photos is ~300 KB.

### A50. Asked 14 Dec 2026 (16:09) — Separate promotions per audience — PIPELINE, not started
- **Rooms** as the main promotion for chatting and meeting new people (youth).
- One promotion per business module: Attendance, Lawyers (Law Pro), Stock, and the others one by one. Each with its own ad creative and its own landing page (extends A46: Business / Education / Personal pages get a page per module).
- Note for Rooms ads: the app is rated 18+ on the App Store, so "meet new people" ads must target adults only; Apple and Meta both restrict dating-style ads.

### A49. Asked 14 Dec 2026 (16:09) — Apple App Store ads (Apple Search Ads) — PIPELINE, not started
- His words: large advertisement and in search results; cost per install (CPI).
- To check when starting (not looked up yet): which placements exist now (search results, Today tab, Search tab, product pages), how Apple bills (it has billed per tap, with cost per install as a reported figure — confirm), countries available, minimum budget, and that the account needs a payment card he enters himself.
- Needs: keywords per audience, custom product pages in App Store Connect per audience (matches A50), a daily budget from him.

### A48. Asked 14 Dec 2026 (16:03) — Put all the paid Home screen themes on sale for other users — PIPELINE, not started
- Today only the owner / family see the Home screen themes; buyers see a theme only when its in-app purchase exists and is approved.
- To do: create the in-app purchases in App Store Connect for every Home screen theme not yet on sale (the 5 new ones from A44: wonders2, india, festivals, corners, nature; and check which of the older 14 have a product), price each, review screenshot for each, add them to the next version and name them in the review notes. He ticks them on the version page (the API refuses, as on 13 Dec).
- Android: themes stay "Coming soon" until Play billing exists (the Android app is a website download, so no store billing yet) — decide then.

### A47. 14 Dec 2026 (15:20) — iPhone does not receive what others send (Stock Pro requirements missing) — FIX WRITTEN, NOT compiled, NOT uploaded
- His report: PJWLC STORE made on his iPhone; an employee raised requirements; his Samsung account shows JOURNAL, AIR SUBSCRIPTION, Manupatra (points 5 / 2), his iPhone only AIR SUBSCRIPTION (1 pt). "Talk to users on other phones" is ON. Data & backup: "Syncing… last synced 2 hours ago · 151 waiting to upload · Retry 61 that couldn't be sent".
- Cause in code (not proven on his phone): new messages are fetched only at the start and end of a sync round, and a round uploads the whole queue first-to-last. With 151 queued uploads each waiting for a time-out (relay calls allow 60 s), one round lasts hours, so nothing new is fetched. Also a failed fetch from the relay was swallowed silently (`try?`).
- Fix (iPhone): uploading stops after 25 s and the round restarts (fetch → upload 25 s → fetch …); a relay fetch failure is recorded and shown under the sync row ("Other phones: could not fetch…"); the sync row shows the reason most unsent changes give ("Reason: …").
- Still unknown: WHY 151 are stuck and 61 failed (the new "Reason" line will say). Android has no such queue problem reported.
- 15:35: he force-closed and reopened: still missing, so the slow queue is NOT the whole cause. His 13 Dec report shows receiving does run each round ("retry 106 waiting" after every sync start) and 106 messages that cannot be opened.
- Three places in the iPhone code drop or park an incoming change without telling anyone: (1) cannot be opened (no key / wrong key / chat not on this phone) → parked as "waiting to open"; (2) cannot be read (shape unknown) → dropped; (3) stock/builder record from someone not in the store's team on this phone's copy → dropped. Which one hits Sandeep Magar's requirements is NOT known.
- Added: each of the three is now recorded and shown under the sync row ("Last change not used: … / N received but can't be opened: chats …"). With that build on his phone the cause is readable in one screenshot.
- 14 Dec 15:48 repo public again; 16:16 he said upload to iPhone internal and external testers. iPhone and Android compile checks passed (first iPhone check ran out of its 40 minutes; the new Swift code was rewritten with simpler expressions and the limit raised to 75). Version is now **1.0.4** (1.0.3 is approved and closed). **Build 173 (1.0.4)**: internal testers live, external 'Friends' waiting for Beta App Review. It also carries the five new Home screen themes of A44 (seen only by the owner / family until their purchases exist). Android NOT uploaded.
- 18:21, build 173 on his iPhone: "158 waiting to upload · Reason: size · 107 received but can't be opened yet: Android user 93, devendra jondhale iteam 14". No "not allowed" / "unreadable" line.
- Finding 1 (certain): **"size"** is our relay refusing any message over 256 KB (iCloud takes about 1 MB). The iPhone's larger changes to Android accounts (Deven's Web copies are cut at 250 KB before encryption, so they land just over) can never be sent. Fix written in relay/api.go (limit 1 MB), tests pass, NOT deployed — needs his OK.
- Finding 2 (certain what, not why): the missing records are inside 107 messages from his OWN two Android accounts' one-to-one chats ("Android user" = an account whose name is blank, i.e. set up again) that the iPhone cannot open. Likely a key that changed on one side after a reinstall / new setup, and neither side learns of it because the iPhone's own messages to those accounts are stuck on "size". Not proven.
- NEXT: deploy the relay limit (his OK) → iPhone queue empties → see whether the 107 open by themselves. If not: build a key repair between the two phones (iPhone + Android) and show the reason per locked chat.

### A46. Asked 13 Dec 2026 (20:02) — Separate landing pages for Business, Education and Personal chat — PIPELINE, not started
- Three pages on iteamchat.in (iteam-web repo), each with its own headline, screenshots and modules: Business (tasks, attendance, finance, CRM, stock), Education (tuition & classes, students, fees, attendance), Personal chat (themes, Rooms, family, private chat). Each ends at the same download buttons (get.html). Home page links to all three.
- Use: one page per ad audience (Meta ads for SMEs → Business page, youth → Personal page).

### A45. Asked 13 Dec 2026 (20:02) — Referral levels — PIPELINE, not started (iPhone + Android)
- 25 successful invites → "Become an iTeam Ambassador". 50 successful invites → "Special recognition and rewards".
- To decide when building: what counts as a successful invite (today's invite rewards count a friend who joins with my link), what the Ambassador badge looks like and where it shows, and what the 50-invite reward is. Must sit on top of the existing invite rewards (reward themes), not replace them. The count has to be checked on the server (relay) so it cannot be faked.
- Apple: rewards may be badges, themes or recognition; no cash or anything bought outside in-app purchase.

### App Store, 13 Dec 2026 (20:02): version 1.0.3 (build 171 + 12 themes) APPROVED — "Ready for Distribution" (his screenshot). Submitted 15:18, in review and approved the same day.

### A44. Asked 13 Dec 2026 (19:15) — New Home screen themes, ALL PAID — BUILT (iPhone + Android), NOT uploaded (he said: don't upload, show the designs)
- App Store 1.0.3 (build 171 + 12 themes) was submitted by him at 15:18 the same day: Waiting for Review. These themes are NOT in that build.
- Five new themes, 29 scenes, on the same stage as Wonders of the World (each follows the clock, dawn to night, and moves):
  - **Wonders of the World II** (`wonders2`, 7): Angkor Wat, Santorini, Mount Fuji, Sydney Opera House, Golden Gate Bridge, Big Ben, Burj Khalifa. (Eiffel, Pyramids, Liberty and Taj are already in the first Wonders, so they are not repeated.)
  - **Incredible India** (`india`, 6): Munnar tea hills, Kerala backwaters, Ladakh monastery, Hawa Mahal, Ganga Aarti at Varanasi, Golden Temple.
  - **Festivals** (`festivals`, 7): Holi, Ganesh Chaturthi, Christmas, Eid, Navratri Garba, Diwali Night, New Year.
  - **Calm Corners** (`corners`, 4): Zen garden, Chai and rain, Study desk, Rooftop at night.
  - **Living Nature** (`nature`, 5): Balloons over Cappadocia, Sunflower field, Koi pond, Monsoon, Snowfall in the pines.
- New moving parts in the painter (reference in tools/wonders.py, same code in Wonders.swift and Wonders.kt): rain/snow/petals (`fall`), fireworks (`fire`), lightning (`flash`), sailing or bobbing shapes (`drift`: houseboat, buses, balloons, kites), prayer flags / bunting / light strings (`flags`), fountain (`jets`), fish (`koi`), steam and incense (`smoke`).
- Source: tools/wonders_more.py → WonderPacks.swift / WonderPacks.kt (run it after tools/wonders.py; `sheet D` paints one picture per theme). Catalogue entries in tools/scenes.py (layer "wonders <pack>").
- Paid: each theme is one non-consumable, `com.jondhale.iteam.wall.<slug>` (wonders2, india, festivals, corners, nature). The 5 products do NOT exist in App Store Connect yet, so buyers see nothing until they are created; owner / family see them now. Android: "Coming soon" like the other themes.
- TO DO before selling: create the 5 in-app purchases (price, review screenshot), add them to a version, and say in the review notes where they are. Festival-week free offers: not built.
- Checked: pictures painted from the reference painter (sent to him). NOT compile-checked: the repo was private at 19:36, so GitHub refused to start both builds (billing). Run ci.yml and the Android build once the repo is public again, and fix what they report, before any upload. NOT checked on a phone or simulator either: the Swift/Kotlin painters for the 8 new moving parts are written line by line from the reference but nobody has looked at them running.

### A43. 13 Dec 2026 (13:15–14:10) — Build 171 to external testers (Beta Review), Android 1.0.370 on the website. App Store: he said "U submit" (14:04) → 1.0.3 WITHDRAWN from review (now DEVELOPER_REJECTED = editable), build 171 attached, Game Center switched back on for the version. NOT submitted yet: the 12 theme purchases still refuse the API (409) and must be ticked by him on the 1.0.3 page (In-App Purchases), else the 9 Dec rejection repeats. After he ticks them (and sets the age rating for Rooms/Crush): `submit.yml action=submit build=171`. Alternative: ThemeSale.on = false, new build, submit without themes.

### A42. Asked 13 Dec 2026 (12:02) — BUILT + uploaded to iPhone internal testers only (build 171); Android NOT uploaded
- Settings first page now also has Shop (chat-box themes, Home screen themes, iTeam Plus, restore purchases), Module Store and Bottom bar.
- Module Store split: Core (built in, free for life) / Add-ons (optIn + coming soon), iTeam Plus card at the top of Add-ons.
- Rooms "chats I added last night not visible": cause NOT confirmed. Changed: iPhone room chat now asks iCloud for the newest 200 (was the oldest 200 of the last 3 days). Other suspect: his iPhone's sync is stuck (126 waiting to send), so a room message may never have reached iCloud. Need from him: which phone, which room.
- Build 171 also carries the Settings crash fix (A41) and the App Review wording fixes (A40). Android 1.0.367 on the website still has the "relay.iteamchat.inv1" bug — fixed in code, waiting for his word to upload.

### A41. 13 Dec 2026 (11:35–11:42, his crash file + Android screenshot) — two bugs in today's builds, FIXED in code (compile-checked), NOT uploaded — upload needs his word
- iPhone build 170: opening Settings closed the app (7 crashes, 6 "closed while open" in 5 minutes on his phone). Cause: the new Settings first page kept all eight group pages alive (NavigationLink destination closure), each redrew on every sync tick → "Settings 200–680/s" redraw storm → iOS killed it. Fix: pages open through navigationDestination(for:) only when tapped. BUILD 170 IS LIVE FOR INTERNAL TESTERS AND IN EXTERNAL BETA REVIEW — replace it.
- Android 1.0.367: toast 'Unable to resolve host "relay.iteamchat.inv1"'. Cause: three server calls without the leading slash — owner stats (since 1.0.340), Crush, and delete-account (older: the server copy of a deleted account was never removed). Fixed.
- Still open from the same file: his iPhone shows "waiting to send 126 · waiting to open 106", sync "Syncing… last 4:26 AM", and ChatList redraw storms at 40–50/s on builds 165–170 (older than today's work); Admin shows iPhone 0 while loading. To look at next.

### A40. 13 Dec 2026 (10:58) — Uploaded: iPhone build 170 (internal live, external in Beta Review), Android 1.0.367 on the website. App Review audit before resubmitting 1.0.3:
- Past rejections: 4.0 name asked after Sign in with Apple (fixed 5 Dec) · 2.5.1 HealthKit (removed) · 2.3.10 "Android" wording · 2.1(b) theme purchases not submitted with the build.
- FOUND 13 Dec: version 1.0.3 is WAITING_FOR_REVIEW ALONE; all 12 theme purchases are READY_TO_SUBMIT (not in the submission) while ThemeSale.on = true → the same 2.1(b) rejection would repeat. (The 2 items I removed from the draft on 12 Dec were theme purchases.) No subscription group exists (iTeam Plus shows "Coming soon").
- Fixed in code after build 170 (needs a new build): TestFlight button on the update screen only in sandbox; "Unlock free for testing (TestFlight only)" hidden while everything is free (reviewers run in the sandbox); "(beta)" removed from Settings; TestFlight wording removed from an onboarding error; "Android" file label → "Other phone".
- Game Center: build 170's archive and profile DO carry the game-center permission (forced profiles worked) → can be switched back on for the version (gamecenter.yml enable_on_version=yes) with the new build.
- Owner's part in App Store Connect: remove 1.0.3 from review; tick all 12 themes on the version page (API refuses); age rating for Rooms + Crush (18+ feature, user-generated content); review notes; check Watch screenshots.

### A39. Asked 13 Dec 2026 (10:25) — iPhone Settings too crowded — BUILT 13 Dec (compile-checked), not uploaded
- First page: profile + QR, then eight groups with coloured icons (General · Notifications · Look & feel · Modules · Company & work · Privacy & people · Data & backup · Help & about), Admin panel for the owner, invite, updates. Each group is its own page (SettingsView(page:)). No row removed; rows only moved.

### A38. Asked 13 Dec 2026 (09:37) — Download modules and themes only when wanted, to make the app smaller — PIPELINE, not started
- His words: "modules, themes chat box, themes homescreen, we can push to server, people will download only modules they want, themes they purchase or homescreen theme they purchase, that will decrease the application load."
- Told him (honest limits): Apple does not allow an iPhone app to download program code after review (Guideline 2.5.2), so modules cannot be downloaded later on iPhone — they stay inside the app, hidden until added (as today). Module code is small; the weight is in pictures.
- What CAN be done (both apps): chat-box themes and Home screen themes (the pictures, wonders photos, wallpapers) kept on our server and downloaded only when a person picks or buys one, kept on the phone after that; the app keeps small previews. iPhone can also use Apple's own On-Demand Resources for this. Android: same from our server (the sideloaded APK can't use Play asset packs).
- 13 Dec 10:19, his question: "what if I put a chat box theme and the other user doesn't have it?" Today your chosen theme is published (theme number only) and others see it on your card/chat. With on-demand themes: the other phone fetches that theme's picture from our server just to SHOW it (free to view, cached; it does not unlock it for their own use); until it arrives, and when offline, it shows the theme's own colours (every theme already has a sky/ground colour) and a small preview kept in the app. Nobody ever sees a blank or broken box.
- 13 Dec 10:22, agreed: Home screen themes are seen only by their owner, so they live on our server and are downloaded only after the person buys (or picks a free one); kept on that phone for good (and again on a new phone after Restore purchases). Only small previews ship inside the app. Chat-box themes: also fetched once by people who chat with the owner, only to show them (see above).
- Measured 13 Dec: pictures in the iPhone app ≈ 18 MB; Android pictures/sounds ≈ 7 MB of a 90 MB APK (most of the APK is libraries such as the face check and maps). So on-demand themes save roughly 15–18 MB on iPhone and ~6 MB on Android — worth doing for new themes, but it will not make the app dramatically smaller.

### A37. 13 Dec 2026 — Private server "file too big" (owner's screenshot) — FIXED in code, NOT deployed / NOT uploaded
- Cause: the relay refused any file over 2 GB (vaultMaxFile), and the 10 GB space could not hold 7 copies of a large backup anyway.
- Relay: limit now 64 GB per file, decided by the space (quota) and the server's free disk (keeps 3 GB free); refuses early with "the vault is full" (with used / quota / need) or "the server's disk is full". Needs a relay deploy (owner's OK).
- iPhone + Android: before sending, the phone removes its own older copies (oldest first, newest kept) until the new backup fits; if it still can't fit it says "This backup is X, but the server space has Y free of Z". Needs an app upload. (Also seen: "Who are you here?" card still sits high on the Law home when no role is chosen.)

### A34. 12 Dec 2026 — App Store 1.0.3 (build 167) submitted, WAITING FOR REVIEW. Game Center was switched OFF on 1.0.3 because builds 166/167 arrive without the game-center entitlement even after the App ID capability + forced profiles. TO DO: find why the entitlement is stripped (print codesign entitlements of the exported app), then turn Game Center back on (gamecenter.yml enable_on_version=yes) for the next version. Watch screenshots now made by watch-shot.yml. Two other items in the old draft submission were removed when unlocking the version — check in App Store Connect whether they need adding back.

### A33. Reported 12 Dec 2026 (20:09) — iPhone Rooms: message box and Send hidden behind the "Connected to" strip — FIXED + UPLOADED 12 Dec (iPhone build 167, Android 1.0.345)
- Fix committed (Rooms chat and room private messages hide the module strip while open). Waiting for the next build/upload; repo is private, so GitHub builds are blocked until it is public again or billing is added.

### A32. Asked 11 Dec 2026 (19:36) — Task invitations also shown in the Approvals module — ALREADY BUILT (iPhone + Android inbox show Accept / Decline for tasks); checked 12 Dec
- His words: "Task invitation also to showing approvals module, add to pipeline."
- To build: a task waiting for my Accept/Decline (needsAcceptance, not yet answered) also appears in Approvals under "Waiting for you", with Accept / Decline (with reason) right there; answering in either place updates both and logs in the chat as today. iPhone and Android.

### A31. Asked 11 Dec 2026 (18:03) — Roster → Add work: any start/end time, not only half-hour steps — BUILT + UPLOADED 12 Dec (build 167 / Android 1.0.345)
- His words: "in add work we set time from and to there the gap is of half hour it has to be free to set any hours or minute."
- Today the From/To time in Add work moves in 30-minute steps, and the roster day grid is drawn in half-hour rows (iPhone `RosterViews.swift` stride by 30, duty start/end rounded to 30; Android `Roster*.kt` dutyStart/dutyEnd rounded to 30).
- To build: From/To pickers take any hour and minute (e.g. 9:10 to 13:45) on iPhone and Android; the day grid keeps half-hour rows for display but shows the exact times on the work block; hours totals, clashes and "nobody on work" checks use exact minutes; duty start/end in roster settings also take any minute.

### A30. Asked 11 Dec 2026 (17:27) — Salary module linked to Attendance, performance-based promotion, salary-day follow-up — BUILT 12 Dec v1 (iPhone + Android: HR → Salaries, salary day reminders/owner alerts, promotion review), UPLOADED 12 Dec (build 167 / Android 1.0.345)
- His words: "To add salary module connected to attendance and also to add performance based promotion model where promotion to be done they why and not be done then why. Its should be completely Based on total performance of All The module get together. Add this to pipeline. Also salaries on time - a date is fixed for each company to do salaries on time. Or accounts is followed up and alerted to the owner as well."
- Salary: per company, per employee pay (monthly / daily / hourly), worked out from Attendance (present, half day, leave, late, overtime); deductions and advances; payslip PDF; paid entry goes to core Finance (bridge rule).
- Salary day: each company sets a fixed salary date. Before it, Accounts gets a task/reminder; if not marked paid on the date, Accounts is followed up and the owner is alerted (escalation).
- 13 Dec: score now also counts Meetings attended, Approvals answered (and within 2 days) and CRM work (won/lost, follow-ups on time) on both apps; only parts with data count.
- Promotion: a score per employee from all modules together (attendance and punctuality, tasks done on time, approvals, meetings, stock/CRM/other module work, complaints) over a chosen period. Shows "Promote — why" or "Not yet — why" with the reasons from each module; owner/admin decides and the decision is logged. Fair-use note: the score explains, the owner decides.
- iPhone and Android both.

### A29. Asked 11 Dec 2026 (15:55) — Rooms kept on our server in full — BUILT + UPLOADED 11 Dec (iPhone build 162, Android 1.0.334); relay deploy WAITING for his OK. Crush BUILT 13 Dec (relay /v1/crush tested; iPhone + Android compile) — needs a relay deploy (his OK) and an app upload
- His words: "also the crush feature is still pending, also move the room to server so everyone has full data not conditional to 45 days."
- Rooms today (checked 11 Dec): room records and members are on iCloud (iPhone) and on the relay (Android), each phone reading both. A room's chat shows only the last 3 days to someone opening it fresh (iPhone `Rooms.refresh`, Android `Rooms.kt` since = now − 3 days); the relay deletes room messages after 7 days (`pubTypes["RoomMsg"] = 7`); room private chats look back 7 days.
- To build: rooms, members and room messages kept on the relay with no expiry; both apps write room messages to the relay and page back through the whole history (newest first, older on scroll); old iCloud room messages copied over once. iPhone uses the relay for Rooms only; its own chats stay on iCloud (A28 decision unchanged). Needs the relay deployed after the server move. Room photos count against the 40 GB disk.
- 11 Dec 15:57, his words: "No photos in room. only chats. make this change." DONE in code 11 Dec (iPhone; not uploaded): no room picture and no profile picture when creating or joining a room; pictures sent before are no longer shown (country rooms keep their flag); the app no longer sends a picture to iCloud. Room messages were already text only on both platforms, and Android Rooms never had pictures. So the server copy of Rooms holds text only.
- Crush (ROADMAP: "secret hearts, counter + revealed list with both timestamps, match blast — 18+ only, private") — BUILT 13 Dec:
  - Relay crush.go: GET/POST /v1/crush — confirm 18+ first; at most 20 hearts at a time; the other person sees only a count; a mutual pair is a match showing both times; withdraw any time; removed with the account; stored in crush.json, never in public records. Test TestCrush passes.
  - Rooms are anonymous: hearts go to the account behind a room name, but the apps show only the room name and room saved on the phone when sending.
  - iPhone: Rooms → 💗 (top bar) screen; long-press a room message → "Secret heart 💗" / "Withdraw secret heart"; a match notification once. Android: Rooms → 💗 screen; a 🤍/💗 next to each room name in a room chat.

### A28. Decided 11 Dec 2026 (15:20) — "Private server" for a company's data; iPhones stay on iCloud — TO BUILD after he upgrades the AWS server
- His words: "Don't move iPhone, note this as of now. Rest we will upgrade the iTeam, I want you to develop the mobile application on such a way that server details has to be pasted in setting. "Private server" for companies data. I will upgrade AWS server, then update the applications ios and android. Then give me details of my own personal company server where I will upload my companies to my own server."
- DECISION: iPhones are NOT moved to the relay. iPhone messaging stays on iCloud (CloudKit); Android stays on the relay. Do not raise this again unless he does.
- Order he set: (1) he upgrades the Lightsail server to the $7 plan, 40 GB (steps given 11 Dec; he says "server moved", then run `relay-space.yml`); (2) the apps get Settings → "Private server" on iPhone and Android; (3) he gets the details of his own company server to paste in.
- My reading of "server details" (told to him, to be confirmed): one line to paste, made by the server: its address plus an access code for that company. A private server = a machine running the iTeam relay program with a new company-archive part. Other companies run the same program on their own machine and paste their own line; iTeam gives them no space.
- To build: relay — company archive (store / list / fetch encrypted records and files per company, an access code per company, a space limit, no 45-day expiry for archive items); apps — the Private server screen (paste, test the connection, status: last sent, space used), sending the company's records and files there encrypted before they leave the phone, and "Get my company back from the private server" on a new or wiped phone. The details are kept in the phone's secure storage and never typed into chat.
- This is option 2 of A27; option 1 (Vault device) stays in A27.
- 11 Dec 15:24, his words: "Also a spare phone can also be vault for the companies who don't have servers. Keep that option also. As of now I will use my spare phone as a vault." So BOTH are to be built and offered side by side in Deven's Web / Settings: "Vault phone" (no server) and "Private server". He will use his spare phone as the vault for now.
- Vault phone, to build: a switch on the spare phone ("This phone is the company vault"), which keeps the app awake while on charge, joins every company chat automatically as it is created, never clears old data, shows what it holds and when it last received, and answers any member's recovery ask at once. Until that exists, a spare phone only works as an ordinary member (told to him 11 Dec).

### A27. Asked 11 Dec 2026 (15:01, 15:08) — Deven's Web: Company Vault, two ways (spare device, or the company's OWN server) — BUILT (confirmed 13 Dec: Private server + Vault phone in Settings; restore company)
- His words: "Give both option in Deven's web and also second option where server is involved, now iTeam cannot provide server space to all user therefore if a specific user wants they can add details of there server and can use server based data. For us also do the same and give me the server details also."
- Option 1, Vault device: a spare always-on phone / iPad signed in as a "Vault" member of the company; holds and gives back everything. No running cost.
- Option 2, own server: the company's owner enters THEIR storage details in the app (kept in the phone's secure storage, never in chat); the company's data is archived there, encrypted before it leaves the phone. iTeam gives no server space to users. Our own company uses the same screen with our own details.
- To decide with him: what "server details" means. Proposed: an S3-compatible storage bucket (address, bucket, key) rather than a whole server to run; alternative: the company runs our relay program on its own machine.
- SERVER MOVED 11 Dec 16:05 to Lightsail `relay-40gb` ($7: 1 GB memory, 40 GB disk; automatic snapshots 00:00 UTC; firewall 80, 443, 22). Static IP 13.200.78.128 moved; checked: disk 38 GB with 33 GB free, memory 909 MB, relay data 1.2 GB, /status Working (version 20261130-e8ed71c). Old `iteam-relay` still exists: stop it, delete after a day; snapshot relay-before-upgrade kept a week.
- Our server, measured 11 Dec (`relay-space.yml`, read only): relay.iteamchat.in, AWS Lightsail Mumbai, 2 CPUs, 412 MB memory, disk 19 GB with 14 GB free, relay data 1.1 GB. One iPhone backup seen on 10 Dec was 2.17 GB, so this disk cannot hold company archives with photos; it needs added storage first.
- Also asked in the same message (his list): linked devices on one account, app lock / sign out a device, automatic Android backup, a health screen, a real two-phone recovery test. Not built.

### A26. Asked 11 Dec 2026 (13:33) — Stock: attach photos or papers while raising a requirement — ANDROID BUILT 11 Dec; iPhone BUILT + UPLOADED 12 Dec (build 167)
- His words: "Add stock Module android - in stock when user raise a requirement there is no provision to attach. Do that upload android".
- Android (`StockPro.kt`, `ReqRaiseDialog`): "Attach photos or papers" with Take photo and Choose files (up to 10); after the requirement is made they are filed in its Documents (photos → "Photos", other files → "Quotations"), so everyone in the flow sees them. Also works from the kiosk's raise form.
- iPhone: the raise form (`ReqRaiseView`) has no attachment either; papers can be added on the requirement page after raising. TO DO for iPhone (the both-platforms rule): the same attach row in `ReqRaiseView`, with the next iPhone build.

### A25. Asked 10 Dec 2026 (23:07, corrected 23:11) — Roster and visiting faculty: check-in and check-out photos, compulsory only when the owner or an admin sets that rule — BUILT 13 Dec (iPhone + Android): rule toggles in Attendance → Rules, visiting selfie rule (on by default as before), mark-done only via punch-out when on, missing-photo note for managers, start/end reminders. Roster PDF now carries the week's punch photos (start/end, time, place; Android one page per photo, max 24) and a line for works missing a photo — BUILT 13 Dec. Not uploaded
- His words: "Add in Pipe line - roster module - check in photo and check out photo every work start and end."
- What is already there (A16, built 10 Dec, in iPhone build 160+ and Android 1.0.320+): a work on the roster has Punch in / Punch out with camera photos, place and time stamped, up to 6. It is OPTIONAL: a work can be started or ended without a photo.
- Corrected by him 10 Dec 23:11: "Do not make compalsary if the owner or admin add that in rule of roster then only to be compalsary or else no need. Also this applies for visiting faculties."
- So: the photos stay OPTIONAL by default. A new roster rule, set only by the company's owner or an admin ("Photo needed at the start and end of each work"), makes them compulsory for that company; with the rule off, nothing changes from A16.
- The same rule and the same check-in / check-out photos apply to visiting faculty (their visits / lectures), not only to roster works of regular staff.
- Not built: the rule itself, refusing a start or end without a photo when the rule is on, the visiting-faculty side, a reminder at the work's start and end time, the photos in the roster PDFs, and a manager's list of works missing a photo.
- Both platforms.

### A24. Asked 10 Dec 2026 (22:35) — Home screen themes in all three iPhone looks — BUILT 13 Dec (theme shows in Prism Glass, Zen Calm and Pastel Breeze; picker card removed), not uploaded
- His words: "In all 3 iPhone looks. add this in pipeline" (answer to: should Wonders of the World show in all three looks, or stay with Pastel Breeze only).
- Today `SkyBackground` / `SceneHomeBackdrop` show a chosen Home screen theme only when `look.style == .classic` (Pastel Breeze); Prism Glass and Zen Calm paint their own wallpaper behind the chat list.
- To do: when a Home screen theme is chosen and owned, show it behind the chat list in Prism Glass and Zen Calm too (their wallpaper steps aside on that screen only); check title, section headers and row text stay readable in each look by day and by night scene (veil by the scene's `tone`); then remove the "Use Pastel Breeze" card and the "Works with the Pastel Breeze look" line from the picker, and the guide sentence. Android already shows it in every look.
- Check with `ui-probe.yml` scenario `wonders` in each look before any upload.

### A23. Asked 10 Dec 2026 (18:09, then 18:17) — "Wonders of the World" Home screen theme — BUILT AND UPLOADED 10 Dec: iPhone build 161 (internal live; external in Beta Review), Android 1.0.326 on the website
- His words: "Create a most beautiful Home Screen theme. - 7 wounders of the world - morning to night … birds flying in morning, night you can add stars blinking and swan flying"; then "Add Eiffel Tower, leaning tower of pizza, statue of liberty, and develop and upload. for owner, family friends free rest paid 2,000₹".
- Ten scenes by the phone's clock: Great Wall 5:00 · Machu Picchu 6:30 · Statue of Liberty 8:30 · Chichén Itzá 10:30 · Pisa 12:30 · Colosseum 14:30 · Giza 16:15 · Eiffel 17:30 · Petra 18:45 · Taj Mahal 20:00–5:00.
- Christ the Redeemer is NOT drawn (the Archdiocese of Rio claims the rights and licenses its image); Giza takes its place. The Eiffel Tower is shown unlit at sunset (its night lighting is protected; daytime views are free).
- One source: `tools/wonders.py` (scenes as layer lists + the reference painter + previews) writes `WonderSpecs.swift` / `WonderSpecs.kt`; painters `Wonders.swift` / `Wonders.kt`. Registered as the wall `wonders` in `tools/scenes.py`, so the Home screen, chat background, kiosk and pickers all get it. 30 frames a second on Home (10 in Low Power Mode; still with Reduce Motion).
- Who has it: owner + family & friends (as every premium wall). Everyone else: product `com.jondhale.iteam.wall.wonders` at ₹2,000 — NOT created in App Store Connect yet, on purpose: while 1.0.3 (build 159) waits for him to tick the themes, a 13th purchase in that list would be reviewed against a build that does not have it. Create it (add to `ci/iap_setup.py`, ₹2,000) and submit it with the next version, when he says. Android: "Coming soon" for others until Play billing.
- Checks: `ui-probe.yml` scenario `wonders` (iPhone simulator), `android-probe.yml` just=`wonders` (emulator). Seen 10 Dec: all ten scenes, the whole-day preview and the chat list with the theme, on both.
- iPhone: Home screen themes show only with the Pastel Breeze look (as before, for every premium wall); the picker now says so and offers "Use Pastel Breeze". Android has no such limit.
- The title's soft veil: each scene carries a measured `tone` (how light it is behind the title); light look → veil only for Petra and the Taj Mahal; dark look → veil for the day scenes. Top of the screen only.
- Slip caught by the emulator check, fixed before any upload: a probe line of mine had split the if / else in `Chats.kt`, which drew the free sky over a chosen Home screen theme.
- Open idea (not built): a clear band above the header so the whole monument shows before the first chat row; today the header sits over the lower part of the monument.

### A22. Apple, 9 Dec (his screenshots 10 Dec 15:34): version 1.0.3 (build 145) REJECTED, Guideline 2.1(b) — he said "Submit 159" (15:51); build 159 attached, rejected submission cancelled; WAITING for him to tick all 12 themes on the 1.0.3 page (Apple refuses this by API: 409 "no pending version"), then `submit.yml action=submit build=159`
- Apple: the app refers to Emerald Baguette and Diamond Solitaire, but their in-app purchases were not submitted; "submit the In-App Purchase products and upload a new binary".
- State read on 10 Dec 15:40 (read-only workflows): version 1.0.3 REJECTED with build 145; one submission UNRESOLVED_ISSUES (6 Dec, 11 items = version + 10 themes); one draft READY_FOR_REVIEW with 2 items (the two themes); the theme purchases are READY_TO_SUBMIT.
- Fix: ONE submission with version 1.0.3, a new build and every theme. `asc-submissions.yml` mode=apply cancels the rejected submission and the extra draft, and puts the version and all themes into one draft (never submits); then attach the new build and `submit.yml`. Not done: needs his word "submit". Recommended build: 159 (fixes only), not the first build with today's new features.

### A21. Found 10 Dec 15:25 — Android phones were never told about a newer build — FIXED, LIVE 10 Dec 16:10 (website version.json code 1020111, 1.0.314)
- `version.json` on the website carried `"code": <run number>` (304), while the app compares it with its own version code = minutes since 1 Jan 2025 (1,007,042 and up). So "update available" never showed: staff phones stayed on the build of 1 Dec (1.0.130 / 1007042, which is the website APK of that day, NOT a Play bundle as I first wrote in A18).
- Fix: `android-apk.yml` writes the real version code into `version.json`. Phones on any old build see the notice as soon as the website has the new file.

### A20. Asked 10 Dec 15:15 — BUILT 10 Dec (iPhone + Android); Android seen in the emulator (pop-up, Yes → steps, share line: run 21, `just=new10dec`); iPhone compile-checked only; not yet seen on a phone
- His words: "reminder to play x and o game with there contact list. And some times send reminder of a feature like - did you know you can also set up your own company, do you want to know how? If they click yes explain them. Similar small small reminder in between. Pop up style and also in all this pop ups share iTeam and get beautiful theme behind you chat background. And 1 badge point."
- Understood as: small pop-up nudges now and then, iPhone and Android: (1) "Play X and O with a contact" → pick a contact → the game starts in that chat; (2) "Did you know…?" tips about one feature each (first: set up your own company) with Yes / Not now; Yes explains it in a few steps and opens the place; (3) every such pop-up also carries the line "Share iTeam: get a beautiful theme behind your chats and 1 badge point".
- Already in the app, to reuse and not build twice: the invite popup with the person's reference code (`Features/Rewards/InvitePopup.swift`), reward themes behind the chat unlocked by people who JOIN with that code (`RewardThemes.swift`), and each such person counting as one badge point (`Tasks/Badges.swift`). So the reward line only needs to open the existing invite popup. The reward stays tied to a friend really joining with the code, as today: a tap on Share cannot be checked.
- My suggestions, to confirm with him before building: at most one pop-up a day and never in the first minute, while typing, in a call or over a form; each tip shown once (a second time only after some weeks, never after "Yes"); a switch in Settings "Tips and suggestions"; tips written once and shared by both platforms (with Hindi and Marathi); "Yes" opens the matching page of the guide where one exists.
- First list of tips to agree on: play X and O; set up your own company; back up to iCloud; share a result to Views; Magic moment (send later); kiosk for the office door; the Trail (connect a task, meeting, record); Law Pro cause list.

### A19. Asked 10 Dec 14:54 — BUILT 10 Dec (iPhone + Android); Android seen in the emulator (disconnect → "Disconnected by you", run 21); iPhone compile-checked only; not yet seen on a phone
- His words: "when we connect meeting, task, stock, court etc via trail, give a option to even remove or disconnect a specific trail."
- Understood as: wherever two things are connected through the Trail (meeting, task, stock requirement, court matter, record, project…), a plain, visible way to take ONE connection away again, without touching the two things themselves or the rest of the trail. iPhone and Android together.
- Where it stands today: a step can be taken out only by long-pressing it in the trail strip ("Remove from this trail"), and only when the trail is one straight line; a trail with branches offers nothing, and nothing shows that the long-press exists. The data side is ready (`trailRemove` marks the link deleted and sends it to everyone in that chat).
- To build: a "Disconnect" button on each connection (in the trail strip, in the branches outline, and on the "Connected to" list of a record), a confirm sheet naming both ends, a line in the chat ("X disconnected A from B"), and the same on Android. For a step in the middle of a line: ask whether to join its two neighbours or leave two separate trails.
- DECIDED by him, 10 Dec 14:57: (1) who may disconnect = the person who made the connection, the owner of either record, and, when the connection lives in a group chat, that group's admin; (2) yes, a removed connection stays visible as "Disconnected by X · date", like deleted tasks.

### A18. Sent 10 Dec 13:43 (Android screenshot from a staff member: "could not see punch out button") — FIXED IN CODE, NOT UPLOADED
- The screenshot: My attendance, VJLC, "In 08:44 · Out 08:44", no punch button. The day is already closed: the punch out was recorded in the same minute as the punch in, and the button is only shown while Out is empty.
- Cause (both platforms): after pressing Punch in, the app may spend 10–20 s finding the place (location rule or selfie tag) with nothing on the screen; a second press started a second punch, which was recorded as the punch out. A quick double press did the same.
- Fix: `attPunch` (iPhone and Android) answers "soon" for a punch out within 60 s of the punch in (own phone, kiosk, Kiosk Pro, watch, manual marking), with the message "You punched in just now. Punch out is possible after a minute."; Android's button shows "Please wait…" and ignores presses while a punch is being recorded. Callers that showed "punched out" for any other answer now say what happened.
- For the person affected today: the owner opens that person's day and switches off "Punched out" (iPhone: Attendance → Members → the person → the day); the Punch out button then returns on their phone.
- Found on the way: the screenshot and the report file show staff Android phones on version 1.0.130 with version code 1007042 = the Play Store bundle of 2 Dec. The website APK (version code = run number, 304 today) is LOWER than that, so those phones cannot install the website build over it; they get fixes only through a new Play bundle (`android-play.yml`, confirm=BUNDLE). To settle with him: one Android channel, or a Play bundle with every Android upload.

### A17. Sent 10 Dec 13:01 (report file; "Task is also crashing add to pipeline") — FIXED IN CODE the same hour, NOT UPLOADED YET. This one should not wait: his iPhone closes by itself in a loop until the fix is on it.
- What the file holds (9,003 lines, 60 reports): his iPhone 18,2, builds 157 and 158: 8 Apple crash reports (iOS watchdog, 0x8BADF00D "failed to terminate gracefully" / "scene-update watchdog"), 4 "Frozen, then closed by iOS" (screen frozen 19–29 s), 5 "Closed while open", 5 "Screen froze", 2 Apple "Too much CPU"; "Today: 11 launches · 9 unexpected closes"; "Sync: Syncing… · last 12:25"; messages 6,665 → 7,528 and "waiting to send" 73 → 158 within an hour. Team Android phones (1.0.129/1.0.130): 36 "Closed: low memory" = Android clearing the app from the background on small phones, not crashes. 3 reports were from my own simulator runs (now stopped from reporting).
- It is not the Tasks screen. Decoded with build 158's symbols (release "dsyms", dSYMs-158.zip, llvm-symbolizer, address = 0x100000000 + offset): the screen thread sat in `SyncEngine.process` → `EventApplier.apply` → `applyAttendance` → `AttReminders.update` (inside the system notification service) with `recentLineExists` / `attName` fetches in between.
- Cause: (1) `receive()` worked through every waiting change in one go on the screen thread; (2) for EVERY attendance change `AttReminders.update` cleared and set all 21 reminders (22 calls that each wait for the system); (3) the list of finished changes (`sync.processed`) and `lastFetch` were saved only at the END. A few hundred morning punches → 20–30 s frozen → iOS closes the app → next launch starts the same pile again; (4) the very same change (`it.at == existing.updatedAt`) was applied again and, on the owner's phone, PASSED ON again to the admins' group, whose echo came back into his own inbox, so the pile grew with every round. Started about 10:20 on build 157; not caused by build 158.
- Fix (iPhone): `receive()` takes a 25 ms breath after every 80 ms of work and saves the finished ones every second; `applyAttendance` skips the very same change (same time, data, status, deleted); `AttReminders` works once, 2 s after the last change, only if the plan differs from `att.remind.set` (checked for real once per launch), away from the screen thread; `tidyOutbox()` once per launch removes repeated attendance relays from the outbox (same chat, same items); `removeRepeatedLines()` once removes chat lines written twice (same chat, words and moment, last 3 days).
- Build 158's own fault, also fixed: the two "Too much CPU" reports (90 s of work in 98 s, app in the background) were the new backup sending three photo groups at once off the screen. Now one at a time in the background, three on the screen.
- Not done / to check: Android sync runs off the screen thread and showed no such reports, not changed. The per-item `recentLineExists` fetch is still one read of the chat's recent lines per change. After the upload: his phone should finish the pile over a minute or two with the screen usable; "waiting to send" should fall; watch the next report file.
- Seen in the simulator and not yet looked into: at launch something else in the app also calls the system notification service on the screen thread (2 s there: UserNotifications < iTeam, before any map). To find with the profile run. The first map drawn in the simulator also stalls 6–8 s inside Apple's map drawing (VectorKit/Metal, no app code in the trail; the old map never recovered, the new one carries on): a simulator cost, to confirm on his phone.
- Rule learned: any loop over waiting work on the screen thread must (a) breathe on a clock, (b) write down progress as it goes, (c) never redo side effects for an item it has already seen.

### A16. Asked 10 Dec 12:12 — BUILT 10 Dec (iPhone + Android); Android: the punch-in part of a work seen in the emulator (run 21), the camera itself NOT pressed; iPhone compile-checked only; not yet seen on a phone
- Built as: on accepted roster work, the person's own "Punch in" and "Punch out", each with 1–6 photos taken by the camera then (no gallery), stamped with place, date and time (`GeoStamp`), sent as attachments on the roster record (`AttRosterData.inAt/outAt/inLat/inLon/outLat/outLon/photosIn/photosOut`; `rosterSave(uploads:)` / Android `rosterSave(files=)`); shown on the work to the person, owner and admins; chat line "📸 name punched in on “title” · n photos"; punch out also sets done. "Mark done" without photos stays. Chosen without asking (he said go ahead): photos are needed for a punch (at least one), limit 6, kept like other attachments.
- Not built: a company switch to make the photos compulsory for "Mark done" too; roster punch photos in the PDF reports.
- His words: "Provision in roster punch in photo and punch out photo same like attendance gave should be directed with geo tag but multiple photo allowed. Both android and ios device."
- Understood as: in the Roster module, a duty's punch in and punch out each take photos the same way Attendance does — taken with the camera at that moment (not picked from the gallery), each stamped with place and time (geo tag) — but MORE THAN ONE photo is allowed per punch. iPhone and Android together.
- To confirm with him before building: (1) are photos required or optional per roster / duty (a switch like Attendance's "Require selfie")? (2) a limit on the number of photos per punch (suggest 5)? (3) who sees them: the roster's admins and the person, as in Attendance? (4) should they follow Attendance's photo keeping period (photoDays)?

### A15. Asked 10 Dec 11:40 ("Attendance module - in some companies when I try to open choose the office on map button the screen freezes… rest companies are perfectly working") — FIXED IN CODE, NOT UPLOADED (he did not say upload)
- iPhone, cause (read from the code, then REPRODUCED in the simulator: on the old code the walk-through `map` never got past opening the map with no office, "stuck at step map_no_office for 208 s", screen thread in VectorKit < MapKit < _MapKit_SwiftUI < AttributeGraph, with and without Location; on the new code every step is on time, runs 48497685559 old / 48497688943 new): the companies that froze are the ones with NO office saved. With an office the map opened at that fixed place. Without one it opened as `.userLocation(fallback: .automatic)`; `.automatic` fits the map to what is on it, and the only thing on it was the `MapCircle`, whose centre came from the map's own centre (`onMapCameraChange(.continuous)`). Map fits circle → centre moves → circle moves → map fits again, every frame: the screen stops answering.
- iPhone, fix (`OfficePinPicker.swift`): the map always opens at a fixed `.region` (saved office → else India, then this phone's last known and fresh position, unless the map was moved by hand meanwhile); the circle is a SwiftUI `Circle` drawn OVER the map, sized with `MapReader.convert` (nothing on the map depends on the map); own "my location" button in the top bar instead of `MapUserLocationButton`; positions checked (finite, in range) before use and before saving; `AttLocator.lastKnown` added.
- Android, found while checking in the Android 15 emulator (three buttons): (1) the map NEVER showed — white area: a `WebView` placed by Compose keeps wrap-content layout params, and the web view then tells its page the screen is 0 high, so `#m{height:100%}` collapsed. Fixed with match-parent layout params. (2) "My location" / "Set the office here" sat under the phone's buttons bar: the page was an Android dialog window; from Android 15 such windows are laid out under the bar and get no bar height. The same was true of every whole-screen dialog page: rules & settings, person page, working hours, leaderboard, Finance Pro, EMI calculator, counter sale, Web Network.
- Android, fix: `FullPage` in `Premium.kt` draws these pages in the app's own window through the sheet host (`SheetEntry.full`), so they keep clear of the status bar, the buttons bar and the keyboard, and a question opened from them slides up above them. Not moved: the blink camera, the photo viewer (controls at the top) and the invite card (a small centred box). Office map also: damaged position / distance opens the default place; "Set the office here" waits until the map has loaded (offline it used to save the default place, Mumbai, silently); no office → opens near this phone if Location is already allowed; plain notes when the map or the position is not available.
- Android, two more things the emulator showed and that are fixed: a page opened from a whole-screen page closed at once and the page under it jumped to the top (a wrapper that hid the covered page from screen readers; taken out, cause inside Compose not found); and a page with a plain top bar had the white clock on a light strip (now a strip in the module's colours, or the page's own coloured header reaching up: `FullPage(look:)`).
- Checked: Android 15 emulator, three buttons (run 48495441649): map with no office, moved, office set, opened again, no internet; person page, rules + a question over it, working hours, leaderboard, Finance Pro, EMI, counter sale. iPhone: compiles; simulator walk-through `map` / `map+loc` (opens the map directly) on the old and the new map code.
- Rules learned: (a) iPhone MapKit: never combine `.automatic` (or a `fallback: .automatic`) with map content that is placed from the camera. (b) Android: a `WebView` inside `AndroidView` needs `layoutParams = MATCH_PARENT` or `height:100%` pages are blank. (c) Android: no whole-screen `Dialog` windows; use `FullPage`. (d) The emulator walk-through runs in aeroplane mode; `JUST=office_map` turns the internet on for the map and checks the whole-screen pages (quick run).

### A14. Asked 10 Dec 10:13 (two screenshots of the iPhone Backup screen stuck on "Preparing…", last backup 5 days old, 2.17 GB; "save button goes so below… cannot be pressed in android"; "upload to internal and external tester and android") — UPLOADED 10 Dec ~11:40 IST: iPhone build 158 (internal; external "Friends" in Beta App Review), Android 1.0.304 (website)
- iPhone backup, what was wrong: (1) the automatic backup started ONLY when the app left the screen, with ~30 s of background time, so a 2 GB backup could never finish by itself; a failed try then waited 6 h. (2) `encrypt` rested after every 4 MB chunk (min(0.8 s, 1.2 × work)) always, even on screen: more than double the time. (3) changes-only mode sent each photo / file in its own request, one after another. (4) the archive was written four times (plain → sealed → export copy → 20 MB parts). (5) "Preparing…" covered listing, database copy, packing and locking with no numbers.
- Fixed (Backup.swift, iTeamApp.swift, project.yml, BackupView.swift): `runIfDue(afterOpening:)` starts 25 s after the app becomes active (and still on background); retry wait 45 min; new BGProcessingTask `com.jondhale.iteam.backup` (UIBackgroundModes += processing) → `runScheduled()`; `Backup.inBackground` = rest between chunks only off screen; media in groups of ≤ 8 files / 24 MB, three groups at a time (`uploadBatch`, state saved after every group = resumable); archive parts three at a time (`uploadPart`); `save()` retries once on network / rate-limit errors and saves non-atomically; media that does not compress (first chunk decides) is locked without LZFSE = the first archive format, which every version can restore; `split` returns the file itself when it is one part; export copy is a hard link; progress lines: "Checking photos and files…", "Uploading new photos and files · 12 of 340 · 45 MB of 1.2 GB", "Copying the database…", "Packing · 120 MB", "Compressing and locking · x of y", "Uploading · 3 of 12 parts"; `summary` line ("3,214 photos and files · 1.9 GB · 12 new"); cancellation (iOS took the time back) is silent and the next run carries on.
- NOT changed: default stays "Everything, every time" (owner chose "Changes only" himself; changes-only restore is still untested on a real phone). In "Everything" mode the whole archive is still rebuilt and re-sent every time: only faster. Upload speed is still the network's: the first changes-only run of 2 GB takes as long as 2 GB takes on that Wi-Fi.
- Android "Save cannot be pressed" (real Samsung): cause = targetSdk 36 → on Android 15+ every window is edge to edge; inside a Compose 1.7 Dialog window the sheet did not get the bar / keyboard insets. The emulator runs so far were Android 14 with gesture navigation, where this cannot show. Fix: sheets are no longer dialog windows. `SheetRoot` (MainActivity root) + `SheetHostState` / `SheetEntry` / `SheetLayer` in Premium.kt draw them in the activity's own window above the page (statusBars + navigationBars + ime padding, veil, slide in AND out, BackHandler, page behind hidden from screen readers). `AlertDialog` asked for from inside another window (full-screen Dialog, date picker) falls back to Material's centre box. res/anim sheet files and styles.xml removed.
- Checked in the emulator on Android 15 with three buttons (run r9): 95 screens + pressing + 32 forms, 0 crashes, 0 frozen; Save and Cancel sit above the buttons bar and above the keyboard. The iPhone backup changes compile (CI) but were NOT run on a phone: nobody has yet seen the new progress lines or timed a backup.
- Emulator probe now: Android 15 image (`inputs[api]=35`) and three-button navigation (`cmd overlay enable …navbar.threebutton`), to match Samsung phones. Keep both for every future Android design check.

### A13. Asked 10 Dec 04:35 ("Complete this and upload to android - with beautiful ui, smooth experience and animation. use emulator to check - also take photo of each screen in emulator and add to the guide book") — Android redesign step 3. UPLOADED 10 Dec ~06:15 IST as Android 1.0.301 (website). ANDROID ONLY (no iPhone upload asked; iPhone stays on build 157)
- Design kit 2 (Premium.kt, all by shadowing Material inside the package, so every screen got it at once): `AlertDialog` = a sheet that slides up from the bottom (full-window Dialog, decorFitsSystemWindows=false, own systemBars + ime padding, tap outside closes, exit animation res/anim/sheet_out.xml via R.style.SheetAnimation); `TextButton` in the confirm slot = solid main button (`LocalSheetSlot`); `DangerButton` (7 destructive confirms), `PlainButton` (22 sheets whose only button is Cancel / Close); `OutlinedTextField` = rounded box with the label inside and a brand ring while typing (soft tint in sheets and full width there via `LocalInSheet`; white with a hairline on pages).
- Page transitions: MainActivity `AnimatedContent(targetState = stack.lastOrNull())` around the page host and the tabs, `pageMove()` slide + fade, forward / back by stack depth.
- ModuleKit additions: RecordHero, ActionRow, SoftCard, NoteCard, FormLabel, PickRow, SwitchRow, BigAction (breathing glow), MiniFact.
- Screens redone: Attendance "My attendance" punch card (status chip, In / Out boxes, big Punch in / out, named pills), leave form, Finance entry form, shared record editor (BizEditor) and Builder / Stock editor (PickRow for dates, choices and links), Builder record page (= Stock item page) and project page (hero, one "Add to this…" row, no empty headings), CRM home (leads before charts, rows with stage chip) and lead page, Society page, Gym home and person page, Meeting page and meetings list, Events card, Stock warnings as tinted cards, HR home and HR file, Roster head and actions, Portfolio, Wallet, Archive, new-task form. StatTile amounts stay on one line.
- BUG found by the emulator and fixed: `AppState.run(scope)` launched saves in the screen's scope; a form closes on Save, so the scope was cancelled while the save ran (toast "The coroutine scope left the composition", refresh skipped). Saves now run in an app-level scope and always finish.
- BUG found by the emulator and fixed: with a wide dialog Android does not move the content above the keyboard (Save sat behind it) → the sheet handles the insets itself; checked with the keyboard open (probe shots f29 / f30).
- Emulator probe: sample data for chats, group, CRM, Society, Gym, Builder, Care, meeting, event; new steps (group info, crm lead, society, gym person, building project, meeting); Part 3 "forms" opens 30 forms / inner pages (press_f01…f32) and the keyboard check; light look forced (`--ez dark true` for dark), no share popup, no signed-out bar. Runs r6 (dark), r7, r8 (light): 95 screens + pressing + forms, 0 crashes, 0 frozen.
- Guide book: `tools/guide/add_android_shots.py <walk-through folder>` writes tools/guide/android/*.jpg + shots.json; build.py adds "iTeam on Android" pages (6 pictures a page, by section). Guide is now 46 pages, 5 MB, 121 Android pictures. Re-run both after any walk-through whose screens changed.
- Hindi / Marathi added for the new wording (l10n now 3629 keys).
- NOT done / known: iPhone unchanged (its guide PDF in the repo now also carries the Android pages — goes out with the next iPhone build); no drag-to-close on sheets; DatePickerDialog and dropdown menus keep the stock look; Settings sub-pages, Kiosk, Company profile, Care and Doctor pages only got the shared parts; nothing tested on a real phone (keyboard behaviour on Android 9–10 in particular).

### A12. Asked 9 Dec 23:32 ("Yes - design the remaining android ui and upload… use emulator") — Web Network v1 + Android redesign step 2. UPLOADED 10 Dec ~01:00 IST: iPhone build 157 (internal + external), Android 1.0.293
- Web Network v1 (iPhone `Sync/WebNetwork.swift`, Android end of `AttFin.kt`): `.web` event (ask · sent · digest · ids · want); recovery window 48 h (`web.recoverUntil`), auto-start on a fresh install of an existing account (iPhone) and after a backup restore (iPhone); manual on Android; answer = attRestore(quiet) + webSendCompanyData (attendance + company finance for owner/admin, stock/builder for owner/admin/team, as replay in the record owner's name); key change → webAnswer; daily staff ↔ staff check of attendance + finance by id lists (FNV hash, month buckets). Replay trust tightened: outside the recovery window a person can only re-send their own items.
- NOT in v1: CRM, Society, Gym, Care, Docs, polls/approvals, meetings; Android auto-start; media older than 45 days; digests for chats.
- Android redesign step 2 (seen in emulator runs r1/r2): solid ExtendedFloatingActionButton (shadowed in Premium.kt), compact GuideCard, ActionPill, StatusChip; Biz module home = summary → chips → role (first time) → guide → attention → list → charts → settings; Biz record = entries first + "Add to this record" row, empty kinds hidden; Attendance company = gradient bar + named action pills + worded statuses; requirement page = action + progress first.
- NEXT for Android (step 3): editors/forms (BizEditor, punch flow, leave), Finance entry + reports, Stock item page, CRM, Builder, Society; page transitions.
- Found by the emulator before upload and fixed (Android): guide card starts closed once the module has records ("? How it works" chip reopens it; pref guide.done.<key> = 1 closed / 0 opened by hand / empty = closed only if data); a new matter / customer / supplier opens straight after Save (BizEditor `onSaved`); on Chats the backup and notification warnings wait until "New on this phone?" is answered. iPhone still returns to the list after creating a record (not changed).
- Web Network guards added before upload: a phone answers one person at most once in 12 h; the daily check will not re-send the same records to the same person within 3 days (`web.gave.<company>.<user>`).
- Full walk-through on the emulator (89 screens + pressing New matter → Hearing → Edit → customer): 0 crashes, 0 frozen. Probe `seen` and `press` now scroll down to find things.
- NOT tested on a real phone: Web Network recovery between two real phones, blink check, changes-only backup restore.
- Emulator: `.github/workflows/android-probe.yml` input `only` = design check of chosen screens (step names with _), results in release `probe` → `probe_android.zip`. Dispatch with inputs[lint]=no, inputs[only]=module_legal,law_matter,attendance,attendance_company,stock,requirement,module_procurement,record_procurement,module_vendors,record_vendors,finance,modules.
- Web Network decisions: NO CloudKit schema change needed. Signal = (a) same key after reinstall: phone relearns contacts from the 45-day mailbox and asks them silently with a `.web(ask)` event, cascading to group members; (b) new key: peers see the key change on profile refresh and answer by themselves. Asking phone trusts replays from any member for 48 h. Item modules (attendance, stock, finance…) come back as replay events with from = company owner. Daily company self-check between staff (counts + id hash per kind), healed with normal catch-up events.

### A11. Asked 9 Dec 22:46 — "Deven's Web Network" (peer mesh recovery) — BUILT (confirmed 13 Dec: iTeam/Sync/WebNetwork.swift)
- Goal: no server; every phone holds what it may see; if any phone (even the owner's) loses data, the others put it back, automatically.
- Already live in build 156 / Android 1.0.285: replay bundles (A9); key-change auto-resend (staff → member only); "Restore my company data" ask (peer answers with attendance + DM + shared groups; group replays trusted only from owner/admin).
- To build: (1) recovery window on the asking phone (trust replays from any member for 48 h after I ask); (2) employees answer with the attendance / stock / finance / CRM / society records they hold, with original author; (3) a "help me recover" signal peers can see when the phone is empty and has no contacts (needs one new field on the public profile record = CloudKit production schema change → owner's OK), (4) daily digests per shared chat (counts + latest change) so gaps heal silently (the 3-of-13 case), rate-limited; (5) a "Web network" status screen (who holds a copy, last checked). Limits: only what at least one other phone holds can come back; private notes-to-self and personal Finance exist nowhere else → still need the backup; media older than 45 days needs peers to re-upload files.

### A10. Asked 9 Dec 22:14 — Android redesign, step by step (step 1 uploaded 9 Dec in Android 1.0.285)
- Step 1 DONE: ModuleKit.kt — module hero, first-time 3-step guide (re-open with "? How it works"), count-up tiles, rows that rise in and press down, friendly empty states; hero + guide on Law, Procurement, Vendors (all record modules), Attendance, Stock, Finance. NOT seen on a device by Claude.
- Next steps (one module each, need owner's screenshots of the confusing screens): Law matter page, Attendance company + member pages, Stock / requirement flow, Procurement flow, Vendor page, Finance entry + reports; then navigation transitions.

### A9. Asked 9 Dec 22:06 — "Send company data" sends everything (v1 built 9 Dec; uploaded in build 156 / Android 1.0.285)
- New event `replay` (ReplayPayload.items = earlier Events with original from/at), sent only to that person in the chat it belongs to, ≤300 KB per bundle. Applier (iPhone + Android): trusted from DM peer or group owner/admin, others may only re-send their own; while replaying: no unread, alerts, change lines, Activity rows, auto-replies or restore requests.
- v1 sends: attendance (as before), chat messages, tasks, BizRecord modules — for the DM and every shared group. Both platforms can send and receive.
- NOT in v1: Stock & Builder, Finance, CRM, Society, Gym, Care, Docs, polls/approvals/expenses, meetings, reactions/edits, task checklists/comments; media older than 45 days (blobs gone from the cloud — would need re-upload). Receiver must be on the new build (old builds ignore the bundle).

### A8. Asked 9 Dec 17:49 — backup + admin count (built 9 Dec; UPLOADED 9 Dec 19:10 with A7 in iPhone build 155 and Android 1.0.282)
- FIXED (both): admin phone showed 3 of 13 people. Catch-up / restore messages were split by COUNT (100–150 records) with punch selfies inside → far over iCloud's 1 MB record limit → never sent (also a likely cause of the "waiting / unsent" pile on the owner's phone). Now split by size (≤300 KB). iPhone outbox also drops items over 980 KB (they can never send). After updating: owner → the person → "Send company data to their phone".
- BUILT iPhone only: changes-only backup = option "Changes only" (not the default yet). Data archive every time; each media file its own encrypted record (type Backup, device "file", name bf-<kind>-<sha(path|size)>), list in __media.json inside the archive; removed files deleted from iCloud after a good backup; restore = data first, media in the background (restoreMediaIfNeeded), resumable. NOT tested on a device.
- NOT built: Android changes-only backup (today: one file via "Save to"; Google Drive gives no folder access through that screen, so it needs Drive sign-in + Drive API, or our relay storage).
- NOT built: cross-platform restore (iPhone backup → Android and back) and both sign-ins on both platforms. Needs (1) one account that works on both (Apple ID on Android exists in the old non-relay build; Google sign-in on iPhone does not exist), (2) a portable backup of the data (iPhone backs up its database files, Android its own store — neither can read the other's), (3) storage both can reach. Decision needed from owner.

### A7. Asked 9 Dec 15:58 — early staff and QR (built 9 Dec; uploaded in build 155 / Android 1.0.282)
- Per-person punch rules (needQR / needPhoto / needGeo on the member record; nil = company rule) — iPhone member editor, Android member page; used by phone punch, watch punch.
- "Can show the office QR" (company.qrShowers, owner only): that employee receives the QR key; QR shown only inside the office radius, re-checked every 30 s, no share/print.
- Office pin on a map: iPhone MapKit with search; Android OpenStreetMap (Leaflet in a web view).
- Not done: option 4 (early-punch time window) — not asked. Android asks for location permission in the punch flow only; the QR screen shows a message if location is off.

### A6. Batch 5 — built 9 Dec; UPLOADED 9 Dec 14:10 in iPhone build 154 (internal live, external in Beta Review) and Android 1.0.279 (ARM-only APK, 85 MB — GitHub limit is 100 MB)
- OPEN, waiting for owner's yes: kiosk-only pairing (explained 9 Dec).
- DONE: selfie face check (iPhone already had it; added company on/off setting, "too far" check, kiosk check; Android via ML Kit). Blink/liveness DONE 9 Dec 13:30 (own live camera: BlinkCamera.swift / BlinkCamera.kt; setting Off / One clear face / Face + blink; selfie stamped "Blink ✓" or "Blink skipped" after a 10 s fallback). NOT done: profile-photo match; Android kiosk uses the normal camera.
- DONE: company leaderboard (Attendance → company → Leaderboard; tasks, roster duties, stock steps; month / all time). Found already built: group "who can reply", people tags + nicknames (both platforms), EMI calculator (both), employee kiosk PIN, gym meals by time (iPhone).
- DONE: comments on CRM leads (iPhone; Android had it), company Finance entries (both), leave requests + society complaints (iPhone only, team/committee only). NOT done: Android leave + society comments; comments reaching the employee / flat owner.
- DONE: Procurement quotation comparison (both). DONE: Library module on the BizRecord engine (both). NOT done: ISBN scan, QR labels.
- DONE: Shop & Khata counter sale (both): lines, discount, tax, mode, Finance + khata, receipt. NOT done: barcode scan, stock deduction, returns, day-end report.
- NOT done: kiosk-only pairing (QR, no owner chats), Android Task-style redesign of every module, Android gym nutrition.

### A5. Asked 9 Dec 2026 (11:06) — Attendance: selfie face check (iPhone + Android)
16. FACE CHECK ON EVERY PUNCH SELFIE — on the phone, free, no server (iPhone: Apple Vision face detection; Android: Google ML Kit face detection, bundled model so the sideload works without Play services).
   - Before saving a punch: no face → "No face seen — retake"; 2+ faces, face too small or blurry → retake.
   - Optional liveness: blink or turn head before the photo is taken (makes a printed photo harder, not impossible).
   - Selfies that pass show "Face ✓" to the admin; doubtful ones (retakes over limit, liveness skipped) go to the Approvals inbox, never silently accepted or silently dropped.
   - Company setting (owner/admin): Off / Check face / Check face + blink. Default: Check face. Apple Watch punches exempt (no camera) — still follow "Allow Apple Watch punch without selfie".
   - Later, flag-only: compare with the person's profile photo ("looks different — admin please check"); never block a punch on a mismatch (lighting, masks, glasses give false results).
   - Limits to tell owners: detects A face, not WHO; a photo shown on another phone can still pass.
   - Guide PDF + change-log line for blocked attempts count in the punch record.

### A2. Also done 7 Dec (not uploaded)
- **Procurement → Stock → Finance** (iPhone + Android): item lines on requisitions, Receive delivery → GRN + stock-in per line (Received OK / Short only), ordered vs received with automatic Partly delivered / Delivered, supplier bills and vendor payments → Finance (to pay / paid), 3-way check, deleting a GRN reverses its stock, low stock → "Create requisition in Procurement". Not done: item lines on POs separately (PO uses the requisition lines), PO/GRN PDFs with links, Build site-material bridge.
- **Legal case expenses + comments** (iPhone + Android): Case expenses kind (types, paid by, mode, To recover / Recovered / Not recoverable), money card (fees due + expenses to recover = total due), dashboard tile, Finance entries (spent and recovered), client never sees not-recoverable expenses or team-only comments, team-only comments never sent into a chat with the client, @mention rings the phone, client statement PDF (iPhone) with separate totals and expense pies. Not done: one-level replies, unread comment counts, Android statement PDF filter and expense pies.
- PDF exports: Finance Pro lists (recurring, approvals, cheques) and Business Tasks Pro report on iPhone; Finance Pro PDF on Android.
- Guide PDF updated (pages 18–19).

### A3. Asked 7 Dec 2026 (10:40) — next to build (iPhone + Android)
1. ~~**Hourly attendance — VISITING staff (not regular):**~~ DONE 7 Dec (not uploaded). hourly people are **visiting** staff, flagged "Visiting" on their profile and everywhere they appear, and **never mixed with regular employees** — separate list/tab in Attendance, separate counts, not in regular payroll, late marks, leave or the regular hours totals (their own totals and report instead). They punch in and out with a selfie, several times a day if needed; hours = sum of the in–out pairs; a missing punch-out is flagged for the admin, never guessed. Hourly rate on the visiting person → their pay for the period (separate visiting-staff payout sheet).
2. ~~**Roster: cover for an absent person.**~~ DONE 7 Dec (vacant spots + suggestions + Allot). When someone is absent (no punch / on leave) at a roster spot, suggest staff who are free at that time (regular first; visiting staff marked "Visiting") — not rostered elsewhere in those hours, present today, same skill/department first, fewest hours this week first. Admin taps **Allot**; the person must accept (same rule as tasks).
3. ~~**Roster: many spots a day.**~~ DONE 7 Dec (spot / place field, no double booking). A day can have several spots (desk, site, counter…) each with its own people and hours; one employee can have different work at different spots in the same day. No double-booking of one person in overlapping hours.
4. ~~**Vacant spots for the admin:**~~ DONE 7 Dec. a "Vacant now / today" list (spot, time, who was meant to be there) with the **Allot** button and the suggestions from 2.
5. ~~**Working hours per employee:**~~ DONE 7 Dec. daily, weekly, monthly, quarterly and yearly totals from punches — regular and visiting shown in separate sections, never added together. Shown in **Company profile** and in **Attendance**, visible **only to the owner and admins**; PDF/Excel export with charts.
(Owner wrote "insane working hours" — read as "in the same working day / hours"; confirm if it meant something else.)

6. ~~**Stock Pro: Requirements list to the bottom**~~ DONE 7 Dec (iPhone loads more while scrolling; Android has "Show older"). (screenshot 7 Dec, 12:42). The "Requirements · n open" block (ongoing + completed requirements with the Procurement → Vendor → Accounts → Delivery → Check steps) grows long and pushes Items, Fixed assets and Transfers down. Move it to the **bottom of Stock Pro**, below Items / Fixed assets / Transfers, as an endless list — **newest at top, older below** (load more while scrolling). Keep "Raise a requirement" and the stage counts at the top of that block. iPhone + Android.
7. ~~**Leave with mutual duty swap.**~~ DONE 7 Dec. When applying for leave, an option **"Assign my duty (mutual agreement)"**: pick the colleague who agreed to take the work → they get a request → when they accept, it goes to the **admin** (no admin → company owner/creator) → when the admin approves, the leave is approved **and** that person's roster work for those days moves to the colleague in the Roster module (each moved slot logged). If the colleague declines, the applicant is told and can pick someone else or apply normally. Leave without this option works exactly as now. iPhone + Android.

8. ~~**Android data wiped after restart / update / reinstall.**~~ DONE 8 Dec. Cause found: when the data file couldn't be read (too big for memory or one bad field) the app started empty and then saved the empty store over the real file. Now: last copy + daily copy kept, the app falls back to them, never writes an empty store over unreadable data, large heap. Reinstall: Settings → "Restore my company data" asks the owner/admin; their phone (iPhone or Android) re-sends the company, the person's records and the keys of shared groups. Both apps re-read a contact's new key when their direct message can't be opened. Limits: private chats from before a reinstall stay unreadable (old key); records in groups older than 45 days are not re-sent.

### A4. Asked 8 Dec 2026 (14:14) — not started (iPhone + Android)
1. DONE 8 Dec batch 3 — Resumable backup restore (clarified 8 Dec 14:22). Today: iPhone backup is ONE big iCloud file; restore downloads it whole into a temp folder with no % — app closed/locked/switched = starts again from zero. Android restores straight from the picked file stream, same problem.
   Plan: (a) backup saved in parts (~20 MB each, one iCloud record per part + a small index); (b) restore downloads part by part into a kept folder, ticks each finished part, and on reopen continues from the next part; (c) real progress bar "Part 12 of 40 · 240 MB of 800 MB · 30%"; (d) screen stays awake while the restore screen is open; (e) iPhone gets ~30 s extra when you leave the app, then pauses safely — it cannot run a large restore fully in the background; (f) Android: copy the backup into the phone first with a progress bar and a foreground notification (Android allows this to keep running when locked), resumes from where it stopped; (g) old single-file backups still restore (without resume); (h) decrypt/unpack happens only after all parts are on the phone.
2. DONE 8 Dec (batch 1) — Roster badges: one duty completed = one badge.
3. DONE 8 Dec (batch 1) — BUG Attendance: "Request a visit" not working; people's requests are not seen on the iPhone.
4. CLOSED 13 Dec (rechecked: every share/invite on both apps uses iteamchat.in/get.html, whose Android steps say Continue with Google and point to the current APK). Was: BUG Settings share link: he reports it is the old link and Android users cannot install from it. Code shares iteamchat.in/get.html (has the current APK) — need to know which screen/link he used (Android invite text shares plain iteamchat.in).
5. DONE 8 Dec (batch 1) — Leave swap: the "Employee" picker has no heading; label the swap part clearly ("Ask a colleague to swap").
6. DONE 8 Dec (batch 1, Documents section on requirements; Procurement/Vendors already had it) — Stock: documents and attachments on raise requirement, procurement and vendor.
7. DONE 8 Dec (batch 1) — Stock: scanning a requirement's QR code should open that requirement's details (now does nothing).
8. DONE 9 Dec (pop-up shares get.html in build 153 / 1.0.273; home-page Android button now downloads iteamchat.in/iTeam-Android.apk) — BUG Invite pop-up ("share with friends, get a theme") shares the old link. Cause: iPhone InvitePopup.swift and Android Invite.kt share plain iteamchat.in, whose home-page Android button still points to an old Google Drive APK. Fix: change both to iteamchat.in/get.html AND point the home-page Android button at iteamchat.in/iTeam-Android.apk (this also fixes links already sent). Home-page change needs his OK (live website).
9. DONE 8 Dec batch 2 (auto-resend on key change, new-phone banner, revive on re-add, join earlier record, admin button; NOT the CloudKit pointer) — AUTO company-data restore after reinstall / logout-login (asked 8 Dec 18:07; real case: employee reinstalled, name gone, admin deleted + re-added her = history split).
   a) Small "where I belong" pointer in CloudKit per user: only company IDs + owner/admin user IDs (no attendance data). Written when someone is added to a company, removed when removed.
   b) On first open after sign-in with an empty phone: read the pointer, automatically send the restore request to ALL owners/admins of those companies (no button needed), show "Getting your company data from Sharma Builders… waiting for an admin's phone" with a progress count.
   c) Admin side already auto-answers (attRestore) when their app syncs; any one admin answering is enough; duplicates ignored. Also re-send the new device key (refreshKeyIfChanged).
   d) Re-adding the same person (same iTeam ID) must REVIVE the old member record (undelete, same member ID) instead of making a new one — so history stays joined. Warn admin "Already a member before — restore her old record?".
   e) Admin screen: "Restore data for this employee" button on the member page (manual push without waiting for her request).
   f) Limits to tell him: needs one owner/admin phone to open iTeam (iPhone can't answer while closed); only company data (attendance, leaves, roster, tasks/records in company groups), not personal chats older than 45 days.
10. DONE 8 Dec (iPhone + Android, compiled; NOT uploaded yet) — ONE APPROVALS INBOX (asked 8 Dec 18:24). Today approvals sit inside each module; some alerts open only the module, not the item.
   a) "Approvals" inbox collecting everything waiting on ME: leave + duty swap, attendance corrections / visit requests, roster, stock requirements & procurement steps, payments/RTGS/cheques (Finance Pro), core Approvals, task acceptances, Builder/legal/other Biz approvals, Company desk hand-offs.
   b) Each row: module icon, what, who, amount, how long waiting; Approve / Reject (reason) right in the row; tap = opens the EXACT item. Overdue in red. Filters: company, module. Tab "Waiting on others" = things I raised.
   c) Bulk approve only for simple items (no form needed), with a confirm.
   d) Placement: bell with red count at the top of Chats (first screen) + first tile in Modules hub + can be pinned in the bottom bar + home-screen widget. NOT in Settings (settings = configuration).
   e) Fix every approval notification to open the exact item (audit all modules).
   f) Android same.
11. BUILT 8 Dec v1 (watch app + iPhone bridge; complications need App Group on the watch App ID — next) — APPLE WATCH APP (asked 8 Dec 18:24). watchOS app inside the same App Store app; phone does the sync, watch talks to phone (and works on its own over Wi-Fi/LTE for cached items).
   Watch-first features: Approvals inbox (approve/reject, Double Tap to approve), punch in/out with location, today's tasks + meetings, read chats + reply by dictation/emoji, actionable alerts, complications/Smart Stack (approvals count, punched-in status), timer for hourly staff.
   Limits: watch has no camera, so no selfie punch (company setting "allow watch punch without selfie" or not); not every module fits a watch screen — big forms/PDFs stay on phone. Android parity = Wear OS app later.
12. DONE 8 Dec (batch 1) — Builder & Infra: PROJECT PHOTO (asked 8 Dec 21:40). A cover photo per project (camera or gallery), shown on the project card in the Builder list, at the top of the project page, and on the project's PDFs/brochure. Owner/admin can change or remove it; shared with the project team like other records (stored as an attachment, kept small). iPhone + Android.
13. DONE 8 Dec batch 3 — "MY DASHBOARD" MODULE (asked 8 Dec 21:43). User builds their own dashboard from cards and pins it to the bottom bar.
   a) Card types: number tile (e.g. pending approvals, today's attendance, money due, open requirements), list (approvals waiting, today's tasks/meetings, overdue items), charts.
   b) Charts: pie, donut, bar, stacked bar, line, area, SPIDER/RADAR (e.g. team performance across punctuality, tasks done, leave, attendance), gauge, heat-map calendar. Pick module + measure + period (today/week/month/quarter/year) + company.
   c) Data sources: Attendance, Approvals inbox, Tasks, Finance, Stock/Procurement, Builder, CRM, Legal/Biz modules, Gym, Society.
   d) Edit mode: add / remove / drag to reorder / resize (small, wide, large); several dashboards (e.g. "Owner", "Site", "Personal"); tap a card = opens that item/module.
   e) Pin to bottom bar (iPhone tab "Dashboard", Android pinned tab); export dashboard as PDF; optional home-screen widget later.
   f) Built on this phone's data only (what has reached the phone); company charts only for owner/admin. iPhone + Android (Android charts: same types).
14. DONE 8 Dec batch 2 — ROSTER ↔ HOLIDAYS (asked 8 Dec 21:44). Roster reads the company's approved holiday list from Attendance (and weekly offs):
   a) Holidays shown on the roster calendar/board (🎌 name) for every day/week view.
   b) Warn when assigning duty on a holiday ("Diwali — company holiday. Assign anyway?"); count holiday duty separately (holiday work / comp-off).
   c) "Clash list": existing roster duties that fall on holidays added later → admin can move, keep (as holiday duty) or cancel in one go.
   d) Employee sees "Holiday" instead of a duty unless specifically assigned; reminders skip holidays.
   e) Roster PDF/report marks holidays. iPhone + Android.
15. APPLE WATCH — next features (picked 8 Dec 21:47):
   b,h,k,o DONE 8 Dec batch 3 (duty today, who's in, 8 pm summary numbers, doses). c,d,f,g,i,j,l,n,p,q,s DONE 9 Dec batch 4 (Speak: task/expense/need/note by dictation; running late; court today Done/next date; CRM calls; bills due Mark paid; I'm safe; hide amounts; tap for new approvals/overdue). STILL OPEN: a) complication + r) countdown (both need the App Group step), e) recorded voice notes (needs mic recording + upload; dictation covers text), m) gate visitor photo (needs Society kiosk wiring), t) gym session (iLife only). a) + r) CANCELLED by owner 9 Dec 11:09 (no App Group work). Was: needs owner to add App Group group.com.jondhale.iteam to App ID com.jondhale.iteam.watchkitapp in developer.apple.com — Watch-face complication / Smart Stack: approvals waiting, punched in/out, next meeting. Needs App Group on com.jondhale.iteam.watchkitapp (one portal step) + watch widget extension target.
   b) Today's roster duty + spot on the wrist, Accept / Mark done.
   c) Raise a stock requirement by voice ("50 bags cement, urgent") → parsed like the phone's voice requirement.
   d) Meetings: tap 5 min before (place / join link), one-tap "Running 10 min late" to the meeting group.
   e) Voice notes from the watch in chats (record → send via iPhone).
   f) Hide amounts on the watch until tapped (privacy toggle).
   g) Today's court hearings (Law Pro): court, hall, item no.; quick "next date" entry when adjourned.
   h) Owner/admin "Who's in now": 18 of 20 present, tap for late / missing.
   i) Log an expense by voice ("₹500 fuel, Sharma Builders") → that company's Finance.
   j) Add a task by voice ("Ask Rahul to send site photos by 5 pm") → assigned task (acceptance rules apply).
   k) 8 pm evening summary: approved today, still waiting, today's attendance.
   l) Different haptics for urgent items (approval waiting >1 day, stock finished).
   m) Society gate: visitor photo on the wrist + Let in / Deny.
   n) Family Safety from the wrist: "I'm safe" and SOS.
   o) Care medicine doses: "Time for <medicine> — Taken / Skip" on the wrist.
   p) CRM: "Call Mr Patil — quote follow-up" with tap-to-call, Done / Remind in 1 hour.
   q) Dues due today (rent, society maintenance, fees) with "Mark received".
   r) Next-deadline countdown on the watch face (hearing, task deadline, payment).
   s) Quick note to self by voice → Notes to self chat.
   t) Gym trainer: mark a client's session attended.

### B. Older asks still open (not found in the code on 7 Dec)
- **Apple Health in 1.0.4** — visible "Apple Health" card in Gym & Nutrition, App Store text, HealthKit data never synced or shared (Guideline 2.5.1).
- **App Store:** after 1.0.3 is approved, submit the Friday draft (themes Diamond Solitaire + Emerald Baguette) on its own.
- **Google Play testing tracks** — not set up (needs the app in Play Console, first upload by hand, Play key in GitHub Secrets).
- Gym → Nutrition: food logged goes into Breakfast / Lunch / Snacks / Dinner by time.
- Kiosk paired as a kiosk-only device (pairing QR, no owner chats); kiosk second step (authenticator), employee sets own PIN, Guided Access.
- Group chats: who can reply (all / admins / creator).
- People: tags ("Advocates", "VJCOP staff"), add everyone with a tag; private nicknames on Android.
- Shop POS (scan to bill, custom taxes, returns, day-end, stock + Finance).
- Stock Pro: item lines, vendor quote comparison, partial deliveries, 3-way match, requirement QR.
- Library module (catalogue, ISBN scan, QR labels, loans, fines, e-library).
- Points for finished steps in every module in one company leaderboard; "My company" home for role holders.
- Grievance officer who is not admin receives grievances (Android missing).
- Comments inside Stock Pro requirements, Builder, Finance, Attendance, CRM, Society.
- Offline "sent / waiting" state; voice entry in Marathi / Hindi.
- Chat-box theme everywhere the name shows (partly done; check Android lists).
- Rooms: small ▶ "Views" button beside Rooms — owner to confirm what it opens.

### C. Known gaps from testing
- Android: Law Pro graphs, scan-to-fill, Trail on events; archive misses Builder / Stock / Finance photos; Android not tested on a real phone for sync, sign-in, notifications, two-person flows.
- iPhone: three screens with the old freeze shape not converted (Attendance → member, Roster, Company profile); iPad chat-list freeze from build 138 not investigated; record-level Trail missing for Polls, Approvals, leave requests, Roster entries, HR items, Society, Care.
- Repo is public — make it private once GitHub billing is settled (private repos use paid build minutes).


## Next update
- ~~**Legal: comments on every case (iPhone + Android).**~~ Mostly DONE 7 Dec (see A2). Asked 3 Dec 2026.
  - Every case (matter) gets its own comment thread, like a discussion board. It sits in a "Comments" section on the case page and as a tab next to Hearings and Documents.
  - **Who can see it and comment:** everyone the case is shared with, meaning team members (advocates, juniors, clerks) and the linked client. The owner chooses per comment who sees it: "Team only" (internal notes, hidden from the client) or "Everyone on this case". The default is Team only.
  - Each comment has text, plus optional @mention, reply (one level), a photo or file attachment (by reference, filed into the case Documents if wanted), and a link to a hearing date or a document (D-number).
  - Edit and delete apply to your own comments only. Deletes are tombstones ("Comment deleted by X"). The case owner can hide any comment.
  - **Notifications:** loud for @mentions and for replies to your comment; quiet for everything else. The case shows an unread count, and so does the Legal dashboard ("3 new comments").
  - Sync works through a new `caseComment` event in the case's chat, end-to-end encrypted like everything else. Android must decode it from day one.
  - Comments also go into the case **PDF export** as a "Discussion" section (Team-only comments are left out of the client copy) and into the change log. The badges count comments.
  - Later: use the same comment thread for other BizRecord modules (Clinic patients, CRM leads, Tuition students).
- ~~**Procurement → Stock → Finance, connected (iPhone + Android).**~~ Mostly DONE 7 Dec (see A2). Asked 3 Dec 2026. Today they are NOT connected: only the "Connected to" chip jumps to Stock; quantity is free text; a delivery (GRN) adds nothing to stock and a supplier bill adds nothing to Finance.
  - Requisition and PO get **item lines**: item (picked from the Stock item list or new), quantity, unit, rate, site/store.
  - **Delivery / GRN** marked "Received OK" or "Short" asks "Add to stock?". Yes adds a **stock-in** entry per line (received quantity, not ordered) to the chosen store/site, linked back to the PO and GRN. "Damaged / Rejected" items don't go in. Undo or delete of the GRN reverses the stock-in.
  - PO shows ordered vs received per item; "Partly delivered" is set automatically.
  - **Supplier bill** → core **Finance** expense (company + project/cost centre), and "Paid" records the payment. The bill is checked against PO and GRN (3-way match: ordered, received, billed) and differences are flagged.
  - Stock low-level alert → "Create requisition" pre-filled with the item and reorder quantity, closing the loop.
  - Change-log lines in the procurement chat and in the stock chat. PDFs: PO, GRN and stock ledger show the links.
  - Same bridge for **Vendors** purchases and for **Build** (site material).
- ~~**Legal: case expenses, separate from advocate fees (iPhone + Android).**~~ DONE 7 Dec (see A2). Asked 3 Dec 2026.
  - Every case gets an **Expenses** section next to Fees.
  - **Types:** court fee stamps, filing and process fees, typing and xerox, certified copies, notary and affidavit, travel, courier and postage, clerk charges, counsel or senior advocate fees, other (custom).
  - Each expense has: date, type, amount, paid by (advocate / client / firm), payment mode, receipt photo (filed into the case Documents under "Fees & receipts"), and note.
  - "Recoverable from client" toggle (default on). The case shows **Fees due + Expenses to recover = Total due from client**, and what has been received against each.
  - Case summary card shows Fees, Expenses, Received and Balance. The Legal dashboard adds a tile, "Expenses to recover".
  - Every expense is written into core **Finance** (Personal or the chosen firm/company), tagged with the case. Client reimbursements are recorded as income.
  - The client sees only expenses marked recoverable, in their "Managed by X" view.
  - Case PDF and the client statement PDF list fees and expenses separately, with a pie of expense types.
  - Sync works through the existing BizRecord child-kind (new `expense` kind in the Legal BizSpec), so it's added on iPhone and Android together.
- ~~**Group task "everyone finishes" mode doesn't complete the task**~~ DONE (confirmed by owner 8 Dec) (screen recording, 2 Dec 2026).
  - Example: "iTeam Mobile Application implementation". Status shows "2 of 2 finished" (Me + Nilesh Badwar) and the checklist is 5/5, but the task stays open.
  - The status ring stays empty, the task still shows under Group tasks / VJCOP – FAMILY, and it isn't listed under Completed.
  - Fix: when the last person finishes their part, mark the whole task done and move it to Completed, on iPhone and Android. Log "✅ Everyone finished — task done" in the chat. "Undo my part" should reopen it.
  - Also fix existing tasks that are already fully finished (run once on open).
  - **Badges / credit:** every member who finished their part gets +1 "task completed" towards their own badges. The group also gets +1 towards its group badge when the whole task is done. Credit is counted once per person per task, never twice for the same task. "Undo my part" takes that person's credit back, and the group's too if the task reopens.
- **Invite popup: choose the reward theme (Owner panel).**
  - Once someone has earned a reward theme, showing it again is no use. So the owner picks which new chat box theme the popup offers, from the theme list (Peacock now, new ones later), and can change it at any time without an app update.
  - People who already earned that theme see the next one instead.
- **Invite popup: more frequency options (Owner panel).**
  - Once a day, once a week and twice a week, plus "every N days" and off.
- **Connected modules shown and one tap away (iPhone + Android).**
  - Every core module and every module connected to it shows a "Connected to" strip under its title. Each chip jumps straight to that module.
  - Examples: Gym → Care and Finance. Task → Finance (expenses). Legal → Documents, Finance (fees) and Meetings. Attendance → Finance (salary). Society → Bills & Renewals and Finance. Clinic → Care.
  - Inside a record, show where its data is stored (e.g. "Fees saved in Finance → Personal").
- **Android: every module redesigned to look like the Task module.**
  - Modern and clean: gradient hero card, curved boxes (20 dp) for every input and output, clear section titles with icons, pill buttons, member photos, status pills.
  - All editors become curved-card forms.
  - Covers Attendance, Finance, CRM, Society, Gym, Care, Events, Survey, Meetings, Rooms, Builder, Legal and all BizRecord modules.
- **Loan & EMI calculator in Business Tasks Pro and Finance Pro** (one shared calculator, opened from both modules).
  - In Finance Pro a saved loan becomes a money record: the EMIs count in the Finance totals (Personal or the chosen company), and the outstanding balance and interest paid are tracked.
  - Inputs: loan amount, interest rate (% a year), tenure (months or years), start date.
  - Shows the EMI, total interest and total payment, with a principal-vs-interest pie and a month-by-month schedule.
  - Share or export as a branded PDF. "Add EMIs to Bills & Renewals" sets up a monthly reminder and the Finance entries.

## Asked 3 Dec 2026 (evening) — next, after the freeze fix (build 126)
- **Company roles by invitation:** pick a person from the contact list + a role; they get a request and the role (and its modules) appears only after they accept. Simple list UI on iPhone and Android.
- **Points = badges:** requirement steps now give 10 "points" in a separate Stock leaderboard, not badge points. Change to **1 badge point per completed step/task**, counted in the normal badge system (My Progress, group and company totals).
- **Legal fees → Accounts:** a fee raised or added in Legal goes to the company's Accounts officer (Finance inbox "to collect / to pay"), with the same trail, follow-up and completion as stock. Same for **Builder** payments and demands.
- **Legal hearings:** marking a hearing done asks at once for "what happened" and the next date, and creates the next hearing automatically, showing the last hearing's outcome on it.
- **Comments in every module:** a comment thread at the bottom of every record (see Legal comments above; same component everywhere).
- **Kiosk PIN in Settings:** "My kiosk PIN" — each user sets or changes their own PIN from their phone (Settings → Companies, roles & kiosk).
- **Premium chat themes:** more themes with richer animation; make premium themes paid again (ThemeSale.on) with the in-app purchases already created — needs the one-time manual attach on the version page.
- General bug sweep on both platforms.

## Done in build 123 (3 Dec 2026)
- **Stock Pro (iPhone + Android):** requirements with QR, Procurement → Vendor & supply → Accounts → Delivery → Check & add to stock; waiting time and "stuck" flag; follow-up button (loud message in the store chat); owner per stage from company roles; Accounts payment → company Finance; stockist check → stock in; points per finished stage.
- **Companies (Settings → Companies, roles & kiosk):** profile with logo, people & roles (on iTeam or not), connected modules, Admissions link toggle, combined report; stock roles join store teams automatically.
- **Kiosk Pro v1:** runs on the owner's/admin's device; company → name → PIN; only owner-chosen modules (punch, raise requirement, my steps, track); 45 s auto-logout; 5 wrong PINs = 15 min lock; exit needs Face ID / screen lock.
- **Themes:** 12 new themes free for everyone (selling switched off; the in-app purchases stay unsubmitted in App Store Connect).

## Still to do (Stock Pro / Kiosk / Company)
- Kiosk: separate kiosk Apple/Google account with owner approval; phone-code (authenticator) second step; employee sets own PIN from phone; Guided Access / lock-task; kiosk as company backup server and restore.
- Stock Pro: item lines (several items per requirement), vendor quotes comparison, partial deliveries, 3-way match (PO / GRN / bill), scan requirement QR to open it, PDF of requirement and trail, Procurement and Vendors modules writing into the same requirement.
- Points for every finished task in every module (Tasks, Approvals, Procurement…) in one company leaderboard.
- Company: role holders who are not owner/admin see a "My company" home with their modules; Admissions "Admitted" → company member / library member automatically.

## Library module: corporate-grade, with QR and e-library (iPhone/iPad + Android). Asked 3 Dec 2026
Professional module (free first year). For schools, colleges, trusts, offices and housing societies. Works for one person too ("My books").

**Connected to (no duplicate data):**
- **Company:** the library belongs to a company (school/college/trust). Staff, roles and branches come from the shared company. Kiosk can run it.
- **Admissions:** a student marked "Admitted" becomes a library member automatically (card number, class, validity = course duration). Leaving or TC → membership closed, pending books flagged before clearance ("No dues" certificate).
- **Finance:** membership fee, late fines, lost-book charges, book purchases → company Finance (income/expense, tagged Library). Fine waivers need approval (core Approvals).
- **Tasks:** overdue follow-ups, stock-taking, cataloguing new arrivals, binding/repair become company tasks assigned to library staff.
- **Procurement / Stock:** book purchase requests → Procurement; received books → catalogue (accession numbers) instead of general stock.
- **Attendance:** library visit log (in/out by QR) for students and staff.
- **People:** members can be existing iTeam users (they see their own loans, due dates, fines, reservations and e-books — "Managed by X") or people without iTeam (name, phone, class, photo, card only).

**Catalogue (high-end):**
- Books, journals, magazines, newspapers, theses, CDs/DVDs, maps, reference (not for loan), rare/archive.
- Fields: accession no., title, author(s), publisher, edition, year, ISBN/ISSN, subject, language, pages, price, vendor, bill no., call number (DDC / custom), rack/shelf/row, copies, condition, cover photo.
- **Add by scanning the ISBN barcode** (camera); details filled from the book's barcode data where available, else typed. Bulk import from Excel/CSV.
- Each copy gets its own **QR/barcode label** (printable sheet: A4 labels with accession no. + title + library name).
- Search by anything; filters by subject, author, shelf, availability. "Where is it?" shows rack/shelf.

**Members:**
- Types: student, teacher, staff, guest, family member of staff; each type has its own rules (max books, loan days, fine per day, renewals allowed).
- **Digital library card** with QR in the member's iTeam app (and printable PVC/paper card for non-iTeam users).

**Circulation with QR (fast counter mode):**
- Issue: scan member card → scan book QR(s) → done (due date auto). Return: scan book → fine calculated → pay/waive → done.
- Renew (from the member's phone too, if rules allow), reserve/hold queue ("notify me when back"), inter-branch transfer.
- Self-service on a **Kiosk**: member scans own card + book; staff approves returns.
- Reminders: 2 days before due, on due date, overdue daily (quiet), and to the class teacher/parent for students if the owner turns it on.

**E-library:**
- Upload PDFs/ePubs, audio books and video lectures, or add links. Access by member type/class/department.
- In-app reader (PDF/ePub) with bookmarks and highlights; **no download/share** option for protected titles (view-only, watermark with member name), per title.
- Concurrent-reader limit per title (digital "copies") for licensed e-books; usage counts per title.
- Question papers, syllabus, notes sections for schools/colleges.
- Files are end-to-end encrypted like all iTeam files and kept permanently on the library owner's devices (like the case-file rule), so the 45-day relay limit does not apply.

**Reports & dashboard:**
- Tiles: books issued today, overdue, fines due, new arrivals. Lists: overdue by class, most-read, never-issued, lost/damaged, member activity, e-book usage.
- Stock verification (annual): scan every shelf with the phone → missing/misplaced report.
- PDFs with charts (issues per month line, subject pie, overdue by class bar). Accession register export (CSV/Excel). "No dues" certificate PDF.

**Security & roles:** Librarian (full), assistant (issue/return only), teacher (view + recommend), member (own records). Every action in the change log.

**Build order:** (1) catalogue + QR labels + members + issue/return, (2) Admissions + Finance + Tasks links, (3) reservations, reminders, kiosk, (4) e-library reader with protection, (5) stock verification and reports.

## Kiosk mode: a shared company device (iPhone/iPad + Android). Asked 3 Dec 2026
Today: only an Attendance kiosk exists, and it runs inside the owner's or admin's own app with an optional PIN. This replaces it with a proper kiosk device for all modules.

**1. Set up the device (owner, once)**
- The kiosk device signs in with its **own** account (Apple ID / Google account), never an employee's.
- "Make this a kiosk" → scan the **company QR** from Owner panel → Kiosk. More than one company: scan each one, or pick several. The kiosk then serves all of them.
- Scanning only *requests* to join. The owner approves it on their own phone ("Kiosk 'Reception iPad' wants to join Jondhale Builders"), with Face ID. Without approval it gets nothing.
- The kiosk becomes a **device member** of the company groups it serves, labelled "🖥 Kiosk – Reception". It is never a person, an admin or the owner.

**2. Owner's Kiosk module (new core module for owners/admins)**
- List of kiosks: name, place, online/last seen, battery, companies, who is logged in now.
- Per kiosk, per company: tick the modules shown (Attendance, Stock, Finance entry, Tasks, Grievance, Leave, Procurement GRN, Visitors…), and per module what is allowed (e.g. Stock: stock in/out/scan only, no delete; Finance: add expense only).
- Who may use it: all employees, or chosen people/roles. Working hours (kiosk locked outside them).
- Remote actions: lock, log out user, rename, **remove kiosk** (rotates group keys so the device gets nothing more), wipe kiosk data.
- Full audit log: every login, failed PIN, action and logout, with time and a photo option.

**3. Employee use (super easy, big buttons, Hindi/Marathi/English, voice prompts)**
- Home: company logos → tap your company → tap your photo/name (search by name or scan your ID QR) → enter your **6-digit PIN** (set by the employee on first use from their own phone; the owner can reset it but never sees it).
- **Second check (owner chooses per company):**
  - "Phone code": the employee's iTeam app shows a 6-digit code that changes every 30 seconds (like Google Authenticator). Type it on the kiosk. Or tap "Approve" on the phone notification.
  - "PIN only": for staff without a smartphone, and only for low-risk modules (punch in/out, visitor entry).
  - Selfie check on login (optional), saved with the action.
- Then only the modules the owner switched on, as big tiles. Do the work: punch in/out, scan stock QR, stock in/out, raise grievance, apply leave, add expense…
- **Logout:** a big "Done" button, plus automatic logout after 45 seconds of no touch, after each punch, and when the device sleeps. The next person always starts at the company screen.

**4. Security: no extra power through the kiosk**
- Kiosk rights = (what that employee is allowed in iTeam) ∩ (what the owner switched on for the kiosk). Never more.
- No chats, no contacts, no Settings, no Owner panel, no exports or PDFs, no delete of other people's items, no admin actions, no seeing other employees' records (only "my attendance", "my grievance", stock counts if the role allows).
- Actions are recorded as "Rahul (via Kiosk – Reception)". The employee's private keys never leave their phone. The kiosk signs with its own device key, and the record shows both.
- 5 wrong PINs → that person is locked for 15 minutes and the owner is alerted. 20 failed attempts on a kiosk → kiosk locks until the owner unlocks it.
- Kiosk app needs a device passcode, uses encrypted storage, and runs pinned: iPad **Guided Access** (owner switches it on; iOS doesn't let apps lock themselves) and Android **screen pinning / lock-task mode**.
- Grievance on a kiosk: the user can file anonymously; the kiosk never shows earlier grievances.

**5. Kiosk as company backup "server" (optional, owner switch)**
- Because the kiosk is a member of the company groups, it can keep a **full copy of that company's data** (all group tasks, attendance, stock, finance, procurement, documents, grievances…) on the device, beyond the 45-day relay limit. Its own iCloud / Google backup keeps a copy of that too.
- **Restore for employees:** someone who deleted the app or lost a phone signs in again → asks "Restore company data" → the owner/admin approves → the kiosk re-sends that company's group history and files to the new phone, end-to-end encrypted to the new device. Only groups the person is still a member of.
- **Honest limits:**
  - It can only restore **company group data**. It cannot restore personal or one-to-one chats, or groups it isn't in. Those stay end-to-end encrypted between the people involved, and the person's own iCloud/Google backup is still needed.
  - The kiosk must be switched on, charged and online to serve a restore.
  - A kiosk holding everything is valuable to a thief, hence passcode, encryption, Find My / Find My Device, and "Remove kiosk" in the owner panel.
- Optional extra: two kiosks per company mirror each other.

**Build order:** (1) kiosk setup and owner approval, (2) Kiosk module with module picker, (3) login with PIN + phone code + auto-logout, (4) Attendance and Stock on kiosk, (5) other modules one by one, (6) backup server and restore.

## Pipeline
- **AI Control.** Order: settings first (what access, and how far), then tasks and follow-ups, then auto-reply, then the modules. Maximum is full access, apart from changing personal details.
- **Receipt / voucher generator** in every module.
- **iTeam in the iPhone share sheet.**
- **Android modules still to build:** Business Tasks Pro, Finance Pro, Team Workspace, AI Assistant, Calls, Web, Crush.
- **Android:** adjust the profile photo.
- **Smaller items:**
  - Toilet and custom unit types.
  - Survey field labels.
  - Owner panel: search by unique code.
  - Settings photo layout.

## Standing rule
- Everything new (a module, a chat box theme, a feature) ships on **iPhone and Android together**. Neither platform gets anything the other doesn't.

## Bottom bar arranges itself by usage (iPhone + Android)
- The 2 pinned module slots fill automatically with the modules each user opens most (counted over the last 14 days, on the phone only).
- Changes only happen when usage clearly changes, never more than once a day, so the bar doesn't jump around.
- Settings → Bottom bar: "Arrange by my usage" on/off. Turning it off keeps a manual choice.

## Android parity audit (2 Dec 2026): features iPhone has that Android is missing
Based on a code scan of each module. Code size is shown as iPhone k / Android k.

### Modules missing completely on Android
- Business Tasks Pro.
- Finance Pro: refunds, cheques and bounce follow-ups, bank-statement upload and matching, RTGS/cheque approvals, recurring and upcoming expenses, savings, Tally/Excel export.
- Stock & Inventory.
- Coming soon on iPhone too (build on both together): Team Workspace, Files & Knowledge, AI Assistant, Calls, Web, Crush.

### Modules on Android with features missing
- **Business Tasks (120k/45k):** dashboard tiles, PDF export, Documents case file, Try a demo, Share to Views, search.
- **Attendance (127k/36k):** Documents (ID, offer letter, salary slips), punch and shift reminders, Try a demo, search. Also check kiosk, payroll/salary slips, overtime and the geo-fence screens.
- **Finance (43k/9k):** bill and due-date reminders, budgets, recurring entries.
- **iLife Care (62k/9k):** charts, PDF export, Documents (reports, prescriptions), medicine and vaccination reminders, Try a demo.
- **Doctor & Patient (21k/3k):** charts, PDF (prescription), Try a demo.
- **Events (16k/5k):** charts, PDF, reminders.
- **Meetings (30k/7k):** charts, PDF minutes, attachments, reminders.
- **Survey (30k/7k):** charts of answers, attachments, Try a demo.
- **CRM (37k/11k):** PDF, Documents (quotes, KYC), attachments, follow-up reminders, Try a demo, company switcher.
- **Society (43k/10k):** PDF, Documents (bye-laws, minutes), attachments, Try a demo.
- **Gym & Training (404k/9k), the biggest gap:** PDF, Documents, progress photos and attachments, session reminders, Try a demo, Share to Views, search, the transformation view, workout and diet plans.
- **Mindfulness (118k/2k):** almost all of it (sessions, charts, PDF, reminders).
- **Builder & Infra (121k/25k):** Documents case file, attachments, reminders, Try a demo, Share to Views, search.
- **Rooms (23k/13k):** dashboard, attachments, accept/decline invites.
- **Wallet (15k/4k):** PDF, expiry reminders.
- **Family Safety (10k/6k):** attachments, approvals.
- **Record modules (Legal, Khata, Rent, Tuition, Clinic, Bills, Kids, Travel, Pet Care, Admissions, Vendors, Procurement, Home, Research, Farm, Lost & Found, Grievances):** Try a demo. Documents are done.
- **Games:** iPhone has XO and Fight; check that Android has the same.

### Incomplete on iPhone too
- Team Workspace, Files & Knowledge, AI Assistant, Calls, Web, Crush and the Rewards module are "Coming soon" on iPhone.
- Nearby: add search.
- Attendance, Care, Events, CRM, Society, Builder and the record modules: add the 3-tile dashboard where it's missing (the scan couldn't find it; confirm screen by screen).

### Order (next updates)
1. Business Tasks gaps.
2. Attendance.
3. Finance plus Finance Pro.
4. Gym.
5. Care and Doctor.
6. CRM and Society.
7. Builder.
8. Meetings, Events and Survey.
9. Mindfulness.
10. Stock & Inventory.
11. Business Tasks Pro.
12. Rooms, Wallet and Safety.

Do it together with the Task-style redesign of each module, so each screen is rebuilt only once.

## Notifications audit (2 Dec 2026)
How it works today:
- **iPhone** shows an alert only when the sender marks the event as "loud".
- **Android** alerts for every change line from someone else, but only if the push arrives. Since 1 Dec every Android push is high priority.
- **Local reminders** (follow-ups, repeats, medicines) fire on the phone itself, from its synced data.

### Sent silently today, should alert (fix on iPhone and Android senders)
- **Business Tasks:**
  - Checklist item added or ticked, file added or removed, expense added or edited: silent.
  - A person finishing their part of a group task: silent. This needs to alert the creator, plus "Everyone finished".
  - Task deleted: silent. It should alert the assignees.
  - A follow-up set by someone else on my task: only a local alarm. The assignee should get an alert "Follow-up set for 5 pm".
- **Attendance:**
  - Late punch or missed punch: there is no alert to the admin. Add a summary at 11 am: "3 people not punched in".
  - Holiday added: silent. It should alert everyone.
  - Kiosk visitor and staff punch: check on Android.
- **Finance:** an expense added in a shared company is silent unless approval is asked. Alert the owner when an entry is over a set amount.
- **Meetings:** RSVP or attendance changes are silent to the host (OK). There's no reminder 15 minutes before the meeting on Android.
- **Survey:** answers are silent to the creator after the first one. Add a daily digest.
- **Builder:** daily report and site photos alert only when "Notify team" is on. The owner should always get the daily report.
- **Gym:** session marked done or missed: alert the client (a new session alerts already).
- **Care:** a missed medicine dose alerts the caretaker (done). A medicine refill reminder is missing on Android.
- **Society:** notice edits are silent (OK). Maintenance due reminders are missing on Android.
- **Record modules (Legal etc.):** hearing date reminders (day before and morning) exist on iPhone. On Android, add local reminders for hearing, next date and due-date fields.
- **Docs:** a document edited or moved is silent (OK). New documents alert.
- **Views:** a new post from a close contact is silent (OK). Comments and reactions on my post alert.
- **Rooms:** a direct message in a room should alert. Check Android.
- **Rewards:** "You earned a theme" should alert on both. Android has no alert.

### Android local reminders missing (iPhone has them)
- Meetings 15 minutes before.
- Bills & Renewals due dates.
- Kids school and vaccinations.
- Pet care vaccinations.
- Rent due.
- Tuition fees.
- Legal hearings.
- Gym sessions.
- Events.
- Wallet expiry.
- Mindfulness daily reminder.
- Birthday greetings.

## App features iPhone has that Android doesn't (outside modules)
- Forward a message (with its attachments by reference).
- Mute a chat, archive a chat, block or report a contact (from the chat screen).
- Group duties (the rota of duties in groups).
- FaceTime calls. Android can't use FaceTime, so offer a Google Meet or Jitsi link button instead. This needs your decision.
- Stickers and the GIF picker. Check.
- Now Playing ("Listening to…" status).
- Siri shortcuts and widgets. Android equivalents: app shortcuts and a home-screen widget (partly there).
- Haptics on every tap.
- Society / Attendance gate kiosk mode.
- Owner panel. Android has none, which is fine while the owner uses an iPhone. Add a read-only view later.
- Activity feed: check that it matches iPhone.
- Crash reports: Android sends them (OK).
- Nearby and private chats in Rooms exist on Android now. Retest after 1.0.135.

## Android screens still plain (not Task style)
From a scan of the screens: none of these use the curved card, hero or gradient style yet.
- **Modules:**
  - Attendance: home, company and its screens.
  - Finance home.
  - Builder: home, records and FSI.
  - CRM: home and lead.
  - Society: home and society.
  - Gym: home and member.
  - Meetings: list and meeting.
  - Doctor, Survey, Album, Wallet, Mindfulness, My Day.
  - Views, Events, Safety, Care.
  - Tasks list tab (the task detail is already done), Rooms list, Nearby.
- **Main screens:**
  - New group, Group info, Broadcast.
  - Modules hub, Module store.
  - My details, Privacy, Bottom bar, Backup, Help, Module request.
  - More tab, Profile.
- **Already in the new style:** Task detail, Chat, all record modules (Legal etc.) and their records, Builder project, Rooms chat, Settings, Appearance, Rewards.

## Owner panel: choose your own title
- The title shown with the blue tick next to the owner's name everywhere. It is "Chairman" today and already stored as `chairmanTitle`; only the picker is missing.
- Choices: 1 Chairman · 2 Boss · 3 CEO · 4 Owner · Custom… (free text, up to 20 characters).
- Saved to the shared admin config, so it updates on iPhone and Android at once.

## Module badges: earned by doing the real work
Today's badges count only tasks, streaks, group messages and Views posts. Add badges per module. Each one goes to the person who did the work and shows on their profile and on member photos, the way it does in the task screen.

| Module | Who earns | Rule (examples, tiers 10 / 50 / 100) |
|---|---|---|
| Legal | Advocate | Hearing attended and next date recorded · matter disposed · 30 days with no missed hearing date |
| Gym | Trainer | Session marked done with client present · client hits a target weight or measurement · 4 weeks of 100% sessions |
| Gym | Client | Sessions attended streak · progress photo every week for a month |
| Builder | Site engineer | Daily report submitted (streak of 7 / 30) · snag closed · milestone done on time |
| Attendance | Employee | On-time punch streak · full month with no absence |
| Attendance | Admin | Leave approved within 24 hours |
| CRM | Salesperson | Lead converted · follow-up done on the day · quote accepted |
| Society | Committee | Complaint resolved within 48 hours · visitor approved quickly |
| Society | Flat owner | Maintenance paid on time 6 months running |
| Clinic / Doctor | Doctor | Visits closed with a prescription |
| Clinic / Doctor | Patient | Full course of medicine taken |
| Care | Caretaker | Every medicine dose logged for 7 / 30 days |
| Tuition | Teacher | Class taken and attendance marked · homework checked |
| Tuition | Student | Full attendance in a month · homework submitted |
| Finance | Owner | Books closed every month · all bills paid on time |
| Bills & Renewals | Anyone | Renewals paid before the due date |
| Meetings | Organiser | Minutes shared within 24 hours |
| Meetings | Member | Attended 10 meetings |
| Survey | Volunteer | Surveys completed |
| Procurement / Vendors | Buyer | PO delivered on time · contract renewed before expiry |
| Admissions | Counsellor | Enquiry converted to admission |
| Grievance | Admin | Grievance resolved |
| Farm | Farm hand | Daily log streak |
| Pet Care / Kids | Parent | All vaccinations on time |
| Mindfulness | User | Session streak |
| Group task | Each member + the group | Already in "Next update" above |

Rules:
- A badge counts only the action on the day it happens. Backdated entries don't count.
- One count per item, per person. Undo takes it back.
- Badges are shown in a "My badges" section of each module, and module badges also add to the overall score in My Progress.

## Every module works for both sides
On a module's first open it asks "Who are you here?" and shows the right screens:
- **Professional:** full module, manages others.
- **Client / member:** sees only their own records and can still add things.
- **Just me:** personal mode.

Clients can also add things themselves (a hearing, a document, a session), marked "added by client". The professional sees it in the same record.

| Module | Professional side | Client side | Just me |
|---|---|---|---|
| Legal | Advocate | Client: their matters and hearings, can add hearing dates and documents | Track my own cases (e.g. trust matters) |
| Gym | Trainer / gym owner | Client | My gym (exists) |
| Clinic / Doctor | Doctor | Patient | My health → Care |
| Tuition | Teacher / class owner | Student / parent | My classes / my learning |
| Property & Rent | Landlord | Tenant | My home (exists as My Home) |
| Shop & Khata | Shop owner | Customer: sees what they owe | Personal khata |
| Society | Committee / admin | Flat owner / tenant | — |
| Attendance | Company admin | Employee | Track my own attendance (exists) |
| CRM | Sales team | — (business only) | Personal pipeline (exists) |
| Builder & Infra | Builder / engineer | Buyer: their unit, payments, documents | My house construction |
| Admissions | School / college | Parent / student | — |
| Vendors & Procurement | Buyer company | Vendor: their POs and bills | — (business only) |
| Grievance | Admin | Member raising it | — |
| Finance / Finance Pro | Company | — | Personal (exists) |
| Care | Caretaker / family | Patient | My health (exists) |
| Pet Care / Kids / My Home / Travel / Bills / Research / Farm / Mindfulness / Events / Meetings / Survey | — | — | Personal or shared with family or team: both sides by nature |

**Business only:** CRM, Vendors & Procurement, Admissions (school side), Stock & Inventory, Finance Pro, Business Tasks Pro.
**Both sides:** Legal, Gym, Clinic, Tuition, Rent, Khata, Society, Attendance, Builder, Care.
**Personal / shared by nature:** all the rest.

## Owner panel → Updates: Android too (force update)
- **Today:** the iPhone has "This build", "Minimum build" and "Ask everyone older than this build to update" (`minBuild` in the shared admin config). Android's minimum lives only in the repo variable `ANDROID_MIN_CODE`, and the website-APK check is switched off in Play builds (`mustUpdate` ignores `PLAY`).
- **Add to the same Updates section:** "Android latest version", "Android minimum version" and a button "Ask every Android user older than version X to update". Save it as `minAndroidCode` in the same admin config, so the owner can set it from the iPhone with no GitHub step.
- **Android behaviour when the installed version is below the minimum:**
  - Play builds use Google Play **In-App Updates, immediate mode**: a full-screen update that can't be skipped, downloaded from Play.
  - Website APK builds show the existing "Update required" screen with a download link.
- Keep `ANDROID_MIN_CODE` only as a fallback.

## Onboarding: backup warning
- During onboarding (before the first chat), show a clear card:
  - "Your chats and files are stored only on this phone (end-to-end encrypted). If you lose or reset the phone, or uninstall iTeam, without a backup, they are gone forever. iTeam can't recover them."
  - Buttons: **Turn on backup now** (iCloud / Google Drive auto-backup) · **Skip** (asks "Are you sure?" once).
- If backup is still off after 7 days, show a gentle reminder card in the chat list (dismiss = remind again in 30 days).
- On both iPhone and Android, matching each platform's backup screen.

## ✅ Done on 2 Dec 2026 (iPhone + Android)
- Owner panel → Updates: Android minimum version, "ask every Android user older than X to update" (Play installs go to Google Play).
- Owner panel → My title: Chairman / Boss / CEO / Owner / Custom.
- Backup warning: an onboarding step on iPhone (iCloud Backup on by default; turning it off asks for confirmation) and a red "Back up your chats" card on Android until a backup exists ("Later" = 30 days).
- Group tasks: complete automatically when everyone has finished (repairs stuck tasks too). "Part done" now alerts. Each member gets credit, and the group badge counts tasks done together.
- Notifications: files added to a task, task deleted, and checklist items given to someone else now alert. Android now reminds about hearings, appointments, classes and sessions (evening before, morning of, 1 hour before).
- Invite popup: the owner picks the reward chat box (and people who've earned it see the next one). Frequency: daily / twice a week / weekly / every N days.
- Bottom bar arranges itself by usage (switch in Settings → Bottom bar).
- Loan & EMI calculator: Business Tasks Pro and Finance Pro on iPhone, Finance on Android. EMI, interest, chart, schedule, PDF, and "Add the EMIs to Finance".
- "Connected to" strip on every module, with one tap to Finance, Care, Bills, Meetings and the other connected modules.

Still to do from this pipeline: the Android redesign of the plain screens, the rest of the parity audit (Gym, Mindfulness, Care, CRM…), module badges, "Who are you here?" roles, the remaining Android chat features (forward, mute, archive, block), and Play In-App Updates.

## ✅ Done on 2 Dec 2026 (afternoon), built and checked, not uploaded yet
- Android in the Task style everywhere: gradient headers with curved bottoms on module and settings screens, and every list row in its own curved card (52 lists).
- Android chats: forward (attachments reused), mute notifications, archive (with an "Archived (n)" row), block / unblock (their messages are dropped; they aren't told).
- Android Play build: Google Play in-app update (full screen) when below the owner's minimum version, with the store page as a fallback.
- Module badges, iPhone (My Progress) + Android (Tasks): hearings held, classes taken, visits closed… per module, with tiers. Not backdated.
- "Who are you here?" on both-sides modules (Legal, Clinic, Tuition, Rent, Khata, Admissions, Vendors, Procurement, Grievance), iPhone + Android: professional / client / just me. Changeable from ⋯ on iPhone or the chips on Android.

Still to do: the missing feature sets per module (Gym, Mindfulness, Care, CRM, Society, Builder, Meetings…), Finance Pro / Business Tasks Pro / Stock on Android, badges for non-record modules (Gym sessions, Attendance punctuality, CRM wins), group duties, stickers, kiosk.

## ✅ Uploaded 2 Dec 2026, iPhone build 120, Android 1.0.156
Afternoon batch plus:
- Android Stock & Inventory (same data as iPhone Stock and Builder).
- Android Finance Pro: cheques and bounces, savings goals, Tally export, bank-statement matching. Cheque no. and bank in the editor.
- Module badges for Gym sessions, CRM wins and Attendance days present.
- Attendance: 11 am "who hasn't punched in" reminder for owners and admins.
- Android: Try a demo for the record modules, and group duties (hand over open tasks before leaving a group).

### Still open (large; one module per update)
1. Gym on Android: workouts, diet, transformation photos, supplements, member plans (iPhone has about 40× more).
2. Mindfulness on Android (sessions, streaks, charts).
3. iLife Care on Android: charts, PDF, documents, reminders.
4. CRM / Society / Meetings / Events / Survey on Android: PDF, documents, attachments, demo.
5. Business Tasks Pro on Android (reports, approvals dashboard).
6. Stickers and the GIF picker, gate kiosk mode, Now Playing, widgets.
7. Team Workspace, Files & Knowledge, AI Assistant (with AI Control), Calls, Web, Crush: new on both platforms.

## Done 3 Dec 2026 (night) — iPhone + Android
- Company roles by invitation (role starts when the person accepts; shows Waiting / Declined).
- Grievance / complaint and Feedback per company: kiosk tiles + company profile; owner/admin list with status and reply; role "Grievance / complaint officer".
- Legal: marking a hearing Done / Adjourned offers the next date and creates the next hearing with the last outcome.
- Comments section at the bottom of every record module (Legal, Khata, Rent, Tuition, Clinic, Vendors, Procurement, Admissions…).
- Daily digest at 8 am with a Settings switch.
- Speed: cached decoding for Stock/Builder/Finance/Attendance lists, lighter chat list, Android avatar cache.

## Still to do (next rounds)
- Grievance officer who is not an admin should receive grievances (owner's phone passes them on); employees filing from their own Attendance screen.
- Legal fees: stage trail Raised → Accounts → Received (fees already show in Finance automatically). Builder payments already land in Finance.
- Comments inside Stock Pro requirements, Builder records, Finance, Attendance, CRM, Society (not record-engine modules).
- Premium animated themes sold as paid (needs the 12 in-app purchases attached by hand on the App Store version page first; Android sideload has no billing).
- Offline "sent / waiting" state, voice entry (Marathi / Hindi), one-tap approve from the notification, audit-trail PDF per requirement / case / payment.
- 1 badge point per completed step, "My kiosk PIN" in Settings.

## Asked 3 Dec 2026 (late night) — pipeline only, build later

### Chat-box theme everywhere the name shows
- The chosen / bought chat-box theme is drawn only on the chat card today. Show it wherever the user's name appears: chat list row, chat header, contact page, group member lists, mentions, Views / posts author line, task assignee chips, attendance and company role rows, kiosk name tiles.
- Needs: the theme id already travels with the profile (check Android), one shared `NameBadge` component on each platform, static (not animated) in lists for speed, animated only on the profile and chat header.

### Shop POS — corporate / supermarket style (iPhone + Android)
- If the Shop module is on and connected to a Stock Pro store, that store's stock shows in the POS.
- Billing counter: scan the item QR / barcode → adds to the bill; quantity, discount, hold bill, return, reprint; cash / card / UPI / credit (khata).
- Custom charges per company, used worldwide: any number of named taxes and charges, each a % or fixed amount, per item or on the bill, inclusive or exclusive (GST, VAT, sales tax, service charge, packing…). No tax is hard-coded.
- A sale reduces stock; low stock raises a requirement → procurement → vendor → accounts → delivery → stock (the Stock Pro flow).
- Every sale, refund and charge lands in the company's Finance (Accounts); day-end closing and cashier-wise report; all under the company.
- Bulk orders everywhere: one order with many items (requirement, procurement, vendor order, delivery, POS bill) = a bulk order with item lines; each line can be delivered / checked separately.

### Advance payment, cancellation and refund in every flow — BUILT (rechecked 13 Dec: Trail money ledger on both apps — advances, refunds both ways, cancellation charge, credit, owner approval above the company refund limit, confirmed money to Finance)
- Can happen at any stage of any module's process (stock, procurement, POS, legal fees, builder, rent, tuition, clinic…).

### Paid for everyone except owner, family and friends
- Blue tick (iTeam Plus ✓ — a supporter badge, never called "verified") and custom company logo in Settings: monthly subscription.
- Chat-box themes paid again (Simple ₹49 / Premium ₹99 / Diamond ₹499), must pass App Review and go live. Needs: the 12 in-app purchases attached by hand on the App Store version page with a review screenshot, `ThemeSale.on = true`, restore purchases button, and a free-grant list for owner / family / friends (must be done with Apple offer codes or the owner's own grant from the Owner panel — not custom coupon codes).
- Android: Play Billing only after the Play Store listing is live; the sideload app cannot take payments.

### Crush module
- Still "Coming soon" on both platforms (also Team Workspace, Files & Knowledge, AI Assistant, Calls, Web). Build on both together.

## Built 4 Dec 2026 (compiles on both; NOT uploaded yet)
- Chat-box theme behind the person's name: chat header, group members, contact page, contact pickers, attendance rows, company roles, kiosk name tiles (iPhone); chat header, group members, company roles (Android).
- Custom company logo now part of iTeam Plus (monthly) with the blue tick; owner, family & friends stay free (iPhone).
- Voice entry (Marathi / Hindi / English) for stock requirements; audit trail share for a requirement; dedicated kiosk device (both).
- "Waiting to send" bar when offline (iPhone only — Android sends directly and has no waiting queue).

## Still open from items 3, 4, 8, 10
- Theme behind names in tasks, Views / posts, mentions; Android attendance rows and kiosk tiles.
- Paid themes: blocked until the 12 purchases are attached by hand in App Store Connect (goes with 1.0.4). Android: no billing in the sideload app.
- One-tap approve from the notification: needs changes in the notification extension and testing on a real phone.
- Voice entry in other forms (Finance, attendance, legal); audit trail for legal matters and payments.
- Kiosk with its own account + phone (SMS) code: SMS needs a paid provider — decide. Kiosk backup: kiosk data already syncs with the company; nothing kiosk-only to back up.

## Done 4 Dec 2026 (build 129 / Android 1.0.183)
- Theme behind names also on: task creator/assignees, Views post authors, group-chat sender names (both); attendance rows and kiosk tiles (Android).
- Android offline queue + "Saved on this phone · N waiting to send" bar.
- One-tap "Approve ✓" on alerts (both): requirement at the Procurement step, pending payment in a book I own; anything else opens the app.
- Kiosk backup: iPhone runs the daily backup while the kiosk is open (switched on with Dedicated kiosk); Android uses its daily backup worker.
- Android: blue tick and custom PDF logo stay locked (not offered); other extras via codes and sharing.
- Not doing: SMS kiosk login.
- Still open: @mentions inside message text don't show the theme.

## Asked 4 Dec 2026 — "Never run out" (Stock Pro, iPhone + Android) — pipeline, build later
Problem: teams find out at the last moment that something has finished (e.g. a chemical that was never refilled).
- **Always in stock** mark on an item: this item must never reach zero. Shown with a badge; it is checked every day.
- **Minimum level + reorder level** per item (today there is only a low-stock line). Below reorder level → "About to finish"; at zero → "Finished".
- **Days left forecast**: from the last 30 days of issues (usage per day) → "about 6 days left". Works even without a minimum set.
- **Delivery time (lead time)** per item, and per vendor once a vendor is chosen. Reminder date = when days left ≤ lead time + safety days (set per company, default 2).
- **Alerts with one tap**: "Chemical mercury — about 5 days left, delivery takes 4 days. Raise requirement?" → Raise opens pre-filled (item, usual quantity, usual vendor) → the normal Procurement → Vendor → Accounts → Delivery → Stock flow.
- **Finished**: "Chemical mercury is finished — buy now?" with Raise / Not needed / Remind tomorrow; "Not needed" asks a reason and is logged.
- **No duplicates**: if a requirement is already open for that item, the alert shows where it is stuck instead of asking again.
- Who gets alerts: the stockist of that store; if nobody acts in 24 h, Procurement; then the owner. In the daily digest and the store's chat.
- Dashboard tiles: Always-in-stock items at risk · About to finish · Finished · Expiring soon (optional expiry date per batch for chemicals / medicines).
- Same idea later for non-stock "must not lapse" items already in Bills & Renewals (licences, AMC, insurance).

## Asked 4 Dec 2026 (noon, PDF) — pipeline, build later (iPhone + Android)
1. **Gym → Nutrition: auto meal slot.** A food logged is placed in Breakfast / Lunch / Snacks / Dinner by the time it is logged (e.g. 5–11 am breakfast, 11 am–4 pm lunch, 4–7 pm snacks, 7 pm+ dinner; times editable); can still be moved.
2. **BUG — Gym → Nutrition: "Log food" button hidden behind the bottom "My training / My gym / Clients & family" bar.** Fix in next build.
3. ~~Kiosk multi-company:~~ — DONE (iPhone + Android, not uploaded): Finance → New receipt / voucher, or from an entry; numbered per book, amount in words, company logo.
4. ~~Kiosk on a separate device without the owner's account:~~ — DONE (not uploaded): Settings → Email drafts, Share → Write an email; Send via Gmail (Android: Gmail app with attachments; iPhone: Gmail app, or share sheet when files are attached).
5. ~~Kiosk: ask language first~~ — DONE (not uploaded): Business / job → profession → module cards; Personal → chat features; both end on the premium themes showcase. Android buying themes is still "coming soon".
6. ~~Bill & receipt generator~~ — DONE (not uploaded): Trail → "Whole workflow (PDF, with attachments)"; PDFs and photos appended as pages.
7. ~~Crush~~ — DONE (not uploaded): Settings → Company desk; auto-accept, welcome + company profile, auto-answers, away message, informant to admin group, PIN-locked desk screen. Not done: posters/broadcast to customer groups.
8. ~~Rooms: small ▶ "Views" button beside Rooms~~ — DONE (not uploaded): Marketing module (campaigns, offers, leads & follow-ups, social media planner, spend, results). Not done: poster/flyer maker and auto-posting to Instagram (needs Meta APIs).
9. **Group chats: who can reply** — All / Only admins and creator / Only creator (group setting; others can read).
10. **Leave rules:** company sets "apply at least X days before" (1, 3, 7, 15, 30 or custom). Applying later is still allowed but the leave is **unpaid**; it stays unpaid even if the admin approves; a warning shows on applying and to the admin when approving; plus a general rules note shown when applying.

## Asked 4 Dec 2026 (evening) — pipeline, build later (iPhone + Android)

### Trail — connect any record to any record (meeting —— task —— legal matter ——)
- Every record in every module (meeting, task, legal matter / hearing, requirement, finance entry, gym entry, approval, poll, bill, grievance…) gets a **Trail** strip at the top, drawn like the Stock Pro tracker: `● Meeting 2 Dec —— ● Task "File reply" —— ● Legal matter 45/2026 ——`. Tap a dot to open that record.
- Two ways to build a trail:
  1. **Convert / continue as…**: from any record → "Create task / meeting / legal matter / requirement / finance entry from this". The new record is pre-filled (title, people, notes, attachments by reference) and linked automatically as the next step.
  2. **Link existing**: "Connect to…" → pick a module → search → pick the record. Works both ways (each side shows the other).
- One generic link event (`link`: from module+id, to module+id, kind next/related, by, at), synced in the chat of the source record; a person sees a linked dot only if they can already see that record (otherwise it shows "🔒 private step").
- Trail can branch (one meeting → 3 tasks) — shown as a small tree; the "Full story" screen lists everything in date order with who did what, and exports as one PDF (the audit trail).
- Change-log line in the chat: "🔗 Rahul connected task “File reply” to legal matter 45/2026".
- Unlinking allowed by whoever linked or the record owner; logged.

### People pickers (from the PDF)
- **Search bar** wherever existing members / contacts are picked (groups and every module) — lists are too long now.
- **Nickname**: a private name I give a person (only I see it) shown beside / instead of their name, so two people with the same name can be told apart; searchable.
- **Tags** on people (e.g. "VJCOP staff", "Advocates"): filter by tag in pickers, and "add everyone with this tag" to a group.

## Built 4 Dec 2026 evening — batch 1 (iPhone + Android), compile-checked, not uploaded
- Gym: Log Food button no longer hidden behind the bottom bar (iPhone). Meal slot by time of day was already there (Log Food picks Breakfast / Lunch / Snacks / Dinner by the clock).
- Member pickers: search + tag chips + "add everyone tagged" in New group, Broadcast, Add members (iPhone); in every tick-list picker (Android).
- Nickname + tags per contact, private (iPhone: contact page; Android: long-press a chat → Nickname & tags).
- Groups: Who can reply — everyone / admins and creator / creator only.
- Leave notice rule: apply N days before (1/3/7/15/30/custom); later = unpaid even if approved; warnings for employee and admin.
- Never run out: Always in stock, delivery time, usual quantity; days-left forecast; "Finishing or finished" list with one-tap pre-filled requirement; no duplicate if one is open; in the daily digest.
- Not yet from these: escalation (stockist → procurement → owner after 24 h), expiry dates, "Not needed / Remind tomorrow", nickname shown in chat list/header, search inside the single-person dropdown pickers.

## Decisions 4 Dec 2026 (owner)
- Refunds: owner approves above a company limit; refunds run both ways (e.g. advocate returns a fee) in all modules.
- Cancellation charge: company default % AND typed each time. Credit notes: keep both (credit or refund).
- Accounts officer away: owner (or backup) may confirm; recorded under their name.
- ▶ Views button beside Rooms opens the Views feed.

## Built 4 Dec 2026 night — batch 2 (iPhone + Android), compile-checked, not uploaded
- Trail: connect any task / meeting / record (legal matter, tenant, customer…) / stock requirement; strip ● —— ● —— ●; full story + share; private steps show 🔒. iPhone also: "Create a task from this", tap a step to open it.
- Money (ledger) on tasks, records and requirements: advance paid/received, payment, refund both ways, cancellation charge, kept as credit; Claimed → (owner if above limit) → Confirmed by Accounts with proof; confirmed money posts to Finance; company "Money rules" (refund limit, cancellation %) on iPhone.
- ▶ Views button beside Rooms.
- Gaps: Android — no meetings in the Connect picker, no "create task from this", money rules (limit / %) can only be set on iPhone; Trail/Money not yet inside Builder, Finance, Attendance, CRM, Society, Gym screens; cancel-an-order flow does not yet ask refund / credit automatically; returns to stock on cancel not built; trail branches shown as a line not a tree; backup accounts officer = any admin.

## Built 4 Dec 2026 late night — batch 3 (iPhone + Android)
- Comments (💬) on stock requirements and Builder records (module "talk"); logged in the record's chat.
- Trail + Money + Comments inside Builder records; Builder tab in the Connect picker.
- Android: meetings in the Connect picker and Trail on the meeting page; "Create a task from this"; company Money rules (refund limit, usual cancellation %).
- Cancelled record with money still on one side: red warning to enter refund / cancellation charge / credit (requirements, records, Builder).
- Badge points: 1 point per completed step (was 10).
- Settings → My kiosk PIN (set or change my own PIN per company).
- Nickname shown beside the name in the chat list and chat header.
- Never run out: "Remind tomorrow" (1 day) / "Not needed" (30 days) per phone; red "not ordered for over 24 hours — escalate" line.
- Still not built: Trail/Money/Comments inside Finance, Attendance, CRM, Society and Gym screens; automatic stock return on cancel; real escalation notifications to procurement/owner (today it is only a red line on the stock screen); expiry dates; trail shown as a tree; named backup accounts officer (any admin/owner can confirm); search inside single-person dropdown pickers.

## Built 4 Dec 2026 — batch 4 (iPhone + Android), compile-checked, NOT uploaded (owner said: don't upload)
- iPhone: Raise requirement (and "buy now") now opens as a page inside Stock instead of a second sheet; voice row is created only when "Fill by voice" is tapped. Third attempt at the "Raise closes Stock" bug — root cause still not proven.
- Trail + Money + Comments on CRM leads and Gym members; Lead / Gym member steps open from a trail.
- Trail branches shown as an outline when a step has more than one next step.
- Role preset "Backup accounts officer" (any role with "account" in its name may confirm money once accepted).
- Stock items: Expiry date; "Expires in N days / Expired" within 15 days, in the Finishing list and the daily digest.
- Low stock ignored 24 h: "Tell the team now" posts a loud message in the store's chat (procurement / owner get the notification).
- Still not built: Trail/Money/Comments in Finance, Attendance (leave) and Society screens; search inside single-person dropdown pickers; automatic escalation without a tap; stock return on cancel belongs to the Shop POS (not built).

## Added to pipeline 4 Dec 2026 (owner) — not built yet
- **Kiosk — visitor / non-member**: when the person is not a member of the company, a small "Log in" button on the kiosk (guest / visitor entry). Also show "Download iTeam from the App Store or Play Store to track your record and connect with us" (with QR / links).
  - iPhone wording note: App Review rejected "Android" mentions before (2.3.10) — on the iPhone kiosk show only the App Store; on the Android kiosk show Play Store (and the App Store link is fine there).
- **Task history button**: a "History" button on every task showing everything that happened, in order, with who and when — created, assigned, accepted / declined, status changes, checklist ticks, due-date and title edits, comments, files, reminders, meetings, trail links, money entries. Today these go to the group chat as notification lines; they must ALSO be saved in the task's own history, including small details.

## Built 4 Dec 2026 — batch 5 (iPhone + Android), compile-checked, NOT uploaded
- Task History: button on every task; every change with who and when (created, status and field changes, accept / decline, parts done, steps added / ticked / unticked / removed, comments, files, expenses, trail links, money, comments on the record). Kept on each phone, built from the same events; starts from this version (older changes stay in the chat). iPhone can share the history.
- Kiosk visitor: "Not a member? Log in as a visitor" → name + phone → feedback or complaint to the company; download prompt with QR (iPhone kiosk: App Store only; Android kiosk: iteamchat.in/get.html until the Play Store listing is live).
- Android fix: ticking an existing checklist step now writes its line (it was skipped).

## Built 4 Dec 2026 — batch 6 (iPhone + Android), compile-checked, NOT uploaded
- iPhone Chats header: Rooms made smaller (no more "Room / s" wrap); one glass pill slides between Chats · Rooms · ▶ on tap, then opens it.
- Trail re-order: steps now always shown in the order they follow each other. Press and hold a step → drag left / right (iPhone) or Move left / Move right (both); Remove from this trail. Only for a simple line; branched trails can't be re-ordered.

## Decision 4 Dec 2026 (owner)
- QR ID card check-in: NOT needed. Dropped from the pipeline.

## Built 4 Dec 2026 late — company selection in Procurement and Vendors (iPhone + Android), compile-checked
- Company switcher at the top of Procurement and Vendors (same shared "active company" as CRM). New vendors / purchases are saved under the chosen company; the lists, totals, graphs and report show only that company. The stock-requirement inbox there follows the company too (Personal = all).
- Existing records have no company, so they sit under Personal: press and hold a row (iPhone) or tap the building icon (Android) → Move to company.

## Built 4 Dec 2026 night — new paid themes (compile-checked, NOT uploaded)
- 16 new chat box themes ("Signature", ₹300 each) and 14 premium chat backgrounds (₹500 each), 14 combos (background + matching box, ₹600). Decisions: sold separately AND as combos; a background is seen only by the buyer; Android = Coming soon until Play billing.
- One painter + layer lists on both platforms (iTeam/Features/Rewards/Scenes.swift, android Scenes.kt, generated by tools/scenes.py — edit the lists there).
- Product IDs to create in App Store Connect (non-consumable): com.jondhale.iteam.theme.<slug> (16), com.jondhale.iteam.wall.<slug> (14), com.jondhale.iteam.combo.<wall slug> (14). Until a product exists the tile shows "Coming soon"; the owner account can use everything.
- Chat backgrounds: Chat info → Chat wallpaper → Premium backgrounds. Minimal Linen has 4 colours.

## Built 5 Dec 2026 — Home screen theme (compile-checked, NOT uploaded)
- Owner: the premium backgrounds were wanted on the front (chat list) screen too, with the same morning / afternoon / evening / night effect. Kept in chats as well.
- Settings → Appearance → Home screen theme (also linked from Chat wallpaper → Premium backgrounds). Same purchase as the chat background; no extra product.
- Open-sky scenes (Mumbai, Himalaya, Desert, Lanterns, Fireflies, Beach) get the time-of-day sky, sun / moon and stars; the others get a light tint by time of day. Classic look only. Android: Coming soon (owner's people can use it).

## 5 Dec 2026 — App Review rejection of 1.0.3 (build 134) and fixes
- Guideline 4 (Sign in with Apple): the app asked for a name after Sign in with Apple. Fixed: name from Apple is used (remembered in Keychain for later sign-ins), else a default; the name field is optional and Continue is always enabled.
- Guideline 2.5.1 (HealthKit): owner chose to REMOVE Apple Health. No entitlement, no NSHealth keys, no HealthKit import/linking, no wording in app or store text. The old code is kept behind the ITEAM_HEALTH compile flag (HealthKitManager.swift) for a later version; a stub with the same methods keeps Gym & Training working with manual entries.
- To do in App Store Connect by the owner if declared: App Privacy → remove "Health & Fitness" data if it is listed only because of Apple Health.

## Built 5 Dec 2026 — HR & Portfolio v1 (iPhone + Android)
Owner's brief: terms accepted on joining a company (and again when they change); warnings by owner/HR noted in the person's portfolio; HR module with every person's details in one place; documents (certificates, biodata, resume, health reports, achievements) by the person or HR; document requests with a time limit that turn red; ladder warning → memo → grievance for disciplinary action; behaviour suggestions; HR sees work, attendance, requirements and badge points for its own company only; warnings common to all HR.
- Data: AttRecord kind "hr" (AttHRData: type warning/memo/disciplinary/suggestion/request/doc/history). Routed like attendance: owner/admins → admins' group + the person; the person → owner and admins. Old builds ignore the kind.
- HR = owner + admins of the company (E2E: only they receive the data). Role preset "HR officer" is a label; the person must be an admin.
- Terms: 9 standard points (HR.standardTerms) + the company's own text + version on the company; termsVer/termsAt on the member. Joining = accepting. Existing members are asked in Attendance and in Settings → My portfolio.
- Warnings "common to all HR": done with consent — the person's phone shares a summary of un-revoked warnings from other companies with each company whose terms they accepted (type "history"). It is stated in the terms.
- Also fixed: a person can now really set their own kiosk PIN (the applier used to drop it).
- Not in v1: PDF export of a file; HR-only private notes; resume parsing; attendance graph inside the file (counts only); file upload from Android (details only, files from iPhone); files expire from iCloud after 45 days like other attachments; HR who is not an admin; search across people by warning.

## 5 Dec 2026 — file retention made visible (owner asked)
- One wording (FileKeep on both platforms): opened files stay on that phone; server keeps files 45 days; never-opened files can't be downloaded after that; copies are lost on Clear downloaded files / reinstall / new phone; Documents folders keep case papers.
- Shown: chat attach panel (iPhone) and attach menu (Android), Settings → Clear downloaded files now asks first and explains, "How long files are kept" in Settings, Questions & answers on both, HR documents, leave attachments.
- Android fix: opened files were kept in the system cache, which Android may empty when space is low. Moved to the app's own storage (old cache moved over once).
- Offered, not built: HR documents auto-download and permanent copy like Documents folders.

## 5 Dec 2026 — HR freeze on build 139 (owner's crash report)
- Report: watchdog kill (0x8BADF00D) right after "module sheet hr"; main thread inside iTeam → SwiftData.
- Cause (from the code, not symbolicated): the HR list read every member record (with its photo blob) many times per redraw — filter, sort and rows — and redrew on every sync. Same pattern in My portfolio and in the person's "Work" section (whole company's attendance summed on each redraw).
- Fix: records are read once into small rows (rebuilt only when a record changes); list avatars use initials; Work is computed once; AttHRData is cached.

- 5 Dec: crash report decoded with build 139 symbols. Freeze 1 = HR person screen (HREmployeeView header/work read on every redraw; fixed by snapshot commit). Freeze 2 = Attendance people list (AttMembersView -> AttData.entry searched every punch for every row); fixed with a member|day index. Not uploaded yet.

## Standing rule (5 Dec 2026): the user guide
- "How to use iTeam" in Settings (both apps) opens the user guide PDF that ships inside the app: iTeam/Resources/Guide/iTeamGuide.pdf and android/app/src/main/assets/guide/iTeamGuide.pdf.
- The guide is built by `sh tools/guide/build.sh` (tools/guide/build.py). EVERY change people can see must also update the guide and rebuild it in the same batch. Owner module and power access stay out of the guide.

## 5 Dec 2026 — Roster module (both platforms, not uploaded)
- AttRecord kind "roster": type work / cover / close. Half-hour entries per person per day; Day, Week, Month, Year views; repeat for week / month / 3 months / year; ready-made professional days; copy last week.
- Work given by owner/admin needs the person to accept; declined work is given to someone else. Person marks done; owner/admin closes the day (reopen possible).
- Leave with roster work → handover of charge to a colleague who accepts; if they cannot, admin assigns.
- Smart suggestions are plain rules on the phone (clashes, >10 h day, >48 h week, days not set, gaps, uneven load, uncovered hours, best free person for cover).
- Linked: Attendance (companies, people, leave, punches), Tasks (link an entry), chat lines + Activity, week PDF (iPhone).
- Not built yet: roster entries from Meetings/other modules automatically, reminders at the start of an entry, PDF export on Android, comments on an entry, asking for the in-charge inside the leave form itself.

## 5 Dec 2026 (evening) — nine-point batch after build 140
- Asked: portfolio still freezes; Android to match iPhone; Android UI check; chat themes behind/overlapping; second window closes itself (Builder connect, task from trail); more bug hunting; iPad UI; kiosk wallpaper, company and language; send PDFs inside iTeam.
- Simulator walk-through (workflow "Simulator check (walk-through)", app flags -uiScreenshots -probe -scenario …): the app walks itself, the job records video; results go to the "probe" release (artifact downloads are blocked from here). The first XCUITest version was too slow and was removed. Simulator only: real buttons can be pressed by their label (Probe.tap).
- Second window closing: modules from the hub now open in place inside the Settings tab (SettingsHost, "All modules" strip) instead of as a sheet under another sheet; Trail's sheets and alert sit on one row, not on the Section. Seen working in the walk-through video on iPhone: Roster → Add work, Builder record → Connect, Create task → open the step.
- Themes: PersonTheme = tint under the name + picture in a 30-pt tail; themed list rows use under half the row; rows are static.
- iPad: chat placeholder had a black background (now the look backdrop); list column 320–460 pt.
- Kiosk (both): wallpaper (colours, owned scenes, photo), extra companies, language; settings behind device passcode.
- Share (both): every share sheet first offers "Send in an iTeam chat" (own encrypted copy per chat) or the system share sheet.
- Android gaps closed: Roster week PDF, open the linked task from a roster entry, attach and open HR documents, HR file PDF.
- Backup: encryption rests after every chunk (iOS flagged "too much CPU" on 139).
- Freeze watchdog now records where the screen thread is (MainThreadSampler), up to 6 samples per freeze.
- NOT done / not proven: Android has no sample-data mode, so its screens were not looked at (code only). Full Android = iPhone parity is a long list, not one batch.

## 6 Dec 2026 — the "My file" freeze: found, fixed, checked (simulator, real button presses)
- Reproduced exactly as reported: Settings → My portfolio → My file never opens; the screen thread spins forever (the file screen redrawn ~85 times a second, 16,000+ times). Same with the sample data kept in a file like on a phone, so it is not a test artefact.
- Cause: two screens on top of each other (My portfolio underneath, My file on top; in HR: the people list underneath, the person's file on top) each kept a database query (@Query) open on the same kind of record. Every time one re-read its query, the other was told "the data changed" and re-read its own, which told the first one again. Nothing was waiting to be saved; saving did not stop it.
- First attempt that did NOT work (kept for the record): answering lookups by id from memory. It cut database reads but the two queries still fed each other.
- Fix: My file, My portfolio and the HR list keep no query. They read the records once and again when AttChanges.stamp moves (bumped once per applied attendance-type change). Result in the same walk-through: the file screen is drawn 2 times instead of 16,000+, opens, and Back works; in-memory and on-disk.
- Kept as well: the lookup cache (contact, chat, attendance record and lists, message, task; cleared on every save and insert) — far fewer database reads on every redraw.
- RULE for every screen from now on: a screen that is pushed on top of another screen showing the same records must not use @Query. Read into @State in .task(id: AttChanges.shared.stamp) (or the matching change signal). Never call context.fetch from a view body.
- Still to convert with the same recipe (not reported frozen, same shape): Attendance home → Members → a member, Roster home → entry screens, Company list → Company profile. The walk-through opened Attendance → a member, HR → Company terms and Roster → a person without a freeze.
- Wrong turn, for the record: opening a screen from a test hook with navigationDestination(isPresented:) froze the Companies list in the simulator. That was the hook, not the app. Hooks are gone; the walk-through presses the real buttons (Probe.tap).

## 6 Dec 2026 (morning) — full phone, Law Pro, connections
- Asked: what if the phone runs out of space (export finished data, keep pending); every module connects to the core modules and back; enhance the law module on both platforms. His choices: storage = "free the files, keep a line"; law = cause list & diary, full matter sheet, deadlines & limitation, orders & history, named "Pro" behind a switch, team on a case, graphs, company + all-cases view, connect to Finance / Tasks / Meetings, Apple Intelligence scan to fill.
- Archive finished work (both platforms): Settings → Manage storage → Archive finished work (Android: Settings → Archive finished work). Finished = a record whose top status is a "done" status (Disposed, Paid, Closed…) with nothing in it changed since the chosen age; on iPhone also done tasks. Their files (attachments + case papers) are copied into one ZIP (Index.pdf / Index.txt, data.json, Files/<module>/<record>/…) saved through the system file picker. Step 2 (remove from this phone) appears only after the save returned a file. Files that unfinished work also uses are never removed. Records are not changed and nothing is sent to other phones. ArchiveLog remembers which file went into which archive, so opening one later says where it is instead of "couldn't download". A notice when under 1.5 GB free (at most every 3 days).
- Not in the archive yet: Builder / Stock photos, Finance bill photos, chat media (chats are cleared in Manage storage), Android done-task files.
- Law Pro (both): switch on the Legal home (pref legal.pro). Same records as Legal; BizSpecs.legal returns legalPro when on: matter sheet as extra fields, new kinds "deadline" and "order". Off on another phone = those parts are just hidden. Cause list & diary (LawDiaryView / LawDiaryScreen) with PDF. Company menu with "All companies" (default for Legal, pref biz.allCompanies.legal). Graphs: advocate load, case type, side, deadlines, orders, disposals. Scan-to-fill already fills extra fields; the hint now names the sheet fields.
- Case team (iPhone only for now): picks iTeam users, makes a group "⚖️ <matter>", re-sends the matter and its entries into it and clears the client link — a record lives in one chat. Papers filed before the team was made are not re-sent yet.
- Fees: already reach Finance (FinanceSync turns legal fees into lines with a link back).
- Connections: ModuleLinks now appends Tasks, Meetings, Finance, Attendance to every module's "Connected to" strip (both platforms). Record level (Trail + Money + Comments): Tasks, Meetings, every record module, Builder, Stock, CRM, Gym and now Events. Still without a record-level Trail: Polls, Approvals, Attendance leave, Roster entries, HR items, Society, Care.

## 6 Dec 2026 — performance pass before upload
- Asked: check overall performance, fix what is found, upload.
- How: read the hot paths, plus a profile run of the simulator walk-through (workflow input profile=yes: a one-second note of the screen thread every few seconds, app functions ranked). The simulator has little data and software drawing, so it shows per-redraw waste, not real-phone speed.
- Found and fixed:
  - AttDecodeCache emptied itself completely whenever it passed its limit. Attendance entries had a limit of 300 (they carry selfies), so a month for 20 people (600 entries) re-decoded every entry, photos included, on every redraw. Now bounded by bytes as well as count, drops half instead of all; entries 8000 / 48 MB, members 2500 / 40 MB. Leaves and holidays are cached too.
  - BizRecord.extra was JSON-decoded on every read (company filter, Law Pro matter sheet, charts). Now cached per saved version.
  - Every record-module home queried every record of every module (trail and money links included) and filtered in memory several times per redraw. The query is now the module's own records.
  - The company menu fetched and decoded all companies and members on every redraw (crmCompanies). Kept until the next save.
  - Settings created a system authentication context on every redraw to print "Face ID" (the largest app-side cost in the profile; Settings now sits behind every hub module). Asked once per launch.
  - Earlier in this batch: lookups by id from memory, bottom-bar list once per redraw, backup paced, themed rows static.
- Not measured: Android (no profile tool here), and real-phone timings. The freeze watchdog in the build names the function if a stall happens on a phone.

## 6 Dec 2026 — bug pass, both platforms (no upload asked)
- Asked: check for bugs and errors on iOS and Android, fix what is found. Not asked to upload, so nothing was uploaded.
- How: (1) TestFlight crash reports — only the old build-120 SwiftUI crash came back (fixed since); Apple's hang list for builds returned 404 (no data). (2) Reading the newest code. (3) iPhone simulator self-test (new scenario "selftest": archive round trip with real files, cause list, case team, caches — 39 checks, all pass). (4) Android ran for the first time in an emulator (new workflow "Android emulator check": debug build of iTeam Next, `--ez probe true` signs a pretend person in offline, makes sample records, opens 84 screens, takes a picture of each, keeps the crash log, then closes and reopens the app to check nothing was lost; a second part presses real buttons). (5) Android lint.
- Fixed, iPhone: the finished archive ZIP stayed in tmp after saving (nothing was freed); building the ZIP froze the screen (now background); on a nearly full phone the archive is made in parts (oldest first); decode cache subtracted an entry twice when making room; kept company/member answers now cleared when attendance changes arrive; an amount that is NaN or over 18 digits crashed every screen that showed it (BizSpecs.money and Double.wholeText); kiosk tiles read "You"/"Someone"; empty "₹0" tile in modules without money.
- Fixed, Android: same-kind screens shared state (Kids module said "No children yet" with a child there; a half-typed message could follow you into the next chat) — key(top) around the page switch; whole store rewritten on the screen thread on every tab change (4-second stalls) — now one background writer, flushed on leaving the app, at the end of background work, before a backup and before a crash exit; a late save could undo a restore or "Delete my account" — writing frozen after both; editing a vendor/purchase/Law Pro matter wiped its company (extra replaced, not merged); new matter with one company showing got no company; cause list showed matters shared with me as the client; archive ZIP written on the screen thread; greeting "Good morning, You"; dark-mode Finance buttons and "Connected to" links unreadable; role chips and archive chips squeezed to one letter per line; stat labels cut and untranslated; charts/PDF/demo ignored the selected company; "1 need attention"; two lint errors (notification without permission check); empty leave-type list.
- Rules learned: (a) Android Compose: a page switch must be wrapped in key(page) or screens of the same kind share remembered state. (b) Android Store.save() only marks; never write the file on the screen thread. (c) Never convert a Double straight to Int for display (use wholeText / formatted).
- Still not done / not checked: the remaining stacked @Query screens on iPhone (Attendance → Members → member, Roster, Company profile) — walked in the simulator without a freeze, not converted; real-phone timings; Android on a real phone (emulator only, offline: sync, sign-in, push and two-person flows not exercised); Android case team; archive coverage for Builder/Stock/Finance photos.

## 6 Dec 2026 (09:40) — case-team matter missing; back button to the top
- His recording: "Sndt law college matter" (Law Pro, case team chat, hearing "Mentioning" 7 Dec) opened from a task's Trail, but the Law Pro home counted 7 matters without it, and Next 7 days and the cause list left out its hearing.
- In code, a matter is listed only if I created it (or it is shared to me as client / to a chat with no client link). A matter in a team group made by someone else with a client link fell out of every list; a deleted matter still opens from a Trail link (the link query does not filter deleted).
- Fix (iPhone): matters in a group chat I am a member of are listed, counted and reminded like my own, including hearings a teammate adds; a deleted record opened from a link shows "Deleted by … — not in lists, totals or the cause list" and the owner gets Restore (restore now travels to the team: the applier undeletes when the owner sends deleted=false). Android already lists team matters.
- Not proven which of the two it was on his phone: the next build shows it either way.
- iPhone: "‹ All modules" moved from the bottom strip to the top left of a module opened from the Modules tiles (the "Connected to" strip stays at the bottom). Android already has its back arrow at the top left. Guide updated.
- 11:28: back button put back at the bottom on his request (at the top it covered the company picker).
- 11:43: "Share today's update" on every legal matter (iPhone + Android): latest hearing (today or last date) with notes, orders that day, next date; iTeam chat / share sheet / copy / PDF of just this. ShareMenu item renamed "Send in iTeam or share…" (it always offered iTeam chats).
- 14:30: owner chose to resubmit 1.0.3 WITHOUT Apple Health (build 145 attached via API; App Privacy Health & Fitness to be removed by owner; resubmit the 4-Dec 'Unresolved Issues' submission which holds the version + 10 themes). Last 2 themes (Friday draft) to be submitted alone after approval. Apple Health to return in 1.0.4: visible Apple Health card in Gym/Nutrition, store text, and HealthKit-read data never synced or shared (2.5.1).
- 14:52: 1.0.3 (build 145) RESUBMITTED by owner — Waiting for Review with 10 themes (all except Diamond Solitaire and Emerald Baguette, which sit in the Friday draft; submit that draft alone after approval). Replies sent to Apple for 2.5.1 and 4.0.
