import PDFKit
import SwiftData
import SwiftUI

// MARK: - Whole workflow (PDF)
//
// One PDF for a whole 🔗 Trail: every connected step (meeting → task → legal matter → stock…) with its details,
// entries, money ledger and documents — and then the attached files themselves (PDFs and photos as pages),
// so the whole story can be sent as one file. Same on Android (WorkflowPdf in Trail.kt).

@MainActor
enum WorkflowPDF {
    private static func esc(_ s: String) -> String { PDFMaker.esc(s) }
    private static func row(_ k: String, _ v: String) -> String { v.isEmpty ? "" : "<tr><td class='muted'>\(esc(k))</td><td>\(esc(v))</td></tr>" }
    private static func day(_ d: Date?) -> String { d.map { $0.formatted(date: .abbreviated, time: .omitted) } ?? "" }
    private static func money(_ v: Double) -> String { v == 0 ? "" : "₹" + v.formatted(.number.precision(.fractionLength(0...2))) }

    /// Builds the PDF; attachments that are not on this phone are downloaded first (and listed if they can't be).
    static func make(nodes: [TrailNode], title: String, engine: SyncEngine) async -> URL? {
        var html = "<p class='muted'>\(nodes.count) connected steps: " + nodes.map { esc(RecKey.label($0.id) + " · " + $0.title) }.joined(separator: " → ") + "</p>"
        var files: [(String, AttachmentRef)] = []
        for (i, n) in nodes.enumerated() {
            let (body, refs) = section(n, engine: engine)
            html += "<h2>\(i + 1). \(esc(RecKey.label(n.id))) — \(esc(n.title))</h2>" + body
            files += refs.map { ("\(i + 1). \(n.title)", $0) }
        }
        if !files.isEmpty {
            html += "<h2>Attachments (\(files.count))</h2><table>" + files.enumerated().map { j, f in
                "<tr><td>A-\(j + 1)</td><td>\(esc(f.1.name))</td><td class='muted'>\(esc(f.0))</td></tr>"
            }.joined() + "</table><p class='muted'>PDFs and photos follow as pages after this report.</p>"
        }
        guard let url = PDFMaker.make(title: title.isEmpty ? "Whole workflow" : title, bodyHTML: html,
                                      fileName: "Workflow - " + title, module: "Workflow", icon: "point.3.connected.trianglepath.dotted",
                                      colors: [0x6C3EF4, 0x28BEE6]),
              let doc = PDFDocument(url: url) else { return nil }
        // Append the files themselves.
        for (j, f) in files.enumerated() {
            guard let local = try? await file(f.1) else { continue }
            let mime = f.1.mime.lowercased(), ext = (f.1.name as NSString).pathExtension.lowercased()
            if mime.contains("pdf") || ext == "pdf", let add = PDFDocument(url: local) {
                for p in 0..<add.pageCount { if let pg = add.page(at: p) { doc.insert(pg, at: doc.pageCount) } }
            } else if mime.hasPrefix("image") || ["jpg", "jpeg", "png", "heic", "heif"].contains(ext),
                      let img = UIImage(contentsOfFile: local.path), let pg = imagePage(img, caption: "A-\(j + 1) · \(f.1.name)") {
                doc.insert(pg, at: doc.pageCount)
            }
        }
        return doc.write(to: url) ? url : nil
    }

    private static func file(_ r: AttachmentRef) async throws -> URL {
        if DocStore.isKept(r) { return DocStore.keptURL(r) }
        return try await Attachments.load(r)
    }

    /// A photo on its own A4 page, scaled to fit, with its name underneath.
    private static func imagePage(_ img: UIImage, caption: String) -> PDFPage? {
        let page = CGRect(x: 0, y: 0, width: 595.2, height: 841.8)
        let data = UIGraphicsPDFRenderer(bounds: page).pdfData { ctx in
            ctx.beginPage()
            let box = page.insetBy(dx: 36, dy: 50)
            let s = min(box.width / max(img.size.width, 1), (box.height - 24) / max(img.size.height, 1))
            let w = img.size.width * s, h = img.size.height * s
            img.draw(in: CGRect(x: box.midX - w / 2, y: box.minY, width: w, height: h))
            (caption as NSString).draw(at: CGPoint(x: box.minX, y: box.minY + h + 8),
                                       withAttributes: [.font: UIFont.systemFont(ofSize: 10), .foregroundColor: UIColor.darkGray])
        }
        return PDFDocument(data: data)?.page(at: 0)
    }

    /// Details of one step and the files it holds.
    private static func section(_ n: TrailNode, engine: SyncEngine) -> (String, [AttachmentRef]) {
        let (type, id) = RecKey.parts(n.id)
        guard let ctx = engine.context else { return ("", []) }
        var h = "", refs: [AttachmentRef] = []
        switch type {
        case "task":
            if let t = try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.id == id })).first {
                var x = "<table>"
                x += row("Status", t.status.title)
                x += row("Due", day(t.dueAt))
                let names: [String] = t.assignees.map { engine.name(of: $0) }
                x += row("Assigned to", names.joined(separator: ", "))
                x += row("Created by", engine.name(of: t.createdBy))
                x += row("Created", day(t.createdAt))
                x += row("Completed", day(t.completedAt))
                h += x + "</table>" + PDFMaker.paragraphs(t.notes)
                let tf = (try? ctx.fetch(FetchDescriptor<TaskFile>(predicate: #Predicate { $0.taskID == id && !$0.deleted }))) ?? []
                for f in tf {
                    if let r = f.attachment { refs.append(r) }
                    else if let u = f.url { h += "<p>🔗 \(esc(f.title)): \(esc(u))</p>" }
                }
            }
        case "meeting":
            if let m = try? ctx.fetch(FetchDescriptor<Meeting>(predicate: #Predicate { $0.id == id })).first {
                var x = "<table>"
                x += row("When", m.start.formatted(Date.FormatStyle(date: .abbreviated, time: .shortened)))
                x += row("Where", m.online ? m.link : m.place)
                x += row("Status", m.status.capitalized)
                h += x + "</table>"
                if !m.agenda.isEmpty { h += "<p><b>Agenda</b></p><ol>" + m.agenda.map { "<li>\(esc($0))</li>" }.joined() + "</ol>" }
                if !m.notes.isEmpty { h += "<p><b>Notes</b></p>" + PDFMaker.paragraphs(m.notes) }
                if !m.minutes.isEmpty { h += "<p><b>Minutes</b></p>" + PDFMaker.paragraphs(m.minutes) }
            }
        case "req", "build":
            if let r = engine.bRecord(id) {
                var x = "<table>" + row("Status", r.status)
                for k in r.d.f.keys.sorted() { x += row(k.capitalized, r.f(k)) }
                h += x + "</table>"
                refs += r.d.files
                let kids = engine.bChildren(id)
                if !kids.isEmpty {
                    h += "<p><b>Entries (\(kids.count))</b></p><table>" + kids.sorted { $0.createdAt < $1.createdAt }.map { c in
                        "<tr><td>\(esc(day(c.createdAt)))</td><td>\(esc(c.title))</td><td>\(esc(c.status))</td></tr>"
                    }.joined() + "</table>"
                    for c in kids { refs += c.d.files }
                }
            }
        case "crm", "gym", "event":
            h += "<p class='muted'>\(esc(RecKey.label(n.id))) — open it in iTeam for full details.</p>"
        default:
            if let r = try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == id })).first {
                let spec = BizSpecs.spec(r.module)
                var t = "<table>"
                t += row("Module", spec?.title ?? r.module)
                t += row("Details", r.subtitle)
                t += row("Status", r.status)
                t += row("Date", day(r.date))
                t += row("Due", day(r.due))
                t += row("Amount", money(r.amount))
                t += row("Phone", r.phone)
                let ex: [String: String] = r.extra
                for k in ex.keys.sorted() where !["byName", "fromTitle", "toTitle"].contains(k) { t += row(k.capitalized, ex[k] ?? "") }
                h += t + "</table>" + PDFMaker.paragraphs(r.notes)
                refs += r.files
                let kids = ((try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.parentID == id && !$0.deleted }))) ?? [])
                    .filter { $0.module == r.module }.sorted { ($0.date ?? $0.createdAt) < ($1.date ?? $1.createdAt) }
                if !kids.isEmpty {
                    h += "<p><b>Entries (\(kids.count))</b></p><table>" + kids.map { c in
                        "<tr><td>\(esc(day(c.date ?? c.createdAt)))</td><td>\(esc(c.kind.capitalized))</td><td>\(esc(c.title))</td><td>\(esc(c.status))</td><td>\(esc(money(c.amount)))</td></tr>"
                    }.joined() + "</table>"
                    for c in kids { refs += c.files }
                }
            }
        }
        // Money ledger against this step.
        let key = n.id
        let ledger = ((try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.module == "ledger" && $0.parentID == key && !$0.deleted }))) ?? [])
            .sorted { ($0.date ?? $0.createdAt) < ($1.date ?? $1.createdAt) }
        if !ledger.isEmpty {
            h += "<p><b>Money</b></p><table>" + ledger.map { l in
                "<tr><td>\(esc(day(l.date)))</td><td>\(esc(Ledger.kind(l.kind)?.title ?? l.kind))</td><td>\(esc(money(l.amount)))</td><td>\(esc(l.status))</td></tr>"
            }.joined() + "</table>"
            for l in ledger { refs += l.files }
        }
        // Documents filed on this record (case file).
        let docs = ((try? ctx.fetch(FetchDescriptor<DocItem>(predicate: #Predicate { $0.recordID == id && !$0.deleted }))) ?? [])
            .sorted { $0.sortDate < $1.sortDate }
        if !docs.isEmpty {
            h += "<p><b>Documents (\(docs.count))</b></p><table>" + docs.enumerated().map { i, d in
                "<tr><td>D-\(i + 1)</td><td>\(esc(d.title))</td><td>\(esc(d.folder))</td><td>\(esc(day(d.sortDate)))</td></tr>"
            }.joined() + "</table>"
            refs += docs.compactMap { (d: DocItem) -> AttachmentRef? in d.ref }
        }
        if h.isEmpty { h = "<p class='muted'>Not on this phone.</p>" }
        // Same file attached in two places → once.
        var seen = Set<String>()
        return (h, refs.filter { seen.insert($0.id).inserted })
    }
}
