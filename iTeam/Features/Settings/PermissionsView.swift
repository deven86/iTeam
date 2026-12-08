#if ITEAM_HEALTH
import HealthKit
#endif
import SwiftUI
import AVFoundation
import Photos
import CoreLocation
import UserNotifications

/// All phone permissions in one place: shown once during setup and in Settings → Permissions.
/// Each one is asked only when the person taps Allow, with the reason shown (Apple's guidance).
struct PermissionsView: View {
    var onboarding = false
    var onDone: (() -> Void)? = nil
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var phase
    @StateObject private var loc = LocationAsker()
    @State private var states: [Kind: PState] = [:]

    enum Kind: String, CaseIterable, Identifiable {
        case notifications, camera, photos, microphone, location
        var id: String { rawValue }
        var title: String {
            switch self {
            case .notifications: "Notifications"
            case .camera: "Camera"
            case .photos: "Photos"
            case .microphone: "Microphone"
            case .location: "Location"
            }
        }
        var why: String {
            switch self {
            case .notifications: "New messages, tasks, reminders and approvals."
            case .camera: "Scan QR codes, attendance selfies, photos and documents."
            case .photos: "Send photos and videos, set wallpapers."
            case .microphone: "Voice notes and FaceTime from chats."
            case .location: "Attendance at the office, Nearby and Family Safety."
            }
        }
        var icon: String {
            switch self {
            case .notifications: "bell.badge.fill"
            case .camera: "camera.fill"
            case .photos: "photo.on.rectangle"
            case .microphone: "mic.fill"
            case .location: "location.fill"
            }
        }
    }
    enum PState { case unknown, allowed, denied }

    var body: some View {
        List {
            Section {
                ForEach(Kind.allCases) { k in row(k) }
            } footer: {
                Text("You can change these any time here or in the iPhone Settings app.")
            }
            #if ITEAM_HEALTH
            if HealthKitManager.shared.isAvailable {
                Section {
                    HStack(spacing: 12) {
                        Image(systemName: "heart.text.square.fill").font(.title3).foregroundStyle(.pink).frame(width: 30)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Apple Health").font(.headline)
                            Text(AppleHealthInfo.short).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button("Connect") { Task { await HealthKitManager.shared.requestAuthorization() } }
                            .buttonStyle(.borderedProminent).controlSize(.small)
                    }
                } header: { Text("Apple Health (HealthKit) — used by Gym & Training") } footer: {
                    Text("Change what iTeam can read or write any time in the Health app → your photo → Apps → iTeam Chat.")
                }
            }
            #endif
            if onboarding {
                Button { onDone?() } label: { Text("Continue").frame(maxWidth: .infinity) }
                    .buttonStyle(.glassProminent).controlSize(.large)
                    .listRowBackground(Color.clear)
            }
        }
        .navigationTitle("Permissions")
        .task { await refresh() }
        .onChange(of: phase) { _, p in if p == .active { Task { await refresh() } } }
        .onChange(of: loc.status) { _, _ in Task { await refresh() } }
    }

    private func row(_ k: Kind) -> some View {
        HStack(spacing: 12) {
            Image(systemName: k.icon).font(.title3).foregroundStyle(.tint).frame(width: 30)
            VStack(alignment: .leading, spacing: 2) {
                Text(k.title).font(.headline)
                Text(k.why).font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            switch states[k] ?? .unknown {
            case .allowed: Image(systemName: "checkmark.circle.fill").foregroundStyle(.green)
            case .denied:
                Button("Settings") { openURL(URL(string: UIApplication.openSettingsURLString)!) }
                    .buttonStyle(.bordered).controlSize(.small)
            case .unknown:
                Button("Continue") { Task { await ask(k) } }
                    .buttonStyle(.borderedProminent).controlSize(.small)
            }
        }
    }

    private func ask(_ k: Kind) async {
        switch k {
        case .notifications: _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
        case .camera: _ = await AVCaptureDevice.requestAccess(for: .video)
        case .photos: _ = await PHPhotoLibrary.requestAuthorization(for: .readWrite)
        case .microphone: _ = await AVAudioApplication.requestRecordPermission()
        case .location: loc.ask()
        }
        await refresh()
    }

    private func refresh() async {
        var s: [Kind: PState] = [:]
        switch await UNUserNotificationCenter.current().notificationSettings().authorizationStatus {
        case .notDetermined: s[.notifications] = .unknown
        case .denied: s[.notifications] = .denied
        default: s[.notifications] = .allowed
        }
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .notDetermined: s[.camera] = .unknown
        case .authorized: s[.camera] = .allowed
        default: s[.camera] = .denied
        }
        switch PHPhotoLibrary.authorizationStatus(for: .readWrite) {
        case .notDetermined: s[.photos] = .unknown
        case .authorized, .limited: s[.photos] = .allowed
        default: s[.photos] = .denied
        }
        switch AVAudioApplication.shared.recordPermission {
        case .undetermined: s[.microphone] = .unknown
        case .granted: s[.microphone] = .allowed
        default: s[.microphone] = .denied
        }
        switch loc.status {
        case .notDetermined: s[.location] = .unknown
        case .authorizedAlways, .authorizedWhenInUse: s[.location] = .allowed
        default: s[.location] = .denied
        }
        states = s
    }
}

@MainActor
final class LocationAsker: NSObject, ObservableObject, CLLocationManagerDelegate {
    private let m = CLLocationManager()
    @Published var status: CLAuthorizationStatus
    override init() {
        status = m.authorizationStatus
        super.init()
        m.delegate = self
    }
    func ask() { m.requestWhenInUseAuthorization() }
    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let s = manager.authorizationStatus
        Task { @MainActor in self.status = s }
    }
}
