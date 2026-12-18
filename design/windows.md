# iTeam for Windows — plan (started 18 Dec 2026)

His words (18 Dec 16:25): "We will start with windows app an exe file which I send to employee they load it to there pc and work on it rather then a phone, also that can act as kiosk, both login option Apple And gmail … before building start make a list of All feature and things ios has, then start developing windows step by step … windows app can act as a vault, server. And store more data compared to hand device."

## How it is built
- Folder `desktop/`: Kotlin + Compose for Desktop (the same language and UI kit as the Android app), so Store, Sync, encryption and module logic are shared with Android, not rewritten.
- Built only on GitHub (`windows-exe.yml`, a Windows machine): this workspace cannot reach the Kotlin download sites, and an .exe installer can only be made on Windows. Needs the repo PUBLIC, like every other build.
- Output: `iTeam-Windows-1.0.<n>.exe`, an installer (no admin password needed, Start-menu and desktop shortcut). Data lives in `%APPDATA%\iTeam`.
- Not code-signed yet: Windows shows "Windows protected your PC" → More info → Run anyway. A signing certificate (yearly cost) removes that.
- Look: the Prism Glass look is drawn by iTeam itself (colour pools + frosted cards), same on Windows 10 and 11. Windows 11's own see-through window material (Mica / Acrylic) can be added behind it once a build runs on a real PC.

## Sign-in on a PC (what it needs)
- Google: the PC opens the browser on a small sign-in page, Google returns to the app. Uses the Google client the Android app already uses, so the server accepts it. Needs him: add the page's address as an allowed origin in Google Cloud console (one field). Needs: a page on iteamchat.in (publishing), and the server to accept "windows" as a device (written in relay/api.go, NOT deployed).
- Security key: an Android user's key reaches the PC with the Recovery PIN that already exists (KeyBox). The PC then is the same person, same chats.
- Apple: needs him to make a "Services ID" in the Apple Developer account (sign-in on the web), its ID added to the server, AND the iPhone app must get a Recovery PIN too: today an iPhone's key lives only in iCloud Keychain, which Windows cannot read. Until then an iPhone user cannot open their chats on a PC.
- A PC gets no push alerts from the server: it collects while iTeam is open (tray icon later).

## Everything the iPhone app has (the checklist for Windows)
Marked: [ ] not started. Source: FEATURES.md (SwiftUI areas) + what was added since.

Core
- [ ] Sign-in (Google / Apple), Recovery PIN, move account, delete account
- [ ] Chats: direct, groups (owner/admins, key rotation, tools chosen by creator), broadcast, self chat
- [ ] Messages: text, replies, reactions, edit/delete, @mentions, links, view-once, disappearing, Magic moment (send later), forward
- [ ] Attachments: photos, files, voice notes, camera (webcam), documents; download and keep
- [ ] Contacts: QR / invite link / paste, requests, recommend, block
- [ ] Presence: online dot, last seen; Relax (messages paused)
- [ ] Activity feed, sync status, "Get everything from my other device"
- [ ] Notifications (Windows toasts), tray icon, start with Windows
- [ ] Search
- [ ] Settings: profile, appearance (3 looks, bubble colours, wallpaper), privacy, locked chats, languages (English / Hindi / Marathi), business card
- [ ] Backup and restore (file, server vault), manage storage
- [ ] Scan any iTeam QR (webcam) / open iteam:// links
- [ ] PDF export with logo, charts and QR; share / print

Core modules
- [ ] Tasks and Business Tasks (acceptance, repeat, follow-ups, dashboards, task chips in chat)
- [ ] Meetings, Polls, Approvals (inbox, quick approve)
- [ ] Attendance (companies, members, punch with selfie + location, QR, kiosk, leaves, holidays, visits, reports, salary, roster, HR)
- [ ] Finance (income / expense, month wheel, all entries, export PDF/CSV/Tally, vouchers, receipts)
- [ ] Documents (case file folders, index PDF)
- [ ] Views / Posts / Status, Events, Travel, Safety (SOS, check-in), Bills & Renewals, Kids, Wallet, Albums
- [ ] iLife Care, Doctor & Patient, Pets; Fitness, Gym, Mind (meditation audio)
- [ ] Rooms (public rooms, private messages, reveal), Nearby
- [ ] Games (XO and others), Rewards / themes, Moments

Professional modules
- [ ] Finance Pro (cheques, recurring, bank statement, approvals, savings)
- [ ] Law Pro (matters, hearings, swipes, courts, documents) and Legal
- [ ] Stock / Stock Pro (items, QR stickers, in/out, transfers, requirements → procurement)
- [ ] Builder (projects, units, sales, FSI, stock, machines)
- [ ] CRM, Society (with gate kiosk), Procurement, Vendors, Admissions
- [ ] Shop & Khata, Rent, Tuition, Clinic, Survey, Home, Research, Library, Marketing, Lost & Found, Grievances (with transfer), Pet Care
- [ ] Module Store (add / remove), Company switcher, Dashboard, Company desk

Owner / admin
- [ ] Owner panel (stats, ban, complaints, module requests), Private server & vault

Not possible or different on a PC
- Selfie punch needs a webcam; location on a PC is rough (no GPS) → Attendance on PC is best as a KIOSK (staff scan their QR / show their code at the door PC).
- No FaceTime calls; no Apple Health / step data; no Nearby (Bluetooth); haptics; Apple Watch; widgets; in-app purchases (StoreKit).
- Biometric lock: Windows Hello (later).

## PC-only strengths (his asks)
- Kiosk: the PC at the gate / reception runs Attendance or Society kiosk full-screen.
- Vault PC: an always-on PC signed in as an admin keeps every company record and file (hard disk is far bigger than a phone), answers "old data" requests from new members, and makes the daily backup. This is the existing "Vault phone" idea on a PC.
- Server: running the relay itself on a company's own Windows PC is a separate, later item (the relay is a Linux program today; it needs a fixed address reachable from the internet).

## Steps
Status 18 Dec 18:50: 1.0.13 — rail (Chats, Tasks, Attendance, Settings); Tasks (stat tiles, filters, detail, accept/decline, status, comments, new task with chat + people + due); Attendance (company chips, stat tiles, own punch when the company's rules allow it from a PC, today's board, set kiosk PINs, full-screen kiosk with exit PIN, kept across restarts). Android backup restore on the PC. NOT tried on a real PC yet: he tests after these two modules.
Status 18 Dec 17:20: 1.0.8 built (installer folder choice, data drive choice, icon, shared engine = Android Store/Sync/Relay/crypto compiled for the PC, Google sign-in via iteamchat.in/pc-signin.html → 127.0.0.1, Recovery PIN, chat list + text chat, live sync while open). Signs in as an "android" device until the relay deploy. Blocked on him: add https://iteamchat.in as an Authorized JavaScript origin of the web OAuth client 603856666333-7inq… in Google Cloud console. Debt: Trail/LegalMoney/ProcureBridge/Salary/StockPro logic still lives in Android screen files; the PC skips their side effects (desktop/…/PcStandIns.kt).
1. DONE in code 18 Dec (not compiled yet): installer + glass window + "This PC" card. Proves the .exe installs and opens on his PC.
2. Shared core: Store, encryption, relay client compile for desktop (Android-only parts get PC versions: key store via Windows DPAPI, files in %APPDATA%).
3. Google sign-in + Recovery PIN → chat list + direct and group chat (text first), collects while open.
4. Attachments, notifications, tray, tasks, company switcher.
5. Attendance + kiosk mode; Finance; documents and PDF.
6. Vault PC (keeps everything, serves old data, daily backup).
7. Remaining modules in the order he picks; Apple sign-in once the Services ID and the iPhone Recovery PIN exist.
