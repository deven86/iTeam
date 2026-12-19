import CryptoKit
import Foundation
import SwiftData

/// "Link a computer or phone" (19 Dec 2026), like WhatsApp Web. The new device (a Windows PC or an Android phone) shows
/// a QR code holding a one-time id and its public key. This iPhone seals the account's security key for that key
/// (X25519 → HKDF-SHA256 → ChaChaPoly) and approves the code on our server, which only passes the sealed box on.
/// The device is then part of this account — the same chats, matters and meetings — and gets the history from here.
extension SyncEngine {
    enum LinkError: LocalizedError {
        case notACode, noKey, noServer
        var errorDescription: String? {
            switch self {
            case .notACode: return String(localized: "That isn't an iTeam link code. On the computer choose “Link with my iPhone”.")
            case .noKey: return String(localized: "This iPhone has no security key yet. Open your chats once, then try again.")
            case .noServer: return String(localized: "Linking needs iTeam's server. Turn on Settings → Talk to users on other phones.")
            }
        }
    }

    /// Is this text a link code from a computer or phone?
    static func isLinkCode(_ text: String) -> Bool { text.hasPrefix("iteam-link:") }

    /// Links the device that showed `qr`. Returns its kind ("windows", "android"…).
    func linkDevice(qr: String) async throws -> String {
        let parts = qr.split(separator: ":", omittingEmptySubsequences: false).map(String.init)
        guard parts.count == 3, parts[0] == "iteam-link", !parts[1].isEmpty,
              let raw = Data(base64Encoded: parts[2]), raw.count == 32 else { throw LinkError.notACode }
        guard let identity = E2E.identity else { throw LinkError.noKey }
        guard RelayClient.shared.isOn else { throw LinkError.noServer }
        let pair = parts[1]
        let theirs = try Curve25519.KeyAgreement.PublicKey(rawRepresentation: raw)
        let eph = Curve25519.KeyAgreement.PrivateKey()
        let key = try eph.sharedSecretFromKeyAgreement(with: theirs)
            .hkdfDerivedSymmetricKey(using: SHA256.self, salt: Data("iteam-pair-v1:\(pair)".utf8),
                                     sharedInfo: Data("iteam-pair-v1".utf8), outputByteCount: 32)
        let payload: [String: String] = ["me": me, "name": myName, "identity": identity.rawRepresentation.base64EncodedString(),
                                         "pub": E2E.publicKeyString(identity)]
        let sealed = try ChaChaPoly.seal(try JSONSerialization.data(withJSONObject: payload), using: key).combined
        let kind = try await RelayClient.shared.approvePair(pair, pub: parts[2], from: eph.publicKey.rawRepresentation.base64EncodedString(),
                                                            box: sealed.base64EncodedString())
        sendHistoryToMyDevices()
        return kind
    }

    /// History for my newly linked device: group keys, company data, my finance and my own records (mineAnswer), then
    /// every chat — its details (groups), messages of the last 180 days (at most 2,000 per chat), tasks, module records
    /// and meetings. In bundles of about 300 KB, which travel in the bulk lane behind anything live.
    func sendHistoryToMyDevices() {
        guard isSetUp, let context else { return }
        UserDefaults.standard.set(0.0, forKey: "mine.answered")
        mineAnswer()
        let since = Date.now.addingTimeInterval(-180 * 86_400)
        let convs = ((try? context.fetch(FetchDescriptor<Conversation>())) ?? []).filter { !$0.left && !$0.isDemo }
        for conv in convs {
            let cid = conv.id
            var events: [Event] = []
            if conv.isGroup {
                let g = GroupPayload(title: conv.title, members: conv.members, avatar: conv.avatar, keyVersion: conv.keyVersion,
                                     reply: conv.replyRule.isEmpty ? "all" : conv.replyRule,
                                     off: conv.toolsOff.split(separator: ",").map(String.init))
                events.append(Event(id: UUID().uuidString, conv: cid, from: me, at: .now, body: .group(g)))
            }
            let fetched = (try? context.fetch(FetchDescriptor<Message>(predicate: #Predicate { $0.convID == cid && !$0.deleted && !$0.isSystem && $0.createdAt > since },
                                                                       sortBy: [SortDescriptor(\.createdAt)]))) ?? []
            let msgs = fetched.filter { !$0.viewOnce && !$0.magicPending && $0.expiresAt == nil && !$0.senderID.isEmpty }.suffix(2000)
            for m in msgs {
                let p = MessagePayload(id: m.id, text: m.text, replyTo: m.replyToID, attachments: m.attachments, fwd: m.forwarded ? true : nil)
                events.append(Event(id: m.id, conv: cid, from: m.senderID, at: m.createdAt, body: .message(p)))
            }
            let convKey: String? = cid
            for t in (try? context.fetch(FetchDescriptor<TaskItem>(predicate: #Predicate { $0.convID == convKey && !$0.deleted }))) ?? [] {
                events.append(Event(id: UUID().uuidString, conv: cid, from: t.createdBy, at: t.updatedAt, body: .task(t.payload)))
            }
            let recs = ((try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.convID == cid && !$0.deleted }))) ?? [])
                .filter { !$0.id.hasPrefix("tlog_") && !$0.ownerID.isEmpty }
            for r in recs.filter({ $0.parentID.isEmpty }) + recs.filter({ !$0.parentID.isEmpty }) {
                events.append(Event(id: UUID().uuidString, conv: cid, from: r.ownerID, at: r.updatedAt, body: .biz(BizPayload(r))))
            }
            for mt in (try? context.fetch(FetchDescriptor<Meeting>(predicate: #Predicate { $0.convID == cid && !$0.deleted }))) ?? [] {
                events.append(Event(id: UUID().uuidString, conv: cid, from: mt.createdBy.isEmpty ? me : mt.createdBy, at: mt.updatedAt, body: .meeting(MeetingPayload(mt))))
            }
            if events.isEmpty { continue }
            var batch: [Event] = []
            var size = 0
            func sendBatch() {
                guard !batch.isEmpty else { return }
                _ = send(.replay(ReplayPayload(items: batch, mine: true)), convID: cid, recipients: [], keyVersion: conv.keyVersion, loud: false)
                batch = []; size = 0
            }
            for ev in events {
                let n = Packed.encode(ev).count + 50
                if n > 600_000 { continue }
                if !batch.isEmpty && (size + n > 300_000 || batch.count >= 200) { sendBatch() }
                batch.append(ev); size += n
            }
            sendBatch()
        }
        save()
    }
}
