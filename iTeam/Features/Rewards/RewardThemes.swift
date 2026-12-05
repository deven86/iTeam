import CryptoKit
import SwiftUI

// MARK: - The reward themes (see design/chat-card-themes.md)

/// A reward theme: a small calm scene shown on the right of a person's chat card.
/// Unlocked by people who join iTeam with your reference code (owner, family and friends get all).
struct RewardTheme: Identifiable, Hashable {
    let id: Int
    let name: String
    let unlockAt: Int
    let sky: UInt32
    let ground: UInt32
    let parts: [Part]
    /// Paid themes only (PaidThemes.swift): price tier and the product slug.
    var tier: ThemeTier? = nil
    var slug: String? = nil

    enum Part: Hashable {
        case sun(UInt32), moon, stars, waves(UInt32), sand(UInt32), grass(UInt32), hills(UInt32), dunes(UInt32), mountains(UInt32)
        case palm, tree(UInt32), pines, dog, cat, camel, sailboat, birds, snow, petals, leaves, fireflies, balloons
        case lighthouse, rain, fish, bubbles, rocket, aurora, domes, hearts
        case rainbow, unicorn, dino, tiger, elephant, tiranga, birthday, peacock
        case lux(String)
    }

    /// Reward themes (unlocked by inviting). Paid themes are in `paid`; `all` is both.
    static let all: [RewardTheme] = base + paid
    static let base: [RewardTheme] = [
        .init(id: 1, name: "Tropical shore", unlockAt: 1, sky: 0xE6F1FB, ground: 0xFAEEDA, parts: [.sun(0xFAC775), .waves(0x85B7EB), .sand(0xFAEEDA), .palm]),
        .init(id: 2, name: "Morning meadow", unlockAt: 3, sky: 0xEAF3DE, ground: 0x97C459, parts: [.sun(0xFAC775), .hills(0xC0DD97), .grass(0x97C459), .tree(0x639922), .birds]),
        .init(id: 3, name: "Night lake", unlockAt: 5, sky: 0x26215C, ground: 0x534AB7, parts: [.stars, .moon, .mountains(0x3C3489), .waves(0x534AB7)]),
        .init(id: 4, name: "Garden friends", unlockAt: 8, sky: 0xEAF3DE, ground: 0x97C459, parts: [.grass(0x97C459), .tree(0x639922), .dog]),
        .init(id: 5, name: "Desert dusk", unlockAt: 10, sky: 0xF5C4B3, ground: 0xEF9F27, parts: [.sun(0xFAC775), .dunes(0xEF9F27), .camel]),
        .init(id: 6, name: "Ocean sail", unlockAt: 15, sky: 0xB5D4F4, ground: 0x378ADD, parts: [.sun(0xFAEEDA), .birds, .waves(0x378ADD), .sailboat]),
        .init(id: 7, name: "Snowy pines", unlockAt: 20, sky: 0xE6F1FB, ground: 0xFFFFFF, parts: [.mountains(0xB5D4F4), .sand(0xFFFFFF), .pines, .snow]),
        .init(id: 8, name: "Cherry blossom", unlockAt: 25, sky: 0xFBEAF0, ground: 0xF4C0D1, parts: [.hills(0xF4C0D1), .tree(0xED93B1), .petals]),
        .init(id: 9, name: "Cosy cat", unlockAt: 30, sky: 0xFAECE7, ground: 0xF5C4B3, parts: [.sand(0xF5C4B3), .cat]),
        .init(id: 10, name: "Firefly forest", unlockAt: 40, sky: 0x04342C, ground: 0x085041, parts: [.pines, .grass(0x085041), .fireflies]),
        .init(id: 11, name: "Balloon sky", unlockAt: 50, sky: 0xE6F1FB, ground: 0xC0DD97, parts: [.sun(0xFAC775), .hills(0xC0DD97), .balloons]),
        .init(id: 12, name: "Lighthouse", unlockAt: 60, sky: 0x3C3489, ground: 0x185FA5, parts: [.stars, .waves(0x185FA5), .lighthouse]),
        .init(id: 13, name: "Rainy day", unlockAt: 70, sky: 0xD3D1C7, ground: 0x888780, parts: [.hills(0xB4B2A9), .rain]),
        .init(id: 14, name: "Autumn leaves", unlockAt: 80, sky: 0xFAEEDA, ground: 0xEF9F27, parts: [.hills(0xFAC775), .tree(0xBA7517), .leaves]),
        .init(id: 15, name: "Koi pond", unlockAt: 90, sky: 0x9FE1CB, ground: 0x1D9E75, parts: [.waves(0x5DCAA5), .fish]),
        .init(id: 16, name: "Mountain sunrise", unlockAt: 100, sky: 0xFAC775, ground: 0x854F0B, parts: [.sun(0xF0997B), .mountains(0x993C1D), .birds]),
        .init(id: 17, name: "Starry rocket", unlockAt: 125, sky: 0x042C53, ground: 0x0C447C, parts: [.stars, .moon, .rocket]),
        .init(id: 18, name: "Under the sea", unlockAt: 150, sky: 0x185FA5, ground: 0x0C447C, parts: [.bubbles, .fish, .sand(0xFAC775)]),
        .init(id: 19, name: "Northern lights", unlockAt: 175, sky: 0x04342C, ground: 0x2C2C2A, parts: [.stars, .aurora, .mountains(0x2C2C2A)]),
        .init(id: 20, name: "Golden palace", unlockAt: 200, sky: 0xFAC775, ground: 0xEF9F27, parts: [.sun(0xFAEEDA), .domes, .birds, .sand(0xEF9F27)]),
        // Premium: needs many more shares.
        .init(id: 21, name: "Flying hearts", unlockAt: 300, sky: 0xFBEAF0, ground: 0xF4C0D1, parts: [.hearts]),
        .init(id: 22, name: "Rainbow", unlockAt: 350, sky: 0xE6F4FF, ground: 0xFFFFFF, parts: [.rainbow]),
        .init(id: 23, name: "Unicorn", unlockAt: 400, sky: 0xF6E2F6, ground: 0xE8E2FF, parts: [.unicorn]),
        .init(id: 24, name: "Dinosaurs", unlockAt: 450, sky: 0xEDF7E0, ground: 0xC8E6A0, parts: [.dino]),
        .init(id: 25, name: "Tiger", unlockAt: 500, sky: 0xFFEBC6, ground: 0x4F9D5A, parts: [.tiger]),
        .init(id: 26, name: "Elephant", unlockAt: 550, sky: 0xEDEDEA, ground: 0xE9D9B8, parts: [.elephant]),
        .init(id: 27, name: "Tiranga", unlockAt: 600, sky: 0xF2F8FF, ground: 0xFFFFFF, parts: [.tiranga]),
        // Shown automatically on the person's birthday (free); can't be picked.
        .init(id: 28, name: "Happy birthday", unlockAt: Int.max, sky: 0xFFF4F0, ground: 0xFFF9E6, parts: [.birthday]),
        // Invite reward (shown in the daily "Recommend iTeam" popup): 5 people join with your code.
        .init(id: 29, name: "Peacock", unlockAt: 5, sky: 0x0E6B6B, ground: 0x0B4F4A, parts: [.peacock]),
    ]
    static let peacockID = 29
    static let birthdayID = 28
    /// Themes past the first 20 are premium (marked with a crown in Rewards).
    var premium: Bool { id > 20 }
    static func byID(_ id: Int) -> RewardTheme? { all.first { $0.id == id } }
}

// MARK: - Drawing

/// The animated scene. Drawn with Canvas (cheap: no view per element) at ~12 frames a second, and still
/// when Reduce Motion is on.
struct ThemeScene: View {
    let theme: RewardTheme
    var animated = true
    /// Frames a second while animating. Rows use a low rate so long lists stay smooth.
    var fps: Double = 10
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        if animated && !reduceMotion && !ProcessInfo.processInfo.isLowPowerModeEnabled {
            TimelineView(.animation(minimumInterval: 1 / fps)) { ctx in
                canvas(t: ctx.date.timeIntervalSinceReferenceDate)
            }
        } else {
            canvas(t: 0)
        }
    }

    private func canvas(t: Double) -> some View {
        Canvas { g, size in
            ThemePainter.paint(theme, in: &g, size: size, t: t)
        }
    }
}

enum ThemePainter {
    /// A heart centred at (x, y), about 2r wide.
    static func heart(x: Double, y: Double, r: Double) -> Path {
        var p = Path()
        p.move(to: .init(x: x, y: y + r))
        p.addCurve(to: .init(x: x - r, y: y - r * 0.3), control1: .init(x: x - r * 0.6, y: y + r * 0.6), control2: .init(x: x - r, y: y + r * 0.2))
        p.addCurve(to: .init(x: x, y: y - r * 0.4), control1: .init(x: x - r, y: y - r * 0.95), control2: .init(x: x, y: y - r * 0.95))
        p.addCurve(to: .init(x: x + r, y: y - r * 0.3), control1: .init(x: x, y: y - r * 0.95), control2: .init(x: x + r, y: y - r * 0.95))
        p.addCurve(to: .init(x: x, y: y + r), control1: .init(x: x + r, y: y + r * 0.2), control2: .init(x: x + r * 0.6, y: y + r * 0.6))
        p.closeSubpath()
        return p
    }
    private static func c(_ hex: UInt32, _ o: Double = 1) -> Color { Color(hex: hex).opacity(o) }

    static func paint(_ th: RewardTheme, in g: inout GraphicsContext, size s: CGSize, t: Double) {
        let w = s.width, h = s.height
        g.fill(Path(CGRect(origin: .zero, size: s)), with: .color(c(th.sky)))
        for p in th.parts {
            switch p {
            case .sun(let col):
                g.fill(Path(ellipseIn: CGRect(x: w * 0.62, y: h * 0.12, width: h * 0.26, height: h * 0.26)), with: .color(c(col)))
            case .moon:
                g.fill(Path(ellipseIn: CGRect(x: w * 0.80, y: h * 0.12, width: h * 0.24, height: h * 0.24)), with: .color(c(0xF1EFE8)))
            case .stars:
                for i in 0..<9 {
                    let x = w * (0.35 + Double((i * 37) % 60) / 100), y = h * (0.08 + Double((i * 23) % 35) / 100)
                    let o = 0.35 + 0.65 * (0.5 + 0.5 * sin(t * 2 + Double(i)))
                    g.fill(Path(ellipseIn: CGRect(x: x, y: y, width: 2.2, height: 2.2)), with: .color(.white.opacity(o)))
                }
            case .waves(let col):
                var path = Path(); let base = h * 0.74, shift = (t * 18).truncatingRemainder(dividingBy: 40)
                path.move(to: .init(x: 0, y: h))
                path.addLine(to: .init(x: 0, y: base))
                var x = -shift
                while x < w + 40 { path.addQuadCurve(to: .init(x: x + 20, y: base), control: .init(x: x + 10, y: base - 5)); x += 20 }
                path.addLine(to: .init(x: w, y: h)); path.closeSubpath()
                g.fill(path, with: .color(c(col)))
            case .sand(let col):
                g.fill(Path(CGRect(x: 0, y: h * 0.86, width: w, height: h * 0.14)), with: .color(c(col)))
            case .grass(let col):
                g.fill(Path(CGRect(x: 0, y: h * 0.80, width: w, height: h * 0.2)), with: .color(c(col)))
            case .hills(let col):
                var path = Path(); path.move(to: .init(x: 0, y: h))
                path.addLine(to: .init(x: 0, y: h * 0.72))
                path.addQuadCurve(to: .init(x: w * 0.55, y: h * 0.70), control: .init(x: w * 0.3, y: h * 0.52))
                path.addQuadCurve(to: .init(x: w, y: h * 0.66), control: .init(x: w * 0.8, y: h * 0.86))
                path.addLine(to: .init(x: w, y: h)); path.closeSubpath()
                g.fill(path, with: .color(c(col)))
            case .dunes(let col):
                var path = Path(); path.move(to: .init(x: 0, y: h))
                path.addLine(to: .init(x: 0, y: h * 0.82))
                path.addQuadCurve(to: .init(x: w * 0.6, y: h * 0.74), control: .init(x: w * 0.3, y: h * 0.6))
                path.addQuadCurve(to: .init(x: w, y: h * 0.70), control: .init(x: w * 0.82, y: h * 0.84))
                path.addLine(to: .init(x: w, y: h)); path.closeSubpath()
                g.fill(path, with: .color(c(col)))
            case .mountains(let col):
                // Full-width range down to the bottom edge (no cut-off on the left).
                var path = Path(); path.move(to: .init(x: 0, y: h))
                path.addLine(to: .init(x: 0, y: h * 0.74)); path.addLine(to: .init(x: w * 0.16, y: h * 0.52)); path.addLine(to: .init(x: w * 0.30, y: h * 0.68))
                path.addLine(to: .init(x: w * 0.45, y: h * 0.46)); path.addLine(to: .init(x: w * 0.58, y: h * 0.64))
                path.addLine(to: .init(x: w * 0.74, y: h * 0.40)); path.addLine(to: .init(x: w, y: h * 0.70)); path.addLine(to: .init(x: w, y: h)); path.closeSubpath()
                g.fill(path, with: .color(c(col)))
            case .palm:
                let sway = sin(t * 1.6) * 3
                var trunk = Path(); trunk.move(to: .init(x: w * 0.86, y: h * 0.88))
                trunk.addQuadCurve(to: .init(x: w * 0.88 + sway, y: h * 0.32), control: .init(x: w * 0.82, y: h * 0.6))
                g.stroke(trunk, with: .color(c(0x854F0B)), lineWidth: 3)
                let top = CGPoint(x: w * 0.88 + sway, y: h * 0.32)
                for (dx, dy) in [(-16.0, 6.0), (16.0, 6.0), (-12.0, -8.0), (12.0, -8.0), (0.0, -12.0)] {
                    var leaf = Path(); leaf.move(to: top)
                    leaf.addQuadCurve(to: .init(x: top.x + dx + sway, y: top.y + dy + 4), control: .init(x: top.x + dx * 0.5, y: top.y + dy - 6))
                    g.stroke(leaf, with: .color(c(0x3B6D11)), style: StrokeStyle(lineWidth: 4, lineCap: .round))
                }
            case .tree(let col):
                let sway = sin(t * 1.2) * 2
                g.fill(Path(CGRect(x: w * 0.88, y: h * 0.48, width: 4, height: h * 0.34)), with: .color(c(0x854F0B)))
                g.fill(Path(ellipseIn: CGRect(x: w * 0.88 - 13 + sway, y: h * 0.22, width: 30, height: 28)), with: .color(c(col)))
            case .pines:
                for (i, x) in [0.62, 0.74, 0.86, 0.95].enumerated() {
                    let ph = h * (0.42 + Double(i % 2) * 0.1)
                    var p = Path(); p.move(to: .init(x: w * x, y: h * 0.86 - ph))
                    p.addLine(to: .init(x: w * x - 10, y: h * 0.86)); p.addLine(to: .init(x: w * x + 10, y: h * 0.86)); p.closeSubpath()
                    g.fill(p, with: .color(c(0x27500A)))
                }
            case .dog:
                let walk = sin(t * 0.7) * 14, bob = abs(sin(t * 4)) * 3
                let bx = w * 0.70 + walk, by = h * 0.72 - bob
                g.fill(Path(ellipseIn: CGRect(x: bx, y: by, width: 22, height: 13)), with: .color(c(0xFAC775)))
                g.fill(Path(ellipseIn: CGRect(x: bx - 8, y: by - 7, width: 13, height: 13)), with: .color(c(0xFAC775)))
                g.fill(Path(ellipseIn: CGRect(x: bx - 9, y: by - 9, width: 5, height: 8)), with: .color(c(0xBA7517)))
                g.fill(Path(ellipseIn: CGRect(x: bx - 5, y: by - 3, width: 2, height: 2)), with: .color(c(0x412402)))
                g.fill(Path(ellipseIn: CGRect(x: bx - 24 + walk * 0.4, y: h * 0.78 - abs(sin(t * 3)) * 10, width: 8, height: 8)), with: .color(c(0xE24B4A)))
            case .cat:
                let tail = sin(t * 2) * 6, cx = w * 0.78, cy = h * 0.66
                g.fill(Path(ellipseIn: CGRect(x: cx, y: cy, width: 24, height: 16)), with: .color(c(0x888780)))
                g.fill(Path(ellipseIn: CGRect(x: cx - 8, y: cy - 8, width: 14, height: 14)), with: .color(c(0x888780)))
                var ears = Path(); ears.move(to: .init(x: cx - 7, y: cy - 4)); ears.addLine(to: .init(x: cx - 6, y: cy - 12)); ears.addLine(to: .init(x: cx - 2, y: cy - 7))
                ears.move(to: .init(x: cx + 1, y: cy - 7)); ears.addLine(to: .init(x: cx + 4, y: cy - 12)); ears.addLine(to: .init(x: cx + 5, y: cy - 3))
                g.fill(ears, with: .color(c(0x888780)))
                var tl = Path(); tl.move(to: .init(x: cx + 24, y: cy + 8)); tl.addQuadCurve(to: .init(x: cx + 34, y: cy - 4 + tail), control: .init(x: cx + 36, y: cy + 8))
                g.stroke(tl, with: .color(c(0x888780)), style: StrokeStyle(lineWidth: 3, lineCap: .round))
                g.fill(Path(ellipseIn: CGRect(x: cx - 26, y: cy + 6 + sin(t * 2.5) * 2, width: 10, height: 10)), with: .color(c(0xD4537E)))
            case .camel:
                let x = w * 0.70 - (t * 4).truncatingRemainder(dividingBy: w * 0.3)
                var p = Path(); let y = h * 0.70
                p.move(to: .init(x: x, y: y)); p.addQuadCurve(to: .init(x: x + 10, y: y - 10), control: .init(x: x + 2, y: y - 12))
                p.addQuadCurve(to: .init(x: x + 20, y: y - 6), control: .init(x: x + 15, y: y - 16)); p.addLine(to: .init(x: x + 22, y: y))
                p.move(to: .init(x: x + 4, y: y)); p.addLine(to: .init(x: x + 4, y: y + 9)); p.move(to: .init(x: x + 18, y: y)); p.addLine(to: .init(x: x + 18, y: y + 9))
                p.move(to: .init(x: x + 22, y: y)); p.addLine(to: .init(x: x + 27, y: y - 9))
                g.stroke(p, with: .color(c(0x4A1B0C)), style: StrokeStyle(lineWidth: 2.5, lineCap: .round))
            case .sailboat:
                let bob = sin(t * 2) * 2, x = w * 0.76, y = h * 0.70 + bob
                var hull = Path(); hull.move(to: .init(x: x - 12, y: y)); hull.addLine(to: .init(x: x + 12, y: y)); hull.addLine(to: .init(x: x + 8, y: y + 5)); hull.addLine(to: .init(x: x - 8, y: y + 5)); hull.closeSubpath()
                g.fill(hull, with: .color(c(0x712B13)))
                var sail = Path(); sail.move(to: .init(x: x, y: y - 2)); sail.addLine(to: .init(x: x, y: y - 22)); sail.addLine(to: .init(x: x + 11, y: y - 4)); sail.closeSubpath()
                g.fill(sail, with: .color(.white))
            case .birds:
                for i in 0..<3 {
                    let x = (w * 0.4 + Double(i) * 14 + t * 8).truncatingRemainder(dividingBy: w * 0.6) + w * 0.4
                    let y = h * (0.18 + Double(i) * 0.05) + sin(t * 3 + Double(i)) * 2
                    var b = Path(); b.move(to: .init(x: x - 4, y: y)); b.addQuadCurve(to: .init(x: x, y: y), control: .init(x: x - 2, y: y - 3))
                    b.addQuadCurve(to: .init(x: x + 4, y: y), control: .init(x: x + 2, y: y - 3))
                    g.stroke(b, with: .color(c(0x2C2C2A, 0.7)), lineWidth: 1.2)
                }
            case .snow, .petals, .leaves, .fireflies, .bubbles, .rain:
                let n = 14
                for i in 0..<n {
                    let seed = Double(i) * 37.7
                    let x = w * (0.35 + (seed.truncatingRemainder(dividingBy: 65)) / 100)
                    let speed = 6 + Double(i % 4) * 3
                    var y = (t * speed + seed * 3).truncatingRemainder(dividingBy: h)
                    if case .bubbles = p { y = h - y }
                    let drift = sin(t + seed) * 4
                    switch p {
                    case .snow: g.fill(Path(ellipseIn: CGRect(x: x + drift, y: y, width: 3, height: 3)), with: .color(.white))
                    case .petals: g.fill(Path(ellipseIn: CGRect(x: x + drift, y: y, width: 5, height: 3)), with: .color(c(0xED93B1)))
                    case .leaves: g.fill(Path(ellipseIn: CGRect(x: x + drift, y: y, width: 5, height: 3)), with: .color(c(i % 2 == 0 ? 0xD85A30 : 0xBA7517)))
                    case .fireflies:
                        let o = 0.3 + 0.7 * (0.5 + 0.5 * sin(t * 3 + seed))
                        g.fill(Path(ellipseIn: CGRect(x: x + drift * 2, y: h * 0.3 + (seed.truncatingRemainder(dividingBy: 40)) / 100 * h + sin(t + seed) * 4, width: 3, height: 3)), with: .color(c(0xFAC775, o)))
                    case .bubbles: g.stroke(Path(ellipseIn: CGRect(x: x + drift, y: y, width: 5, height: 5)), with: .color(.white.opacity(0.7)), lineWidth: 1)
                    default:
                        var r = Path(); r.move(to: .init(x: x, y: y)); r.addLine(to: .init(x: x - 2, y: y + 7))
                        g.stroke(r, with: .color(c(0x378ADD, 0.6)), lineWidth: 1.2)
                    }
                }
                if case .rain = p {
                    g.fill(Path(ellipseIn: CGRect(x: w * 0.66, y: h * 0.06, width: 44, height: 18)), with: .color(c(0xB4B2A9)))
                    g.fill(Path(ellipseIn: CGRect(x: w * 0.74, y: h * 0.02, width: 34, height: 18)), with: .color(c(0xB4B2A9)))
                }
            case .balloons:
                for (i, col) in [0xE24B4A, 0xFAC775, 0x7F77DD].enumerated() {
                    let x = w * (0.58 + Double(i) * 0.14), y = h * (0.20 + Double(i % 2) * 0.12) + sin(t * 1.5 + Double(i)) * 4
                    g.fill(Path(ellipseIn: CGRect(x: x, y: y, width: 13, height: 16)), with: .color(c(UInt32(col))))
                    g.fill(Path(CGRect(x: x + 4, y: y + 18, width: 5, height: 4)), with: .color(c(0x854F0B)))
                }
            case .lighthouse:
                let x = w * 0.84
                g.fill(Path(CGRect(x: x, y: h * 0.38, width: 9, height: h * 0.38)), with: .color(.white))
                g.fill(Path(CGRect(x: x, y: h * 0.50, width: 9, height: 4)), with: .color(c(0xE24B4A)))
                g.fill(Path(CGRect(x: x - 1, y: h * 0.32, width: 11, height: 6)), with: .color(c(0xFAC775)))
                let a = sin(t * 1.2) * 0.5
                var beam = Path(); beam.move(to: .init(x: x + 4, y: h * 0.35))
                beam.addLine(to: .init(x: x - 60, y: h * (0.22 + a * 0.2))); beam.addLine(to: .init(x: x - 60, y: h * (0.42 + a * 0.2))); beam.closeSubpath()
                g.fill(beam, with: .color(c(0xFAC775, 0.25)))
            case .fish:
                for i in 0..<3 {
                    let x = w - ((t * (10 + Double(i) * 4) + Double(i) * 50).truncatingRemainder(dividingBy: w * 0.7))
                    let y = h * (0.45 + Double(i) * 0.12) + sin(t * 2 + Double(i)) * 2
                    g.fill(Path(ellipseIn: CGRect(x: x, y: y, width: 12, height: 6)), with: .color(c(i == 1 ? 0xF0997B : 0xEF9F27)))
                    var tail = Path(); tail.move(to: .init(x: x + 11, y: y + 3)); tail.addLine(to: .init(x: x + 16, y: y)); tail.addLine(to: .init(x: x + 16, y: y + 6)); tail.closeSubpath()
                    g.fill(tail, with: .color(c(i == 1 ? 0xF0997B : 0xEF9F27)))
                }
            case .rocket:
                let x = w * 0.80, y = h * 0.42 + sin(t * 2) * 4
                var body = Path(); body.move(to: .init(x: x, y: y - 14)); body.addQuadCurve(to: .init(x: x + 6, y: y + 6), control: .init(x: x + 7, y: y - 6))
                body.addLine(to: .init(x: x - 6, y: y + 6)); body.addQuadCurve(to: .init(x: x, y: y - 14), control: .init(x: x - 7, y: y - 6))
                g.fill(body, with: .color(.white))
                g.fill(Path(ellipseIn: CGRect(x: x - 2.5, y: y - 6, width: 5, height: 5)), with: .color(c(0x378ADD)))
                g.fill(Path(ellipseIn: CGRect(x: x - 3, y: y + 6, width: 6, height: 6 + abs(sin(t * 8)) * 5)), with: .color(c(0xEF9F27)))
            case .aurora:
                // Soft curtains across the whole sky: a wide glow, a body and a bright edge, gently waving.
                let cols: [UInt32] = [0x97C459, 0x5DCAA5, 0x7F77DD]
                for i in 0..<3 {
                    var a = Path(); let base = h * (0.20 + Double(i) * 0.10)
                    var x = 0.0
                    a.move(to: .init(x: x, y: base + sin(t * 0.8 + Double(i)) * 6))
                    while x <= w { x += 5; a.addLine(to: .init(x: x, y: base + sin(x / 22 + t * 0.8 + Double(i)) * 7 + sin(x / 9 + t * 1.3) * 2)) }
                    var glow = g; glow.addFilter(.blur(radius: 6))
                    glow.stroke(a, with: .color(c(cols[i], 0.35)), lineWidth: 16)
                    g.stroke(a, with: .color(c(cols[i], 0.55)), lineWidth: 6)
                    g.stroke(a, with: .color(c(0xE1F5EE, 0.5)), lineWidth: 1.2)
                }
            case .rainbow, .unicorn, .dino, .tiger, .elephant, .tiranga, .birthday, .peacock:
                ThemeExtras.paint(p, &g, w, h, t)
            case .lux(let name):
                if let layers = SceneSpecs.box[name] { ScenePainter.paint(layers, &g, w, h, t, xmin: 0.3) } else { LuxPainter.paint(name, &g, w, h, t) }
            case .hearts:
                // Small hearts rising from the bottom with a gentle sway, fading near the top.
                let cols: [UInt32] = [0xE24B4A, 0xED93B1, 0xD4537E, 0xF4C0D1]
                for i in 0..<9 {
                    let seed = Double(i) * 1.7
                    let speed = 0.10 + Double(i % 3) * 0.035
                    let prog = (t * speed + seed / 9).truncatingRemainder(dividingBy: 1)
                    let y = h * (1.05 - prog * 1.15)
                    let x = w * (0.30 + Double((i * 29) % 66) / 100) + sin(t * 1.6 + seed) * 6
                    let r = 4.0 + Double(i % 3) * 2
                    let o = prog < 0.8 ? 0.95 : max(0, (1 - prog) * 4.75)
                    g.fill(ThemePainter.heart(x: x, y: y, r: r), with: .color(c(cols[i % cols.count], o)))
                }
            case .domes:
                let base = h * 0.86
                for (x, r) in [(0.66, 14.0), (0.80, 20.0), (0.93, 12.0)] {
                    g.fill(Path(CGRect(x: w * x - r, y: base - r * 1.4, width: r * 2, height: r * 1.4)), with: .color(.white))
                    g.fill(Path(ellipseIn: CGRect(x: w * x - r, y: base - r * 2.4, width: r * 2, height: r * 2)), with: .color(c(0x378ADD)))
                }
            }
        }
    }
}

// MARK: - Rewards state

@MainActor
final class Rewards: ObservableObject {
    static let shared = Rewards()
    /// People who joined iTeam with my reference code.
    @Published private(set) var referrals = UserDefaults.standard.integer(forKey: "rewards.referrals")
    /// My chosen theme (0 = none).
    @Published var chosen = UserDefaults.standard.integer(forKey: "rewards.theme") { didSet { UserDefaults.standard.set(chosen, forKey: "rewards.theme") } }
    /// Others' chosen themes (userID → theme id), from the relay.
    @Published private(set) var others: [String: Int] = [:]
    /// Simulator check run only: sample people get themes so themed rows can be looked at.
    func probeThemes(_ m: [String: Int]) { if Probe.on { probeOverride = m; objectWillChange.send() } }
    private var probeOverride: [String: Int] = [:]
    /// Others' birthdays ("MM-dd"), from their theme record — their card shows Happy birthday on the day.
    @Published private(set) var birthdays: [String: String] = [:]
    /// The theme to show on someone's card today.
    func theme(for user: String) -> Int {
        if let p = probeOverride[user] { return p }
        if let b = birthdays[user], !b.isEmpty, b == Birthday.today { return RewardTheme.birthdayID }
        return others[user] ?? 0
    }
    private var loadedAt = Date.distantPast

    /// Owner, family and friends get every theme.
    var allUnlocked: Bool { Store.shared.hasExtras }
    var unlockedCount: Int { allUnlocked ? RewardTheme.base.count : RewardTheme.base.filter { isUnlocked($0) }.count }
    func isUnlocked(_ th: RewardTheme) -> Bool {
        if th.id == RewardTheme.birthdayID { return false }               // only on your birthday, automatically
        if th.isPaid { return Store.shared.ownsTheme(th) }                 // bought (owner gets all)
        if allUnlocked { return true }
        // Future: premium themes as a paid add-on (ThemesPlan.paid). Off today.
        if ThemesPlan.paid && th.premium { return Store.shared.active.contains(ThemesPlan.productID) }
        return th.unlockAt <= referrals
    }
    var nextLocked: RewardTheme? { allUnlocked ? nil : RewardTheme.base.first { $0.unlockAt > referrals && $0.id != RewardTheme.birthdayID } }

    /// My reference code: 6 letters/numbers from my iTeam ID (same on all my phones).
    static func code(for user: String) -> String {
        let d = SHA256.hash(data: Data(("iteam-ref|" + user).utf8))
        let chars = Array("ABCDEFGHJKLMNPQRSTUVWXYZ23456789")
        return String(d.prefix(6).map { chars[Int($0) % chars.count] })
    }

    func refresh(me: String) async {
        guard !me.isEmpty, Date.now.timeIntervalSince(loadedAt) > 60 else { return }
        loadedAt = .now
        let mine = await RelayClient.shared.pubQuery("Referral", eq: ["code": Self.code(for: me)], limit: 500)
        let n = Set(mine.compactMap { $0.creator }).count
        if n != referrals { referrals = n; UserDefaults.standard.set(n, forKey: "rewards.referrals") }
        var map: [String: Int] = [:], bd: [String: String] = [:]
        for r in await RelayClient.shared.pubQuery("Theme", limit: 500) {
            guard let u = r.creator else { continue }
            if let v = r.value("theme") as? NSNumber, v.intValue > 0 { map[u] = v.intValue }
            if let b = r.value("bday") as? String, !b.isEmpty { bd[u] = b }
        }
        if map != others { others = map }
        if bd != birthdays { birthdays = bd }
    }

    /// Publish my theme so others see it on my card (needs the relay sign-in).
    func publish(me: String) async {
        if !RelayClient.shared.isOn { try? await RelayClient.shared.join(me: me) }
        try? await RelayClient.shared.pubSave("Theme", id: "th-" + me, fields: ["theme": chosen, "bday": Birthday.monthDay(Birthday.date)])
    }

    /// I joined with someone's code. One code per person, forever.
    func useCode(_ code: String, me: String) async -> String? {
        let c = code.uppercased().trimmingCharacters(in: .whitespaces)
        guard c.count == 6 else { return "Codes have 6 letters and numbers." }
        guard c != Self.code(for: me) else { return "That's your own code." }
        guard UserDefaults.standard.string(forKey: "rewards.usedCode") == nil else { return "You've already used a code." }
        do {
            if !RelayClient.shared.isOn { try await RelayClient.shared.join(me: me) }
            try await RelayClient.shared.pubSave("Referral", id: "ref-" + me, fields: ["code": c])
            UserDefaults.standard.set(c, forKey: "rewards.usedCode")
            return nil
        } catch { return "Couldn't save the code. Try again." }
    }
}

// MARK: - Reward pill, card backdrop, screen

/// The small gold "Reward" pill next to badges.
struct RewardPill: View {
    var body: some View {
        Label("Reward", systemImage: "gift.fill")
            .font(.caption2.weight(.semibold))
            .padding(.horizontal, 8).padding(.vertical, 3)
            .foregroundStyle(Color(hex: 0x633806))
            .background(LinearGradient(colors: [Color(hex: 0xFAEEDA), Color(hex: 0xFAC775)], startPoint: .leading, endPoint: .trailing), in: Capsule())
            .overlay(Capsule().stroke(Color(hex: 0xEF9F27).opacity(0.5), lineWidth: 0.5))
    }
}

/// A person's theme behind the right side of their chat card, fading into the card.
struct ThemeCardBackdrop: View {
    let themeID: Int
    /// Only the chat list moves. Other lists (members, attendance, contacts) stay still, so long lists cost nothing.
    var animated = true
    var body: some View {
        if let th = RewardTheme.byID(themeID) {
            // The picture takes less than half of the row and fades in slowly, so the name and the last message
            // (which sit on the left) are never covered by a bright sky — also in a narrow iPad side column.
            GeometryReader { g in
                HStack(spacing: 0) {
                    Spacer(minLength: 0)
                    // Gentle movement at a low frame rate: only the small canvas redraws, never the row.
                    ThemeScene(theme: th, animated: animated, fps: 8)
                        .frame(width: min(210, g.size.width * 0.46))
                        .frame(maxHeight: .infinity)
                        .mask(LinearGradient(stops: [.init(color: .clear, location: 0), .init(color: .black.opacity(0.35), location: 0.5),
                                                     .init(color: .black, location: 0.88), .init(color: .black, location: 1)],
                                             startPoint: .leading, endPoint: .trailing))
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }
}

/// The full row background for a themed chat card: the look's normal row fill with the scene on the right.
/// Used as `listRowBackground`, so it reaches the card's right edge and the grouped list clips it to the
/// card's rounded corners (first and last rows curve with the card).
/// A person's chosen chat-box theme behind their name, anywhere in the app (lists, headers, tiles). Static, so lists stay fast.
struct PersonTheme: ViewModifier {
    let userID: String?
    @ObservedObject private var rewards = Rewards.shared
    @EnvironmentObject private var engine: SyncEngine
    func body(content: Content) -> some View {
        let id: Int = {
            guard let u = userID, !u.isEmpty else { return 0 }
            return u == engine.me ? rewards.chosen : rewards.theme(for: u)
        }()
        if id > 0, let th = RewardTheme.byID(id) {
            // The name always stays readable: under the text the scene is only a faint tint, and the picture itself
            // sits in a short tail after the name. Nothing is drawn above or below the line, so the plate can never
            // slide under a bar or over the next line. A wide box (a card) has room, so it gets no tail.
            content.background(alignment: .leading) {
                GeometryReader { g in
                    let tail: CGFloat = g.size.width > 180 ? 0 : 30
                    let w = g.size.width + tail + 8
                    ThemeScene(theme: th, animated: false)
                        .frame(width: w, height: g.size.height + 4)
                        .mask(LinearGradient(stops: [.init(color: .black.opacity(0.10), location: 0),
                                                     .init(color: .black.opacity(tail > 0 ? 0.20 : 0.45), location: tail > 0 ? max(0.05, (g.size.width - 4) / w) : 0.55),
                                                     .init(color: .black, location: 1)], startPoint: .leading, endPoint: .trailing))
                        .opacity(0.85)
                        .clipShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
                        .offset(x: -4, y: -2)
                }
                .allowsHitTesting(false)
                .accessibilityHidden(true)
            }
        } else { content }
    }
}
/// The whole list row (box) gets the person's theme, as on the chat card.
struct PersonRowTheme: ViewModifier {
    let userID: String?
    @ObservedObject private var rewards = Rewards.shared
    @EnvironmentObject private var engine: SyncEngine
    func body(content: Content) -> some View {
        let id: Int = {
            guard let u = userID, !u.isEmpty else { return 0 }
            return u == engine.me ? rewards.chosen : rewards.theme(for: u)
        }()
        // Only themed rows set a background: people without a theme keep the look's normal row.
        if id > 0 { content.listRowBackground(ThemeRowBackground(themeID: id, animated: false)) } else { content }
    }
}

extension View {
    /// Shows this person's chat-box theme behind the view (nothing if they have none).
    func personTheme(_ userID: String?) -> some View { modifier(PersonTheme(userID: userID)) }
    /// Fills the whole list row with this person's chat-box theme.
    func personRow(_ userID: String?) -> some View { modifier(PersonRowTheme(userID: userID)) }
}

struct ThemeRowBackground: View {
    let themeID: Int
    var animated = true
    @Environment(\.look) private var look
    var body: some View {
        ZStack {
            LookRowFill()
            ThemeCardBackdrop(themeID: themeID, animated: animated).opacity(0.9)
        }
    }
}

struct RewardsView: View {
    @EnvironmentObject var engine: SyncEngine
    @ObservedObject private var rewards = Rewards.shared
    @State private var codeInput = ""
    @State private var codeMessage: String?
    @State private var busy = false
    private let cols = [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                hero
                shareCard
                PaidThemesSection()
                Text("Reward themes · \(rewards.unlockedCount) of \(RewardTheme.base.count) unlocked").font(.headline)
                LazyVGrid(columns: cols, spacing: 12) {
                    ForEach(RewardTheme.base) { th in tile(th) }
                }
                enterCode
            }
            .padding()
        }
        .navigationTitle("Rewards")
        .lookScreen()
        .task { await rewards.refresh(me: engine.me) }
    }

    private var hero: some View {
        VStack(alignment: .leading, spacing: 10) {
            let th = rewards.nextLocked ?? RewardTheme.byID(max(rewards.chosen, 1))!
            ThemeScene(theme: th).frame(height: 120).clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            if let next = rewards.nextLocked {
                Text("Next: \(next.name)").font(.title3.bold())
                Text("\(next.unlockAt - rewards.referrals) more \(next.unlockAt - rewards.referrals == 1 ? "person" : "people") joining with your code unlocks it.")
                    .font(.subheadline).foregroundStyle(.secondary)
                ProgressView(value: Double(rewards.referrals), total: Double(next.unlockAt)).tint(Color(hex: 0xEF9F27))
            } else {
                Text("Every theme is yours").font(.title3.bold())
                Text(rewards.allUnlocked ? "Owner, family and friends get all \(RewardTheme.base.count)." : "You've unlocked all \(RewardTheme.base.count) — thank you!").font(.subheadline).foregroundStyle(.secondary)
            }
            Text("Each person who joins also counts as a completed task for your badge.").font(.caption).foregroundStyle(.secondary)
        }
        .lookCard()
    }

    private var shareCard: some View {
        let code = Rewards.code(for: engine.me)
        let text = "Join me on iTeam — free, private chat and team work: https://iteamchat.in/get.html\n\nUse my reference code \(code) when you sign up (Settings → Rewards)."
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Your reference code").font(.caption).foregroundStyle(.secondary)
                    Text(code).font(.system(.title2, design: .monospaced).weight(.bold))
                }
                Spacer()
                Text("\(rewards.referrals) joined").font(.subheadline.weight(.semibold)).foregroundStyle(Color(hex: 0x854F0B))
            }
            ShareLink(item: text) { Label("Share iTeam and get rewards", systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
                .buttonStyle(.glassProminent)
        }
        .lookCard()
    }

    private func tile(_ th: RewardTheme) -> some View {
        let open = rewards.isUnlocked(th)
        return Button {
            guard open else { return }
            rewards.chosen = rewards.chosen == th.id ? 0 : th.id
            Haptics.success()
            Task { await rewards.publish(me: engine.me) }
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                ThemeScene(theme: th, animated: open && rewards.chosen == th.id)
                    .frame(height: 70)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay {
                        if !open {
                            RoundedRectangle(cornerRadius: 12, style: .continuous).fill(.black.opacity(0.35))
                            Image(systemName: "lock.fill").foregroundStyle(.white)
                        }
                    }
                    .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(rewards.chosen == th.id ? Color.accentColor : .clear, lineWidth: 2.5))
                    .overlay(alignment: .topLeading) {
                        if th.premium {
                            Label("Premium", systemImage: "crown.fill").font(.caption2.weight(.bold))
                                .padding(.horizontal, 6).padding(.vertical, 2)
                                .background(Capsule().fill(Color(hex: 0xEF9F27))).foregroundStyle(.white).padding(5)
                        }
                    }
                Text(th.name).font(.caption.weight(.semibold)).lineLimit(1)
                Text(th.id == RewardTheme.birthdayID ? "On your birthday" : open ? (rewards.chosen == th.id ? "On your card" : "Tap to use") : "\(th.unlockAt) \(th.unlockAt == 1 ? "person" : "people")")
                    .font(.caption2).foregroundStyle(.secondary)
            }
        }
        .buttonStyle(.plain)
    }

    private var enterCode: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Joined with someone's code?").font(.headline)
            if let used = UserDefaults.standard.string(forKey: "rewards.usedCode") {
                Label("You used code \(used). Thank you!", systemImage: "checkmark.seal.fill").foregroundStyle(.green)
            } else {
                HStack {
                    TextField("6-letter code", text: $codeInput).textInputAutocapitalization(.characters).autocorrectionDisabled()
                    Button(busy ? "Saving…" : "Use") {
                        busy = true
                        Task { codeMessage = await rewards.useCode(codeInput, me: engine.me) ?? "Thanks! Your friend gets a reward."; busy = false }
                    }.disabled(busy || codeInput.count < 6)
                }
                if let m = codeMessage { Text(m).font(.caption).foregroundStyle(.secondary) }
            }
        }
        .lookCard()
    }
}
