#!/usr/bin/env python3
"""Turns the pictures of an emulator walk-through into the guide book's "iTeam on Android" pages.
Usage: python3 tools/guide/add_android_shots.py <folder with the walk-through pictures>
Writes small JPEGs to tools/guide/android/ and android/shots.json (order, caption, section); build.py reads that file.
Run it after every emulator walk-through whose screens changed, then `sh tools/guide/build.sh`."""
import sys, os, re, json, glob
from PIL import Image

src = sys.argv[1]
here = os.path.dirname(os.path.abspath(__file__))
out = os.path.join(here, "android")
os.makedirs(out, exist_ok=True)
for old in glob.glob(os.path.join(out, "*.jpg")):
    os.remove(old)

# Section → (picture name starts with / equals, caption). Order here is the order in the book.
S = [
 ("Chats", [("tab0", "Chats: your home screen"), ("press_f26_chat", "A chat"), ("press_f27_chat_attach", "Chat: what you can send"), ("group_info", "Group info"),
            ("new_group", "New group"), ("broadcast", "Broadcast to many"), ("rooms", "Rooms"), ("nearby", "Nearby"), ("views", "mini (24-hour posts)")]),
 ("Tasks, meetings and your day", [("tab1", "Tasks"), ("task", "A task"), ("meetings", "Meetings"), ("meeting", "A meeting"), ("press_f21_schedule_meeting", "Schedule a meeting"),
            ("events", "Events"), ("press_f22_new_event", "New event"), ("myday", "My Day"), ("tab3", "All modules"), ("module_store", "Module Store")]),
 ("Attendance", [("press_f01_attendance_home", "Attendance: punch in and out"), ("press_f04_punch_in", "Punching in"), ("press_f05_after_punch", "After punching in"),
            ("press_f02_leave_form", "Apply for leave"), ("press_f03_visit_form", "Request a visit"), ("attendance_company", "A company: who is in today"),
            ("press_f06_person", "One person"), ("press_f07_add_person", "Add a person"), ("press_f08_rules", "Rules & settings"), ("press_f09_working_hours", "Working hours"),
            ("press_f10_leaderboard", "Leaderboard"), ("kiosk", "Kiosk at the door"), ("company_profile", "Company profile"), ("companies", "Companies")]),
 ("HR and Roster", [("hr", "HR"), ("hr_file", "A person's HR file"), ("portfolio", "My portfolio"), ("roster", "Roster")]),
 ("Finance", [("finance", "Finance"), ("press_f11_income_form", "New income"), ("press_f12_expense_form", "New expense"), ("press_f31_finance_pro", "Finance Pro: cheques, goals, bank"),
            ("press_f32_emi_calculator", "Loan & EMI calculator"), ("press_f24_counter_sale", "Shop & Khata: counter sale")]),
 ("Stock, Procurement and Vendors", [("stock", "Stock Pro"), ("press_f13_stock_item", "A stock item"), ("press_f14_stock_entry", "Stock in / out"), ("press_f15_new_item", "New item"),
            ("press_f16_raise_requirement", "Raise a requirement"), ("requirement", "A requirement, step by step"), ("module_procurement", "Procurement"),
            ("record_procurement", "A purchase requisition"), ("press_f23_new_requisition", "New requisition"), ("module_vendors", "Vendors"), ("record_vendors", "A supplier")]),
 ("Law Pro", [("module_legal", "Law Pro"), ("law_matter", "A matter"), ("press_a1_new_matter", "New matter"), ("press_a4_add_hearing", "Add a hearing"), ("law_diary", "Cause list & diary"),
            ("press_f29_keyboard_over_form", "Typing in a form")]),
 ("CRM, Builder and Society", [("crm", "CRM"), ("crm_lead", "A lead"), ("press_f17_new_lead", "New lead"), ("builder", "Builder & Infra"), ("building_project", "A project"),
            ("press_f18_new_project", "New project"), ("fsi", "FSI calculator"), ("societies", "Society"), ("society", "A society"), ("press_f19_new_society", "New society")]),
 ("Health, family and everyday", [("care", "Care"), ("doctor", "Doctor & Patient"), ("gym", "Gym & Training"), ("gym_person", "One person's training"), ("press_f20_gym_person", "Add a person"),
            ("mind", "Mindfulness"), ("safety", "Family Safety"), ("wallet", "Wallet"), ("survey", "Survey"), ("fight", "Fluffy Fight")]),
 ("More modules", []),          # every "module_x" / "record_x" not named above lands here, in walk-through order
 ("Settings", [("tab4", "Settings"), ("press_f28_my_details", "My details"), ("appearance", "Appearance"), ("bottom_bar", "Bottom bar"), ("privacy", "Privacy"),
            ("bubble_colour", "Chat bubble colour"), ("backup", "Backup & restore"), ("rewards", "Rewards and themes"), ("archive", "Archive finished work"),
            ("help", "Help & grievances"), ("module_request", "Request a module")]),
]
NICE = {"khata": "Shop & Khata", "tuition": "Tuition & Classes", "rent": "Property & Rent", "clinic": "Clinic Desk", "bills": "Bills & Renewals", "kids": "Kids", "travel": "Travel Planner",
        "petcare": "Pet Care", "admissions": "Admissions", "home": "Home", "research": "Research", "farm": "Farm", "lostfound": "Lost & Found", "grievance": "Grievances",
        "marketing": "Marketing", "library": "Library"}

files = {}
for f in sorted(os.listdir(src)):
    if not f.endswith(".png") or "missing_" in f or "notseen_" in f or f.startswith("frozen"):
        continue
    key = re.sub(r"^\d{3}_", "", f[:-4])
    files.setdefault(key, f)

used, shots = set(), []
def add(key, caption, section):
    f = files.get(key)
    if not f or key in used:
        return
    used.add(key)
    im = Image.open(os.path.join(src, f)).convert("RGB")
    w, h = im.size
    im = im.crop((0, int(h * 0.0525), w, int(h * 0.947)))          # without the status bar and the three-button bar
    im = im.resize((380, int(im.height * 380 / im.width)), Image.LANCZOS)
    name = "%03d.jpg" % (len(shots) + 1)
    im.save(os.path.join(out, name), quality=76, optimize=True)
    shots.append({"file": name, "caption": caption, "section": section})

for section, items in S:
    if section == "More modules":
        for key in list(files):
            m = re.match(r"(module|record)_(\w+)$", key)
            if m and key not in used and not any(key == k for _, it in S for k, _ in it):
                nice = NICE.get(m.group(2), m.group(2).replace("_", " ").title())
                add(key, nice if m.group(1) == "module" else nice + ": one record", section)
        continue
    for key, caption in items:
        add(key, caption, section)
json.dump(shots, open(os.path.join(out, "shots.json"), "w"), indent=0, ensure_ascii=False)
left = [k for k in files if k not in used]
print(len(shots), "pictures in the guide;", len(left), "not used:", ", ".join(left))
