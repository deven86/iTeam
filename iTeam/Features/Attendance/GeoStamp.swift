import UIKit
import MapKit
import CoreLocation

/// Punch selfies carry a geo-tag strip at the bottom, like a GPS camera: a small map with a pin,
/// the place name, full address, latitude/longitude, date and time, and "Punch in / out · iTeam".
enum GeoStamp {
    /// Stamps the selfie. Without a location it still adds the date, time and "Location unavailable".
    static func make(_ photo: UIImage, location: CLLocation?, label: String) async -> UIImage {
        let base = photo.scaled(maxSide: 720)
        var place: CLPlacemark?
        var map: UIImage?
        if let location {
            place = try? await CLGeocoder().reverseGeocodeLocation(location).first
            map = await snapshot(location)
        }
        return draw(base, place: place, location: location, map: map, label: label)
    }

    private static func snapshot(_ l: CLLocation) async -> UIImage? {
        let o = MKMapSnapshotter.Options()
        o.region = MKCoordinateRegion(center: l.coordinate, latitudinalMeters: 350, longitudinalMeters: 350)
        o.size = CGSize(width: 160, height: 160)
        o.mapType = .hybrid
        guard let shot = try? await MKMapSnapshotter(options: o).start() else { return nil }
        return UIGraphicsImageRenderer(size: o.size).image { _ in
            shot.image.draw(at: .zero)
            let p = shot.point(for: l.coordinate)
            let pin = UIImage(systemName: "mappin.circle.fill")?.withTintColor(.systemRed, renderingMode: .alwaysOriginal)
            pin?.draw(in: CGRect(x: p.x - 14, y: p.y - 14, width: 28, height: 28))
        }
    }

    private static func draw(_ img: UIImage, place: CLPlacemark?, location: CLLocation?, map: UIImage?, label: String) -> UIImage {
        let w = img.size.width, h = img.size.height
        let pad: CGFloat = w * 0.025
        let mapSide = w * 0.24
        let bandH = mapSide + pad * 2
        return UIGraphicsImageRenderer(size: img.size).image { ctx in
            img.draw(at: .zero)
            let band = CGRect(x: pad, y: h - bandH - pad, width: w - pad * 2, height: bandH)
            if let map {
                let r = CGRect(x: band.minX, y: band.minY + pad, width: mapSide, height: mapSide)
                UIBezierPath(roundedRect: r, cornerRadius: 10).addClip()
                map.draw(in: r)
                ctx.cgContext.resetClip()
            }
            let textX = map == nil ? band.minX : band.minX + mapSide + pad
            let box = CGRect(x: textX, y: band.minY, width: band.maxX - textX, height: bandH)
            UIColor.black.withAlphaComponent(0.55).setFill()
            UIBezierPath(roundedRect: box, cornerRadius: 12).fill()

            let title = [place?.subLocality ?? place?.locality, place?.administrativeArea, place?.country].compactMap { $0 }.joined(separator: ", ")
            let address = [place?.name, place?.thoroughfare, place?.locality, place?.administrativeArea, place?.postalCode, place?.country]
                .compactMap { $0 }.reduce(into: [String]()) { if !$0.contains($1) { $0.append($1) } }.joined(separator: ", ")
            let f = DateFormatter(); f.dateFormat = "EEEE, dd/MM/yyyy hh:mm a 'GMT' ZZZZZ"; f.locale = Locale(identifier: "en_IN")
            var lines: [(String, UIFont)] = []
            let big = UIFont.systemFont(ofSize: w * 0.04, weight: .semibold), small = UIFont.systemFont(ofSize: w * 0.026)
            lines.append((title.isEmpty ? "Location unavailable" : title + (place?.isoCountryCode == "IN" ? " 🇮🇳" : ""), big))
            if !address.isEmpty { lines.append((address, small)) }
            if let c = location?.coordinate { lines.append((String(format: "Lat %.6f° Long %.6f°", c.latitude, c.longitude), small)) }
            lines.append((f.string(from: .now), small))
            lines.append(("\(label) · iTeam Attendance", small))
            var y = box.minY + pad * 0.7
            for (text, font) in lines {
                let para = NSMutableParagraphStyle(); para.lineBreakMode = .byTruncatingTail
                let attrs: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: UIColor.white, .paragraphStyle: para]
                let r = CGRect(x: box.minX + pad * 0.8, y: y, width: box.width - pad * 1.6, height: font.lineHeight * (font == big ? 1 : 2.1))
                let used = (text as NSString).boundingRect(with: r.size, options: [.usesLineFragmentOrigin], attributes: attrs, context: nil).height
                (text as NSString).draw(with: r, options: [.usesLineFragmentOrigin, .truncatesLastVisibleLine], attributes: attrs, context: nil)
                y += min(used, r.height) + 2
            }
        }
    }
}
