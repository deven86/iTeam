import Foundation
import MetricKit
import SwiftUI
import UIKit

/// Crash and "app closed by itself" reports, sent to the owner's Crash reports list (through the relay).
/// - MetricKit: Apple's own crash / hang reports, handed over on the next launch.
/// - Unclean exit: if the app was open and never reached the background, iOS killed it (memory, freeze
///   or a crash) — reported at once with the last screens the person used.
/// Costs nothing while the app runs. Switch: Settings → Privacy → Send crash reports.
@MainActor
final class CrashReporter: NSObject, MXMetricManagerSubscriber {
    static let shared = CrashReporter()
    private let d = UserDefaults.standard

    static var enabled: Bool { UserDefaults.standard.object(forKey: "crash.send") as? Bool ?? true }

    /// Read at the very start of launch (iTeamApp.init), before this run marks itself open.
    nonisolated static func previousRunEndedOpen() -> Bool {
        let d = UserDefaults.standard
        let was = d.bool(forKey: "crash.open")
        d.set(false, forKey: "crash.open")
        d.set(was, forKey: "crash.prevOpen")
        return was
    }

    func start() {
        MXMetricManager.shared.add(self)
        startWatchdog()
        // The previous run was open (foreground) and never reached the background: iOS killed it.
        if d.bool(forKey: "crash.prevOpen"), let crumbs = d.stringArray(forKey: "crash.crumbs") {
            let mem = d.integer(forKey: "crash.memMB")
            let frozen = d.integer(forKey: "crash.frozenFor")
            send(kind: frozen > 0 ? "Frozen, then closed by iOS" : "Closed unexpectedly",
                 summary: frozen > 0 ? "The screen was frozen for \(frozen)s when iOS closed the app." : "The app was open and was closed by iOS (crash or too much memory) — the screen was not frozen.",
                 detail: "Memory free at last step: \(mem) MB", crumbs: crumbs, at: d.object(forKey: "crash.lastAt") as? Date)
            d.set(0, forKey: "crash.frozenFor")
        }
        d.set(false, forKey: "crash.prevOpen")
    }

    /// Foreground/background marks for the unclean-exit check.
    func setOpen(_ open: Bool) { d.set(open, forKey: "crash.open"); Self.foreground = open }

    // MARK: Freeze detector — tells "frozen screen killed by iOS" apart from a real crash.
    nonisolated(unsafe) private static var beat = Date()
    nonisolated(unsafe) private static var foreground = true
    nonisolated(unsafe) private static var frozenSince: Date?
    private var watching = false

    func startWatchdog() {
        guard !watching else { return }
        watching = true
        Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { _ in Self.beat = Date() }
        Thread.detachNewThread {
            while true {
                Thread.sleep(forTimeInterval: 1)
                let gap = Date().timeIntervalSince(Self.beat)
                let d = UserDefaults.standard
                if Self.foreground && gap > 3 {
                    if Self.frozenSince == nil { Self.frozenSince = Self.beat }
                    d.set(Int(gap), forKey: "crash.frozenFor")   // still frozen if the app dies now
                } else if let f = Self.frozenSince {
                    Self.frozenSince = nil
                    d.set(0, forKey: "crash.frozenFor")
                    let secs = Int(Date().timeIntervalSince(f))
                    DispatchQueue.main.async { CrashReporter.shared.crumb("⚠️ screen froze for \(secs)s") }
                }
            }
        }
    }

    /// A short trail of what the person did (screens, chats), kept on the phone.
    func crumb(_ s: String) {
        var c = d.stringArray(forKey: "crash.crumbs") ?? []
        let f = DateFormatter(); f.dateFormat = "HH:mm:ss"
        c.append("\(f.string(from: .now)) \(s)")
        d.set(Array(c.suffix(25)), forKey: "crash.crumbs")
        d.set(Date.now, forKey: "crash.lastAt")
        d.set(Int(os_proc_available_memory() / 1_048_576), forKey: "crash.memMB")
    }

    // MARK: MetricKit

    nonisolated func didReceive(_ payloads: [MXDiagnosticPayload]) {
        for p in payloads {
            for c in p.crashDiagnostics ?? [] {
                let sig = c.signal.map { "signal \($0)" } ?? ""
                let ex = [c.exceptionType.map { "exception \($0)" }, c.exceptionCode.map { "code \($0)" }, c.terminationReason].compactMap { $0 }.joined(separator: " · ")
                let tree = String(data: c.callStackTree.jsonRepresentation(), encoding: .utf8) ?? ""
                Task { @MainActor in self.send(kind: "Crash", summary: [sig, ex].filter { !$0.isEmpty }.joined(separator: " · "), detail: tree, crumbs: [], at: p.timeStampEnd) }
            }
            for h in p.hangDiagnostics ?? [] {
                let tree = String(data: h.callStackTree.jsonRepresentation(), encoding: .utf8) ?? ""
                Task { @MainActor in self.send(kind: "Frozen screen", summary: "Hang for \(h.hangDuration.formatted())", detail: tree, crumbs: [], at: p.timeStampEnd) }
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
            let text = bad.map { "\($0.1)× \($0.0)" }.joined(separator: ", ")
            Task { @MainActor in self.send(kind: "Daily exits", summary: "While open, iOS closed the app: " + text, detail: "", crumbs: [], at: p.timeStampEnd) }
        }
    }

    // MARK: Send

    func send(kind: String, summary: String, detail: String, crumbs: [String], at: Date?) {
        guard Self.enabled else { return }
        let engine = SyncEngine.shared
        var sys = utsname(); uname(&sys)
        let model = withUnsafeBytes(of: &sys.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
        let fields: [String: Any] = [
            "platform": "iOS", "kind": kind, "summary": String(summary.prefix(500)),
            "detail": String(detail.prefix(60_000)), "crumbs": crumbs.joined(separator: "\n"),
            "app": (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "") + " (\(Admin.currentBuild))",
            "device": model, "os": UIDevice.current.systemVersion,
            "user": engine.me, "name": engine.myName, "at": at ?? Date.now,
        ]
        Task.detached { try? await RelayClient.shared.pubSave("Crash", fields: fields) }
    }
}

// MARK: Owner panel list

struct CrashReportsView: View {
    @State private var list: [PubRecord] = []
    @State private var loading = true
    @State private var denied = false
    @State private var filter = "All"
    @AppStorage("crash.seen") private var seenRaw = ""
    private var seen: Set<String> { Set(seenRaw.split(separator: ",").map(String.init)) }
    private func markSeen(_ id: String) { if !seen.contains(id) { seenRaw = (Array(seen) + [id]).suffix(800).joined(separator: ",") } }

    var body: some View {
        List {
            if denied {
                Section {
                    Text("Only the owner can read crash reports. Tap below once to prove it's you (Sign in with Apple).")
                    Button("Confirm I'm the owner") { Task { await claim() } }
                }
            }
            if !list.isEmpty {
                Section {
                    let kinds = Dictionary(grouping: list, by: { $0.value("kind") as? String ?? "?" })
                    ForEach(kinds.keys.sorted(), id: \.self) { k in LabeledContent(k, value: "\(kinds[k]?.count ?? 0)") }
                } header: { Text("Last 60 days · \(list.filter { !seen.contains($0.name) }.count) new") }
                Button("Mark all as seen") { seenRaw = list.map(\.name).suffix(800).joined(separator: ",") }
                Picker("Show", selection: $filter) { ForEach(["All", "iOS", "Android"], id: \.self) { Text($0) } }.pickerStyle(.segmented)
            }
            ForEach(list.filter { filter == "All" || ($0.value("platform") as? String) == filter }, id: \.name) { r in
                NavigationLink { CrashDetail(r: r).onAppear { markSeen(r.name) } } label: {
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 6) {
                            if !seen.contains(r.name) {
                                Text("NEW").font(.caption2.bold()).foregroundStyle(.white).padding(.horizontal, 6).padding(.vertical, 2).background(.red, in: Capsule())
                            }
                            Text("\(r.value("kind") as? String ?? "") · \(r.value("platform") as? String ?? "")").font(.headline)
                        }
                        Text(r.value("summary") as? String ?? "").font(.subheadline).lineLimit(2)
                        Text("\(r.value("name") as? String ?? "Someone") · \(r.value("app") as? String ?? "") · \((r.value("at") as? Date ?? r.created ?? .now).formatted(date: .abbreviated, time: .shortened))")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            if list.isEmpty && !loading && !denied { Text("No crash reports yet. 🎉").foregroundStyle(.secondary) }
        }
        .navigationTitle("Crash reports")
        .overlay { if loading { ProgressView() } }
        .refreshable { await load() }
        .task { await load() }
    }

    private func load() async {
        loading = true; defer { loading = false }
        list = await RelayClient.shared.pubQuery("Crash", limit: 500)
        let owner = await RelayClient.shared.isOwnerOnRelay()
        denied = list.isEmpty && !owner
    }

    private func claim() async {
        if await RelayClient.shared.claimOwner() { await load() }
    }
}

struct CrashDetail: View {
    let r: PubRecord
    var text: String {
        ["Kind: \(r.value("kind") as? String ?? "")", "Summary: \(r.value("summary") as? String ?? "")",
         "Who: \(r.value("name") as? String ?? "") (\(r.value("user") as? String ?? ""))",
         "App: \(r.value("app") as? String ?? "") · \(r.value("platform") as? String ?? "") \(r.value("os") as? String ?? "") · \(r.value("device") as? String ?? "")",
         "When: \((r.value("at") as? Date ?? r.created ?? .now).formatted())",
         "", "Last steps:", r.value("crumbs") as? String ?? "", "", "Details:", r.value("detail") as? String ?? ""].joined(separator: "\n")
    }
    var body: some View {
        ScrollView { Text(text).font(.system(.footnote, design: .monospaced)).textSelection(.enabled).padding() }
            .navigationTitle(r.value("kind") as? String ?? "Report")
            .toolbar { ShareLink(item: text) }
    }
}
