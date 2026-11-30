import ImageIO
import UIKit

/// Loads pictures at the size they're shown — never the full original.
///
/// A 48-megapixel photo decoded in full takes ~190 MB; a chat with a few of them pushed the app to 3 GB and
/// iOS killed it. ImageIO makes a small bitmap straight from the file (the full image is never decoded),
/// and results sit in a size-limited cache that iOS empties under memory pressure.
enum ImageLoader {
    private static let cache: NSCache<NSString, UIImage> = {
        let c = NSCache<NSString, UIImage>()
        c.totalCostLimit = 80 * 1024 * 1024   // ~80 MB of decoded pictures at most
        c.countLimit = 400
        return c
    }()

    /// Picture from a file, longest side at most `maxPixels`. Safe to call off the main thread.
    nonisolated static func file(_ url: URL, maxPixels: Int) -> UIImage? {
        let key = "\(url.path)#\(maxPixels)" as NSString
        if let hit = cache.object(forKey: key) { return hit }
        guard let src = CGImageSourceCreateWithURL(url as CFURL, [kCGImageSourceShouldCache: false] as CFDictionary) else { return nil }
        return make(src, key: key, maxPixels: maxPixels)
    }

    /// Picture from bytes in memory (avatars, previews), longest side at most `maxPixels`.
    nonisolated static func data(_ data: Data, maxPixels: Int) -> UIImage? {
        let key = "\(data.count)-\(data.prefix(64).hashValue)-\(data.suffix(64).hashValue)#\(maxPixels)" as NSString
        if let hit = cache.object(forKey: key) { return hit }
        guard let src = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary) else { return nil }
        return make(src, key: key, maxPixels: maxPixels)
    }

    private nonisolated static func make(_ src: CGImageSource, key: NSString, maxPixels: Int) -> UIImage? {
        let opts: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,     // respect the photo's rotation
            kCGImageSourceShouldCacheImmediately: true,           // decode now (off the main thread), not while drawing
            kCGImageSourceThumbnailMaxPixelSize: max(1, maxPixels),
        ]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, opts as CFDictionary) else { return nil }
        let img = UIImage(cgImage: cg)
        cache.setObject(img, forKey: key, cost: cg.bytesPerRow * cg.height)
        return img
    }

    /// Async helper for views: decodes away from the main thread.
    static func fileAsync(_ url: URL, maxPixels: Int) async -> UIImage? {
        await Task.detached(priority: .userInitiated) { file(url, maxPixels: maxPixels) }.value
    }

    static func clear() { cache.removeAllObjects() }
}
