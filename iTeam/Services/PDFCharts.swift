import Foundation

/// The right chart for each module's PDF: pie = shares, bar = volume per item, line = trend over time.
@MainActor
enum PDFCharts {
    private static func monthKey(_ d: Date) -> String { d.formatted(.dateTime.month(.abbreviated)) }

    /// Last n months as (label, count) for any list of dates.
    static func perMonth(_ dates: [Date], months n: Int = 6, title: String) -> PDFChart {
        let cal = Calendar.current
        let starts = (0..<n).reversed().compactMap { cal.date(byAdding: .month, value: -$0, to: cal.dateInterval(of: .month, for: .now)?.start ?? .now) }
        let values = starts.map { s in Double(dates.filter { cal.isDate($0, equalTo: s, toGranularity: .month) }.count) }
        return PDFChart(kind: .bar, title: title, labels: starts.map(monthKey), values: values)
    }

    static func pie(_ title: String, _ counts: [(String, Double)], colors: [UInt32]? = nil) -> PDFChart {
        let kept = counts.filter { $0.1 > 0 }
        return PDFChart(kind: .pie, title: title, labels: kept.map(\.0), values: kept.map(\.1), colors: colors)
    }

    // MARK: Chats
    static func chat(_ messages: [Message], engine: SyncEngine) -> [PDFChart] {
        let real = messages.filter { !$0.isSystem && !$0.deleted }
        let byPerson = Dictionary(grouping: real, by: \.senderID).map { (engine.name(of: $0.key), Double($0.value.count)) }.sorted { $0.1 > $1.1 }
        let cal = Calendar.current
        let days = (0..<14).reversed().compactMap { cal.date(byAdding: .day, value: -$0, to: cal.startOfDay(for: .now)) }
        let perDay = days.map { d in Double(real.filter { cal.isDate($0.createdAt, inSameDayAs: d) }.count) }
        return [pie("Messages by person", Array(byPerson.prefix(8))),
                PDFChart(kind: .line, title: "Messages per day (last 14 days)", labels: days.map { $0.formatted(.dateTime.day()) }, values: perDay)]
    }

    // MARK: Events
    static func events(_ evs: [InviteEvent]) -> [PDFChart] {
        let answers = evs.flatMap { $0.rsvps.values }
        let going = evs.prefix(12).map { ev in Double(ev.rsvps.values.filter { $0 == "going" }.count) }
        return [pie("All answers", [("Going", Double(answers.filter { $0 == "going" }.count)), ("Maybe", Double(answers.filter { $0 == "maybe" }.count)),
                                    ("Can't", Double(answers.filter { $0 == "no" }.count))], colors: [0x34C759, 0xFF9500, 0xFF3B30]),
                PDFChart(kind: .bar, title: "Going per event", labels: evs.prefix(12).map(\.title), values: Array(going))]
    }

    // MARK: Meetings
    static func meetings(_ ms: [Meeting]) -> [PDFChart] {
        [pie("Meetings by status", [("Scheduled", Double(ms.filter { $0.status == "scheduled" }.count)), ("Done", Double(ms.filter { $0.status == "done" }.count)),
                                    ("Cancelled", Double(ms.filter { $0.status == "cancelled" }.count))], colors: [0x5B8DEF, 0x34C759, 0xFF3B30]),
         perMonth(ms.map(\.start), title: "Meetings per month")]
    }
    static func minutes(_ m: Meeting) -> [PDFChart] {
        var out = [pie("Attendance", [("Attended", Double(m.attended.count)), ("Expected, absent", Double(m.expected.filter { !m.attended.contains($0) }.count))],
                       colors: [0x34C759, 0xFF3B30])]
        if let poll = m.polls.first {
            let v = m.votes[poll.id] ?? [:]
            out.append(PDFChart(kind: .bar, title: "Vote: \(poll.question)", labels: poll.options,
                                values: poll.options.indices.map { i in Double(v.values.filter { $0 == i }.count) }))
        }
        return out
    }

    // MARK: Doctor
    static func prescriptions(_ rx: [Prescription]) -> [PDFChart] {
        [pie("Prescriptions by answer", [("Waiting", Double(rx.filter { $0.status == "waiting" }.count)), ("Accepted", Double(rx.filter { $0.status == "accepted" }.count)),
                                         ("Declined", Double(rx.filter { $0.status == "declined" }.count))], colors: [0xFF9500, 0x34C759, 0xFF3B30]),
         perMonth(rx.map(\.createdAt), title: "Prescriptions per month")]
    }
    static func prescription(_ rx: Prescription) -> [PDFChart] {
        [PDFChart(kind: .bar, title: "Doses per day", labels: rx.items.map(\.name), values: rx.items.map { Double($0.times.count) })]
    }

    // MARK: Business modules (Khata, Tuition, Rent, Legal, Clinic, Bills, Kids, Travel)
    static func biz(_ spec: BizSpec, records: [BizRecord]) -> [PDFChart] {
        if spec.module == "legal" { return legal(spec, records: records) }
        let tops = records.filter { $0.parentID.isEmpty }
        let bal = tops.map { r in (r.title, spec.parent == nil ? BizMath.contribution(r, spec) : BizMath.balance(of: r.id, in: records, spec: spec)) }
            .filter { $0.1 != 0 }.sorted { abs($0.1) > abs($1.1) }
        let entries = records.filter { !$0.parentID.isEmpty || spec.parent == nil }
        let byKind = Dictionary(grouping: entries, by: \.kind).map { (spec.kind($0.key)?.label ?? $0.key, Double($0.value.count)) }
        var out: [PDFChart] = []
        if !bal.isEmpty { out.append(PDFChart(kind: .bar, title: "\(spec.balanceLabel) by \(spec.parent?.label.lowercased() ?? "item")", labels: bal.prefix(12).map(\.0), values: bal.prefix(12).map { abs($0.1) }, unit: "")) }
        out.append(pie("Entries by type", byKind.sorted { $0.1 > $1.1 }))
        out.append(perMonth(entries.map { $0.date ?? $0.due ?? $0.createdAt }, title: "Entries per month"))
        return out
    }
    /// Legal: stages, hearings over time, outcomes, courts, fees — the detailed picture of a practice.
    static func legal(_ spec: BizSpec, records: [BizRecord]) -> [PDFChart] {
        let cal = Calendar.current
        let matters = records.filter { $0.parentID.isEmpty && $0.kind == "case" }
        let hearings = records.filter { $0.kind == "hearing" }
        let fees = records.filter { $0.kind == "fee" }
        var out: [PDFChart] = []
        let stages = spec.parent?.statuses ?? []
        out.append(pie("Matters by stage", stages.map { st in (st, Double(matters.filter { $0.status == st }.count)) } +
                       [("No stage", Double(matters.filter { $0.status.isEmpty }.count))],
                       colors: [0x5B8DEF, 0xFF9500, 0xAF52DE, 0x5AC8FA, 0x34C759, 0x8E8E93]))
        // Hearings: last 6 months and next 3 months.
        let start = cal.dateInterval(of: .month, for: .now)?.start ?? .now
        let months = (-5...3).compactMap { cal.date(byAdding: .month, value: $0, to: start) }
        out.append(PDFChart(kind: .bar, title: "Hearings per month (6 back, 3 ahead)", labels: months.map(monthKey),
                            values: months.map { m in Double(hearings.filter { $0.date.map { cal.isDate($0, equalTo: m, toGranularity: .month) } ?? false }.count) }))
        let passed = hearings.filter { ($0.status == "Upcoming" || $0.status.isEmpty) && ($0.date ?? .distantFuture) < .now }.count
        out.append(pie("Hearing outcomes", [("Upcoming", Double(hearings.filter { ($0.status == "Upcoming" || $0.status.isEmpty) && ($0.date ?? .distantFuture) >= .now }.count)),
                                            ("Done", Double(hearings.filter { $0.status == "Done" }.count)),
                                            ("Adjourned", Double(hearings.filter { $0.status == "Adjourned" }.count)),
                                            ("Time passed, not updated", Double(passed))],
                       colors: [0x5B8DEF, 0x34C759, 0xFF9500, 0xFF3B30]))
        // Courts: the part before the first comma / "No." in "Court & case no."
        func court(_ s: String) -> String {
            let c = s.components(separatedBy: CharacterSet(charactersIn: ",·-")).first?.trimmingCharacters(in: .whitespaces) ?? ""
            return c.isEmpty ? "Not given" : String(c.prefix(28))
        }
        let byCourt = Dictionary(grouping: matters, by: { m -> String in
            let c = m.extra["Court / bench"] ?? ""
            return c.isEmpty ? court(m.subtitle) : String(c.prefix(28))
        }).map { ($0.key, Double($0.value.count)) }.sorted { $0.1 > $1.1 }
        if !byCourt.isEmpty { out.append(PDFChart(kind: .bar, title: "Matters by court", labels: byCourt.prefix(10).map(\.0), values: byCourt.prefix(10).map(\.1))) }
        // Hearings per matter (busiest first).
        let perMatter = matters.map { m in (m.title, Double(hearings.filter { $0.parentID == m.id }.count)) }.filter { $0.1 > 0 }.sorted { $0.1 > $1.1 }
        if !perMatter.isEmpty { out.append(PDFChart(kind: .bar, title: "Hearings per matter", labels: perMatter.prefix(10).map(\.0), values: perMatter.prefix(10).map(\.1))) }
        if !fees.isEmpty {
            out.append(pie("Fees: received vs due (\(Currency.symbol.trimmingCharacters(in: .whitespaces)))", [("Received", fees.filter { $0.status == "Paid" }.reduce(0) { $0 + $1.amount }),
                                                     ("Due", fees.filter { $0.status != "Paid" }.reduce(0) { $0 + $1.amount })], colors: [0x34C759, 0xFF9500]))
            let dueBy = matters.map { m in (m.title, fees.filter { $0.parentID == m.id && $0.status != "Paid" }.reduce(0) { $0 + $1.amount }) }.filter { $0.1 > 0 }.sorted { $0.1 > $1.1 }
            if !dueBy.isEmpty { out.append(PDFChart(kind: .bar, title: "Fees due by matter (\(Currency.symbol.trimmingCharacters(in: .whitespaces)))", labels: dueBy.prefix(10).map(\.0), values: dueBy.prefix(10).map(\.1))) }
            let mon = (-5...0).compactMap { cal.date(byAdding: .month, value: $0, to: start) }
            out.append(PDFChart(kind: .line, title: "Fees received per month (\(Currency.symbol.trimmingCharacters(in: .whitespaces)))", labels: mon.map(monthKey),
                                values: mon.map { m in fees.filter { $0.status == "Paid" && cal.isDate($0.updatedAt, equalTo: m, toGranularity: .month) }.reduce(0) { $0 + $1.amount } }))
        }
        // Case expenses, separate from fees: what kind, and how much is still to recover.
        let expenses = records.filter { $0.kind == "expense" && !$0.deleted }
        if !expenses.isEmpty {
            let byType = Dictionary(grouping: expenses, by: { $0.subtitle.isEmpty ? "Other" : $0.subtitle }).map { ($0.key, $0.value.reduce(0) { $0 + $1.amount }) }
            out.append(pie("Case expenses by type (\(Currency.symbol.trimmingCharacters(in: .whitespaces)))", byType.sorted { $0.1 > $1.1 }))
            out.append(pie("Expenses: recovered vs to recover (\(Currency.symbol.trimmingCharacters(in: .whitespaces)))", [("Recovered", expenses.filter { $0.status == "Recovered" }.reduce(0) { $0 + $1.amount }),
                                                                    ("To recover", expenses.filter { $0.status == "To recover" }.reduce(0) { $0 + $1.amount }),
                                                                    ("Not recoverable", expenses.filter { $0.status == "Not recoverable" }.reduce(0) { $0 + $1.amount })],
                           colors: [0x34C759, 0xFF9500, 0x8E8E93]))
        }
        if LawPro.on {
            // Law Pro: who carries the load, what kind of work it is, and whether deadlines are being met.
            func by(_ key: String, _ title: String) {
                let g = Dictionary(grouping: matters.filter { !($0.extra[key] ?? "").isEmpty }, by: { String(($0.extra[key] ?? "").prefix(24)) })
                    .map { ($0.key, Double($0.value.count)) }.sorted { $0.1 > $1.1 }
                if !g.isEmpty { out.append(PDFChart(kind: .bar, title: title, labels: g.prefix(10).map(\.0), values: g.prefix(10).map(\.1))) }
            }
            by("Advocate in charge", "Matters by advocate in charge")
            by("Case type", "Matters by case type")
            by("We appear for", "Matters by the side we appear for")
            let deadlines = records.filter { $0.kind == "deadline" }
            if !deadlines.isEmpty {
                let open = deadlines.filter { $0.status != "Done" }
                out.append(pie("Deadlines & limitation", [("Done", Double(deadlines.count - open.count)),
                                                          ("Open, in time", Double(open.filter { ($0.due ?? .distantFuture) >= .now }.count)),
                                                          ("Overdue", Double(open.filter { ($0.due ?? .distantFuture) < .now }.count))],
                               colors: [0x34C759, 0x5B8DEF, 0xFF3B30]))
            }
            let orders = records.filter { $0.kind == "order" }
            if !orders.isEmpty {
                out.append(pie("Orders by type", ["Interim", "Stay", "Final", "Other"].map { t in (t, Double(orders.filter { $0.status == t }.count)) },
                               colors: [0x5B8DEF, 0xFF9500, 0x34C759, 0x8E8E93]))
            }
            let disposed = matters.filter { $0.status == "Disposed" }
            if !disposed.isEmpty { out.append(perMonth(disposed.map(\.updatedAt), title: "Matters disposed per month")) }
        }
        out.append(perMonth(matters.map(\.createdAt), title: "New matters per month"))
        return out
    }

    static func bizStatement(_ spec: BizSpec, children: [BizRecord]) -> [PDFChart] {
        let sorted = children.sorted { ($0.date ?? $0.due ?? $0.createdAt) < ($1.date ?? $1.due ?? $1.createdAt) }
        var running = 0.0
        let points = sorted.map { c -> Double in running += BizMath.contribution(c, spec); return running }
        let byKind = Dictionary(grouping: sorted, by: \.kind).map { (spec.kind($0.key)?.label ?? $0.key, $0.value.reduce(0) { $0 + abs($1.amount) }) }
        var out: [PDFChart] = []
        if points.count > 1 { out.append(PDFChart(kind: .line, title: "\(spec.balanceLabel) over time", labels: sorted.map { ($0.date ?? $0.due ?? $0.createdAt).formatted(.dateTime.day().month(.abbreviated)) }, values: points)) }
        if byKind.contains(where: { $0.1 > 0 }) { out.append(pie("Amount by type", byKind)) }
        return out
    }

    // MARK: Attendance
    static func attendance(_ data: AttData, month: Date, engine: SyncEngine) -> [PDFChart] {
        var total = Att.Summary()
        for m in data.active { for (k, v) in data.summary(m, month: month).counts { total.counts[k, default: 0] += v } }
        let order = ["present", "grace", "late", "halfday", "absent", "leave", "unpaid", "holiday", "off"]
        let days = Att.monthDays(month).filter { $0 <= .now }
        let perDay = days.map { d in Double(data.active.filter { ["present", "grace", "late", "halfday"].contains(data.status($0, d)) }.count) }
        let pay = data.active.prefix(20).map { (data.name($0, engine), data.summary($0, month: month).payable) }
        return [pie("Days by status (everyone)", order.map { (Att.label($0), Double(total.n($0))) }, colors: order.map(Att.color)),
                PDFChart(kind: .line, title: "People present per day", labels: days.map { $0.formatted(.dateTime.day()) }, values: perDay, colors: [0x11998E]),
                PDFChart(kind: .bar, title: "Payable days per person", labels: pay.map(\.0), values: pay.map(\.1))]
    }
    static func attendanceMember(_ data: AttData, _ m: AttRecord, month: Date) -> [PDFChart] {
        let s = data.summary(m, month: month)
        let order = ["present", "grace", "late", "halfday", "absent", "leave", "unpaid", "holiday", "off"]
        let days = Att.monthDays(month).filter { $0 <= .now }
        let hours = days.map { d -> Double in
            guard let e = data.entry(m, d)?.entry, let i = e.inAt, let o = e.outAt else { return 0 }
            return o.timeIntervalSince(i) / 3600
        }
        return [pie("Days by status", order.map { (Att.label($0), Double(s.n($0))) }, colors: order.map(Att.color)),
                PDFChart(kind: .line, title: "Hours worked per day", labels: days.map { $0.formatted(.dateTime.day()) }, values: hours, colors: [0x11998E], unit: " h")]
    }

    // MARK: Care, Gym, Tasks, Mind
    static func care(meds: [Medicine], events: [HealthEvent]) -> [PDFChart] {
        let active = meds.filter { $0.active && !$0.deleted }
        let byKind = Dictionary(grouping: events.filter { !$0.deleted }, by: \.kind).map { ($0.key.capitalized, Double($0.value.count)) }
        return [PDFChart(kind: .bar, title: "Doses per day by medicine", labels: active.map(\.name), values: active.map { Double($0.schedule(on: .now).count) }),
                pie("Health events by kind", byKind)]
    }
    static func gym(payments: [GymPayment], sessions: [GymSession]) -> [PDFChart] {
        let cal = Calendar.current
        let starts = (0..<6).reversed().compactMap { cal.date(byAdding: .month, value: -$0, to: cal.dateInterval(of: .month, for: .now)?.start ?? .now) }
        let spend = starts.map { s in payments.filter { cal.isDate($0.date, equalTo: s, toGranularity: .month) }.reduce(0) { $0 + $1.amount } }
        let byKind = Dictionary(grouping: payments, by: \.kind).map { ($0.key.capitalized, $0.value.reduce(0) { $0 + $1.amount }) }
        return [PDFChart(kind: .bar, title: "Spend per month (\(Currency.symbol.trimmingCharacters(in: .whitespaces)))", labels: starts.map(monthKey), values: spend),
                pie("Spend by type", byKind), perMonth(sessions.map(\.date), title: "Training sessions per month")]
    }
    static func task(checklist: [ChecklistItem]) -> [PDFChart] {
        checklist.isEmpty ? [] : [pie("Checklist", [("Done", Double(checklist.filter(\.done).count)), ("Open", Double(checklist.filter { !$0.done }.count))], colors: [0x34C759, 0xFF9500])]
    }
    static func mind(_ byDay: [(Date, Double)]) -> [PDFChart] {
        [PDFChart(kind: .line, title: "Mindful minutes per day", labels: byDay.map { $0.0.formatted(.dateTime.day()) }, values: byDay.map(\.1), colors: [0x3B8D99], unit: " min")]
    }
}

extension PDFCharts {
    static func finance(_ ls: [FinLine], month: Date) -> [PDFChart] {
        let cal = Calendar.current
        let m = ls.filter { $0.status == "paid" && cal.isDate($0.date, equalTo: month, toGranularity: .month) }
        let byCat = Dictionary(grouping: m.filter { !$0.isIn }, by: \.category).map { ($0.key, $0.value.reduce(0) { $0 + $1.amount }) }.sorted { $0.1 > $1.1 }
        let starts = (0..<6).reversed().compactMap { cal.date(byAdding: .month, value: -$0, to: cal.dateInterval(of: .month, for: month)?.start ?? month) }
        let net = starts.map { s in ls.filter { $0.status == "paid" && cal.isDate($0.date, equalTo: s, toGranularity: .month) }.reduce(0) { $0 + $1.signed } }
        let spend = starts.map { s in ls.filter { $0.status == "paid" && !$0.isIn && cal.isDate($0.date, equalTo: s, toGranularity: .month) }.reduce(0) { $0 + $1.amount } }
        let labels = starts.map { $0.formatted(.dateTime.month(.abbreviated)) }
        return [pie("Expenses by category", Array(byCat.prefix(9))),
                PDFChart(kind: .bar, title: "Expenses per month (\(Currency.symbol.trimmingCharacters(in: .whitespaces)))", labels: labels, values: spend, colors: Array(repeating: 0xFF3B30, count: 6)),
                PDFChart(kind: .line, title: "Net (income − expenses) per month", labels: labels, values: net, colors: [0x0BA360])]
    }
}
