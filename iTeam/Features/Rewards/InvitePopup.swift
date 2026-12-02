import SwiftUI

/// The "Recommend iTeam" popup: shown once every N days (owner panel → Invite popup), closable with ✕.
@MainActor
final class InvitePrompt: ObservableObject {
    static let shared = InvitePrompt()
    @Published var show = false
    private let key = "invite.lastShown"

    /// Called a few seconds after launch: shows the popup when it's due.
    func checkDue(config: Admin.Config) {
        let days = config.inviteDays ?? 1
        guard days > 0 else { return }
        let last = UserDefaults.standard.double(forKey: key)
        let due = last == 0 || Date.now.timeIntervalSince1970 - last >= Double(days) * 86_400 - 3_600
        guard due else { return }
        UserDefaults.standard.set(Date.now.timeIntervalSince1970, forKey: key)
        show = true
    }
}

struct InvitePopup: View {
    @EnvironmentObject var engine: SyncEngine
    @ObservedObject private var rewards = Rewards.shared
    @Environment(\.dismiss) private var dismiss
    @State private var appear = false
    @State private var copied = false

    private var code: String { Rewards.code(for: engine.me) }
    /// The chat box offered: the owner's pick (Owner panel), or — once I've earned it — the next one I haven't.
    private var peacock: RewardTheme? {
        let picked = RewardTheme.byID(Admin.shared.config.inviteTheme ?? RewardTheme.peacockID)
        if let p = picked, !rewards.isUnlocked(p) || rewards.allUnlocked { return p }
        return rewards.nextLocked ?? picked
    }
    private var goal: Int { max(1, peacock?.unlockAt ?? 5) }
    private var themeName: String { peacock?.name ?? "Peacock" }
    private var message: String {
        "Join me on iTeam Chat 💬 — private chat, teams, tasks & business in one app (iPhone and Android).\n" +
        "Download: https://iteamchat.in\nUse my reference code \(code) when you join 🎁"
    }

    var body: some View {
        ZStack(alignment: .topTrailing) {
            ScrollView {
                VStack(spacing: 18) {
                    AppLogo(size: 64)
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        .shadow(color: .black.opacity(0.15), radius: 10, y: 4)
                        .padding(.top, 28)
                    Text("Recommend iTeam to family & friends")
                        .font(.title2.bold()).multilineTextAlignment(.center)
                    Text("…and win rewards 🎁")
                        .font(.title3.weight(.heavy))
                        .foregroundStyle(LinearGradient(colors: [Color(hex: 0xF0567A), Color(hex: 0x7B3FE4)], startPoint: .leading, endPoint: .trailing))

                    // The reward: an animated Peacock chat box, popping in.
                    rewardCard
                        .scaleEffect(appear ? 1 : 0.6)
                        .opacity(appear ? 1 : 0)
                        .rotation3DEffect(.degrees(appear ? 0 : -18), axis: (x: 1, y: 0, z: 0))
                    Text("When \(goal) people join with your code, the \(themeName) chat box is yours — everyone sees it on your card.")
                        .font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center)
                    ProgressView(value: Double(min(rewards.referrals, goal)), total: Double(goal)) {
                        Text("\(min(rewards.referrals, goal)) of \(goal) joined").font(.caption.weight(.semibold))
                    }
                    .tint(Color(hex: 0x1D9E75))

                    VStack(spacing: 6) {
                        Text("Your reference code").font(.caption).foregroundStyle(.secondary)
                        Button {
                            UIPasteboard.general.string = code; copied = true; Haptics.success()
                        } label: {
                            HStack {
                                Text(code).font(.system(.title, design: .monospaced).weight(.bold)).kerning(4)
                                Image(systemName: copied ? "checkmark.circle.fill" : "doc.on.doc")
                            }
                            .padding(.horizontal, 22).padding(.vertical, 10)
                            .background(Color(hex: 0x7B3FE4).opacity(0.1), in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }

                    ShareLink(item: message) {
                        Label("Share with family & friends", systemImage: "square.and.arrow.up")
                            .font(.headline).frame(maxWidth: .infinity).padding(.vertical, 8)
                    }
                    .buttonStyle(.glassProminent)
                    .simultaneousGesture(TapGesture().onEnded { Haptics.big() })
                }
                .padding(.horizontal, 24).padding(.bottom, 24)
            }
            Button { dismiss() } label: {
                Image(systemName: "xmark").font(.headline).padding(10)
            }
            .buttonStyle(.glass)
            .padding(14)
            .accessibilityLabel("Close")
        }
        .task {
            await rewards.refresh(me: engine.me)
            withAnimation(.spring(response: 0.7, dampingFraction: 0.6).delay(0.25)) { appear = true }
        }
    }

    private var rewardCard: some View {
        ZStack(alignment: .leading) {
            if let peacock { ThemeScene(theme: peacock) }
            HStack(spacing: 12) {
                Circle().fill(.white.opacity(0.92)).frame(width: 44, height: 44)
                    .overlay(Text(String(engine.myName.prefix(1)).uppercased()).font(.headline).foregroundStyle(Color(hex: 0x7F77DD)))
                VStack(alignment: .leading, spacing: 3) {
                    Text(engine.myName.isEmpty ? "You" : engine.myName).font(.headline).foregroundStyle(.white)
                    Text("🎁 \(themeName) chat box unlocked!").font(.subheadline).foregroundStyle(.white.opacity(0.9))
                }
                Spacer()
                Image(systemName: "crown.fill").foregroundStyle(Color(hex: 0xFAC775)).padding(.trailing, 6)
            }
            .padding(.horizontal, 14)
        }
        .frame(height: 86)
        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
        .shadow(color: Color(hex: 0x0E6B6B).opacity(0.45), radius: 14, y: 6)
    }
}
