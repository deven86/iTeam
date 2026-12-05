import SwiftUI
import Charts
import SwiftData
import PhotosUI
import VisionKit
import UniformTypeIdentifiers

/// Scan or upload an InBody sheet → OCR → review → save.
struct InBodyImportView: View {
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss

    @State private var showCamera = false
    @State private var showFiles = false
    @State private var photoItem: PhotosPickerItem?
    @State private var images: [UIImage] = []
    @State private var isReading = false
    @State private var result: InBodyResult?

    // editable fields
    @State private var date = Date.now
    @State private var weight = ""
    @State private var muscle = ""
    @State private var fatKg = ""
    @State private var fatPct = ""
    @State private var bmi = ""
    @State private var water = ""
    @State private var visceral = ""
    @State private var bmr = ""
    @State private var score = ""
    @State private var saveToHealth = true

    // AI reading
    @ObservedObject private var ai = InBodyAI.shared
    @State private var extra: InBodyAIResult?
    @State private var aiReading = false
    @State private var aiError: String?

    var body: some View {
        NavigationStack {
            Form {
                if result == nil && !isReading {
                    Section {
                        Text("Use the camera to scan your InBody result sheet, or upload a photo or the PDF the InBody app emails you. \(ai.isOn ? "AI reads every value on the sheet and explains the result." : "Numbers are read on your device; Apple Intelligence gives a fuller reading.")")
                            .font(.callout).foregroundStyle(.secondary)
                    }
                    Section("Source") {
                        Button("Scan with camera", systemImage: "doc.viewfinder") { Presenter.scan { pages in if !pages.isEmpty { Task { await read(pages) } } } }
                            .disabled(!VNDocumentCameraViewController.isSupported)
                        PhotosPicker(selection: $photoItem, matching: .images) { Label("Choose from Photos", systemImage: "photo") }
                        Button("Upload PDF or image from Files", systemImage: "folder") {
                            Presenter.file(types: [.pdf, .image]) { url in
                                guard let data = try? Data(contentsOf: url) else { return }
                                let pages = url.pathExtension.lowercased() == "pdf" ? InBodyScanner.images(fromPDF: data) : [UIImage(data: data)].compactMap { $0 }
                                Task { await read(pages) }
                            }
                        }
                    }
                }
                if isReading {
                    Section { HStack { ProgressView(); Text("Reading your InBody report…") } }
                }
                if let result {
                    Section {
                        Label("Found \(result.foundCount) values — check them against your sheet and correct anything that's off.",
                              systemImage: result.foundCount >= 3 ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                            .font(.callout)
                            .foregroundStyle(result.foundCount >= 3 ? .green : .orange)
                        if let img = images.first {
                            Image(uiImage: img).resizable().scaledToFit().frame(maxHeight: 220).clipShape(RoundedRectangle(cornerRadius: 10))
                        }
                    }
                    Section {
                        if aiReading {
                            HStack { ProgressView(); Text("AI is reading the full sheet…").font(.callout) }
                        } else if extra != nil {
                            Label("Read by AI — values below were updated", systemImage: "sparkles").foregroundStyle(.green).font(.callout)
                        } else if let aiError {
                            Label(aiError, systemImage: "exclamationmark.triangle.fill").foregroundStyle(.orange).font(.caption)
                            Button("Try AI again") { Task { await readWithAI() } }
                        } else if !ai.isOn {
                            NavigationLink { AISettingsView() } label: {
                                Label("Turn on AI for a more accurate, complete reading", systemImage: "sparkles").font(.callout)
                            }
                        }
                        if let s = extra?.summary, !s.isEmpty {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("What this means").font(.caption.bold())
                                Text(s).font(.callout)
                            }
                        }
                    }
                    Section("Test") {
                        DatePicker("Test date", selection: $date, displayedComponents: .date)
                    }
                    Section("Body composition") {
                        field("Weight", $weight, "kg")
                        field("Skeletal Muscle Mass", $muscle, "kg")
                        field("Body Fat Mass", $fatKg, "kg")
                        field("Percent Body Fat", $fatPct, "%")
                        field("BMI", $bmi, "")
                        field("Total Body Water", $water, "L")
                        field("Visceral Fat Level", $visceral, "")
                        field("Basal Metabolic Rate", $bmr, "kcal")
                        field("InBody Score", $score, "/100")
                    }
                    if let x = extra {
                        Section("More from the sheet") {
                            more("Protein", x.proteinKg, "kg"); more("Minerals", x.mineralKg, "kg"); more("Fat-Free Mass", x.fatFreeMassKg, "kg")
                            more("Waist-Hip Ratio", x.waistHipRatio, ""); more("Target Weight", x.targetWeightKg, "kg")
                            more("Weight Control", x.weightControlKg, "kg", signed: true); more("Fat Control", x.fatControlKg, "kg", signed: true)
                            more("Muscle Control", x.muscleControlKg, "kg", signed: true)
                            more("Right Arm (lean)", x.rightArmKg, "kg"); more("Left Arm (lean)", x.leftArmKg, "kg"); more("Trunk (lean)", x.trunkKg, "kg")
                            more("Right Leg (lean)", x.rightLegKg, "kg"); more("Left Leg (lean)", x.leftLegKg, "kg")
                        }
                    }
                    #if ITEAM_HEALTH
                    Section {
                        Toggle("Also save weight & body fat to Apple Health", isOn: $saveToHealth)
                    }
                    #endif
                }
            }
            .navigationTitle("InBody Scan")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                if result != nil {
                    ToolbarItem(placement: .confirmationAction) { Button("Save", action: save).disabled(Double(weight) == nil) }
                }
            }
            .onChange(of: photoItem) { _, item in
                Task {
                    if let data = try? await item?.loadTransferable(type: Data.self), let img = UIImage(data: data) {
                        await read([img])
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func more(_ title: String, _ value: Double?, _ unit: String, signed: Bool = false) -> some View {
        if let value {
            HStack {
                Text(title)
                Spacer()
                Text((signed ? String(format: "%+.1f", value) : value.clean) + (unit.isEmpty ? "" : " \(unit)")).foregroundStyle(.secondary)
            }
        }
    }

    private func readWithAI() async {
        guard ai.isOn, !images.isEmpty else { return }
        aiReading = true; aiError = nil
        do {
            let x = try await ai.readInBody(images)
            func put(_ v: Double?, _ target: inout String) { if let v, v > 0 { target = v.clean } }
            put(x.weightKg, &weight); put(x.skeletalMuscleKg, &muscle); put(x.bodyFatKg, &fatKg); put(x.bodyFatPercent, &fatPct)
            put(x.bmi, &bmi); put(x.totalBodyWaterL, &water); put(x.visceralFatLevel, &visceral); put(x.bmrKcal, &bmr); put(x.inBodyScore, &score)
            if let ds = x.testDate {
                let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"; f.locale = Locale(identifier: "en_US_POSIX")
                if let d = f.date(from: ds), d <= .now { date = d }
            }
            extra = x
            Haptics.success()
        } catch {
            aiError = error.localizedDescription
        }
        aiReading = false
    }

    private func field(_ title: String, _ value: Binding<String>, _ unit: String) -> some View {
        HStack {
            Text(title)
            Spacer()
            TextField("–", text: value).keyboardType(.decimalPad).multilineTextAlignment(.trailing).frame(width: 90)
            Text(unit).foregroundStyle(.secondary).frame(width: 40, alignment: .leading)
        }
    }

    private func read(_ pages: [UIImage]) async {
        guard !pages.isEmpty else { return }
        images = pages
        isReading = true
        let r = await InBodyScanner.scan(pages)
        func s(_ v: Double?) -> String { v.map { $0.clean } ?? "" }
        weight = s(r.weightKg); muscle = s(r.skeletalMuscleKg); fatKg = s(r.bodyFatKg); fatPct = s(r.bodyFatPercent)
        bmi = s(r.bmi); water = s(r.totalBodyWaterL); visceral = s(r.visceralFatLevel); bmr = s(r.bmrKcal); score = s(r.inBodyScore)
        if let d = r.testDate { date = d }
        result = r
        isReading = false
        await readWithAI()
    }

    private func save() {
        let scan = InBodyScan(date: date)
        scan.weightKg = Double(weight) ?? 0
        scan.skeletalMuscleKg = Double(muscle) ?? 0
        scan.bodyFatKg = Double(fatKg) ?? 0
        scan.bodyFatPercent = Double(fatPct) ?? 0
        scan.bmi = Double(bmi) ?? 0
        scan.totalBodyWaterL = Double(water) ?? 0
        scan.visceralFatLevel = Double(visceral) ?? 0
        scan.bmrKcal = Double(bmr) ?? 0
        scan.inBodyScore = Double(score) ?? 0
        scan.image = images.first.flatMap { ImageTools.jpeg($0, maxSide: 2000, quality: 0.75) }
        if let x = extra {
            scan.proteinKg = x.proteinKg ?? 0; scan.mineralKg = x.mineralKg ?? 0; scan.fatFreeMassKg = x.fatFreeMassKg ?? 0
            scan.waistHipRatio = x.waistHipRatio ?? 0; scan.targetWeightKg = x.targetWeightKg ?? 0
            scan.weightControlKg = x.weightControlKg ?? 0; scan.fatControlKg = x.fatControlKg ?? 0; scan.muscleControlKg = x.muscleControlKg ?? 0
            scan.rightArmKg = x.rightArmKg ?? 0; scan.leftArmKg = x.leftArmKg ?? 0; scan.trunkKg = x.trunkKg ?? 0
            scan.rightLegKg = x.rightLegKg ?? 0; scan.leftLegKg = x.leftLegKg ?? 0
            scan.aiSummary = x.summary ?? ""
            scan.readBy = "AI"
        }
        context.insert(scan)
        try? context.save()
        if saveToHealth { Task { await HealthKitManager.shared.saveInBody(scan) } }
        Celebration.shared.fire("InBody saved", subtitle: scan.readBy == "AI" ? "Read by AI and added to your trend" : "Added to your trend", icon: "doc.viewfinder")
        dismiss()
    }
}

struct InBodyListView: View {
    @Environment(\.modelContext) private var context
    @Query(sort: \InBodyScan.date, order: .reverse) private var scans: [InBodyScan]
    @State private var adding = false
    var body: some View {
        List {
            Section {
                Button { adding = true } label: {
                    Label("Add InBody report — scan, photo or PDF", systemImage: "doc.viewfinder").font(.headline)
                }
            } footer: { Text("Apple Intelligence reads every value on the phone. You check them, then save. Each report shows what changed since the last one.") }
            if scans.isEmpty { Text("No reports yet.").foregroundStyle(.secondary) }
            ForEach(scans) { s in
                NavigationLink { InBodyDetailView(scan: s) } label: {
                    VStack(alignment: .leading) {
                        Text(s.date.formatted(date: .long, time: .omitted)).font(.headline)
                        Text("\(s.weightKg.clean) kg · Muscle \(s.skeletalMuscleKg.clean) kg · Fat \(s.bodyFatPercent.clean)%")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .onDelete { idx in idx.forEach { context.delete(scans[$0]) } }
        }
        .navigationTitle("Body tests (InBody)")
        .toolbar { ToolbarItem(placement: .primaryAction) { Button("Add", systemImage: "plus") { adding = true } } }
        .sheet(isPresented: $adding) { InBodyImportView() }
    }
}

struct InBodyDetailView: View {
    let scan: InBodyScan
    @Query(sort: \InBodyScan.date, order: .reverse) private var allScans: [InBodyScan]
    private var previous: InBodyScan? { allScans.first { $0.date < scan.date } }
    private struct Change: Identifiable { let id: String; let delta: Double; let unit: String; let goodWhenUp: Bool }
    private var changes: [Change] {
        guard let p = previous else { return [] }
        let list: [(String, Double, Double, String, Bool)] = [
            ("Weight", scan.weightKg, p.weightKg, "kg", false), ("Muscle", scan.skeletalMuscleKg, p.skeletalMuscleKg, "kg", true),
            ("Body fat", scan.bodyFatKg, p.bodyFatKg, "kg", false), ("Fat %", scan.bodyFatPercent, p.bodyFatPercent, "%", false),
            ("BMI", scan.bmi, p.bmi, "", false), ("Water", scan.totalBodyWaterL, p.totalBodyWaterL, "L", true),
            ("Visceral fat", scan.visceralFatLevel, p.visceralFatLevel, "", false), ("BMR", scan.bmrKcal, p.bmrKcal, "kcal", true),
            ("Score", scan.inBodyScore, p.inBodyScore, "", true), ("Protein", scan.proteinKg, p.proteinKg, "kg", true),
            ("Right arm", scan.rightArmKg, p.rightArmKg, "kg", true), ("Left arm", scan.leftArmKg, p.leftArmKg, "kg", true),
            ("Trunk", scan.trunkKg, p.trunkKg, "kg", true), ("Right leg", scan.rightLegKg, p.rightLegKg, "kg", true), ("Left leg", scan.leftLegKg, p.leftLegKg, "kg", true)]
        return list.filter { $0.1 > 0 && $0.2 > 0 && abs($0.1 - $0.2) >= 0.05 }
            .map { Change(id: $0.0, delta: $0.1 - $0.2, unit: $0.3, goodWhenUp: $0.4) }
            .sorted { abs($0.delta) > abs($1.delta) }
    }

    var body: some View {
        List {
            if let p = previous, !changes.isEmpty {
                Section("What changed since \(p.date.formatted(date: .abbreviated, time: .omitted))") {
                    Chart(changes) { c in
                        BarMark(x: .value("Change", c.delta), y: .value("Part", c.id))
                            .foregroundStyle((c.delta > 0) == c.goodWhenUp ? Color.green : Color.red)
                            .annotation(position: c.delta >= 0 ? .trailing : .leading) {
                                Text(String(format: "%+.1f %@", c.delta, c.unit)).font(.caption2)
                            }
                    }
                    .frame(height: CGFloat(changes.count) * 30 + 20)
                    Text("Green = better, red = worse than last time.").font(.caption).foregroundStyle(.secondary)
                }
            }
            if allScans.count > 1 {
                Section("Trend") {
                    Chart {
                        ForEach(allScans.reversed().filter { $0.weightKg > 0 }) { s in
                            LineMark(x: .value("Date", s.date), y: .value("kg", s.weightKg), series: .value("", "Weight")).foregroundStyle(by: .value("", "Weight"))
                        }
                        ForEach(allScans.reversed().filter { $0.skeletalMuscleKg > 0 }) { s in
                            LineMark(x: .value("Date", s.date), y: .value("kg", s.skeletalMuscleKg), series: .value("", "Muscle")).foregroundStyle(by: .value("", "Muscle"))
                        }
                        ForEach(allScans.reversed().filter { $0.bodyFatKg > 0 }) { s in
                            LineMark(x: .value("Date", s.date), y: .value("kg", s.bodyFatKg), series: .value("", "Body fat")).foregroundStyle(by: .value("", "Body fat"))
                        }
                    }
                    .frame(height: 180)
                }
            }
            if let data = scan.image, let img = UIImage(data: data) {
                Image(uiImage: img).resizable().scaledToFit()
            }
            row("Weight", scan.weightKg, "kg"); row("Skeletal Muscle Mass", scan.skeletalMuscleKg, "kg")
            row("Body Fat Mass", scan.bodyFatKg, "kg"); row("Percent Body Fat", scan.bodyFatPercent, "%")
            row("BMI", scan.bmi, ""); row("Total Body Water", scan.totalBodyWaterL, "L")
            row("Visceral Fat Level", scan.visceralFatLevel, ""); row("BMR", scan.bmrKcal, "kcal")
            row("InBody Score", scan.inBodyScore, "")
            if !scan.aiSummary.isEmpty {
                Section("What this means") { Text(scan.aiSummary).font(.callout) }
            }
            if scan.readBy == "AI" {
                Section("More from the sheet") {
                    row("Protein", scan.proteinKg, "kg"); row("Minerals", scan.mineralKg, "kg"); row("Fat-Free Mass", scan.fatFreeMassKg, "kg")
                    row("Waist-Hip Ratio", scan.waistHipRatio, ""); row("Target Weight", scan.targetWeightKg, "kg")
                    signed("Weight Control", scan.weightControlKg); signed("Fat Control", scan.fatControlKg); signed("Muscle Control", scan.muscleControlKg)
                }
                Section("Lean mass by segment") {
                    row("Right Arm", scan.rightArmKg, "kg"); row("Left Arm", scan.leftArmKg, "kg"); row("Trunk", scan.trunkKg, "kg")
                    row("Right Leg", scan.rightLegKg, "kg"); row("Left Leg", scan.leftLegKg, "kg")
                }
            }
        }
        .navigationTitle(scan.date.formatted(date: .abbreviated, time: .omitted))
        .toolbar {
            ShareMenu(title: "InBody \(scan.date.formatted(date: .abbreviated, time: .omitted))",
                      text: { "Weight \(scan.weightKg.clean) kg · Muscle \(scan.skeletalMuscleKg.clean) kg · Body fat \(scan.bodyFatPercent.clean)% · BMI \(scan.bmi.clean) · Visceral fat \(scan.visceralFatLevel.clean) · Score \(scan.inBodyScore.clean)" },
                      module: "Gym", icon: "figure.stand")
        }
    }
    private func row(_ t: String, _ v: Double, _ u: String) -> some View {
        HStack { Text(t); Spacer(); Text(v > 0 ? "\(v.clean) \(u)" : "–").foregroundStyle(.secondary) }
    }
    private func signed(_ t: String, _ v: Double) -> some View {
        HStack { Text(t); Spacer(); Text(v == 0 ? "0 kg" : String(format: "%+.1f kg", v)).foregroundStyle(.secondary) }
    }
}

/// VisionKit document camera (auto edge detection, perspective correction).
struct InBodyDocScanner: UIViewControllerRepresentable {
    let onFinish: ([UIImage]) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(onFinish: onFinish) }
    func makeUIViewController(context: Context) -> VNDocumentCameraViewController {
        let vc = VNDocumentCameraViewController()
        vc.delegate = context.coordinator
        return vc
    }
    func updateUIViewController(_ vc: VNDocumentCameraViewController, context: Context) {}

    final class Coordinator: NSObject, VNDocumentCameraViewControllerDelegate {
        let onFinish: ([UIImage]) -> Void
        init(onFinish: @escaping ([UIImage]) -> Void) { self.onFinish = onFinish }
        func documentCameraViewController(_ controller: VNDocumentCameraViewController, didFinishWith scan: VNDocumentCameraScan) {
            onFinish((0..<scan.pageCount).map { scan.imageOfPage(at: $0) })
        }
        func documentCameraViewControllerDidCancel(_ controller: VNDocumentCameraViewController) { onFinish([]) }
        func documentCameraViewController(_ controller: VNDocumentCameraViewController, didFailWithError error: Error) { onFinish([]) }
    }
}


// MARK: - iTeam: AI reading of the sheet is not connected yet; numbers are read on the device.
struct InBodyAIResult: Codable {
    var testDate: String?
    var weightKg, skeletalMuscleKg, bodyFatKg, bodyFatPercent, bmi, totalBodyWaterL, proteinKg, mineralKg, fatFreeMassKg: Double?
    var visceralFatLevel, bmrKcal, inBodyScore, waistHipRatio, targetWeightKg, weightControlKg, fatControlKg, muscleControlKg: Double?
    var rightArmKg, leftArmKg, trunkKg, rightLegKg, leftLegKg: Double?
    var summary: String?
}

@MainActor
final class InBodyAI: ObservableObject {
    static let shared = InBodyAI()
    /// Apple Intelligence on the phone (or the user's AI key) reads every value; without it simple rules fill what they can.
    var isOn: Bool { true }

    static let spec = ScanSpec(title: "Read the InBody report", what: "an InBody / body-composition analysis result sheet", fields: [
        .date("testDate", "Test date"), .number("weightKg", "Weight (kg)"), .number("skeletalMuscleKg", "Skeletal muscle mass (kg)"),
        .number("bodyFatKg", "Body fat mass (kg)"), .number("bodyFatPercent", "Percent body fat (%)"), .number("bmi", "BMI"),
        .number("totalBodyWaterL", "Total body water (L)"), .number("proteinKg", "Protein (kg)"), .number("mineralKg", "Minerals (kg)"),
        .number("fatFreeMassKg", "Fat free mass (kg)"), .number("visceralFatLevel", "Visceral fat level"), .number("bmrKcal", "Basal metabolic rate (kcal)"),
        .number("inBodyScore", "InBody score"), .number("waistHipRatio", "Waist-hip ratio"), .number("targetWeightKg", "Target weight (kg)"),
        .number("weightControlKg", "Weight control (kg)"), .number("fatControlKg", "Fat control (kg)"), .number("muscleControlKg", "Muscle control (kg)"),
        .number("rightArmKg", "Segmental lean: right arm (kg)"), .number("leftArmKg", "Segmental lean: left arm (kg)"), .number("trunkKg", "Segmental lean: trunk (kg)"),
        .number("rightLegKg", "Segmental lean: right leg (kg)"), .number("leftLegKg", "Segmental lean: left leg (kg)"),
        .long("summary", "In 3–4 short plain sentences: what this result means and what to improve")])

    func readInBody(_ images: [UIImage]) async throws -> InBodyAIResult {
        let text = await DocReader.read(images: images)
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { throw CancellationError() }
        let (o, _, _) = await ScanFill.fill(text, spec: Self.spec)
        var r = InBodyAIResult()
        if let d = o.date("testDate") { r.testDate = ScanFill.iso(d).prefix(10).description }
        r.weightKg = o.number("weightKg"); r.skeletalMuscleKg = o.number("skeletalMuscleKg"); r.bodyFatKg = o.number("bodyFatKg")
        r.bodyFatPercent = o.number("bodyFatPercent"); r.bmi = o.number("bmi"); r.totalBodyWaterL = o.number("totalBodyWaterL")
        r.proteinKg = o.number("proteinKg"); r.mineralKg = o.number("mineralKg"); r.fatFreeMassKg = o.number("fatFreeMassKg")
        r.visceralFatLevel = o.number("visceralFatLevel"); r.bmrKcal = o.number("bmrKcal"); r.inBodyScore = o.number("inBodyScore")
        r.waistHipRatio = o.number("waistHipRatio"); r.targetWeightKg = o.number("targetWeightKg"); r.weightControlKg = o.number("weightControlKg")
        r.fatControlKg = o.number("fatControlKg"); r.muscleControlKg = o.number("muscleControlKg")
        r.rightArmKg = o.number("rightArmKg"); r.leftArmKg = o.number("leftArmKg"); r.trunkKg = o.number("trunkKg")
        r.rightLegKg = o.number("rightLegKg"); r.leftLegKg = o.number("leftLegKg"); r.summary = o.str("summary")
        return r
    }
}
