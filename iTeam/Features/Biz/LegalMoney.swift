import SwiftData
import SwiftUI

// MARK: - Legal: case expenses (separate from fees) and the case discussion
//
// Expenses: court fee stamps, filing, xerox, certified copies, travel… "To recover" counts in what the client owes.
// Every expense is written into core Finance (the matter's company, or Personal); a recovered expense is recorded
// as money received back. The client never sees "Not recoverable" expenses or "Team only" comments — and a team-only
// comment is never sent into a chat the client is in (it stays on your devices instead). Same on Android (LegalMoney.kt).

enum LegalMoney {
    static let expenseTypes = ["Court fee stamps", "Filing & process fees", "Typing & xerox", "Certified copies", "Notary & affidavit",
                               "Travel", "Courier & postage", "Clerk charges", "Counsel / senior advocate fees", "Other"]
    static let teamOnly = "Team only (not the client)"

    struct Totals { var feesDue = 0.0, feesPaid = 0.0, toRecover = 0.0, recovered = 0.0, spent = 0.0
        var totalDue: Double { feesDue + toRecover } }

    static func totals(_ kids: [BizRecord]) -> Totals {
        var t = Totals()
        for c in kids where !c.deleted {
            if c.kind == "fee" { if c.status == "Paid" { t.feesPaid += c.amount } else { t.feesDue += c.amount } }
            if c.kind == "expense" {
                t.spent += c.amount
                if c.status == "To recover" { t.toRecover += c.amount } else if c.status == "Recovered" { t.recovered += c.amount }
            }
        }
        return t
    }

    /// What the client may see of a matter's records.
    static func clientCanSee(_ c: BizRecord) -> Bool {
        if c.kind == "expense" { return c.status != "Not recoverable" }
        if c.kind == "comment" { return c.subtitle != teamOnly }
        return true
    }

    /// Is the matter's client a member of this chat?
    @MainActor static func clientIn(_ convID: String, subject: String, engine: SyncEngine) -> Bool {
        guard !subject.isEmpty, let c = engine.conversation(convID) else { return false }
        return c.isMember(subject)
    }
}

@MainActor
extension SyncEngine {
    /// Legal expense → Finance (spent), and the recovery → Finance (received back).
    func legalBridge(_ p: BizPayload) {
        guard p.module == "legal", p.kind == "expense" else { return }
        let pid = p.parentID
        let matter = try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == pid })).first
        var book = matter?.extra["company"] ?? ""
        if book.isEmpty || attRecord(book)?.company.isStaff(me) != true { book = "personal" }
        let caseName = matter?.title ?? ""
        func put(_ id: String, dir: String, cat: String, title: String, on: Bool) {
            let existing = try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.id == id })).first
            guard on || existing != nil else { return }
            var fd = existing?.d ?? FinData()
            fd.title = title; fd.party = caseName; fd.reference = p.subtitle
            if let m = p.extra?["Payment mode"], !m.isEmpty { fd.mode = m }
            finSave(existing, id: id, book: book, date: p.date ?? .now, amount: p.amount, direction: dir, status: "paid", category: cat, data: fd,
                    deleted: p.deleted || !on || p.amount == 0)
        }
        // Paid by the client directly: nothing left our pocket.
        let byClient = (p.extra?["Paid by (advocate / client / firm)"] ?? "").localizedCaseInsensitiveContains("client")
        put("fin_le_" + p.id, dir: "out", cat: "Legal expenses", title: "Case expense: \(p.subtitle) — \(caseName)", on: !byClient)
        put("fin_lr_" + p.id, dir: "in", cat: "Reimbursements", title: "Expense recovered: \(p.subtitle) — \(caseName)", on: p.status == "Recovered" && !byClient)
    }
}

/// Fees, expenses, received and balance — on the matter.
struct LegalMoneySection: View {
    let kids: [BizRecord]
    var body: some View {
        let t = LegalMoney.totals(kids)
        if t.feesDue + t.feesPaid + t.spent > 0 {
            Section {
                LabeledContent("Fees due", value: BizSpecs.money(t.feesDue))
                LabeledContent("Expenses to recover", value: BizSpecs.money(t.toRecover))
                LabeledContent("Total due from client", value: BizSpecs.money(t.totalDue)).font(.headline)
                LabeledContent("Received (fees + expenses)", value: BizSpecs.money(t.feesPaid + t.recovered))
                LabeledContent("All case expenses", value: BizSpecs.money(t.spent))
            } header: { Text("Money on this matter") }
        }
    }
}
