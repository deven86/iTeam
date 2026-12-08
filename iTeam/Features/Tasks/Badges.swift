import SwiftUI
import SwiftData

/// Task badges. 3 tasks = Simple badge. From 10, every 10 tasks adds a ring (1–3 rings, three colours);
/// every 30 tasks the badge becomes the next metal: Simple → Metal (40) → Bronze (70) → Silver (100) → Gold (130)
/// → Platinum (160) → Diamond (190) → … Steps grow: every 10 tasks up to 500, every 100 up to 10,000,
/// every 1,000 up to 1 lakh (each tier has its own name). The same ladder is used on Android (TaskBadges.kt).
enum TaskBadges {
    struct Tier { let name: String; let colors: [Color]; let motto: String }
    struct Level: Identifiable { let id: Int; let threshold: Int; let tier: Int; let rings: Int }

    static let ringColors: [Color] = [Color(hex: 0x2F80ED), Color(hex: 0x27AE60), Color(hex: 0x9B51E0)]

    /// One unique name per tier up to 1 lakh tasks. To go further later, add names here and raise `maxTasks`.
    private static let base: [(String, UInt32, UInt32, String)] = [
        ("Simple", 0x9AA5B1, 0xCBD2D9, "Good start — keep going!"),
        ("Metal", 0x5D6D7E, 0xAEB6BF, "Solid and steady."),
        ("Bronze", 0x8C5A2B, 0xCD7F32, "You get things done."),
        ("Silver", 0x8E9EAB, 0xEEF2F3, "Reliable every week."),
        ("Gold", 0xB8860B, 0xFFD700, "A real finisher."),
        ("Platinum", 0x8E9EAB, 0xE5E4E2, "Top performer."),
        ("Diamond", 0x56CCF2, 0xB9F2FF, "Brilliant consistency."),
        ("Ruby", 0x9B111E, 0xE0115F, "Unstoppable."),
        ("Sapphire", 0x0F52BA, 0x4F86F7, "Deep focus."),
        ("Emerald", 0x046307, 0x50C878, "Growth every day."),
        ("Topaz", 0xD4A017, 0xFFC87C, "Bright and steady."),
        ("Amethyst", 0x5B2C83, 0x9966CC, "Calm and strong."),
        ("Opal", 0xA8C3BC, 0xE8F0F2, "Many talents."),
        ("Pearl", 0xD6D0C4, 0xFDEEF4, "Polished work."),
        ("Jade", 0x00A86B, 0x7CD8A4, "Balanced and wise."),
        ("Onyx", 0x1C1C1C, 0x555555, "Unshakable."),
        ("Garnet", 0x733635, 0xB22222, "Passion in action."),
        ("Obsidian", 0x0B1215, 0x3D3D3D, "Sharp and focused."),
        ("Cobalt", 0x0047AB, 0x4682B4, "Cool under pressure."),
        ("Titanium", 0x434B4D, 0x878681, "Strong as steel."),
        ("Achiever", 0xF2994A, 0xF2C94C, "You set the pace."),
        ("Pathfinder", 0x11998E, 0x38EF7D, "Showing the way."),
        ("Trailblazer", 0xFF512F, 0xF09819, "Opening new roads."),
        ("Pioneer", 0x4776E6, 0x8E54E9, "First to go further."),
        ("Navigator", 0x0F2027, 0x2C5364, "Always on course."),
        ("Strategist", 0x373B44, 0x4286F4, "Thinks ahead."),
        ("Captain", 0x1D2B64, 0xF8CDDA, "Leads the crew."),
        ("Commander", 0x232526, 0x414345, "Calls the shots."),
        ("Champion", 0xF7971E, 0xFFD200, "Leading by example."),
        ("Vanguard", 0x8E2DE2, 0x4A00E0, "Always in front."),
        ("Master", 0x6C3EF4, 0xB794F6, "Mastery of work."),
        ("Grandmaster", 0x4A00E0, 0x8E2DE2, "Few reach here."),
        ("Virtuoso", 0xC33764, 0x1D2671, "Skill beyond measure."),
        ("Maestro", 0xDA4453, 0x89216B, "Conducts the team."),
        ("Sage", 0x3CA55C, 0xB5AC49, "Wisdom in work."),
        ("Mentor", 0x2193B0, 0x6DD5ED, "Lifts others up."),
        ("Guardian", 0x134E5E, 0x71B280, "Protects the team."),
        ("Sentinel", 0x485563, 0x29323C, "Never misses a beat."),
        ("Paladin", 0xE6DADA, 0x274046, "Noble effort."),
        ("Knight", 0x3A6073, 0x16222A, "Honour in every task."),
        ("Hero", 0xEB5757, 0xF2994A, "Your team counts on you."),
        ("Superstar", 0xFFD200, 0xF7971E, "Everyone notices."),
        ("Icon", 0x11998E, 0x38EF7D, "An inspiration."),
        ("Legend", 0xC31432, 0x240B36, "People talk about you."),
        ("Myth", 0x0F2027, 0x2C5364, "Beyond the ordinary."),
        ("Titan", 0x232526, 0x414345, "Giant of getting it done."),
        ("Colossus", 0x5D4157, 0xA8CABA, "Larger than life."),
        ("Phoenix", 0xF12711, 0xF5AF19, "Rises every time."),
        ("Dragon", 0x870000, 0x190A05, "Fierce and fearless."),
        ("Griffin", 0xC79081, 0xDFA579, "Power and grace."),
        ("Comet", 0x00C6FF, 0x0072FF, "Blazing fast."),
        ("Meteor", 0xFF7E5F, 0xFEB47B, "Impact everywhere."),
        ("Nova", 0xFC466B, 0x3F5EFB, "Shining bright."),
        ("Supernova", 0xF953C6, 0xB91D73, "An explosion of work."),
        ("Pulsar", 0x654EA3, 0xEAAFC8, "Steady signal."),
        ("Quasar", 0x1A2980, 0x26D0CE, "Brightest in the sky."),
        ("Nebula", 0x8360C3, 0x2EBF91, "Where stars are born."),
        ("Galaxy", 0x41295A, 0x2F0743, "Out of this world."),
        ("Cosmos", 0x000046, 0x1CB5E0, "Limitless."),
        ("Universe", 0x0F0C29, 0x302B63, "Everything, everywhere."),
        ("Sunrise", 0xFF512F, 0xDD2476, "A new day of wins."),
        ("Summit", 0x3E5151, 0xDECBA4, "Top of the mountain."),
        ("Everest", 0x83A4D4, 0xB6FBFF, "Highest peak."),
        ("Horizon", 0xFF5F6D, 0xFFC371, "Always further."),
        ("Zenith", 0xDA22FF, 0x9733EE, "At the very top."),
        ("Apex", 0x1F4037, 0x99F2C8, "Nothing above."),
        ("Pinnacle", 0xFDC830, 0xF37335, "Peak performance."),
        ("Crown", 0xF2C94C, 0xF2994A, "Royal effort."),
        ("Emperor", 0x3C1053, 0xAD5389, "Rules the board."),
        ("Monarch", 0x0B486B, 0xF56217, "A reign of results."),
        ("Immortal", 0x8E0E00, 0x1F1C18, "Your work lives on."),
        ("Eternal", 0x4B79A1, 0x283E51, "Forever remembered."),
        ("Infinite", 0x000000, 0x434343, "No limit."),
        ("Celestial", 0xC33764, 0x1D2671, "Heavenly work."),
        ("Divine", 0xFFAFBD, 0xFFC3A0, "Pure excellence."),
        ("Radiant", 0xF7FF00, 0xDB36A4, "Lighting the way."),
        ("Luminary", 0xFCEABB, 0xF8B500, "Guiding light."),
        ("Paragon", 0x00B4DB, 0x0083B0, "The perfect example."),
        ("Lakh Legend", 0xFFD700, 0xB8860B, "One lakh tasks. Historic."),
    ]

    static func tier(_ i: Int) -> Tier {
        let b = base[min(i, base.count - 1)]
        return Tier(name: b.0, colors: [Color(hex: b.1), Color(hex: b.2)], motto: b.3)
    }

    /// Every level up to 1 lakh tasks.
    static let levels: [Level] = {
        var out: [Level] = [Level(id: 0, threshold: 3, tier: 0, rings: 0)]
        var step = 0   // counts ring steps from 10 onwards
        func add(_ t: Int) { out.append(Level(id: out.count, threshold: t, tier: step / 3, rings: step % 3 + 1)); step += 1 }
        for t in stride(from: 10, through: 500, by: 10) { add(t) }
        for t in stride(from: 600, through: 10_000, by: 100) { add(t) }
        for t in stride(from: 11_000, through: 100_000, by: 1_000) { add(t) }
        // Beyond 1 lakh: add more names to `base` and steps here in a future update.
        return out
    }()

    static func level(for done: Int) -> Level? { levels.last { $0.threshold <= done } }
    static func next(after done: Int) -> Level? { levels.first { $0.threshold > done } }

    static func completed(by user: String, in ctx: ModelContext, conv: String? = nil) -> Int {
        let all = (try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.completedAt != nil && !$0.deleted }))) ?? []
        var n = all.filter { t in (conv == nil || t.convID == conv) && (t.completedBy == user || t.doneBy[user] != nil) }.count
        // Roster: every duty the person finished counts as one, like a task (personal total only).
        if conv == nil {
            let duties = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "roster" && $0.status == "done" && !$0.deleted }))) ?? []
            n += duties.filter { $0.roster.userID == user }.count
        }
        return n
    }
}

/// The medal: tier colours with 0–3 coloured rings around it.
struct BadgeView: View {
    let level: TaskBadges.Level?
    var size: CGFloat = 64
    var body: some View {
        ZStack {
            if let l = level {
                let t = TaskBadges.tier(l.tier)
                ForEach(0..<l.rings, id: \.self) { i in
                    Circle().stroke(TaskBadges.ringColors[i], lineWidth: size * 0.05)
                        .frame(width: size * (1.0 + CGFloat(i + 1) * 0.16), height: size * (1.0 + CGFloat(i + 1) * 0.16))
                }
                Circle().fill(LinearGradient(colors: t.colors, startPoint: .topLeading, endPoint: .bottomTrailing)).frame(width: size, height: size)
                    .shadow(color: .black.opacity(0.2), radius: 3, y: 2)
                Image(systemName: l.tier == 0 ? "star.fill" : "medal.fill").font(.system(size: size * 0.42)).foregroundStyle(.white)
            } else {
                Circle().strokeBorder(style: StrokeStyle(lineWidth: 2, dash: [4])).foregroundStyle(.secondary).frame(width: size, height: size)
                Image(systemName: "star").font(.system(size: size * 0.4)).foregroundStyle(.secondary)
            }
        }
        .frame(width: size * 1.6, height: size * 1.6)
    }
}

/// Settings → My badges: current badge, progress to the next, and every level.
struct BadgesView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.modelContext) private var ctx
    @State private var done = 0
    @State private var showAll = 60

    var body: some View {
        List {
            Section {
                VStack(spacing: 10) {
                    let cur = TaskBadges.level(for: done)
                    BadgeView(level: cur, size: 90)
                    Text(cur.map { TaskBadges.tier($0.tier).name + ($0.rings > 0 ? " · \($0.rings) ring\($0.rings == 1 ? "" : "s")" : "") } ?? "No badge yet").font(.title2.bold())
                    if let cur { Text(TaskBadges.tier(cur.tier).motto).foregroundStyle(.secondary) }
                    Text("\(done) tasks completed").font(.headline)
                    if let n = TaskBadges.next(after: done) {
                        let from = cur?.threshold ?? 0
                        ProgressView(value: Double(done - from), total: Double(max(1, n.threshold - from)))
                        Text("\(n.threshold - done) more to \(TaskBadges.tier(n.tier).name)\(n.rings > 0 ? " · \(n.rings) ring\(n.rings == 1 ? "" : "s")" : "")").font(.caption).foregroundStyle(.secondary)
                    }
                    ShareLink(item: "🏅 I reached \(cur.map { TaskBadges.tier($0.tier).name } ?? "my first") badge — \(done) tasks completed on iTeam! iteamchat.in") {
                        Label("Share", systemImage: "square.and.arrow.up")
                    }
                }
                .frame(maxWidth: .infinity).padding(.vertical, 8)
            }
            Section("All levels") {
                ForEach(TaskBadges.levels.prefix(showAll)) { l in
                    HStack {
                        BadgeView(level: l, size: 26).opacity(done >= l.threshold ? 1 : 0.35)
                        VStack(alignment: .leading) {
                            Text(TaskBadges.tier(l.tier).name + (l.rings > 0 ? " · \(l.rings) ring\(l.rings == 1 ? "" : "s")" : "")).font(.subheadline.bold())
                            Text("\(l.threshold.formatted()) tasks").font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        if done >= l.threshold { Image(systemName: "checkmark.seal.fill").foregroundStyle(.green) }
                    }
                }
                if showAll < TaskBadges.levels.count {
                    Button("Show more levels (\(TaskBadges.levels.count) up to 1 lakh tasks)") { showAll = min(TaskBadges.levels.count, showAll + 150) }
                }
            }
        }
        .navigationTitle("My badges")
        // People who joined with my reference code count like completed tasks.
        .onAppear { done = TaskBadges.completed(by: engine.me, in: ctx) + Rewards.shared.referrals }
    }
}

/// Group info: who completed the most tasks in this group, with their badge.
struct GroupTaskRanks: View {
    let conv: Conversation
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.modelContext) private var ctx
    var body: some View {
        let rows = conv.members.map { ($0.id, TaskBadges.completed(by: $0.id, in: ctx, conv: conv.id)) }.filter { $0.1 > 0 }.sorted { $0.1 > $1.1 }
        if !rows.isEmpty {
            // The group earns one per task completed in it; each member earns one for every task they finished.
            let total = ((try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.completedAt != nil && !$0.deleted }))) ?? [])
                .filter { $0.convID == conv.id }.count
            Section {
                HStack(spacing: 12) {
                    BadgeView(level: TaskBadges.level(for: total), size: 40)
                    VStack(alignment: .leading) {
                        Text("Group badge: " + (TaskBadges.level(for: total).map { TaskBadges.tier($0.tier).name } ?? "none yet")).font(.headline)
                        Text("\(total) tasks completed together").font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            Section("Task ranks in this group") {
                ForEach(Array(rows.prefix(20).enumerated()), id: \.offset) { i, r in
                    HStack {
                        Text("#\(i + 1)").font(.headline.monospacedDigit()).frame(width: 34, alignment: .leading)
                        BadgeView(level: TaskBadges.level(for: r.1), size: 22)
                        Text(r.0 == engine.me ? "Me" : engine.name(of: r.0))
                        Spacer()
                        Text("\(r.1) done").font(.subheadline).foregroundStyle(.secondary)
                    }
                }
            }
        }
    }
}


/// Attendance badge: the same ladder, counting days present.
struct AttendanceBadgeRow: View {
    let days: Int
    var body: some View {
        HStack(spacing: 12) {
            BadgeView(level: TaskBadges.level(for: days), size: 36)
            VStack(alignment: .leading, spacing: 2) {
                Text("Attendance badge: " + (TaskBadges.level(for: days).map { TaskBadges.tier($0.tier).name + ($0.rings > 0 ? " · \($0.rings) ring\($0.rings == 1 ? "" : "s")" : "") } ?? "none yet")).font(.subheadline.bold())
                if let n = TaskBadges.next(after: days) {
                    Text("\(days) days present · \(n.threshold - days) more to \(TaskBadges.tier(n.tier).name)").font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }
}

/// Small badge next to a person's name (tasks completed → level). Counts are cached for a minute,
/// so long lists stay fast (one fetch for everyone, not one per row).
@MainActor
enum BadgeCache {
    private static var counts: [String: Int] = [:]
    private static var at = Date.distantPast
    static func done(_ user: String, _ ctx: ModelContext) -> Int {
        if Date.now.timeIntervalSince(at) > 60 {
            counts = [:]
            for t in (try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.completedAt != nil && !$0.deleted }))) ?? [] {
                var who = Set(t.doneBy.keys)
                if let c = t.completedBy { who.insert(c) }
                for u in who { counts[u, default: 0] += 1 }
            }
            at = .now
        }
        return (counts[user] ?? 0) + (user == SyncEngine.shared.me ? Rewards.shared.referrals : 0)
    }
}

struct MemberBadge: View {
    let userID: String
    @Environment(\.modelContext) private var ctx
    var body: some View {
        if let l = TaskBadges.level(for: BadgeCache.done(userID, ctx)) {
            BadgeView(level: l, size: 12).frame(width: 20, height: 20)
                .accessibilityLabel(TaskBadges.tier(l.tier).name)
        }
    }
}
