"""List (MODE=inspect) or tidy (MODE=apply) App Store review submissions for iTeam Chat.
apply: cancels the old rejected submission and every draft except the one holding the most in-app purchases,
then adds version VERSION and the remaining in-app purchases to that draft. Never submits."""
import os, time, base64, json, jwt, requests
raw = os.environ["P8"]
key = raw if "BEGIN PRIVATE KEY" in raw else base64.b64decode("".join(raw.split())).decode()
tok = jwt.encode({"iss": os.environ["ASC_ISSUER_ID"], "iat": int(time.time()), "exp": int(time.time()) + 1100, "aud": "appstoreconnect-v1"},
                 key, algorithm="ES256", headers={"kid": os.environ["ASC_KEY_ID"], "typ": "JWT"})
H = {"Authorization": "Bearer " + tok, "Content-Type": "application/json"}
B = "https://api.appstoreconnect.apple.com/v1"
MODE = os.environ.get("MODE", "inspect"); VERSION = os.environ.get("VERSION", "1.0.3")

def call(m, u, body=None, **p):
    r = requests.request(m, u if u.startswith("http") else B + u, headers=H, params=p, data=json.dumps(body) if body else None)
    if not r.ok: print(f"ERR {m} {u} {r.status_code} {r.text[:600]}")
    return r.json() if r.ok and r.text else {}

app = call("GET", "/apps", **{"filter[bundleId]": "com.jondhale.iteam"})["data"][0]["id"]
subs = call("GET", "/reviewSubmissions", **{"filter[app]": app, "filter[platform]": "IOS", "limit": 20})["data"]
def items(sid):
    out = []
    for it in call("GET", f"/reviewSubmissions/{sid}/items", limit=50, include="appStoreVersion").get("data", []):
        rel = {k: v.get("data") for k, v in it.get("relationships", {}).items() if isinstance(v, dict) and v.get("data")}
        out.append((it["id"], it["attributes"].get("state"), rel))
    return out
open_subs = []
for s in subs:
    st = s["attributes"].get("state")
    if st in ("COMPLETE", "CANCELING"): continue
    its = items(s["id"]); open_subs.append((s, its))
    print(f"SUB {s['id']} state={st} submitted={s['attributes'].get('submittedDate')} items={len(its)}")
    for i in its: print("   ", i[1], {k: (v.get('type'), v.get('id')) for k, v in i[2].items()})
vers = call("GET", f"/apps/{app}/appStoreVersions", **{"filter[versionString]": VERSION, "filter[platform]": "IOS"})["data"]
print("VERSION", [(v["id"], v["attributes"]["appStoreState"]) for v in vers])
if MODE == "withdraw":
    # Takes the version out of Apple's queue (Waiting for Review) so its build and purchases can be changed. Never submits.
    for s_, its in open_subs:
        if s_["attributes"]["state"] in ("WAITING_FOR_REVIEW", "UNRESOLVED_ISSUES"):
            print("withdraw", s_["id"], s_["attributes"]["state"])
            call("PATCH", f"/reviewSubmissions/{s_['id']}", {"data": {"type": "reviewSubmissions", "id": s_["id"], "attributes": {"canceled": True}}})
    time.sleep(25)
    for s_ in call("GET", "/reviewSubmissions", **{"filter[app]": app, "filter[platform]": "IOS", "limit": 20})["data"]:
        if s_["attributes"].get("state") != "COMPLETE": print("NOW", s_["id"], s_["attributes"].get("state"))
    print("VERSION NOW", [(v["id"], v["attributes"]["appStoreState"]) for v in call("GET", f"/apps/{app}/appStoreVersions", **{"filter[versionString]": VERSION, "filter[platform]": "IOS"})["data"]])
    raise SystemExit
if MODE != "apply": raise SystemExit

# ---- apply
vid = vers[0]["id"]
drafts = [(s, its) for s, its in open_subs if s["attributes"]["state"] == "READY_FOR_REVIEW"]
keep = max(drafts, key=lambda x: len(x[1]))[0] if drafts else None
for s, its in open_subs:
    st = s["attributes"]["state"]
    has_version = any(rel.get("appStoreVersion", {}).get("id") == vid for _, _, rel in its)
    if st == "UNRESOLVED_ISSUES" and has_version:
        print("cancel rejected submission", s["id"])
        call("PATCH", f"/reviewSubmissions/{s['id']}", {"data": {"type": "reviewSubmissions", "id": s["id"], "attributes": {"canceled": True}}})
    elif st == "READY_FOR_REVIEW" and keep and s["id"] != keep["id"]:
        print("cancel extra draft", s["id"], "items", len(its))
        call("PATCH", f"/reviewSubmissions/{s['id']}", {"data": {"type": "reviewSubmissions", "id": s["id"], "attributes": {"canceled": True}}})
time.sleep(8)
if keep:
    r = call("POST", "/reviewSubmissionItems", {"data": {"type": "reviewSubmissionItems",
        "relationships": {"reviewSubmission": {"data": {"type": "reviewSubmissions", "id": keep["id"]}},
                          "appStoreVersion": {"data": {"type": "appStoreVersions", "id": vid}}}}})
    print("version added to draft", keep["id"], "ok" if r else "FAILED")
for s in call("GET", "/reviewSubmissions", **{"filter[app]": app, "filter[platform]": "IOS", "limit": 20})["data"]:
    st = s["attributes"].get("state")
    if st != "COMPLETE": print("NOW", s["id"], st, len(items(s["id"])), "items")
