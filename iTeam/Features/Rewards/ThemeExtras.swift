import SwiftUI

/// Themes 22–28 (drawn in code, same as Android — see design/chat-card-themes.md).
enum ThemeExtras {
    private static func c(_ hex: UInt32, _ o: Double = 1) -> Color { Color(hex: hex).opacity(o) }
    private static func dot(_ x: Double, _ y: Double, _ r: Double) -> Path { Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)) }
    private static func oval(_ x: Double, _ y: Double, _ rx: Double, _ ry: Double, _ rot: Double = 0) -> Path {
        Path(ellipseIn: CGRect(x: -rx, y: -ry, width: rx * 2, height: ry * 2))
            .applying(CGAffineTransform(rotationAngle: rot)).applying(CGAffineTransform(translationX: x, y: y))
    }
    private static func cloud(_ g: inout GraphicsContext, _ x: Double, _ y: Double, _ s: Double) {
        for (dx, dy, r) in [(0.0, 0.0, 1.0), (0.9, -0.35, 0.8), (1.7, 0.0, 0.9), (0.9, 0.15, 0.9)] {
            g.fill(dot(x + dx * 20 * s, y + dy * 20 * s, 22 * s * r), with: .color(.white.opacity(0.95)))
        }
    }

    static func paint(_ p: RewardTheme.Part, _ g: inout GraphicsContext, _ w: Double, _ h: Double, _ t: Double) {
        switch p {
        case .rainbow:
            let cols: [UInt32] = [0xFF6B6B, 0xFFA94D, 0xFFD43B, 0x69DB7C, 0x4DABF7, 0x748FFC, 0xB197FC]
            let cx = w * 0.62, cy = h * 1.15, sh = sin(t) * 0.03
            for (i, col) in cols.enumerated() {
                var a = Path()
                a.addArc(center: .init(x: cx, y: cy), radius: h * 0.95 - Double(i) * 5, startAngle: .radians(.pi * (1.05 + sh)), endAngle: .radians(.pi * (1.95 + sh)), clockwise: false)
                g.stroke(a, with: .color(c(col)), lineWidth: 5)
            }
            cloud(&g, w * 0.32, h * 0.85, 0.55); cloud(&g, w * 0.85, h * 0.88, 0.5)
        case .unicorn:
            for i in 0..<10 {
                let a = (sin(t * 2 + Double(i)) + 1) / 2
                g.fill(dot(Double((i * 37) % 200) / 200 * w, Double((i * 23) % 60) / 60 * h + 4, 1.6), with: .color(c(0xFFD75A, a)))
            }
            let x = w * 0.7, y = h * 0.58 + sin(t * 2) * 2
            for path in [oval(x, y, 17, 13, -0.3), oval(x + 14, y + 8, 9, 7, 0.2)] {
                g.fill(path, with: .color(.white)); g.stroke(path, with: .color(c(0xD9CFEE)), lineWidth: 1.2)
            }
            var horn = Path(); horn.move(to: .init(x: x + 2, y: y - 12)); horn.addLine(to: .init(x: x + 10, y: y - 34)); horn.addLine(to: .init(x: x + 10, y: y - 11)); horn.closeSubpath()
            g.fill(horn, with: .color(c(0xFFD166)))
            for (i, col) in [UInt32(0xFF8FAB), 0xA78BFA, 0x7DD3FC].enumerated() {
                g.fill(oval(x - 12 - Double(i) * 3, y - 6 + Double(i) * 7, 7, 5, 0.8), with: .color(c(col)))
            }
            g.fill(dot(x + 6, y - 1, 1.8), with: .color(c(0x333333)))
        case .dino:
            var hill = Path(); hill.move(to: .init(x: 0, y: h)); hill.addLine(to: .init(x: 0, y: h * 0.82))
            stride(from: 0.0, through: w, by: 8).forEach { xx in hill.addLine(to: .init(x: xx, y: h * 0.82 + sin(xx / w * 7.5) * 4)) }
            hill.addLine(to: .init(x: w, y: h)); g.fill(hill, with: .color(c(0xC8E6A0)))
            let x = w * 0.35 + (t * 14).truncatingRemainder(dividingBy: w * 0.5), y = h * 0.62, b = sin(t * 6) * 1.5
            let green = c(0x69B34C)
            g.fill(oval(x, y + b, 20, 11), with: .color(green))
            var neck = Path(); neck.move(to: .init(x: x + 12, y: y - 4 + b)); neck.addQuadCurve(to: .init(x: x + 30, y: y - 28 + b), control: .init(x: x + 22, y: y - 26))
            neck.addLine(to: .init(x: x + 33, y: y - 24 + b)); neck.addQuadCurve(to: .init(x: x + 18, y: y + 2 + b), control: .init(x: x + 24, y: y - 20)); neck.closeSubpath()
            g.fill(neck, with: .color(green))
            var tail = Path(); tail.move(to: .init(x: x - 18, y: y + b)); tail.addQuadCurve(to: .init(x: x - 40, y: y + 10), control: .init(x: x - 34, y: y + 4))
            tail.addLine(to: .init(x: x - 16, y: y + 6 + b)); tail.closeSubpath(); g.fill(tail, with: .color(green))
            for (i, dx) in [-10.0, -2, 6, 12].enumerated() {
                let len = 10 + (i % 2 == 1 ? sin(t * 6) : -sin(t * 6)) * 2
                g.fill(Path(CGRect(x: x + dx, y: y + 8 + b, width: 4, height: len)), with: .color(green))
            }
            g.fill(dot(x + 30, y - 26 + b, 1.6), with: .color(.white))
            for i in 0..<3 {
                var tr = Path(); let bx = w * 0.9 - Double(i) * 10
                tr.move(to: .init(x: bx, y: h * 0.86)); tr.addLine(to: .init(x: bx + 2, y: h * 0.55)); tr.addLine(to: .init(x: bx + 4, y: h * 0.86)); tr.closeSubpath()
                g.fill(tr, with: .color(c(0x2F7A2F)))
            }
        case .tiger:
            for i in 0..<9 {
                var blade = Path(); let bx = w * 0.35 + Double(i) * 16
                blade.move(to: .init(x: bx, y: h)); blade.addQuadCurve(to: .init(x: bx + 5, y: h * 0.35), control: .init(x: bx + sin(t + Double(i)) * 6, y: h * 0.55))
                blade.addLine(to: .init(x: bx + 8, y: h)); blade.closeSubpath()
                g.fill(blade, with: .color(c(0x4F9D5A)))
            }
            let x = w * 0.74, y = h * 0.55, blink = sin(t * 1.3) > 0.97
            let orange = c(0xF08C2E), ink = c(0x2B2B2B)
            g.fill(dot(x, y, 22), with: .color(orange)); g.fill(dot(x - 16, y - 17, 7), with: .color(orange)); g.fill(dot(x + 16, y - 17, 7), with: .color(orange))
            g.fill(oval(x, y + 9, 12, 8), with: .color(.white))
            for (dx, dy) in [(-14.0, -6.0), (14, -6), (-17, 3), (17, 3)] {
                var s = Path(); s.move(to: .init(x: x + dx, y: y + dy - 4)); s.addLine(to: .init(x: x + dx * 0.6, y: y + dy)); g.stroke(s, with: .color(ink), lineWidth: 2.2)
            }
            var m = Path(); m.move(to: .init(x: x - 4, y: y - 20)); m.addLine(to: .init(x: x, y: y - 12)); m.addLine(to: .init(x: x + 4, y: y - 20)); g.stroke(m, with: .color(ink), lineWidth: 2.2)
            if blink {
                g.fill(Path(CGRect(x: x - 9, y: y - 4, width: 6, height: 1.5)), with: .color(ink)); g.fill(Path(CGRect(x: x + 3, y: y - 4, width: 6, height: 1.5)), with: .color(ink))
            } else { g.fill(dot(x - 6, y - 3, 2.5), with: .color(ink)); g.fill(dot(x + 6, y - 3, 2.5), with: .color(ink)) }
            g.fill(dot(x, y + 5, 2.5), with: .color(ink))
        case .elephant:
            g.fill(Path(CGRect(x: 0, y: h * 0.82, width: w, height: h)), with: .color(c(0xE9D9B8)))
            let x = w * 0.68, y = h * 0.58, grey = c(0x9AA3B2), sw = sin(t * 1.8) * 8
            g.fill(oval(x, y, 26, 17), with: .color(grey)); g.fill(dot(x + 24, y - 8, 13), with: .color(grey))
            g.fill(oval(x + 18, y - 8, 8, 11), with: .color(c(0xB5BDCA)))
            var trunk = Path(); trunk.move(to: .init(x: x + 34, y: y - 4)); trunk.addQuadCurve(to: .init(x: x + 36 + sw, y: y + 18), control: .init(x: x + 40 + sw * 0.3, y: y + 10))
            g.stroke(trunk, with: .color(grey), style: StrokeStyle(lineWidth: 6, lineCap: .round))
            for dx in [-16.0, -6, 8, 18] { g.fill(Path(CGRect(x: x + dx, y: y + 10, width: 7, height: 14)), with: .color(grey)) }
            g.fill(dot(x + 28, y - 11, 1.8), with: .color(c(0x333333)))
            for i in 0..<4 {
                let p = (t * 0.5 + Double(i) * 0.25).truncatingRemainder(dividingBy: 1)
                g.fill(dot(x + 36 + sw + p * 18, y + 18 - p * 30, 2.5), with: .color(c(0x7DC8FF, 1 - p)))
            }
        case .tiranga:
            // India's flag, drawn correctly (saffron, white, green, 24-spoke Ashoka Chakra) with nothing over it.
            let x0 = w * 0.48, fw = w * 0.42, fh = h * 0.6, y0 = h * 0.18
            g.fill(Path(CGRect(x: x0 - 3, y: y0 - 4, width: 3, height: h * 0.8)), with: .color(c(0x8A8F99)))
            func wave(_ i: Int) -> Double { sin(t * 3 - Double(i) * 0.35) * 3 * Double(i) / 20 }
            for (k, col) in [UInt32(0xFF9933), 0xFFFFFF, 0x138808].enumerated() {
                var band = Path()
                for i in 0...20 { let xx = x0 + fw * Double(i) / 20, yy = y0 + fh * Double(k) / 3 + wave(i); i == 0 ? band.move(to: .init(x: xx, y: yy)) : band.addLine(to: .init(x: xx, y: yy)) }
                for i in stride(from: 20, through: 0, by: -1) { band.addLine(to: .init(x: x0 + fw * Double(i) / 20, y: y0 + fh * Double(k + 1) / 3 + wave(i))) }
                band.closeSubpath(); g.fill(band, with: .color(c(col)))
            }
            let cx = x0 + fw / 2, cy = y0 + fh / 2 + sin(t * 3 - 3.5) * 1.5, r = fh / 6 * 0.9
            g.stroke(dot(cx, cy, r), with: .color(c(0x000080)), lineWidth: 1)
            for i in 0..<24 {
                let a = Double(i) / 24 * .pi * 2
                var s = Path(); s.move(to: .init(x: cx, y: cy)); s.addLine(to: .init(x: cx + cos(a) * r, y: cy + sin(a) * r))
                g.stroke(s, with: .color(c(0x000080)), lineWidth: 0.6)
            }
        case .birthday:
            let conf: [UInt32] = [0xFF6B6B, 0xFFD43B, 0x4DABF7, 0x69DB7C, 0xB197FC]
            for i in 0..<14 {
                let y = (t * 30 + Double(i) * 23).truncatingRemainder(dividingBy: h + 10) - 5
                var gg = g
                gg.translateBy(x: w * 0.4 + Double((i * 31) % 120) / 120 * w * 0.6, y: y); gg.rotate(by: .radians(t * 3 + Double(i)))
                gg.fill(Path(CGRect(x: -2, y: -1, width: 4, height: 2.5)), with: .color(c(conf[i % 5])))
            }
            let x = w * 0.72, y = h * 0.62
            g.fill(Path(CGRect(x: x - 22, y: y, width: 44, height: 18)), with: .color(c(0xF8C8DC)))
            g.fill(Path(CGRect(x: x - 22, y: y, width: 44, height: 4)), with: .color(.white))
            g.fill(Path(CGRect(x: x - 16, y: y - 12, width: 32, height: 12)), with: .color(c(0xFFE3EC)))
            for (i, dx) in [-8.0, 0, 8].enumerated() {
                g.fill(Path(CGRect(x: x + dx - 1, y: y - 20, width: 2, height: 8)), with: .color(c(0x74C0FC)))
                let f = 1 + sin(t * 12 + Double(i)) * 0.25
                g.fill(oval(x + dx, y - 23, 2 * f, 3.5 * f), with: .color(c(0xFFB703)))
            }
            for (i, (col, k)) in [(UInt32(0xFF8FAB), 0.45), (0x74C0FC, 0.92)].enumerated() {
                let bx = w * k, by = h * 0.32 + sin(t * 1.5 + Double(i)) * 4
                g.fill(oval(bx, by, 8, 10), with: .color(c(col)))
                var str = Path(); str.move(to: .init(x: bx, y: by + 10)); str.addQuadCurve(to: .init(x: bx, y: by + 34), control: .init(x: bx - 4, y: by + 22))
                g.stroke(str, with: .color(c(0xAAAAAA)), lineWidth: 0.8)
            }
        case .peacock:
            // Deep teal → royal blue, feathers sway across the whole tile, the eyes shimmer.
            g.fill(Path(CGRect(x: 0, y: 0, width: w, height: h)), with: .linearGradient(Gradient(colors: [c(0x0B4F4A), c(0x0E6B6B), c(0x1D3F8F)]),
                                                                                            startPoint: .zero, endPoint: CGPoint(x: w, y: h)))
            let n = max(7, Int(w / 34))
            for i in 0..<n {
                let bx = w * (0.04 + Double(i) / Double(n) * 0.96), sw = sin(t * 1.3 + Double(i)) * 6
                var stem = Path(); stem.move(to: .init(x: bx, y: h + 4))
                stem.addQuadCurve(to: .init(x: bx + sw * 1.5, y: h * 0.3), control: .init(x: bx + sw, y: h * 0.6))
                g.stroke(stem, with: .color(c(0x97C459, 0.7)), lineWidth: 1.2)
                let ex = bx + sw * 1.5, ey = h * 0.3, p = 0.75 + 0.25 * sin(t * 2 + Double(i))
                g.fill(oval(ex, ey, 9, 12), with: .color(c(0x1D9E75, 0.9)))
                g.fill(oval(ex, ey + 1, 6, 8), with: .color(c(0xEF9F27, p)))
                g.fill(oval(ex, ey + 2, 3.2, 4.2), with: .color(c(0x173D8F)))
                g.fill(dot(ex - 1, ey, 1.1), with: .color(.white.opacity(p * 0.8)))
            }
        default: break
        }
    }
}

/// My birthday (month and day only are shared, so others see the birthday card on the day).
enum Birthday {
    static let key = "profile.birthday"
    static var date: Date? {
        get { UserDefaults.standard.object(forKey: key) as? Date }
        set { UserDefaults.standard.set(newValue, forKey: key) }
    }
    /// "MM-dd", or "" when not set.
    static func monthDay(_ d: Date?) -> String {
        guard let d else { return "" }
        let c = Calendar.current.dateComponents([.month, .day], from: d)
        return String(format: "%02d-%02d", c.month ?? 0, c.day ?? 0)
    }
    static var today: String { monthDay(.now) }
    static var age: Int? { date.flatMap { Calendar.current.dateComponents([.year], from: $0, to: .now).year } }
}

/// Reward themes may become a paid add-on later. Off for now: every theme unlocks with shares as today.
enum ThemesPlan {
    /// Flip to true (in a later version) to sell premium themes (id > 20) as a subscription.
    static let paid = false
    static let productID = "com.jondhale.iteam.themes.monthly"
}
