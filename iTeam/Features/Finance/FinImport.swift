import Foundation

/// Turns a sheet into Finance entries and checks every one for double entries.
/// Understands: the Tally "Day Book" export, the iTeam import sheet (Date, Type, Amount, Party, Category, Mode, Account,
/// Reference, Narration) and ordinary bank CSVs (Date, Narration, Debit / Credit or Amount). Same rules as Android FinImport.kt.
enum FinImport {
    struct Row: Identifiable {
        let id = UUID()
        var line: Int
        var date: Date
        var amount: Double
        var isIn: Bool
        var title: String
        var party: String
        var category: String
        var mode: String
        var account: String
        var reference: String
        var note: String
    }

    struct Parsed {
        var rows: [Row] = []
        var format = ""
        /// Vouchers that are not money in or out (Journal, Contra, Sales …), e.g. "Journal 1 · 06-05-2025".
        var skipped: [String] = []
    }

    // MARK: Reading cells

    static func words(_ s: String) -> [String] {
        let chars: [Character] = s.lowercased().map { (c: Character) -> Character in (c.isLetter || c.isNumber) ? c : " " }
        return String(chars).split(separator: " ").map { String($0) }
    }

    /// "1,23,456.00", "₹ 500", "500 Dr", "(500)", "-500" → number. Empty or text → nil.
    static func number(_ raw: String) -> Double? {
        var s = raw.trimmingCharacters(in: .whitespaces)
        if s.isEmpty { return nil }
        var neg = false
        if s.hasPrefix("("), s.hasSuffix(")") { neg = true; s = String(s.dropFirst().dropLast()) }
        for junk in ["₹", "Rs.", "Rs", "INR", ",", " ", Currency.symbol.trimmingCharacters(in: .whitespaces)] where !junk.isEmpty {
            s = s.replacingOccurrences(of: junk, with: "")
        }
        let low = s.lowercased()
        if low.hasSuffix("dr") || low.hasSuffix("cr") { s = String(s.dropLast(2)) }
        guard let v = Double(s) else { return nil }
        return neg ? -v : v
    }

    /// "Dr" / "Cr" written after an amount, if any.
    static func drCr(_ raw: String) -> Bool? {
        let low = raw.trimmingCharacters(in: .whitespaces).lowercased()
        if low.hasSuffix("cr") { return true }
        if low.hasSuffix("dr") { return false }
        return nil
    }

    private static let formats: [DateFormatter] = ["dd-MM-yyyy", "dd/MM/yyyy", "d-MMM-yyyy", "d-MMM-yy", "dd MMM yyyy", "d MMM yyyy", "yyyy-MM-dd",
                                                   "dd-MM-yy", "dd/MM/yy", "dd.MM.yyyy", "yyyy-MM-dd HH:mm:ss", "d/M/yyyy", "d-M-yyyy"].map { f in
        let df = DateFormatter(); df.locale = Locale(identifier: "en_IN"); df.timeZone = .current; df.dateFormat = f; df.isLenient = false; return df
    }

    /// Text dates, or Excel day numbers (45059 = 13 May 2023).
    static func date(_ raw: String) -> Date? {
        let s = raw.trimmingCharacters(in: .whitespaces)
        guard !s.isEmpty else { return nil }
        if let n = Double(s), n > 20_000, n < 80_000 {
            var c = DateComponents(); c.year = 1899; c.month = 12; c.day = 30
            guard let base = Calendar.current.date(from: c) else { return nil }
            return Calendar.current.date(byAdding: .day, value: Int(n.rounded(.down)), to: base)
        }
        for f in formats {
            if let d = f.date(from: s), (1990...2100).contains(Calendar.current.component(.year, from: d)) { return d }
        }
        return nil
    }

    // MARK: Parsing

    /// Tries every sheet and keeps the one that gives the most entries.
    static func parse(sheets: [[[String]]]) -> Parsed {
        sheets.map(parse).max { $0.rows.count < $1.rows.count } ?? Parsed()
    }

    static func parse(_ table: [[String]]) -> Parsed {
        if let h = table.prefix(30).firstIndex(where: { (r: [String]) -> Bool in r.contains { words($0) == ["vch", "type"] } && r.contains { words($0).contains("debit") } }) {
            return tally(table, header: h)
        }
        return plain(table)
    }

    private static func cell(_ r: [String], _ i: Int?) -> String { guard let i, i >= 0, i < r.count else { return "" }; return r[i] }

    private static let heads = ["charge", "charges", "fee", "fees", "salary", "salaries", "wages", "duty", "tax", "gst", "tds", "tdr", "rent", "expense", "expenses",
                                "brokerage", "brokrage", "commission", "interest", "electricity", "bill", "bills", "insurance", "repairs", "purchase", "purchases", "sales"]
    private static func isHead(_ ledger: String) -> Bool { words(ledger).contains { heads.contains($0) } }

    /// Tally Prime / ERP 9 → Display → Day Book → Export (Excel or CSV).
    private static func tally(_ t: [[String]], header h: Int) -> Parsed {
        let hw = t[h].map(words)
        func find(_ test: ([String]) -> Bool) -> Int? { hw.firstIndex(where: test) }
        let dc = find { $0 == ["date"] } ?? 0
        let pc = find { $0.first == "particulars" } ?? 1
        let tc = find { $0 == ["vch", "type"] }
        let nc = find { $0.starts(with: ["vch", "no"]) }
        let drc = find { $0.contains("debit") }
        let crc = find { $0.contains("credit") }

        struct Voucher { var date: Date; var type: String; var no: String; var lines: [(name: String, dr: Double, cr: Double)]; var note: String; var line: Int }
        var vs: [Voucher] = []
        for (i, r) in t.enumerated() where i > h {
            let vt = cell(r, tc).trimmingCharacters(in: .whitespaces)
            let name = cell(r, pc).trimmingCharacters(in: .whitespaces)
            let dr = abs(number(cell(r, drc)) ?? 0), cr = abs(number(cell(r, crc)) ?? 0)
            if !vt.isEmpty, let d = date(cell(r, dc)) {
                vs.append(Voucher(date: d, type: vt, no: cell(r, nc), lines: [(name: name, dr: dr, cr: cr)], note: "", line: i + 1))
            } else if !vs.isEmpty {
                if dr != 0 || cr != 0 { vs[vs.count - 1].lines.append((name: name, dr: dr, cr: cr)) }
                else if !name.isEmpty { vs[vs.count - 1].note += (vs[vs.count - 1].note.isEmpty ? "" : " ") + name }
            }
        }
        var out = Parsed(format: "Tally Day Book")
        let df = DateFormatter(); df.dateFormat = "dd-MM-yyyy"
        for v in vs {
            let kind = v.type.lowercased()
            let isIn: Bool
            if kind.hasPrefix("receipt") { isIn = true } else if kind.hasPrefix("payment") { isIn = false }
            else { out.skipped.append("\(v.type) \(v.no) · \(df.string(from: v.date))"); continue }
            // Payment: the parties are debited and Cash/Bank credited. Receipt: the other way round.
            let parties = v.lines.filter { isIn ? $0.cr > 0 : $0.dr > 0 }
            let account = v.lines.first { isIn ? $0.dr > 0 : $0.cr > 0 }?.name ?? ""
            let mode = account.isEmpty || words(account).contains("cash") ? "Cash" : "Bank"
            let y = Calendar.current.component(.year, from: v.date), m = Calendar.current.component(.month, from: v.date)
            let fy = m >= 4 ? "\(y)-\(String(y + 1).suffix(2))" : "\(y - 1)-\(String(y).suffix(2))"
            for p in parties {
                let head = isHead(p.name)
                out.rows.append(Row(line: v.line, date: v.date, amount: isIn ? p.cr : p.dr, isIn: isIn, title: p.name,
                                    party: head ? "" : p.name, category: head ? p.name : (isIn ? "Other income" : "Other"),
                                    mode: mode, account: account, reference: "Tally \(v.type) \(v.no) · FY \(fy)", note: v.note))
            }
        }
        return out
    }

    /// The iTeam import sheet, or any sheet / bank CSV with a Date column.
    private static func plain(_ t: [[String]]) -> Parsed {
        guard let h = t.prefix(30).firstIndex(where: { (r: [String]) -> Bool in r.contains { (w: String) -> Bool in words(w).first == "date" || words(w).last == "date" } }) else { return Parsed() }
        let hw = t[h].map(words)
        func find(_ keys: [[String]], not: [String] = []) -> Int? {
            hw.firstIndex { w in !w.contains { not.contains($0) } && keys.contains { k in k.allSatisfy { w.contains($0) } } }
        }
        let dc = hw.firstIndex { $0.first == "date" } ?? hw.firstIndex { $0.last == "date" }
        let typeC = find([["type"], ["dr", "cr"], ["direction"], ["in", "out"]], not: ["vch", "voucher", "payment", "account"])
        let drc = find([["debit"], ["withdrawal"], ["withdrawals"], ["dr"], ["paid", "out"]], not: ["cr", "type"])
        let crc = find([["credit"], ["deposit"], ["deposits"], ["cr"], ["received"]], not: ["dr", "type", "card"])
        let ac = find([["amount"], ["amt"]], not: ["signed", "debit", "credit", "balance"])
        let partyC = find([["party"], ["name"], ["payee"], ["paid", "to"], ["received", "from"]])
        let catC = find([["category"], ["head"], ["ledger"]])
        let modeC = find([["mode"]])
        let accC = find([["account"], ["bank"]], not: ["no", "number"])
        let refC = find([["reference"], ["ref"], ["voucher"], ["vch", "no"], ["cheque", "no"], ["chq", "no"]])
        let noteC = find([["narration"], ["description"], ["particulars"], ["remarks"], ["details"], ["note"], ["notes"]])
        guard dc != nil, drc != nil || crc != nil || ac != nil else { return Parsed() }

        let template = partyC != nil && typeC != nil
        var out = Parsed(format: template ? "iTeam import sheet" : "Bank / CSV statement")
        for (i, r) in t.enumerated() where i > h {
            guard let d = date(cell(r, dc)) else { continue }
            let note = cell(r, noteC)
            let lowNote = note.lowercased()
            if lowNote.contains("opening balance") || lowNote.contains("closing balance") || lowNote.hasPrefix("total") { continue }
            var amount: Double?, isIn: Bool?
            let ty = words(cell(r, typeC)).first ?? ""
            if ["in", "credit", "cr", "receipt", "income", "deposit", "received"].contains(ty) { isIn = true }
            if ["out", "debit", "dr", "payment", "expense", "withdrawal", "paid"].contains(ty) { isIn = false }
            if let v = number(cell(r, drc)), v != 0 { amount = abs(v); isIn = isIn ?? false }
            if let v = number(cell(r, crc)), v != 0 { amount = abs(v); isIn = isIn ?? true }
            if amount == nil, let v = number(cell(r, ac)), v != 0 {
                amount = abs(v)
                if isIn == nil { isIn = drCr(cell(r, ac)) ?? (v > 0) }
            }
            guard let a = amount, let inFlow = isIn else { continue }
            let party = cell(r, partyC)
            var cat = cell(r, catC)
            if cat.isEmpty { cat = inFlow ? "Other income" : "Other" }
            let modeRaw = cell(r, modeC)
            let mode = Fin.modes.first { $0.lowercased() == modeRaw.lowercased() } ?? (modeRaw.isEmpty ? (template ? "Cash" : "Bank") : modeRaw)
            let title = !party.isEmpty ? party : (!note.isEmpty ? String(note.prefix(60)) : cat)
            out.rows.append(Row(line: i + 1, date: d, amount: a, isIn: inFlow, title: title, party: party, category: cat,
                                mode: mode, account: cell(r, accC), reference: cell(r, refC), note: note))
        }
        return out
    }

    // MARK: Double entries

    enum Check: Equatable {
        case new
        /// Same reference (e.g. the same Tally voucher) is already in this book.
        case already(String)
        /// Same amount, same in/out, within 3 days, same party — already in this book.
        case maybeBook(String)
        /// The same entry appears more than once in this file.
        case maybeFile(Int)

        var needsAnswer: Bool { if case .maybeBook = self { return true }; if case .maybeFile = self { return true }; return false }
    }

    struct Existing { let id: String; let date: Date; let amount: Double; let isIn: Bool; let party: String; let title: String; let reference: String }

    static func check(_ rows: [Row], against existing: [Existing]) -> [Check] {
        var used = Set<String>()
        let df = DateFormatter(); df.dateFormat = "dd-MM-yyyy"
        var seen: [String: Int] = [:]
        let cal = Calendar.current
        func same(_ e: Existing, _ r: Row) -> Bool { abs(e.amount - r.amount) < 0.01 && e.isIn == r.isIn }
        return rows.map { (r: Row) -> Check in
            let party = r.party.lowercased(), title = r.title.lowercased(), ref = r.reference.lowercased()
            // Already imported: the same voucher / reference (and amount, party), or the same day + amount + title + reference.
            var hit: Existing?
            if !ref.isEmpty {
                hit = existing.first { e in !used.contains(e.id) && e.reference.lowercased() == ref && same(e, r) && (party.isEmpty || e.party.lowercased() == party) }
            }
            if hit == nil, !title.isEmpty {
                hit = existing.first { e in !used.contains(e.id) && same(e, r) && cal.isDate(e.date, inSameDayAs: r.date) && e.title.lowercased() == title && e.reference.lowercased() == ref }
            }
            if let e = hit {
                used.insert(e.id)
                return .already(r.reference.isEmpty ? "Already in Finance" : "\(r.reference) is already in Finance")
            }
            if let e = existing.first(where: { e in
                !used.contains(e.id) && same(e, r) && abs(e.date.timeIntervalSince(r.date)) <= 3 * 86_400 &&
                (party.isEmpty || e.party.isEmpty || e.party.lowercased() == party)
            }) {
                used.insert(e.id)
                return .maybeBook("Finance already has \(Fin.money(e.amount)) \(e.isIn ? "in" : "out") on \(df.string(from: e.date))\(e.title.isEmpty ? "" : " — " + e.title)")
            }
            let key = "\(cal.startOfDay(for: r.date).timeIntervalSince1970)|\(r.amount)|\(r.isIn)|\(party.isEmpty ? r.note.lowercased() : party)"
            if let first = seen[key] { return .maybeFile(first) }
            seen[key] = r.line
            return .new
        }
    }

    /// The import sheet, as CSV (opens in Excel / Numbers / Google Sheets).
    static let sampleCSV = """
    Date,Type,Amount,Party,Category,Mode,Account,Reference,Narration
    18-12-2026,Out,1500,Mithilesh Singh,Salary Paid,Cash,Cash,Payment 11,being salary paid for December
    18-12-2026,In,25000,Devendra Jondhale,Partner capital,Bank,Bank of Baroda,Receipt 8,being amt received

    """
}
