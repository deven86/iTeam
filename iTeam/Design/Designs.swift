import SwiftUI

// Living Glass, Shape and Calm (26 Dec 2026): three free looks, the same as on the PC and Android (DesignCore.kt).

extension UIStyle {
    /// The four looks that bring a Today, a task list and a chat look of their own.
    var isDesign: Bool { self == .loom || self == .living || self == .shape || self == .serene }
}

struct DesignColors {
    let night: Bool
    let bg: Color, ink: Color, soft: Color, line: Color, card: Color, hi: Color, acc: Color, btn: Color, btnInk: Color, mine: Color, mineInk: Color, theirs: Color, theirsInk: Color

    static func of(_ s: UIStyle, night n: Bool) -> DesignColors {
        func c(_ d: UInt32, _ k: UInt32) -> Color { Color(hex: n ? k : d) }
        switch s {
        case .loom:
            let l = n ? LoomColors.dark : LoomColors.day
            return DesignColors(night: n, bg: l.bg, ink: l.ink, soft: l.soft, line: l.line, card: l.card, hi: c(0xEEEFF3, 0x262A63), acc: c(0x2A3FA8, 0x7D90FF), btn: l.ink, btnInk: l.bg,
                                mine: .clear, mineInk: l.ink, theirs: .clear, theirsInk: l.ink)
        case .living:
            return DesignColors(night: n, bg: c(0xE2F2FB, 0x33467F), ink: c(0x0C2338, 0xF2F6FF), soft: c(0x3F566B, 0xBECAE4), line: n ? .white.opacity(0.2) : Color(hex: 0x0C2338, opacity: 0.14),
                                card: n ? Color(hex: 0x0A112A, opacity: 0.6) : .white.opacity(0.72), hi: n ? Color(hex: 0x0A112A, opacity: 0.6) : .white.opacity(0.72),
                                acc: c(0x0A5F96, 0x5FA9F0), btn: c(0x0A5F96, 0x9CC8FF), btnInk: c(0xFFFFFF, 0x0B1430), mine: c(0x0A5F96, 0x9CC8FF), mineInk: c(0xFFFFFF, 0x0B1430),
                                theirs: n ? Color(hex: 0x0A112A, opacity: 0.72) : .white.opacity(0.86), theirsInk: c(0x0C2338, 0xF2F6FF))
        case .shape:
            return DesignColors(night: n, bg: c(0xEFEBFC, 0x150F2B), ink: c(0x1D1533, 0xF4F0FF), soft: c(0x544B70, 0xB9AEDD), line: c(0xDCD5F2, 0x3A2E66), card: c(0xFFFFFF, 0x241B45), hi: c(0xE3DCFA, 0x31265C),
                                acc: c(0x5531E0, 0x9C80FF), btn: c(0x5531E0, 0x6E4DF5), btnInk: .white, mine: c(0x5531E0, 0x6E4DF5), mineInk: .white, theirs: c(0xA6E8C9, 0x7FD0AB), theirsInk: Color(hex: 0x06301E))
        default:
            return DesignColors(night: n, bg: c(0xF4F4F6, 0x141518), ink: c(0x17181C, 0xF3F3F5), soft: c(0x5E6069, 0xA6A8B2), line: c(0xE4E5E9, 0x31333A), card: c(0xFFFFFF, 0x1C1D21), hi: c(0xECECF0, 0x282A30),
                                acc: c(0xC01E54, 0xF9558A), btn: c(0x17181C, 0xF3F3F5), btnInk: c(0xFFFFFF, 0x1C1D21), mine: c(0x17181C, 0xF3F3F5), mineInk: c(0xFFFFFF, 0x1C1D21), theirs: c(0xE6E6EB, 0x282A30), theirsInk: c(0x17181C, 0xF3F3F5))
        }
    }
}

/// Shape's strong colours with the ink that is readable on each.
struct ShapeInk {
    let fill: Color, ink: Color
    static func yellow(_ n: Bool) -> ShapeInk { .init(fill: Color(hex: n ? 0xE9B21C : 0xFFC629), ink: Color(hex: 0x2B1D00)) }
    static func red(_ n: Bool) -> ShapeInk { .init(fill: Color(hex: n ? 0xF0694B : 0xFF7A5C), ink: Color(hex: 0x2E0A00)) }
    static func mint(_ n: Bool) -> ShapeInk { .init(fill: Color(hex: n ? 0x7FD0AB : 0xA6E8C9), ink: Color(hex: 0x06301E)) }
    static func violet(_ n: Bool) -> ShapeInk { .init(fill: Color(hex: n ? 0x5E3CE6 : 0x5531E0), ink: .white) }
    /// Late, today, tomorrow, soon — and quiet for everything else.
    @MainActor static func of(_ t: TaskItem, _ n: Bool) -> ShapeInk {
        let c = DesignColors.of(.shape, night: n)
        if t.isDone { return .init(fill: c.card, ink: c.soft) }
        if t.isOverdue { return red(n) }
        switch LoomPromise.daysLeft(t) { case 0: return violet(n); case 1: return yellow(n); case 2, 3, 4: return mint(n); default: return .init(fill: c.card, ink: c.ink) }
    }
}

// MARK: - Living Glass: the hills

enum LivingPainter {
    private static let day: [UInt32] = [0xA9CFE6, 0x6FA9B9, 0x3F7F7A, 0x1F5A54], night: [UInt32] = [0x2A3A70, 0x1D2B58, 0x131F44, 0x0A1330]
    private static let stars: [(Double, Double)] = [(110, 70), (260, 150), (420, 50), (560, 120), (700, 40), (860, 100), (1240, 60), (1180, 210), (50, 260), (330, 90), (620, 190), (980, 50), (640, 90), (760, 160), (690, 230), (590, 270)]
    private static func mix(_ a: UInt32, _ b: UInt32, _ k: Double) -> Color {
        func p(_ s: UInt32) -> Double { let x = Double((a >> s) & 0xFF), y = Double((b >> s) & 0xFF); return (x + (y - x) * k) / 255 }
        return Color(.sRGB, red: p(16), green: p(8), blue: p(0))
    }
    private static let hills: [Path] = (0..<4).map { i in
        var p = Path()
        func c(_ x1: Double, _ y1: Double, _ x2: Double, _ y2: Double, _ x: Double, _ y: Double) { p.addCurve(to: CGPoint(x: x, y: y), control1: CGPoint(x: x1, y: y1), control2: CGPoint(x: x2, y: y2)) }
        switch i {
        case 0: p.move(to: CGPoint(x: -60, y: 470)); for q in [(130, 330), (260, 420), (450, 250), (640, 430), (800, 320), (980, 440), (1140, 300), (1420, 460)] { p.addLine(to: CGPoint(x: q.0, y: q.1)) }
        case 1: p.move(to: CGPoint(x: -60, y: 560)); c(120, 470, 260, 500, 420, 540); c(580, 580, 720, 440, 900, 520); c(1080, 600, 1200, 480, 1420, 560)
        case 2: p.move(to: CGPoint(x: -60, y: 650)); c(160, 580, 360, 640, 560, 620); c(760, 600, 920, 580, 1100, 640); c(1280, 700, 1300, 620, 1420, 650)
        default: p.move(to: CGPoint(x: -60, y: 760)); c(200, 700, 420, 750, 700, 735); c(980, 720, 1140, 710, 1420, 770)
        }
        p.addLine(to: CGPoint(x: 1420, y: 1400)); p.addLine(to: CGPoint(x: -60, y: 1400)); p.closeSubpath()
        return p
    }

    /// Sky, sun or moon, birds or stars and four hills. `k` runs from 0 (day) to 1 (night); `lean` (−1…1) moves the hills.
    static func paint(_ g: inout GraphicsContext, _ size: CGSize, k: Double, t: Double, lean: Double = 0) {
        g.fill(Path(CGRect(origin: .zero, size: size)), with: .linearGradient(Gradient(colors: [mix(0x6DB6EA, 0x081029, k), mix(0xE2F2FB, 0x33467F, k)]), startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
        // On a tall phone the picture is made smaller than "fill" and sits on the lower half; the sky covers the rest.
        let s = max(size.width / 760, min(size.width / 1340, size.height / 840)), left = size.width * 0.5 - 670 * s, top = size.height - 800 * s
        var l = g; l.translateBy(x: left, y: top); l.scaleBy(x: s, y: s)
        let up = top / s
        if k > 0.02 { for (i, q) in stars.enumerated() { let r = 1.4 + Double(i % 3) * 0.5
            l.fill(Path(ellipseIn: CGRect(x: q.0 - r, y: q.1 - up * (0.25 + Double(i % 4) * 0.2) - r, width: 2 * r, height: 2 * r)), with: .color(.white.opacity(k * (0.62 + 0.38 * sin(t * 1.05 + Double(i) * 1.9))))) } }
        let low = 1 - abs(k * 2 - 1), orb = CGPoint(x: k < 0.5 ? 890 : 830, y: 118 - up * 0.72 + low * 520), col = k < 0.5 ? Color(hex: 0xFFE9A8) : Color(hex: 0xF4F1DC)
        l.fill(Path(ellipseIn: CGRect(x: orb.x - 118, y: orb.y - 118, width: 236, height: 236)), with: .color(col.opacity(0.18)))
        l.fill(Path(ellipseIn: CGRect(x: orb.x - 58, y: orb.y - 58, width: 116, height: 116)), with: .color(col))
        if k < 0.5 {
            let b = (t / 26).truncatingRemainder(dividingBy: 1), x = 300 + b * 800, y = 60 - up * 0.4 - b * 80, flap = sin(t * 7) * 3
            var p = Path()
            for (x0, y0, z) in [(x, y + 100, 1.0), (x + 44, y + 118, 0.78)] {
                p.move(to: CGPoint(x: x0, y: y0 - flap * z)); p.addQuadCurve(to: CGPoint(x: x0 + 18 * z, y: y0), control: CGPoint(x: x0 + 9 * z, y: y0 - 10 * z)); p.addQuadCurve(to: CGPoint(x: x0 + 36 * z, y: y0 - flap * z), control: CGPoint(x: x0 + 27 * z, y: y0 - 10 * z))
            }
            l.stroke(p, with: .color(Color(hex: 0x24536F).opacity(min(1, b * 12) * (1 - k * 2))), style: StrokeStyle(lineWidth: 2.4, lineCap: .round))
        }
        for i in 0..<4 { var h = l; h.translateBy(x: -lean * Double(i + 1) * 7, y: 0); h.fill(hills[i], with: .color(mix(day[i], night[i], k))) }
    }
}

/// The hills behind the whole app. The sun sets (or rises) when day and night change.
struct LivingBackdrop: View {
    var night: Bool
    var animated = true
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var from = 0.0
    @State private var changed = Date.distantPast
    var body: some View {
        let move = animated && !still
        TimelineView(.animation(minimumInterval: 1 / 20, paused: !move)) { tl in
            Canvas { g, size in
                let to = night ? 1.0 : 0.0, p = move ? min(1, max(0, tl.date.timeIntervalSince(changed) / 1.6)) : 1, e = p * p * (3 - 2 * p)
                let t = tl.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 10_000)
                LivingPainter.paint(&g, size, k: from + (to - from) * e, t: move ? t : 9, lean: move ? sin(t * 0.12) : 0)
            }
        }
        .onAppear { from = night ? 1 : 0 }
        .onChange(of: night) { old, _ in from = old ? 1 : 0; changed = .now }
    }
}

// MARK: - Shape: cookies and wavy rings

/// A soft shape with waves round its edge.
struct Cookie: Shape {
    var waves = 12
    var depth = 0.07
    func path(in r: CGRect) -> Path {
        let R = min(r.width, r.height) / 2 / (1 + depth); var p = Path()
        for i in 0...180 { let t = Double(i) / 180 * 2 * .pi, q = R * (1 + depth * cos(Double(waves) * t)), pt = CGPoint(x: r.midX + q * cos(t), y: r.midY + q * sin(t)); if i == 0 { p.move(to: pt) } else { p.addLine(to: pt) } }
        p.closeSubpath(); return p
    }
    /// Each person or task keeps its own shape.
    static func of(_ id: String) -> Cookie { let k = [(12, 0.05), (4, 0.11), (7, 0.075), (5, 0.1), (9, 0.06), (3, 0.11), (6, 0.09)][LoomColors.pick(id)]; return Cookie(waves: k.0, depth: k.1) }
}

struct SpinningCookie: View {
    let shape: Cookie
    let color: Color
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var on = false
    var body: some View {
        shape.fill(color).rotationEffect(.degrees(on ? 360 : 0))
            .onAppear { if !still { withAnimation(.linear(duration: 40).repeatForever(autoreverses: false)) { on = true } } }
    }
}

struct WavyRing: Shape {
    var part: Double
    var animatableData: Double { get { part } set { part = newValue } }
    func path(in r: CGRect) -> Path {
        let R = min(r.width, r.height) / 2 - 8; var p = Path()
        for i in 0...max(1, Int(240 * min(1, max(0, part)))) { let a = Double(i) / 240 * 2 * .pi - .pi / 2, q = R * (1 + 0.045 * cos(20 * a)), pt = CGPoint(x: r.midX + q * cos(a), y: r.midY + q * sin(a)); if i == 0 { p.move(to: pt) } else { p.addLine(to: pt) } }
        return p
    }
}

/// A tile that pulls two corners in while it is pressed.
struct TileStyle: ButtonStyle {
    let ink: ShapeInk
    var r = 34.0
    func makeBody(configuration c: Configuration) -> some View {
        let a = c.isPressed ? r * 1.7 : r, b = c.isPressed ? r * 0.45 : r
        c.label.background(ink.fill, in: UnevenRoundedRectangle(topLeadingRadius: a, bottomLeadingRadius: b, bottomTrailingRadius: a, topTrailingRadius: b, style: .continuous))
            .foregroundStyle(ink.ink)
            .animation(.spring(response: 0.35, dampingFraction: 0.45), value: c.isPressed)
    }
}

/// The main and quiet buttons of the four looks.
struct DesignButton: ButtonStyle {
    let fill: Color, ink: Color
    var line: Color = .clear
    var r = 22.0
    var morph = false
    func makeBody(configuration c: Configuration) -> some View {
        let q = morph && c.isPressed ? 9 : r
        c.label.font(.body.weight(.semibold)).lineLimit(1).padding(.horizontal, 20).frame(minHeight: 46)
            .background(fill, in: RoundedRectangle(cornerRadius: q, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: q, style: .continuous).stroke(line, lineWidth: 1.5))
            .foregroundStyle(ink).contentShape(Rectangle())
            .scaleEffect(c.isPressed ? 0.95 : 1).animation(.spring(response: 0.3, dampingFraction: 0.45), value: c.isPressed)
    }
}

// MARK: - What needs me today

struct NeedRow: Identifiable {
    let id: String
    let title: String
    let why: String
    let time: String
    var amount: Double? = nil
    var item: InboxItem? = nil
    var go: TodayRow.Go = .none
    var late = false
    var quick: Bool { item?.quick == true && item?.approve != nil }
    var act: String { quick ? item!.approveTitle : item != nil ? "Decide" : "Open" }
}

extension TodayData {
    /// Decisions first, then tasks and payments of today, then what is late.
    var needs: [NeedRow] {
        var out: [NeedRow] = [], seen = Set<String>()
        func add(_ n: NeedRow) { if seen.insert(n.id).inserted { out.append(n) } }
        for i in decide { add(NeedRow(id: "d" + i.id, title: i.title, why: [i.detail, i.company].filter { !$0.isEmpty }.joined(separator: " · "),
                                      time: i.waitingDays == 0 ? "Today" : i.waitingDays == 1 ? "Since yesterday" : "\(i.waitingDays) days", amount: i.amount, item: i, go: .approvals, late: i.waitingDays >= 7)) }
        for r in schedule { switch r.go { case .task, .tab(.finance): add(NeedRow(id: "s" + r.title, title: r.title, why: r.detail, time: r.clock, go: r.go)); default: break } }
        for r in attention where r.icon != "hourglass" { add(NeedRow(id: "a" + r.title, title: r.title, why: r.detail, time: "Late", go: r.go, late: r.red)) }
        return out
    }
    /// Meetings, hearings, duties and events of today.
    var later: [TodayRow] { schedule.filter { switch $0.go { case .task, .tab(.finance): return false; default: return true } } }
    var peopleIn: Int { present.reduce(0) { $0 + $1.present } }
    var peopleAll: Int { present.reduce(0) { $0 + $1.total } }
    var peopleAway: Int { present.reduce(0) { $0 + $1.onLeave } }

    static func heading(_ n: Int) -> String {
        let w = ["Nothing needs you", "One thing needs you", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten"]
        return n <= 1 ? w[max(0, n)] : (n < w.count ? w[n] : "\(n)") + " things need you"
    }
    static func greeting(_ name: String) -> String {
        let h = Calendar.current.component(.hour, from: .now), first = name.split(separator: " ").first.map(String.init) ?? ""
        return (h < 5 ? "Good night" : h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening") + (first.isEmpty ? "" : ", " + first)
    }
}

extension TodayRow {
    var clock: String {
        guard let at, at != Calendar.current.startOfDay(for: at) else { return "Today" }
        return at.formatted(date: .omitted, time: .shortened)
    }
}
