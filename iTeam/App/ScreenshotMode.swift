import Foundation
import SwiftData

/// `-uiScreenshots -screen <name>`: App Store screenshots from sample data held in memory only.
/// No iCloud, no sync, no real data — used only by the screenshots workflow on the simulator.
@MainActor
enum ScreenshotMode {
    static let on = CommandLine.arguments.contains("-uiScreenshots")
    static var screen: String {
        guard let i = CommandLine.arguments.firstIndex(of: "-screen"), i + 1 < CommandLine.arguments.count else { return "chats" }
        return CommandLine.arguments[i + 1]
    }

    static func prepare(_ engine: SyncEngine) {
        guard on else { return }
        let d = UserDefaults.standard
        d.set(true, forKey: "onboard.tour.done")
        if E2E.identity == nil { _ = E2E.createIdentity() }
        engine.saveIdentity(id: "shot_me", name: "Devendra Jondhale", avatar: nil)
        let team = DemoChats.create(engine)
        AttDemo.create(engine)
        SurveyDemo.create(engine)
        let modules = ModuleRegistry.shared
        for m in [ModuleRegistry.legal, ModuleRegistry.survey, ModuleRegistry.financePro, ModuleRegistry.petCare] { modules.setOn(m, true) }
        if let legal = BizSpecs.spec("legal") { BizDemo.create(legal, engine: engine) }
        // A month of money for Finance.
        let cal = Calendar.current
        let sample: [(String, String, Double, String, Int)] = [("in", "Fees", 45000, "Consultation fees", 2), ("in", "Sales", 28000, "Project payment", 6),
                                                               ("out", "Rent", 18000, "Office rent", 1), ("out", "Salary & wages", 22000, "Staff salary", 3),
                                                               ("out", "Electricity", 2140, "Electricity bill", 5), ("out", "Fuel & travel", 3600, "Site visits", 7),
                                                               ("out", "Office supplies", 1250, "Stationery", 9), ("in", "Fees", 12000, "Retainer", 10)]
        for s in sample {
            var fd = FinData(); fd.title = s.3; fd.mode = s.0 == "in" ? "UPI" : "Bank"
            engine.finSave(nil, book: "personal", date: cal.date(byAdding: .day, value: -s.4, to: .now) ?? .now, amount: s.2, direction: s.0,
                           status: "paid", category: s.1, data: fd)
        }
        var due = FinData(); due.title = "Office rent — December"; due.repeatRule = "monthly"
        engine.finSave(nil, book: "personal", date: cal.date(byAdding: .day, value: 4, to: .now) ?? .now, amount: 18000, direction: "out", status: "due", category: "Rent", data: due)
        engine.save()
        UserDefaults.standard.set(team.id, forKey: "shot.team")
        if probe { probeData(engine) }
    }

    /// The simulator check run (-probe): extra sample records so HR, My portfolio, Roster and Builder have something to show.
    static let probe = CommandLine.arguments.contains("-probe")
    /// Simulator check run only: keep the sample data in a file, like a real phone does (never possible on a phone).
    #if targetEnvironment(simulator)
    static let probeDisk = CommandLine.arguments.contains("-probeDisk")
    #else
    static let probeDisk = false
    #endif

    private static func probeData(_ engine: SyncEngine) {
        let modules = ModuleRegistry.shared
        for m in [ModuleRegistry.build, ModuleRegistry.stock] { modules.setOn(m, true) }
        BuildDemo.create(engine)
        for k in ["presence.asked", "birthday.asked"] { UserDefaults.standard.set(true, forKey: k) }   // no first-run question in the middle of the walk-through
        Rewards.shared.probeThemes(["demo_asha": 1, "demo_rahul": 3, "demo_meera": 2, "demo_vikram": 5]); Rewards.shared.chosen = 4
        guard let ctx = engine.context else { return }
        // A company owned by someone else, where I am an employee who has not accepted the new terms yet.
        let cid = "attc_probe_emp"
        var c = AttCompanyData(); c.name = "Sunrise Traders"; c.ownerID = "demo_asha"; c.termsVer = 2
        let comp = AttRecord(id: cid, kind: "company"); comp.companyID = cid; comp.data = AttItem.enc(c); comp.updatedAt = .now
        var m = AttMemberData(); m.userID = engine.me; m.first = "Devendra"; m.last = "Jondhale"; m.accepted = true; m.designation = "Legal adviser"; m.termsVer = 1
        let mem = AttRecord(id: "attm_probe_me", kind: "member"); mem.companyID = cid; mem.status = "employee"; mem.data = AttItem.enc(m); mem.updatedAt = .now
        ctx.insert(comp); ctx.insert(mem)
        for (i, t) in [("warning", "Late three days this month"), ("request", "Health certificate"), ("suggestion", "Share a weekly update")].enumerated() {
            var h = AttHRData(); h.type = t.0; h.title = t.1; h.byName = "Asha Kulkarni"; h.userID = engine.me
            if t.0 == "request" { h.due = Calendar.current.date(byAdding: .day, value: -2, to: .now) }
            let r = AttRecord(id: "atthr_probe_\(i)", kind: "hr"); r.companyID = cid; r.memberID = mem.id; r.day = Att.key(.now)
            r.data = AttItem.enc(h); r.by = "demo_asha"; r.updatedAt = .now
            ctx.insert(r)
        }
        // A few roster entries in the sample company I own.
        let own = UserDefaults.standard.string(forKey: "att.current") ?? ""
        UserDefaults.standard.set(own, forKey: "activeCompanyID")
        let people = engine.attAll("member", company: own).filter { !$0.deleted }.prefix(3)
        var items: [AttItem] = []
        for (i, p) in people.enumerated() {
            for part in [(570, 780, "Desk work", "Work"), (780, 810, "Lunch", "Break"), (810, 1020 + i * 30, "Client calls", "Meeting")] {
                var x = AttRosterData(); x.name = p.member.name; x.start = part.0; x.end = part.1; x.title = part.2; x.tag = part.3; x.accept = 1; x.quiet = true
                items.append(engine.rosterItem(company: own, memberID: p.id, day: Att.key(.now), x))
            }
        }
        if !items.isEmpty { engine.sendPersonal(.attendance(AttPayload(items: items))) }
        engine.save()
    }

    /// Opens the requested screen once the UI is on screen.
    static func route() {
        guard on else { return }
        if Probe.on, CommandLine.arguments.contains("-scenario") { Task { @MainActor in Probe.start() }; return }
        Task { @MainActor in
            try? await Task.sleep(for: .seconds(2))
            let router = Router.shared
            switch screen {
            case "chat": if let id = UserDefaults.standard.string(forKey: "shot.team") { router.show(conversation: id) }
            case "tasks": router.go(.tasks)
            case "attendance": router.go(.attendance)
            case "finance": router.go(.finance)
            case "legal": router.go(.legal)
            case "survey": router.go(.survey)
            case "hub": router.go(.hub)
            case "settings": router.tab = .settings
            case "roster": router.go(.roster)
            case "hr": router.go(.hr)
            case "build": router.go(.build)
            default: router.go(.chats)
            }
        }
    }
}
