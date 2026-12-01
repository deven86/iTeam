import SwiftUI

/// The chat list's sky: sunrise in the morning, drifting clouds in the afternoon, sunset in the evening,
/// stars and moon at night. Turn off in Settings → Appearance ("Chat list background").
enum DayPart: Int {
    case morning, afternoon, evening, night
    static func now(_ d: Date = .now) -> DayPart {
        switch Calendar.current.component(.hour, from: d) {
        case 5..<12: .morning
        case 12..<17: .afternoon
        case 17..<20: .evening
        default: .night
        }
    }
}

struct TimeOfDayBackdrop: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        TimelineView(.animation(minimumInterval: 1 / 12, paused: reduceMotion)) { ctx in
            let t = reduceMotion ? 0 : ctx.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 100_000)
            let part = DayPart.now(ctx.date)
            Canvas(rendersAsynchronously: true) { g, size in
                SkyPainter.paint(part, g: &g, w: size.width, h: size.height, t: t)
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

enum SkyPainter {
    private static func c(_ hex: UInt32, _ o: Double = 1) -> Color { Color(hex: hex).opacity(o) }

    private static func sky(_ g: inout GraphicsContext, _ w: Double, _ h: Double, _ stops: [(Double, UInt32)]) {
        let grad = Gradient(stops: stops.map { .init(color: c($0.1), location: $0.0) })
        g.fill(Path(CGRect(x: 0, y: 0, width: w, height: h)), with: .linearGradient(grad, startPoint: .zero, endPoint: CGPoint(x: 0, y: h)))
    }
    private static func circle(_ x: Double, _ y: Double, _ r: Double) -> Path { Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)) }
    private static func sun(_ g: inout GraphicsContext, _ x: Double, _ y: Double, _ r: Double, _ col: UInt32, _ glow: UInt32) {
        var gg = g
        gg.addFilter(.blur(radius: 18))
        gg.fill(circle(x, y, r * 1.5), with: .color(c(glow, 0.55)))
        g.fill(circle(x, y, r), with: .color(c(col)))
    }
    private static func hills(_ g: inout GraphicsContext, _ w: Double, _ h: Double, _ col: UInt32, base: Double, amp: Double, ph: Double) {
        var p = Path(); p.move(to: CGPoint(x: 0, y: h))
        stride(from: 0.0, through: w, by: 8).forEach { x in p.addLine(to: CGPoint(x: x, y: h * base + sin(x / w * .pi * 2.4 + ph) * amp)) }
        p.addLine(to: CGPoint(x: w, y: h)); p.closeSubpath()
        g.fill(p, with: .color(c(col)))
    }
    private static func cloud(_ g: inout GraphicsContext, _ x: Double, _ y: Double, _ s: Double, _ a: Double) {
        for (dx, dy, r) in [(0.0, 0.0, 1.0), (0.9, -0.35, 0.8), (1.7, 0.0, 0.9), (0.9, 0.15, 0.9)] {
            g.fill(circle(x + dx * 20 * s, y + dy * 20 * s, 22 * s * r), with: .color(.white.opacity(a)))
        }
    }
    private static func bird(_ g: inout GraphicsContext, _ x: Double, _ y: Double, _ s: Double, _ t: Double) {
        let f = sin(t * 6) * 4 * s
        var p = Path()
        p.move(to: CGPoint(x: x - 8 * s, y: y - f))
        p.addQuadCurve(to: CGPoint(x: x, y: y), control: CGPoint(x: x - 4 * s, y: y - 4 * s))
        p.addQuadCurve(to: CGPoint(x: x + 8 * s, y: y - f), control: CGPoint(x: x + 4 * s, y: y - 4 * s))
        g.stroke(p, with: .color(c(0x3C3C46, 0.6)), lineWidth: 1.6)
    }

    static func paint(_ part: DayPart, g: inout GraphicsContext, w: Double, h: Double, t: Double) {
        // The scene sits at the top (behind the greeting and title); the list covers the rest.
        let sh = min(h, 420.0)
        switch part {
        case .morning:
            sky(&g, w, h, [(0, 0xFFD9B8), (0.25, 0xFFE9D6), (0.5, 0xFFF6EC), (1, 0xF6F1EC)])
            let rise = (sin(t * 0.15) + 1) / 2
            sun(&g, w * 0.78, sh * (0.62 - 0.12 * rise), 34, 0xFFB35C, 0xFFAA50)
            hills(&g, w, sh, 0xF6CFA6, base: 0.72, amp: 12, ph: 0)
            hills(&g, w, sh, 0xEEC49B, base: 0.8, amp: 9, ph: 2)
            g.fill(Path(CGRect(x: 0, y: sh * 0.86, width: w, height: h)), with: .color(c(0xEEC49B)))
            bird(&g, w * 0.3 + sin(t * 0.3) * 20, sh * 0.3, 1, t)
            bird(&g, w * 0.38 + sin(t * 0.3) * 20, sh * 0.27, 0.8, t + 1)
        case .afternoon:
            sky(&g, w, h, [(0, 0x7CC0FF), (0.3, 0xB9DCFF), (0.6, 0xE6F2FF), (1, 0xF0F6FF)])
            sun(&g, w * 0.82, sh * 0.14, 26, 0xFFF3B0, 0xFFF0AA)
            for i in 0..<4 {
                let x = (t * 12 + Double(i) * 130).truncatingRemainder(dividingBy: w + 200) - 100
                cloud(&g, x, sh * (0.12 + Double(i) * 0.07), 0.9 - Double(i) * 0.1, 0.85)
            }
        case .evening:
            sky(&g, w, h, [(0, 0x3B2A6B), (0.2, 0xC4577E), (0.38, 0xFF9E5E), (0.55, 0xFFCF8A), (1, 0x5A3560)])
            let set = (sin(t * 0.12) + 1) / 2
            sun(&g, w * 0.5, sh * (0.64 + 0.06 * set), 40, 0xFFB15E, 0xFF8C3C)
            hills(&g, w, sh, 0x5A3560, base: 0.78, amp: 10, ph: 1)
            g.fill(Path(CGRect(x: 0, y: sh * 0.86, width: w, height: h)), with: .color(c(0x5A3560)))
            for i in 0..<14 {
                let a = (sin(t * 2 + Double(i)) + 1) / 2 * 0.6
                g.fill(Path(CGRect(x: Double(i * 67).truncatingRemainder(dividingBy: w), y: Double(i * 29).truncatingRemainder(dividingBy: sh * 0.3), width: 2, height: 2)), with: .color(.white.opacity(a)))
            }
        case .night:
            sky(&g, w, h, [(0, 0x060A1F), (0.4, 0x101A3D), (1, 0x0B1026)])
            for i in 0..<70 {
                let a = 0.3 + (sin(t * 1.5 + Double(i) * 1.7) + 1) / 2 * 0.7
                let x = (Double(i) * 97.3).truncatingRemainder(dividingBy: w), y = (Double(i) * 53.7).truncatingRemainder(dividingBy: sh * 0.9)
                g.fill(circle(x, y, i % 5 == 0 ? 1.6 : 0.9), with: .color(.white.opacity(a)))
            }
            sun(&g, w * 0.8, sh * 0.12, 20, 0xF4F1DC, 0xF0F0DC)
            g.fill(circle(w * 0.8 + 8, sh * 0.12 - 5, 18), with: .color(c(0x101A3D)))
            let sx = (t * 80).truncatingRemainder(dividingBy: w * 3)
            if sx < w {
                var p = Path(); p.move(to: CGPoint(x: sx, y: sh * 0.2 + sx * 0.15)); p.addLine(to: CGPoint(x: sx - 40, y: sh * 0.2 + (sx - 40) * 0.15))
                g.stroke(p, with: .color(.white.opacity(0.7)), lineWidth: 1.5)
            }
        }
    }
}

/// Settings switches (both on by default).
enum SkySettings {
    static let backgroundKey = "chatlist.sky"
    static let nightDarkKey = "appearance.nightDark"
}
