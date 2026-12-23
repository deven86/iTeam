import SwiftUI
import PhotosUI
import SwiftData
import UserNotifications

// MARK: - Actions

extension SyncEngine {
    /// Saves a business record: in the linked person's direct chat (they see their own records), or only on my devices.
    func saveBiz(_ p: BizPayload, convID: String, uploads: [String: String] = [:]) {
        let old = try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == p.id })).first
        let isNew = old == nil
        let oldStatus = old?.status
        var convID = convID
        // School: a "Staff only" teacher's note never goes into a chat the parent is in.
        if p.module == "admissions", p.kind == "teachernote", p.subtitle == School.staffOnly, LegalMoney.clientIn(convID, subject: p.subjectID, engine: self) { convID = "" }
        // Legal: a "Team only" comment never goes into a chat the client is in — it stays on my devices.
        if p.module == "legal", p.kind == "comment", p.subtitle == LegalMoney.teamOnly, LegalMoney.clientIn(convID, subject: p.subjectID, engine: self) { convID = "" }
        if !convID.isEmpty, let conv = conversation(convID) {
            let answer = BizSpecs.spec(p.module)?.kind(p.kind)?.clientAnswers == true
            // A comment that names someone with @ rings their phone.
            let mention = p.kind == "comment" && isNew && p.title.contains("@")
            let loud = answer || NotifyTeam.on || mention
            send(.biz(p), in: conv, loud: loud, preview: mention ? "💬 \(myName): \(p.title.prefix(120))" : loud ? BizSpecs.logLine(p, who: myName, isNew: isNew) : nil, uploads: uploads)
        } else {
            send(.biz(p), convID: selfConversationID, recipients: [], keyVersion: 0, loud: false, hint: nil, uploads: uploads)
        }
        save()
        procBridge(p)
        legalBridge(p)
        // Rent: a payment settles the oldest due charges (so "rent due" always matches what's been paid).
        if isNew && p.module == "rent" && p.kind == "payment" && !p.deleted { settleRent(tenantID: p.parentID, paid: p.amount) }
        if isNew && p.module == "admissions" && p.kind == "payment" && !p.deleted { settleRent(tenantID: p.parentID, paid: p.amount, kind: "fee") }
        schoolBridge(p, oldStatus: oldStatus)
        schoolMirror(p, convID: convID)
        schoolStudentChanged(p, oldStatus: oldStatus, isNew: isNew)
        BizReminders.reschedule(self)
    }

    private func settleRent(tenantID: String, paid: Double, kind: String = "charge") {
        let due = ((try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.parentID == tenantID && !$0.deleted && $0.kind == kind && $0.status == "Due" }))) ?? [])
            .sorted { ($0.due ?? $0.createdAt) < ($1.due ?? $1.createdAt) }
        var left = paid
        for c in due where c.amount <= left + 0.5 {
            left -= c.amount
            var q = BizPayload(c); q.status = "Paid"; q.notes = (c.notes.isEmpty ? "" : c.notes + " · ") + "settled by payment"
            saveBiz(q, convID: c.convID)
        }
    }

    /// Pet Care → core iLife Care: every pet is a Care profile; medicines and feeding become Care reminders (Taken/Skip for the family).
    func petBridge(_ p: BizPayload) {
        let pid = p.parentID.isEmpty ? p.id : p.parentID
        guard let pet = try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == pid })).first else { return }
        let careID = "c_" + pet.id
        let conv = conversation(pet.convID) ?? DemoChats.notesToSelf(self)
        if p.kind == "pet" || careProfile(careID) == nil {
            saveCareProfile(in: conv, id: careID, name: "\(pet.title) (\(pet.subtitle.isEmpty ? "Pet" : pet.subtitle))", relation: "Pet", bloodGroup: "",
                            allergies: "", conditions: "", emergencyContact: pet.phone, notes: pet.notes, avatar: nil, deleted: pet.deleted)
        }
        if p.kind == "medication" || p.kind == "feeding", let prof = careProfile(careID) {
            saveMedicine(prof, id: "m_" + p.id, name: p.title, dose: p.subtitle, form: p.kind == "feeding" ? "Meal" : "Medicine",
                         times: [p.date.map { Att.minutes($0) } ?? 540], instructions: p.notes, startDate: .now, endDate: nil, stock: nil, deleted: p.deleted)
        }
    }

    /// Kids → core iLife Care: each child is a Care profile; vaccinations show in Care's "Vaccinations due".
    func kidsBridge(_ p: BizPayload) {
        guard p.kind == "child" else { return }
        let careID = "c_" + p.id
        let conv = conversation(convID(ofBiz: p.id)) ?? DemoChats.notesToSelf(self)
        saveCareProfile(in: conv, id: careID, name: p.title, relation: "Child", bloodGroup: "", allergies: "", conditions: "",
                        emergencyContact: p.phone, notes: p.notes, avatar: nil, deleted: p.deleted)
    }

    private func convID(ofBiz id: String) -> String {
        (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == id })).first)?.convID ?? ""
    }

    /// India immunisation schedule (IAP) from the birth date — a checklist to confirm with the paediatrician.
    static let iapSchedule: [(String, Int)] = [
        ("BCG, OPV-0, Hepatitis B-1", 0), ("DTwP/DTaP-1, IPV-1, Hib-1, Hep B-2, Rotavirus-1, PCV-1", 42),
        ("DTwP/DTaP-2, IPV-2, Hib-2, Hep B-3, Rotavirus-2, PCV-2", 70), ("DTwP/DTaP-3, IPV-3, Hib-3, Hep B-4, Rotavirus-3, PCV-3", 98),
        ("Influenza-1", 183), ("Influenza-2", 213), ("Typhoid conjugate vaccine", 244), ("MMR-1", 274), ("Hepatitis A-1", 365),
        ("MMR-2, Varicella-1, PCV booster", 456), ("DTwP/DTaP booster-1, IPV booster-1, Hib booster-1", 487),
        ("Hepatitis A-2, Varicella-2", 548), ("DTwP/DTaP booster-2, IPV booster-2, MMR-3", 1642), ("HPV (2 doses)", 3285), ("Tdap/Td", 3650),
    ]

    func addIAPSchedule(child: BizRecord) {
        guard let birth = child.date else { return }
        let cid = child.id
        let existing = Set(((try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.parentID == cid && !$0.deleted }))) ?? []).map(\.title))
        for (name, days) in Self.iapSchedule where !existing.contains(name) {
            let due = Calendar.current.date(byAdding: .day, value: days, to: birth) ?? birth
            var v = BizPayload(BizRecord(id: "k_" + UUID().uuidString))
            v.module = "kids"; v.kind = "vaccine"; v.parentID = child.id; v.subjectID = child.subjectID
            v.title = name; v.due = due; v.status = due < Calendar.current.startOfDay(for: .now) ? "Done" : "Due"
            v.notes = "IAP schedule — confirm with your paediatrician"
            saveBiz(v, convID: child.convID)
        }
    }

    /// Rent: creates each month's charge when the due date arrives (with the yearly raise), so pending rent matches the agreement.
    func autoRentCharges() {
        let me = self.me
        let tenants = (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.module == "rent" && $0.kind == "tenant" && !$0.deleted && $0.ownerID == me }))) ?? []
        for t in tenants where t.amount > 0 {
            guard var due = t.due else { continue }
            var made = 0
            while due <= .now && made < 12 {
                var rent = t.amount
                if let pct = Double(t.extra["Yearly raise %"] ?? ""), pct > 0, let start = t.date {
                    let years = Calendar.current.dateComponents([.year], from: start, to: due).year ?? 0
                    rent = (t.amount * pow(1 + pct / 100, Double(max(years, 0)))).rounded()
                }
                var c = BizPayload(BizRecord(id: "r_" + UUID().uuidString))
                c.module = "rent"; c.kind = "charge"; c.parentID = t.id; c.subjectID = t.subjectID
                c.title = "Rent " + due.formatted(.dateTime.month(.abbreviated).year()); c.amount = rent; c.due = due; c.status = "Due"
                saveBiz(c, convID: t.convID)
                due = Calendar.current.date(byAdding: .month, value: 1, to: due) ?? due.addingTimeInterval(30 * 86400)
                made += 1
            }
            if made > 0 { var p = BizPayload(t); p.due = due; saveBiz(p, convID: t.convID) }
        }
    }

    /// Shares a record and its entries into a chat or group — everyone there sees it (e.g. a trip with the travel group).
    func linkBiz(_ parent: BizRecord, toChat conv: Conversation) {
        let pid = parent.id
        let children = (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.parentID == pid && !$0.deleted }))) ?? []
        for r in [parent] + children {
            r.convID = conv.id
            send(.biz(BizPayload(r)), in: conv, loud: r === parent, preview: r === parent ? "📒 \(myName) shared \(parent.title)" : nil)
        }
        save()
    }

    /// Links a person record (and its existing entries) to an iTeam contact's chat.
    func linkBiz(_ parent: BizRecord, to contact: Contact) {
        let conv = directConversation(with: contact)
        let pid = parent.id
        let children = (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.parentID == pid && !$0.deleted }))) ?? []
        for r in [parent] + children {
            var p = BizPayload(r)
            p.subjectID = contact.userID
            r.subjectID = contact.userID
            r.convID = conv.id
            send(.biz(p), in: conv, loud: r === parent, preview: r === parent ? "📒 \(myName) added you to \(BizSpecs.spec(r.module)?.title ?? "a module")" : nil)
        }
        save()
    }
}

// MARK: - Reminders

@MainActor
enum BizReminders {
    static func reschedule(_ engine: SyncEngine) {
        guard let ctx = engine.context else { return }
        let center = UNUserNotificationCenter.current()
        Task {
            let pending = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix("biz.") }
            center.removePendingNotificationRequests(withIdentifiers: pending)
            let me = engine.me
            let all = (try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { !$0.deleted }))) ?? []
            var items: [(Date, String, String)] = []
            // Law (15 Dec 2026): everyone on the case team is reminded, not only the person who made the entry.
            let teamChats = Set(all.filter { $0.module == "legal" && !$0.convID.isEmpty }.map(\.convID)).filter { id in
                guard let c = engine.conversation(id) else { return false }
                return c.isGroup && !c.left
            }
            for r in all where r.ownerID == me || r.subjectID == me || (r.module == "legal" && teamChats.contains(r.convID)) {
                guard let spec = BizSpecs.spec(r.module), let kind = spec.kind(r.kind), !kind.doneStatuses.contains(r.status) else { continue }
                let parent = all.first { $0.id == r.parentID }?.title ?? ""
                // A legal deadline (reply, limitation, compliance) also warns 7 days and 1 day before.
                if r.module == "legal", kind.id == "deadline", let due = r.due {
                    for ahead in [7, 1] {
                        if let day = Calendar.current.date(byAdding: .day, value: -ahead, to: due),
                           let fire = Calendar.current.date(bySettingHour: 9, minute: 0, second: 0, of: day), fire > .now {
                            items.append((fire, "Deadline in \(ahead) day\(ahead == 1 ? "" : "s"): \(r.title.isEmpty ? parent : r.title)", parent))
                        }
                    }
                }
                if let due = r.due, kind.fields.contains(where: { $0.key == .due }) {
                    let fire = Calendar.current.date(bySettingHour: 9, minute: 0, second: 0, of: due) ?? due
                    if fire > .now { items.append((fire, "\(kind.label) due: \(r.title.isEmpty ? parent : r.title)", [parent, r.amount > 0 ? BizSpecs.money(r.amount) : ""].filter { !$0.isEmpty }.joined(separator: " · "))) }
                }
                if let d = r.date, !kind.statuses.isEmpty, d > .now {
                    let what = [parent, r.title].filter { !$0.isEmpty }.joined(separator: " — ")
                    let cal = Calendar.current
                    // Evening before, morning of, 1 hour before and at the time — whichever are still ahead.
                    if let eve = cal.date(bySettingHour: 19, minute: 0, second: 0, of: d.addingTimeInterval(-86400)), eve > .now {
                        items.append((eve, "\(kind.label) tomorrow \(d.formatted(date: .omitted, time: .shortened))", what))
                    }
                    if let morning = cal.date(bySettingHour: 8, minute: 0, second: 0, of: d), morning > .now, morning < d.addingTimeInterval(-3600) {
                        items.append((morning, "\(kind.label) today \(d.formatted(date: .omitted, time: .shortened))", what))
                    }
                    if d.addingTimeInterval(-3600) > .now { items.append((d.addingTimeInterval(-3600), "\(kind.label) in 1 hour", what)) }
                    items.append((d, "\(kind.label) now", what))
                }
            }
            for (i, item) in items.sorted(by: { $0.0 < $1.0 }).prefix(30).enumerated() {
                let c = UNMutableNotificationContent()
                c.title = item.1; c.body = item.2; c.sound = .default
                let comps = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: item.0)
                try? await center.add(UNNotificationRequest(identifier: "biz.\(i)", content: c, trigger: UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)))
            }
        }
    }
}

// MARK: - Home

/// "Who are you here?" — modules used from both sides (an advocate and a client, a trainer and a client…).
enum BizRole {
    static let bothSides: [String: (pro: String, client: String)] = [
        "legal": ("Advocate", "Client"), "clinic": ("Doctor / clinic", "Patient"), "tuition": ("Teacher / classes", "Student / parent"),
        "rent": ("Landlord", "Tenant"), "khata": ("Shop owner", "Customer"), "admissions": ("School / college", "Parent / student"),
        "vendors": ("Buyer company", "Vendor"), "procurement": ("Buyer company", "Vendor"), "grievance": ("Admin", "Member raising it"),
    ]
    static func key(_ m: String) -> String { "biz.role." + m }
}

/// Record modules that are kept per company.
/// Modules kept per company. Legal also has "All companies" (every matter, as before).
enum BizCompany { static let modules: Set<String> = ["procurement", "vendors", "legal", "grievance", "admissions"] }

struct BizHomeView: View {
    private let given: BizSpec
    /// The module's spec as it is now (Legal switches between the simple module and Law Pro).
    private var spec: BizSpec { BizSpecs.spec(given.module) ?? given }
    @AppStorage private var role: String
    /// Every company's records together (Legal starts this way: all matters, as before).
    @AppStorage private var allCompanies: Bool
    @AppStorage(LawPro.key) private var lawPro = false
    init(spec: BizSpec) {
        given = spec
        _role = AppStorage(wrappedValue: "", BizRole.key(spec.module))
        _allCompanies = AppStorage(wrappedValue: spec.module == "legal" || spec.module == "admissions", "biz.allCompanies." + spec.module)
        let module = spec.module
        _all = Query(filter: #Predicate<BizRecord> { $0.module == module && !$0.deleted }, sort: \BizRecord.updatedAt, order: .reverse)
    }
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var modules: ModuleRegistry
    @Environment(\.look) private var look
    /// Only this module's records (it used to read every record of every module, trail and money links included).
    @Query private var all: [BizRecord]
    @State private var search = ""
    @State private var adding = false
    @State private var editing: BizRecord?
    @State private var hearingAct: HearingAct?
    @State private var orderFor: BizRecord?
    @State private var shareItems: ShareItems?
    @State private var showArchive = false
    @State private var tool: String?
    @State private var scanning = false
    @State private var opened: BizRecord?
    @State private var newExtra: [String: String] = [:]
    @State private var scanNote = ""
    @State private var openTrip: CoverOpen?
    @AppStorage("activeCompanyID") private var companyID = ""

    /// Procurement and Vendors are kept per company, like CRM and Attendance.
    private var byCompany: Bool { BizCompany.modules.contains(spec.module) }
    private var companies: [(id: String, name: String)] { engine.crmCompanies() }
    private var companyTitle: String { allCompanies ? "All" : (companies.first { $0.id == companyID }?.name ?? "Personal") }
    private var companyMenu: some View {
        Menu {
            if spec.module == "legal" {
                Button { allCompanies = true } label: { Label("All companies", systemImage: allCompanies ? "checkmark" : "square.stack.3d.up") }
            }
            Button { companyID = ""; allCompanies = false } label: { Label("Personal", systemImage: !allCompanies && companyID.isEmpty ? "checkmark" : "person") }
            ForEach(companies, id: \.id) { c in
                Button { companyID = c.id; allCompanies = false } label: { Label(c.name, systemImage: !allCompanies && companyID == c.id ? "checkmark" : "building.2") }
            }
        } label: {
            HStack(spacing: 4) { Image(systemName: "building.2.fill"); Text(companyTitle).lineLimit(1); Image(systemName: "chevron.down").font(.caption2) }
                .font(.subheadline.weight(.semibold))
        }
    }
    @ViewBuilder
    private func upcomingRow(_ r: BizRecord) -> some View {
        let parent = r.parentID.isEmpty ? nil : all.first { $0.id == r.parentID }
        if spec.module == "legal", r.kind == "hearing", let parent {
            NavigationLink { BizParentView(spec: spec, recordID: r.parentID) } label: { BizRow(record: r, spec: spec, showParent: true) }
                .swipeActions(edge: .leading) {
                    Button { hearingAct = HearingAct(record: r, parent: parent, mode: 0) } label: { Label("Next date", systemImage: "calendar.badge.plus") }.tint(.blue)
                }
                .swipeActions(edge: .trailing) {
                    Button { orderFor = r } label: { Label("Order passed", systemImage: "doc.text.fill") }.tint(.purple)
                }
        } else if parent != nil {
            NavigationLink { BizParentView(spec: spec, recordID: r.parentID) } label: { BizRow(record: r, spec: spec, showParent: true) }
        } else {
            Button { editing = r } label: { BizRow(record: r, spec: spec, showParent: true) }.buttonStyle(.plain)
        }
    }

    private func moveMenu(_ r: BizRecord) -> some View {
        Menu("Move to company") {
            Button("Personal") { move(r, to: "") }
            ForEach(companies, id: \.id) { c in Button(c.name) { move(r, to: c.id) } }
        }
    }
    private func move(_ r: BizRecord, to id: String) {
        var p = BizPayload(r); var x = r.extra; x["company"] = id; p.extra = x; p.at = .now
        engine.saveBiz(p, convID: r.convID); Haptics.success()
    }

    /// Whole-module report: every person / item with its balance and entries.
    private var reportHTML: String {
        func e(_ s: String) -> String { PDFMaker.esc(s) }
        var h = "<h2>\(e(spec.title))</h2><p>\(e(spec.balanceLabel)): <b>\(BizSpecs.money(max(balance, 0)))</b> · \(Date.now.formatted(date: .long, time: .shortened))</p>"
        h += "<table border='1' cellpadding='5' style='border-collapse:collapse;width:100%'><tr><th>\(e(spec.parent?.label ?? "Item"))</th><th>Details</th><th>Entries</th><th>\(e(spec.balanceLabel))</th></tr>"
        for r in mine.filter({ $0.parentID.isEmpty }).sorted(by: { $0.title < $1.title }) {
            let kids = mine.filter { $0.parentID == r.id }
            let bal = spec.parent == nil ? BizMath.contribution(r, spec) : BizMath.balance(of: r.id, in: mine, spec: spec)
            let details = [r.subtitle, r.status, r.due.map { "due " + $0.formatted(date: .abbreviated, time: .omitted) } ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")
            h += "<tr><td>\(e(r.title))</td><td>\(e(details))</td><td>\(kids.count)</td><td>\(bal != 0 ? BizSpecs.money(bal) : "")</td></tr>"
        }
        return h + "</table>"
    }

    /// My records — leaving out entries whose parent was deleted (old demo matters left their fees and hearings behind).
    /// Top records that live in a group chat I am in (a Law Pro case team): the whole team works on them, so they are
    /// listed, counted and reminded like my own — also the hearings a teammate adds. They used to be left out.
    private var teamTops: Set<String> {
        Set(all.filter { $0.module == spec.module && $0.parentID.isEmpty && !$0.convID.isEmpty && $0.subjectID != engine.me
            && (engine.conversation($0.convID).map { $0.isGroup && $0.isMember(engine.me) } ?? false) }.map(\.id))
    }
    private var mine: [BizRecord] {
        let team = teamTops
        let live = all.filter { $0.module == spec.module && ($0.ownerID == engine.me || team.contains($0.parentID.isEmpty ? $0.id : $0.parentID)) }
        let parents = Set(all.filter { $0.module == spec.module && $0.parentID.isEmpty }.map(\.id))
        guard byCompany && !allCompanies else { return live.filter { $0.parentID.isEmpty || parents.contains($0.parentID) } }
        let here = Set(all.filter { $0.module == spec.module && $0.parentID.isEmpty && ($0.extra["company"] ?? "") == companyID }.map(\.id))
        return live.filter { here.contains($0.parentID.isEmpty ? $0.id : $0.parentID) }
    }
    private func autoRun() { if spec.module == "rent" { engine.autoRentCharges() } }
    private var shared: [BizRecord] {
        let team = teamTops
        return all.filter { $0.module == spec.module && $0.ownerID != engine.me && $0.parentID.isEmpty && !team.contains($0.id)
            && ($0.subjectID == engine.me || ($0.subjectID.isEmpty && !$0.convID.isEmpty)) }
    }
    private var tops: [BizRecord] {
        let q = search.lowercased()
        // Also the small boxes (ISBN, shelf, accession no., case no. …), so a scanned shelf label lists its books.
        return mine.filter { r in r.parentID.isEmpty && (q.isEmpty || r.title.lowercased().contains(q) || r.subtitle.lowercased().contains(q)
            || r.extra.contains { $0.key != "company" && $0.key != "personID" && $0.value.lowercased().contains(q) }) }
    }

    /// Library: a scanned book label opens the book, a shelf label lists that shelf, an ISBN opens the book or starts a new one.
    private func scanned(_ text: String) {
        scanNote = ""
        if let id = LibraryQR.bookID(text) {
            if let b = mine.first(where: { $0.id == id }) { opened = b } else { scanNote = String(localized: "That book label is not in this library.") }
        } else if let shelf = LibraryQR.shelfName(text) {
            search = shelf
        } else {
            let n = BookLookup.clean(text)
            if let b = mine.first(where: { $0.parentID.isEmpty && !n.isEmpty && BookLookup.clean($0.extra["ISBN"] ?? "") == n }) { opened = b }
            else if BookLookup.isISBN(text) { newExtra = ["ISBN": n]; adding = true }
            else { scanNote = String(localized: "That is not a book barcode or an iTeam library label.") }
        }
    }
    private var balance: Double { mine.reduce(0) { $0 + BizMath.contribution($1, spec) } }
    private var upcoming: [BizRecord] {
        let week = Date.now.addingTimeInterval(7 * 86400)
        return mine.filter { r in
            guard let k = spec.kind(r.kind), !k.doneStatuses.contains(r.status) else { return false }
            let d = r.date.flatMap { k.statuses.isEmpty ? nil : $0 } ?? r.due
            return d.map { $0 > Date.now.addingTimeInterval(-86400) && $0 < week } ?? false
        }.sorted { ($0.date ?? $0.due ?? .now) < ($1.date ?? $1.due ?? .now) }
    }

    var body: some View {
        NavigationStack {
            List {
                if let words = BizRole.bothSides[spec.module], role.isEmpty {
                    Section {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Who are you here?").font(.headline)
                            Text("\(spec.title) works for both sides. Pick one — you can change it any time from ⋯.").font(.caption).foregroundStyle(.secondary)
                            HStack(spacing: 8) {
                                roleButton(words.pro, "briefcase.fill", "pro")
                                roleButton(words.client, "person.fill", "client")
                                roleButton("Just me", "person.crop.circle", "self")
                            }
                        }
                        .padding(.vertical, 4)
                    }.lookRows()
                }
                if role == "client" && !shared.isEmpty { sharedSection }
                if spec.module == "legal" && role != "client" { LawProSwitch().lookRows() }
                if spec.module == "admissions" && role != "client" {
                    Section { NavigationLink { SchoolInstitutesView() } label: { Label("Schools & institutes — classes, fees, class teacher, roster", systemImage: "building.columns.fill") } }.lookRows()
                }
                stats.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
                // Trips as swipe cards with their display picture (21 Dec 2026).
                if spec.module == "travel" {
                    TripSwipeCards(spec: spec, all: all, open: $openTrip)
                        .listRowInsets(EdgeInsets()).listRowBackground(Color.clear).listRowSeparator(.hidden)
                }
                if spec.module == "library" {
                    Section {
                        Button { scanning = true } label: { Label("Scan a book or shelf", systemImage: "barcode.viewfinder") }
                        if !scanNote.isEmpty { Text(scanNote).font(.footnote).foregroundStyle(.orange) }
                    } footer: { Text("Scan the barcode on a book: it opens the book, or starts a new one with its details filled in. A book's QR label opens it for issue or return; a shelf label lists the books on that shelf.") }
                    .lookRows()
                }
                if spec.module == "khata" && role != "client" {
                    Section { NavigationLink { QuickBillView() } label: { Label("Counter sale (new bill)", systemImage: "cart.fill.badge.plus") } }.lookRows()
                }
                if spec.module == "procurement" { ReqInboxSection(stages: [0], title: "Stock requirements to approve", company: companyID) }
                if spec.module == "vendors" { ReqInboxSection(stages: [1, 3], title: "Stock requirements: vendor & delivery", company: companyID) }
                if !upcoming.isEmpty {
                    // 17 Dec 2026: tap opens the case; Law hearings swipe right for Next date, left for Order passed.
                    Section("Next 7 days") { ForEach(upcoming.prefix(8)) { r in upcomingRow(r) } }.lookRows()
                }
                if !mine.isEmpty {
                    Section {
                        NavigationLink { ChartsScreen(title: "\(spec.title) — graphs", charts: PDFCharts.biz(spec, records: mine.filter { !$0.deleted })) } label: {
                            Label("Graphs & insights", systemImage: "chart.pie.fill")
                        }
                    }.lookRows()
                }
                if tops.isEmpty && shared.isEmpty { empty.listRowBackground(Color.clear) }
                if !tops.isEmpty {
                    Section(role == "client" || role == "self" ? "My own \((spec.parent?.plural ?? spec.children.first?.plural ?? "").lowercased())" : (spec.parent?.plural ?? spec.children.first?.plural ?? "")) {
                        ForEach(tops) { r in row(r) }
                    }
                    .lookRows()
                }
                if !shared.isEmpty && role != "client" {
                    sharedSection
                }
            }
            .lookScreen()
            .searchable(text: $search)
            .navigationTitle(spec.title)
            .toolbar {
                if byCompany && (spec.module != "legal" || lawPro) { ToolbarItem(placement: .topBarLeading) { companyMenu } }
                ToolbarItem(placement: .primaryAction) { Button { newExtra = [:]; adding = true } label: { Image(systemName: "plus") } }
                ToolbarItem(placement: .secondaryAction) {
                    Button("Archive (deleted)", systemImage: "archivebox") { showArchive = true }
                }
                if spec.module == "library" {
                    ToolbarItem(placement: .secondaryAction) {
                        Button("QR labels for books (PDF)", systemImage: "qrcode") {
                            if let url = LibraryQR.bookLabels(tops) { shareItems = ShareItems(items: [url]) }
                        }
                    }
                    ToolbarItem(placement: .secondaryAction) {
                        Button("QR labels for shelves (PDF)", systemImage: "square.grid.3x3.square") {
                            if let url = LibraryQR.shelfLabels(mine.filter { $0.parentID.isEmpty }) { shareItems = ShareItems(items: [url]) }
                            else { scanNote = String(localized: "No shelf labels yet: fill in \"Shelf / rack\" on your books first.") }
                        }
                    }
                }
                if let words = BizRole.bothSides[spec.module] {
                    ToolbarItem(placement: .secondaryAction) {
                        Menu("I'm here as…", systemImage: "person.2.badge.gearshape") {
                            Picker("Role", selection: $role) {
                                Text(words.pro).tag("pro"); Text(words.client).tag("client"); Text("Just me").tag("self")
                            }
                        }
                    }
                }
                if ["legal", "clinic", "tuition", "kids"].contains(spec.module) {
                    ToolbarItem(placement: .secondaryAction) { Button("Holidays", systemImage: "calendar.badge.exclamationmark") { tool = "holidays" } }
                }
                if spec.module == "rent" {
                    ToolbarItem(placement: .secondaryAction) { Button("Commission calculator", systemImage: "percent") { tool = "commission" } }
                    ToolbarItem(placement: .secondaryAction) { Button("Check listing photo quality", systemImage: "camera.aperture") { tool = "photos" } }
                }
                ToolbarItem(placement: .secondaryAction) {
                    Button("Export report (PDF)", systemImage: "doc.richtext") {
                        if let url = PDFMaker.make(title: spec.title, bodyHTML: reportHTML, fileName: spec.title + " report", module: spec.title, icon: spec.icon, colors: spec.colors, charts: PDFCharts.biz(spec, records: mine), qr: "iteam://open/" + spec.tab.rawValue) { shareItems = ShareItems(items: [url]) }
                    }
                }
            }
            .shareSheet($shareItems)
            .sheet(isPresented: $showArchive) { NavigationStack { BizArchiveView(spec: spec) } }
            .sheet(item: Binding(get: { tool.map { ToolBox(id: $0) } }, set: { tool = $0?.id })) { t in
                NavigationStack {
                    Group {
                        switch t.id {
                        case "holidays": MyHolidaysView()
                        case "commission": CommissionCalculatorView()
                        default: PhotoQualityView()
                        }
                    }
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { tool = nil } } }
                }
            }
            .refreshable { await engine.sync(); autoRun() }
            .navigationDestination(item: $openTrip) { c in BizParentView(spec: spec, recordID: c.id) }
            .onAppear { autoRun() }
            // Law: closing a hearing from "Next 7 days" (17 Dec 2026).
            .confirmationDialog("Order passed", isPresented: Binding(get: { orderFor != nil }, set: { if !$0 { orderFor = nil } }), titleVisibility: .visible) {
                if let r = orderFor, let p = all.first(where: { $0.id == r.parentID }) {
                    Button("Next date") { hearingAct = HearingAct(record: r, parent: p, mode: 1) }
                    Button("Case closed", role: .destructive) { hearingAct = HearingAct(record: r, parent: p, mode: 2) }
                }
            } message: { Text("Attach the order (and any other documents) on the next screen.") }
            .sheet(item: $hearingAct) { a in
                NavigationStack {
                    BizEditor(spec: spec, kind: spec.kind("hearing") ?? spec.children[0], parent: a.parent, existing: a.record, presetStatus: "Done",
                              presetNotes: a.mode == 0 ? "Today: " : a.mode == 1 ? "Order passed: " : "Order passed — case closed: ", closesParent: a.mode == 2)
                }
            }
            .sheet(isPresented: $adding) {
                NavigationStack { BizEditor(spec: spec, kind: spec.parent ?? spec.children[0], parent: nil, existing: nil, presetExtra: newExtra) }
            }
            .sheet(isPresented: $scanning) {
                CodeScanSheet(title: "Scan a book or shelf", hint: "The barcode on the back cover, or an iTeam QR label.") { text in
                    // Let the scanner close before the book or the form opens.
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { scanned(text) }
                }
            }
            .sheet(item: $opened) { b in
                NavigationStack {
                    BizParentView(spec: spec, recordID: b.id)
                        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { opened = nil } } }
                }
            }
            .sheet(item: $editing) { r in
                NavigationStack { BizEditor(spec: spec, kind: spec.kind(r.kind) ?? spec.children[0], parent: nil, existing: r) }
            }
        }
    }

    private func roleButton(_ title: String, _ icon: String, _ tag: String) -> some View {
        Button { role = tag; Haptics.tap() } label: {
            VStack(spacing: 4) { Image(systemName: icon).font(.title3); Text(title).font(.caption.weight(.semibold)).multilineTextAlignment(.center).lineLimit(2) }
                .frame(maxWidth: .infinity).padding(.vertical, 10)
                .background(LinearGradient(colors: spec.colors.map { Color(hex: $0).opacity(0.15) }, startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 16))
        }
        .buttonStyle(.plain)
    }

    /// Records other people manage for me (my advocate's matters for me, my trainer's plan…). As a client I can still add
    /// hearings, documents and questions to them — marked "added by client".
    private var sharedSection: some View {
        Section(role == "client" ? "My \(spec.parent?.plural.lowercased() ?? "records") — managed for me" : "Shared with me") {
            ForEach(shared) { r in
                NavigationLink { BizParentView(spec: spec, recordID: r.id) } label: {
                    VStack(alignment: .leading) {
                        Text(r.title).font(.headline)
                        Text("Managed by \(engine.name(of: r.ownerID))").font(.caption).foregroundStyle(look.textSecondary)
                    }
                }
            }
        }
        .lookRows()
    }

    @ViewBuilder
    private func row(_ r: BizRecord) -> some View {
        if spec.parent != nil {
            NavigationLink { BizParentView(spec: spec, recordID: r.id) } label: { BizParentRow(record: r, spec: spec, all: all) }
                .contextMenu { if byCompany { moveMenu(r) } }
        } else {
            Button { editing = r } label: { BizRow(record: r, spec: spec, showParent: false) }.buttonStyle(.plain)
                .swipeActions {
                    if let k = spec.kind(r.kind), let done = k.doneStatuses.first, r.status != done {
                        Button(done) { markDone(r, done) }.tint(.green)
                    }
                }
        }
    }

    private func markDone(_ r: BizRecord, _ done: String) {
        var p = BizPayload(r); p.status = done
        engine.saveBiz(p, convID: r.convID)
        // Repeating bills roll over to the next due date.
        if spec.module == "bills", let due = r.due {
            let next: Date? = switch r.subtitle {
            case "Monthly": Calendar.current.date(byAdding: .month, value: 1, to: due)
            case "Every 3 months": Calendar.current.date(byAdding: .month, value: 3, to: due)
            case "Yearly": Calendar.current.date(byAdding: .year, value: 1, to: due)
            default: nil
            }
            if let next {
                var n = BizPayload(r); n.id = "b_" + UUID().uuidString; n.status = "Due"; n.due = next
                engine.saveBiz(n, convID: "")
            }
        }
    }

    private var stats: some View {
        HStack(spacing: 10) {
            tile("\(tops.count)", spec.parent?.plural ?? spec.children.first?.plural ?? "", "person.2.fill")
            // A module without money (Lost & Found, Grievances, Research) showed a bare "₹0" with no label.
            if !spec.balanceLabel.isEmpty { tile(BizSpecs.money(max(balance, 0)), spec.balanceLabel, Currency.icon("")) }
            if spec.module == "legal" {
                tile(BizSpecs.money(mine.filter { $0.kind == "expense" && $0.status == "To recover" && !$0.deleted }.reduce(0) { $0 + $1.amount }), "Expenses to recover", "receipt")
            }
            tile("\(upcoming.count)", "Next 7 days", "calendar")
        }
    }

    private func tile(_ v: String, _ l: String, _ icon: String) -> some View {
        VStack(spacing: 3) {
            Image(systemName: icon).foregroundStyle(Color(hex: spec.colors[0]))
            Text(v).font(.headline).lineLimit(1).minimumScaleFactor(0.6)
            Text(l).font(.caption2).foregroundStyle(look.textSecondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity).padding(.vertical, 10).lookCard(padding: 6)
    }

    private var empty: some View {
        VStack(spacing: 12) {
            EmptyStateView(icon: spec.icon, title: spec.title, message: "Add your first \(spec.parent?.label.lowercased() ?? "bill"). Link an iTeam contact and they see only their own records, live.")
            Button("Try a demo", systemImage: "sparkles") { BizDemo.create(spec, engine: engine) }.buttonStyle(.glass)
        }
    }
}

enum BizMath {
    static func contribution(_ r: BizRecord, _ spec: BizSpec) -> Double {
        guard let k = spec.kind(r.kind), k.sign != 0, !r.deleted else { return 0 }
        if let w = k.countWhen, r.status != w { return 0 }
        if r.module == "rent" && r.kind == "payment" { return 0 }
        return k.sign * r.amount
    }

    static func balance(of parentID: String, in all: [BizRecord], spec: BizSpec) -> Double {
        all.filter { $0.parentID == parentID }.reduce(0) { $0 + contribution($1, spec) }
    }
}

/// A Law hearing being closed from "Next 7 days": 0 next date, 1 order passed + next date, 2 order passed + case closed.
struct HearingAct: Identifiable {
    let record: BizRecord
    let parent: BizRecord
    let mode: Int
    var id: String { record.id + "-\(mode)" }
}

struct BizParentRow: View {
    let record: BizRecord
    let spec: BizSpec
    let all: [BizRecord]
    var body: some View {
        let bal = BizMath.balance(of: record.id, in: all, spec: spec)
        HStack {
            AvatarView(name: record.title, size: 38)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    Text(record.title).font(.headline)
                    if !record.subjectID.isEmpty { Image(systemName: "link").font(.caption2).foregroundStyle(.secondary) }
                }
                Text([record.subtitle, record.status].filter { !$0.isEmpty }.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer()
            if bal != 0 { Text(BizSpecs.money(bal)).font(.subheadline.bold()).foregroundStyle(bal > 0 ? .orange : .green) }
        }
    }
}

struct BizRow: View {
    let record: BizRecord
    let spec: BizSpec
    var showParent: Bool
    @Query private var parents: [BizRecord]

    init(record: BizRecord, spec: BizSpec, showParent: Bool) {
        self.record = record; self.spec = spec; self.showParent = showParent
        let pid = record.parentID
        _parents = Query(filter: #Predicate<BizRecord> { $0.id == pid })
    }

    var body: some View {
        let k = spec.kind(record.kind)
        HStack(spacing: 10) {
            Image(systemName: k?.icon ?? "doc").foregroundStyle(Color(hex: spec.colors[0])).frame(width: 26)
            VStack(alignment: .leading, spacing: 2) {
                Text(record.title.isEmpty ? (k?.label ?? "") : record.title).font(.subheadline.weight(.semibold))
                Text(detail).font(.caption).foregroundStyle(.secondary).lineLimit(2)
            }
            Spacer()
            if record.amount != 0 { Text(BizSpecs.money(record.amount)).font(.subheadline.bold()).foregroundStyle((k?.sign ?? 0) < 0 || record.kind == "payment" ? .green : .primary) }
            if isMissed {
                Text("Time passed — update").font(.caption2.bold()).foregroundStyle(.white).padding(.horizontal, 6).padding(.vertical, 2).background(.red, in: Capsule())
            } else if !record.status.isEmpty { Text(record.status).font(.caption2.bold()).padding(.horizontal, 6).padding(.vertical, 2).background(.thinMaterial, in: Capsule()) }
        }
    }

    /// A dated item (hearing, filing…) whose time has gone by but is still marked open.
    private var isMissed: Bool {
        guard let k = spec.kind(record.kind), !k.statuses.isEmpty, !k.doneStatuses.contains(record.status), let d = record.date else { return false }
        return d < .now
    }

    private var detail: String {
        var parts: [String] = []
        if showParent, let p = parents.first { parts.append(p.title) }
        if record.kind == "comment" { parts.append(SyncEngine.shared.name(of: record.ownerID)) }
        if let d = record.date { parts.append(d.formatted(date: .abbreviated, time: (spec.kind(record.kind)?.statuses.isEmpty ?? true) ? .omitted : .shortened)) }
        if let d = record.due { parts.append("due " + d.formatted(date: .abbreviated, time: .omitted)) }
        if !record.subtitle.isEmpty && record.kind != spec.parent?.id { parts.append(record.subtitle) }
        if !record.notes.isEmpty { parts.append(record.notes) }
        return parts.joined(separator: " · ")
    }
}

// MARK: - Person / matter detail

struct BizParentView: View {
    let spec: BizSpec
    let recordID: String
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @Environment(\.dismiss) private var dismiss
    @Query private var found: [BizRecord]
    @Query private var children: [BizRecord]
    @AppStorage("biz.upi") private var upi = ""
    @State private var adding: BizKind?
    @State private var editing: BizRecord?
    @State private var doneFor: BizRecord?
    @State private var editParent = false
    @State private var linking = false
    @State private var sharingChat = false
    @State private var shareItems: ShareItems?
    @State private var confirmDelete = false
    @State private var viewing: BizRecord?
    @State private var advocateFor: BizRecord?
    @State private var advocateName = ""
    @State private var petDuty = false

    init(spec: BizSpec, recordID: String) {
        self.spec = spec; self.recordID = recordID
        _found = Query(filter: #Predicate<BizRecord> { $0.id == recordID })
        _children = Query(filter: #Predicate<BizRecord> { $0.parentID == recordID && !$0.deleted }, sort: \BizRecord.updatedAt, order: .reverse)
    }

    var body: some View {
        if let r = found.first { content(r) } else { Text("Not found") }
    }

    private func content(_ r: BizRecord) -> some View {
        // The creator, or the whole group when the record is shared into a group (a legal team).
        let team = engine.conversation(r.convID).map { $0.isGroup && $0.isMember(engine.me) } ?? false
        let mine = r.ownerID == engine.me || team
        let isClient = r.subjectID == engine.me && r.ownerID != engine.me
        let bal = children.reduce(0) { $0 + BizMath.contribution($1, spec) }
        return List {
            if r.deleted {
                Section {
                    Label("Deleted by \(r.deletedBy.isEmpty || r.deletedBy == engine.me ? "you" : engine.name(of: r.deletedBy)) · \(r.updatedAt.formatted(date: .abbreviated, time: .shortened)). It is not in the lists, totals or the cause list.",
                          systemImage: "trash").font(.subheadline).foregroundStyle(.red)
                    if r.ownerID == engine.me {
                        Button("Restore", systemImage: "arrow.uturn.backward") {
                            var p = BizPayload(r); p.deleted = false; p.at = .now
                            r.deleted = false; r.deletedBy = ""
                            engine.saveBiz(p, convID: r.convID); Haptics.success()
                        }
                    }
                }
                .lookRows()
            }
            header(r, mine: mine, balance: bal)
            if spec.module == "legal" && r.parentID.isEmpty && !r.deleted && r.status != "Disposed" { nextDateCard(children.filter { $0.kind == "hearing" }, canAdd: mine || engine.conversation(r.convID)?.isGroup == true, matter: r) }
            if spec.module == "admissions" && r.parentID.isEmpty && !r.deleted { StudentPortalHeader(student: r, kids: Array(children)); SchoolSection(student: r, kids: Array(children)).lookRows() }
            if spec.module == "legal" && r.parentID.isEmpty && !r.deleted && !isClient { LawDisposeSection(matter: r, hearings: children.filter { $0.kind == "hearing" }, canClose: mine) }
            if spec.module == "procurement" { QuoteCompareSection(quotes: children.filter { $0.kind == "quote" }, canPick: mine).lookRows() }
            if spec.module == "legal" && r.parentID.isEmpty && !r.deleted { LawShareSection(matter: r, children: children).lookRows() }
            if spec.module == "legal" && LawPro.on && !isClient { LawSheetSection(matter: r).lookRows() }
            // A team works on any matter, also with Law Pro off (personal matters).
            // The owner manages the team; a team member sees it too and can opt out of the case.
            if spec.module == "legal" && !isClient && (mine || engine.conversation(r.convID)?.isGroup == true) && r.parentID.isEmpty && !r.deleted { LawTeamSection(matter: r).lookRows() }
            // Person ↔ company, company ↔ company (was only in the long-press menu of the matters list).
            if spec.module == "legal" && r.ownerID == engine.me && r.parentID.isEmpty && !r.deleted {
                Section {
                    Menu {
                        Button("Personal") { moveCase(r, to: "") }
                        ForEach(engine.crmCompanies(), id: \.id) { c in Button(c.name) { moveCase(r, to: c.id) } }
                    } label: {
                        Label("Move this case · now in \(engine.crmCompanies().first { $0.id == (r.extra["company"] ?? "") }?.name ?? "Personal")", systemImage: "arrow.left.arrow.right.square")
                    }
                } footer: { Text("A case belongs to you personally or to one of your companies. Moving it changes where it is listed; its team and papers stay.") }
                .lookRows()
            }
            if spec.module == "procurement" && r.parentID.isEmpty && !r.deleted && !isClient { ProcItemsSection(req: r, children: Array(children), mine: mine).lookRows() }
            if spec.module == "legal" && r.parentID.isEmpty && !r.deleted { LegalMoneySection(kids: isClient ? children.filter(LegalMoney.clientCanSee) : Array(children), matter: mine && !isClient ? r : nil).lookRows() }
            ForEach(spec.children, id: \.id) { k in
                let list = children.filter { $0.kind == k.id && (!isClient || spec.module != "legal" || LegalMoney.clientCanSee($0)) }.sorted { ($0.date ?? $0.due ?? $0.createdAt) > ($1.date ?? $1.due ?? $1.createdAt) }
                if !list.isEmpty || mine || (isClient && k.clientCanAdd) {
                    Section {
                        if list.count > 5 {
                            // Long lists (e.g. case updates) scroll inside a fixed area so they don't take over the screen.
                            ScrollView {
                                LazyVStack(alignment: .leading, spacing: 10) {
                                    ForEach(list) { c in childRow(c, k: k, mine: mine, isClient: isClient); Divider() }
                                }
                            }
                            .frame(height: 320)
                        } else {
                            ForEach(list) { c in childRow(c, k: k, mine: mine, isClient: isClient) }
                        }
                        if mine { Button("Add \(k.label.lowercased())", systemImage: "plus") { adding = k } }
                        else if isClient && k.clientCanAdd { Button(k.id == "question" ? "Ask a question" : "Report \(k.label.lowercased())", systemImage: "plus.bubble") { adding = k } }
                    } header: { Text(k.plural) }
                    .lookRows()
                }
            }
            if spec.module == "kids" && mine {
                Section {
                    Button("Add India vaccination schedule (IAP)", systemImage: "syringe") { engine.addIAPSchedule(child: r) }
                        .disabled(r.date == nil)
                } footer: {
                    Text(r.date == nil ? "Add the birth date (Edit) to fill in the schedule." :
                            "Adds every vaccine from birth to 12 years with due dates; past ones are marked done. Confirm with your paediatrician. Reminders come before each due date.")
                }
                .lookRows()
            }
            if spec.module == "petcare" {
                Section {
                    Button("Assign a duty (walk, feed, vet trip)", systemImage: "person.badge.clock") { petDuty = true }
                } footer: { Text("Creates a task in this pet's chat; the person you pick must accept it, then gets reminders.") }
                .lookRows()
            }
            if spec.module == "travel" || spec.module == "kids" {
                Section {
                    if spec.module == "travel" {
                        // The trip's display picture is the newest photo in its album (21 Dec 2026).
                        CoverPictureButtons(owner: r.id, convID: r.convID, idea: [r.title, r.subtitle].filter { !$0.isEmpty }.joined(separator: ", "))
                        WhoseLabel(company: r.extra["company"] ?? "")
                    }
                    NavigationLink { AlbumView(owner: r.id, convID: r.convID, title: "\(r.title) album") } label: {
                        Label(spec.module == "travel" ? "Trip album" : "Photo album", systemImage: "photo.on.rectangle.angled")
                    }
                }
                .lookRows()
            }
            BizAISection(spec: spec, record: r, children: children, mine: mine)
            // Case file / documents: every paper filed by folder, title and date (owner, team and linked client).
            TrailSection(key: RecKey.biz(r.id), title: r.title, convID: r.convID).lookRows()
            LedgerSection(key: RecKey.biz(r.id), title: r.title, convID: r.convID, company: BizCompany.modules.contains(r.module) || r.module == "travel" ? (r.extra["company"] ?? "") : "", cancelled: r.status.localizedCaseInsensitiveContains("cancel")).lookRows()
            DocumentsSection(module: spec.module, recordID: r.id, recordOwner: r.ownerID, convID: r.convID, title: r.title,
                             canAdd: mine || isClient, loose: r.files + children.flatMap(\.files))
                .lookRows()
            if mine { actions(r, balance: bal) }
        }
        .lookScreen()
        .navigationTitle(r.title)
        .sheet(item: Binding(get: { adding.map { KindBox(kind: $0) } }, set: { adding = $0?.kind })) { box in
            NavigationStack { BizEditor(spec: spec, kind: box.kind, parent: r, existing: nil) }
        }
        .sheet(item: $editing) { c in NavigationStack { BizEditor(spec: spec, kind: spec.kind(c.kind) ?? spec.children[0], parent: r, existing: c) } }
        .sheet(item: $doneFor) { c in
            NavigationStack { BizEditor(spec: spec, kind: spec.kind(c.kind) ?? spec.children[0], parent: r, existing: c, presetStatus: spec.kind(c.kind)?.doneStatuses.first) }
        }
        .sheet(isPresented: $editParent) { NavigationStack { BizEditor(spec: spec, kind: spec.parent ?? spec.children[0], parent: nil, existing: r) } }
        .sheet(isPresented: $linking) { NavigationStack { BizLinkContact(record: r) } }
        .sheet(item: $viewing) { c in NavigationStack { BizRecordViewer(record: c, spec: spec) } }
        .sheet(isPresented: $sharingChat) { NavigationStack { BizLinkChat(record: r) } }
        .sheet(isPresented: $petDuty) {
            NavigationStack { TaskEditorView(conv: engine.conversation(r.convID), source: nil, prefillTitle: "🐾 \(r.title): ") }
        }
        .shareSheet($shareItems)
        // 21 Dec 2026: the advocate's name for a receipt on a matter where I am the client; kept on the matter.
        .alert("Who is your advocate in this matter?", isPresented: Binding(get: { advocateFor != nil }, set: { if !$0 { advocateFor = nil } })) {
            TextField("Advocate on record / counsel", text: $advocateName)
            Button("Make the receipt") {
                guard let c = advocateFor, let m = found.first else { return }
                let name = advocateName.trimmingCharacters(in: .whitespaces)
                if !name.isEmpty { var p = BizPayload(m); var x = p.extra ?? [:]; x[LawPro.onRecord] = name; p.extra = x; p.at = .now; engine.saveBiz(p, convID: m.convID) }
                if let u = LegalPaper.pdf(c, isClient: false, engine: engine) { shareItems = ShareItems(items: [u]) }
            }
            Button("Cancel", role: .cancel) {}
        } message: { Text("You paid this fee as the client, so the receipt is in your advocate's name. iTeam keeps the name on this matter.") }
        .confirmationDialog("Delete \(r.title)?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) {
                // Delete its hearings, fees and updates too, so nothing keeps floating in "Next 7 days".
                for c in children where c.ownerID == engine.me { var cp = BizPayload(c); cp.deleted = true; engine.saveBiz(cp, convID: c.convID) }
                var p = BizPayload(r); p.deleted = true; engine.saveBiz(p, convID: r.convID); dismiss()
            }
        } message: { Text("Its hearings, fees and updates are deleted too.") }
    }

    @ViewBuilder
    private func childRow(_ c: BizRecord, k: BizKind, mine: Bool, isClient: Bool) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Button { if mine || c.ownerID == engine.me { editing = c } else { viewing = c } } label: { BizRow(record: c, spec: spec, showParent: false) }
                .buttonStyle(.plain)
            // 23 Dec 2026: tapping "3 attachments" opens them (it was a plain label; only the Edit form listed them, untappable).
            if !c.files.isEmpty {
                Menu {
                    ForEach(c.files) { f in Button(f.name, systemImage: f.kind == "image" ? "photo" : f.kind == "video" ? "video" : "doc") { DocOpen.open(f) } }
                } label: {
                    Label("\(c.files.count) attachment\(c.files.count == 1 ? "" : "s")", systemImage: "paperclip").font(.caption.weight(.semibold))
                }
            }
            // Law (15 Dec 2026): a bill while it is due, a receipt once paid; the client's side gets a payment voucher.
            if spec.module == "legal", ["fee", "expense"].contains(c.kind), c.amount > 0, c.status != "Not recoverable" {
                let paper = LegalPaper.name(c, isClient: isClient)
                Button {
                    // I am the client on my own matter and the advocate is not named yet: ask once, keep it on the matter.
                    let m = found.first
                    if LegalPaper.paid(c), LegalPaper.ownClient(m, engine: engine), [m?.extra[LawPro.onRecord], m?.extra["Advocate in charge"]].compactMap({ $0 }).allSatisfy({ $0.isEmpty }) {
                        advocateName = ""; advocateFor = c
                    } else if let u = LegalPaper.pdf(c, isClient: isClient, engine: engine) { shareItems = ShareItems(items: [u]) }
                } label: {
                    Label(LocalizedStringKey(paper + " (PDF)"), systemImage: "doc.text").font(.caption.bold())
                }
                .buttonStyle(.bordered).controlSize(.small)
            }
            if isClient && k.clientAnswers && !k.doneStatuses.contains(c.status) {
                HStack {
                    let yes = k.statuses.count > 1 ? k.statuses[1] : "Done"
                    Button(yes) { answer(c, yes) }.buttonStyle(.glassProminent).controlSize(.small)
                    if k.statuses.count > 2 { Button(k.statuses[2], role: .destructive) { answer(c, k.statuses[2]) }.buttonStyle(.glass).controlSize(.small) }
                }
            }
            if c.status == "Approving" && engine.conversation(c.convID)?.members.first(where: { $0.id == engine.me })?.role != .member {
                HStack {
                    Text("Marked paid — approve?").font(.caption)
                    Button("Approve") { answer(c, "Paid") }.buttonStyle(.glassProminent).controlSize(.small)
                    Button("Not paid", role: .destructive) { answer(c, "Due") }.buttonStyle(.glass).controlSize(.small)
                }
            }
            if c.status == "Reverting" && (isClient || (!c.convID.isEmpty && engine.conversation(c.convID)?.members.first { $0.id == engine.me }?.role != .member && c.subjectID.isEmpty)) {
                HStack {
                    Text("Move back to Due?").font(.caption)
                    Button("Approve") { answer(c, "Due") }.buttonStyle(.glassProminent).controlSize(.small)
                    Button("Keep Paid") { answer(c, "Paid") }.buttonStyle(.glass).controlSize(.small)
                }
            }
        }
        .swipeActions {
            if mine, let done = k.doneStatuses.first, c.status != done {
                // 15 Dec 2026: "Done" on a hearing used to close it at once, with no next date. It now opens the
                // hearing on Done, where "Create the next hearing" and the outcome are asked, like Adjourned.
                Button(done) {
                    if spec.module == "legal" && c.kind == "hearing" { doneFor = c }
                    else { var p = BizPayload(c); p.status = done; engine.saveBiz(p, convID: c.convID) }
                }.tint(.green)
            }
        }
    }

    /// Law: the next date in court, or "Next date awaited" when the last hearing is over and no new one is set —
    /// so a matter cannot quietly fall off the board (15 Dec 2026).
    @ViewBuilder
    private func nextDateCard(_ hearings: [BizRecord], canAdd: Bool, matter: BizRecord) -> some View {
        let today = Calendar.current.startOfDay(for: .now)
        let next = hearings.filter { $0.status == "Upcoming" && ($0.date ?? .distantPast) >= today }.min { ($0.date ?? .distantFuture) < ($1.date ?? .distantFuture) }
        let last = hearings.filter { ($0.date ?? .distantFuture) < today || $0.status != "Upcoming" }.max { ($0.date ?? .distantPast) < ($1.date ?? .distantPast) }
        Section {
            if let next, let d = next.date {
                Button { editing = next } label: {
                    Label { VStack(alignment: .leading, spacing: 2) {
                        Text("Next date: \(d.formatted(date: .abbreviated, time: .omitted))").font(.headline).foregroundStyle(Color.primary)
                        Text(next.title.isEmpty ? "Hearing" : next.title).font(.caption).foregroundStyle(.secondary)
                    } } icon: { Image(systemName: "calendar.badge.clock") }
                }
            } else {
                Button { if canAdd, let k = spec.children.first(where: { $0.id == "hearing" }) { adding = k } } label: {
                    Label { VStack(alignment: .leading, spacing: 2) {
                        Text("Next date awaited").font(.headline).foregroundStyle(.red)
                        Text(last?.date.map { "Last date \($0.formatted(date: .abbreviated, time: .omitted)) — tap to add the next date" } ?? "Tap to add the first hearing").font(.caption).foregroundStyle(.secondary)
                    } } icon: { Image(systemName: "calendar.badge.exclamationmark").foregroundStyle(.red) }
                }
            }
            // Every date of the matter on one sheet, oldest first: for the client or a senior (15 Dec 2026).
            if !hearings.isEmpty {
                ShareMenu(title: "Hearing history — \(matter.title)", text: { Self.historyText(matter, hearings) }, html: { Self.historyHTML(matter, hearings) },
                          label: "Hearing history (PDF)", module: "Law", icon: "building.columns.fill", colors: spec.colors)
            }
        }
        .lookRows()
    }

    private static func historyRows(_ hearings: [BizRecord]) -> [[String]] {
        hearings.sorted { ($0.date ?? .distantPast) < ($1.date ?? .distantPast) }.map { h in
            [h.date?.formatted(date: .abbreviated, time: .omitted) ?? "—", h.title.isEmpty ? "Hearing" : h.title, h.status, h.notes]
        }
    }
    private static func historyText(_ m: BizRecord, _ hearings: [BizRecord]) -> String {
        ([m.title, m.subtitle].filter { !$0.isEmpty } + [""] + historyRows(hearings).map { $0.filter { !$0.isEmpty }.joined(separator: " · ") }).joined(separator: "\n")
    }
    private static func historyHTML(_ m: BizRecord, _ hearings: [BizRecord]) -> String {
        let x = m.extra
        let head = [m.subtitle, x["Case number"].map { "Case no. " + $0 }, x["CNR"].map { "CNR " + $0 }, x["Court / bench"]].compactMap { $0 }.filter { !$0.isEmpty && $0 != "Case no. " && $0 != "CNR " }
        return "<p><b>\(PDFMaker.esc(m.title))</b><br>\(head.map(PDFMaker.esc).joined(separator: " · "))</p>"
            + "<table><tr><th>Date</th><th>Purpose</th><th>Status</th><th>What happened / next step</th></tr>"
            + historyRows(hearings).map { "<tr>" + $0.map { "<td>\(PDFMaker.esc($0))</td>" }.joined() + "</tr>" }.joined() + "</table>"
    }

    private func moveCase(_ r: BizRecord, to id: String) {
        var p = BizPayload(r); var x = r.extra; x["company"] = id; p.extra = x; p.at = .now
        engine.saveBiz(p, convID: r.convID); Haptics.success()
    }

    private func answer(_ c: BizRecord, _ status: String) {
        var p = BizPayload(c); p.status = status; p.at = .now
        engine.saveBiz(p, convID: c.convID)
        Haptics.success()
    }

    private func header(_ r: BizRecord, mine: Bool, balance: Double) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    AvatarView(name: r.title, size: 48)
                    VStack(alignment: .leading) {
                        Text(r.title).font(.title3.bold())
                        if !r.subtitle.isEmpty { Text(r.subtitle).font(.caption).foregroundStyle(look.textSecondary) }
                        if !r.status.isEmpty { Text(LocalizedStringKey(r.status)).font(.caption.bold()) }
                    }
                    Spacer()
                    if !r.phone.isEmpty, let url = URL(string: "tel:" + r.phone.filter { $0.isNumber || $0 == "+" }) {
                        Link(destination: url) { Image(systemName: "phone.fill").font(.title3) }
                    }
                }
                if r.amount != 0 && spec.module == "rent" { Text("Monthly rent \(BizSpecs.money(r.amount))").font(.caption) }
                if let d = r.due { Text("Next due \(d.formatted(date: .abbreviated, time: .omitted))").font(.caption) }
                if !r.notes.isEmpty { Text(r.notes).font(.caption).foregroundStyle(look.textSecondary) }
                if balance != 0 {
                    Text("\(spec.balanceLabel): \(BizSpecs.money(balance))").font(.headline).foregroundStyle(balance > 0 ? .orange : .green)
                }
                if !mine { Text("Managed by \(engine.name(of: r.ownerID))").font(.caption).foregroundStyle(look.textSecondary) }
                else if !r.subjectID.isEmpty { Label("Shared with \(engine.name(of: r.subjectID)) — they see these records", systemImage: "link").font(.caption) }
            }
        }
        .lookRows()
    }

    @ViewBuilder
    private func actions(_ r: BizRecord, balance: Double) -> some View {
        Section {
            if balance > 0 && ["khata", "tuition", "rent", "legal", "clinic"].contains(spec.module) {
                Button("Ask for payment", systemImage: Currency.icon(".circle")) { askPayment(r, balance) }
                TextField("Your UPI ID (for payment links)", text: $upi).textInputAutocapitalization(.never).font(.caption)
            }
            Button("Share statement (PDF)", systemImage: "doc.richtext") {
                if let url = PDFMaker.make(title: "\(spec.title) — \(r.title)", bodyHTML: statementHTML(r, balance), fileName: "\(r.title) statement", module: spec.title, icon: spec.icon, colors: spec.colors, charts: PDFCharts.bizStatement(spec, children: children)) {
                    shareItems = ShareItems(items: [url])
                }
            }
            if r.subjectID.isEmpty && r.convID.isEmpty && (spec.parent?.linkable ?? false) {
                if spec.module == "travel" || spec.module == "kids" {
                    Button("Share with a chat or group", systemImage: "person.3") { sharingChat = true }
                }
                if spec.module != "travel" {
                    Button("Link iTeam contact (they see their records)", systemImage: "link") { linking = true }
                }
            }
            Button("Edit", systemImage: "pencil") { editParent = true }
            Button("Delete", systemImage: "trash", role: .destructive) { confirmDelete = true }
        }
        .lookRows()
    }

    private func askPayment(_ r: BizRecord, _ amount: Double) {
        var text = "Hi \(r.title), a gentle reminder: \(BizSpecs.money(amount)) is pending (\(spec.title))."
        let id = upi.trimmingCharacters(in: .whitespaces)
        if !id.isEmpty {
            let name = engine.myName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
            text += "\nPay by UPI: upi://pay?pa=\(id)&pn=\(name)&am=\(amount.wholeText)&cu=INR"
        }
        if !r.convID.isEmpty, let conv = engine.conversation(r.convID) {
            engine.sendText(text, in: conv)
            Haptics.success()
        } else {
            shareItems = ShareItems(items: [text])
        }
    }

    private func statementHTML(_ r: BizRecord, _ balance: Double) -> String {
        func e(_ s: String) -> String { PDFMaker.esc(s) }
        var h = "<h2>\(e(r.title))</h2><p>\(e(r.subtitle))</p><table border='1' cellpadding='5' style='border-collapse:collapse;width:100%'><tr><th>Type</th><th>Details</th><th>Date</th><th>Amount</th><th>Status</th></tr>"
        // Legal: the statement is the client's copy — no discussion, no non-recoverable expenses; fees and expenses kept apart.
        let rows = spec.module == "legal" ? children.filter { $0.kind != "comment" && LegalMoney.clientCanSee($0) } : Array(children)
        for c in rows.sorted(by: { ($0.date ?? $0.due ?? $0.createdAt) < ($1.date ?? $1.due ?? $1.createdAt) }) {
            let d = (c.date ?? c.due).map { $0.formatted(date: .abbreviated, time: .omitted) } ?? ""
            h += "<tr><td>\(e(spec.kind(c.kind)?.label ?? c.kind))</td><td>\(e([c.title, c.subtitle, c.notes].filter { !$0.isEmpty }.joined(separator: " · ")))</td><td>\(d)</td><td>\(c.amount != 0 ? BizSpecs.money(c.amount) : "")</td><td>\(e(c.status))</td></tr>"
        }
        h += "</table>"
        if spec.module == "legal" {
            let t = LegalMoney.totals(rows)
            h += "<table><tr><td>Fees due</td><td>\(BizSpecs.money(t.feesDue))</td></tr><tr><td>Expenses to recover</td><td>\(BizSpecs.money(t.toRecover))</td></tr>"
            h += "<tr><td><b>Total due from client</b></td><td><b>\(BizSpecs.money(t.totalDue))</b></td></tr><tr><td>Received</td><td>\(BizSpecs.money(t.feesPaid + t.recovered))</td></tr></table>"
        } else if balance != 0 { h += "<h3>\(e(spec.balanceLabel)): \(BizSpecs.money(balance))</h3>" }
        h += "<p style='color:#888'>Prepared by \(e(engine.myName)) on \(Date.now.formatted(date: .long, time: .omitted)) with iTeam</p>"
        return h
    }
}

private struct KindBox: Identifiable {
    let kind: BizKind
    var id: String { kind.id }
}

/// Pick the iTeam contact this person record belongs to.
struct BizLinkContact: View {
    let record: BizRecord
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    var body: some View {
        List(contacts) { c in
            Button { engine.linkBiz(record, to: c); dismiss() } label: {
                HStack { AvatarView(name: c.name, imageData: c.avatar, size: 32); Text(c.name).foregroundStyle(Color.primary) }
            }
        }
        .navigationTitle("Link contact")
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
    }
}

struct BizLinkChat: View {
    let record: BizRecord
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<Conversation> { !$0.left && !$0.isDemo }, sort: \Conversation.lastActivity, order: .reverse) private var chats: [Conversation]
    var body: some View {
        List(chats) { c in
            Button { engine.linkBiz(record, toChat: c); dismiss() } label: {
                HStack { AvatarView(name: c.title, imageData: c.avatar, size: 32, isGroup: c.isGroup); Text(c.title).foregroundStyle(Color.primary) }
            }
        }
        .navigationTitle("Share with")
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
    }
}

/// Deleted records are never erased: they stay here, marked who deleted them and when.
struct BizArchiveView: View {
    let spec: BizSpec
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<BizRecord> { $0.deleted }, sort: \BizRecord.updatedAt, order: .reverse) private var deleted: [BizRecord]
    @Query(sort: \BizRecord.title) private var everything: [BizRecord]

    var body: some View {
        let list = deleted.filter { $0.module == spec.module && ($0.ownerID == engine.me || $0.subjectID == engine.me || !$0.convID.isEmpty) }
        List {
            if list.isEmpty { Text("Nothing deleted.").foregroundStyle(.secondary) }
            ForEach(list) { r in
                VStack(alignment: .leading, spacing: 3) {
                    BizRow(record: r, spec: spec, showParent: true)
                    Text("Deleted by \(r.deletedBy.isEmpty ? engine.name(of: r.ownerID) : (r.deletedBy == engine.me ? "you" : engine.name(of: r.deletedBy))) · \(r.updatedAt.formatted(date: .abbreviated, time: .shortened))")
                        .font(.caption2).foregroundStyle(.red)
                }
            }
        }
        .navigationTitle("Archive")
        .toolbar { Button("Done") { dismiss() } }
    }
}

// MARK: - Editor

struct BizEditor: View {
    let spec: BizSpec
    let kind: BizKind
    let parent: BizRecord?
    let existing: BizRecord?
    /// Opened from a "Done" shortcut: the form starts on this status, so a hearing still asks for its next date.
    var presetStatus: String? = nil
    /// Law (17 Dec 2026): words the notes start with ("Order passed: ") and whether saving also closes the case.
    var presetNotes: String = ""
    var closesParent = false
    /// A new record that starts with some boxes filled (Library: the ISBN that was just scanned).
    var presetExtra: [String: String] = [:]
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var subtitle = ""
    @State private var phone = ""
    @State private var amount = ""
    @State private var date = Date.now
    @State private var due = Date.now.addingTimeInterval(7 * 86400)
    @State private var status = ""
    @State private var notes = ""
    @State private var files: [AttachmentRef] = []
    @State private var uploads: [String: String] = [:]
    @State private var extra: [String: String] = [:]
    @State private var linkTo = ""
    @State private var nextOn = true
    @State private var nextDate = Date.now.addingTimeInterval(14 * 86400)
    @State private var photoPicks: [PhotosPickerItem] = []
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]

    var body: some View {
        Form {
            if spec.module == "grievance", let r = existing, !r.deleted { GrievanceTransferSection(record: r) { dismiss() } }
            AIScanSection(spec: scanSpec, onApply: applyScan)
            NotifyTeamSection()
            // 21 Dec 2026: a trip belongs to me (Personal) or to one of my companies; its money goes to that book.
            if spec.module == "travel" && parent == nil { WhoseSection(company: Binding(get: { extra["company"] ?? "" }, set: { extra["company"] = $0 })) }
            if spec.module == "legal" && kind.id == "case" {
                // With Law Pro the court has its own box; without it, the court shares the "Court & case no." box.
                CourtPickSection(court: kind.extras.contains("Court / bench") ? Binding(get: { extra["Court / bench"] ?? "" }, set: { extra["Court / bench"] = $0 }) : $subtitle)
            }
            if spec.module == "library" && kind.id == "book" { BookScanSection(title: $title, author: $subtitle, notes: $notes, extra: $extra, autoISBN: existing == nil ? (presetExtra["ISBN"] ?? "") : "") }
            if isStudent && canAll { StudentPlacementSection(extra: $extra, subtitle: $subtitle, status: $status, isNew: existing == nil) }
            if existing == nil && parent == nil && kind.linkable && canAll {
                Section {
                    Picker("Pick an iTeam user", selection: $linkTo) {
                        Text("Not on iTeam / later").tag("")
                        ForEach(contacts.filter { !$0.userID.hasPrefix("demo_") }, id: \.userID) { c in Text(c.name).tag(c.userID) }
                    }
                    if linkTo.isEmpty {
                        PersonPickerMenu(title: extra["personID"].map { _ in "Change person" } ?? "Not on iTeam? Pick from People") { person, id, name in
                            extra["personID"] = id
                            if title.trimmingCharacters(in: .whitespaces).isEmpty || title == extra["personName"] { title = name }
                            extra["personName"] = name
                            if let ph = person?.phone, !ph.isEmpty, phone.isEmpty { phone = ph }
                        }
                        if let n = extra["personName"] { Label("Filed under \(n) (People)", systemImage: "person.crop.rectangle").font(.caption) }
                    }
                } footer: {
                    Text("A linked \(spec.clientWord) sees only their own records and gets notifications — they never pay for the module. Not on iTeam yet? Pick them from People — when they join and accept, these records are shared with them.")
                }
            }
            Section(kind.label) {
                if !canAll { Text("You are the class teacher: you can fill the details the school chose for teachers.").font(.caption).foregroundStyle(.secondary) }
                if canAll { ForEach(kind.fields, id: \.key.rawValue) { f in field(f) } }
                ForEach(kind.extras.filter { canAll || teacherFields.contains($0) }, id: \.self) { label in
                    TextField(label, text: Binding(get: { extra[label] ?? "" }, set: { extra[label] = $0 }))
                        .keyboardType(label.contains("%") ? .decimalPad : .default)
                }
                // 19 Dec 2026: the school's own extra student / fee details (its set-up → Your own fields).
                ForEach(schoolCustom.filter { canAll || teacherFields.contains($0) }, id: \.self) { label in
                    TextField(label, text: Binding(get: { extra[label] ?? "" }, set: { extra[label] = $0 }))
                }
                if existing?.status == "Approving" {
                    Label("Paid — waiting for a group admin to approve", systemImage: "hourglass").font(.caption).foregroundStyle(.orange)
                }
                if existing?.status == "Reverting" {
                    Label("Waiting for approval to move back to Due", systemImage: "hourglass").font(.caption).foregroundStyle(.orange)
                }
            }
            if spec.module == "legal" && kind.id == "hearing" && status == "Upcoming" {
                let others = LawRead.sameDay(date, notMatter: parent?.id ?? existing?.parentID ?? "", ctx: engine.context)
                if !others.isEmpty {
                    Section {
                        Label("You also have \(others.count) other hearing\(others.count == 1 ? "" : "s") on this day:", systemImage: "exclamationmark.triangle.fill").font(.footnote.bold()).foregroundStyle(.orange)
                        ForEach(others, id: \.self) { Text($0).font(.footnote) }
                    } footer: { Text("Only a warning: check the courts and times, or ask a colleague on the case team to appear.") }
                }
            }
            if hearingDone {
                Section {
                    Toggle("Create the next hearing", isOn: $nextOn)
                    if nextOn {
                        DatePicker("Next date", selection: $nextDate, displayedComponents: [.date])
                        HolidayWarning(date: nextDate)
                    }
                } header: { Text("Next date") } footer: {
                    Text("Write what happened above. The next hearing is added with that as its last outcome.")
                }
            }
            if spec.module == "legal" && kind.id == "order" && existing == nil {
                Section { EmptyView() } footer: { Text("Attach the order paper below. On Save it is also filed under Documents → Orders & judgments, and everyone on the case is told.") }
            }
            Section("Attachments (receipt, bill, order, draft, agreement, photos)") {
                // 23 Dec 2026: an attachment opens on tap and can be shared (the rows were plain labels). Swipe still removes it.
                ForEach(files) { f in
                    HStack {
                        Button { DocOpen.open(f) } label: { Label(f.name, systemImage: f.kind == "image" ? "photo" : f.kind == "video" ? "video" : "doc") }
                            .buttonStyle(.borderless)
                        Spacer()
                        Button { DocOpen.share(f) } label: { Image(systemName: "square.and.arrow.up") }.buttonStyle(.borderless)
                    }
                }
                .onDelete { files.remove(atOffsets: $0) }
                PhotosPicker(selection: $photoPicks, maxSelectionCount: 10, matching: .any(of: [.images, .videos])) {
                    Label("Add photos or videos", systemImage: "photo.on.rectangle")
                }
                Button("Add a document (PDF…)", systemImage: "doc.badge.plus") {
                    Presenter.file(types: [.pdf, .image, .data]) { url in
                        if let p = try? Attachments.prepareFile(url) { files.append(p.ref); uploads[p.upload.0] = p.upload.1 }
                    }
                }
                if Presenter.hasCamera {
                    Button("Take a photo", systemImage: "camera") {
                        Presenter.camera { img in
                            if let d = img.jpegData(compressionQuality: 0.85), let p = try? Attachments.prepareImage(d) { files.append(p.ref); uploads[p.upload.0] = p.upload.1 }
                        }
                    }
                }
            }
        }
        .onChange(of: photoPicks) { _, items in
            guard !items.isEmpty else { return }
            Task { @MainActor in
                for item in items {
                    if item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }), let m = try? await item.loadTransferable(type: MovieFile.self),
                       let p = try? await VideoPrep.prepare(m.url, maxSeconds: 180) { files.append(p.ref); uploads[p.upload.0] = p.upload.1 }
                    else if let d = try? await item.loadTransferable(type: Data.self), let p = try? Attachments.prepareImage(d) { files.append(p.ref); uploads[p.upload.0] = p.upload.1 }
                }
                photoPicks = []
            }
        }
        .navigationTitle(existing == nil ? "New \(kind.label.lowercased())" : "Edit")
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) { Button("Save") { save() }.disabled(!valid) }
        }
        .onAppear(perform: load)
    }

    private var valid: Bool {
        if kind.fields.contains(where: { $0.key == .title }) && kind.fields.first?.key == .title { return !title.trimmingCharacters(in: .whitespaces).isEmpty }
        if kind.fields.contains(where: { $0.key == .amount }) && kind.sign != 0 { return Double(amount) != nil }
        return true
    }

    @ViewBuilder
    private func field(_ f: BizField) -> some View {
        switch f.key {
        case .title:
            TextField(f.label, text: $title)
            // Law: what the date is for, one tap (15 Dec 2026). Typing something else still works.
            if spec.module == "legal" && kind.id == "hearing" {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        ForEach(LawRead.purposes, id: \.self) { p in
                            Button(LocalizedStringKey(p)) { title = p }.buttonStyle(.bordered).controlSize(.small).tint(title == p ? .accentColor : .secondary)
                        }
                    }
                }
            }
        case .subtitle:
            if f.options.isEmpty { TextField(f.label, text: $subtitle) }
            else { Picker(f.label, selection: $subtitle) { ForEach(f.options, id: \.self) { Text(LocalizedStringKey($0)).tag($0) } } }
        case .phone: TextField(f.label, text: $phone).keyboardType(.phonePad)
        case .amount: TextField(f.label + " (" + Currency.symbol.trimmingCharacters(in: .whitespaces) + ")", text: $amount).keyboardType(.decimalPad)
        case .date:
            DatePicker(f.label, selection: $date, displayedComponents: f.label.lowercased().contains("time") ? [.hourAndMinute] : (kind.statuses.isEmpty ? [.date] : [.date, .hourAndMinute]))
            if checksHolidays { HolidayWarning(date: date) }
        case .due:
            DatePicker(f.label, selection: $due, displayedComponents: [.date])
            if checksHolidays { HolidayWarning(date: due) }
        case .status: Picker(f.label, selection: $status) { ForEach(kind.statuses, id: \.self) { Text(LocalizedStringKey($0)).tag($0) } }
        case .notes: TextField(f.label, text: $notes, axis: .vertical).lineLimit(2...6)
        }
    }

    /// Hearings, appointments and classes warn when the day is a holiday or weekend.
    private var checksHolidays: Bool {
        ["hearing", "appointment", "event", "timetable", "vet", "deadline"].contains(kind.id) || (spec.module == "legal" && kind.id == "case")
    }

    /// A legal hearing being marked Done / Adjourned (not one that was already closed).
    private var hearingDone: Bool {
        spec.module == "legal" && kind.id == "hearing" && ["Done", "Adjourned"].contains(status) && !["Done", "Adjourned"].contains(existing?.status ?? "")
    }

    private var scanSpec: ScanSpec {
        var fs: [ScanField] = kind.fields.map { f in
            switch f.key {
            case .title: return .text("title", f.label)
            case .subtitle: return f.options.isEmpty ? .text("subtitle", f.label) : .choice("subtitle", f.label, f.options)
            case .phone: return .phone("phone", f.label)
            case .amount: return .money("amount", f.label)
            case .date: return .date("date", f.label)
            case .due: return .date("due", f.label)
            case .status: return .choice("status", f.label, kind.statuses)
            case .notes: return .long("notes", f.label)
            }
        }
        fs += kind.extras.map { .text("x:" + $0, $0) }
        return ScanSpec(title: BizScan.title(spec, kind), what: BizScan.what(spec, kind), fields: fs, hint: BizScan.hint(spec, kind))
    }

    private func applyScan(_ o: ScanOutput) {
        if let v = o.str("title") { title = v }
        if let v = o.str("subtitle") { subtitle = v }
        if let v = o.str("phone") { phone = v }
        if let v = o.amountText("amount") { amount = v }
        if let v = o.date("date") { date = v }
        if let v = o.date("due") { due = v }
        if let v = o.str("status"), kind.statuses.contains(v) { status = v }
        if let v = o.str("notes") { notes = notes.isEmpty ? v : notes + "\n" + v }
        for x in kind.extras { if let v = o.str("x:" + x) { extra[x] = v } }
        for p in o.files { files.append(p.ref); uploads[p.upload.0] = p.upload.1 }
    }

    private func load() {
        status = kind.statuses.first ?? ""
        if let opt = kind.fields.first(where: { $0.key == .subtitle && !$0.options.isEmpty })?.options.first { subtitle = opt }
        if let p = parent, kind.id == "charge", p.amount > 0 { amount = p.amount.wholeText }
        guard let r = existing else { extra = presetExtra; return }
        title = r.title; subtitle = r.subtitle; phone = r.phone; notes = r.notes
        amount = r.amount == 0 ? "" : (r.amount.rounded() == r.amount ? r.amount.wholeText : String(r.amount))
        if let d = r.date { date = d }
        if let d = r.due { due = d }
        if !r.status.isEmpty { status = r.status }
        if let presetStatus { status = presetStatus }
        if !presetNotes.isEmpty { notes = presetNotes + (notes.isEmpty ? "" : "\n" + notes) }
        if closesParent { nextOn = false }
        files = r.files; extra = r.extra
    }

    private var isStudent: Bool { spec.module == "admissions" && kind.id == "applicant" }
    /// School: a class teacher (not the owner or an admin) fills only the details the school chose.
    private var canAll: Bool { !isStudent || engine.schoolCanEditAll(existing) }
    private var teacherFields: [String] { existing.flatMap { engine.schoolOf($0).0?.allowed } ?? SchoolKeys.defaultTeacherFields }

    private var schoolCustom: [String] {
        guard spec.module == "admissions" else { return [] }
        let cid = kind.id == "applicant" ? (extra["company"] ?? "") : (parent?.extra["company"] ?? "")
        guard let sc = engine.attRecord(cid)?.company.school else { return [] }
        let l = kind.id == "applicant" ? (sc.studentFields ?? []) : ["fee", "payment"].contains(kind.id) ? (sc.feeFields ?? []) : []
        return l.filter { !$0.isEmpty && !kind.extras.contains($0) }
    }

    private func save() {
        let keys = Set(kind.fields.map(\.key))
        let r = existing
        var p = BizPayload(r ?? BizRecord(id: spec.module.prefix(1) + "_" + UUID().uuidString))
        p.module = spec.module
        p.kind = kind.id
        p.parentID = parent?.id ?? r?.parentID ?? ""
        p.subjectID = parent?.subjectID ?? r?.subjectID ?? ""
        p.title = title.trimmingCharacters(in: .whitespaces)
        p.subtitle = subtitle; p.phone = phone; p.notes = notes
        p.amount = Double(amount.replacingOccurrences(of: ",", with: "")) ?? 0
        p.date = keys.contains(.date) ? date : nil
        p.due = keys.contains(.due) ? due : nil
        p.status = keys.contains(.status) ? (existing?.status == "Reverting" && status == "Reverting" ? "Reverting" : status) : ""
        p.files = files; p.extra = extra
        // A new vendor or purchase belongs to the company chosen at the top of the module.
        if !canAll, let r { var e = r.extra; for k in teacherFields { e[k] = extra[k] }; p.extra = e }
        if r == nil, parent == nil, BizCompany.modules.contains(spec.module), !(isStudent && !(extra["company"] ?? "").isEmpty) {
            // With "All companies" showing (Legal), a new matter starts as Personal; move it from its row menu.
            let all = UserDefaults.standard.object(forKey: "biz.allCompanies." + spec.module) as? Bool ?? (spec.module == "legal")
            var x = extra; x["company"] = all ? "" : (UserDefaults.standard.string(forKey: "activeCompanyID") ?? ""); p.extra = x
        }
        p.at = .now
        var conv = parent?.convID ?? r?.convID ?? ""
        var classGroup = false
        if isStudent {
            let g = engine.schoolConv(p.extra, fallback: conv)
            classGroup = engine.conversation(g)?.isGroup == true
            conv = g
            // In a class group the linked parent gets copies (no move to a direct chat).
            if classGroup && existing == nil && !linkTo.isEmpty { p.subjectID = linkTo }
        }
        engine.saveBiz(p, convID: conv, uploads: uploads)
        // Order passed, case closed: the matter is disposed in the same step.
        if closesParent, let m = parent, let done = spec.parent?.doneStatuses.first, m.status != done {
            var q = BizPayload(m); q.status = done; q.at = .now
            engine.saveBiz(q, convID: m.convID)
        }
        if hearingDone && nextOn {
            var n = BizPayload(BizRecord(id: spec.module.prefix(1) + "_" + UUID().uuidString))
            n.module = spec.module; n.kind = kind.id; n.parentID = p.parentID; n.subjectID = p.subjectID
            n.title = p.title; n.date = nextDate; n.status = "Upcoming"
            let last = "Last hearing \(date.formatted(date: .abbreviated, time: .omitted)) (\(status))" + (notes.isEmpty ? "" : ": " + notes)
            n.notes = last; n.at = .now
            engine.saveBiz(n, convID: parent?.convID ?? r?.convID ?? "")
        }
        // Law: the paper attached to a new Order is filed under Documents → "Orders & judgments" in the same step,
        // which also tells the matter's chat (the team, and the client when the matter is in the client's chat).
        if spec.module == "legal", kind.id == "order", existing == nil, let m = parent {
            let name = "Order " + date.formatted(date: .abbreviated, time: .omitted) + (p.title.isEmpty ? "" : " — " + p.title)
            for (i, f) in files.enumerated() {
                engine.docSave(nil, module: "legal", recordID: m.id, recordOwner: m.ownerID, convID: m.convID, title: files.count > 1 ? "\(name) (\(i + 1))" : name,
                               folder: "Orders & judgments", date: date, notes: notes, ref: f, linkedID: p.id)
            }
        }
        if spec.module == "petcare" { engine.petBridge(p) }
        if spec.module == "kids" { engine.kidsBridge(p) }
        if spec.module == "vendors" && kind.id == "contract" { engine.vendorRenewalBridge(p, vendor: parent?.title ?? "") }
        if existing == nil, !linkTo.isEmpty, !classGroup, let c = engine.contact(linkTo),
           let rec = try? engine.context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == p.id })).first {
            engine.linkBiz(rec, to: c)
        }
        Haptics.success()
        dismiss()
    }
}

// MARK: - Demo

@MainActor
enum BizDemo {
    static func create(_ spec: BizSpec, engine: SyncEngine) {
        func add(_ kind: String, parent: String = "", title: String = "", subtitle: String = "", amount: Double = 0,
                 date: Date? = nil, due: Date? = nil, status: String = "", notes: String = "") -> String {
            let r = BizRecord(id: spec.module.prefix(1) + "_demo_" + UUID().uuidString)
            var p = BizPayload(r)
            p.module = spec.module; p.kind = kind; p.parentID = parent; p.title = title; p.subtitle = subtitle
            p.amount = amount; p.date = date; p.due = due; p.status = status; p.notes = notes
            engine.saveBiz(p, convID: "")
            return p.id
        }
        let day: (Int) -> Date = { Date.now.addingTimeInterval(Double($0) * 86400) }
        switch spec.module {
        case "khata":
            let c = add("customer", title: "Ramesh (demo)")
            _ = add("gave", parent: c, amount: 850, date: day(-6), notes: "Rice 5 kg, oil")
            _ = add("gave", parent: c, amount: 320, date: day(-2), notes: "Milk, bread")
            _ = add("got", parent: c, subtitle: "UPI", amount: 500, date: day(-1))
        case "tuition":
            let s = add("student", title: "Aarav (demo)", subtitle: "Class 8 · Maths")
            _ = add("attendance", parent: s, date: day(0), status: "Present")
            _ = add("fee", parent: s, title: "December", amount: 1500, due: day(5), status: "Due")
            _ = add("homework", parent: s, title: "Algebra ex. 4.2", due: day(2), status: "Assigned")
        case "rent":
            let t = add("tenant", title: "Mehta family (demo)", subtitle: "Flat 302", amount: 18000, due: day(10))
            _ = add("charge", parent: t, title: "Rent December", amount: 18000, due: day(10), status: "Due")
            _ = add("issue", parent: t, title: "Kitchen tap leaking", date: day(-1), status: "Open")
        case "legal":
            let m = add("case", title: "Patil vs. Shinde (demo)", subtitle: "Civil Court Thane · RCS 123/2025", status: "Pending")
            _ = add("hearing", parent: m, title: "Evidence", date: day(3), status: "Upcoming")
            _ = add("update", parent: m, title: "Written statement filed", date: day(-4))
            _ = add("fee", parent: m, title: "Appearance fee", amount: 5000, due: day(7), status: "Due")
        case "clinic":
            let p = add("patient", title: "Sunita (demo)", subtitle: "54 · F")
            _ = add("appointment", parent: p, title: "BP review", date: day(1), status: "Booked")
            _ = add("visit", parent: p, title: "Headache", date: day(-7), notes: "BP 150/95, advised low salt")
        case "kids":
            let k = add("child", title: "Riya (demo)", subtitle: "Class 3 · St. Mary's")
            _ = add("vaccine", parent: k, title: "Typhoid booster", due: day(12), status: "Due")
            _ = add("event", parent: k, title: "Parent-teacher meeting", date: day(4), status: "Upcoming")
            _ = add("timetable", parent: k, title: "Swimming", subtitle: "Saturday", notes: "7 AM, club pool")
        case "admissions":
            let a = add("applicant", title: "Aarav Patil (demo)", subtitle: "Class 5", date: day(-5), status: "Documents pending", notes: "Walk-in enquiry")
            _ = add("followup", parent: a, title: "Call about test date", date: day(1), status: "Planned")
            _ = add("document", parent: a, title: "Leaving certificate", status: "Pending")
            _ = add("fee", parent: a, title: "Admission fee", amount: 15000, due: day(7), status: "Due")
        case "vendors":
            let v = add("vendor", title: "Cool Air AMC (demo)", subtitle: "AMC / service")
            _ = add("contract", parent: v, title: "AC AMC — 6 units", amount: 18000, date: day(-340), due: day(25), status: "Active")
            _ = add("bill", parent: v, title: "Bill 1042 — gas refill", amount: 2400, due: day(3), status: "Due")
        case "procurement":
            let r = add("request", title: "20 office chairs (demo)", subtitle: "Admin", amount: 90000, due: day(14), status: "Waiting for approval")
            _ = add("quote", parent: r, title: "Ergo Seating", amount: 84000, date: day(-1), status: "Received", notes: "Delivery 7 days, 2-year warranty")
            _ = add("quote", parent: r, title: "Comfy Furniture", amount: 79500, date: day(-1), status: "Received", notes: "Delivery 15 days, 1-year warranty")
        case "home":
            let h = add("house", title: "My flat (demo)", subtitle: "Dadar, Mumbai")
            _ = add("utility", parent: h, title: "Electricity — Nov", subtitle: "Electricity", amount: 2350, due: day(5), status: "Due")
            _ = add("appliance", parent: h, title: "Split AC (bedroom)", subtitle: "Daikin 1.5 T", amount: 42000, date: day(-300), due: day(65))
        case "lostfound":
            _ = add("item", title: "Black wallet (demo)", subtitle: "Lost", date: day(-1), status: "Searching", notes: "Near the gym lift, brown inside")
        case "research":
            _ = add("source", title: "Supreme Court judgment on trust property (demo)", subtitle: "Judgment / case law", date: day(-3), status: "To read", notes: "Citation, para 12–18")
            _ = add("finding", title: "Charity Commissioner approval needed for sale (demo)", date: day(-1), notes: "Section 36 — check the 2023 amendment")
        case "grievance":
            _ = add("grievance", title: "Overtime not counted (demo)", subtitle: "Payment / salary", date: day(-2), status: "Open", notes: "Sunday site visit not added to attendance")
        default:
            _ = add("bill", title: "Electricity (demo)", amount: 1240, due: day(4), status: "Due", notes: "Consumer no. 0001")
            _ = add("bill", title: "Car insurance (demo)", amount: 9800, due: day(25), status: "Due")
        }
    }
}


/// Read-only view of a record for the client / team: details, attachments, and the e-Vakalatnama PDF.
struct BizRecordViewer: View {
    let record: BizRecord
    let spec: BizSpec
    @EnvironmentObject var engine: SyncEngine
    @State private var shareItems: ShareItems?
    var body: some View {
        List {
            Section {
                Text(record.title).font(.headline)
                if !record.subtitle.isEmpty { Text(record.subtitle) }
                if let d = record.date ?? record.due { LabeledContent("Date", value: d.formatted(date: .abbreviated, time: .shortened)) }
                if record.amount != 0 { LabeledContent("Amount", value: BizSpecs.money(record.amount)) }
                if !record.status.isEmpty { LabeledContent("Status", value: record.status) }
                if !record.notes.isEmpty { Text(record.notes) }
                Text("Managed by \(engine.name(of: record.ownerID))").font(.caption).foregroundStyle(.secondary)
            }
            if !record.files.isEmpty { Section("Attachments") { BizFilesList(files: record.files) } }
            if record.kind == "vakalat" && record.status == "Signed" {
                Button("e-Vakalatnama record (PDF)", systemImage: "signature") {
                    if let u = PDFMaker.make(title: "e-Vakalatnama — client consent", bodyHTML: BizVakalat.html(record, engine: engine), fileName: "e-Vakalatnama",
                                             module: spec.title, icon: "signature", colors: spec.colors) { shareItems = ShareItems(items: [u]) }
                }
            }
        }
        .navigationTitle(spec.kind(record.kind)?.label ?? "Record")
        .navigationBarTitleDisplayMode(.inline)
        .shareSheet($shareItems)
    }
}

/// Tappable attachments (opens the file).
struct BizFilesList: View {
    let files: [AttachmentRef]
    @State private var error: String?
    var body: some View {
        ForEach(files) { f in
            HStack {
                Button { DocOpen.open(f) } label: { Label(f.name, systemImage: f.kind == "image" ? "photo" : f.kind == "video" ? "video" : "doc") }
                    .buttonStyle(.borderless)
                Spacer()
                Button { DocOpen.share(f) } label: { Image(systemName: "square.and.arrow.up") }.buttonStyle(.borderless)
            }
        }
        if let error { Text(error).font(.caption).foregroundStyle(.red) }
    }
}

@MainActor
enum BizVakalat {
    static func html(_ r: BizRecord, engine: SyncEngine) -> String {
        let e = PDFMaker.esc
        return """
        <p><b>Court & matter:</b> \(e(r.title))</p>
        <p><b>Advocate(s) / terms:</b> \(e(r.notes))</p>
        <p><b>Advocate (iTeam):</b> \(e(engine.name(of: r.ownerID)))</p>
        <p><b>Client (iTeam):</b> \(e(engine.name(of: r.subjectID)))</p>
        <p><b>Requested:</b> \((r.date ?? r.createdAt).formatted(date: .long, time: .shortened)) · <b>Signed by the client in iTeam:</b> \(r.updatedAt.formatted(date: .long, time: .shortened))</p>
        <p class="muted">This is a record of the client's consent given inside iTeam (end-to-end encrypted, signed with the client's iTeam key). It is not an official court e-filing Vakalatnama; file the official form where the court requires it.</p>
        """
    }
}


// MARK: - Scan & fill wording per module

enum BizScan {
    static func title(_ spec: BizSpec, _ k: BizKind) -> String {
        switch (spec.module, k.id) {
        case ("legal", "case"): "Scan a case paper to add the matter"
        case ("legal", "hearing"): "Scan the order / cause list"
        case ("legal", "vakalat"): "Scan a vakalatnama"
        case ("clinic", "patient"), ("clinic", "visit"): "Scan a prescription or report"
        case ("kids", "vaccine"), ("petcare", "vaccine"): "Scan the vaccination card"
        case ("travel", "booking"), ("travel", "trip"): "Scan a ticket or booking"
        case (_, "fee"), (_, "bill"), (_, "charge"), (_, "payment"), (_, "got"), (_, "gave"), (_, "expense"): "Scan a bill or receipt"
        default: "Scan a paper to fill this"
        }
    }

    static func what(_ spec: BizSpec, _ k: BizKind) -> String {
        switch spec.module {
        case "legal":
            switch k.id {
            case "case": "an Indian court or legal paper: petition, plaint, FIR, notice, order, case status print or cause list"
            case "hearing": "a court order, roznama, case status print or cause list showing a hearing"
            case "vakalat": "a vakalatnama (advocate's authority signed by the client)"
            default: "an Indian legal paper"
            }
        case "clinic": k.id == "bill" ? "a medical bill or receipt" : "a doctor's prescription, lab report or patient form"
        case "kids": k.id == "vaccine" ? "a child's vaccination card" : k.id == "fee" ? "a school fee receipt or circular" : "a school circular, timetable or notice"
        case "travel": "a flight/train/bus ticket, boarding pass, hotel booking or itinerary"
        case "petcare": "a vet prescription, pet vaccination card or pet record"
        case "bills": "a utility bill, insurance or subscription renewal notice"
        case "rent": "a rent agreement, rent receipt, maintenance bill or property paper"
        case "tuition": "an admission form, fee receipt or class timetable"
        case "admissions": "a school/college admission or enquiry form, marksheet, leaving certificate or fee receipt"
        case "vendors": "a vendor quotation, rate card, contract/AMC, work order, delivery challan or bill"
        case "procurement": "a purchase requisition, supplier quotation, purchase order, delivery challan/GRN or supplier bill"
        case "home": "a utility bill (electricity, water, gas, internet), society maintenance bill, appliance invoice/warranty card or insurance policy"
        case "lostfound": "a photo or notice about a lost or found item"
        case "grievance": "a written complaint or letter"
        case "research": "an article, page, judgment or notes to turn into a source or finding"
        default: "a bill, receipt or record"
        }
    }

    static func hint(_ spec: BizSpec, _ k: BizKind) -> String {
        switch (spec.module, k.id) {
        case ("legal", "case"): LawPro.on
            ? "Fill each matter-sheet field you can read: Case type, Case number, CNR number, Court / bench, Judge, Petitioner / plaintiff, Respondent / defendant, We appear for, Opposite advocate, Acts & sections, Filing date. Put the facts and the next date in the notes."
            : "In the notes put: case number, court, parties (petitioner vs respondent), sections/acts, advocate on the other side, next date and stage."
        case ("legal", "hearing"): "The date is the NEXT hearing date. In the notes put what happened and what the order says."
        case ("travel", _): "In the notes put PNR / booking number, from → to, times, seat or room, and the operator or hotel."
        case ("clinic", _): "In the notes put complaints, diagnosis, medicines with strength and timing exactly as written, tests and next visit. Do not add advice."
        default: "In the notes put anything useful that has no box (reference numbers, account numbers shown only as the last 4 digits)."
        }
    }
}


// MARK: - ✨ Suggestions per module (advice only) + live links

struct BizAISection: View {
    let spec: BizSpec
    let record: BizRecord
    let children: [BizRecord]
    let mine: Bool
    @EnvironmentObject var engine: SyncEngine
    @ObservedObject private var ai = AISettings.shared

    private func context() -> String {
        func line(_ r: BizRecord) -> String {
            let k = spec.kind(r.kind)
            var bits = ["[\(k?.label ?? r.kind)] \(r.title)"]
            if !r.subtitle.isEmpty { bits.append(r.subtitle) }
            if r.amount != 0 { bits.append(BizSpecs.money(r.amount)) }
            if let d = r.date { bits.append("date " + d.formatted(date: .abbreviated, time: .shortened)) }
            if let d = r.due { bits.append("due " + d.formatted(date: .abbreviated, time: .omitted)) }
            if !r.status.isEmpty { bits.append(r.status) }
            if !r.notes.isEmpty { bits.append("notes: " + String(r.notes.prefix(600))) }
            for (k, v) in r.extra where !v.isEmpty && k != "personID" && k != "personName" { bits.append("\(k): \(v)") }
            return bits.joined(separator: " · ")
        }
        let kids = children.sorted { ($0.date ?? $0.due ?? $0.createdAt) < ($1.date ?? $1.due ?? $1.createdAt) }.suffix(40)
        return "Today: \(Date.now.formatted(date: .complete, time: .omitted))\n\(spec.title) record:\n" + line(record) + "\n\nEntries:\n" + kids.map(line).joined(separator: "\n")
    }

    var body: some View {
        let buttons = items
        if (ai.allows(.advisor) && !buttons.isEmpty) || !links.isEmpty {
            if ai.allows(.advisor) && !buttons.isEmpty {
                Section {
                    ForEach(buttons, id: \.0) { b in AISuggest(title: b.0, instructions: b.1, context: context) }
                } header: { Text("✨ AI suggestions") } footer: { Text("Advice only — check before acting. Nothing is changed automatically.") }
                .lookRows()
            }
            if !links.isEmpty {
                HelpfulLinks(title: linksTitle, links: links, footer: linksFooter).lookRows()
            }
        }
    }

    /// (button title, instructions) per module.
    private var items: [(String, String)] {
        switch spec.module {
        case "legal" where mine:
            return [("Questions to ask the client", "You assist an Indian advocate. From this matter's details, list the questions the advocate should ask the client next, grouped (facts, documents to collect, witnesses, dates, money). Keep it short."),
                    ("Next steps for this matter", "You assist an Indian advocate. Suggest the likely next procedural steps and what to prepare before the next date (drafts, documents, applications, limitation to check). Mention any deadline in the data. Say clearly it is a suggestion for the advocate to verify.")]
        case "clinic" where mine:
            return [("Visit summary", "Summarise this patient's visits, complaints and treatment over time for the doctor, in short bullets. Do not diagnose."),
                    ("Alternative brands (same salt) — for the doctor", "For each medicine named in the data, list 2–3 other Indian brands with the SAME salt and strength, for the DOCTOR to consider. Say 'verify in CIMS / your drug reference' at the top. Never change doses or advise the patient directly.")]
        case "kids":
            return [("Tips for parents & upcoming vaccines", "From the child's data, list vaccines due soon (from the entries) and 4–6 practical, general health tips for parents of a child this age. Not medical advice — tell them to confirm with their paediatrician.")]
        case "travel":
            return [("Plan this trip", "Make a day-by-day plan for this trip using its dates and destination: famous places, local food, how to get around, and the best time to visit each place. Add an approximate budget per person in ₹ (stay, food, transport, tickets) and clearly label it approximate. Keep each day short."),
                    ("Packing & checklist", "List what to pack and what to book or check before this trip (documents, weather, local rules), as a short checklist.")]
        case "petcare":
            return [("Care tips for this pet", "From the pet's data (species, breed, age, weight, vaccines, medicines), give short care tips and what's due soon. Not veterinary advice — tell them to confirm with their vet.")]
        case "rent" where mine:
            return [("How to talk to this client", "You help an Indian property agent / landlord. Write 3 short, polite, persuasive messages for this tenant or client based on the data (rent reminder, renewal, a new property pitch). Give tips on handling objections."),
                    ("Listing description", "Write an attractive property listing (title, 5 bullet highlights, short description) from the property details. Don't invent facts; mark unknowns as [add].")]
        case "admissions" where mine:
            return [("Follow-up message to the parent", "Write a short, warm WhatsApp follow-up to this applicant's parent based on the stage, pending documents, fees and tests. Include the next step and date. Same language as the notes."),
                    ("What's pending for this admission?", "List what's still pending for this applicant to be admitted (documents, fees, test, interview), in order, with dates from the data.")]
        case "vendors" where mine:
            return [("Renewal & rate negotiation tips", "From this vendor's contracts, rate cards, bills and challans: which renewals are due, how rates moved, any short/rejected deliveries, and 3 points to negotiate at renewal."),
                    ("Vendor performance summary", "Summarise this vendor's reliability: on-time work orders, short or damaged challans, payment history. Short bullets with numbers.")]
        case "procurement" where mine:
            return [("Compare the quotations", "Compare the supplier quotations for this requisition in a small table (supplier, amount, delivery, warranty, terms) and recommend one with reasons. Mention any past ratings of these suppliers. Advice only."),
                    ("Draft the purchase order note", "Draft a short purchase order message to the selected supplier: items, quantity, price, delivery date, payment terms — from the data. Mark unknowns as [add].")]
        case "home" where mine:
            return [("Home maintenance plan", "From the appliances, warranties, repairs and bills: what's due soon, which warranties end in the next 3 months, and a simple yearly maintenance calendar (AC service, water tank cleaning, pest control…).")]
        case "lostfound":
            return [("Write a clear post", "Write a short, clear lost/found post from this item (what, where, when, how to identify, contact). Never include full ID or account numbers. Add one line asking people to share it.")]
        case "research":
            return [("Summarise & next steps", "Summarise the findings and sources of this research project in clear points, note gaps and contradictions, and suggest the next 3–5 things to find out. Only use the data given; say when something is uncertain.")]
        case "grievance":
            return [("Suggest a fair resolution", "You help a group admin or owner handle a private grievance fairly. Summarise the issue neutrally, list what to check or ask both sides, and suggest 2–3 fair resolutions. Never take sides without facts; keep it respectful.")]
        case "bills", "khata", "tuition":
            return mine ? [("Summary & what to do next", "Summarise this record: what's due, what's late, and the next 3 actions.")] : []
        default: return []
        }
    }

    private var linksTitle: String {
        switch spec.module {
        case "kids": "Official vaccination help"
        case "petcare": "Near me"
        case "clinic": "Latest medical research"
        default: ""
        }
    }
    private var linksFooter: String {
        switch spec.module {
        case "kids": "Vaccination drives and centres come from official government sites and Maps — not AI."
        case "clinic": "Opens trusted journals and guidelines in Safari."
        default: ""
        }
    }
    private var links: [(String, String, String)] {
        switch spec.module {
        case "kids": return [("U-WIN — vaccination records & sessions (Govt of India)", "syringe", "https://uwin.mohfw.gov.in"),
                             ("Vaccination centres near me", "map", MapsSearch.url("vaccination centre")),
                             ("Paediatricians near me", "stethoscope", MapsSearch.url("paediatrician")),
                             ("National immunization schedule (MoHFW)", "list.bullet.clipboard", "https://www.mohfw.gov.in")]
        case "petcare": return [("Vets near me", "cross.case", MapsSearch.url("veterinary clinic")),
                                ("Pet shops & groomers near me", "scissors", MapsSearch.url("pet grooming")),
                                ("Dog parks & pet events near me", "pawprint", MapsSearch.url("dog park"))]
        case "clinic" where mine: return [("PubMed — newest research", "magnifyingglass", "https://pubmed.ncbi.nlm.nih.gov/?sort=date"),
                                          ("WHO — news & guidelines", "globe", "https://www.who.int/news"),
                                          ("ICMR — Indian guidelines", "building.columns", "https://www.icmr.gov.in"),
                                          ("Cochrane — evidence reviews", "checkmark.seal", "https://www.cochranelibrary.com")]
        default: return []
        }
    }
}

private struct ToolBox: Identifiable { let id: String }


// MARK: - Vendors → Bills & Renewals bridge

extension SyncEngine {
    /// A contract/AMC with an expiry date gets a matching "Renew" entry in core Bills & Renewals (reminders included).
    func vendorRenewalBridge(_ p: BizPayload, vendor: String) {
        guard let due = p.due else { return }
        let id = "b_vc_" + p.id
        let existing = try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == id })).first
        var b = BizPayload(existing ?? BizRecord(id: id))
        b.module = "bills"; b.kind = "bill"; b.parentID = ""
        b.title = "Renew: \(p.title)" + (vendor.isEmpty ? "" : " — \(vendor)")
        b.amount = p.amount; b.due = due
        b.subtitle = ["Yearly": "Yearly", "Monthly": "Monthly"][p.subtitle] ?? "Once"
        b.status = ["Renewed", "Cancelled", "Expired"].contains(p.status) ? "Paid" : "Due"
        b.notes = "From Vendors & Contracts"
        b.deleted = p.deleted
        b.at = .now
        saveBiz(b, convID: "")
    }
}


// MARK: - Procurement: compare supplier quotations side by side

struct QuoteCompareSection: View {
    let quotes: [BizRecord]
    let canPick: Bool
    @EnvironmentObject var engine: SyncEngine
    @State private var confirm: BizRecord?

    var body: some View {
        let list = quotes.filter { $0.amount > 0 }.sorted { $0.amount < $1.amount }
        if list.count >= 2, let low = list.first {
            Section {
                ForEach(list) { q in
                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 6) {
                                Text(q.title).font(.headline)
                                if q.id == low.id { Text("Lowest").font(.caption2.bold()).padding(.horizontal, 6).padding(.vertical, 2).background(.green.opacity(0.2), in: Capsule()).foregroundStyle(.green) }
                                if q.status == "Selected" { Text("Selected ✓").font(.caption2.bold()).foregroundStyle(.blue) }
                                if q.status == "Rejected" { Text("Rejected").font(.caption2).foregroundStyle(.secondary) }
                            }
                            if !q.notes.isEmpty { Text(q.notes).font(.caption).foregroundStyle(.secondary).lineLimit(3) }
                            if let v = q.due { Text("Valid till " + v.formatted(date: .abbreviated, time: .omitted)).font(.caption2).foregroundStyle(v < .now ? .red : .secondary) }
                        }
                        Spacer()
                        VStack(alignment: .trailing, spacing: 2) {
                            Text(Money.format(q.amount)).bold()
                            if q.id != low.id { Text("+" + Money.format(q.amount - low.amount)).font(.caption2).foregroundStyle(.orange) }
                            if canPick && q.status != "Selected" { Button("Select") { confirm = q }.font(.caption.bold()).buttonStyle(.borderless) }
                        }
                    }
                }
            } header: { Text("Compare quotations (\(list.count))") } footer: {
                Text("Lowest first. Selecting one marks the others Rejected. Savings against the highest: " + Money.format((list.last?.amount ?? 0) - low.amount) + ".")
            }
            .confirmationDialog("Select \(confirm?.title ?? "")?", isPresented: Binding(get: { confirm != nil }, set: { if !$0 { confirm = nil } }), titleVisibility: .visible) {
                Button("Select this quotation") {
                    guard let pick = confirm else { return }
                    for q in list where q.status != (q.id == pick.id ? "Selected" : "Rejected") {
                        var p = BizPayload(q); p.status = q.id == pick.id ? "Selected" : "Rejected"; p.at = .now
                        engine.saveBiz(p, convID: q.convID)
                    }
                    Haptics.big()
                }
            } message: { Text("The other quotations will be marked Rejected.") }
        }
    }
}


/// Transfer a grievance (17 Dec 2026): to another person, who gets it with its notes and files to handle, or to another
/// company's list. The original keeps a note "Transferred to …" so whoever raised it can see where it went.
struct GrievanceTransferSection: View {
    let record: BizRecord
    var done: () -> Void
    @EnvironmentObject var engine: SyncEngine
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @State private var toPerson = ""
    @State private var toCompany = "-"

    private var companies: [(id: String, name: String)] {
        ((try? engine.context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? [])
            .map { ($0.id, $0.company.name) }.sorted { $0.name < $1.name }
    }

    var body: some View {
        Section {
            Picker("To a person", selection: $toPerson) {
                Text("Choose").tag("")
                ForEach(contacts.filter { $0.userID != engine.me }) { c in Text(c.name).tag(c.userID) }
            }
            Button("Transfer to this person", systemImage: "person.crop.circle.badge.arrow.forward") { transferToPerson() }
                .disabled(toPerson.isEmpty)
            Picker("To a company", selection: $toCompany) {
                Text("Choose").tag("-")
                Text("Personal").tag("")
                ForEach(companies, id: \.id) { c in Text(c.name).tag(c.id) }
            }
            Button("Move to this company", systemImage: "building.2") { moveToCompany() }
                .disabled(toCompany == "-" || toCompany == (record.extra["company"] ?? ""))
        } header: { Text("Transfer") } footer: {
            Text("A person gets the grievance with its notes and files to handle it. Moving to a company puts it in that company's list.")
        }
    }

    private func note(_ s: String) -> String {
        (record.notes.isEmpty ? "" : record.notes + "\n") + s + " — " + Date.now.formatted(date: .abbreviated, time: .shortened)
    }

    private func transferToPerson() {
        guard let c = contacts.first(where: { $0.userID == toPerson }) else { return }
        // Their copy, in our direct chat, for them to handle.
        var copy = BizPayload(record)
        copy.id = "g" + UUID().uuidString
        var x = record.extra; x["Handled by"] = c.name; x["Transferred from"] = engine.myName
        copy.extra = x; copy.at = .now
        copy.notes = note("Transferred by \(engine.myName) to \(c.name)")
        if let k = BizSpecs.spec("grievance")?.kind(record.kind), k.doneStatuses.contains(record.status) == false { copy.status = "Under review" }
        engine.saveBiz(copy, convID: engine.directConversation(with: c).id)
        // The original says where it went.
        var p = BizPayload(record)
        var y = record.extra; y["Handled by"] = c.name; p.extra = y
        p.notes = note("Transferred to \(c.name)"); p.at = .now
        engine.saveBiz(p, convID: record.convID)
        Haptics.big(); done()
    }

    private func moveToCompany() {
        var p = BizPayload(record); var x = record.extra; x["company"] = toCompany; p.extra = x
        let name = toCompany.isEmpty ? String(localized: "Personal") : (companies.first { $0.id == toCompany }?.name ?? "")
        p.notes = note("Moved to \(name)"); p.at = .now
        engine.saveBiz(p, convID: record.convID)
        Haptics.success(); done()
    }
}
