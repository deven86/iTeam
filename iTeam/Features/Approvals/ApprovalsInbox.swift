import SwiftUI
import SwiftData

// MARK: - One Approvals inbox
//
// Everything waiting on me, from every module, in one list: leave and duty swaps, attendance changes,
// holidays, roster duties, stock requirements, payments, refunds/claims, core approvals, task acceptances,
// society visitors and payment checks. Approve or reject in the row, or tap to open the exact item.
// "Waiting on others" lists what I raised that is still pending.

struct InboxItem: Identifiable {
    enum Open {
        case leave(id: String, company: String), changes(String), holidays(String)
        case req(BuildRecord), task(String), approval(String), fin(FinRecord), ledger(BizRecord), none
    }
    let id: String
    let module: String
    let icon: String
    let color: UInt32
    let title: String
    let detail: String
    var amount: Double? = nil
    let since: Date
    var company = ""
    /// Can be approved in the row (no form needed).
    var quick = true
    var approveTitle = "Approve"
    var rejectTitle = "Reject"
    var approve: (@MainActor () -> Void)? = nil
    var reject: (@MainActor (String) -> Void)? = nil
    var open: Open = .none
    var waitingDays: Int { max(0, Calendar.current.dateComponents([.day], from: since, to: .now).day ?? 0) }
    var overdue: Bool { waitingDays >= 1 }
}

@MainActor
enum Inbox {
    /// (waiting on me, raised by me and still waiting on others)
    static func load(_ e: SyncEngine) -> (forMe: [InboxItem], mine: [InboxItem]) {
        guard let ctx = e.context else { return ([], []) }
        var forMe: [InboxItem] = [], mine: [InboxItem] = []
        let me = e.me
        coreApprovals(e, ctx, me, &forMe, &mine)
        attendance(e, ctx, me, &forMe, &mine)
        stock(e, ctx, me, &forMe, &mine)
        finance(e, ctx, me, &forMe, &mine)
        ledger(e, ctx, me, &forMe, &mine)
        tasks(e, ctx, me, &forMe, &mine)
        society(e, ctx, me, &forMe)
        return (forMe.sorted { $0.since < $1.since }, mine.sorted { $0.since > $1.since })
    }

    static func count(_ e: SyncEngine) -> Int { load(e).forMe.count }

    /// For the bell on Chats: recounted only when something that can need a decision changed, at most every 5 s.
    private static var cached: (key: String, at: Date, n: Int) = ("", .distantPast, 0)
    static func cachedCount(_ e: SyncEngine, key: String) -> Int {
        if cached.key == key && Date.now.timeIntervalSince(cached.at) < 5 { return cached.n }
        if cached.key == key && Date.now.timeIntervalSince(cached.at) < 60 && !cached.key.isEmpty { return cached.n }
        let n = count(e)
        cached = (key, .now, n)
        return n
    }

    // MARK: Core approvals
    private static func coreApprovals(_ e: SyncEngine, _ ctx: ModelContext, _ me: String, _ forMe: inout [InboxItem], _ mine: inout [InboxItem]) {
        let all = (try? ctx.fetch(FetchDescriptor<Approval>())) ?? []
        for a in all where a.status == .pending {
            if a.approvers.contains(me) && a.decisions[me] == nil && a.requestedBy != me {
                forMe.append(InboxItem(id: "apr:" + a.id, module: "Approvals", icon: "checkmark.seal.fill", color: 0xFF9500,
                                       title: a.title, detail: "Asked by \(e.name(of: a.requestedBy))", amount: a.amount, since: a.createdAt,
                                       approve: { e.decide(a, approved: true, note: "", amount: a.amount) },
                                       reject: { n in e.decide(a, approved: false, note: n, amount: nil) }, open: .approval(a.id)))
            } else if a.requestedBy == me {
                let left = a.approvers.filter { a.decisions[$0] == nil }.map { e.name(of: $0) }
                mine.append(InboxItem(id: "apr:" + a.id, module: "Approvals", icon: "checkmark.seal.fill", color: 0xFF9500, title: a.title,
                                      detail: "Waiting for " + (left.isEmpty ? "a decision" : left.joined(separator: ", ")), amount: a.amount,
                                      since: a.createdAt, open: .approval(a.id)))
            }
        }
    }

    // MARK: Attendance, leave, holidays, roster, invitations
    private static func attendance(_ e: SyncEngine, _ ctx: ModelContext, _ me: String, _ forMe: inout [InboxItem], _ mine: inout [InboxItem]) {
        let recs = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { !$0.deleted && ($0.status == "pending" || $0.status == "waiting") }))) ?? []
        let today = Att.key(.now.addingTimeInterval(-86_400))
        var companies: [String: AttRecord] = [:]
        func comp(_ id: String) -> AttRecord? {
            if let c = companies[id] { return c }
            let c = e.attRecord(id); companies[id] = c; return c
        }
        for r in recs {
            guard let c = comp(r.companyID), !c.deleted else { continue }
            let cd = c.company, cname = cd.name
            let who = e.attRecord(r.memberID).map { $0.member.name.isEmpty ? e.name(of: $0.member.userID) : $0.member.name } ?? ""
            switch r.kind {
            case "leave":
                let l = r.leave
                let span = AttFmt.leaveSpan(l)
                let theirs = e.attRecord(r.memberID)?.member.userID ?? ""
                if cd.isStaff(me) && theirs != me {
                    let swapWaiting = e.leaveSwapCover(r)?.status == "waiting"
                    let overCasual = (cd.casualPerYear ?? 0) > 0 && LeaveRule.casual(cd, l, member: r.memberID, leaves: e.attAll("leave", company: r.companyID), except: r.id, waiting: false)?.over == true
                    let paid: Bool = l.late == true || overCasual ? false : l.paid
                    let note: String = swapWaiting ? " · colleague hasn't agreed to the duty swap yet" : (l.reason.isEmpty ? "" : " · " + l.reason) + (overCasual ? " · over the casual leave limit, will be unpaid" : "")
                    var it = InboxItem(id: "att:" + r.id, module: "Leave", icon: "beach.umbrella.fill", color: 0x5856D6,
                                       title: "\(who) — \(l.type) leave", detail: span + note, since: r.createdAt)
                    it.company = cname; it.quick = !swapWaiting
                    if !swapWaiting { it.approve = { e.attDecideLeave(r, approve: true, note: "", paid: paid) } }
                    let wasPaid = l.paid
                    it.reject = { n in e.attDecideLeave(r, approve: false, note: n, paid: wasPaid) }
                    it.open = .leave(id: r.id, company: r.companyID)
                    forMe.append(it)
                } else if theirs == me {
                    mine.append(InboxItem(id: "att:" + r.id, module: "Leave", icon: "beach.umbrella.fill", color: 0x5856D6,
                                          title: "My \(l.type) leave", detail: span + " · waiting for \(cname)", since: r.createdAt, company: cname,
                                          open: .leave(id: r.id, company: r.companyID)))
                }
            case "visit":
                let v = r.visit
                let when = v.from.formatted(date: .abbreviated, time: .shortened) + " – " + v.to.formatted(date: .omitted, time: .shortened)
                let theirs = e.attRecord(r.memberID)?.member.userID ?? ""
                if cd.isStaff(me) && theirs != me {
                    var it = InboxItem(id: "att:" + r.id, module: "Visits", icon: "car.fill", color: 0x34AADC,
                                       title: "\(who) — visit to \(v.place)", detail: when + (v.purpose.isEmpty ? "" : " · " + v.purpose), since: r.createdAt)
                    it.company = cname
                    it.approve = { e.attDecideVisit(r, approve: true, note: "") }
                    it.reject = { n in e.attDecideVisit(r, approve: false, note: n) }
                    forMe.append(it)
                } else if theirs == me {
                    mine.append(InboxItem(id: "att:" + r.id, module: "Visits", icon: "car.fill", color: 0x34AADC,
                                          title: "My visit to \(v.place)", detail: when + " · waiting for \(cname)", since: r.createdAt, company: cname))
                }
            case "change":
                if cd.ownerID == me && r.by != me {
                    forMe.append(InboxItem(id: "att:" + r.id, module: "Attendance", icon: "pencil.circle.fill", color: 0xFF9500,
                                           title: "Attendance change for \(who)", detail: Att.date(r.day).formatted(date: .abbreviated, time: .omitted) + (r.change.reason.isEmpty ? "" : " · " + r.change.reason),
                                           since: r.createdAt, company: cname,
                                           approve: { e.attDecideChange(r, approve: true, note: "") },
                                           reject: { n in e.attDecideChange(r, approve: false, note: n) }, open: .changes(r.companyID)))
                } else if r.by == me {
                    mine.append(InboxItem(id: "att:" + r.id, module: "Attendance", icon: "pencil.circle.fill", color: 0xFF9500,
                                          title: "Attendance change for \(who)", detail: "Waiting for the owner", since: r.createdAt, company: cname, open: .changes(r.companyID)))
                }
            case "holiday":
                let h = r.holiday
                if cd.ownerID == me && r.by != me {
                    forMe.append(InboxItem(id: "att:" + r.id, module: "Holidays", icon: "flag.fill", color: 0x007AFF,
                                           title: "Holiday “\(h.name)”", detail: Att.date(r.day).formatted(date: .abbreviated, time: .omitted) + " · proposed by \(e.name(of: r.by))",
                                           since: r.createdAt, company: cname,
                                           approve: { e.attSaveHoliday(company: c, existing: r, date: Att.date(r.day), name: h.name, type: h.type, status: "approved") },
                                           reject: { _ in e.attSaveHoliday(company: c, existing: r, date: Att.date(r.day), name: h.name, type: h.type, status: "rejected") },
                                           open: .holidays(r.companyID)))
                }
            case "roster":
                let d = r.roster
                guard d.type != "close" else { continue }
                if d.type == "cover" && d.toUser == me {
                    forMe.append(InboxItem(id: "att:" + r.id, module: "Roster", icon: "person.2.badge.gearshape.fill", color: 0x34C759,
                                           title: "Take charge for \(d.name)?", detail: d.notes.isEmpty ? "Handover" : d.notes, since: r.createdAt, company: cname,
                                           approveTitle: "Accept", rejectTitle: "Decline",
                                           approve: { rosterAnswer(e, r, c, accept: 1, reason: "") },
                                           reject: { n in rosterAnswer(e, r, c, accept: 2, reason: n.isEmpty ? "Not possible" : n) }))
                } else if d.type == "work" && d.userID == me && r.day >= today {
                    forMe.append(InboxItem(id: "att:" + r.id, module: "Roster", icon: "calendar.badge.clock", color: 0x34C759,
                                           title: d.title.isEmpty ? "New duty" : d.title,
                                           detail: Att.date(r.day).formatted(date: .abbreviated, time: .omitted) + " · " + Roster.span(d.start, d.end),
                                           since: r.createdAt, company: cname, approveTitle: "Accept", rejectTitle: "Decline",
                                           approve: { rosterAnswer(e, r, c, accept: 1, reason: "") },
                                           reject: { n in rosterAnswer(e, r, c, accept: 2, reason: n.isEmpty ? "Not possible" : n) }))
                } else if d.type == "cover" && d.userID == me {
                    mine.append(InboxItem(id: "att:" + r.id, module: "Roster", icon: "person.2.badge.gearshape.fill", color: 0x34C759,
                                          title: "Handover to \(d.toName)", detail: "Waiting for \(d.toName) to agree", since: r.createdAt, company: cname))
                }
            default: break
            }
        }
        // Company invitations to me not answered yet.
        let members = (try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "member" && !$0.deleted }))) ?? []
        for m in members where m.member.userID == me && m.member.accepted == nil {
            guard let c = comp(m.companyID), !c.deleted, c.company.ownerID != me, !c.company.isStaff(me) else { continue }
            forMe.append(InboxItem(id: "att:" + m.id, module: "Company", icon: "building.2.fill", color: 0x8E8E93,
                                   title: "Join \(c.company.name)?", detail: "Invitation to the team", since: m.createdAt, company: c.company.name,
                                   approveTitle: "Join", rejectTitle: "Decline",
                                   approve: { e.attAnswerInvite(m, accept: true) }, reject: { _ in e.attAnswerInvite(m, accept: false) }))
        }
    }

    private static func rosterAnswer(_ e: SyncEngine, _ r: AttRecord, _ c: AttRecord, accept: Int, reason: String) {
        var d = r.roster
        d.quiet = false; d.batch = ""
        d.accept = accept
        if accept == 2 { d.reason = reason }
        e.rosterSave(company: c, memberID: r.memberID, day: r.day, existing: r, d, loud: d.type == "cover")
    }

    // MARK: Stock requirements
    private static func stock(_ e: SyncEngine, _ ctx: ModelContext, _ me: String, _ forMe: inout [InboxItem], _ mine: inout [InboxItem]) {
        let reqs = (try? ctx.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.kind == "req" && !$0.deleted }))) ?? []
        for r in reqs where ReqFlow.isOpen(r) {
            let i = ReqFlow.index(r.status)
            let owner = e.reqOwner(r)
            let cname = e.attRecord(r.companyID)?.company.name ?? ""
            let onMe = owner == me || (owner.isEmpty && e.attRecord(r.companyID)?.company.isStaff(me) == true)
            let title = [r.f("code"), r.f("name"), [r.f("qty"), r.f("unit")].filter { !$0.isEmpty }.joined(separator: " ")].filter { !$0.isEmpty }.joined(separator: " · ")
            let amount = r.num("amount") > 0 ? r.num("amount") : nil
            if onMe {
                let icon: String = ReqFlow.icons[min(i, ReqFlow.icons.count - 1)]
                var it = InboxItem(id: "req:" + r.id, module: "Stock", icon: icon, color: 0xAF52DE,
                                   title: title.isEmpty ? "Requirement" : title, detail: "Step: \(r.status) · raised by \(r.f("an_r"))",
                                   amount: amount, since: ReqFlow.since(r))
                it.company = cname; it.quick = i == 0
                if i == 0 {
                    it.approve = {
                        var d = r.d; d["pnote"] = "Approved from Approvals"
                        e.reqAdvance(r, data: d)
                    }
                }
                it.reject = { n in e.reqCancel(r, reason: n.isEmpty ? "Rejected" : n) }
                it.open = .req(r)
                forMe.append(it)
            } else if r.f("a_r") == me {
                mine.append(InboxItem(id: "req:" + r.id, module: "Stock", icon: "cart.badge.plus", color: 0xAF52DE, title: title.isEmpty ? "Requirement" : title,
                                      detail: "At \(r.status)" + (owner.isEmpty ? "" : " · with \(e.name(of: owner))"), amount: amount,
                                      since: ReqFlow.since(r), company: cname, open: .req(r)))
            }
        }
    }

    // MARK: Finance payments
    private static func finance(_ e: SyncEngine, _ ctx: ModelContext, _ me: String, _ forMe: inout [InboxItem], _ mine: inout [InboxItem]) {
        let recs = (try? ctx.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.status == "pending" }))) ?? []
        for r in recs {
            let comp = e.attRecord(r.book)
            let cname = comp?.company.name ?? "Personal"
            let what = r.d.title.isEmpty ? (r.direction == "in" ? "Money in" : "Payment") : r.d.title
            if r.by != me && r.book != "personal" && comp?.company.ownerID == me {
                forMe.append(InboxItem(id: "fin:" + r.id, module: "Finance", icon: Currency.icon(".circle.fill"), color: 0x30B0C7,
                                       title: what, detail: "Asked by \(e.name(of: r.by))" + (r.d.party.isEmpty ? "" : " · " + r.d.party),
                                       amount: r.amount, since: r.createdAt, company: cname,
                                       approve: { e.finDecide(r, approve: true, note: "") },
                                       reject: { n in e.finDecide(r, approve: false, note: n) }, open: .fin(r)))
            } else if r.by == me {
                mine.append(InboxItem(id: "fin:" + r.id, module: "Finance", icon: Currency.icon(".circle.fill"), color: 0x30B0C7,
                                      title: what, detail: "Waiting for the owner", amount: r.amount, since: r.createdAt, company: cname, open: .fin(r)))
            }
        }
    }

    // MARK: Refunds and money claims (Legal, Khata, Builder… ledgers)
    private static func ledger(_ e: SyncEngine, _ ctx: ModelContext, _ me: String, _ forMe: inout [InboxItem], _ mine: inout [InboxItem]) {
        let recs = (try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { !$0.deleted && ($0.status == "Claimed" || $0.status == "Owner approved") }))) ?? []
        for r in recs {
            guard let k = Ledger.kind(r.kind) else { continue }
            let company = r.extra["company"] ?? ""
            let cname = e.attRecord(company)?.company.name ?? ""
            let needsOwner = Ledger.needsOwner(r, engine: e)
            let detail = "\(k.title) · entered by \(r.extra["byName"] ?? e.name(of: r.ownerID))"
            if !company.isEmpty && needsOwner && e.ledgerIsOwner(company: company, user: me) {
                forMe.append(InboxItem(id: "led:" + r.id, module: "Refunds", icon: k.icon, color: 0xFF2D55, title: r.title, detail: detail + " · above the refund limit",
                                       amount: r.amount, since: r.updatedAt, company: cname,
                                       approve: { e.ledgerDecide(r, status: "Owner approved") },
                                       reject: { _ in e.ledgerDecide(r, status: "Rejected") }, open: .ledger(r)))
            } else if !company.isEmpty && !needsOwner && r.ownerID != me && e.ledgerCanConfirm(company: company, user: me) {
                forMe.append(InboxItem(id: "led:" + r.id, module: "Accounts", icon: k.icon, color: 0xFF2D55, title: r.title, detail: detail,
                                       amount: r.amount, since: r.updatedAt, company: cname, approveTitle: "Confirm",
                                       approve: { e.ledgerDecide(r, status: "Confirmed") },
                                       reject: { _ in e.ledgerDecide(r, status: "Rejected") }, open: .ledger(r)))
            } else if r.ownerID == me {
                mine.append(InboxItem(id: "led:" + r.id, module: "Accounts", icon: k.icon, color: 0xFF2D55, title: r.title,
                                      detail: needsOwner ? "Waiting for the owner" : "Waiting for accounts to confirm", amount: r.amount,
                                      since: r.updatedAt, company: cname, open: .ledger(r)))
            }
        }
    }

    // MARK: Tasks to accept
    private static func tasks(_ e: SyncEngine, _ ctx: ModelContext, _ me: String, _ forMe: inout [InboxItem], _ mine: inout [InboxItem]) {
        let all = (try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted && $0.needsAcceptance }))) ?? []
        for t in all where !t.isDone {
            if t.awaitsMe(me) {
                forMe.append(InboxItem(id: "task:" + t.id, module: "Tasks", icon: "checklist", color: 0x007AFF, title: t.title,
                                       detail: "Assigned by \(e.name(of: t.createdBy))", since: t.createdAt, approveTitle: "Accept", rejectTitle: "Decline",
                                       approve: { e.respondToTask(t, accept: true) },
                                       reject: { n in e.respondToTask(t, accept: false, note: n) }, open: .task(t.id)))
            } else if t.createdBy == me && !t.pendingAcceptance.isEmpty {
                mine.append(InboxItem(id: "task:" + t.id, module: "Tasks", icon: "checklist", color: 0x007AFF, title: t.title,
                                      detail: "Waiting for " + t.pendingAcceptance.map { e.name(of: $0) }.joined(separator: ", ") + " to accept",
                                      since: t.createdAt, open: .task(t.id)))
            }
        }
    }

    // MARK: Society visitors and payment checks
    private static func society(_ e: SyncEngine, _ ctx: ModelContext, _ me: String, _ forMe: inout [InboxItem]) {
        let recent = Date.now.addingTimeInterval(-12 * 3600)
        let recs = (try? ctx.fetch(FetchDescriptor<SocietyRecord>(predicate: #Predicate { !$0.deleted && ($0.status == "waiting" || $0.status == "verifying") }))) ?? []
        for r in recs {
            guard let s = e.socRecord(r.societyID) else { continue }
            if r.kind == "visitor", r.createdAt > recent, e.socRecord(r.unitID)?.unit.ownerUserID == me {
                let v = r.visitor
                forMe.append(InboxItem(id: "soc:" + r.id, module: "Society", icon: "door.left.hand.open", color: 0x5AC8FA,
                                       title: "\(v.purpose): \(v.name) at the gate", detail: s.society.name + (v.vehicle.isEmpty ? "" : " · " + v.vehicle),
                                       since: r.createdAt, company: s.society.name, approveTitle: "Let in", rejectTitle: "Deny",
                                       approve: { e.socAnswerVisitor(r, status: "approved") },
                                       reject: { n in e.socAnswerVisitor(r, status: "denied", note: n) }))
            } else if r.kind == "bill", r.status == "verifying", s.society.committee.contains(me) {
                let flat = e.socRecord(r.unitID)?.unit.label ?? ""
                forMe.append(InboxItem(id: "soc:" + r.id, module: "Society", icon: Currency.icon(".square.fill"), color: 0x5AC8FA,
                                       title: "Check payment — flat \(flat)", detail: s.society.name, since: r.updatedAt, company: s.society.name,
                                       approveTitle: "Received", rejectTitle: "Not received",
                                       approve: { e.socVerifyBill(r, ok: true) }, reject: { _ in e.socVerifyBill(r, ok: false) }))
            }
        }
    }
}

// MARK: - Screen

struct ApprovalsInboxView: View {
    var focus: String = ""
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    // These only make the list redraw when anything that can need a decision changes.
    @Query(filter: #Predicate<AttRecord> { $0.status == "pending" || $0.status == "waiting" }) private var att: [AttRecord]
    @Query private var approvals: [Approval]
    @Query(filter: #Predicate<FinRecord> { $0.status == "pending" }) private var fin: [FinRecord]
    @Query(filter: #Predicate<BuildRecord> { $0.kind == "req" }) private var reqs: [BuildRecord]
    @Query(filter: #Predicate<TaskItem> { $0.needsAcceptance }) private var tasks: [TaskItem]
    @State private var tab = 0
    @State private var module = ""
    @State private var company = ""
    @State private var opened: OpenBox?
    @State private var rejecting: InboxItem.ID?
    @State private var reason = ""
    @State private var confirmAll = false
    @State private var focused = false
    @State private var tick = 0

    struct OpenBox: Identifiable { let id: String; let open: InboxItem.Open }

    var body: some View {
        let _ = (att.count, approvals.count, fin.count, reqs.count, tasks.count, tick)
        let data = Inbox.load(engine)
        let source = tab == 0 ? data.forMe : data.mine
        let items = source.filter { (module.isEmpty || $0.module == module) && (company.isEmpty || $0.company == company) }
        let quick = items.filter { tab == 0 && $0.quick && $0.approve != nil }
        List {
            Section {
                Picker("Show", selection: $tab) {
                    Text("For me (\(data.forMe.count))").tag(0)
                    Text("Waiting on others (\(data.mine.count))").tag(1)
                }
                .pickerStyle(.segmented)
                filters(source)
            }
            .listRowBackground(Color.clear)
            if items.isEmpty {
                ContentUnavailableView(tab == 0 ? "Nothing waiting on you" : "Nothing waiting on others",
                                       systemImage: tab == 0 ? "checkmark.seal" : "hourglass",
                                       description: Text(tab == 0 ? "Leave, payments, requirements, duties and approvals from every module appear here." : "Requests you raised that are still pending appear here."))
            }
            ForEach(items) { it in row(it) }
        }
        .lookRows()
        .lookScreen()
        .navigationTitle("Approvals")
        .refreshable { await engine.sync(); tick += 1 }
        .toolbar {
            if quick.count > 1 {
                ToolbarItem(placement: .primaryAction) {
                    Button("Approve all (\(quick.count))") { confirmAll = true }
                }
            }
        }
        .confirmationDialog("Approve \(quick.count) simple item\(quick.count == 1 ? "" : "s")?", isPresented: $confirmAll, titleVisibility: .visible) {
            Button("Approve all \(quick.count)") {
                for it in quick { it.approve?() }
                Haptics.big(); tick += 1
            }
        } message: { Text("Only items that need no form are approved. Others stay in the list.") }
        .alert("Reason", isPresented: Binding(get: { rejecting != nil }, set: { if !$0 { rejecting = nil } })) {
            TextField("Why? (optional)", text: $reason)
            Button("Send", role: .destructive) {
                if let id = rejecting, let it = data.forMe.first(where: { $0.id == id }) { it.reject?(reason.trimmingCharacters(in: .whitespaces)); Haptics.warning() }
                rejecting = nil; reason = ""; tick += 1
            }
            Button("Cancel", role: .cancel) { rejecting = nil; reason = "" }
        }
        .sheet(item: $opened, onDismiss: { tick += 1 }) { box in OpenSheet(open: box.open) }
        .onAppear {
            guard !focused, !focus.isEmpty else { return }
            focused = true
            if let it = (data.forMe + data.mine).first(where: { $0.id == focus || $0.id.hasSuffix(":" + focus) }), canOpen(it.open) {
                opened = OpenBox(id: it.id, open: it.open)
            }
        }
    }

    @ViewBuilder private func filters(_ items: [InboxItem]) -> some View {
        let modules = Array(Set(items.map(\.module))).sorted()
        let companies = Array(Set(items.map(\.company).filter { !$0.isEmpty })).sorted()
        if modules.count > 1 || companies.count > 1 {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    if companies.count > 1 {
                        Menu {
                            Button("All companies") { company = "" }
                            ForEach(companies, id: \.self) { c in Button(c) { company = c } }
                        } label: { chip(company.isEmpty ? "All companies" : company, on: !company.isEmpty, icon: "building.2") }
                    }
                    chipButton("All", on: module.isEmpty) { module = "" }
                    ForEach(modules, id: \.self) { m in chipButton(m, on: module == m) { module = module == m ? "" : m } }
                }
            }
        }
    }

    private func chipButton(_ t: String, on: Bool, _ act: @escaping () -> Void) -> some View {
        Button { Haptics.tap(); act() } label: { chip(t, on: on, icon: nil) }.buttonStyle(.plain)
    }

    private func chip(_ t: String, on: Bool, icon: String?) -> some View {
        HStack(spacing: 4) {
            if let icon { Image(systemName: icon) }
            Text(t)
        }
        .font(.subheadline.weight(.medium))
        .padding(.horizontal, 12).padding(.vertical, 6)
        .background(on ? Color.accentColor.opacity(0.2) : Color.secondary.opacity(0.12), in: Capsule())
    }

    private func canOpen(_ o: InboxItem.Open) -> Bool {
        if case .none = o { return false }
        return true
    }

    @ViewBuilder private func row(_ it: InboxItem) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Button { if canOpen(it.open) { opened = OpenBox(id: it.id, open: it.open) } } label: { rowHead(it) }
                .buttonStyle(.plain)
            if tab == 0, it.approve != nil || it.reject != nil { rowButtons(it) }
        }
        .padding(.vertical, 4)
    }

    private func rowHead(_ it: InboxItem) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: it.icon)
                .font(.system(size: 17, weight: .semibold)).foregroundStyle(.white)
                .frame(width: 38, height: 38)
                .background(Color(hex: it.color), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            VStack(alignment: .leading, spacing: 3) {
                Text(it.title).font(.body.weight(.semibold)).lineLimit(2)
                Text(it.detail).font(.footnote).foregroundStyle(look.textSecondary).lineLimit(3)
                HStack(spacing: 6) {
                    Text(it.module).font(.caption.weight(.medium))
                    if !it.company.isEmpty { Text("· " + it.company).font(.caption).lineLimit(1) }
                    Text("· " + waitText(it)).font(.caption.weight(it.overdue ? .bold : .regular)).foregroundStyle(it.overdue ? Color.red : look.textSecondary)
                }
                .foregroundStyle(look.textSecondary)
            }
            Spacer(minLength: 4)
            VStack(alignment: .trailing, spacing: 4) {
                if let a = it.amount { Text(Money.format(a)).font(.subheadline.weight(.semibold)) }
                if canOpen(it.open) { Image(systemName: "chevron.right").font(.caption).foregroundStyle(look.textSecondary) }
            }
        }
        .contentShape(Rectangle())
    }

    private func waitText(_ it: InboxItem) -> String {
        let d = it.waitingDays
        return d == 0 ? "today" : d == 1 ? "waiting 1 day" : "waiting \(d) days"
    }

    private func rowButtons(_ it: InboxItem) -> some View {
        HStack(spacing: 10) {
            if let ap = it.approve, it.quick {
                Button { ap(); Haptics.success(); tick += 1 } label: { Label(it.approveTitle, systemImage: "checkmark") .frame(maxWidth: .infinity) }
                    .buttonStyle(.glassProminent).tint(.green)
            } else if canOpen(it.open) {
                Button { opened = OpenBox(id: it.id, open: it.open) } label: { Label("Open to decide", systemImage: "arrow.up.forward.square").frame(maxWidth: .infinity) }
                    .buttonStyle(.glassProminent)
            }
            if it.reject != nil {
                Button(role: .destructive) { reason = ""; rejecting = it.id } label: { Label(it.rejectTitle, systemImage: "xmark").frame(maxWidth: .infinity) }
                    .buttonStyle(.glass)
            }
        }
        .font(.subheadline.weight(.semibold))
    }
}

/// The exact item, opened from the inbox.
private struct OpenSheet: View {
    let open: InboxItem.Open
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        switch open {
        case .leave(let id, let company): NavigationStack { AttLeaveDetail(leaveID: id, companyID: company).toolbar { done } }
        case .changes(let c): NavigationStack { AttChangesView(companyID: c).toolbar { done } }
        case .holidays(let c): NavigationStack { AttHolidaysView(companyID: c).toolbar { done } }
        case .req(let r): NavigationStack { ReqDetailView(r: r).toolbar { done } }
        case .task(let id): NavigationStack { TaskDetailView(taskID: id).toolbar { done } }
        case .approval(let id): NavigationStack { ScrollView { ApprovalCard(approvalID: id).padding() }.navigationTitle("Approval").toolbar { done } }
        case .fin(let r): NavigationStack { FinApproveView(record: r) }
        case .ledger(let r): LedgerDecide(r: r)
        case .none: EmptyView()
        }
    }

    @ToolbarContentBuilder private var done: some ToolbarContent {
        ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
    }
}

/// Bell with the number of things waiting on me (top of Chats).
struct ApprovalsBell: View {
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var router: Router
    @Query(filter: #Predicate<AttRecord> { $0.status == "pending" || $0.status == "waiting" }) private var att: [AttRecord]
    @Query private var approvals: [Approval]
    @Query(filter: #Predicate<FinRecord> { $0.status == "pending" }) private var fin: [FinRecord]
    @Query(filter: #Predicate<BuildRecord> { $0.kind == "req" }) private var reqs: [BuildRecord]
    @Query(filter: #Predicate<TaskItem> { $0.needsAcceptance }) private var tasks: [TaskItem]

    var body: some View {
        let key = "\(att.count)-\(att.map(\.status).joined().count)-\(approvals.count)-\(fin.count)-\(reqs.filter { ReqFlow.isOpen($0) }.count)-\(tasks.count)"
        let n = Inbox.cachedCount(engine, key: key)
        Button { router.openItem = Router.OpenItem(kind: "approvals", module: "", id: "") } label: {
            Image(systemName: n > 0 ? "checkmark.seal.fill" : "checkmark.seal")
                .overlay(alignment: .topTrailing) { if n > 0 { CountBadge(count: n).offset(x: 10, y: -8) } }
        }
        .accessibilityLabel(n > 0 ? "Approvals, \(n) waiting" : "Approvals")
    }
}
