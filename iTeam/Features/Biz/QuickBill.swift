import SwiftUI
import SwiftData

/// Shop & Khata → counter sale (POS): item lines, discount, tax, payment mode.
/// Saves the sale in Finance (Personal or the chosen company); with a customer picked it also goes into their khata
/// (credit sale = they owe it; paid sale = credit and payment together). The receipt can be shared or made a PDF.
struct QuickBillView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<BizRecord> { $0.module == "khata" && $0.kind == "customer" && !$0.deleted }, sort: \BizRecord.title) private var customers: [BizRecord]
    @Query(filter: #Predicate<BuildRecord> { !$0.deleted && ($0.kind == "store" || $0.kind == "project" || $0.kind == "material") }) private var stock: [BuildRecord]
    @AppStorage("activeCompanyID") private var companyID = ""
    @AppStorage("pos.billNo") private var billNo = 0
    @AppStorage("pos.tax") private var taxText = "0"
    /// The store (or site) whose stock is sold at this counter. Empty: the bill is typed, stock is not touched.
    @AppStorage("pos.store") private var storeID = ""

    struct Line: Identifiable { let id = UUID(); var name = ""; var qty = "1"; var rate = ""; var itemID = "" }
    @State private var lines = [Line()]
    @State private var numbering = false
    @State private var numberProblem: String?
    @State private var discountText = ""
    @State private var mode = "Cash"
    @State private var customerID = ""
    @State private var saved: String?
    /// Whose money: "" = Personal, or a company id. Asked here instead of taking the company that happens to be open.
    @State private var book = ""
    @State private var isReturn = false
    @State private var againstBill = ""
    @State private var scanning = false
    @State private var scanNote = ""

    private func n(_ s: String) -> Double { Double(s.replacingOccurrences(of: ",", with: "").trimmingCharacters(in: .whitespaces)) ?? 0 }
    private var good: [Line] { lines.filter { !$0.name.trimmingCharacters(in: .whitespaces).isEmpty && n($0.rate) > 0 && n($0.qty) > 0 } }
    private var subtotal: Double { good.reduce(0) { $0 + n($1.qty) * n($1.rate) } }
    private var discount: Double { min(n(discountText), subtotal) }
    private var tax: Double { ((subtotal - discount) * n(taxText) / 100).rounded() }
    private var total: Double { subtotal - discount + tax }
    private var customer: BizRecord? { customers.first { $0.id == customerID } }
    private var shop: String { engine.attRecord(book)?.company.name ?? engine.myName }
    private var credit: Bool { mode.hasPrefix("Credit") }
    /// A sale line that asks for more than the store holds: the bill cannot be saved (stock would go below zero).
    private var shortStock: Bool { !isReturn && good.contains { l in item(l.itemID).map { n(l.qty) > engine.bStock($0) + 0.0001 } ?? false } }
    private var modes: [String] { isReturn ? ["Cash", "UPI", "Card", "Bank", "Credit note (reduce what they owe)"] : ["Cash", "UPI", "Card", "Bank", "Credit (pay later)"] }

    private func canSee(_ p: BuildRecord) -> Bool { p.ownerID == engine.me || p.d.team.contains(engine.me) || p.d.admins.contains(engine.me) }
    private var places: [BuildRecord] { stock.filter { ($0.kind == "store" || $0.kind == "project") && canSee($0) }.sorted { $0.title < $1.title } }
    private var items: [BuildRecord] { storeID.isEmpty ? [] : stock.filter { $0.kind == "material" && $0.projectID == storeID && $0.f("dead").isEmpty }.sorted { $0.title < $1.title } }
    private func item(_ id: String) -> BuildRecord? { id.isEmpty ? nil : items.first { $0.id == id } }
    private func price(_ m: BuildRecord) -> String { m.f("sell").isEmpty ? m.f("rate") : m.f("sell") }

    /// Adds a stock item to the bill; the same item again adds one more.
    private func add(_ m: BuildRecord) {
        if let i = lines.firstIndex(where: { $0.itemID == m.id }) { lines[i].qty = BuildFmt.fmtQty(n(lines[i].qty) + 1) }
        else {
            let l = Line(name: m.title, qty: "1", rate: price(m), itemID: m.id)
            if let i = lines.firstIndex(where: { $0.name.isEmpty && $0.rate.isEmpty }) { lines[i] = l } else { lines.append(l) }
        }
        Haptics.tap()
    }

    private func scanned(_ text: String) {
        scanNote = ""
        let found = BuildQR.id(from: text).flatMap { id in items.first { $0.id == id } } ?? items.first { !$0.f("barcode").isEmpty && $0.f("barcode") == text }
        if let found { add(found) } else { scanNote = String(localized: "No item with this code in the chosen store. Open the item in Stock and fill in its barcode, or print its QR sticker.") }
    }

    var body: some View {
        Form {
            Section {
                Picker("Bill type", selection: $isReturn) { Text("Sale").tag(false); Text("Return").tag(true) }.pickerStyle(.segmented)
                if isReturn { TextField("Against bill no. (if known)", text: $againstBill).keyboardType(.numberPad) }
                let books: [(id: String, name: String)] = engine.crmCompanies()
                Picker("Whose money", selection: $book) {
                    Text("Personal").tag("")
                    ForEach(books, id: \.id) { b in Text(b.name).tag(b.id) }
                }
                Picker("Stock from", selection: $storeID) {
                    Text("No stock (type the items)").tag("")
                    ForEach(places) { p in Text(p.title).tag(p.id) }
                }
            } footer: {
                Text(storeID.isEmpty ? "Pick a store from Stock & Inventory and each sale takes its items out of that store's stock; a return puts them back."
                     : (isReturn ? "Returned items go back into this store's stock." : "Sold items are taken out of this store's stock (an Issued entry with the bill number)."))
            }
            Section("Items") {
                if !storeID.isEmpty {
                    Button { scanning = true } label: { Label("Scan an item (barcode or QR sticker)", systemImage: "barcode.viewfinder") }
                    Menu {
                        ForEach(items.prefix(150)) { m in Button("\(m.title) · \(BuildFmt.fmtQty(engine.bStock(m))) \(m.f("unit"))") { add(m) } }
                    } label: { Label("Pick from stock", systemImage: "shippingbox") }
                    if !scanNote.isEmpty { Text(scanNote).font(.footnote).foregroundStyle(.orange) }
                }
                ForEach($lines) { $l in
                    VStack(alignment: .leading, spacing: 6) {
                        TextField("Item", text: $l.name)
                        HStack {
                            TextField("Qty", text: $l.qty).keyboardType(.decimalPad).frame(width: 70)
                            Text("×").foregroundStyle(.secondary)
                            TextField("Rate", text: $l.rate).keyboardType(.decimalPad)
                            Spacer()
                            Text(Money.format(n(l.qty) * n(l.rate))).foregroundStyle(.secondary)
                        }
                        if let m = item(l.itemID) {
                            let have = engine.bStock(m)
                            Text("In stock: \(BuildFmt.fmtQty(have)) \(m.f("unit"))").font(.caption).foregroundStyle(.secondary)
                            if !isReturn && n(l.qty) > have { Text("More than the stock holds. Receive the stock first, or lower the quantity.").font(.caption).foregroundStyle(.red) }
                        }
                    }
                }
                .onDelete { lines.remove(atOffsets: $0); if lines.isEmpty { lines = [Line()] } }
                Button("Add item", systemImage: "plus.circle.fill") { lines.append(Line()) }
            }
            Section("Bill") {
                HStack { Text("Discount"); Spacer(); TextField("0", text: $discountText).keyboardType(.decimalPad).multilineTextAlignment(.trailing).frame(width: 110) }
                HStack { Text("Tax %"); Spacer(); TextField("0", text: $taxText).keyboardType(.decimalPad).multilineTextAlignment(.trailing).frame(width: 110) }
                LabeledContent("Subtotal", value: Money.format(subtotal))
                if tax > 0 { LabeledContent("Tax", value: Money.format(tax)) }
                LabeledContent(isReturn ? "Refund" : "Total") { Text(Money.format(total)).font(.title3.bold()) }
            }
            Section {
                Picker(isReturn ? "Refund by" : "Payment", selection: $mode) { ForEach(modes, id: \.self) { Text(LocalizedStringKey($0)).tag($0) } }
                Picker("Customer", selection: $customerID) {
                    Text("Walk-in").tag("")
                    ForEach(customers) { Text($0.title).tag($0.id) }
                }
            } footer: {
                Text(isReturn ? (credit ? "A credit note needs a customer: it reduces what they owe you." : "The refund is written in Finance as a refund paid.")
                     : (credit ? "A credit sale needs a customer: it is added to what they owe you." : "With a customer picked, the sale and the payment both go into their khata."))
            }
            Section {
                if let numberProblem { Text(numberProblem).font(.footnote).foregroundStyle(.red) }
                Button { save() } label: { Label(isReturn ? "Save return" : "Save bill", systemImage: "checkmark.circle.fill").frame(maxWidth: .infinity) }
                    .buttonStyle(.glassProminent)
                    .disabled(good.isEmpty || (credit && customer == nil) || shortStock || numbering)
            }
            if let saved {
                Section("Saved") {
                    Text(saved).font(.footnote.monospaced())
                    ShareMenu(title: "Bill", text: { saved }, html: { "<pre style='font-size:13px'>" + saved.replacingOccurrences(of: "<", with: "&lt;") + "</pre>" },
                              label: "Share receipt / PDF", module: "Shop & Khata", icon: Currency.icon(".circle.fill"), colors: [0xF7971E, 0xFFD200])
                    Button("New bill") { lines = [Line()]; discountText = ""; againstBill = ""; self.saved = nil }
                }
            }
            Section {
                NavigationLink { DayEndView(book: book.isEmpty ? "personal" : book, shop: shop) } label: { Label("Day-end report", systemImage: "moon.stars.fill") }
            } footer: { Text("Today's bills, money by payment mode, returns and the cash that should be in the drawer.") }
        }
        .navigationTitle("Counter sale")
        .onAppear { if book.isEmpty, engine.attRecord(companyID) != nil { book = companyID } }
        .onChange(of: isReturn) { _, _ in mode = "Cash" }
        .sheet(isPresented: $scanning) {
            CodeScanSheet(title: "Scan an item", hint: "The barcode printed on the pack, or the item's iTeam QR sticker.") { scanned($0) }
        }
    }

    /// Bill numbers (19 Dec 2026) come from the iTeam server — one counter per company, shared by everyone billing in it —
    /// so two bills of a shop never carry the same number, even from two counters at once.
    private func save() {
        guard !numbering else { return }
        numbering = true; numberProblem = nil
        let bookID = engine.attRecord(book) != nil ? book : "personal"
        Task {
            defer { numbering = false }
            do { billNo = try await engine.docNumber(book: bookID, series: "BILL", floor: billNo); finish() }
            catch { numberProblem = error.localizedDescription; Haptics.warning() }
        }
    }

    private func finish() {
        let items = good.map { "\($0.name.trimmingCharacters(in: .whitespaces)) — \($0.qty) × \(Money.format(n($0.rate))) = \(Money.format(n($0.qty) * n($0.rate)))" }
        let against = againstBill.trimmingCharacters(in: .whitespaces)
        var text = "\(shop)\n\(isReturn ? "RETURN no." : "Bill no.") \(billNo) · \(Date.now.formatted(date: .abbreviated, time: .shortened))\n"
        if isReturn && !against.isEmpty { text += "Against bill no. \(against)\n" }
        if let c = customer { text += "Customer: \(c.title)\n" }
        text += "\n" + items.joined(separator: "\n") + "\n\nSubtotal: \(Money.format(subtotal))"
        if discount > 0 { text += "\nDiscount: −\(Money.format(discount))" }
        if tax > 0 { text += "\nTax (\(taxText)%): \(Money.format(tax))" }
        if isReturn { text += "\nREFUND: \(Money.format(total))\nRefund by: \(credit ? "Credit note" : mode)" }
        else { text += "\nTOTAL: \(Money.format(total))\nPayment: \(credit ? "Credit (to pay later)" : mode)\n\nThank you!" }

        // Finance: a sale is income (due when sold on credit); a return is a refund paid.
        var fd = FinData(); fd.party = customer?.title ?? "Walk-in"; fd.note = items.joined(separator: "; ")
        let bookID = engine.attRecord(book) != nil ? book : "personal"
        if isReturn {
            fd.title = "Sales return · no. \(billNo)" + (against.isEmpty ? "" : " (bill \(against))"); fd.mode = credit ? "Credit note" : mode
            engine.finSave(nil, book: bookID, date: .now, amount: total, direction: "refundOut", status: "paid", category: "Sales return", data: fd)
        } else {
            fd.title = "Sale · bill \(billNo)"; fd.mode = credit ? "Cash" : mode
            engine.finSave(nil, book: bookID, date: .now, amount: total, direction: "in", status: credit ? "due" : "paid", category: "Sales", data: fd)
        }

        // Khata. Sale: what they took, and the payment when paid now. Return on a credit note: they owe that much less.
        if let c = customer {
            func child(_ kind: String, _ note: String, sub: String = "") {
                var p = BizPayload(BizRecord(id: "biz_" + UUID().uuidString))
                p.module = "khata"; p.kind = kind; p.parentID = c.id; p.subjectID = c.subjectID
                p.amount = total; p.date = .now; p.notes = note; p.subtitle = sub; p.at = .now
                engine.saveBiz(p, convID: c.convID)
            }
            if isReturn { if credit { child("got", "Return no. \(billNo): " + items.joined(separator: "; "), sub: "Credit note") } }
            else {
                child("gave", "Bill \(billNo): " + items.joined(separator: "; "))
                if !credit { child("got", "Bill \(billNo)", sub: mode) }
            }
        }

        // Stock: sold items leave the store, returned items come back.
        for l in good {
            guard let m = item(l.itemID) else { continue }
            var mv = BuildData()
            mv["type"] = isReturn ? "Returned" : "Issued"; mv["qty"] = l.qty; mv["rate"] = l.rate; mv["date"] = BuildData.dateString(.now)
            mv["party"] = customer?.title ?? "Counter sale"; mv["challan"] = (isReturn ? "Return " : "Bill ") + "\(billNo)"
            engine.bSave(kind: "move", existing: nil, company: m.companyID, project: m.projectID, parent: m.id, status: "", data: mv)
        }
        saved = text
        Haptics.big()
    }
}

/// Shop & Khata → day-end report: the day's counter bills from Finance.
struct DayEndView: View {
    let book: String
    let shop: String
    @Query(filter: #Predicate<FinRecord> { !$0.deleted && $0.kind == "entry" && ($0.category == "Sales" || $0.category == "Sales return") }) private var all: [FinRecord]
    @State private var day = Date.now

    private var today: [FinRecord] { all.filter { $0.book == book && Calendar.current.isDate($0.date, inSameDayAs: day) } }
    private var sales: [FinRecord] { today.filter { $0.category == "Sales" && $0.direction == "in" } }
    private var returns: [FinRecord] { today.filter { $0.category == "Sales return" } }
    private func byMode(_ list: [FinRecord], sale: Bool) -> [(String, Double)] {
        let groups = Dictionary(grouping: list) { r in sale && r.status == "due" ? "Credit (to pay later)" : r.d.mode }
        return groups.map { ($0.key, $0.value.reduce(0) { $0 + $1.amount }) }.sorted { $0.0 < $1.0 }
    }
    private func sum(_ l: [FinRecord]) -> Double { l.reduce(0) { $0 + $1.amount } }
    private var cash: Double {
        sum(sales.filter { $0.status != "due" && $0.d.mode == "Cash" }) - sum(returns.filter { $0.d.mode == "Cash" })
    }

    private var text: String {
        var t = "\(shop)\nDay-end report · \(day.formatted(date: .long, time: .omitted))\n\nBills: \(sales.count)\nSales: \(Money.format(sum(sales)))\n"
        for (m, a) in byMode(sales, sale: true) { t += "  \(m): \(Money.format(a))\n" }
        t += "\nReturns: \(returns.count)\nRefunds: \(Money.format(sum(returns)))\n"
        for (m, a) in byMode(returns, sale: false) { t += "  \(m): \(Money.format(a))\n" }
        t += "\nNet sales: \(Money.format(sum(sales) - sum(returns)))\nCash that should be in the drawer: \(Money.format(cash))\n"
        return t
    }
    private var html: String {
        func e(_ s: String) -> String { PDFMaker.esc(s) }
        var h = "<h2>\(e(shop))</h2><p>Day-end report · \(e(day.formatted(date: .long, time: .omitted)))</p><table border='1' cellpadding='5' style='border-collapse:collapse;width:100%'>"
        h += "<tr><th align='left'>Bills</th><td>\(sales.count)</td></tr><tr><th align='left'>Sales</th><td>\(Money.format(sum(sales)))</td></tr>"
        for (m, a) in byMode(sales, sale: true) { h += "<tr><td>&nbsp;&nbsp;\(e(m))</td><td>\(Money.format(a))</td></tr>" }
        h += "<tr><th align='left'>Returns</th><td>\(returns.count)</td></tr><tr><th align='left'>Refunds</th><td>\(Money.format(sum(returns)))</td></tr>"
        for (m, a) in byMode(returns, sale: false) { h += "<tr><td>&nbsp;&nbsp;\(e(m))</td><td>\(Money.format(a))</td></tr>" }
        h += "<tr><th align='left'>Net sales</th><td><b>\(Money.format(sum(sales) - sum(returns)))</b></td></tr><tr><th align='left'>Cash that should be in the drawer</th><td><b>\(Money.format(cash))</b></td></tr></table>"
        h += "<h3>Bills</h3><table border='1' cellpadding='4' style='border-collapse:collapse;width:100%'><tr><th>Time</th><th>Bill</th><th>Customer</th><th>Mode</th><th>Amount</th></tr>"
        for r in today.sorted(by: { $0.date < $1.date }) {
            h += "<tr><td>\(r.date.formatted(date: .omitted, time: .shortened))</td><td>\(e(r.d.title))</td><td>\(e(r.d.party))</td><td>\(e(r.status == "due" ? "Credit" : r.d.mode))</td><td>\(r.category == "Sales return" ? "−" : "")\(Money.format(r.amount))</td></tr>"
        }
        return h + "</table>"
    }

    var body: some View {
        List {
            Section { DatePicker("Day", selection: $day, in: ...Date.now, displayedComponents: [.date]) }
            Section("Sales") {
                LabeledContent("Bills", value: "\(sales.count)")
                LabeledContent("Sales", value: Money.format(sum(sales)))
                ForEach(Array(byMode(sales, sale: true).enumerated()), id: \.offset) { _, row in LabeledContent(LocalizedStringKey(row.0), value: Money.format(row.1)).font(.subheadline) }
            }
            Section("Returns") {
                LabeledContent("Returns", value: "\(returns.count)")
                LabeledContent("Refunds", value: Money.format(sum(returns)))
                ForEach(Array(byMode(returns, sale: false).enumerated()), id: \.offset) { _, row in LabeledContent(LocalizedStringKey(row.0), value: Money.format(row.1)).font(.subheadline) }
            }
            Section {
                LabeledContent("Net sales") { Text(Money.format(sum(sales) - sum(returns))).bold() }
                LabeledContent("Cash that should be in the drawer") { Text(Money.format(cash)).bold() }
            } footer: { Text("Counts the counter bills and returns saved on this day in this book. Cash in the drawer = cash sales minus cash refunds; money you put in or took out of the drawer is not counted.") }
            Section {
                ShareMenu(title: "Day-end report", text: { text }, html: { html }, label: "Share report / PDF", module: "Shop & Khata", icon: Currency.icon(".circle.fill"), colors: [0xF7971E, 0xFFD200])
            }
        }
        .listStyle(.insetGrouped)
        .lookScreen()
        .navigationTitle("Day-end report")
    }
}
