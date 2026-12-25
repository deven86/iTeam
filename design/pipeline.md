# iTeam pipeline — OPEN items only

Cleaned 15 Dec 2026 (21:46, his words: "Check what is done already and remove them"). Everything that is built and uploaded was moved, unchanged, to `design/pipeline-history.md` (the full record: dates, his words, causes, file names). Read the history before touching an old area.

## Standing rules
- Both platforms for every item (iPhone/iPad AND Android), Hindi + Marathi text, guide PDF (`sh tools/guide/build.sh`), compile checks (ci.yml, android-apk.yml).
- Upload, server deploy, App Store submit: ONLY on his word. Order: iPhone internal → external → Android.
- Repo must be PUBLIC for Actions. Secrets never in chat.
- Be honest, correct him, short mobile replies. Credits are limited.
- RULE 14 Dec: data created in a company reaches every member of that module, connected to each other or not.

## Shipped 20 Dec 2026, night — the new screens. His words (21:15): "Add those new ui design you showed my like today and other in law pro and task , and deploye everything again first android then oc and then mineral And external testers and then App Store"
- BUILT on iPhone, Android and PC, from the mockups "iTeam — five new screens": **Today** (phone: pill at the top left of Chats, on iPhone in place of the profile picture; PC: a live Today tab), **task cards**, **the people cluster on a task**, **Law Pro month calendar**. Shared rules in `TodayCore.kt` (Android + PC); iPhone in `Features/Today/TodayViews.swift`. Nothing new is stored or sent.
- NOT BUILT from the mockups: events and travel as swipe cards with pictures, expenses to Finance and company/branch (needs new data and his answers on "branch" and on Apple's picture sheet).
- Out, in his order: **Android 1.0.540** on iteamchat.in (code 1034898) and a Play closed-test DRAFT (he presses Start rollout); **Windows 1.0.121**; **iPhone build 199** internal, external submitted to Beta App Review; **App Store 1.0.4 with build 199 WAITING_FOR_REVIEW** (build 198 was withdrawn from the queue first; manual release).
- Seen: PC pictures (release pc-shots 50–53) and Android emulator pictures of Chats, Today and the calendar (0 crashes). The iPhone screens compiled and were NOT seen in a simulator or on a phone; the Android task cards were not seen either (a sheet covered them in the emulator picture).
- Server not touched (no deploy needed).

## Shipped 20 Dec 2026, evening — after the full application audit. His words (19:50): "Push the changes in server , also update ios internal external and App Store version … also update android version and pc version , add pc version link to our website"; (20:10) "push to Apple App Store"
- **main is the audit code** (fast-forward from `full-application-audit`). The code before the audit is the branch `backup/pre-audit-2026-12-20` in both repositories.
- **Server: version 20261220-6da2fc5, live since 20:06 IST (14:36 UTC).** relay.yml now copies the server's journal and snapshot into `backups/pre-deploy-<time>/` just before it changes the program (43 MB this time). Checked afterwards: `relay-ping.yml` (new, read-only, from outside: HTTP/2, a record type only the new server knows is answered), 68 users and 17,668 waiting items as before, push keys set, nothing new in the log. **Going back:** run relay.yml on the branch `backup/pre-audit-2026-12-20` with deploy=yes (main no longer holds the old server).
- **iPhone build 198 (1.0.4)**: internal testers; external group "Friends" submitted to Beta App Review 20:45 IST.**
- **Android 1.0.535** on iteamchat.in (version.json code 1034796, min unchanged 1033977; the file is 41 MB). **Play closed test:** uploaded as a DRAFT release, version code 1034804, shown in Play Console as 1.0.11 (the Play app itself is still a draft, so Google refuses anything else): he has to press Start rollout.
- **Windows 1.0.117** on the release `windows-latest`. **The website now offers the PC download**: third button and install box on the home page (first for visitors on Windows, hidden in the top bar on phones), a Windows PC tab in the install guide (get.html), one FAQ entry. The link is the release file, 128 MB: too big for the website repository (100 MB a file). If the main repository is ever made private again, this link stops working.
- **App Store: 1.0.4 resubmitted with build 198, WAITING_FOR_REVIEW (about 21:00 IST), manual release. The 15 Dec rejection reason was not seen (he said: push, deal with issues if they come). The old rejected submission was cancelled first; reusing it gave Apple 500 errors.**
- What went out is the audit's work (server fixes, faster receiving on all three apps, iPhone delete-account, grievances and module requests from Android and PC reaching the owner). **None of it has been tried on a real phone or PC.**
- **The audit reports are not in this repository.** They are on the local branch `relay-hold` (folder `audit/`) and were sent to him as files: they name weaknesses that are still open (O0, S16, S23, S41 and others) and this repository is public.
- **Waiting on the server (his question, 20:10: is it useless, should it be deleted?).** 17,668 items, 2.29 GB of the 38 GB disk (29 GB free). Read-only report (`relay-speed.yml`, new section "by the reason it is still here"): 1.31 GB is history and repair copies for phones that opened iTeam in the last 7 days and have not collected them yet (12 people); 0.97 GB (11,507 items) waits for unused phones of 9 people who are active on another phone, which already has all of it; 8 items wait for someone who has never connected. The server removes an item when every phone seen in the last 60 days has it, and in any case after 30 days. NOTHING WAS DELETED: it slows nothing, and deleting would make a phone that comes back miss it. Offered, not built: stop holding for a phone unused for 14 days when the same person is active on another phone; and the real cause, the amount of repair and history data the apps send (G3, about 700 MB a day for 68 accounts).
- **Not built:** the five mockups (Today button, task cards, Law Pro calendar, live dashboard, event/travel cards) are designs only; he asked 20:53 "where is the today button" — told him it waits for his "build".
- **Needs him:** Play Console → Start rollout; try build 198 and Android 1.0.535 on real phones (the one-hour check in PLATFORM_FEATURE_PARITY.md, and one test grievance from an Android phone); Lightsail automatic snapshots (S20); a new iCloud token for the server (private security report, "After deploying"); decisions O0, S16, S23, G3; "build it" for Report / Block / rules in Android and PC rooms (A18, needed before Play production); the five design mockups ("iTeam — five new screens") wait for his changes or "build".

## Shipped 18 Dec 18:50 — iPhone 190 (internal + submitted to Beta App Review), Android 1.0.462 on iteamchat.in (emulator 95 screens, 0 crashes, 0 frozen): Rooms full history on open, Finance PDF logo of the book's company, Android backup streams AES-GCM (OOM since 16 Dec fixed). Windows 1.0.13 on release windows-latest.

## What is live (16 Dec 2026, 15:45 IST)
- iPhone build 183 (1.0.4, commit 58485e5): internal testers now; submitted to Beta App Review for external 16 Dec 15:40 IST. Builds 181 and 182 are older; 181 is approved for external.
- Android 1.0.434 on the website (same commit; Pages deployment of 543dc91 succeeded 15:42 IST).
- Server: version 20261216-0056f47 since 14:30 IST (see the stability pass, item 1).
- 183 / 1.0.434 hold everything written 15–16 Dec that was waiting (Android backup service, Approvals bell, iPhone server upload) plus the stability pass below. Guide page 21d.
- App Store: 1.0.3 live. 1.0.4 with build 178 WAITING FOR REVIEW, manual release, untouched.
- NOTHING from 14–16 Dec has been confirmed on a real phone.
- Simulator walk on this code (run 49763739337, iPhone and iPad × real, tour, wonders): all six reached the end, the app never stopped. Stalls of 2–10 s were noted, most inside Apple's drawing code; the runner's simulator had no graphics hardware that day ("AppleM2ScalerParavirtDriver" missing), so this run cannot say how much is the app. Slowest spot: iPad, Chats → Settings → Companies. One stall of 4–5 s at launch was iTeam waiting inside a notifications call on the screen thread: not looked into. The tour's "Companies, roles & kiosk" button name is out of date (Settings was rearranged), a fault of the test, not the app.

## STABILITY PASS — 16 Dec 13:37, his words: "make it stable for android and ios . Final check for mass use … Run on a simulator do the changes needed and publish everywhere android and internal external ios tester"
Upload of the apps is authorised by that message (iPhone internal → external → Android). The SERVER is not named: deploy needs his OK.
Found by reading code and by the checks (emulator, simulator, crash reports, server check). Not reproduced on his phone.
1. SERVER — DEPLOYED 16 Dec 14:30 IST on his word ("Yes deploy", 14:26). Version 20261216-0056f47. Down about 50 s (stopped 08:59:29 UTC, answering 09:00:19). After: snapshot.json 876 MB → 16 MB, bodies 644 MB in `envs/`, old file kept as `snapshot.with-bodies.bak` (876 MB, can be deleted after a few quiet days), memory used 619 → 338 MB, swap 446 → 66 MB, 0 restarts, 10,010 waiting messages all still listed, a new message accepted after the restart (seq 25481). Not possible to go back to the old program without losing messages that arrived since. Daily backups now hold the list only, not the waiting bodies. What it was (relay/store.go, api.go; commits c9b40d0, c4cf0b6): Server check 16 Dec: snapshot.json 876 MB (240 MB on 14 Dec), 10,005 waiting messages for 27 people, swap in use, two out-of-memory kills on 14 Dec. Cause: every waiting message body is held in memory and rewritten into the snapshot and each daily backup. Change: bodies live in files (`envs/`), memory holds only the list; one answer to a phone is at most 16 MB; a message for a person who has not connected yet is kept (only when the sender asks, `hold`) instead of refused. First start moves the ~10,000 bodies into files and keeps `snapshot.with-bodies.bak`. Tried at full size here (relay/big_test.go: an old-style 918 MB snapshot, 10,000 messages): first start 5.2 s, peak memory 32 MB, snapshot afterwards 1.4 MB, every body read back.
2. Android start: the data file was read on the screen thread (his 20-second start, "isn't responding"). Now read in the background, piece by piece (`Store.parseFile`), with "Opening your data…" on screen; one bad entry is skipped, not the whole file. Emulator, 35 MB store (600 contacts with photos, 8,000 messages, 52,000 records): first picture 1.4–1.8 s, store open after 5.2–5.5 s, nothing left out, 0 ANR.
3. Android save: written straight to the file in pieces (it was one text in memory under the store's lock); the server is told "collected" only after the save (`Store.onSaved`, `RelayCloud.inboxCommit`). Catch-ups applied 20 at a time, 24 MB per fetch at most.
4. iPhone: the same "collected too early" fault (`RelayClient.seq` moved at fetch; an iCloud error after the server fetch threw the batch away). Now `commitInbox` after `save()`; the server batch is used even when iCloud fails; the iCloud "from here next time" mark follows iCloud's own envelopes only.
5. Android send: a server error (5xx, 429) queues the message instead of failing it (`ServerBusy`); an all-refused send no longer loses the sender's own copy or blocks the outbox.
6. iPhone crash (TestFlight, 1.0.3 build 170, tester notes "Companies in setting"): the watchdog closed iTeam while the screen thread read the company logo file on every row. Logo now cached (`CompanyBrand`). "Home Screen setting crash" (tester note, no log): NOT investigated.
7. Android copies for the screen (`attList()` and the like, ~190 call sites) were made by writing each record as text and reading it back. Now walked (`JsonCopy`). The first large-store save took 44 s on the emulator; suspected cause is these reads holding the store. Measured on the emulator (run 49755346293): copies of 52,101 records old way 1,262 ms, new way 106 ms, same result for every record; a save of the 35 MB store 1.8 s once the app has settled (the 28–44 s was the very first save, straight after 52,000 records were made); `attList()` with 30,000 records about 200 ms a call, 4 calls in 10 s on Chats.
Checks on the latest code: Android full walk (run 49756834722, commit 0480995): 95 screens, 0 crashes, 0 frozen, data kept after reopening. Android large store (run 49755346293): see 7.
Open after this pass: every whole-list read still copies every record (a cache per list is the real fix, not done); iPhone large-store start not measured; Deven's Web Network not re-read.

## WRITTEN, NOT COMPILED, NOT UPLOADED — Android backup (16 Dec, commit 918e8fa). Repo was private: no build ran.
He reported: users cannot find their backup in Google Drive; his backup stopped with "no internet" on a working line; the upload to the server did not go.
Causes found by reading the code (not reproduced on a phone):
- The backup ran on the Backup screen itself and wrote straight to Drive / the server. Screen off or another app open → Android cuts the app's network → Java's "unable to resolve host" error, shown raw.
- The daily backup ran inside the 15-minute mailbox check (about 10 minutes at most) and opened yesterday's file for writing first: a large backup that did not finish left an empty or broken file.
- "Backup saved" was shown when the file was handed to Drive, before Drive had uploaded it.
- The server upload had no retry and no check that the server kept the file.
Changed: `BackupService` (foreground service, notification, wake lock): 1 build the locked file on the phone, 2 deliver it (4 tries, file not rebuilt), 3 check (size where the place reports it; the server's own list). Daily backup starts when iTeam is opened (Android refuses a foreground service from the background on newer phones) and at most every 3 hours after a failure. "Last backup" shows the file name, place and size. Free-space check before building. Server side unchanged (no deploy needed).
Limits: an interrupted server upload starts again from zero (resume needs a server change); Drive's own upload after hand-over cannot be watched by iTeam; the daily backup still overwrites one file; iPhone not touched.
Also WRITTEN, NOT COMPILED (16 Dec ~11:15):
- Android frozen screen (his report was an ANR, not a crash; 1.0.424, Samsung Fold, Android 16): the screen thread waited on the store's lock in `Store.attRec` (Approvals bell on Chats) while a push message was saving the whole store as one JSON text under that lock. Fix: `Store.snapshot()` takes the lock 300 records at a time; the bell's count is worked out off the screen thread. Same file format.
- iPhone "can't upload to server": the upload used the ordinary URL session, which stops when the phone locks or iTeam leaves the screen. Now a background session (`VaultUploader`), screen kept on, percent shown, and the server's list must show the file at full size. He did not say what message he saw — if this is not it, ask for the red text on the Private server screen.
- His video (16 Dec 10:57, Fold, 1.0.424): iTeam took about 20 s to open; "iTeam Next isn't responding" twice (tapping the Approvals bell on Chats; after Accept on a task) — the same lock wait as the log, fixed above; toast "Not delivered: unknown recipient" after acting on a task in a group.
  "unknown recipient" is the server refusing an envelope for someone who has never connected to it (an iPhone that has not tapped Turn on, or an old Android). That person does NOT get it. WRITTEN: the toast now names who missed it and what they must do.
  NOT FIXED: (a) the server could hold envelopes for people who have not connected yet and hand them over on first sign-in — server change + deploy, needs his OK; (b) the 20-second start (the whole store is read as one JSON file at start) — not looked at.
NEXT: he makes the repo public → compile checks (Android + iPhone) → fix → then ask before uploading.

## NEW REQUESTS 16 Dec 10:54 — pipeline only ("add this in pipeline"), not designed, not started
- A70 CANCELLED by him 16 Dec 19:18 ("Ok cancel that"); replaced by A73. Was: Co-owners of a company: the creator adds another iTeam user as an owner. The added owner gets the company's data on his phone (through the server / "Deven's web" restore path) and can back it up. The added owner CANNOT remove the creator; the creator CAN remove an added owner.
  To design first: what "owner" may do that an admin may not (delete the company? billing? add other owners?); every module's "owner only" rule reads one owner id today (`ownerID == me`) on both platforms — this touches every module; how old records reach the new owner (they were encrypted for the people who had them then — the existing resend / "ask teammates for my data" path, or a full resend from the creator's phone); what happens to his copy when he is removed (it stays on his phone — it cannot be pulled back).
- A71 "This user is me" — one person on 2–5 phones, with the same or different sign-in ids, each a full copy of the main app.
  Same id on several phones is the "linked devices" item already open (batch 5 item 4): each phone has its own key today, so a second phone with the same id replaces the first. Different ids marked "this is me" = an alias: everything sent to one is also sent to the others, and what any of them does counts as him.
  To design first: keys (share one key between his phones, or encrypt to each); read / done state across phones; removing a lost phone; Android ↔ iPhone; server cost. Large work; needs his answers before building.

- BUILT 16 Dec night (see commits), not yet confirmed on a phone: A72 Android groups: "Remove from group" (owner and admins). iPhone has it. Needs: hand-over of the removed person's open tasks in that group (same rule as Leave), a new group key so they read nothing afterwards, the change line in the chat. Added 16 Dec 19:12 ("Add to pipeline").
- Done, not yet built (repo private): Android "Make admin / Remove admin" in group info (commit after 476917c). Scan button + member-only scan opening: iPhone 184 internal, Android 1.0.438; 184 still to be sent to external review.

- BUILT 16 Dec night (see commits), not yet confirmed on a phone: A73 Old company data for a new admin or a new employee (his words 16 Dec 19:18: "if I add a new member and make him admin then he should receive all the back data of the company … if someone resigns … new employee … should get access to the old data also").
  Today (checked in code): a new admin gets old ATTENDANCE and FINANCE only, and only through the once-a-day owner/admin compare (Deven's Web step 3), so up to a day late; stock/builder history only when their phone asks after a reinstall; tasks, other modules, documents and old group messages never. A new employee gets nothing old.
  Plan: (1) the moment someone is made admin, the owner's or an admin's phone sends the whole company history (attendance, finance, stock, procurement, every module record, documents) through the server, with a progress line; (2) a new employee gets the old records of the modules they work in, never other people's salary, HR or private records; (3) "Hand over" when someone resigns: the owner picks who takes over, and the leaver's open tasks, clients, leads, matters and documents move to that person with their history; (4) old group messages: optional "share past messages" when adding someone.
  DECIDED 16 Dec 19:21: (2) only the modules the owner ticks for that employee; (4) when adding someone to a group, ask "Share past messages?" — Yes sends them, No sends nothing.

- BUILT 16 Dec night (see commits), not yet confirmed on a phone: A74 A QR on EVERY PDF (his words 16 Dec 19:19: "when a receipt or voucher is generated or any pdf is generated that should have a qr … directly get to that destination … only the member connected or associated can have access, rest see not a member").
  Today (checked): iPhone has ~56 PDF places, 2 carry a QR (Finance month report → Finance; Stock report). Android 13 places, 4 with a QR. Receipts and payment vouchers have none.
  Plan: (1) every PDF gets a QR by default, pointing at its module; (2) single-record PDFs (receipt, voucher, bill, statement, prescription, task, stock item, requirement, matter, member, tenant…) point at that exact record: new links iteam://item/fin/<id>, iteam://item/voucher/<book>/<number> etc.; (3) every link checks membership before opening, as the task and stock scans do (current member of the company / book / group / store; anyone else "You are not a member"); (4) iPhone and Android the same. Large: ~70 places on two platforms.

- BUILT 16 Dec night (see commits), not yet confirmed on a phone: A75 Finance export and month picker (his words 16 Dec 20:11, screenshot of Finance → menu: "export entire data … now it only exports data of that month … spinning date like Apple has … I have to click for every month").
  (1) Export report (PDF), Excel (CSV) and Tally (XML) ask first: This month / Choose months (from–to) / All data. Also ask (20:17): Income only / Expenses only / Both. The PDF carries a QR: scanning it later opens Finance on the same period and the same Income/Expenses choice, for members of that book only (A74 rule). (2) The month bar opens an Apple-style wheel picker (month + year) to jump straight to any month, instead of tapping back one month at a time. iPhone and Android the same.
  (3) (20:48) "All entries" list at the bottom of Finance, like a bank statement: every entry of the book, newest first, grouped by date, each row with party/title, mode, amount in green (in) or red (out) and the running balance; scrolls through all months without changing the month; search and the Income/Expenses/Both filter on top; tap a row to open it.

- SHIPPED 17 Dec (iPhone 189, Android 1.0.456): A76 Grievance Transfer (17 Dec 15:46 "Both", 15:48 "Move to pipeline"): BUILT, NOT SHIPPED — kept on branch pipeline/grievance-transfer, taken off main. In the grievance editor: Transfer to a person (they get a copy with notes and files, "Under review", "Transferred from"; the original gets "Handled by" + dated note) or Move to a company. Limit: the new handler's copy does not sync back to the original. Not compiled yet.

- SHIPPED 17 Dec (iPhone 189, Android 1.0.456): A77 Law Pro hearings, faster (17 Dec 17:14, screenshot of Law Pro → Next 7 days; iPhone and Android):
  (1) Tapping a hearing in "Next 7 days" (and any hearing row) opens that case, on that hearing — today the tap does nothing.
  (2) Swipe RIGHT on a hearing → "Next date": asks the new date, attachments, and "What happened today". What happened is added to this hearing's notes, attachments go on this hearing, this hearing is marked done, and a new hearing is added to the case on the new date.
  (3) Swipe LEFT → "Order passed": asks "Next date" or "Case closed". Case closed → the case is closed (this hearing done, with the order). Next date → same as (2), with two attachment slots: the order, and other documents.
  Changes show in the case's chat like every other change; the client sees what they see today.
- A81 Punching from computers (18 Dec 20:40, his question "what if the employee installs the application in his laptop and punch in and out on it"): built on the Windows app — company rule pcPunch off (default) / approved (only PCs in pcDevices) / any; the kiosk is separate. Still to do on iPhone and Android: show and change this rule in Attendance → Rules & settings; mark punches made on a PC in reports.
- A80 Mac and Windows apps (18 Dec 16:20, pipeline only): his words "we make a Mac and windows application so this can be run on this platforms as well".
  Mac, step 1 (small): let the iPad app run on Apple-silicon Macs ("Designed for iPad", project.yml has no Mac setting today). Same App Store listing, same data, no new code beyond fixing what Mac lacks (camera scan, haptics). Step 2 (bigger, later): a proper Mac app (Mac Catalyst) with menus, windows and keyboard shortcuts.
  Windows (big): a new desktop app built from the Android Kotlin code (Compose for Desktop) so Store, Sync and encryption are shared, not rewritten. Signs in like Android. Needs: a Windows code-signing certificate (yearly cost) or a Microsoft Store account, a Windows build on GitHub Actions, and every new feature then also needs a desktop version.
  Not decided: order, and whether Windows comes before a web version.
  18 Dec 16:25 — he chose WINDOWS FIRST ("Start building one"), an .exe for employees' PCs, kiosk, Apple + Google sign-in, glass look, vault / server on the PC. Plan and the full iPhone feature checklist: design/windows.md. Step 1 written (desktop/, .github/workflows/windows-exe.yml), NOT compiled (repo private). Server accepts "windows" devices in code (relay/api.go), NOT deployed. Needs him: repo public; later a Google console origin, an Apple Services ID, and a decision on a code-signing certificate.
- A79 Relax in group chats (18 Dec 09:02, pipeline only, iPhone and Android; screenshots of group "Me myself"): his words "when one asked for relax in a group chat the user was still getting messages from other user in the group … the user who is in relax will not see those messages till the time is over. And in one on one chat keep the same rule can't send message like before."
  Seen: iPhone relaxing till 9:13; the Android member's "Hi" at 8:58 and 8:59 still showed and arrived on the iPhone.
  Plan: group chat: others can still send. The relaxing person's phone keeps the messages hidden (no alert, no unread badge, not shown in the chat), and they all appear when the relax time ends or the person taps "End now". One-to-one chat: unchanged, the other person can't send while the person is relaxing.
  Also seen: the same "changed what members can use in this chat" line shows 5–7 times in a row. Check whether each chip tap sends its own change, and merge them into one line.
- A78 Law Pro — cases with no next date (18 Dec 08:53, pipeline only, iPhone and Android): his words "if a case does not have a next date then to show - take action - as the case can get lost if no due date is there".
  Plan: any open (not closed) case with no upcoming hearing is listed on the Law Pro dashboard under "Take action — no next date" (count on a stat tile), with the case marked "Take action" in the case list. Tap → the case; swipe → "Next date" (same sheet as A77) to add the date. Leaves the list once a future hearing exists or the case is closed. Also counts a case whose last hearing date has passed without a new one.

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
Also WRITTEN 15–16 Dec (after 23:30), both platforms, not uploaded:
- Item 9: a NEW Order with its paper attached → the paper is also filed under Documents → "Orders & judgments" on Save (iPhone: by reference, linked to the order; Android: the Order form got "Attach the order paper", it had no attachments). Filing tells the matter's chat.
- Item 11: "Remind the client" on the matter's money card when something is due (owner only): client on iTeam → message in the one-to-one chat after a confirm box showing the text; otherwise the share sheet (WhatsApp, SMS). No automatic / repeating reminder.
- Item 4: "Pick the court" in the matter form. One table (`tools/courts_build.py`) builds `LawCourts.swift` and `LawCourts.kt`. India: Supreme Court, the 25 High Courts with their benches (names and benches as on en.wikipedia.org/wiki/Indian_high_courts, count 25 as on sci.gov.in), kinds of subordinate court and tribunal (place typed after the comma — these names are from general knowledge, NOT checked against an official list; he should read them). USA (uscourts.gov structure: Supreme Court, 13 courts of appeals, district + special courts, kinds of state court). England & Wales (judiciary.uk list). "Another country": kinds only. "My courts": save any typed court. NOT every country has its own list.
STILL TO DO: Android owner removes a member (group-key rotation).
1. Done asks the next date on EVERY path (editor already does; find row / quick / Watch / Android shortcuts); real next hearing with the outcome.
2. Move a case person ↔ company, company ↔ company — exists in the row menu; add inside the matter.
3. Add iTeam users any time (LawTeamSection exists; check late joiners get old entries and documents).
4. Court list by country + Custom (lists from official sources, not memory).
5. Bill / receipt / voucher from a matter, client side too.
6. "Next date awaited". 7. Purpose of hearing. 8. Deadline alerts (advocate enters the date; no limitation maths). 9. Order received → file + notify. 10. Case no. + CNR. 11. Fees line (billed / received / balance). 12. Hearing history PDF. 13. Clash warning.
14. Opt out of a case (member removes self); owner removes a member; key rotates; "You opted out on …".
### Batch 3 — NOT STARTED
- A68 PDFs with QR — WRITTEN 16 Dec, both platforms, not uploaded: Tasks → "Share task list (PDF with QR)" (all my tasks / group by group / person by person), one QR per task (`iteam://task/<id>`); Stock → "Requirements list (PDF with QR)" for the store shown (`iteam://item/build/<id>`); a QR at the top of the Stock, record-module (Procurement, Vendors, Legal…) and Finance reports that opens that module (`iteam://open/<module>`). A phone that does not hold the item shows "You are not a member". Android now accepts these links from the phone camera (it accepted only invite links). Shared pieces: iPhone `QRListPDF`, `PDFMaker.make(qr:)`; Android `QRListPdf`, `Reports.share(qr:)`.
  Limits: the list holds what the SENDER's phone holds; requirements are per store (not one list for a whole company); the report QR opens the module, not that one report; the QR is not on the Stock Pro audit trail, vouchers, salary or attendance PDFs; nothing was scanned on a real phone.
- A66 part 2: Settings → auto-download Photos / Documents / Videos (Wi-Fi only option), blurred preview until tapped; warn about 45 / 30-day file expiry.
- A53: same delivery guarantees for Attendance, Finance, CRM, Law, Society, Clinic, Tuition, Shop, Rent, Approvals, Meetings, company Tasks; owner phone re-publishes member lists.
- A54 leftover: CLOSED 16 Dec. Counter sale now asks "Whose money". Watch "Speak" expense was read again: it goes to Personal unless the company's name is spoken, and the reply names the company — it never used the open company.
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

### Batch 5 — older leftovers he approved 15 Dec 21:50 ("Do all this and then we upload") — items 1, 2, 3 (Gym only), 5 WRITTEN 15–16 Dec, not uploaded
WRITTEN, both platforms unless said:
- 1 Library: "Scan the book's barcode (ISBN)" in the book form → ISBN, then title / author / publisher / subject from Open Library, then Google Books (free, no key; only the ISBN leaves the phone; NOT tested against the live services — the sandbox cannot reach them). "Scan a book or shelf" on the Library home: a book's ISBN or QR label opens it, an unknown ISBN starts a new book, a shelf label lists that shelf. "QR labels for books / shelves (PDF)", A4, 3 × 7. Shared pieces: iPhone `CodeScanner`, `CodeScanSheet`, `QRLabels`; Android `codeScan()`, `QRLabels`.
- 2 Shop & Khata counter: Sale / Return; "Whose money" (Personal / company — this closes the Counter-sale part of A54); "Stock from" a store or site; scan an item (its iTeam QR sticker, or the printed barcode typed into the item's new "Barcode" box) or pick from stock; new "Selling price" on stock items; a sale writes an Issued stock entry per line, a return a Returned one; return = Finance "refundOut", category "Sales return"; credit note = khata payment line; "Day-end report" (bills, by mode, returns, net, cash in drawer) with PDF.
  Limits: a credit-note return does not change the original due sale in Finance; no hold bill, no reprint, no named taxes (one Tax %), no cashier-wise split; low stock does not raise a requirement by itself; drawer cash ignores money put in / taken out.
- 3 Gym → "Nutrition & Diet" on Android: food diary by meal, the iPhone's 190-food list (`FoodLibrary.kt` generated from the Swift file), own foods, servings, calories / protein / water goals, share as text. Private to the phone (kept in the app's store, 400 days). No supplements card, no AI tips, no photos, not shared with a trainer (same as iPhone: local only).
  Also WRITTEN 16 Dec: Android leave comments (owner and admins, the same "att:" thread as the iPhone, on the leave request in "Needs your approval").
  Android Roster PDF: already in the code (Roster top bar, with the week's punch photos, 13 Dec) — removed from the open list.
  NOT done from that line: Android changes-only backup, Business Tasks Pro, scan-a-bill.
- 5 Finance: Comments were already there (both). NEW: Trail on a money entry (connect the task, meeting, case or order it was for); a money entry can be a step in any trail ("fin:" key). Money (ledger) is NOT put inside a Finance entry — it would write the same money twice. Attendance and Society: comments exist on iPhone (leave, complaints); Trail there not built.
NOT STARTED: 4 (linked devices, sync health, cross-platform restore — design and limits first).
Original list:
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
- (Library ISBN scan + QR labels and the Shop & Khata counter were written 16 Dec — see batch 5.)
- Android: changes-only backup; Business Tasks Pro; AI assistant (scan a bill). (Gym nutrition and leave comments written 16 Dec; Roster PDF was already there.)
- Linked devices on one account; sync health screen; cross-platform restore (iPhone backup ↔ Android).
- Trail / Money / Comments inside Finance, Attendance and Society screens; automatic stock return on cancel.
- Poster / flyer maker with auto-posting (needs Meta APIs) — partly there (2 files mention it).
- Roster: compulsory-photo rule and visiting-faculty side (1 file mentions it — check).
Found in the code, so REMOVED from the open list: Android Finance Pro, Crush on Android, App lock (both), Private server screen (both), vault phone, Android society comments, task invitations in Approvals, Roster any-minute times.
The long Android-parity and notification audits of 2 Dec were not re-checked line by line; they are in the history.

## Shipped 21 Dec 2026

- Morning: events and trips as swipe cards with a display picture, event money and links on Android and PC. Android 1.0.546, Windows 1.0.124, iPhone build 200.
- Afternoon: Android themes, chat backgrounds and Home screen themes free for a person's first year (`Rewards.freeYear`); iPhone first Home screen theme free (`Store.ownsHome`); a Fluffy cat when there is no profile picture (`FluffyCats`, two cats on eight colours); iPhone event and trip cards are buttons opened by the screen (album froze when opened from a card inside the swipe view, not reproduced here). Android 1.0.550, Windows 1.0.127, iPhone build 201.
- Evening: iPhone build 202 — crash fix (116 messages that cannot be opened no longer redraw the chat list or get retried at every launch: `noteDropped` once per session, `lastFullRetry` kept, stuck messages only on a key or daily) and a company on events and trips (`InviteEvent.company`, trip `extra["company"]`; money defaults to that book) on all three apps. Android and PC with the company are on main, not uploaded.

## To do — attachments in a record's form do not open (reported 21 Dec 2026, iPhone)

- Seen in Law → a matter → Fees → Advance (3 photos): tapping a photo in the Edit form does nothing, and the "3 attachments" line on the fee row is not tappable either.
- Cause (read in the code, `BizViews.swift`): the Edit form lists attachments as plain labels with only swipe-to-delete; the fee row shows a plain "n attachments" label and the whole row opens the Edit form. The tappable list (`BizFilesList`, opens with `DocOpen.open`) is used only in the read-only view that clients and team members get, so the person who made the record cannot open their own attachments.
- Fix: in the Edit form make each attachment open on tap (and keep swipe-to-delete, plus a share button); on the row make "n attachments" open the files. This form is shared by every record-style module (Law, Travel, Rent, Khata…), so the fix covers all of them.
- Check the same on Android and the Windows PC and fix there if it is the same.

## 22 Dec 2026

Built (branch `dec22`): Stock requirements can be **partly delivered** on iPhone, Android and PC (`reqPartReceive`; the one stock entry of a requirement holds the running total, so nothing is counted twice and older apps stay consistent); **Deven's Web Network** card on the PC (Settings → Storage & backup); iPhone: the automatic backup does not start on Low Power Mode or when the phone is hot, messages go out before big record batches, no retry work when no waiting message can open.

### To do — the daily self-check floods devices (found in his reports of 22 Dec)

- His iPad log: one sync ran from 14:04 to past 14:46 while "web: healed 73 / 313 / 14 / 282 / 75 / 72 …" went out — about 1,500 attendance and finance records to other owners/admins in under an hour, and the same companies more than once. On the server one iPhone had 764 items (130 MB) waiting, and 4,421 quiet copies to senders' own devices were waiting in all.
- Not yet understood: why the compare does not settle (the same company heals again within the hour). Suspects: a device or app version that does not keep some record kinds, so its list never matches; several admins each answering; my own devices answering each other.
- Next: log per company and per person what differed and whether the other side kept it; send a company's gap to one person at a time; cap records per day; never to my own other devices (they have `mine-ask`).

### To do — iPhone backup uses far too much memory

- Reports: 21 automatic backup starts in a day, none finished; memory 578 MB to 2.6 GB while "backup running". iCloud shows 23.3 GB for iTeam Chat. The start is now skipped on Low Power Mode / heat, but the memory use itself is not found yet.

### Question open — salaries (HR) and Attendance / Finance

- Already there: HR → Salaries & salary day; a month's slip takes payable days from Attendance; "Mark paid" writes the salary into the company's Finance book ("Salary & wages"). He asked for salaries to be "connected to attendance and finance" — which part is missing is not clear yet (asked him).

## 23 Dec 2026 — less waiting

- Found: on iPhone every send is echoed to the sender's own other devices, and that included the self-check's catch-up copies. An iPad that sent 1,500 records to other admins also sent them to the same person's iPhone and PC. Now `echo: false` for those.
- Self-check: one owner/admin a day in turn, compare at most every 20 hours per person, at most 400 records a day per device (iPhone, Android, PC).
- iPhone: a message that could not be opened in 14 days is removed and its chat gets one line saying so.
- Server (tested, not deployed until he says so): a device unused for 14 days (was 60) no longer holds a person's collected items. `relay/idle_test.go`.
- Still to do from the list: attendance photos as files (smaller records); processing incoming piles off the screen thread; backup memory.
- 23 Dec, iCloud storage: iTeam showed 23.7 GB in his iCloud for a 2.5 GB backup. Cause: each backup run uploads parts under a new set name and old parts are removed only when a run finishes; interrupted runs left their parts for ever. `Backup.sweepLeftovers()` lists the Backup records once a day and removes parts of no set in use that are over a day old. Still to do: the database archive itself is 2.7 GB every time even in "changes only" (records carry photos) — it shrinks when photos move out of records.
- 23 Dec, built: iPhone record form — attachments open on tap and can be shared; "n attachments" on a row opens them. Punch photos kept under ~55 KB on iPhone and Android (were ~95–110 KB; a day with IN and OUT was ~190 KB). Done from the 21 Dec to-do above.
- Gap found, not built: Android and the PC do not list a record's own attachments (a fee's photos added on iPhone) in the record form; only order papers go to Documents there.
- Not done yet from "do everything": punch photos as separate files (protocol change on three platforms, needs older apps to keep working), incoming data off the screen thread.
- 23 Dec: server change deployed (unused device holds data 14 days). Android and PC now list a record's own attachments under its row (RecFiles / RecFilesPc), each opens on tap; adding attachments to a record there is still not built.

## 23 Dec 2026 — punch photos as files (option A, in two steps)

- Step 1 (this build, safe for everyone): all three apps can READ a punch photo that is a file (`photoInRef` / `photoOutRef`, an AttachmentRef as roster photos use), show it, fetch it in the background (iPhone: `PunchPhotos`, own folder; Android: Media cache in filesDir) and remove it by the company's "Keep punch photos" limit. Sending is behind the company setting `photoFiles` (Attendance → Punch rules → "Send punch photos as files"), off by default.
- Step 2 (after everyone has updated; enforce the minimum version first): the owner switches it on per company. Then a day's record is a few hundred bytes instead of ~110–190 KB.
- Known limits: an iPhone on an older build that re-saves a day (punch out, owner edit) drops the photo reference; the server keeps a file 45 days, so a device that never fetched a photo in that time cannot get it later (owner/admin iPhones fetch on arrival; Android fetches when the person's day list is opened); old records keep their inline photos until the keep-limit removes them; the Android and PC company screens have no switch yet (set it on iPhone).
- Backup: "Attachments" and "PunchPhotos" folders now count as media (uploaded once in "changes only" mode) instead of riding in the data archive every time.

## 23 Dec 2026 — task deadline, reasons and review (branch `deadline`, not released)

- His words: a task not completed before the deadline turns red and the owner is told to update or take action; completed after the deadline = no badge point, shown as such; the owner gets a Review button; the assignee(s) must give the cause; the owner acts on the cause.
- Built on all three: the due date is the deadline (label changed on iPhone). Missed → red card, labels "Give reason" / "Review deadline" / "No badge point". New event `taskLate` (kind `cause` with text, or kind `action` with action extended|accepted|rejected, note, newDue). Reasons and the decision are kept per task (`lateRaw` on iPhone, `late` on Android/PC), written into the chat and the task history.
- Points: within deadline 3, after deadline 0 (was 1), no deadline 1 — company leaderboard on iPhone and Android, Pro score on iPhone, today's score on iPhone.
- Notice a minute after the deadline: owner "review it", assignees "give the reason" (local notifications; the phone must have opened the app since the task was made).
- Extending the deadline is the only action that gives the point back (finished within the new deadline). A new deadline missed again asks for new reasons.
- Limits: older apps do not understand `taskLate` (they show nothing, lose nothing). Reasons are not part of the task re-send used when a phone gets its data back from others; they come back with a backup only. A task with no chat (personal) keeps its reasons on the own devices only.

## 24 Dec 2026 — Law: matter disposed of (branch `deadline`, not released)

- His words: "matter disposed off — means to close the matter. As there is no provision to close a case as of now." (It existed only as "Order passed — case closed" on a hearing and as the stage picker in the edit form.)
- Built on all three: a "Matter disposed of" button on the matter (owner or case team). Asks the date, how it ended (Allowed, Partly allowed, Dismissed, Decreed, Withdrawn, Settled / compromise, Disposed with directions, Transferred, Abated, Other) and a note. Stage becomes Disposed; extras "Disposed on" (yyyy-MM-dd), "Disposal", "Disposal note". Dates still ahead are marked Done with "Not needed — matter disposed of."
- A disposed matter shows a closed card with how and when, no "Next date awaited", and "Reopen the matter" (back to Pending, the earlier disposal is kept in the notes).

### Released 24 Dec 2026 (he said "Upload everywhere")
- iPhone build 208: internal testers + external group (Beta App Review pending). Android 1.0.577: website + Play closed-test draft. Windows 1.0.145.
- Carries the task deadline review, Law "Matter disposed of", and the receiving side of punch photos as files (build 207 / 1.0.573 had been internal only). The per-company switch stays off; minimum versions not raised.
- Not sent to the App Store (not asked).

## 24 Dec 2026 — Watch: sender's picture on notifications, and a chat-first watch app (pipeline, not built)

His words: "when a notification is sent or shown by Apple Watch or android watch it should show the display picture of the user not iTeam logo. Also when the app is opened it should show the chats and when clicked we should be able to chat from there like WhatsApp has. Check WhatsApp first and interface we have to create something similar not same."

What WhatsApp does (checked 24 Dec 2026, for reference only — ours must look like iTeam, not like WhatsApp):
- Apple Watch app (Nov 2025, watchOS 10+): opens on the chat list; read full messages and more history; write, dictate or send a voice message; emoji reactions; clear pictures and stickers; call notifications.
- Wear OS app (2023, Wear OS 3+): a separate app linked with a code; last chats with a preview line; start a chat, reply by text, voice message, emoji and quick replies; works without the phone nearby.

What iTeam has today:
- Apple Watch app exists (iTeamWatch): opens on a tile board (punch, approvals, today, chats…); Chats is one tile; the chat screen has quick replies. It gets its data from the iPhone (snapshot), not on its own.
- iPhone notification extension (iTeamNotify) already unlocks the preview ("Rahul: Draft is ready") but does not attach the sender's picture, so the watch shows the iTeam icon.
- Android: no Wear OS app; notifications are plain (no person/picture), so a paired watch shows the app icon.

To build:
1. Sender's picture on notifications
   - iPhone + Apple Watch: turn message notifications into "communication notifications" (sender name + display picture; group picture for groups; the fluffy cat when there is none). Needs Apple's Communication Notifications capability on the app id and the picture cached where the extension can read it (shared app group).
   - Android + Wear OS: message-style notifications with the sender as a person with their picture, grouped per chat, with a Reply action that works from the watch.
   - Limit to tell him: Apple decides the final layout; the small app badge on the picture cannot be removed.
2. Apple Watch opens on Chats
   - First screen = chat list: display picture, name, last line, time, unread count; pinned first. The tile board (punch, approvals, today) moves one swipe away so nothing is lost.
   - Chat screen: full messages, more history on scroll, pictures; reply by dictation, scribble/keyboard, quick replies, emoji reaction, voice note.
   - Own look: iTeam glass style and chat-box themes, not WhatsApp's green list.
   - Stays a companion of the iPhone (the phone holds the keys); say so honestly — no chatting when the phone is unreachable, unless a later phase gives the watch its own link to the relay.
3. Wear OS app (new, Android)
   - Same two screens. Phase 1 as a companion of the phone (data layer), so no second login or key hand-over. Needs a new Play listing form factor and testing on a real watch (emulator only in CI).
4. Order: notification pictures first (small, helps every watch at once), then Apple Watch chat-first screen, then Wear OS app.

## 24 Dec 2026 (evening) — Christmas and New Year Home theme; casual leave limit

- His words: Christmas and New Year theme free for everyone till 15 January, then the regular theme; on by default; energetic, following the time of day; at night Santa flying and throwing gifts; at New Year fireworks and the countdown; from 1 January a motivational message on a banner behind a plane.
- One drawing source: `tools/festive/scene.js`; `gen.py` writes `FestiveScene.swift` and `FestiveScene.kt` (shared by Android and the PC); `preview.js` draws it on this machine. Dates, countdown and the 15 daily messages: `Festive.swift` / `Festive.kt`. Ends by itself at the start of 16 January 2027 on each device's clock; the person's own Home theme was never touched and comes back.
- Shown behind the chat list on phones, behind the whole app on the PC. In front of the chats once per app start (taps go through): Santa at night until 30 December, the plane from 1 January. On 31 December at midnight: the last ten seconds and fireworks over the screen if the app is open.
- Off switch: iPhone Home screen theme; Android Settings → Appearance; PC Settings → Home screen themes (choosing any other theme also turns it off).
- Attendance: "Attendance to have limited casual leave to be fixed in rules and regulations." Company rule `casualPerYear` (days, January–December, nil = no limit) and `casualBlock` (more = not allowed; else unpaid). The person sees the days left when applying; owner/admin sees used/limit when deciding and can make an exception. Counted: paid leave whose type contains "casual". A leave is counted in the year it starts. Limit is off until the owner sets it.
- Limit of the rule: an older iPhone app that saves the company rules drops the new fields (known behaviour of new company fields).

### Released 24 Dec 2026, night (he said "upload everywhere")
- iPhone build 209 (internal; external group, beta review), Android 1.0.580 (website + Play closed-test draft), Windows 1.0.149: Christmas and New Year theme, casual leave limit. Not sent to the App Store.

## 25 Dec 2026 — Red counter for new minis and posts (pipeline, not built)

His words: "when a mini or a post is uploaded then it should show small mark as 1 or 2 and so on and when user opens and sees then the count disappears. Like notification counter in red on every app has."

Today:
- iPhone: the Views tab has a counter, but only when Views is in the bottom bar (his bar has Attendance, Tasks, Stock, so he never sees it). It counts everything since the last visit, so opening the screen clears all of it, seen or not. A mini only has a coloured ring; whether it was opened is kept per mini (`views.seen.<id>`). Posts have no such mark.
- Android and PC: no counter for minis or posts.

To build, on iPhone, Android and PC:
1. A red number on the ▶ button beside Chats / Rooms (always visible), on the Views tab when it is in the bar, and on the Views tile in Modules.
2. On each person in the minis row: a red number of their minis not opened yet, together with the coloured ring.
3. The number goes down one by one: a mini when it is opened, a post when it has been on screen for about a second. Not all at once by opening the page.
4. Never counted: own posts, deleted ones, minis past their 24 hours. More than 99 shows "99+".
5. Seen marks shared between a person's own devices, so a mini seen on the phone is not counted on the PC.
6. First start after the update: everything already there counts as seen, so nobody opens the app to a counter of hundreds.
- To ask him before building: should minis and posts also add to the number on the app's icon? Suggested: no, that number stays for messages and work.

## 25 Dec 2026 — Festive theme on a real iPhone (his screenshot, 22:57): fix needed
- The Scan button and the activity cards above the chat list have a nearly clear background (accent at 10%), so their text cannot be read over the houses and the tree. Give them the same solid card as the chat rows while a Home scene is shown. Check the other Home themes for the same thing.
