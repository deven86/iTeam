import SwiftUI
import PhotosUI

/// Pick one of three looks, then fine-tune it.
struct AppearanceView: View {
    @EnvironmentObject var looks: LookManager
    @ObservedObject private var store = Store.shared
    @State private var loomSheet = false
    @Environment(\.look) private var look
    @State private var photo: PhotosPickerItem?
    @State private var skinPhoto: PhotosPickerItem?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Text("Style").font(.headline)
                ForEach(Array(UIStyle.shown.enumerated()), id: \.element.id) { i, s in
                    styleCard(s).appear(i)
                }

                switch looks.shownStyle {
                case .loom, .living, .shape, .serene: designOptions
                case .vivid: vividOptions
                case .calm: calmOptions
                case .classic: classicOptions
                }
            }
            .padding()
            .frame(maxWidth: 760)
            .frame(maxWidth: .infinity)
        }
        .lookScreen()
        .navigationTitle("Appearance")
        .sheet(isPresented: $loomSheet) { LoomBuySheet() }
        .task { await store.loadProducts() }
        .onChange(of: photo) { _, item in
            Task {
                if let d = try? await item?.loadTransferable(type: Data.self), WallpaperStore.save(d, key: "app") {
                    looks.vividPhoto = true
                    looks.photoVersion += 1
                }
            }
        }
        .onChange(of: skinPhoto) { _, item in
            Task {
                if let d = try? await item?.loadTransferable(type: Data.self), WallpaperStore.save(d, key: "skin") {
                    looks.skin = .photo
                    looks.photoVersion += 1
                }
            }
        }
    }

    private func styleCard(_ s: UIStyle) -> some View {
        let selected = looks.shownStyle == s
        return Button {
            Haptics.tap()
            if s == .loom && !store.ownsLoom { loomSheet = true; return }
            withAnimation(.easeInOut(duration: 0.5)) { looks.style = s }
        } label: {
            HStack(spacing: 14) {
                preview(s)
                    .frame(width: 92, height: 120)
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Color.white.opacity(0.2), lineWidth: 1))
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Label(s.title, systemImage: s.icon).font(.headline)
                        if s.isDesign {
                            Text(s != .loom ? "Free" : store.ownsLoom ? "Yours" : store.loomPrice).font(.caption.weight(.bold)).padding(.horizontal, 8).padding(.vertical, 2)
                                .background(look.accent.opacity(0.15), in: Capsule()).foregroundStyle(look.accent)
                        }
                    }
                    Text(s.subtitle).font(.caption).foregroundStyle(look.textSecondary)
                }
                Spacer()
                Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                    .font(.title2).foregroundStyle(selected ? look.accent : look.textSecondary)
            }
            .lookCard()
            .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(selected ? look.accent : .clear, lineWidth: 2))
        }
        .buttonStyle(PressStyle())
    }

    /// Mini phone preview of each style.
    @ViewBuilder
    private func preview(_ s: UIStyle) -> some View {
        ZStack {
            switch s {
            case .vivid: VividWallpaper(theme: looks.currentVivid, animated: false)
            case .calm: SkinArt(skin: looks.skin == .none ? .aurora : looks.skin)
            case .classic: Color(.systemGroupedBackground)
            case .loom, .living, .shape, .serene: DesignPicture(style: s)
            }
            if !s.isDesign { VStack(alignment: .leading, spacing: 6) {
                bubble(width: 50, mine: false, s)
                bubble(width: 60, mine: true, s)
                bubble(width: 40, mine: false, s)
            }
            .padding(8) }
        }
    }

    private func bubble(width: CGFloat, mine: Bool, _ s: UIStyle) -> some View {
        let fill: AnyShapeStyle
        switch s {
        case .vivid: fill = mine ? AnyShapeStyle(looks.currentVivid.gradient) : AnyShapeStyle(.ultraThinMaterial)
        case .calm: fill = mine ? AnyShapeStyle(Color(hex: 0x3FB4BE)) : AnyShapeStyle(.ultraThinMaterial)
        case .loom, .living, .shape, .serene: fill = AnyShapeStyle(Color.clear)
        case .classic: fill = mine ? AnyShapeStyle(looks.pastel.soft) : AnyShapeStyle(Color(.secondarySystemBackground))
        }
        return RoundedRectangle(cornerRadius: 7).fill(fill).frame(width: width, height: 14)
            .frame(maxWidth: .infinity, alignment: mine ? .trailing : .leading)
    }

    /// Day, night or as the phone.
    private var designOptions: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Day and night").font(.headline)
            Picker("Day and night", selection: $looks.designNight.animation(.easeInOut(duration: 0.6))) {
                Text("As the phone").tag(0); Text("Day").tag(1); Text("Night").tag(2)
            }
            .pickerStyle(.segmented)
            Text("\(looks.shownStyle.title) brings its own colours, background and chat look, and its own Today.").font(.caption).foregroundStyle(look.textSecondary)
        }
        .lookCard()
    }

    // MARK: iLife

    private var vividOptions: some View {
        VStack(alignment: .leading, spacing: 14) {
            Toggle(isOn: $looks.vividAuto.animation(.easeInOut(duration: 0.6))) {
                VStack(alignment: .leading, spacing: 2) {
                    Label("Follow the time of day", systemImage: "sun.and.horizon.fill").font(.headline)
                    Text("Fresh in the morning, ocean at midday, sunset in the evening, aurora at night.")
                        .font(.caption).foregroundStyle(look.textSecondary)
                }
            }
            .lookCard()

            Text("Prism themes").font(.headline)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 14)], spacing: 14) {
                ForEach(Array(VividTheme.allCases.enumerated()), id: \.element.id) { i, t in
                    let selected = !looks.vividAuto && looks.vivid == t && !looks.vividPhoto
                    Button {
                        Haptics.tap()
                        withAnimation(.easeInOut(duration: 0.6)) {
                            looks.vividAuto = false
                            looks.vividPhoto = false
                            looks.vivid = t
                        }
                    } label: {
                        VStack(alignment: .leading, spacing: 0) {
                            VividWallpaper(theme: t, animated: false)
                                .frame(height: 150)
                                .overlay(alignment: .topTrailing) {
                                    if selected {
                                        Image(systemName: "checkmark.circle.fill").font(.title2).foregroundStyle(.white, t.accent).padding(8)
                                    }
                                }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(t.title).font(.subheadline.bold())
                                Text(t.mood).font(.caption2).foregroundStyle(look.textSecondary)
                            }
                            .padding(10).frame(maxWidth: .infinity, alignment: .leading)
                            .background(.ultraThinMaterial)
                        }
                        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous)
                            .strokeBorder(selected ? AnyShapeStyle(t.gradient) : AnyShapeStyle(Color.white.opacity(0.15)), lineWidth: selected ? 3 : 1))
                        .shadow(color: selected ? t.accent.opacity(0.5) : .clear, radius: 12)
                    }
                    .buttonStyle(PressStyle())
                    .appear(i)
                }
            }

            VStack(alignment: .leading, spacing: 10) {
                Text("Your own wallpaper").font(.headline)
                PhotosPicker(selection: $photo, matching: .images) {
                    Label("Choose a photo", systemImage: "photo.on.rectangle")
                }
                if looks.vividPhoto {
                    Button("Remove my photo", role: .destructive) {
                        withAnimation { looks.vividPhoto = false }
                        WallpaperStore.remove("app")
                    }
                }
                Text("Colours and buttons still follow the theme you pick above.").font(.caption).foregroundStyle(look.textSecondary)
            }
            .lookCard()
        }
    }

    // MARK: Third Eye

    private var calmOptions: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Theme").font(.headline)
            VStack(spacing: 0) {
                ForEach(CalmTheme.allCases) { t in
                    Button {
                        Haptics.tap()
                        looks.calm = t
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(t.title).font(.body.weight(.medium))
                                Text(t.subtitle).font(.caption).foregroundStyle(look.textSecondary)
                            }
                            Spacer()
                            if looks.calm == t { Image(systemName: "checkmark").foregroundStyle(look.accent) }
                        }
                        .padding(.vertical, 10)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    if t != CalmTheme.allCases.last { Divider() }
                }
            }
            .lookCard()

            Picker("Glass", selection: $looks.glassLook) {
                ForEach(GlassLook.allCases) { Text($0.title).tag($0) }
            }
            .pickerStyle(.segmented)

            Text("Skin").font(.headline)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 96), spacing: 12)], spacing: 12) {
                skinTile(.none)
                ForEach(Skin.builtIn) { skinTile($0) }
                if WallpaperStore.image("skin", version: looks.photoVersion) != nil { skinTile(.photo) }
            }
            PhotosPicker(selection: $skinPhoto, matching: .images) {
                Label("Use a photo from my library", systemImage: "photo.on.rectangle")
            }
            .lookCard()
            if looks.skin != .none {
                VStack(alignment: .leading) {
                    Text("Dim the wallpaper").font(.headline)
                    HStack {
                        Image(systemName: "sun.max")
                        Slider(value: $looks.skinDim, in: 0...0.7)
                        Image(systemName: "moon.fill")
                    }
                    Text("Like music-player skins: the wallpaper sits behind every screen and everything on top is glass. A skin switches to the dark look so text stays readable.")
                        .font(.caption).foregroundStyle(look.textSecondary)
                }
                .lookCard()
            }
        }
    }

    private func skinTile(_ s: Skin) -> some View {
        let selected = looks.skin == s
        return Button { Haptics.tap(); looks.skin = s } label: {
            VStack(spacing: 6) {
                ZStack {
                    if s == .none {
                        RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Color(.secondarySystemBackground))
                        Image(systemName: "nosign").foregroundStyle(look.textSecondary)
                    } else {
                        SkinArt(skin: s, photoVersion: looks.photoVersion)
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        RoundedRectangle(cornerRadius: 6, style: .continuous).fill(.ultraThinMaterial).frame(width: 56, height: 18)
                    }
                }
                .frame(height: 120)
                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .stroke(selected ? look.accent : Color.white.opacity(0.15), lineWidth: selected ? 3 : 1))
                Text(s.title).font(.caption.weight(selected ? .semibold : .regular))
            }
        }
        .buttonStyle(.plain)
    }

    // MARK: Classic

    private var classicOptions: some View {
        VStack(alignment: .leading, spacing: 14) {
            Picker("Appearance", selection: $looks.classicAppearance) {
                Text("System").tag(0)
                Text("Light").tag(1)
                Text("Dark").tag(2)
            }
            .pickerStyle(.segmented)

            Text("Pastel colour").font(.headline)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 72), spacing: 12)], spacing: 12) {
                ForEach(PastelAccent.allCases) { p in
                    Button { Haptics.tap(); looks.pastel = p } label: {
                        VStack(spacing: 6) {
                            ZStack {
                                Circle().fill(p.soft)
                                Circle().fill(p.strong).frame(width: 18, height: 18)
                                if looks.pastel == p { Circle().stroke(p.strong, lineWidth: 3) }
                            }
                            .frame(width: 56, height: 56)
                            Text(p.title).font(.caption)
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
            .lookCard()
            Text("The regular iOS look: solid backgrounds, no wallpapers, soft pastel bubbles.")
                .font(.caption).foregroundStyle(look.textSecondary)
        }
    }
}

/// A small moving picture of a look.
struct DesignPicture: View {
    let style: UIStyle
    @Environment(\.colorScheme) private var scheme
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var painter = LoomPainter()
    var body: some View {
        let n = scheme == .dark, c = DesignColors.of(style, night: n)
        TimelineView(.animation(minimumInterval: 1 / 30, paused: still)) { tl in
            let now = tl.date.timeIntervalSinceReferenceDate
            Canvas { g, s in draw(&g, s, n, c, now) }
        }
        .background(c.bg)
    }

    private func draw(_ g: inout GraphicsContext, _ s: CGSize, _ n: Bool, _ c: DesignColors, _ now: Double) {
        let t = still ? 2 : now.truncatingRemainder(dividingBy: 10_000), w = s.width, h = s.height
        func box(_ x: Double, _ y: Double, _ bw: Double, _ bh: Double, _ col: Color, _ r: Double, _ g: inout GraphicsContext) {
            g.fill(Path(roundedRect: CGRect(x: x * w, y: y * h, width: bw * w, height: bh * h), cornerRadius: r), with: .color(col))
        }
        switch style {
        case .loom:
            let d = LoomDay.sample, i = Int(t / 4) % 8
            if !still, t.truncatingRemainder(dividingBy: 4) < 0.04 { painter.strings.kick(i, 0.4, 18) }
            let geo = LoomGeo(d, x0: 6, x1: w - 5, y0: 6, rh: (h - 12) / 8, dp: h > 200 ? 1 : 0.45, most: 0.45)
            painter.paint(&g, geo, n ? .dark : .day, sel: d.knots[i], done: [], clock: now, still: still)
        case .living:
            LivingPainter.paint(&g, s, k: n ? 1 : 0, t: t, lean: sin(t * 0.4))
            box(0.1, 0.3, 0.8, 0.36, c.card, 9, &g)
            for i in 0..<3 { box(0.16, 0.34 + Double(i) * 0.105, 0.68, 0.08, c.card, 5, &g) }
            box(0.2, 0.85, 0.6, 0.08, c.card, 6, &g)
        case .shape:
            box(0.07, 0.06, 0.86, 0.42, ShapeInk.violet(n).fill, 13, &g)
            let k = w * 0.34
            var q = g; q.translateBy(x: w * 0.72, y: h * 0.08 + k / 2); q.rotate(by: .radians(t * 0.3))
            q.fill(Cookie().path(in: CGRect(x: -k / 2, y: -k / 2, width: k, height: k)), with: .color(ShapeInk.yellow(n).fill))
            box(0.14, 0.32, 0.4, 0.05, .white, 3, &g); box(0.14, 0.395, 0.28, 0.04, .white, 3, &g)
            let r = 9 + 5 * sin(t * 1.4)
            box(0.07, 0.51, 0.41, 0.2, ShapeInk.red(n).fill, r, &g); box(0.52, 0.51, 0.41, 0.2, ShapeInk.yellow(n).fill, 18 - r, &g); box(0.07, 0.74, 0.86, 0.2, ShapeInk.mint(n).fill, r, &g)
        default:
            g.fill(Path(CGRect(origin: .zero, size: s)), with: .color(c.card))
            box(0.1, 0.09, 0.56, 0.06, c.ink, 3, &g)
            let on = Int(t / 1.6) % 4
            for i in 0..<4 {
                let y = 0.23 + Double(i) * 0.17
                if i == on { box(0.05, y, 0.9, 0.15, c.hi, 6, &g) }
                box(0.1, y + 0.045, 0.09, 0.065, i < on ? c.acc : c.line, 2.5, &g); box(0.25, y + 0.045, 0.5, 0.05, c.ink.opacity(0.85), 2.5, &g)
            }
        }
    }
}

/// Buying Loom: once, on all your devices.
struct LoomBuySheet: View {
    @ObservedObject private var store = Store.shared
    @EnvironmentObject var looks: LookManager
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var scheme
    @State private var busy = false
    /// The simulator has no App Store: its picture shows the button as a buyer sees it.
    static var sample = false
    private var ready: Bool { store.ownsLoom || store.loomOnSale || Self.sample }
    private var word: String { store.ownsLoom ? "Use Loom" : store.loomOnSale || Self.sample ? "Buy for \(store.loomPrice)" : "Coming soon · \(store.loomPrice)" }
    var body: some View {
        let c = LoomColors.of(scheme)
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                DesignPicture(style: .loom).frame(height: 300).clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
                Text("Loom").font(.largeTitle.bold())
                Text("Your day as cloth. What is finished is woven, what is still to come hangs as loose thread, and things that depend on each other are tied. Chats hang on a thread, tasks show how much thread is left, and every other screen wears its colours, by day and by night.").foregroundStyle(c.soft)
                Button { buy() } label: { HStack { if busy { ProgressView().tint(c.bg) }; Text(word) }.frame(maxWidth: .infinity) }
                    .buttonStyle(DesignButton(fill: c.ink, ink: c.bg, r: 24)).disabled(busy || !ready).opacity(ready ? 1 : 0.6)
                Text("Buy once, yours forever, on all your Apple devices.").font(.footnote).foregroundStyle(c.soft)
                HStack {
                    Button("Restore purchases") { Task { await store.restore(); if store.ownsLoom { use() } } }
                    Spacer()
                    Button("Not now") { dismiss() }
                }.font(.subheadline)
                if let e = store.lastError { Text(e).font(.footnote).foregroundStyle(c.late) }
            }
            .padding(20)
        }
        .foregroundStyle(c.ink).background(c.bg.ignoresSafeArea()).presentationDragIndicator(.visible)
        .task { await store.loadProducts() }
    }
    private func use() { looks.checkLoom(); withAnimation { looks.style = .loom }; Haptics.big(); dismiss() }
    private func buy() {
        if store.ownsLoom { use(); return }
        busy = true
        Task { await store.purchase(Store.loomProductID); busy = false; if store.ownsLoom { use() } }
    }
}
