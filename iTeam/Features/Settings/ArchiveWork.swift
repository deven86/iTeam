import SwiftUI
import SwiftData
import UIKit
import UserNotifications

// Settings → Manage storage → Archive finished work.
//
// Text records are tiny; photos, videos and PDFs take the space. So finished work is not deleted: its files are copied
// into one archive file (a ZIP with an index PDF) that the person saves outside iTeam, and only after that copy exists
// are the files removed from this phone. Every record stays as a line (title, dates, amounts), so search, reports and
// totals keep working. Work that is pending or in progress is never touched.

/// What was moved out of this phone, so a file that is no longer here can say where it went.
enum ArchiveLog {
    struct Entry: Codable, Identifiable {
        var id: String
        var name: String
        var date: Date
        var items: Int
        var files: Int
        var bytes: Int
        var fileIDs: [String]
    }
    private static let lock = NSLock()
    nonisolated(unsafe) private static var loaded: [Entry]?
    nonisolated(unsafe) private static var index: [String: Int] = [:]
    private static var url: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("archives.json")
    }
    private static func read() -> [Entry] {
        if let loaded { return loaded }
        let list = (try? Data(contentsOf: url)).flatMap { try? JSONDecoder().decode([Entry].self, from: $0) } ?? []
        loaded = list
        index = [:]
        for (i, e) in list.enumerated() { for f in e.fileIDs { index[f] = i } }
        return list
    }
    static func all() -> [Entry] { lock.lock(); defer { lock.unlock() }; return read().sorted { $0.date > $1.date } }
    static func add(_ e: Entry) {
        lock.lock(); defer { lock.unlock() }
        var list = read(); list.append(e)
        loaded = nil
        try? JSONEncoder().encode(list).write(to: url, options: .atomic)
        _ = read()
    }
    /// The archive this file went into (nil = it was never archived).
    static func home(of fileID: String) -> Entry? {
        lock.lock(); defer { lock.unlock() }
        let list = read()
        return index[fileID].flatMap { $0 < list.count ? list[$0] : nil }
    }
}

/// One finished thing that can go into the archive.
struct ArchiveItem: Identifiable {
    let id: String
    let module: String
    let group: String
    let title: String
    let detail: String
    let date: Date
    let refs: [AttachmentRef]
}

@MainActor
enum ArchiveWork {
    /// Free space on this phone (nil if iOS does not say).
    static var freeBytes: Int64? {
        (try? URL(fileURLWithPath: NSHomeDirectory()).resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey]))?.volumeAvailableCapacityForImportantUsage
    }

    /// Bytes this file takes on the phone (downloaded copy + kept case-file copy).
    static func bytesHere(_ ref: AttachmentRef) -> Int {
        [Attachments.cacheURL(ref), DocStore.keptURL(ref)].reduce(0) { sum, u in
            sum + ((try? u.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
        }
    }
    static func localURL(_ ref: AttachmentRef) -> URL? {
        let kept = DocStore.keptURL(ref), cache = Attachments.cacheURL(ref)
        if FileManager.default.fileExists(atPath: kept.path) { return kept }
        if FileManager.default.fileExists(atPath: cache.path) { return cache }
        return nil
    }

    /// Finished work older than `before`. `company`: nil = everything, "" = personal, otherwise that company.
    /// `keep` holds the files that work still in progress also uses: those are never removed.
    static func collect(ctx: ModelContext, company: String?, before: Date) -> (items: [ArchiveItem], keep: Set<String>) {
        var items: [ArchiveItem] = []
        var keep = Set<String>()
        let biz = (try? ctx.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { !$0.deleted }))) ?? []
        let docs = (try? ctx.fetch(FetchDescriptor<DocItem>(predicate: #Predicate { !$0.deleted }))) ?? []
        var docsByRecord: [String: [DocItem]] = [:]
        for d in docs { docsByRecord[d.recordID, default: []].append(d) }
        var kids: [String: [BizRecord]] = [:]
        for r in biz where !r.parentID.isEmpty { kids[r.parentID, default: []].append(r) }
        var takenDocs = Set<String>()

        for spec in BizSpecs.all {
            let tops = biz.filter { $0.module == spec.module && $0.parentID.isEmpty }
            for top in tops {
                let tree = [top] + (kids[top.id] ?? [])
                let last = tree.map(\.updatedAt).max() ?? top.updatedAt
                let kind = spec.kind(top.kind)
                let finished = (kind?.doneStatuses.contains(top.status) ?? false) && last < before
                let inScope = company == nil || (top.extra["company"] ?? "") == company
                let papers = docsByRecord[top.id] ?? []
                if finished && inScope {
                    for r in tree {
                        let label = r.parentID.isEmpty ? (kind?.label ?? spec.title) : (spec.kind(r.kind)?.label ?? r.kind)
                        let bits = [label, r.status, r.amount != 0 ? BizSpecs.money(r.amount) : "", r.subtitle].filter { !$0.isEmpty }
                        items.append(ArchiveItem(id: r.id, module: spec.title, group: top.title, title: r.title.isEmpty ? label : r.title,
                                                 detail: bits.joined(separator: " · "), date: r.date ?? r.updatedAt, refs: r.files))
                    }
                    for d in papers {
                        guard let ref = d.ref else { continue }
                        takenDocs.insert(d.id)
                        items.append(ArchiveItem(id: d.id, module: spec.title, group: top.title, title: d.title.isEmpty ? ref.name : d.title,
                                                 detail: ["Document", d.folder].filter { !$0.isEmpty }.joined(separator: " · "), date: d.sortDate, refs: [ref]))
                    }
                } else {
                    for r in tree { for f in r.files { keep.insert(f.id) } }
                }
            }
        }
        for d in docs where !takenDocs.contains(d.id) { if let ref = d.ref { keep.insert(ref.id) } }

        // Tasks have no company of their own: they come with "Everything" and "Personal".
        let tasks = (try? ctx.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { !$0.deleted }))) ?? []
        let files = (try? ctx.fetch(FetchDescriptor<TaskFile>(predicate: #Predicate { !$0.deleted }))) ?? []
        var filesByTask: [String: [TaskFile]] = [:]
        for f in files { filesByTask[f.taskID, default: []].append(f) }
        for t in tasks {
            let refs = (filesByTask[t.id] ?? []).compactMap(\.attachment)
            let done = t.statusRaw == TaskStatus.done.rawValue && (t.completedAt ?? t.updatedAt) < before
            if done && (company == nil || company == "") {
                items.append(ArchiveItem(id: t.id, module: "Tasks", group: "Done tasks", title: t.title,
                                         detail: "Done" + (t.completedAt.map { " " + $0.formatted(date: .abbreviated, time: .omitted) } ?? ""),
                                         date: t.completedAt ?? t.updatedAt, refs: refs))
            } else {
                for r in refs { keep.insert(r.id) }
            }
        }
        return (items, keep)
    }

    private static func safe(_ s: String) -> String {
        let bad = CharacterSet(charactersIn: "/\\:*?\"<>|\n\r\t")
        let t = s.components(separatedBy: bad).joined(separator: " ").trimmingCharacters(in: .whitespaces)
        return String((t.isEmpty ? "Untitled" : t).prefix(60))
    }

    /// What goes into the archive file, worked out on the screen's thread. The copying and zipping (the slow part) then
    /// runs in the background, so the screen never freezes while a big archive is made.
    struct Plan: Sendable {
        var name: String
        var copies: [(src: URL, path: String)]
        var json: Data
        var indexPDF: URL?
    }

    /// The oldest finished records whose files fit in the room this phone has for making the archive file.
    /// The archive is a second copy of the files until it is saved and they are removed, so on a nearly full phone only a
    /// part fits each time. `budget` nil = no limit. Records come whole (a matter with its hearings and papers).
    static func fit(_ items: [ArchiveItem], keep: Set<String>, budget: Int64?) -> [ArchiveItem] {
        guard let budget else { return items }
        let groups = Dictionary(grouping: items) { $0.module + "|" + $0.group }
        let order = groups.keys.sorted { (groups[$0]?.map(\.date).max() ?? .distantPast) < (groups[$1]?.map(\.date).max() ?? .distantPast) }
        var out: [ArchiveItem] = [], used: Int64 = 0, seen = Set<String>()
        for key in order {
            let list = groups[key] ?? []
            var size: Int64 = 0
            var mine = Set<String>()
            for it in list { for r in it.refs where !seen.contains(r.id) && mine.insert(r.id).inserted { size += Int64(bytesHere(r)) } }
            if used + size > budget { continue }      // too big for now: a smaller, later one may still fit
            used += size; seen.formUnion(mine); out += list
        }
        return out
    }

    /// Room for an archive file right now: free space less a reserve, and less again because saving it into "On My iPhone"
    /// or iCloud Drive makes one more copy on this phone before it leaves.
    static var budget: Int64? {
        guard let free = freeBytes else { return nil }
        return max(0, Int64(Double(free - 250_000_000) * 0.6))
    }

    /// Step 1 of building: the index (PDF + data.json) and the list of files to copy. Returns the files that will go in
    /// (only those may be removed afterwards).
    static func plan(items: [ArchiveItem], name: String) throws -> (plan: Plan, included: [AttachmentRef]) {
        var included: [AttachmentRef] = [], seen = Set<String>(), used = Set<String>(), missing = 0
        var copies: [(src: URL, path: String)] = []
        var rows = "", json: [[String: Any]] = []
        let iso = ISO8601DateFormatter()
        let groups = Dictionary(grouping: items) { $0.module + "|" + $0.group }
        for key in groups.keys.sorted() {
            let list = (groups[key] ?? []).sorted { $0.date < $1.date }
            guard let first = list.first else { continue }
            rows += "<tr><td colspan='4' style='background:#eee'><b>\(PDFMaker.esc(first.module)) — \(PDFMaker.esc(first.group))</b></td></tr>"
            let dir = "Files/\(safe(first.module))/\(safe(first.group))"
            for it in list {
                var names: [String] = []
                for ref in it.refs {
                    guard let src = localURL(ref) else { missing += 1; names.append(ref.name + " (not on this phone)"); continue }
                    if seen.insert(ref.id).inserted {
                        let ext = (ref.name as NSString).pathExtension
                        let file = safe((ref.name as NSString).deletingPathExtension) + (ext.isEmpty ? "" : "." + ext)
                        var path = dir + "/" + file
                        // Two different files with one name: the second carries a piece of its own id.
                        if !used.insert(path.lowercased()).inserted { path = dir + "/" + String(ref.id.prefix(8)) + "-" + file; used.insert(path.lowercased()) }
                        copies.append((src, path)); included.append(ref)
                    }
                    names.append(ref.name)
                }
                rows += "<tr><td>\(it.date.formatted(date: .abbreviated, time: .omitted))</td><td>\(PDFMaker.esc(it.title))</td><td>\(PDFMaker.esc(it.detail))</td><td>\(PDFMaker.esc(names.joined(separator: ", ")))</td></tr>"
                json.append(["id": it.id, "module": it.module, "group": it.group, "title": it.title, "detail": it.detail,
                             "date": iso.string(from: it.date), "files": names])
            }
        }
        let html = "<h2>\(PDFMaker.esc(name))</h2><p>\(items.count) finished items · \(included.count) files"
            + (missing > 0 ? " · \(missing) files were not on this phone and are not inside" : "")
            + " · made \(Date.now.formatted(date: .long, time: .shortened))</p>"
            + "<p>The files are in the folder “Files”, by module and record. Every record itself is still in iTeam.</p>"
            + "<table border='1' cellpadding='5' style='border-collapse:collapse;width:100%'><tr><th>Date</th><th>Item</th><th>Details</th><th>Files</th></tr>\(rows)</table>"
        let pdf = PDFMaker.make(title: name, bodyHTML: html, fileName: "Index", module: "Archive", icon: "archivebox.fill", colors: [0x355C7D, 0x6C5B7B])
        let data = try JSONSerialization.data(withJSONObject: json, options: [.prettyPrinted])
        return (Plan(name: name, copies: copies, json: data, indexPDF: pdf), included)
    }

    /// Step 2 of building, safe to run off the screen's thread: copies the files into a folder and zips it.
    nonisolated static func write(_ plan: Plan) throws -> URL {
        let fm = FileManager.default
        let root = fm.temporaryDirectory.appendingPathComponent("archive-\(UUID().uuidString)", isDirectory: true)
        let folder = root.appendingPathComponent(plan.name, isDirectory: true)
        do {
            try fm.createDirectory(at: folder, withIntermediateDirectories: true)
            for c in plan.copies {
                let dest = folder.appendingPathComponent(c.path)
                try fm.createDirectory(at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
                try fm.copyItem(at: c.src, to: dest)
            }
            if let pdf = plan.indexPDF { try? fm.copyItem(at: pdf, to: folder.appendingPathComponent("Index.pdf")) }
            try plan.json.write(to: folder.appendingPathComponent("data.json"))

            // iOS makes a ZIP of a folder when it is read "for uploading".
            var zip: URL?, failure: Error?
            var coordError: NSError?
            NSFileCoordinator().coordinate(readingItemAt: folder, options: [.forUploading], error: &coordError) { tmp in
                let out = root.appendingPathComponent(plan.name + ".zip")
                do { try fm.copyItem(at: tmp, to: out); zip = out } catch { failure = error }
            }
            if let e = failure ?? coordError { throw e }
            guard let zip else { throw Attachments.Failure.unreadable }
            try? fm.removeItem(at: folder)
            return zip
        } catch {
            try? fm.removeItem(at: root)        // never leave a half-made archive taking space
            throw error
        }
    }

    /// Both steps in one go (small archives, tests).
    static func build(items: [ArchiveItem], name: String) throws -> (zip: URL, included: [AttachmentRef]) {
        let p = try plan(items: items, name: name)
        return (try write(p.plan), p.included)
    }

    /// The archive file is a full second copy: once it is saved elsewhere (or given up) the working copy must go,
    /// or nothing is freed. Also clears any left behind by an earlier visit.
    nonisolated static func cleanWorkingCopies() {
        let fm = FileManager.default
        for u in (try? fm.contentsOfDirectory(at: fm.temporaryDirectory, includingPropertiesForKeys: nil)) ?? [] where u.lastPathComponent.hasPrefix("archive-") {
            try? fm.removeItem(at: u)
        }
    }

    /// Removes the copies of these files from this phone (never a file that unfinished work also uses).
    static func free(_ refs: [AttachmentRef], keep: Set<String>) -> Int {
        var freed = 0
        for ref in refs where !keep.contains(ref.id) {
            freed += bytesHere(ref)
            try? FileManager.default.removeItem(at: Attachments.cacheURL(ref))
            try? FileManager.default.removeItem(at: DocStore.keptURL(ref))
        }
        return freed
    }

    /// A gentle notice when the phone is nearly full (at most once in three days).
    static func warnIfLow() {
        guard let free = freeBytes, free < 1_500_000_000 else { return }
        let last = UserDefaults.standard.double(forKey: "storage.lowNotified")
        guard Date.now.timeIntervalSince1970 - last > 3 * 86400 else { return }
        UserDefaults.standard.set(Date.now.timeIntervalSince1970, forKey: "storage.lowNotified")
        let c = UNMutableNotificationContent()
        c.title = "This phone is almost full"
        c.body = "Only \(Fmt.bytes(Int(free))) left. In iTeam: Settings → Manage storage → Archive finished work frees space and keeps every record."
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "storage.low", content: c, trigger: nil))
    }
}

/// Lets the person choose where the archive file is saved (Files, iCloud Drive, a USB drive…).
private struct ArchiveSaver: UIViewControllerRepresentable {
    let url: URL
    let done: (URL?) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(done: done) }
    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        let p = UIDocumentPickerViewController(forExporting: [url], asCopy: true)
        p.delegate = context.coordinator
        return p
    }
    func updateUIViewController(_ vc: UIDocumentPickerViewController, context: Context) {}
    final class Coordinator: NSObject, UIDocumentPickerDelegate {
        let done: (URL?) -> Void
        init(done: @escaping (URL?) -> Void) { self.done = done }
        func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) { done(urls.first) }
        func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) { done(nil) }
    }
}

struct ArchiveWorkView: View {
    @EnvironmentObject var engine: SyncEngine
    @State private var scope = "*"          // "*" everything · "" personal · company id
    @State private var months = 3
    @State private var items: [ArchiveItem] = []
    /// The part of `items` that goes into the archive file this time (all of it unless the phone is too full).
    @State private var batch: [ArchiveItem] = []
    @State private var keep = Set<String>()
    @State private var bytes = 0
    @State private var loading = true
    @State private var working = false
    @State private var zip: URL?
    @State private var included: [AttachmentRef] = []
    @State private var saving = false
    @State private var savedName: String?
    @State private var confirmFree = false
    @State private var note: String?
    @State private var problem: String?
    @State private var past: [ArchiveLog.Entry] = []
    @State private var companies: [(id: String, name: String)] = []

    private var cutoff: Date { months == 0 ? .now : Calendar.current.date(byAdding: .month, value: -months, to: .now) ?? .now }
    private var summary: [(module: String, count: Int, files: Int)] {
        Dictionary(grouping: items, by: \.module).map { ($0.key, $0.value.count, $0.value.reduce(0) { $0 + $1.refs.count }) }.sorted { $0.module < $1.module }
    }
    private var archiveName: String { "iTeam Archive " + Date.now.formatted(.iso8601.year().month().day()) }

    var body: some View {
        List {
            Section {
                if let free = ArchiveWork.freeBytes {
                    LabeledContent("Free on this phone", value: Fmt.bytes(Int(free)))
                        .foregroundStyle(free < 2_000_000_000 ? Color.red : Color.primary)
                }
            } footer: {
                Text("Photos, videos and PDFs take the space — the records themselves are tiny. Finished work is copied into one archive file that you save outside iTeam. Only then are its files removed from this phone. Every record stays as a line, so search, reports and totals keep working. Pending work is never touched.")
            }
            Section("What to archive") {
                Picker("From", selection: $scope) {
                    Text("Everything").tag("*")
                    Text("Personal").tag("")
                    ForEach(companies, id: \.id) { Text($0.name).tag($0.id) }
                }
                Picker("Finished", selection: $months) {
                    Text("Any time").tag(0); Text("Over 1 month ago").tag(1); Text("Over 3 months ago").tag(3)
                    Text("Over 6 months ago").tag(6); Text("Over 1 year ago").tag(12)
                }
            }
            Section("Finished work found") {
                if loading { ProgressView() }
                else if items.isEmpty { Text("Nothing finished in this period. Disposed matters, closed records and done tasks appear here.").foregroundStyle(.secondary) }
                ForEach(summary, id: \.module) { s in
                    LabeledContent(s.module, value: "\(s.count) items · \(s.files) files")
                }
                if !items.isEmpty { LabeledContent("Their files on this phone", value: Fmt.bytes(bytes)).fontWeight(.semibold) }
                if !items.isEmpty && batch.isEmpty {
                    Text("This phone is too full to make even a small archive file. First free some space (clear downloaded files in Manage storage, or delete a few videos), then come back.")
                        .font(.footnote).foregroundStyle(.orange)
                } else if batch.count < items.count {
                    (Text("The phone is nearly full, so the archive is made in parts: the oldest items go in this time. Save it, remove those files, then make the next one.")
                     + Text(verbatim: " (\(batch.count) / \(items.count))"))
                        .font(.footnote).foregroundStyle(.orange)
                }
            }
            if !batch.isEmpty {
                Section {
                    Button {
                        make()
                    } label: {
                        HStack {
                            Label(working ? "Making the archive…" : "1 · Make the archive file and save it", systemImage: "archivebox.fill")
                            if working { Spacer(); ProgressView() }
                        }
                    }
                    .disabled(working)
                    if let savedName {
                        Label("Saved: \(savedName)", systemImage: "checkmark.seal.fill").foregroundStyle(.green)
                        Button(role: .destructive) { confirmFree = true } label: {
                            Label("2 · Remove these files from this phone", systemImage: "trash")
                        }
                    }
                } footer: {
                    Text("Step 2 appears only after the archive file is saved. Keep that file safe (computer, pen drive, iCloud Drive): iCloud keeps a shared file for \(FileKeep.days) days only, so after that the archive is the only place to open these files.")
                }
            }
            if let note { Section { Text(note).foregroundStyle(.green) } }
            if !past.isEmpty {
                Section("Archives made on this phone") {
                    ForEach(past) { e in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(e.name).font(.subheadline.weight(.semibold))
                            Text("\(e.date.formatted(date: .abbreviated, time: .shortened)) · \(e.items) items · \(e.files) files · \(Fmt.bytes(e.bytes)) freed").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
        .lookScreen()
        .navigationTitle("Archive finished work")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: scope + "|\(months)") { load() }
        .sheet(isPresented: $saving, onDismiss: { if zip != nil { saved(nil) } }) {      // swiped away = not saved
            if let zip { ArchiveSaver(url: zip) { dest in saving = false; saved(dest) } }
        }
        .onDisappear { if !saving && !working { ArchiveWork.cleanWorkingCopies() } }
        .confirmationDialog("Remove \(included.filter { !keep.contains($0.id) }.count) files (\(Fmt.bytes(bytes))) from this phone?", isPresented: $confirmFree, titleVisibility: .visible) {
            Button("Remove from this phone", role: .destructive) { free() }
        } message: {
            Text("They stay in the archive “\(savedName ?? archiveName)”. The records stay in iTeam. Other people keep their own copies. This can't be undone on this phone.")
        }
        .alert(problem ?? "", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) { Button("OK") {} }
    }

    private func load() {
        loading = true
        companies = engine.crmCompanies()
        past = ArchiveLog.all()
        guard let ctx = engine.context else { loading = false; return }
        // An archive file left from an earlier visit is a full second copy of those files: clear it before measuring.
        ArchiveWork.cleanWorkingCopies()
        let found = ArchiveWork.collect(ctx: ctx, company: scope == "*" ? nil : scope, before: cutoff)
        items = found.items; keep = found.keep
        batch = ArchiveWork.fit(found.items, keep: found.keep, budget: ArchiveWork.budget)
        var seen = Set<String>(), total = 0
        for it in batch { for r in it.refs where !found.keep.contains(r.id) && seen.insert(r.id).inserted { total += ArchiveWork.bytesHere(r) } }
        bytes = total
        zip = nil; included = []; savedName = nil
        loading = false
    }

    private func make() {
        working = true; note = nil
        let chosen = batch, name = archiveName
        Task {
            do {
                // The index is made here; copying and zipping (slow for big files) run in the background.
                let p = try ArchiveWork.plan(items: chosen, name: name)
                let plan = p.plan
                let url = try await Task.detached(priority: .userInitiated) { try ArchiveWork.write(plan) }.value
                zip = url; included = p.included
                working = false
                saving = true
            } catch {
                working = false
                problem = "The archive could not be made: \(error.localizedDescription)"
            }
        }
    }

    private func saved(_ dest: URL?) {
        // Saved or given up: the working copy has done its job. Keeping it would hold the very space being freed.
        zip = nil
        ArchiveWork.cleanWorkingCopies()
        guard let dest else { included = []; problem = "The archive was not saved, so nothing was removed."; return }
        savedName = dest.lastPathComponent
        Haptics.success()
    }

    private func free() {
        let freed = ArchiveWork.free(included, keep: keep)
        ArchiveLog.add(.init(id: UUID().uuidString, name: savedName ?? archiveName, date: .now, items: batch.count,
                             files: included.filter { !keep.contains($0.id) }.count, bytes: freed, fileIDs: included.filter { !keep.contains($0.id) }.map(\.id)))
        note = "Freed \(Fmt.bytes(freed)). The records are still here; their files are in “\(savedName ?? archiveName)”."
        Haptics.success()
        load()
    }
}
