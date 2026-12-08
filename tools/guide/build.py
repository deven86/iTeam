# iTeam user guide: HTML with drawn phone screens -> PDF (Chrome headless).
import html
E = html.escape

def phone(title, body, tab=""):
    tabs = ["Chats", "Tasks", "Modules", "Settings"]
    bar = "".join(f'<span class="{"on" if t == tab else ""}">{t}</span>' for t in tabs)
    return f'<div class="phone"><div class="notch"></div><div class="ptitle">{E(title)}</div><div class="pbody">{body}</div><div class="pbar">{bar}</div></div>'
def sec(t): return f'<div class="psec">{E(t)}</div>'
def row(a, b="", right="", color=""):
    return f'<div class="prow"><div><div class="pa">{E(a)}</div>' + (f'<div class="pb">{E(b)}</div>' if b else "") + '</div>' + (f'<div class="pr {color}">{E(right)}</div>' if right else "") + '</div>'
def tiles(*t): return '<div class="tiles">' + "".join(f'<div class="tile"><b class="{c}">{E(v)}</b><span>{E(l)}</span></div>' for v, l, c in t) + '</div>'
def btn(t, kind=""): return f'<div class="pbtn {kind}">{E(t)}</div>'
def chips(items, on=0): return '<div class="chips">' + "".join(f'<span class="{"on" if i == on else ""}">{E(c)}</span>' for i, c in enumerate(items)) + '</div>'
def note(t, c=""): return f'<div class="pnote {c}">{E(t)}</div>'
def trail(nodes, here=1):
    out = []
    for i, (k, n) in enumerate(nodes):
        if i: out.append('<i class="tl"></i>')
        out.append(f'<div class="tn {"here" if i == here else ""}"><em></em><small>{E(k)}</small><span>{E(n)}</span></div>')
    return '<div class="trail">' + "".join(out) + '</div>'
def steps(*s): return "<ol>" + "".join(f"<li>{x}</li>" for x in s) + "</ol>"
def bullets(*s): return "<ul>" + "".join(f"<li>{x}</li>" for x in s) + "</ul>"
def flow(*boxes):
    out = []
    for i, (t, s) in enumerate(boxes):
        if i: out.append('<div class="arrow">&#9654;</div>')
        out.append(f'<div class="fbox"><b>{E(t)}</b><span>{E(s)}</span></div>')
    return '<div class="flow">' + "".join(out) + '</div>'
def tip(t): return f'<div class="tip"><b>Good to know</b> {t}</div>'
def page(num, title, lead, text, screens, extra=""):
    return f'''<section class="page"><div class="head"><span class="num">{num}</span><h1>{E(title)}</h1></div>
<p class="lead">{lead}</p><div class="cols"><div class="text">{text}</div><div class="screens">{screens}</div></div>{extra}
<div class="foot">iTeam Chat · User guide · screens are drawn illustrations of the app, with sample names</div></section>'''

P = []
# ---- cover
P.append('''<section class="page cover"><div class="logo">iT</div><h1>iTeam Chat</h1><h2>User guide</h2>
<p>How your team works in iTeam: tasks, meetings, the Trail that connects them, money, stock and requirements, procurement, vendors, accounts, HR and your portfolio, attendance, the roster, legal matters and themes.</p>
<div class="covergrid"><span>Tasks</span><span>Meetings</span><span>Trail</span><span>Money</span><span>Stock</span><span>Procurement</span><span>Vendors</span><span>Accounts</span><span>HR &amp; Portfolio</span><span>Roster</span><span>Attendance</span><span>Legal</span><span>Themes</span></div>
<p class="small">For iPhone and Android · December 2026 · The screens in this guide are drawn illustrations with sample names, not photographs of a phone. Small details can look different on your phone.</p></section>''')

# ---- 1 how the app is laid out
P.append(page(1, "How iTeam is laid out", "Everything starts from a chat. A task, a stock store, a legal matter or a meeting always lives in one chat, and the people in that chat are the people who see it.",
 "<h3>The bottom bar</h3>" + bullets("<b>Chats</b> — your people and groups. At the top: Chats, Rooms and the play button for Views.", "<b>Two modules you pin</b> — for example Tasks and Attendance.", "<b>Modules</b> — every other module as a tile. The module fills the screen; tap <b>‹ All modules</b> at the bottom to come back.", "<b>Settings</b> — your profile, companies and roles, My portfolio, My kiosk PIN, appearance.")
 + "<h3>Three ideas to remember</h3>" + bullets("<b>A chat is the team.</b> Share something in a chat and everyone in it sees it; nobody outside does.", "<b>Every change is written down.</b> When someone changes a task, a requirement or a record, a line appears in that chat with their name.", "<b>A company ties people together.</b> People are added to a company once (in Attendance) and are then given roles such as Procurement officer or Accounts officer.")
 + tip("Messages and files are end-to-end encrypted. Only the people in the chat can read them."),
 phone("Chats", chips(["Chats", "Rooms", "▶"]) + chips(["All", "Unread", "Personal", "Groups"]) + row("Asha Kulkarni", "Marked it done — “Site visit”", "7:32 PM") + row("Stores team", "Rahul raised REQ-014 Cement", "5:32 PM") + row("Rahul Shah · Raju", "Yes sir", "2:26 PM") + row("Office admins", "Leave approved (4 Dec)", "Yesterday"), "Chats")
 + phone("Modules", '<div class="grid"><span>Tasks</span><span>Meetings</span><span>Attendance</span><span>Stock</span><span>Procurement</span><span>Vendors</span><span>HR</span><span>Legal</span><span>Finance</span></div>' + note("Tap a tile to open the module. Pin your two favourites to the bottom bar in Settings."), "Modules")))

# ---- 2 company & roles
P.append(page(2, "Your company and your role", "A company is created once and then used by every module. What you can do in Stock, Procurement, Accounts or HR depends on the role you are given in that company.",
 "<h3>Joining a company</h3>" + steps("The company adds you. You get an invitation in <b>Attendance</b>.", "Open <b>Terms you accept by joining</b> and read them.", "Tap <b>Accept terms &amp; join</b> (or Decline).", "If the company later changes its terms you are asked to accept again, in Attendance and in Settings → My portfolio.")
 + "<h3>Roles</h3><table><tr><th>Role</th><th>What it lets you do</th></tr><tr><td>Procurement officer</td><td>Approve a stock requirement</td></tr><tr><td>Vendor &amp; supply manager</td><td>Arrange the vendor; confirm delivery</td></tr><tr><td>Accounts officer</td><td>Pay; confirm money entries</td></tr><tr><td>Stockist</td><td>Check goods and add them to stock</td></tr><tr><td>HR officer (must be an admin)</td><td>See people's files, issue warnings, ask for documents</td></tr><tr><td>Grievance / complaint officer</td><td>Receive complaints and disciplinary cases</td></tr></table>"
 + tip("A role is offered to you as an invitation. It starts working only after you accept it."),
 phone("Attendance", sec("Invitation") + row("Sunrise Traders added you", "You'll punch in here, apply for leave and see your own record.") + note("Terms you accept by joining (9 points) ▾") + btn("Accept terms & join", "main") + btn("Decline"), "")
 + phone("Company · Roles", sec("People & roles") + row("Meera Joshi", "Procurement officer", "Accepted", "green") + row("Imran Khan", "Vendor & supply manager", "Accepted", "green") + row("Kavita Rao", "Accounts officer", "Waiting", "orange") + row("Sunil Patil", "Stockist", "Accepted", "green") + row("Priya Nair", "HR officer", "Accepted", "green"), "")))

# ---- 3 tasks
P.append(page(3, "Tasks", "A task belongs to a chat. Give it to a person and it starts when they accept it. Everything that happens to it is kept in its History.",
 "<h3>Create and assign</h3>" + steps("In a chat tap <b>+</b> → <b>Task</b>, or open Tasks and tap <b>+</b>.", "Write the title, pick the due date and priority, add steps (a checklist) if you want.", "Choose who it is for. A task for one person is sent as a request: they tap <b>Accept</b> or <b>Decline</b> with a reason.", "Move it with the three buttons: <b>To do · In progress · Done</b>.")
 + "<h3>Inside a task</h3>" + bullets("<b>Steps</b> — tick them as you go; each tick is logged.", "<b>Comments and files</b> — everyone in the chat sees them.", "<b>Schedule meeting</b> — creates a meeting for this task.", "<b>History</b> — every change with who and when: created, accepted, status, dates, steps, comments, files, money, trail links.", "<b>Trail and Money</b> — see the next pages.")
 + tip("Only the creator can delete a task. A deleted task stays visible as “Deleted by …”. History starts from the December 2026 version; older changes are in the chat."),
 phone("Task", row("File the reply in the college matter", "Created by You · 3 Dec") + chips(["7 Dec", "Urgent", "Asha", "1/3", "1 comment"], 1) + btn("Schedule meeting") + sec("Status") + chips(["To do", "In progress", "Done"], 1) + btn("History — everything that happened") + sec("Steps") + row("☑ Collect papers") + row("☐ Draft reply") + row("☐ File in court"), "Tasks")
 + phone("History", sec("12 changes") + row("Asha ticked “Collect papers”", "5 Dec, 4:10 PM") + row("You changed the due date to 7 Dec", "5 Dec, 11:02 AM") + row("Asha moved it to In progress", "4 Dec, 6:20 PM") + row("Asha accepted the task", "3 Dec, 1:31 PM") + row("You created the task for Asha", "3 Dec, 1:20 PM"), "Tasks")))

# ---- 4 meetings
P.append(page(4, "Meetings", "Plan a meeting in a chat, keep what was decided, and turn decisions into tasks so nothing is left as talk.",
 "<h3>Plan one</h3>" + steps("Open <b>Meetings</b> and tap <b>+</b>, or tap <b>Schedule meeting</b> inside a task.", "Choose the chat (the people), date and time, and write the agenda.", "Everyone in the chat is told and gets a reminder.")
 + "<h3>After the meeting</h3>" + bullets("Write the notes or minutes in the meeting.", "For each decision, create a task from the meeting so it has an owner and a date.", "The <b>Trail</b> on the meeting shows what it led to: the task, and later the record or matter.")
 + tip("A meeting, the task it started and the matter it became can be joined in one line. That is the Trail, on the next page."),
 phone("Meeting", row("Review with advocate", "Sat 6 Dec · 11:00 AM · Legal team") + sec("Trail") + trail([("Meeting", "Review with advocate"), ("Task", "File the reply"), ("Record", "College matter")], 0) + sec("Agenda") + row("1. Status of the reply") + row("2. Documents still needed") + sec("Notes") + row("Reply to be filed by 7 Dec. Asha to collect papers."), "")))

# ---- 5 trail
P.append(page(5, "The Trail: connect a meeting, a task and a record", "Work rarely stays in one place. A meeting starts a task, the task becomes a legal matter, the matter needs a purchase. The Trail joins them so anyone can follow the whole story.",
 "<h3>Connect two things</h3>" + steps("Open the task, meeting, record, requirement, lead or gym member.", "In <b>Trail</b> tap <b>Connect to a meeting, task, record…</b>", "Choose whether the other item comes <b>before</b> or <b>after</b> this one, then pick it from Tasks, Meetings, Records, Stock or Builder.", "Tap any step in the line to open it.")
 + "<h3>Wrong order?</h3>" + bullets("iPhone: press and hold a step and <b>drag it left or right</b>.", "Both phones: press and hold → <b>Move left (earlier)</b>, <b>Move right (later)</b> or <b>Remove from this trail</b>.", "A trail with branches cannot be re-ordered; it shows an outline of the branches instead.")
 + "<h3>Create the next step</h3>" + bullets("<b>Create a task from this</b> makes a task in the same chat and connects it as the next step.")
 + tip("If you cannot open a step it shows as “Private step”: it lives in a chat you are not part of."),
 phone("Task", sec("Trail") + trail([("Meeting", "Review with advocate"), ("Task", "File the reply"), ("Record", "College matter")], 1) + note("Wrong order? Press and hold a step, then drag it left or right.") + row("Full story (2 links)", "", "›") + btn("Connect to a meeting, task, record…") + btn("Create a task from this"), "Tasks"),
 flow(("Meeting", "Review with advocate"), ("Task", "File the reply"), ("Legal matter", "College matter"), ("Requirement", "REQ-014 Stamp paper"))))

# ---- 6 money
P.append(page(6, "Money on any record, and what Accounts does", "Advances, payments and refunds can be noted on a task, a record, a requirement or a lead. Nothing is counted until Accounts confirms it, so the books stay with the person responsible for them.",
 "<h3>Enter money</h3>" + steps("Open the record and go to <b>Money</b>.", "Tap <b>Advance, payment, refund or cancellation</b>.", "Pick the kind: Advance paid, Payment made, Refund received back, Advance received, Payment received, Refund paid back, Cancellation charge, or Kept as credit.", "Enter the amount, how it was paid and a reference. Save.")
 + "<h3>What happens next</h3>" + flow(("Claimed", "you entered it"), ("Owner approved", "only for refunds above the company limit"), ("Confirmed", "by Accounts; now it counts"))
 + bullets("The Accounts officer opens the entry and taps <b>Confirm</b> or <b>Reject</b>.", "A confirmed entry is also written into <b>Finance</b> for the company.", "A refund works both ways: you can pay one back, or receive one back (for example when an advocate returns an advance).")
 + tip("If a record is cancelled while money is still on one side, a red warning asks for a refund, a cancellation charge or a credit entry."),
 phone("Money", tiles(("₹25,000", "Paid out", ""), ("₹5,000", "Received", ""), ("1", "Waiting", "orange")) + row("Advance paid", "₹25,000 · Bank · by Asha", "Confirmed", "green") + row("Refund received back", "₹5,000 · UPI · by Asha", "Claimed", "orange") + note("1 waiting for Accounts — not counted yet", "orange") + btn("Advance, payment, refund or cancellation"), "")
 + phone("Confirm entry", row("Refund received back", "₹5,000 · UPI ref 4471") + row("Entered by", "Asha Kulkarni · 5 Dec") + row("On", "Task: File the reply") + btn("Confirm", "main") + btn("Reject"), "")))

# ---- 7 stock
P.append(page(7, "Stock: stores, items and never running out", "A store is a place that holds items. Its team receives and issues stock; the app warns early enough to re-order.",
 "<h3>Set up</h3>" + steps("Open <b>Stock</b>, create a store and choose its <b>Company</b>.", "In the store's <b>Edit</b> screen switch on the people of the <b>Store team</b>. They get the store and its group chat.", "Add items. For each item you can set unit, re-order level, <b>Always in stock</b>, <b>delivery time</b>, usual order quantity and <b>expiry date</b>.")
 + "<h3>Daily use</h3>" + bullets("<b>Receive</b> when goods come in and <b>Issue</b> when they go out. The balance updates and the change is logged in the store chat.", "Print QR stickers for items and scan them to receive or issue.")
 + "<h3>Finishing or finished</h3>" + bullets("An item appears here when days left ≤ delivery time + 2 days, when it is below the re-order level, or within 15 days of expiry.", "<b>Raise requirement</b> opens a ready form for it.", "<b>Remind tomorrow</b> hides it for a day; <b>Not needed</b> for 30 days (on your phone).", "Ignored for 24 hours: a red line appears with <b>Tell the team now</b>, which posts a loud message in the store chat.")
 + tip("People appear in the Store team list only if they are already in your iTeam contacts."),
 phone("Stock", chips(["Main store", "Site 2"]) + tiles(("48", "Items", ""), ("3", "Finishing", "orange"), ("2", "Open requests", "")) + sec("Finishing or finished") + row("Cement (bags)", "4 days left · delivery takes 3 days", "12", "orange") + btn("Raise requirement", "main") + chips(["Remind tomorrow", "Not needed"], 9) + row("Paint thinner", "Expires in 6 days", "5", "orange") + sec("All items") + row("Steel rods 12mm", "Rack B", "240"), "")))

# ---- 8 requirement flow
P.append(page(8, "A stock requirement, from request to shelf", "Anyone in the store team can ask for an item. The request then passes through five people, one step each, and every step is recorded with a name and time.",
 flow(("1 Raised", "store team"), ("2 Procurement", "approves"), ("3 Vendor & supply", "arranges vendor"))
 + flow(("4 Accounts", "pays"), ("5 Delivery", "confirms"), ("6 Check & add", "stockist"))
 + "<h3>Raise it</h3>" + steps("In Stock tap <b>Raise requirement</b> (or the button on a finishing item).", "Pick the item, quantity and unit, or tap <b>Fill by voice</b> and say it.", "Tap <b>Raise</b>. The requirement gets a number such as REQ-014.")
 + "<h3>Each step</h3>" + bullets("The person with the role for that step sees it in their inbox and taps <b>Approve / Done</b>; they can also be reminded with <b>Follow up</b>.", "Each completed step gives that person <b>1 badge point</b>.", "The requirement page shows the tracker, Trail, Money and Comments.", "It can be cancelled before stock is added; if money was already paid a warning asks for the refund entry.")
 + tip("If no one holds a role, the company's admins or owner can do that step."),
 phone("REQ-014 Cement", row("50 bags · Main store", "Raised by Sunil · 5 Dec") + sec("Tracker") + row("✓ Procurement", "Meera · 5 Dec 10:12 · +1 pt", "", "") + row("✓ Vendor & supply", "Imran · 5 Dec 11:40 · +1 pt") + row("● Accounts", "Waiting for Kavita", "Now", "orange") + row("○ Delivery") + row("○ Check & add to stock") + btn("Follow up") + sec("Comments") + row("Use the same vendor as last month", "Meera · 5 Dec"), "")))

# ---- 9 procurement & vendors
P.append(page(9, "Procurement and Vendors", "Two modules for the people who buy. Both are kept per company, so pick the company at the top first.",
 "<h3>Procurement</h3>" + bullets("<b>Stock requirements to approve</b> — your inbox. Open one and approve it, or approve with one tap from the list.", "Keep your purchases as records: what was ordered, from whom, amount, status.", "Each record has Documents (quotations, bills), Trail, Money and Comments.")
 + "<h3>Vendors</h3>" + bullets("One record per vendor with phone, what they supply and their entries.", "<b>Stock requirements: vendor &amp; delivery</b> — requirements waiting for you to arrange the vendor or confirm delivery.", "Money paid to the vendor is entered in Money and confirmed by Accounts.")
 + "<h3>Company selection</h3>" + steps("Tap the company name at the top and choose <b>Personal</b> or a company.", "New records are saved under that company; lists, totals and the report show only that company.", "Older records sit under Personal. Move one: press and hold the row (iPhone) or tap the building icon (Android) → <b>Move to company</b>.")
 + tip("The company you choose is shared with CRM and HR, so you change it once."),
 phone("Procurement", chips(["Personal", "Sunrise Traders", "VJ Builders"], 1) + sec("Stock requirements to approve") + row("REQ-015 Tiles 200 box", "Site 2 · raised by Sunil", "Approve", "green") + row("REQ-016 Wire 4 coils", "Main store", "Approve", "green") + tiles(("12", "Purchases", ""), ("₹4.2L", "This month", ""), ("3", "Pending", "orange")) + row("Cement — Shree Cements", "₹1,45,000 · Ordered", "›"), "")
 + phone("Vendors", chips(["Personal", "Sunrise Traders"], 1) + sec("Vendor & delivery") + row("REQ-014 Cement", "Arrange vendor", "Now", "orange") + sec("Vendors") + row("Shree Cements", "Cement, sand · 98xxxxxx10", "₹2.1L") + row("Om Electricals", "Wire, switches", "₹38,000"), "")))

# ---- 10 HR
P.append(page(10, "HR: every person's file in one place", "For the owner and admins of a company. Open HR from Modules to see each person with warnings, documents and work together.",
 "<h3>The list</h3>" + bullets("Three numbers at the top: people, warnings in force, overdue documents.", "Each row shows warnings, overdue or requested documents, and whether the person has accepted the current terms.", "<b>Company terms</b> — write your own rules; publishing a new version asks everyone to accept again (owner only).")
 + "<h3>Inside a person's file</h3>" + bullets("<b>Work</b> — attendance this month, badge points, requirements raised, tasks working on.", "<b>Warnings, memos &amp; action</b> — the ladder is warning → memo → disciplinary action. Disciplinary action also files a case for the grievance officer.", "<b>Revoke</b> keeps it on record as revoked; <b>Delete</b> removes it. Only HR can do either.", "<b>Suggestions</b> — a friendly note about behaviour; not a warning.", "<b>Documents HR asked for</b> — ask with a time limit. After the date it turns red; tap <b>Send reminder</b> or <b>Issue warning</b>.", "<b>Certificates, biodata &amp; reports</b> — added by the person, or by HR for company records.")
 + tip("HR sees only what belongs to its own company. The person can see their own warnings."),
 phone("HR", chips(["Sunrise Traders"]) + tiles(("14", "People", ""), ("2", "Warnings", "orange"), ("1", "Overdue", "red")) + sec("People in Sunrise Traders") + row("Asha Kulkarni", "Office assistant") + row("Imran Khan", "Supply manager · ⚠ 1") + row("Sunil Patil", "Stockist · 1 overdue", "", "red") + row("Kavita Rao", "Accounts · Terms pending") + row("Company terms (version 2)", "", "›") + row("My portfolio", "", "›"), "")
 + phone("Sunil Patil", note("Terms accepted on 2 Dec", "green") + sec("Work") + row("Attendance this month", "4 present · 0 late · 0 absent") + row("Badge points", "", "7") + sec("Warnings, memos & action") + row("Warning — Late three days", "By Priya · 3 Dec") + btn("Issue a memo") + sec("Documents HR asked for") + row("Health certificate", "Due 1 Dec", "OVERDUE", "red") + chips(["Send reminder", "Issue warning"], 9), "")))

# ---- 11 portfolio
P.append(page(11, "My portfolio", "Your own file, one part for each company you work with. Open it from Settings → My portfolio.",
 "<h3>What you see</h3>" + bullets("<b>Terms</b> — read them again any time; accept a new version when asked.", "<b>My file</b> — your warnings, memos and suggestions, with who issued them and when.", "<b>Documents HR asked for</b> — tap <b>Upload now</b>, attach the file or take a photo, and save. The request turns to Uploaded.", "<b>Certificates, biodata &amp; reports</b> — add your own: certificates, biodata and resume, health reports, achievements.")
 + "<h3>Who can see it</h3>" + bullets("Only you, and the owner and HR of that company.", "Each company sees only its own part.", "Warnings that are not revoked are summarised for the HR of a company you join later. This is one of the terms you accept when you join.")
 + tip("Files can be attached from an iPhone. On Android you can add the details of a document; attaching the file is coming."),
 phone("My portfolio", sec("Sunrise Traders") + note("Terms accepted — read again", "green") + row("My file", "1 warning in force · 1 document to upload · 1 OVERDUE", "›", "red") + sec("VJ Builders") + note("Read and accept the terms (version 3)", "orange") + row("My file", "0 warnings in force · 0 documents to upload", "›"), "Settings")
 + phone("Upload", row("Title", "Health certificate") + chips(["Certificates", "Health reports", "Biodata"], 1) + sec("File") + row("health-cert.pdf") + btn("Add document or photo") + btn("Take a photo") + note("Files stay on iCloud for 45 days. Each phone keeps its own copy once opened."), "")))

# ---- 12 attendance & kiosk
P.append(page(12, "Attendance, leave and the kiosk", "Punch in and out from your phone or at the company kiosk. Leave, grievances and feedback go through the same place.",
 "<h3>Attendance</h3>" + bullets("Open <b>Attendance</b> → <b>Punch in</b>. If the company asks, scan the QR and take a selfie.", "Your month is shown as a calendar: present, late, half day, leave, absent.", "Only you, the owner and the admins see your attendance.")
 + "<h3>Leave</h3>" + bullets("Tap <b>Apply for leave</b>, choose the type and dates, attach a certificate if needed.", "<b>Leave notice rule:</b> if the company set one, leave applied later than that many days before it starts is unpaid, even when approved. The rule is shown on the form.")
 + "<h3>The kiosk</h3>" + bullets("A shared phone or tablet at the door. Tap your name and enter your PIN.", "Set your PIN yourself in <b>Settings → My kiosk PIN</b>.", "From the kiosk you can also give <b>feedback</b> or file a <b>grievance / complaint</b>; it reaches the owner and admins only.", "<b>Not a member?</b> Visitors tap <b>Log in as a visitor</b>, give name and phone, and leave feedback or a complaint.", "<b>More than one company?</b> Tap <b>Companies</b> on the kiosk and choose yours. The <b>globe</b> changes the language (English, हिन्दी, मराठी).", "<b>Kiosk settings</b> (gear, asks for the phone’s passcode): choose the <b>wallpaper</b> behind the kiosk — a colour, one of your scenes or your own photo — and which of your companies this kiosk serves.")
 + tip("The kiosk shows a QR to download iTeam so staff can see their own record."),
 phone("Kiosk · Sunrise Traders", sec("Tap your name") + '<div class="grid"><span>Asha</span><span>Imran</span><span>Kavita</span><span>Meera</span><span>Priya</span><span>Sunil</span></div>' + btn("Not a member? Log in as a visitor") + note("Scan to download iTeam and track your record."), "")
 + phone("Apply for leave", row("Type", "Casual leave") + row("From – To", "12 Dec – 13 Dec") + note("Company rule: apply at least 3 days before it starts. Leave applied later is unpaid.", "orange") + sec("Attachments") + btn("Add document or photo") + btn("Send", "main"), "")))

# ---- 13 roster
P.append(page(13, "Roster: every half-hour of the day", "Plan the work of the day for yourself or for every person in a company — by day, week, month and year. Open Roster from Modules. It uses the companies and people from Attendance.",
 "<h3>Set the roster</h3>" + steps("Pick <b>Day</b>, <b>Week</b>, <b>Month</b> or <b>Year</b>; owners and admins also pick a person or <b>Everyone</b>.", "In Day view every half-hour is a row. Tap an empty row (or <b>+</b>) and enter the work, kind, from and to.", "Use <b>Repeat</b> to set the whole week, month, three months or the rest of the year in one go.", "<b>Ready-made day</b> fills a professional day: office, shifts, hospital, school, security, shop, site, court. <b>Copy last week</b> repeats last week.")
 + "<h3>Accept, do, close</h3>" + bullets("Work given by the owner or an admin starts only after the person taps <b>Accept</b>. If they decline (with a reason) the admin gives it to someone else.", "At the end of the work the person taps <b>Mark done</b> — every entry of the day has to be marked.", "The owner or admin opens <b>Close day</b>, checks what was done, and closes the day. A closed day cannot be changed unless it is reopened.", "A red or orange mark shows days that are not set, have empty half-hours or are waiting.")
 + "<h3>Leave: handing over charge</h3>" + bullets("When someone on the roster is on leave, Roster asks who takes charge. The person or the admin picks a colleague.", "The colleague accepts or says they cannot. If they cannot, the admin must assign an in-charge so the work goes on.", "The work handed over is listed in the handover.")
 + "<h3>Smart suggestions (owner and admins)</h3>" + bullets("Two things at the same time, days over 10 hours, weeks over 48 hours.", "Days not set, empty half-hours, hours when nobody is on work.", "Uneven load between people, and the best free person to take charge.")
 + tip("Roster shows each person's punch in and out from Attendance, can link an entry to a task, and can share the week as a PDF. For yourself alone, tap “Just for me”."),
 phone("Roster", chips(["Day", "Week", "Month", "Year"]) + tiles(("7.5 h", "8 Dec", ""), ("2", "Waiting", "orange"), ("1", "Not done", "red")) + sec("Asha Kulkarni · 7.5 h") + row("9:30 AM  Desk work", "Work · until 1:00 PM", "✓", "green") + row("1:00 PM  Lunch", "Break · until 1:30 PM") + row("1:30 PM  Client meeting", "Meeting · until 3:00 PM", "Waiting", "orange") + row("3:00 PM  Not set", "", "+") + row("3:30 PM  Site visit", "Field · until 6:00 PM", "○") + btn("Mark everything done") + btn("Close this day"), "")
 + phone("Needs attention", row("Accept or decline: Client meeting", "Tue 8 Dec, 1:30 PM – 3:00 PM") + row("Imran is on leave Wed 9 Dec", "Choose who takes charge", "!", "red") + row("Close the roster for Mon 7 Dec", "2 not marked done", "", "orange") + sec("Smart suggestions") + row("Sunil has 11 h on Thu 10 Dec", "More than 10 hours") + row("Roster not set for Priya", "Fri, Sat") + sec("Charge handover") + row("Imran → Meera", "Wed 9 Dec · waiting for Meera") + btn("Accept — I take charge", "main") + btn("I cannot"), "")))

# ---- 14 legal
P.append(page(14, "Legal Matters", "One record per matter, with its hearings, papers, client updates and fees. Link the client and they see only their own matter.",
 "<h3>A matter</h3>" + bullets("Fields: matter / parties, court and case number, client phone, stage (Filing, Pending, Arguments, Reserved, Disposed), facts and notes.", "<b>Link the client</b> to an iTeam contact: the matter is shared in your chat with them, marked “Managed by you”.")
 + "<h3>Hearings</h3>" + bullets("Add a hearing with date, purpose and status (Upcoming, Done, Adjourned).", "When you mark a hearing Done or Adjourned and write what happened, enter the <b>next date</b> and the next hearing is created for you.", "Upcoming hearings appear on the module dashboard and in your reminders.")
 + "<h3>Papers and money</h3>" + bullets("<b>Documents</b> are filed in folders: Pleadings &amp; petitions, Orders &amp; judgments, Evidence &amp; exhibits, Applications, Affidavits, Notices, Vakalatnama, Drafts, Fees &amp; receipts. Each gets an index number (D-1, D-2…).", "Case papers are saved on every phone that receives them and are not removed by “Clear downloaded files”.", "<b>Fees</b> go in Money: advance paid, payment, refund received back. Accounts confirms them.", "Client updates, client questions and client approvals keep the client informed inside the matter.")
 + "<h3>Law Pro</h3>" + bullets("Turn on the <b>Law Pro</b> switch at the top of Legal. Off, the module stays simple; on, the parts below appear.", "<b>Matter sheet:</b> case type and number, CNR, court / bench, judge, parties, the side you appear for, opposite advocate, acts &amp; sections, filing date, advocate in charge. Scanning a case paper fills what it can read.", "<b>Deadlines &amp; limitation</b> and <b>Orders</b> are new sections on every matter; open deadlines come up in reminders.", "<b>Cause list &amp; diary:</b> today, tomorrow and this week across all matters, grouped by day; share it as a PDF.", "<b>Share today’s update</b> (on every matter, Legal and Law Pro): what happened on the latest date and the next date — send it in an iTeam chat, share it to WhatsApp or Mail, copy it, or make a PDF of just this.", "<b>Case team</b> (iPhone): pick iTeam users and the matter moves into its own team chat — everyone in it works on the matter. A matter lives in one chat, so it then leaves the client’s chat.", "<b>Companies:</b> the menu at the top shows All companies, Personal or one company. <b>Graphs &amp; insights</b> adds advocate load, case types, deadlines and disposals.")
 + tip("Use the Trail to join the matter to the meeting and task that started it. Fees you mark Paid show in Finance."),
 phone("Legal Matters", tiles(("35", "Matters", ""), ("4", "This week", "orange"), ("₹1.2L", "Fees due", "")) + sec("Upcoming hearings") + row("College matter", "High Court · 9 Dec · Arguments", "›") + row("Trust appeal", "Sessions · 11 Dec · Reply", "›") + sec("Matters") + row("College matter", "WP 1234/2026 · Pending", "›"), "")
 + phone("College matter", row("WP 1234/2026 · High Court", "Stage: Pending") + sec("Hearings") + row("9 Dec — Arguments", "Upcoming") + row("21 Nov — Reply filed", "Adjourned → next 9 Dec") + sec("Documents") + row("D-3 Order dated 21 Nov", "Orders & judgments") + sec("Money") + row("Advance paid", "₹25,000", "Confirmed", "green"), "")))

# ---- 14 chats extras
P.append(page(15, "Chats: small things that save time", "A few features in everyday chatting that are easy to miss.",
 "<h3>Nicknames and tags</h3>" + bullets("Open a person → <b>Nickname &amp; tags</b> (Android: long-press the chat). The nickname shows beside the name in the chat list and header.", "Tags such as “Vendor” or “Site 2” let you filter people when you pick members.", "Member pickers have a search bar: type a name, nickname or tag.")
 + "<h3>Who can reply in a group</h3>" + bullets("In the group's info choose: everyone, admins only, or owner only. Useful for notice groups.")
 + "<h3>Chats · Rooms · ▶</h3>" + bullets("At the top of Chats: <b>Rooms</b> opens public and private rooms; the <b>play</b> button opens Views, the short posts from your people.")
 + "<h3>Approvals — one inbox</h3>" + bullets("Tap the <b>✓ seal</b> at the top of Chats (red number = waiting on you), or the first tile in Modules. You can also pin <b>Approvals</b> to the bottom bar.", "<b>For me</b>: leave and duty swaps, attendance changes, holidays, roster duties, company invitations, stock requirements, payments, refunds and claims, approvals, tasks to accept, society visitors and payment checks.", "Approve or Reject (with a reason) right in the row; tap the row to open the exact item. Filter by company or module. Overdue items show in red.", "<b>Approve all</b> approves only simple items that need no form, after you confirm.", "<b>Waiting on others</b>: what you raised that is still pending.", "Alerts that need your decision now open this inbox.")
 + "<h3>My Dashboard</h3>" + bullets("Modules → <b>My Dashboard</b> (pin it to the bottom bar in Settings → Bottom bar).", "<b>Add a card</b>: approvals, today's meetings & tasks, attendance today, people present per day, attendance calendar, team performance (spider), my hours, tasks, money in vs out, spending by category, money due, requirements by stage, leads by stage.", "Show each as a number, list, pie, donut, bar, line, area, spider, gauge or calendar heat map; pick the period, company / book and size.", "Several dashboards (e.g. Owner, Site, Personal), <b>Arrange</b> to reorder, export as PDF.")
 + "<h3>Restore that continues</h3>" + bullets("iPhone: new backups are saved in 20 MB parts. A restore shows a progress bar; if it stops (app closed, phone locked, no network) tap <b>Continue restore</b> — it carries on from the same part. Backups made before this update still restore, but from the start.", "Android: the restore runs with a notification and keeps going when the phone is locked; if it stops, pick the same file again and it continues.")
 + "<h3>Apple Watch — more</h3>" + bullets("My duty today (Accept / Mark done), medicines due (Taken / Skip), and for owners/admins <b>Who's in now</b> with who is late or not in.", "The 8 pm summary now gives numbers: tasks done, approvals waiting, and how many came in.")
 + "<h3>Reinstalled phone — company data comes back</h3>" + bullets("When an employee reinstalls iTeam (or gets a new phone), the owner's or an admin's phone notices the new key and sends their company data back by itself.", "A new phone with almost no chats shows <b>New on this phone? → Get my company data</b>.", "Owner/admin: on the member's page, <b>Send company data to their phone</b>.", "Adding a removed person again brings back their <b>old record</b> with all history. If they were already added again as new, the member page shows <b>Earlier record → Bring back old history</b> (owner).")
 + "<h3>Roster and holidays</h3>" + bullets("Approved holidays from Attendance show on the roster (🎌 name) and in the roster PDF.", "Giving work on a holiday asks first: <b>Assign as holiday duty</b> (counted separately) or assign anyway. Repeating work skips holidays.", "Work already on a day that later became a holiday is listed under Needs attention: move it, keep it as holiday duty or cancel it.")
 + "<h3>New on 8 Dec</h3>" + bullets("<b>Request a visit</b> (Attendance → my company → 🚗): goes to the owner and every admin, shows in Approvals and in Needs attention; you see the answer under My visit requests.", "<b>Project photo</b> (Builder → Edit project): shown on the project list, at the top of the project page and on its PDF.", "<b>Stock requirements</b>: a Documents section for quotes, bills, challans and photos; scanning a requirement's QR (Stock Pro → scan) opens it.", "<b>Badges</b>: every roster duty you finish counts like a finished task.", "<b>Leave</b>: the duty-swap part now has its own heading, “Ask a colleague to take my duty”.")
 + "<h3>Builder: your own unit names</h3>" + bullets("Generate units → <b>My own names</b>: type names like Shop 1, Office G-1, Parking P1 (one per line or with commas). They are made in every wing.", "Type → <b>Custom…</b> for a type not in the list (e.g. Studio). Any list field in a Builder record also has Custom….")
 + "<h3>Comments on records</h3>" + bullets("Stock requirements, Builder records, leads and gym members have a Comments section. A comment is also logged in the record's chat.")
 + "<h3>Files: how long they are kept</h3>" + bullets("When you open a file, your phone keeps its own copy. It opens after that even without internet.", "Files stay on the server for 45 days. A phone that never opened a file in that time cannot download it later.", "A copy is lost if you clear downloaded files, reinstall iTeam or change phone.", "Open important files in time on every phone that needs them.") + "<h3>When the phone is full</h3>" + bullets("Records are tiny; photos and PDFs take the space.", "<b>Archive finished work</b> copies the files of disposed matters, closed records and done tasks into one archive file (a ZIP with an index) that you save outside iTeam — computer, pen drive or iCloud Drive.", "Only after that file is saved can you remove those files from the phone. Every record stays as a line, so search, reports and totals still work. Pending work is not touched.", "A removed file opens from the archive file from then on. Chats are cleared separately in Manage storage.", "If the phone is nearly full, the archive is made in parts: the oldest work goes in first. Save it, remove those files, then make the next one."),
 phone("Rahul Shah · Raju", note("last seen today at 2:26 PM") + '<div class="bub l">Material reached site 2</div><div class="bub r">Good. Add it to stock today.</div><div class="bub sys">Rahul added 50 bags to Main store</div><div class="bub l">Done</div>' + note("Nickname “Raju” · tags: Site 2, Stockist"), "Chats")))

# ---- 15 themes
P.append(f'''<section class="page"><div class="head"><span class="num">16</span><h1>Themes</h1></div>
<p class="lead">Three ways to make iTeam yours. The pictures below are real frames of the themes; in the app they move.</p>
<div class="text wide"><h3>Chat box themes</h3><ul><li>The animated box around your messages and your rows. Open <b>Premium themes</b> and choose one. Everyone you chat with sees your theme.</li><li>New “Signature” themes: Royal Peacock, Monsoon Window, Diwali Diyas, Holi Splash, Northern Lights and more.</li></ul></div>
<img class="shot" src="chat-box-themes.png">
<div class="text wide"><h3>Chat backgrounds</h3><ul><li>Open a chat → chat info → <b>Chat wallpaper</b> → <b>Premium backgrounds</b>. Only you see it, in the chats you choose. Minimal Linen has four colours.</li><li>A <b>combo</b> gives a background and its matching chat box theme together.</li></ul>
<h3>Home screen theme</h3><ul><li><b>Settings → Appearance → Home screen theme.</b> The same background behind your Chats screen, changing through morning, afternoon, evening and night. One purchase covers both the chat and the Home screen.</li></ul>
<div class="tip"><b>Good to know</b> A theme shows a price when it is on sale and “Coming soon” until then. On Android the new themes are “Coming soon” for now.</div></div>
<div class="foot">iTeam Chat · User guide</div></section>''')
P.append('''<section class="page"><div class="head"><span class="num">17</span><h1>Themes: backgrounds through the day</h1></div>
<p class="lead">Chat backgrounds (top) and the Home screen theme at morning, afternoon, evening and night (bottom).</p>
<img class="shot" src="chat-backgrounds.png"><img class="shot" src="home-screen-through-the-day.png">
<div class="foot">iTeam Chat · User guide</div></section>''')

# ---- 18 company desk & marketing
P.append(page(18, "Company desk and Marketing", "A company iPad on the counter that outsiders chat with, and a module for campaigns, leads, posts and ad money.",
 "<h3>Company desk (kiosk)</h3>" + steps("Settings → <b>Company desk</b> on the company iPad or phone. Turn it on and choose the company.",
   "Write the <b>welcome</b>, the <b>company profile</b> (about, address, phone, email, website) and <b>office hours</b> with an away message.",
   "Add <b>auto-answers</b>: words such as “price, rate” and the answer to send. Anyone typing “menu” gets the list of topics.",
   "Set a PIN, then tap <b>Start the desk screen</b>. Visitors scan the big QR code and chat with the company.")
 + bullets("New chats and groups are accepted on their own. The first message gets the welcome and the profile, with the company's people.",
   "<b>Informant:</b> every outsider message is also posted in the company's admin group, so staff can follow up.",
   "The PIN is asked to leave the desk. For a locked kiosk turn on Guided Access (iPad) or App pinning (Android).")
 + "<h3>Marketing</h3>" + bullets("Module Store → <b>Marketing</b>. One record per <b>campaign</b> with channel, budget, dates and goal.",
   "Inside a campaign: <b>Offers</b>, <b>Leads &amp; follow-ups</b> (source, stage, next follow-up), the <b>Social media planner</b> (idea → designing → scheduled → posted), <b>Spend</b> and <b>Results</b>.",
   "The top of the campaign shows what was spent. The PDF report has charts.")
 + tip("Team members can add leads and posts. Spend is a money entry; link the campaign to tasks and meetings with the Trail."),
 phone("Reception desk", note("Sharma Builders") + '<div class="grid"><span>▦ QR</span><span>Scan with iTeam</span><span>to chat</span></div>' + sec("Conversations") + row("Patel Traders", "🤖 Welcome! Our team will reply…", "2", "") + row("Asha (vendor)", "Rate card for cement?", "") + note("Leave desk → PIN"), "")
 + phone("Diwali offer", tiles(("₹40K", "Spent", ""), ("38", "Leads", ""), ("9", "Won", "green")) + sec("Leads & follow-ups") + row("Rohit Jain", "Instagram · Follow-up 9 Dec", "›") + sec("Social media planner") + row("Reel: site tour", "Instagram · Scheduled 10 Dec", "") + row("Offer poster", "WhatsApp status · Posted", "✓", "green"), "")))

# ---- 19 more new things
P.append(page(19, "Receipts, PDFs, email and welcome", "Small things added recently, on iPhone, iPad and Android.",
 "<h3>Receipts and payment vouchers</h3>" + bullets("Finance → menu → <b>New receipt / voucher</b>, or open an entry → <b>Receipt (PDF)</b> / <b>Payment voucher (PDF)</b>.", "Numbers run per book (R-2026-0001, PV-2026-0001), the amount is written in words (lakh / crore) and the company logo is on top.")
 + "<h3>Whole workflow (PDF)</h3>" + bullets("On any record with a <b>Trail</b>, tap <b>Whole workflow (PDF, with attachments)</b>.", "One PDF: every connected step (meeting → task → legal matter → stock…) with details, entries, money and documents, then the attached PDFs and photos as pages.")
 + "<h3>Company logo on PDFs</h3>" + bullets("Company profile → logo (owner or admin). Attendance, Tasks, Stock, Procurement, Vendors, Finance and Finance Pro, Business Tasks Pro and other company reports carry it for everyone in the company.")
 + "<h3>Email drafts (Gmail)</h3>" + bullets("Settings → <b>Email drafts</b>, or Share → <b>Write an email</b> with the file attached. Keep drafts, then <b>Send via Gmail</b>.")
 + "<h3>Legal: case team</h3>" + bullets("In a matter: <b>Make a team</b>, then <b>Add people to the team</b> — pick several at once. Owners can remove people from the team list.")
 + "<h3>First start</h3>" + bullets("New users choose <b>Business / job</b> or <b>Personal chat</b>. Business shows the modules for their work; Personal shows chats, magic moments, Relax, games, Rooms, Minis, Views and Gym &amp; health. Both end with the premium chat themes."),
 phone("Receipt R-2026-0012", note("Sharma Builders") + row("Received from", "Patel Traders") + row("Amount", "₹25,000") + note("Twenty-five thousand rupees only") + btn("Make PDF and share", "main"), "")
 + phone("How will you use iTeam?", btn("💼 Business / job") + btn("💗 Personal chat") + note("You can use both — this only decides what we show first."), "")))

# ---- 20 procurement to stock to finance, legal money
P.append(page(20, "Purchases into Stock and Finance; Legal expenses", "A requisition now carries its items all the way: ordered, received into stock, billed and paid.",
 "<h3>Procurement → Stock → Finance</h3>" + steps("Open a requisition → <b>Items</b> → <b>Add items</b>: pick a Stock item or type a new one, with quantity, unit, rate and the store or site.",
   "When goods arrive tap <b>Receive delivery into stock</b>: challan no., supplier, condition and the quantity received per item.",
   "<b>Received OK</b> or <b>Short</b> adds each item to its store as “Received”. Damaged or rejected goods are recorded but not added.",
   "The requisition shows ordered vs received and moves to <b>Partly delivered</b> or <b>Delivered</b> by itself.",
   "Add the <b>supplier bill</b>: it appears in Finance as “to pay”; marking it Paid records the payment. Vendors bills and payments do the same.")
 + bullets("The 3-way check compares ordered, PO, received and billed amounts and warns when they differ.", "Deleting a delivery takes its stock entries back out.",
   "In Stock, a low item has <b>Create requisition in Procurement</b> with the re-order quantity filled in.")
 + "<h3>Legal: case expenses and comments</h3>" + bullets("Each matter has <b>Case expenses</b> next to Fees: court fee stamps, filing, xerox, certified copies, travel and more, with who paid and the mode.",
   "Mark each one <b>To recover</b>, <b>Recovered</b> or <b>Not recoverable</b>. The matter shows Fees due + Expenses to recover = <b>Total due from client</b>; the dashboard has an “Expenses to recover” tile.",
   "Expenses go into Finance; a recovered expense is recorded as money received back. The client never sees “Not recoverable” expenses.",
   "<b>Comments</b>: write @name to ring someone's phone. <b>Team only</b> comments are never sent into a chat the client is in.")
 + tip("Statements for the client list fees and expenses separately and leave out the team's discussion."),
 phone("20 office chairs", sec("Items") + row("Office chair", "Ordered 20 · received 12 · Main store", "₹84,000", "orange") + note("Ordered ₹84,000 · PO ₹84,000 · Received ₹50,400 · Billed ₹84,000") + note("⚠ Bill differs from what was received") + btn("Receive delivery into stock", "main"), "")
 + phone("College matter", sec("Money on this matter") + row("Fees due", "", "₹40,000") + row("Expenses to recover", "", "₹3,250") + row("Total due from client", "", "₹43,250") + sec("Case expenses") + row("Certified copies", "To recover", "₹850"), "")))

# ---- 21 attendance and roster additions
P.append(page(21, "Visiting staff, hours, leave swap, vacant spots", "Attendance and Roster additions for owners, admins and staff.",
 "<h3>Visiting (hourly) staff</h3>" + bullets("Open a member → <b>Visiting staff (paid by the hour)</b> and set the rate per hour.",
   "They punch in and out with a selfie, as many times a day as needed. Only closed in–out pairs count; a missing punch-out is flagged, never guessed.",
   "They are kept apart from regular employees: own list, own hours and pay — not in late marks, leave or payable days.")
 + "<h3>Working hours</h3>" + bullets("Attendance → <b>Working hours</b>, or Company profile → <b>Working hours per person</b>: day, week, month, quarter or year, regular and visiting in separate sections, with a PDF. Only the owner and admins see it.")
 + "<h3>Leave with a duty swap</h3>" + steps("Apply for leave and turn on <b>Assign my duty (mutual agreement)</b>; pick the colleague who agreed.",
   "The colleague accepts in Roster.", "The admin (or the owner) approves — the roster work on those days moves to the colleague.")
 + "<h3>Roster: spots and vacancies</h3>" + bullets("Each roster entry can have a <b>spot / place</b> (desk, counter, site); one person can work several spots in a day, never two in the same hours.",
   "<b>Vacant spots</b> shows work whose person is on leave, said no, or has not punched in, with free people to <b>Allot</b> — regular staff first. They are asked to accept.")
 + tip("Stock Pro: the Requirements list now sits at the bottom — newest first, older ones further down."),
 phone("Working hours", note("Month · December 2026") + sec("Regular employees · 412h") + row("Asha Patil", "22 days", "186h") + row("Rahul Shinde", "21 days", "172h") + sec("Visiting staff · 38h · pay ₹7,600") + row("Vikram (Visiting)", "9 days · 1 missing punch-out", "38h", "red"), "")
 + phone("Roster · today", sec("Vacant spots (1)") + row("10:00 – 1:00 · Billing @ Counter 2", "Rahul — On leave", "", "red") + row("Asha Patil · in", "", "Allot") + row("Neha (Visiting)", "", "Allot"), "")))

# ---- 17 other modules + quick reference
P.append(page(22, "Other modules and quick answers", "The rest of iTeam follows the same pattern: a dashboard on top, records below, and every change logged in a chat.",
 "<h3>Other modules</h3><table><tr><th>Module</th><th>What it is for</th></tr><tr><td>Finance</td><td>Income and expenses, personal or per company. Confirmed money entries land here.</td></tr><tr><td>CRM</td><td>Leads with follow-ups; each lead has Trail, Money and Comments.</td></tr><tr><td>Builder &amp; Infra</td><td>Projects, units, sales and site records, with Trail, Money and Comments.</td></tr><tr><td>Gym &amp; Training</td><td>Members, sessions and payments, entered by hand.</td></tr><tr><td>Society</td><td>Flats, maintenance dues, visitors.</td></tr><tr><td>Bills &amp; Renewals</td><td>Reminders for recurring payments.</td></tr><tr><td>Polls, Approvals, Events</td><td>Quick decisions and plans inside a chat.</td></tr></table>"
 + "<h3>Quick answers</h3><table><tr><th>I want to…</th><th>Go to</th></tr><tr><td>Read this guide again</td><td>Settings → How to use iTeam</td></tr><tr><td>Free space on a full phone</td><td>Settings → Manage storage → Archive finished work (Android: Settings → Archive finished work)</td></tr><tr><td>See today’s hearings</td><td>Legal → Law Pro → Cause list &amp; diary</td></tr><tr><td>Plan the week for my team</td><td>Modules → Roster → Week</td></tr><tr><td>Hand over my work when on leave</td><td>Roster → Hand over charge</td></tr><tr><td>See everything that happened on a task</td><td>Task → History</td></tr><tr><td>Fix the order of a trail</td><td>Press and hold a step → move</td></tr><tr><td>Set my kiosk PIN</td><td>Settings → My kiosk PIN</td></tr><tr><td>Change the kiosk wallpaper or companies</td><td>Kiosk → gear (Kiosk settings)</td></tr><tr><td>Send a PDF or report to someone on iTeam</td><td>Any Share / PDF button → Send in an iTeam chat</td></tr><tr><td>Upload a document HR asked for</td><td>Settings → My portfolio → My file</td></tr><tr><td>Approve a stock requirement</td><td>Procurement → Stock requirements to approve</td></tr><tr><td>Confirm a payment</td><td>The record → Money → tap the entry</td></tr><tr><td>Add someone to a store</td><td>Stock → store → Edit → Store team</td></tr><tr><td>Stop a low-stock warning for today</td><td>Stock → Remind tomorrow</td></tr><tr><td>Change the Home screen look</td><td>Settings → Appearance → Home screen theme</td></tr></table>",
 phone("Daily digest · 8 AM", sec("Today") + row("3 tasks due", "1 urgent") + row("Hearing: College matter", "High Court · 11:00") + row("2 requirements waiting for you", "Accounts") + row("Cement finishing in 4 days", "Main store") + note("Turn the daily digest on or off in Settings."), "")))

CSS = '''
@page { size: A4; margin: 0 }
* { box-sizing: border-box } body { margin: 0; font-family: "DejaVu Sans", Arial, sans-serif; color: #1c1c28; font-size: 10.2pt; line-height: 1.42 }
.page { width: 210mm; height: 297mm; padding: 15mm 14mm 14mm; position: relative; page-break-after: always; overflow: hidden }
.head { display: flex; align-items: center; gap: 10px; border-bottom: 2px solid #6c4fd6; padding-bottom: 6px }
.num { background: #6c4fd6; color: #fff; border-radius: 9px; min-width: 30px; height: 30px; display: flex; align-items: center; justify-content: center; font-weight: 700 }
h1 { font-size: 19pt; margin: 0 } h3 { font-size: 11pt; color: #4a34a8; margin: 10px 0 3px }
.lead { font-size: 10.6pt; color: #45455a; margin: 8px 0 8px }
.cols { display: flex; gap: 12px; align-items: flex-start } .text { flex: 1; min-width: 0 } .text.wide { width: 100% }
.screens { display: flex; flex-direction: column; gap: 10px; width: 62mm; flex: none }
ol, ul { margin: 2px 0 4px; padding-left: 17px } li { margin-bottom: 2.5px }
table { border-collapse: collapse; width: 100%; font-size: 9.2pt; margin: 4px 0 } th { text-align: left; background: #efeafd; padding: 4px 6px } td { padding: 3.5px 6px; border-bottom: 1px solid #e6e3f2; vertical-align: top }
.tip { background: #fff7e0; border-left: 4px solid #e5a100; padding: 6px 9px; border-radius: 6px; margin-top: 8px; font-size: 9.4pt } .tip b { color: #9a6b00; margin-right: 4px }
.foot { position: absolute; bottom: 7mm; left: 14mm; right: 14mm; font-size: 7.6pt; color: #8a8aa0; border-top: 1px solid #e6e3f2; padding-top: 3px }
.flow { display: flex; align-items: stretch; gap: 3px; margin: 8px 0; flex-wrap: nowrap } .fbox { flex: 1 1 0; min-width: 0; background: #efeafd; border: 1px solid #c9bdf5; border-radius: 8px; padding: 5px 4px; text-align: center; font-size: 8.2pt } .fbox b { display: block; color: #3d2a94; font-size: 8.8pt } .fbox span { color: #55556c } .arrow { align-self: center; color: #6c4fd6; font-size: 8pt }
.phone { width: 62mm; border: 2.2px solid #23232f; border-radius: 22px; background: #f6f5fb; padding: 5px 5px 0; overflow: hidden; font-size: 7.4pt; line-height: 1.3 }
.notch { width: 34%; height: 7px; background: #23232f; border-radius: 6px; margin: 1px auto 4px } .ptitle { font-weight: 700; font-size: 9.4pt; padding: 1px 5px 4px }
.pbody { min-height: 60mm; padding: 0 2px 4px } .psec { color: #77778c; font-size: 6.8pt; text-transform: uppercase; letter-spacing: .4px; margin: 5px 4px 2px }
.prow { background: #fff; border-radius: 7px; padding: 4px 6px; margin: 2px 0; display: flex; justify-content: space-between; gap: 5px; align-items: center } .pa { font-weight: 600 } .pb { color: #77778c; font-size: 6.8pt } .pr { font-size: 6.8pt; color: #77778c; white-space: nowrap; font-weight: 700 }
.green { color: #1e8e3e !important } .orange { color: #d97a00 !important } .red { color: #d32f2f !important }
.tiles { display: flex; gap: 3px; margin: 3px 0 } .tile { flex: 1; background: #fff; border-radius: 7px; text-align: center; padding: 4px 2px } .tile b { display: block; font-size: 10pt; color: #6c4fd6 } .tile span { font-size: 6.2pt; color: #77778c }
.pbtn { border: 1px solid #c9bdf5; color: #4a34a8; border-radius: 9px; text-align: center; padding: 4px; margin: 3px 0; font-weight: 600; background: #fff } .pbtn.main { background: #6c4fd6; color: #fff; border-color: #6c4fd6 }
.chips { display: flex; gap: 3px; flex-wrap: wrap; margin: 3px 0 } .chips span { background: #e9e6f5; border-radius: 9px; padding: 2px 6px; font-size: 6.8pt } .chips span.on { background: #6c4fd6; color: #fff }
.pnote { font-size: 6.8pt; color: #77778c; margin: 3px 4px } .grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 3px; margin: 3px 0 } .grid span { background: #fff; border-radius: 8px; text-align: center; padding: 8px 2px; font-weight: 600 }
.pbar { display: flex; justify-content: space-around; border-top: 1px solid #dddaf0; margin: 0 -5px; padding: 4px 0 5px; background: #fff; font-size: 6.6pt; color: #8a8aa0 } .pbar .on { color: #6c4fd6; font-weight: 700 }
.trail { display: flex; align-items: flex-start; background: #fff; border-radius: 7px; padding: 5px 3px; margin: 2px 0 } .tn { flex: 1; text-align: center; font-size: 6.4pt } .tn em { display: block; width: 15px; height: 15px; border-radius: 50%; background: #d9d3f3; margin: 0 auto 2px } .tn.here em { background: #6c4fd6 } .tn small { display: block; color: #77778c } .tl { width: 10px; height: 2px; background: #6c4fd6; margin-top: 7px; flex: none }
.bub { max-width: 78%; padding: 4px 7px; border-radius: 10px; margin: 3px 0; background: #fff } .bub.r { margin-left: auto; background: #6c4fd6; color: #fff } .bub.sys { max-width: 100%; text-align: center; background: #e9e6f5; color: #55556c; font-size: 6.8pt }
.shot { width: 100%; border-radius: 8px; margin: 6px 0; max-height: 118mm; object-fit: contain; background: #18181c }
.cover { background: linear-gradient(160deg, #2a1d6b, #6c4fd6 60%, #b06ab3); color: #fff; padding: 40mm 22mm } .cover h1 { font-size: 40pt; margin: 10px 0 0 } .cover h2 { font-size: 20pt; font-weight: 400; margin: 0 0 14mm; opacity: .9 } .cover p { font-size: 12.5pt; max-width: 140mm } .cover .small { font-size: 9pt; opacity: .85; position: absolute; bottom: 22mm; left: 22mm; right: 22mm }
.logo { width: 26mm; height: 26mm; border-radius: 7mm; background: rgba(255,255,255,.18); border: 1.5px solid rgba(255,255,255,.6); display: flex; align-items: center; justify-content: center; font-size: 30pt; font-weight: 700 }
.covergrid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 5px; margin-top: 16mm; max-width: 150mm } .covergrid span { background: rgba(255,255,255,.16); border-radius: 9px; padding: 9px 4px; text-align: center; font-size: 10pt }
'''
open(__import__('os').path.join(__import__('os').path.dirname(__import__('os').path.abspath(__file__)), 'guide.html'), 'w').write(f'<!doctype html><html><head><meta charset="utf-8"><title>iTeam Chat — User guide</title><style>{CSS}</style></head><body>{"".join(P)}</body></html>')
print(len(P), "pages")
