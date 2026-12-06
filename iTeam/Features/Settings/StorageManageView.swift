import SwiftUI
import SwiftData

/// Settings → Manage storage: see what takes space (and goes into the iCloud backup) and free it.
/// Deleting here removes things from THIS phone (and so from future backups), not from other people's phones.
struct StorageManageView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.modelContext) private var ctx
    @State private var rows: [Row] = []
    @State private var appSupport: Int64 = 0
    @State private var caseFiles: Int64 = 0
    @State private var confirm: Pending?
    @State private var loading = true

    struct Row: Identifiable { let id: String; let title: String; let messages: Int; let media: Int; let bytes: Int }
    struct Pending: Identifiable { let id = UUID(); let row: Row; let mediaOnly: Bool }

    var body: some View {
        List {
            Section {
                if let free = ArchiveWork.freeBytes {
                    LabeledContent("Free on this phone", value: Fmt.bytes(Int(free))).foregroundStyle(free < 2_000_000_000 ? Color.red : Color.primary)
                }
                NavigationLink { ArchiveWorkView() } label: { Label("Archive finished work", systemImage: "archivebox.fill") }
            } footer: {
                Text("Copies the files of finished matters, records and tasks into one archive file, then frees them from this phone. Every record stays as a line; pending work is not touched.")
            }
            Section {
                LabeledContent("iTeam data on this phone", value: Fmt.bytes(Int(appSupport)))
                LabeledContent("Kept documents (case files)", value: Fmt.bytes(Int(caseFiles)))
            } footer: {
                Text("This is what iCloud Backup saves. Photos and videos you open are downloaded separately and can be cleared in Settings → Storage & sync.")
            }
            Section("Chats — biggest first") {
                if loading { ProgressView() }
                ForEach(rows) { r in
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text(r.title).font(.headline).lineLimit(1)
                            Spacer()
                            Text(Fmt.bytes(r.bytes)).font(.subheadline.monospacedDigit()).foregroundStyle(.secondary)
                        }
                        Text("\(r.messages) messages · \(r.media) with photos, videos or files").font(.caption).foregroundStyle(.secondary)
                        HStack {
                            if r.media > 0 {
                                Button("Delete media") { confirm = Pending(row: r, mediaOnly: true) }
                                    .buttonStyle(.bordered).controlSize(.small)
                            }
                            Button("Delete all messages", role: .destructive) { confirm = Pending(row: r, mediaOnly: false) }
                                .buttonStyle(.bordered).controlSize(.small)
                        }
                    }
                    .padding(.vertical, 2)
                }
            }
        }
        .navigationTitle("Manage storage")
        .task { await load() }
        .confirmationDialog(confirm.map { $0.mediaOnly ? "Delete photos, videos and files in “\($0.row.title)”?" : "Delete all messages in “\($0.row.title)”?" } ?? "",
                            isPresented: Binding(get: { confirm != nil }, set: { if !$0 { confirm = nil } }), titleVisibility: .visible) {
            Button("Delete from this phone", role: .destructive) { if let c = confirm { apply(c) } }
        } message: {
            Text("Only on this phone — other people keep their copy. This can't be undone.")
        }
    }

    private func load() async {
        loading = true
        let msgs = (try? ctx.fetch(FetchDescriptor<Message>())) ?? []
        var by: [String: (Int, Int, Int)] = [:]
        for m in msgs {
            var x = by[m.convID] ?? (0, 0, 0)
            x.0 += 1
            if (m.attachmentsData?.count ?? 0) > 0 { x.1 += 1 }
            let att: Int = m.attachmentsData?.count ?? 0
            let rx: Int = m.reactionsData?.count ?? 0
            let txt: Int = m.text.utf8.count
            x.2 += txt + att + rx + 200
            by[m.convID] = x
        }
        rows = by.map { id, v in Row(id: id, title: engine.conversation(id)?.title ?? "Chat", messages: v.0, media: v.1, bytes: v.2) }
            .sorted { $0.bytes > $1.bytes }
        let root = URL.applicationSupportDirectory
        appSupport = await Task.detached { Self.size(root) }.value
        caseFiles = await Task.detached { Self.size(root.appendingPathComponent("CaseFiles")) }.value
        loading = false
    }

    private func apply(_ p: Pending) {
        let id = p.row.id
        let msgs = (try? ctx.fetch(FetchDescriptor<Message>(predicate: #Predicate { $0.convID == id }))) ?? []
        for m in msgs {
            if p.mediaOnly {
                guard (m.attachmentsData?.count ?? 0) > 0 else { continue }
                m.attachmentsData = nil
                if m.text.isEmpty { m.text = "🗑 Media removed from this phone" }
            } else {
                ctx.delete(m)
            }
        }
        try? ctx.save()
        Haptics.success()
        confirm = nil
        Task { await load() }
    }

    nonisolated static func size(_ url: URL) -> Int64 {
        guard let e = FileManager.default.enumerator(at: url, includingPropertiesForKeys: [.fileSizeKey]) else { return 0 }
        var t: Int64 = 0
        for case let u as URL in e { t += Int64((try? u.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) }
        return t
    }
}
