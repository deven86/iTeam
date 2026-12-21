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
    /// The matter, when the person looking may remind the client (the advocate who owns it).
    var matter: BizRecord? = nil
    @EnvironmentObject var engine: SyncEngine
    @State private var asking = false
    @State private var sent = false

    private func reminder(_ t: LegalMoney.Totals, _ m: BizRecord) -> String {
        var s = "Reminder: \(BizSpecs.money(t.totalDue)) is due on \"\(m.title)\""
        var parts: [String] = []
        if t.feesDue > 0 { parts.append("fees \(BizSpecs.money(t.feesDue))") }
        if t.toRecover > 0 { parts.append("case expenses \(BizSpecs.money(t.toRecover))") }
        if !parts.isEmpty { s += " (" + parts.joined(separator: ", ") + ")" }
        return s + ". Kindly arrange the payment. — \(engine.myName)"
    }

    var body: some View {
        let t = LegalMoney.totals(kids)
        if t.feesDue + t.feesPaid + t.spent > 0 {
            Section {
                LabeledContent("Fees due", value: BizSpecs.money(t.feesDue))
                LabeledContent("Expenses to recover", value: BizSpecs.money(t.toRecover))
                LabeledContent("Total due from client", value: BizSpecs.money(t.totalDue)).font(.headline)
                LabeledContent("Received (fees + expenses)", value: BizSpecs.money(t.feesPaid + t.recovered))
                LabeledContent("All case expenses", value: BizSpecs.money(t.spent))
                if let m = matter, t.totalDue > 0 {
                    // The client on iTeam gets it in our own chat; anyone else through the share sheet (WhatsApp, SMS…).
                    if !m.subjectID.isEmpty, m.subjectID != engine.me, engine.contact(m.subjectID) != nil {
                        Button { asking = true } label: { Label(sent ? "Reminder sent" : "Remind the client", systemImage: sent ? "checkmark.circle.fill" : "bell.badge") }
                            .disabled(sent)
                            .confirmationDialog("Send this to \(engine.name(of: m.subjectID)) in your chat?", isPresented: $asking, titleVisibility: .visible) {
                                Button("Send reminder") {
                                    if let c = engine.contact(m.subjectID) { engine.sendText(reminder(t, m), in: engine.directConversation(with: c)); sent = true; Haptics.success() }
                                }
                            } message: { Text(reminder(t, m)) }
                    } else {
                        ShareLink(item: reminder(t, m)) { Label("Send a reminder to the client", systemImage: "square.and.arrow.up") }
                    }
                }
            } header: { Text("Money on this matter") }
        }
    }
}


/// A one-page paper for a fee or a case expense: Bill while it is due, Receipt once paid (15 Dec 2026).
/// On the client's phone the paid one is called a Payment voucher — the same facts, from the payer's side.
@MainActor
enum LegalPaper {
    static func paid(_ c: BizRecord) -> Bool { ["Paid", "Recovered"].contains(c.status) }
    static func name(_ c: BizRecord, isClient: Bool) -> String { paid(c) ? (isClient ? "Payment voucher" : "Receipt") : "Bill" }

    /// 21 Dec 2026: I keep this matter myself but I am the CLIENT in it (I'm here as… Client, or the matter names its
    /// advocate on record). Then a fee was paid TO that advocate: the receipt is in the advocate's name, not mine.
    static func ownClient(_ matter: BizRecord?, engine: SyncEngine) -> Bool {
        guard let m = matter, m.ownerID == engine.me, m.subjectID.isEmpty || m.subjectID == engine.me else { return false }
        return !(m.extra[LawPro.onRecord] ?? "").isEmpty || UserDefaults.standard.string(forKey: BizRole.key("legal")) == "client"
    }

    static func pdf(_ c: BizRecord, isClient: Bool, engine: SyncEngine) -> URL? {
        let pid = c.parentID
        let matter = try? engine.context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == pid })).first
        let advocate = matter.map { $0.ownerID == engine.me ? engine.myName : engine.name(of: $0.ownerID) } ?? ""
        let own = ownClient(matter, engine: engine)
        var advocate = advocate
        var client = matter.map { $0.subjectID.isEmpty ? "" : ($0.subjectID == engine.me ? engine.myName : engine.name(of: $0.subjectID)) } ?? ""
        if own, let m = matter {
            advocate = [m.extra[LawPro.onRecord], m.extra["Advocate in charge"]].compactMap { $0 }.first { !$0.isEmpty } ?? "______________________"
            let co = m.extra["company"] ?? ""
            client = engine.crmCompanies().first(where: { $0.id == co })?.name ?? engine.myName
        }
        let isClient = isClient && !own
        let title = name(c, isClient: isClient)
        let no = "L-" + String(c.id.suffix(6)).uppercased()
        let x = matter?.extra ?? [:]
        let court = [matter?.subtitle, x["Case number"], x["CNR"]].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
        let what = c.kind == "fee" ? "Professional fee" : "Case expense" + (c.subtitle.isEmpty ? "" : " — \(c.subtitle)")
        let when = (paid(c) ? (c.date ?? c.updatedAt) : (c.due ?? c.date ?? c.createdAt)).formatted(date: .abbreviated, time: .omitted)
        func row(_ k: String, _ v: String) -> String { v.isEmpty ? "" : "<tr><th style='text-align:left;width:34%'>\(k)</th><td>\(PDFMaker.esc(v))</td></tr>" }
        let body = "<h2>\(title) \(no)</h2><table>"
            + row("Matter", matter?.title ?? "") + row("Court / case no.", court)
            + row(paid(c) ? (isClient ? "Paid to" : "Received by") : "From", advocate)
            + row(paid(c) ? (isClient ? "Paid by" : "Received from") : "To", client)
            + row("For", [what, c.title].filter { !$0.isEmpty }.joined(separator: ": "))
            + row("Amount", BizSpecs.money(c.amount))
            + row(paid(c) ? "Date" : "Due by", when)
            + row("Status", c.status) + row("Note", c.notes)
            + "</table><p style='margin-top:28pt'>\(own && paid(c) ? "Advocate's signature" : "Signature"): ______________________</p>"
            + "<p style='font-size:9pt;color:#666'>Made from the matter's records in iTeam. Not a tax invoice.</p>"
        return PDFMaker.make(title: "\(title) \(no)", bodyHTML: body, fileName: "\(title) \(no)", module: "Law", icon: "building.columns.fill", colors: BizSpecs.legalBase.colors)
    }
}
