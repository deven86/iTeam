import SwiftUI
import StoreKit

/// One-time, well-timed "recommend iTeam" moments. Each shows at most once, never two in a day.
@MainActor
final class Nudges: ObservableObject {
    static let shared = Nudges()
    enum Kind: String { case firstTask, groupMade, projectDone, weekActive, helped }
    @Published var current: Kind?

    private let d = UserDefaults.standard

    func trigger(_ k: Kind) {
        guard current == nil, !d.bool(forKey: "nudge.\(k.rawValue)") else { return }
        let last = d.double(forKey: "nudge.lastAt")
        guard Date.now.timeIntervalSince1970 - last > 86_400 else { return }
        d.set(true, forKey: "nudge.\(k.rawValue)")
        d.set(Date.now.timeIntervalSince1970, forKey: "nudge.lastAt")
        current = k
    }

    /// Called on launch: after a week of use, and later the "Has iTeam helped?" question.
    func onLaunch() {
        if d.double(forKey: "nudge.firstUse") == 0 { d.set(Date.now.timeIntervalSince1970, forKey: "nudge.firstUse") }
        let days = (Date.now.timeIntervalSince1970 - d.double(forKey: "nudge.firstUse")) / 86_400
        if days >= 14 { trigger(.helped) } else if days >= 7 { trigger(.weekActive) }
    }

    var title: String {
        switch current {
        case .firstTask: "Nice — first task done!"
        case .groupMade: "Bring your team into this group"
        case .projectDone: "Share your team's achievement"
        case .weekActive: "Know another team that could use iTeam?"
        case .helped: "Has iTeam made your work easier?"
        case nil: ""
        }
    }
    var subtitle: String {
        switch current {
        case .firstTask: "Invite your colleagues to work together on tasks."
        case .groupMade: "Send them the invite link — iPhone or Android."
        case .projectDone: "Post it in Views or tell your network."
        case .weekActive: "Free, private and works on iPhone and Android."
        case .helped: ""
        case nil: ""
        }
    }
}

struct NudgeCard: View {
    @ObservedObject var n = Nudges.shared
    @Environment(\.requestReview) private var requestReview
    @State private var helpedYes = false
    private let link = URL(string: "https://iteamchat.in/get.html")!

    var body: some View {
        if let k = n.current {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text(n.title).font(.headline)
                    Spacer()
                    Button { n.current = nil } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary) }
                }
                if k == .helped && !helpedYes {
                    HStack {
                        Button("Yes 👍") { helpedYes = true }.buttonStyle(.borderedProminent)
                        Button("Not really") {
                            n.current = nil
                            if let u = URL(string: "mailto:deven86@me.com?subject=iTeam%20feedback") { UIApplication.shared.open(u) }
                        }.buttonStyle(.bordered)
                    }
                } else {
                    if !n.subtitle.isEmpty { Text(n.subtitle).font(.subheadline).foregroundStyle(.secondary) }
                    HStack {
                        ShareLink(item: link, message: Text("I use iTeam for chats, tasks and team work — free and private, on iPhone and Android:")) {
                            Label(k == .helped ? "Share iTeam" : "Invite", systemImage: "square.and.arrow.up")
                        }.buttonStyle(.borderedProminent)
                        if k == .helped {
                            Button("Rate on App Store") { requestReview(); n.current = nil }.buttonStyle(.bordered)
                        }
                    }
                }
            }
            .padding(14)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .padding(.horizontal, 12)
            .padding(.bottom, 90)
            .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}
