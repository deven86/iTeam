import SwiftUI
import UserNotifications

/// Crush 💗 (A29, 13 Dec 2026) — secret hearts inside Rooms, 18+ only, private.
/// You heart someone from their message in a room (long-press → "Secret heart"). They see only how many hearts they
/// have, never from whom. If they heart you too, it's a match: both see the room nickname and both times.
/// The server keeps account IDs only; the nickname and room are kept on this phone when you send the heart.
@MainActor
final class Crush: ObservableObject {
    static let shared = Crush()
    struct Match: Identifiable, Hashable { let id: String; let mine: Date; let theirs: Date }
    struct Sent: Identifiable, Hashable { let id: String; let at: Date }
    @Published var adult = false
    @Published var received = 0
    @Published var matches: [Match] = []
    @Published var sent: [Sent] = []
    @Published var error: String?
    @Published var loaded = false

    /// account ID → "Nickname · Room", saved when I send the heart (the server never stores names).
    private var names: [String: String] {
        get { (UserDefaults.standard.dictionary(forKey: "crush.names") as? [String: String]) ?? [:] }
        set { UserDefaults.standard.set(newValue, forKey: "crush.names") }
    }
    func label(_ id: String) -> String { names[id] ?? String(localized: "Someone from Rooms") }
    func hasHeart(_ id: String) -> Bool { sent.contains { $0.id == id } }

    private func apply(_ o: [String: Any]) {
        adult = o["adult"] as? Bool ?? false
        received = o["received"] as? Int ?? 0
        func d(_ v: Any?) -> Date { Date(timeIntervalSince1970: ((v as? NSNumber)?.doubleValue ?? 0) / 1000) }
        sent = (o["sent"] as? [[String: Any]] ?? []).map { Sent(id: $0["to"] as? String ?? "", at: d($0["at"])) }
        let new = (o["matches"] as? [[String: Any]] ?? []).map { Match(id: $0["user"] as? String ?? "", mine: d($0["mine"]), theirs: d($0["theirs"])) }
        // A new match: a celebration on this phone (once per match).
        var seen = Set(UserDefaults.standard.stringArray(forKey: "crush.seenMatches") ?? [])
        for m in new where !seen.contains(m.id) {
            seen.insert(m.id)
            if loaded {
                let c = UNMutableNotificationContent(); c.title = "💗 It's a match!"; c.body = "\(label(m.id)) picked you too."; c.sound = .default
                UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "crush." + m.id, content: c, trigger: nil))
                Haptics.big()
            }
        }
        UserDefaults.standard.set(Array(seen), forKey: "crush.seenMatches")
        matches = new; loaded = true; error = nil
    }

    func refresh() async {
        do { apply(try await RelayClient.shared.crush()) } catch { self.error = error.localizedDescription }
    }
    func confirmAdult() async {
        do { apply(try await RelayClient.shared.crush(["adult": true])) } catch { self.error = error.localizedDescription }
    }
    func heart(_ id: String, name: String, room: String) async {
        var n = names; n[id] = room.isEmpty ? name : "\(name) · \(room)"; names = n
        do { apply(try await RelayClient.shared.crush(["to": id])); Haptics.success() } catch { self.error = error.localizedDescription }
    }
    func withdraw(_ id: String) async {
        do { apply(try await RelayClient.shared.crush(["to": id, "remove": true])) } catch { self.error = error.localizedDescription }
    }
}

struct CrushView: View {
    @ObservedObject private var crush = Crush.shared
    @State private var confirm18 = false

    var body: some View {
        List {
            if !crush.adult {
                Section {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("💗 Crush is for adults").font(.headline)
                        Text("Send a secret heart to someone in a room. They only see that someone likes them — never who — unless they pick you too. Then you both see it, with the times.")
                            .font(.subheadline).foregroundStyle(.secondary)
                        Toggle("I am 18 or older", isOn: $confirm18)
                        Button("Turn on Crush") { Task { await crush.confirmAdult() } }.buttonStyle(.glassProminent).disabled(!confirm18)
                    }.padding(.vertical, 6)
                }
            } else {
                Section {
                    HStack(spacing: 14) {
                        Text("💗").font(.system(size: 44))
                        VStack(alignment: .leading) {
                            Text(crush.received == 0 ? "No secret hearts yet" : "\(crush.received) \(crush.received == 1 ? "person has" : "people have") a crush on you")
                                .font(.headline)
                            Text("Pick someone too — if it's mutual, you'll both know.").font(.caption).foregroundStyle(.secondary)
                        }
                    }.padding(.vertical, 6)
                }
                Section("Matches") {
                    if crush.matches.isEmpty { Text("No matches yet.").foregroundStyle(.secondary) }
                    ForEach(crush.matches) { m in
                        VStack(alignment: .leading, spacing: 3) {
                            Text("💞 \(crush.label(m.id))").font(.headline)
                            Text("You picked them \(m.mine.formatted(date: .abbreviated, time: .shortened))").font(.caption)
                            Text("They picked you \(m.theirs.formatted(date: .abbreviated, time: .shortened))").font(.caption)
                        }
                    }
                }
                Section {
                    if crush.sent.isEmpty { Text("Long-press someone's message in a room and tap “Secret heart”.").foregroundStyle(.secondary) }
                    ForEach(crush.sent) { s in
                        HStack {
                            VStack(alignment: .leading) {
                                Text(crush.label(s.id))
                                Text(s.at.formatted(date: .abbreviated, time: .shortened)).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Button("Withdraw") { Task { await crush.withdraw(s.id) } }.buttonStyle(.bordered)
                        }
                    }
                } header: { Text("My hearts (\(crush.sent.count) of 20)") } footer: {
                    Text("Withdrawing leaves no trace. Nobody can see who you picked.")
                }
            }
            if let e = crush.error { Section { Text(e).foregroundStyle(.red).font(.caption) } }
        }
        .lookScreen()
        .navigationTitle("Crush 💗")
        .refreshable { await crush.refresh() }
        .task { await crush.refresh() }
    }
}

/// On a contact's info page: send or withdraw a secret heart to someone you chat with (same rules as Rooms).
struct ContactCrushRow: View {
    let peer: String
    let name: String
    @ObservedObject private var crush = Crush.shared
    var body: some View {
        Section {
            if !crush.loaded { ProgressView() }
            else if !crush.adult {
                NavigationLink { CrushView() } label: { Label("Crush 💗 (18+) — turn on first", systemImage: "heart") }
            } else if crush.matches.contains(where: { $0.id == peer }) {
                Label("💞 It's a match — you picked each other", systemImage: "heart.fill").foregroundStyle(.pink)
            } else if crush.hasHeart(peer) {
                Button("Withdraw secret heart", systemImage: "heart.slash") { Task { await crush.withdraw(peer) } }
            } else {
                Button("Secret heart 💗", systemImage: "heart") { Task { await crush.heart(peer, name: name, room: "") } }.tint(.pink)
            }
        } footer: {
            Text("Crush (18+): \(name) sees only that someone likes them — never who — unless they pick you too.")
        }
        .lookRows()
        .task { if !crush.loaded { await crush.refresh() } }
    }
}
