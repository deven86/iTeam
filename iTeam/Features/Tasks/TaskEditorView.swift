import SwiftUI
import SwiftData

/// New task — from a message (pre-filled), inside a chat, or from the dashboard.
struct TaskEditorView: View {
    let conv: Conversation?
    let source: Message?
    /// Prefilled title (e.g. a pet-care duty).
    var prefillTitle: String = ""
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Environment(\.look) private var look
    @Query(sort: \Conversation.lastActivity, order: .reverse) private var conversations: [Conversation]

    @State private var draft = SyncEngine.TaskDraft()
    @State private var chatID: String = ""
    @State private var hasDue = false
    @State private var due = Calendar.current.date(bySettingHour: 18, minute: 0, second: 0, of: .now.addingTimeInterval(86400)) ?? .now
    @State private var newItem = ""
    @State private var groupMode = 0
    @State private var everyone = true
    @ObservedObject private var store = Store.shared
    @ObservedObject private var templates = TemplateStore.shared

    private var chat: Conversation? { conversations.first { $0.id == chatID } }

    private var draftPeople: [(String, String)] {
        draft.peopleRaw.split(separator: "\n").compactMap { l in
            let p = l.split(separator: "|", maxSplits: 1).map(String.init)
            return p.count == 2 ? (p[0], p[1]) : nil
        }
    }
    private func setPeople(_ list: [(String, String)]) { draft.peopleRaw = list.map { "\($0.0)|\($0.1)" }.joined(separator: "\n") }

    var body: some View {
        Form {
            Section {
                TextField("What needs to be done?", text: $draft.title, axis: .vertical).font(.title3).lineLimit(1...4)
                TextField("Details (optional)", text: $draft.notes, axis: .vertical).lineLimit(2...8)
                if let source, !source.isSystem {
                    Label("From \(engine.name(of: source.senderID))’s message", systemImage: "text.bubble")
                        .font(.caption).foregroundStyle(look.textSecondary)
                }
            }
            .lookRows()

            Section("Where") {
                if conv == nil {
                    Picker("Chat", selection: $chatID) {
                        Text("Personal (only me)").tag("")
                        ForEach(conversations.filter { !$0.left }) { c in
                            Text(c.title).tag(c.id)
                        }
                    }
                } else {
                    LabeledContent("Chat", value: conv?.title ?? "")
                }
            }
            .lookRows()

            if let chat, !chat.isGroup, let other = chat.members.first(where: { $0.id != engine.me }) {
                Section {
                    Picker("Assign to", selection: Binding(get: { everyone ? "both" : (draft.assignees.first ?? "both") },
                                                           set: { v in
                                                               if v == "both" { everyone = true; draft.assignees = [] }
                                                               else { everyone = false; draft.assignees = [v] }
                                                           })) {
                        Text(memberName(other)).tag(other.id)
                        Text("Both of us").tag("both")
                        Text("Me").tag(engine.me)
                    }
                    .pickerStyle(.segmented)
                } header: {
                    Text("Assign to")
                } footer: {
                    Text(everyone ? "Shared between you two — starts right away; either of you can mark it done."
                         : draft.assignees.first == engine.me ? "Your own task in this chat."
                         : "\(memberName(other)) gets it as a request and must accept before it starts.")
                }
                .lookRows()
                .onAppear {
                    // In a one-to-one chat, a new task goes to the other person by default.
                    if draft.assignees.isEmpty && everyone { everyone = false; draft.assignees = [other.id] }
                }
            } else if let chat {
                Section {
                    Picker("How", selection: Binding(get: { everyone ? 0 : groupMode }, set: { v in
                        groupMode = v; everyone = (v == 0)
                        if v == 0 { draft.assignees = [] }
                        if v == 1 { draft.assignees = Array(draft.assignees.prefix(1)); draft.policy = .any }
                        if v == 2 { draft.policy = .all }
                    })) {
                        Text("Everyone").tag(0)
                        Text("One person").tag(1)
                        Text("Each a checklist").tag(2)
                    }
                    .pickerStyle(.segmented)
                    if !everyone {
                        ForEach(chat.members) { m in
                            Button {
                                if groupMode == 1 { draft.assignees = [m.id] }
                                else if draft.assignees.contains(m.id) { draft.assignees.removeAll { $0 == m.id } } else { draft.assignees.append(m.id) }
                            } label: {
                                HStack {
                                    AvatarView(name: memberName(m), imageData: m.id == engine.me ? engine.myAvatar : engine.contact(m.id)?.avatar, size: 30)
                                    Text(memberName(m)).foregroundStyle(Color.primary)
                                    MemberBadge(userID: m.id)
                                    Spacer()
                                    Image(systemName: draft.assignees.contains(m.id) ? "checkmark.circle.fill" : "circle")
                                        .foregroundStyle(draft.assignees.contains(m.id) ? look.accent : look.textSecondary)
                                }
                            }
                        }
                    }
                    if !everyone && groupMode == 2 {
                        ForEach(chat.members.filter { draft.assignees.contains($0.id) }) { m in
                            VStack(alignment: .leading, spacing: 4) {
                                Text("Steps for \(memberName(m))").font(.caption.bold())
                                TextField("One step per line", text: Binding(
                                    get: { (draft.personChecklist[m.id] ?? []).joined(separator: "\n") },
                                    set: { draft.personChecklist[m.id] = $0.components(separatedBy: "\n") }), axis: .vertical)
                                    .lineLimit(2...6)
                            }
                        }
                    }
                    if !everyone && groupMode != 2 {
                        Picker("Completion", selection: $draft.policy) {
                            ForEach(CompletionPolicy.allCases, id: \.self) { Text($0.title).tag($0) }
                        }
                    }
                } header: {
                    Text("Assign to")
                } footer: {
                    Text(groupMode == 2 && !everyone ? "Each person gets their own steps. When they tick all of theirs, their part is done; the task completes when everyone's is." :
                         (everyone ? "" : "People you pick must accept the task before it starts. ") + (draft.policy == .all
                         ? "Each person ticks off their own part. The task completes when everyone has."
                         : "One shared task: anyone in it can mark the whole task done."))
                }
                .lookRows()
            }

            Section {
                ForEach(draftPeople, id: \.0) { item in
                    HStack {
                        Label(item.1, systemImage: "person.crop.rectangle")
                        Spacer()
                        Button { setPeople(draftPeople.filter { $0.0 != item.0 }) } label: { Image(systemName: "minus.circle.fill").foregroundStyle(.red) }
                            .buttonStyle(.plain)
                    }
                }
                PersonPickerMenu(title: "Add someone not on iTeam") { _, id, name in
                    if !draftPeople.contains(where: { $0.0 == id }) { setPeople(draftPeople + [(id, name)]) }
                }
            } header: { Text("Also for (not on iTeam)") } footer: {
                Text("E.g. a driver or a client without iTeam. When they join and claim their name, the task is assigned to them.")
            }
            .lookRows()

            Section("When") {
                Toggle("Due date", isOn: $hasDue.animation())
                if hasDue {
                    DatePicker("Due", selection: $due, in: Date.now..., displayedComponents: [.date, .hourAndMinute])
                    Picker("Remind me", selection: $draft.reminderOffset) {
                        Text("At due time").tag(0)
                        Text("15 minutes before").tag(15)
                        Text("1 hour before").tag(60)
                        Text("1 day before").tag(1440)
                    }
                }
                Picker("Priority", selection: $draft.priority) {
                    ForEach(WorkPriority.allCases, id: \.self) { Label($0.title, systemImage: $0.icon).tag($0) }
                }
            }
            .lookRows()

            Section {
                if store.proUnlocked {
                    Picker("Repeat", selection: $draft.repeatRule) {
                        ForEach(RepeatRule.allCases, id: \.rawValue) { Text($0.title).tag($0.rawValue) }
                    }
                    if !templates.templates.isEmpty {
                        Menu {
                            ForEach(templates.templates) { t in
                                Button(t.name) { apply(t) }
                            }
                        } label: { Label("Start from a template", systemImage: "doc.on.doc") }
                    }
                } else {
                    ProLockRow(text: "Repeat & templates")
                }
            } header: { Text("Business Tasks Pro") }
            .lookRows()

            Section("Checklist") {
                ForEach(Array(draft.checklist.enumerated()), id: \.offset) { i, item in
                    HStack {
                        Image(systemName: "circle").foregroundStyle(look.textSecondary)
                        Text(item)
                        Spacer()
                        Button { draft.checklist.remove(at: i) } label: { Image(systemName: "minus.circle.fill").foregroundStyle(.red) }
                            .buttonStyle(.plain)
                    }
                }
                HStack {
                    TextField("Add a step", text: $newItem).onSubmit(addItem)
                    Button(action: addItem) { Image(systemName: "plus.circle.fill") }.disabled(newItem.isEmpty)
                }
            }
            .lookRows()
        }
        .lookScreen()
        .navigationTitle("New task")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button("Create") { create() }.disabled(draft.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
        .onAppear {
            if let conv { chatID = conv.id }
            if draft.title.isEmpty && !prefillTitle.isEmpty { draft.title = prefillTitle }
            if let source, draft.title.isEmpty {
                draft.title = String(source.text.prefix(120))
                if source.text.count > 120 { draft.notes = source.text }
                draft.sourceMessageID = source.id
            }
        }
    }

    private func apply(_ t: TaskTemplate) {
        draft.title = t.title
        draft.notes = t.notes
        draft.checklist = t.checklist
        draft.priority = WorkPriority(rawValue: t.priority) ?? .normal
        draft.policy = CompletionPolicy(rawValue: t.policy) ?? .any
        draft.repeatRule = t.repeatRule
        draft.reminderOffset = t.reminderOffset
    }

    private func memberName(_ m: MemberInfo) -> String {
        m.id == engine.me ? "Me" : (engine.contact(m.id)?.name ?? m.name)
    }

    private func addItem() {
        let t = newItem.trimmingCharacters(in: .whitespaces)
        guard !t.isEmpty else { return }
        draft.checklist.append(t)
        newItem = ""
    }

    private func create() {
        var d = draft
        d.title = d.title.trimmingCharacters(in: .whitespacesAndNewlines)
        d.dueAt = hasDue ? due : nil
        if chat == nil || everyone { d.assignees = chat == nil ? [] : (d.policy == .all ? chat!.members.map(\.id) : []) }
        if chat == nil { d.policy = .any }
        d.everyone = everyone || chat == nil
        engine.createTask(d, in: chat)
        Haptics.success()
        dismiss()
    }
}
