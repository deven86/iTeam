import SwiftUI
import Charts

/// Loan & EMI calculator — one tool opened from Business Tasks Pro and Finance Pro.
/// EMI = P·r·(1+r)^n / ((1+r)^n − 1), r = yearly rate / 12 / 100.
struct EMIMath {
    let principal: Double, yearlyRate: Double, months: Int
    var monthlyRate: Double { yearlyRate / 12 / 100 }
    var emi: Double {
        guard principal > 0, months > 0 else { return 0 }
        let r = monthlyRate
        if r == 0 { return principal / Double(months) }
        let f = pow(1 + r, Double(months))
        return principal * r * f / (f - 1)
    }
    var totalPayment: Double { emi * Double(months) }
    var totalInterest: Double { max(0, totalPayment - principal) }
    struct Row: Identifiable { let id: Int; let date: Date; let emi: Double; let principal: Double; let interest: Double; let balance: Double }
    func schedule(from start: Date) -> [Row] {
        var bal = principal; var out: [Row] = []
        let e = emi; let r = monthlyRate
        for i in 0..<max(0, min(months, 600)) {
            let interest = bal * r
            let p = min(bal, e - interest)
            bal = max(0, bal - p)
            let d = Calendar.current.date(byAdding: .month, value: i, to: start) ?? start
            out.append(Row(id: i + 1, date: d, emi: e, principal: p, interest: interest, balance: bal))
        }
        return out
    }
}

struct EMICalculatorView: View {
    /// Finance book to add the EMIs to ("personal" or a company); nil hides "Add to Finance".
    var book: String? = nil
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @State private var amount = 1_000_000.0
    @State private var rate = 9.5
    @State private var tenure = 5
    @State private var inYears = true
    @State private var start = Date.now
    @State private var title = "Loan EMI"
    @State private var showAll = false
    @State private var added = false

    private var months: Int { inYears ? tenure * 12 : tenure }
    private var calc: EMIMath { EMIMath(principal: amount, yearlyRate: rate, months: months) }
    private func money(_ v: Double) -> String { Fin.money(v) }

    var body: some View {
        let c = calc
        let rows = c.schedule(from: start)
        Form {
            Section("Loan") {
                TextField("Loan name", text: $title)
                LabeledContent("Amount") { TextField("Amount", value: $amount, format: .number).keyboardType(.decimalPad).multilineTextAlignment(.trailing) }
                LabeledContent("Interest % a year") { TextField("Rate", value: $rate, format: .number).keyboardType(.decimalPad).multilineTextAlignment(.trailing) }
                Stepper(inYears ? "Tenure: \(tenure) years" : "Tenure: \(tenure) months", value: $tenure, in: 1...(inYears ? 30 : 360))
                Picker("Tenure in", selection: $inYears) { Text("Years").tag(true); Text("Months").tag(false) }.pickerStyle(.segmented)
                DatePicker("First EMI", selection: $start, displayedComponents: .date)
            }
            Section {
                VStack(spacing: 6) {
                    Text("Monthly EMI").font(.caption).foregroundStyle(.secondary)
                    Text(money(c.emi)).font(.system(size: 34, weight: .heavy, design: .rounded))
                    HStack {
                        stat("Total interest", money(c.totalInterest))
                        stat("Total payment", money(c.totalPayment))
                        stat("EMIs", "\(months)")
                    }
                }
                .frame(maxWidth: .infinity)
                Chart {
                    SectorMark(angle: .value("Amount", amount), innerRadius: .ratio(0.6)).foregroundStyle(Color(hex: 0x1D9E75)).annotation(position: .overlay) { Text("Principal").font(.caption2.bold()).foregroundStyle(.white) }
                    SectorMark(angle: .value("Amount", c.totalInterest), innerRadius: .ratio(0.6)).foregroundStyle(Color(hex: 0xEF9F27)).annotation(position: .overlay) { Text("Interest").font(.caption2.bold()).foregroundStyle(.white) }
                }
                .frame(height: 180)
            }
            if let book {
                Section {
                    Button(added ? "Added \(months) EMIs to Finance ✓" : "Add the EMIs to Finance (to pay, monthly)", systemImage: "calendar.badge.plus") {
                        for r in rows {
                            var d = FinData(); d.title = "\(title) · EMI \(r.id)/\(months)"; d.note = "Principal \(money(r.principal)) · Interest \(money(r.interest)) · Balance \(money(r.balance))"
                            engine.finSave(nil, book: book, date: r.date, amount: (r.emi * 100).rounded() / 100, direction: "out", status: "due", category: "EMI", data: d)
                        }
                        added = true; Haptics.success()
                    }
                    .disabled(added || c.emi <= 0)
                } footer: { Text("Each EMI shows in Finance as “To pay” on its date, with a reminder, and counts in your totals once marked paid.") }
            }
            Section("Schedule") {
                ForEach(showAll ? rows : Array(rows.prefix(12))) { r in
                    HStack {
                        VStack(alignment: .leading) {
                            Text("EMI \(r.id) · \(r.date.formatted(.dateTime.month(.abbreviated).year()))").font(.subheadline.weight(.semibold))
                            Text("Principal \(money(r.principal)) · Interest \(money(r.interest))").font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text(money(r.balance)).font(.caption.monospacedDigit())
                    }
                }
                if rows.count > 12 { Button(showAll ? "Show less" : "Show all \(rows.count)") { showAll.toggle() } }
            }
        }
        .lookScreen()
        .navigationTitle("Loan & EMI")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                ShareMenu(title: "\(title) — EMI schedule", text: { text(c, rows) }, html: { html(c, rows) }, module: "Loan & EMI", icon: "indianrupeesign.circle.fill",
                          colors: [0x0BA360, 0x3CBA92], charts: { [PDFCharts.pie("Principal vs interest", [("Principal", amount), ("Interest", c.totalInterest)], colors: [0x1D9E75, 0xEF9F27])] })
            }
        }
    }

    private func stat(_ label: String, _ value: String) -> some View {
        VStack(spacing: 2) { Text(value).font(.subheadline.bold()).minimumScaleFactor(0.6).lineLimit(1); Text(label).font(.caption2).foregroundStyle(.secondary) }
            .frame(maxWidth: .infinity)
    }
    private func text(_ c: EMIMath, _ rows: [EMIMath.Row]) -> String {
        "\(title)\nLoan \(money(amount)) at \(rate)% for \(months) months\nEMI \(money(c.emi)) · Total interest \(money(c.totalInterest)) · Total \(money(c.totalPayment))"
    }
    private func html(_ c: EMIMath, _ rows: [EMIMath.Row]) -> String {
        var h = "<p><b>Loan</b> \(money(amount)) · <b>Rate</b> \(rate)% a year · <b>Tenure</b> \(months) months · <b>First EMI</b> \(start.formatted(date: .abbreviated, time: .omitted))</p>"
        h += "<p><b>EMI</b> \(money(c.emi)) · <b>Total interest</b> \(money(c.totalInterest)) · <b>Total payment</b> \(money(c.totalPayment))</p>"
        h += "<table><tr><th>#</th><th>Month</th><th>EMI</th><th>Principal</th><th>Interest</th><th>Balance</th></tr>"
        for r in rows { h += "<tr><td>\(r.id)</td><td>\(r.date.formatted(.dateTime.month(.abbreviated).year()))</td><td>\(money(r.emi))</td><td>\(money(r.principal))</td><td>\(money(r.interest))</td><td>\(money(r.balance))</td></tr>" }
        return h + "</table>"
    }
}
