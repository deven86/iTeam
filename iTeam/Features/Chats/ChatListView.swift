import SwiftUI
import UserNotifications
import SwiftData

struct ChatListView: View {
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var router: Router
    @Environment(\.look) private var look
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Query(sort: \Conversation.lastActivity, order: .reverse) private var conversations: [Conversation]
    @State private var showPending = false
    @Query(filter: #Predicate<ActivityItem> { !$0.read }, sort: \ActivityItem.date, order: .reverse) private var newActivity: [ActivityItem]
    @Query(filter: #Predicate<Contact> { $0.isRequest && !$0.blocked }) private var requests: [Contact]
    /// All contacts once per redraw — rows must never fetch from the database while drawing (that caused a redraw loop).
    @Query private var allContacts: [Contact]
    @ObservedObject private var rewards = Rewards.shared
    @AppStorage(SkySettings.backgroundKey) private var skyOn = true
    @AppStorage(HomeScene.key) private var homeScene = ""
    @AppStorage(Festive.onKey) private var festiveOn = true
    @ObservedObject private var themeStore = Store.shared
    @Environment(\.colorScheme) private var scheme

    enum Filter: String, CaseIterable, Identifiable {
        case all = "All", unread = "Unread", personal = "Personal", groups = "Groups", archived = "Archived"
        var id: String { rawValue }
    }

    @State private var filter: Filter = .all
    @State private var search = ""
    @State private var showNewChat = false
    @State private var showAddContact = false
    @State private var editProfile = false
    @State private var askPresence = false
    @State private var pinLimit = false
    @ObservedObject private var backup = Backup.shared
    @Query(filter: #Predicate<Post> { !$0.deleted && $0.isStatus }) private var minis: [Post]
    /// People with a live mini: true = something unseen (coloured ring), false = all seen (grey ring).
    private var miniRing: [String: Bool] {
        var out: [String: Bool] = [:]
        for p in minis where p.isLive && p.author != engine.me {
            let unseen = !UserDefaults.standard.bool(forKey: "views.seen." + p.id)
            out[p.author] = (out[p.author] ?? false) || unseen
        }
        return out
    }
    @State private var path: [String] = []
    @State private var selection: String?

    private var visible: [Conversation] {
        let q = search.trimmingCharacters(in: .whitespaces).lowercased()
        return conversations
            .filter { !$0.locked && !$0.pendingInvite }
            .filter { c in
                switch filter {
                case .all: !c.archived
                case .unread: !c.archived && c.unread > 0
                case .personal: !c.archived && !c.isGroup
                case .groups: !c.archived && c.isGroup
                case .archived: c.archived
                }
            }
            .filter { q.isEmpty || $0.title.lowercased().contains(q) || $0.lastPreview.lowercased().contains(q) }
            .sorted { ($0.pinned ? 1 : 0, $0.lastActivity) > ($1.pinned ? 1 : 0, $1.lastActivity) }
    }

    /// Rows without a colour of their own: the four looks give them their card colour.
    private var plainRow: AnyView? { look.style.isDesign ? AnyView(look.surface) : nil }

    var body: some View {
        let _ = RenderCount.tick("ChatList")
        Group {
            if sizeClass == .regular {
                NavigationSplitView {
                    decorated(List(selection: $selection) { listContent })
                        .navigationSplitViewColumnWidth(min: 320, ideal: 390, max: 460)
                } detail: {
                    NavigationStack {
                        if let selection { ChatView(convID: selection).id(selection) }
                        else {
                            // Same backdrop as every other screen (it used to be plain black on iPad).
                            EmptyStateView(icon: "bubble.left.and.bubble.right", title: "Pick a chat", message: "Or start a new one with the compose button.")
                                .frame(maxWidth: .infinity, maxHeight: .infinity)
                                .lookScreen()
                        }
                    }
                }
            } else {
                NavigationStack(path: $path) {
                    decorated(List { listContent })
                        .navigationDestination(for: String.self) { ChatView(convID: $0) }
                }
            }
        }
        .sheet(isPresented: $showNewChat) {
            NewChatView { conv in open(conv.id) }
        }
        .sheet(isPresented: $showAddContact) { AddContactView() }
        .sheet(isPresented: $editProfile) { NavigationStack { EditProfileView() } }
        .task { DemoChats.ensureAvatars(engine) }
        .sheet(item: $router.pendingInvite) { invite in AddContactView(invite: invite) }
        .onChange(of: router.openConversation) { _, id in
            guard let id else { return }
            open(id)
            router.openConversation = nil
        }
    }

    private func open(_ id: String) {
        if sizeClass == .regular { selection = id } else { path = [id] }
    }

    /// Up to 3 pinned chats at the top.
    private func togglePin(_ c: Conversation) {
        if !c.pinned && conversations.filter({ $0.pinned }).count >= 3 { pinLimit = true; Haptics.warning(); return }
        c.pinned.toggle(); engine.save()
    }

    private var contactsByID: [String: Contact] { Dictionary(allContacts.map { ($0.userID, $0) }, uniquingKeysWith: { a, _ in a }) }

    @ViewBuilder
    private var listContent: some View {
            // Title row: Chats with Rooms always beside it.
            Section {
                ChatsHeaderSwitch()
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
                .listRowInsets(EdgeInsets(top: 0, leading: 4, bottom: 0, trailing: 0))
                // mini sits between the title row and the filters.
                if search.isEmpty {
                    MiniRow()
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                        .listRowInsets(EdgeInsets(top: 2, leading: 4, bottom: 2, trailing: 4))
                }
                Picker("Filter", selection: $filter) {
                    ForEach(Filter.allCases) { Text($0.rawValue).tag($0) }
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
                .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))
                syncBanner
                NewPhoneRestoreBanner(chatCount: conversations.filter { !$0.isDemo }.count).listRowBackground(plainRow)
                AppUpdateBanner()
                AndroidBridgePrompt()
                NotificationsOffCard()
                Group {
                if backup.iCloudFull {
                    NavigationLink { BackupView() } label: {
                        Label {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("iCloud is full — backup failed").font(.footnote.bold())
                                Text("Messages still send, but your chats aren't backed up. Free space: Settings → your name → iCloud → Manage Storage, or upgrade iCloud+.").font(.caption2)
                            }
                        } icon: { Image(systemName: "icloud.slash.fill") }
                        .foregroundStyle(look.danger)
                    }
                } else if backup.needsWarning && conversations.contains(where: { !$0.isDemo }) {
                    NavigationLink { BackupView() } label: {
                        Label {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(backup.lastDate == nil ? "Not backed up" : "Backup is out of date").font(.footnote.bold())
                                Text("Deleting iTeam would erase these chats. Tap to back up to iCloud.").font(.caption2)
                            }
                        } icon: { Image(systemName: "exclamationmark.icloud") }
                        .foregroundStyle(look.warning)
                    }
                }
                }.listRowBackground(plainRow)
            }

            let invites = conversations.filter { $0.pendingInvite && !$0.left }
            if !invites.isEmpty && filter == .all {
                Section("Group invites") {
                    ForEach(invites) { g in
                        HStack(spacing: 12) {
                            AvatarView(name: g.title, imageData: g.avatar, size: 40, isGroup: true)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(g.title).font(.headline)
                                Text("Added by someone not in your contacts").font(.caption).foregroundStyle(look.textSecondary)
                            }
                            Spacer()
                            Button("Join") { g.pendingInvite = false; engine.save() }.buttonStyle(.glassProminent).controlSize(.small)
                            Button("Leave") { engine.leave(g); g.pendingInvite = false; engine.save() }.buttonStyle(.glass).controlSize(.small)
                        }
                    }
                }
                .lookRows()
            }

            if !requests.isEmpty && filter == .all {
                Section("Message requests") {
                    ForEach(requests) { c in RequestRow(contact: c) }
                }
                .lookRows()
            }

            Section {
                // Worked out once per redraw. Before, every row rebuilt the whole contacts table and re-scanned all minis,
                // and the chat list was filtered and sorted twice — that made scrolling stutter on every sync.
                let rows = visible
                let rings = miniRing
                let people = contactsByID
                let myID = engine.me
                if rows.isEmpty {
                    emptyState.listRowBackground(Color.clear)
                }
                ForEach(Array(rows.enumerated()), id: \.element.id) { i, c in
                    let theme = c.isGroup ? 0 : (c.peerID.map { rewards.theme(for: $0) } ?? 0)
                    NavigationLink(value: c.id) {
                        VStack(spacing: 0) {
                            ConversationRow(conv: c, ring: c.isGroup ? nil : c.peerID.flatMap { rings[$0] }, peer: c.peerID.flatMap { people[$0] }, me: myID, theme: theme)
                            if look.style == .loom { LoomChatThread(id: c.id, unread: c.unread) }
                        }
                    }
                        .tag(c.id)
                        .modifier(ThemedRow(theme: theme))
                        .appear(i)
                        .swipeActions(edge: .leading) {
                            Button { c.unread = c.unread > 0 ? 0 : 1; engine.save() } label: {
                                Label(c.unread > 0 ? "Read" : "Unread", systemImage: c.unread > 0 ? "envelope.open" : "envelope.badge")
                            }.tint(.blue)
                            Button { togglePin(c) } label: {
                                Label(c.pinned ? "Unpin" : "Pin", systemImage: c.pinned ? "pin.slash" : "pin")
                            }.tint(.orange)
                        }
                        .swipeActions(edge: .trailing) {
                            Button { c.archived.toggle(); engine.save() } label: {
                                Label(c.archived ? "Unarchive" : "Archive", systemImage: "archivebox")
                            }.tint(.indigo)
                            Button { engine.setMuted(c, !c.muted) } label: {
                                Label(c.muted ? "Unmute" : "Mute", systemImage: c.muted ? "bell" : "bell.slash")
                            }.tint(.gray)
                        }
                        .contextMenu {
                            Button(c.pinned ? "Unpin" : "Pin", systemImage: "pin") { togglePin(c) }
                            Button(c.muted ? "Unmute" : "Mute", systemImage: "bell.slash") { engine.setMuted(c, !c.muted) }
                            Button(c.archived ? "Unarchive" : "Archive", systemImage: "archivebox") { c.archived.toggle(); engine.save() }
                            Button("Delete from this device", systemImage: "trash", role: .destructive) { engine.deleteLocally(c) }
                        }
                }
            }
            .lookRows()
    }

    private func decorated<L: View>(_ list: L) -> some View {
        list
        .listStyle(.insetGrouped)
        .listSectionSpacing(.compact)
        .environment(\.defaultMinListRowHeight, 0)
        // A chosen, owned Home screen theme shows in every look (A24, 13 Dec 2026): the look's own wallpaper steps aside
        // on this screen only. Without a theme each look keeps its wallpaper (Pastel Breeze: the time-of-day sky).
        // Christmas and New Year: free and on for everyone until 15 January (Settings → Home screen theme switches it off).
        .modifier(HomeScreenBackground(scene: look.style.isDesign ? "" : festiveOn && Festive.active ? Festive.slug : !homeScene.isEmpty && themeStore.ownsHome(SceneSpecs.slug(homeScene)) ? homeScene : "",
                                       sky: skyOn && look.style == .classic && !(DayPart.now() == .night && scheme == .light)))
        .searchable(text: $search, prompt: "Search chats")
        .refreshable { await engine.sync(); await engine.refreshPresence(force: true) }
        // Latest offers: the small curved tab under the title (only on the chat list, never inside a chat).
        .overlay(alignment: .top) { OfferTabSlot() }
        .onAppear { CrashReporter.shared.crumb("chat list shown (\(conversations.count) chats)") }
        .task {
            // Online dots: refresh who's active while the chat list is on screen.
            while !Task.isCancelled {
                await Rewards.shared.refresh(me: engine.me)
                await engine.refreshPresence()
                try? await Task.sleep(for: .seconds(50))
            }
        }
        .onAppear {
            if !MyDetails.lastSeenEveryone && !UserDefaults.standard.bool(forKey: "presence.asked") { askPresence = true }
        }
        .alert("You can pin up to 3 chats", isPresented: $pinLimit) { Button("OK") {} } message: { Text("Unpin one to pin this chat.") }
        .alert("Show when you're online?", isPresented: $askPresence) {
            Button("Turn on") {
                UserDefaults.standard.set(true, forKey: "presence.asked")
                MyDetails.lastSeenEveryone = true
                UserDefaults.standard.set(0, forKey: "lastSeen.pushed")
                Task { await engine.touchLastSeen(); await engine.refreshPresence(force: true) }
            }
            Button("Not now", role: .cancel) { UserDefaults.standard.set(true, forKey: "presence.asked") }
        } message: {
            Text("Your contacts see a green dot when you're online and your last seen time — and you see theirs. You can change this anytime in Settings → Privacy.")
        }
        .navigationTitle("Chats")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(removing: .title)
        .toolbar {
            // 20 Dec 2026: Today takes the place of the profile picture (what to decide, what needs attention, today's
            // schedule). My profile opens from the picture inside Today, and from Settings as before.
            ToolbarItem(placement: .topBarLeading) { TodayButton() }
            ToolbarItem(placement: .principal) { Greeting(name: engine.myName) }
            ToolbarItemGroup(placement: .topBarTrailing) {
                ApprovalsBell()
                Menu {
                    Button("Add contact (QR or link)", systemImage: "qrcode") { showAddContact = true }
                    ShareLink(item: URL(string: "https://iteamchat.in/get.html")!,
                              message: Text("Join me on iTeam — free, private chat and team work:")) {
                        Label("Invite friends to iTeam", systemImage: "paperplane.fill")
                    }
                } label: { Image(systemName: "person.crop.circle.badge.plus") }
                    .accessibilityLabel("Add or invite people")
                Button { showNewChat = true } label: { Image(systemName: "square.and.pencil") }
                    .accessibilityLabel("New chat")
            }
        }
    }

    @ViewBuilder
    private var syncBanner: some View {
        switch engine.status {
        case .offline, .noAccount, .failed:
            Label(engine.status.label, systemImage: engine.status == .offline ? "wifi.slash" : "exclamationmark.icloud")
                .font(.footnote)
                .foregroundStyle(look.warning)
                .listRowBackground(Color.clear)
        default:
            // Latest 10 unseen activities; opening one marks it seen and the next one takes its place.
            // ("Waiting to sync" now lives in Settings.)
            // The Scan button sits at the start of this row, always (16 Dec 2026).
            if !ScreenshotMode.on {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ScanAnyButton()
                        ForEach(newActivity.prefix(10)) { a in
                            Button { openActivity(a) } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(a.text).font(.footnote.weight(.semibold)).lineLimit(2).multilineTextAlignment(.leading)
                                    Text(a.date, style: .relative).font(.caption2).foregroundStyle(look.textSecondary)
                                }
                                .frame(width: 160, alignment: .leading).padding(.horizontal, 10).padding(.vertical, 8)
                                .background(look.accent.opacity(0.10), in: RoundedRectangle(cornerRadius: 16))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 2)
                }
                .contentMargins(.horizontal, 4, for: .scrollContent)
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
                .listRowInsets(EdgeInsets(top: 2, leading: 0, bottom: 2, trailing: 0))
            }
        }
    }

    private func openActivity(_ a: ActivityItem) {
        a.read = true
        if !a.link.isEmpty, let url = URL(string: a.link) { router.handle(url) }
        else if let t = a.taskID { router.show(task: t) }
        else if let c = a.convID { router.show(conversation: c) }
    }

    @ViewBuilder
    private var emptyState: some View {
        if conversations.isEmpty {
            VStack(spacing: 4) {
                EmptyStateView(icon: "bubble.left.and.bubble.right", title: "No chats yet",
                               message: "Add someone by scanning their iTeam QR code, then say hello.",
                               actionTitle: "Add a contact") { showAddContact = true }
                Button {
                    let conv = DemoChats.create(engine)
                    open(conv.id)
                } label: {
                    Label("Try a demo team chat", systemImage: "sparkles")
                }
                .buttonStyle(.glass)
                .controlSize(.large)
                Button("Notes to self") { open(DemoChats.notesToSelf(engine).id) }
                    .padding(.top, 6)
            }
            .frame(maxWidth: .infinity)
        } else {
            Text(search.isEmpty ? "Nothing here." : "No chats match “\(search)”.")
                .foregroundStyle(look.textSecondary).frame(maxWidth: .infinity).padding()
        }
    }
}

struct ConversationRow: View {
    let conv: Conversation
    /// nil = no mini; true = unseen mini; false = seen.
    var ring: Bool? = nil
    /// The other person (direct chats), handed in by the list — never fetched here.
    var peer: Contact? = nil
    /// My ID, handed in — rows must not observe the whole SyncEngine (every sync change redrew every row).
    var me: String = ""
    /// Their reward theme (0 = none): a small scene behind the right side of the card.
    var theme: Int = 0
    @Environment(\.look) private var look

    private var avatar: Data? { conv.isGroup ? conv.avatar : peer?.avatar }

    var body: some View {
        let _ = RenderCount.tick("ChatRow")
        HStack(spacing: 12) {
            AvatarView(name: conv.title, imageData: avatar, size: ring == nil ? 50 : 44, isGroup: conv.isGroup)
                .padding(ring == nil ? 0 : 3)
                .overlay {
                    if let ring {
                        Circle().stroke(ring ? AnyShapeStyle(look.gradient) : AnyShapeStyle(Color.secondary.opacity(0.45)), lineWidth: 2.5)
                    }
                }
                .overlay(alignment: .bottomTrailing) {
                    if !conv.isGroup, let p = conv.peerID, p != me, peer?.isOnline == true {
                        Circle().fill(Color.red).frame(width: 14, height: 14)
                            .overlay(Circle().stroke(Color(.systemBackground), lineWidth: 2.5))
                            .accessibilityLabel("Online")
                    }
                }
            VStack(alignment: .leading, spacing: 3) {
                HStack {
                    Text(conv.isGroup || (peer?.nick ?? "").isEmpty ? conv.title : "\(conv.title) · \(peer?.nick ?? "")").font(.headline).lineLimit(1)
                    if !conv.isGroup, let p = conv.peerID { NameBadge(userID: p, plus: peer?.plus == true) }
                    if conv.pinned { Image(systemName: "pin.fill").font(.caption2).foregroundStyle(look.textSecondary) }
                    if conv.muted { Image(systemName: "bell.slash.fill").font(.caption2).foregroundStyle(look.textSecondary) }
                    Spacer()
                    Text(Fmt.chatTime(conv.lastActivity)).font(.caption)
                        .foregroundStyle(conv.unread > 0 && !conv.muted ? look.accent : look.textSecondary)
                        .modifier(TimeGlow(on: theme > 0))
                }
                HStack {
                    Text(conv.left ? "You're no longer in this group" : (conv.lastPreview.isEmpty ? "No messages yet" : conv.lastPreview))
                        .font(.subheadline).foregroundStyle(look.textSecondary).lineLimit(2)
                    Spacer()
                    if conv.unread > 0 { CountBadge(count: conv.unread, muted: conv.muted) }
                }
            }
        }
        .padding(.vertical, 4)
    }
}

/// Puts a person's reward theme behind the whole row (edge to edge, clipped by the card's corners).
struct ThemedRow: ViewModifier {
    let theme: Int
    func body(content: Content) -> some View {
        if theme > 0 { content.listRowBackground(ThemeRowBackground(themeID: theme)) } else { content }
    }
}

/// A soft white glow so the time stays readable on top of a theme scene.
struct TimeGlow: ViewModifier {
    let on: Bool
    func body(content: Content) -> some View {
        if on {
            content.padding(.horizontal, 5).padding(.vertical, 1)
                .background(Capsule().fill(.white.opacity(0.75)).blur(radius: 3))
        } else { content }
    }
}

struct RequestRow: View {
    let contact: Contact
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look

    var body: some View {
        HStack(spacing: 12) {
            AvatarView(name: contact.name, imageData: contact.avatar, size: 44)
            VStack(alignment: .leading, spacing: 2) {
                Text(contact.name).font(.headline)
                Text("Not in your contacts").font(.caption).foregroundStyle(look.textSecondary)
            }
            Spacer()
            Button("Add") { engine.acceptRequest(contact) }.buttonStyle(.glassProminent).controlSize(.small)
            Menu {
                Button("Block", systemImage: "hand.raised", role: .destructive) { engine.setBlocked(contact, true) }
                Button("Report spam and block", systemImage: "exclamationmark.bubble", role: .destructive) { engine.report(contact, reason: "Spam or scam (message request)") }
            } label: { Text("Block") }.buttonStyle(.glass).controlSize(.small)
        }
    }
}


/// What's waiting to be sent, and why — with a retry.
struct PendingSyncView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(sort: \OutboxItem.createdAt) private var items: [OutboxItem]
    var body: some View {
        NavigationStack {
            List {
                ForEach(items) { i in
                    VStack(alignment: .leading, spacing: 3) {
                        Text("\(i.kind == "key" ? "Chat key" : "Update") for \(engine.conversation(i.convID)?.title ?? "a chat")").font(.subheadline.weight(.semibold))
                        Text("Waiting since \(i.createdAt.formatted(date: .abbreviated, time: .shortened)) · tries \(i.attempts)").font(.caption).foregroundStyle(.secondary)
                        if let e = i.lastError, !e.isEmpty { Text(e).font(.caption).foregroundStyle(.orange) }
                    }
                    .swipeActions { Button("Discard", role: .destructive) { engine.context.delete(i); engine.save(); engine.refreshCounts() } }
                }
            }
            .navigationTitle("Waiting to sync")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Done") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Retry now") { engine.retryFailed() } }
            }
        }
    }
}


/// "Update available" when the App Store has a newer version than this one (Apple's public lookup; no server of ours).
struct AppUpdateBanner: View {
    @State private var newer: String?
    @Environment(\.openURL) private var openURL

    var body: some View {
        let _ = RenderCount.tick("UpdateBanner")
        Group {
            if let v = newer {
                Button { openURL(URL(string: "https://apps.apple.com/app/id\(AppUpdateBanner.appID)")!) } label: {
                    Label { VStack(alignment: .leading, spacing: 2) {
                        Text("Update available (\(v))").font(.subheadline.bold())
                        Text("Tap to update in the App Store.").font(.caption).foregroundStyle(.secondary)
                    } } icon: { Image(systemName: "arrow.down.app.fill").foregroundStyle(.tint) }
                }
                .listRowSeparator(.hidden)
            }
        }
        .task { newer = await Self.checkOnce() }
    }

    static var appID = "0"
    /// One App Store lookup per launch: a redrawing list re-ran this task and asked Apple again and again.
    @MainActor private static var cached: (done: Bool, value: String?) = (false, nil)
    @MainActor static func checkOnce() async -> String? {
        if cached.done { return cached.value }
        let v = await check(); cached = (true, v); return v
    }

    static func check() async -> String? {
        let mine = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0"
        guard let url = URL(string: "https://itunes.apple.com/lookup?bundleId=com.jondhale.iteam&country=in&t=\(Int(Date().timeIntervalSince1970))"),
              let (data, _) = try? await URLSession.shared.data(from: url),
              let j = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let r = (j["results"] as? [[String: Any]])?.first,
              let store = r["version"] as? String else { return nil }
        if let id = r["trackId"] as? Int { appID = String(id) }
        return store.compare(mine, options: .numeric) == .orderedDescending ? store : nil
    }
}


/// Android connection is the default: until it's on, offer it once at the top of Chats (one tap with Apple ID).
struct AndroidBridgePrompt: View {
    @EnvironmentObject var engine: SyncEngine
    // Asked again once (15 Dec 2026): connecting now also makes messages arrive at once.
    @AppStorage("bridge.promptDismissed.2") private var dismissed = false
    @State private var busy = false
    @State private var on = RelayClient.shared.isOn
    var body: some View {
        let _ = RenderCount.tick("AndroidPrompt")
        // Shown only if joining by itself did not work (19 Dec 2026: every iPhone joins the server on its own).
        if !on && !RelayClient.shared.isOn && !dismissed && !engine.me.isEmpty && engine.lastSync != nil {
            VStack(alignment: .leading, spacing: 8) {
                Label("Faster messages, and chat with other phones", systemImage: "bolt.fill").font(.subheadline.bold())
                Text("Turn on once with your Apple ID. Messages arrive at once while iTeam is open, and you can chat with people on Android. Everything stays end-to-end encrypted.").font(.caption).foregroundStyle(.secondary)
                HStack {
                    Button(busy ? "Connecting…" : "Turn on") {
                        busy = true
                        Task {
                            do { try await RelayClient.shared.join(me: engine.me); on = true; Haptics.success() } catch { Haptics.warning() }
                            busy = false
                        }
                    }.buttonStyle(.borderedProminent).disabled(busy)
                    Button("Not now") { dismissed = true }.buttonStyle(.bordered)
                }
            }
            .listRowSeparator(.hidden)
        }
    }
}


/// "Good morning, Devendra" in the top bar, changing with the time of day.
struct Greeting: View {
    let name: String
    var body: some View {
        TimelineView(.everyMinute) { ctx in
            let first = name.split(separator: " ").first.map(String.init) ?? name
            Text("\(Self.phrase(ctx.date)), \(first)")
                .font(.subheadline.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.7)
                .accessibilityAddTraits(.isHeader)
        }
    }
    static func phrase(_ d: Date) -> String {
        switch Calendar.current.component(.hour, from: d) {
        case 5..<12: String(localized: "Good morning")
        case 12..<17: String(localized: "Good afternoon")
        case 17..<21: String(localized: "Good evening")
        default: String(localized: "Good night")
        }
    }
}


/// The time-of-day sky behind the chat list (classic look only; other looks have their own wallpaper).
struct HomeScreenBackground: ViewModifier {
    let scene: String
    let sky: Bool
    func body(content: Content) -> some View {
        if !scene.isEmpty { content.scrollDismissesKeyboard(.interactively).modifier(SkyBackground(on: false, scene: scene)) }
        else { content.lookScreen().modifier(SkyBackground(on: sky)) }
    }
}

struct SkyBackground: ViewModifier {
    let on: Bool
    /// A premium Home screen theme, when one is chosen and owned.
    var scene = ""
    func body(content: Content) -> some View {
        if scene == Festive.slug { content.scrollContentBackground(.hidden).background { FestiveBackdrop() }.overlay { FestiveFront() }.modifier(FestiveNight()) }
        else if !scene.isEmpty { content.scrollContentBackground(.hidden).background { SceneHomeBackdrop(key: scene) } }
        else if on { content.scrollContentBackground(.hidden).background { TimeOfDayBackdrop() } } else { content }
    }
}


/// Chats · Rooms · ▶ — one glass pill that slides to whichever you tap, then opens it.
struct ChatsHeaderSwitch: View {
    @EnvironmentObject var router: Router
    @Namespace private var ns
    @State private var sel = 0

    var body: some View {
        HStack(alignment: .center, spacing: 4) {
            seg(0) { Text("Chats").font(.title.bold()).lineLimit(1).fixedSize() }
            seg(1) {
                HStack(spacing: 5) {
                    Image(systemName: "person.3.fill").font(.footnote)
                    Text("Rooms").font(.subheadline.weight(.semibold)).lineLimit(1).fixedSize()
                }
            }
            .accessibilityHint("Open public and private rooms")
            seg(2) { Image(systemName: "play.fill").font(.subheadline) }
                .accessibilityLabel("Views").accessibilityHint("Open the Views feed")
            Spacer(minLength: 0)
        }
        .onAppear { sel = 0 }
    }

    private func seg<V: View>(_ i: Int, @ViewBuilder _ label: () -> V) -> some View {
        Button {
            guard i != sel else { return }
            Haptics.tap()
            withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) { sel = i }
            guard i > 0 else { return }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) {
                router.go(i == 1 ? .rooms : .views)
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.7) { withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) { sel = 0 } }
            }
        } label: {
            label()
                .foregroundStyle(i == 0 ? Color.primary : Color.accentColor)
                .padding(.horizontal, 12).padding(.vertical, 8)
                .background {
                    if sel == i {
                        Color.clear.glassEffect(Glass.regular.interactive(), in: Capsule()).matchedGeometryEffect(id: "pill", in: ns)
                    }
                }
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}


/// Fresh install with (almost) no chats: offer to get company data back from the owner or an admin.
struct NewPhoneRestoreBanner: View {
    let chatCount: Int
    @AppStorage("restore.banner.done") private var done = false
    @State private var open = false

    var body: some View {
        if !done && chatCount <= 3 {
            VStack(alignment: .leading, spacing: 8) {
                Label("New on this phone?", systemImage: "arrow.triangle.2.circlepath").font(.headline)
                Text(Web.recovering ? "Your team's phones are sending your data back. It keeps arriving for up to two days." : "Get your chats, tasks and company data back from your team's phones (Deven's Web Network).")
                    .font(.footnote).foregroundStyle(.secondary)
                HStack {
                    Button(Web.recovering ? "See progress" : "Get my data back") { open = true }.buttonStyle(.glassProminent)
                    Button("Not needed") { done = true }.buttonStyle(.glass)
                }
                .controlSize(.small)
            }
            .padding(.vertical, 6)
            .sheet(isPresented: $open, onDismiss: { done = true }) { NavigationStack { WebNetworkView() } }
        }
    }
}


/// 19 Dec 2026: when iOS notifications are off for iTeam, say so at the top of Chats (nothing arrives otherwise).
struct NotificationsOffCard: View {
    @State private var off = false
    @Environment(\.scenePhase) private var phase
    var body: some View {
        Group {
            if off {
                VStack(alignment: .leading, spacing: 8) {
                    Label("Notifications are off for iTeam", systemImage: "bell.slash.fill").font(.subheadline.bold()).foregroundStyle(.red)
                    Text("You won't hear about new messages, tasks or approvals. Turn them on: iPhone Settings → iTeam → Notifications → Allow.").font(.caption).foregroundStyle(.secondary)
                    Button("Turn on notifications") {
                        if let u = URL(string: UIApplication.openNotificationSettingsURLString) { UIApplication.shared.open(u) }
                    }.buttonStyle(.borderedProminent)
                }
                .listRowSeparator(.hidden)
            }
        }
        .task(id: phase) {
            let s = await UNUserNotificationCenter.current().notificationSettings()
            off = s.authorizationStatus == .denied
        }
    }
}
