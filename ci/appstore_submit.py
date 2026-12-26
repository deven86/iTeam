"""Submits the prepared iTeam App Store version for App Review (reuses an open draft submission)."""
import os, time, json, jwt, requests
E = os.environ; API = "https://api.appstoreconnect.apple.com/v1"
def tok():
    k = open(E["ASC_KEY_PATH"]).read(); n = int(time.time())
    return jwt.encode({"iss": E["ASC_ISSUER_ID"], "iat": n, "exp": n + 1100, "aud": "appstoreconnect-v1"}, k, algorithm="ES256", headers={"kid": E["ASC_KEY_ID"], "typ": "JWT"})
def call(m, p, body=None, ok=(200, 201, 204)):
    r = requests.request(m, API + p, headers={"Authorization": f"Bearer {tok()}", "Content-Type": "application/json"}, data=json.dumps(body) if body else None)
    if r.status_code not in ok:
        print(f"::error title={m} {p.split('?')[0]}::{r.status_code}"); print(r.text[:3000]); return None
    return r.json() if r.text else {}
aid = call("GET", "/apps?filter[bundleId]=com.jondhale.iteam")["data"][0]["id"]
vers = call("GET", f"/apps/{aid}/appStoreVersions?filter[platform]=IOS&limit=20")["data"]
v = next((x for x in vers if x["attributes"]["versionString"] == E["VERSION"]), None)
if v is None and E.get("ACTION") != "list":
    # The version does not exist yet: make it. MANUAL release = after approval it waits for him to press Release.
    made = call("POST", "/appStoreVersions", {"data": {"type": "appStoreVersions",
        "attributes": {"platform": "IOS", "versionString": E["VERSION"], "releaseType": "MANUAL"},
        "relationships": {"app": {"data": {"type": "apps", "id": aid}}}}})
    if made is None: raise SystemExit(1)
    v = made["data"]; print("::notice title=Version::" + E["VERSION"] + " created (manual release)")
    # The reviewer's contact and notes: copied from the version that is live.
    live = next((x for x in vers if x["attributes"]["appStoreState"] == "READY_FOR_SALE"), None)
    old = call("GET", f"/appStoreVersions/{live['id']}/appStoreReviewDetail") if live else None
    if old and old.get("data"):
        at = {k: val for k, val in old["data"]["attributes"].items() if val is not None}
        if call("POST", "/appStoreReviewDetails", {"data": {"type": "appStoreReviewDetails", "attributes": at,
                "relationships": {"appStoreVersion": {"data": {"type": "appStoreVersions", "id": v["id"]}}}}}, ok=(200, 201, 204, 409)) is None:
            print("::warning title=Review notes::could not copy the reviewer contact and notes")
if v is None: print("::notice title=Version::" + E["VERSION"] + " does not exist yet"); raise SystemExit(0)
vid = v["id"]; print("version state:", v["attributes"]["appStoreState"])
if E.get("ACTION") == "cancel":
    # An approved version that waits for "Release" is taken back ("Cancel this release"), so a newer build can take its
    # place. Nothing that is live in the App Store changes.
    if v["attributes"]["appStoreState"] != "PENDING_DEVELOPER_RELEASE":
        print("::notice title=Nothing to cancel::" + v["attributes"]["appStoreState"]); raise SystemExit(0)
    sub = call("GET", f"/appStoreVersions/{vid}/appStoreVersionSubmission")
    if not sub or not sub.get("data"): print("::error title=Cancel::no submission found on this version"); raise SystemExit(1)
    if call("DELETE", f"/appStoreVersionSubmissions/{sub['data']['id']}") is None: raise SystemExit(1)
    time.sleep(8)
    print("::notice title=CANCELLED::" + E["VERSION"] + " is now " + call("GET", f"/appStoreVersions/{vid}")["data"]["attributes"]["appStoreState"]); raise SystemExit(0)
# What's New, in every language of the listing, while the version can still be edited.
if E.get("ACTION") != "list" and v["attributes"]["appStoreState"] in ("PREPARE_FOR_SUBMISSION", "DEVELOPER_REJECTED", "REJECTED", "METADATA_REJECTED", "INVALID_BINARY"):
    new = open("appstore/whats_new.txt").read().strip()
    for loc in call("GET", f"/appStoreVersions/{vid}/appStoreVersionLocalizations")["data"]:
        if call("PATCH", f"/appStoreVersionLocalizations/{loc['id']}", {"data": {"type": "appStoreVersionLocalizations", "id": loc["id"],
                "attributes": {"whatsNew": new}}}) is None: raise SystemExit(1)
        print("::notice title=What's New::set for " + loc["attributes"]["locale"])
    if v["attributes"].get("releaseType") != "MANUAL":
        call("PATCH", f"/appStoreVersions/{vid}", {"data": {"type": "appStoreVersions", "id": vid, "attributes": {"releaseType": "MANUAL"}}})
if E.get("ACTION") == "list":
    for st in ("READY_FOR_REVIEW", "WAITING_FOR_REVIEW", "IN_REVIEW", "UNRESOLVED_ISSUES", "CANCELING", "COMPLETING"):
        for d in call("GET", f"/reviewSubmissions?filter[app]={aid}&filter[platform]=IOS&filter[state]={st}")["data"]:
            items = call("GET", f"/reviewSubmissions/{d['id']}/items")
            kinds = []
            for it in items.get("data", []):
                rel = it.get("relationships", {})
                k = [n for n, r in rel.items() if isinstance(r, dict) and r.get("data")]
                kinds.append((",".join(k) or "?") + ":" + it["attributes"].get("state", ""))
            print(f"::notice title=Submission {st}::{d['id']} submitted={d['attributes'].get('submittedDate')} items={kinds}")
    raise SystemExit(0)
# Attach a processed build of this version (a rejected version still points at the old build): the build number given
# in BUILD, or else the newest. ACTION=attach stops after this (nothing is sent to Apple for review).
want = (E.get("BUILD") or "").strip()
blds = call("GET", f"/builds?filter[app]={aid}&filter[preReleaseVersion.version]={E['VERSION']}&filter[processingState]=VALID&sort=-uploadedDate&limit=1"
            + (f"&filter[version]={want}" if want else ""))["data"]
if want and not blds:
    print(f"::error title=Build::build {want} of {E['VERSION']} was not found (or is still processing)"); raise SystemExit(1)
if blds:
    b = blds[0]
    if call("PATCH", f"/appStoreVersions/{vid}/relationships/build", {"data": {"type": "builds", "id": b["id"]}}) is None: raise SystemExit(1)
    print("::notice title=Build::" + b["attributes"]["version"] + " attached to " + E["VERSION"])
else:
    print("::warning title=Build::no processed build found for " + E["VERSION"])
if E.get("ACTION") == "attach": raise SystemExit(0)
# Reuse an open submission: a draft, or the rejected one waiting for an answer (Apple allows only one open).
subs = []
for st in ("READY_FOR_REVIEW", "UNRESOLVED_ISSUES"):
    subs = call("GET", f"/reviewSubmissions?filter[app]={aid}&filter[platform]=IOS&filter[state]={st}")["data"]
    if subs: print("using submission in state", st); break
sid = subs[0]["id"] if subs else call("POST", "/reviewSubmissions", {"data": {"type": "reviewSubmissions", "attributes": {"platform": "IOS"},
      "relationships": {"app": {"data": {"type": "apps", "id": aid}}}}})["data"]["id"]
items = call("GET", f"/reviewSubmissions/{sid}/items")["data"]
if not items:
    if call("POST", "/reviewSubmissionItems", {"data": {"type": "reviewSubmissionItems", "relationships": {
            "reviewSubmission": {"data": {"type": "reviewSubmissions", "id": sid}},
            "appStoreVersion": {"data": {"type": "appStoreVersions", "id": vid}}}}}) is None: raise SystemExit(1)
if call("PATCH", f"/reviewSubmissions/{sid}", {"data": {"type": "reviewSubmissions", "id": sid, "attributes": {"submitted": True}}}) is None: raise SystemExit(1)
time.sleep(5)
print("::notice title=SUBMITTED::" + call("GET", f"/appStoreVersions/{vid}")["data"]["attributes"]["appStoreState"])
