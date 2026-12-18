import SwiftUI

// Finance, 16 Dec 2026 (pipeline A75): export a chosen period and kind, a QR on the PDF that opens the same view later
// (members of the book only), a month wheel, and a bank-style list of every entry.

/// Which entries: income, expenses or both.
enum FinWhat: String, CaseIterable, Identifiable {
    case both, income, expenses
    var id: String { rawValue }
    var title: LocalizedStringKey { self == .both ? "Both" : self == .income ? "Income only" : "Expenses only" }
    func keeps(_ l: FinLine) -> Bool { self == .both || (self == .income) == l.isIn }
}

/// A period of whole months (both ends included). `nil` ends = all data.
struct FinPeriod: Equatable {
    var from: Date?
    var to: Date?
    static func month(_ d: Date) -> FinPeriod { FinPeriod(from: d, to: d) }
    static let all = FinPeriod(from: nil, to: nil)

    func contains(_ d: Date) -> Bool {
        let cal = Calendar.current
        if let f = from, let s = cal.dateInterval(of: .month, for: f)?.start, d < s { return false }
        if let t = to, let e = cal.dateInterval(of: .month, for: t)?.end, d >= e { return false }
        return true
    }
    var label: String {
        let f = Date.FormatStyle.dateTime.month(.wide).year()
        switch (from, to) {
        case (nil, nil): return String(localized: "All data")
        case let (a?, b?) where Calendar.current.isDate(a, equalTo: b, toGranularity: .month): return a.formatted(f)
        case let (a?, b?): return a.formatted(f) + " – " + b.formatted(f)
        case let (a?, nil): return String(localized: "From") + " " + a.formatted(f)
        case let (nil, b?): return String(localized: "Until") + " " + b.formatted(f)
        }
    }
    /// yyyy-MM for links.
    static func key(_ d: Date?) -> String {
        guard let d else { return "" }
        let c = Calendar.current.dateComponents([.year, .month], from: d)
        return String(format: "%04d-%02d", c.year ?? 0, c.month ?? 1)
    }
    static func date(_ k: String) -> Date? {
        let p = k.split(separator: "-").compactMap { Int($0) }
        guard p.count == 2 else { return nil }
        return Calendar.current.date(from: DateComponents(year: p[0], month: p[1], day: 1))
    }
}

/// What a Finance QR asks to show: book, period and kind. Opened only on a phone that holds that book as owner / admin
/// (or, for a personal book, only on its owner's own phones).
struct FinLink: Equatable {
    var book: String
    var owner: String
    var period: FinPeriod
    var what: FinWhat

    var url: String {
        var c = URLComponents(); c.scheme = "iteam"; c.host = "open"; c.path = "/finance"
        c.queryItems = [URLQueryItem(name: "book", value: book), URLQueryItem(name: "owner", value: owner),
                        URLQueryItem(name: "from", value: FinPeriod.key(period.from)), URLQueryItem(name: "to", value: FinPeriod.key(period.to)),
                        URLQueryItem(name: "what", value: what.rawValue)]
        return c.url?.absoluteString ?? "iteam://open/finance"
    }
    init(book: String, owner: String, period: FinPeriod, what: FinWhat) { self.book = book; self.owner = owner; self.period = period; self.what = what }
    init?(_ url: URL) {
        guard let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems,
              let b = items.first(where: { $0.name == "book" })?.value, !b.isEmpty else { return nil }
        func v(_ n: String) -> String { items.first { $0.name == n }?.value ?? "" }
        book = b; owner = v("owner")
        period = FinPeriod(from: FinPeriod.date(v("from")), to: FinPeriod.date(v("to")))
        what = FinWhat(rawValue: v("what")) ?? .both
    }
}

// MARK: - Month wheel

/// Apple-style wheels (month and year) to jump straight to any month.
struct MonthWheelSheet: View {
    @Binding var month: Date
    var allowFuture = false
    @Environment(\.dismiss) private var dismiss
    @State private var m = 1
    @State private var y = 2026

    private var years: [Int] {
        let now = Calendar.current.component(.year, from: .now)
        return Array((now - 25)...(now + (allowFuture ? 5 : 0)))
    }

    var body: some View {
        NavigationStack {
            HStack(spacing: 0) {
                Picker("Month", selection: $m) {
                    ForEach(1...12, id: \.self) { i in Text(Calendar.current.monthSymbols[i - 1]).tag(i) }
                }
                .pickerStyle(.wheel)
                Picker("Year", selection: $y) {
                    ForEach(years, id: \.self) { i in Text(String(i)).tag(i) }
                }
                .pickerStyle(.wheel)
                .frame(maxWidth: 130)
            }
            .padding(.horizontal)
            .navigationTitle("Choose month")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") {
                        var d = Calendar.current.date(from: DateComponents(year: y, month: m, day: 1)) ?? month
                        if !allowFuture, d > .now { d = .now }
                        month = d
                        Haptics.tap()
                        dismiss()
                    }
                }
                ToolbarItem(placement: .bottomBar) {
                    Button("This month") { month = .now; dismiss() }
                }
            }
        }
        .presentationDetents([.height(320)])
        .onAppear {
            let c = Calendar.current.dateComponents([.year, .month], from: month)
            m = c.month ?? 1; y = c.year ?? 2026
        }
    }
}

// MARK: - Export

struct FinExportSheet: View {
    enum Kind: String, Identifiable { case pdf, csv, tally; var id: String { rawValue } }
    let kind: Kind
    let lines: [FinLine]
    let book: String
    let bookName: String
    let month: Date
    var onFile: (URL) -> Void
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var span = 0          // 0 this month, 1 choose months, 2 all data
    @State private var from = Date.now
    @State private var to = Date.now
    @State private var what: FinWhat = .both
    @State private var wheel: Int?        // 0 = from, 1 = to

    private var period: FinPeriod {
        switch span {
        case 0: return .month(month)
        case 1: return FinPeriod(from: min(from, to), to: max(from, to))
        default: return .all
        }
    }
    private var chosen: [FinLine] {
        lines.filter { period.contains($0.date) && what.keeps($0) && (kind != .tally || $0.status == "paid") }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Period") {
                    Picker("Period", selection: $span) {
                        Text("This month").tag(0); Text("Choose months").tag(1); Text("All data").tag(2)
                    }
                    .pickerStyle(.segmented)
                    if span == 0 { LabeledContent("Month", value: month.formatted(.dateTime.month(.wide).year())) }
                    if span == 1 {
                        Button { wheel = 0 } label: { LabeledContent("From", value: from.formatted(.dateTime.month(.wide).year())) }
                        Button { wheel = 1 } label: { LabeledContent("To", value: to.formatted(.dateTime.month(.wide).year())) }
                    }
                }
                Section("Entries") {
                    Picker("Entries", selection: $what) { ForEach(FinWhat.allCases) { Text($0.title).tag($0) } }
                        .pickerStyle(.segmented)
                }
                Section {
                    Button {
                        if let u = make() { dismiss(); onFile(u); Haptics.success() }
                    } label: {
                        Label(kind == .pdf ? "Make PDF" : kind == .csv ? "Make Excel file (CSV)" : "Make Tally file (XML)", systemImage: "square.and.arrow.up")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.glassProminent)
                    .disabled(chosen.isEmpty)
                } footer: {
                    Text(chosen.isEmpty ? "Nothing in this period." : "\(chosen.count) entries · \(period.label)")
                }
            }
            .navigationTitle(kind == .pdf ? "Export report (PDF)" : kind == .csv ? "Export Excel (CSV)" : "Export to Tally (XML)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .sheet(item: Binding(get: { wheel.map { FinDir(dir: String($0)) } }, set: { wheel = $0.flatMap { Int($0.dir) } })) { x in
                MonthWheelSheet(month: x.dir == "0" ? $from : $to)
            }
            .onAppear { from = month; to = month }
        }
    }

    private func make() -> URL? {
        let ls = chosen
        let name = bookName + " " + period.label
        switch kind {
        case .csv: return Exporter.file(FinExport.csv(ls), name: "Finance \(name).csv")
        case .tally: return Exporter.file(FinExport.tally(ls, company: bookName), name: "Tally \(name).xml")
        case .pdf:
            let link = FinLink(book: book, owner: engine.me, period: period, what: what)
            let kindLabel = what == .both ? "" : what == .income ? " · " + String(localized: "Income") : " · " + String(localized: "Expenses")
            // 18 Dec: the PDF carries the logo and name of the company this book belongs to, not whichever company is selected.
            let keep = UserDefaults.standard.string(forKey: "activeCompanyID")
            if book != "personal" { UserDefaults.standard.set(book, forKey: "activeCompanyID") }
            defer { UserDefaults.standard.set(keep, forKey: "activeCompanyID") }
            return PDFMaker.make(title: "\(bookName) — \(period.label)\(kindLabel)", bodyHTML: FinExport.html(ls, period: period),
                                 fileName: "Finance \(name)", module: "Finance", icon: Currency.icon(".circle.fill"), colors: [0x0BA360, 0x3CBA92],
                                 charts: PDFCharts.finance(ls, period: period), qr: link.url)
        }
    }
}

extension FinExport {
    /// Report for any period: totals, then every entry oldest first with the running balance of paid money.
    static func html(_ ls: [FinLine], period: FinPeriod) -> String {
        let m = ls.filter { period.contains($0.date) }.sorted { $0.date < $1.date }
        let paid = m.filter { $0.status == "paid" }
        let inc = paid.filter(\.isIn).reduce(0) { $0 + $1.amount }, exp = paid.filter { !$0.isIn }.reduce(0) { $0 + $1.amount }
        var h = "<p class=\"muted\">\(PDFMaker.esc(period.label)) · \(m.count) entries</p>"
        h += "<p>Income <b>\(Fin.money(inc))</b> · Expenses <b>\(Fin.money(exp))</b> · Net <b>\(inc - exp < 0 ? "−" : "")\(Fin.money(inc - exp))</b></p>"
        h += "<table><tr><th>Date</th><th>What</th><th>Category</th><th>Party</th><th>Status</th><th>In</th><th>Out</th><th>Balance</th></tr>"
        var bal = 0.0
        for l in m {
            if l.status == "paid" { bal += l.isIn ? l.amount : -l.amount }
            h += "<tr><td>\(l.date.formatted(date: .abbreviated, time: .omitted))</td><td>\(PDFMaker.esc(l.title))</td><td>\(PDFMaker.esc(l.category))</td><td>\(PDFMaker.esc(l.party))</td>"
            h += "<td>\(l.status)</td><td>\(l.isIn ? Fin.money(l.amount) : "")</td><td>\(l.isIn ? "" : Fin.money(l.amount))</td>"
            h += "<td>\(l.status == "paid" ? (bal < 0 ? "−" : "") + Fin.money(bal) : "")</td></tr>"
        }
        return h + "</table>"
    }
}

extension PDFCharts {
    static func finance(_ ls: [FinLine], period: FinPeriod) -> [PDFChart] {
        if let f = period.from, let t = period.to, Calendar.current.isDate(f, equalTo: t, toGranularity: .month) { return finance(ls, month: f) }
        let m = ls.filter { $0.status == "paid" && period.contains($0.date) }
        let out = m.filter { !$0.isIn }
        let byCat = Dictionary(grouping: out, by: \.category).map { ($0.key.isEmpty ? "Other" : $0.key, $0.value.reduce(0) { $0 + $1.amount }) }
            .sorted { $0.1 > $1.1 }.prefix(8)
        let inc = m.filter(\.isIn).reduce(0) { $0 + $1.amount }, exp = out.reduce(0) { $0 + $1.amount }
        var charts: [PDFChart] = []
        if inc + exp > 0 { charts.append(PDFChart(kind: .pie, title: "Income and expenses", labels: ["Income", "Expenses"], values: [inc, exp], colors: [0x34C759, 0xFF3B30])) }
        if !byCat.isEmpty { charts.append(PDFChart(kind: .bar, title: "Expenses by category", labels: byCat.map(\.0), values: byCat.map(\.1))) }
        return charts
    }
}

// MARK: - All entries (like a bank statement)

struct FinAllEntries: View {
    let lines: [FinLine]
    @Binding var what: FinWhat
    var open: (FinLine) -> Void
    @State private var search = ""
    @State private var shown = 100

    var body: some View {
        // Running balance of paid money, counted oldest first over the whole book.
        let balance: [String: Double] = {
            var b = 0.0, out: [String: Double] = [:]
            for l in lines.sorted(by: { $0.date < $1.date }) where l.status == "paid" { b += l.isIn ? l.amount : -l.amount; out[l.id] = b }
            return out
        }()
        let q = search.trimmingCharacters(in: .whitespaces).lowercased()
        let list = lines.filter { what.keeps($0) && (q.isEmpty || [$0.title, $0.party, $0.category, $0.record?.d.mode ?? "", $0.record?.d.reference ?? ""]
            .joined(separator: " ").lowercased().contains(q)) }
        Section {
            Picker("Entries", selection: $what) { ForEach(FinWhat.allCases) { Text($0.title).tag($0) } }
                .pickerStyle(.segmented)
            TextField("Search party, what, category…", text: $search).textInputAutocapitalization(.never)
            if list.isEmpty { Text("No entries.").foregroundStyle(.secondary) }
            ForEach(Array(list.prefix(shown).enumerated()), id: \.element.id) { i, l in
                if i == 0 || !Calendar.current.isDate(list[i - 1].date, inSameDayAs: l.date) {
                    Text(l.date.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).year()))
                        .font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                }
                Button { open(l) } label: {
                    HStack(spacing: 10) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(l.party.isEmpty ? (l.title.isEmpty ? l.category : l.title) : l.party)
                                .font(.subheadline.weight(.semibold)).foregroundStyle(Color.primary).lineLimit(1)
                            Text([l.party.isEmpty ? "" : l.title, l.record?.d.mode ?? "", l.status == "paid" ? "" : l.status.capitalized]
                                .filter { !$0.isEmpty }.joined(separator: " · "))
                                .font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                        VStack(alignment: .trailing, spacing: 2) {
                            Text((l.isIn ? "+" : "−") + Fin.money(l.amount)).font(.subheadline.bold()).foregroundStyle(l.isIn ? .green : .red)
                            if let b = balance[l.id] {
                                Text("Bal " + (b < 0 ? "−" : "") + Fin.money(b)).font(.caption2).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
            if list.count > shown {
                Button("Show \(min(100, list.count - shown)) more") { shown += 100 }
            }
        } header: {
            Text("All entries (\(list.count))")
        }
        .lookRows()
    }
}
