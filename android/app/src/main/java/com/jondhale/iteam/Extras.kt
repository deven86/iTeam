package com.jondhale.iteam

import android.content.Context
import android.content.Intent
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// Chat bubble colours, Help & grievances, Request a module, and branded PDF reports.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun XScreen(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Scaffold(topBar = { PremiumTopBar(title, onBack) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), content = content)
    }

// MARK: - Chat bubble colour (same palette as the iPhone)

val bubblePalette = listOf(0x52A866, 0xDCF8C6, 0x5B4BD5, 0xE6DEFC, 0xB264D6, 0xEDD9F3, 0xD9745A, 0xF8E3D9, 0x3A8076, 0xD2EFEC, 0x3D6AE0, 0xD6E5FA,
    0x234E77, 0xD5E1EA, 0x41503D, 0xE0E7DF, 0x6A2331, 0xF4CDD5, 0x333333, 0xD9DADC, 0x4290F5, 0xD3E4FB, 0x46A0DD, 0xD5E3EE, 0x976B4E, 0xF0DFD3,
    0xBEA88A, 0xEDE7DF, 0x4AA686, 0xDDF8EC, 0xE0CC42, 0xFAF7BC, 0x7DA344, 0xEAFCC5, 0xD3426E, 0xF8DCE6, 0xD62B3B, 0xF5D9DE).map { 0xFF000000L or it.toLong() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BubbleColorScreen(app: AppState, onBack: () -> Unit) {
    var which by remember { mutableStateOf("bubbleOut") }
    var tick by remember { mutableIntStateOf(0) }
    XScreen(tr("Chat bubble colour"), onBack) {
        Row { listOf("bubbleOut" to "My messages", "bubbleIn" to "Their messages").forEach { (k, t) -> FilterChip(which == k, { which = k }, { Text(t) }, Modifier.padding(end = 6.dp)) } }
        if (tick >= 0) Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Box(Modifier.align(Alignment.Start).background(bubbleBrush(app, false), RoundedCornerShape(16.dp)).padding(12.dp)) { Text(tr("Hi! How's the site visit?"), color = bubbleText(app, false)) }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.align(Alignment.End).background(bubbleBrush(app, true), RoundedCornerShape(16.dp)).padding(12.dp)) { Text(tr("All good — sending photos 👍"), color = bubbleText(app, true)) }
        }
        val current = app.store.pref(which).toLongOrNull()
        FlowRow {
            Box(Modifier.padding(6.dp).size(52.dp).border(if (current == null) 3.dp else 1.dp, MaterialTheme.colorScheme.primary, CircleShape).clickable { app.store.setPref(which, null); tick++; app.changed() },
                contentAlignment = Alignment.Center) { Text(tr("Auto"), style = MaterialTheme.typography.labelSmall) }
            bubblePalette.forEach { c ->
                Box(Modifier.padding(6.dp).size(52.dp).background(Color(c), CircleShape).border(if (current == c) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    .clickable { app.store.setPref(which, c.toString()); tick++; app.changed() }, contentAlignment = Alignment.Center) {
                    if (current == c) Icon(Icons.Default.Check, null, tint = if (isLightColor(c)) Color.Black else Color.White)
                }
            }
        }
        Text(tr("Only on this phone — others see their own colours."), style = MaterialTheme.typography.bodySmall)
    }
}

// MARK: - Help & grievances (same CloudKit records as the iPhone: Complaint + ComplaintNote)

@Composable
fun HelpScreen(app: AppState, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var notes by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var raising by remember { mutableStateOf(false) }
    val cloud = app.sync.cloudKit
    suspend fun load() = withContext(Dispatchers.IO) {
        runCatching {
            list = cloud.query("Complaint", JSONArray().put(cloud.eq("user", app.store.me)), sortByCreated = true)
            notes = list.flatMap { c -> runCatching { cloud.query("ComplaintNote", JSONArray().put(cloud.eq("complaint", c.optString("recordName")))) }.getOrDefault(emptyList()) }
        }
    }
    LaunchedEffect(Unit) { load() }
    XScreen(tr("Help & grievances"), onBack) {
        Button({ raising = true }, Modifier.fillMaxWidth()) { Icon(Icons.Default.Feedback, null); Spacer(Modifier.width(8.dp)); Text(tr("Raise a grievance or problem")) }
        // Where it is kept: this app sends grievances to the iTeam server, not to iCloud (the text said iCloud until 20 Dec 2026).
        Text(tr(if (BuildConfig.RELAY) "Goes to the iTeam team. Grievances are stored on the iTeam server (not end-to-end encrypted) so the team can read them. We acknowledge within 24 hours and aim to resolve within 15 days." else "Goes to the iTeam team. Grievances are stored in iCloud's public database (not end-to-end encrypted) so the team can read them. We acknowledge within 24 hours and aim to resolve within 15 days."),
            Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.bodySmall)
        Text(tr("Grievance Officer: Devendra Jondhale · deven86@me.com"), style = MaterialTheme.typography.labelMedium)
        Text(tr("My grievances"), Modifier.padding(top = 16.dp), fontWeight = FontWeight.Bold)
        if (list.isEmpty()) Text(tr("None yet."), style = MaterialTheme.typography.bodySmall)
        list.forEach { c ->
            val ns = notes.filter { it.fstr("complaint") == c.optString("recordName") }
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(12.dp)) {
                Text("${c.fstr("cat")}: ${c.fstr("text")}")
                Text(ns.lastOrNull()?.fstr("status")?.ifEmpty { null } ?: "Received", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                ns.forEach { n -> if (n.fstr("note").isNotEmpty()) Text("↳ ${n.fstr("note")}", style = MaterialTheme.typography.bodySmall) }
            } }
        }
    }
    if (raising) {
        var cat by remember { mutableStateOf("Bug / not working") }; var text by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { raising = false }, title = { Text(tr("Raise a grievance")) }, text = { Column {
            listOf("Bug / not working", "Payment / subscription", "Privacy / data", "Abuse / safety", "Account", "Other").forEach { c ->
                Row(Modifier.clickable { cat = c }, verticalAlignment = Alignment.CenterVertically) { RadioButton(cat == c, { cat = c }); Text(c) } }
            OutlinedTextField(text, { text = it }, label = { Text(tr("Describe the problem")) }, minLines = 3, modifier = Modifier.fillMaxWidth())
        } }, confirmButton = { TextButton({
            raising = false
            app.run(scope) {
                cloud.modify(listOf(cloud.create("Complaint", null, JSONObject().put("user", cloud.v(app.store.me)).put("name", cloud.v(app.store.myName))
                    .put("cat", cloud.v(cat)).put("text", cloud.v(text.trim())))))
                app.toast = "Sent — we'll reply here"; load()
            }
        }, enabled = text.isNotBlank()) { Text(tr("Send")) } }, dismissButton = { TextButton({ raising = false }) { Text(tr("Cancel")) } })
    }
}

// MARK: - Request a module

@Composable
fun ModuleRequestScreen(app: AppState, onBack: () -> Unit) {
    var title by remember { mutableStateOf("") }; var problem by remember { mutableStateOf("") }; var details by remember { mutableStateOf("") }
    var users by remember { mutableStateOf("") }; var pay by remember { mutableIntStateOf(1) }; var contact by remember { mutableStateOf(app.store.pref("email")) }
    val scope = rememberCoroutineScope()
    XScreen(tr("Request a module"), onBack) {
        Text(tr("Tell us what to build next. Requests go to the iTeam team (not end-to-end encrypted)."), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(title, { title = it }, label = { Text(tr("Module name (e.g. School management)")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(problem, { problem = it }, label = { Text(tr("What problem does it solve?")) }, minLines = 2, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(details, { details = it }, label = { Text(tr("Features you need")) }, minLines = 3, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(users, { users = it }, label = { Text(tr("Who would use it?")) }, modifier = Modifier.fillMaxWidth())
        Text(tr("Would you pay for it?"), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium)
        Row { listOf("Free only", "Maybe", "Yes, I'd pay").forEachIndexed { i, t -> FilterChip(pay == i, { pay = i }, { Text(t) }, Modifier.padding(end = 4.dp)) } }
        OutlinedTextField(contact, { contact = it }, label = { Text(tr("Contact (optional)")) }, modifier = Modifier.fillMaxWidth())
        Button({
            val cloud = app.sync.cloudKit
            app.run(scope) {
                cloud.modify(listOf(cloud.create("ModuleRequest", "R" + newID(), JSONObject().put("title", cloud.v(title.trim())).put("problem", cloud.v(problem.trim()))
                    .put("details", cloud.v(details.trim())).put("users", cloud.v(users.trim())).put("pay", cloud.v(pay)).put("name", cloud.v(app.store.myName))
                    .put("contact", cloud.v(contact.trim())).put("ver", cloud.v("Android " + BuildConfig.VERSION_NAME)))))
                app.toast = "Thanks — request sent"
            }
            onBack()
        }, enabled = title.isNotBlank() && problem.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(tr("Send request")) }
    }
}

// MARK: - Branded PDF reports: iTeam logo + module name on every page

object Reports {
    /** iteam://open/<module> for a module name as printed on a PDF ("Finance", "Shop & Khata", "Tasks"…), or null. */
    fun moduleLink(module: String): String? {
        val low = module.trim().lowercase()
        if (low.isEmpty()) return null
        val known = mapOf("tasks" to "tasks", "business tasks" to "tasks", "attendance" to "attendance", "finance" to "finance", "crm" to "crm",
            "stock" to "stock", "stock & inventory" to "stock", "stock pro" to "stock", "builder" to "build", "meetings" to "meetings", "gym" to "gym",
            "survey" to "survey", "events" to "events", "society" to "society")
        val id = known[low] ?: BizSpecs.all.firstOrNull { it.title.lowercase() == low || it.module == low }?.module ?: low.substringBefore(' ')
        return if (ModuleLinks.page(id) != null) "iteam://open/$id" else null
    }

    /** One attached file as A4 pages: each PDF page drawn as a picture, or one photo scaled to fit. */
    private fun appendFile(doc: PdfDocument, f: File, caption: String) {
        val w = 595; val h = 842
        fun put(bmp: android.graphics.Bitmap, cap: String) {
            val pg = doc.startPage(PdfDocument.PageInfo.Builder(w, h, doc.pages.size + 1).create())
            val box = RectF(36f, 50f, w - 36f, h - 70f)
            val k = minOf(box.width() / bmp.width, box.height() / bmp.height)
            val bw = bmp.width * k; val bh = bmp.height * k
            pg.canvas.drawBitmap(bmp, null, RectF(box.centerX() - bw / 2, box.top, box.centerX() + bw / 2, box.top + bh), Paint().apply { isFilterBitmap = true })
            pg.canvas.drawText(cap, 36f, box.top + bh + 16, Paint().apply { textSize = 9f; color = 0xFF666666.toInt(); isAntiAlias = true })
            doc.finishPage(pg)
        }
        val head = f.inputStream().use { val b = ByteArray(5); it.read(b); String(b) }
        if (head.startsWith("%PDF")) {
            android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                android.graphics.pdf.PdfRenderer(pfd).use { r ->
                    for (i in 0 until minOf(r.pageCount, 60)) r.openPage(i).use { p ->
                        val s = 1100f / maxOf(p.width, p.height)
                        val bmp = android.graphics.Bitmap.createBitmap((p.width * s).toInt().coerceAtLeast(1), (p.height * s).toInt().coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        p.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        put(bmp, "$caption · ${i + 1}/${r.pageCount}"); bmp.recycle()
                    }
                }
            }
        } else {
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(f.path, o)
            if (o.outWidth <= 0) return
            var sample = 1; while (maxOf(o.outWidth, o.outHeight) / sample > 1600) sample *= 2
            val bmp = android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) ?: return
            put(bmp, caption); bmp.recycle()
        }
    }

    /** Builds an A4 PDF (logo, module name, title, date, then the lines) and opens the share sheet. */
    /** [extras]: files appended after the report as pages — PDFs page by page, photos one per page (whole-workflow PDF). */
    fun share(ctx: Context, module: String, title: String, lines: List<String>, colors: List<Long> = listOf(0xFF5B5BF7, 0xFF00B4D8), charts: List<Chart> = emptyList(),
              extras: List<Pair<File, String>> = emptyList(), cover: android.graphics.Bitmap? = null, qr: String? = null) {
        // Every PDF carries a QR (16 Dec 2026): its own record when the caller gives one, otherwise its module.
        val qrLink = qr ?: moduleLink(module)
        val doc = PdfDocument()
        val w = 595; val h = 842; val left = 40f
        // The selected company's logo, when it has one (it arrives with the company from the iPhone that set it).
        val companyLogo: Pair<android.graphics.Bitmap, String>? = runCatching {
            val s = Store.opened() ?: return@runCatching null
            val id = s.pref("activeCompanyID"); if (id.isEmpty()) return@runCatching null
            val rec = s.attRec(id) ?: return@runCatching null
            val b = android.util.Base64.decode(rec.d.optString("logo"), android.util.Base64.DEFAULT)
            if (b.isEmpty()) null else android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.let { it to rec.d.optString("name") }
        }.getOrNull()
        val body = Paint().apply { textSize = 11f; isAntiAlias = true }
        val bold = Paint(body).apply { typeface = Typeface.DEFAULT_BOLD }
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        fun header() {
            page?.let { doc.finishPage(it) }
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
            val c = page!!.canvas
            val brand = companyLogo
            if (brand != null) {
                // The company's own logo (set by its owner or an admin) and name, for everyone in the company.
                // 19 Dec 2026: bigger (up to 140 × 44, was 110 × 30) — the logo was too small to read.
                val k = minOf(140f / brand.first.width, 44f / brand.first.height)
                val bw = brand.first.width * k; val bh = brand.first.height * k
                c.drawBitmap(brand.first, null, RectF(left, 16f + (44 - bh) / 2, left + bw, 16f + (44 - bh) / 2 + bh), Paint().apply { isFilterBitmap = true })
                val np = Paint(bold).apply { textSize = 13.5f }
                var nm = brand.second; val room = w / 2f - 26 - (left + bw + 10)
                while (nm.length > 3 && np.measureText(nm) > room) nm = nm.dropLast(2) + "…"
                c.drawText(nm, left + bw + 10, 43f, np)
            } else {
                // iT glass logo
                val logo = Paint().apply { isAntiAlias = true; shader = LinearGradient(left, 24f, left + 30, 54f, 0xFF5B5BF7.toInt(), 0xFF00B4D8.toInt(), Shader.TileMode.CLAMP) }
                c.drawRoundRect(RectF(left, 24f, left + 30, 54f), 8f, 8f, logo)
                c.drawText(tr("iT"), left + 7, 45f, Paint().apply { color = android.graphics.Color.WHITE; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true })
                c.drawText(tr("iTeam"), left + 38, 44f, Paint(bold).apply { textSize = 14f })
            }
            // Module name on the right, in the module's colour
            val mp = Paint(bold).apply { textSize = 12f; color = colors.first().toInt() }
            c.drawText(module, w - left - mp.measureText(module), 44f, mp)
            // A code at the top of the first page that opens this module in iTeam.
            if (pageNo == 1 && qrLink != null) runCatching { com.journeyapps.barcodescanner.BarcodeEncoder().encodeBitmap(qrLink, com.google.zxing.BarcodeFormat.QR_CODE, 200, 200) }.getOrNull()?.let {
                c.drawBitmap(it, null, RectF(w / 2f - 17, 22f, w / 2f + 17, 56f), null)
                c.drawText(tr("Scan: open in iTeam"), w / 2f + 20, 42f, Paint(body).apply { textSize = 6.5f; color = 0xFF888888.toInt() })
            }
            c.drawLine(left, 62f, w - left, 62f, Paint().apply { color = 0xFFDDDDDD.toInt() })
            c.drawText("Page $pageNo", w - left - 40, h - 24f, Paint(body).apply { textSize = 9f; color = 0xFF888888.toInt() })
            y = 82f
            if (pageNo == 1) {
                c.drawText(title, left, y + 8, Paint(bold).apply { textSize = 18f }); y += 24
                c.drawText("Generated ${dateText(System.currentTimeMillis())} ${time(System.currentTimeMillis())}", left, y + 6, Paint(body).apply { textSize = 9f; color = 0xFF888888.toInt() }); y += 22
            }
        }
        header()
        // Cover photo (e.g. the project photo) under the title, full width.
        cover?.let { bm ->
            val cw = w - 2 * left; val ch = minOf(200f, cw * bm.height / bm.width.coerceAtLeast(1))
            val src = run {   // centre-crop to the box
                val want = cw / ch; val have = bm.width.toFloat() / bm.height.coerceAtLeast(1)
                if (have > want) { val sw = (bm.height * want).toInt(); android.graphics.Rect((bm.width - sw) / 2, 0, (bm.width + sw) / 2, bm.height) }
                else { val sh = (bm.width / want).toInt(); android.graphics.Rect(0, (bm.height - sh) / 2, bm.width, (bm.height + sh) / 2) }
            }
            page!!.canvas.drawBitmap(bm, src, RectF(left, y, left + cw, y + ch), Paint().apply { isFilterBitmap = true })
            y += ch + 14
        }
        // Charts first, two per row (like the iPhone reports).
        val usable = charts.filter { it.usable }
        if (usable.isNotEmpty()) {
            val cw = (w - 2 * left - 12) / 2; val chh = 150f
            usable.chunked(2).forEach { row ->
                if (y + chh > h - 50) header()
                row.forEachIndexed { i, ch -> Charts.draw(page!!.canvas, ch, RectF(left + i * (cw + 12), y, left + i * (cw + 12) + cw, y + chh)) }
                y += chh + 12
            }
            y += 6
        }
        for (raw in lines) {
            val isHead = raw.startsWith("## ")
            val p = if (isHead) Paint(bold).apply { textSize = 13f } else body
            val text = raw.removePrefix("## ")
            val words = text.split(" "); var line = ""
            val out = mutableListOf<String>()
            for (wd in words) { val t = if (line.isEmpty()) wd else "$line $wd"; if (p.measureText(t) > w - 2 * left) { out += line; line = wd } else line = t }
            out += line
            if (isHead) y += 8
            for (l in out) { if (y > h - 50) header(); page!!.canvas.drawText(l, left, y, p); y += p.textSize + 5 }
        }
        page?.let { doc.finishPage(it) }; page = null
        extras.forEachIndexed { j, (file, label) -> runCatching { appendFile(doc, file, "A-${j + 1} · $label") } }
        val dir = File(ctx.cacheDir, "open").apply { mkdirs() }
        val f = File(dir, "${module} – ${title}.pdf".replace("/", "-"))
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        // Ask first: send it in an iTeam chat, or hand it to another app.
        InAppShare.offer(f, "application/pdf", "Share $module report")
    }
}

/** A file made inside iTeam (PDF report, export) waiting to be shared: in an iTeam chat, or with another app. */
object InAppShare {
    class Pending(val file: File, val mime: String, val title: String)
    var pending by androidx.compose.runtime.mutableStateOf<Pending?>(null)
    fun offer(file: File, mime: String, title: String) { pending = Pending(file, mime, title) }
    /** A file the person chose to email: opens the email draft with it attached. */
    var email by androidx.compose.runtime.mutableStateOf<Pending?>(null)

    fun outside(ctx: Context, p: Pending) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", p.file)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(p.mime).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), p.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Shown on top of any screen when a report or export is ready to share. */
@Composable
fun InAppShareDialog(app: AppState) {
    InAppShare.email?.let { e -> EmailDraftDialog(app, JSONObject(), listOf(e.file)) { InAppShare.email = null } }
    val p = InAppShare.pending ?: return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val convs = remember(app.tick) { app.store.convList().filter { !it.left }.sortedByDescending { it.updated }.take(60) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var note by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { InAppShare.pending = null }, title = { Text(tr("Share")) }, text = {
        Column(Modifier.heightIn(max = 480.dp)) {
            Text("📄 " + p.file.name, fontSize = 13.sp, maxLines = 2)
            TextButton({ InAppShare.pending = null; InAppShare.outside(ctx, p) }) { Text("↗ " + tr("Share outside iTeam (WhatsApp, Mail, Print, Files…)")) }
            TextButton({ InAppShare.pending = null; InAppShare.email = p }) { Text("✉ " + tr("Write an email (send via Gmail)")) }
            Text(tr("Send in an iTeam chat"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            OutlinedTextField(search, { search = it }, label = { Text(tr("Search chats")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(note, { note = it }, label = { Text(tr("Add a note (optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(convs.filter { search.isBlank() || it.title.contains(search.trim(), ignoreCase = true) }, key = { it.id }) { c ->
                    Row(Modifier.fillMaxWidth().clickable { picked = if (c.id in picked) picked - c.id else picked + c.id }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(c.id in picked, null); Spacer(Modifier.width(8.dp)); Text(c.title, maxLines = 1)
                    }
                }
            }
            Text(tr("The file is end-to-end encrypted, like every message.") + " " + FileKeep.short, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = {
        TextButton({
            val ids = picked.toList(); val caption = note.trim()
            InAppShare.pending = null
            app.bg {
                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", p.file)
                var ok = 0
                for (id in ids) {
                    // Each chat gets its own encrypted copy.
                    runCatching { val m = Media.file(ctx, uri); app.sync.sendText(id, caption, null, listOf(m.att), mapOf(m.blob)); ok++ }
                        .onFailure { app.toast = "Not sent: ${it.message}" }
                }
                if (ok > 0) { app.toast = tr("Sent"); app.hurry(); app.changed() }
            }
        }, enabled = picked.isNotEmpty()) { Text(tr("Send") + (if (picked.isEmpty()) "" else " (${picked.size})")) }
    }, dismissButton = { TextButton({ InAppShare.pending = null }) { Text(tr("Cancel")) } })
}

/** Toolbar button: "Export report (PDF)". */
@Composable
fun PdfButton(module: String, title: String, charts: () -> List<Chart> = { emptyList() }, cover: (() -> android.graphics.Bitmap?)? = null, qr: String? = null, lines: () -> List<String>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    IconButton({ scope.launch { runCatching { Reports.share(ctx, module, title, lines(), charts = charts(), cover = cover?.invoke(), qr = qr) } } }) { Icon(Icons.Default.PictureAsPdf, "Export report (PDF)") }
}

/** Report text for each module. */
object ReportText {
    fun biz(app: AppState, spec: BizSpec, rows: List<Rec>? = null): List<String> {
        val all = rows ?: app.store.bizList(spec.module).filter { !it.deleted }
        val out = mutableListOf<String>()
        val parents = if (spec.parent != null) all.filter { it.kind == spec.parent.id } else listOf<Rec?>(null).filterNotNull()
        if (spec.parent == null) { out += "## ${spec.flat?.plural ?: "Entries"}"; all.forEach { out += row(spec, it) } }
        parents.forEach { p ->
            val kids = all.filter { it.parentID == p.id }
            out += "## ${p.title}${if (p.s("subtitle").isEmpty()) "" else " — " + p.s("subtitle")}   ${spec.balanceLabel}: ${money(Biz.balance(spec, kids))}"
            kids.sortedBy { it.due ?: it.date ?: it.created }.forEach { out += row(spec, it) }
        }
        return out
    }
    private fun row(spec: BizSpec, r: Rec) = "• ${spec.kind(r.kind)?.label ?: r.kind}: ${r.title.ifEmpty { r.s("notes") }}" +
        (if (r.amount != 0.0) " · ${money(r.amount)}" else "") + ((r.due ?: r.date)?.let { " · " + dateText(it) } ?: "") + (if (r.status.isEmpty()) "" else " · " + r.status)

    fun build(app: AppState, projectID: String): List<String> {
        val all = app.store.buildList().filter { !it.deleted && (it.projectID == projectID || it.id == projectID) }
        val out = mutableListOf<String>()
        all.groupBy { it.bkind }.forEach { (k, list) ->
            out += "## ${BuildKinds.of(k).plural} (${list.size})"
            list.forEach { r -> out += "• ${r.btitle} ${if (r.status.isEmpty()) "" else "· " + r.status} ${listOf("amount", "value", "price").firstNotNullOfOrNull { f -> r.f(f).takeIf { it.isNotEmpty() }?.let { money(num(it)) } } ?: ""}" }
        }
        return out
    }

    fun finance(app: AppState, book: String): List<String> = app.store.finList().filter { it.s("book") == book && !it.deleted }.sortedBy { it.finDate }.map { r ->
        "${dateText(r.finDate)} · ${if (r.isIn) "+" else "−"}${money(r.amount)} · ${r.s("category")} · ${r.d.optString("title")} ${r.d.optString("party")} · ${r.status}"
    }.let { listOf("## Entries") + it }

    fun misc(app: AppState, t: String, line: (Rec) -> String): List<String> = app.store.miscList(t).filter { !it.deleted }.map(line)
}
