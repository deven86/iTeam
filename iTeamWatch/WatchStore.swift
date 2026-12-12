import Foundation
import SwiftUI
import WatchConnectivity
import WatchKit

/// The watch side: keeps the latest snapshot from the iPhone (also saved, so the app opens instantly)
/// and sends decisions back. When the iPhone isn't reachable, actions are queued and sent when it is.
@MainActor
final class WatchStore: NSObject, ObservableObject {
    static let shared = WatchStore()
    @Published var snap = WSnapshot()
    @Published var toast: String?
    @Published var busy = false
    @Published var phoneNear = false
    @Published var hasData = false

    private let cacheKey = "watch.snap"

    func start() {
        // App Store screenshots only (launched with -uiScreenshots): a sample day, nothing is sent anywhere.
        if ProcessInfo.processInfo.arguments.contains("-uiScreenshots") {
            let now = Date.now
            var x = WSnapshot()
            x.name = "Devendra"
            x.approvals = [WApproval(id: "a1", module: "finance", title: "Cement — 40 bags", detail: "Stock · Site office", amount: "₹ 16,400", company: "Jondhale Builders"),
                           WApproval(id: "a2", module: "leave", title: "Leave — Asha K.", detail: "2 days · 15–16 Dec", company: "Jondhale Builders")]
            x.tasks = [WTask(id: "t1", title: "Site visit — Dombivli", due: now.addingTimeInterval(7200)), WTask(id: "t2", title: "Send BOQ to client", due: now.addingTimeInterval(-3600), overdue: true)]
            x.meetings = [WMeeting(id: "m1", title: "Team review", start: now.addingTimeInterval(5400), end: now.addingTimeInterval(9000))]
            x.chats = [WChat(id: "c1", title: "Asha Kulkarni", preview: "Marked it done — “Site visit”", at: now, unread: 2),
                       WChat(id: "c2", title: "Site team", preview: "Delivery reached the gate", at: now, unread: 1, group: true)]
            x.punches = [WPunch(id: "p1", company: "Jondhale Builders", state: "in", inAt: Calendar.current.date(bySettingHour: 9, minute: 12, second: 0, of: now))]
            snap = x; hasData = true; phoneNear = true
            return
        }
        if let d = UserDefaults.standard.data(forKey: cacheKey), let s = WCodec.decode(WSnapshot.self, d) { snap = s; hasData = true }
        guard WCSession.isSupported() else { return }
        WCSession.default.delegate = self
        WCSession.default.activate()
    }

    func apply(_ data: Data?) {
        guard let data, let s = WCodec.decode(WSnapshot.self, data) else { return }
        // Urgent tap: a new approval or an overdue task since the last update.
        let newApprovals = Set(s.approvals.map(\.id)).subtracting(snap.approvals.map(\.id))
        let newOverdue = Set(s.tasks.filter(\.overdue).map(\.id)).subtracting(snap.tasks.filter(\.overdue).map(\.id))
        if hasData && (!newApprovals.isEmpty || !newOverdue.isEmpty) && UserDefaults.standard.object(forKey: "watch.urgentTap") as? Bool ?? true {
            WKInterfaceDevice.current().play(.notification)
        }
        snap = s; hasData = true
        UserDefaults.standard.set(data, forKey: cacheKey)
    }

    func refresh() {
        Task { _ = await send([WCmd.key: WCmd.refresh], quiet: true) }
    }

    /// Sends a command. Returns the phone's reply, or nil when it was queued / failed.
    @discardableResult
    func send(_ msg: [String: Any], quiet: Bool = false, queueIfAway: Bool = true) async -> [String: Any]? {
        let s = WCSession.default
        guard s.activationState == .activated else { show("Connecting to your iPhone…"); return nil }
        guard s.isReachable else {
            if queueIfAway && msg[WCmd.key] as? String != WCmd.refresh && msg[WCmd.key] as? String != WCmd.messages {
                s.transferUserInfo(msg)
                show("Saved — sent when your iPhone is near")
                WKInterfaceDevice.current().play(.directionUp)
            } else if !quiet { show("iPhone not reachable") }
            return nil
        }
        busy = true
        defer { busy = false }
        let box = Box(value: msg)
        let reply: [String: Any]? = await withCheckedContinuation { (cont: CheckedContinuation<Box?, Never>) in
            s.sendMessage(box.value, replyHandler: { r in cont.resume(returning: Box(value: r)) },
                          errorHandler: { _ in cont.resume(returning: nil) })
        }?.value
        guard let reply else { if !quiet { show("Couldn't reach your iPhone") }; return nil }
        apply(reply["snap"] as? Data)
        if let m = reply["msg"] as? String, !quiet {
            show(m)
            WKInterfaceDevice.current().play((reply["ok"] as? Bool) == false ? .failure : .success)
        }
        return reply
    }

    func show(_ s: String) {
        withAnimation { toast = s }
        Task { @MainActor in
            try? await Task.sleep(for: .seconds(2.5))
            withAnimation { if toast == s { toast = nil } }
        }
    }

    // Quick local updates so the list reacts at once (the phone's snapshot follows).
    func drop(approval id: String) { snap.approvals.removeAll { $0.id == id } }
    func drop(task id: String) { snap.tasks.removeAll { $0.id == id } }

    struct Box: @unchecked Sendable { let value: [String: Any] }
}

extension WatchStore: WCSessionDelegate {
    nonisolated func session(_ session: WCSession, activationDidCompleteWith activationState: WCSessionActivationState, error: Error?) {
        let ctx = Box(value: session.receivedApplicationContext)
        let near = session.isReachable
        Task { @MainActor in
            WatchStore.shared.phoneNear = near
            WatchStore.shared.apply(ctx.value["snap"] as? Data)
            WatchStore.shared.refresh()
        }
    }
    nonisolated func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) {
        let ctx = Box(value: applicationContext)
        Task { @MainActor in WatchStore.shared.apply(ctx.value["snap"] as? Data) }
    }
    nonisolated func sessionReachabilityDidChange(_ session: WCSession) {
        let near = session.isReachable
        Task { @MainActor in
            WatchStore.shared.phoneNear = near
            if near { WatchStore.shared.refresh() }
        }
    }
}
