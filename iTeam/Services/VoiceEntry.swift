import AVFoundation
import Speech
import SwiftUI

// MARK: - 🎙 Voice entry
//
// Speak instead of typing: "50 bags cement" fills quantity, unit and item. Works in Marathi, Hindi and English
// (Apple's on-device / server speech recognition — nothing is stored by iTeam). Same idea on Android.

@MainActor
final class VoiceEntry: ObservableObject {
    @Published var listening = false
    @Published var heard = ""
    @Published var problem: String?
    private lazy var engine = AVAudioEngine()
    private var engineMade = false
    private var task: SFSpeechRecognitionTask?
    private var request: SFSpeechAudioBufferRecognitionRequest?

    static let languages = [("mr-IN", "मराठी"), ("hi-IN", "हिन्दी"), ("en-IN", "English")]
    static var language: String {
        get { UserDefaults.standard.string(forKey: "voice.lang") ?? (Locale.preferredLanguages.first.map { l in l.hasPrefix("mr") ? "mr-IN" : l.hasPrefix("hi") ? "hi-IN" : "en-IN" } ?? "en-IN") }
        set { UserDefaults.standard.set(newValue, forKey: "voice.lang") }
    }

    func toggle(done: @escaping (String) -> Void) {
        if listening { stop(); if !heard.isEmpty { done(heard) }; return }
        problem = nil; heard = ""
        SFSpeechRecognizer.requestAuthorization { status in
            Task { @MainActor in
                guard status == .authorized else { self.problem = "Allow Speech Recognition for iTeam in Settings to use voice entry."; return }
                AVAudioApplication.requestRecordPermission { ok in
                    Task { @MainActor in
                        guard ok else { self.problem = "Allow the microphone for iTeam in Settings to use voice entry."; return }
                        self.start(done: done)
                    }
                }
            }
        }
    }

    private func start(done: @escaping (String) -> Void) {
        guard let rec = SFSpeechRecognizer(locale: Locale(identifier: Self.language)), rec.isAvailable else { problem = "Voice entry isn't available in this language right now."; return }
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.record, mode: .measurement, options: .duckOthers)
            try session.setActive(true, options: .notifyOthersOnDeactivation)
            let req = SFSpeechAudioBufferRecognitionRequest()
            req.shouldReportPartialResults = true
            request = req
            engineMade = true
            let input = engine.inputNode
            input.removeTap(onBus: 0)
            input.installTap(onBus: 0, bufferSize: 1024, format: input.outputFormat(forBus: 0)) { buf, _ in req.append(buf) }
            engine.prepare()
            try engine.start()
            listening = true
            task = rec.recognitionTask(with: req) { result, error in
                Task { @MainActor in
                    if let result { self.heard = result.bestTranscription.formattedString }
                    if error != nil || result?.isFinal == true {
                        let was = self.listening
                        self.stop()
                        if was, !self.heard.isEmpty { done(self.heard) }
                    }
                }
            }
            // Stops by itself after 8 seconds.
            Task { @MainActor in try? await Task.sleep(for: .seconds(8)); if self.listening { self.stop(); if !self.heard.isEmpty { done(self.heard) } } }
        } catch { problem = "Couldn't start listening."; stop() }
    }

    func stop() {
        guard engineMade, listening || engine.isRunning else { listening = false; return }
        listening = false
        engine.stop(); engine.inputNode.removeTap(onBus: 0)
        request?.endAudio(); task?.cancel(); task = nil; request = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}

enum VoiceParse {
    static let units = ["bag", "bags", "kg", "kilo", "kilos", "gram", "grams", "litre", "litres", "liter", "liters", "nos", "piece", "pieces", "box", "boxes", "packet", "packets",
                        "ton", "tons", "tonne", "metre", "meter", "meters", "feet", "foot", "dozen", "bundle", "bundles", "roll", "rolls", "bottle", "bottles", "truck", "brass",
                        "पोती", "पोते", "बॅग", "बैग", "किलो", "लिटर", "लीटर", "नग", "डझन", "दर्जन", "पेटी", "बॉक्स", "पाकीट", "पैकेट", "टन", "मीटर", "फूट", "बंडल", "बाटली", "बोतल", "ब्रास"]
    /// "50 bags cement" / "सिमेंट 50 पोती" → (item, quantity, unit). Anything it can't place stays in the item name.
    static func requirement(_ text: String) -> (name: String, qty: String, unit: String) {
        let deva: [Character: Character] = ["०": "0", "१": "1", "२": "2", "३": "3", "४": "4", "५": "5", "६": "6", "७": "7", "८": "8", "९": "9"]
        let clean = String(text.map { deva[$0] ?? $0 })
        var words = clean.split(separator: " ").map(String.init)
        var qty = "", unit = ""
        if let i = words.firstIndex(where: { Double($0.replacingOccurrences(of: ",", with: "")) != nil }) {
            qty = words[i].replacingOccurrences(of: ",", with: ""); words.remove(at: i)
        }
        if let i = words.firstIndex(where: { units.contains($0.lowercased()) }) { unit = words[i].lowercased(); words.remove(at: i) }
        let drop: Set<String> = ["of", "need", "needed", "want", "please", "require", "required", "received", "हवे", "हवी", "हवा", "पाहिजे", "चाहिए", "चाहिये"]
        let name = words.filter { !drop.contains($0.lowercased()) }.joined(separator: " ")
        return (name.prefix(1).uppercased() + name.dropFirst(), qty, unit)
    }
}

/// A mic row for a form: tap, speak, and `onText` gets what was said.
struct VoiceEntryRow: View {
    var hint = "Speak: “50 bags cement”"
    let onText: (String) -> Void
    @StateObject private var voice = VoiceEntry()
    @State private var lang = VoiceEntry.language

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Button { Haptics.tap(); voice.toggle(done: onText) } label: {
                    Label(voice.listening ? "Listening… tap to finish" : "Fill by voice", systemImage: voice.listening ? "waveform.circle.fill" : "mic.circle.fill")
                        .font(.headline).foregroundStyle(voice.listening ? .red : .accentColor)
                }
                .buttonStyle(.plain)
                Spacer()
                Picker("", selection: $lang) { ForEach(VoiceEntry.languages, id: \.0) { Text($0.1).tag($0.0) } }
                    .labelsHidden().onChange(of: lang) { _, v in VoiceEntry.language = v }
            }
            Text(voice.problem ?? (voice.heard.isEmpty ? hint : "“\(voice.heard)”")).font(.caption).foregroundStyle(voice.problem == nil ? Color.secondary : Color.red)
        }
        .onDisappear { voice.stop() }
    }
}

// MARK: - ⏳ Waiting to send
//
// Shown at the top of the app while changes saved on this phone have not reached the others yet (offline or a failed sync).

struct WaitingBar: View {
    @EnvironmentObject var engine: SyncEngine
    var body: some View {
        let waiting: Bool = {
            guard engine.pendingUploads > 0 else { return false }
            switch engine.status { case .offline, .failed: return true; default: return false }
        }()
        if waiting {
            Label("Saved on this phone · \(engine.pendingUploads) waiting to send", systemImage: "clock.arrow.circlepath")
                .font(.caption.weight(.semibold)).padding(.horizontal, 12).padding(.vertical, 6)
                .background(.orange.opacity(0.92), in: Capsule()).foregroundStyle(.white)
                .padding(.top, 2).transition(.move(edge: .top).combined(with: .opacity)).allowsHitTesting(false)
        }
    }
}
