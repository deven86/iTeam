import SwiftUI

// MARK: - True user counts for the owner (12 Dec 2026)
// iPhone users come from iCloud (every profile); Android users come from iTeam's server, which now reports every
// account, not only the ones in the owner's contacts. The server keeps no email, age or nationality: only name,
// join date, last seen, phone platform, app version and the phone's region setting.

struct ServerStats {
    struct User: Identifiable { let id: String; let name: String; let joined: Date; let seen: Date?; let platform: String; let region: String; let ver: String }
    var total = 0, android = 0, ios = 0, active7 = 0, new7 = 0, new30 = 0
    var byRegion: [(String, Int)] = []
    var versions: [(String, Int)] = []
    var newByDay: [(Date, Int)] = []
    var users: [User] = []

    init() {}
    init(_ j: [String: Any]) {
        func n(_ k: String) -> Int { (j[k] as? NSNumber)?.intValue ?? 0 }
        total = n("total"); android = n("android"); ios = n("ios"); active7 = n("active7"); new7 = n("new7"); new30 = n("new30")
        func pairs(_ k: String) -> [(String, Int)] {
            ((j[k] as? [String: Any]) ?? [:]).map { ($0.key, ($0.value as? NSNumber)?.intValue ?? 0) }.sorted { $0.1 > $1.1 }
        }
        byRegion = pairs("byRegion"); versions = pairs("androidVersions")
        let day = DateFormatter(); day.dateFormat = "yyyy-MM-dd"; day.timeZone = TimeZone(identifier: "UTC")
        newByDay = pairs("newByDay").compactMap { k, v in day.date(from: k).map { ($0, v) } }.sorted { $0.0 < $1.0 }
        let iso = ISO8601DateFormatter(); iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let iso2 = ISO8601DateFormatter()
        func date(_ v: Any?) -> Date? { (v as? String).flatMap { iso.date(from: $0) ?? iso2.date(from: $0) } }
        users = ((j["users"] as? [[String: Any]]) ?? []).map {
            User(id: $0["id"] as? String ?? "", name: $0["name"] as? String ?? "?", joined: date($0["joined"]) ?? .distantPast, seen: date($0["seen"]),
                 platform: $0["platform"] as? String ?? "", region: $0["region"] as? String ?? "", ver: $0["ver"] as? String ?? "")
        }
    }

    static func country(_ code: String) -> String {
        code == "?" ? String(localized: "Not known yet") : (Locale.current.localizedString(forRegionCode: code).map { "\($0) (\(code))" } ?? code)
    }
}

@MainActor
final class StatsCenter: ObservableObject {
    static let shared = StatsCenter()
    @Published var server: ServerStats?
    @Published var error: String?
    @Published var loading = false

    func load() async {
        loading = true; defer { loading = false }
        do {
            if !RelayClient.shared.isOn { try await RelayClient.shared.join(me: SyncEngine.shared.me) }
            server = ServerStats(try await RelayClient.shared.adminStats()); error = nil
        } catch { self.error = error.localizedDescription }
    }
}

/// Tiles on the Admin page: iPhone · Android · Total, and active / new this week.
struct UserCountTiles: View {
    @ObservedObject var admin = Admin.shared
    @ObservedObject var stats = StatsCenter.shared
    var body: some View {
        let week = Date.now.addingTimeInterval(-7 * 86400)
        let iphones = admin.users.filter { !$0.id.hasPrefix("u_") }
        let iActive = iphones.filter { ($0.seen ?? .distantPast) > week }.count
        let iNew = iphones.filter { ($0.joined ?? .distantPast) > week }.count
        let s = stats.server
        // Android counts from the server; until it answers, the Android users in my contacts.
        let android = s?.android ?? admin.users.filter { $0.id.hasPrefix("u_") }.count
        VStack(spacing: 8) {
            HStack(spacing: 8) {
                AttTile(value: "\(iphones.count)", label: "iPhone", icon: "apple.logo", color: 0x111827)
                AttTile(value: "\(android)", label: s == nil ? "Android (contacts)" : "Android", icon: "candybarphone", color: 0x10B981)
                AttTile(value: "\(iphones.count + android)", label: "Total", icon: "person.3.fill", color: 0x6366F1)
            }
            HStack(spacing: 8) {
                AttTile(value: s.map { "\(iActive + $0.active7 - activeIOSOnServer($0, week))" } ?? "\(iActive)", label: "Active 7 days", icon: "bolt.fill", color: 0x0EA5E9)
                AttTile(value: s.map { "\(iNew + androidNew($0, week))" } ?? "\(iNew)", label: "New 7 days", icon: "sparkles", color: 0xF59E0B)
            }
            if let e = stats.error { Text("Android numbers: \(e)").font(.caption2).foregroundStyle(.secondary) }
        }
        .task { if stats.server == nil { await stats.load() } }
    }
    /// iPhone users who also use the server are already counted from iCloud.
    private func activeIOSOnServer(_ s: ServerStats, _ week: Date) -> Int {
        s.users.filter { $0.platform == "ios" && (($0.seen ?? $0.joined) > week) }.count
    }
    private func androidNew(_ s: ServerStats, _ week: Date) -> Int {
        s.users.filter { ($0.platform == "android" || $0.platform == "both" || $0.platform == "none") && $0.joined > week }.count
    }
}

/// Detail: sign-ups per day, phone regions, Android versions and the list of Android users.
struct UserStatsView: View {
    @ObservedObject var stats = StatsCenter.shared
    @State private var search = ""
    var body: some View {
        List {
            if let s = stats.server {
                Section {
                    LabeledContent("Accounts on the server", value: "\(s.total)")
                    LabeledContent("Android", value: "\(s.android)")
                    LabeledContent("New in 30 days", value: "\(s.new30)")
                } footer: { Text("iPhone users who only use iCloud are counted on the Admin page, not here.") }
                if !s.newByDay.isEmpty {
                    Section("New sign-ups, last 30 days") {
                        let top = max(1, s.newByDay.map(\.1).max() ?? 1)
                        ForEach(s.newByDay, id: \.0) { d, v in
                            HStack {
                                Text(d.formatted(.dateTime.day().month())).font(.caption).frame(width: 56, alignment: .leading)
                                GeometryReader { g in
                                    Capsule().fill(Color.accentColor.gradient).frame(width: max(4, g.size.width * Double(v) / Double(top)))
                                }.frame(height: 12)
                                Text("\(v)").font(.caption.monospacedDigit()).frame(width: 30, alignment: .trailing)
                            }
                        }
                    }
                }
                Section {
                    ForEach(s.byRegion, id: \.0) { LabeledContent(ServerStats.country($0.0), value: "\($0.1)") }
                } header: { Text("Phone region") } footer: {
                    Text("The region set on each phone (Settings → General → Language & Region). It is not nationality. People who haven't updated yet show as not known.")
                }
                if !s.versions.isEmpty {
                    Section {
                        ForEach(s.versions, id: \.0) { LabeledContent($0.0 == "?" ? String(localized: "Not reported yet (older app)") : $0.0, value: "\($0.1)") }
                    } header: { Text("Android app versions") } footer: { Text("Raise Updates → Android minimum to make older versions update.") }
                }
                Section("People on the server") {
                    ForEach(s.users.filter { search.isEmpty || $0.name.localizedCaseInsensitiveContains(search) }) { u in
                        VStack(alignment: .leading, spacing: 2) {
                            HStack {
                                Text(u.name).font(.subheadline.weight(.semibold))
                                Spacer()
                                Text(u.platform == "ios" ? "iPhone" : u.platform == "both" ? "iPhone + Android" : u.platform == "android" ? "Android" : "—")
                                    .font(.caption2.weight(.semibold)).foregroundStyle(.secondary)
                            }
                            Text("Joined \(u.joined.formatted(date: .abbreviated, time: .omitted))" + (u.seen.map { " · seen \($0.formatted(.relative(presentation: .named)))" } ?? "")
                                 + (u.region.isEmpty ? "" : " · \(u.region)") + (u.ver.isEmpty ? "" : " · \(u.ver)"))
                                .font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
            } else if stats.loading {
                ProgressView()
            } else if let e = stats.error {
                Text(e).foregroundStyle(.red)
            }
        }
        .searchable(text: $search, prompt: "Search people")
        .navigationTitle("Users in detail")
        .refreshable { await stats.load() }
        .task { if stats.server == nil { await stats.load() } }
    }
}
