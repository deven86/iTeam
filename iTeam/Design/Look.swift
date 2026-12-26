import SwiftUI
import UIKit

/// The three looks the user can choose in Settings → Appearance.
enum UIStyle: String, CaseIterable, Identifiable {
    /// Prism Glass: animated wallpapers, glass everywhere, vivid gradients.
    case vivid
    /// Zen Calm: calm palettes, optional glass, music-player-style skins.
    case calm
    /// Plain iOS look with a soft pastel accent.
    case classic
    /// The four looks of 26 Dec 2026 (Designs.swift, LoomCore.swift). Loom is a paid theme; the others are free.
    case loom, living, shape, serene

    /// The order in Settings.
    static let shown: [UIStyle] = [.loom, .living, .shape, .serene, .vivid, .calm, .classic]

    var id: String { rawValue }

    var title: String {
        switch self {
        case .vivid: "Prism Glass"
        case .calm: "Zen Calm"
        case .classic: "Pastel Breeze"
        case .loom: "Loom"
        case .living: "Living Glass"
        case .shape: "Shape"
        case .serene: "Calm"
        }
    }

    var subtitle: String {
        switch self {
        case .vivid: "Animated wallpapers, glass cards, colourful"
        case .calm: "Quiet colours, low glare, skins"
        case .classic: "Regular iOS look, soft pastel colours"
        case .loom: "Your day as cloth: what is done is woven, what is to come is loose thread, and things that depend on each other are tied"
        case .living: "Glass over hills that move. The sun sets when you go to night"
        case .shape: "Big colour and soft shapes. The first thing to do is the largest"
        case .serene: "Quiet and quick. One list, one thing open"
        }
    }

    var icon: String {
        switch self {
        case .vivid: "sparkles"
        case .calm: "eye"
        case .classic: "paintpalette"
        case .loom: "point.3.filled.connected.trianglepath.dotted"
        case .living: "sun.haze"
        case .shape: "seal"
        case .serene: "leaf"
        }
    }
}

/// Everything a screen needs to draw itself in the chosen look.
struct Look {
    var style: UIStyle = .classic
    var accent: Color = .blue
    var accent2: Color = .cyan
    var colorScheme: ColorScheme? = nil
    /// Cards and rows are glass (otherwise solid surfaces).
    var glassCards = false
    var glassClear = false
    /// A wallpaper sits behind screens (iLife look, or a Third Eye skin).
    var hasWallpaper = false
    var surface: Color = Color(.secondarySystemGroupedBackground)
    var separator: Color = Color(.separator)
    var textSecondary: Color = .secondary
    var success: Color = .green
    var warning: Color = .orange
    var danger: Color = .red
    /// Outgoing chat bubble.
    var bubbleOut: AnyShapeStyle = AnyShapeStyle(Color.blue)
    var bubbleOutText: Color = .white
    /// Incoming chat bubble (ignored when `glassCards` is on: incoming bubbles are glass).
    var bubbleIn: Color = Color(.secondarySystemBackground)
    var bubbleInText: Color = .primary

    var gradient: LinearGradient {
        LinearGradient(colors: [accent, accent2], startPoint: .topLeading, endPoint: .bottomTrailing)
    }
}

extension EnvironmentValues {
    @Entry var look: Look = Look()
}

/// Stores the appearance settings and turns them into a `Look`.
@MainActor
final class LookManager: ObservableObject {
    static let shared = LookManager()
    private let d = UserDefaults.standard

    @Published var style: UIStyle { didSet { d.set(style.rawValue, forKey: "look.style") } }

    /// Loom, Living Glass, Shape and Calm: 0 = follow the phone, 1 = day, 2 = night.
    @Published var designNight: Int { didSet { d.set(designNight, forKey: "look.designNight") } }
    /// Loom is a paid theme: without the right to it the look falls back to Prism Glass (kept, so it is there at once when the app opens).
    @Published private(set) var loomOK: Bool
    func checkLoom() { let ok = Store.shared.ownsLoom; if ok != loomOK { loomOK = ok; d.set(ok, forKey: "look.loomOK") } }
    /// The look on screen now.
    var shownStyle: UIStyle { style == .loom && !loomOK ? .vivid : style }

    // iLife look
    @Published var vivid: VividTheme { didSet { d.set(vivid.rawValue, forKey: "look.vivid") } }
    @Published var vividAuto: Bool { didSet { d.set(vividAuto, forKey: "look.vividAuto") } }
    @Published var vividPhoto: Bool { didSet { d.set(vividPhoto, forKey: "look.vividPhoto") } }

    // Third Eye look
    @Published var calm: CalmTheme { didSet { d.set(calm.rawValue, forKey: "look.calm") } }
    @Published var skin: Skin { didSet { d.set(skin.rawValue, forKey: "look.skin") } }
    @Published var skinDim: Double { didSet { d.set(skinDim, forKey: "look.skinDim") } }
    @Published var glassLook: GlassLook { didSet { d.set(glassLook.rawValue, forKey: "look.glass") } }

    // Classic look
    @Published var pastel: PastelAccent { didSet { d.set(pastel.rawValue, forKey: "look.pastel") } }
    /// 0 = system, 1 = light, 2 = dark
    @Published var classicAppearance: Int { didSet { d.set(classicAppearance, forKey: "look.classicAppearance") } }

    /// Bumped whenever a wallpaper photo changes, so cached images reload.
    @Published var photoVersion = 0

    private init() {
        designNight = d.integer(forKey: "look.designNight")
        loomOK = d.bool(forKey: "look.loomOK")
        style = UIStyle(rawValue: d.string(forKey: "look.style") ?? "") ?? .vivid
        vivid = VividTheme(rawValue: d.string(forKey: "look.vivid") ?? "") ?? .natureGlass
        vividAuto = d.bool(forKey: "look.vividAuto")
        vividPhoto = d.bool(forKey: "look.vividPhoto")
        calm = CalmTheme(rawValue: d.string(forKey: "look.calm") ?? "") ?? .liquidGlass
        skin = Skin(rawValue: d.string(forKey: "look.skin") ?? "") ?? .none
        skinDim = d.object(forKey: "look.skinDim") as? Double ?? 0.3
        glassLook = GlassLook(rawValue: d.string(forKey: "look.glass") ?? "") ?? .frosted
        pastel = PastelAccent(rawValue: d.string(forKey: "look.pastel") ?? "") ?? .sky
        classicAppearance = d.object(forKey: "look.classicAppearance") as? Int ?? 0
    }

    /// The iLife theme on screen right now.
    var currentVivid: VividTheme { vividAuto ? VividTheme.forNow() : vivid }

    func resolve(systemScheme: ColorScheme, reduceTransparency: Bool) -> Look {
        var l = Look()
        l.style = shownStyle
        switch shownStyle {
        case .loom, .living, .shape, .serene:
            let scheme: ColorScheme? = designNight == 1 ? .light : designNight == 2 ? .dark : nil
            let c = DesignColors.of(shownStyle, night: (scheme ?? systemScheme) == .dark)
            l.accent = c.acc
            l.accent2 = c.acc.opacity(0.75)
            l.colorScheme = scheme
            l.glassCards = shownStyle == .living && !reduceTransparency
            l.hasWallpaper = shownStyle == .living
            l.surface = c.card
            l.separator = c.line
            l.textSecondary = c.soft
            l.success = Color(hex: c.night ? 0x6EE7A8 : 0x17804A)
            l.warning = Color(hex: c.night ? 0xFDBA74 : 0xB45309)
            l.danger = Color(hex: c.night ? 0xFF8F8F : 0xC2272D)
            l.bubbleOut = AnyShapeStyle(c.mine)
            l.bubbleOutText = c.mineInk
            l.bubbleIn = c.theirs
            l.bubbleInText = c.theirsInk

        case .vivid:
            let t = currentVivid
            l.accent = t.accent
            l.accent2 = t.accent2
            l.colorScheme = t.colorScheme
            l.glassCards = !reduceTransparency
            l.hasWallpaper = true
            l.surface = t.colorScheme == .dark ? Color.white.opacity(0.08) : Color.white.opacity(0.7)
            l.separator = Color.white.opacity(0.15)
            l.bubbleOut = AnyShapeStyle(t.gradient)
            l.bubbleOutText = t.colorScheme == .dark ? .black : .white
            l.bubbleIn = t.colorScheme == .dark ? Color.white.opacity(0.12) : Color.white.opacity(0.8)
            l.bubbleInText = .primary

        case .calm:
            let skinOn = skin != .none
            var p = (skinOn ? (calm == .highContrast ? CalmTheme.highContrast : CalmTheme.liquidGlass) : calm)
                .palette(systemScheme: skinOn ? .dark : systemScheme)
            if skinOn {
                // Over a wallpaper the calm colours are too faint: brighter versions, same meaning.
                p.accent = Color(hex: 0x5FD3DC)
                p.success = Color(hex: 0x5BD08F)
                p.danger = Color(hex: 0xFF7B73)
                p.warning = Color(hex: 0xFFB36B)
                p.textSecondary = Color.white.opacity(0.78)
            }
            let glassOK = calm.allowsGlass && !reduceTransparency
            l.accent = p.accent
            l.accent2 = p.accent.opacity(0.7)
            l.colorScheme = skinOn ? .dark : calm.colorScheme
            l.glassCards = glassOK && (skinOn || glassLook != .off)
            l.glassClear = glassLook == .clear
            l.hasWallpaper = skinOn
            l.surface = p.surface
            l.separator = p.separator
            l.textSecondary = p.textSecondary
            l.success = p.success
            l.warning = p.warning
            l.danger = p.danger
            l.bubbleOut = AnyShapeStyle(p.accent)
            l.bubbleOutText = .white
            l.bubbleIn = p.surface
            l.bubbleInText = p.textPrimary

        case .classic:
            let scheme: ColorScheme? = classicAppearance == 1 ? .light : (classicAppearance == 2 ? .dark : nil)
            let dark = (scheme ?? systemScheme) == .dark
            l.accent = pastel.strong
            l.accent2 = pastel.soft
            l.colorScheme = scheme
            l.glassCards = false
            l.hasWallpaper = false
            l.bubbleOut = AnyShapeStyle(dark ? pastel.softDark : pastel.soft)
            l.bubbleOutText = .primary
            l.bubbleIn = Color(.secondarySystemBackground)
            l.bubbleInText = .primary
        }
        // Settings → Appearance → Chat bubble: my own bubble colour and text colour.
        if shownStyle.isDesign { return l }
        if let hex = d.object(forKey: "bubble.color") as? Int, hex >= 0 {
            l.bubbleOut = AnyShapeStyle(Color(hex: UInt32(hex)))
            switch d.string(forKey: "bubble.text") ?? "auto" {
            case "white": l.bubbleOutText = .white
            case "black": l.bubbleOutText = .black
            default: l.bubbleOutText = BubbleColors.isLight(UInt32(hex)) ? .black : .white
            }
        }
        if let hex = d.object(forKey: "bubble.inColor") as? Int, hex >= 0 {
            l.bubbleIn = Color(hex: UInt32(hex))
            l.bubbleInText = BubbleColors.isLight(UInt32(hex)) ? .black : .white
        }
        return l
    }
}

/// Applies the chosen look to the whole app.
struct LookHost<Content: View>: View {
    @ObservedObject private var manager = LookManager.shared
    @Environment(\.colorScheme) private var systemScheme
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @ViewBuilder var content: Content
    /// Dark mode at night (8 pm – 5 am) when the look follows the system.
    @AppStorage(SkySettings.nightDarkKey) private var nightDark = true
    @State private var isNight = DayPart.now() == .night
    private let tick = Timer.publish(every: 60, on: .main, in: .common).autoconnect()

    private func shown(_ night: Bool) -> Look {
        var l = manager.resolve(systemScheme: night ? .dark : systemScheme, reduceTransparency: reduceTransparency)
        if night, l.style.isDesign, l.colorScheme == nil { l.colorScheme = .dark }
        return l
    }

    var body: some View {
        let night = nightDark && isNight
        let look = shown(night)
        content
            .environment(\.look, look)
            .tint(look.accent)
            .preferredColorScheme(look.colorScheme ?? (night ? .dark : nil))
            .onReceive(Store.shared.objectWillChange) { _ in DispatchQueue.main.async { manager.checkLoom() } }
            .onAppear { manager.checkLoom() }
            .onReceive(tick) { _ in
                let n = DayPart.now() == .night
                if n != isNight { isNight = n }   // only changes twice a day — no redraws otherwise
            }
    }
}

// MARK: - Wallpaper photos

/// The user's own wallpaper photos (app-wide, or per chat), downscaled and saved once.
enum WallpaperStore {
    private static var dir: URL {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Wallpapers", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }

    private static var cache: [String: UIImage] = [:]

    static func url(_ key: String) -> URL { dir.appendingPathComponent("\(key).jpg") }

    static func image(_ key: String, version: Int) -> UIImage? {
        let k = "\(key)#\(version)"
        if let img = cache[k] { return img }
        guard let img = UIImage(contentsOfFile: url(key).path) else { return nil }
        cache[k] = img
        return img
    }

    @discardableResult
    static func save(_ data: Data, key: String) -> Bool {
        guard let src = UIImage(data: data) else { return false }
        let maxSide: CGFloat = 2400
        let scale = min(1, maxSide / max(src.size.width, src.size.height))
        let size = CGSize(width: src.size.width * scale, height: src.size.height * scale)
        let img = UIGraphicsImageRenderer(size: size).image { _ in src.draw(in: CGRect(origin: .zero, size: size)) }
        guard let jpg = img.jpegData(compressionQuality: 0.85) else { return false }
        do { try jpg.write(to: url(key), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) } catch { return false }
        cache = [:]
        return true
    }

    static func remove(_ key: String) {
        try? FileManager.default.removeItem(at: url(key))
        cache = [:]
    }
}

// MARK: - Backdrops

/// What sits behind every screen, for the chosen look.
struct LookBackdrop: View {
    @ObservedObject private var manager = LookManager.shared
    @Environment(\.look) private var look
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        Group {
            switch manager.shownStyle {
            case .living: LivingBackdrop(night: scheme == .dark)
            case .loom, .shape, .serene: DesignColors.of(manager.shownStyle, night: scheme == .dark).bg
            case .vivid:
                if manager.vividPhoto, let img = WallpaperStore.image("app", version: manager.photoVersion) {
                    PhotoWallpaper(image: img, dim: manager.currentVivid.colorScheme == .dark ? 0.35 : 0.05)
                } else {
                    VividWallpaper(theme: manager.currentVivid)
                }
            case .calm:
                if manager.skin != .none {
                    SkinArt(skin: manager.skin, photoVersion: manager.photoVersion)
                        .overlay(Color.black.opacity(manager.skinDim))
                } else if look.glassCards {
                    AmbientBackdrop(base: manager.calm.palette(systemScheme: scheme).background, accent: look.accent)
                } else {
                    manager.calm.palette(systemScheme: scheme).background
                }
            case .classic:
                Color(.systemGroupedBackground)
            }
        }
        .ignoresSafeArea()
    }
}

struct PhotoWallpaper: View {
    let image: UIImage
    var dim: Double = 0.3
    var body: some View {
        GeometryReader { geo in
            Image(uiImage: image).resizable().scaledToFill()
                .frame(width: geo.size.width, height: geo.size.height).clipped()
        }
        .overlay(Color.black.opacity(dim))
    }
}

/// iLife's animated mesh wallpaper.
struct VividWallpaper: View {
    let theme: VividTheme
    var animated = true
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Group {
            if animated && !reduceMotion {
                TimelineView(.animation(minimumInterval: 1 / 20)) { context in
                    layers(t: context.date.timeIntervalSinceReferenceDate)
                }
            } else {
                layers(t: 0)
            }
        }
        .overlay(alignment: .bottom) {
            if theme == .natureGlass || theme == .sunsetDream || theme == .forestMist {
                MountainRidge(tint: theme == .sunsetDream ? .black : Color(red: 0.02, green: 0.08, blue: 0.10))
            }
        }
    }

    private func layers(t: Double) -> some View {
        let d = Float(0.09 * sin(t * 0.25))
        let e = Float(0.06 * cos(t * 0.18))
        return ZStack {
            MeshGradient(width: 3, height: 3, points: [
                [0, 0], [0.5 + e, 0], [1, 0],
                [0, 0.5 + d], [0.5 + d, 0.5 - d], [1, 0.5 - e],
                [0, 1], [0.5 - e, 1], [1, 1]
            ], colors: theme.mesh)
            GeometryReader { geo in
                let w = geo.size.width, h = geo.size.height
                Circle().fill(theme.accent.opacity(0.30)).frame(width: w * 0.9)
                    .position(x: w * (0.25 + 0.20 * sin(t * 0.11)), y: h * (0.22 + 0.10 * cos(t * 0.09)))
                    .blur(radius: 90)
                Circle().fill(theme.accent2.opacity(0.25)).frame(width: w * 0.8)
                    .position(x: w * (0.80 + 0.15 * cos(t * 0.08)), y: h * (0.62 + 0.14 * sin(t * 0.07)))
                    .blur(radius: 100)
            }
            .allowsHitTesting(false)
        }
    }
}

/// Layered mountain silhouette, drawn in code.
struct MountainRidge: View {
    let tint: Color
    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width, h = geo.size.height
            ZStack {
                Path { p in
                    p.move(to: .init(x: 0, y: h * 0.72))
                    p.addLine(to: .init(x: w * 0.18, y: h * 0.55)); p.addLine(to: .init(x: w * 0.32, y: h * 0.66))
                    p.addLine(to: .init(x: w * 0.55, y: h * 0.48)); p.addLine(to: .init(x: w * 0.75, y: h * 0.63))
                    p.addLine(to: .init(x: w, y: h * 0.52)); p.addLine(to: .init(x: w, y: h)); p.addLine(to: .init(x: 0, y: h))
                }.fill(tint.opacity(0.45))
                Path { p in
                    p.move(to: .init(x: 0, y: h * 0.82))
                    p.addLine(to: .init(x: w * 0.25, y: h * 0.70)); p.addLine(to: .init(x: w * 0.45, y: h * 0.80))
                    p.addLine(to: .init(x: w * 0.70, y: h * 0.68)); p.addLine(to: .init(x: w, y: h * 0.78))
                    p.addLine(to: .init(x: w, y: h)); p.addLine(to: .init(x: 0, y: h))
                }.fill(tint.opacity(0.7))
            }
        }
        .allowsHitTesting(false)
    }
}

/// Third Eye skin art (no dimming).
struct SkinArt: View {
    let skin: Skin
    var photoVersion = 0

    var body: some View {
        if skin == .photo, let img = WallpaperStore.image("skin", version: photoVersion) {
            PhotoWallpaper(image: img, dim: 0)
        } else {
            MeshGradient(width: 3, height: 3,
                         points: [[0, 0], [0.5, 0], [1, 0], [0, 0.45], [0.55, 0.5], [1, 0.4], [0, 1], [0.5, 1], [1, 1]],
                         colors: skin.mesh.map { Color(hex: $0) })
        }
    }
}

/// Third Eye's soft backdrop behind glass when no skin is on.
struct AmbientBackdrop: View {
    let base: Color
    let accent: Color
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let k = scheme == .dark ? 1.0 : 0.75
        let violet = Color(hex: 0x7C6CF0), amber = Color(hex: 0xF2A65A), green = Color(hex: 0x4CB782)
        MeshGradient(width: 3, height: 3,
                     points: [[0, 0], [0.5, 0], [1, 0], [0, 0.45], [0.55, 0.5], [1, 0.4], [0, 1], [0.5, 1], [1, 1]],
                     colors: [base.mix(with: accent, by: 0.42 * k), base.mix(with: violet, by: 0.22 * k), base.mix(with: accent, by: 0.12 * k),
                              base.mix(with: green, by: 0.20 * k), base.mix(with: accent, by: 0.10 * k), base.mix(with: violet, by: 0.34 * k),
                              base.mix(with: violet, by: 0.14 * k), base.mix(with: amber, by: 0.22 * k), base.mix(with: accent, by: 0.36 * k)])
    }
}

// MARK: - Screen, card and row modifiers

extension View {
    /// Standard screen chrome: the look's backdrop behind a list or scroll view.
    /// Also: scrolling closes the keyboard everywhere (a focused multi-line field while rows change could crash iOS).
    func lookScreen() -> some View { modifier(LookScreenModifier()).scrollDismissesKeyboard(.interactively) }

    /// A card: glass in the glass looks, a solid rounded surface otherwise.
    func lookCard(cornerRadius: CGFloat = 20, padding: CGFloat = 16) -> some View {
        modifier(LookCardModifier(cornerRadius: cornerRadius, padding: padding))
    }

    /// List / Form rows: frosted glass instead of solid cells in the glass looks.
    func lookRows() -> some View { modifier(LookRowsModifier()) }

    /// Glass for a floating control (composer, buttons), with a solid fallback.
    func lookFloating<S: Shape>(in shape: S, interactive: Bool = false) -> some View {
        modifier(LookFloatingModifier(shape: shape, interactive: interactive))
    }
}

private struct LookScreenModifier: ViewModifier {
    @Environment(\.look) private var look
    func body(content: Content) -> some View {
        if look.style == .classic {
            content
        } else {
            content
                .scrollContentBackground(.hidden)
                .background { LookBackdrop() }
        }
    }
}

/// A tint under glass so text stays readable on busy photo wallpapers.
private func readabilityTint(_ scheme: ColorScheme, clear: Bool) -> Color {
    scheme == .dark ? Color.black.opacity(clear ? 0.38 : 0.30) : Color.white.opacity(clear ? 0.45 : 0.35)
}

private struct LookCardModifier: ViewModifier {
    @Environment(\.look) private var look
    @Environment(\.colorScheme) private var scheme
    let cornerRadius: CGFloat
    let padding: CGFloat

    func body(content: Content) -> some View {
        let shaped = content.padding(padding).frame(maxWidth: .infinity, alignment: .leading)
        if look.glassCards {
            shaped
                .background(readabilityTint(scheme, clear: look.glassClear), in: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
                .glassEffect(look.glassClear ? .clear : .regular, in: .rect(cornerRadius: cornerRadius))
        } else {
            shaped
                .background(look.surface, in: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous).stroke(look.separator.opacity(0.6), lineWidth: 0.5))
        }
    }
}

/// The normal row fill for the current look (what `.lookRows()` puts behind a row).
struct LookRowFill: View {
    @Environment(\.look) private var look
    @Environment(\.colorScheme) private var scheme
    var body: some View {
        if look.glassCards {
            Rectangle().fill(.ultraThinMaterial).opacity(look.glassClear ? 0.7 : 1)
                .overlay(readabilityTint(scheme, clear: look.glassClear))
        } else if look.style == .calm || look.style.isDesign {
            look.surface
        } else {
            Color(.secondarySystemGroupedBackground)
        }
    }
}

private struct LookRowsModifier: ViewModifier {
    @Environment(\.look) private var look
    @Environment(\.colorScheme) private var scheme
    func body(content: Content) -> some View {
        if look.glassCards {
            content.listRowBackground(
                Rectangle().fill(.ultraThinMaterial).opacity(look.glassClear ? 0.7 : 1)
                    .overlay(readabilityTint(scheme, clear: look.glassClear))
            )
        } else if look.style == .calm || look.style.isDesign {
            content.listRowBackground(look.surface)
        } else {
            content
        }
    }
}

private struct LookFloatingModifier<S: Shape>: ViewModifier {
    @Environment(\.look) private var look
    @Environment(\.colorScheme) private var scheme
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    let shape: S
    let interactive: Bool

    func body(content: Content) -> some View {
        if reduceTransparency {
            content
                .background(Color(.secondarySystemBackground), in: shape)
                .overlay(shape.stroke(look.separator, lineWidth: 0.5))
        } else {
            content
                .background(readabilityTint(scheme, clear: false), in: shape)
                .glassEffect(interactive ? Glass.regular.interactive() : Glass.regular, in: shape)
        }
    }
}


enum BubbleColors {
    /// The same choices as the big chat apps: each colour in a strong and a soft shade.
    static let all: [UInt32] = [0x52A866, 0xDCF8C6, 0x5B4BD5, 0xE6DEFC, 0xB264D6, 0xEDD9F3, 0xD9745A, 0xF8E3D9,
                                0x3A8076, 0xD2EFEC, 0x3D6AE0, 0xD6E5FA, 0x234E77, 0xD5E1EA, 0x41503D, 0xE0E7DF,
                                0x6A2331, 0xF4CDD5, 0x333333, 0xD9DADC, 0x4290F5, 0xD3E4FB, 0x46A0DD, 0xD5E3EE,
                                0x976B4E, 0xF0DFD3, 0xBEA88A, 0xEDE7DF, 0x4AA686, 0xDDF8EC, 0xE0CC42, 0xFAF7BC,
                                0x7DA344, 0xEAFCC5, 0xD3426E, 0xF8DCE6, 0xD62B3B, 0xF5D9DE]
    static func isLight(_ hex: UInt32) -> Bool {
        let r = Double((hex >> 16) & 0xFF), g = Double((hex >> 8) & 0xFF), b = Double(hex & 0xFF)
        return (0.299 * r + 0.587 * g + 0.114 * b) > 170
    }
}
