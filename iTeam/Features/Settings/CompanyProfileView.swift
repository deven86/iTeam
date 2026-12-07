import PhotosUI
import SwiftData
import SwiftUI

// MARK: - Company profiles (Settings → Companies)
//
// Every company I own, run or hold a role in. The profile has the logo, who does what (CEO, accounts officer,
// stockist, librarian, engineer, doctor, sales…, on iTeam or not), the modules connected to the company,
// Kiosk Pro settings and one combined report. Roles drive Stock Pro (who handles each requirement stage).

struct CompaniesView: View {
    @EnvironmentObject var engine: SyncEngine
    @Query(filter: #Predicate<AttRecord> { $0.kind == "company" && !$0.deleted }) private var companies: [AttRecord]
    @State private var newName = ""
    @State private var adding = false

    private var mine: [AttRecord] {
        let me = engine.me
        return companies.map { ($0, $0.company) }
            .filter { $0.1.archived != true && ($0.1.isStaff(me) || ($0.1.roles ?? []).contains { $0.userID == me }) }
            .sorted { $0.1.name < $1.1.name }.map(\.0)
    }

    var body: some View {
        List {
            if mine.isEmpty {
                EmptyStateView(icon: "building.2.fill", title: "No companies yet",
                               message: "Create a company once — it is shared by Attendance, Stock Pro, Finance, Builder, CRM and the kiosk.")
            }
            ForEach(mine) { c in
                let d = c.company
                NavigationLink { LazyDestination { CompanyProfileView(companyID: c.id) } } label: {
                    HStack(spacing: 12) {
                        CompanyLogo(id: c.id, size: 44)
                        VStack(alignment: .leading) {
                            Text(d.name).font(.headline)
                            Text(myRoles(d)).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
            }
            Section { Button { adding = true } label: { Label("Create a company", systemImage: "plus") } }
        }
        .navigationTitle("Companies")
        .lookScreen()
        .onAppear { CrashReporter.shared.crumb("companies list") }
        .alert("New company", isPresented: $adding) {
            TextField("Company name", text: $newName)
            Button("Create") { if !newName.trimmingCharacters(in: .whitespaces).isEmpty { _ = engine.attCreateCompany(name: newName.trimmingCharacters(in: .whitespaces)); newName = "" } }
            Button("Cancel", role: .cancel) {}
        }
    }

    private func myRoles(_ c: AttCompanyData) -> String {
        var r = (c.roles ?? []).filter { $0.userID == engine.me }.map(\.title)
        if c.ownerID == engine.me { r.insert("Owner", at: 0) } else if c.admins.contains(engine.me) { r.insert("Admin", at: 0) }
        return r.isEmpty ? "Member" : r.joined(separator: " · ")
    }
}

/// Builds the next screen only when it is opened (a list otherwise builds every row's destination on each redraw).
struct LazyDestination<Content: View>: View {
    let build: () -> Content
    init(_ build: @escaping () -> Content) { self.build = build }
    var body: some View { build() }
}

/// Logos are read from disk once, not on every redraw.
enum LogoCache {
    nonisolated(unsafe) static var items: [String: UIImage] = [:]
    nonisolated(unsafe) static var missing: Set<String> = []
    static func logo(_ id: String) -> UIImage? {
        if let i = items[id] { return i }
        if missing.contains(id) { return nil }
        if let i = CompanyBrand.logo(id) { items[id] = i; return i }
        missing.insert(id); return nil
    }
    static func reset(_ id: String) { items[id] = nil; missing.remove(id) }
}

struct CompanyLogo: View {
    let id: String
    var size: CGFloat = 44
    var body: some View {
        if let l = LogoCache.logo(id) {
            Image(uiImage: l).resizable().scaledToFit().frame(width: size, height: size).clipShape(RoundedRectangle(cornerRadius: size * 0.22))
        } else {
            RoundedRectangle(cornerRadius: size * 0.22).fill(LinearGradient(colors: [Color(hex: 0x11998E), Color(hex: 0x38EF7D)], startPoint: .topLeading, endPoint: .bottomTrailing))
                .frame(width: size, height: size).overlay(Image(systemName: "building.2.fill").foregroundStyle(.white))
        }
    }
}

struct CompanyProfileView: View {
    let companyID: String
    @EnvironmentObject var engine: SyncEngine
    // Only the company and its people — never the attendance entries (thousands, with photos), which froze this screen.
    @Query private var att: [AttRecord]
    @Query private var build: [BuildRecord]
    @Query private var fin: [FinRecord]
    @Query(filter: #Predicate<BizRecord> { !$0.deleted && $0.module == "admissions" }) private var admissions: [BizRecord]
    @State private var editRole: CompanyRole?
    @State private var logoItem: PhotosPickerItem?
    @State private var kiosk = false
    @AppStorage("kiosk.lock") private var kioskLock = ""
    @State private var tick = 0

    init(companyID: String) {
        self.companyID = companyID
        _att = Query(filter: #Predicate<AttRecord> { $0.companyID == companyID && !$0.deleted && ($0.kind == "company" || $0.kind == "member") })
        _build = Query(filter: #Predicate<BuildRecord> { $0.companyID == companyID && !$0.deleted && ($0.kind == "store" || $0.kind == "req" || $0.kind == "project") })
        let start = Calendar.current.dateInterval(of: .month, for: .now)?.start ?? .now
        _fin = Query(filter: #Predicate<FinRecord> { $0.book == companyID && !$0.deleted && $0.date >= start })
    }

    private var rec: AttRecord? { att.first { $0.kind == "company" } }
    private var c: AttCompanyData { rec?.company ?? AttCompanyData() }
    private var canEdit: Bool { c.isStaff(engine.me) }

    var body: some View {
        List {
            header
            rolesSection
            modulesSection
            reportSection
            if canEdit, let rec {
                Section {
                    NavigationLink { AttHoursView(companyID: rec.id) } label: { Label("Working hours per person", systemImage: "clock.badge.checkmark.fill") }
                } footer: { Text("Daily, weekly, monthly, quarterly and yearly — regular and visiting staff kept apart. Only the owner and admins see this.") }
            }
            if canEdit, let rec {
                Section {
                    HStack { Text("Refunds above"); Spacer()
                        TextField("no limit", value: Binding(get: { rec.company.refundLimit }, set: { v in var d = rec.company; d.refundLimit = (v ?? 0) > 0 ? v : nil; engine.attSaveCompany(rec, d) }), format: .number)
                            .keyboardType(.decimalPad).multilineTextAlignment(.trailing).frame(width: 110)
                        Text("need the owner") }
                    HStack { Text("Cancellation charge"); Spacer()
                        TextField("0", value: Binding(get: { rec.company.cancelPct }, set: { v in var d = rec.company; d.cancelPct = (v ?? 0) > 0 ? v : nil; engine.attSaveCompany(rec, d) }), format: .number)
                            .keyboardType(.decimalPad).multilineTextAlignment(.trailing).frame(width: 60)
                        Text("% (default)") }
                } header: { Text("Money rules") } footer: {
                    Text("Advances, payments and refunds on any record count only after Accounts (or you) confirm them. Bigger refunds wait for you first. The cancellation charge can also be typed each time.")
                }
            }
            if let rec { VoiceSection(company: rec) }
            if canEdit { kioskSection }
        }
        .navigationTitle(c.name)
        .navigationBarTitleDisplayMode(.inline)
        .lookScreen()
        .onAppear { CrashReporter.shared.crumb("company profile") }
        .toolbar { ToolbarItem(placement: .primaryAction) { ShareMenu(title: "\(c.name) report", text: { reportText }, label: "Report", module: "Company") } }
        .sheet(item: $editRole) { r in RoleEditor(role: r) { saveRole($0, delete: $1) } }
        .fullScreenCover(isPresented: $kiosk) { KioskProView(companyIDs: [companyID]) }
        .onChange(of: logoItem) { _, item in
            Task {
                if let data = try? await item?.loadTransferable(type: Data.self), let img = UIImage(data: data) {
                    CompanyBrand.set(companyID, image: img, name: c.name); LogoCache.reset(companyID); tick += 1
                    // Shared with the company: every member's PDFs from company modules carry it.
                    if canEdit, let rec, let b64 = CompanyBrand.shareable(img) { var d = rec.company; d.logo = b64; engine.attSaveCompany(rec, d) }
                }
            }
        }
    }

    // MARK: Sections

    private var header: some View {
        Section {
            HStack(spacing: 14) {
                CompanyLogo(id: companyID, size: 72).id(tick)
                VStack(alignment: .leading, spacing: 4) {
                    Text(c.name).font(.title2.bold())
                    Text("Owner: \(engine.name(of: c.ownerID))").font(.caption).foregroundStyle(.secondary)
                    if canEdit {
                        if Store.shared.hasExtras || Store.shared.hasPlus {
                            PhotosPicker(selection: $logoItem, matching: .images) { Text("Change logo").font(.caption.bold()) }
                        } else {
                            NavigationLink { PlusView() } label: { Label("Custom logo — iTeam Plus", systemImage: "lock.fill").font(.caption.bold()) }
                        }
                    }
                }
            }
        }
    }

    private var rolesSection: some View {
        Section {
            let roles = (c.roles ?? []).sorted { (CompanyRole.presets.firstIndex(of: $0.title) ?? 99, $0.name) < (CompanyRole.presets.firstIndex(of: $1.title) ?? 99, $1.name) }
            if roles.isEmpty { Text("No roles yet. Add your CEO, accounts officer, stockist, librarian, engineers, doctors, sales people…").font(.callout).foregroundStyle(.secondary) }
            ForEach(roles) { r in
                Button { if canEdit { editRole = r } } label: {
                    HStack {
                        AvatarView(name: display(r), imageData: nil, size: 34)
                        VStack(alignment: .leading) {
                            Text(display(r)).foregroundStyle(Color.primary)
                            Text(r.title + (r.userID.isEmpty ? " · not on iTeam" : "")).font(.caption).foregroundStyle(.secondary)
                            let st = engine.roleState(r, company: companyID)
                            if !st.isEmpty { Text(st == "waiting" ? "Invited — waiting for them to accept" : "Declined").font(.caption2.bold()).foregroundStyle(st == "waiting" ? .orange : .red) }
                        }
                    }
                }
                .disabled(!canEdit)
                .personRow(r.userID)
            }
            if canEdit { Button { editRole = CompanyRole() } label: { Label("Assign a role", systemImage: "person.badge.plus") } }
        } header: { Text("People & roles") } footer: {
            Text("People on iTeam get an invitation and the role starts when they accept. They then see the modules of their role (a stockist sees Stock Pro, accounts sees the payment step). Stock roles are added to the company's store teams automatically.")
        }
    }

    private var stores: [BuildRecord] { build.filter { $0.kind == "store" && $0.companyID == companyID } }
    private var reqs: [BuildRecord] { build.filter { $0.kind == "req" && $0.companyID == companyID } }
    private var monthFin: [FinRecord] { fin }

    private var modulesSection: some View {
        Section("Connected modules") {
            let members = att.filter { $0.kind == "member" && !$0.deleted }.count
            line("person.badge.clock", "Attendance", "\(members) people")
            line("shippingbox.fill", "Stock Pro", "\(stores.count) stores · \(reqs.filter(ReqFlow.isOpen).count) open requirements")
            line("indianrupeesign.circle", "Finance", "\(monthFin.count) entries this month")
            line("building.columns", "Builder & Infra", "\(build.filter { $0.kind == "project" && $0.companyID == companyID }.count) projects")
            if canEdit {
                Toggle(isOn: Binding(get: { (c.links ?? []).contains("admissions") }, set: { on in
                    guard let rec else { return }
                    var d = c; var l = Set(d.links ?? []); if on { l.insert("admissions") } else { l.remove("admissions") }; d.links = Array(l)
                    engine.attSaveCompany(rec, d)
                })) { Label("Admissions linked", systemImage: "graduationcap.circle") }
            }
            if (c.links ?? []).contains("admissions") {
                let mine = admissions.filter { $0.ownerID == c.ownerID && $0.parentID.isEmpty }
                line("graduationcap.fill", "Admissions", "\(mine.count) applicants · \(mine.filter { $0.status == "Admitted" }.count) admitted")
            }
        }
    }

    private var reportSection: some View {
        let inc = monthFin.filter { $0.direction == "in" }.reduce(0) { $0 + $1.amount }
        let out = monthFin.filter { $0.direction == "out" }.reduce(0) { $0 + $1.amount }
        return Group {
            Section("This month") {
                HStack(spacing: 10) {
                    GymStat(value: Money.format(inc), label: "Income", icon: "arrow.down.circle")
                    GymStat(value: Money.format(out), label: "Expense", icon: "arrow.up.circle")
                    GymStat(value: "\(reqs.filter { $0.status == ReqFlow.done }.count)", label: "Delivered", icon: "checkmark.seal")
                }
                .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
                let stuck = reqs.filter { ReqFlow.isOpen($0) && ReqFlow.waitingDays($0) >= 2 }
                if !stuck.isEmpty {
                    ForEach(stuck.prefix(5)) { r in
                        NavigationLink { ReqDetailView(r: r) } label: {
                            Label("\(r.title) stuck at \(r.status) · \(ReqFlow.waitingDays(r)) days", systemImage: "exclamationmark.triangle.fill").foregroundStyle(.red).font(.callout)
                        }
                    }
                }
            }
            StockPointsSection(reqs: reqs)
        }
    }

    private var kioskSection: some View {
        Section {
            let mods = c.kioskModules ?? ["attendance", "stockreq", "track", "grievance", "feedback"]
            ForEach(KioskProView.allModules, id: \.id) { m in
                Toggle(isOn: Binding(get: { mods.contains(m.id) }, set: { on in
                    guard let rec else { return }
                    var d = c; var l = mods; if on { if !l.contains(m.id) { l.append(m.id) } } else { l.removeAll { $0 == m.id } }; d.kioskModules = l
                    engine.attSaveCompany(rec, d)
                })) { Label(m.title, systemImage: m.icon) }
            }
            Button { kiosk = true } label: { Label("Start Kiosk Pro on this device", systemImage: "rectangle.portrait.and.arrow.right").bold() }
            Toggle(isOn: Binding(get: { kioskLock == companyID }, set: { on in kioskLock = on ? companyID : ""; if on { Backup.shared.auto = true } })) {
                VStack(alignment: .leading) {
                    Text("Dedicated kiosk device")
                    Text("This phone / iPad always opens straight into the kiosk, even after a restart. Leaving it needs your Face ID or passcode. Daily backup is switched on: it keeps everything on this device — all companies, modules, chats and documents — and runs while the kiosk is open.").font(.caption).foregroundStyle(.secondary)
                }
            }
        } header: { Text("Kiosk Pro") } footer: {
            Text("A shared phone or iPad for staff: they tap their name, enter their 6-digit kiosk PIN (set in Attendance → person), use only the modules switched on here, and are logged out after 45 seconds. Exiting the kiosk needs your Face ID.")
        }
    }

    private func line(_ icon: String, _ title: String, _ detail: String) -> some View {
        HStack { Label(title, systemImage: icon); Spacer(); Text(detail).font(.caption).foregroundStyle(.secondary) }
    }
    private func display(_ r: CompanyRole) -> String { r.userID.isEmpty ? r.name : engine.name(of: r.userID) }

    private var reportText: String {
        var t = ["\(c.name) — company report (\(Date.now.formatted(date: .abbreviated, time: .omitted)))", ""]
        t.append("People & roles:")
        for r in c.roles ?? [] { t.append("• \(r.title): \(display(r))") }
        t.append("")
        let inc = monthFin.filter { $0.direction == "in" }.reduce(0) { $0 + $1.amount }
        let out = monthFin.filter { $0.direction == "out" }.reduce(0) { $0 + $1.amount }
        t.append("This month: income \(Money.format(inc)), expense \(Money.format(out))")
        t.append("Attendance: \(att.filter { $0.kind == "member" }.count) people")
        t.append("Stock Pro: \(stores.count) stores, \(reqs.filter(ReqFlow.isOpen).count) open requirements, \(reqs.filter { $0.status == ReqFlow.done }.count) delivered")
        for r in reqs.filter(ReqFlow.isOpen) { t.append("  – \(r.f("code")) \(r.title): waiting at \(r.status) for \(ReqFlow.waitingDays(r)) days") }
        let pts = engine.stockPoints(reqs)
        if !pts.isEmpty { t.append(""); t.append("Points:"); pts.prefix(10).forEach { t.append("  \($0.name): \($0.points)") } }
        return t.joined(separator: "\n")
    }

    // MARK: Saving roles

    private func saveRole(_ r: CompanyRole, delete: Bool) {
        guard let rec else { return }
        var d = c
        var roles = d.roles ?? []
        roles.removeAll { $0.id == r.id }
        if !delete { roles.append(r) }
        d.roles = roles
        engine.attSaveCompany(rec, d)
        // An iTeam user gets an invitation; the role starts when they accept.
        if !delete { engine.roleInvite(r, company: rec) }
        // Stock roles join the company's store teams so they receive requirements.
        if !delete, !r.userID.isEmpty, ReqFlow.roleFor.contains(r.title) {
            for s in stores where s.ownerID == engine.me && !s.d.team.contains(r.userID) {
                var sd = s.d; sd.team.append(r.userID)
                engine.bSaveStore(s, company: companyID, data: sd, status: s.status)
            }
        }
        Haptics.success()
    }
}

private struct RoleEditor: View {
    @State var role: CompanyRole
    let save: (CompanyRole, Bool) -> Void
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @State private var custom = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Role") {
                    Picker("Role", selection: Binding(get: { custom || (!role.title.isEmpty && !CompanyRole.presets.contains(role.title)) ? "Custom" : role.title },
                                                      set: { v in if v == "Custom" { custom = true; role.title = "" } else { custom = false; role.title = v } })) {
                        Text("Choose…").tag("")
                        ForEach(CompanyRole.presets, id: \.self) { Text($0).tag($0) }
                        Text("Custom…").tag("Custom")
                    }
                    if custom || (!role.title.isEmpty && !CompanyRole.presets.contains(role.title)) { TextField("Role title", text: $role.title) }
                }
                Section("Person") {
                    Picker("iTeam user", selection: $role.userID) {
                        Text("Not on iTeam").tag("")
                        ForEach(contacts) { Text($0.name).tag($0.userID) }
                    }
                    if role.userID.isEmpty {
                        TextField("Name", text: $role.name)
                        TextField("Phone", text: $role.phone).keyboardType(.phonePad)
                    }
                }
                if !role.name.isEmpty || !role.userID.isEmpty {
                    Section { Button("Remove this role", role: .destructive) { save(role, true); dismiss() } }
                }
            }
            .navigationTitle("Role")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        if !role.userID.isEmpty { role.name = contacts.first { $0.userID == role.userID }?.name ?? role.name }
                        save(role, false); dismiss()
                    }
                    .disabled(role.title.trimmingCharacters(in: .whitespaces).isEmpty || (role.userID.isEmpty && role.name.trimmingCharacters(in: .whitespaces).isEmpty))
                }
            }
        }
    }
}
