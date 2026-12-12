"""Uploads the Apple Watch screenshots in shots/ to the App Store version VERSION (display type chosen by pixel size)."""
import os, glob, struct, hashlib, time, json, jwt, requests
E = os.environ
API = "https://api.appstoreconnect.apple.com/v1"
def tok():
    k = open(E["ASC_KEY_PATH"]).read(); n = int(time.time())
    return jwt.encode({"iss": E["ASC_ISSUER_ID"], "iat": n, "exp": n + 1100, "aud": "appstoreconnect-v1"}, k, algorithm="ES256", headers={"kid": E["ASC_KEY_ID"], "typ": "JWT"})
def call(m, p, b=None):
    r = requests.request(m, p if p.startswith("http") else API + p, headers={"Authorization": f"Bearer {tok()}", "Content-Type": "application/json"}, data=json.dumps(b) if b is not None else None)
    if r.status_code >= 300: print(f"::warning title=api::{m} {p.split('?')[0]} → {r.status_code}: {r.text[:500]}"); return None
    return r.json() if r.text else {}
def size(f):
    with open(f, "rb") as h: h.read(16); return struct.unpack(">II", h.read(8))
TYPES = {(410, 502): "APP_WATCH_ULTRA", (422, 514): "APP_WATCH_ULTRA", (416, 496): "APP_WATCH_SERIES_10", (374, 446): "APP_WATCH_SERIES_10",
         (396, 484): "APP_WATCH_SERIES_7", (352, 430): "APP_WATCH_SERIES_7", (368, 448): "APP_WATCH_SERIES_4", (324, 394): "APP_WATCH_SERIES_4",
         (312, 390): "APP_WATCH_SERIES_3", (272, 340): "APP_WATCH_SERIES_3"}
aid = call("GET", "/apps?filter[bundleId]=com.jondhale.iteam")["data"][0]["id"]
# A draft review submission (not sent) locks the version's screenshots: take the version out of the draft first.
for d in (call("GET", f"/reviewSubmissions?filter[app]={aid}&filter[platform]=IOS&filter[state]=READY_FOR_REVIEW") or {}).get("data", []):
    for it in (call("GET", f"/reviewSubmissions/{d['id']}/items") or {}).get("data", []):
        if call("DELETE", f"/reviewSubmissionItems/{it['id']}") is not None: print(f"::notice title=draft::removed item {it['id']} from draft submission {d['id']}")
v = next(x for x in call("GET", f"/apps/{aid}/appStoreVersions?filter[platform]=IOS&limit=20")["data"] if x["attributes"]["versionString"] == E["VERSION"])
locs = call("GET", f"/appStoreVersions/{v['id']}/appStoreVersionLocalizations")["data"]
for loc in locs:
    lid = loc["id"]
    sets = call("GET", f"/appStoreVersionLocalizations/{lid}/appScreenshotSets")["data"]
    for f in sorted(glob.glob("shots/*.png")):
        w, h = size(f); disp = TYPES.get((w, h))
        print(f"::notice title=shot::{f} {w}x{h} → {disp} ({loc['attributes']['locale']})")
        if not disp: continue
        s = next((x for x in sets if x["attributes"]["screenshotDisplayType"] == disp), None)
        if s:
            for old in call("GET", f"/appScreenshotSets/{s['id']}/appScreenshots")["data"]: call("DELETE", f"/appScreenshots/{old['id']}")
        else:
            s = call("POST", "/appScreenshotSets", {"data": {"type": "appScreenshotSets", "attributes": {"screenshotDisplayType": disp},
                     "relationships": {"appStoreVersionLocalization": {"data": {"type": "appStoreVersionLocalizations", "id": lid}}}}})["data"]; sets.append(s)
        data = open(f, "rb").read()
        r = call("POST", "/appScreenshots", {"data": {"type": "appScreenshots", "attributes": {"fileName": os.path.basename(f), "fileSize": len(data)},
                 "relationships": {"appScreenshotSet": {"data": {"type": "appScreenshotSets", "id": s["id"]}}}}})
        if not r: continue
        for op in r["data"]["attributes"]["uploadOperations"]:
            hdr = {x["name"]: x["value"] for x in op.get("requestHeaders", [])}
            requests.request(op["method"], op["url"], headers=hdr, data=data[op["offset"]: op["offset"] + op["length"]]).raise_for_status()
        call("PATCH", f"/appScreenshots/{r['data']['id']}", {"data": {"type": "appScreenshots", "id": r["data"]["id"], "attributes": {"uploaded": True, "sourceFileChecksum": hashlib.md5(data).hexdigest()}}})
        print(f"::notice title=uploaded::{disp}")
