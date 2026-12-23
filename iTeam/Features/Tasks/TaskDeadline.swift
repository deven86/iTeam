import SwiftUI
import SwiftData

// MARK: - Deadline, missed-deadline reasons and the owner's review (23 Dec 2026)
//
// A task's due date is its deadline. Not finished by then: the task turns red, its owner is told to extend the
// deadline or take action, and every assignee has to say why. Finished after the deadline: no badge point, and the
// task says so. The owner reviews the reasons and decides: extend the deadline, accept the reason, or not accept it.

struct TaskLate: Codable, Equatable {
    struct Cause: Codable, Equatable { var text: String; var at: Date }
    /// user id → the reason they gave.
    var causes: [String: Cause] = [:]
    /// "", "extended", "accepted", "rejected"
    var action = ""
    var note = ""
    var by = ""
    var at: Date? = nil
}

struct TaskLatePayload: Codable {
    var taskID: String
    /// "cause" (an assignee's reason) or "action" (the owner's decision)
    var kind: String
    var text: String
    var action: String? = nil
    var newDue: Date? = nil
}

extension TaskItem {
    var late: TaskLate {
        get { lateRaw.isEmpty ? TaskLate() : ((try? JSONDecoder().decode(TaskLate.self, from: Data(lateRaw.utf8))) ?? TaskLate()) }
        set { lateRaw = (try? JSONEncoder().encode(newValue)).flatMap { String(data: $0, encoding: .utf8) } ?? "" }
    }
    /// Still open after its deadline, or finished after it.
    var missedDeadline: Bool {
        guard let due = dueAt else { return false }
        return isDone ? (completedAt ?? .now) > due : due < .now
    }
    /// Finished, but after the deadline: no badge point.
    var noPoint: Bool { isDone && missedDeadline }
    /// The people who owe a reason: the assignees, or the creator of a task with nobody assigned.
    var answerable: [String] { assignees.isEmpty ? [createdBy] : assignees }
    /// A reason counts for the deadline it was given after (a new deadline missed again needs a new reason).
    func cause(of user: String) -> TaskLate.Cause? {
        guard let due = dueAt, let c = late.causes[user], c.at >= due else { return nil }
        return c
    }
    func owesCause(_ user: String) -> Bool { missedDeadline && answerable.contains(user) && cause(of: user) == nil }
    /// The owner's decision on this missed deadline, if made.
    var review: TaskLate? {
        guard let due = dueAt else { return nil }
        let l = late
        guard !l.action.isEmpty, let at = l.at, at >= due else { return nil }
        return l
    }
    var awaitsReview: Bool { missedDeadline && review == nil }
    static func actionTitle(_ a: String) -> String {
        switch a { case "extended": "Deadline extended"; case "accepted": "Reason accepted"; case "rejected": "Reason not accepted"; default: "" }
    }
}

@MainActor
extension SyncEngine {
    /// An assignee's reason for missing the deadline.
    func taskCause(_ t: TaskItem, text: String) {
        let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        sendLate(t, TaskLatePayload(taskID: t.id, kind: "cause", text: text), preview: "🔴 Reason for the missed deadline: \(t.title)")
    }
    /// The owner's decision. `newDue` only with "extended".
    func taskReview(_ t: TaskItem, action: String, note: String, newDue: Date? = nil) {
        guard t.createdBy == me else { return }
        sendLate(t, TaskLatePayload(taskID: t.id, kind: "action", text: note.trimmingCharacters(in: .whitespacesAndNewlines), action: action, newDue: newDue),
                 preview: "🔴 \(TaskItem.actionTitle(action)): \(t.title)")
    }
    private func sendLate(_ t: TaskItem, _ p: TaskLatePayload, preview: String) {
        if let convID = t.convID, let conv = conversation(convID) { send(.taskLate(p), in: conv, loud: true, preview: preview) }
        else { sendPersonal(.taskLate(p)) }
        save()
        Reminders.shared.reschedule(context: context, me: me)
    }
}

/// Shown in a task once its deadline is missed.
struct TaskDeadlineSection: View {
    let task: TaskItem
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @State private var reason = ""
    @State private var reviewing = false

    var body: some View {
        if task.missedDeadline, let due = task.dueAt {
            Section {
                Label(task.isDone ? "Finished after the deadline (\(Fmt.due(due)))" : "Deadline missed — \(Fmt.due(due))", systemImage: "exclamationmark.triangle.fill")
                    .font(.headline).foregroundStyle(look.danger)
                if task.noPoint {
                    Label("No badge point — the work was not completed within the deadline.", systemImage: "rosette")
                        .font(.subheadline).foregroundStyle(.secondary)
                }
                ForEach(task.answerable, id: \.self) { u in
                    if let c = task.cause(of: u) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(u == engine.me ? "Your reason" : "\(engine.name(of: u))’s reason").font(.caption).foregroundStyle(.secondary)
                            Text(c.text)
                            Text(c.at.formatted(date: .abbreviated, time: .shortened)).font(.caption2).foregroundStyle(.secondary)
                        }
                    } else if u != engine.me {
                        Label("\(engine.name(of: u)) has not given a reason yet", systemImage: "hourglass").font(.subheadline).foregroundStyle(.secondary)
                    }
                }
                if task.owesCause(engine.me) {
                    TextField("Why was it not completed in time? (required)", text: $reason, axis: .vertical).lineLimit(2...6)
                    Button("Send reason to \(task.createdBy == engine.me ? "the task" : engine.name(of: task.createdBy))", systemImage: "paperplane.fill") {
                        engine.taskCause(task, text: reason); reason = ""; Haptics.success()
                    }
                    .disabled(reason.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                if let r = task.review {
                    VStack(alignment: .leading, spacing: 3) {
                        Label(TaskItem.actionTitle(r.action), systemImage: r.action == "rejected" ? "xmark.seal.fill" : "checkmark.seal.fill")
                            .foregroundStyle(r.action == "rejected" ? look.danger : look.success)
                        if !r.note.isEmpty { Text(r.note) }
                        Text("\(engine.name(of: r.by)) · \((r.at ?? .now).formatted(date: .abbreviated, time: .shortened))").font(.caption2).foregroundStyle(.secondary)
                    }
                }
                if task.createdBy == engine.me {
                    Button(task.review == nil ? "Review deadline" : "Review again", systemImage: "checklist") { reviewing = true }
                        .buttonStyle(.glassProminent)
                }
            } header: {
                Text("Deadline")
            } footer: {
                if task.createdBy == engine.me, task.awaitsReview {
                    Text("Read the reasons, then extend the deadline or take action.")
                }
            }
            .lookRows()
            .sheet(isPresented: $reviewing) { NavigationStack { TaskReviewSheet(task: task) } }
        }
    }
}

/// The owner's review of a missed deadline.
struct TaskReviewSheet: View {
    let task: TaskItem
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Environment(\.look) private var look
    @State private var action = "extended"
    @State private var newDue = Date(timeIntervalSinceNow: 86_400)
    @State private var note = ""

    var body: some View {
        Form {
            Section("Reasons given") {
                ForEach(task.answerable, id: \.self) { u in
                    VStack(alignment: .leading, spacing: 3) {
                        Text(engine.name(of: u)).font(.headline)
                        if let c = task.cause(of: u) { Text(c.text) }
                        else { Text("No reason given yet").foregroundStyle(.secondary) }
                    }
                }
            }
            Section {
                Picker("Action", selection: $action) {
                    Text("Extend the deadline").tag("extended")
                    Text("Accept the reason").tag("accepted")
                    Text("Do not accept the reason").tag("rejected")
                }
                .pickerStyle(.inline).labelsHidden()
                if action == "extended" {
                    DatePicker("New deadline", selection: $newDue, in: Date.now..., displayedComponents: [.date, .hourAndMinute])
                }
                TextField("Note to the team (optional)", text: $note, axis: .vertical).lineLimit(2...5)
            } header: {
                Text("Your action")
            } footer: {
                Text(action == "extended"
                     ? "The task goes back to normal. Finished within the new deadline, it earns its badge point."
                     : "The task stays marked as late and earns no badge point. Your decision is written in the task and its chat.")
            }
        }
        .lookScreen()
        .navigationTitle("Review deadline").navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button("Save") {
                    engine.taskReview(task, action: action, note: note, newDue: action == "extended" ? newDue : nil)
                    Haptics.big(); dismiss()
                }
            }
        }
    }
}
