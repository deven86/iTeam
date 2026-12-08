import SwiftUI
import SwiftData
import Charts

// MARK: - "My Dashboard": the person builds their own dashboards from cards (numbers, lists and charts — pie, donut,
// bar, line, area, spider/radar, gauge, calendar heat map) fed by their modules, and can pin it to the bottom bar.
// Cards are worked out from what is on this phone; company cards only for the owner and admins.

struct DashCard: Codable, Identifiable, Hashable {
    var id = UUID().uuidString
    var source = "approvals"
    var style = "number"
    var period = "month"       // week, month, quarter, year
    var company = ""           // company ID, "" = personal / all
    var size = "wide"          // small, wide, large
}

struct Dash: Codable, Identifiable, Hashable {
    var id = UUID().uuidString
    var name = "My dashboard"
    var cards: [DashCard] = []
}

struct DashSource: Identifiable {
    let id: String, title: String, icon: String, styles: [String], company: Bool
    static let all: [DashSource] = [
        .init(id: "approvals", title: "Approvals waiting on me", icon: "checkmark.seal.fill", styles: ["number", "list"], company: false),
        .init(id: "today", title: "Today's meetings & tasks", icon: "sun.max.fill", styles: ["list", "number"], company: false),
        .init(id: "attToday", title: "Attendance today", icon: "person.badge.clock.fill", styles: ["donut", "pie", "bar", "number"], company: true),
        .init(id: "attTrend", title: "People present per day", icon: "chart.line.uptrend.xyaxis", styles: ["line", "area", "bar"], company: true),
        .init(id: "attHeat", title: "Attendance calendar", icon: "calendar", styles: ["heatmap"], company: true),
        .init(id: "teamRadar", title: "Team performance (spider)", icon: "hexagon", styles: ["radar"], company: true),
        .init(id: "myHours", title: "My working hours", icon: "clock.fill", styles: ["gauge", "number"], company: true),
        .init(id: "tasks", title: "My tasks by status", icon: "checklist", styles: ["donut", "pie", "bar", "number"], company: false),
        .init(id: "tasksDone", title: "Tasks finished per day", icon: "checkmark.circle", styles: ["bar", "line", "area"], company: false),
        .init(id: "finance", title: "Money in vs out", icon: "indianrupeesign.circle.fill", styles: ["bar", "line"], company: true),
        .init(id: "finCats", title: "Spending by category", icon: "chart.pie.fill", styles: ["donut", "pie", "bar"], company: true),
        .init(id: "due", title: "Money due & waiting", icon: "exclamationmark.circle.fill", styles: ["number", "list"], company: true),
        .init(id: "stock", title: "Requirements by stage", icon: "cart.fill", styles: ["bar", "donut", "pie"], company: true),
        .init(id: "crm", title: "Leads by stage", icon: "person.crop.circle.badge.checkmark", styles: ["bar", "donut", "pie"], company: true),
    ]
    static func of(_ id: String) -> DashSource { all.first { $0.id == id } ?? all[0] }
}

enum DashStyle {
    static func title(_ s: String) -> String {
        ["number": "Number", "list": "List", "pie": "Pie", "donut": "Donut", "bar": "Bar", "line": "Line", "area": "Area",
         "radar": "Spider", "gauge": "Gauge", "heatmap": "Calendar heat map"][s] ?? s.capitalized
    }
}

/// What a card shows.
enum DashValue {
    case number(String, String)
    case parts([(String, Double)])
    case list([String])
    case radar(axes: [String], rows: [(String, [Double])])
    case gauge(Double, String)
    case heat([(Date, Double)])
}

@MainActor
enum DashStore {
    static let key = "dash.v1"
    static func load() -> [Dash] {
        guard let d = UserDefaults.standard.data(forKey: key), let v = try? JSONDecoder().decode([Dash].self, from: d), !v.isEmpty else {
            return [Dash(name: "My dashboard", cards: [DashCard(source: "approvals", style: "number", size: "small"),
                                                       DashCard(source: "tasks", style: "donut", size: "small"),
                                                       DashCard(source: "today", style: "list")])]
        }
        return v
    }
    static func save(_ v: [Dash]) { UserDefaults.standard.set(try? JSONEncoder().encode(v), forKey: key) }
}

// MARK: - Data

@MainActor
enum DashData {
    static func range(_ period: String) -> (Date, Date) {
        let cal = Calendar.current, now = Date.now
        let start: Date
        switch period {
        case "week": start = cal.date(byAdding: .day, value: -6, to: cal.startOfDay(for: now)) ?? now
        case "quarter": start = cal.date(byAdding: .month, value: -3, to: now) ?? now
        case "year": start = cal.date(byAdding: .year, value: -1, to: now) ?? now
        default: start = cal.date(byAdding: .day, value: -29, to: cal.startOfDay(for: now)) ?? now
        }
        return (cal.startOfDay(for: start), now)
    }
    static func days(_ period: String) -> [Date] {
        let (a, b) = range(period)
        var out: [Date] = [], d = a
        while d <= b && out.count < 400 { out.append(d); d = Calendar.current.date(byAdding: .day, value: 1, to: d) ?? b.addingTimeInterval(1) }
        return out
    }

    /// Companies I run (owner or admin): only these can feed company cards.
    static func companies(_ e: SyncEngine) -> [AttRecord] {
        guard let ctx = e.context else { return [] }
        return ((try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? [])
            .filter { $0.company.isStaff(e.me) && $0.company.archived != true }.sorted { $0.company.name < $1.company.name }
    }

    static func value(_ card: DashCard, _ e: SyncEngine) -> DashValue {
        guard let ctx = e.context else { return .number("—", "") }
        let me = e.me
        switch card.source {
        case "approvals":
            let items = Inbox.load(e).forMe
            if card.style == "list" { return .list(items.prefix(6).map { "\($0.module): \($0.title)" }) }
            let late = items.filter(\.overdue).count
            return .number("\(items.count)", late > 0 ? "\(late) waiting over a day" : "waiting on you")
        case "today":
            let start = Calendar.current.startOfDay(for: .now), end = start.addingTimeInterval(86_400)
            let meets = ((try? ctx.fetch(FetchDescriptor<Meeting>(predicate: #Predicate { !$0.deleted && $0.start >= start && $0.start < end }))) ?? []).sorted { $0.start < $1.start }
            let tasks = ((try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted }))) ?? [])
                .filter { !$0.isDone && $0.assignees.contains(me) && ($0.dueAt.map { $0 < end } ?? false) }
            if card.style == "number" { return .number("\(meets.count + tasks.count)", "\(meets.count) meetings · \(tasks.count) tasks due") }
            return .list(meets.map { "📅 \($0.start.formatted(date: .omitted, time: .shortened)) \($0.title)" } + tasks.prefix(8).map { "☑️ \($0.title)" })
        case "attToday", "attTrend", "attHeat", "teamRadar", "myHours":
            return attendance(card, e, ctx)
        case "tasks":
            let mine = ((try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted }))) ?? []).filter { $0.assignees.contains(me) || $0.createdBy == me }
            let overdue = mine.filter { !$0.isDone && ($0.dueAt.map { $0 < .now } ?? false) }.count
            let open = mine.filter { $0.status == .open }.count - overdue
            let prog = mine.filter { $0.status == .inProgress }.count
            let (a, _) = range(card.period)
            let done = mine.filter { $0.isDone && ($0.completedAt ?? .distantPast) >= a }.count
            if card.style == "number" { return .number("\(max(0, open) + prog + overdue)", "open · \(overdue) overdue · \(done) done") }
            return .parts([("To do", Double(max(0, open))), ("In progress", Double(prog)), ("Overdue", Double(overdue)), ("Done", Double(done))])
        case "tasksDone":
            let (a, _) = range(card.period)
            let done = ((try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted && $0.completedAt != nil }))) ?? [])
                .filter { ($0.completedBy == me || $0.doneBy[me] != nil) && ($0.completedAt ?? .distantPast) >= a }
            return .parts(bucket(done.compactMap(\.completedAt), period: card.period))
        case "finance", "finCats", "due":
            return finance(card, e, ctx)
        case "stock":
            let reqs = ((try? ctx.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.kind == "req" && !$0.deleted }))) ?? [])
                .filter { card.company.isEmpty || $0.companyID == card.company }.filter { ReqFlow.isOpen($0) }
            return .parts(ReqFlow.stages.map { s in (s, Double(reqs.filter { $0.status == s }.count)) })
        case "crm":
            let leads = ((try? ctx.fetch(FetchDescriptor<CRMLead>(predicate: #Predicate { !$0.deleted }))) ?? [])
                .filter { card.company.isEmpty || $0.companyID == card.company }
            let stages = Array(Set(leads.map(\.stage))).sorted()
            return .parts(stages.map { s in (s.capitalized, Double(leads.filter { $0.stage == s }.count)) })
        default: return .number("—", "")
        }
    }

    private static func attendance(_ card: DashCard, _ e: SyncEngine, _ ctx: ModelContext) -> DashValue {
        let cid = card.company.isEmpty ? (companies(e).first?.id ?? "") : card.company
        guard !cid.isEmpty else { return .number("—", "Set up a company in Attendance") }
        let cutoff = Att.key(range(card.period).0.addingTimeInterval(-86_400))
        let recs = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.companyID == cid && ($0.kind != "entry" || $0.day >= cutoff) }))) ?? []
        let data = AttData(recs, companyID: cid)
        let people = data.active
        switch card.source {
        case "attToday":
            var c: [String: Int] = [:]
            for m in people { c[group(data.status(m, .now)), default: 0] += 1 }
            let order = ["Present", "Late", "On leave", "Absent", "Not in yet", "Off"]
            if card.style == "number" { return .number("\((c["Present"] ?? 0) + (c["Late"] ?? 0)) / \(people.count)", "present today · \(c["Late"] ?? 0) late") }
            return .parts(order.compactMap { k in c[k].map { (k, Double($0)) } })
        case "attTrend", "attHeat":
            let ds = days(card.period).suffix(card.source == "attHeat" ? 42 : 400)
            let rows = ds.map { d -> (Date, Double) in
                (d, Double(people.filter { ["present", "grace", "late", "halfday"].contains(data.status($0, d)) }.count))
            }
            if card.source == "attHeat" { return .heat(Array(rows)) }
            return .parts(rows.map { ($0.0.formatted(.dateTime.day().month(.abbreviated)), $0.1) })
        case "myHours":
            guard let m = data.members.first(where: { $0.member.userID == e.me }) else { return .number("—", "You're not on this company's list") }
            let ds = days("week")
            let s = Att.summary(member: m, company: data.c, days: ds, entries: data.entries, leaves: data.leaves, holidays: data.holidays)
            let h = Double(s.minutesWorked) / 60
            if card.style == "number" { return .number(String(format: "%.1f h", h), "worked in the last 7 days") }
            return .gauge(min(1, h / 48), String(format: "%.0f of 48 h", h))
        default: // teamRadar
            let ds = days(card.period)
            let tasks = ((try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted && $0.completedAt != nil }))) ?? [])
            let (a, _) = range(card.period)
            let roster = recs.filter { $0.kind == "roster" && $0.status == "done" && !$0.deleted && Att.date($0.day) >= a }
            var raw: [(String, [Double])] = []
            for m in people.prefix(6) {
                let s = Att.summary(member: m, company: data.c, days: ds, entries: data.entries, leaves: data.leaves, holidays: data.holidays)
                let att = s.workingDays > 0 ? Double(s.present + s.n("halfday")) / Double(s.workingDays) : 0
                let punctual = s.present > 0 ? Double(s.present - s.n("late")) / Double(s.present) : 0
                let u = m.member.userID
                let t = Double(tasks.filter { !u.isEmpty && ($0.completedBy == u || $0.doneBy[u] != nil) && ($0.completedAt ?? .distantPast) >= a }.count)
                let r = Double(roster.filter { $0.memberID == m.id }.count)
                raw.append((data.name(m, e), [att, punctual, t, r, Double(s.minutesWorked)]))
            }
            // Counts become 0…1 against the best in the team.
            var rows = raw
            for k in 2..<5 {
                let mx = raw.map { $0.1[k] }.max() ?? 0
                for i in rows.indices { rows[i].1[k] = mx > 0 ? raw[i].1[k] / mx : 0 }
            }
            return .radar(axes: ["Attendance", "On time", "Tasks", "Roster", "Hours"], rows: rows)
        }
    }

    private static func group(_ st: String) -> String {
        switch st {
        case "present", "grace": return "Present"
        case "late", "halfday": return "Late"
        case "leave", "unpaid": return "On leave"
        case "absent": return "Absent"
        case "holiday", "off": return "Off"
        default: return "Not in yet"
        }
    }

    private static func finance(_ card: DashCard, _ e: SyncEngine, _ ctx: ModelContext) -> DashValue {
        let book = card.company.isEmpty ? "personal" : card.company
        let (a, _) = range(card.period)
        let all = ((try? ctx.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.book == book }))) ?? [])
        switch card.source {
        case "due":
            let due = all.filter { $0.status == "due" || $0.status == "pending" }.sorted { $0.date < $1.date }
            if card.style == "list" { return .list(due.prefix(6).map { "\($0.date.formatted(date: .abbreviated, time: .omitted)) · \($0.d.title.isEmpty ? $0.category : $0.d.title) · \(Money.format($0.amount))" }) }
            return .number(Money.format(due.reduce(0) { $0 + $1.amount }), "\(due.count) due or waiting approval")
        case "finCats":
            var c: [String: Double] = [:]
            for r in all where r.status == "paid" && r.direction == "out" && r.date >= a { c[r.category.isEmpty ? "Other" : r.category, default: 0] += r.amount }
            return .parts(c.sorted { $0.value > $1.value }.prefix(8).map { ($0.key, $0.value) })
        default:
            let paid = all.filter { $0.status == "paid" && $0.date >= a }
            let inn = paid.filter { $0.direction == "in" }.reduce(0) { $0 + $1.amount }
            let out = paid.filter { $0.direction == "out" }.reduce(0) { $0 + $1.amount }
            return .parts([("Money in", inn), ("Money out", out)])
        }
    }

    /// Counts per day (week / month) or per month (quarter / year).
    private static func bucket(_ dates: [Date], period: String) -> [(String, Double)] {
        let byMonth = period == "quarter" || period == "year"
        let cal = Calendar.current
        if byMonth {
            let (a, _) = range(period)
            var out: [(String, Double)] = []
            var m = cal.date(from: cal.dateComponents([.year, .month], from: a)) ?? a
            while m <= .now {
                let next = cal.date(byAdding: .month, value: 1, to: m) ?? .now
                out.append((m.formatted(.dateTime.month(.abbreviated)), Double(dates.filter { $0 >= m && $0 < next }.count)))
                m = next
            }
            return out
        }
        return days(period).map { d in (d.formatted(.dateTime.day().month(.abbreviated)), Double(dates.filter { cal.isDate($0, inSameDayAs: d) }.count)) }
    }
}

// MARK: - Screens

struct MyDashboardView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @State private var dashes: [Dash] = DashStore.load()
    @AppStorage("dash.current") private var currentID = ""
    @State private var adding = false
    @State private var editing: DashCard?
    @State private var renaming = false
    @State private var newName = ""
    @State private var editMode: EditMode = .inactive
    @State private var share: ShareItems?
    @State private var tick = 0

    private var index: Int { dashes.firstIndex { $0.id == currentID } ?? 0 }

    var body: some View {
        let dash = dashes[index]
        List {
            if dash.cards.isEmpty {
                ContentUnavailableView("Build your dashboard", systemImage: "square.grid.2x2",
                                       description: Text("Add cards: approvals, attendance, tasks, money, stock, leads — as numbers, lists or charts (pie, bar, line, spider…)."))
            }
            ForEach(dash.cards) { c in
                DashCardView(card: c, tick: tick)
                    .contentShape(Rectangle())
                    .onTapGesture { if editMode == .inactive { editing = c } }
                    .listRowInsets(EdgeInsets(top: 6, leading: 12, bottom: 6, trailing: 12))
            }
            .onMove { from, to in dashes[index].cards.move(fromOffsets: from, toOffset: to); DashStore.save(dashes) }
            .onDelete { dashes[index].cards.remove(atOffsets: $0); DashStore.save(dashes) }
            Button { adding = true } label: { Label("Add a card", systemImage: "plus.circle.fill") }
        }
        .lookRows()
        .lookScreen()
        .environment(\.editMode, $editMode)
        .navigationTitle(dash.name)
        .refreshable { await engine.sync(); tick += 1 }
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Menu {
                    ForEach(dashes) { d in Button { currentID = d.id } label: { Label(d.name, systemImage: d.id == dash.id ? "checkmark" : "square.grid.2x2") } }
                    Divider()
                    Button("New dashboard", systemImage: "plus") {
                        let d = Dash(name: "Dashboard \(dashes.count + 1)")
                        dashes.append(d); currentID = d.id; DashStore.save(dashes)
                    }
                    Button("Rename", systemImage: "pencil") { newName = dash.name; renaming = true }
                    if dashes.count > 1 {
                        Button("Delete this dashboard", systemImage: "trash", role: .destructive) {
                            dashes.remove(at: index); currentID = dashes.first?.id ?? ""; DashStore.save(dashes)
                        }
                    }
                } label: { Image(systemName: "square.grid.2x2") }
            }
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button(editMode == .active ? "Done" : "Arrange") { withAnimation { editMode = editMode == .active ? .inactive : .active } }
                Menu {
                    Button("Export dashboard (PDF)", systemImage: "doc.richtext") { exportPDF(dash) }
                } label: { Image(systemName: "ellipsis.circle") }
            }
        }
        .sheet(isPresented: $adding) {
            NavigationStack { DashCardEditor(card: DashCard()) { c in dashes[index].cards.append(c); DashStore.save(dashes) } }
        }
        .sheet(item: $editing) { c in
            NavigationStack {
                DashCardEditor(card: c, onDelete: {
                    dashes[index].cards.removeAll { $0.id == c.id }; DashStore.save(dashes)
                }) { n in
                    if let i = dashes[index].cards.firstIndex(where: { $0.id == n.id }) { dashes[index].cards[i] = n; DashStore.save(dashes) }
                }
            }
        }
        .alert("Rename dashboard", isPresented: $renaming) {
            TextField("Name", text: $newName)
            Button("Save") { if !newName.trimmingCharacters(in: .whitespaces).isEmpty { dashes[index].name = newName.trimmingCharacters(in: .whitespaces); DashStore.save(dashes) } }
            Button("Cancel", role: .cancel) {}
        }
        .shareSheet($share)
    }

    private func exportPDF(_ dash: Dash) {
        var html = "<h2>\(dash.name)</h2>"
        var charts: [PDFChart] = []
        for c in dash.cards {
            let src = DashSource.of(c.source)
            let v = DashData.value(c, engine)
            html += "<h3>\(src.title)</h3>"
            switch v {
            case .number(let a, let b): html += "<p><b>\(a)</b> \(b)</p>"
            case .list(let l): html += "<ul>" + l.map { "<li>\($0)</li>" }.joined() + "</ul>"
            case .parts(let p):
                html += "<p>" + p.map { "\($0.0): \(Fmt.num($0.1))" }.joined(separator: " · ") + "</p>"
                let kind: PDFChart.Kind = ["pie", "donut"].contains(c.style) ? .pie : (["line", "area"].contains(c.style) ? .line : .bar)
                charts.append(PDFChart(kind: kind, title: src.title, labels: p.map(\.0), values: p.map(\.1)))
            case .radar(let axes, let rows):
                html += "<table><tr><th></th>" + axes.map { "<th>\($0)</th>" }.joined() + "</tr>"
                for r in rows { html += "<tr><td>\(r.0)</td>" + r.1.map { "<td>\(Int($0 * 100))%</td>" }.joined() + "</tr>" }
                html += "</table>"
            case .gauge(_, let t): html += "<p>\(t)</p>"
            case .heat(let d): html += "<p>" + d.suffix(14).map { "\($0.0.formatted(.dateTime.day().month(.abbreviated))): \(Int($0.1))" }.joined(separator: " · ") + "</p>"
            }
        }
        if let url = PDFMaker.make(title: dash.name, bodyHTML: html, fileName: dash.name, module: "My Dashboard", icon: "square.grid.2x2.fill",
                                   colors: [0x5B5BF7, 0x00B4D8], charts: charts) {
            share = ShareItems(items: [url])
        }
    }
}

extension Fmt {
    static func num(_ v: Double) -> String { v == v.rounded() ? String(Int(v)) : String(format: "%.1f", v) }
}

struct DashCardView: View {
    let card: DashCard
    var tick = 0
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look

    private var height: CGFloat { card.size == "small" ? 120 : card.size == "large" ? 260 : 180 }

    var body: some View {
        let src = DashSource.of(card.source)
        let v = DashData.value(card, engine)
        let _ = tick
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Label(src.title, systemImage: src.icon).font(.subheadline.weight(.semibold)).lineLimit(1)
                Spacer()
                if DashSource.of(card.source).company, let c = companyName { Text(c).font(.caption2).foregroundStyle(look.textSecondary).lineLimit(1) }
            }
            content(v).frame(minHeight: card.style == "number" || card.style == "list" ? nil : height)
        }
        .padding(.vertical, 4)
    }

    private var companyName: String? {
        card.company.isEmpty ? nil : engine.attRecord(card.company)?.company.name
    }

    @ViewBuilder private func content(_ v: DashValue) -> some View {
        switch v {
        case .number(let big, let small):
            VStack(alignment: .leading, spacing: 2) {
                Text(big).font(.system(size: 34, weight: .bold, design: .rounded)).minimumScaleFactor(0.5).lineLimit(1)
                Text(small).font(.caption).foregroundStyle(look.textSecondary)
            }
        case .list(let rows):
            if rows.isEmpty { Text("Nothing here").font(.footnote).foregroundStyle(look.textSecondary) }
            ForEach(Array(rows.enumerated()), id: \.offset) { _, r in Text(r).font(.footnote).lineLimit(1) }
        case .parts(let p):
            chart(p)
        case .radar(let axes, let rows):
            RadarChart(axes: axes, rows: rows)
        case .gauge(let f, let t):
            Gauge(value: f) { Text("") } currentValueLabel: { Text(t).font(.caption) }
                .gaugeStyle(.accessoryCircularCapacity).scaleEffect(1.6).frame(maxWidth: .infinity)
        case .heat(let d):
            HeatCalendar(days: d)
        }
    }

    @ViewBuilder private func chart(_ p: [(String, Double)]) -> some View {
        let pts = p.enumerated().map { DashPoint(i: $0.offset, label: $0.element.0, value: $0.element.1) }
        if pts.allSatisfy({ $0.value == 0 }) {
            Text("No data for this period yet").font(.footnote).foregroundStyle(look.textSecondary)
        } else {
            switch card.style {
            case "pie", "donut":
                Chart(pts) { x in
                    SectorMark(angle: .value("Value", x.value), innerRadius: .ratio(card.style == "donut" ? 0.55 : 0), angularInset: 1.5)
                        .foregroundStyle(by: .value("Name", x.label))
                }
                .chartLegend(position: .trailing, alignment: .center)
            case "line":
                Chart(pts) { x in
                    LineMark(x: .value("When", x.label), y: .value("Value", x.value)).interpolationMethod(.catmullRom)
                    PointMark(x: .value("When", x.label), y: .value("Value", x.value)).symbolSize(pts.count > 20 ? 0 : 20)
                }
                .chartXAxis { AxisMarks(values: .automatic(desiredCount: 5)) }
            case "area":
                Chart(pts) { x in
                    AreaMark(x: .value("When", x.label), y: .value("Value", x.value)).interpolationMethod(.catmullRom)
                        .foregroundStyle(LinearGradient(colors: [look.accent.opacity(0.6), look.accent.opacity(0.05)], startPoint: .top, endPoint: .bottom))
                }
                .chartXAxis { AxisMarks(values: .automatic(desiredCount: 5)) }
            default:
                Chart(pts) { x in
                    BarMark(x: .value("Name", x.label), y: .value("Value", x.value)).foregroundStyle(by: .value("Name", x.label))
                }
                .chartLegend(pts.count > 8 ? .hidden : .automatic)
                .chartXAxis { AxisMarks(values: .automatic(desiredCount: 6)) }
            }
        }
    }
}

struct DashPoint: Identifiable { let i: Int; let label: String; let value: Double; var id: Int { i } }

/// Spider / radar chart: one coloured shape per person over the same axes (values 0…1).
struct RadarChart: View {
    let axes: [String]
    let rows: [(String, [Double])]
    private let colors: [Color] = PDFMaker.palette.map { Color(hex: $0) }

    var body: some View {
        if rows.isEmpty {
            Text("Add people in Attendance to compare them").font(.footnote).foregroundStyle(.secondary)
        } else {
            VStack(spacing: 6) {
                GeometryReader { g in
                    let c = CGPoint(x: g.size.width / 2, y: g.size.height / 2)
                    let r = min(g.size.width, g.size.height) / 2 - 22
                    ZStack {
                        ForEach(1..<5) { ring in poly(Array(repeating: Double(ring) / 4, count: axes.count), c, r).stroke(Color.secondary.opacity(0.25), lineWidth: 1) }
                        ForEach(axes.indices, id: \.self) { i in
                            Path { p in p.move(to: c); p.addLine(to: point(i, 1, c, r)) }.stroke(Color.secondary.opacity(0.25))
                            Text(axes[i]).font(.caption2).position(point(i, 1.2, c, r))
                        }
                        ForEach(Array(rows.enumerated()), id: \.offset) { k, row in
                            poly(row.1, c, r).fill(colors[k % colors.count].opacity(0.18))
                            poly(row.1, c, r).stroke(colors[k % colors.count], lineWidth: 2)
                        }
                    }
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(Array(rows.enumerated()), id: \.offset) { k, row in
                            Label(row.0, systemImage: "circle.fill").font(.caption2).foregroundStyle(colors[k % colors.count])
                        }
                    }
                }
            }
        }
    }

    private func point(_ i: Int, _ v: Double, _ c: CGPoint, _ r: CGFloat) -> CGPoint {
        let a = -Double.pi / 2 + 2 * Double.pi * Double(i) / Double(max(axes.count, 1))
        return CGPoint(x: c.x + CGFloat(cos(a) * v) * r, y: c.y + CGFloat(sin(a) * v) * r)
    }
    private func poly(_ vals: [Double], _ c: CGPoint, _ r: CGFloat) -> Path {
        Path { p in
            for (i, v) in vals.enumerated() {
                let pt = point(i, max(0, min(1, v)), c, r)
                if i == 0 { p.move(to: pt) } else { p.addLine(to: pt) }
            }
            p.closeSubpath()
        }
    }
}

/// Calendar heat map: one square per day, darker = more.
struct HeatCalendar: View {
    let days: [(Date, Double)]
    var body: some View {
        let mx = max(days.map(\.1).max() ?? 1, 1)
        let cols = Array(repeating: GridItem(.flexible(), spacing: 4), count: 7)
        LazyVGrid(columns: cols, spacing: 4) {
            ForEach(Array(days.enumerated()), id: \.offset) { _, d in
                RoundedRectangle(cornerRadius: 4)
                    .fill(Color.green.opacity(d.1 == 0 ? 0.08 : 0.2 + 0.8 * d.1 / mx))
                    .frame(height: 18)
                    .overlay(Text(d.0.formatted(.dateTime.day())).font(.system(size: 8)).foregroundStyle(.secondary))
            }
        }
    }
}

struct DashCardEditor: View {
    @State var card: DashCard
    var onDelete: (() -> Void)? = nil
    var onSave: (DashCard) -> Void
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let src = DashSource.of(card.source)
        let comps = DashData.companies(engine)
        Form {
            Section("What to show") {
                Picker("Data", selection: $card.source) { ForEach(DashSource.all) { s in Label(s.title, systemImage: s.icon).tag(s.id) } }
                    .pickerStyle(.navigationLink)
                    .onChange(of: card.source) { _, v in let s = DashSource.of(v); if !s.styles.contains(card.style) { card.style = s.styles[0] } }
                Picker("Show as", selection: $card.style) { ForEach(src.styles, id: \.self) { Text(DashStyle.title($0)).tag($0) } }
            }
            Section {
                Picker("Period", selection: $card.period) {
                    Text("Last 7 days").tag("week"); Text("Last 30 days").tag("month"); Text("Last 3 months").tag("quarter"); Text("Last 12 months").tag("year")
                }
                if src.company {
                    Picker(card.source.hasPrefix("fin") || card.source == "finance" || card.source == "due" ? "Book" : "Company", selection: $card.company) {
                        Text(card.source.hasPrefix("fin") || card.source == "finance" || card.source == "due" ? "Personal" : "First company").tag("")
                        ForEach(comps) { c in Text(c.company.name).tag(c.id) }
                    }
                }
                Picker("Size", selection: $card.size) { Text("Small").tag("small"); Text("Wide").tag("wide"); Text("Large").tag("large") }
                    .pickerStyle(.segmented)
            } footer: { Text("Company cards show only for companies you own or run as an admin.") }
            Section("Preview") { DashCardView(card: card) }
            if let onDelete {
                Section { Button("Remove card", role: .destructive) { onDelete(); dismiss() } }
            }
        }
        .navigationTitle(onDelete == nil ? "Add a card" : "Edit card")
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) { Button(onDelete == nil ? "Add" : "Save") { onSave(card); Haptics.success(); dismiss() } }
        }
    }
}
