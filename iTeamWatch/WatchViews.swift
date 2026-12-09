import SwiftUI
import WatchKit

@main
struct iTeamWatchApp: App {
    @StateObject private var store = WatchStore.shared
    @Environment(\.scenePhase) private var phase

    init() { WatchStore.shared.start() }

    var body: some Scene {
        WindowGroup {
            WatchHome()
                .environmentObject(store)
                .onChange(of: phase) { _, p in if p == .active { store.refresh() } }
        }
    }
}

// MARK: - Home

struct WatchHome: View {
    @EnvironmentObject var store: WatchStore

    var body: some View {
        NavigationStack {
            List {
                if !store.hasData {
                    Section {
                        Label("Open iTeam on your iPhone once to connect.", systemImage: "iphone")
                            .font(.footnote)
                    }
                }
                Section {
                    NavigationLink { ApprovalsList() } label: {
                        HomeTile(icon: "checkmark.seal.fill", color: .green, title: "Approvals",
                                 value: store.snap.approvals.isEmpty ? "All clear" : "\(store.snap.approvals.count) waiting",
                                 badge: store.snap.approvals.count)
                    }
                }
                if !store.snap.punches.isEmpty {
                    Section("Attendance") {
                        ForEach(store.snap.punches) { p in PunchRow(p: p) }
                    }
                }
                if let duties = store.snap.duties, !duties.isEmpty {
                    Section("My duty today") { ForEach(duties) { d in DutyRow(d: d) } }
                }
                if let doses = store.snap.doses, !doses.isEmpty {
                    Section("Medicines") { ForEach(doses) { d in DoseRow(d: d) } }
                }
                if let who = store.snap.whoIn, !who.isEmpty {
                    Section("Who's in now") {
                        ForEach(who) { w in NavigationLink { WhoInView(w: w) } label: { WhoInRow(w: w) } }
                    }
                }
                if let h = store.snap.hearings, !h.isEmpty {
                    Section("Court today") { ForEach(h) { x in HearingRow(h: x) } }
                }
                if let c = store.snap.calls, !c.isEmpty {
                    Section("Calls to make") { ForEach(c) { x in CallRow(c: x) } }
                }
                if let d = store.snap.dues, !d.isEmpty {
                    Section("Bills due") { ForEach(d) { x in DueRow(d: x) } }
                }
                Section {
                    NavigationLink { SpeakView() } label: {
                        HomeTile(icon: "mic.fill", color: .pink, title: "Speak", value: "Task · expense · need · note", badge: 0)
                    }
                    NavigationLink { TodayList() } label: {
                        HomeTile(icon: "sun.max.fill", color: .orange, title: "Today",
                                 value: todayText, badge: store.snap.tasks.filter(\.overdue).count)
                    }
                    NavigationLink { ChatsList() } label: {
                        HomeTile(icon: "bubble.left.and.bubble.right.fill", color: .blue, title: "Chats",
                                 value: unreadText, badge: store.snap.chats.reduce(0) { $0 + $1.unread })
                    }
                }
                if store.snap.safety == true {
                    Section {
                        Button { Task { await store.send([WCmd.key: WCmd.safe]) } } label: {
                            Label("I'm safe", systemImage: "checkmark.shield.fill").frame(maxWidth: .infinity)
                        }
                        .tint(.green).buttonStyle(.borderedProminent)
                    }
                }
                Section {
                    NavigationLink { WatchSettings() } label: { Label("Settings", systemImage: "gearshape").font(.footnote) }
                    Button { store.refresh() } label: {
                        Label(store.busy ? "Updating…" : "Updated " + store.snap.at.formatted(.relative(presentation: .named)), systemImage: "arrow.clockwise")
                            .font(.footnote)
                    }
                    if !store.phoneNear {
                        Label("iPhone not near — actions are saved and sent later", systemImage: "iphone.slash").font(.footnote).foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle("iTeam")
            .overlay(alignment: .bottom) { ToastView() }
        }
    }

    private var todayText: String {
        let t = store.snap.tasks.count, m = store.snap.meetings.count
        if t == 0 && m == 0 { return "Nothing due" }
        return [t > 0 ? "\(t) task\(t == 1 ? "" : "s")" : "", m > 0 ? "\(m) meeting\(m == 1 ? "" : "s")" : ""].filter { !$0.isEmpty }.joined(separator: " · ")
    }
    private var unreadText: String {
        let n = store.snap.chats.reduce(0) { $0 + $1.unread }
        return n == 0 ? "No new messages" : "\(n) unread"
    }
}

struct HomeTile: View {
    let icon: String, color: Color, title: String, value: String, badge: Int
    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: icon).font(.title3).foregroundStyle(color).frame(width: 28)
            VStack(alignment: .leading, spacing: 1) {
                Text(title).font(.headline)
                Text(value).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength: 0)
            if badge > 0 {
                Text("\(badge)").font(.caption2.bold()).padding(.horizontal, 6).padding(.vertical, 2)
                    .background(Color.red, in: Capsule()).foregroundStyle(.white)
            }
        }
    }
}

struct ToastView: View {
    @EnvironmentObject var store: WatchStore
    var body: some View {
        if let t = store.toast {
            Text(t).font(.footnote.weight(.semibold)).multilineTextAlignment(.center)
                .padding(.horizontal, 10).padding(.vertical, 6)
                .background(.ultraThinMaterial, in: Capsule())
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .padding(.bottom, 4)
        }
    }
}

// MARK: - Attendance

struct PunchRow: View {
    let p: WPunch
    @EnvironmentObject var store: WatchStore
    @State private var confirm = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(p.company).font(.headline).lineLimit(1)
            Text(status).font(.caption2).foregroundStyle(.secondary)
            if p.state != "done" {
                if p.why.isEmpty {
                    Button { confirm = true } label: {
                        Label(p.state == "in" ? "Punch out" : "Punch in", systemImage: p.state == "in" ? "arrow.left.circle.fill" : "arrow.right.circle.fill")
                            .frame(maxWidth: .infinity)
                    }
                    .tint(p.state == "in" ? .orange : .green)
                    .buttonStyle(.borderedProminent)
                } else {
                    Label(p.why, systemImage: "iphone").font(.caption2).foregroundStyle(.secondary)
                }
            }
        }
        .padding(.vertical, 2)
        .confirmationDialog(p.state == "in" ? "Punch out now?" : "Punch in now?", isPresented: $confirm) {
            Button(p.state == "in" ? "Punch out" : "Punch in") {
                Task { await store.send([WCmd.key: WCmd.punch, "id": p.id], queueIfAway: false) }
            }
        }
    }

    private var status: String {
        switch p.state {
        case "in": return "In since " + (p.inAt?.formatted(date: .omitted, time: .shortened) ?? "")
        case "done": return "Done · " + [p.inAt, p.outAt].compactMap { $0?.formatted(date: .omitted, time: .shortened) }.joined(separator: " – ")
        default: return "Not punched in today"
        }
    }
}

// MARK: - Approvals

struct ApprovalsList: View {
    @EnvironmentObject var store: WatchStore
    var body: some View {
        List {
            if store.snap.approvals.isEmpty {
                VStack(spacing: 6) {
                    Image(systemName: "checkmark.seal").font(.largeTitle).foregroundStyle(.green)
                    Text("Nothing waiting on you").font(.footnote)
                }
                .frame(maxWidth: .infinity)
            }
            ForEach(store.snap.approvals) { a in
                NavigationLink { ApprovalDetail(a: a) } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(a.title).font(.headline).lineLimit(2)
                        HStack(spacing: 4) {
                            Text(a.module)
                            if !a.amount.isEmpty && !hideAmounts { Text("· " + a.amount) }
                        }
                        .font(.caption2).foregroundStyle(.secondary)
                        if a.waitingDays > 0 {
                            Text(a.waitingDays == 1 ? "Waiting 1 day" : "Waiting \(a.waitingDays) days").font(.caption2.bold()).foregroundStyle(.red)
                        }
                    }
                }
            }
        }
        .navigationTitle("Approvals")
        .overlay(alignment: .bottom) { ToastView() }
    }
}

struct ApprovalDetail: View {
    let a: WApproval
    @EnvironmentObject var store: WatchStore
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 8) {
                Text(a.module.uppercased()).font(.caption2.bold()).foregroundStyle(.secondary)
                Text(a.title).font(.headline)
                if !a.amount.isEmpty && !hideAmounts { Text(a.amount).font(.title3.bold()) }
                Text(a.detail).font(.footnote)
                if !a.company.isEmpty { Text(a.company).font(.caption2).foregroundStyle(.secondary) }
                if a.quick {
                    Button {
                        Task {
                            store.drop(approval: a.id)
                            await store.send([WCmd.key: WCmd.approve, "id": a.id])
                            dismiss()
                        }
                    } label: { Label(a.approveTitle, systemImage: "checkmark").frame(maxWidth: .infinity) }
                    .tint(.green)
                    .buttonStyle(.borderedProminent)
                    .handGestureShortcut(.primaryAction)   // Double Tap approves
                } else {
                    Label("Needs details — open it on your iPhone", systemImage: "iphone").font(.caption2).foregroundStyle(.secondary)
                }
                if a.canReject {
                    NavigationLink { RejectView(a: a) } label: { Label(a.rejectTitle, systemImage: "xmark").frame(maxWidth: .infinity) }
                        .tint(.red)
                }
            }
        }
        .navigationTitle(a.module)
        .overlay(alignment: .bottom) { ToastView() }
    }
}

struct RejectView: View {
    let a: WApproval
    @EnvironmentObject var store: WatchStore
    @Environment(\.dismiss) private var dismiss
    @State private var reason = ""
    private let quick = ["Not now", "Need more details", "Over budget", "Please call me"]

    var body: some View {
        List {
            Section("Reason") {
                TextField("Speak or scribble", text: $reason)
                ForEach(quick, id: \.self) { q in Button(q) { send(q) } }
            }
            Button(a.rejectTitle, role: .destructive) { send(reason) }
        }
        .navigationTitle(a.rejectTitle)
    }

    private func send(_ r: String) {
        Task {
            store.drop(approval: a.id)
            await store.send([WCmd.key: WCmd.reject, "id": a.id, "text": r])
            dismiss()
        }
    }
}

// MARK: - Today

struct TodayList: View {
    @EnvironmentObject var store: WatchStore
    var body: some View {
        List {
            if !store.snap.meetings.isEmpty {
                Section("Meetings") {
                    ForEach(store.snap.meetings) { m in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(m.title).font(.headline).lineLimit(2)
                            Text(m.start.formatted(date: .omitted, time: .shortened) + " – " + m.end.formatted(date: .omitted, time: .shortened))
                                .font(.caption2).foregroundStyle(.secondary)
                            if !m.place.isEmpty { Text(m.place).font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
                            if !m.chat.isEmpty && m.end > .now {
                                NavigationLink { LateView(m: m) } label: { Label("Running late", systemImage: "clock.badge.exclamationmark").font(.caption) }
                            }
                        }
                    }
                }
            }
            Section("My tasks") {
                if store.snap.tasks.isEmpty { Text("Nothing due today").font(.footnote).foregroundStyle(.secondary) }
                ForEach(store.snap.tasks) { t in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(t.title).font(.headline).lineLimit(3)
                        if let d = t.due {
                            Text((t.overdue ? "Overdue · " : "Due ") + d.formatted(date: .abbreviated, time: .shortened))
                                .font(.caption2).foregroundStyle(t.overdue ? .red : .secondary)
                        }
                        Button {
                            Task { store.drop(task: t.id); await store.send([WCmd.key: WCmd.done, "id": t.id]) }
                        } label: { Label("Done", systemImage: "checkmark.circle.fill").frame(maxWidth: .infinity) }
                        .tint(.green)
                    }
                }
            }
        }
        .navigationTitle("Today")
        .overlay(alignment: .bottom) { ToastView() }
    }
}

// MARK: - Chats

struct ChatsList: View {
    @EnvironmentObject var store: WatchStore
    var body: some View {
        List {
            if store.snap.chats.isEmpty { Text("No chats yet").font(.footnote).foregroundStyle(.secondary) }
            ForEach(store.snap.chats) { c in
                NavigationLink { ChatView(chat: c) } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack {
                            Text(c.title).font(.headline).lineLimit(1)
                            Spacer(minLength: 0)
                            if c.unread > 0 {
                                Text("\(c.unread)").font(.caption2.bold()).padding(.horizontal, 5).background(Color.blue, in: Capsule())
                            }
                        }
                        Text(c.preview).font(.caption2).foregroundStyle(.secondary).lineLimit(2)
                    }
                }
            }
        }
        .navigationTitle("Chats")
    }
}

struct ChatView: View {
    let chat: WChat
    @EnvironmentObject var store: WatchStore
    @State private var msgs: [WMessage] = []
    @State private var text = ""
    @State private var loaded = false
    private let quick = ["👍", "OK", "On my way", "Call you later", "Done ✅"]

    var body: some View {
        ScrollViewReader { proxy in
            List {
                if !loaded { ProgressView() }
                ForEach(msgs) { m in
                    VStack(alignment: m.mine ? .trailing : .leading, spacing: 1) {
                        if chat.group && !m.mine && !m.sender.isEmpty { Text(m.sender).font(.caption2.bold()).foregroundStyle(.secondary) }
                        Text(m.text).font(.footnote)
                            .padding(6)
                            .background(m.mine ? Color.blue.opacity(0.35) : Color.gray.opacity(0.25), in: RoundedRectangle(cornerRadius: 10))
                    }
                    .frame(maxWidth: .infinity, alignment: m.mine ? .trailing : .leading)
                    .listRowBackground(Color.clear)
                    .id(m.id)
                }
                Section {
                    TextField("Reply", text: $text).onSubmit { send(text) }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack { ForEach(quick, id: \.self) { q in Button(q) { send(q) }.buttonStyle(.bordered) } }
                    }
                }
                .id("reply")
            }
            .onAppear { load(proxy) }
        }
        .navigationTitle(chat.title)
        .overlay(alignment: .bottom) { ToastView() }
    }

    private func load(_ proxy: ScrollViewProxy) {
        Task {
            let r = await store.send([WCmd.key: WCmd.messages, "id": chat.id], quiet: true)
            if let list = WCodec.decode([WMessage].self, r?["msgs"] as? Data) { msgs = list }
            loaded = true
            proxy.scrollTo("reply", anchor: .bottom)
        }
    }

    private func send(_ t: String) {
        let s = t.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !s.isEmpty else { return }
        text = ""
        msgs.append(WMessage(id: UUID().uuidString, mine: true, sender: "You", text: s, at: .now))
        Task { await store.send([WCmd.key: WCmd.reply, "id": chat.id, "text": s]) }
    }
}


// MARK: - Duty, medicines, who's in

struct DutyRow: View {
    let d: WDuty
    @EnvironmentObject var store: WatchStore
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(d.title).font(.headline).lineLimit(2)
            Text([d.time, d.spot].filter { !$0.isEmpty }.joined(separator: " · ")).font(.caption2).foregroundStyle(.secondary)
            switch d.status {
            case "waiting":
                Button { Task { await store.send([WCmd.key: WCmd.duty, "id": d.id, "text": "accept"]) } } label: { Label("Accept", systemImage: "hand.thumbsup.fill").frame(maxWidth: .infinity) }
                    .tint(.blue).buttonStyle(.borderedProminent)
            case "done":
                Label("Done", systemImage: "checkmark.circle.fill").font(.caption).foregroundStyle(.green)
            default:
                Button { Task { await store.send([WCmd.key: WCmd.duty, "id": d.id, "text": "done"]) } } label: { Label("Mark done", systemImage: "checkmark").frame(maxWidth: .infinity) }
                    .tint(.green).buttonStyle(.borderedProminent)
            }
        }
    }
}

struct DoseRow: View {
    let d: WDose
    @EnvironmentObject var store: WatchStore
    @State private var gone = false
    var body: some View {
        if !gone {
            VStack(alignment: .leading, spacing: 4) {
                Text(d.name).font(.headline).lineLimit(2)
                Text("\(d.who) · \(d.at.formatted(date: .omitted, time: .shortened))").font(.caption2).foregroundStyle(d.at < .now ? .orange : .secondary)
                HStack {
                    Button("Taken") { send(true) }.tint(.green).buttonStyle(.borderedProminent)
                    Button("Skip") { send(false) }
                }
                .font(.caption)
            }
        }
    }
    private func send(_ taken: Bool) {
        gone = true
        Task { await store.send([WCmd.key: WCmd.dose, "id": d.id, "med": d.med, "profile": d.profile, "at": d.at.timeIntervalSince1970, "text": taken ? "taken" : "skip"]) }
    }
}

struct WhoInRow: View {
    let w: WWhoIn
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(w.company).font(.headline).lineLimit(1)
            Text("\(w.present) of \(w.total) in").font(.title3.bold())
            if !w.late.isEmpty || !w.missing.isEmpty {
                Text("\(w.late.count) late · \(w.missing.count) not in").font(.caption2).foregroundStyle(.orange)
            }
        }
    }
}

struct WhoInView: View {
    let w: WWhoIn
    var body: some View {
        List {
            Section("Late") { if w.late.isEmpty { Text("No one").foregroundStyle(.secondary) }; ForEach(w.late, id: \.self) { Text($0) } }
            Section("Not in yet") { if w.missing.isEmpty { Text("Everyone is in").foregroundStyle(.secondary) }; ForEach(w.missing, id: \.self) { Text($0) } }
        }
        .navigationTitle(w.company)
    }
}


// MARK: - Round 2: speak, late, court, calls, bills, settings

/// Money shown on the wrist can be hidden (wrist visible to others).
var hideAmounts: Bool { UserDefaults.standard.bool(forKey: "watch.hideAmounts") }

struct SpeakView: View {
    @EnvironmentObject var store: WatchStore
    @State private var kind = "task"
    @State private var text = ""
    private let kinds: [(String, String, String, String)] = [
        ("task", "Task", "checklist", "e.g. Ask Rahul to send site photos by 5 pm"),
        ("expense", "Expense", "indianrupeesign.circle", "e.g. 500 fuel Sharma Builders"),
        ("requirement", "Need", "shippingbox", "e.g. 50 bags cement urgent"),
        ("note", "Note to self", "note.text", "Anything to remember"),
    ]
    var body: some View {
        List {
            Section {
                Picker("Type", selection: $kind) { ForEach(kinds, id: \.0) { k in Label(k.1, systemImage: k.2).tag(k.0) } }
            }
            Section {
                TextField("Tap, then speak", text: $text, axis: .vertical)
                Text(kinds.first { $0.0 == kind }?.3 ?? "").font(.caption2).foregroundStyle(.secondary)
            }
            Section {
                Button {
                    let t = text; text = ""
                    Task { await store.send([WCmd.key: WCmd.voice, "id": kind, "text": t]) }
                } label: { Label("Save", systemImage: "paperplane.fill").frame(maxWidth: .infinity) }
                .tint(.pink).buttonStyle(.borderedProminent)
                .disabled(text.trimmingCharacters(in: .whitespaces).isEmpty)
            }
        }
        .navigationTitle("Speak")
        .overlay(alignment: .bottom) { ToastView() }
    }
}

struct LateView: View {
    let m: WMeeting
    @EnvironmentObject var store: WatchStore
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        List {
            Section(m.title) {
                ForEach(["5", "10", "15", "30"], id: \.self) { n in
                    Button("\(n) min late") {
                        Task { await store.send([WCmd.key: WCmd.late, "id": m.id, "text": n]); dismiss() }
                    }
                }
            }
        }
        .navigationTitle("Running late")
    }
}

struct HearingRow: View {
    let h: WItem
    @EnvironmentObject var store: WatchStore
    @State private var gone = false
    @State private var next = Calendar.current.date(byAdding: .day, value: 14, to: .now) ?? .now
    var body: some View {
        if !gone {
            VStack(alignment: .leading, spacing: 4) {
                Text(h.title).font(.headline).lineLimit(2)
                Text([h.when.map { $0.formatted(date: .omitted, time: .shortened) } ?? "", h.detail].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption2).foregroundStyle(.secondary).lineLimit(3)
                HStack {
                    Button("Done") { gone = true; Task { await store.send([WCmd.key: WCmd.hearing, "id": h.id]) } }
                        .tint(.green).buttonStyle(.borderedProminent)
                    NavigationLink("Next date") { NextDateView(h: h, gone: $gone) }
                }
                .font(.caption)
            }
        }
    }
}

struct NextDateView: View {
    let h: WItem
    @Binding var gone: Bool
    @EnvironmentObject var store: WatchStore
    @Environment(\.dismiss) private var dismiss
    @State private var days = 14
    var body: some View {
        List {
            Section("Adjourned to") {
                Stepper(value: $days, in: 1...365) {
                    Text((Calendar.current.date(byAdding: .day, value: days, to: .now) ?? .now).formatted(date: .abbreviated, time: .omitted))
                }
            }
            Button("Save next date") {
                let d = Calendar.current.date(byAdding: .day, value: days, to: Calendar.current.startOfDay(for: .now).addingTimeInterval(11 * 3600)) ?? .now
                gone = true
                Task { await store.send([WCmd.key: WCmd.hearing, "id": h.id, "at": d.timeIntervalSince1970]); dismiss() }
            }
            .tint(.orange).buttonStyle(.borderedProminent)
        }
        .navigationTitle(h.title)
    }
}

struct CallRow: View {
    let c: WItem
    @EnvironmentObject var store: WatchStore
    @State private var gone = false
    var body: some View {
        if !gone {
            VStack(alignment: .leading, spacing: 4) {
                Text(c.title).font(.headline).lineLimit(2)
                if !c.detail.isEmpty { Text(c.detail).font(.caption2).foregroundStyle(.secondary).lineLimit(2) }
                if !c.phone.isEmpty, let url = URL(string: "tel:" + c.phone.filter { $0.isNumber || $0 == "+" }) {
                    Link(destination: url) { Label("Call", systemImage: "phone.fill").frame(maxWidth: .infinity) }
                        .tint(.green)
                }
                HStack {
                    Button("Done") { gone = true; Task { await store.send([WCmd.key: WCmd.call, "id": c.id, "text": "done"]) } }
                    Button("In 1 hr") { gone = true; Task { await store.send([WCmd.key: WCmd.call, "id": c.id, "text": "later"]) } }
                }
                .font(.caption)
            }
        }
    }
}

struct DueRow: View {
    let d: WItem
    @EnvironmentObject var store: WatchStore
    @State private var gone = false
    var body: some View {
        if !gone {
            VStack(alignment: .leading, spacing: 4) {
                Text(d.title).font(.headline).lineLimit(2)
                Text([hideAmounts || d.amount.isEmpty ? "" : d.amount, d.detail].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption2).foregroundStyle(d.detail == "Overdue" ? .red : .secondary)
                Button { gone = true; Task { await store.send([WCmd.key: WCmd.due, "id": d.id]) } } label: {
                    Label("Mark paid", systemImage: "checkmark").frame(maxWidth: .infinity)
                }
                .tint(.green).buttonStyle(.borderedProminent).font(.caption)
            }
        }
    }
}

struct WatchSettings: View {
    @AppStorage("watch.hideAmounts") private var hide = false
    @AppStorage("watch.urgentTap") private var tap = true
    var body: some View {
        List {
            Toggle("Hide amounts", isOn: $hide)
            Toggle("Tap me for new approvals and overdue tasks", isOn: $tap)
            Text("Voice entry uses watch dictation. Safety contacts, stores and companies are set on your iPhone.")
                .font(.caption2).foregroundStyle(.secondary)
        }
        .navigationTitle("Settings")
    }
}
