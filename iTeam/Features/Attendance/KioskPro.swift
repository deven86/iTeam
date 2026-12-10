import SwiftData
import SwiftUI
import PhotosUI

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
    /// Wallpaper behind the kiosk on this device: "" app look · "sky" · "grad:<name>" · "scene:<slug>" · "photo".
    @AppStorage("kiosk.wall") private var wall = ""
    @AppStorage("kiosk.wallVer") private var wallVer = 0
    /// Other companies of the same owner / admin that people may choose on this kiosk (comma-separated ids).
    @AppStorage("kiosk.companies") private var extraCompanies = ""
    @AppStorage("app.lang") private var lang = "system"
    @State private var settings = false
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
    @Environment(\.horizontalSizeClass) private var hSize
    /// iPad at the door: bigger name tiles, easier to hit from a step away.
    private var big: Bool { hSize == .regular }
    private var cols: [GridItem] { [GridItem(.adaptive(minimum: big ? 190 : 120), spacing: big ? 18 : 14)] }

    init(companyIDs: [String]) {
        self.companyIDs = companyIDs
        _att = Query(filter: #Predicate<AttRecord> { !$0.deleted && ($0.kind == "company" || $0.kind == "member") })
    }

    private var companies: [AttRecord] {
        let extra = Set(extraCompanies.split(separator: ",").map(String.init))
        let me = engine.me
        return att.filter { $0.kind == "company" && (companyIDs.contains($0.id) || (extra.contains($0.id) && $0.company.isStaff(me))) }
            .sorted { $0.company.name.localizedCaseInsensitiveCompare($1.company.name) == .orderedAscending }
    }
    private var company: AttRecord? { companies.first { $0.id == companyID } ?? (companies.count == 1 ? companies.first : nil) }
    private var mods: [String] { company?.company.kioskModules ?? ["attendance", "stockreq", "track", "grievance", "feedback"] }
    private func members(_ c: AttRecord) -> [AttRecord] { att.filter { $0.kind == "member" && $0.companyID == c.id }.sorted { name($0) < name($1) } }
    private func name(_ m: AttRecord) -> String {
        // The name on the member's own record first. On a shared kiosk "You" (whoever set the iPad up) and "Someone"
        // (a member this iPad has no chat with) are not names anyone can find and tap.
        let own = "\(m.member.first) \(m.member.last)".trimmingCharacters(in: .whitespaces)
        if !own.isEmpty { return own }
        if m.member.isUser, m.member.userID == engine.me { return engine.myName.isEmpty ? engine.name(of: engine.me) : engine.myName }
        return m.member.isUser ? engine.name(of: m.member.userID) : ""
    }
    private func actor(_ m: AttRecord) -> String { m.member.isUser ? m.member.userID : "name:" + name(m) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 18) {
                    clock.padding(.horizontal, 18).padding(.vertical, 10)
                        .background { if !wall.isEmpty { RoundedRectangle(cornerRadius: 22, style: .continuous).fill(.ultraThinMaterial) } }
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
            .modifier(KioskWall(wall: wall, version: wallVer))
            .navigationTitle(company?.company.name ?? "Kiosk")
            .onAppear { CrashReporter.shared.crumb("kiosk pro") }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Exit kiosk") { Task { if await DeviceAuth.check("Exit Kiosk Pro") { kioskLock = ""; dismiss() } } }
                }
                ToolbarItemGroup(placement: .primaryAction) {
                    if member == nil, companies.count > 1, !companyID.isEmpty {
                        Button("Companies", systemImage: "building.2") { companyID = "" }
                    }
                    // Anyone at the kiosk may change the language.
                    Menu {
                        ForEach(AppLanguage.options, id: \.0) { o in
                            Button { lang = o.0; Haptics.tap() } label: { if lang == o.0 { Label(o.1, systemImage: "checkmark") } else { Text(o.1) } }
                        }
                    } label: { Label("Language", systemImage: "globe") }
                    // Wallpaper and which companies appear here: the owner / admin only.
                    Button("Kiosk settings", systemImage: "gearshape") { Task { if await DeviceAuth.check("Change the kiosk settings") { settings = true } } }
                }
            }
            .sheet(isPresented: $settings) { KioskSettingsView(fixed: companyIDs) }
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
        .onChange(of: extraCompanies) { _, _ in
            if companies.count == 1 { companyID = companies[0].id } else if member == nil { companyID = "" }
        }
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
            Text("Choose your company").font(.title3.bold()).modifier(KioskCaption(on: !wall.isEmpty))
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
            Text("Tap your name").font(.title3.bold()).modifier(KioskCaption(on: !wall.isEmpty))
            LazyVGrid(columns: cols, spacing: 14) {
                ForEach(members(c)) { m in
                    Button { tap(m) } label: {
                        VStack(spacing: 6) {
                            AvatarView(name: name(m), imageData: m.member.photo, size: big ? 100 : 64)
                            Text(name(m)).font(big ? .title3.weight(.semibold) : .subheadline.weight(.semibold)).foregroundStyle(Color.primary).lineLimit(1)
                        }
                        .frame(maxWidth: .infinity).padding(big ? 18 : 10).personTheme(m.member.userID).lookCard(padding: 4)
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
            Presenter.selfie(blink: c.company.faceCheck == "blink") { img, live in
                Task { @MainActor in
                    if c.company.faceCheck != "off", let why = await PhotoCheck.problem(img) { Haptics.warning(); Presenter.alert("Retake the selfie", why); return }
                    let loc = await AttLocator.shared.current()
                    let stamped = await GeoStamp.make(img, location: loc, label: "Kiosk punch" + Presenter.blinkNote(live))
                    finishPunch(m, c, stamped.jpegData(compressionQuality: 0.55))
                }
            }
        } else { finishPunch(m, c, nil) }
    }
    private func finishPunch(_ m: AttRecord, _ c: AttRecord, _ photo: Data?) {
        let r = engine.attPunch(m, company: c, method: "kiosk", photo: photo)
        done(r == "in" || r == "out" ? "\(name(m)) — \(r == "in" ? "punched in" : "punched out") at \(Date.now.formatted(date: .omitted, time: .shortened))"
             : r == "soon" ? "\(name(m)) — punched in a moment ago. Punch out after a minute." : "\(name(m)) — already punched in and out today")
    }

    private func done(_ s: String) { Haptics.success(); show(s); logout() }
    private func logout() { member = nil; showTrack = false; pin = "" }
    private func show(_ s: String) {
        withAnimation(.snappy) { banner = s }
        Task { @MainActor in try? await Task.sleep(for: .seconds(3)); withAnimation { if banner == s { banner = nil } } }
    }
}


// MARK: - Kiosk wallpaper, companies and language (this device only)

/// A soft plate behind loose text so it stays readable on a wallpaper.
private struct KioskCaption: ViewModifier {
    let on: Bool
    func body(content: Content) -> some View {
        if on { content.padding(.horizontal, 14).padding(.vertical, 6).background(.ultraThinMaterial, in: Capsule()) } else { content }
    }
}

struct KioskWall: ViewModifier {
    let wall: String
    let version: Int
    func body(content: Content) -> some View {
        if wall.isEmpty { content.lookScreen() }
        else { content.scrollContentBackground(.hidden).background { KioskBackdrop(wall: wall, version: version).ignoresSafeArea() } }
    }
}

struct KioskBackdrop: View {
    let wall: String
    let version: Int
    static let gradients: [(name: String, colors: [UInt32])] = [
        ("Violet", [0x4B2FBF, 0xB06AB3]), ("Ocean", [0x0F9B8E, 0x3A7BD5]), ("Sunrise", [0xF7971E, 0xFFD200]),
        ("Forest", [0x11998E, 0x38EF7D]), ("Rose", [0xF0567A, 0x7B3FE4]), ("Night", [0x0F2027, 0x2C5364]),
    ]

    var body: some View {
        if wall == "sky" {
            TimeOfDayBackdrop()
        } else if wall == "photo", let img = WallpaperStore.image("kiosk", version: version) {
            GeometryReader { geo in
                Image(uiImage: img).resizable().scaledToFill().frame(width: geo.size.width, height: geo.size.height).clipped()
                    .overlay(Color.black.opacity(0.12))
            }
        } else if wall.hasPrefix("scene:") {
            SceneHomeBackdrop(key: String(wall.dropFirst(6)))
        } else if wall.hasPrefix("grad:"), let g = Self.gradients.first(where: { "grad:" + $0.name == wall }) {
            LinearGradient(colors: g.colors.map { Color(hex: $0) }, startPoint: .topLeading, endPoint: .bottomTrailing)
        } else {
            LookBackdrop()
        }
    }
}

/// Opened from the kiosk after Face ID / passcode: wallpaper, the companies people may choose here, and the language.
struct KioskSettingsView: View {
    /// The company the kiosk was started from: always shown.
    let fixed: [String]
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Environment(\.look) private var look
    @ObservedObject private var store = Store.shared
    @Query(filter: #Predicate<AttRecord> { $0.kind == "company" && !$0.deleted }) private var all: [AttRecord]
    @AppStorage("kiosk.wall") private var wall = ""
    @AppStorage("kiosk.wallVer") private var wallVer = 0
    @AppStorage("kiosk.companies") private var extraCompanies = ""
    @AppStorage("app.lang") private var lang = "system"
    @State private var photo: PhotosPickerItem?
    private let columns = [GridItem(.adaptive(minimum: 92), spacing: 12)]

    private var mine: [AttRecord] {
        let me = engine.me
        return all.filter { $0.company.isStaff(me) }.sorted { $0.company.name.localizedCaseInsensitiveCompare($1.company.name) == .orderedAscending }
    }
    private var extra: Set<String> { Set(extraCompanies.split(separator: ",").map(String.init)) }

    private func swatch<V: View>(_ id: String, _ title: String, @ViewBuilder _ art: () -> V) -> some View {
        Button { wall = id; Haptics.tap() } label: {
            VStack(spacing: 5) {
                art().frame(height: 110).clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(wall == id ? look.accent : Color.secondary.opacity(0.3), lineWidth: wall == id ? 3 : 1))
                Text(title).font(.caption2.weight(.semibold)).foregroundStyle(Color.primary).lineLimit(1)
            }
        }
        .buttonStyle(.plain)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    LazyVGrid(columns: columns, spacing: 12) {
                        swatch("", "App look") { LookBackdrop() }
                        swatch("sky", "Sky by time of day") { LinearGradient(colors: [Color(hex: 0x7EC8FF), Color(hex: 0xFFE7B8)], startPoint: .top, endPoint: .bottom) }
                        ForEach(KioskBackdrop.gradients, id: \.name) { g in
                            swatch("grad:" + g.name, g.name) { LinearGradient(colors: g.colors.map { Color(hex: $0) }, startPoint: .topLeading, endPoint: .bottomTrailing) }
                        }
                        ForEach(SceneSpecs.walls.filter { store.isOwner || store.ownsWall($0.slug) }) { wl in
                            swatch("scene:" + wl.slug, wl.name) {
                                Canvas { g, size in var g = g; ScenePainter.paint(SceneSpecs.homeLayers(wl.slug, part: DayPart.now().rawValue), &g, size.width, size.height, 3) }
                            }
                        }
                        if let img = WallpaperStore.image("kiosk", version: wallVer) {
                            swatch("photo", "Your photo") { Image(uiImage: img).resizable().scaledToFill() }
                        }
                    }
                    .padding(.vertical, 4)
                    PhotosPicker(selection: $photo, matching: .images) { Label("Choose a photo (logo wall, shop front…)", systemImage: "photo.on.rectangle") }
                } header: { Text("Wallpaper behind the kiosk") } footer: {
                    Text("Only on this device. Premium backgrounds you own appear here too and change through the day.")
                }
                Section {
                    ForEach(mine) { c in
                        let isFixed = fixed.contains(c.id)
                        Toggle(isOn: Binding(get: { isFixed || extra.contains(c.id) }, set: { on in
                            var e = extra
                            if on { e.insert(c.id) } else { e.remove(c.id) }
                            extraCompanies = e.sorted().joined(separator: ",")
                        })) { Text(c.company.name) }
                        .disabled(isFixed)
                    }
                } header: { Text("Companies on this kiosk") } footer: {
                    Text("With more than one company switched on, people first choose their company, then tap their name. Only companies where you are the owner or an admin can be added.")
                }
                Section {
                    Picker("Language", selection: $lang) { ForEach(AppLanguage.options, id: \.0) { Text($0.1).tag($0.0) } }
                } footer: { Text("Anyone can also change the language from the globe button on the kiosk.") }
            }
            .navigationTitle("Kiosk settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            .onChange(of: photo) { _, item in
                guard let item else { return }
                Task {
                    if let data = try? await item.loadTransferable(type: Data.self), WallpaperStore.save(data, key: "kiosk") { wallVer += 1; wall = "photo"; Haptics.success() }
                    photo = nil
                }
            }
        }
    }
}
