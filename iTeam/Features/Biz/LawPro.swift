import SwiftUI
import SwiftData

// Law Pro: the parts of the Legal module that appear only when the switch on the Legal home is on.
// Cause list & diary, the matter sheet, the case team and the Pro switch itself. Deadlines and orders are ordinary
// record kinds (see BizSpecs.legalPro).

/// The switch at the top of the Legal home.
struct LawProSwitch: View {
    @AppStorage(LawPro.key) private var on = false
    var body: some View {
        Section {
            Toggle(isOn: $on) {
                Label { Text("Law Pro").fontWeight(.semibold) } icon: { Image(systemName: "building.columns.fill") }
            }
            if on {
                NavigationLink { LawDiaryView() } label: { Label("Cause list & diary", systemImage: "calendar.day.timeline.left") }
            }
        } footer: {
            Text(on ? "On: full matter sheet, deadlines & limitation, orders, cause list, case team, companies and analysis."
                    : "Turn on for the full matter sheet (case no., CNR, bench, parties, sections), deadlines & limitation, orders, the daily cause list, a team on each case and analysis graphs.")
        }
    }
}

/// One line of the diary: a hearing or a deadline with its matter.
struct LawDiaryLine: Identifiable {
    let id: String
    let matterID: String
    let day: Date
    let isDeadline: Bool
    let matter: String
    let court: String
    let caseNo: String
    let purpose: String
    let advocate: String
    let team: Bool
}

@MainActor
enum LawRead {
    /// Court of a matter: the Pro field, else the part of "Court & case no." before the first comma.
    static func court(_ m: BizRecord) -> String {
        let c = m.extra["Court / bench"] ?? ""
        if !c.isEmpty { return c }
        return m.subtitle.split(separator: ",").first.map { $0.trimmingCharacters(in: .whitespaces) } ?? ""
    }

    /// What a hearing is usually listed for: quick picks under "Purpose" (free text still works for anything else).
    static let purposes = ["Arguments", "Evidence", "Cross-examination", "Filing reply", "Framing of issues", "Orders", "Judgment", "Admission", "Interim application", "Mediation", "Compliance"]

    /// Other hearings of mine on the same day, in a different matter: "Matter — Court" (the clash warning).
    static func sameDay(_ day: Date, notMatter: String, ctx: ModelContext) -> [String] {
        let all = (try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.module == "legal" && $0.kind == "hearing" && !$0.deleted }))) ?? []
        let cal = Calendar.current
        var out: [String] = []
        for h in all where h.parentID != notMatter && h.status == "Upcoming" {
            guard let d = h.date, cal.isDate(d, inSameDayAs: day) else { continue }
            let pid = h.parentID
            guard let m = try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == pid })).first, !m.deleted else { continue }
            let c = court(m)
            out.append(c.isEmpty ? m.title : "\(m.title) — \(c)")
        }
        return Array(Set(out)).sorted()
    }

    /// Every hearing that is still to come or not yet written up, and every open deadline, on matters I own or share in a team.
    static func diary(ctx: ModelContext, engine: SyncEngine, company: String?) -> [LawDiaryLine] {
        let all = (try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.module == "legal" && !$0.deleted }))) ?? []
        var matters: [String: BizRecord] = [:]
        for r in all where r.parentID.isEmpty { matters[r.id] = r }
        var out: [LawDiaryLine] = []
        for r in all where r.kind == "hearing" || r.kind == "deadline" {
            guard let m = matters[r.parentID] else { continue }
            let team = m.ownerID != engine.me
            if team, !(engine.conversation(m.convID).map { $0.isGroup && $0.isMember(engine.me) } ?? false) { continue }
            if let company, (m.extra["company"] ?? "") != company { continue }
            let deadline = r.kind == "deadline"
            if deadline ? r.status == "Done" : ["Done", "Adjourned"].contains(r.status) { continue }
            guard let day = deadline ? r.due : r.date else { continue }
            out.append(LawDiaryLine(id: r.id, matterID: m.id, day: day, isDeadline: deadline, matter: m.title, court: court(m),
                                    caseNo: m.extra["Case number"] ?? "", purpose: r.title, advocate: m.extra["Advocate in charge"] ?? "", team: team))
        }
        return out.sorted { $0.day < $1.day }
    }

    static func bucket(_ d: Date) -> Int {
        let cal = Calendar.current, today = cal.startOfDay(for: .now)
        let day = cal.startOfDay(for: d)
        let diff = cal.dateComponents([.day], from: today, to: day).day ?? 0
        if diff < 0 { return 0 }
        if diff == 0 { return 1 }
        if diff == 1 { return 2 }
        if diff <= 7 { return 3 }
        return 4
    }
    static let buckets = ["Date passed — write what happened", "Today", "Tomorrow", "This week", "Later"]

    /// The cause list as a table, one block per day, courts together.
    static func html(_ lines: [LawDiaryLine], title: String) -> String {
        func e(_ s: String) -> String { PDFMaker.esc(s) }
        var h = "<h2>\(e(title))</h2><p>\(lines.count) entries · \(Date.now.formatted(date: .long, time: .shortened))</p>"
        let cal = Calendar.current
        let days = Dictionary(grouping: lines) { cal.startOfDay(for: $0.day) }
        for day in days.keys.sorted() {
            h += "<h3>\(day.formatted(date: .complete, time: .omitted))</h3>"
            h += "<table border='1' cellpadding='5' style='border-collapse:collapse;width:100%'><tr><th>Court</th><th>Case no.</th><th>Matter</th><th>Purpose</th><th>Advocate</th><th>Outcome / next date</th></tr>"
            for l in (days[day] ?? []).sorted(by: { ($0.court, $0.matter) < ($1.court, $1.matter) }) {
                h += "<tr><td>\(e(l.court))</td><td>\(e(l.caseNo))</td><td>\(e(l.matter))</td><td>\(e((l.isDeadline ? "DEADLINE: " : "") + l.purpose))</td><td>\(e(l.advocate))</td><td style='width:22%'>&nbsp;</td></tr>"
            }
            h += "</table>"
        }
        return h
    }
}

/// Cause list & diary: what is on today, tomorrow and this week, across every matter. No database query is kept open
/// (it is read when the screen opens and when you pull down).
struct LawDiaryView: View {
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var router: Router
    @State private var lines: [LawDiaryLine] = []
    @State private var loaded = false
    @State private var range = 3            // show up to this bucket: 1 today · 2 tomorrow · 3 week · 4 all
    @State private var calendar = true      // the month calendar first (20 Dec 2026); the cause list is one tap away
    @State private var shareItems: ShareItems?

    private var shown: [LawDiaryLine] { lines.filter { LawRead.bucket($0.day) <= range } }

    var body: some View {
        List {
            Section {
                Picker("View", selection: $calendar) { Text("Calendar").tag(true); Text("Cause list").tag(false) }
                    .pickerStyle(.segmented)
            }
            .listRowBackground(Color.clear)
            if calendar {
                Section {
                    LawCalendarView(lines: lines) { id in router.openItem = Router.OpenItem(kind: "biz", module: "legal", id: id) }
                }
                .lookRows()
            } else {
                causeList
            }
        }
        .lookScreen()
        .navigationTitle("Cause list & diary")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button { export() } label: { Image(systemName: "square.and.arrow.up") }.disabled(shown.isEmpty).accessibilityLabel("Share the cause list (PDF)")
            }
        }
        .task { load() }
        .refreshable { await engine.sync(); load() }
        .shareSheet($shareItems)
    }

    @ViewBuilder
    private var causeList: some View {
            Section {
                Picker("Show", selection: $range) {
                    Text("Today").tag(1); Text("+ Tomorrow").tag(2); Text("This week").tag(3); Text("All").tag(4)
                }
                .pickerStyle(.segmented)
            }
            .listRowBackground(Color.clear)
            if loaded && shown.isEmpty {
                Section { Text("Nothing listed. Add the next hearing date on a matter and it appears here.").foregroundStyle(.secondary) }.lookRows()
            }
            ForEach(0..<LawRead.buckets.count, id: \.self) { b in
                let part = shown.filter { LawRead.bucket($0.day) == b }
                if !part.isEmpty {
                    Section(LawRead.buckets[b]) {
                        ForEach(part) { l in
                            Button { router.openItem = Router.OpenItem(kind: "biz", module: "legal", id: l.matterID) } label: { row(l, late: b == 0) }
                                .buttonStyle(.plain)
                        }
                    }
                    .lookRows()
                }
            }
    }

    private func row(_ l: LawDiaryLine, late: Bool) -> some View {
        HStack(alignment: .top, spacing: 10) {
            VStack(spacing: 0) {
                Text(l.day.formatted(.dateTime.day())).font(.title3.bold())
                Text(l.day.formatted(.dateTime.month(.abbreviated))).font(.caption2)
            }
            .frame(width: 40)
            .foregroundStyle(late ? Color.red : Color.primary)
            VStack(alignment: .leading, spacing: 2) {
                Text(l.matter).font(.subheadline.weight(.semibold)).lineLimit(2)
                Text([l.isDeadline ? "Deadline" : "", l.purpose].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption).foregroundStyle(l.isDeadline ? Color.orange : Color.secondary)
                let foot = [l.court, l.caseNo, l.advocate, l.team ? "Team matter" : ""].filter { !$0.isEmpty }.joined(separator: " · ")
                if !foot.isEmpty { Text(foot).font(.caption2).foregroundStyle(.secondary) }
            }
            Spacer(minLength: 0)
            Image(systemName: l.isDeadline ? "alarm" : "building.columns").foregroundStyle(.secondary)
        }
        .contentShape(Rectangle())
    }

    private func load() {
        guard let ctx = engine.context else { return }
        lines = LawRead.diary(ctx: ctx, engine: engine, company: nil)
        loaded = true
    }

    private func export() {
        let title = "Cause list — " + (range == 1 ? "today" : range == 2 ? "today and tomorrow" : range == 3 ? "this week" : "all dates")
        if let url = PDFMaker.make(title: title, bodyHTML: LawRead.html(shown, title: title), fileName: "Cause list", module: "Law Pro",
                                   icon: "building.columns.fill", colors: [0x232526, 0x414345]) {
            shareItems = ShareItems(items: [url])
        }
    }
}

/// The matter sheet on a matter's page (Law Pro): only the fields that are filled.
struct LawSheetSection: View {
    let matter: BizRecord
    var body: some View {
        let filled = LawPro.sheet.compactMap { k in (matter.extra[k]).flatMap { $0.isEmpty ? nil : (k, $0) } }
        if !filled.isEmpty {
            Section("Matter sheet") {
                ForEach(filled, id: \.0) { k, v in
                    LabeledContent { Text(v).multilineTextAlignment(.trailing) } label: { Text(LocalizedStringKey(k)).foregroundStyle(.secondary) }
                        .font(.subheadline)
                }
            }
        }
    }
}

/// A team on a case (Law Pro): existing iTeam users work on the matter together in its own chat.
struct LawTeamSection: View {
    let matter: BizRecord
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var router: Router
    @State private var picking = false
    @State private var removing: MemberInfo?
    @State private var optingOut = false

    var body: some View {
        let conv = engine.conversation(matter.convID)
        let group = conv.flatMap { $0.isGroup ? $0 : nil }
        let canEdit = matter.ownerID == engine.me || (group.map { $0.ownerID == engine.me } ?? false)
        Section {
            if let group {
                Button { router.show(conversation: group.id) } label: {
                    Label("Team chat: \(group.title)", systemImage: "person.3.fill")
                }
                ForEach(group.members, id: \.id) { m in
                    HStack {
                        AvatarView(name: m.id == engine.me ? engine.myName : engine.name(of: m.id), size: 28)
                        Text(m.id == engine.me ? "You" : engine.name(of: m.id))
                        Spacer()
                        if m.id == group.ownerID { Text("Owner").font(.caption).foregroundStyle(.secondary) }
                        else if canEdit {
                            Button { removing = m } label: { Image(systemName: "minus.circle").foregroundStyle(.red) }
                                .buttonStyle(.plain).accessibilityLabel("Remove \(engine.name(of: m.id))")
                        }
                    }
                }
                if canEdit {
                    Button { picking = true } label: { Label("Add people to the team", systemImage: "person.badge.plus") }
                }
                // A member who no longer works on the case removes themselves (15 Dec 2026). The owner cannot opt out.
                if group.ownerID != engine.me, group.members.contains(where: { $0.id == engine.me }), !group.left {
                    Button(role: .destructive) { optingOut = true } label: { Label("Opt out of this case", systemImage: "rectangle.portrait.and.arrow.right") }
                }
            } else if matter.ownerID == engine.me {
                Button { picking = true } label: { Label("Add a team (iTeam users)", systemImage: "person.3.sequence.fill") }
            }
        } header: { Text("Case team") } footer: {
            if group == nil && matter.ownerID == engine.me {
                Text(matter.subjectID.isEmpty
                     ? "Pick one or more people. They get the whole matter and work on it with you."
                     : "This matter is now shared with the client’s chat. A matter lives in one chat: making a team moves it to the team chat — add the client there only if they may see everything.")
            } else if group != nil {
                Text("Everyone here sees the whole matter and can add hearings, orders, deadlines and papers. People you add later get the matter and everything in it.")
            }
        }
        .sheet(isPresented: $picking) { LawTeamPicker(matter: matter, existing: Set(group?.members.map(\.id) ?? [])) }
        .confirmationDialog("Opt out of this case?", isPresented: $optingOut, titleVisibility: .visible) {
            Button("Opt out", role: .destructive) {
                if let g = group {
                    engine.sendText("↩️ \(engine.myName) opted out of the case “\(matter.title)”.", in: g)
                    engine.leave(g); Haptics.success()
                }
            }
        } message: { Text("You stop getting anything new from this case, and the team is told. What you already have stays on this phone. The owner can add you again.") }
        .alert("Remove from the team?", isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } })) {
            Button("Remove", role: .destructive) {
                if let m = removing, let g = group { engine.removeMember(g, m.id); Haptics.success() }
                removing = nil
            }
            Button("Cancel", role: .cancel) { removing = nil }
        } message: {
            Text("\(removing.map { engine.name(of: $0.id) } ?? "They") will no longer get anything new from this matter.")
        }
    }
}

private struct LawTeamPicker: View {
    let matter: BizRecord
    var existing: Set<String> = []
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var contacts: [Contact] = []
    @State private var chosen = Set<String>()
    @State private var search = ""

    private var shown: [Contact] {
        let q = search.trimmingCharacters(in: .whitespaces)
        return q.isEmpty ? contacts : contacts.filter { engine.name(of: $0.userID).localizedCaseInsensitiveContains(q) }
    }

    var body: some View {
        NavigationStack {
            List {
                if contacts.isEmpty { Text("No iTeam contacts yet. Add people in Chats first.").foregroundStyle(.secondary) }
                Section {
                    ForEach(shown, id: \.userID) { c in
                        Button {
                            if chosen.contains(c.userID) { chosen.remove(c.userID) } else { chosen.insert(c.userID) }
                            Haptics.tap()
                        } label: {
                            HStack {
                                AvatarView(name: engine.name(of: c.userID), size: 34)
                                Text(engine.name(of: c.userID))
                                Spacer()
                                Image(systemName: chosen.contains(c.userID) ? "checkmark.circle.fill" : "circle")
                                    .foregroundStyle(chosen.contains(c.userID) ? Color.accentColor : Color.secondary)
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                } footer: { if !contacts.isEmpty { Text("Tap as many people as you need.") } }
            }
            .searchable(text: $search, prompt: "Search people")
            .navigationTitle(existing.isEmpty ? "Case team" : "Add to the team").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(chosen.isEmpty ? (existing.isEmpty ? "Make team" : "Add") : (existing.isEmpty ? "Make team (\(chosen.count))" : "Add (\(chosen.count))")) {
                        let people = contacts.filter { chosen.contains($0.userID) }
                        if existing.isEmpty { engine.shareBizWithTeam(matter, members: people) }
                        else { engine.addToBizTeam(matter, people: people) }
                        Haptics.big(); dismiss()
                    }
                    .disabled(chosen.isEmpty)
                }
            }
            .task {
                guard let ctx = engine.context else { return }
                let me = engine.me
                var seen = Set<String>()
                // One row per person (a person saved twice made rows tick together), never someone already in.
                contacts = ((try? ctx.fetch(FetchDescriptor<Contact>())) ?? [])
                    .filter { $0.userID != me && !existing.contains($0.userID) && (!$0.userID.hasPrefix("demo_") || ScreenshotMode.on) }
                    .filter { seen.insert($0.userID).inserted }
                    .sorted { engine.name(of: $0.userID) < engine.name(of: $1.userID) }
            }
        }
    }
}

extension SyncEngine {
    /// Moves a matter (and its hearings, orders, deadlines…) into a new team chat with these people.
    func shareBizWithTeam(_ parent: BizRecord, members: [Contact]) {
        guard !members.isEmpty else { return }
        let conv = createGroup(title: "⚖️ " + String(parent.title.prefix(40)), members: members, avatar: nil)
        let pid = parent.id
        let children = (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.parentID == pid && !$0.deleted }))) ?? []
        for r in [parent] + children {
            var p = BizPayload(r)
            p.at = .now
            // A matter lives in one chat: it is the team's now, no longer the single client's.
            p.subjectID = ""; r.subjectID = ""
            r.convID = conv.id
            send(.biz(p), in: conv, loud: r === parent, preview: r === parent ? "⚖️ \(myName) added you to the team for “\(parent.title)”" : nil)
        }
        save()
    }

    /// Adds people to a matter's team and sends them the matter and everything under it (people added to a chat only
    /// get what is sent after they join).
    func addToBizTeam(_ parent: BizRecord, people: [Contact]) {
        guard let conv = conversation(parent.convID), conv.isGroup, !people.isEmpty else { return }
        addMembers(conv, people)
        let pid = parent.id
        let children = (try? context?.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.parentID == pid && !$0.deleted }))) ?? []
        for r in [parent] + children {
            var p = BizPayload(r)
            p.at = .now
            send(.biz(p), in: conv, loud: r === parent, preview: r === parent ? "⚖️ \(myName) added you to the team for “\(parent.title)”" : nil)
        }
        save()
    }
}

// MARK: - Share a matter's update: what happened today (or on the last date) and the next date.

@MainActor
enum LawUpdate {
    struct Parts { var last: BizRecord?; var next: BizRecord?; var orders: [BizRecord] }

    static func parts(_ children: [BizRecord]) -> Parts {
        let live = children.filter { !$0.deleted }
        let endOfToday = Calendar.current.date(byAdding: .day, value: 1, to: Calendar.current.startOfDay(for: .now)) ?? .now
        let hearings = live.filter { $0.kind == "hearing" && $0.date != nil }
        let last = hearings.filter { $0.date! < endOfToday }.max { $0.date! < $1.date! }
        let next = hearings.filter { $0.date! >= endOfToday }.min { $0.date! < $1.date! }
        // Orders passed on the day of that hearing (or today).
        let day = last?.date ?? .now
        let orders = live.filter { $0.kind == "order" && Calendar.current.isDate($0.date ?? $0.createdAt, inSameDayAs: day) }
        return Parts(last: last, next: next, orders: orders)
    }

    private static func court(_ m: BizRecord) -> String {
        let x = m.extra
        let c = [x["Court / bench"], x["Case number"]].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
        return c.isEmpty ? m.subtitle : c
    }
    private static func day(_ d: Date) -> String {
        Calendar.current.isDateInToday(d) ? "Today (\(d.formatted(date: .abbreviated, time: .omitted)))" : d.formatted(date: .abbreviated, time: .omitted)
    }

    static func text(_ m: BizRecord, _ children: [BizRecord]) -> String {
        let p = parts(children)
        var out = ["⚖️ \(m.title)"]
        let c = court(m); if !c.isEmpty { out.append(c) }
        out.append("")
        if let h = p.last, let d = h.date {
            out.append("\(day(d)): \(h.title)" + (h.status.isEmpty ? "" : " — \(h.status)"))
            if !h.notes.isEmpty { out.append(h.notes) }
        } else {
            out.append("No hearing recorded yet.")
        }
        for o in p.orders { out.append("Order: \(o.title)" + (o.status.isEmpty ? "" : " (\(o.status))")) }
        out.append("")
        if let n = p.next, let d = n.date {
            out.append("Next date: \(d.formatted(date: .complete, time: .omitted))" + (n.title.isEmpty ? "" : " — \(n.title)"))
        } else {
            out.append("Next date: not fixed yet")
        }
        return out.joined(separator: "\n")
    }

    static func html(_ m: BizRecord, _ children: [BizRecord]) -> String {
        let p = parts(children)
        var h = "<h2>\(PDFMaker.esc(m.title))</h2>"
        let c = court(m); if !c.isEmpty { h += "<p class='muted'>\(PDFMaker.esc(c))</p>" }
        h += "<table border='1' cellpadding='6' style='border-collapse:collapse;width:100%'>"
        if let l = p.last, let d = l.date {
            h += "<tr><th style='width:30%'>\(PDFMaker.esc(day(d)))</th><td><b>\(PDFMaker.esc(l.title))</b>\(l.status.isEmpty ? "" : " — " + PDFMaker.esc(l.status))\(l.notes.isEmpty ? "" : "<br>" + PDFMaker.esc(l.notes))</td></tr>"
        } else { h += "<tr><th style='width:30%'>Last date</th><td>No hearing recorded yet.</td></tr>" }
        for o in p.orders { h += "<tr><th>Order</th><td>\(PDFMaker.esc(o.title))\(o.status.isEmpty ? "" : " (" + PDFMaker.esc(o.status) + ")")\(o.notes.isEmpty ? "" : "<br>" + PDFMaker.esc(o.notes))</td></tr>" }
        if let n = p.next, let d = n.date {
            h += "<tr><th>Next date</th><td><b>\(PDFMaker.esc(d.formatted(date: .complete, time: .omitted)))</b>\(n.title.isEmpty ? "" : " — " + PDFMaker.esc(n.title))</td></tr>"
        } else { h += "<tr><th>Next date</th><td>Not fixed yet</td></tr>" }
        return h + "</table>"
    }
}

/// On a matter: share today's update (what happened, the next date) — to an iTeam chat, outside, copy, or as a PDF.
struct LawShareSection: View {
    let matter: BizRecord
    let children: [BizRecord]
    var body: some View {
        Section {
            ShareMenu(title: "\(matter.title) — update", text: { LawUpdate.text(matter, children) }, html: { LawUpdate.html(matter, children) },
                      label: "Share today's update", module: LawPro.on ? "Law Pro" : "Legal", icon: "building.columns.fill", colors: [0x232526, 0x414345])
        } footer: {
            Text("What happened on the latest date and the next date. Send it in an iTeam chat, share it (WhatsApp, Mail…), copy it, or as a PDF.")
        }
    }
}


/// In the matter form: pick the court from the list for a country, from my own saved courts, or type it (15 Dec 2026).
struct CourtPickSection: View {
    /// The box the court goes into ("Court & case no." or, with Law Pro, "Court / bench").
    @Binding var court: String
    @AppStorage("law.myCourts") private var mineRaw = ""

    private var mine: [String] { mineRaw.split(separator: "\n").map(String.init) }
    private var typed: String { court.trimmingCharacters(in: .whitespaces) }

    var body: some View {
        Section {
            Menu {
                if !mine.isEmpty {
                    Menu("My courts") { ForEach(mine, id: \.self) { c in Button(c) { court = c } } }
                }
                ForEach(LawCourts.countries, id: \.name) { country in
                    Menu(LocalizedStringKey(country.name)) {
                        ForEach(country.groups, id: \.title) { g in
                            Menu(LocalizedStringKey(g.title)) { ForEach(g.courts, id: \.self) { c in Button(c.trimmingCharacters(in: CharacterSet(charactersIn: ", "))) { court = c } } }
                        }
                    }
                }
            } label: { Label("Pick the court", systemImage: "building.columns") }
            if !typed.isEmpty && !mine.contains(typed) {
                Button { mineRaw = (mine + [typed]).joined(separator: "\n"); Haptics.success() } label: { Label("Save “\(typed)” to My courts", systemImage: "star") }
            } else if mine.contains(typed) {
                Button(role: .destructive) { mineRaw = mine.filter { $0 != typed }.joined(separator: "\n") } label: { Label("Remove from My courts", systemImage: "star.slash") }
            }
        } footer: {
            Text("Picking fills the court box below; a court that ends with a comma waits for the place (type it after the comma). Any court can simply be typed, and saved to My courts for next time.")
        }
    }
}
