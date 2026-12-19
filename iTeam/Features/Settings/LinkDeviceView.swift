import SwiftUI
import VisionKit

/// Settings → Link a computer or phone (19 Dec 2026), like WhatsApp Web: scan the QR code a Windows PC or an Android
/// phone shows under “Link with my iPhone”. That device then uses this account — the same chats, matters and meetings —
/// and gets the history from this iPhone.
struct LinkDeviceView: View {
    @EnvironmentObject private var engine: SyncEngine
    @Environment(\.look) private var look
    @State private var code: String?
    @State private var busy = false
    @State private var done: String?
    @State private var error: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("On the computer or Android phone, choose “Link with my iPhone”, then point this camera at the code it shows.")
                    .font(.subheadline)
                if let done {
                    Label(done, systemImage: "checkmark.seal.fill").font(.headline).foregroundStyle(.green).lookCard()
                } else if DataScannerViewController.isSupported && DataScannerViewController.isAvailable {
                    QRScanner { text in
                        guard !busy, code == nil, done == nil else { return }
                        if SyncEngine.isLinkCode(text) { code = text } else { error = String(localized: "That isn't an iTeam link code.") }
                    }
                    .frame(height: 360)
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                } else {
                    Text("The camera scanner isn't available on this device.").font(.subheadline).lookCard()
                }
                if busy { ProgressView("Linking…") }
                if let error { Text(error).font(.footnote).foregroundStyle(.red) }
                Text("This iPhone hands the device your account's security key, sealed so only that device can open it. iTeam's server never sees it. Your chats, matters and meetings then go to it in the background.")
                    .font(.footnote).foregroundStyle(look.textSecondary)
            }
            .padding()
        }
        .lookScreen()
        .navigationTitle("Link a computer or phone")
        .confirmationDialog("Link this device to your account?", isPresented: Binding(get: { code != nil && !busy }, set: { if !$0 { code = nil } }),
                            titleVisibility: .visible) {
            Button("Link it") { link() }
            Button("Cancel", role: .cancel) { code = nil }
        } message: {
            Text("It will see and edit your chats, matters, tasks and meetings, like this iPhone. You can only link a device you are holding.")
        }
    }

    private func link() {
        guard let qr = code else { return }
        busy = true; error = nil
        Task {
            do {
                let kind = try await engine.linkDevice(qr: qr)
                done = kind == "android" ? String(localized: "Android phone linked. Your history is on its way.")
                    : String(localized: "Computer linked. Your history is on its way.")
                Haptics.success()
            } catch {
                self.error = error.localizedDescription
                Haptics.warning()
            }
            busy = false; code = nil
        }
    }
}
