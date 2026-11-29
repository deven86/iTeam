import SwiftUI
import SwiftData
import AVFoundation
import UniformTypeIdentifiers
import UserNotifications

// MARK: - Mind section (Fitness → Mind)

struct MindSection: View {
    @Environment(\.modelContext) private var context
    @Environment(\.look) private var look
    @Query(filter: #Predicate<MeditationLog> { !$0.deleted }, sort: \MeditationLog.date, order: .reverse) private var logs: [MeditationLog]
    @Query(filter: #Predicate<CustomMeditation> { !$0.deleted }, sort: \CustomMeditation.created, order: .reverse) private var custom: [CustomMeditation]
    @ObservedObject private var ai = AISettings.shared
    @State private var category: MCategory?
    @State private var chosen: MeditationScript?
    @State private var showAI = false

    private var streak: Int { MindStats.streak(logs.map(\.date)) }
    private var weekMinutes: Double {
        let start = Date.now.addingTimeInterval(-7 * 86400)
        return logs.filter { $0.date > start }.reduce(0) { $0 + $1.minutes }
    }
    private var todayMinutes: Double { logs.filter { Calendar.current.isDateInToday($0.date) }.reduce(0) { $0 + $1.minutes } }

    /// Suggestion for right now, by time of day.
    private var suggested: MeditationScript {
        let id: String
        switch Calendar.current.component(.hour, from: .now) {
        case 4..<9: id = "gratitude"
        case 9..<12: id = "deepwork"
        case 12..<16: id = "reset"
        case 16..<20: id = "letgo"
        case 20..<23: id = "478"
        default: id = "drift"
        }
        return MeditationLibrary.find(id)!
    }

    private var list: [MeditationScript] {
        guard let category else { return MeditationLibrary.all }
        return MeditationLibrary.all.filter { $0.category == category }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            // Stats
            HStack {
                stat("\(Int(todayMinutes))", "min today")
                Spacer()
                stat("\(streak)🔥", "day streak")
                Spacer()
                stat("\(Int(weekMinutes))", "min this week")
                Spacer()
                NavigationLink { MindHistoryView() } label: {
                    Image(systemName: "clock.arrow.circlepath").font(.title3)
                }
                NavigationLink { MindSettingsView() } label: {
                    Image(systemName: "slider.horizontal.3").font(.title3)
                }
            }
            .glassCard()

            // Suggested now
            Button { chosen = suggested } label: {
                HStack(spacing: 14) {
                    Image(systemName: suggested.icon).font(.title).foregroundStyle(.white)
                        .frame(width: 64, height: 64).background(suggested.gradient, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    VStack(alignment: .leading, spacing: 3) {
                        Text("SUGGESTED NOW").font(.caption2.bold()).foregroundStyle(look.gradient)
                        Text(suggested.title).font(.headline).foregroundStyle(Color.primary)
                        Text(suggested.summary).font(.caption).foregroundStyle(.secondary).lineLimit(2).multilineTextAlignment(.leading)
                    }
                    Spacer(minLength: 0)
                    Image(systemName: "play.circle.fill").font(.largeTitle).foregroundStyle(look.gradient)
                }
                .glassCard()
            }
            .buttonStyle(PressStyle())

            // AI
            if ai.enabled && ai.ready {
                Button { showAI = true } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "sparkles").font(.title2).foregroundStyle(look.gradient)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Make one for me").font(.subheadline.bold()).foregroundStyle(Color.primary)
                            Text("Tell it how you feel — AI writes a session just for now. Uses one AI request.").font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                    }
                    .glassCard()
                }
                .buttonStyle(PressStyle())
            }

            // Categories
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    chip(nil, "All", "square.grid.2x2.fill")
                    ForEach(MCategory.allCases) { chip($0, $0.rawValue, $0.icon) }
                }
            }

            if category == nil && !custom.isEmpty {
                Text("My sessions").font(.headline)
                ForEach(custom) { c in
                    SessionRow(script: c.script) { chosen = c.script }
                        .contextMenu { Button("Delete", systemImage: "trash", role: .destructive) { c.deleted = true; c.deletedAt = .now; try? context.save() } }
                }
            }

            LazyVGrid(columns: [GridItem(.adaptive(minimum: 160), spacing: 12)], spacing: 12) {
                ForEach(Array(list.enumerated()), id: \.element.id) { i, s in
                    Button { chosen = s } label: { SessionTile(script: s) }
                        .buttonStyle(PressStyle())
                        .appear(min(i, 8))
                }
            }
        }
        .sheet(item: $chosen) { SessionSetupSheet(script: $0) }
        .sheet(isPresented: $showAI) { AIMeditationSheet { chosen = $0 } }
    }

    private func stat(_ v: String, _ l: String) -> some View {
        VStack(spacing: 2) { Text(v).font(.title3.bold()); Text(l).font(.caption2).foregroundStyle(.secondary) }
    }

    private func chip(_ c: MCategory?, _ title: String, _ icon: String) -> some View {
        let on = category == c
        return Button { withAnimation(.spring) { category = c } } label: {
            Label(title, systemImage: icon).font(.caption.bold()).padding(.horizontal, 12).padding(.vertical, 8)
                .background(on ? AnyShapeStyle(look.gradient) : AnyShapeStyle(.ultraThinMaterial), in: Capsule())
                .foregroundStyle(on ? Color.white : Color.primary)
        }
        .buttonStyle(.plain)
    }
}

struct SessionTile: View {
    let script: MeditationScript
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ZStack(alignment: .bottomLeading) {
                script.gradient.frame(height: 92)
                Circle().fill(.white.opacity(0.15)).frame(width: 120).offset(x: 70, y: -30)
                Image(systemName: script.icon).font(.title).foregroundStyle(.white).padding(12)
            }
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            Text(script.title).font(.subheadline.bold()).foregroundStyle(Color.primary).lineLimit(1)
            Text(script.summary).font(.caption2).foregroundStyle(.secondary).lineLimit(2).multilineTextAlignment(.leading)
            Text(script.lengths.map { "\($0)" }.joined(separator: " · ") + " min").font(.caption2.bold()).foregroundStyle(.tint)
        }
        .glassCard(cornerRadius: 20, padding: 10)
    }
}

struct SessionRow: View {
    let script: MeditationScript
    let tap: () -> Void
    var body: some View {
        Button(action: tap) {
            HStack(spacing: 12) {
                Image(systemName: script.icon).foregroundStyle(.white).frame(width: 44, height: 44)
                    .background(script.gradient, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                VStack(alignment: .leading) {
                    Text(script.title).font(.subheadline.bold()).foregroundStyle(Color.primary)
                    Text("\(script.lengths.first ?? 5) min · \(script.summary)").font(.caption2).foregroundStyle(.secondary)
                }
                Spacer()
                Image(systemName: "play.fill").foregroundStyle(.tint)
            }
            .glassCard(cornerRadius: 18, padding: 12)
        }
        .buttonStyle(PressStyle())
    }
}

// MARK: - Setup before starting

struct SessionSetupSheet: View {
    let script: MeditationScript
    @Environment(\.dismiss) private var dismiss
    @AppStorage("medLang") private var langRaw = MLang.english.rawValue
    @AppStorage("medSound") private var soundRaw = Soundscape.rain.rawValue
    @State private var minutes = 10
    @State private var moodBefore = 0
    @State private var showPlayer = false
    @State private var showFile = false
    @State private var showPlaylists = false
    @State private var didSetLength = false
    @State private var fileName = UserDefaults.standard.string(forKey: "medFileName") ?? ""
    @ObservedObject private var music = MusicController.shared

    private var lang: MLang { MLang(rawValue: langRaw) ?? .english }
    private var sound: Soundscape { Soundscape(rawValue: soundRaw) ?? .rain }
    private var isCustom: Bool { script.id.hasPrefix("custom-") || script.id.hasPrefix("ai-") }

    static var fileURL: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("meditation-audio")
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack(spacing: 14) {
                        Image(systemName: script.icon).font(.largeTitle).foregroundStyle(.white).frame(width: 72, height: 72)
                            .background(script.gradient, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                        VStack(alignment: .leading, spacing: 4) {
                            Text(script.title(lang)).font(.title3.bold())
                            Text(script.summary).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
                if !isCustom {
                    Section("Length") {
                        Picker("Minutes", selection: $minutes) { ForEach(script.lengths, id: \.self) { Text("\($0) min").tag($0) } }
                            .pickerStyle(.segmented)
                    }
                    Section("Voice") {
                        Picker("Language", selection: $langRaw) { ForEach(MLang.allCases) { Text($0.title).tag($0.rawValue) } }
                            .pickerStyle(.segmented)
                        if NaturalVoice.shared.isActive {
                            HStack { Text("Voice"); Spacer(); Text("\(NaturalVoice.shared.voiceName(lang)) · Natural").foregroundStyle(.secondary) }
                        } else if let v = Voices.chosen(lang) {
                            HStack { Text("Voice"); Spacer(); Text("\(v.name) · \(Voices.qualityName(v))").foregroundStyle(.secondary) }
                            if v.quality == .default {
                                NavigationLink { MindSettingsView() } label: { Label("Get a more natural voice", systemImage: "waveform.badge.plus").font(.caption) }
                            }
                        }
                    }
                }
                Section("Background sound") {
                    Picker("Sound", selection: $soundRaw) {
                        ForEach(Soundscape.allCases.filter { $0 != .appleMusic }) { Label($0.title, systemImage: $0.icon).tag($0.rawValue) }
                    }
                    if sound == .appleMusic {
                        if music.authorization != .authorized {
                            Button("Connect Apple Music") { Task { await music.requestAccess() } }
                        } else {
                            Button { showPlaylists = true } label: {
                                HStack { Text("Playlist").foregroundStyle(Color.primary); Spacer(); Text(music.selectedPlaylist?.name ?? "Choose").foregroundStyle(.secondary) }
                            }
                            Text("Apple Music volume follows your phone's volume buttons.").font(.caption2).foregroundStyle(.secondary)
                        }
                    }
                    if sound == .myFile {
                        Button(fileName.isEmpty ? "Choose an audio file" : "File: \(fileName)", systemImage: "folder") {
                            MindFilePicker.present { url in
                                try? FileManager.default.createDirectory(at: Self.fileURL.deletingLastPathComponent(), withIntermediateDirectories: true)
                                try? FileManager.default.removeItem(at: Self.fileURL)
                                if (try? FileManager.default.copyItem(at: url, to: Self.fileURL)) != nil {
                                    fileName = url.lastPathComponent
                                    UserDefaults.standard.set(fileName, forKey: "medFileName")
                                }
                            }
                        }
                    }
                    if sound == .binaural { Text("Binaural tones need headphones.").font(.caption2).foregroundStyle(.secondary) }
                }
                Section("How do you feel right now?") {
                    MoodPicker(mood: $moodBefore)
                }
                Section {
                    Label("Block notifications? Swipe down from the top-right corner → Focus → Do Not Disturb. The music keeps playing and the timer shows on the Lock Screen even when the phone locks.", systemImage: "moon.fill")
                        .font(.caption)
                }
            }
            .navigationTitle("Meditation")
        .sheet(isPresented: $showPlaylists) { PlaylistPicker() }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
            }
            .safeAreaInset(edge: .bottom) {
                Button {
                    Haptics.thump()
                    showPlayer = true
                } label: {
                    Label("Begin \(isCustom ? "" : "· \(minutes) min")", systemImage: "play.fill").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent).buttonBorderShape(.capsule).controlSize(.large)
                .disabled(sound == .myFile && fileName.isEmpty)
                .padding()
            }
            .onAppear { if minutes == 0 || !didSetLength { minutes = script.defaultLength; didSetLength = true } }
            .fullScreenCover(isPresented: $showPlayer, onDismiss: { dismiss() }) {
                MeditationPlayerView(script: script, minutes: isCustom ? (script.lengths.first ?? 5) : minutes, lang: script.fixedLang ?? lang,
                                     sound: sound, moodBefore: moodBefore)
            }
        }
    }
}

struct MoodPicker: View {
    @Binding var mood: Int
    private let faces = ["😣", "😕", "😐", "🙂", "😌"]
    var body: some View {
        HStack {
            ForEach(1...5, id: \.self) { i in
                Button { mood = mood == i ? 0 : i; Haptics.tap() } label: {
                    Text(faces[i - 1]).font(.system(size: 34))
                        .scaleEffect(mood == i ? 1.25 : 1).opacity(mood == 0 || mood == i ? 1 : 0.4)
                        .animation(.spring(response: 0.3, dampingFraction: 0.6), value: mood)
                }
                .buttonStyle(.plain).frame(maxWidth: .infinity)
            }
        }
    }
}

// MARK: - Player

struct MeditationPlayerView: View {
    let script: MeditationScript
    let minutes: Int
    let lang: MLang
    let sound: Soundscape
    let moodBefore: Int
    @Environment(\.dismiss) private var dismiss
    @Environment(\.modelContext) private var context
    @ObservedObject private var player = MeditationPlayer.shared
    @State private var moodAfter = 0
    @State private var confirmEnd = false
    @State private var saved = false
    @State private var showControls = false
    @State private var glow = false

    var body: some View {
        ZStack {
            script.gradient.opacity(0.85).ignoresSafeArea()
            Color.black.opacity(0.35).ignoresSafeArea()
            if player.state == .finished {
                finishedView
            } else {
                running
            }
        }
        .preferredColorScheme(.dark)
        .onAppear {
            player.start(script, minutes: minutes, language: lang, soundscape: sound,
                         fileURL: sound == .myFile ? SessionSetupSheet.fileURL : nil)
            withAnimation(.easeInOut(duration: 3).repeatForever(autoreverses: true)) { glow = true }
        }
        .onDisappear { if player.state != .finished { player.stop() } }
        .confirmationDialog("End this session?", isPresented: $confirmEnd, titleVisibility: .visible) {
            Button("End and save the time so far") { endEarly(save: true) }
            Button("End without saving", role: .destructive) { endEarly(save: false) }
        }
    }

    private var circleScale: CGFloat {
        switch player.breath {
        case .inhale: 1.0
        case .hold: 1.0
        case .exhale, .rest: 0.55
        case nil: glow ? 0.78 : 0.7
        }
    }

    private var running: some View {
        VStack(spacing: 20) {
            HStack {
                Button { confirmEnd = true } label: { Image(systemName: "xmark").font(.headline).padding(12).background(.ultraThinMaterial, in: Circle()) }
                Spacer()
                Text(script.title(lang)).font(.headline)
                Spacer()
                Button { showControls.toggle() } label: { Image(systemName: "slider.horizontal.3").font(.headline).padding(12).background(.ultraThinMaterial, in: Circle()) }
            }
            .padding(.horizontal)

            Spacer()

            ZStack {
                ForEach(0..<3) { i in
                    Circle()
                        .fill(RadialGradient(colors: [.white.opacity(0.35 - Double(i) * 0.1), .clear], center: .center, startRadius: 10, endRadius: 170))
                        .frame(width: 300 - CGFloat(i) * 40)
                        .scaleEffect(circleScale + CGFloat(i) * 0.08)
                }
                Circle().stroke(.white.opacity(0.5), lineWidth: 2).frame(width: 220).scaleEffect(circleScale)
                VStack(spacing: 6) {
                    if player.pulseCount > 0 {
                        Text("\(player.pulseCount)").font(.system(size: 54, weight: .bold, design: .rounded)).contentTransition(.numericText())
                    } else if !player.breathLabel.isEmpty {
                        Text(player.breathLabel).font(.title2.weight(.semibold)).multilineTextAlignment(.center).padding(.horizontal, 30)
                            .contentTransition(.opacity)
                    }
                }
            }
            .frame(height: 320)
            .animation(.easeInOut(duration: player.breath == nil ? 3 : player.breathSeconds), value: player.breath)

            Text(player.caption)
                .font(.title3).multilineTextAlignment(.center).padding(.horizontal, 28)
                .frame(minHeight: 90)
                .opacity(player.breathLabel.isEmpty ? 1 : 0.0)
                .animation(.easeInOut(duration: 0.8), value: player.caption)

            Spacer()

            VStack(spacing: 8) {
                ProgressView(value: min(player.elapsed, player.total), total: max(player.total, 1)).tint(.white)
                HStack {
                    Text(Duration.seconds(player.elapsed).formatted(.time(pattern: .minuteSecond)))
                    Spacer()
                    Text("-" + Duration.seconds(max(0, player.total - player.elapsed)).formatted(.time(pattern: .minuteSecond)))
                }
                .font(.caption.monospacedDigit()).foregroundStyle(.white.opacity(0.7))
            }
            .padding(.horizontal, 30)

            Button { player.togglePause() } label: {
                Image(systemName: player.paused ? "play.fill" : "pause.fill").font(.title).frame(width: 76, height: 76)
                    .background(.ultraThinMaterial, in: Circle())
            }
            .buttonStyle(PressStyle())
            .padding(.bottom, 30)
        }
        .foregroundStyle(.white)
        .sheet(isPresented: $showControls) { PlayerControlsSheet().presentationDetents([.medium]) }
    }

    private var finishedView: some View {
        VStack(spacing: 22) {
            Spacer()
            Image(systemName: "checkmark.seal.fill").font(.system(size: 64)).symbolEffect(.bounce, value: saved)
            Text("Well done").font(.largeTitle.bold())
            Text("\(Int((player.elapsed / 60).rounded())) minutes of \(script.title(lang))").foregroundStyle(.white.opacity(0.8))
            VStack(spacing: 10) {
                Text("How do you feel now?").font(.headline)
                MoodPicker(mood: $moodAfter)
                if moodBefore > 0 && moodAfter > 0 && moodAfter > moodBefore {
                    Text("Your mood lifted \(moodAfter - moodBefore) step\(moodAfter - moodBefore == 1 ? "" : "s").").font(.caption).foregroundStyle(.green)
                }
            }
            .padding().background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
            .padding(.horizontal)
            Spacer()
            Button {
                save(minutes: player.elapsed / 60, completed: true)
                dismiss()
            } label: {
                Text("Save & close").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent).buttonBorderShape(.capsule).controlSize(.large).tint(.white).foregroundStyle(.black)
            .padding()
        }
        .foregroundStyle(.white)
    }

    private func endEarly(save shouldSave: Bool) {
        let mins = player.elapsed / 60
        player.stop()
        if shouldSave && mins >= 0.5 { save(minutes: mins, completed: false) }
        dismiss()
    }

    private func save(minutes mins: Double, completed: Bool) {
        guard !saved else { return }
        saved = true
        let log = MeditationLog(date: player.startedAt ?? .now, sessionID: script.id, title: script.title(lang), minutes: (mins * 10).rounded() / 10)
        log.category = script.category.rawValue; log.language = lang.rawValue; log.soundscape = sound.rawValue
        log.moodBefore = moodBefore; log.moodAfter = moodAfter; log.completed = completed
        context.insert(log)
        try? context.save()
        let start = player.startedAt ?? Date.now.addingTimeInterval(-mins * 60)
        _ = start
        player.reset()
        if completed { Haptics.success() }
    }
}

struct PlayerControlsSheet: View {
    @ObservedObject private var player = MeditationPlayer.shared
    var body: some View {
        NavigationStack {
            Form {
                Section("Volume") {
                    HStack { Image(systemName: "person.wave.2.fill"); Slider(value: $player.voiceVolume, in: 0...1) }
                    HStack { Image(systemName: "music.note"); Slider(value: $player.musicVolume, in: 0...1) }
                }
                Section {
                    HStack { Image(systemName: "tortoise.fill"); Slider(value: $player.voiceRate, in: 0.3...0.55); Image(systemName: "hare.fill") }
                } header: { Text("Voice speed") } footer: { Text("Speed changes apply from the next sentence.") }
            }
            .navigationTitle("Sound").navigationBarTitleDisplayMode(.inline)
        }
    }
}

// MARK: - AI session

struct AIMeditationSheet: View {
    let onReady: (MeditationScript) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.modelContext) private var context
    @AppStorage("medLang") private var langRaw = MLang.english.rawValue
    @State private var feeling = ""
    @State private var minutes = 10
    @State private var working = false
    @State private var error: String?
    @State private var keep = true

    private let quick = ["Anxious before tomorrow", "Can't switch off after work", "Tired but restless", "Need focus", "Sore after training", "Angry, want to calm down", "Can't sleep"]

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("How do you feel, or what do you need right now?", text: $feeling, axis: .vertical).lineLimit(2...5)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack { ForEach(quick, id: \.self) { q in Button(q) { feeling = q }.font(.caption).buttonStyle(.bordered) } }
                    }
                }
                Section {
                    Picker("Length", selection: $minutes) { ForEach([5, 10, 15, 20], id: \.self) { Text("\($0) min").tag($0) } }.pickerStyle(.segmented)
                    Picker("Language", selection: $langRaw) { ForEach(MLang.allCases) { Text($0.title).tag($0.rawValue) } }.pickerStyle(.segmented)
                    Toggle("Save to My sessions", isOn: $keep)
                } footer: {
                    Text("Uses the AI you chose in Settings → AI (Apple Intelligence on this device, or your own key).")
                }
                if let error { Section { Text(error).font(.caption).foregroundStyle(.orange) } }
            }
            .navigationTitle("Make one for me")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if working { ProgressView() } else { Button("Create") { create() } }
                }
            }
        }
    }

    private func create() {
        working = true; error = nil
        let lang = MLang(rawValue: langRaw) ?? .english
        let ctx = "Time now \(Date.now.formatted(date: .omitted, time: .shortened))"
        Task {
            do {
                let r = try await MindAI.makeMeditation(feeling: feeling, minutes: minutes, language: lang, context: ctx)
                guard !r.steps.isEmpty else { throw AIError.empty }
                let json = (try? JSONEncoder().encode(r.steps)).flatMap { String(data: $0, encoding: .utf8) } ?? "[]"
                let script: MeditationScript
                if keep {
                    let c = CustomMeditation(title: r.title, language: lang.rawValue, stepsJSON: json)
                    context.insert(c); try? context.save()
                    script = c.script
                } else {
                    script = MeditationLibrary.custom(id: "ai-\(UUID().uuidString)", title: r.title, steps: r.steps, lang: lang)
                }
                working = false
                dismiss()
                try? await Task.sleep(for: .milliseconds(450))
                onReady(script)
            } catch {
                self.error = error.localizedDescription
                working = false
            }
        }
    }
}

// MARK: - History

struct MindHistoryView: View {
    @Environment(\.modelContext) private var context
    @State private var addingManual = false
    @Query(filter: #Predicate<MeditationLog> { !$0.deleted }, sort: \MeditationLog.date, order: .reverse) private var logs: [MeditationLog]

    private var historyText: String {
        logs.prefix(200).map { "\($0.date.formatted(date: .abbreviated, time: .shortened)) · \($0.title) · \(Int($0.minutes.rounded())) min" }
            .joined(separator: "\n")
    }

    private var byDay: [(Date, Double)] {
        let cal = Calendar.current
        return (0..<14).reversed().map { off in
            let d = cal.date(byAdding: .day, value: -off, to: cal.startOfDay(for: .now))!
            return (d, logs.filter { cal.isDate($0.date, inSameDayAs: d) }.reduce(0) { $0 + $1.minutes })
        }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Last 14 days").font(.headline)
                    HStack {
                        Spacer()
                        ShareMenu(title: "Meditation history", text: { historyText }, module: "Mindfulness", icon: "leaf.fill", colors: [0x7ED6B2, 0x3B8D99], charts: { PDFCharts.mind(byDay) }).labelStyle(.iconOnly)
                    }
                    MindDaysChart(values: byDay)
                    let rated = logs.filter { $0.moodBefore > 0 && $0.moodAfter > 0 }
                    if !rated.isEmpty {
                        let lift = Double(rated.reduce(0) { $0 + ($1.moodAfter - $1.moodBefore) }) / Double(rated.count)
                        Label(String(format: "On average your mood changes by %+.1f after a session", lift), systemImage: "face.smiling")
                            .font(.caption).foregroundStyle(lift >= 0 ? Color.green : Color.orange)
                    }
                    Text("\(logs.count) sessions · \(Int(logs.reduce(0) { $0 + $1.minutes })) minutes in total").font(.caption).foregroundStyle(.secondary)
                }
                .glassCard()

                ForEach(logs.prefix(100)) { l in
                    HStack(spacing: 12) {
                        let s = MeditationLibrary.find(l.sessionID)
                        Image(systemName: s?.icon ?? "sparkles").foregroundStyle(.white).frame(width: 40, height: 40)
                            .background(s?.gradient ?? LinearGradient(colors: [.purple, .cyan], startPoint: .top, endPoint: .bottom), in: RoundedRectangle(cornerRadius: 10))
                        VStack(alignment: .leading, spacing: 2) {
                            Text(l.title).font(.subheadline.bold())
                            Text(l.date.formatted(date: .abbreviated, time: .shortened) + (l.completed ? "" : " · ended early")).font(.caption2).foregroundStyle(.secondary)
                        }
                        Spacer()
                        if l.moodBefore > 0 && l.moodAfter > 0 { Text("\(["😣","😕","😐","🙂","😌"][l.moodBefore-1])→\(["😣","😕","😐","🙂","😌"][l.moodAfter-1])") }
                        Text("\(Int(l.minutes.rounded())) min").font(.subheadline.bold())
                        ShareMenu(title: l.title, text: { "\(l.title) — \(Int(l.minutes.rounded())) mindful minutes on \(l.date.formatted(date: .abbreviated, time: .shortened))" }, module: "Mindfulness", icon: "brain.head.profile")
                            .labelStyle(.iconOnly).font(.caption)
                    }
                    .glassCard(cornerRadius: 16, padding: 12)
                    .contextMenu { Button("Delete", systemImage: "trash", role: .destructive) { l.deleted = true; l.deletedAt = .now; try? context.save() } }
                }
            }
            .padding()
        }
        .lookScreen()
        .navigationTitle("Meditation History")
        .toolbar { ToolbarItem(placement: .primaryAction) { Button("Add my own session", systemImage: "plus") { addingManual = true } } }
        .sheet(isPresented: $addingManual) { NavigationStack { ManualMeditationSheet() } }
    }
}

/// "I meditated on my own" — log it (and to Apple Health as mindful minutes).
struct ManualMeditationSheet: View {
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @State private var title = "My own meditation"
    @State private var date = Date.now
    @State private var minutes = 10
    @State private var mood = 0
    @State private var note = ""

    var body: some View {
        Form {
            TextField("What (e.g. breathing, walking, prayer)", text: $title)
            DatePicker("When", selection: $date, in: ...Date.now)
            Stepper("\(minutes) minutes", value: $minutes, in: 1...240)
            Picker("How do you feel now?", selection: $mood) {
                Text("—").tag(0)
                ForEach(1...5, id: \.self) { i in Text(["😣","😕","😐","🙂","😌"][i-1]).tag(i) }
            }
            TextField("Note", text: $note, axis: .vertical)
        }
        .navigationTitle("Add a session")
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            ToolbarItem(placement: .confirmationAction) { Button("Save") { save() } }
        }
    }

    private func save() {
        let l = MeditationLog(date: date, sessionID: "manual", title: title.trimmingCharacters(in: .whitespaces).isEmpty ? "My own meditation" : title, minutes: Double(minutes))
        l.category = "manual"; l.moodAfter = mood; l.note = note
        context.insert(l)
        try? context.save()
        let start = date, end = date.addingTimeInterval(Double(minutes) * 60)
        Task { await HealthKitManager.shared.saveMindful(start: start, end: end) }
        Haptics.success()
        dismiss()
    }
}

// MARK: - Settings: voices, reminder

struct MindSettingsView: View {
    @AppStorage("medReminderOn") private var reminderOn = false
    @AppStorage("medReminderMinutes") private var reminderMinutes = 21 * 60 + 45
    @State private var refresh = 0
    @State private var preview = AVSpeechSynthesizer()
    @ObservedObject private var nv = NaturalVoice.shared

    var body: some View {
        Form {
            Section {
                NavigationLink { NaturalVoiceSettings() } label: {
                    HStack {
                        Label("Natural voices (Google)", systemImage: "waveform.circle.fill")
                        Spacer()
                        Text(nv.isActive ? "On" : "Off").foregroundStyle(.secondary)
                    }
                }
            } footer: {
                Text(nv.isActive ? "Google voices are in use. The iPhone voices below are the offline backup." : "Much more human-sounding guidance, in English and Hindi.")
            }
            ForEach(MLang.allCases) { lang in
                Section(lang == .english ? "English voice" : "Hindi voice") {
                    let voices = Voices.available(lang)
                    if voices.isEmpty {
                        Text("No voice installed for this language.").font(.caption).foregroundStyle(.secondary)
                    }
                    ForEach(voices, id: \.identifier) { v in
                        let selected = Voices.chosen(lang)?.identifier == v.identifier
                        Button {
                            UserDefaults.standard.set(v.identifier, forKey: "medVoice.\(lang.rawValue)")
                            refresh += 1
                            let u = AVSpeechUtterance(string: lang == .english ? "Take a slow breath in, and let it go." : "धीरे से साँस लीजिए, और छोड़ दीजिए।")
                            u.voice = v; u.rate = MeditationPlayer.shared.voiceRate
                            preview.stopSpeaking(at: .immediate); preview.speak(u)
                        } label: {
                            HStack {
                                Text(v.name).foregroundStyle(Color.primary)
                                Text(Voices.qualityName(v)).font(.caption2.bold())
                                    .padding(.horizontal, 6).padding(.vertical, 2)
                                    .background(v.quality == .default ? Color.gray.opacity(0.25) : Color.green.opacity(0.3), in: Capsule())
                                Spacer()
                                if selected { Image(systemName: "checkmark").foregroundStyle(.tint) }
                            }
                        }
                    }
                }
            }
            .id(refresh)
            Section {
                Text("For a much more natural voice: iPhone Settings → Accessibility → Spoken Content → Voices → English (India) or Hindi → download a voice marked Enhanced or Premium. Then come back here and pick it. Tap any voice to hear it.")
                    .font(.caption).foregroundStyle(.secondary)
            }
            Section {
                Toggle("Daily meditation reminder", isOn: $reminderOn)
                if reminderOn {
                    DatePicker("Time", selection: Binding(
                        get: { Calendar.current.date(bySettingHour: reminderMinutes / 60, minute: reminderMinutes % 60, second: 0, of: .now) ?? .now },
                        set: { let c = Calendar.current.dateComponents([.hour, .minute], from: $0); reminderMinutes = (c.hour ?? 21) * 60 + (c.minute ?? 45) }),
                        displayedComponents: .hourAndMinute)
                }
            } header: { Text("Reminder") }
        }
        .navigationTitle("Meditation Settings")
        .onChange(of: reminderOn) { _, _ in scheduleReminder() }
        .onChange(of: reminderMinutes) { _, _ in scheduleReminder() }
    }

    private func scheduleReminder() {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: ["iteam.meditation.daily"])
        guard reminderOn else { return }
        Task {
            _ = await Reminders.shared.requestAuthorization()
            let c = UNMutableNotificationContent()
            c.title = "Time to breathe 🧘"
            c.body = "A few quiet minutes in iTeam — your streak is waiting."
            c.sound = .default
            var comps = DateComponents(); comps.hour = reminderMinutes / 60; comps.minute = reminderMinutes % 60
            try? await center.add(UNNotificationRequest(identifier: "iteam.meditation.daily", content: c,
                                                        trigger: UNCalendarNotificationTrigger(dateMatching: comps, repeats: true)))
        }
    }
}

// MARK: - Google natural voices

struct NaturalVoiceSettings: View {
    @ObservedObject private var nv = NaturalVoice.shared
    @State private var key = ""
    @State private var testing = false
    @State private var testResult: String?
    @State private var clip = ClipPlayer()
    @State private var langs: Set<MLang> = [.english, .hindi]

    var body: some View {
        Form {
            Section {
                Toggle("Use natural voices", isOn: $nv.enabled).disabled(!nv.hasKey)
                Text(nv.isActive ? "Meditations use Google's Chirp 3 HD voices. If there's no internet and a line isn't saved yet, the iPhone voice reads it instead."
                                 : "Paste your Google Cloud API key below to turn this on.")
                    .font(.caption).foregroundStyle(.secondary)
            } header: { Text("Natural voices (Google)") }

            Section {
                SecureField(nv.hasKey ? "Key saved — paste a new one to replace" : "Paste Google Cloud API key (AIza…)", text: $key)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                Button("Save key") { nv.saveKey(key); key = ""; testResult = nil; Haptics.success() }
                    .disabled(key.trimmingCharacters(in: .whitespaces).isEmpty)
                if nv.hasKey { Button("Remove key", role: .destructive) { nv.saveKey(""); testResult = nil } }
                Button {
                    testing = true; testResult = nil
                    Task {
                        do {
                            let url = try await nv.audio(for: "Take a slow breath in, and let it go.", .english)
                            testResult = "✓ Working"
                            await clip.play(url, volume: 1)
                        } catch { testResult = "✗ " + error.localizedDescription }
                        testing = false
                    }
                } label: { HStack { Text("Test & hear a sample"); if testing { Spacer(); ProgressView() } } }
                .disabled(!nv.hasKey || testing)
                if let testResult { Text(testResult).font(.caption).foregroundStyle(testResult.hasPrefix("✓") ? .green : .orange) }
            } header: { Text("API key") } footer: { Text("Stored only in this iPhone's Keychain.") }

            if nv.hasKey {
                ForEach(MLang.allCases) { lang in
                    Section(lang == .english ? "English (India) voice" : "Hindi voice") {
                        Picker("Voice", selection: lang == .english ? $nv.voiceEN : $nv.voiceHI) {
                            Section("Female") { ForEach(NaturalVoice.female, id: \.self) { Text($0).tag($0) } }
                            Section("Male") { ForEach(NaturalVoice.male, id: \.self) { Text($0).tag($0) } }
                        }
                        Button("Hear \(nv.voiceName(lang))", systemImage: "play.circle.fill") {
                            Task {
                                let sample = lang == .english ? "Find a comfortable position, and gently close your eyes." : "आराम से बैठ जाइए, और धीरे से आँखें बंद कर लीजिए।"
                                do { await clip.play(try await nv.audio(for: sample, lang), volume: 1) } catch { testResult = "✗ " + error.localizedDescription }
                            }
                        }
                    }
                }
                Section {
                    HStack { Image(systemName: "tortoise.fill"); Slider(value: $nv.rate, in: 0.75...1.1, step: 0.01); Image(systemName: "hare.fill") }
                    Text(String(format: "Speed %.2f×", nv.rate)).font(.caption).foregroundStyle(.secondary)
                } header: { Text("Speaking speed") } footer: {
                    Text("Changing the voice or speed means lines are generated again the next time they're played.")
                }

                Section {
                    Toggle("English", isOn: Binding(get: { langs.contains(.english) }, set: { if $0 { langs.insert(.english) } else { langs.remove(.english) } }))
                    Toggle("Hindi", isOn: Binding(get: { langs.contains(.hindi) }, set: { if $0 { langs.insert(.hindi) } else { langs.remove(.hindi) } }))
                    let pending = nv.pendingCharacters(Array(langs))
                    Text(pending == 0 ? "Everything is ready for these languages." : "\(pending.formatted()) characters to generate (Google's free allowance is 1,000,000 a month).")
                        .font(.caption).foregroundStyle(.secondary)
                    if nv.preparing {
                        ProgressView(value: nv.progress)
                        Text(nv.prepareNote).font(.caption)
                    } else {
                        Button("Prepare all sessions now", systemImage: "arrow.down.circle.fill") { Task { await nv.prepareAll(Array(langs)) } }
                            .disabled(langs.isEmpty || pending == 0)
                        if !nv.prepareNote.isEmpty { Text(nv.prepareNote).font(.caption).foregroundStyle(.secondary) }
                    }
                    if let e = nv.lastError { Text(e).font(.caption).foregroundStyle(.orange) }
                } header: { Text("Download for offline") } footer: {
                    Text("Optional. Without this, each line is fetched the first time a session plays it, then saved. Keep iLife open while preparing.")
                }

                Section("Usage") {
                    HStack { Text("Characters this month"); Spacer(); Text("\(nv.monthCharacters.formatted()) / 1,000,000 free").foregroundStyle(.secondary) }
                    HStack { Text("Saved audio on this iPhone"); Spacer(); Text(String(format: "%.1f MB", nv.cacheSizeMB)).foregroundStyle(.secondary) }
                    Button("Delete saved audio", role: .destructive) { nv.clearCache() }
                }
            }

            Section("How to get a key (10 minutes, once)") {
                VStack(alignment: .leading, spacing: 6) {
                    Text("1. console.cloud.google.com → sign in → create a project (e.g. \"iLife\").")
                    Text("2. Billing → link a billing account (card needed; usage stays inside the free tier).")
                    Text("3. APIs & Services → Library → \"Cloud Text-to-Speech API\" → Enable.")
                    Text("4. APIs & Services → Credentials → Create credentials → API key → copy it.")
                    Text("5. Edit the key → API restrictions → only Cloud Text-to-Speech API. Application restrictions → iOS apps → com.jondhale.ilife.")
                    Text("6. Billing → Budgets & alerts → set a ₹100 budget alert for peace of mind.")
                    Text("7. Paste the key above and tap Test.")
                }
                .font(.caption)
            }
        }
        .navigationTitle("Natural Voices")
    }
}
