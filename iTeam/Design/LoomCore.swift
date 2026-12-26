import SwiftData
import SwiftUI

// Loom (26 Dec 2026): iTeam's own look, the same as on the PC and Android (LoomCore.kt). The day is a loom of eight
// threads. What is finished is woven cloth, what is still to come is loose thread, and things that depend on each other
// are tied. Here: the colours, what goes on the loom, and the drawing.

/// ₹1,000 once (Apple shows the exact price of the country). Free for the owner and the family and friends he adds.
extension Store {
    static let loomProductID = "com.jondhale.iteam.theme.loom"
    var ownsLoom: Bool { hasExtras || active.contains(Self.loomProductID) || (isSandbox && testUnlocked.contains(Self.loomProductID)) }
    var loomPrice: String { products[Self.loomProductID]?.displayPrice ?? "₹1,000" }
    var loomOnSale: Bool { products[Self.loomProductID] != nil }
}

struct LoomColors {
    let night: Bool
    let bg: Color, ink: Color, soft: Color, line: Color, card: Color, warp: Color, warp2: Color, late: Color
    let thread: [Color]
    let text: [Color]
    private static func l(_ v: [UInt32]) -> [Color] { v.map { Color(hex: $0) } }
    static let day = LoomColors(night: false, bg: Color(hex: 0xF8F9F8), ink: Color(hex: 0x20223A), soft: Color(hex: 0x5A5D74), line: Color(hex: 0xD5D7DE), card: .white,
                                warp: Color(hex: 0xDADCE3), warp2: Color(hex: 0xEBECEF), late: Color(hex: 0xC4213F),
                                thread: l([0xC4213F, 0x8A2F8F, 0x007C85, 0x3F7D1E, 0x2A3FA8, 0xE09A00, 0xD4571A, 0x20223A]),
                                text: l([0xC4213F, 0x8A2F8F, 0x007C85, 0x3F7D1E, 0x2A3FA8, 0x8F5C00, 0xB24410, 0x20223A]))
    static let dark = LoomColors(night: true, bg: Color(hex: 0x14163A), ink: Color(hex: 0xF1F0FF), soft: Color(hex: 0xB3B5DA), line: Color(hex: 0x383B72), card: Color(hex: 0x1E2150),
                                 warp: Color(hex: 0x262A63), warp2: Color(hex: 0x1C1F4C), late: Color(hex: 0xFF7C90),
                                 thread: l([0xFF7C90, 0xDD95E8, 0x4AD5DA, 0xA3DB66, 0x9AACFF, 0xFFC845, 0xFFA36B, 0xF1F0FF]),
                                 text: l([0xFF7C90, 0xDD95E8, 0x4AD5DA, 0xA3DB66, 0x9AACFF, 0xFFC845, 0xFFA36B, 0xF1F0FF]))
    static func of(_ scheme: ColorScheme) -> LoomColors { scheme == .dark ? dark : day }
    /// Always the same thread colour for the same chat or task.
    static func pick(_ id: String) -> Int {
        var h: UInt32 = 7
        for u in id.utf16 { h = h &* 31 &+ UInt32(u) }
        return Int(h & 0x7fffffff) % 7
    }
}

/// One thing on a thread. `at` is its time today; nil means it is waiting and has no set time.
struct LoomKnot: Identifiable {
    enum Go { case row(TodayRow.Go), chat(String), none }
    let id: String
    let row: Int
    let at: Date?
    let title: String
    let detail: String
    var late = false
    var item: InboxItem? = nil
    var go: Go = .none
    var keys: Set<String> = []
    var more = 0
}

/// Something finished today: a motif in the cloth.
struct LoomMotif { let row: Int; let at: Date; let color: Int }

struct LoomDay {
    static let threads = ["People", "Approvals", "Tasks", "Meetings", "Court", "Money", "Attendance", "Duties"]
    var now = Date.now
    var start = Date.now
    var end = Date.now
    var knots: [LoomKnot] = []
    var past: [LoomMotif] = []
    var notes: [String] = Array(repeating: "", count: 8)

    /// What a knot hangs together with: the same person, chat, company or matter. At most three.
    func ties(_ k: LoomKnot) -> [LoomKnot] {
        if k.more > 0 { return [] }
        let hits = knots.filter { $0.id != k.id && $0.more == 0 }.map { ($0, $0.keys.intersection(k.keys).count) }.filter { $0.1 > 0 }
        return hits.sorted { $0.1 > $1.1 }.prefix(3).map(\.0)
    }
    var heading: String {
        let w = now.timeIntervalSince(start) / max(1, end.timeIntervalSince(start))
        if w < 0.12 { return "The loom is set for today" }
        if w < 0.4 { return "Your day is taking shape" }
        if w < 0.6 { return "Half your day is woven" }
        if w < 0.82 { return "Most of your day is woven" }
        return "The last threads of the day"
    }

    /// A made-up day for the theme's preview.
    static let sample: LoomDay = {
        let s = Date(timeIntervalSince1970: 0)
        func t(_ h: Double) -> Date { s.addingTimeInterval(h * 3600) }
        func k(_ r: Int, _ h: Double, _ key: String) -> LoomKnot { LoomKnot(id: "s\(r)", row: r, at: t(h), title: "", detail: "", keys: [key]) }
        let past: [(Int, Double)] = [(0, 9), (0, 11.6), (1, 8.9), (1, 12.4), (2, 9.9), (3, 10.6), (3, 12.8), (4, 11.2), (5, 9.4), (5, 12.6), (6, 8.8), (6, 10.4), (7, 9.6), (7, 12.2)]
        return LoomDay(now: t(13.5), start: t(8), end: t(20), knots: [k(0, 14.6, "a"), k(1, 16, "b"), k(2, 15.2, "a"), k(3, 17.6, "a"), k(4, 18.5, "b"), k(5, 16.6, "a"), k(6, 19, "c"), k(7, 17, "c")],
                       past: past.map { LoomMotif(row: $0.0, at: t($0.1), color: ($0.0 + 5) % 8) })
    }()

    private static func row(_ module: String, _ go: TodayRow.Go = .none) -> Int {
        switch go {
        case .task: return 2
        case .matter: return 4
        case .tab(let t): switch t { case .finance: return 5; case .roster: return 7; case .meetings, .events: return 3; case .attendance: return 6; default: break }
        default: break
        }
        switch module {
        case "Tasks", "Task": return 2
        case "Finance", "Accounts", "Refunds": return 5
        case "Leave", "Attendance", "Visits", "Holidays", "Company": return 6
        case "Roster": return 7
        default: return 1
        }
    }

    /// Today as threads. Reads what Today and the chat list already read; nothing new is stored or sent.
    @MainActor static func load(_ e: SyncEngine, _ d: TodayData, room: Int) -> LoomDay {
        guard let ctx = e.context else { return LoomDay() }
        let now = Date.now, cal = Calendar.current, dayStart = cal.startOfDay(for: now)
        let start = min(dayStart.addingTimeInterval(8 * 3600), now.addingTimeInterval(-3600))
        let end = max(dayStart.addingTimeInterval(20 * 3600), now.addingTimeInterval(3 * 3600))
        let me = e.me
        let people = ((try? ctx.fetch(FetchDescriptor<Contact>())) ?? []).filter { $0.userID != me && $0.name.count >= 4 }.map { ($0.userID, $0.name) }
        let companies = d.present.map { ($0.id, $0.company) }.filter { $0.1.count >= 4 }
        let matters = ((try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.module == "legal" && $0.parentID == "" && !$0.deleted }))) ?? []).filter { $0.title.count >= 6 }.map { ($0.id, $0.title) }
        let tasks = (try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted }))) ?? []
        let convs = ((try? ctx.fetch(FetchDescriptor<Conversation>(sortBy: [SortDescriptor(\.lastActivity, order: .reverse)]))) ?? []).filter { !$0.left && !$0.locked && !$0.archived && !$0.muted }
        let taskByID = Dictionary(tasks.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })

        func chatKey(_ c: String?) -> String? {
            guard let c, let conv = convs.first(where: { $0.id == c }) else { return nil }
            return conv.isGroup ? "v:" + c : conv.peerID.map { "p:" + $0 }
        }
        func keys(_ text: String, _ go: LoomKnot.Go) -> Set<String> {
            var k = Set<String>()
            for (id, n) in people where text.localizedCaseInsensitiveContains(n) { k.insert("p:" + id) }
            for (id, n) in companies where text.localizedCaseInsensitiveContains(n) { k.insert("c:" + id) }
            for (id, n) in matters where text.localizedCaseInsensitiveContains(n) { k.insert("m:" + id) }
            switch go {
            case .chat(let c): if let x = chatKey(c) { k.insert(x) }
            case .row(.task(let id)):
                if let t = taskByID[id] { if let x = chatKey(t.convID) { k.insert(x) }; for a in t.assignees + [t.createdBy] where a != me && !a.isEmpty { k.insert("p:" + a) } }
            case .row(.matter(let id)): k.insert("m:" + id)
            default: break
            }
            return k
        }
        var all: [LoomKnot] = [], past: [LoomMotif] = [], unread = 0
        func add(_ row: Int, _ at: Date?, _ title: String, _ detail: String, _ late: Bool, _ item: InboxItem?, _ go: LoomKnot.Go, _ extra: String = "") {
            let id = "\(row)|\(title)|\(detail)"
            if all.contains(where: { $0.id == id }) { return }
            all.append(LoomKnot(id: id, row: row, at: at, title: title, detail: detail, late: late, item: item, go: go, keys: keys(title + " " + detail + " " + extra, go)))
        }
        for c in convs where c.unread > 0 || c.lastActivity >= dayStart {
            if c.lastActivity >= dayStart, c.lastActivity <= now { past.append(LoomMotif(row: 0, at: c.lastActivity, color: LoomColors.pick(c.id))) }
            if c.unread > 0 { unread += c.unread; add(0, nil, c.title, c.lastPreview, false, nil, .chat(c.id)) }
        }
        for i in d.decide {
            let wait = i.waitingDays == 0 ? "" : i.waitingDays == 1 ? "Waiting since yesterday. " : "Waiting for \(i.waitingDays) days. "
            add(row(i.module), nil, i.title, wait + i.detail + (i.amount.map { ". " + Fin.money($0) } ?? ""), i.waitingDays >= 7, i, .row(.approvals), i.company)
        }
        for r in d.attention where r.icon != "hourglass" { add(row(r.detail.components(separatedBy: " · ").first ?? "", r.go), nil, r.title, r.detail, true, nil, .row(r.go)) }
        for r in d.schedule {
            let at = r.at.flatMap { $0 > dayStart ? $0 : nil }
            let line = row(r.detail.components(separatedBy: " · ").first ?? "", r.go)
            if let at, at <= now, line != 2 { past.append(LoomMotif(row: line, at: at, color: (line + 3) % 8)) }
            else { add(line, at.flatMap { $0 > now ? $0 : nil }, r.title, r.detail, at.map { $0 <= now } ?? false, nil, .row(r.go)) }
        }
        for t in tasks { if t.isDone, let c = t.completedAt, c >= dayStart, c <= now { past.append(LoomMotif(row: 2, at: c, color: LoomColors.pick(t.id))) } }
        let dayKey = Att.key(now)
        let entries = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "entry" && $0.day == dayKey && !$0.deleted }))) ?? []
        for x in entries where x.updatedAt >= dayStart && x.updatedAt <= now { past.append(LoomMotif(row: 6, at: x.updatedAt, color: 2)) }
        var seen = Set<String>()
        past = past.filter { $0.at >= start && seen.insert("\($0.row)-\(Int($0.at.timeIntervalSince1970 / 1200))").inserted }

        // A key that nearly everything shares says nothing.
        var count: [String: Int] = [:]
        for k in all { for x in k.keys { count[x, default: 0] += 1 } }
        let common = Set(count.filter { $0.value > 5 }.keys)
        var shown: [LoomKnot] = []
        for r in 0..<8 {
            let mine = all.filter { $0.row == r }
            let timed = mine.filter { $0.at != nil }.sorted { $0.at! < $1.at! }.prefix(room)
            let waiting = mine.filter { $0.at == nil }.sorted { a, b in (a.item != nil ? 2 : 0) + (a.late ? 1 : 0) > (b.item != nil ? 2 : 0) + (b.late ? 1 : 0) }
            let space = max(1, room - timed.count)
            let keep = waiting.count > space ? Array(waiting.prefix(max(0, space - 1))) : waiting
            for var k in Array(timed) + keep { k.keys.subtract(common); shown.append(k) }
            let rest = Array(waiting.dropFirst(keep.count))
            if let first = rest.first {
                if rest.count == 1 { var k = first; k.keys.subtract(common); shown.append(k) }
                else { shown.append(LoomKnot(id: "more\(r)", row: r, at: nil, title: "\(rest.count) more", detail: rest.prefix(4).map(\.title).joined(separator: ", ") + (rest.count > 4 ? " and others" : ""),
                                             late: rest.contains { $0.late }, go: first.item != nil ? .row(.approvals) : r == 0 ? .none : first.go, more: rest.count)) }
            }
        }
        func n(_ r: Int) -> Int { all.filter { $0.row == r }.count }
        func say(_ c: Int, _ what: String, _ none: String) -> String { c == 0 ? none : "\(c) \(what)" }
        let p = d.present.reduce(0) { $0 + $1.present }, total = d.present.reduce(0) { $0 + $1.total }
        return LoomDay(now: now, start: start, end: end, knots: shown, past: past, notes: [
            say(unread, "unread", "all read"), say(n(1), "waiting", "none waiting"), say(n(2), "open today", "none today"), say(n(3), "to come", "none left"),
            say(n(4), "to see to", "nothing listed"), say(n(5), "to see to", "nothing due"), total > 0 ? "\(p) of \(total) in" : say(n(6), "waiting", "nothing waiting"), say(n(7), "to come", "nothing left")])
    }
}

// MARK: - Promises (tasks)

@MainActor enum LoomPromise {
    /// Who promised whom, in words.
    static func words(_ t: TaskItem, _ e: SyncEngine) -> String {
        func n(_ u: String) -> String { String(e.name(of: u).split(separator: " ").first ?? "Someone") }
        let others = t.assignees.filter { $0 != e.me }, mine = t.assignees.contains(e.me)
        if t.assignees.isEmpty { return t.convID == nil ? "A promise to yourself" : "Anyone in the chat" }
        if mine && t.createdBy == e.me && others.isEmpty { return "A promise to yourself" }
        if mine && t.createdBy != e.me { return "You promised " + n(t.createdBy) }
        return others.prefix(2).map(n).joined(separator: " and ") + (others.count > 2 ? " and \(others.count - 2) more" : "") + " promised " + (t.createdBy == e.me ? "you" : n(t.createdBy))
    }
    static func daysLeft(_ t: TaskItem) -> Int? {
        guard let d = t.dueAt else { return nil }
        let c = Calendar.current
        return c.dateComponents([.day], from: c.startOfDay(for: .now), to: c.startOfDay(for: d)).day
    }
    static func left(_ t: TaskItem) -> String {
        if t.isDone { return "Kept" }
        guard let due = t.dueAt, let n = daysLeft(t) else { return "No end tied yet" }
        let c = Calendar.current.dateComponents([.hour, .minute], from: due), m = (c.hour ?? 0) * 60 + (c.minute ?? 0)
        let timed = m > 0 && m < 1439
        let at = timed ? ", " + due.formatted(date: .omitted, time: .shortened) : ""
        switch n {
        case ..<(-1): return "\(-n) days late"
        case -1: return "One day late"
        case 0: return due < .now && timed ? "Late since " + due.formatted(date: .omitted, time: .shortened) : "Due today" + at
        case 1: return "Tomorrow" + at
        default: return "\(n) days left"
        }
    }
}

// MARK: - The drawing

/// Eight strings that can be plucked.
final class LoomStrings {
    static let n = 72
    private var u = Array(repeating: Array(repeating: 0.0, count: 73), count: 8), v = Array(repeating: Array(repeating: 0.0, count: 73), count: 8)
    private var last = 0.0, owed = 0.0
    func kick(_ row: Int, _ at: Double, _ force: Double) {
        guard (0..<8).contains(row) else { return }
        let j = Int((at * Double(Self.n)).rounded())
        for d in -4...4 where j + d > 0 && j + d < Self.n { v[row][j + d] += force * exp(-Double(d * d) / 5) * 0.55 }
    }
    func step(to t: Double) {
        if last > 0 { owed = min(owed + min(max(t - last, 0), 0.1) * 120, 8) }
        last = t
        while owed >= 1 { owed -= 1
            for i in 0..<8 {
                for j in 1..<Self.n { v[i][j] = (v[i][j] + (u[i][j - 1] + u[i][j + 1] - 2 * u[i][j]) * 0.34 - u[i][j] * 0.012) * 0.982 }
                for j in 1..<Self.n { u[i][j] += v[i][j] * 0.6 }
            }
        }
    }
    func at(_ row: Int, _ p: Double) -> Double {
        let x = min(max(p * Double(Self.n), 0), Double(Self.n) - 0.001), a = Int(x), b = x - Double(a)
        return u[row][a] * (1 - b) + u[row][a + 1] * b
    }
}

/// Where things are. On a phone the finished part of the day takes less room than what is still to come.
struct LoomGeo {
    let day: LoomDay
    let x0: Double, x1: Double, y0: Double, rh: Double, dp: Double, nx: Double
    let knotX: [String: Double]
    init(_ day: LoomDay, x0: Double, x1: Double, y0: Double, rh: Double, dp: Double = 1, most: Double = 0.4) {
        self.day = day; self.x0 = x0; self.x1 = x1; self.y0 = y0; self.rh = rh; self.dp = dp
        let f = day.now.timeIntervalSince(day.start) / max(1, day.end.timeIntervalSince(day.start))
        nx = x0 + (x1 - x0) * min(most, max(0.12, f))
        var out: [String: Double] = [:]
        let nx = nx
        for r in 0..<8 {
            let timed = day.knots.filter { $0.row == r && $0.at != nil }, waiting = day.knots.filter { $0.row == r && $0.at == nil }
            var taken: [Double] = []
            for k in timed { let x = min(max(Self.tx(k.at!, day, x0, x1, nx), nx + 16 * dp), x1 - 12 * dp); out[k.id] = x; taken.append(x) }
            if waiting.isEmpty { continue }
            let step = min(230 * dp, (x1 - nx - 26 * dp) / Double(waiting.count))
            var x = nx + 22 * dp
            for k in waiting {
                var tries = 0
                while tries < 20, taken.contains(where: { abs($0 - x) < min(step * 0.8, 90 * dp) }), x + 20 * dp < x1 - 40 * dp { x += 20 * dp; tries += 1 }
                let at = min(x, x1 - 12 * dp); out[k.id] = at; taken.append(at); x += step
            }
        }
        knotX = out
    }
    static func tx(_ d: Date, _ day: LoomDay, _ x0: Double, _ x1: Double, _ nx: Double) -> Double {
        if d <= day.now { return x0 + (nx - x0) * d.timeIntervalSince(day.start) / max(1, day.now.timeIntervalSince(day.start)) }
        return nx + (x1 - nx) * d.timeIntervalSince(day.now) / max(1, day.end.timeIntervalSince(day.now))
    }
    func tx(_ d: Date) -> Double { Self.tx(d, day, x0, x1, nx) }
    func ry(_ r: Int) -> Double { y0 + rh * Double(r) + rh / 2 }
}

final class LoomPainter {
    let strings = LoomStrings()
    private var began = 0.0
    private var clothKey = ""
    private var cloth: [(Color, Path)] = []
    /// Seconds since the loom was first drawn (the cloth opens in the first second and a half).
    func age(_ t: Double) -> Double { if began == 0 { began = t }; return t - began }
    func restart() { began = 0 }

    /// The woven part, one path for each colour: over and under in the warp's colours, a band of the thread's colour, a motif for each finished thing.
    private func weave(_ g: LoomGeo, _ c: LoomColors, _ extra: [LoomMotif]) {
        let s = g.rh / 11, w = Int((g.nx - g.x0) / s)
        let key = "\(c.night)|\(w)|\(g.rh)|\(g.y0)|\(g.day.past.count)|\(extra.count)|\(g.day.start.timeIntervalSince1970)"
        if key == clothKey { return }
        clothKey = key; cloth = []
        guard w > 0 else { return }
        // 0…7 threads, 8 warp, 9 warp2, 10 background
        var paths = Array(repeating: Path(), count: 11)
        let motifs = Dictionary(grouping: g.day.past + extra, by: \.row)
        let cell = s * 0.88
        for y in 0..<88 {
            let r = y / 11, a = abs(y % 11 - 5)
            let marks = (motifs[r] ?? []).map { (Int(((g.tx($0.at) - g.x0) / s).rounded()), $0.color) }
            for x in 0..<w {
                let over = (x + y) % 2 == 0
                var col = over ? 8 : 9
                if a <= 2 && over { col = r }
                if a == 4 && over && x % 4 < 2 { col = r }
                for (ex, mc) in marks { let d = abs(x - ex) + a; if d <= 5 { col = d % 2 == 1 ? mc : 10 }; if d == 6 { col = r } }
                paths[col].addRect(CGRect(x: g.x0 + Double(x) * s, y: g.y0 + Double(y) * s, width: cell, height: cell))
            }
        }
        for i in 0..<11 { cloth.append((i < 8 ? c.thread[i] : i == 8 ? c.warp : i == 9 ? c.warp2 : c.bg, paths[i])) }
    }

    func y(_ g: LoomGeo, _ row: Int, _ x: Double, _ t: Double, _ still: Bool) -> Double {
        if x <= g.nx { return g.ry(row) }
        let sway = still ? 0 : sin(x / g.dp * 0.012 + t * 1.1 + Double(row) * 1.7) * 2.2 * min(1, (x - g.nx) / (160 * g.dp)) * g.dp
        return g.ry(row) + strings.at(row, (x - g.nx) / (g.x1 - g.nx)) * g.dp + sway
    }

    func paint(_ ctx: inout GraphicsContext, _ g: LoomGeo, _ c: LoomColors, sel: LoomKnot?, done: [LoomMotif], clock: Double, still: Bool) {
        let t = still ? 0 : age(clock), dp = g.dp
        if !still { strings.step(to: clock) }
        let ties = sel.map { g.day.ties($0) } ?? []
        let rows: Set<Int> = sel.map { s in Set(ties.map(\.row) + [s.row]) } ?? Set(0..<8)
        let e = still ? 1 : 1 - pow(1 - min(1, t / 1.5), 3)
        let edge = g.x0 + (g.nx - g.x0) * e
        weave(g, c, done)
        ctx.drawLayer { l in
            l.clip(to: Path(CGRect(x: g.x0, y: g.y0, width: edge - g.x0, height: g.rh * 8)))
            for (col, p) in cloth { l.fill(p, with: .color(col)) }
        }
        for i in 0..<8 {
            let on = rows.contains(i)
            var p = Path()
            for q in -1...1 {
                var x = edge, first = true
                while x <= g.x1 + 0.5 {
                    let pt = CGPoint(x: x, y: y(g, i, x, t, still) + Double(q) * (3.4 + sin(x / dp * 0.05 + Double(i)) * 1.1) * dp)
                    if first { p.move(to: pt); first = false } else { p.addLine(to: pt) }
                    x += 9 * dp
                }
            }
            ctx.stroke(p, with: .color(c.thread[i].opacity(on ? 1 : 0.5)), style: StrokeStyle(lineWidth: (on ? 2.1 : 1.4) * dp, lineCap: .round))
        }
        if let s = sel, let k0 = g.knotX[s.id] {
            let ky = y(g, s.row, k0, t, still)
            for o in ties {
                guard let x = g.knotX[o.id] else { continue }
                let yy = y(g, o.row, x, t, still), m = (k0 + x) / 2
                var p = Path(); p.move(to: CGPoint(x: k0, y: ky)); p.addCurve(to: CGPoint(x: x, y: yy), control1: CGPoint(x: m, y: ky), control2: CGPoint(x: m, y: yy))
                ctx.stroke(p, with: .color(c.thread[o.row]), style: StrokeStyle(lineWidth: 3 * dp, lineCap: .round, dash: [2 * dp, 9 * dp], dashPhase: -t * 22 * dp))
            }
        }
        for k in g.day.knots {
            guard let x = g.knotX[k.id], x >= edge else { continue }
            let on = k.id == sel?.id, tied = ties.contains { $0.id == k.id }, a = sel == nil || on || tied ? 1.0 : 0.6
            let r = ((on ? 11 : 7.5) + (on && !still ? sin(t * 3) * 1.2 : 0)) * dp, at = CGPoint(x: x, y: y(g, k.row, x, t, still)), col = c.thread[k.row].opacity(a)
            // A diamond has a set time today; a loop is waiting with no set time.
            if k.at != nil {
                func diamond(_ q: Double) -> Path { let z = q * 1.414; var p = Path(); p.move(to: CGPoint(x: at.x, y: at.y - z)); p.addLine(to: CGPoint(x: at.x + z, y: at.y)); p.addLine(to: CGPoint(x: at.x, y: at.y + z)); p.addLine(to: CGPoint(x: at.x - z, y: at.y)); p.closeSubpath(); return p }
                ctx.fill(diamond(r), with: .color(c.bg)); ctx.fill(diamond(r), with: .color(col)); ctx.fill(diamond(r * 0.42), with: .color(c.bg))
            } else {
                let ring = Path(ellipseIn: CGRect(x: at.x - r, y: at.y - r, width: 2 * r, height: 2 * r))
                ctx.fill(ring, with: .color(c.bg)); ctx.stroke(ring, with: .color(col), lineWidth: r * 0.55)
            }
        }
        // The shuttle runs up and down at "now".
        let sy = still ? g.ry(3) + g.rh / 2 : g.y0 + g.rh * 4 + sin(t * 0.55) * g.rh * 3.6, sx = edge + 3 * dp, hh = 30 * dp
        var sh = Path(); sh.move(to: CGPoint(x: sx, y: sy - hh)); sh.addQuadCurve(to: CGPoint(x: sx, y: sy + hh), control: CGPoint(x: sx + 13 * dp, y: sy)); sh.addQuadCurve(to: CGPoint(x: sx, y: sy - hh), control: CGPoint(x: sx - 13 * dp, y: sy))
        ctx.fill(sh, with: .color(c.thread[7]))
        ctx.fill(Path(CGRect(x: sx - 2 * dp, y: sy - 12 * dp, width: 4 * dp, height: 24 * dp)), with: .color(c.thread[min(6, max(0, Int((sy - g.y0) / g.rh)))]))
    }
}

/// The thread under a chat: a loop for each message not read yet.
struct LoomLoops: Shape {
    var loops: Int
    func path(in r: CGRect) -> Path {
        var p = Path(); let m = r.midY; p.move(to: CGPoint(x: 2, y: m))
        let k = loops <= 0 ? 0 : min(loops + 2, 12, max(1, Int((r.width - 40) / 24)))
        for i in 0..<k { let a = 2 + Double(i) * 24
            p.addCurve(to: CGPoint(x: a + 12, y: m + 7), control1: CGPoint(x: a + 20, y: m - 13), control2: CGPoint(x: a + 26, y: m + 11))
            p.addCurve(to: CGPoint(x: a + 24, y: m), control1: CGPoint(x: a - 2, y: m + 3), control2: CGPoint(x: a + 4, y: m - 6)) }
        p.addLine(to: CGPoint(x: r.width - 2, y: m))
        return p
    }
}

struct LoomChatThread: View {
    let id: String
    let unread: Int
    @Environment(\.colorScheme) private var scheme
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var drawn = 0.0
    var body: some View {
        LoomLoops(loops: unread).trim(from: 0, to: still ? 1 : drawn)
            .stroke(LoomColors.of(scheme).thread[LoomColors.pick(id)], style: StrokeStyle(lineWidth: unread > 0 ? 3.5 : 2.5, lineCap: .round))
            .frame(height: 22).accessibilityHidden(true)
            .onAppear { withAnimation(.timingCurve(0.5, 0, 0.1, 1, duration: 1.3)) { drawn = 1 } }
    }
}

/// The thread a conversation hangs on, down the left of the chat, swaying a little.
struct LoomSpine: View {
    let id: String
    @Environment(\.colorScheme) private var scheme
    @Environment(\.accessibilityReduceMotion) private var still
    static let x = 18.0
    var body: some View {
        let col = LoomColors.of(scheme).thread[LoomColors.pick(id)]
        TimelineView(.animation(minimumInterval: 1 / 30, paused: still)) { tl in
            Canvas { g, size in
                let t = still ? 0 : tl.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 10_000)
                var p = Path(); var y = -10.0
                while y <= size.height + 12 { let pt = CGPoint(x: Self.x + sin(y * 0.018 + t * 0.8) * 3, y: y); if y < 0 { p.move(to: pt) } else { p.addLine(to: pt) }; y += 12 }
                g.stroke(p, with: .color(col), style: StrokeStyle(lineWidth: 4, lineCap: .round))
            }
        }
        .allowsHitTesting(false).accessibilityHidden(true)
    }
}

/// One promise: a thread from the day it was given to the day it is due, over a fortnight around today. Slack means time
/// left; past its day it frays.
struct LoomPromiseThread: View {
    let given: Date
    let due: Date?
    let left: Int?
    let done: Bool
    let late: Bool
    let color: Color
    @Environment(\.colorScheme) private var scheme
    @Environment(\.accessibilityReduceMotion) private var still
    var body: some View {
        let c = LoomColors.of(scheme)
        TimelineView(.animation(minimumInterval: 1 / 30, paused: still)) { tl in
            Canvas { g, size in
                let t = still ? 0 : tl.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 10_000)
                let today = Calendar.current.startOfDay(for: .now), w = size.width, y = 14.0
                func x(_ d: Date) -> Double { min(1, max(0, (d.timeIntervalSince(today) / 86_400 + 7) / 14)) * (w - 70) + 6 }
                var line = Path(); line.move(to: CGPoint(x: x(today), y: 0)); line.addLine(to: CGPoint(x: x(today), y: size.height))
                g.stroke(line, with: .color(c.ink), lineWidth: 2)
                let end = due ?? today.addingTimeInterval(6 * 86_400), b = x(end), a = min(x(given), b - 14)
                g.fill(Path(ellipseIn: CGRect(x: a - 5, y: y - 5, width: 10, height: 10)), with: .color(color))
                var p = Path(); p.move(to: CGPoint(x: a, y: y))
                if done {
                    p.addLine(to: CGPoint(x: b, y: y)); g.stroke(p, with: .color(color), style: StrokeStyle(lineWidth: 4.5, lineCap: .round, dash: [8, 8]))
                    return
                }
                let slack = left == nil ? 9 : (left ?? 0) <= 1 ? 0 : min(18, 5 + Double(left ?? 0) * 2.5)
                p.addQuadCurve(to: CGPoint(x: b, y: y), control: CGPoint(x: (a + b) / 2, y: y + slack + (still ? 0 : sin(t * 0.9 + a) * min(3, slack * 0.2))))
                g.stroke(p, with: .color(color), style: StrokeStyle(lineWidth: (left ?? 9) <= 1 ? 5 : 3.5, lineCap: .round, dash: left == nil ? [2, 8] : []))
                guard late else { return }
                g.drawLayer { l in
                    l.translateBy(x: b, y: y); l.rotate(by: .degrees(still ? 0 : sin(t * 1.3 + a) * 2.5))
                    for f in [(18.0, -1.0, 30.0, -10.0, 56.0, -12.0), (20, 0, 34, -4, 60, -5), (18, 1, 34, 3, 58, 3), (18, 2, 30, 8, 58, 10), (14, 3, 26, 12, 48, 16)] {
                        var q = Path(); q.move(to: .zero); q.addCurve(to: CGPoint(x: f.4, y: f.5), control1: CGPoint(x: f.0, y: f.1), control2: CGPoint(x: f.2, y: f.3))
                        l.stroke(q, with: .color(color), style: StrokeStyle(lineWidth: 1.8, lineCap: .round))
                    }
                }
            }
        }
        .frame(height: 36).accessibilityHidden(true)
    }
}
