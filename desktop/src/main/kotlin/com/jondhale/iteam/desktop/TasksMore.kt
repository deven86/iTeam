package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// The rest of the iPhone's task features on the PC (18 Dec 2026, his list: "add the missing features from iOS"):
// reopen with a reason, repeat, my reminder, follow-ups, templates, links and files, expenses with a budget, reports.

val repeatRules = listOf("none" to "Never", "daily" to "Every day", "weekly" to "Every week", "monthly" to "Every month", "yearly" to "Every year")
private val dayNames = listOf("", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
private fun clockText(min: Int) = String.format("%d:%02d %s", ((min / 60) + 11) % 12 + 1, min % 60, if (min < 720) "AM" else "PM")

fun followUpText(f: JSONObject): String {
    val times = f.optJSONArray("times")?.let { a -> (0 until a.length()).map { clockText(a.optInt(it)) } } ?: emptyList()
    val wd = f.optJSONArray("weekdays")?.let { a -> (0 until a.length()).map { a.optInt(it) } }?.sorted() ?: emptyList()
    val days = when (wd) { listOf(2, 3, 4, 5, 6) -> "Mon–Fri"; (1..7).toList() -> "Every day"; listOf(2, 3, 4, 5, 6, 7) -> "Mon–Sat"; else -> wd.joinToString { dayNames.getOrElse(it) { "" } } }
    val until = f.optDouble("until", 0.0).takeIf { it > 0 }?.let { "until " + day(SwiftDate.toMillis(it)) } ?: "until done"
    return "${times.joinToString()} · $days · $until${if (f.optBoolean("wholeGroup")) " · whole group" else ""}"
}
fun TaskRec.followUp(): JSONObject? = p.optString("followUp").takeIf { it.isNotBlank() && it != "null" }?.let { runCatching { JSONObject(it) }.getOrNull() }

/** Times a day (up to 4), which days, until when, and whether the whole group gets them — same format as the phones. */
@Composable
fun FollowUpSheet(current: JSONObject?, group: Boolean, onClose: () -> Unit, onSave: (JSONObject?) -> Unit) {
    var times by remember { mutableStateOf(current?.optJSONArray("times")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: listOf(600)) }
    var days by remember { mutableStateOf(current?.optJSONArray("weekdays")?.let { a -> (0 until a.length()).map { a.optInt(it) }.toSet() } ?: setOf(2, 3, 4, 5, 6)) }
    var until by remember { mutableStateOf(current?.optDouble("until", 0.0)?.takeIf { it > 0 }?.let { SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date(SwiftDate.toMillis(it))) } ?: "") }
    var whole by remember { mutableStateOf(current?.optBoolean("wholeGroup") ?: false) }
    var newTime by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    Sheet("Follow up on this task", onClose, 520) {
        CardTitle("How many times a day")
        times.sorted().forEach { m -> Row(verticalAlignment = Alignment.CenterVertically) { Text(clockText(m), Modifier.width(120.dp), color = Look.ink); SoftBtn("Remove", color = Look.redText) { times = times - m } } }
        if (times.size < 4) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(newTime, { newTime = it }, "Time like 10:30 or 16:00", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
            SoftBtn("Add a time") { val p = newTime.trim().split(":"); val h = p.getOrNull(0)?.toIntOrNull(); val mi = p.getOrNull(1)?.toIntOrNull() ?: 0
                if (h == null || h !in 0..23 || mi !in 0..59) err = "Write the time like 10:30 (24-hour)." else { times = (times + (h * 60 + mi)).distinct(); newTime = ""; err = "" } }
        }
        Spacer(Modifier.height(12.dp)); CardTitle("Which days")
        Choice((1..7).map { it to dayNames[it] }, -1) { d -> days = if (d in days) days - d else days + d }
        Text(if (days.isEmpty()) "No days picked" else days.sorted().joinToString { dayNames[it] }, color = Look.soft, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp)); CardTitle("Until")
        Field(until, { until = it }, "End date dd-mm-yyyy (empty = until the work is completed)", Modifier.fillMaxWidth())
        if (group) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) { Checkbox(whole, { whole = it }); Text("Follow up with the whole group", color = Look.ink) }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar {
            if (current != null) SoftBtn("Stop follow-ups", color = Look.redText) { onSave(null); onClose() }
            SoftBtn("Cancel") { onClose() }
            Btn("Save", enabled = times.isNotEmpty() && days.isNotEmpty()) {
                val u = parseDay(until)
                if (until.isNotBlank() && u == null) { err = "Write the date like 25-12-2026."; return@Btn }
                val f = JSONObject().put("times", JSONArray(times.sorted())).put("weekdays", JSONArray(days.sorted())).put("wholeGroup", whole)
                u?.let { f.put("until", SwiftDate.from(it)) }
                onSave(f); onClose()
            }
        }
    }
}

/** Saved task templates (on this PC): title, details, priority and steps. */
object TaskTemplates {
    fun all(): List<JSONObject> = runCatching { JSONArray(Engine.store.pref("pc.taskTemplates", "[]")) }.getOrDefault(JSONArray()).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    fun save(name: String, t: TaskRec, steps: List<String>) {
        val list = all().filter { it.optString("name") != name } + JSONObject().put("name", name).put("title", t.title).put("notes", t.p.optString("notes"))
            .put("priority", t.p.optInt("priority", 1)).put("steps", JSONArray(steps))
        Engine.store.setPref("pc.taskTemplates", JSONArray(list).toString())
    }
}

/** Links and files on a task: added by anyone on it, opened by anyone on it. */
@Composable
fun TaskFilesBlock(t: TaskRec, tick: Int) {
    val conv = t.conv ?: return
    val items = remember(tick, t.id) { Engine.store.miscList("tfile").filter { it.p.optString("taskID") == t.id && !it.p.optBoolean("deleted") } }
    var link by remember(t.id) { mutableStateOf("") }
    Spacer(Modifier.height(16.dp))
    CardTitle("Attachments (${items.size})")
    items.forEach { f ->
        val isLink = f.p.optString("kind") == "link"
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(Look.t.card).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (isLink) "🔗" else "📄", fontSize = 16.sp); Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f).androidxClick {
                if (isLink) runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(f.p.optString("url"))) }
                else f.p.optJSONObject("attachment")?.let { Files.open(Att.from(it)) }
            }) {
                Text(f.p.optString("title"), color = Look.accText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Engine.store.name(f.by) + " · " + day(f.created), color = Look.soft, fontSize = 11.sp)
            }
            SoftBtn("Remove", color = Look.redText) { bg { Engine.sync.send(conv, ev("taskFile", JSONObject(f.p.toString()).put("deleted", true))) } }
        }
    }
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        SoftBtn("📎 Attach files") {
            val files = Files.pick("Attach files to “${t.title}”")
            if (files.isNotEmpty()) { Toast.show("Uploading ${files.size} file${if (files.size == 1) "" else "s"}…")
                bg { files.forEach { f -> val p = Files.prepare(f); Engine.sync.taskFileAdd(t.id, conv, p.att, mapOf(p.blob)) }; Toast.show("Attached") } }
        }
        Spacer(Modifier.width(8.dp))
        Field(link, { link = it }, "https://… (add a link)", Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        SoftBtn("Add link", enabled = link.startsWith("http")) { val u = link.trim(); link = ""; bg { Engine.sync.taskLinkAdd(t.id, conv, u, u.removePrefix("https://").removePrefix("http://").take(60)) } }
    }
}

/** Money spent on the task (court fee, taxi…) against an approved budget. */
@Composable
fun TaskExpensesBlock(t: TaskRec, tick: Int) {
    val conv = t.conv ?: return
    val items = remember(tick, t.id) { Engine.store.miscList("exp").filter { it.p.optString("taskID") == t.id && !it.p.optBoolean("deleted") }.sortedByDescending { it.p.optDouble("date", 0.0) } }
    var adding by remember(t.id) { mutableStateOf(false) }
    val spent = items.sumOf { it.p.optDouble("amount", 0.0) }
    // Budget = approved budget requests on this task (same as the iPhone).
    val budget = remember(tick, t.id) { Engine.store.miscList("appr").filter { it.p.optString("taskID") == t.id }.sumOf { ap ->
        val d = ap.p.optJSONObject("decisions") ?: JSONObject(); val who = ap.p.optJSONArray("approvers")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        if (who.isNotEmpty() && who.all { d.optJSONObject(it)?.optBoolean("approved") == true })
            who.mapNotNull { d.optJSONObject(it)?.optDouble("amount")?.takeIf { v -> !v.isNaN() } }.minOrNull() ?: ap.p.optDouble("amount", 0.0) else 0.0 } }
    var askBudget by remember(t.id) { mutableStateOf(false) }
    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        CardTitle("Expenses · spent ${inr(spent)}" + if (budget > 0) " of ${inr(budget)} budget" else "")
        Spacer(Modifier.weight(1f))
        if (t.createdBy != Engine.store.me) { SoftBtn("Ask for budget") { askBudget = true }; Spacer(Modifier.width(8.dp)) }
        SoftBtn("Add expense") { adding = true }
    }
    if (budget > 0) {
        val f = (spent / budget).toFloat().coerceIn(0f, 1f)
        Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Look.accTint)) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(if (spent > budget) Look.red else Look.acc)) }
    }
    items.forEach { e -> Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(e.p.optString("title"), Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
        Text(e.p.optString("category") + " · " + Engine.store.name(e.p.optString("paidBy", e.by)), color = Look.soft, fontSize = 12.sp); Spacer(Modifier.width(10.dp))
        Text(inr(e.p.optDouble("amount", 0.0)), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    } }
    if (askBudget) {
        var amount by remember { mutableStateOf("") }; var why by remember { mutableStateOf("") }
        Sheet("Ask for a budget", { askBudget = false }, 460) {
            Text("${Engine.store.name(t.createdBy)} gets an approval request. Once approved, it shows here as the budget.", color = Look.soft, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Field(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, "Amount (₹)", Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp))
            Field(why, { why = it }, "What is it for?", Modifier.fillMaxWidth())
            ButtonBar { SoftBtn("Cancel") { askBudget = false }
                Btn("Send request", enabled = (amount.toDoubleOrNull() ?: 0.0) > 0) { val a = amount.toDouble(); val w = why.trim()
                    bg { Engine.sync.askApproval(conv, "Budget for “${t.title}”", w, a, listOf(t.createdBy), t.id) }; Toast.show("Budget request sent"); askBudget = false } }
        }
    }
    if (adding) {
        var title by remember { mutableStateOf("") }; var amount by remember { mutableStateOf("") }; var cat by remember { mutableStateOf("Travel") }
        Sheet("Add expense", { adding = false }, 480) {
            Field(title, { title = it }, "What was it for? (e.g. Court fee, Taxi)", Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp))
            Field(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, "Amount (₹)", Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp))
            Choice(listOf("Travel", "Food", "Fees", "Material", "Printing", "Other").map { it to it }, cat) { cat = it }
            ButtonBar { SoftBtn("Cancel") { adding = false }
                Btn("Save", enabled = title.isNotBlank() && (amount.toDoubleOrNull() ?: 0.0) > 0) {
                    val a = amount.toDouble(); val tt = title.trim(); val c = cat
                    bg { Engine.sync.expenseSave(t.id, conv, tt, a, c) }; adding = false } }
        }
    }
}

/** Reports (Business Tasks Pro): period, chat, summary, by person with on time / late / overdue, PDF and Excel CSV. */
@Composable
fun TaskReportsSheet(onClose: () -> Unit) {
    val all = remember { Engine.store.taskList() }
    var period by remember { mutableStateOf("month") }
    var chat by remember { mutableStateOf("all") }
    val now = System.currentTimeMillis()
    val from = when (period) { "week" -> now - 7 * 86_400_000L; "month" -> now - 30 * 86_400_000L; "quarter" -> now - 91 * 86_400_000L; else -> 0L }
    val created = { t: TaskRec -> t.p.optDouble("createdAt", 0.0).takeIf { it > 0 }?.let { SwiftDate.toMillis(it) } ?: t.updated }
    val doneAt = { t: TaskRec -> t.p.optDouble("completedAt", 0.0).takeIf { it > 0 }?.let { SwiftDate.toMillis(it) } }
    val chats = all.mapNotNull { it.conv }.distinct().mapNotNull { Engine.store.conv(it) }
    val list = all.filter { (chat == "all" || it.conv == chat) && (created(it) >= from || (doneAt(it) ?: 0) >= from) }
    data class Row4(val name: String, var done: Int = 0, var open: Int = 0, var onTime: Int = 0, var late: Int = 0, var overdue: Int = 0)
    val people = HashMap<String, Row4>()
    list.forEach { t -> (t.assignees.ifEmpty { listOf(t.createdBy) }).forEach { u -> val r = people.getOrPut(u) { Row4(Engine.store.name(u)) }
        if (t.status == "done") { r.done++; val d = doneAt(t); val due = t.due; if (due != null && d != null && d > due + 86_400_000L) r.late++ else r.onTime++ }
        else { r.open++; if ((t.due ?: Long.MAX_VALUE) < now) r.overdue++ } } }
    val rows = people.values.sortedByDescending { it.done }
    Sheet("Task reports", onClose, 760) {
        Text("Period", color = Look.soft, fontSize = 12.sp)
        Choice(listOf("week" to "This week", "month" to "Last 30 days", "quarter" to "Last 3 months", "all" to "All time"), period) { period = it }
        Spacer(Modifier.height(8.dp)); Text("Chat", color = Look.soft, fontSize = 12.sp)
        Choice(listOf("all" to "All chats") + chats.map { it.id to chatTitle(it) }, chat) { chat = it }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Tasks", "${list.size}", Look.accText, Modifier.weight(1f)); StatTile("Done", "${list.count { it.status == "done" }}", Look.green, Modifier.weight(1f))
            StatTile("Open", "${list.count { it.status != "done" }}", Look.orange, Modifier.weight(1f)); StatTile("Overdue", "${list.count { it.status != "done" && (it.due ?: Long.MAX_VALUE) < now }}", Look.red, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp)); CardTitle("By person")
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) { listOf("Person" to 2f, "Done" to 1f, "Open" to 1f, "On time" to 1f, "Late" to 1f, "Overdue" to 1f).forEach { (h, w) ->
            Text(h, Modifier.weight(w), color = Look.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold) } }
        if (rows.isEmpty()) Text("No tasks in this period.", color = Look.soft, fontSize = 13.sp)
        rows.forEach { r -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(r.name, Modifier.weight(2f), color = Look.ink, fontSize = 13.sp); listOf(r.done, r.open, r.onTime, r.late, r.overdue).forEachIndexed { i, v ->
                Text("$v", Modifier.weight(1f), color = when (i) { 0, 2 -> Look.greenText; 3, 4 -> if (v > 0) Look.redText else Look.ink; else -> Look.ink }, fontSize = 13.sp) } } }
        ButtonBar {
            SoftBtn("Close") { onClose() }
            SoftBtn("Excel (CSV)") {
                val csv = (listOf("Task,Chat,Status,Priority,Due,Done on,For") + list.map { t -> listOf(t.title, chatOf2(t), t.status, t.p.optInt("priority", 1).toString(),
                    t.due?.let { day(it) } ?: "", doneAt(t)?.let { day(it) } ?: "", t.assignees.joinToString("; ") { Engine.store.name(it) }).joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" } }).joinToString("\r\n")
                val f = java.io.File(java.io.File(Pc.dataDir, "Exports").apply { mkdirs() }, "Tasks report ${SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(java.util.Date())}.csv").apply { writeText("\uFEFF" + csv) }
                runCatching { java.awt.Desktop.getDesktop().open(f) }; Toast.show("CSV saved: ${f.name}")
            }
            Btn("Export report (PDF)") {
                val tables = listOf(PdfTable("By person", listOf("Person", "Done", "Open", "On time", "Late", "Overdue"), rows.map { listOf(it.name, "${it.done}", "${it.open}", "${it.onTime}", "${it.late}", "${it.overdue}") },
                    listOf(3f, 1f, 1f, 1f, 1f, 1f)),
                    PdfTable("Tasks", listOf("Task", "Chat", "Status", "Due"), list.sortedBy { it.due ?: Long.MAX_VALUE }.map { listOf(it.title, chatOf2(it), statusWord(it.status), it.due?.let { d -> day(d) } ?: "—") },
                        listOf(4f, 2.5f, 1.4f, 1.6f), statusColumn = 2))
                val charts = listOf(ChartData(ChartData.Kind.PIE, "Open vs done", listOf("Open", "Done"), listOf(list.count { it.status != "done" }.toDouble(), list.count { it.status == "done" }.toDouble())),
                    ChartData(ChartData.Kind.BAR, "Done by person", rows.take(8).map { it.name.substringBefore(' ') }, rows.take(8).map { it.done.toDouble() }))
                val label = when (period) { "week" -> "this week"; "month" -> "last 30 days"; "quarter" -> "last 3 months"; else -> "all time" }
                bg { val f = PdfMaker.make("Tasks", "Tasks report — $label", emptyList(), charts, AColorOf(Look.acc), qr = "iteam://open/tasks", tables = tables); Toast.show("PDF saved: ${f.name}") }
            }
        }
    }
}

fun statusWord(s: String) = when (s) { "done" -> "Done"; "inProgress" -> "In progress"; else -> "To do" }
fun chatOf2(t: TaskRec) = t.conv?.let { Engine.store.conv(it) }?.let { chatTitle(it) } ?: "Notes to self"
