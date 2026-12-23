import SwiftUI
import SwiftData
import UniformTypeIdentifiers

/// Settings → Backup.
struct BackupView: View {
    @ObservedObject private var backup = Backup.shared
    @Environment(\.look) private var look
    @State private var found: [Backup.Found] = []
    @State private var restoring: Backup.Found?
    @State private var restartNote = false
    @State private var include = Backup.include
    @State private var pickFile = false
    @State private var shareFile: ShareItems?

    var body: some View {
        Form {
            Section {
                HStack(spacing: 14) {
                    Image(systemName: backup.needsWarning ? "exclamationmark.icloud.fill" : "checkmark.icloud.fill")
                        .font(.largeTitle)
                        .foregroundStyle(backup.needsWarning ? look.warning : look.accent)
                    VStack(alignment: .leading, spacing: 3) {
                        if let d = backup.lastDate {
                            Text("Last backup \(d.formatted(.relative(presentation: .named)))").font(.headline)
                            Text("\(Fmt.bytes(Int(backup.lastSize))) · \(d.formatted(date: .abbreviated, time: .shortened))")
                                .font(.caption).foregroundStyle(look.textSecondary)
                            if backup.sweptBytes > 0 {
                                Text("Leftovers of unfinished backups removed from iCloud: \(Fmt.bytes(Int(backup.sweptBytes)))")
                                    .font(.caption).foregroundStyle(look.textSecondary)
                            }
                        } else {
                            Text("Not backed up yet").font(.headline)
                            Text("If you delete iTeam now, everything on this device is lost.")
                                .font(.caption).foregroundStyle(look.warning)
                        }
                    }
                }
                .padding(.vertical, 4)
                Button {
                    Task { await backup.backUpNow() }
                } label: {
                    HStack {
                        Label("Back up now", systemImage: "arrow.up.to.line.circle")
                        Spacer()
                        if backup.busy { ProgressView() }
                    }
                }
                .disabled(backup.busy)
                if let f = backup.fraction { ProgressView(value: f).tint(look.accent) }
                if let p = backup.progress { Text(LocalizedStringKey(p)).font(.caption).foregroundStyle(look.textSecondary).monospacedDigit() }
                if let m = backup.summary { Text(m).font(.caption2).foregroundStyle(look.textSecondary) }
                if backup.busy {
                    Text("You can keep using iTeam. If the backup is interrupted it carries on from where it stopped.")
                        .font(.caption2).foregroundStyle(look.textSecondary)
                }
                if let e = backup.lastError { Text(e).font(.caption).foregroundStyle(look.warning) }
                if let m = backup.mediaProgress { Label(m, systemImage: "arrow.down.circle").font(.caption) }
                if include == "smart" {
                    Text("Changes only: chats and records go up every time; each photo, file and voice note goes up once. The first backup is full size, later ones are small. After a restore the chats come back first, then photos and files download while you use the app. “Export backup file” then holds chats and data only.")
                        .font(.caption).foregroundStyle(.secondary)
                }
                Toggle("Back up automatically (daily)", isOn: $backup.auto)
                if backup.auto {
                    Text("Starts by itself when you open iTeam, and at night while the phone is idle.")
                        .font(.caption2).foregroundStyle(look.textSecondary)
                }
                Picker("What to back up", selection: $include) {
                    Text("Everything, every time").tag("all")
                    Text("Changes only (new)").tag("smart")
                    Text("Chats & data (no documents/media files)").tag("data")
                }
                .onChange(of: include) { _, v in Backup.include = v }
            } footer: {
                Text("Compressed, then chats, tasks, every module, photos, files and settings are encrypted on this iPhone before upload and saved in your own private iCloud — it uses your iCloud storage. Only your devices, signed in to the same Apple ID with iCloud Keychain on, can open it.")
            }

            Section {
                // 17 Dec 2026: always a fresh backup first. It used to share the last backup made, which could be days old.
                Button {
                    Task { await backup.backUpNow(); if FileManager.default.fileExists(atPath: Backup.exportURL.path) { shareFile = ShareItems(items: [Backup.exportURL]) } }
                } label: { Label("Back up now and save a copy (Google Drive, OneDrive, Files…)", systemImage: "externaldrive.badge.icloud") }
                .disabled(backup.busy)
                Button { pickFile = true } label: { Label("Restore from a backup file", systemImage: "doc.badge.arrow.up") }
            } header: { Text("Google Drive, OneDrive, Dropbox or Files") } footer: {
                Text("The file is compressed and encrypted. It opens only on devices signed in to your Apple ID with iCloud Keychain on.")
            }

            RestoreReport()
            Section("Restore") {
                if let r = backup.resumable, !backup.busy {
                    Button {
                        Task { if await backup.prepareRestore(Backup.Found(id: r.device, date: .now, size: 0)) { restartNote = true } }
                    } label: {
                        Label("Continue restore — \(r.done) of \(r.total) parts already on this phone", systemImage: "arrow.clockwise.circle.fill")
                    }
                }
                if backup.busy, let f = backup.fraction {
                    VStack(alignment: .leading, spacing: 6) {
                        ProgressView(value: f)
                        Text("If it stops (app closed, phone locked, no network), tap Continue restore — it carries on from the same part.").font(.caption2).foregroundStyle(look.textSecondary)
                    }
                }
                if found.isEmpty {
                    Text("No backup found in your iCloud yet.").foregroundStyle(look.textSecondary)
                }
                ForEach(found) { f in
                    Button {
                        restoring = f
                    } label: {
                        LabeledContent(f.id == "ipad" ? "iPad backup" : "iPhone backup",
                                       value: "\(f.date.formatted(date: .abbreviated, time: .shortened)) · \(Fmt.bytes(Int(f.size)))")
                    }
                }
            }
        }
        .lookScreen()
        .navigationTitle("Backup")
        .task { found = await backup.available() }
        .confirmationDialog("Replace everything on this device with this backup?", isPresented: Binding(get: { restoring != nil }, set: { if !$0 { restoring = nil } }), titleVisibility: .visible) {
            Button("Restore", role: .destructive) {
                guard let f = restoring else { return }
                Task { if await backup.prepareRestore(f) { restartNote = true } }
            }
        } message: {
            Text("Anything on this device that isn't in the backup will be removed.")
        }
        .fileImporter(isPresented: $pickFile, allowedContentTypes: [.data, .item]) { r in
            if case .success(let url) = r { Task { if await backup.prepareRestore(file: url) { restartNote = true } } }
        }
        .shareSheet($shareFile)
        .alert("Backup downloaded", isPresented: $restartNote) {
            Button("OK") {}
        } message: {
            Text(RestoreOfferView.restartText)
        }
    }
}

/// Shown once after a fresh install when an iCloud backup exists.
struct RestoreOfferView: View {
    let found: Backup.Found
    @ObservedObject private var backup = Backup.shared
    @Environment(\.dismiss) private var dismiss
    @Environment(\.look) private var look
    @State private var done = false

    static let restartText = "To finish, close iTeam completely (swipe it up from the app switcher) and open it again. Your chats, tasks and modules will be back."

    var body: some View {
        VStack(spacing: 18) {
            Image(systemName: done ? "checkmark.icloud.fill" : "icloud.and.arrow.down.fill")
                .font(.system(size: 56)).foregroundStyle(look.accent)
            Text(done ? "Almost done" : "Restore from iCloud?").font(.title2.bold())
            if done {
                Text(Self.restartText).multilineTextAlignment(.center).foregroundStyle(look.textSecondary)
            } else {
                Text("A backup from your \(found.id == "ipad" ? "iPad" : "iPhone") was found — \(found.date.formatted(date: .abbreviated, time: .shortened)), \(Fmt.bytes(Int(found.size))).")
                    .multilineTextAlignment(.center).foregroundStyle(look.textSecondary)
                if let f = backup.fraction { ProgressView(value: f) }
                if let p = backup.progress { Text(p).font(.caption) }
                if let e = backup.lastError { Text(e).font(.caption).foregroundStyle(look.warning).multilineTextAlignment(.center) }
                Button {
                    Task { done = await backup.prepareRestore(found) }
                } label: {
                    HStack { if backup.busy { ProgressView() }; Text("Restore") }.frame(maxWidth: .infinity)
                }
                .buttonStyle(.glassProminent).disabled(backup.busy)
                Button("Skip — start fresh") { dismiss() }.disabled(backup.busy)
            }
        }
        .padding(28)
        .interactiveDismissDisabled(backup.busy || done)
        .presentationDetents([.medium])
    }
}


/// After a restore (17 Dec 2026): which backup came back, and what this device now holds — so an old or failed restore
/// is obvious at once.
struct RestoreReport: View {
    @EnvironmentObject var engine: SyncEngine
    @AppStorage("restore.reportSeen") private var seen = true
    var body: some View {
        let d = UserDefaults.standard
        let failed = d.string(forKey: "restore.failed")
        let applied = d.double(forKey: "restore.appliedAt")
        if let failed {
            Section("Last restore") { Label(failed, systemImage: "exclamationmark.triangle.fill").foregroundStyle(.orange) }
        } else if applied > 0 {
            let made = d.double(forKey: "restore.backupDate"), dev = d.string(forKey: "restore.backupDevice") ?? ""
            Section {
                Text(made > 0 ? "\(dev.isEmpty ? "Backup" : dev + " backup") made \(Date(timeIntervalSince1970: made).formatted(date: .abbreviated, time: .shortened)), restored \(Date(timeIntervalSince1970: applied).formatted(date: .abbreviated, time: .shortened))."
                                : "Restored \(Date(timeIntervalSince1970: applied).formatted(date: .abbreviated, time: .shortened)) (a backup from an older iTeam: its date is not known).")
                    .font(.subheadline)
                Text(counts()).font(.caption).foregroundStyle(.secondary)
                if !seen { Button("OK") { seen = true } }
            } header: { Text("Last restore") }
        }
    }
    private func counts() -> String {
        guard let c = engine.context else { return "" }
        let msgs = (try? c.fetchCount(FetchDescriptor<Message>())) ?? 0
        let tasks = (try? c.fetchCount(FetchDescriptor<TaskItem>())) ?? 0
        let fin = (try? c.fetchCount(FetchDescriptor<FinRecord>(predicate: #Predicate { !$0.deleted }))) ?? 0
        let build = (try? c.fetchCount(FetchDescriptor<BuildRecord>(predicate: #Predicate { !$0.deleted }))) ?? 0
        let biz = (try? c.fetchCount(FetchDescriptor<BizRecord>(predicate: #Predicate { !$0.deleted }))) ?? 0
        return "On this device now: \(msgs) messages · \(tasks) tasks · \(fin) finance entries · \(build) stock & builder records · \(biz) module records"
    }
}
