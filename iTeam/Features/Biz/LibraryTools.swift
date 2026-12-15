import SwiftUI

/// Library: the ISBN barcode on a book fills the book form; QR labels for books and shelves.
enum BookLookup {
    struct Book { var title = "", author = "", publisher = "", year = "", category = "" }

    /// Digits only (and a final X for old 10-digit numbers).
    static func clean(_ s: String) -> String { String(s.uppercased().filter { $0.isNumber || $0 == "X" }) }

    static func isISBN(_ s: String) -> Bool {
        let c = clean(s)
        return (c.count == 13 && (c.hasPrefix("978") || c.hasPrefix("979"))) || c.count == 10
    }

    /// Asks two free public book catalogues for the book. Only the ISBN leaves the phone.
    static func find(_ isbn: String) async -> Book? {
        let n = clean(isbn)
        guard !n.isEmpty else { return nil }
        if let b = await openLibrary(n) { return b }
        return await googleBooks(n)
    }

    private static func json(_ link: String) async -> Any? {
        guard let url = URL(string: link) else { return nil }
        var req = URLRequest(url: url); req.timeoutInterval = 12
        guard let (data, resp) = try? await URLSession.shared.data(for: req), (resp as? HTTPURLResponse)?.statusCode == 200 else { return nil }
        return try? JSONSerialization.jsonObject(with: data)
    }

    private static func openLibrary(_ n: String) async -> Book? {
        guard let top = await json("https://openlibrary.org/api/books?bibkeys=ISBN:\(n)&format=json&jscmd=data") as? [String: Any],
              let d = top["ISBN:\(n)"] as? [String: Any], let title = d["title"] as? String, !title.isEmpty else { return nil }
        func names(_ key: String) -> String { ((d[key] as? [[String: Any]]) ?? []).compactMap { $0["name"] as? String }.prefix(3).joined(separator: ", ") }
        var b = Book(title: title, author: names("authors"), publisher: names("publishers"), year: d["publish_date"] as? String ?? "")
        if let sub = d["subtitle"] as? String, !sub.isEmpty { b.title += ": " + sub }
        b.category = ((d["subjects"] as? [[String: Any]]) ?? []).compactMap { $0["name"] as? String }.first ?? ""
        return b
    }

    private static func googleBooks(_ n: String) async -> Book? {
        guard let top = await json("https://www.googleapis.com/books/v1/volumes?q=isbn:\(n)") as? [String: Any],
              let v = ((top["items"] as? [[String: Any]])?.first?["volumeInfo"]) as? [String: Any], let title = v["title"] as? String, !title.isEmpty else { return nil }
        var b = Book(title: title, author: ((v["authors"] as? [String]) ?? []).prefix(3).joined(separator: ", "),
                     publisher: v["publisher"] as? String ?? "", year: v["publishedDate"] as? String ?? "")
        if let sub = v["subtitle"] as? String, !sub.isEmpty { b.title += ": " + sub }
        b.category = ((v["categories"] as? [String]) ?? []).first ?? ""
        return b
    }
}

enum LibraryQR {
    static let book = "iteam-lib:book:"
    static let shelf = "iteam-lib:shelf:"
    static let shelfKey = "Shelf / rack"

    static func bookID(_ text: String) -> String? { text.hasPrefix(book) ? String(text.dropFirst(book.count)) : nil }
    static func shelfName(_ text: String) -> String? { text.hasPrefix(shelf) ? String(text.dropFirst(shelf.count)) : nil }

    @MainActor static func bookLabels(_ books: [BizRecord]) -> URL? {
        QRLabels.pdf(books.sorted { $0.title < $1.title }.map { b in
            QRLabels.Label(code: book + b.id, title: b.title,
                           lines: [b.subtitle, [b.extra["Accession no."].map { "Acc. " + $0 } ?? "", b.extra[shelfKey] ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")])
        }, fileName: "Book labels")
    }

    @MainActor static func shelfLabels(_ books: [BizRecord]) -> URL? {
        let shelves = Dictionary(grouping: books.filter { !($0.extra[shelfKey] ?? "").trimmingCharacters(in: .whitespaces).isEmpty }) {
            ($0.extra[shelfKey] ?? "").trimmingCharacters(in: .whitespaces)
        }
        return QRLabels.pdf(shelves.keys.sorted().map { s in
            QRLabels.Label(code: shelf + s, title: s, lines: ["\(shelves[s]?.count ?? 0) books", "Library shelf"])
        }, fileName: "Shelf labels")
    }
}

/// In the book form: scan the barcode on the back cover, or look up a typed ISBN.
struct BookScanSection: View {
    @Binding var title: String
    @Binding var author: String
    @Binding var notes: String
    @Binding var extra: [String: String]
    /// Set when the form was opened from a scan of a book that isn't in the catalogue yet.
    var autoISBN = ""
    @State private var scanning = false
    @State private var busy = false
    @State private var message = ""

    var body: some View {
        Section {
            Button { scanning = true } label: { Label("Scan the book's barcode (ISBN)", systemImage: "barcode.viewfinder") }
            if BookLookup.isISBN(extra["ISBN"] ?? "") {
                Button { Task { await lookUp(extra["ISBN"] ?? "") } } label: {
                    HStack { Label("Fill in from this ISBN", systemImage: "text.book.closed"); if busy { Spacer(); ProgressView() } }
                }
                .disabled(busy)
            }
            if !message.isEmpty { Text(message).font(.footnote).foregroundStyle(.secondary) }
        } footer: {
            Text("The barcode gives the ISBN. Title, author and publisher are then looked up in free public book catalogues (Open Library, Google Books); only the ISBN is sent. Not every book is listed — type the rest if it isn't found.")
        }
        .sheet(isPresented: $scanning) {
            CodeScanSheet(title: "Scan ISBN", hint: "Point the camera at the barcode on the back cover.") { text in
                extra["ISBN"] = BookLookup.clean(text)
                Task { await lookUp(text) }
            }
        }
        .task {
            if !autoISBN.isEmpty { await lookUp(autoISBN) }
        }
    }

    @MainActor private func lookUp(_ isbn: String) async {
        guard BookLookup.isISBN(isbn) else { message = String(localized: "That is not a book ISBN (10 or 13 digits). It is saved in the ISBN box; type the title."); return }
        busy = true; message = String(localized: "Looking up the book…")
        let found = await BookLookup.find(isbn)
        busy = false
        guard let b = found else { message = String(localized: "Not found in the public catalogues, or no internet. Type the title and author."); return }
        if title.trimmingCharacters(in: .whitespaces).isEmpty { title = b.title }
        if author.trimmingCharacters(in: .whitespaces).isEmpty { author = b.author }
        let pub = [b.publisher, b.year].filter { !$0.isEmpty }.joined(separator: ", ")
        if notes.trimmingCharacters(in: .whitespaces).isEmpty, !pub.isEmpty { notes = pub }
        if (extra["Category / subject"] ?? "").isEmpty, !b.category.isEmpty { extra["Category / subject"] = b.category }
        message = String(localized: "Filled in. Check it before saving.")
        Haptics.success()
    }
}
