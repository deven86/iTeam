import UIKit
import AVFoundation
import Vision

/// Live selfie camera for punches. The photo is taken by the app only after it sees a blink
/// (or a small head turn), so a printed photo held to the camera is harder to use.
/// Everything runs on the phone. If nothing is seen for 10 seconds the person can take the photo
/// anyway; the selfie is then stamped "Blink skipped" so the admin can see it.
/// Camera + detection. Not tied to the main thread: frames arrive on its own queue.
final class BlinkEngine: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, @unchecked Sendable {
    let session = AVCaptureSession()
    private let queue = DispatchQueue(label: "iteam.blink.camera")
    private let ci = CIContext()
    private let onStatus: @MainActor @Sendable (String) -> Void
    private let onShot: @MainActor @Sendable (UIImage, Bool) -> Void

    // Used on `queue` only.
    private var openLevel: CGFloat = 0
    private var closedSeen = false
    private var turned = false
    private var live = false
    private var liveAt = Date.distantFuture
    private var finished = false
    private var wantShot = false
    private var frame = 0
    private var lastSaid = ""

    init(onStatus: @escaping @MainActor @Sendable (String) -> Void, onShot: @escaping @MainActor @Sendable (UIImage, Bool) -> Void) {
        self.onStatus = onStatus; self.onShot = onShot
    }

    func begin() {
        AVCaptureDevice.requestAccess(for: .video) { ok in
            guard ok else { self.say("Allow Camera for iTeam in Settings to take the punch selfie."); return }
            self.queue.async { self.start() }
        }
    }
    func takeWithoutBlink() { queue.async { self.wantShot = true } }
    func stop() { queue.async { self.finished = true; if self.session.isRunning { self.session.stopRunning() } } }

    private func start() {
        guard let cam = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .front),
              let input = try? AVCaptureDeviceInput(device: cam), session.canAddInput(input) else {
            say("The front camera is not available."); return
        }
        session.beginConfiguration()
        session.sessionPreset = .high
        session.addInput(input)
        let out = AVCaptureVideoDataOutput()
        out.alwaysDiscardsLateVideoFrames = true
        out.setSampleBufferDelegate(self, queue: queue)
        if session.canAddOutput(out) { session.addOutput(out) }
        if let c = out.connection(with: .video) {
            if c.isVideoRotationAngleSupported(90) { c.videoRotationAngle = 90 }
            if c.isVideoMirroringSupported { c.automaticallyAdjustsVideoMirroring = false; c.isVideoMirrored = true }
        }
        session.commitConfiguration()
        session.startRunning()
    }

    private func say(_ text: String) {
        guard text != lastSaid else { return }
        lastSaid = text
        let cb = onStatus
        Task { @MainActor in cb(text) }
    }

    /// Eye opening = height ÷ width of the eye outline.
    private func opening(_ eye: VNFaceLandmarkRegion2D?) -> CGFloat? {
        guard let p = eye?.normalizedPoints, p.count >= 4 else { return nil }
        let xs = p.map(\.x), ys = p.map(\.y)
        let w = (xs.max() ?? 0) - (xs.min() ?? 0)
        return w > 0 ? ((ys.max() ?? 0) - (ys.min() ?? 0)) / w : nil
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        frame += 1
        guard !finished, frame % 2 == 0, let buf = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        let req = VNDetectFaceLandmarksRequest()
        try? VNImageRequestHandler(cvPixelBuffer: buf, orientation: .up).perform([req])
        let faces = req.results ?? []
        guard faces.count == 1, let face = faces.first else {
            say(faces.isEmpty ? "No face seen — face the camera in good light" : "Only you should be in the photo")
            return
        }
        if wantShot { shoot(buf, live: false); return }
        guard let l = opening(face.landmarks?.leftEye), let r = opening(face.landmarks?.rightEye) else { return }
        let ear = (l + r) / 2
        let yaw = abs(CGFloat(face.yaw?.doubleValue ?? 0))
        openLevel = max(openLevel * 0.985, ear)
        if !live {
            if ear < openLevel * 0.62 { closedSeen = true }
            else if closedSeen && ear > openLevel * 0.8 { live = true }
            if yaw > 0.35 { turned = true } else if turned && yaw < 0.15 { live = true }
            if live { liveAt = Date(); say("Good — hold still") } else { say("Look at the camera and blink\n(or turn your head left and right)") }
            return
        }
        // Take the photo with eyes open, facing the camera, a moment after the blink.
        if Date().timeIntervalSince(liveAt) > 0.35, ear > openLevel * 0.8, yaw < 0.2 { shoot(buf, live: true) }
    }

    private func shoot(_ buf: CVPixelBuffer, live: Bool) {
        let image = CIImage(cvPixelBuffer: buf)
        guard let cg = ci.createCGImage(image, from: image.extent) else { return }
        finished = true
        session.stopRunning()
        let img = UIImage(cgImage: cg)
        let cb = onShot
        Task { @MainActor in cb(img, live) }
    }
}

final class BlinkCameraVC: UIViewController {
    private var engine: BlinkEngine?
    private let done: (UIImage, Bool) -> Void
    private let status = UILabel()
    private let skip = UIButton(type: .system)
    private var preview: AVCaptureVideoPreviewLayer?

    init(done: @escaping (UIImage, Bool) -> Void) {
        self.done = done
        super.init(nibName: nil, bundle: nil)
        modalPresentationStyle = .fullScreen
    }
    required init?(coder: NSCoder) { fatalError() }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        let engine = BlinkEngine(onStatus: { [weak self] t in self?.status.text = t },
                                 onShot: { [weak self] img, live in self?.close(img, live) })
        self.engine = engine
        let preview = AVCaptureVideoPreviewLayer(session: engine.session)
        preview.videoGravity = .resizeAspectFill
        preview.frame = view.bounds
        view.layer.addSublayer(preview)
        self.preview = preview

        status.text = "Look at the camera and blink"
        status.textColor = .white
        status.font = .systemFont(ofSize: 20, weight: .semibold)
        status.textAlignment = .center
        status.numberOfLines = 0
        status.backgroundColor = UIColor.black.withAlphaComponent(0.45)
        status.layer.cornerRadius = 14
        status.layer.masksToBounds = true

        let cancel = UIButton(type: .system)
        cancel.setTitle("Cancel", for: .normal)
        cancel.setTitleColor(.white, for: .normal)
        cancel.titleLabel?.font = .systemFont(ofSize: 17, weight: .semibold)
        cancel.addAction(UIAction { [weak self] _ in self?.close(nil, false) }, for: .touchUpInside)

        skip.setTitle("Not detecting? Take photo without blink", for: .normal)
        skip.setTitleColor(.white, for: .normal)
        skip.titleLabel?.font = .systemFont(ofSize: 15)
        skip.titleLabel?.numberOfLines = 0
        skip.titleLabel?.textAlignment = .center
        skip.isHidden = true
        skip.addAction(UIAction { [weak self] _ in self?.engine?.takeWithoutBlink() }, for: .touchUpInside)

        for v in [status, cancel, skip] { v.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(v) }
        let g = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            cancel.topAnchor.constraint(equalTo: g.topAnchor, constant: 8),
            cancel.leadingAnchor.constraint(equalTo: g.leadingAnchor, constant: 16),
            status.leadingAnchor.constraint(equalTo: g.leadingAnchor, constant: 20),
            status.trailingAnchor.constraint(equalTo: g.trailingAnchor, constant: -20),
            status.bottomAnchor.constraint(equalTo: skip.topAnchor, constant: -14),
            status.heightAnchor.constraint(greaterThanOrEqualToConstant: 64),
            skip.leadingAnchor.constraint(equalTo: g.leadingAnchor, constant: 20),
            skip.trailingAnchor.constraint(equalTo: g.trailingAnchor, constant: -20),
            skip.bottomAnchor.constraint(equalTo: g.bottomAnchor, constant: -20),
        ])
        engine.begin()
        DispatchQueue.main.asyncAfter(deadline: .now() + 10) { [weak self] in self?.skip.isHidden = false }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        preview?.frame = view.bounds
    }

    private func close(_ img: UIImage?, _ live: Bool) {
        engine?.stop()
        let done = self.done
        dismiss(animated: true) { if let img { done(img, live) } }
    }
}

extension Presenter {
    /// Punch selfie: the live blink camera when the company asks for it, else the normal camera.
    /// `live` is nil for the normal camera, true when a blink was seen, false when the person skipped it.
    static func selfie(blink: Bool, _ done: @escaping (UIImage, Bool?) -> Void) {
        guard hasCamera else { return }
        if blink, let top = top() {
            top.present(BlinkCameraVC { img, live in done(img, live) }, animated: true)
        } else {
            camera(front: true) { done($0, nil) }
        }
    }

    static func blinkNote(_ live: Bool?) -> String { live == nil ? "" : (live == true ? " · Blink ✓" : " · Blink skipped") }
}
