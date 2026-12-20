import SwiftUI
import PhotosUI
import CloudKit
import SwiftData

/// Owner admin: co-owners, family & friends with full or time-limited access, a users dashboard, and complaints.
/// Stored in the public iCloud database (not end-to-end encrypted — like module requests).
@MainActor
final class Admin: ObservableObject {
    static let shared = Admin()
    private var db: CKDatabase { CKContainer(identifier: "iCloud.com.jondhale.iteam").publicCloudDatabase }

    struct Person: Codable, Hashable, Identifiable {
        var id: String
        var name: String
        /// owner (co-owner: admin panel + everything), family, friend
        var role: String
        /// nil = no end date
        var until: Date?
        var active: Bool { until.map { $0 > .now } ?? true }
    }
    /// Grievance Officer (IT Rules 2021, Rule 3(2)): shown to every user.
    struct Grievance: Codable, Equatable {
        var name = "Devendra Jondhale"
        var email = "devenlegal@gmail.com"
        var phone = ""
        var address = "Dombivli, Maharashtra, India"
    }
    struct Config: Codable {
        var people: [Person] = []
        /// iCloud user IDs banned from all public Rooms.
        var banned: [String]? = nil
        var grievance: Grievance? = nil
        /// Builds older than this see "Please update". Old builds talk to the old (Development) iCloud database and can't reach anyone.
        var minBuild: Int? = nil
        /// Banned user → reason shown to them. A banned user can't use iTeam at all.
        var banReasons: [String: String]? = nil
        /// Banned user → small proof picture (JPEG, base64) shown with the reason.
        var banProof: [String: String]? = nil
        /// The owner's iTeam ID and title ("Chairman"), shown with a blue tick next to his name everywhere.
        var chairman: String? = nil
        var chairmanTitle: String? = nil
        /// "Recommend iTeam" popup: show every N days (nil = every day, 0 = off).
        var inviteDays: Int? = nil
        /// Android versions older than this (versionCode) must update — Play users via Google Play, others via the website.
        var minAndroidCode: Int? = nil
        /// The reward chat box shown in the "Recommend iTeam" popup (theme id). nil = Peacock.
        var inviteTheme: Int? = nil
        /// Owner panel → Latest offers (11 Dec 2026): pop-up for 3 s, then the curved Offers tab at the top.
        var offers: [Offer]? = nil
    }

    struct UserRow: Identifiable { let id: String; let name: String; let joined: Date?; let seen: Date? }
    /// onServer: kept on the iTeam server, where Android and PC send theirs (iPhones keep theirs in iCloud).
    struct Complaint: Identifiable { let id: String; let user: String; let name: String; let category: String; let text: String; let at: Date; var onServer = false }
    struct Note: Identifiable { let id: String; let complaint: String; let status: String; let assignee: String; let note: String; let by: String; let at: Date }

    @Published var config = Config()
    @Published var users: [UserRow] = []
    @Published var complaints: [Complaint] = []
    @Published var notes: [Note] = []
    @Published var error: String?
    /// False once the server has said this account is not its owner: the owner's list then lacks what Android and PC sent.
    @Published var serverOwner = true

    private let configID = CKRecord.ID(recordName: "iteam-config")
    var isSuperOwner: Bool { Owner.storedMatch() && Store.shared.isOwner }
    func isBanned(_ user: String) -> Bool { (config.banned ?? []).contains(user) }
    var grievance: Grievance { config.grievance ?? Grievance() }

    /// Owner / co-owner: ban or unban someone from all public Rooms.
    func setBanned(_ user: String, _ on: Bool, reason: String = "", proof: Data? = nil) async {
        var pr = config.banProof ?? [:]
        if on, let proof { pr[user] = proof.base64EncodedString() } else if !on { pr[user] = nil }
        config.banProof = pr.isEmpty ? nil : pr
        var list = Set(config.banned ?? [])
        if on { list.insert(user) } else { list.remove(user) }
        config.banned = Array(list)
        var r = config.banReasons ?? [:]
        if on { r[user] = reason } else { r[user] = nil }
        config.banReasons = r
        await saveConfig(force: true)
    }

    static var currentBuild: Int { Int(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "0") ?? 0 }
    var updateRequired: Bool { (config.minBuild ?? 0) > Self.currentBuild }

    /// "Chairman" for the owner; nil for everyone else.
    func title(of id: String?) -> String? {
        guard let id, !id.isEmpty, id == config.chairman else { return nil }
        return config.chairmanTitle ?? "Chairman"
    }

    func isAdmin(_ me: String) -> Bool { isSuperOwner || config.people.contains { $0.id == me && $0.role == "owner" && $0.active } }

    /// Loads the owner's access list and gives me everything if I'm on it (until the end date).
    func load(me: String) async {
        guard let r = try? await db.record(for: configID), let data = r["data"] as? Data,
              let c = try? JSONDecoder().decode(Config.self, from: data) else { return }
        // Trust the first creator we see (the owner sets it up first); ignore a record from anyone else later.
        let creator = r.creatorUserRecordID?.recordName ?? ""
        let pinned = UserDefaults.standard.string(forKey: "admin.configCreator")
        if let pinned, pinned != creator { return }
        if pinned == nil { UserDefaults.standard.set(creator, forKey: "admin.configCreator") }
        config = c
        if c.people.contains(where: { $0.id == me && $0.active }) { Store.shared.setOwner(true) }
        if isSuperOwner && !me.isEmpty && config.chairman != me {
            config.chairman = me; config.chairmanTitle = config.chairmanTitle ?? "Chairman"
            await saveConfig()
        }
    }

    func saveConfig(force: Bool = false) async {
        guard isSuperOwner || force else { error = "Only the main owner can change access."; return }
        let r = (try? await db.record(for: configID)) ?? CKRecord(recordType: "AppConfig", recordID: configID)
        r["data"] = (try? JSONEncoder().encode(config)) as CKRecordValue?
        do { _ = try await db.save(r) } catch { self.error = error.cloudMessage }
    }

    /// Android users (relay, IDs start with "u_") aren't in iCloud: add the ones in my contacts.
    func mergeAndroid(_ list: [(String, String, Date?)]) {
        let have = Set(users.map(\.id))
        users += list.filter { !have.contains($0.0) }.map { UserRow(id: $0.0, name: $0.1 + " (Android)", joined: nil, seen: $0.2) }
    }

    func loadUsers() async {
        var out: [UserRow] = []
        var cursor: CKQueryOperation.Cursor?
        do {
            let first = try await db.records(matching: CKQuery(recordType: "Profile", predicate: NSPredicate(value: true)), desiredKeys: ["name", "seen"], resultsLimit: 400)
            out += first.matchResults.compactMap { id, res in (try? res.get()).map { UserRow(id: id.recordName, name: $0["name"] as? String ?? "?", joined: $0.creationDate, seen: $0["seen"] as? Date) } }
            cursor = first.queryCursor
            var pages = 0
            while let c = cursor, pages < 5 {
                let next = try await db.records(continuingMatchFrom: c, desiredKeys: ["name", "seen"], resultsLimit: 400)
                out += next.matchResults.compactMap { id, res in (try? res.get()).map { UserRow(id: id.recordName, name: $0["name"] as? String ?? "?", joined: $0.creationDate, seen: $0["seen"] as? Date) } }
                cursor = next.queryCursor; pages += 1
            }
            users = out.sorted { ($0.seen ?? .distantPast) > ($1.seen ?? .distantPast) }
        } catch { self.error = error.cloudMessage }
    }

    // MARK: Complaints

    func raise(category: String, text: String, me: String, name: String) async -> Bool {
        let r = CKRecord(recordType: "Complaint")
        r["user"] = me; r["name"] = name; r["cat"] = category; r["text"] = text
        do { _ = try await db.save(r); await ensureAlerts(me: me); return true } catch { self.error = error.cloudMessage; return false }
    }

    /// Grievances kept on the iTeam server. Android and PC have always sent theirs there, and this screen read iCloud
    /// only — so the owner never saw one of them, and nobody answered (found 20 Dec 2026). The server gives the
    /// owner all of them, and anyone else their own and those handed to them.
    private func serverComplaints() async -> [Complaint] {
        guard RelayClient.shared.isOn else { return [] }
        let recs = await RelayClient.shared.pubQuery("Complaint", limit: 500)
        return recs.map { Self.complaint($0, onServer: true) }
    }

    private func show(_ cloud: [Complaint], _ server: [Complaint]) {
        complaints = Dictionary(grouping: cloud + server, by: \.id).compactMap(\.value.first).sorted { $0.at > $1.at }
    }

    func loadComplaints(me: String, all: Bool) async {
        // Both places are asked at the same time, and what iCloud has is shown without waiting for the server:
        // this is the screen people open when something is wrong, so it must not hang on a server that is slow.
        let fromServer = Task { await self.serverComplaints() }
        var cloud = complaints.filter { !$0.onServer }      // stays as it is when iCloud cannot be read
        do {
            if all {
                let q = CKQuery(recordType: "Complaint", predicate: NSPredicate(value: true))
                q.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
                let res = try await db.records(matching: q, resultsLimit: 300)
                cloud = res.matchResults.compactMap { try? $0.1.get() }.map { Self.complaint($0) }
            } else {
                // Mine, plus any assigned to me.
                let assigned = try await db.records(matching: CKQuery(recordType: "ComplaintNote", predicate: NSPredicate(format: "assignee == %@", me)), desiredKeys: ["complaint"], resultsLimit: 200)
                let ids = assigned.matchResults.compactMap { try? $0.1.get()["complaint"] as? String }
                let mineQ = try await db.records(matching: CKQuery(recordType: "Complaint", predicate: NSPredicate(format: "user == %@", me)), resultsLimit: 200)
                var list = mineQ.matchResults.compactMap { try? $0.1.get() }
                if !ids.isEmpty {
                    let more = try await db.records(for: Array(Set(ids)).map { CKRecord.ID(recordName: $0) })
                    list += more.values.compactMap { try? $0.get() }
                }
                cloud = list.map { Self.complaint($0) }
            }
        } catch { self.error = error.cloudMessage }
        show(cloud, complaints.filter { $0.onServer })      // the server's from last time stay until its answer is here
        await loadCloudNotes()
        let server = await fromServer.value
        show(cloud, server)
        await loadServerNotes()
        if all, RelayClient.shared.isOn { serverOwner = await RelayClient.shared.isOwnerOnRelay() }
    }

    // Each grievance's updates are read where the grievance itself is kept.
    private var cloudNotes: [Note] = []
    private var serverNotes: [Note] = []
    private func showNotes() { notes = (cloudNotes + serverNotes).sorted { $0.at < $1.at } }

    private func loadCloudNotes() async {
        let ids = complaints.filter { !$0.onServer }.map(\.id)
        var found: [Note] = []
        if !ids.isEmpty, let res = try? await db.records(matching: CKQuery(recordType: "ComplaintNote", predicate: NSPredicate(format: "complaint IN %@", ids)), resultsLimit: 400) {
            found = res.matchResults.compactMap { try? $0.1.get() }.map { Self.note($0) }
        }
        cloudNotes = found
        showNotes()
    }

    private func loadServerNotes() async {
        let ids = Set(complaints.filter { $0.onServer }.map(\.id))
        var found: [Note] = []
        if !ids.isEmpty {
            let recs = await RelayClient.shared.pubQuery("ComplaintNote", limit: 500)
            found = recs.map { Self.note($0) }.filter { ids.contains($0.complaint) }
        }
        serverNotes = found
        showNotes()
    }

    private static func note(_ r: any AnyRecord) -> Note {
        Note(id: r.name, complaint: r.value("complaint") as? String ?? "", status: r.value("status") as? String ?? "", assignee: r.value("assignee") as? String ?? "",
             note: r.value("note") as? String ?? "", by: r.value("by") as? String ?? "", at: r.created ?? .now)
    }

    private static func complaint(_ r: any AnyRecord, onServer: Bool = false) -> Complaint {
        Complaint(id: r.name, user: r.value("user") as? String ?? "", name: r.value("name") as? String ?? "", category: r.value("cat") as? String ?? "",
                  text: r.value("text") as? String ?? "", at: r.created ?? .now, onServer: onServer)
    }

    func addNote(_ c: Complaint, status: String, assignee: String, note: String, me: String) async {
        if c.onServer {
            // Answered where the person who raised it reads the answer (Android and PC read the server).
            do {
                try await RelayClient.shared.pubSave("ComplaintNote", fields: ["complaint": c.id, "status": status, "assignee": assignee, "note": note, "by": me, "user": c.user])
                await loadServerNotes()
            } catch { self.error = error.localizedDescription }
            return
        }
        let r = CKRecord(recordType: "ComplaintNote")
        r["complaint"] = c.id; r["status"] = status; r["assignee"] = assignee; r["note"] = note; r["by"] = me; r["user"] = c.user
        do { _ = try await db.save(r); await loadCloudNotes() } catch { self.error = error.cloudMessage }
    }

    /// Pushes when a complaint is assigned to me, or someone replies to mine.
    func ensureAlerts(me: String) async {
        guard !UserDefaults.standard.bool(forKey: "admin.subs.v1") else { return }
        for (field, id, text) in [("assignee", "cmp-assigned-" + me, "📌 A complaint was assigned to you"), ("user", "cmp-reply-" + me, "💬 Update on your complaint")] {
            let sub = CKQuerySubscription(recordType: "ComplaintNote", predicate: NSPredicate(format: "%K == %@", field, me), subscriptionID: id, options: [.firesOnRecordCreation])
            let info = CKSubscription.NotificationInfo(); info.title = "iTeam"; info.alertBody = text; info.soundName = "default"
            sub.notificationInfo = info
            _ = try? await db.save(sub)
        }
        UserDefaults.standard.set(true, forKey: "admin.subs.v1")
    }
}

// MARK: - Admin panel

enum OwnerTitle {
    static let presets = ["Chairman", "Boss", "CEO", "Owner"]
    static func preset(_ t: String?) -> String { let t = t ?? "Chairman"; return presets.contains(t) ? t : "Custom" }
}

/// Latest Android version from the website's version.json.
struct AndroidLatest { let code: Int; let name: String
    static func fetch() async -> AndroidLatest? {
        guard let url = URL(string: "https://iteamchat.in/version.json"),
              let (d, _) = try? await URLSession.shared.data(from: url),
              let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any],
              let code = j["code"] as? Int else { return nil }
        return AndroidLatest(code: code, name: j["name"] as? String ?? "\(code)")
    }
}

struct AdminPanelView: View {
    @EnvironmentObject var engine: SyncEngine
    @StateObject private var admin = Admin.shared
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @State private var adding = false
    @State private var userSearch = ""
    @State private var removing: String?
    @State private var banTarget: Admin.UserRow?
    @State private var copiedCrashes = 0
    @State private var showCopied = false
    @State private var androidLatest: AndroidLatest?
    @State private var askTitle = false
    @State private var customTitle = ""
    @State private var copyingRooms = 0
    @State private var copyRoomsBusy = false

    var body: some View {
        let _ = RenderCount.tick("OwnerPanel")
        adminList
            .task { androidLatest = await AndroidLatest.fetch() }
            .alert("Copied \(copiedCrashes) crash reports — paste them to Claude.", isPresented: $showCopied) { Button("OK") {} }
    }

    @ViewBuilder private var adminList: some View {
        List {
            Section {
                // 12 Dec 2026: iPhone from iCloud, Android from iTeam's server (every account, not only my contacts).
                UserCountTiles()
            }
            .listRowBackground(Color.clear)
            Section {
                NavigationLink { UserStatsView() } label: { Label("Users in detail: sign-ups, regions, versions", systemImage: "chart.bar.xaxis") }
                Button {
                    Task { copiedCrashes = await CrashCopy.copyNew(); showCopied = true }
                } label: { Label("Copy crash reports (to send to Claude)", systemImage: "doc.on.doc") }
                NavigationLink { ComplaintsView(all: true) } label: { Label("Grievances (\(admin.complaints.count))", systemImage: "exclamationmark.bubble.fill") }
                NavigationLink { GrievanceOfficerEditor() } label: { Label("Grievance Officer details", systemImage: "person.text.rectangle") }
                NavigationLink { LatestOffersAdmin() } label: { Label("Latest offers (\((admin.config.offers ?? []).filter(\.live).count))", systemImage: "gift.fill") }
                LabeledContent("Banned from Rooms", value: "\((admin.config.banned ?? []).count)")
                // Room chats are kept for good on iTeam's server from 11 Dec 2026; this copies the older ones that are only in iCloud.
                Button {
                    copyingRooms = 0; copyRoomsBusy = true
                    Task {
                        let n = await Rooms.shared.copyOldToServer { c in Task { @MainActor in copyingRooms = c } }
                        copyingRooms = n; copyRoomsBusy = false; Haptics.success()
                    }
                } label: {
                    Label(copyRoomsBusy ? "Copying room chats… \(copyingRooms)" : (copyingRooms > 0 ? "Room chats copied to the server: \(copyingRooms)" : "Copy old room chats to the server"),
                          systemImage: "tray.and.arrow.up.fill")
                }
                .disabled(copyRoomsBusy)
            }
            if admin.isSuperOwner {
                Section {
                    Picker("My title", selection: Binding(get: { OwnerTitle.preset(admin.config.chairmanTitle) }, set: { v in
                        if v == "Custom" { customTitle = admin.config.chairmanTitle ?? ""; askTitle = true }
                        else { admin.config.chairmanTitle = v; Task { await admin.saveConfig() } } })) {
                        ForEach(OwnerTitle.presets + ["Custom"], id: \.self) { Text($0 == "Custom" ? "Custom…" : $0) }
                    }
                    if OwnerTitle.preset(admin.config.chairmanTitle) == "Custom" {
                        LabeledContent("Custom title", value: admin.config.chairmanTitle ?? "")
                    }
                } header: { Text("My title") } footer: { Text("Shown with the blue tick next to your name everywhere, on iPhone and Android.") }
                .alert("Your title", isPresented: $askTitle) {
                    TextField("e.g. Founder", text: $customTitle)
                    Button("Save") {
                        let t = String(customTitle.trimmingCharacters(in: .whitespaces).prefix(20))
                        if !t.isEmpty { admin.config.chairmanTitle = t; Task { await admin.saveConfig() } }
                    }
                    Button("Cancel", role: .cancel) {}
                }
            }
            Section {
                LabeledContent("This build", value: "\(Admin.currentBuild)")
                LabeledContent("Minimum build", value: admin.config.minBuild.map(String.init) ?? "none")
                if admin.isSuperOwner {
                    Button("Ask everyone older than this build to update", systemImage: "arrow.down.app.fill") {
                        admin.config.minBuild = Admin.currentBuild
                        Task { await admin.saveConfig() }
                    }
                    if admin.config.minBuild != nil {
                        Button("Stop asking", role: .destructive) { admin.config.minBuild = nil; Task { await admin.saveConfig() } }
                    }
                }
                LabeledContent("Android latest", value: androidLatest.map { "\($0.name) (\($0.code))" } ?? "checking…")
                LabeledContent("Android minimum", value: admin.config.minAndroidCode.map(String.init) ?? "none")
                if admin.isSuperOwner, let latest = androidLatest {
                    Button("Ask every Android user older than \(latest.name) to update", systemImage: "arrow.down.app") {
                        admin.config.minAndroidCode = latest.code
                        Task { await admin.saveConfig() }
                    }
                    if admin.config.minAndroidCode != nil {
                        Button("Stop asking Android users", role: .destructive) { admin.config.minAndroidCode = nil; Task { await admin.saveConfig() } }
                    }
                }
            } header: { Text("Updates") } footer: {
                Text("Users on an older build see a full-screen “Please update” with buttons for the App Store and TestFlight. Android users older than the minimum see “Please update” with Google Play (Play installs) or the website download.")
            }
            Section {
                let days = admin.config.inviteDays ?? 1
                Toggle("Show “Recommend iTeam” popup", isOn: Binding(get: { days > 0 }, set: { on in
                    admin.config.inviteDays = on ? 1 : 0; Task { await admin.saveConfig() } }))
                    .disabled(!admin.isSuperOwner)
                if days > 0 {
                    Picker("How often", selection: Binding(get: { [1, 3, 7].contains(days) ? days : -1 }, set: { v in
                        admin.config.inviteDays = v == -1 ? 14 : v; Task { await admin.saveConfig() } })) {
                        Text("Once a day").tag(1); Text("Twice a week").tag(3); Text("Once a week").tag(7); Text("Every N days").tag(-1)
                    }
                    .disabled(!admin.isSuperOwner)
                    if ![1, 3, 7].contains(days) {
                        Stepper("Once every \(days) days", value: Binding(get: { days }, set: { v in
                            admin.config.inviteDays = v; Task { await admin.saveConfig() } }), in: 1...60)
                            .disabled(!admin.isSuperOwner)
                    }
                    Picker("Reward chat box", selection: Binding(get: { admin.config.inviteTheme ?? RewardTheme.peacockID }, set: { v in
                        admin.config.inviteTheme = v; Task { await admin.saveConfig() } })) {
                        ForEach(RewardTheme.base.filter { $0.id != RewardTheme.birthdayID && $0.unlockAt > 0 }) { t in
                            Text("\(t.name) · \(t.unlockAt) joins").tag(t.id)
                        }
                    }
                    .disabled(!admin.isSuperOwner)
                }
                Button("Preview the popup", systemImage: "eye") { InvitePrompt.shared.show = true }
            } header: { Text("Invite popup") } footer: {
                Text("Everyone (iPhone and Android) sees a popup to recommend iTeam with their reference code and the Peacock reward chat box. They can close it with ✕.")
            }
            Section {
                ForEach(admin.config.people) { p in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(p.name).font(.subheadline.weight(.semibold))
                            Text("\(p.role == "owner" ? "Co-owner (admin panel + everything)" : p.role.capitalized + " · full access")\(p.until.map { " · until " + $0.formatted(date: .abbreviated, time: .omitted) } ?? " · no end date")\(p.active ? "" : " · expired")")
                                .font(.caption).foregroundStyle(p.active ? Color.secondary : Color.red)
                        }
                        Spacer()
                        if admin.isSuperOwner {
                            Button(role: .destructive) { removing = p.id } label: { Image(systemName: "minus.circle.fill").font(.title3) }
                                .buttonStyle(.borderless)
                        }
                    }
                }
                .onDelete { idx in
                    guard admin.isSuperOwner else { return }
                    admin.config.people.remove(atOffsets: idx)
                    Task { await admin.saveConfig() }
                }
                if admin.isSuperOwner { Button("Add an owner, family member or friend", systemImage: "person.badge.plus") { adding = true } }
            } header: { Text("Access") } footer: {
                Text("Co-owners see this panel and get every module. Family and friends get every module free — for good or until a date. Everything is free for everyone in the first year anyway; this matters after that.")
            }
            Section {
                TextField("Search users by name", text: $userSearch)
                let shown = userSearch.isEmpty ? Array(admin.users.prefix(40))
                    : admin.users.filter { $0.name.localizedCaseInsensitiveContains(userSearch) }.prefix(60).map { $0 }
                ForEach(shown) { u in
                    let uid = u.id.hasPrefix("P") ? String(u.id.dropFirst()) : u.id
                    Button { banTarget = u } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(u.name).foregroundStyle(.primary)
                                if admin.isBanned(uid) { Text("Banned: \(admin.config.banReasons?[uid] ?? "")").font(.caption).foregroundStyle(.red) }
                            }
                            Spacer()
                            Text(u.seen.map { $0.formatted(.relative(presentation: .named)) } ?? "—").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
            } header: { Text(userSearch.isEmpty ? "Recently active users" : "Search results") } footer: { Text("Tap a user to ban or unban them.") }
            if let e = admin.error { Text(e).font(.caption).foregroundStyle(.red) }
        }
        .lookScreen()
        .navigationTitle("Admin")
        .task {
            await admin.load(me: engine.me)
            await admin.loadUsers()
            admin.mergeAndroid(contacts.filter { $0.userID.hasPrefix("u_") }.map { ($0.userID, $0.name, $0.lastSeen) })
            await admin.loadComplaints(me: engine.me, all: true)
        }
        .refreshable {
            await admin.loadUsers()
            await StatsCenter.shared.load()
            // Refresh used to drop the Android users (68 → 15 on 12 Dec): add them back.
            admin.mergeAndroid(contacts.filter { $0.userID.hasPrefix("u_") }.map { ($0.userID, $0.name, $0.lastSeen) })
            await admin.loadComplaints(me: engine.me, all: true)
        }
        .sheet(isPresented: $adding) { NavigationStack { AddAccessView(contacts: contacts) } }
        .sheet(item: $banTarget) { u in NavigationStack { BanUserView(user: u) } }
        .confirmationDialog("Remove their access?", isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }), titleVisibility: .visible) {
            Button("Remove", role: .destructive) {
                if let id = removing { admin.config.people.removeAll { $0.id == id }; Task { await admin.saveConfig() } }
                removing = nil
            }
        }
    }
}

/// Owner panel: ban (with a reason the user sees) or unban someone.
struct BanUserView: View {
    let user: Admin.UserRow
    @ObservedObject private var admin = Admin.shared
    @Environment(\.dismiss) private var dismiss
    @State private var reason = ""
    @State private var proofItem: PhotosPickerItem?
    @State private var proof: Data?
    private var uid: String { user.id.hasPrefix("P") ? String(user.id.dropFirst()) : user.id }

    var body: some View {
        Form {
            Section {
                LabeledContent("User", value: user.name)
                LabeledContent("Joined", value: user.joined?.formatted(date: .abbreviated, time: .omitted) ?? "—")
                LabeledContent("Last seen", value: user.seen?.formatted(.relative(presentation: .named)) ?? "—")
            }
            if admin.isBanned(uid) {
                Section("Banned") {
                    Text(admin.config.banReasons?[uid] ?? "No reason saved")
                    Button { Task { await admin.setBanned(uid, false); dismiss() } } label: {
                        Label("Unban this user", systemImage: "checkmark.shield.fill").frame(maxWidth: .infinity).font(.headline)
                    }
                    .buttonStyle(.borderedProminent).tint(.green)
                }
            } else {
                Section {
                    TextField("Reason (the user will see this)", text: $reason, axis: .vertical).lineLimit(2...5)
                    PhotosPicker(selection: $proofItem, matching: .images) {
                        Label(proof == nil ? "Attach proof (screenshot or photo)" : "Proof attached ✓ — change", systemImage: "paperclip")
                    }
                    .onChange(of: proofItem) { _, it in
                        Task {
                            guard let d = try? await it?.loadTransferable(type: Data.self), let img = UIImage(data: d) else { return }
                            let s = min(1, 900 / max(img.size.width, img.size.height))
                            let r = UIGraphicsImageRenderer(size: CGSize(width: img.size.width * s, height: img.size.height * s))
                            proof = r.image { _ in img.draw(in: CGRect(origin: .zero, size: r.format.bounds.size)) }.jpegData(compressionQuality: 0.5)
                        }
                    }
                    if let proof, let img = ImageLoader.data(proof, maxPixels: 600) { Image(uiImage: img).resizable().scaledToFit().frame(maxHeight: 160) }
                    Button(role: .destructive) {
                        let r = reason.trimmingCharacters(in: .whitespacesAndNewlines)
                        Task { await admin.setBanned(uid, true, reason: r.isEmpty ? "Your account broke iTeam's rules." : r, proof: proof); dismiss() }
                    } label: {
                        Label("Ban this user", systemImage: "hand.raised.slash.fill").frame(maxWidth: .infinity).font(.headline)
                    }
                    .buttonStyle(.borderedProminent).tint(.red)
                } footer: { Text("They see this reason and can't use iTeam until unbanned.") }
            }
        }
        .navigationTitle("User")
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
    }
}

/// Full-screen notice for a banned user.
struct BannedView: View {
    let reason: String
    var proof: String? = nil
    var body: some View {
        VStack(spacing: 16) {
            Image(systemName: "hand.raised.slash.fill").font(.system(size: 60)).foregroundStyle(.red)
            Text("Your iTeam account is suspended").font(.title2.bold()).multilineTextAlignment(.center)
            Text(reason.isEmpty ? "It broke iTeam's rules." : reason).multilineTextAlignment(.center).foregroundStyle(.secondary)
            if let p = proof, let d = Data(base64Encoded: p), let img = ImageLoader.data(d, maxPixels: 600) {
                Image(uiImage: img).resizable().scaledToFit().frame(maxHeight: 220).clipShape(RoundedRectangle(cornerRadius: 12))
            }
            Text("If you think this is a mistake, write to deven86@me.com.").font(.footnote).foregroundStyle(.secondary)
        }
        .padding(30)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(.background)
    }
}

struct AddAccessView: View {
    let contacts: [Contact]
    @StateObject private var admin = Admin.shared
    @Environment(\.dismiss) private var dismiss
    @State private var who = ""
    @State private var role = "family"
    @State private var limited = false
    @State private var until = Calendar.current.date(byAdding: .month, value: 3, to: .now) ?? .now

    var body: some View {
        Form {
            Picker("Person", selection: $who) {
                Text("Choose…").tag("")
                ForEach(contacts, id: \.userID) { c in Text(c.name).tag(c.userID) }
            }
            Picker("Access", selection: $role) {
                Text("Co-owner").tag("owner"); Text("Family").tag("family"); Text("Friend").tag("friend")
            }
            .pickerStyle(.segmented)
            Toggle("Only for a limited time", isOn: $limited)
            if limited { DatePicker("Until", selection: $until, in: Date.now..., displayedComponents: .date) }
        }
        .navigationTitle("Give access")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button("Save") {
                    let name = contacts.first { $0.userID == who }?.name ?? ""
                    admin.config.people.removeAll { $0.id == who }
                    admin.config.people.append(Admin.Person(id: who, name: name, role: role, until: limited ? until : nil))
                    Task { await admin.saveConfig() }
                    dismiss()
                }
                .disabled(who.isEmpty)
            }
        }
    }
}

// MARK: - Complaints (everyone raises; owner assigns; assignees reply)

struct ComplaintsView: View {
    let all: Bool
    @EnvironmentObject var engine: SyncEngine
    @StateObject private var admin = Admin.shared
    @State private var raising = false

    var body: some View {
        List {
            if !all {
                Section {
                    Button("Raise a grievance or problem", systemImage: "exclamationmark.bubble") { raising = true }
                } footer: { Text("Goes to the iTeam team. Grievances are stored in iCloud's public database (not end-to-end encrypted) so the team can read them. We acknowledge within 24 hours and aim to resolve within 15 days.") }
                Section("Grievance Officer") {
                    let g = admin.grievance
                    LabeledContent("Name", value: g.name)
                    if !g.email.isEmpty, let url = URL(string: "mailto:\(g.email)") { Link(g.email, destination: url) }
                    if !g.phone.isEmpty { LabeledContent("Phone", value: g.phone) }
                    if !g.address.isEmpty { LabeledContent("Address", value: g.address) }
                }
            }
            if all && !admin.serverOwner {
                Section {
                    Text("Grievances from Android and PC are kept on the iTeam server, which shows them to the owner only. Tap below once to prove it's you (Sign in with Apple).")
                    Button("Confirm I'm the owner") { Task { if await RelayClient.shared.claimOwner() { await admin.loadComplaints(me: engine.me, all: true) } } }
                }
            }
            if admin.complaints.isEmpty { Text(all ? "No complaints." : "Nothing yet.").foregroundStyle(.secondary) }
            ForEach(admin.complaints) { c in
                NavigationLink { ComplaintDetail(complaint: c, canManage: all) } label: {
                    let last = admin.notes.last { $0.complaint == c.id }
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(c.category) — \(c.text)").lineLimit(2).font(.subheadline)
                        Text("\(c.name) · \(c.at.formatted(date: .abbreviated, time: .shortened)) · \(last?.status ?? "Open")\(last.map { $0.assignee.isEmpty ? "" : " · " + engine.name(of: $0.assignee) } ?? "")")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
        }
        .lookScreen()
        .navigationTitle(all ? "All grievances" : "Help & grievances")
        .task { await admin.loadComplaints(me: engine.me, all: all); await admin.ensureAlerts(me: engine.me) }
        .refreshable { await admin.loadComplaints(me: engine.me, all: all) }
        .sheet(isPresented: $raising) { NavigationStack { RaiseComplaintView() } }
    }
}

struct RaiseComplaintView: View {
    @EnvironmentObject var engine: SyncEngine
    @StateObject private var admin = Admin.shared
    @Environment(\.dismiss) private var dismiss
    @State private var cat = "Problem / bug"
    @State private var text = ""
    @State private var busy = false
    var body: some View {
        Form {
            Picker("Type", selection: $cat) { ForEach(["Problem / bug", "Account", "Abuse / safety", "Billing", "Suggestion", "Other"], id: \.self) { Text($0) } }
            TextField("Describe it", text: $text, axis: .vertical).lineLimit(4...10)
        }
        .navigationTitle("Raise a complaint")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button("Send") {
                    busy = true
                    Task { if await admin.raise(category: cat, text: text, me: engine.me, name: engine.myName) { await admin.loadComplaints(me: engine.me, all: false); dismiss() }; busy = false }
                }
                .disabled(text.trimmingCharacters(in: .whitespaces).isEmpty || busy)
            }
        }
    }
}

struct ComplaintDetail: View {
    let complaint: Admin.Complaint
    let canManage: Bool
    @EnvironmentObject var engine: SyncEngine
    @StateObject private var admin = Admin.shared
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @State private var status = "In progress"
    @State private var assignee = ""
    @State private var note = ""

    var body: some View {
        let history = admin.notes.filter { $0.complaint == complaint.id }
        Form {
            Section {
                Text(complaint.text)
                LabeledContent("From", value: complaint.name)
                LabeledContent("Type", value: complaint.category)
                LabeledContent("When", value: complaint.at.formatted(date: .abbreviated, time: .shortened))
            }
            Section("Updates") {
                if history.isEmpty { Text("No updates yet.").foregroundStyle(.secondary) }
                ForEach(history) { n in
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(n.status)\(n.assignee.isEmpty ? "" : " · assigned to " + engine.name(of: n.assignee))").font(.caption.bold())
                        if !n.note.isEmpty { Text(n.note).font(.subheadline) }
                        Text("\(engine.name(of: n.by)) · \(n.at.formatted(date: .abbreviated, time: .shortened))").font(.caption2).foregroundStyle(.secondary)
                    }
                }
            }
            let isAssignee = history.last?.assignee == engine.me
            if canManage || isAssignee || complaint.user == engine.me {
                Section(canManage ? "Assign & update" : "Reply") {
                    if canManage || isAssignee {
                        Picker("Status", selection: $status) { ForEach(["Open", "In progress", "Waiting for user", "Resolved", "Closed"], id: \.self) { Text($0) } }
                    }
                    if canManage {
                        Picker("Assign to", selection: $assignee) {
                            Text("Nobody").tag("")
                            ForEach(contacts, id: \.userID) { c in Text(c.name).tag(c.userID) }
                        }
                    }
                    TextField("Note", text: $note, axis: .vertical)
                    Button("Save update") {
                        let st = canManage || isAssignee ? status : (history.last?.status ?? "Open")
                        let who = canManage ? assignee : (history.last?.assignee ?? "")
                        Task { await admin.addNote(complaint, status: st, assignee: who, note: note, me: engine.me); note = "" }
                    }
                }
            }
        }
        .navigationTitle("Complaint")
        .onAppear { if let last = history.last { status = last.status; assignee = last.assignee } }
    }
}


/// Owner edits the Grievance Officer shown to every user (IT Rules 2021).
struct GrievanceOfficerEditor: View {
    @StateObject private var admin = Admin.shared
    @State private var g = Admin.Grievance()
    var body: some View {
        Form {
            Section {
                TextField("Name", text: $g.name)
                TextField("Email", text: $g.email).keyboardType(.emailAddress).textInputAutocapitalization(.never)
                TextField("Phone (optional)", text: $g.phone).keyboardType(.phonePad)
                TextField("Address", text: $g.address, axis: .vertical)
            } footer: { Text("Shown in Settings → Help & grievances. Indian IT Rules require intermediaries to publish a Grievance Officer, acknowledge within 24 hours and resolve within 15 days.") }
            Button("Save") { admin.config.grievance = g; Task { await admin.saveConfig() } }
        }
        .navigationTitle("Grievance Officer")
        .onAppear { g = admin.grievance }
    }
}
