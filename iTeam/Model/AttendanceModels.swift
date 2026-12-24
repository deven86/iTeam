import Foundation
import SwiftData
import CryptoKit

/// Attendance: one stored record type for everything (company, member, entry, leave, holiday,
/// change request). The indexed fields are columns; the rest is a Codable blob, so new fields
/// can be added to the structs below (as optionals) without a database migration.
@Model final class AttRecord {
    @Attribute(.unique) var id: String
    /// "company", "member", "entry", "leave", "holiday", "change"
    var kind: String = ""
    var companyID: String = ""
    var memberID: String = ""
    /// yyyy-MM-dd — the entry's day, the holiday's date, the leave's first day.
    var day: String = ""
    /// member: role · entry: status override · leave/holiday/change: pending/approved/rejected
    var status: String = ""
    var deleted: Bool = false
    var deletedBy: String = ""
    var by: String = ""
    var createdAt: Date = Date.now
    var updatedAt: Date = Date.distantPast
    var data: Data = Data()

    init(id: String, kind: String) { self.id = id; self.kind = kind }

    private func load<T: Decodable>(_ t: T.Type) -> T? { try? JSONDecoder().decode(T.self, from: data) }
    private func store<T: Encodable>(_ v: T) { data = (try? JSONEncoder().encode(v)) ?? Data() }

    /// Decoded once per saved version: lists read these many times per redraw, and decoding on every read froze screens.
    var company: AttCompanyData {
        get { AttDecodeCache.company.value(id, data) { self.load(AttCompanyData.self) ?? AttCompanyData() } }
        set { store(newValue) }
    }
    var member: AttMemberData {
        get { AttDecodeCache.member.value(id, data) { self.load(AttMemberData.self) ?? AttMemberData() } }
        set { store(newValue) }
    }
    var entry: AttEntryData { get { AttDecodeCache.entry.value(id, data) { self.load(AttEntryData.self) ?? AttEntryData() } } set { store(newValue) } }
    var leave: AttLeaveData { get { AttDecodeCache.leave.value(id, data) { self.load(AttLeaveData.self) ?? AttLeaveData() } } set { store(newValue) } }
    var holiday: AttHolidayData { get { AttDecodeCache.holiday.value(id, data) { self.load(AttHolidayData.self) ?? AttHolidayData() } } set { store(newValue) } }
    var change: AttChangeData { get { load(AttChangeData.self) ?? AttChangeData() } set { store(newValue) } }
    /// kind "visit": going out during work hours (client, site, bank…), asked by the person, decided by the owner or an admin.
    var visit: AttVisitData { get { load(AttVisitData.self) ?? AttVisitData() } set { store(newValue) } }
    /// kind "voice": a grievance / complaint or feedback filed in a company. status: Open, Under review, Resolved, Closed.
    var voice: AttVoiceData { get { load(AttVoiceData.self) ?? AttVoiceData() } set { store(newValue) } }
}

/// Small thread-safe cache of decoded records, keyed by record id and checked against the stored bytes.
final class AttDecodeCache<T>: @unchecked Sendable {
    private var items: [String: (Data, T)] = [:]
    private var bytes = 0
    private let lock = NSLock()
    private let limit: Int
    private let maxBytes: Int
    /// Bounded by count and by the size of the stored bytes (records with photos are big), so memory stays low.
    init(limit: Int = 3000, maxBytes: Int = 24_000_000) { self.limit = limit; self.maxBytes = maxBytes }
    func value(_ id: String, _ data: Data, _ make: () -> T) -> T {
        lock.lock()
        if let hit = items[id], hit.0 == data { lock.unlock(); return hit.1 }
        lock.unlock()
        let v = make()
        lock.lock()
        // Taken out here (not just measured): if the making-room step below also dropped it, its size was subtracted twice
        // and the cache believed it held less than it did, so the memory limit stopped working.
        if let old = items.removeValue(forKey: id) { bytes -= old.0.count }
        if items.count >= limit || bytes + data.count > maxBytes {
            // Make room by dropping about half — never everything. A list slightly larger than the cache used to empty
            // it on every pass, so every redraw decoded every record again (a month of attendance for 20 people did).
            for k in Array(items.keys.prefix(max(1, items.count / 2))) {
                if let o = items.removeValue(forKey: k) { bytes -= o.0.count }
            }
        }
        items[id] = (data, v)
        bytes += data.count
        lock.unlock()
        return v
    }
}
extension AttDecodeCache where T == AttCompanyData { static let company = AttDecodeCache<AttCompanyData>(limit: 500) }
extension AttDecodeCache where T == AttMemberData { static let member = AttDecodeCache<AttMemberData>(limit: 2500, maxBytes: 40_000_000) }
// A month for a company is members × days: the old limit of 300 emptied the cache again and again.
extension AttDecodeCache where T == AttEntryData { static let entry = AttDecodeCache<AttEntryData>(limit: 8000, maxBytes: 48_000_000) }
extension AttDecodeCache where T == AttLeaveData { static let leave = AttDecodeCache<AttLeaveData>(limit: 4000) }
extension AttDecodeCache where T == AttHolidayData { static let holiday = AttDecodeCache<AttHolidayData>(limit: 1000) }
/// The extra fields of a business record (company, the Law Pro matter sheet…): read many times per redraw.
extension AttDecodeCache where T == [String: String] { static let bizExtra = AttDecodeCache<[String: String]>(limit: 8000, maxBytes: 12_000_000) }
extension AttDecodeCache where T == AttHRData { static let hr = AttDecodeCache<AttHRData>(limit: 1500) }
extension AttDecodeCache where T == AttRosterData { static let roster = AttDecodeCache<AttRosterData>(limit: 6000) }
extension AttDecodeCache where T == BuildData { static let build = AttDecodeCache<BuildData>() }
extension AttDecodeCache where T == FinData { static let fin = AttDecodeCache<FinData>() }

struct AttCompanyData: Codable, Equatable {
    var name = ""
    var ownerID = ""
    /// Group chat with the owner and admins, where all attendance travels.
    var adminConvID = ""
    var admins: [String] = []
    /// Minutes after midnight.
    var dutyStart = 570
    var dutyEnd = 1110
    var grace = 15
    /// Minutes after duty start after which a punch-in counts as half day.
    var halfDayAfter = 60
    /// Calendar weekdays (1 = Sunday … 7 = Saturday).
    var weeklyOff: [Int] = [1]
    /// Employees on iTeam punch on their own phones.
    var selfPunch = true
    var needPhoto = false
    var needGeo = false
    var needQR = false
    var kiosk = true
    var lat = 0.0
    var lon = 0.0
    var radius = 200.0
    /// Only on the owner's and admins' phones — never sent to employees.
    var qrSecret = ""
    var leaveTypes: [String] = ["Casual", "Sick", "Earned"]
    /// Refunds above this amount need the owner's approval before Accounts can confirm them (nil / 0 = no limit).
    var refundLimit: Double? = nil
    /// Default cancellation charge, % of the order value (shown as a hint; the amount can always be typed).
    var cancelPct: Double? = nil
    /// Leave must be applied at least this many days before it starts (nil / 0 = no rule). Later = unpaid.
    var leaveNoticeDays: Int? = nil
    /// Leave asked later than the notice rule: true = not allowed at all; nil/false = allowed but unpaid (15 Dec 2026).
    var leaveLateBlock: Bool? = nil
    /// Paid casual leave each person has in a calendar year, in days (nil / 0 = no limit) (24 Dec 2026).
    var casualPerYear: Int? = nil
    /// Casual leave beyond that: true = cannot be asked for at all; nil/false = allowed but unpaid.
    var casualBlock: Bool? = nil
    var currency: String? = nil
    /// Punch photos are kept this many days, then deleted from every phone (nil = 60).
    var photoDays: Int? = nil
    /// Which office QR the owner allows: "live" (30 s), "daily" (printable, all day) or nil = both.
    var qrMode: String? = nil
    /// Owner archived the company: hidden from lists, no punching; data kept and readable.
    var archived: Bool? = nil
    /// Allow punching from an Apple Watch when a selfie is required (the watch has no camera).
    var watchPunch: Bool? = nil
    /// A25 (13 Dec 2026): set only by the owner or an admin. Roster works need a photo at the start and the end
    /// (default off); visiting staff punch with a selfie (default on, as before; the owner can turn it off).
    var rosterPhotos: Bool? = nil
    /// 23 Dec 2026: punch photos go as files (set by the owner once everyone is on a version that can show them).
    var photoFiles: Bool? = nil
    var visitingSelfie: Bool? = nil
    var needsRosterPhotos: Bool { rosterPhotos == true }
    var needsVisitingSelfie: Bool { visitingSelfie != false }
    /// Selfie face check on the phone: nil = on (one clear face needed), "off" = any photo is accepted.
    var faceCheck: String? = nil
    /// Company profile: who does what (CEO, accounts officer, stockist, librarian…), on iTeam or not.
    var roles: [CompanyRole]? = nil
    /// The company's own terms for its people, and their version (a new version asks everyone to accept again).
    var terms: String? = nil
    var termsVer: Int? = nil
    /// Kiosk Pro: which modules the shared kiosk shows ("attendance", "stockreq", "stockcheck", "track").
    var kioskModules: [String]? = nil
    /// Other modules linked to this company in its profile and report (e.g. "admissions").
    var links: [String]? = nil
    /// The company's logo (small JPEG, base64), so every member's PDFs from company modules carry it.
    var logo: String? = nil
    /// A school / college / institute (19 Dec 2026): classes, fees per class, class teacher, roster (see SchoolSetup.swift).
    var school: SchoolSetupData? = nil

    var keepPhotoDays: Int { photoDays ?? 60 }
    var hasOffice: Bool { lat != 0 || lon != 0 }
    func isStaff(_ user: String) -> Bool { user == ownerID || admins.contains(user) }
    /// Employees (not admins) allowed to show the office QR — only while they are at the office.
    var qrShowers: [String]? = nil
    func canShowQR(_ user: String) -> Bool { !user.isEmpty && (qrShowers ?? []).contains(user) }
    /// The punch rules for one person: the company's rules, changed by that person's own settings.
    func rules(for m: AttMemberData) -> AttCompanyData {
        var c = self
        if let v = m.needQR { c.needQR = v }
        if let v = m.needPhoto { c.needPhoto = v }
        if let v = m.needGeo { c.needGeo = v }
        return c
    }
}

struct CompanyRole: Codable, Hashable, Identifiable {
    var id = UUID().uuidString
    var title = ""
    /// "" for someone not on iTeam.
    var userID = ""
    var name = ""
    var phone = ""
    static let presets = ["CEO", "Owner", "Director", "Manager", "Accounts officer", "Stockist", "Procurement officer", "Vendor & supply manager",
                          "Librarian", "Engineer", "Doctor", "Sales person", "Admission officer", "HR", "Pet caretaker", "Grievance / complaint officer", "Backup accounts officer", "HR officer"]
}

enum LeaveRule {
    /// True when leave starting on `from` is applied (on `applied`) later than the company's notice rule allows.
    static func isLate(_ c: AttCompanyData, from: Date, applied: Date = .now) -> Bool {
        guard let n = c.leaveNoticeDays, n > 0 else { return false }
        let cal = Calendar.current
        let gap = cal.dateComponents([.day], from: cal.startOfDay(for: applied), to: cal.startOfDay(for: from)).day ?? 0
        return gap < n
    }
    static func ruleText(_ c: AttCompanyData) -> String? {
        guard let n = c.leaveNoticeDays, n > 0 else { return nil }
        let late = c.leaveLateBlock == true ? "Leave asked later is not accepted." : "Leave applied later is unpaid, even if it is approved."
        return "Company rule: apply for leave at least \(n) day\(n == 1 ? "" : "s") before it starts. \(late) Sick leave is exempt, with a medical certificate attached."
    }
    // MARK: Casual leave limit (24 Dec 2026)
    struct Casual { let limit: Double, used: Double, asks: Double; var left: Double { max(0, limit - used) }; var over: Bool { asks > left } }
    static func isCasual(_ type: String) -> Bool { let t = type.lowercased().trimmingCharacters(in: .whitespaces); return t.contains("casual") || t == "cl" }
    /// Where this leave stands against the yearly limit; nil when there is no limit or it is not casual leave.
    /// Counted: this person's paid casual leave starting in the same calendar year — approved, and (for the person asking) still waiting.
    static func casual(_ c: AttCompanyData, _ d: AttLeaveData, member: String, leaves: [AttRecord], except: String = "", waiting: Bool) -> Casual? {
        guard let n = c.casualPerYear, n > 0, isCasual(d.type) else { return nil }
        let cal = Calendar.current, year = cal.component(.year, from: d.from)
        var used = 0.0
        for r in leaves where r.kind == "leave" && r.memberID == member && r.id != except && !r.deleted && (r.status == "approved" || (waiting && r.status == "pending")) {
            let l = r.leave
            if l.paid && l.late != true && isCasual(l.type) && cal.component(.year, from: l.from) == year { used += l.days }
        }
        return Casual(limit: Double(n), used: used, asks: d.days)
    }
    static func casualText(_ c: AttCompanyData) -> String? {
        guard let n = c.casualPerYear, n > 0 else { return nil }
        return "Company rule: \(n) day\(n == 1 ? "" : "s") of paid casual leave a year (January to December). " + (c.casualBlock == true ? "More than that is not accepted." : "More than that is unpaid.")
    }
    /// Sick leave cannot be planned: it is exempt from the notice rule, but needs the medical certificate attached.
    static func isSick(_ type: String) -> Bool {
        let t = type.lowercased()
        return t.contains("sick") || t.contains("medical") || t.contains("illness")
    }
    /// What the OWNER'S / ADMIN'S phone makes of a request, from its own copy of the rule and the day the request was
    /// made — whatever the employee's phone sent (15 Dec 2026: a phone without the rule sent a late leave as "paid").
    static func lateForStaff(_ c: AttCompanyData, _ l: AttLeaveData, asked: Date) -> Bool {
        if isSick(l.type) { return false }
        return l.late == true || isLate(c, from: l.from, applied: asked)
    }
}

/// A grievance / complaint ("grievance") or feedback ("feedback") filed in one company — from the kiosk or the app.
struct AttVoiceData: Codable, Equatable {
    var type = "grievance"
    var text = ""
    var about = ""
    /// 1…5 stars for feedback.
    var rating: Int? = nil
    /// Who filed it ("" when they chose to stay anonymous).
    var name = ""
    var userID = ""
    var via = "app"
    var reply = ""
    var handledBy = ""
    static let statuses = ["Open", "Under review", "Resolved", "Closed"]
    static let topics = ["Work / tasks", "Payment / salary", "Behaviour", "Safety", "Facilities", "Process", "Other"]
    var label: String { type == "feedback" ? "Feedback" : "Grievance" }
}

struct AttField: Codable, Hashable, Identifiable {
    var id = UUID().uuidString
    var label = ""
    var value = ""
}

struct AttMemberData: Codable, Equatable {
    /// "" for people who aren't on iTeam (marked by kiosk, owner or admin).
    var userID = ""
    var first = ""
    var last = ""
    var photo: Data? = nil
    var age: Int? = nil
    var sex = ""
    var department = ""
    var designation = ""
    var mobile = ""
    var email = ""
    var fields: [AttField] = []
    /// Own timings (minutes after midnight) — nil uses the company's.
    var dutyStart: Int? = nil
    var dutyEnd: Int? = nil
    /// SHA-256 of the kiosk PIN ("" = no PIN).
    var pinHash = ""
    /// iTeam users accept being added; nil = waiting.
    var accepted: Bool? = nil
    var active = true
    var joined: Date? = nil
    /// Which version of the company's terms this person accepted, and when.
    var termsVer: Int? = nil
    var termsAt: Date? = nil

    /// Visiting staff: paid by the hour, kept apart from regular employees (own list, totals and payout).
    var visiting: Bool? = nil
    var hourlyRate: Double? = nil
    /// Own punch rules — nil uses the company's rule.
    var needQR: Bool? = nil
    var needPhoto: Bool? = nil
    var needGeo: Bool? = nil
    var isVisiting: Bool { visiting == true }

    var name: String { [first, last].filter { !$0.isEmpty }.joined(separator: " ") }
    var isUser: Bool { !userID.isEmpty }
    var canPunch: Bool { active && (!isUser || accepted == true) }
    static func hashPIN(_ pin: String) -> String {
        pin.isEmpty ? "" : SHA256.hash(data: Data(("att.pin." + pin).utf8)).map { String(format: "%02x", $0) }.joined()
    }
}

struct AttEntryData: Codable, Equatable {
    var inAt: Date? = nil
    var outAt: Date? = nil
    /// manual, photo, geo, qr, kiosk, edit
    var method = "manual"
    var lat: Double? = nil
    var lon: Double? = nil
    /// Metres from the office when punched (nil = no location).
    var distance: Double? = nil
    var photoIn: Data? = nil
    var photoOut: Data? = nil
    /// 23 Dec 2026: the punch photo as a FILE (uploaded once, fetched when someone looks at it) instead of bytes
    /// inside the record. A day with two photos was ~190 KB and travelled whole on every change, catch-up and backup.
    var photoInRef: AttachmentRef? = nil
    var photoOutRef: AttachmentRef? = nil
    var qrIn = ""
    var qrOut = ""
    /// Visiting staff: more in–out pairs after the first (inAt / outAt) on the same day.
    var more: [AttSession]? = nil
    var note = ""
    /// Who punched (the person themselves, or the owner/admin/kiosk phone).
    var markedBy = ""
}

struct AttSession: Codable, Equatable {
    var inAt = Date.now
    var outAt: Date? = nil
    var photoIn: Data? = nil
    var photoOut: Data? = nil
    var photoInRef: AttachmentRef? = nil
    var photoOutRef: AttachmentRef? = nil
}

extension AttEntryData {
    /// Every in–out pair of the day, the first one included.
    var pairs: [(Date, Date?)] {
        var p: [(Date, Date?)] = []
        if let i = inAt { p.append((i, outAt)) }
        for x in more ?? [] { p.append((x.inAt, x.outAt)) }
        return p
    }
    /// Minutes worked: only closed pairs count — a missing punch-out is never guessed.
    var workedMinutes: Int {
        var total = 0
        for (a, b) in pairs { if let b { total += max(0, Int(b.timeIntervalSince(a) / 60)) } }
        return total
    }
    /// Punched in, not out (yet).
    var isOpen: Bool { pairs.last.map { $0.1 == nil } ?? false }
}

struct AttVisitData: Codable, Equatable {
    var place = ""
    var purpose = ""
    var from = Date.now
    var to = Date.now
    var decidedBy = ""
    var note = ""
}

struct AttLeaveData: Codable, Equatable {
    var from = Date.now
    var to = Date.now
    var halfDay = false
    var type = "Casual"
    var paid = true
    var reason = ""
    var files: [AttachmentRef] = []
    var decidedBy = ""
    var note = ""
    /// Applied later than the company's notice rule: stays unpaid even when approved.
    var late: Bool? = nil
    /// Mutual duty swap: the colleague who agreed to take the work (the roster "cover" record carries leaveID).
    var swapUser: String? = nil
    var swapName: String? = nil

    var days: Double {
        if halfDay { return 0.5 }
        let cal = Calendar.current
        let n = (cal.dateComponents([.day], from: cal.startOfDay(for: from), to: cal.startOfDay(for: to)).day ?? 0) + 1
        return Double(max(n, 1))
    }
    func covers(_ day: Date) -> Bool {
        let cal = Calendar.current
        let d = cal.startOfDay(for: day)
        return d >= cal.startOfDay(for: from) && d <= cal.startOfDay(for: to)
    }
}

struct AttHolidayData: Codable, Equatable {
    var name = ""
    /// "govt" or "other"
    var type = "govt"
}

struct AttChangeData: Codable, Equatable {
    var entryID = ""
    var proposed = AttEntryData()
    var proposedStatus = ""
    var reason = ""
    var deleteEntry = false
    var decidedBy = ""
    var note = ""
}

/// What travels in an event: a batch of records (one for normal changes, many when catching up a new admin).
struct AttItem: Codable {
    var id: String
    var kind: String
    var companyID: String
    var memberID: String
    var day: String
    var status: String
    var deleted: Bool
    var at: Date
    var data: Data
    var by: String? = nil

    init(_ r: AttRecord) {
        id = r.id; kind = r.kind; companyID = r.companyID; memberID = r.memberID; day = r.day; status = r.status
        deleted = r.deleted; at = r.updatedAt; data = r.data; by = r.by
    }
}

struct AttPayload: Codable {
    var items: [AttItem]
    /// Catch-up of many records — one summary line in the chat.
    var bulk: Bool? = nil
}

// MARK: - Rules

/// Statuses: present, grace, late, halfday, absent, leave (paid), unpaid, holiday, off, open (today, not yet).
enum Att {
    static let statuses = ["present", "grace", "late", "halfday", "absent", "leave", "unpaid", "holiday", "off"]

    static func label(_ s: String) -> String {
        switch s {
        case "present": "Present"
        case "grace": "Present (grace)"
        case "late": "Late"
        case "halfday": "Half day"
        case "absent": "Absent"
        case "leave": "Paid leave"
        case "unpaid": "Unpaid leave"
        case "holiday": "Holiday"
        case "off": "Weekly off"
        case "open": "Not marked yet"
        default: s.capitalized
        }
    }
    static func code(_ s: String) -> String {
        switch s {
        case "present": "P"
        case "grace": "G"
        case "late": "L"
        case "halfday": "H"
        case "absent": "A"
        case "leave": "PL"
        case "unpaid": "UL"
        case "holiday": "HO"
        case "off": "WO"
        default: "·"
        }
    }
    static func color(_ s: String) -> UInt32 {
        switch s {
        case "present": 0x34C759
        case "grace": 0x30B0C7
        case "late": 0xFF9500
        case "halfday": 0xFFCC00
        case "absent": 0xFF3B30
        case "leave": 0x5856D6
        case "unpaid": 0xAF52DE
        case "holiday": 0x007AFF
        case "off": 0x8E8E93
        default: 0xC7C7CC
        }
    }

    private static let keyFormatter: DateFormatter = {
        let f = DateFormatter(); f.calendar = Calendar(identifier: .gregorian); f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = .current; f.dateFormat = "yyyy-MM-dd"; return f
    }()
    static func key(_ d: Date) -> String { keyFormatter.string(from: d) }
    static func date(_ key: String) -> Date { keyFormatter.date(from: key) ?? .now }

    static func minutes(_ d: Date) -> Int {
        let c = Calendar.current.dateComponents([.hour, .minute], from: d)
        return (c.hour ?? 0) * 60 + (c.minute ?? 0)
    }
    static func at(_ minutes: Int, on day: Date) -> Date {
        Calendar.current.date(bySettingHour: minutes / 60, minute: minutes % 60, second: 0, of: day) ?? day
    }
    static func clock(_ minutes: Int) -> String { at(minutes, on: .now).formatted(date: .omitted, time: .shortened) }

    /// Before duty time or on it = present; within grace = grace; after grace = late; after the half-day limit = half day.
    static func auto(inAt: Date, start: Int, company c: AttCompanyData) -> String {
        let m = minutes(inAt)
        if m <= start { return "present" }
        if m <= start + c.grace { return "grace" }
        if m <= start + c.halfDayAfter { return "late" }
        return "halfday"
    }

    static func dutyStart(_ m: AttMemberData, _ c: AttCompanyData) -> Int { m.dutyStart ?? c.dutyStart }
    static func dutyEnd(_ m: AttMemberData, _ c: AttCompanyData) -> Int { m.dutyEnd ?? c.dutyEnd }

    /// The status of one person on one day.
    static func status(member: AttRecord, company: AttCompanyData, day: Date, entry: AttRecord?,
                       leaves: [AttRecord], holidays: [AttRecord]) -> String {
        let md = member.member
        if let entry, !entry.deleted {
            if !entry.status.isEmpty { return entry.status }
            if let i = entry.entry.inAt { return auto(inAt: i, start: dutyStart(md, company), company: company) }
        }
        let k = key(day)
        if let l = leaves.first(where: { $0.memberID == member.id && $0.status == "approved" && !$0.deleted && $0.leave.covers(day) }) {
            return l.leave.paid ? "leave" : "unpaid"
        }
        if holidays.contains(where: { $0.day == k && $0.status == "approved" && !$0.deleted }) { return "holiday" }
        if company.weeklyOff.contains(Calendar.current.component(.weekday, from: day)) { return "off" }
        if let j = md.joined, Calendar.current.startOfDay(for: day) < Calendar.current.startOfDay(for: j) { return "none" }
        let cal = Calendar.current
        if cal.isDateInToday(day) {
            return minutes(.now) > dutyEnd(md, company) ? "absent" : "open"
        }
        return day < .now ? "absent" : "none"
    }

    struct Summary {
        var counts: [String: Int] = [:]
        var halfLeaveDays = 0.0
        var minutesWorked = 0
        func n(_ s: String) -> Int { counts[s] ?? 0 }
        var present: Int { n("present") + n("grace") + n("late") }
        /// Days to pay for: present (incl. grace/late) + half of half days + paid leave + holidays + weekly offs.
        var payable: Double { Double(present) + Double(n("halfday")) * 0.5 + Double(n("leave")) + Double(n("holiday")) + Double(n("off")) }
        var workingDays: Int { present + n("halfday") + n("absent") + n("leave") + n("unpaid") }
    }

    static func monthDays(_ month: Date) -> [Date] {
        let cal = Calendar.current
        guard let r = cal.range(of: .day, in: .month, for: month),
              let first = cal.date(from: cal.dateComponents([.year, .month], from: month)) else { return [] }
        return r.compactMap { cal.date(byAdding: .day, value: $0 - 1, to: first) }
    }

    static func summary(member: AttRecord, company: AttCompanyData, days: [Date], entries: [AttRecord],
                        leaves: [AttRecord], holidays: [AttRecord]) -> Summary {
        var s = Summary()
        let byDay = Dictionary(entries.filter { $0.memberID == member.id && !$0.deleted }.map { ($0.day, $0) }, uniquingKeysWith: { a, _ in a })
        for d in days where d <= .now || Calendar.current.isDateInToday(d) {
            let e = byDay[key(d)]
            let st = status(member: member, company: company, day: d, entry: e, leaves: leaves, holidays: holidays)
            s.counts[st, default: 0] += 1
            if let e, let i = e.entry.inAt, let o = e.entry.outAt, o > i { s.minutesWorked += Int(o.timeIntervalSince(i) / 60) }
        }
        return s
    }

    // MARK: Rotating QR (HMAC of a 30-second slot with the company secret)

    static let qrSlot: TimeInterval = 30
    static func slot(_ d: Date) -> Int { Int(d.timeIntervalSince1970 / qrSlot) }
    static func qrToken(companyID: String, secret: String, at d: Date = .now) -> String {
        let s = slot(d)
        return "iTeamAtt|\(companyID)|\(s)|\(sign(companyID, s, secret))"
    }
    private static func sign(_ cid: String, _ slot: Int, _ secret: String) -> String {
        let mac = HMAC<SHA256>.authenticationCode(for: Data("\(cid)|\(slot)".utf8), using: SymmetricKey(data: Data(secret.utf8)))
        return mac.prefix(5).map { String(format: "%02x", $0) }.joined()
    }
    /// Today's code (valid all day; printable). Slot = minus the local day number, same as Android.
    static func dayIndex(_ d: Date) -> Int { Int((d.timeIntervalSince1970 + Double(TimeZone.current.secondsFromGMT(for: d))) / 86400) }
    static func qrDayToken(companyID: String, secret: String, at d: Date = .now) -> String {
        let s = -dayIndex(d)
        return "iTeamAtt|\(companyID)|\(s)|\(sign(companyID, s, secret))"
    }
    static func qrCompany(_ token: String) -> String? {
        let p = token.split(separator: "|")
        return p.count == 4 && p[0] == "iTeamAtt" ? String(p[1]) : nil
    }
    /// Valid if signed with the secret and scanned within ±90 s of being shown.
    static func qrValid(_ token: String, secret: String, at d: Date) -> Bool {
        let p = token.split(separator: "|")
        guard p.count == 4, !secret.isEmpty, let s = Int(p[2]) else { return false }
        let fresh = s < 0 ? -s == dayIndex(d) : abs(s - slot(d)) <= 3
        return fresh && sign(String(p[1]), s, secret) == String(p[3])
    }

    static func newSecret() -> String {
        SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) }.base64EncodedString()
    }
}


// MARK: - HR file: one item in a person's company portfolio (AttRecord kind "hr")

struct AttHRData: Codable, Equatable {
    /// "warning", "memo", "disciplinary", "suggestion", "request" (HR asks for a document), "doc", "history"
    var type = "warning"
    var title = ""
    var notes = ""
    /// Documents: which folder.
    var category = ""
    /// Requests: upload by this date.
    var due: Date? = nil
    var files: [AttachmentRef] = []
    /// A document uploaded in answer to this request.
    var reqID = ""
    var byName = ""
    var revokedBy = ""
    /// The person the item is about.
    var userID = ""

    init() {}
    init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        type = (try? c.decodeIfPresent(String.self, forKey: .type)) ?? "warning"
        title = (try? c.decodeIfPresent(String.self, forKey: .title)) ?? ""
        notes = (try? c.decodeIfPresent(String.self, forKey: .notes)) ?? ""
        category = (try? c.decodeIfPresent(String.self, forKey: .category)) ?? ""
        due = try? c.decodeIfPresent(Date.self, forKey: .due)
        files = (try? c.decodeIfPresent([AttachmentRef].self, forKey: .files)) ?? []
        reqID = (try? c.decodeIfPresent(String.self, forKey: .reqID)) ?? ""
        byName = (try? c.decodeIfPresent(String.self, forKey: .byName)) ?? ""
        revokedBy = (try? c.decodeIfPresent(String.self, forKey: .revokedBy)) ?? ""
        userID = (try? c.decodeIfPresent(String.self, forKey: .userID)) ?? ""
    }
}

extension AttRecord {
    /// Decoded once per saved version (screens read it many times per redraw).
    var hr: AttHRData { AttDecodeCache.hr.value(id, data) { (try? JSONDecoder().decode(AttHRData.self, from: self.data)) ?? AttHRData() } }
}

enum HR {
    /// The ladder: warning → memo → disciplinary action (goes to the grievance officer).
    static let levels = ["warning", "memo", "disciplinary"]
    static let docCats = ["Certificates", "Biodata & resume", "Health reports", "Achievements", "Company records", "Other"]
    static func label(_ t: String) -> String {
        switch t {
        case "warning": "Warning"; case "memo": "Memo"; case "disciplinary": "Disciplinary action"
        case "suggestion": "Suggestion"; case "request": "Document request"; case "doc": "Document"; default: "Note"
        }
    }
    static func icon(_ t: String) -> String {
        switch t {
        case "warning": "exclamationmark.triangle.fill"; case "memo": "doc.text.fill"; case "disciplinary": "hammer.fill"
        case "suggestion": "lightbulb.fill"; case "request": "tray.and.arrow.up.fill"; default: "doc.fill"
        }
    }
    /// What every person agrees to when they join a company on iTeam.
    static let standardTerms: [String] = [
        "Your attendance (time, and location or photo when the company asks for it at punch-in) is recorded for this company.",
        "Tasks, requirements and other work you do in this company's chats and modules are visible to the company.",
        "Your badge points from work in this company are visible to the owner and HR.",
        "The owner and HR can issue warnings, memos and disciplinary action. These are noted in your portfolio and you can see them.",
        "HR can ask you to upload documents (for example a health certificate) by a date. A request not answered in time can lead to a warning.",
        "Documents you add to your portfolio for this company (certificates, biodata, health reports) are visible to its owner and HR only.",
        "Warnings that are not revoked stay in your portfolio. When you join another company on iTeam and accept its terms, its HR can see a summary of them.",
        "The owner and HR see only data connected to this company — not your personal chats or your work in other companies.",
        "You can leave the company at any time from Attendance. Records already shared with the company stay with the company."
    ]
}


// MARK: - Roster: who does what, half-hour by half-hour (AttRecord kind "roster")

struct AttRosterData: Codable, Equatable {
    /// "work" (one piece of work for one person on `day`), "cover" (charge handed to someone else), "close" (the day is closed).
    var type = "work"
    /// work: the person doing it. cover: the person who is away.
    var userID = ""
    var name = ""
    /// Minutes after midnight, in half-hours.
    var start = 570
    var end = 600
    var title = ""
    /// Work, Shift, Break, Meeting, Field, On call, Training, Duty
    var tag = "Work"
    var notes = ""
    var byName = ""
    /// 0 waiting · 1 accepted · 2 declined
    var accept = 1
    var reason = ""
    var done = false
    var doneAt: Date? = nil
    var doneBy = ""
    /// "task:<id>" or "meeting:<id>" — the item this work belongs to.
    var link = ""
    var linkTitle = ""
    /// cover: who takes charge, and until which day (record.day is the first day).
    var toUser = ""
    var toName = ""
    var toMember = ""
    /// work: the spot / place (desk, counter, site…) — one day can have many spots.
    var spot: String? = nil
    var toDay = ""
    /// cover made by a leave request with a mutual duty swap.
    var leaveID = ""
    /// Sent with other entries: no separate line in the chat.
    var quiet = false
    /// First entry of a set: the line to show for the whole set.
    var batch = ""
    /// Punch in / punch out on this piece of work (asked 10 Dec 2026): the time, the place, and the photos taken with
    /// the camera at that moment (several allowed), each stamped with place, date and time.
    var inAt: Date? = nil
    var outAt: Date? = nil
    var inLat: Double? = nil
    var inLon: Double? = nil
    var outLat: Double? = nil
    var outLon: Double? = nil
    var photosIn: [AttachmentRef]? = nil
    var photosOut: [AttachmentRef]? = nil

    init() {}
    init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        func s(_ k: CodingKeys) -> String { (try? c.decodeIfPresent(String.self, forKey: k)) ?? "" }
        type = s(.type).isEmpty ? "work" : s(.type)
        userID = s(.userID); name = s(.name)
        start = (try? c.decodeIfPresent(Int.self, forKey: .start)) ?? 570
        end = (try? c.decodeIfPresent(Int.self, forKey: .end)) ?? 600
        title = s(.title); tag = s(.tag).isEmpty ? "Work" : s(.tag); notes = s(.notes); byName = s(.byName)
        accept = (try? c.decodeIfPresent(Int.self, forKey: .accept)) ?? 1
        reason = s(.reason)
        done = (try? c.decodeIfPresent(Bool.self, forKey: .done)) ?? false
        doneAt = try? c.decodeIfPresent(Date.self, forKey: .doneAt)
        doneBy = s(.doneBy); link = s(.link); linkTitle = s(.linkTitle)
        toUser = s(.toUser); toName = s(.toName); toMember = s(.toMember); toDay = s(.toDay); leaveID = s(.leaveID)
        spot = try? c.decodeIfPresent(String.self, forKey: .spot)
        quiet = (try? c.decodeIfPresent(Bool.self, forKey: .quiet)) ?? false
        batch = s(.batch)
        inAt = try? c.decodeIfPresent(Date.self, forKey: .inAt)
        outAt = try? c.decodeIfPresent(Date.self, forKey: .outAt)
        inLat = try? c.decodeIfPresent(Double.self, forKey: .inLat); inLon = try? c.decodeIfPresent(Double.self, forKey: .inLon)
        outLat = try? c.decodeIfPresent(Double.self, forKey: .outLat); outLon = try? c.decodeIfPresent(Double.self, forKey: .outLon)
        photosIn = try? c.decodeIfPresent([AttachmentRef].self, forKey: .photosIn)
        photosOut = try? c.decodeIfPresent([AttachmentRef].self, forKey: .photosOut)
    }
}

extension AttRecord {
    var roster: AttRosterData { AttDecodeCache.roster.value(id, data) { (try? JSONDecoder().decode(AttRosterData.self, from: self.data)) ?? AttRosterData() } }
}

enum Roster {
    static let tags = ["Work", "Shift", "Duty", "Meeting", "Field", "Training", "On call", "Break", "Holiday duty"]

    static func time(_ m: Int) -> String {
        let h = (m / 60) % 24, mm = m % 60
        let ap = h < 12 ? "AM" : "PM"
        let h12 = h % 12 == 0 ? 12 : h % 12
        return "\(h12):\(mm < 10 ? "0" : "")\(mm) \(ap)"
    }
    static func span(_ a: Int, _ b: Int) -> String { time(a) + " – " + time(b) }
    static func hours(_ minutes: Int) -> String {
        minutes % 60 == 0 ? "\(minutes / 60) h" : "\(minutes / 60).5 h"
    }
    /// The status word kept on the record, so lists and chat lines need not decode the data.
    static func status(_ d: AttRosterData) -> String {
        if d.type == "close" { return "closed" }
        if d.accept == 0 { return "waiting" }
        if d.accept == 2 { return "declined" }
        return d.type == "work" && d.done ? "done" : "accepted"
    }

    struct Template: Identifiable {
        let id: String
        let name: String
        let about: String
        /// start, end, title, tag
        let parts: [(Int, Int, String, String)]
    }
    /// Ready-made days for common kinds of work. Every one can be changed after it is added.
    static let templates: [Template] = [
        Template(id: "office", name: "Office day", about: "9:30 AM – 6:00 PM with lunch",
                 parts: [(570, 780, "Desk work", "Work"), (780, 810, "Lunch", "Break"), (810, 1080, "Desk work", "Work")]),
        Template(id: "morning", name: "Morning shift", about: "6:00 AM – 2:00 PM",
                 parts: [(360, 600, "Morning shift", "Shift"), (600, 630, "Break", "Break"), (630, 840, "Morning shift", "Shift")]),
        Template(id: "evening", name: "Evening shift", about: "2:00 PM – 10:00 PM",
                 parts: [(840, 1080, "Evening shift", "Shift"), (1080, 1110, "Break", "Break"), (1110, 1320, "Evening shift", "Shift")]),
        Template(id: "night", name: "Night shift", about: "10:00 PM – midnight; add the morning part on the next day",
                 parts: [(1320, 1440, "Night shift", "Shift")]),
        Template(id: "hospital", name: "Hospital / clinic duty", about: "8:00 AM – 8:00 PM: rounds, OPD, ward",
                 parts: [(480, 570, "Ward rounds", "Duty"), (570, 780, "OPD", "Duty"), (780, 810, "Lunch", "Break"),
                         (810, 1020, "Ward duty", "Duty"), (1020, 1200, "Emergency on call", "On call")]),
        Template(id: "school", name: "School / college day", about: "8:00 AM – 3:00 PM: periods and duties",
                 parts: [(480, 510, "Assembly duty", "Duty"), (510, 660, "Teaching periods", "Work"), (660, 690, "Recess duty", "Duty"),
                         (690, 810, "Teaching periods", "Work"), (810, 840, "Lunch", "Break"), (840, 900, "Corrections and preparation", "Work")]),
        Template(id: "security", name: "Security — 12 hours", about: "8:00 AM – 8:00 PM at the gate",
                 parts: [(480, 780, "Gate duty", "Duty"), (780, 810, "Meal break", "Break"), (810, 1200, "Gate duty and rounds", "Duty")]),
        Template(id: "shop", name: "Shop / counter", about: "10:00 AM – 9:00 PM",
                 parts: [(600, 630, "Open and clean", "Work"), (630, 840, "Counter", "Work"), (840, 870, "Lunch", "Break"),
                         (870, 1230, "Counter", "Work"), (1230, 1260, "Cash and closing", "Work")]),
        Template(id: "site", name: "Site work", about: "8:00 AM – 5:00 PM on site",
                 parts: [(480, 510, "Toolbox talk and attendance", "Meeting"), (510, 780, "Site work", "Field"), (780, 810, "Lunch", "Break"),
                         (810, 1020, "Site work", "Field")]),
        Template(id: "court", name: "Court day (advocate)", about: "10:00 AM – 6:30 PM: court, clients, drafting",
                 parts: [(600, 660, "Board and file check", "Work"), (660, 840, "Court hearings", "Field"), (840, 870, "Lunch", "Break"),
                         (870, 990, "Client meetings", "Meeting"), (990, 1110, "Drafting", "Work")]),
    ]
}
