import SwiftUI

/// The app's money sign, chosen at onboarding ("Where are you based?") and changeable in Settings (A36, 13 Dec 2026).
/// Every money label goes through here instead of a fixed ₹. Default: the phone's own region (₹ for India).
enum Currency {
    static let key = "app.currency"
    struct Place: Identifiable, Hashable { let id: String; let country: String; let flag: String; let code: String }

    /// Countries we are most likely to see first, then the rest by name.
    static let places: [Place] = [
        .init(id: "IN", country: "India", flag: "🇮🇳", code: "INR"), .init(id: "US", country: "United States", flag: "🇺🇸", code: "USD"),
        .init(id: "AE", country: "United Arab Emirates", flag: "🇦🇪", code: "AED"), .init(id: "GB", country: "United Kingdom", flag: "🇬🇧", code: "GBP"),
        .init(id: "SA", country: "Saudi Arabia", flag: "🇸🇦", code: "SAR"), .init(id: "QA", country: "Qatar", flag: "🇶🇦", code: "QAR"),
        .init(id: "OM", country: "Oman", flag: "🇴🇲", code: "OMR"), .init(id: "KW", country: "Kuwait", flag: "🇰🇼", code: "KWD"),
        .init(id: "BH", country: "Bahrain", flag: "🇧🇭", code: "BHD"), .init(id: "CA", country: "Canada", flag: "🇨🇦", code: "CAD"),
        .init(id: "AU", country: "Australia", flag: "🇦🇺", code: "AUD"), .init(id: "NZ", country: "New Zealand", flag: "🇳🇿", code: "NZD"),
        .init(id: "SG", country: "Singapore", flag: "🇸🇬", code: "SGD"), .init(id: "MY", country: "Malaysia", flag: "🇲🇾", code: "MYR"),
        .init(id: "NP", country: "Nepal", flag: "🇳🇵", code: "NPR"), .init(id: "BD", country: "Bangladesh", flag: "🇧🇩", code: "BDT"),
        .init(id: "LK", country: "Sri Lanka", flag: "🇱🇰", code: "LKR"), .init(id: "PK", country: "Pakistan", flag: "🇵🇰", code: "PKR"),
        .init(id: "DE", country: "Germany", flag: "🇩🇪", code: "EUR"), .init(id: "FR", country: "France", flag: "🇫🇷", code: "EUR"),
        .init(id: "IT", country: "Italy", flag: "🇮🇹", code: "EUR"), .init(id: "ES", country: "Spain", flag: "🇪🇸", code: "EUR"),
        .init(id: "NL", country: "Netherlands", flag: "🇳🇱", code: "EUR"), .init(id: "IE", country: "Ireland", flag: "🇮🇪", code: "EUR"),
        .init(id: "ZA", country: "South Africa", flag: "🇿🇦", code: "ZAR"), .init(id: "KE", country: "Kenya", flag: "🇰🇪", code: "KES"),
        .init(id: "NG", country: "Nigeria", flag: "🇳🇬", code: "NGN"), .init(id: "JP", country: "Japan", flag: "🇯🇵", code: "JPY"),
        .init(id: "CN", country: "China", flag: "🇨🇳", code: "CNY"), .init(id: "HK", country: "Hong Kong", flag: "🇭🇰", code: "HKD"),
        .init(id: "TH", country: "Thailand", flag: "🇹🇭", code: "THB"), .init(id: "ID", country: "Indonesia", flag: "🇮🇩", code: "IDR"),
        .init(id: "PH", country: "Philippines", flag: "🇵🇭", code: "PHP"), .init(id: "BR", country: "Brazil", flag: "🇧🇷", code: "BRL"),
        .init(id: "MX", country: "Mexico", flag: "🇲🇽", code: "MXN"), .init(id: "CH", country: "Switzerland", flag: "🇨🇭", code: "CHF"),
    ]
    static let signs: [String: String] = ["INR": "₹", "USD": "$", "GBP": "£", "EUR": "€", "JPY": "¥", "CNY": "¥", "AUD": "A$", "CAD": "C$",
        "NZD": "NZ$", "SGD": "S$", "HKD": "HK$", "PHP": "₱", "THB": "฿", "NGN": "₦", "BRL": "R$", "MXN": "MX$", "ZAR": "R"]

    static var code: String {
        if let c = UserDefaults.standard.string(forKey: key), !c.isEmpty { return c }
        return Locale.current.currency?.identifier ?? "INR"
    }
    static var region: String { UserDefaults.standard.string(forKey: key + ".region") ?? Locale.current.region?.identifier ?? "IN" }
    static func set(_ p: Place) { UserDefaults.standard.set(p.code, forKey: key); UserDefaults.standard.set(p.id, forKey: key + ".region") }
    /// "₹", "$", "AED " … (codes without a sign of their own are shown as the code and a space).
    static var symbol: String { signs[code] ?? code + " " }
    static var isIndia: Bool { code == "INR" }

    /// SF Symbol for the money sign: "indianrupeesign.circle.fill" → "dollarsign.circle.fill" for $, and a banknote
    /// for currencies without a symbol of their own.
    static func icon(_ suffix: String = "") -> String {
        let base: String? = switch code {
        case "INR": "indianrupeesign"
        case "USD", "CAD", "AUD", "NZD", "SGD", "HKD", "MXN": "dollarsign"
        case "GBP": "sterlingsign"
        case "EUR": "eurosign"
        case "JPY", "CNY": "yensign"
        default: nil
        }
        if let base { return base + suffix }
        return suffix.contains("fill") ? "banknote.fill" : "banknote"
    }

    /// 1,25,000 for India, 125,000 elsewhere; up to 2 decimals.
    static func number(_ v: Double, decimals: Bool = true) -> String {
        guard v.isFinite else { return "0" }
        let loc = Locale(identifier: isIndia ? "en_IN" : "en_US")
        return abs(v).formatted(.number.precision(.fractionLength(0...(decimals ? 2 : 0))).locale(loc))
    }
    static func money(_ v: Double, decimals: Bool = true) -> String {
        guard v.isFinite else { return symbol + "0" }
        return (v < 0 ? "-" : "") + symbol + number(v, decimals: decimals)
    }
    /// A field label with the sign: "Amount (₹)" / "Amount ($)" — the words still translated.
    static func label(_ words: String) -> String {
        String(localized: String.LocalizationValue(words)) + " (" + symbol.trimmingCharacters(in: .whitespaces) + ")"
    }
    /// Strips any money sign or code from typed / scanned text before reading the number.
    static func strip(_ s: String) -> String {
        var t = s.replacingOccurrences(of: ",", with: "")
        for x in Set(signs.values).union([code, "₹", "Rs.", "Rs", "INR"]) { t = t.replacingOccurrences(of: x, with: "") }
        return t.trimmingCharacters(in: .whitespaces)
    }
}

/// "Where are you based?" — onboarding and Settings.
struct CurrencyPicker: View {
    var onDone: (() -> Void)? = nil
    @State private var picked = Currency.region
    @State private var search = ""
    var body: some View {
        let list = Currency.places.filter { search.isEmpty || $0.country.localizedCaseInsensitiveContains(search) || $0.code.localizedCaseInsensitiveContains(search) }
        VStack(spacing: 12) {
            Text("Where are you based?").font(.title2.bold())
            Text("Money in iTeam is shown in your currency. You can change it later in Settings.").font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.center)
            TextField("Search country", text: $search).textFieldStyle(.roundedBorder)
            ScrollView {
                LazyVStack(spacing: 6) {
                    ForEach(list) { p in
                        Button { picked = p.id; Currency.set(p); Haptics.tap() } label: {
                            HStack {
                                Text(p.flag).font(.title2)
                                Text(p.country).foregroundStyle(.primary)
                                Spacer()
                                Text("\(Currency.signs[p.code] ?? p.code) · \(p.code)").font(.subheadline).foregroundStyle(.secondary)
                                if picked == p.id { Image(systemName: "checkmark.circle.fill").foregroundStyle(.tint) }
                            }
                            .padding(.horizontal, 14).padding(.vertical, 10)
                            .background(picked == p.id ? Color.accentColor.opacity(0.12) : Color.secondary.opacity(0.08), in: .rect(cornerRadius: 14))
                        }.buttonStyle(.plain)
                    }
                }
            }.frame(maxHeight: 380)
            if let onDone {
                Button {
                    if UserDefaults.standard.string(forKey: Currency.key) == nil, let p = Currency.places.first(where: { $0.id == picked }) { Currency.set(p) }
                    onDone()
                } label: { Text("Continue").frame(maxWidth: .infinity) }.buttonStyle(.glassProminent).controlSize(.large)
            }
        }
        .onAppear { if !Currency.places.contains(where: { $0.id == picked }) { picked = "IN" } }
    }
}
