import SwiftUI

struct CropItem: Identifiable { let id = UUID(); let image: UIImage }

/// Move and zoom a photo inside a circle, then save it as the profile photo (256 px, like before).
struct PhotoCropper: View {
    let image: UIImage
    let done: (Data?) -> Void
    @State private var scale: CGFloat = 1
    @State private var lastScale: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var lastOffset: CGSize = .zero
    private let side: CGFloat = 300

    /// Size of the picture at scale 1: fills the circle.
    private var base: CGSize {
        let s = max(side / image.size.width, side / image.size.height)
        return CGSize(width: image.size.width * s, height: image.size.height * s)
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 24) {
                Spacer()
                Image(uiImage: image).resizable()
                    .frame(width: base.width * scale, height: base.height * scale)
                    .offset(offset)
                    .frame(width: side, height: side)
                    .clipShape(Circle())
                    .overlay(Circle().stroke(.white.opacity(0.8), lineWidth: 2))
                    .contentShape(Circle())
                    .gesture(SimultaneousGesture(
                        DragGesture().onChanged { v in offset = clamp(CGSize(width: lastOffset.width + v.translation.width, height: lastOffset.height + v.translation.height), scale) }
                            .onEnded { _ in lastOffset = offset },
                        MagnifyGesture().onChanged { v in scale = min(5, max(1, lastScale * v.magnification)); offset = clamp(offset, scale) }
                            .onEnded { _ in lastScale = scale; lastOffset = offset }))
                Text("Drag to move · pinch to zoom").font(.footnote).foregroundStyle(.white.opacity(0.75))
                Spacer()
            }
            .frame(maxWidth: .infinity)
            .background(Color.black.ignoresSafeArea())
            .navigationTitle("Adjust photo")
            .navigationBarTitleDisplayMode(.inline)
            .toolbarColorScheme(.dark, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { done(nil) } }
                ToolbarItem(placement: .confirmationAction) { Button("Use photo") { done(render()) }.bold() }
            }
        }
    }

    /// Keep the circle covered (no empty edges).
    private func clamp(_ o: CGSize, _ s: CGFloat) -> CGSize {
        let maxX = max(0, (base.width * s - side) / 2), maxY = max(0, (base.height * s - side) / 2)
        return CGSize(width: min(maxX, max(-maxX, o.width)), height: min(maxY, max(-maxY, o.height)))
    }

    private func render() -> Data? {
        let out: CGFloat = 512
        let k = out / side
        let img = UIGraphicsImageRenderer(size: CGSize(width: out, height: out)).image { _ in
            let w = base.width * scale * k, h = base.height * scale * k
            image.draw(in: CGRect(x: (out - w) / 2 + offset.width * k, y: (out - h) / 2 + offset.height * k, width: w, height: h))
        }
        return img.scaled(maxSide: 256).jpegData(compressionQuality: 0.75)
    }
}

/// Asked once after setup: birthday (for the birthday card) and an age check (18+ for Rooms).
struct BirthdayAskView: View {
    @EnvironmentObject var engine: SyncEngine
    let done: () -> Void
    @State private var date = Calendar.current.date(byAdding: .year, value: -25, to: .now)!

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    DatePicker("Birthday", selection: $date, in: ...Date.now, displayedComponents: .date)
                        .datePickerStyle(.wheel).labelsHidden()
                } footer: {
                    Text("On your birthday your chat card shows a Happy birthday theme for everyone. Only the day and month are shared, never the year. Rooms are for people aged 18 and over.")
                }
            }
            .navigationTitle("When's your birthday?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Not now") { done() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        Birthday.date = date
                        Task { await Rewards.shared.publish(me: engine.me) }
                        done()
                    }.bold()
                }
            }
        }
    }
}
