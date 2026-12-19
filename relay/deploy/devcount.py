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
