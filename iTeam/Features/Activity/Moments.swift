import SwiftUI
import SwiftData

/// iTeam Moments: small celebrations worked out on this phone once a day and shown in Activity
/// (tap → share to Views or any app). Nothing leaves the phone unless the person shares it.
@MainActor
enum Moments {
    static func check(_ engine: SyncEngine) {
        let d = UserDefaults.standard
        let today = Calendar.current.startOfDay(for: .now).timeIntervalSince1970
        guard d.double(forKey: "moments.day") < today else { return }
        d.set(today, forKey: "moments.day")
        guard let ctx = engine.context as ModelContext? else { return }
        let me = engine.me
        let cal = Calendar.current
        var new: [String] = []

        // Milestones: tasks I completed.
        let done = (try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.completedAt != nil }))) ?? []
        let mine = done.filter { $0.completedBy == me }
        for n in [10, 50, 100, 250, 500, 1000] where mine.count >= n && !d.bool(forKey: "moment.tasks.\(n)") {
            d.set(true, forKey: "moment.tasks.\(n)")
            new.append("🏆 Milestone: you've completed \(n) tasks in iTeam!")
        }

        // Streak: a task finished on each of the last 7 days.
        let days = Set(mine.compactMap { $0.completedAt.map { cal.startOfDay(for: $0) } })
        let streak = (0..<7).allSatisfy { days.contains(cal.date(byAdding: .day, value: -$0, to: cal.startOfDay(for: .now))!) }
        let week = cal.component(.weekOfYear, from: .now)
        if streak && d.integer(forKey: "moment.streakWeek") != week {
            d.set(week, forKey: "moment.streakWeek")
            new.append("🔥 7-day streak: you finished a task every day this week.")
        }

        // Monthly recap on the first days of a month.
        let month = cal.component(.month, from: .now)
        if cal.component(.day, from: .now) <= 3 && d.integer(forKey: "moment.recapMonth") != month,
           let start = cal.date(byAdding: .month, value: -1, to: cal.date(from: cal.dateComponents([.year, .month], from: .now))!) {
            d.set(month, forKey: "moment.recapMonth")
            let end = cal.date(byAdding: .month, value: 1, to: start)!
            let n = mine.filter { ($0.completedAt ?? .distantPast) >= start && ($0.completedAt ?? .distantPast) < end }.count
            if n > 0 { new.append("📅 Your \(start.formatted(.dateTime.month(.wide))) recap: \(n) task\(n == 1 ? "" : "s") completed. Great work!") }
        }

        // Team anniversaries (groups I'm in).
        let convs = (try? ctx.fetch(FetchDescriptor<Conversation>())) ?? []
        for c in convs where c.isGroup && !c.left {
            let years = cal.dateComponents([.year], from: c.createdAt, to: .now).year ?? 0
            guard years >= 1, cal.isDate(c.createdAt, equalTo: .now, toGranularity: .day) || (cal.component(.month, from: c.createdAt) == month && cal.component(.day, from: c.createdAt) == cal.component(.day, from: .now)) else { continue }
            let key = "moment.anniv.\(c.id).\(years)"
            guard !d.bool(forKey: key) else { continue }
            d.set(true, forKey: key)
            new.append("🎉 \(years) year\(years == 1 ? "" : "s") of “\(c.title)” on iTeam!")
        }

        for t in new { ctx.insert(ActivityItem(kind: .moment, text: t, actorID: me)) }
        if !new.isEmpty { try? ctx.save() }
    }
}

/// Settings → Moments: past moments with Share.
struct MomentsView: View {
    @Query(filter: #Predicate<ActivityItem> { $0.kindRaw == "moment" }, sort: \ActivityItem.date, order: .reverse) private var items: [ActivityItem]
    var body: some View {
        List {
            if items.isEmpty { ContentUnavailableView("No moments yet", systemImage: "sparkles", description: Text("Milestones, streaks, monthly recaps and team anniversaries show up here.")) }
            ForEach(items) { m in
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(m.text)
                        Text(m.date.formatted(date: .abbreviated, time: .omitted)).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    ShareLink(item: m.text + "\n— Made with iTeam: iteamchat.in") { Image(systemName: "square.and.arrow.up") }.buttonStyle(.borderless)
                }
            }
        }
        .navigationTitle("iTeam Moments")
    }
}
