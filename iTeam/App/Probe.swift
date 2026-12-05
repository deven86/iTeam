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

    private static func run() async {
        let r = Router.shared
        switch scenario {
        case "portfolio":
            // The path reported as freezing: Settings → Companies → a company → back → back → My portfolio → My file.
            mark("settings"); r.tab = .settings; await wait(4)
            mark("companies"); fire("settings.companies"); await wait(4)
            mark("company profile"); fire("companies.first"); await wait(5)
            mark("back to companies"); fire("profile.back"); await wait(3)
            mark("back to settings"); fire("companies.back"); await wait(3)
            mark("my portfolio"); fire("settings.portfolio"); await wait(7)
            mark("my file"); fire("portfolio.file"); await wait(8)
            mark("hr module"); r.go(.hr); await wait(6)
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
            if let m = (try? SyncEngine.shared.context.fetch(FetchDescriptor<Meeting>()))?.first {
                mark("meeting on top"); r.openItem = Router.OpenItem(kind: "meeting", module: "", id: m.id); await wait(5)
                mark("meeting connect"); fire("trail.pick"); await wait(6)
                mark("meeting connect closed"); fire("trail.close"); await wait(3)
            } else { mark("no meeting"); await wait(2) }
        case "tour":
            mark("chats"); r.go(.chats); await wait(4)
            if let id = UserDefaults.standard.string(forKey: "shot.team") { mark("chat"); r.show(conversation: id); await wait(5) }
            for (name, tab) in [("tasks", Router.TabID.tasks), ("attendance", .attendance), ("roster", .roster), ("hr", .hr), ("builder", .build),
                                ("finance", .finance), ("views", .views), ("hub", .hub)] {
                mark(name); r.go(tab); await wait(4)
            }
            mark("settings"); r.closeModule(); r.tab = .settings; await wait(4)
            mark("companies"); fire("settings.companies"); await wait(3)
            mark("company profile"); fire("companies.first"); await wait(4)
            mark("kiosk"); fire("profile.kiosk"); await wait(6)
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
    /// Simulator check run only: lets the walk-through go back from this screen.
    func probePop(_ name: String) -> some View { modifier(ProbePop(name: name)) }
}

private struct ProbeTap: ViewModifier {
    let name: String
    let action: () -> Void
    func body(content: Content) -> some View {
        if Probe.on {
            content.onReceive(NotificationCenter.default.publisher(for: Notification.Name("probe." + name))) { _ in probeLog("fire " + name); action() }
        } else { content }
    }
}

private struct ProbePush<D: View>: ViewModifier {
    let name: String
    let dest: () -> D
    @State private var open = false
    func body(content: Content) -> some View {
        if Probe.on {
            content
                .navigationDestination(isPresented: $open) { dest() }
                .onReceive(NotificationCenter.default.publisher(for: Notification.Name("probe." + name))) { _ in probeLog("push " + name); open = true }
        } else { content }
    }
}

private struct ProbePop: ViewModifier {
    let name: String
    @Environment(\.dismiss) private var dismiss
    func body(content: Content) -> some View {
        if Probe.on {
            content.onReceive(NotificationCenter.default.publisher(for: Notification.Name("probe." + name))) { _ in probeLog("pop " + name); dismiss() }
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
