import SwiftUI
import UniformTypeIdentifiers

/// Finance → Import from Excel / CSV / Tally (18 Dec 2026).
/// Pick a file → preview → every possible double entry must be answered (Import or Skip) → one tap imports the rest.
struct FinImportView: View {
    let book: String
    let bookName: String
    let existing: [FinRecord]
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss

    enum Answer { case importIt, skip, ask }

    @State private var parsed = FinImport.Parsed()
    @State private var checks: [FinImport.Check] = []
    @State private var answers: [Answer] = []
    @State private var fileName = ""
    @State private var error: String?
    @State private var imported: Int?
    @State private var share: ShareItems?
    @State private var showAllNew = false

    private var rows: [FinImport.Row] { parsed.rows }
    private func idx(_ pick: (FinImport.Check) -> Bool) -> [Int] { checks.indices.filter { pick(checks[$0]) } }
    private var doubles: [Int] { idx { $0.needsAnswer } }
    private var already: [Int] { idx { (c: FinImport.Check) -> Bool in if case .already = c { return true }; return false } }
    private var fresh: [Int] { idx { $0 == .new } }
    private var undecided: Int { answers.filter { $0 == .ask }.count }
    private var toImport: [Int] { answers.indices.filter { answers[$0] == .importIt } }

    var body: some View {
        List {
            if let imported { done(imported) }
            else if rows.isEmpty { pick }
            else {
                summary
                if !doubles.isEmpty { doublesSection }
                if !already.isEmpty { alreadySection }
                newSection
                if !parsed.skipped.isEmpty {
                    Section {
                        Text(parsed.skipped.prefix(20).joined(separator: "\n")).font(.caption).foregroundStyle(.secondary)
                    } header: { Text("Not imported (\(parsed.skipped.count))") } footer: {
                        Text("Journal, Contra, Sales, Purchase and other vouchers are not money in or out of Cash/Bank, so importing them would count money twice.")
                    }
                }
            }
        }
        .lookScreen()
        .navigationTitle("Import to Finance")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button(imported == nil ? "Cancel" : "Done") { dismiss() } }
            if imported == nil && !rows.isEmpty {
                ToolbarItem(placement: .confirmationAction) {
                    Button(undecided > 0 ? "Decide \(undecided)" : "Import \(toImport.count)") { save() }
                        .disabled(undecided > 0 || toImport.isEmpty)
                }
            }
        }
        .shareSheet($share)
    }

    // MARK: Sections

    private var pick: some View {
        Group {
            Section {
                Button("Choose Excel or CSV file", systemImage: "doc.badge.plus") {
                    var types: [UTType] = [.commaSeparatedText, .tabSeparatedText, .plainText, .spreadsheet, .data]
                    if let x = UTType("org.openxmlformats.spreadsheetml.sheet") { types.insert(x, at: 0) }
                    Presenter.file(types: types) { url in load(url) }
                }
                Button("Get the sample sheet", systemImage: "tablecells") {
                    if let u = Exporter.file(FinImport.sampleCSV, name: "iTeam Finance import sheet.csv") { share = ShareItems(items: [u]) }
                }
            } header: { Text("Into: \(bookName)") } footer: {
                Text("Reads the Tally Day Book export (Display → Day Book → Export → Excel), the iTeam import sheet (Date, Type, Amount, Party, Category, Mode, Account, Reference, Narration) and bank statement CSVs. You see everything before anything is saved, and every possible double entry is asked about.")
            }
            if let error { Section { Text(error).foregroundStyle(.red) } }
        }
    }

    private var summary: some View {
        let ins = toImport.filter { rows[$0].isIn }.reduce(0) { $0 + rows[$1].amount }
        let outs = toImport.filter { !rows[$0].isIn }.reduce(0) { $0 + rows[$1].amount }
        return Section {
            HStack(spacing: 8) {
                AttTile(value: "\(fresh.count)", label: "New", icon: "plus.circle.fill", color: 0x34C759)
                AttTile(value: "\(doubles.count)", label: "Possible doubles", icon: "exclamationmark.triangle.fill", color: 0xFF9500)
                AttTile(value: "\(already.count)", label: "Already in", icon: "checkmark.circle.fill", color: 0x8E8E93)
            }
            .listRowBackground(Color.clear)
            LabeledContent("File", value: fileName)
            LabeledContent("Read as", value: parsed.format)
            LabeledContent("Into", value: bookName)
            LabeledContent("Money in", value: Fin.money(ins))
            LabeledContent("Money out", value: Fin.money(outs))
        } footer: {
            if undecided > 0 { Text("Answer the \(undecided) possible double \(undecided == 1 ? "entry" : "entries") below before importing.").foregroundStyle(.orange) }
        }
    }

    private var doublesSection: some View {
        Section {
            HStack {
                Button("Skip all") { for i in doubles { answers[i] = .skip } }.buttonStyle(.glass)
                Spacer()
                Button("Import all") { for i in doubles { answers[i] = .importIt } }.buttonStyle(.glass)
            }
            ForEach(doubles, id: \.self) { i in
                VStack(alignment: .leading, spacing: 6) {
                    rowLabel(rows[i])
                    Text(reason(checks[i])).font(.caption).foregroundStyle(.orange)
                    Picker("", selection: Binding(get: { answers[i] }, set: { answers[i] = $0; Haptics.tap() })) {
                        Text("Decide").tag(Answer.ask)
                        Text("Import").tag(Answer.importIt)
                        Text("Skip").tag(Answer.skip)
                    }
                    .pickerStyle(.segmented)
                }
            }
        } header: { Text("Possible double entries (\(doubles.count))") } footer: {
            Text("Same amount, same in/out and same party within 3 days, or the same entry twice in the file. Choose Skip if it's a double entry, Import if it's a separate payment.")
        }
    }

    private var alreadySection: some View {
        Section {
            ForEach(already, id: \.self) { i in
                Toggle(isOn: Binding(get: { answers[i] == .importIt }, set: { answers[i] = $0 ? .importIt : .skip })) { rowLabel(rows[i]) }
            }
        } header: { Text("Already in Finance — skipped (\(already.count))") } footer: {
            Text("The same Tally voucher (or reference) was imported before. Turn one on only if you really want it twice.")
        }
    }

    private var newSection: some View {
        let list = showAllNew ? fresh : Array(fresh.prefix(50))
        return Section {
            ForEach(list, id: \.self) { i in rowLabel(rows[i]) }
            if fresh.count > list.count { Button("Show all \(fresh.count)") { showAllNew = true } }
        } header: { Text("New entries (\(fresh.count))") }
    }

    private func done(_ n: Int) -> some View {
        Section {
            Label("Imported \(n) \(n == 1 ? "entry" : "entries") into \(bookName)", systemImage: "checkmark.seal.fill").foregroundStyle(.green)
            Text("Open any entry in Finance to change its category or add a bill photo.").font(.caption).foregroundStyle(.secondary)
        }
    }

    private func rowLabel(_ r: FinImport.Row) -> some View {
        HStack(alignment: .top) {
            VStack(alignment: .leading, spacing: 2) {
                Text(r.title).font(.subheadline.weight(.medium)).lineLimit(1)
                Text([r.date.formatted(date: .abbreviated, time: .omitted), r.mode, r.reference].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                if !r.note.isEmpty { Text(r.note).font(.caption2).foregroundStyle(.secondary).lineLimit(2) }
            }
            Spacer()
            Text((r.isIn ? "+" : "−") + Fin.money(r.amount)).font(.subheadline.bold()).foregroundStyle(r.isIn ? .green : .primary)
        }
    }

    private func reason(_ c: FinImport.Check) -> String {
        switch c {
        case .maybeBook(let s): return s
        case .maybeFile(let line): return "Same date, amount and party as row \(line) of this file"
        case .already(let s): return s
        case .new: return ""
        }
    }

    // MARK: Actions

    private func load(_ url: URL) {
        do {
            let p = FinImport.parse(sheets: try FinImportReader.sheets(url))
            guard !p.rows.isEmpty else {
                error = p.skipped.isEmpty ? "No entries found. The sheet needs a Date column and an amount (Amount, or Debit / Credit)."
                    : "Only Journal / Contra vouchers were found (\(p.skipped.count)); there is no money in or out to import."
                return
            }
            let ex = existing.filter { $0.kind == "entry" && !$0.deleted && $0.book == book }.map {
                FinImport.Existing(id: $0.id, date: $0.date, amount: $0.amount, isIn: $0.isIn, party: $0.d.party, title: $0.d.title, reference: $0.d.reference)
            }
            let c = FinImport.check(p.rows, against: ex)
            error = nil
            fileName = url.lastPathComponent
            checks = c
            answers = c.map { (x: FinImport.Check) -> Answer in
                switch x { case .new: return .importIt; case .already: return .skip; default: return .ask }
            }
            parsed = p
            Haptics.success()
        } catch {
            self.error = error.localizedDescription
            Haptics.warning()
        }
    }

    private func save() {
        let items: [FinItem] = toImport.map { i in
            let r = rows[i]
            var d = FinData()
            d.title = r.title; d.party = r.party; d.note = r.note; d.mode = r.mode
            d.reference = r.reference
            if d.mode == "Cheque" { d.chequeBank = r.account }
            return FinItem(id: "fin_" + UUID().uuidString, kind: "entry", book: book, date: r.date, amount: r.amount, direction: r.isIn ? "in" : "out",
                           status: "paid", category: r.category, deleted: false, at: .now, data: (try? JSONEncoder().encode(d)) ?? Data())
        }
        // Batches of up to 60 keep each encrypted message small; each batch writes one "imported" line in the company chat.
        let batches = max(1, (items.count + 59) / 60), size = (items.count + batches - 1) / batches
        stride(from: 0, to: items.count, by: max(size, 1)).forEach { s in engine.finSend(Array(items[s..<min(s + size, items.count)]), book: book) }
        imported = items.count
        Haptics.big()
    }
}
