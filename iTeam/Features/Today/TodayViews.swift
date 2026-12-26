import SwiftUI
import SwiftData

// The screens designed on 20 Dec 2026: Today (what to decide, what needs attention, today's schedule, who is
// present), the people cluster at the top of a task, the facts on a task card, and the month calendar of Law Pro.
// They read what the modules already keep: nothing new is stored or sent.

struct TodayRow: Identifiable {
    enum Go { case task(String), matter(String), tab(Router.TabID), approvals, none }
    let id = UUID()
    let icon: String
    let title: String
    let detail: String
    var at: Date? = nil
    var go: Go = .none
    var red = false
}

struct PresentRow: Identifiable {
    let id: String
    let company: String
    let present: Int
    let total: Int
    let onLeave: Int
    let notIn: Int
    let absent: Int
}

struct TodayGroup: Identifiable {
    let id: String
    let count: Int
}

struct TodayData {
    var decide: [InboxItem] = []
    var groups: [TodayGroup] = []
    var attention: [TodayRow] = []
    var schedule: [TodayRow] = []
    var present: [PresentRow] = []
    var count: Int { decide.count + attention.count }
}

@MainActor
enum Today {
    private static func plural(_ n: Int, _ one: String, _ many: String) -> String { "\(n) " + (n == 1 ? one : many) }

    static func load(_ e: SyncEngine) -> TodayData {
        var out = TodayData()
        guard let ctx = e.context else { return out }
        let me = e.me
        let cal = Calendar.current
        let dayStart = cal.startOfDay(for: .now)
        let dayEnd = cal.date(byAdding: .day, value: 1, to: dayStart) ?? dayStart.addingTimeInterval(86_400)
        let todayKey = Att.key(.now)
        let yesterdayKey = Att.key(dayStart.addingTimeInterval(-43_200))

        let inbox = Inbox.load(e)
        out.decide = inbox.forMe
        let grouped = Dictionary(grouping: inbox.forMe, by: { $0.module })
        out.groups = grouped.map { TodayGroup(id: $0.key, count: $0.value.count) }.sorted { $0.count > $1.count }

        // Waiting on me for three days or more; raised by me and stuck with others for five days or more.
        for i in inbox.forMe.filter({ $0.waitingDays >= 3 }).prefix(6) {
            out.attention.append(TodayRow(icon: "hourglass", title: i.title, detail: i.module + " · waiting on you for " + plural(i.waitingDays, "day", "days"),
                                          at: i.since, go: .approvals, red: i.waitingDays >= 7))
        }
        let stuck = inbox.mine.filter { $0.waitingDays >= 5 }.sorted { $0.since < $1.since }
        for i in stuck.prefix(5) {
            out.attention.append(TodayRow(icon: "clock.badge.exclamationmark", title: i.title, detail: i.module + " · with others for " + plural(i.waitingDays, "day", "days"),
                                          at: i.since, go: .approvals, red: i.waitingDays >= 10))
        }

        tasks(e, ctx, me, dayStart, dayEnd, &out)
        attendance(e, ctx, me, dayStart, todayKey, yesterdayKey, &out)
        law(e, ctx, dayStart, dayEnd, &out)
        finance(ctx, dayStart, dayEnd, &out)
        meetings(ctx, dayStart, dayEnd, &out)

        let last = dayEnd.addingTimeInterval(-1)
        out.schedule.sort { ($0.at ?? last) < ($1.at ?? last) }
        out.present.sort { $0.company < $1.company }
        return out
    }

    private static func daysSince(_ d: Date, _ dayStart: Date) -> Int {
        max(1, (Calendar.current.dateComponents([.day], from: Calendar.current.startOfDay(for: d), to: dayStart).day ?? 0))
    }

    private static func tasks(_ e: SyncEngine, _ ctx: ModelContext, _ me: String, _ dayStart: Date, _ dayEnd: Date, _ out: inout TodayData) {
        let all = (try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted }))) ?? []
        let mine = all.filter { !$0.isDone && ($0.assignees.contains(me) || $0.createdBy == me || $0.assignees.isEmpty) }
        let late = mine.filter { ($0.dueAt ?? .distantFuture) < dayStart }.sorted { ($0.dueAt ?? .distantFuture) < ($1.dueAt ?? .distantFuture) }
        for t in late.prefix(6) {
            let due = t.dueAt ?? dayStart
            let who = t.assignees.filter { $0 != me }.prefix(2).map { e.name(of: $0) }.joined(separator: ", ")
            let detail = "Task · overdue by " + plural(daysSince(due, dayStart), "day", "days") + (who.isEmpty ? "" : " · " + who)
            out.attention.append(TodayRow(icon: "checklist", title: t.title, detail: detail, at: due, go: .task(t.id), red: true))
        }
        for t in mine {
            guard let due = t.dueAt, due >= dayStart, due < dayEnd else { continue }
            let chat = t.convID.flatMap { e.conversation($0)?.title } ?? ""
            out.schedule.append(TodayRow(icon: "checklist", title: t.title, detail: chat.isEmpty ? "Task" : "Task · " + chat, at: due, go: .task(t.id)))
        }
    }

    private static func attendance(_ e: SyncEngine, _ ctx: ModelContext, _ me: String, _ dayStart: Date, _ todayKey: String, _ yesterdayKey: String, _ out: inout TodayData) {
        let companies = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? []
        for c in companies {
            let cd = c.company
            if !cd.isStaff(me) || cd.archived == true { continue }
            let cid = c.id
            let members = ((try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "member" && $0.companyID == cid && !$0.deleted }))) ?? [])
                .filter { $0.member.active && ($0.member.userID.isEmpty || $0.member.accepted == true) }
            if !members.isEmpty {
                let leaves = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "leave" && $0.companyID == cid && $0.status == "approved" && !$0.deleted }))) ?? []
                let holidays = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "holiday" && $0.companyID == cid && $0.day == todayKey && !$0.deleted }))) ?? []
                let entries = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "entry" && $0.companyID == cid && $0.day == todayKey && !$0.deleted }))) ?? []
                var byMember: [String: AttRecord] = [:]
                for en in entries { byMember[en.memberID] = en }
                var p = 0, l = 0, open = 0, absent = 0
                for m in members {
                    let s = Att.status(member: m, company: cd, day: .now, entry: byMember[m.id], leaves: leaves, holidays: holidays)
                    switch s {
                    case "present", "grace", "late", "halfday": p += 1
                    case "leave", "unpaid": l += 1
                    case "open": open += 1
                    case "absent": absent += 1
                    default: break
                    }
                }
                let total = p + l + open + absent
                if total > 0 { out.present.append(PresentRow(id: cid, company: cd.name, present: p, total: total, onLeave: l, notIn: open, absent: absent)) }
            }
            roster(ctx, me, cid, cd.name, dayStart, todayKey, yesterdayKey, &out)
        }
    }

    private static func roster(_ ctx: ModelContext, _ me: String, _ cid: String, _ company: String, _ dayStart: Date, _ todayKey: String, _ yesterdayKey: String, _ out: inout TodayData) {
        let recs = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate {
            $0.kind == "roster" && $0.companyID == cid && !$0.deleted && ($0.day == todayKey || $0.day == yesterdayKey) }))) ?? []
        let work = recs.filter { $0.roster.type == "work" || $0.roster.type.isEmpty }
        let todays = work.filter { $0.day == todayKey }
        let waiting = todays.filter { Roster.status($0.roster) == "waiting" }.count
        let declined = todays.filter { Roster.status($0.roster) == "declined" }.count
        let closed = recs.contains { $0.day == yesterdayKey && $0.roster.type == "close" }
        let notDone = closed ? 0 : work.filter { $0.day == yesterdayKey && Roster.status($0.roster) == "accepted" && $0.roster.tag != "Break" }.count
        var parts: [String] = []
        if declined > 0 { parts.append(plural(declined, "duty", "duties") + " declined today") }
        if waiting > 0 { parts.append(plural(waiting, "duty", "duties") + " not accepted yet") }
        if notDone > 0 { parts.append(plural(notDone, "duty", "duties") + " not marked done yesterday") }
        if !parts.isEmpty {
            out.attention.append(TodayRow(icon: "calendar.badge.exclamationmark", title: "Roster not followed — " + company, detail: parts.joined(separator: " · "),
                                          go: .tab(.roster), red: declined > 0))
        }
        for r in todays {
            let d = r.roster
            if d.userID != me || Roster.status(d) == "declined" { continue }
            let at = dayStart.addingTimeInterval(TimeInterval(d.start * 60))
            out.schedule.append(TodayRow(icon: "calendar", title: d.title.isEmpty ? d.tag : d.title, detail: "Roster · " + Roster.span(d.start, d.end) + " · " + company, at: at, go: .tab(.roster)))
        }
    }

    private static func law(_ e: SyncEngine, _ ctx: ModelContext, _ dayStart: Date, _ dayEnd: Date, _ out: inout TodayData) {
        let lines = LawRead.diary(ctx: ctx, engine: e, company: nil)
        for l in lines.filter({ $0.day < dayStart }).prefix(5) {
            let on = l.day.formatted(date: .abbreviated, time: .omitted)
            let detail = l.isDeadline ? "Deadline passed on " + on : "Hearing on " + on + " — write what happened"
            out.attention.append(TodayRow(icon: "building.columns", title: l.matter, detail: detail, at: l.day, go: .matter(l.matterID), red: true))
        }
        for l in lines where l.day >= dayStart && l.day < dayEnd {
            let detail = [l.isDeadline ? "Deadline" : "Hearing", l.purpose, l.court].filter { !$0.isEmpty }.joined(separator: " · ")
            out.schedule.append(TodayRow(icon: "building.columns", title: l.matter, detail: detail, at: l.day, go: .matter(l.matterID)))
        }
    }

    private static func finance(_ ctx: ModelContext, _ dayStart: Date, _ dayEnd: Date, _ out: inout TodayData) {
        let dues = (try? ctx.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.status == "due" && !$0.deleted }))) ?? []
        func name(_ r: FinRecord) -> String {
            let d = r.d
            let what = d.title.isEmpty ? d.party : d.title
            let dirIn = r.direction == "in" || r.direction == "refundIn"
            return (dirIn ? "Receive " : "Pay ") + Fin.money(r.amount) + (what.isEmpty ? "" : " — " + what)
        }
        let late = dues.filter { $0.date < dayStart }.sorted { $0.date < $1.date }
        for r in late.prefix(4) {
            let n = daysSince(r.date, dayStart)
            let detail = "Finance · due " + r.date.formatted(date: .abbreviated, time: .omitted) + " · late by " + plural(n, "day", "days")
            out.attention.append(TodayRow(icon: "indianrupeesign.circle", title: name(r), detail: detail, at: r.date, go: .tab(.finance), red: n >= 7))
        }
        for r in dues where r.date >= dayStart && r.date < dayEnd {
            out.schedule.append(TodayRow(icon: "indianrupeesign.circle", title: name(r), detail: "Finance · due today", go: .tab(.finance)))
        }
    }

    private static func meetings(_ ctx: ModelContext, _ dayStart: Date, _ dayEnd: Date, _ out: inout TodayData) {
        let meets = (try? ctx.fetch(FetchDescriptor<Meeting>(predicate: #Predicate { !$0.deleted && $0.start >= dayStart && $0.start < dayEnd }))) ?? []
        for m in meets where m.status != "cancelled" {
            let place = m.online ? "online" : (m.place.isEmpty ? "in person" : m.place)
            out.schedule.append(TodayRow(icon: "person.3", title: m.title, detail: "Meeting · " + place, at: m.start, go: .tab(.meetings)))
        }
        let events = (try? ctx.fetch(FetchDescriptor<InviteEvent>(predicate: #Predicate { !$0.deleted && $0.start >= dayStart && $0.start < dayEnd }))) ?? []
        for ev in events {
            out.schedule.append(TodayRow(icon: "party.popper", title: ev.title, detail: ev.place.isEmpty ? "Event" : "Event · " + ev.place, at: ev.start, go: .tab(.events)))
        }
    }
}

// MARK: - The Today button (top left of Chats)

struct TodayButton: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @State private var show = false
    @State private var count = 0

    var body: some View {
        Button { show = true } label: { label }
            .buttonStyle(.plain)
            .accessibilityLabel(count > 0 ? "Today, \(count) to look at" : "Today")
            .task { await keepCounting() }
            .sheet(isPresented: $show, onDismiss: { count = Today.load(engine).count }) {
                NavigationStack { TodayView() }
            }
    }

    private var label: some View {
        HStack(spacing: 5) {
            Image(systemName: "sun.max.fill").font(.caption)
            Text("Today").font(.subheadline.weight(.bold))
            if count > 0 {
                Text(count > 99 ? "99+" : "\(count)").font(.caption2.weight(.bold))
                    .padding(.horizontal, 6).padding(.vertical, 1)
                    .background(look.danger, in: Capsule()).foregroundStyle(.white)
            }
        }
        .foregroundStyle(look.accent)
        .padding(.horizontal, 4)
        .contentShape(Rectangle())
    }

    private func keepCounting() async {
        while !Task.isCancelled {
            count = Today.load(engine).count
            try? await Task.sleep(for: .seconds(120))
        }
    }
}

// MARK: - Today

struct TodayView: View {
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var router: Router
    @Environment(\.dismiss) private var dismiss
    @Environment(\.look) private var look
    @Environment(\.colorScheme) private var scheme
    @State private var data = TodayData()
    @State private var loaded = false
    @State private var showProfile = false
    /// The four looks show the day in their own way; "As a list" shows it as before.
    @State private var asList = false
    private var own: Bool { look.style.isDesign && !asList }

    var body: some View {
        Group {
            if own {
                DesignToday(data: data, loaded: loaded, open: open, openChat: openChat, asList: { withAnimation { asList = true } }, reload: reload)
                    // A sheet can keep the phone's own day or night: the look's choice is passed on by hand.
                    .environment(\.colorScheme, look.colorScheme ?? scheme)
            } else { list }
        }
        .navigationTitle(own ? "" : "Today")
        .navigationBarTitleDisplayMode(own ? .inline : .large)
        .toolbarColorScheme(look.style.isDesign ? look.colorScheme : nil, for: .navigationBar)
        .preferredColorScheme(look.style.isDesign ? look.colorScheme : nil)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button(look.style.isDesign && asList ? "Back" : "Close") { if look.style.isDesign && asList { withAnimation { asList = false } } else { dismiss() } }
            }
            ToolbarItem(placement: .topBarTrailing) {
                Button { showProfile = true } label: { AvatarView(name: engine.myName, imageData: engine.myAvatar, size: 30) }
                    .buttonStyle(.plain).accessibilityLabel("My profile")
            }
        }
        .sheet(isPresented: $showProfile) { NavigationStack { EditProfileView() } }
        .task { reload() }
    }

    private func openChat(_ id: String) {
        let r = router
        dismiss()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { r.show(conversation: id) }
    }

    private var list: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text(Date.now.formatted(.dateTime.weekday(.wide).day().month(.wide)))
                    .font(.subheadline).foregroundStyle(look.textSecondary).padding(.horizontal, 4)
                decideCard
                attentionCard
                scheduleCard
                if !data.present.isEmpty { presentCard }
            }
            .padding(16)
        }
        .lookScreen()
        .refreshable { await engine.sync(); reload() }
    }

    private func reload() { data = Today.load(engine); loaded = true }

    private func open(_ go: TodayRow.Go) {
        let r = router
        dismiss()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
            switch go {
            case .task(let id): r.show(task: id)
            case .matter(let id): r.openItem = Router.OpenItem(kind: "biz", module: "legal", id: id)
            case .tab(let t): r.go(t)
            case .approvals: r.openItem = Router.OpenItem(kind: "approvals", module: "", id: "")
            case .none: break
            }
        }
    }

    private func header(_ title: LocalizedStringKey, _ count: Int?, _ color: Color) -> some View {
        HStack {
            Text(title).font(.headline)
            Spacer()
            if let count {
                Text("\(count)").font(.caption.weight(.bold)).padding(.horizontal, 9).padding(.vertical, 2)
                    .background(color.opacity(0.16), in: Capsule()).foregroundStyle(color)
            }
        }
    }

    private func line(_ r: TodayRow) -> some View {
        Button { open(r.go) } label: {
            HStack(spacing: 11) {
                Image(systemName: r.icon).font(.subheadline)
                    .frame(width: 34, height: 34)
                    .background((r.red ? look.danger : look.accent).opacity(0.13), in: RoundedRectangle(cornerRadius: 10))
                    .foregroundStyle(r.red ? look.danger : look.accent)
                VStack(alignment: .leading, spacing: 1) {
                    Text(r.title).font(.subheadline.weight(.semibold)).lineLimit(1).foregroundStyle(Color.primary)
                    Text(r.detail).font(.caption).lineLimit(2).foregroundStyle(r.red ? look.danger : look.textSecondary)
                }
                Spacer(minLength: 4)
                if let at = r.at, !r.red {
                    Text(at.formatted(date: .omitted, time: .shortened)).font(.caption2).foregroundStyle(look.textSecondary)
                }
                Image(systemName: "chevron.right").font(.caption2).foregroundStyle(look.textSecondary)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private var decideCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            header("Decide today", data.decide.count, data.decide.isEmpty ? look.success : look.warning)
            if data.decide.isEmpty {
                Text(loaded ? "Nothing is waiting on you." : "Reading…").font(.subheadline).foregroundStyle(look.textSecondary)
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) { ForEach(data.groups) { g in Chip(text: g.id + "  \(g.count)", color: look.accent) } }
                }
                ForEach(data.decide.prefix(4)) { i in
                    line(TodayRow(icon: i.icon, title: i.title, detail: i.module + " · " + i.detail, go: .approvals, red: i.waitingDays >= 7))
                }
                Button { open(.approvals) } label: {
                    Text(data.decide.count > 4 ? "Open all (\(data.decide.count))" : "Approve or reject").frame(maxWidth: .infinity)
                }
                .buttonStyle(.glassProminent)
            }
        }
        .lookCard(cornerRadius: 22, padding: 16)
    }

    private var attentionCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            header("Needs your attention", data.attention.count, data.attention.isEmpty ? look.success : look.danger)
            if data.attention.isEmpty {
                Text(loaded ? "Nothing is late or stuck." : "Reading…").font(.subheadline).foregroundStyle(look.textSecondary)
            }
            ForEach(data.attention) { r in line(r) }
        }
        .lookCard(cornerRadius: 22, padding: 16)
    }

    private var scheduleCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            header("Today's schedule", data.schedule.count, look.accent)
            if data.schedule.isEmpty {
                Text(loaded ? "Nothing is listed for today." : "Reading…").font(.subheadline).foregroundStyle(look.textSecondary)
            }
            ForEach(data.schedule) { r in line(r) }
        }
        .lookCard(cornerRadius: 22, padding: 16)
    }

    private var presentCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            header("Present now", nil, look.success)
            ForEach(data.present) { p in presentRow(p) }
        }
        .lookCard(cornerRadius: 22, padding: 16)
    }

    private func presentRow(_ p: PresentRow) -> some View {
        var parts: [String] = []
        if p.notIn > 0 { parts.append("\(p.notIn) not in yet") }
        if p.onLeave > 0 { parts.append("\(p.onLeave) on leave") }
        if p.absent > 0 { parts.append("\(p.absent) absent") }
        let share = p.total == 0 ? 0 : Double(p.present) / Double(p.total)
        return Button { open(.tab(.attendance)) } label: {
            VStack(alignment: .leading, spacing: 5) {
                HStack {
                    Text(p.company).font(.subheadline.weight(.semibold)).lineLimit(1).foregroundStyle(Color.primary)
                    Spacer()
                    Text("\(p.present) / \(p.total)").font(.subheadline.weight(.bold)).foregroundStyle(share >= 0.5 ? look.success : look.warning)
                }
                ProgressView(value: share).tint(look.success)
                if !parts.isEmpty { Text(parts.joined(separator: " · ")).font(.caption).foregroundStyle(look.textSecondary) }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - A task's people as a cluster of faces

struct TaskPeopleCluster: View {
    let task: TaskItem
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @Query private var checklist: [ChecklistItem]
    @Query private var comments: [TaskComment]
    @Query private var files: [TaskFile]
    @Query private var expenses: [Expense]
    @Query private var meetings: [Meeting]

    init(task: TaskItem) {
        self.task = task
        let id = task.id
        _checklist = Query(filter: #Predicate<ChecklistItem> { $0.taskID == id && !$0.deleted })
        _comments = Query(filter: #Predicate<TaskComment> { $0.taskID == id })
        _files = Query(filter: #Predicate<TaskFile> { $0.taskID == id && !$0.deleted })
        _expenses = Query(filter: #Predicate<Expense> { $0.taskID == id && !$0.deleted })
        _meetings = Query(filter: #Predicate<Meeting> { $0.taskID == id && !$0.deleted })
    }

    private var people: [String] {
        var out: [String] = []
        for u in [task.createdBy] + task.assignees where !u.isEmpty && !out.contains(u) { out.append(u) }
        return out
    }

    private struct Mark { let label: String; let color: Color; let symbol: String }

    private func mark(_ u: String) -> Mark {
        if u == task.createdBy && !task.assignees.contains(u) { return Mark(label: "Created it", color: look.accent, symbol: "star.fill") }
        if task.doneBy[u] != nil || (task.isDone && task.assignees.count <= 1) { return Mark(label: "Done", color: look.success, symbol: "checkmark") }
        if !task.needsAcceptance || u == task.createdBy { return Mark(label: "Working on it", color: look.accent, symbol: "") }
        guard let a = task.acceptance[u] else { return Mark(label: "Waiting", color: look.warning, symbol: "hourglass") }
        if a.hasPrefix("accepted") { return Mark(label: "Accepted", color: look.accent, symbol: "checkmark") }
        return Mark(label: "Declined", color: look.danger, symbol: "xmark")
    }

    private func face(_ u: String, _ index: Int) -> some View {
        let sizes: [CGFloat] = [64, 52, 46, 42, 40, 38]
        let s = index < sizes.count ? sizes[index] : 38
        let m = mark(u)
        let avatar = u == engine.me ? engine.myAvatar : engine.contact(u)?.avatar
        let name = u == engine.me ? String(localized: "You") : (engine.name(of: u).split(separator: " ").first.map(String.init) ?? engine.name(of: u))
        return VStack(spacing: 3) {
            AvatarView(name: engine.name(of: u), imageData: avatar, size: s)
                .padding(3)
                .overlay(Circle().stroke(m.color, lineWidth: 2.5))
                .overlay(alignment: .bottomTrailing) { badge(m) }
            Text(name).font(.caption.weight(.semibold)).lineLimit(1)
            Text(LocalizedStringKey(m.label)).font(.caption2).foregroundStyle(m.color).lineLimit(1)
        }
        .frame(width: s + 30)
    }

    @ViewBuilder
    private func badge(_ m: Mark) -> some View {
        if !m.symbol.isEmpty {
            Image(systemName: m.symbol).font(.system(size: 9, weight: .bold)).foregroundStyle(.white)
                .frame(width: 18, height: 18).background(m.color, in: Circle())
        }
    }

    private func bubble(_ icon: String, _ title: LocalizedStringKey, _ value: String) -> some View {
        HStack(spacing: 7) {
            Image(systemName: icon).font(.caption).frame(width: 28, height: 28).background(Color(.systemBackground), in: Circle()).foregroundStyle(look.accent)
            VStack(alignment: .leading, spacing: 0) {
                Text(title).font(.caption2).foregroundStyle(look.textSecondary)
                Text(value).font(.caption.weight(.bold))
            }
        }
        .padding(.leading, 6).padding(.trailing, 12).padding(.vertical, 5)
        .background(look.accent.opacity(0.10), in: Capsule())
    }

    var body: some View {
        let list = people
        let done = checklist.filter(\.done).count
        let spent = expenses.reduce(0.0) { $0 + $1.amount }
        VStack(alignment: .leading, spacing: 10) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .bottom, spacing: 8) {
                    ForEach(Array(list.prefix(10).enumerated()), id: \.element) { i, u in face(u, i) }
                }
                .padding(.vertical, 2)
            }
            if task.assignees.isEmpty { Text("Everyone in the chat").font(.caption).foregroundStyle(look.textSecondary) }
            Text("Connected to this task").font(.caption).foregroundStyle(look.textSecondary)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    bubble("checklist", "Checklist", checklist.isEmpty ? "—" : "\(done)/\(checklist.count)")
                    bubble("paperclip", "Files", files.isEmpty ? "—" : "\(files.count)")
                    bubble("text.bubble", "Comments", comments.isEmpty ? "—" : "\(comments.count)")
                    bubble("indianrupeesign", "Expenses", spent == 0 ? "—" : Fin.money(spent))
                    bubble("person.3", "Meetings", meetings.isEmpty ? "—" : "\(meetings.count)")
                }
            }
        }
        .padding(.vertical, 4)
    }
}

// MARK: - The extra facts on a task card

/// Under a task's chips in the list: state and priority, files, expenses and when it last changed.
struct TaskCardFacts: View {
    let task: TaskItem
    @Environment(\.look) private var look
    @Query private var files: [TaskFile]
    @Query private var expenses: [Expense]

    init(task: TaskItem) {
        self.task = task
        let id = task.id
        _files = Query(filter: #Predicate<TaskFile> { $0.taskID == id && !$0.deleted })
        _expenses = Query(filter: #Predicate<Expense> { $0.taskID == id && !$0.deleted })
    }

    var body: some View {
        let spent = expenses.reduce(0.0) { $0 + $1.amount }
        HStack(spacing: 6) {
            Chip(text: task.status.title, icon: task.status.icon, color: task.isDone ? look.success : (task.status == .inProgress ? look.accent : look.textSecondary))
            if !files.isEmpty { Chip(text: "\(files.count)", icon: "paperclip", color: look.textSecondary) }
            if spent > 0 { Chip(text: Fin.money(spent), icon: "indianrupeesign", color: look.textSecondary) }
            Spacer(minLength: 0)
            Text(task.updatedAt.formatted(.relative(presentation: .named))).font(.caption2).foregroundStyle(look.textSecondary).lineLimit(1)
        }
        .lineLimit(1)
    }
}

// MARK: - Law Pro: a month of hearings and deadlines

struct LawCalendarView: View {
    let lines: [LawDiaryLine]
    var open: (String) -> Void
    @Environment(\.look) private var look
    @State private var month: Date = Calendar.current.date(from: Calendar.current.dateComponents([.year, .month], from: .now)) ?? .now
    @State private var picked: Date = Calendar.current.startOfDay(for: .now)

    private var cal: Calendar { Calendar.current }

    private var days: [Date] {
        let weekday = cal.component(.weekday, from: month)      // 1 = Sunday
        let back = (weekday + 5) % 7                            // Monday first
        let first = cal.date(byAdding: .day, value: -back, to: month) ?? month
        return (0..<42).compactMap { cal.date(byAdding: .day, value: $0, to: first) }
    }

    private func move(_ by: Int) { month = cal.date(byAdding: .month, value: by, to: month) ?? month }

    private func cell(_ d: Date, _ list: [LawDiaryLine]) -> some View {
        let on = cal.isDate(d, inSameDayAs: picked)
        let today = cal.isDateInToday(d)
        let inMonth = cal.isDate(d, equalTo: month, toGranularity: .month)
        let hasHearing = list.contains { !$0.isDeadline }
        let hasDeadline = list.contains { $0.isDeadline }
        let ink: Color = on ? .white : (inMonth ? Color.primary : Color.secondary.opacity(0.5))
        return Button { picked = cal.startOfDay(for: d) } label: {
            VStack(spacing: 3) {
                Text("\(cal.component(.day, from: d))").font(.subheadline.weight(list.isEmpty && !today ? .regular : .bold)).foregroundStyle(ink)
                HStack(spacing: 2) {
                    if hasHearing { Circle().fill(on ? Color.white : look.accent).frame(width: 5, height: 5) }
                    if hasDeadline { Circle().fill(on ? Color.white : Color.orange).frame(width: 5, height: 5) }
                }
                .frame(height: 5)
            }
            .frame(maxWidth: .infinity, minHeight: 42)
            .background(on ? look.accent : Color.clear, in: RoundedRectangle(cornerRadius: 11))
            .overlay(RoundedRectangle(cornerRadius: 11).stroke(today && !on ? look.accent : Color.clear, lineWidth: 1.5))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func row(_ l: LawDiaryLine) -> some View {
        let accent: Color = l.isDeadline ? .orange : look.accent
        let foot = [l.court, l.caseNo, l.advocate].filter { !$0.isEmpty }.joined(separator: " · ")
        return Button { open(l.matterID) } label: {
            HStack(spacing: 10) {
                RoundedRectangle(cornerRadius: 2).fill(accent).frame(width: 4, height: 38)
                VStack(alignment: .leading, spacing: 2) {
                    Text(l.matter).font(.subheadline.weight(.semibold)).lineLimit(1).foregroundStyle(Color.primary)
                    Text([l.isDeadline ? "Deadline" : "", l.purpose].filter { !$0.isEmpty }.joined(separator: " · "))
                        .font(.caption).foregroundStyle(l.isDeadline ? accent : Color.secondary).lineLimit(2)
                    if !foot.isEmpty { Text(foot).font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    var body: some View {
        let byDay = Dictionary(grouping: lines) { Att.key($0.day) }
        let chosen = (byDay[Att.key(picked)] ?? []).sorted { ($0.court + $0.matter) < ($1.court + $1.matter) }
        let matters = Set(chosen.filter { !$0.isDeadline }.map(\.matterID)).count
        let columns = Array(repeating: GridItem(.flexible(), spacing: 2), count: 7)
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Button { move(-1) } label: { Image(systemName: "chevron.left") }.buttonStyle(.borderless)
                Spacer()
                Text(month.formatted(.dateTime.month(.wide).year())).font(.headline)
                Spacer()
                Button("Today") { month = cal.date(from: cal.dateComponents([.year, .month], from: .now)) ?? .now; picked = cal.startOfDay(for: .now) }
                    .font(.caption.weight(.semibold)).buttonStyle(.borderless)
                Button { move(1) } label: { Image(systemName: "chevron.right") }.buttonStyle(.borderless)
            }
            HStack(spacing: 2) {
                ForEach(["M", "T", "W", "T", "F", "S", "S"].indices, id: \.self) { i in
                    Text(["M", "T", "W", "T", "F", "S", "S"][i]).font(.caption2).foregroundStyle(.secondary).frame(maxWidth: .infinity)
                }
            }
            LazyVGrid(columns: columns, spacing: 3) {
                ForEach(days, id: \.self) { d in cell(d, byDay[Att.key(d)] ?? []) }
            }
            HStack(spacing: 6) {
                Circle().fill(look.accent).frame(width: 7, height: 7); Text("Hearing").font(.caption2).foregroundStyle(.secondary)
                Circle().fill(Color.orange).frame(width: 7, height: 7).padding(.leading, 8); Text("Deadline").font(.caption2).foregroundStyle(.secondary)
            }
            Divider()
            Text(picked.formatted(.dateTime.weekday(.wide).day().month(.wide)) + (chosen.isEmpty ? "" : "  ·  \(chosen.count)")).font(.subheadline.weight(.bold))
            if matters > 1 {
                Label("\(matters) matters are listed on this day. Check the courts and times.", systemImage: "exclamationmark.triangle.fill")
                    .font(.caption).foregroundStyle(look.warning)
            }
            if chosen.isEmpty { Text("Nothing listed on this day.").font(.caption).foregroundStyle(.secondary) }
            ForEach(chosen) { l in row(l) }
        }
        .padding(.vertical, 4)
    }
}
