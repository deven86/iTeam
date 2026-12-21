import StoreKit
import SwiftUI

// MARK: - Paid chat themes (buy once, yours forever). Same drawings on Android (PaidThemes.kt).

/// Price tier of a paid theme. Prices are set in App Store Connect; these are only the fallback labels.
enum ThemeTier: String, CaseIterable {
    case simple, premium, diamond, signature
    var title: String { switch self { case .simple: "Simple"; case .premium: "Premium"; case .diamond: "Diamond"; case .signature: "Signature (new)" } }
    var fallbackPrice: String { switch self { case .simple: "₹49"; case .premium: "₹99"; case .diamond: "₹499"; case .signature: "₹300" } }
    /// Premium and Diamond are the luxury looks: gold frame and gold title.
    var luxury: Bool { self != .simple }
}

extension RewardTheme {
    /// Paid themes. IDs from 101 so they never clash with the reward themes.
    static let paid: [RewardTheme] = [
        .init(id: 101, name: "Moonlit Lake", unlockAt: .max, sky: 0x46598F, ground: 0x34497E, parts: [.lux("moonlake")], tier: .simple, slug: "moonlake"),
        .init(id: 102, name: "Marine Drive Night", unlockAt: .max, sky: 0x0E1440, ground: 0x141E4A, parts: [.lux("marinedrive")], tier: .simple, slug: "marinedrive"),
        .init(id: 103, name: "Tea Garden Hills", unlockAt: .max, sky: 0xE3F5D8, ground: 0x78B464, parts: [.lux("teagarden")], tier: .simple, slug: "teagarden"),
        .init(id: 104, name: "Origami Cranes", unlockAt: .max, sky: 0xFAF0EB, ground: 0xF2DCE6, parts: [.lux("origami")], tier: .simple, slug: "origami"),
        .init(id: 105, name: "Black Marble & Gold", unlockAt: .max, sky: 0x0A0A0C, ground: 0x18181C, parts: [.lux("marble")], tier: .premium, slug: "marble"),
        .init(id: 106, name: "Private Jet Sunset", unlockAt: .max, sky: 0x2A1E17, ground: 0x0E0A08, parts: [.lux("jetsunset")], tier: .premium, slug: "jetsunset"),
        .init(id: 107, name: "Champagne Toast", unlockAt: .max, sky: 0x261A0C, ground: 0x080604, parts: [.lux("champagne")], tier: .premium, slug: "champagne"),
        .init(id: 108, name: "Midnight Yacht", unlockAt: .max, sky: 0x060A1C, ground: 0x050C1E, parts: [.lux("yacht")], tier: .premium, slug: "yacht"),
        .init(id: 109, name: "Emerald Baguette", unlockAt: .max, sky: 0x0A3A2C, ground: 0x041A14, parts: [.lux("emerald")], tier: .diamond, slug: "emerald"),
        .init(id: 110, name: "Diamond Solitaire", unlockAt: .max, sky: 0x19203A, ground: 0x0A0C19, parts: [.lux("diamond")], tier: .diamond, slug: "diamond"),
        .init(id: 111, name: "Ruby Heart", unlockAt: .max, sky: 0x32050F, ground: 0x190008, parts: [.lux("ruby")], tier: .diamond, slug: "ruby"),
        .init(id: 112, name: "24K Gold Bars", unlockAt: .max, sky: 0x46320A, ground: 0x1E1605, parts: [.lux("goldbars")], tier: .diamond, slug: "goldbars"),
    ] + SceneSpecs.boxes.enumerated().map { i, b in
        // Signature themes (Dec 2026), ₹300 each — drawn by ScenePainter.
        RewardTheme(id: 201 + i, name: b.name, unlockAt: .max, sky: SceneSpecs.first(b.layers, 1), ground: SceneSpecs.first(b.layers, 2), parts: [.lux(b.slug)], tier: .signature, slug: b.slug)
    }
    var isPaid: Bool { tier != nil }
    /// Non-consumable in-app purchase, e.g. com.jondhale.iteam.theme.marble
    var productID: String? { slug.map { "com.jondhale.iteam.theme." + $0 } }
    static var paidProductIDs: [String] { paid.compactMap(\.productID) }
}

/// Light-weight Canvas drawings for the paid themes. Everything is in fractions of the card so it fills any size.
enum LuxPainter {
    private static func c(_ hex: UInt32, _ o: Double = 1) -> Color { Color(hex: hex).opacity(o) }
    private static func dot(_ x: Double, _ y: Double, _ r: Double) -> Path { Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)) }
    private static func poly(_ pts: [(Double, Double)]) -> Path {
        var p = Path(); p.move(to: .init(x: pts[0].0, y: pts[0].1)); pts.dropFirst().forEach { p.addLine(to: .init(x: $0.0, y: $0.1)) }; p.closeSubpath(); return p
    }
    static let gold: [Color] = [0xB8862B, 0xF5D78C, 0xC99A3E, 0xFFF0B8, 0xB8862B].map { Color(hex: $0) }
    private static func vgrad(_ g: inout GraphicsContext, _ w: Double, _ h: Double, _ a: UInt32, _ b: UInt32) {
        g.fill(Path(CGRect(x: 0, y: 0, width: w, height: h)), with: .linearGradient(Gradient(colors: [c(a), c(b)]), startPoint: .zero, endPoint: .init(x: 0, y: h)))
    }
    private static func glow(_ g: inout GraphicsContext, _ x: Double, _ y: Double, _ r: Double, _ col: UInt32, _ a: Double) {
        g.fill(dot(x, y, r), with: .radialGradient(Gradient(colors: [c(col, a), c(col, 0)]), center: .init(x: x, y: y), startRadius: 0, endRadius: r))
    }
    /// A twinkling four-point sparkle.
    private static func sparkle(_ g: inout GraphicsContext, _ x: Double, _ y: Double, _ r: Double, _ a: Double) {
        let p = poly([(x, y - r), (x + r * 0.22, y - r * 0.22), (x + r, y), (x + r * 0.22, y + r * 0.22), (x, y + r), (x - r * 0.22, y + r * 0.22), (x - r, y), (x - r * 0.22, y - r * 0.22)])
        g.fill(p, with: .color(.white.opacity(a)))
    }
    private static func sparkles(_ g: inout GraphicsContext, _ w: Double, _ h: Double, _ t: Double, _ k: Double, n: Int = 9) {
        for i in 0..<n {
            let x = w * (0.52 + Double((i * 41) % 46) / 100), y = h * (0.1 + Double((i * 29) % 80) / 100)
            let a = max(0, sin(t * 2.2 + Double(i) * 1.7))
            sparkle(&g, x, y, (3 + Double(i % 3) * 1.5) * k, a)
        }
    }
    /// Deterministic random numbers so the marble looks the same on every phone and every frame.
    /// Marble veins are worked out once per size and layer, then reused for every frame and every tile.
    nonisolated(unsafe) private static var veinCache: [String: Path] = [:]
    private static func marbleVeins(_ w: Double, _ h: Double, _ layer: Int) -> Path {
        let key = "\(Int(w))x\(Int(h))#\(layer)"
        if let p = veinCache[key] { return p }
        let k = h / 100, n = [9, 8, 6, 5][layer]
        var r = Rand(s: UInt64(11 + layer))
        var all = Path()
        for _ in 0..<n {
            var x = -0.1 * w + r.next() * w * 0.6, y = r.next() * h, ang = r.next() - 0.55
            all.move(to: .init(x: x, y: y))
            for _ in 0..<40 { ang += (r.next() - 0.5) * 0.7; x += 9 * k * cos(ang) * (w / h > 3 ? 1.6 : 1); y += 9 * k * sin(ang); all.addLine(to: .init(x: x, y: y)) }
        }
        if veinCache.count > 64 { veinCache.removeAll() }
        veinCache[key] = all
        return all
    }
    private struct Rand { var s: UInt64; mutating func next() -> Double { s = s &* 6364136223846793005 &+ 1442695040888963407; return Double((s >> 33) % 10_000) / 10_000 } }

    static func paint(_ name: String, _ g: inout GraphicsContext, _ w: Double, _ h: Double, _ t: Double) {
        let k = h / 100
        switch name {
        case "moonlake":
            vgrad(&g, w, h, 0x46598F, 0x9DB0D8)
            let mx = w * 0.8, my = h * 0.3
            glow(&g, mx, my, 34 * k, 0xFFFFF0, 0.45)
            g.fill(dot(mx, my, 11 * k), with: .color(c(0xFAFAEB)))
            g.fill(poly([(w * 0.3, h * 0.74), (w * 0.55, h * 0.36), (w * 0.75, h * 0.74)]), with: .color(c(0x283768)))
            g.fill(poly([(w * 0.6, h * 0.74), (w * 0.8, h * 0.48), (w * 1.02, h * 0.74)]), with: .color(c(0x37467E)))
            g.fill(Path(CGRect(x: 0, y: h * 0.74, width: w, height: h * 0.26)), with: .color(c(0x34497E)))
            for i in 0..<5 {
                let y = h * (0.79 + Double(i) * 0.04), half = (9 - Double(i)) * k * (1 + 0.25 * sin(t * 1.5 + Double(i)))
                g.fill(Path(CGRect(x: mx - half, y: y, width: half * 2, height: 1.6 * k)), with: .color(c(0xF0F0E1, 0.8 - Double(i) * 0.12)))
            }
        case "marinedrive":
            vgrad(&g, w, h, 0x0E1440, 0x2A2C6E)
            for i in 0..<10 { let a = 0.3 + 0.7 * max(0, sin(t * 1.5 + Double(i))); g.fill(dot(w * (0.3 + Double((i * 37) % 70) / 100), h * (0.08 + Double((i * 17) % 30) / 100), 1.1 * k), with: .color(.white.opacity(a))) }
            glow(&g, w * 0.72, h * 0.6, 40 * k, 0xFFC85A, 0.22)
            for i in 0..<44 {
                let s = Double(i) / 43, x = w * (0.32 + 0.68 * s), y = h * 0.8 - h * 0.3 * sin(s * .pi * 0.92)
                let a = 0.65 + 0.35 * sin(t * 3 + Double(i) * 0.7)
                g.fill(dot(x, y, 1.7 * k), with: .color(c(0xFFDC78, a)))
            }
            g.fill(Path(CGRect(x: 0, y: h * 0.84, width: w, height: h * 0.16)), with: .color(c(0x141E4A)))
            for i in 0..<14 { let x = w * (0.32 + Double(i) * 0.05) + sin(t + Double(i)) * 2 * k; g.fill(Path(CGRect(x: x, y: h * 0.9, width: 8 * k, height: 1.4 * k)), with: .color(c(0xFFD278, 0.6))) }
        case "teagarden":
            vgrad(&g, w, h, 0xE3F5D8, 0xBFE3AE)
            g.fill(dot(w * 0.85, h * 0.2, 10 * k), with: .color(c(0xFFF6D2)))
            for (j, col) in [UInt32(0x78B464), 0x5AA050, 0x3C823C].enumerated() {
                let top = h * (0.45 + Double(j) * 0.16)
                var hill = Path(); hill.move(to: .init(x: 0, y: h)); hill.addLine(to: .init(x: 0, y: top + 18 * k))
                hill.addQuadCurve(to: .init(x: w, y: top + 8 * k), control: .init(x: w * (0.45 + Double(j) * 0.15), y: top - 22 * k))
                hill.addLine(to: .init(x: w, y: h)); hill.closeSubpath()
                g.fill(hill, with: .color(c(col)))
                var x = w * 0.3 + Double(j) * 9 * k
                while x < w { var a = Path(); a.addArc(center: .init(x: x, y: top + 14 * k), radius: 5 * k, startAngle: .degrees(180), endAngle: .degrees(360), clockwise: false); g.stroke(a, with: .color(c(0x2D6E2D, 0.7)), lineWidth: 1.2 * k); x += 13 * k }
            }
        case "origami":
            vgrad(&g, w, h, 0xFAF0EB, 0xF2DCE6)
            for (i, (cx, cy, s, col)) in [(0.66, 0.42, 1.0, UInt32(0xEB5A6E)), (0.86, 0.66, 0.7, 0x5A8CDC), (0.82, 0.22, 0.5, 0xFAAA3C)].enumerated() {
                let x = w * cx, y = h * cy + sin(t * 1.4 + Double(i)) * 3 * k, z = 30 * k * s
                g.fill(poly([(x - z * 1.6, y), (x, y - z), (x + z * 1.8, y - z * 0.25), (x, y + z * 0.5)]), with: .color(c(col)))
                g.fill(poly([(x, y - z), (x + z * 0.5, y + z * 0.12), (x, y + z * 0.5)]), with: .color(c(col).opacity(0.7)))
                g.fill(poly([(x, y - z), (x + z * 0.5, y + z * 0.12), (x, y + z * 0.5)]), with: .color(.black.opacity(0.18)))
            }
        case "marble":
            vgrad(&g, w, h, 0x0A0A0C, 0x18181C)
            for (layer, (col, wd)) in [(UInt32(0x5A5A5F), 4.0), (0xC8C8CD, 1.2), (0xE6BE6E, 1.8), (0xFFE196, 0.8)].enumerated() {
                g.stroke(marbleVeins(w, h, layer), with: .color(c(col, layer == 0 ? 0.5 : 0.85)), lineWidth: wd * k)
            }
            // Slow gold shimmer sweeping across.
            let sx = (t * 0.25).truncatingRemainder(dividingBy: 1.6) - 0.3
            g.fill(Path(CGRect(x: 0, y: 0, width: w, height: h)), with: .linearGradient(Gradient(stops: [.init(color: .clear, location: 0), .init(color: c(0xFFE6A0, 0.18), location: 0.5), .init(color: .clear, location: 1)]),
                                                                             startPoint: .init(x: w * (sx - 0.15), y: 0), endPoint: .init(x: w * (sx + 0.15), y: h)))
        case "jetsunset":
            vgrad(&g, w, h, 0x2A1E17, 0x0E0A08)
            var grain = Path(), stitch = Path()
            var x = 0.0; while x < w { grain.addRect(CGRect(x: x, y: 0, width: 1, height: h)); x += 4 * k }
            for i in stride(from: 0.0, to: w, by: 10 * k) { stitch.addEllipse(in: CGRect(x: i - 0.9 * k, y: h * 0.86 - 0.9 * k, width: 1.8 * k, height: 1.8 * k)) }
            g.fill(grain, with: .color(c(0x3A2A20, 0.35))); g.fill(stitch, with: .color(c(0xC8A050, 0.8)))
            let ww = 52 * k, wh = 78 * k, cx = w * 0.8, cy = h * 0.5
            glow(&g, cx, cy, 70 * k, 0xFF9640, 0.4)
            let frame = Path(roundedRect: CGRect(x: cx - ww / 2 - 7 * k, y: cy - wh / 2 - 7 * k, width: ww + 14 * k, height: wh + 14 * k), cornerRadius: (ww + 14 * k) / 2)
            g.fill(frame, with: .linearGradient(Gradient(colors: gold), startPoint: .init(x: cx - ww, y: 0), endPoint: .init(x: cx + ww, y: h)))
            g.fill(Path(roundedRect: CGRect(x: cx - ww / 2 - 3 * k, y: cy - wh / 2 - 3 * k, width: ww + 6 * k, height: wh + 6 * k), cornerRadius: (ww + 6 * k) / 2), with: .color(c(0x281E19)))
            let win = Path(roundedRect: CGRect(x: cx - ww / 2, y: cy - wh / 2, width: ww, height: wh), cornerRadius: ww / 2)
            var gw = g; gw.clip(to: win)
            gw.fill(win, with: .linearGradient(Gradient(colors: [c(0xFF8C46), c(0xFFC88C)]), startPoint: .init(x: 0, y: cy - wh / 2), endPoint: .init(x: 0, y: cy + wh / 2)))
            gw.fill(dot(cx + 8 * k, cy + 8 * k, 9 * k), with: .color(c(0xFFF0C8)))
            for i in 0..<7 {
                let dx = (t * 4 * k + Double(i) * 17 * k).truncatingRemainder(dividingBy: ww + 40 * k) - 20 * k
                gw.fill(Path(ellipseIn: CGRect(x: cx - ww / 2 + dx, y: cy + wh * (0.12 + Double(i % 3) * 0.1), width: 26 * k, height: 10 * k)), with: .color(c(0xFFE1BE, 0.9)))
            }
        case "champagne":
            vgrad(&g, w, h, 0x261A0C, 0x080604)
            for i in 0..<14 {
                let x = w * Double((i * 53) % 100) / 100 + sin(t * 0.3 + Double(i)) * 4 * k, y = h * Double((i * 31) % 100) / 100
                glow(&g, x, y, (6 + Double(i % 4) * 3) * k, 0xFFC86E, 0.25 + 0.15 * sin(t + Double(i)))
            }
            for (j, tilt) in [(0, -0.12), (1, 0.12)] {
                let bx = w * (j == 0 ? 0.72 : 0.84), top = h * 0.12
                var gl = g; gl.translateBy(x: bx, y: h * 0.9); gl.rotate(by: .radians(tilt)); gl.translateBy(x: -bx, y: -h * 0.9)
                let bowl = poly([(bx - 9 * k, top), (bx + 9 * k, top), (bx + 7 * k, top + 42 * k), (bx - 7 * k, top + 42 * k)])
                gl.fill(bowl, with: .linearGradient(Gradient(colors: [c(0xFFF0C8, 0.75), c(0xF0B450, 0.85)]), startPoint: .init(x: 0, y: top), endPoint: .init(x: 0, y: top + 42 * k)))
                gl.fill(Path(CGRect(x: bx - 0.9 * k, y: top + 42 * k, width: 1.8 * k, height: 28 * k)), with: .color(c(0xF0E6D2, 0.85)))
                gl.fill(Path(ellipseIn: CGRect(x: bx - 9 * k, y: top + 69 * k, width: 18 * k, height: 4 * k)), with: .color(c(0xF0E6D2, 0.85)))
                for b in 0..<6 {
                    let rise = (t * 12 * k + Double(b) * 7 * k).truncatingRemainder(dividingBy: 38 * k)
                    gl.fill(dot(bx - 4 * k + Double((b * 3) % 8) * k, top + 40 * k - rise, 0.9 * k), with: .color(.white.opacity(0.9)))
                }
            }
        case "yacht":
            vgrad(&g, w, h, 0x060A1C, 0x0E1838)
            for i in 0..<16 { g.fill(dot(w * Double((i * 61) % 100) / 100, h * Double((i * 37) % 60) / 100, 0.8 * k), with: .color(.white.opacity(0.4 + 0.6 * max(0, sin(t * 1.3 + Double(i)))))) }
            let mx = w * 0.9, my = h * 0.22
            glow(&g, mx, my, 26 * k, 0xFFF0C8, 0.5); g.fill(dot(mx, my, 7 * k), with: .color(c(0xFFF8E1)))
            g.fill(Path(CGRect(x: 0, y: h * 0.72, width: w, height: h * 0.28)), with: .color(c(0x050C1E)))
            for i in 0..<6 { let half = (14 - Double(i) * 2) * k + sin(t * 2 + Double(i)) * 2 * k; g.fill(Path(CGRect(x: mx - half, y: h * (0.76 + Double(i) * 0.04), width: half * 2, height: 1.4 * k)), with: .color(c(0xDCC896, 0.7))) }
            let bob = sin(t * 1.2) * 1.5 * k, yx = w * 0.66, yy = h * 0.7 + bob
            g.fill(poly([(yx - 46 * k, yy), (yx + 46 * k, yy), (yx + 36 * k, yy + 10 * k), (yx - 38 * k, yy + 10 * k)]), with: .color(c(0xEBEBF0)))
            g.fill(Path(CGRect(x: yx - 46 * k, y: yy - 1 * k, width: 92 * k, height: 1.6 * k)), with: .color(c(0xC8AA64)))
            g.fill(poly([(yx - 30 * k, yy), (yx + 28 * k, yy), (yx + 20 * k, yy - 10 * k), (yx - 24 * k, yy - 10 * k)]), with: .color(c(0xE1E1E8)))
            g.fill(poly([(yx - 16 * k, yy - 10 * k), (yx + 14 * k, yy - 10 * k), (yx + 9 * k, yy - 18 * k), (yx - 12 * k, yy - 18 * k)]), with: .color(c(0xD7D7E1)))
            for i in 0..<7 { g.fill(Path(CGRect(x: yx - 26 * k + Double(i) * 7.5 * k, y: yy - 7 * k, width: 4 * k, height: 3 * k)), with: .color(c(0xFFC86E, 0.75 + 0.25 * sin(t * 3 + Double(i))))) }
            glow(&g, yx, yy + 6 * k, 30 * k, 0xFFBE5A, 0.2)
        case "emerald", "ruby", "diamond", "goldbars":
            gem(name, &g, w, h, t, k)
            sparkles(&g, w, h, t, k)
        default: break
        }
    }

    private static func gem(_ name: String, _ g: inout GraphicsContext, _ w: Double, _ h: Double, _ t: Double, _ k: Double) {
        let cx = w * 0.8, cy = h * 0.5
        switch name {
        case "emerald":
            vgrad(&g, w, h, 0x0A3A2C, 0x041A14)
            glow(&g, cx, cy, 60 * k, 0x28DC8C, 0.45)
            for i in 0..<12 { let a = Double(i) * .pi / 6 + t * 0.15; var p = Path(); p.move(to: .init(x: cx, y: cy)); p.addLine(to: .init(x: cx + cos(a) * 70 * k, y: cy + sin(a) * 70 * k)); g.stroke(p, with: .color(c(0x3CC88C, 0.35)), lineWidth: 0.8 * k) }
            let gw = 34 * k, gh = 44 * k, o = gw * 0.22
            let outer = [(cx - gw / 2 + o, cy - gh / 2), (cx + gw / 2 - o, cy - gh / 2), (cx + gw / 2, cy - gh / 2 + o), (cx + gw / 2, cy + gh / 2 - o), (cx + gw / 2 - o, cy + gh / 2), (cx - gw / 2 + o, cy + gh / 2), (cx - gw / 2, cy + gh / 2 - o), (cx - gw / 2, cy - gh / 2 + o)]
            g.fill(poly(outer), with: .color(c(0x0A6E3C)))
            let inner = outer.map { (cx + ($0.0 - cx) * 0.55, cy + ($0.1 - cy) * 0.55) }
            for i in 0..<8 { g.fill(poly([outer[i], outer[(i + 1) % 8], inner[(i + 1) % 8], inner[i]]), with: .color(c(i % 2 == 0 ? 0x78F0B4 : 0x1EAA64))) }
            g.fill(poly(inner), with: .color(c(0x1EAA64)))
            g.stroke(poly(inner), with: .color(c(0xB4FFDC, 0.8)), lineWidth: 0.8 * k)
        case "diamond":
            vgrad(&g, w, h, 0x19203A, 0x0A0C19)
            glow(&g, cx, cy, 55 * k, 0xB4DCFF, 0.5)
            let top = cy - 18 * k
            g.fill(poly([(cx - 26 * k, top + 10 * k), (cx - 14 * k, top), (cx + 14 * k, top), (cx + 26 * k, top + 10 * k)]), with: .color(c(0xD2EBFF)))
            g.fill(poly([(cx - 26 * k, top + 10 * k), (cx + 26 * k, top + 10 * k), (cx, top + 46 * k)]), with: .color(c(0x96C8F5)))
            for x in [-14.0, -5, 5, 14] { var p = Path(); p.move(to: .init(x: cx + x * k, y: top)); p.addLine(to: .init(x: cx, y: top + 46 * k)); g.stroke(p, with: .color(.white.opacity(0.7)), lineWidth: 0.6 * k) }
            var e = Path(); e.move(to: .init(x: cx - 26 * k, y: top + 10 * k)); e.addLine(to: .init(x: cx + 26 * k, y: top + 10 * k)); g.stroke(e, with: .color(.white), lineWidth: 1 * k)
            let flash = max(0, sin(t * 1.4)); glow(&g, cx - 8 * k, top + 6 * k, 10 * k, 0xFFFFFF, flash * 0.9)
        case "ruby":
            vgrad(&g, w, h, 0x32050F, 0x190008)
            glow(&g, cx, cy, 55 * k, 0xFF2850, 0.45)
            let r = 26 * k * (1 + 0.03 * sin(t * 2))
            g.fill(ThemePainter.heart(x: cx, y: cy + 4 * k, r: r), with: .color(c(0xC8143A)))
            g.fill(poly([(cx - r * 0.55, cy - r * 0.35), (cx, cy - r * 0.05), (cx, cy + r * 1.0)]), with: .color(c(0xF04664)))
            g.fill(poly([(cx + r * 0.55, cy - r * 0.35), (cx, cy - r * 0.05), (cx + r * 0.6, cy + r * 0.2)]), with: .color(c(0xFF7890)))
            g.fill(poly([(cx - r * 0.85, cy - r * 0.05), (cx - r * 0.55, cy - r * 0.35), (cx - r * 0.3, cy + r * 0.4)]), with: .color(c(0x8C0A28)))
        default: // goldbars
            vgrad(&g, w, h, 0x46320A, 0x1E1605)
            glow(&g, cx, cy, 60 * k, 0xFFC83C, 0.4)
            for (dx, dy) in [(-13.0, 10.0), (13.0, 10.0), (0.0, -8.0)] {
                let x = cx + dx * k, y = cy + dy * k, bw = 24 * k, bh = 13 * k
                g.fill(poly([(x - bw / 2, y), (x + bw / 2, y), (x + bw / 2 - 4 * k, y + bh), (x - bw / 2 + 4 * k, y + bh)]),
                       with: .linearGradient(Gradient(colors: gold), startPoint: .init(x: x - bw / 2, y: y), endPoint: .init(x: x + bw / 2, y: y + bh)))
                g.fill(poly([(x - bw / 2, y), (x + bw / 2, y), (x + bw / 2 - 3 * k, y - 4 * k), (x - bw / 2 + 3 * k, y - 4 * k)]), with: .color(c(0xFFEB9B)))
                g.draw(Text("24K").font(.system(size: 6 * k, weight: .heavy)).foregroundColor(c(0x8C5A0A)), at: .init(x: x, y: y + bh / 2))
            }
        }
    }
}

// MARK: - Buying

/// Selling themes is switched off for now: all 12 are free for everyone. Turn on to sell them with in-app purchases.
enum ThemeSale { static let on = true }

extension Store {
    /// The price Apple shows for this theme, or the tier's fallback label before the products load.
    func price(for th: RewardTheme) -> String {
        guard let id = th.productID else { return "" }
        return products[id]?.displayPrice ?? th.tier?.fallbackPrice ?? ""
    }
    /// Owns this paid theme: bought (or redeemed with an Apple offer code), the owner, or unlocked for testing in TestFlight.
    func ownsTheme(_ th: RewardTheme) -> Bool {
        guard let id = th.productID else { return false }
        // A free trial from Latest offers (from the person's own tap).
        if OfferTrial.on(th.slug) { return true }
        // Not on sale yet: shown as "Coming soon" (the owner can still use them).
        if !ThemeSale.on { return isOwner }
        if SceneSpecs.combos.contains(where: { $0.box == th.slug && active.contains(SceneSpecs.comboID($0.wall)) }) { return true }
        return isOwner || active.contains(id) || (isSandbox && testUnlocked.contains(id))
    }
    /// A new theme is only "on sale" once Apple returns its product; until then it shows as Coming soon.
    func onSale(_ th: RewardTheme) -> Bool {
        ThemeSale.on && (th.tier != .signature || products[th.productID ?? ""] != nil)
    }
    /// Premium backgrounds are shown once at least one is on sale (or to the owner).
    var wallsLive: Bool { isOwner || SceneSpecs.walls.contains { products[SceneSpecs.wallID($0.slug)] != nil } }
    /// 21 Dec 2026: the first Home screen theme is free for everyone on iPhone; the rest are bought.
    static var freeHomeSlug: String { SceneSpecs.walls.first?.slug ?? "" }
    func ownsHome(_ slug: String) -> Bool { slug == Self.freeHomeSlug || ownsWall(slug) }
    /// Owns this premium chat background: bought alone or in a combo, or the owner.
    func ownsWall(_ slug: String) -> Bool {
        isOwner || active.contains(SceneSpecs.wallID(slug)) || active.contains(SceneSpecs.comboID(slug))
            || (isSandbox && testUnlocked.contains(SceneSpecs.wallID(slug)))
    }
}

/// The "Premium themes" section of Rewards: price tags, buy, restore and Apple offer codes.
struct PaidThemesSection: View {
    @EnvironmentObject var engine: SyncEngine
    @ObservedObject private var store = Store.shared
    @ObservedObject private var rewards = Rewards.shared
    @State private var buying: Int?
    @State private var redeem = false
    @State private var restoring = false
    private let cols = [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)]

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 4) {
                Text(ThemeSale.on ? "Premium themes" : "Premium themes · Coming soon").font(.title3.bold())
                Text(ThemeSale.on ? "Buy once, yours forever — on all your devices. Everyone sees it on your chat card."
                                  : "Coming soon — these will be available to buy shortly.").font(.caption).foregroundStyle(.secondary)
            }
            ForEach(ThemeTier.allCases.filter { !visible($0).isEmpty }, id: \.self) { tier in
                Text(ThemeSale.on ? "\(tier.title) · \(tier.fallbackPrice)" : tier.title).font(.subheadline.weight(.bold))
                    .foregroundStyle(tier.luxury ? Color(hex: 0xC99A3E) : Color(hex: 0x2EA06E))
                LazyVGrid(columns: cols, spacing: 12) {
                    ForEach(visible(tier)) { th in tile(th) }
                }
            }
            if ThemeSale.on { HStack {
                Button(restoring ? "Restoring…" : "Restore purchases") {
                    restoring = true
                    Task { try? await AppStore.sync(); await store.refresh(); restoring = false }
                }
                Spacer()
                Button("Redeem code") { redeem = true }
            }
            .font(.subheadline) }
            if let e = store.lastError { Text(e).font(.caption).foregroundStyle(.red) }
        }
        .lookCard()
        .offerCodeRedemption(isPresented: $redeem) { _ in Task { await store.refresh() } }
        .task { if ThemeSale.on { await store.loadProducts() } }
    }

    /// New (Signature) themes stay hidden until Apple has their product, so nobody sees an empty "Coming soon" shelf.
    private func visible(_ tier: ThemeTier) -> [RewardTheme] {
        RewardTheme.paid.filter { $0.tier == tier && (tier != .signature || store.isOwner || store.products[$0.productID ?? ""] != nil) }
    }

    private func tile(_ th: RewardTheme) -> some View {
        let owned = store.ownsTheme(th), lux = th.tier?.luxury ?? false
        return Button {
            if owned {
                rewards.chosen = rewards.chosen == th.id ? 0 : th.id
                Haptics.success()
                Task { await rewards.publish(me: engine.me) }
            } else if store.onSale(th), let id = th.productID {
                buying = th.id
                Task {
                    await store.purchase(id)
                    if store.ownsTheme(th) { rewards.chosen = th.id; Haptics.big(); await rewards.publish(me: engine.me) }
                    buying = nil
                }
            }
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                ThemeScene(theme: th, animated: rewards.chosen == th.id)
                    .frame(height: 70)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay {
                        if lux {
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(LinearGradient(colors: LuxPainter.gold, startPoint: .topLeading, endPoint: .bottomTrailing), lineWidth: 2)
                        }
                    }
                    .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(rewards.chosen == th.id ? Color.accentColor : .clear, lineWidth: 2.5))
                    .overlay(alignment: .bottomLeading) {
                        Group {
                            if buying == th.id { ProgressView().controlSize(.mini).tint(.white) }
                            else if owned { Image(systemName: "checkmark.seal.fill") }
                            else { Text(store.onSale(th) ? store.price(for: th) : "Soon") }
                        }
                        .font(.caption.weight(.heavy))
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .foregroundStyle(lux ? Color(hex: 0xFFD778) : .white)
                        .background(Capsule().fill(lux ? Color(hex: 0x120E0A) : Color(hex: 0x2EA06E)))
                        .overlay(Capsule().stroke(lux ? Color(hex: 0xE1B95F) : .clear, lineWidth: 1.2))
                        .padding(6)
                    }
                Text(th.name).font(.caption.weight(.semibold)).lineLimit(1)
                    .foregroundStyle(lux ? Color(hex: 0xC99A3E) : .primary)
                Text(owned ? (rewards.chosen == th.id ? "On your card" : "Tap to use") : store.onSale(th) ? "Tap to buy · \(th.tier?.title ?? "")" : "Coming soon")
                    .font(.caption2).foregroundStyle(.secondary)
            }
        }
        .buttonStyle(.plain)
        .disabled(buying != nil || (!owned && !store.onSale(th)))
    }
}
