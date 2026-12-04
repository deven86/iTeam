import SwiftData
import SwiftUI
import UserNotifications

// MARK: - 📣 Grievances / complaints and feedback, per company
//
// Filed from the kiosk or the company profile. Each company keeps its own list; it reaches the owner and admins only
// (make the Grievance / complaint officer an admin so they receive them). Same on Android (record kind "voice").

/// The form: used in the kiosk (name pre-filled) and in the company profile.
struct VoiceFileView: View {
    let company: AttRecord
    let type: String
    var name: String = ""
    var userID: String = ""
    var via: String = "app"
    var onDone: (String) -> Void = { _ in }
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var about = AttVoiceData.topics[0]
    @State private var rating = 5
    @State private var anonymous = false

    var body: some View {
        NavigationStack {
            Form {
                if type == "feedback" {
                    Section("How was it?") {
                        HStack {
                            ForEach(1...5, id: \.self) { i in
                                Button { rating = i; Haptics.tap() } label: { Image(systemName: i <= rating ? "star.fill" : "star").font(.title).foregroundStyle(.yellow) }
                                    .buttonStyle(.plain)
                            }
                        }
                    }
                } else {
                    Section("About") { Picker("About", selection: $about) { ForEach(AttVoiceData.topics, id: \.self) { Text($0) } } }
                }
                Section(type == "feedback" ? "Your feedback" : "What happened, and what would fix it") {
                    TextEditor(text: $text).frame(minHeight: 120)
                }
                Section { Toggle("Don't show my name", isOn: $anonymous) } footer: {
                    Text("It goes only to the owner and admins of \(company.company.name).")
                }
            }
            .navigationTitle(type == "feedback" ? "Give feedback" : "File a grievance / complaint")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Send") {
                        engine.voiceFile(company: company, type: type, text: text.trimmingCharacters(in: .whitespacesAndNewlines),
                                         about: type == "feedback" ? "" : about, rating: type == "feedback" ? rating : nil,
                                         name: anonymous ? "" : name, userID: anonymous ? "" : userID, via: via)
                        Haptics.success()
                        dismiss()
                        onDone(type == "feedback" ? "Thank you — feedback sent" : "Grievance filed — the company will look into it")
                    }
                    .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }
}

/// In the company profile: buttons to file, and (for owner and admins) the company's own list.
struct VoiceSection: View {
    let company: AttRecord
    @EnvironmentObject var engine: SyncEngine
    @Query private var items: [AttRecord]
    @State private var filing: String?
    @State private var open: AttRecord?

    init(company: AttRecord) {
        self.company = company
        let cid = company.id
        _items = Query(filter: #Predicate<AttRecord> { $0.companyID == cid && !$0.deleted && $0.kind == "voice" }, sort: \AttRecord.createdAt, order: .reverse)
    }

    var body: some View {
        let staff = company.company.isStaff(engine.me)
        Section {
            Button { filing = "grievance" } label: { Label("File a grievance / complaint", systemImage: "exclamationmark.bubble") }
            Button { filing = "feedback" } label: { Label("Give feedback", systemImage: "star.bubble") }
            if staff {
                let openCount = items.filter { $0.voice.type != "feedback" && ["Open", "Under review"].contains($0.status) }.count
                let stars = items.compactMap { $0.voice.rating }
                if !items.isEmpty {
                    Text("\(openCount) open grievance\(openCount == 1 ? "" : "s")" + (stars.isEmpty ? "" : " · feedback \(String(format: "%.1f", Double(stars.reduce(0, +)) / Double(stars.count)))★ from \(stars.count)"))
                        .font(.caption).foregroundStyle(.secondary)
                }
                ForEach(items.prefix(30)) { r in
                    Button { open = r } label: { VoiceRow(r: r) }
                }
            }
        } header: { Text("Grievances & feedback") } footer: {
            Text(staff ? "Only the owner and admins see these. Make your Grievance / complaint officer an admin in Attendance so they receive them too." : "It goes only to the owner and admins.")
        }
        .sheet(item: Binding(get: { filing.map(VoiceKind.init) }, set: { filing = $0?.id })) { k in
            VoiceFileView(company: company, type: k.id, name: engine.myName, userID: engine.me)
        }
        .sheet(item: $open) { r in VoiceDetailView(r: r) }
    }
}

private struct VoiceKind: Identifiable { let id: String }

private struct VoiceRow: View {
    let r: AttRecord
    var body: some View {
        let v = r.voice
        HStack(alignment: .top) {
            Image(systemName: v.type == "feedback" ? "star.bubble.fill" : "exclamationmark.bubble.fill").foregroundStyle(v.type == "feedback" ? .yellow : .red)
            VStack(alignment: .leading, spacing: 2) {
                Text(v.text).lineLimit(2).foregroundStyle(Color.primary)
                Text([v.label, v.rating.map { "\($0)★" } ?? v.about, v.name.isEmpty ? "Anonymous" : v.name, r.createdAt.formatted(date: .abbreviated, time: .omitted), v.type == "feedback" ? "" : r.status]
                    .filter { !$0.isEmpty }.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
            }
        }
    }
}

private struct VoiceDetailView: View {
    let r: AttRecord
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var status = "Open"
    @State private var reply = ""

    var body: some View {
        let v = r.voice
        NavigationStack {
            Form {
                Section(v.label) {
                    Text(v.text)
                    LabeledContent("From", value: v.name.isEmpty ? "Anonymous" : v.name)
                    if let s = v.rating { LabeledContent("Rating", value: String(repeating: "★", count: s)) }
                    if !v.about.isEmpty { LabeledContent("About", value: v.about) }
                    LabeledContent("Filed", value: r.createdAt.formatted(date: .abbreviated, time: .shortened) + (v.via == "kiosk" ? " · kiosk" : ""))
                    if !v.handledBy.isEmpty { LabeledContent("Handled by", value: v.handledBy) }
                }
                Section("Action taken") {
                    Picker("Status", selection: $status) { ForEach(AttVoiceData.statuses, id: \.self) { Text($0) } }
                    TextField("Reply / resolution", text: $reply, axis: .vertical).lineLimit(3...8)
                }
            }
            .navigationTitle(v.label)
            .navigationBarTitleDisplayMode(.inline)
            .onAppear { status = AttVoiceData.statuses.contains(r.status) ? r.status : "Open"; reply = v.reply }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Save") { engine.voiceUpdate(r, status: status, reply: reply); Haptics.success(); dismiss() } }
            }
        }
    }
}

// MARK: - 🌅 Daily digest
//
// One morning notification with what needs attention across my companies. No server: it is prepared on the phone
// each time the app is used and shown the next morning at 8:00. Switch it off in Settings → Notifications.

@MainActor
enum DailyDigest {
    static let key = "digest.daily"
    static var on: Bool { UserDefaults.standard.object(forKey: key) as? Bool ?? true }

    static func lines(_ engine: SyncEngine) -> [String] {
        guard let ctx = engine.context else { return [] }
        let me = engine.me
        var out: [String] = []
        let companies = ((try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? []).filter { $0.company.isStaff(me) }
        let ids = Set(companies.map(\.id))
        let reqs = ((try? ctx.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.kind == "req" && !$0.deleted }))) ?? []).filter(ReqFlow.isOpen)
        let stuck = reqs.filter { ReqFlow.waitingDays($0) >= 2 }.count
        let mine = reqs.filter { engine.reqOwner($0) == me }.count
        if mine > 0 { out.append("\(mine) requirement step\(mine == 1 ? "" : "s") waiting for you") }
        if stuck > 0 { out.append("\(stuck) requirement\(stuck == 1 ? "" : "s") stuck 2+ days") }
        let mats = (try? ctx.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.kind == "material" && !$0.deleted }))) ?? []
        let risky = mats.filter { engine.stockRisk($0) != .ok && engine.stockOpenReq($0) == nil }
        let done = risky.filter { engine.stockRisk($0) == .finished }.count
        if done > 0 { out.append("\(done) stock item\(done == 1 ? "" : "s") finished — buy now") }
        if risky.count - done > 0 { out.append("\(risky.count - done) stock item\(risky.count - done == 1 ? "" : "s") about to finish") }
        let fin = (try? ctx.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { !$0.deleted && ($0.status == "due" || $0.status == "pending") }))) ?? []
        let approvals = fin.filter { $0.status == "pending" }.count
        let soon = Date.now.addingTimeInterval(2 * 86400)
        let due = fin.filter { $0.status == "due" && $0.date <= soon }
        if approvals > 0 { out.append("\(approvals) payment approval\(approvals == 1 ? "" : "s") pending") }
        if !due.isEmpty { out.append("\(due.count) payment\(due.count == 1 ? "" : "s") due (\(Fin.money(due.reduce(0) { $0 + $1.amount })))") }
        let voices = ((try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "voice" && !$0.deleted && $0.status == "Open" }))) ?? [])
            .filter { ids.contains($0.companyID) && $0.voice.type != "feedback" }.count
        if voices > 0 { out.append("\(voices) open grievance\(voices == 1 ? "" : "s")") }
        let leaves = ((try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "leave" && !$0.deleted && $0.status == "pending" }))) ?? []).filter { ids.contains($0.companyID) }.count
        if leaves > 0 { out.append("\(leaves) leave request\(leaves == 1 ? "" : "s") to decide") }
        let cal = Calendar.current
        let tomorrow = cal.startOfDay(for: .now.addingTimeInterval(86400)), after = tomorrow.addingTimeInterval(86400)
        let hearings = ((try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { !$0.deleted && $0.module == "legal" && $0.kind == "hearing" && $0.status == "Upcoming" }))) ?? [])
            .filter { ($0.date ?? .distantPast) >= tomorrow && ($0.date ?? .distantPast) < after }.count
        if hearings > 0 { out.append("\(hearings) hearing\(hearings == 1 ? "" : "s") today") }
        return out
    }

    /// Call when the app goes to the background: prepares tomorrow morning's digest (or removes it when switched off).
    static func update(_ engine: SyncEngine) {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [key])
        guard on else { return }
        let l = lines(engine)
        guard !l.isEmpty else { return }
        let c = UNMutableNotificationContent()
        c.title = "Your day on iTeam"
        c.body = l.joined(separator: " · ")
        c.sound = .default
        var dc = Calendar.current.dateComponents([.year, .month, .day], from: .now.addingTimeInterval(86400))
        dc.hour = 8; dc.minute = 0
        center.add(UNNotificationRequest(identifier: key, content: c, trigger: UNCalendarNotificationTrigger(dateMatching: dc, repeats: false)))
    }
}
