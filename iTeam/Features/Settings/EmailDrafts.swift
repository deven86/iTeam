import SwiftUI
import MessageUI

/// Email drafts written inside iTeam (to, cc, subject, message, PDFs / files attached), kept until sent, then sent
/// through the Gmail app (or Apple Mail). iTeam has no mail server: the email leaves from the person's own account.
struct EmailDraft: Codable, Identifiable, Equatable {
    var id = UUID().uuidString
    var to = ""
    var cc = ""
    var subject = ""
    var body = ""
    /// File names inside the drafts folder.
    var files: [String] = []
    var updated = Date.now
    var sentVia = ""
}

@MainActor final class EmailDrafts: ObservableObject {
    static let shared = EmailDrafts()
    @Published private(set) var all: [EmailDraft] = []
    static let folder: URL = {
        let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("EmailDrafts", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }()
    private static let listURL = folder.appendingPathComponent("drafts.json")
    init() { all = (try? JSONDecoder().decode([EmailDraft].self, from: Data(contentsOf: Self.listURL))) ?? [] }
    private func write() { try? JSONEncoder().encode(all).write(to: Self.listURL, options: .atomic) }

    func save(_ d: EmailDraft) {
        var d = d; d.updated = .now
        if let i = all.firstIndex(where: { $0.id == d.id }) { all[i] = d } else { all.insert(d, at: 0) }
        all.sort { $0.updated > $1.updated }
        write()
    }
    func delete(_ d: EmailDraft) {
        for f in d.files { try? FileManager.default.removeItem(at: Self.folder.appendingPathComponent(f)) }
        all.removeAll { $0.id == d.id }; write()
    }
    /// Copies a file into the drafts folder (the original may be a temporary PDF).
    static func keep(_ url: URL) -> String? {
        let name = UUID().uuidString.prefix(6) + "-" + url.lastPathComponent
        let dest = folder.appendingPathComponent(String(name))
        do { try FileManager.default.copyItem(at: url, to: dest); return String(name) } catch { return nil }
    }
    static func url(_ name: String) -> URL { folder.appendingPathComponent(name) }
    static func display(_ name: String) -> String { String(name.split(separator: "-", maxSplits: 1).last ?? Substring(name)) }
}

struct EmailDraftsView: View {
    @ObservedObject private var store = EmailDrafts.shared
    @State private var editing: EmailDraft?
    var body: some View {
        List {
            if store.all.isEmpty {
                Text("No drafts. Write an email here, attach PDFs from any module, and send it through Gmail or Mail when it’s ready.").foregroundStyle(.secondary)
            }
            ForEach(store.all) { d in
                Button { editing = d } label: {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(d.subject.isEmpty ? "(no subject)" : d.subject).font(.headline).foregroundStyle(.primary)
                        Text(d.to.isEmpty ? "No recipient yet" : "To: " + d.to).font(.subheadline).foregroundStyle(.secondary)
                        HStack(spacing: 8) {
                            if !d.files.isEmpty { Label("\(d.files.count)", systemImage: "paperclip") }
                            Text(d.updated.formatted(date: .abbreviated, time: .shortened))
                            if !d.sentVia.isEmpty { Text("Sent via \(d.sentVia)").foregroundStyle(.green) }
                        }.font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .onDelete { idx in idx.map { store.all[$0] }.forEach(store.delete) }
        }
        .lookScreen()
        .navigationTitle("Email drafts")
        .toolbar { ToolbarItem(placement: .primaryAction) { Button { editing = EmailDraft() } label: { Image(systemName: "square.and.pencil") } } }
        .sheet(item: $editing) { d in NavigationStack { EmailDraftEditor(draft: d) } }
    }
}

struct EmailDraftEditor: View {
    @State var draft: EmailDraft
    /// Files to attach when the editor opens (from a PDF's share menu).
    var attach: [URL] = []
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @State private var outside: [Any]?
    @State private var mail = false
    @State private var note: String?

    private var gmailInstalled: Bool { URL(string: "googlegmail://").map { UIApplication.shared.canOpenURL($0) } ?? false }

    var body: some View {
        Form {
            Section {
                TextField("To (email addresses, separated by commas)", text: $draft.to).keyboardType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled()
                TextField("Cc", text: $draft.cc).keyboardType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled()
                TextField("Subject", text: $draft.subject)
                TextField("Message", text: $draft.body, axis: .vertical).lineLimit(8...30)
            }
            Section("Attachments") {
                ForEach(draft.files, id: \.self) { f in Label(EmailDrafts.display(f), systemImage: "doc.richtext") }
                    .onDelete { draft.files.remove(atOffsets: $0) }
                Button("Attach a file", systemImage: "paperclip") {
                    Presenter.file(types: [.pdf, .image, .data]) { url in if let n = EmailDrafts.keep(url) { draft.files.append(n) } }
                }
            }
            Section {
                Button { sendGmail() } label: { Label("Send via Gmail", systemImage: "envelope.fill") }
                if MFMailComposeViewController.canSendMail() {
                    Button { mail = true } label: { Label("Send via Mail", systemImage: "envelope") }
                }
                Button { EmailDrafts.shared.save(draft); Haptics.success(); dismiss() } label: { Label("Save draft", systemImage: "tray.and.arrow.down") }
            } footer: {
                if let note { Text(note).foregroundStyle(.orange) }
                else { Text("Gmail opens with everything filled in. With attachments, pick Gmail in the share sheet: the message and files go in, and the “To” address is copied — paste it there.") }
            }
        }
        .navigationTitle("Email").navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { EmailDrafts.shared.save(draft); dismiss() } } }
        .onAppear { for u in attach { if let n = EmailDrafts.keep(u) { draft.files.append(n) } }; if draft.subject.isEmpty, let f = attach.first { draft.subject = f.deletingPathExtension().lastPathComponent } }
        .sheet(isPresented: Binding(get: { outside != nil }, set: { if !$0 { outside = nil } })) { ShareSheet(items: outside ?? []) }
        .sheet(isPresented: $mail) {
            MailCompose(draft: draft) { sent in mail = false; if sent { mark("Mail") } }
        }
    }

    private func sendGmail() {
        EmailDrafts.shared.save(draft)
        if draft.files.isEmpty {
            var c = URLComponents(); c.scheme = "googlegmail"; c.host = "co"
            c.queryItems = [.init(name: "to", value: draft.to), .init(name: "cc", value: draft.cc), .init(name: "subject", value: draft.subject), .init(name: "body", value: draft.body)].filter { !($0.value ?? "").isEmpty }
            if gmailInstalled, let u = c.url { openURL(u); mark("Gmail"); return }
            note = "Gmail isn’t installed on this iPhone — use “Send via Mail”, or install Gmail from the App Store."
            return
        }
        // Gmail cannot be handed files through a link: it gets them from the share sheet. The address goes to the clipboard.
        UIPasteboard.general.string = draft.to
        outside = [draft.subject.isEmpty ? draft.body : draft.subject + "\n\n" + draft.body] + draft.files.map(EmailDrafts.url)
        mark("Gmail")
    }
    private func mark(_ via: String) { draft.sentVia = via; EmailDrafts.shared.save(draft) }
}

private struct MailCompose: UIViewControllerRepresentable {
    let draft: EmailDraft
    let done: (Bool) -> Void
    func makeCoordinator() -> Coord { Coord(done: done) }
    func makeUIViewController(context: Context) -> MFMailComposeViewController {
        let vc = MFMailComposeViewController()
        vc.mailComposeDelegate = context.coordinator
        vc.setToRecipients(draft.to.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty })
        vc.setCcRecipients(draft.cc.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty })
        vc.setSubject(draft.subject); vc.setMessageBody(draft.body, isHTML: false)
        for f in draft.files {
            let u = EmailDrafts.url(f)
            if let d = try? Data(contentsOf: u) { vc.addAttachmentData(d, mimeType: u.pathExtension.lowercased() == "pdf" ? "application/pdf" : "application/octet-stream", fileName: EmailDrafts.display(f)) }
        }
        return vc
    }
    func updateUIViewController(_ vc: MFMailComposeViewController, context: Context) {}
    final class Coord: NSObject, MFMailComposeViewControllerDelegate {
        let done: (Bool) -> Void
        init(done: @escaping (Bool) -> Void) { self.done = done }
        func mailComposeController(_ c: MFMailComposeViewController, didFinishWith r: MFMailComposeResult, error: Error?) { done(r == .sent) }
    }
}
