import SwiftUI
import SwiftData
import CoreLocation
import QuickLook

// MARK: - Roster: who does what, half-hour by half-hour
//
// Records are AttRecord kind "roster" (work, handover of charge, day close) and belong to a company from Attendance.
// Owner and admins see everyone; a person sees their own roster. Everything is read once into a `RosterBoard`
// (never on every redraw).

struct RSlot: Identifiable, Hashable {
    let id: String
    let memberID: String
    let userID: String
    let name: String
    let day: String
    let start: Int
    let end: Int
    let title: String
    let tag: String
    let notes: String
    let status: String
    let by: String
    let byName: String
    let reason: String
    let doneBy: String
    let link: String
    let linkTitle: String
    var spot = ""
    /// A25: the work has punch photos at the start / at the end.
    var hasInPhoto = false
    var hasOutPhoto = false
    var minutes: Int { status == "declined" ? 0 : max(end - start, 0) }
    /// "Title @ spot"
    var label: String { spot.isEmpty ? title : title + " @ " + spot }
}

struct RCover: Identifiable, Hashable {
    let id: String
    let memberID: String
    let userID: String
    let name: String
    let toUser: String
    let toName: String
    let day: String
    let toDay: String
    let status: String
    let reason: String
    let notes: String
    var lastDay: String { toDay.isEmpty ? day : toDay }
    func covers(_ k: String) -> Bool { k >= day && k <= lastDay }
}

struct RPerson: Identifiable, Hashable {
    let id: String
    let userID: String
    let name: String
    let role: String
    /// Visiting (hourly) staff — suggested after regular people, always marked.
    var visiting = false
}

/// A roster spot nobody is covering: the person is on leave, said no, or has not punched in.
struct RVacant: Identifiable, Hashable {
    var id: String { slot.id }
    let slot: RSlot
    let why: String
    let suggest: [RPerson]
}

struct RLeave: Hashable {
    let id: String
    let memberID: String
    let from: String
    let to: String
    let status: String
}

enum RAct: Hashable {
    case slot(String)
    case cover(String)
    case handover(member: String, day: String, toDay: String)
    case close(String)
    case goto(member: String, day: String)
}

struct RNote: Identifiable, Hashable {
    let id: String
    let icon: String
    let text: String
    /// 0 accent · 1 orange · 2 red
    let tint: Int
    let act: RAct
}

struct RosterBoard {
    var companies: [(id: String, name: String)] = []
    var companyID = ""
    var companyName = ""
    var isStaff = false
    var photoRule = false
    var dutyStart = 570
    var dutyEnd = 1110
    var weeklyOff: [Int] = [1]
    var people: [RPerson] = []
    var myMember = ""
    var me = ""
    var slots: [RSlot] = []
    var covers: [RCover] = []
    var closed: Set<String> = []
    /// Approved company holidays from Attendance: day key → name.
    var holidays: [String: String] = [:]
    var leaves: [RLeave] = []
    var punches: [String: String] = [:]
    var vacant: [RVacant] = []
    var byKey: [String: [RSlot]] = [:]
    var attention: [RNote] = []
    var suggestions: [RNote] = []

    func slots(_ member: String, _ day: String) -> [RSlot] { byKey[member + "|" + day] ?? [] }
    func minutes(_ member: String, _ day: String) -> Int { slots(member, day).reduce(0) { $0 + $1.minutes } }
    func person(_ id: String) -> RPerson? { people.first { $0.id == id } }
    func leave(_ member: String, _ day: String) -> RLeave? { leaves.first { $0.memberID == member && day >= $0.from && day <= $0.to } }
    func cover(_ member: String, _ day: String) -> RCover? { covers.first { $0.memberID == member && $0.covers(day) && $0.status != "declined" } }
    func isOff(_ d: Date) -> Bool { weeklyOff.contains(Calendar.current.component(.weekday, from: d)) || holidays[Att.key(d)] != nil }
    func holiday(_ day: String) -> String? { holidays[day] }
    /// "Diwali" — shown next to a day that is a company holiday.
    func dayNote(_ d: Date) -> String { holidays[Att.key(d)].map { "🎌 " + $0 } ?? "" }

    /// Half-hours between the first start and the last end of the day with nothing entered.
    func gaps(_ member: String, _ day: String) -> Int {
        let live = slots(member, day).filter { $0.status != "declined" }
        guard let a = live.map(\.start).min(), let b = live.map(\.end).max(), b > a else { return 0 }
        var n = 0
        for t in stride(from: a / 30 * 30, to: b, by: 30) where !live.contains(where: { $0.start < t + 30 && t < $0.end }) { n += 1 }
        return n
    }
    func overlaps(_ member: String, _ day: String) -> Bool {
        let live = slots(member, day).filter { $0.status != "declined" }.sorted { $0.start < $1.start }
        guard live.count > 1 else { return false }
        for i in 1..<live.count where live[i].start < live[i - 1].end { return true }
        return false
    }
    /// The hours shown for a day: the company's duty hours, widened to fit the work entered.
    func window(_ member: String, _ day: String) -> (Int, Int) {
        let live = slots(member, day)
        let a = min(dutyStart, live.map(\.start).min() ?? dutyStart)
        let b = max(max(dutyEnd, dutyStart + 60), live.map(\.end).max() ?? dutyEnd)
        return (max(0, a / 30 * 30), min(1440, (b + 29) / 30 * 30))
    }
    /// 0 nothing to say · 1 complete · 2 gaps / waiting · 3 not set · 4 leave · 5 closed
    func state(_ member: String, _ date: Date) -> (Int, String) {
        let day = Att.key(date)
        let list = slots(member, day)
        if closed.contains(day) && !list.isEmpty { return (5, "Closed") }
        if let l = leave(member, day) { return (4, l.status == "approved" ? "On leave" : "Leave applied") }
        if list.isEmpty, let h = holidays[day] { return (0, "Holiday · \(h)") }
        if list.isEmpty { return isOff(date) ? (0, "Off") : (3, "Not set") }
        if let h = holidays[day], list.contains(where: { $0.status != "declined" && $0.tag != "Holiday duty" }) { return (2, "Holiday · \(h)") }
        let waiting = list.filter { $0.status == "waiting" }.count
        if waiting > 0 { return (2, "\(waiting) waiting") }
        if list.contains(where: { $0.status == "declined" }) { return (2, "Declined") }
        let g = gaps(member, day)
        if g > 0 { return (2, "\(g) empty half-hour\(g == 1 ? "" : "s")") }
        if list.allSatisfy({ $0.status == "done" }) { return (1, "All done") }
        return (1, "Set")
    }
}

enum RosterCal {
    static func week(_ d: Date) -> [Date] {
        var cal = Calendar.current
        cal.firstWeekday = 2
        let start = cal.dateInterval(of: .weekOfYear, for: d)?.start ?? d
        return (0..<7).compactMap { cal.date(byAdding: .day, value: $0, to: start) }
    }
    static func add(_ d: Date, _ c: Calendar.Component, _ n: Int) -> Date { Calendar.current.date(byAdding: c, value: n, to: d) ?? d }
    static func short(_ key: String) -> String { Att.date(key).formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated)) }
    static var nowMinutes: Int {
        let c = Calendar.current.dateComponents([.hour, .minute], from: .now)
        return (c.hour ?? 0) * 60 + (c.minute ?? 0)
    }
}

struct RosterDraft: Identifiable {
    var id = UUID().uuidString
    var existingID = ""
    var members: Set<String> = []
    var day = Date.now
    var start = 570
    var end = 600
    var title = ""
    var tag = "Work"
    var notes = ""
    var link = ""
    var linkTitle = ""
    var spot = ""
    var repeatMode = 0
}

enum RosterSheet: Identifiable {
    case edit(RosterDraft)
    case slot(String)
    case cover(String)
    case newCover(member: String, day: String, toDay: String)
    case close(String)
    case template
    case suggest

    var id: String {
        switch self {
        case .edit(let d): return "edit" + d.id
        case .slot(let s): return "slot" + s
        case .cover(let s): return "cover" + s
        case .newCover(let m, let d, _): return "newcover" + m + d
        case .close(let d): return "close" + d
        case .template: return "template"
        case .suggest: return "suggest"
        }
    }
}

// MARK: - Reading the records once

@MainActor enum RosterRead {
    static func board(engine: SyncEngine, companyID: String, date: Date) -> RosterBoard {
        var b = RosterBoard()
        let me = engine.me
        b.me = me
        guard let ctx = engine.context else { return b }
        let heads = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { ($0.kind == "company" || $0.kind == "member") && !$0.deleted }))) ?? []
        let members = heads.filter { $0.kind == "member" }
        let mine = Set(members.filter { $0.member.userID == me && $0.member.accepted != false }.map(\.companyID))
        let comps = heads.filter { $0.kind == "company" }.map { ($0, $0.company) }
            .filter { $0.1.isStaff(me) || mine.contains($0.0.id) }.sorted { $0.1.name < $1.1.name }
        b.companies = comps.map { ($0.0.id, $0.1.name) }
        guard let c = comps.first(where: { $0.0.id == companyID }) ?? comps.first else { return b }
        let cid = c.0.id
        b.companyID = cid; b.companyName = c.1.name; b.isStaff = c.1.isStaff(me); b.photoRule = c.1.needsRosterPhotos
        b.dutyStart = c.1.dutyStart / 30 * 30; b.dutyEnd = (c.1.dutyEnd + 29) / 30 * 30; b.weeklyOff = c.1.weeklyOff
        var people: [RPerson] = []
        for m in members where m.companyID == cid {
            let d = m.member
            guard d.active, d.accepted != false else { continue }
            if d.userID == me { b.myMember = m.id }
            guard b.isStaff || d.userID == me else { continue }
            people.append(RPerson(id: m.id, userID: d.userID, name: d.name.isEmpty ? engine.name(of: d.userID) : d.name, role: d.designation, visiting: d.isVisiting))
        }
        b.people = people.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }

        for r in engine.attAll("roster", company: cid) where !r.deleted {
            let d = r.roster
            switch d.type {
            case "close": b.closed.insert(r.day)
            case "cover":
                b.covers.append(RCover(id: r.id, memberID: r.memberID, userID: d.userID, name: d.name, toUser: d.toUser, toName: d.toName,
                                       day: r.day, toDay: d.toDay, status: r.status, reason: d.reason, notes: d.notes))
            default:
                let s = RSlot(id: r.id, memberID: r.memberID, userID: d.userID, name: d.name, day: r.day, start: d.start, end: d.end,
                              title: d.title, tag: d.tag, notes: d.notes, status: r.status, by: r.by, byName: d.byName, reason: d.reason,
                              doneBy: d.doneBy, link: d.link, linkTitle: d.linkTitle, spot: d.spot ?? "",
                              hasInPhoto: !(d.photosIn ?? []).isEmpty, hasOutPhoto: !(d.photosOut ?? []).isEmpty)
                guard b.isStaff || d.userID == me else { continue }
                b.slots.append(s)
            }
        }
        b.slots.sort { $0.day == $1.day ? $0.start < $1.start : $0.day < $1.day }
        b.byKey = Dictionary(grouping: b.slots, by: { $0.memberID + "|" + $0.day })
        // Company holidays (approved in Attendance) show on the roster and warn about work given on them.
        for h in engine.attAll("holiday", company: cid) where !h.deleted && h.status == "approved" { b.holidays[h.day] = h.holiday.name }
        for r in engine.attAll("leave", company: cid) where !r.deleted && r.status != "rejected" {
            let l = r.leave
            b.leaves.append(RLeave(id: r.id, memberID: r.memberID, from: Att.key(l.from), to: Att.key(l.to), status: r.status))
        }
        let key = Att.key(date)
        let punches = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "entry" && $0.companyID == cid && $0.day == key && !$0.deleted }))) ?? []
        for p in punches {
            let e = p.entry
            guard let i = e.inAt else { continue }
            var t = "Punched in " + i.formatted(date: .omitted, time: .shortened)
            if let o = e.outAt { t += " · out " + o.formatted(date: .omitted, time: .shortened) }
            b.punches[p.memberID] = t
        }
        if b.isStaff { b.vacant = vacant(b, day: key) }
        b.suggestions = suggestions(b, date: date)
        b.attention = attention(b)
        return b
    }

    static func attention(_ b: RosterBoard) -> [RNote] {
        var out: [RNote] = []
        let today = Att.key(.now)
        let weekAgo = Att.key(RosterCal.add(.now, .day, -7))
        let now = RosterCal.nowMinutes
        for s in b.slots where s.userID == b.me && s.status == "waiting" && s.day >= today {
            out.append(RNote(id: "w" + s.id, icon: "hand.raised.fill", text: "Accept or decline: \(s.title) — \(RosterCal.short(s.day)), \(Roster.span(s.start, s.end))", tint: 0, act: .slot(s.id)))
        }
        // Work that falls on a company holiday (holiday added later, or given by mistake): move, keep as holiday duty or cancel.
        for s in b.slots where s.day >= today && s.status != "declined" && s.status != "done" && s.tag != "Holiday duty" && s.tag != "Break" {
            guard let h = b.holidays[s.day], b.isStaff || s.userID == b.me else { continue }
            let who = s.userID == b.me ? "You have" : "\(s.name) has"
            out.append(RNote(id: "h" + s.id, icon: "flag.fill", text: "\(who) “\(s.title)” on \(RosterCal.short(s.day)) — company holiday (\(h)). Move it, keep it as holiday duty or cancel it.",
                             tint: 2, act: .slot(s.id)))
        }
        for c in b.covers where c.toUser == b.me && c.status == "waiting" {
            out.append(RNote(id: "c" + c.id, icon: "person.2.fill", text: "\(c.name) asks you to take charge — \(RosterCal.short(c.day))", tint: 0, act: .cover(c.id)))
        }
        var late = 0
        for s in b.slots where s.userID == b.me && s.status == "accepted" && s.day >= weekAgo && !b.closed.contains(s.day) {
            guard s.day < today || (s.day == today && s.end <= now), late < 4 else { continue }
            late += 1
            out.append(RNote(id: "d" + s.id, icon: "checkmark.circle", text: "Mark done: \(s.title) — \(RosterCal.short(s.day))", tint: 1, act: .slot(s.id)))
        }
        for l in b.leaves where l.to >= today && (b.isStaff || l.memberID == b.myMember) {
            let has = b.slots.contains { $0.memberID == l.memberID && $0.day >= l.from && $0.day <= l.to && $0.status != "declined" }
            let covered = b.covers.contains { $0.memberID == l.memberID && $0.status != "declined" && $0.day <= l.to && $0.lastDay >= l.from }
            guard has, !covered else { continue }
            let who = l.memberID == b.myMember ? "You are" : "\(b.person(l.memberID)?.name ?? "Someone") is"
            out.append(RNote(id: "l" + l.id, icon: "person.badge.clock", text: "\(who) on leave \(RosterCal.short(l.from)) with work on the roster — choose who takes charge", tint: 2,
                             act: .handover(member: l.memberID, day: l.from, toDay: l.to)))
        }
        guard b.isStaff else { return out }
        for c in b.covers where c.status == "declined" && c.lastDay >= today {
            out.append(RNote(id: "x" + c.id, icon: "exclamationmark.triangle.fill", text: "\(c.toName) cannot take charge for \(c.name) — assign someone", tint: 2, act: .cover(c.id)))
        }
        for s in b.slots where s.status == "declined" && s.day >= today {
            out.append(RNote(id: "n" + s.id, icon: "xmark.circle.fill", text: "\(s.name) declined “\(s.title)” (\(RosterCal.short(s.day))) — give it to someone else", tint: 2, act: .slot(s.id)))
        }
        let open = Set(b.slots.filter { $0.day < today && $0.day >= weekAgo }.map(\.day)).subtracting(b.closed).sorted()
        for d in open {
            let left = b.slots.filter { $0.day == d && $0.status == "accepted" }.count
            out.append(RNote(id: "o" + d, icon: "lock.open.fill", text: "Close the roster for \(RosterCal.short(d))\(left > 0 ? " — \(left) not marked done" : "")", tint: 1, act: .close(d)))
        }
        return out
    }

    /// Plain rules, worked out on the phone: clashes, long days, unset days, uneven load, hours nobody covers.
    static func suggestions(_ b: RosterBoard, date: Date) -> [RNote] {
        guard b.isStaff, !b.people.isEmpty else { return [] }
        var out: [RNote] = []
        let week = RosterCal.week(date)
        let today = Att.key(.now)
        var totals: [(RPerson, Int)] = []
        let weekHasWork = week.contains { d in b.people.contains { !b.slots($0.id, Att.key(d)).isEmpty } }
        for p in b.people {
            var total = 0
            var unset: [String] = []
            for d in week {
                let k = Att.key(d)
                let m = b.minutes(p.id, k)
                total += m
                if b.overlaps(p.id, k) {
                    out.append(RNote(id: "ov" + p.id + k, icon: "exclamationmark.2", text: "\(p.name) has two things at the same time on \(RosterCal.short(k))", tint: 2, act: .goto(member: p.id, day: k)))
                }
                if m > 600 {
                    out.append(RNote(id: "lg" + p.id + k, icon: "clock.badge.exclamationmark", text: "\(p.name) has \(Roster.hours(m)) on \(RosterCal.short(k)) — more than 10 hours", tint: 1, act: .goto(member: p.id, day: k)))
                }
                let g = b.gaps(p.id, k)
                if g > 0, k >= today {
                    out.append(RNote(id: "gp" + p.id + k, icon: "square.dashed", text: "\(p.name) has \(g) empty half-hour\(g == 1 ? "" : "s") on \(RosterCal.short(k))", tint: 1, act: .goto(member: p.id, day: k)))
                }
                if m == 0, k >= today, !b.isOff(d), b.leave(p.id, k) == nil { unset.append(k) }
            }
            totals.append((p, total))
            if total > 2880 {
                out.append(RNote(id: "wk" + p.id, icon: "flame.fill", text: "\(p.name) has \(Roster.hours(total)) this week — more than 48 hours", tint: 2, act: .goto(member: p.id, day: Att.key(week[0]))))
            }
            if weekHasWork, let first = unset.first {
                let days = unset.map { Att.date($0).formatted(.dateTime.weekday(.abbreviated)) }.joined(separator: ", ")
                out.append(RNote(id: "un" + p.id, icon: "calendar.badge.plus", text: "Roster not set for \(p.name): \(days)", tint: 1, act: .goto(member: p.id, day: first)))
            }
        }
        if let hi = totals.max(by: { $0.1 < $1.1 }), let lo = totals.min(by: { $0.1 < $1.1 }), hi.1 - lo.1 >= 720, hi.0.id != lo.0.id {
            out.append(RNote(id: "bal", icon: "scalemass.fill", text: "Uneven week: \(hi.0.name) has \(Roster.hours(hi.1)), \(lo.0.name) has \(Roster.hours(lo.1)) — move some work across",
                             tint: 0, act: .goto(member: hi.0.id, day: Att.key(week[0]))))
        }
        let k = Att.key(date)
        // A25: with the photo rule on, managers see works of this day missing a start or end photo.
        if b.photoRule && b.isStaff {
            let started = Att.key(.now) >= k
            let miss = b.slots.filter { $0.day == k && $0.status != "declined" && $0.tag != "Break" && started
                && ((!$0.hasInPhoto && ($0.day < Att.key(.now) || $0.start <= Calendar.current.component(.hour, from: .now) * 60 + Calendar.current.component(.minute, from: .now)))
                    || ($0.status == "done" && !$0.hasOutPhoto)) }
            if !miss.isEmpty {
                let names = Array(Set(miss.map(\.name))).sorted().prefix(3).joined(separator: ", ")
                out.append(RNote(id: "ph" + k, icon: "camera.badge.ellipsis", text: "\(miss.count) work\(miss.count == 1 ? "" : "s") on \(RosterCal.short(k)) without the start or end photo (\(names))",
                                 tint: 1, act: .goto(member: miss.first?.memberID ?? "", day: k)))
            }
        }
        if b.people.count > 1, b.people.contains(where: { !b.slots($0.id, k).isEmpty }) {
            var empty: [Int] = []
            for t in stride(from: b.dutyStart, to: b.dutyEnd, by: 30) {
                let someone = b.people.contains { p in b.slots(p.id, k).contains { $0.status != "declined" && $0.tag != "Break" && $0.start < t + 30 && t < $0.end } }
                if !someone { empty.append(t) }
            }
            if let a = empty.first, let z = empty.last {
                out.append(RNote(id: "cv" + k, icon: "person.fill.questionmark", text: "Nobody is on work for \(empty.count) half-hour\(empty.count == 1 ? "" : "s") on \(RosterCal.short(k)) (between \(Roster.time(a)) and \(Roster.time(z + 30)))",
                                 tint: 1, act: .goto(member: "", day: k)))
            }
        }
        return out
    }

    /// The person with the least work on those days who is free and not on leave.
    /// Spots without their person: on leave (no accepted handover), said no, or — today — not punched in 30 min after the start.
    static func vacant(_ b: RosterBoard, day: String) -> [RVacant] {
        let today = Att.key(.now)
        let cal = Calendar.current
        let nowMin = cal.component(.hour, from: .now) * 60 + cal.component(.minute, from: .now)
        let anyPunch = !b.punches.isEmpty
        var out: [RVacant] = []
        for s in b.slots where s.day == day && s.tag != "Break" {
            var why = ""
            let onLeave = b.leaves.contains { $0.memberID == s.memberID && $0.status == "approved" && $0.from <= day && $0.to >= day }
            let covered = b.covers.contains { $0.memberID == s.memberID && $0.covers(day) && $0.status == "accepted" }
            if s.status == "declined" { why = "Said no" + (s.reason.isEmpty ? "" : " — " + s.reason) }
            else if onLeave && !covered { why = "On leave" }
            else if day == today && anyPunch && b.punches[s.memberID] == nil && nowMin > s.start + 30 && nowMin < s.end { why = "Not punched in" }
            guard !why.isEmpty else { continue }
            out.append(RVacant(slot: s, why: why, suggest: free(b, for: s)))
        }
        return out
    }

    /// Free for a spot: not the same person, not on leave, nothing overlapping that day. Punched-in and regular people first, then least work this week.
    static func free(_ b: RosterBoard, for s: RSlot) -> [RPerson] {
        let week = RosterCal.week(Att.date(s.day)).map { Att.key($0) }
        let ranked: [(RPerson, Int)] = b.people.compactMap { p in
            guard p.id != s.memberID, !p.userID.isEmpty else { return nil }
            if b.leaves.contains(where: { $0.memberID == p.id && $0.from <= s.day && $0.to >= s.day && $0.status == "approved" }) { return nil }
            if b.slots(p.id, s.day).contains(where: { $0.status != "declined" && $0.start < s.end && s.start < $0.end }) { return nil }
            let load = b.slots.filter { $0.memberID == p.id && week.contains($0.day) }.reduce(0) { $0 + $1.minutes }
            return (p, load)
        }
        return ranked.sorted { a, c in
            if a.0.visiting != c.0.visiting { return !a.0.visiting }
            let pa = b.punches[a.0.id] != nil, pc = b.punches[c.0.id] != nil
            if pa != pc { return pa }
            return a.1 < c.1
        }.prefix(4).map(\.0)
    }

    /// Another roster entry of the same person that overlaps these hours on that day.
    static func clash(_ b: RosterBoard, member: String, day: String, start: Int, end: Int, except: String) -> RSlot? {
        b.slots(member, day).first { $0.id != except && $0.status != "declined" && $0.tag != "Break" && $0.start < end && start < $0.end }
    }

    static func suggestCover(_ b: RosterBoard, for member: String, from: String, to: String) -> RPerson? {
        var best: (RPerson, Int)?
        for p in b.people where p.id != member && !p.userID.isEmpty {
            if b.leaves.contains(where: { $0.memberID == p.id && $0.from <= to && $0.to >= from }) { continue }
            let load = b.slots.filter { $0.memberID == p.id && $0.day >= from && $0.day <= to }.reduce(0) { $0 + $1.minutes }
            if best == nil || load < best!.1 { best = (p, load) }
        }
        return best?.0
    }

    static func handoverText(_ b: RosterBoard, member: String, from: String, to: String) -> String {
        let list = b.slots.filter { $0.memberID == member && $0.day >= from && $0.day <= to && $0.status != "declined" && $0.tag != "Break" }
        return list.prefix(40).map { "\(RosterCal.short($0.day)) · \(Roster.span($0.start, $0.end)) · \($0.title)" }.joined(separator: "\n")
    }
}

// MARK: - Home

struct RosterHomeView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    /// Only the newest record, to notice changes cheaply; the records themselves are read once in `rebuild`.
    @Query private var latest: [AttRecord]
    @AppStorage("activeCompanyID") private var companyID = ""
    @AppStorage("roster.mode") private var mode = "day"
    @State private var date = Calendar.current.startOfDay(for: .now)
    @State private var person = ""
    @State private var board = RosterBoard()
    @State private var loaded = false
    @State private var sheet: RosterSheet?
    @State private var copyAsk = false

    init() {
        var d = FetchDescriptor<AttRecord>(sortBy: [SortDescriptor(\.updatedAt, order: .reverse)])
        d.fetchLimit = 1
        _latest = Query(d)
    }

    private var stamp: Int {
        var h = Hasher()
        h.combine(latest.first?.id); h.combine(latest.first?.updatedAt); h.combine(companyID); h.combine(date); h.combine(engine.lastSync)
        return h.finalize()
    }
    private func rebuild() {
        board = RosterRead.board(engine: engine, companyID: companyID, date: date)
        loaded = true
    }
    /// The person whose roster is shown ("" = everyone, owner and admins only).
    private var sel: String { board.isStaff ? person : board.myMember }
    private var dayKey: String { Att.key(date) }
    private func tint(_ t: Int) -> Color { t == 2 ? .red : (t == 1 ? .orange : look.accent) }
    private func stateColor(_ s: Int) -> Color {
        switch s {
        case 1: return .green
        case 2: return .orange
        case 3: return .red
        case 4: return .purple
        case 5: return .gray
        default: return .secondary
        }
    }

    var body: some View {
        NavigationStack {
            Group {
                if !loaded { ProgressView() } else if board.companyID.isEmpty { empty } else { content }
            }
            .lookScreen()
            .navigationTitle("Roster")
            .toolbar { bar }
            .sheet(item: $sheet) { s in sheetView(s) }
            .confirmationDialog("Copy last week's roster into this week?", isPresented: $copyAsk, titleVisibility: .visible) {
                Button("Copy last week") { copyLastWeek() }
            } message: { Text("Work already entered this week is kept. People are asked to accept the copied work.") }
        }
        .task(id: stamp) { rebuild() }
    }

    @ToolbarContentBuilder private var bar: some ToolbarContent {
        if board.companies.count > 1 {
            ToolbarItem(placement: .topBarLeading) {
                Menu {
                    ForEach(board.companies, id: \.id) { c in Button(c.name) { companyID = c.id; person = "" } }
                } label: { Label(board.companyName, systemImage: "building.2.fill").labelStyle(.titleAndIcon).font(.subheadline.weight(.semibold)) }
            }
        }
        if !board.companyID.isEmpty {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button("Use a ready-made day", systemImage: "square.grid.2x2") { sheet = .template }
                    Button("Copy last week", systemImage: "doc.on.doc") { copyAsk = true }
                    Button("Hand over charge", systemImage: "person.2") { sheet = .newCover(member: sel.isEmpty ? board.myMember : sel, day: dayKey, toDay: dayKey) }
                    if board.isStaff {
                        Button("Close this day", systemImage: "lock") { sheet = .close(dayKey) }
                        Button("Smart suggestions (\(board.suggestions.count))", systemImage: "lightbulb") { sheet = .suggest }
                    }
                } label: { Image(systemName: "ellipsis.circle") }.accessibilityLabel("More roster actions")
            }
            ToolbarItem(placement: .topBarTrailing) {
                Button { sheet = .edit(newDraft(at: nil)) } label: { Image(systemName: "plus") }.accessibilityLabel("Add work")
            }
        }
    }

    private func newDraft(at t: Int?) -> RosterDraft {
        var d = RosterDraft()
        d.day = date
        let who = sel.isEmpty ? board.myMember : sel
        if !who.isEmpty { d.members = [who] }
        let s = t ?? (board.slots(who, dayKey).map(\.end).max() ?? board.dutyStart)
        d.start = min(s, 1410); d.end = min(d.start + 30, 1440)
        return d
    }

    @ViewBuilder private func sheetView(_ s: RosterSheet) -> some View {
        switch s {
        case .edit(let d): RosterEditView(board: board, draft: d)
        case .slot(let id): RosterSlotView(board: board, slotID: id) { d in sheet = .edit(d) }
        case .cover(let id): RosterCoverView(board: board, coverID: id, member: "", day: "", toDay: "")
        case .newCover(let m, let d, let t): RosterCoverView(board: board, coverID: "", member: m, day: d, toDay: t)
        case .close(let d): RosterCloseView(board: board, day: d)
        case .template: RosterTemplateView(board: board, date: date, member: sel.isEmpty ? board.myMember : sel)
        case .suggest: RosterSuggestView(notes: board.suggestions) { n in sheet = nil; perform(n.act) }
        }
    }

    private func perform(_ a: RAct) {
        switch a {
        case .slot(let id): sheet = .slot(id)
        case .cover(let id): sheet = .cover(id)
        case .handover(let m, let d, let t): sheet = .newCover(member: m, day: d, toDay: t)
        case .close(let d): sheet = .close(d)
        case .goto(let m, let d):
            if board.isStaff { person = m }
            date = Att.date(d); mode = "day"
        }
    }

    private var empty: some View {
        ScrollView {
            VStack(spacing: 16) {
                EmptyStateView(icon: "calendar.day.timeline.left", title: "Roster",
                               message: "Plan every half-hour of the day for yourself or your team: daily, weekly, monthly and yearly. People accept the work, mark it done, and the admin closes the day.")
                Button("Just for me — my own roster", systemImage: "person.crop.circle.badge.clock") { selfStart() }.buttonStyle(.glassProminent)
                Text("For a team, create the company and add people in Attendance first. The same company and people appear here.")
                    .font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center).padding(.horizontal)
            }
            .padding()
        }
    }

    private func selfStart() {
        let id = engine.attCreateCompany(name: "My work")
        companyID = id
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(500))
            guard let company = engine.attRecord(id) else { return }
            var m = AttMemberData()
            m.userID = engine.me
            let parts = engine.myName.split(separator: " ", maxSplits: 1).map(String.init)
            m.first = parts.first ?? "Me"; m.last = parts.count > 1 ? parts[1] : ""
            m.accepted = true
            engine.attSaveMember(company: company, existing: nil, m)
            Haptics.big()
            try? await Task.sleep(for: .milliseconds(400))
            rebuild()
        }
    }

    // MARK: Content

    private var content: some View {
        List {
            Section { tiles }.listRowBackground(Color.clear).listRowInsets(EdgeInsets(top: 4, leading: 4, bottom: 4, trailing: 4))
            Section { controls }
            if !board.attention.isEmpty || !board.suggestions.isEmpty { attentionSection }
            if board.isStaff && !board.vacant.isEmpty { vacantSection }
            switch mode {
            case "week": weekSection
            case "month": monthSection
            case "year": yearSection
            default: daySections
            }
            Section {
                ShareMenu(title: "Roster — \(board.companyName)", text: { weekText() }, html: { weekHTML() }, label: "Share this week / PDF",
                          module: "Roster", icon: "calendar.day.timeline.left", colors: [0x0F9B8E, 0x3A7BD5], charts: { weekCharts() })
            }
        }
        .refreshable { await engine.sync(); rebuild() }
    }

    private func tile(_ value: String, _ label: String, _ color: Color) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.title2.bold()).foregroundStyle(color)
            Text(label).font(.caption2).foregroundStyle(.secondary).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity).padding(.vertical, 10).lookCard(cornerRadius: 14, padding: 4)
    }

    private var tiles: some View {
        let who = sel.isEmpty ? board.people.map(\.id) : [sel]
        let mins = who.reduce(0) { $0 + board.minutes($1, dayKey) }
        let today = Att.key(.now)
        let scope = board.slots.filter { sel.isEmpty || $0.memberID == sel }
        let waiting = scope.filter { $0.status == "waiting" && $0.day >= today }.count
        let open = scope.filter { $0.status == "accepted" && $0.day <= today && !board.closed.contains($0.day) }.count
        return HStack(spacing: 8) {
            tile(Roster.hours(mins), date.formatted(.dateTime.day().month(.abbreviated)), look.accent)
            tile("\(waiting)", "Waiting to accept", waiting > 0 ? .orange : .secondary)
            tile("\(open)", "Not marked done", open > 0 ? .red : .secondary)
        }
    }

    private var title: String {
        switch mode {
        case "week":
            let w = RosterCal.week(date)
            return w[0].formatted(.dateTime.day().month(.abbreviated)) + " – " + w[6].formatted(.dateTime.day().month(.abbreviated))
        case "month": return date.formatted(.dateTime.month(.wide).year())
        case "year": return date.formatted(.dateTime.year())
        default: return date.formatted(.dateTime.weekday(.wide).day().month(.abbreviated)) + (board.dayNote(date).isEmpty ? "" : " · " + board.dayNote(date))
        }
    }
    private func step(_ n: Int) {
        switch mode {
        case "week": date = RosterCal.add(date, .day, 7 * n)
        case "month": date = RosterCal.add(date, .month, n)
        case "year": date = RosterCal.add(date, .year, n)
        default: date = RosterCal.add(date, .day, n)
        }
    }

    @ViewBuilder private var controls: some View {
        Picker("View", selection: $mode) {
            Text("Day").tag("day"); Text("Week").tag("week"); Text("Month").tag("month"); Text("Year").tag("year")
        }
        .pickerStyle(.segmented)
        HStack {
            Button { step(-1) } label: { Image(systemName: "chevron.left") }.buttonStyle(.borderless)
            Spacer()
            Button { date = Calendar.current.startOfDay(for: .now) } label: { Text(title).font(.subheadline.weight(.semibold)) }.buttonStyle(.borderless)
            Spacer()
            Button { step(1) } label: { Image(systemName: "chevron.right") }.buttonStyle(.borderless)
        }
        if board.isStaff {
            Picker("Person", selection: $person) {
                Text("Everyone").tag("")
                ForEach(board.people) { p in Text(p.name).tag(p.id) }
            }
        }
    }

    private func noteRow(_ n: RNote) -> some View {
        Button { perform(n.act) } label: {
            HStack(spacing: 10) {
                Image(systemName: n.icon).foregroundStyle(tint(n.tint)).frame(width: 24)
                Text(n.text).font(.subheadline).foregroundStyle(.primary).multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").font(.caption).foregroundStyle(.tertiary)
            }
        }
    }

    private var attentionSection: some View {
        Section("Needs attention") {
            ForEach(board.attention.prefix(8)) { n in noteRow(n) }
            ForEach(board.suggestions.prefix(board.attention.count >= 6 ? 1 : 3)) { n in noteRow(n) }
            if board.suggestions.count > 3 {
                Button("All smart suggestions (\(board.suggestions.count))", systemImage: "lightbulb") { sheet = .suggest }
            }
        }
    }

    // MARK: Day

    /// Vacant spots with the people free for them, and Allot.
    private var vacantSection: some View {
        Section {
            ForEach(board.vacant) { v in
                VStack(alignment: .leading, spacing: 6) {
                    Text("\(Roster.span(v.slot.start, v.slot.end)) · \(v.slot.label)").font(.subheadline.weight(.semibold))
                    Text("\(v.slot.name) — \(v.why)").font(.caption).foregroundStyle(.red)
                    if v.suggest.isEmpty { Text("Nobody is free in these hours.").font(.caption).foregroundStyle(.secondary) }
                    ForEach(v.suggest) { p in
                        HStack {
                            Text(p.name + (p.visiting ? " · Visiting" : "") + (board.punches[p.id] != nil ? " · in" : "")).font(.caption)
                            Spacer()
                            Button("Allot") { allot(v.slot, to: p) }.buttonStyle(.borderedProminent).controlSize(.mini)
                        }
                    }
                }
            }
        } header: { Text("Vacant spots (\(board.vacant.count))") } footer: {
            Text("Free people: present and not rostered in those hours, regular staff first, least work this week. The person is asked to accept.")
        }
    }

    /// Moves the spot to someone free; they are asked to accept, and the change is logged.
    private func allot(_ s: RSlot, to p: RPerson) {
        guard let comp = engine.attRecord(board.companyID), let old = engine.attRecord(s.id) else { return }
        var d = old.roster
        d.userID = p.userID; d.name = p.name
        d.accept = p.userID == board.me ? 1 : 0; d.done = false; d.reason = ""
        d.notes = (d.notes.isEmpty ? "" : d.notes + "\n") + "Allotted in place of \(s.name)"
        engine.rosterSave(company: comp, memberID: p.id, day: s.day, d, loud: true)
        engine.rosterSave(company: comp, memberID: old.memberID, day: old.day, existing: old, old.roster, deleted: true)
        Haptics.big()
        rebuild()
    }

    @ViewBuilder private var daySections: some View {
        if sel.isEmpty { everyoneDay } else { personDay(sel) }
    }

    private var everyoneDay: some View {
        Section("Everyone · \(date.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated)))") {
            ForEach(board.people) { p in
                Button { person = p.id } label: { personLine(p) }
            }
            if board.people.isEmpty { Text("Add people to the company in Attendance.").foregroundStyle(.secondary) }
        }
    }

    private func personLine(_ p: RPerson) -> some View {
        let list = board.slots(p.id, dayKey).filter { $0.status != "declined" }
        let st = board.state(p.id, date)
        let span = list.isEmpty ? "" : Roster.span(list.map(\.start).min() ?? 0, list.map(\.end).max() ?? 0) + " · " + Roster.hours(board.minutes(p.id, dayKey))
        return HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(p.name).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                Text(span.isEmpty ? (p.role.isEmpty ? "No work entered" : p.role) : span).font(.caption).foregroundStyle(.secondary)
                if let t = board.punches[p.id] { Text(t).font(.caption2).foregroundStyle(.green) }
            }
            Spacer()
            Text(st.1).font(.caption.weight(.semibold)).foregroundStyle(stateColor(st.0))
        }
    }

    @ViewBuilder private func personDay(_ member: String) -> some View {
        let list = board.slots(member, dayKey)
        let w = board.window(member, dayKey)
        let name = board.person(member)?.name ?? "Roster"
        Section {
            if let t = board.punches[member] {
                Label(t, systemImage: "person.badge.clock.fill").font(.caption).foregroundStyle(.green)
            } else if !list.isEmpty, dayKey == Att.key(.now), board.punches.isEmpty == false {
                Label("Not punched in yet", systemImage: "person.badge.clock").font(.caption).foregroundStyle(.orange)
            }
            if let l = board.leave(member, dayKey) {
                Label(l.status == "approved" ? "On leave this day" : "Leave applied for this day", systemImage: "leaf.fill").font(.caption).foregroundStyle(.purple)
            }
            if let c = board.cover(member, dayKey) {
                Button { sheet = .cover(c.id) } label: {
                    Label(c.status == "accepted" ? "\(c.toName) is in charge" : "Asked \(c.toName) to take charge — waiting", systemImage: "person.2.fill").font(.caption)
                }
            }
            ForEach(board.covers.filter { $0.toUser == board.person(member)?.userID && $0.covers(dayKey) && $0.status == "accepted" && !$0.toUser.isEmpty }) { c in
                Button { sheet = .cover(c.id) } label: { Label("In charge for \(c.name) today", systemImage: "person.2.fill").font(.caption) }
            }
            ForEach(Array(stride(from: w.0, to: w.1, by: 30)), id: \.self) { t in halfRow(member, list, t) }
        } header: {
            Text("\(name) · \(Roster.hours(board.minutes(member, dayKey)))")
        } footer: {
            dayFooter(member)
        }
        Section {
            Button("Add work", systemImage: "plus.circle.fill") { sheet = .edit(newDraft(at: nil)) }
            if list.contains(where: { $0.status == "accepted" }) {
                Button("Mark everything done", systemImage: "checkmark.circle.fill") { markAll(member) }
            }
            if board.isStaff { Button(board.closed.contains(dayKey) ? "Day is closed" : "Close this day", systemImage: "lock.fill") { sheet = .close(dayKey) } }
        }
    }

    private func dayFooter(_ member: String) -> some View {
        let g = board.gaps(member, dayKey)
        let closed = board.closed.contains(dayKey)
        let text = closed ? "This day is closed by the admin." : (g > 0 ? "\(g) half-hour\(g == 1 ? "" : "s") inside the day still not set. Tap an empty row to fill it." : "Tap an empty half-hour to add work. Tap work to accept it or mark it done.")
        return Text(text)
    }

    private func slotColor(_ s: RSlot) -> Color {
        switch s.status {
        case "done": return .green
        case "waiting": return .orange
        case "declined": return .red
        default: return s.tag == "Break" ? .gray : look.accent
        }
    }
    private func slotIcon(_ s: RSlot) -> String {
        switch s.status {
        case "done": return "checkmark.circle.fill"
        case "waiting": return "hourglass"
        case "declined": return "xmark.circle.fill"
        default: return "circle"
        }
    }

    @ViewBuilder private func halfRow(_ member: String, _ list: [RSlot], _ t: Int) -> some View {
        // 12 Dec 2026: work can start and end at any minute; it fills every half-hour row it touches.
        let hit = list.first { $0.status != "declined" && $0.start < t + 30 && t < $0.end } ?? list.first { $0.start < t + 30 && t < $0.end }
        if let s = hit {
            Button { sheet = .slot(s.id) } label: {
                HStack(spacing: 10) {
                    Text(Roster.time(t)).font(.caption.monospacedDigit()).foregroundStyle(.secondary).frame(width: 66, alignment: .leading)
                    RoundedRectangle(cornerRadius: 2).fill(slotColor(s)).frame(width: 4, height: 30)
                    if t == s.start / 30 * 30 {
                        VStack(alignment: .leading, spacing: 1) {
                            Text(s.title.isEmpty ? s.tag : s.label).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                            Text("\(s.tag) · \(Roster.time(s.start)) – \(s.end >= 1440 ? String(localized: "Midnight") : Roster.time(s.end))").font(.caption2).foregroundStyle(.secondary)
                        }
                    } else {
                        Text(s.title.isEmpty ? s.tag : s.label).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 0)
                    if t == s.start / 30 * 30 { Image(systemName: slotIcon(s)).foregroundStyle(slotColor(s)) }
                }
            }
        } else {
            Button { sheet = .edit(newDraft(at: t)) } label: {
                HStack(spacing: 10) {
                    Text(Roster.time(t)).font(.caption.monospacedDigit()).foregroundStyle(.secondary).frame(width: 66, alignment: .leading)
                    RoundedRectangle(cornerRadius: 2).fill(Color.secondary.opacity(0.2)).frame(width: 4, height: 30)
                    Text("Not set").font(.caption).foregroundStyle(.tertiary)
                    Spacer(minLength: 0)
                    Image(systemName: "plus.circle").foregroundStyle(look.accent)
                }
            }
            .disabled(board.closed.contains(dayKey))
        }
    }

    private func markAll(_ member: String) {
        guard let comp = engine.attRecord(board.companyID) else { return }
        var items: [AttItem] = []
        for s in board.slots(member, dayKey) where s.status == "accepted" {
            guard let r = engine.attRecord(s.id) else { continue }
            var d = r.roster
            d.done = true; d.doneAt = .now; d.doneBy = engine.myName; d.batch = ""
            // One line in the chat for the first; the rest travel quietly in the same message.
            d.quiet = !items.isEmpty
            items.append(engine.rosterItem(company: comp.id, memberID: r.memberID, day: r.day, existing: r, d))
        }
        engine.rosterSend(items, company: comp.company, people: [board.person(member)?.userID ?? ""])
        Haptics.success()
    }

    // MARK: Week

    @ViewBuilder private var weekSection: some View {
        let week = RosterCal.week(date)
        if sel.isEmpty {
            Section("Everyone · hours per day") {
                HStack(spacing: 0) {
                    Text("").frame(maxWidth: .infinity, alignment: .leading)
                    ForEach(week, id: \.self) { d in Text(d.formatted(.dateTime.weekday(.narrow))).font(.caption2.weight(.semibold)).frame(width: 30) }
                }
                ForEach(board.people) { p in
                    Button { person = p.id } label: { weekLine(p, week) }
                }
            }
        } else {
            Section {
                ForEach(week, id: \.self) { d in
                    Button { date = d; mode = "day" } label: { weekDayRow(sel, d) }
                }
            } header: {
                Text("\(board.person(sel)?.name ?? "") · \(Roster.hours(week.reduce(0) { $0 + board.minutes(sel, Att.key($1)) })) this week")
            } footer: {
                Text("Every working day should be set. Tap a day to fill its half-hours, or use “Copy last week”.")
            }
            Section {
                Button("Set work for the whole week", systemImage: "calendar.badge.plus") {
                    var d = newDraft(at: board.dutyStart); d.day = week[0]; d.repeatMode = 1; d.end = min(d.start + 60, 1440)
                    sheet = .edit(d)
                }
                Button("Copy last week", systemImage: "doc.on.doc") { copyAsk = true }
            }
        }
    }

    private func weekLine(_ p: RPerson, _ week: [Date]) -> some View {
        HStack(spacing: 0) {
            Text(p.name).font(.subheadline).foregroundStyle(.primary).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
            ForEach(week, id: \.self) { d in
                let m = board.minutes(p.id, Att.key(d))
                let st = board.state(p.id, d)
                Text(m == 0 ? (st.0 == 4 ? "L" : "–") : String(format: "%g", Double(m) / 60)).font(.caption2.monospacedDigit())
                    .foregroundStyle(stateColor(st.0)).frame(width: 30)
            }
        }
    }

    private func weekDayRow(_ member: String, _ d: Date) -> some View {
        let k = Att.key(d)
        let st = board.state(member, d)
        let list = board.slots(member, k).filter { $0.status != "declined" }
        let span = list.isEmpty ? "No work entered" : Roster.span(list.map(\.start).min() ?? 0, list.map(\.end).max() ?? 0)
        return HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(d.formatted(.dateTime.weekday(.wide).day().month(.abbreviated))).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                if !board.dayNote(d).isEmpty { Text(board.dayNote(d)).font(.caption.weight(.semibold)).foregroundStyle(.blue) }
                Text(span).font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 2) {
                Text(Roster.hours(board.minutes(member, k))).font(.subheadline.monospacedDigit()).foregroundStyle(.primary)
                Text(st.1).font(.caption2.weight(.semibold)).foregroundStyle(stateColor(st.0))
            }
        }
    }

    // MARK: Month and year

    private func dayMinutes(_ k: String) -> Int {
        sel.isEmpty ? board.people.reduce(0) { $0 + board.minutes($1.id, k) } : board.minutes(sel, k)
    }
    private func dayState(_ d: Date) -> Int {
        if !sel.isEmpty { return board.state(sel, d).0 }
        let k = Att.key(d)
        if board.closed.contains(k) { return 5 }
        let states = board.people.map { board.state($0.id, d).0 }
        if states.contains(3) && states.contains(where: { $0 == 1 || $0 == 2 }) { return 2 }
        return states.max() ?? 0
    }

    private var monthSection: some View {
        let days = Att.monthDays(date)
        var cal = Calendar.current
        cal.firstWeekday = 2
        let lead = days.first.map { (cal.component(.weekday, from: $0) + 5) % 7 } ?? 0
        let cols = Array(repeating: GridItem(.flexible(), spacing: 4), count: 7)
        let total = days.reduce(0) { $0 + dayMinutes(Att.key($1)) }
        return Section {
            LazyVGrid(columns: cols, spacing: 4) {
                ForEach(["M", "T", "W", "T", "F", "S", "S"].indices, id: \.self) { i in
                    Text(["M", "T", "W", "T", "F", "S", "S"][i]).font(.caption2.weight(.semibold)).foregroundStyle(.secondary)
                }
                ForEach(0..<lead, id: \.self) { _ in Color.clear.frame(height: 40) }
                ForEach(days, id: \.self) { d in monthCell(d) }
            }
            .padding(.vertical, 4)
        } header: {
            Text("\(sel.isEmpty ? "Everyone" : (board.person(sel)?.name ?? "")) · \(Roster.hours(total)) this month")
        } footer: {
            Text("Green: set · Orange: gaps or waiting · Red: not set · Purple: leave · Grey: closed. Tap a day to open it.")
        }
    }

    private func monthCell(_ d: Date) -> some View {
        let k = Att.key(d)
        let m = dayMinutes(k)
        let st = dayState(d)
        let isToday = k == Att.key(.now)
        return Button { date = d; mode = "day" } label: {
            VStack(spacing: 1) {
                Text("\(Calendar.current.component(.day, from: d))").font(.caption.weight(isToday ? .bold : .regular)).foregroundStyle(.primary)
                Text(m == 0 ? " " : String(format: "%g", Double(m) / 60)).font(.system(size: 9).monospacedDigit()).foregroundStyle(.secondary)
                Circle().fill(st == 0 ? Color.clear : stateColor(st)).frame(width: 5, height: 5)
            }
            .frame(maxWidth: .infinity, minHeight: 40)
            .background(RoundedRectangle(cornerRadius: 8).fill(isToday ? look.accent.opacity(0.15) : Color.clear))
        }
        .buttonStyle(.borderless)
    }

    private var yearSection: some View {
        let cal = Calendar.current
        let year = cal.component(.year, from: date)
        let scope = board.slots.filter { (sel.isEmpty || $0.memberID == sel) && $0.day.hasPrefix("\(year)-") }
        let byMonth = Dictionary(grouping: scope, by: { String($0.day.prefix(7)) })
        return Section {
            ForEach(1...12, id: \.self) { m in
                let key = String(format: "%04d-%02d", year, m)
                let list = byMonth[key] ?? []
                let mins = list.reduce(0) { $0 + $1.minutes }
                let done = list.filter { $0.status == "done" }.count
                let closed = board.closed.filter { $0.hasPrefix(key) }.count
                Button {
                    if let d = cal.date(from: DateComponents(year: year, month: m, day: 1)) { date = d; mode = "month" }
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(cal.monthSymbols[m - 1]).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                            Text(list.isEmpty ? "Nothing entered" : "\(done) of \(list.count) done · \(closed) day\(closed == 1 ? "" : "s") closed").font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text(Roster.hours(mins)).font(.subheadline.monospacedDigit()).foregroundStyle(list.isEmpty ? .secondary : .primary)
                    }
                }
            }
        } header: {
            Text("\(sel.isEmpty ? "Everyone" : (board.person(sel)?.name ?? "")) · \(Roster.hours(scope.reduce(0) { $0 + $1.minutes })) in \(String(year))")
        }
    }

    // MARK: Copy last week, sharing

    private func copyLastWeek() {
        guard let comp = engine.attRecord(board.companyID) else { return }
        let week = RosterCal.week(date)
        let who = sel.isEmpty ? board.people : board.people.filter { $0.id == sel }
        var items: [AttItem] = []
        var users: Set<String> = []
        for p in who {
            for d in week {
                let k = Att.key(d)
                let old = board.slots(p.id, Att.key(RosterCal.add(d, .day, -7))).filter { $0.status != "declined" }
                let now = board.slots(p.id, k)
                for s in old where !now.contains(where: { $0.start == s.start && $0.end == s.end }) {
                    var x = AttRosterData()
                    x.userID = p.userID; x.name = p.name; x.start = s.start; x.end = s.end; x.title = s.title; x.tag = s.tag; x.notes = s.notes
                    x.accept = (p.userID.isEmpty || p.userID == engine.me) ? 1 : 0
                    x.quiet = !items.isEmpty
                    if items.isEmpty { x.batch = "copied last week's roster into the week of \(week[0].formatted(.dateTime.day().month(.abbreviated)))" }
                    items.append(engine.rosterItem(company: comp.id, memberID: p.id, day: k, x))
                    users.insert(p.userID)
                }
            }
        }
        for i in stride(from: 0, to: items.count, by: 120) {
            engine.rosterSend(Array(items[i..<min(i + 120, items.count)]), company: comp.company, people: Array(users), loud: i == 0, preview: "🗓 Roster for the week")
        }
        Haptics.success()
    }

    private func weekRows() -> [(String, [String], Int)] {
        let week = RosterCal.week(date)
        let who = sel.isEmpty ? board.people : board.people.filter { $0.id == sel }
        return who.map { p in
            let cells = week.map { d -> String in
                let list = board.slots(p.id, Att.key(d)).filter { $0.status != "declined" }
                return list.map { "\(Roster.span($0.start, $0.end)) \($0.title)\($0.status == "done" ? " ✔" : "")" }.joined(separator: "; ")
            }
            return (p.name, cells, week.reduce(0) { $0 + board.minutes(p.id, Att.key($1)) })
        }
    }
    private func weekText() -> String {
        let week = RosterCal.week(date)
        var out = "Roster — \(board.companyName)\n\(title)\n"
        for row in weekRows() {
            out += "\n\(row.0) — \(Roster.hours(row.2))\n"
            for (i, c) in row.1.enumerated() where !c.isEmpty { out += "  \(week[i].formatted(.dateTime.weekday(.abbreviated).day()))\(board.holiday(Att.key(week[i])).map { " (holiday: \($0))" } ?? ""): \(c)\n" }
        }
        return out
    }
    private func weekHTML() -> String {
        let week = RosterCal.week(date)
        var h = "<h2>\(board.companyName)</h2><p>Week of \(week[0].formatted(.dateTime.day().month(.wide).year()))</p><table border='1' cellspacing='0' cellpadding='4' style='border-collapse:collapse;font-size:10px;width:100%'><tr><th>Person</th>"
        for d in week { h += "<th>\(d.formatted(.dateTime.weekday(.abbreviated).day()))\(board.holiday(Att.key(d)).map { "<br><span style='color:#007AFF'>🎌 \($0)</span>" } ?? "")</th>" }
        h += "<th>Hours</th></tr>"
        for row in weekRows() {
            h += "<tr><td><b>\(row.0)</b></td>"
            for c in row.1 { h += "<td>\(c.replacingOccurrences(of: "; ", with: "<br>"))</td>" }
            h += "<td>\(Roster.hours(row.2))</td></tr>"
        }
        return h + "</table>" + photosHTML(week)
    }

    /// A25 (13 Dec 2026): the punch photos of this week's works — start and end, with the time and place — after the
    /// table. Uses the copies already on this phone (or the small preview inside the record); nothing is downloaded here.
    private func photosHTML(_ week: [Date]) -> String {
        let keys = Set(week.map { Att.key($0) })
        let who = sel.isEmpty ? Set(board.people.map(\.id)) : [sel]
        let recs = engine.attAll("roster", company: board.companyID)
            .filter { !$0.deleted && keys.contains($0.day) && who.contains($0.memberID) && $0.status != "declined" }
            .sorted { ($0.day, $0.roster.start) < ($1.day, $1.roster.start) }
        func img(_ r: AttachmentRef) -> String? {
            let ui = Attachments.cachedImage(r) ?? r.thumb.flatMap { UIImage(data: $0) }
            guard let ui else { return nil }
            let w: CGFloat = 220, sc = w / max(ui.size.width, 1)
            let small = UIGraphicsImageRenderer(size: CGSize(width: w, height: ui.size.height * sc)).image { _ in ui.draw(in: CGRect(x: 0, y: 0, width: w, height: ui.size.height * sc)) }
            guard let d = small.jpegData(compressionQuality: 0.6) else { return nil }
            return "<img src='data:image/jpeg;base64,\(d.base64EncodedString())' style='width:110px;border-radius:6px;margin:2px'>"
        }
        var rows = "", missing = 0
        for r in recs {
            let d = r.roster
            let ins = (d.photosIn ?? []).compactMap(img), outs = (d.photosOut ?? []).compactMap(img)
            if (d.photosIn ?? []).isEmpty && (d.photosOut ?? []).isEmpty { if board.photoRule && Att.key(.now) >= r.day { missing += 1 }; continue }
            let name = board.people.first { $0.id == r.memberID }?.name ?? ""
            func place(_ lat: Double?, _ lon: Double?) -> String { lat.flatMap { a in lon.map { String(format: "%.4f, %.4f", a, $0) } } ?? "" }
            rows += "<tr><td><b>\(name)</b><br>\(RosterCal.short(r.day)) · \(Roster.span(d.start, d.end))<br>\(d.title)</td>"
            rows += "<td>\(d.inAt.map { $0.formatted(date: .omitted, time: .shortened) } ?? "—")<br><small>\(place(d.inLat, d.inLon))</small><br>\(ins.joined())\(ins.isEmpty && !(d.photosIn ?? []).isEmpty ? "<small>(photo not on this phone)</small>" : "")</td>"
            rows += "<td>\(d.outAt.map { $0.formatted(date: .omitted, time: .shortened) } ?? "—")<br><small>\(place(d.outLat, d.outLon))</small><br>\(outs.joined())\(outs.isEmpty && !(d.photosOut ?? []).isEmpty ? "<small>(photo not on this phone)</small>" : "")</td></tr>"
        }
        guard !rows.isEmpty || missing > 0 else { return "" }
        var h = "<h3 style='page-break-before:always'>Punch photos</h3>"
        if missing > 0 { h += "<p style='color:#C62828'>\(missing) work\(missing == 1 ? "" : "s") this week without a photo (company rule).</p>" }
        if !rows.isEmpty { h += "<table border='1' cellspacing='0' cellpadding='4' style='border-collapse:collapse;font-size:10px;width:100%'><tr><th>Work</th><th>Start</th><th>End</th></tr>\(rows)</table>" }
        return h
    }
    private func weekCharts() -> [PDFChart] {
        let rows = weekRows().filter { $0.2 > 0 }
        guard rows.count > 1 else { return [] }
        return [PDFChart(kind: .bar, title: "Hours this week", labels: rows.map(\.0), values: rows.map { Double($0.2) / 60 }, unit: "h")]
    }
}

// MARK: - Smart suggestions

struct RosterSuggestView: View {
    let notes: [RNote]
    let open: (RNote) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                if notes.isEmpty {
                    ContentUnavailableView("Nothing to fix", systemImage: "checkmark.seal", description: Text("No clashes, long days, unset days or uncovered hours this week."))
                }
                ForEach(notes) { n in
                    Button { open(n) } label: {
                        HStack(spacing: 10) {
                            Image(systemName: n.icon).foregroundStyle(n.tint == 2 ? Color.red : (n.tint == 1 ? Color.orange : Color.accentColor)).frame(width: 24)
                            Text(n.text).font(.subheadline).foregroundStyle(.primary).multilineTextAlignment(.leading)
                        }
                    }
                }
                Section { Text("Suggestions come from simple rules on your phone: clashes, days over 10 hours, weeks over 48 hours, days not set, empty half-hours, uneven load and hours with nobody on work.").font(.footnote).foregroundStyle(.secondary) }
            }
            .lookScreen()
            .navigationTitle("Smart suggestions")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
        }
    }
}

// MARK: - Add or change work

struct RosterEditView: View {
    let board: RosterBoard
    @State var draft: RosterDraft
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<TaskItem> { !$0.deleted }) private var tasks: [TaskItem]
    @State private var confirmHoliday = false
    /// The chosen single day is a company holiday (repeats already skip holidays).
    private var holidayName: String? { (isEdit || draft.repeatMode == 0) ? board.holiday(Att.key(draft.day)) : nil }

    private static let repeats = ["Only this day", "Every working day this week", "Every working day this month", "Every working day for 3 months", "Every working day until the end of the year"]
    /// Minutes after midnight ↔ a time of day.
    private func minutes(_ m: Binding<Int>, max top: Int) -> Binding<Date> {
        Binding(get: { Calendar.current.startOfDay(for: .now).addingTimeInterval(Double(min(m.wrappedValue, top)) * 60) },
                set: { d in let c = Calendar.current.dateComponents([.hour, .minute], from: d); m.wrappedValue = min(top, (c.hour ?? 0) * 60 + (c.minute ?? 0)) })
    }
    private var isEdit: Bool { !draft.existingID.isEmpty }

    private func days() -> [Date] {
        let cal = Calendar.current
        let start = cal.startOfDay(for: draft.day)
        var end = start
        switch isEdit ? 0 : draft.repeatMode {
        case 1: end = RosterCal.week(start).last ?? start
        case 2: end = Att.monthDays(start).last ?? start
        case 3: end = RosterCal.add(start, .month, 3)
        case 4: end = cal.date(from: DateComponents(year: cal.component(.year, from: start), month: 12, day: 31)) ?? start
        default: return [start]
        }
        var out: [Date] = []
        var d = start
        while d <= end && out.count < 370 {
            if !board.isOff(d) { out.append(d) }
            d = RosterCal.add(d, .day, 1)
        }
        return out
    }
    private var clash: Int {
        let k = Att.key(draft.day)
        return draft.members.filter { m in
            board.slots(m, k).contains { $0.id != draft.existingID && $0.status != "declined" && $0.tag != "Break" && $0.start < draft.end && draft.start < $0.end }
        }.count
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Work") {
                    TextField("What has to be done", text: $draft.title)
                    TextField("Spot / place (desk, counter, site…)", text: $draft.spot)
                    Picker("Kind", selection: $draft.tag) { ForEach(Roster.tags, id: \.self) { Text($0).tag($0) } }
                    TextField("Notes (optional)", text: $draft.notes, axis: .vertical).lineLimit(1...4)
                }
                Section {
                    DatePicker("Day", selection: $draft.day, displayedComponents: .date)
                    // 12 Dec 2026 (his ask): any hour and minute, not only half-hours.
                    DatePicker("From", selection: minutes($draft.start, max: 1439), displayedComponents: .hourAndMinute)
                    if draft.end < 1440 { DatePicker("To", selection: minutes($draft.end, max: 1439), displayedComponents: .hourAndMinute) }
                    Toggle("Until midnight", isOn: Binding(get: { draft.end >= 1440 }, set: { draft.end = $0 ? 1440 : min(draft.start + 60, 1439) }))
                    if !isEdit {
                        Picker("Repeat", selection: $draft.repeatMode) { ForEach(Self.repeats.indices, id: \.self) { Text(Self.repeats[$0]).tag($0) } }
                    }
                } header: { Text("When") } footer: {
                    Text(clash > 0 ? "⚠️ Clashes with other work at this time for \(clash) \(clash == 1 ? "person" : "people")." : "\(Roster.hours(max(draft.end - draft.start, 0))) per day × \(days().count) day\(days().count == 1 ? "" : "s").")
                }
                if board.isStaff && !isEdit {
                    Section {
                        ForEach(board.people) { p in
                            Button {
                                if draft.members.contains(p.id) { draft.members.remove(p.id) } else { draft.members.insert(p.id) }
                            } label: {
                                HStack {
                                    Text(p.name).foregroundStyle(.primary)
                                    Spacer()
                                    Image(systemName: draft.members.contains(p.id) ? "checkmark.circle.fill" : "circle")
                                }
                            }
                        }
                    } header: { Text("For whom") } footer: { Text("Each person is asked to accept the work. Work you give yourself starts at once.") }
                }
                Section {
                    Menu {
                        Button("None") { draft.link = ""; draft.linkTitle = "" }
                        ForEach(tasks.filter { $0.status != .done }.prefix(30)) { t in
                            Button(t.title) { draft.link = "task:" + t.id; draft.linkTitle = t.title; if draft.title.isEmpty { draft.title = t.title } }
                        }
                    } label: { Label(draft.linkTitle.isEmpty ? "Link to a task" : "Task: \(draft.linkTitle)", systemImage: "link") }
                } footer: { Text("Linking a task shows the task on this roster entry.") }
            }
            .onChange(of: draft.start) { _, v in if draft.end <= v { draft.end = min(v + 30, 1440) } }
            .onChange(of: draft.end) { _, v in if v <= draft.start { draft.end = min(draft.start + 30, 1440) } }
            .navigationTitle(isEdit ? "Change work" : "Add work")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .topBarTrailing) {
                    // No double booking: one person can't be in two places in the same hours (breaks excepted).
                    Button("Save") {
                        if holidayName != nil && draft.tag != "Holiday duty" { confirmHoliday = true } else { save() }
                    }.disabled(draft.title.trimmingCharacters(in: .whitespaces).isEmpty || draft.members.isEmpty || draft.end <= draft.start || (clash > 0 && draft.tag != "Break"))
                }
            }
            .confirmationDialog("\(holidayName ?? "This day") is a company holiday", isPresented: $confirmHoliday, titleVisibility: .visible) {
                Button("Assign as holiday duty") { draft.tag = "Holiday duty"; save() }
                Button("Assign anyway") { save() }
                Button("Cancel", role: .cancel) {}
            } message: { Text("Holiday duty is counted separately (for comp-off or extra pay).") }
        }
    }

    private func save() {
        guard let comp = engine.attRecord(board.companyID) else { return }
        let existing = isEdit ? engine.attRecord(draft.existingID) : nil
        let list = days()
        let chosen = board.people.filter { draft.members.contains($0.id) }
        let total = chosen.count * list.count
        var items: [AttItem] = []
        var users: Set<String> = []
        for p in chosen {
            for d in list {
                var x = existing?.roster ?? AttRosterData()
                x.type = "work"; x.userID = p.userID; x.name = p.name
                x.start = draft.start; x.end = draft.end; x.title = draft.title.trimmingCharacters(in: .whitespaces)
                x.tag = draft.tag; x.notes = draft.notes; x.link = draft.link; x.linkTitle = draft.linkTitle
                x.spot = draft.spot.trimmingCharacters(in: .whitespaces).isEmpty ? nil : draft.spot.trimmingCharacters(in: .whitespaces)
                x.accept = (p.userID.isEmpty || p.userID == engine.me) ? 1 : 0
                x.done = false; x.doneAt = nil; x.doneBy = ""; x.reason = ""
                x.quiet = !items.isEmpty; x.batch = ""
                if items.isEmpty && total > 1 {
                    x.batch = "rostered “\(x.title)” (\(Roster.span(x.start, x.end))) for \(chosen.count == 1 ? p.name : "\(chosen.count) people") on \(list.count) day\(list.count == 1 ? "" : "s")"
                }
                items.append(engine.rosterItem(company: comp.id, memberID: p.id, day: Att.key(d), existing: existing, x))
                users.insert(p.userID)
            }
        }
        for i in stride(from: 0, to: items.count, by: 120) {
            engine.rosterSend(Array(items[i..<min(i + 120, items.count)]), company: comp.company, people: Array(users), loud: i == 0,
                              preview: "🗓 \(draft.title) — \(Roster.span(draft.start, draft.end))")
        }
        Haptics.big()
        dismiss()
    }
}

// MARK: - One piece of work

struct RosterSlotView: View {
    let board: RosterBoard
    let slotID: String
    let edit: (RosterDraft) -> Void
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var reason = ""
    @State private var declining = false
    @State private var confirmDelete = false
    // Punch in / out on this work with photos (asked 10 Dec 2026).
    @State private var shots: [UIImage] = []
    @State private var punchBusy = false
    @State private var punchNote = ""
    @State private var punchLoc: CLLocation?
    @State private var preview: URL?

    private var slot: RSlot? { board.slots.first { $0.id == slotID } }

    private func update(_ change: (inout AttRosterData) -> Void, memberID: String? = nil, loud: Bool = false) {
        guard let comp = engine.attRecord(board.companyID), let r = engine.attRecord(slotID) else { return }
        var d = r.roster
        d.quiet = false; d.batch = ""
        change(&d)
        engine.rosterSave(company: comp, memberID: memberID ?? r.memberID, day: r.day, existing: r, d, loud: loud)
        Haptics.success()
        dismiss()
    }

    var body: some View {
        NavigationStack {
            List {
                if let s = slot { details(s); punchDetails(); actions(s) } else { Text("This work was removed.").foregroundStyle(.secondary) }
            }
            .lookScreen()
            .quickLookPreview($preview)
            .navigationTitle("Roster work")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
            .confirmationDialog("Remove this work from the roster?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Remove", role: .destructive) { remove() }
            }
        }
    }

    private func remove() {
        guard let comp = engine.attRecord(board.companyID), let r = engine.attRecord(slotID) else { return }
        var d = r.roster
        d.quiet = false
        engine.rosterSave(company: comp, memberID: r.memberID, day: r.day, existing: r, d, deleted: true)
        dismiss()
    }

    // MARK: Punch in / punch out with photos

    /// What was recorded: time, place and the photos, for everyone who can see this work.
    @ViewBuilder private func punchDetails() -> some View {
        if let d = engine.attRecord(slotID)?.roster, d.inAt != nil || d.outAt != nil {
            Section("Punch in and out") {
                if let t = d.inAt { punchRow("Punched in", t, d.inLat, d.inLon, d.photosIn ?? []) }
                if let t = d.outAt { punchRow("Punched out", t, d.outLat, d.outLon, d.photosOut ?? []) }
            }
        }
    }

    @ViewBuilder private func punchRow(_ title: LocalizedStringKey, _ at: Date, _ lat: Double?, _ lon: Double?, _ photos: [AttachmentRef]) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack { Text(title).font(.subheadline.bold()); Spacer(); Text(at.formatted(date: .omitted, time: .shortened)).foregroundStyle(.secondary) }
            if let lat, let lon { Text(String(format: "%.5f, %.5f", lat, lon)).font(.caption2).foregroundStyle(.secondary) }
            if !photos.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(photos) { ref in
                            AttachmentView(ref: ref) { preview = $0 }
                                .frame(width: 96, height: 128).clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                    }
                }
            }
        }
    }

    /// The person's own punch: photos are taken with the camera now (never from the gallery), stamped with the place,
    /// date and time; several are allowed. Punch out also marks the work done.
    @ViewBuilder private func punchSection(_ s: RSlot) -> some View {
        let d = engine.attRecord(slotID)?.roster ?? AttRosterData()
        let kind = d.inAt == nil ? "in" : (d.outAt == nil ? "out" : "")
        if !kind.isEmpty {
            Section {
                if !shots.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(Array(shots.enumerated()), id: \.offset) { i, img in
                                Image(uiImage: img).resizable().scaledToFill().frame(width: 84, height: 112)
                                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                    .overlay(alignment: .topTrailing) {
                                        Button { if i < shots.count { shots.remove(at: i) } } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(.white, .black.opacity(0.6)) }
                                            .buttonStyle(.plain).padding(4)
                                    }
                            }
                        }
                    }
                }
                Button(LocalizedStringKey(shots.isEmpty ? (kind == "in" ? "Punch in: take a photo" : "Punch out: take a photo") : "Take another photo"), systemImage: "camera.fill") {
                    takeShot(kind, title: s.title)
                }
                .disabled(punchBusy || shots.count >= 6)
                if !shots.isEmpty {
                    Button { finishPunch(kind) } label: {
                        Label(LocalizedStringKey(punchBusy ? "Please wait…" : (kind == "in" ? "Punch in now" : "Punch out now")), systemImage: "checkmark.circle.fill").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.glassProminent).disabled(punchBusy)
                }
                if !punchNote.isEmpty { Text(LocalizedStringKey(punchNote)).font(.caption).foregroundStyle(.orange) }
            } header: { Text(LocalizedStringKey(kind == "in" ? "Punch in" : "Punch out")) } footer: {
                Text((engine.attRecord(board.companyID)?.company.needsRosterPhotos == true ? "Company rule: a photo is needed at the start and the end of each work. " : "")
                     + "Photos are taken with the camera now (not from the gallery) and stamped with the place, date and time. Up to 6 photos. Punch out also marks the work done.")
            }
        }
    }

    private func takeShot(_ kind: String, title: String) {
        guard Presenter.hasCamera else { punchNote = "A camera is needed for the punch photo."; return }
        punchNote = ""
        Presenter.camera { img in
            Task { @MainActor in
                punchBusy = true
                let loc = await AttLocator.shared.current()
                if let loc { punchLoc = loc }
                let stamped = await GeoStamp.make(img, location: loc ?? punchLoc, label: (kind == "in" ? "Punch in" : "Punch out") + " · " + title)
                shots.append(stamped)
                punchBusy = false
            }
        }
    }

    private func finishPunch(_ kind: String) {
        guard !punchBusy, !shots.isEmpty, let comp = engine.attRecord(board.companyID), let r = engine.attRecord(slotID) else { return }
        punchBusy = true
        let images = shots, loc = punchLoc
        Task { @MainActor in
            var refs: [AttachmentRef] = [], uploads: [String: String] = [:]
            for img in images {
                guard let data = img.jpegData(compressionQuality: 0.6), let p = try? await Attachments.prepareImageAsync(data) else { continue }
                refs.append(p.ref); uploads[p.upload.0] = p.upload.1
            }
            guard !refs.isEmpty else { punchBusy = false; punchNote = "The photos could not be saved. Try again."; return }
            var d = r.roster
            d.quiet = false; d.batch = ""
            if kind == "in" {
                d.inAt = .now; d.photosIn = refs; d.inLat = loc?.coordinate.latitude; d.inLon = loc?.coordinate.longitude
            } else {
                d.outAt = .now; d.photosOut = refs; d.outLat = loc?.coordinate.latitude; d.outLon = loc?.coordinate.longitude
                d.done = true; d.doneAt = .now; d.doneBy = engine.myName
            }
            engine.rosterSave(company: comp, memberID: r.memberID, day: r.day, existing: r, d, uploads: uploads)
            Haptics.success()
            shots = []; punchBusy = false
            dismiss()
        }
    }

    private func statusText(_ s: RSlot) -> String {
        switch s.status {
        case "waiting": return "Waiting for \(s.name) to accept"
        case "declined": return "Declined\(s.reason.isEmpty ? "" : " — " + s.reason)"
        case "done": return "Done\(s.doneBy.isEmpty ? "" : " · marked by " + s.doneBy)"
        default: return "Accepted — not marked done yet"
        }
    }

    @ViewBuilder private func details(_ s: RSlot) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 4) {
                Text(s.label).font(.headline)
                Text("\(RosterCal.short(s.day)) · \(Roster.span(s.start, s.end)) · \(Roster.hours(max(s.end - s.start, 0)))").font(.subheadline).foregroundStyle(.secondary)
            }
            LabeledContent("For", value: s.name)
            LabeledContent("Kind", value: s.tag)
            LabeledContent("Given by", value: s.by == s.userID ? "Self" : s.byName)
            LabeledContent("Status", value: statusText(s))
            if !s.notes.isEmpty { Text(s.notes).font(.subheadline) }
            if let t = board.punches[s.memberID] { Label(t, systemImage: "person.badge.clock.fill").font(.caption).foregroundStyle(.green) }
            if s.link.hasPrefix("task:") {
                NavigationLink { TaskDetailView(taskID: String(s.link.dropFirst(5))) } label: { Label("Task: \(s.linkTitle)", systemImage: "checklist") }
            }
        }
    }

    @ViewBuilder private func actions(_ s: RSlot) -> some View {
        let mine = s.userID == board.me
        let closed = board.closed.contains(s.day)
        if closed {
            Section { Label("The day is closed.", systemImage: "lock.fill").foregroundStyle(.secondary) }
        } else {
            if mine && s.status == "waiting" {
                Section {
                    Button("Accept", systemImage: "checkmark.circle.fill") { update({ $0.accept = 1 }) }
                    Button("Decline", systemImage: "xmark.circle", role: .destructive) { declining = true }
                    if declining {
                        TextField("Reason", text: $reason)
                        Button("Send decline") { update({ $0.accept = 2; $0.reason = reason }) }.disabled(reason.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                } footer: { Text("The work starts on your roster only after you accept.") }
            }
            if mine && s.status == "accepted" { punchSection(s) }
            // A25: with the company's photo rule on, the person finishes their own work only by punching out with a photo;
            // the owner and admins can still mark it done.
            let photoRule = engine.attRecord(board.companyID)?.company.needsRosterPhotos == true
            if (board.isStaff || (mine && !photoRule)) && s.status == "accepted" {
                Section {
                    Button("Mark done", systemImage: "checkmark.circle.fill") { update({ $0.done = true; $0.doneAt = .now; $0.doneBy = engine.myName }) }
                } footer: {
                    if photoRule { Text(engine.attRecord(slotID)?.roster.outAt == nil ? "Company rule: a photo is needed at the end of each work. Marking it done here skips the punch-out photo." : "") }
                }
            }
            if (mine || board.isStaff) && s.status == "done" {
                Section { Button("Mark as not done", systemImage: "arrow.uturn.backward") { update({ $0.done = false; $0.doneAt = nil; $0.doneBy = "" }) } }
            }
            if board.isStaff && (s.status == "declined" || s.status == "waiting") {
                Section("Give it to someone else") {
                    ForEach(board.people.filter { $0.id != s.memberID }) { p in
                        Button(p.name) {
                            update({ $0.userID = p.userID; $0.name = p.name; $0.accept = (p.userID.isEmpty || p.userID == engine.me) ? 1 : 0; $0.reason = "" }, memberID: p.id, loud: true)
                        }
                    }
                }
            }
            if board.isStaff || (mine && s.by == board.me) {
                Section {
                    Button("Change", systemImage: "pencil") {
                        var d = RosterDraft()
                        d.existingID = s.id; d.members = [s.memberID]; d.day = Att.date(s.day); d.start = s.start; d.end = s.end
                        d.title = s.title; d.tag = s.tag; d.notes = s.notes; d.link = s.link; d.linkTitle = s.linkTitle; d.spot = s.spot
                        edit(d)
                    }
                    Button("Remove", systemImage: "trash", role: .destructive) { confirmDelete = true }
                }
            }
        }
    }
}

// MARK: - Handing over charge

struct RosterCoverView: View {
    let board: RosterBoard
    let coverID: String
    let member: String
    let day: String
    let toDay: String
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @State private var from = ""
    @State private var first = Date.now
    @State private var last = Date.now
    @State private var to = ""
    @State private var reason = ""
    @State private var declining = false
    @State private var ready = false

    private var cover: RCover? { board.covers.first { $0.id == coverID } }

    var body: some View {
        NavigationStack {
            Group {
                if coverID.isEmpty { newForm } else { existing }
            }
            .navigationTitle("Charge handover")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarLeading) { Button("Close") { dismiss() } } }
        }
        .onAppear {
            guard !ready else { return }
            ready = true
            from = member.isEmpty ? board.myMember : member
            first = day.isEmpty ? .now : Att.date(day)
            last = toDay.isEmpty ? first : Att.date(toDay)
            if board.isStaff, let s = RosterRead.suggestCover(board, for: from, from: Att.key(first), to: Att.key(last)) { to = s.id }
        }
    }

    /// People to choose from: the company's people for owner and admins; my iTeam contacts for everyone else.
    private var choices: [(id: String, user: String, name: String)] {
        if board.isStaff { return board.people.filter { $0.id != from && !$0.userID.isEmpty }.map { ($0.id, $0.userID, $0.name) } }
        return contacts.filter { $0.userID != board.me }.map { ("u:" + $0.userID, $0.userID, $0.name) }
    }

    private var newForm: some View {
        let suggested = board.isStaff ? RosterRead.suggestCover(board, for: from, from: Att.key(first), to: Att.key(last)) : nil
        let text = RosterRead.handoverText(board, member: from, from: Att.key(first), to: Att.key(last))
        return Form {
            Section("Who is away") {
                if board.isStaff {
                    Picker("Person", selection: $from) { ForEach(board.people) { Text($0.name).tag($0.id) } }
                } else {
                    Text(board.person(board.myMember)?.name ?? engine.myName)
                }
                DatePicker("From", selection: $first, displayedComponents: .date)
                DatePicker("To", selection: $last, in: first..., displayedComponents: .date)
            }
            Section {
                Picker("Takes charge", selection: $to) {
                    Text("Choose").tag("")
                    ForEach(choices, id: \.id) { c in Text(c.name).tag(c.id) }
                }
            } footer: {
                Text(suggested.map { "Suggested: \($0.name) — free on these days with the least work." } ?? "They are asked to accept. If they cannot, an admin assigns someone so the work goes on.")
            }
            Section("Work handed over") {
                Text(text.isEmpty ? "No work on the roster for these days." : text).font(.footnote)
            }
            Section {
                Button("Ask them to take charge", systemImage: "paperplane.fill") { create(text) }.disabled(to.isEmpty || from.isEmpty)
            }
        }
    }

    private func create(_ text: String) {
        guard let comp = engine.attRecord(board.companyID), let c = choices.first(where: { $0.id == to }) else { return }
        var d = AttRosterData()
        d.type = "cover"
        d.userID = board.person(from)?.userID ?? board.me
        d.name = board.person(from)?.name ?? engine.myName
        d.toUser = c.user; d.toName = c.name; d.toMember = board.isStaff ? c.id : ""
        d.toDay = Att.key(last); d.notes = text
        d.accept = c.user == board.me ? 1 : 0
        engine.rosterSave(company: comp, memberID: from, day: Att.key(first), d, loud: true)
        Haptics.big()
        dismiss()
    }

    private func update(_ change: (inout AttRosterData) -> Void, deleted: Bool = false, loud: Bool = false) {
        guard let comp = engine.attRecord(board.companyID), let r = engine.attRecord(coverID) else { return }
        var d = r.roster
        change(&d)
        engine.rosterSave(company: comp, memberID: r.memberID, day: r.day, existing: r, d, deleted: deleted, loud: loud)
        Haptics.success()
        dismiss()
    }

    @ViewBuilder private var existing: some View {
        if let c = cover {
            List {
                Section {
                    LabeledContent("Away", value: c.name)
                    LabeledContent("Days", value: c.day == c.lastDay ? RosterCal.short(c.day) : RosterCal.short(c.day) + " – " + RosterCal.short(c.lastDay))
                    LabeledContent("In charge", value: c.toName)
                    LabeledContent("Status", value: c.status == "accepted" ? "Accepted" : (c.status == "declined" ? "Declined\(c.reason.isEmpty ? "" : " — " + c.reason)" : "Waiting for \(c.toName)"))
                }
                Section("Work handed over") { Text(c.notes.isEmpty ? "No work listed." : c.notes).font(.footnote) }
                if c.toUser == board.me && c.status == "waiting" {
                    Section {
                        Button("Accept — I take charge", systemImage: "checkmark.circle.fill") { update({ $0.accept = 1 }, loud: true) }
                        Button("I cannot", systemImage: "xmark.circle", role: .destructive) { declining = true }
                        if declining {
                            TextField("Reason", text: $reason)
                            Button("Send") { update({ $0.accept = 2; $0.reason = reason }, loud: true) }.disabled(reason.trimmingCharacters(in: .whitespaces).isEmpty)
                        }
                    }
                }
                if board.isStaff && c.status != "accepted" {
                    Section("Assign someone else") {
                        ForEach(board.people.filter { $0.id != c.memberID && $0.userID != c.toUser && !$0.userID.isEmpty }) { p in
                            Button(p.name) {
                                update({ $0.toUser = p.userID; $0.toName = p.name; $0.toMember = p.id; $0.accept = p.userID == engine.me ? 1 : 0; $0.reason = "" }, loud: true)
                            }
                        }
                    }
                }
                if board.isStaff || c.userID == board.me {
                    Section { Button("Cancel this handover", systemImage: "trash", role: .destructive) { update({ _ in }, deleted: true) } }
                }
            }
            .lookScreen()
        } else {
            Text("This handover was cancelled.").foregroundStyle(.secondary)
        }
    }
}

// MARK: - Closing the day (owner and admins)

struct RosterCloseView: View {
    let board: RosterBoard
    let day: String
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss

    private var list: [RSlot] { board.slots.filter { $0.day == day && $0.status != "declined" && $0.tag != "Break" } }
    private var closed: Bool { board.closed.contains(day) }

    var body: some View {
        let open = list.filter { $0.status != "done" }
        NavigationStack {
            List {
                Section {
                    LabeledContent("Done", value: "\(list.count - open.count) of \(list.count)")
                    if closed { Label("This day is closed.", systemImage: "lock.fill").foregroundStyle(.secondary) }
                }
                ForEach(board.people.filter { p in list.contains { $0.memberID == p.id } }) { p in
                    Section {
                        ForEach(list.filter { $0.memberID == p.id }) { s in
                            HStack {
                                Image(systemName: s.status == "done" ? "checkmark.circle.fill" : (s.status == "waiting" ? "hourglass" : "circle"))
                                    .foregroundStyle(s.status == "done" ? Color.green : Color.orange)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(s.label).font(.subheadline)
                                    Text(Roster.span(s.start, s.end)).font(.caption).foregroundStyle(.secondary)
                                }
                            }
                        }
                    } header: { Text(p.name) } footer: { Text(board.punches[p.id] ?? "") }
                }
                if board.isStaff {
                    Section {
                        if !closed && !open.isEmpty {
                            Button("Mark all work done", systemImage: "checkmark.circle.fill") { markAll(open) }
                        }
                        if closed {
                            Button("Reopen the day", systemImage: "lock.open") { setClosed(false, open.count) }
                        } else {
                            Button(open.isEmpty ? "Close the day" : "Close the day with \(open.count) not done", systemImage: "lock.fill") { setClosed(true, open.count) }
                        }
                    } footer: {
                        Text("People mark their own work done. You check it here and close the day; after that the day cannot be changed unless you reopen it.")
                    }
                }
            }
            .lookScreen()
            .navigationTitle(RosterCal.short(day))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } } }
        }
    }

    private func markAll(_ open: [RSlot]) {
        guard let comp = engine.attRecord(board.companyID) else { return }
        var items: [AttItem] = []
        var users: Set<String> = []
        for s in open where s.status == "accepted" {
            guard let r = engine.attRecord(s.id) else { continue }
            var d = r.roster
            d.done = true; d.doneAt = .now; d.doneBy = engine.myName; d.quiet = !items.isEmpty; d.batch = ""
            items.append(engine.rosterItem(company: comp.id, memberID: r.memberID, day: r.day, existing: r, d))
            users.insert(s.userID)
        }
        engine.rosterSend(items, company: comp.company, people: Array(users))
        Haptics.success()
        dismiss()
    }

    private func setClosed(_ on: Bool, _ left: Int) {
        guard let comp = engine.attRecord(board.companyID) else { return }
        var d = AttRosterData()
        d.type = "close"
        d.notes = "\(list.count - left) done" + (left > 0 ? ", \(left) not done" : "")
        let id = "attros_close_\(comp.id)_\(day)"
        let old = engine.attRecord(id)
        var item = engine.rosterItem(company: comp.id, memberID: "", day: day, existing: old, d, deleted: !on)
        item.id = id
        engine.rosterSend([item], company: comp.company, people: Array(Set(list.map(\.userID))), loud: on, preview: on ? "🔒 Roster closed for \(RosterCal.short(day))" : nil)
        Haptics.big()
        dismiss()
    }
}

// MARK: - Ready-made days

struct RosterTemplateView: View {
    let board: RosterBoard
    let date: Date
    let member: String
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var pick = "office"
    @State private var members: Set<String> = []
    @State private var range = 0

    private var template: Roster.Template { Roster.templates.first { $0.id == pick } ?? Roster.templates[0] }
    private func days() -> [Date] {
        let start = Calendar.current.startOfDay(for: date)
        let end: Date = range == 1 ? (RosterCal.week(start).last ?? start) : (range == 2 ? (Att.monthDays(start).last ?? start) : start)
        var out: [Date] = []
        var d = start
        while d <= end && out.count < 40 {
            if range == 0 || !board.isOff(d) { out.append(d) }
            d = RosterCal.add(d, .day, 1)
        }
        return out
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Kind of day") {
                    Picker("Roster", selection: $pick) { ForEach(Roster.templates) { Text($0.name).tag($0.id) } }
                    Text(template.about).font(.footnote).foregroundStyle(.secondary)
                    ForEach(template.parts.indices, id: \.self) { i in
                        let p = template.parts[i]
                        LabeledContent(p.2, value: Roster.span(p.0, p.1))
                    }
                }
                Section("Days") {
                    Picker("Days", selection: $range) {
                        Text(date.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated))).tag(0)
                        Text("Rest of this week").tag(1)
                        Text("Rest of this month").tag(2)
                    }
                }
                if board.isStaff {
                    Section("For whom") {
                        ForEach(board.people) { p in
                            Button {
                                if members.contains(p.id) { members.remove(p.id) } else { members.insert(p.id) }
                            } label: {
                                HStack {
                                    Text(p.name).foregroundStyle(.primary)
                                    Spacer()
                                    Image(systemName: members.contains(p.id) ? "checkmark.circle.fill" : "circle")
                                }
                            }
                        }
                    }
                }
                Section { Text("You can change or remove any entry after it is added. Days that already have work at the same time are skipped.").font(.footnote).foregroundStyle(.secondary) }
            }
            .navigationTitle("Ready-made day")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .topBarTrailing) { Button("Add") { add() }.disabled(members.isEmpty) }
            }
            .onAppear { if members.isEmpty, !member.isEmpty { members = [member] } }
        }
    }

    private func add() {
        guard let comp = engine.attRecord(board.companyID) else { return }
        let t = template
        let list = days()
        var items: [AttItem] = []
        var users: Set<String> = []
        for p in board.people where members.contains(p.id) {
            for d in list {
                let k = Att.key(d)
                let now = board.slots(p.id, k).filter { $0.status != "declined" }
                for part in t.parts where !now.contains(where: { $0.start < part.1 && part.0 < $0.end }) {
                    var x = AttRosterData()
                    x.userID = p.userID; x.name = p.name; x.start = part.0; x.end = part.1; x.title = part.2; x.tag = part.3
                    x.accept = (p.userID.isEmpty || p.userID == engine.me) ? 1 : 0
                    x.quiet = !items.isEmpty
                    if items.isEmpty { x.batch = "set the “\(t.name)” roster for \(members.count == 1 ? p.name : "\(members.count) people") on \(list.count) day\(list.count == 1 ? "" : "s")" }
                    items.append(engine.rosterItem(company: comp.id, memberID: p.id, day: k, x))
                    users.insert(p.userID)
                }
            }
        }
        for i in stride(from: 0, to: items.count, by: 120) {
            engine.rosterSend(Array(items[i..<min(i + 120, items.count)]), company: comp.company, people: Array(users), loud: i == 0, preview: "🗓 \(t.name) roster")
        }
        Haptics.big()
        dismiss()
    }
}
