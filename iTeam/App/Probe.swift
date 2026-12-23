import SwiftUI
import SwiftData
import CoreData
import UIKit
import CryptoKit

// Simulator check run only (launch argument -probe, always together with -uiScreenshots sample data).
// The app walks through screens by itself, pressing real buttons by their spoken label (simulator only); the build
// machine records video from outside. Nothing here runs on a real phone, and no screen carries a hook for it.

private let probeQueue = DispatchQueue(label: "probe.log")

/// One line into Documents/probe_log.txt (safe from any thread).
func probeLog(_ s: String) {
    guard Probe.on else { return }
    probeQueue.async {
        let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("probe_log.txt")
        let line = String(format: "%.1f  ", Date().timeIntervalSince1970.truncatingRemainder(dividingBy: 10_000)) + s + "\n"
        if let h = try? FileHandle(forWritingTo: url) { h.seekToEndOfFile(); h.write(Data(line.utf8)); try? h.close() }
        else { try? Data(line.utf8).write(to: url) }
    }
}

private let probeTickLock = NSLock()
nonisolated(unsafe) private var probeTicks: [String: Int] = [:]
/// Counts how often something happens and notes the 1st–3rd and then every 300th time (a loop shows up as a big number).
func probeTick(_ name: String) {
    guard Probe.on else { return }
    probeTickLock.lock(); let n = (probeTicks[name] ?? 0) + 1; probeTicks[name] = n; probeTickLock.unlock()
    if n <= 3 || n % 300 == 0 { probeLog("tick \(name) ×\(n)") }
}

/// What is waiting to be saved, and whether a save goes through.
@MainActor func probeStoreState(_ at: String, trySave: Bool = false) {
    guard Probe.on, let ctx = SyncEngine.shared.context else { return }
    func name(_ m: any PersistentModel) -> String { "\(type(of: m))" + ((m as? AttRecord).map { "#\($0.id)/\($0.kind)" } ?? "") }
    let ins = ctx.insertedModelsArray, chg = ctx.changedModelsArray, del = ctx.deletedModelsArray
    probeLog("STATE \(at): hasChanges=\(ctx.hasChanges) autosave=\(ctx.autosaveEnabled) inserted=\(ins.count) \(ins.prefix(4).map(name)) changed=\(chg.count) \(chg.prefix(4).map(name)) deleted=\(del.count) \(del.prefix(4).map(name))")
    if trySave {
        do { try ctx.save(); probeLog("STATE \(at): save went through, hasChanges now \(ctx.hasChanges)") }
        catch { probeLog("STATE \(at): SAVE FAILED \(error)") }
    }
}

/// Notes who changes the database when changes come in a burst (a screen that redraws forever is usually fed by one).
enum ProbeStoreWatch {
    nonisolated(unsafe) private static var count = 0
    nonisolated(unsafe) private static var logged = 0
    static func install() {
        for name in [NSNotification.Name.NSManagedObjectContextObjectsDidChange, .NSManagedObjectContextDidSave, .NSManagedObjectContextWillSave] {
            NotificationCenter.default.addObserver(forName: name, object: nil, queue: nil) { note in
                guard Thread.isMainThread else { return }
                count += 1
                guard count <= 12 || (count % 150 == 0 && logged < 40) else { return }
                logged += 1
                var parts: [String] = []
                for key in [NSInsertedObjectsKey, NSUpdatedObjectsKey, NSDeletedObjectsKey, NSRefreshedObjectsKey, NSInvalidatedObjectsKey] {
                    guard let set = note.userInfo?[key] as? Set<NSManagedObject>, !set.isEmpty else { continue }
                    let some = set.prefix(3).map { o -> String in
                        let id = o.entity.attributesByName["id"] != nil ? (o.value(forKey: "id") as? String ?? "") : ""
                        return "\(o.entity.name ?? "?")#\(id) \(o.changedValues().keys.sorted())"
                    }
                    parts.append("\(key)=\(set.count) [\(some.joined(separator: "; "))]")
                }
                let stack = Thread.callStackSymbols.filter { $0.contains("iTeam") }.prefix(12)
                    .map { String($0.split(separator: " ", omittingEmptySubsequences: true).dropFirst(3).joined(separator: " ").prefix(110)) }
                parts.append("keys=\((note.userInfo ?? [:]).keys.map { "\($0)" }.sorted())")
                probeLog("STORE #\(count) \(name.rawValue.replacingOccurrences(of: "NSManagingContext", with: "").replacingOccurrences(of: "Notification", with: "")) "
                         + parts.joined(separator: " ") + " ← " + stack.joined(separator: " < "))
            }
        }
    }
}

@MainActor
enum Probe {
    nonisolated static let on = CommandLine.arguments.contains("-probe")
    private static var window: UIWindow?
    private static let label = UILabel()
    private static var step = "start"
    private static var beat = 0
    private static var timer: Timer?

    static var scenario: String {
        let a = CommandLine.arguments
        if let i = a.firstIndex(of: "-scenario"), i + 1 < a.count { return a[i + 1] }
        return ""
    }

    /// Shows a small strip at the bottom with the current step and a counter that only moves while the screen thread is alive.
    static func start() {
        guard on, window == nil, !scenario.isEmpty else { return }
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else { return }
        let w = UIWindow(windowScene: scene)
        w.windowLevel = .alert + 5; w.isUserInteractionEnabled = false; w.backgroundColor = .clear
        let vc = UIViewController(); vc.view.backgroundColor = .clear; vc.view.isUserInteractionEnabled = false
        label.font = .monospacedSystemFont(ofSize: 11, weight: .bold); label.textColor = .white
        label.backgroundColor = UIColor.black.withAlphaComponent(0.8); label.textAlignment = .center
        let b = scene.screen.bounds
        label.frame = CGRect(x: 50, y: b.height - 17, width: b.width - 100, height: 16)
        label.autoresizingMask = [.flexibleTopMargin, .flexibleWidth]
        vc.view.addSubview(label)
        w.rootViewController = vc; w.isHidden = false
        window = w
        timer = Timer.scheduledTimer(withTimeInterval: 0.2, repeats: true) { _ in
            Task { @MainActor in beat += 1; label.text = "\(step) · \(beat)" }
        }
        mark("start")
        axOn()
        ProbeStoreWatch.install()
        Task { @MainActor in
            await wait(6)
            await run()
            mark("END")
        }
    }

    static func wait(_ s: Double) async { try? await Task.sleep(for: .seconds(s)) }

    static func mark(_ s: String) {
        step = s; label.text = "\(s) · \(beat)"
        probeLog("STEP " + s)
        let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("probe_step.txt")
        try? Data(s.utf8).write(to: url)
    }
    // MARK: Real taps (simulator only): finds a control by its spoken label and presses it, as a finger would.

    private static var appWindows: [UIWindow] {
        UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows).filter { $0 !== window && !$0.isHidden }
    }
    private static var topController: UIViewController? {
        var vc = (appWindows.first(where: \.isKeyWindow) ?? appWindows.first)?.rootViewController
        while let p = vc?.presentedViewController { vc = p }
        return vc
    }
    static func axOn() {
        #if targetEnvironment(simulator)
        let root = ProcessInfo.processInfo.environment["IPHONE_SIMULATOR_ROOT"] ?? ""
        for path in [root + "/usr/lib/libAccessibility.dylib", "/usr/lib/libAccessibility.dylib"] {
            if let h = dlopen(path, RTLD_NOW), let sym = dlsym(h, "_AXSSetAutomationEnabled") {
                typealias Fn = @convention(c) (Int32) -> Void
                unsafeBitCast(sym, to: Fn.self)(1)
                probeLog("accessibility switched on")
                return
            }
        }
        probeLog("accessibility could not be switched on")
        #endif
    }
    private static func labels(in root: NSObject, limit: Int = 60) -> [String] {
        var out: [String] = [], seen = 0
        func walk(_ o: NSObject, _ depth: Int) {
            seen += 1
            if depth > 70 || seen > 6000 || out.count >= limit { return }
            if o is UIPickerView || o is UIDatePicker { return }
            if o.isAccessibilityElement { if let l = o.accessibilityLabel, !l.isEmpty { out.append(String(l.prefix(40))) }; return }
            if let els = o.accessibilityElements { for e in els { if let e = e as? NSObject { walk(e, depth + 1) } } }
            if let v = o as? UIView { for sub in v.subviews where !sub.isHidden { walk(sub, depth + 1) } }
        }
        walk(root, 0)
        return out
    }
    private static func element(_ label: String) -> NSObject? {
        var seen = 0
        func walk(_ o: NSObject, _ depth: Int) -> NSObject? {
            seen += 1
            if depth > 70 || seen > 30000 { return nil }
            // Date and wheel pickers hold thousands of entries (every month, day and year): never look inside them.
            if o is UIPickerView || o is UIDatePicker { return nil }
            if o.isAccessibilityElement { return (o.accessibilityLabel ?? "").localizedCaseInsensitiveContains(label) ? o : nil }
            if let els = o.accessibilityElements { for e in els { if let e = e as? NSObject, let f = walk(e, depth + 1) { return f } } }
            if let v = o as? UIView { for sub in v.subviews.reversed() where !sub.isHidden { if let f = walk(sub, depth + 1) { return f } } }
            return nil
        }
        guard let v = topController?.view else { return nil }
        return walk(v, 0) ?? (topController?.view.window).flatMap { walk($0, 0) }
    }
    private static func bigScroll() -> UIScrollView? {
        var best: UIScrollView?
        func walk(_ v: UIView) {
            if let s = v as? UIScrollView, s.window != nil, s.isScrollEnabled, s.bounds.height > 250, s.contentSize.height > s.bounds.height + 20,
               s.bounds.width * s.bounds.height > (best.map { $0.bounds.width * $0.bounds.height } ?? 0) { best = s }
            for sub in v.subviews where !sub.isHidden { walk(sub) }
        }
        if let v = topController?.view { walk(v) }
        return best
    }
    /// Presses the control whose label contains this text; scrolls the screen's list down until it turns up.
    @discardableResult
    static func tap(_ label: String) async -> Bool {
        // A system alert: its buttons do not answer to a press by label, so run the button's own action.
        if let alert = topController as? UIAlertController, let action = alert.actions.first(where: { ($0.title ?? "").localizedCaseInsensitiveContains(label) }) {
            #if targetEnvironment(simulator)
            typealias Handler = @convention(block) (UIAlertAction) -> Void
            let block = action.value(forKey: "handler")
            alert.dismiss(animated: true)
            if let block { unsafeBitCast(block as AnyObject, to: Handler.self)(action) }
            probeLog("tap “\(label)” → pressed [alert button]")
            return true
            #endif
        }
        var wentToTop = false
        for _ in 0..<22 {
            if let e = element(label) {
                let ok = e.accessibilityActivate()
                probeLog("tap “\(label)” → \(ok ? "pressed" : "found, but it did not respond") [\(type(of: e))]")
                return ok
            }
            guard let sv = bigScroll() else { break }
            let minY = -sv.adjustedContentInset.top
            let maxY = sv.contentSize.height - sv.bounds.height + sv.adjustedContentInset.bottom
            if !wentToTop {
                // Not on the part of the list that is showing: start again from the top and page down.
                wentToTop = true
                if sv.contentOffset.y > minY + 1 { sv.setContentOffset(CGPoint(x: sv.contentOffset.x, y: minY), animated: false); await wait(0.7); continue }
            }
            if sv.contentOffset.y >= maxY - 1 { break }
            sv.setContentOffset(CGPoint(x: sv.contentOffset.x, y: min(maxY, sv.contentOffset.y + sv.bounds.height * 0.55)), animated: false)
            await wait(0.6)
        }
        probeLog("tap “\(label)” → NOT FOUND. On screen: " + (topController?.view).map { labels(in: $0).joined(separator: " | ") }.map { String($0.prefix(900)) }.orEmptyText)
        return false
    }
    /// Puts a screen up on top of whatever is showing (for a screen that is checked on its own).
    private static func show(_ view: some View) {
        guard let top = topController else { probeLog("show: no screen to put it on"); return }
        let vc = UIHostingController(rootView: AnyView(view))
        vc.modalPresentationStyle = .fullScreen
        top.present(vc, animated: true)
    }
    static func dismissTop() {
        guard let top = topController, top.presentingViewController != nil else { probeLog("close: nothing on top"); return }
        probeLog("close the screen on top"); top.dismiss(animated: true)
    }

    /// Goes back the way the Back button does (no hook on the screen itself).
    static func pop() {
        let windows = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
        guard let root = (windows.first(where: { $0.isKeyWindow && $0 !== window }) ?? windows.first(where: { $0 !== window }))?.rootViewController else { return }
        func find(_ vc: UIViewController) -> UINavigationController? {
            if let p = vc.presentedViewController, let n = find(p) { return n }
            for c in vc.children.reversed() { if let n = find(c) { return n } }
            if let n = vc as? UINavigationController, n.viewControllers.count > 1, n.viewIfLoaded?.window != nil { return n }
            return nil
        }
        if let n = find(root) { probeLog("pop (\(n.viewControllers.count) deep)"); n.popViewController(animated: true) } else { probeLog("pop: nothing to go back from") }
    }

    private static func run() async {
        let r = Router.shared
        // A first-run question that came up by itself would hide the buttons: put it away first.
        if topController?.presentingViewController != nil { dismissTop(); await wait(1.5) }
        let me = SyncEngine.shared.me
        let company = ((try? SyncEngine.shared.context.fetch(FetchDescriptor<AttRecord>())) ?? [])
            .filter { $0.kind == "company" && !$0.deleted && $0.company.isStaff(me) }.map { $0.company.name }.sorted().first ?? "Demo"
        switch scenario {
        case "real":
            // The paths people reported, pressed like a finger would: no hook on any screen.
            mark("settings"); r.tab = .settings; await wait(4)
            mark("tap companies"); await tap("Companies, roles & kiosk"); await wait(6)
            mark("tap company"); await tap(company); await wait(6)
            mark("back to companies"); pop(); await wait(3)
            mark("back to settings"); pop(); await wait(3)
            mark("tap my portfolio"); await tap("My portfolio"); await wait(8)
            mark("tap my file"); await tap("My file"); await wait(8)
            mark("back to portfolio"); pop(); await wait(3)
            mark("back to settings 2"); pop(); await wait(3)
            mark("hr module"); r.go(.hr); await wait(6)
            // A second window on top of a module opened from the hub: it must stay, and so must the module.
            mark("builder"); r.go(.build); await wait(5)
            mark("tap project details"); await tap("Project details & documents"); await wait(5)
            mark("tap connect"); await tap("Connect to a meeting, task, record"); await wait(6)
            mark("close connect"); dismissTop(); await wait(3)
            mark("tap create task"); await tap("Create a task from this"); await wait(3)
            mark("tap create"); await tap("Create"); await wait(5)
            mark("tap task step"); await tap("Task, "); await wait(6)
            mark("close task"); dismissTop(); await wait(3)
            mark("roster"); r.go(.roster); await wait(5)
            mark("tap add work"); await tap("Add work"); await wait(6)
            mark("close add work"); dismissTop(); await wait(3)
            // The same on a record opened on top of everything (as from a notification), with no module underneath.
            mark("module closed"); r.closeModule(); await wait(3)
            let biz = ((try? SyncEngine.shared.context.fetch(FetchDescriptor<BizRecord>())) ?? [])
                .first { !$0.deleted && $0.parentID.isEmpty && BizSpecs.spec($0.module) != nil }
            if let b = biz {
                mark("record on top"); r.openItem = Router.OpenItem(kind: "biz", module: b.module, id: b.id); await wait(5)
                mark("record connect"); await tap("Connect to a meeting, task, record"); await wait(6)
                mark("record connect closed"); dismissTop(); await wait(3)
            }
        case "file":
            mark("settings"); r.tab = .settings; await wait(4)
            mark("tap my portfolio"); await tap("My portfolio"); await wait(8)
            mark("tap my file"); await tap("My file"); await wait(10)
            mark("back to portfolio"); pop(); await wait(3)
            mark("back to settings"); pop(); await wait(3)
            // Other screens stacked on screens of the same records.
            mark("attendance"); r.go(.attendance); await wait(5)
            mark("tap members"); await tap("Members ("); await wait(6)
            mark("tap a member"); await tap("Asha Patil"); await wait(6)
            mark("back to members"); pop(); await wait(3)
            mark("back to attendance"); pop(); await wait(3)
            mark("tap leaves"); await tap("Leaves"); await wait(5)
            mark("back from leaves"); pop(); await wait(3)
            mark("hr module"); r.go(.hr); await wait(5)
            mark("tap company terms"); await tap("Company terms"); await wait(5)
            mark("back from terms"); pop(); await wait(3)
            mark("roster"); r.go(.roster); await wait(5)
            mark("tap roster person"); await tap("Meera Joshi"); await wait(6)
            mark("close roster entry"); dismissTop(); await wait(3)
        case "law":
            // Law Pro and the archive screen, as a person would open them.
            mark("legal"); r.go(.legal); await wait(5)
            mark("law pro on"); await tap("Law Pro"); await wait(4)
            mark("cause list"); await tap("Cause list & diary"); await wait(6)
            mark("back to legal"); pop(); await wait(3)
            mark("matter"); await tap("Patil"); await wait(7)
            mark("add team"); await tap("Add a team"); await wait(5)
            mark("close team"); dismissTop(); await wait(3)
            mark("back from matter"); pop(); await wait(3)
            mark("graphs"); await tap("Graphs & insights"); await wait(6)
            mark("back from graphs"); pop(); await wait(2)
            mark("settings"); r.closeModule(); r.tab = .settings; await wait(4)
            mark("manage storage"); await tap("Manage storage"); await wait(5)
            mark("archive"); await tap("Archive finished work"); await wait(7)
        case "map":
            // The office map on its own, first as for a company with no office saved (the case that froze on phones,
            // 10 Dec 2026), then with an office. Opened directly, so the walk does not depend on the way there.
            mark("map with office"); show(NavigationStack { OfficePinPicker(lat: .constant(19.0760), lon: .constant(72.8777), radius: 200) }); await wait(5)
            mark("map with office 5s"); await wait(4)
            mark("close map"); dismissTop(); await wait(2)
            // (This one asks for Location: the system's question then covers the middle of the screen.)
            mark("map no office"); show(NavigationStack { OfficePinPicker(lat: .constant(0), lon: .constant(0), radius: 200) }); await wait(4)
            mark("map no office 4s"); await wait(4)
            mark("map no office 8s"); await wait(4)
            mark("map no office 12s"); await wait(3)
            mark("close map 2"); dismissTop(); await wait(2)
        case "wonders":
            // Wonders of the World (10 Dec 2026): Home with the theme on, each of the ten scenes held on its own,
            // the whole-day preview, and the picker.
            Store.shared.setOwner(true)
            UserDefaults.standard.set(Wonders.slug, forKey: HomeScene.key)
            mark("wonders home (the look as it is)"); await wait(5)
            LookManager.shared.style = .classic               // Home screen themes show with this look
            mark("wonders home pastel breeze"); await wait(9)
            for i in 0..<Wonders.count {
                show(WonderTour(only: i)); await wait(1.2)
                mark("wonder \(i + 1) \(WonderSpecs.scenes[i].slug)"); await wait(5.5)
                mark("wonder gap"); dismissTop(); await wait(1.6)
            }
            show(WonderTour()); await wait(1.2)
            mark("wonders tour"); await wait(15)
            mark("wonder gap"); dismissTop(); await wait(2)
            show(NavigationStack { HomeScenePicker() }); await wait(1.5)
            mark("wonders picker"); await wait(6)
            mark("wonder gap"); dismissTop(); await wait(2)
        case "selftest":
            await selfTest()
        case "flood":
            await flood()
        case "tour":
            mark("chats"); r.go(.chats); await wait(4)
            if let id = UserDefaults.standard.string(forKey: "shot.team") { mark("chat"); r.show(conversation: id); await wait(5) }
            for (name, tab) in [("tasks", Router.TabID.tasks), ("attendance", .attendance), ("roster", .roster), ("hr", .hr), ("builder", .build),
                                ("finance", .finance), ("legal", .legal), ("crm", .crm), ("stock", .stock), ("views", .views), ("activity", .activity)] {
                mark(name); r.go(tab); await wait(5)
            }
            mark("chats again"); r.closeModule(); r.go(.chats); await wait(4)
            mark("settings"); r.closeModule(); r.tab = .settings; await wait(4)
            mark("companies"); await tap("Companies, roles & kiosk"); await wait(4)
            mark("company profile"); await tap(company); await wait(5)
            mark("kiosk"); await tap("Start Kiosk Pro"); await wait(6)
            mark("kiosk settings"); await tap("Kiosk settings"); await wait(7)
        default:
            mark("unknown scenario"); await wait(2)
        }
    }
}

// MARK: - Self-test: the newest logic run for real (files made, zipped, removed; a matter moved to a team), no screens.
// Every result is one line in the log: "CHECK PASS …" or "CHECK FAIL … — why".

extension Probe {
    private static func check(_ name: String, _ ok: Bool, _ detail: String = "") {
        probeLog((ok ? "CHECK PASS " : "CHECK FAIL ") + name + (detail.isEmpty ? "" : " — " + detail))
    }

    static func selfTest() async {
        let engine = SyncEngine.shared
        guard let ctx = engine.context else { check("database", false, "no store"); return }
        let fm = FileManager.default
        func rec(_ id: String) -> BizRecord? { try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == id })).first }
        func file(_ name: String, _ size: Int) -> AttachmentRef {
            let ref = AttachmentRef(id: UUID().uuidString, blob: "Bprobe" + UUID().uuidString, key: "", name: name, mime: "application/pdf", size: size, kind: "file")
            var bytes = [UInt8](repeating: 0, count: size)
            for i in bytes.indices { bytes[i] = UInt8.random(in: 0...255) }      // random: a ZIP cannot shrink it, so sizes can be checked
            try? Data(bytes).write(to: Attachments.cacheURL(ref))
            return ref
        }
        func add(_ kind: String, parent: String = "", title: String, status: String = "", date: Date? = nil, due: Date? = nil,
                 files: [AttachmentRef] = [], extra: [String: String] = [:]) -> String {
            let r = BizRecord(id: "l_probe_" + UUID().uuidString)
            var p = BizPayload(r)
            p.module = "legal"; p.kind = kind; p.parentID = parent; p.title = title; p.status = status
            p.date = date; p.due = due; p.files = files; p.extra = extra
            engine.saveBiz(p, convID: "")
            return p.id
        }
        func size(_ u: URL) -> Int { (try? u.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0 }
        func here(_ r: AttachmentRef) -> Bool { fm.fileExists(atPath: Attachments.cacheURL(r).path) }
        let day = 86400.0

        // 1. Archive finished work: what is taken, what is protected, the file that is made, what is removed.
        mark("selftest archive")
        UserDefaults.standard.set(true, forKey: LawPro.key)
        let f1 = file("Final order.pdf", 300_000), f2 = file("Shared exhibit.pdf", 120_000)
        let f3 = file("Pending draft.pdf", 80_000), f4 = file("Final order.pdf", 50_000)
        let done = add("case", title: "Probe closed matter", status: "Disposed", files: [f1, f4])
        _ = add("hearing", parent: done, title: "Final arguments", status: "Done", date: .now.addingTimeInterval(-day), files: [f2])
        let live = add("case", title: "Probe open matter", status: "Pending", files: [f3, f2])
        let hearing = add("hearing", parent: live, title: "Probe evidence", status: "Upcoming", date: .now.addingTimeInterval(day))
        let deadline = add("deadline", parent: live, title: "Probe reply due", status: "Open", due: .now.addingTimeInterval(2 * day))
        await wait(1)
        let soon = Date.now.addingTimeInterval(60)
        let found = ArchiveWork.collect(ctx: ctx, company: nil, before: soon)
        check("archive: finds the disposed matter", found.items.contains { $0.id == done })
        check("archive: leaves the pending matter alone", !found.items.contains { $0.id == live })
        check("archive: a file that pending work also uses is protected", found.keep.contains(f2.id) && found.keep.contains(f3.id) && !found.keep.contains(f1.id))
        check("archive: Personal includes a matter without a company", ArchiveWork.collect(ctx: ctx, company: "", before: soon).items.contains { $0.id == done })
        check("archive: another company's list does not", !ArchiveWork.collect(ctx: ctx, company: "attc_nobody", before: soon).items.contains { $0.id == done })
        check("archive: 'over a month ago' leaves out work finished today", !ArchiveWork.collect(ctx: ctx, company: nil, before: .now.addingTimeInterval(-30 * day)).items.contains { $0.id == done })
        let mine = found.items.filter { $0.group == "Probe closed matter" }
        check("fit: with room, everything goes in", ArchiveWork.fit(mine, keep: found.keep, budget: nil).count == mine.count && ArchiveWork.fit(mine, keep: found.keep, budget: 10_000_000).count == mine.count)
        check("fit: without room, nothing is half-taken", ArchiveWork.fit(mine, keep: found.keep, budget: 1000).isEmpty)
        do {
            let p = try ArchiveWork.plan(items: mine, name: "Probe Archive")
            check("plan: three files, two with one name kept apart", p.included.count == 3 && Set(p.plan.copies.map { $0.path.lowercased() }).count == 3, p.plan.copies.map { $0.path }.joined(separator: " | "))
            check("plan: index PDF made", p.plan.indexPDF.map { size($0) > 1500 } ?? false)
            let plan = p.plan
            let zip = try await Task.detached { try ArchiveWork.write(plan) }.value
            check("zip: made in the background and holds the files", size(zip) > 400_000, "\(size(zip)) bytes")
            let freed = ArchiveWork.free(p.included, keep: found.keep)
            check("remove: the finished matter's files are gone", !here(f1) && !here(f4))
            check("remove: protected and pending files are still here", here(f2) && here(f3))
            check("remove: space counted right", freed == 350_000, "\(freed)")
            ArchiveLog.add(.init(id: UUID().uuidString, name: "Probe Archive", date: .now, items: mine.count, files: 2, bytes: freed, fileIDs: [f1.id, f4.id]))
            check("log: knows which archive holds a removed file", ArchiveLog.home(of: f1.id)?.name == "Probe Archive" && ArchiveLog.home(of: f2.id) == nil)
            ArchiveWork.cleanWorkingCopies()
            check("working copy of the archive is cleared (or nothing is freed)", !fm.fileExists(atPath: zip.path))
        } catch { check("archive: build", false, "\(error)") }

        // 2. Law Pro: cause list, deadlines, the simple module when the switch is off.
        mark("selftest law")
        let lines = LawRead.diary(ctx: ctx, engine: engine, company: nil)
        check("diary: upcoming hearing listed", lines.contains { $0.id == hearing && !$0.isDeadline })
        check("diary: open deadline listed", lines.contains { $0.id == deadline && $0.isDeadline })
        check("diary: a finished hearing is not listed", !lines.contains { $0.purpose == "Final arguments" })
        check("diary: in date order", lines.map(\.day) == lines.map(\.day).sorted())
        check("diary: today / tomorrow / passed / later", LawRead.bucket(.now) == 1 && LawRead.bucket(.now.addingTimeInterval(day)) == 2
              && LawRead.bucket(.now.addingTimeInterval(-day)) == 0 && LawRead.bucket(.now.addingTimeInterval(30 * day)) == 4)
        let html = LawRead.html(lines, title: "Cause list")
        check("cause list: the deadline is in the table", html.contains("DEADLINE: Probe reply due"))
        let pdf = PDFMaker.make(title: "Cause list", bodyHTML: html, fileName: "Cause list", module: "Law Pro", icon: "building.columns.fill", colors: [0x232526, 0x414345])
        check("cause list: PDF made", pdf.map { size($0) > 1500 } ?? false)
        check("Law Pro on: sheet, deadlines and orders", BizSpecs.legal.kind("deadline") != nil && BizSpecs.legal.kind("order") != nil
              && (BizSpecs.legal.parent?.extras.count ?? 0) == LawPro.sheet.count)
        UserDefaults.standard.set(false, forKey: LawPro.key)
        check("Law Pro off: the simple module, hearings still work", BizSpecs.legal.kind("deadline") == nil && BizSpecs.spec("legal")?.kind("hearing") != nil)
        UserDefaults.standard.set(true, forKey: LawPro.key)

        // 3. A team on a case: the matter and everything under it move to one group chat.
        mark("selftest team")
        let people = ((try? ctx.fetch(FetchDescriptor<Contact>())) ?? []).filter { $0.userID != engine.me }
        if let mate = people.first, let m = rec(live) {
            engine.shareBizWithTeam(m, members: [mate])
            await wait(1)
            check("team: the matter is in a group chat", engine.conversation(m.convID)?.isGroup == true, m.convID)
            let kids = (try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.parentID == live && !$0.deleted }))) ?? []
            check("team: hearings and deadlines moved with it", kids.count == 2 && kids.allSatisfy { $0.convID == m.convID }, "\(kids.count) under it")
            check("team: still in my cause list", LawRead.diary(ctx: ctx, engine: engine, company: nil).contains { $0.id == hearing })
            let same = (try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.title == "Probe open matter" && !$0.deleted }))) ?? []
            check("team: one matter, not a second copy", same.count == 1, "\(same.count)")
            check("team: its files were not touched", here(f3) && rec(live)?.files.count == 2)
        } else { check("team: someone to add", false, "no contacts in the sample data") }

        // 4. Kept answers must never be stale.
        mark("selftest cache")
        let before = engine.crmCompanies().count
        let cid = engine.attCreateCompany(name: "Probe Works")
        let after = engine.crmCompanies()
        check("cache: a new company shows at once", after.contains { $0.id == cid } && after.count == before + 1, "\(before) → \(after.count)")
        check("cache: its record is found", engine.attRecord(cid)?.company.name == "Probe Works")
        let small = AttDecodeCache<Int>(limit: 10, maxBytes: 1000)
        var right = true
        for round in 0..<3 { for i in 0..<25 where small.value("k\(i)", Data("v\(i)-\(round)".utf8), { i * 100 + round }) != i * 100 + round { right = false } }
        var made = 0
        _ = small.value("k24", Data("v24-2".utf8)) { made += 1; return -1 }
        check("cache: right answers while it empties and refills itself", right && made == 0)

        // 5. A file that was moved out says where it went (needs a failed download, so it comes last and may wait).
        mark("selftest archived file")
        let outcome = await withTaskGroup(of: String.self) { g -> String in
            g.addTask { do { _ = try await Attachments.load(f1); return "it loaded" } catch Attachments.Failure.archived { return "archived" } catch { return "other error: \(error)" } }
            g.addTask { try? await Task.sleep(for: .seconds(25)); return "no answer in 25 s" }
            let first = await g.next() ?? "nothing"
            g.cancelAll()
            return first
        }
        check("opening a removed file says which archive holds it", outcome == "archived", outcome)
        mark("selftest done")
        await wait(2)
    }
}

private extension Optional where Wrapped == String {
    var orEmptyText: String { self ?? "(nothing)" }
}


// MARK: - Flood: where does the time go when a pile of changes arrives? (23 Dec 2026)

extension Probe {
    /// Sample data only. Builds piles of changes like the ones that froze real phones (attendance days with two photos
    /// inside, the same days with the photos as files, chat messages), then times each stage of taking them in
    /// separately — unlocking, reading, applying, saving — and how long the screen thread was held at a stretch.
    /// The figures go to the log as lines starting "FLOOD". Nothing is sent anywhere.
    static func flood() async {
        let eng = SyncEngine.shared
        guard let ctx = eng.context else { probeLog("FLOOD no store"); return }
        let me = eng.me
        let recs = (try? ctx.fetch(FetchDescriptor<AttRecord>())) ?? []
        guard let comp = recs.first(where: { $0.kind == "company" && !$0.deleted && $0.company.ownerID == me }) else { probeLog("FLOOD no sample company owned by me"); return }
        let members = recs.filter { $0.kind == "member" && $0.companyID == comp.id && !$0.deleted }
        guard !members.isEmpty else { probeLog("FLOOD no sample members"); return }
        let team = UserDefaults.standard.string(forKey: "shot.team") ?? ""
        probeLog("FLOOD start: company with \(members.count) people, chat \(team.isEmpty ? "none" : "ok")")

        // One block of noise made once, off the screen thread; each "photo" is a different cut of it.
        let noise: Data = await Task.detached { var g = SystemRandomNumberGenerator(); var d = Data(count: 1 << 20); d.withUnsafeMutableBytes { p in for i in stride(from: 0, to: p.count, by: 8) { p.storeBytes(of: g.next(), toByteOffset: i, as: UInt64.self) } }; return d }.value
        func photo(_ kb: Int) -> Data { let at = Int.random(in: 0..<(noise.count - kb * 1024)); return noise.subdata(in: at..<(at + kb * 1024)) }
        let attConv = team.isEmpty ? comp.company.adminConvID : team
        func ref() -> AttachmentRef? {
            let j = #"{"id":"\#(UUID().uuidString)","blob":"B\#(UUID().uuidString)","key":"a2V5a2V5a2V5a2V5a2V5a2V5a2V5a2V5a2V5a2V5a2U=","name":"punch.jpg","mime":"image/jpeg","size":50000,"kind":"image"}"#
            return try? JSONDecoder().decode(AttachmentRef.self, from: Data(j.utf8))
        }
        func days(_ n: Int, tag: String, inline: Bool) -> [Event] {
            (0..<n).map { i in
                let m = members[i % members.count]
                let day = Calendar.current.date(byAdding: .day, value: -(400 + i / members.count), to: .now) ?? .now   // far in the past: never mixes with sample days
                var d = AttEntryData()
                d.inAt = day; d.outAt = day.addingTimeInterval(8 * 3600); d.method = "photo"; d.markedBy = me
                if inline { d.photoIn = photo(50); d.photoOut = photo(50) } else { d.photoInRef = ref(); d.photoOutRef = ref() }
                let item = AttItem(id: "flood_\(tag)_\(i)", kind: "entry", companyID: comp.id, memberID: m.id, day: Att.key(day), data: AttItem.enc(d), by: me)
                return Event(id: UUID().uuidString, conv: attConv, from: me, at: .now, body: .attendance(AttPayload(items: [item], bulk: true)))
            }
        }
        func messages(_ n: Int, tag: String) -> [Event] {
            guard !team.isEmpty else { return [] }
            return (0..<n).map { i in Event(id: UUID().uuidString, conv: team, from: me, at: Date.now.addingTimeInterval(Double(-n + i)), body: .message(MessagePayload(id: "flood_\(tag)_\(UUID().uuidString)", text: "Flood test message \(i)", replyTo: nil, attachments: []))) }
        }

        // The screen thread's longest hold, measured by a ticker that should fire every 20 ms.
        final class Gap: @unchecked Sendable { var last = CFAbsoluteTimeGetCurrent(); var worst = 0.0; var over100 = 0 }
        let gap = Gap()
        let ticker = Timer.scheduledTimer(withTimeInterval: 0.02, repeats: true) { _ in
            let now = CFAbsoluteTimeGetCurrent(); let g = now - gap.last; gap.last = now
            if g > gap.worst { gap.worst = g }; if g > 0.1 { gap.over100 += 1 }
        }
        defer { ticker.invalidate() }
        func ms(_ t: Double) -> String { String(format: "%.0f ms", t * 1000) }
        func time(_ work: () -> Void) -> Double { let t = CFAbsoluteTimeGetCurrent(); work(); return CFAbsoluteTimeGetCurrent() - t }
        let key = SymmetricKey(size: .bits256)

        for (name, events, aside) in [("300 attendance days, photos INSIDE (about 100 KB each)", days(300, tag: "a", inline: true), false),
                               ("300 attendance days, photos as FILES", days(300, tag: "b", inline: false), false),
                               ("600 chat messages", messages(600, tag: "m"), false),
                               ("SIDE STORE 300 attendance days, photos INSIDE", days(300, tag: "c", inline: true), true),
                               ("SIDE STORE 300 attendance days, photos as FILES", days(300, tag: "d", inline: false), true),
                               ("SIDE STORE 600 chat messages", messages(600, tag: "s"), true)] where !events.isEmpty {
            if aside { eng.sideBegin() }
            mark("flood " + String(name.prefix(18)))
            let plain = events.compactMap { try? JSONEncoder().encode($0) }
            let bytes = plain.reduce(0) { $0 + $1.count }
            let sealed = plain.compactMap { try? ChaChaPoly.seal($0, using: key).combined }
            var opened: [Data] = []
            let tOpen = time { opened = sealed.compactMap { try? ChaChaPoly.open(ChaChaPoly.SealedBox(combined: $0), using: key) } }
            var decoded: [Event] = []
            let tRead = time { decoded = opened.compactMap { try? JSONDecoder().decode(Event.self, from: $0) } }
            // Applying, the way the app does it: 12 ms of work, then a 4 ms rest for the screen; one save at the end of each 50.
            gap.worst = 0; gap.over100 = 0; gap.last = CFAbsoluteTimeGetCurrent()
            var tApply = 0.0, tSave = 0.0, applied = 0, ignored = 0, noChat = 0, pauses = 0, next = 0, sinceSave = 0
            let wall = CFAbsoluteTimeGetCurrent()
            while next < decoded.count {
                // One stretch of about 12 ms of work, then a 4 ms rest for the screen.
                let stretch = {
                    let t0 = CFAbsoluteTimeGetCurrent()
                    while next < decoded.count, CFAbsoluteTimeGetCurrent() - t0 < 0.012 {
                        switch EventApplier(engine: eng).apply(decoded[next], local: false) {
                        case .applied: applied += 1
                        case .ignored: ignored += 1
                        case .needsConversation: noChat += 1
                        }
                        next += 1; sinceSave += 1
                    }
                }
                tApply += time { if aside { eng.side(stretch) } else { stretch() } }
                if sinceSave >= 50 { sinceSave = 0; tSave += time { if aside { eng.sideSave() } else { eng.save() } } }
                pauses += 1
                try? await Task.sleep(for: .milliseconds(4))
            }
            tSave += time { if aside { eng.sideEnd() } else { eng.save() } }
            try? await Task.sleep(for: .milliseconds(300))      // let the lists redraw
            let total = CFAbsoluteTimeGetCurrent() - wall
            // What the screen's own store can see afterwards (the side store must have handed everything over).
            let seen: Int = {
                if name.contains("chat") { return ((try? eng.context.fetch(FetchDescriptor<Message>())) ?? []).filter { $0.id.hasPrefix("flood_") }.count }
                return ((try? eng.context.fetch(FetchDescriptor<AttRecord>())) ?? []).filter { $0.id.hasPrefix("flood_") }.count
            }()
            probeLog("FLOOD \(name): \(events.count) items, \(bytes / 1024) KB · unlock \(ms(tOpen)) · read \(ms(tRead)) · apply \(ms(tApply)) (\(applied) applied, \(ignored) ignored, \(noChat) no chat) · save \(ms(tSave)) · \(pauses) pauses · start to finish \(ms(total)) · longest screen hold \(ms(gap.worst)), held over 100 ms \(gap.over100) times · on screen store now \(seen)")
            await wait(2)
        }
        // Leave the sample data as it was.
        for r in ((try? ctx.fetch(FetchDescriptor<AttRecord>())) ?? []) where r.id.hasPrefix("flood_") { ctx.delete(r) }
        for m in ((try? ctx.fetch(FetchDescriptor<Message>())) ?? []) where m.id.hasPrefix("flood_") { ctx.delete(m) }
        eng.save()
        probeLog("FLOOD done")
    }
}
