import SwiftUI

// MARK: - Law: matter disposed of = the matter is closed (24 Dec 2026)
//
// There was no plain way to close a case: only "Order passed — case closed" on a hearing, or the stage picker in the
// edit form. Now the matter itself has "Matter disposed of": the date, how it ended and a note. A disposed matter
// leaves the next-date board and the cause list, keeps all its papers and money, and can be reopened (restored,
// remanded, appeal allowed).

enum LawDispose {
    static let results = ["Allowed", "Partly allowed", "Dismissed", "Decreed", "Withdrawn", "Settled / compromise", "Disposed with directions", "Transferred", "Abated", "Other"]
    static let onKey = "Disposed on", howKey = "Disposal", noteKey = "Disposal note"
    static let iso: DateFormatter = { let f = DateFormatter(); f.calendar = Calendar(identifier: .gregorian); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"; return f }()
    static func day(_ s: String) -> String { iso.date(from: s).map { $0.formatted(date: .abbreviated, time: .omitted) } ?? s }
}

struct LawDisposeSection: View {
    let matter: BizRecord
    let hearings: [BizRecord]
    /// The owner of the matter or its team.
    let canClose: Bool
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @State private var closing = false
    @State private var askReopen = false

    var body: some View {
        Section {
            if matter.status == "Disposed" {
                Label {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Matter disposed of — closed").font(.headline)
                        let on = matter.extra[LawDispose.onKey] ?? "", how = matter.extra[LawDispose.howKey] ?? ""
                        if !on.isEmpty || !how.isEmpty {
                            Text([how, on.isEmpty ? "" : LawDispose.day(on)].filter { !$0.isEmpty }.joined(separator: " · ")).font(.subheadline).foregroundStyle(.secondary)
                        }
                        if let n = matter.extra[LawDispose.noteKey], !n.isEmpty { Text(n).font(.subheadline) }
                    }
                } icon: { Image(systemName: "checkmark.seal.fill").foregroundStyle(look.success) }
                if canClose {
                    Button("Reopen the matter", systemImage: "arrow.uturn.backward") { askReopen = true }
                }
            } else if canClose {
                Button { closing = true } label: {
                    Label { VStack(alignment: .leading, spacing: 2) {
                        Text("Matter disposed of").font(.headline).foregroundStyle(Color.primary)
                        Text("Close the matter: date, how it ended and a note").font(.caption).foregroundStyle(.secondary)
                    } } icon: { Image(systemName: "checkmark.seal") }
                }
            }
        } footer: {
            if matter.status == "Disposed" { Text("A closed matter is off the next-date board and the cause list. Its hearings, papers and fees stay as they are.") }
        }
        .lookRows()
        .sheet(isPresented: $closing) { NavigationStack { LawDisposeSheet(matter: matter, hearings: hearings) } }
        .alert("Reopen this matter?", isPresented: $askReopen) {
            Button("Reopen") { reopen() }
            Button("Cancel", role: .cancel) {}
        } message: { Text("For a matter that is restored, remanded or taken up again. It goes back to Pending and asks for the next date.") }
    }

    private func reopen() {
        var p = BizPayload(matter)
        p.status = "Pending"; p.at = .now
        var x = matter.extra
        // The earlier disposal stays in the notes, so the history is not lost.
        let was = [x[LawDispose.howKey] ?? "", (x[LawDispose.onKey] ?? "").isEmpty ? "" : LawDispose.day(x[LawDispose.onKey] ?? "")].filter { !$0.isEmpty }.joined(separator: " · ")
        if !was.isEmpty { p.notes = (p.notes.isEmpty ? "" : p.notes + "\n") + "Earlier disposed of: \(was). Reopened \(Date.now.formatted(date: .abbreviated, time: .omitted))." }
        x[LawDispose.onKey] = nil; x[LawDispose.howKey] = nil; x[LawDispose.noteKey] = nil
        p.extra = x
        engine.saveBiz(p, convID: matter.convID); Haptics.success()
    }
}

struct LawDisposeSheet: View {
    let matter: BizRecord
    let hearings: [BizRecord]
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var on = Date.now
    @State private var how = LawDispose.results[0]
    @State private var note = ""

    var body: some View {
        Form {
            Section {
                DatePicker("Disposed on", selection: $on, in: ...Date.now, displayedComponents: .date)
                Picker("How it ended", selection: $how) { ForEach(LawDispose.results, id: \.self) { Text($0).tag($0) } }
                TextField("Note — the order in short (optional)", text: $note, axis: .vertical).lineLimit(2...6)
            } footer: {
                Text("The matter is closed for everyone on the case. Upcoming dates of this matter are marked as not needed. You can reopen it later.")
            }
        }
        .lookScreen()
        .navigationTitle("Matter disposed of").navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) { Button("Close matter") { save(); dismiss() } }
        }
    }

    private func save() {
        var p = BizPayload(matter)
        p.status = "Disposed"; p.at = .now
        var x = matter.extra
        x[LawDispose.onKey] = LawDispose.iso.string(from: on); x[LawDispose.howKey] = how
        let n = note.trimmingCharacters(in: .whitespacesAndNewlines)
        x[LawDispose.noteKey] = n.isEmpty ? nil : n
        p.extra = x
        engine.saveBiz(p, convID: matter.convID)
        // Dates still ahead are not needed any more: they leave the cause list and the reminders.
        let today = Calendar.current.startOfDay(for: .now)
        for h in hearings where h.status == "Upcoming" && !h.deleted && (h.date ?? .distantPast) >= today {
            var q = BizPayload(h); q.status = "Done"; q.at = .now
            q.notes = (q.notes.isEmpty ? "" : q.notes + "\n") + "Not needed — matter disposed of."
            engine.saveBiz(q, convID: h.convID)
        }
        Haptics.big()
    }
}
