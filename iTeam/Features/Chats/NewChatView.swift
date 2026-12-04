import SwiftUI
import SwiftData
import PhotosUI

/// Compose: pick a contact for a one-to-one chat, or build a group.
struct NewChatView: View {
    var onOpen: (Conversation) -> Void
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Environment(\.look) private var look
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @State private var showAdd = false
    @State private var search = ""

    private var filtered: [Contact] {
        search.isEmpty ? contacts : contacts.filter { $0.name.localizedCaseInsensitiveContains(search) }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    NavigationLink {
                        NewGroupView { conv in dismiss(); onOpen(conv) }
                    } label: {
                        Label("New group", systemImage: "person.3.fill").font(.headline)
                    }
                    NavigationLink { BroadcastView() } label: {
                        Label("New broadcast", systemImage: "megaphone.fill").font(.headline)
                    }
                    Button { showAdd = true } label: {
                        Label("Add contact (QR code)", systemImage: "qrcode.viewfinder").font(.headline)
                    }
                }
                .lookRows()

                Section {
                    Button {
                        let conv = DemoChats.notesToSelf(engine)
                        dismiss()
                        onOpen(conv)
                    } label: {
                        Label("Notes to self", systemImage: "note.text")
                    }
                    Button {
                        let conv = DemoChats.create(engine)
                        dismiss()
                        onOpen(conv)
                    } label: {
                        Label("Demo team chat (practice)", systemImage: "sparkles")
                    }
                } header: {
                    Text("Try it out")
                } footer: {
                    Text("Notes to self is a real encrypted chat with yourself — it syncs to your iPad. The demo team has two pretend colleagues who reply; it never leaves this phone.")
                }
                .lookRows()

                Section(contacts.isEmpty ? "" : "Contacts") {
                    if contacts.isEmpty {
                        Text("No contacts yet. Scan someone's iTeam QR code, or share yours from Settings → My QR code.")
                            .font(.subheadline).foregroundStyle(look.textSecondary)
                    }
                    ForEach(filtered) { c in
                        Button {
                            let conv = engine.directConversation(with: c)
                            dismiss()
                            onOpen(conv)
                        } label: {
                            ContactRow(contact: c).personRow(c.userID)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .lookRows()
            }
            .lookScreen()
            .searchable(text: $search)
            .navigationTitle("New chat")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
            .sheet(isPresented: $showAdd) { AddContactView() }
        }
    }
}

struct ContactRow: View {
    let contact: Contact
    var trailing: AnyView? = nil
    @Environment(\.look) private var look

    var body: some View {
        HStack(spacing: 12) {
            AvatarView(name: contact.name, imageData: contact.avatar, size: 42)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(contact.name).font(.body.weight(.medium))
                    if !contact.nick.isEmpty { Text("· " + contact.nick).font(.subheadline).foregroundStyle(.secondary) }
                }
                if contact.verified {
                    Label("Verified by QR", systemImage: "checkmark.shield.fill").font(.caption2).foregroundStyle(look.success)
                }
            }
            Spacer()
            if let trailing { trailing }
        }
        .contentShape(Rectangle())
    }
}

struct NewGroupView: View {
    var onCreate: (Conversation) -> Void
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.look) private var look
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @State private var title = ""
    @State private var picked: Set<String> = []
    @State private var avatar: Data?
    @State private var photo: PhotosPickerItem?
    @State private var search = ""
    @State private var tag = ""

    var body: some View {
        List {
            Section {
                HStack(spacing: 14) {
                    PhotosPicker(selection: $photo, matching: .images) {
                        AvatarView(name: title.isEmpty ? "Group" : title, imageData: avatar, size: 64, isGroup: avatar == nil)
                    }
                    TextField("Group name", text: $title).font(.title3)
                }
            }
            .lookRows()
            Section("Members · \(picked.count) of \(SyncEngine.maxGroupSize - 1) max") {
                HStack { Image(systemName: "magnifyingglass").foregroundStyle(.secondary); TextField("Search name, nickname or tag", text: $search).textInputAutocapitalization(.never).autocorrectionDisabled() }
                TagBar(contacts: contacts, tag: $tag) { all in for c in all where picked.count < SyncEngine.maxGroupSize - 1 { picked.insert(c.userID) } }
                ForEach(contacts.picking(search, tag: tag)) { c in
                    Button {
                        if picked.contains(c.userID) { picked.remove(c.userID) } else if picked.count < SyncEngine.maxGroupSize - 1 { picked.insert(c.userID) }
                    } label: {
                        ContactRow(contact: c, trailing: AnyView(
                            Image(systemName: picked.contains(c.userID) ? "checkmark.circle.fill" : "circle")
                                .font(.title3).foregroundStyle(picked.contains(c.userID) ? look.accent : look.textSecondary)))
                    }
                    .buttonStyle(.plain)
                }
            }
            .lookRows()
        }
        .lookScreen()
        .navigationTitle("New group")
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Create") {
                    let members = contacts.filter { picked.contains($0.userID) }
                    let conv = engine.createGroup(title: title.trimmingCharacters(in: .whitespaces), members: members, avatar: avatar)
                    Haptics.success()
                    onCreate(conv)
                }
                .disabled(title.trimmingCharacters(in: .whitespaces).isEmpty || picked.isEmpty)
            }
        }
        .onChange(of: photo) { _, item in
            Task { if let d = try? await item?.loadTransferable(type: Data.self) { avatar = OnboardingView.avatarData(d) } }
        }
    }
}


/// Broadcast: one message delivered privately to many people. Each person gets it in their own
/// one-to-one chat and replies only to you — like WhatsApp broadcast lists.
struct BroadcastView: View {
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Environment(\.look) private var look
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    @AppStorage("broadcast.lastList") private var lastList = ""
    @State private var picked: Set<String> = []
    @State private var search = ""
    @State private var tag = ""
    @State private var text = ""
    @State private var sent = false
    @State private var photoItems: [PhotosPickerItem] = []
    @State private var pickFiles = false
    @State private var refs: [AttachmentRef] = []
    @State private var uploads: [String: String] = [:]
    @State private var preparing = false
    @State private var prepError: String?

    var body: some View {
        List {
            Section {
                TextField("Message", text: $text, axis: .vertical).lineLimit(3...8)
                HStack {
                    PhotosPicker(selection: $photoItems, maxSelectionCount: 10, matching: .any(of: [.images, .videos])) {
                        Label("Photos & videos", systemImage: "photo.on.rectangle")
                    }
                    Spacer()
                    Button { pickFiles = true } label: { Label("Document", systemImage: "doc") }
                }
                .buttonStyle(.borderless)
                if preparing { ProgressView("Preparing…") }
                if !refs.isEmpty {
                    ForEach(refs, id: \.id) { r in
                        HStack {
                            Image(systemName: r.kind == "video" ? "video.fill" : r.kind == "image" ? "photo" : "doc.fill")
                            Text(r.name).lineLimit(1)
                            Spacer()
                            Button { refs.removeAll { $0.id == r.id }; uploads[r.id] = nil } label: { Image(systemName: "xmark.circle.fill") }.buttonStyle(.borderless)
                        }.font(.caption)
                    }
                }
                if let prepError { Text(prepError).font(.caption).foregroundStyle(.red) }
            } footer: {
                Text("Each person receives it in your private chat with them. They can't see who else got it.")
            }
            Section {
                HStack { Image(systemName: "magnifyingglass").foregroundStyle(.secondary); TextField("Search name, nickname or tag", text: $search).textInputAutocapitalization(.never).autocorrectionDisabled() }
                TagBar(contacts: contacts, tag: $tag) { all in for c in all where picked.count < 200 { picked.insert(c.userID) } }
                ForEach(contacts.picking(search, tag: tag)) { c in
                    Button {
                        if picked.contains(c.userID) { picked.remove(c.userID) } else if picked.count < 200 { picked.insert(c.userID) } else { Haptics.warning() }
                    } label: {
                        HStack {
                            AvatarView(name: c.name, imageData: c.avatar, size: 34)
                            Text(c.name).foregroundStyle(Color.primary)
                            Spacer()
                            Image(systemName: picked.contains(c.userID) ? "checkmark.circle.fill" : "circle")
                                .foregroundStyle(picked.contains(c.userID) ? look.accent : look.textSecondary)
                        }
                    }
                }
            } header: {
                HStack {
                    Text("Send to \(picked.count) / 200")
                    Spacer()
                    Button(picked.isEmpty ? "All" : "None") {
                        picked = picked.isEmpty ? Set(contacts.prefix(200).map(\.userID)) : []
                    }.font(.caption)
                }
            }
        }
        .lookScreen()
        .navigationTitle("Broadcast")
        .toolbar {
            Button("Send") {
                // Files are uploaded once; every message reuses the same encrypted file.
                var first = true
                for c in contacts where picked.contains(c.userID) {
                    engine.sendText(text, in: engine.directConversation(with: c), attachments: refs, uploads: first ? uploads : [:])
                    first = false
                }
                lastList = picked.sorted().joined(separator: ",")
                Haptics.success()
                dismiss()
            }
            .disabled(picked.isEmpty || preparing || (text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && refs.isEmpty))
        }
        .onChange(of: photoItems) { _, items in
            guard !items.isEmpty else { return }
            preparing = true
            Task {
                for item in items {
                    do {
                        if item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }) {
                            guard let movie = try await item.loadTransferable(type: MovieFile.self) else { continue }
                            let p = try await VideoPrep.prepare(movie.url, maxSeconds: VideoPrep.chatSeconds, original: Attachments.sendOriginal, rejectLonger: true)
                            try? FileManager.default.removeItem(at: movie.url)
                            refs.append(p.ref); uploads[p.upload.0] = p.upload.1
                        } else if let data = try await item.loadTransferable(type: Data.self) {
                            let p = try await Attachments.prepareImageAsync(data, original: Attachments.sendOriginal)
                            refs.append(p.ref); uploads[p.upload.0] = p.upload.1
                        }
                    } catch { prepError = error.localizedDescription }
                }
                photoItems = []; preparing = false
            }
        }
        .fileImporter(isPresented: $pickFiles, allowedContentTypes: [.item], allowsMultipleSelection: true) { r in
            guard case .success(let urls) = r else { return }
            for u in urls {
                let ok = u.startAccessingSecurityScopedResource()
                defer { if ok { u.stopAccessingSecurityScopedResource() } }
                do { let p = try Attachments.prepareFile(u); refs.append(p.ref); uploads[p.upload.0] = p.upload.1 }
                catch { prepError = error.localizedDescription }
            }
        }
        .onAppear { if picked.isEmpty && !lastList.isEmpty { picked = Set(lastList.split(separator: ",").map(String.init)) } }
    }
}


/// Chips of my private tags above a people picker: tap to filter; "Add all" picks everyone with that tag.
struct TagBar: View {
    let contacts: [Contact]
    @Binding var tag: String
    var addAll: (([Contact]) -> Void)? = nil
    var body: some View {
        let tags = Array(Set(contacts.flatMap(\.tagList))).sorted()
        if !tags.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(tags, id: \.self) { t in
                            Button { tag = tag == t ? "" : t; Haptics.tap() } label: {
                                Text("#" + t).font(.caption.weight(.semibold)).padding(.horizontal, 10).padding(.vertical, 6)
                                    .background(tag == t ? Color.accentColor : Color.secondary.opacity(0.15), in: Capsule())
                                    .foregroundStyle(tag == t ? Color.white : Color.primary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                if !tag.isEmpty, let addAll {
                    Button("Add everyone tagged #\(tag)") { addAll(contacts.filter { $0.tagList.contains(tag) }) }.font(.caption.bold())
                }
            }
        }
    }
}

extension Array where Element == Contact {
    /// Search text (name, nickname, tag) and an optional tag chip.
    func picking(_ search: String, tag: String) -> [Contact] {
        filter { $0.matches(search) && (tag.isEmpty || $0.tagList.contains(tag)) }
    }
}
