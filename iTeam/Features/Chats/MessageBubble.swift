import SwiftData
import SwiftUI
import UIKit
import AVKit

struct MessageBubble: View {
    let message: Message
    let conv: Conversation
    let showSender: Bool
    let all: [Message]
    var onReply: () -> Void
    var onEdit: () -> Void
    var onTask: () -> Void
    var onOpen: (URL) -> Void
    var onForward: () -> Void = {}
    var onShare: () -> Void = {}

    @EnvironmentObject var engine: SyncEngine
    @EnvironmentObject var router: Router
    @Environment(\.look) private var look

    @Environment(\.colorScheme) private var scheme

    private var mine: Bool { message.senderID == engine.me }
    private static let quickReactions = ["👍", "❤️", "😂", "😮", "🙏", "✅"]

    var body: some View {
        if message.isSystem, let gid = message.gameID {
            Button { router.openItem = Router.OpenItem(kind: "game", module: "", id: gid) } label: {
                Label(message.text, systemImage: "gamecontroller.fill")
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 12).padding(.vertical, 7)
                    .lookFloating(in: Capsule())
            }
            .buttonStyle(.plain)
            .padding(.vertical, 4)
            .frame(maxWidth: .infinity)
        } else if message.isSystem {
            Text(message.text)
                .font(.caption)
                .multilineTextAlignment(.center)
                .foregroundStyle(look.textSecondary)
                .padding(.horizontal, 12).padding(.vertical, 6)
                .lookFloating(in: Capsule())
                .padding(.vertical, 4)
                .frame(maxWidth: .infinity)
        } else {
            HStack(alignment: .bottom) {
                // Loom: every message is stitched to the thread on the left.
                if look.style == .loom {
                    if mine { LoomStitch(color: look.bubbleOutText) } else { LoomStitch(color: LoomColors.of(scheme).thread[LoomColors.pick(conv.id)], width: 16) }
                } else if mine { Spacer(minLength: 50) }
                VStack(alignment: mine ? .trailing : .leading, spacing: 2) {
                    if showSender {
                        Text(engine.name(of: message.senderID)).font(.caption.bold())
                            .foregroundStyle(AvatarView.colors(for: engine.name(of: message.senderID)).first ?? look.accent)
                            .personTheme(message.senderID)
                            .padding(.horizontal, 12)
                    }
                    bubble
                    if !message.reactions.isEmpty { reactionRow }
                }
                if !mine { Spacer(minLength: 50) }
            }
            .padding(.top, showSender ? 6 : 0)
        }
    }

    private var bubble: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let replyID = message.replyToID, let original = all.first(where: { $0.id == replyID }) {
                HStack(spacing: 6) {
                    Rectangle().fill(mine ? look.bubbleOutText.opacity(0.7) : look.accent).frame(width: 3)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(engine.name(of: original.senderID)).font(.caption.bold())
                        Text(original.preview).font(.caption).lineLimit(2)
                    }
                    .opacity(0.85)
                }
                .padding(6)
                .background(Color.black.opacity(0.08), in: RoundedRectangle(cornerRadius: 10))
            }

            if let at = message.showAt, !message.deleted {
                Label(at > .now ? "Magic moment · appears \(at.formatted(date: .abbreviated, time: .shortened))" : "Magic moment",
                      systemImage: "sparkles")
                    .font(.caption2.weight(.semibold)).opacity(0.85)
            }
            if message.expiresAt != nil && !message.deleted {
                Image(systemName: "timer").font(.caption2).opacity(0.6).accessibilityLabel("Disappearing message")
            }
            if message.forwarded && !message.deleted {
                Label("Forwarded", systemImage: "arrowshape.turn.up.right.fill")
                    .font(.caption2.italic()).opacity(0.75)
            }
            if message.deleted {
                Label("This message was deleted", systemImage: "nosign").font(.subheadline.italic()).opacity(0.7)
            } else if let approvalID = message.approvalID {
                ApprovalCard(approvalID: approvalID)
            } else if let pollID = message.pollID {
                PollCard(pollID: pollID)
            } else if message.viewOnce {
                ViewOnceBubble(message: message)
            } else {
                let visual = message.attachments.filter { $0.kind == "image" || $0.kind == "video" }
                if visual.count > 1 {
                    PhotoStackView(refs: visual, onOpen: onOpen)
                    ForEach(message.attachments.filter { $0.kind != "image" && $0.kind != "video" }) { a in
                        AttachmentView(ref: a, onOpen: onOpen)
                    }
                } else {
                    ForEach(message.attachments) { a in
                        AttachmentView(ref: a, onOpen: onOpen)
                    }
                }
                if !message.text.isEmpty {
                    if let call = FaceTime.isLink(message.text) {
                        Button { UIApplication.shared.open(call) } label: {
                            Label("Join video call", systemImage: "video.fill").font(.headline)
                                .padding(.horizontal, 14).padding(.vertical, 10)
                                .background(Color.green, in: Capsule()).foregroundStyle(.white)
                        }
                        .buttonStyle(.plain)
                    } else if let url = LinkPreviewStore.firstURL(in: message.text) {
                        LinkPreviewCard(url: url).frame(maxWidth: 280)
                    }
                    Text(linkified(message.text))
                        .font(.body)
                        .textSelection(.enabled)
                }
            }

            if let taskID = message.taskID { MessageTaskChip(taskID: taskID) }

            footer
        }
        .foregroundStyle(mediaOnly ? look.textSecondary : (mine ? look.bubbleOutText : look.bubbleInText))
        .padding(.horizontal, mediaOnly ? 0 : 12)
        .padding(.vertical, mediaOnly ? 2 : 8)
        .background { if !mediaOnly { background } }
        .contentShape(.contextMenuPreview, RoundedRectangle(cornerRadius: 18, style: .continuous))
        .contextMenu { menu }
        .onTapGesture(count: 2) {
            Haptics.tap()
            engine.react(message, "👍")
        }
    }

    /// Photos / videos with no text: shown bare, like iMessage (no bubble behind them).
    private var mediaOnly: Bool {
        !message.deleted && message.text.isEmpty && message.replyToID == nil && !message.attachments.isEmpty
            && message.attachments.allSatisfy { $0.kind == "image" || $0.kind == "video" }
    }

    @ViewBuilder
    private var background: some View {
        let shape = UnevenRoundedRectangle(topLeadingRadius: 18, bottomLeadingRadius: mine ? 18 : 6,
                                           bottomTrailingRadius: mine ? 6 : 18, topTrailingRadius: 18, style: .continuous)
        if look.style == .loom {
            Color.clear     // words on the thread, no bubble
        } else if look.style == .shape {
            UnevenRoundedRectangle(topLeadingRadius: mine ? 24 : 7, bottomLeadingRadius: 24, bottomTrailingRadius: 24, topTrailingRadius: mine ? 7 : 24, style: .continuous).fill(mine ? look.bubbleOut : AnyShapeStyle(look.bubbleIn))
        } else if look.style == .living && !mine {
            shape.fill(look.bubbleIn)
        } else if mine {
            shape.fill(look.bubbleOut)
        } else if look.glassCards && UserDefaults.standard.object(forKey: "bubble.inColor") == nil {
            Color.clear.glassEffect(look.glassClear ? .clear : .regular, in: shape)
        } else {
            shape.fill(look.bubbleIn)
        }
    }

    private var footer: some View {
        HStack(spacing: 4) {
            if message.editedAt != nil && !message.deleted { Text("edited") }
            Text(message.createdAt.formatted(date: .omitted, time: .shortened))
            if mine { statusIcon }
        }
        .font(.caption2)
        .opacity(0.75)
        .frame(maxWidth: .infinity, alignment: .trailing)
    }

    /// Honest status: a clock until iCloud has it; ticks only after the other side acknowledged.
    @ViewBuilder
    private var statusIcon: some View {
        switch message.status {
        case .queued:
            Image(systemName: "clock").accessibilityLabel("Saved on this device — waiting to sync")
        case .failed:
            Image(systemName: "exclamationmark.circle.fill").foregroundStyle(.red).accessibilityLabel("Not sent")
        case .sent:
            let others = conv.members.map(\.id).filter { $0 != engine.me }
            let marks = conv.receipts
            let read = !others.isEmpty && others.allSatisfy { (marks[$0]?.read ?? .distantPast) >= message.createdAt }
            let delivered = !others.isEmpty && others.allSatisfy { (marks[$0]?.delivered ?? .distantPast) >= message.createdAt }
            if read {
                Image(systemName: "checkmark.circle.fill").accessibilityLabel("Read")
            } else if delivered {
                Image(systemName: "checkmark.circle").accessibilityLabel("Delivered")
            } else {
                Image(systemName: "checkmark").accessibilityLabel("Sent")
            }
        }
    }

    private var reactionRow: some View {
        let counts = Dictionary(grouping: message.reactions.values, by: { $0 }).map { ($0.key, $0.value.count) }.sorted { $0.1 > $1.1 }
        return HStack(spacing: 4) {
            ForEach(counts, id: \.0) { pair in
                Text(pair.1 > 1 ? "\(pair.0) \(pair.1)" : pair.0).font(.caption)
            }
        }
        .padding(.horizontal, 8).padding(.vertical, 3)
        .lookFloating(in: Capsule())
        .offset(y: -4)
        .onTapGesture { engine.react(message, message.reactions[engine.me] ?? "👍") }
    }

    @ViewBuilder
    private var menu: some View {
        if !message.deleted {
            ControlGroup {
                ForEach(Self.quickReactions, id: \.self) { e in
                    Button(e) { engine.react(message, e) }
                }
            }
            .controlGroupStyle(.compactMenu)
            Button("Reply", systemImage: "arrowshape.turn.up.left") { onReply() }
            if !message.text.isEmpty {
                Button("Copy", systemImage: "doc.on.doc") { UIPasteboard.general.string = message.text }
            }
            if message.approvalID == nil && message.pollID == nil && !message.viewOnce && (!message.text.isEmpty || !message.attachments.isEmpty) {
                Button("Forward", systemImage: "arrowshape.turn.up.right") { onForward() }
                Button("Share…", systemImage: "square.and.arrow.up") { onShare() }
            }
            Button("Create Business Task", systemImage: "checklist") { onTask() }
            if mine && !message.text.isEmpty && message.approvalID == nil && message.pollID == nil {
                Button("Edit", systemImage: "pencil") { onEdit() }
            }
            if message.status == .failed {
                Button("Retry sending", systemImage: "arrow.clockwise") { engine.retryFailed() }
            }
            if engine.canUnsend(message) {
                Button(mine ? "Delete for everyone" : "Delete for everyone (admin)", systemImage: "trash", role: .destructive) { engine.unsend(message) }
            }
            Button("Delete for me", systemImage: "trash.slash", role: .destructive) { engine.deleteForMe(message) }
        }
    }

    private func linkified(_ text: String) -> AttributedString {
        var a = AttributedString(text)
        guard let detector = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue) else { return a }
        let ns = text as NSString
        for match in detector.matches(in: text, range: NSRange(location: 0, length: ns.length)) {
            guard let url = match.url, let range = Range(match.range, in: text),
                  let lower = AttributedString.Index(range.lowerBound, within: a),
                  let upper = AttributedString.Index(range.upperBound, within: a) else { continue }
            a[lower..<upper].link = url
            a[lower..<upper].underlineStyle = .single
        }
        return a
    }
}


/// A photo or video that can be opened once; afterwards only "Opened" remains.
struct ViewOnceBubble: View {
    let message: Message
    @EnvironmentObject var engine: SyncEngine
    @State private var url: URL?
    @State private var loading = false
    private var mine: Bool { message.senderID == engine.me }
    private var isVideo: Bool { message.attachments.first?.kind == "video" }

    var body: some View {
        Button {
            guard !mine, !message.openedOnce, let ref = message.attachments.first else { return }
            loading = true
            Task { @MainActor in
                url = try? await Attachments.load(ref)
                loading = false
            }
        } label: {
            HStack(spacing: 8) {
                Image(systemName: message.openedOnce || mine ? "eye.slash" : (isVideo ? "video.circle.fill" : "1.circle.fill")).font(.title2)
                VStack(alignment: .leading, spacing: 1) {
                    Text(mine ? "View-once \(isVideo ? "video" : "photo")" : message.openedOnce ? "Opened" : "Tap to view once").font(.subheadline.weight(.semibold))
                    Text(mine ? "They can open it one time" : message.openedOnce ? "It can't be opened again" : (isVideo ? "Video" : "Photo")).font(.caption2).opacity(0.7)
                }
                if loading { ProgressView().controlSize(.small) }
            }
        }
        .buttonStyle(.plain)
        .fullScreenCover(item: Binding(get: { url.map(OnceURL.init) }, set: { if $0 == nil { close() } })) { u in
            ViewOnceViewer(url: u.url, video: isVideo) { close() }
        }
    }

    private func close() {
        if let url { try? FileManager.default.removeItem(at: url) }
        url = nil
        message.openedOnce = true
        engine.save()
    }
}

struct OnceURL: Identifiable { let url: URL; var id: String { url.path } }

struct ViewOnceViewer: View {
    let url: URL
    let video: Bool
    let done: () -> Void
    var body: some View {
        ZStack(alignment: .topTrailing) {
            Color.black.ignoresSafeArea()
            if video {
                VideoPlayer(player: AVPlayer(url: url)).ignoresSafeArea()
            } else if let img = ImageLoader.file(url, maxPixels: 2400) {
                Image(uiImage: img).resizable().scaledToFit()
            }
            Button { done() } label: { Image(systemName: "xmark.circle.fill").font(.largeTitle).foregroundStyle(.white) }
                .padding()
        }
    }
}


/// The task linked to a message — its own live query, so drawing a bubble never fetches from the database.
private struct MessageTaskChip: View {
    let taskID: String
    @EnvironmentObject var router: Router
    @Query private var found: [TaskItem]
    init(taskID: String) {
        self.taskID = taskID
        _found = Query(filter: #Predicate<TaskItem> { $0.id == taskID })
    }
    var body: some View {
        if let t = found.first {
            Button { router.show(task: taskID) } label: {
                Label(t.deleted ? "Task deleted: \(t.title)" : t.isDone ? "Task done: \(t.title)" : "Task: \(t.title)",
                      systemImage: t.deleted ? "trash" : t.status.icon)
                    .strikethrough(t.deleted)
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 8).padding(.vertical, 4)
                    .background(Color.black.opacity(0.10), in: Capsule())
            }
            .buttonStyle(.plain)
        }
    }
}

/// The stitch from a message to the thread it hangs on (Loom).
struct LoomStitch: View {
    let color: Color
    /// Fixed for their messages; mine reach across to the right.
    var width: CGFloat? = nil
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var on = false
    var body: some View {
        Group {
            if let width { Capsule().fill(color).frame(width: width, height: 3) } else { Capsule().fill(color).frame(minWidth: 34, maxWidth: .infinity).frame(height: 3) }
        }
        .scaleEffect(x: on || still ? 1 : 0, anchor: .leading).padding(.leading, -13).padding(.bottom, 24)
        .onAppear { withAnimation(.timingCurve(0.2, 0.9, 0.3, 1, duration: 0.6)) { on = true } }.accessibilityHidden(true)
    }
}
