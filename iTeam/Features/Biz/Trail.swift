import SwiftData
import SwiftUI

// MARK: - 🔗 Trail and 💰 Money ledger — on any record, in any module
//
// Trail: connect a meeting to the task it started, the task to the legal matter it became, and so on:
//   ● Meeting —— ● Task —— ● Legal matter ——
// Money ledger: advances, payments, refunds (both ways), cancellation charges and credits against one record,
// at any stage. Whoever enters money only *claims* it; it counts when Accounts confirms it.
//
// Both ride on the shared record engine (BizRecord): module "trail" / "ledger", synced in the chat of the record
// they belong to, so everyone who can see that record sees them. Same on Android (Trail.kt).

/// "task:<id>", "meeting:<id>", "biz:<id>", "req:<id>"
enum RecKey {
    static func task(_ id: String) -> String { "task:" + id }
    static func meeting(_ id: String) -> String { "meeting:" + id }
    static func biz(_ id: String) -> String { "biz:" + id }
    static func req(_ id: String) -> String { "req:" + id }
    static func build(_ id: String) -> String { "build:" + id }
    static func event(_ id: String) -> String { "event:" + id }
    static func fin(_ id: String) -> String { "fin:" + id }
    static func parts(_ key: String) -> (type: String, id: String) {
        let p = key.split(separator: ":", maxSplits: 1).map(String.init)
        return (p.first ?? "", p.count > 1 ? p[1] : "")
    }
    static func icon(_ key: String) -> String {
        switch parts(key).type {
        case "task": "checklist"
        case "meeting": "person.3.fill"
        case "req": "shippingbox.fill"
        case "build": "hammer.fill"
        case "crm": "person.crop.circle.badge.checkmark"
        case "gym": "dumbbell.fill"
        case "event": "calendar.badge.plus"
        case "fin": "banknote.fill"
        default: "folder.fill"
        }
    }
    static func label(_ key: String) -> String {
        switch parts(key).type {
        case "task": "Task"
        case "meeting": "Meeting"
        case "req": "Requirement"
        case "build": "Builder"
        case "event": "Event"
        case "fin": "Money entry"
        case "crm": "Lead"
        case "gym": "Gym member"
        default: "Record"
        }
    }
}

@MainActor
extension SyncEngine {
    /// Is this record on my phone (so I may see its name and open it)?
    func trailExists(_ key: String) -> Bool {
        let (type, id) = RecKey.parts(key)
        switch type {
        case "task": return ((try? context.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.id == id })))?.first) != nil
        case "meeting": return ((try? context.fetch(FetchDescriptor<Meeting>(predicate: #Predicate { $0.id == id })))?.first) != nil
        case "req", "build": return bRecord(id) != nil
        case "crm": return ((try? context.fetch(FetchDescriptor<CRMLead>(predicate: #Predicate { $0.id == id })))?.first) != nil
        case "gym": return ((try? context.fetch(FetchDescriptor<GymMember>(predicate: #Predicate { $0.id == id })))?.first) != nil
        case "fin": return finEntry(id) != nil
        default: return ((try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == id })))?.first) != nil
        }
    }

    /// A Finance entry by id (a step in a trail can be a money entry).
    func finEntry(_ id: String) -> FinRecord? {
        ((try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.id == id })))?.first).flatMap { $0.deleted ? nil : $0 }
    }

    func trailConnect(from: String, fromTitle: String, to: String, toTitle: String, convID: String) {
        guard from != to else { return }
        var p = BizPayload(BizRecord(id: "trl_" + UUID().uuidString))
        p.module = "trail"; p.kind = "link"; p.parentID = from; p.subtitle = to
        p.title = fromTitle + " → " + toTitle
        p.extra = ["fromTitle": fromTitle, "toTitle": toTitle, "byName": myName]
        p.date = .now; p.at = .now
        saveBiz(p, convID: convID)
    }

    func trailRemove(_ link: BizRecord) {
        var p = BizPayload(link); p.deleted = true; p.at = .now
        saveBiz(p, convID: link.convID)
    }

    /// Who made the thing behind a trail key ("" when it is not on this phone, or has no single owner).
    func trailOwner(_ key: String) -> String {
        let (type, id) = RecKey.parts(key)
        switch type {
        case "task": return ((try? context.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.id == id })))?.first)?.createdBy ?? ""
        case "meeting": return ((try? context.fetch(FetchDescriptor<Meeting>(predicate: #Predicate { $0.id == id })))?.first)?.createdBy ?? ""
        case "req", "build": return bRecord(id)?.ownerID ?? ""
        case "crm": return ((try? context.fetch(FetchDescriptor<CRMLead>(predicate: #Predicate { $0.id == id })))?.first)?.ownerID ?? ""
        case "gym": return ""
        case "fin": return finEntry(id)?.by ?? ""
        default: return ((try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == id })))?.first)?.ownerID ?? ""
        }
    }

    /// May this person take this one connection away? The person who made it, the owner of either thing it joins,
    /// or an admin of the group it lives in (his rule, 10 Dec 2026). Checked on every phone that receives the change.
    func trailCanCut(_ link: BizRecord, user: String) -> Bool {
        if link.ownerID == user { return true }
        if trailOwner(link.parentID) == user || trailOwner(link.subtitle) == user { return true }
        if let c = conversation(link.convID), c.isGroup, let m = c.members.first(where: { $0.id == user }), m.role != .member { return true }
        return false
    }

    /// Takes ONE connection away. The two things stay as they are; the connection stays listed as
    /// "Disconnected by … · date" for everyone in that chat.
    func trailCut(_ link: BizRecord) {
        var p = BizPayload(link); p.deleted = true; p.at = .now
        var x = p.extra ?? [:]
        x["cut"] = "1"; x["cutBy"] = me; x["cutByName"] = myName; x["cutAt"] = String(Date.now.timeIntervalSinceReferenceDate)
        p.extra = x
        saveBiz(p, convID: link.convID)
    }

    // ---- Money ledger

    /// Who may confirm money for a company: the owner, admins, and anyone holding an "Accounts…" role (once accepted).
    func ledgerCanConfirm(company: String, user: String) -> Bool {
        guard let c = attRecord(company)?.company else { return true }
        if c.isStaff(user) { return true }
        return (c.roles ?? []).contains { $0.userID == user && $0.title.localizedCaseInsensitiveContains("account") && roleState($0, company: company).isEmpty }
    }
    func ledgerIsOwner(company: String, user: String) -> Bool { attRecord(company)?.company.ownerID == user }

    func ledgerAdd(key: String, title: String, convID: String, company: String, kind: String, amount: Double, mode: String, ref: String, note: String, date: Date) {
        var p = BizPayload(BizRecord(id: "ldg_" + UUID().uuidString))
        p.module = "ledger"; p.kind = kind; p.parentID = key; p.title = title; p.amount = amount; p.date = date
        p.status = "Claimed"; p.notes = note
        p.extra = ["company": company, "mode": mode, "ref": ref, "byName": myName]
        p.at = .now
        saveBiz(p, convID: convID)
    }

    // ---- Delete a money entry: kept in the record's archive (15 Dec 2026)

    private func ledgerFinance(_ id: String) -> FinRecord? {
        let fid = "fin_" + id
        return try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.id == fid })).first
    }
    private func finMine(_ f: FinRecord) -> Bool { f.by == me || f.book == "personal" || attRecord(f.book)?.company.ownerID == me }
    /// Why this entry cannot be deleted here, or nil when it can. The person who entered it deletes it; a confirmed
    /// entry also needs its Finance entry to be theirs to remove (else Accounts or the owner removes it in Finance first).
    func ledgerDeleteBlock(_ r: BizRecord) -> String? {
        if r.ownerID != me { return "Only \(r.extra["byName"] ?? name(of: r.ownerID)), who entered it, can delete it." }
        if r.status == "Confirmed", let f = ledgerFinance(r.id), !f.deleted, !finMine(f) {
            return "It is already confirmed and in Finance. Ask Accounts or the owner to delete it in Finance first."
        }
        return nil
    }
    /// Nothing is erased: the entry moves to "Deleted entries" under the record, with who and when, and can be restored.
    func ledgerDelete(_ r: BizRecord) {
        guard ledgerDeleteBlock(r) == nil else { return }
        var p = BizPayload(r); var x = r.extra
        x["deletedBy"] = myName; x["deletedAt"] = Date.now.formatted(date: .abbreviated, time: .shortened)
        p.extra = x; p.deleted = true; p.at = .now
        saveBiz(p, convID: r.convID)
        if let f = ledgerFinance(r.id), !f.deleted, finMine(f) { finDelete(f) }
        Haptics.success()
    }
    func ledgerRestore(_ r: BizRecord) {
        guard r.ownerID == me else { return }
        var p = BizPayload(r); var x = r.extra
        x["deletedBy"] = nil; x["deletedAt"] = nil; x["restoredBy"] = myName
        p.extra = x; p.deleted = false; p.at = .now
        saveBiz(p, convID: r.convID)
        if r.status == "Confirmed", let f = ledgerFinance(r.id), f.deleted, finMine(f) {
            finSave(f, book: f.book, date: f.date, amount: f.amount, direction: f.direction, status: f.status, category: f.category, data: f.d)
        }
        Haptics.success()
    }
    /// A deleted (or restored) money entry arrived from its author: the phone that put it into Finance follows.
    func ledgerFollow(_ r: BizRecord) {
        guard r.module == "ledger", r.status == "Confirmed", let f = ledgerFinance(r.id), f.by == me else { return }
        if r.deleted && !f.deleted { finDelete(f) }
        else if !r.deleted && f.deleted {
            finSave(f, book: f.book, date: f.date, amount: f.amount, direction: f.direction, status: f.status, category: f.category, data: f.d)
        }
    }

    /// Accounts confirms (or the owner approves a refund above the company limit first). Confirmed money goes to Finance.
    func ledgerDecide(_ r: BizRecord, status: String, proof: String = "") {
        var p = BizPayload(r)
        var x = r.extra
        if status == "Confirmed" { x["confirmedBy"] = myName; x["confirmedAt"] = Date.now.formatted(date: .abbreviated, time: .shortened); if !proof.isEmpty { x["proof"] = proof } }
        if status == "Owner approved" { x["approvedBy"] = myName }
        if status == "Rejected" { x["rejectedBy"] = myName }
        p.extra = x; p.status = status; p.at = .now
        saveBiz(p, convID: r.convID)
        guard status == "Confirmed", let k = Ledger.kind(r.kind), k.sign != 0 else { return }
        let company = x["company"] ?? ""
        var d = FinData(); d.title = "\(k.title) — \(r.title)"; d.mode = x["mode"] ?? "Cash"; d.reference = [x["ref"] ?? "", proof].filter { !$0.isEmpty }.joined(separator: " · ")
        d.note = r.notes; d.decidedBy = me
        finSave(nil, id: "fin_" + r.id, book: company.isEmpty ? "personal" : company, date: r.date ?? .now, amount: r.amount,
                direction: k.sign > 0 ? "in" : "out", status: "paid", category: k.category, data: d)
    }
}

enum Ledger {
    struct Kind: Identifiable { let id: String; let title: String; let sign: Int; let category: String; let icon: String }
    /// sign: +1 money came in, −1 money went out, 0 no cash moved.
    static let kinds: [Kind] = [
        .init(id: "advanceOut", title: "Advance paid", sign: -1, category: "Advance", icon: "arrow.up.right.circle.fill"),
        .init(id: "payOut", title: "Payment made", sign: -1, category: "Payment", icon: "arrow.up.circle.fill"),
        .init(id: "refundIn", title: "Refund received back", sign: 1, category: "Refund", icon: "arrow.uturn.down.circle.fill"),
        .init(id: "advanceIn", title: "Advance received", sign: 1, category: "Advance", icon: "arrow.down.left.circle.fill"),
        .init(id: "payIn", title: "Payment received", sign: 1, category: "Payment", icon: "arrow.down.circle.fill"),
        .init(id: "refundOut", title: "Refund paid back", sign: -1, category: "Refund", icon: "arrow.uturn.up.circle.fill"),
        .init(id: "cancelFee", title: "Cancellation charge", sign: 0, category: "Cancellation", icon: "xmark.circle.fill"),
        .init(id: "credit", title: "Kept as credit (no refund)", sign: 0, category: "Credit", icon: "creditcard.circle.fill"),
    ]
    static func kind(_ id: String) -> Kind? { kinds.first { $0.id == id } }
    static let modes = ["Cash", "UPI", "Bank", "Cheque", "Card", "RTGS", "NEFT"]
    /// A refund above the company's limit needs the owner before Accounts can confirm it.
    @MainActor static func needsOwner(_ r: BizRecord, engine: SyncEngine) -> Bool {
        guard r.kind == "refundOut" || r.kind == "refundIn", r.status == "Claimed" else { return false }
        guard let limit = engine.attRecord(r.extra["company"] ?? "")?.company.refundLimit, limit > 0 else { return false }
        return r.amount > limit
    }
}

// MARK: Disconnect one connection

/// Every connection of a trail, each with a plain "Disconnect" (asked 10 Dec 2026). Before, a step could only be
/// taken out by pressing and holding it, and only when the trail was one straight line.
struct TrailCutSheet: View {
    let links: [BizRecord]
    let cut: [BizRecord]
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var asking: BizRecord?

    static func byLine(_ l: BizRecord, _ engine: SyncEngine) -> String {
        let who = l.extra["cutBy"] == engine.me ? String(localized: "you") : (l.extra["cutByName"] ?? engine.name(of: l.deletedBy))
        let at = Double(l.extra["cutAt"] ?? "").map { Date(timeIntervalSinceReferenceDate: $0) } ?? l.updatedAt
        return String(localized: "Disconnected by") + " \(who) · \(at.formatted(date: .abbreviated, time: .shortened))"
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(links) { l in
                        HStack(alignment: .center) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(l.title).font(.subheadline)
                                Text("\(l.extra["byName"] ?? engine.name(of: l.ownerID)) · \(l.createdAt.formatted(date: .abbreviated, time: .shortened))").font(.caption2).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if engine.trailCanCut(l, user: engine.me) {
                                Button("Disconnect", role: .destructive) { asking = l }.buttonStyle(.bordered).controlSize(.small)
                            } else {
                                Image(systemName: "lock.fill").foregroundStyle(.tertiary)
                            }
                        }
                    }
                } header: { Text("Connections") } footer: {
                    Text("Disconnecting removes only that connection. Both items stay as they are, and everyone in the chat sees who disconnected it. A connection can be disconnected by the person who made it, the owner of either item, or an admin of the group.")
                }
                if !cut.isEmpty {
                    Section("Disconnected") {
                        ForEach(cut) { l in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(l.title).font(.subheadline).strikethrough().foregroundStyle(.secondary)
                                Text(Self.byLine(l, engine)).font(.caption2).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Disconnect")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .alert("Disconnect this connection?", isPresented: Binding(get: { asking != nil }, set: { if !$0 { asking = nil } }), presenting: asking) { l in
                Button("Disconnect", role: .destructive) { engine.trailCut(l); Haptics.success(); if links.count <= 1 { dismiss() } }
                Button("Cancel", role: .cancel) {}
            } message: { l in
                Text("“\(l.extra["fromTitle"] ?? "")” and “\(l.extra["toTitle"] ?? "")” both stay as they are. Only the connection between them is removed.")
            }
        }
    }
}

// MARK: Trail section

struct TrailSection: View {
    let key: String
    let title: String
    let convID: String
    @EnvironmentObject var engine: SyncEngine
    @Query(filter: #Predicate<BizRecord> { $0.module == "trail" && !$0.deleted }, sort: \BizRecord.createdAt) private var links: [BizRecord]
    @Query(filter: #Predicate<BizRecord> { $0.module == "trail" && $0.deleted }, sort: \BizRecord.updatedAt, order: .reverse) private var gone: [BizRecord]
    @State private var cutting = false
    @State private var picking = false
    @State private var open: TrailNode?
    @State private var newTask = false
    @State private var workflowBusy = false
    @State private var workflowShare: ShareItems?

    /// Everything connected to this record, directly or through other steps, oldest link first.
    private var chain: [BizRecord] {
        var seen: Set<String> = [key], out: [BizRecord] = [], grew = true
        while grew {
            grew = false
            for l in links where !out.contains(where: { $0.id == l.id }) && (seen.contains(l.parentID) || seen.contains(l.subtitle)) {
                out.append(l); seen.insert(l.parentID); seen.insert(l.subtitle); grew = true
            }
        }
        return out.sorted { $0.createdAt < $1.createdAt }
    }
    /// Steps in the order they follow each other (first step on the left).
    private var nodes: [TrailNode] {
        let c = chain
        if c.isEmpty { return [] }
        var titles: [String: String] = [:], kids: [String: [String]] = [:], hasParent = Set<String>(), order: [String] = []
        for l in c {
            if titles[l.parentID] == nil { order.append(l.parentID) }
            titles[l.parentID] = l.extra["fromTitle"] ?? ""
            if titles[l.subtitle] == nil { order.append(l.subtitle) }
            titles[l.subtitle] = l.extra["toTitle"] ?? ""
            kids[l.parentID, default: []].append(l.subtitle); hasParent.insert(l.subtitle)
        }
        var out: [TrailNode] = [], seen = Set<String>()
        var stack = Array(order.filter { !hasParent.contains($0) }.reversed())
        while let k = stack.popLast() {
            if seen.contains(k) { continue }
            seen.insert(k); out.append(TrailNode(id: k, title: titles[k] ?? ""))
            for ch in (kids[k] ?? []).reversed() { stack.append(ch) }
        }
        for k in order where !seen.contains(k) { out.append(TrailNode(id: k, title: titles[k] ?? "")) }
        return out
    }
    /// A simple line (no step with two next steps or two earlier steps) can be re-ordered.
    private var isLine: Bool {
        var outs: [String: Int] = [:], ins: [String: Int] = [:]
        for l in chain { outs[l.parentID, default: 0] += 1; ins[l.subtitle, default: 0] += 1 }
        return !outs.values.contains { $0 > 1 } && !ins.values.contains { $0 > 1 }
    }
    /// Replace the links so the steps follow this order.
    private func rewrite(_ order: [TrailNode]) {
        for l in chain { engine.trailRemove(l) }
        for i in order.indices.dropFirst() {
            let a = order[i - 1], b = order[i]
            engine.trailConnect(from: a.id, fromTitle: a.id == key ? title : a.title, to: b.id, toTitle: b.id == key ? title : b.title, convID: convID)
        }
        Haptics.success()
    }
    private func move(_ id: String, to target: Int) {
        var o = nodes
        guard let i = o.firstIndex(where: { $0.id == id }), target >= 0, target < o.count, target != i else { return }
        let n = o.remove(at: i); o.insert(n, at: target)
        rewrite(o)
    }
    private func drop(_ id: String) { rewrite(nodes.filter { $0.id != id }) }
    /// Connections that were disconnected (not the ones replaced when steps are re-ordered) and touch this trail.
    private var cutLinks: [BizRecord] {
        var ids: Set<String> = [key]
        for l in chain { ids.insert(l.parentID); ids.insert(l.subtitle) }
        return gone.filter { $0.extra["cut"] == "1" && (ids.contains($0.parentID) || ids.contains($0.subtitle)) }
    }

    @ViewBuilder private func nodeMenu(_ n: TrailNode, _ i: Int, count: Int) -> some View {
        if isLine {
            if i > 0 { Button { move(n.id, to: i - 1) } label: { Label("Move left (earlier)", systemImage: "arrow.left") } }
            if i < count - 1 { Button { move(n.id, to: i + 1) } label: { Label("Move right (later)", systemImage: "arrow.right") } }
            Button(role: .destructive) { drop(n.id) } label: { Label("Remove from this trail", systemImage: "minus.circle") }
        } else {
            Text("This trail has branches — it can't be re-ordered by dragging.")
        }
    }

    /// When a step has more than one next step, the line is not enough: show the branches as an outline.
    private var tree: [String] {
        var kids: [String: [String]] = [:], titles: [String: String] = [:], hasParent = Set<String>()
        for l in chain {
            kids[l.parentID, default: []].append(l.subtitle); hasParent.insert(l.subtitle)
            titles[l.parentID] = l.extra["fromTitle"] ?? ""; titles[l.subtitle] = l.extra["toTitle"] ?? ""
        }
        guard kids.values.contains(where: { $0.count > 1 }) else { return [] }
        var out: [String] = [], seen = Set<String>()
        var stack: [(String, Int)] = titles.keys.sorted().filter { !hasParent.contains($0) }.reversed().map { ($0, 0) }
        while let (k, depth) = stack.popLast() {
            if seen.contains(k) { continue }
            seen.insert(k)
            let name = k == key ? title : (engine.trailExists(k) ? (titles[k] ?? "") : "Private step")
            out.append(String(repeating: "      ", count: depth) + (depth > 0 ? "└ " : "● ") + name + (k == key ? "  ◀ this one" : ""))
            for ch in (kids[k] ?? []).reversed() { stack.append((ch, depth + 1)) }
        }
        return out
    }

    @ViewBuilder private func nodeCell(_ n: TrailNode, _ i: Int, _ ns: [TrailNode]) -> some View {
        let here = n.id == key, visible = here || engine.trailExists(n.id)
                            Button { if visible && !here { open = n } } label: {
                                VStack(spacing: 4) {
                                    Image(systemName: visible ? RecKey.icon(n.id) : "lock.fill").font(.caption.bold())
                                        .frame(width: 30, height: 30).background(here ? Color.accentColor : Color.accentColor.opacity(0.15), in: Circle())
                                        .foregroundStyle(here ? Color.white : Color.accentColor)
                                    Text(visible ? RecKey.label(n.id) : "Private").font(.caption2.bold()).foregroundStyle(.secondary)
                                    Text(visible ? (here ? title : n.title) : "Private step").font(.caption2).lineLimit(2).multilineTextAlignment(.center).frame(width: 84)
                                        .foregroundStyle(Color.primary)
                                }
                            }
                            .buttonStyle(.plain)
                            .contextMenu { nodeMenu(n, i, count: ns.count) }
                            .draggable(n.id)
                            .dropDestination(for: String.self) { items, _ in
                                guard isLine, let src = items.first, src != n.id, ns.contains(where: { $0.id == src }) else { return false }
                                move(src, to: i); return true
                            }
    }

    var body: some View {
        let ns = nodes
        Section {
            if !ns.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 0) {
                        ForEach(Array(ns.enumerated()), id: \.element.id) { i, n in
                            if i > 0 { Rectangle().fill(Color.accentColor.opacity(0.5)).frame(width: 22, height: 2) }
                            nodeCell(n, i, ns)
                        }
                    }
                    .padding(.vertical, 4)
                }
                if ns.count > 1 && isLine {
                    Text("Wrong order? Press and hold a step, then drag it left or right — or use Move left / Move right.").font(.caption2).foregroundStyle(.secondary)
                }
                let branches = tree
                if !branches.isEmpty {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Branches").font(.caption.bold()).foregroundStyle(.secondary)
                        ForEach(branches, id: \.self) { Text($0).font(.caption) }
                    }
                }
                DisclosureGroup("Full story (\(chain.count) link\(chain.count == 1 ? "" : "s"))") {
                    ForEach(chain) { l in
                        HStack(alignment: .top) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(l.title).font(.caption)
                                Text("\(l.extra["byName"] ?? engine.name(of: l.ownerID)) · \(l.createdAt.formatted(date: .abbreviated, time: .shortened))").font(.caption2).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if engine.trailCanCut(l, user: engine.me) { Button { cutting = true } label: { Image(systemName: "link.badge.minus") }.buttonStyle(.borderless).tint(.red) }
                        }
                    }
                    ShareMenu(title: "Trail — \(title)", text: { story }, label: "Share the full story", module: "iTeam")
                    Button {
                        workflowBusy = true
                        Task {
                            let all = ns.map { $0.id == key ? TrailNode(id: key, title: title) : $0 }
                            if let u = await WorkflowPDF.make(nodes: all, title: title, engine: engine) { workflowShare = ShareItems(items: [u]); Haptics.success() }
                            else { Haptics.warning() }
                            workflowBusy = false
                        }
                    } label: {
                        Label(workflowBusy ? "Making the PDF…" : "Whole workflow (PDF, with attachments)", systemImage: "doc.richtext.fill")
                    }
                    .disabled(workflowBusy)
                    .shareSheet($workflowShare)
                }
                .font(.caption.bold())
            }
            let cut = cutLinks
            if !cut.isEmpty {
                VStack(alignment: .leading, spacing: 3) {
                    Text("Disconnected").font(.caption.bold()).foregroundStyle(.secondary)
                    ForEach(cut.prefix(6)) { l in
                        Text("\(l.title) — \(TrailCutSheet.byLine(l, engine))").font(.caption2).foregroundStyle(.secondary)
                    }
                }
            }
            if !chain.isEmpty {
                Button { cutting = true } label: { Label("Disconnect a connection…", systemImage: "link.badge.minus") }
                    .sheet(isPresented: $cutting) { TrailCutSheet(links: chain, cut: cutLinks) }
            }
            // The sheets hang on this one row. On the Section they were copied onto every row of it, so one tap
            // asked for the same sheet several times at once.
            Button { picking = true } label: { Label("Connect to a meeting, task, record…", systemImage: "link.badge.plus") }
                .sheet(isPresented: $picking) { TrailPicker(fromKey: key, fromTitle: title, convID: convID) }
                .sheet(item: $open) { n in NavigationStack { TrailOpen(node: n).toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { open = nil } } } } }
            Button { newTask = true } label: { Label("Create a task from this", systemImage: "plus.rectangle.on.rectangle") }
                .alert("Create a task from this?", isPresented: $newTask) {
                    Button("Create") { makeTask() }
                    Button("Cancel", role: .cancel) {}
                } message: { Text("A task named “\(title)” is created in the same chat and connected as the next step. You can rename and assign it in Tasks.") }
        } header: { Text("Trail") } footer: {
            if ns.isEmpty { Text("Connect what led to this and what came out of it, so the whole story is in one line: meeting —— task —— matter.") }
        }
    }

    private func makeTask() {
        var d = SyncEngine.TaskDraft(); d.title = title; d.notes = "From: \(RecKey.label(key)) “\(title)”"
        let id = engine.createTask(d, in: engine.conversation(convID))
        engine.trailConnect(from: key, fromTitle: title, to: RecKey.task(id), toTitle: title, convID: convID)
        Haptics.success()
    }

    private var story: String {
        (["Trail — \(title)", ""] + chain.map { "• \($0.title) — \($0.extra["byName"] ?? "") · \($0.createdAt.formatted(date: .abbreviated, time: .shortened))" }).joined(separator: "\n")
    }
}

struct TrailNode: Identifiable, Hashable { let id: String; let title: String }

/// Opens the record behind a trail step.
private struct TrailOpen: View {
    let node: TrailNode
    @EnvironmentObject var engine: SyncEngine
    @Query private var biz: [BizRecord]
    init(node: TrailNode) {
        self.node = node
        let id = RecKey.parts(node.id).id
        _biz = Query(filter: #Predicate<BizRecord> { $0.id == id })
    }
    var body: some View {
        let (type, id) = RecKey.parts(node.id)
        switch type {
        case "task": TaskDetailView(taskID: id)
        case "meeting": MeetingDetailView(meetingID: id)
        case "req": if let r = engine.bRecord(id) { ReqDetailView(r: r) } else { Text("Not available") }
        case "build": if let r = engine.bRecord(id) { BuildDetail(r: r) } else { Text("Not available") }
        case "crm": CRMLeadDetailView(leadID: id)
        case "gym": GymMemberView(memberID: id)
        case "event": EventDetailView(eventID: id)
        case "fin": if let r = engine.finEntry(id) { FinEntryEditor(book: r.book, existing: r, direction: r.direction, pro: true) } else { Text("Not available") }
        default:
            if let r = biz.first, let spec = BizSpecs.spec(r.module) { BizParentView(spec: spec, recordID: r.id) } else { Text("Not available") }
        }
    }
}

/// Pick an existing meeting, task, record or requirement to connect.
private struct TrailPicker: View {
    let fromKey: String
    let fromTitle: String
    let convID: String
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<TaskItem> { !$0.deleted }, sort: \TaskItem.createdAt, order: .reverse) private var tasks: [TaskItem]
    @Query(sort: \Meeting.start, order: .reverse) private var meetings: [Meeting]
    @Query(filter: #Predicate<BizRecord> { $0.parentID == "" && !$0.deleted && $0.module != "trail" && $0.module != "ledger" }, sort: \BizRecord.createdAt, order: .reverse) private var records: [BizRecord]
    @Query(filter: #Predicate<BuildRecord> { $0.kind == "req" && !$0.deleted }, sort: \BuildRecord.createdAt, order: .reverse) private var reqs: [BuildRecord]
    @Query(filter: #Predicate<BuildRecord> { $0.kind != "req" && !$0.deleted }, sort: \BuildRecord.createdAt, order: .reverse) private var builds: [BuildRecord]
    @State private var tab = 0
    @State private var search = ""
    @State private var direction = 0

    private func hit(_ s: String) -> Bool { search.isEmpty || s.localizedCaseInsensitiveContains(search) }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Picker("Kind", selection: $tab) { Text("Tasks").tag(0); Text("Meetings").tag(1); Text("Records").tag(2); Text("Stock").tag(3); Text("Builder").tag(4) }.pickerStyle(.segmented)
                    Picker("It is", selection: $direction) { Text("The next step (came out of this)").tag(0); Text("An earlier step (led to this)").tag(1) }
                }
                Section { options }
            }
            .searchable(text: $search, prompt: "Search")
            .navigationTitle("Connect to…")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
    }


    @ViewBuilder private var options: some View {
        if tab == 0 { taskRows } else if tab == 1 { meetingRows } else if tab == 2 { recordRows } else if tab == 4 { buildRows } else { reqRows }
    }
    private var taskRows: some View { ForEach(tasks.filter { hit($0.title) && RecKey.task($0.id) != fromKey }.prefix(80)) { t in row(RecKey.task(t.id), t.title, t.createdAt.formatted(date: .abbreviated, time: .omitted)) } }
    private var meetingRows: some View { ForEach(meetings.filter { hit($0.title) && RecKey.meeting($0.id) != fromKey }.prefix(80)) { m in row(RecKey.meeting(m.id), m.title, m.start.formatted(date: .abbreviated, time: .shortened)) } }
    private var recordRows: some View { ForEach(records.filter { hit($0.title) && RecKey.biz($0.id) != fromKey }.prefix(80)) { r in row(RecKey.biz(r.id), r.title, BizSpecs.spec(r.module)?.title ?? r.module) } }
    private var buildRows: some View { ForEach(builds.filter { hit($0.title) && RecKey.build($0.id) != fromKey }.prefix(80)) { r in row(RecKey.build(r.id), r.title, r.kind.capitalized) } }
    private var reqRows: some View { ForEach(reqs.filter { hit($0.title) && RecKey.req($0.id) != fromKey }.prefix(80)) { r in row(RecKey.req(r.id), "\(r.f("code")) \(r.title)", r.status) } }

    private func row(_ key: String, _ title: String, _ sub: String) -> some View {
        Button {
            if direction == 0 { engine.trailConnect(from: fromKey, fromTitle: fromTitle, to: key, toTitle: title, convID: convID) }
            else { engine.trailConnect(from: key, fromTitle: title, to: fromKey, toTitle: fromTitle, convID: convID) }
            Haptics.success(); dismiss()
        } label: {
            HStack {
                Image(systemName: RecKey.icon(key)).foregroundStyle(.tint).frame(width: 26)
                VStack(alignment: .leading) { Text(title).foregroundStyle(Color.primary); Text(sub).font(.caption).foregroundStyle(.secondary) }
            }
        }
    }
}

// MARK: Money ledger section

struct LedgerSection: View {
    let key: String
    let title: String
    let convID: String
    let company: String
    var cancelled = false
    /// The record does not belong to one company (pet, gym, task…): the person picks Personal or a company for each entry.
    var choose = true
    @EnvironmentObject var engine: SyncEngine
    @Query private var entries: [BizRecord]
    @Query private var gone: [BizRecord]
    @State private var adding = false
    @State private var confirming: BizRecord?
    @State private var deleting: BizRecord?
    @State private var blocked: String?

    /// Cancelled with money still on one side and nothing settling it: say so.
    private func cancelWarning(out: Double, inn: Double) -> String? {
        let settled = entries.filter { $0.status != "Rejected" && ["cancelFee", "credit"].contains($0.kind) }.reduce(0.0) { $0 + $1.amount }
        let open = abs(inn - out) - settled
        guard open > 0.5 else { return nil }
        return out > inn
            ? "Cancelled, but \(BizSpecs.money(open)) is still paid out. Enter “Refund received back”, a cancellation charge, or keep it as credit."
            : "Cancelled, but \(BizSpecs.money(open)) is still held. Enter “Refund paid back”, a cancellation charge, or keep it as credit."
    }

    init(key: String, title: String, convID: String, company: String, cancelled: Bool = false, choose: Bool = true) {
        self.key = key; self.title = title; self.convID = convID; self.company = company; self.cancelled = cancelled; self.choose = choose
        _entries = Query(filter: #Predicate<BizRecord> { $0.module == "ledger" && $0.parentID == key && !$0.deleted }, sort: \BizRecord.createdAt)
        _gone = Query(filter: #Predicate<BizRecord> { $0.module == "ledger" && $0.parentID == key && $0.deleted }, sort: \BizRecord.createdAt)
    }

    var body: some View {
        let confirmed = entries.filter { $0.status == "Confirmed" }
        let out = confirmed.reduce(0.0) { $0 + ((Ledger.kind($1.kind)?.sign ?? 0) < 0 ? $1.amount : 0) }
        let inn = confirmed.reduce(0.0) { $0 + ((Ledger.kind($1.kind)?.sign ?? 0) > 0 ? $1.amount : 0) }
        let waiting = entries.filter { ["Claimed", "Owner approved"].contains($0.status) }
        Section {
            if !entries.isEmpty {
                HStack {
                    stat("Paid out", out); Divider(); stat("Received", inn); Divider(); stat("Net", inn - out)
                }
                if !waiting.isEmpty {
                    Label("\(waiting.count) entr\(waiting.count == 1 ? "y" : "ies") waiting for Accounts — not counted yet", systemImage: "hourglass").font(.caption.bold()).foregroundStyle(.orange)
                }
            }
            if cancelled, let warn = cancelWarning(out: out, inn: inn) {
                Label(warn, systemImage: "exclamationmark.triangle.fill").font(.caption.bold()).foregroundStyle(.red)
            }
            ForEach(entries) { r in
                let k = Ledger.kind(r.kind)
                Button { if ["Claimed", "Owner approved"].contains(r.status) { confirming = r } } label: {
                    HStack(alignment: .top) {
                        Image(systemName: k?.icon ?? "circle").foregroundStyle((k?.sign ?? 0) > 0 ? .green : (k?.sign ?? 0) < 0 ? .red : .gray)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(k?.title ?? r.kind) · \(BizSpecs.money(r.amount))").foregroundStyle(Color.primary)
                            Text([r.extra["mode"] ?? "", r.extra["ref"] ?? "", (r.date ?? r.createdAt).formatted(date: .abbreviated, time: .omitted), "by " + (r.extra["byName"] ?? engine.name(of: r.ownerID))]
                                .filter { !$0.isEmpty }.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
                            Text(statusLine(r)).font(.caption.bold()).foregroundStyle(r.status == "Confirmed" ? .green : r.status == "Rejected" ? .red : .orange)
                        }
                    }
                }
                .swipeActions(edge: .trailing) {
                    Button { if let why = engine.ledgerDeleteBlock(r) { blocked = why } else { deleting = r } } label: { Label("Delete", systemImage: "trash") }.tint(.red)
                }
            }
            if !gone.isEmpty {
                DisclosureGroup("Deleted entries (\(gone.count))") {
                    ForEach(gone) { r in
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(Ledger.kind(r.kind)?.title ?? r.kind) · \(BizSpecs.money(r.amount))").strikethrough().foregroundStyle(.secondary)
                            Text("Deleted by \(r.extra["deletedBy"] ?? engine.name(of: r.ownerID)) · \(r.extra["deletedAt"] ?? "")").font(.caption).foregroundStyle(.secondary)
                            if r.ownerID == engine.me { Button("Restore") { engine.ledgerRestore(r) }.font(.caption.bold()) }
                        }
                    }
                }
                .font(.footnote)
            }
            Button { adding = true } label: { Label("Advance, payment, refund or cancellation…", systemImage: Currency.icon(".circle")) }
                .confirmationDialog("Delete this money entry?", isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }), titleVisibility: .visible) {
                    Button("Delete (kept in Deleted entries)", role: .destructive) { if let d = deleting { engine.ledgerDelete(d) }; deleting = nil }
                } message: { Text("It leaves the totals and moves to “Deleted entries” here, with your name and the time. If it was confirmed, it leaves Finance too. You can restore it.") }
                .alert("Can't delete this here", isPresented: Binding(get: { blocked != nil }, set: { if !$0 { blocked = nil } })) { Button("OK") {} } message: { Text(blocked ?? "") }
                .sheet(isPresented: $adding) { LedgerAdd(key: key, title: title, convID: convID, company: choose ? (entries.last?.extra["company"] ?? company) : company, choose: choose) }
                .sheet(item: $confirming) { r in LedgerDecide(r: r) }
        } header: { Text("Money") } footer: {
            Text("Anyone can enter money at any stage; it is only a claim until Accounts confirms it with proof. Confirmed money goes to Finance. Refunds above the company limit need the owner first.")
        }
    }

    private func stat(_ l: String, _ v: Double) -> some View {
        VStack { Text(BizSpecs.money(v)).font(.subheadline.bold()).monospacedDigit(); Text(l).font(.caption2).foregroundStyle(.secondary) }.frame(maxWidth: .infinity)
    }
    private func statusLine(_ r: BizRecord) -> String {
        switch r.status {
        case "Confirmed": "Confirmed by \(r.extra["confirmedBy"] ?? "Accounts") · \(r.extra["confirmedAt"] ?? "")" + ((r.extra["proof"] ?? "").isEmpty ? "" : " · \(r.extra["proof"] ?? "")")
        case "Rejected": "Rejected by \(r.extra["rejectedBy"] ?? "")"
        case "Owner approved": "Owner approved (\(r.extra["approvedBy"] ?? "")) — waiting for Accounts"
        default: Ledger.needsOwner(r, engine: engine) ? "Above the refund limit — waiting for the owner" : "Claimed — waiting for Accounts"
        }
    }
}

private struct LedgerAdd: View {
    let key: String, title: String, convID: String
    let choose: Bool
    @State private var company: String
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var kind = "advanceOut"
    init(key: String, title: String, convID: String, company: String, choose: Bool) {
        self.key = key; self.title = title; self.convID = convID; self.choose = choose
        _company = State(initialValue: company)
    }
    @State private var amount = ""
    @State private var mode = "Cash"
    @State private var ref = ""
    @State private var note = ""
    @State private var date = Date.now

    var body: some View {
        NavigationStack {
            Form {
                if choose {
                    let books: [(id: String, name: String)] = engine.crmCompanies()
                    Section {
                        Picker("Whose money", selection: $company) {
                            Text("Personal").tag("")
                            ForEach(books, id: \.id) { b in Text(b.name).tag(b.id) }
                            if !company.isEmpty && !books.contains(where: { $0.id == company }) { Text("Company").tag(company) }
                        }
                    } footer: {
                        Text(company.isEmpty ? "Goes to your Personal book in Finance." : "Goes to this company's book in Finance, after its Accounts confirm it.")
                    }
                }
                Picker("What", selection: $kind) { ForEach(Ledger.kinds) { Label($0.title, systemImage: $0.icon).tag($0.id) } }
                TextField("Amount", text: $amount).keyboardType(.decimalPad)
                if kind == "cancelFee", let pct = engine.attRecord(company)?.company.cancelPct, pct > 0 {
                    Text("Company default: \(pct.formatted())% of the order value. Type the amount that applies here.").font(.caption).foregroundStyle(.secondary)
                }
                if (Ledger.kind(kind)?.sign ?? 0) != 0 {
                    Picker("Mode", selection: $mode) { ForEach(Ledger.modes, id: \.self) { Text($0) } }
                    TextField("Reference (UTR, cheque no.)", text: $ref)
                }
                DatePicker("Date", selection: $date, displayedComponents: .date)
                TextField("Note", text: $note, axis: .vertical)
            }
            .navigationTitle("Money entry")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        engine.ledgerAdd(key: key, title: title, convID: convID, company: company, kind: kind, amount: Double(amount.replacingOccurrences(of: ",", with: "")) ?? 0,
                                         mode: mode, ref: ref, note: note, date: date)
                        Haptics.success(); dismiss()
                    }
                    .disabled((Double(amount.replacingOccurrences(of: ",", with: "")) ?? 0) <= 0)
                }
            }
        }
    }
}

struct LedgerDecide: View {
    let r: BizRecord
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var proof = ""

    var body: some View {
        let company = r.extra["company"] ?? ""
        let needsOwner = Ledger.needsOwner(r, engine: engine)
        let isOwner = company.isEmpty ? r.ownerID == engine.me : engine.ledgerIsOwner(company: company, user: engine.me)
        let canConfirm = company.isEmpty ? true : engine.ledgerCanConfirm(company: company, user: engine.me)
        NavigationStack {
            Form {
                Section {
                    LabeledContent(Ledger.kind(r.kind)?.title ?? r.kind, value: BizSpecs.money(r.amount))
                    LabeledContent("For", value: r.title)
                    LabeledContent("Entered by", value: r.extra["byName"] ?? engine.name(of: r.ownerID))
                    if !r.notes.isEmpty { Text(r.notes) }
                }
                if needsOwner {
                    Section {
                        if isOwner {
                            Button("Approve this refund (owner)", systemImage: "checkmark.seal.fill") { engine.ledgerDecide(r, status: "Owner approved"); dismiss() }
                            Button("Reject", systemImage: "xmark.circle", role: .destructive) { engine.ledgerDecide(r, status: "Rejected"); dismiss() }
                        } else { Label("This refund is above the company limit. The owner must approve it first.", systemImage: "lock.fill").font(.footnote) }
                    }
                } else if canConfirm {
                    Section {
                        TextField("Proof: UTR / cheque no. / receipt no.", text: $proof)
                        Button("Confirm — money really moved", systemImage: "checkmark.circle.fill") { engine.ledgerDecide(r, status: "Confirmed", proof: proof); Haptics.success(); dismiss() }
                        Button("Reject", systemImage: "xmark.circle", role: .destructive) { engine.ledgerDecide(r, status: "Rejected"); dismiss() }
                    } footer: { Text(isOwner && !company.isEmpty ? "As owner you can confirm when the accounts officer is away; it is recorded under your name." : "Your name and the time are recorded on this entry.") }
                } else {
                    Section { Label("Only Accounts (or the owner) can confirm this.", systemImage: "lock.fill").font(.footnote) }
                }
            }
            .navigationTitle("Confirm money")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}


// MARK: 💬 Comments on any record (module "talk"), shared in the record's chat

struct TalkSection: View {
    let key: String
    let title: String
    let convID: String
    @EnvironmentObject var engine: SyncEngine
    @Query private var items: [BizRecord]
    @State private var text = ""

    init(key: String, title: String, convID: String) {
        self.key = key; self.title = title; self.convID = convID
        _items = Query(filter: #Predicate<BizRecord> { $0.module == "talk" && $0.parentID == key && !$0.deleted }, sort: \BizRecord.createdAt)
    }

    var body: some View {
        Section("Comments") {
            ForEach(items) { c in
                VStack(alignment: .leading, spacing: 2) {
                    Text(c.title)
                    Text("\(c.extra["byName"] ?? engine.name(of: c.ownerID)) · \(c.createdAt.formatted(date: .abbreviated, time: .shortened))").font(.caption).foregroundStyle(.secondary)
                }
                .swipeActions {
                    if c.ownerID == engine.me {
                        Button(role: .destructive) { var p = BizPayload(c); p.deleted = true; p.at = .now; engine.saveBiz(p, convID: c.convID) } label: { Label("Delete", systemImage: "trash") }
                    }
                }
            }
            HStack {
                TextField("Add a comment", text: $text, axis: .vertical)
                Button {
                    let t = text.trimmingCharacters(in: .whitespacesAndNewlines); text = ""
                    var p = BizPayload(BizRecord(id: "tlk_" + UUID().uuidString))
                    p.module = "talk"; p.kind = "comment"; p.parentID = key; p.title = t; p.subtitle = title
                    p.extra = ["byName": engine.myName]; p.date = .now; p.at = .now
                    engine.saveBiz(p, convID: convID)
                    Haptics.success()
                } label: { Image(systemName: "paperplane.fill") }
                .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
    }
}

// MARK: Settings → My kiosk PIN

struct MyKioskPINView: View {
    @EnvironmentObject var engine: SyncEngine
    @Query(filter: #Predicate<AttRecord> { !$0.deleted && $0.kind == "member" }) private var members: [AttRecord]
    @State private var pick = ""
    @State private var pin = ""
    @State private var saved = false

    var body: some View {
        let mine = members.filter { $0.member.userID == engine.me }
        let m = mine.first { $0.id == pick } ?? mine.first
        Form {
            if mine.isEmpty {
                Text("You are not a member of any company yet.").foregroundStyle(.secondary)
            } else {
                if mine.count > 1 {
                    Picker("Company", selection: $pick) {
                        ForEach(mine) { x in Text(engine.attRecord(x.companyID)?.company.name ?? "Company").tag(x.id) }
                    }
                }
                Section {
                    SecureField("New 6-digit PIN", text: $pin).keyboardType(.numberPad).font(.title2)
                    Button("Save PIN") {
                        guard let m, let c = engine.attRecord(m.companyID) else { return }
                        var d = m.member; d.pinHash = AttMemberData.hashPIN(pin)
                        engine.attSaveMember(company: c, existing: m, d)
                        pin = ""; saved = true; Haptics.success()
                    }
                    .disabled(pin.count != 6 || !pin.allSatisfy(\.isNumber))
                } header: {
                    Text(m.map { engine.attRecord($0.companyID)?.company.name ?? "" } ?? "")
                } footer: {
                    Text((m?.member.pinHash.isEmpty ?? true) ? "No PIN set yet. Only you should know it — you use it on the company kiosk." : "A PIN is set. Enter a new one to change it. Only you should know it.")
                }
                if saved { Label("PIN saved", systemImage: "checkmark.circle.fill").foregroundStyle(.green) }
            }
        }
        .navigationTitle("My kiosk PIN").navigationBarTitleDisplayMode(.inline)
        .onAppear { if pick.isEmpty { pick = mine.first?.id ?? "" } }
    }
}

/// Trail + Money + Comments together, for any record screen.
struct RecordExtras: View {
    let key: String
    let title: String
    let convID: String
    var company = ""
    var body: some View {
        Group {
            TrailSection(key: key, title: title, convID: convID)
            LedgerSection(key: key, title: title, convID: convID, company: company)
            TalkSection(key: key, title: title, convID: convID)
        }
    }
}
