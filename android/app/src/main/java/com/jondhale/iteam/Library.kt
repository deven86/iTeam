package com.jondhale.iteam

import android.content.Context
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Library: the ISBN barcode on a book fills the book form (same as the iPhone). */
object BookLookup {
    class Book(val title: String, val author: String, val publisher: String, val year: String, val category: String)

    /** Digits only (and a final X for old 10-digit numbers). */
    fun clean(s: String) = s.uppercase().filter { it.isDigit() || it == 'X' }

    fun isISBN(s: String): Boolean {
        val c = clean(s)
        return (c.length == 13 && (c.startsWith("978") || c.startsWith("979"))) || c.length == 10
    }

    private fun get(link: String): String? = runCatching {
        val c = java.net.URL(link).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 12_000
        if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
    }.getOrNull()

    /** Asks two free public book catalogues for the book. Only the ISBN leaves the phone. */
    suspend fun find(isbn: String): Book? = withContext(Dispatchers.IO) {
        val n = clean(isbn)
        if (n.isEmpty()) return@withContext null
        openLibrary(n) ?: googleBooks(n)
    }

    private fun openLibrary(n: String): Book? = runCatching {
        val d = JSONObject(get("https://openlibrary.org/api/books?bibkeys=ISBN:$n&format=json&jscmd=data") ?: return null).optJSONObject("ISBN:$n") ?: return null
        var title = d.optString("title"); if (title.isEmpty()) return null
        fun names(key: String): String {
            val a = d.optJSONArray(key) ?: return ""
            return (0 until minOf(a.length(), 3)).mapNotNull { a.optJSONObject(it)?.optString("name")?.takeIf { s -> s.isNotEmpty() } }.joinToString(", ")
        }
        d.optString("subtitle").takeIf { it.isNotEmpty() }?.let { title += ": $it" }
        Book(title, names("authors"), names("publishers"), d.optString("publish_date"), d.optJSONArray("subjects")?.optJSONObject(0)?.optString("name") ?: "")
    }.getOrNull()

    private fun googleBooks(n: String): Book? = runCatching {
        val v = JSONObject(get("https://www.googleapis.com/books/v1/volumes?q=isbn:$n") ?: return null).optJSONArray("items")?.optJSONObject(0)?.optJSONObject("volumeInfo") ?: return null
        var title = v.optString("title"); if (title.isEmpty()) return null
        v.optString("subtitle").takeIf { it.isNotEmpty() }?.let { title += ": $it" }
        val authors = v.optJSONArray("authors")?.let { a -> (0 until minOf(a.length(), 3)).map { a.optString(it) }.joinToString(", ") } ?: ""
        Book(title, authors, v.optString("publisher"), v.optString("publishedDate"), v.optJSONArray("categories")?.optString(0) ?: "")
    }.getOrNull()
}

object LibraryQR {
    const val BOOK = "iteam-lib:book:"
    const val SHELF = "iteam-lib:shelf:"
    const val SHELF_KEY = "Shelf / rack"
    fun bookID(text: String) = if (text.startsWith(BOOK)) text.removePrefix(BOOK) else null
    fun shelfName(text: String) = if (text.startsWith(SHELF)) text.removePrefix(SHELF) else null

    fun bookLabels(books: List<Rec>) = books.sortedBy { it.title.lowercase() }.map { b ->
        QRLabels.Label(BOOK + b.id, b.title, listOf(b.s("subtitle"),
            listOf(b.extra("Accession no.").let { if (it.isEmpty()) "" else "Acc. $it" }, b.extra(SHELF_KEY)).filter { it.isNotEmpty() }.joinToString(" · ")))
    }

    fun shelfLabels(books: List<Rec>) = books.filter { it.extra(SHELF_KEY).isNotBlank() }.groupBy { it.extra(SHELF_KEY).trim() }.toSortedMap()
        .map { (s, list) -> QRLabels.Label(SHELF + s, s, listOf("${list.size} " + tr("books"), tr("Library shelf"))) }
}

/** A4 sheets of QR labels: 3 × 7 per page, each with the code, a bold name and two small lines (same sheet as the iPhone). */
object QRLabels {
    class Label(val code: String, val title: String, val lines: List<String>)

    fun share(ctx: Context, labels: List<Label>, fileName: String, footer: String = tr("Scan in iTeam")) {
        if (labels.isEmpty()) return
        val doc = PdfDocument()
        val pw = 595; val ph = 842; val cols = 3; val rows = 7; val margin = 18f
        val w = (pw - margin * 2) / cols; val h = (ph - margin * 2) / rows
        val dash = Paint().apply { style = Paint.Style.STROKE; color = 0xFFBBBBBB.toInt(); strokeWidth = 0.8f; pathEffect = android.graphics.DashPathEffect(floatArrayOf(3f, 3f), 0f); isAntiAlias = true }
        val bold = android.text.TextPaint().apply { textSize = 10f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true; color = android.graphics.Color.BLACK }
        val small = android.text.TextPaint().apply { textSize = 7.5f; isAntiAlias = true; color = 0xFF444444.toInt() }
        var page: PdfDocument.Page? = null
        labels.forEachIndexed { i, l ->
            if (i % (cols * rows) == 0) { page?.let { doc.finishPage(it) }; page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i / (cols * rows) + 1).create()) }
            val c = page!!.canvas
            val slot = i % (cols * rows)
            val x = margin + (slot % cols) * w + 4; val y = margin + (slot / cols) * h + 4
            val cw = w - 8; val ch = h - 8
            c.drawRoundRect(RectF(x, y, x + cw, y + ch), 8f, 8f, dash)
            val side = ch - 16
            runCatching { com.journeyapps.barcodescanner.BarcodeEncoder().encodeBitmap(l.code, com.google.zxing.BarcodeFormat.QR_CODE, 300, 300) }.getOrNull()
                ?.let { c.drawBitmap(it, null, RectF(x + 8, y + 8, x + 8 + side, y + 8 + side), null) }
            val tw = (cw - side - 20).toInt().coerceAtLeast(40)
            fun block(text: String, p: android.text.TextPaint, lines: Int) =
                android.text.StaticLayout.Builder.obtain(text, 0, text.length, p, tw).setMaxLines(lines).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
            val t = block(l.title, bold, 3)
            val s = block((l.lines.filter { it.isNotEmpty() } + footer).joinToString("\n"), small, 5)
            c.save(); c.translate(x + side + 14, y + 10); t.draw(c); c.translate(0f, t.height + 2f); s.draw(c); c.restore()
        }
        page?.let { doc.finishPage(it) }
        val dir = File(ctx.cacheDir, "open").apply { mkdirs() }
        val f = File(dir, "$fileName.pdf".replace("/", "-"))
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        InAppShare.offer(f, "application/pdf", fileName)
    }
}

/** Scan options for printed barcodes and QR codes. */
fun codeScan(prompt: String): ScanOptions = ScanOptions().setDesiredBarcodeFormats(ScanOptions.ALL_CODE_TYPES).setPrompt(tr(prompt)).setBeepEnabled(false)

/** Library home: scan a book or a label, and print QR labels. */
@Composable
fun LibraryScanCard(app: AppState, books: List<Rec>, shelf: String, setShelf: (String) -> Unit, open: (Page) -> Unit, onNew: (String) -> Unit) {
    val ctx = LocalContext.current
    var note by remember { mutableStateOf("") }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        val text = r.contents?.trim() ?: return@rememberLauncherForActivityResult
        note = ""
        val id = LibraryQR.bookID(text); val sh = LibraryQR.shelfName(text); val n = BookLookup.clean(text)
        when {
            id != null -> books.firstOrNull { it.id == id }?.let { open(Page.BizParent("library", it.id)) } ?: run { note = tr("That book label is not in this library.") }
            sh != null -> setShelf(sh)
            else -> {
                val b = books.firstOrNull { n.isNotEmpty() && BookLookup.clean(it.extra("ISBN")) == n }
                if (b != null) open(Page.BizParent("library", b.id)) else if (BookLookup.isISBN(text)) onNew(n) else note = tr("That is not a book barcode or an iTeam library label.")
            }
        }
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(14.dp)) {
            FilledTonalButton({ scan.launch(codeScan("The barcode on the back cover, or an iTeam QR label")) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) { Text("📷 " + tr("Scan a book or shelf")) }
            Text(tr("Scan the barcode on a book: it opens the book, or starts a new one with its details filled in. A book's QR label opens it for issue or return; a shelf label lists the books on that shelf."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            if (note.isNotEmpty()) Text(note, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            if (shelf.isNotEmpty()) FilterChip(true, { setShelf("") }, { Text(tr("Shelf") + ": $shelf  ✕") }, Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 4.dp)) {
                TextButton({ QRLabels.share(ctx, LibraryQR.bookLabels(books), tr("Book labels")) }, enabled = books.isNotEmpty()) { Text(tr("QR labels for books (PDF)")) }
                TextButton({
                    val l = LibraryQR.shelfLabels(books)
                    if (l.isEmpty()) note = tr("No shelf labels yet: fill in \"Shelf / rack\" on your books first.") else QRLabels.share(ctx, l, tr("Shelf labels"))
                }, enabled = books.isNotEmpty()) { Text(tr("QR labels for shelves (PDF)")) }
            }
        }
    }
}

/** In the book form: scan the barcode on the back cover, or look up a typed ISBN. */
@Composable
fun BookScanBlock(values: SnapshotStateMap<BK, String>, extras: SnapshotStateMap<String, String>, autoISBN: String) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    fun lookUp(isbn: String) {
        if (!BookLookup.isISBN(isbn)) { note = tr("That is not a book ISBN (10 or 13 digits). It is saved in the ISBN box; type the title."); return }
        busy = true; note = tr("Looking up the book…")
        scope.launch {
            val b = BookLookup.find(isbn)
            busy = false
            if (b == null) { note = tr("Not found in the public catalogues, or no internet. Type the title and author."); return@launch }
            if (values[BK.title].isNullOrBlank()) values[BK.title] = b.title
            if (values[BK.subtitle].isNullOrBlank()) values[BK.subtitle] = b.author
            val pub = listOf(b.publisher, b.year).filter { it.isNotEmpty() }.joinToString(", ")
            if (values[BK.notes].isNullOrBlank() && pub.isNotEmpty()) values[BK.notes] = pub
            if (extras["Category / subject"].isNullOrBlank() && b.category.isNotEmpty()) extras["Category / subject"] = b.category
            note = tr("Filled in. Check it before saving.")
        }
    }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        val text = r.contents?.trim() ?: return@rememberLauncherForActivityResult
        extras["ISBN"] = BookLookup.clean(text); lookUp(text)
    }
    LaunchedEffect(Unit) { if (autoISBN.isNotEmpty()) lookUp(autoISBN) }
    Column(Modifier.padding(bottom = 6.dp)) {
        FilledTonalButton({ scan.launch(codeScan("Point the camera at the barcode on the back cover")) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) { Text("📷 " + tr("Scan the book's barcode (ISBN)")) }
        if (BookLookup.isISBN(extras["ISBN"] ?: "")) TextButton({ lookUp(extras["ISBN"] ?: "") }, enabled = !busy) { Text(tr("Fill in from this ISBN")) }
        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
        Text(tr("The barcode gives the ISBN. Title, author and publisher are then looked up in free public book catalogues (Open Library, Google Books); only the ISBN is sent. Not every book is listed — type the rest if it isn't found."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A list on A4 with a QR code beside every line (tasks, requirements…): scan a line to open that item in iTeam.
 *  A phone that is not part of the item's chat or company does not hold it, so it opens as "not a member". Same sheet as the iPhone. */
object QRListPdf {
    class Row(val code: String, val title: String, val lines: List<String>)

    fun share(ctx: Context, title: String, subtitle: String, sections: List<Pair<String, List<Row>>>, fileName: String) {
        if (sections.all { it.second.isEmpty() }) return
        val doc = PdfDocument()
        val pw = 595; val ph = 842; val left = 40f; val right = 555f; val rowH = 58f
        val bold = android.text.TextPaint().apply { textSize = 10.5f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true; color = android.graphics.Color.BLACK }
        val small = android.text.TextPaint().apply { textSize = 8.5f; isAntiAlias = true; color = 0xFF444444.toInt() }
        val gray = Paint().apply { textSize = 7.5f; isAntiAlias = true; color = 0xFF888888.toInt() }
        var page: PdfDocument.Page? = null; var pageNo = 0; var y = 0f
        fun block(text: String, p: android.text.TextPaint, lines: Int) =
            android.text.StaticLayout.Builder.obtain(text, 0, text.length, p, 455).setMaxLines(lines).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        fun newPage() {
            page?.let { doc.finishPage(it) }; pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, pageNo).create())
            val c = page!!.canvas
            c.drawText("iTeam", left, 42f, Paint(bold).apply { textSize = 13f })
            c.drawText("Page $pageNo", right - 40, 42f, gray)
            c.drawText(tr("Scan a code with the phone camera or in iTeam. Only people who are part of it can open it."), left, 820f, gray)
            y = 62f
            if (pageNo == 1) {
                c.drawText(title, left, y + 14, Paint(bold).apply { textSize = 17f }); y += 26
                c.drawText(subtitle, left, y + 8, Paint(small).apply { textSize = 9f }); y += 20
            }
        }
        newPage()
        sections.filter { it.second.isNotEmpty() }.forEach { (head, rows) ->
            if (y > 760) newPage()
            page!!.canvas.drawText("$head (${rows.size})", left, y + 14, Paint(bold).apply { textSize = 12f }); y += 24
            rows.forEach { r ->
                if (y + rowH > 800) newPage()
                val c = page!!.canvas
                runCatching { com.journeyapps.barcodescanner.BarcodeEncoder().encodeBitmap(r.code, com.google.zxing.BarcodeFormat.QR_CODE, 240, 240) }.getOrNull()
                    ?.let { c.drawBitmap(it, null, RectF(left, y, left + 48, y + 48), null) }
                val t = block(r.title, bold, 1); val s = block(r.lines.filter { it.isNotEmpty() }.joinToString("\n"), small, 3)
                c.save(); c.translate(left + 58, y + 1); t.draw(c); c.translate(0f, t.height + 2f); s.draw(c); c.restore()
                c.drawLine(left, y + rowH - 5, right, y + rowH - 5, Paint().apply { color = 0xFFDDDDDD.toInt(); strokeWidth = 0.5f })
                y += rowH
            }
            y += 6
        }
        page?.let { doc.finishPage(it) }
        val dir = File(ctx.cacheDir, "open").apply { mkdirs() }
        val f = File(dir, "$fileName.pdf".replace("/", "-"))
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        InAppShare.offer(f, "application/pdf", fileName)
    }
}

/** Tasks home: the task list on paper with a QR per task. One PDF per list, so a group's list can go to that group and
 *  nobody else's tasks travel with it (16 Dec 2026): all my tasks (for me), or the open tasks of one group / one person's chat. */
@Composable
fun TaskQRButton(app: AppState, open: List<TaskRec>) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf<Boolean?>(null) }     // true = choose a group, false = choose a person
    val me = app.store.me
    val convs = remember(app.tick) { app.store.convList() }
    fun chat(c: Conv) = if (c.isGroup) c.title else app.store.name(app.sync.peerOf(c.id) ?: "")
    fun make(conv: Conv?) {
        menu = false; pick = null
        fun row(t: TaskRec) = QRListPdf.Row("iteam://task/" + t.id, t.title, listOf(
            listOf(tr(when (t.status) { "done" -> "Done"; "inProgress" -> "In progress"; else -> "To do" }), t.due?.let { tr("Due") + " " + dateText(it) } ?: "").filter { it.isNotEmpty() }.joinToString(" · "),
            listOf(if (t.assignees.isEmpty()) "" else tr("Assigned to") + " " + t.assignees.joinToString { if (it == me) app.store.myName else app.store.name(it) },
                if (conv == null) convs.firstOrNull { it.id == t.conv }?.let { chat(it) } ?: tr("Personal") else "").filter { it.isNotEmpty() }.joinToString(" · ")))
        val list = open.filter { t -> if (conv != null) t.conv == conv.id else (me in t.assignees || t.createdBy == me) }.sortedBy { it.due ?: Long.MAX_VALUE }
        if (list.isEmpty()) { app.toast = tr("No open tasks to list"); return }
        val name = if (conv != null) tr("Tasks") + " — " + chat(conv) else tr("My tasks")
        runCatching { QRListPdf.share(ctx, name, app.store.myName + " · " + dateText(System.currentTimeMillis()), listOf(tr("Open tasks") to list.map(::row)), name) }
    }
    Box {
        IconButton({ menu = true }) { Icon(Icons.Default.QrCode, tr("Share task list (PDF with QR)")) }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(tr("All my tasks (for me)")) }, { make(null) })
            DropdownMenuItem({ Text(tr("One group")) }, { menu = false; pick = true })
            DropdownMenuItem({ Text(tr("One person")) }, { menu = false; pick = false })
        }
    }
    pick?.let { groups ->
        val ids = open.mapNotNull { it.conv }.toSet()
        val list = convs.filter { it.isGroup == groups && it.id in ids }.sortedBy { chat(it).lowercase() }
        AlertDialog(onDismissRequest = { pick = null }, title = { Text(tr(if (groups) "One group" else "One person")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (list.isEmpty()) Text(tr("No open tasks to list"))
                    list.forEach { c -> TextButton({ make(c) }) { Text(chat(c) + " (" + open.count { it.conv == c.id } + ")") } }
                    Text(tr("The PDF holds only this chat's open tasks, so it is safe to share there."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }, confirmButton = { TextButton({ pick = null }) { Text(tr("Close")) } })
    }
}

/** A store's requirements on paper, open ones first, each with its QR. */
fun shareReqList(ctx: Context, app: AppState, place: Rec, reqs: List<Rec>) {
    fun row(r: Rec) = QRListPdf.Row("iteam://item/build/" + r.id, listOf(r.f("code"), r.btitle).filter { it.isNotEmpty() }.joinToString(" "), listOf(
        listOf(r.status, if (r.f("qty").isEmpty()) "" else r.f("qty") + " " + r.f("unit")).filter { it.isNotEmpty() }.joinToString(" · "),
        tr("Raised by") + " " + r.f("raisedBy").ifEmpty { app.store.name(r.owner) } + " · " + dateText(r.created)))
    val list = reqs.sortedByDescending { it.created }
    if (list.isEmpty()) { app.toast = tr("No requirements in this store yet"); return }
    val company = app.store.attRec(place.companyID)?.d?.optString("name").orEmpty()
    val name = tr("Requirements") + " — " + place.btitle
    runCatching { QRListPdf.share(ctx, name, listOf(company, dateText(System.currentTimeMillis())).filter { it.isNotEmpty() }.joinToString(" · "),
        listOf(tr("Open") to list.filter { ReqFlow.isOpen(it) }.map(::row), tr("Closed") to list.filter { !ReqFlow.isOpen(it) }.take(60).map(::row)), name) }
}
