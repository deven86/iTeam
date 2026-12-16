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

/// A list on A4 with a QR code beside every line (tasks, requirements…): scan a line to open that item in iTeam.
/// A phone that is not part of the item's chat or company does not hold it, so it opens as "not a member".
enum QRListPDF {
    struct Row { let code: String; let title: String; let lines: [String] }

    @MainActor static func make(title: String, subtitle: String, sections: [(title: String, rows: [Row])], fileName: String) -> URL? {
        let page = CGRect(x: 0, y: 0, width: 595, height: 842)
        let left: CGFloat = 40, right: CGFloat = 555, rowH: CGFloat = 58
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(fileName.replacingOccurrences(of: "/", with: "-") + ".pdf")
        let renderer = UIGraphicsPDFRenderer(bounds: page)
        do {
            try renderer.writePDF(to: url) { ctx in
                var y: CGFloat = 0, pageNo = 0
                func text(_ s: String, _ p: CGPoint, _ font: UIFont, _ color: UIColor = .black, width: CGFloat = 430) {
                    (s as NSString).draw(with: CGRect(x: p.x, y: p.y, width: width, height: 30), options: [.usesLineFragmentOrigin, .truncatesLastVisibleLine],
                                         attributes: [.font: font, .foregroundColor: color], context: nil)
                }
                func newPage() {
                    ctx.beginPage(); pageNo += 1
                    PDFMaker.logo.draw(in: CGRect(x: left, y: 24, width: 26, height: 26))
                    text("iTeam", CGPoint(x: left + 32, y: 30), .boldSystemFont(ofSize: 13))
                    text("Page \(pageNo)", CGPoint(x: right - 50, y: 32), .systemFont(ofSize: 8), .gray, width: 50)
                    text(String(localized: "Scan a code with the phone camera or in iTeam. Only people who are part of it can open it."), CGPoint(x: left, y: 812), .systemFont(ofSize: 7.5), .gray, width: 515)
                    y = 62
                    if pageNo == 1 {
                        text(title, CGPoint(x: left, y: y), .boldSystemFont(ofSize: 17), width: 515); y += 24
                        text(subtitle, CGPoint(x: left, y: y), .systemFont(ofSize: 9), .darkGray, width: 515); y += 20
                    }
                }
                newPage()
                for s in sections where !s.rows.isEmpty {
                    if y > 760 { newPage() }
                    text("\(s.title) (\(s.rows.count))", CGPoint(x: left, y: y + 4), .boldSystemFont(ofSize: 12), width: 515); y += 24
                    for r in s.rows {
                        if y + rowH > 800 { newPage() }
                        QRCode.image(r.code)?.draw(in: CGRect(x: left, y: y, width: 48, height: 48))
                        text(r.title, CGPoint(x: left + 58, y: y + 2), .boldSystemFont(ofSize: 10.5), width: 455)
                        text(r.lines.filter { !$0.isEmpty }.joined(separator: "\n"), CGPoint(x: left + 58, y: y + 17), .systemFont(ofSize: 8.5), .darkGray, width: 455)
                        UIColor(white: 0.88, alpha: 1).setStroke()
                        let line = UIBezierPath(); line.move(to: CGPoint(x: left, y: y + rowH - 5)); line.addLine(to: CGPoint(x: right, y: y + rowH - 5)); line.lineWidth = 0.5; line.stroke()
                        y += rowH
                    }
                    y += 6
                }
            }
            return url
        } catch { return nil }
    }
}

/// One scan button for the whole app (Chats, beside the updates, 16 Dec 2026): reads any iTeam QR — a task, a stock
/// sticker or requirement, an item, a module, an invite — and opens it; a web link opens in the browser; anything
/// else is shown with Copy. It opens only what this phone holds, as the camera route does.
struct ScanAnyButton: View {
    @EnvironmentObject var router: Router
    @Environment(\.openURL) private var openURL
    @Environment(\.look) private var look
    @State private var scanning = false
    @State private var other: String?

    var body: some View {
        Button { scanning = true } label: {
            VStack(spacing: 4) {
                Image(systemName: "qrcode.viewfinder").font(.title2.weight(.semibold))
                Text("Scan").font(.caption2.weight(.semibold))
            }
            .foregroundStyle(look.accent)
            .frame(width: 64, height: 62)
            .background(look.accent.opacity(0.10), in: RoundedRectangle(cornerRadius: 16))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Scan a QR code")
        .sheet(isPresented: $scanning) {
            CodeScanSheet(title: "Scan", hint: "A task QR, a stock sticker, a requirement or any iTeam code.") { text in
                // The scanner closes first; the item opens once it has gone.
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { route(text) }
            }
        }
        .alert("Not an iTeam code", isPresented: Binding(get: { other != nil }, set: { if !$0 { other = nil } })) {
            Button("Copy") { UIPasteboard.general.string = other; other = nil }
            Button("OK", role: .cancel) { other = nil }
        } message: { Text(other ?? "") }
    }

    private func route(_ text: String) {
        if let id = BuildQR.id(from: text) { router.openItem = .init(kind: "build", module: "", id: id); return }
        if let u = URL(string: text), u.scheme == "iteam" { router.handle(u); return }
        if let u = URL(string: text), u.scheme == "https" || u.scheme == "http" { openURL(u); return }
        other = text
    }
}
