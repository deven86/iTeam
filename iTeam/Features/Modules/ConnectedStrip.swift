import SwiftUI

/// "Connected to": the core modules a module's data also lives in, one tap away (Gym → Care, Finance; Legal → Finance, Meetings…).
enum ModuleLinks {
    /// Every module reaches the core modules, and the core modules reach each other: the module's own list first,
    /// then Tasks, Meetings, Finance and Attendance when they are not in it yet.
    static func links(_ t: Router.TabID) -> [Router.TabID] {
        var l = own(t)
        for core in [Router.TabID.tasks, .meetings, .finance, .attendance] where core != t && !l.contains(core) { l.append(core) }
        return l
    }
    private static func own(_ t: Router.TabID) -> [Router.TabID] {
        switch t {
        case .tasks: [.finance, .meetings, .attendance]
        case .gym: [.care, .finance, .bills]
        case .legal: [.tasks, .meetings, .finance, .bills]
        case .clinic: [.care, .finance, .bills]
        case .doctor: [.care]
        case .tuition: [.finance, .bills, .attendance]
        case .rent: [.bills, .finance]
        case .khata: [.finance]
        case .kids: [.care, .bills, .finance]
        case .petcare: [.care, .bills]
        case .travel: [.finance, .tasks]
        case .attendance: [.finance, .tasks]
        case .finance: [.bills, .tasks, .attendance]
        case .crm: [.finance, .tasks, .meetings]
        case .society: [.bills, .finance, .attendance, .meetings]
        case .build: [.finance, .attendance, .tasks, .stock]
        case .stock: [.finance, .build]
        case .care: [.doctor, .gym, .bills]
        case .events: [.finance, .meetings]
        case .meetings: [.tasks]
        case .bills: [.finance]
        case .admissions: [.finance, .tuition]
        case .vendors, .procurement: [.finance, .bills, .stock]
        case .home: [.bills, .finance]
        case .farm: [.finance, .attendance]
        case .marketing: [.finance, .crm, .tasks]
        case .survey: [.tasks]
        case .grievance: [.tasks]
        default: []
        }
    }
}

struct ConnectedStrip: View {
    let tab: Router.TabID
    /// Opened from the Modules tiles: the strip starts with the way back to all modules.
    var back = false
    @EnvironmentObject var router: Router
    @Environment(\.look) private var look
    var body: some View {
        let ls = ModuleLinks.links(tab).filter { router.availableTabs.contains($0) && $0 != tab }
        if (!ls.isEmpty || back) && router.chatOpen == 0 {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    if back {
                        Button { Haptics.tap(); router.closeModule() } label: {
                            Label("All modules", systemImage: "chevron.left")
                                .font(.caption.weight(.bold))
                                .padding(.horizontal, 12).padding(.vertical, 6)
                                .background(look.accent.opacity(0.16), in: Capsule())
                                .foregroundStyle(look.accent)
                        }
                        .buttonStyle(.plain)
                    }
                    if !ls.isEmpty { Text("Connected to").font(.caption2.weight(.semibold)).foregroundStyle(.secondary) }
                    ForEach(ls, id: \.self) { t in
                        let info = ModulesHubView.tileInfo(t)
                        Button {
                            Haptics.tap()
                            if router.barTabs.contains(t) { router.moduleSheet = nil; router.tab = t } else { router.moduleSheet = t }
                        } label: {
                            Label(info.title, systemImage: info.icon)
                                .font(.caption.weight(.semibold))
                                .padding(.horizontal, 10).padding(.vertical, 5)
                                .background(LinearGradient(colors: info.colors.map { Color(hex: $0).opacity(0.18) }, startPoint: .leading, endPoint: .trailing), in: Capsule())
                                .foregroundStyle(Color(hex: info.colors.first ?? 0x7B3FE4))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 14).padding(.vertical, 6)
            }
            .background(.ultraThinMaterial)
        }
    }
}
