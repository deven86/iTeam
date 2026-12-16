import SwiftUI

// MARK: - Private server & Vault phone (11 Dec 2026)
// A company can keep its encrypted backups on its own server (any server running the iTeam relay), or on iTeam's
// server for the owner's own companies. The phone keeps the server line in the Keychain and never sends it anywhere else.
// Line format: iteam-vault:<host>/<vault id>#<access key>
// What goes up is the same encrypted backup as Settings → Backup (locked with the key in your iCloud Keychain),
// so the server only ever holds locked files.

struct VaultLine: Equatable {
    var host: URL
    var id: String
    var access: String

    init?(_ text: String) {
        var s = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard s.hasPrefix("iteam-vault:") else { return nil }
        s.removeFirst("iteam-vault:".count)
        guard let hash = s.firstIndex(of: "#") else { return nil }
        let access = String(s[s.index(after: hash)...]).split(separator: ".").first.map(String.init) ?? ""
        let left = String(s[..<hash])
        guard let slash = left.lastIndex(of: "/") else { return nil }
        let id = String(left[left.index(after: slash)...])
        var host = String(left[..<slash])
        if !host.hasPrefix("http") { host = "https://" + host }
        guard let u = URL(string: host), !id.isEmpty, access.count >= 16 else { return nil }
        self.host = u; self.id = id; self.access = access
    }
    init(host: URL, id: String, access: String) { self.host = host; self.id = id; self.access = access }
    var text: String { "iteam-vault:\(host.host() ?? host.absoluteString)/\(id)#\(access)" }
}

@MainActor
final class PrivateServer: ObservableObject {
    static let shared = PrivateServer()
    struct File: Identifiable { let name: String; let size: Int64; let at: Date; var id: String { name } }

    @Published var line: VaultLine? = VaultLine(KeychainStore.get("vault.line"))
    @Published var status: String?
    @Published var used: Int64 = 0
    @Published var quota: Int64 = 0
    @Published var files: [File] = []
    @Published var busy: String?
    @Published var error: String?
    @Published var lastUpload: Date? = UserDefaults.standard.object(forKey: "vault.lastUpload") as? Date
    @Published var vaultPhone: Bool = UserDefaults.standard.bool(forKey: "vault.phone") {
        didSet {
            UserDefaults.standard.set(vaultPhone, forKey: "vault.phone")
            if vaultPhone { Backup.shared.auto = true }
            applyAwake()
        }
    }

    private init() {
        NotificationCenter.default.addObserver(forName: UIDevice.batteryStateDidChangeNotification, object: nil, queue: .main) { _ in
            Task { @MainActor in PrivateServer.shared.applyAwake() }
        }
        Task { @MainActor in self.applyAwake() }
    }

    func save(_ l: VaultLine?) {
        line = l
        KeychainStore.set(l?.text ?? "", for: "vault.line")
        files = []; status = nil
    }

    private func request(_ method: String, _ path: String) throws -> URLRequest {
        guard let l = line else { throw URLError(.badURL) }
        var r = URLRequest(url: l.host.appending(path: "v1/vault/\(l.id)" + path))
        r.httpMethod = method
        r.setValue(l.access, forHTTPHeaderField: "X-Vault-Access")
        r.timeoutInterval = 60
        return r
    }
    private func json(_ r: URLRequest) async throws -> [String: Any] {
        let (d, resp) = try await URLSession.shared.data(for: r)
        let obj = (try? JSONSerialization.jsonObject(with: d) as? [String: Any]) ?? [:]
        guard (resp as? HTTPURLResponse)?.statusCode == 200 else {
            throw NSError(domain: "vault", code: 1, userInfo: [NSLocalizedDescriptionKey: obj["error"] as? String ?? String(localized: "The server said no. Check the server line.")])
        }
        return obj
    }

    /// Checks the line, then shows space used and the backups kept there.
    func refresh() async {
        guard line != nil else { return }
        error = nil
        do {
            let info = try await json(try request("GET", ""))
            used = (info["used"] as? NSNumber)?.int64Value ?? 0
            quota = (info["quota"] as? NSNumber)?.int64Value ?? 0
            let list = try await json(try request("GET", "/list"))
            files = ((list["files"] as? [[String: Any]]) ?? []).compactMap { f in
                guard let n = f["name"] as? String else { return nil }
                return File(name: n, size: (f["size"] as? NSNumber)?.int64Value ?? 0, at: Date(timeIntervalSince1970: ((f["at"] as? NSNumber)?.doubleValue ?? 0) / 1000))
            }.sorted { $0.at > $1.at }
            status = String(localized: "✅ Connected")
        } catch {
            status = nil; self.error = error.localizedDescription
        }
    }

    /// Owner only: makes a space on iTeam's server for this company (needs Sign in with Apple as the owner).
    func useITeamServer(name: String) async {
        busy = String(localized: "Making your space on iTeam's server…"); error = nil
        defer { busy = nil }
        do {
            if !RelayClient.shared.isOn { try await RelayClient.shared.join(me: SyncEngine.shared.me) }
            let clean = name.replacingOccurrences(of: "[^A-Za-z0-9._-]", with: "-", options: .regularExpression).prefix(60)
            let r = try await RelayClient.shared.vaultNew(name: clean.isEmpty ? "company" : String(clean))
            save(VaultLine(host: RelayClient.base, id: r.vault, access: r.access))
            await refresh()
        } catch { self.error = error.localizedDescription }
    }

    /// Sends the latest encrypted backup to the server, keeping the newest 7.
    func uploadLatest(makeBackup: Bool) async {
        guard line != nil, busy == nil else { return }
        error = nil
        if makeBackup || !FileManager.default.fileExists(atPath: Backup.exportURL.path) {
            busy = String(localized: "Making the backup…")
            await Backup.shared.backUpNow()
        }
        guard FileManager.default.fileExists(atPath: Backup.exportURL.path) else {
            busy = nil; error = Backup.shared.lastError ?? String(localized: "The backup couldn't be made."); return
        }
        busy = String(localized: "Sending to your server…")
        defer { busy = nil }
        let stamp = Date.now.formatted(.iso8601.year().month().day().time(includingFractionalSeconds: false)).replacingOccurrences(of: ":", with: "")
        let name = "\(Backup.deviceKind)-\(SyncEngine.shared.me.prefix(8))-\(stamp).itbackup".replacingOccurrences(of: "[^A-Za-z0-9._-]", with: "", options: .regularExpression)
        do {
            // 13 Dec 2026: make room first. A big phone backup (over 2 GB) did not fit beside 6 older copies; older copies
            // of this phone are removed, oldest first, until the new one fits — the newest one is always kept until the
            // new upload has arrived. If even then it can't fit, say plainly how big it is and how big the space is.
            let size = ((try? FileManager.default.attributesOfItem(atPath: Backup.exportURL.path)[.size]) as? NSNumber)?.int64Value ?? 0
            await refresh()
            if quota > 0 && size > 0 {
                let mineOld = files.filter { $0.name.hasPrefix("\(Backup.deviceKind)-\(SyncEngine.shared.me.prefix(8))-") }.sorted { $0.at > $1.at }
                var free = quota - used
                for old in mineOld.dropFirst().reversed() where free < size {
                    if (try? await json(try request("DELETE", "/f/\(old.name)"))) != nil { free += old.size }
                }
                if free < size {
                    let f = ByteCountFormatter()
                    throw NSError(domain: "vault", code: 3, userInfo: [NSLocalizedDescriptionKey:
                        String(localized: "This backup is \(f.string(fromByteCount: size)), but the server space has \(f.string(fromByteCount: max(0, free))) free of \(f.string(fromByteCount: quota)). Ask for a bigger space, or keep fewer backups.")])
                }
            }
            var r = try request("PUT", "/f/\(name)")
            r.timeoutInterval = 1800
            r.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
            // 16 Dec 2026: sent by a background session. The ordinary one stopped the moment the phone was locked or
            // iTeam left the screen, which on a large backup is long before it ends ("could not upload from iPhone").
            // The screen is also kept on while it sends.
            UIApplication.shared.isIdleTimerDisabled = true
            defer { applyAwake() }
            let (d, resp) = try await VaultUploader.shared.send(r, file: Backup.exportURL) { p in
                Task { @MainActor in if PrivateServer.shared.busy != nil { PrivateServer.shared.busy = String(localized: "Sending to your server…") + " \(Int(p * 100))%" } }
            }
            guard (resp as? HTTPURLResponse)?.statusCode == 200 else {
                let obj = (try? JSONSerialization.jsonObject(with: d) as? [String: Any]) ?? [:]
                throw NSError(domain: "vault", code: 2, userInfo: [NSLocalizedDescriptionKey: obj["error"] as? String ?? String(localized: "Upload failed.")])
            }
            await refresh()
            // Proof, not hope: the server must now list the file at its full size.
            guard files.contains(where: { $0.name == name && (size == 0 || $0.size == size) }) else {
                throw NSError(domain: "vault", code: 4, userInfo: [NSLocalizedDescriptionKey: String(localized: "The server did not keep the whole file. Try again on Wi-Fi.")])
            }
            lastUpload = .now; UserDefaults.standard.set(lastUpload, forKey: "vault.lastUpload")
            // Keep the newest 7 backups of this phone.
            let mine = files.filter { $0.name.hasPrefix("\(Backup.deviceKind)-\(SyncEngine.shared.me.prefix(8))-") }
            for old in mine.dropFirst(7) { _ = try? await json(try request("DELETE", "/f/\(old.name)")) }
            if mine.count > 7 { await refresh() }
        } catch { self.error = error.localizedDescription }
    }

    /// Downloads one backup and gets it ready; iTeam finishes the restore when reopened.
    func restore(_ f: File) async -> Bool {
        busy = String(localized: "Downloading the backup…"); error = nil
        defer { busy = nil }
        do {
            var r = try request("GET", "/f/\(f.name)")
            r.timeoutInterval = 1800
            let (tmp, resp) = try await URLSession.shared.download(for: r)
            guard (resp as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
            let local = FileManager.default.temporaryDirectory.appendingPathComponent("vault.itbackup")
            try? FileManager.default.removeItem(at: local)
            try FileManager.default.moveItem(at: tmp, to: local)
            let ok = await Backup.shared.prepareRestore(file: local)
            if !ok { error = Backup.shared.lastError ?? String(localized: "This backup couldn't be opened. It needs the same Apple ID that made it.") }
            return ok
        } catch { self.error = error.localizedDescription; return false }
    }

    /// Vault phone: stays awake while iTeam is open and charging, so it keeps receiving.
    func applyAwake() {
        UIDevice.current.isBatteryMonitoringEnabled = true
        let charging = [.charging, .full].contains(UIDevice.current.batteryState)
        UIApplication.shared.isIdleTimerDisabled = vaultPhone && charging
    }

    /// After each automatic backup: also send it to the server (once a day at most).
    func afterBackup() {
        guard line != nil, (lastUpload ?? .distantPast) < .now.addingTimeInterval(-20 * 3600) else { return }
        Task { await uploadLatest(makeBackup: false) }
    }
}

struct PrivateServerView: View {
    @ObservedObject private var ps = PrivateServer.shared
    @ObservedObject private var admin = Admin.shared
    @State private var paste = ""
    @State private var restoring: PrivateServer.File?
    @State private var restartNote = false
    @State private var copied = false
    @State private var confirmRemove = false

    private var canUseOurs: Bool { admin.isSuperOwner }

    var body: some View {
        Form {
            if let l = ps.line {
                Section {
                    LabeledContent("Server", value: l.host.host() ?? "")
                    if let s = ps.status { Text(s).foregroundStyle(.green) }
                    if ps.quota > 0 {
                        LabeledContent("Space used", value: "\(Fmt.bytes(Int(ps.used))) of \(Fmt.bytes(Int(ps.quota)))")
                        ProgressView(value: Double(ps.used), total: Double(max(ps.quota, 1)))
                    }
                    if let d = ps.lastUpload { LabeledContent("Last sent", value: d.formatted(date: .abbreviated, time: .shortened)) }
                    Button { Task { await ps.uploadLatest(makeBackup: true) } } label: { Label("Back up to my server now", systemImage: "arrow.up.circle.fill") }
                        .disabled(ps.busy != nil)
                } header: { Text("Private server") } footer: {
                    Text("After each automatic backup, a copy goes to this server (once a day). The newest 7 are kept. Files are locked on this phone before they leave; the server can't open them.")
                }
                Section {
                    ForEach(ps.files) { f in
                        Button { restoring = f } label: {
                            VStack(alignment: .leading) {
                                Text(f.at.formatted(date: .abbreviated, time: .shortened)).foregroundStyle(.primary)
                                Text("\(f.name.hasPrefix("ipad") ? "iPad" : f.name.hasPrefix("android") ? String(localized: "Other phone") : "iPhone") · \(Fmt.bytes(Int(f.size)))").font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                    if ps.files.isEmpty { Text("No backups on the server yet.").foregroundStyle(.secondary) }
                } header: { Text("Recover from the server") } footer: { Text("Tap a backup to bring it back on this phone. It needs the same Apple ID that made it.") }
                Section {
                    Button { UIPasteboard.general.string = l.text; copied = true } label: { Label(copied ? "Copied" : "Copy the server line (for your other phones)", systemImage: "doc.on.doc") }
                    Button("Stop using this server", role: .destructive) { confirmRemove = true }
                } footer: { Text("The server line is a key. Paste it only into iTeam on your own phones; never send it in a chat or email.") }
            } else {
                Section {
                    TextField("iteam-vault:…", text: $paste, axis: .vertical).font(.callout.monospaced()).textInputAutocapitalization(.never).autocorrectionDisabled()
                    Button("Connect") {
                        if let l = VaultLine(paste) { ps.save(l); paste = ""; Task { await ps.refresh() } } else { ps.error = String(localized: "That isn't a server line. It starts with iteam-vault:") }
                    }.disabled(paste.isEmpty)
                } header: { Text("Your company's own server") } footer: {
                    Text("Paste the server line from your company's server (it starts with iteam-vault:). Your company's data then has a copy there, always online, under your control.")
                }
                if canUseOurs {
                    Section {
                        Button { Task { await ps.useITeamServer(name: "jondhale-companies") } } label: { Label("Use iTeam's server", systemImage: "server.rack") }
                    } footer: { Text("Owner only: makes a 10 GB space on iTeam's server for your companies. No line to copy; this phone keeps the key.") }
                }
            }
            if let b = ps.busy { Section { HStack { ProgressView(); Text(b) } } }
            if let e = ps.error { Section { Text(e).foregroundStyle(.red) } }
            Section {
                Toggle("This is the company's vault phone", isOn: $ps.vaultPhone)
            } header: { Text("Vault phone") } footer: {
                Text("For a company without a server: use a spare phone with iTeam, signed in and added to the company's groups. Keep it plugged in, on Wi-Fi, with iTeam open. It receives everything shared in those chats, keeps documents for good, backs itself up every day (to the private server too, if one is set) and stays awake while charging. It is a copy, not a server: other phones don't send it their own backups.")
            }
        }
        .navigationTitle("Private server")
        .task { await ps.refresh() }
        .refreshable { await ps.refresh() }
        .confirmationDialog("Bring back this backup?", isPresented: Binding(get: { restoring != nil }, set: { if !$0 { restoring = nil } }), titleVisibility: .visible) {
            Button("Download and restore") { if let f = restoring { Task { if await ps.restore(f) { restartNote = true } } } }
        } message: { Text("This phone's data is replaced by the backup when you reopen iTeam.") }
        .alert("Backup downloaded", isPresented: $restartNote) { Button("OK") {} } message: { Text(RestoreOfferView.restartText) }
        .alert("Stop using this server?", isPresented: $confirmRemove) {
            Button("Stop", role: .destructive) { ps.save(nil) }
        } message: { Text("Backups already on the server stay there. You can paste the line again later.") }
    }
}


/// Sends one large file with a background URL session: iOS keeps sending when the phone is locked or iTeam is not on
/// screen. One upload at a time.
final class VaultUploader: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    static let shared = VaultUploader()
    private lazy var session: URLSession = {
        let c = URLSessionConfiguration.background(withIdentifier: "com.jondhale.iteam.vault-upload")
        c.isDiscretionary = false
        c.sessionSendsLaunchEvents = false
        c.timeoutIntervalForRequest = 300
        c.timeoutIntervalForResource = 6 * 3600
        return URLSession(configuration: c, delegate: self, delegateQueue: nil)
    }()
    private let lock = NSLock()
    private var done: CheckedContinuation<(Data, URLResponse), Error>?
    private var body = Data()
    private var progress: ((Double) -> Void)?

    func send(_ request: URLRequest, file: URL, progress: @escaping (Double) -> Void) async throws -> (Data, URLResponse) {
        try await withCheckedThrowingContinuation { c in
            lock.lock()
            let busy = done != nil
            if !busy { done = c; body = Data(); self.progress = progress }
            lock.unlock()
            if busy { c.resume(throwing: URLError(.cannotLoadFromNetwork)); return }
            session.uploadTask(with: request, fromFile: file).resume()
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didSendBodyData bytesSent: Int64, totalBytesSent: Int64, totalBytesExpectedToSend: Int64) {
        if totalBytesExpectedToSend > 0 { progress?(Double(totalBytesSent) / Double(totalBytesExpectedToSend)) }
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        lock.lock(); body.append(data); lock.unlock()
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        lock.lock()
        let c = done; done = nil; progress = nil
        let d = body
        lock.unlock()
        if let error { c?.resume(throwing: error) }
        else if let r = task.response { c?.resume(returning: (d, r)) }
        else { c?.resume(throwing: URLError(.badServerResponse)) }
    }
}
