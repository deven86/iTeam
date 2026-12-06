package com.jondhale.iteam

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Settings → Archive finished work (the same idea as on iPhone).
// Records are tiny; photos and PDFs take the space. Finished records' files are copied into one ZIP that the person
// saves outside iTeam; only then are they removed from this phone. Every record stays; pending work is not touched.

object ArchiveWork {
    class Item(val module: String, val group: String, val title: String, val detail: String, val ms: Long, val atts: List<Att>)

    fun freeBytes(ctx: Context): Long = ctx.filesDir.usableSpace
    fun local(ctx: Context, a: Att): File? = File(Media.cacheDir(ctx), a.id).takeIf { it.exists() && it.length() > 0 }
    fun bytes(n: Long): String = when {
        n >= 1_000_000_000 -> String.format("%.1f GB", n / 1e9)
        n >= 1_000_000 -> String.format("%.1f MB", n / 1e6)
        else -> String.format("%d KB", n / 1000)
    }
    private fun ms(r: Rec): Long = if (r.updated > 0) SwiftDate.toMillis(r.updated) else r.created

    /** Finished records (and their case papers) last changed before [beforeMs]; [second] = files that unfinished work also uses. */
    fun collect(app: AppState, beforeMs: Long): Pair<List<Item>, Set<String>> {
        val items = mutableListOf<Item>(); val keep = mutableSetOf<String>()
        val biz = app.store.bizList().filter { !it.deleted }
        val docs = app.sync.xs("doc").filter { !it.deleted }
        val kids = biz.filter { it.s("parentID").isNotEmpty() }.groupBy { it.s("parentID") }
        val taken = mutableSetOf<String>()
        for (spec in BizSpecs.all) {
            for (top in biz.filter { it.s("module") == spec.module && it.s("parentID").isEmpty() }) {
                val tree = listOf(top) + (kids[top.id] ?: emptyList())
                val kind = spec.kind(top.s("kind"))
                val finished = kind != null && kind.doneStatuses.contains(top.s("status")) && tree.maxOf { ms(it) } < beforeMs
                val papers = docs.filter { it.s("recordID") == top.id }
                if (finished) {
                    for (r in tree) {
                        val label = spec.kind(r.s("kind"))?.label ?: r.s("kind")
                        items += Item(spec.title, top.s("title"), r.s("title").ifEmpty { label }, listOf(label, r.s("status")).filter { it.isNotEmpty() }.joinToString(" · "),
                            ms(r), Att.list(r.p.optJSONArray("files")))
                    }
                    for (d in papers) {
                        val ref = d.p.optJSONObject("ref")?.let { runCatching { Att.from(it) }.getOrNull() } ?: continue
                        taken += d.id
                        items += Item(spec.title, top.s("title"), d.s("title").ifEmpty { ref.name }, listOf("Document", d.s("folder")).filter { it.isNotEmpty() }.joinToString(" · "), ms(d), listOf(ref))
                    }
                } else tree.forEach { r -> Att.list(r.p.optJSONArray("files")).forEach { keep += it.id } }
            }
        }
        docs.filter { it.id !in taken }.forEach { d -> d.p.optJSONObject("ref")?.optString("id")?.let { keep += it } }
        return items to keep
    }

    /** The oldest finished records whose files fit in the room this phone has for the archive file (it is a second copy
     *  until it is saved and the files are removed). Records come whole: a matter with its hearings and papers. */
    fun fit(ctx: Context, items: List<Item>, keep: Set<String>, budget: Long): List<Item> {
        val out = mutableListOf<Item>(); var used = 0L; val seen = mutableSetOf<String>()
        for ((_, list) in items.groupBy { it.module to it.group }.entries.sortedBy { e -> e.value.maxOf { it.ms } }) {
            val mine = list.flatMap { it.atts }.distinctBy { it.id }.filter { it.id !in seen }
            val size = mine.sumOf { local(ctx, it)?.length() ?: 0L }
            if (used + size > budget) continue          // too big for now: a smaller, later one may still fit
            used += size; seen += mine.map { it.id }; out += list
        }
        return out
    }
    fun budget(ctx: Context): Long = ((freeBytes(ctx) - 250_000_000L) * 0.85).toLong().coerceAtLeast(0L)

    /** Writes the ZIP; returns the files that really went in. */
    fun write(ctx: Context, out: java.io.OutputStream, name: String, items: List<Item>): List<Att> {
        val included = mutableListOf<Att>(); val seen = mutableSetOf<String>(); val used = mutableSetOf<String>()
        val index = StringBuilder("$name\n${items.size} finished items\n\n")
        fun safe(s: String) = s.replace(Regex("[/\\\\:*?\"<>|\\n\\r\\t]"), " ").trim().take(60).ifEmpty { "Untitled" }
        ZipOutputStream(out).use { zip ->
            for ((key, list) in items.groupBy { it.module to it.group }.toSortedMap(compareBy({ it.first }, { it.second }))) {
                index.append("== ${key.first} — ${key.second}\n")
                for (it in list.sortedBy { i -> i.ms }) {
                    val names = mutableListOf<String>()
                    for (a in it.atts) {
                        val f = local(ctx, a)
                        if (f == null) { names += a.name + " (not on this phone)"; continue }
                        if (seen.add(a.id)) {
                            var path = "Files/${safe(key.first)}/${safe(key.second)}/${safe(a.name)}"
                            if (!used.add(path)) { path = path.substringBeforeLast('/') + "/" + a.id.take(6) + "-" + safe(a.name); used.add(path) }
                            zip.putNextEntry(ZipEntry(path)); f.inputStream().use { s -> s.copyTo(zip) }; zip.closeEntry()
                            included += a
                        }
                        names += a.name
                    }
                    index.append("${dateText(it.ms)}  ${it.title}  [${it.detail}]" + (if (names.isEmpty()) "" else "  files: " + names.joinToString(", ")) + "\n")
                }
                index.append("\n")
            }
            index.append("The files are in the folder \"Files\", by module and record. Every record itself is still in iTeam.\n")
            zip.putNextEntry(ZipEntry("Index.txt")); zip.write(index.toString().toByteArray()); zip.closeEntry()
        }
        return included
    }

    fun free(ctx: Context, atts: List<Att>, keep: Set<String>): Long {
        var freed = 0L
        for (a in atts) if (a.id !in keep) local(ctx, a)?.let { freed += it.length(); it.delete() }
        return freed
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("iteam", Context.MODE_PRIVATE)
    fun log(ctx: Context): JSONArray = runCatching { JSONArray(prefs(ctx).getString("archives", "[]")) }.getOrDefault(JSONArray())
    fun addLog(ctx: Context, name: String, items: Int, ids: List<String>, bytes: Long) {
        val a = log(ctx).put(JSONObject().put("name", name).put("ms", System.currentTimeMillis()).put("items", items).put("bytes", bytes).put("ids", JSONArray(ids)))
        prefs(ctx).edit().putString("archives", a.toString()).apply()
    }
    /** The archive a file went into, or null. */
    fun home(ctx: Context, id: String): String? {
        val a = log(ctx)
        for (i in 0 until a.length()) { val o = a.optJSONObject(i) ?: continue; val ids = o.optJSONArray("ids") ?: continue
            for (j in 0 until ids.length()) if (ids.optString(j) == id) return o.optString("name") }
        return null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(app: AppState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var months by remember { mutableStateOf(3) }
    var round by remember { mutableStateOf(0) }
    val before = if (months == 0) System.currentTimeMillis() else System.currentTimeMillis() - months * 30L * 86_400_000L
    val found = remember(months, round, app.tick) { ArchiveWork.collect(app, before) }
    val all = found.first; val keep = found.second
    // On a nearly full phone the archive is made in parts: the oldest records that fit go in this time.
    val items = remember(found) { ArchiveWork.fit(ctx, all, keep, ArchiveWork.budget(ctx)) }
    val here = remember(items) { items.flatMap { it.atts }.distinctBy { it.id }.filter { it.id !in keep }.sumOf { ArchiveWork.local(ctx, it)?.length() ?: 0L } }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var included by remember { mutableStateOf<List<Att>>(emptyList()) }
    var savedName by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val name = "iTeam Archive " + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) { note = tr("The archive was not saved, so nothing was removed."); return@rememberLauncherForActivityResult }
        val chosen = items
        working = true; note = null
        // Copying big files takes time: it runs in the background so the screen does not freeze.
        scope.launch {
            val made = withContext(Dispatchers.IO) { runCatching {
                val out = ctx.contentResolver.openOutputStream(uri) ?: error("no file")
                val inc = ArchiveWork.write(ctx, out, name, chosen)
                // Only a file that is really there counts as saved.
                val size = ctx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
                if (size <= 0L) error("empty file")
                inc
            }.onFailure { runCatching { android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, uri) } } }   // no half-made file left behind
            working = false
            made.onSuccess { included = it; savedName = "$name.zip"; note = null }
                .onFailure { note = tr("The archive could not be made:") + " " + (it.message ?: ""); savedName = null; included = emptyList() }
        }
    }
    Scaffold(topBar = { PremiumTopBar(tr("Archive finished work"), onBack) }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                val free = ArchiveWork.freeBytes(ctx)
                Text(tr("Free on this phone") + ": " + ArchiveWork.bytes(free), fontWeight = FontWeight.Bold,
                    color = if (free < 2_000_000_000L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                Text(tr("Photos and PDFs take the space — the records themselves are tiny. Finished work is copied into one archive file that you save outside iTeam. Only then are its files removed from this phone. Every record stays; pending work is never touched."),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Text(tr("Finished"), fontWeight = FontWeight.Bold)
                // Five choices do not fit one line on a phone: the row slides (the last one used to be squeezed into a sliver).
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Any time", 1 to "1 month+", 3 to "3 months+", 6 to "6 months+", 12 to "1 year+").forEach { (m, label) ->
                        FilterChip(months == m, { months = m; savedName = null; included = emptyList() }, { Text(tr(label), fontSize = 12.sp) })
                    }
                }
            }
            item {
                Text(tr("Finished work found"), fontWeight = FontWeight.Bold)
                if (all.isEmpty()) Text(tr("Nothing finished in this period. Disposed matters and closed records appear here."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                all.groupBy { it.module }.toSortedMap().forEach { (m, l) -> Text("$m — ${l.size} " + tr("items") + " · ${l.sumOf { it.atts.size }} " + tr("files")) }
                if (items.isNotEmpty()) Text(tr("Their files on this phone") + ": " + ArchiveWork.bytes(here), fontWeight = FontWeight.SemiBold)
                if (all.isNotEmpty() && items.isEmpty()) Text(tr("This phone is too full to make even a small archive file. First free some space (clear downloaded files in Manage storage, or delete a few videos), then come back."),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                else if (items.size < all.size) Text(tr("The phone is nearly full, so the archive is made in parts: the oldest items go in this time. Save it, remove those files, then make the next one.") + " (${items.size} / ${all.size})",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            }
            if (items.isNotEmpty()) item {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button({ save.launch("$name.zip") }, enabled = !working) { Text(tr(if (working) "Making the archive…" else "1 · Make the archive file and save it")) }
                    if (working) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
                savedName?.let { n ->
                    Text("✓ " + tr("Saved") + ": $n", color = MaterialTheme.colorScheme.primary)
                    OutlinedButton({ confirm = true }) { Text(tr("2 · Remove these files from this phone"), color = MaterialTheme.colorScheme.error) }
                }
                Text(tr("Step 2 appears only after the archive file is saved. Keep that file safe: iCloud keeps a shared file for 45 days only, so after that the archive is the only place to open these files."),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            note?.let { n -> item { Text(n, color = MaterialTheme.colorScheme.primary) } }
            item {
                val past = ArchiveWork.log(ctx)
                if (past.length() > 0) Text(tr("Archives made on this phone"), fontWeight = FontWeight.Bold)
                for (i in past.length() - 1 downTo 0) { val o = past.optJSONObject(i) ?: continue
                    Text(o.optString("name") + " · " + dateText(o.optLong("ms")) + " · " + ArchiveWork.bytes(o.optLong("bytes")) + " " + tr("freed"), fontSize = 12.sp) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(tr("Remove these files from this phone?")) },
        text = { Text(tr("They stay in the archive file. The records stay in iTeam. Other people keep their own copies. This can't be undone on this phone.")) },
        confirmButton = { TextButton({
            confirm = false
            val gone = included.filter { it.id !in keep }
            val freed = ArchiveWork.free(ctx, included, keep)
            ArchiveWork.addLog(ctx, savedName ?: name, items.size, gone.map { it.id }, freed)
            note = tr("Freed") + " " + ArchiveWork.bytes(freed) + ". " + tr("The records are still here; their files are in the archive.")
            savedName = null; included = emptyList(); round++
        }) { Text(tr("Remove"), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirm = false }) { Text(tr("Cancel")) } })
}
