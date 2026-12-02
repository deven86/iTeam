# iTeam pipeline (next updates)

## Next update
- **Group task "everyone finishes" mode doesn't complete the task** (screen recording, 2 Dec 2026).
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
