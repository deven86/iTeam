import SwiftUI
import PhotosUI

// MARK: - Latest offers (11 Dec 2026)
// The owner writes offers in the Owner panel → Latest offers. They are saved in the shared owner settings
// (the "iteam-config" record), so every iPhone and Android phone reads the same list.
// A new offer pops up for 3 seconds; after that it waits in the small curved "Offers" tab at the top.
// Free theme trials start from the person's own tap and run on their phone only (Apple rule: no codes that unlock purchases).

struct Offer: Codable, Identifiable, Hashable {
    var id: String = UUID().uuidString
    var title: String = ""
    var text: String = ""
    /// The offer is shown until this date.
    var until: Date = .now.addingTimeInterval(7 * 86400)
    /// Small JPEG, base64 (≤ ~120 KB).
    var photo: String? = nil
    /// Video link (YouTube, Instagram…), opened in the browser.
    var video: String? = nil
    var button: String? = nil
    var link: String? = nil
    /// A reference code people can copy (for a shop, an event…). It never unlocks anything inside iTeam.
    var code: String? = nil
    /// Signature chat box themes given free for `trialDays` from the person's tap.
    var themes: [String]? = nil
    var trialDays: Int? = nil
    var pollQ: String? = nil
    var poll: [String]? = nil
    var off: Bool? = nil

    var live: Bool { off != true && until > .now }
    var hasTrial: Bool { !(themes ?? []).isEmpty }
}

/// Free theme trials: slug → end date, kept on this phone.
enum OfferTrial {
    private static func key(_ slug: String) -> String { "offer.trial." + slug }
    static func until(_ slug: String) -> Date? {
        let t = UserDefaults.standard.double(forKey: key(slug)); return t > 0 ? Date(timeIntervalSince1970: t) : nil
    }
    static func on(_ slug: String?) -> Bool { slug.flatMap(until).map { $0 > .now } ?? false }
    /// Starts once per offer; tapping again never extends it.
    static func start(_ o: Offer) {
        let started = "offer.started." + o.id
        guard !UserDefaults.standard.bool(forKey: started) else { return }
        UserDefaults.standard.set(true, forKey: started)
        let end = Date.now.addingTimeInterval(Double(o.trialDays ?? 7) * 86400).timeIntervalSince1970
        for s in o.themes ?? [] where (until(s)?.timeIntervalSince1970 ?? 0) < end { UserDefaults.standard.set(end, forKey: key(s)) }
        Rewards.shared.objectWillChange.send(); Store.shared.objectWillChange.send()
    }
    static func started(_ o: Offer) -> Bool { UserDefaults.standard.bool(forKey: "offer.started." + o.id) }
}

@MainActor
final class OfferCenter: ObservableObject {
    static let shared = OfferCenter()
    @Published var popup: Offer?
    @Published var showList = false
    @Published var voted: [String: String] = (UserDefaults.standard.dictionary(forKey: "offer.voted") as? [String: String]) ?? [:]

    var live: [Offer] { (Admin.shared.config.offers ?? []).filter(\.live) }

    /// After launch: pop up the newest offer this phone hasn't seen yet.
    func checkNew() {
        let seen = Set(UserDefaults.standard.stringArray(forKey: "offer.seen") ?? [])
        guard let o = live.last(where: { !seen.contains($0.id) }) else { return }
        UserDefaults.standard.set(Array(seen) + [o.id], forKey: "offer.seen")
        withAnimation(.spring) { popup = o }
    }

    /// Votes go to iTeam's server (Android and iPhone count together). One vote per person per poll.
    func vote(_ o: Offer, _ choice: String) async -> Bool {
        let me = SyncEngine.shared.me
        if !RelayClient.shared.isOn { do { try await RelayClient.shared.join(me: me) } catch { return false } }
        do {
            try await RelayClient.shared.pubSave("OfferVote", id: "ov-\(o.id)-\(me)", fields: ["offer": o.id, "choice": choice])
            voted[o.id] = choice; UserDefaults.standard.set(voted, forKey: "offer.voted"); return true
        } catch { return false }
    }

    func results(_ o: Offer) async -> [String: Int] {
        let recs = await RelayClient.shared.pubQuery("OfferVote", eq: ["offer": o.id], limit: 5000)
        var out: [String: Int] = [:]
        for r in recs { if let c = r.value("choice") as? String { out[c, default: 0] += 1 } }
        return out
    }
}

// MARK: - Pop-up (3 seconds) and the curved top tab

struct OfferCard: View {
    let offer: Offer
    var compact = false
    var close: (() -> Void)? = nil
    @ObservedObject private var center = OfferCenter.shared
    @Environment(\.openURL) private var openURL
    @State private var copied = false
    @State private var sending = false
    @State private var failed = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top) {
                Text("🎁 " + offer.title).font(.headline.weight(.heavy))
                Spacer()
                if let close { Button { close() } label: { Image(systemName: "xmark.circle.fill").font(.title3).foregroundStyle(.secondary) }.accessibilityLabel("Close") }
            }
            if let p = offer.photo, let d = Data(base64Encoded: p), let ui = UIImage(data: d) {
                Image(uiImage: ui).resizable().scaledToFill().frame(maxWidth: .infinity).frame(height: compact ? 120 : 170).clipShape(.rect(cornerRadius: 14))
            }
            if !offer.text.isEmpty { Text(offer.text).font(.subheadline) }
            Text(endsText).font(.caption.weight(.semibold)).foregroundStyle(.orange)
            actions
        }
        .padding(16)
        .background(.regularMaterial, in: .rect(cornerRadius: 22))
        .overlay(RoundedRectangle(cornerRadius: 22).stroke(LinearGradient(colors: [.orange, .pink, .purple], startPoint: .leading, endPoint: .trailing), lineWidth: 1.5))
    }

    private var endsText: String {
        let days = Int(ceil(offer.until.timeIntervalSinceNow / 86400))
        return days <= 1 ? String(localized: "Ends today") : String(localized: "Ends in \(days) days")
    }

    @ViewBuilder private var actions: some View {
        if offer.hasTrial {
            let started = OfferTrial.started(offer)
            Button {
                OfferTrial.start(offer); Haptics.success()
            } label: {
                Label(started ? String(localized: "Free themes are on — try them in Settings → Chat box") : String(localized: "Try free for \(offer.trialDays ?? 7) days"),
                      systemImage: started ? "checkmark.seal.fill" : "sparkles").frame(maxWidth: .infinity)
            }
            .buttonStyle(.glassProminent).disabled(started)
            Text("The \(offer.trialDays ?? 7) days start when you tap. Nothing to pay; the themes simply lock again after that.").font(.caption2).foregroundStyle(.secondary)
        }
        if let b = offer.button, !b.isEmpty, let l = offer.link, let u = URL(string: l.hasPrefix("http") ? l : "https://" + l) {
            Button { openURL(u) } label: { Label(b, systemImage: "arrow.up.right").frame(maxWidth: .infinity) }.buttonStyle(.glass)
        }
        if let v = offer.video, !v.isEmpty, let u = URL(string: v.hasPrefix("http") ? v : "https://" + v) {
            Button { openURL(u) } label: { Label("Watch the video", systemImage: "play.rectangle.fill").frame(maxWidth: .infinity) }.buttonStyle(.glass)
        }
        if let c = offer.code, !c.isEmpty {
            Button { UIPasteboard.general.string = c; copied = true; Haptics.tap() } label: {
                HStack { Text("Code").font(.caption); Text(c).font(.body.monospaced().weight(.bold)); Spacer(); Image(systemName: copied ? "checkmark" : "doc.on.doc") }
                    .padding(10).background(.orange.opacity(0.12), in: .rect(cornerRadius: 12))
            }.buttonStyle(.plain)
        }
        if let opts = offer.poll, !opts.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                if let q = offer.pollQ, !q.isEmpty { Text(q).font(.subheadline.weight(.semibold)) }
                ForEach(opts, id: \.self) { o in
                    let mine = center.voted[offer.id] == o
                    Button {
                        sending = true
                        Task { failed = !(await center.vote(offer, o)); sending = false; if !failed { Haptics.success() } }
                    } label: {
                        HStack { Text(o); Spacer(); if mine { Image(systemName: "checkmark.circle.fill") } }
                            .padding(10).background((mine ? Color.accentColor : .secondary).opacity(0.14), in: .rect(cornerRadius: 12))
                    }.buttonStyle(.plain).disabled(sending)
                }
                if failed { Text("Couldn't send your vote. Check the internet and try again.").font(.caption2).foregroundStyle(.red) }
            }
        }
    }
}

/// The pop-up: punchy, disappears after 3 seconds unless touched.
struct OfferPopupLayer: View {
    @ObservedObject private var center = OfferCenter.shared
    @State private var held = false
    var body: some View {
        ZStack(alignment: .top) {
            if let o = center.popup {
                OfferCard(offer: o, compact: true) { dismiss() }
                    .padding(.horizontal, 14).padding(.top, 6)
                    .transition(.move(edge: .top).combined(with: .opacity))
                    .simultaneousGesture(TapGesture().onEnded { held = true })
                    .task(id: o.id) {
                        held = false
                        try? await Task.sleep(for: .seconds(3))
                        if !held { dismiss() }
                    }
            }
        }
        .animation(.spring, value: center.popup)
    }
    private func dismiss() { withAnimation(.spring) { center.popup = nil } }
}

/// Shown on the chat list while any offer is live.
struct OfferTabSlot: View {
    @ObservedObject private var center = OfferCenter.shared
    @ObservedObject private var admin = Admin.shared
    var body: some View {
        if !center.live.isEmpty {
            OfferTab(count: center.live.count) { center.showList = true }
                .sheet(isPresented: $center.showList) { OffersListView().presentationDetents([.medium, .large]) }
        }
    }
}

/// Small curved tab hanging from the top edge: "🎁 Offers · 2".
struct OfferTab: View {
    let count: Int
    let open: () -> Void
    var body: some View {
        Button(action: open) {
            HStack(spacing: 4) {
                Text("🎁"); Text("Offers · \(count)").font(.caption2.weight(.bold)); Image(systemName: "chevron.down").font(.caption2.weight(.bold))
            }
            .padding(.horizontal, 12).padding(.vertical, 4)
            .foregroundStyle(.white)
            .background(LinearGradient(colors: [.orange, .pink], startPoint: .leading, endPoint: .trailing),
                        in: UnevenRoundedRectangle(bottomLeadingRadius: 14, bottomTrailingRadius: 14))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Offers, \(count)")
    }
}

struct OffersListView: View {
    @ObservedObject private var center = OfferCenter.shared
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    ForEach(center.live.reversed()) { OfferCard(offer: $0) }
                    if center.live.isEmpty { ContentUnavailableView("No offers right now", systemImage: "gift") }
                }.padding()
            }
            .navigationTitle("Latest offers")
        }
    }
}

// MARK: - Owner panel → Latest offers

struct LatestOffersAdmin: View {
    @ObservedObject private var admin = Admin.shared
    @State private var editing: Offer?
    var body: some View {
        List {
            Section {
                Button { editing = Offer() } label: { Label("New offer", systemImage: "plus.circle.fill") }
            } footer: { Text("A new offer pops up for 3 seconds on every iPhone and Android phone, then waits in the small Offers tab at the top until it ends.") }
            Section("Offers") {
                ForEach((admin.config.offers ?? []).reversed()) { o in
                    Button { editing = o } label: {
                        VStack(alignment: .leading) {
                            Text(o.title).font(.headline)
                            Text(o.live ? String(localized: "Live until \(o.until.formatted(date: .abbreviated, time: .omitted))") : String(localized: "Ended or switched off"))
                                .font(.caption).foregroundStyle(o.live ? .green : .secondary)
                        }
                    }.foregroundStyle(.primary)
                }
                if (admin.config.offers ?? []).isEmpty { Text("No offers yet.").foregroundStyle(.secondary) }
            }
        }
        .navigationTitle("Latest offers")
        .sheet(item: $editing) { OfferEditor(offer: $0) }
    }
}

struct OfferEditor: View {
    @State var offer: Offer
    @ObservedObject private var admin = Admin.shared
    @Environment(\.dismiss) private var dismiss
    @State private var days = 7
    @State private var pick: PhotosPickerItem?
    @State private var pollText = ""
    @State private var results: [String: Int] = [:]
    @State private var saving = false

    private var isNew: Bool { !(admin.config.offers ?? []).contains { $0.id == offer.id } }

    var body: some View {
        NavigationStack {
            Form {
                Section("Offer") {
                    TextField("Title (e.g. 3 themes free for a week)", text: $offer.title)
                    TextField("Short punchy line", text: $offer.text, axis: .vertical).lineLimit(2...4)
                    Stepper("Runs for \(days) days", value: $days, in: 1...90)
                    Toggle("Switched on", isOn: Binding(get: { offer.off != true }, set: { offer.off = $0 ? nil : true }))
                }
                Section("Photo or video") {
                    PhotosPicker(selection: $pick, matching: .images) { Label(offer.photo == nil ? "Add a photo" : "Change photo", systemImage: "photo") }
                    if offer.photo != nil { Button("Remove photo", role: .destructive) { offer.photo = nil } }
                    TextField("Video link (YouTube, Instagram…)", text: bind(\.video)).keyboardType(.URL).textInputAutocapitalization(.never)
                }
                Section {
                    TextField("Button text (e.g. Book now)", text: bind(\.button))
                    TextField("Button link", text: bind(\.link)).keyboardType(.URL).textInputAutocapitalization(.never)
                    TextField("Reference code to copy", text: bind(\.code)).textInputAutocapitalization(.characters)
                } header: { Text("Button and code") } footer: {
                    Text("A reference code is only for copying (a shop, an event). Apple doesn't allow codes that unlock themes or modules inside the app.")
                }
                Section {
                    ForEach(SceneSpecs.boxes) { b in
                        Toggle(b.name, isOn: Binding(get: { (offer.themes ?? []).contains(b.slug) }, set: { on in
                            var t = offer.themes ?? []; t.removeAll { $0 == b.slug }; if on { t.append(b.slug) }; offer.themes = t.isEmpty ? nil : t
                        }))
                    }
                    if offer.hasTrial { Stepper("Free for \(offer.trialDays ?? 7) days from the tap", value: Binding(get: { offer.trialDays ?? 7 }, set: { offer.trialDays = $0 }), in: 1...30) }
                } header: { Text("Free chat box themes") }
                Section {
                    TextField("Poll question", text: bind(\.pollQ))
                    TextField("Choices, one per line", text: $pollText, axis: .vertical).lineLimit(2...6)
                    if !results.isEmpty {
                        ForEach(results.sorted { $0.value > $1.value }, id: \.key) { LabeledContent($0.key, value: "\($0.value)") }
                    }
                } header: { Text("Poll") }
                if !isNew {
                    Section { Button("Delete offer", role: .destructive) { save(delete: true) } }
                }
            }
            .navigationTitle(isNew ? "New offer" : "Edit offer")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Publish") { save() }.disabled(offer.title.trimmingCharacters(in: .whitespaces).isEmpty || saving) }
            }
            .onAppear {
                days = max(1, Int(ceil(offer.until.timeIntervalSinceNow / 86400)))
                pollText = (offer.poll ?? []).joined(separator: "\n")
            }
            .task { if !isNew && offer.poll != nil { results = await OfferCenter.shared.results(offer) } }
            .onChange(of: pick) { _, item in
                Task {
                    guard let d = try? await item?.loadTransferable(type: Data.self), let ui = UIImage(data: d) else { return }
                    offer.photo = Self.small(ui)?.base64EncodedString()
                }
            }
        }
    }

    private func bind(_ k: WritableKeyPath<Offer, String?>) -> Binding<String> {
        Binding(get: { offer[keyPath: k] ?? "" }, set: { offer[keyPath: k] = $0.isEmpty ? nil : $0 })
    }

    /// Keeps the shared settings record small: ≤ 900 px wide and ~120 KB.
    static func small(_ img: UIImage) -> Data? {
        let w = min(900, img.size.width), sz = CGSize(width: w, height: img.size.height * w / max(img.size.width, 1))
        let r = UIGraphicsImageRenderer(size: sz).image { _ in img.draw(in: CGRect(origin: .zero, size: sz)) }
        var q = 0.7
        var d = r.jpegData(compressionQuality: q)
        while let x = d, x.count > 120_000, q > 0.2 { q -= 0.15; d = r.jpegData(compressionQuality: q) }
        return d
    }

    private func save(delete: Bool = false) {
        saving = true
        offer.title = offer.title.trimmingCharacters(in: .whitespaces)
        offer.until = Calendar.current.startOfDay(for: .now).addingTimeInterval(Double(days) * 86400 - 1)
        let opts = pollText.split(separator: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        offer.poll = opts.isEmpty ? nil : opts
        var list = admin.config.offers ?? []
        list.removeAll { $0.id == offer.id }
        if !delete { list.append(offer) }
        // Ended offers older than 60 days are dropped so the shared record stays small.
        list.removeAll { $0.until < .now.addingTimeInterval(-60 * 86400) }
        admin.config.offers = list
        Task { await admin.saveConfig(); saving = false; Haptics.success(); dismiss() }
    }
}
