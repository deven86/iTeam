import SwiftUI
import SwiftData

// School & college (18 Dec 2026, same rules as Android/PC): fee payments go into the school's Finance; a result of
// Passed / Promoted moves the student to the next standard or year (or Passed out); "Promoted with KT" adds the KT
// subjects; the student card shows class, GR no., parents and emergency contact with mark sheet and fee statement PDFs.

@MainActor
extension SyncEngine {
    func schoolBridge(_ p: BizPayload, oldStatus: String?) {
        guard p.module == "admissions" else { return }
        let pid = p.parentID
        guard !pid.isEmpty, let student = try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == pid })).first else { return }
        switch p.kind {
        case "payment":
            var book = student.extra["company"] ?? ""
            if book.isEmpty || attRecord(book)?.company.isStaff(me) != true { book = "personal" }
            let id = "fin_sf_" + p.id
            let existing = try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.id == id })).first
            var fd = existing?.d ?? FinData()
            fd.title = "Fees — " + student.title; fd.party = student.title; fd.reference = p.notes
            if !p.subtitle.isEmpty { fd.mode = p.subtitle }
            finSave(existing, id: id, book: book, date: p.date ?? .now, amount: p.amount, direction: "in", status: "paid", category: "Fees received", data: fd,
                    deleted: p.deleted || p.amount == 0)
        // 19 Dec 2026: a fee still to be paid shows in the school's Finance as money due in; once Paid (the payment
        // itself goes in as received) or deleted, the due line goes.
        case "fee":
            var book = student.extra["company"] ?? ""
            if book.isEmpty || attRecord(book)?.company.isStaff(me) != true { book = "personal" }
            let id = "fin_sfd_" + p.id
            let existing = try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.id == id })).first
            let open = p.status == "Due" && !p.deleted && p.amount > 0
            if !open && existing == nil { return }
            var fd = existing?.d ?? FinData()
            fd.title = "Fees due — " + student.title + (p.subtitle.isEmpty ? "" : " (\(p.subtitle))"); fd.party = student.title; fd.reference = p.title
            finSave(existing, id: id, book: book, date: p.due ?? p.date ?? .now, amount: p.amount, direction: "in", status: "due", category: "Fees", data: fd,
                    deleted: !open)
        case "result":
            let st = p.status
            guard !p.deleted, oldStatus != st, School.movesUp.contains(st) || st == "Passed out" else { return }
            let now = (student.extra["Standard / year"] ?? "").isEmpty ? p.title : (student.extra["Standard / year"] ?? "")
            let next = st == "Passed out" ? "" : School.next(student.subtitle, now)
            var sp = BizPayload(student); var x = student.extra
            if next.isEmpty { sp.status = "Passed out" } else { x["Standard / year"] = next; if !["Studying", "Admitted"].contains(student.status) { sp.status = "Studying" } }
            sp.extra = x; sp.at = .now
            saveBiz(sp, convID: student.convID)
            if st == "Promoted with KT (ATKT)" {
                let subs = (p.extra?["KT subjects"] ?? "").components(separatedBy: CharacterSet(charactersIn: ",;\n")).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
                for sub in subs {
                    var k = BizPayload(BizRecord(id: "biz_" + UUID().uuidString))
                    k.module = "admissions"; k.kind = "kt"; k.parentID = student.id; k.subjectID = student.subjectID
                    k.title = sub; k.subtitle = now; k.status = "Pending"; k.at = .now
                    saveBiz(k, convID: student.convID)
                }
            }
        default: break
        }
    }
}

enum SchoolPaper {
    static func fmt(_ v: Double) -> String { v.truncatingRemainder(dividingBy: 1) == 0 ? String(Int(v)) : String(format: "%.1f", v) }
    private static func e(_ s: String) -> String { PDFMaker.esc(s) }
    static func head(_ s: BizRecord) -> String {
        let x = s.extra
        let cls = [s.subtitle, x["Standard / year"] ?? "", (x["Division"] ?? "").isEmpty ? "" : "Div " + (x["Division"] ?? "")].filter { !$0.isEmpty }.joined(separator: " · ")
        let ids = [(x["GR no."] ?? "").isEmpty ? "" : "GR no. " + (x["GR no."] ?? ""), (x["Roll no."] ?? "").isEmpty ? "" : "Roll no. " + (x["Roll no."] ?? ""), x["Academic year"] ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")
        let body = [x["Board / university"] ?? "", x["Examining body"] ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")
        return "<h2>\(e(s.title))</h2><p>\(e(cls))<br>\(e(ids))<br>\(e(body))</p>"
    }
    static func marksheet(_ s: BizRecord, _ kids: [BizRecord]) -> String {
        let marks = kids.filter { $0.kind == "marks" && !$0.deleted }
        var h = head(s)
        if marks.isEmpty { h += "<p>No marks entered yet.</p>" }
        for (exam, list) in Dictionary(grouping: marks, by: { $0.title.isEmpty ? "Exam" : $0.title }).sorted(by: { $0.key < $1.key }) {
            var got = 0.0, max = 0.0
            h += "<h3>\(e(exam))</h3><table border='1' cellpadding='6' style='border-collapse:collapse;width:100%'><tr><th>Subject</th><th>Marks</th><th>Out of</th><th>Grade</th><th>Result</th></tr>"
            for m in list.sorted(by: { $0.subtitle < $1.subtitle }) {
                let outOf = Double((m.extra["Out of"] ?? "").replacingOccurrences(of: ",", with: "")) ?? 0
                got += m.amount; max += outOf
                h += "<tr><td>\(e(m.subtitle))</td><td>\(fmt(m.amount))</td><td>\(outOf > 0 ? fmt(outOf) : "")</td><td>\(e(m.extra["Grade"] ?? ""))</td><td>\(e(m.status))</td></tr>"
            }
            h += "<tr><th>Total</th><th>\(fmt(got))</th><th>\(max > 0 ? fmt(max) : "")</th><th colspan='2'>\(max > 0 ? String(format: "%.1f%%", got * 100 / max) : "")</th></tr></table>"
        }
        for r in kids.filter({ $0.kind == "result" && !$0.deleted }).sorted(by: { ($0.date ?? $0.createdAt) < ($1.date ?? $1.createdAt) }) {
            h += "<p><b>Result \(e(r.title)): \(e(r.status))</b> \(e(r.extra["Percentage / CGPA"] ?? "")) \((r.extra["KT subjects"] ?? "").isEmpty ? "" : "· KT: " + e(r.extra["KT subjects"] ?? ""))</p>"
        }
        return h + "<p><br>Class teacher: ______________ &nbsp;&nbsp;&nbsp; Principal: ______________</p>"
    }
    static func fees(_ s: BizRecord, _ kids: [BizRecord]) -> String {
        let fees = kids.filter { $0.kind == "fee" && !$0.deleted }, pays = kids.filter { $0.kind == "payment" && !$0.deleted }
        var h = head(s) + "<h3>Fees</h3><table border='1' cellpadding='6' style='border-collapse:collapse;width:100%'><tr><th>Head</th><th>For</th><th>Amount</th><th>Due</th><th>Status</th></tr>"
        for f in fees.sorted(by: { ($0.due ?? $0.createdAt) < ($1.due ?? $1.createdAt) }) {
            h += "<tr><td>\(e(f.subtitle))</td><td>\(e(f.title))</td><td>\(e(BizSpecs.money(f.amount)))</td><td>\(f.due?.formatted(date: .abbreviated, time: .omitted) ?? "")</td><td>\(e(f.status))</td></tr>"
        }
        h += "</table><h3>Payments</h3><table border='1' cellpadding='6' style='border-collapse:collapse;width:100%'><tr><th>Date</th><th>Amount</th><th>Mode</th><th>Receipt</th></tr>"
        for p in pays.sorted(by: { ($0.date ?? $0.createdAt) < ($1.date ?? $1.createdAt) }) {
            h += "<tr><td>\((p.date ?? p.createdAt).formatted(date: .abbreviated, time: .omitted))</td><td>\(e(BizSpecs.money(p.amount)))</td><td>\(e(p.subtitle))</td><td>\(e(p.notes))</td></tr>"
        }
        let due = fees.filter { $0.status == "Due" }.reduce(0) { $0 + $1.amount }
        return h + "</table><p><b>Total fees \(e(BizSpecs.money(fees.reduce(0) { $0 + $1.amount }))) · Paid \(e(BizSpecs.money(pays.reduce(0) { $0 + $1.amount }))) · Due \(e(BizSpecs.money(due)))</b></p>"
    }
}

/// On a student: class, IDs, parents and emergency contact at a glance; attendance and fees; mark sheet & fee statement.
struct SchoolSection: View {
    let student: BizRecord
    let kids: [BizRecord]
    var body: some View {
        let x = student.extra
        let att = kids.filter { $0.kind == "attendance" && !$0.deleted }
        let present = att.filter { ["Present", "Late"].contains($0.status) }.count
        let due = kids.filter { $0.kind == "fee" && $0.status == "Due" && !$0.deleted }.reduce(0) { $0 + $1.amount }
        Section {
            let rows: [(String, String)] = [
                ("Class", [student.subtitle, x["Standard / year"] ?? "", (x["Division"] ?? "").isEmpty ? "" : "Div " + (x["Division"] ?? ""), x["Branch / stream"] ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")),
                ("GR no.", x["GR no."] ?? ""), ("Roll no.", x["Roll no."] ?? ""), ("Govt ID", x["Govt ID (APAAR / PEN / Saral)"] ?? ""),
                ("Board / university", x["Board / university"] ?? ""),
                ("Father", [x["Father's name"] ?? "", x["Father's phone"] ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")),
                ("Mother", [x["Mother's name"] ?? "", x["Mother's phone"] ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")),
                ("Emergency", [x["Emergency contact name"] ?? "", x["Emergency relation"] ?? "", x["Emergency contact phone"] ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")),
                ("Special notes", x["Special notes (medical, allergy)"] ?? "")]
            ForEach(rows.filter { !$0.1.isEmpty }, id: \.0) { r in LabeledContent(r.0, value: r.1) }
            LabeledContent("Attendance", value: att.isEmpty ? "—" : "\(present * 100 / att.count)% (\(present)/\(att.count))")
            LabeledContent("Fees due", value: BizSpecs.money(due))
            ShareMenu(title: "Mark sheet — \(student.title)", text: { "Mark sheet — \(student.title)" }, html: { SchoolPaper.marksheet(student, kids) },
                      label: "Mark sheet (PDF)", module: "Admissions", icon: "graduationcap.circle.fill", colors: [0x00B4DB, 0x0083B0])
            ShareMenu(title: "Fee statement — \(student.title)", text: { "Fee statement — \(student.title)" }, html: { SchoolPaper.fees(student, kids) },
                      label: "Fee statement (PDF)", module: "Admissions", icon: "graduationcap.circle.fill", colors: [0x00B4DB, 0x0083B0])
        } header: { Text("Student") } footer: {
            Text("A result of Passed or Promoted moves the student to the next standard or year. Fee payments go into the school's Finance.")
        }
    }
}
