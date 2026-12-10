import SwiftUI
import MapKit

/// Attendance → Rules & settings → Office location: move the map so the pin sits on the office, then set it.
/// The circle shows the allowed punch distance.
///
/// 10 Dec 2026 — this screen froze for some companies and worked for others. The difference between them is whether
/// an office is saved. With one, the map opened at that fixed place. Without one it opened as "follow me, or else
/// fit everything that is on the map", and the only thing on the map was the distance circle, which was itself drawn
/// at the middle of the map: the map fitted the circle, that moved the middle, the circle followed, the map fitted it
/// again, without end. Now the map ALWAYS opens at a fixed place, the circle is drawn over the map (it is not an
/// object on it, so nothing on the map depends on where the map is), and "my location" is our own button.
struct OfficePinPicker: View {
    @Binding var lat: Double
    @Binding var lon: Double
    let radius: Double
    @Environment(\.dismiss) private var dismiss
    @State private var position: MapCameraPosition
    @State private var center: CLLocationCoordinate2D?
    /// Width of the distance circle on the screen, in points (0 = not known yet, or too small / too big to draw).
    @State private var diameter: CGFloat = 0
    @State private var locating = false
    @State private var noLocation = false
    @State private var query = ""
    @State private var notFound = false

    init(lat: Binding<Double>, lon: Binding<Double>, radius: Double) {
        _lat = lat
        _lon = lon
        self.radius = radius
        _position = State(initialValue: .region(Self.start(lat.wrappedValue, lon.wrappedValue, radius)))
    }

    /// A real place on Earth (0, 0 means "not set").
    private static func valid(_ lat: Double, _ lon: Double) -> Bool {
        (lat != 0 || lon != 0) && lat.isFinite && lon.isFinite && abs(lat) <= 90 && abs(lon) <= 180
    }
    /// Where the map opens: the saved office, or else all of India until this phone's own position arrives.
    private static func start(_ lat: Double, _ lon: Double, _ radius: Double) -> MKCoordinateRegion {
        if valid(lat, lon) {
            let size = max(min(radius, 5000) * 4, 400)
            return MKCoordinateRegion(center: CLLocationCoordinate2D(latitude: lat, longitude: lon), latitudinalMeters: size, longitudinalMeters: size)
        }
        return MKCoordinateRegion(center: CLLocationCoordinate2D(latitude: 21.0, longitude: 78.5), span: MKCoordinateSpan(latitudeDelta: 26, longitudeDelta: 26))
    }

    var body: some View {
        ZStack {
            MapReader { proxy in
                Map(position: $position) { UserAnnotation() }
                    .onMapCameraChange(frequency: .continuous) { ctx in
                        let c = ctx.region.center
                        center = c
                        // How big the allowed distance is on the screen at this zoom.
                        let north = CLLocationCoordinate2D(latitude: min(89.9, c.latitude + radius / 111_320), longitude: c.longitude)
                        if let a = proxy.convert(c, to: .local), let b = proxy.convert(north, to: .local) {
                            let d = 2 * abs(a.y - b.y)
                            diameter = d.isFinite && d > 8 && d < 5000 ? d : 0
                        } else { diameter = 0 }
                    }
                    .mapControls { MapCompass(); MapScaleView() }
            }
            if diameter > 0 {
                Circle().fill(.blue.opacity(0.15)).overlay(Circle().stroke(.blue, lineWidth: 1))
                    .frame(width: diameter, height: diameter).allowsHitTesting(false)
            }
            Image(systemName: "mappin").font(.system(size: 40)).foregroundStyle(.red).offset(y: -20).allowsHitTesting(false)
        }
        .safeAreaInset(edge: .bottom) {
            VStack(spacing: 8) {
                if let c = center { Text(String(format: "%.5f, %.5f · circle = %d m", c.latitude, c.longitude, Int(radius))).font(.caption).monospacedDigit() }
                Button {
                    if let c = center, Self.valid(c.latitude, c.longitude) { lat = c.latitude; lon = c.longitude; Haptics.success(); dismiss() }
                } label: { Label("Set the office here", systemImage: "checkmark.circle.fill").frame(maxWidth: .infinity) }
                .buttonStyle(.glassProminent).disabled(center == nil)
            }
            .padding().background(.ultraThinMaterial)
        }
        .searchable(text: $query, prompt: "Search a place or address")
        .onSubmit(of: .search) { search() }
        .alert("Place not found", isPresented: $notFound) { Button("OK") {} }
        .alert("Your location is not available", isPresented: $noLocation) { Button("OK") {} } message: {
            Text("Allow Location for iTeam in iPhone Settings, or search for the address above.")
        }
        .navigationTitle("Office on the map")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { goToMe(tellIfMissing: true) } label: {
                    if locating { ProgressView() } else { Image(systemName: "location.fill") }
                }
                .accessibilityLabel("My location")
            }
        }
        .task {
            // No office saved yet: open near this phone. First the place it was last seen (at once), then its fresh
            // position; neither moves the map once you have moved it yourself.
            guard !Self.valid(lat, lon) else { return }
            if let l = AttLocator.shared.lastKnown { show(l.coordinate, meters: 1500) }
            goToMe(tellIfMissing: false)
        }
    }

    private func show(_ c: CLLocationCoordinate2D, meters: Double) {
        guard Self.valid(c.latitude, c.longitude) else { return }
        position = .region(MKCoordinateRegion(center: c, latitudinalMeters: meters, longitudinalMeters: meters))
    }

    private func goToMe(tellIfMissing: Bool) {
        guard !locating else { return }
        locating = true
        Task { @MainActor in
            let l = await AttLocator.shared.current()
            locating = false
            if let l {
                // Asked for by the button: always go. On opening: only if the map has not been moved by hand meanwhile.
                if tellIfMissing || !position.positionedByUser { show(l.coordinate, meters: max(min(radius, 5000) * 4, 400)) }
            } else if tellIfMissing { noLocation = true }
        }
    }

    private func search() {
        let req = MKLocalSearch.Request()
        req.naturalLanguageQuery = query
        if let c = center { req.region = MKCoordinateRegion(center: c, latitudinalMeters: 50_000, longitudinalMeters: 50_000) }
        Task { @MainActor in
            guard let item = try? await MKLocalSearch(request: req).start().mapItems.first else { notFound = true; return }
            show(item.placemark.coordinate, meters: 500)
        }
    }
}
