import Foundation

// What the iPhone sends to the Apple Watch, and the commands the watch sends back.
// The iPhone does all syncing and encryption; the watch shows a snapshot and asks the phone to act.

struct WSnapshot: Codable {
    var at = Date.now
    var name = ""
    var approvals: [WApproval] = []
    var waiting = 0
    var tasks: [WTask] = []
    var meetings: [WMeeting] = []
    var chats: [WChat] = []
    var punches: [WPunch] = []
    var duties: [WDuty]? = nil
    var whoIn: [WWhoIn]? = nil
    var doses: [WDose]? = nil
    /// Court hearings today (Law Pro), CRM calls due today, bills / dues due today.
    var hearings: [WItem]? = nil
    var calls: [WItem]? = nil
    var dues: [WItem]? = nil
    /// Safety contacts are set (Family Safety): "I'm safe" can be sent.
    var safety: Bool? = nil
}

/// A simple actionable line (hearing, call, due bill).
struct WItem: Codable, Identifiable, Hashable {
    var id: String
    var title: String
    var detail: String = ""
    var when: Date?
    var phone = ""
    var amount = ""
}

/// Today's roster work for me.
struct WDuty: Codable, Identifiable, Hashable {
    var id: String
    var title: String
    var time: String
    var spot = ""
    var company = ""
    /// waiting, accepted, done
    var status = "accepted"
}

/// Owner / admin: who is in right now, per company.
struct WWhoIn: Codable, Identifiable, Hashable {
    var id: String
    var company: String
    var present: Int
    var total: Int
    var late: [String] = []
    var missing: [String] = []
}

/// A medicine dose due today (Care).
struct WDose: Codable, Identifiable, Hashable {
    var id: String          // DoseLog key
    var med: String
    var profile: String
    var name: String
    var who: String
    var at: Date
}

struct WApproval: Codable, Identifiable, Hashable {
    var id: String
    var module: String
    var title: String
    var detail: String
    var amount: String = ""
    var company: String = ""
    var waitingDays = 0
    /// Can be approved on the watch (no form needed).
    var quick = true
    var approveTitle = "Approve"
    var rejectTitle = "Reject"
    var canReject = true
}

struct WTask: Codable, Identifiable, Hashable {
    var id: String
    var title: String
    var due: Date?
    var overdue = false
    var chat = ""
}

struct WMeeting: Codable, Identifiable, Hashable {
    var id: String
    var title: String
    var start: Date
    var end: Date
    var place = ""
    var chat = ""
}

struct WChat: Codable, Identifiable, Hashable {
    var id: String
    var title: String
    var preview: String
    var at: Date
    var unread = 0
    var group = false
}

struct WMessage: Codable, Identifiable, Hashable {
    var id: String
    var mine: Bool
    var sender: String
    var text: String
    var at: Date
}

struct WPunch: Codable, Identifiable, Hashable {
    var id: String          // company ID
    var company: String
    /// "out" (not punched in), "in" (punched in), "done" (in and out today)
    var state: String
    var inAt: Date?
    var outAt: Date?
    /// Empty = can punch from the watch; otherwise why not (e.g. "Selfie required — use your iPhone").
    var why = ""
}

enum WCmd {
    static let key = "cmd"
    static let refresh = "refresh", approve = "approve", reject = "reject", done = "done", punch = "punch", reply = "reply", messages = "messages"
    static let duty = "duty", dose = "dose"
    static let voice = "voice", late = "late", hearing = "hearing", call = "call", due = "due", safe = "safe"
}

enum WCodec {
    static func encode<T: Encodable>(_ v: T) -> Data? {
        let e = JSONEncoder(); e.dateEncodingStrategy = .secondsSince1970
        return try? e.encode(v)
    }
    static func decode<T: Decodable>(_ t: T.Type, _ d: Data?) -> T? {
        guard let d else { return nil }
        let x = JSONDecoder(); x.dateDecodingStrategy = .secondsSince1970
        return try? x.decode(t, from: d)
    }
}
