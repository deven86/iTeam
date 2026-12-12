"""Shows (and with GC_ENABLE=no|yes changes) Game Center on the App Store version VERSION."""
import os, time, json, jwt, requests
E = os.environ
API = "https://api.appstoreconnect.apple.com/v1"
def tok():
    k = open(E["ASC_KEY_PATH"]).read(); n = int(time.time())
    return jwt.encode({"iss": E["ASC_ISSUER_ID"], "iat": n, "exp": n + 1100, "aud": "appstoreconnect-v1"}, k, algorithm="ES256", headers={"kid": E["ASC_KEY_ID"], "typ": "JWT"})
def call(m, p, b=None):
    r = requests.request(m, p if p.startswith("http") else API + p, headers={"Authorization": f"Bearer {tok()}", "Content-Type": "application/json"}, data=json.dumps(b) if b is not None else None)
    print(f"::notice title={m}::{p.split('?')[0]} → {r.status_code} {r.text[:400] if r.status_code >= 300 else ''}")
    return r.json() if r.status_code < 300 and r.text else None
aid = call("GET", "/apps?filter[bundleId]=com.jondhale.iteam")["data"][0]["id"]
v = next(x for x in call("GET", f"/apps/{aid}/appStoreVersions?filter[platform]=IOS&limit=20")["data"] if x["attributes"]["versionString"] == E["VERSION"])
g = call("GET", f"/appStoreVersions/{v['id']}/gameCenterAppVersion")
gid = (g or {}).get("data", {}) and g["data"]["id"]
print(f"::notice title=gc::{json.dumps((g or {}).get('data'))[:400]}")
want = E.get("GC_ENABLE", "")
if gid and want in ("yes", "no"):
    call("PATCH", f"/gameCenterAppVersions/{gid}", {"data": {"type": "gameCenterAppVersions", "id": gid, "attributes": {"enabled": want == "yes"}}})
    if want == "no":
        call("DELETE", f"/appStoreVersions/{v['id']}/relationships/gameCenterAppVersion")
        call("PATCH", f"/appStoreVersions/{v['id']}/relationships/gameCenterAppVersion", {"data": None})
