import SwiftUI

/// Receipts (money received) and payment vouchers (money paid): numbered, with the company's logo, amount in words and
/// signature lines. Made from any Finance entry or filled in by hand. PDF → send in an iTeam chat, share, copy.
struct Voucher: Identifiable {
    var id: String { kind.rawValue + number + book }
    enum Kind: String, CaseIterable { case receipt, payment
        var title: String { self == .receipt ? "RECEIPT" : "PAYMENT VOUCHER" }
        var prefix: String { self == .receipt ? "R" : "PV" }
    }
    var kind: Kind = .receipt
    var number = ""
    var date = Date.now
    var party = ""
    var amount: Double = 0
    var mode = "Cash"
    var reference = ""
    var purpose = ""
    var book = "personal"
    var preparedBy = ""
    /// The Finance entry it was made from ("" = filled in by hand): its QR opens that entry, for members of the book only.
    var entryID = ""

    /// R-2026-0007: one running number per book (company or personal) and kind, on this phone.
    static func nextNumber(_ kind: Kind, book: String) -> String {
        let key = "voucher.\(kind.rawValue).\(book).\(Calendar.current.component(.year, from: .now))"
        let n = UserDefaults.standard.integer(forKey: key) + 1
        return "\(kind.prefix)-\(Calendar.current.component(.year, from: .now))-" + String(format: "%04d", n)
    }
    static func use(_ v: Voucher) {
        let key = "voucher.\(v.kind.rawValue).\(v.book).\(Calendar.current.component(.year, from: .now))"
        let parts = v.number.split(separator: "-")
        if let last = parts.last, let n = Int(last), n > UserDefaults.standard.integer(forKey: key) { UserDefaults.standard.set(n, forKey: key) }
    }
}

enum AmountWords {
    private static let ones = ["", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "Eleven", "Twelve",
                               "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen"]
    private static let tens = ["", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"]
    private static func two(_ n: Int) -> String { n < 20 ? ones[n] : tens[n / 10] + (n % 10 > 0 ? " " + ones[n % 10] : "") }
    private static func three(_ n: Int) -> String {
        let h = n / 100, r = n % 100
        return [h > 0 ? ones[h] + " Hundred" : "", r > 0 ? two(r) : ""].filter { !$0.isEmpty }.joined(separator: " ")
    }
    /// Indian style: "Rupees One Lakh Twenty-five Thousand and Fifty Paise Only".
    static func rupees(_ v: Double) -> String {
        guard v.isFinite, v >= 0, v < 1e13 else { return "" }
        var n = Int(v.rounded(.down)); let paise = Int(((v - Double(n)) * 100).rounded())
        if n == 0 && paise == 0 { return "Rupees Zero Only" }
        var parts: [String] = []
        let crore = n / 10_000_000; n %= 10_000_000
        let lakh = n / 100_000; n %= 100_000
        let thousand = n / 1000; n %= 1000
        if crore > 0 { parts.append((crore < 1000 ? three(crore) : rupeesBare(crore)) + " Crore") }
        if lakh > 0 { parts.append(two(lakh) + " Lakh") }
        if thousand > 0 { parts.append(two(thousand) + " Thousand") }
        if n > 0 { parts.append(three(n)) }
        var s = "Rupees " + (parts.isEmpty ? "Zero" : parts.joined(separator: " "))
        if paise > 0 { s += " and " + two(paise) + " Paise" }
        return s + " Only"
    }
    private static func rupeesBare(_ n: Int) -> String { rupees(Double(n)).replacingOccurrences(of: "Rupees ", with: "").replacingOccurrences(of: " Only", with: "") }
}

enum VoucherPDF {
    @MainActor static func html(_ v: Voucher, companyName: String) -> String {
        let e = PDFMaker.esc
        let from = v.kind == .receipt ? "Received with thanks from" : "Paid to"
        let sign1 = v.kind == .receipt ? "Payer’s signature" : "Receiver’s signature"
        return """
        <div style='border:2px solid #222;border-radius:10px;padding:18px'>
        <table style='width:100%;border:none'><tr>
          <td style='border:none'><div style='font-size:22px;font-weight:800;letter-spacing:2px'>\(v.kind.title)</div>
            <div class='muted'>\(e(companyName))</div></td>
          <td style='border:none;text-align:right'><div><b>No.</b> \(e(v.number))</div><div><b>Date</b> \(v.date.formatted(date: .long, time: .omitted))</div></td>
        </tr></table>
        <hr>
        <p style='font-size:15px;line-height:2'>\(from) <b>\(e(v.party.isEmpty ? "—" : v.party))</b><br>
        the sum of <b>\(e(AmountWords.rupees(v.amount)))</b><br>
        by <b>\(e(v.mode))</b>\(v.reference.isEmpty ? "" : " (ref. " + e(v.reference) + ")")\(v.purpose.isEmpty ? "" : "<br>towards <b>" + e(v.purpose) + "</b>")</p>
        <div style='display:inline-block;border:2px solid #222;border-radius:8px;padding:8px 16px;font-size:20px;font-weight:800'>\(e(Fin.money(v.amount)))</div>
        <table style='width:100%;border:none;margin-top:60px'><tr>
          <td style='border:none;width:50%'>______________________<br>\(sign1)</td>
          <td style='border:none;text-align:right'>______________________<br>Authorised signatory\(companyName.isEmpty ? "" : "<br>for " + e(companyName))</td>
        </tr></table>
        \(v.preparedBy.isEmpty ? "" : "<p class='muted' style='margin-top:18px'>Prepared by " + e(v.preparedBy) + "</p>")
        </div>
        """
    }

    @MainActor static func make(_ v: Voucher, engine: SyncEngine) -> URL? {
        let company = v.book == "personal" ? "" : (engine.attRecord(v.book)?.company.name ?? "")
        // The PDF carries the logo of the company this money belongs to (not whichever company is selected).
        let keep = UserDefaults.standard.string(forKey: "activeCompanyID")
        if v.book != "personal" { UserDefaults.standard.set(v.book, forKey: "activeCompanyID") }
        defer { UserDefaults.standard.set(keep, forKey: "activeCompanyID") }
        return PDFMaker.make(title: "\(v.kind == .receipt ? "Receipt" : "Payment voucher") \(v.number)", bodyHTML: html(v, companyName: company),
                             fileName: "\(v.kind == .receipt ? "Receipt" : "Voucher") \(v.number)", module: "Finance",
                             icon: Currency.icon(".circle.fill"), colors: [0x0BA360, 0x3CBA92],
                             qr: v.entryID.isEmpty ? FinLink(book: v.book, owner: engine.me, period: .month(v.date), what: v.kind == .receipt ? .income : .expenses).url
                                 : "iteam://item/fin/\(v.book)/\(v.entryID)")
    }
}

/// Fill in (or check) a receipt / voucher and make its PDF.
struct VoucherEditor: View {
    @State var v: Voucher
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var amountText = ""
    @State private var share: ShareItems?

    var body: some View {
        Form {
            Picker("Type", selection: $v.kind) {
                Text("Receipt (money received)").tag(Voucher.Kind.receipt)
                Text("Payment voucher (money paid)").tag(Voucher.Kind.payment)
            }
            .onChange(of: v.kind) { _, k in v.number = Voucher.nextNumber(k, book: v.book) }
            Section {
                TextField("Number", text: $v.number)
                DatePicker("Date", selection: $v.date, displayedComponents: .date)
                TextField(v.kind == .receipt ? "Received from" : "Paid to", text: $v.party)
                TextField(Currency.label("Amount"), text: $amountText).keyboardType(.decimalPad)
                    .onChange(of: amountText) { _, t in v.amount = Double(t.replacingOccurrences(of: ",", with: "")) ?? 0 }
                if v.amount > 0 { Text(AmountWords.rupees(v.amount)).font(.footnote).foregroundStyle(.secondary) }
                Picker("Mode", selection: $v.mode) { ForEach(Fin.modes, id: \.self) { Text($0).tag($0) } }
                TextField("Cheque / UPI / transaction no.", text: $v.reference)
                TextField("Towards (purpose)", text: $v.purpose, axis: .vertical)
                TextField("Prepared by", text: $v.preparedBy)
            }
            Section {
                Button {
                    Voucher.use(v)
                    if let u = VoucherPDF.make(v, engine: engine) { share = ShareItems(items: [u]); Haptics.success() }
                } label: { Label("Make PDF and share", systemImage: "doc.richtext") }
                .disabled(v.amount <= 0 || v.party.trimmingCharacters(in: .whitespaces).isEmpty)
            } footer: {
                Text("The PDF has your company’s logo, the amount in words and signature lines. Send it in an iTeam chat, share it (WhatsApp, Mail…) or print it.")
            }
        }
        .navigationTitle(v.kind == .receipt ? "Receipt" : "Payment voucher").navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        .onAppear { if amountText.isEmpty && v.amount > 0 { amountText = v.amount.rounded() == v.amount ? v.amount.wholeText : String(v.amount) } }
        .shareSheet($share)
    }

    /// From a Finance entry: money in → receipt, money out → payment voucher.
    @MainActor static func from(_ r: FinRecord, engine: SyncEngine) -> Voucher {
        let kind: Voucher.Kind = r.isIn ? .receipt : .payment
        let d = r.d
        return Voucher(kind: kind, number: Voucher.nextNumber(kind, book: r.book), date: r.date, party: d.party, amount: r.amount,
                       mode: d.mode.isEmpty ? "Cash" : d.mode, reference: [d.chequeNo, d.reference].filter { !$0.isEmpty }.joined(separator: " "),
                       purpose: d.title.isEmpty ? r.category : d.title, book: r.book, preparedBy: engine.myName, entryID: r.id)
    }
}
