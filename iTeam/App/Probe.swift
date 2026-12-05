import SwiftUI
import SwiftData
import UIKit

// Simulator check run only (launch argument -probe, always together with -uiScreenshots sample data).
// The app walks through screens by itself; the build machine takes pictures from outside. Nothing here runs on a
// real phone: every hook below is skipped unless the app was started with -probe.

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
    static func fire(_ name: String) { NotificationCenter.default.post(name: Notification.Name("probe." + name), object: nil) }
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
            if depth > 70 || seen > 8000 { return nil }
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

    /// "plain": only the hooks on the Settings list work, so the screens being checked are exactly as people get them.
    static var plain: Bool { scenario == "plain" }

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
        switch scenario {
        case "portfolio":
            // The path reported as freezing: Settings → Companies → a company → back → back → My portfolio → My file.
            mark("settings"); r.tab = .settings; await wait(4)
            mark("companies"); fire("settings.companies"); await wait(4)
            mark("company profile"); fire("companies.first"); await wait(5)
            mark("back to companies"); pop(); await wait(3)
            mark("back to settings"); pop(); await wait(3)
            mark("my portfolio"); fire("settings.portfolio"); await wait(7)
            mark("my file"); fire("portfolio.file"); await wait(8)
            mark("hr module"); r.go(.hr); await wait(6)
        case "real":
            // Pressed like a finger would: no hook on any screen, the app exactly as people get it.
            let me = SyncEngine.shared.me
            let company = ((try? SyncEngine.shared.context.fetch(FetchDescriptor<AttRecord>())) ?? [])
                .filter { $0.kind == "company" && !$0.deleted && $0.company.isStaff(me) }.map { $0.company.name }.sorted().first ?? "Demo"
            mark("settings"); r.tab = .settings; await wait(4)
            mark("tap companies"); await tap("Companies, roles & kiosk"); await wait(6)
            mark("tap company"); await tap(company); await wait(6)
            mark("back to companies"); pop(); await wait(3)
            mark("back to settings"); pop(); await wait(3)
            mark("tap my portfolio"); await tap("My portfolio"); await wait(8)
            mark("tap my file"); await tap("My file"); await wait(8)
            mark("back to portfolio"); pop(); await wait(3)
            mark("back to settings 2"); pop(); await wait(3)
            mark("builder"); r.go(.build); await wait(5)
            mark("tap project details"); await tap("Project details & documents"); await wait(5)
            mark("tap connect"); await tap("Connect to a meeting, task, record"); await wait(6)
            mark("close connect"); dismissTop(); await wait(3)
            mark("tap create task"); await tap("Create a task from this"); await wait(3)
            mark("tap create"); await tap("Create"); await wait(4)
            mark("tap task step"); await tap("Task, "); await wait(6)
            mark("close task"); dismissTop(); await wait(3)
            mark("roster"); r.go(.roster); await wait(5)
            mark("tap add work"); await tap("Add work"); await wait(6)
            mark("close add work"); dismissTop(); await wait(3)
        case "plain":
            // The same screens with no hook on them at all: each is opened from the Settings list and closed with Back.
            mark("settings"); r.tab = .settings; await wait(4)
            mark("companies"); fire("settings.companies"); await wait(6)
            mark("back from companies"); pop(); await wait(3)
            mark("company profile"); fire("settings.profile"); await wait(6)
            mark("back from profile"); pop(); await wait(3)
            mark("my portfolio"); fire("settings.portfolio"); await wait(8)
            mark("back from portfolio"); pop(); await wait(3)
            mark("my file"); fire("settings.file"); await wait(8)
            mark("back from file"); pop(); await wait(3)
            mark("my portfolio again"); fire("settings.portfolio"); await wait(6)
        case "nested":
            // A second sheet on top of a module opened from the hub: it must stay open, and the module must stay behind it.
            mark("roster"); r.go(.roster); await wait(5)
            mark("roster add work"); fire("roster.add"); await wait(6)
            mark("roster add closed"); fire("roster.close"); await wait(3)
            mark("builder"); r.go(.build); await wait(5)
            mark("builder record"); fire("build.detail"); await wait(5)
            mark("trail connect"); fire("trail.pick"); await wait(6)
            mark("trail connect closed"); fire("trail.close"); await wait(3)
            mark("trail new task"); fire("trail.task"); await wait(4)
            mark("trail open step"); fire("trail.open"); await wait(6)
            mark("trail step closed"); fire("trail.close"); await wait(3)
            // The same on a record opened on top of everything (as from a notification).
            let biz = ((try? SyncEngine.shared.context.fetch(FetchDescriptor<BizRecord>())) ?? [])
                .first { !$0.deleted && $0.parentID.isEmpty && BizSpecs.spec($0.module) != nil }
            mark("module closed"); pop(); r.closeModule(); await wait(3)
            if let b = biz {
                mark("record on top"); r.openItem = Router.OpenItem(kind: "biz", module: b.module, id: b.id); await wait(5)
                mark("record connect"); fire("trail.pick"); await wait(6)
                mark("record connect closed"); fire("trail.close"); await wait(3)
            } else { mark("no record"); await wait(2) }
        case "tour":
            mark("chats"); r.go(.chats); await wait(4)
            if let id = UserDefaults.standard.string(forKey: "shot.team") { mark("chat"); r.show(conversation: id); await wait(5) }
            for (name, tab) in [("tasks", Router.TabID.tasks), ("attendance", .attendance), ("roster", .roster), ("hr", .hr), ("builder", .build),
                                ("finance", .finance), ("views", .views), ("hub", .hub)] {
                mark(name); r.go(tab); await wait(4)
            }
            mark("settings"); r.closeModule(); r.tab = .settings; await wait(4)
            mark("companies"); if !(await tap("Companies, roles & kiosk")) { fire("settings.companies") }; await wait(4)
            mark("company profile"); if !(await tap("Demo Traders")) { fire("companies.first") }; await wait(5)
            mark("kiosk"); if !(await tap("Start Kiosk Pro")) { fire("profile.kiosk") }; await wait(7)
        default:
            mark("unknown scenario"); await wait(2)
        }
    }
}

extension View {
    /// Simulator check run only: lets the walk-through press something on this screen.
    func probe(_ name: String, _ action: @escaping () -> Void) -> some View { modifier(ProbeTap(name: name, action: action)) }
    /// Simulator check run only: lets the walk-through open the next screen from here.
    func probePush<D: View>(_ name: String, @ViewBuilder _ dest: @escaping () -> D) -> some View { modifier(ProbePush(name: name, dest: dest)) }
}

private struct ProbeTap: ViewModifier {
    let name: String
    let action: () -> Void
    func body(content: Content) -> some View {
        if Probe.on && !Probe.plain {
            content.onReceive(NotificationCenter.default.publisher(for: Notification.Name("probe." + name))) { _ in probeLog("fire " + name); action() }
        } else { content }
    }
}

private struct ProbePush<D: View>: ViewModifier {
    let name: String
    let dest: () -> D
    @State private var open = false
    func body(content: Content) -> some View {
        if Probe.on && (!Probe.plain || name.hasPrefix("settings.")) {
            content
                .navigationDestination(isPresented: $open) { dest() }
                .onReceive(NotificationCenter.default.publisher(for: Notification.Name("probe." + name))) { _ in probeLog("push " + name); open = true }
        } else { content }
    }
}

/// The first Builder record, for the walk-through.
struct ProbeBuildFirst: View {
    @Query(sort: \BuildRecord.createdAt) private var recs: [BuildRecord]
    var body: some View {
        if let r = recs.first(where: { $0.kind == "project" && !$0.deleted }) ?? recs.first(where: { !$0.deleted }) { BuildDetail(r: r) }
        else { Text("No Builder record") }
    }
}

/// My own file in the sample company that employs me, and the first company's profile, for the walk-through.
struct ProbeMyFile: View {
    var body: some View { HREmployeeView(companyID: "attc_probe_emp", memberID: "attm_probe_me", staff: false) }
}
struct ProbeFirstCompany: View {
    @Query(filter: #Predicate<AttRecord> { $0.kind == "company" && !$0.deleted }) private var companies: [AttRecord]
    @EnvironmentObject var engine: SyncEngine
    var body: some View {
        if let c = companies.first(where: { $0.company.isStaff(engine.me) }) ?? companies.first { CompanyProfileView(companyID: c.id) } else { Text("No company") }
    }
}

private extension Optional where Wrapped == String {
    var orEmptyText: String { self ?? "(nothing)" }
}
