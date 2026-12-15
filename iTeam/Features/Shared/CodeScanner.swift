import SwiftUI
import VisionKit
import Vision

/// Live camera scanner for printed barcodes (books, shop items) and QR codes.
struct CodeScanner: UIViewControllerRepresentable {
    var onFound: (String) -> Void

    static var available: Bool { DataScannerViewController.isSupported && DataScannerViewController.isAvailable }

    func makeUIViewController(context: Context) -> DataScannerViewController {
        let vc = DataScannerViewController(recognizedDataTypes: [.barcode(symbologies: [.ean13, .ean8, .upce, .code128, .code39, .qr])],
                                           qualityLevel: .balanced, recognizesMultipleItems: false,
                                           isHighFrameRateTrackingEnabled: false, isHighlightingEnabled: true)
        vc.delegate = context.coordinator
        try? vc.startScanning()
        return vc
    }

    func updateUIViewController(_ vc: DataScannerViewController, context: Context) {}

    static func dismantleUIViewController(_ vc: DataScannerViewController, coordinator: Coordinator) { vc.stopScanning() }

    func makeCoordinator() -> Coordinator { Coordinator(onFound: onFound) }

    final class Coordinator: NSObject, DataScannerViewControllerDelegate {
        let onFound: (String) -> Void
        init(onFound: @escaping (String) -> Void) { self.onFound = onFound }

        func dataScanner(_ dataScanner: DataScannerViewController, didAdd addedItems: [RecognizedItem], allItems: [RecognizedItem]) {
            for item in addedItems {
                if case .barcode(let code) = item, let text = code.payloadStringValue, !text.isEmpty { onFound(text) }
            }
        }
    }
}

/// A sheet that scans one code, or lets the person type it when the camera can't read it.
struct CodeScanSheet: View {
    let title: LocalizedStringKey
    let hint: LocalizedStringKey
    var onFound: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var typed = ""
    @State private var done = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 14) {
                if CodeScanner.available {
                    ZStack {
                        CodeScanner { text in finish(text) }
                            .clipShape(RoundedRectangle(cornerRadius: 22))
                        RoundedRectangle(cornerRadius: 22).stroke(.white.opacity(0.7), lineWidth: 2).padding(40)
                    }
                    .frame(maxHeight: 380)
                } else {
                    Text("The camera scanner isn't available on this device. Type the number printed under the barcode.")
                        .font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.center).padding()
                }
                Text(hint).font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center)
                HStack {
                    TextField("Or type the number", text: $typed).textFieldStyle(.roundedBorder).autocorrectionDisabled().textInputAutocapitalization(.never)
                    Button("Use") { finish(typed) }.buttonStyle(.glassProminent).disabled(typed.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                Spacer()
            }
            .padding()
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }

    private func finish(_ text: String) {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !done, !t.isEmpty else { return }
        done = true
        Haptics.success()
        dismiss()
        onFound(t)
    }
}

/// A4 sheets of QR labels: 3 × 7 per page, each with the code, a bold name and two small lines.
enum QRLabels {
    struct Label { let code: String; let title: String; let lines: [String] }

    @MainActor static func pdf(_ labels: [Label], fileName: String, footer: String = "Scan in iTeam") -> URL? {
        guard !labels.isEmpty else { return nil }
        let page = CGRect(x: 0, y: 0, width: 595, height: 842)
        let cols = 3, rows = 7
        let margin: CGFloat = 18
        let w = (page.width - margin * 2) / CGFloat(cols), h = (page.height - margin * 2) / CGFloat(rows)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(fileName + ".pdf")
        let renderer = UIGraphicsPDFRenderer(bounds: page)
        do {
            try renderer.writePDF(to: url) { ctx in
                for (i, l) in labels.enumerated() {
                    if i % (cols * rows) == 0 { ctx.beginPage() }
                    let slot = i % (cols * rows)
                    let cell = CGRect(x: margin + CGFloat(slot % cols) * w, y: margin + CGFloat(slot / cols) * h, width: w, height: h).insetBy(dx: 4, dy: 4)
                    UIColor.lightGray.setStroke()
                    let path = UIBezierPath(roundedRect: cell, cornerRadius: 8)
                    path.setLineDash([3, 3], count: 2, phase: 0)
                    path.stroke()
                    let side = cell.height - 16
                    QRCode.image(l.code)?.draw(in: CGRect(x: cell.minX + 8, y: cell.minY + 8, width: side, height: side))
                    let textRect = CGRect(x: cell.minX + side + 14, y: cell.minY + 10, width: cell.width - side - 20, height: cell.height - 20)
                    let text = NSMutableAttributedString(string: l.title + "\n", attributes: [.font: UIFont.boldSystemFont(ofSize: 10)])
                    text.append(NSAttributedString(string: (l.lines.filter { !$0.isEmpty } + [footer]).joined(separator: "\n"),
                                                   attributes: [.font: UIFont.systemFont(ofSize: 7.5), .foregroundColor: UIColor.darkGray]))
                    text.draw(in: textRect)
                }
            }
            return url
        } catch { return nil }
    }
}
