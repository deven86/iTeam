import SwiftUI

/// "Notify the team?" — on by default; every change to a shared record then pings everyone in its chat.
enum NotifyTeam {
    static var on: Bool { UserDefaults.standard.object(forKey: "notify.team") as? Bool ?? true }
}

struct NotifyTeamSection: View {
    @AppStorage("notify.team") private var on = true
    var body: some View {
        Section {
            Toggle(isOn: $on) { Label("Notify the team about this change", systemImage: on ? "bell.badge.fill" : "bell.slash") }
        } footer: {
            Text(on ? "Everyone in this record's chat gets a notification." : "Saved quietly — the change still shows in the chat, without a notification.")
        }
    }
}
