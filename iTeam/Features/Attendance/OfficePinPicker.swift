import SwiftUI
import MapKit

/// Attendance → Rules & settings → Office location: move the map so the pin sits on the office, then set it.
/// The circle shows the allowed punch distance.
struct OfficePinPicker: View {
    @Binding var lat: Double
    @Binding var lon: Double
    let radius: Double
    @Environment(\.dismiss) private var dismiss
    @State private var position: MapCameraPosition = .userLocation(fallback: .automatic)
    @State private var center: CLLocationCoordinate2D?
    @State private var query = ""
    @State private var notFound = false

    var body: some View {
        ZStack {
            Map(position: $position) {
                if let c = center { MapCircle(center: c, radius: radius).foregroundStyle(.blue.opacity(0.15)).stroke(.blue, lineWidth: 1) }
                UserAnnotation()
            }
            .onMapCameraChange(frequency: .continuous) { center = $0.region.center }
            .mapControls { MapUserLocationButton(); MapCompass(); MapScaleView() }
            Image(systemName: "mappin").font(.system(size: 40)).foregroundStyle(.red).offset(y: -20).allowsHitTesting(false)
        }
        .safeAreaInset(edge: .bottom) {
            VStack(spacing: 8) {
                if let c = center { Text(String(format: "%.5f, %.5f · circle = %d m", c.latitude, c.longitude, Int(radius))).font(.caption).monospacedDigit() }
                Button {
                    if let c = center { lat = c.latitude; lon = c.longitude; Haptics.success(); dismiss() }
                } label: { Label("Set the office here", systemImage: "checkmark.circle.fill").frame(maxWidth: .infinity) }
                .buttonStyle(.glassProminent).disabled(center == nil)
            }
            .padding().background(.ultraThinMaterial)
        }
        .searchable(text: $query, prompt: "Search a place or address")
        .onSubmit(of: .search) { search() }
        .alert("Place not found", isPresented: $notFound) { Button("OK") {} }
        .navigationTitle("Office on the map")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            if lat != 0 || lon != 0 {
                position = .region(MKCoordinateRegion(center: CLLocationCoordinate2D(latitude: lat, longitude: lon), latitudinalMeters: max(radius * 4, 400), longitudinalMeters: max(radius * 4, 400)))
            }
        }
    }

    private func search() {
        let req = MKLocalSearch.Request()
        req.naturalLanguageQuery = query
        if let c = center { req.region = MKCoordinateRegion(center: c, latitudinalMeters: 50_000, longitudinalMeters: 50_000) }
        Task { @MainActor in
            guard let item = try? await MKLocalSearch(request: req).start().mapItems.first else { notFound = true; return }
            position = .region(MKCoordinateRegion(center: item.placemark.coordinate, latitudinalMeters: 500, longitudinalMeters: 500))
        }
    }
}
