# Counts devices that can get notifications. Prints counts only — never an id, token or name.
import json, os, datetime
d = "/var/lib/iteam-relay"; devs = {}
try:
    for x in (json.load(open(os.path.join(d, "snapshot.json"))).get("devices") or {}).values(): devs[x["id"]] = x
except Exception as e: print("snapshot unreadable:", type(e).__name__)
gone = {}
try:
    for line in open(os.path.join(d, "journal.log")):
        try: o = json.loads(line)
        except Exception: continue
        if o.get("op") != "device": continue
        x = o["d"]
        if x["id"] in devs and devs[x["id"]].get("push") and not x.get("push"):
            gone[x.get("platform", "?")] = gone.get(x.get("platform", "?"), 0) + 1
        devs[x["id"]] = x
except Exception as e: print("journal unreadable:", type(e).__name__)
now = datetime.datetime.now(datetime.timezone.utc)
cut = (now - datetime.timedelta(days=7)).strftime("%Y-%m-%d")
for pf in ("ios", "android", "windows"):
    L = [x for x in devs.values() if x.get("platform") == pf]
    week = [x for x in L if (x.get("active") or "")[:10] >= cut]
    print("%s: devices %d, active this week %d, with push token %d, active this week with token %d, sandbox %d" % (
        pf, len(L), len(week), sum(1 for x in L if x.get("push")), sum(1 for x in week if x.get("push")), sum(1 for x in L if x.get("sandbox"))))
print("push tokens dropped since last snapshot (Apple/Google said invalid):", gone)
# New accounts per day (25 Dec 2026): counts only, to see whether an ad or a post brought anyone.
try:
    us = {}
    for x in (json.load(open(os.path.join(d, "snapshot.json"))).get("users") or {}).values(): us[x["id"]] = x
    for line in open(os.path.join(d, "journal.log")):
        try: o = json.loads(line)
        except Exception: continue
        if o.get("op") == "user": us[o["d"]["id"]] = o["d"]
    per = {}
    for x in us.values():
        k = (x.get("created") or "")[:10]; per[k] = per.get(k, 0) + 1
    print("accounts on the server: %d; seen in the last 7 days: %d" % (len(us), sum(1 for x in us.values() if (x.get("seen") or "")[:10] >= cut)))
    print("new accounts per day:", " ".join("%s:%d" % (k[5:], per[k]) for k in sorted(per)[-32:]))
except Exception as e: print("accounts unreadable:", type(e).__name__)
