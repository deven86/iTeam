package com.jondhale.iteam

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Finance → Import from Excel / CSV / Tally (18 Dec 2026). Same rules as iOS FinImport.swift / FinImportReader.swift:
 * reads the Tally Day Book export, the iTeam import sheet and bank CSVs; every possible double entry must be answered.
 */
object FinImport {
    data class Row(val line: Int, val date: Long, val amount: Double, val isIn: Boolean, val title: String, val party: String,
                   val category: String, val mode: String, val account: String, val reference: String, val note: String)

    class Parsed(val rows: List<Row> = emptyList(), val format: String = "", val skipped: List<String> = emptyList())

    class Unreadable(msg: String) : Exception(msg)

    // MARK: Reading files

    /** Every sheet of the file (a CSV is one sheet). */
    fun sheets(bytes: ByteArray): List<List<List<String>>> {
        if (bytes.size > 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) return xlsx(bytes)
        if (bytes.size > 8 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte())
            throw Unreadable("This is an old Excel (.xls) file. Open it in Excel and Save As .xlsx or CSV, then import again.")
        return listOf(csv(String(bytes, Charsets.UTF_8)))
    }

    /** Quotes, commas inside quotes, and comma / semicolon / tab separators. */
    fun csv(text: String): List<List<String>> {
        val clean = text.removePrefix("\uFEFF")
        val first = clean.substringBefore('\n')
        val sep = listOf(',', ';', '\t').maxByOrNull { c -> first.count { it == c } }?.takeIf { c -> first.count { it == c } > 0 } ?: ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cur = StringBuilder()
        var quoted = false
        var i = 0
        val s = if (clean.endsWith("\n")) clean else clean + "\n"
        while (i < s.length) {
            val ch = s[i]
            if (quoted) {
                if (ch == '"') { if (i + 1 < s.length && s[i + 1] == '"') { cur.append('"'); i++ } else quoted = false } else cur.append(ch)
            } else when (ch) {
                '"' -> quoted = true
                sep -> { row.add(cur.toString().trim()); cur.clear() }
                '\n' -> { row.add(cur.toString().trim()); cur.clear(); if (row.any { it.isNotEmpty() }) rows.add(row); row = mutableListOf() }
                '\r' -> {}
                else -> cur.append(ch)
            }
            i++
        }
        return rows
    }

    private fun xlsx(bytes: ByteArray): List<List<List<String>>> {
        val files = mutableMapOf<String, ByteArray>()
        java.util.zip.ZipInputStream(bytes.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val n = e.name
                if (n == "xl/sharedStrings.xml" || (n.startsWith("xl/worksheets/sheet") && n.endsWith(".xml"))) files[n] = z.readBytes()
            }
        }
        val shared = files["xl/sharedStrings.xml"]?.let { sharedStrings(it) } ?: emptyList()
        val out = files.keys.filter { it.startsWith("xl/worksheets/") }.sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }.map { sheet(files[it]!!, shared) }
        if (out.isEmpty()) throw Unreadable("Couldn't read that file. Use an Excel (.xlsx) or CSV file.")
        return out
    }

    private fun parser(b: ByteArray): XmlPullParser = android.util.Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(b.inputStream(), "UTF-8")
    }

    private fun sharedStrings(b: ByteArray): List<String> {
        val p = parser(b); val out = mutableListOf<String>(); val cur = StringBuilder()
        var inSI = false; var inT = false; var inRPh = false
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) { "si" -> { inSI = true; cur.clear() }; "t" -> inT = true; "rPh" -> inRPh = true }
                XmlPullParser.TEXT -> if (inSI && inT && !inRPh) cur.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) { "si" -> { out.add(cur.toString()); inSI = false }; "t" -> inT = false; "rPh" -> inRPh = false }
            }
            ev = p.next()
        }
        return out
    }

    private fun column(ref: String): Int? {
        var n = 0; var any = false
        for (ch in ref.uppercase()) { if (ch !in 'A'..'Z') break; n = n * 26 + (ch - 'A' + 1); any = true }
        return if (any) n - 1 else null
    }

    private fun sheet(b: ByteArray, shared: List<String>): List<List<String>> {
        val p = parser(b)
        val rows = sortedMapOf<Int, MutableMap<Int, String>>()
        var row = 0; var col = 0; var autoCol = 0; var type = ""; val text = StringBuilder(); var inV = false
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> { row = p.getAttributeValue(null, "r")?.toIntOrNull() ?: (row + 1); autoCol = 0 }
                    "c" -> { col = p.getAttributeValue(null, "r")?.let { column(it) } ?: autoCol; autoCol = col + 1; type = p.getAttributeValue(null, "t") ?: ""; text.clear() }
                    "v", "t" -> inV = true
                }
                XmlPullParser.TEXT -> if (inV) text.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v", "t" -> inV = false
                    "c" -> {
                        var v = text.toString()
                        if (type == "s") v.trim().toIntOrNull()?.let { k -> if (k in shared.indices) v = shared[k] }
                        if (type == "b") v = if (v == "1") "TRUE" else "FALSE"
                        rows.getOrPut(row) { mutableMapOf() }[col] = v.trim()
                    }
                }
            }
            ev = p.next()
        }
        return rows.values.map { cells -> val w = (cells.keys.maxOrNull() ?: -1) + 1; (0 until w).map { cells[it] ?: "" } }.filter { r -> r.any { it.isNotEmpty() } }
    }

    // MARK: Cells

    fun words(s: String): List<String> = s.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() }

    /** "1,23,456.00", "₹ 500", "500 Dr", "(500)", "-500" → number. */
    fun number(raw: String): Double? {
        var s = raw.trim()
        if (s.isEmpty()) return null
        var neg = false
        if (s.startsWith("(") && s.endsWith(")")) { neg = true; s = s.substring(1, s.length - 1) }
        listOf("₹", "Rs.", "Rs", "INR", ",", " ", Currency.money(0.0).filter { !it.isDigit() && it != '.' && it != ',' }.trim()).filter { it.isNotEmpty() }
            .forEach { s = s.replace(it, "") }
        val low = s.lowercase()
        if (low.endsWith("dr") || low.endsWith("cr")) s = s.dropLast(2)
        val v = s.toDoubleOrNull() ?: return null
        return if (neg) -v else v
    }

    private fun drCr(raw: String): Boolean? = raw.trim().lowercase().let { if (it.endsWith("cr")) true else if (it.endsWith("dr")) false else null }

    private val patterns = listOf("dd-MM-yyyy", "dd/MM/yyyy", "d-MMM-yyyy", "d-MMM-yy", "dd MMM yyyy", "d MMM yyyy", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd",
        "dd-MM-yy", "dd/MM/yy", "dd.MM.yyyy", "d/M/yyyy", "d-M-yyyy")

    /** Text dates, or Excel day numbers (45059 = 13 May 2023). Midday, so time zones never shift the day. */
    fun date(raw: String): Long? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        s.toDoubleOrNull()?.let { n ->
            if (n > 20_000 && n < 80_000) return Calendar.getInstance().apply { clear(); set(1899, Calendar.DECEMBER, 30, 12, 0); add(Calendar.DAY_OF_MONTH, n.toInt()) }.timeInMillis
            return null
        }
        for (loc in listOf(Locale("en", "IN"), Locale.US)) for (f in patterns) {
            val df = SimpleDateFormat(f, loc).apply { isLenient = false }
            val pos = ParsePosition(0)
            val d = df.parse(s, pos) ?: continue
            if (pos.index < s.length && f.length <= 10 && s.substring(pos.index).trim().firstOrNull()?.isDigit() == true) continue
            val c = Calendar.getInstance().apply { time = d }
            if (c.get(Calendar.YEAR) !in 1990..2100) continue
            c.set(Calendar.HOUR_OF_DAY, 12); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }
        return null
    }

    // MARK: Parsing

    fun parseSheets(sheets: List<List<List<String>>>): Parsed = sheets.map { parse(it) }.maxByOrNull { it.rows.size } ?: Parsed()

    fun parse(t: List<List<String>>): Parsed {
        val h = t.take(30).indexOfFirst { r -> r.any { words(it) == listOf("vch", "type") } && r.any { "debit" in words(it) } }
        return if (h >= 0) tally(t, h) else plain(t)
    }

    private fun cell(r: List<String>, i: Int?) = if (i != null && i >= 0 && i < r.size) r[i] else ""

    private val heads = setOf("charge", "charges", "fee", "fees", "salary", "salaries", "wages", "duty", "tax", "gst", "tds", "tdr", "rent", "expense", "expenses",
        "brokerage", "brokrage", "commission", "interest", "electricity", "bill", "bills", "insurance", "repairs", "purchase", "purchases", "sales")
    private fun isHead(l: String) = words(l).any { it in heads }

    private class Voucher(val date: Long, val type: String, val no: String, val line: Int) {
        val lines = mutableListOf<Triple<String, Double, Double>>(); var note = ""
    }

    private fun tally(t: List<List<String>>, h: Int): Parsed {
        val hw = t[h].map { words(it) }
        fun find(test: (List<String>) -> Boolean) = hw.indexOfFirst(test).takeIf { it >= 0 }
        val dc = find { it == listOf("date") } ?: 0
        val pc = find { it.firstOrNull() == "particulars" } ?: 1
        val tc = find { it == listOf("vch", "type") }
        val nc = find { it.take(2) == listOf("vch", "no") }
        val drc = find { "debit" in it }
        val crc = find { "credit" in it }
        val vs = mutableListOf<Voucher>()
        t.forEachIndexed { i, r ->
            if (i <= h) return@forEachIndexed
            val vt = cell(r, tc).trim(); val name = cell(r, pc).trim()
            val dr = kotlin.math.abs(number(cell(r, drc)) ?: 0.0); val cr = kotlin.math.abs(number(cell(r, crc)) ?: 0.0)
            val d = if (vt.isNotEmpty()) date(cell(r, dc)) else null
            if (d != null) vs.add(Voucher(d, vt, cell(r, nc), i + 1).also { it.lines.add(Triple(name, dr, cr)) })
            else if (vs.isNotEmpty()) {
                if (dr != 0.0 || cr != 0.0) vs.last().lines.add(Triple(name, dr, cr))
                else if (name.isNotEmpty()) vs.last().note += (if (vs.last().note.isEmpty()) "" else " ") + name
            }
        }
        val rows = mutableListOf<Row>(); val skipped = mutableListOf<String>()
        val df = SimpleDateFormat("dd-MM-yyyy", Locale.US)
        for (v in vs) {
            val k = v.type.lowercase()
            val isIn = when { k.startsWith("receipt") -> true; k.startsWith("payment") -> false; else -> { skipped.add("${v.type} ${v.no} · ${df.format(java.util.Date(v.date))}"); continue } }
            val parties = v.lines.filter { if (isIn) it.third > 0 else it.second > 0 }
            val account = v.lines.firstOrNull { if (isIn) it.second > 0 else it.third > 0 }?.first ?: ""
            val mode = if (account.isEmpty() || "cash" in words(account)) "Cash" else "Bank"
            val c = Calendar.getInstance().apply { timeInMillis = v.date }
            val y = c.get(Calendar.YEAR); val m = c.get(Calendar.MONTH) + 1
            val fy = if (m >= 4) "$y-${(y + 1).toString().takeLast(2)}" else "${y - 1}-${y.toString().takeLast(2)}"
            for (p in parties) {
                val head = isHead(p.first)
                rows.add(Row(v.line, v.date, if (isIn) p.third else p.second, isIn, p.first, if (head) "" else p.first,
                    if (head) p.first else if (isIn) "Other income" else "Other", mode, account, "Tally ${v.type} ${v.no} · FY $fy", v.note))
            }
        }
        return Parsed(rows, "Tally Day Book", skipped)
    }

    private fun plain(t: List<List<String>>): Parsed {
        val h = t.take(30).indexOfFirst { r -> r.any { val w = words(it); w.firstOrNull() == "date" || w.lastOrNull() == "date" } }
        if (h < 0) return Parsed()
        val hw = t[h].map { words(it) }
        fun find(keys: List<List<String>>, not: List<String> = emptyList()) =
            hw.indexOfFirst { w -> w.none { it in not } && keys.any { k -> k.all { it in w } } }.takeIf { it >= 0 }
        val dc = hw.indexOfFirst { it.firstOrNull() == "date" }.takeIf { it >= 0 } ?: hw.indexOfFirst { it.lastOrNull() == "date" }.takeIf { it >= 0 }
        val typeC = find(listOf(listOf("type"), listOf("dr", "cr"), listOf("direction"), listOf("in", "out")), listOf("vch", "voucher", "payment", "account"))
        val drc = find(listOf(listOf("debit"), listOf("withdrawal"), listOf("withdrawals"), listOf("dr"), listOf("paid", "out")), listOf("cr", "type"))
        val crc = find(listOf(listOf("credit"), listOf("deposit"), listOf("deposits"), listOf("cr"), listOf("received")), listOf("dr", "type", "card"))
        val ac = find(listOf(listOf("amount"), listOf("amt")), listOf("signed", "debit", "credit", "balance"))
        val partyC = find(listOf(listOf("party"), listOf("name"), listOf("payee"), listOf("paid", "to"), listOf("received", "from")))
        val catC = find(listOf(listOf("category"), listOf("head"), listOf("ledger")))
        val modeC = find(listOf(listOf("mode")))
        val accC = find(listOf(listOf("account"), listOf("bank")), listOf("no", "number"))
        val refC = find(listOf(listOf("reference"), listOf("ref"), listOf("voucher"), listOf("vch", "no"), listOf("cheque", "no"), listOf("chq", "no")))
        val noteC = find(listOf(listOf("narration"), listOf("description"), listOf("particulars"), listOf("remarks"), listOf("details"), listOf("note"), listOf("notes")))
        if (dc == null || (drc == null && crc == null && ac == null)) return Parsed()
        val template = partyC != null && typeC != null
        val rows = mutableListOf<Row>()
        t.forEachIndexed { i, r ->
            if (i <= h) return@forEachIndexed
            val d = date(cell(r, dc)) ?: return@forEachIndexed
            val note = cell(r, noteC)
            val low = note.lowercase()
            if ("opening balance" in low || "closing balance" in low || low.startsWith("total")) return@forEachIndexed
            var amount: Double? = null; var isIn: Boolean? = null
            val ty = words(cell(r, typeC)).firstOrNull() ?: ""
            if (ty in listOf("in", "credit", "cr", "receipt", "income", "deposit", "received")) isIn = true
            if (ty in listOf("out", "debit", "dr", "payment", "expense", "withdrawal", "paid")) isIn = false
            number(cell(r, drc))?.takeIf { it != 0.0 }?.let { amount = kotlin.math.abs(it); isIn = isIn ?: false }
            number(cell(r, crc))?.takeIf { it != 0.0 }?.let { amount = kotlin.math.abs(it); isIn = isIn ?: true }
            if (amount == null) number(cell(r, ac))?.takeIf { it != 0.0 }?.let { v -> amount = kotlin.math.abs(v); if (isIn == null) isIn = drCr(cell(r, ac)) ?: (v > 0) }
            val a = amount ?: return@forEachIndexed
            val inFlow = isIn ?: return@forEachIndexed
            val party = cell(r, partyC)
            val cat = cell(r, catC).ifEmpty { if (inFlow) "Other income" else "Other" }
            val modeRaw = cell(r, modeC)
            val mode = Fin.modes.firstOrNull { it.equals(modeRaw, true) } ?: modeRaw.ifEmpty { if (template) "Cash" else "Bank" }
            val title = party.ifEmpty { note.take(60).ifEmpty { cat } }
            rows.add(Row(i + 1, d, a, inFlow, title, party, cat, mode, cell(r, accC), cell(r, refC), note))
        }
        return Parsed(rows, if (template) "iTeam import sheet" else "Bank / CSV statement")
    }

    // MARK: Double entries

    /** kind: new, already (same reference in Finance), maybeBook (same amount/in-out/party within 3 days), maybeFile (twice in the file). */
    data class Check(val kind: String, val text: String = "") {
        val needsAnswer get() = kind == "maybeBook" || kind == "maybeFile"
    }

    fun check(rows: List<Row>, existing: List<Rec>): List<Check> {
        val used = mutableSetOf<String>()
        val seen = mutableMapOf<String, Int>()
        val df = SimpleDateFormat("dd-MM-yyyy", Locale.US)
        fun day(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        fun same(e: Rec, r: Row) = kotlin.math.abs(e.amount - r.amount) < 0.01 && e.isIn == r.isIn
        return rows.map { r ->
            val party = r.party.lowercase(); val title = r.title.lowercase(); val ref = r.reference.lowercase()
            // Already imported: the same voucher / reference (and amount, party), or the same day + amount + title + reference.
            var hit: Rec? = null
            if (ref.isNotEmpty()) hit = existing.firstOrNull { e -> e.id !in used && e.d.optString("reference").lowercase() == ref && same(e, r) && (party.isEmpty() || e.d.optString("party").lowercase() == party) }
            if (hit == null && title.isNotEmpty()) hit = existing.firstOrNull { e -> e.id !in used && same(e, r) && day(e.finDate) == day(r.date) &&
                e.d.optString("title").lowercase() == title && e.d.optString("reference").lowercase() == ref }
            hit?.let { e -> used += e.id; return@map Check("already", if (r.reference.isEmpty()) "Already in Finance" else "${r.reference} is already in Finance") }
            existing.firstOrNull { e ->
                e.id !in used && same(e, r) && kotlin.math.abs(e.finDate - r.date) <= 3 * 86_400_000L &&
                    (party.isEmpty() || e.d.optString("party").isEmpty() || e.d.optString("party").lowercase() == party)
            }?.let { e ->
                used += e.id
                val t = e.d.optString("title")
                return@map Check("maybeBook", "Finance already has ${money(e.amount)} ${if (e.isIn) "in" else "out"} on ${df.format(java.util.Date(e.finDate))}" + if (t.isEmpty()) "" else " — $t")
            }
            val key = "${day(r.date)}|${r.amount}|${r.isIn}|${party.ifEmpty { r.note.lowercase() }}"
            seen[key]?.let { return@map Check("maybeFile", "Same date, amount and party as row $it of this file") }
            seen[key] = r.line
            Check("new")
        }
    }

    const val SAMPLE = "Date,Type,Amount,Party,Category,Mode,Account,Reference,Narration\n" +
        "18-12-2026,Out,1500,Mithilesh Singh,Salary Paid,Cash,Cash,Payment 11,being salary paid for December\n" +
        "18-12-2026,In,25000,Devendra Jondhale,Partner capital,Bank,Bank of Baroda,Receipt 8,being amt received\n"
}

/** Sends many Finance entries in one message (an import). */
fun Sync.finSendMany(items: List<JSONObject>, book: String) {
    if (items.isEmpty()) return
    val body = ev("finance", JSONObject().put("items", JSONArray(items)))
    val g = if (book != "personal") attCompany(book)?.optString("adminConvID")?.let { store.conv(it) } else null
    if (g != null && !g.left) send(g.id, body, loud = false, hintText = null, files = emptyMap())
    else synchronized(store) { applyFinance(JSONObject().put("items", JSONArray(items)), me, "") {}; store.save() }
}

/** Finance → Import from Excel / Tally: pick a file, preview, answer every possible double entry, import. */
@Composable
fun FinImportPage(app: AppState, book: String, bookName: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var parsed by remember { mutableStateOf(FinImport.Parsed()) }
    var checks by remember { mutableStateOf(listOf<FinImport.Check>()) }
    val answers = remember { mutableStateListOf<Int>() }   // 0 = decide, 1 = import, 2 = skip
    var fileName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var imported by remember { mutableStateOf<Int?>(null) }
    var allNew by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            fileName = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "file"
            val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            val p = FinImport.parseSheets(FinImport.sheets(bytes))
            if (p.rows.isEmpty()) {
                error = if (p.skipped.isEmpty()) tr("No entries found. The sheet needs a Date column and an amount (Amount, or Debit / Credit).")
                    else tr("Only Journal / Contra vouchers were found; there is no money in or out to import.")
                return@runCatching
            }
            val existing = app.store.finList().filter { it.s("book") == book && !it.deleted && it.s("kind") != "goal" }
            val c = FinImport.check(p.rows, existing)
            answers.clear(); answers.addAll(c.map { when (it.kind) { "new" -> 1; "already" -> 2; else -> 0 } })
            checks = c; parsed = p; error = null
        }.onFailure { error = it.message ?: tr("Couldn't read that file. Use an Excel (.xlsx) or CSV file.") }
    }
    val rows = parsed.rows
    fun idx(k: (FinImport.Check) -> Boolean) = checks.indices.filter { k(checks[it]) }
    val doubles = idx { it.needsAnswer }
    val already = idx { it.kind == "already" }
    val fresh = idx { it.kind == "new" }
    val undecided = answers.count { it == 0 }
    val toImport = answers.indices.filter { answers[it] == 1 }

    fun save() {
        val now = SwiftDate.now()
        val items = toImport.map { i ->
            val r = rows[i]
            val data = Fin.data(title = r.title, party = r.party, note = r.note, mode = r.mode).put("reference", r.reference)
            if (r.mode == "Cheque") data.put("chequeBank", r.account)
            JSONObject().put("id", "fin_" + newID()).put("kind", "entry").put("book", book).put("date", SwiftDate.from(r.date))
                .put("amount", r.amount).put("direction", if (r.isIn) "in" else "out").put("status", "paid").put("category", r.category).put("deleted", false)
                .put("at", now).put("data", E2E.b64(data.toString().toByteArray()))
        }
        app.run(scope) {
            val batches = maxOf(1, (items.size + 59) / 60); val size = maxOf(1, (items.size + batches - 1) / batches)
            items.chunked(size).forEach { app.sync.finSendMany(it, book) }
        }
        imported = items.size
    }

    @Composable
    fun RowLine(r: FinImport.Row) {
        val df = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(r.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(df.format(java.util.Date(r.date)), r.mode, r.reference).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (r.note.isNotEmpty()) Text(r.note, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text((if (r.isIn) "+" else "−") + money(r.amount), fontWeight = FontWeight.Bold, color = if (r.isIn) Color(0xFF1E8E3E) else MaterialTheme.colorScheme.onSurface)
        }
    }

    FullPage(onClose, look = null) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column {
                PremiumTopBar(tr("Import to Finance") + " · " + bookName, onClose)
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val done = imported
                    if (done != null) {
                        item {
                            Card(shape = RoundedCornerShape(18.dp)) { Column(Modifier.padding(16.dp)) {
                                Text("✅ " + tr("Imported") + " $done " + tr("entries into") + " $bookName", fontWeight = FontWeight.Bold)
                                Text(tr("Open any entry in Finance to change its category or add a bill photo."), style = MaterialTheme.typography.bodySmall)
                                Button(onClose, Modifier.padding(top = 8.dp)) { Text(tr("Done")) }
                            } }
                        }
                    } else if (rows.isEmpty()) {
                        item {
                            Card(shape = RoundedCornerShape(18.dp)) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(tr("Into") + ": " + bookName, fontWeight = FontWeight.SemiBold)
                                Text(tr("Reads the Tally Day Book export (Display → Day Book → Export → Excel), the iTeam import sheet (Date, Type, Amount, Party, Category, Mode, Account, Reference, Narration) and bank statement CSVs. You see everything before anything is saved, and every possible double entry is asked about."),
                                    style = MaterialTheme.typography.bodySmall)
                                Button({ pick.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/*", "text/csv", "application/vnd.ms-excel", "application/octet-stream", "*/*")) }) {
                                    Text(tr("Choose Excel or CSV file"))
                                }
                                OutlinedButton({
                                    val dir = java.io.File(ctx.cacheDir, "open").apply { mkdirs() }
                                    InAppShare.offer(java.io.File(dir, "iTeam Finance import sheet.csv").apply { writeText(FinImport.SAMPLE) }, "text/csv", tr("Sample sheet"))
                                }) { Text(tr("Get the sample sheet")) }
                                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            } }
                        }
                    } else {
                        item {
                            val ins = toImport.filter { rows[it].isIn }.sumOf { rows[it].amount }
                            val outs = toImport.filter { !rows[it].isIn }.sumOf { rows[it].amount }
                            StatRow(Triple("New", "${fresh.size}", null), Triple("Possible doubles", "${doubles.size}", null), Triple("Already in", "${already.size}", null))
                            Card(shape = RoundedCornerShape(18.dp)) { Column(Modifier.padding(14.dp)) {
                                Text(tr("File") + ": $fileName", style = MaterialTheme.typography.bodySmall)
                                Text(tr("Read as") + ": " + parsed.format, style = MaterialTheme.typography.bodySmall)
                                Text(tr("Money in") + ": " + money(ins) + " · " + tr("Money out") + ": " + money(outs), fontWeight = FontWeight.SemiBold)
                                if (undecided > 0) Text(tr("Answer the possible double entries below before importing") + " ($undecided)", color = Color(0xFFE67E00))
                                Button({ save() }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = undecided == 0 && toImport.isNotEmpty()) {
                                    Text(if (undecided > 0) tr("Decide") + " $undecided" else tr("Import") + " ${toImport.size}")
                                }
                            } }
                        }
                        if (doubles.isNotEmpty()) {
                            item {
                                SectionHeader(tr("Possible double entries") + " (${doubles.size})")
                                Text(tr("Same amount, same in/out and same party within 3 days, or the same entry twice in the file. Choose Skip if it's a double entry, Import if it's a separate payment."),
                                    style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton({ doubles.forEach { answers[it] = 2 } }) { Text(tr("Skip all")) }
                                    OutlinedButton({ doubles.forEach { answers[it] = 1 } }) { Text(tr("Import all")) }
                                }
                            }
                            items(doubles, key = { "d$it" }) { i ->
                                Card(shape = RoundedCornerShape(16.dp)) { Column(Modifier.padding(12.dp)) {
                                    RowLine(rows[i])
                                    Text(checks[i].text, color = Color(0xFFE67E00), style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(answers[i] == 1, { answers[i] = 1 }, label = { Text(tr("Import")) })
                                        FilterChip(answers[i] == 2, { answers[i] = 2 }, label = { Text(tr("Skip")) })
                                        if (answers[i] == 0) Text(tr("Decide"), Modifier.align(Alignment.CenterVertically), color = Color(0xFFE67E00))
                                    }
                                } }
                            }
                        }
                        if (already.isNotEmpty()) {
                            item { SectionHeader(tr("Already in Finance — skipped") + " (${already.size})") }
                            items(already, key = { "a$it" }) { i ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) { RowLine(rows[i]) }
                                    Switch(answers[i] == 1, { answers[i] = if (it) 1 else 2 })
                                }
                            }
                        }
                        item { SectionHeader(tr("New entries") + " (${fresh.size})") }
                        items(if (allNew) fresh else fresh.take(50), key = { "n$it" }) { i -> RowLine(rows[i]) }
                        if (!allNew && fresh.size > 50) item { TextButton({ allNew = true }) { Text(tr("Show all") + " ${fresh.size}") } }
                        if (parsed.skipped.isNotEmpty()) item {
                            SectionHeader(tr("Not imported") + " (${parsed.skipped.size})")
                            Text(parsed.skipped.take(20).joinToString("\n"), style = MaterialTheme.typography.bodySmall)
                            Text(tr("Journal, Contra, Sales, Purchase and other vouchers are not money in or out of Cash/Bank, so importing them would count money twice."),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
