import SwiftUI
import SwiftData

/// Task badges. 3 tasks = Simple badge. From 10, every 10 tasks adds a ring (1–3 rings, three colours);
/// every 30 tasks the badge becomes the next metal: Simple → Metal (40) → Bronze (70) → Silver (100) → Gold (130)
/// → Platinum (160) → Diamond (190) → … Steps grow: every 10 tasks up to 500, every 100 up to 10,000,
/// every 1,000 up to 1 lakh, every 10,000 up to 1 crore. The same ladder is used on Android (TaskBadges.kt).
enum TaskBadges {
    struct Tier { let name: String; let colors: [Color]; let motto: String }
    struct Level: Identifiable { let id: Int; let threshold: Int; let tier: Int; let rings: Int }

    static let ringColors: [Color] = [Color(hex: 0x2F80ED), Color(hex: 0x27AE60), Color(hex: 0x9B51E0)]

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
        ("Titanium", 0x434B4D, 0x878681, "Strong as steel."),
        ("Champion", 0xF2994A, 0xF2C94C, "Leading by example."),
        ("Master", 0x6C3EF4, 0xB794F6, "Mastery of work."),
        ("Grandmaster", 0x4A00E0, 0x8E2DE2, "Few reach here."),
        ("Legend", 0xC31432, 0x240B36, "People talk about you."),
        ("Mythic", 0x0F2027, 0x2C5364, "Beyond the ordinary."),
        ("Hero", 0xEB5757, 0xF2994A, "Your team counts on you."),
        ("Icon", 0x11998E, 0x38EF7D, "An inspiration."),
        ("Titan", 0x232526, 0x414345, "Giant of getting it done."),
        ("Immortal", 0x8E0E00, 0x1F1C18, "Your work lives on."),
        ("Galaxy", 0x41295A, 0x2F0743, "Out of this world."),
        ("Cosmos", 0x000046, 0x1CB5E0, "Limitless."),
    ]

    static func tier(_ i: Int) -> Tier {
        let b = base[i % base.count]
        let round = i / base.count
        let roman = ["", " II", " III", " IV", " V", " VI", " VII", " VIII", " IX", " X"]
        let name = b.0 + (round < roman.count ? roman[round] : " \(round + 1)")
        return Tier(name: name, colors: [Color(hex: b.1), Color(hex: b.2)], motto: b.3)
    }

    /// Every level up to 1 crore tasks.
    static let levels: [Level] = {
        var out: [Level] = [Level(id: 0, threshold: 3, tier: 0, rings: 0)]
        var step = 0   // counts ring steps from 10 onwards
        func add(_ t: Int) { out.append(Level(id: out.count, threshold: t, tier: step / 3, rings: step % 3 + 1)); step += 1 }
        for t in stride(from: 10, through: 500, by: 10) { add(t) }
        for t in stride(from: 600, through: 10_000, by: 100) { add(t) }
        for t in stride(from: 11_000, through: 100_000, by: 1_000) { add(t) }
        for t in stride(from: 110_000, through: 10_000_000, by: 10_000) { add(t) }
        return out
    }()

    static func level(for done: Int) -> Level? { levels.last { $0.threshold <= done } }
    static func next(after done: Int) -> Level? { levels.first { $0.threshold > done } }

    static func completed(by user: String, in ctx: ModelContext, conv: String? = nil) -> Int {
        let all = (try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.completedAt != nil && !$0.deleted }))) ?? []
        return all.filter { t in (conv == nil || t.convID == conv) && (t.completedBy == user || t.doneBy[user] != nil) }.count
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
                    Button("Show more levels (\(TaskBadges.levels.count) up to 1 crore tasks)") { showAll = min(TaskBadges.levels.count, showAll + 150) }
                }
            }
        }
        .navigationTitle("My badges")
        .onAppear { done = TaskBadges.completed(by: engine.me, in: ctx) }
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
