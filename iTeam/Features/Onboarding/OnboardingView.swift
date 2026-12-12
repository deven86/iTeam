import SwiftUI
import PhotosUI
import CloudKit
import UserNotifications
import AuthenticationServices

/// First run: iCloud check → your name and photo → notifications. No phone number, no sign-up:
/// your iCloud account is your identity, and your security key is created on this device.
struct OnboardingView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @Environment(\.colorScheme) private var colorScheme

    enum Step { case language, region, welcome, icloud, profile, appearance, addPeople, backup, permissions, notifications }
    @State private var step: Step = .language
    @State private var userID = ""
    @State private var name = ""
    @State private var avatar: Data?
    @State private var photoItem: PhotosPickerItem?
    @State private var phone = MyDetails.phone
    @State private var pickFluffy = false
    @State private var showCamera = false
    @State private var busy = false
    @State private var error: String?
    /// iCloud already has a profile for this account but this device has no key yet.
    @State private var needsKey = false

    var body: some View {
        ZStack {
            LookBackdrop()
            ScrollView {
                VStack(spacing: 20) {
                    switch step {
                    case .language:
                        VStack(spacing: 10) {
                            Text("Choose your language").font(.title.bold()).padding(.top, 40)
                            Text("भाषा चुनें · भाषा निवडा").foregroundStyle(.secondary)
                            LanguagePickerView { withAnimation { step = .region } }.frame(minHeight: 420)
                        }
                    case .region: CurrencyPicker { withAnimation { step = .welcome } }.padding(.horizontal)
                    case .welcome: welcome
                    case .icloud: icloud
                    case .profile: profile
                    case .appearance: appearanceStep
                    case .addPeople: addPeopleStep
                    case .backup: backupStep
                    case .permissions:
                        VStack(spacing: 8) {
                            Text("How iTeam uses permissions").font(.title.bold()).padding(.top, 30)
                            PermissionsView(onboarding: true, onDone: finishFromPermissions)
                                .frame(minHeight: 520)
                        }
                    case .notifications: notifications
                    }
                    if let error {
                        Label(error, systemImage: "exclamationmark.triangle.fill")
                            .font(.footnote).foregroundStyle(look.danger)
                            .lookCard()
                    }
                }
                .padding(24)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
            }
        }
        .animation(.spring(response: 0.45, dampingFraction: 0.85), value: step)
    }

    // MARK: Steps

    private var welcome: some View {
        VStack(spacing: 18) {
            AppLogo(size: 84).padding(.top, 40).appear(0)
            Text("Welcome to iTeam").font(.largeTitle.bold()).appear(1)
            Text("Chat with your people. Turn any message into a task.").font(.title3)
                .foregroundStyle(look.textSecondary).multilineTextAlignment(.center).appear(2)
            feature("bubble.left.and.bubble.right.fill", .cyan, "Chats & groups", "One-to-one and group chats with photos and files.").appear(3)
            feature("checklist", .green, "Business Tasks", "Assign work from any message. Whole-group tasks, checklists, deadlines.").appear(4)
            feature("lock.shield.fill", .purple, "Private by design", "End-to-end encrypted. No servers, no phone number, no ads.").appear(5)
            SignInWithAppleButton(.continue) { request in
                request.requestedScopes = [.fullName, .email]
            } onCompletion: { result in
                switch result {
                case .success(let auth):
                    if let cred = auth.credential as? ASAuthorizationAppleIDCredential {
                        Owner.check(cred)
                        // Apple gives the name only the first time: keep it, and reuse it on later sign-ins.
                        if let n = cred.fullName {
                            let full = PersonNameComponentsFormatter().string(from: n).trimmingCharacters(in: .whitespaces)
                            if !full.isEmpty { name = full; _ = Keychain.set(Data(full.utf8), account: "apple.name") }
                        }
                        if name.isEmpty { name = Self.fallbackName() }
                    }
                    withAnimation { step = .icloud }
                    Task { await checkICloud() }
                case .failure(let e):
                    if (e as? ASAuthorizationError)?.code != .canceled {
                        error = "Sign in with Apple didn't work: \(e.localizedDescription)"
                    }
                }
            }
            .signInWithAppleButtonStyle(colorScheme == .dark ? .white : .black)
            .frame(height: 52)
            .clipShape(Capsule())
            .padding(.top, 8)
            .appear(6)
            Text("Your Apple ID is your login. No phone number, no password.")
                .font(.caption).foregroundStyle(look.textSecondary).appear(7)
        }
    }

    private var icloud: some View {
        VStack(spacing: 16) {
            Image(systemName: "icloud.fill").font(.system(size: 60)).foregroundStyle(look.gradient).padding(.top, 50)
            Text("Connecting to iCloud").font(.title2.bold())
            if needsKey {
                Text("This iCloud account already uses iTeam on another device. Your security key comes over through iCloud Keychain — make sure it's on (Settings → your name → iCloud → Passwords & Keychain), then try again.")
                    .font(.subheadline).foregroundStyle(look.textSecondary).multilineTextAlignment(.center)
                Button("Try again") { Task { await checkICloud() } }
                    .buttonStyle(.glassProminent).controlSize(.large)
                Button("Start fresh on this device", role: .destructive) {
                    E2E.createIdentity()
                    needsKey = false
                    step = .profile
                }
                Text("Starting fresh creates a new key. Messages sent to your old key can't be read here, and your contacts will see that your key changed.")
                    .font(.caption).foregroundStyle(look.textSecondary).multilineTextAlignment(.center)
            } else if busy {
                ProgressView().controlSize(.large)
            } else {
                Text("iTeam uses your iCloud account as your identity and to deliver encrypted messages.")
                    .font(.subheadline).foregroundStyle(look.textSecondary).multilineTextAlignment(.center)
                Button("Try again") { Task { await checkICloud() } }.buttonStyle(.glassProminent).controlSize(.large)
            }
        }
    }

    private var profile: some View {
        VStack(spacing: 18) {
            Text("Your profile").font(.largeTitle.bold()).padding(.top, 40)
                .sheet(isPresented: $pickFluffy) { NavigationStack { FluffyAvatarPicker { avatar = $0 } } }
            ZStack(alignment: .bottomTrailing) {
                AvatarView(name: name.isEmpty ? "?" : name, imageData: avatar, size: 110)
                Menu {
                    Button("Take photo", systemImage: "camera") { showCamera = true }
                    PhotosPicker(selection: $photoItem, matching: .images) { Label("Choose from Photos", systemImage: "photo") }
                    Button("Choose a Fluffy", systemImage: "face.smiling") { pickFluffy = true }
                    if avatar != nil { Button("Remove photo", systemImage: "trash", role: .destructive) { avatar = nil } }
                } label: {
                    Image(systemName: "camera.circle.fill").font(.system(size: 32)).foregroundStyle(.white, look.accent)
                }
            }
            .onChange(of: photoItem) { _, item in
                Task {
                    if let data = try? await item?.loadTransferable(type: Data.self) { avatar = Self.avatarData(data) }
                }
            }
            .fullScreenCover(isPresented: $showCamera) {
                CameraPicker { img in
                    if let d = img.jpegData(compressionQuality: 0.9) { avatar = Self.avatarData(d) }
                }
                .ignoresSafeArea()
            }
            Text("Apple doesn't share your Apple ID photo with apps, so pick one here.")
                .font(.caption2).foregroundStyle(look.textSecondary)
            Text("From your Apple ID. You can change it now or later in Settings.")
                .font(.caption2).foregroundStyle(look.textSecondary)
            TextField("Your name (optional)", text: $name)
                .textContentType(.name)
                .font(.title3)
                .padding(14)
                .lookCard(cornerRadius: 16, padding: 0)
            if !MyDetails.email.isEmpty && !MyDetails.isRelay {
                Label(MyDetails.email, systemImage: "envelope.fill")
                    .font(.subheadline).frame(maxWidth: .infinity, alignment: .leading)
                    .padding(14).lookCard(cornerRadius: 16, padding: 0)
            }
            TextField("Mobile number (optional)", text: $phone)
                .textContentType(.telephoneNumber).keyboardType(.phonePad)
                .padding(14)
                .lookCard(cornerRadius: 16, padding: 0)
            Text("People you chat with see your name and photo. Email and mobile stay on this device.")
                .font(.caption).foregroundStyle(look.textSecondary)
            Button {
                MyDetails.phone = phone.trimmingCharacters(in: .whitespaces)
                Task { await saveProfile() }
            } label: {
                Group { if busy { ProgressView() } else { Text("Continue") } }.frame(maxWidth: .infinity)
            }
            .buttonStyle(.glassProminent).controlSize(.large)
            .disabled(busy)
        }
    }

    /// A name without asking: the one Apple gave before, else the start of the shared email, else a neutral default.
    static func fallbackName() -> String {
        if let d = Keychain.get("apple.name"), let s = String(data: d, encoding: .utf8), !s.isEmpty { return s }
        if !MyDetails.email.isEmpty, !MyDetails.isRelay, let first = MyDetails.email.split(separator: "@").first {
            let words = first.split(whereSeparator: { ".-_".contains($0) }).map { $0.prefix(1).uppercased() + $0.dropFirst() }
            let n = words.joined(separator: " ").filter { !$0.isNumber }.trimmingCharacters(in: .whitespaces)
            if n.count >= 2 { return n }
        }
        return "iTeam user"
    }

    /// Pick a look now (can be changed any time in Settings → Appearance).
    private var appearanceStep: some View {
        VStack(spacing: 12) {
            Text("Make it yours").font(.title.bold()).padding(.top, 30)
            Text("Choose a style. You can change it any time in Settings → Appearance.")
                .font(.subheadline).foregroundStyle(look.textSecondary).multilineTextAlignment(.center)
            AppearanceView().frame(minHeight: 420)
            Button { withAnimation { step = .addPeople } } label: { Text("Continue").frame(maxWidth: .infinity) }
                .buttonStyle(.glassProminent).controlSize(.large)
        }
    }

    /// How to add people (iPhone and Android).
    private var addPeopleStep: some View {
        VStack(spacing: 16) {
            Image(systemName: "person.badge.plus").font(.system(size: 60)).foregroundStyle(look.gradient).padding(.top, 50)
            Text("Add your people").font(.title.bold())
            VStack(alignment: .leading, spacing: 12) {
                Label("Show your QR code — they scan it in iTeam (Chats → ＋)", systemImage: "qrcode")
                Label("Or share your invite link on WhatsApp, SMS or email", systemImage: "link")
                Label("Scan their QR, or paste the link they sent you", systemImage: "qrcode.viewfinder")
                Label("Find people and businesses nearby", systemImage: "location.fill")
                Label("Friends on other phones: turn on Settings → Talk to users on other phones", systemImage: "candybarphone")
                Label("Create a group from Chats → ✏️ → New group", systemImage: "person.3.fill")
            }
            .font(.subheadline)
            .lookCard()
            Button { withAnimation { step = .backup } } label: { Text("Continue").frame(maxWidth: .infinity) }
                .buttonStyle(.glassProminent).controlSize(.large)
        }
    }

    @ObservedObject private var backupSvc = Backup.shared
    @State private var confirmNoBackup = false
    /// Warn clearly: chats live only on this phone; without a backup they are lost with the phone.
    private var backupStep: some View {
        VStack(spacing: 18) {
            Image(systemName: "exclamationmark.icloud.fill").font(.system(size: 56)).foregroundStyle(.orange).padding(.top, 30)
            Text("Keep your chats safe").font(.title.bold())
            VStack(alignment: .leading, spacing: 12) {
                Label("Your chats, tasks and files are kept only on this iPhone, end-to-end encrypted.", systemImage: "iphone")
                Label("If you lose or reset the phone, or delete iTeam, without a backup — they are gone forever. iTeam can't recover them.", systemImage: "exclamationmark.triangle.fill")
                    .foregroundStyle(.orange)
                Label("iCloud Backup saves everything encrypted in your own iCloud, every day.", systemImage: "lock.icloud.fill")
            }
            .font(.subheadline)
            .lookCard()
            Toggle("Back up to iCloud automatically", isOn: Binding(get: { backupSvc.auto }, set: { on in
                if on { backupSvc.auto = true } else { confirmNoBackup = true } }))
                .lookCard()
            Button { UserDefaults.standard.set(Date.now, forKey: "backup.warnedAt"); withAnimation { step = .permissions } } label: { Text("Continue").frame(maxWidth: .infinity) }
                .buttonStyle(.glassProminent).controlSize(.large)
        }
        .confirmationDialog("Turn off backup?", isPresented: $confirmNoBackup, titleVisibility: .visible) {
            Button("Turn off — I accept the risk", role: .destructive) { backupSvc.auto = false }
            Button("Keep backup on", role: .cancel) {}
        } message: { Text("Without a backup, losing this phone means losing all your chats.") }
    }

    private var notifications: some View {
        VStack(spacing: 16) {
            Image(systemName: "bell.badge.fill").font(.system(size: 60)).foregroundStyle(look.gradient).padding(.top, 50)
                .symbolEffect(.bounce, options: .nonRepeating)
            Text("Stay in the loop").font(.title.bold())
            VStack(alignment: .leading, spacing: 10) {
                Label("New messages — even when iTeam is closed", systemImage: "bubble.left.fill")
                Label("Tasks assigned to you", systemImage: "person.crop.circle.badge.checkmark")
                Label("Deadline reminders — work offline too", systemImage: "alarm.fill")
            }
            .font(.subheadline)
            .lookCard()
            Text("Message previews are decrypted on your iPhone. Apple only ever carries scrambled data.")
                .font(.caption).foregroundStyle(look.textSecondary).multilineTextAlignment(.center)
            Button {
                Task { await finish(askPermission: true) }
            } label: {
                Group { if busy { ProgressView() } else { Text("Continue") } }.frame(maxWidth: .infinity)
            }
            .buttonStyle(.glassProminent).controlSize(.large).disabled(busy)
        }
    }

    private func feature(_ icon: String, _ color: Color, _ title: String, _ text: String) -> some View {
        HStack(spacing: 14) {
            Image(systemName: icon).font(.title2).foregroundStyle(color).frame(width: 40)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.headline)
                Text(text).font(.caption).foregroundStyle(look.textSecondary)
            }
            Spacer(minLength: 0)
        }
        .lookCard()
    }

    // MARK: Logic

    private func checkICloud() async {
        busy = true
        error = nil
        defer { busy = false }
        let status = await engine.cloud.accountStatus()
        guard status == .available else {
            error = status == .noAccount
                ? "Sign in to iCloud in the Settings app, then come back."
                : "iCloud isn't available right now. Check your connection and that iCloud is on."
            return
        }
        do {
            userID = try await engine.cloud.currentUserID()
            if let remote = try await engine.cloud.fetchProfile(userID) {
                name = remote.name
                avatar = remote.avatar
                if let key = E2E.identity, E2E.publicKeyString(key) == remote.publicKey {
                    needsKey = false
                    step = .profile
                } else if E2E.identity == nil {
                    needsKey = true
                } else {
                    // A different key is on this device; the profile will be updated to it.
                    step = .profile
                }
            } else {
                if E2E.identity == nil { E2E.createIdentity() }
                step = .profile
            }
        } catch {
            self.error = "Couldn't reach iCloud: \(error.cloudMessage). If this is a TestFlight build, the iCloud schema may not be deployed yet."
        }
    }

    private func saveProfile() async {
        busy = true
        error = nil
        defer { busy = false }
        var clean = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if clean.isEmpty { clean = Self.fallbackName() }
        let key = E2E.identity ?? E2E.createIdentity()
        do {
            try await engine.cloud.saveProfile(userID: userID, name: clean, publicKey: E2E.publicKeyString(key), avatar: MyDetails.photoContactsOnly ? nil : avatar)
            name = clean
            step = .appearance
        } catch {
            self.error = "Couldn't save your profile: \(error.cloudMessage)"
        }
    }

    private func finishFromPermissions() { Task { await finish(askPermission: false) } }

    private func finish(askPermission: Bool) async {
        busy = true
        defer { busy = false }
        if askPermission { _ = await Reminders.shared.requestAuthorization() }
        UIApplication.shared.registerForRemoteNotifications()
        try? await engine.cloud.ensureSubscriptions(for: userID)
        UserDefaults.standard.set(true, forKey: "subscriptions.ok")
        engine.saveIdentity(id: userID, name: name, avatar: avatar)
        await engine.sync()
    }

    /// Profile photos are small (they're public in iCloud): 256 px JPEG.
    static func avatarData(_ data: Data) -> Data? {
        guard let img = UIImage(data: data) else { return nil }
        let side = min(img.size.width, img.size.height)
        let crop = CGRect(x: (img.size.width - side) / 2, y: (img.size.height - side) / 2, width: side, height: side)
        let square = UIGraphicsImageRenderer(size: CGSize(width: side, height: side)).image { _ in
            img.draw(at: CGPoint(x: -crop.minX, y: -crop.minY))
        }
        return square.scaled(maxSide: 256).jpegData(compressionQuality: 0.7)
    }
}
