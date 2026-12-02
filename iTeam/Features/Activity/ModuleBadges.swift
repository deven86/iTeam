import SwiftUI
import SwiftData

/// Module badges: earned by doing the real work in a module — a hearing held (advocate), a class taken, a visit closed,
/// a delivery received… Counted on this phone from the module's records:
/// a record I own whose status reached "done" (Done / Answered / Delivered…), not money entries,
/// and not backdated (its date is no more than 2 days before it was entered).
struct ModuleBadgeRow: Identifiable {
    let id: String; let title: String; let icon: String; let colors: [UInt32]; let count: Int; let work: String
}

enum ModuleBadges {
    @MainActor static func rows(me: String, context ctx: ModelContext) -> [ModuleBadgeRow] {
        let recs = (try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { !$0.deleted }))) ?? []
        var out: [ModuleBadgeRow] = []
        for spec in BizSpecs.all {
            let kinds = spec.children.filter { $0.sign == 0 && !$0.doneStatuses.isEmpty }
            guard !kinds.isEmpty else { continue }
            let ids = Set(kinds.map(\.id))
            let n = recs.filter { r in
                r.module == spec.module && ids.contains(r.kind) && r.ownerID == me &&
                (kinds.first { $0.id == r.kind }?.doneStatuses.contains(r.status) ?? false) &&
                (r.date ?? r.createdAt) >= r.createdAt.addingTimeInterval(-2 * 86_400)
            }.count
            out.append(ModuleBadgeRow(id: spec.module, title: spec.title, icon: spec.icon, colors: spec.colors, count: n,
                                      work: kinds.map { $0.plural.lowercased() }.joined(separator: ", ")))
        }
        // Gym: sessions I logged as trainer · CRM: deals I won · Attendance: days I punched in.
        let sessions = ((try? ctx.fetch(FetchDescriptor<GymSession>(predicate: #Predicate { !$0.deleted }))) ?? []).filter { $0.by == me }.count
        out.append(ModuleBadgeRow(id: "gym", title: "Gym & Training", icon: "figure.strengthtraining.traditional", colors: [0xFF416C, 0xFF4B2B], count: sessions, work: "sessions taken"))
        let won = ((try? ctx.fetch(FetchDescriptor<CRMLead>())) ?? []).filter { $0.ownerID == me && $0.stage == "won" }.count
        out.append(ModuleBadgeRow(id: "crm", title: "CRM", icon: "person.crop.circle.badge.checkmark", colors: [0xF7971E, 0xFF6A88], count: won, work: "deals won"))
        let days = Set(((try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "entry" && !$0.deleted }))) ?? []).filter { $0.by == me }.map(\.day)).count
        out.append(ModuleBadgeRow(id: "attendance", title: "Attendance", icon: "person.badge.clock.fill", colors: [0x4F46E5, 0x06B6D4], count: days, work: "days present"))
        return out.sorted { $0.count > $1.count }
    }
}

struct ModuleBadgesSection: View {
    let me: String
    @Environment(\.modelContext) private var ctx
    var body: some View {
        let rows = ModuleBadges.rows(me: me, context: ctx).filter { $0.count > 0 }
        if !rows.isEmpty {
            Section {
                ForEach(rows) { r in
                    HStack(spacing: 12) {
                        BadgeView(level: TaskBadges.level(for: r.count), size: 30)
                        VStack(alignment: .leading, spacing: 2) {
                            Label(r.title, systemImage: r.icon).font(.subheadline.weight(.semibold))
                            Text("\(r.count) done · \(r.work)").font(.caption).foregroundStyle(.secondary).lineLimit(1)
                            if let next = TaskBadges.next(after: r.count) {
                                ProgressView(value: Double(r.count), total: Double(next.threshold)).tint(Color(hex: r.colors.first ?? 0x7B3FE4))
                            }
                        }
                    }
                }
            } header: { Text("Module badges") } footer: {
                Text("Earned by finishing real work in each module — hearings held, classes taken, visits closed. Backdated entries don't count.")
            }
        }
    }
}
