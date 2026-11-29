import Foundation
import SwiftData

/// Runs an in-app workout session: timer, Lock Screen Live Activity, Apple Music, heart rate, logging.
@MainActor
final class WorkoutSessionController: ObservableObject {
    static let shared = WorkoutSessionController()

    // A running workout is saved, so a long walk survives iOS closing the app in the background.
    private struct Saved: Codable { var name: String; var category: String; var exercises: [String]; var start: Date; var paused: TimeInterval; var pauseStart: Date?; var index: Int }
    private static let saveKey = "workout.active"
    private func persist() {
        guard isActive else { UserDefaults.standard.removeObject(forKey: Self.saveKey); return }
        let v = Saved(name: name, category: category, exercises: exercises, start: startDate, paused: pausedAccum, pauseStart: pauseStart, index: exerciseIndex)
        UserDefaults.standard.set(try? JSONEncoder().encode(v), forKey: Self.saveKey)
    }
    init() {
        guard let d = UserDefaults.standard.data(forKey: Self.saveKey), let v = try? JSONDecoder().decode(Saved.self, from: d),
              Date.now.timeIntervalSince(v.start) < 12 * 3600 else { UserDefaults.standard.removeObject(forKey: Self.saveKey); return }
        name = v.name; category = v.category; exercises = v.exercises; exerciseIndex = v.index
        exercisePhotos = Array(repeating: nil, count: v.exercises.count); exerciseEquipment = Array(repeating: "", count: v.exercises.count)
        startDate = v.start; pausedAccum = v.paused; pauseStart = v.pauseStart; isPaused = v.pauseStart != nil; isActive = true
        timer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            Task { @MainActor in await self?.onTick() }
        }
    }

    @Published var isActive = false
    @Published var isPaused = false
    @Published var name = ""
    @Published var category = "Strength"
    @Published var exercises: [String] = []
    @Published var exercisePhotos: [Data?] = []
    @Published var exerciseEquipment: [String] = []
    @Published var exerciseIndex = 0
    // Per-second numbers live in WorkoutClock: publishing them here redrew the whole Gym module every second (hang).
    var elapsed: TimeInterval { get { WorkoutClock.shared.elapsed } set { WorkoutClock.shared.elapsed = newValue } }
    var heartRate: Int { get { WorkoutClock.shared.heartRate } set { WorkoutClock.shared.heartRate = newValue } }
    var calories: Double { get { WorkoutClock.shared.calories } set { WorkoutClock.shared.calories = newValue } }

    private(set) var startDate = Date.now
    private var pausedAccum: TimeInterval = 0
    private var pauseStart: Date?
    private var timer: Timer?
    private var tick = 0

    var currentExercise: String { exercises.indices.contains(exerciseIndex) ? exercises[exerciseIndex] : name }
    var currentPhoto: Data? { exercisePhotos.indices.contains(exerciseIndex) ? exercisePhotos[exerciseIndex] : nil }
    var currentEquipment: String { exerciseEquipment.indices.contains(exerciseIndex) ? exerciseEquipment[exerciseIndex] : "" }

    private var met: Double {
        switch category {
        case "HIIT": 8
        case "Cardio", "Running": 7.5
        case "Cycling": 7
        case "Yoga", "Mind & Body": 3
        case "Walking": 3.5
        default: 5
        }
    }

    func start(name: String, category: String, exercises: [String], photos: [Data?] = [], equipment: [String] = []) {
        guard !isActive else { return }
        self.name = name; self.category = category; self.exercises = exercises
        self.exercisePhotos = photos; self.exerciseEquipment = equipment
        exerciseIndex = 0; elapsed = 0; calories = 0; heartRate = 0; pausedAccum = 0; isPaused = false
        startDate = .now; isActive = true

        timer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            Task { @MainActor in await self?.onTick() }
        }
        persist()
        startLiveActivity()
        Task { await MusicController.shared.startWorkoutMusic(); updateLiveActivity() }
    }

    private func onTick() async {
        guard isActive, !isPaused else { return }
        elapsed = Date.now.timeIntervalSince(startDate) - pausedAccum
        let weight = HealthKitManager.shared.weightKg > 0 ? HealthKitManager.shared.weightKg : 70
        calories = met * weight * (elapsed / 3600)
        tick += 1
        if tick % 10 == 0 {
            MusicController.shared.refreshNowPlaying()
            updateLiveActivity()
        }
    }

    func togglePause() {
        if isPaused, let p = pauseStart { pausedAccum += Date.now.timeIntervalSince(p); pauseStart = nil }
        else { pauseStart = .now }
        isPaused.toggle()
        persist()
        updateLiveActivity()
    }

    func nextExercise() {
        if exerciseIndex < exercises.count - 1 { exerciseIndex += 1; persist(); updateLiveActivity() }
    }

    func finish(context: ModelContext, save: Bool) async {
        timer?.invalidate(); timer = nil
        if isPaused, let p = pauseStart { pausedAccum += Date.now.timeIntervalSince(p) }
        let duration = (Date.now.timeIntervalSince(startDate) - pausedAccum) / 60
        isActive = false
        persist()
        MusicController.shared.stop()
        await endLiveActivity()
        guard save, duration >= 1 else { return }
        let log = WorkoutLog(name: name, category: category, start: startDate, durationMinutes: duration,
                             calories: calories, avgHeartRate: Double(heartRate), source: "iTeam")
        context.insert(log)
        // Record which exercises were done so they show in the workout's detail (edit to add reps/kg).
        for (i, ex) in exercises.prefix(exerciseIndex + 1).enumerated() {
            let s = ExerciseSet(exercise: ex, reps: 0, weightKg: 0, order: i)
            s.log = log
            context.insert(s)
        }
        try? context.save()
    }

    // MARK: Live Activity (Lock Screen + Dynamic Island) — the shared iTeam activity, counting up

    private func startLiveActivity() { updateLiveActivity() }

    private func updateLiveActivity() {
        let detail = isPaused ? "Paused" : "\(currentExercise) · \(Int(calories)) kcal"
        // Counts toward the planned hour; the Dynamic Island shows the time left in the hour.
        LiveActivities.start(kind: "workout", icon: "figure.strengthtraining.traditional", tint: "4FD1C5",
                             title: name, detail: detail, end: startDate.addingTimeInterval(pausedAccum + 3600))
    }

    private func endLiveActivity() async {
        LiveActivities.end(kind: "workout")
    }
}


/// The live numbers of a running workout (time, heart rate, calories). Only the workout screen watches them.
@MainActor
final class WorkoutClock: ObservableObject {
    static let shared = WorkoutClock()
    @Published var elapsed: TimeInterval = 0
    @Published var heartRate = 0
    @Published var calories: Double = 0
}
