import UserNotifications
import Foundation
import StoreKit

/// Paid modules with StoreKit 2. Purchases are verified on the device — no server.
@MainActor
final class Store: ObservableObject {
    static let shared = Store()
    static let careProductID = "com.jondhale.iteam.care.monthly"
    static let proProductID = "com.jondhale.iteam.pro.monthly"
    static let gymProductID = "com.jondhale.iteam.gym.monthly"
    static let mindProductID = "com.jondhale.iteam.mind.monthly"
    static let plusProductID = "com.jondhale.iteam.plus.monthly"
    static let khataProductID = "com.jondhale.iteam.khata.monthly"
    static let tuitionProductID = "com.jondhale.iteam.tuition.monthly"
    static let rentProductID = "com.jondhale.iteam.rent.monthly"
    static let admissionsProductID = "com.jondhale.iteam.admissions.monthly"
    static let vendorsProductID = "com.jondhale.iteam.vendors.monthly"
    static let procurementProductID = "com.jondhale.iteam.procurement.monthly"
    static let legalProductID = "com.jondhale.iteam.legal.monthly"
    static let clinicProductID = "com.jondhale.iteam.clinic.monthly"
    static let attendanceProductID = "com.jondhale.iteam.attendance.monthly"
    static let financeProProductID = "com.jondhale.iteam.financepro.monthly"
    static let petCareProductID = "com.jondhale.iteam.petcare.monthly"
    static let surveyProductID = "com.jondhale.iteam.survey.monthly"
    static let crmProductID = "com.jondhale.iteam.crm.monthly"
    static let societyProductID = "com.jondhale.iteam.society.monthly"
    static let buildProductID = "com.jondhale.iteam.build.monthly"
    static let allProducts = [careProductID, proProductID, gymProductID, mindProductID, plusProductID,
                              khataProductID, tuitionProductID, rentProductID, legalProductID, clinicProductID, attendanceProductID, financeProProductID, petCareProductID, surveyProductID, crmProductID, societyProductID, buildProductID, admissionsProductID, vendorsProductID, procurementProductID]
    /// iTeam Plus ✓ supporter badge (the owner has it free).
    var hasPlus: Bool { isOwner || active.contains(Self.plusProductID) }

    @Published private(set) var active: Set<String> = []
    @Published private(set) var products: [String: Product] = [:]
    @Published private(set) var isSandbox = false
    @Published private(set) var testUnlocked: Set<String>
    @Published var lastError: String?
    /// The app owner (super user): every module free on his Apple ID. See Owner.swift.
    @Published private(set) var isOwner = false { didSet { UserDefaults.standard.set(isOwner, forKey: "premium.extras") } }
    /// Owner-only extras (company logo, switching off "Made with iTeam"): the owner and the family & friends he picks in the Owner panel.
    var hasExtras: Bool { isOwner }

    private var updates: Task<Void, Never>?

    private init() {
        testUnlocked = Set(UserDefaults.standard.stringArray(forKey: "store.testUnlocked") ?? [])
        if UserDefaults.standard.bool(forKey: "care.testUnlock") { testUnlocked.insert(Self.careProductID) }
        isOwner = Owner.storedMatch()
        UserDefaults.standard.set(isOwner, forKey: "premium.extras")
        // App Store screenshots: no StoreKit (it would show an Apple Account sign-in alert on the simulator).
        if CommandLine.arguments.contains("-uiScreenshots") { return }
        updates = Task { [weak self] in
            for await result in Transaction.updates {
                if case .verified(let t) = result { await t.finish() }
                await self?.refresh()
            }
        }
        Task {
            await refresh()
            await loadProducts()
            if let app = try? await AppTransaction.shared, case .verified(let a) = app {
                isSandbox = a.environment != .production
            }
            if isOwner, !(await Owner.stillAuthorized()) { isOwner = false }
        }
    }

    /// Subscribed, the owner, or — in TestFlight/sandbox builds only — unlocked for testing.
    /// Launch offer: every module is free for one year from each user's first use
    /// (the iTeam Plus supporter badge stays optional). After that, data stays readable and exportable.
    static var allFree: Bool { Date.now < freeUntil }

    /// First use, kept in iCloud key-value storage so reinstalling doesn't restart the year.
    static var firstUse: Date {
        let kv = NSUbiquitousKeyValueStore.default
        let key = "iteam.firstUse"
        let local = UserDefaults.standard.object(forKey: key) as? Date
        let cloud = kv.object(forKey: key) as? Date
        let first = [local, cloud].compactMap { $0 }.min() ?? Date.now
        if local != first { UserDefaults.standard.set(first, forKey: key) }
        if cloud != first { kv.set(first, forKey: key); kv.synchronize() }
        return first
    }
    static var freeUntil: Date { Calendar.current.date(byAdding: .year, value: 1, to: firstUse) ?? firstUse.addingTimeInterval(365 * 86_400) }
    static var freeDaysLeft: Int { max(0, Calendar.current.dateComponents([.day], from: .now, to: freeUntil).day ?? 0) }

    /// Reminders 30, 7 and 1 day before the free year ends.
    static func scheduleFreeYearNotices() {
        let center = UNUserNotificationCenter.current()
        for days in [30, 7, 1] {
            let fire = freeUntil.addingTimeInterval(-Double(days) * 86_400 + 10 * 3600)
            guard fire > .now else { continue }
            let c = UNMutableNotificationContent()
            c.title = "Your free year of iTeam modules ends in \(days) day\(days == 1 ? "" : "s")"
            c.body = "Nothing is deleted: you can always read and export your data. To keep adding and editing in professional modules, subscribe in the Module Store."
            c.userInfo = ["tab": "hub"]
            center.add(UNNotificationRequest(identifier: "freeyear.\(days)", content: c,
                                             trigger: UNCalendarNotificationTrigger(dateMatching: Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: fire), repeats: false)))
        }
    }

    func isUnlocked(_ productID: String) -> Bool {
        (Self.allFree && productID != Self.plusProductID) || isOwner || active.contains(productID) || (isSandbox && testUnlocked.contains(productID))
    }

    func setOwner(_ on: Bool) { isOwner = on }

    var careUnlocked: Bool { isUnlocked(Self.careProductID) }
    var proUnlocked: Bool { isUnlocked(Self.proProductID) }

    func setTestUnlock(_ productID: String, _ on: Bool) {
        if on { testUnlocked.insert(productID) } else { testUnlocked.remove(productID) }
        UserDefaults.standard.set(Array(testUnlocked), forKey: "store.testUnlocked")
    }

    func refresh() async {
        var now: Set<String> = []
        for await result in Transaction.currentEntitlements {
            if case .verified(let t) = result, t.revocationDate == nil { now.insert(t.productID) }
        }
        active = now
    }

    func loadProducts() async {
        let list = (try? await Product.products(for: Self.allProducts + [Self.loomProductID] + (ThemeSale.on ? RewardTheme.paidProductIDs + SceneSpecs.productIDs : []))) ?? []
        products = Dictionary(uniqueKeysWithValues: list.map { ($0.id, $0) })
    }

    func purchase(_ productID: String) async {
        lastError = nil
        if products[productID] == nil { await loadProducts() }
        guard let product = products[productID] else {
            lastError = "This isn't on sale yet. Please try again later."
            return
        }
        do {
            switch try await product.purchase() {
            case .success(let verification):
                if case .verified(let t) = verification { await t.finish() }
                await refresh()
            case .userCancelled, .pending:
                break
            @unknown default:
                break
            }
        } catch {
            lastError = error.localizedDescription
        }
    }

    func restore() async {
        try? await AppStore.sync()
        await refresh()
    }
}
