import SwiftUI
import SwiftData
import UserNotifications
import BackgroundTasks

@main
struct iTeamApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var lock = AppLock()
    @StateObject private var router = Router.shared
    @Environment(\.scenePhase) private var scenePhase

    let container: ModelContainer

    init() {
        _ = CrashReporter.previousRunEndedOpen()   // first thing: was the last run killed while open?
        // A restore downloaded last session replaces the data before the database opens.
        Backup.applyPendingRestore()
        let schema = Schema(ITeamSchema.models)
        // The local store is never mirrored to iCloud by SwiftData; CloudKit only carries encrypted events.
        let config = ScreenshotMode.on && !ScreenshotMode.probeDisk ? ModelConfiguration(schema: schema, isStoredInMemoryOnly: true, cloudKitDatabase: .none)
                                       : ModelConfiguration(schema: schema, cloudKitDatabase: .none)
        // First launch after an update: the database is being upgraded (or briefly busy), so opening can
        // fail once. Try again a few times; never crash. (TestFlight crash: iTeamApp.swift:27, try! here.)
        var opened: ModelContainer?
        for attempt in 0..<4 {
            if let c = try? ModelContainer(for: schema, configurations: config) { opened = c; break }
            Thread.sleep(forTimeInterval: 0.4 * Double(attempt + 1))
        }
        if let opened {
            container = opened
        } else {
            // Last resort for this launch only: a temporary empty store, so the real data is never touched.
            UserDefaults.standard.set(true, forKey: "store.openFailed")
            SyncEngine.storeUnavailable = true
            container = (try? ModelContainer(for: schema, configurations: ModelConfiguration(schema: schema, isStoredInMemoryOnly: true, cloudKitDatabase: .none)))
                ?? (try! ModelContainer(for: Schema([]), configurations: ModelConfiguration(isStoredInMemoryOnly: true)))
        }
        MainActor.assumeIsolated {
            SyncEngine.shared.attach(container)
            ScreenshotMode.prepare(SyncEngine.shared)
            WatchBridge.shared.start()
        }
    }

    var body: some Scene {
        WindowGroup {
            LookHost {
                ZStack {
                    RootView()
                    if lock.lockEnabled && !lock.isUnlocked {
                        LockScreenView().transition(.opacity)
                    }
                }
                .animation(.easeInOut(duration: 0.25), value: lock.isUnlocked)
            }
            .environmentObject(lock)
            .environmentObject(router)
            .environmentObject(SyncEngine.shared)
            .environmentObject(LookManager.shared)
            .environmentObject(ModuleRegistry.shared)
            .onOpenURL { url in router.handle(url) }
            .onReceive(router.$tab) { CrashReporter.shared.crumb("tab \($0)") }
            .onReceive(router.$hubOpen) { if let m = $0 { CrashReporter.shared.crumb("module \(m)") } }
            .onReceive(router.$moduleSheet) { if let m = $0 { CrashReporter.shared.crumb("module sheet \(m)") } }
            .onReceive(router.$openConversation) { if $0 != nil { CrashReporter.shared.crumb("open chat") } }
            .task { CrashReporter.shared.start() }
            .modifier(AppLanguage())
        }
        .modelContainer(container)
        .onChange(of: scenePhase) { _, phase in
            let engine = SyncEngine.shared
            switch phase {
            case .active:
                Tips.shared.checkLater()
                CrashReporter.shared.setOpen(true)
                engine.setForeground(true)
                Autopilot.shared.applyStation()
                NowPlaying.shared.start()
                Backup.shared.restoreMediaIfNeeded()   // after restoring a changes-only backup: photos and files come down now
                Backup.inBackground = false
                Backup.shared.runIfDue(afterOpening: true)   // the daily backup starts while iTeam is open (it used to start only on leaving)
                Reminders.shared.updateBadge(totalUnread(engine))
                Task {
                    await lock.unlock()
                    await engine.sync()
                    // Hearings/filings added by others, and times that moved — at most every 15 minutes
                    // (Face ID makes the app "active" twice per unlock; this was heavy work each time).
                    let last = UserDefaults.standard.object(forKey: "biz.remindersAt") as? Date ?? .distantPast
                    if Date.now.timeIntervalSince(last) > 900 {
                        UserDefaults.standard.set(Date.now, forKey: "biz.remindersAt")
                        BizReminders.reschedule(engine)
                    }
                }
            case .background:
                CrashReporter.shared.setOpen(false)
                engine.setForeground(false)
                lock.lock()
                AppDelegate.scheduleRefresh()
                AppDelegate.scheduleBackup()
                Reminders.shared.updateBadge(totalUnread(engine))
                Backup.inBackground = true
                Backup.shared.runIfDue()
                DailyDigest.update(engine)
            default:
                break
            }
        }
    }

    private func totalUnread(_ engine: SyncEngine) -> Int {
        let convs = (try? container.mainContext.fetch(FetchDescriptor<Conversation>())) ?? []
        let chats = convs.filter { !$0.muted && !$0.archived }.reduce(0) { $0 + $1.unread }
        let me = engine.me
        let tasks = ((try? container.mainContext.fetch(FetchDescriptor<TaskItem>())) ?? [])
            .filter { $0.deletedAt == nil && ($0.awaitsMe(me) || ($0.isOverdue && $0.assignees.contains(me))) }.count
        return chats + tasks
    }
}

/// Deep links from notifications and invite links.
@MainActor
final class Router: ObservableObject {
    static let shared = Router()
    enum TabID: String, Hashable { case hr, roster, chats, views, rooms, doctor, safety, events, khata, tuition, rent, legal, clinic, bills, kids, travel, petcare, admissions, vendors, home, lostfound, procurement, grievance, research, farm, marketing, library, survey, crm, society, build, stock, meetings, attendance, finance, tasks, care, gym, mind, activity, approvals, dashboard, hub, settings }

    @Published var tab: TabID = .chats { didSet { if tab != oldValue { BarUsage.record(tab) } } }
    /// Module tabs currently in the bottom bar (set by RootView). Others open inside the Modules hub.
    @Published var barTabs: [TabID] = [.tasks, .activity]
    /// Every module tab the user can open right now (set by RootView).
    @Published var availableTabs: [TabID] = [.tasks, .activity]
    /// The module shown inside the Modules hub, if any.
    @Published var hubOpen: TabID? { didSet { if let m = hubOpen { BarUsage.record(m) } } }
    /// A module that isn't in the bottom bar, opened in place inside the Settings tab (from Settings → Modules or a notification).
    /// A chat is open inside a module (Rooms): hide the "Connected to" strip so it can't cover the message box (12 Dec 2026).
    @Published var chatOpen = 0
    @Published var moduleSheet: TabID? {
        didSet {
            guard let m = moduleSheet else { return }
            BarUsage.record(m)
            // It is shown inside the Settings tab: go there, and remember where to return.
            if tab != .settings { moduleReturn = tab; tab = .settings }
        }
    }
    /// The tab to go back to when a module opened from elsewhere is closed.
    var moduleReturn: TabID?
    func closeModule() {
        moduleSheet = nil
        if let r = moduleReturn { moduleReturn = nil; tab = r }
    }
    @Published var openConversation: String?
    /// An exact item to open on top of everything (from a notification or Activity).
    @Published var openItem: OpenItem?
    @Published var openModuleStore = false
    struct OpenItem: Identifiable, Equatable { let kind: String; let module: String; let id: String }
    @Published var openTask: String?
    /// A Finance QR (book, period, income / expenses): FinanceHomeView opens it if this phone holds that book.
    @Published var openFinance: FinLink?
    @Published var openCare: String?
    @Published var openGym: String?
    /// "morning" or "evening": open My Day.
    @Published var openMyDay: String?
    @Published var pendingInvite: SyncEngine.Invite?

    func handle(_ url: URL) {
        // Widgets and Live Activities: iteam://open/<tab>, iteam://task/<id>
        // Anything waiting for a decision opens the Approvals inbox, on that exact item.
        if url.scheme == "iteam", url.host == "approve" || url.host == "approvals" {
            let parts = url.pathComponents.filter { $0 != "/" }
            openItem = OpenItem(kind: "approvals", module: "", id: parts.count >= 2 ? parts[1] : "")
            return
        }
        if url.scheme == "iteam", url.host == "open" || url.host == "task" {
            let arg = url.pathComponents.dropFirst().first ?? ""
            if url.host == "task" { show(task: arg); return }
            if arg == "myday" { openMyDay = Calendar.current.component(.hour, from: .now) >= 17 ? "evening" : "morning"; return }
            if arg == "training" { go(.gym); return }
            if arg == "dose" { go(.care); return }
            if arg == "task" { go(.tasks); return }
            if arg == "finance", let l = FinLink(url) { openFinance = l; go(.finance); return }
            if let t = TabID(rawValue: arg) { go(t) }
            return
        }
        // Exact items: iteam://item/<kind>/<id> (or iteam://item/biz/<module>/<id>)
        if url.scheme == "iteam", url.host == "item" {
            let parts = Array(url.pathComponents.dropFirst())
            guard let kind = parts.first, parts.count >= 2 else { return }
            switch kind {
            case "care": show(care: parts[1])
            case "gym": show(gym: parts[1])
            case "biz", "fin":
                openItem = OpenItem(kind: kind, module: parts[1], id: parts.last ?? "")
            default:
                openItem = OpenItem(kind: kind, module: "", id: parts[1])
            }
            return
        }
        if let invite = SyncEngine.Invite(text: url.absoluteString) {
            pendingInvite = invite
            tab = .chats
        }
    }

    func show(conversation: String) {
        tab = .chats
        openConversation = conversation
    }

    func show(care: String) {
        go(.care)
        openCare = care
    }

    func show(gym: String) {
        go(.gym)
        openGym = gym
    }

    func show(task: String) {
        go(.tasks)
        openTask = task
    }

    /// Opens a tab or module: in the bottom bar when it is there, otherwise inside the Modules hub.
    func go(_ t: TabID) {
        switch t {
        case .chats, .settings, .hub:
            tab = t
        default:
            if barTabs.contains(t) { tab = t } else { moduleSheet = t }
        }
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    static let refreshID = "com.jondhale.iteam.refresh"
    /// The daily backup as a system task: iOS runs it when the phone is idle (usually at night) and gives it minutes,
    /// not the 30 seconds an app gets when it leaves the screen.
    static let backupID = "com.jondhale.iteam.backup"

    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        MainActor.assumeIsolated {
            Reminders.shared.registerCategories()
            _ = CheckInMonitor.shared
        }
        BGTaskScheduler.shared.register(forTaskWithIdentifier: Self.refreshID, using: nil) { task in
            Self.scheduleRefresh()
            let work = Task { @MainActor in
                await SyncEngine.shared.sync()
                await Autopilot.shared.run(SyncEngine.shared)
                task.setTaskCompleted(success: true)
            }
            task.expirationHandler = { work.cancel() }
        }
        BGTaskScheduler.shared.register(forTaskWithIdentifier: Self.backupID, using: nil) { task in
            Self.scheduleBackup()
            let work = Task { @MainActor in
                Backup.inBackground = true
                await Backup.shared.runScheduled()
                task.setTaskCompleted(success: true)
            }
            task.expirationHandler = { work.cancel() }
        }
        application.registerForRemoteNotifications()
        // 19 Dec 2026: permission was asked only at the end of setup (which can be skipped) — without it iOS hides every
        // notification. Ask now if it was never asked.
        Task {
            let c = UNUserNotificationCenter.current()
            if await c.notificationSettings().authorizationStatus == .notDetermined {
                if !ScreenshotMode.on { _ = try? await c.requestAuthorization(options: [.alert, .sound, .badge]) }
            }
        }
        return true
    }

    static func scheduleBackup() {
        let req = BGProcessingTaskRequest(identifier: backupID)
        req.requiresNetworkConnectivity = true
        req.requiresExternalPower = false
        req.earliestBeginDate = Date(timeIntervalSinceNow: 60 * 60)
        try? BGTaskScheduler.shared.submit(req)
    }

    static func scheduleRefresh() {
        let req = BGAppRefreshTaskRequest(identifier: refreshID)
        req.earliestBeginDate = Date(timeIntervalSinceNow: 15 * 60)
        try? BGTaskScheduler.shared.submit(req)
    }

    /// CloudKit pushes (loud and quiet) land here when iTeam is running or can be woken.
    func application(_ application: UIApplication, didReceiveRemoteNotification userInfo: [AnyHashable: Any]) async -> UIBackgroundFetchResult {
        await SyncEngine.shared.sync()
        // Woken by a new message: let Autopilot answer before iOS suspends us again.
        await Autopilot.shared.run(SyncEngine.shared)
        return .newData
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        UserDefaults.standard.set(error.localizedDescription, forKey: "push.registrationError")
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        UserDefaults.standard.removeObject(forKey: "push.registrationError")
        let hex = deviceToken.map { String(format: "%02x", $0) }.joined()
        UserDefaults.standard.set(hex, forKey: "relay.push")
        Task { @MainActor in await RelayClient.shared.setPush(hex) }
    }

    // Banner while the app is open — except for the chat already on screen.
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        let conv = notification.request.content.userInfo["conv"] as? String
            ?? notification.request.content.threadIdentifier
        let open = await MainActor.run { SyncEngine.shared.openConversation }
        Task { @MainActor in await SyncEngine.shared.sync() }
        if let open, open == conv { return [] }
        return [.banner, .list, .sound]
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let info = response.notification.request.content.userInfo
        let conv = info["conv"] as? String
        let taskID = info["task"] as? String
        let action = response.actionIdentifier
        await MainActor.run {
            let engine = SyncEngine.shared
            if let medID = info["med"] as? String, let profileID = info["profile"] as? String,
               let atText = info["at"] as? String, let at = Double(atText) {
                let scheduled = Date(timeIntervalSince1970: at)
                if let ctx = engine.context,
                   let med = try? ctx.fetch(FetchDescriptor<Medicine>(predicate: #Predicate { $0.id == medID })).first,
                   let profile = engine.careProfile(profileID) {
                    switch action {
                    case Reminders.takenAction: engine.logDose(med, profile: profile, scheduled: scheduled, taken: true)
                    case Reminders.skipAction: engine.logDose(med, profile: profile, scheduled: scheduled, taken: false)
                    default: Router.shared.show(care: profileID)
                    }
                }
            } else if let link = info["link"] as? String, link.hasPrefix("iteam://approve/"), action == Reminders.approveAction {
                Task { @MainActor in await QuickApprove.run(link, engine: engine) }
            } else if let link = info["link"] as? String, let url = URL(string: link), action == UNNotificationDefaultActionIdentifier || action == Reminders.openAction {
                Router.shared.handle(url)
            } else if let kind = info["myday"] as? String {
                Router.shared.openMyDay = kind
            } else if let tab = info["tab"] as? String, let t = Router.TabID(rawValue: tab) {
                Router.shared.go(t)
            } else if let taskID {
                switch action {
                case Reminders.doneAction:
                    if let t = engine.task(taskID) {
                        if t.policy == .all && t.assignees.contains(engine.me) { engine.setMyPart(t, done: true) }
                        else { engine.setStatus(t, .done) }
                    }
                case Reminders.snoozeAction:
                    if let ctx = engine.context { Reminders.shared.snooze(taskID: taskID, context: ctx, me: engine.me) }
                default:
                    Router.shared.show(task: taskID)
                }
            } else if let conv {
                Router.shared.show(conversation: conv)
            }
        }
    }
}

extension Router.TabID: Identifiable { var id: String { rawValue } }
