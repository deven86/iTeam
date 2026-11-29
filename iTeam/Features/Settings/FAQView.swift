import SwiftUI

/// Settings → Frequently asked questions. Kept short and practical; same list on Android (FAQ.kt).
enum FAQ {
    static let items: [(String, String)] = [
        ("How do I add someone?", "Chats → person-plus button. Show your QR code, scan theirs, or share your invite link on WhatsApp/SMS. They tap it and you're connected."),
        ("Can I chat with Android users?", "Yes. On iPhone turn on Settings → Talk to Android users. Android users install iTeam from iteamchat.in/get.html."),
        ("A message didn't arrive after someone reinstalled iTeam", "Their phone made a new security key. Add them again with their QR code or link — new messages will then work. Old messages on a deleted app can't come back unless they had a backup."),
        ("Are my chats private?", "Yes. Messages and files are end-to-end encrypted on your phone. Nobody else — not even iTeam — can read them."),
        ("How do I back up?", "Settings → Backup. iPhone saves an encrypted, compressed copy to your own iCloud (or Google Drive / OneDrive / Files). Android saves to Google Drive, OneDrive or the phone with your password."),
        ("I got a new phone — how do I get my chats?", "Sign in with the same Apple ID (iPhone) or Google account (Android), then Settings → Backup → Restore."),
        ("Why does a photo show 'tap to download'?", "To save data and space, photos and videos download when you tap them. Files older than 45 days on iCloud can't be downloaded — keep important ones in a Documents folder (case file)."),
        ("How do I free iCloud space?", "Settings → Storage & sync → Manage storage. Delete media or old chats from this phone."),
        ("How does attendance with QR and selfie work?", "The owner sets Punch rules (QR live / today's printed QR, selfie, how long photos are kept). Employees open Attendance → Punch in, scan the QR and take a selfie."),
        ("How do I leave a company?", "Attendance → your company → Resign from company. You leave its chats and stop punching; your past records stay."),
        ("Who pays for modules?", "Core modules are free for life. Professional modules are free for your first year. People you serve (clients, students, patients) never pay."),
        ("Notifications are late or missing", "Settings → Permissions: allow Notifications. On Android also turn off battery optimisation for iTeam."),
        ("How do I report a problem?", "Settings → Help & feedback, or write to deven86@me.com."),
    ]
}

struct FAQView: View {
    @State private var search = ""
    var body: some View {
        List {
            ForEach(FAQ.items.filter { search.isEmpty || $0.0.localizedCaseInsensitiveContains(search) || $0.1.localizedCaseInsensitiveContains(search) }, id: \.0) { q in
                DisclosureGroup {
                    Text(q.1).font(.callout).foregroundStyle(.secondary)
                } label: { Text(q.0).font(.subheadline.bold()) }
            }
        }
        .searchable(text: $search)
        .navigationTitle("Questions & answers")
    }
}


/// In-app language: English / हिन्दी / मराठी, switches instantly ("system" follows the iPhone).
struct AppLanguage: ViewModifier {
    @AppStorage("app.lang") private var lang = "system"
    func body(content: Content) -> some View {
        if lang == "system" { content } else { content.environment(\.locale, Locale(identifier: lang)) }
    }
    static let options: [(String, String)] = [("system", "Same as iPhone"), ("en", "English"), ("hi", "हिन्दी (Hindi)"), ("mr", "मराठी (Marathi)")]
}

/// Language picker (Settings and first setup step).
struct LanguagePickerView: View {
    @AppStorage("app.lang") private var lang = "system"
    var onDone: (() -> Void)? = nil
    var body: some View {
        List {
            Section {
                ForEach(AppLanguage.options, id: \.0) { o in
                    Button { lang = o.0; Haptics.tap() } label: {
                        HStack { Text(o.1).foregroundStyle(.primary); Spacer(); if lang == o.0 { Image(systemName: "checkmark").foregroundStyle(.tint) } }
                    }
                }
            } footer: {
                Text("Hindi and Marathi: partial support now — full support in the next update. Untranslated text shows in English.")
            }
            if let onDone {
                Button { onDone() } label: { Text("Continue").frame(maxWidth: .infinity) }
                    .buttonStyle(.glassProminent).controlSize(.large).listRowBackground(Color.clear)
            }
        }
        .navigationTitle("Language")
    }
}

/// Settings: app version and whether an update is waiting.
struct UpdateStatusView: View {
    @State private var newer: String?
    @State private var checked = false
    @Environment(\.openURL) private var openURL
    private var version: String { (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "") + " (" + (Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "") + ")" }
    var body: some View {
        Group {
            LabeledContent("Installed version", value: version)
            if let v = newer {
                Button { openURL(URL(string: "https://apps.apple.com/app/id\(AppUpdateBanner.appID)")!) } label: {
                    Label("Update available: \(v) — tap to update", systemImage: "arrow.down.app.fill").foregroundStyle(.tint)
                }
            } else {
                Label(checked ? "You have the latest version" : "Checking for updates…", systemImage: checked ? "checkmark.seal.fill" : "clock")
                    .foregroundStyle(.secondary)
            }
            Button("Check again", systemImage: "arrow.clockwise") { Task { checked = false; newer = await AppUpdateBanner.check(); checked = true } }
        }
        .task { newer = await AppUpdateBanner.check(); checked = true }
    }
}
