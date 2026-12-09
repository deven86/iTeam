import SwiftData
import SwiftUI

/// After a reinstall or a lost phone: ask the company's owner or an admin to send my company data again.
/// Their phone answers by itself (SyncEngine.attRestore) — the company, my member record, my days, leaves and roster,
/// and the keys of the groups we share, so group chats and records from the last 45 days open again.
struct RestoreCompanyView: View {
    @EnvironmentObject var engine: SyncEngine
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @State private var picked: Set<String> = []
    @State private var sent = false

    var body: some View {
        Form {
            Section {
                Text("Lost your data after deleting or reinstalling iTeam? The company's owner and admins still have it. Pick one of them — their phone sends your company data back automatically when it next opens.")
                    .font(.footnote)
            }
            Section("Ask") {
                if contacts.isEmpty {
                    Text("Add your owner or admin first: Chats → + → scan their iTeam code or open their invite link.").foregroundStyle(.secondary)
                }
                ForEach(contacts) { c in
                    Button {
                        if picked.contains(c.userID) { picked.remove(c.userID) } else { picked.insert(c.userID) }
                    } label: {
                        HStack {
                            Text(c.name).foregroundStyle(.primary)
                            Spacer()
                            Image(systemName: picked.contains(c.userID) ? "checkmark.circle.fill" : "circle")
                        }
                    }
                }
            }
            Section {
                Button(sent ? "Asked — the data arrives when their phone syncs" : "Ask for my company data", systemImage: "arrow.triangle.2.circlepath") {
                    for u in picked { if let c = engine.contact(u) { engine.sendText(SyncEngine.restoreAsk, in: engine.directConversation(with: c)) } }
                    sent = true; Haptics.big()
                }
                .disabled(picked.isEmpty || sent)
            } footer: {
                Text("What comes back: the company, your profile there, your attendance days, leaves and roster, and the groups you share. Private chats from before the reinstall can't be read again — they were locked with your old key.")
            }
        }
        .navigationTitle("Restore company data")
    }
}


/// Settings → Deven's Web Network: what it is, getting my data back, and what happened.
struct WebNetworkView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @State private var tick = 0
    @State private var confirm = false
    private let timer = Timer.publish(every: 5, on: .main, in: .common).autoconnect()

    var body: some View {
        Form {
            Section {
                VStack(alignment: .leading, spacing: 8) {
                    Label("Your team's phones protect each other", systemImage: "point.3.connected.trianglepath.dotted").font(.headline)
                    Text("iTeam has no server. Every phone keeps the part of the company's data its person may see. If a phone loses its data — even the owner's — the other phones put it back. Once a day the owner's and admins' phones also compare what they hold and fill each other's gaps.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
            Section {
                if Web.recovering {
                    let hours = max(1, Int(Web.recoverUntil.timeIntervalSinceNow / 3600))
                    Label("Getting your data back — \(hours) h left", systemImage: "arrow.triangle.2.circlepath").foregroundStyle(look.accent)
                    LabeledContent("People asked", value: "\(Web.asked.count)")
                    LabeledContent("Phones that answered", value: "\(Web.helpers.count)")
                    LabeledContent("Items put back", value: "\(Web.received)")
                    ForEach(Web.helpers.sorted { $0.value > $1.value }.prefix(12), id: \.key) { u, n in
                        LabeledContent(engine.name(of: u), value: "\(n) sent").font(.footnote)
                    }
                    Button("Stop accepting copies now") { engine.webStopRecovery(); tick += 1 }
                } else {
                    Button("Get my data back from my team", systemImage: "arrow.down.circle.fill") { confirm = true }
                }
            } header: { Text("Get my data back") } footer: {
                Text("Use this after a reinstall, a new phone or an old backup. Your teammates' phones answer by themselves when they are online; data keeps arriving for up to two days. For those 48 hours this phone accepts copies of your shared data from any teammate. Photos and files older than 45 days, Notes to self and personal Finance are on no other phone — they come back only from your own backup.")
            }
            Section {
                LabeledContent("Last check", value: Web.lastCheck.map { $0.formatted(date: .abbreviated, time: .shortened) } ?? "Not yet")
                if Web.lastHealed > 0 { LabeledContent("Records sent to fill a gap", value: "\(Web.lastHealed)") }
                Button("Check now") { UserDefaults.standard.removeObject(forKey: "web.lastCheck"); engine.webDailyCheck(); tick += 1; Haptics.success() }
            } header: { Text("Daily self-check") } footer: {
                Text("For companies where you are the owner or an admin: attendance and company finance are compared with the other owner / admins, and only the missing records are sent.")
            }
            Section {
                NavigationLink { RestoreCompanyView() } label: { Label("Ask one person (older app versions)", systemImage: "person.fill.questionmark") }
            }
        }
        .navigationTitle("Deven's Web Network")
        .id(tick)
        .onReceive(timer) { _ in tick += 1 }
        .confirmationDialog("Get my data back from my team?", isPresented: $confirm, titleVisibility: .visible) {
            Button("Ask my team") { engine.webStartRecovery(); tick += 1; Haptics.big() }
        } message: { Text("iTeam quietly asks everyone you know on iTeam. For 48 hours this phone accepts copies of your shared data from any of them.") }
    }
}
