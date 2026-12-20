package com.jondhale.iteam.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Settings → Archive finished work on the PC (20 Dec 2026), the phones' rules (android/…/Archive.kt): finished records'
// files go into one ZIP saved outside iTeam; only then can their copies be removed from this PC. Every record stays,
// and files that unfinished work also uses are never removed.

object PcArchive {
    class Item(val module: String, val group: String, val title: String, val detail: String, val ms: Long, val atts: List<Att>)

    fun bytes(n: Long): String = when {
        n >= 1_000_000_000 -> String.format("%.1f GB", n / 1e9)
        n >= 1_000_000 -> String.format("%.1f MB", n / 1e6)
        else -> String.format("%d KB", n / 1000)
    }
    private fun ms(r: Rec): Long = if (r.updated > 0) SwiftDate.toMillis(r.updated) else r.created

    /** Finished records (and their case papers) last changed before [beforeMs]; second = files unfinished work also uses. */
    fun collect(beforeMs: Long): Pair<List<Item>, Set<String>> {
        val items = mutableListOf<Item>(); val keep = mutableSetOf<String>()
        val biz = Engine.store.bizList().filter { !it.deleted }
        val docs = Engine.sync.xs("doc").filter { !it.deleted }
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

    fun sizeOnPc(items: List<Item>): Long = items.flatMap { it.atts }.distinctBy { it.id }.sumOf { Files.kept(it)?.length() ?: 0L }

    /** Writes the ZIP; returns the files that really went in. */
    fun write(out: File, name: String, items: List<Item>): List<Att> {
        val included = mutableListOf<Att>(); val seen = mutableSetOf<String>(); val used = mutableSetOf<String>()
        val index = StringBuilder("$name\n${items.size} finished items\n\n")
        fun safe(s: String) = s.replace(Regex("[/\\\\:*?\"<>|\\n\\r\\t]"), " ").trim().take(60).ifEmpty { "Untitled" }
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            for ((key, list) in items.groupBy { it.module to it.group }.toSortedMap(compareBy({ it.first }, { it.second }))) {
                index.append("== ${key.first} — ${key.second}\n")
                for (it in list.sortedBy { i -> i.ms }) {
                    val names = mutableListOf<String>()
                    for (a in it.atts) {
                        val f = Files.kept(a)
                        if (f == null) { names += a.name + " (not on this PC)"; continue }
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

    fun free(atts: List<Att>, keep: Set<String>): Long {
        var freed = 0L
        for (a in atts) if (a.id !in keep) Files.kept(a)?.let { freed += it.length(); it.delete() }
        return freed
    }
    fun log(): JSONArray = runCatching { JSONArray(Engine.store.pref("archives", "[]").ifBlank { "[]" }) }.getOrDefault(JSONArray())
    fun addLog(name: String, items: Int, ids: List<String>, bytes: Long) {
        val a = log().put(JSONObject().put("name", name).put("ms", System.currentTimeMillis()).put("items", items).put("bytes", bytes).put("ids", JSONArray(ids)))
        Engine.store.setPref("archives", a.toString())
    }
}

@Composable
fun ArchiveSheet(onClose: () -> Unit) {
    var months by remember { mutableIntStateOf(6) }
    var found by remember { mutableStateOf<Pair<List<PcArchive.Item>, Set<String>>?>(null) }
    var here by remember { mutableStateOf(0L) }
    var working by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<Pair<String, List<Att>>?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(months, tick) {
        found = null; saved = null
        val before = if (months == 0) Long.MAX_VALUE else System.currentTimeMillis() - months * 30L * 86_400_000L
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { val f = PcArchive.collect(before); here = PcArchive.sizeOnPc(f.first); found = f }
    }
    Sheet("Archive finished work", onClose, 760) {
        Text("Photos and PDFs take the space; the records themselves are tiny. Finished work is copied into one archive file (ZIP) that you keep outside iTeam. Only then can its files be removed from this PC. Every record stays in iTeam, and pending work is never touched.",
            color = Look.soft, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        Text("Finished", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp); Spacer(Modifier.height(6.dp))
        Choice(listOf(0 to "Any time", 1 to "1 month+", 3 to "3 months+", 6 to "6 months+", 12 to "1 year+"), months) { months = it }
        Spacer(Modifier.height(14.dp))
        val f = found
        if (f == null) Text("Looking…", color = Look.soft)
        else {
            val all = f.first
            if (all.isEmpty()) Text("Nothing finished in this period. Disposed matters and closed records appear here.", color = Look.soft, fontSize = 13.sp)
            else {
                Text("Finished work found", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                all.groupBy { it.module }.toSortedMap().forEach { (m, l) -> Text("$m — ${l.size} items · ${l.sumOf { it.atts.size }} files", color = Look.ink, fontSize = 13.sp) }
                Text("Their files on this PC: ${PcArchive.bytes(here)}", color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                val s = saved
                ButtonBar {
                    if (s == null) Btn(if (working) "Making the archive…" else "1 · Make the archive file and save it", enabled = !working) {
                        val name = "iTeam archive " + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
                        val ch = javax.swing.JFileChooser().apply { dialogTitle = "Save the archive"; selectedFile = File("$name.zip") }
                        if (ch.showSaveDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                            val out = ch.selectedFile.let { if (it.name.endsWith(".zip", true)) it else File(it.path + ".zip") }
                            working = true
                            bg { try { val inc = PcArchive.write(out, name, all); saved = out.name to inc; Toast.show("Archive saved: ${out.name}") } finally { working = false } }
                        }
                    } else SoftBtn("2 · Remove these files from this PC", color = Look.redText) { confirm = true }
                }
                if (s != null) Text("✓ Saved: ${s.first} (${s.second.size} files)", color = Look.greenText, fontSize = 13.sp)
                Text("Step 2 appears only after the archive file is saved. Keep that file safe: a shared file stays on the server for 45 days only, so after that the archive is the only place to open these files.",
                    color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        val past = remember(tick) { PcArchive.log() }
        if (past.length() > 0) {
            Spacer(Modifier.height(16.dp)); Text("Archives made on this PC", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            for (i in past.length() - 1 downTo 0) { val o = past.optJSONObject(i) ?: continue
                Text("${o.optString("name")} · ${dateText(o.optLong("ms"))} · ${o.optInt("items")} items · ${PcArchive.bytes(o.optLong("bytes"))} freed", color = Look.soft, fontSize = 12.sp) }
        }
    }
    val s = saved; val f = found
    if (confirm && s != null && f != null) Sheet("Remove these files from this PC?", { confirm = false }, 460) {
        Text("They stay in the archive file. The records stay in iTeam, and other people keep their own copies. This can't be undone on this PC.", color = Look.ink, fontSize = 14.sp)
        ButtonBar {
            SoftBtn("Cancel") { confirm = false }
            Btn("Remove", color = Look.red) {
                confirm = false
                bg { val freed = PcArchive.free(s.second, f.second); PcArchive.addLog(s.first, f.first.size, s.second.map { it.id }, freed); Toast.show("Freed ${PcArchive.bytes(freed)}"); tick++ }
            }
        }
    }
}
