package com.jondhale.iteam

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

// Case file: one document = one item, in folders, numbered D-1, D-2… by document date (same `doc` event as the iPhone).

object DocFolders {
    /** A pet's care profile (11 Dec 2026). */
    val pet = listOf("Vaccination card", "Registration & pedigree", "Vet reports & prescriptions", "Purchase or adoption papers", "Insurance", "Bills & receipts", "Photos", "Other")
    fun defaults(module: String): List<String> = when (module) {
        "legal" -> listOf("Pleadings & petitions", "Orders & judgments", "FIR & charge sheet", "Evidence & exhibits", "Applications",
            "Affidavits", "Notices & correspondence", "Vakalatnama & authority", "Drafts", "Fees & receipts", "Other")
        "build" -> listOf("Title & land records", "Approvals & NOCs", "Plans & drawings", "RERA", "Agreements", "Contracts & work orders",
            "Bills & invoices", "Test reports", "Site photos", "Legal & disputes", "Other")
        "crm" -> listOf("Quotes & proposals", "Agreements", "Invoices", "KYC", "Other")
        "society" -> listOf("Registration & bye-laws", "Minutes", "Notices", "Bills & receipts", "Insurance", "Audit", "Other")
        "gym" -> listOf("Medical & fitness", "Diet plans", "Receipts", "Photos", "Other")
        "rent" -> listOf("Agreements", "ID & KYC", "Receipts", "Photos", "Other")
        "stock" -> listOf("Quotations", "Approvals", "Purchase orders", "Delivery challans", "Bills & invoices", "Photos", "Other")
        "vendors" -> listOf("Contracts & AMCs", "Quotations & rate cards", "Work orders", "Delivery challans", "Bills & invoices", "KYC & GST", "Other")
        "procurement" -> listOf("Requisition", "Quotations", "Approvals", "Purchase orders", "Delivery / GRN", "Bills", "Other")
        else -> listOf("Documents", "Photos", "Receipts", "Other")
    }
}

fun Sync.docs(module: String, recordID: String) = xs("doc").filter { it.s("module") == module && it.s("recordID") == recordID }

fun Sync.docSave(module: String, recordID: String, recordOwner: String, conv: String, title: String, folder: String, dateMs: Long?,
                 notes: String, att: Att, id: String = newID(), deleted: Boolean = false, files: Map<String, ByteArray> = emptyMap()) {
    val p = JSONObject().put("id", id).put("module", module).put("recordID", recordID).put("recordOwner", recordOwner)
        .put("title", title).put("folder", folder).put("notes", notes).put("ref", att.json()).put("deleted", deleted).put("at", SwiftDate.now())
    dateMs?.let { p.put("date", SwiftDate.from(it)) }
    send(conv.ifEmpty { "s_" + me }, ev("doc", p), files = files)
}

/** Document date (falls back to when it was filed). */
private fun Rec.docMs(): Long = p.optDoubleOrNull("date")?.let { SwiftDate.toMillis(it) } ?: created

@Composable
fun DocumentsSection(app: AppState, module: String, record: Rec, canAdd: Boolean = true) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = app.store.me
    val all = remember(app.tick) { app.sync.docs(module, record.id).sortedBy { it.docMs() } }
    val live = all.filter { !it.deleted }
    val numbers = live.mapIndexed { i, d -> d.id to "D-${i + 1}" }.toMap()
    val base = if (module == "care" && record.s("relation") == "Pet") DocFolders.pet else DocFolders.defaults(module)
    val folders = (base + live.map { it.s("folder") }).filter { it.isNotEmpty() }.distinct()
    var folder by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var newest by remember { mutableStateOf(true) }
    var addFolder by remember { mutableStateOf<String?>(null) }
    var pendingSave by remember { mutableStateOf<Rec?>(null) }
    var menu by remember { mutableStateOf<Rec?>(null) }
    var busy by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        val f = addFolder ?: folder ?: folders.first()
        if (uris.isNotEmpty()) { busy = true; app.run(scope) {
            try { uris.forEach { u -> val pr = Media.file(ctx, u)
                app.sync.docSave(module, record.id, record.owner, record.conv, pr.att.name.substringBeforeLast('.'), f, System.currentTimeMillis(), "", pr.att, files = mapOf(pr.blob)) }
            } finally { busy = false }
        } }
        addFolder = null
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val d = pendingSave; pendingSave = null
        if (uri != null && d != null) app.run(scope) {
            val att = Att.from(d.p.getJSONObject("ref"))
            val file = Media.load(ctx, app.sync.cloudKit, att)
            ctx.contentResolver.openOutputStream(uri)?.use { o -> file.inputStream().use { it.copyTo(o) } }
            app.toast = tr("Saved to your phone")
        }
    }

    val shown = live.filter { folder == null || it.s("folder") == folder }
        .filter { q -> query.isBlank() || listOf(q.s("title"), q.s("notes"), q.s("folder")).any { it.contains(query, true) } }
        .let { if (newest) it.reversed() else it }

    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(2.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF7F77DD), Color(0xFFD4537E)))),
                    contentAlignment = Alignment.Center) { Icon(Icons.Default.FolderOpen, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(tr("Documents"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text("${live.size} " + tr("documents"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (canAdd) FilledTonalButton({ pick.launch(arrayOf("*/*")) }, shape = RoundedCornerShape(50), enabled = !busy) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp)); Text(tr("Add"))
                }
            }
            Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(folder == null, { folder = null }, { Text(tr("All")) }, shape = RoundedCornerShape(50))
                folders.forEach { f ->
                    val n = live.count { it.s("folder") == f }
                    FilterChip(folder == f, { folder = if (folder == f) null else f }, { Text(tr(f) + if (n > 0) " · $n" else "") }, shape = RoundedCornerShape(50))
                }
            }
            if (live.size > 4) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = { Text(tr("Search documents")) },
                leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(50),
                trailingIcon = { IconButton({ newest = !newest }) { Icon(Icons.Default.SwapVert, tr("Sort")) } })
            if (shown.isEmpty()) Text(tr(if (live.isEmpty()) "No documents yet. Tap Add to file papers in folders." else "Nothing in this folder."),
                Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            shown.forEach { d ->
                val att = Att.from(d.p.optJSONObject("ref") ?: JSONObject())
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .clickable { app.run(scope) { val f = Media.load(ctx, app.sync.cloudKit, att); Media.open(ctx, f, att) } }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(numbers[d.id] ?: "", Modifier.clip(RoundedCornerShape(8.dp)).background(Brand.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 2.dp),
                        color = Brand, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Icon(if (att.mime.startsWith("image/")) Icons.Default.Image else if (att.mime.contains("pdf")) Icons.Default.PictureAsPdf else Icons.Default.Description,
                        null, Modifier.padding(horizontal = 8.dp).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        Text(d.s("title").ifEmpty { att.name }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(tr(d.s("folder")), dateText(d.docMs()), Media.size(att.size)).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        if (d.s("notes").isNotEmpty()) Text(d.s("notes"), style = MaterialTheme.typography.labelSmall, maxLines = 2)
                    }
                    IconButton({ pendingSave = d; save.launch(att.name) }) { Icon(Icons.Default.Download, tr("Download")) }
                    if (d.by == me || record.owner == me) IconButton({ menu = d }) { Icon(Icons.Default.MoreVert, null) }
                }
            }
        }
    }
    menu?.let { d ->
        var title by remember(d.id) { mutableStateOf(d.s("title")) }
        var notes by remember(d.id) { mutableStateOf(d.s("notes")) }
        var f by remember(d.id) { mutableStateOf(d.s("folder")) }
        val att = Att.from(d.p.optJSONObject("ref") ?: JSONObject())
        AlertDialog(onDismissRequest = { menu = null }, title = { Text(tr("Document")) },
            text = { Column {
                OutlinedTextField(title, { title = it }, label = { Text(tr("Title")) }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text(tr("Notes (page no., exhibit no.)")) })
                Text(tr("Folder"), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    folders.forEach { x -> FilterChip(f == x, { f = x }, { Text(tr(x)) }, shape = RoundedCornerShape(50)) }
                }
            } },
            confirmButton = { TextButton({ menu = null; app.run(scope) {
                app.sync.docSave(module, record.id, record.owner, record.conv, title, f, d.p.optDoubleOrNull("date")?.let { SwiftDate.toMillis(it) }, notes, att, id = d.id) } }) { Text(tr("Save")) } },
            dismissButton = { TextButton({ menu = null; app.run(scope) {
                app.sync.docSave(module, record.id, record.owner, record.conv, d.s("title"), d.s("folder"), d.p.optDoubleOrNull("date")?.let { SwiftDate.toMillis(it) }, d.s("notes"), att, id = d.id, deleted = true) } }) {
                Text(tr("Delete"), color = MaterialTheme.colorScheme.error) } })
    }
}
