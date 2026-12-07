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
