import Foundation
import UIKit
import SwiftData
import UserNotifications

extension AttItem {
    init(id: String, kind: String, companyID: String, memberID: String = "", day: String = "", status: String = "",
         deleted: Bool = false, data: Data, by: String) {
        self.id = id; self.kind = kind; self.companyID = companyID; self.memberID = memberID; self.day = day
        self.status = status; self.deleted = deleted; self.at = .now; self.data = data; self.by = by
    }
    static func enc<T: Encodable>(_ v: T) -> Data { (try? JSONEncoder().encode(v)) ?? Data() }
}

// MARK: - Applying (who may change what)

extension EventApplier {
    private func attFetch(_ id: String) -> AttRecord? {
        try? ctx.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.id == id })).first
    }

    func applyAttendance(_ p: AttPayload, _ e: Event, conv: Conversation?, personal: Bool) -> Result {
        // Kept answers (company list, member lists) are forgotten too: a rename, an accepted invite or a closed company
        // must show at once, not after the next save.
        defer { engine.clearReadCache(); AttChanges.shared.bump() }
        let from = e.from
        var count = 0
        var toGroup: [AttItem] = []
        var toUser: [String: [AttItem]] = [:]
        var invites: [String] = []
        var relayCompany: AttCompanyData?
        for it in p.items {
            let existing = attFetch(it.id)
            if let existing, existing.kind != it.kind || it.at < existing.updatedAt { continue }
            // The very same change once more (sent directly and passed on by the owner's phone, or a pile started
            // again): nothing to store, no line, nothing to pass on. Before, it was applied and passed on again.
            if let existing, it.at == existing.updatedAt, it.data == existing.data, it.status == existing.status, it.deleted == existing.deleted { continue }
            let oldStatus = existing?.status
            let oldEntry = existing?.kind == "entry" ? existing?.entry : nil
            let oldRoster = existing?.kind == "roster" ? existing?.roster : nil
            let wasDeleted = existing?.deleted ?? false
            guard let r = attWrite(it, existing: existing, from: from, eventAt: e.at) else { continue }
            count += 1
            let comp = it.kind == "company" ? r.company : (attFetch(it.companyID)?.company ?? AttCompanyData())
            // When the owner passes on an admin's change, name the admin who made it ("marked present by Rahul").
            let actor: String = {
                if let b = it.by, !b.isEmpty, b != from, from == comp.ownerID, comp.isStaff(b) { return b }
                return from
            }()
            if p.bulk != true, let conv, !personal {
                let line = attLine(r, isNew: existing == nil, oldStatus: oldStatus, oldEntry: oldEntry, wasDeleted: wasDeleted, from: actor, company: comp, oldRoster: oldRoster)
                // The same change can arrive twice (directly and passed on by the owner's phone): one line only.
                if !line.isEmpty, !recentLineExists(conv.id, line) {
                    system(conv, line, at: e.at)
                    attActivity(r, line: line, from: actor, company: comp, conv: conv, at: e.at, isNew: existing == nil)
                }
            }
            // The owner's phone passes things on, so nobody depends on having everyone as a contact:
            // employees' punches and requests → the admins' group; admins' changes → the employee.
            if from != me, comp.ownerID == me, p.bulk != true {
                relayCompany = comp
                let user = r.kind == "member" ? r.member.userID : (attFetch(r.memberID)?.member.userID ?? "")
                // Employees' changes, and admins' changes made outside the admins' group, go to the group so every admin sees them.
                if (!comp.isStaff(from) || comp.admins.contains(from)), !comp.adminConvID.isEmpty, conv?.id != comp.adminConvID { toGroup.append(AttItem(r)) }
                if comp.admins.contains(from) {
                    if r.kind == "member", existing == nil, r.member.isUser { invites.append(r.id) }
                    else if !user.isEmpty, !comp.isStaff(user), ["entry", "leave", "member"].contains(r.kind) { toUser[user, default: []].append(AttItem(r)) }
                }
            }
        }
        if p.bulk == true, count > 0, let conv, !personal {
            system(conv, "📋 Attendance records shared with \(from == me ? "them" : "you") (\(count))", at: e.at)
        }
        if let c = relayCompany, !(toGroup.isEmpty && toUser.isEmpty && invites.isEmpty) {
            let eng = engine
            Task { @MainActor in
                if !toGroup.isEmpty, let g = eng.conversation(c.adminConvID), !g.left { eng.send(.attendance(AttPayload(items: toGroup)), in: g, loud: false) }
                for (user, items) in toUser {
                    // The owner may not have this employee saved (an admin added them): look them up.
                    guard let ct = try? await eng.ensureContact(user, asRequest: false), !ct.blocked else { continue }
                    eng.send(.attendance(AttPayload(items: SyncEngine.attForEmployee(items))), in: eng.directConversation(with: ct), loud: false)
                }
                for id in invites {
                    guard let m = eng.attRecord(id), let comp = eng.attRecord(m.companyID) else { continue }
                    _ = try? await eng.ensureContact(m.member.userID, asRequest: false)
                    eng.attSendInvite(company: comp, member: m)
                }
            }
        }
        if count > 0 { AttReminders.update(engine) }
        if count > 0, p.items.contains(where: { $0.kind == "pay" }) { let eng = engine; Task { @MainActor in PayFollow.update(eng) } }
        return count > 0 ? .applied : .ignored
    }

    /// Checks the sender's right to make this change, then stores it. Returns nil when refused.
    private func attWrite(_ it: AttItem, existing: AttRecord?, from: String, eventAt: Date) -> AttRecord? {
        let companyRec = it.kind == "company" ? existing : attFetch(it.companyID)
        let c = companyRec?.company
        var data = it.data
        var status = it.status
        var deleted = it.deleted

        switch it.kind {
        case "company":
            guard var inc = try? JSONDecoder().decode(AttCompanyData.self, from: it.data) else { return nil }
            if let existing { guard existing.company.ownerID == from, inc.ownerID == from else { return nil } }
            else { guard inc.ownerID == from else { return nil } }
            if inc.qrSecret.isEmpty, let existing { inc.qrSecret = existing.company.qrSecret }
            if !inc.isStaff(me) && !inc.canShowQR(me) { inc.qrSecret = "" }
            data = AttItem.enc(inc)

        case "member":
            guard let c, let inc = try? JSONDecoder().decode(AttMemberData.self, from: it.data) else { return nil }
            if from == c.ownerID {
                // fine
            } else if c.admins.contains(from) {
                guard status == "employee", existing == nil || existing?.status == "employee" else { return nil }
            } else if let existing, existing.member.userID == from, !existing.member.userID.isEmpty {
                // The person only answers the invitation.
                var d = existing.member
                d.accepted = inc.accepted
                // Their own kiosk PIN and their acceptance of the company's terms are theirs to set too.
                d.pinHash = inc.pinHash; d.termsVer = inc.termsVer; d.termsAt = inc.termsAt
                data = AttItem.enc(d); status = existing.status; deleted = existing.deleted
            } else { return nil }

        case "entry":
            guard let c, let m = attFetch(it.memberID), let inc = try? JSONDecoder().decode(AttEntryData.self, from: it.data) else { return nil }
            if from == c.ownerID { break }
            let isSelf = m.member.userID == from && !from.isEmpty
            guard c.admins.contains(from) || (isSelf && m.member.canPunch) else { return nil }
            guard !it.deleted else { return nil }   // only the owner deletes
            if !c.admins.contains(from) {
                // Own punches only for today (±1 day for time zones), and no status override.
                let near = [-1, 0, 1].compactMap { Calendar.current.date(byAdding: .day, value: $0, to: eventAt) }.map(Att.key)
                guard near.contains(it.day), it.status.isEmpty else { return nil }
            }
            if let existing {
                // Admins and employees may only add the punch-out; any other edit needs the owner.
                let old = existing.entry
                guard !existing.deleted, old.outAt == nil, old.inAt == inc.inAt, existing.status == it.status else { return nil }
            }

        case "leave":
            guard let c, let m = attFetch(it.memberID) else { return nil }
            if c.isStaff(from) { break }
            guard m.member.userID == from, !from.isEmpty else { return nil }
            if let existing { guard existing.status == "pending", it.status == "pending" else { return nil } }
            else { guard it.status == "pending", !it.deleted else { return nil } }

        case "visit":
            // Same rules as leave: the person asks (pending only); the owner and admins decide.
            guard let c, let m = attFetch(it.memberID) else { return nil }
            if c.isStaff(from) { break }
            guard m.member.userID == from, !from.isEmpty else { return nil }
            if let existing { guard existing.status == "pending", it.status == "pending" else { return nil } }
            else { guard it.status == "pending", !it.deleted else { return nil } }

        case "holiday":
            guard let c else { return nil }
            if from == c.ownerID { break }
            guard c.admins.contains(from), !it.deleted else { return nil }
            if let existing { guard existing.status == "pending" else { return nil } }
            status = "pending"

        case "change":
            guard let c else { return nil }
            if from == c.ownerID { break }
            guard c.admins.contains(from), existing == nil, it.status == "pending" else { return nil }

        case "voice":
            // Anyone connected to the company files one; only the owner and admins change its status or reply.
            guard let c else { return nil }
            if !c.isStaff(from) { guard existing == nil, !it.deleted else { return nil } }

        case "hr":
            // Owner and admins (HR) write anything. The person adds only their own documents and history,
            // and changes or removes only what they added themselves.
            guard let c, let inc = try? JSONDecoder().decode(AttHRData.self, from: it.data) else { return nil }
            if !c.isStaff(from) {
                guard let m = attFetch(it.memberID), m.member.userID == from, ["doc", "history"].contains(inc.type) else { return nil }
                if let existing { guard existing.by == from else { return nil } }
            }

        case "pay":
            // Salary, salary day and promotion reviews (12 Dec 2026): only the owner and admins write them.
            guard let c, c.isStaff(from) else { return nil }

        case "roster":
            // Owner and admins write anything. A person adds their own work, answers and finishes work given to them
            // (without changing it), and hands over or takes charge.
            guard let c, let inc = try? JSONDecoder().decode(AttRosterData.self, from: it.data) else { return nil }
            if !c.isStaff(from) {
                guard !from.isEmpty else { return nil }
                switch inc.type {
                case "work":
                    guard inc.userID == from else { return nil }
                    if let existing {
                        let old = existing.roster
                        guard old.userID == from else { return nil }
                        if existing.by != from {
                            guard !it.deleted, old.start == inc.start, old.end == inc.end, old.title == inc.title, existing.day == it.day else { return nil }
                        }
                    }
                case "cover":
                    guard inc.userID == from || inc.toUser == from else { return nil }
                    if let existing {
                        let old = existing.roster
                        guard old.userID == from || old.toUser == from else { return nil }
                    }
                default:
                    return nil
                }
            }
            status = Roster.status(inc)

        default:
            return nil
        }

        let r: AttRecord
        if let existing { r = existing } else {
            r = AttRecord(id: it.id, kind: it.kind)
            r.createdAt = eventAt
            ctx.insert(r)
            engine.clearReadCache()   // a new record: lists kept from before would miss it
        }
        defer { if existing == nil && (it.kind == "company" || it.kind == "member") { try? ctx.save() } }
        r.companyID = it.kind == "company" ? it.id : it.companyID
        r.memberID = it.memberID; r.day = it.day; r.status = status; r.data = data
        r.updatedAt = it.at; r.by = it.by ?? from
        // Punch photos that came as files: fetch them in the background while the server still has them.
        if it.kind == "entry", !deleted, let d = try? JSONDecoder().decode(AttEntryData.self, from: data), d.photoInRef != nil || d.photoOutRef != nil || d.more != nil { PunchPhotos.want(d) }
        if deleted && !r.deleted { r.deleted = true; r.deletedBy = from }
        // A removed person added again by the owner or an admin: the old record (and all its history) comes back.
        else if !deleted && r.deleted && it.kind == "member", let c, c.isStaff(from) { r.deleted = false; r.deletedBy = "" }
        return r
    }

    private func attName(_ memberID: String) -> String {
        guard let m = attFetch(memberID) else { return "someone" }
        let d = m.member
        if !d.name.isEmpty { return d.name }
        return d.isUser ? engine.name(of: d.userID) : "someone"
    }

    private func attLine(_ r: AttRecord, isNew: Bool, oldStatus: String?, oldEntry: AttEntryData?, wasDeleted: Bool,
                         from: String, company c: AttCompanyData, oldRoster: AttRosterData? = nil) -> String {
        let who = from == me ? "You" : engine.name(of: from)
        let dayText = Att.date(r.day).formatted(.dateTime.day().month(.abbreviated))
        if r.deleted && !wasDeleted {
            switch r.kind {
            case "company": return "🏢 \(who) closed attendance for “\(c.name)”"
            case "member": return "👤 \(who) removed \(attName(r.id)) from “\(c.name)” attendance"
            case "entry": return "🗑 \(who) deleted \(attName(r.memberID))'s attendance for \(dayText)"
            case "leave": return "🌴 \(who) cancelled \(attName(r.memberID))'s leave request"
            case "visit": return "🚗 \(who) cancelled \(attName(r.memberID))'s visit request"
            case "holiday": return "🎌 \(who) removed the holiday “\(r.holiday.name)”"
            case "roster":
                let d = r.roster
                if d.quiet || d.type == "close" { return "" }
                return d.type == "cover" ? "🤝 \(who) cancelled the handover of \(d.name)'s charge" : "🗑 \(who) removed “\(d.title)” from \(d.name)'s roster (\(dayText))"
            case "pay": return ""
            case "hr": return r.hr.type == "history" ? "" : "🗑 \(who) removed the \(HR.label(r.hr.type).lowercased()) “\(r.hr.title)” from \(attName(r.memberID))'s file"
            default: return ""
            }
        }
        switch r.kind {
        case "pay":
            let p = r.pay
            switch p.type {
            case "slip": return r.status == "paid" && (isNew || oldStatus != "paid") ? "💰 \(who) paid \(p.name)'s salary for \(Pay.monthName(p.month)) — \(Pay.money(p.net))" : ""
            case "rules": return p.salaryDay > 0 ? "📅 \(who) set the salary day to the \(p.salaryDay) of every month" : ""
            case "review": return c.isStaff(me) ? "⭐ \(who) reviewed \(p.name) for promotion — \(p.decision == "promote" ? "promote" : "not yet") (score \(p.score))" : ""
            default: return ""
            }
        case "roster":
            return rosterLine(r, isNew: isNew, oldStatus: oldStatus, who: who, dayText: dayText, old: oldRoster)
        case "hr":
            let h = r.hr, name = attName(r.memberID)
            if r.status == "revoked" && oldStatus != "revoked" { return "↩︎ \(who) revoked the \(HR.label(h.type).lowercased()) “\(h.title)” — \(name)" }
            guard isNew else { return "" }
            switch h.type {
            case "warning": return "⚠️ \(who) issued a warning to \(name) — \(h.title)"
            case "memo": return "📄 \(who) issued a memo to \(name) — \(h.title)"
            case "disciplinary": return "⚖️ \(who) referred \(name) for disciplinary action — \(h.title)"
            case "suggestion": return "💡 \(who) suggested to \(name): \(h.title)"
            case "request": return "📥 \(who) asked \(name) to upload “\(h.title)”" + (h.due.map { " by \($0.formatted(date: .abbreviated, time: .omitted))" } ?? "")
            case "doc": return "📎 \(who) added “\(h.title)” to \(name)'s portfolio (\(h.category))"
            default: return ""
            }
        case "voice":
            let v = r.voice
            return isNew ? "📣 New \(v.label.lowercased()) in “\(c.name)”\(v.name.isEmpty ? "" : " from \(v.name)")" : "📣 \(who) marked a \(v.label.lowercased()) \(r.status.lowercased())"
        case "company":
            return isNew ? "🏢 \(who) set up attendance for “\(c.name)”" : "🏢 \(who) updated the attendance settings of “\(c.name)”"
        case "member":
            let m = r.member
            if !isNew && oldStatus == r.status, m.isUser, m.userID == from {
                return m.accepted == true ? "✅ \(attName(r.id)) joined “\(c.name)” attendance" : "❌ \(attName(r.id)) declined “\(c.name)” attendance"
            }
            if !isNew && oldStatus != r.status && r.status == "admin" { return "⭐ \(who) made \(attName(r.id)) an attendance admin of “\(c.name)”" }
            if !isNew && oldStatus == "admin" && r.status == "employee" { return "👤 \(attName(r.id)) is no longer an attendance admin" }
            return isNew ? "👤 \(who) added \(attName(r.id)) to “\(c.name)” attendance\(m.isUser ? " — waiting for them to accept" : "")"
                         : "👤 \(who) updated \(attName(r.id))'s attendance profile"
        case "entry":
            let e = r.entry
            let name = attName(r.memberID)
            let via = e.method == "manual" || e.method == "edit" ? "" : " · via \(e.method == "qr" ? "QR" : e.method)"
            if oldEntry?.inAt == nil, let i = e.inAt, e.outAt == nil || isNew {
                let m = attFetch(r.memberID)?.member ?? AttMemberData()
                let st = r.status.isEmpty ? Att.auto(inAt: i, start: Att.dutyStart(m, c), company: c) : r.status
                return "🕘 \(name) punched in \(i.formatted(date: .omitted, time: .shortened)) · \(Att.label(st))\(via)"
            }
            if oldEntry?.outAt == nil, let o = e.outAt, let i = e.inAt, oldEntry?.inAt == e.inAt {
                let mins = Int(o.timeIntervalSince(i) / 60)
                return "🕕 \(name) punched out \(o.formatted(date: .omitted, time: .shortened)) · \(mins / 60) h \(mins % 60) m"
            }
            return "✏️ \(who) changed \(name)'s attendance for \(dayText)\(r.status.isEmpty ? "" : " — " + Att.label(r.status))"
        case "leave":
            let l = r.leave
            let span = l.halfDay ? "half day" : "\(l.days.formatted()) day\(l.days == 1 ? "" : "s")"
            let dates = l.from.formatted(.dateTime.day().month(.abbreviated)) + (l.days > 1 ? "–" + l.to.formatted(.dateTime.day().month(.abbreviated)) : "")
            switch r.status {
            case "approved":
                return isNew || oldStatus == "approved" ? "🌴 \(who) recorded \(span) \(l.paid ? "paid" : "unpaid") leave for \(attName(r.memberID)) (\(dates))"
                                                        : "✅ \(who) approved \(attName(r.memberID))'s leave (\(dates), \(l.paid ? "paid" : "unpaid"))"
            case "rejected": return "❌ \(who) rejected \(attName(r.memberID))'s leave (\(dates))\(l.note.isEmpty ? "" : " — " + l.note)"
            default: return "🌴 \(attName(r.memberID)) applied for \(span) \(l.type) leave (\(dates))"
            }
        case "visit":
            let v = r.visit
            let when = v.from.formatted(date: .abbreviated, time: .shortened) + " – " + v.to.formatted(date: .omitted, time: .shortened)
            switch r.status {
            case "approved": return "✅ \(who) approved \(attName(r.memberID))'s visit to \(v.place) (\(when))"
            case "rejected": return "❌ \(who) rejected \(attName(r.memberID))'s visit to \(v.place)\(v.note.isEmpty ? "" : " — " + v.note)"
            default: return "🚗 \(attName(r.memberID)) asked to visit \(v.place) (\(when))\(v.purpose.isEmpty ? "" : " — " + v.purpose)"
            }
        case "holiday":
            let h = r.holiday
            if r.status == "pending" { return "🎌 \(who) proposed the holiday “\(h.name)” on \(dayText) — waiting for the owner" }
            if r.status == "rejected" { return "🎌 \(who) rejected the holiday “\(h.name)”" }
            return oldStatus == "pending" ? "🎌 \(who) approved the holiday “\(h.name)” on \(dayText)" : "🎌 \(who) set \(dayText) as a holiday — “\(h.name)”"
        case "change":
            let name = attName(r.memberID)
            switch r.status {
            case "approved": return "✅ \(who) approved the change to \(name)'s attendance for \(dayText)"
            case "rejected": return "❌ \(who) rejected the change to \(name)'s attendance for \(dayText)"
            default: return "✏️ \(who) asked to change \(name)'s attendance for \(dayText) — waiting for the owner"
            }
        default: return ""
        }
    }

    private func rosterLine(_ r: AttRecord, isNew: Bool, oldStatus: String?, who: String, dayText: String, old: AttRosterData? = nil) -> String {
        let d = r.roster
        if d.quiet { return "" }
        let when = dayText + " · " + Roster.span(d.start, d.end)
        switch d.type {
        case "close":
            return isNew ? "🔒 \(who) closed the roster for \(dayText)\(d.notes.isEmpty ? "" : " — " + d.notes)" : ""
        case "cover":
            let days = d.toDay.isEmpty || d.toDay == r.day ? dayText : dayText + "–" + Att.date(d.toDay).formatted(.dateTime.day().month(.abbreviated))
            if isNew { return "🤝 \(who) asked \(d.toName) to take charge for \(d.name) (\(days)) — waiting for them to accept" }
            guard oldStatus != r.status else { return "🤝 \(who) changed who takes charge for \(d.name) (\(days)) — now \(d.toName)" }
            switch r.status {
            case "accepted": return "✅ \(d.toName) took charge for \(d.name) (\(days))"
            case "declined": return "❌ \(d.toName) cannot take charge for \(d.name) (\(days))\(d.reason.isEmpty ? "" : " — " + d.reason) — an admin has to assign someone"
            default: return "🤝 \(who) asked \(d.toName) to take charge for \(d.name) (\(days))"
            }
        default:
            if isNew {
                if !d.batch.isEmpty { return "🗓 \(who) \(d.batch)" }
                return d.accept == 0 ? "🗓 \(who) gave \(d.name) work: “\(d.title)” (\(when)) — waiting for them to accept"
                                     : "🗓 \(who) added “\(d.title)” to \(d.name)'s roster (\(when))"
            }
            // Punch in / punch out on the work, with the photos taken then.
            if let old {
                func n(_ p: [AttachmentRef]?) -> String { let c = p?.count ?? 0; return c == 0 ? "" : " · \(c) photo\(c == 1 ? "" : "s")" }
                if old.inAt == nil, d.inAt != nil { return "📸 \(d.name) punched in on “\(d.title)” (\(when))\(n(d.photosIn))" }
                if old.outAt == nil, d.outAt != nil { return "📸 \(d.name) punched out of “\(d.title)” (\(when))\(n(d.photosOut))" }
            }
            guard oldStatus != r.status else { return "" }
            switch r.status {
            case "accepted": return oldStatus == "done" ? "↩︎ \(who) marked “\(d.title)” as not done (\(when))" : "✅ \(d.name) accepted “\(d.title)” (\(when))"
            case "declined": return "❌ \(d.name) declined “\(d.title)” (\(when))\(d.reason.isEmpty ? "" : " — " + d.reason)"
            case "done": return "✔️ \(d.doneBy.isEmpty ? d.name : d.doneBy) marked “\(d.title)” done (\(when))"
            default: return ""
            }
        }
    }

    private func attActivity(_ r: AttRecord, line: String, from: String, company c: AttCompanyData, conv: Conversation, at: Date, isNew: Bool) {
        guard from != me else { return }
        let mineUser = attFetch(r.kind == "member" ? r.id : r.memberID)?.member.userID == me
        var kind: ActivityKind?
        switch r.kind {
        case "leave", "visit": kind = r.status == "pending" ? (c.isStaff(me) ? .approval : nil) : (mineUser ? .taskUpdated : nil)
        case "change", "holiday": kind = r.status == "pending" && c.ownerID == me ? .approval : nil
        case "member": kind = mineUser && isNew ? .taskAssigned : nil
        case "entry": kind = mineUser && c.isStaff(from) ? .taskUpdated : nil
        case "roster":
            let d = r.roster
            if d.type == "cover" { kind = d.toUser == me && r.status == "waiting" ? .approval : ((d.userID == me || c.isStaff(me)) ? .taskUpdated : nil) }
            else if d.type == "work" { kind = d.userID == me ? (isNew ? .taskAssigned : .taskUpdated) : (c.isStaff(me) ? .taskUpdated : nil) }
            else { kind = nil }
        case "pay": kind = line.isEmpty ? nil : (mineUser && r.pay.type == "slip" ? .taskUpdated : nil)
        case "hr": kind = line.isEmpty ? nil : ((mineUser && c.isStaff(from)) || (c.isStaff(me) && !c.isStaff(from)) ? .taskUpdated : nil)
        default: kind = nil
        }
        if let kind { ctx.insert(ActivityItem(kind: kind, text: line, convID: conv.id, actorID: from, date: at)) }
    }
}

// MARK: - Actions

/// Tells a screen that company, people, HR or roster records changed — without the screen keeping a database query
/// open. Two screens on top of each other that each kept a query on these records made each other redraw forever
/// (My portfolio → My file, HR → a person's file): that was the freeze.
@MainActor
final class AttChanges: ObservableObject {
    static let shared = AttChanges()
    @Published private(set) var stamp = 0
    func bump() { stamp &+= 1 }
}

@MainActor
extension SyncEngine {
    func attAll(_ kind: String, company: String) -> [AttRecord] {
        let key = kind + "|" + company
        if Self.readCacheOn, let hit = attListCache[key], !hit.contains(where: { $0.modelContext == nil }) { return hit }
        let found = (try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == kind && $0.companyID == company }))) ?? []
        if Self.readCacheOn { if attListCache.count > 600 { attListCache.removeAll() }; attListCache[key] = found }
        return found
    }
    func attRecord(_ id: String) -> AttRecord? {
        if Self.readCacheOn, let hit = attRecordCache[id], hit.modelContext != nil, !hit.isDeleted { return hit }
        let found = try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.id == id })).first
        if Self.readCacheOn { if attRecordCache.count > 6000 { attRecordCache.removeAll() }; attRecordCache[id] = found }
        return found
    }

    /// Sends attendance changes to the right people only:
    /// owner/admin → the admins' group (+ the employee's direct chat for their own records, without secrets);
    /// employee → direct chats with the owner and admins.
    func attSend(_ items: [AttItem], company c: AttCompanyData, about user: String = "", loud: Bool = false,
                 preview: String? = nil, uploads: [String: String] = [:]) {
        let body = Event.Body.attendance(AttPayload(items: items))
        if c.isStaff(me) {
            if let g = conversation(c.adminConvID), !g.left {
                send(body, in: g, loud: loud, preview: preview, uploads: uploads)
            } else {
                sendPersonal(body)
            }
            if !user.isEmpty, user != me, !c.isStaff(user), let ct = contact(user), !ct.blocked {
                send(.attendance(AttPayload(items: Self.attForEmployee(items))), in: directConversation(with: ct), loud: loud, preview: preview,
                     uploads: conversation(c.adminConvID) == nil ? uploads : [:])
            }
        } else {
            var sent = false
            for staff in [c.ownerID] + c.admins where staff != me {
                guard let ct = contact(staff), !ct.blocked else { continue }
                send(body, in: directConversation(with: ct), loud: loud, preview: preview, uploads: sent ? [:] : uploads)
                sent = true
            }
            if !sent { sendPersonal(body) }
        }
    }

    /// Splits records into messages by SIZE, not count. One message must stay well under iCloud's 1 MB record limit:
    /// punch selfies travel inside the records, so "100 records" could be many MB and such a message could never be sent
    /// (9 Dec: a new admin's phone showed 3 of 13 people; the catch-up messages were stuck on the owner's phone).
    static func attBatches(_ items: [AttItem], limit: Int = 300_000) -> [[AttItem]] {
        var out: [[AttItem]] = [], cur: [AttItem] = [], size = 0
        for it in items {
            let n = it.data.count * 4 / 3 + 300
            if !cur.isEmpty && (size + n > limit || cur.count >= 100) { out.append(cur); cur = []; size = 0 }
            cur.append(it); size += n
        }
        if !cur.isEmpty { out.append(cur) }
        return out
    }

    /// Strips the QR secret from company records going to an employee.
    static func attForEmployee(_ items: [AttItem]) -> [AttItem] {
        items.map { it in
            guard it.kind == "company", var d = try? JSONDecoder().decode(AttCompanyData.self, from: it.data) else { return it }
            d.qrSecret = ""
            var x = it; x.data = AttItem.enc(d); return x
        }
    }

    @discardableResult
    func attCreateCompany(name: String) -> String {
        var d = AttCompanyData()
        d.name = name; d.ownerID = me; d.qrSecret = Att.newSecret()
        let id = "attc_" + UUID().uuidString
        attSend([AttItem(id: id, kind: "company", companyID: id, data: AttItem.enc(d), by: me)], company: d)
        return id
    }

    /// Owner only. Employees on iTeam get the settings too (without the QR secret).
    func attSaveCompany(_ rec: AttRecord, _ d: AttCompanyData, deleted: Bool = false) {
        let item = AttItem(id: rec.id, kind: "company", companyID: rec.id, deleted: deleted, data: AttItem.enc(d), by: me)
        attSend([item], company: d)
        for m in attAll("member", company: rec.id) where !m.deleted && m.member.isUser && !d.isStaff(m.member.userID) {
            guard let ct = contact(m.member.userID), !ct.blocked else { continue }
            // An employee allowed to show the office QR gets the QR key; everyone else gets the record without it.
            send(.attendance(AttPayload(items: d.canShowQR(m.member.userID) ? [item] : Self.attForEmployee([item]))), in: directConversation(with: ct), loud: false)
        }
    }

    func attSaveMember(company: AttRecord, existing: AttRecord?, _ d: AttMemberData) {
        let c = company.company
        // Same person added again after being removed: bring the old record back instead of starting a new one,
        // so their attendance, leave and roster history stay together (8 Dec: a re-added employee lost her history).
        if existing == nil, d.isUser, d.userID != me, let old = attEarlierMember(company: company.id, userID: d.userID, except: "") {
            var nd = d
            nd.joined = old.member.joined ?? d.joined ?? .now
            nd.accepted = old.member.accepted
            attSend([AttItem(id: old.id, kind: "member", companyID: company.id, status: old.status.isEmpty ? "employee" : old.status,
                             deleted: false, data: AttItem.enc(nd), by: me)], company: c, about: d.userID)
            Task { @MainActor in _ = self.attRestore(for: d.userID) }
            return
        }
        let id = existing?.id ?? "attm_" + UUID().uuidString
        var d = d
        if existing == nil { d.joined = d.joined ?? .now; if d.isUser && d.userID != me { d.accepted = nil } else { d.accepted = true } }
        // 15 Dec 2026: a person first added as "Not on iTeam" is linked to their iTeam account later. Same record, so
        // the history stays; they get the invitation and their own days. Before, the only way was remove and add again.
        let linkedNow = existing != nil && existing?.member.isUser == false && d.isUser && d.userID != me
        if linkedNow { d.accepted = nil }
        let item = AttItem(id: id, kind: "member", companyID: company.id, status: existing?.status ?? "employee", data: AttItem.enc(d), by: me)
        if (existing == nil || linkedNow), d.isUser, d.userID != me {
            attSend([item], company: c)
            // The owner's phone sends the invitation (company without secrets, profile, holidays).
            if c.ownerID == me, let rec = attRecord(id) { attSendInvite(company: company, member: rec) }
            if linkedNow { let u = d.userID; Task { @MainActor in _ = self.attRestore(for: u, quiet: true) } }
        } else {
            attSend([item], company: c, about: d.userID)
        }
    }

    // MARK: HR file

    /// Saves one item in a person's company file. Owner / admins: it goes to the admins' group and to the person.
    /// The person: it goes to the owner and admins.
    func hrSave(company: AttRecord, member: AttRecord, existing: AttRecord? = nil, _ data: AttHRData, status: String = "",
                deleted: Bool = false, uploads: [String: String] = [:]) {
        var d = data
        if d.byName.isEmpty { d.byName = myName }
        d.userID = member.member.userID
        let item = AttItem(id: existing?.id ?? "atthr_" + UUID().uuidString, kind: "hr", companyID: company.id, memberID: member.id,
                           day: existing?.day ?? Att.key(.now), status: status, deleted: deleted, data: AttItem.enc(d), by: existing?.by ?? me)
        let isNew = existing == nil && d.type != "history"
        let name = member.member.name.isEmpty ? self.name(of: member.member.userID) : member.member.name
        attSend([item], company: company.company, about: member.member.userID, loud: isNew,
                preview: isNew ? "\(HR.label(d.type)): \(d.title) — \(name)" : nil, uploads: uploads)
    }

    // MARK: Roster

    /// Roster records go to the admins (their group) and straight to every person they concern.
    func rosterSend(_ items: [AttItem], company c: AttCompanyData, people: [String], loud: Bool = false, preview: String? = nil,
                    uploads: [String: String] = [:]) {
        guard !items.isEmpty else { return }
        let body = Event.Body.attendance(AttPayload(items: items))
        var direct = Set(people.filter { !$0.isEmpty && $0 != me })
        var sent = false
        if c.isStaff(me) {
            if let g = conversation(c.adminConvID), !g.left { send(body, in: g, loud: loud, preview: preview, uploads: uploads); sent = true }
            direct = direct.filter { !c.isStaff($0) || conversation(c.adminConvID) == nil }
        } else {
            for staff in [c.ownerID] + c.admins where staff != me { direct.insert(staff) }
        }
        for user in direct.sorted() {
            guard let ct = contact(user), !ct.blocked else { continue }
            send(body, in: directConversation(with: ct), loud: loud, preview: preview, uploads: sent ? [:] : uploads)   // files go up once
            sent = true
        }
        if !sent { sendPersonal(body) }
    }

    func rosterItem(company: String, memberID: String, day: String, existing: AttRecord? = nil, _ data: AttRosterData, deleted: Bool = false) -> AttItem {
        var d = data
        if d.byName.isEmpty { d.byName = myName }
        let id = existing?.id ?? (d.type == "close" ? "attros_close_\(company)_\(day)" : "attros_" + UUID().uuidString)
        return AttItem(id: id, kind: "roster", companyID: company, memberID: memberID, day: day, status: Roster.status(d),
                       deleted: deleted, data: AttItem.enc(d), by: existing?.by ?? me)
    }

    /// Saves one roster record (work, handover or day close).
    func rosterSave(company: AttRecord, memberID: String, day: String, existing: AttRecord? = nil, _ data: AttRosterData,
                    deleted: Bool = false, loud: Bool = false, uploads: [String: String] = [:]) {
        let item = rosterItem(company: company.id, memberID: memberID, day: day, existing: existing, data, deleted: deleted)
        let text: String? = loud ? (data.type == "cover" ? (data.accept == 1 ? "🤝 \(data.toName) agreed to take charge for \(data.name)" + (data.leaveID.isEmpty ? "" : " — leave ready for approval")
                                                                            : data.accept == 2 ? "🤝 \(data.toName) can't take charge for \(data.name)" : "🤝 Take charge for \(data.name)?") : "🗓 \(data.title) — \(Roster.span(data.start, data.end))") : nil
        rosterSend([item], company: company.company, people: [data.userID, data.toUser], loud: loud, preview: text, uploads: uploads)
    }

    /// Everything in one person's file for one company, newest first.
    func hrItems(company: String, member: String) -> [AttRecord] {
        attAll("hr", company: company).filter { $0.memberID == member && !$0.deleted }.sorted { $0.createdAt > $1.createdAt }
    }

    /// The person accepts the company's current terms.
    func hrAcceptTerms(company: AttRecord, member: AttRecord) {
        var d = member.member
        d.termsVer = company.company.termsVer ?? 1; d.termsAt = .now
        attSaveMember(company: company, existing: member, d)
        hrShareHistory()
        Haptics.success()
    }

    /// My warnings travel with me: each company whose terms I accepted gets a short summary of warnings from my other companies.
    func hrShareHistory() {
        let mine = ((try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "member" && !$0.deleted }))) ?? [])
            .filter { $0.member.userID == me && $0.member.accepted == true }
        for m in mine {
            guard let c = attRecord(m.companyID), !c.deleted, m.member.termsVer != nil, !c.company.isStaff(me) else { continue }
            var lines: [String] = []
            for other in mine where other.companyID != m.companyID {
                let cname = attRecord(other.companyID)?.company.name ?? "another company"
                for w in hrItems(company: other.companyID, member: other.id) where HR.levels.contains(w.hr.type) && w.status != "revoked" {
                    lines.append("\(w.createdAt.formatted(date: .abbreviated, time: .omitted)) · \(HR.label(w.hr.type)) · \(w.hr.title) · \(cname)")
                }
            }
            let text = lines.sorted().joined(separator: "\n")
            let old = attAll("hr", company: m.companyID).first { $0.memberID == m.id && $0.hr.type == "history" && $0.by == me && !$0.deleted }
            if text == (old?.hr.notes ?? "") { continue }
            var d = AttHRData(); d.type = "history"; d.title = "Warnings from other companies"; d.notes = text
            hrSave(company: c, member: m, existing: old, d)
        }
    }

    /// Files a grievance / complaint or feedback in a company. It reaches the owner and admins only.
    func voiceFile(company: AttRecord, type: String, text: String, about: String, rating: Int?, name: String, userID: String, via: String) {
        let d = AttVoiceData(type: type, text: text, about: about, rating: rating, name: name, userID: userID, via: via)
        let item = AttItem(id: "attv_" + UUID().uuidString, kind: "voice", companyID: company.id, status: "Open", data: AttItem.enc(d), by: me)
        attSend([item], company: company.company, loud: true, preview: "📣 New \(d.label.lowercased()) in “\(company.company.name)”")
    }
    func voiceUpdate(_ r: AttRecord, status: String, reply: String) {
        guard let comp = attRecord(r.companyID) else { return }
        var d = r.voice; d.reply = reply; d.handledBy = myName
        attSend([AttItem(id: r.id, kind: "voice", companyID: r.companyID, status: status, data: AttItem.enc(d), by: me)], company: comp.company)
    }

    /// A role given to an iTeam user is an invitation: it starts when they accept (the same accept as joining the company).
    /// "" = accepted (or not an iTeam user), "waiting", "declined".
    func roleState(_ r: CompanyRole, company: String) -> String {
        guard !r.userID.isEmpty, let c = attRecord(company)?.company, !c.isStaff(r.userID) else { return "" }
        guard let m = attAll("member", company: company).first(where: { !$0.deleted && $0.member.userID == r.userID }) else { return "" }
        return m.member.accepted == true ? "" : m.member.accepted == false ? "declined" : "waiting"
    }
    func roleInvite(_ r: CompanyRole, company: AttRecord) {
        guard !r.userID.isEmpty, r.userID != me, !company.company.isStaff(r.userID) else { return }
        if let m = attAll("member", company: company.id).first(where: { !$0.deleted && $0.member.userID == r.userID }) {
            if m.member.accepted != true { attSendInvite(company: company, member: m) }
        } else {
            var d = AttMemberData(); d.userID = r.userID
            let parts = r.name.split(separator: " ", maxSplits: 1).map(String.init)
            d.first = parts.first ?? r.name; d.last = parts.count > 1 ? parts[1] : ""; d.designation = r.title
            attSaveMember(company: company, existing: nil, d)
        }
        if let ct = contact(r.userID), !ct.blocked {
            sendText("🏢 You're invited as \(r.title) in “\(company.company.name)”. Open Attendance and tap Accept to start.", in: directConversation(with: ct))
        }
    }

    func attSendInvite(company: AttRecord, member m: AttRecord) {
        let c = company.company
        guard c.ownerID == me, let ct = contact(m.member.userID), !ct.blocked else { return }
        let holidays = attAll("holiday", company: company.id).filter { $0.status == "approved" && !$0.deleted }.map(AttItem.init)
        let bundle = Self.attForEmployee([AttItem(company)]) + [AttItem(m)] + holidays
        send(.attendance(AttPayload(items: bundle)), in: directConversation(with: ct), loud: true,
             preview: "🏢 \(myName) added you to “\(c.name)” attendance — tap to accept")
    }

    // MARK: Restore after a reinstall
    static let restoreAsk = "🔄 iTeam restore: please send my company data again"

    /// Owner/admin side: someone who reinstalled asked for their company data. Re-sends, for every company I run where they are a member:
    /// the company, their member record, holidays, their days, leaves, changes and roster — and the current key of every
    /// group we share, so group chats and records from the last 45 days open again on their phone.
    @discardableResult
    func attRestore(for user: String, quiet: Bool = false) -> Int {
        guard user != me, let ct = contact(user), !ct.blocked else { return 0 }
        let mineCompanies = ((try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? [])
            .filter { $0.company.isStaff(me) }
        var total = 0
        let dm = directConversation(with: ct)
        for company in mineCompanies {
            let cid = company.id
            let all = (try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.companyID == cid }))) ?? []
            guard let m = all.first(where: { $0.kind == "member" && !$0.deleted && $0.member.userID == user }) else { continue }
            let isAdmin = company.company.isStaff(user)
            if quiet && isAdmin { continue }   // the Web Network sends an owner / admin the whole company itself
            var items: [AttItem] = isAdmin ? [AttItem(company)] : Self.attForEmployee([AttItem(company)])
            for r in all where r.kind != "company" {
                let theirs = r.memberID == m.id || r.id == m.id || (r.kind == "roster" && (r.roster.toUser == user || r.roster.userID == user))
                if isAdmin || theirs || (r.kind == "holiday" && r.status == "approved") { items.append(AttItem(r)) }
            }
            total += items.count
            for batch in Self.attBatches(items) { send(.attendance(AttPayload(items: batch)), in: dm, loud: false) }
        }
        // Group keys: chats and records in shared groups can be read again.
        let groups = ((try? context.fetch(FetchDescriptor<Conversation>())) ?? []).filter { $0.isGroup && !$0.left && $0.isMember(user) }
        for g in groups {
            if let k = E2E.conversationKey(conv: g.id, version: g.keyVersion) { shareKey(k, conv: g.id, version: g.keyVersion, with: [user]) }
        }
        // Everything else we share: chat messages, tasks and module records of our direct chat and shared groups.
        let more = resendShared(to: user)
        // The Web Network answers quietly (no line in the chat) and counts everything it sent.
        if quiet { save(); Task { await sync() }; return total + more.messages + more.records }
        sendText("✅ Sent your data again: \(total) attendance records, \(more.messages) messages, \(more.records) tasks and records, and the keys of \(groups.count) shared group\(groups.count == 1 ? "" : "s"). Photos and files older than 45 days can't be sent again.", in: dm)
        save()
        Task { await sync() }
        return total
    }

    /// Sends one person everything we share again, with the original author and time: the messages, tasks and
    /// module records (legal, khata, procurement, library … every record-style module) of our direct chat and of
    /// every group we are both in. In groups this is honoured only when I am the owner or an admin.
    /// Goes in bundles of about 300 KB so nothing is too big to send.
    @discardableResult
    func resendShared(to user: String, only: Set<String>? = nil, share: Bool = false) -> (messages: Int, records: Int) {
        guard user != me, let ct = contact(user), !ct.blocked else { return (0, 0) }
        var convs = ((try? context.fetch(FetchDescriptor<Conversation>())) ?? []).filter { $0.isGroup && !$0.left && $0.isMember(user) }
        if only == nil { convs.append(directConversation(with: ct)) }
        if let only { convs = convs.filter { only.contains($0.id) } }
        var nMsg = 0, nRec = 0
        for conv in convs {
            let cid = conv.id
            var events: [Event] = []
            let fetched = (try? context.fetch(FetchDescriptor<Message>(predicate: #Predicate { $0.convID == cid && !$0.deleted && !$0.isSystem },
                                                                       sortBy: [SortDescriptor(\.createdAt)]))) ?? []
            let msgs = fetched.filter { !$0.viewOnce && !$0.magicPending && $0.expiresAt == nil && !$0.senderID.isEmpty }
            for m in msgs {
                let p = MessagePayload(id: m.id, text: m.text, replyTo: m.replyToID, attachments: m.attachments, fwd: m.forwarded ? true : nil)
                events.append(Event(id: m.id, conv: cid, from: m.senderID, at: m.createdAt, body: .message(p)))
            }
            nMsg += msgs.count
            let convKey: String? = cid
            let tasks = (try? context.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.convID == convKey && !$0.deleted }))) ?? []
            for t in tasks { events.append(Event(id: UUID().uuidString, conv: cid, from: t.createdBy, at: t.updatedAt, body: .task(t.payload))) }
            let allRecs = (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.convID == cid && !$0.deleted }))) ?? []
            let recs = allRecs.filter { !$0.id.hasPrefix("tlog_") && !$0.ownerID.isEmpty }
            // Parents first, so entries find their matter / customer / book.
            for r in recs.filter({ $0.parentID.isEmpty }) + recs.filter({ !$0.parentID.isEmpty }) {
                events.append(Event(id: UUID().uuidString, conv: cid, from: r.ownerID, at: r.updatedAt, body: .biz(BizPayload(r))))
            }
            nRec += tasks.count + recs.count
            // Bundles by size.
            var batch: [Event] = []
            var size = 0
            for ev in events {
                let n = Packed.encode(ev).count + 50
                if n > 600_000 { continue }                 // one item too big to ever send
                if !batch.isEmpty && (size + n > 300_000 || batch.count >= 200) {
                    _ = send(.replay(ReplayPayload(items: batch, share: share ? true : nil)), convID: cid, recipients: [user], keyVersion: conv.keyVersion, loud: false)
                    batch = []; size = 0
                }
                batch.append(ev); size += n
            }
            if !batch.isEmpty {
                _ = send(.replay(ReplayPayload(items: batch, share: share ? true : nil)), convID: cid, recipients: [user], keyVersion: conv.keyVersion, loud: false)
            }
        }
        return (nMsg, nRec)
    }

    /// A removed record for the same person in this company (the oldest one keeps the most history).
    func attEarlierMember(company: String, userID: String, except: String) -> AttRecord? {
        guard !userID.isEmpty else { return nil }
        return attAll("member", company: company).filter { $0.deleted && $0.member.userID == userID && $0.id != except }
            .sorted { $0.createdAt < $1.createdAt }.first
    }

    /// Owner: joins a person's earlier (removed) record with the new one — the old record comes back, everything recorded on
    /// the new one moves onto it, and the new one is removed. Returns how many records moved.
    @discardableResult
    func attMergeMember(company: AttRecord, old: AttRecord, into new: AttRecord) -> Int {
        guard company.company.ownerID == me else { return 0 }
        let revive = AttItem(id: old.id, kind: "member", companyID: company.id, status: new.status.isEmpty ? "employee" : new.status,
                             deleted: false, data: AttItem.enc(new.member), by: me)
        var moved: [AttItem] = []
        for r in attAllFor(company: company.id) where r.memberID == new.id && r.kind != "member" && !r.deleted {
            var it = AttItem(r); it.memberID = old.id; moved.append(it)
        }
        let gone = AttItem(id: new.id, kind: "member", companyID: company.id, status: new.status, deleted: true, data: new.data, by: me)
        let all = [revive] + moved + [gone]
        for batch in Self.attBatches(all) { attSend(batch, company: company.company, about: new.member.userID) }
        Task { @MainActor in _ = self.attRestore(for: new.member.userID) }
        return moved.count
    }

    /// Every record of a company (any kind).
    func attAllFor(company: String) -> [AttRecord] {
        let cid = company
        return (try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.companyID == cid }))) ?? []
    }

    /// Someone's key changed (reinstall or new phone): if I run a company they belong to, send their company data again
    /// without anyone asking (at most once every 6 hours per person).
    func attAutoRestore(_ user: String) {
        guard !user.isEmpty, user != me else { return }
        let mine = ((try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? [])
            .filter { $0.company.isStaff(me) }
        let isMember = mine.contains { c in attAll("member", company: c.id).contains { !$0.deleted && $0.member.userID == user } }
        guard isMember else { return }
        let k = "autoRestore." + user
        if let t = UserDefaults.standard.object(forKey: k) as? Date, Date.now.timeIntervalSince(t) < 6 * 3600 { return }
        UserDefaults.standard.set(Date.now, forKey: k)
        attRestore(for: user)
    }

    func attRemoveMember(company: AttRecord, _ m: AttRecord) {
        var c = company.company
        if c.admins.contains(m.member.userID) { attSetAdmin(company: company, m, on: false); c = attRecord(company.id)?.company ?? c }
        let item = AttItem(id: m.id, kind: "member", companyID: company.id, status: m.status, deleted: true, data: m.data, by: me)
        attSend([item], company: c, about: m.member.userID)
    }

    /// Owner only. Admins share a group chat with the owner, where all attendance travels.
    func attSetAdmin(company: AttRecord, _ m: AttRecord, on: Bool) {
        var c = company.company
        let user = m.member.userID
        guard c.ownerID == me, !user.isEmpty, let ct = contact(user) else { return }
        if on {
            if !c.admins.contains(user) { c.admins.append(user) }
            if let g = conversation(c.adminConvID), !g.left { addMembers(g, [ct]) }
            else { c.adminConvID = createGroup(title: "\(c.name) · Attendance", members: [ct], avatar: nil).id }
        } else {
            c.admins.removeAll { $0 == user }
            if let g = conversation(c.adminConvID), !g.left { removeMember(g, user) }
        }
        let compItem = AttItem(id: company.id, kind: "company", companyID: company.id, data: AttItem.enc(c), by: me)
        let memItem = AttItem(id: m.id, kind: "member", companyID: company.id, status: on ? "admin" : "employee", data: m.data, by: me)
        // Everyone (employees too, without the secret) learns who the admins are.
        attSaveCompany(company, c)
        attSend([memItem], company: c)
        let dc = directConversation(with: ct)
        if on {
            // Catch the new admin up with everything, in batches.
            let cid = company.id
            let all = ((try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.companyID == cid }))) ?? [])
                .filter { $0.kind != "company" }.map(AttItem.init)
            let ordered = [compItem] + all.filter { $0.kind == "member" } + all.filter { $0.kind != "member" }
            for batch in Self.attBatches(ordered) { send(.attendance(AttPayload(items: batch, bulk: true)), in: dc, loud: false) }
            // 16 Dec 2026: and all the rest of the company's past — finance, stock and procurement, and the history of the
            // groups we are both in — so a new admin starts with everything.
            let u = user
            DispatchQueue.main.asyncAfter(deadline: .now() + 1) { [weak self] in
                guard let self else { return }
                self.webSendCompanyData(to: u, share: true)
                self.resendShared(to: u, share: true)
                Task { await self.sync() }
            }
        } else {
            send(.attendance(AttPayload(items: Self.attForEmployee([compItem, memItem]))), in: dc, loud: false)
        }
    }

    func attAnswerInvite(_ m: AttRecord, accept: Bool) {
        guard let comp = attRecord(m.companyID) else { return }
        var d = m.member
        d.accepted = accept
        // Joining is accepting the company's terms as they stand now.
        if accept { d.termsVer = comp.company.termsVer ?? 1; d.termsAt = .now }
        attSend([AttItem(id: m.id, kind: "member", companyID: m.companyID, status: m.status, data: AttItem.enc(d), by: me)],
                company: comp.company, loud: true, preview: accept ? "✅ \(myName) joined “\(comp.company.name)” attendance" : nil)
    }

    func attTodayEntry(_ member: AttRecord, day: Date = .now) -> AttRecord? {
        let key = Att.key(day), mid = member.id
        return (try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "entry" && $0.memberID == mid && $0.day == key && !$0.deleted })))?.first
    }

    /// A punch selfie made small enough to travel inside the day's record (longest side 1100, about 110 KB at most).
    static func punchSized(_ data: Data) -> Data {
        guard data.count > 110_000, let img = UIImage(data: data) else { return data }
        let side = max(img.size.width, img.size.height) * img.scale
        let k = side > 1100 ? 1100 / side : 1
        let size = CGSize(width: (img.size.width * img.scale * k).rounded(), height: (img.size.height * img.scale * k).rounded())
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = true
        let small = UIGraphicsImageRenderer(size: size, format: fmt).image { _ in img.draw(in: CGRect(origin: .zero, size: size)) }
        var q: CGFloat = 0.6
        var out = small.jpegData(compressionQuality: q) ?? data
        while out.count > 110_000 && q > 0.3 { q -= 0.1; out = small.jpegData(compressionQuality: q) ?? out }
        return out
    }

    /// Punch in, or punch out if already in. Returns what happened for the confirmation.
    @discardableResult
    func attPunch(_ member: AttRecord, company: AttRecord, method: String, photo: Data? = nil,
                  lat: Double? = nil, lon: Double? = nil, distance: Double? = nil, qr: String = "") -> String {
        let c = company.company
        let day = Att.key(.now)
        let existing = attTodayEntry(member)
        var d = existing?.entry ?? AttEntryData()
        var what: String
        // A day's record carries the in-photo and the out-photo: keep each under ~110 KB so the record always fits one message.
        var photo = photo.map(Self.punchSized)
        // Photos as files (the company's owner switched it on): the photo is uploaded once and the record carries only
        // its reference. If preparing the file fails, the photo travels inside the record as before.
        var ref: AttachmentRef? = nil
        var uploads: [String: String] = [:]
        if c.photoFiles == true, let p = photo, let prep = try? Attachments.prepare(p, name: "punch.jpg", mime: "image/jpeg", kind: "image") {
            ref = prep.ref; uploads[prep.upload.0] = prep.upload.1; photo = nil
            PunchPhotos.keep(p, for: prep.ref)
        }
        if d.inAt == nil {
            d.inAt = .now; d.method = method; d.photoIn = photo; d.photoInRef = ref; d.qrIn = qr; d.markedBy = me
            what = "in"
        } else if d.outAt == nil {
            // Out within a minute of in is a second tap, or a second try made while the first was still finding the
            // place: it closed the day at once ("In 08:44 · Out 08:44", 10 Dec 2026) and the Punch out button was gone.
            if let i = d.inAt, Date.now.timeIntervalSince(i) < 60 { return "soon" }
            d.outAt = .now; d.photoOut = photo; d.photoOutRef = ref; d.qrOut = qr
            what = "out"
        } else if member.member.isVisiting {
            // Visiting staff: a new in–out pair, or closing the open one.
            var more = d.more ?? []
            if let last = more.indices.last, more[last].outAt == nil {
                if Date.now.timeIntervalSince(more[last].inAt) < 60 { return "soon" }
                more[last].outAt = .now; more[last].photoOut = photo; more[last].photoOutRef = ref; what = "out"
            }
            else { more.append(AttSession(inAt: .now, photoIn: photo, photoInRef: ref)); what = "in" }
            d.more = more
        } else { return "done" }
        if let lat, let lon { d.lat = lat; d.lon = lon; d.distance = distance }
        let id = existing?.id ?? "atte_\(member.id)_\(day)_\(UUID().uuidString.prefix(6))"
        let item = AttItem(id: id, kind: "entry", companyID: company.id, memberID: member.id, day: day,
                           status: existing?.status ?? "", data: AttItem.enc(d), by: me)
        attSend([item], company: c, about: member.member.userID, uploads: uploads)
        return what
    }

    /// Owner: saves straight away. Admin: becomes a change request for the owner.
    func attSaveEntry(company: AttRecord, member: AttRecord, existing: AttRecord?, day: Date, data: AttEntryData,
                      status: String, delete: Bool = false, reason: String = "") {
        let c = company.company
        let key = Att.key(day)
        if c.ownerID == me {
            var d = data; d.markedBy = d.markedBy.isEmpty ? me : d.markedBy
            if existing == nil && d.method.isEmpty { d.method = "edit" }
            let id = existing?.id ?? "atte_\(member.id)_\(key)_\(UUID().uuidString.prefix(6))"
            attSend([AttItem(id: id, kind: "entry", companyID: company.id, memberID: member.id, day: key, status: status,
                             deleted: delete, data: AttItem.enc(d), by: me)], company: c, about: member.member.userID)
        } else if existing == nil && !delete {
            // A new entry needs no approval.
            var d = data; d.markedBy = me; d.method = "manual"
            attSend([AttItem(id: "atte_\(member.id)_\(key)_\(UUID().uuidString.prefix(6))", kind: "entry", companyID: company.id,
                             memberID: member.id, day: key, status: status, data: AttItem.enc(d), by: me)], company: c, about: member.member.userID)
        } else {
            var ch = AttChangeData()
            ch.entryID = existing?.id ?? ""; ch.proposed = data; ch.proposedStatus = status; ch.reason = reason; ch.deleteEntry = delete
            attSend([AttItem(id: "attx_" + UUID().uuidString, kind: "change", companyID: company.id, memberID: member.id, day: key,
                             status: "pending", data: AttItem.enc(ch), by: me)], company: c, loud: true,
                    preview: "✏️ Change request for \(member.member.name) — \(day.formatted(date: .abbreviated, time: .omitted))")
        }
    }

    func attDecideChange(_ x: AttRecord, approve: Bool, note: String) {
        guard let company = attRecord(x.companyID), let member = attRecord(x.memberID) else { return }
        var ch = x.change
        ch.decidedBy = me; ch.note = note
        attSend([AttItem(id: x.id, kind: "change", companyID: x.companyID, memberID: x.memberID, day: x.day,
                         status: approve ? "approved" : "rejected", data: AttItem.enc(ch), by: me)], company: company.company)
        if approve {
            attSaveEntry(company: company, member: member, existing: ch.entryID.isEmpty ? nil : attRecord(ch.entryID),
                         day: Att.date(x.day), data: ch.proposed, status: ch.proposedStatus, delete: ch.deleteEntry)
        }
    }

    /// Employees apply (pending); the owner or an admin can record a leave straight away.
    @discardableResult
    /// Going out during work hours: reaches the owner and every admin (like leave), who approve or reject.
    func attSaveVisit(company: AttRecord, member: AttRecord, existing: AttRecord?, _ d: AttVisitData, status: String, deleted: Bool = false) {
        let item = AttItem(id: existing?.id ?? "attv_" + UUID().uuidString, kind: "visit", companyID: company.id, memberID: member.id,
                           day: Att.key(d.from), status: status, deleted: deleted, data: AttItem.enc(d), by: existing?.by ?? me)
        let isRequest = status == "pending" && existing == nil
        let who = member.member.name.isEmpty ? myName : member.member.name
        attSend([item], company: company.company, about: member.member.userID, loud: isRequest || (existing?.status == "pending" && status != "pending"),
                preview: isRequest ? "🚗 \(who) asked to visit \(d.place)" : nil)
    }

    func attDecideVisit(_ r: AttRecord, approve: Bool, note: String) {
        guard let company = attRecord(r.companyID), let member = attRecord(r.memberID) else { return }
        var d = r.visit
        d.decidedBy = me; d.note = note
        attSaveVisit(company: company, member: member, existing: r, d, status: approve ? "approved" : "rejected")
    }

    func attSaveLeave(company: AttRecord, member: AttRecord, existing: AttRecord?, _ d: AttLeaveData, status: String,
                      deleted: Bool = false, uploads: [String: String] = [:], newID: String? = nil) -> String {
        let id = existing?.id ?? newID ?? "attl_" + UUID().uuidString
        let item = AttItem(id: id, kind: "leave", companyID: company.id, memberID: member.id, day: Att.key(d.from),
                           status: status, deleted: deleted, data: AttItem.enc(d), by: me)
        let isRequest = status == "pending" && existing == nil
        attSend([item], company: company.company, about: member.member.userID, loud: isRequest || (existing?.status == "pending" && status != "pending"),
                preview: isRequest ? "🌴 \(member.member.name.isEmpty ? myName : member.member.name) applied for leave" : nil, uploads: uploads)
        return id
    }

    /// The roster "cover" made for a leave with a mutual duty swap.
    func leaveSwapCover(_ l: AttRecord) -> AttRecord? {
        let lid = l.id, cid = l.companyID
        return ((try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.companyID == cid && $0.kind == "roster" && !$0.deleted }))) ?? [])
            .first { !lid.isEmpty && $0.roster.leaveID == lid }
    }

    /// Leave applied with a mutual duty swap: the colleague is asked first (a roster handover linked to the leave).
    func leaveAskSwap(company: AttRecord, member: AttRecord, leaveID: String, d: AttLeaveData, toUser: String, toName: String, toMember: String) {
        var r = AttRosterData()
        r.type = "cover"
        r.userID = member.member.userID; r.name = member.member.name.isEmpty ? myName : member.member.name
        r.toUser = toUser; r.toName = toName; r.toMember = toMember
        r.toDay = Att.key(d.to); r.accept = 0; r.leaveID = leaveID
        let days = Att.key(d.from) == Att.key(d.to) ? Att.key(d.from) : Att.key(d.from) + " to " + Att.key(d.to)
        r.notes = "Leave (\(d.type)) \(days) — mutual duty swap. When you accept, the request goes to the admin; when approved, this person's roster work moves to you."
        rosterSave(company: company, memberID: member.id, day: Att.key(d.from), r, loud: true)
    }

    /// Approved leave with an agreed swap: the person's roster work on those days moves to the colleague.
    @discardableResult
    func leaveMoveDuty(_ l: AttRecord, cover: AttRecord) -> Int {
        guard let company = attRecord(l.companyID) else { return 0 }
        let c = cover.roster, d = l.leave
        let target = !c.toMember.isEmpty ? attRecord(c.toMember)
            : attAll("member", company: l.companyID).first { !$0.deleted && $0.member.userID == c.toUser }
        guard let to = target else { return 0 }
        let first = Att.key(d.from), last = Att.key(d.to)
        let fromName = attRecord(l.memberID)?.member.name ?? c.name
        var moved = 0
        for w in attAll("roster", company: l.companyID) where !w.deleted && w.memberID == l.memberID && w.roster.type == "work" && w.day >= first && w.day <= last {
            var n = w.roster
            n.userID = to.member.userID; n.name = to.member.name.isEmpty ? name(of: to.member.userID) : to.member.name
            n.accept = 1; n.done = false
            n.notes = (n.notes.isEmpty ? "" : n.notes + "\n") + "Covering for \(fromName) (leave, mutual swap)"
            rosterSave(company: company, memberID: to.id, day: w.day, n)
            rosterSave(company: company, memberID: w.memberID, day: w.day, existing: w, w.roster, deleted: true)
            moved += 1
        }
        if let g = conversation(company.company.adminConvID) {
            sendText("🤝 \(fromName)'s leave approved — \(moved) roster item\(moved == 1 ? "" : "s") moved to \(n2(to))", in: g)
        }
        return moved
    }
    private func n2(_ m: AttRecord) -> String { m.member.name.isEmpty ? name(of: m.member.userID) : m.member.name }

    func attDecideLeave(_ l: AttRecord, approve: Bool, note: String, paid: Bool) {
        guard let company = attRecord(l.companyID), let member = attRecord(l.memberID) else { return }
        var d = l.leave
        d.decidedBy = me; d.note = note; d.paid = paid
        attSaveLeave(company: company, member: member, existing: l, d, status: approve ? "approved" : "rejected")
        // Mutual duty swap: approved + agreed → the work moves; rejected → the colleague's handover is withdrawn.
        if let cv = leaveSwapCover(l) {
            if approve && cv.status == "accepted" { leaveMoveDuty(l, cover: cv) }
            else if !approve { rosterSave(company: company, memberID: cv.memberID, day: cv.day, existing: cv, cv.roster, deleted: true) }
        }
    }

    /// Owner: approved at once. Admin: waits for the owner.
    func attSaveHoliday(company: AttRecord, existing: AttRecord? = nil, date: Date, name: String, type: String,
                        status: String? = nil, deleted: Bool = false) {
        let c = company.company
        let st = status ?? (c.ownerID == me ? "approved" : "pending")
        let item = AttItem(id: existing?.id ?? "atth_" + UUID().uuidString, kind: "holiday", companyID: company.id, day: Att.key(date),
                           status: st, deleted: deleted, data: AttItem.enc(AttHolidayData(name: name, type: type)), by: me)
        attSend([item], company: c, loud: st == "pending", preview: st == "pending" ? "🎌 Holiday “\(name)” needs your approval" : nil)
        // Approved holidays go to every employee on iTeam.
        if st == "approved" || deleted {
            for m in attAll("member", company: company.id) where !m.deleted && m.member.isUser && !c.isStaff(m.member.userID) {
                guard let ct = contact(m.member.userID), !ct.blocked else { continue }
                send(.attendance(AttPayload(items: [item])), in: directConversation(with: ct), loud: false)
            }
        }
    }

    /// Only the owner deletes; the record stays in the archive.
    func attDelete(_ r: AttRecord) {
        guard let company = attRecord(r.companyID) else { return }
        let user = r.kind == "member" ? r.member.userID : (attRecord(r.memberID)?.member.userID ?? "")
        attSend([AttItem(id: r.id, kind: r.kind, companyID: r.companyID, memberID: r.memberID, day: r.day, status: r.status,
                         deleted: true, data: r.data, by: me)], company: company.company, about: user)
    }
}

// MARK: - Reminders: punch in / punch out on working days

@MainActor
enum AttReminders {
    private struct Plan: Sendable { let id: String; let title: String; let body: String; let weekday: Int; let minute: Int }
    private static var waiting: Task<Void, Never>?
    private static var checkedThisLaunch = false

    /// Asked for after every attendance change and when the switch in Rules changes.
    /// 10 Dec 2026: this used to clear and set all 21 reminders at once, on the screen thread, for EVERY change that
    /// arrived (each call waits for the system's notification service). With some hundreds of punches waiting, that
    /// alone froze the screen for 20–30 s and iOS closed the app. Now the work is done once, two seconds after the
    /// last change, only if the reminders really differ from what is set, and away from the screen thread.
    static func update(_ engine: SyncEngine) {
        waiting?.cancel()
        waiting = Task { @MainActor in
            try? await Task.sleep(for: .seconds(2))
            if Task.isCancelled { return }
            apply(engine)
            rosterPhotos(engine)
        }
    }

    /// A25: with the company's roster photo rule on, a reminder at the start and end of each of my accepted works
    /// (today and tomorrow) to punch in / out with a photo.
    private static func rosterPhotos(_ engine: SyncEngine) {
        guard engine.context != nil else { return }
        let me = engine.me
        let today = Att.key(.now), tomorrow = Att.key(.now.addingTimeInterval(86_400))
        var list: [(String, String, String, Date)] = []
        let comps = ((try? engine.context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? [])
            .filter { $0.company.needsRosterPhotos }
        for comp in comps {
            for r in engine.attAll("roster", company: comp.id) where !r.deleted && (r.day == today || r.day == tomorrow) && r.status == "accepted" {
                let d = r.roster
                guard d.type == "work" || d.type.isEmpty, d.userID == me, d.tag != "Break" else { continue }
                let base = Calendar.current.startOfDay(for: Att.date(r.day))
                if d.inAt == nil { list.append(("rp.in.\(r.id)", "Punch in with a photo", "\(d.title.isEmpty ? d.tag : d.title) · \(comp.company.name)", base.addingTimeInterval(Double(d.start) * 60))) }
                if d.outAt == nil { list.append(("rp.out.\(r.id)", "Punch out with a photo", "\(d.title.isEmpty ? d.tag : d.title) · \(comp.company.name)", base.addingTimeInterval(Double(min(d.end, 1439)) * 60))) }
            }
        }
        let upcoming = list.filter { $0.3 > .now }.prefix(20)
        Task.detached(priority: .utility) {
            let center = UNUserNotificationCenter.current()
            let old = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix("rp.") }
            center.removePendingNotificationRequests(withIdentifiers: old)
            for (id, title, body, at) in upcoming {
                let c = UNMutableNotificationContent(); c.title = title; c.body = body; c.sound = .default; c.userInfo = ["tab": "attendance"]
                let dc = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: at)
                try? await center.add(UNNotificationRequest(identifier: id, content: c, trigger: UNCalendarNotificationTrigger(dateMatching: dc, repeats: false)))
            }
        }
    }

    private static func plans(_ engine: SyncEngine) -> [Plan] {
        guard UserDefaults.standard.object(forKey: "att.remind") as? Bool ?? true, engine.context != nil else { return [] }
        var out: [Plan] = []
        let me = engine.me
        // Owners and admins: an 11 am nudge on working days to see who hasn't punched in.
        let staffOf = ((try? engine.context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? [])
            .filter { $0.company.isStaff(me) }
        if let comp = staffOf.first {
            let c = comp.company
            for wd in 1...7 where !c.weeklyOff.contains(wd) {
                out.append(Plan(id: "att.check.\(wd)", title: "Attendance check",
                                body: staffOf.count > 1 ? "See who hasn't punched in today" : "See who hasn't punched in today at \(c.name)", weekday: wd, minute: 11 * 60))
            }
        }
        let mine = ((try? engine.context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "member" && !$0.deleted }))) ?? [])
            .filter { $0.member.userID == me && $0.member.canPunch }
        guard let m = mine.first, let comp = engine.attRecord(m.companyID), !comp.deleted else { return out }
        let c = comp.company
        guard c.selfPunch else { return out }
        let start = Att.dutyStart(m.member, c), end = Att.dutyEnd(m.member, c)
        for wd in 1...7 where !c.weeklyOff.contains(wd) {
            out.append(Plan(id: "att.in.\(wd)", title: "Time to punch in", body: "\(c.name) · duty \(Att.clock(start))–\(Att.clock(end))", weekday: wd, minute: max(start - 5, 0)))
            out.append(Plan(id: "att.out.\(wd)", title: "Punch out before you leave", body: "\(c.name) · duty \(Att.clock(start))–\(Att.clock(end))", weekday: wd, minute: end))
        }
        return out
    }

    private static func apply(_ engine: SyncEngine) {
        let list = plans(engine)
        let signature = list.map { "\($0.id)|\($0.title)|\($0.body)|\($0.weekday)|\($0.minute)" }.joined(separator: "\n")
        // Same as what is already set: nothing to do (checked for real once per launch, in case iOS lost them).
        if checkedThisLaunch, signature == UserDefaults.standard.string(forKey: "att.remind.set") { return }
        checkedThisLaunch = true
        let ids = (1...7).flatMap { ["att.in.\($0)", "att.out.\($0)", "att.check.\($0)"] }
        Task.detached(priority: .utility) {
            let center = UNUserNotificationCenter.current()
            center.removePendingNotificationRequests(withIdentifiers: ids)
            for p in list {
                let content = UNMutableNotificationContent()
                content.title = p.title
                content.body = p.body
                content.sound = .default
                content.userInfo = ["tab": "attendance"]
                var dc = DateComponents(); dc.weekday = p.weekday; dc.hour = p.minute / 60; dc.minute = p.minute % 60
                try? await center.add(UNNotificationRequest(identifier: p.id, content: content, trigger: UNCalendarNotificationTrigger(dateMatching: dc, repeats: true)))
            }
            UserDefaults.standard.set(signature, forKey: "att.remind.set")
        }
    }
}


// MARK: - Punch photo retention (owner sets days in Punch rules; default 60)
@MainActor
extension SyncEngine {
    /// Rolling clean-up, once a day: removes punch selfies older than the company's limit from this phone.
    func prunePunchPhotos() {
        let key = "att.photoPrune.day"
        let today = Calendar.current.startOfDay(for: .now).timeIntervalSince1970
        guard UserDefaults.standard.double(forKey: key) < today else { return }
        UserDefaults.standard.set(today, forKey: key)
        let companies = (try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" }))) ?? []
        var limit: [String: Int] = [:]
        for c in companies { limit[c.id] = c.company.keepPhotoDays }
        let entries = (try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "entry" }))) ?? []
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"; f.locale = Locale(identifier: "en_US_POSIX")
        var changed = false
        for e in entries {
            guard let d = f.date(from: e.day) else { continue }
            let days = limit[e.companyID] ?? 60
            guard Date.now.timeIntervalSince(d) > Double(days) * 86_400 else { continue }
            var x = e.entry
            let refs = [x.photoInRef, x.photoOutRef].compactMap { $0 } + (x.more ?? []).flatMap { [$0.photoInRef, $0.photoOutRef].compactMap { $0 } }
            guard x.photoIn != nil || x.photoOut != nil || !refs.isEmpty else { continue }
            refs.forEach(PunchPhotos.forget)
            x.photoIn = nil; x.photoOut = nil; x.photoInRef = nil; x.photoOutRef = nil
            if var more = x.more { for i in more.indices { more[i].photoIn = nil; more[i].photoOut = nil; more[i].photoInRef = nil; more[i].photoOutRef = nil }; x.more = more }
            e.entry = x; changed = true
        }
        if changed { try? context.save() }
    }
}


// MARK: - Resign, remove everywhere, archive (company-wide, across modules)
@MainActor
extension SyncEngine {
    /// Company chats that belong to this company in any module (attendance admins' group, CRM groups).
    func companyChats(_ companyID: String) -> [Conversation] {
        var ids: [String] = []
        if let c = attRecord(companyID)?.company, !c.adminConvID.isEmpty { ids.append(c.adminConvID) }
        let groups = (try? context.fetch(FetchDescriptor<CRMGroup>(predicate: #Predicate { $0.companyID == companyID && !$0.deleted }))) ?? []
        ids += groups.map(\.convID).filter { !$0.isEmpty }
        return ids.compactMap { conversation($0) }.filter { !$0.left }
    }

    /// The employee leaves the company: stops attendance and leaves every company chat.
    func attResign(_ m: AttRecord) {
        guard let comp = attRecord(m.companyID) else { return }
        attAnswerInvite(m, accept: false)
        for g in companyChats(comp.id) where g.isMember(me) { leave(g) }
        if let ct = contact(comp.company.ownerID) {
            sendText("👋 I have resigned from “\(comp.company.name)”.", in: directConversation(with: ct))
        }
    }

    /// Owner: removes the person from attendance and from every company chat in every module.
    func attRemoveEverywhere(company: AttRecord, _ m: AttRecord) {
        let user = m.member.userID
        attRemoveMember(company: company, m)
        guard !user.isEmpty else { return }
        for g in companyChats(company.id) where g.isMember(user) && g.ownerID == me { removeMember(g, user) }
    }

    /// Owner: archive (or restore) the company. Nothing is deleted.
    func attArchive(_ company: AttRecord, _ on: Bool) {
        var d = company.company
        d.archived = on ? true : nil
        attSaveCompany(company, d)
    }
}


extension EventApplier {
    /// True when this exact system line is already among the chat's last messages (from the last 12 hours).
    func recentLineExists(_ convID: String, _ text: String) -> Bool {
        let since = Date.now.addingTimeInterval(-12 * 3600)
        var d = FetchDescriptor<Message>(predicate: #Predicate { $0.convID == convID && $0.createdAt > since }, sortBy: [SortDescriptor(\.createdAt, order: .reverse)])
        d.fetchLimit = 40
        return ((try? ctx.fetch(d)) ?? []).contains { $0.isSystem && $0.text == text }
    }
}


// MARK: - Punch photos as files (23 Dec 2026)

/// Where punch photos that arrived as files are kept on this phone: their own folder, which "Clear downloaded files"
/// does not empty (the server keeps a file 45 days; the company may keep punch photos longer). They are removed by
/// the company's "Keep punch photos" limit.
enum PunchPhotos {
    nonisolated static let dir: URL = {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("PunchPhotos", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()
    nonisolated static func url(_ ref: AttachmentRef) -> URL { dir.appendingPathComponent(ref.id + ".jpg") }
    nonisolated static func keep(_ data: Data, for ref: AttachmentRef) {
        try? data.write(to: url(ref), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }
    nonisolated static func forget(_ ref: AttachmentRef) {
        try? FileManager.default.removeItem(at: url(ref)); try? FileManager.default.removeItem(at: Attachments.cacheURL(ref))
    }
    /// The photo, from this phone if it is here, otherwise downloaded once and kept.
    static func data(_ ref: AttachmentRef) async -> Data? {
        if let d = try? Data(contentsOf: url(ref)) { return d }
        guard let u = try? await Attachments.load(ref), let d = try? Data(contentsOf: u) else { return nil }
        keep(d, for: ref)
        try? FileManager.default.removeItem(at: u)      // one copy is enough
        return d
    }

    /// Fetches, a few at a time and never twice at once, the photos of entries that just arrived, so they are on
    /// this phone before the server drops the file.
    @MainActor private static var queue: [AttachmentRef] = []
    @MainActor private static var running = false
    @MainActor static func want(_ d: AttEntryData) {
        let refs = [d.photoInRef, d.photoOutRef].compactMap { $0 } + (d.more ?? []).flatMap { [$0.photoInRef, $0.photoOutRef].compactMap { $0 } }
        let missing = refs.filter { !FileManager.default.fileExists(atPath: url($0).path) && !queue.contains($0) }
        guard !missing.isEmpty else { return }
        queue.append(contentsOf: missing)
        guard !running else { return }
        running = true
        Task(priority: .utility) {
            while let next = await MainActor.run(body: { queue.isEmpty ? nil : queue.removeFirst() }) {
                _ = await data(next)
                try? await Task.sleep(for: .milliseconds(150))
            }
            await MainActor.run { running = false }
        }
    }
}

/// A punch photo wherever it is: inside the record (older punches) or a file (new ones).
struct PunchPhotoImage<Content: View>: View {
    let data: Data?
    let ref: AttachmentRef?
    @ViewBuilder var content: (UIImage) -> Content
    @State private var loaded: UIImage?

    var body: some View {
        Group {
            if let data, let img = UIImage(data: data) { content(img) }
            else if let loaded { content(loaded) }
            else if ref != nil { ProgressView().controlSize(.small) }
        }
        .task(id: ref?.id) {
            guard data == nil, let ref else { return }
            if let d = await PunchPhotos.data(ref) { loaded = UIImage(data: d) }
        }
    }
}
