import SwiftUI
import SwiftData
import CoreData
import UIKit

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

    private static func wait(_ s: Double) async { try? await Task.sleep(for: .seconds(s)) }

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

private extension Optional where Wrapped == String {
    var orEmptyText: String { self ?? "(nothing)" }
}
