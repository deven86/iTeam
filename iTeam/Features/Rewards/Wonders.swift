import SwiftUI

// MARK: - "Wonders of the World": ten scenes from dawn to night, behind the chat list (and in chats).
// The scenes are layer lists in WonderSpecs.swift, written by tools/wonders.py, which also holds the
// reference painter this one follows line by line. The same painter is on Android (Wonders.kt).

/// One layer of a scene, read once: its numbers, colours and (for shapes) its outline in stage units.
struct WonderLayer {
    let op: String
    let a: [String]
    let d: [Double]
    let col: [Color]
    let cols: [Color]
    let path: Path

    init(_ line: Substring) {
        let a = line.split(separator: " ").map(String.init)
        let name = a.first ?? ""
        let listAt = name == "motes" ? 2 : (["flock", "fall", "fire", "flags", "koi"].contains(name) ? 3 : -1)
        let shaped = name == "mon" || name == "shape" || name == "line" || name == "drift"
        self.a = a
        op = name
        d = a.map { Double($0) ?? 0 }
        col = a.map { $0.count == 6 ? Color(hex: UInt32($0, radix: 16) ?? 0) : Color.clear }
        cols = listAt > 0 && listAt < a.count ? a[listAt].split(separator: ",").map { Color(hex: UInt32($0, radix: 16) ?? 0) } : []
        path = shaped ? WonderLayer.parsePath(a.last ?? "") : Path()
    }

    /// "M1,2L3,4Q…C…Z": absolute numbers, commas between them.
    static func parsePath(_ s: String) -> Path {
        var p = Path()
        var cmd: Character = " "
        var buf = ""
        func flush() {
            guard cmd != " " else { return }
            let v = buf.split(separator: ",").map { Double($0) ?? 0 }
            switch cmd {
            case "M": if v.count >= 2 { p.move(to: CGPoint(x: v[0], y: v[1])) }
            case "L": if v.count >= 2 { p.addLine(to: CGPoint(x: v[0], y: v[1])) }
            case "Q": if v.count >= 4 { p.addQuadCurve(to: CGPoint(x: v[2], y: v[3]), control: CGPoint(x: v[0], y: v[1])) }
            case "C": if v.count >= 6 { p.addCurve(to: CGPoint(x: v[4], y: v[5]), control1: CGPoint(x: v[0], y: v[1]), control2: CGPoint(x: v[2], y: v[3])) }
            case "Z": p.closeSubpath()
            default: break
            }
        }
        for ch in s {
            if ch == "M" || ch == "L" || ch == "Q" || ch == "C" || ch == "Z" { flush(); cmd = ch; buf = "" } else { buf.append(ch) }
        }
        flush()
        return p
    }
}

enum Wonders {
    static let slug = "wonders"

    /// One theme: a set of scenes that follows the clock. "Wonders of the World" is the first; the rest are in WonderPacks.swift.
    final class Pack: @unchecked Sendable {
        let slug: String, name: String, blurb: String
        let scenes: [WonderSpecs.Scene]
        private var read: [[WonderLayer]]?
        private let lock = NSLock()
        init(_ slug: String, _ name: String, _ blurb: String, _ scenes: [WonderSpecs.Scene]) { self.slug = slug; self.name = name; self.blurb = blurb; self.scenes = scenes }
        /// Every scene, read once when first needed (thread-safe: the canvas paints off the main thread).
        var layers: [[WonderLayer]] {
            lock.lock(); defer { lock.unlock() }
            if let read { return read }
            let l = scenes.map { $0.text.split(separator: "\n").map { WonderLayer($0) } }
            read = l
            return l
        }
        var count: Int { scenes.count }
    }
    static let packs: [Pack] = [Pack(slug, "Wonders of the World", "Ten wonders, from dawn at the Great Wall to night at the Taj Mahal. The scene follows your clock.", WonderSpecs.scenes)]
        + WonderPackSpecs.packs.map { Pack($0.slug, $0.name, $0.blurb, $0.scenes) }
    private static let bySlug: [String: Pack] = Dictionary(uniqueKeysWithValues: packs.map { ($0.slug, $0) })
    static func pack(_ slug: String) -> Pack { bySlug[slug] ?? packs[0] }
    static func isPack(_ slug: String) -> Bool { bySlug[slug] != nil }
    static var count: Int { packs[0].count }

    /// The hour of the day on this phone's clock, 0 ..< 24.
    static func hour(_ date: Date = .now) -> Double {
        let s = date.timeIntervalSince1970 + Double(TimeZone.current.secondsFromGMT(for: date))
        var x = s.truncatingRemainder(dividingBy: 86400)
        if x < 0 { x += 86400 }
        return x / 3600
    }

    /// Which scene this hour shows, how far through its part of the day (0…1), and the seconds left in it.
    static func state(hour: Double, pack: String = slug) -> (index: Int, progress: Double, left: Double) {
        let sc = Wonders.pack(pack).scenes, n = sc.count
        var i = n - 1
        for k in 0..<n where hour >= sc[k].start { i = k }
        let s0 = sc[i].start
        let s1 = i + 1 < n ? sc[i + 1].start : sc[0].start + 24
        var hh = hour
        if hh < s0 { hh += 24 }
        return (i, min(1, max(0, (hh - s0) / (s1 - s0))), (s1 - hh) * 3600)
    }

    /// "5:00 am – 6:30 am" for a scene.
    static func hours(_ i: Int, pack: String = slug) -> String {
        let sc = Wonders.pack(pack).scenes, n = sc.count
        func label(_ h: Double) -> String {
            let m = Int((h * 60).rounded()) % (24 * 60), hh = m / 60, mm = m % 60
            let h12 = hh % 12 == 0 ? 12 : hh % 12
            return mm == 0 ? "\(h12) \(hh < 12 ? "am" : "pm")" : "\(h12):\(String(format: "%02d", mm)) \(hh < 12 ? "am" : "pm")"
        }
        return label(sc[i].start) + " – " + label(sc[(i + 1) % n].start)
    }

    /// How light the scene on show is behind the title (0 dark … 1 light), to keep the title readable.
    static func tone(_ date: Date = .now, pack: String = slug) -> Double { Wonders.pack(pack).scenes[state(hour: hour(date), pack: pack).index].tone }

    /// The scene for the clock right now; in its last seconds the next scene fades in over it.
    static func paintNow(_ g: inout GraphicsContext, _ w: Double, _ h: Double, _ t: Double, pack: String = slug) {
        let all = Wonders.pack(pack).layers
        let st = state(hour: hour(), pack: pack)
        let horizon = h < 300 ? 0.64 : 0.30
        WonderPainter.paint(&g, w, h, t, all[st.index], st.progress, horizon: horizon)
        if st.left < 24 {
            var top = g
            top.opacity = min(1, max(0, 1 - st.left / 24))
            top.drawLayer { c in
                WonderPainter.paint(&c, w, h, t, all[(st.index + 1) % all.count], 0, horizon: horizon)
            }
        }
    }

    /// One scene, still or moving (thumbnails and the preview).
    static func paint(_ g: inout GraphicsContext, _ w: Double, _ h: Double, _ t: Double, scene: Int, progress: Double = 0.5, horizon: Double? = nil, pack: String = slug) {
        let all = Wonders.pack(pack).layers
        WonderPainter.paint(&g, w, h, t, all[min(max(scene, 0), all.count - 1)], progress, horizon: horizon ?? (h < 300 ? 0.64 : 0.30))
    }

    /// The whole day in a minute: each scene gets `each` seconds, with a one-second dissolve into the next.
    static func paintTour(_ g: inout GraphicsContext, _ w: Double, _ h: Double, _ t: Double, each: Double = 6, horizon: Double = 0.46, pack: String = slug) -> Int {
        let all = Wonders.pack(pack).layers
        let n = all.count
        let pos = t / each
        let i = Int(pos) % n
        let f = pos - pos.rounded(.down)
        WonderPainter.paint(&g, w, h, t, all[i], f, horizon: horizon)
        let fade = 1.0 / each
        if f > 1 - fade {
            var top = g
            top.opacity = (f - (1 - fade)) / fade
            top.drawLayer { c in
                WonderPainter.paint(&c, w, h, t, all[(i + 1) % n], 0, horizon: horizon)
            }
        }
        return i
    }
}

enum WonderPainter {
    private static func rnd(_ i: Int, _ s: Int) -> Double {
        let v = sin(Double(i) * 12.9898 + Double(s) * 78.233) * 43758.5453
        return v - v.rounded(.down)
    }
    private static func frac(_ v: Double) -> Double { v - v.rounded(.down) }
    private static func pt(_ x: Double, _ y: Double) -> CGPoint { CGPoint(x: x, y: y) }
    private static func oval(_ x: Double, _ y: Double, _ rx: Double, _ ry: Double) -> Path {
        Path(ellipseIn: CGRect(x: x - rx, y: y - ry, width: rx * 2, height: ry * 2))
    }
    private static func clamp(_ a: Double) -> Double { min(1, max(0, a)) }
    private static func glow(_ g: inout GraphicsContext, _ x: Double, _ y: Double, _ r: Double, _ c: Color, _ a: Double) {
        guard r > 0.5 else { return }
        g.fill(oval(x, y, r, r), with: .radialGradient(Gradient(colors: [c.opacity(clamp(a)), c.opacity(0)]), center: pt(x, y), startRadius: 0, endRadius: r))
    }
    private static func tri(_ a: CGPoint, _ b: CGPoint, _ c: CGPoint) -> Path {
        var p = Path(); p.move(to: a); p.addLine(to: b); p.addLine(to: c); p.closeSubpath(); return p
    }
    private static func seg(_ a: CGPoint, _ b: CGPoint) -> Path {
        var p = Path(); p.move(to: a); p.addLine(to: b); return p
    }
    private static func round(_ w: Double) -> StrokeStyle { StrokeStyle(lineWidth: w, lineCap: .round, lineJoin: .round) }

    /// A small bird: two curved wings from the body; `a` (−1…1) is where the wing beat is.
    private static func bird(_ g: inout GraphicsContext, _ x: Double, _ y: Double, _ s: Double, _ a: Double, _ c: Color) {
        var p = Path()
        p.move(to: pt(x - s, y - s * 0.55 * a))
        p.addCurve(to: pt(x, y), control1: pt(x - s * 0.6, y - s * 0.35 - s * 0.3 * a), control2: pt(x - s * 0.25, y - s * 0.1))
        p.addCurve(to: pt(x + s, y - s * 0.55 * a), control1: pt(x + s * 0.25, y - s * 0.1), control2: pt(x + s * 0.6, y - s * 0.35 - s * 0.3 * a))
        g.stroke(p, with: .color(c), style: round(max(0.6, s * 0.2)))
    }

    /// A crane or a swan in flight: long neck, slow wings.
    private static func longBird(_ g: inout GraphicsContext, _ x: Double, _ y: Double, _ s: Double, _ a: Double, _ dr: Double, _ c: Color) {
        g.fill(tri(pt(x - s * 0.2, y), pt(x + s * 0.2, y), pt(x - dr * s * 0.25, y - s * a * 0.8 - s * 0.12)), with: .color(c.opacity(0.55)))
        g.fill(oval(x, y, s * 0.55, s * 0.15), with: .color(c))
        g.stroke(seg(pt(x + dr * s * 0.45, y), pt(x + dr * s * 1.2, y - s * 0.1)), with: .color(c), style: round(max(0.6, s * 0.13)))
        g.fill(oval(x + dr * s * 1.24, y - s * 0.11, s * 0.1, s * 0.08), with: .color(c))
        g.stroke(seg(pt(x - dr * s * 0.5, y), pt(x - dr * s * 1.0, y + s * 0.06)), with: .color(c), style: round(max(0.5, s * 0.07)))
        g.fill(tri(pt(x - s * 0.28, y), pt(x + s * 0.24, y), pt(x - dr * s * 0.1, y - s * 1.05 * a)), with: .color(c))
    }

    private static func drawShape(_ c: inout GraphicsContext, _ L: WonderLayer) {
        if L.op == "line" { c.stroke(L.path, with: .color(L.col[1].opacity(L.d[2])), style: round(L.d[3])) }
        else { c.fill(L.path, with: .color(L.col[1].opacity(L.d[2]))) }
    }

    /// Paints one scene. `p` is 0…1 through its part of the day (the sun or moon moves with it);
    /// `horizon` is where the ground line sits, as a fraction of the height.
    static func paint(_ g: inout GraphicsContext, _ W: Double, _ H: Double, _ t: Double, _ layers: [WonderLayer], _ p: Double, horizon: Double) {
        let u = min(W / 100, H * horizon / 54), hy = H * horizon, ox = (W - 100 * u) / 2
        let drift = sin(t * 0.07), shift = 0.6 * drift * u
        func X(_ x: Double) -> Double { ox + x * u }
        func Y(_ y: Double) -> Double { hy + y * u }
        for L in layers {
            let d = L.d
            switch L.op {
            case "sky":
                let stops = [Gradient.Stop(color: L.col[1], location: 0), Gradient.Stop(color: L.col[2], location: d[4]), Gradient.Stop(color: L.col[3], location: 1)]
                g.fill(Path(CGRect(x: 0, y: 0, width: W, height: hy + 1)), with: .linearGradient(Gradient(stops: stops), startPoint: .zero, endPoint: pt(0, hy)))
            case "orb":
                let x = X(d[1] + (d[3] - d[1]) * p), y = Y(d[2] + (d[4] - d[2]) * p), r = d[5] * u
                glow(&g, x, y, d[8] * u, L.col[7], d[9] * (0.92 + 0.08 * sin(t * 0.5)))
                glow(&g, x, y, r * 2.2, L.col[6], 0.55)
                g.fill(oval(x, y, r, r), with: .color(L.col[6]))
                if L.a[10] == "moon" {
                    let spots: [(Double, Double, Double)] = [(-0.3, -0.25, 0.22), (0.28, 0.1, 0.16), (-0.05, 0.42, 0.13), (0.35, -0.4, 0.1)]
                    for s in spots { g.fill(oval(x + s.0 * r, y + s.1 * r, s.2 * r, s.2 * r), with: .color(Color(hex: 0x8E9AC8).opacity(0.16))) }
                }
            case "stars":
                let n = Int(d[1]), a0 = d[2]
                for i in 0..<n {
                    let x = rnd(i, 1) * W, y = rnd(i, 2) * hy * 0.96
                    let tw = 0.5 + 0.5 * sin(t * (0.6 + 1.9 * rnd(i, 3)) + 6.2832 * rnd(i, 4))
                    let al = a0 * (0.3 + 0.7 * tw) * (1 - 0.55 * y / hy)
                    let r = (0.1 + 0.17 * rnd(i, 5)) * u
                    g.fill(oval(x, y, r, r), with: .color(.white.opacity(clamp(al))))
                    if i % 9 == 0 {
                        var c = Path()
                        c.move(to: pt(x - r * 3.4, y)); c.addLine(to: pt(x + r * 3.4, y)); c.move(to: pt(x, y - r * 3.4)); c.addLine(to: pt(x, y + r * 3.4))
                        g.stroke(c, with: .color(.white.opacity(clamp(al * 0.8))), lineWidth: max(0.5, 0.09 * u))
                    }
                }
            case "shoot":
                let per = max(1, d[1]), tau = t.truncatingRemainder(dividingBy: per), c = Int(t / per)
                if tau < 1.2 {
                    let q = tau / 1.2
                    let sx = (0.15 + 0.6 * rnd(c, 11)) * W, sy = (0.06 + 0.3 * rnd(c, 12)) * hy
                    let hx = sx + q * 34 * u, hyy = sy + q * 13 * u, fade = sin(q * 3.1416)
                    for k in 0..<6 {
                        let f0 = Double(k) / 6, f1 = Double(k + 1) / 6
                        g.stroke(seg(pt(hx - f0 * 12 * u, hyy - f0 * 4.6 * u), pt(hx - f1 * 12 * u, hyy - f1 * 4.6 * u)),
                                 with: .color(.white.opacity(clamp(fade * (1 - f0) * 0.9))), lineWidth: max(0.6, 0.28 * u * (1 - f0)))
                    }
                    glow(&g, hx, hyy, 1.6 * u, .white, fade)
                }
            case "ridge":
                let base = d[2], amp = d[3], fq = d[4], ph = d[5], par = d[7], n = 56
                var path = Path()
                path.move(to: pt(0, H))
                for k in 0...n {
                    let x = W * Double(k) / Double(n), sx = (x - ox) / u + par * drift
                    path.addLine(to: pt(x, Y(base + amp * (0.6 * sin(fq * sx + ph) + 0.4 * sin(2.3 * fq * sx + 1.7 * ph)))))
                }
                path.addLine(to: pt(W, H)); path.closeSubpath()
                g.fill(path, with: .color(L.col[1].opacity(d[6])))
            case "ground":
                g.fill(Path(CGRect(x: 0, y: hy, width: W, height: H - hy)), with: .linearGradient(Gradient(colors: [L.col[1], L.col[2]]), startPoint: pt(0, hy), endPoint: pt(0, H)))
            case "reflect":
                var top = g
                top.opacity = clamp(d[1])
                top.drawLayer { c in
                    c.translateBy(x: ox + shift, y: hy)
                    c.scaleBy(x: u, y: -u * 0.78)
                    for M in layers where M.op == "mon" || M.op == "line" { drawShape(&c, M) }
                }
            case "ripple":
                let m = 16
                for i in 0..<m {
                    let fy = pow((Double(i) + 0.5) / Double(m), 1.5), y = hy + fy * (H - hy) * 0.92 + 0.8 * u
                    let dir: Double = i % 2 == 1 ? 1 : -1
                    for j in 0..<4 {
                        let x = frac(rnd(i * 7 + j, 9) + t * 0.006 * Double(1 + i % 3) * dir) * (W + 40 * u) - 20 * u
                        let ln = (4 + 9 * rnd(i * 5 + j, 3)) * u * (0.6 + 1.6 * fy)
                        let al = d[2] * (0.25 + 0.75 * rnd(i + j * 3, 4)) * (0.6 + 0.4 * sin(t * 0.9 + Double(i + j)))
                        g.fill(Path(CGRect(x: x, y: y, width: ln, height: max(0.6, 0.16 * u * (1 + 2 * fy)))), with: .color(L.col[1].opacity(clamp(al))))
                    }
                }
            case "mon", "shape", "line":
                var c = g
                c.translateBy(x: ox + shift, y: hy)
                c.scaleBy(x: u, y: u)
                drawShape(&c, L)
            case "lamp":
                let fq = d[6]
                let fl = fq <= 0 ? 1.0 : 0.78 + 0.22 * sin(t * fq + d[1] * 3.7) * sin(t * fq * 0.37 + d[2])
                let x = X(d[1]) + shift, y = Y(d[2])
                glow(&g, x, y, d[3] * u, L.col[4], d[5] * fl)
                if d[3] < 8 { g.fill(oval(x, y, d[3] * u * 0.09, d[3] * u * 0.09), with: .color(.white.opacity(0.85))) }
            case "flames":
                let n = Int(d[1]), s = d[5] * u
                for i in 0..<n {
                    let x = X(d[2] + (d[3] - d[2]) * ((Double(i) + 0.5) / Double(n)) + (rnd(i, 41 + n) - 0.5) * 2.2)
                    let y = Y(d[4] + (rnd(i, 43 + n) - 0.5) * 0.8)
                    let fl = 0.72 + 0.28 * sin(t * (7 + 5 * rnd(i, 44)) + Double(i) * 2.1) * sin(t * 2.3 + Double(i))
                    glow(&g, x, y - s * 0.4, s * 4.2, L.col[6], 0.42 * fl)
                    g.fill(Path(CGRect(x: x - s * 0.42, y: y, width: s * 0.84, height: s * 0.9)), with: .color(Color(hex: 0xB8684E).opacity(0.9)))
                    g.fill(oval(x, y - s * 0.45 * fl, s * 0.3, s * 0.62 * fl), with: .color(L.col[6]))
                    g.fill(oval(x, y - s * 0.3 * fl, s * 0.13, s * 0.3 * fl), with: .color(Color(hex: 0xFFF6D8)))
                }
            case "flock":
                let n = Int(d[2]), s = d[6] * u, per = max(1, d[7]), dur = d[8], dr = d[9], seed = Int(d[10])
                let tt = t + Double(seed) * 7.3, tau = tt.truncatingRemainder(dividingBy: per), c = Int(tt / per)
                if tau < dur, !L.cols.isEmpty {
                    let q = tau / dur, M = (Double(n) * 1.4 + 4) * s
                    let xl = -M + q * (W + 2 * M), x0 = dr > 0 ? xl : W - xl
                    let y0 = Y(d[4] + (d[5] - d[4]) * rnd(c, seed + 50)) - sin(q * 3.1416) * 3 * u
                    for i in 0..<n {
                        let row = Double((i + 1) / 2), side: Double = i % 2 == 1 ? 1 : -1
                        let bx = x0 - dr * row * s * 2.3 + (rnd(i, seed + 51) - 0.5) * s
                        let by = y0 + side * row * s * 0.95 + sin(t * 0.9 + Double(i) * 1.7) * 0.3 * s
                        let cl = L.cols[i % L.cols.count]
                        if L.a[1] == "long" { longBird(&g, bx, by, s, sin(t * 4.2 + Double(i) * 0.9), dr, cl) }
                        else { bird(&g, bx, by, s, sin(t * 9 + Double(i) * 1.3) * (0.55 + 0.45 * sin(t * 0.7 + Double(i))), cl) }
                    }
                }
            case "wheel":
                let an = t * 6.2832 / max(1, d[7]), s = d[6] * u
                bird(&g, X(d[1] + d[3] * cos(an)), Y(d[2] + d[4] * sin(an)), s * (0.62 + 0.38 * abs(sin(an))), 0.25 + 0.12 * sin(t * 1.3), L.col[5])
            case "swarm":
                let n = Int(d[1]), s = d[7] * u
                for i in 0..<n {
                    let x = X(d[2] + d[4] * sin(t * (0.22 + 0.2 * rnd(i, 61)) + 6.2832 * rnd(i, 62)) * (0.45 + 0.55 * rnd(i, 63)))
                    let y = Y(d[3] + d[5] * sin(t * (0.31 + 0.24 * rnd(i, 64)) + 6.2832 * rnd(i, 65)))
                    bird(&g, x, y, s * (0.8 + 0.4 * rnd(i, 66)), sin(t * 11 + Double(i) * 2.1), L.col[6])
                }
            case "clouds":
                let n = Int(d[1]), Wd = W + 60 * u
                let puffs: [(Double, Double, Double, Double)] = [(0, 0, 3.2, 0.95), (-1.7, 0.2, 2.1, 0.75), (1.8, 0.28, 2.3, 0.7), (0.4, -0.62, 1.7, 0.85), (-0.9, -0.4, 1.2, 0.6)]
                for i in 0..<n {
                    let x = (rnd(i, 71 + n) * Wd + t * d[4] * u * (0.6 + 0.8 * rnd(i, 72))).truncatingRemainder(dividingBy: Wd) - 30 * u
                    let y = Y(d[2] + (d[3] - d[2]) * rnd(i, 73 + n)), sc = d[7] * (0.7 + 0.6 * rnd(i, 74)) * u
                    for q in puffs { g.fill(oval(x + q.0 * sc, y + q.1 * sc, q.2 * sc, q.3 * sc), with: .color(L.col[5].opacity(clamp(d[6] * 0.62)))) }
                }
            case "mist":
                let y0 = d[3], th = d[4] * u, n = 28
                let bands: [(Double, Double)] = [(1.0, 0.45), (0.66, 0.35), (0.36, 0.3)]
                for (k, b) in bands.enumerated() {
                    var path = Path()
                    for j in 0...n {
                        let x = -20 * u + (W + 40 * u) * Double(j) / Double(n)
                        let y = Y(y0 + 0.9 * sin(x / u * 0.045 + t * d[5] + Double(k) * 1.3) + 0.5 * sin(x / u * 0.11 - t * d[5] * 0.6 + Double(k)))
                        if j == 0 { path.move(to: pt(x, y)) } else { path.addLine(to: pt(x, y)) }
                    }
                    g.stroke(path, with: .color(L.col[1].opacity(clamp(d[2] * b.1))), style: round(th * b.0))
                }
            case "swans":
                let n = Int(d[1]), Wd = W + 30 * u, c = L.col[5]
                for i in 0..<n {
                    let dr: Double = i % 2 == 0 ? 1 : -1
                    var x = (rnd(i, 81) * Wd + dr * t * d[4] * u * (0.7 + 0.6 * rnd(i, 82))).truncatingRemainder(dividingBy: Wd)
                    if x < 0 { x += Wd }
                    x -= 15 * u
                    let fy = rnd(i, 83), y = Y(d[2] + (d[3] - d[2]) * fy) + sin(t * 0.8 + Double(i)) * 0.06 * u, s = (2.0 + 1.0 * fy) * u
                    g.fill(oval(x, y + s * 0.42, s * 0.95, s * 0.2), with: .color(c.opacity(0.2)))
                    for k in 1...2 {
                        let kk = Double(k)
                        g.stroke(seg(pt(x - dr * s * (0.9 + 0.5 * kk), y + s * 0.12 * kk), pt(x - dr * s * (1.9 + 0.9 * kk), y + s * (0.12 * kk + 0.1 * sin(t + kk)))),
                                 with: .color(c.opacity(0.25)), lineWidth: max(0.5, s * 0.05))
                    }
                    g.fill(oval(x, y, s, s * 0.4), with: .color(c))
                    g.fill(tri(pt(x - dr * s * 0.55, y - s * 0.2), pt(x - dr * s * 1.3, y - s * 0.62), pt(x - dr * s * 0.9, y + s * 0.1)), with: .color(c))
                    var neck = Path()
                    neck.move(to: pt(x + dr * s * 0.7, y - s * 0.12))
                    neck.addCurve(to: pt(x + dr * s * 0.98, y - s * 1.32), control1: pt(x + dr * s * 1.25, y - s * 0.35), control2: pt(x + dr * s * 0.55, y - s * 1.0))
                    g.stroke(neck, with: .color(c), style: round(s * 0.22))
                    g.fill(oval(x + dr * s * 1.04, y - s * 1.34, s * 0.17, s * 0.13), with: .color(c))
                    g.fill(tri(pt(x + dr * s * 1.15, y - s * 1.4), pt(x + dr * s * 1.42, y - s * 1.26), pt(x + dr * s * 1.15, y - s * 1.25)), with: .color(Color(hex: 0xF2A03D)))
                }
            case "caravan":
                let n = Int(d[1]), s = d[5] * u, dr = d[6], Wd = W + 60 * u, c = L.col[4]
                for i in 0..<n {
                    var x = (0.6 * Wd + dr * (t * d[3] * u) - dr * Double(i) * 8.5 * s).truncatingRemainder(dividingBy: Wd)
                    if x < 0 { x += Wd }
                    x -= 30 * u
                    let y = Y(d[2]) + sin(x / u * 0.05 + 2.0) * 1.2 * u
                    g.fill(oval(x, y - 2.0 * s, 1.7 * s, 0.75 * s), with: .color(c))
                    g.fill(oval(x - dr * 0.15 * s, y - 2.75 * s, 0.75 * s, 0.6 * s), with: .color(c))
                    var neck = Path()
                    neck.move(to: pt(x + dr * 1.45 * s, y - 2.15 * s))
                    neck.addCurve(to: pt(x + dr * 2.35 * s, y - 3.45 * s), control1: pt(x + dr * 2.0 * s, y - 2.3 * s), control2: pt(x + dr * 1.9 * s, y - 3.0 * s))
                    g.stroke(neck, with: .color(c), style: round(0.5 * s))
                    g.fill(oval(x + dr * 2.62 * s, y - 3.48 * s, 0.5 * s, 0.28 * s), with: .color(c))
                    let legs: [Double] = [-1.15, -0.75, 0.85, 1.2]
                    for (k, lx) in legs.enumerated() {
                        let sw = sin(t * 2.4 + Double(i) * 1.1 + Double(k) * 1.57) * 0.5 * s
                        g.stroke(seg(pt(x + lx * s, y - 1.6 * s), pt(x + lx * s + sw, y)), with: .color(c), style: round(0.3 * s))
                    }
                    g.stroke(seg(pt(x - dr * 1.65 * s, y - 2.1 * s), pt(x - dr * 1.9 * s, y - 1.3 * s)), with: .color(c), style: round(0.14 * s))
                }
            case "sail":
                let n = Int(d[1]), Wd = W + 30 * u, c = L.col[5]
                for i in 0..<n {
                    let dr: Double = i % 2 == 0 ? 1 : -1
                    var x = (rnd(i, 91) * Wd + dr * t * d[4] * u * (0.6 + 0.8 * rnd(i, 92))).truncatingRemainder(dividingBy: Wd)
                    if x < 0 { x += Wd }
                    x -= 15 * u
                    let fy = rnd(i, 93), y = Y(d[2] + (d[3] - d[2]) * fy) + sin(t * 0.9 + Double(i)) * 0.08 * u, s = d[6] * (0.6 + 0.7 * fy) * u
                    g.fill(tri(pt(x - s * 0.1, y + s * 0.18), pt(x + s * 0.7, y + s * 0.18), pt(x - s * 0.1, y + s * 1.3)), with: .color(c.opacity(0.2)))
                    var hull = Path()
                    hull.move(to: pt(x - s * 0.9, y - s * 0.12)); hull.addLine(to: pt(x + s * 0.95, y - s * 0.12))
                    hull.addLine(to: pt(x + s * 0.65, y + s * 0.16)); hull.addLine(to: pt(x - s * 0.7, y + s * 0.16)); hull.closeSubpath()
                    g.fill(hull, with: .color(Color(hex: 0x35506E)))
                    g.fill(tri(pt(x - s * 0.06, y - s * 0.2), pt(x - s * 0.06, y - s * 1.9), pt(x + s * 0.8, y - s * 0.2)), with: .color(c))
                    g.fill(tri(pt(x - s * 0.16, y - s * 0.2), pt(x - s * 0.16, y - s * 1.5), pt(x - s * 0.7, y - s * 0.2)), with: .color(c.opacity(0.85)))
                }
            case "motes":
                let n = Int(d[1])
                guard !L.cols.isEmpty else { break }
                for i in 0..<n {
                    let x = frac(rnd(i, 101) + t * d[7] * (0.5 + rnd(i, 102)) * 0.01) * W
                    let y = Y(d[4] + (d[5] - d[4]) * rnd(i, 103)) + sin(t * 0.7 + rnd(i, 104) * 6) * 0.7 * u
                    let sn = sin(t * (0.8 + rnd(i, 106)) + rnd(i, 107) * 6)
                    let al = d[3] * (0.35 + 0.65 * sn * sn), r = d[6] * u * (0.6 + 0.8 * rnd(i, 105)), c = L.cols[i % L.cols.count]
                    glow(&g, x, y, r * 3, c, al * 0.4)
                    g.fill(oval(x, y, r, r), with: .color(c.opacity(clamp(al))))
                }
            case "fall":
                let n = Int(d[2])
                let y0: Double = d[5], y1: Double = d[6], sz: Double = d[8] * u, sl: Double = d[9]
                let kind: String = L.a[1]
                guard !L.cols.isEmpty, y1 != y0 else { break }
                let span: Double = y1 - y0, wide: Double = W + 20 * u
                for i in 0..<n {
                    let di = Double(i)
                    let pace: Double = 0.6 + 0.8 * rnd(i, 113)
                    let q: Double = frac(rnd(i, 112) + t * d[7] * pace / span)
                    var x: Double = frac(rnd(i, 111) + sl * q * 0.25) * wide - 10 * u
                    let y: Double = Y(y0 + span * q)
                    let al: Double = d[4] * (0.4 + 0.6 * rnd(i, 114))
                    let c: Color = L.cols[i % L.cols.count].opacity(clamp(al))
                    if kind == "rain" {
                        g.stroke(seg(pt(x, y), pt(x + sl * sz * 0.25, y + sz)), with: .color(c), style: round(max(0.5, 0.1 * u)))
                    } else {
                        x += sin(t * 0.8 + di * 1.3) * 1.6 * u
                        let r: Double = sz * (0.5 + 0.7 * rnd(i, 115))
                        let flat: Double = 0.35 + 0.3 * abs(sin(t * 1.4 + di))
                        let ry: Double = kind == "snow" ? r : r * flat
                        g.fill(oval(x, y, r, ry), with: .color(c))
                    }
                }
            case "fire":
                let per: Double = d[1], sz: Double = d[8] * u
                let n = Int(d[2])
                guard !L.cols.isEmpty, per > 0, n > 0 else { break }
                for k in 0..<n {
                    let tt: Double = t + Double(k) * per / Double(n) + 3.0
                    let tau: Double = tt.truncatingRemainder(dividingBy: per)
                    let c: Int = Int((tt / per).rounded(.down)) * 7 + k
                    guard tau < 1.9 else { continue }
                    let q: Double = tau / 1.9
                    let cx: Double = X(d[4] + (d[5] - d[4]) * rnd(c, 121))
                    let cy: Double = Y(d[6] + (d[7] - d[6]) * rnd(c, 122))
                    let grow: Double = 1 - pow(1 - q, 3)
                    let R: Double = sz * (0.6 + 0.6 * rnd(c, 123)) * grow
                    let al: Double = pow(1 - q, 1.3)
                    let hue: Color = L.cols[c % L.cols.count]
                    let drop: Double = q * q * sz
                    if q < 0.3 { glow(&g, cx, cy, R * 1.6, .white, 0.5 * (1 - q / 0.3)) }
                    glow(&g, cx, cy, R * 1.5, hue, 0.22 * al)
                    let dot: Double = max(0.6, 0.14 * u)
                    let turn: Double = rnd(c, 124) * 3
                    let lw: Double = max(0.6, 0.16 * u)
                    for j in 0..<16 {
                        let an: Double = 6.2832 * Double(j) / 16 + turn
                        let rr: Double = R * (0.75 + 0.25 * rnd(c * 3 + j, 125))
                        let ca: Double = cos(an), sa: Double = sin(an)
                        let px: Double = cx + ca * rr
                        let py: Double = cy + sa * rr + drop * 0.3
                        let fx: Double = cx + ca * rr * 0.72
                        let fy: Double = cy + sa * rr * 0.72 + drop * 0.2
                        g.stroke(seg(pt(fx, fy), pt(px, py)), with: .color(hue.opacity(clamp(al))), style: round(lw))
                        g.fill(oval(px, py, dot, dot), with: .color(Color.white.opacity(clamp(al))))
                    }
                }
            case "flash":
                let per: Double = d[1]
                guard per > 0 else { break }
                let tau: Double = t.truncatingRemainder(dividingBy: per)
                let c: Int = Int((t / per).rounded(.down))
                if tau < 0.6 {
                    let wave: Double = abs(sin(tau * 3.1416 / 0.6))
                    let flick: Double = 0.65 + 0.35 * sin(tau * 42)
                    let a: Double = d[3] * wave * flick
                    g.fill(Path(CGRect(x: 0, y: 0, width: W, height: H)), with: .color(L.col[2].opacity(clamp(a * 0.45))))
                    var x: Double = (0.15 + 0.7 * rnd(c, 131)) * W
                    var y: Double = 0
                    var bolt = Path()
                    bolt.move(to: pt(x, y))
                    for j in 0..<7 {
                        x += (rnd(c * 5 + j, 132) - 0.5) * 9 * u
                        y += hy * 0.9 / 7
                        bolt.addLine(to: pt(x, y))
                    }
                    g.stroke(bolt, with: .color(Color.white.opacity(clamp(a * 1.6))), style: round(max(0.8, 0.3 * u)))
                }
            case "drift":
                let vx: Double = d[3]
                let across: Double = frac(d[5] + t * vx / 220) * 220 - 60
                let px: Double = vx == 0 ? 0 : across
                let py: Double = d[4] * sin(t * 0.6 + d[5] * 6.2832)
                var c = g
                c.translateBy(x: ox + px * u, y: hy + py * u)
                c.scaleBy(x: u, y: u)
                c.fill(L.path, with: .color(L.col[1].opacity(clamp(d[2]))))
            case "flags":
                let n = Int(d[2])
                let s: Double = d[9] * u
                let kind: String = L.a[1]
                guard n > 0, !L.cols.isEmpty else { break }
                let fx0: Double = d[4], fy0: Double = d[5], fx1: Double = d[6], fy1: Double = d[7], sag: Double = d[8]
                func ax(_ fr: Double) -> Double { X(fx0 + (fx1 - fx0) * fr) + shift }
                func ay(_ fr: Double) -> Double {
                    let dip: Double = sag * 4 * fr * (1 - fr)
                    return Y(fy0 + (fy1 - fy0) * fr + dip)
                }
                var wire = Path()
                for j in 0...n {
                    let fr: Double = Double(j) / Double(n)
                    if j == 0 { wire.move(to: pt(ax(fr), ay(fr))) } else { wire.addLine(to: pt(ax(fr), ay(fr))) }
                }
                g.stroke(wire, with: .color(Color(hex: 0x2A2A33).opacity(0.55)), lineWidth: max(0.5, 0.08 * u))
                for j in 0..<n {
                    let fr: Double = (Double(j) + 0.5) / Double(n)
                    let x: Double = ax(fr), y: Double = ay(fr)
                    let c: Color = L.cols[j % L.cols.count]
                    let dj = Double(j)
                    if kind == "bulb" {
                        let tw: Double = 0.55 + 0.45 * sin(t * (1.5 + rnd(j, 141)) + dj * 1.7)
                        glow(&g, x, y + s * 0.5, s * 3.2, c, 0.5 * tw)
                        g.fill(oval(x, y + s * 0.5, s * 0.5, s * 0.5), with: .color(c.opacity(clamp(0.6 + 0.4 * tw))))
                    } else {
                        let w: Double = s * 0.35 * sin(t * 2.2 + dj * 0.9)
                        var f = Path()
                        f.move(to: pt(x - s * 0.5, y))
                        f.addLine(to: pt(x + s * 0.5, y))
                        if kind == "tri" {
                            f.addLine(to: pt(x + w, y + s * 1.3))
                        } else {
                            f.addLine(to: pt(x + s * 0.5 + w, y + s * 1.2))
                            f.addLine(to: pt(x - s * 0.5 + w, y + s * 1.2))
                        }
                        f.closeSubpath()
                        g.fill(f, with: .color(c))
                    }
                }
            case "jets":
                let n = Int(d[1])
                let c: Color = L.col[6]
                let a: Double = d[7]
                guard n > 0 else { break }
                for i in 0..<n {
                    let di = Double(i)
                    let x: Double = X(d[2] + (d[3] - d[2]) * (di + 0.5) / Double(n))
                    let y: Double = Y(d[4])
                    let wave: Double = 0.5 + 0.5 * sin(t * 1.1 - di * 0.5)
                    let hg: Double = d[5] * u * (0.3 + 0.7 * wave)
                    g.stroke(seg(pt(x, y), pt(x, y - hg)), with: .color(c.opacity(clamp(a))), style: round(max(0.7, 0.34 * u)))
                    g.stroke(seg(pt(x, y), pt(x, y - hg * 0.45)), with: .color(c.opacity(clamp(a * 0.5))), style: round(max(1.0, 0.8 * u)))
                    glow(&g, x, y - hg, 1.1 * u, c, a * 0.5)
                    glow(&g, x, y, 2.6 * u, c, a * 0.4)
                }
            case "koi":
                let n = Int(d[1])
                let Wd: Double = W + 30 * u
                guard !L.cols.isEmpty else { break }
                for i in 0..<n {
                    let di = Double(i)
                    let dr: Double = i % 2 == 0 ? 1 : -1
                    let pace: Double = 0.6 + 0.8 * rnd(i, 152)
                    let far: Double = rnd(i, 151) * Wd + dr * t * d[6] * u * pace
                    var x: Double = far.truncatingRemainder(dividingBy: Wd)
                    if x < 0 { x += Wd }
                    x -= 15 * u
                    let bob: Double = sin(t * 0.5 + di * 2.1) * 1.5 * u
                    let y: Double = Y(d[4] + (d[5] - d[4]) * rnd(i, 153)) + bob
                    let s: Double = d[7] * u * (0.7 + 0.6 * rnd(i, 154))
                    let wag: Double = sin(t * 5 + di * 1.9) * 0.3 * s
                    let c: Color = L.cols[i % L.cols.count].opacity(0.92)
                    g.fill(oval(x + s * 0.2, y + s * 0.5, s * 1.05, s * 0.3), with: .color(Color(hex: 0x0A2A33).opacity(0.18)))
                    let tx: Double = x - dr * s * 1.7
                    g.fill(tri(pt(x - dr * s * 0.8, y), pt(tx, y - s * 0.42 + wag), pt(tx, y + s * 0.42 + wag)), with: .color(c))
                    g.fill(oval(x, y, s, s * 0.34), with: .color(c))
                    g.fill(oval(x + dr * s * 0.35, y - s * 0.04, s * 0.34, s * 0.2), with: .color(Color.white.opacity(0.85)))
                }
            case "smoke":
                let x0: Double = d[1], y0: Double = d[2], hg: Double = d[3], wd: Double = d[4]
                for k in 0..<2 {
                    let kk = Double(k)
                    for j in 0..<10 {
                        let fr: Double = frac(Double(j) / 10 + t * 0.05 + kk * 0.05)
                        let sway: Double = sin(fr * 5 + t * 0.5 + kk * 2.0) * wd * fr * 0.45
                        let x: Double = X(x0 + (kk - 0.5) * wd * 0.25 + sway) + shift
                        let r: Double = (0.5 + 1.6 * fr) * wd * 0.42 * u
                        let al: Double = d[6] * pow(sin(fr * 3.1416), 0.7)
                        glow(&g, x, Y(y0 - hg * fr), r, L.col[5], al)
                    }
                }
            default: break
            }
        }
    }
}

// MARK: - Views

/// Plays the whole day: every scene for a few seconds, with its name and hours.
struct WonderTour: View {
    /// The theme it plays.
    var pack = Wonders.slug
    /// The scene it opens on.
    var first = 0
    /// Holds one scene, laid out as on the Home screen (used by the simulator check).
    var only: Int? = nil
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var start = Date()
    private let each = 6.0

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30)) { tl in
            let raw = max(0, tl.date.timeIntervalSince(start)) + Double(first) * each
            let t = reduceMotion ? (raw / each).rounded(.down) * each + each / 2 : raw
            let p = Wonders.pack(pack)
            let shown = only ?? Int(t / each) % p.count
            ZStack(alignment: .bottom) {
                Canvas(rendersAsynchronously: true) { g, size in
                    var g = g
                    if let only { Wonders.paint(&g, size.width, size.height, t + 20, scene: only, progress: 0.5, horizon: 0.30, pack: pack) }
                    else { _ = Wonders.paintTour(&g, size.width, size.height, t, each: each, pack: pack) }
                }
                .ignoresSafeArea()
                VStack(spacing: 6) {
                    Text(LocalizedStringKey(p.scenes[shown].name)).font(.title2.weight(.bold))
                    Text(Wonders.hours(shown, pack: pack)).font(.subheadline.weight(.medium)).opacity(0.9)
                    HStack(spacing: 5) {
                        ForEach(0..<p.count, id: \.self) { i in
                            Capsule().fill(.white.opacity(i == shown ? 1 : 0.35)).frame(width: i == shown ? 16 : 6, height: 6)
                        }
                    }
                    .padding(.top, 4)
                    Button { dismiss() } label: { Text("Close").font(.headline).padding(.horizontal, 28).padding(.vertical, 10) }
                        .buttonStyle(.glass).padding(.top, 10)
                }
                .foregroundStyle(.white)
                .shadow(color: .black.opacity(0.55), radius: 6, y: 1)
                .padding(.bottom, 36)
            }
        }
        .background(Color.black)
        .statusBarHidden()
    }
}

/// The ten scenes side by side with their hours (in the Home screen theme picker).
struct WonderStrip: View {
    var pack = Wonders.slug
    private struct Pick: Identifiable { let id: Int }
    @State private var tour: Pick?
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(0..<Wonders.pack(pack).count, id: \.self) { i in
                        Button { tour = Pick(id: i); Haptics.tap() } label: {
                            VStack(spacing: 4) {
                                Canvas { g, size in var g = g; Wonders.paint(&g, size.width, size.height, 3, scene: i, pack: pack) }
                                    .frame(width: 96, height: 150).clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                Text(LocalizedStringKey(Wonders.pack(pack).scenes[i].name)).font(.caption2.weight(.semibold)).lineLimit(2).multilineTextAlignment(.center)
                                    .foregroundStyle(Color.primary)
                                Text(Wonders.hours(i, pack: pack)).font(.caption2).foregroundStyle(.secondary)
                            }
                            .frame(width: 96)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            Button { tour = Pick(id: 0); Haptics.tap() } label: { Label("Play the whole day", systemImage: "play.circle.fill") }
                .buttonStyle(.glassProminent)
        }
        .fullScreenCover(item: $tour) { p in WonderTour(pack: pack, first: p.id) }
    }
}
