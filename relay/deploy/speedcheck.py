# Speed check (read-only, 19 Dec 2026): how fast things move through the server, from its own files.
# Prints counts, sizes and times only — never an id, name, token or message (this repo is public).
import json, os, datetime, time, statistics, shutil, subprocess, re

D = os.environ.get("RELAY_DATA_DIR", "/var/lib/iteam-relay")   # another folder only when trying the script out
now = datetime.datetime.now(datetime.timezone.utc)

def ts(s):
    try:
        s = s.replace("Z", "+00:00")
        if "." in s:  # trim nanoseconds to microseconds
            a, b = s.split(".", 1)
            frac = re.match(r"\d+", b).group(0)
            rest = b[len(frac):]
            s = a + "." + frac[:6] + rest
        return datetime.datetime.fromisoformat(s)
    except Exception:
        return None

def pct(xs, p):
    if not xs: return 0
    xs = sorted(xs); k = min(len(xs) - 1, int(round((len(xs) - 1) * p)))
    return xs[k]

def mb(n): return "%.1f MB" % (n / 1048576.0)

snap = {}
try: snap = json.load(open(os.path.join(D, "snapshot.json")))
except Exception as e: print("snapshot unreadable:", type(e).__name__)
users = snap.get("users") or {}
devices = {d["id"]: d for d in (snap.get("devices") or {}).values()}
envs = {e["id"]: e for e in (snap.get("envs") or [])}
blobs = dict(snap.get("blobs") or {})

recent_env, recent_blob, acks = [], [], []
day_ago = now - datetime.timedelta(days=1)
try:
    for line in open(os.path.join(D, "journal.log")):
        try: o = json.loads(line)
        except Exception: continue
        op, x = o.get("op"), o.get("d")
        if op == "env":
            size = x.get("size") or len(x.get("body") or "") * 3 // 4
            e = dict(x); e.pop("body", None); e["size"] = size
            envs[e["id"]] = e
            c = ts(e.get("created", ""))
            if c and c >= day_ago: recent_env.append(e)
        elif op == "delenvs":
            r, upto, before = x.get("rcpt"), x.get("upto") or 0, ts(x.get("before", "")) or now
            for k in [k for k, e in envs.items() if e.get("rcpt") == r and ((upto and e.get("seq", 0) <= upto) or (ts(e.get("created", "")) or now) < before)]:
                envs.pop(k, None)
        elif op == "device":
            devices[x["id"]] = x
        elif op == "ack":
            d = devices.get(x.get("device"))
            if d is not None: d["cursor"] = x.get("cursor", d.get("cursor", 0)); d["active"] = x.get("at", d.get("active"))
            a = ts(x.get("at", ""))
            if a and a >= day_ago: acks.append(a)
        elif op == "blob":
            blobs[x["id"]] = x
            c = ts(x.get("created", ""))
            if c and c >= day_ago: recent_blob.append(x.get("size", 0))
        elif op == "unblob":
            blobs.pop(x if isinstance(x, str) else "", None)
except Exception as e: print("journal unreadable:", type(e).__name__)

print("== Server")
print("users %d, devices %d" % (len(users), len(devices)))
for f in ("snapshot.json", "journal.log"):
    p = os.path.join(D, f)
    if os.path.exists(p): print("%s: %s" % (f, mb(os.path.getsize(p))))
try:
    du = shutil.disk_usage(D); print("disk free: %s of %s" % (mb(du.free), mb(du.total)))
except Exception: pass
try: print("memory:", open("/proc/meminfo").read().split("\n")[0:2])
except Exception: pass
try: print("cpus:", os.cpu_count(), " load:", open("/proc/loadavg").read().strip())
except Exception: pass

print("\n== Waiting on the server now (sent, not yet collected by every device)")
by_user = {}
for e in envs.values(): by_user.setdefault(e.get("rcpt"), []).append(e)
waiting = sorted(len(v) for v in by_user.values())
print("envelopes waiting: %d for %d people; per person p50 %d, p90 %d, max %d" % (sum(waiting), len(waiting), pct(waiting, .5), pct(waiting, .9), max(waiting or [0])))
print("their bodies: %s" % mb(sum(e.get("size", 0) for e in envs.values())))

print("\n== Each device's backlog (what is waiting for it) and how old the oldest one is")
for pf in ("ios", "android", "windows"):
    rows = []
    for d in devices.values():
        if d.get("platform") != pf: continue
        act = ts(d.get("active", "") or "")
        if not act or act < now - datetime.timedelta(days=1): continue
        mine = [e for e in by_user.get(d.get("user"), []) if e.get("seq", 0) > (d.get("cursor") or 0)]
        oldest = min((ts(e.get("created", "")) for e in mine if ts(e.get("created", ""))), default=None)
        rows.append((len(mine), (now - oldest).total_seconds() / 60 if oldest else 0))
    if rows:
        b = [r[0] for r in rows]; a = [r[1] for r in rows if r[0] > 0]
        print("%s (active today: %d): with a backlog %d; backlog p50 %d, p90 %d, max %d; oldest waiting p50 %.0f min, max %.0f min" % (
            pf, len(rows), sum(1 for x in b if x > 0), pct(b, .5), pct(b, .9), max(b), pct(a, .5) if a else 0, max(a) if a else 0))
print("\nApp versions of devices seen in the last 24 h (counts only), and how many use the new delivery (lanes):")
for pf in ("ios", "android", "windows"):
    vers, lanes = {}, 0
    for d in devices.values():
        if d.get("platform") != pf: continue
        act = ts(d.get("active", "") or "")
        if not act or act < now - datetime.timedelta(days=1): continue
        v = d.get("ver") or "?"
        vers[v] = vers.get(v, 0) + 1
        lanes += 1 if d.get("lanes") else 0
    if vers:
        print("  %s: %s; lanes %d of %d" % (pf, ", ".join("%s x%d" % kv for kv in sorted(vers.items(), key=lambda kv: -kv[1])[:8]), lanes, sum(vers.values())))
print("\nActive iPhones and PCs, one line each (no ids):")
n = 0
for d in sorted(devices.values(), key=lambda d: d.get("platform", "")):
    if d.get("platform") not in ("ios", "windows"): continue
    act = ts(d.get("active", "") or "")
    if not act or act < now - datetime.timedelta(days=2): continue
    n += 1
    mine = [e for e in by_user.get(d.get("user"), []) if e.get("seq", 0) > (d.get("cursor") or 0)]
    oldest = min((ts(e.get("created", "")) for e in mine if ts(e.get("created", ""))), default=None)
    print("  %s #%d  app %s  last seen %d min ago  backlog %d (%s)  oldest %s" % (d.get("platform"), n, d.get("ver", "?"), (now - act).total_seconds() / 60,
          len(mine), mb(sum(e.get("size", 0) for e in mine)), ("%.0f min" % ((now - oldest).total_seconds() / 60)) if oldest else "-"))
print("\nWhat is waiting, by size of one envelope:")
allsz = [e.get("size", 0) for e in envs.values()]
for lo, hi in ((0, 2048), (2048, 32768), (32768, 262144), (262144, 1048577)):
    part = [x for x in allsz if lo <= x < hi]
    print("  %7d B to %7d B: %6d envelopes, %s" % (lo, hi, len(part), mb(sum(part))))
wk = {}
for e in envs.values():
    c = e.get("conv", "") or ""
    k = "direct" if c.startswith("d_") else "group" if c.startswith("g_") else "personal" if c.startswith("s_") else "other"
    if e.get("kind") == 1: k = "key share"
    a = wk.setdefault(k, [0, 0]); a[0] += 1; a[1] += e.get("size", 0)
print("waiting by chat type:", {k: "%d (%s)" % (v[0], mb(v[1])) for k, v in wk.items()})
print("waiting, quiet copies to the sender's own devices: %d" % sum(1 for e in envs.values() if e.get("rcpt") == e.get("sndr")))
ages = sorted(((now - (ts(e.get("created", "")) or now)).total_seconds() / 3600) for e in envs.values())
print("age of what is waiting: p50 %.0f h, p90 %.0f h, max %.0f h" % (pct(ages, .5), pct(ages, .9), max(ages or [0])))
stale = sum(1 for d in devices.values() if (ts(d.get("active", "") or "") or now) < now - datetime.timedelta(days=7))
print("devices not seen for 7+ days (their share keeps envelopes on the server up to the time limit): %d" % stale)

# Why each waiting item is still here (20 Dec 2026). The server removes an item when every phone of that person
# that was seen in the last 60 days has collected it, and in any case after 30 days. Counts, sizes and days only.
print("\n== What is waiting, by the reason it is still here")
def is_bulk(e):   # the server's own rule (Envelope.isBulk)
    if e.get("kind") == 1 or e.get("loud"): return False
    if e.get("lane"): return e.get("lane") == "bulk"
    return e.get("size", 0) > 32768
def seen_at(d): return ts(d.get("active", "") or "") or now
dev_by_user = {}
for d in devices.values(): dev_by_user.setdefault(d.get("user"), []).append(d)
week, idle = now - datetime.timedelta(days=7), now - datetime.timedelta(days=60)
why, who_people, soon = {}, {}, [0, 0]
for u, es in by_user.items():
    every = dev_by_user.get(u, [])
    ds = [d for d in every if seen_at(d) >= idle]
    for e in es:
        b = is_bulk(e)
        behind = [d for d in ds if ((d.get("bulk") or 0) if (b and d.get("lanes")) else (d.get("cursor") or 0)) < e.get("seq", 0)]
        if not every: who = "a person who has never connected to this server (kept for their first sign-in)"
        elif not ds: who = "a person whose phones have all been away for 60 days or more"
        elif not behind: who = "nobody: every phone has it, it goes at the next clean-up"
        elif any(seen_at(d) >= week for d in behind): who = "a phone that opened iTeam in the last 7 days"
        elif any(seen_at(d) >= week for d in ds): who = "an unused phone of a person who is active on another phone"
        else: who = "a person who has not opened iTeam for 7 days or more"
        a = why.setdefault((who, "history and repair copies" if b else "messages and small changes"), [0, 0])
        a[0] += 1; a[1] += e.get("size", 0)
        who_people.setdefault(who, set()).add(u)
        if (now - (ts(e.get("created", "")) or now)).days >= 23: soon[0] += 1; soon[1] += e.get("size", 0)
for (who, what), (n, size) in sorted(why.items(), key=lambda kv: -kv[1][1]):
    print("  for %s: %s: %d items, %s" % (who, what, n, mb(size)))
for who, us in sorted(who_people.items(), key=lambda kv: -len(kv[1])):
    print("  people with items waiting for %s: %d" % (who, len(us)))
print("  items that pass the 30-day limit within the next 7 days and are then removed: %d, %s" % (soon[0], mb(soon[1])))

# The journal is emptied whenever the server restarts, so recent traffic is read from every envelope still known.
recent_env = [e for e in envs.values() if (ts(e.get("created", "")) or now) >= day_ago]
recent_blob = [(b or {}).get("size", 0) for b in blobs.values() if (ts((b or {}).get("created", "")) or now) >= day_ago]
print("\n== Traffic, last 24 hours (still-waiting envelopes only: those every device collected are gone)")
print("envelopes sent: %d (%s of bodies)" % (len(recent_env), mb(sum(e.get("size", 0) for e in recent_env))))
sz = [e.get("size", 0) for e in recent_env]
print("body size: p50 %d B, p90 %d B, p99 %d B, max %d B" % (pct(sz, .5), pct(sz, .9), pct(sz, .99), max(sz or [0])))
kinds = {}
for e in recent_env:
    c = e.get("conv", "") or ""
    k = "direct" if c.startswith("d_") else "group" if c.startswith("g_") else "personal" if c.startswith("s_") else "other"
    if e.get("kind") == 1: k = "key share"
    kinds[k] = kinds.get(k, 0) + 1
print("by chat type:", kinds)
print("with a notification (loud): %d, quiet: %d" % (sum(1 for e in recent_env if e.get("loud")), sum(1 for e in recent_env if not e.get("loud"))))
echo = sum(1 for e in recent_env if e.get("rcpt") == e.get("sndr"))
print("copies to the sender's own other devices: %d" % echo)
# Fan-out: one change sent to many people = many envelopes with the same sender, chat and second.
groups = {}
for e in recent_env:
    groups.setdefault((e.get("sndr"), e.get("conv"), (e.get("created") or "")[:19]), []).append(e)
fan = sorted(len(v) for v in groups.values())
print("one send = envelopes: p50 %d, p90 %d, max %d (from %d sends)" % (pct(fan, .5), pct(fan, .9), max(fan or [0]), len(fan)))
# Bursts: most envelopes one sender made within one minute.
per_min = {}
for e in recent_env:
    per_min[(e.get("sndr"), (e.get("created") or "")[:16])] = per_min.get((e.get("sndr"), (e.get("created") or "")[:16]), 0) + 1
bursts = sorted(per_min.values(), reverse=True)[:8]
print("biggest one-minute bursts from one person:", bursts)
src = {}
for e in recent_env:
    k = ("android/pc" if (e.get("sndr") or "").startswith("u_") else "iphone") + (" big(>32KB)" if e.get("size", 0) > 32768 else " small")
    a = src.setdefault(k, [0, 0]); a[0] += 1; a[1] += e.get("size", 0)
print("by sender's device and size:", {k: "%d (%s)" % (v[0], mb(v[1])) for k, v in sorted(src.items())})
big_rcpt = {}
for e in recent_env:
    if e.get("size", 0) > 32768: big_rcpt[e.get("rcpt")] = big_rcpt.get(e.get("rcpt"), 0) + 1
print("big envelopes (>32 KB) went to %d people; the top 5 got: %s" % (len(big_rcpt), sorted(big_rcpt.values(), reverse=True)[:5]))
hours = {}
for e in recent_env:
    h = (e.get("created") or "")[11:13]; hours[h] = hours.get(h, 0) + 1
print("per hour (UTC):", dict(sorted(hours.items())))
print("collected (acks) in 24 h: %d" % len(acks))

print("\n== Files (photos, documents), last 24 hours")
print("uploaded: %d files, %s; size p50 %s, p90 %s, max %s" % (len(recent_blob), mb(sum(recent_blob)), mb(pct(recent_blob, .5)), mb(pct(recent_blob, .9)), mb(max(recent_blob or [0]))))
print("files kept on the server: %d, %s" % (len(blobs), mb(sum((b or {}).get("size", 0) for b in blobs.values()))))

print("\n== Disk speed: 100 small writes, each forced to disk (as the server does for every message)")
p = "/var/tmp/iteam-speedcheck.tmp"
try:
    t0 = time.time()
    with open(p, "wb") as f:
        for i in range(100):
            f.write(b"x" * 1024); f.flush(); os.fsync(f.fileno())
    dt = (time.time() - t0) / 100 * 1000
    print("one forced write: %.1f ms on average" % dt)
finally:
    try: os.remove(p)
    except Exception: pass

print("\n== Server log, last 24 hours (patterns with ids removed)")
try:
    L = subprocess.run(["journalctl", "-u", "iteam-relay", "--since", "24 hours ago", "--no-pager", "-o", "cat"], capture_output=True, text=True, timeout=60).stdout.splitlines()
    print("log lines: %d" % len(L))
    pat = {}
    for l in L:
        l = re.sub(r"u_[A-Za-z0-9_-]+|[0-9a-f]{16,}|[A-Za-z0-9_-]{24,}|\d+(\.\d+)?", "#", l)
        l = re.sub(r"/[^\s:]+", "#path", l)
        pat[l[:110]] = pat.get(l[:110], 0) + 1
    for k, v in sorted(pat.items(), key=lambda x: -x[1])[:15]:
        print("%6d  %s" % (v, k))
except Exception as e:
    print("log unreadable:", type(e).__name__)

# Speed figures the server keeps itself (19 Dec 2026): waits per lane, pushes, rate-limit refusals. Counts only.
print("\n== speed.json (waits in seconds; counts since the server started)")
try:
    with open(os.path.join(D, "speed.json")) as f:
        sp = json.load(f)
    for lane in ("live", "bulk"):
        w = sp.get("waitSeconds", {}).get(lane, {})
        if w.get("n"):
            print("%-5s n=%d  p50=%.1f  p90=%.1f  p95=%.1f  max=%.1f" % (lane, w["n"], w["p50"], w["p90"], w["p95"], w["max"]))
        else:
            print("%-5s no items collected yet" % lane)
    print("pushes:", sp.get("pushes"), " refused (429):", sp.get("refused429"), " since:", sp.get("since"))
except FileNotFoundError:
    print("not written yet (the server writes it every 5 minutes)")
except Exception as e:
    print("unreadable:", type(e).__name__)
