import Foundation
import SwiftData
import CoreLocation
import WatchConnectivity

/// iPhone ↔ Apple Watch. The phone keeps syncing and encryption; it sends the watch a small snapshot
/// (approvals waiting on me, today's tasks and meetings, recent chats, punch state per company) and carries out
/// what the watch asks: approve / reject, mark a task done, punch in / out, reply in a chat.
@MainActor
final class WatchBridge: NSObject {
    static let shared = WatchBridge()
    private var pending: Task<Void, Never>?

    func start() {
        guard WCSession.isSupported() else { return }
        let s = WCSession.default
        s.delegate = self
        s.activate()
    }

    private var ready: Bool {
        guard WCSession.isSupported() else { return false }
        let s = WCSession.default
        return s.activationState == .activated && s.isPaired && s.isWatchAppInstalled
    }

    /// Sends a fresh snapshot shortly (many changes in a row become one update).
    func pushSoon() {
        guard ready else { return }
        pending?.cancel()
        pending = Task { @MainActor in
            try? await Task.sleep(for: .seconds(1.5))
            guard !Task.isCancelled else { return }
            push()
        }
    }

    func push() {
        guard ready, let data = WCodec.encode(snapshot()) else { return }
        try? WCSession.default.updateApplicationContext(["snap": data])
    }

    // MARK: Snapshot

    func snapshot() -> WSnapshot {
        let e = SyncEngine.shared
        var s = WSnapshot()
        guard e.isSetUp, let ctx = e.context else { return s }
        s.name = e.myName
        let inbox = Inbox.load(e)
        s.waiting = inbox.mine.count
        s.approvals = inbox.forMe.prefix(40).map { it in
            WApproval(id: it.id, module: it.module, title: it.title, detail: it.detail, amount: it.amount.map { Money.format($0) } ?? "",
                      company: it.company, waitingDays: it.waitingDays, quick: it.quick && it.approve != nil,
                      approveTitle: it.approveTitle, rejectTitle: it.rejectTitle, canReject: it.reject != nil)
        }
        s.tasks = myTasks(e, ctx)
        s.meetings = todaysMeetings(ctx)
        s.chats = recentChats(ctx)
        s.punches = punches(e)
        s.duties = duties(e, ctx)
        s.whoIn = whoIn(e, ctx)
        s.doses = doses(ctx)
        let day0 = Calendar.current.startOfDay(for: .now), day1 = day0.addingTimeInterval(86_400)
        let biz = (try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { !$0.deleted && ($0.module == "legal" || $0.module == "bills") }))) ?? []
        s.hearings = biz.filter { $0.module == "legal" && $0.kind == "hearing" && $0.status == "Upcoming" && ($0.date.map { $0 >= day0 && $0 < day1 } ?? false) }
            .sorted { ($0.date ?? .now) < ($1.date ?? .now) }
            .map { h in
                let matter = biz.first { $0.id == h.parentID }
                return WItem(id: h.id, title: matter?.title ?? h.title, detail: [h.title, matter?.subtitle ?? ""].filter { !$0.isEmpty }.joined(separator: " · "), when: h.date)
            }
        s.dues = biz.filter { $0.module == "bills" && $0.kind == "bill" && $0.status == "Due" && ($0.due.map { $0 < day1 } ?? false) }
            .sorted { ($0.due ?? .now) < ($1.due ?? .now) }.prefix(10)
            .map { WItem(id: $0.id, title: $0.title, detail: ($0.due ?? .now) < day0 ? "Overdue" : "Due today", when: $0.due, amount: $0.amount > 0 ? Money.format($0.amount) : "") }
        let leads = (try? ctx.fetch(FetchDescriptor<CRMLead>(predicate: #Predicate { !$0.deleted && !$0.clientCopy }))) ?? []
        s.calls = leads.filter { l in (l.nextFollowUp.map { $0 < day1 } ?? false) && l.stage != "won" && l.stage != "lost" }
            .sorted { ($0.nextFollowUp ?? .now) < ($1.nextFollowUp ?? .now) }.prefix(10)
            .map { WItem(id: $0.id, title: $0.name, detail: [$0.company, $0.stage.capitalized].filter { !$0.isEmpty }.joined(separator: " · "), when: $0.nextFollowUp, phone: $0.phone) }
        s.safety = !(UserDefaults.standard.string(forKey: "safety.chats") ?? "").isEmpty
        return s
    }

    private func myTasks(_ e: SyncEngine, _ ctx: ModelContext) -> [WTask] {
        let me = e.me
        let end = Calendar.current.startOfDay(for: .now).addingTimeInterval(86_400)
        let all = (try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted }))) ?? []
        return all.filter { t in
            !t.isDone && t.assignees.contains(me) && !t.awaitsMe(me) && (t.dueAt.map { $0 < end } ?? false)
        }
        .sorted { ($0.dueAt ?? .distantFuture) < ($1.dueAt ?? .distantFuture) }
        .prefix(25)
        .map { WTask(id: $0.id, title: $0.title, due: $0.dueAt, overdue: ($0.dueAt ?? .distantFuture) < .now) }
    }

    private func todaysMeetings(_ ctx: ModelContext) -> [WMeeting] {
        let start = Calendar.current.startOfDay(for: .now), end = start.addingTimeInterval(86_400)
        let all = (try? ctx.fetch(FetchDescriptor<Meeting>(predicate: #Predicate { !$0.deleted && $0.start >= start && $0.start < end }))) ?? []
        return all.filter { $0.status != "cancelled" }.sorted { $0.start < $1.start }
            .map { WMeeting(id: $0.id, title: $0.title, start: $0.start, end: $0.end, place: $0.online ? "Online" : $0.place, chat: $0.convID) }
    }

    private func recentChats(_ ctx: ModelContext) -> [WChat] {
        var d = FetchDescriptor<Conversation>(sortBy: [SortDescriptor(\.lastActivity, order: .reverse)])
        d.fetchLimit = 40
        let all = (try? ctx.fetch(d)) ?? []
        return all.filter { !$0.archived && !$0.left && !$0.isDemo }.prefix(20)
            .map { WChat(id: $0.id, title: $0.title, preview: $0.lastPreview, at: $0.lastActivity, unread: $0.unread, group: $0.isGroup) }
    }

    private func punches(_ e: SyncEngine) -> [WPunch] {
        let me = e.me
        guard let ctx = e.context else { return [] }
        let companies = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? []
        var out: [WPunch] = []
        for c in companies {
            let cd = c.company
            guard cd.archived != true, let m = e.attAll("member", company: c.id).first(where: { !$0.deleted && $0.member.userID == me }) else { continue }
            let entry = e.attTodayEntry(m)?.entry
            let state = entry?.inAt == nil ? "out" : (entry?.isOpen == true ? "in" : "done")
            out.append(WPunch(id: c.id, company: cd.name, state: state, inAt: entry?.inAt, outAt: entry?.outAt, why: watchBlock(cd, m)))
        }
        return out
    }

    /// My roster work today (all companies).
    private func duties(_ e: SyncEngine, _ ctx: ModelContext) -> [WDuty] {
        let me = e.me, today = Att.key(.now)
        let recs = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "roster" && $0.day == today && !$0.deleted }))) ?? []
        return recs.filter { $0.roster.type == "work" && $0.roster.userID == me && $0.status != "declined" }
            .sorted { $0.roster.start < $1.roster.start }
            .map { r in
                let d = r.roster
                return WDuty(id: r.id, title: d.title.isEmpty ? "Duty" : d.title, time: Roster.span(d.start, d.end), spot: d.spot ?? "",
                             company: e.attRecord(r.companyID)?.company.name ?? "", status: r.status)
            }
    }

    /// Owner / admin: present now out of regular staff, with who is late or not in yet.
    private func whoIn(_ e: SyncEngine, _ ctx: ModelContext) -> [WWhoIn] {
        let comps = ((try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? [])
            .filter { $0.company.isStaff(e.me) && $0.company.archived != true }
        let today = Att.key(.now)
        return comps.prefix(4).map { c in
            let cid = c.id
            let recs = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.companyID == cid && ($0.kind != "entry" || $0.day == today) }))) ?? []
            let data = AttData(recs, companyID: cid)
            var present = 0, late: [String] = [], missing: [String] = []
            for m in data.active {
                let st = data.status(m, .now)
                if ["present", "grace", "late", "halfday"].contains(st) { present += 1; if st == "late" || st == "halfday" { late.append(data.name(m, e)) } }
                else if !["leave", "unpaid", "holiday", "off"].contains(st) { missing.append(data.name(m, e)) }
            }
            return WWhoIn(id: cid, company: c.company.name, present: present, total: data.active.count, late: late, missing: missing)
        }
    }

    /// Care doses still to take today (same people the reminders are for).
    private func doses(_ ctx: ModelContext) -> [WDose] {
        let off = Set(UserDefaults.standard.stringArray(forKey: "care.remindOff") ?? [])
        let profiles = Dictionary(uniqueKeysWithValues: ((try? ctx.fetch(FetchDescriptor<CareProfile>(predicate: #Predicate { !$0.deleted }))) ?? []).map { ($0.id, $0) })
        let meds = (try? ctx.fetch(FetchDescriptor<Medicine>(predicate: #Predicate { $0.active && !$0.deleted }))) ?? []
        let since = Date.now.addingTimeInterval(-86_400)
        let logged = Set(((try? ctx.fetch(FetchDescriptor<DoseLog>(predicate: #Predicate { $0.scheduled > since }))) ?? []).map(\.id))
        let endOfDay = Calendar.current.startOfDay(for: .now).addingTimeInterval(86_400)
        var out: [WDose] = []
        for med in meds {
            guard let p = profiles[med.profileID], !off.contains(p.id) else { continue }
            for t in med.schedule(on: .now) where t < endOfDay && t > Date.now.addingTimeInterval(-6 * 3600) {
                let key = DoseLog.key(med.id, t)
                guard !logged.contains(key) else { continue }
                out.append(WDose(id: key, med: med.id, profile: p.id, name: "\(med.name) \(med.dose)".trimmingCharacters(in: .whitespaces), who: p.name, at: t))
            }
        }
        return out.sorted { $0.at < $1.at }
    }

    /// Why this person can't punch from the watch here ("" = allowed).
    private func watchBlock(_ c: AttCompanyData, _ m: AttRecord) -> String {
        if !c.selfPunch { return "Punch at the office kiosk" }
        if c.needQR { return "Scan the office QR — use your iPhone" }
        if m.member.isVisiting { return "Visiting staff punch with a selfie — use your iPhone" }
        if c.needPhoto && c.watchPunch != true { return "Selfie required — use your iPhone" }
        return ""
    }

    // MARK: Commands

    func handle(_ msg: [String: Any]) async -> [String: Any] {
        let e = SyncEngine.shared
        guard e.isSetUp else { return ["ok": false, "msg": "Open iTeam on your iPhone first"] }
        let cmd = msg[WCmd.key] as? String ?? ""
        let id = msg["id"] as? String ?? ""
        var reply: [String: Any] = ["ok": true]
        switch cmd {
        case WCmd.approve, WCmd.reject:
            let all = Inbox.load(e).forMe
            guard let it = all.first(where: { $0.id == id }) else { reply = ["ok": false, "msg": "Already decided or not found"]; break }
            if cmd == WCmd.approve {
                guard it.quick, let ap = it.approve else { reply = ["ok": false, "msg": "Needs details — open it on your iPhone"]; break }
                ap(); reply["msg"] = "\(it.approveTitle) ✓"
            } else {
                guard let rj = it.reject else { reply = ["ok": false, "msg": "Open it on your iPhone"]; break }
                rj((msg["text"] as? String) ?? ""); reply["msg"] = "Sent"
            }
        case WCmd.done:
            guard let t = e.task(id) else { reply = ["ok": false, "msg": "Task not found"]; break }
            if t.assignees.count > 1 { e.setMyPart(t, done: true) } else { e.setStatus(t, .done) }
            reply["msg"] = "Done ✓"
        case WCmd.punch:
            reply = await punch(id, lat: msg["lat"] as? Double, lon: msg["lon"] as? Double)
        case WCmd.duty:
            guard let r = e.attRecord(id), let c = e.attRecord(r.companyID) else { reply = ["ok": false, "msg": "Duty not found"]; break }
            var d = r.roster
            d.quiet = false; d.batch = ""
            if (msg["text"] as? String) == "accept" { d.accept = 1; reply["msg"] = "Accepted ✓" }
            else { d.done = true; d.doneAt = .now; d.doneBy = e.myName; reply["msg"] = "Marked done ✓" }
            e.rosterSave(company: c, memberID: r.memberID, day: r.day, existing: r, d)
        case WCmd.voice:
            reply = voice(kind: id, text: (msg["text"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines))
        case WCmd.late:
            guard let ctx = e.context, let m = try? ctx.fetch(FetchDescriptor<Meeting>(predicate: #Predicate { $0.id == id })).first,
                  let conv = e.conversation(m.convID) else { reply = ["ok": false, "msg": "Meeting chat not found"]; break }
            e.sendText("⏰ Running \(msg["text"] as? String ?? "10") min late — \(m.title)", in: conv)
            reply["msg"] = "Sent to the meeting chat"
        case WCmd.hearing:
            guard let ctx = e.context, let h = try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == id })).first else { reply = ["ok": false, "msg": "Hearing not found"]; break }
            var p = BizPayload(h); p.at = .now
            if let next = msg["at"] as? Double {
                p.status = "Adjourned"; p.notes = [p.notes, "Adjourned to " + Date(timeIntervalSince1970: next).formatted(date: .abbreviated, time: .omitted)].filter { !$0.isEmpty }.joined(separator: "\n")
                e.saveBiz(p, convID: h.convID)
                var n = BizPayload(h); n.id = "biz_" + UUID().uuidString; n.status = "Upcoming"; n.notes = ""; n.date = Date(timeIntervalSince1970: next); n.at = .now; n.files = nil
                e.saveBiz(n, convID: h.convID)
                reply["msg"] = "Next date saved ✓"
            } else { p.status = "Done"; e.saveBiz(p, convID: h.convID); reply["msg"] = "Marked done ✓" }
        case WCmd.call:
            guard let ctx = e.context, let l = try? ctx.fetch(FetchDescriptor<CRMLead>(predicate: #Predicate { $0.id == id })).first else { reply = ["ok": false, "msg": "Lead not found"]; break }
            var p = e.crmPayload(l); p.at = .now
            if (msg["text"] as? String) == "later" { p.nextFollowUp = Date.now.addingTimeInterval(3600); reply["msg"] = "Reminder in 1 hour" }
            else { p.nextFollowUp = nil; reply["msg"] = "Follow-up done ✓" }
            _ = e.crmSaveLead(p)
        case WCmd.due:
            guard let ctx = e.context, let b = try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == id })).first else { reply = ["ok": false, "msg": "Bill not found"]; break }
            var p = BizPayload(b); p.status = "Paid"; p.at = .now
            e.saveBiz(p, convID: b.convID)
            reply["msg"] = "Marked paid ✓"
        case WCmd.safe:
            let ids = Set((UserDefaults.standard.string(forKey: "safety.chats") ?? "").split(separator: ",").map(String.init))
            let convs = ids.compactMap { e.conversation($0) }
            guard !convs.isEmpty else { reply = ["ok": false, "msg": "Choose safety contacts in Family Safety on your iPhone"]; break }
            for c in convs { e.sendText("✅ I'm safe. (sent from my Apple Watch)", in: c) }
            reply["msg"] = "Sent to \(convs.count) chat\(convs.count == 1 ? "" : "s")"
        case WCmd.dose:
            guard let ctx = e.context, let medID = msg["med"] as? String, let pid = msg["profile"] as? String, let at = msg["at"] as? Double,
                  let med = try? ctx.fetch(FetchDescriptor<Medicine>(predicate: #Predicate { $0.id == medID })).first,
                  let profile = e.careProfile(pid) else { reply = ["ok": false, "msg": "Medicine not found"]; break }
            let taken = (msg["text"] as? String) != "skip"
            e.logDose(med, profile: profile, scheduled: Date(timeIntervalSince1970: at), taken: taken)
            reply["msg"] = taken ? "Taken ✓" : "Skipped"
        case WCmd.reply:
            let text = (msg["text"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            guard !text.isEmpty, let conv = e.conversation(id) else { reply = ["ok": false, "msg": "Chat not found"]; break }
            e.sendText(text, in: conv)
            reply["msg"] = "Sent"
        case WCmd.messages:
            reply["msgs"] = WCodec.encode(messages(id)) ?? Data()
            if let conv = e.conversation(id), conv.unread > 0 { conv.unread = 0; e.save() }
            return reply
        default: break
        }
        if let data = WCodec.encode(snapshot()) { reply["snap"] = data }
        Task { await e.sync() }
        return reply
    }

    // MARK: Voice from the watch

    /// kind: note, task, expense, requirement. The text is what the person said.
    private func voice(kind: String, text: String) -> [String: Any] {
        let e = SyncEngine.shared
        guard !text.isEmpty else { return ["ok": false, "msg": "Nothing heard"] }
        switch kind {
        case "task":
            // "Ask Rahul to send site photos by 5 pm" → task for Rahul in your chat with him.
            var title = text
            var who: Contact?
            let lower = text.lowercased()
            let contacts = (try? e.context?.fetch(FetchDescriptor<Contact>())) ?? []
            for c in contacts where !c.name.isEmpty {
                let first = c.name.split(separator: " ").first.map(String.init)?.lowercased() ?? ""
                if !first.isEmpty, lower.contains(first) { who = c; break }
            }
            if let who, let r = title.range(of: "^(ask|tell|remind)\\s+\\S+\\s+(to\\s+)?", options: [.regularExpression, .caseInsensitive]) {
                title = String(title[r.upperBound...])
            }
            var d = SyncEngine.TaskDraft()
            d.title = title.prefix(1).uppercased() + title.dropFirst()
            d.dueAt = Self.dateIn(text)
            d.assignees = [who?.userID ?? e.me]
            let conv = who.map { e.directConversation(with: $0) } ?? DemoChats.notesToSelf(e)
            _ = e.createTask(d, in: conv)
            return ["ok": true, "msg": who.map { "Task for \($0.name) ✓" } ?? "Task saved ✓"]
        case "expense":
            // "500 fuel Sharma Builders" → paid expense (or one waiting for the owner) in that company's book.
            let amount = Self.number(in: text)
            guard amount > 0 else { return ["ok": false, "msg": "Say the amount, e.g. “500 fuel”"] }
            let compFetch = try? e.context?.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))
            let comps: [AttRecord] = compFetch ?? []
            let lower = text.lowercased()
            let comp = comps.first { !$0.company.name.isEmpty && lower.contains($0.company.name.lowercased()) }
            var what = text.replacingOccurrences(of: "₹", with: "").replacingOccurrences(of: "rs", with: "", options: .caseInsensitive)
            if let comp { what = what.replacingOccurrences(of: comp.company.name, with: "", options: .caseInsensitive) }
            what = what.components(separatedBy: CharacterSet.decimalDigits.union(.punctuationCharacters)).joined().trimmingCharacters(in: .whitespaces)
            var fd = FinData(); fd.title = what.isEmpty ? "Expense" : what.prefix(1).uppercased() + what.dropFirst()
            let book = comp?.id ?? "personal"
            let mineToApprove = comp == nil || comp?.company.ownerID == e.me
            e.finSave(nil, book: book, date: .now, amount: amount, direction: "out", status: mineToApprove ? "paid" : "pending", category: "", data: fd)
            return ["ok": true, "msg": "\(Money.format(amount)) \(fd.title)" + (comp.map { " · \($0.company.name)" } ?? "") + (mineToApprove ? " ✓" : " · sent for approval")]
        case "requirement":
            // "50 bags cement urgent" → requirement in the store I use most recently.
            guard let ctx = e.context else { return ["ok": false] }
            let stores = ((try? ctx.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.kind == "store" && !$0.deleted }))) ?? []).sorted { $0.updatedAt > $1.updatedAt }
            guard let store = stores.first else { return ["ok": false, "msg": "No store yet — set one up in Stock on your iPhone"] }
            var d = BuildData()
            let qty = Self.number(in: text)
            var words = text.split(separator: " ").map(String.init)
            let urgent = words.contains { $0.lowercased() == "urgent" }
            words.removeAll { $0.lowercased() == "urgent" || Double($0) != nil }
            let unit = words.first.map { ["bags", "bag", "kg", "nos", "pcs", "litres", "liters", "boxes", "box", "tons", "ton", "sqft", "ft", "m"].contains($0.lowercased()) ? $0 : "" } ?? ""
            if !unit.isEmpty { words.removeFirst() }
            d["name"] = words.joined(separator: " ").trimmingCharacters(in: .whitespaces)
            if qty > 0 { d["qty"] = qty == qty.rounded() ? String(Int(qty)) : String(qty) }
            d["unit"] = unit
            if urgent { d["priority"] = "Urgent" }
            d["note"] = "From Apple Watch: \(text)"
            _ = e.reqRaise(store: store, item: nil, data: d)
            return ["ok": true, "msg": "Requirement raised ✓ · \(store.title)"]
        default:
            e.sendText(text, in: DemoChats.notesToSelf(e))
            return ["ok": true, "msg": "Saved to Notes to self ✓"]
        }
    }

    private static func number(in text: String) -> Double {
        let r = text.range(of: "[0-9]+([.,][0-9]+)?", options: .regularExpression)
        return r.flatMap { Double(text[$0].replacingOccurrences(of: ",", with: "")) } ?? 0
    }
    private static func dateIn(_ text: String) -> Date? {
        guard let det = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.date.rawValue) else { return nil }
        return det.firstMatch(in: text, range: NSRange(text.startIndex..., in: text))?.date
    }

    private func messages(_ convID: String) -> [WMessage] {
        let e = SyncEngine.shared
        guard let ctx = e.context else { return [] }
        var d = FetchDescriptor<Message>(predicate: #Predicate { $0.convID == convID && !$0.deleted }, sortBy: [SortDescriptor(\.createdAt, order: .reverse)])
        d.fetchLimit = 25
        let me = e.me
        return ((try? ctx.fetch(d)) ?? []).reversed().map { m in
            WMessage(id: m.id, mine: m.senderID == me, sender: m.isSystem ? "" : (m.senderID == me ? "You" : e.name(of: m.senderID)),
                     text: m.text.isEmpty ? "📎 Attachment" : m.text, at: m.createdAt)
        }
    }

    private func punch(_ companyID: String, lat: Double?, lon: Double?) async -> [String: Any] {
        let e = SyncEngine.shared
        guard let c = e.attRecord(companyID),
              let m = e.attAll("member", company: companyID).first(where: { !$0.deleted && $0.member.userID == e.me }) else {
            return ["ok": false, "msg": "You're not in this company"]
        }
        let cd = c.company.rules(for: m.member)
        let block = watchBlock(cd, m)
        guard block.isEmpty else { return ["ok": false, "msg": block] }
        var la = lat, lo = lon, dist: Double? = nil
        if cd.needGeo {
            var l: CLLocation? = (la != nil && lo != nil) ? CLLocation(latitude: la!, longitude: lo!) : nil
            if l == nil { l = await AttLocator.shared.current() }
            guard let loc = l else { return ["ok": false, "msg": "Couldn't get your location"] }
            la = loc.coordinate.latitude; lo = loc.coordinate.longitude
            dist = AttLocator.distance(loc, cd)
            if let d = dist, d > cd.radius { return ["ok": false, "msg": "You're \(Int(d)) m from the office — punch there"] }
        }
        let r = e.attPunch(m, company: c, method: "watch", lat: la, lon: lo, distance: dist)
        let t = Date.now.formatted(date: .omitted, time: .shortened)
        var reply: [String: Any] = ["ok": r == "in" || r == "out", "msg": r == "in" ? "Punched in at \(t)" : r == "out" ? "Punched out at \(t)" : r == "soon" ? "Punched in just now. Punch out after a minute." : "Already punched in and out today"]
        if let data = WCodec.encode(snapshot()) { reply["snap"] = data }
        return reply
    }
}

extension WatchBridge: WCSessionDelegate {
    nonisolated func session(_ session: WCSession, activationDidCompleteWith activationState: WCSessionActivationState, error: Error?) {
        Task { @MainActor in WatchBridge.shared.pushSoon() }
    }
    nonisolated func sessionDidBecomeInactive(_ session: WCSession) {}
    nonisolated func sessionDidDeactivate(_ session: WCSession) { session.activate() }
    nonisolated func sessionWatchStateDidChange(_ session: WCSession) {
        Task { @MainActor in WatchBridge.shared.pushSoon() }
    }

    nonisolated func session(_ session: WCSession, didReceiveMessage message: [String: Any], replyHandler: @escaping ([String: Any]) -> Void) {
        let msg = WatchBridge.sendable(message)
        Task { @MainActor in
            let r = await WatchBridge.shared.handle(msg.value)
            replyHandler(r)
        }
    }

    /// Queued from the watch while the phone was away: carried out when it arrives.
    nonisolated func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) {
        let msg = WatchBridge.sendable(userInfo)
        Task { @MainActor in
            _ = await WatchBridge.shared.handle(msg.value)
            WatchBridge.shared.push()
        }
    }

    struct Box: @unchecked Sendable { let value: [String: Any] }
    nonisolated static func sendable(_ d: [String: Any]) -> Box { Box(value: d) }
}
