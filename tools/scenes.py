# One source for the new paid themes: writes the Swift and Kotlin spec lists and painters.
BOX = [
 ("peacock", "Royal Peacock", ["grad 06283D 0B4A4A", "eyes 7", "shimmer 7FFFD4 .12 .2"]),
 ("monsoon", "Monsoon Window", ["grad 3E4C5E 6F8298", "glow .8 .3 30 FFE9B0 .18 0", "parts firefly 6 FFE9B0,FFC27A,9CC8FF twinkle 5 0 .1 .9", "parts drop 70 E3F0FA fall 2.6 .5 0 1"]),
 ("diyas", "Diwali Diyas", ["grad 3A0B14 1A0508", "glow .6 .8 60 FF8A1E .2 2", "band 5A2A12 .84 .16 1", "parts flame 9 FFB340,FFD27A twinkle 3.2 0 .7 .78", "parts dot 14 FFD27A rise .7 .04 0 1"]),
 ("holi", "Holi Splash", ["grad FFF6EC FFE3F1", "parts firefly 22 FF4FA0,FFC400,2ECC71,3FA9F5,9B59B6 drift 5 .05 0 1", "parts dot 30 FF4FA0,FFC400,2ECC71,3FA9F5,9B59B6 rise 1.2 .05 0 1"]),
 ("saffron", "Saffron Sunrise", ["grad FF8A1E FFD39A", "glow .78 .72 46 FFF2C2 .5 .8", "disc .78 .72 16 FFF2C2", "hills C75B12 .78 6 5 0", "hills 9E3F0A .88 4 8 2"]),
 ("pearl", "Pearl & Silk", ["grad F6EFE2 E9DCC6", "ribbons 3 FFFFFF,EAD9B8 .3 10", "weave C9B58F 4 .12", "parts firefly 5 FFFFFF twinkle 2.2 0 0 1", "shimmer FFFFFF .25 .18"]),
 ("sapphire", "Sapphire Night", ["grad 071A4A 030A22", "weave 2C4FB3 5 .12", "glow .78 .45 34 5F8BFF .35 1.5", "glow .78 .45 14 FFFFFF .6 2", "disc .78 .45 7 9CC0FF", "disc .78 .45 3.5 EAF2FF", "parts star 14 FFFFFF twinkle 4.5 0 0 1", "shimmer 9CC0FF .12 .2"]),
 ("rosegold", "Rose Gold Petals", ["grad E8B4A6 C98C7E", "weave FFFFFF 3 .1", "parts petal 18 FFD6DE,F7A8B8,FFFFFF fall 5 .07 0 1", "shimmer FFE9E0 .3 .2"]),
 ("carbon", "Carbon Racing", ["grad 15161A 08090B", "weave 3A3D45 2.5 .5", "glow .85 .5 40 FF2B2B .22 1.5", "streak FF2B2B .45 .95 .35", "streak FFFFFF .5 .5 .35", "streak FF7A7A .6 .6 .5", "band FF2B2B .93 .03 .8"]),
 ("northern", "Northern Lights", ["grad 041226 0A2A3A", "ribbons 3 3DFFB0,7B6BFF,35C9FF .25 9", "parts dot 16 FFFFFF twinkle .7 0 0 .6", "peaks 03101C .86 5 -"]),
 ("cherry", "Cherry Blossom", ["grad DFF1FF FFE6F0", "glow .3 .25 30 FFFFFF .4 0", "parts petal 16 FFB7CE,FF8FB3,FFFFFF fall 3 .06 0 1"]),
 ("chess", "Chess Grandmaster", ["check 15151A EDE6D6 25", "band 000000 0 1 .5", "glow .78 .5 34 E1B95F .4 1.2", "shimmer FFE196 .18 .22"]),
 ("cricket", "Cricket Stadium Lights", ["grad 0A1B33 0F3D24", "parts dot 12 FFFFFF twinkle .7 0 0 .3", "glow .3 .05 40 FFFFFF .55 1.2", "glow .92 .05 40 FFFFFF .55 1.6", "parts star 6 FFFFFF twinkle 3 0 0 .12", "band 1F7A3A .66 .34 1", "band 2A9A4B .72 .07 .6", "band 2A9A4B .86 .07 .6", "glow .62 .8 30 FFFFFF .18 0", "disc .62 .62 2.2 C8102E"]),
 ("nebula", "Galaxy Nebula", ["grad 12062E 05020F", "glow .7 .4 50 8E3DFF .35 .6", "glow .88 .65 36 FF4FA0 .25 .9", "glow .5 .7 30 2E7BFF .22 .7", "parts dot 30 FFFFFF twinkle .6 0 0 1", "parts star 12 FFFFFF twinkle 2.4 0 0 1"]),
 ("lotus", "Lotus Pond", ["grad 0E4D4A 0A2F3A", "rings .7 .7 BFEFE6 3 .15", "rings .9 .45 BFEFE6 3 .12", "glow .7 .68 14 FFE082 .5 1", "parts petal 6 FF9EC4,FFD1E3 twinkle 6 0 .45 .8"]),
 ("typewriter", "Vintage Typewriter", ["grad F3E9D2 E6D7B5", "weave B9A57A 6 .08", "typed 3A2E1F 7", "band 8A1C1C .08 .015 .5"]),
]
WALL = [
 # One special layer: the ten-scene day is painted by Wonders.swift / Wonders.kt from tools/wonders.py.
 ("wonders", "Wonders of the World", ["wonders"]),
 # More themes on the same stage (tools/wonders_more.py): "wonders <pack>".
 ("wonders2", "Wonders of the World II", ["wonders wonders2"]),
 ("india", "Incredible India", ["wonders india"]),
 ("festivals", "Festivals", ["wonders festivals"]),
 ("corners", "Calm Corners", ["wonders corners"]),
 ("nature", "Living Nature", ["wonders nature"]),
 ("mumbai", "Mumbai Skyline at Dusk", ["grad 2B1B4D F08A5D", "glow .5 .62 60 FFC27A .4 0", "skyline 120C22 .72 3 FFD98A", "band 1A1230 .86 .14 1", "waves FFC27A .87 6 1"]),
 ("himalaya", "Himalayan Dawn", ["grad 3A5BA0 FFD9A8", "glow .5 .5 70 FFE2B0 .4 0", "peaks 6E7FA8 .62 4 FFF1D6", "peaks 3E4C74 .74 5 FFE7C2", "hills 222B45 .86 5 4 1"]),
 ("desert", "Starry Desert", ["grad 050A24 1B1740", "parts dot 70 FFFFFF twinkle .5 0 0 .65", "parts star 8 FFFFFF twinkle 1.6 0 0 .5", "hills 6B3E1E .74 10 3 0", "hills 4A2A14 .84 8 4 2"]),
 ("cafe", "Rainy Café Window", ["grad 1E222E 2E2A36", "parts firefly 16 FFB347,FF6B6B,6BC5FF,FFE08A twinkle 9 0 .1 .8", "parts drop 50 BFD4E8 fall 2 .35 0 1"]),
 ("deepsea", "Deep Sea Glow", ["grad 02182E 010812", "rays .5 0 6FD3FF .05 4 .18", "parts firefly 10 6FF7FF,B48CFF,FF8AD8 rise 6 .02 0 1", "parts dot 25 BFEFFF rise .8 .03 0 1"]),
 ("lanterns", "Paper Lanterns", ["grad 0A0F2E 2A1238", "parts dot 40 FFFFFF twinkle .5 0 0 .6", "parts lantern 14 FFB347,FF8A3D,FFD27A rise 4 .025 0 1"]),
 ("marblegold", "Marble & Gold Veins", ["grad F4F1EC E4DED4", "veins B9B2A6 7 1.2 .6 3", "veins C99A3E 4 .8 .8 9", "shimmer FFE6A0 .2 .12"]),
 ("bamboo", "Bamboo Forest", ["grad DDF2D0 9CCB86", "glow .7 .2 60 FFFFE0 .35 .5", "bars 4E8F3A,3F7A30,62A548 9 .28 .9 .6", "parts petal 8 7DBB5A,A6D98A fall 2.5 .03 0 1"]),
 ("library", "Old Library", ["grad 2A1A10 140C07", "bars 5A2E1A,7A4326,3E2414,8A5A2B,4A2A6A,2F4A3A 16 .8 .55 0", "band 1A0F08 .24 .025 1", "band 1A0F08 .49 .025 1", "band 1A0F08 .74 .025 1", "band 000000 0 1 .3", "glow .85 .1 70 FFE2A8 .3 .4", "parts dot 30 FFE9C2 drift .5 .01 0 1"]),
 ("fireflies", "Fireflies in the Field", ["grad 05140F 0E2A1A", "parts dot 20 FFFFFF twinkle .4 0 0 .4", "hills 0A2014 .8 6 5 0", "parts firefly 24 E8FF7A,C8FF5A drift 2.2 .012 .3 1"]),
 ("blueprint", "Blueprint Grid", ["grad 0F3D7A 0A2C5C", "grid FFFFFF 5 .1", "grid FFFFFF 25 .22"]),
 ("courtwood", "Court Hall Wood", ["grad 4A2A16 2A160B", "bars 5C3520,3D2214 6 .92 .9 0", "veins 2A160B 6 .6 .35 5", "shimmer FFD9A0 .08 .1"]),
 ("beach", "Beach at Low Tide", ["grad 8FD3F4 E9F7FF", "glow .75 .16 30 FFFFFF .7 0", "band 3FA7D6 .45 .25 1", "waves FFFFFF .47 9 1.5", "hills F3E2B8 .66 3 3 0", "hills FBF1D6 .7 2 4 1"]),
 ("linen", "Minimal Linen", ["grad EFE9DD E3DBCB", "weave B8AD96 2 .25"]),
]
LINEN = [("EFE9DD","E3DBCB","B8AD96"), ("DCE6EA","C9D6DC","8FA3AD"), ("E6D9D4","D8C6BF","AE938A"), ("2B2D33","1F2126","4A4D57")]
COMBO = [("mumbai","cricket"),("himalaya","saffron"),("desert","nebula"),("cafe","monsoon"),("deepsea","sapphire"),("lanterns","diyas"),("marblegold","pearl"),
         ("bamboo","lotus"),("library","typewriter"),("fireflies","northern"),("blueprint","carbon"),("courtwood","chess"),("beach","cherry"),("linen","rosegold")]

def sw_list(items):
    return ",\n".join('        .init(slug: "%s", name: "%s", layers: [%s])' % (s, n, ", ".join('"%s"' % l for l in L)) for s, n, L in items)
def kt_list(items):
    return ",\n".join('        SceneItem("%s", "%s", listOf(%s))' % (s, n, ", ".join('"%s"' % l for l in L)) for s, n, L in items)

SWIFT = r'''import SwiftUI

// MARK: - New paid themes (Dec 2026): 16 chat box themes + 14 chat backgrounds, drawn from small layer lists.
// The same lists and the same painter are on Android (Scenes.kt). Generated by tools/scenes.py.

enum SceneSpecs {
    struct Item: Identifiable, Hashable { let slug: String; let name: String; let layers: [String]; var id: String { slug } }
    static let boxes: [Item] = [
@@BOX@@
    ]
    static let walls: [Item] = [
@@WALL@@
    ]
    /// Minimal Linen comes in four colours (key "linen", "linen#1" … "linen#3").
    static let linen: [(String, String, String)] = [@@LINEN@@]
    /// Combo = one background + its matching chat box theme, one price.
    static let combos: [(wall: String, box: String)] = [@@COMBO@@]

    static let box: [String: [String]] = Dictionary(uniqueKeysWithValues: boxes.map { ($0.slug, $0.layers) })
    static func wallLayers(_ key: String) -> [String]? {
        let parts = key.split(separator: "#"), slug = String(parts.first ?? "")
        if slug == "linen" {
            let v = linen[min(max(parts.count > 1 ? Int(parts[1]) ?? 0 : 0, 0), linen.count - 1)]
            return ["grad \(v.0) \(v.1)", "weave \(v.2) 2 .25"]
        }
        return walls.first { $0.slug == slug }?.layers
    }
    static func slug(_ key: String) -> String { String(key.split(separator: "#").first ?? "") }
    static func wallID(_ slug: String) -> String { "com.jondhale.iteam.wall." + slug }
    static func comboID(_ wallSlug: String) -> String { "com.jondhale.iteam.combo." + wallSlug }
    static var productIDs: [String] { walls.map { wallID($0.slug) } + combos.map { comboID($0.wall) } }
    static func boxName(_ slug: String) -> String { boxes.first { $0.slug == slug }?.name ?? "" }
    /// Scenes with an open sky: on the Home screen their sky follows the time of day.
    static let skyScenes: Set<String> = ["mumbai", "himalaya", "desert", "lanterns", "fireflies", "beach"]
    /// The scene for the Home screen at this time of day (0 morning, 1 afternoon, 2 evening, 3 night).
    static func homeLayers(_ key: String, part: Int) -> [String] {
        guard var layers = wallLayers(key) else { return [] }
        if Wonders.isPack(slug(key)) { return layers }          // it follows the clock by itself
        let p = min(max(part, 0), 3)
        if skyScenes.contains(slug(key)) {
            let sky = ["grad FFD9B8 FFF6EC", "grad 6FB7F0 DDF0FF", "grad 3B2A6B F08A5D", "grad 050A24 1B1740"][p]
            let body = [["glow .78 .3 34 FFAA50 .5 .5", "disc .78 .3 8 FFB35C"], ["glow .8 .12 30 FFF3B0 .6 .4", "disc .8 .12 7 FFE9A0"],
                        ["glow .24 .3 36 FF7A3D .5 .5", "disc .24 .3 9 FF8A4D"],
                        ["parts dot 50 FFFFFF twinkle .5 0 0 .6", "glow .78 .12 18 F4F1E0 .35 .6", "disc .78 .12 6 F4F1E0"]][p]
            layers = layers.filter { l in
                !l.hasPrefix("grad ") && !l.hasPrefix("glow ") && !(p != 3 && l.hasPrefix("parts ") && l.contains(" FFFFFF twinkle "))
            }
            layers = [sky] + body + layers
        }
        let tint = ["band FFD9B8 0 1 .10", "", "band FF7A3D 0 1 .14", "band 050A24 0 1 .30"][p]
        return tint.isEmpty ? layers : layers + [tint]
    }
    static func first(_ layers: [String], _ i: Int) -> UInt32 {
        let a = (layers.first ?? "").split(separator: " ")
        return a.count > i ? UInt32(a[i], radix: 16) ?? 0 : 0
    }
}

enum ScenePainter {
    private static func rnd(_ i: Int, _ s: Int) -> Double {
        let v = sin(Double(i) * 12.9898 + Double(s) * 78.233) * 43758.5453
        return v - v.rounded(.down)
    }
    private static func frac(_ v: Double) -> Double { v - v.rounded(.down) }
    private static func rect(_ x: Double, _ y: Double, _ w: Double, _ h: Double) -> Path { Path(CGRect(x: x, y: y, width: w, height: h)) }
    private static func oval(_ x: Double, _ y: Double, _ rx: Double, _ ry: Double) -> Path { Path(ellipseIn: CGRect(x: x - rx, y: y - ry, width: rx * 2, height: ry * 2)) }
    private static func poly(_ pts: [(Double, Double)]) -> Path {
        var p = Path(); p.move(to: .init(x: pts[0].0, y: pts[0].1)); pts.dropFirst().forEach { p.addLine(to: .init(x: $0.0, y: $0.1)) }; p.closeSubpath(); return p
    }
    private static func glow(_ g: inout GraphicsContext, _ x: Double, _ y: Double, _ r: Double, _ c: Color, _ a: Double) {
        g.fill(oval(x, y, r, r), with: .radialGradient(Gradient(colors: [c.opacity(a), c.opacity(0)]), center: .init(x: x, y: y), startRadius: 0, endRadius: r))
    }

    /// xmin: keep the moving bits to the right of this fraction (chat cards have text on the left).
    static func paint(_ layers: [String], _ g: inout GraphicsContext, _ w: Double, _ h: Double, _ t: Double, xmin: Double = 0) {
        let k = min(w, h) / 100
        for line in layers {
            let a = line.split(separator: " ").map(String.init)
            guard let op = a.first else { continue }
            func d(_ i: Int) -> Double { i < a.count ? (Double(a[i]) ?? 0) : 0 }
            func hexes(_ i: Int) -> [Color] { i < a.count ? a[i].split(separator: ",").map { Color(hex: UInt32($0, radix: 16) ?? 0) } : [.white] }
            func col(_ i: Int) -> Color { hexes(i).first ?? .white }
            switch op {
            case "wonders":
                Wonders.paintNow(&g, w, h, t, pack: a.count > 1 ? a[1] : Wonders.slug)
            case "grad":
                g.fill(rect(0, 0, w, h), with: .linearGradient(Gradient(colors: [col(1), col(2)]), startPoint: .zero, endPoint: .init(x: 0, y: h)))
            case "band":
                g.fill(rect(0, h * d(2), w, h * d(3)), with: .color(col(1).opacity(d(4))))
            case "glow":
                let pulse = d(6), al = d(5) * (pulse > 0 ? 0.7 + 0.3 * sin(t * pulse) : 1)
                glow(&g, w * d(1), h * d(2), d(3) * k, col(4), al)
            case "disc":
                g.fill(oval(w * d(1), h * d(2), d(3) * k, d(3) * k), with: .color(col(4)))
            case "parts":
                parts(&g, w, h, t, k, xmin, kind: a.count > 1 ? a[1] : "dot", n: Int(d(2)), cols: hexes(3), motion: a.count > 4 ? a[4] : "twinkle",
                      size: d(5), speed: d(6), y0: d(7), y1: a.count > 8 ? d(8) : 1)
            case "ribbons":
                let n = Int(d(1)), cs = hexes(2)
                for i in 0..<n {
                    var p = Path(); var x = 0.0
                    let base = h * (d(3) + Double(i) * 0.09)
                    func yy(_ x: Double) -> Double { base + sin(x / w * 6 + t * 0.6 + Double(i)) * d(4) * k + sin(x / w * 15 + t * 0.9) * d(4) * 0.3 * k }
                    p.move(to: .init(x: 0, y: yy(0)))
                    while x <= w { x += w / 40; p.addLine(to: .init(x: x, y: yy(x))) }
                    let c = cs[i % cs.count]
                    g.stroke(p, with: .color(c.opacity(0.22)), lineWidth: 14 * k)
                    g.stroke(p, with: .color(c.opacity(0.5)), lineWidth: 5 * k)
                }
            case "skyline":
                var x = 0.0, i = 0
                let seed = Int(d(3)), top = h * d(2)
                while x < w {
                    let bw = (6 + rnd(i, seed) * 8) * k, bh = (0.08 + rnd(i, seed + 1) * 0.22) * h
                    g.fill(rect(x, top - bh, bw, bh + h - top), with: .color(col(1)))
                    let rows = min(14, Int(bh / (3 * k))), cc = max(1, Int(bw / (2.6 * k)))
                    for r in 0..<rows { for c2 in 0..<cc where rnd(i * 31 + r * 7 + c2, seed + 2) > 0.55 {
                        let al = 0.45 + 0.55 * sin(t * 0.7 + rnd(i * 13 + r + c2 * 5, seed + 3) * 30)
                        g.fill(rect(x + 0.8 * k + Double(c2) * 2.6 * k, top - bh + 1.5 * k + Double(r) * 3 * k, 1.1 * k, 1.4 * k), with: .color(col(4).opacity(max(0.15, al))))
                    } }
                    x += bw + 0.8 * k; i += 1
                }
            case "peaks":
                let n = max(1, Int(d(3))), base = h * d(2)
                for i in 0..<n {
                    let cx = w * (Double(i) + 0.5) / Double(n) + (rnd(i, 5) - 0.5) * w / Double(n) * 0.6
                    let ph = (0.12 + rnd(i, 6) * 0.2) * h, half = w / Double(n) * (0.7 + rnd(i, 7) * 0.5)
                    g.fill(poly([(cx - half, base), (cx, base - ph), (cx + half, base)]), with: .color(col(1)))
                    if a.count > 4, a[4] != "-" {
                        g.fill(poly([(cx - half * 0.22, base - ph * 0.78), (cx, base - ph), (cx + half * 0.22, base - ph * 0.78)]), with: .color(col(4)))
                    }
                }
                g.fill(rect(0, base - 0.5, w, h - base + 0.5), with: .color(col(1)))
            case "hills":
                var p = Path(); p.move(to: .init(x: 0, y: h)); var x = 0.0
                while x <= w { p.addLine(to: .init(x: x, y: h * d(2) + sin(x / w * d(4) + d(5)) * d(3) * k)); x += w / 40 }
                p.addLine(to: .init(x: w, y: h * d(2) + sin(d(4) + d(5)) * d(3) * k)); p.addLine(to: .init(x: w, y: h)); p.closeSubpath()
                g.fill(p, with: .color(col(1)))
            case "waves":
                let n = max(1, Int(d(3)))
                for i in 0..<n {
                    let y = h * (d(2) + Double(i) * (1 - d(2)) / Double(n)), off = sin(t * d(4) + Double(i)) * 4 * k
                    for j in 0..<6 {
                        let x = frac(rnd(i * 7 + j, 9) + t * 0.01 * d(4)) * w
                        g.fill(rect(x + off, y, (6 + rnd(j, 3) * 10) * k, 0.8 * k), with: .color(col(1).opacity(0.5)))
                    }
                }
            case "grid":
                var p = Path(); let s = max(1, d(2)) * k; var x = 0.0, y = 0.0
                while x <= w { p.move(to: .init(x: x, y: 0)); p.addLine(to: .init(x: x, y: h)); x += s }
                while y <= h { p.move(to: .init(x: 0, y: y)); p.addLine(to: .init(x: w, y: y)); y += s }
                g.stroke(p, with: .color(col(1).opacity(d(3))), lineWidth: 0.3 * k)
            case "check":
                let s = max(2, d(3)) * k; var yi = 0; var y = 0.0
                g.fill(rect(0, 0, w, h), with: .color(col(1)))
                while y < h { var x = (yi % 2 == 0) ? 0.0 : s; while x < w { g.fill(rect(x, y, s, s), with: .color(col(2))); x += s * 2 }; y += s; yi += 1 }
            case "bars":
                let cs = hexes(1), n = max(1, Int(d(2)))
                for i in 0..<n {
                    let bw = w / Double(n) * d(3) * (0.6 + rnd(i, 12) * 0.8)
                    let x = w * (Double(i) + 0.5) / Double(n) + (rnd(i, 11) - 0.5) * w / Double(n) * 0.5 + d(5) * k * sin(t * 0.6 + Double(i))
                    g.fill(rect(x - bw / 2, 0, bw, h), with: .color(cs[i % cs.count].opacity(d(4))))
                }
            case "shimmer":
                let sx = frac(t * d(3) / 1.6) * 1.6 - 0.3
                g.fill(rect(0, 0, w, h), with: .linearGradient(Gradient(stops: [.init(color: .clear, location: 0), .init(color: col(1).opacity(d(2)), location: 0.5), .init(color: .clear, location: 1)]),
                                                               startPoint: .init(x: w * (sx - 0.15), y: 0), endPoint: .init(x: w * (sx + 0.15), y: h)))
            case "veins":
                var p = Path(); let seed = Int(d(5))
                for i in 0..<Int(d(2)) {
                    var x = -0.1 * w + rnd(i, seed) * w * 0.7, y = rnd(i, seed + 1) * h, ang = rnd(i, seed + 2) - 0.2
                    p.move(to: .init(x: x, y: y))
                    for j in 0..<36 { ang += (rnd(i * 37 + j, seed + 3) - 0.5) * 0.7; x += 4 * k * cos(ang); y += 4 * k * sin(ang); p.addLine(to: .init(x: x, y: y)) }
                }
                g.stroke(p, with: .color(col(1).opacity(d(4))), lineWidth: d(3) * k * 0.5)
            case "rings":
                let n = max(1, Int(d(4)))
                for i in 0..<n {
                    let pr = frac(t * d(5) + Double(i) / Double(n)), rx = pr * 30 * k
                    g.stroke(oval(w * d(1), h * d(2), rx, rx * 0.35), with: .color(col(3).opacity((1 - pr) * 0.7)), lineWidth: 0.6 * k)
                }
            case "eyes":
                for i in 0..<Int(d(1)) {
                    let cx = w * (xmin + (1 - xmin) * (0.06 + 0.88 * rnd(i, 21))), cy = h * (0.18 + 0.64 * rnd(i, 22)), s = (9 + rnd(i, 23) * 8) * k
                    let sh = 0.75 + 0.25 * sin(t * 1.2 + Double(i))
                    g.stroke(Path { p in p.move(to: .init(x: cx, y: cy)); p.addLine(to: .init(x: cx - s * 0.3, y: h)) }, with: .color(Color(hex: 0x2E9E6E).opacity(0.6)), lineWidth: 0.5 * k)
                    g.fill(oval(cx, cy, s * 1.5, s * 1.9), with: .color(Color(hex: 0x1F7A5C).opacity(0.8)))
                    g.fill(oval(cx, cy, s * 1.1, s * 1.4), with: .color(Color(hex: 0xC9A227).opacity(0.85 * sh)))
                    g.fill(oval(cx, cy, s * 0.8, s), with: .color(Color(hex: 0x1FB5C9)))
                    g.fill(oval(cx, cy + s * 0.1, s * 0.45, s * 0.55), with: .color(Color(hex: 0x1B2A8A)))
                }
            case "weave":
                var p = Path(); let s = max(1, d(2)) * k; var x = -h
                while x < w { p.move(to: .init(x: x, y: 0)); p.addLine(to: .init(x: x + h, y: h)); p.move(to: .init(x: x + h, y: 0)); p.addLine(to: .init(x: x, y: h)); x += s }
                g.stroke(p, with: .color(col(1).opacity(d(3))), lineWidth: 0.35 * k)
            case "streak":
                let cx = w * (frac(t * d(4)) * 1.6 - 0.3), y = h * d(2)
                g.fill(rect(0, y - 1.2 * k, w, 2.4 * k), with: .linearGradient(Gradient(colors: [.clear, col(1).opacity(d(3)), .clear]),
                                                                              startPoint: .init(x: cx - w * 0.25, y: y), endPoint: .init(x: cx + w * 0.25, y: y)))
            case "rays":
                let n = max(1, Int(d(5))), ox = w * d(1), oy = h * d(2), len = 1.5 * max(w, h)
                for i in 0..<n {
                    let ang = Double.pi / 2 + (Double(i) - Double(n - 1) / 2) * d(6) + 0.05 * sin(t * 0.5 + Double(i))
                    g.fill(poly([(ox, oy), (ox + len * cos(ang - 0.06), oy + len * sin(ang - 0.06)), (ox + len * cos(ang + 0.06), oy + len * sin(ang + 0.06))]), with: .color(col(3).opacity(d(4))))
                }
            case "typed":
                let n = max(1, Int(d(2)))
                for i in 0..<n {
                    let full = w * (1 - xmin) * (0.5 + rnd(i, 31) * 0.35), prog = min(1, max(0, frac(t * 0.08) * Double(n + 1) - Double(i)))
                    g.fill(rect(w * (xmin + 0.06 * (1 - xmin)), h * (0.18 + Double(i) * 0.68 / Double(n)), full * prog, 0.9 * k), with: .color(col(1).opacity(0.55)))
                }
            default: break
            }
        }
    }

    private static func parts(_ g: inout GraphicsContext, _ w: Double, _ h: Double, _ t: Double, _ k: Double, _ xmin: Double,
                              kind: String, n: Int, cols: [Color], motion: String, size: Double, speed: Double, y0: Double, y1: Double) {
        for i in 0..<n {
            let rx = rnd(i, 1), ry = rnd(i, 2), ph = rnd(i, 3), c = cols[i % cols.count]
            var x = rx, y = y0 + ry * (y1 - y0), al = 0.9
            switch motion {
            case "fall": y = y0 + frac(ry + t * speed * (0.6 + ph * 0.8)) * (y1 - y0); x = rx + 0.03 * sin(t * 0.8 + ph * 6)
            case "rise": y = y1 - frac(ry + t * speed * (0.6 + ph * 0.8)) * (y1 - y0); x = rx + 0.03 * sin(t * 0.8 + ph * 6)
            case "drift": x = frac(rx + t * speed * (0.5 + ph)); y += 0.02 * sin(t + ph * 6)
            default: al = max(0, sin(t * (1 + ph * 2) + ph * 6))
            }
            let px = w * (xmin + (1 - xmin) * x), py = h * y, s = max(0.4, size) * k * (0.6 + 0.8 * rnd(i, 4))
            switch kind {
            case "star":
                g.fill(poly([(px, py - s), (px + s * 0.22, py - s * 0.22), (px + s, py), (px + s * 0.22, py + s * 0.22), (px, py + s), (px - s * 0.22, py + s * 0.22), (px - s, py), (px - s * 0.22, py - s * 0.22)]),
                       with: .color(c.opacity(al)))
            case "petal":
                let ang = t * 0.8 + ph * 6
                let p = oval(0, 0, s, s * 0.55).applying(CGAffineTransform(translationX: px, y: py).rotated(by: ang))
                g.fill(p, with: .color(c.opacity(min(0.95, al + 0.2))))
            case "drop":
                g.stroke(Path { p in p.move(to: .init(x: px, y: py)); p.addLine(to: .init(x: px - s * 0.3, y: py + s * 3)) }, with: .color(c.opacity(0.55)), lineWidth: max(0.5, s * 0.3))
            case "flame":
                let fl = 0.75 + 0.25 * sin(t * 9 + ph * 20)
                glow(&g, px, py, s * 3.2, c, 0.4 * fl)
                g.fill(oval(px, py, s * 0.7, s * fl), with: .color(c))
            case "lantern":
                glow(&g, px, py, s * 2.6, c, 0.35)
                g.fill(Path(roundedRect: CGRect(x: px - s * 0.6, y: py - s * 0.8, width: s * 1.2, height: s * 1.6), cornerRadius: s * 0.3), with: .color(c.opacity(0.95)))
            case "firefly":
                glow(&g, px, py, s * 3, c, 0.5 * al)
                g.fill(oval(px, py, s * 0.4, s * 0.4), with: .color(c.opacity(al)))
            default:
                g.fill(oval(px, py, s, s), with: .color(c.opacity(al)))
            }
        }
    }
}

/// A premium chat background. Slow frame rate: it sits behind text all day.
struct SceneWallpaper: View {
    let key: String
    var animated = true
    var body: some View {
        let layers = SceneSpecs.wallLayers(key) ?? []
        if animated {
            TimelineView(.animation(minimumInterval: Wonders.isPack(SceneSpecs.slug(key)) && !ProcessInfo.processInfo.isLowPowerModeEnabled ? 1.0 / 24 : 1.0 / 10)) { tl in
                Canvas(rendersAsynchronously: true) { g, size in
                    var g = g
                    ScenePainter.paint(layers, &g, size.width, size.height, tl.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 3600))
                }
            }
        } else {
            Canvas { g, size in var g = g; ScenePainter.paint(layers, &g, size.width, size.height, 3) }
        }
    }
}
'''

KOTLIN = r'''package com.jondhale.iteam

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// New paid themes (Dec 2026): 16 chat box themes + 14 chat backgrounds, drawn from small layer lists.
// The same lists and painter as iPhone (Scenes.swift). Generated by tools/scenes.py.

data class SceneItem(val slug: String, val name: String, val layers: List<String>)

object SceneSpecs {
    val boxes = listOf(
@@BOX@@
    )
    val walls = listOf(
@@WALL@@
    )
    val linen = listOf(@@LINEN@@)
    val combos = listOf(@@COMBO@@)
    val box: Map<String, List<String>> by lazy { boxes.associate { it.slug to it.layers } }
    fun wallLayers(key: String): List<String>? {
        val parts = key.split("#"); val slug = parts[0]
        if (slug == "linen") { val v = linen[(parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, linen.size - 1)]; return listOf("grad ${v.first} ${v.second}", "weave ${v.third} 2 .25") }
        return walls.firstOrNull { it.slug == slug }?.layers
    }
    /** Scenes with an open sky: on the Home screen their sky follows the time of day. */
    val skyScenes = setOf("mumbai", "himalaya", "desert", "lanterns", "fireflies", "beach")
    /** The scene for the Home screen at this time of day (0 morning, 1 afternoon, 2 evening, 3 night). */
    fun homeLayers(key: String, part: Int): List<String> {
        var layers = wallLayers(key) ?: return emptyList()
        if (Wonders.isPack(key.split("#")[0])) return layers        // it follows the clock by itself
        val p = part.coerceIn(0, 3)
        if (key.split("#")[0] in skyScenes) {
            val sky = listOf("grad FFD9B8 FFF6EC", "grad 6FB7F0 DDF0FF", "grad 3B2A6B F08A5D", "grad 050A24 1B1740")[p]
            val body = listOf(listOf("glow .78 .3 34 FFAA50 .5 .5", "disc .78 .3 8 FFB35C"), listOf("glow .8 .12 30 FFF3B0 .6 .4", "disc .8 .12 7 FFE9A0"),
                listOf("glow .24 .3 36 FF7A3D .5 .5", "disc .24 .3 9 FF8A4D"),
                listOf("parts dot 50 FFFFFF twinkle .5 0 0 .6", "glow .78 .12 18 F4F1E0 .35 .6", "disc .78 .12 6 F4F1E0"))[p]
            layers = layers.filter { l -> !l.startsWith("grad ") && !l.startsWith("glow ") && !(p != 3 && l.startsWith("parts ") && l.contains(" FFFFFF twinkle ")) }
            layers = listOf(sky) + body + layers
        }
        val tint = listOf("band FFD9B8 0 1 .10", "", "band FF7A3D 0 1 .14", "band 050A24 0 1 .30")[p]
        return if (tint.isEmpty()) layers else layers + tint
    }
    fun first(layers: List<String>, i: Int): Long = layers.firstOrNull()?.split(" ")?.getOrNull(i)?.toLongOrNull(16) ?: 0L
}

private fun rnd(i: Int, s: Int): Double { val v = sin(i * 12.9898 + s * 78.233) * 43758.5453; return v - floor(v) }
private fun frac(v: Double) = v - floor(v)

fun DrawScope.paintScene(layers: List<String>, w: Double, h: Double, t: Double, xmin: Double = 0.0) {
    val k = min(w, h) / 100
    fun f(x: Double) = x.toFloat()
    fun hex(s: String) = Color(0xFF000000 or (s.toLongOrNull(16) ?: 0L))
    fun Color.a(al: Double) = copy(alpha = al.toFloat().coerceIn(0f, 1f))
    fun rect(c: Color, x: Double, y: Double, ww: Double, hh: Double) = drawRect(c, Offset(f(x), f(y)), Size(f(ww), f(hh)))
    fun oval(c: Color, x: Double, y: Double, rx: Double, ry: Double) = drawOval(c, Offset(f(x - rx), f(y - ry)), Size(f(rx * 2), f(ry * 2)))
    fun poly(c: Color, vararg p: Pair<Double, Double>) { val path = Path(); path.moveTo(f(p[0].first), f(p[0].second)); p.drop(1).forEach { path.lineTo(f(it.first), f(it.second)) }; path.close(); drawPath(path, c) }
    fun glow(x: Double, y: Double, r: Double, c: Color, al: Double) { if (r > 0.5) drawCircle(Brush.radialGradient(listOf(c.a(al), c.a(0.0)), Offset(f(x), f(y)), f(r)), f(r), Offset(f(x), f(y))) }
    fun line(c: Color, x1: Double, y1: Double, x2: Double, y2: Double, lw: Double) = drawLine(c, Offset(f(x1), f(y1)), Offset(f(x2), f(y2)), f(lw))
    for (ln in layers) {
        val a = ln.split(" ")
        fun d(i: Int) = a.getOrNull(i)?.toDoubleOrNull() ?: 0.0
        fun hexes(i: Int) = a.getOrNull(i)?.split(",")?.map { hex(it) } ?: listOf(Color.White)
        fun col(i: Int) = hexes(i).first()
        when (a[0]) {
            "wonders" -> paintWondersNow(w, h, t, a.getOrNull(1) ?: Wonders.SLUG)
            "grad" -> drawRect(Brush.verticalGradient(listOf(col(1), col(2)), 0f, f(h)))
            "band" -> rect(col(1).a(d(4)), 0.0, h * d(2), w, h * d(3))
            "glow" -> { val pulse = d(6); glow(w * d(1), h * d(2), d(3) * k, col(4), d(5) * (if (pulse > 0) 0.7 + 0.3 * sin(t * pulse) else 1.0)) }
            "disc" -> oval(col(4), w * d(1), h * d(2), d(3) * k, d(3) * k)
            "parts" -> {
                val kind = a.getOrElse(1) { "dot" }; val n = d(2).toInt(); val cols = hexes(3); val motion = a.getOrElse(4) { "twinkle" }
                val size = d(5); val speed = d(6); val y0 = d(7); val y1 = if (a.size > 8) d(8) else 1.0
                for (i in 0 until n) {
                    val rx = rnd(i, 1); val ry = rnd(i, 2); val ph = rnd(i, 3); val c = cols[i % cols.size]
                    var x = rx; var y = y0 + ry * (y1 - y0); var al = 0.9
                    when (motion) {
                        "fall" -> { y = y0 + frac(ry + t * speed * (0.6 + ph * 0.8)) * (y1 - y0); x = rx + 0.03 * sin(t * 0.8 + ph * 6) }
                        "rise" -> { y = y1 - frac(ry + t * speed * (0.6 + ph * 0.8)) * (y1 - y0); x = rx + 0.03 * sin(t * 0.8 + ph * 6) }
                        "drift" -> { x = frac(rx + t * speed * (0.5 + ph)); y += 0.02 * sin(t + ph * 6) }
                        else -> al = max(0.0, sin(t * (1 + ph * 2) + ph * 6))
                    }
                    val px = w * (xmin + (1 - xmin) * x); val py = h * y; val s = max(0.4, size) * k * (0.6 + 0.8 * rnd(i, 4))
                    when (kind) {
                        "star" -> poly(c.a(al), px to py - s, px + s * 0.22 to py - s * 0.22, px + s to py, px + s * 0.22 to py + s * 0.22, px to py + s, px - s * 0.22 to py + s * 0.22, px - s to py, px - s * 0.22 to py - s * 0.22)
                        "petal" -> rotate(f(Math.toDegrees(t * 0.8 + ph * 6)), Offset(f(px), f(py))) { oval(c.a(min(0.95, al + 0.2)), px, py, s, s * 0.55) }
                        "drop" -> line(c.a(0.55), px, py, px - s * 0.3, py + s * 3, max(0.5, s * 0.3))
                        "flame" -> { val fl = 0.75 + 0.25 * sin(t * 9 + ph * 20); glow(px, py, s * 3.2, c, 0.4 * fl); oval(c, px, py, s * 0.7, s * fl) }
                        "lantern" -> { glow(px, py, s * 2.6, c, 0.35); drawRoundRect(c.a(0.95), Offset(f(px - s * 0.6), f(py - s * 0.8)), Size(f(s * 1.2), f(s * 1.6)), CornerRadius(f(s * 0.3))) }
                        "firefly" -> { glow(px, py, s * 3, c, 0.5 * al); oval(c.a(al), px, py, s * 0.4, s * 0.4) }
                        else -> oval(c.a(al), px, py, s, s)
                    }
                }
            }
            "ribbons" -> { val n = d(1).toInt(); val cs = hexes(2)
                for (i in 0 until n) {
                    val base = h * (d(3) + i * 0.09)
                    fun yy(x: Double) = base + sin(x / w * 6 + t * 0.6 + i) * d(4) * k + sin(x / w * 15 + t * 0.9) * d(4) * 0.3 * k
                    val p = Path(); p.moveTo(0f, f(yy(0.0))); var x = 0.0
                    while (x <= w) { x += w / 40; p.lineTo(f(x), f(yy(x))) }
                    val c = cs[i % cs.size]
                    drawPath(p, c.a(0.22), style = Stroke(f(14 * k))); drawPath(p, c.a(0.5), style = Stroke(f(5 * k)))
                } }
            "skyline" -> { var x = 0.0; var i = 0; val seed = d(3).toInt(); val top = h * d(2)
                while (x < w) {
                    val bw = (6 + rnd(i, seed) * 8) * k; val bh = (0.08 + rnd(i, seed + 1) * 0.22) * h
                    rect(col(1), x, top - bh, bw, bh + h - top)
                    val rows = min(14, (bh / (3 * k)).toInt()); val cc = max(1, (bw / (2.6 * k)).toInt())
                    for (r in 0 until rows) for (c2 in 0 until cc) if (rnd(i * 31 + r * 7 + c2, seed + 2) > 0.55) {
                        val al = 0.45 + 0.55 * sin(t * 0.7 + rnd(i * 13 + r + c2 * 5, seed + 3) * 30)
                        rect(col(4).a(max(0.15, al)), x + 0.8 * k + c2 * 2.6 * k, top - bh + 1.5 * k + r * 3 * k, 1.1 * k, 1.4 * k)
                    }
                    x += bw + 0.8 * k; i++
                } }
            "peaks" -> { val n = max(1, d(3).toInt()); val base = h * d(2)
                for (i in 0 until n) {
                    val cx = w * (i + 0.5) / n + (rnd(i, 5) - 0.5) * w / n * 0.6
                    val ph = (0.12 + rnd(i, 6) * 0.2) * h; val half = w / n * (0.7 + rnd(i, 7) * 0.5)
                    poly(col(1), cx - half to base, cx to base - ph, cx + half to base)
                    if (a.size > 4 && a[4] != "-") poly(col(4), cx - half * 0.22 to base - ph * 0.78, cx to base - ph, cx + half * 0.22 to base - ph * 0.78)
                }
                rect(col(1), 0.0, base - 0.5, w, h - base + 0.5) }
            "hills" -> { val p = Path(); p.moveTo(0f, f(h)); var x = 0.0
                while (x <= w) { p.lineTo(f(x), f(h * d(2) + sin(x / w * d(4) + d(5)) * d(3) * k)); x += w / 40 }
                p.lineTo(f(w), f(h * d(2) + sin(d(4) + d(5)) * d(3) * k)); p.lineTo(f(w), f(h)); p.close(); drawPath(p, col(1)) }
            "waves" -> { val n = max(1, d(3).toInt())
                for (i in 0 until n) { val y = h * (d(2) + i * (1 - d(2)) / n); val off = sin(t * d(4) + i) * 4 * k
                    for (j in 0 until 6) { val x = frac(rnd(i * 7 + j, 9) + t * 0.01 * d(4)) * w; rect(col(1).a(0.5), x + off, y, (6 + rnd(j, 3) * 10) * k, 0.8 * k) } } }
            "grid" -> { val s = max(1.0, d(2)) * k; var x = 0.0; var y = 0.0; val c = col(1).a(d(3))
                while (x <= w) { line(c, x, 0.0, x, h, 0.3 * k); x += s }
                while (y <= h) { line(c, 0.0, y, w, y, 0.3 * k); y += s } }
            "check" -> { val s = max(2.0, d(3)) * k; var yi = 0; var y = 0.0
                rect(col(1), 0.0, 0.0, w, h)
                while (y < h) { var x = if (yi % 2 == 0) 0.0 else s; while (x < w) { rect(col(2), x, y, s, s); x += s * 2 }; y += s; yi++ } }
            "bars" -> { val cs = hexes(1); val n = max(1, d(2).toInt())
                for (i in 0 until n) {
                    val bw = w / n * d(3) * (0.6 + rnd(i, 12) * 0.8)
                    val x = w * (i + 0.5) / n + (rnd(i, 11) - 0.5) * w / n * 0.5 + d(5) * k * sin(t * 0.6 + i)
                    rect(cs[i % cs.size].a(d(4)), x - bw / 2, 0.0, bw, h)
                } }
            "shimmer" -> { val sx = frac(t * d(3) / 1.6) * 1.6 - 0.3
                drawRect(Brush.linearGradient(listOf(Color.Transparent, col(1).a(d(2)), Color.Transparent), Offset(f(w * (sx - 0.15)), 0f), Offset(f(w * (sx + 0.15)), f(h)))) }
            "veins" -> { val p = Path(); val seed = d(5).toInt()
                for (i in 0 until d(2).toInt()) {
                    var x = -0.1 * w + rnd(i, seed) * w * 0.7; var y = rnd(i, seed + 1) * h; var ang = rnd(i, seed + 2) - 0.2
                    p.moveTo(f(x), f(y))
                    for (j in 0 until 36) { ang += (rnd(i * 37 + j, seed + 3) - 0.5) * 0.7; x += 4 * k * cos(ang); y += 4 * k * sin(ang); p.lineTo(f(x), f(y)) }
                }
                drawPath(p, col(1).a(d(4)), style = Stroke(f(d(3) * k * 0.5))) }
            "rings" -> { val n = max(1, d(4).toInt())
                for (i in 0 until n) { val pr = frac(t * d(5) + i.toDouble() / n); val rx = pr * 30 * k
                    drawOval(col(3).a((1 - pr) * 0.7), Offset(f(w * d(1) - rx), f(h * d(2) - rx * 0.35)), Size(f(rx * 2), f(rx * 0.7)), style = Stroke(f(0.6 * k))) } }
            "eyes" -> for (i in 0 until d(1).toInt()) {
                val cx = w * (xmin + (1 - xmin) * (0.06 + 0.88 * rnd(i, 21))); val cy = h * (0.18 + 0.64 * rnd(i, 22)); val s = (9 + rnd(i, 23) * 8) * k
                val sh = 0.75 + 0.25 * sin(t * 1.2 + i)
                line(Color(0xFF2E9E6E).a(0.6), cx, cy, cx - s * 0.3, h, 0.5 * k)
                oval(Color(0xFF1F7A5C).a(0.8), cx, cy, s * 1.5, s * 1.9); oval(Color(0xFFC9A227).a(0.85 * sh), cx, cy, s * 1.1, s * 1.4)
                oval(Color(0xFF1FB5C9), cx, cy, s * 0.8, s); oval(Color(0xFF1B2A8A), cx, cy + s * 0.1, s * 0.45, s * 0.55)
            }
            "weave" -> { val s = max(1.0, d(2)) * k; var x = -h; val c = col(1).a(d(3))
                while (x < w) { line(c, x, 0.0, x + h, h, 0.35 * k); line(c, x + h, 0.0, x, h, 0.35 * k); x += s } }
            "streak" -> { val cx = w * (frac(t * d(4)) * 1.6 - 0.3); val y = h * d(2)
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, col(1).a(d(3)), Color.Transparent), f(cx - w * 0.25), f(cx + w * 0.25)), Offset(0f, f(y - 1.2 * k)), Size(f(w), f(2.4 * k))) }
            "rays" -> { val n = max(1, d(5).toInt()); val ox = w * d(1); val oy = h * d(2); val len = 1.5 * max(w, h)
                for (i in 0 until n) { val ang = Math.PI / 2 + (i - (n - 1) / 2.0) * d(6) + 0.05 * sin(t * 0.5 + i)
                    poly(col(3).a(d(4)), ox to oy, ox + len * cos(ang - 0.06) to oy + len * sin(ang - 0.06), ox + len * cos(ang + 0.06) to oy + len * sin(ang + 0.06)) } }
            "typed" -> { val n = max(1, d(2).toInt())
                for (i in 0 until n) { val full = w * (1 - xmin) * (0.5 + rnd(i, 31) * 0.35); val prog = min(1.0, max(0.0, frac(t * 0.08) * (n + 1) - i))
                    rect(col(1).a(0.55), w * (xmin + 0.06 * (1 - xmin)), h * (0.18 + i * 0.68 / n), full * prog, 0.9 * k) } }
        }
    }
}
'''
sw = (SWIFT.replace("@@BOX@@", sw_list(BOX)).replace("@@WALL@@", sw_list(WALL))
      .replace("@@LINEN@@", ", ".join('("%s", "%s", "%s")' % v for v in LINEN))
      .replace("@@COMBO@@", ", ".join('("%s", "%s")' % v for v in COMBO)))
kt = (KOTLIN.replace("@@BOX@@", kt_list(BOX)).replace("@@WALL@@", kt_list(WALL))
      .replace("@@LINEN@@", ", ".join('Triple("%s", "%s", "%s")' % v for v in LINEN))
      .replace("@@COMBO@@", ", ".join('"%s" to "%s"' % v for v in COMBO)))
open('/home/claude/iteam/iTeam/Features/Rewards/Scenes.swift', 'w').write(sw)
open('/home/claude/iteam/android/app/src/main/java/com/jondhale/iteam/Scenes.kt', 'w').write(kt)
print(len(BOX), len(WALL), len(COMBO))
