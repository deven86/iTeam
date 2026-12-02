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
