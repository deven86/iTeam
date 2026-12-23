import UserNotifications
import Foundation
import CloudKit
import CryptoKit
import SwiftUI
import UIKit
import SQLite3

/// iCloud Backup, like WhatsApp: everything iTeam keeps on this device (chats, tasks, module data,
/// photos, settings) is packed into one file, encrypted on the device with a key kept in iCloud
/// Keychain, and saved in the user's own PRIVATE iCloud database (uses their iCloud storage).
/// Restore happens on the next launch, before the database opens.
@MainActor
final class Backup: ObservableObject {
    static let shared = Backup()

    @Published var auto: Bool = UserDefaults.standard.object(forKey: "backup.auto") as? Bool ?? true {
        didSet { UserDefaults.standard.set(auto, forKey: "backup.auto") }
    }
    @Published var busy = false
    @Published var progress: String?
    /// 0…1 while a backup uploads or a restore downloads (nil = no bar).
    @Published var fraction: Double?
    @Published var lastError: String?
    /// The user's own iCloud is full, so backup can't save (chats still send — they use iTeam's space).
    @Published var iCloudFull: Bool = UserDefaults.standard.bool(forKey: "backup.icloudFull") {
        didSet { UserDefaults.standard.set(iCloudFull, forKey: "backup.icloudFull") }
    }
    @Published var lastDate: Date? = UserDefaults.standard.object(forKey: "backup.lastDate") as? Date
    @Published var lastSize: Int64 = Int64(UserDefaults.standard.integer(forKey: "backup.lastSize"))

    private var db: CKDatabase { CKContainer(identifier: CloudService.containerID).privateCloudDatabase }
    private static let keyAccount = "backup.key.v1"
    nonisolated private static let chunk = 4 * 1024 * 1024
    nonisolated private static let skip: Set<String> = ["tts", "RestoreStaging", "BackupWork"]
    /// What goes into the backup: "all" (one full archive every time), "data" (no documents or media at all), or
    /// "smart" (changes only: the data archive every time, each photo / file / voice note uploaded once).
    static var include: String {
        get { UserDefaults.standard.string(forKey: "backup.include") ?? "all" }
        set { UserDefaults.standard.set(newValue, forKey: "backup.include") }
    }
    // 23 Dec 2026: "Attachments" (photos and files received in chats) and "PunchPhotos" added. They used to ride in
    // the data archive, so every "changes only" backup uploaded all of them again; now each goes up once.
    nonisolated private static let mediaFolders: Set<String> = ["CaseFiles", "Media", "Voice", "Wallpapers", "Downloads", "Attachments", "PunchPhotos"]

    static var deviceKind: String { UIDevice.current.userInterfaceIdiom == .pad ? "ipad" : "iphone" }
    private static func recordID(_ kind: String) -> CKRecord.ID { CKRecord.ID(recordName: "backup-\(kind)") }

    /// "Not backed up" warning when auto backup is off or the last one is older than 3 days.
    var needsWarning: Bool {
        guard let lastDate else { return true }
        return Date.now.timeIntervalSince(lastDate) > 3 * 86400
    }

    struct Found: Identifiable {
        let id: String       // device kind
        let date: Date
        let size: Int64
    }

    // MARK: - Key

    private static func key(create: Bool) -> SymmetricKey? {
        if let d = Keychain.get(keyAccount) { return SymmetricKey(data: d) }
        guard create else { return nil }
        let k = SymmetricKey(size: .bits256)
        _ = Keychain.set(k.withUnsafeBytes { Data($0) }, account: keyAccount, sync: true)
        return k
    }

    // MARK: - Back up

    /// A daily backup is wanted now: automatic backup is on, none is running, the last good one is older than 20 hours.
    private var due: Bool {
        guard auto, !busy else { return false }
        if let lastDate, Date.now.timeIntervalSince(lastDate) < 20 * 3600 { return false }
        return true
    }

    /// Called when iTeam opens, when it leaves the screen, and from the kiosk.
    /// It used to start only when the app was LEAVING the screen, with about 30 seconds to work in: a large backup
    /// could never finish, so "last backup" stayed days old (seen 10 Dec 2026: 2.17 GB, 5 days). Now it starts while
    /// iTeam is open, after a short wait so that opening stays quick, and it carries on from where it stopped: a photo
    /// or file that is already in iCloud is never sent again.
    func runIfDue(afterOpening: Bool = false) {
        Task { await sweepLeftovers() }
        guard due else { return }
        // An attempt that didn't finish waits 45 minutes before the next automatic try (it was 6 hours).
        let attemptKey = "backup.lastAttempt"
        if let a = UserDefaults.standard.object(forKey: attemptKey) as? Date, Date.now.timeIntervalSince(a) < 45 * 60 { return }
        // 22 Dec 2026 (his reports: 21 backup starts in a day, none finished; memory 578 MB to 2.6 GB while it ran,
        // "too much CPU", screen freezes, closed by iOS — on Low Power Mode, mobile data, phone warm). The automatic
        // backup no longer starts while the phone is saving power or is hot; the night-time one and "Back up now"
        // are unchanged, and it is tried again the next time iTeam opens.
        let pi = ProcessInfo.processInfo
        if pi.isLowPowerModeEnabled || pi.thermalState == .serious || pi.thermalState == .critical {
            if !Self.skipNoted { Self.skipNoted = true; CrashReporter.shared.crumb("auto backup skipped: \(pi.isLowPowerModeEnabled ? "Low Power Mode" : "phone is hot")") }
            return
        }
        UserDefaults.standard.set(Date.now, forKey: attemptKey)
        CrashReporter.shared.crumb("auto backup start")
        let app = UIApplication.shared
        var task: UIBackgroundTaskIdentifier = .invalid
        task = app.beginBackgroundTask(withName: "iTeam backup") { app.endBackgroundTask(task) }
        Task {
            if afterOpening { try? await Task.sleep(for: .seconds(25)) }
            if due { await backUpNow() }
            app.endBackgroundTask(task)
        }
    }

    /// The system's own background task (see AppDelegate.backupID): minutes of time while the phone is idle, usually at night.
    func runScheduled() async {
        guard due else { return }
        UserDefaults.standard.set(Date.now, forKey: "backup.lastAttempt")
        CrashReporter.shared.crumb("scheduled backup start")
        await backUpNow()
    }

    /// True while iTeam is off the screen. Only then does the packer rest between chunks (iOS stops a background app
    /// that keeps a processor core busy). On the screen it works at full speed: the rest used to be taken always, which
    /// more than doubled the time of every backup.
    nonisolated(unsafe) static var inBackground = false
    /// What the last check found ("3,214 photos and files · 1.9 GB · 12 new"), shown under the progress line.
    @Published var summary: String?
    private func show(_ text: String, _ f: Double?) { progress = text; fraction = f }

    nonisolated(unsafe) static var isRunning = false
    nonisolated(unsafe) private static var skipNoted = false

    func backUpNow() async {
        guard !busy else { return }
        busy = true; lastError = nil; progress = "Getting ready…"; fraction = nil
        Self.isRunning = true
        Self.inBackground = UIApplication.shared.applicationState == .background
        defer { busy = false; progress = nil; fraction = nil; Self.isRunning = false }
        SyncEngine.shared.save()
        do {
            guard let key = Self.key(create: true) else { throw BackupError.noKey }
            let work = FileManager.default.temporaryDirectory.appendingPathComponent("BackupWork", isDirectory: true)
            try? FileManager.default.removeItem(at: work)
            try FileManager.default.createDirectory(at: work, withIntermediateDirectories: true)
            defer { try? FileManager.default.removeItem(at: work) }
            let plain = work.appendingPathComponent("plain.bin")
            let sealed = work.appendingPathComponent("iteam.backup")
            let defaults = Self.exportDefaults()
            let include = Self.include
            // Changes-only backup: new photos, files and voice notes go up first (each one only once); the archive below
            // then holds the data and a list of those files.
            var mediaList: [MediaEntry] = []
            var manifest: Data? = nil
            if include == "smart" {
                mediaList = try await uploadNewMedia(key: key, work: work)
                manifest = try JSONEncoder().encode(mediaList)
            }
            // Every step says what it is doing and how far it is ("Preparing…" used to cover minutes of silent work).
            progress = "Copying the database…"; fraction = nil
            let deviceName = UIDevice.current.userInterfaceIdiom == .pad ? "iPad" : "iPhone"
            let report: @Sendable (String, Double?) -> Void = { text, f in
                Task { @MainActor in if Backup.shared.busy { Backup.shared.progress = text; Backup.shared.fraction = f } }
            }
            try await Task.detached(priority: .utility) {
                // A consistent copy of each database (includes changes still in the -wal file).
                var snaps: [String: URL] = [:]
                let root = URL.applicationSupportDirectory
                for f in (try? FileManager.default.contentsOfDirectory(atPath: root.path)) ?? [] where f.hasSuffix(".store") {
                    let snap = work.appendingPathComponent("snap-" + f)
                    if Self.snapshot(root.appendingPathComponent(f), to: snap) { snaps[f] = snap }
                }
                var shown: Int64 = 0
                try Self.pack(root: root, defaults: defaults, to: plain, snapshots: snaps, skipMedia: include != "all", manifest: manifest, device: deviceName) { n in
                    if n - shown >= 16_000_000 { shown = n; report("Packing · \(Fmt.bytes(Int(n)))", nil) }
                }
                let total = (try? FileManager.default.attributesOfItem(atPath: plain.path)[.size] as? Int64) ?? 0
                shown = 0
                try Self.encrypt(plain, to: sealed, key: key) { n in
                    if n - shown >= 16_000_000 || n >= total {
                        shown = n
                        report("Compressing and locking · \(Fmt.bytes(Int(n))) of \(Fmt.bytes(Int(total)))", total > 0 ? min(1, Double(n) / Double(total)) : nil)
                    }
                }
                try? FileManager.default.removeItem(at: plain)
            }.value
            let size = (try? FileManager.default.attributesOfItem(atPath: sealed.path)[.size] as? Int64) ?? 0
            // Keep it for "Save a copy to Google Drive, OneDrive, Files…": a second name for the same file, which takes no
            // time and no extra space (it used to be a full second copy).
            try? FileManager.default.removeItem(at: Self.exportURL)
            do { try FileManager.default.linkItem(at: sealed, to: Self.exportURL) } catch { try? FileManager.default.copyItem(at: sealed, to: Self.exportURL) }
            // Saved in parts of 20 MB (part 1 in the main record, the rest in their own records), so a restore can
            // stop and continue part by part instead of starting again from zero.
            let kind = Self.deviceKind
            let setID = String(UUID().uuidString.prefix(8))
            progress = "Getting the upload ready…"; fraction = nil
            let partFiles = try await Task.detached(priority: .utility) { try Self.split(sealed, into: work) }.value
            let n = partFiles.count
            // Parts 2…n go up three at a time (they went one after another). Part 1 goes last, in the main record, so a
            // half-sent backup is never taken for a whole one.
            if n > 1 {
                let db = self.db
                var sent = 0, next = 1
                progress = "Uploading · 0 of \(n) parts · \(Fmt.bytes(Int(size)))"; fraction = 0
                try await withThrowingTaskGroup(of: Void.self) { group in
                    while next < min(n, 4) {
                        let url = partFiles[next], pid = Self.partID(kind, setID, next)
                        next += 1
                        group.addTask(priority: .utility) { try await Self.uploadPart(url, id: pid, set: setID, db: db) }
                    }
                    while try await group.next() != nil {
                        sent += 1
                        await self.show("Uploading · \(sent) of \(n) parts · \(Fmt.bytes(Int(size)))", Double(sent) / Double(n))
                        if next < n {
                            let url = partFiles[next], pid = Self.partID(kind, setID, next)
                            next += 1
                            group.addTask(priority: .utility) { try await Self.uploadPart(url, id: pid, set: setID, db: db) }
                        }
                    }
                }
            }
            progress = n > 1 ? "Uploading · part \(n) of \(n)" : "Uploading · \(Fmt.bytes(Int(size)))"
            fraction = n > 1 ? Double(n - 1) / Double(n) : nil
            let id = Self.recordID(kind)
            let record = (try? await db.record(for: id)) ?? CKRecord(recordType: "Backup", recordID: id)
            let oldIndex = Self.index(record["version"] as? String)
            record["archive"] = CKAsset(fileURL: partFiles[0])
            record["device"] = kind
            record["size"] = size
            let ver = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
            record["version"] = n > 1 ? "\(ver) p=\(n) s=\(setID)" : ver
            let (saved, _) = try await db.modifyRecords(saving: [record], deleting: [], savePolicy: .allKeys)
            if case .failure(let e)? = saved[id] { throw e }
            // The previous backup's extra parts are no longer needed.
            if oldIndex.parts > 1, oldIndex.set != setID {
                let old = (1..<oldIndex.parts).map { Self.partID(kind, oldIndex.set, $0) }
                _ = try? await db.modifyRecords(saving: [], deleting: old)
            }
            // Changes-only backup: files deleted on this phone since the last backup leave the cloud copy too.
            if include == "smart" { await forgetRemovedMedia(keeping: mediaList) }
            UserDefaults.standard.removeObject(forKey: "backup.lastSweep")
            await sweepLeftovers(afterBackup: true)
            fraction = nil
            lastDate = .now; lastSize = size
            PrivateServer.shared.afterBackup()      // a copy to the company's private server, once a day
            iCloudFull = false
            UserDefaults.standard.set(lastDate, forKey: "backup.lastDate")
            UserDefaults.standard.set(Int(size), forKey: "backup.lastSize")
        } catch {
            // Stopped because iOS took the background time back: nothing to report, the next run carries on.
            if error is CancellationError || Task.isCancelled || (error as? CKError)?.code == .operationCancelled { return }
            lastError = Self.describe(error)
            if (error as? CKError)?.code == .quotaExceeded { iCloudFull = true; Self.notifyFull() }
        }
    }

    /// How much the last clean-up freed in iCloud (shown on the Backup screen).
    @Published var sweptBytes: Int64 = Int64(UserDefaults.standard.integer(forKey: "backup.sweptBytes"))

    /// 23 Dec 2026 — his iCloud showed 23.7 GB for iTeam while one backup is 2.5 GB. Every backup run uploads its
    /// parts under a new set name, and the parts of the previous set are removed only when a run FINISHES. A run that
    /// was interrupted (21 in one day) left its parts in iCloud for ever. This lists the backup records (names and
    /// sizes only, nothing is downloaded) and removes every part that belongs to no backup in use and is more than a
    /// day old (so a backup still uploading on another device is not touched). At most once a day.
    func sweepLeftovers(afterBackup: Bool = false) async {
        let key = "backup.lastSweep"
        if let t = UserDefaults.standard.object(forKey: key) as? Date, Date.now.timeIntervalSince(t) < 86_400 { return }
        guard afterBackup || !busy else { return }
        UserDefaults.standard.set(Date.now, forKey: key)
        let db = self.db
        var all: [(id: CKRecord.ID, device: String, version: String, size: Int64, made: Date)] = []
        do {
            let q = CKQuery(recordType: "Backup", predicate: NSPredicate(value: true))
            var page = try await db.records(matching: q, desiredKeys: ["device", "version", "size"], resultsLimit: 200)
            while true {
                for (id, r) in page.matchResults {
                    guard case .success(let rec) = r else { continue }
                    all.append((id, rec["device"] as? String ?? "", rec["version"] as? String ?? "", rec["size"] as? Int64 ?? 0, rec.creationDate ?? .now))
                }
                guard let c = page.queryCursor, all.count < 20_000 else { break }
                page = try await db.records(continuingMatchFrom: c, desiredKeys: ["device", "version", "size"], resultsLimit: 200)
            }
        } catch {
            UserDefaults.standard.removeObject(forKey: key)      // try again next time
            return
        }
        // Sets in use: the one each device's backup points to.
        let inUse = Set(all.filter { $0.device != "part" && $0.device != "file" }.map { Self.index($0.version).set }.filter { !$0.isEmpty })
        let dayAgo = Date.now.addingTimeInterval(-86_400)
        let dead = all.filter { $0.device == "part" && !inUse.contains($0.version) && $0.made < dayAgo }
        guard !dead.isEmpty, afterBackup || !busy else { return }
        var freed: Int64 = 0
        for i in stride(from: 0, to: dead.count, by: 100) {
            let slice = Array(dead[i..<min(i + 100, dead.count)])
            if (try? await db.modifyRecords(saving: [], deleting: slice.map(\.id))) != nil { freed += slice.reduce(0) { $0 + $1.size } }
        }
        sweptBytes = freed
        UserDefaults.standard.set(Int(freed), forKey: "backup.sweptBytes")
        CrashReporter.shared.crumb("backup clean-up: \(dead.count) leftover parts, \(Fmt.bytes(Int(freed))) freed in iCloud")
    }

    /// One part of the archive, in its own record.
    nonisolated private static func uploadPart(_ url: URL, id: CKRecord.ID, set: String, db: CKDatabase) async throws {
        let pr = CKRecord(recordType: "Backup", recordID: id)
        pr["archive"] = CKAsset(fileURL: url)
        pr["device"] = "part"
        pr["size"] = Int64((try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? Int64) ?? 0)
        pr["version"] = set
        let r = try await save([pr], db: db)
        if case .failure(let e)? = r[id] { throw e }
        try? FileManager.default.removeItem(at: url)
    }

    /// Saves records (each on its own: one that fails does not undo the others). One more try after a short pause
    /// when the network or iCloud hiccups.
    nonisolated private static func save(_ recs: [CKRecord], db: CKDatabase) async throws -> [CKRecord.ID: Result<CKRecord, Error>] {
        do {
            return try await db.modifyRecords(saving: recs, deleting: [], savePolicy: .allKeys, atomically: false).saveResults
        } catch let e as CKError where [CKError.Code.networkFailure, .networkUnavailable, .serviceUnavailable, .requestRateLimited, .zoneBusy].contains(e.code) {
            try await Task.sleep(for: .seconds(min(30, e.retryAfterSeconds ?? 3)))
            return try await db.modifyRecords(saving: recs, deleting: [], savePolicy: .allKeys, atomically: false).saveResults
        }
    }

    /// One reminder a day while iCloud is full.
    private static func notifyFull() {
        let key = "backup.fullNotified"
        if let last = UserDefaults.standard.object(forKey: key) as? Date, Date.now.timeIntervalSince(last) < 86_400 { return }
        UserDefaults.standard.set(Date.now, forKey: key)
        let c = UNMutableNotificationContent()
        c.title = "iCloud is full — iTeam backup failed"
        c.body = "Your chats are only on this phone. Free up iCloud space or upgrade iCloud+ so they're backed up. Messages still send normally."
        c.sound = .default
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "backup.full", content: c, trigger: nil))
    }

    // MARK: - Restore

    /// Backups saved from this Apple ID (one per iPhone / iPad).
    func available() async -> [Found] {
        let ids = [Self.recordID("iphone"), Self.recordID("ipad")]
        guard let results = try? await db.records(for: ids, desiredKeys: ["size", "device"]) else { return [] }
        return results.compactMap { id, r in
            guard case .success(let rec) = r else { return nil }
            return Found(id: rec["device"] as? String ?? id.recordName,
                         date: rec.modificationDate ?? rec.creationDate ?? .now,
                         size: rec["size"] as? Int64 ?? 0)
        }.sorted { $0.date > $1.date }
    }

    // MARK: Parts

    private func fetch(_ id: CKRecord.ID, keys: [String]) async throws -> CKRecord {
        let r = try await db.records(for: [id], desiredKeys: keys)
        guard let res = r[id] else { throw BackupError.empty }
        return try res.get()
    }

    nonisolated private static let partSize = 20 * 1024 * 1024
    nonisolated private static func partID(_ kind: String, _ set: String, _ i: Int) -> CKRecord.ID { CKRecord.ID(recordName: "backup-\(kind)-\(set)-\(i)") }
    /// "1.0.4 p=12 s=ab12cd34" → 12 parts in set ab12cd34 (older backups: one part).
    nonisolated static func index(_ version: String?) -> (parts: Int, set: String) {
        let v = version ?? ""
        var p = 1, s = ""
        for t in v.split(separator: " ") {
            if t.hasPrefix("p="), let n = Int(t.dropFirst(2)) { p = max(1, n) }
            if t.hasPrefix("s=") { s = String(t.dropFirst(2)) }
        }
        return (s.isEmpty ? 1 : p, s)
    }
    /// Cuts a file into 20 MB part files (part-0, part-1…).
    nonisolated private static func split(_ file: URL, into dir: URL) throws -> [URL] {
        // One part: the file itself goes up (no second copy is written).
        let whole = (try? FileManager.default.attributesOfItem(atPath: file.path)[.size] as? Int64) ?? 0
        if whole > 0, whole <= Int64(partSize) { return [file] }
        let fh = try FileHandle(forReadingFrom: file)
        defer { try? fh.close() }
        var out: [URL] = []
        while true {
            let data = try fh.read(upToCount: partSize) ?? Data()
            if data.isEmpty && !out.isEmpty { break }
            let u = dir.appendingPathComponent("part-\(out.count)")
            try data.write(to: u)
            out.append(u)
            if data.count < partSize { break }
        }
        return out
    }

    /// Folder where downloaded parts are kept until the restore finishes (survives closing the app).
    nonisolated static var downloadDir: URL { URL.libraryDirectory.appendingPathComponent("RestoreDownload", isDirectory: true) }

    /// A restore that stopped part-way: which backup, and how many parts are already on this phone.
    var resumable: (device: String, done: Int, total: Int)? {
        guard let dev = UserDefaults.standard.string(forKey: "restore.resume") else { return nil }
        let total = UserDefaults.standard.integer(forKey: "restore.resumeParts")
        let done = ((try? FileManager.default.contentsOfDirectory(atPath: Self.downloadDir.path)) ?? []).filter { $0.hasPrefix("part-") && !$0.hasSuffix(".tmp") }.count
        return (dev, done, max(total, 1))
    }

    /// Downloads a backup part by part (each part kept as soon as it arrives, so closing the app, locking the phone or
    /// losing the network only pauses it), then decrypts it into a staging folder; it replaces the data on the next launch.
    func prepareRestore(_ found: Found) async -> Bool {
        busy = true; lastError = nil; progress = "Getting backup details…"; fraction = 0
        let app = UIApplication.shared
        app.isIdleTimerDisabled = true   // the screen stays on while the restore screen is open
        var bg: UIBackgroundTaskIdentifier = .invalid
        bg = app.beginBackgroundTask(withName: "iTeam restore") { app.endBackgroundTask(bg) }
        defer {
            busy = false; progress = nil; fraction = nil
            app.isIdleTimerDisabled = false
            app.endBackgroundTask(bg)
        }
        do {
            guard let key = Self.key(create: false) else { throw BackupError.noKey }
            let main = try await fetch(Self.recordID(found.id), keys: ["version", "size"])
            let idx = Self.index(main["version"] as? String)
            let tag = found.id + "|" + (idx.set.isEmpty ? "single" : idx.set)
            let dir = Self.downloadDir
            // A different backup than the one half-downloaded: start clean.
            if UserDefaults.standard.string(forKey: "restore.resumeTag") != tag { try? FileManager.default.removeItem(at: dir) }
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            UserDefaults.standard.set(found.id, forKey: "restore.resume")
            UserDefaults.standard.set(tag, forKey: "restore.resumeTag")
            UserDefaults.standard.set(idx.parts, forKey: "restore.resumeParts")
            let total = max(Int64(1), main["size"] as? Int64 ?? found.size)
            for i in 0..<idx.parts {
                let dst = dir.appendingPathComponent("part-\(i)")
                if FileManager.default.fileExists(atPath: dst.path) { continue }
                let got = min(Int64(i) * Int64(Self.partSize), total)
                progress = "Downloading part \(i + 1) of \(idx.parts) · \(Fmt.bytes(Int(got))) of \(Fmt.bytes(Int(total))) · \(Int(Double(got) / Double(total) * 100))%"
                fraction = Double(i) / Double(idx.parts)
                let rid = i == 0 ? Self.recordID(found.id) : Self.partID(found.id, idx.set, i)
                let rec = try await fetch(rid, keys: ["archive"])
                guard let src = (rec["archive"] as? CKAsset)?.fileURL else { throw BackupError.empty }
                let tmp = dir.appendingPathComponent("part-\(i).tmp")
                try? FileManager.default.removeItem(at: tmp)
                try FileManager.default.copyItem(at: src, to: tmp)
                try FileManager.default.moveItem(at: tmp, to: dst)
            }
            progress = "Decrypting…"; fraction = 1
            let parts = idx.parts
            try await Task.detached(priority: .userInitiated) {
                let joined = dir.appendingPathComponent("all.bin")
                try? FileManager.default.removeItem(at: joined)
                FileManager.default.createFile(atPath: joined.path, contents: nil)
                let out = try FileHandle(forWritingTo: joined)
                for i in 0..<parts {
                    let fh = try FileHandle(forReadingFrom: dir.appendingPathComponent("part-\(i)"))
                    while let d = try fh.read(upToCount: 4 * 1024 * 1024), !d.isEmpty { try out.write(contentsOf: d) }
                    try fh.close()
                }
                try out.close()
                let url = joined
                let work = FileManager.default.temporaryDirectory.appendingPathComponent("restore.bin")
                try? FileManager.default.removeItem(at: work)
                try Self.decrypt(url, to: work, key: key)
                let staging = Self.stagingDir
                try? FileManager.default.removeItem(at: staging)
                try Self.unpack(work, into: staging)
                try? FileManager.default.removeItem(at: work)
                try? FileManager.default.removeItem(at: dir)
            }.value
            for k in ["restore.resume", "restore.resumeTag", "restore.resumeParts"] { UserDefaults.standard.removeObject(forKey: k) }
            UserDefaults.standard.set(true, forKey: "backup.restorePending")
            return true
        } catch {
            lastError = Self.describe(error)
            return false
        }
    }

    /// The last backup, encrypted, ready to save to any cloud from the Files sheet.
    nonisolated static var exportURL: URL {
        URL.cachesDirectory.appendingPathComponent("iTeam-\(deviceKindStatic).itbackup")
    }
    nonisolated static var deviceKindStatic: String { "backup" }

    /// Restore from a backup file the person picked (Google Drive, OneDrive, Files…). Same Apple ID needed (key in iCloud Keychain).
    func prepareRestore(file: URL) async -> Bool {
        busy = true; lastError = nil; progress = "Decrypting…"
        // A file was picked: drop any half-downloaded iCloud restore, so the two can never mix (17 Dec 2026).
        try? FileManager.default.removeItem(at: Self.downloadDir)
        for k in ["restore.resume", "restore.resumeTag", "restore.resumeParts"] { UserDefaults.standard.removeObject(forKey: k) }
        defer { busy = false; progress = nil }
        let access = file.startAccessingSecurityScopedResource()
        defer { if access { file.stopAccessingSecurityScopedResource() } }
        do {
            guard let key = Self.key(create: false) else { throw BackupError.noKey }
            let local = FileManager.default.temporaryDirectory.appendingPathComponent("picked.itbackup")
            try? FileManager.default.removeItem(at: local)
            try FileManager.default.copyItem(at: file, to: local)
            try await Task.detached(priority: .userInitiated) {
                let work = FileManager.default.temporaryDirectory.appendingPathComponent("restore.bin")
                try? FileManager.default.removeItem(at: work)
                try Self.decrypt(local, to: work, key: key)
                let staging = Self.stagingDir
                try? FileManager.default.removeItem(at: staging)
                try Self.unpack(work, into: staging)
                try? FileManager.default.removeItem(at: work)
                try? FileManager.default.removeItem(at: local)
            }.value
            UserDefaults.standard.set(true, forKey: "backup.restorePending")
            return true
        } catch {
            lastError = Self.describe(error)
            return false
        }
    }

    nonisolated static var stagingDir: URL {
        URL.libraryDirectory.appendingPathComponent("RestoreStaging", isDirectory: true)
    }

    /// Called from `iTeamApp.init` before the database opens.
    nonisolated static func applyPendingRestore() {
        let fm = FileManager.default
        let staging = stagingDir
        guard UserDefaults.standard.bool(forKey: "backup.restorePending") else { return }
        guard fm.fileExists(atPath: staging.path) else {
            UserDefaults.standard.set(false, forKey: "backup.restorePending")
            UserDefaults.standard.set("The downloaded backup was gone when iTeam opened again (the iPad may have cleared space). Restore it again.", forKey: "restore.failed")
            return
        }
        UserDefaults.standard.removeObject(forKey: "restore.failed")
        let root = URL.applicationSupportDirectory
        try? fm.createDirectory(at: root, withIntermediateDirectories: true)
        for item in (try? fm.contentsOfDirectory(at: root, includingPropertiesForKeys: nil)) ?? [] {
            try? fm.removeItem(at: item)
        }
        for item in (try? fm.contentsOfDirectory(at: staging, includingPropertiesForKeys: nil)) ?? [] {
            if item.lastPathComponent == "__info.json" {
                if let d = try? Data(contentsOf: item), let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
                    UserDefaults.standard.set(o["date"] as? Double ?? 0, forKey: "restore.backupDate")
                    UserDefaults.standard.set(o["device"] as? String ?? "", forKey: "restore.backupDevice")
                }
                continue
            }
            if item.lastPathComponent == "__defaults.plist" {
                if let d = try? Data(contentsOf: item),
                   let dict = try? PropertyListSerialization.propertyList(from: d, format: nil) as? [String: Any] {
                    for (k, v) in dict where !k.hasPrefix("backup.") { UserDefaults.standard.set(v, forKey: k) }
                }
                continue
            }
            try? fm.moveItem(at: item, to: root.appendingPathComponent(item.lastPathComponent))
        }
        try? fm.removeItem(at: staging)
        // A changes-only backup: the photos and files come down after the app opens (see restoreMediaIfNeeded).
        if fm.fileExists(atPath: root.appendingPathComponent(mediaManifestName).path) { UserDefaults.standard.set(true, forKey: "backup.mediaRestore") }
        UserDefaults.standard.set(false, forKey: "backup.restorePending")
        UserDefaults.standard.set(true, forKey: "backup.restoreOffered")
        // The restore report (17 Dec 2026): shown in Backup once iTeam is open again.
        UserDefaults.standard.set(Date.now.timeIntervalSince1970, forKey: "restore.appliedAt")
        UserDefaults.standard.set(false, forKey: "restore.reportSeen")
        // The backup may be days old: the team's phones fill in what happened since (Deven's Web Network).
        UserDefaults.standard.set(true, forKey: "web.afterRestore")
    }

    // MARK: - Changes-only backup ("smart")
    // Each media file is its own encrypted record, named from its path and size, so it is uploaded once and never again.
    // The data archive carries the list (__media.json). Old full backups still restore exactly as before.

    struct MediaEntry: Codable, Hashable {
        var p: String      // path inside Application Support
        var s: Int64       // size
        var r: String      // record name
        var n: Int         // parts (1 = one record; more for files over 20 MB)
    }
    nonisolated static let mediaManifestName = "__media.json"
    @Published var mediaProgress: String?
    private var mediaBusy = false

    nonisolated private static var mediaStateURL: URL { URL.libraryDirectory.appendingPathComponent("backup-media-state.json") }
    /// Record name → parts, for every file this phone knows is already in iCloud.
    nonisolated private static func loadUploaded() -> [String: Int] {
        (try? JSONDecoder().decode([String: Int].self, from: Data(contentsOf: mediaStateURL))) ?? [:]
    }
    nonisolated private static func saveUploaded(_ s: [String: Int]) {
        if let d = try? JSONEncoder().encode(s) { try? d.write(to: mediaStateURL, options: .atomic) }
    }
    nonisolated private static func mediaIDs(_ r: String, _ n: Int) -> [CKRecord.ID] {
        n <= 1 ? [CKRecord.ID(recordName: r)] : (0..<n).map { CKRecord.ID(recordName: "\(r)-\($0)") }
    }

    nonisolated private static func listMedia(kind: String) -> [MediaEntry] {
        let fm = FileManager.default
        let root = URL.applicationSupportDirectory
        var out: [MediaEntry] = []
        for folder in mediaFolders.sorted() {
            let dir = root.appendingPathComponent(folder, isDirectory: true)
            guard let walker = fm.enumerator(at: dir, includingPropertiesForKeys: [.isRegularFileKey, .fileSizeKey]) else { continue }
            let base = dir.resolvingSymlinksInPath().path
            for case let url as URL in walker {
                guard let v = try? url.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey]), v.isRegularFile == true else { continue }
                let full = url.resolvingSymlinksInPath().path
                guard full.hasPrefix(base + "/") else { continue }
                let rel = folder + "/" + String(full.dropFirst(base.count + 1))
                let size = Int64(v.fileSize ?? 0)
                let digest = SHA256.hash(data: Data("\(rel)|\(size)".utf8)).prefix(16).map { String(format: "%02x", $0) }.joined()
                out.append(MediaEntry(p: rel, s: size, r: "bf-\(kind)-\(digest)", n: 1))
            }
        }
        return out
    }

    /// What one group of files achieved.
    struct MediaBatch {
        var saved: [(r: String, n: Int, bytes: Int64)] = []
        var gone: [String] = []
        var error: Error?
    }

    /// Uploads the files iCloud doesn't have yet and returns the full list for the archive.
    /// Files travel in groups of up to 8 (24 MB), three groups at the same time; one file per request, one after
    /// another (as it was) spent most of its time waiting for iCloud to answer. What has arrived is written down after
    /// every group, so a backup that is interrupted carries on from there.
    private func uploadNewMedia(key: SymmetricKey, work: URL) async throws -> [MediaEntry] {
        let kind = Self.deviceKind
        progress = "Checking photos and files…"; fraction = nil
        var list = await Task.detached(priority: .utility) { Self.listMedia(kind: kind) }.value
        var uploaded = Self.loadUploaded()
        for i in list.indices { if let n = uploaded[list[i].r] { list[i].n = n } }
        let todo = list.indices.filter { uploaded[list[$0].r] == nil }
        let allBytes = list.reduce(Int64(0)) { $0 + $1.s }
        summary = "\(list.count) photos and files · \(Fmt.bytes(Int(allBytes)))" + (todo.isEmpty ? " · all in iCloud already" : " · \(todo.count) new")
        guard !todo.isEmpty else { return list }
        let todoBytes = todo.reduce(Int64(0)) { $0 + list[$1].s }
        var batches: [[Int]] = []
        var cur: [Int] = []
        var curBytes: Int64 = 0
        for i in todo {
            if !cur.isEmpty, cur.count >= 8 || curBytes + list[i].s > 24_000_000 { batches.append(cur); cur = []; curBytes = 0 }
            cur.append(i); curBytes += list[i].s
        }
        if !cur.isEmpty { batches.append(cur) }
        let db = self.db
        var doneFiles = 0
        var doneBytes: Int64 = 0
        var gone: Set<String> = []
        var failure: Error?
        var next = 0
        show("Uploading new photos and files · 0 of \(todo.count) · \(Fmt.bytes(Int(todoBytes)))", 0)
        // Three groups at once on the screen; one at a time off it. Three at once in the background kept more than a
        // whole processor core busy (Apple's "too much CPU" reports, 10 Dec 2026: 90 s of work in 98 s).
        var flying = 0
        await withTaskGroup(of: MediaBatch.self) { group in
            while next < min(Self.inBackground ? 1 : 3, batches.count) {
                let entries = batches[next].map { list[$0] }
                let dir = work.appendingPathComponent("media-\(next)", isDirectory: true)
                next += 1; flying += 1
                group.addTask(priority: .utility) { await Self.uploadBatch(entries, key: key, dir: dir, db: db) }
            }
            while let r = await group.next() {
                flying -= 1
                for f in r.saved { uploaded[f.r] = f.n; doneBytes += f.bytes }
                gone.formUnion(r.gone)
                doneFiles += r.saved.count + r.gone.count
                if let e = r.error, failure == nil { failure = e; group.cancelAll() }
                Self.saveUploaded(uploaded)
                await self.show("Uploading new photos and files · \(doneFiles) of \(todo.count) · \(Fmt.bytes(Int(doneBytes))) of \(Fmt.bytes(Int(todoBytes)))",
                                min(1, Double(doneBytes) / Double(max(todoBytes, 1))))
                while failure == nil, !Task.isCancelled, next < batches.count, flying < (Self.inBackground ? 1 : 3) {
                    let entries = batches[next].map { list[$0] }
                    let dir = work.appendingPathComponent("media-\(next)", isDirectory: true)
                    next += 1; flying += 1
                    group.addTask(priority: .utility) { await Self.uploadBatch(entries, key: key, dir: dir, db: db) }
                }
            }
        }
        for i in list.indices { if let n = uploaded[list[i].r] { list[i].n = n } }
        if let failure { throw failure }
        try Task.checkCancellation()
        return list.filter { !gone.contains($0.r) }
    }

    /// Locks one group of files and sends it. A file that has gone missing or can't be read is left out of this backup.
    nonisolated private static func uploadBatch(_ entries: [MediaEntry], key: SymmetricKey, dir: URL, db: CKDatabase) async -> MediaBatch {
        var out = MediaBatch()
        let fm = FileManager.default
        let root = URL.applicationSupportDirectory
        try? fm.removeItem(at: dir)
        defer { try? fm.removeItem(at: dir) }
        var recs: [CKRecord] = []
        var owner: [CKRecord.ID: Int] = [:]          // record → which file of this group
        var partsOf: [Int: Int] = [:]
        for (k, e) in entries.enumerated() {
            if Task.isCancelled { out.error = CancellationError(); return out }
            let sealed = dir.appendingPathComponent("f\(k).sealed")
            let pdir = dir.appendingPathComponent("p\(k)", isDirectory: true)
            let parts: [URL]
            do {
                try fm.createDirectory(at: pdir, withIntermediateDirectories: true)
                // Photos, PDFs, audio and video are compressed already: the first chunk decides, and such a file is
                // locked as it is instead of being squeezed again for nothing.
                try encrypt(root.appendingPathComponent(e.p), to: sealed, key: key, compress: nil)
                parts = try split(sealed, into: pdir)
            } catch is CancellationError {
                out.error = CancellationError(); return out
            } catch {
                out.gone.append(e.r); continue
            }
            let ids = mediaIDs(e.r, parts.count)
            partsOf[k] = parts.count
            for (j, part) in parts.enumerated() {
                let rec = CKRecord(recordType: "Backup", recordID: ids[j])
                rec["archive"] = CKAsset(fileURL: part)
                rec["device"] = "file"
                rec["size"] = Int64((try? fm.attributesOfItem(atPath: part.path)[.size] as? Int64) ?? 0)
                rec["version"] = String(e.p.suffix(200))
                recs.append(rec)
                owner[ids[j]] = k
            }
        }
        // One request carries up to 8 records / 26 MB (a big file's 20 MB parts go one per request).
        var failed: Set<Int> = []
        var i = 0
        while i < recs.count {
            var j = i
            var bytes: Int64 = 0
            while j < recs.count, j - i < 8 {
                let size = (recs[j]["size"] as? Int64) ?? 0
                if j > i, bytes + size > 26_000_000 { break }
                bytes += size; j += 1
            }
            let slice = Array(recs[i..<j])
            i = j
            do {
                let results = try await save(slice, db: db)
                for rec in slice {
                    switch results[rec.recordID] {
                    case .success(_)?: break
                    case .failure(let e)?:
                        if let k = owner[rec.recordID] { failed.insert(k) }
                        if out.error == nil { out.error = e }
                    case nil:
                        if let k = owner[rec.recordID] { failed.insert(k) }
                    }
                }
            } catch {
                if out.error == nil { out.error = error }
                for rec in slice { if let k = owner[rec.recordID] { failed.insert(k) } }
                for rec in recs[i...] { if let k = owner[rec.recordID] { failed.insert(k) } }
                break
            }
        }
        for (k, e) in entries.enumerated() {
            if let n = partsOf[k], !failed.contains(k) { out.saved.append((r: e.r, n: n, bytes: e.s)) }
        }
        return out
    }

    /// After a good backup: files that are no longer on this phone are removed from iCloud.
    private func forgetRemovedMedia(keeping list: [MediaEntry]) async {
        let keep = Set(list.map(\.r))
        var uploaded = Self.loadUploaded()
        let old = uploaded.filter { !keep.contains($0.key) }
        guard !old.isEmpty else { return }
        let ids = old.flatMap { Self.mediaIDs($0.key, $0.value) }
        for i in stride(from: 0, to: ids.count, by: 200) {
            _ = try? await db.modifyRecords(saving: [], deleting: Array(ids[i..<min(i + 200, ids.count)]))
        }
        for k in old.keys { uploaded[k] = nil }
        Self.saveUploaded(uploaded)
    }

    /// After restoring a changes-only backup: brings the photos, files and voice notes back, a file at a time.
    /// Safe to stop at any moment — files already on the phone are skipped the next time the app opens.
    func restoreMediaIfNeeded() {
        guard UserDefaults.standard.bool(forKey: "backup.mediaRestore"), !mediaBusy else { return }
        let root = URL.applicationSupportDirectory
        guard let data = try? Data(contentsOf: root.appendingPathComponent(Self.mediaManifestName)),
              let list = try? JSONDecoder().decode([MediaEntry].self, from: data),
              let key = Self.key(create: false) else { return }
        mediaBusy = true
        Task {
            defer { mediaBusy = false; mediaProgress = nil }
            let missing = list.filter { !FileManager.default.fileExists(atPath: root.appendingPathComponent($0.p).path) }
            var failed = 0
            for (i, e) in missing.enumerated() {
                mediaProgress = "Getting photos and files back: \(i + 1) of \(missing.count)"
                do { try await fetchMedia(e, key: key, root: root) }
                catch {
                    if let ck = error as? CKError, ck.code == .unknownItem { continue }   // not in iCloud any more: nothing to wait for
                    failed += 1
                    if let ck = error as? CKError, [.networkUnavailable, .networkFailure, .notAuthenticated].contains(ck.code) { break }
                }
            }
            if failed == 0 {
                UserDefaults.standard.set(false, forKey: "backup.mediaRestore")
                // These files are already in iCloud: the next backup must not upload them again.
                var up = Self.loadUploaded()
                for e in list { up[e.r] = e.n }
                Self.saveUploaded(up)
            }
        }
    }

    private func fetchMedia(_ e: MediaEntry, key: SymmetricKey, root: URL) async throws {
        let fm = FileManager.default
        let sealed = fm.temporaryDirectory.appendingPathComponent("media-in.sealed")
        try? fm.removeItem(at: sealed)
        fm.createFile(atPath: sealed.path, contents: nil)
        for id in Self.mediaIDs(e.r, e.n) {
            let rec = try await fetch(id, keys: ["archive"])
            guard let url = (rec["archive"] as? CKAsset)?.fileURL else { throw BackupError.empty }
            let w = try FileHandle(forWritingTo: sealed)
            defer { try? w.close() }
            try w.seekToEnd()
            try w.write(contentsOf: try Data(contentsOf: url, options: .mappedIfSafe))
        }
        let dst = root.appendingPathComponent(e.p)
        try await Task.detached(priority: .utility) {
            let fm = FileManager.default
            let tmp = fm.temporaryDirectory.appendingPathComponent("media-in.plain")
            try? fm.removeItem(at: tmp)
            try Self.decrypt(sealed, to: tmp, key: key)
            try fm.createDirectory(at: dst.deletingLastPathComponent(), withIntermediateDirectories: true)
            try? fm.removeItem(at: dst)
            try fm.moveItem(at: tmp, to: dst)
        }.value
    }

    // MARK: - File format
    // Archive: repeated [u32 path length][path utf8][u64 size][bytes].
    // Encrypted: repeated [u32 sealed length][AES-GCM sealed box of ≤4 MB].

    private static func exportDefaults() -> Data? {
        guard let id = Bundle.main.bundleIdentifier,
              let dict = UserDefaults.standard.persistentDomain(forName: id) else { return nil }
        let clean = dict.filter { PropertyListSerialization.propertyList($0.value, isValidFor: .binary) }
        return try? PropertyListSerialization.data(fromPropertyList: clean, format: .binary, options: 0)
    }

    /// SQLite "VACUUM INTO": a complete, consistent single-file copy while the app keeps using the database.
    nonisolated private static func snapshot(_ db: URL, to dst: URL) -> Bool {
        try? FileManager.default.removeItem(at: dst)
        var h: OpaquePointer?
        guard sqlite3_open_v2(db.path, &h, SQLITE_OPEN_READONLY, nil) == SQLITE_OK else { sqlite3_close(h); return false }
        defer { sqlite3_close(h) }
        sqlite3_busy_timeout(h, 5000)
        let sql = "VACUUM INTO '\(dst.path.replacingOccurrences(of: "'", with: "''"))'"
        return sqlite3_exec(h, sql, nil, nil, nil) == SQLITE_OK && FileManager.default.fileExists(atPath: dst.path)
    }

    nonisolated private static func pack(root: URL, defaults: Data?, to out: URL, snapshots: [String: URL] = [:], skipMedia: Bool = false, manifest: Data? = nil,
                                         device: String = "", onBytes: ((Int64) -> Void)? = nil) throws {
        var packed: Int64 = 0
        let fm = FileManager.default
        fm.createFile(atPath: out.path, contents: nil)
        let h = try FileHandle(forWritingTo: out)
        defer { try? h.close() }
        func write(_ rel: String, size: UInt64, body: (FileHandle) throws -> Void) throws {
            let name = Data(rel.utf8)
            var n = UInt32(name.count).littleEndian
            var s = size.littleEndian
            try h.write(contentsOf: Data(bytes: &n, count: 4))
            try h.write(contentsOf: name)
            try h.write(contentsOf: Data(bytes: &s, count: 8))
            try body(h)
        }
        if let defaults { try write("__defaults.plist", size: UInt64(defaults.count)) { try $0.write(contentsOf: defaults) } }
        if let manifest { try write(mediaManifestName, size: UInt64(manifest.count)) { try $0.write(contentsOf: manifest) } }
        // When and on which device this backup was made: shown after a restore (17 Dec 2026).
        let info = (try? JSONSerialization.data(withJSONObject: ["date": Date.now.timeIntervalSince1970,
                                                                 "device": device])) ?? Data()
        try write("__info.json", size: UInt64(info.count)) { try $0.write(contentsOf: info) }
        let base = root.resolvingSymlinksInPath().path
        guard let walker = fm.enumerator(at: root, includingPropertiesForKeys: [.isRegularFileKey, .fileSizeKey]) else { return }
        for case let url as URL in walker {
            let full = url.resolvingSymlinksInPath().path
            guard full.hasPrefix(base + "/") else { continue }
            let rel = String(full.dropFirst(base.count + 1))
            if rel == mediaManifestName { continue }   // an old list left by a restore; a fresh one is written above
            if let top = rel.split(separator: "/").first, skip.contains(String(top)) || (skipMedia && mediaFolders.contains(String(top))) { walker.skipDescendants(); continue }
            // Databases: pack the clean snapshot and leave out their -wal / -shm side files.
            if let base = snapshots.keys.first(where: { rel == $0 + "-wal" || rel == $0 + "-shm" }), !base.isEmpty { continue }
            let srcURL = snapshots[rel] ?? url
            let v = try srcURL.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey])
            guard v.isRegularFile == true else { continue }
            let src = try FileHandle(forReadingFrom: srcURL)
            defer { try? src.close() }
            try write(rel, size: UInt64(v.fileSize ?? 0)) { dst in
                var left = UInt64(v.fileSize ?? 0)
                // Each chunk in its own autorelease pool: without it every 4 MB chunk stayed in memory until the
                // whole backup ended — the app grew to 3 GB and iOS killed it (dozens of closes a day).
                while left > 0 {
                    let n: Int = try autoreleasepool {
                        guard let d = try src.read(upToCount: Int(min(left, UInt64(chunk)))), !d.isEmpty else { return 0 }
                        try dst.write(contentsOf: d); return d.count
                    }
                    if n == 0 { break }
                    left -= UInt64(n)
                    packed += Int64(n)
                    onBytes?(packed)
                    try Task.checkCancellation()
                }
                // File shrank while copying: pad so the archive stays readable.
                if left > 0 { try dst.write(contentsOf: Data(count: Int(left))) }
            }
        }
    }

    nonisolated private static func unpack(_ file: URL, into dir: URL) throws {
        let fm = FileManager.default
        try fm.createDirectory(at: dir, withIntermediateDirectories: true)
        let h = try FileHandle(forReadingFrom: file)
        defer { try? h.close() }
        while let lenData = try h.read(upToCount: 4), lenData.count == 4 {
            let n = lenData.withUnsafeBytes { $0.loadUnaligned(as: UInt32.self) }.littleEndian
            guard let nameData = try h.read(upToCount: Int(n)), let rel = String(data: nameData, encoding: .utf8),
                  let sizeData = try h.read(upToCount: 8), sizeData.count == 8 else { throw BackupError.damaged }
            guard !rel.contains("..") else { throw BackupError.damaged }
            var left = sizeData.withUnsafeBytes { $0.loadUnaligned(as: UInt64.self) }.littleEndian
            let dst = dir.appendingPathComponent(rel)
            try fm.createDirectory(at: dst.deletingLastPathComponent(), withIntermediateDirectories: true)
            fm.createFile(atPath: dst.path, contents: nil)
            let w = try FileHandle(forWritingTo: dst)
            while left > 0 {
                let n: Int = try autoreleasepool {
                    guard let d = try h.read(upToCount: Int(min(left, UInt64(chunk)))), !d.isEmpty else { return 0 }
                    try w.write(contentsOf: d); return d.count
                }
                if n == 0 { break }
                left -= UInt64(n)
            }
            try w.close()
            if left > 0 { throw BackupError.damaged }
        }
    }

    /// `compress`: true = every chunk LZFSE-compressed ("ITB2", the data archive); false = locked as it is (the first
    /// format, no header); nil = the first chunk decides (media files: a photo or a PDF does not get smaller).
    /// Restore reads both formats, and has since the first version.
    nonisolated private static func encrypt(_ src: URL, to dst: URL, key: SymmetricKey, compress: Bool? = true, onBytes: ((Int64) -> Void)? = nil) throws {
        FileManager.default.createFile(atPath: dst.path, contents: nil)
        let r = try FileHandle(forReadingFrom: src), w = try FileHandle(forWritingTo: dst)
        defer { try? r.close(); try? w.close() }
        var mode = compress
        var done: Int64 = 0
        while try autoreleasepool(invoking: { () throws -> Bool in
            try Task.checkCancellation()
            guard let raw = try r.read(upToCount: chunk), !raw.isEmpty else { return false }
            let began = CFAbsoluteTimeGetCurrent()
            defer {
                // Off the screen only: rest after every chunk, so a big backup never keeps a processor core busy for long
                // (iOS stops a background app that does). On the screen it runs at full speed.
                if inBackground { Thread.sleep(forTimeInterval: min(0.8, (CFAbsoluteTimeGetCurrent() - began) * 1.2)) }
            }
            var d = raw
            if mode != false {
                let squeezed = try? (raw as NSData).compressed(using: .lzfse) as Data
                if mode == nil { mode = (squeezed?.count ?? Int.max) < raw.count / 100 * 95 }
                if mode == true { d = squeezed ?? raw }
            }
            // v2: "ITB2" header, each chunk LZFSE-compressed before encryption (smaller iCloud use).
            if done == 0, mode == true { try w.write(contentsOf: Data("ITB2".utf8)) }
            guard let box = try AES.GCM.seal(d, using: key).combined else { throw BackupError.damaged }
            var n = UInt32(box.count).littleEndian
            try w.write(contentsOf: Data(bytes: &n, count: 4))
            try w.write(contentsOf: box)
            done += Int64(raw.count)
            onBytes?(done)
            return true
        }) {}
    }

    nonisolated private static func decrypt(_ src: URL, to dst: URL, key: SymmetricKey) throws {
        FileManager.default.createFile(atPath: dst.path, contents: nil)
        let r = try FileHandle(forReadingFrom: src), w = try FileHandle(forWritingTo: dst)
        defer { try? r.close(); try? w.close() }
        var first = try r.read(upToCount: 4) ?? Data()
        let v2 = first == Data("ITB2".utf8)
        if v2 { first = try r.read(upToCount: 4) ?? Data() }
        var lenData = first
        while lenData.count == 4 {
            lenData = try autoreleasepool {
                let n = Int(lenData.withUnsafeBytes { $0.loadUnaligned(as: UInt32.self) }.littleEndian)
                guard let box = try r.read(upToCount: n), box.count == n else { throw BackupError.damaged }
                let plain: Data
                do { plain = try AES.GCM.open(AES.GCM.SealedBox(combined: box), using: key) } catch { throw BackupError.wrongKey }
                if v2 {
                    guard let out = try? (plain as NSData).decompressed(using: .lzfse) as Data else { throw BackupError.damaged }
                    try w.write(contentsOf: out)
                } else { try w.write(contentsOf: plain) }
                return try r.read(upToCount: 4) ?? Data()
            }
        }
    }

    enum BackupError: LocalizedError {
        case noKey, empty, damaged, wrongKey
        var errorDescription: String? {
            switch self {
            case .noKey: "The backup key isn't on this device. Turn on iCloud Keychain (Settings → your name → iCloud → Passwords and Keychain) and try again."
            case .empty: "The backup in iCloud is empty."
            case .damaged: "The backup file is damaged."
            case .wrongKey: "This backup was locked with a different key, so it can't be opened here."
            }
        }
    }

    private static func describe(_ error: Error) -> String {
        if let ck = error as? CKError {
            switch ck.code {
            case .quotaExceeded: return "Your iCloud storage is full. Free some space or upgrade iCloud+."
            case .notAuthenticated: return "Sign in to iCloud in iPhone Settings to use backup."
            case .networkUnavailable, .networkFailure: return "No internet connection. Backup will try again later."
            default: return error.cloudMessage
            }
        }
        return error.localizedDescription
    }
}
