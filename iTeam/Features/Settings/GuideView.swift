import SwiftUI
import PDFKit

/// "How to use iTeam": the user guide PDF that ships inside the app (tools/guide builds it; rebuild it with every change).
struct GuideView: View {
    private var url: URL? { Bundle.main.url(forResource: "iTeamGuide", withExtension: "pdf") }

    var body: some View {
        Group {
            if let url { GuidePDF(url: url).ignoresSafeArea(edges: .bottom) }
            else { ContentUnavailableView("Guide not found", systemImage: "book.closed", description: Text("Update iTeam to get the guide.")) }
        }
        .navigationTitle("How to use iTeam")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let url {
                ToolbarItem(placement: .topBarTrailing) { ShareLink(item: url) { Image(systemName: "square.and.arrow.up") } }
            }
        }
    }
}

private struct GuidePDF: UIViewRepresentable {
    let url: URL

    func makeUIView(context: Context) -> PDFView {
        let v = PDFView()
        v.autoScales = true
        v.displayMode = .singlePageContinuous
        v.displayDirection = .vertical
        v.document = PDFDocument(url: url)
        return v
    }
    func updateUIView(_ v: PDFView, context: Context) {}
}
