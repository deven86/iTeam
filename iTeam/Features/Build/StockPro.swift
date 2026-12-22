import SwiftData
import SwiftUI
import PhotosUI
import UniformTypeIdentifiers
import UserNotifications

// MARK: - 📦 Stock Pro: requirements with a full trail
//
// A stockist raises a requirement (it gets its own QR). It moves through
// Procurement → Vendor & supply → Accounts → Delivery → Check & add to stock → Completed.
// Each stage has an owner (from the company's roles, or picked), a follow-up button, and the time it has been
// waiting there. Accounts' payment lands in company Finance; the stockist's check adds the received quantity to the
// store's stock. Every finished stage earns points for the person who did it.
// Stored as Builder records of kind "req" under a store, so it syncs through the store's team chat. Same on Android.

enum ReqFlow {
    /// Stages after "Raised", in order. `status` of a requirement is the stage it is waiting at.
    static let stages = ["Procurement", "Vendor & supply", "Accounts", "Delivery", "Check & add to stock"]
    static let done = "Completed", cancelled = "Cancelled"
    static let pointsPerStage = 1
    /// The company role that normally handles each stage.
    static let roleFor = ["Procurement officer", "Vendor & supply manager", "Accounts officer", "Vendor & supply manager", "Stockist"]
    static let icons = ["cart", "shippingbox.and.arrow.backward", Currency.icon(".circle"), "truck.box", "checkmark.seal"]
    static func index(_ status: String) -> Int {
        if status == done { return stages.count }
        return stages.firstIndex(of: status) ?? 0
    }
    static func isOpen(_ r: BuildRecord) -> Bool { r.status != done && r.status != cancelled }
    /// Time the requirement reached its current stage.
    static func since(_ r: BuildRecord) -> Date {
        let i = index(r.status)
        let key = i == 0 ? "t_r" : "t_\(i - 1)"
        return BuildData.date(r.f(key)) ?? r.createdAt
    }
    /// 22 Dec 2026: part of the order has come (5 of 10 computers) and the requirement stays open for the rest.
    static func isPart(_ r: BuildRecord) -> Bool { isOpen(r) && r.f("part") == "Yes" && r.num("recvQty") > 0 }
    /// "Partly delivered · 5 of 10 pcs", or nil.
    static func partLabel(_ r: BuildRecord) -> String? {
        guard isPart(r) else { return nil }
        return "Partly delivered · \(r.f("recvQty")) of \(r.f("qty")) \(r.f("unit"))".trimmingCharacters(in: .whitespaces)
    }
    static func waitingDays(_ r: BuildRecord) -> Int { max(0, Calendar.current.dateComponents([.day], from: since(r), to: .now).day ?? 0) }
}

extension BuildKinds {
    static let req = BKind(id: "req", label: "Requirement", plural: "Requirements", icon: "cart.badge.plus", fields: [
        .init(key: "name", label: "Item needed"),
        .init(key: "qty", label: "Quantity", type: .number),
        .init(key: "unit", label: "Unit"),
        .init(key: "priority", label: "Priority", type: .choice, options: ["Normal", "Urgent", "Critical"]),
        .init(key: "needBy", label: "Needed by", type: .date),
        .init(key: "vendor", label: "Vendor / supplier"),
        .init(key: "rate", label: "Rate", type: .money),
        .init(key: "amount", label: "Amount", type: .money),
        .init(key: "notes", label: "Notes", type: .long),
    ], statuses: ReqFlow.stages + [ReqFlow.done, ReqFlow.cancelled], operational: true, qr: true)
}

@MainActor
extension SyncEngine {
    /// The company role holder for a stage, if any is on iTeam.
    func reqRoleHolder(company: String, stage: Int) -> String {
        guard stage < ReqFlow.roleFor.count, let c = attRecord(company) else { return "" }
        let role = ReqFlow.roleFor[stage]
        // A role counts only once the person has accepted it.
        return (c.company.roles ?? []).first { $0.title == role && !$0.userID.isEmpty && roleState($0, company: company).isEmpty }?.userID ?? ""
    }
    func reqOwner(_ r: BuildRecord) -> String {
        let i = ReqFlow.index(r.status)
        let picked = r.f("o_\(i)")
        return picked.isEmpty ? reqRoleHolder(company: r.companyID, stage: i) : picked
    }
    func reqCanAct(_ r: BuildRecord) -> Bool {
        guard ReqFlow.isOpen(r) else { return false }
        let o = reqOwner(r)
        return o.isEmpty || o == me || bIsAdmin(bRecord(r.projectID)) || attRecord(r.companyID)?.company.isStaff(me) == true
    }

    @discardableResult
    func reqRaise(store: BuildRecord, item: BuildRecord?, data: BuildData, actor: String? = nil, actorName: String? = nil) -> String {
        var d = data
        if let item { d["itemID"] = item.id; if d["name"].isEmpty { d["name"] = item.title }; if d["unit"].isEmpty { d["unit"] = item.f("unit") } }
        d["t_r"] = BuildData.dateString(.now)
        d["a_r"] = actor ?? me
        d["an_r"] = actorName ?? myName
        d["code"] = "REQ-" + String(Int(Date.now.timeIntervalSince1970) % 1_000_000)
        reqEnsureTeam(store)
        return bSave(kind: "req", existing: nil, company: store.companyID, project: store.id, status: ReqFlow.stages[0], data: d, loud: true)
    }

    /// Finishes the current stage (with that stage's details already in `data`) and moves to the next.
    func reqAdvance(_ r: BuildRecord, data: BuildData, actor: String? = nil, actorName: String? = nil) {
        let i = ReqFlow.index(r.status)
        guard i < ReqFlow.stages.count else { return }
        var d = data
        d["t_\(i)"] = BuildData.dateString(.now)
        d["a_\(i)"] = actor ?? me
        d["an_\(i)"] = actorName ?? myName
        if i == 2 { d["paid"] = "Yes" }
        let next = i + 1 < ReqFlow.stages.count ? ReqFlow.stages[i + 1] : ReqFlow.done
        if i == ReqFlow.stages.count - 1 { reqStockIn(r, data: d); UserDefaults.standard.set(true, forKey: "req.stocked." + r.id) }
        bSave(kind: "req", existing: r, company: r.companyID, project: r.projectID, status: next, data: d, loud: true)
        Haptics.success()
    }

    /// Part of the order arrived (22 Dec 2026). `data["recvQty"]` is the TOTAL received so far and `now` what came
    /// this time. The stock entry of this requirement is one record that holds the total, so it is simply written
    /// again with the new total: nothing is counted twice, and an older app that later completes the requirement
    /// writes the same record. The requirement stays at "Check & add to stock" until the rest comes.
    func reqPartReceive(_ r: BuildRecord, data: BuildData, now: String, actor: String? = nil, actorName: String? = nil) {
        guard ReqFlow.index(r.status) == ReqFlow.stages.count - 1 else { return }
        var d = data
        let who = actorName ?? myName
        d["part"] = "Yes"
        d["an_4"] = who; d["a_4"] = actor ?? me
        let line = "\(now) \(d["unit"]) on \(Date.now.formatted(date: .abbreviated, time: .omitted)) by \(who)"
        d["recvLog"] = d["recvLog"].isEmpty ? line : d["recvLog"] + "; " + line
        reqStockIn(r, data: d)
        bSave(kind: "req", existing: r, company: r.companyID, project: r.projectID, status: r.status, data: d, loud: true)
        Haptics.success()
    }

    /// Everyone holding a stage role in the company joins the store team, so the requirement reaches their phone
    /// (Procurement, Vendors, Finance). Only the store's owner/admin can add people.
    func reqEnsureTeam(_ store: BuildRecord) {
        guard bIsAdmin(store), let c = attRecord(store.companyID) else { return }
        let holders = Set((c.company.roles ?? []).filter { ReqFlow.roleFor.contains($0.title) && !$0.userID.isEmpty }.map(\.userID))
        let missing = holders.subtracting(store.d.team).subtracting([me])
        guard !missing.isEmpty else { return }
        var sd = store.d; sd.team.append(contentsOf: missing)
        bSaveStore(store, company: store.companyID, data: sd, status: store.status)
    }

    func reqCancel(_ r: BuildRecord, reason: String) {
        var d = r.d
        d["cancelReason"] = reason
        d["cancelledBy"] = myName
        bSave(kind: "req", existing: r, company: r.companyID, project: r.projectID, status: ReqFlow.cancelled, data: d, loud: true)
    }

    /// The stockist's check: what was received goes into the store (15 Dec 2026, his report: delivered requirements
    /// did not show in the store on his phone). The entries have ids made from the requirement, so every phone that
    /// writes them writes the SAME records: nothing can be added twice, and the owner's phone can write them again
    /// when the first ones never arrived (`reqRepairStock`).
    /// "Fixed asset" → an asset in the store, in the custody of the person who received it. Otherwise → an item with
    /// a "Received" entry. Both get a QR sticker like any other item.
    func reqStockIn(_ r: BuildRecord, data: BuildData) {
        let qty = data["recvQty"].isEmpty ? data["qty"] : data["recvQty"]
        guard BuildData.number(qty) > 0 else { return }
        let code = data["code"], raiser = data["an_r"], receiver = data["an_4"].isEmpty ? data["an_r"] : data["an_4"]
        if data["asAsset"] == "Yes" {
            let id = Self.reqAssetPrefix + r.id
            let old = bRecord(id)
            var a = old?.d ?? BuildData()
            a["name"] = data["name"]; a["serial"] = code; a["holder"] = receiver; a["raisedBy"] = raiser
            a["where"] = bRecord(r.projectID)?.title ?? ""; a["bought"] = BuildData.dateString(.now)
            a["qty"] = "\(qty) \(data["unit"])".trimmingCharacters(in: .whitespaces)
            let total = BuildData.number(data["amount"]) > 0 ? BuildData.number(data["amount"]) : BuildData.number(data["rate"]) * BuildData.number(qty)
            if total > 0 { a["value"] = String(total) }
            a["req"] = code
            if a["category"].isEmpty { a["category"] = "Other" }
            bSave(kind: "asset", existing: old, company: r.companyID, project: r.projectID, status: old?.status ?? "In store", data: a, id: id)
            return
        }
        var itemID = data["itemID"]
        if itemID.isEmpty || bRecord(itemID) == nil {
            // Same name already in this store: the stock goes there, not into a second item of that name.
            let name = data["name"].trimmingCharacters(in: .whitespaces).lowercased()
            let same = bRecords(project: r.projectID, kind: "material").first { !$0.deleted && $0.title.trimmingCharacters(in: .whitespaces).lowercased() == name }
            if let same { itemID = same.id } else {
                var m = BuildData()
                m["name"] = data["name"]; m["unit"] = Double(data["unit"].trimmingCharacters(in: .whitespaces)) == nil ? data["unit"] : ""; m["rate"] = data["rate"]
                m["holder"] = receiver; m["raisedBy"] = raiser
                itemID = bSave(kind: "material", existing: bRecord(Self.reqItemPrefix + r.id), company: r.companyID, project: r.projectID, status: "", data: m,
                               id: Self.reqItemPrefix + r.id)
            }
        }
        if let it = bRecord(itemID), it.f("holder").isEmpty, !receiver.isEmpty {
            var m = it.d; m["holder"] = receiver; if m["raisedBy"].isEmpty { m["raisedBy"] = raiser }
            bSave(kind: it.kind, existing: it, company: it.companyID, project: it.projectID, parent: it.parentID, status: it.status, data: m)
        }
        let moveID = Self.reqMovePrefix + r.id
        var mv = bRecord(moveID)?.d ?? BuildData()
        mv["type"] = "Received"; mv["qty"] = qty; mv["rate"] = data["rate"]
        if mv["date"].isEmpty { mv["date"] = data["t_4"].isEmpty ? BuildData.dateString(.now) : data["t_4"] }
        mv["party"] = data["vendor"]; mv["challan"] = data["challan"]
        mv["title"] = "Requirement \(code)"; mv["req"] = code; mv["by"] = receiver
        bSave(kind: "move", existing: bRecord(moveID), company: r.companyID, project: r.projectID, parent: itemID, status: "", data: mv, id: moveID)
    }

    /// The store owner's phone looks at delivered requirements whose stock never reached it (the stockist's phone
    /// was on an older version, or its entries were lost on the way) and writes them — the same records, see above.
    /// A requirement is looked at once; it waits 10 minutes after delivery so the normal entries can arrive first.
    func reqRepairStock() {
        if let t = Self.reqRepairAt, Date.now.timeIntervalSince(t) < 300 { return }
        Self.reqRepairAt = .now
        let all = (try? context.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.kind == "req" && !$0.deleted && $0.status == "Completed" }))) ?? []
        for r in all where !UserDefaults.standard.bool(forKey: "req.stocked." + r.id) {
            guard let store = bRecord(r.projectID), store.ownerID == me else { continue }
            guard let done = BuildData.date(r.f("t_4")), Date.now.timeIntervalSince(done) > 600 else { continue }
            let title = "Requirement \(r.f("code"))"
            let have = bRecord(Self.reqMovePrefix + r.id) != nil || bRecord(Self.reqAssetPrefix + r.id) != nil
                || bRecords(project: r.projectID, kind: "move").contains { !$0.deleted && $0.f("title") == title }
            if !have {
                reqStockIn(r, data: r.d)
                CrashReporter.shared.crumb("stock written again for a delivered requirement: \(r.f("code"))")
            }
            UserDefaults.standard.set(true, forKey: "req.stocked." + r.id)
        }
    }
    nonisolated(unsafe) static var reqRepairAt: Date?

    // MARK: Dead stock register

    static let deadReasons = ["Damaged / broken", "Obsolete / no more in use", "Consumed", "Expired", "Lost / stolen", "Sold / scrapped", "Other"]
    /// Moves an item to the dead stock register (it leaves the store's list), or brings it back.
    func stockSetDead(_ r: BuildRecord, reason: String?, note: String = "") {
        var d = r.d
        if let reason {
            d["dead"] = "Yes"; d["deadReason"] = reason; d["deadNote"] = note; d["deadOn"] = BuildData.dateString(.now); d["deadBy"] = myName
            d["deadQty"] = r.kind == "material" ? "\(BuildFmt.fmtQty(bStock(r))) \(r.f("unit"))" : r.f("qty")
        } else { d["dead"] = ""; d["deadReason"] = ""; d["deadNote"] = ""; d["deadOn"] = ""; d["deadBy"] = ""; d["deadQty"] = "" }
        bSave(kind: r.kind, existing: r, company: r.companyID, project: r.projectID, parent: r.parentID, status: r.status, data: d, loud: reason != nil)
        Haptics.success()
    }
    /// Why an item is in the dead stock register, or nil when it is live stock. Marked by a person; or a fixed asset
    /// that is Lost / Disposed; or an item that was received once and is now fully used up (not an "always" item).
    func stockDeadWhy(_ r: BuildRecord) -> String? {
        if r.f("dead") == "Yes" { return r.f("deadReason").isEmpty ? "Dead stock" : r.f("deadReason") }
        if r.kind == "asset" { return ["Lost", "Disposed"].contains(r.status) ? r.status : nil }
        guard r.kind == "material", r.f("always") != "Yes" else { return nil }
        let moves = bChildren(r.id, kind: "move")
        let got = moves.contains { ["Received", "Returned"].contains($0.f("type")) && $0.num("qty") > 0 }
        return got && bStock(r) <= 0 ? "Consumed (stock finished)" : nil
    }

    /// Loud nudge in the store's team chat to whoever holds the stage.
    func reqFollowUp(_ r: BuildRecord) {
        let owner = reqOwner(r)
        let who = owner.isEmpty ? (ReqFlow.roleFor[safe: ReqFlow.index(r.status)] ?? "team") : name(of: owner)
        let days = ReqFlow.waitingDays(r)
        if let store = bRecord(r.projectID), let conv = conversation(store.d.convID) {
            sendText("🔔 Follow-up: requirement \(r.f("code")) “\(r.title)” (\(r.f("qty")) \(r.f("unit"))) is waiting at \(r.status) for \(days == 0 ? "less than a day" : "\(days) day\(days == 1 ? "" : "s")"). \(who), please act.", in: conv)
        }
        var d = r.d
        d["fu"] = String(Int(BuildData.number(d["fu"])) + 1)
        d["fuAt"] = BuildData.dateString(.now)
        bSave(kind: "req", existing: r, company: r.companyID, project: r.projectID, status: r.status, data: d)
        Haptics.big()
    }

    /// Points per person (user id, or "name:<name>" for people without iTeam) from finished stages.
    func stockPoints(_ reqs: [BuildRecord]) -> [(id: String, name: String, points: Int)] {
        var pts: [String: (String, Int)] = [:]
        for r in reqs where !r.deleted {
            for k in ["r"] + (0..<ReqFlow.stages.count).map(String.init) {
                let a = r.f("a_\(k)"); guard !a.isEmpty else { continue }
                let n = r.f("an_\(k)")
                let cur = pts[a] ?? (n.isEmpty ? name(of: a) : n, 0)
                pts[a] = (cur.0, cur.1 + ReqFlow.pointsPerStage)
            }
        }
        return pts.map { ($0.key, $0.value.0, $0.value.1) }.sorted { $0.points > $1.points }
    }
}

// MARK: - Views

/// The 0────0────0 trail: done stages green, the stuck one orange with its waiting time.
struct ReqTracker: View {
    let r: BuildRecord
    @EnvironmentObject var engine: SyncEngine
    var compact = false

    var body: some View {
        let cur = ReqFlow.index(r.status), cancelled = r.status == ReqFlow.cancelled
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 0) {
                dot(done: true, current: false, icon: "doc.badge.plus")
                ForEach(0..<ReqFlow.stages.count, id: \.self) { i in
                    Rectangle().fill(i <= cur && !cancelled ? Color.green : Color.secondary.opacity(0.3)).frame(height: 3)
                    dot(done: i < cur, current: i == cur && !cancelled, icon: ReqFlow.icons[i])
                }
            }
            if !compact {
                HStack(spacing: 0) {
                    Text("Raised").frame(maxWidth: .infinity, alignment: .leading)
                    ForEach(ReqFlow.stages, id: \.self) { s in Text(s.replacingOccurrences(of: " to stock", with: "")).frame(maxWidth: .infinity) }
                }
                .font(.system(size: 9, weight: .medium)).foregroundStyle(.secondary).lineLimit(2).multilineTextAlignment(.center)
            }
            if cancelled {
                Label("Cancelled: \(r.f("cancelReason"))", systemImage: "xmark.octagon.fill").font(.caption.bold()).foregroundStyle(.red)
            } else if ReqFlow.isOpen(r) {
                let days = ReqFlow.waitingDays(r), owner = engine.reqOwner(r)
                if let p = ReqFlow.partLabel(r) { Label(p, systemImage: "shippingbox").font(.caption.weight(.semibold)).foregroundStyle(.orange) }
                Label("Waiting at \(r.status)\(owner.isEmpty ? "" : " · \(engine.name(of: owner))") · \(days == 0 ? "today" : "\(days) day\(days == 1 ? "" : "s")")",
                      systemImage: days >= 2 ? "exclamationmark.triangle.fill" : "clock")
                    .font(.caption.bold()).foregroundStyle(days >= 2 ? .red : .orange)
            } else {
                Label("Delivered and added to stock", systemImage: "checkmark.seal.fill").font(.caption.bold()).foregroundStyle(.green)
            }
        }
    }

    private func dot(done: Bool, current: Bool, icon: String) -> some View {
        ZStack {
            Circle().fill(done ? Color.green : current ? Color.orange : Color.secondary.opacity(0.25)).frame(width: compact ? 18 : 26, height: compact ? 18 : 26)
            Image(systemName: done ? "checkmark" : icon).font(.system(size: compact ? 8 : 11, weight: .bold)).foregroundStyle(.white)
        }
    }
}

/// Requirements block inside Stock Pro's home for the selected store.
struct ReqSection: View {
    let place: BuildRecord
    let reqs: [BuildRecord]
    /// The Stock screen opens the form (a form opened from a list row could close the whole module).
    let onRaise: () -> Void
    @EnvironmentObject var engine: SyncEngine
    @State private var shown = 30

    var body: some View {
        let open = reqs.filter(ReqFlow.isOpen)
        Section {
            Button { onRaise() } label: { Label("Raise a requirement", systemImage: "plus.circle.fill") }
            if !open.isEmpty {
                HStack(spacing: 8) {
                    ForEach(Array(ReqFlow.stages.enumerated()), id: \.offset) { i, s in
                        let n = open.filter { $0.status == s }.count
                        VStack(spacing: 2) {
                            Text("\(n)").font(.headline).foregroundStyle(n > 0 ? Color.orange : .secondary)
                            Text(s.components(separatedBy: " ").first ?? s).font(.system(size: 9)).foregroundStyle(.secondary).lineLimit(1)
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
            }
            ForEach(reqs.prefix(shown)) { r in
                NavigationLink { ReqDetailView(r: r) } label: {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(r.title).font(.subheadline.weight(.semibold))
                            if r.f("priority") != "Normal" && !r.f("priority").isEmpty {
                                Text(r.f("priority")).font(.caption2.bold()).foregroundStyle(.white).padding(.horizontal, 6).padding(.vertical, 2).background(Capsule().fill(.red))
                            }
                            Spacer()
                            Text("\(r.f("qty")) \(r.f("unit"))").font(.caption).foregroundStyle(.secondary)
                        }
                        ReqTracker(r: r, compact: true)
                    }
                }
                .onAppear { if r.id == reqs.prefix(shown).last?.id, shown < reqs.count { shown += 30 } }
            }
        } header: { Text("Requirements · \(open.count) open") }
    }
}

struct ReqRaiseView: View {
    let store: BuildRecord
    /// Opened from a "finishing" alert: item, unit and the usual quantity are filled in.
    var prefill: BuildRecord? = nil
    var actor: String? = nil
    var actorName: String? = nil
    /// Shown as a page inside the Stock screen (no second sheet on top of the module).
    var pushed = false
    var onDone: (() -> Void)? = nil
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<BuildRecord> { $0.kind == "material" && !$0.deleted }) private var materials: [BuildRecord]
    @State private var voiceOn = false
    @State private var itemID = ""
    @State private var name = ""
    @State private var qty = ""
    @State private var unit = ""
    @State private var priority = "Normal"
    @State private var needBy = Date.now.addingTimeInterval(7 * 86400)
    @State private var notes = ""
    // 12 Dec 2026 (A26): photos and papers attached while raising; filed in the requirement's Documents.
    @State private var files: [AttachmentRef] = []
    @State private var uploads: [String: String] = [:]
    @State private var picks: [PhotosPickerItem] = []
    @State private var importing = false
    @State private var busy = false

    var body: some View {
        let items = materials.filter { $0.projectID == store.id }.sorted { $0.title < $1.title }
        if pushed { form(items) } else { NavigationStack { form(items) } }
    }

    @ViewBuilder private func voiceRow(_ items: [BuildRecord]) -> some View {
        if voiceOn {
            VoiceEntryRow { said in
                let p = VoiceParse.requirement(said)
                if let m = items.first(where: { !p.name.isEmpty && $0.title.localizedCaseInsensitiveContains(p.name) }) { itemID = m.id } else if !p.name.isEmpty { itemID = ""; name = p.name }
                if !p.qty.isEmpty { qty = p.qty }
                if !p.unit.isEmpty { unit = p.unit }
            }
        } else {
            Button { voiceOn = true } label: { Label("Fill by voice", systemImage: "mic.circle.fill").font(.headline) }
        }
    }

    private func form(_ items: [BuildRecord]) -> some View {
            Form {
                Section { voiceRow(items) }
                Section("Item") {
                    Picker("From stock list", selection: $itemID) {
                        Text("New item").tag("")
                        ForEach(items) { m in Text("\(m.title) (\(BuildFmt.fmtQty(engine.bStock(m))) \(m.f("unit")))").tag(m.id) }
                    }
                    if itemID.isEmpty {
                        TextField("Item name", text: $name)
                        // Picked, not typed: a number typed here used to become the unit ("2 2 in stock").
                        Picker("Unit", selection: $unit) {
                            Text("No unit").tag("")
                            if !unit.isEmpty && !BuildCatalog.units.contains(unit) { Text(unit).tag(unit) }
                            ForEach(BuildCatalog.units, id: \.self) { Text($0).tag($0) }
                        }
                    }
                    TextField("Quantity needed", text: $qty).keyboardType(.decimalPad)
                }
                Section("Details") {
                    Picker("Priority", selection: $priority) { ForEach(["Normal", "Urgent", "Critical"], id: \.self) { Text($0) } }
                    DatePicker("Needed by", selection: $needBy, displayedComponents: .date)
                    TextField("Notes (size, brand, spec…)", text: $notes, axis: .vertical)
                }
                attachSection
                Section {
                    Text("A QR is created for this requirement. It then goes to Procurement → Vendor & supply → Accounts → Delivery → back to the stockist to check and add to stock. Everyone can see where it is waiting.")
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Raise requirement")
            .navigationBarTitleDisplayMode(.inline)
            .onChange(of: picks) { _, sel in loadPicks(sel) }
            .fileImporter(isPresented: $importing, allowedContentTypes: [.item], allowsMultipleSelection: true) { r in
                if case .success(let urls) = r {
                    for u in urls where files.count < 10 { if let p = try? Attachments.prepareFile(u) { files.append(p.ref); uploads[p.upload.0] = p.upload.1 } }
                }
            }
            .onAppear {
                if let m = prefill, itemID.isEmpty, name.isEmpty {
                    itemID = m.id; unit = m.f("unit")
                    let usual = m.num("usual") > 0 ? m.num("usual") : m.num("reorder") * 2
                    if usual > 0 { qty = BuildFmt.fmtQty(usual) }
                    if engine.stockRisk(m) == .finished { priority = "Urgent" }
                    let lead = m.num("lead"); if lead > 0 { needBy = Date.now.addingTimeInterval(lead * 86400) }
                }
            }
            .toolbar {
                if !pushed { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Raise") {
                        var d = BuildData()
                        d["name"] = name.trimmingCharacters(in: .whitespaces); d["qty"] = qty; d["unit"] = Double(unit.trimmingCharacters(in: .whitespaces)) == nil ? unit : ""
                        d["priority"] = priority; d["needBy"] = BuildData.dateString(needBy); d["notes"] = notes
                        let id = engine.reqRaise(store: store, item: items.first { $0.id == itemID }, data: d, actor: actor, actorName: actorName)
                        fileAttachments(id)
                        Haptics.big(); onDone?(); dismiss()
                    }
                    .disabled(busy || BuildData.number(qty) <= 0 || (itemID.isEmpty && name.trimmingCharacters(in: .whitespaces).isEmpty))
                }
            }
    }
}

extension ReqRaiseView {
    @ViewBuilder var attachSection: some View {
        Section {
            HStack {
                PhotosPicker(selection: $picks, maxSelectionCount: max(1, 10 - files.count), matching: .images) { Label("Photos", systemImage: "photo.on.rectangle") }
                    .buttonStyle(.bordered).disabled(files.count >= 10)
                if Presenter.hasCamera {
                    Button { Presenter.camera { img in
                        if files.count < 10, let d = img.jpegData(compressionQuality: 0.85), let p = try? Attachments.prepareImage(d) { files.append(p.ref); uploads[p.upload.0] = p.upload.1 }
                    } } label: { Label("Camera", systemImage: "camera") }.buttonStyle(.bordered).disabled(files.count >= 10)
                }
                Button { importing = true } label: { Label("Files", systemImage: "paperclip") }.buttonStyle(.bordered).disabled(files.count >= 10)
            }
            if busy { ProgressView() }
            ForEach(Array(files.enumerated()), id: \.offset) { n, f in
                HStack {
                    Image(systemName: f.kind == "image" ? "photo" : "doc")
                    Text(attachName(f, n)).lineLimit(1)
                    Spacer()
                    Button(role: .destructive) { files.remove(at: n) } label: { Image(systemName: "minus.circle.fill") }.buttonStyle(.borderless)
                }
            }
        } header: { Text("Attach photos or papers") } footer: {
            Text(files.isEmpty ? "A sample, the old part, a quotation… up to 10." : "They are filed in this requirement's Documents for everyone in the flow.")
        }
    }

    func attachName(_ f: AttachmentRef, _ n: Int) -> String {
        let base = (f.name as NSString).deletingPathExtension
        return f.kind == "image" && (base.isEmpty || base.lowercased().hasPrefix("image") || base.lowercased().hasPrefix("photo")) ? "Photo \(n + 1)" : (base.isEmpty ? "File \(n + 1)" : base)
    }

    func loadPicks(_ sel: [PhotosPickerItem]) {
        guard !sel.isEmpty else { return }
        busy = true
        Task { @MainActor in
            for item in sel where files.count < 10 {
                if let d = try? await item.loadTransferable(type: Data.self), let p = try? Attachments.prepareImage(d) { files.append(p.ref); uploads[p.upload.0] = p.upload.1 }
            }
            picks = []; busy = false
        }
    }

    /// Photos → "Photos", other papers → "Quotations", in the new requirement's Documents (shared in the store's team chat).
    func fileAttachments(_ reqID: String) {
        guard !files.isEmpty, !reqID.isEmpty else { return }
        let chat = store.d.convID
        for (n, f) in files.enumerated() {
            engine.docSave(nil, module: "stock", recordID: reqID, recordOwner: engine.me, convID: chat, title: attachName(f, n),
                           folder: f.kind == "image" ? "Photos" : "Quotations", date: .now, notes: "", ref: f,
                           uploads: uploads.filter { $0.key == f.blob })
        }
    }
}

/// What the Stock screen opens the Raise page for.
struct RaiseTarget: Hashable { let store: BuildRecord; let item: BuildRecord? }

struct ReqDetailView: View {
    let r: BuildRecord
    @EnvironmentObject var engine: SyncEngine
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @State private var act = false
    @State private var cancel = false
    @State private var reason = ""

    var body: some View {
        let i = ReqFlow.index(r.status)
        List {
            Section {
                VStack(alignment: .leading, spacing: 10) {
                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(r.title).font(.title3.bold())
                            Text("\(r.f("qty")) \(r.f("unit")) · \(r.f("priority").isEmpty ? "Normal" : r.f("priority"))").foregroundStyle(.secondary)
                            Text(r.f("code")).font(.caption.monospaced()).foregroundStyle(.secondary)
                        }
                        Spacer()
                        if let qr = QRCode.image("iteam:req:\(r.id)") {
                            Image(uiImage: qr).interpolation(.none).resizable().frame(width: 84, height: 84)
                        }
                    }
                    ReqTracker(r: r)
                }
            }
            // Shared in the store's team chat, like the requirement itself.
            let chat = engine.bRecord(r.projectID)?.d.convID ?? ""
            // Quotes, bills, challans and photos for this requirement, shared with the store team.
            DocumentsSection(module: "stock", recordID: r.id, recordOwner: r.ownerID, convID: chat, title: "\(r.f("code")) \(r.title)",
                             canAdd: true, loose: r.d.files).lookRows()
            TrailSection(key: RecKey.req(r.id), title: "\(r.f("code")) \(r.title)", convID: chat)
            LedgerSection(key: RecKey.req(r.id), title: "\(r.f("code")) \(r.title)", convID: chat, company: r.companyID, cancelled: r.status == ReqFlow.cancelled, choose: false)
            TalkSection(key: RecKey.req(r.id), title: "\(r.f("code")) \(r.title)", convID: chat)
            if ReqFlow.isOpen(r) {
                Section {
                    if engine.reqCanAct(r) {
                        Button { act = true } label: { Label(actionTitle(i), systemImage: ReqFlow.icons[i]).bold() }
                    }
                    Button { engine.reqFollowUp(r) } label: {
                        Label("Follow up\(r.f("fu").isEmpty ? "" : " (\(r.f("fu")) sent)")", systemImage: "bell.badge")
                    }
                    if engine.bIsAdmin(engine.bRecord(r.projectID)) || r.f("a_r") == engine.me {
                        Picker("Who handles \(r.status)", selection: Binding(get: { r.f("o_\(i)") }, set: { v in
                            var d = r.d; d["o_\(i)"] = v
                            engine.bSave(kind: "req", existing: r, company: r.companyID, project: r.projectID, status: r.status, data: d)
                        })) {
                            Text("By company role").tag("")
                            ForEach(contacts) { c in Text(c.name).tag(c.userID) }
                        }
                        Button("Cancel requirement", role: .destructive) { cancel = true }
                    }
                }
            }
            Section("Trail") {
                trail("Raised", key: "r")
                ForEach(0..<ReqFlow.stages.count, id: \.self) { s in trail(ReqFlow.stages[s], key: "\(s)") }
            }
            Section("Details") {
                row("Needed by", BuildData.date(r.f("needBy"))?.formatted(date: .abbreviated, time: .omitted) ?? "—")
                row("Vendor", r.f("vendor")); row("Rate", r.f("rate").isEmpty ? "" : Money.format(r.num("rate")))
                row("Amount", r.f("amount").isEmpty ? "" : Money.format(r.num("amount")))
                row("PO no.", r.f("po")); row("Payment", [r.f("mode"), r.f("ref")].filter { !$0.isEmpty }.joined(separator: " · "))
                row("Challan / invoice", r.f("challan")); row("Received", r.f("recvQty").isEmpty ? "" : "\(r.f("recvQty")) \(r.f("unit"))" + (ReqFlow.isPart(r) ? " of \(r.f("qty")) · partly delivered" : ""))
                if !r.f("recvLog").isEmpty { Text("Deliveries: " + r.f("recvLog")).font(.caption).foregroundStyle(.secondary) }
                if !r.f("notes").isEmpty { Text(r.f("notes")).font(.callout) }
            }
        }
        .navigationTitle("Requirement")
        .navigationBarTitleDisplayMode(.inline)
        .lookScreen()
        .toolbar { ToolbarItem(placement: .primaryAction) { ShareMenu(title: "Audit trail \(r.f("code"))", text: { auditText }, label: "Audit trail", module: "Stock Pro") } }
        .sheet(isPresented: $act) { ReqActView(r: r) }
        .alert("Cancel requirement?", isPresented: $cancel) {
            TextField("Reason", text: $reason)
            Button("Cancel it", role: .destructive) { engine.reqCancel(r, reason: reason) }
            Button("Keep", role: .cancel) {}
        }
    }

    /// Who did what and when, for audits and disputes (share as text or PDF).
    private var auditText: String {
        var t = ["Audit trail — requirement \(r.f("code"))", "\(r.title) · \(r.f("qty")) \(r.f("unit")) · \(r.f("priority").isEmpty ? "Normal" : r.f("priority"))",
                 "Company: \(engine.attRecord(r.companyID)?.company.name ?? "—") · Store: \(engine.bRecord(r.projectID)?.title ?? "—")", "Status: \(r.status)", ""]
        for (title, key) in [("Raised", "r")] + ReqFlow.stages.enumerated().map({ ($0.element, "\($0.offset)") }) {
            if let at = BuildData.date(r.f("t_\(key)")) { t.append("✓ \(title) — \(r.f("an_\(key)")) — \(at.formatted(date: .abbreviated, time: .shortened))") }
            else { t.append("○ \(title) — pending") }
        }
        t.append("")
        for (k, v) in [("Vendor", r.f("vendor")), ("Rate", r.f("rate")), ("Amount", r.f("amount")), ("PO no.", r.f("po")), ("Payment", [r.f("mode"), r.f("ref")].filter { !$0.isEmpty }.joined(separator: " · ")),
                       ("Challan / invoice", r.f("challan")), ("Received", r.f("recvQty")), ("Follow-ups sent", r.f("fu")), ("Cancelled by", r.f("cancelledBy")), ("Cancel reason", r.f("cancelReason")), ("Notes", r.f("notes"))] where !v.isEmpty {
            t.append("\(k): \(v)")
        }
        t.append(""); t.append("Generated \(Date.now.formatted(date: .abbreviated, time: .shortened)) by \(engine.myName)")
        return t.joined(separator: "\n")
    }

    private func actionTitle(_ i: Int) -> String {
        ["Approve for purchase", "Vendor finalised", "Payment done", "Delivered at store", "Check & add to stock"][safe: i] ?? "Next"
    }
    @ViewBuilder private func trail(_ title: String, key: String) -> some View {
        let t = BuildData.date(r.f("t_\(key)"))
        HStack {
            Image(systemName: t == nil ? "circle" : "checkmark.circle.fill").foregroundStyle(t == nil ? Color.secondary : .green)
            VStack(alignment: .leading) {
                Text(title).font(.subheadline)
                if let t { Text("\(r.f("an_\(key)")) · \(t.formatted(date: .abbreviated, time: .shortened)) · +\(ReqFlow.pointsPerStage) pt").font(.caption).foregroundStyle(.secondary) }
            }
        }
    }
    @ViewBuilder private func row(_ k: String, _ v: String) -> some View {
        if !v.isEmpty { HStack { Text(k).foregroundStyle(.secondary); Spacer(); Text(v) } }
    }
}

/// The form for finishing the current stage.
struct ReqActView: View {
    let r: BuildRecord
    @State private var nowQty = ""
    @State private var moreToCome = true
    /// Received in earlier part deliveries.
    private var already: Double { ReqFlow.isPart(r) ? r.num("recvQty") : 0 }
    /// Less than ordered would be received in total.
    private var short: Bool { already + BuildData.number(nowQty) < r.num("qty") }
    var actor: String? = nil
    var actorName: String? = nil
    var onDone: (() -> Void)? = nil
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var d = BuildData()
    @State private var mode = "Bank"

    var body: some View {
        let i = ReqFlow.index(r.status)
        NavigationStack {
            Form {
                Section { Text(r.title).bold(); Text("\(r.f("qty")) \(r.f("unit"))").foregroundStyle(.secondary) }
                switch i {
                case 0:
                    Section("Procurement") { TextField("PO / indent number (optional)", text: bind("po")); TextField("Note", text: bind("pnote")) }
                case 1:
                    Section("Vendor & supply") {
                        TextField("Vendor / supplier", text: bind("vendor"))
                        TextField("Rate per \(r.f("unit"))", text: bind("rate")).keyboardType(.decimalPad)
                        TextField("Expected delivery (days)", text: bind("eta")).keyboardType(.numberPad)
                    }
                case 2:
                    Section("Accounts") {
                        TextField("Amount paid", text: bind("amount")).keyboardType(.decimalPad)
                        Picker("Mode", selection: $mode) { ForEach(["Bank", "Cash", "UPI", "Cheque", "RTGS / NEFT", "Credit (pay later)"], id: \.self) { Text($0) } }
                        TextField("Reference / cheque no.", text: bind("ref"))
                    }
                    Section { Text("This payment is added to the company's Finance book as a purchase.").font(.caption).foregroundStyle(.secondary) }
                case 3:
                    Section("Delivery") { TextField("Challan / invoice no.", text: bind("challan")); TextField("Vehicle / courier", text: bind("vehicle")) }
                default:
                    Section("Check & add to stock") {
                        if already > 0 { Text("Ordered \(r.f("qty")) \(r.f("unit")) · received so far \(r.f("recvQty"))").font(.callout) }
                        TextField(already > 0 ? "Quantity received now" : "Quantity received in good condition", text: $nowQty).keyboardType(.decimalPad)
                        if short { Toggle("More is still to come (partly delivered)", isOn: $moreToCome) }
                        TextField("Remarks (short, damaged…)", text: bind("recvNote"))
                        Toggle("This is a fixed asset", isOn: Binding(get: { d["asAsset"] == "Yes" }, set: { d["asAsset"] = $0 ? "Yes" : "" }))
                    }
                    Section {
                        Text(d["asAsset"] == "Yes" ? "It is added to this store's fixed assets, in your custody, with its own QR sticker. It is not counted as stock to issue."
                                                    : "The received quantity is added to this store's stock, in your custody, with a QR sticker.").font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle(r.status)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") {
                        var x = d
                        if i == 2 { x["mode"] = mode }
                        if i == 1, x["amount"].isEmpty, BuildData.number(x["rate"]) > 0 { x["amount"] = String(BuildData.number(x["rate"]) * r.num("qty")) }
                        if i == 4 {
                            // The total received so far goes on the requirement; a short delivery can stay open.
                            x["recvQty"] = BuildData.plain(already + BuildData.number(nowQty))
                            if short && moreToCome { engine.reqPartReceive(r, data: x, now: nowQty, actor: actor, actorName: actorName); onDone?(); dismiss(); return }
                            x["part"] = ""
                        }
                        engine.reqAdvance(r, data: x, actor: actor, actorName: actorName)
                        onDone?(); dismiss()
                    }
                }
            }
            .onAppear {
                d = r.d
                if i == 2, d["amount"].isEmpty, r.num("rate") > 0 { d["amount"] = String(r.num("rate") * r.num("qty")) }
                if i == 4 { nowQty = BuildData.plain(max(0, r.num("qty") - already)) }
            }
        }
    }
    private func bind(_ k: String) -> Binding<String> { Binding(get: { d[k] }, set: { d[k] = $0 }) }
}

/// Points leaderboard for requirement work.
struct StockPointsSection: View {
    let reqs: [BuildRecord]
    @EnvironmentObject var engine: SyncEngine
    var body: some View {
        let top = engine.stockPoints(reqs).prefix(5)
        if !top.isEmpty {
            Section("Points") {
                ForEach(Array(top.enumerated()), id: \.offset) { n, p in
                    HStack {
                        Text(["🥇", "🥈", "🥉", "4.", "5."][n])
                        Text(p.name)
                        Spacer()
                        Text("\(p.points) pts").bold().foregroundStyle(.orange)
                    }
                }
            }
        }
    }
}

/// Stock requirements waiting at given stages, shown inside Procurement (stage 0), Vendors (1, 3) and Finance (2),
/// so each team sees the requirement the moment it reaches them. Tap to open and act.
struct ReqInboxSection: View {
    let stages: [Int]
    let title: String
    /// A company chosen at the top of the module: show only its requirements. Empty = all.
    var company = ""
    @EnvironmentObject var engine: SyncEngine
    @Query(filter: #Predicate<BuildRecord> { $0.kind == "req" && !$0.deleted }, sort: \BuildRecord.createdAt, order: .reverse) private var reqs: [BuildRecord]

    var body: some View {
        let mine = reqs.filter { r in
            ReqFlow.isOpen(r) && stages.contains(ReqFlow.index(r.status)) && (company.isEmpty || r.companyID == company)
        }
        if !mine.isEmpty {
            Section {
                ForEach(mine.prefix(30)) { r in
                    NavigationLink { ReqDetailView(r: r) } label: {
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text(r.title).font(.subheadline.weight(.semibold))
                                Spacer()
                                Text("\(r.f("qty")) \(r.f("unit"))").font(.caption).foregroundStyle(.secondary)
                            }
                            Text("\(engine.bRecord(r.projectID)?.title ?? "Store") · raised by \(r.f("an_r"))").font(.caption).foregroundStyle(.secondary)
                            ReqTracker(r: r, compact: true)
                        }
                    }
                }
            } header: { Text("\(title) · \(mine.count)") }
        }
    }
}

// MARK: - One-tap Approve from the alert
//
// A new requirement or a payment waiting for approval arrives with "Approve ✓" on the alert (Face ID first).
// It approves only what needs no form: a requirement at the Procurement step, a pending payment in a book I own.
// Anything else (or if I'm not the right person) opens the app at that screen instead.
@MainActor
enum QuickApprove {
    static func run(_ link: String, engine: SyncEngine) async {
        let parts = link.replacingOccurrences(of: "iteam://approve/", with: "").split(separator: "/").map(String.init)
        guard parts.count == 2 else { return }
        await engine.sync()
        var done = false
        if parts[0] == "req", let r = engine.bRecord(parts[1]), ReqFlow.isOpen(r), ReqFlow.index(r.status) == 0, engine.reqCanAct(r) {
            var d = r.d; d["pnote"] = "Approved from the notification"
            engine.reqAdvance(r, data: d)
            done = true
        } else if parts[0] == "fin", let ctx = engine.context {
            let id = parts[1]
            if let r = try? ctx.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.id == id })).first, r.status == "pending",
               r.book == "personal" || engine.attRecord(r.book)?.company.ownerID == engine.me {
                engine.finDecide(r, approve: true, note: "Approved from the notification")
                done = true
            }
        }
        let c = UNMutableNotificationContent()
        c.title = done ? "Approved ✓" : "Open iTeam to finish"
        c.body = done ? "Saved and sent to the team." : "This step needs details or another person — tap to open it."
        if !done { c.userInfo = ["link": link] }
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "qa_" + UUID().uuidString, content: c, trigger: nil))
    }
}


// MARK: - Never run out
//
// "Always in stock" items, delivery time and a days-left forecast from the last 30 days of use,
// so the team is told before an item finishes — early enough to re-order — not after.

enum StockRisk: Int { case ok = 0, soon, finished }

/// Quiet a warning on this phone, and notice when one has been ignored for a day.
@MainActor enum StockSnooze {
    static func set(_ id: String, days: Int) {
        UserDefaults.standard.set(Date.now.addingTimeInterval(Double(days) * 86_400), forKey: "stockSnooze." + id)
        StockRiskCache.items[id] = nil
    }
    /// True when this warning was first seen here more than 24 hours ago.
    static func overdue(_ id: String) -> Bool {
        let k = "stockSeen." + id, now = Date.now.timeIntervalSince1970
        let seen = UserDefaults.standard.double(forKey: k)
        if seen == 0 { UserDefaults.standard.set(now, forKey: k); return false }
        return now - seen > 86_400
    }
}
@MainActor enum StockRiskCache { static var items: [String: (StockRisk, Date)] = [:] }

extension SyncEngine {
    /// Average use per day over the last 30 days (issues, transfers out, wastage — everything that reduces stock).
    func stockUsePerDay(_ m: BuildRecord) -> Double {
        let since = Date.now.addingTimeInterval(-30 * 86400)
        let used = bChildren(m.id, kind: "move").filter { $0.createdAt >= since && !["Received", "Returned", "Count correction"].contains($0.f("type")) }
            .reduce(0.0) { $0 + $1.num("qty") }
        return used / 30
    }
    /// Days of stock left at the recent rate of use (nil = not used lately, can't tell).
    func stockDaysLeft(_ m: BuildRecord) -> Double? {
        let per = stockUsePerDay(m)
        return per > 0 ? max(0, bStock(m)) / per : nil
    }
    func stockRisk(_ m: BuildRecord) -> StockRisk {
        // Lists ask for this many times per redraw; the answer is kept for a few seconds.
        if let c = StockRiskCache.items[m.id], Date.now.timeIntervalSince(c.1) < 4 { return c.0 }
        let r = stockRiskNow(m)
        if StockRiskCache.items.count > 2000 { StockRiskCache.items.removeAll() }
        StockRiskCache.items[m.id] = (r, .now)
        return r
    }
    private func stockRiskNow(_ m: BuildRecord) -> StockRisk {
        guard m.kind == "material" else { return .ok }
        // "Remind tomorrow" / "Not needed" on this phone.
        if let until = UserDefaults.standard.object(forKey: "stockSnooze." + m.id) as? Date, until > .now { return .ok }
        let stock = bStock(m), always = m.f("always") == "Yes", reorder = m.num("reorder")
        let watched = always || reorder > 0
        if stock <= 0 { return watched || stockUsePerDay(m) > 0 ? .finished : .ok }
        if reorder > 0 && stock <= reorder { return .soon }
        if let e = BuildData.date(m.f("expiry")), e.timeIntervalSinceNow < 15 * 86_400 { return .soon }
        // Re-order early enough: days left ≤ delivery time + 2 safety days (7 days when no delivery time is set, for always-in-stock items).
        if let left = stockDaysLeft(m) {
            let lead = m.num("lead")
            if lead > 0 ? left <= lead + 2 : (always && left <= 7) { return .soon }
        }
        return .ok
    }
    /// "Finished", "About 5 days left · delivery 4 days", "Below re-order level".
    func stockRiskText(_ m: BuildRecord) -> String {
        [stockExpiryText(m), stockLevelText(m)].filter { !$0.isEmpty }.joined(separator: " · ")
    }
    /// "Expired 2 Dec", "Expires in 6 days" — only within 15 days of the expiry date.
    func stockExpiryText(_ m: BuildRecord) -> String {
        guard let e = BuildData.date(m.f("expiry")), bStock(m) > 0 else { return "" }
        let days = Int((e.timeIntervalSinceNow / 86_400).rounded(.up))
        if days > 15 { return "" }
        return days <= 0 ? "Expired \(e.formatted(date: .abbreviated, time: .omitted))" : "Expires in \(days) day\(days == 1 ? "" : "s")"
    }
    private func stockLevelText(_ m: BuildRecord) -> String {
        let lead = Int(m.num("lead"))
        switch stockRisk(m) {
        case .finished: return "Finished" + (lead > 0 ? " · delivery takes \(lead) day\(lead == 1 ? "" : "s")" : "")
        case .soon:
            if let left = stockDaysLeft(m) { return "About \(Int(left.rounded())) day\(Int(left.rounded()) == 1 ? "" : "s") left" + (lead > 0 ? " · delivery \(lead) day\(lead == 1 ? "" : "s")" : "") }
            return stockExpiryText(m).isEmpty ? "Below re-order level" : ""
        case .ok: return ""
        }
    }
    /// An open requirement already raised for this item (so nobody raises it twice).
    func stockOpenReq(_ m: BuildRecord) -> BuildRecord? {
        let pid = m.projectID
        let reqs = (try? context.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.kind == "req" && !$0.deleted && $0.projectID == pid }))) ?? []
        return reqs.first { ReqFlow.isOpen($0) && ($0.f("itemID") == m.id || ($0.projectID == m.projectID && $0.title.caseInsensitiveCompare(m.title) == .orderedSame)) }
    }
}
