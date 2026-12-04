import SwiftData
import SwiftUI

// MARK: - Kiosk Pro: a shared company device
//
// Runs on the owner's or an admin's phone/iPad (so it never gives anyone more than the owner switched on).
// Staff tap their company and name, enter their 6-digit kiosk PIN, and see only the modules the owner allowed for
// the kiosk (Company profile → Kiosk Pro). 5 wrong PINs lock that person for 15 minutes. The session ends after
// 45 seconds without a touch and after each action. Leaving the kiosk needs the owner's Face ID.
// Actions are recorded as "Name (via kiosk)".

/// Someone who is not a member of the company: name and phone, then feedback or a complaint.
struct KioskVisitorView: View {
    let company: AttRecord
    let onDone: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var phone = ""
    @State private var type: String?

    var body: some View {
        if let type {
            VoiceFileView(company: company, type: type, name: "\(name.trimmingCharacters(in: .whitespaces)) (visitor\(phone.isEmpty ? "" : " · " + phone))", userID: "", via: "kiosk") { onDone($0) }
        } else {
            NavigationStack {
                Form {
                    Section {
                        TextField("Your name", text: $name)
                        TextField("Phone number", text: $phone).keyboardType(.phonePad)
                    } footer: { Text("You are not a member of \(company.company.name). Your name and number go with what you send, so the company can reply.") }
                    Section {
                        Button { type = "feedback" } label: { Label("Give feedback", systemImage: "star.bubble") }
                        Button { type = "grievance" } label: { Label("Complaint / grievance", systemImage: "exclamationmark.bubble") }
                    }
                    .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                .navigationTitle("Visitor").navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
            }
        }
    }
}

struct KioskProView: View {
    @State private var visitor = false
    let companyIDs: [String]
    struct Module { let id: String; let title: String; let icon: String }
    static let allModules = [
        Module(id: "attendance", title: "Punch in / out", icon: "person.badge.clock"),
        Module(id: "stockreq", title: "Raise stock requirement", icon: "cart.badge.plus"),
        Module(id: "stockcheck", title: "My requirement steps", icon: "checkmark.seal"),
        Module(id: "track", title: "Track my requirements", icon: "point.topleft.down.to.point.bottomright.curvepath"),
        Module(id: "grievance", title: "File a grievance / complaint", icon: "exclamationmark.bubble"),
        Module(id: "feedback", title: "Give feedback", icon: "star.bubble"),
    ]

    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @AppStorage("kiosk.lock") private var kioskLock = ""
    @Query private var att: [AttRecord]
    @Query(filter: #Predicate<BuildRecord> { !$0.deleted && ($0.kind == "store" || $0.kind == "req") }) private var build: [BuildRecord]
    @State private var companyID = ""
    @State private var member: AttRecord?
    @State private var pinFor: AttRecord?
    @State private var pin = ""
    @State private var fails: [String: (Int, Date)] = [:]
    @State private var lastTouch = Date.now
    @State private var banner: String?
    @State private var raiseIn: BuildRecord?
    @State private var actOn: BuildRecord?
    @State private var showTrack = false
    @State private var voiceType: String?
    @State private var lastBackupCheck = Date.distantPast
    @State private var setPinFor: AttRecord?
    @State private var newPin = ""
    private let cols = [GridItem(.adaptive(minimum: 120), spacing: 14)]

    init(companyIDs: [String]) {
        self.companyIDs = companyIDs
        _att = Query(filter: #Predicate<AttRecord> { !$0.deleted && ($0.kind == "company" || $0.kind == "member") })
    }

    private var companies: [AttRecord] { att.filter { $0.kind == "company" && companyIDs.contains($0.id) } }
    private var company: AttRecord? { companies.first { $0.id == companyID } ?? (companies.count == 1 ? companies.first : nil) }
    private var mods: [String] { company?.company.kioskModules ?? ["attendance", "stockreq", "track", "grievance", "feedback"] }
    private func members(_ c: AttRecord) -> [AttRecord] { att.filter { $0.kind == "member" && $0.companyID == c.id }.sorted { name($0) < name($1) } }
    private func name(_ m: AttRecord) -> String { m.member.isUser ? engine.name(of: m.member.userID) : "\(m.member.first) \(m.member.last)".trimmingCharacters(in: .whitespaces) }
    private func actor(_ m: AttRecord) -> String { m.member.isUser ? m.member.userID : "name:" + name(m) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 18) {
                    clock
                    if let banner {
                        Text(banner).font(.headline).foregroundStyle(.white).padding().frame(maxWidth: .infinity)
                            .background(Color.green.gradient, in: RoundedRectangle(cornerRadius: 14))
                    }
                    if let member, let company { session(member, company) }
                    else if let company { people(company) }
                    else { companyPicker }
                }
                .padding()
            }
            .lookScreen()
            .navigationTitle(company?.company.name ?? "Kiosk")
            .onAppear { CrashReporter.shared.crumb("kiosk pro") }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Exit kiosk") { Task { if await DeviceAuth.check("Exit Kiosk Pro") { kioskLock = ""; dismiss() } } }
                }
                if member == nil, companies.count > 1, !companyID.isEmpty {
                    ToolbarItem(placement: .primaryAction) { Button("Companies") { companyID = "" } }
                }
            }
            .sheet(item: $pinFor) { m in pinPad(m) }
            .sheet(item: $setPinFor) { m in
                NavigationStack {
                    Form {
                        Section {
                            SecureField("New 6-digit PIN", text: $newPin).keyboardType(.numberPad).font(.title)
                        } footer: { Text("\(name(m)): choose a 6-digit PIN only you know. You'll use it every time on this kiosk.") }
                    }
                    .navigationTitle("Set kiosk PIN").navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) { Button("Cancel") { setPinFor = nil } }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Save") {
                                guard let c = company else { return }
                                var d = m.member; d.pinHash = AttMemberData.hashPIN(newPin)
                                engine.attSaveMember(company: c, existing: m, d)
                                setPinFor = nil; Haptics.success(); show("PIN set — tap your name again")
                            }
                            .disabled(newPin.count != 6 || !newPin.allSatisfy(\.isNumber))
                        }
                    }
                }
                .presentationDetents([.medium])
            }
            .sheet(item: $raiseIn) { s in
                ReqRaiseView(store: s, actor: member.map(actor), actorName: member.map { "\(name($0)) (via kiosk)" }) { done("Requirement raised") }
            }
            .sheet(item: $actOn) { r in
                ReqActView(r: r, actor: member.map(actor), actorName: member.map { "\(name($0)) (via kiosk)" }) { done("Step done — thank you") }
            }
        }
        .interactiveDismissDisabled()
        .simultaneousGesture(TapGesture().onEnded { lastTouch = .now })
        .onAppear { UIApplication.shared.isIdleTimerDisabled = true; if companies.count == 1 { companyID = companies[0].id } }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
        .onReceive(Timer.publish(every: 5, on: .main, in: .common).autoconnect()) { _ in
            if member != nil, raiseIn == nil, actOn == nil, voiceType == nil, Date.now.timeIntervalSince(lastTouch) > 45 { logout() }
            // A kiosk stays open all day and never goes to the background, so its daily backup runs from here
            // (the whole app: every company, module, chat and document on this device).
            if member == nil, Date.now.timeIntervalSince(lastBackupCheck) > 1800 { lastBackupCheck = .now; Backup.shared.runIfDue() }
        }
    }

    private var clock: some View {
        TimelineView(.periodic(from: .now, by: 1)) { ctx in
            VStack {
                Text(ctx.date.formatted(date: .omitted, time: .shortened)).font(.system(size: 40, weight: .bold, design: .rounded)).monospacedDigit()
                Text(ctx.date.formatted(date: .complete, time: .omitted)).foregroundStyle(.secondary)
            }
        }
    }

    private var companyPicker: some View {
        VStack(spacing: 14) {
            Text("Choose your company").font(.title3.bold())
            LazyVGrid(columns: cols, spacing: 14) {
                ForEach(companies) { c in
                    Button { companyID = c.id; Haptics.tap() } label: {
                        VStack(spacing: 8) { CompanyLogo(id: c.id, size: 64); Text(c.company.name).font(.headline).foregroundStyle(Color.primary) }
                            .frame(maxWidth: .infinity).padding().lookCard(padding: 4)
                    }
                    .buttonStyle(PressStyle())
                }
            }
        }
    }

    private func people(_ c: AttRecord) -> some View {
        VStack(spacing: 14) {
            Text("Tap your name").font(.title3.bold())
            LazyVGrid(columns: cols, spacing: 14) {
                ForEach(members(c)) { m in
                    Button { tap(m) } label: {
                        VStack(spacing: 6) {
                            AvatarView(name: name(m), imageData: m.member.photo, size: 64)
                            Text(name(m)).font(.subheadline.weight(.semibold)).foregroundStyle(Color.primary).lineLimit(1)
                        }
                        .frame(maxWidth: .infinity).padding(10).personTheme(m.member.userID).lookCard(padding: 4)
                    }
                    .buttonStyle(PressStyle())
                }
            }
            Button { visitor = true } label: { Label("Not a member? Log in as a visitor", systemImage: "person.badge.plus").font(.footnote.weight(.semibold)) }
                .buttonStyle(.bordered).controlSize(.small).padding(.top, 6)
            HStack(spacing: 12) {
                if let qr = QRCode.image("https://apps.apple.com/app/id6836669739") {
                    Image(uiImage: qr).interpolation(.none).resizable().frame(width: 72, height: 72)
                }
                Text("Download iTeam from the App Store to track your record and connect with us.").font(.caption).foregroundStyle(.secondary)
            }
            .padding(10).lookCard(padding: 2)
        }
        .sheet(isPresented: $visitor) { KioskVisitorView(company: c) { msg in visitor = false; Haptics.success(); show(msg) } }
    }

    private func tap(_ m: AttRecord) {
        Haptics.tap()
        if let f = fails[m.id], f.0 >= 5, f.1 > .now { show("Locked — try again after \(f.1.formatted(date: .omitted, time: .shortened))"); return }
        guard !m.member.pinHash.isEmpty else {
            // First time: the owner/admin confirms with Face ID, then the person types their own new PIN.
            Task { if await DeviceAuth.check("Owner: allow \(name(m)) to set a kiosk PIN") { newPin = ""; setPinFor = m } }
            return
        }
        pin = ""; pinFor = m
    }

    private func pinPad(_ m: AttRecord) -> some View {
        NavigationStack {
            Form {
                Section {
                    SecureField("PIN", text: $pin).keyboardType(.numberPad).font(.title)
                } footer: { Text((fails[m.id]?.0 ?? 0) > 0 ? "Wrong PIN — \(5 - (fails[m.id]?.0 ?? 0)) tries left." : "Enter your kiosk PIN.") }
            }
            .navigationTitle(name(m))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { pinFor = nil } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("OK") {
                        if AttMemberData.hashPIN(pin) == m.member.pinHash {
                            fails[m.id] = nil; pinFor = nil; member = m; lastTouch = .now; Haptics.success()
                        } else {
                            let n = (fails[m.id]?.0 ?? 0) + 1
                            fails[m.id] = (n, .now.addingTimeInterval(15 * 60)); pin = ""; Haptics.warning()
                            if n >= 5 { pinFor = nil; show("Too many wrong PINs — \(name(m)) is locked for 15 minutes") }
                        }
                    }
                }
            }
        }
        .presentationDetents([.medium])
    }

    // MARK: Session

    private func session(_ m: AttRecord, _ c: AttRecord) -> some View {
        let stores = build.filter { $0.kind == "store" && $0.companyID == c.id }
        let me = actor(m)
        let myRoles = (c.company.roles ?? []).filter { $0.userID.isEmpty ? $0.name == name(m) : $0.userID == m.member.userID }.map(\.title)
        let myReqs = build.filter { $0.kind == "req" && $0.companyID == c.id && $0.f("a_r") == me }
        let mySteps = build.filter { r in
            r.kind == "req" && r.companyID == c.id && ReqFlow.isOpen(r) &&
                (r.f("o_\(ReqFlow.index(r.status))") == me || myRoles.contains(ReqFlow.roleFor[safe: ReqFlow.index(r.status)] ?? "-"))
        }
        return VStack(spacing: 16) {
            HStack {
                AvatarView(name: name(m), imageData: m.member.photo, size: 48)
                VStack(alignment: .leading) {
                    Text("Hello, \(name(m))").font(.title3.bold())
                    Text(myRoles.isEmpty ? (m.member.designation.isEmpty ? "Staff" : m.member.designation) : myRoles.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Button("Done") { logout() }.buttonStyle(.borderedProminent)
            }
            LazyVGrid(columns: cols, spacing: 14) {
                if mods.contains("attendance") { tile("Punch in / out", "person.badge.clock") { punch(m, c) } }
                if mods.contains("stockreq"), !stores.isEmpty {
                    ForEach(stores) { s in tile("Requirement · \(s.title)", "cart.badge.plus") { raiseIn = s } }
                }
                if mods.contains("grievance") { tile("Grievance / complaint", "exclamationmark.bubble") { voiceType = "grievance" } }
                if mods.contains("feedback") { tile("Give feedback", "star.bubble") { voiceType = "feedback" } }
                if mods.contains("track") { tile("Track my requirements (\(myReqs.filter(ReqFlow.isOpen).count))", "point.topleft.down.to.point.bottomright.curvepath") { showTrack.toggle() } }
            }
            if mods.contains("stockcheck"), !mySteps.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    Text("Waiting for you").font(.headline)
                    ForEach(mySteps) { r in
                        Button { actOn = r } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                Text("\(r.title) · \(r.f("qty")) \(r.f("unit")) — \(r.status)").font(.subheadline.bold()).foregroundStyle(Color.primary)
                                ReqTracker(r: r, compact: true)
                            }
                            .padding().frame(maxWidth: .infinity, alignment: .leading).lookCard(padding: 2)
                        }
                    }
                }
            }
            if showTrack {
                VStack(alignment: .leading, spacing: 10) {
                    Text("My requirements").font(.headline)
                    if myReqs.isEmpty { Text("None yet.").foregroundStyle(.secondary) }
                    ForEach(myReqs.sorted { $0.createdAt > $1.createdAt }.prefix(10)) { r in
                        VStack(alignment: .leading, spacing: 6) { Text("\(r.title) · \(r.f("qty")) \(r.f("unit"))").font(.subheadline.bold()); ReqTracker(r: r) }
                            .padding().lookCard(padding: 2)
                    }
                }
            }
            Text("You'll be logged out after 45 seconds without a touch.").font(.caption).foregroundStyle(.secondary)
        }
        .sheet(isPresented: Binding(get: { voiceType != nil }, set: { if !$0 { voiceType = nil } })) {
            VoiceFileView(company: c, type: voiceType ?? "grievance", name: name(m), userID: m.member.userID, via: "kiosk") { done($0) }
        }
    }

    private func tile(_ title: String, _ icon: String, action: @escaping () -> Void) -> some View {
        Button { lastTouch = .now; Haptics.tap(); action() } label: {
            VStack(spacing: 10) {
                Image(systemName: icon).font(.system(size: 34))
                Text(title).font(.headline).multilineTextAlignment(.center).foregroundStyle(Color.primary)
            }
            .frame(maxWidth: .infinity, minHeight: 120).padding().lookCard(padding: 4)
        }
        .buttonStyle(PressStyle())
    }

    private func punch(_ m: AttRecord, _ c: AttRecord) {
        if c.company.needPhoto, Presenter.hasCamera {
            Presenter.camera(front: true) { img in
                Task { @MainActor in
                    let loc = await AttLocator.shared.current()
                    let stamped = await GeoStamp.make(img, location: loc, label: "Kiosk punch")
                    finishPunch(m, c, stamped.jpegData(compressionQuality: 0.55))
                }
            }
        } else { finishPunch(m, c, nil) }
    }
    private func finishPunch(_ m: AttRecord, _ c: AttRecord, _ photo: Data?) {
        let r = engine.attPunch(m, company: c, method: "kiosk", photo: photo)
        done("\(name(m)) — \(r == "in" ? "punched in" : "punched out") at \(Date.now.formatted(date: .omitted, time: .shortened))")
    }

    private func done(_ s: String) { Haptics.success(); show(s); logout() }
    private func logout() { member = nil; showTrack = false; pin = "" }
    private func show(_ s: String) {
        withAnimation(.snappy) { banner = s }
        Task { @MainActor in try? await Task.sleep(for: .seconds(3)); withAnimation { if banner == s { banner = nil } } }
    }
}
