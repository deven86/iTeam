import SwiftUI
import SwiftData

/// One company leaderboard: points for finished work by the company's people.
/// Task done = 1 with no deadline, 3 within its deadline, 0 after it (23 Dec 2026); roster duty done = 1, stock requirement stage = 1.
struct CompanyLeaderboardView: View {
    let companyID: String
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.modelContext) private var ctx
    @State private var monthOnly = true
    @State private var rows: [Row] = []

    struct Row: Identifiable { let id: String; let name: String; var tasks = 0; var duties = 0; var stock = 0; var points = 0 }

    var body: some View {
        List {
            Section {
                Picker("Period", selection: $monthOnly) { Text("This month").tag(true); Text("All time").tag(false) }.pickerStyle(.segmented)
            } footer: {
                Text("Task done within its deadline = 3 points, after the deadline = no point, no deadline = 1. Roster duty done = 1. Stock requirement step = 1. Only people on iTeam are listed.")
            }
            Section {
                if rows.isEmpty { Text("No points yet — finish a task or a duty to appear here.").foregroundStyle(.secondary) }
                ForEach(Array(rows.enumerated()), id: \.element.id) { n, r in
                    HStack(spacing: 10) {
                        Text(n < 3 ? ["🥇", "🥈", "🥉"][n] : "\(n + 1).").frame(width: 30)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(r.id == engine.me ? "\(r.name) (you)" : r.name).font(.headline)
                            Text("\(r.tasks) tasks · \(r.duties) duties · \(r.stock) stock steps").font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text("\(r.points)").font(.title3.bold()).foregroundStyle(.orange)
                    }
                }
            }
        }
        .lookRows()
        .navigationTitle("Leaderboard")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                ShareLink(item: shareText) { Image(systemName: "square.and.arrow.up") }
            }
        }
        .task(id: monthOnly) { load() }
    }

    private var shareText: String {
        "🏆 " + (engine.attRecord(companyID)?.company.name ?? "Company") + " leaderboard (" + (monthOnly ? "this month" : "all time") + ")\n"
            + rows.prefix(10).enumerated().map { "\($0.offset + 1). \($0.element.name) — \($0.element.points) pts" }.joined(separator: "\n")
    }

    private func load() {
        let cid = companyID
        let recs = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.companyID == cid && !$0.deleted && ($0.kind == "member" || $0.kind == "roster") }))) ?? []
        var map: [String: Row] = [:]
        for m in recs where m.kind == "member" {
            let u = m.member.userID
            if !u.isEmpty { map[u] = Row(id: u, name: m.member.name.isEmpty ? engine.name(of: u) : m.member.name) }
        }
        let start = Calendar.current.dateInterval(of: .month, for: .now)?.start ?? .distantPast
        let monthKey = String(Att.key(.now).prefix(7))
        for d in recs where d.kind == "roster" && d.status == "done" {
            let u = d.roster.userID
            guard map[u] != nil, !monthOnly || d.day.hasPrefix(monthKey) else { continue }
            map[u]?.duties += 1; map[u]?.points += 1
        }
        let tasks = (try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.completedAt != nil && !$0.deleted }))) ?? []
        for t in tasks {
            var who = t.doneBy
            if let by = t.completedBy, who[by] == nil { who[by] = t.completedAt ?? .now }
            for (u, at) in who where map[u] != nil {
                if monthOnly && at < start { continue }
                map[u]?.tasks += 1
                map[u]?.points += t.dueAt.map { at <= $0 ? 3 : 0 } ?? 1
            }
        }
        let reqs = (try? ctx.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.kind == "req" && !$0.deleted && $0.companyID == cid }))) ?? []
        for r in reqs where !monthOnly || r.updatedAt >= start {
            for k in ["r"] + (0..<ReqFlow.stages.count).map(String.init) {
                let a = r.f("a_\(k)")
                if map[a] != nil { map[a]?.stock += 1; map[a]?.points += ReqFlow.pointsPerStage }
            }
        }
        rows = map.values.filter { $0.points > 0 }.sorted { $0.points > $1.points }
    }
}
