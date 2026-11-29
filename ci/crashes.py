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
    for i, l in enumerate(lines):
        if l.startswith(("Exception Type", "Exception Reason", "Termination Reason", "Crashed Thread")) or "Triggered by Thread" in l: print(l)
    for i, l in enumerate(lines):
        if "Crashed:" in l:
            print("\n".join(lines[i:i + 28])); break
