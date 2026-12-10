import SwiftUI
import SwiftData

/// Small pop-up suggestions now and then (asked 10 Dec 2026): "Play X and O with a contact", and "Did you know…?"
/// about one feature each, with Yes / Not now; Yes explains it in a few steps and opens the place.
/// Rules: at most one a day; never over another screen, an open chat or right after the "Recommend iTeam" popup;
/// each one is shown once, and again only after three weeks if it was not answered Yes; a switch in Settings.
/// Every card carries the share line. It opens the invite popup that already exists: the theme behind the chats and
/// the badge point are given when a friend joins with the person's reference code, exactly as before.
struct Tip: Identifiable, Equatable {
    enum Go: String { case xo, attendance, backup, none }
    let id: String
    let icon: String
    let title: String
    let text: String
    let steps: [String]
    let goLabel: String
    let go: Go
    static func == (a: Tip, b: Tip) -> Bool { a.id == b.id }

    static let shareLine = "Share iTeam: get a beautiful theme behind your chats and 1 badge point"

    static let all: [Tip] = [
        Tip(id: "xo", icon: "xmark.circle.fill", title: "Play X and O with a friend",
            text: "Challenge someone from your contacts to a quick game, right inside your chat.",
            steps: ["Pick one of your contacts.", "Tap their name to send the challenge.", "When they accept, you take turns in the chat. The result is written in the chat."],
            goLabel: "Pick a contact", go: .xo),
        Tip(id: "company", icon: "building.2.fill", title: "Did you know? You can set up your own company",
            text: "Attendance, tasks and your team in one place. Do you want to know how?",
            steps: ["Open Attendance.", "Tap New company and give it a name.", "Add your people. Those on iTeam punch in from their own phones; the others you mark yourself.",
                    "The same company then appears in Tasks, Finance, Stock and the other company modules."],
            goLabel: "Open Attendance", go: .attendance),
        Tip(id: "backup", icon: "icloud.and.arrow.up.fill", title: "Did you know? iTeam backs up to your iCloud",
            text: "Chats, photos and company data, locked with your own key. Do you want to know how?",
            steps: ["Open Settings, then Backup.", "Turn on Back up automatically (daily).", "On a new phone, sign in and everything comes back."],
            goLabel: "Open Settings", go: .backup),
        Tip(id: "magic", icon: "sparkles", title: "Did you know? A message can be sent later",
            text: "Magic moment sends it at the day and time you choose. Do you want to know how?",
            steps: ["Open a chat and type your message.", "Press and hold the send button and choose Magic moment (send later).", "Pick the day and time. It appears for them at that moment."],
            goLabel: "OK", go: .none),
        Tip(id: "trail", icon: "point.3.connected.trianglepath.dotted", title: "Did you know? You can connect a meeting, a task and a record",
            text: "The Trail keeps the whole story in one line. Do you want to know how?",
            steps: ["Open any task, meeting or record.", "Under Trail, tap Connect to a meeting, task, record…", "Pick what it led to. Everyone in that chat sees the connection, and one PDF can hold the whole workflow."],
            goLabel: "OK", go: .none),
    ]
}

struct TipChat: Identifiable { let id: String }

@MainActor
final class Tips: ObservableObject {
    static let shared = Tips()
    @Published var showing: Tip?
    @Published var explaining: Tip?
    @Published var pickingContact = false
    @Published var xoChat: TipChat?
    private var checking = false

    static var on: Bool { UserDefaults.standard.object(forKey: "tips.on") as? Bool ?? true }

    private var seen: [String: Double] {
        get { (UserDefaults.standard.dictionary(forKey: "tips.seen") as? [String: Double]) ?? [:] }
        set { UserDefaults.standard.set(newValue, forKey: "tips.seen") }
    }
    private var saidYes: [String] {
        get { UserDefaults.standard.stringArray(forKey: "tips.yes") ?? [] }
        set { UserDefaults.standard.set(newValue, forKey: "tips.yes") }
    }

    /// One never shown; else one last shown three weeks ago or more that was not answered Yes.
    private func next() -> Tip? {
        let s = seen, yes = Set(saidYes), now = Date.now.timeIntervalSince1970
        if let fresh = Tip.all.first(where: { s[$0.id] == nil }) { return fresh }
        return Tip.all.filter { !yes.contains($0.id) && now - (s[$0.id] ?? 0) > 21 * 86_400 }
            .min { (s[$0.id] ?? 0) < (s[$1.id] ?? 0) }
    }

    private static var somethingOnTop: Bool {
        let windows = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
        guard let root = windows.first(where: { $0.isKeyWindow })?.rootViewController else { return true }
        return root.presentedViewController != nil
    }

    /// Called when the app comes to the screen. Looks for a quiet moment for a few minutes, then gives up until next time.
    func checkLater() {
        guard !checking, Self.on else { return }
        checking = true
        Task { @MainActor in
            defer { checking = false }
            for _ in 0..<6 {
                try? await Task.sleep(for: .seconds(45))
                if tryShow() { return }
            }
        }
    }

    /// true = nothing more to try now.
    private func tryShow() -> Bool {
        guard Self.on, showing == nil, explaining == nil, !ScreenshotMode.on, SyncEngine.shared.isSetUp else { return true }
        let d = UserDefaults.standard, now = Date.now.timeIntervalSince1970
        if d.double(forKey: "tips.firstSeen") == 0 { d.set(now, forKey: "tips.firstSeen") }
        // Not on the first day with the app, and at most one a day.
        guard now - d.double(forKey: "tips.firstSeen") > 12 * 3600, now - d.double(forKey: "tips.lastShown") > 20 * 3600 else { return true }
        // Not together with, or soon after, the "Recommend iTeam" popup; never over another screen or an open chat.
        guard !InvitePrompt.shared.show, now - d.double(forKey: "invite.lastShown") > 2 * 3600 else { return false }
        guard UIApplication.shared.applicationState == .active, SyncEngine.shared.openConversation == nil, !Self.somethingOnTop else { return false }
        guard let t = next() else { return true }
        d.set(now, forKey: "tips.lastShown")
        var s = seen; s[t.id] = now; seen = s
        withAnimation(.spring(duration: 0.45)) { showing = t }
        Haptics.tap()
        return true
    }

    func answer(_ t: Tip, yes: Bool) {
        withAnimation(.easeOut(duration: 0.25)) { showing = nil }
        guard yes else { return }
        saidYes = saidYes + [t.id]
        explaining = t
    }

    /// The share line: the invite popup with the person's reference code.
    func share() {
        withAnimation(.easeOut(duration: 0.25)) { showing = nil }
        let wasOpen = explaining != nil
        explaining = nil
        Task { @MainActor in
            if wasOpen { try? await Task.sleep(for: .milliseconds(500)) }   // one sheet has to be gone before the next
            InvitePrompt.shared.show = true
        }
    }

    func go(_ t: Tip) {
        explaining = nil
        let r = Router.shared
        switch t.go {
        case .xo: Task { @MainActor in try? await Task.sleep(for: .milliseconds(500)); pickingContact = true }
        case .attendance: r.go(.attendance)
        case .backup: r.closeModule(); r.tab = .settings
        case .none: break
        }
    }

    func openXO(_ convID: String) {
        pickingContact = false
        Task { @MainActor in try? await Task.sleep(for: .milliseconds(500)); xoChat = TipChat(id: convID) }
    }
}

/// The pop-up card at the bottom of the screen.
struct TipCard: View {
    let tip: Tip
    @ObservedObject private var tips = Tips.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: tip.icon).font(.title3.bold()).foregroundStyle(.white)
                    .frame(width: 44, height: 44)
                    .background(LinearGradient(colors: [Color(hex: 0x7B3FE4), Color(hex: 0xF0567A)], startPoint: .topLeading, endPoint: .bottomTrailing),
                                in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                VStack(alignment: .leading, spacing: 3) {
                    Text(LocalizedStringKey(tip.title)).font(.headline)
                    Text(LocalizedStringKey(tip.text)).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
                Button { tips.answer(tip, yes: false) } label: {
                    Image(systemName: "xmark").font(.footnote.bold()).foregroundStyle(.secondary).padding(8)
                }
                .accessibilityLabel("Close")
            }
            HStack(spacing: 10) {
                Button { tips.answer(tip, yes: true) } label: { Text("Yes, show me").frame(maxWidth: .infinity) }.buttonStyle(.glassProminent)
                Button { tips.answer(tip, yes: false) } label: { Text("Not now").frame(maxWidth: .infinity) }.buttonStyle(.glass)
            }
            Button { tips.share() } label: {
                HStack(spacing: 8) {
                    Text("🎁")
                    Text(LocalizedStringKey(Tip.shareLine)).font(.caption).multilineTextAlignment(.leading)
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right").font(.caption2)
                }
            }
            .buttonStyle(.plain).foregroundStyle(.secondary)
        }
        .padding(16)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 26, style: .continuous))
        .shadow(color: .black.opacity(0.18), radius: 18, y: 8)
    }
}

/// "Yes, show me": the steps, a button that opens the place, and the share line.
struct TipHowView: View {
    let tip: Tip
    @ObservedObject private var tips = Tips.shared
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(Array(tip.steps.enumerated()), id: \.offset) { i, s in
                        HStack(alignment: .top, spacing: 12) {
                            Text("\(i + 1)").font(.footnote.bold()).frame(width: 26, height: 26).background(Color.accentColor.opacity(0.15), in: Circle())
                            Text(LocalizedStringKey(s))
                        }
                    }
                }
                if tip.go != .none {
                    Section {
                        Button { tips.go(tip) } label: { Text(LocalizedStringKey(tip.goLabel)).frame(maxWidth: .infinity) }
                            .buttonStyle(.glassProminent).listRowBackground(Color.clear)
                    }
                }
                Section {
                    Button { tips.share() } label: { Label { Text(LocalizedStringKey(Tip.shareLine)).font(.footnote) } icon: { Image(systemName: "gift.fill") } }
                } footer: { Text("Suggestions like this can be switched off in Settings: Tips and suggestions.") }
            }
            .navigationTitle(LocalizedStringKey(tip.title))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}

/// X and O: which contact to play with.
struct TipContactPicker: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<Contact> { $0.saved }, sort: \Contact.name) private var contacts: [Contact]

    private var people: [Contact] { contacts.filter { !$0.blocked && !$0.userID.hasPrefix("demo_") && $0.userID != engine.me } }

    var body: some View {
        NavigationStack {
            List {
                if people.isEmpty { Text("No contacts yet. Add someone in Chats first, then challenge them.").foregroundStyle(.secondary) }
                ForEach(people) { c in
                    Button {
                        let conv = engine.directConversation(with: c)
                        Tips.shared.openXO(conv.id)
                    } label: { Label(c.name, systemImage: "person.crop.circle") }
                }
            }
            .navigationTitle("Play X and O with…")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}
