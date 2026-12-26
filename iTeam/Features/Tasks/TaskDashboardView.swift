import SwiftUI
import SwiftData

/// The separate Business Tasks dashboard.
struct TaskDashboardView: View {
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var router: Router
    @Environment(\.look) private var look
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Query(sort: \TaskItem.createdAt, order: .reverse) private var allTasks: [TaskItem]
    private var tasks: [TaskItem] { allTasks.filter { !$0.deleted } }
    @Query private var conversations: [Conversation]
    @State private var qrShare: ShareItems?
    @State private var notMember = false

    /// Task lists on paper with a QR per task. 0 = every open task of mine, 1 = one part per group, 2 = one part per person.
    /// The list holds what this phone holds; scanning a task opens it only for the people of that chat.
    private var openTasks: [TaskItem] { allTasks.filter { !$0.deleted && $0.status != .done } }
    /// Chats that have open tasks: groups, or one-to-one chats.
    private func taskChats(groups: Bool) -> [Conversation] {
        let ids = Set(openTasks.compactMap(\.convID))
        return conversations.filter { $0.isGroup == groups && !$0.isDemo && ids.contains($0.id) }.sorted { $0.title < $1.title }
    }

    /// One PDF per list, so a group's list can go to that group and nobody else's tasks travel with it (16 Dec 2026):
    /// nil = every open task of mine (for me), or the open tasks of one group / one person's chat.
    private func shareTasks(_ conv: Conversation?) {
        let me = engine.me
        func row(_ t: TaskItem) -> QRListPDF.Row {
            let who = t.assignees.map { $0 == me ? engine.myName : engine.name(of: $0) }.joined(separator: ", ")
            let chat = t.convID.flatMap { id in conversations.first { $0.id == id } }.map { $0.title } ?? String(localized: "Personal")
            return QRListPDF.Row(code: "iteam://task/" + t.id, title: t.title,
                                 lines: [[t.status.title, t.dueAt.map { String(localized: "Due") + " " + $0.formatted(date: .abbreviated, time: .omitted) } ?? ""].filter { !$0.isEmpty }.joined(separator: " · "),
                                         [who.isEmpty ? "" : String(localized: "Assigned to") + " " + who, conv == nil ? chat : ""].filter { !$0.isEmpty }.joined(separator: " · ")])
        }
        let list = openTasks.filter { t in conv.map { t.convID == $0.id } ?? (t.assignees.contains(me) || t.createdBy == me) }
            .sorted { ($0.dueAt ?? .distantFuture) < ($1.dueAt ?? .distantFuture) }
        let name = conv.map { String(localized: "Tasks") + " — " + $0.title } ?? String(localized: "My tasks")
        guard !list.isEmpty, let url = QRListPDF.make(title: name, subtitle: "\(engine.myName) · \(Date.now.formatted(date: .abbreviated, time: .shortened))",
                                                      sections: [(String(localized: "Open tasks"), list.map(row))], fileName: name) else { Haptics.warning(); return }
        qrShare = ShareItems(items: [url])
    }
    @Query private var approvals: [Approval]

    private var approvalsWaiting: Int {
        approvals.filter { $0.status == .pending && $0.approvers.contains(engine.me) && $0.decisions[engine.me] == nil }.count
    }

    enum Scope: String, CaseIterable, Identifiable {
        case mine = "My Tasks", assigned = "Assigned to me", created = "Created by me", groups = "Group tasks", done = "Completed", deleted = "Deleted"
        var id: String { rawValue }
        var icon: String {
            switch self {
            case .mine: "tray.full"
            case .assigned: "person.crop.circle.badge.checkmark"
            case .created: "square.and.pencil"
            case .groups: "person.3"
            case .done: "checkmark.seal"
            case .deleted: "trash"
            }
        }
    }

    @State private var scope: Scope = .mine
    @State private var search = ""
    @State private var showMeetings = false
    @State private var showNew = false
    @State private var path: [String] = []
    @State private var calendarMode = false
    @State private var showApprovals = false
    @State private var showReports = false
    @State private var showProPage = false
    @State private var showEMI = false
    @ObservedObject private var store = Store.shared

    private var me: String { engine.me }
    private var open: [TaskItem] { tasks.filter { !$0.isDone } }

    private func inScope(_ t: TaskItem) -> Bool {
        switch scope {
        case .mine: return !t.isDone && t.involves(me)
        case .assigned: return !t.isDone && t.assignees.contains(me)
        case .created: return !t.isDone && t.createdBy == me
        case .groups: return !t.isDone && t.convID != nil && (conversations.first { $0.id == t.convID }?.isGroup ?? false)
        case .done: return t.isDone
        case .deleted: return t.deleted
        }
    }

    private var visible: [TaskItem] {
        let q = search.lowercased()
        return (scope == .deleted ? allTasks : tasks).filter(inScope).filter { q.isEmpty || $0.title.lowercased().contains(q) || $0.notes.lowercased().contains(q) }
    }

    var body: some View {
        NavigationStack(path: $path) {
            List {
                Section { summary.listRowBackground(Color.clear).listRowInsets(EdgeInsets()) }

                Section {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(Scope.allCases) { s in
                                Button { withAnimation(.snappy) { scope = s } } label: {
                                    Label(s.rawValue, systemImage: s.icon)
                                        .font(.subheadline.weight(.semibold))
                                        .padding(.horizontal, 12).padding(.vertical, 8)
                                        .foregroundStyle(scope == s ? Color.white : Color.primary)
                                        .background(scope == s ? AnyShapeStyle(look.gradient) : AnyShapeStyle(Color.clear), in: Capsule())
                                        .lookFloating(in: Capsule(), interactive: true)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.vertical, 2)
                    }
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())
                }

                if visible.isEmpty {
                    Section {
                        EmptyStateView(icon: scope == .done ? "checkmark.seal" : "checklist",
                                       title: scope == .done ? "Nothing completed yet" : "All clear",
                                       message: "Long-press any message in a chat and choose “Create Business Task”, or tap + to add one.")
                            .frame(maxWidth: .infinity)
                    }
                    .listRowBackground(Color.clear)
                } else if scope == .deleted {
                    taskSection("Deleted", visible.sorted { ($0.deletedAt ?? .distantPast) > ($1.deletedAt ?? .distantPast) })
                } else if scope == .done {
                    taskSection("Completed", visible.sorted { ($0.completedAt ?? .distantPast) > ($1.completedAt ?? .distantPast) })
                } else if scope == .groups {
                    ForEach(groupedByChat, id: \.0) { pair in
                        taskSection(pair.0, pair.1)
                    }
                } else {
                    let overdue = visible.filter(\.isOverdue).sorted(by: dueOrder)
                    let today = visible.filter { !$0.isOverdue && ($0.dueAt.map { Calendar.current.isDateInToday($0) } ?? false) }.sorted(by: dueOrder)
                    let upcoming = visible.filter { t in t.dueAt.map { $0 > .now && !Calendar.current.isDateInToday($0) } ?? false }.sorted(by: dueOrder)
                    let noDate = visible.filter { $0.dueAt == nil }
                    if !overdue.isEmpty { taskSection("Overdue", overdue, tint: look.danger) }
                    if !today.isEmpty { taskSection("Due today", today, tint: look.warning) }
                    if !upcoming.isEmpty { taskSection("Upcoming", upcoming) }
                    if !noDate.isEmpty { taskSection("No due date", noDate) }
                }
            }
            .listStyle(.insetGrouped)
            .lookScreen()
            .searchable(text: $search, prompt: "Search tasks")
            .refreshable { await engine.sync() }
            .navigationTitle("Business Tasks")
            .navigationDestination(for: String.self) { TaskDetailView(taskID: $0) }
            .sheet(isPresented: $showApprovals) {
                NavigationStack {
                    ApprovalsListView()
                        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { showApprovals = false } } }
                }
            }
            // A sheet, not navigationDestination(isPresented:): mixing that with a path-based stack froze the app.
            .sheet(isPresented: $showReports) {
                NavigationStack {
                    TaskReportsView()
                        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { showReports = false } } }
                }
            }
            .sheet(isPresented: $showEMI) {
                NavigationStack {
                    EMICalculatorView(book: "personal")
                        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { showEMI = false } } }
                }
            }
            .sheet(isPresented: $showProPage) {
                NavigationStack {
                    ModuleDetailView(module: ModuleRegistry.businessPro)
                        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { showProPage = false } } }
                }
            }
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { if store.proUnlocked { showReports = true } else { showProPage = true } } label: {
                        Image(systemName: "chart.bar.xaxis")
                    }
                    .accessibilityLabel("Reports")
                }
                ToolbarItem(placement: .secondaryAction) {
                    Menu("Share task list (PDF with QR)", systemImage: "qrcode") {
                        Button("All my tasks (for me)") { shareTasks(nil) }
                        Menu("One group") { ForEach(taskChats(groups: true)) { c in Button(c.title) { shareTasks(c) } } }
                        Menu("One person") { ForEach(taskChats(groups: false)) { c in Button(c.title) { shareTasks(c) } } }
                    }
                }
                ToolbarItem(placement: .secondaryAction) {
                    Button("Loan & EMI calculator", systemImage: "percent") { if store.proUnlocked { showEMI = true } else { showProPage = true } }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showMeetings = true } label: { Image(systemName: "person.3.fill") }.accessibilityLabel("Meetings")
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showNew = true } label: { Image(systemName: "plus") }.accessibilityLabel("New task")
                }
            }
            .shareSheet($qrShare)
            .sheet(isPresented: $showNew) { NavigationStack { TaskEditorView(conv: nil, source: nil) } }
            .sheet(isPresented: $showMeetings) { MeetingsHomeView() }
            .onChange(of: router.openTask) { _, id in
                guard let id else { return }
                openLinked(id)
            }
            .onAppear {
                if let id = router.openTask { openLinked(id) }
            }
            .alert("You are not a member", isPresented: $notMember) { Button("OK", role: .cancel) {} } message: {
                Text("This task belongs to a group you are not part of, or it was deleted.")
            }
        }
    }

    /// A task from a scan, a link or a notification: opened only for its people.
    private func openLinked(_ id: String) {
        router.openTask = nil
        if engine.canOpen(task: id) { path = [id] } else { notMember = true }
    }

    private func dueOrder(_ a: TaskItem, _ b: TaskItem) -> Bool {
        (a.dueAt ?? .distantFuture, -a.priorityRaw) < (b.dueAt ?? .distantFuture, -b.priorityRaw)
    }

    private var groupedByChat: [(String, [TaskItem])] {
        let groups = Dictionary(grouping: visible) { t in conversations.first { $0.id == t.convID }?.title ?? "Chat" }
        return groups.map { ($0.key, $0.value.sorted(by: dueOrder)) }.sorted { $0.0 < $1.0 }
    }

    private func taskSection(_ title: String, _ items: [TaskItem], tint: Color? = nil) -> some View {
        Section {
            ForEach(items) { t in
                NavigationLink(value: t.id) { if look.style == .loom || look.style == .shape { DesignTaskRow(task: t) } else { TaskRow(task: t) } }
                    .modifier(ShapeRow(task: t))
                    .swipeActions(edge: .leading) {
                        if !t.isDone {
                            Button { complete(t) } label: { Label("Done", systemImage: "checkmark") }.tint(.green)
                        }
                    }
            }
        } header: {
            HStack {
                Text(title).foregroundStyle(tint ?? look.textSecondary)
                Spacer()
                Text("\(items.count)")
            }
        }
        .lookRows()
    }

    private func complete(_ t: TaskItem) {
        Haptics.success()
        if t.policy == .all && t.assignees.contains(me) { engine.setMyPart(t, done: true) }
        else { engine.setStatus(t, .done) }
    }

    // MARK: Summary tiles (iLife-style)

    private var summary: some View {
        let mine = open.filter { $0.involves(me) }
        let dueToday = mine.filter { $0.dueAt.map { Calendar.current.isDateInToday($0) } ?? false }.count
        let overdue = mine.filter(\.isOverdue).count
        let assigned = mine.filter { $0.assignees.contains(me) }.count
        let weekAgo = Date(timeIntervalSinceNow: -7 * 86400)
        let doneWeek = tasks.filter { $0.isDone && ($0.completedAt ?? .distantPast) > weekAgo && $0.involves(me) }.count
        let total = doneWeek + mine.count
        return VStack(spacing: 12) {
            HStack(spacing: 14) {
                ZStack {
                    ProgressRing(progress: total == 0 ? 0 : Double(doneWeek) / Double(total), color: look.accent, lineWidth: 10)
                    VStack(spacing: 0) {
                        Text("\(doneWeek)").font(.title2.bold()).contentTransition(.numericText())
                        Text("done").font(.caption2).foregroundStyle(look.textSecondary)
                    }
                }
                .frame(width: 84, height: 84)
                VStack(alignment: .leading, spacing: 4) {
                    Text("This week").font(.headline)
                    Text("\(doneWeek) completed · \(mine.count) open").font(.subheadline).foregroundStyle(look.textSecondary)
                    if overdue > 0 { Chip(text: "\(overdue) overdue", icon: "exclamationmark.triangle.fill", color: look.danger) }
                }
                Spacer(minLength: 0)
            }
            .lookCard()
            .appear(0)
            Button { showApprovals = true } label: {
                HStack(spacing: 10) {
                    Image(systemName: "checkmark.seal.fill").font(.title3).foregroundStyle(look.warning)
                        .frame(width: 36, height: 36).background(look.warning.opacity(0.18), in: Circle())
                    VStack(alignment: .leading, spacing: 0) {
                        Text("Approvals").font(.headline)
                        Text(approvalsWaiting == 0 ? "Nothing waiting for you" : "\(approvalsWaiting) waiting for you")
                            .font(.caption).foregroundStyle(approvalsWaiting == 0 ? look.textSecondary : look.warning)
                    }
                    Spacer()
                    Image(systemName: "chevron.right").foregroundStyle(look.textSecondary)
                }
                .lookCard(cornerRadius: 18, padding: 12)
            }
            .buttonStyle(.plain)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12), count: sizeClass == .regular ? 4 : 2), spacing: 12) {
                tile("Due today", dueToday, "calendar", look.warning).appear(1)
                tile("Overdue", overdue, "exclamationmark.triangle", look.danger).appear(2)
                tile("Assigned to me", assigned, "person.crop.circle.badge.checkmark", look.accent).appear(3)
                tile("Open", mine.count, "tray.full", .purple).appear(4)
            }
        }
        .padding(.vertical, 6)
    }

    private func tile(_ title: String, _ value: Int, _ icon: String, _ color: Color) -> some View {
        HStack(spacing: 10) {
            Image(systemName: icon).font(.title3).foregroundStyle(color)
                .frame(width: 36, height: 36).background(color.opacity(0.18), in: Circle())
            VStack(alignment: .leading, spacing: 0) {
                Text("\(value)").font(.title3.bold()).contentTransition(.numericText())
                Text(title).font(.caption).foregroundStyle(look.textSecondary).lineLimit(1)
            }
            Spacer(minLength: 0)
        }
        .lookCard(cornerRadius: 18, padding: 12)
    }
}

struct TaskRow: View {
    let task: TaskItem
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @Query private var checklist: [ChecklistItem]
    @Query private var comments: [TaskComment]

    init(task: TaskItem) {
        self.task = task
        let id = task.id
        _checklist = Query(filter: #Predicate<ChecklistItem> { $0.taskID == id && !$0.deleted })
        _comments = Query(filter: #Predicate<TaskComment> { $0.taskID == id })
    }

    private var myPartDone: Bool { task.doneBy[engine.me] != nil }

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Button(action: toggle) {
                Image(systemName: task.isDone || (task.policy == .all && myPartDone) ? "checkmark.circle.fill" : task.status.icon)
                    .font(.title2)
                    .foregroundStyle(task.isDone ? look.success : (task.isOverdue ? look.danger : look.accent))
                    .contentTransition(.symbolEffect(.replace))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(task.isDone ? "Reopen" : "Mark done")

            VStack(alignment: .leading, spacing: 5) {
                Text(task.title).font(.body.weight(.medium))
                    .strikethrough(task.isDone).foregroundStyle(task.isDone ? look.textSecondary : (task.isOverdue ? look.danger : Color.primary))
                    .lineLimit(2)
                FlowChips(task: task, checklistDone: checklist.filter(\.done).count, checklistTotal: checklist.count, comments: comments.count)
                // 20 Dec 2026: the card also shows the state, files, expenses and the last change, and its progress.
                TaskCardFacts(task: task)
                if task.policy == .all && !task.assignees.isEmpty && !task.isDone {
                    ProgressView(value: task.groupProgress).tint(look.accent)
                } else if !checklist.isEmpty && !task.isDone {
                    ProgressView(value: Double(checklist.filter(\.done).count), total: Double(checklist.count)).tint(look.accent)
                }
            }
            Spacer(minLength: 0)
            if !task.assignees.isEmpty {
                HStack(spacing: -10) {
                    ForEach(task.assignees.prefix(3), id: \.self) { id in
                        AvatarView(name: engine.name(of: id), imageData: id == engine.me ? engine.myAvatar : engine.contact(id)?.avatar, size: 26)
                            .overlay(Circle().stroke(Color(.systemBackground), lineWidth: 1.5))
                    }
                }
            }
        }
        .padding(.vertical, 4)
    }

    private func toggle() {
        Haptics.tap()
        if task.isDone {
            engine.reopen(task, reason: "")
        } else if task.policy == .all && task.assignees.contains(engine.me) {
            engine.setMyPart(task, done: !myPartDone)
        } else {
            engine.setStatus(task, .done)
            Haptics.success()
        }
    }
}

struct FlowChips: View {
    let task: TaskItem
    let checklistDone: Int
    let checklistTotal: Int
    let comments: Int
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look

    var body: some View {
        HStack(spacing: 6) {
            if task.awaitsMe(engine.me) {
                Chip(text: "Accept?", icon: "hand.raised.fill", color: look.warning)
            } else if !task.pendingAcceptance.isEmpty {
                Chip(text: "Awaiting \(task.pendingAcceptance.map { engine.name(of: $0) }.joined(separator: ", "))", icon: "hourglass", color: look.warning)
            } else if !task.declinedBy.isEmpty {
                Chip(text: "Declined", icon: "xmark.circle", color: look.danger)
            }
            if let due = task.dueAt {
                Chip(text: Fmt.due(due), icon: "calendar", color: task.missedDeadline ? look.danger : (Calendar.current.isDateInToday(due) ? look.warning : look.textSecondary))
            }
            if task.owesCause(engine.me) { Chip(text: "Give reason", icon: "exclamationmark.bubble.fill", color: look.danger) }
            else if task.createdBy == engine.me && task.awaitsReview { Chip(text: "Review deadline", icon: "checklist", color: look.danger) }
            if task.noPoint { Chip(text: "No badge point", icon: "rosette", color: look.danger) }
            if task.priority.rawValue >= WorkPriority.high.rawValue {
                Chip(text: task.priority.title, icon: task.priority.icon, color: task.priority == .urgent ? look.danger : look.warning)
            }
            if let convID = task.convID, let c = engine.conversation(convID) {
                Chip(text: c.title, icon: c.isGroup ? "person.3" : "person", color: look.accent)
            }
            if checklistTotal > 0 { Chip(text: "\(checklistDone)/\(checklistTotal)", icon: "checklist", color: look.textSecondary) }
            if comments > 0 { Chip(text: "\(comments)", icon: "text.bubble", color: look.textSecondary) }
        }
        .lineLimit(1)
    }
}

/// In Shape a task's row is a tile in the colour of its day.
private struct ShapeRow: ViewModifier {
    let task: TaskItem
    @Environment(\.look) private var look
    @Environment(\.colorScheme) private var scheme
    func body(content: Content) -> some View {
        if look.style == .shape {
            content.listRowBackground(RoundedRectangle(cornerRadius: 28, style: .continuous).fill(ShapeInk.of(task, scheme == .dark).fill).padding(.vertical, 4)).listRowSeparator(.hidden)
        } else { content }
    }
}
