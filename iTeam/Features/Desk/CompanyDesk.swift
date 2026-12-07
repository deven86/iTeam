import CryptoKit
import SwiftData
import SwiftUI

// MARK: - 🛎️ Company desk (kiosk iPad)
//
// A company device (usually an iPad on the reception counter) that outsiders — vendors, clients, visitors — chat with.
// When the desk is on, on THIS device:
//   • Auto-accept: message requests and strangers' groups are accepted at once.
//   • Auto-welcome: the first message from a person gets the welcome and the company profile.
//   • Auto-answers (bot): keywords → ready answers; "menu" / "help" lists the topics.
//   • Away message outside office hours.
//   • Informant: every outsider message is passed to the company's admin group, so staff can follow up.
// Settings live on this device only. Same on Android (CompanyDesk.kt).

struct DeskFAQ: Codable, Identifiable, Hashable {
    var id = UUID().uuidString
    /// Comma-separated words, e.g. "price, rate, cost".
    var keywords = ""
    var answer = ""
    var words: [String] { keywords.lowercased().split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty } }
}

struct DeskSettings: Codable, Equatable {
    var on = false
    var company = ""
    var welcome = "Welcome! 🙏 Thank you for contacting us. Our team will reply soon. Type “menu” to see quick answers."
    var about = ""
    var address = ""
    var phone = ""
    var email = ""
    var website = ""
    var hoursOn = false
    /// Minutes from midnight.
    var open = 570
    var close = 1110
    /// Calendar weekdays (1 = Sunday).
    var days: [Int] = [2, 3, 4, 5, 6, 7]
    var away = "We're closed right now. We'll reply when the office opens."
    var faqs: [DeskFAQ] = []
    var informant = true
    var autoAccept = true
    var pinHash = ""
}

@MainActor
final class CompanyDesk: ObservableObject {
    static let shared = CompanyDesk()
    @Published var s: DeskSettings { didSet { save() } }
    @Published var kiosk = false

    private init() {
        s = (UserDefaults.standard.data(forKey: "desk.settings")).flatMap { try? JSONDecoder().decode(DeskSettings.self, from: $0) } ?? DeskSettings()
    }
    private func save() { UserDefaults.standard.set(try? JSONEncoder().encode(s), forKey: "desk.settings") }

    static func hash(_ pin: String) -> String { SHA256.hash(data: Data(("desk:" + pin).utf8)).map { String(format: "%02x", $0) }.joined() }

    // MARK: Once-per-person memory (on this device)
    private func last(_ key: String) -> Date? {
        (UserDefaults.standard.dictionary(forKey: "desk.seen") as? [String: Double])?[key].map { Date(timeIntervalSince1970: $0) }
    }
    private func mark(_ key: String) {
        var d = (UserDefaults.standard.dictionary(forKey: "desk.seen") as? [String: Double]) ?? [:]
        d[key] = Date.now.timeIntervalSince1970
        if d.count > 3000 { d = d.filter { $0.value > Date.now.timeIntervalSince1970 - 90 * 86400 } }
        UserDefaults.standard.set(d, forKey: "desk.seen")
    }

    var isOpenNow: Bool {
        guard s.hoursOn else { return true }
        let c = Calendar.current, now = Date.now
        let m = c.component(.hour, from: now) * 60 + c.component(.minute, from: now)
        return s.days.contains(c.component(.weekday, from: now)) && m >= s.open && m < s.close
    }

    static func time(_ m: Int) -> String { String(format: "%d:%02d", m / 60, m % 60) }

    func companyName(_ engine: SyncEngine) -> String { engine.attRecord(s.company)?.company.name ?? engine.myName }

    /// The company profile card outsiders get with the welcome.
    func profileText(_ engine: SyncEngine) -> String {
        var l = ["🏢 " + companyName(engine)]
        if !s.about.isEmpty { l.append(s.about) }
        if !s.address.isEmpty { l.append("📍 " + s.address) }
        if !s.phone.isEmpty { l.append("📞 " + s.phone) }
        if !s.email.isEmpty { l.append("✉️ " + s.email) }
        if !s.website.isEmpty { l.append("🌐 " + s.website) }
        if s.hoursOn {
            let names = Calendar.current.shortWeekdaySymbols
            l.append("🕘 " + s.days.sorted().map { names[$0 - 1] }.joined(separator: ", ") + " · \(Self.time(s.open))–\(Self.time(s.close))")
        }
        let roles = engine.attRecord(s.company)?.company.roles ?? []
        if !roles.isEmpty {
            l.append("👥 " + roles.prefix(8).map { r in r.title + (r.name.isEmpty ? "" : " — " + r.name) + (r.phone.isEmpty ? "" : " (\(r.phone))") }.joined(separator: "\n"))
        }
        return l.joined(separator: "\n")
    }

    var menuText: String {
        guard !s.faqs.isEmpty else { return "" }
        return "📋 Ask me about:\n" + s.faqs.compactMap { $0.words.first }.map { "• " + $0 }.joined(separator: "\n")
    }

    /// Strangers' groups wait for Join / Leave on a normal phone; the desk joins them.
    func acceptGroup(_ c: Conversation, engine: SyncEngine) {
        guard s.on, s.autoAccept, c.pendingInvite else { return }
        c.pendingInvite = false
        engine.save()
    }

    /// Called after a message from someone else is saved on this device.
    func incoming(convID: String, from: String, text: String, at: Date, engine: SyncEngine) {
        guard s.on, from != engine.me, at > Date.now.addingTimeInterval(-15 * 60),
              let conv = engine.conversation(convID), !conv.isGroup, convID.hasPrefix("d_") else { return }
        // Auto-accept the message request.
        if s.autoAccept, let c = engine.contact(from), c.isRequest || !c.saved {
            c.saved = true; c.isRequest = false; engine.save()
        }
        // Never answer my own company's staff as if they were outsiders.
        if let co = engine.attRecord(s.company)?.company, co.isStaff(from) { return }
        let who = engine.name(of: from)
        let lower = text.lowercased()
        var replies: [String] = []
        if last("welcome." + from) == nil {
            mark("welcome." + from)
            replies.append(s.welcome)
            replies.append(profileText(engine))
            if !menuText.isEmpty { replies.append(menuText) }
        } else if ["menu", "help", "hi", "hello", "options"].contains(lower.trimmingCharacters(in: .whitespacesAndNewlines.union(.punctuationCharacters))), !menuText.isEmpty {
            replies.append(menuText)
        }
        if !isOpenNow, (last("away." + from) ?? .distantPast) < Date.now.addingTimeInterval(-6 * 3600) {
            mark("away." + from); replies.append(s.away)
        }
        for f in s.faqs where !f.answer.isEmpty && f.words.contains(where: { lower.contains($0) }) {
            let k = "faq.\(f.id).\(from)"
            if (last(k) ?? .distantPast) < Date.now.addingTimeInterval(-10 * 60) { mark(k); replies.append(f.answer) }
        }
        for r in replies where !r.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            engine.sendText("🤖 " + r, in: conv)
        }
        // Informant: pass it on to the company's admin group.
        if s.informant, let co = engine.attRecord(s.company)?.company, !co.adminConvID.isEmpty, let g = engine.conversation(co.adminConvID) {
            let first = replies.contains(s.welcome) ? " (new)" : ""
            engine.sendText("🛎️ Desk · \(who)\(first): \(text.prefix(300))", in: g)
        }
    }
}

// MARK: - Settings screen

struct CompanyDeskSettingsView: View {
    @EnvironmentObject var engine: SyncEngine
    @ObservedObject private var desk = CompanyDesk.shared
    @Query(filter: #Predicate<AttRecord> { $0.kind == "company" && !$0.deleted }) private var companies: [AttRecord]
    @State private var pin = ""

    private var mine: [AttRecord] { companies.filter { $0.company.isStaff(engine.me) } }

    var body: some View {
        Form {
            Section {
                Toggle("Company desk on this device", isOn: $desk.s.on)
                Picker("Company", selection: $desk.s.company) {
                    Text("Choose").tag("")
                    ForEach(mine) { c in Text(c.company.name).tag(c.companyID) }
                }
                if desk.s.on && !desk.s.company.isEmpty {
                    Button { desk.kiosk = true } label: { Label("Start the desk screen (kiosk)", systemImage: "ipad.landscape") }
                }
            } footer: {
                Text("Use a company iPad or phone on the counter. Vendors, clients and visitors scan its QR code and chat with your company. Settings stay on this device.")
            }
            Section("Automatic") {
                Toggle("Auto-accept new chats and groups", isOn: $desk.s.autoAccept)
                Toggle("Tell the admin group about every message (informant)", isOn: $desk.s.informant)
            }
            Section("Welcome") {
                TextField("Welcome message", text: $desk.s.welcome, axis: .vertical).lineLimit(2...5)
            }
            Section {
                TextField("About the company", text: $desk.s.about, axis: .vertical).lineLimit(2...6)
                TextField("Address", text: $desk.s.address, axis: .vertical)
                TextField("Phone", text: $desk.s.phone).keyboardType(.phonePad)
                TextField("Email", text: $desk.s.email).keyboardType(.emailAddress).textInputAutocapitalization(.never)
                TextField("Website", text: $desk.s.website).keyboardType(.URL).textInputAutocapitalization(.never)
            } header: { Text("Company profile") } footer: { Text("Sent with the welcome, together with the company's people from the company profile.") }
            Section("Office hours") {
                Toggle("Use office hours", isOn: $desk.s.hoursOn)
                if desk.s.hoursOn {
                    Stepper("Opens \(CompanyDesk.time(desk.s.open))", value: $desk.s.open, in: 0...1410, step: 30)
                    Stepper("Closes \(CompanyDesk.time(desk.s.close))", value: $desk.s.close, in: 30...1440, step: 30)
                    HStack {
                        ForEach(1...7, id: \.self) { d in
                            let on = desk.s.days.contains(d)
                            Button(String(Calendar.current.veryShortWeekdaySymbols[d - 1])) {
                                if on { desk.s.days.removeAll { $0 == d } } else { desk.s.days.append(d) }
                            }
                            .buttonStyle(.bordered).tint(on ? .accentColor : .secondary)
                        }
                    }
                    TextField("Away message", text: $desk.s.away, axis: .vertical).lineLimit(2...4)
                }
            }
            Section {
                ForEach($desk.s.faqs) { $f in
                    VStack(alignment: .leading) {
                        TextField("Words (e.g. price, rate, cost)", text: $f.keywords).font(.subheadline.weight(.semibold))
                        TextField("Answer", text: $f.answer, axis: .vertical).lineLimit(1...5)
                    }
                }
                .onDelete { desk.s.faqs.remove(atOffsets: $0) }
                Button("Add an auto-answer", systemImage: "plus") { desk.s.faqs.append(DeskFAQ()) }
            } header: { Text("Auto-answers (bot)") } footer: { Text("When a message has one of the words, the answer is sent at once. “menu” lists the topics.") }
            Section {
                SecureField(desk.s.pinHash.isEmpty ? "Set a 4-digit PIN" : "PIN is set — type a new one to change", text: $pin).keyboardType(.numberPad)
                    .onSubmit { savePin() }
                Button("Save PIN") { savePin() }.disabled(pin.count < 4)
            } header: { Text("Leaving the desk screen") } footer: {
                Text("The PIN is asked before leaving the desk screen. For a locked kiosk also turn on Settings → Accessibility → Guided Access on the iPad.")
            }
        }
        .navigationTitle("Company desk")
    }

    private func savePin() {
        guard pin.count >= 4 else { return }
        desk.s.pinHash = CompanyDesk.hash(pin); pin = ""; Haptics.success()
    }
}

// MARK: - The desk screen (kiosk)

struct DeskKioskView: View {
    @EnvironmentObject var engine: SyncEngine
    @ObservedObject private var desk = CompanyDesk.shared
    @Environment(\.look) private var look
    @Query(filter: #Predicate<Conversation> { $0.kind == "direct" && !$0.left }, sort: \Conversation.lastActivity, order: .reverse) private var chats: [Conversation]
    @State private var open: String?
    @State private var leaving = false
    @State private var pin = ""

    var body: some View {
        NavigationStack {
            GeometryReader { geo in
                let wide = geo.size.width > 700
                let layout = wide ? AnyLayout(HStackLayout(alignment: .top, spacing: 24)) : AnyLayout(VStackLayout(spacing: 18))
                ScrollView {
                    layout {
                        welcomeCard.frame(maxWidth: wide ? 420 : .infinity)
                        chatList.frame(maxWidth: .infinity)
                    }
                    .padding()
                }
            }
            .lookScreen()
            .navigationTitle(desk.companyName(engine))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Leave desk") { leaving = true } } }
            .navigationDestination(item: $open) { id in ChatView(convID: id) }
            .alert("Leave the desk screen?", isPresented: $leaving) {
                if !desk.s.pinHash.isEmpty { SecureField("PIN", text: $pin).keyboardType(.numberPad) }
                Button("Leave") {
                    if desk.s.pinHash.isEmpty || CompanyDesk.hash(pin) == desk.s.pinHash { desk.kiosk = false } else { Haptics.warning() }
                    pin = ""
                }
                Button("Cancel", role: .cancel) { pin = "" }
            }
        }
        .onAppear { UIApplication.shared.isIdleTimerDisabled = true }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
    }

    private var welcomeCard: some View {
        VStack(spacing: 14) {
            if let logo = CompanyBrand.logo(desk.s.company) {
                Image(uiImage: logo).resizable().scaledToFit().frame(maxHeight: 90)
            }
            Text(desk.companyName(engine)).font(.largeTitle.bold()).multilineTextAlignment(.center)
            if !desk.s.about.isEmpty { Text(desk.s.about).multilineTextAlignment(.center).foregroundStyle(look.textSecondary) }
            if let img = QRCode.image(engine.myInvite.url.absoluteString) {
                Image(uiImage: img).interpolation(.none).resizable().scaledToFit().frame(maxWidth: 240)
                    .padding(14).background(.white, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            }
            Text("Scan with iTeam to chat with us").font(.headline)
            Text(desk.isOpenNow ? "We're open — we reply quickly." : desk.s.away).font(.footnote).foregroundStyle(look.textSecondary).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .lookCard()
    }

    private var chatList: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Conversations").font(.title2.bold())
            let shown = chats.filter { !$0.id.hasPrefix("s_") }.prefix(60)
            if shown.isEmpty { Text("No chats yet. When someone scans the code and writes, they appear here.").foregroundStyle(look.textSecondary) }
            ForEach(Array(shown)) { c in
                Button { open = c.id } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(c.title).font(.headline)
                            Text(c.lastPreview).font(.caption).foregroundStyle(look.textSecondary).lineLimit(1)
                        }
                        Spacer()
                        if c.unread > 0 { Text("\(c.unread)").font(.caption.bold()).foregroundStyle(.white).padding(6).background(Circle().fill(look.accent)) }
                    }
                    .padding(12)
                    .background(Color.secondary.opacity(0.08), in: RoundedRectangle(cornerRadius: 14))
                }
                .buttonStyle(.plain)
            }
        }
    }
}
