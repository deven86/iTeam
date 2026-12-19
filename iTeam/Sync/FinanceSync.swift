import Foundation
import SwiftData
import UserNotifications

extension FinItem {
    init(_ r: FinRecord) {
        id = r.id; kind = r.kind; book = r.book; date = r.date; amount = r.amount; direction = r.direction
        status = r.status; category = r.category; deleted = r.deleted; at = r.updatedAt; data = r.data
    }
}

extension EventApplier {
    /// Personal books: only my own devices. Company books: the owner and admins of that company.
    /// Approvals and decisions on a company's payments: only the owner.
    func applyFinance(_ p: FinPayload, _ e: Event, conv: Conversation?, personal: Bool) -> Result {
        var n = 0
        // An import sends many entries at once: one summary line in the chat instead of one per entry (18 Dec 2026).
        let firstBook = p.items.first?.book ?? "personal"
        let adminConv: String? = firstBook == "personal" ? nil
            : (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.id == firstBook })).first)?.company.adminConvID
        let bulk = p.items.count > 1 && adminConv != nil && conv?.id == adminConv
        var added = 0, addIn = 0.0, addOut = 0.0
        for it in p.items {
            let id = it.id
            let ex = try? ctx.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.id == id })).first
            if let ex, it.at < ex.updatedAt { continue }
            var bookOwner = ""
            if it.book == "personal" {
                guard e.from == me else { continue }
            } else {
                let cid = it.book
                guard let comp = try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.id == cid })).first?.company,
                      comp.isStaff(e.from) else { continue }
                bookOwner = comp.ownerID
                // Only the owner decides on an approval, and only the owner deletes.
                if let ex, ex.status == "pending", it.status != "pending", e.from != comp.ownerID { continue }
                if it.deleted, e.from != comp.ownerID, ex?.by != e.from { continue }
            }
            let r = ex ?? { let x = FinRecord(id: it.id); x.createdAt = e.at; x.by = e.from; ctx.insert(x); return x }()
            let wasPending = r.status == "pending"
            // A receipt / voucher once issued is locked (19 Dec 2026): its number and details, and the entry's amount and
            // direction, stay as they were — whoever sends a change. Payment papers are never renumbered or altered.
            var data = it.data, amount = it.amount, direction = it.direction
            // Only the company's owner issues originals: a new number from anyone else is not accepted.
            if ex?.d.voucherNo?.isEmpty ?? true, it.book != "personal", var nd = try? JSONDecoder().decode(FinData.self, from: it.data),
               !(nd.voucherNo ?? "").isEmpty, e.from != bookOwner {
                nd.voucherNo = nil; nd.voucherKind = nil; nd.voucherAt = nil; nd.voucherBy = nil; nd.voucherParty = nil
                nd.voucherMode = nil; nd.voucherRef = nil; nd.voucherPurpose = nil; nd.voucherPreparedBy = nil
                data = (try? JSONEncoder().encode(nd)) ?? it.data
            }
            if let ex, let no = ex.d.voucherNo, !no.isEmpty {
                let old = ex.d
                var nd = (try? JSONDecoder().decode(FinData.self, from: it.data)) ?? old
                nd.voucherNo = old.voucherNo; nd.voucherKind = old.voucherKind; nd.voucherAt = old.voucherAt; nd.voucherBy = old.voucherBy
                nd.voucherParty = old.voucherParty; nd.voucherMode = old.voucherMode; nd.voucherRef = old.voucherRef
                nd.voucherPurpose = old.voucherPurpose; nd.voucherPreparedBy = old.voucherPreparedBy
                data = (try? JSONEncoder().encode(nd)) ?? ex.data
                amount = ex.amount; direction = ex.direction
            }
            r.kind = it.kind; r.book = it.book; r.date = it.date; r.amount = amount; r.direction = direction
            r.status = it.status; r.category = it.category; r.data = data; r.updatedAt = it.at
            if it.deleted && !r.deleted { r.deleted = true; r.deletedBy = e.from }
            n += 1
            if bulk, ex == nil, !r.deleted, it.status != "pending" { added += 1; if r.isIn { addIn += r.amount } else { addOut += r.amount } }
            if let conv, !personal, it.book != "personal", !(bulk && ex == nil && !r.deleted && it.status != "pending") {
                let who = e.from == me ? "You" : engine.name(of: e.from)
                let what = "\(Fin.money(it.amount)) \(r.isIn ? "income" : "expense") — \(r.d.title.isEmpty ? r.category : r.d.title)"
                let line: String
                if r.deleted { line = "🗑 \(who) deleted \(what)" }
                else if it.status == "pending" { line = "💸 \(who) asked approval for \(what)" }
                else if wasPending && it.status == "paid" || wasPending && it.status == "due" { line = "✅ \(who) approved \(what)" }
                else if it.status == "rejected" { line = "❌ \(who) rejected \(what)" }
                else { line = ex == nil ? "💰 \(who) added \(what)" : "💰 \(who) updated \(what)" }
                system(conv, line, at: e.at)
                if e.from != me && it.status == "pending" {
                    ctx.insert(ActivityItem(kind: .approval, text: line, convID: conv.id, actorID: e.from, date: e.at))
                }
            }
        }
        if added > 0, let conv, !personal {
            let who = e.from == me ? "You" : engine.name(of: e.from)
            system(conv, "📥 \(who) imported \(added) entries — \(Fin.money(addIn)) in, \(Fin.money(addOut)) out", at: e.at)
        }
        if n > 0 { FinReminders.update(engine) }
        return n > 0 ? .applied : .ignored
    }
}

@MainActor
extension SyncEngine {
    /// Companies (from Attendance) where I'm the owner or an admin — they become Finance books.
    var finBooks: [(id: String, name: String)] {
        let all = (try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? []
        return [("personal", "Personal")] + all.filter { $0.company.isStaff(me) }.map { ($0.id, $0.company.name) }
    }

    func finSend(_ items: [FinItem], book: String, loud: Bool = false, preview: String? = nil, uploads: [String: String] = [:]) {
        let body = Event.Body.finance(FinPayload(items: items))
        if book != "personal", let comp = attRecord(book)?.company, let g = conversation(comp.adminConvID), !g.left {
            send(body, in: g, loud: loud, preview: preview, uploads: uploads)
        } else {
            sendPersonal(body)
        }
    }

    func finSave(_ r: FinRecord?, id: String? = nil, kind: String = "entry", book: String, date: Date, amount: Double, direction: String,
                 status: String, category: String, data: FinData, deleted: Bool = false, uploads: [String: String] = [:]) {
        let item = FinItem(id: r?.id ?? id ?? "fin_" + UUID().uuidString, kind: kind, book: book, date: date, amount: amount, direction: direction,
                           status: status, category: category, deleted: deleted, at: .now, data: (try? JSONEncoder().encode(data)) ?? Data())
        let ask = status == "pending" && r?.status != "pending"
        finSend([item], book: book, loud: ask, preview: ask ? "💸 Approval needed: \(Fin.money(amount)) — \(data.title.isEmpty ? category : data.title)" : nil, uploads: uploads)
    }

    /// A document number (receipt, voucher, shop bill) from our server, handed out once. A company's counter is shared by
    /// everyone issuing in it, so two papers in a company never carry the same number; floor = the highest number known here.
    func docNumber(book: String, series: String, floor: Int) async throws -> Int {
        let safe = String(book.map { ($0.isASCII && ($0.isLetter || $0.isNumber)) || "._:-".contains($0) ? $0 : "_" })
        let name = String(((book == "personal" ? "personal" : "co|" + safe) + "|" + series).prefix(120))
        do { return try await RelayClient.shared.nextNumber(name: name, floor: floor) } catch { throw VoucherError.offline }
    }

    /// Who issues originals in this book: the company's owner (or me, in my personal book).
    func voucherOwner(_ book: String) -> String {
        if book == "personal" { return me }
        let cid = book
        return (try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.id == cid })).first)?.company.ownerID ?? ""
    }
    func canIssueVoucher(_ book: String) -> Bool { voucherOwner(book) == me }

    private func voucherFloor(_ kind: Voucher.Kind, book: String, year: Int) -> Int {
        let pre = "\(kind.prefix)-\(year)-"
        let bk = book
        let all = (try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.book == bk }))) ?? []
        let used = all.compactMap { r -> Int? in guard let n = r.d.voucherNo, n.hasPrefix(pre) else { return nil }; return Int(n.dropFirst(pre.count)) }.max() ?? 0
        return max(used, UserDefaults.standard.integer(forKey: "voucher.\(kind.rawValue).\(book).\(year)"))
    }

    /// The number shown before issuing (a preview: the real one comes from the server when issued).
    func voucherNext(_ kind: Voucher.Kind, book: String) -> String {
        let year = Calendar.current.component(.year, from: .now)
        return "\(kind.prefix)-\(year)-" + String(format: "%04d", voucherFloor(kind, book: book, year: year) + 1)
    }

    enum VoucherError: LocalizedError {
        case notOwner(String), offline
        var errorDescription: String? {
            switch self {
            case .notOwner(let n): "Only the owner (\(n)) can issue the original. Once it is issued, you can make a copy."
            case .offline: "Couldn’t reach the iTeam server to get the number. Check the internet and try again — nothing was issued."
            }
        }
    }

    /// Issues the receipt / voucher (saved in its Finance entry, number locked) — or returns the one issued before.
    /// 19 Dec 2026: only the owner issues originals, and the number comes from our server, which hands each number out
    /// once — so no two papers in a company carry the same number, even from the owner's phone and PC at the same moment.
    func issueVoucher(_ v: Voucher) async throws -> (voucher: Voucher, duplicate: Bool) {
        let eid = v.entryID
        let entry = eid.isEmpty ? nil : (try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.id == eid })))?.first
        if let entry, let no = entry.d.voucherNo, !no.isEmpty { return (Voucher.issued(entry) ?? v, true) }
        guard canIssueVoucher(v.book) else { let o = voucherOwner(v.book); throw VoucherError.notOwner(o.isEmpty ? "the company owner" : name(of: o)) }
        let year = Calendar.current.component(.year, from: .now)
        let floor = voucherFloor(v.kind, book: v.book, year: year)
        let n = try await docNumber(book: v.book, series: v.kind.prefix + "|" + String(year), floor: floor)
        // Another issue may have run while waiting: if this entry got its number meanwhile, it is a copy.
        if let entry, let no = entry.d.voucherNo, !no.isEmpty { return (Voucher.issued(entry) ?? v, true) }
        let no = "\(v.kind.prefix)-\(year)-" + String(format: "%04d", n)
        UserDefaults.standard.set(n, forKey: "voucher.\(v.kind.rawValue).\(v.book).\(year)")
        var d = entry?.d ?? FinData()
        if entry == nil { d.title = v.purpose; d.party = v.party; d.mode = v.mode; d.reference = v.reference }
        d.voucherNo = no; d.voucherKind = v.kind.rawValue; d.voucherAt = Date.now.timeIntervalSince1970 * 1000; d.voucherBy = me
        d.voucherParty = v.party.trimmingCharacters(in: .whitespaces); d.voucherMode = v.mode; d.voucherRef = v.reference.trimmingCharacters(in: .whitespaces)
        d.voucherPurpose = v.purpose.trimmingCharacters(in: .whitespaces); d.voucherPreparedBy = v.preparedBy.trimmingCharacters(in: .whitespaces)
        let id = entry?.id ?? "fin_" + UUID().uuidString
        if let entry {
            finSave(entry, book: entry.book, date: entry.date, amount: entry.amount, direction: entry.direction, status: entry.status, category: entry.category, data: d)
        } else {
            finSave(nil, id: id, book: v.book, date: v.date, amount: v.amount, direction: v.kind == .receipt ? "in" : "out", status: "paid",
                    category: v.kind == .receipt ? "Receipt" : "Payment voucher", data: d)
        }
        var out = v; out.number = no; out.entryID = id
        return (out, false)
    }

    func finDelete(_ r: FinRecord) {
        finSave(r, book: r.book, date: r.date, amount: r.amount, direction: r.direction, status: r.status, category: r.category, data: r.d, deleted: true)
    }

    func finDecide(_ r: FinRecord, approve: Bool, note: String) {
        var d = r.d; d.decidedBy = me; d.decisionNote = note
        finSave(r, book: r.book, date: r.date, amount: r.amount, direction: r.direction,
                status: approve ? (r.date > .now ? "due" : "paid") : "rejected", category: r.category, data: d)
    }

    /// Paying a due / recurring item: records the payment, and moves a recurring item to its next date.
    func finMarkPaid(_ r: FinRecord) {
        let d = r.d
        if d.repeatRule != "none" {
            var paid = d; paid.repeatRule = "none"
            finSave(nil, book: r.book, date: .now, amount: r.amount, direction: r.direction, status: "paid", category: r.category, data: paid)
            finSave(r, book: r.book, date: Fin.next(r.date, d.repeatRule), amount: r.amount, direction: r.direction, status: "due", category: r.category, data: d)
        } else {
            finSave(r, book: r.book, date: .now, amount: r.amount, direction: r.direction, status: "paid", category: r.category, data: d)
        }
    }

    /// Money recorded in other modules, shown in Finance without copying it (always up to date).
    func finModuleLines() -> [FinLine] {
        var out: [FinLine] = []
        let me = self.me
        let biz = (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { !$0.deleted && $0.amount != 0 }))) ?? []
        for r in biz where r.ownerID == me && !r.parentID.isEmpty || (r.ownerID == me && r.module == "bills") {
            guard let spec = BizSpecs.spec(r.module) else { continue }
            let paid = r.status == "Paid"
            let parent = r.parentID.isEmpty ? nil : biz.first { $0.id == r.parentID }
            var isIn: Bool?, status = paid ? "paid" : "due"
            switch (r.module, r.kind) {
            case ("khata", "got"), ("rent", "payment"): isIn = true; status = "paid"
            case ("khata", "gave"): isIn = true; status = "due"
            case ("tuition", "fee"), ("legal", "fee"), ("clinic", "bill"): isIn = true
            case ("rent", "charge"): if !paid { isIn = true; status = "due" }
            case ("bills", "bill"), ("kids", "fee"): isIn = false
            case ("travel", "booking"), ("travel", "expense"), ("petcare", "vet"), ("petcare", "grooming"): isIn = false; status = "paid"
            default: isIn = nil
            }
            guard let isIn else { continue }
            let link = "iteam://item/biz/\(r.module)/\(r.parentID.isEmpty ? r.id : r.parentID)"
            out.append(FinLine(id: "biz_" + r.id, date: r.date ?? r.due ?? r.createdAt, amount: abs(r.amount), isIn: isIn, status: status,
                               category: spec.title, title: r.title, party: parent?.title ?? r.subtitle, source: spec.title, link: link, record: nil))
        }
        let exps = (try? context.fetch(FetchDescriptor<Expense>(predicate: #Predicate { !$0.deleted }))) ?? []
        for x in exps where x.paidBy == me || x.addedBy == me {
            out.append(FinLine(id: "exp_" + x.id, date: x.date, amount: x.amount, isIn: false, status: "paid", category: x.category.isEmpty ? "Task expense" : x.category,
                               title: x.title, party: task(x.taskID)?.title ?? "", source: "Tasks", link: "iteam://task/\(x.taskID)", record: nil))
        }
        return out
    }
}

@MainActor
enum FinReminders {
    static func update(_ engine: SyncEngine) {
        let center = UNUserNotificationCenter.current()
        center.getPendingNotificationRequests { reqs in
            let old = reqs.map(\.identifier).filter { $0.hasPrefix("fin.") }
            center.removePendingNotificationRequests(withIdentifiers: old)
        }
        let due = ((try? engine.context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { !$0.deleted && $0.status == "due" }))) ?? [])
            .filter { $0.date > .now.addingTimeInterval(-86400) }.sorted { $0.date < $1.date }.prefix(8)
        for r in due {
            let c = UNMutableNotificationContent()
            c.title = r.isIn ? "Money to receive today" : "Payment due today"
            c.body = "\(Fin.money(r.amount)) — \(r.d.title.isEmpty ? r.category : r.d.title)"
            c.sound = .default
            c.userInfo = ["tab": "finance"]
            var dc = Calendar.current.dateComponents([.year, .month, .day], from: r.date); dc.hour = 9; dc.minute = 30
            center.add(UNNotificationRequest(identifier: "fin.\(r.id)", content: c, trigger: UNCalendarNotificationTrigger(dateMatching: dc, repeats: false)))
        }
        // Bounced cheques: a daily nudge until they're resolved.
        let bounced = ((try? engine.context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { !$0.deleted }))) ?? []).filter { $0.d.chequeStatus == "bounced" }.prefix(3)
        for r in bounced {
            let c = UNMutableNotificationContent()
            c.title = "Bounced cheque — follow up"
            c.body = "\(Fin.money(r.amount)) · cheque \(r.d.chequeNo) · \(r.d.party)"
            c.userInfo = ["tab": "finance"]
            var dc = DateComponents(); dc.hour = 11; dc.minute = 0
            center.add(UNNotificationRequest(identifier: "fin.b.\(r.id)", content: c, trigger: UNCalendarNotificationTrigger(dateMatching: dc, repeats: true)))
        }
    }
}
