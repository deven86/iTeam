# iTeam for Windows — module by module (18 Dec 2026)

His ask (20:34): "graphs in modules, export to pdf, and other all parameters, and all other things module by module. get all details of each module and then add to the application."
Approved look: design canvas "iTeam for Windows — theme options" (artboard 4 "Full app"): themes Liquid Glass / Windows 11 / Midnight Glass, 7 colour schemes, 7 app backgrounds (behind the whole app), chat bubbles (Rounded / Soft tint / Classic tail), chat background (Clear / Dots / Grid / Glow).

Source of truth for each module = the Android app (same data and events, shared engine). Every PC screen must keep: dashboard tiles first, graphs, Export PDF (branded: company logo or iT logo, module name in its colour, QR that opens the module, "Page n", charts two per row, then lines), member-only access, change lines in the chat.

Legend: [x] on PC · [~] partly · [ ] not yet

## Status 18 Dec 21:15 (installer 1.0.x from this commit)
Built and checked in pictures (gradle shots, sample data): theme engine + Appearance; Chats (themed bubbles, chat backgrounds, task chips); Tasks (tiles, 7 filters, search, overview charts, detail with status/priority/edit/people/steps/follow-ups/comments/history/delete, new task with steps, Tasks report PDF); Attendance (company chips, tiles, own punch with the computer-punching rule, my month chart + calendar, approvals for leaves/visits/changes, today chart, present-per-day chart, today list, member month sheet with mark-a-day, kiosk PINs, kiosk, month report PDF); Finance (books, month arrows + month picker, tiles, 6-month chart (click a month), category pies, balance line, due & approval with approve/reject/mark paid, all entries with search/filter/running balance, entry editor with every field, receipt/voucher PDF, export PDF/CSV by period and type). Not yet: attachments in chats and finance, follow-up editing, salaries, holidays/rules editing, Finance Pro, loan calculator.

## Wave 1 (now)
### Chats  [~]
- [x] list, search, unread, open, send text, live sync, Recovery PIN, Android backup restore
- [ ] attachments (send/receive/open files, photos), voice notes (play), replies, reactions, edit/delete, forward, mentions
- [ ] groups: info, members, admins, tools the creator allows, task chips at the top
- [ ] new chat / new group, contacts, QR/invite
### Tasks  [~]
- [x] dashboard tiles, filters, detail, accept/decline, status, comments, delete, new task (chat, people, due)
- [ ] status Working on it / Waiting, priority, people add/remove, steps per person (checklist), follow-up reminders (times a day, days, whole group), repeat
- [ ] history (everything that happened), Open vs done pie, done-per-day line, "Tasks report" PDF
### Attendance  [~]
- [x] companies, own punch (when rules allow), today board, kiosk PINs, full-screen kiosk
- [ ] company screen: members (add / link to iTeam / remove / resign / hand over / send old data / admins), day by day, mark day (change → owner approval)
- [ ] leaves (request, approve paid/unpaid, swap cover), holidays, visits (request, approve), rules & settings (duty, grace, half day, weekly off, selfie/QR/location, distance), working hours (regular / visiting), salaries (pay, slips, mark paid, promotion review), archive
- [ ] monthly report PDF with charts (status pie, present per day bar, hours line)
### Finance  [ ]
- [ ] books (Personal + companies I run), month wheel, tiles (income / expenses / balance), 6-month chart, category pie
- [ ] entry: income/expense, amount, date, category (lists from Fin), what for, party, mode (Cash/UPI/Bank/Cheque/Card/RTGS/NEFT), reference, cheque no + bank, repeat, note; company money → owner approval
- [ ] due & waiting approval: approve / reject / mark paid (repeat makes the next one)
- [ ] all entries (bank-statement list, running balance, search, income/expense filter)
- [ ] export: period (this month / choose months / all data) × what (income / expenses / both) → PDF with charts + CSV
- [ ] receipts / payment vouchers PDF with QR; Finance Pro (cheques by status, savings goals, Tally XML, bank-statement CSV match), loan & EMI calculator
### Settings  [~]
- [x] data folder, restore from phone backup
- [ ] Appearance (theme, colour scheme, app background, bubbles, chat background), profile, privacy, sign out, languages

## Wave 2 (after he checks wave 1)
Stock / Stock Pro, Procurement (requirements), Builder (projects, units, sales, FSI, machines), CRM (leads), Meetings, Polls, Approvals, Law Pro / Legal (matters, hearings, documents), Grievances, HR, Roster, Salaries, Documents (case files), Company desk.

## Wave 3
Views/Posts/Status, Events, Travel, Safety, Bills & Renewals, Kids, Wallet, Albums, Care / Doctor / Pets, Gym / Fitness / Mind, Rooms / Nearby, Games, Rewards, Module Store, Owner panel, Private server & vault, Society, Shop & Khata, Rent, Tuition, Clinic, Survey, Home, Research, Library, Marketing, Lost & Found.

## Not possible on a PC (say so in the app)
FaceTime calls, Apple Health / steps, Nearby (Bluetooth), haptics, Watch, widgets, in-app purchases. Selfie punch needs a webcam; location on a PC is rough → Attendance on PC = kiosk.


## Status 18 Dec 2026 (late) — desktop only, Tasks + Attendance + basic Chat
- Fixed: chip rows wrap onto new lines (no sideways scrolling needed); dialogs are real titled windows sized to fit, buttons wrap.
- Chat: send files/photos (📎), picture previews, click to open (kept in data folder\Files), double-click to reply, Windows notifications from the tray.
- Tasks: Overdue/Due today/Upcoming/No date/Completed groups, reopen with reason, repeat, my reminder (PC notification), follow-up editor,
  everyone-must-finish + each-a-checklist, templates, links & files, expenses with budget request, reports (period, chat, by person, on time/late) PDF + CSV, Open chat.
- Attendance: Leaves (apply/record/approve), Holidays, Visits & changes, Reports & hours (register PDF, hours PDF, daily-log CSV, summary CSV),
  leaderboard, Members (add/edit/own duty/visiting/punch rules/remove), Rules & office QR, resign, owner sets punch times.
- PDFs: real tables (header repeats, colour cells). Attendance report = big totals + colour key + charts, plain per-person table, colour register (landscape).
- Not done: personal "notes to self" tasks (Android has no self chat to sync them); badges.

## Status 18 Dec 2026 (night) — Law + Roster, themes
- Law (Legal / Law Pro, same records): matters list (search, stage, company), dashboard (take action — no next date, next 7 days, charts),
  matter page (sheet, next date, date-passed → write outcome + next date, all record kinds, money + reminder, bill/receipt PDFs,
  share update to chats/copy/PDF, case team, documents in folders D-1…, hearing history PDF), cause list & diary + PDF, report PDF, court picker.
- Roster (same records): day timeline for the whole team, person day, week/month/year, add work (repeat, people, task link, holiday duty),
  accept/decline/done/give to someone, handover of charge, close day, ready-made days, copy last week, suggestions, vacant spots + allot, week PDF.
  Punch photos stay on the phone (no camera on PC).
- Themes, free on the PC: home screen themes behind the whole app (Wonders I & II, Incredible India, Festivals, Calm Corners, Living Nature,
  Mumbai skyline… shared painter from the phones) and chat box themes (Peacock, Monsoon, Diyas… or any home scene). Play-the-day preview.

## Status 19 Dec 2026 (overnight)
- Admissions → "Admissions & School" on iPhone, Android and PC (same keys): institution types (SSC/CBSE/ICSE, international, junior college 11–12,
  engineering + branches + custom, polytechnic, law 3/5 yr, B.Pharm, D.Pharm, other), 31-field student file (standard/year, division, roll, GR, govt ID,
  board/university, affiliated, examining body, DOB, parents, emergency contact, special notes…), stages Enquiry → Registered → … → Studying → Passed out / TC.
  Kinds: follow-ups, tests, documents, fees (heads), payments (settle oldest fees; into the school's Finance "Fees received"), attendance, homework,
  marks (+out of, grade), results (Passed / Promoted / Promoted with KT / Failed / Detained / Passed out → moves to next standard/year automatically;
  KT subjects become KT records), KT/backlog, teacher's notes (staff-only never reach the parent), notices, parent meetings, grievances, feedback.
  Mark sheet + fee statement PDFs on all three. PC also: whole-class attendance, notice, homework, fees, results & promotion; register/admit buttons.
- PC Modules hub: every record module (19), Sales & enquiries (CRM pipeline; enquiry → admission), Meetings/Polls/Approvals, Construction,
  Society & apartments, Gym & Training.
- PC also: Events (invite, RSVP, edit/cancel), Views & posts (text posts/statuses, reactions, comments), iLife Care (people & pets, medicines, today's doses), Doctor Rx (send; patient accepts → Care).
- PC also: Survey (own questions, results with bars, PDF/CSV) and Family Safety Check In (no GPS on PC).
- Not on PC yet: Games, Rooms, Wallet, Mind, photo/video posting.
- 19 Dec: relay deployed (accepts windows devices + hold-for-new-people change).
