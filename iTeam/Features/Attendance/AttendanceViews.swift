import SwiftUI
import SwiftData
import PhotosUI

// MARK: - One company's records, worked out once per screen

struct AttData {
    let company: AttRecord?
    let c: AttCompanyData
    let members: [AttRecord]
    let entries: [AttRecord]
    let leaves: [AttRecord]
    let holidays: [AttRecord]
    let changes: [AttRecord]
    let archived: [AttRecord]
    /// Punches by "member|day", so a list of people does not search every punch for every row.
    private let entryIndex: [String: AttRecord]

    init(_ recs: [AttRecord], companyID: String) {
        let live = recs.filter { !$0.deleted }
        company = recs.first { $0.kind == "company" && $0.id == companyID }
        c = company?.company ?? AttCompanyData()
        members = live.filter { $0.kind == "member" }.sorted { $0.member.name.localizedCaseInsensitiveCompare($1.member.name) == .orderedAscending }
        let punches = live.filter { $0.kind == "entry" }
        entries = punches
        var idx: [String: AttRecord] = [:]
        idx.reserveCapacity(punches.count)
        for e in punches { let k = e.memberID + "|" + e.day; if idx[k] == nil { idx[k] = e } }
        entryIndex = idx
        leaves = live.filter { $0.kind == "leave" }.sorted { $0.leave.from > $1.leave.from }
        holidays = live.filter { $0.kind == "holiday" }.sorted { $0.day < $1.day }
        changes = live.filter { $0.kind == "change" }.sorted { $0.updatedAt > $1.updatedAt }
        archived = recs.filter { $0.deleted && $0.kind != "company" }.sorted { $0.updatedAt > $1.updatedAt }
    }

    /// Regular employees only — visiting (hourly) staff are never mixed in: own list, totals and payout.
    var active: [AttRecord] { members.filter { $0.member.active && !$0.member.isVisiting } }
    var visitors: [AttRecord] { members.filter { $0.member.active && $0.member.isVisiting } }

    func entry(_ m: AttRecord, _ day: Date) -> AttRecord? {
        entryIndex[m.id + "|" + Att.key(day)]
    }
    func status(_ m: AttRecord, _ day: Date) -> String {
        Att.status(member: m, company: c, day: day, entry: entry(m, day), leaves: leaves, holidays: holidays)
    }
    func summary(_ m: AttRecord, month: Date) -> Att.Summary {
        Att.summary(member: m, company: c, days: Att.monthDays(month), entries: entries, leaves: leaves, holidays: holidays)
    }
    func member(_ id: String) -> AttRecord? { members.first { $0.id == id } }
    @MainActor func name(_ m: AttRecord?, _ engine: SyncEngine) -> String {
        guard let m else { return "Removed member" }
        let d = m.member
        if !d.name.isEmpty { return d.name }
        return d.isUser ? engine.name(of: d.userID) : "Unnamed"
    }
    @MainActor func name(_ id: String, _ engine: SyncEngine) -> String { name(member(id), engine) }
}

// MARK: - Home

struct AttendanceHomeView: View {
    @EnvironmentObject var engine: SyncEngine
    @Query(filter: #Predicate<AttRecord> { ($0.kind == "company" || $0.kind == "member") && !$0.deleted }) private var heads: [AttRecord]
    @AppStorage("att.current") private var currentID = ""

    private var companies: [AttRecord] {
        let me = engine.me
        let mine = Set(heads.filter { $0.kind == "member" && $0.member.userID == me && $0.member.accepted != false }.map(\.companyID))
        // Archived companies leave the list (the owner restores them from "Archived companies").
        return heads.filter { $0.kind == "company" && $0.company.archived != true && ($0.company.ownerID == me || mine.contains($0.id)) }
            .sorted { $0.company.name < $1.company.name }
    }
    private var current: AttRecord? { companies.first { $0.id == currentID } ?? companies.first }

    var body: some View {
        NavigationStack {
            Group {
                if let comp = current {
                    if comp.company.isStaff(engine.me) {
                        AttStaffDashboard(companyID: comp.id)
                    } else if let m = heads.first(where: { $0.kind == "member" && $0.companyID == comp.id && $0.member.userID == engine.me }) {
                        AttMyView(companyID: comp.id, memberID: m.id)
                    }
                } else {
                    AttWelcomeView()
                }
            }
            .toolbar {
                if companies.count > 1 {
                    ToolbarItem(placement: .topBarLeading) {
                        Menu {
                            ForEach(companies) { c in
                                Button { currentID = c.id } label: {
                                    Label(c.company.name, systemImage: c.id == current?.id ? "checkmark" : "building.2")
                                }
                            }
                        } label: { Image(systemName: "building.2.crop.circle") }
                    }
                }
            }
        }
    }
}

struct AttWelcomeView: View {
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var modules: ModuleRegistry
    @State private var creating = false
    @State private var name = ""

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                EmptyStateView(icon: "person.badge.clock.fill", title: "Attendance",
                               message: "Punch in and out by phone, selfie with location, rotating QR or a kiosk. Late and half-day rules, leaves, holidays, and registers in PDF, Excel (CSV) and Tally.",
                               actionTitle: modules.isOn(ModuleRegistry.attendance) ? "Set up my company" : nil) { creating = true }
                Button("Track my own attendance", systemImage: "person.crop.circle.badge.clock") { selfTrack() }
                    .buttonStyle(.glassProminent)
                Text("Just for you: punch in and out, leaves and a monthly register — no company or employees needed.")
                    .font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center).padding(.horizontal)
                if modules.isOn(ModuleRegistry.attendance) {
                    Button("Try a demo", systemImage: "wand.and.stars") { AttDemo.create(engine) }.buttonStyle(.glass)
                } else {
                    NavigationLink { ModuleStoreView() } label: { Label("Get Attendance in the Module Store", systemImage: "bag.fill") }
                        .buttonStyle(.glassProminent)
                    Text("Employees never pay — when your employer adds you, your attendance appears here.")
                        .font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center).padding(.horizontal)
                }
            }
            .padding()
        }
        .lookScreen()
        .navigationTitle("Attendance")
        .alert("Company or branch name", isPresented: $creating) {
            TextField("e.g. Jondhale & Co.", text: $name)
            Button("Create") {
                let n = name.trimmingCharacters(in: .whitespaces)
                if !n.isEmpty { UserDefaults.standard.set(engine.attCreateCompany(name: n), forKey: "att.current") }
                name = ""
            }
            Button("Cancel", role: .cancel) {}
        }
    }

    /// Self use: a one-person "company" with me as the only member.
    private func selfTrack() {
        let id = engine.attCreateCompany(name: "My attendance")
        UserDefaults.standard.set(id, forKey: "att.current")
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(500))
            guard let company = engine.attRecord(id) else { return }
            var m = AttMemberData()
            m.userID = engine.me
            let parts = engine.myName.split(separator: " ", maxSplits: 1).map(String.init)
            m.first = parts.first ?? "Me"; m.last = parts.count > 1 ? parts[1] : ""
            m.accepted = true
            engine.attSaveMember(company: company, existing: nil, m)
            Haptics.big()
        }
    }
}

// MARK: - Owner / admin dashboard

struct AttStaffDashboard: View {
    let companyID: String
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @Query private var recs: [AttRecord]
    @State private var day = Date.now
    @State private var addMember = false
    @State private var mark = false
    @State private var kiosk = false
    @State private var qr = false
    @State private var recordLeave = false
    @State private var shareItems: ShareItems?
    @State private var leaveToDecide: AttRecord?
    @State private var newCompany = false
    @State private var showArchived = false
    @State private var newName = ""

    init(companyID: String) {
        self.companyID = companyID
        // Entries carry punch selfies: loading every day since the start made this screen freeze. The dashboard
        // needs recent days only (reports and hours load their own data).
        let cutoff = Att.key(Date.now.addingTimeInterval(-120 * 86_400))
        _recs = Query(filter: #Predicate<AttRecord> { $0.companyID == companyID && ($0.kind != "entry" || $0.day >= cutoff) })
    }

    private var d: AttData { AttData(recs, companyID: companyID) }
    private var isOwner: Bool { recs.first { $0.id == companyID }?.company.ownerID == engine.me }

    var body: some View {
        let data = d
        let statuses = data.active.map { AttSt(m: $0, s: data.status($0, day)) }
        List {
            tiles(statuses)
            actions(data)
            attention(data)
            todaySection(data, statuses)
            manage(data)
        }
        .lookScreen()
        .navigationTitle(data.c.name.isEmpty ? "Attendance" : data.c.name)
        .toolbar { toolbar(data) }
        .refreshable { await engine.sync() }
        .sheet(isPresented: $addMember) { if let comp = data.company { NavigationStack { AttMemberEditor(company: comp, existing: nil) } } }
        .sheet(isPresented: $mark) { if let comp = data.company { NavigationStack { AttMarkSheet(company: comp, data: data) } } }
        .sheet(isPresented: $recordLeave) { if let comp = data.company { NavigationStack { AttLeaveEditor(company: comp, member: nil, staff: true) } } }
        .sheet(isPresented: $qr) { if let comp = data.company { AttQRView(company: comp) } }
        .sheet(item: $leaveToDecide) { l in NavigationStack { AttLeaveDetail(leaveID: l.id, companyID: companyID) } }
        .fullScreenCover(isPresented: $kiosk) { AttKioskView(companyID: companyID) }
        .sheet(isPresented: $showArchived) { NavigationStack { AttArchivedCompanies() } }
        .alert("New company or branch", isPresented: $newCompany) {
            TextField("Name", text: $newName)
            Button("Create") {
                let n = newName.trimmingCharacters(in: .whitespaces)
                if !n.isEmpty { UserDefaults.standard.set(engine.attCreateCompany(name: n), forKey: "att.current") }
                newName = ""
            }
            Button("Cancel", role: .cancel) {}
        } message: { Text("Switch between companies with the building button at the top left.") }
        .shareSheet($shareItems)
    }

    @ViewBuilder
    private func tiles(_ statuses: [AttSt]) -> some View {
        let present = statuses.filter { ["present", "grace", "late", "halfday"].contains($0.s) }.count
        let late = statuses.filter { ["late", "halfday"].contains($0.s) }.count
        let absent = statuses.filter { $0.s == "absent" }.count
        let leave = statuses.filter { ["leave", "unpaid"].contains($0.s) }.count
        Section {
            HStack(spacing: 8) {
                AttTile(value: "\(present)/\(statuses.count)", label: "Present", icon: "checkmark.circle.fill", color: 0x34C759)
                AttTile(value: "\(late)", label: "Late", icon: "clock.badge.exclamationmark", color: 0xFF9500)
                AttTile(value: "\(absent)", label: "Absent", icon: "xmark.circle.fill", color: 0xFF3B30)
                AttTile(value: "\(leave)", label: "On leave", icon: "beach.umbrella.fill", color: 0x5856D6)
            }
            DatePicker("Day", selection: $day, in: ...Date.now, displayedComponents: .date)
        }
        .listRowBackground(Color.clear)
    }

    @ViewBuilder
    private func actions(_ data: AttData) -> some View {
        Section {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    if data.c.kiosk { AttAction(title: "Kiosk", icon: "rectangle.portrait.and.arrow.right") { kiosk = true } }
                    if data.c.needQR || data.c.selfPunch { AttAction(title: "Show QR", icon: "qrcode") { qr = true } }
                    AttAction(title: "Mark", icon: "hand.tap.fill") { mark = true }
                    AttAction(title: "Leave", icon: "beach.umbrella") { recordLeave = true }
                    AttAction(title: "Member", icon: "person.badge.plus") { addMember = true }
                }
                .padding(.vertical, 2)
            }
        }
        .listRowBackground(Color.clear)
        .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 16))
    }

    @ViewBuilder
    private func attention(_ data: AttData) -> some View {
        let leaves = data.leaves.filter { $0.status == "pending" }
        let visits = recs.filter { $0.kind == "visit" && !$0.deleted && $0.status == "pending" }
        let changes = isOwner ? data.changes.filter { $0.status == "pending" } : []
        let holidays = isOwner ? data.holidays.filter { $0.status == "pending" } : []
        let waiting = data.members.filter { $0.member.isUser && $0.member.accepted == nil }
        let declined = data.members.filter { $0.member.isUser && $0.member.accepted == false }
        if !(leaves.isEmpty && visits.isEmpty && changes.isEmpty && holidays.isEmpty && waiting.isEmpty && declined.isEmpty) {
            Section("Needs attention") {
                ForEach(visits) { v in
                    let vd = v.visit
                    VStack(alignment: .leading, spacing: 6) {
                        AttLine(icon: "car.fill", color: 0x34AADC, title: "\(data.name(v.memberID, engine)) — visit to \(vd.place)",
                                detail: vd.from.formatted(date: .abbreviated, time: .shortened) + " – " + vd.to.formatted(date: .omitted, time: .shortened) + (vd.purpose.isEmpty ? "" : " · " + vd.purpose), trailing: "")
                        HStack {
                            Button("Approve") { engine.attDecideVisit(v, approve: true, note: ""); Haptics.success() }.buttonStyle(.glassProminent)
                            Button("Reject", role: .destructive) { engine.attDecideVisit(v, approve: false, note: "") }.buttonStyle(.glass)
                        }
                        .controlSize(.small)
                    }
                }
                ForEach(leaves) { l in
                    Button { leaveToDecide = l } label: {
                        AttLine(icon: "beach.umbrella.fill", color: 0x5856D6, title: "\(data.name(l.memberID, engine)) — \(l.leave.type) leave",
                                detail: AttFmt.leaveSpan(l.leave), trailing: "Decide")
                    }
                }
                ForEach(changes) { x in
                    NavigationLink { AttChangesView(companyID: companyID) } label: {
                        AttLine(icon: "pencil.circle.fill", color: 0xFF9500, title: "Change for \(data.name(x.memberID, engine))",
                                detail: "\(Att.date(x.day).formatted(date: .abbreviated, time: .omitted)) · by \(engine.name(of: x.by))", trailing: "Review")
                    }
                }
                ForEach(holidays) { h in
                    NavigationLink { AttHolidaysView(companyID: companyID) } label: {
                        AttLine(icon: "flag.fill", color: 0x007AFF, title: "Holiday “\(h.holiday.name)”",
                                detail: "\(Att.date(h.day).formatted(date: .abbreviated, time: .omitted)) · proposed by \(engine.name(of: h.by))", trailing: "Approve")
                    }
                }
                ForEach(waiting) { m in
                    AttLine(icon: "hourglass", color: 0x8E8E93, title: data.name(m, engine), detail: "Hasn't accepted the invitation yet", trailing: "")
                }
                ForEach(declined) { m in
                    AttLine(icon: "person.fill.xmark", color: 0xFF3B30, title: data.name(m, engine), detail: "Declined — mark them by kiosk or yourself", trailing: "")
                }
            }
            .lookRows()
        }
    }

    @ViewBuilder
    private func todaySection(_ data: AttData, _ statuses: [AttSt]) -> some View {
        Section(Calendar.current.isDateInToday(day) ? "Today" : day.formatted(date: .complete, time: .omitted)) {
            if statuses.isEmpty {
                Button("Add your first member", systemImage: "person.badge.plus") { addMember = true }
            }
            ForEach(statuses) { pair in
                NavigationLink { AttMemberDetail(companyID: companyID, memberID: pair.m.id) } label: {
                    AttMemberRow(member: pair.m, name: data.name(pair.m, engine), status: pair.s, entry: data.entry(pair.m, day))
                }
                .personRow(pair.m.member.userID)
            }
        }
        .lookRows()
    }

    @ViewBuilder
    private func manage(_ data: AttData) -> some View {
        Section("Manage") {
            NavigationLink { AttMembersView(companyID: companyID) } label: { Label("Members (\(data.members.count))", systemImage: "person.3.fill") }
            NavigationLink { AttLeavesView(companyID: companyID) } label: { Label("Leaves", systemImage: "beach.umbrella.fill") }
            NavigationLink { AttHolidaysView(companyID: companyID) } label: { Label("Holidays", systemImage: "flag.fill") }
            if isOwner { NavigationLink { AttChangesView(companyID: companyID) } label: { Label("Change requests", systemImage: "pencil.and.list.clipboard") } }
            NavigationLink { AttReportsView(companyID: companyID) } label: { Label("Reports & export (PDF · Excel · Tally)", systemImage: "chart.bar.doc.horizontal.fill") }
            NavigationLink { AttHoursView(companyID: companyID) } label: { Label("Working hours (day · week · month · quarter · year)", systemImage: "clock.badge.checkmark.fill") }
            NavigationLink { CompanyLeaderboardView(companyID: companyID) } label: { Label("Leaderboard", systemImage: "trophy.fill") }
            if !data.visitors.isEmpty {
                NavigationLink { AttVisitingTodayView(companyID: companyID) } label: {
                    Label("Visiting staff (\(data.visitors.count)) · \(data.visitors.filter { data.entry($0, .now)?.entry.isOpen == true }.count) in now", systemImage: "person.badge.clock.fill")
                }
            }
            if isOwner { NavigationLink { AttSettingsView(companyID: companyID) } label: { Label("Rules & settings", systemImage: "slider.horizontal.3") } }
            NavigationLink { AttArchiveView(companyID: companyID) } label: { Label("Archive (\(data.archived.count))", systemImage: "archivebox.fill") }
            if let mine = data.members.first(where: { $0.member.userID == engine.me }) {
                NavigationLink { AttMyView(companyID: companyID, memberID: mine.id) } label: { Label("My attendance", systemImage: "person.crop.circle.badge.clock") }
            }
        }
        .lookRows()
    }

    @ToolbarContentBuilder
    private func toolbar(_ data: AttData) -> some ToolbarContent {
        ToolbarItem(placement: .primaryAction) { Button { addMember = true } label: { Image(systemName: "person.badge.plus") } }
        ToolbarItem(placement: .secondaryAction) {
            Button("Add another company", systemImage: "building.2.fill") { newCompany = true }
        }
        if let comp = data.company, comp.company.ownerID == engine.me {
            ToolbarItem(placement: .secondaryAction) {
                Button("Archive company", systemImage: "archivebox") {
                    // Wait for the menu to close before the company leaves the screen (this crashed before).
                    let id = comp.id, eng = engine
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { if let c = eng.attRecord(id) { eng.attArchive(c, true) } }
                }
            }
        }
        ToolbarItem(placement: .secondaryAction) {
            Button("Archived companies", systemImage: "archivebox.fill") { showArchived = true }
        }
        ToolbarItem(placement: .secondaryAction) {
            Button("Export report (PDF)", systemImage: "doc.richtext") {
                if let url = PDFMaker.make(title: "\(data.c.name) — Attendance \(day.formatted(.dateTime.month(.wide).year()))",
                                           bodyHTML: AttExport.registerHTML(data, month: day, engine: engine), fileName: "Attendance register", module: "Attendance", icon: "person.badge.clock.fill", colors: [0x11998E, 0x38EF7D], charts: PDFCharts.attendance(data, month: day, engine: engine)) {
                    shareItems = ShareItems(items: [url])
                }
            }
        }
    }
}

// MARK: - Small pieces

struct AttTile: View {
    let value: String
    let label: String
    let icon: String
    let color: UInt32
    @Environment(\.look) private var look
    var body: some View {
        VStack(spacing: 3) {
            Image(systemName: icon).foregroundStyle(Color(hex: color))
            Text(value).font(.headline.bold()).lineLimit(1).minimumScaleFactor(0.6)
            Text(label).font(.caption2).foregroundStyle(look.textSecondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity).padding(.vertical, 10).lookCard(padding: 4)
    }
}

struct AttAction: View {
    let title: String
    let icon: String
    let action: () -> Void
    var body: some View {
        Button { Haptics.tap(); action() } label: {
            VStack(spacing: 4) {
                Image(systemName: icon).font(.title3)
                Text(title).font(.caption2.weight(.semibold))
            }
            .frame(width: 68, height: 54)
        }
        .buttonStyle(.glass)
    }
}

struct AttLine: View {
    let icon: String
    let color: UInt32
    let title: String
    let detail: String
    let trailing: String
    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: icon).foregroundStyle(.white).frame(width: 32, height: 32)
                .background(Color(hex: color), in: RoundedRectangle(cornerRadius: 8))
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(Color.primary)
                Text(detail).font(.caption).foregroundStyle(.secondary).lineLimit(2)
            }
            Spacer(minLength: 0)
            if !trailing.isEmpty { Text(trailing).font(.caption.bold()).foregroundStyle(Color(hex: color)) }
        }
    }
}

struct AttStatusChip: View {
    let status: String
    var body: some View {
        Text(Att.code(status) == "·" ? "—" : Att.label(status))
            .font(.caption2.bold()).foregroundStyle(.white)
            .padding(.horizontal, 7).padding(.vertical, 3)
            .background(Color(hex: Att.color(status)), in: Capsule())
    }
}

struct AttMemberRow: View {
    let member: AttRecord
    let name: String
    let status: String
    let entry: AttRecord?
    var body: some View {
        let m = member.member
        HStack(spacing: 12) {
            AvatarView(name: name, imageData: m.photo, size: 38)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    Text(name).font(.subheadline.weight(.semibold))
                    if member.status == "admin" { Image(systemName: "star.fill").font(.caption2).foregroundStyle(.orange) }
                    if !m.isUser { Image(systemName: "person.crop.square").font(.caption2).foregroundStyle(.secondary) }
                }
                Text(AttFmt.times(entry?.entry) ?? [m.designation, m.department].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength: 0)
            AttStatusChip(status: status)
        }
    }
}

enum AttFmt {
    static func t(_ d: Date?) -> String { d?.formatted(date: .omitted, time: .shortened) ?? "—" }
    static func times(_ e: AttEntryData?) -> String? {
        guard let e, let i = e.inAt else { return nil }
        var s = "In \(t(i))"
        if let o = e.outAt { s += " · Out \(t(o)) · \(hours(Int(o.timeIntervalSince(i) / 60)))" }
        return s
    }
    static func hours(_ minutes: Int) -> String { "\(minutes / 60)h \(minutes % 60)m" }
    static func leaveSpan(_ l: AttLeaveData) -> String {
        let f = l.from.formatted(.dateTime.day().month(.abbreviated))
        let to = l.to.formatted(.dateTime.day().month(.abbreviated))
        let days = l.halfDay ? "½ day" : "\(l.days.formatted()) day\(l.days == 1 ? "" : "s")"
        return "\(l.days > 1 ? f + " – " + to : f) · \(days) · \(l.paid ? "paid" : "unpaid")"
    }
    static func method(_ m: String) -> String {
        switch m {
        case "qr": "QR"
        case "photo": "Selfie"
        case "geo": "Location"
        case "kiosk": "Kiosk"
        case "edit": "Edited"
        default: "Manual"
        }
    }
}

/// Month calendar with a coloured code per day.
struct AttMonthGrid: View {
    let month: Date
    let status: (Date) -> String
    var onTap: ((Date) -> Void)? = nil
    private let cols = Array(repeating: GridItem(.flexible(), spacing: 4), count: 7)

    var body: some View {
        let days = Att.monthDays(month)
        let lead = ((days.first.map { Calendar.current.component(.weekday, from: $0) } ?? 1) - Calendar.current.firstWeekday + 7) % 7
        VStack(spacing: 6) {
            LazyVGrid(columns: cols, spacing: 4) {
                ForEach(Array(Calendar.current.veryShortStandaloneWeekdaySymbols.rotated(Calendar.current.firstWeekday - 1).enumerated()), id: \.offset) { _, s in
                    Text(s).font(.caption2.bold()).foregroundStyle(.secondary)
                }
                ForEach(0..<lead, id: \.self) { _ in Color.clear.frame(height: 38) }
                ForEach(days, id: \.self) { d in cell(d) }
            }
        }
    }

    private func cell(_ d: Date) -> some View {
        let st = status(d)
        let known = Att.code(st) != "·"
        return Button { onTap?(d) } label: {
            VStack(spacing: 1) {
                Text("\(Calendar.current.component(.day, from: d))").font(.caption.weight(.semibold))
                Text(known ? Att.code(st) : " ").font(.system(size: 8, weight: .bold))
            }
            .frame(maxWidth: .infinity, minHeight: 38)
            .foregroundStyle(known ? .white : .primary)
            .background(known ? Color(hex: Att.color(st)) : Color.secondary.opacity(0.08), in: RoundedRectangle(cornerRadius: 7))
            .overlay { if Calendar.current.isDateInToday(d) { RoundedRectangle(cornerRadius: 7).stroke(Color.primary, lineWidth: 1.5) } }
        }
        .buttonStyle(.plain)
        .disabled(onTap == nil)
    }
}

extension Array {
    func rotated(_ n: Int) -> [Element] {
        guard !isEmpty else { return self }
        let k = ((n % count) + count) % count
        return Array(self[k...] + self[..<k])
    }
}

struct AttSummaryTiles: View {
    let s: Att.Summary
    var body: some View {
        VStack(spacing: 8) {
            HStack(spacing: 8) {
                AttTile(value: "\(s.present)", label: "Present", icon: "checkmark.circle.fill", color: 0x34C759)
                AttTile(value: "\(s.n("late") + s.n("grace"))", label: "Late/grace", icon: "clock.fill", color: 0xFF9500)
                AttTile(value: "\(s.n("halfday"))", label: "Half days", icon: "circle.lefthalf.filled", color: 0xFFCC00)
            }
            HStack(spacing: 8) {
                AttTile(value: "\(s.n("absent"))", label: "Absent", icon: "xmark.circle.fill", color: 0xFF3B30)
                AttTile(value: "\(s.n("leave") + s.n("unpaid"))", label: "Leave", icon: "beach.umbrella.fill", color: 0x5856D6)
                AttTile(value: s.payable.formatted(), label: "Payable days", icon: Currency.icon(".circle.fill"), color: 0x007AFF)
            }
        }
    }
}

// MARK: - One member: calendar, entries, profile

struct AttMemberDetail: View {
    let companyID: String
    let memberID: String
    @EnvironmentObject var engine: SyncEngine
    @Query private var recs: [AttRecord]
    @State private var month = Date.now
    @State private var editDay: AttDay?
    @State private var editProfile = false
    @State private var leave = false
    @State private var confirmRemove = false
    @State private var shareItems: ShareItems?
    @State private var confirmMerge = false
    @State private var sentNote: String?
    @State private var oldData = false
    @State private var handOver = false
    @Environment(\.dismiss) private var dismiss

    init(companyID: String, memberID: String) {
        self.companyID = companyID; self.memberID = memberID
        _recs = Query(filter: #Predicate<AttRecord> { $0.companyID == companyID })
    }

    var body: some View {
        let data = AttData(recs, companyID: companyID)
        if let m = data.members.first(where: { $0.id == memberID }), let comp = data.company {
            content(data, m, comp)
        } else {
            ContentUnavailableView("Member removed", systemImage: "person.fill.xmark")
        }
    }

    private func content(_ data: AttData, _ m: AttRecord, _ comp: AttRecord) -> some View {
        let isOwner = data.c.ownerID == engine.me
        return List {
            AttProfileHeader(member: m, name: data.name(m, engine), company: data.c)
            Section {
                AttMonthPicker(month: $month)
                AttMonthGrid(month: month, status: { data.status(m, $0) }) { d in editDay = AttDay(date: d) }
                AttSummaryTiles(s: data.summary(m, month: month))
            }
            .listRowBackground(Color.clear)
            entriesSection(data, m)
            Section {
                Button("Edit profile", systemImage: "person.text.rectangle") { editProfile = true }
                Button("Record leave", systemImage: "beach.umbrella") { leave = true }
                if isOwner, m.member.isUser {
                    Button(m.status == "admin" ? "Remove as admin" : "Make admin", systemImage: "star") {
                        engine.attSetAdmin(company: comp, m, on: m.status != "admin")
                    }
                }
                if m.member.isUser && m.member.userID != engine.me && (isOwner || data.c.admins.contains(engine.me)) {
                    Button("Send old data to their phone…", systemImage: "arrow.triangle.2.circlepath") { oldData = true }
                    Button("Hand over their work…", systemImage: "arrow.left.arrow.right.circle") { handOver = true }
                }
                if isOwner { Button("Remove member", systemImage: "person.fill.xmark", role: .destructive) { confirmRemove = true } }
            } footer: {
                Text(isOwner ? "Admins mark everyone's attendance and approve leaves. Changing an existing entry by an admin needs your approval."
                             : "Changes to existing entries go to the owner for approval.")
            }
            .lookRows()
            if isOwner, m.member.isUser, let old = engine.attEarlierMember(company: companyID, userID: m.member.userID, except: m.id) {
                let oldCount = recs.filter { $0.memberID == old.id && $0.kind == "entry" && !$0.deleted }.count
                Section {
                    Label("An earlier record of this person was removed\(old.deletedBy.isEmpty ? "" : " by \(engine.name(of: old.deletedBy))"). It holds \(oldCount) attendance day\(oldCount == 1 ? "" : "s").", systemImage: "clock.arrow.circlepath")
                        .font(.footnote)
                    Button("Bring back old history", systemImage: "arrow.uturn.backward.circle.fill") { confirmMerge = true }
                } header: { Text("Earlier record") } footer: { Text("Joins both into one record: the old history comes back and what was recorded since moves onto it.") }
                .lookRows()
                .confirmationDialog("Join the earlier record with this one?", isPresented: $confirmMerge, titleVisibility: .visible) {
                    Button("Bring back old history") {
                        let moved = engine.attMergeMember(company: comp, old: old, into: m)
                        sentNote = "Joined. \(moved) recent record\(moved == 1 ? "" : "s") moved onto the old one; it's sent to their phone too."
                        Haptics.success()
                        let eng = engine, oid = old.id
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { _ = eng; _ = oid; dismiss() }
                    }
                }
            }
            // Staff file (ID, appointment letter, salary slips…) — shared only with the owner and attendance admins.
            DocumentsSection(module: "attendance", recordID: m.id, recordOwner: data.c.ownerID, convID: data.c.adminConvID, title: data.name(m, engine),
                             canAdd: isOwner || data.c.admins.contains(engine.me)).lookRows()
        }
        .lookScreen()
        .navigationTitle(data.name(m, engine))
        .toolbar {
            ToolbarItem(placement: .secondaryAction) {
                Button("Export (PDF)", systemImage: "doc.richtext") {
                    if let url = PDFMaker.make(title: "\(data.name(m, engine)) — \(month.formatted(.dateTime.month(.wide).year()))",
                                               bodyHTML: AttExport.memberHTML(data, m, month: month, engine: engine), fileName: "Attendance \(data.name(m, engine))", module: "Attendance", icon: "person.badge.clock.fill", colors: [0x11998E, 0x38EF7D], charts: PDFCharts.attendanceMember(data, m, month: month)) {
                        shareItems = ShareItems(items: [url])
                    }
                }
            }
        }
        .sheet(item: $editDay) { d in NavigationStack { AttEntryEditor(company: comp, member: m, day: d.date, existing: data.entry(m, d.date)) } }
        .sheet(isPresented: $editProfile) { NavigationStack { AttMemberEditor(company: comp, existing: m) } }
        .sheet(isPresented: $leave) { NavigationStack { AttLeaveEditor(company: comp, member: m, staff: true) } }
        .sheet(isPresented: $oldData) { OldDataSheet(company: comp, userID: m.member.userID) { sentNote = $0 } }
        .sheet(isPresented: $handOver) { HandOverSheet(company: comp, leaver: m.member.userID) { sentNote = $0 } }
        .confirmationDialog("Remove \(data.name(m, engine))?", isPresented: $confirmRemove, titleVisibility: .visible) {
            Button("Remove from attendance", role: .destructive) { engine.attRemoveMember(company: comp, m); dismiss() }
            Button("Remove from all modules", role: .destructive) { engine.attRemoveEverywhere(company: comp, m); dismiss() }
        } message: { Text("“All modules” also removes them from the company's admin and CRM groups. Their records stay in the archive and in your exports.") }
        .shareSheet($shareItems)
        .alert(sentNote ?? "", isPresented: Binding(get: { sentNote != nil }, set: { if !$0 { sentNote = nil } })) { Button("OK") {} }
    }

    @ViewBuilder
    private func entriesSection(_ data: AttData, _ m: AttRecord) -> some View {
        let days = Att.monthDays(month).filter { $0 <= .now }.reversed()
        Section("Days — tap to edit") {
            ForEach(Array(days), id: \.self) { d in
                Button { editDay = AttDay(date: d) } label: {
                    AttDayRow(day: d, status: data.status(m, d), entry: data.entry(m, d), company: data.c)
                }
                .foregroundStyle(Color.primary)
            }
        }
        .lookRows()
    }
}

struct AttSt: Identifiable { let m: AttRecord; let s: String; var id: String { m.id } }

struct AttDay: Identifiable { let date: Date; var id: String { Att.key(date) } }

struct AttDayRow: View {
    let day: Date
    let status: String
    let entry: AttRecord?
    let company: AttCompanyData
    var body: some View {
        HStack(spacing: 10) {
            VStack {
                Text(day.formatted(.dateTime.day())).font(.headline)
                Text(day.formatted(.dateTime.weekday(.abbreviated))).font(.caption2).foregroundStyle(.secondary)
            }
            .frame(width: 38)
            VStack(alignment: .leading, spacing: 2) {
                Text(AttFmt.times(entry?.entry) ?? Att.label(status)).font(.subheadline)
                if let e = entry?.entry { detail(e) }
            }
            Spacer(minLength: 0)
            if let e = entry?.entry {
                if e.photoIn != nil || e.photoInRef != nil { PunchPhotoImage(data: e.photoIn, ref: e.photoInRef) { img in Image(uiImage: img).resizable().scaledToFill().frame(width: 30, height: 30).clipShape(Circle()) } }
                if e.photoOut != nil || e.photoOutRef != nil { PunchPhotoImage(data: e.photoOut, ref: e.photoOutRef) { img in Image(uiImage: img).resizable().scaledToFill().frame(width: 30, height: 30).clipShape(Circle()) } }
            }
            AttStatusChip(status: status)
        }
    }

    private func detail(_ e: AttEntryData) -> some View {
        var bits = [AttFmt.method(e.method)]
        if let dist = e.distance {
            bits.append(company.hasOffice && dist > company.radius ? "⚠️ \(Int(dist)) m from office" : "📍 \(Int(dist)) m")
        }
        if !e.qrIn.isEmpty, !company.qrSecret.isEmpty, let i = e.inAt {
            let kindOK = company.qrMode == nil || (company.qrMode == "daily") == e.qrIn.contains("|-")
            bits.append(Att.qrValid(e.qrIn, secret: company.qrSecret, at: i) && kindOK ? "QR ✓" : "⚠️ QR not valid")
        }
        if !e.note.isEmpty { bits.append(e.note) }
        return Text(bits.joined(separator: " · ")).font(.caption2).foregroundStyle(.secondary).lineLimit(2)
    }
}

struct AttMonthPicker: View {
    @Binding var month: Date
    @State private var wheel = false
    var body: some View {
        HStack {
            Button { month = Calendar.current.date(byAdding: .month, value: -1, to: month) ?? month } label: { Image(systemName: "chevron.left") }
            Spacer()
            // Tap the month for Apple-style wheels: jump straight to any month (16 Dec 2026).
            Button { wheel = true } label: {
                HStack(spacing: 4) {
                    Text(month.formatted(.dateTime.month(.wide).year())).font(.headline)
                    Image(systemName: "chevron.up.chevron.down").font(.caption2.weight(.bold)).foregroundStyle(.secondary)
                }
            }
            .buttonStyle(.plain)
            .accessibilityHint("Choose a month")
            .sheet(isPresented: $wheel) { MonthWheelSheet(month: $month) }
            Spacer()
            Button { month = Calendar.current.date(byAdding: .month, value: 1, to: month) ?? month } label: { Image(systemName: "chevron.right") }
                .disabled(Calendar.current.isDate(month, equalTo: .now, toGranularity: .month))
        }
        .buttonStyle(.glass)
    }
}

struct AttProfileHeader: View {
    let member: AttRecord
    let name: String
    let company: AttCompanyData
    @EnvironmentObject var engine: SyncEngine
    var body: some View {
        let m = member.member
        Section {
            HStack(spacing: 14) {
                AvatarView(name: name, imageData: m.photo, size: 64)
                VStack(alignment: .leading, spacing: 3) {
                    Text(name).font(.title3.bold())
                    Text([m.designation, m.department].filter { !$0.isEmpty }.joined(separator: " · ")).font(.subheadline).foregroundStyle(.secondary)
                    Text(member.status == "admin" ? "Admin" : m.isUser ? (m.accepted == true ? "On iTeam" : m.accepted == false ? "Declined" : "Invitation sent") : "Not on iTeam")
                        .font(.caption.bold()).foregroundStyle(member.status == "admin" ? .orange : .secondary)
                }
            }
            .personRow(m.userID)
            LabeledContent("Duty", value: "\(Att.clock(Att.dutyStart(m, company))) – \(Att.clock(Att.dutyEnd(m, company)))")
            if !m.mobile.isEmpty { LabeledContent("Mobile", value: m.mobile) }
            if !m.email.isEmpty { LabeledContent("Email", value: m.email) }
            if let a = m.age { LabeledContent("Age", value: "\(a)") }
            if !m.sex.isEmpty { LabeledContent("Sex", value: m.sex) }
            ForEach(m.fields) { f in LabeledContent(f.label, value: f.value) }
        }
        .lookRows()
    }
}

// MARK: - Employee: my attendance

struct AttMyView: View {
    let companyID: String
    let memberID: String
    @EnvironmentObject var engine: SyncEngine
    @Query private var recs: [AttRecord]
    @State private var month = Date.now
    @State private var applyLeave = false
    @State private var askVisit = false
    @State private var confirmResign = false
    @State private var punch = AttPunchFlow()
    @State private var showQR: AttRecord?

    init(companyID: String, memberID: String) {
        self.companyID = companyID; self.memberID = memberID
        _recs = Query(filter: #Predicate<AttRecord> { $0.companyID == companyID })
    }

    var body: some View {
        let data = AttData(recs, companyID: companyID)
        if let m = data.members.first(where: { $0.id == memberID }), let comp = data.company {
            list(data, m, comp)
                .sheet(isPresented: $applyLeave) { NavigationStack { AttLeaveEditor(company: comp, member: m, staff: false) } }
                .sheet(isPresented: $askVisit) { NavigationStack { AttVisitRequest(company: comp, member: m) } }
                .confirmationDialog("Resign from “\(comp.company.name)”?", isPresented: $confirmResign, titleVisibility: .visible) {
                    Button("Resign", role: .destructive) {
                        // Let the dialog close before the screen it sits on changes (this crashed before).
                        let id = m.id, eng = engine
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) {
                            if let fresh = eng.attRecord(id) { eng.attResign(fresh) }
                            UserDefaults.standard.removeObject(forKey: "att.current")
                        }
                    }
                } message: { Text("You stop punching here and leave the company's chats in every module. Your past records stay with you and the owner.") }
                .modifier(AttPunchModifier(flow: $punch, company: comp, member: m))
                .sheet(item: $showQR) { AttQRView(company: $0, onSite: true) }
        } else {
            ContentUnavailableView("Not found", systemImage: "person.fill.questionmark")
        }
    }

    private func list(_ data: AttData, _ m: AttRecord, _ comp: AttRecord) -> some View {
        List {
            if m.member.accepted == nil && m.member.isUser {
                invite(data, m)
            } else {
                if (m.member.termsVer ?? 0) < (data.c.termsVer ?? 1) {
                    Section {
                        NavigationLink { PortfolioView() } label: {
                            Label("Read and accept \(data.c.name)'s terms", systemImage: "doc.badge.clock").font(.subheadline.weight(.semibold)).foregroundStyle(.orange)
                        }
                    }
                }
                today(data, m)
                Section { AttendanceBadgeRow(days: data.entries.filter { $0.memberID == m.id && $0.entry.inAt != nil }.count) }
                Section {
                    AttMonthPicker(month: $month)
                    AttMonthGrid(month: month, status: { data.status(m, $0) })
                    AttSummaryTiles(s: data.summary(m, month: month))
                }
                .listRowBackground(Color.clear)
                leaves(data, m)
                myVisits(m)
                holidays(data)
            }
        }
        .lookScreen()
        .navigationTitle(data.c.name)
        .refreshable { await engine.sync() }
        .toolbar {
            if m.member.accepted != false {
                ToolbarItem(placement: .primaryAction) { Button("Apply leave", systemImage: "beach.umbrella") { applyLeave = true } }
                ToolbarItem(placement: .primaryAction) { Button("Request a visit", systemImage: "car.fill") { askVisit = true } }
                ToolbarItem(placement: .secondaryAction) { Button("Resign from company", systemImage: "rectangle.portrait.and.arrow.right", role: .destructive) { confirmResign = true } }
            }
        }
    }

    @ViewBuilder private func myVisits(_ m: AttRecord) -> some View {
        let mine = Array(recs.filter { $0.kind == "visit" && !$0.deleted && $0.memberID == m.id }.sorted { $0.createdAt > $1.createdAt }.prefix(5))
        if !mine.isEmpty {
            Section("My visit requests") {
                ForEach(mine) { v in
                    let vd = v.visit
                    AttLine(icon: "car.fill", color: 0x34AADC, title: vd.place,
                            detail: vd.from.formatted(date: .abbreviated, time: .shortened) + (vd.note.isEmpty ? "" : " · " + vd.note),
                            trailing: v.status == "pending" ? "Waiting" : v.status.capitalized)
                }
            }
            .lookRows()
        }
    }

    private func invite(_ data: AttData, _ m: AttRecord) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 10) {
                Label("\(engine.name(of: data.c.ownerID)) added you to “\(data.c.name)” attendance", systemImage: "building.2.fill").font(.headline)
                Text("You'll punch in and out here, apply for leave and see your own record. Only you, the owner and the admins see your attendance.")
                    .font(.subheadline).foregroundStyle(.secondary)
                DisclosureGroup("Terms you accept by joining (\(HR.standardTerms.count) points)") {
                    ForEach(Array(HR.standardTerms.enumerated()), id: \.offset) { i, t in Text("\(i + 1). \(t)").font(.caption) }
                    if let own = data.c.terms, !own.isEmpty { Text(own).font(.caption) }
                }
                .font(.subheadline.weight(.semibold))
                HStack {
                    Button("Accept terms & join") { engine.attAnswerInvite(m, accept: true) }.buttonStyle(.glassProminent)
                    Button("Decline", role: .destructive) { engine.attAnswerInvite(m, accept: false) }.buttonStyle(.glass)
                }
            }
            .padding(.vertical, 6)
        }
        .lookRows()
    }

    private func today(_ data: AttData, _ m: AttRecord) -> some View {
        let e = data.entry(m, .now)
        let st = data.status(m, .now)
        let md = m.member
        return Section {
            VStack(spacing: 12) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(Date.now.formatted(date: .complete, time: .omitted)).font(.subheadline.weight(.semibold))
                        Text("Duty \(Att.clock(Att.dutyStart(md, data.c))) – \(Att.clock(Att.dutyEnd(md, data.c))) · grace \(data.c.grace) min")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    AttStatusChip(status: st)
                }
                Text(AttFmt.times(e?.entry) ?? "Not punched in yet").font(.title3.bold())
                if (data.c.selfPunch || md.isVisiting) && md.canPunch {
                    // Visiting staff can punch in and out several times a day.
                    let done = e?.entry.outAt != nil && !md.isVisiting
                    Button {
                        punch.start(e?.entry.inAt == nil ? "in" : "out")
                    } label: {
                        Label(done ? "Done for today" : ((e?.entry.isOpen ?? false) ? "Punch out" : "Punch in"),
                              systemImage: e?.entry.inAt == nil ? "arrow.right.circle.fill" : "arrow.left.circle.fill")
                            .font(.headline).frame(maxWidth: .infinity).padding(.vertical, 6)
                    }
                    .buttonStyle(.glassProminent)
                    .disabled(done || ["holiday", "leave", "unpaid"].contains(st) && e == nil)
                    Text(AttPunchFlow.needs(data.c.rules(for: md))).font(.caption2).foregroundStyle(.secondary)
                    if data.c.canShowQR(engine.me), !data.c.isStaff(engine.me), let comp = data.company {
                        Button("Show the office QR", systemImage: "qrcode") { showQR = comp }.font(.subheadline)
                    }
                } else {
                    Text("Your attendance is marked by the kiosk or your manager.").font(.caption).foregroundStyle(.secondary)
                }
            }
            .padding(.vertical, 6)
        }
        .lookRows()
    }

    @ViewBuilder
    private func leaves(_ data: AttData, _ m: AttRecord) -> some View {
        let mine = data.leaves.filter { $0.memberID == m.id }
        Section("My leaves") {
            if mine.isEmpty { Text("No leave applications yet.").foregroundStyle(.secondary) }
            ForEach(mine) { l in
                NavigationLink { AttLeaveDetail(leaveID: l.id, companyID: companyID) } label: {
                    AttLine(icon: "beach.umbrella.fill", color: l.status == "approved" ? 0x34C759 : l.status == "rejected" ? 0xFF3B30 : 0xFF9500,
                            title: "\(l.leave.type) leave", detail: AttFmt.leaveSpan(l.leave), trailing: l.status.capitalized)
                }
            }
        }
        .lookRows()
    }

    @ViewBuilder
    private func holidays(_ data: AttData) -> some View {
        let upcoming = data.holidays.filter { $0.status == "approved" && Att.date($0.day) >= Calendar.current.startOfDay(for: .now) }
        if !upcoming.isEmpty {
            Section("Upcoming holidays") {
                ForEach(upcoming.prefix(8)) { h in
                    LabeledContent(h.holiday.name, value: Att.date(h.day).formatted(date: .abbreviated, time: .omitted))
                }
            }
            .lookRows()
        }
    }
}

// MARK: - Editors

struct AttMemberEditor: View {
    let company: AttRecord
    let existing: AttRecord?
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @State private var d = AttMemberData()
    @State private var onITeam = false
    @State private var pin = ""
    @State private var ageText = ""
    @State private var ownTimes = false
    @State private var start = Date.now
    @State private var end = Date.now
    @State private var photoPick: PhotosPickerItem?
    @State private var loaded = false
    @State private var showsQR = false

    /// Company rule / Required / Not required for one punch step.
    private func rulePicker(_ title: String, _ companyRule: Bool, _ value: Binding<Bool?>) -> some View {
        Picker(title, selection: Binding(get: { value.wrappedValue.map { $0 ? 1 : 2 } ?? 0 }, set: { value.wrappedValue = $0 == 0 ? nil : $0 == 1 })) {
            Text("Company rule (\(companyRule ? "required" : "not required"))").tag(0)
            Text("Required").tag(1)
            Text("Not required").tag(2)
        }
    }

    var body: some View {
        Form {
            if existing == nil || (existing?.member.isUser == false && company.company.ownerID == engine.me) {
                Section {
                    Picker("Who", selection: $onITeam) { Text("Not on iTeam").tag(false); Text("iTeam contact").tag(true) }.pickerStyle(.segmented)
                    if onITeam {
                        Picker("Contact", selection: $d.userID) {
                            Text("Choose…").tag("")
                            ForEach(contacts, id: \.userID) { c in Text(c.name).tag(c.userID) }
                        }
                    }
                } footer: {
                    Text(onITeam ? "They get an invitation; once they accept they punch in on their own phone and see only their own attendance."
                                 : "People without iTeam are marked by the kiosk, the owner or an admin.")
                }
            }
            Section("Profile") {
                HStack {
                    AvatarView(name: d.name.isEmpty ? "?" : d.name, imageData: d.photo, size: 56)
                    PhotosPicker(selection: $photoPick, matching: .images) { Label(d.photo == nil ? "Add photo" : "Change photo", systemImage: "camera") }
                    Button { Presenter.camera(front: true) { img in d.photo = img.jpegData(compressionQuality: 0.9).flatMap { ImageShrink.jpeg($0, side: 240) } } } label: {
                        Image(systemName: "camera.fill")
                    }
                    .buttonStyle(.borderless)
                }
                TextField("First name", text: $d.first)
                TextField("Last name", text: $d.last)
                TextField("Age", text: $ageText).keyboardType(.numberPad)
                Picker("Sex", selection: $d.sex) { Text("—").tag(""); Text("Male").tag("Male"); Text("Female").tag("Female"); Text("Other").tag("Other") }
                TextField("Department", text: $d.department)
                TextField("Designation", text: $d.designation)
                TextField("Mobile", text: $d.mobile).keyboardType(.phonePad)
                TextField("Email", text: $d.email).keyboardType(.emailAddress).textInputAutocapitalization(.never)
            }
            Section("Custom fields") {
                ForEach($d.fields) { $f in
                    HStack {
                        TextField("Label", text: $f.label).frame(maxWidth: 120)
                        TextField("Value", text: $f.value)
                    }
                }
                .onDelete { d.fields.remove(atOffsets: $0) }
                Button("Add field", systemImage: "plus") { d.fields.append(AttField(label: "", value: "")) }
            }
            Section {
                Toggle("Own duty timings", isOn: $ownTimes)
                if ownTimes {
                    DatePicker("Duty starts", selection: $start, displayedComponents: .hourAndMinute)
                    DatePicker("Duty ends", selection: $end, displayedComponents: .hourAndMinute)
                }
                SecureField(d.pinHash.isEmpty ? "Kiosk PIN (optional, 4–6 digits)" : "New kiosk PIN (leave empty to keep)", text: $pin).keyboardType(.numberPad)
                Toggle("Active", isOn: $d.active)
            } header: { Text("Timings & kiosk") } footer: {
                Text("Company duty: \(Att.clock(company.company.dutyStart)) – \(Att.clock(company.company.dutyEnd)). Inactive members are kept but not counted.")
            }
            Section {
                rulePicker("QR scan", company.company.needQR, $d.needQR)
                rulePicker("Selfie", company.company.needPhoto, $d.needPhoto)
                rulePicker("Location", company.company.needGeo, $d.needGeo)
                if d.isUser && !company.company.isStaff(d.userID) && company.company.ownerID == engine.me {
                    Toggle("Can show the office QR to others", isOn: $showsQR)
                }
            } header: { Text("Punch rules for this person") } footer: {
                Text("“Company rule” follows Attendance → Rules & settings. Use this for someone who arrives before the admin: turn off QR scan for them, or let them show the office QR — it appears on their phone only while they are at the office.")
            }
            Section {
                Toggle("Visiting staff (paid by the hour)", isOn: Binding(get: { d.visiting == true }, set: { d.visiting = $0 ? true : nil }))
                if d.visiting == true {
                    TextField(Currency.label("Rate per hour"), value: Binding(get: { d.hourlyRate ?? 0 }, set: { d.hourlyRate = $0 > 0 ? $0 : nil }), format: .number).keyboardType(.decimalPad)
                }
            } header: { Text("Visiting") } footer: {
                Text("Visiting staff are kept apart from regular employees: own list, own hours and payout, not in late marks, leave or payable days. They punch in and out with a selfie, as many times a day as needed.")
            }
        }
        .navigationTitle(existing == nil ? "Add member" : "Edit member")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) { Button("Save") { save() }.disabled(!valid) }
        }
        .onChange(of: d.userID) { _, id in
            if let c = contacts.first(where: { $0.userID == id }), d.first.isEmpty {
                let parts = c.name.split(separator: " ", maxSplits: 1).map(String.init)
                d.first = parts.first ?? ""; d.last = parts.count > 1 ? parts[1] : ""
                if d.photo == nil, let a = c.avatar { d.photo = ImageShrink.jpeg(a, side: 240) }
            }
        }
        .onChange(of: photoPick) { _, item in
            Task { if let data = try? await item?.loadTransferable(type: Data.self) { d.photo = ImageShrink.jpeg(data, side: 240) } }
        }
        .onAppear(perform: load)
    }

    private var valid: Bool { !(d.first.trimmingCharacters(in: .whitespaces).isEmpty) && (!onITeam || !d.userID.isEmpty) }

    private func load() {
        guard !loaded else { return }
        loaded = true
        let c = company.company
        if let existing {
            d = existing.member
            onITeam = d.isUser
            ageText = d.age.map(String.init) ?? ""
            ownTimes = d.dutyStart != nil
            showsQR = company.company.canShowQR(d.userID)
        }
        start = Att.at(d.dutyStart ?? c.dutyStart, on: .now)
        end = Att.at(d.dutyEnd ?? c.dutyEnd, on: .now)
    }

    private func save() {
        if !onITeam { d.userID = existing?.member.userID ?? "" }
        d.age = Int(ageText)
        d.dutyStart = ownTimes ? Att.minutes(start) : nil
        d.dutyEnd = ownTimes ? Att.minutes(end) : nil
        if !pin.isEmpty { d.pinHash = AttMemberData.hashPIN(pin) }
        d.fields = d.fields.filter { !$0.label.isEmpty || !$0.value.isEmpty }
        engine.attSaveMember(company: company, existing: existing, d)
        // "Can show the office QR" lives on the company record (owner only), so the QR key reaches just those people.
        var cd = company.company
        if cd.ownerID == engine.me, d.isUser, showsQR != cd.canShowQR(d.userID) {
            var list = (cd.qrShowers ?? []).filter { $0 != d.userID }
            if showsQR { list.append(d.userID) }
            cd.qrShowers = list.isEmpty ? nil : list
            engine.attSaveCompany(company, cd)
        }
        Haptics.success()
        dismiss()
    }
}

struct AttPunchPhoto: Identifiable { let id = UUID(); let image: UIImage; let title: String }

struct AttEntryEditor: View {
    let company: AttRecord
    let member: AttRecord
    let day: Date
    let existing: AttRecord?
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var hasIn = false
    @State private var hasOut = false
    @State private var inAt = Date.now
    @State private var outAt = Date.now
    @State private var status = ""
    @State private var note = ""
    @State private var reason = ""
    @State private var loaded = false
    @State private var bigPhoto: AttPunchPhoto?

    private var isOwner: Bool { company.company.ownerID == engine.me }
    private var needsApproval: Bool { !isOwner && existing != nil }

    @ViewBuilder private func punchPhoto(_ title: String, _ data: Data?, _ ref: AttachmentRef? = nil) -> some View {
        VStack(spacing: 4) {
            if data != nil || ref != nil {
                PunchPhotoImage(data: data, ref: ref) { img in
                    Button { bigPhoto = AttPunchPhoto(image: img, title: "Punch \(title.lowercased())") } label: {
                        Image(uiImage: img).resizable().scaledToFill().frame(width: 84, height: 84).clipShape(RoundedRectangle(cornerRadius: 14))
                    }.buttonStyle(.borderless)
                }.frame(width: 84, height: 84)
            } else {
                RoundedRectangle(cornerRadius: 14).fill(.gray.opacity(0.15)).frame(width: 84, height: 84)
                    .overlay { Image(systemName: "person.crop.square").foregroundStyle(.secondary) }
            }
            Text("Punch \(title.lowercased())").font(.caption2).foregroundStyle(.secondary)
        }
    }

    var body: some View {
        Form {
            Section(day.formatted(date: .complete, time: .omitted)) {
                Toggle("Punched in", isOn: $hasIn)
                if hasIn { DatePicker("In", selection: $inAt, displayedComponents: .hourAndMinute) }
                Toggle("Punched out", isOn: $hasOut).disabled(!hasIn)
                if hasOut && hasIn { DatePicker("Out", selection: $outAt, displayedComponents: .hourAndMinute) }
                Picker("Status", selection: $status) {
                    Text("Automatic (from punch-in time)").tag("")
                    ForEach(Att.statuses, id: \.self) { s in Text(Att.label(s)).tag(s) }
                }
                TextField("Note", text: $note)
            }
            if let e = existing?.entry, e.photoIn != nil || e.photoOut != nil || e.photoInRef != nil || e.photoOutRef != nil || !e.method.isEmpty {
                Section("Punch details") {
                    HStack(spacing: 16) {
                        punchPhoto("In", e.photoIn, e.photoInRef)
                        punchPhoto("Out", e.photoOut, e.photoOutRef)
                        Spacer()
                    }
                    if !e.method.isEmpty { LabeledContent("Method", value: e.method == "qr" ? "QR scan" : e.method == "photo" ? "Selfie" : e.method.capitalized) }
                    if !e.qrIn.isEmpty { LabeledContent("QR", value: Att.qrValid(e.qrIn, secret: company.company.qrSecret, at: e.inAt ?? day) ? "Valid ✓" : "⚠️ Not valid") }
                    if !e.markedBy.isEmpty { LabeledContent("Marked by", value: engine.name(of: e.markedBy)) }
                }
            }
            if needsApproval {
                Section {
                    TextField("Reason for the change", text: $reason, axis: .vertical)
                } footer: { Text("Changing an existing entry needs the owner's approval. It applies once approved.") }
            }
            if existing != nil {
                Section {
                    Button(needsApproval ? "Ask to delete this entry" : "Delete entry", role: .destructive) { save(delete: true) }
                } footer: { Text("Deleted entries stay in the archive.") }
            }
        }
        .navigationTitle(member.member.name)
        .sheet(item: $bigPhoto) { p in NavigationStack { Image(uiImage: p.image).resizable().scaledToFit().padding().navigationTitle(p.title).navigationBarTitleDisplayMode(.inline).toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { bigPhoto = nil } } } } }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button(needsApproval ? "Send for approval" : "Save") { save(delete: false) }
                    .disabled(needsApproval && reason.trimmingCharacters(in: .whitespaces).isEmpty)
            }
        }
        .onAppear {
            guard !loaded else { return }
            loaded = true
            let m = member.member, c = company.company
            inAt = Att.at(Att.dutyStart(m, c), on: day); outAt = Att.at(Att.dutyEnd(m, c), on: day)
            if let e = existing {
                status = e.status; note = e.entry.note
                if let i = e.entry.inAt { hasIn = true; inAt = i }
                if let o = e.entry.outAt { hasOut = true; outAt = o }
            }
        }
    }

    private func save(delete: Bool) {
        var d = existing?.entry ?? AttEntryData()
        d.inAt = hasIn ? Att.at(Att.minutes(inAt), on: day) : nil
        d.outAt = hasIn && hasOut ? Att.at(Att.minutes(outAt), on: day) : nil
        d.note = note
        if existing == nil { d.method = "edit" }
        engine.attSaveEntry(company: company, member: member, existing: existing, day: day, data: d, status: status, delete: delete, reason: reason)
        Haptics.success()
        dismiss()
    }
}

/// Owner/admin marks someone now (or picks a status) without the kiosk.
struct AttMarkSheet: View {
    let company: AttRecord
    let data: AttData
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var done: [String: String] = [:]

    var body: some View {
        List {
            Section {
                ForEach(data.active.filter { $0.member.canPunch }) { m in
                    let e = data.entry(m, .now)
                    HStack {
                        AttMemberRow(member: m, name: data.name(m, engine), status: data.status(m, .now), entry: e)
                        if e?.entry.outAt == nil {
                            Button(done[m.id] ?? (e?.entry.inAt == nil ? "In" : "Out")) {
                                let r = engine.attPunch(m, company: company, method: "manual")
                                done[m.id] = r == "in" ? "✓ In" : r == "out" ? "✓ Out" : r == "soon" ? "Wait 1 min" : "✓"
                                Haptics.success()
                            }
                            .buttonStyle(.glassProminent).controlSize(.small)
                        }
                    }
                }
            } footer: { Text("Marks the current time. To set another time or status, open the member and tap the day.") }
        }
        .navigationTitle("Mark attendance")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
    }
}


/// Going out during work hours: the employee asks; the owner approves or rejects (sent as an Approval in their chat).
struct AttVisitRequest: View {
    let company: AttRecord
    let member: AttRecord
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var place = ""
    @State private var purpose = ""
    @State private var from = Date.now
    @State private var to = Date.now.addingTimeInterval(7200)
    @State private var error: String?

    var body: some View {
        Form {
            Section {
                TextField("Where (client, site, office…)", text: $place)
                TextField("Purpose", text: $purpose, axis: .vertical)
                DatePicker("Leave at", selection: $from)
                DatePicker("Back by", selection: $to, in: from...)
            } footer: { Text("Goes to the owner and admins of \(company.company.name) for approval. You'll get a notification with the answer.") }
            if let error { Text(error).foregroundStyle(.red) }
        }
        .navigationTitle("Request a visit")
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) { Button("Send") { send() }.disabled(place.trimmingCharacters(in: .whitespaces).isEmpty) }
        }
    }

    // Sent through the company (like leave) so the owner and every admin get it, on iPhone and Android,
    // and it shows in Approvals. Before, it went only to the owner's direct chat and was easy to miss.
    private func send() {
        var d = AttVisitData()
        d.place = place.trimmingCharacters(in: .whitespaces)
        d.purpose = purpose.trimmingCharacters(in: .whitespacesAndNewlines)
        d.from = from; d.to = max(to, from)
        engine.attSaveVisit(company: company, member: member, existing: nil, d, status: "pending")
        Haptics.big()
        dismiss()
    }
}


/// Owner: archived companies — data kept and readable; restore puts them back in the list.
struct AttArchivedCompanies: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<AttRecord> { $0.kind == "company" && !$0.deleted }) private var all: [AttRecord]
    var body: some View {
        let list = all.filter { $0.company.archived == true && $0.company.ownerID == engine.me }
        List {
            if list.isEmpty { Text("No archived companies.").foregroundStyle(.secondary) }
            ForEach(list) { c in
                HStack {
                    Text(c.company.name)
                    Spacer()
                    Button("Restore") { engine.attArchive(c, false); Haptics.success() }.buttonStyle(.bordered)
                }
            }
        }
        .navigationTitle("Archived companies")
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
    }
}


/// Old data for a new admin or employee (16 Dec 2026, pipeline A73): the owner or an admin ticks what to hand on.
/// It travels as copies the other phone accepts because it comes from an owner / admin of their company or group.
struct OldDataSheet: View {
    let company: AttRecord
    let userID: String
    var done: (String) -> Void
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var attendance = true
    @State private var stock = true
    @State private var groups: Set<String> = []

    private var isAdmin: Bool { company.company.isStaff(userID) }
    /// Groups we are both in where I am the owner or an admin.
    private var shared: [Conversation] {
        ((try? engine.context.fetch(FetchDescriptor<Conversation>())) ?? []).filter {
            $0.isGroup && !$0.left && $0.isMember(userID) && ($0.role(of: engine.me) == .owner || $0.role(of: engine.me) == .admin)
        }.sorted { $0.title < $1.title }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle("Attendance (their days, leaves, holidays)", isOn: $attendance)
                    Toggle(isAdmin ? "Company: finance, stock and procurement" : "Stock and procurement of their stores", isOn: $stock)
                } footer: {
                    Text(isAdmin ? "They are an admin, so they get the whole company." : "Only what belongs to their own work: never other people's salary, HR or private records.")
                }
                if !shared.isEmpty {
                    Section {
                        ForEach(shared) { c in
                            Toggle(c.title, isOn: Binding(get: { groups.contains(c.id) }, set: { if $0 { groups.insert(c.id) } else { groups.remove(c.id) } }))
                        }
                    } header: { Text("Past messages and tasks of groups") }
                }
                Section {
                    Button {
                        var n = 0
                        if attendance { n += engine.attRestore(for: userID, quiet: true) }
                        if stock { n += engine.webSendCompanyData(to: userID, share: true) }
                        if !groups.isEmpty { let r = engine.resendShared(to: userID, only: groups, share: true); n += r.messages + r.records }
                        Task { await engine.sync() }
                        Haptics.success()
                        dismiss()
                        done(n > 0 ? "Sent \(n) items. They arrive when their phone syncs." : "Nothing to send — add them as a contact first.")
                    } label: { Label("Send", systemImage: "paperplane.fill").frame(maxWidth: .infinity) }
                    .buttonStyle(.glassProminent)
                    .disabled(!attendance && !stock && groups.isEmpty)
                }
            }
            .navigationTitle("Send old data")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
    }
}


/// Someone resigns or moves (16 Dec 2026, pipeline A73): their open tasks go to the person who takes over, and that
/// person gets the past messages and tasks of those groups. Their own records keep their history and author.
struct HandOverSheet: View {
    let company: AttRecord
    let leaver: String
    var done: (String) -> Void
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var to = ""

    /// Open tasks of the leaver that I may move: in groups where I am the owner or an admin, or tasks I created.
    private var tasks: [TaskItem] {
        let me = engine.me
        let all = (try? engine.context.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted }))) ?? []
        return all.filter { t in
            guard !t.isDone, t.assignees.contains(leaver) else { return false }
            if t.createdBy == me { return true }
            guard let c = t.convID, let conv = engine.conversation(c) else { return false }
            let r = conv.role(of: me); return r == .owner || r == .admin
        }
    }
    private var people: [AttRecord] {
        engine.attAllFor(company: company.id).filter { $0.kind == "member" && !$0.deleted && $0.member.isUser && $0.member.userID != leaver }
    }

    var body: some View {
        let list = tasks
        NavigationStack {
            Form {
                Section {
                    Picker("Who takes over", selection: $to) {
                        Text("Choose").tag("")
                        ForEach(people) { p in Text(p.member.userID == engine.me ? "\(engine.myName) (you)" : engine.name(of: p.member.userID)).tag(p.member.userID) }
                    }
                } footer: { Text("\(list.count) open task\(list.count == 1 ? "" : "s") move to them, with their history. They also get the past messages and tasks of those groups.") }
                if !list.isEmpty {
                    Section("Open tasks") { ForEach(list.prefix(30)) { t in Text(t.title).lineLimit(1) } }
                }
                Section {
                    Button {
                        let name = engine.name(of: to), from = engine.name(of: leaver)
                        var convs = Set<String>()
                        for t in list {
                            if let c = t.convID { convs.insert(c) }
                            engine.updateTask(t, fields: ["assignees"], change: "handed over from \(from) to \(name)", loud: true) { task in
                                var a = task.assignees.filter { $0 != leaver }
                                if !a.contains(to) { a.append(to) }
                                task.assignees = a
                            }
                        }
                        if to != engine.me, !convs.isEmpty { engine.resendShared(to: to, only: convs, share: true) }
                        Task { await engine.sync() }
                        Haptics.big()
                        dismiss()
                        done("\(list.count) task\(list.count == 1 ? "" : "s") handed over to \(name).")
                    } label: { Label("Hand over", systemImage: "arrow.left.arrow.right").frame(maxWidth: .infinity) }
                    .buttonStyle(.glassProminent)
                    .disabled(to.isEmpty || list.isEmpty)
                }
            }
            .navigationTitle("Hand over work")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
    }
}
