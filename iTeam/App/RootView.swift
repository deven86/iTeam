import SwiftUI
import SwiftData

/// Bottom bar on iPhone: Chats · three modules you pick · Settings (five tabs, so iOS never hides any
/// behind “More”). Every other module opens from Settings → Modules. On iPad the bar becomes
/// a sidebar with room for everything, so all modules are listed there.
struct RootView: View {
    @ObservedObject private var admin = Admin.shared
    @ObservedObject private var desk = CompanyDesk.shared
    @ObservedObject private var invite = InvitePrompt.shared
    @ObservedObject private var tips = Tips.shared
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var router: Router
    @EnvironmentObject var modules: ModuleRegistry
    @ObservedObject private var store = Store.shared
    @ObservedObject private var rooms = Rooms.shared
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Query private var conversations: [Conversation]
    @Query(filter: #Predicate<ActivityItem> { !$0.read }) private var unreadActivity: [ActivityItem]
    @Query(filter: #Predicate<CareProfile> { !$0.deleted }) private var careProfiles: [CareProfile]
    @Query(filter: #Predicate<GymMember> { !$0.deleted }) private var gymMembers: [GymMember]

    @Query(filter: #Predicate<Post> { !$0.deleted && !$0.isStatus }) private var allPosts: [Post]
    @Query(filter: #Predicate<Prescription> { !$0.deleted && $0.status == "waiting" }) private var waitingRx: [Prescription]
    @Query(filter: #Predicate<BizRecord> { !$0.deleted && $0.parentID == "" }) private var bizRecords: [BizRecord]
    private var rxToReview: [Prescription] { waitingRx.filter { $0.patientID == engine.me } }
    @Query(filter: #Predicate<InviteEvent> { !$0.deleted }) private var invites: [InviteEvent]
    @AppStorage("onboard.tour.done") private var tourDone = false
    /// Dedicated kiosk device: the app always opens straight into this company's kiosk (set in the company profile).
    @AppStorage("kiosk.lock") private var kioskLock = ""
    @Query(filter: #Predicate<SurveyRecord> { $0.kind == "survey" && !$0.deleted }) private var surveyRecs: [SurveyRecord]
    /// People asked to answer a survey see the Survey tab free.
    private var surveysShared: Bool { surveyRecs.contains { $0.ownerID != engine.me } }
    @Query(filter: #Predicate<CRMLead> { !$0.deleted }) private var crmLeads: [CRMLead]
    /// In someone's CRM team or a client with a lead shared with me.
    private var crmShared: Bool { crmLeads.contains { $0.ownerID != engine.me } }
    @Query(filter: #Predicate<SocietyRecord> { $0.kind == "society" && !$0.deleted }) private var societyRecs: [SocietyRecord]
    /// A flat owner or committee member of someone's society.
    private var inSociety: Bool { societyRecs.contains { $0.society.ownerID != engine.me } }
    @Query(filter: #Predicate<BuildRecord> { $0.kind == "project" && !$0.deleted }) private var buildProjects: [BuildRecord]
    /// A buyer, partner, rehab tenant or team member of someone's project.
    private var inBuild: Bool { buildProjects.contains { $0.ownerID != engine.me } }
    @Query(filter: #Predicate<BuildRecord> { $0.kind == "store" && !$0.deleted }) private var stores: [BuildRecord]
    /// A team member of someone's store sees Stock free.
    private var inStore: Bool { stores.contains { $0.ownerID != engine.me } }
    @Query(filter: #Predicate<AttRecord> { $0.kind == "member" && !$0.deleted }) private var attMembers: [AttRecord]
    /// Employees and admins use Attendance free once someone adds them.
    private var inAttendance: Bool { attMembers.contains { $0.member.userID == engine.me && $0.member.accepted != false } }
    private var invitedToEvents: Bool { invites.contains { $0.hostID != engine.me && $0.end > .now } }
    @AppStorage("views.lastVisit") private var viewsLastVisit: Double = 0
    private var newPosts: Int {
        let since = Date(timeIntervalSince1970: viewsLastVisit)
        return allPosts.filter { $0.createdAt > since && $0.author != engine.me }.count
    }

    private var unreadChats: Int { conversations.filter { !$0.muted && $0.unread > 0 }.count }

    /// Module tabs the user can open right now.
    private var available: [Router.TabID] {
        var a: [Router.TabID] = [.views]
        let ownBiz = Set(bizRecords.filter { $0.ownerID == engine.me }.map(\.module))
        let sharedBiz = Set(bizRecords.filter { $0.ownerID != engine.me && ($0.subjectID == engine.me || ($0.subjectID.isEmpty && !$0.convID.isEmpty)) }.map(\.module))
        // Free extras: added from the Module Store — or shown automatically when someone shares something with you.
        if modules.isOn(ModuleRegistry.events) || invitedToEvents { a.append(.events) }
        if modules.isOn(ModuleRegistry.travel) || sharedBiz.contains("travel") { a.append(.travel) }
        if modules.isOn(ModuleRegistry.rooms) { a.append(.rooms) }
        if modules.isOn(ModuleRegistry.safety) { a.append(.safety) }
        if modules.isOn(ModuleRegistry.bills) { a.append(.bills) }
        // Grievances: anyone who raised one or must handle one sees the module (it's never sold).
        if modules.isOn(ModuleRegistry.grievance) || sharedBiz.contains("grievance") || ownBiz.contains("grievance") { a.append(.grievance) }
        if modules.isOn(ModuleRegistry.kids) || sharedBiz.contains("kids") { a.append(.kids) }
        for (info, spec) in [(ModuleRegistry.khata, BizSpecs.khata), (ModuleRegistry.tuition, BizSpecs.tuition), (ModuleRegistry.rent, BizSpecs.rent),
                             (ModuleRegistry.legal, BizSpecs.legal), (ModuleRegistry.clinic, BizSpecs.clinic), (ModuleRegistry.petCare, BizSpecs.petcare),
                             (ModuleRegistry.admissions, BizSpecs.admissions), (ModuleRegistry.vendors, BizSpecs.vendors), (ModuleRegistry.home, BizSpecs.home),
                             (ModuleRegistry.lostfound, BizSpecs.lostfound), (ModuleRegistry.procurement, BizSpecs.procurement), (ModuleRegistry.research, BizSpecs.research), (ModuleRegistry.farm, BizSpecs.farm), (ModuleRegistry.marketing, BizSpecs.marketing), (ModuleRegistry.library, BizSpecs.library)] {
            if modules.isOn(info) || (sharedBiz.contains(spec.module) && modules.isVisible(info)) { a.append(spec.tab) }
        }
        if modules.isOn(ModuleRegistry.businessTasks) { a.append(.tasks); a.append(.meetings) }
        if modules.isOn(ModuleRegistry.finance) { a.append(.finance) }
        if modules.isOn(ModuleRegistry.survey) || surveysShared { a.append(.survey) }
        if modules.isOn(ModuleRegistry.crm) || crmShared { a.append(.crm) }
        if modules.isOn(ModuleRegistry.society) || inSociety { a.append(.society) }
        if modules.isOn(ModuleRegistry.build) || inBuild { a.append(.build) }
        if modules.isOn(ModuleRegistry.stock) || inStore { a.append(.stock) }
        if modules.isOn(ModuleRegistry.hr) { a.append(.hr) }
        if modules.isOn(ModuleRegistry.roster) { a.append(.roster) }
        if modules.isOn(ModuleRegistry.attendance) || (inAttendance && modules.isVisible(ModuleRegistry.attendance)) { a.append(.attendance) }
        // Paid modules appear once bought (or unlocked for the owner / TestFlight testing) — or when
        // someone else shared a profile with you, because members use shared profiles free.
        let me = engine.me
        let sharedCare = careProfiles.contains { $0.createdBy != me && !$0.id.hasPrefix("c_demo") }
        let sharedGym = gymMembers.contains { $0.createdBy != me && !$0.id.hasPrefix("g_demo") }
        if modules.isOn(ModuleRegistry.iLifeCare) || (sharedCare && modules.isVisible(ModuleRegistry.iLifeCare)) { a.append(.care) }
        if modules.isOn(ModuleRegistry.gymTraining) || (sharedGym && modules.isVisible(ModuleRegistry.gymTraining)) { a.append(.gym) }
        if modules.isOn(ModuleRegistry.mindfulness) { a.append(.mind) }
        a.append(.activity)
        // One inbox for every decision waiting on me — first tile in Modules.
        a.insert(.approvals, at: 0)
        // Your own dashboard of numbers, lists and charts — can be pinned to the bottom bar.
        a.insert(.dashboard, at: 1)
        return a
    }

    private var inBar: [Router.TabID] {
        sizeClass == .regular ? available : modules.barTabs(available: available)
    }

    /// `available` reads every top-level record. The tab list asked for it once per tab (about 45 times a redraw);
    /// now it is worked out once at the top of each redraw and kept here for the tabs to read.
    private final class BarNow { var bar: [Router.TabID] = []; var available: [Router.TabID] = [] }
    @State private var now = BarNow()
    private func refreshBar() {
        let a = available
        now.available = a
        now.bar = sizeClass == .regular ? a : modules.barTabs(available: a)
    }

    @State private var restoreOffer: Backup.Found?
    @AppStorage("birthday.asked") private var birthdayAsked = false

    /// After a fresh install, offer the newest iCloud backup once.
    private func offerRestoreIfFresh() async {
        let key = "backup.restoreOffered"
        guard !UserDefaults.standard.bool(forKey: key), Backup.shared.lastDate == nil else { return }
        UserDefaults.standard.set(true, forKey: key)
        if let newest = await Backup.shared.available().first { restoreOffer = newest }
    }

    var body: some View {
        let _ = RenderCount.tick("Root")
        if !engine.isSetUp {
            OnboardingView()
        } else if !kioskLock.isEmpty {
            // Dedicated kiosk device: the kiosk is the whole app until the owner exits it.
            KioskProView(companyIDs: [kioskLock])
        } else {
            let _ = refreshBar()
            decorated(tabView)
                .overlay(alignment: .top) { WaitingBar() }
        }
    }

    private var tabView: some View {
        TabView(selection: $router.tab) {
            Tab("Chats", systemImage: "bubble.left.and.bubble.right.fill", value: Router.TabID.chats) {
                ChatListView()
            }
            .badge(unreadChats)

            moduleTabs
            moduleTabs2
            moduleTabs3
            moduleTabs4

            Tab("Settings", systemImage: "gearshape.fill", value: Router.TabID.settings) {
                SettingsHost()
            }
            .badge(now.bar.contains(.activity) ? 0 : unreadActivity.count)
        }
        .tabViewStyle(.sidebarAdaptable)
    }

    @TabContentBuilder<Router.TabID>
    private var moduleTabs: some TabContent<Router.TabID> {
        Tab("Views", systemImage: "play.rectangle.on.rectangle.fill", value: Router.TabID.views) {
            ViewsHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .views) }
        }
        .badge(newPosts)
        .hidden(!now.bar.contains(.views))

        Tab("Rooms", systemImage: "person.3.sequence.fill", value: Router.TabID.rooms) {
            RoomsHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .rooms) }
        }
        .badge(rooms.unreadTotal)
        .hidden(!now.bar.contains(.rooms))

        Tab("Events", systemImage: "party.popper.fill", value: Router.TabID.events) {
            EventsHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .events) }
        }
        .hidden(!now.bar.contains(.events))

        Tab("Safety", systemImage: "sos.circle.fill", value: Router.TabID.safety) {
            SafetyView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .safety) }
        }
        .hidden(!now.bar.contains(.safety))

        Tab("Doctor", systemImage: "stethoscope", value: Router.TabID.doctor) {
            DoctorHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .doctor) }
        }
        .badge(rxToReview.count)
        .hidden(!now.bar.contains(.doctor))

        ForEach(BizSpecs.all, id: \.module) { spec in
            Tab(spec.title, systemImage: spec.icon, value: spec.tab) {
                BizHomeView(spec: spec)
                    .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: spec.tab) }
            }
            .hidden(!now.bar.contains(spec.tab))
        }

    }

    @TabContentBuilder<Router.TabID>
    private var moduleTabs3: some TabContent<Router.TabID> {
        Tab("CRM", systemImage: "person.crop.circle.badge.checkmark", value: Router.TabID.crm) {
            CRMHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .crm) }
        }
        .hidden(!now.bar.contains(.crm))

        Tab("Society", systemImage: "building.2.crop.circle.fill", value: Router.TabID.society) {
            SocietyHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .society) }
        }
        .hidden(!now.bar.contains(.society))

        Tab("Builder", systemImage: "building.columns.fill", value: Router.TabID.build) {
            BuildHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .build) }
        }
        .hidden(!now.bar.contains(.build))

        Tab("Stock", systemImage: "shippingbox.fill", value: Router.TabID.stock) {
            StockHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .stock) }
        }
        .hidden(!now.bar.contains(.stock))

        Tab("HR", systemImage: "person.2.badge.gearshape.fill", value: Router.TabID.hr) {
            HRHomeView()
        }
        .hidden(!now.bar.contains(.hr))

        Tab("Roster", systemImage: "calendar.day.timeline.left", value: Router.TabID.roster) {
            RosterHomeView()
        }
        .hidden(!now.bar.contains(.roster))
    }

    /// Approvals and My Dashboard (own builder: one builder takes at most 10 tabs).
    @TabContentBuilder<Router.TabID>
    private var moduleTabs4: some TabContent<Router.TabID> {
        Tab("Dashboard", systemImage: "square.grid.2x2.fill", value: Router.TabID.dashboard) {
            NavigationStack { MyDashboardView() }
        }
        .hidden(!now.bar.contains(.dashboard))

        Tab("Approvals", systemImage: "checkmark.seal.fill", value: Router.TabID.approvals) {
            NavigationStack { ApprovalsInboxView() }
        }
        .hidden(!now.bar.contains(.approvals))
    }

    @TabContentBuilder<Router.TabID>
    private var moduleTabs2: some TabContent<Router.TabID> {
        Tab("Meetings", systemImage: "person.3.fill", value: Router.TabID.meetings) {
            MeetingsHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .meetings) }
        }
        .hidden(!now.bar.contains(.meetings))

        Tab("Survey", systemImage: "list.clipboard.fill", value: Router.TabID.survey) {
            SurveyHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .survey) }
        }
        .hidden(!now.bar.contains(.survey))


        Tab("Finance", systemImage: Currency.icon(".circle.fill"), value: Router.TabID.finance) {
            FinanceHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .finance) }
        }
        .hidden(!now.bar.contains(.finance))

        Tab("Attendance", systemImage: "person.badge.clock.fill", value: Router.TabID.attendance) {
            AttendanceHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .attendance) }
        }
        .hidden(!now.bar.contains(.attendance))

        Tab("Tasks", systemImage: "checklist", value: Router.TabID.tasks) {
            TaskDashboardView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .tasks) }
        }
        .hidden(!now.bar.contains(.tasks))

        Tab("Care", systemImage: "heart.text.square.fill", value: Router.TabID.care) {
            CareHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .care) }
        }
        .badge(rxToReview.count)
        .hidden(!now.bar.contains(.care))

        Tab("Gym", systemImage: "dumbbell.fill", value: Router.TabID.gym) {
            GymModuleView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .gym) }
        }
        .hidden(!now.bar.contains(.gym))

        Tab("Mind", systemImage: "leaf.fill", value: Router.TabID.mind) {
            MindHomeView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .mind) }
        }
        .hidden(!now.bar.contains(.mind))

        Tab("Activity", systemImage: "bell.fill", value: Router.TabID.activity) {
            ActivityView()
                .safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: .activity) }
        }
        .badge(unreadActivity.count)
        .hidden(!now.bar.contains(.activity))
    }

    private func decorated<V: View>(_ v: V) -> some View {
        v
            .onAppear { router.barTabs = now.bar; router.availableTabs = now.available; BarUsage.arrange(modules, available: now.available) }
            .onChange(of: now.available) { _, a in router.availableTabs = a }
            .onChange(of: now.bar) { _, bar in
                router.barTabs = bar
                // A tab that just left the bar reopens inside the hub instead of vanishing.
                if [Router.TabID.views, .events, .rooms, .doctor, .safety, .khata, .tuition, .rent, .legal, .clinic, .bills, .kids, .travel, .petcare, .admissions, .vendors, .home, .lostfound, .procurement, .grievance, .research, .farm, .marketing, .library, .survey, .crm, .society, .build, .stock, .meetings, .attendance, .finance, .tasks, .care, .gym, .mind, .activity, .approvals, .dashboard].contains(router.tab), !bar.contains(router.tab) {
                    router.tab = .chats
                }
            }
            .sheet(isPresented: Binding(get: { router.openMyDay != nil }, set: { if !$0 { router.openMyDay = nil } })) {
                NavigationStack { MyDayView(evening: router.openMyDay == "evening") }
            }
            .sheet(item: $restoreOffer) { f in RestoreOfferView(found: f) }
            .sheet(item: $router.openItem) { item in OpenItemView(item: item) }
            .sheet(isPresented: Binding(get: { tourDone && engine.isSetUp && !birthdayAsked && Birthday.date == nil }, set: { if !$0 { birthdayAsked = true } })) {
                BirthdayAskView { birthdayAsked = true }.presentationDetents([.medium])
            }
            .sheet(isPresented: $router.openModuleStore) { NavigationStack { ModuleStoreView() } }
            .sheet(isPresented: $invite.show) { InvitePopup().presentationDetents([.large]).presentationCornerRadius(32) }
            .sheet(item: $tips.explaining) { t in TipHowView(tip: t).presentationDetents([.medium, .large]) }
            .sheet(isPresented: $tips.pickingContact) { TipContactPicker() }
            .sheet(item: $tips.xoChat) { c in XOGamesView(convID: c.id) }
            .overlay(alignment: .bottom) {
                if let t = tips.showing {
                    TipCard(tip: t).padding(.horizontal, 12).padding(.bottom, 72).transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .fullScreenCover(isPresented: $desk.kiosk) { DeskKioskView() }
            .fullScreenCover(isPresented: Binding(get: { !tourDone && engine.isSetUp }, set: { if !$0 { tourDone = true } })) { WelcomeTour() }
            .overlay { if admin.updateRequired { UpdateRequiredView() } }
            .alert("Please reopen iTeam", isPresented: Binding(get: { UserDefaults.standard.bool(forKey: "store.openFailed") }, set: { if !$0 { UserDefaults.standard.set(false, forKey: "store.openFailed") } })) {
                Button("OK") { UserDefaults.standard.set(false, forKey: "store.openFailed") }
            } message: { Text("iTeam was still updating your data. Close iTeam (swipe it away) and open it again — your chats are safe.") }
            .overlay(alignment: .bottom) { NudgeCard().animation(.spring, value: Nudges.shared.current) }
            .overlay(alignment: .top) { if engine.isSetUp && tourDone { OfferPopupLayer() } }
            .task { Nudges.shared.onLaunch(); Moments.check(engine); ArchiveWork.cleanWorkingCopies(); ArchiveWork.warnIfLow() }
            .overlay { if admin.isBanned(engine.me) { BannedView(reason: admin.config.banReasons?[engine.me] ?? "", proof: admin.config.banProof?[engine.me]) } }
            .alert("\(engine.lockedModule?.title ?? "This module") is read-only", isPresented: Binding(get: { engine.lockedModule != nil }, set: { if !$0 { engine.lockedModule = nil } })) {
            Button("Open Module Store") { router.openModuleStore = true }
            Button("OK", role: .cancel) {}
        } message: {
            Text("Your free year has ended. Everything you saved is still here to read and export. Subscribe to add or change records. Personal use in Notes to self stays free.")
        }
        .task {
                TapHaptics.shared.install()
                if ScreenshotMode.on { ScreenshotMode.route(); return }
                Store.scheduleFreeYearNotices()
                Task {
                    await Admin.shared.load(me: engine.me)
                    _ = PrivateServer.shared          // vault phone: stay awake while charging
                    // Daily "Recommend iTeam" popup — after setup, the tour and the birthday question.
                    try? await Task.sleep(for: .seconds(4))
                    if tourDone && engine.isSetUp && (birthdayAsked || Birthday.date != nil) { InvitePrompt.shared.checkDue(config: Admin.shared.config) }
                    // A new offer pops up for 3 seconds (not on top of the invite popup).
                    try? await Task.sleep(for: .seconds(2))
                    if tourDone && engine.isSetUp && !InvitePrompt.shared.show { OfferCenter.shared.checkNew() }
                }
                engine.setForeground(true)
                await offerRestoreIfFresh()
                await engine.sync()
            }
    }
}

/// The Settings tab — or, after a module tile is tapped, that module in the same place.
///
/// Modules used to open as a sheet over Settings. A second sheet opened from inside one (Connect in a Trail, a step,
/// Raise requirement) then closed the module underneath it. Shown in place, every sheet a module opens is a
/// first-level sheet, exactly as for the modules in the bottom bar.
struct SettingsHost: View {
    @EnvironmentObject var router: Router

    var body: some View {
        ZStack {
            // Settings stays alive underneath, so its scroll position is still there on the way back.
            SettingsView()
                .opacity(router.moduleSheet == nil ? 1 : 0)
                .allowsHitTesting(router.moduleSheet == nil)
                .accessibilityHidden(router.moduleSheet != nil)
            if let t = router.moduleSheet {
                ModulesHubView.opened(t)
                    .id(t)
                    .transition(.move(edge: .trailing).combined(with: .opacity))
            }
        }
        .animation(.snappy(duration: 0.28), value: router.moduleSheet)
    }
}

/// The Modules tab: every module you have, as app-style tiles, plus the store and module requests.
struct UpdateRequiredView: View {
    var body: some View {
        ZStack {
            Rectangle().fill(.ultraThickMaterial).ignoresSafeArea()
            VStack(spacing: 16) {
                AppLogo(size: 84)
                Text("Please update iTeam").font(.title.bold())
                Text("This version is too old to send and receive messages and notifications reliably. Update to keep chatting with your team.")
                    .multilineTextAlignment(.center).foregroundStyle(.secondary)
                Link(destination: URL(string: "https://apps.apple.com/app/id6836669739")!) {
                    Label("Update on the App Store", systemImage: "arrow.down.app.fill").frame(maxWidth: .infinity)
                }
                .buttonStyle(.glassProminent).controlSize(.large)
                // App Review (13 Dec audit): the TestFlight button is shown only in a TestFlight build, never to App Store users.
                if Store.shared.isSandbox {
                    Link(destination: URL(string: "itms-beta://")!) {
                        Label("Open TestFlight", systemImage: "airplane").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.glass).controlSize(.large)
                }
            }
            .padding(32)
        }
    }
}

struct ModulesHubView: View {
    let available: [Router.TabID]
    let inBar: [Router.TabID]
    @EnvironmentObject var router: Router
    @EnvironmentObject var modules: ModuleRegistry
    @ObservedObject private var store = Store.shared
    @Environment(\.look) private var look
    @Query(filter: #Predicate<ActivityItem> { !$0.read }) private var unreadActivity: [ActivityItem]

    var body: some View {
        if let open = router.hubOpen, available.contains(open) {
            Self.content(open)
                .safeAreaInset(edge: .top, spacing: 0) {
                    HStack {
                        Button { withAnimation(.snappy) { router.hubOpen = nil } } label: {
                            Label("All modules", systemImage: "chevron.left").font(.subheadline.weight(.semibold))
                        }
                        .buttonStyle(.glass)
                        Spacer()
                    }
                    .padding(.horizontal).padding(.vertical, 6)
                }
        } else {
            grid
        }
    }

    /// Every module, with its "Connected to" strip (jump straight to the modules its data also lives in).
    static func content(_ t: Router.TabID) -> some View {
        inner(t).safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: t) }
    }

    /// A module opened from the Modules tiles: the same screen, with a way back in the strip at the bottom.
    /// (Tried at the top left on 6 Dec: it covered the company picker there, so it stays at the bottom.)
    static func opened(_ t: Router.TabID) -> some View {
        inner(t).safeAreaInset(edge: .bottom, spacing: 0) { ConnectedStrip(tab: t, back: true) }
    }

    @ViewBuilder
    private static func inner(_ t: Router.TabID) -> some View {
        switch t {
        case .views: ViewsHomeView()
        case .rooms: RoomsHomeView()
        case .doctor: DoctorHomeView()
        case .safety: SafetyView()
        case .events: EventsHomeView()
        case .khata: BizHomeView(spec: BizSpecs.khata)
        case .tuition: BizHomeView(spec: BizSpecs.tuition)
        case .rent: BizHomeView(spec: BizSpecs.rent)
        case .legal: BizHomeView(spec: BizSpecs.legal)
        case .clinic: BizHomeView(spec: BizSpecs.clinic)
        case .bills: BizHomeView(spec: BizSpecs.bills)
        case .kids: BizHomeView(spec: BizSpecs.kids)
        case .travel: BizHomeView(spec: BizSpecs.travel)
        case .petcare: BizHomeView(spec: BizSpecs.petcare)
        case .admissions, .vendors, .home, .lostfound, .procurement, .grievance, .research, .farm, .marketing, .library:
            if let s = BizSpecs.all.first(where: { $0.tab == t }) { BizHomeView(spec: s) }
        case .meetings: MeetingsHomeView()
        case .attendance: AttendanceHomeView()
        case .finance: FinanceHomeView()
        case .survey: SurveyHomeView()
        case .crm: CRMHomeView()
        case .society: SocietyHomeView()
        case .build: BuildHomeView()
        case .stock: StockHomeView()
        case .hr: HRHomeView()
        case .roster: RosterHomeView()
        case .tasks: TaskDashboardView()
        case .care: CareHomeView()
        case .gym: GymModuleView()
        case .mind: MindHomeView()
        case .approvals: NavigationStack { ApprovalsInboxView() }
        case .dashboard: NavigationStack { MyDashboardView() }
        default: ActivityView()
        }
    }

    private let columns = [GridItem(.adaptive(minimum: 96), spacing: 18)]

    /// 15 Dec 2026 (his words): Views, Rooms and Approvals are already on the Chats screen, so they have no tile
    /// here; the rest are in alphabetical order (in the language shown), so a module is easy to find.
    /// They still open from the Chats screen, the bottom bar and links, as before.
    private var gridTabs: [Router.TabID] {
        let hidden: Set<Router.TabID> = [.views, .rooms, .approvals]
        return available.filter { !hidden.contains($0) }
            .map { (tab: $0, name: NSLocalizedString(Self.tileInfo($0).title, comment: "")) }
            .sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
            .map(\.tab)
    }

    private var grid: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 22) {
                    if store.isOwner {
                        Label("Owner — every module is free on your Apple ID", systemImage: "crown.fill")
                            .font(.caption.weight(.semibold)).foregroundStyle(look.accent)
                    }
                    NavigationLink { MyProgressView() } label: { ProgressCard() }.buttonStyle(.plain)
                    LazyVGrid(columns: columns, spacing: 22) {
                        ForEach(gridTabs, id: \.self) { t in
                            Button { open(t) } label: { tile(t) }.buttonStyle(PressStyle())
                        }
                    }
                    .lookCard()

                    VStack(spacing: 10) {
                        Button {
                            router.openMyDay = Calendar.current.component(.hour, from: .now) >= 17 ? "evening" : "morning"
                        } label: {
                            hubRow("sun.max.fill", "My Day", "Today's brief, or how the day went")
                        }
                        NavigationLink { ModuleStoreView() } label: {
                            hubRow("bag.fill", "Module Store", "Add more modules to iTeam")
                        }
                        NavigationLink { ModuleRequestView() } label: {
                            hubRow("lightbulb.max.fill", "Request a module", "Tell us what your team needs next")
                        }
                        NavigationLink { BottomBarSettingsView() } label: {
                            hubRow("dock.rectangle", "Bottom bar", "Choose which modules sit in the bar")
                        }
                    }
                    .buttonStyle(PressStyle())
                }
                .padding()
                .frame(maxWidth: 760)
                .frame(maxWidth: .infinity)
            }
            .lookScreen()
            .navigationTitle("Modules")
        }
    }

    private func open(_ t: Router.TabID) {
        Haptics.tap()
        if inBar.contains(t) { router.tab = t } else { withAnimation(.snappy) { router.hubOpen = t } }
    }

    private func tile(_ t: Router.TabID) -> some View {
        let info = Self.tileInfo(t)
        return VStack(spacing: 8) {
            Image(systemName: info.icon)
                .font(.system(size: 28, weight: .semibold)).foregroundStyle(.white)
                .frame(width: 64, height: 64)
                .background(LinearGradient(colors: info.colors.map { Color(hex: $0) }, startPoint: .topLeading, endPoint: .bottomTrailing),
                            in: RoundedRectangle(cornerRadius: 17, style: .continuous))
                .overlay(alignment: .topTrailing) {
                    if t == .activity, !unreadActivity.isEmpty { CountBadge(count: unreadActivity.count).offset(x: 6, y: -6) }
                }
            Text(info.title).font(.caption.weight(.medium)).foregroundStyle(Color.primary).lineLimit(1)
            if inBar.contains(t) {
                Text("In bar").font(.caption2).foregroundStyle(look.textSecondary)
            }
        }
    }

    static func tileInfo(_ t: Router.TabID) -> (title: String, icon: String, colors: [UInt32]) {
        switch t {
        case .views: ("Views", "play.rectangle.on.rectangle.fill", [0xFF5F6D, 0xFFC371])
        case .rooms: ("Rooms", "person.3.sequence.fill", [0x7F7FD5, 0x86A8E7])
        case .doctor: ("Doctor", "stethoscope", [0x36D1DC, 0x5B86E5])
        case .safety: ("Safety", "sos.circle.fill", [0xFF416C, 0xB31217])
        case .events: ("Events", "party.popper.fill", [0xF953C6, 0xB91D73])
        case .meetings: ("Meetings", "person.3.fill", [0x4568DC, 0xB06AB3])
        case .attendance: ("Attendance", ModuleRegistry.attendance.icon, ModuleRegistry.attendance.colors)
        case .finance: ("Finance", ModuleRegistry.finance.icon, ModuleRegistry.finance.colors)
        case .survey: ("Survey", ModuleRegistry.survey.icon, ModuleRegistry.survey.colors)
        case .crm: ("CRM", ModuleRegistry.crm.icon, ModuleRegistry.crm.colors)
        case .society: ("Society", ModuleRegistry.society.icon, ModuleRegistry.society.colors)
        case .build: ("Builder & Infra", ModuleRegistry.build.icon, ModuleRegistry.build.colors)
        case .stock: ("Stock", ModuleRegistry.stock.icon, ModuleRegistry.stock.colors)
        case .hr: ("HR", ModuleRegistry.hr.icon, ModuleRegistry.hr.colors)
        case .roster: ("Roster", ModuleRegistry.roster.icon, ModuleRegistry.roster.colors)
        case .khata, .tuition, .rent, .legal, .clinic, .bills, .kids, .travel, .petcare, .admissions, .vendors, .home, .lostfound, .procurement, .grievance, .research, .farm, .marketing, .library:
            BizSpecs.all.first { $0.tab == t }.map { ($0.title, $0.icon, $0.colors) } ?? ("", "square", [0, 0])
        case .tasks: ("Tasks", ModuleRegistry.businessTasks.icon, ModuleRegistry.businessTasks.colors)
        case .care: ("Care", ModuleRegistry.iLifeCare.icon, ModuleRegistry.iLifeCare.colors)
        case .gym: ("Gym", ModuleRegistry.gymTraining.icon, ModuleRegistry.gymTraining.colors)
        case .mind: ("Mind", ModuleRegistry.mindfulness.icon, ModuleRegistry.mindfulness.colors)
        case .approvals: ("Approvals", "checkmark.seal.fill", [0x34C759, 0x0A84FF])
        case .dashboard: ("My Dashboard", "square.grid.2x2.fill", [0x5B5BF7, 0x00B4D8])
        default: ("Activity", "bell.fill", [0xFFB347, 0xFF6F61])
        }
    }

    private func hubRow(_ icon: String, _ title: String, _ subtitle: String) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon).font(.title3).foregroundStyle(look.accent).frame(width: 34)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.headline).foregroundStyle(Color.primary)
                Text(subtitle).font(.caption).foregroundStyle(look.textSecondary)
            }
            Spacer(minLength: 0)
            Image(systemName: "chevron.right").foregroundStyle(look.textSecondary)
        }
        .lookCard()
    }
}

/// Settings → Bottom bar: pick the two modules that sit next to Chats.
struct BottomBarSettingsView: View {
    @EnvironmentObject var modules: ModuleRegistry
    @EnvironmentObject var router: Router
    @Environment(\.look) private var look

    private var options: [Router.TabID] { router.availableTabs }

    var body: some View {
        let bar = modules.barTabs(available: options)
        List {
            Section {
                ForEach(options, id: \.self) { t in
                    let info = ModulesHubView.tileInfo(t)
                    Button {
                        Haptics.tap()
                        toggle(t, bar: bar)
                    } label: {
                        HStack {
                            Label(info.title, systemImage: info.icon).foregroundStyle(Color.primary)
                            Spacer()
                            if bar.contains(t) { Image(systemName: "checkmark.circle.fill").foregroundStyle(look.accent) }
                            else { Image(systemName: "circle").foregroundStyle(look.textSecondary) }
                        }
                    }
                }
            } header: {
                Text("In the bottom bar (pick \(ModuleRegistry.maxPinned))")
            } footer: {
                Text("iPhone shows five tabs: Chats, three modules you pick, and Settings. Every other module opens from Settings → Modules, so adding more modules never crowds the bar. On iPad every module is listed in the sidebar.")
            }
            Section {
                Toggle("Arrange by my usage", isOn: Binding(get: { BarUsage.auto }, set: { BarUsage.auto = $0 }))
            } footer: {
                Text("The module slots fill with the modules you open most (checked once a day). Turn off to keep your own choice.")
            }
            .lookRows()
        }
        .listStyle(.insetGrouped)
        .lookScreen()
        .navigationTitle("Bottom bar")
    }

    /// Removing a module from the bar brings the next one in; adding one pushes out the oldest.
    private func toggle(_ t: Router.TabID, bar: [Router.TabID]) {
        var next = bar
        if bar.contains(t) {
            next.removeAll { $0 == t }
            if let fill = options.first(where: { !bar.contains($0) && $0 != t }) { next.append(fill) }
        } else {
            next.append(t)
            if next.count > ModuleRegistry.maxPinned { next.removeFirst() }
        }
        modules.setPins(next)
        BarUsage.markManual()
    }
}

/// Settings → Modules: every module you can open, as app-style tiles, plus My Day, store and requests.
struct ModuleTilesSection: View {
    @EnvironmentObject var router: Router
    @Environment(\.look) private var look
    @Query(filter: #Predicate<ActivityItem> { !$0.read }) private var unreadActivity: [ActivityItem]
    private let columns = [GridItem(.adaptive(minimum: 84), spacing: 14)]

    var body: some View {
        LazyVGrid(columns: columns, spacing: 16) {
            ForEach(router.availableTabs, id: \.self) { t in
                let info = ModulesHubView.tileInfo(t)
                Button {
                    Haptics.tap()
                    if router.barTabs.contains(t) { router.tab = t } else { router.moduleSheet = t }
                } label: {
                    VStack(spacing: 6) {
                        Image(systemName: info.icon)
                            .font(.system(size: 24, weight: .semibold)).foregroundStyle(.white)
                            .frame(width: 56, height: 56)
                            .background(LinearGradient(colors: info.colors.map { Color(hex: $0) }, startPoint: .topLeading, endPoint: .bottomTrailing),
                                        in: RoundedRectangle(cornerRadius: 15, style: .continuous))
                            .overlay(alignment: .topTrailing) {
                                if t == .activity, !unreadActivity.isEmpty { CountBadge(count: unreadActivity.count).offset(x: 6, y: -6) }
                            }
                        Text(info.title).font(.caption.weight(.medium)).foregroundStyle(Color.primary).lineLimit(1)
                        if router.barTabs.contains(t) { Text("In bar").font(.caption2).foregroundStyle(look.textSecondary) }
                    }
                }
                .buttonStyle(PressStyle())
            }
        }
        .padding(.vertical, 6)
    }
}


/// Opens the exact item a notification or Activity row points to.
struct OpenItemView: View {
    let item: Router.OpenItem
    var body: some View {
        switch item.kind {
        case "biz":
            if let spec = BizSpecs.spec(item.module) { NavigationStack { BizParentView(spec: spec, recordID: item.id) } }
            else { ContentUnavailableView("Not found", systemImage: "questionmark") }
        case "meeting": NavigationStack { MeetingDetailView(meetingID: item.id) }
        case "game": GameOpenView(gameID: item.id)
        case "crm": NavigationStack { CRMLeadDetailView(leadID: item.id) }
        case "approvals": ApprovalsSheet(focus: item.id)
        case "build": BuildOpenView(id: item.id)
        case "fin": FinOpenView(book: item.module, id: item.id)
        default: ContentUnavailableView("Not found", systemImage: "questionmark")
        }
    }
}



/// A scanned receipt / voucher / Finance entry: opens it only on a phone that holds that book as owner or admin
/// (a personal entry exists only on its owner's own devices).
struct FinOpenView: View {
    let book: String
    let id: String
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var modules: ModuleRegistry
    var body: some View {
        let r = (try? engine.context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.id == id })))?.first
        NavigationStack {
            if let r, !r.deleted, r.book == book, engine.finBooks.contains(where: { $0.id == book }) {
                FinEntryEditor(book: r.book, existing: r, direction: r.direction, pro: modules.isOn(ModuleRegistry.financePro))
            } else {
                ContentUnavailableView("You are not a member", systemImage: "lock", description: Text("This belongs to a company book you are not part of, or it was deleted."))
            }
        }
    }
}

/// A scanned requirement / stock / Builder code: opens it when this phone holds it — only people of its store, site
/// or company do.
struct BuildOpenView: View {
    let id: String
    @EnvironmentObject var engine: SyncEngine
    var body: some View {
        NavigationStack {
            if let r = engine.bRecord(id), !r.deleted, engine.canOpen(build: r) {
                if r.kind == "req" { ReqDetailView(r: r) } else { BuildDetail(r: r) }
            } else {
                ContentUnavailableView("You are not a member", systemImage: "lock", description: Text("This belongs to a store, site or company you are not part of, or it was deleted."))
            }
        }
    }
}

/// The Approvals inbox opened on top (from the bell, a notification or a link).
struct ApprovalsSheet: View {
    let focus: String
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            ApprovalsInboxView(focus: focus)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}
