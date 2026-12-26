"""Creates the paid chat-theme in-app purchases (non-consumable) in App Store Connect:
name, product ID, English text, India price (other countries follow Apple's equalisation),
availability, review screenshot and review note, then submits each for review (SUBMIT=yes).
Safe to run again: anything that already exists is kept."""
import os, sys, time, json, hashlib, jwt, requests
E = os.environ
API = "https://api.appstoreconnect.apple.com"
THEMES = [  # id slug, name, tier
    ("moonlake", "Moonlit Lake", "simple"), ("marinedrive", "Marine Drive Night", "simple"), ("teagarden", "Tea Garden Hills", "simple"), ("origami", "Origami Cranes", "simple"),
    ("marble", "Black Marble & Gold", "premium"), ("jetsunset", "Private Jet Sunset", "premium"), ("champagne", "Champagne Toast", "premium"), ("yacht", "Midnight Yacht", "premium"),
    ("emerald", "Emerald Baguette", "diamond"), ("diamond", "Diamond Solitaire", "diamond"), ("ruby", "Ruby Heart", "diamond"), ("goldbars", "24K Gold Bars", "diamond"),
    ("loom", "Loom", "loom")]          # the whole-app look (26 Dec 2026), ₹1,000 or the nearest price Apple has
if E.get("ONLY"): THEMES = [t for t in THEMES if t[0] in E["ONLY"].split(",")]
PRICE = {"loom": "1000.0", "simple": "49.0", "premium": "99.0", "diamond": "499.0"}
NOTE = {"loom": "A look for the whole app. Open Settings → Appearance, tap Loom and buy. Today, Chats, Tasks and every other screen then use it. Once, non-consumable."}
DESC = {"loom": "A look for the whole app. Yours forever.", "simple": "Chat card theme. Yours forever.", "premium": "Luxury chat card theme. Yours forever.", "diamond": "Diamond chat card theme with sparkle."}

def tok():
    raw = E["P8"]; k = raw if "BEGIN PRIVATE KEY" in raw else __import__("base64").b64decode("".join(raw.split())).decode(); n = int(time.time())
    return jwt.encode({"iss": E["ASC_ISSUER_ID"], "iat": n, "exp": n + 1100, "aud": "appstoreconnect-v1"}, k, algorithm="ES256", headers={"kid": E["ASC_KEY_ID"], "typ": "JWT"})
def call(m, path, body=None, ok=(200, 201, 204)):
    r = requests.request(m, API + path, headers={"Authorization": "Bearer " + tok(), "Content-Type": "application/json"}, data=json.dumps(body) if body else None)
    if r.status_code not in ok:
        print(f"::warning title={m} {path.split('?')[0]}::{r.status_code} {r.text[:600]}"); return None
    return r.json() if r.text else {}
def note(t, m): print(f"::notice title={t}::{m}")

app = call("GET", "/v1/apps?filter[bundleId]=com.jondhale.iteam")["data"][0]["id"]
existing = {x["attributes"]["productId"]: x for x in (call("GET", f"/v1/apps/{app}/inAppPurchasesV2?limit=200") or {"data": []})["data"]}
terr = [t["id"] for t in call("GET", "/v1/territories?limit=200")["data"] if t["id"] != "CHN"]

for slug, name, tier in THEMES:
    pid = f"com.jondhale.iteam.theme.{slug}"
    iap = existing.get(pid)
    if not iap:
        iap = call("POST", "/v2/inAppPurchases", {"data": {"type": "inAppPurchases", "attributes": {
            "name": name, "productId": pid, "inAppPurchaseType": "NON_CONSUMABLE", "familySharable": False,
            "reviewNote": NOTE.get(tier) or "Chat card theme. Open Settings → Rewards → Premium themes, tap this theme and buy. It then shows on your chat card for everyone."},
            "relationships": {"app": {"data": {"type": "apps", "id": app}}}}})
        if not iap: continue
        iap = iap["data"]; note("created", pid)
    iid = iap["id"]
    # English name + description
    locs = (call("GET", f"/v2/inAppPurchases/{iid}/inAppPurchaseLocalizations") or {"data": []})["data"]
    if not locs:
        call("POST", "/v1/inAppPurchaseLocalizations", {"data": {"type": "inAppPurchaseLocalizations", "attributes": {"locale": "en-US", "name": name, "description": DESC[tier]},
             "relationships": {"inAppPurchaseV2": {"data": {"type": "inAppPurchases", "id": iid}}}}})
    # Price (India base; Apple sets the other countries)
    pps = (call("GET", f"/v2/inAppPurchases/{iid}/pricePoints?filter[territory]=IND&limit=8000") or {"data": []})["data"]
    pp = next((p for p in pps if p["attributes"]["customerPrice"] in (PRICE[tier], PRICE[tier].rstrip("0").rstrip("."))), None)
    if not pp and tier == "loom" and pps:      # Apple has fixed price steps: the nearest one
        pp = min(pps, key=lambda p: abs(float(p["attributes"]["customerPrice"]) - 1000)); PRICE[tier] = pp["attributes"]["customerPrice"]
    if pp:
        call("POST", "/v1/inAppPurchasePriceSchedules", {"data": {"type": "inAppPurchasePriceSchedules", "relationships": {
            "inAppPurchase": {"data": {"type": "inAppPurchases", "id": iid}}, "baseTerritory": {"data": {"type": "territories", "id": "IND"}},
            "manualPrices": {"data": [{"type": "inAppPurchasePrices", "id": "${p1}"}]}}},
            "included": [{"type": "inAppPurchasePrices", "id": "${p1}", "attributes": {"startDate": None},
                          "relationships": {"inAppPurchasePricePoint": {"data": {"type": "inAppPurchasePricePoints", "id": pp["id"]}}}}]})
        note("price", f"{pid} ₹{PRICE[tier]}")
    else:
        print(f"::warning title=price::no ₹{PRICE[tier]} price point for {pid}; nearest: {sorted({p['attributes']['customerPrice'] for p in pps})[:12]}")
    # Availability
    call("POST", "/v1/inAppPurchaseAvailabilities", {"data": {"type": "inAppPurchaseAvailabilities", "attributes": {"availableInNewTerritories": True}, "relationships": {
        "inAppPurchase": {"data": {"type": "inAppPurchases", "id": iid}}, "availableTerritories": {"data": [{"type": "territories", "id": t} for t in terr]}}}}, ok=(200, 201, 204, 409))
    # Review screenshot
    shot = call("GET", f"/v2/inAppPurchases/{iid}/appStoreReviewScreenshot")
    if not (shot and shot.get("data")):
        f = f"appstore/iap/{tier}.png"; data = open(f, "rb").read()
        res = call("POST", "/v1/inAppPurchaseAppStoreReviewScreenshots", {"data": {"type": "inAppPurchaseAppStoreReviewScreenshots",
              "attributes": {"fileName": f"{slug}.png", "fileSize": len(data)}, "relationships": {"inAppPurchaseV2": {"data": {"type": "inAppPurchases", "id": iid}}}}})
        if res:
            sid = res["data"]["id"]
            for op in res["data"]["attributes"]["uploadOperations"]:
                requests.request(op["method"], op["url"], headers={h["name"]: h["value"] for h in op["requestHeaders"]}, data=data[op["offset"]:op["offset"] + op["length"]])
            call("PATCH", f"/v1/inAppPurchaseAppStoreReviewScreenshots/{sid}", {"data": {"type": "inAppPurchaseAppStoreReviewScreenshots", "id": sid,
                 "attributes": {"uploaded": True, "sourceFileChecksum": hashlib.md5(data).hexdigest()}}})
    time.sleep(2)
    st = call("GET", f"/v2/inAppPurchases/{iid}")
    state = st["data"]["attributes"].get("state") if st else "?"
    note("state", f"{pid}: {state}")
    if E.get("SUBMIT") == "yes" and state == "READY_TO_SUBMIT":
        r = call("POST", "/v1/inAppPurchaseSubmissions", {"data": {"type": "inAppPurchaseSubmissions", "relationships": {"inAppPurchaseV2": {"data": {"type": "inAppPurchases", "id": iid}}}}})
        note("submitted" if r else "not submitted", pid)
