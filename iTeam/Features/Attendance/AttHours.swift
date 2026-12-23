import SwiftData
import SwiftUI

// MARK: - Working hours per person (owner and admins only)
//
// Daily, weekly, monthly, quarterly and yearly totals from the punches. Regular employees and visiting (hourly) staff are
// shown in separate sections and never added together. Visiting staff also get their pay (hours × rate) and every
// missing punch-out is flagged — the app never guesses it. Same on Android (AttHours.kt).

enum AttPeriod: String, CaseIterable, Identifiable {
    case day = "Day", week = "Week", month = "Month", quarter = "Quarter", year = "Year"
    var id: String { rawValue }

    func range(_ d: Date) -> (Date, Date) {
        var c = Calendar.current
        c.firstWeekday = 2
        let start: Date
        switch self {
        case .day: start = c.startOfDay(for: d)
        case .week: start = c.dateInterval(of: .weekOfYear, for: d)?.start ?? d
        case .month: start = c.dateInterval(of: .month, for: d)?.start ?? d
        case .quarter:
            let m = c.component(.month, from: d), y = c.component(.year, from: d)
            start = c.date(from: DateComponents(year: y, month: ((m - 1) / 3) * 3 + 1, day: 1)) ?? d
        case .year: start = c.dateInterval(of: .year, for: d)?.start ?? d
        }
        let end: Date
        switch self {
        case .day: end = c.date(byAdding: .day, value: 1, to: start)!
        case .week: end = c.date(byAdding: .day, value: 7, to: start)!
        case .month: end = c.date(byAdding: .month, value: 1, to: start)!
        case .quarter: end = c.date(byAdding: .month, value: 3, to: start)!
        case .year: end = c.date(byAdding: .year, value: 1, to: start)!
        }
        return (start, end)
    }

    func step(_ d: Date, _ n: Int) -> Date {
        let c = Calendar.current
        switch self {
        case .day: return c.date(byAdding: .day, value: n, to: d)!
        case .week: return c.date(byAdding: .day, value: 7 * n, to: d)!
        case .month: return c.date(byAdding: .month, value: n, to: d)!
        case .quarter: return c.date(byAdding: .month, value: 3 * n, to: d)!
        case .year: return c.date(byAdding: .year, value: n, to: d)!
        }
    }

    func title(_ d: Date) -> String {
        let (s, e) = range(d)
        switch self {
        case .day: return s.formatted(date: .abbreviated, time: .omitted)
        case .month: return s.formatted(.dateTime.month(.wide).year())
        case .year: return s.formatted(.dateTime.year())
        default: return s.formatted(date: .abbreviated, time: .omitted) + " – " + e.addingTimeInterval(-1).formatted(date: .abbreviated, time: .omitted)
        }
    }
}

struct AttHoursRow: Identifiable {
    let id: String
    let name: String
    let minutes: Int
    let days: Int
    let open: Int
    let rate: Double
    var pay: Double { Double(minutes) / 60 * rate }
}

enum AttHours {
    static func hm(_ m: Int) -> String { m == 0 ? "0h" : "\(m / 60)h" + (m % 60 == 0 ? "" : " \(m % 60)m") }

    @MainActor static func rows(_ data: AttData, _ people: [AttRecord], from: Date, to: Date, engine: SyncEngine) -> [AttHoursRow] {
        let a = Att.key(from), b = Att.key(to.addingTimeInterval(-1)), today = Att.key(.now)
        let ids = Set(people.map(\.id))
        var mins: [String: Int] = [:], days: [String: Int] = [:], open: [String: Int] = [:]
        for e in data.entries where ids.contains(e.memberID) && e.day >= a && e.day <= b {
            let d = e.entry
            mins[e.memberID, default: 0] += d.workedMinutes
            if d.workedMinutes > 0 { days[e.memberID, default: 0] += 1 }
            if d.isOpen && e.day < today { open[e.memberID, default: 0] += 1 }
        }
        return people.map { m in
            AttHoursRow(id: m.id, name: data.name(m, engine), minutes: mins[m.id] ?? 0, days: days[m.id] ?? 0, open: open[m.id] ?? 0, rate: m.member.hourlyRate ?? 0)
        }.sorted { $0.minutes > $1.minutes }
    }
}

struct AttHoursView: View {
    let companyID: String
    @EnvironmentObject var engine: SyncEngine
    @Query private var recs: [AttRecord]
    @State private var period: AttPeriod = .month
    @State private var date = Date.now
    @State private var share: ShareItems?

    init(companyID: String) {
        self.companyID = companyID
        _recs = Query(filter: #Predicate<AttRecord> { $0.companyID == companyID })
    }

    var body: some View {
        let data = AttData(recs, companyID: companyID)
        let (from, to) = period.range(date)
        let regular = AttHours.rows(data, data.active, from: from, to: to, engine: engine)
        let visiting = AttHours.rows(data, data.visitors, from: from, to: to, engine: engine)
        return Group {
            if !data.c.isStaff(engine.me) {
                ContentUnavailableView("Only the owner and admins", systemImage: "lock.fill", description: Text("Working hours are visible to the company's owner and admins."))
            } else {
                List {
                    Section {
                        Picker("Period", selection: $period) { ForEach(AttPeriod.allCases) { Text(LocalizedStringKey($0.rawValue)).tag($0) } }.pickerStyle(.segmented)
                        HStack {
                            Button { date = period.step(date, -1) } label: { Image(systemName: "chevron.left") }.buttonStyle(.borderless)
                            Spacer()
                            Text(period.title(date)).font(.headline)
                            Spacer()
                            Button { date = period.step(date, 1) } label: { Image(systemName: "chevron.right") }.buttonStyle(.borderless)
                        }
                    }
                    rowsSection("Regular employees", regular, visiting: false)
                    rowsSection("Visiting staff", visiting, visiting: true)
                }
                .toolbar {
                    ToolbarItem(placement: .primaryAction) {
                        Button("PDF", systemImage: "doc.richtext") { pdf(data, regular, visiting) }
                    }
                }
                .shareSheet($share)
            }
        }
        .navigationTitle("Working hours")
    }

    @ViewBuilder private func rowsSection(_ title: String, _ rows: [AttHoursRow], visiting: Bool) -> some View {
        Section {
            if rows.isEmpty { Text(visiting ? "No visiting staff. Mark a member “Visiting staff” in their profile." : "No employees yet.").foregroundStyle(.secondary) }
            ForEach(rows) { r in
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text(r.name).font(.subheadline.weight(.semibold))
                            if visiting { Text("Visiting").font(.caption2.bold()).padding(.horizontal, 6).padding(.vertical, 2).background(Capsule().fill(Color.purple.opacity(0.18))) }
                        }
                        Text("\(r.days) day\(r.days == 1 ? "" : "s")" + (r.open > 0 ? " · \(r.open) missing punch-out" : "")).font(.caption)
                            .foregroundStyle(r.open > 0 ? .red : .secondary)
                    }
                    Spacer()
                    VStack(alignment: .trailing, spacing: 2) {
                        Text(AttHours.hm(r.minutes)).font(.headline.monospacedDigit())
                        if visiting && r.rate > 0 { Text(BizSpecs.money(r.pay)).font(.caption).foregroundStyle(.green) }
                    }
                }
            }
        } header: {
            Text("\(title) · \(AttHours.hm(rows.reduce(0) { $0 + $1.minutes }))" + (visiting && rows.contains { $0.rate > 0 } ? " · pay \(BizSpecs.money(rows.reduce(0) { $0 + $1.pay }))" : ""))
        } footer: {
            if visiting { Text("Only closed in–out pairs count. A missing punch-out is never guessed — fix it from the person's day.") }
        }
    }

    private func pdf(_ data: AttData, _ regular: [AttHoursRow], _ visiting: [AttHoursRow]) {
        let e = PDFMaker.esc
        func table(_ rows: [AttHoursRow], pay: Bool) -> String {
            "<table><tr><th>Name</th><th>Days</th><th>Hours</th>\(pay ? "<th>Rate</th><th>Pay</th>" : "")<th>Missing punch-out</th></tr>" + rows.map { r in
                "<tr><td>\(e(r.name))</td><td>\(r.days)</td><td>\(AttHours.hm(r.minutes))</td>" + (pay ? "<td>\(BizSpecs.money(r.rate))</td><td>\(BizSpecs.money(r.pay))</td>" : "") + "<td>\(r.open)</td></tr>"
            }.joined() + "</table>"
        }
        var h = "<p class='muted'>\(e(data.c.name)) · \(e(period.rawValue)): \(e(period.title(date)))</p>"
        h += "<h2>Regular employees — \(AttHours.hm(regular.reduce(0) { $0 + $1.minutes }))</h2>" + table(regular, pay: false)
        h += "<h2>Visiting staff — \(AttHours.hm(visiting.reduce(0) { $0 + $1.minutes }))</h2>" + table(visiting, pay: true)
        var charts: [PDFChart] = []
        if !regular.isEmpty { charts.append(PDFChart(kind: .bar, title: "Regular — hours", labels: regular.prefix(12).map(\.name), values: regular.prefix(12).map { Double($0.minutes) / 60 })) }
        if !visiting.isEmpty { charts.append(PDFChart(kind: .bar, title: "Visiting — hours", labels: visiting.prefix(12).map(\.name), values: visiting.prefix(12).map { Double($0.minutes) / 60 })) }
        let old = UserDefaults.standard.string(forKey: "activeCompanyID")
        UserDefaults.standard.set(companyID, forKey: "activeCompanyID")
        defer { UserDefaults.standard.set(old, forKey: "activeCompanyID") }
        if let u = PDFMaker.make(title: "Working hours — \(period.title(date))", bodyHTML: h, fileName: "Working hours \(data.c.name)", module: "Attendance",
                                 icon: "clock.fill", colors: [0x2EA06E, 0x1E7A55], charts: charts) {
            share = ShareItems(items: [u]); Haptics.success()
        }
    }
}

/// Visiting staff today: who is in now, every in–out pair with its selfie, hours so far.
struct AttVisitingTodayView: View {
    let companyID: String
    @EnvironmentObject var engine: SyncEngine
    @Query private var recs: [AttRecord]

    init(companyID: String) {
        self.companyID = companyID
        _recs = Query(filter: #Predicate<AttRecord> { $0.companyID == companyID })
    }

    var body: some View {
        let data = AttData(recs, companyID: companyID)
        List {
            ForEach(data.visitors) { m in
                let e = data.entry(m, .now)?.entry
                Section {
                    if let e, !e.pairs.isEmpty {
                        ForEach(Array(e.pairs.enumerated()), id: \.offset) { _, p in
                            HStack {
                                Text(p.0.formatted(date: .omitted, time: .shortened) + " – " + (p.1?.formatted(date: .omitted, time: .shortened) ?? "in now"))
                                Spacer()
                                if let o = p.1 { Text(AttHours.hm(Int(o.timeIntervalSince(p.0) / 60))).foregroundStyle(.secondary) }
                            }
                        }
                        if e.photoIn != nil || e.photoInRef != nil {
                            PunchPhotoImage(data: e.photoIn, ref: e.photoInRef) { img in
                                Image(uiImage: img).resizable().scaledToFit().frame(height: 120).clipShape(RoundedRectangle(cornerRadius: 10))
                            }
                        }
                    } else {
                        Text("Not punched in today").foregroundStyle(.secondary)
                    }
                } header: {
                    Text("\(data.name(m, engine)) · Visiting · \(AttHours.hm(e?.workedMinutes ?? 0))" + ((m.member.hourlyRate ?? 0) > 0 ? " · \(BizSpecs.money(m.member.hourlyRate ?? 0))/h" : ""))
                }
            }
        }
        .navigationTitle("Visiting staff today")
    }
}

/// A punch photo wherever it is: inside the record (older punches) or a file (new ones).
struct PunchPhotoImage<Content: View>: View {
    let data: Data?
    let ref: AttachmentRef?
    @ViewBuilder var content: (UIImage) -> Content
    @State private var loaded: UIImage?

    var body: some View {
        Group {
            if let data, let img = UIImage(data: data) { content(img) }
            else if let loaded { content(loaded) }
            else if ref != nil { ProgressView().controlSize(.small) }
        }
        .task(id: ref?.id) {
            guard data == nil, let ref else { return }
            if let d = await PunchPhotos.data(ref) { loaded = UIImage(data: d) }
        }
    }
}
