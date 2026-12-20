import CloudKit
import Foundation
import CryptoKit
import AuthenticationServices
import UIKit

/// iTeam's own server (relay.iteamchat.in). Since 19 Dec 2026 it carries messages and files for everyone on it,
/// iPhone people included; iCloud is only the fallback for people who have never connected to it.
/// The iPhone keeps its existing iTeam ID on the relay, proven with its identity key.
/// Everything sent is already end-to-end encrypted on this phone.
@MainActor
final class RelayClient {
    static let shared = RelayClient()
    static let base = URL(string: "https://relay.iteamchat.in")!

    enum RelayError: LocalizedError {
        case server(String), signIn
        var errorDescription: String? {
            switch self {
            case .server(let m): m
            case .signIn: "Apple sign-in didn't finish"
            }
        }
    }

    private let defaults = UserDefaults.standard
    /// Read from the Keychain once, then kept in memory (Keychain reads on the screen thread can stall).
    private var cachedToken: String?
    private var token: String {
        get {
            if let t = cachedToken { return t }
            let t = Keychain.get("relay.token").flatMap { String(data: $0, encoding: .utf8) } ?? ""
            cachedToken = t
            return t
        }
        set {
            cachedToken = newValue
            if newValue.isEmpty { Keychain.delete("relay.token") }
            else { _ = Keychain.set(Data(newValue.utf8), account: "relay.token", sync: false) }
        }
    }
    private var deviceID: String {
        if let d = defaults.string(forKey: "relay.device") { return d }
        let d = UUID().uuidString; defaults.set(d, forKey: "relay.device"); return d
    }
    private var seq: Int64 {
        get { Int64(defaults.integer(forKey: "relay.seq")) }
        set { defaults.set(Int(newValue), forKey: "relay.seq") }
    }
    private var acked: Int64 {
        get { Int64(defaults.integer(forKey: "relay.acked")) }
        set { defaults.set(Int(newValue), forKey: "relay.acked") }
    }
    /// Lanes (19 Dec 2026): bulk data (repairs, replays, history) has its own place in the server's queue, so live
    /// items never wait behind it. `lanesOn`: the server answered with lanes (an older server does not).
    private var bulkSeq: Int64 {
        get { Int64(defaults.integer(forKey: "relay.bulkSeq")) }
        set { defaults.set(Int(newValue), forKey: "relay.bulkSeq") }
    }
    private var bulkAcked: Int64 {
        get { Int64(defaults.integer(forKey: "relay.bulkAcked")) }
        set { defaults.set(Int(newValue), forKey: "relay.bulkAcked") }
    }
    private(set) var lanesOn: Bool {
        get { defaults.bool(forKey: "relay.lanes") }
        set { defaults.set(newValue, forKey: "relay.lanes") }
    }

    /// True once this iPhone has joined the Android bridge.
    var isOn: Bool { !token.isEmpty }

    static func isRelayID(_ id: String) -> Bool { id.hasPrefix("u_") }

    // MARK: HTTP

    /// App version and the phone's region setting (IN, US…), for the owner's user counts. Nothing personal.
    static func addMeta(_ req: inout URLRequest) {
        let v = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""
        let b = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? ""
        req.setValue(b.isEmpty ? v : "\(v) (\(b))", forHTTPHeaderField: "X-iTeam-Version")
        if let r = Locale.current.region?.identifier, r.count == 2 { req.setValue(r, forHTTPHeaderField: "X-iTeam-Region") }
    }

    /// Owner only: every account on the server, with counts by phone, region and app version.
    func adminStats() async throws -> [String: Any] { try await call("GET", "v1/admin/stats") }

    /// Crush (A29): my count, sent hearts and matches; confirm 18+; send or withdraw a heart. Joins the relay first if needed.
    /// The next document number for one of my counters (receipts, vouchers): the server hands each number out once.
    func nextNumber(name: String, floor: Int) async throws -> Int {
        if !isOn { try await join(me: SyncEngine.shared.me, silent: true) }
        let o = try await call("POST", "v1/me/number", json: ["name": name, "floor": floor])
        guard let n = (o["number"] as? NSNumber)?.intValue, n > 0 else { throw URLError(.badServerResponse) }
        return n
    }

    func crush(_ body: [String: Any]? = nil) async throws -> [String: Any] {
        if !isOn { try await join(me: SyncEngine.shared.me) }
        return body == nil ? try await call("GET", "v1/crush") : try await call("POST", "v1/crush", json: body)
    }

    private func call(_ method: String, _ path: String, json: Any? = nil, raw: Data? = nil, auth: Bool = true) async throws -> [String: Any] {
        // A path with a query ("…/r?offset=…") is joined as text: appendingPathComponent would escape the "?".
        var urlText = Self.base.absoluteString
        if !urlText.hasSuffix("/") { urlText += "/" }
        var req = URLRequest(url: path.contains("?") ? (URL(string: urlText + path) ?? Self.base.appendingPathComponent(path)) : Self.base.appendingPathComponent(path))
        req.httpMethod = method
        req.timeoutInterval = 60
        if auth && !token.isEmpty { req.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
        Self.addMeta(&req)
        if let json {
            req.httpBody = try JSONSerialization.data(withJSONObject: json)
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        } else if let raw {
            req.httpBody = raw
            req.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
        }
        let (data, resp) = try await URLSession.shared.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        if code == 401 && auth { token = "" }
        guard (200..<300).contains(code) else { throw RelayError.server(obj["error"] as? String ?? "Server error \(code)") }
        return obj
    }

    // MARK: Public records (Android's Nearby, rooms; everyone's crash reports)

    func pubQuery(_ type: String, eq: [String: Any] = [:], since: Date? = nil, limit: Int = 200, keys: [String]? = nil, ids: [String]? = nil) async -> [PubRecord] {
        var q: [String: Any] = ["recordType": type, "eq": eq, "limit": limit]
        if let since { q["since"] = Int64(since.timeIntervalSince1970 * 1000) }
        if let keys { q["keys"] = keys }
        if let ids { q["ids"] = ids }
        guard let body = try? JSONSerialization.data(withJSONObject: q) else { return [] }
        var req = URLRequest(url: Self.base.appendingPathComponent("v1/pub/query"))
        req.httpMethod = "POST"; req.timeoutInterval = 60; req.httpBody = body
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if !token.isEmpty { req.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
        // Download and decode off the main thread, so a big answer never freezes the screen.
        return await Task.detached(priority: .userInitiated) {
            guard let (data, resp) = try? await URLSession.shared.data(for: req), (resp as? HTTPURLResponse)?.statusCode == 200,
                  let o = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any], let list = o["records"] as? [[String: Any]] else { return [] }
            return list.compactMap(PubRecord.init)
        }.value
    }

    func isOwnerOnRelay() async -> Bool {
        guard isOn, let o = try? await call("POST", "v1/pub/query", json: ["recordType": "Nearby", "limit": 1]) else { return false }
        return o["owner"] as? Bool ?? false
    }

    /// Marks this relay account as the owner's (Sign in with Apple proves the email).
    func claimOwner() async -> Bool {
        do {
            if !isOn { try await join(me: SyncEngine.shared.me); return await isOwnerOnRelay() }
            let t = try await AppleSignIn.identityToken(email: true)
            _ = try await call("POST", "v1/me/owner", json: ["idToken": t])
            return true
        } catch { return false }
    }

    /// Saves one record; values may be String, numbers, Data (bytes) or Date.
    func pubSave(_ type: String, id: String? = nil, fields: [String: Any]) async throws {
        var f: [String: Any] = [:]
        for (k, v) in fields {
            switch v {
            case let d as Data: f[k] = ["value": d.base64EncodedString(), "type": "BYTES"]
            case let d as Date: f[k] = ["value": Int64(d.timeIntervalSince1970 * 1000), "type": "TIMESTAMP"]
            default: f[k] = ["value": v]
            }
        }
        var rec: [String: Any] = ["recordType": type, "fields": f]
        if let id { rec["recordName"] = id }
        _ = try await call("POST", "v1/pub/save", json: ["operations": [["operationType": "forceReplace", "record": rec]]])
    }

    /// Owner of this relay: makes a company vault (Private server). Returns its id and access key (kept in the Keychain).
    func vaultNew(name: String) async throws -> (vault: String, access: String) {
        let r = try await call("POST", "v1/vault/new", json: ["name": name])
        guard let v = r["vault"] as? String, let a = r["access"] as? String else { throw URLError(.badServerResponse) }
        return (v, a)
    }

    /// Saves many records in one call (at most 200); same value rules as `pubSave`.
    func pubSaveMany(_ type: String, _ items: [(id: String, fields: [String: Any])]) async throws {
        guard !items.isEmpty else { return }
        let ops: [[String: Any]] = items.map { item in
            var f: [String: Any] = [:]
            for (k, v) in item.fields {
                switch v {
                case let d as Data: f[k] = ["value": d.base64EncodedString(), "type": "BYTES"]
                case let d as Date: f[k] = ["value": Int64(d.timeIntervalSince1970 * 1000), "type": "TIMESTAMP"]
                default: f[k] = ["value": v]
                }
            }
            return ["operationType": "forceReplace", "record": ["recordType": type, "recordName": item.id, "fields": f]]
        }
        _ = try await call("POST", "v1/pub/save", json: ["operations": ops])
    }

    /// Records made before `before`, newest first (paging back through room history).
    func pubQueryBefore(_ type: String, eq: [String: Any], before: Date, limit: Int = 100) async -> [PubRecord] {
        let q: [String: Any] = ["recordType": type, "eq": eq, "limit": limit, "before": Int64(before.timeIntervalSince1970 * 1000)]
        guard let body = try? JSONSerialization.data(withJSONObject: q) else { return [] }
        var req = URLRequest(url: Self.base.appendingPathComponent("v1/pub/query"))
        req.httpMethod = "POST"; req.timeoutInterval = 60; req.httpBody = body
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if !token.isEmpty { req.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
        return await Task.detached(priority: .userInitiated) {
            guard let (data, resp) = try? await URLSession.shared.data(for: req), (resp as? HTTPURLResponse)?.statusCode == 200,
                  let o = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any], let list = o["records"] as? [[String: Any]] else { return [] }
            return list.compactMap(PubRecord.init)
        }.value
    }

    // MARK: Join

    /// Signs in with Apple and links this iPhone's existing iTeam ID to the relay.
    /// silent (19 Dec 2026): every iPhone joins by itself — no Apple sign-in sheet. The phone's own identity key proves
    /// its iTeam ID to the server (provider "key"); Apple sign-in, when used, only adds a second way in.
    func join(me: String, silent: Bool = false) async throws {
        guard let identity = E2E.identity else { throw RelayError.server("Set up iTeam first") }
        let idToken = silent ? "" : try await AppleSignIn.identityToken()
        let start = try await call("POST", "v1/claim/start", json: ["legacyID": me], auth: false)
        guard let challengeID = start["challengeID"] as? String, let serverKeyB64 = start["serverKey"] as? String,
              let serverKeyData = Data(base64Encoded: serverKeyB64) else { throw RelayError.server("Unexpected reply") }
        let serverKey = try Curve25519.KeyAgreement.PublicKey(rawRepresentation: serverKeyData)
        let shared = try identity.sharedSecretFromKeyAgreement(with: serverKey).withUnsafeBytes { Data($0) }
        let mac = HMAC<SHA256>.authenticationCode(for: Data("iteam-claim|\(challengeID)|\(me)".utf8), using: SymmetricKey(data: shared))
        let o = try await call("POST", "v1/login", json: [
            "provider": silent ? "key" : "apple", "idToken": idToken,
            "device": ["id": deviceID, "platform": "ios", "pushToken": defaults.string(forKey: "relay.push") ?? ""],
            "claim": ["challengeID": challengeID, "proof": Data(mac).base64EncodedString()],
        ], auth: false)
        guard let t = o["token"] as? String, (o["userID"] as? String) == me else { throw RelayError.server("Linking failed") }
        token = t
    }

    func leave() {
        let t = token
        token = ""
        Task { _ = try? await callWith(token: t, "POST", "v1/logout") }
    }

    /// Delete my account: removes the relay account and everything it holds.
    func deleteAccount() async {
        guard !token.isEmpty else { return }
        let t = token
        token = ""
        _ = try? await callWith(token: t, "DELETE", "v1/me")
    }

    private func callWith(token t: String, _ method: String, _ path: String) async throws {
        var req = URLRequest(url: Self.base.appendingPathComponent(path)); req.httpMethod = method
        req.setValue("Bearer " + t, forHTTPHeaderField: "Authorization")
        _ = try await URLSession.shared.data(for: req)
    }

    /// Settings → Notifications → "Send me a test notification": the server pushes to each of my devices now and says
    /// what Apple / Google answered.
    func testPush() async throws -> [[String: Any]] {
        if !isOn { try await join(me: SyncEngine.shared.me, silent: true) }
        if let hex = UserDefaults.standard.string(forKey: "relay.push") { await setPush(hex) }
        return (try await call("POST", "v1/me/testpush", json: [:]))["devices"] as? [[String: Any]] ?? []
    }

    /// Sends this iPhone's push token to the relay so Android messages notify instantly.
    func setPush(_ hex: String) async {
        guard isOn else { return }
        _ = try? await call("PUT", "v1/me/device", json: ["pushToken": hex, "sandbox": false])
    }

    // MARK: Profiles & presence

    func profiles(_ ids: [String], seenOnly: Bool = false) async throws -> [CloudService.RemoteProfile] {
        guard isOn, !ids.isEmpty else { return [] }
        let o = try await call("POST", "v1/profiles", json: ["ids": ids, "seenOnly": seenOnly])
        let iso = ISO8601DateFormatter(); iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let iso2 = ISO8601DateFormatter()
        return (o["profiles"] as? [[String: Any]] ?? []).compactMap { p in
            guard let id = p["userID"] as? String else { return nil }
            let seen = (p["seen"] as? String).flatMap { iso.date(from: $0) ?? iso2.date(from: $0) }
            return CloudService.RemoteProfile(userID: id, name: p["name"] as? String ?? "", publicKey: p["pubkey"] as? String ?? "",
                                              avatar: (p["pic"] as? String).flatMap { Data(base64Encoded: $0) }, seen: seen,
                                              plus: p["plus"] as? Bool ?? false, qrCode: p["qr"] as? String ?? "")
        }
    }

    func updateProfile(_ fields: [String: Any]) async {
        guard isOn else { return }
        _ = try? await call("PUT", "v1/me/profile", json: fields)
    }

    func touchSeen(_ at: Date?) async {
        guard isOn else { return }
        let value: Any = at.map { ISO8601DateFormatter().string(from: $0) } ?? NSNull()
        _ = try? await call("PUT", "v1/me/seen", json: ["seen": value])
    }

    // MARK: Mailbox

    struct OutEnvelope { var id, rcpt, conv: String; var kind: Int; var loud: Bool; var body: Data; var hint: String? }

    /// Sends envelopes; returns the ids the relay refused.
    func send(_ envs: [OutEnvelope]) async throws -> [String: Error] {
        var failed: [String: Error] = [:]
        for chunk in stride(from: 0, to: envs.count, by: 300).map({ Array(envs[$0..<min($0 + 300, envs.count)]) }) {
            let list: [[String: Any]] = chunk.map { e in
                var d: [String: Any] = ["id": e.id, "rcpt": e.rcpt, "conv": e.conv, "kind": e.kind, "loud": e.loud,
                                        "body": e.body.base64EncodedString()]
                if let h = e.hint { d["hint"] = Data(h.utf8).base64EncodedString() }
                return d
            }
            let o = try await call("POST", "v1/send", json: ["envelopes": list])
            for (id, why) in o["failed"] as? [String: String] ?? [:] { failed[id] = RelayError.server(why) }
        }
        return failed
    }

    /// How far `inbox` has read in this run. `seq` — the place kept across launches, which is what the server is told
    /// was collected — follows only on `commitInbox`.
    private var fetched: Int64 = 0
    private var bulkFetched: Int64 = 0
    /// The place in the bulk lane that the last `inbox(lane: "bulk")` call reached.
    var bulkMark: Int64 { bulkFetched }
    /// True when bulk data is still waiting on the server.
    private(set) var bulkWaiting = false
    func commitBulk(upTo mark: Int64) { if mark > bulkSeq { bulkSeq = mark } }
    /// The place in the server's queue that the last `inbox` call reached.
    var inboxMark: Int64 { fetched }
    /// True when the last `inbox` call stopped early because a lot is waiting.
    private(set) var moreWaiting = false

    /// Everything `inbox` returned up to `mark` has been handled and saved on this iPhone.
    func commitInbox(upTo mark: Int64) { if mark > seq { seq = mark } }

    /// New envelopes from the relay.
    ///
    /// 16 Dec 2026: the kept place in the queue used to move as each message was read from the network, and the next
    /// call told the server "collected". Two ways to lose messages for good: iCloud failing right after this call
    /// (the batch was thrown away with the error), and iOS closing iTeam in the middle of a long catch-up. Now the
    /// place moves only when the engine says the batch is saved (`commitInbox`); until then the same messages are
    /// simply fetched again, and the engine skips the ones it has already handled.
    /// One call brings at most about 24 MB (it used to hold up to 2,000 messages in memory at once).
    /// `lane`: "live" (texts, comments, record changes, key shares — what the live line reads) or "bulk" (repairs,
    /// replays, history: read in the background, at most 8 MB per call, never ahead of live items).
    func inbox(me: String, lane: String = "live") async throws -> [CloudService.Incoming] {
        guard isOn else { return [] }
        let isBulk = lane == "bulk"
        if isBulk && !lanesOn { return [] }   // an older server: everything comes on the live lane
        var out: [CloudService.Incoming] = []
        let iso = ISO8601DateFormatter(); iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let iso2 = ISO8601DateFormatter()
        var more = false
        var at = isBulk ? bulkSeq : seq, bytes = 0
        var comps = URLComponents(url: Self.base.appendingPathComponent("v1/inbox"), resolvingAgainstBaseURL: false)!
        repeat {
            comps.queryItems = isBulk
                ? [URLQueryItem(name: "lanes", value: "1"), URLQueryItem(name: "lane", value: "bulk"), URLQueryItem(name: "after", value: String(seq)),
                   URLQueryItem(name: "bulk", value: String(at)), URLQueryItem(name: "limit", value: "200")]
                : [URLQueryItem(name: "lanes", value: "1"), URLQueryItem(name: "lane", value: "live"), URLQueryItem(name: "after", value: String(at)),
                   URLQueryItem(name: "limit", value: "200")]
            var req = URLRequest(url: comps.url!); req.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
            let (data, resp) = try await URLSession.shared.data(for: req)
            if (resp as? HTTPURLResponse)?.statusCode == 401 { token = ""; return out }
            let o = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
            if !isBulk {
                let lanes = o["lanes"] as? Bool ?? false
                if lanes != lanesOn {
                    // Lanes start at the place already collected: everything before it came in order.
                    if lanes && bulkSeq < seq { bulkSeq = seq; bulkAcked = 0 }
                    lanesOn = lanes
                }
            }
            let list = o["envelopes"] as? [[String: Any]] ?? []
            for e in list {
                if let s = (e["seq"] as? NSNumber)?.int64Value { at = max(at, s) }
                guard let id = e["id"] as? String, let from = e["sndr"] as? String, let b = e["body"] as? String,
                      let body = Data(base64Encoded: b) else { continue }
                let created = (e["created"] as? String).flatMap { iso.date(from: $0) ?? iso2.date(from: $0) } ?? .now
                out.append(CloudService.Incoming(recordName: id, from: from, creator: from, conv: e["conv"] as? String ?? "",
                                                 kind: e["kind"] as? Int ?? 0, body: body, created: created))
                bytes += body.count
            }
            more = (o[isBulk ? "bulkMore" : "more"] as? Bool ?? false) && !list.isEmpty
        } while more && out.count < 2000 && bytes < (isBulk ? 8 << 20 : 24 << 20)
        if isBulk { bulkFetched = max(bulkFetched, at); bulkWaiting = more }
        else { fetched = max(fetched, at); moreWaiting = more }
        // 20 Dec 2026: "I have the earlier ones" is told to the server beside the fetch, not before it. It used to
        // go first, so every arriving message waited for one more trip to the server before it was even asked for,
        // and a failed acknowledgement stopped the fetch altogether. The fetch names its own place (after=…), so it
        // never depended on this.
        Task { @MainActor in await self.ackIfDue() }
        return out
    }

    /// Tells the server how far this iPhone has safely stored its mailbox. A failure is simply tried again next time.
    private var ackBusy = false
    private func ackIfDue() async {
        guard isOn, !ackBusy, seq > acked || (lanesOn && bulkSeq > bulkAcked) else { return }
        ackBusy = true
        defer { ackBusy = false }
        // The places are noted before the request: `seq` can move while it is on its way, and the newer place must
        // not be marked as told (it was — the last messages then stayed on the server until the next one arrived).
        let upTo = seq, bulkTo = bulkSeq
        var a: [String: Any] = ["upTo": upTo]
        if lanesOn { a["bulk"] = bulkTo; a["lanes"] = true }
        if (try? await call("POST", "v1/ack", json: a)) != nil { acked = upTo; bulkAcked = bulkTo }
    }

    // MARK: Live line (15 Dec 2026)

    /// Instant delivery: keeps one request open on the server for up to `seconds`. The server answers the moment
    /// something arrives for me, or with nothing when the time is up. It fetches nothing itself — the normal sync
    /// does — so it cannot lose or repeat a message. True = something is waiting.
    func waitForNew(seconds: Int = 50) async throws -> Bool {
        guard isOn else { return false }
        var comps = URLComponents(url: Self.base.appendingPathComponent("v1/inbox"), resolvingAgainstBaseURL: false)!
        // Only live items wake it (lanes): a big catch-up arriving never holds the live line busy.
        comps.queryItems = [URLQueryItem(name: "after", value: String(max(seq, fetched))), URLQueryItem(name: "limit", value: "1"),
                            URLQueryItem(name: "wait", value: String(seconds)), URLQueryItem(name: "lanes", value: "1"),
                            URLQueryItem(name: "lane", value: "live")]
        var req = URLRequest(url: comps.url!)
        req.timeoutInterval = TimeInterval(seconds + 25)
        req.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
        Self.addMeta(&req)
        let (data, resp) = try await URLSession.shared.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if code == 401 { token = ""; return false }
        guard (200..<300).contains(code) else { throw RelayError.server("Server error \(code)") }
        let o = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        return !((o["envelopes"] as? [[String: Any]] ?? []).isEmpty)
    }
    /// How far this iPhone has read its mailbox on the server.
    var cursor: Int64 { max(seq, fetched) }

    // MARK: Copies for iPhone people (15 Dec 2026)

    /// iPhone people the server does not know (they have not connected): not asked again for 6 hours.
    private var notHere: [String: Date] = [:]
    func markNotHere(_ user: String) { notHere[user] = .now }

    /// "Link a computer or phone": approves the code the new device showed, leaving it the sealed security key.
    /// Returns the new device's kind ("windows", "android"…).
    func approvePair(_ pair: String, pub: String, from: String, box: String) async throws -> String {
        let o = try await call("POST", "v1/pair/\(pair)/approve", json: ["pub": pub, "from": from, "box": box])
        return o["platform"] as? String ?? ""
    }
    func mayBeHere(_ user: String) -> Bool {
        if let t = notHere[user], Date.now.timeIntervalSince(t) < 6 * 3600 { return false }
        return true
    }
    /// A copy of what was just saved to iCloud, for iPhone people who are connected to the server: it reaches them
    /// at once through the live line. iCloud keeps the real copy, so nothing depends on this; the same message
    /// arriving twice is dropped by its id. Always quiet — the notification still comes from iCloud, once.
    func sendCopies(_ envs: [OutEnvelope]) async {
        guard isOn, !envs.isEmpty else { return }
        var quiet = envs
        for i in quiet.indices { quiet[i].loud = false; quiet[i].hint = nil }
        guard let failed = try? await send(quiet) else { return }
        let rcptOf = Dictionary(envs.map { ($0.id, $0.rcpt) }, uniquingKeysWith: { a, _ in a })
        for (id, why) in failed where why.localizedDescription.contains("unknown recipient") {
            if let r = rcptOf[id] { notHere[r] = .now }
        }
    }

    // MARK: Files

    /// Files over 4 MB go up in 2 MB pieces (19 Dec 2026): after a dropped connection the upload carries on from what the
    /// server already has instead of starting again (like Signal and Telegram). An older server: in one go.
    func putBlob(_ id: String, fileURL: URL) async throws {
        let data = try Data(contentsOf: fileURL)
        guard data.count > 4 << 20 else { _ = try await call("PUT", "v1/blobs/\(id)", raw: data); return }
        let info: [String: Any]
        do { info = try await call("GET", "v1/blobs/\(id)/r") } catch { _ = try await call("PUT", "v1/blobs/\(id)", raw: data); return }
        if info["done"] as? Bool == true { return }
        var at = min(max((info["have"] as? NSNumber)?.intValue ?? 0, 0), data.count)
        var fails = 0
        while true {
            let end = min(at + (2 << 20), data.count)
            let last = end == data.count
            do {
                let o = try await call("PUT", "v1/blobs/\(id)/r?offset=\(at)" + (last ? "&last=1" : ""), raw: data.subdata(in: at..<end))
                if o["done"] as? Bool == true { return }
                at = (o["have"] as? NSNumber)?.intValue ?? end
                fails = 0
            } catch {
                fails += 1
                if fails > 4 { throw error }
                try await Task.sleep(for: .seconds(Double(fails) * 1.5))
                if let o = try? await call("GET", "v1/blobs/\(id)/r") {
                    if o["done"] as? Bool == true { return }
                    at = (o["have"] as? NSNumber)?.intValue ?? at
                }
            }
        }
    }

    func getBlob(_ id: String) async throws -> Data {
        var req = URLRequest(url: Self.base.appendingPathComponent("v1/blobs/\(id)"))
        req.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
        let (data, resp) = try await URLSession.shared.data(for: req)
        guard (resp as? HTTPURLResponse)?.statusCode == 200 else { throw RelayError.server("File not found (files are kept 45 days)") }
        return data
    }
}

/// Sign in with Apple, returning the identity token (a short-lived JWT the relay verifies with Apple).
@MainActor
enum AppleSignIn {
    private final class Delegate: NSObject, ASAuthorizationControllerDelegate, ASAuthorizationControllerPresentationContextProviding {
        var done: ((Result<String, Error>) -> Void)?
        func authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization a: ASAuthorization) {
            if let c = a.credential as? ASAuthorizationAppleIDCredential, let t = c.identityToken, let s = String(data: t, encoding: .utf8) {
                done?(.success(s))
            } else { done?(.failure(RelayClient.RelayError.signIn)) }
            done = nil
        }
        func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
            done?(.failure(error)); done = nil
        }
        func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
            UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first ?? ASPresentationAnchor()
        }
    }
    private static var current: Delegate?

    static func identityToken(email: Bool = false) async throws -> String {
        try await withCheckedThrowingContinuation { cont in
            let d = Delegate()
            d.done = { cont.resume(with: $0); current = nil }
            current = d
            let req = ASAuthorizationAppleIDProvider().createRequest()
            req.requestedScopes = email ? [.email] : []
            let c = ASAuthorizationController(authorizationRequests: [req])
            c.delegate = d
            c.presentationContextProvider = d
            c.performRequests()
        }
    }
}


/// A record that can come from iCloud (CKRecord) or from the relay (PubRecord).
protocol AnyRecord {
    var name: String { get }
    var created: Date? { get }
    var creator: String? { get }
    func value(_ key: String) -> Any?
}

extension CKRecord: AnyRecord {
    var name: String { recordID.recordName }
    var created: Date? { creationDate }
    var creator: String? { creatorUserRecordID?.recordName }
    func value(_ key: String) -> Any? { self[key] }
}

struct PubRecord: AnyRecord, @unchecked Sendable {
    let name: String
    let created: Date?
    let creator: String?
    let fields: [String: Any]
    func value(_ key: String) -> Any? { fields[key] }

    init?(_ o: [String: Any]) {
        guard let n = o["recordName"] as? String else { return nil }
        name = n
        let c = o["created"] as? [String: Any]
        created = (c?["timestamp"] as? NSNumber).map { Date(timeIntervalSince1970: $0.doubleValue / 1000) }
        creator = c?["userRecordName"] as? String
        var f: [String: Any] = [:]
        for (k, v) in (o["fields"] as? [String: [String: Any]]) ?? [:] {
            switch v["type"] as? String {
            case "BYTES": f[k] = (v["value"] as? String).flatMap { Data(base64Encoded: $0) }
            case "TIMESTAMP": f[k] = (v["value"] as? NSNumber).map { Date(timeIntervalSince1970: $0.doubleValue / 1000) }
            default:
                f[k] = v["value"]
            }
        }
        fields = f
    }
}
