import SwiftUI
import SwiftData
import PhotosUI
import UserNotifications

/// 13 Dec 2026 (his ask: "very complicated and filled up… rearrange it to look clean and neat"): Settings opens on a short
/// list — profile, then eight groups — and each group is its own page. Nothing was removed; rows only moved.
struct SettingsView: View {
    enum Page: String { case root, general, notifications, look, modules, company, privacy, data, help, shop, store, bottomBar }
    var page: Page = .root
    @AppStorage("crash.send") private var sendCrashes = true
    @AppStorage("digest.daily") private var dailyDigest = true
    @AppStorage("haptics.everyTap") private var tapHaptics = true
    @AppStorage("tips.on") private var tipsOn = true
    @AppStorage(SkySettings.backgroundKey) private var skyOn = true
    @AppStorage(SkySettings.nightDarkKey) private var nightDark = true
    @AppStorage("attribution.on") private var attribution = true
    @EnvironmentObject var router: Router
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var lock: AppLock
    @EnvironmentObject var modules: ModuleRegistry
    @EnvironmentObject var looks: LookManager
    @Environment(\.look) private var look
    @Query(filter: #Predicate<Contact> { $0.saved }, sort: \Contact.name) private var contacts: [Contact]
    @Query(filter: #Predicate<Contact> { $0.blocked }) private var blocked: [Contact]

    @State private var showQR = false
    @State private var editProfile = false
    @State private var previews = AppGroup.showPreviews
    @State private var notifStatus: UNAuthorizationStatus = .notDetermined
    @State private var confirmClear = false
    @State private var cacheSize = 0
    @State private var exportURL: URL?
    @State private var confirmErase = false
    @State private var confirmDeleteAccount = false
    @State private var showPaywall = false
    @State private var showOwnerVerify = false
    @ObservedObject private var store = Store.shared


    var body: some View {
        let _ = RenderCount.tick("Settings")
        if page == .root { NavigationStack { content } } else { content }
    }

    private var pageTitle: LocalizedStringKey {
        switch page {
        case .root: "Settings"
        case .general: "General"
        case .notifications: "Notifications"
        case .look: "Look & feel"
        case .modules: "Modules"
        case .company: "Company & work"
        case .privacy: "Privacy & people"
        case .data: "Data & backup"
        case .help: "Help & about"
        case .shop: "Shop"
        case .store: "Module Store"
        case .bottomBar: "Bottom bar"
        }
    }

    private var content: some View {
        List {
            switch page {
            case .root: rootRows
            case .general: generalRows
            case .notifications: notificationRows
            case .look: lookRows1
            case .modules: moduleRows
            case .company: companyRows
            case .privacy: privacyRows
            case .data: dataRows
            case .help: helpRows
            case .shop: shopRows
            case .store, .bottomBar: EmptyView()
            }
        }
        .listStyle(.insetGrouped)
        .lookScreen()
        .navigationTitle(pageTitle)
        .navigationBarTitleDisplayMode(page == .root ? .large : .inline)
        .modifier(SettingsPages(on: page == .root))
        .sheet(isPresented: $showQR) { AddContactView() }
        .sheet(isPresented: $showOwnerVerify) { OwnerVerifyView() }
        .sheet(isPresented: $editProfile) { NavigationStack { EditProfileView() } }
        .sheet(isPresented: $showPaywall) { CarePaywall() }
            .confirmationDialog("Delete your iTeam account?", isPresented: $confirmDeleteAccount, titleVisibility: .visible) {
                Button("Delete account", role: .destructive) { Task { await engine.deleteAccount() } }
            } message: {
                Text("Your profile, Nearby listing and room memberships are removed from iCloud, and all iTeam data is erased from this device. Messages you already sent stay on the other person's phone. This can't be undone.")
            }
            .confirmationDialog("Erase everything on this device?", isPresented: $confirmErase, titleVisibility: .visible) {
                Button("Erase", role: .destructive) { engine.eraseLocalData() }
            } message: {
                Text("Chats, tasks and contacts are removed from this iPhone/iPad. Your identity stays, so you can keep chatting.")
            }
        .task {
            if page == .notifications || page == .root { await loadStatus() }
            // Off the screen thread: a big download folder froze Settings for seconds.
            if page == .data { cacheSize = await Task.detached(priority: .utility) { Attachments.cacheSize() }.value }
        }
    }

    /// One group on the first page: coloured icon tile, title, a line saying what is inside.
    private func group(_ p: Page, _ title: LocalizedStringKey, _ sub: LocalizedStringKey, _ icon: String, _ color: Color) -> some View {
        // 13 Dec (build 170 crash): the group pages must be built only when opened. With a destination closure SwiftUI kept
        // all eight pages alive and redrew every one on each sync tick (200–680 redraws a second) until iOS closed the app.
        NavigationLink(value: p) {
            HStack(spacing: 12) {
                Image(systemName: icon).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white)
                    .frame(width: 32, height: 32).background(color.gradient, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                VStack(alignment: .leading, spacing: 1) {
                    Text(title)
                    Text(sub).font(.caption).foregroundStyle(look.textSecondary).lineLimit(1)
                }
            }
        }
    }

    @ViewBuilder private var rootRows: some View {
                Section {
                    Button { editProfile = true } label: {
                        HStack(spacing: 14) {
                            AvatarView(name: engine.myName, imageData: engine.myAvatar, size: 64)
                            VStack(alignment: .leading, spacing: 3) {
                                HStack(spacing: 5) { Text(engine.myName).font(.title3.bold()); NameBadge(userID: engine.me, plus: store.hasPlus, size: 15) }
                                NavigationLink { RewardsView() } label: { RewardPill() }.buttonStyle(.plain)
                                Text("Edit name and photo").font(.caption).foregroundStyle(look.textSecondary)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                    .personRow(engine.me)
                    Button { showQR = true } label: { Label("My QR code & invite link", systemImage: "qrcode") }
                }
                .lookRows()
        Section {
            group(.general, "General", "Language, country & currency, permissions", "gearshape.fill", .gray)
            group(.notifications, "Notifications", "Alerts, daily digest, Lock Screen", "bell.badge.fill", .red)
            group(.look, "Look & feel", "Appearance, themes, rewards, badges", "paintbrush.fill", .purple)
        }
        .lookRows()
        // 13 Dec (his ask): Shop, Module Store and Bottom bar sit on the first page.
        Section {
            group(.shop, "Shop", "Chat-box themes, Home screen themes, iTeam Plus", "bag.fill", .pink)
            group(.store, "Module Store", "Core modules are built in; add-ons when you need them", "square.grid.2x2.fill", .indigo)
            group(.bottomBar, "Bottom bar", "Choose the tabs at the bottom", "dock.rectangle", .cyan)
        }
        .lookRows()
        Section {
            group(.modules, "Modules", "Switch modules on or off, AI & My Day", "switch.2", .indigo)
            group(.company, "Company & work", "Companies, roles, kiosk, portfolio, business card", "building.2.fill", .teal)
        }
        .lookRows()
        Section {
            group(.privacy, "Privacy & people", "App lock, contacts, blocked, iTeam Plus", "lock.fill", .blue)
            group(.data, "Data & backup", "Backup, private server, storage, delete account", "externaldrive.fill", .green)
            group(.help, "Help & about", "Guide, questions, grievances, version", "questionmark.circle.fill", .orange)
            if Admin.shared.isAdmin(engine.me) {
                NavigationLink { AdminPanelView() } label: { Label("Admin panel (owner)", systemImage: "crown.fill") }
            }
        }
        .lookRows()
                Section {
                    ShareLink(item: URL(string: "https://iteamchat.in/get.html")!,
                              message: Text("Join me on iTeam — free, private chat and team work:")) {
                        Label { VStack(alignment: .leading, spacing: 2) {
                            Text("Invite friends to iTeam").font(.headline)
                            Text("Send the download link by WhatsApp, SMS or email").font(.caption).foregroundStyle(.secondary)
                        } } icon: { Image(systemName: "paperplane.fill").foregroundStyle(.tint) }
                    }
                }
        Section("Updates") { UpdateStatusView() }
    }

    @ViewBuilder private var shopRows: some View {
        Section {
            NavigationLink { RewardsView() } label: {
                Label { VStack(alignment: .leading) { Text("Chat-box themes"); Text("The picture behind your name in chats. Free reward themes and premium ones.").font(.caption).foregroundStyle(look.textSecondary) } } icon: { Image(systemName: "rectangle.fill.on.rectangle.angled.fill") }
            }
            if Store.shared.wallsLive {
                NavigationLink { HomeScenePicker() } label: {
                    Label { VStack(alignment: .leading) { Text("Home screen themes"); Text("Wonders of the World, Mumbai skyline and more — behind your chat list.").font(.caption).foregroundStyle(look.textSecondary) } } icon: { Image(systemName: "sparkles.rectangle.stack.fill") }
                }
            }
            NavigationLink { PlusView() } label: {
                Label { VStack(alignment: .leading) { HStack(spacing: 4) { Text("iTeam Plus"); PlusBadge() }; Text("Supporter badge and your own logo on PDFs.").font(.caption).foregroundStyle(look.textSecondary) } } icon: { Image(systemName: "star.circle.fill") }
            }
        } header: { Text("Themes & extras") }
        .lookRows()
        Section {
            Button("Restore purchases") { Task { await store.restore() } }
        } footer: { Text("Themes are bought once and stay yours on all your devices.") }
        .lookRows()
    }

    @ViewBuilder private var generalRows: some View {
        Section {
                    NavigationLink { LanguagePickerView() } label: {
                        LabeledContent { Text(AppLanguage.options.first { $0.0 == (UserDefaults.standard.string(forKey: "app.lang") ?? "system") }?.1 ?? "") } label: {
                            Label { VStack(alignment: .leading, spacing: 2) {
                                Text("Language")
                                Text("हिन्दी, मराठी: fully translated").font(.caption2).foregroundStyle(.secondary)
                            } } icon: { Image(systemName: "globe") }
                        }
                    }
                    NavigationLink { CurrencyPicker().padding().navigationTitle("Country & currency").navigationBarTitleDisplayMode(.inline) } label: {
                        LabeledContent { Text("\(Currency.places.first { $0.id == Currency.region }?.flag ?? "") \(Currency.code)") } label: {
                            Label("Country & currency", systemImage: Currency.icon(".circle"))
                        }
                    }
                    NavigationLink { PermissionsView() } label: { Label("Permissions", systemImage: "hand.raised.fill") }
        }
        .lookRows()
        Section {
                    Toggle(isOn: $sendCrashes) {
                        Label { VStack(alignment: .leading) { Text("Send crash reports"); Text("Helps us fix the app. No messages are included.").font(.caption).foregroundStyle(look.textSecondary) } } icon: { Image(systemName: "ant.fill") }
                    }
                    NavigationLink { EmailDraftsView() } label: { Label("Email drafts (Gmail)", systemImage: "envelope.badge") }
        }
        .lookRows()
    }

    @ViewBuilder private var notificationRows: some View {
                Section {
                    LabeledContent {
                        Text(notifLabel).foregroundStyle(notifStatus == .authorized ? look.success : look.warning)
                    } label: {
                        Label("Notifications", systemImage: "bell.badge.fill")
                    }
                    if notifStatus != .authorized {
                        Button("Notification settings") {
                            Task {
                                _ = await Reminders.shared.requestAuthorization()
                                await loadStatus()
                                if notifStatus != .authorized, let url = URL(string: UIApplication.openSettingsURLString) {
                                    await UIApplication.shared.open(url)
                                }
                            }
                        }
                    }
                    if let problem = engine.pushProblem {
                        Label("Background alerts not active yet: \(problem)", systemImage: "exclamationmark.triangle")
                            .font(.caption).foregroundStyle(look.warning)
                    }
                    Toggle(isOn: $dailyDigest) {
                        VStack(alignment: .leading) { Text("Daily digest at 8 am"); Text("One morning alert: what is stuck, due, pending or waiting for you.").font(.caption).foregroundStyle(look.textSecondary) }
                    }
                    .onChange(of: dailyDigest) { _, _ in DailyDigest.update(engine) }
                    Toggle("Show message text on Lock Screen", isOn: $previews)
                        .onChange(of: previews) { _, v in AppGroup.showPreviews = v }
                    NavigationLink { HowNotificationsWorkView() } label: { Label("How notifications work", systemImage: "questionmark.circle") }
                } header: {
                    Text("Notifications")
                } footer: {
                    Text("Messages and task assignments arrive as Apple push notifications through iCloud, even when iTeam is closed. Deadline reminders are scheduled on this device and work offline.")
                }
                .lookRows()
        Section {
                    NavigationLink { NotificationSettingsView() } label: { Label("Notifications", systemImage: "bell.badge.fill") }
        }
        .lookRows()
    }

    @ViewBuilder private var lookRows1: some View {
        Section("Look & feel") {
                    NavigationLink { AppearanceView() } label: {
                        Label { HStack { Text("Appearance"); Spacer(); Text(looks.style.title).foregroundStyle(look.textSecondary) } } icon: { Image(systemName: "paintbrush.fill") }
                    }
                    NavigationLink { BubbleColorView() } label: { Label("Chat bubble colour", systemImage: "bubble.left.and.text.bubble.right.fill") }
                    Toggle(isOn: $tapHaptics) {
                        Label("Haptic on every tap", systemImage: "hand.tap.fill")
                    }
                    Toggle(isOn: $tipsOn) {
                        Label { VStack(alignment: .leading) { Text("Tips and suggestions"); Text("A small pop-up now and then: a game to play, or something iTeam can do. At most one a day.").font(.caption).foregroundStyle(look.textSecondary) } } icon: { Image(systemName: "lightbulb.fill") }
                    }
                    Toggle(isOn: $skyOn) {
                        Label { VStack(alignment: .leading) { Text("Chat list background"); Text("Sunrise, afternoon, sunset and night sky behind your chats.").font(.caption).foregroundStyle(look.textSecondary) } } icon: { Image(systemName: "sun.horizon.fill") }
                    }
                    if Store.shared.wallsLive || !Store.freeHomeSlug.isEmpty { NavigationLink { HomeScenePicker() } label: {
                        Label { VStack(alignment: .leading) { Text("Home screen theme"); Text("Wonders of the World, Mumbai skyline and more — changing through the day.").font(.caption).foregroundStyle(look.textSecondary) } } icon: { Image(systemName: "sparkles.rectangle.stack.fill") }
                    } }
                    Toggle(isOn: $nightDark) {
                        Label { VStack(alignment: .leading) { Text("Dark mode at night"); Text("From 8 pm to 5 am.").font(.caption).foregroundStyle(look.textSecondary) } } icon: { Image(systemName: "moon.stars.fill") }
                    }
        }
        .lookRows()
        Section("Rewards") {
                    NavigationLink { RewardsView() } label: {
                        Label { HStack { Text("Rewards and themes"); Spacer(); RewardPill() } } icon: { Image(systemName: "gift.fill") }
                    }
                    NavigationLink { BadgesView() } label: { Label("My badges", systemImage: "medal.fill") }
                    NavigationLink { MomentsView() } label: { Label("iTeam Moments", systemImage: "sparkles") }
        }
        .lookRows()
    }

    @ViewBuilder private var moduleRows: some View {
                Section {
                    ModuleTilesSection()
                    Button {
                        router.openMyDay = Calendar.current.component(.hour, from: .now) >= 17 ? "evening" : "morning"
                    } label: { Label("My Day", systemImage: "sun.max.fill") }
                    NavigationLink { ModuleStoreView() } label: {
                        HStack(spacing: 12) {
                            ModuleIcon(module: ModuleRegistry.businessPro, size: 36)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Module Store").font(.headline)
                                Text("See all modules, what they solve, previews and prices").font(.caption).foregroundStyle(look.textSecondary)
                            }
                        }
                    }
                    ForEach(ModuleRegistry.all.filter { modules.isEntitled($0) }) { m in
                        Toggle(isOn: Binding(get: { modules.isVisible(m) }, set: { modules.setOn(m, $0) })) {
                            Label { Text(m.title) } icon: { Image(systemName: m.icon) }
                        }
                    }
                    NavigationLink { AISettingsView() } label: {
                        Label { HStack { Text("AI & My Day"); Spacer(); Text(AISettings.shared.statusText).foregroundStyle(look.textSecondary).lineLimit(1) } } icon: { Image(systemName: "sparkles") }
                    }
                    NavigationLink { BottomBarSettingsView() } label: { Label("Bottom bar", systemImage: "dock.rectangle") }
                    NavigationLink { ModuleRequestView() } label: { Label("Request a module", systemImage: "lightbulb.max.fill") }
                } header: {
                    Text("Modules")
                } footer: {
                    Text("Chat is always free. Switch modules you own on or off here — turning one off hides it but never deletes its data.")
                }
                .lookRows()

                if store.isOwner {
                    Section {
                        Label("Owner — all modules free on this Apple ID", systemImage: "crown.fill").foregroundStyle(look.accent)
                        NavigationLink { OwnerRequestsView() } label: { Label("Module requests", systemImage: "tray.full.fill") }
                        Link(destination: URL(string: "https://appstoreconnect.apple.com/apps")!) {
                            Label("Prices & offer codes (App Store Connect)", systemImage: "tag.fill")
                        }
                        Button("Stop owner mode on this device", role: .destructive) { Owner.forget() }
                    } header: {
                        Text("Owner")
                    } footer: {
                        Text("Prices and offer codes are managed by Apple in App Store Connect. Changes show in iTeam automatically — no app update needed.")
                    }
                    .lookRows()
                }
    }

    @ViewBuilder private var companyRows: some View {
        Section {
                    NavigationLink { CompaniesView() } label: { Label("Companies, roles & kiosk", systemImage: "building.2.fill") }
                    NavigationLink { MyKioskPINView() } label: { Label("My kiosk PIN", systemImage: "lock.fill") }
                    NavigationLink { PortfolioView() } label: { Label("My portfolio", systemImage: "person.text.rectangle.fill") }
                    NavigationLink { BusinessCardView() } label: { Label("My business card", systemImage: "person.text.rectangle") }
                    NavigationLink { CompanyDeskSettingsView() } label: { Label("Company desk (kiosk iPad)", systemImage: "bell.badge.fill") }
        } footer: { Text("Company profile with logo, people and roles (CEO, accounts, stockist, librarian…), connected modules, combined report and Kiosk Pro.") }
        .lookRows()
    }

    @ViewBuilder private var privacyRows: some View {
        Section("Privacy & security") {
                    NavigationLink { PrivacyView() } label: { Label("Privacy", systemImage: "hand.raised.fingers.spread.fill") }
                    Toggle(isOn: $lock.lockEnabled) { Label("Lock with \(lock.biometryName)", systemImage: "faceid") }
                    LabeledContent("Your security code", value: E2E.fingerprint(engine.myPublicKey)).font(.callout)
                    if store.hasExtras || store.hasPlus {
                        Toggle(isOn: $attribution) { Label("Add “Made with iTeam” to PDFs & shares", systemImage: "seal") }
                        NavigationLink { CompanyLogoView() } label: { Label("Company logo on PDFs", systemImage: "building.2.crop.circle") }
                    } else {
                        NavigationLink { PlusView() } label: {
                            Label { VStack(alignment: .leading) { Text("Company logo on PDFs"); Text("With iTeam Plus (monthly): your own logo, the blue ✓, and no “Made with iTeam” line").font(.caption).foregroundStyle(look.textSecondary) } } icon: { Image(systemName: "lock.fill") }
                        }
                    }

                    NavigationLink { PlusView() } label: {
                        Label { HStack(spacing: 4) { Text("iTeam Plus"); PlusBadge() } } icon: { Image(systemName: "star.circle.fill") }
                    }
        }
        .lookRows()
        Section("People") {
                    NavigationLink { ContactsListView() } label: { Label("Contacts (\(contacts.count))", systemImage: "person.2") }
                    NavigationLink { PeopleView() } label: { Label("People not on iTeam", systemImage: "person.crop.rectangle.stack") }
                    if engine.pendingUploads > 0 {
                        NavigationLink { PendingSyncView() } label: {
                            Label("\(engine.pendingUploads) waiting to sync", systemImage: "arrow.triangle.2.circlepath")
                        }
                    }
                    NavigationLink { AndroidBridgeView() } label: { Label("Talk to users on other phones", systemImage: "candybarphone") }
                    NavigationLink { LinkDeviceView() } label: { Label("Link a computer or phone", systemImage: "laptopcomputer.and.iphone") }
                    if !blocked.isEmpty {
                        NavigationLink { BlockedView() } label: { Label("Blocked (\(blocked.count))", systemImage: "hand.raised") }
                    }
        }
        .lookRows()
    }

    @ViewBuilder private var dataRows: some View {
        Section("Backup") {
                    NavigationLink { BackupView() } label: {
                        Label {
                            HStack {
                                VStack(alignment: .leading, spacing: 1) {
                                    Text("Backup & restore")
                                    Text("iCloud · Google Drive · OneDrive · Files").font(.caption2).foregroundStyle(.secondary)
                                }
                                Spacer()
                                Text(Backup.shared.lastDate.map { $0.formatted(.relative(presentation: .named)) } ?? "Off")
                                    .foregroundStyle(Backup.shared.needsWarning ? look.warning : look.textSecondary).lineLimit(1)
                            }
                        } icon: { Image(systemName: "icloud.and.arrow.up") }
                    }
                    NavigationLink { WebNetworkView() } label: { Label("Deven's Web Network (get my data back)", systemImage: "point.3.connected.trianglepath.dotted") }
                    NavigationLink { PrivateServerView() } label: { Label("Private server & vault phone", systemImage: "server.rack") }
        }
        .lookRows()
        Section {
                    SyncStatusCard().listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
                    LabeledContent("Downloaded files", value: Fmt.bytes(cacheSize))
                    Button("Clear downloaded files") { confirmClear = true }
                        .confirmationDialog("Clear downloaded files?", isPresented: $confirmClear, titleVisibility: .visible) {
                            Button("Clear \(Fmt.bytes(cacheSize))", role: .destructive) { Attachments.clearCache(); cacheSize = 0 }
                        } message: {
                            Text("Photos, videos and files received more than \(FileKeep.days) days ago can't be downloaded again after this — they are no longer on iCloud. Case papers in Documents folders are kept.")
                        }
                    DisclosureGroup("How long files are kept") { Text(FileKeep.full).font(.caption).foregroundStyle(.secondary) }
                    NavigationLink { StorageManageView() } label: { Label("Manage storage (free iCloud space)", systemImage: "internaldrive") }
        } header: {
            Text("Storage & sync")
        } footer: {
            Text("Your chats live on this device. Encrypted copies wait in iCloud for up to \(SyncEngine.retentionDays) days so your other devices and contacts can pick them up, then they are deleted.")
        }
        .lookRows()
        Section("More") {
                    NavigationLink { WalletView() } label: { Label("Personal Wallet", systemImage: "wallet.pass.fill") }
                    NavigationLink { ArchiveView() } label: { Label("Archive (deleted items)", systemImage: "archivebox") }
                    NavigationLink { HealthExchangeView() } label: { Label("iLife ⇄ iTeam (export / import)", systemImage: "arrow.left.arrow.right.circle") }
                    Button {
                        exportURL = DataExport.make(context: engine.context, me: engine.me)
                    } label: { Label("Export my chats and tasks (JSON)", systemImage: "square.and.arrow.up") }
                    if let exportURL {
                        ShareLink(item: exportURL) { Label("Share export file", systemImage: "doc.badge.arrow.up") }
                    }
                    Button("Remove demo chats") { DemoChats.remove(engine) }
        }
        .lookRows()
        Section {
                    Button("Erase all data on this device", role: .destructive) { confirmErase = true }
                    Button("Delete my account", role: .destructive) { confirmDeleteAccount = true }
        }
        .lookRows()
    }

    @ViewBuilder private var helpRows: some View {
        Section {
                    NavigationLink { GuideView() } label: { Label("How to use iTeam", systemImage: "book.fill") }
                    NavigationLink { FAQView() } label: { Label("Questions & answers", systemImage: "questionmark.bubble.fill") }
                    NavigationLink { ComplaintsView(all: false) } label: { Label("Help & grievances", systemImage: "exclamationmark.bubble.fill") }
        }
        .lookRows()
                Section {
                    LabeledContent("Version", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "–")
                        .contentShape(Rectangle())
                        .onTapGesture(count: 5) { showOwnerVerify = true }
                    NavigationLink { AboutView() } label: { Label("How iTeam keeps your data", systemImage: "lock.shield") }
                }
                .lookRows()
    }

    private var notifLabel: String {
        switch notifStatus {
        case .authorized, .provisional, .ephemeral: "On"
        case .denied: "Off"
        default: "Not set"
        }
    }

    private func loadStatus() async {
        notifStatus = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
    }
}

/// Opens a Settings group page only when its row is tapped (root page only).
private struct SettingsPages: ViewModifier {
    let on: Bool
    func body(content: Content) -> some View {
        if on {
            content.navigationDestination(for: SettingsView.Page.self) { p in
                switch p {
                case .store: ModuleStoreView()
                case .bottomBar: BottomBarSettingsView()
                default: SettingsView(page: p)
                }
            }
        } else { content }
    }
}

struct EditProfileView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Environment(\.look) private var look
    @State private var name = ""
    @State private var avatar: Data?
    @State private var photo: PhotosPickerItem?
    @State private var pickFluffy = false
    @State private var email = MyDetails.isRelay ? "" : MyDetails.email
    @State private var phone = MyDetails.phone
    @State private var shareFT = MyDetails.shareFaceTime
    @State private var photoPrivate = MyDetails.photoContactsOnly
    @State private var facetime = MyDetails.facetime.isEmpty ? (MyDetails.phone.isEmpty ? (MyDetails.isRelay ? "" : MyDetails.email) : MyDetails.phone) : MyDetails.facetime
    @State private var busy = false
    @State private var error: String?
    @State private var birthday = Birthday.date ?? Calendar.current.date(byAdding: .year, value: -25, to: .now)!
    @State private var hasBirthday = Birthday.date != nil
    @State private var cropping: UIImage?

    var body: some View {
        Form {
            Section {
                HStack {
                    Spacer()
                    PhotosPicker(selection: $photo, matching: .images) {
                        AvatarView(name: name, imageData: avatar, size: 100)
                    }
                    Spacer()
                }
                .listRowBackground(Color.clear)
                TextField("Name", text: $name)
                Button("Choose a Fluffy avatar", systemImage: "face.smiling") { pickFluffy = true }
                if let avatar, let img = UIImage(data: avatar) {
                    Button("Adjust photo (move and zoom)", systemImage: "crop") { cropping = img }
                }
                if avatar != nil { Button("Remove photo (use Sky-Kit)", role: .destructive) { avatar = nil } }
                Picker("Who sees my photo", selection: $photoPrivate) {
                    Text("My contacts").tag(true)
                    Text("Everyone").tag(false)
                }
            } footer: {
                Text(photoPrivate ? "Only people you chat with get your photo, end-to-end encrypted. Strangers and blocked people see your initials." : "Anyone who has your iTeam link or QR code can see your photo.")
            }
            .lookRows()
            Section {
                Toggle("Add my birthday", isOn: $hasBirthday)
                if hasBirthday {
                    DatePicker("Birthday", selection: $birthday, in: ...Date.now, displayedComponents: .date)
                }
            } header: { Text("Birthday") } footer: {
                Text("On your birthday your chat card shows a Happy birthday theme. Only the day and month are shared, never the year.")
            }
            .lookRows()
            Section {
                TextField("Email", text: $email).keyboardType(.emailAddress).textInputAutocapitalization(.never).textContentType(.emailAddress)
                TextField("Mobile number (optional)", text: $phone).keyboardType(.phonePad).textContentType(.telephoneNumber)
            } header: {
                Text("Contact details")
            } footer: {
                Text("Email comes from Sign in with Apple. Both stay on this device.")
            }
            .lookRows()
            Section {
                Toggle("Share my FaceTime with contacts", isOn: $shareFT)
                if shareFT {
                    TextField("FaceTime phone or email", text: $facetime)
                        .keyboardType(.emailAddress).textInputAutocapitalization(.never)
                }
            } header: {
                Text("Video calls")
            } footer: {
                Text("Calls use Apple's FaceTime — free, end-to-end encrypted, up to 32 people. Your contacts need this to FaceTime you from iTeam; it's sent to them encrypted, never published.")
            }
            .lookRows()
            if let error { Text(error).foregroundStyle(look.danger) }
        }
        .lookScreen()
        .sheet(isPresented: $pickFluffy) { NavigationStack { FluffyAvatarPicker { avatar = $0 } } }
        .fullScreenCover(item: Binding(get: { cropping.map { CropItem(image: $0) } }, set: { if $0 == nil { cropping = nil } })) { item in
            PhotoCropper(image: item.image) { out in if let out { avatar = out }; cropping = nil }
        }
        .navigationTitle("Profile")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button("Save") { Task { await save() } }.disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || busy)
            }
        }
        .onAppear { name = engine.myName; avatar = engine.myAvatar }
        .onChange(of: photo) { _, item in
            Task {
                if let d = try? await item?.loadTransferable(type: Data.self), let small = OnboardingView.avatarData(d) {
                    avatar = small
                    // Let them place it right away.
                    if let big = ImageLoader.data(d, maxPixels: 1600) { cropping = big }
                }
            }
        }
    }

    private func save() async {
        busy = true
        defer { busy = false }
        let clean = name.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            try await engine.cloud.saveProfile(userID: engine.me, name: clean, publicKey: engine.myPublicKey, avatar: photoPrivate ? nil : avatar)
            let photoChanged = avatar != engine.myAvatar || photoPrivate != MyDetails.photoContactsOnly
            MyDetails.photoContactsOnly = photoPrivate
            engine.saveIdentity(id: engine.me, name: clean, avatar: avatar)
            if photoChanged { await engine.updatePhotoSharing() }
            let newBirthday = hasBirthday ? birthday : nil
            if Birthday.monthDay(newBirthday) != Birthday.monthDay(Birthday.date) || (newBirthday == nil) != (Birthday.date == nil) {
                Birthday.date = newBirthday
                Task { await Rewards.shared.publish(me: engine.me) }
            }
            MyDetails.email = email.trimmingCharacters(in: .whitespaces)
            MyDetails.phone = phone.trimmingCharacters(in: .whitespaces)
            let ft = facetime.trimmingCharacters(in: .whitespaces)
            if shareFT != MyDetails.shareFaceTime || ft != MyDetails.facetime {
                MyDetails.facetime = ft
                MyDetails.shareFaceTime = shareFT && !ft.isEmpty
                engine.updateFaceTimeSharing()
            }
            dismiss()
        } catch {
            self.error = "Couldn't save: \(error.cloudMessage)"
        }
    }
}

struct ContactsListView: View {
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var router: Router
    @Environment(\.look) private var look
    @Query(filter: #Predicate<Contact> { $0.saved }, sort: \Contact.name) private var contacts: [Contact]
    @State private var showAdd = false

    var body: some View {
        List {
            ForEach(contacts) { c in
                Button {
                    let conv = engine.directConversation(with: c)
                    router.show(conversation: conv.id)
                } label: { ContactRow(contact: c) }
                .personRow(c.userID)
                .buttonStyle(.plain)
                .swipeActions {
                    Button("Remove", role: .destructive) { c.saved = false; engine.save() }
                    Button("Block") { engine.setBlocked(c, true) }.tint(.orange)
                }
            }
            .lookRows()
        }
        .lookScreen()
        .navigationTitle("Contacts")
        .toolbar { Button { showAdd = true } label: { Image(systemName: "person.badge.plus") } }
        .sheet(isPresented: $showAdd) { AddContactView() }
        .overlay {
            if contacts.isEmpty {
                EmptyStateView(icon: "person.2", title: "No contacts", message: "Scan someone's QR code to add them.",
                               actionTitle: "Add contact") { showAdd = true }
            }
        }
    }
}

struct BlockedView: View {
    @EnvironmentObject var engine: SyncEngine
    @Query(filter: #Predicate<Contact> { $0.blocked }) private var blocked: [Contact]
    var body: some View {
        List {
            ForEach(blocked) { c in
                HStack {
                    ContactRow(contact: c).personRow(c.userID)
                    Button("Unblock") { engine.setBlocked(c, false) }.buttonStyle(.glass)
                }
            }
            .lookRows()
        }
        .lookScreen()
        .navigationTitle("Blocked")
    }
}

struct HowNotificationsWorkView: View {
    @Environment(\.look) private var look
    var body: some View {
        List {
            Section("Works with no server") {
                row("bubble.left.fill", "New messages", "Delivered by Apple push through iCloud, even when iTeam is closed. The preview is decrypted on your phone.")
                row("person.crop.circle.badge.checkmark", "Tasks assigned to you, comments", "Same as messages.")
                row("alarm.fill", "Deadline reminders", "Scheduled on this device. They work offline and after a restart.")
            }
            .lookRows()
            Section("Good to know") {
                row("wifi.slash", "If your phone is offline", "Notifications arrive when it's back online. Messages wait in iCloud for \(SyncEngine.retentionDays) days.")
                row("bell.slash", "Muted chats", "Still arrive, silently, in Notification Center.")
                row("calendar.badge.clock", "Due-date changes by others", "Your reminder moves when the change reaches this device.")
                row("ipad.and.iphone", "iPhone and iPad", "Both get notifications if both are signed into the same iCloud account.")
            }
            .lookRows()
        }
        .lookScreen()
        .navigationTitle("Notifications")
    }

    private func row(_ icon: String, _ title: String, _ text: String) -> some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.headline)
                Text(text).font(.subheadline).foregroundStyle(look.textSecondary)
            }
        } icon: { Image(systemName: icon).foregroundStyle(look.accent) }
    }
}

struct AboutView: View {
    @Environment(\.look) private var look
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                AppLogo(size: 64)
                Text("No servers. No phone number. No ads.").font(.title2.bold())
                point("iphone", "Your data lives on your devices", "Chats, tasks and contacts are stored in iTeam on your iPhone and iPad.")
                point("lock.fill", "End-to-end encrypted", "Every message, task and file is encrypted with Apple CryptoKit before it leaves your device. Only the people in the chat hold the keys.")
                point("icloud", "iCloud is just the postman", "Encrypted envelopes travel through Apple's iCloud and are deleted after \(SyncEngine.retentionDays) days. Apple can't read them, and neither can we.")
                point("person.badge.key", "You decide who can see what", "People only get the chats, groups and tasks you share with them. Removing someone from a group changes the key.")
                point("exclamationmark.triangle", "What no app can promise", "Once someone has read a message, they could copy or screenshot it. Removing their access stops future messages, not copies they already made.")
            }
            .padding()
            .frame(maxWidth: 640, alignment: .leading)
        }
        .lookScreen()
        .navigationTitle("Privacy")
    }

    private func point(_ icon: String, _ title: String, _ text: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: icon).font(.title3).foregroundStyle(look.accent).frame(width: 30)
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.headline)
                Text(text).font(.subheadline).foregroundStyle(look.textSecondary)
            }
        }
        .lookCard()
    }
}

/// Local export of everything readable, as one JSON file.
@MainActor
enum DataExport {
    struct Dump: Encodable {
        struct Chat: Encodable { var id, title, kind: String; var members: [String]; var messages: [Msg] }
        struct Msg: Encodable { var from, text: String; var at: Date; var files: [String] }
        struct TaskRow: Encodable { var title, notes, status, chat: String; var due: Date?; var assignees: [String]; var checklist: [String]; var comments: [String] }
        var exportedAt = Date.now
        var chats: [Chat]
        var tasks: [TaskRow]
    }

    static func make(context: ModelContext, me: String) -> URL? {
        let engine = SyncEngine.shared
        let convs = (try? context.fetch(FetchDescriptor<Conversation>())) ?? []
        let chats = convs.map { c in
            Dump.Chat(id: c.id, title: c.title, kind: c.kind, members: c.members.map(\.name),
                      messages: engine.messages(in: c.id).filter { !$0.deleted }.map {
                          Dump.Msg(from: $0.isSystem ? "system" : engine.name(of: $0.senderID), text: $0.text, at: $0.createdAt, files: $0.attachments.map(\.name))
                      })
        }
        let tasks = ((try? context.fetch(FetchDescriptor<TaskItem>())) ?? []).filter { !$0.deleted }.map { t -> Dump.TaskRow in
            let tid = t.id
            let items = (try? context.fetch(FetchDescriptor<ChecklistItem>(predicate: #Predicate { $0.taskID == tid && !$0.deleted }))) ?? []
            let comments = (try? context.fetch(FetchDescriptor<TaskComment>(predicate: #Predicate { $0.taskID == tid }))) ?? []
            return Dump.TaskRow(title: t.title, notes: t.notes, status: t.status.title,
                                chat: t.convID.flatMap { engine.conversation($0)?.title } ?? "Personal",
                                due: t.dueAt, assignees: t.assignees.map { engine.name(of: $0) },
                                checklist: items.map { ($0.done ? "[x] " : "[ ] ") + $0.title },
                                comments: comments.map { "\(engine.name(of: $0.authorID)): \($0.body)" })
        }
        let enc = JSONEncoder()
        enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        enc.dateEncodingStrategy = .iso8601
        guard let data = try? enc.encode(Dump(chats: chats, tasks: tasks)) else { return nil }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("iTeam-export-\(Date.now.formatted(.iso8601.year().month().day())).json")
        do { try data.write(to: url, options: .atomic) } catch { return nil }
        return url
    }
}


/// Joins this iPhone to iTeam's relay so Android users can chat with it (same iTeam ID).
struct AndroidBridgeView: View {
    @EnvironmentObject var engine: SyncEngine
    @State private var on = RelayClient.shared.isOn
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        Form {
            Section {
                Text("Turn this on to chat with people who use iTeam on other phones. Chats with iPhone and iPad users keep going through iCloud as before.")
                Text("Messages stay end-to-end encrypted. The iTeam relay only passes them on and deletes them once delivered — it can't read them.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            Section {
                if on {
                    Label("On — people on other phones can reach you", systemImage: "checkmark.circle.fill").foregroundStyle(.green)
                    Button("Turn off", role: .destructive) { RelayClient.shared.leave(); on = false }
                } else {
                    Button {
                        busy = true; error = nil
                        Task {
                            do { try await RelayClient.shared.join(me: engine.me); on = true; Haptics.success() }
                            catch { self.error = error.localizedDescription; Haptics.warning() }
                            busy = false
                        }
                    } label: { Label(busy ? "Connecting…" : "Turn on with Apple ID", systemImage: "apple.logo") }
                    .disabled(busy)
                }
                if let error { Text(error).foregroundStyle(.red).font(.footnote) }
            } footer: {
                Text("Your Apple ID only confirms it's you. They add you with your usual invite link or QR code.")
            }
        }
        .navigationTitle("Other phones")
        .lookScreen()
    }
}
