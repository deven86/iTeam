# iTeam pipeline — OPEN items only

Cleaned 15 Dec 2026 (21:46, his words: "Check what is done already and remove them"). Everything that is built and uploaded was moved, unchanged, to `design/pipeline-history.md` (the full record: dates, his words, causes, file names). Read the history before touching an old area.

## Standing rules
- Both platforms for every item (iPhone/iPad AND Android), Hindi + Marathi text, guide PDF (`sh tools/guide/build.sh`), compile checks (ci.yml, android-apk.yml).
- Upload, server deploy, App Store submit: ONLY on his word. Order: iPhone internal → external → Android.
- Repo must be PUBLIC for Actions. Secrets never in chat.
- Be honest, correct him, short mobile replies. Credits are limited.
- RULE 14 Dec: data created in a company reaches every member of that module, connected to each other or not.

## What is live (15 Dec 2026, ~21:30 IST)
- iPhone build 180 (1.0.4): internal testers; in Beta App Review for external (178 already approved for external).
- Android 1.0.397 on the website. Server (relay) 6d4c7ec, Mumbai, 909 MB.
- App Store: 1.0.3 live. 1.0.4 with build 178 WAITING FOR REVIEW, manual release (not 180).
- NOTHING from 14–15 Dec has been confirmed on a real phone.

## 1. Waiting for his phone test (built and uploaded; remove once he confirms)
- A47/A53 Stock Pro entries reaching his iPhone (JOURNAL, Manupatra) — builds 177+.
- "wrong key" between his iPhone and his Android accounts — key tied to public key (177 / 1.0.378).
- A51 punch out for staff (selfie size, 1 MB server limit).
- A54 money entry asks Personal / company; move a Finance entry to another book. His ₹1,45,000 entry still to move by hand.
- A57 link a "Not on iTeam" member (Pooja). Open question: was she linked before her reinstall?
- A58 recovery PIN (Android + server). A56 attendance after reinstall — believed to be the key fault; unproven.
- A59 live line: Android 1.0.389+, iPhone 178+ (iPhone needs "Turn on"). Seconds per message each way not measured.
- A63 Modules screen alphabetical, no Views / Rooms / Approvals tiles.
- A64 stock from delivered requirements (Camera cctv should appear), fixed asset switch, custody, dead stock register.
- A65 Finance attachments (Android new; iPhone opens on tap).
- A44 five new paid Home themes — in the builds, seen by owner only; he has not reviewed them on a phone.
- Server: first nightly backup after the memory fix (check with relay-check.yml that there is no OOM kill).

## 2. BUILD QUEUE (he said 15 Dec 21:36: build everything pending, step by step, one upload at the end)
### Batch 1 — WRITTEN 15 Dec, compile: Android passed (ee9d114), iPhone running. Not uploaded.
- A66 part 1: "Opening…" indicator for files outside chat (iPhone OpeningHUD; Android AppState.openFile).
- A55: money entry inside a record → Delete to "Deleted entries" (who / when), Restore; Finance entry follows.
### Batch 2 — Law (A62), 14 items — STARTED 15 Dec
WRITTEN (not uploaded): item 1 — the swipe "Done" on a hearing in a matter (iPhone) now opens the hearing on Done so the next date is asked (Android had no such shortcut; its editor already asks). Item 2 — "Move this case" inside the matter (iPhone; Android has the Move button on the list row). Item 14 — "Opt out of this case" for a team member on both (a line in the team chat, then leaves the group); the team section now also shows to team members on iPhone. Owner removing a member: iPhone already had it (key rotates). ANDROID CANNOT remove a member yet — it has no group-key rotation at all; needs building before item 14 is complete there.
Item 3 checked: both say "people you add later get the matter and everything in it" — not phone-tested.
Also WRITTEN 15 Dec (22:40): item 6 "Next date awaited" card at the top of a matter (iPhone new; Android card renamed from "No next date set"); item 7 purpose quick-picks under Purpose (free text kept); item 13 same-day warning in the hearing form (other upcoming hearings of mine that day, with court).
ALREADY IN THE CODE with Law Pro ON (checked 15 Dec): case no., CNR, bench in the matter sheet (10); "Deadlines & limitation" with due date (8 — check it reminds the team); "Orders" kind (9 — check file-and-notify); money card with fees due / received / total due (11).
Also WRITTEN 15 Dec (23:30): item 12 "Hearing history (PDF)" on a matter (both); item 8 legal deadlines now remind the WHOLE case team 7 days before, 1 day before and on the day (iPhone reminded only the maker on the day; Android did not remind Open deadlines at all); item 5 Bill (due) / Receipt (paid) / Payment voucher (paid, on the client's phone) as a PDF for each fee and case expense (iPhone: button on the entry; Android: "Bills, receipts and vouchers" card).
Item 9 as it stands: add the Order entry, then file the paper in the matter's Documents → "Orders & judgments"; filing already sends a loud line to the matter's chat (team, and the client when the matter is in the client's chat). A single "order received" form that does both is NOT built.
STILL TO DO: 4 court list by country + Custom (needs lists from official sources); 9 one-tap form; 11 fee reminder to the client; Android owner removes a member (group-key rotation).
1. Done asks the next date on EVERY path (editor already does; find row / quick / Watch / Android shortcuts); real next hearing with the outcome.
2. Move a case person ↔ company, company ↔ company — exists in the row menu; add inside the matter.
3. Add iTeam users any time (LawTeamSection exists; check late joiners get old entries and documents).
4. Court list by country + Custom (lists from official sources, not memory).
5. Bill / receipt / voucher from a matter, client side too.
6. "Next date awaited". 7. Purpose of hearing. 8. Deadline alerts (advocate enters the date; no limitation maths). 9. Order received → file + notify. 10. Case no. + CNR. 11. Fees line (billed / received / balance). 12. Hearing history PDF. 13. Clash warning.
14. Opt out of a case (member removes self); owner removes a member; key rotates; "You opted out on …".
### Batch 3 — NOT STARTED
- A68 PDFs with QR: all tasks (group / personal / mine), requirements per company, QR on Stock / Procurement / Vendors / Accounts reports; only members can open what they scan ("You are not a member").
- A66 part 2: Settings → auto-download Photos / Documents / Videos (Wi-Fi only option), blurred preview until tapped; warn about 45 / 30-day file expiry.
- A53: same delivery guarantees for Attendance, Finance, CRM, Law, Society, Clinic, Tuition, Shop, Rent, Approvals, Meetings, company Tasks; owner phone re-publishes member lists.
- A54 leftover: Counter sale and Watch "Speak" expense still choose the company by themselves.
### Batch 4 — speed (A60 / A61), needs phone tests, NOT STARTED
1. Android: sent message shows at once; "sending / failed — tap to retry"; outbox must not jam on one refused item.
2. Chat messages before bulk module data in the outbox (keys first).
3. Live ticks (sent / delivered / read), typing indicator.
4. Live line stays ~60 s after leaving the app.
5. Android always-connected service (permanent notification, battery-setting helper, on by default for company staff).
6. iPhone: notification from the relay for connected iPhones, iCloud one silenced; then the notification stores the message; then receive off the screen thread.
7. Android per-screen refresh instead of one app-wide tick. 8. Blurred photo previews.
9. Later: full move of iPhones off iCloud (most iPhones connected + 2 GB server + fallback).

### A69. Leave notice rule (15 Dec 2026, 22:00–22:20) — WRITTEN both platforms, not uploaded
His screenshots: VJCOP KHONI "Apply before 7 days"; Trupti kale asked on 15 Dec for Casual leave on 19 Dec and it reached him as PAID with no warning.
- Cause: lateness was decided only on the employee's phone from its own copy of the rules; staff phones never checked. A phone without the rule (old app, rule set later, copy lost) sends a paid request. Which it was for Trupti: not known.
- His decisions: late requests = the COMPANY CHOOSES (blocked, or allowed but unpaid); OWNER AND ADMINS may override; SICK leave is exempt but the MEDICAL CERTIFICATE attachment is mandatory.
- Built: company field `leaveLateBlock`; Rules & settings picker / chips; employee form refuses a late request when blocking is on, unpaid otherwise; sick types (name contains sick / medical / illness) skip the notice rule but cannot be sent without an attachment; STAFF PHONES WORK OUT LATENESS THEMSELVES from the request's date and their own rule (iPhone LeaveRule.lateForStaff, Android leaveLateForStaff) — warning, Paid off by default, "Paid (exception)" for owner and admins; sick leave with no certificate is flagged. Android leave form got attachments (it had none) and the approver can open them.
- Limits: an employee on an OLD app can still send a late or uncertified request — it now arrives flagged on staff phones, it is not refused at source. Leave types with other names for illness are not recognised. For Trupti's request: on the new build it will show as late with Paid off.

### Batch 5 — older leftovers he approved 15 Dec 21:50 ("Do all this and then we upload"), NOT STARTED
1. Library: ISBN scan (camera barcode → fills the book), QR labels for books and shelves.
2. Shop & Khata: barcode scan at the counter, stock deducted on sale, sales returns, day-end report.
3. Gym: nutrition on Android (iPhone has it) — and with it the other Android gaps on that line: leave comments, Roster PDF, changes-only backup, Business Tasks Pro, scan-a-bill. He named Gym; do Gym first, then ask or continue down the line.
4. Linked devices on one account, sync health screen, restore an iPhone backup on Android and back. The cross-platform restore needs one account that works on both platforms — design first, tell him the limits before building.
5. Trail / Money / Comments inside Finance screens (then Attendance and Society).
Kiosk-only pairing: he did not pick it; still waiting for his yes.

## 3. On hold until he says
- A67 audio / video / group calls (needs a second, bigger server: TURN + SFU; CallKit / Android call service).
- Web, Windows and Mac versions (Mac tick-box first, then desktop from the Android code, then web chat-only).
- A38 modules and themes downloaded only when wanted.
- Recovery PIN for iPhone; one key shared between a person's iPhone and Android.

## 4. Not app code / needs him
- A45 referral levels (25 → Ambassador, 50 → recognition): needs his answer on the rewards. Not in the code.
- A46 landing pages (Business / Education / Personal). A49 Apple Search Ads. A50 promotions per audience (Rooms 18+; per module). Meta ads.
- A48 create in-app purchases for the paid Home themes (5 new + check the older 14); festival-week free offers.
- 2 GB server (recommended before more live lines / iPhones on the relay). Server: keep waiting-message bodies on disk, prune delivered messages sooner.
- Game Center entitlement fix (1.0.3 was held until he unticked it; check 1.0.4).

## 5. Older leftovers — keyword check of the code on 15 Dec only, NOT a full audit (details in the history)
Not found in the code (still open):
- Kiosk-only pairing (QR, no owner chats) — waiting for his yes since 9 Dec.
- Library: ISBN scan, QR labels. Shop & Khata: barcode scan, stock deduction, returns, day-end report.
- Android: gym nutrition; leave comments; changes-only backup; Roster PDF export; Business Tasks Pro; AI assistant (scan a bill).
- Linked devices on one account; sync health screen; cross-platform restore (iPhone backup ↔ Android).
- Trail / Money / Comments inside Finance, Attendance and Society screens; automatic stock return on cancel.
- Poster / flyer maker with auto-posting (needs Meta APIs) — partly there (2 files mention it).
- Roster: compulsory-photo rule and visiting-faculty side (1 file mentions it — check).
Found in the code, so REMOVED from the open list: Android Finance Pro, Crush on Android, App lock (both), Private server screen (both), vault phone, Android society comments, task invitations in Approvals, Roster any-minute times.
The long Android-parity and notification audits of 2 Dec were not re-checked line by line; they are in the history.
