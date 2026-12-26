import SwiftUI

// Today in Loom, Living Glass, Shape and Calm. TodayView loads the day and opens things; these only show it.

struct DesignToday: View {
    let data: TodayData
    let loaded: Bool
    let open: (TodayRow.Go) -> Void
    let openChat: (String) -> Void
    let asList: () -> Void
    let reload: () -> Void
    @Environment(\.look) private var look
    var body: some View {
        switch look.style {
        case .loom: LoomToday(data: data, loaded: loaded, open: open, openChat: openChat, asList: asList, reload: reload)
        case .living: LivingToday(data: data, loaded: loaded, open: open, asList: asList, reload: reload)
        case .shape: ShapeToday(data: data, loaded: loaded, open: open, asList: asList, reload: reload)
        default: SereneToday(data: data, loaded: loaded, open: open, asList: asList, reload: reload)
        }
    }
}

@MainActor private func act(_ n: NeedRow, _ open: (TodayRow.Go) -> Void, _ reload: @escaping () -> Void) {
    if n.quick { n.item?.approve?(); Haptics.big(); DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { reload() } } else { open(n.go) }
}

// MARK: Loom

struct LoomToday: View {
    let data: TodayData
    let loaded: Bool
    let open: (TodayRow.Go) -> Void
    let openChat: (String) -> Void
    let asList: () -> Void
    let reload: () -> Void
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.colorScheme) private var scheme
    @Environment(\.horizontalSizeClass) private var size
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var day = LoomDay()
    @State private var pick: String?
    @State private var painter = LoomPainter()
    @State private var done: [LoomMotif] = []
    @State private var finger: CGPoint?
    @State private var rejecting: LoomKnot?
    @State private var reason = ""

    private var sel: LoomKnot? {
        day.knots.first { $0.id == pick } ?? day.knots.first { $0.item != nil } ?? day.knots.filter { $0.at != nil }.min { $0.at! < $1.at! } ?? day.knots.first { $0.more == 0 }
    }

    var body: some View {
        let c = LoomColors.of(scheme), wide = size == .regular
        VStack(alignment: .leading, spacing: 0) {
            Text(day.heading).font(.system(size: wide ? 34 : 28, weight: .bold)).foregroundStyle(c.ink).lineLimit(1).minimumScaleFactor(0.7).padding(.horizontal, 18).padding(.bottom, 6)
            GeometryReader { geo in loom(c, geo.size, wide) }
            card(c).padding(.horizontal, 12).padding(.top, 6).padding(.bottom, 10)
        }
        .fontWidth(.condensed)
        .background(c.bg.ignoresSafeArea())
        .onAppear(perform: build)
        .onChange(of: data.decide.count) { _, _ in build() }
        .onChange(of: loaded) { _, _ in build() }
        .alert(rejecting?.item?.rejectTitle ?? "Reject", isPresented: Binding(get: { rejecting != nil }, set: { if !$0 { rejecting = nil } })) {
            TextField("Why? (optional)", text: $reason)
            Button("Send", role: .destructive) { rejecting?.item?.reject?(reason); reason = ""; rejecting = nil; DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { reload() } }
            Button("Cancel", role: .cancel) { rejecting = nil }
        }
    }

    private func build() { day = LoomDay.load(engine, data, room: size == .regular ? 3 : 2) }

    private func loom(_ c: LoomColors, _ s: CGSize, _ wide: Bool) -> some View {
        let rh = min(78, max(34, (s.height - 26) / 8))
        let g = LoomGeo(day, x0: wide ? 150 : 12, x1: s.width - 14, y0: 2, rh: rh, most: wide ? 0.46 : 0.36)
        let chosen = sel
        return ZStack(alignment: .topLeading) {
            TimelineView(.animation(minimumInterval: 1 / 60, paused: still)) { tl in
                Canvas { ctx, _ in painter.paint(&ctx, g, c, sel: chosen, done: done, clock: tl.date.timeIntervalSinceReferenceDate, still: still) }
            }
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 6).onChanged { v in pluck(v.location, g) }.onEnded { _ in finger = nil })
            .accessibilityLabel("Your day as a loom. The finished part of the day is woven cloth; what is still to come is loose thread.")
            ForEach(0..<8, id: \.self) { i in name(i, c, g, wide) }
            ForEach(day.knots) { k in label(k, c, g, chosen) }
            ForEach(hours, id: \.self) { h in
                Text(hourName(h)).font(.caption2).foregroundStyle(c.soft).fixedSize().position(x: min(max(g.tx(h), 18), s.width - 20), y: rh * 8 + 14)
            }
        }
    }

    private var hours: [Date] {
        let cal = Calendar.current; var d = cal.dateInterval(of: .hour, for: day.start)?.end ?? day.start; var out: [Date] = []
        while d <= day.end { if cal.component(.hour, from: d) % (size == .regular ? 2 : 4) == 0, abs(d.timeIntervalSince(day.now)) > 2400 { out.append(d) }; d = d.addingTimeInterval(3600) }
        return out
    }
    private func hourName(_ d: Date) -> String { let h = Calendar.current.component(.hour, from: d); return h == 12 ? "Noon" : h == 0 ? "Midnight" : h < 12 ? "\(h) am" : "\(h - 12) pm" }

    /// The thread's name: beside the cloth on an iPad, on the cloth on a phone.
    @ViewBuilder private func name(_ i: Int, _ c: LoomColors, _ g: LoomGeo, _ wide: Bool) -> some View {
        if wide {
            VStack(alignment: .leading, spacing: 0) {
                Text(LoomDay.threads[i]).font(.headline).foregroundStyle(c.text[i])
                Text(day.notes[i]).font(.caption).foregroundStyle(c.soft).lineLimit(1)
            }
            .frame(width: 130, height: g.rh, alignment: .leading).offset(x: 16, y: g.y0 + g.rh * Double(i))
        } else {
            VStack(alignment: .leading, spacing: 0) {
                Text(LoomDay.threads[i]).font(.system(size: 13.5, weight: .bold)).foregroundStyle(c.text[i])
                Text(day.notes[i]).font(.system(size: 11.5)).foregroundStyle(c.soft)
            }
            .lineLimit(1).padding(.horizontal, 6).padding(.vertical, 2).background(c.bg.opacity(0.94), in: RoundedRectangle(cornerRadius: 7))
            .frame(maxWidth: g.nx - g.x0 - 8, alignment: .leading).offset(x: g.x0 + 5, y: g.ry(i) - 18)
            .allowsHitTesting(false)
        }
    }

    private func label(_ k: LoomKnot, _ c: LoomColors, _ g: LoomGeo, _ chosen: LoomKnot?) -> some View {
        let x = g.knotX[k.id] ?? 0, line = day.knots.filter { $0.row == k.row }.sorted { (g.knotX[$0.id] ?? 0) < (g.knotX[$1.id] ?? 0) }
        let i = line.firstIndex { $0.id == k.id } ?? 0
        let next = i + 1 < line.count ? (g.knotX[line[i + 1].id] ?? g.x1) - 8 : g.x1 + 8
        let room = max(0, next - x), on = chosen?.id == k.id, y = g.ry(k.row)
        return Button {
            pick = k.id; Haptics.tap(); painter.strings.kick(k.row, (x - g.nx) / (g.x1 - g.nx), 16)
        } label: {
            ZStack(alignment: .topLeading) {
                Color.clear.frame(width: max(44, room), height: min(g.rh, 58))
                if room > 40 {
                    Text(k.title).font(.system(size: 13.5, weight: on ? .bold : .medium)).foregroundStyle(k.late ? c.late : c.ink).lineLimit(1)
                        .padding(.horizontal, 3).background(c.bg.opacity(0.9), in: RoundedRectangle(cornerRadius: 5)).frame(maxWidth: room, alignment: .leading)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain).offset(x: x - 6, y: y - min(g.rh / 2, 31)).accessibilityLabel(k.title)
    }

    private func pluck(_ p: CGPoint, _ g: LoomGeo) {
        defer { finger = p }
        guard let l = finger, p.x > g.nx, p.x < g.x1, l.y != p.y, !still else { return }
        for i in 0..<8 { let y = g.ry(i); if (l.y - y) * (p.y - y) <= 0 { painter.strings.kick(i, (p.x - g.nx) / (g.x1 - g.nx), min(15, max(-15, (p.y - l.y) * 1.2))); UIImpactFeedbackGenerator(style: .soft).impactOccurred(intensity: 0.5) } }
    }

    private func card(_ c: LoomColors) -> some View {
        VStack(alignment: .leading, spacing: 9) {
            if let k = sel {
                Text(k.more > 0 ? "\(k.more) more on \(LoomDay.threads[k.row])" : k.title).font(.title3.bold()).foregroundStyle(c.ink).lineLimit(2)
                Text((k.at.map { "At " + $0.formatted(date: .omitted, time: .shortened) + ". " } ?? "") + k.detail).font(.subheadline).foregroundStyle(c.soft).lineLimit(2)
                let ties = day.ties(k)
                if !ties.isEmpty {
                    HStack(spacing: 14) {
                        Text("Tied to").font(.footnote).foregroundStyle(c.soft)
                        ForEach(ties.prefix(2)) { t in
                            Button { pick = t.id; Haptics.tap() } label: { Text(t.title).font(.footnote.weight(.semibold)).underline().lineLimit(1).foregroundStyle(c.text[t.row]).frame(minHeight: 28) }.buttonStyle(.plain)
                        }
                    }
                }
                actions(k, c)
            } else {
                Text(loaded ? "Nothing is hanging loose" : "Setting up the loom…").font(.title3.bold()).foregroundStyle(c.ink)
                Text("Everything for today is woven in. New messages, tasks and approvals show up here by themselves.").font(.subheadline).foregroundStyle(c.soft)
                Button("As a list", action: asList).buttonStyle(DesignButton(fill: .clear, ink: c.ink, line: c.line))
            }
        }
        .padding(16).frame(maxWidth: .infinity, alignment: .leading)
        .background(c.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(c.line, lineWidth: 1))
    }

    private func actions(_ k: LoomKnot, _ c: LoomColors) -> some View {
        let quiet = DesignButton(fill: .clear, ink: c.ink, line: c.line), main = DesignButton(fill: c.ink, ink: c.bg)
        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                if let i = k.item, i.quick, i.approve != nil {
                    Button(i.approveTitle) { tie(k) }.buttonStyle(main)
                    if i.reject != nil { Button(i.rejectTitle) { rejecting = k }.buttonStyle(quiet) }
                    Button("Open") { go(k) }.buttonStyle(quiet)
                } else if k.more > 0, k.row == 0 { Button("Show chats") { open(.none) }.buttonStyle(main) }
                else { Button(k.item != nil ? "Decide" : k.row == 0 ? "Open the chat" : "Open") { go(k) }.buttonStyle(main) }
                Button("As a list", action: asList).buttonStyle(quiet)
            }
        }
    }
    private func go(_ k: LoomKnot) { switch k.go { case .chat(let id): openChat(id); case .row(let r): open(r); case .none: break } }
    /// The knot is pulled tight: the thread jumps and the day's cloth gets one more motif.
    private func tie(_ k: LoomKnot) {
        k.item?.approve?(); Haptics.big()
        for _ in 0..<3 { painter.strings.kick(k.row, 0.12, 24) }
        done.append(LoomMotif(row: k.row, at: day.now, color: (k.row + 5) % 8)); pick = nil
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { reload(); build() }
    }
}

// MARK: Living Glass

struct LivingToday: View {
    let data: TodayData
    let loaded: Bool
    let open: (TodayRow.Go) -> Void
    let asList: () -> Void
    let reload: () -> Void
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.colorScheme) private var scheme
    @State private var shown = 0.0
    var body: some View {
        let c = DesignColors.of(.living, night: scheme == .dark), needs = data.needs
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(Date.now.formatted(.dateTime.weekday(.wide).day().month(.wide))).font(.subheadline.weight(.semibold))
                    Text(TodayData.greeting(engine.myName) + ".\n" + (loaded ? TodayData.heading(needs.count) + "." : "Looking at your day…")).font(.system(size: 31, weight: .bold)).kerning(-0.6)
                }
                .foregroundStyle(c.ink).padding(.horizontal, 6)
                VStack(spacing: 10) {
                    if loaded && needs.isEmpty { Text("Nothing is waiting on you and nothing is late.").font(.headline).foregroundStyle(c.ink).padding(8).frame(maxWidth: .infinity, alignment: .leading) }
                    ForEach(Array(needs.prefix(8).enumerated()), id: \.element.id) { i, n in row(n, i == 0, c).appear(i) }
                }
                .padding(12).glassEffect(.regular, in: .rect(cornerRadius: 30))
                if data.peopleAll > 0 { people(c) }
                VStack(alignment: .leading, spacing: 8) {
                    Text("Later today").font(.title3.bold()).foregroundStyle(c.ink)
                    if data.later.isEmpty { Text("Nothing else is planned.").foregroundStyle(c.soft) }
                    ForEach(data.later) { r in
                        Button { open(r.go) } label: {
                            HStack { Text(r.clock).fontWeight(.bold).frame(width: 82, alignment: .leading); Text(r.title).lineLimit(1); Spacer(minLength: 0) }
                                .font(.subheadline).foregroundStyle(c.ink).padding(.horizontal, 14).frame(minHeight: 46).background(c.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }.buttonStyle(.plain)
                    }
                }
                .padding(18).frame(maxWidth: .infinity, alignment: .leading).glassEffect(.regular, in: .rect(cornerRadius: 30))
                Button("As a list", action: asList).buttonStyle(DesignButton(fill: c.card, ink: c.ink)).frame(maxWidth: .infinity)
            }
            .padding(14).frame(maxWidth: 760).frame(maxWidth: .infinity)
        }
        .refreshable { reload() }
        .background { LivingBackdrop(night: scheme == .dark).ignoresSafeArea() }
    }
    private func row(_ n: NeedRow, _ first: Bool, _ c: DesignColors) -> some View {
        HStack(spacing: 10) {
            Button { open(n.go) } label: {
                VStack(alignment: .leading, spacing: 3) {
                    Text(n.title).font(first ? .title3.bold() : .headline).foregroundStyle(c.ink).lineLimit(2)
                    Text((n.amount.map { Fin.money($0) + " · " } ?? "") + n.why).font(.subheadline).foregroundStyle(c.soft).lineLimit(2)
                    if n.late { Text(n.time).font(.caption.weight(.bold)).foregroundStyle(scheme == .dark ? Color(hex: 0xFCA5A5) : Color(hex: 0xB3261E)) }
                }
                .multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
            }.buttonStyle(.plain)
            Button(n.act) { act(n, open, reload) }.buttonStyle(DesignButton(fill: c.btn, ink: c.btnInk))
        }
        .padding(14).background(c.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
    private func people(_ c: DesignColors) -> some View {
        let share = Double(data.peopleIn) / Double(max(1, data.peopleAll))
        return Button { open(.tab(.attendance)) } label: {
            VStack(alignment: .leading, spacing: 4) {
                Text("People in today").font(.title3.bold())
                ZStack(alignment: .bottom) {
                    Group {
                        Circle().trim(from: 0, to: 0.5).stroke(c.card, style: StrokeStyle(lineWidth: 22, lineCap: .round))
                        Circle().trim(from: 0, to: 0.5 * share * shown).stroke(c.btn, style: StrokeStyle(lineWidth: 22, lineCap: .round))
                    }
                    .rotationEffect(.degrees(180)).frame(width: 236, height: 236).frame(height: 130, alignment: .top).padding(.top, 12)
                    VStack(spacing: 0) { Text("\(data.peopleIn)").font(.system(size: 50, weight: .heavy)); Text("of \(data.peopleAll)" + (data.peopleAway > 0 ? ", \(data.peopleAway) on leave" : "")).font(.subheadline).foregroundStyle(c.soft) }
                }
                .frame(maxWidth: .infinity)
            }
            .foregroundStyle(c.ink).padding(18).frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
        }
        .buttonStyle(.plain).glassEffect(.regular, in: .rect(cornerRadius: 30))
        .onAppear { withAnimation(.timingCurve(0.4, 0, 0.1, 1, duration: 1.6)) { shown = 1 } }
    }
}

// MARK: Shape

struct ShapeToday: View {
    let data: TodayData
    let loaded: Bool
    let open: (TodayRow.Go) -> Void
    let asList: () -> Void
    let reload: () -> Void
    @Environment(\.colorScheme) private var scheme
    @State private var shown = 0.0
    var body: some View {
        let n = scheme == .dark, c = DesignColors.of(.shape, night: n), needs = data.needs
        ScrollView {
            VStack(spacing: 14) {
                hero(needs.first, needs.count, n).pop(0)
                if data.peopleAll > 0 { people(n).pop(1) }
                if needs.count > 1 {
                    HStack(spacing: 14) {
                        small(needs[1], .red(n)).pop(2)
                        if needs.count > 2 { small(needs[2], ShapeInk(fill: c.card, ink: c.ink)).pop(3) }
                    }
                    .fixedSize(horizontal: false, vertical: true)
                }
                later(needs.count, n).pop(4)
            }
            .padding(14).frame(maxWidth: 760).frame(maxWidth: .infinity)
        }
        .fontDesign(.rounded).refreshable { reload() }.background(c.bg.ignoresSafeArea())
    }

    private func hero(_ f: NeedRow?, _ count: Int, _ n: Bool) -> some View {
        let v = ShapeInk.violet(n), y = ShapeInk.yellow(n)
        return ZStack(alignment: .topTrailing) {
            RoundedRectangle(cornerRadius: 38, style: .continuous).fill(v.fill)
            SpinningCookie(shape: Cookie(), color: y.fill).frame(width: 214, height: 214).offset(x: 50, y: -50)
            VStack(spacing: 0) {
                Text(f?.amount.map { Fin.money($0) } ?? "\(count)").font(.system(size: f?.amount == nil ? 58 : 26, weight: .heavy)).minimumScaleFactor(0.5).lineLimit(1)
                Text(f?.amount != nil ? "to decide" : count == 0 ? "all clear" : count == 1 ? "needs you" : "need you").font(.subheadline.weight(.medium))
            }
            .foregroundStyle(y.ink).frame(width: 124).padding(.top, f?.amount == nil ? 20 : 40).padding(.trailing, 8)
            VStack(alignment: .leading, spacing: 10) {
                Text(f == nil ? Date.now.formatted(.dateTime.weekday(.wide).day().month(.wide)) : f!.late ? "First, it has waited too long" : "First").font(.headline.weight(.medium)).foregroundStyle(.white.opacity(0.85)).frame(maxWidth: 170, alignment: .leading)
                Spacer(minLength: 92)
                Text(f?.title ?? (loaded ? "Nothing needs you right now" : "Looking at your day…")).font(.system(size: 32, weight: .bold)).lineLimit(3).minimumScaleFactor(0.7)
                Text(f?.why ?? "No decision is waiting and nothing is late.").font(.body).foregroundStyle(.white.opacity(0.88)).lineLimit(3)
                HStack(spacing: 10) {
                    if let f {
                        Button(f.act) { act(f, open, reload) }.buttonStyle(DesignButton(fill: y.fill, ink: y.ink, r: 24, morph: true))
                        if f.quick { Button("Open") { open(f.go) }.buttonStyle(DesignButton(fill: .white.opacity(0.2), ink: .white, r: 24, morph: true)) }
                    }
                }
                .padding(.top, 6)
            }
            .foregroundStyle(.white).padding(24).frame(maxWidth: .infinity, alignment: .leading)
        }
        .clipShape(RoundedRectangle(cornerRadius: 38, style: .continuous))
    }

    private func people(_ n: Bool) -> some View {
        let y = ShapeInk.yellow(n)
        return Button { open(.tab(.attendance)) } label: {
            HStack(spacing: 16) {
                VStack(alignment: .leading, spacing: 4) { Text("People in today").font(.title2.weight(.semibold)); Text(data.peopleAway > 0 ? "\(data.peopleAway) on leave" : "Nobody is on leave").font(.body) }
                Spacer(minLength: 0)
                ZStack {
                    WavyRing(part: 1).stroke(y.ink.opacity(0.2), style: StrokeStyle(lineWidth: 9, lineCap: .round))
                    WavyRing(part: Double(data.peopleIn) / Double(max(1, data.peopleAll)) * shown).stroke(y.ink, style: StrokeStyle(lineWidth: 9, lineCap: .round))
                    VStack(spacing: -4) { Text("\(data.peopleIn)").font(.system(size: 46, weight: .heavy)); Text("of \(data.peopleAll)").font(.subheadline.weight(.medium)) }
                }
                .frame(width: 142, height: 142)
            }
            .padding(20).frame(maxWidth: .infinity)
        }
        .buttonStyle(TileStyle(ink: y)).onAppear { withAnimation(.timingCurve(0.4, 0, 0.1, 1, duration: 1.8)) { shown = 1 } }
    }

    private func small(_ x: NeedRow, _ ink: ShapeInk) -> some View {
        Button { open(x.go) } label: {
            VStack(alignment: .leading, spacing: 6) {
                Text(x.title).font(.title3.weight(.semibold)).lineLimit(3).multilineTextAlignment(.leading)
                Text(x.amount.map { Fin.money($0) } ?? x.why).font(x.amount == nil ? .subheadline : .title2.bold()).lineLimit(3).multilineTextAlignment(.leading).opacity(0.88)
                Spacer(minLength: 8)
                Button(x.act) { act(x, open, reload) }.buttonStyle(DesignButton(fill: ink.ink, ink: ink.fill, r: 23, morph: true))
            }
            .padding(18).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        }
        .buttonStyle(TileStyle(ink: ink))
    }

    private func later(_ count: Int, _ n: Bool) -> some View {
        let m = ShapeInk.mint(n)
        return VStack(alignment: .leading, spacing: 10) {
            HStack { Text("Later today").font(.title2.weight(.semibold)); Spacer(); Button(count > 3 ? "\(count - 3) more, as a list" : "As a list", action: asList).buttonStyle(DesignButton(fill: m.ink.opacity(0.12), ink: m.ink, r: 18, morph: true)) }
            if data.later.isEmpty { Text("Nothing else is planned.") }
            ForEach(data.later) { r in Button { open(r.go) } label: { HStack { Text(r.clock).bold().frame(width: 90, alignment: .leading); Text(r.title).lineLimit(1); Spacer(minLength: 0) }.frame(minHeight: 34) }.buttonStyle(.plain) }
        }
        .foregroundStyle(m.ink).padding(20).frame(maxWidth: .infinity, alignment: .leading).background(m.fill, in: RoundedRectangle(cornerRadius: 34, style: .continuous))
    }
}

/// Grows in with a small turn and a bounce, one after another.
private struct Pop: ViewModifier {
    let i: Int
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var on = false
    func body(content: Content) -> some View {
        content.scaleEffect(on || still ? 1 : 0.7).rotationEffect(.degrees(on || still ? 0 : -3)).opacity(on || still ? 1 : 0)
            .onAppear { withAnimation(.spring(response: 0.5, dampingFraction: 0.55).delay(Double(i) * 0.08)) { on = true } }
    }
}
private extension View { func pop(_ i: Int) -> some View { modifier(Pop(i: i)) } }

// MARK: Calm

struct SereneToday: View {
    let data: TodayData
    let loaded: Bool
    let open: (TodayRow.Go) -> Void
    let asList: () -> Void
    let reload: () -> Void
    @Environment(\.colorScheme) private var scheme
    @State private var pick: String?
    @State private var done: [NeedRow] = []
    @State private var rejecting: NeedRow?
    @State private var reason = ""
    var body: some View {
        let c = DesignColors.of(.serene, night: scheme == .dark), live = data.needs.filter { n in !done.contains { $0.id == n.id } }
        ScrollView {
            VStack(alignment: .leading, spacing: 4) {
                Text(loaded ? TodayData.heading(live.count) : "Looking at your day…").font(.system(size: 30, weight: .semibold)).kerning(-0.6).foregroundStyle(c.ink)
                Text(Date.now.formatted(.dateTime.weekday(.wide).day().month(.wide)) + ". Everything else is running.").foregroundStyle(c.soft).padding(.bottom, 14)
                ForEach(live + done) { n in row(n, done.contains { $0.id == n.id }, c) }
                Text(foot).font(.subheadline).foregroundStyle(c.soft).padding(.top, 20)
                Button("As a list", action: asList).buttonStyle(DesignButton(fill: c.hi, ink: c.ink, r: 12)).padding(.top, 8)
            }
            .padding(20).frame(maxWidth: 760, alignment: .leading).frame(maxWidth: .infinity)
        }
        .refreshable { reload() }
        .background(c.card.ignoresSafeArea())
        .alert(rejecting?.item?.rejectTitle ?? "Reject", isPresented: Binding(get: { rejecting != nil }, set: { if !$0 { rejecting = nil } })) {
            TextField("Why? (optional)", text: $reason)
            Button("Send", role: .destructive) { if let r = rejecting { r.item?.reject?(reason); finish(r) }; reason = ""; rejecting = nil }
            Button("Cancel", role: .cancel) { rejecting = nil }
        }
    }
    private var foot: String {
        var s = data.peopleAll > 0 ? "\(data.peopleIn) of \(data.peopleAll) people are in. " : ""
        if let l = data.later.first { s += "Next: \(l.title), \(l.clock)." } else { s += "Nothing else is planned today." }
        return s
    }
    private func finish(_ n: NeedRow) { withAnimation(.spring(response: 0.45, dampingFraction: 0.85)) { done.append(n); pick = nil }; DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { reload() } }

    /// One line; the one that is open shows its facts and what can be done.
    private func row(_ n: NeedRow, _ dn: Bool, _ c: DesignColors) -> some View {
        let on = pick == n.id && !dn
        return VStack(alignment: .leading, spacing: 0) {
            Button { Haptics.tap(); withAnimation(.spring(response: 0.42, dampingFraction: 0.82)) { pick = on ? nil : n.id } } label: {
                HStack(spacing: 14) {
                    ZStack {
                        RoundedRectangle(cornerRadius: 8).fill(dn ? c.acc : .clear)
                        RoundedRectangle(cornerRadius: 8).stroke(dn ? c.acc : c.soft, lineWidth: 2)
                        Tick().trim(from: 0, to: dn ? 1 : 0).stroke(c.card, style: StrokeStyle(lineWidth: 2.4, lineCap: .round, lineJoin: .round))
                    }
                    .frame(width: 24, height: 24)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(n.title).font(.body.weight(.semibold)).foregroundStyle(c.ink.opacity(dn ? 0.55 : 1)).lineLimit(on ? 3 : 1)
                        if !dn { Text(n.why).font(.subheadline).foregroundStyle(c.soft).lineLimit(on ? 4 : 1) }
                    }
                    .multilineTextAlignment(.leading)
                    Spacer(minLength: 4)
                    Text(dn ? "Done" : n.time).font(.subheadline.weight(.medium)).foregroundStyle(n.late && !dn ? c.acc : c.soft)
                }
                .frame(minHeight: dn ? 44 : 62).contentShape(Rectangle())
            }.buttonStyle(.plain)
            if on {
                VStack(spacing: 0) {
                    ForEach(facts(n), id: \.0) { f in Divider(); HStack { Text(f.0).foregroundStyle(c.soft); Spacer(); Text(f.1).fontWeight(.medium).foregroundStyle(c.ink) }.font(.subheadline).padding(.vertical, 11) }
                    HStack(spacing: 8) {
                        Button { if n.quick { n.item?.approve?(); Haptics.big(); finish(n) } else { open(n.go) } } label: { Text(n.act).frame(maxWidth: .infinity) }.buttonStyle(DesignButton(fill: c.btn, ink: c.btnInk, r: 12))
                        if n.item?.reject != nil { Button(n.item!.rejectTitle) { rejecting = n }.buttonStyle(DesignButton(fill: c.card, ink: c.ink, r: 12)) }
                        if n.quick { Button("Open") { open(n.go) }.buttonStyle(DesignButton(fill: c.card, ink: c.ink, r: 12)) }
                    }
                    .padding(.top, 8).padding(.bottom, 6)
                }
                .transition(.opacity.combined(with: .move(edge: .top)))
            }
        }
        .padding(.horizontal, 12).padding(.vertical, on ? 8 : 2)
        .background(on ? c.hi : .clear, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .padding(.horizontal, -12)
    }
    private func facts(_ n: NeedRow) -> [(String, String)] {
        var f: [(String, String)] = []
        if let i = n.item { f.append(("From", i.module)); if !i.company.isEmpty { f.append(("Company", i.company)) }; if let a = i.amount { f.append(("Amount", Fin.money(a))) }; f.append(("Asked on", i.since.formatted(date: .abbreviated, time: .omitted))) }
        return f
    }
}

private struct Tick: Shape {
    func path(in r: CGRect) -> Path { var p = Path(); p.move(to: CGPoint(x: r.width * 0.28, y: r.height * 0.52)); p.addLine(to: CGPoint(x: r.width * 0.44, y: r.height * 0.67)); p.addLine(to: CGPoint(x: r.width * 0.73, y: r.height * 0.34)); return p }
}

// MARK: - Task rows

/// A task in Loom (a promise as a thread) or in Shape (a tile in the colour of its day).
struct DesignTaskRow: View {
    let task: TaskItem
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @Environment(\.colorScheme) private var scheme
    var body: some View {
        if look.style == .loom {
            let c = LoomColors.of(scheme), i = LoomColors.pick(task.id), late = task.isOverdue
            VStack(alignment: .leading, spacing: 5) {
                HStack(alignment: .firstTextBaseline) {
                    Text(task.title).font(.headline).foregroundStyle(task.isDone ? c.soft : c.ink).lineLimit(2)
                    Spacer(minLength: 8)
                    Text(LoomPromise.left(task)).font(.subheadline.weight(.semibold)).foregroundStyle(late ? c.late : c.text[i]).fixedSize()
                }
                Text(LoomPromise.words(task, engine)).font(.subheadline).foregroundStyle(c.soft)
                LoomPromiseThread(given: task.createdAt, due: task.isDone ? task.completedAt ?? task.dueAt : task.dueAt, left: LoomPromise.daysLeft(task).map { late ? min($0, -1) : $0 }, done: task.isDone, late: late, color: late ? c.late : c.thread[i])
            }
            .fontWidth(.condensed).padding(.vertical, 4)
        } else {
            let ink = ShapeInk.of(task, scheme == .dark), left = LoomPromise.daysLeft(task)
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 5) {
                    Text(task.title).font(.title3.bold()).lineLimit(2).strikethrough(task.isDone)
                    Text(task.assignees.isEmpty ? "Anyone" : task.assignees.prefix(2).map { engine.name(of: $0) }.joined(separator: " and ")).font(.subheadline)
                    Text(LoomPromise.left(task)).font(.headline).padding(.top, 4)
                }
                Spacer(minLength: 0)
                ZStack { SpinningCookie(shape: .of(task.id), color: ink.ink.opacity(0.16)); Text(task.isDone ? "✓" : left.map { "\(abs($0))" } ?? "–").font(.title2.bold()) }.frame(width: 76, height: 76).accessibilityHidden(true)
            }
            .fontDesign(.rounded).foregroundStyle(ink.ink).padding(.vertical, 8)
        }
    }
}
