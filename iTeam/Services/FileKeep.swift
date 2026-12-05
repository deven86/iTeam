import SwiftUI

/// One wording, used everywhere a person adds or opens files, so everyone knows how long files last.
enum FileKeep {
    static let days = SyncEngine.retentionDays
    /// Short line under places where files are added.
    static let short = "Files stay on iCloud for \(SyncEngine.retentionDays) days. Each phone keeps its own copy once the file is opened there — open important files within \(SyncEngine.retentionDays) days on every phone that needs them."
    /// Full explanation (FAQ, Settings).
    static let full = """
    • When you open a file, this phone keeps its own copy. It opens from the phone after that — even after \(SyncEngine.retentionDays) days and without internet.
    • Files stay on iCloud for \(SyncEngine.retentionDays) days. A phone that never opened a file in that time can't download it any more.
    • A copy on a phone is lost if you tap “Clear downloaded files”, delete or reinstall iTeam, or move to a new phone (a backup keeps chats, not files).
    • Case papers in a Documents folder are saved automatically on every phone that receives them, and “Clear downloaded files” doesn't remove them.
    • For anything important, open it in time on each phone, or keep it in a Documents folder.
    """
}

/// A small, quiet notice: "ⓘ Files stay on iCloud for 45 days…"
struct FileKeepNote: View {
    var text = FileKeep.short
    var body: some View {
        Label(text, systemImage: "clock.badge.exclamationmark").font(.caption2).foregroundStyle(.secondary)
    }
}
