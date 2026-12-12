import Charts
import Foundation
import MachO
import MetricKit
import Network
import SwiftData
import SwiftUI
import UIKit

/// Full, graded crash reports, sent to the owner's Crash reports list (through the relay).
///
/// Grades
///  - Critical: a real crash — caught as it happens (signal / exception, with the code trail) or Apple's MetricKit report.
///  - High: iOS closed the app while it was open (frozen screen, or a kill with no crash trail).
///  - Medium: the screen froze for 5 s or more but recovered; Apple hang / CPU reports.
///  - Low: memory warnings, daily exit counts.
/// Every report carries the phone and app state (memory, battery, heat, network, storage, data sizes, sync),
/// the last 40 steps the person took, and the app's load address so the code trail can be decoded.
/// Costs almost nothing while running. Switch: Settings → "Send crash reports".
@MainActor
final class CrashReporter: NSObject, MXMetricManagerSubscriber {
    static let shared = CrashReporter()
    private let d = UserDefaults.standard
    static var enabled: Bool { UserDefaults.standard.object(forKey: "crash.send") as? Bool ?? true }

    // State the crash handlers can read without doing work while the app is dying.
    nonisolated(unsafe) static var contextText = ""
    nonisolated(unsafe) static var fatalPath = ""
    nonisolated(unsafe) static var diskFree = "?"
    nonisolated(unsafe) static var mainThread: pthread_t?
    nonisolated(unsafe) static var mainSample = ""
    private let launchedAt = Date()
    private var foregroundSince = Date()
    private var memoryWarnings = 0
    private var network = "unknown"
    private let monitor = NWPathMonitor()
    private var counts = ""
    private var countsAt = Date.distantPast

    // MARK: Launch

    /// Called first thing at launch (iTeamApp.init), before this run marks itself open.
    nonisolated static func previousRunEndedOpen() -> Bool {
        let d = UserDefaults.standard
        let was = d.bool(forKey: "crash.open")
        d.set(false, forKey: "crash.open")
        d.set(was, forKey: "crash.prevOpen")
        d.set(d.string(forKey: "crash.context"), forKey: "crash.prevContext")
        installFatalHandlers()
        return was
    }

    func start() {
        MXMetricManager.shared.add(self)
        startWatchdog()
        monitor.pathUpdateHandler = { p in
            let t = p.status != .satisfied ? "offline" : p.usesInterfaceType(.wifi) ? "Wi-Fi" : p.usesInterfaceType(.cellular) ? "mobile data" : "online"
            let full = t + (p.isConstrained ? " (Low Data)" : "")
            Task { @MainActor in CrashReporter.shared.network = full }
        }
        monitor.start(queue: .global(qos: .utility))
        UIDevice.current.isBatteryMonitoringEnabled = true
        NotificationCenter.default.addObserver(forName: UIApplication.didReceiveMemoryWarningNotification, object: nil, queue: .main) { _ in
            Task { @MainActor in
                let me = CrashReporter.shared
                me.memoryWarnings += 1
                me.crumb("⚠️ memory warning #\(me.memoryWarnings)")
                if me.memoryWarnings == 1 { me.send(grade: "Low", kind: "Memory warning", summary: "iOS warned the app it is using too much memory.", detail: "") }
            }
        }
        // Counters for "how often today".
        let today = Date.now.formatted(.iso8601.year().month().day())
        if d.string(forKey: "crash.day") != today { d.set(today, forKey: "crash.day"); d.set(0, forKey: "crash.launches"); d.set(0, forKey: "crash.kills") }
        d.set(d.integer(forKey: "crash.launches") + 1, forKey: "crash.launches")

        // 1) A real crash caught last time (with its code trail).
        if let fatal = try? String(contentsOfFile: Self.fatalPath, encoding: .utf8), !fatal.isEmpty {
            try? FileManager.default.removeItem(atPath: Self.fatalPath)
            let first = fatal.components(separatedBy: "\n").first ?? "Crash"
            d.set(d.integer(forKey: "crash.kills") + 1, forKey: "crash.kills")
            send(grade: "Critical", kind: "Crash", summary: first, detail: fatal, crumbs: d.stringArray(forKey: "crash.crumbs") ?? [],
                 at: d.object(forKey: "crash.lastAt") as? Date, useSaved: true)
        }
        // 2) Killed while open, no crash trail: frozen screen or a kill iOS doesn't announce.
        else if d.bool(forKey: "crash.prevOpen"), let crumbs = d.stringArray(forKey: "crash.crumbs") {
            let frozen = d.integer(forKey: "crash.frozenFor")
            d.set(d.integer(forKey: "crash.kills") + 1, forKey: "crash.kills")
            send(grade: "High", kind: frozen > 0 ? "Frozen, then closed by iOS" : "Closed while open",
                 summary: frozen > 0 ? "The screen was frozen for \(frozen)s when iOS closed the app."
                                     : "iOS closed the app while it was open, with no crash trail (a system kill, not a code crash).",
                 detail: frozen > 0 ? "Where the screen thread was stuck:\n" + (d.string(forKey: "crash.frozenStack") ?? "") : "",
                 crumbs: crumbs, at: d.object(forKey: "crash.lastAt") as? Date, useSaved: true)
        }
        d.set(false, forKey: "crash.prevOpen")
        d.set(0, forKey: "crash.frozenFor")
        refreshContext()
    }

    /// Foreground/background marks for the unclean-exit check.
    func setOpen(_ open: Bool) {
        d.set(open, forKey: "crash.open"); Self.foreground = open
        if open { foregroundSince = .now }
        crumb(open ? "app opened" : "app to background")
    }

    /// A trail of what the person did (screens, chats, sync), kept on the phone.
    func crumb(_ s: String) {
        var c = d.stringArray(forKey: "crash.crumbs") ?? []
        let f = DateFormatter(); f.dateFormat = "HH:mm:ss"
        c.append("\(f.string(from: .now)) \(s)")
        d.set(Array(c.suffix(40)), forKey: "crash.crumbs")
        d.set(Date.now, forKey: "crash.lastAt")
        refreshContext()
    }

    // MARK: Phone & app state

    nonisolated private static func appFootprintMB() -> Int {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let r = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) { task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count) }
        }
        return r == KERN_SUCCESS ? Int(info.phys_footprint / 1_048_576) : -1
    }

    private static var model: String {
        var sys = utsname(); uname(&sys)
        return withUnsafeBytes(of: &sys.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
    }

    /// The app's load address — needed to turn the code trail into file and line numbers.
    nonisolated static var loadAddress: String {
        guard let h = _dyld_get_image_header(0) else { return "?" }
        return String(format: "0x%lx (slide 0x%lx)", UInt(bitPattern: h), _dyld_get_image_vmaddr_slide(0))
    }

    func refreshContext() {
        let engine = SyncEngine.shared
        let dev = UIDevice.current
        let thermal: String
        switch ProcessInfo.processInfo.thermalState {
        case .nominal: thermal = "normal"
        case .fair: thermal = "warm"
        case .serious: thermal = "hot"
        case .critical: thermal = "very hot"
        @unknown default: thermal = "?"
        }
        let battery = dev.batteryLevel < 0 ? "?" : "\(Int(dev.batteryLevel * 100))%"
        let charging: String
        switch dev.batteryState {
        case .charging: charging = "charging"
        case .full: charging = "full"
        case .unplugged: charging = "on battery"
        default: charging = "?"
        }
        let disk = Self.diskFree
        // Counted at most once a minute on a separate database connection: queries on the screen's own
        // connection can make lists redraw (that fed a redraw loop).
        if Date.now.timeIntervalSince(countsAt) > 60, let container = engine.context?.container {
            countsAt = .now
            Task.detached(priority: .utility) {
                let ctx = ModelContext(container)
                let chats = (try? ctx.fetchCount(FetchDescriptor<Conversation>())) ?? -1
                let msgs = (try? ctx.fetchCount(FetchDescriptor<Message>())) ?? -1
                let out = (try? ctx.fetchCount(FetchDescriptor<OutboxItem>())) ?? -1
                let pend = (try? ctx.fetchCount(FetchDescriptor<PendingEnvelope>())) ?? -1
                let text = "chats \(chats) · messages \(msgs) · waiting to send \(out) · waiting to open \(pend)"
                await MainActor.run { CrashReporter.shared.counts = text }
            }
        }
        let up = Int(Date.now.timeIntervalSince(launchedAt))
        let fg = Int(Date.now.timeIntervalSince(foregroundSince))
        let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""
        let lines = [
            "App: \(version) (\(Admin.currentBuild)) · open \(up / 60)m \(up % 60)s, on screen \(fg / 60)m \(fg % 60)s",
            "Phone: \(Self.model) · iOS \(dev.systemVersion) · \(Locale.current.identifier) · app language \(d.string(forKey: "app.lang") ?? "system")",
            "Memory: app uses \(Self.appFootprintMB()) MB · free \(Int(os_proc_available_memory() / 1_048_576)) MB · warnings this session \(memoryWarnings)",
            "Battery: \(battery) \(charging)\(ProcessInfo.processInfo.isLowPowerModeEnabled ? " · Low Power Mode" : "") · heat \(thermal)",
            "Storage free: \(disk) · Network: \(network)",
            "Data: \(counts)",
            "Sync: \(engine.status.label) · last \(engine.lastSync?.formatted(date: .omitted, time: .standard) ?? "never")",
            "Today: \(d.integer(forKey: "crash.launches")) launches · \(d.integer(forKey: "crash.kills")) unexpected closes",
            "Load address: \(Self.loadAddress)",
            "Last redraw storm: \(d.string(forKey: "crash.storm") ?? "none")",
        ]
        Self.contextText = lines.joined(separator: "\n")
        d.set(Self.contextText, forKey: "crash.context")
    }

    // MARK: Fatal handlers (real crashes: nil unwrap, index out of range, exceptions…)

    nonisolated private static func installFatalHandlers() {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        fatalPath = dir.appendingPathComponent("last_fatal.txt").path
        contextText = UserDefaults.standard.string(forKey: "crash.context") ?? ""
        NSSetUncaughtExceptionHandler { e in
            CrashReporter.writeFatal("Exception \(e.name.rawValue): \(e.reason ?? "")", stack: e.callStackSymbols)
        }
        for s in [SIGABRT, SIGSEGV, SIGBUS, SIGILL, SIGTRAP, SIGFPE] { signal(s, crashSignalHandler) }
        mainThread = pthread_self()              // init runs on the main thread
        // (No main-thread sampling by signal: interrupting SwiftUI mid-draw to read the stack is not signal-safe
        //  and itself crashed the app — build 120, 2 Dec. The freeze report uses the last screens / breadcrumbs instead.)
    }

    nonisolated static func writeFatal(_ reason: String, stack: [String]) {
        let text = [reason, "When: \(Date())", "", "Code trail (crashed thread):", stack.joined(separator: "\n"), "",
                    "Load address: \(loadAddress)", "", "State at the last step:", contextText].joined(separator: "\n")
        try? text.write(toFile: fatalPath, atomically: false, encoding: .utf8)
    }

    // MARK: Freeze detector — tells a frozen screen apart from a real crash.

    nonisolated(unsafe) private static var beat = Date()
    nonisolated(unsafe) private static var foreground = true
    nonisolated(unsafe) private static var frozenSince: Date?
    nonisolated(unsafe) private static var sampled = false
    /// Where the screen thread was, once a second while it stays frozen (up to 6 looks per freeze).
    nonisolated(unsafe) private static var samples: [String] = []
    nonisolated(unsafe) private static var lastMemCrumb = 200
    private var watching = false

    func startWatchdog() {
        guard !watching else { return }
        watching = true
        let t = Timer(timeInterval: 0.5, repeats: true) { _ in Self.beat = Date() }
        RunLoop.main.add(t, forMode: .common)   // keeps beating while you scroll
        Timer.scheduledTimer(withTimeInterval: 20, repeats: true) { _ in Task { @MainActor in CrashReporter.shared.refreshContext() } }
        Thread.detachNewThread {
            MainThreadSampler.prepare()
            Thread.sleep(forTimeInterval: 4)
            _ = MainThreadSampler.sample()      // one look while the app is idle, so nothing is set up for the first time during a freeze
            while true {
                Thread.sleep(forTimeInterval: 1)
                // Redraw loop? (a screen redrawing dozens of times a second)
                let counts = RenderCount.drain().filter { $0.value >= 40 }.sorted { $0.value > $1.value }
                if !counts.isEmpty {
                    let text = counts.prefix(4).map { "\($0.key) \($0.value)/s" }.joined(separator: ", ")
                    let stamp = DateFormatter.localizedString(from: Date(), dateStyle: .short, timeStyle: .short)
                    UserDefaults.standard.set("🔁 redraw storm (\(stamp)): " + text, forKey: "crash.storm")
                    DispatchQueue.main.async { CrashReporter.shared.crumb("🔁 redraw storm: " + text) }
                }
                // Memory climbing fast? Leave a crumb so the next report shows what was running.
                if Int(Date().timeIntervalSince1970) % 5 == 0 {
                    let mb = Self.appFootprintMB()
                    if mb > 0 && mb - Self.lastMemCrumb >= 300 {
                        Self.lastMemCrumb = mb
                        let busy = Backup.isRunning ? " · backup running" : ""
                        DispatchQueue.main.async { CrashReporter.shared.crumb("📈 memory \(mb) MB" + busy) }
                    } else if mb > 0 && mb < Self.lastMemCrumb - 300 { Self.lastMemCrumb = mb }
                }
                if Int(Date().timeIntervalSince1970) % 60 == 0 {
                    let free = (try? URL(fileURLWithPath: NSHomeDirectory()).resourceValues(forKeys: [.volumeAvailableCapacityKey]))?.volumeAvailableCapacity
                    Self.diskFree = free.map { "\($0 / 1_073_741_824) GB" } ?? "?"
                }
                let gap = Date().timeIntervalSince(Self.beat)
                if Self.foreground && gap > 2.5 {
                    if Self.frozenSince == nil { Self.frozenSince = Self.beat; Self.sampled = false; Self.samples = [] }
                    // Where is the main thread stuck? Look once a second (it is paused for a fraction of a millisecond, no signal).
                    if Self.samples.count < 6, let line = MainThreadSampler.sample() { Self.samples.append("+\(Int(gap))s  " + line); probeLog("FROZEN +\(Int(gap))s " + line) }
                    if !Self.sampled || Self.samples.count <= 6 {
                        Self.sampled = true
                        let looks = Self.samples.isEmpty ? "" : "Screen thread, newest call first (iTeam+number is decoded with this build's symbols):\n" + Self.samples.joined(separator: "\n") + "\n\n"
                        UserDefaults.standard.set(looks + "Last steps before the freeze:\n" + (UserDefaults.standard.stringArray(forKey: "crash.crumbs") ?? []).suffix(12).joined(separator: "\n"), forKey: "crash.frozenStack")
                    }
                    UserDefaults.standard.set(Int(gap), forKey: "crash.frozenFor")   // still frozen if the app dies now
                } else if let f = Self.frozenSince {
                    Self.frozenSince = nil
                    UserDefaults.standard.set(0, forKey: "crash.frozenFor")
                    let secs = Int(Date().timeIntervalSince(f))
                    // 12 Dec 2026 (iPad reports: "froze" 385 s … 343,811 s with 0 chats): a gap of minutes or days is iOS pausing
                    // the whole app (screen locked, iPad asleep, app left open in the background), not a frozen screen.
                    // Our own beat stops too, so it looks like a freeze. Note it, don't report it.
                    let paused = secs > 120
                    DispatchQueue.main.async {
                        let me = CrashReporter.shared
                        me.crumb(paused ? "⏸ paused by iOS for \(secs)s" : "⚠️ screen froze for \(secs)s")
                        if secs >= 5 && !paused {
                            me.send(grade: "Medium", kind: "Screen froze", summary: "The screen stopped responding for \(secs)s, then recovered.",
                                    detail: "Where the screen thread was stuck:\n" + (UserDefaults.standard.string(forKey: "crash.frozenStack") ?? ""))
                        }
                    }
                }
            }
        }
    }

    // MARK: Apple's own reports (MetricKit)

    nonisolated func didReceive(_ payloads: [MXDiagnosticPayload]) {
        for p in payloads {
            let end = p.timeStampEnd
            for c in p.crashDiagnostics ?? [] {
                let sig = c.signal.map { "signal \($0)" } ?? ""
                let ex = [c.exceptionType.map { "exception \($0)" }, c.exceptionCode.map { "code \($0)" }, c.terminationReason].compactMap { $0 }.joined(separator: " · ")
                let meta = "App \(c.applicationVersion) · \(c.metaData.osVersion) · \(c.metaData.deviceType)"
                let tree = String(data: c.callStackTree.jsonRepresentation(), encoding: .utf8) ?? ""
                let summary = [sig, ex].filter { !$0.isEmpty }.joined(separator: " · ")
                Task { @MainActor in CrashReporter.shared.send(grade: "Critical", kind: "Crash (Apple report)", summary: summary, detail: meta + "\n\n" + tree, at: end) }
            }
            for h in p.hangDiagnostics ?? [] {
                let tree = String(data: h.callStackTree.jsonRepresentation(), encoding: .utf8) ?? ""
                let summary = "Hang for \(h.hangDuration.formatted())"
                Task { @MainActor in CrashReporter.shared.send(grade: "Medium", kind: "Frozen screen (Apple report)", summary: summary, detail: tree, at: end) }
            }
            for c in p.cpuExceptionDiagnostics ?? [] {
                let tree = String(data: c.callStackTree.jsonRepresentation(), encoding: .utf8) ?? ""
                let summary = "CPU \(c.totalCPUTime.formatted()) in \(c.totalSampledTime.formatted())"
                Task { @MainActor in CrashReporter.shared.send(grade: "Medium", kind: "Too much CPU (Apple report)", summary: summary, detail: tree, at: end) }
            }
        }
    }

    nonisolated func didReceive(_ payloads: [MXMetricPayload]) {
        for p in payloads {
            guard let fg = p.applicationExitMetrics?.foregroundExitData else { continue }
            let parts: [(String, Int)] = [("too much memory", fg.cumulativeMemoryResourceLimitExitCount),
                                          ("frozen (watchdog)", fg.cumulativeAppWatchdogExitCount),
                                          ("crash", fg.cumulativeAbnormalExitCount + fg.cumulativeBadAccessExitCount + fg.cumulativeIllegalInstructionExitCount)]
            let bad = parts.filter { $0.1 > 0 }
            guard !bad.isEmpty else { continue }
            let text = "While open, iOS closed the app: " + bad.map { "\($0.1)× \($0.0)" }.joined(separator: ", ")
            let end = p.timeStampEnd
            Task { @MainActor in CrashReporter.shared.send(grade: "Low", kind: "Daily exits (Apple)", summary: text, detail: "", at: end) }
        }
    }

    // MARK: Send

    /// `useSaved`: a report about the last run carries the state saved then, not now.
    func send(grade: String, kind: String, summary: String, detail: String, crumbs: [String]? = nil, at: Date? = nil, useSaved: Bool = false) {
        guard Self.enabled, !ScreenshotMode.on, !Probe.on else { return }   // sample data in the simulator: not a real report
        let engine = SyncEngine.shared
        if !useSaved { refreshContext() }
        let state = useSaved ? (d.string(forKey: "crash.prevContext") ?? "") : Self.contextText
        let fields: [String: Any] = [
            "platform": "iOS", "grade": grade, "kind": kind, "summary": String(summary.prefix(500)),
            "detail": String(detail.prefix(60_000)), "state": state,
            "crumbs": (crumbs ?? d.stringArray(forKey: "crash.crumbs") ?? []).joined(separator: "\n"),
            "app": (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "") + " (\(Admin.currentBuild))",
            "device": Self.model, "os": UIDevice.current.systemVersion,
            "user": engine.me, "name": engine.myName, "at": at ?? Date.now,
        ]
        Task.detached { try? await RelayClient.shared.pubSave("Crash", fields: fields) }
    }
}

/// C signal handler: write the crash with its code trail, then let iOS finish the crash as usual.
private func crashSignalHandler(_ sig: Int32) {
    let name: String
    switch sig {
    case SIGABRT: name = "SIGABRT (abort)"
    case SIGSEGV: name = "SIGSEGV (bad memory access)"
    case SIGBUS: name = "SIGBUS (bad memory access)"
    case SIGILL: name = "SIGILL (illegal instruction)"
    case SIGTRAP: name = "SIGTRAP (Swift error: nil unwrap, index out of range, failed check)"
    case SIGFPE: name = "SIGFPE (arithmetic)"
    default: name = "signal \(sig)"
    }
    CrashReporter.writeFatal("Crash: \(name)", stack: Thread.callStackSymbols)
    signal(sig, SIG_DFL)
    raise(sig)
}

// MARK: - Owner panel

private func gradeColor(_ g: String) -> Color {
    switch g {
    case "Critical": return .red
    case "High": return .orange
    case "Medium": return .yellow
    default: return .blue
    }
}

nonisolated func reportText(_ r: PubRecord) -> String {
    ["[\(r.value("grade") as? String ?? "?")] \(r.value("kind") as? String ?? "")",
     "Summary: \(r.value("summary") as? String ?? "")",
     "Who: \(r.value("name") as? String ?? "") (\(r.value("user") as? String ?? ""))",
     "App: \(r.value("app") as? String ?? "") · \(r.value("platform") as? String ?? "") \(r.value("os") as? String ?? "") · \(r.value("device") as? String ?? "")",
     "When: \((r.value("at") as? Date ?? r.created ?? .now).formatted())",
     "", "State:", r.value("state") as? String ?? "",
     "", "Last steps:", r.value("crumbs") as? String ?? "",
     "", "Details:", r.value("detail") as? String ?? ""].joined(separator: "\n")
}

private func lastStep(_ r: PubRecord) -> String {
    let line = (r.value("crumbs") as? String ?? "").split(separator: "\n").last.map(String.init) ?? ""
    return line.split(separator: " ", maxSplits: 1).last.map(String.init) ?? "—"
}

struct CrashReportsView: View {
    @State private var list: [PubRecord] = []
    @State private var loading = true
    @State private var denied = false
    @State private var filter = "All"
    @State private var copied = false
    @State private var copiedCount = 0
    @State private var sharing: CrashShare?
    @State private var seenSet: Set<String> = []
    @AppStorage("crash.seen") private var seenRaw = ""
    private var seen: Set<String> { seenSet }
    private func markSeen(_ id: String) {
        guard !seenSet.contains(id) else { return }
        seenSet.insert(id); seenRaw = Array(seenSet).suffix(800).joined(separator: ",")
    }
    private var newOnes: [PubRecord] { list.filter { !seen.contains($0.name) } }
    private var shown: [PubRecord] {
        list.filter { r in
            switch filter {
            case "New": return !seen.contains(r.name)
            case "iOS", "Android": return (r.value("platform") as? String) == filter
            case "All": return true
            default: return (r.value("grade") as? String ?? "High") == filter
            }
        }
    }

    var body: some View {
        let _ = RenderCount.tick("CrashReports")
        List {
            if denied {
                Section {
                    Text("Only the owner can read crash reports. Tap below once to prove it's you (Sign in with Apple).")
                    Button("Confirm I'm the owner") { Task { if await RelayClient.shared.claimOwner() { await load() } } }
                }
            }
            if !list.isEmpty {
                gradeSection
                whereSection
            }
            Section {
                Picker("Show", selection: $filter) {
                    ForEach(["All", "New", "Critical", "High", "Medium", "Low", "iOS", "Android"], id: \.self) { Text($0) }
                }
                ForEach(shown, id: \.name) { r in
                    NavigationLink { CrashDetail(r: r).onAppear { markSeen(r.name) } } label: { CrashRow(r: r, isNew: !seen.contains(r.name)) }
                }
            }
            if list.isEmpty && !loading && !denied { Text("No crash reports yet. 🎉").foregroundStyle(.secondary) }
        }
        .navigationTitle("Crash reports")
        .toolbar {
            Menu {
                Button("Copy new reports (\(newOnes.count))", systemImage: "doc.on.doc") {
                    Task {
                        let full = await fullRecords(newOnes.isEmpty ? Array(list.prefix(30)) : Array(newOnes.prefix(60)))
                        UIPasteboard.general.string = full.map(reportText).joined(separator: "\n\n==========\n\n")
                        copiedCount = full.count
                        copied = true
                    }
                }
                Button("Share new reports", systemImage: "square.and.arrow.up") {
                    // Built only when tapped (reports can be large).
                    Task {
                        let full = await fullRecords(newOnes.isEmpty ? Array(list.prefix(30)) : Array(newOnes.prefix(60)))
                        sharing = CrashShare(text: full.map(reportText).joined(separator: "\n\n==========\n\n"))
                    }
                }
                Button("Mark all as seen", systemImage: "checkmark.circle") { seenSet = Set(list.map(\.name)); seenRaw = list.map(\.name).suffix(800).joined(separator: ",") }
            } label: { Image(systemName: "ellipsis.circle") }
        }
        .alert("Copied \(copiedCount) reports — paste them to Claude.", isPresented: $copied) { Button("OK") {} }
        .sheet(item: $sharing) { t in CrashActivitySheet(items: [t.text]) }
        .overlay { if loading { ProgressView() } }
        .refreshable { await load() }
        .task { await load() }
    }

    private var gradeSection: some View {
        Section {
            HStack(spacing: 8) {
                ForEach(["Critical", "High", "Medium", "Low"], id: \.self) { g in
                    VStack(spacing: 2) {
                        Text("\(list.filter { ($0.value("grade") as? String ?? "High") == g }.count)").font(.title2.bold()).foregroundStyle(gradeColor(g))
                        Text(g).font(.caption2).foregroundStyle(.secondary)
                    }.frame(maxWidth: .infinity)
                }
            }
            LabeledContent("New (not opened)", value: "\(newOnes.count)")
        } header: { Text("Last 60 days") }
    }

    private struct DayCount: Identifiable { let id = UUID(); let day: Date; let grade: String; let n: Int }
    private var dayCounts: [DayCount] {
        let cal = Calendar.current
        let days = (0..<7).reversed().compactMap { cal.date(byAdding: .day, value: -$0, to: cal.startOfDay(for: .now)) }
        return days.flatMap { day in
            ["Critical", "High", "Medium", "Low"].map { g in
                DayCount(day: day, grade: g, n: list.filter { ($0.value("grade") as? String ?? "High") == g && cal.isDate($0.value("at") as? Date ?? $0.created ?? .distantPast, inSameDayAs: day) }.count)
            }
        }
    }

    private var daysSection: some View {
        Section("Per day (last 7)") {
            Chart(dayCounts) { c in
                BarMark(x: .value("Day", c.day, unit: .day), y: .value("Reports", c.n)).foregroundStyle(by: .value("Grade", c.grade))
            }
            .chartForegroundStyleScale(["Critical": Color.red, "High": Color.orange, "Medium": Color.yellow, "Low": Color.blue])
            .frame(height: 160)
        }
    }

    private var whereSection: some View {
        let serious = list.filter { ["Critical", "High"].contains($0.value("grade") as? String ?? "High") }
        let byStep = Dictionary(grouping: serious, by: lastStep).map { (key: $0.key, n: $0.value.count) }.sorted { $0.n > $1.n }
        let byBuild = Dictionary(grouping: list, by: { "\($0.value("platform") as? String ?? "") \($0.value("app") as? String ?? "")" }).map { (key: $0.key, n: $0.value.count) }.sorted { $0.key > $1.key }
        return Group {
            Section("Where it happened (last step before a crash)") {
                ForEach(byStep.prefix(6), id: \.key) { LabeledContent($0.key, value: "\($0.n)") }
            }
            Section("By build") {
                ForEach(byBuild.prefix(6), id: \.key) { LabeledContent($0.key, value: "\($0.n)") }
            }
        }
    }

    private func fullRecords(_ rs: [PubRecord]) async -> [PubRecord] {
        let full = await RelayClient.shared.pubQuery("Crash", limit: 500, ids: rs.map(\.name))
        let byID = Dictionary(full.map { ($0.name, $0) }, uniquingKeysWith: { a, _ in a })
        return rs.map { byID[$0.name] ?? $0 }
    }

    private func load() async {
        loading = true
        defer { loading = false }
        seenSet = Set(seenRaw.split(separator: ",").map(String.init))
        list = await RelayClient.shared.pubQuery("Crash", limit: 300,
                                                 keys: ["grade", "kind", "platform", "summary", "name", "user", "app", "os", "device", "at", "crumbs"])
        let owner = await RelayClient.shared.isOwnerOnRelay()
        denied = list.isEmpty && !owner
    }
}

private struct CrashRow: View {
    let r: PubRecord
    let isNew: Bool
    var body: some View {
        let g = r.value("grade") as? String ?? "High"
        VStack(alignment: .leading, spacing: 3) {
            HStack(spacing: 6) {
                if isNew {
                    Text("NEW").font(.caption2.bold()).foregroundStyle(.white).padding(.horizontal, 6).padding(.vertical, 2).background(.red, in: Capsule())
                }
                Text(g).font(.caption2.bold()).foregroundStyle(gradeColor(g)).padding(.horizontal, 6).padding(.vertical, 2).background(gradeColor(g).opacity(0.15), in: Capsule())
                Text("\(r.value("kind") as? String ?? "") · \(r.value("platform") as? String ?? "")").font(.headline).lineLimit(1)
            }
            Text(r.value("summary") as? String ?? "").font(.subheadline).lineLimit(2)
            Text("\(r.value("name") as? String ?? "Someone") · \(r.value("app") as? String ?? "") · \((r.value("at") as? Date ?? r.created ?? .now).formatted(date: .abbreviated, time: .shortened)) · after: \(lastStep(r))")
                .font(.caption).foregroundStyle(.secondary).lineLimit(2)
        }
    }
}

struct CrashDetail: View {
    let r: PubRecord
    @State private var text = ""
    @State private var share: CrashShare?
    var body: some View {
        ScrollView {
            // Long code trails are cut on screen; Copy / Share give the full report.
            Text(text.count > 8000 ? String(text.prefix(8000)) + "\n\n… (tap Copy for the full report)" : text)
                .font(.system(.footnote, design: .monospaced)).textSelection(.enabled).padding()
        }
        .navigationTitle(r.value("kind") as? String ?? "Report")
        .toolbar {
            Button("Copy", systemImage: "doc.on.doc") { UIPasteboard.general.string = text }
            Button("Share", systemImage: "square.and.arrow.up") { share = CrashShare(text: text) }
        }
        .sheet(item: $share) { CrashActivitySheet(items: [$0.text]) }
        .task {
            text = reportText(r)
            if let full = await RelayClient.shared.pubQuery("Crash", limit: 1, ids: [r.name]).first { text = reportText(full) }
        }
    }
}

struct CrashShare: Identifiable { let id = UUID(); let text: String }

struct CrashActivitySheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController { UIActivityViewController(activityItems: items, applicationActivities: nil) }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}


/// "Copy new crash reports" straight from the Owner panel — works even if the reports screen can't open.
enum CrashCopy {
    @MainActor static func copyNew() async -> Int {
        let seen = Set((UserDefaults.standard.string(forKey: "crash.seen") ?? "").split(separator: ",").map(String.init))
        let all = await RelayClient.shared.pubQuery("Crash", limit: 60)
        let pick = all.filter { !seen.contains($0.name) }
        let use = pick.isEmpty ? Array(all.prefix(20)) : pick
        let text = await Task.detached { use.map(reportText).joined(separator: "\n\n==========\n\n") }.value
        UIPasteboard.general.string = text.isEmpty ? "No crash reports." : text
        return use.count
    }
}
