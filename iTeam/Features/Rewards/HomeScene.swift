import SwiftUI
import StoreKit

// MARK: - Home screen theme: a premium background behind the chat list, changing with the time of day.

enum HomeScene {
    static let key = "homeScene"
    /// 0…1 brightness of the top of the scene, to keep the title readable.
    static func brightness(_ layers: [String]) -> Double {
        let c = SceneSpecs.first(layers, 1)
        return (0.299 * Double((c >> 16) & 0xFF) + 0.587 * Double((c >> 8) & 0xFF) + 0.114 * Double(c & 0xFF)) / 255
    }
}

struct SceneHomeBackdrop: View {
    let key: String
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        // Wonders of the World and the other clock themes have birds, rain and fireworks: 30 frames a second (10 in Low Power Mode).
        let theme = SceneSpecs.slug(key)
        let wonders = Wonders.isPack(theme)
        let fps: Double = wonders && !ProcessInfo.processInfo.isLowPowerModeEnabled ? 30 : 10
        TimelineView(.animation(minimumInterval: 1.0 / fps, paused: reduceMotion)) { ctx in
            let t = reduceMotion ? 3 : ctx.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 3600)
            let layers = SceneSpecs.homeLayers(key, part: DayPart.now(ctx.date).rawValue)
            let bright = wonders ? Wonders.tone(ctx.date, pack: theme) : HomeScene.brightness(layers)
            Canvas(rendersAsynchronously: true) { g, size in
                var g = g
                ScenePainter.paint(layers, &g, size.width, size.height, t)
            }
            // Keep the title and search readable: soften a dark scene in light mode and a bright one in dark mode.
            .overlay(alignment: .top) {
                if scheme == .light && bright < (wonders ? 0.42 : 0.5) {
                    veil(.white, 0.55, 0.15, wonders)
                } else if scheme == .dark && bright > 0.55 {
                    veil(.black, 0.5, 0.25, wonders)
                }
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    /// The soft layer behind the title. For Wonders of the World it is only at the top and gone by the middle of the
    /// screen, so the monument and the water under it keep their colours.
    private func veil(_ c: Color, _ top: Double, _ bottom: Double, _ wonders: Bool) -> LinearGradient {
        let stops: [Gradient.Stop] = wonders
            ? [.init(color: c.opacity(top * 0.85), location: 0), .init(color: c.opacity(top * 0.6), location: 0.2), .init(color: c.opacity(0), location: 0.5)]
            : [.init(color: c.opacity(top), location: 0), .init(color: c.opacity(bottom), location: 1)]
        return LinearGradient(stops: stops, startPoint: .top, endPoint: .bottom)
    }
}

/// Settings → Appearance → Home screen theme.
struct HomeScenePicker: View {
    @AppStorage(HomeScene.key) private var chosen = ""
    @AppStorage(Festive.onKey) private var festive = true
    @ObservedObject private var store = Store.shared
    @Environment(\.look) private var look
    @State private var buying: String?
    private let columns = [GridItem(.adaptive(minimum: 96), spacing: 12)]
    private let parts = ["Morning", "Afternoon", "Evening", "Night"]

    private func tile(_ wl: SceneSpecs.Item) -> some View {
        let owned = store.ownsHome(wl.slug), id = SceneSpecs.wallID(wl.slug), product = store.products[id]
        let selected = SceneSpecs.slug(chosen) == wl.slug
        return Button {
            if owned { chosen = wl.slug; festive = false; Haptics.success() }
            else if product != nil {
                buying = id
                Task { await store.purchase(id); if store.ownsWall(wl.slug) { chosen = wl.slug; Haptics.big() }; buying = nil }
            }
        } label: {
            VStack(spacing: 6) {
                Canvas { g, size in var g = g; ScenePainter.paint(SceneSpecs.homeLayers(wl.slug, part: DayPart.now().rawValue), &g, size.width, size.height, 3) }
                    .frame(height: 130)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(selected ? look.accent : Color(hex: 0xC99A3E).opacity(0.7), lineWidth: selected ? 3 : 1.2))
                Text(wl.name).font(.caption.weight(.semibold)).lineLimit(2).multilineTextAlignment(.center).foregroundStyle(Color.primary)
                Text(buying == id ? "…" : owned ? (selected ? "On your Home screen" : wl.slug == Store.freeHomeSlug && !store.ownsWall(wl.slug) ? "Free · Tap to use" : "Tap to use") : (product?.displayPrice ?? "Coming soon")).font(.caption2).foregroundStyle(.secondary)
            }
        }
        .buttonStyle(.plain)
        .disabled(buying != nil || (!owned && product == nil))
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if Festive.active {
                    Toggle(isOn: $festive) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("🎄 Christmas and New Year theme").font(.headline)
                            Text("Free for everyone until 15 January. Then your own Home screen comes back.").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    .lookCard()
                }
                Button { chosen = ""; festive = false; Haptics.tap() } label: {
                    Label("Time-of-day sky (free)", systemImage: chosen.isEmpty && !(festive && Festive.active) ? "checkmark.circle.fill" : "circle")
                }
                .lookCard()
                Text("Premium themes").font(.headline)
                Text("The same background you buy for chats. On the Home screen it changes through the day: morning, afternoon, evening and night.")
                    .font(.caption).foregroundStyle(.secondary)
                LazyVGrid(columns: columns, spacing: 12) {
                    ForEach(SceneSpecs.walls.filter { $0.slug == Store.freeHomeSlug || store.isOwner || store.products[SceneSpecs.wallID($0.slug)] != nil }) { tile($0) }
                }
                ForEach(Wonders.packs.filter { store.isOwner || store.products[SceneSpecs.wallID($0.slug)] != nil }, id: \.slug) { pk in
                    Text(LocalizedStringKey(pk.name)).font(.headline)
                    Text(LocalizedStringKey(pk.blurb)).font(.caption).foregroundStyle(.secondary)
                    WonderStrip(pack: pk.slug)
                }
                if !chosen.isEmpty && !Wonders.isPack(SceneSpecs.slug(chosen)) {
                    Text("Through the day").font(.headline)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 10) {
                            ForEach(0..<4, id: \.self) { p in
                                VStack(spacing: 4) {
                                    Canvas { g, size in var g = g; ScenePainter.paint(SceneSpecs.homeLayers(chosen, part: p), &g, size.width, size.height, 3) }
                                        .frame(width: 84, height: 150).clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                    Text(parts[p]).font(.caption2).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
                if let e = store.lastError { Text(e).font(.caption).foregroundStyle(.red) }
                Text("Shows behind your chats in every look: Prism Glass, Zen Calm and Pastel Breeze.").font(.caption2).foregroundStyle(.secondary)
            }
            .padding()
        }
        .lookScreen()
        .task { await store.loadProducts() }
        .onChange(of: chosen) { festive = false }      // a theme picked here is shown at once
        .navigationTitle("Home screen theme").navigationBarTitleDisplayMode(.inline)
    }
}
