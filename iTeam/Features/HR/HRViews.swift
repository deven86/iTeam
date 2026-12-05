import SwiftUI
import SwiftData

// MARK: - HR module (owner and admins) and My portfolio (every person)
//
// One file per person per company. Items are AttRecord kind "hr" and travel like attendance:
// owner / admins → the admins' group + the person; the person → owner and admins. Nobody else receives them.

private struct HRFacts {
    let warnings: Int
    let overdue: Int
    let pending: Int
}

@MainActor private enum HRRead {
    static func done(_ req: AttRecord, in items: [AttRecord]) -> Bool {
        items.contains { $0.hr.type == "doc" && $0.hr.reqID == req.id }
    }
    static func overdue(_ req: AttRecord, in items: [AttRecord]) -> Bool {
        guard let due = req.hr.due, !done(req, in: items) else { return false }
        return due < Calendar.current.startOfDay(for: .now)
    }
    static func facts(_ items: [AttRecord]) -> HRFacts {
        let reqs = items.filter { $0.hr.type == "request" }
        return HRFacts(warnings: items.filter { HR.levels.contains($0.hr.type) && $0.status != "revoked" }.count,
                       overdue: reqs.filter { overdue($0, in: items) }.count,
                       pending: reqs.filter { !done($0, in: items) }.count)
    }
    static func name(_ m: AttRecord, _ engine: SyncEngine) -> String {
        m.member.name.isEmpty ? engine.name(of: m.member.userID) : m.member.name
    }
    static func termsOK(_ m: AttRecord, _ c: AttCompanyData) -> Bool { (m.member.termsVer ?? 0) >= (c.termsVer ?? 1) }
}

// MARK: HR home

/// One line of the HR list, worked out once (not on every redraw — reading every person's record with its photo on each
/// redraw froze the screen, build 139).
private struct HRPerson: Identifiable {
    let id: String
    let name: String
    let designation: String
    let facts: HRFacts
    let termsOK: Bool
}
private struct HRBoard {
    var companies: [(id: String, name: String, termsVer: Int)] = []
    var companyID = ""
    var companyName = ""
    var termsVer = 1
    var people: [HRPerson] = []
}

struct HRHomeView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    /// Only used to notice changes; the records themselves are read once in `rebuild`.
    @Query(filter: #Predicate<AttRecord> { $0.kind == "company" || $0.kind == "member" || $0.kind == "hr" }) private var records: [AttRecord]
    @AppStorage("activeCompanyID") private var companyID = ""
    @State private var search = ""
    @State private var board = HRBoard()
    @State private var loaded = false

    private var stamp: Int {
        var h = Hasher(); h.combine(records.count); h.combine(companyID)
        for r in records { h.combine(r.updatedAt) }
        return h.finalize()
    }

    private func rebuild() {
        let me = engine.me
        let all = records.filter { !$0.deleted }
        let comps = all.filter { $0.kind == "company" }.map { ($0, $0.company) }.filter { $0.1.isStaff(me) }.sorted { $0.1.name < $1.1.name }
        var b = HRBoard()
        b.companies = comps.map { ($0.0.id, $0.1.name, $0.1.termsVer ?? 1) }
        if let c = comps.first(where: { $0.0.id == companyID }) ?? comps.first {
            b.companyID = c.0.id; b.companyName = c.1.name; b.termsVer = c.1.termsVer ?? 1
            let byMember = Dictionary(grouping: all.filter { $0.kind == "hr" && $0.companyID == c.0.id }, by: \.memberID)
            var people: [HRPerson] = []
            for m in all where m.kind == "member" && m.companyID == c.0.id {
                let d = m.member
                guard d.isUser, d.active, d.accepted != false else { continue }
                people.append(HRPerson(id: m.id, name: d.name.isEmpty ? engine.name(of: d.userID) : d.name, designation: d.designation,
                                       facts: HRRead.facts(byMember[m.id] ?? []), termsOK: (d.termsVer ?? 0) >= b.termsVer))
            }
            b.people = people.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        }
        board = b; loaded = true
    }

    var body: some View {
        NavigationStack {
            Group {
                if !loaded { ProgressView() } else if board.companyID.isEmpty { empty } else { list }
            }
            .lookScreen()
            .navigationTitle("HR")
            .toolbar {
                if board.companies.count > 1 {
                    ToolbarItem(placement: .topBarLeading) {
                        Menu {
                            ForEach(board.companies, id: \.id) { c in Button(c.name) { companyID = c.id } }
                        } label: { Label(board.companyName, systemImage: "building.2.fill").labelStyle(.titleAndIcon).font(.subheadline.weight(.semibold)) }
                    }
                }
            }
        }
        .task(id: stamp) { rebuild() }
    }

    private var empty: some View {
        VStack(spacing: 14) {
            ContentUnavailableView("HR is for owners and admins", systemImage: "person.2.badge.gearshape",
                                   description: Text("Create a company in Attendance, or ask the owner to make you an admin. Your own file is in My portfolio."))
            NavigationLink { PortfolioView() } label: { Label("Open my portfolio", systemImage: "person.text.rectangle") }.buttonStyle(.glassProminent)
        }
        .padding()
    }

    private func tile(_ value: String, _ label: String, _ color: Color) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.title2.bold()).foregroundStyle(color)
            Text(label).font(.caption2).foregroundStyle(.secondary).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity).padding(.vertical, 10).lookCard(cornerRadius: 14, padding: 4)
    }

    private var list: some View {
        let people = board.people
        let notAccepted = people.filter { !$0.termsOK }.count
        let shown = search.isEmpty ? people : people.filter { $0.name.localizedCaseInsensitiveContains(search) }
        return List {
            Section {
                HStack(spacing: 8) {
                    tile("\(people.count)", "People", look.accent)
                    tile("\(people.reduce(0) { $0 + $1.facts.warnings })", "Warnings in force", .orange)
                    tile("\(people.reduce(0) { $0 + $1.facts.overdue })", "Overdue documents", .red)
                }
                .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            }
            if notAccepted > 0 {
                Section { Label("\(notAccepted) \(notAccepted == 1 ? "person has" : "people have") not accepted the current terms yet", systemImage: "doc.badge.clock").foregroundStyle(.orange) }.lookRows()
            }
            Section("People in \(board.companyName)") {
                if people.isEmpty { Text("No iTeam users in this company yet. Add people in Attendance → People.").foregroundStyle(.secondary) }
                ForEach(shown) { p in
                    NavigationLink { HREmployeeView(companyID: board.companyID, memberID: p.id, staff: true) } label: { row(p) }
                }
            }
            .lookRows()
            Section {
                NavigationLink { HRTermsEditor(companyID: board.companyID) } label: { Label("Company terms (version \(board.termsVer))", systemImage: "doc.plaintext") }
                NavigationLink { PortfolioView() } label: { Label("My portfolio", systemImage: "person.text.rectangle") }
            }
            .lookRows()
            Section {} footer: {
                Text("Only the owner and admins of \(board.companyName) see this. To make someone HR, make them an admin in Attendance → People and give them the role “HR officer”.")
            }
        }
        .searchable(text: $search, prompt: "Search people")
        .refreshable { await engine.sync() }
    }

    private func row(_ p: HRPerson) -> some View {
        let f = p.facts
        return HStack(spacing: 10) {
            AvatarView(name: p.name, imageData: nil, size: 40)
            VStack(alignment: .leading, spacing: 3) {
                Text(p.name).font(.headline)
                if !p.designation.isEmpty { Text(p.designation).font(.caption).foregroundStyle(.secondary) }
                HStack(spacing: 8) {
                    if f.warnings > 0 { Label("\(f.warnings)", systemImage: "exclamationmark.triangle.fill").foregroundStyle(.orange) }
                    if f.overdue > 0 { Label("\(f.overdue) overdue", systemImage: "tray.and.arrow.up.fill").foregroundStyle(.red) }
                    else if f.pending > 0 { Label("\(f.pending) requested", systemImage: "tray.and.arrow.up").foregroundStyle(.secondary) }
                    if !p.termsOK { Label("Terms pending", systemImage: "doc.badge.clock").foregroundStyle(.orange) }
                }
                .font(.caption2.weight(.semibold))
            }
        }
    }
}

// MARK: One person's file (HR view, and the person's own view of it)

@MainActor enum HRProbe { static var n = 0 }

struct HREmployeeView: View {
    let companyID: String
    let memberID: String
    let staff: Bool
    @EnvironmentObject var engine: SyncEngine
    @Query private var items: [AttRecord]
    @State private var work: HRWork?
    @State private var issuing: String?
    @State private var addingDoc: String?
    @State private var fileError: String?

    init(companyID: String, memberID: String, staff: Bool) {
        self.companyID = companyID; self.memberID = memberID; self.staff = staff
        _items = Query(filter: #Predicate<AttRecord> { $0.kind == "hr" && $0.memberID == memberID && !$0.deleted }, sort: \AttRecord.createdAt, order: .reverse)
    }

    private var company: AttRecord? { engine.attRecord(companyID) }
    private var member: AttRecord? { engine.attRecord(memberID) }
    private func of(_ types: [String]) -> [AttRecord] { items.filter { types.contains($0.hr.type) } }
    private func stamp(_ d: Date) -> String { d.formatted(date: .abbreviated, time: .omitted) }

    var body: some View {
        let _ = probeTick("HREmployeeView.body")
        let _ = { () -> Void in
            // Simulator check run only: what is waiting to be saved while this screen redraws, and does saving stop it?
            guard Probe.on else { return }
            HRProbe.n += 1
            if [1, 2, 3, 200, 400].contains(HRProbe.n) { probeStoreState("file redraw \(HRProbe.n)") }
            if HRProbe.n == 600 { probeStoreState("file redraw 600", trySave: true) }
            if [601, 602, 900].contains(HRProbe.n) { probeStoreState("file redraw \(HRProbe.n)") }
        }()
        Group {
            if let c = company, let m = member { content(c, m) } else { ContentUnavailableView("Not available", systemImage: "person.slash") }
        }
        .lookScreen()
        .navigationTitle(member.map { HRRead.name($0, engine) } ?? "File").navigationBarTitleDisplayMode(.inline)
        .sheet(item: Binding(get: { issuing.map(HRSheetID.init) }, set: { probeTick("hr.issuing.set"); issuing = $0?.id })) { s in
            if let c = company, let m = member { HRIssueView(company: c, member: m, type: s.id, count: of(HR.levels).filter { $0.status != "revoked" }.count) }
        }
        .sheet(item: Binding(get: { addingDoc.map(HRSheetID.init) }, set: { probeTick("hr.addingDoc.set"); addingDoc = $0?.id })) { s in
            if let c = company, let m = member { HRDocAddView(company: c, member: m, staff: staff, reqID: s.id == "-" ? "" : s.id, reqTitle: items.first { $0.id == s.id }?.hr.title ?? "") }
        }
        .alert(fileError ?? "", isPresented: Binding(get: { fileError != nil }, set: { probeTick("hr.fileError.set"); if !$0 { fileError = nil } })) { Button("OK") {} }
    }

    private func content(_ c: AttRecord, _ m: AttRecord) -> some View {
        List {
            header(c, m)
            if staff { work(c, m) }
            discipline(c, m)
            suggestions(c, m)
            requests(c, m)
            documents(c, m)
            if staff, let h = items.first(where: { $0.hr.type == "history" }), !h.hr.notes.isEmpty {
                Section("Warnings from other companies") {
                    ForEach(h.hr.notes.split(separator: "\n").map(String.init), id: \.self) { Text($0).font(.caption) }
                } .lookRows()
            }
        }
        .refreshable { await engine.sync() }
    }

    private func header(_ c: AttRecord, _ m: AttRecord) -> some View {
        Section {
            HStack(spacing: 12) {
                AvatarView(name: HRRead.name(m, engine), imageData: m.member.photo, size: 54)
                VStack(alignment: .leading, spacing: 2) {
                    Text(HRRead.name(m, engine)).font(.title3.bold())
                    Text([m.member.designation, m.member.department, c.company.name].filter { !$0.isEmpty }.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
                }
            }
            if HRRead.termsOK(m, c.company), let at = m.member.termsAt {
                Label("Terms accepted on \(stamp(at))", systemImage: "checkmark.seal.fill").font(.caption).foregroundStyle(.green)
            } else {
                Label("Has not accepted the current terms (version \(c.company.termsVer ?? 1))", systemImage: "doc.badge.clock").font(.caption).foregroundStyle(.orange)
            }
        }
        .lookRows()
    }

    /// What this person is doing in the company right now — read from the other modules, once (not on every redraw).
    private func loadWork(_ c: AttRecord, _ m: AttRecord) {
        let uid = m.member.userID, cid = c.id, mid = m.id
        let month = Att.monthDays(.now)
        let key = Att.key(month.first ?? .now).prefix(7)
        let entries = engine.attAll("entry", company: cid).filter { $0.memberID == mid && $0.day.hasPrefix(key) }
        let leaves = engine.attAll("leave", company: cid).filter { $0.memberID == mid }
        let sum = Att.summary(member: m, company: c.company, days: month, entries: entries, leaves: leaves, holidays: engine.attAll("holiday", company: cid))
        guard let ctx = engine.context else { return }
        let reqs = ((try? ctx.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.kind == "req" && !$0.deleted && $0.companyID == cid }))) ?? [])
        let tasks = ((try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted }))) ?? []).filter { $0.assignees.contains(uid) && $0.status != .done }
        work = HRWork(attendance: "\(sum.present) present · \(sum.n("late")) late · \(sum.n("absent")) absent · \(sum.n("leave") + sum.n("unpaid")) leave",
                      points: engine.stockPoints(reqs).first { $0.id == uid }?.points ?? 0,
                      raised: reqs.filter { $0.f("a_r") == uid }.count,
                      tasks: tasks.prefix(12).map { ($0.id, $0.title, $0.status.title) }, taskCount: tasks.count)
    }

    @ViewBuilder private func work(_ c: AttRecord, _ m: AttRecord) -> some View {
        Section("Work in \(c.company.name)") {
            if let w = work {
                LabeledContent("Attendance this month", value: w.attendance)
                LabeledContent("Badge points", value: "\(w.points)")
                LabeledContent("Requirements raised", value: "\(w.raised)")
                DisclosureGroup("Tasks working on (\(w.taskCount))") {
                    if w.tasks.isEmpty { Text("No open tasks in the chats you share.").font(.caption).foregroundStyle(.secondary) }
                    ForEach(w.tasks, id: \.0) { t in
                        NavigationLink { TaskDetailView(taskID: t.0) } label: {
                            VStack(alignment: .leading) { Text(t.1); Text(t.2).font(.caption2).foregroundStyle(.secondary) }
                        }
                    }
                }
            } else { ProgressView() }
        }
        .lookRows()
        .task { if work == nil { loadWork(c, m) } }
    }

    private func itemRow(_ r: AttRecord, color: Color) -> some View {
        let h = r.hr
        return VStack(alignment: .leading, spacing: 3) {
            HStack {
                Label(HR.label(h.type), systemImage: HR.icon(h.type)).font(.caption.bold()).foregroundStyle(r.status == "revoked" ? .secondary : color)
                if r.status == "revoked" { Text("REVOKED").font(.caption2.bold()).foregroundStyle(.secondary) }
                Spacer()
                Text(stamp(r.createdAt)).font(.caption2).foregroundStyle(.secondary)
            }
            Text(h.title).font(.subheadline.weight(.semibold)).strikethrough(r.status == "revoked")
            if !h.notes.isEmpty { Text(h.notes).font(.caption).foregroundStyle(.secondary) }
            Text("By \(h.byName.isEmpty ? engine.name(of: r.by) : h.byName)").font(.caption2).foregroundStyle(.secondary)
            ForEach(h.files) { f in Button { open(f) } label: { Label(f.name, systemImage: f.kind == "image" ? "photo" : "doc").font(.caption) } }
        }
    }

    private func staffSwipe(_ r: AttRecord, _ c: AttRecord, _ m: AttRecord, revoke: Bool) -> some View {
        Group {
            if staff {
                Button(role: .destructive) { engine.hrSave(company: c, member: m, existing: r, r.hr, status: r.status, deleted: true) } label: { Label("Delete", systemImage: "trash") }
                if revoke && r.status != "revoked" {
                    Button {
                        var d = r.hr; d.revokedBy = engine.myName
                        engine.hrSave(company: c, member: m, existing: r, d, status: "revoked")
                    } label: { Label("Revoke", systemImage: "arrow.uturn.backward") }.tint(.orange)
                }
            }
        }
    }

    private func discipline(_ c: AttRecord, _ m: AttRecord) -> some View {
        let list = of(HR.levels)
        let live = list.filter { $0.status != "revoked" }
        let next = live.contains { $0.hr.type == "memo" } ? "disciplinary" : (live.contains { $0.hr.type == "warning" } ? "memo" : "warning")
        return Section {
            if list.isEmpty { Text(staff ? "Nothing on record." : "No warnings. Keep it up.").foregroundStyle(.secondary) }
            ForEach(list) { r in
                itemRow(r, color: r.hr.type == "warning" ? .orange : .red).swipeActions { staffSwipe(r, c, m, revoke: true) }
            }
            if staff {
                Button { issuing = next } label: { Label("Issue a \(HR.label(next).lowercased())", systemImage: HR.icon(next)) }
                if next != "warning" { Button("Issue a warning instead") { issuing = "warning" }.font(.caption) }
            }
        } header: { Text("Warnings, memos & action") } footer: {
            Text(staff ? "The ladder: warning → memo → disciplinary action. The person sees each one. Swipe to revoke (it stays on record as revoked) or delete."
                       : "Issued by the owner or HR of this company. Only they can revoke or delete one.")
        }
        .lookRows()
    }

    private func suggestions(_ c: AttRecord, _ m: AttRecord) -> some View {
        Section("Suggestions from HR") {
            ForEach(of(["suggestion"])) { r in itemRow(r, color: .blue).swipeActions { staffSwipe(r, c, m, revoke: false) } }
            if of(["suggestion"]).isEmpty && !staff { Text("None.").foregroundStyle(.secondary) }
            if staff { Button { issuing = "suggestion" } label: { Label("Suggest a change", systemImage: "lightbulb") } }
        }
        .lookRows()
    }

    private func requests(_ c: AttRecord, _ m: AttRecord) -> some View {
        Section {
            ForEach(of(["request"])) { r in
                let done = HRRead.done(r, in: items), late = HRRead.overdue(r, in: items)
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text(r.hr.title).font(.subheadline.weight(.semibold))
                        Spacer()
                        Text(done ? "Uploaded" : late ? "OVERDUE" : (r.hr.due.map { "Due \(stamp($0))" } ?? "Requested"))
                            .font(.caption.bold()).foregroundStyle(done ? .green : late ? .red : .secondary)
                    }
                    if !r.hr.notes.isEmpty { Text(r.hr.notes).font(.caption).foregroundStyle(.secondary) }
                    if !done {
                        HStack {
                            if staff {
                                Button("Send reminder") {
                                    var d = r.hr; d.notes = (d.notes.isEmpty ? "" : d.notes + "\n") + "Reminder sent \(stamp(.now))"
                                    engine.hrSave(company: c, member: m, existing: r, d, status: r.status)
                                    if let ct = engine.contact(m.member.userID) {
                                        engine.sendText("📥 Reminder from HR (\(c.company.name)): please upload “\(r.hr.title)”" + (r.hr.due.map { " — it was due \(stamp($0))." } ?? "."), in: engine.directConversation(with: ct))
                                    }
                                    Haptics.success()
                                }
                                if late { Button("Issue warning") { issuing = "warning" }.tint(.red) }
                            } else {
                                Button("Upload now") { addingDoc = r.id }.buttonStyle(.borderedProminent)
                            }
                        }
                        .font(.caption.weight(.semibold)).buttonStyle(.bordered).controlSize(.small)
                    }
                }
                .listRowBackground(late ? Color.red.opacity(0.12) : nil)
                .swipeActions { staffSwipe(r, c, m, revoke: false) }
            }
            if staff { Button { issuing = "request" } label: { Label("Ask for a document", systemImage: "tray.and.arrow.up") } }
            else if of(["request"]).isEmpty { Text("Nothing requested.").foregroundStyle(.secondary) }
        } header: { Text("Documents HR asked for") }
        .lookRows()
    }

    private func documents(_ c: AttRecord, _ m: AttRecord) -> some View {
        let docs = of(["doc"])
        return Section {
            ForEach(HR.docCats.filter { cat in docs.contains { $0.hr.category == cat } }, id: \.self) { cat in
                DisclosureGroup("\(cat) (\(docs.filter { $0.hr.category == cat }.count))") {
                    ForEach(docs.filter { $0.hr.category == cat }) { r in
                        itemRow(r, color: .teal)
                            .swipeActions {
                                if staff || r.by == engine.me {
                                    Button(role: .destructive) { engine.hrSave(company: c, member: m, existing: r, r.hr, status: r.status, deleted: true) } label: { Label("Delete", systemImage: "trash") }
                                }
                            }
                    }
                }
            }
            if docs.isEmpty { Text("No documents yet.").foregroundStyle(.secondary) }
            Button { addingDoc = "-" } label: { Label(staff ? "Add a document for company records" : "Add a certificate, biodata or report", systemImage: "plus") }
        } header: { Text("Certificates, biodata & reports") } footer: {
            VStack(alignment: .leading, spacing: 6) {
                Text("Visible to the owner and HR of this company and to the person only.")
                FileKeepNote()
            }
        }
        .lookRows()
    }

    private func open(_ f: AttachmentRef) {
        Task { @MainActor in
            do { Presenter.preview(try await Attachments.load(f)) } catch { fileError = "Couldn't open the file. It may have expired (files are kept 45 days)." }
        }
    }
}

private struct HRSheetID: Identifiable { let id: String }
private struct HRWork { let attendance: String; let points: Int; let raised: Int; let tasks: [(String, String, String)]; let taskCount: Int }

// MARK: Issue a warning / memo / disciplinary action / suggestion / document request

struct HRIssueView: View {
    let company: AttRecord
    let member: AttRecord
    let type: String
    let count: Int
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var notes = ""
    @State private var hasDue = true
    @State private var due = Calendar.current.date(byAdding: .day, value: 7, to: .now) ?? .now

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField(type == "request" ? "Which document? (e.g. Health certificate)" : type == "suggestion" ? "What should change?" : "Reason", text: $title, axis: .vertical)
                    TextField("Details (optional)", text: $notes, axis: .vertical).lineLimit(3...8)
                } footer: {
                    Text(footer)
                }
                if type == "request" {
                    Section { Toggle("Time limit", isOn: $hasDue); if hasDue { DatePicker("Upload by", selection: $due, in: Date.now..., displayedComponents: .date) } }
                }
            }
            .navigationTitle(HR.label(type)).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(type == "request" ? "Send" : "Issue") { save() }.disabled(title.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
        }
    }

    private var footer: String {
        switch type {
        case "warning": "The person is told at once and it is noted in their portfolio. Warnings in force now: \(count)."
        case "memo": "A memo is the step after a warning that was not listened to."
        case "disciplinary": "This also files a grievance for the company's grievance officer to take disciplinary action."
        case "request": "After the date it turns red here and you can send a reminder or issue a warning."
        default: "A friendly suggestion — it is not a warning."
        }
    }

    private func save() {
        var d = AttHRData()
        d.type = type; d.title = title.trimmingCharacters(in: .whitespacesAndNewlines); d.notes = notes.trimmingCharacters(in: .whitespacesAndNewlines)
        if type == "request", hasDue { d.due = due }
        engine.hrSave(company: company, member: member, d)
        if type == "disciplinary" {
            let name = member.member.name.isEmpty ? engine.name(of: member.member.userID) : member.member.name
            engine.voiceFile(company: company, type: "grievance", text: "Disciplinary action requested against \(name): \(d.title)" + (d.notes.isEmpty ? "" : "\n\(d.notes)"),
                             about: name, rating: nil, name: engine.myName + " (HR)", userID: engine.me, via: "hr")
        }
        Haptics.big()
        dismiss()
    }
}

// MARK: Add a document (the person, or HR for company records)

struct HRDocAddView: View {
    let company: AttRecord
    let member: AttRecord
    let staff: Bool
    var reqID = ""
    var reqTitle = ""
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var notes = ""
    @State private var category = HR.docCats[0]
    @State private var files: [AttachmentRef] = []
    @State private var uploads: [String: String] = [:]
    @State private var fileError: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Title (e.g. B.Com certificate)", text: $title)
                    Picker("Folder", selection: $category) { ForEach(HR.docCats, id: \.self) { Text($0) } }
                    TextField("Notes (optional)", text: $notes, axis: .vertical)
                }
                Section {
                    ForEach(files) { f in Label(f.name, systemImage: f.kind == "image" ? "photo" : "doc") }
                        .onDelete { files.remove(atOffsets: $0) }
                    Button("Add document or photo", systemImage: "paperclip") {
                        Presenter.file(types: [.pdf, .image, .data]) { url in
                            do { let p = try Attachments.prepareFile(url); files.append(p.ref); uploads[p.upload.0] = p.upload.1 }
                            catch { fileError = "Couldn't attach that file." }
                        }
                    }
                    if Presenter.hasCamera {
                        Button("Take a photo", systemImage: "camera") {
                            Presenter.camera { img in
                                if let data = img.jpegData(compressionQuality: 0.9), let p = try? Attachments.prepareImage(data) { files.append(p.ref); uploads[p.upload.0] = p.upload.1 }
                            }
                        }
                    }
                } header: { Text("File") } footer: { FileKeepNote(text: "HR: open each document on your phone within \(FileKeep.days) days so it stays with you. A new HR admin can't open files older than \(FileKeep.days) days — ask the person to upload again.") }
            }
            .navigationTitle(reqID.isEmpty ? "Add document" : "Upload").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        var d = AttHRData()
                        d.type = "doc"; d.title = title.trimmingCharacters(in: .whitespacesAndNewlines); d.notes = notes; d.category = category
                        d.files = files; d.reqID = reqID
                        engine.hrSave(company: company, member: member, d, uploads: uploads)
                        Haptics.success(); dismiss()
                    }
                    .disabled(title.trimmingCharacters(in: .whitespaces).isEmpty || (!reqID.isEmpty && files.isEmpty))
                }
            }
            .alert(fileError ?? "", isPresented: Binding(get: { fileError != nil }, set: { if !$0 { fileError = nil } })) { Button("OK") {} }
            .onAppear {
                if !reqTitle.isEmpty && title.isEmpty { title = reqTitle; if reqTitle.localizedCaseInsensitiveContains("health") { category = "Health reports" } }
                if staff && reqID.isEmpty { category = "Company records" }
            }
        }
    }
}

// MARK: Company terms (owner and admins write; everyone in the company accepts)

struct HRTermsEditor: View {
    let companyID: String
    @EnvironmentObject var engine: SyncEngine
    @State private var text = ""
    @State private var loaded = false

    var body: some View {
        Form {
            Section("Standard terms (always included)") {
                ForEach(HR.standardTerms, id: \.self) { Label($0, systemImage: "checkmark.circle").font(.caption) }
            }
            Section {
                TextField("Your company's own rules (optional)", text: $text, axis: .vertical).lineLimit(4...16)
            } header: { Text("Your company's terms") } footer: {
                Text("Publishing a new version asks every person to accept again. Version now: \(engine.attRecord(companyID)?.company.termsVer ?? 1).")
            }
            Section {
                Button("Publish as a new version") {
                    guard let c = engine.attRecord(companyID) else { return }
                    var d = c.company
                    d.terms = text.trimmingCharacters(in: .whitespacesAndNewlines); d.termsVer = (d.termsVer ?? 1) + 1
                    engine.attSaveCompany(c, d); Haptics.success()
                }
                .disabled(engine.attRecord(companyID)?.company.ownerID != engine.me)
            } footer: { Text("Only the owner can publish terms.") }
        }
        .navigationTitle("Company terms").navigationBarTitleDisplayMode(.inline)
        .onAppear { if !loaded { loaded = true; text = engine.attRecord(companyID)?.company.terms ?? "" } }
    }
}

// MARK: My portfolio (every person): my companies, the terms to accept, and my file in each

struct PortfolioView: View {
    @EnvironmentObject var engine: SyncEngine
    /// Only used to notice changes; my own records are read once in `load`.
    @Query(filter: #Predicate<AttRecord> { $0.kind == "member" || $0.kind == "hr" || $0.kind == "company" }) private var records: [AttRecord]
    @State private var reading: String?
    @State private var cards: [Card] = []
    @State private var loaded = false

    struct Card: Identifiable { let id: String; let companyID: String; let company: String; let termsVer: Int; let ok: Bool; let warnings: Int; let pending: Int; let overdue: Int }

    private var stamp: Int {
        var h = Hasher(); h.combine(records.count)
        for r in records { h.combine(r.updatedAt) }
        return h.finalize()
    }

    private func load() {
        let me = engine.me
        let all = records.filter { !$0.deleted }
        let hr = Dictionary(grouping: all.filter { $0.kind == "hr" }, by: \.memberID)
        var out: [Card] = []
        for m in all where m.kind == "member" {
            let d = m.member
            guard d.userID == me, d.accepted != false, let c = all.first(where: { $0.kind == "company" && $0.id == m.companyID }) else { continue }
            let cd = c.company, f = HRRead.facts(hr[m.id] ?? [])
            out.append(Card(id: m.id, companyID: c.id, company: cd.name, termsVer: cd.termsVer ?? 1, ok: (d.termsVer ?? 0) >= (cd.termsVer ?? 1),
                            warnings: f.warnings, pending: f.pending, overdue: f.overdue))
        }
        cards = out.sorted { $0.company < $1.company }; loaded = true
    }

    var body: some View {
        List {
            if loaded && cards.isEmpty {
                ContentUnavailableView("No company yet", systemImage: "person.text.rectangle", description: Text("When a company adds you, its terms and your file appear here."))
            }
            ForEach(cards) { card($0) }
            Section {} footer: {
                Text("Your portfolio is yours. Each company sees only the part for that company. Warnings that are not revoked are summarised for HR of a company you join later — that is part of the terms you accept.")
            }
        }
        .lookScreen()
        .navigationTitle("My portfolio").navigationBarTitleDisplayMode(.inline)
        .task(id: stamp) { load() }
        .task { engine.hrShareHistory() }
        .sheet(item: Binding(get: { reading.map(HRSheetID.init) }, set: { reading = $0?.id })) { s in
            if let k = cards.first(where: { $0.companyID == s.id }), let c = engine.attRecord(k.companyID), let m = engine.attRecord(k.id) { HRTermsSheet(company: c, member: m) }
        }
    }

    private func card(_ k: Card) -> some View {
        Section(k.company) {
            if !k.ok {
                Button { reading = k.companyID } label: {
                    Label("Read and accept the terms (version \(k.termsVer))", systemImage: "doc.badge.clock").font(.subheadline.weight(.semibold)).foregroundStyle(.orange)
                }
            } else {
                Button { reading = k.companyID } label: { Label("Terms accepted — read again", systemImage: "checkmark.seal.fill").font(.caption).foregroundStyle(.green) }
            }
            NavigationLink { HREmployeeView(companyID: k.companyID, memberID: k.id, staff: false) } label: {
                VStack(alignment: .leading, spacing: 3) {
                    Text("My file").font(.headline)
                    Text("\(k.warnings) warning\(k.warnings == 1 ? "" : "s") in force · \(k.pending) document\(k.pending == 1 ? "" : "s") to upload" + (k.overdue > 0 ? " · \(k.overdue) OVERDUE" : ""))
                        .font(.caption).foregroundStyle(k.overdue > 0 ? .red : .secondary)
                }
            }
        }
        .lookRows()
    }
}

struct HRTermsSheet: View {
    let company: AttRecord
    let member: AttRecord
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let ok = HRRead.termsOK(member, company.company)
        NavigationStack {
            List {
                Section("What you agree to") {
                    ForEach(Array(HR.standardTerms.enumerated()), id: \.offset) { i, t in Text("\(i + 1). \(t)").font(.subheadline) }
                }
                if let own = company.company.terms, !own.isEmpty {
                    Section("\(company.company.name)'s own terms") { Text(own).font(.subheadline) }
                }
                Section {
                    if ok, let at = member.member.termsAt {
                        Label("You accepted version \(member.member.termsVer ?? 1) on \(at.formatted(date: .abbreviated, time: .shortened))", systemImage: "checkmark.seal.fill").foregroundStyle(.green)
                    } else {
                        Button("I have read and I accept") { engine.hrAcceptTerms(company: company, member: member); dismiss() }.font(.headline)
                    }
                } footer: { Text("Version \(company.company.termsVer ?? 1). If the company changes its terms you are asked again.") }
            }
            .navigationTitle("Terms — \(company.company.name)").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}
