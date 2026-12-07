import SwiftUI

/// After sign-in: "Business / job" or "Personal chat".
/// Business → "What do you do?" adds the matching modules and explains them. Personal → the fun chat features.
/// Both end on the premium chat themes (buy once, yours forever).
struct WelcomeTour: View {
    @EnvironmentObject var modules: ModuleRegistry
    @Environment(\.dismiss) private var dismiss
    @Environment(\.look) private var look
    @AppStorage("onboard.tour.done") private var done = false
    @AppStorage("onboard.mode") private var mode = ""
    @State private var page: Page = .kind
    @State private var step = 0
    @State private var picked: Set<String> = []

    enum Page { case kind, profession, cards, themes }
    struct Card { let icon: String; let title: String; let text: String; var bullets: [String] = []; var colors: [UInt32] = [] }

    struct Profession: Identifiable { let id: String; let title: String; let icon: String; let modules: [ModuleInfo] }

    static let professions: [Profession] = [
        Profession(id: "advocate", title: "Advocate / legal", icon: "building.columns.fill", modules: [ModuleRegistry.legal]),
        Profession(id: "teacher", title: "Teacher / tutor", icon: "graduationcap.fill", modules: [ModuleRegistry.tuition]),
        Profession(id: "trainer", title: "Gym / fitness trainer", icon: "dumbbell.fill", modules: [ModuleRegistry.gymTraining]),
        Profession(id: "doctor", title: "Doctor / clinic", icon: "cross.case.fill", modules: [ModuleRegistry.clinic, ModuleRegistry.doctorPatient]),
        Profession(id: "shop", title: "Shop owner / trader", icon: "indianrupeesign.circle.fill", modules: [ModuleRegistry.khata, ModuleRegistry.financePro]),
        Profession(id: "landlord", title: "Landlord / property", icon: "house.and.flag.fill", modules: [ModuleRegistry.rent]),
        Profession(id: "business", title: "Business owner / employer", icon: "briefcase.fill", modules: [ModuleRegistry.businessPro, ModuleRegistry.financePro]),
        Profession(id: "wellness", title: "Wellness / meditation coach", icon: "leaf.fill", modules: [ModuleRegistry.mindfulness]),
        Profession(id: "pets", title: "Pet parent / vet", icon: "pawprint.fill", modules: [ModuleRegistry.petCare]),
        Profession(id: "builder", title: "Builder / construction", icon: "building.2.fill", modules: [ModuleRegistry.build, ModuleRegistry.stock]),
        Profession(id: "hr", title: "HR / office admin", icon: "person.2.badge.gearshape.fill", modules: [ModuleRegistry.hr, ModuleRegistry.roster]),
        Profession(id: "purchase", title: "Purchase / vendors", icon: "shippingbox.fill", modules: [ModuleRegistry.procurement, ModuleRegistry.vendors]),
        Profession(id: "sales", title: "Sales / leads", icon: "person.line.dotted.person.fill", modules: [ModuleRegistry.crm]),
        Profession(id: "marketing", title: "Marketing / promotions", icon: "megaphone.fill", modules: [ModuleRegistry.marketing]),
        Profession(id: "society", title: "Society / apartment", icon: "building.fill", modules: [ModuleRegistry.society]),
        Profession(id: "family", title: "Family / personal use", icon: "house.fill", modules: []),
        Profession(id: "student", title: "Student", icon: "book.fill", modules: []),
    ]

    static func tab(for moduleID: String) -> Router.TabID? {
        switch moduleID {
        case "gym-training": .gym
        case "business-pro": .tasks
        case "finance-pro", "finance": .finance
        case "mindfulness": .mind
        case "doctor-patient": .doctor
        default: Router.TabID(rawValue: moduleID)
        }
    }

    /// Cards after "What do you do?": one per added module, then the free business basics.
    private var businessCards: [Card] {
        var seen = Set<String>()
        let mods = Self.professions.filter { picked.contains($0.id) }.flatMap(\.modules).filter { seen.insert($0.id).inserted }
        var c = mods.map { Card(icon: $0.icon, title: $0.title, text: $0.tagline, bullets: Array($0.benefits.prefix(3)), colors: $0.colors) }
        c += [
            Card(icon: "checklist", title: "Turn talk into work", text: "Long-press any message → Create Business Task. Assign people, set deadlines and follow up — open tasks show at the top of the chat.",
                 bullets: ["Approvals, meetings and polls from the + in any chat", "Every change is written into the chat, so nobody misses it"], colors: [0x28BEE6, 0x3A5BD9]),
            Card(icon: "building.2.crop.circle.fill", title: "Your company, once", text: "Create your company one time — Attendance, Finance, Stock, Tasks and every other module use the same company and team.",
                 bullets: ["Attendance and Finance are free for life", "Every PDF report carries your company logo"], colors: [0x2EA06E, 0x1E7A55]),
            Card(icon: "bag.fill", title: "The Module Store", text: "Settings → Module Store lists every module. Professional modules are free for your first year — no card needed.",
                 bullets: ["Add or remove modules any time — your data stays", "Pin your two favourites to the bottom bar"], colors: [0x8E54E9, 0x4776E6]),
        ]
        return c
    }

    private let personalCards: [Card] = [
        Card(icon: "bubble.left.and.bubble.right.fill", title: "Private chats", text: "End-to-end encrypted chats and groups with voice notes, photos, view-once media and FaceTime calls.",
             bullets: ["Only the people in the chat can read it", "Tap + in any chat for polls, events and games"], colors: [0x28BEE6, 0x3A5BD9]),
        Card(icon: "sparkles", title: "✨ Magic moments", text: "Write a message now and let it arrive later — a birthday wish at midnight, a reminder in the morning.",
             colors: [0xF2C94C, 0xF2994A]),
        Card(icon: "leaf.fill", title: "Relax", text: "Tap Relax in a chat for a calm 15-minute pause together — no pings, just breathe.",
             colors: [0x5DCAA5, 0x2E9C7E]),
        Card(icon: "gamecontroller.fill", title: "Games: X and O, Fluffy Fight", text: "Play X and O or Fluffy Fight right inside your chats — turn by turn, with friends and family.",
             colors: [0xBB6BD9, 0x6C3EF4]),
        Card(icon: "person.3.sequence.fill", title: "Rooms", text: "Rooms are open spaces for a topic — a trip, a hobby, a family plan — that people can drop into.",
             colors: [0x56CCF2, 0x2F80ED]),
        Card(icon: "circle.dashed.inset.filled", title: "Minis and Views", text: "Share short moments with Minis, and post your news and achievements on Views for the people you choose.",
             colors: [0xFD79A8, 0xE84393]),
        Card(icon: "heart.text.square.fill", title: "Gym & health", text: "iLife Care keeps medicines, doctor visits and family health in one place. Gym & Training tracks workouts, your trainer and progress photos.",
             colors: [0xFF6B6B, 0xD63031]),
    ]

    private var cards: [Card] { mode == "personal" ? personalCards : businessCards }

    var body: some View {
        NavigationStack {
            Group {
                switch page {
                case .kind: kindStep
                case .profession: professionStep
                case .cards: tourStep
                case .themes: themesStep
                }
            }
            .padding()
            .lookScreen()
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Skip") { finish() } } }
        }
        .interactiveDismissDisabled()
    }

    /// First question: work or personal.
    private var kindStep: some View {
        VStack(alignment: .leading, spacing: 16) {
            Spacer()
            Text("How will you use iTeam?").font(.largeTitle.bold())
            Text("We'll set up the app for you. You can use both — this only decides what we show first.").foregroundStyle(look.textSecondary)
            kindButton("business", "briefcase.fill", "Business / job", "Tasks, attendance, finance, stock, clients and more for your work.", [0x28BEE6, 0x3A5BD9])
            kindButton("personal", "heart.circle.fill", "Personal chat", "Private chats with family and friends, games, magic moments and health.", [0xFD79A8, 0xE84393])
            Spacer()
        }
    }

    private func kindButton(_ id: String, _ icon: String, _ title: String, _ text: String, _ colors: [UInt32]) -> some View {
        Button {
            mode = id; step = 0; Haptics.tap()
            withAnimation { page = id == "business" ? .profession : .cards }
        } label: {
            HStack(spacing: 14) {
                Image(systemName: icon).font(.title).foregroundStyle(.white).frame(width: 58, height: 58)
                    .background(LinearGradient(colors: colors.map { Color(hex: $0) }, startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 16))
                VStack(alignment: .leading, spacing: 4) {
                    Text(LocalizedStringKey(title)).font(.headline)
                    Text(LocalizedStringKey(text)).font(.footnote).foregroundStyle(look.textSecondary).multilineTextAlignment(.leading)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right").foregroundStyle(look.textSecondary)
            }
            .padding(14)
            .background(Color.secondary.opacity(0.08), in: RoundedRectangle(cornerRadius: 20))
        }
        .buttonStyle(.plain)
    }

    private var professionStep: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("What do you do?").font(.largeTitle.bold())
                Text("We'll add the tools for your work. Pick any that fit — you can change this later in the Module Store.")
                    .foregroundStyle(look.textSecondary)
                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                    ForEach(Self.professions) { p in
                        Button {
                            if picked.contains(p.id) { picked.remove(p.id) } else { picked.insert(p.id) }
                            Haptics.tap()
                        } label: {
                            VStack(spacing: 6) {
                                Image(systemName: p.icon).font(.title2)
                                Text(LocalizedStringKey(p.title)).font(.footnote.weight(.semibold)).multilineTextAlignment(.center)
                            }
                            .frame(maxWidth: .infinity, minHeight: 84)
                            .padding(6)
                            .background(picked.contains(p.id) ? look.accent.opacity(0.25) : Color.secondary.opacity(0.08), in: RoundedRectangle(cornerRadius: 16))
                            .overlay(RoundedRectangle(cornerRadius: 16).stroke(picked.contains(p.id) ? look.accent : .clear, lineWidth: 2))
                        }
                        .buttonStyle(.plain)
                    }
                }
                let adds = Self.professions.filter { picked.contains($0.id) }.flatMap(\.modules)
                if !adds.isEmpty {
                    Text("Adding: " + Array(Set(adds.map(\.title))).sorted().joined(separator: ", ")).font(.caption).foregroundStyle(look.textSecondary)
                }
                Button {
                    for m in adds { modules.setOn(m, true) }
                    // Put the work module right in the bottom bar for one-tap access.
                    let tabs = adds.compactMap { Self.tab(for: $0.id) }
                    if !tabs.isEmpty {
                        let current = modules.pinned.compactMap(Router.TabID.init(rawValue:))
                        var pins = Array(tabs.prefix(2))
                        for t in current + [.views, .tasks] where !pins.contains(t) && pins.count < ModuleRegistry.maxPinned { pins.append(t) }
                        modules.setPins(pins)
                    }
                    step = 0
                    withAnimation { page = .cards }
                } label: { Text("Continue").frame(maxWidth: .infinity) }
                .buttonStyle(.glassProminent).controlSize(.large)
            }
        }
    }

    private var tourStep: some View {
        let all = cards
        let i = min(step, all.count - 1)
        let c = all[i]
        let colors = c.colors.isEmpty ? [0x28BEE6, 0x3A5BD9] : c.colors
        return VStack(spacing: 18) {
            Spacer()
            Image(systemName: c.icon).font(.system(size: 46)).foregroundStyle(.white).frame(width: 96, height: 96)
                .background(LinearGradient(colors: colors.map { Color(hex: $0) }, startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 26))
            Text(LocalizedStringKey(c.title)).font(.title.bold()).multilineTextAlignment(.center)
            Text(LocalizedStringKey(c.text)).multilineTextAlignment(.center).foregroundStyle(look.textSecondary)
            if !c.bullets.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    ForEach(c.bullets, id: \.self) { b in
                        Label { Text(LocalizedStringKey(b)).font(.subheadline) } icon: { Image(systemName: "checkmark.circle.fill").foregroundStyle(look.accent) }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .lookCard()
            }
            HStack(spacing: 6) { ForEach(0..<all.count, id: \.self) { j in Circle().fill(j == i ? look.accent : Color.secondary.opacity(0.3)).frame(width: 8, height: 8) } }
            Spacer()
            Button {
                Haptics.tap()
                if step < all.count - 1 { withAnimation { step += 1 } } else { withAnimation { page = .themes } }
            } label: { Text("Next").frame(maxWidth: .infinity) }
            .buttonStyle(.glassProminent).controlSize(.large)
            Button("Back") { withAnimation { if step > 0 { step -= 1 } else { page = mode == "business" ? .profession : .kind } } }
                .font(.footnote)
        }
    }

    /// Paid chat-box themes shown big and animated, to tempt a purchase. Only themes already on sale.
    static let showcase = ["marble", "jetsunset", "champagne", "yacht", "ruby", "goldbars", "marinedrive", "moonlake"]

    private var themesStep: some View {
        let themes = Self.showcase.compactMap { s in RewardTheme.paid.first { $0.slug == s } }
        return ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Make your chats beautiful").font(.largeTitle.bold())
                Text("Premium chat themes — buy once, yours forever on all your devices. Everyone sees your theme on your chat card.")
                    .foregroundStyle(look.textSecondary)
                ForEach(themes) { th in
                    VStack(alignment: .leading, spacing: 6) {
                        ThemeScene(theme: th, animated: true)
                            .frame(height: 110)
                            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous)
                                .stroke((th.tier?.luxury ?? false) ? Color(hex: 0xC99A3E) : .clear, lineWidth: 2))
                        HStack {
                            Text(th.name).font(.subheadline.weight(.semibold))
                            Spacer()
                            if let t = th.tier { Text("\(t.title) · \(t.fallbackPrice)").font(.caption.weight(.bold)).foregroundStyle(t.luxury ? Color(hex: 0xC99A3E) : Color(hex: 0x2EA06E)) }
                        }
                    }
                }
                NavigationLink { RewardsView() } label: {
                    Label("See all themes and buy", systemImage: "paintpalette.fill").frame(maxWidth: .infinity)
                }
                .buttonStyle(.glass).controlSize(.large)
                Button { finish() } label: { Text("Start using iTeam").frame(maxWidth: .infinity) }
                    .buttonStyle(.glassProminent).controlSize(.large)
                if mode == "business" {
                    Button("Open the Module Store now") { finish(); Task { @MainActor in try? await Task.sleep(for: .milliseconds(500)); Router.shared.openModuleStore = true } }
                        .font(.footnote).frame(maxWidth: .infinity)
                }
            }
        }
    }

    private func finish() {
        done = true
        Haptics.success()
        dismiss()
    }
}
