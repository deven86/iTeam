import SwiftUI
import SwiftData
import UserNotifications

// MARK: - Salary, salary day and promotion review (HR · owner and admins) — asked 11 Dec 2026 (A30)
//
// Records are AttRecord kind "pay" and travel like attendance: owner/admins write; the person gets their own
// pay setup and salary slips. Older app versions ignore the kind. Every paid salary is written into core Finance
// ("Salary & wages", the company's book) — the bridge rule.
//   setup  "attpay_setup_<member>"            how the person is paid (monthly / daily / hourly) and the amount
//   slip   "attpay_slip_<member>_<yyyy-MM>"   one month's salary: payable days, deductions, advance, net, paid
//   rules  "attpay_rules_<company>"           the company's salary day and who in Accounts pays
//   review "attpay_rev_<uuid>"                a promotion review: score, reasons, the owner's decision (staff only)

struct AttPayData: Codable, Equatable {
    var type = "setup"
    var userID = ""
    var name = ""
    // setup
    var payType = "month"      // month · day · hour
    var amount = 0.0
    // slip
    var month = ""             // yyyy-MM
    var payable = 0.0          // days (or hours for hourly)
    var gross = 0.0
    var bonus = 0.0
    var deduct = 0.0
    var advance = 0.0
    var net = 0.0
    var mode = "Bank"
    var paidOn: Date? = nil
    var notes = ""
    // rules
    var salaryDay = 0          // 1…28 (0 = not set)
    var accountsID = ""        // who pays salaries ("" = owner)
    // review
    var score = 0
    var decision = ""          // promote · notYet
    var reasons: [String] = []
    var byName = ""

    init() {}
    init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        func s(_ k: CodingKeys, _ v: String = "") -> String { (try? c.decodeIfPresent(String.self, forKey: k)) ?? v }
        func n(_ k: CodingKeys) -> Double { (try? c.decodeIfPresent(Double.self, forKey: k)) ?? 0 }
        type = s(.type, "setup"); userID = s(.userID); name = s(.name); payType = s(.payType, "month"); amount = n(.amount)
        month = s(.month); payable = n(.payable); gross = n(.gross); bonus = n(.bonus); deduct = n(.deduct); advance = n(.advance); net = n(.net)
        mode = s(.mode, "Bank"); paidOn = try? c.decodeIfPresent(Date.self, forKey: .paidOn); notes = s(.notes)
        salaryDay = (try? c.decodeIfPresent(Int.self, forKey: .salaryDay)) ?? 0; accountsID = s(.accountsID)
        score = (try? c.decodeIfPresent(Int.self, forKey: .score)) ?? 0; decision = s(.decision)
        reasons = (try? c.decodeIfPresent([String].self, forKey: .reasons)) ?? []; byName = s(.byName)
    }
}

extension AttRecord {
    var pay: AttPayData { (try? JSONDecoder().decode(AttPayData.self, from: data)) ?? AttPayData() }
}

enum Pay {
    static let types = [("month", "Monthly"), ("day", "Daily"), ("hour", "Hourly")]
    static func label(_ t: String) -> String { types.first { $0.0 == t }?.1 ?? "Monthly" }
    static func monthKey(_ d: Date) -> String { String(Att.key(d).prefix(7)) }
    static func monthDate(_ k: String) -> Date { Att.date(k + "-01") }
    static func monthName(_ k: String) -> String { monthDate(k).formatted(.dateTime.month(.wide).year()) }
    static func previousMonth(_ d: Date = .now) -> Date { Calendar.current.date(byAdding: .month, value: -1, to: d) ?? d }
    static func money(_ v: Double) -> String { Currency.money(v.rounded(), decimals: false) }

    /// Gross pay for a month from attendance: monthly × payable days ÷ days in month; daily × payable days; hourly × hours worked.
    static func gross(_ setup: AttPayData, _ s: Att.Summary, daysInMonth: Int) -> (units: Double, gross: Double) {
        switch setup.payType {
        case "day": return (s.payable, (setup.amount * s.payable).rounded())
        case "hour": let h = (Double(s.minutesWorked) / 60 * 10).rounded() / 10; return (h, (setup.amount * h).rounded())
        default: return (s.payable, (setup.amount * s.payable / Double(max(1, daysInMonth))).rounded())
        }
    }
}

// MARK: Sync

@MainActor
extension SyncEngine {
    func payAll(_ company: String) -> [AttRecord] { attAll("pay", company: company).filter { !$0.deleted } }
    func payRules(_ company: String) -> AttPayData? { attRecord("attpay_rules_" + company).flatMap { $0.deleted ? nil : $0.pay } }
    func paySetup(_ member: String) -> AttPayData? { attRecord("attpay_setup_" + member).flatMap { $0.deleted ? nil : $0.pay } }
    func paySlip(_ member: String, _ month: String) -> AttRecord? { attRecord("attpay_slip_\(member)_\(month)").flatMap { $0.deleted ? nil : $0 } }

    /// Owner/admins only. `member` nil = a company-wide record (rules). Reviews stay with the owner and admins.
    func paySave(company: AttRecord, member: AttRecord?, id: String, _ data: AttPayData, status: String = "", loud: Bool = false, preview: String? = nil) {
        var d = data
        if d.byName.isEmpty { d.byName = myName }
        if let m = member { d.userID = m.member.userID; if d.name.isEmpty { d.name = m.member.name.isEmpty ? name(of: m.member.userID) : m.member.name } }
        let item = AttItem(id: id, kind: "pay", companyID: company.id, memberID: member?.id ?? "", day: Att.key(.now), status: status,
                           deleted: false, data: AttItem.enc(d), by: me)
        attSend([item], company: company.company, about: d.type == "review" ? "" : (member?.member.userID ?? ""), loud: loud, preview: preview)
        PayFollow.update(self)
    }

    /// Marks one month's salary paid and writes it into Finance (company book, "Salary & wages").
    func payMarkPaid(company: AttRecord, member: AttRecord, _ slip: AttPayData) {
        var d = slip; d.type = "slip"; if d.paidOn == nil { d.paidOn = .now }
        let id = "attpay_slip_\(member.id)_\(d.month)"
        let nm = member.member.name.isEmpty ? name(of: member.member.userID) : member.member.name
        paySave(company: company, member: member, id: id, d, status: "paid", loud: true, preview: "💰 Salary paid — \(nm) · \(Pay.monthName(d.month))")
        var f = FinData(); f.title = "Salary — \(nm) — \(Pay.monthName(d.month))"; f.party = nm; f.mode = d.mode; f.note = d.notes
        finSave(nil, id: "fin_" + id, book: company.id, date: d.paidOn ?? .now, amount: d.net, direction: "out", status: "paid", category: "Salary & wages", data: f)
    }

    /// Promotion review for one person over the last `months` months, from every module that knows their work.
    func promotionScore(company: AttRecord, member m: AttRecord, months: Int = 3) -> (score: Int, reasons: [String]) {
        let c = company.company, cid = company.id, uid = m.member.userID
        var days: [Date] = []
        for i in 0..<months { days += Att.monthDays(Calendar.current.date(byAdding: .month, value: -i, to: .now) ?? .now) }
        days = days.filter { $0 <= .now }
        let s = Att.summary(member: m, company: c, days: days, entries: attAll("entry", company: cid).filter { $0.memberID == m.id && !$0.deleted },
                            leaves: attAll("leave", company: cid).filter { $0.memberID == m.id && !$0.deleted }, holidays: attAll("holiday", company: cid))
        var got = 0.0, out = 0.0, why: [String] = []
        // Attendance (35)
        if s.workingDays > 0 {
            let p = (Double(s.present) + Double(s.n("halfday")) * 0.5 + Double(s.n("leave"))) / Double(s.workingDays)
            got += 35 * p; out += 35
            why.append("\(p >= 0.92 ? "✅" : p >= 0.8 ? "➖" : "⚠️") Attendance \(Int(p * 100))% — \(s.present) present, \(s.n("absent")) absent, \(s.n("unpaid")) unpaid leave")
            // Punctuality (20)
            if s.present > 0 {
                let late = Double(s.n("late")) / Double(s.present)
                got += 20 * (1 - late); out += 20
                why.append("\(late <= 0.05 ? "✅" : late <= 0.15 ? "➖" : "⚠️") On time \(Int((1 - late) * 100))% — late \(s.n("late")) times")
            }
        } else { why.append("➖ No attendance in this period") }
        // Tasks (30): done, and done by the due date
        if !uid.isEmpty, let ctx = context {
            let since = Calendar.current.date(byAdding: .month, value: -months, to: .now) ?? .now
            let tasks = ((try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted }))) ?? [])
                .filter { $0.assignees.contains(uid) && $0.createdAt >= since }
            let done = tasks.filter { $0.status == .done }
            let withDue = done.filter { $0.dueAt != nil }
            let onTime = withDue.filter { t in (t.completedAt ?? .distantFuture) <= (t.dueAt ?? .distantPast).addingTimeInterval(86400) }.count
            let overdueOpen = tasks.filter { $0.status != .done && ($0.dueAt ?? .distantFuture) < .now }.count
            if !tasks.isEmpty {
                let doneRate = Double(done.count) / Double(tasks.count)
                let timeRate = withDue.isEmpty ? doneRate : Double(onTime) / Double(withDue.count)
                got += 30 * (doneRate * 0.5 + timeRate * 0.5); out += 30
                why.append("\(doneRate >= 0.8 && timeRate >= 0.8 ? "✅" : doneRate >= 0.6 ? "➖" : "⚠️") Tasks: \(done.count) of \(tasks.count) done, \(onTime) of \(withDue.count) on time\(overdueOpen > 0 ? ", \(overdueOpen) overdue" : "")")
            } else { why.append("➖ No tasks given in this period") }
        }
        // 13 Dec 2026 (fuller score, his "all the modules together"): meetings attended, approvals answered in time, CRM work.
        if !uid.isEmpty, let ctx = context {
            let since = Calendar.current.date(byAdding: .month, value: -months, to: .now) ?? .now
            // Meetings (10): of the meetings they were expected at, how many they attended.
            let meets = ((try? ctx.fetch(FetchDescriptor<Meeting>(predicate: #Predicate { !$0.deleted }))) ?? [])
                .filter { $0.start >= since && $0.end < .now && $0.status != "cancelled" && $0.expected.contains(uid) }
            if !meets.isEmpty {
                let went = meets.filter { $0.attended.contains(uid) }.count, r = Double(went) / Double(meets.count)
                got += 10 * r; out += 10
                why.append("\(r >= 0.85 ? "✅" : r >= 0.6 ? "➖" : "⚠️") Meetings: attended \(went) of \(meets.count)")
            }
            // Approvals (10): requests they had to approve — answered, and answered within 2 days.
            let appr = ((try? ctx.fetch(FetchDescriptor<Approval>())) ?? []).filter { $0.createdAt >= since && $0.approvers.contains(uid) }
            if !appr.isEmpty {
                let answered = appr.filter { $0.decisions[uid] != nil }
                let quick = answered.filter { ($0.decisions[uid]?.at ?? .distantFuture).timeIntervalSince($0.createdAt) <= 2 * 86_400 }.count
                let waiting = appr.filter { $0.decisions[uid] == nil && Date.now.timeIntervalSince($0.createdAt) > 2 * 86_400 }.count
                let r = (Double(answered.count) / Double(appr.count)) * 0.5 + (answered.isEmpty ? 0 : Double(quick) / Double(answered.count)) * 0.5
                got += 10 * r; out += 10
                why.append("\(r >= 0.8 ? "✅" : r >= 0.5 ? "➖" : "⚠️") Approvals: answered \(answered.count) of \(appr.count), \(quick) within 2 days\(waiting > 0 ? ", \(waiting) waiting over 2 days" : "")")
            }
            // CRM (10): leads in their hands — won, lost, and follow-ups kept up.
            let leads = ((try? ctx.fetch(FetchDescriptor<CRMLead>(predicate: #Predicate { !$0.deleted }))) ?? [])
                .filter { ($0.ownerID == uid || $0.assignees.contains(uid)) && ($0.updatedAt >= since || $0.createdAt >= since) && ($0.companyID.isEmpty || $0.companyID == cid) }
            if !leads.isEmpty {
                let won = leads.filter { $0.stage == "won" }.count, lost = leads.filter { $0.stage == "lost" }.count
                let open = leads.filter(\.isOpen), late = open.filter(\.followUpDue).count
                let closeRate = won + lost == 0 ? 0.5 : Double(won) / Double(won + lost)
                let followRate = open.isEmpty ? 1 : 1 - Double(late) / Double(open.count)
                let r = closeRate * 0.5 + followRate * 0.5
                got += 10 * r; out += 10
                why.append("\(r >= 0.7 ? "✅" : r >= 0.45 ? "➖" : "⚠️") CRM: \(won) won, \(lost) lost, \(open.count) open\(late > 0 ? ", \(late) follow-up\(late == 1 ? "" : "s") overdue" : "")")
            }
        }
        // Conduct (15): warnings, memos, disciplinary in force this year
        let year = Calendar.current.date(byAdding: .year, value: -1, to: .now) ?? .now
        let hr = attAll("hr", company: cid).filter { $0.memberID == m.id && !$0.deleted && $0.status != "revoked" && $0.createdAt >= year }
        let w = hr.filter { $0.hr.type == "warning" }.count, memo = hr.filter { $0.hr.type == "memo" }.count, disc = hr.filter { $0.hr.type == "disciplinary" }.count
        let conduct = disc > 0 ? 0.0 : memo > 0 ? 0.3 : w > 0 ? 0.6 : 1.0
        got += 15 * conduct; out += 15
        why.append(conduct == 1 ? "✅ No warnings this year" : "⚠️ Conduct: \(w) warning(s), \(memo) memo(s), \(disc) disciplinary")
        // Stock & procurement work (bonus line, not scored)
        if !uid.isEmpty, let ctx = context {
            let reqs = (try? ctx.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.kind == "req" && !$0.deleted && $0.companyID == cid }))) ?? []
            let pts = stockPoints(reqs).first { $0.id == uid }?.points ?? 0
            if pts > 0 { why.append("⭐ \(pts) badge points in Stock & procurement") }
        }
        return (out > 0 ? Int((got / out * 100).rounded()) : 0, why)
    }
}

// MARK: Salary day follow-up (local notifications on the owner's and Accounts' phones)

@MainActor
enum PayFollow {
    static func update(_ engine: SyncEngine) {
        let center = UNUserNotificationCenter.current()
        center.getPendingNotificationRequests { reqs in
            center.removePendingNotificationRequests(withIdentifiers: reqs.map(\.identifier).filter { $0.hasPrefix("pay.") })
        }
        guard let ctx = engine.context else { return }
        let me = engine.me
        let comps = ((try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? []).filter { $0.company.isStaff(me) }
        for comp in comps {
            guard let st = status(engine, comp), st.rules.salaryDay > 0, st.unpaid > 0 else { continue }
            let owner = comp.company.ownerID == me
            let accounts = st.rules.accountsID.isEmpty ? owner : st.rules.accountsID == me
            let cal = Calendar.current
            func at(_ d: Date, _ h: Int) -> DateComponents { var x = cal.dateComponents([.year, .month, .day], from: d); x.hour = h; x.minute = 0; return x }
            func add(_ id: String, _ title: String, _ body: String, _ dc: DateComponents) {
                let c = UNMutableNotificationContent(); c.title = title; c.body = body; c.sound = .default; c.userInfo = ["tab": "hr"]
                center.add(UNNotificationRequest(identifier: id, content: c, trigger: UNCalendarNotificationTrigger(dateMatching: dc, repeats: false)))
            }
            let what = "\(st.unpaid) salar\(st.unpaid == 1 ? "y" : "ies") for \(Pay.monthName(st.month)) — \(comp.company.name)"
            if accounts {
                if let before = cal.date(byAdding: .day, value: -2, to: st.due), before > .now { add("pay.b.\(comp.id)", "Salary day in 2 days", what, at(before, 10)) }
                if st.due > .now.addingTimeInterval(-36000) { add("pay.d.\(comp.id)", "Salary day today", what + " to pay", at(st.due, 10)) }
            }
            // Not marked paid after the salary day: Accounts is followed up and the owner is alerted, daily for a week.
            for i in 1...7 {
                guard let d = cal.date(byAdding: .day, value: i, to: st.due), d > .now else { continue }
                if owner { add("pay.o.\(comp.id).\(i)", "Salaries not paid yet", what + " · salary day was \(st.due.formatted(.dateTime.day().month()))", at(d, 11)) }
                else if accounts { add("pay.a.\(comp.id).\(i)", "Salaries still due", what, at(d, 10)) }
            }
        }
    }

    /// The month due on this month's salary day (last month), and how many people with a pay setup are not paid yet.
    static func status(_ engine: SyncEngine, _ comp: AttRecord) -> (rules: AttPayData, month: String, due: Date, unpaid: Int, total: Int)? {
        guard let rules = engine.payRules(comp.id), rules.salaryDay > 0 else { return nil }
        let cal = Calendar.current
        var dc = cal.dateComponents([.year, .month], from: .now); dc.day = min(rules.salaryDay, 28)
        let due = cal.date(from: dc) ?? .now
        let month = Pay.monthKey(Pay.previousMonth())
        let people = engine.attAll("member", company: comp.id).filter { !$0.deleted && $0.member.active && engine.paySetup($0.id) != nil }
        let unpaid = people.filter { engine.paySlip($0.id, month)?.status != "paid" }.count
        return (rules, month, due, unpaid, people.count)
    }
}

// MARK: Salaries screen

struct SalaryView: View {
    let companyID: String
    @EnvironmentObject var engine: SyncEngine
    @ObservedObject private var changes = AttChanges.shared
    @State private var month = Pay.previousMonth()
    @State private var data: AttData?
    @State private var rules = AttPayData()
    @State private var editRules = false
    @State private var open: SalaryRowID?

    struct Row: Identifiable { let id: String; let m: AttRecord; let name: String; let setup: AttPayData?; let units: Double; let gross: Double; let slip: AttRecord? }

    private func rows() -> [Row] {
        guard let d = data else { return [] }
        let key = Pay.monthKey(month), dim = Att.monthDays(month).count
        return d.members.filter { $0.member.active }.map { m in
            let setup = engine.paySetup(m.id)
            let g = setup.map { Pay.gross($0, d.summary(m, month: month), daysInMonth: dim) } ?? (units: d.summary(m, month: month).payable, gross: 0.0)
            return Row(id: m.id, m: m, name: d.name(m, engine), setup: setup, units: g.units, gross: g.gross, slip: engine.paySlip(m.id, key))
        }
    }

    var body: some View {
        let list = rows()
        let paid = list.filter { $0.slip?.status == "paid" }
        let due = list.filter { $0.setup != nil && $0.slip?.status != "paid" }
        List {
            Section {
                HStack(spacing: 8) {
                    AttTile(value: Pay.money(paid.reduce(0) { $0 + ($1.slip?.pay.net ?? 0) }), label: "Paid", icon: "checkmark.seal.fill", color: 0x34C759)
                    AttTile(value: Pay.money(due.reduce(0) { $0 + $1.gross }), label: "To pay", icon: Currency.icon(".circle.fill"), color: 0xFF9500)
                    AttTile(value: "\(list.filter { $0.setup == nil }.count)", label: "Pay not set", icon: "person.crop.circle.badge.questionmark", color: 0x8E8E93)
                }
                .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            }
            Section {
                DatePicker("Salary for", selection: $month, displayedComponents: .date)
                Button { editRules = true } label: {
                    LabeledContent("Salary day", value: rules.salaryDay > 0 ? "\(rules.salaryDay) of every month" : "Not set")
                }
                if rules.salaryDay > 0, let comp = engine.attRecord(companyID), let st = PayFollow.status(engine, comp), st.unpaid > 0 {
                    Label("\(st.unpaid) of \(st.total) salaries for \(Pay.monthName(st.month)) not paid · salary day \(st.due.formatted(.dateTime.day().month()))",
                          systemImage: st.due < .now ? "exclamationmark.triangle.fill" : "clock").foregroundStyle(st.due < .now ? .red : .orange).font(.subheadline)
                }
            } footer: { Text("Worked out from Attendance: monthly pay × payable days ÷ days in the month; daily pay × payable days; hourly pay × hours worked. Paid salaries go into Finance under “Salary & wages”.") }
            Section(Pay.monthName(Pay.monthKey(month))) {
                if list.isEmpty { Text("No employees in this company yet.").foregroundStyle(.secondary) }
                ForEach(list) { r in
                    Button { open = SalaryRowID(id: r.id) } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(r.name).foregroundStyle(.primary)
                                Text(r.setup.map { "\(Pay.label($0.payType)) \(Pay.money($0.amount)) · \(r.units.formatted()) \($0.payType == "hour" ? "h" : "days")" } ?? "Set pay")
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if let s = r.slip, s.status == "paid" { Text("Paid \(Pay.money(s.pay.net))").font(.caption.bold()).foregroundStyle(.green) }
                            else if r.setup != nil { Text(Pay.money(r.gross)).font(.subheadline.bold()) }
                        }
                    }
                }
            }
            .lookRows()
        }
        .lookScreen()
        .navigationTitle("Salaries").navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .secondaryAction) {
                ShareMenu(title: "Salaries \(Pay.monthName(Pay.monthKey(month)))", text: { sheetText(list) }, html: { sheetHTML(list) }, label: "Export (PDF)",
                          module: "HR · Salaries", icon: Currency.icon(".circle.fill"), colors: [0x34C759, 0x0A84FF],
                          charts: { [PDFChart(kind: .bar, title: "Pay this month", labels: list.prefix(20).map(\.name), values: list.prefix(20).map { $0.slip?.pay.net ?? $0.gross })] })
            }
        }
        .task(id: changes.stamp) { reload() }
        .sheet(isPresented: $editRules) { SalaryRulesSheet(companyID: companyID, rules: rules) }
        .sheet(item: $open) { o in
            if let r = list.first(where: { $0.id == o.id }), let comp = engine.attRecord(companyID) {
                SalarySlipSheet(company: comp, member: r.m, name: r.name, monthKey: Pay.monthKey(month), units: r.units, gross: r.gross)
            }
        }
    }

    private func reload() {
        data = AttData(engine.attAllFor(company: companyID), companyID: companyID)
        rules = engine.payRules(companyID) ?? AttPayData()
    }
    private func sheetText(_ list: [Row]) -> String {
        "Salaries — \(Pay.monthName(Pay.monthKey(month)))\n" + list.map { "\($0.name): \($0.slip?.status == "paid" ? "paid " + Pay.money($0.slip?.pay.net ?? 0) : Pay.money($0.gross) + " due")" }.joined(separator: "\n")
    }
    private func sheetHTML(_ list: [Row]) -> String {
        var h = "<h2>Salaries — \(Pay.monthName(Pay.monthKey(month)))</h2><table><tr><th>Name</th><th>Pay</th><th>Days/hours</th><th>Gross</th><th>Net</th><th>Status</th></tr>"
        for r in list {
            let s = r.slip?.pay
            h += "<tr><td>\(r.name)</td><td>\(r.setup.map { "\(Pay.label($0.payType)) \(Pay.money($0.amount))" } ?? "—")</td><td>\(r.units.formatted())</td><td>\(Pay.money(s?.gross ?? r.gross))</td><td>\(s.map { Pay.money($0.net) } ?? "—")</td><td>\(r.slip?.status == "paid" ? "Paid" : "Due")</td></tr>"
        }
        return h + "</table>"
    }
}

struct SalaryRowID: Identifiable { let id: String }

struct SalaryRulesSheet: View {
    let companyID: String
    @State var rules: AttPayData
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let comp = engine.attRecord(companyID)
        let staff = comp.map { [$0.company.ownerID] + $0.company.admins } ?? []
        NavigationStack {
            Form {
                Section {
                    Picker("Salary day", selection: $rules.salaryDay) {
                        Text("Not set").tag(0)
                        ForEach(1...28, id: \.self) { Text("\($0) of every month").tag($0) }
                    }
                    Picker("Accounts (pays salaries)", selection: $rules.accountsID) {
                        Text("Owner").tag("")
                        ForEach(staff.filter { $0 != comp?.company.ownerID }, id: \.self) { Text(engine.name(of: $0)).tag($0) }
                    }
                } footer: {
                    Text("On the salary day, last month's salaries are due. Accounts is reminded 2 days before and on the day. If they are not marked paid, Accounts is followed up and the owner is alerted every day for a week.")
                }
            }
            .navigationTitle("Salary day").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        if let comp { var d = rules; d.type = "rules"; engine.paySave(company: comp, member: nil, id: "attpay_rules_" + companyID, d) }
                        Haptics.success(); dismiss()
                    }
                }
            }
        }
    }
}

struct SalarySlipSheet: View {
    let company: AttRecord
    let member: AttRecord
    let name: String
    let monthKey: String
    let units: Double
    let gross: Double
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var setup = AttPayData()
    @State private var slip = AttPayData()
    @State private var paid = false
    @State private var loaded = false

    private var net: Double { max(0, slip.gross + slip.bonus - slip.deduct - slip.advance) }

    var body: some View {
        NavigationStack {
            Form {
                Section("How \(name) is paid") {
                    Picker("Pay", selection: $setup.payType) { ForEach(Pay.types, id: \.0) { Text($0.1).tag($0.0) } }
                    TextField(setup.payType == "hour" ? Currency.label("Rate per hour") : setup.payType == "day" ? Currency.label("Pay per day") : Currency.label("Monthly salary"),
                              value: $setup.amount, format: .number).keyboardType(.decimalPad)
                    Button("Save pay") {
                        var d = setup; d.type = "setup"
                        engine.paySave(company: company, member: member, id: "attpay_setup_" + member.id, d)
                        recalc(); Haptics.success()
                    }.disabled(setup.amount <= 0)
                }
                if setup.amount > 0 {
                    Section(Pay.monthName(monthKey)) {
                        LabeledContent(setup.payType == "hour" ? "Hours worked" : "Payable days", value: slip.payable.formatted())
                        LabeledContent("Gross", value: Pay.money(slip.gross))
                        TextField(Currency.label("Bonus / overtime"), value: $slip.bonus, format: .number).keyboardType(.decimalPad)
                        TextField(Currency.label("Deductions"), value: $slip.deduct, format: .number).keyboardType(.decimalPad)
                        TextField(Currency.label("Advance taken"), value: $slip.advance, format: .number).keyboardType(.decimalPad)
                        LabeledContent("Net pay", value: Pay.money(net)).font(.headline)
                        Picker("Paid by", selection: $slip.mode) { ForEach(["Bank", "UPI", "Cash", "Cheque", "NEFT", "RTGS"], id: \.self) { Text($0) } }
                        TextField("Notes", text: $slip.notes, axis: .vertical)
                    }
                    Section {
                        Button(paid ? "Update paid salary" : "Mark paid · \(Pay.money(net))") {
                            var d = slip; d.net = net; d.month = monthKey
                            engine.payMarkPaid(company: company, member: member, d)
                            Haptics.big(); dismiss()
                        }.disabled(net <= 0)
                        if paid {
                            ShareMenu(title: "Salary slip — \(name) — \(Pay.monthName(monthKey))", text: { slipText() }, html: { slipHTML() }, label: "Salary slip (PDF)",
                                      module: "HR · Salaries", icon: Currency.icon(".circle.fill"), colors: [0x34C759, 0x0A84FF])
                        }
                    } footer: { Text(paid ? "Paid on \((slip.paidOn ?? .now).formatted(date: .abbreviated, time: .omitted)). \(name) sees this slip in their portfolio." : "Marking paid adds it to Finance (Salary & wages) and sends the slip to \(name).") }
                }
            }
            .navigationTitle(name).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .onAppear {
                guard !loaded else { return }
                loaded = true
                setup = engine.paySetup(member.id) ?? AttPayData()
                if let s = engine.paySlip(member.id, monthKey) { slip = s.pay; paid = s.status == "paid" } else { recalc() }
            }
        }
    }

    private func recalc() {
        guard !paid else { return }
        let d = AttData(engine.attAllFor(company: company.id), companyID: company.id)
        let m = Pay.monthDate(monthKey)
        let g = Pay.gross(setup, d.summary(member, month: m), daysInMonth: Att.monthDays(m).count)
        slip.payable = g.units; slip.gross = g.gross; slip.month = monthKey; slip.type = "slip"
    }
    private func slipText() -> String {
        "Salary slip — \(name) — \(Pay.monthName(monthKey))\n\(company.company.name)\nGross \(Pay.money(slip.gross)) + bonus \(Pay.money(slip.bonus)) − deductions \(Pay.money(slip.deduct)) − advance \(Pay.money(slip.advance)) = \(Pay.money(slip.net))\nPaid by \(slip.mode)"
    }
    private func slipHTML() -> String {
        """
        <h2>Salary slip — \(Pay.monthName(monthKey))</h2><p><b>\(name)</b> · \(company.company.name)</p>
        <table><tr><td>Pay</td><td>\(Pay.label(setup.payType)) \(Pay.money(setup.amount))</td></tr>
        <tr><td>\(setup.payType == "hour" ? "Hours worked" : "Payable days")</td><td>\(slip.payable.formatted())</td></tr>
        <tr><td>Gross</td><td>\(Pay.money(slip.gross))</td></tr><tr><td>Bonus / overtime</td><td>\(Pay.money(slip.bonus))</td></tr>
        <tr><td>Deductions</td><td>− \(Pay.money(slip.deduct))</td></tr><tr><td>Advance</td><td>− \(Pay.money(slip.advance))</td></tr>
        <tr><td><b>Net pay</b></td><td><b>\(Pay.money(slip.net))</b></td></tr>
        <tr><td>Paid by</td><td>\(slip.mode) on \((slip.paidOn ?? .now).formatted(date: .abbreviated, time: .omitted))</td></tr></table>
        \(slip.notes.isEmpty ? "" : "<p>\(slip.notes)</p>")
        """
    }
}

// MARK: Sections on a person's HR file

struct PaySection: View {
    let company: AttRecord
    let member: AttRecord
    let staff: Bool
    @EnvironmentObject var engine: SyncEngine
    @State private var slip: SalaryRowID?

    var body: some View {
        let setup = engine.paySetup(member.id)
        let slips = engine.payAll(company.id).filter { $0.memberID == member.id && $0.pay.type == "slip" && $0.status == "paid" }.sorted { $0.pay.month > $1.pay.month }
        Section {
            if let s = setup { LabeledContent("Pay", value: "\(Pay.label(s.payType)) \(Pay.money(s.amount))") }
            else { Text(staff ? "Pay not set yet." : "No salary details yet.").foregroundStyle(.secondary) }
            ForEach(slips.prefix(12)) { r in
                Button { slip = SalaryRowID(id: r.pay.month) } label: {
                    LabeledContent(Pay.monthName(r.pay.month), value: "Paid \(Pay.money(r.pay.net))")
                }
            }
            if staff {
                Button { slip = SalaryRowID(id: Pay.monthKey(Pay.previousMonth())) } label: { Label("Salary for \(Pay.monthName(Pay.monthKey(Pay.previousMonth())))", systemImage: Currency.icon(".circle")) }
            }
        } header: { Text("Salary") }
        .lookRows()
        .sheet(item: $slip) { s in
            if staff { SalarySlipSheet(company: company, member: member, name: HRName.of(member, engine), monthKey: s.id, units: 0, gross: 0) }
            else if let r = engine.paySlip(member.id, s.id) { MySlipView(company: company, name: HRName.of(member, engine), slip: r.pay) }
        }
    }
}

enum HRName { @MainActor static func of(_ m: AttRecord, _ e: SyncEngine) -> String { m.member.name.isEmpty ? e.name(of: m.member.userID) : m.member.name } }

struct MySlipView: View {
    let company: AttRecord
    let name: String
    let slip: AttPayData
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            Form {
                LabeledContent("Company", value: company.company.name)
                LabeledContent("Payable days / hours", value: slip.payable.formatted())
                LabeledContent("Gross", value: Pay.money(slip.gross))
                if slip.bonus > 0 { LabeledContent("Bonus / overtime", value: Pay.money(slip.bonus)) }
                if slip.deduct > 0 { LabeledContent("Deductions", value: "− " + Pay.money(slip.deduct)) }
                if slip.advance > 0 { LabeledContent("Advance", value: "− " + Pay.money(slip.advance)) }
                LabeledContent("Net pay", value: Pay.money(slip.net)).font(.headline)
                LabeledContent("Paid", value: "\(slip.mode) · \((slip.paidOn ?? .now).formatted(date: .abbreviated, time: .omitted))")
                if !slip.notes.isEmpty { Text(slip.notes).font(.caption) }
            }
            .navigationTitle(Pay.monthName(slip.month)).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}

struct PromotionSection: View {
    let company: AttRecord
    let member: AttRecord
    @EnvironmentObject var engine: SyncEngine
    @State private var result: (score: Int, reasons: [String])?
    @State private var notes = ""

    var body: some View {
        let past = engine.payAll(company.id).filter { $0.memberID == member.id && $0.pay.type == "review" }.sorted { $0.createdAt > $1.createdAt }
        Section {
            if let r = result {
                let ready = r.score >= 75 && !r.reasons.contains { $0.contains("disciplinary") && !$0.contains("0 disciplinary") }
                HStack {
                    Text("\(r.score)").font(.largeTitle.bold()).foregroundStyle(ready ? .green : r.score >= 60 ? .orange : .red)
                    VStack(alignment: .leading) {
                        Text(ready ? "Promote — ready" : r.score >= 60 ? "Not yet — close" : "Not yet").font(.headline)
                        Text("Score out of 100, last 3 months").font(.caption).foregroundStyle(.secondary)
                    }
                }
                ForEach(r.reasons, id: \.self) { Text($0).font(.caption) }
                TextField("Your note (why)", text: $notes, axis: .vertical)
                HStack {
                    Button("Promote") { decide("promote", r) }.buttonStyle(.glassProminent)
                    Button("Not yet") { decide("notYet", r) }.buttonStyle(.glass)
                }
            } else { ProgressView() }
            ForEach(past.prefix(5)) { p in
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(p.pay.decision == "promote" ? "⬆️ Promoted" : "⏸ Not yet") · score \(p.pay.score) · \(p.createdAt.formatted(date: .abbreviated, time: .omitted))").font(.caption.bold())
                    Text("By \(p.pay.byName)\(p.pay.notes.isEmpty ? "" : " — \(p.pay.notes)")").font(.caption2).foregroundStyle(.secondary)
                }
            }
        } header: { Text("Promotion review") } footer: {
            Text("Worked out from Attendance, punctuality, Tasks, Meetings, Approvals, CRM and HR conduct (with Stock badge points shown). Only the parts with data count. The score explains; you decide. Decisions stay with the owner and admins.")
        }
        .lookRows()
        .task { if result == nil { result = engine.promotionScore(company: company, member: member) } }
    }

    private func decide(_ d: String, _ r: (score: Int, reasons: [String])) {
        var p = AttPayData(); p.type = "review"; p.decision = d; p.score = r.score; p.reasons = r.reasons; p.notes = notes
        engine.paySave(company: company, member: member, id: "attpay_rev_" + UUID().uuidString, p, status: d)
        notes = ""; Haptics.success()
    }
}
