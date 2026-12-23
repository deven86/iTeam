import Foundation
import SwiftData
import CoreData
import CloudKit
import CryptoKit
import Network
import UIKit

/// Moves encrypted events between this device and CloudKit.
///
/// 1. Every action is saved locally first (the UI never waits for the network).
/// 2. It becomes an `OutboxItem` and is uploaded as one encrypted envelope per recipient
///    (plus one to myself, so my iPad gets it too).
/// 3. Recipients fetch envelopes addressed to them, decrypt, and apply the event.
/// Nothing in the outbox is ever discarded silently.
@MainActor
final class SyncEngine: ObservableObject {
    nonisolated(unsafe) static var storeUnavailable = false

    static let shared = SyncEngine()

    enum Status: Equatable {
        case idle, syncing, offline, noAccount
        case failed(String)

        var label: String {
            switch self {
            case .idle: "Synced"
            case .syncing: "Syncing…"
            case .offline: "Offline — changes are saved on this device"
            case .noAccount: "Sign in to iCloud to sync"
            case .failed(let m): "Sync failed — \(m)"
            }
        }
    }

    enum SyncError: LocalizedError {
        case noKey, notSetUp, unknownUser
        var errorDescription: String? {
            switch self {
            case .noKey: "The encryption key for this chat isn't on this device yet"
            case .notSetUp: "Finish setting up iTeam first"
            case .unknownUser: "That person isn't on iTeam (no profile found)"
            }
        }
    }

    @Published var status: Status = .idle
    /// Set when a professional module is read-only after the free year (shows the subscribe alert).
    @Published var lockedModule: ModuleInfo?
    @Published var lastSync: Date? = UserDefaults.standard.object(forKey: "sync.lastSuccess") as? Date
    @Published var pendingUploads = 0
    /// Why background message notifications aren't set up (nil = working).
    @Published var pushProblem: String?
    @Published var failedUploads = 0
    @Published private(set) var isOnline = true
    @Published var me: String = UserDefaults.standard.string(forKey: "me.id") ?? ""
    @Published var myName: String = UserDefaults.standard.string(forKey: "me.name") ?? ""
    @Published var myAvatar: Data? = UserDefaults.standard.data(forKey: "me.avatar")
    /// The chat open on screen (no unread count, no banner for it).
    @Published var openConversation: String? {
        didSet { AppGroup.defaults.set(openConversation, forKey: AppGroup.openConversationKey) }
    }

    private(set) var context: ModelContext!
    let cloud = CloudService.shared
    private let monitor = NWPathMonitor()
    private var running = false
    private var again = false
    private var pendingReceipts: [String: (delivered: Date?, read: Date?)] = [:]
    private var timer: Timer?
    private var subscriptionsChecked = false
    private var profileChecked = false

    /// Envelopes and files are deleted from iCloud after this many days.
    static let retentionDays = 45

    var isSetUp: Bool { !me.isEmpty && E2E.identity != nil && !myName.isEmpty }
    var myPublicKey: String { E2E.identity.map(E2E.publicKeyString) ?? "" }

    private init() {}

    func attach(_ container: ModelContainer) {
        context = container.mainContext
        clearReadCache()
        watchSaves()
        monitor.pathUpdateHandler = { [weak self] path in
            let online = path.status == .satisfied
            Task { @MainActor in
                guard let self else { return }
                let wasOffline = !self.isOnline
                self.isOnline = online
                if !online { self.status = .offline }
                if online && wasOffline { await self.sync() }
            }
        }
        monitor.start(queue: DispatchQueue(label: "iteam.network"))
        refreshCounts()
    }

    /// Fetch every 20 s while the app is open, so chats feel live even if a push is late.
    func setForeground(_ active: Bool) {
        timer?.invalidate()
        timer = nil
        liveLine?.cancel(); liveLine = nil
        guard active else { return }
        // 19 Dec 2026: with the live line reading our server, the full round (iCloud for people not on the server yet,
        // retries, receipts, bulk catch-up) runs every 60 s instead of 20 — it no longer holds up anything live.
        timer = Timer.scheduledTimer(withTimeInterval: RelayClient.shared.isOn ? 60 : 20, repeats: true) { _ in
            Task { @MainActor in await SyncEngine.shared.sync() }
        }
        // Live line to the server (15 Dec 2026): a held-open request that answers the moment a message arrives,
        // so it shows in about a second instead of waiting for the 20-second check or a late push.
        liveLine = Task { @MainActor [weak self] in
            var lastSeq: Int64 = -1, stuck = 0
            while !Task.isCancelled {
                guard let self, self.isSetUp, RelayClient.shared.isOn else { try? await Task.sleep(for: .seconds(15)); continue }
                do {
                    let got = try await RelayClient.shared.waitForNew(seconds: 50)
                    if Task.isCancelled { break }
                    guard got else { continue }
                    // The same message announced again and again means the sync could not fetch it: slow down.
                    let at = RelayClient.shared.cursor
                    if at == lastSeq { stuck += 1; if stuck >= 3 { try? await Task.sleep(for: .seconds(10)); stuck = 0 } } else { stuck = 0; lastSeq = at }
                    await self.quickReceive()
                    // quickReceive has fetched it, so the next wait starts after it. (This pause was 300 ms: in a
                    // quick exchange every message after the first waited that long before the line listened again.)
                    try? await Task.sleep(for: .milliseconds(50))
                } catch {
                    if Task.isCancelled { break }
                    try? await Task.sleep(for: .seconds(6))
                }
            }
        }
    }
    private var liveLine: Task<Void, Never>?
    private var autoJoinTried = false

    func saveIdentity(id: String, name: String, avatar: Data?) {
        me = id
        myName = name
        myAvatar = avatar
        UserDefaults.standard.set(id, forKey: "me.id")
        UserDefaults.standard.set(name, forKey: "me.name")
        UserDefaults.standard.set(avatar, forKey: "me.avatar")
    }

    // MARK: - Sync loop

    func sync() async {
        guard isSetUp, context != nil, !ScreenshotMode.on else { return }
        if running { again = true; return }
        // Temporary store this launch: don't download (messages would be acknowledged and lost).
        guard !Self.storeUnavailable else { return }
        running = true
        CrashReporter.shared.crumb("sync start")
        defer { running = false; CrashReporter.shared.crumb("sync end"); WatchBridge.shared.pushSoon(); webAskEveryone(); webDailyCheck() }
        prunePunchPhotos()
        repeat {
            again = false
            if status != .syncing { status = .syncing }
            do {
                if !profileChecked {
                    // Make sure my public profile exists in this iCloud environment (e.g. after switching environments).
                    let remote = try await cloud.fetchProfile(me)
                    if remote == nil || remote?.publicKey != myPublicKey || remote?.name != myName {
                        try await cloud.saveProfile(userID: me, name: myName, publicKey: myPublicKey, avatar: MyDetails.photoContactsOnly ? nil : myAvatar)
                    }
                    profileChecked = true
                    webFirstRun(profileExisted: remote != nil)
                }
                // Contacts' names and photos, refreshed from their iCloud profiles twice a day.
                let lastPics = UserDefaults.standard.double(forKey: "contacts.refreshedAt")
                if Date.now.timeIntervalSince1970 - lastPics > 12 * 3600, let ctx = context {
                    UserDefaults.standard.set(Date.now.timeIntervalSince1970, forKey: "contacts.refreshedAt")
                    let saved = (try? ctx.fetch(FetchDescriptor<Contact>(predicate: #Predicate { $0.saved || $0.isRequest }))) ?? []
                    for c in saved.prefix(100) where !c.userID.hasPrefix("demo_") { await refreshProfile(c) }
                }
                await repairNamelessChats()
                if !UserDefaults.standard.bool(forKey: "photoShare.v1") {
                    UserDefaults.standard.set(true, forKey: "photoShare.v1")
                    await updatePhotoSharing()
                }
                if !subscriptionsChecked {
                    // Push setup must never block syncing: messages still flow without it.
                    do {
                        try await cloud.ensureSubscriptions(for: me)
                        subscriptionsChecked = true
                        pushProblem = nil
                    } catch {
                        pushProblem = error.cloudMessage
                    }
                }
                // 19 Dec 2026: every iPhone on our server, by itself (no "Turn on" tap): messages from PCs, Android and
                // other iPhones then arrive at once. Tried once per launch; it never holds up syncing.
                if !RelayClient.shared.isOn && !autoJoinTried {
                    autoJoinTried = true
                    let who = me
                    Task { @MainActor in
                        do { try await RelayClient.shared.join(me: who, silent: true); CrashReporter.shared.crumb("server: joined by itself") }
                        catch { CrashReporter.shared.crumb("server: auto-join failed: \(error.localizedDescription)") }
                    }
                }
                tidyOutbox()
                removeRepeatedLines()
                // New messages first, so a big upload (a video) never holds back what others sent me.
                try await receive()
                // Bulk data (repairs, replays, history) a little at a time, never ahead of live items (19 Dec 2026).
                if RelayClient.shared.lanesOn {
                    for _ in 0..<2 { try? await receive(bulk: true); if !RelayClient.shared.bulkWaiting { break } }
                }
                bResendRecentOnce()
                reqRepairStock()
                try await flush()
                try await receive()
                try await sendReceipts()
                settleGroupTasks()
                await cleanupIfDue()
                MagicMoments.tick(self)
                await touchLastSeen()
                let plus = Store.shared.hasPlus
                if UserDefaults.standard.object(forKey: "plus.published") as? Bool != plus {
                    await cloud.setPlus(userID: me, plus)
                    UserDefaults.standard.set(plus, forKey: "plus.published")
                }
                if status != .idle { status = .idle }
                // Minute precision is enough for "last synced"; changing it every 20 s redrew the whole app.
                if lastSync.map({ Date.now.timeIntervalSince($0) > 60 }) ?? true { lastSync = .now }
                UserDefaults.standard.set(lastSync, forKey: "sync.lastSuccess")
            } catch {
                if let ck = error as? CKError, ck.code == .notAuthenticated {
                    status = .noAccount
                } else if !isOnline || (error as? CKError)?.code == .networkUnavailable {
                    status = .offline
                } else {
                    status = .failed(error.cloudMessage)
                }
            }
        } while again
        save()
        refreshCounts()
        Reminders.shared.reschedule(context: context, me: me)
        // Business Autopilot answers new client questions while iTeam is open.
        if timer != nil && Autopilot.shared.on { Task { await Autopilot.shared.run(self) } }
    }

    /// A direct chat always shows the person's current name (never the "Chat" placeholder).
    func fixDirectTitle(_ c: Contact) {
        guard !c.name.isEmpty, let conv = conversation(Self.directID(me, c.userID)) else { return }
        if conv.title != c.name { conv.title = c.name }
        var ms = conv.members
        if let i = ms.firstIndex(where: { $0.id == c.userID }), ms[i].name != c.name { ms[i].name = c.name; conv.members = ms }
    }

    /// Chats still named "Chat" (the sender's name wasn't known yet): fetch the profile and fix them.
    func repairNamelessChats() async {
        guard let ctx = context else { return }
        let convs = (try? ctx.fetch(FetchDescriptor<Conversation>(predicate: #Predicate { $0.kind == "direct" }))) ?? []
        for conv in convs where conv.title == "Chat" || conv.title.isEmpty {
            guard let peer = Self.peer(inDirect: conv.id, me: me), peer != me else { continue }
            if let c = try? await ensureContact(peer, asRequest: true) { await refreshProfile(c) }
        }
        save()
    }

    func refreshCounts() {
        guard let context else { return }
        let items = (try? context.fetch(FetchDescriptor<OutboxItem>())) ?? []
        // Only announce real changes: every announcement redraws every screen watching the engine.
        let n = items.count, f = items.filter { $0.attempts >= 5 }.count
        if pendingUploads != n { pendingUploads = n }
        if failedUploads != f { failedUploads = f }
    }

    func save() { try? context?.save(); clearReadCache() }

    // MARK: - Lookup cache
    //
    // Screens ask "who is this person / which company / which chat" by id many times on every redraw. Asking the
    // database each time is slow — and on some screens (HR → a person's file, My portfolio → My file) every question
    // made the screen redraw, which asked again: the screen froze for good. Answers are now kept until the next save.

    /// Off with the launch argument -noReadCache (simulator check runs compare with and without).
    static let readCacheOn = !CommandLine.arguments.contains("-noReadCache")
    private var contactCache: [String: Contact] = [:]
    private var conversationCache: [String: Conversation] = [:]
    private var messageCache: [String: Message] = [:]
    private var taskCache: [String: TaskItem] = [:]
    var attRecordCache: [String: AttRecord] = [:]
    var attListCache: [String: [AttRecord]] = [:]
    var companiesCache: [(id: String, name: String)]?

    /// Forget every kept answer (after a save, an insert or a delete).
    // MARK: Side store for piles (trial, 23 Dec 2026 — used only by the simulator check so far)
    // A pile applied in the screen's own store makes every list on screen look everything up again after each small
    // step. Applied in a second store, the screen hears of it once, when that store is saved.
    private var sideContext: ModelContext?
    func sideBegin() {
        guard let c = context?.container else { return }
        let s = ModelContext(c); s.autosaveEnabled = false; sideContext = s
    }
    /// Runs one short stretch of work against the side store. Never spans a pause: the screen's own code must
    /// always find the screen's store.
    func side<T>(_ work: () -> T) -> T {
        guard let s = sideContext, let main = context else { return work() }
        clearReadCache(); context = s
        defer { context = main; clearReadCache() }
        return work()
    }
    /// Screens that refresh on a signal looked at the screen's store before the side store was saved: signal again.
    func sideSave() { try? sideContext?.save(); clearReadCache(); AttChanges.shared.bump(); objectWillChange.send() }
    func sideEnd() { sideSave(); sideContext = nil }

    func clearReadCache() {
        if !contactCache.isEmpty { contactCache.removeAll(keepingCapacity: true) }
        if !conversationCache.isEmpty { conversationCache.removeAll(keepingCapacity: true) }
        if !messageCache.isEmpty { messageCache.removeAll(keepingCapacity: true) }
        if !taskCache.isEmpty { taskCache.removeAll(keepingCapacity: true) }
        if !attRecordCache.isEmpty { attRecordCache.removeAll(keepingCapacity: true) }
        if !attListCache.isEmpty { attListCache.removeAll(keepingCapacity: true) }
        companiesCache = nil
    }
    private func watchSaves() {
        // Any save of the database (also the automatic ones) can add or remove records.
        for name in [ModelContext.didSave, Notification.Name.NSManagedObjectContextDidSave] {
            NotificationCenter.default.addObserver(forName: name, object: nil, queue: nil) { [weak self] _ in
                if Thread.isMainThread { MainActor.assumeIsolated { self?.clearReadCache() } }
                else { Task { @MainActor in self?.clearReadCache() } }
            }
        }
    }

    // MARK: - Sending

    /// Saves an event locally, applies it, and queues it for upload.
    @discardableResult
    func send(_ body: Event.Body, convID: String, recipients: [String], keyVersion: Int, loud: Bool,
              hint: NotificationHint? = nil, uploads: [String: String] = [:], echo: Bool = true) -> Event {
        let event = Event(id: UUID().uuidString, conv: convID, from: me, at: .now, body: body)
        _ = EventApplier(engine: self).apply(event, local: true)
        var to = recipients.filter { $0 != me }
        // Echo to my other devices. 23 Dec 2026: not for the self-check's catch-up copies (`echo: false`) — every
        // record an iPad sent to another admin was also sent to the same person's iPhone and PC, which already had
        // it: hundreds of large items waiting for a phone that needed none of them.
        if echo || recipients.contains(me) { to.append(me) }
        let item = OutboxItem(id: event.id, convID: convID, recipients: to, payload: Packed.encode(event),
                              kind: "event", keyVersion: keyVersion, loud: loud, hint: hint)
        item.uploads = uploads
        context.insert(item)
        save()
        refreshCounts()
        // Fast path: upload this right away (in parallel), without waiting for the full sync round (inbox, profiles…).
        Task { await quickFlush(); await sync() }
        return event
    }

    /// Outbox items being uploaded right now (so the normal flush never sends one twice).
    private var inFlight = Set<String>()

    /// Sends what's waiting in the outbox immediately, up to 4 at a time.
    func quickFlush() async {
        guard isSetUp, context != nil, !ScreenshotMode.on else { return }
        // Only never-tried items: fetching every stuck item (with its payload) on each send froze the screen.
        var fd = FetchDescriptor<OutboxItem>(predicate: #Predicate { $0.attempts == 0 }, sortBy: [SortDescriptor(\.createdAt)])
        fd.fetchLimit = 40
        let items = ((try? context.fetch(fd)) ?? []).filter { !inFlight.contains($0.id) }
        guard !items.isEmpty else { return }
        for batch in stride(from: 0, to: items.count, by: 4).map({ Array(items[$0..<min($0 + 4, items.count)]) }) {
            await withTaskGroup(of: Void.self) { group in
                for item in batch {
                    let id = item.id
                    inFlight.insert(id)
                    group.addTask { @MainActor in
                        defer { self.inFlight.remove(id) }
                        guard let live = try? self.context.fetch(FetchDescriptor<OutboxItem>(predicate: #Predicate { $0.id == id })).first else { return }
                        do {
                            try await self.upload(live)
                            self.markSent(live)
                            self.context.delete(live)
                        } catch {
                            live.attempts += 1
                            live.lastError = error.cloudMessage
                        }
                    }
                }
            }
            save()
        }
        refreshCounts()
    }

    /// Sends an event to everyone in a conversation.
    @discardableResult
    func send(_ body: Event.Body, in conv: Conversation, loud: Bool, preview: String? = nil, uploads: [String: String] = [:], also: [String] = []) -> Event {
        // Free year over and not subscribed: keep the data readable, but don't create or change professional records.
        // Personal use (Notes to self) is never locked.
        if conv.id != selfConversationID, !conv.isDemo, let locked = paidLock(body) {
            lockedModule = locked
            return Event(id: UUID().uuidString, conv: conv.id, from: me, at: .now, body: body)
        }
        if loud { Haptics.big() }
        if conv.isDemo { return DemoChats.localSend(body, in: conv, engine: self) }
        let route = NotifyRoute.of(body)
        let hint = preview.map { NotificationHint(n: myName, t: conv.isGroup ? conv.title : nil, b: String($0.prefix(160)), k: route.0, l: route.1) }
        // `also`: people the record itself names (a store's team, its admins, its owner). This phone's member list of
        // the chat can be out of date; the record's own list must not be able to leave anyone out.
        var to = conv.members.map(\.id)
        for u in also where !u.isEmpty && !to.contains(u) { to.append(u) }
        return send(body, convID: conv.id, recipients: to, keyVersion: conv.keyVersion,
                    loud: loud, hint: hint, uploads: uploads)
    }

    /// Personal data (tasks without a chat): only echoed to my own devices.
    @discardableResult
    func sendPersonal(_ body: Event.Body) -> Event {
        send(body, convID: selfConversationID, recipients: [], keyVersion: 0, loud: false)
    }

    var selfConversationID: String { "s_" + me }

    /// Queues a group key for the given members (and my other devices).
    func shareKey(_ key: SymmetricKey, conv: String, version: Int, with members: [String]) {
        var to = members.filter { $0 != me }
        to.append(me)
        let item = OutboxItem(id: UUID().uuidString, convID: conv, recipients: to, payload: E2E.keyData(key),
                              kind: "key", keyVersion: version, loud: false, hint: nil)
        context.insert(item)
    }

    /// The reason most of the unsent changes give, for the sync row ("61 couldn't be sent: …").
    var unsentReason: String? {
        let items = (try? context.fetch(FetchDescriptor<OutboxItem>())) ?? []
        var n: [String: Int] = [:]
        for i in items { if let e = i.lastError, !e.isEmpty { n[e, default: 0] += 1 } }
        return n.max { $0.value < $1.value }?.key
    }

    /// The last few incoming changes this phone could not use, for the sync row and the report.
    nonisolated(unsafe) static var dropped: [String] = UserDefaults.standard.stringArray(forKey: "sync.dropped") ?? []
    nonisolated(unsafe) private static var droppedThisSession = Set<String>()
    static func noteDropped(_ why: String, conv: String, from: String) {
        let line = "\(why): \(from) in \(conv)"
        // 21 Dec 2026: 116 messages that cannot be opened gave two alternating lines, so "same as the last one" never
        // matched: every one of them wrote to the saved settings twice and left a step, and each write redrew the chat
        // list (it watches saved settings). 45 to 67 redraws a second froze the screen and iOS closed the app.
        // One line per reason, person and chat in a session is enough.
        if !droppedThisSession.insert(line).inserted { return }
        if dropped.contains(line) { return }
        dropped = Array((dropped + [line]).suffix(8))
        UserDefaults.standard.set(dropped, forKey: "sync.dropped")
        CrashReporter.shared.crumb("incoming not used — " + line)
    }

    /// Messages that arrived but cannot be opened yet (their chat key has not reached this phone), and the chats they belong to.
    var waitingToOpen: (count: Int, chats: String) {
        let items = (try? context.fetch(FetchDescriptor<PendingEnvelope>())) ?? []
        var n: [String: Int] = [:]
        for p in items { n[p.conv, default: 0] += 1 }
        var parts: [String] = []
        for (id, k) in n.sorted(by: { $0.value > $1.value }).prefix(3) {
            let title: String = conversation(id)?.title ?? "unknown chat"
            parts.append(title + " " + String(k))
        }
        return (items.count, parts.joined(separator: ", "))
    }

    func retryFailed() {
        let items = (try? context.fetch(FetchDescriptor<OutboxItem>())) ?? []
        for i in items { i.attempts = 0 }
        save()
        Task { await sync() }
    }

    private func flush() async throws {
        let items = try context.fetch(FetchDescriptor<OutboxItem>(sortBy: [SortDescriptor(\.createdAt)]))
        // 14 Dec 2026 (his iPhone: "Syncing…" for 2 hours, 151 waiting, 61 failed, and new Stock requirements never
        // arrived): a long queue where every upload waits for its time-out held the whole round for hours, and new
        // messages are only fetched at the start and end of a round. Now uploading stops after 25 seconds and the
        // round starts again, so incoming messages are fetched about twice a minute however long the queue is.
        let started = Date.now
        // 22 Dec 2026 (his iPhone and iPad: "Syncing…" for 40 minutes and his own "Hi" would not go): the daily
        // self-check had queued about 1,500 attendance and finance records for other admins ("web: healed 313…"),
        // and the queue went out oldest first, 25 seconds at a time, so a chat message waited behind all of it.
        // Small things (messages, keys, receipts) now go first, in their own order; the big batches follow.
        func small(_ i: OutboxItem) -> Bool { i.kind != "event" || i.payload.count <= 32_000 }
        let ordered = items.filter(small) + items.filter { !small($0) }
        for item in ordered where item.attempts < 5 && !inFlight.contains(item.id) {
            if Date.now.timeIntervalSince(started) > 25 { again = true; break }
            // A chat whose key never arrived (deleted/unknown chat): drop it after a day so it can't sit in the queue forever.
            if item.lastError == SyncError.noKey.errorDescription, item.createdAt < .now.addingTimeInterval(-86400), conversation(item.convID) == nil {
                context.delete(item); save(); continue
            }
            // Bigger than iCloud's 1 MB record limit: it can never be sent, and it used to sit in the queue forever
            // ("waiting / unsent" that never cleared). Mark its message failed and remove it.
            if item.payload.count > 980_000 {
                CrashReporter.shared.crumb("outbox: dropped oversized \(item.kind) \(item.payload.count / 1024) KB")
                markFailed(item); context.delete(item); save(); continue
            }
            inFlight.insert(item.id)
            defer { inFlight.remove(item.id) }
            do {
                try await upload(item)
                markSent(item)
                context.delete(item)
                save()
            } catch {
                item.attempts += 1
                item.lastError = error.cloudMessage
                save()
                if error.isTransientCloudError { throw error }
                if item.attempts >= 5 { markFailed(item) }
            }
        }
    }

    private func upload(_ item: OutboxItem) async throws {
        var records: [CKRecord] = []
        for (blobID, file) in item.uploads {
            let url = Attachments.outgoingURL(file)
            if FileManager.default.fileExists(atPath: url.path) {
                records.append(cloud.makeBlob(id: blobID, fileURL: url))
            }
        }
        if item.kind == "event" {
            guard let key = try await key(for: item.convID, version: item.keyVersion, sender: me) else { throw SyncError.noKey }
            let body = try E2E.sealVersioned(item.payload, key: key, version: item.keyVersion)
            var hint: String?
            if item.loud, let h = item.hintData {
                hint = try E2E.sealVersioned(h, key: key, version: item.keyVersion).base64EncodedString()
            }
            for r in item.recipients {
                let toMe = r == me
                records.append(cloud.makeEnvelope(to: r, from: me, conv: item.convID, kind: 0,
                                                  loud: item.loud && !toMe, body: body, hint: toMe ? nil : hint))
            }
        } else {
            let share = KeyShare(conv: item.convID, version: item.keyVersion, key: item.payload)
            let plain = Packed.encode(share)
            for r in item.recipients {
                let pub: String
                if r == me { pub = myPublicKey } else { pub = try await ensureContact(r, asRequest: false).publicKey }
                let pk = try E2E.pairwiseKey(theirPublicKey: pub, context: "key:" + item.convID)
                let body = try E2E.sealVersioned(plain, key: pk, version: 0)
                records.append(cloud.makeEnvelope(to: r, from: me, conv: item.convID, kind: 1, loud: false, body: body, hint: nil))
            }
        }
        // 19 Dec 2026: the file goes up once to our server, then the message with its small preview (see CloudService.save).
        let failed = try await cloud.save(records)
        if let e = failed.values.first { throw e }
        for r in records where r.recordType != "Blob" { context.insert(SentRecord(recordName: r.recordID.recordName)) }
        for (_, file) in item.uploads { try? FileManager.default.removeItem(at: Attachments.outgoingURL(file)) }
    }

    private func messageID(of item: OutboxItem) -> String? {
        guard item.kind == "event", let ev = Packed.decode(Event.self, item.payload) else { return nil }
        if case .message(let p) = ev.body { return p.id }
        if case .approval(let p) = ev.body { return p.messageID }
        if case .poll(let p) = ev.body { return p.messageID }
        return nil
    }

    private func markSent(_ item: OutboxItem) {
        guard let id = messageID(of: item), let m = message(id) else { return }
        m.status = .sent
    }

    private func markFailed(_ item: OutboxItem) {
        guard let id = messageID(of: item), let m = message(id) else { return }
        m.status = .failed
    }

    // MARK: - Receiving

    private var lastFetch: Date {
        get { UserDefaults.standard.object(forKey: "sync.lastFetch") as? Date ?? Date(timeIntervalSinceNow: -Double(Self.retentionDays) * 86400) }
        set { UserDefaults.standard.set(newValue, forKey: "sync.lastFetch") }
    }

    private var processed: [String] {
        get { UserDefaults.standard.stringArray(forKey: "sync.processed") ?? [] }
        set { UserDefaults.standard.set(Array(newValue.suffix(3000)), forKey: "sync.processed") }
    }

    /// Once per launch, when the queue is unusually long: the same attendance relay waiting to go out more than once
    /// (made again every time a pile of changes was started over, see `receive`). One copy is kept.
    private var outboxTidied = false
    private func tidyOutbox() {
        guard !outboxTidied else { return }
        outboxTidied = true
        var fd = FetchDescriptor<OutboxItem>(predicate: #Predicate { $0.kind == "event" }, sortBy: [SortDescriptor(\.createdAt)])
        fd.fetchLimit = 3000
        guard let items = try? context.fetch(fd), items.count > 20 else { return }
        let enc = JSONEncoder(); enc.outputFormatting = .sortedKeys
        var kept = Set<Data>()
        var removed = 0
        for item in items where !inFlight.contains(item.id) {
            guard let ev = Packed.decode(Event.self, item.payload), case .attendance(let p) = ev.body, let body = try? enc.encode(p) else { continue }
            var key = Data(item.convID.utf8); key.append(0); key.append(body)
            if !kept.insert(key).inserted { context.delete(item); removed += 1 }
        }
        guard removed > 0 else { return }
        save(); refreshCounts()
        CrashReporter.shared.crumb("outbox: \(removed) repeated attendance relays removed")
    }

    /// Once: chat lines written twice or more by the same started-over pile (same chat, same words, same moment).
    private func removeRepeatedLines() {
        let key = "fix.repeatedLines.1"
        guard !UserDefaults.standard.bool(forKey: key) else { return }
        UserDefaults.standard.set(true, forKey: key)
        let since = Date.now.addingTimeInterval(-3 * 86400)
        guard let lines = try? context.fetch(FetchDescriptor<Message>(predicate: #Predicate { $0.isSystem && $0.createdAt > since })), lines.count > 50 else { return }
        var kept = Set<String>()
        var removed = 0
        for m in lines {
            if !kept.insert("\(m.convID)|\(m.createdAt.timeIntervalSinceReferenceDate)|\(m.text)").inserted { context.delete(m); removed += 1 }
        }
        guard removed > 0 else { return }
        save(); refreshCounts()
        CrashReporter.shared.crumb("removed \(removed) repeated chat lines")
    }

    /// 19 Dec 2026: the live line used to wake a full sync (iCloud checks first), so a message from a PC or Android
    /// took about 5 seconds to show. Now it reads only the server's new messages and shows them at once; the full
    /// sync still runs every 20 seconds.
    ///
    /// 19 Dec 2026: it no longer waits for a running full sync (iCloud queries and uploads could hold a new message back
    /// for many seconds). It reads only the server's live lane, which the full sync leaves to it while it runs.
    func quickReceive() async {
        guard isSetUp, context != nil, !ScreenshotMode.on, !Self.storeUnavailable else { return }
        if relayBusy { relayAgain = true; return }
        relayBusy = true
        repeat {
            relayAgain = false
            do { try await receive(relayOnly: true) } catch { CrashReporter.shared.crumb("quick receive: \(error.localizedDescription)") }
        } while relayAgain
        relayBusy = false
    }
    private var relayBusy = false, relayAgain = false

    /// `relayOnly`: the server's live lane. `bulk`: the server's bulk lane (repairs, replays, history), a little at a
    /// time. Otherwise iCloud, plus the live lane when no live line is reading it.
    private func receive(relayOnly: Bool = false, bulk: Bool = false) async throws {
        let relayToo = !relayOnly && !bulk && !(liveLine != nil && RelayClient.shared.isOn)
        let incoming: [CloudService.Incoming]
        if bulk { incoming = try await RelayClient.shared.inbox(me: me, lane: "bulk") }
        else if relayOnly { incoming = try await RelayClient.shared.inbox(me: me) }
        else { incoming = try await cloud.inbox(for: me, since: lastFetch.addingTimeInterval(-10), relay: relayToo) }
        // The server is told "collected" only for what has been handled and saved below (see RelayClient.inbox), and
        // only by the call that read it: the live line commits its own place.
        let relayMark: Int64? = bulk ? RelayClient.shared.bulkMark : (relayOnly || relayToo) ? RelayClient.shared.inboxMark : nil
        var seen = Set(processed)
        var newlySeen: [String] = []
        // Key shares first, so messages in the same batch can be read.
        let ordered = incoming.filter { $0.kind == 1 } + incoming.filter { $0.kind != 1 }
        let chatsBefore = (try? context.fetchCount(FetchDescriptor<Conversation>())) ?? 0
        defer { if ((try? context.fetchCount(FetchDescriptor<Conversation>())) ?? 0) != chatsBefore { pendingMayUnlock = true } }
        // 10 Dec 2026 (his reports: frozen 19–29 s, closed by iOS, 9 times in a day): a pile of several hundred changes
        // was worked through in one go on the screen thread, and the list of finished ones was only written down at
        // the very end. iOS closed the app before that, so the next launch began the same pile again, and made the
        // same relays again each time. Now the screen gets a breath after every short stretch of work, and what is
        // done is written down every second: a pile of any size is finished bit by bit, also across launches.
        var slice = Date.now, checkpoint = Date.now
        for inc in ordered where !seen.contains(inc.recordName) {
            await handle(inc)
            seen.insert(inc.recordName)
            newlySeen.append(inc.recordName)
            let now = Date.now
            if now.timeIntervalSince(checkpoint) > 1 {
                processed = processed + newlySeen; newlySeen.removeAll(); save(); checkpoint = .now
            }
            // 20 Dec 2026: 12 ms of work, then 4 ms for the screen (it was 80 ms and 25 ms). The share of time spent
            // working is the same, so a catch-up takes as long as before — but the screen gets its turn inside every
            // frame instead of missing five in a row, which showed as stutter while messages were coming in.
            if now.timeIntervalSince(slice) > 0.012 { try? await Task.sleep(for: .milliseconds(4)); slice = .now }
        }
        if !newlySeen.isEmpty { processed = processed + newlySeen }
        // "Fetch iCloud from here next time" follows iCloud's own envelopes only. A message from the server carries the
        // server's time, which runs right up to this second: moving the mark to it skipped iCloud envelopes that
        // iCloud lists a little late (16 Dec 2026).
        if !relayOnly && !bulk, let newest = CloudService.newestFromCloud, newest > lastFetch { lastFetch = newest }
        await retryPending()
        save()
        if let relayMark { if bulk { RelayClient.shared.commitBulk(upTo: relayMark) } else { RelayClient.shared.commitInbox(upTo: relayMark) } }
    }

    private func handle(_ inc: CloudService.Incoming) async {
        // CloudKit tells us who really created the record; a forged "from" is dropped.
        guard !inc.creator.isEmpty, inc.creator == inc.from else { return }
        if inc.from != me, let c = contact(inc.from), c.blocked { return }
        let ok = await process(conv: inc.conv, from: inc.from, kind: inc.kind, body: inc.body)
        if !ok { park(inc) }
    }

    /// Returns false when the envelope can't be used yet (missing key or conversation).
    private func process(conv: String, from: String, kind: Int, body: Data) async -> Bool {
        guard let parts = E2E.splitVersioned(body) else { return true }
        if kind == 1 {
            do {
                let pub: String
                if from == me { pub = myPublicKey } else { pub = try await ensureContact(from, asRequest: false).publicKey }
                let pk = try E2E.pairwiseKey(theirPublicKey: pub, context: "key:" + conv)
                let share = try JSONDecoder().decode(KeyShare.self, from: E2E.open(parts.1, key: pk))
                guard share.conv == conv else { return true }
                E2E.storeConversationKey(SymmetricKey(data: share.key), conv: conv, version: share.version)
                pendingMayUnlock = true; keyArrived = true
                if let c = conversation(conv), share.version > c.keyVersion { c.keyVersion = share.version }
                return true
            } catch {
                return !(error.isTransientCloudError)
            }
        }
        do {
            guard var key = try await key(for: conv, version: parts.0, sender: from) else { return false }
            var opened = try? E2E.open(parts.1, key: key)
            // A direct chat that can't be opened: the other person may have reinstalled (new key). Re-read their key once.
            if opened == nil, conv.hasPrefix("d_"), from != me, await refreshKeyIfChanged(from),
               let k2 = try await self.key(for: conv, version: parts.0, sender: from) {
                key = k2; opened = try? E2E.open(parts.1, key: key)
            }
            guard let plain = opened else {
                Self.noteDropped("wrong key", conv: conversation(conv)?.title ?? conv, from: name(of: from))
                // Tell the sender in the only way an older app understands: a small message of ours that it cannot
                // open either makes it re-read our key and send again what we share.
                if conv.hasPrefix("d_") { webNudge(from, resend: false) }
                return false
            }
            guard var event = try? JSONDecoder().decode(Event.self, from: plain) else {
                // Was dropped without a trace: a change this phone cannot read (sent in a shape it does not know).
                Self.noteDropped("unreadable", conv: conversation(conv)?.title ?? conv, from: name(of: from))
                return true
            }
            event.from = from
            event.conv = conv
            switch EventApplier(engine: self).apply(event, local: false) {
            case .needsConversation: return false
            case .applied, .ignored: break
            }
            if from != me, case .message = event.body {
                var r = pendingReceipts[conv] ?? (delivered: nil, read: nil)
                r.delivered = max(r.delivered ?? .distantPast, event.at)
                if openConversation == conv { r.read = max(r.read ?? .distantPast, event.at) }
                pendingReceipts[conv] = r
            }
            return true
        } catch {
            return false
        }
    }

    /// 23 Dec 2026: a message that could not be opened in 14 days (tried at least 6 times) will not open later either:
    /// the key it was locked with is gone (the sender reinstalled or changed phone). It is removed, and its chat gets
    /// one line saying so, instead of being kept and tried for ever. Returns what is still waiting.
    private func retireUnopenable(_ items: [PendingEnvelope]) -> [PendingEnvelope] {
        let limit = Date.now.addingTimeInterval(-14 * 86_400)
        let old = items.filter { $0.tries >= 6 && $0.receivedAt < limit }
        guard !old.isEmpty else { return items }
        for (convID, list) in Dictionary(grouping: old, by: \.conv) {
            let n = list.filter { $0.kind != 1 }.count
            if n > 0, let c = conversation(convID) {
                EventApplier(engine: self).system(c, "🔒 \(n) older message\(n == 1 ? "" : "s") here could not be opened on this iPhone (the key changed) and \(n == 1 ? "was" : "were") removed after 14 days. Ask the sender to send again if you need \(n == 1 ? "it" : "them").", at: .now)
            }
            for p in list { context.delete(p) }
        }
        save()
        CrashReporter.shared.crumb("retired \(old.count) messages that could not be opened in 14 days")
        let gone = Set(old.map(\.recordName))
        return items.filter { !gone.contains($0.recordName) }
    }

    private func park(_ inc: CloudService.Incoming) {
        let name = inc.recordName
        let existing = (try? context.fetch(FetchDescriptor<PendingEnvelope>(predicate: #Predicate { $0.recordName == name }))) ?? []
        guard existing.isEmpty else { return }
        context.insert(PendingEnvelope(recordName: name, conv: inc.conv, from: inc.from, kind: inc.kind, body: inc.body))
    }

    /// Set when something arrived that could unlock waiting messages (a key, a new chat).
    var pendingMayUnlock = true { didSet { if pendingMayUnlock { keyArrived = true } } }
    // Kept across launches (21 Dec 2026): it used to start at "never", so EVERY launch retried every stuck message.
    private var lastFullRetry = Date(timeIntervalSince1970: UserDefaults.standard.double(forKey: "sync.lastFullRetry"))
    /// Set only when a chat key really arrived in this session: the one thing that can open long-stuck messages.
    var keyArrived = false

    private func retryPending() async {
        // Retrying every waiting message on every sync (every 20 s) froze the screen and got the app killed.
        // Only retry when a key or chat just arrived, or every 10 minutes.
        let due = Date.now.timeIntervalSince(lastFullRetry) > 600
        guard pendingMayUnlock || due else { return }
        pendingMayUnlock = false
        if due { lastFullRetry = .now; UserDefaults.standard.set(Date.now.timeIntervalSince1970, forKey: "sync.lastFullRetry") }
        // Long-stuck messages (6 tries or more) are tried again only when a key arrived, or once a day.
        let stuckDue = keyArrived || Date.now.timeIntervalSince1970 - UserDefaults.standard.double(forKey: "sync.lastStuckRetry") > 86_400
        if stuckDue { keyArrived = false; UserDefaults.standard.set(Date.now.timeIntervalSince1970, forKey: "sync.lastStuckRetry") }
        var items = (try? context.fetch(FetchDescriptor<PendingEnvelope>(sortBy: [SortDescriptor(\.receivedAt)]))) ?? []
        if stuckDue { items = retireUnopenable(items) }
        // 22 Dec 2026: nothing to try this time (every waiting message is long-stuck and no key came): do nothing at all.
        let todo = items.filter { $0.tries < 6 || stuckDue }.count
        guard todo > 0 else { return }
        CrashReporter.shared.crumb("retry \(todo) of \(items.count) waiting")
        // Keys first, then the rest, twice (a key may unlock a group event that creates the conversation).
        // 93 waiting messages opened twice in a row froze the screen for 25 s (8 Dec): stop after ~1.5 s of work
        // and carry on at the next sync; a second pass only when the first opened something (a key may unlock more).
        let started = Date.now
        var n = 0
        var openedAny = 0
        for pass in 0..<2 {
            var opened = 0
            for p in items.sorted(by: { $0.kind > $1.kind }) where !p.isDeleted {
                // Long-stuck ones only on the 10-minute retry.
                if p.tries >= 6 && !stuckDue { continue }
                if await process(conv: p.conv, from: p.from, kind: p.kind, body: p.body) {
                    context.delete(p); opened += 1; openedAny += 1
                } else if pass == 0 {
                    p.tries += 1
                }
                n += 1
                if n % 2 == 0 { await Task.yield() }   // let the screen draw between items
                // Out of time: carry on at the next sync only if this round opened something. 17 Dec 2026: 114 messages
                // that cannot be opened were retried for 1.5 s on EVERY sync (every 20 s) — iPhone hot, "too much CPU",
                // and closed by iOS. Now they wait for the 10-minute retry.
                if Date.now.timeIntervalSince(started) > 1.5 {
                    pendingMayUnlock = openedAny > 0; save()
                    // Many still locked: my other device may hold the keys (at most every 6 hours).
                    if items.count > 20 { mineAsk(every: 6 * 3600) }
                    return
                }
            }
            if opened == 0 { break }
        }
        save()
        if items.count > 20 { mineAsk(every: 6 * 3600) }
    }

    // MARK: - Receipts

    func markRead(_ conv: Conversation) {
        let incoming = messages(in: conv.id).filter { $0.senderID != me && !$0.isSystem }
        conv.unread = 0
        guard let newest = incoming.map(\.createdAt).max() else { return }
        var r = pendingReceipts[conv.id] ?? (delivered: nil, read: nil)
        r.read = max(r.read ?? .distantPast, newest)
        r.delivered = max(r.delivered ?? .distantPast, newest)
        pendingReceipts[conv.id] = r
        save()
        Task { await sync() }
    }

    private func sendReceipts() async throws {
        guard !pendingReceipts.isEmpty else { return }
        let all = pendingReceipts
        pendingReceipts = [:]
        for (convID, r) in all {
            guard let conv = conversation(convID), !conv.left, conv.members.count <= 21 else { continue }
            send(.receipt(delivered: r.delivered, read: MyDetails.readReceipts ? r.read : nil), in: conv, loud: false)
        }
        try await flush()
    }

    // MARK: - Keys

    /// The key for a conversation/version. Direct and self chats derive it from the two identity keys;
    /// group keys arrive as key shares.
    func key(for conv: String, version: Int, sender: String) async throws -> SymmetricKey? {
        if conv.hasPrefix("g_") { return E2E.conversationKey(conv: conv, version: version) }
        let saved = E2E.conversationKey(conv: conv, version: 0)
        let peer: String
        if conv.hasPrefix("s_") {
            peer = me
        } else if let p = Self.peer(inDirect: conv, me: me) {
            peer = p
        } else {
            return saved
        }
        let pub: String
        if peer == me {
            pub = myPublicKey
        } else {
            do { pub = try await ensureContact(peer, asRequest: sender == peer).publicKey }
            catch { if let saved { return saved }; throw error }
        }
        // 14 Dec 2026 ("wrong key" between his iPhone and his own Android accounts): the saved key of a one-to-one
        // chat is only good for the public key it was made from. It used to be kept for ever, so a saved key that
        // outlived a restore or a new set-up locked every message, and nothing ever replaced it.
        let tag = "convpub." + conv
        if let saved, UserDefaults.standard.string(forKey: tag) == pub { return saved }
        let k = try E2E.pairwiseKey(theirPublicKey: pub, context: conv)
        E2E.storeConversationKey(k, conv: conv, version: 0)
        UserDefaults.standard.set(pub, forKey: tag)
        if let saved, peer != me, saved.withUnsafeBytes({ Data($0) }) != k.withUnsafeBytes({ Data($0) }) {
            CrashReporter.shared.crumb("chat key replaced (it did not match the person's current key): \(name(of: peer))")
            webNudge(peer, resend: true)
        }
        return k
    }

    static func directID(_ a: String, _ b: String) -> String { "d_" + [a, b].sorted().joined(separator: "|") }

    static func peer(inDirect conv: String, me: String) -> String? {
        guard conv.hasPrefix("d_") else { return nil }
        let ids = conv.dropFirst(2).split(separator: "|").map(String.init)
        guard ids.count == 2 else { return nil }
        return ids[0] == me ? ids[1] : ids[0]
    }

    // MARK: - Contacts

    /// Returns the contact, fetching their public profile from iCloud if I don't know them yet.
    @discardableResult
    func ensureContact(_ userID: String, asRequest: Bool) async throws -> Contact {
        if let c = contact(userID) {
            if asRequest && !c.saved && !c.isRequest { c.isRequest = true }
            return c
        }
        guard let p = try await cloud.fetchProfile(userID) else { throw SyncError.unknownUser }
        if let c = contact(userID) { return c }
        let c = Contact(userID: userID, name: p.name, publicKey: p.publicKey, avatar: p.avatar, saved: false, isRequest: asRequest)
        context.insert(c)
        if asRequest {
            context.insert(ActivityItem(kind: .contact, text: "\(p.name) sent you a message. Add them to your contacts?", actorID: userID))
        }
        return c
    }

    private var keyChecked: [String: Date] = [:]
    /// After a reinstall a person has a new key. Re-reads it (at most every 10 minutes per person); true when it changed.
    func refreshKeyIfChanged(_ userID: String) async -> Bool {
        if let t = keyChecked[userID], Date.now.timeIntervalSince(t) < 600 { return false }
        keyChecked[userID] = .now
        guard let c = contact(userID) else { return false }
        let before = c.publicKey
        await refreshProfile(c)
        if c.publicKey != before { pendingMayUnlock = true; keyArrived = true; return true }
        return false
    }

    /// Re-reads a contact's public profile (name, photo). Warns if their key changed.
    func refreshProfile(_ c: Contact) async {
        guard let p = try? await cloud.fetchProfile(c.userID) else { return }
        c.name = p.name
        if let pic = p.avatar { c.avatar = pic }
        c.plus = p.plus
        fixDirectTitle(c)
        if p.publicKey != c.publicKey {
            c.publicKey = p.publicKey
            c.verified = false
            E2E.deleteConversationKey(conv: Self.directID(me, c.userID), version: 0)
            context.insert(ActivityItem(kind: .contact, text: "\(c.name)'s security key changed (new device or reinstall). Verify it with them.", actorID: c.userID))
            save()
            // Deven's Web Network: a reinstalled teammate gets everything we share back, without asking.
            webAnswer(to: c.userID)
        }
        save()
    }

    // MARK: - Housekeeping

    private func cleanupIfDue() async {
        let key = "sync.lastCleanup"
        if let last = UserDefaults.standard.object(forKey: key) as? Date, Date.now.timeIntervalSince(last) < 86400 { return }
        let cutoff = Date(timeIntervalSinceNow: -Double(Self.retentionDays) * 86400)
        let old = (try? context.fetch(FetchDescriptor<SentRecord>(predicate: #Predicate { $0.sentAt < cutoff }))) ?? []
        if !old.isEmpty {
            do {
                try await cloud.delete(old.map(\.recordName))
                for r in old { context.delete(r) }
            } catch {
                return
            }
        }
        let pendingCutoff = Date(timeIntervalSinceNow: -30 * 86400)
        for p in (try? context.fetch(FetchDescriptor<PendingEnvelope>(predicate: #Predicate { $0.receivedAt < pendingCutoff }))) ?? [] {
            context.delete(p)
        }
        let activityCutoff = Date(timeIntervalSinceNow: -90 * 86400)
        for a in (try? context.fetch(FetchDescriptor<ActivityItem>(predicate: #Predicate { $0.date < activityCutoff }))) ?? [] {
            context.delete(a)
        }
        UserDefaults.standard.set(Date.now, forKey: key)
        save()
    }

    // MARK: - Lookups

    func contact(_ id: String) -> Contact? {
        if Self.readCacheOn, let hit = contactCache[id], hit.modelContext != nil, !hit.isDeleted { return hit }
        let found = try? context.fetch(FetchDescriptor<Contact>(predicate: #Predicate { $0.userID == id })).first
        if Self.readCacheOn { if contactCache.count > 4000 { contactCache.removeAll() }; contactCache[id] = found }
        return found
    }

    func conversation(_ id: String) -> Conversation? {
        if Self.readCacheOn, let hit = conversationCache[id], hit.modelContext != nil, !hit.isDeleted { return hit }
        let found = try? context.fetch(FetchDescriptor<Conversation>(predicate: #Predicate { $0.id == id })).first
        if Self.readCacheOn { if conversationCache.count > 4000 { conversationCache.removeAll() }; conversationCache[id] = found }
        return found
    }

    func message(_ id: String) -> Message? {
        if Self.readCacheOn, let hit = messageCache[id], hit.modelContext != nil, !hit.isDeleted { return hit }
        let found = try? context.fetch(FetchDescriptor<Message>(predicate: #Predicate { $0.id == id })).first
        if Self.readCacheOn { if messageCache.count > 3000 { messageCache.removeAll() }; messageCache[id] = found }
        return found
    }

    /// A scanned task opens only for the people of it (16 Dec 2026): its creator, its assignees, or a member of the
    /// chat it belongs to who has not left or been removed.
    func canOpen(task id: String) -> Bool {
        guard let t = task(id) else { return false }
        if t.createdBy == me || t.assignees.contains(me) { return true }
        guard let c = t.convID, let conv = conversation(c), !conv.left else { return false }
        return !conv.isGroup || conv.members.isEmpty || conv.members.contains { $0.id == me }
    }

    func task(_ id: String) -> TaskItem? {
        if Self.readCacheOn, let hit = taskCache[id], hit.modelContext != nil, !hit.isDeleted { return hit }
        let found = try? context.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.id == id })).first
        if Self.readCacheOn { if taskCache.count > 3000 { taskCache.removeAll() }; taskCache[id] = found }
        return found
    }

    func approval(_ id: String) -> Approval? {
        try? context.fetch(FetchDescriptor<Approval>(predicate: #Predicate { $0.id == id })).first
    }

    func messages(in conv: String) -> [Message] {
        (try? context.fetch(FetchDescriptor<Message>(predicate: #Predicate { $0.convID == conv },
                                                       sortBy: [SortDescriptor(\.createdAt)]))) ?? []
    }

    /// Display name for a user ID ("You" for me).
    func name(of user: String) -> String {
        if user == me { return "You" }
        return contact(user)?.name ?? "Someone"
    }
}
