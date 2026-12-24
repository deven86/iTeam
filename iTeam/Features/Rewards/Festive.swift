import SwiftUI

// MARK: - Christmas and New Year on the Home screen (24 Dec 2026 – 15 Jan 2027)
//
// Free for everyone and on by itself until 15 January; then every Home screen goes back to what its owner had.
// Follows the clock: sunrise, day, sunset, night. Christmas until 30 December (Santa flies at night), the countdown on
// the 31st, then fireworks and a plane pulling the day's message. The drawing is in FestiveScene.swift.

enum Festive {
    static let slug = "festive", onKey = "festive.on"
    /// The simulator check only: moves this theme's clock.
    nonisolated(unsafe) static var shift: TimeInterval = 0
    /// The simulator check only: the pass in front of the chats may run again.
    nonisolated(unsafe) static var frontShown = false

    static func at(_ real: Date = .now) -> Date { real.addingTimeInterval(shift) }
    private static func day(_ y: Int, _ m: Int, _ d: Int) -> Date { Calendar(identifier: .gregorian).date(from: DateComponents(year: y, month: m, day: d)) ?? .distantPast }
    static var newYear: Date { day(2027, 1, 1) }
    /// 24 December 2026 to the end of 15 January 2027, on this phone's clock.
    static var active: Bool { let n = at(); return n >= day(2026, 12, 24) && n < day(2027, 1, 16) }
    static let messages = ["Happy New Year! This year is yours", "Small steps every day. Big wins ahead", "Start now. Perfect can wait", "You are stronger than you think",
                           "Dream big. Work hard. Stay kind", "One good day at a time", "Your effort today is your pride tomorrow", "Keep going. You are closer than you know",
                           "Focus on progress, not perfection", "Believe in yourself and begin", "Good teams make great years", "Turn your plans into action today",
                           "Every sunrise is a fresh start", "Be proud of how far you have come", "Make this the year you never gave up"]
    static func words(_ d: Date) -> [String] {
        let i = Calendar(identifier: .gregorian).dateComponents([.day], from: newYear, to: d).day ?? 0
        return messages[max(0, i) % messages.count].split(separator: " ").map(String.init)
    }
    static func hour(_ d: Date) -> Double { let c = Calendar.current.dateComponents([.hour, .minute], from: d); return Double(c.hour ?? 12) + Double(c.minute ?? 0) / 60 }
    /// How light the scene is behind the title, 0 … 1.
    static func tone(_ d: Date) -> Double {
        let h = hour(d)
        if h < 5.5 || h >= 19 { return 0.1 }
        if h < 7.5 { return 0.1 + 0.35 * (h - 5.5) }
        return h < 17 ? 0.8 : 0.8 - 0.35 * (h - 17)
    }

    static func paint(_ g: GraphicsContext, _ size: CGSize, _ t: Double, _ d: Date) {
        let left = newYear.timeIntervalSince(d), h = hour(d)
        if left > 86_400 { FestivePainter(g).christmas(size.width, size.height, t, h); return }
        let s = max(0, Int(left.rounded(.up)))
        let p = FestivePainter(g, message: words(d), count: String(format: "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60), year: "2027")
        p.newYear(size.width, size.height, t, h, left > 0 ? 1 : 0, 2027)
    }
}

struct FestiveBackdrop: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var scheme
    @State private var start = Date.now
    var body: some View {
        let fps: Double = ProcessInfo.processInfo.isLowPowerModeEnabled ? 10 : 30
        TimelineView(.animation(minimumInterval: 1.0 / fps, paused: reduceMotion)) { ctx in
            let t = reduceMotion ? 8 : max(0, ctx.date.timeIntervalSince(start)), d = Festive.at(ctx.date), tone = Festive.tone(d)
            Canvas(rendersAsynchronously: true) { g, size in Festive.paint(g, size, t, d) }
                .overlay(alignment: .top) {
                    // Only a light touch behind the title, gone before the scene begins.
                    if scheme == .light && tone < 0.42 { veil(.white, 0.66) } else if scheme == .dark && tone > 0.55 { veil(.black, 0.42) }
                }
        }
        .ignoresSafeArea().allowsHitTesting(false).accessibilityHidden(true)
    }
    private func veil(_ c: Color, _ a: Double) -> LinearGradient {
        LinearGradient(stops: [.init(color: c.opacity(a), location: 0), .init(color: c.opacity(a * 0.6), location: 0.12), .init(color: c.opacity(0), location: 0.3)], startPoint: .top, endPoint: .bottom)
    }
}

/// In front of the chats, never in the way of a tap: Santa or the banner plane once when the app is opened, and at
/// midnight on 31 December the last ten seconds and the fireworks.
struct FestiveFront: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var pass: Date?
    @State private var midnight = false
    var body: some View {
        ZStack {
            if midnight {
                TimelineView(.animation(minimumInterval: 1.0 / 30)) { ctx in
                    let left = Festive.newYear.timeIntervalSince(Festive.at(ctx.date))
                    Canvas(rendersAsynchronously: true) { g, size in
                        FestivePainter(g, year: "2027", ten: "\(Int(max(1, left.rounded(.up))))").midnight(size.width, size.height, 40 - left, left)
                    }
                }
                .ignoresSafeArea()
            } else if let pass {
                TimelineView(.animation(minimumInterval: 1.0 / 30)) { ctx in
                    let t = ctx.date.timeIntervalSince(pass), d = Festive.at(ctx.date)
                    Canvas(rendersAsynchronously: true) { g, size in
                        FestivePainter(g, message: Festive.words(d)).frontPass(size.width, size.height, max(0, t), d < Festive.newYear ? 0 : 1)
                    }
                }
                .ignoresSafeArea()
            }
        }
        .allowsHitTesting(false).accessibilityHidden(true)
        .task { await onePass() }
        .task { await atMidnight() }
    }
    private func onePass() async {
        let d = Festive.at(), h = Festive.hour(d), left = Festive.newYear.timeIntervalSince(d)
        // Santa only at night; on the 31st the countdown has the screen to itself.
        guard !Festive.frontShown, !reduceMotion, left <= 0 || (left > 86_400 && (h >= 18.5 || h < 5.5)) else { return }
        try? await Task.sleep(for: .seconds(1.2))
        guard !Task.isCancelled, !midnight else { return }
        Festive.frontShown = true; pass = .now
        try? await Task.sleep(for: .seconds(24))
        pass = nil
    }
    private func atMidnight() async {
        let left = Festive.newYear.timeIntervalSince(Festive.at())
        guard left > -5, left < 86_400 else { return }
        if left > 10 { try? await Task.sleep(for: .seconds(left - 10)) }
        guard !Task.isCancelled else { return }
        // The phone may have slept through it: look at the clock again.
        let now = Festive.newYear.timeIntervalSince(Festive.at())
        guard now > -20 else { return }
        pass = nil; midnight = true
        try? await Task.sleep(for: .seconds(max(0, now + 24)))
        midnight = false
    }
}

/// At night the scene is dark: in a light look the chat list takes the dark look over it, or its titles could not be read.
struct FestiveNight: ViewModifier {
    @Environment(\.colorScheme) private var scheme
    @Environment(\.look) private var look
    @Environment(\.accessibilityReduceTransparency) private var plain
    @State private var night = Festive.tone(Festive.at()) < 0.42
    private let tick = Timer.publish(every: 30, on: .main, in: .common).autoconnect()
    func body(content: Content) -> some View {
        // A look that is light by design keeps its light cards, so it keeps its dark text too (a stronger veil helps the title).
        let other = LookManager.shared.resolve(systemScheme: .dark, reduceTransparency: plain)
        let dark = night && scheme == .light && other.colorScheme != .light
        let l = dark ? other : look
        content
            .environment(\.look, l)
            .environment(\.colorScheme, dark ? .dark : scheme)
            .toolbarColorScheme(dark ? .dark : nil, for: .navigationBar)
            .onReceive(tick) { _ in let n = Festive.tone(Festive.at()) < 0.42; if n != night { night = n } }
    }
}
