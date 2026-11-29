import SwiftUI

/// Country → state → city pickers. Countries come from iOS (every country, in the phone's language);
/// India has all states/UTs and their main cities preloaded; elsewhere state and city are typed.
enum Places {
    static var countries: [(code: String, name: String)] {
        Locale.Region.isoRegions.filter { $0.subRegions.isEmpty && $0.identifier.count == 2 }
            .compactMap { r in Locale.current.localizedString(forRegionCode: r.identifier).map { (r.identifier, $0) } }
            .sorted { $0.1 < $1.1 }
    }

    static let india: [String: [String]] = [
        "Andhra Pradesh": ["Visakhapatnam", "Vijayawada", "Guntur", "Nellore", "Tirupati", "Kurnool", "Amaravati"],
        "Arunachal Pradesh": ["Itanagar", "Naharlagun", "Pasighat", "Tawang"],
        "Assam": ["Guwahati", "Dibrugarh", "Silchar", "Jorhat", "Tezpur"],
        "Bihar": ["Patna", "Gaya", "Bhagalpur", "Muzaffarpur", "Darbhanga"],
        "Chhattisgarh": ["Raipur", "Bhilai", "Bilaspur", "Korba", "Durg"],
        "Goa": ["Panaji", "Margao", "Vasco da Gama", "Mapusa", "Ponda"],
        "Gujarat": ["Ahmedabad", "Surat", "Vadodara", "Rajkot", "Gandhinagar", "Bhavnagar", "Jamnagar"],
        "Haryana": ["Gurugram", "Faridabad", "Panipat", "Ambala", "Karnal", "Hisar", "Rohtak"],
        "Himachal Pradesh": ["Shimla", "Manali", "Dharamshala", "Solan", "Mandi"],
        "Jharkhand": ["Ranchi", "Jamshedpur", "Dhanbad", "Bokaro", "Hazaribagh"],
        "Karnataka": ["Bengaluru", "Mysuru", "Mangaluru", "Hubballi", "Belagavi", "Kalaburagi"],
        "Kerala": ["Thiruvananthapuram", "Kochi", "Kozhikode", "Thrissur", "Kollam", "Kannur"],
        "Madhya Pradesh": ["Bhopal", "Indore", "Jabalpur", "Gwalior", "Ujjain", "Sagar"],
        "Maharashtra": ["Mumbai", "Pune", "Thane", "Navi Mumbai", "Nagpur", "Nashik", "Aurangabad (Chh. Sambhajinagar)", "Solapur", "Kolhapur", "Kalyan-Dombivli", "Vasai-Virar", "Amravati", "Sangli", "Satara", "Ahmednagar", "Jalgaon", "Latur", "Nanded", "Ratnagiri", "Palghar", "Raigad (Alibag)"],
        "Manipur": ["Imphal", "Thoubal", "Bishnupur"],
        "Meghalaya": ["Shillong", "Tura", "Jowai"],
        "Mizoram": ["Aizawl", "Lunglei", "Champhai"],
        "Nagaland": ["Kohima", "Dimapur", "Mokokchung"],
        "Odisha": ["Bhubaneswar", "Cuttack", "Rourkela", "Puri", "Sambalpur", "Berhampur"],
        "Punjab": ["Ludhiana", "Amritsar", "Jalandhar", "Patiala", "Mohali", "Bathinda"],
        "Rajasthan": ["Jaipur", "Jodhpur", "Udaipur", "Kota", "Ajmer", "Bikaner"],
        "Sikkim": ["Gangtok", "Namchi", "Gyalshing"],
        "Tamil Nadu": ["Chennai", "Coimbatore", "Madurai", "Tiruchirappalli", "Salem", "Tirunelveli", "Vellore"],
        "Telangana": ["Hyderabad", "Warangal", "Nizamabad", "Karimnagar", "Khammam"],
        "Tripura": ["Agartala", "Udaipur (Tripura)", "Dharmanagar"],
        "Uttar Pradesh": ["Lucknow", "Kanpur", "Noida", "Ghaziabad", "Agra", "Varanasi", "Prayagraj", "Meerut", "Bareilly"],
        "Uttarakhand": ["Dehradun", "Haridwar", "Rishikesh", "Haldwani", "Nainital"],
        "West Bengal": ["Kolkata", "Howrah", "Durgapur", "Asansol", "Siliguri", "Kharagpur"],
        "Andaman and Nicobar Islands": ["Port Blair"],
        "Chandigarh": ["Chandigarh"],
        "Dadra and Nagar Haveli and Daman and Diu": ["Daman", "Diu", "Silvassa"],
        "Delhi": ["New Delhi", "Delhi"],
        "Jammu and Kashmir": ["Srinagar", "Jammu", "Anantnag", "Baramulla"],
        "Ladakh": ["Leh", "Kargil"],
        "Lakshadweep": ["Kavaratti"],
        "Puducherry": ["Puducherry", "Karaikal", "Mahe", "Yanam"],
    ]
}

/// Three linked pickers stored in BuildData keys "country", "state", "city".
struct PlaceFields: View {
    @Binding var d: BuildData
    @State private var otherCity = false
    var body: some View {
        Picker("Country", selection: Binding(get: { d["country"].isEmpty ? "IN" : d["country"] }, set: { d["country"] = $0; d["state"] = ""; d["city"] = "" })) {
            ForEach(Places.countries, id: \.code) { c in Text(c.name).tag(c.code) }
        }
        if (d["country"].isEmpty ? "IN" : d["country"]) == "IN" {
            Picker("State", selection: Binding(get: { d["state"] }, set: { d["state"] = $0; d["city"] = "" })) {
                Text("Choose…").tag("")
                ForEach(Places.india.keys.sorted(), id: \.self) { Text($0).tag($0) }
            }
            if let cities = Places.india[d["state"]] {
                Picker("City", selection: Binding(get: { cities.contains(d["city"]) || d["city"].isEmpty ? d["city"] : "__other" },
                                                  set: { if $0 == "__other" { otherCity = true; d["city"] = "" } else { otherCity = false; d["city"] = $0 } })) {
                    Text("Choose…").tag("")
                    ForEach(cities, id: \.self) { Text($0).tag($0) }
                    Text("Other…").tag("__other")
                }
                if otherCity || (!d["city"].isEmpty && !cities.contains(d["city"])) {
                    TextField("City / town / village", text: Binding(get: { d["city"] }, set: { d["city"] = $0 }))
                }
            }
        } else {
            TextField("State / province", text: Binding(get: { d["state"] }, set: { d["state"] = $0 }))
            TextField("City", text: Binding(get: { d["city"] }, set: { d["city"] = $0 }))
        }
    }
}
