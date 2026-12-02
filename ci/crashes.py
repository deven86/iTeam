#!/usr/bin/env python3
"""Prints recent TestFlight crash reports (sent by testers) with the crashing thread, so crashes can be fixed."""
import os, time, jwt, requests
E = os.environ
def tok():
    k = open(E["ASC_KEY_PATH"]).read(); n = int(time.time())
    return jwt.encode({"iss": E["ASC_ISSUER_ID"], "iat": n, "exp": n + 1100, "aud": "appstoreconnect-v1"}, k, algorithm="ES256", headers={"kid": E["ASC_KEY_ID"], "typ": "JWT"})
def get(p):
    r = requests.get("https://api.appstoreconnect.apple.com" + p, headers={"Authorization": "Bearer " + tok()})
    print("GET", p.split("?")[0], r.status_code)
    return r.json() if r.ok else {}
app = get("/v1/apps?filter[bundleId]=com.jondhale.iteam")["data"][0]["id"]
subs = get(f"/v1/apps/{app}/betaFeedbackCrashSubmissions?limit=8&sort=-createdDate").get("data", [])
print("crash submissions:", len(subs))
for s in subs:
    a = s["attributes"]
    print("=" * 60); print(a.get("createdDate"), a.get("deviceModel"), a.get("osVersion"), "build", a.get("buildBundleId"), a.get("comment"))
    log = get(f"/v1/betaFeedbackCrashSubmissions/{s['id']}/crashLog").get("data", {}).get("attributes", {}).get("logText", "")
    lines = log.splitlines()
    for l in lines[:40]:
        if l.startswith(("Version", "Code Type", "OS Version", "Date/Time", "Launch Time", "Incident")): print(l)
    app_frames = [l for l in lines if " iTeam " in l or "\tiTeam" in l or l.split()[1:2] == ["iTeam"]]
    if app_frames: print("APP FRAMES:"); print("\n".join(app_frames[:25]))
    for l in lines:
        if "breadcrumb" in l.lower() or "📈" in l: print(l)
    for i, l in enumerate(lines):
        if l.startswith(("Exception Type", "Exception Reason", "Termination Reason", "Crashed Thread")) or "Triggered by Thread" in l: print(l)
    for i, l in enumerate(lines):
        if "Crashed:" in l:
            print("\n".join(lines[i:i + 28])); break

# Apple's own diagnostics per build (no tester action needed): hangs, launches, disk writes — with stack trees.
print("\n" + "#" * 60 + "\nDIAGNOSTICS (hangs etc.) for recent builds")
builds = get(f"/v1/builds?filter[app]={app}&sort=-uploadedDate&limit=6&fields[builds]=version,uploadedDate").get("data", [])
for b in builds:
    v = b["attributes"].get("version")
    for kind in ("HANGS", "LAUNCHES", "DISK_WRITES"):
        sigs = get(f"/v1/builds/{b['id']}/diagnosticSignatures?filter[diagnosticType]={kind}&limit=5").get("data", [])
        for sg in sigs:
            at = sg["attributes"]
            print("=" * 60); print("build", v, kind, "weight", at.get("weight"), "|", at.get("signature"))
            logs = get(f"/v1/diagnosticSignatures/{sg['id']}/logs?limit=1")
            for prod in (logs.get("productData") or [])[:1]:
                for dl in (prod.get("diagnosticLogs") or [])[:1]:
                    meta = dl.get("diagnosticMetaData", {})
                    print("device", meta.get("deviceType"), "os", meta.get("osVersion"), "event", meta.get("event"), "duration", meta.get("eventDuration"))
                    def walk(frames, depth=0, out=[]):
                        for f in frames or []:
                            if len(out) > 40: return out
                            out.append("  " * min(depth, 12) + f"{f.get('binaryName', '?')}  {f.get('symbol') or hex(f.get('rawFrame', 0) or 0)}  {(f.get('fileName') or '')}:{f.get('lineNumber') or ''}")
                            walk(f.get("subFrames"), depth + 1, out)
                        return out
                    for tree in (dl.get("callStackTree") or [])[:1]:
                        for cs in (tree.get("callStacks") or [])[:1]:
                            print("\n".join(walk(cs.get("callStackRootFrames"), 0, [])))
