import SwiftUI
import UserNotifications

/// Settings → Notifications: choose which kinds of notifications reach you.
struct NotificationSettingsView: View {
    @State private var muted = AppGroup.mutedKinds
    @State private var previews = AppGroup.showPreviews
    @State private var allowed = true
    @State private var testing = false
    @State private var testLines: [String] = []

    var body: some View {
        List {
            if !allowed {
                Section {
                    Button("Notifications are off for iTeam — open Settings", systemImage: "bell.slash") {
                        if let u = URL(string: UIApplication.openNotificationSettingsURLString) { UIApplication.shared.open(u) }
                    }
                }
            }
            Section {
                Button(testing ? "Sending…" : "Send me a test notification", systemImage: "bell.badge") {
                    testing = true; testLines = []
                    Task {
                        let s = await UNUserNotificationCenter.current().notificationSettings()
                        allowed = s.authorizationStatus == .authorized || s.authorizationStatus == .provisional
                        var lines = ["This iPhone: notifications " + (allowed ? "allowed" : "OFF — turn them on in iPhone Settings → iTeam → Notifications")]
                        if UserDefaults.standard.string(forKey: "relay.push") == nil { lines.append("This iPhone has no push token from Apple yet — keep iTeam open on Wi-Fi a minute and try again") }
                        do {
                            for d in try await RelayClient.shared.testPush() {
                                let pf = (d["platform"] as? String) == "ios" ? "iPhone" : ((d["platform"] as? String) == "android" ? "Android phone" : "PC")
                                lines.append("\(pf)\((d["thisDevice"] as? Bool) == true ? " (this one)" : ""): \(d["result"] as? String ?? "?")")
                            }
                        } catch { lines.append("Server: \(error.localizedDescription)") }
                        testLines = lines; testing = false
                    }
                }.disabled(testing)
                ForEach(testLines, id: \.self) { Text($0).font(.footnote) }
            } footer: { Text("A notification should arrive within a few seconds (lock the phone or go to the home screen to see it).") }
            Section {
                Toggle("Show message previews", isOn: $previews)
                    .onChange(of: previews) { _, v in AppGroup.showPreviews = v }
            }
            Section {
                ForEach(NotifyRoute.kinds) { k in
                    Toggle(isOn: Binding(get: { !muted.contains(k.id) }, set: { on in
                        if on { muted.remove(k.id) } else { muted.insert(k.id) }
                        AppGroup.mutedKinds = muted
                    })) { Label(k.title, systemImage: k.icon) }
                }
            } header: { Text("Notify me about") } footer: {
                Text("Turned-off kinds arrive silently, with nothing shown. Tapping a notification opens the exact item — the task, case update, meeting or bill. Muting a single chat is in that chat's info.")
            }
        }
        .lookScreen()
        .navigationTitle("Notifications")
        .task {
            let s = await UNUserNotificationCenter.current().notificationSettings()
            allowed = s.authorizationStatus == .authorized || s.authorizationStatus == .provisional
        }
    }
}
