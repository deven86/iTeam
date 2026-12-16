import PhotosUI
import SwiftData
import SwiftUI

/// Company logos on PDFs (premium extra: the owner and his family & friends).
/// One default brand plus one per company; a PDF uses the selected company's logo, else the default.
enum CompanyBrand {
    private static var dir: URL {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Brand", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }
    static func url(_ key: String) -> URL { dir.appendingPathComponent((key.isEmpty ? "default" : key) + ".png") }
    private static let cache = NSCache<NSString, UIImage>()
    private static let lock = NSLock()
    nonisolated(unsafe) private static var looked: [String: Date] = [:]
    nonisolated(unsafe) private static var none: Set<String> = []

    /// A company's logo. Looked up at most once every 30 seconds per company (16 Dec 2026): it used to be read from
    /// disk, and the company fetched from the database, for every row on every redraw — Settings → Company logo froze
    /// and iTeam closed (testers' crash reports, 13–14 Dec).
    static func logo(_ key: String) -> UIImage? {
        lock.lock()
        let fresh = looked[key].map { Date().timeIntervalSince($0) < 30 } ?? false
        let miss = none.contains(key)
        lock.unlock()
        if fresh {
            if miss { return nil }
            if let i = cache.object(forKey: key as NSString) { return i }
        }
        let found = load(key)
        // Off the screen's thread a company's own logo cannot be looked up: that is not remembered as "no logo".
        if found != nil || Thread.isMainThread {
            lock.lock(); looked[key] = Date(); if found == nil { none.insert(key) } else { none.remove(key) }; lock.unlock()
        }
        if let found { cache.setObject(found, forKey: key as NSString) }
        return found
    }
    private static func load(_ key: String) -> UIImage? {
        if let i = UIImage(contentsOfFile: url(key).path) { return i }
        // Set by the company's owner or an admin on their phone: it arrives with the company.
        guard !key.isEmpty, Thread.isMainThread, let b64 = MainActor.assumeIsolated({ SyncEngine.shared.attRecord(key)?.company.logo }), let d = Data(base64Encoded: b64) else { return nil }
        return UIImage(data: d)
    }
    /// Small enough to travel with the company record (about 20 KB).
    static func shareable(_ image: UIImage) -> String? { image.resized(maxSide: 256).jpegData(compressionQuality: 0.8)?.base64EncodedString() }
    static func name(_ key: String) -> String { UserDefaults.standard.string(forKey: "brand.name." + (key.isEmpty ? "default" : key)) ?? "" }
    static func set(_ key: String, image: UIImage?, name: String) {
        if let image, let png = image.resized(maxSide: 600).pngData() { try? png.write(to: url(key)) } else if image == nil { try? FileManager.default.removeItem(at: url(key)) }
        UserDefaults.standard.set(name, forKey: "brand.name." + (key.isEmpty ? "default" : key))
        lock.lock(); looked[key] = nil; none.remove(key); lock.unlock()
        cache.removeObject(forKey: key as NSString)
    }
    /// What goes at the top-left of PDFs now: (logo, name) or nil for the iTeam brand.
    static var current: (UIImage, String)? {
        // A company's own logo goes on PDFs from its modules for everyone in it. The personal default logo (no company)
        // stays an iTeam Plus extra.
        let active = UserDefaults.standard.string(forKey: "activeCompanyID") ?? ""
        if !active.isEmpty, let l = logo(active) {
            let n = name(active)
            return (l, n.isEmpty && Thread.isMainThread ? (MainActor.assumeIsolated { SyncEngine.shared.attRecord(active)?.company.name } ?? "") : n)
        }
        guard UserDefaults.standard.bool(forKey: "premium.extras") else { return nil }
        if let l = logo("") { return (l, name("")) }
        return nil
    }
}

extension UIImage {
    func resized(maxSide: CGFloat) -> UIImage {
        let s = max(size.width, size.height)
        guard s > maxSide else { return self }
        let k = maxSide / s
        let n = CGSize(width: size.width * k, height: size.height * k)
        return UIGraphicsImageRenderer(size: n).image { _ in draw(in: CGRect(origin: .zero, size: n)) }
    }
}

struct CompanyLogoView: View {
    @Query(filter: #Predicate<AttRecord> { $0.kind == "company" && !$0.deleted }) private var companies: [AttRecord]
    var body: some View {
        List {
            Section {
                NavigationLink { BrandEditor(key: "", title: "Default (all PDFs)") } label: { row("", "Default (all PDFs)") }
            } footer: { Text("Used when no company is selected, or the selected company has no logo of its own.") }
            if !companies.isEmpty {
                Section("Companies") {
                    ForEach(companies) { c in
                        NavigationLink { BrandEditor(key: c.id, title: c.company.name) } label: { row(c.id, c.company.name) }
                    }
                }
            }
        }
        .navigationTitle("Company logo")
        .lookScreen()
    }
    private func row(_ key: String, _ title: String) -> some View {
        HStack(spacing: 12) {
            if let l = CompanyBrand.logo(key) { Image(uiImage: l).resizable().scaledToFit().frame(width: 44, height: 44) }
            else { Image(systemName: "photo.badge.plus").frame(width: 44, height: 44).foregroundStyle(.secondary) }
            Text(title.isEmpty ? "Company" : title)
        }
    }
}

private struct BrandEditor: View {
    let key: String
    let title: String
    @State private var item: PhotosPickerItem?
    @State private var image: UIImage?
    @State private var name = ""
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        Form {
            Section("Logo") {
                HStack {
                    Spacer()
                    if let image { Image(uiImage: image).resizable().scaledToFit().frame(height: 110) }
                    else { Image(systemName: "photo").font(.largeTitle).foregroundStyle(.secondary).frame(height: 110) }
                    Spacer()
                }
                PhotosPicker(selection: $item, matching: .images) { Label(image == nil ? "Choose logo" : "Change logo", systemImage: "photo.on.rectangle") }
                if image != nil { Button("Remove logo", role: .destructive) { image = nil } }
            }
            Section("Name shown next to it") { TextField("e.g. Jondhale & Associates", text: $name) }
            Section { Text("Appears at the top-left of every PDF you export, in place of the iTeam logo.").font(.footnote).foregroundStyle(.secondary) }
        }
        .navigationTitle(title.isEmpty ? "Company" : title)
        .toolbar { Button("Save") { CompanyBrand.set(key, image: image, name: name); Haptics.success(); dismiss() } }
        .onAppear { image = CompanyBrand.logo(key); name = CompanyBrand.name(key).isEmpty ? title : CompanyBrand.name(key) }
        .onChange(of: item) { _, it in
            Task { if let d = try? await it?.loadTransferable(type: Data.self), let i = UIImage(data: d) { image = i } }
        }
    }
}
