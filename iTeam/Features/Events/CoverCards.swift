import SwiftUI
import SwiftData
import PhotosUI
import ImagePlayground

// Events and trips as swipe cards with a display picture (21 Dec 2026, from the designs of 20 Dec).
// The picture is the newest photo in the event's or trip's own album, so everyone in its chat sees the same one.
// "Make a picture" opens Apple's Image Playground (on iPhones with Apple Intelligence) with the title as the idea;
// what the person chooses there goes into the album. Without a photo the card is drawn in colours from its name.

/// A card with the owner's display picture (or drawn colours) behind white text at the bottom.
private let coverPalettes: [[Color]] = [
    [Color(red: 0.31, green: 0.27, blue: 0.90), Color(red: 0.58, green: 0.20, blue: 0.92)],
    [Color(red: 0.05, green: 0.65, blue: 0.91), Color(red: 0.15, green: 0.39, blue: 0.92)],
    [Color(red: 0.98, green: 0.45, blue: 0.09), Color(red: 0.86, green: 0.15, blue: 0.47)],
    [Color(red: 0.02, green: 0.59, blue: 0.41), Color(red: 0.05, green: 0.58, blue: 0.53)],
    [Color(red: 0.88, green: 0.11, blue: 0.28), Color(red: 0.49, green: 0.23, blue: 0.93)],
    [Color(red: 0.13, green: 0.58, blue: 0.69), Color(red: 0.43, green: 0.84, blue: 0.93)],
]

struct CoverCard<Content: View>: View {
    private let seed: String
    private let symbol: String
    private let content: () -> Content
    @Query private var items: [AlbumItem]

    init(owner: String, symbol: String, @ViewBuilder content: @escaping () -> Content) {
        self.seed = owner
        self.symbol = symbol
        self.content = content
        var d = FetchDescriptor<AlbumItem>(predicate: #Predicate { $0.owner == owner && !$0.deleted }, sortBy: [SortDescriptor(\AlbumItem.at, order: .reverse)])
        d.fetchLimit = 6
        _items = Query(d)
    }


    private var palette: [Color] {
        let n = seed.unicodeScalars.reduce(0) { ($0 &* 31 &+ Int($1.value)) & 0xFFFF }
        return coverPalettes[n % coverPalettes.count]
    }

    private var picture: UIImage? {
        for a in items {
            guard let ref = a.ref, ref.kind != "video", let t = ref.thumb else { continue }
            if let img = ImageLoader.data(t, maxPixels: 700) { return img }
        }
        return nil
    }

    var body: some View {
        let img = picture
        ZStack(alignment: .bottomLeading) {
            LinearGradient(colors: palette, startPoint: .topLeading, endPoint: .bottomTrailing)
            if let img {
                Color.clear.overlay(Image(uiImage: img).resizable().scaledToFill()).clipped()
            } else {
                Image(systemName: symbol).font(.system(size: 62)).foregroundStyle(Color.white.opacity(0.32))
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing).padding(18)
            }
            LinearGradient(colors: [Color.clear, Color.black.opacity(0.72)], startPoint: .center, endPoint: .bottom)
            VStack(alignment: .leading, spacing: 6) { content() }
                .foregroundStyle(Color.white)
                .padding(18)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .frame(maxWidth: .infinity)
        .clipShape(RoundedRectangle(cornerRadius: 28))
    }
}

private struct WhitePill: View {
    let text: String
    var body: some View {
        Text(text).font(.caption.weight(.semibold)).lineLimit(1)
            .padding(.horizontal, 10).padding(.vertical, 4)
            .background(Color.white.opacity(0.22), in: Capsule())
    }
}

enum CoverSymbol {
    static func event(_ title: String) -> String {
        let t = title.lowercased()
        if t.contains("birthday") || t.contains("bday") { return "birthday.cake.fill" }
        if t.contains("wedding") || t.contains("marriage") { return "heart.fill" }
        if t.contains("meet") || t.contains("review") || t.contains("agm") { return "person.3.fill" }
        if t.contains("trip") || t.contains("tour") || t.contains("picnic") { return "suitcase.fill" }
        if t.contains("dinner") || t.contains("lunch") || t.contains("party") { return "fork.knife" }
        return "party.popper.fill"
    }
}

/// One event's card.
struct EventCoverCard: View {
    let event: InviteEvent
    @EnvironmentObject var engine: SyncEngine

    private var dayWord: String? {
        let cal = Calendar.current
        let d = cal.dateComponents([.day], from: cal.startOfDay(for: .now), to: cal.startOfDay(for: event.start)).day ?? 0
        if d == 0 { return String(localized: "Today") }
        if d == 1 { return String(localized: "Tomorrow") }
        if d > 1 && d <= 30 { return "\(d) " + String(localized: "days") }
        return nil
    }

    var body: some View {
        let answers = event.rsvps
        let going = answers.values.filter { $0 == "going" }.count
        let maybe = answers.values.filter { $0 == "maybe" }.count
        let no = answers.values.filter { $0 == "no" }.count
        let chat = engine.conversation(event.convID)?.title ?? ""
        CoverCard(owner: event.id, symbol: CoverSymbol.event(event.title)) {
            HStack(spacing: 6) {
                WhitePill(text: event.start.formatted(date: .abbreviated, time: .shortened))
                if let dayWord { WhitePill(text: dayWord) }
            }
            Text(event.title).font(.title2.bold()).lineLimit(2)
            if !event.place.isEmpty { Label(event.place, systemImage: "mappin.and.ellipse").font(.subheadline).lineLimit(1) }
            if !chat.isEmpty { Text(chat).font(.caption).opacity(0.85).lineLimit(1) }
            HStack(spacing: 6) {
                WhitePill(text: "✅ \(going)")
                WhitePill(text: "🤔 \(maybe)")
                WhitePill(text: "✋ \(no)")
            }
        }
    }
}

/// Upcoming events to swipe through; a tap opens the event.
/// Which card was tapped. The screen that holds the deck opens it (see below).
struct CoverOpen: Identifiable, Hashable { let id: String }

// 21 Dec 2026 fix: the cards used to be links inside the swipe view. Opening a second screen from there
// (event → album) froze the app, so a card is now a plain button and the screen around the deck does the opening.
struct EventSwipeCards: View {
    let events: [InviteEvent]
    @Binding var open: CoverOpen?

    var body: some View {
        TabView {
            ForEach(events) { ev in
                Button { open = CoverOpen(id: ev.id) } label: { EventCoverCard(event: ev).frame(height: 290) }
                    .buttonStyle(.plain)
                    .padding(.horizontal, 16)
                    .padding(.bottom, 40)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: events.count > 1 ? .always : .never))
        .indexViewStyle(.page(backgroundDisplayMode: .always))
        .frame(height: 340)
    }
}

/// One trip's card.
struct TripCoverCard: View {
    let trip: BizRecord
    let entries: Int
    let spent: Double

    var body: some View {
        CoverCard(owner: trip.id, symbol: "airplane.departure") {
            HStack(spacing: 6) {
                if let d = trip.date ?? trip.due { WhitePill(text: d.formatted(date: .abbreviated, time: .omitted)) }
                if !trip.status.isEmpty { WhitePill(text: trip.status) }
            }
            Text(trip.title.isEmpty ? String(localized: "Trip") : trip.title).font(.title2.bold()).lineLimit(2)
            if !trip.subtitle.isEmpty { Label(trip.subtitle, systemImage: "mappin.and.ellipse").font(.subheadline).lineLimit(1) }
            HStack(spacing: 6) {
                if entries > 0 { WhitePill(text: "\(entries) " + String(localized: "entries")) }
                if spent != 0 { WhitePill(text: String(localized: "Spent") + ": " + Fin.money(abs(spent))) }
            }
        }
    }
}

/// Trips to swipe through; a tap opens the trip.
struct TripSwipeCards: View {
    let spec: BizSpec
    let all: [BizRecord]
    @Binding var open: CoverOpen?

    private var trips: [BizRecord] {
        all.filter { $0.parentID.isEmpty && !$0.deleted }.sorted { ($0.date ?? $0.createdAt) > ($1.date ?? $1.createdAt) }
    }

    private func card(_ t: BizRecord) -> some View {
        let kids = all.filter { $0.parentID == t.id && !$0.deleted }
        let spent = kids.reduce(0.0) { $0 + $1.amount }
        return Button { open = CoverOpen(id: t.id) } label: {
            TripCoverCard(trip: t, entries: kids.count, spent: spent).frame(height: 260)
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 16)
        .padding(.bottom, 40)
    }

    var body: some View {
        let list = trips
        if !list.isEmpty {
            TabView { ForEach(list) { t in card(t) } }
                .tabViewStyle(.page(indexDisplayMode: list.count > 1 ? .always : .never))
                .indexViewStyle(.page(backgroundDisplayMode: .always))
                .frame(height: 310)
        }
    }
}

/// "Make a picture" (Apple's Image Playground, where the iPhone has it) and "Choose a photo". Either goes into the
/// event's or trip's album and becomes its display picture for everyone in the chat.
struct CoverPictureButtons: View {
    let owner: String
    let convID: String
    let idea: String
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.supportsImagePlayground) private var canMake
    @State private var making = false
    @State private var pick: PhotosPickerItem?
    @State private var busy = false

    var body: some View {
        HStack(spacing: 10) {
            if canMake {
                Button { making = true } label: { Label("Make a picture", systemImage: "wand.and.stars") }
                    .buttonStyle(.bordered)
            }
            PhotosPicker(selection: $pick, matching: .images) { Label("Choose a photo", systemImage: "photo") }
                .buttonStyle(.bordered)
            if busy { ProgressView() }
        }
        .font(.subheadline)
        .imagePlaygroundSheet(isPresented: $making, concept: idea, onCompletion: { url in
            if let d = try? Data(contentsOf: url) { add(d) }
        })
        .onChange(of: pick) { _, item in
            guard let item else { return }
            Task { @MainActor in
                if let d = try? await item.loadTransferable(type: Data.self) { add(d) }
                pick = nil
            }
        }
    }

    private func add(_ d: Data) {
        busy = true
        if let p = try? Attachments.prepareImage(d) {
            engine.albumAdd([p.ref], owner: owner, convID: convID, uploads: [p.upload.0: p.upload.1])
            Haptics.success()
        }
        busy = false
    }
}

// MARK: - Whose event or trip (21 Dec 2026)

/// "Personal" or one of my companies, for an event or a trip. Its expenses and payments go to that book by default.
struct WhoseSection: View {
    @Binding var company: String
    @EnvironmentObject var engine: SyncEngine

    var body: some View {
        let books: [(id: String, name: String)] = engine.crmCompanies()
        Section {
            Picker("Company", selection: $company) {
                Text("Personal").tag("")
                ForEach(books, id: \.id) { b in Text(b.name).tag(b.id) }
                if !company.isEmpty && !books.contains(where: { $0.id == company }) { Text("Company").tag(company) }
            }
        } footer: {
            Text(books.isEmpty ? "You are not in a company yet. Create one in Attendance or Finance and it appears here."
                 : company.isEmpty ? "Its money goes to your Personal book in Finance." : "Its money goes to this company's book in Finance, after its Accounts confirm it.")
        }
    }
}

/// The company an event or a trip belongs to, as one line (nothing for Personal).
struct WhoseLabel: View {
    let company: String
    @EnvironmentObject var engine: SyncEngine

    var body: some View {
        if !company.isEmpty {
            let name = engine.crmCompanies().first(where: { $0.id == company })?.name ?? String(localized: "Company")
            Label(name, systemImage: "building.2").font(.subheadline)
        }
    }
}
