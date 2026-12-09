import SwiftUI
import SwiftData

/// Shop & Khata → counter sale (POS): item lines, discount, tax, payment mode.
/// Saves the sale in Finance (Personal or the chosen company); with a customer picked it also goes into their khata
/// (credit sale = they owe it; paid sale = credit and payment together). The receipt can be shared or made a PDF.
struct QuickBillView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query(filter: #Predicate<BizRecord> { $0.module == "khata" && $0.kind == "customer" && !$0.deleted }, sort: \BizRecord.title) private var customers: [BizRecord]
    @AppStorage("activeCompanyID") private var companyID = ""
    @AppStorage("pos.billNo") private var billNo = 0
    @AppStorage("pos.tax") private var taxText = "0"

    struct Line: Identifiable { let id = UUID(); var name = ""; var qty = "1"; var rate = "" }
    @State private var lines = [Line()]
    @State private var discountText = ""
    @State private var mode = "Cash"
    @State private var customerID = ""
    @State private var saved: String?

    private func n(_ s: String) -> Double { Double(s.replacingOccurrences(of: ",", with: "").trimmingCharacters(in: .whitespaces)) ?? 0 }
    private var good: [Line] { lines.filter { !$0.name.trimmingCharacters(in: .whitespaces).isEmpty && n($0.rate) > 0 && n($0.qty) > 0 } }
    private var subtotal: Double { good.reduce(0) { $0 + n($1.qty) * n($1.rate) } }
    private var discount: Double { min(n(discountText), subtotal) }
    private var tax: Double { ((subtotal - discount) * n(taxText) / 100).rounded() }
    private var total: Double { subtotal - discount + tax }
    private var customer: BizRecord? { customers.first { $0.id == customerID } }
    private var shop: String { engine.attRecord(companyID)?.company.name ?? engine.myName }

    var body: some View {
        Form {
            Section("Items") {
                ForEach($lines) { $l in
                    VStack(spacing: 6) {
                        TextField("Item", text: $l.name)
                        HStack {
                            TextField("Qty", text: $l.qty).keyboardType(.decimalPad).frame(width: 70)
                            Text("×").foregroundStyle(.secondary)
                            TextField("Rate", text: $l.rate).keyboardType(.decimalPad)
                            Spacer()
                            Text(Money.format(n(l.qty) * n(l.rate))).foregroundStyle(.secondary)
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
                LabeledContent("Total") { Text(Money.format(total)).font(.title3.bold()) }
            }
            Section {
                Picker("Payment", selection: $mode) { ForEach(["Cash", "UPI", "Card", "Bank", "Credit (pay later)"], id: \.self) { Text($0).tag($0) } }
                Picker("Customer", selection: $customerID) {
                    Text("Walk-in").tag("")
                    ForEach(customers) { Text($0.title).tag($0.id) }
                }
            } footer: {
                Text(mode.hasPrefix("Credit") ? "A credit sale needs a customer: it is added to what they owe you." : "With a customer picked, the sale and the payment both go into their khata.")
            }
            Section {
                Button { save() } label: { Label("Save bill", systemImage: "checkmark.circle.fill").frame(maxWidth: .infinity) }
                    .buttonStyle(.glassProminent)
                    .disabled(good.isEmpty || (mode.hasPrefix("Credit") && customer == nil))
            }
            if let saved {
                Section("Saved") {
                    Text(saved).font(.footnote.monospaced())
                    ShareMenu(title: "Bill", text: { saved }, html: { "<pre style='font-size:13px'>" + saved.replacingOccurrences(of: "<", with: "&lt;") + "</pre>" },
                              label: "Share receipt / PDF", module: "Shop & Khata", icon: "indianrupeesign.circle.fill", colors: [0xF7971E, 0xFFD200])
                    Button("New bill") { lines = [Line()]; discountText = ""; self.saved = nil }
                }
            }
        }
        .navigationTitle("Counter sale")
    }

    private func save() {
        billNo += 1
        let credit = mode.hasPrefix("Credit")
        let items = good.map { "\($0.name.trimmingCharacters(in: .whitespaces)) — \($0.qty) × \(Money.format(n($0.rate))) = \(Money.format(n($0.qty) * n($0.rate)))" }
        var text = "\(shop)\nBill no. \(billNo) · \(Date.now.formatted(date: .abbreviated, time: .shortened))\n"
        if let c = customer { text += "Customer: \(c.title)\n" }
        text += "\n" + items.joined(separator: "\n") + "\n\nSubtotal: \(Money.format(subtotal))"
        if discount > 0 { text += "\nDiscount: −\(Money.format(discount))" }
        if tax > 0 { text += "\nTax (\(taxText)%): \(Money.format(tax))" }
        text += "\nTOTAL: \(Money.format(total))\nPayment: \(credit ? "Credit (to pay later)" : mode)\n\nThank you!"

        // Finance: one income entry, due when sold on credit.
        var fd = FinData(); fd.title = "Sale · bill \(billNo)"; fd.party = customer?.title ?? "Walk-in"; fd.mode = credit ? "Cash" : mode
        fd.note = items.joined(separator: "; ")
        let book = engine.attRecord(companyID) != nil ? companyID : "personal"
        engine.finSave(nil, book: book, date: .now, amount: total, direction: "in", status: credit ? "due" : "paid", category: "Sales", data: fd)

        // Khata: the sale, and the payment when it was paid now.
        if let c = customer {
            func child(_ kind: String, _ note: String, sub: String = "") {
                var p = BizPayload(BizRecord(id: "biz_" + UUID().uuidString))
                p.module = "khata"; p.kind = kind; p.parentID = c.id; p.subjectID = c.subjectID
                p.amount = total; p.date = .now; p.notes = note; p.subtitle = sub; p.at = .now
                engine.saveBiz(p, convID: c.convID)
            }
            child("gave", "Bill \(billNo): " + items.joined(separator: "; "))
            if !credit { child("got", "Bill \(billNo)", sub: mode) }
        }
        saved = text
        Haptics.big()
    }
}
