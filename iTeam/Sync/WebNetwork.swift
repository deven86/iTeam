import Foundation
import SwiftData

/// Deven's Web Network — iTeam has no server, so the phones protect each other.
///
/// Every phone already keeps the part of the company's data its person may see. The web uses that:
///  1. GET IT BACK. A phone that lost its data (reinstall, new phone, old backup) asks the people it knows with a quiet
///     `web(ask)`. Their phones answer by themselves with everything they share with that person: chats, tasks,
///     records, attendance, stock, finance. Owners and admins get back all the company data a phone holds.
///     For 48 hours the asking phone accepts those copies from any teammate (`Web.recovering`).
///  2. NOTICE BY ITSELF. When a person's security key changes (a reinstall without the old key), every phone that knows
///     them answers without being asked.
///  3. STAY EQUAL. Once a day the owner's and admins' phones compare what they hold for each company (how many
///     records of each kind, and a number made from their ids) and send each other only what is missing.
/// Nothing here needs a server or a change to the iCloud database: it all travels as normal encrypted iTeam messages.
enum Web {
    private static var d: UserDefaults { .standard }
    static var recoverUntil: Date { d.object(forKey: "web.recoverUntil") as? Date ?? .distantPast }
    /// I asked my team for my data: copies from any teammate are accepted until this ends.
    static var recovering: Bool { recoverUntil > .now }
    static var asked: Set<String> {
        get { Set(d.stringArray(forKey: "web.asked") ?? []) }
        set { d.set(Array(newValue), forKey: "web.asked") }
    }
    /// Items put back on this phone since the recovery started.
    static var received: Int {
        get { d.integer(forKey: "web.received") }
        set { d.set(newValue, forKey: "web.received") }
    }
    /// Who helped: person → items their phone sent.
    static var helpers: [String: Int] {
        get { (d.dictionary(forKey: "web.helpers") as? [String: Int]) ?? [:] }
        set { d.set(newValue, forKey: "web.helpers") }
    }
    static var lastCheck: Date? { d.object(forKey: "web.lastCheck") as? Date }
    static var lastHealed: Int { d.integer(forKey: "web.lastHealed") }

    static func size(of body: Event.Body) -> Int {
        switch body {
        case .attendance(let p): return p.items.count
        case .build(let p): return p.items.count
        case .finance(let p): return p.items.count
        default: return 1
        }
    }

    /// The same number on iPhone and Android for the same set of ids (order does not matter).
    static func hash(_ ids: [String]) -> Int {
        var x: UInt32 = 0
        for id in ids {
            var h: UInt32 = 2166136261
            for b in id.utf8 { h ^= UInt32(b); h = h &* 16777619 }
            x ^= h
        }
        return Int(x)
    }
}

extension SyncEngine {
    private func webSend(_ p: WebPayload, to user: String) {
        _ = send(.web(p), convID: Self.directID(me, user), recipients: [user], keyVersion: 0, loud: false, echo: false)
    }

    /// At most this many records a day leave this device as self-check copies (23 Dec 2026: about 1,500 went out
    /// in under an hour and held up everything else). What is left over goes on the following days.
    static let webDailyCap = 400
    private func webAllowance() -> Int {
        let day = Calendar.current.startOfDay(for: .now).timeIntervalSince1970
        if UserDefaults.standard.double(forKey: "web.capDay") != day {
            UserDefaults.standard.set(day, forKey: "web.capDay"); UserDefaults.standard.set(0, forKey: "web.capUsed")
        }
        return max(0, Self.webDailyCap - UserDefaults.standard.integer(forKey: "web.capUsed"))
    }

    /// Key repair for a one-to-one chat (at most every 6 hours per person): a small "ask" goes to the FRONT of the
    /// upload queue. If their app cannot open it, it re-reads my key and sends back what we share; if it can, it
    /// answers the ask the same way. With `resend`, this phone also sends them again what it shares with them.
    func webNudge(_ user: String, resend: Bool) {
        guard isSetUp, !user.isEmpty, user != me, !user.hasPrefix("demo_") else { return }
        let d = UserDefaults.standard, k = "web.nudge." + user
        guard Date.now.timeIntervalSince1970 - d.double(forKey: k) > 6 * 3600 else { return }
        d.set(Date.now.timeIntervalSince1970, forKey: k)
        let e = send(.web(WebPayload(kind: "ask")), convID: Self.directID(me, user), recipients: [user], keyVersion: 0, loud: false)
        let sentID = e.id
        var f = FetchDescriptor<OutboxItem>(predicate: #Predicate { $0.id == sentID })
        f.fetchLimit = 1
        if let item = try? context.fetch(f).first { item.createdAt = .distantPast; save() }
        CrashReporter.shared.crumb("key repair: asked \(name(of: user))")
        if resend { Task { webAnswer(to: user, force: true) } }
    }

    // MARK: 1. Getting my data back

    /// Starts (or restarts) getting my data back from my team. Runs by itself on a fresh install of an existing
    /// account and after a backup is restored; also in Settings → Deven's Web Network.
    func webStartRecovery() {
        UserDefaults.standard.set(Date.now.addingTimeInterval(48 * 3600), forKey: "web.recoverUntil")
        Web.asked = []; Web.received = 0; Web.helpers = [:]
        CrashReporter.shared.crumb("web: recovery started")
        Task { await sync() }
    }

    func webStopRecovery() { UserDefaults.standard.set(Date.distantPast, forKey: "web.recoverUntil") }

    /// While recovering: asks every person this phone knows, once. People appear as their messages and groups come
    /// back, so this runs after every sync and the asking spreads through the team by itself.
    func webAskEveryone() {
        guard Web.recovering, isSetUp, let context else { return }
        var asked = Web.asked
        let contacts = (try? context.fetch(FetchDescriptor<Contact>())) ?? []
        var n = 0
        for c in contacts where !c.blocked && !c.userID.isEmpty && c.userID != me && !c.userID.hasPrefix("demo_") && !c.publicKey.isEmpty && !asked.contains(c.userID) {
            guard asked.count < 400, n < 60 else { break }      // 60 a round: never a flood
            webSend(WebPayload(kind: "ask"), to: c.userID)
            asked.insert(c.userID); n += 1
        }
        if n > 0 { Web.asked = asked }
    }

    /// Decides once per install whether this is an existing account on an empty phone (then recovery starts by
    /// itself), and starts it after a backup was restored (the backup may be old: the team fills in the rest).
    func webFirstRun(profileExisted: Bool) {
        let d = UserDefaults.standard
        if d.bool(forKey: "web.afterRestore") { d.set(false, forKey: "web.afterRestore"); d.set(true, forKey: "web.firstCheck"); webStartRecovery(); mineAsk(force: true); return }
        guard !d.bool(forKey: "web.firstCheck") else { return }
        d.set(true, forKey: "web.firstCheck")
        guard profileExisted, let context else { return }
        let selfID = selfConversationID
        let chats = (try? context.fetchCount(FetchDescriptor<Conversation>(predicate: #Predicate { !$0.isDemo && $0.id != selfID }))) ?? 0
        if chats == 0 { webStartRecovery() }
    }

    // MARK: 2. Answering a teammate

    /// A teammate's phone asks for its data (or their key changed): send back everything we share.
    /// At most once a day per person (19 Dec 2026: was 12 hours; these answers were most of the server's traffic).
    func webAnswer(to user: String, force: Bool = false) {
        guard user != me, let ct = contact(user), !ct.blocked else { return }
        let k = "web.answered." + user
        if !force, let t = UserDefaults.standard.object(forKey: k) as? Date, Date.now.timeIntervalSince(t) < 24 * 3600 { return }
        UserDefaults.standard.set(Date.now, forKey: k)
        let n = attRestore(for: user, quiet: true) + webSendCompanyData(to: user)
        webSend(WebPayload(kind: "sent", n: n), to: user)
        CrashReporter.shared.crumb("web: answered with \(n) items")
    }

    /// Company data for a person who may see all of it (the owner or an admin), plus stock / builder records of the
    /// stores and projects they belong to. Sent as copies in the name of each record's owner, which only a phone that
    /// is getting its data back accepts.
    @discardableResult
    func webSendCompanyData(to user: String, share: Bool = false) -> Int {
        guard let context else { return 0 }
        // To my own other devices: through my notes chat, which only my devices can read.
        let dm = user == me ? selfConversationID : Self.directID(me, user)
        var events: [Event] = []
        var count = 0
        let companies = ((try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" }))) ?? [])
            .filter { $0.company.isStaff(user) }
        for c in companies {
            let owner = c.company.ownerID
            guard !owner.isEmpty else { continue }
            let rest = attAllFor(company: c.id).filter { $0.kind != "company" }
            // The company first, then its people, then everything else.
            let items = [AttItem(c)] + rest.filter { $0.kind == "member" }.map { AttItem($0) } + rest.filter { $0.kind != "member" }.map { AttItem($0) }
            for batch in Self.attBatches(items) {
                events.append(Event(id: UUID().uuidString, conv: dm, from: owner, at: .now, body: .attendance(AttPayload(items: batch, bulk: true))))
            }
            count += items.count
            let cid = c.id
            let fin = (try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.book == cid }))) ?? []
            let finItems = fin.map { FinItem(id: $0.id, kind: $0.kind, book: $0.book, date: $0.date, amount: $0.amount, direction: $0.direction,
                                             status: $0.status, category: $0.category, deleted: $0.deleted, at: $0.updatedAt, data: $0.data) }
            for i in stride(from: 0, to: finItems.count, by: 100) {
                events.append(Event(id: UUID().uuidString, conv: dm, from: owner, at: .now, body: .finance(FinPayload(items: Array(finItems[i..<min(i + 100, finItems.count)])))))
            }
            count += finItems.count
        }
        // Stock & Builder: stores / projects they own, run or work in — and anything else they own.
        let builds = (try? context.fetch(FetchDescriptor<BuildRecord>())) ?? []
        var mine: [BuildRecord] = []
        var seen = Set<String>()
        for p in builds where ["project", "store"].contains(p.kind) {
            let d = p.d
            guard p.ownerID == user || d.admins.contains(user) || d.team.contains(user) else { continue }
            for r in [p] + builds.filter({ $0.projectID == p.id && $0.id != p.id }) where seen.insert(r.id).inserted { mine.append(r) }
        }
        for r in builds where r.ownerID == user && seen.insert(r.id).inserted { mine.append(r) }
        // Each record goes in its owner's name (that is who the other phone checks it against); places first.
        let order = mine.filter { ["project", "store", "company"].contains($0.kind) } + mine.filter { !["project", "store", "company"].contains($0.kind) }
        var byOwner: [String: [BuildItem]] = [:]
        var owners: [String] = []
        for r in order where !r.ownerID.isEmpty {
            if byOwner[r.ownerID] == nil { owners.append(r.ownerID) }
            byOwner[r.ownerID, default: []].append(BuildItem(id: r.id, kind: r.kind, companyID: r.companyID, projectID: r.projectID, parentID: r.parentID,
                                                             status: r.status, ownerID: r.ownerID, deleted: r.deleted, data: r.data, at: r.updatedAt))
        }
        // The owner of the places goes first so the others find their store / project.
        for o in owners.sorted(by: { a, _ in a == user }) {
            let list = byOwner[o] ?? []
            var batch: [BuildItem] = []
            var size = 0
            for it in list {
                let n = it.data.count * 4 / 3 + 300
                if !batch.isEmpty && (size + n > 300_000 || batch.count >= 100) {
                    events.append(Event(id: UUID().uuidString, conv: dm, from: o, at: .now, body: .build(BuildPayload(items: batch)))); batch = []; size = 0
                }
                batch.append(it); size += n
            }
            if !batch.isEmpty { events.append(Event(id: UUID().uuidString, conv: dm, from: o, at: .now, body: .build(BuildPayload(items: batch)))) }
            count += list.count
        }
        // Bundles of about 300 KB.
        var bundle: [Event] = []
        var size = 0
        for ev in events {
            let n = Packed.encode(ev).count + 50
            if n > 700_000 { continue }
            if !bundle.isEmpty && size + n > 300_000 {
                _ = send(.replay(ReplayPayload(items: bundle, share: share ? true : nil)), convID: dm, recipients: user == me ? [] : [user], keyVersion: 0, loud: false); bundle = []; size = 0
            }
            bundle.append(ev); size += n
        }
        if !bundle.isEmpty { _ = send(.replay(ReplayPayload(items: bundle, share: share ? true : nil)), convID: dm, recipients: user == me ? [] : [user], keyVersion: 0, loud: false) }
        return count
    }

    /// Who may hand me old data (`ReplayPayload.share`): in a group its owner or an admin; in a direct chat an owner or
    /// admin of a company I belong to (as owner, admin or employee).
    func mayShareHistory(from user: String, conv: Conversation) -> Bool {
        guard !user.isEmpty, user != me else { return false }
        if conv.isGroup { let r = conv.role(of: user); return r == .owner || r == .admin }
        let companies = ((try? context?.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? [])
        return companies.contains { c in
            guard c.company.isStaff(user) else { return false }
            if c.company.isStaff(me) { return true }
            return attAllFor(company: c.id).contains { $0.kind == "member" && !$0.deleted && $0.member.userID == me }
        }
    }

    // MARK: 3. Staying equal (owner ↔ admins, once a day)

    /// Part name → ids of everything this phone holds for a company. Attendance days are split by month so a
    /// difference in one month never moves another month's records.
    func webParts(company: String) -> [String: [String]] {
        var out: [String: [String]] = [:]
        for r in attAllFor(company: company) where r.kind != "company" {
            let k = r.day.count >= 7 ? "att.\(r.kind).\(r.day.prefix(7))" : "att.\(r.kind)"
            out[k, default: []].append(r.id)
        }
        let fin = (try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.book == company }))) ?? []
        if !fin.isEmpty { out["fin"] = fin.map(\.id) }
        return out
    }

    /// Once a day: tell the other owner / admins of each company what this phone holds.
    func webDailyCheck() {
        guard isSetUp, let context else { return }
        if let t = Web.lastCheck, Date.now.timeIntervalSince(t) < 20 * 3600 { return }
        UserDefaults.standard.set(Date.now, forKey: "web.lastCheck")
        let companies = ((try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? [])
            .filter { $0.company.isStaff(me) }
        for c in companies {
            let others = Set([c.company.ownerID] + c.company.admins).subtracting([me, ""])
            guard !others.isEmpty else { continue }
            let sums = webParts(company: c.id).mapValues { [$0.count, Web.hash($0)] }
            // One owner / admin a day, in turn (it was every one of them every day: each answered, and each got a copy).
            let turn = others.filter { contact($0)?.blocked == false }.sorted()
            guard !turn.isEmpty else { continue }
            let day = Int(Date.now.timeIntervalSince1970 / 86_400)
            webSend(WebPayload(kind: "digest", company: c.id, sums: sums), to: turn[day % turn.count])
        }
    }

    private func webStaffPair(_ company: String?, _ other: String) -> AttRecord? {
        guard let company, let c = attRecord(company), !c.deleted, c.company.isStaff(me), c.company.isStaff(other) else { return nil }
        return c
    }

    /// Another owner / admin told me what they hold: for the parts where we differ, send my list of ids.
    func webCompare(_ p: WebPayload, from: String) {
        guard let c = webStaffPair(p.company, from), let theirs = p.sums else { return }
        let key = "web.compared.\(c.id).\(from)"
        if let t = UserDefaults.standard.object(forKey: key) as? Date, Date.now.timeIntervalSince(t) < 20 * 3600 { return }
        let mine = webParts(company: c.id)
        var differ: [String: [String]] = [:]
        for k in Set(mine.keys).union(theirs.keys) {
            let m = mine[k] ?? []
            if theirs[k] ?? [0, 0] != [m.count, Web.hash(m)] { differ[k] = m }
        }
        guard !differ.isEmpty else { return }
        UserDefaults.standard.set(Date.now, forKey: key)
        webSendLists("ids", differ, company: c.id, to: from)
    }

    /// Lists of ids in messages of about 250 KB; a part is never split across two messages.
    private func webSendLists(_ kind: String, _ lists: [String: [String]], company: String, to user: String) {
        var part: [String: [String]] = [:]
        var size = 0
        for (k, ids) in lists.sorted(by: { $0.key < $1.key }) {
            let n = ids.reduce(k.count + 8) { $0 + $1.utf8.count + 3 }
            if n > 500_000 { continue }
            if !part.isEmpty && size + n > 250_000 { webSend(WebPayload(kind: kind, company: company, ids: part), to: user); part = [:]; size = 0 }
            part[k] = ids; size += n
        }
        if !part.isEmpty { webSend(WebPayload(kind: kind, company: company, ids: part), to: user) }
    }

    /// They sent their ids for the parts that differ: send them what they lack, and ask for what I lack.
    func webFill(_ p: WebPayload, from: String) {
        guard let c = webStaffPair(p.company, from), let theirs = p.ids else { return }
        let mine = webParts(company: c.id)
        var give: [String] = []
        var want: [String: [String]] = [:]
        for (k, their) in theirs {
            let m = Set(mine[k] ?? []), t = Set(their)
            give += m.subtracting(t)
            let w = t.subtracting(m)
            if !w.isEmpty { want[k] = Array(w) }
        }
        webSendRecords(Set(give), company: c, to: from)
        if !want.isEmpty { webSendLists("want", want, company: c.id, to: from) }
    }

    /// They asked for records by id.
    func webGive(_ p: WebPayload, to user: String) {
        guard let c = webStaffPair(p.company, user), let ids = p.ids else { return }
        webSendRecords(Set(ids.values.flatMap { $0 }), company: c, to: user)
    }

    /// Normal catch-up messages (in my own name, as an owner / admin) for the chosen records.
    private func webSendRecords(_ ids: Set<String>, company c: AttRecord, to user: String) {
        guard !ids.isEmpty, let ct = contact(user), !ct.blocked else { return }
        let allowance = webAllowance()
        guard allowance > 0 else { CrashReporter.shared.crumb("web: today's limit reached, \(ids.count) for \(c.company.name) wait"); return }
        let ids = ids.count > allowance ? Set(ids.sorted().prefix(allowance)) : ids
        // The same records as last time means the other phone did not keep them (it may not accept them): wait three
        // days before sending the same ones again, instead of every day.
        let gaveKey = "web.gave.\(c.id).\(user)"
        let gaveAt = UserDefaults.standard.object(forKey: gaveKey + ".at") as? Date ?? .distantPast
        if Date.now.timeIntervalSince(gaveAt) < 3 * 86_400,
           ids.isSubset(of: Set(UserDefaults.standard.stringArray(forKey: gaveKey) ?? [])) { return }
        UserDefaults.standard.set(Array(ids.prefix(2000)), forKey: gaveKey)
        UserDefaults.standard.set(Date.now, forKey: gaveKey + ".at")
        let dm = directConversation(with: ct)
        let recs = attAllFor(company: c.id).filter { ids.contains($0.id) && $0.kind != "company" }
        let items = recs.filter { $0.kind == "member" }.map { AttItem($0) } + recs.filter { $0.kind != "member" }.map { AttItem($0) }
        // Only to that person: no copy to my own other devices (they have these records already).
        for batch in Self.attBatches(items) {
            _ = send(.attendance(AttPayload(items: batch, bulk: true)), convID: dm.id, recipients: [user], keyVersion: dm.keyVersion, loud: false, echo: false)
        }
        let cid = c.id
        let fin = ((try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.book == cid }))) ?? []).filter { ids.contains($0.id) }
        let finItems = fin.map { FinItem(id: $0.id, kind: $0.kind, book: $0.book, date: $0.date, amount: $0.amount, direction: $0.direction,
                                         status: $0.status, category: $0.category, deleted: $0.deleted, at: $0.updatedAt, data: $0.data) }
        for i in stride(from: 0, to: finItems.count, by: 100) {
            _ = send(.finance(FinPayload(items: Array(finItems[i..<min(i + 100, finItems.count)]))), convID: dm.id, recipients: [user], keyVersion: dm.keyVersion, loud: false, echo: false)
        }
        UserDefaults.standard.set(UserDefaults.standard.integer(forKey: "web.capUsed") + items.count + finItems.count, forKey: "web.capUsed")
        UserDefaults.standard.set(items.count + finItems.count, forKey: "web.lastHealed")
        CrashReporter.shared.crumb("web: healed \(items.count + finItems.count) for \(c.company.name)")
    }
}

extension EventApplier {
    func applyWeb(_ p: WebPayload, _ e: Event, local: Bool) -> Result {
        // Another device of mine (same account) asks for what it is missing (17 Dec 2026).
        if !local, !replaying, e.from == me, p.kind == "mine-ask", p.company != SyncEngine.deviceTag {
            let eng = engine
            Task { @MainActor in eng.mineAnswer() }
            return .applied
        }
        if local || e.from == me || replaying { return .applied }
        if engine.contact(e.from)?.blocked == true { return .ignored }
        let (from, eng) = (e.from, engine)
        switch p.kind {
        case "ask":
            // Old asks (a phone that was off for days) are still answered, but not ancient ones.
            guard e.at > Date.now.addingTimeInterval(-7 * 86400) else { return .ignored }
            Task { @MainActor in eng.webAnswer(to: from) }
        case "sent":
            var h = Web.helpers; h[from] = (h[from] ?? 0) + (p.n ?? 0); Web.helpers = h
        case "digest": Task { @MainActor in eng.webCompare(p, from: from) }
        case "ids": Task { @MainActor in eng.webFill(p, from: from) }
        case "want": Task { @MainActor in eng.webGive(p, to: from) }
        default: break
        }
        return .applied
    }
}


// MARK: - My own devices help each other (17 Dec 2026)
// His iPad (same Apple ID as his iPhone) could not open 840 messages (group keys never reached it) and had none of the
// company finance or builder data: Deven's Web Network only asked other people, never my own iPhone. Now a device of
// mine can ask my other devices, which send back every group key they hold and all my data, through my own notes
// chat (only my devices can read it).
extension SyncEngine {
    /// This install, so a device does not answer its own ask.
    static var deviceTag: String {
        if let t = UserDefaults.standard.string(forKey: "device.tag") { return t }
        let t = UUID().uuidString; UserDefaults.standard.set(t, forKey: "device.tag"); return t
    }

    /// Ask my other devices (iPhone, iPad) for what this one is missing. At most once in 10 minutes.
    func mineAsk(force: Bool = false, every: TimeInterval = 600) {
        guard isSetUp else { return }
        let k = "mine.asked"
        if !force, Date.now.timeIntervalSince1970 - UserDefaults.standard.double(forKey: k) < every { return }
        UserDefaults.standard.set(Date.now.timeIntervalSince1970, forKey: k)
        _ = send(.web(WebPayload(kind: "mine-ask", company: Self.deviceTag)), convID: selfConversationID, recipients: [], keyVersion: 0, loud: false)
        Task { await sync() }
    }

    /// Answer my other device: every group key I hold, then company data, my finance and my own records. At most once in
    /// 6 hours (19 Dec 2026: was 30 minutes — everything, again and again, to my own devices).
    func mineAnswer() {
        guard isSetUp, let context else { return }
        let k = "mine.answered"
        guard Date.now.timeIntervalSince1970 - UserDefaults.standard.double(forKey: k) > 6 * 3600 else { return }
        UserDefaults.standard.set(Date.now.timeIntervalSince1970, forKey: k)
        // 1. Group keys, every version I still have (old messages use old versions).
        var keys = 0
        for c in ((try? context.fetch(FetchDescriptor<Conversation>())) ?? []) where c.isGroup && !c.left {
            for v in 0...max(0, c.keyVersion) {
                if let key = E2E.conversationKey(conv: c.id, version: v) { shareKey(key, conv: c.id, version: v, with: [me]); keys += 1 }
            }
        }
        // 2. Company data (attendance, finance, stock, builder) and 3. my personal finance and records.
        let n = webSendCompanyData(to: me, share: true)
        var events: [Event] = []
        let fin = (try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.book == "personal" }))) ?? []
        let finItems = fin.map { FinItem(id: $0.id, kind: $0.kind, book: $0.book, date: $0.date, amount: $0.amount, direction: $0.direction,
                                         status: $0.status, category: $0.category, deleted: $0.deleted, at: $0.updatedAt, data: $0.data) }
        for i in stride(from: 0, to: finItems.count, by: 100) {
            events.append(Event(id: UUID().uuidString, conv: selfConversationID, from: me, at: .now, body: .finance(FinPayload(items: Array(finItems[i..<min(i + 100, finItems.count)])))))
        }
        let mine = me
        let biz = (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.ownerID == mine && $0.convID == "" }))) ?? []
        for r in biz { events.append(Event(id: UUID().uuidString, conv: selfConversationID, from: me, at: .now, body: .biz(BizPayload(r)))) }
        var bundle: [Event] = [], size = 0
        for ev in events {
            let s = Packed.encode(ev).count + 50
            if s > 700_000 { continue }
            if !bundle.isEmpty && size + s > 300_000 {
                _ = send(.replay(ReplayPayload(items: bundle)), convID: selfConversationID, recipients: [], keyVersion: 0, loud: false); bundle = []; size = 0
            }
            bundle.append(ev); size += s
        }
        if !bundle.isEmpty { _ = send(.replay(ReplayPayload(items: bundle)), convID: selfConversationID, recipients: [], keyVersion: 0, loud: false) }
        save()
        CrashReporter.shared.crumb("mine: answered — \(keys) keys, \(n) company records, \(events.count) personal")
        Task { await sync() }
    }
}
