import SwiftUI
import PhotosUI
import Combine

/// Rooms tab: my rooms, private chats, and public rooms to discover.
struct RoomsHomeView: View {
    @ObservedObject private var rooms = Rooms.shared
    @Environment(\.look) private var look
    @AppStorage("rooms.termsAccepted") private var accepted = false
    @State private var search = ""
    @State private var creating = false
    @State private var joining: Rooms.Room?
    private let tick = Timer.publish(every: 15, on: .main, in: .common).autoconnect()

    private var found: [Rooms.Room] {
        let q = search.trimmingCharacters(in: .whitespaces).lowercased()
        return rooms.discover.filter { rooms.joined[$0.id] == nil && (q.isEmpty || $0.name.lowercased().contains(q) || $0.about.lowercased().contains(q)) }
    }

    var body: some View {
        NavigationStack {
            List {
                HStack(spacing: 10) {
                    stat("\(rooms.myRooms.count)", "My rooms", "person.3.sequence.fill")
                    stat("\(rooms.threads.count)", "Private chats", "lock.fill")
                    stat("\(rooms.unreadTotal)", "Unread", "envelope.badge")
                }
                .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
                if !rooms.myRooms.isEmpty {
                    Section("My rooms") {
                        ForEach(rooms.myRooms) { r in
                            NavigationLink { RoomChatView(room: r) } label: { RoomRow(room: r) }
                        }
                    }
                }
                if !rooms.threads.isEmpty {
                    Section("Private chats") {
                        ForEach(rooms.threads) { t in
                            NavigationLink { RoomDMView(thread: t) } label: { ThreadRow(thread: t) }
                                .swipeActions { Button("Delete", role: .destructive) { rooms.deleteThread(t) } }
                        }
                    }
                }
                Section {
                    if found.isEmpty {
                        Text(rooms.discover.isEmpty ? "No public rooms yet — create the first one." : "No rooms match.")
                            .foregroundStyle(look.textSecondary)
                    }
                    ForEach(found) { r in
                        Button { joining = r } label: { RoomRow(room: r) }.buttonStyle(.plain)
                    }
                } header: { Text("Discover rooms") } footer: {
                    Text("In rooms you appear only by your room name, gender and picture. Your iTeam name, number and profile stay hidden until you and the other person both tap Reveal in a private chat.")
                }
            }
            .lookScreen()
            .searchable(text: $search, prompt: "Search rooms")
            .navigationTitle("Rooms")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    NavigationLink { CrushView() } label: { Image(systemName: "heart.fill").foregroundStyle(.pink) }.accessibilityLabel("Crush")
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { creating = true } label: { Image(systemName: "plus.bubble") }.accessibilityLabel("Create room")
                }
            }
            .refreshable { await rooms.refreshDiscover(); await rooms.refreshInbox() }
            .task { await rooms.refreshDiscover(); await rooms.refreshInbox() }
            .onReceive(tick) { _ in Task { await rooms.refreshInbox() } }
            .sheet(isPresented: $creating) { NavigationStack { CreateRoomView() } }
            .sheet(item: $joining) { r in NavigationStack { PersonaSetupView(room: r) } }
            .sheet(isPresented: Binding(get: { !accepted }, set: { _ in })) { RoomRulesView { accepted = true } }
        }
    }
}

extension RoomsHomeView {
    func stat(_ v: String, _ l: String, _ icon: String) -> some View {
        VStack(spacing: 3) {
            Image(systemName: icon).foregroundStyle(Color(hex: 0x7F7FD5))
            Text(v).font(.title3.bold())
            Text(l).font(.caption2).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity).padding(.vertical, 10).lookCard(padding: 6)
    }
}

struct RoomRow: View {
    let room: Rooms.Room
    var body: some View {
        HStack(spacing: 12) {
            AvatarView(name: room.name, imageData: room.id.hasPrefix("country-") ? room.photo : nil, size: 46)   // only the flag of a country room
            VStack(alignment: .leading, spacing: 2) {
                Text(room.name).font(.headline)
                if !room.about.isEmpty { Text(room.about).font(.caption).foregroundStyle(.secondary).lineLimit(2) }
            }
        }
    }
}

struct ThreadRow: View {
    let thread: Rooms.Thread
    @ObservedObject private var rooms = Rooms.shared
    var body: some View {
        let m = rooms.member(thread.other)
        HStack(spacing: 12) {
            PersonaAvatar(member: m, size: 42)
            VStack(alignment: .leading, spacing: 2) {
                Text("\(m?.alias ?? "Guest") \(Rooms.symbol(m?.gender ?? ""))").font(.headline)
                Text("in \(rooms.room(thread.room)?.name ?? "a room")").font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            if rooms.revealedInvite(thread) != nil { Label("Connected", systemImage: "person.2.fill").font(.caption2.bold()).foregroundStyle(.green) }
            else if rooms.theyRevealed(thread) { Label("They revealed", systemImage: "eye.fill").font(.caption2.bold()).foregroundStyle(.orange) }
            else if rooms.iRevealed(thread) { Label("You revealed", systemImage: "eye").font(.caption2).foregroundStyle(.secondary) }
            if rooms.unread(thread) > 0 { CountBadge(count: rooms.unread(thread)) }
        }
    }
}

struct PersonaAvatar: View {
    let member: Rooms.Member?
    var size: CGFloat = 36
    var body: some View {
        // Rooms are chat only (11 Dec 2026): pictures sent before are no longer shown.
        ZStack {
            Circle().fill(LinearGradient(colors: AvatarView.colors(for: member?.id ?? "?"), startPoint: .top, endPoint: .bottom))
            Text(Rooms.symbol(member?.gender ?? "")).font(.system(size: size * 0.45, weight: .bold)).foregroundStyle(.white)
        }
        .frame(width: size, height: size)
    }
}

// MARK: - Rules

struct RoomRulesView: View {
    let accept: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Image(systemName: "person.3.sequence.fill").font(.largeTitle).foregroundStyle(.tint)
            Text("Room rules").font(.title.bold())
            VStack(alignment: .leading, spacing: 8) {
                Label("Rooms are public. Anyone in a room can read its chat.", systemImage: "globe")
                Label("No abuse, harassment, hate, nudity, scams or spam — zero tolerance.", systemImage: "hand.raised.fill")
                Label("Long-press any message to report or block. Reported people disappear for you at once.", systemImage: "exclamationmark.bubble")
                Label("Never share money, OTPs or your address with strangers.", systemImage: "lock.shield")
                Label("You must be 18 or older to use rooms.", systemImage: "person.badge.shield.checkmark")
            }
            .font(.callout)
            Spacer()
            if let age = Birthday.age, age < 18 {
                Label("Your birthday says you're under 18, so Rooms aren't available.", systemImage: "hand.raised.fill").foregroundStyle(.orange)
            } else {
                Button("I agree") { accept() }.buttonStyle(.glassProminent).frame(maxWidth: .infinity)
            }
        }
        .padding(26)
        .interactiveDismissDisabled()
    }
}

// MARK: - Create / join

struct CreateRoomView: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var rooms = Rooms.shared
    @State private var name = ""
    @State private var about = ""
    @AppStorage("rooms.alias") private var alias = ""
    @AppStorage("rooms.gender") private var gender = "Prefer not to say"
    @State private var myPhoto: Data?
    @State private var busy = false

    var body: some View {
        Form {
            // Rooms are chat only (11 Dec 2026): no room picture, no profile picture, no photos in messages.
            Section("Room") {
                HStack {
                    AvatarView(name: name.isEmpty ? "Room" : name, imageData: nil, size: 64)
                    TextField("Room name", text: $name)
                }
                TextField("What is it about?", text: $about, axis: .vertical)
            }
            PersonaFields(alias: $alias, gender: $gender, photo: $myPhoto)
            if let e = rooms.error { Text(e).foregroundStyle(.red).font(.caption) }
        }
        .navigationTitle("New room")
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button("Create") {
                    busy = true
                    Task {
                        let p = Rooms.newPersona(alias: alias.trimmingCharacters(in: .whitespaces), gender: gender, photo: myPhoto)
                        if await rooms.create(name: name.trimmingCharacters(in: .whitespaces), about: about, photo: nil, as: p) != nil { dismiss() }
                        busy = false
                    }
                }
                .disabled(busy || name.trimmingCharacters(in: .whitespaces).count < 3 || !PersonaFields.valid(alias))
            }
        }
    }
}

struct PersonaSetupView: View {
    let room: Rooms.Room
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var rooms = Rooms.shared
    @AppStorage("rooms.alias") private var alias = ""
    @AppStorage("rooms.gender") private var gender = "Prefer not to say"
    @State private var myPhoto: Data?
    @State private var busy = false

    var body: some View {
        Form {
            Section { RoomRow(room: room) }
            PersonaFields(alias: $alias, gender: $gender, photo: $myPhoto)
            if let e = rooms.error { Text(e).foregroundStyle(.red).font(.caption) }
        }
        .navigationTitle("Join room")
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) {
                Button("Join") {
                    busy = true
                    Task {
                        let p = Rooms.newPersona(alias: alias.trimmingCharacters(in: .whitespaces), gender: gender, photo: myPhoto)
                        if await rooms.join(room, as: p) { dismiss() }
                        busy = false
                    }
                }
                .disabled(busy || !PersonaFields.valid(alias))
            }
        }
    }
}

/// Room name and gender. Rooms are chat only: no picture (11 Dec 2026). `photo` stays for older callers and is always nil.
struct PersonaFields: View {
    @Binding var alias: String
    @Binding var gender: String
    @Binding var photo: Data?

    static func valid(_ alias: String) -> Bool { alias.trimmingCharacters(in: .whitespaces).count >= 2 }

    var body: some View {
        Section {
            TextField("Your room name (not your real name)", text: $alias)
            Picker("Gender", selection: $gender) { ForEach(Rooms.genders, id: \.self) { Text($0) } }
        } header: { Text("How others see you") } footer: {
            Text("Rooms are chat only: no photos. Others see your room name and its first letter.")
        }
    }
}

// MARK: - Room chat

struct RoomChatView: View {
    let room: Rooms.Room
    @EnvironmentObject var engine: SyncEngine
    @ObservedObject private var rooms = Rooms.shared
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var dm: Rooms.Thread?
    @State private var confirmLeave = false
    @State private var askName = true
    @State private var newAlias = ""
    @State private var moreOlder = true
    @State private var loadingOlder = false
    @State private var firstLoadDone = false
    private let tick = Timer.publish(every: 4, on: .main, in: .common).autoconnect()

    private var me: String { rooms.joined[room.id]?.id ?? "" }
    private var isOwner: Bool { room.owner == me }
    private var messages: [Rooms.Message] {
        (rooms.roomMessages[room.id] ?? []).filter { $0.kind == .text && !rooms.isBlocked($0.sndr) }
    }

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    if messages.isEmpty && !firstLoadDone {
                        ProgressView("Loading the room chat…").frame(maxWidth: .infinity).padding(.top, 40)
                    } else if messages.isEmpty {
                        Text("Say hello 👋").foregroundStyle(.secondary).frame(maxWidth: .infinity).padding(.top, 40)
                    } else if moreOlder {
                        // The whole chat is kept on iTeam's server: older messages load a page at a time.
                        Button {
                            loadingOlder = true
                            Task { let n = await rooms.loadEarlier(room: room); moreOlder = n > 0; loadingOlder = false }
                        } label: {
                            Label(loadingOlder ? "Loading…" : "Load earlier messages", systemImage: "clock.arrow.circlepath").font(.footnote)
                        }
                        .buttonStyle(.bordered).frame(maxWidth: .infinity).disabled(loadingOlder)
                    }
                    ForEach(messages) { m in bubble(m).id(m.id) }
                }
                .padding()
            }
            .onChange(of: messages.last?.id) { _, _ in if let last = messages.last { withAnimation { proxy.scrollTo(last.id, anchor: .bottom) } } }
        }
        .safeAreaInset(edge: .bottom) {
            HStack {
                TextField("Message the room", text: $text, axis: .vertical).textFieldStyle(.roundedBorder).lineLimit(1...4)
                Button {
                    let t = text.trimmingCharacters(in: .whitespacesAndNewlines); text = ""
                    Task { await rooms.send(t, in: room) }
                } label: { Image(systemName: "arrow.up.circle.fill").font(.title) }
                .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            .padding(10).background(.bar)
        }
        .hidesModuleStrip()
        .lookScreen()
        .navigationTitle(room.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    if let p = rooms.joined[room.id] { Text("You are \(p.alias) \(Rooms.symbol(p.gender))") }
                    Button("Change my room name", systemImage: "pencil") { newAlias = rooms.joined[room.id]?.alias ?? ""; askName = true }
                    ShareLink(item: "Join my room \"\(room.name)\" on iTeam → Rooms") { Label("Invite people", systemImage: "square.and.arrow.up") }
                    Button("Leave room", systemImage: "rectangle.portrait.and.arrow.right", role: .destructive) { confirmLeave = true }
                } label: { Image(systemName: "ellipsis.circle") }
            }
        }
        .task {
            // 18 Dec: the whole room chat is kept on iTeam's server. Opening a room (new members too) shows the
            // latest messages whatever their age, not only the last 3 days, so a quiet room never looks empty.
            await rooms.refresh(room: room)
            var pages = 0
            while messages.count < 60 && pages < 3 {
                let n = await rooms.loadEarlier(room: room)
                pages += 1
                if n == 0 { moreOlder = false; break }
            }
            firstLoadDone = true
        }
        .onReceive(tick) { _ in Task { await rooms.refresh(room: room) } }
        .navigationDestination(item: $dm) { t in RoomDMView(thread: t) }
        .confirmationDialog("Leave \(room.name)?", isPresented: $confirmLeave, titleVisibility: .visible) {
            Button("Leave", role: .destructive) { Task { await rooms.leave(room); dismiss() } }
        }
        // Every time you enter: keep your room name or change it.
        .onAppear { newAlias = rooms.joined[room.id]?.alias ?? "" }
        .alert("Enter \(room.name) as", isPresented: Binding(get: { askName && rooms.joined[room.id] != nil }, set: { askName = $0 })) {
            TextField("Room name", text: $newAlias)
            Button("Continue") { let a = newAlias; Task { _ = await rooms.rename(room, alias: a) } }
            Button("Cancel", role: .cancel) {}
        } message: { Text("This is the name others in the room see. Change it any time.") }
    }

    private func bubble(_ m: Rooms.Message) -> some View {
        let mine = m.sndr == me
        let member = rooms.member(m.sndr)
        return HStack(alignment: .top, spacing: 8) {
            if mine { Spacer(minLength: 40) } else { PersonaAvatar(member: member, size: 32) }
            VStack(alignment: mine ? .trailing : .leading, spacing: 3) {
                if !mine {
                    Text("\(member?.alias ?? "Guest") \(Rooms.symbol(member?.gender ?? ""))\(m.sndr == room.owner ? " · host" : "")")
                        .font(.caption.bold()).foregroundStyle(.secondary)
                }
                Text(m.text)
                    .padding(.horizontal, 12).padding(.vertical, 8)
                    .background(mine ? AnyShapeStyle(Color.accentColor.opacity(0.85)) : AnyShapeStyle(.regularMaterial),
                                in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .foregroundStyle(mine ? .white : .primary)
                Text(m.date.formatted(date: .omitted, time: .shortened)).font(.caption2).foregroundStyle(.secondary)
            }
            .contextMenu {
                if !mine {
                    Button("Private chat", systemImage: "lock.bubble") { dm = Rooms.Thread(room: room.id, other: m.sndr) }
                    // Crush (18+): a secret heart to the person behind this nickname.
                    if let who = m.creator, who != SyncEngine.shared.me {
                        if Crush.shared.hasHeart(who) {
                            Button("Withdraw secret heart", systemImage: "heart.slash") { Task { await Crush.shared.withdraw(who) } }
                        } else {
                            Button("Secret heart 💗", systemImage: "heart") {
                                Task {
                                    if !Crush.shared.loaded { await Crush.shared.refresh() }
                                    if Crush.shared.adult { await Crush.shared.heart(who, name: rooms.member(m.sndr)?.alias ?? String(localized: "Someone"), room: room.name) }
                                    else { Crush.shared.error = String(localized: "Open Rooms → 💗 and confirm you are 18 or older first.") }
                                }
                            }
                        }
                    }
                    Button("Report", systemImage: "exclamationmark.bubble") { Task { await rooms.report(m, reason: "room message") } }
                    Button("Block", systemImage: "hand.raised", role: .destructive) { rooms.block(m.sndr) }
                }
                if !mine, let c = m.creator, Admin.shared.isAdmin(SyncEngine.shared.me) {
                    Button(Admin.shared.isBanned(c) ? "Unban from all Rooms" : "Ban from all Rooms", systemImage: "nosign", role: .destructive) {
                        Task { await Admin.shared.setBanned(c, !Admin.shared.isBanned(c)); await rooms.refresh(room: room) }
                    }
                }
                if isOwner || mine {
                    Button("Remove for everyone", systemImage: "trash", role: .destructive) { Task { await rooms.remove(m, in: room) } }
                }
                Button("Copy", systemImage: "doc.on.doc") { UIPasteboard.general.string = m.text }
            }
            if !mine { Spacer(minLength: 40) }
        }
    }
}

// MARK: - Private chat with reveal

struct RoomDMView: View {
    let thread: Rooms.Thread
    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var router: Router
    @ObservedObject private var rooms = Rooms.shared
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var confirmReveal = false
    private let tick = Timer.publish(every: 5, on: .main, in: .common).autoconnect()

    private var me: String { rooms.joined[thread.room]?.id ?? "" }
    private var other: Rooms.Member? { rooms.member(thread.other) }

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(spacing: 10) {
                    revealCard
                    ForEach(rooms.dms(thread)) { m in row(m).id(m.id) }
                }
                .padding()
            }
            .onChange(of: rooms.dms(thread).count) { _, _ in
                if let l = rooms.dms(thread).last { withAnimation { proxy.scrollTo(l.id, anchor: .bottom) } }
                rooms.markRead(thread)
            }
        }
        .hidesModuleStrip()
        .safeAreaInset(edge: .bottom) {
            HStack {
                TextField("Private message", text: $text, axis: .vertical).textFieldStyle(.roundedBorder).lineLimit(1...4)
                Button {
                    let t = text.trimmingCharacters(in: .whitespacesAndNewlines); text = ""
                    Task { await rooms.send(t, to: thread) }
                } label: { Image(systemName: "arrow.up.circle.fill").font(.title) }
                .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || rooms.isBlocked(thread.other))
            }
            .padding(10).background(.bar)
        }
        .lookScreen()
        .navigationTitle("\(other?.alias ?? "Guest") \(Rooms.symbol(other?.gender ?? ""))")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button("Block", systemImage: "hand.raised", role: .destructive) { rooms.block(thread.other); dismiss() }
                    if let last = rooms.dms(thread).last(where: { $0.sndr == thread.other }) {
                        Button("Report", systemImage: "exclamationmark.bubble") { Task { await rooms.report(last, reason: "private chat"); dismiss() } }
                    }
                } label: { Image(systemName: "ellipsis.circle") }
            }
        }
        .task { rooms.markRead(thread); await rooms.refreshInbox() }
        .onReceive(tick) { _ in Task { await rooms.refreshInbox() } }
        .confirmationDialog("Reveal your iTeam profile?", isPresented: $confirmReveal, titleVisibility: .visible) {
            Button("Reveal") { Task { await rooms.reveal(thread, invite: engine.myInvite) } }
        } message: {
            Text("They will see your iTeam name and can add you — but only after they reveal theirs too.")
        }
    }

    @ViewBuilder
    private var revealCard: some View {
        VStack(spacing: 8) {
            PersonaAvatar(member: other, size: 64)
            if let invite = rooms.revealedInvite(thread) {
                Text("You both revealed").font(.headline)
                Text("This is \(invite.name).").foregroundStyle(.secondary)
                Button("Add \(invite.name) to iTeam", systemImage: "person.badge.plus") {
                    router.pendingInvite = invite
                    router.tab = .chats
                }
                .buttonStyle(.glassProminent)
            } else if rooms.iRevealed(thread) {
                Label("You revealed. Waiting for \(other?.alias ?? "them") to reveal too.", systemImage: "hourglass").font(.callout)
            } else if rooms.theyRevealed(thread) {
                Label("\(other?.alias ?? "They") has revealed", systemImage: "eye.fill").font(.headline).foregroundStyle(.orange)
                Text("Reveal yours to connect on iTeam — until then they still don't know who you are.")
                    .font(.callout).multilineTextAlignment(.center).foregroundStyle(.secondary)
            } else {
                Text("Only your room name, gender and picture are visible.")
                    .font(.callout).multilineTextAlignment(.center).foregroundStyle(.secondary)
                Button("Reveal myself", systemImage: "eye") { confirmReveal = true }.buttonStyle(.bordered)
            }
        }
        .frame(maxWidth: .infinity).padding().lookCard()
    }

    private func row(_ m: Rooms.Message) -> some View {
        let mine = m.sndr == me
        return HStack {
            if mine { Spacer(minLength: 40) }
            if m.kind == .reveal {
                Label(mine ? "You revealed your profile" : "\(other?.alias ?? "They") revealed their profile", systemImage: "eye")
                    .font(.caption).foregroundStyle(.secondary).frame(maxWidth: .infinity)
            } else {
                Text(m.text)
                    .padding(.horizontal, 12).padding(.vertical, 8)
                    .background(mine ? AnyShapeStyle(Color.accentColor.opacity(0.85)) : AnyShapeStyle(.regularMaterial),
                                in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .foregroundStyle(mine ? .white : .primary)
            }
            if !mine { Spacer(minLength: 40) }
        }
    }
}


/// While a room chat is on screen, the module's "Connected to" strip steps aside so the message box and Send stay visible.
private struct HidesModuleStrip: ViewModifier {
    @EnvironmentObject var router: Router
    func body(content: Content) -> some View {
        content
            .onAppear { router.chatOpen += 1 }
            .onDisappear { router.chatOpen = max(0, router.chatOpen - 1) }
    }
}
extension View { func hidesModuleStrip() -> some View { modifier(HidesModuleStrip()) } }
