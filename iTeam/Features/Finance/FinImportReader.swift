import Foundation
import Compression

/// Reads an Excel (.xlsx) or CSV file into rows of text cells, on the phone (no third-party code).
/// 18 Dec 2026: Finance → Import from Excel / CSV / Tally.
enum FinImportReader {
    enum Failure: LocalizedError {
        case unreadable, oldExcel
        var errorDescription: String? {
            switch self {
            case .unreadable: return "Couldn't read that file. Use an Excel (.xlsx) or CSV file."
            case .oldExcel: return "This is an old Excel (.xls) file. Open it in Excel and Save As .xlsx or CSV, then import again."
            }
        }
    }

    /// Every sheet of the file (a CSV is one sheet).
    static func sheets(_ url: URL) throws -> [[[String]]] {
        let data = try Data(contentsOf: url)
        let bytes = [UInt8](data)
        if bytes.count > 4, bytes[0] == 0x50, bytes[1] == 0x4B {          // "PK" → zip → .xlsx
            return try xlsx(bytes)
        }
        if bytes.count > 8, bytes[0] == 0xD0, bytes[1] == 0xCF { throw Failure.oldExcel }
        guard let text = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .isoLatin1) else { throw Failure.unreadable }
        return [csv(text)]
    }

    // MARK: CSV

    /// Handles quotes, commas inside quotes, and comma / semicolon / tab separators.
    static func csv(_ text: String) -> [[String]] {
        let clean = text.hasPrefix("\u{FEFF}") ? String(text.dropFirst()) : text
        let first = clean.split(separator: "\n", maxSplits: 1).first.map(String.init) ?? ""
        let counts: [(Character, Int)] = [(",", first.filter { $0 == "," }.count), (";", first.filter { $0 == ";" }.count), ("\t", first.filter { $0 == "\t" }.count)]
        let sep = counts.max { $0.1 < $1.1 }.map { $0.1 > 0 ? $0.0 : "," } ?? ","
        var rows: [[String]] = [], row: [String] = [], cur = "", quoted = false
        var it = Array(clean)
        if it.last != "\n" { it.append("\n") }
        var i = 0
        while i < it.count {
            let ch = it[i]
            if quoted {
                if ch == "\"" {
                    if i + 1 < it.count, it[i + 1] == "\"" { cur.append("\""); i += 1 } else { quoted = false }
                } else { cur.append(ch) }
            } else if ch == "\"" { quoted = true }
            else if ch == sep { row.append(cur.trimmingCharacters(in: .whitespaces)); cur = "" }
            else if ch == "\n" || ch == "\r\n" {
                row.append(cur.trimmingCharacters(in: .whitespaces)); cur = ""
                if row.contains(where: { !$0.isEmpty }) { rows.append(row) }
                row = []
            } else if ch != "\r" { cur.append(ch) }
            i += 1
        }
        return rows
    }

    // MARK: XLSX (a zip of XML files)

    private static func xlsx(_ bytes: [UInt8]) throws -> [[[String]]] {
        let files = try unzip(bytes) { $0 == "xl/sharedStrings.xml" || ($0.hasPrefix("xl/worksheets/sheet") && $0.hasSuffix(".xml")) }
        let shared = files["xl/sharedStrings.xml"].map { SharedStringsParser.parse($0) } ?? []
        let names = files.keys.filter { $0.hasPrefix("xl/worksheets/sheet") }.sorted { num($0) < num($1) }
        let out = names.compactMap { files[$0].map { SheetParser.parse($0, shared: shared) } }
        if out.isEmpty { throw Failure.unreadable }
        return out
    }

    private static func num(_ name: String) -> Int {
        Int(name.filter(\.isNumber)) ?? 0
    }

    private static func u16(_ b: [UInt8], _ o: Int) -> Int { o + 1 < b.count ? Int(b[o]) | Int(b[o + 1]) << 8 : 0 }
    private static func u32(_ b: [UInt8], _ o: Int) -> Int { o + 3 < b.count ? Int(b[o]) | Int(b[o + 1]) << 8 | Int(b[o + 2]) << 16 | Int(b[o + 3]) << 24 : 0 }

    /// A small zip reader: central directory → stored or deflated entries (Apple's Compression does raw DEFLATE).
    static func unzip(_ b: [UInt8], want: (String) -> Bool) throws -> [String: Data] {
        var eocd = -1
        var i = b.count - 22
        while i >= max(0, b.count - 65_557) {
            if b[i] == 0x50, b[i + 1] == 0x4B, b[i + 2] == 0x05, b[i + 3] == 0x06 { eocd = i; break }
            i -= 1
        }
        guard eocd >= 0 else { throw Failure.unreadable }
        let count = u16(b, eocd + 10)
        var p = u32(b, eocd + 16)
        var out: [String: Data] = [:]
        for _ in 0..<count {
            guard p + 46 <= b.count, u32(b, p) == 0x02014b50 else { break }
            let method = u16(b, p + 10), comp = u32(b, p + 20), size = u32(b, p + 24)
            let nLen = u16(b, p + 28), eLen = u16(b, p + 30), cLen = u16(b, p + 32), local = u32(b, p + 42)
            let name = String(decoding: b[(p + 46)..<min(b.count, p + 46 + nLen)], as: UTF8.self)
            p += 46 + nLen + eLen + cLen
            guard want(name), local + 30 <= b.count, u32(b, local) == 0x04034b50 else { continue }
            let start = local + 30 + u16(b, local + 26) + u16(b, local + 28)
            guard start + comp <= b.count else { continue }
            let src = Array(b[start..<(start + comp)])
            if method == 0 { out[name] = Data(src); continue }
            guard method == 8, size > 0, size < 200_000_000 else { continue }
            var dst = [UInt8](repeating: 0, count: size)
            let n = src.withUnsafeBufferPointer { s in
                dst.withUnsafeMutableBufferPointer { d in
                    compression_decode_buffer(d.baseAddress!, size, s.baseAddress!, comp, nil, COMPRESSION_ZLIB)
                }
            }
            if n > 0 { out[name] = Data(dst.prefix(n)) }
        }
        return out
    }

    private final class SharedStringsParser: NSObject, XMLParserDelegate {
        var items: [String] = []
        var cur = "", inT = false, inSI = false, inRPh = false
        static func parse(_ d: Data) -> [String] {
            let p = SharedStringsParser(); let x = XMLParser(data: d); x.delegate = p; x.parse(); return p.items
        }
        func parser(_ parser: XMLParser, didStartElement e: String, namespaceURI: String?, qualifiedName q: String?, attributes a: [String: String] = [:]) {
            switch e {
            case "si": inSI = true; cur = ""
            case "t": inT = true
            case "rPh": inRPh = true
            default: break
            }
        }
        func parser(_ parser: XMLParser, foundCharacters s: String) { if inSI && inT && !inRPh { cur += s } }
        func parser(_ parser: XMLParser, didEndElement e: String, namespaceURI: String?, qualifiedName q: String?) {
            switch e {
            case "si": items.append(cur); inSI = false
            case "t": inT = false
            case "rPh": inRPh = false
            default: break
            }
        }
    }

    private final class SheetParser: NSObject, XMLParserDelegate {
        let shared: [String]
        var rows: [Int: [Int: String]] = [:]
        var row = 0, col = 0, type = "", text = "", inValue = false, autoCol = 0
        init(shared: [String]) { self.shared = shared }
        static func parse(_ d: Data, shared: [String]) -> [[String]] {
            let p = SheetParser(shared: shared); let x = XMLParser(data: d); x.delegate = p; x.parse()
            return p.rows.keys.sorted().map { r in
                let cells = p.rows[r] ?? [:]
                let width = (cells.keys.max() ?? -1) + 1
                return (0..<width).map { cells[$0] ?? "" }
            }.filter { $0.contains { !$0.isEmpty } }
        }
        static func column(_ ref: String) -> Int? {
            var n = 0, any = false
            for ch in ref.uppercased() {
                guard let a = ch.asciiValue, a >= 65, a <= 90 else { break }
                n = n * 26 + Int(a - 64); any = true
            }
            return any ? n - 1 : nil
        }
        func parser(_ parser: XMLParser, didStartElement e: String, namespaceURI: String?, qualifiedName q: String?, attributes a: [String: String] = [:]) {
            switch e {
            case "row":
                row = Int(a["r"] ?? "") ?? (row + 1); autoCol = 0
            case "c":
                col = a["r"].flatMap(SheetParser.column) ?? autoCol
                autoCol = col + 1
                type = a["t"] ?? ""; text = ""
            case "v", "t": inValue = true
            default: break
            }
        }
        func parser(_ parser: XMLParser, foundCharacters s: String) { if inValue { text += s } }
        func parser(_ parser: XMLParser, didEndElement e: String, namespaceURI: String?, qualifiedName q: String?) {
            switch e {
            case "v", "t": inValue = false
            case "c":
                var v = text
                if type == "s", let k = Int(text.trimmingCharacters(in: .whitespaces)), k >= 0, k < shared.count { v = shared[k] }
                if type == "b" { v = text == "1" ? "TRUE" : "FALSE" }
                rows[row, default: [:]][col] = v.trimmingCharacters(in: .whitespacesAndNewlines)
            default: break
            }
        }
    }
}
