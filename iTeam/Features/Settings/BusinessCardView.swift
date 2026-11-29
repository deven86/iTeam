import SwiftUI

/// Settings → My business card: name, company, contact details and an iTeam QR that adds you
/// (and invites people who don't have iTeam yet). Shared as an image or PDF.
struct BusinessCardView: View {
    @EnvironmentObject var engine: SyncEngine
    @AppStorage("card.title") private var title = ""
    @AppStorage("card.company") private var company = ""
    @AppStorage("card.phone") private var phone = ""
    @AppStorage("card.email") private var email = ""
    @AppStorage("card.website") private var website = ""
    @AppStorage("card.address") private var address = ""
    @AppStorage("card.color") private var color = 0
    @State private var share: ShareItems?

    static let colors: [[Color]] = [[Color(hex: 0x6C3EF4), Color(hex: 0xB794F6)], [Color(hex: 0x11998E), Color(hex: 0x38EF7D)],
                                    [Color(hex: 0x232526), Color(hex: 0x414345)], [Color(hex: 0xF7971E), Color(hex: 0xFFD200)], [Color(hex: 0x4776E6), Color(hex: 0x8E54E9)]]

    var body: some View {
        Form {
            Section { card.listRowInsets(EdgeInsets()).listRowBackground(Color.clear) }
            Section("On the card") {
                TextField("Title (e.g. Advocate, Director)", text: $title)
                TextField("Company / firm", text: $company)
                TextField("Phone", text: $phone).keyboardType(.phonePad)
                TextField("Email", text: $email).keyboardType(.emailAddress).textInputAutocapitalization(.never)
                TextField("Website", text: $website).keyboardType(.URL).textInputAutocapitalization(.never)
                TextField("Address", text: $address, axis: .vertical)
                Picker("Colour", selection: $color) { ForEach(0..<Self.colors.count, id: \.self) { i in Text(["Violet", "Green", "Graphite", "Sunrise", "Blue"][i]).tag(i) } }
            }
            Section {
                Button("Share as image", systemImage: "photo") { if let img = render() { share = ShareItems(items: [img]) } }
                Button("Share as PDF", systemImage: "doc.richtext") { if let u = pdf() { share = ShareItems(items: [u]) } }
            } footer: { Text("The QR adds you on iTeam. People without iTeam are taken to the install page first.") }
        }
        .navigationTitle("My business card")
        .shareSheet($share)
    }

    private var card: some View {
        let inv = engine.myInvite
        return HStack(alignment: .top, spacing: 14) {
            VStack(alignment: .leading, spacing: 4) {
                Text(engine.myName).font(.title2.bold())
                if !title.isEmpty { Text(title).font(.subheadline) }
                if !company.isEmpty { Text(company).font(.subheadline.bold()).padding(.bottom, 4) }
                Group {
                    if !phone.isEmpty { Label(phone, systemImage: "phone.fill") }
                    if !email.isEmpty { Label(email, systemImage: "envelope.fill") }
                    if !website.isEmpty { Label(website, systemImage: "globe") }
                    if !address.isEmpty { Label(address, systemImage: "mappin.and.ellipse") }
                }.font(.caption)
                Spacer(minLength: 6)
                Text("Chat with me on iTeam").font(.caption2.bold()).opacity(0.85)
            }
            Spacer()
            if let img = QRCode.image(inv.url.absoluteString) {
                Image(uiImage: img).interpolation(.none).resizable().scaledToFit()
                    .frame(width: 104, height: 104).padding(6)
                    .background(.white, in: RoundedRectangle(cornerRadius: 12))
            }
        }
        .foregroundStyle(.white)
        .padding(18)
        .frame(width: 350, height: 210, alignment: .topLeading)
        .background(LinearGradient(colors: Self.colors[min(color, Self.colors.count - 1)], startPoint: .topLeading, endPoint: .bottomTrailing),
                    in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .frame(maxWidth: .infinity)
        .padding(.vertical, 6)
    }

    @MainActor private func render() -> UIImage? {
        let r = ImageRenderer(content: card.environmentObject(engine))
        r.scale = 3
        return r.uiImage
    }

    @MainActor private func pdf() -> URL? {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(engine.myName) - business card.pdf")
        let r = ImageRenderer(content: card.environmentObject(engine))
        var ok = false
        r.render { size, draw in
            var box = CGRect(origin: .zero, size: size)
            guard let ctx = CGContext(url as CFURL, mediaBox: &box, nil) else { return }
            ctx.beginPDFPage(nil); draw(ctx); ctx.endPDFPage(); ctx.closePDF(); ok = true
        }
        return ok ? url : nil
    }
}
