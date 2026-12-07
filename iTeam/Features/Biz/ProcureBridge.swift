import SwiftData
import SwiftUI

// MARK: - Procurement → Stock → Finance
//
// • A requisition has item lines (item from the Stock list or new, quantity, unit, rate, store) — kept in extra["lines"].
// • "Receive delivery" makes a Delivery / GRN record with the received quantity per line (extra["recv"]). Received OK / Short
//   adds a stock-in ("Received") entry per line in the chosen store; Damaged / Rejected adds nothing. Deleting the GRN
//   removes those stock entries again (extra["moves"]).
// • The requisition shows ordered vs received per line and moves to "Partly delivered" / "Delivered" by itself.
// • Supplier bills (Procurement and Vendors) go to core Finance as "to pay"; marking them Paid records the payment.
//   A 3-way check compares ordered, received and billed amounts.
// • A low-stock item offers "Create requisition" with the item and re-order quantity filled in.
// Same on Android (ProcureBridge.kt).

struct ProcLine: Codable, Identifiable, Hashable {
    var id = UUID().uuidString
    var name = ""
    var materialID = ""
    var storeID = ""
    var qty = 0.0
    var unit = ""
    var rate = 0.0
    var value: Double { qty * rate }
}

enum Proc {
    static let receivedOK = ["Received OK", "Short"]

    static func lines(_ r: BizRecord) -> [ProcLine] { decode(r.extra["lines"]) }
    static func decode(_ s: String?) -> [ProcLine] {
        guard let s, let d = s.data(using: .utf8) else { return [] }
        return (try? JSONDecoder().decode([ProcLine].self, from: d)) ?? []
    }
    static func encode(_ l: [ProcLine]) -> String { String(data: (try? JSONEncoder().encode(l)) ?? Data(), encoding: .utf8) ?? "[]" }

    /// lineID → quantity received in one GRN.
    static func recv(_ grn: BizRecord) -> [String: Double] {
        guard let d = grn.extra["recv"]?.data(using: .utf8) else { return [:] }
        return (try? JSONDecoder().decode([String: Double].self, from: d)) ?? [:]
    }
    /// Total received per line over every GRN that went into stock.
    static func received(_ kids: [BizRecord]) -> [String: Double] {
        var out: [String: Double] = [:]
        for g in kids where g.kind == "delivery" && !g.deleted && receivedOK.contains(g.status) {
            for (k, v) in recv(g) { out[k, default: 0] += v }
        }
        return out
    }
    static func qty(_ v: Double) -> String { v == v.rounded() ? String(Int(v)) : String(format: "%.2f", v) }
}

@MainActor
extension SyncEngine {
    /// Called from saveBiz: supplier bills → Finance; a deleted GRN takes its stock entries back out.
    func procBridge(_ p: BizPayload) {
        guard p.module == "procurement" || p.module == "vendors" else { return }
        if p.kind == "bill" || (p.module == "vendors" && p.kind == "payment") { procBillToFinance(p) }
        if p.module == "procurement" && p.kind == "delivery" && p.deleted {
            let ids = (p.extra?["moves"] ?? "").split(separator: ",").map(String.init)
            for id in ids { if let m = bRecord(id), !m.deleted { bDelete(m) } }
            procUpdateStatus(parentID: p.parentID)
        }
    }

    private func procBillToFinance(_ p: BizPayload) {
        let pid = p.parentID
        let parent = try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == pid })).first
        var book = parent?.extra["company"] ?? ""
        if book.isEmpty || attRecord(book)?.company.isStaff(me) != true { book = "personal" }
        let finID = "fin_p_" + p.id
        let existing = try? context.fetch(FetchDescriptor<FinRecord>(predicate: #Predicate { $0.id == finID })).first
        guard p.amount > 0 || existing != nil else { return }
        var fd = existing?.d ?? FinData()
        let isPayment = p.kind == "payment"
        fd.title = (p.module == "vendors" ? "Vendor " : "Supplier ") + (isPayment ? "payment" : "bill") + ": " + p.title
        fd.party = parent?.title ?? ""
        fd.reference = p.title
        let paid = isPayment || p.status == "Paid"
        finSave(existing, id: finID, book: book, date: (paid ? p.date : p.due) ?? p.date ?? .now, amount: p.amount, direction: "out",
                status: paid ? "paid" : "due", category: "Purchase", data: fd, deleted: p.deleted || p.amount == 0)
    }

    /// Requisition status from what arrived: some → "Partly delivered", all lines → "Delivered".
    func procUpdateStatus(parentID: String) {
        guard let r = try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == parentID })).first else { return }
        let lines = Proc.lines(r)
        guard !lines.isEmpty, !["Rejected", "Closed"].contains(r.status) else { return }
        let kids = (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.parentID == parentID && !$0.deleted }))) ?? []
        let got = Proc.received(kids)
        let any = lines.contains { (got[$0.id] ?? 0) > 0 }
        let all = lines.allSatisfy { (got[$0.id] ?? 0) + 0.0001 >= $0.qty }
        let next = all ? "Delivered" : any ? "Partly delivered" : (["Partly delivered", "Delivered"].contains(r.status) ? "Ordered" : r.status)
        guard next != r.status else { return }
        var p = BizPayload(r); p.status = next; p.at = .now
        saveBiz(p, convID: r.convID)
    }

    /// Makes the GRN and, when the goods are accepted, a stock-in entry per line.
    func procReceive(req: BizRecord, lines: [ProcLine], qty: [String: Double], condition: String, challan: String, supplier: String, date: Date, note: String) {
        var moves: [String] = []
        if Proc.receivedOK.contains(condition) {
            for l in lines {
                let q = qty[l.id] ?? 0
                guard q > 0, let store = bRecord(l.storeID) else { continue }
                // The item in that store: the one picked, or the same name, or a new one.
                var matID = ""
                if let m = bRecord(l.materialID), m.projectID == store.id, !m.deleted { matID = m.id }
                else if let m = bChildrenOfStore(store.id).first(where: { $0.title.caseInsensitiveCompare(l.name) == .orderedSame }) { matID = m.id }
                else {
                    var d = BuildData(); d["name"] = l.name; d["unit"] = l.unit; d["rate"] = l.rate > 0 ? Proc.qty(l.rate) : ""; d["supplier"] = supplier
                    matID = bSave(kind: "material", existing: nil, company: store.companyID, project: store.id, status: "", data: d)
                }
                var d = BuildData()
                d["type"] = "Received"; d["qty"] = Proc.qty(q); d["date"] = BuildData.dateString(date); d["party"] = supplier
                d["challan"] = challan.isEmpty ? "GRN · \(req.title)" : challan
                d["rate"] = l.rate > 0 ? Proc.qty(l.rate) : ""
                d["note"] = "Procurement: \(req.title)"
                moves.append(bSave(kind: "move", existing: nil, company: store.companyID, project: store.id, parent: matID, status: "", data: d))
            }
        }
        var g = BizPayload(BizRecord(id: "p_" + UUID().uuidString))
        g.module = "procurement"; g.kind = "delivery"; g.parentID = req.id; g.subjectID = req.subjectID
        g.title = challan.isEmpty ? "GRN \(date.formatted(date: .abbreviated, time: .omitted))" : challan
        g.date = date; g.status = condition
        let summary = lines.compactMap { l in (qty[l.id] ?? 0) > 0 ? "\(Proc.qty(qty[l.id]!)) \(l.unit) \(l.name)" : nil }.joined(separator: ", ")
        g.notes = [summary, supplier.isEmpty ? "" : "From \(supplier)", note, moves.isEmpty ? "Not added to stock" : "Added to stock"].filter { !$0.isEmpty }.joined(separator: " · ")
        let recvJSON = String(data: (try? JSONEncoder().encode(qty.filter { $0.value > 0 })) ?? Data(), encoding: .utf8) ?? "{}"
        g.extra = ["recv": recvJSON, "moves": moves.joined(separator: ",")]
        g.at = .now
        saveBiz(g, convID: req.convID)
        procUpdateStatus(parentID: req.id)
    }

    func bChildrenOfStore(_ storeID: String) -> [BuildRecord] {
        (try? context.fetch(FetchDescriptor<BuildRecord>(predicate: #Predicate { $0.projectID == storeID && $0.kind == "material" && !$0.deleted }))) ?? []
    }

    /// Low stock → a requisition in Procurement, with the item and the re-order quantity.
    @discardableResult
    func procRequisition(for m: BuildRecord) -> String {
        let reorder = max(m.num("reorder"), 1)
        let line = ProcLine(name: m.title, materialID: m.id, storeID: m.projectID, qty: reorder, unit: m.f("unit"), rate: m.num("rate"))
        var p = BizPayload(BizRecord(id: "p_" + UUID().uuidString))
        p.module = "procurement"; p.kind = "request"
        p.title = "\(Proc.qty(reorder)) \(m.f("unit")) \(m.title)".trimmingCharacters(in: .whitespaces)
        p.subtitle = bRecord(m.projectID)?.title ?? ""
        p.amount = line.value; p.status = "Waiting for approval"; p.due = Date.now.addingTimeInterval(7 * 86400)
        p.notes = "Low stock: \(Proc.qty(bStock(m))) \(m.f("unit")) left"
        p.extra = ["lines": Proc.encode([line]), "company": m.companyID]
        p.at = .now
        saveBiz(p, convID: "")
        Haptics.success()
        return p.id
    }
}

// MARK: - Items section on a requisition

struct ProcItemsSection: View {
    let req: BizRecord
    let children: [BizRecord]
    let mine: Bool
    @EnvironmentObject var engine: SyncEngine
    @State private var editing = false
    @State private var receiving = false

    var body: some View {
        let lines = Proc.lines(req)
        let got = Proc.received(children)
        Section {
            if lines.isEmpty {
                Text("No items yet. Add the items with quantity, rate and the store they go to — deliveries can then go straight into Stock.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            ForEach(lines) { l in
                let r = got[l.id] ?? 0
                VStack(alignment: .leading, spacing: 2) {
                    HStack {
                        Text(l.name).font(.subheadline.weight(.semibold))
                        Spacer()
                        Text(BizSpecs.money(l.value)).font(.subheadline)
                    }
                    Text("Ordered \(Proc.qty(l.qty)) \(l.unit) @ \(BizSpecs.money(l.rate)) · received \(Proc.qty(r))\(l.storeID.isEmpty ? "" : " · " + (engine.bRecord(l.storeID)?.title ?? ""))")
                        .font(.caption).foregroundStyle(r + 0.0001 >= l.qty ? .green : r > 0 ? .orange : .secondary)
                }
            }
            if !lines.isEmpty { matchView(lines, got) }
            if mine {
                Button(lines.isEmpty ? "Add items" : "Edit items", systemImage: "list.bullet.rectangle") { editing = true }
                if !lines.isEmpty { Button("Receive delivery into stock", systemImage: "shippingbox.and.arrow.backward") { receiving = true } }
            }
        } header: { Text("Items") }
        .sheet(isPresented: $editing) { NavigationStack { ProcLinesEditor(req: req) } }
        .sheet(isPresented: $receiving) { NavigationStack { ProcReceiveView(req: req, children: children) } }
    }

    /// 3-way check: ordered (items), PO, received value, billed.
    @ViewBuilder private func matchView(_ lines: [ProcLine], _ got: [String: Double]) -> some View {
        let ordered = lines.reduce(0) { $0 + $1.value }
        let po = children.filter { $0.kind == "po" && !$0.deleted && $0.status != "Cancelled" }.reduce(0) { $0 + $1.amount }
        let received = lines.reduce(0) { $0 + (got[$1.id] ?? 0) * $1.rate }
        let billed = children.filter { $0.kind == "bill" && !$0.deleted }.reduce(0) { $0 + $1.amount }
        let off = { (a: Double, b: Double) in a > 0 && b > 0 && abs(a - b) > max(1, a * 0.01) }
        VStack(alignment: .leading, spacing: 4) {
            Text("Ordered \(BizSpecs.money(ordered)) · PO \(BizSpecs.money(po)) · Received \(BizSpecs.money(received)) · Billed \(BizSpecs.money(billed))")
                .font(.caption.monospacedDigit())
            if off(po, ordered) { Label("PO amount differs from the items ordered", systemImage: "exclamationmark.triangle.fill").font(.caption).foregroundStyle(.orange) }
            if off(billed, received) { Label("Bill differs from what was received", systemImage: "exclamationmark.triangle.fill").font(.caption).foregroundStyle(.red) }
            if billed > 0, received == 0 { Label("Billed but nothing received yet", systemImage: "exclamationmark.triangle.fill").font(.caption).foregroundStyle(.red) }
        }
    }
}

struct ProcLinesEditor: View {
    let req: BizRecord
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<BuildRecord> { ($0.kind == "store" || $0.kind == "material") && !$0.deleted }) private var stock: [BuildRecord]
    @State private var lines: [ProcLine] = []
    @State private var loaded = false

    private var company: String { req.extra["company"] ?? "" }
    private var stores: [BuildRecord] { stock.filter { $0.kind == "store" && (company.isEmpty || $0.companyID == company) }.sorted { $0.title < $1.title } }

    var body: some View {
        Form {
            ForEach($lines) { $l in
                Section {
                    TextField("Item", text: $l.name)
                    let matches = stock.filter { $0.kind == "material" && !l.name.isEmpty && l.materialID.isEmpty && $0.title.localizedCaseInsensitiveContains(l.name) }.prefix(4)
                    ForEach(Array(matches)) { m in
                        Button("Use stock item: \(m.title) (\(stores.first { $0.id == m.projectID }?.title ?? ""))") {
                            l.name = m.title; l.materialID = m.id; l.storeID = m.projectID; l.unit = m.f("unit"); if l.rate == 0 { l.rate = m.num("rate") }
                        }.font(.caption)
                    }
                    HStack {
                        TextField("Quantity", value: $l.qty, format: .number).keyboardType(.decimalPad)
                        TextField("Unit", text: $l.unit).frame(maxWidth: 90)
                    }
                    TextField("Rate", value: $l.rate, format: .number).keyboardType(.decimalPad)
                    Picker("Store / site", selection: $l.storeID) {
                        Text("Choose").tag("")
                        ForEach(stores) { s in Text(s.title).tag(s.id) }
                    }
                    LabeledContent("Value", value: BizSpecs.money(l.value))
                }
            }
            .onDelete { lines.remove(atOffsets: $0) }
            Button("Add an item", systemImage: "plus") { lines.append(ProcLine(storeID: stores.first?.id ?? "")) }
            if stores.isEmpty { Text("No store yet. Create one in Stock so deliveries can be added to it.").font(.footnote).foregroundStyle(.secondary) }
        }
        .navigationTitle("Items")
        .onAppear { if !loaded { lines = Proc.lines(req); loaded = true } }
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button("Save") {
                    var p = BizPayload(req)
                    let clean = lines.filter { !$0.name.trimmingCharacters(in: .whitespaces).isEmpty && $0.qty > 0 }
                    var x = req.extra; x["lines"] = Proc.encode(clean); p.extra = x
                    let total = clean.reduce(0) { $0 + $1.value }
                    if total > 0 { p.amount = total }
                    p.at = .now
                    engine.saveBiz(p, convID: req.convID)
                    Haptics.success(); dismiss()
                }
            }
        }
    }
}

struct ProcReceiveView: View {
    let req: BizRecord
    let children: [BizRecord]
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var qty: [String: Double] = [:]
    @State private var condition = "Received OK"
    @State private var challan = ""
    @State private var supplier = ""
    @State private var date = Date.now
    @State private var note = ""

    var body: some View {
        let lines = Proc.lines(req)
        let got = Proc.received(children)
        Form {
            Section {
                TextField("Challan / GRN no.", text: $challan)
                TextField("Supplier", text: $supplier)
                DatePicker("Received on", selection: $date, displayedComponents: .date)
                Picker("Condition", selection: $condition) {
                    ForEach(["Received OK", "Short", "Damaged", "Rejected"], id: \.self) { Text($0).tag($0) }
                }
            } footer: {
                Text(Proc.receivedOK.contains(condition) ? "Each item below is added to its store as “Received”." : "Damaged or rejected goods are recorded but not added to stock.")
            }
            Section("Received now") {
                ForEach(lines) { l in
                    let left = max(l.qty - (got[l.id] ?? 0), 0)
                    HStack {
                        VStack(alignment: .leading) {
                            Text(l.name)
                            Text("Left \(Proc.qty(left)) \(l.unit) · \(engine.bRecord(l.storeID)?.title ?? "no store — not added")").font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        TextField("Qty", value: Binding(get: { qty[l.id] ?? left }, set: { qty[l.id] = $0 }), format: .number)
                            .keyboardType(.decimalPad).multilineTextAlignment(.trailing).frame(maxWidth: 90)
                    }
                }
            }
            Section { TextField("Note", text: $note, axis: .vertical) }
        }
        .navigationTitle("Receive delivery")
        .onAppear {
            if supplier.isEmpty {
                supplier = children.first { $0.kind == "quote" && $0.status == "Selected" }?.title
                    ?? children.first { $0.kind == "po" }?.title ?? ""
            }
        }
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button("Save") {
                    var all: [String: Double] = [:]
                    for l in lines { all[l.id] = qty[l.id] ?? max(l.qty - (got[l.id] ?? 0), 0) }
                    engine.procReceive(req: req, lines: lines, qty: all, condition: condition, challan: challan, supplier: supplier, date: date, note: note)
                    Haptics.big(); dismiss()
                }
            }
        }
    }
}
