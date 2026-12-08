package com.jondhale.iteam

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * "My Dashboard" (same as the iPhone): the person builds dashboards from cards — numbers, lists and charts
 * (pie, donut, bar, line, area, spider/radar, gauge, calendar heat map) — and can pin it to the bottom bar.
 * Worked out from what is on this phone; company cards only for companies the person owns or runs as an admin.
 */
data class DashCard(var id: String = newID(), var source: String = "approvals", var style: String = "number",
                    var period: String = "month", var company: String = "", var size: String = "wide") {
    fun json() = JSONObject().put("id", id).put("source", source).put("style", style).put("period", period).put("company", company).put("size", size)
    companion object {
        fun of(o: JSONObject) = DashCard(o.optString("id", newID()), o.optString("source", "approvals"), o.optString("style", "number"),
            o.optString("period", "month"), o.optString("company"), o.optString("size", "wide"))
    }
}
data class Dash(var id: String = newID(), var name: String = "My dashboard", val cards: MutableList<DashCard> = mutableListOf())

data class DashSource(val id: String, val title: String, val styles: List<String>, val company: Boolean)
val dashSources = listOf(
    DashSource("approvals", "Approvals waiting on me", listOf("number", "list"), false),
    DashSource("today", "Today's meetings & tasks", listOf("list", "number"), false),
    DashSource("attToday", "Attendance today", listOf("donut", "pie", "bar", "number"), true),
    DashSource("attTrend", "People present per day", listOf("line", "area", "bar"), true),
    DashSource("attHeat", "Attendance calendar", listOf("heatmap"), true),
    DashSource("teamRadar", "Team performance (spider)", listOf("radar"), true),
    DashSource("myHours", "My working hours", listOf("gauge", "number"), true),
    DashSource("tasks", "My tasks by status", listOf("donut", "pie", "bar", "number"), false),
    DashSource("tasksDone", "Tasks finished per day", listOf("bar", "line", "area"), false),
    DashSource("finance", "Money in vs out", listOf("bar", "line"), true),
    DashSource("finCats", "Spending by category", listOf("donut", "pie", "bar"), true),
    DashSource("due", "Money due & waiting", listOf("number", "list"), true),
    DashSource("stock", "Requirements by stage", listOf("bar", "donut", "pie"), true),
    DashSource("crm", "Leads by stage", listOf("bar", "donut", "pie"), true),
)
fun dashSource(id: String) = dashSources.firstOrNull { it.id == id } ?: dashSources[0]
fun dashStyleTitle(s: String) = mapOf("number" to "Number", "list" to "List", "pie" to "Pie", "donut" to "Donut", "bar" to "Bar", "line" to "Line",
    "area" to "Area", "radar" to "Spider", "gauge" to "Gauge", "heatmap" to "Calendar heat map")[s] ?: s

sealed class DashValue {
    data class Number(val big: String, val small: String) : DashValue()
    data class Parts(val parts: List<Pair<String, Double>>) : DashValue()
    data class Lines(val rows: List<String>) : DashValue()
    data class Radar(val axes: List<String>, val rows: List<Pair<String, List<Double>>>) : DashValue()
    data class Gauge(val f: Float, val text: String) : DashValue()
    data class Heat(val days: List<Pair<Long, Double>>) : DashValue()
}

object DashStore {
    fun load(store: Store): MutableList<Dash> {
        val a = runCatching { JSONArray(store.pref("dash.v1", "")) }.getOrNull()
        val out = mutableListOf<Dash>()
        if (a != null) for (i in 0 until a.length()) { val o = a.getJSONObject(i)
            out += Dash(o.optString("id"), o.optString("name"), (0 until (o.optJSONArray("cards")?.length() ?: 0)).map { DashCard.of(o.getJSONArray("cards").getJSONObject(it)) }.toMutableList()) }
        if (out.isEmpty()) out += Dash(name = "My dashboard", cards = mutableListOf(DashCard(source = "approvals", style = "number", size = "small"),
            DashCard(source = "tasks", style = "donut", size = "small"), DashCard(source = "today", style = "list")))
        return out
    }
    fun save(store: Store, list: List<Dash>) = store.setPref("dash.v1", JSONArray(list.map { d ->
        JSONObject().put("id", d.id).put("name", d.name).put("cards", JSONArray(d.cards.map { it.json() })) }).toString())
}

object DashData {
    private const val DAY = 86_400_000L
    private fun startOfDay(ms: Long) = AttData.date(AttData.key(ms))
    fun range(period: String): Pair<Long, Long> {
        val now = System.currentTimeMillis(); val today = startOfDay(now)
        val a = when (period) { "week" -> today - 6 * DAY; "quarter" -> today - 91 * DAY; "year" -> today - 365 * DAY; else -> today - 29 * DAY }
        return a to now
    }
    fun days(period: String): List<Long> { val (a, b) = range(period); return generateSequence(a) { it + DAY }.takeWhile { it <= b }.take(400).toList() }

    fun companies(app: AppState): List<Rec> = app.store.attList().filter { it.ak == "company" && !it.deleted && isStaff(it.d, app.store.me) && !it.d.optBoolean("archived") }
        .sortedBy { it.d.optString("name") }

    fun value(app: AppState, card: DashCard): DashValue = runCatching { compute(app, card) }.getOrElse { DashValue.Number("—", "") }

    private fun compute(app: AppState, card: DashCard): DashValue {
        val me = app.store.me
        val (from, _) = range(card.period)
        when (card.source) {
            "approvals" -> {
                val items = app.sync.inbox().first
                if (card.style == "list") return DashValue.Lines(items.take(6).map { "${it.module}: ${it.title}" })
                val late = items.count { it.waitingDays >= 1 }
                return DashValue.Number("${items.size}", if (late > 0) "$late waiting over a day" else "waiting on you")
            }
            "today" -> {
                val a = startOfDay(System.currentTimeMillis()); val b = a + DAY
                val meets = app.store.miscList("meet").filter { !it.deleted && it.s("status") != "cancelled" }
                    .filter { SwiftDate.toMillis(it.p.optDouble("start")) in a until b }.sortedBy { it.p.optDouble("start") }
                val tasks = app.store.taskList().filter { it.status != "done" && me in it.assignees && (it.due ?: Long.MAX_VALUE) < b }
                if (card.style == "number") return DashValue.Number("${meets.size + tasks.size}", "${meets.size} meetings · ${tasks.size} tasks due")
                return DashValue.Lines(meets.map { "📅 " + time(SwiftDate.toMillis(it.p.optDouble("start"))) + " " + it.s("title") } + tasks.take(8).map { "☑️ " + it.title })
            }
            "tasks" -> {
                val mine = app.store.taskList().filter { me in it.assignees || it.createdBy == me }
                val now = System.currentTimeMillis()
                val overdue = mine.count { it.status != "done" && (it.due ?: Long.MAX_VALUE) < now }
                val open = mine.count { it.status == "open" } - overdue
                val prog = mine.count { it.status == "inProgress" }
                val done = mine.count { it.status == "done" && (it.p.optDoubleOrNull("completedAt")?.let { SwiftDate.toMillis(it) } ?: 0L) >= from }
                if (card.style == "number") return DashValue.Number("${maxOf(0, open) + prog + overdue}", "open · $overdue overdue · $done done")
                return DashValue.Parts(listOf("To do" to maxOf(0, open).toDouble(), "In progress" to prog.toDouble(), "Overdue" to overdue.toDouble(), "Done" to done.toDouble()))
            }
            "tasksDone" -> {
                val done = app.store.taskList().filter { it.status == "done" && (it.p.optString("completedBy") == me || it.doneBy.containsKey(me)) }
                    .mapNotNull { it.p.optDoubleOrNull("completedAt")?.let { d -> SwiftDate.toMillis(d) } }.filter { it >= from }
                return DashValue.Parts(bucket(done, card.period))
            }
            "finance", "finCats", "due" -> {
                val book = card.company.ifEmpty { "personal" }
                val all = app.store.finList().filter { !it.deleted && it.s("book") == book }
                return when (card.source) {
                    "due" -> { val due = all.filter { it.status == "due" || it.status == "pending" }.sortedBy { it.finDate }
                        if (card.style == "list") DashValue.Lines(due.take(6).map { dateText(it.finDate) + " · " + it.d.optString("title").ifEmpty { it.s("category") } + " · " + money(it.amount) })
                        else DashValue.Number(money(due.sumOf { it.amount }), "${due.size} due or waiting approval") }
                    "finCats" -> DashValue.Parts(all.filter { it.status == "paid" && it.s("direction") == "out" && it.finDate >= from }
                        .groupBy { it.s("category").ifEmpty { "Other" } }.mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }.take(8))
                    else -> { val paid = all.filter { it.status == "paid" && it.finDate >= from }
                        DashValue.Parts(listOf("Money in" to paid.filter { it.s("direction") == "in" }.sumOf { it.amount }, "Money out" to paid.filter { it.s("direction") == "out" }.sumOf { it.amount })) }
                }
            }
            "stock" -> {
                val reqs = app.store.buildList().filter { it.bkind == "req" && !it.deleted && ReqFlow.isOpen(it) && (card.company.isEmpty() || it.companyID == card.company) }
                return DashValue.Parts(ReqFlow.stages.map { s -> s to reqs.count { it.status == s }.toDouble() })
            }
            "crm" -> {
                val leads = app.store.miscList("crml").filter { !it.deleted && !it.p.optBoolean("clientCopy") }
                return DashValue.Parts(leads.groupBy { it.s("stage").ifEmpty { "new" } }.map { (k, v) -> k.replaceFirstChar { it.uppercase() } to v.size.toDouble() })
            }
            else -> return attendance(app, card)
        }
    }

    private fun attendance(app: AppState, card: DashCard): DashValue {
        val comp = (if (card.company.isEmpty()) companies(app).firstOrNull() else app.store.attRec(card.company)) ?: return DashValue.Number("—", "Set up a company in Attendance")
        val c = comp.d; val me = app.store.me
        val all = app.store.attList().filter { it.s("companyID") == comp.id && !it.deleted }
        val members = all.filter { it.ak == "member" && it.d.optBoolean("active", true) && !it.isVisiting }
        val entries = all.filter { it.ak == "entry" }.associateBy { it.s("memberID") + "|" + it.s("day") }
        val leaves = all.filter { it.ak == "leave" }; val holidays = all.filter { it.ak == "holiday" }
        fun st(m: Rec, day: Long) = attStatus(m, c, day, entries[m.id + "|" + AttData.key(day)], leaves, holidays)
        val present = setOf("present", "grace", "late", "halfday")
        when (card.source) {
            "attToday" -> {
                val now = System.currentTimeMillis()
                val g = members.groupingBy { when (st(it, now)) { "present", "grace" -> "Present"; "late", "halfday" -> "Late"; "leave", "unpaid" -> "On leave"; "absent" -> "Absent"; "holiday", "off" -> "Off"; else -> "Not in yet" } }.eachCount()
                if (card.style == "number") return DashValue.Number("${(g["Present"] ?: 0) + (g["Late"] ?: 0)} / ${members.size}", "present today · ${g["Late"] ?: 0} late")
                return DashValue.Parts(listOf("Present", "Late", "On leave", "Absent", "Not in yet", "Off").mapNotNull { k -> g[k]?.let { k to it.toDouble() } })
            }
            "attTrend", "attHeat" -> {
                val ds = days(card.period).let { if (card.source == "attHeat") it.takeLast(42) else it }
                val rows = ds.map { d -> d to members.count { st(it, d) in present }.toDouble() }
                return if (card.source == "attHeat") DashValue.Heat(rows) else DashValue.Parts(rows.map { dateText(it.first).substringBeforeLast(" ") to it.second })
            }
            "myHours" -> {
                val m = members.firstOrNull { it.d.optString("userID") == me } ?: return DashValue.Number("—", "You're not on this company's list")
                val mins = days("week").sumOf { d -> entries[m.id + "|" + AttData.key(d)]?.let { attWorked(it.d) } ?: 0 }
                val h = mins / 60.0
                return if (card.style == "number") DashValue.Number(String.format(java.util.Locale.US, "%.1f h", h), "worked in the last 7 days")
                else DashValue.Gauge((h / 48).toFloat().coerceIn(0f, 1f), String.format(java.util.Locale.US, "%.0f of 48 h", h))
            }
            else -> {
                val ds = days(card.period); val (from, _) = range(card.period)
                val tasks = app.store.taskList().filter { it.status == "done" }
                val roster = all.filter { it.ak == "roster" && it.status == "done" && AttData.date(it.s("day")) >= from }
                val raw = members.take(6).map { m ->
                    val sts = ds.map { st(m, it) }
                    val pres = sts.count { it in setOf("present", "grace", "late") }; val half = sts.count { it == "halfday" }
                    val working = pres + half + sts.count { it in setOf("absent", "leave", "unpaid") }
                    val u = m.d.optString("userID")
                    val t = tasks.count { u.isNotEmpty() && (it.p.optString("completedBy") == u || it.doneBy.containsKey(u)) && (it.p.optDoubleOrNull("completedAt")?.let { SwiftDate.toMillis(it) } ?: 0L) >= from }
                    val r = roster.count { it.s("memberID") == m.id }
                    val mins = ds.sumOf { d -> entries[m.id + "|" + AttData.key(d)]?.let { attWorked(it.d) } ?: 0 }
                    m.memberName.ifEmpty { app.store.name(u) } to listOf(if (working > 0) (pres + half).toDouble() / working else 0.0,
                        if (pres > 0) (pres - sts.count { it == "late" }).toDouble() / pres else 0.0, t.toDouble(), r.toDouble(), mins.toDouble())
                }
                val rows = raw.map { (n, v) -> n to v.mapIndexed { k, x -> if (k < 2) x else { val mx = raw.maxOf { it.second[k] }; if (mx > 0) x / mx else 0.0 } } }
                return DashValue.Radar(listOf("Attendance", "On time", "Tasks", "Roster", "Hours"), rows)
            }
        }
    }

    private fun bucket(dates: List<Long>, period: String): List<Pair<String, Double>> {
        if (period == "quarter" || period == "year") {
            val (a, _) = range(period)
            val cal = Calendar.getInstance().apply { timeInMillis = a; set(Calendar.DAY_OF_MONTH, 1) }
            val out = mutableListOf<Pair<String, Double>>()
            while (cal.timeInMillis <= System.currentTimeMillis()) {
                val s = cal.timeInMillis; cal.add(Calendar.MONTH, 1); val e = cal.timeInMillis
                out += java.text.SimpleDateFormat("MMM", java.util.Locale.getDefault()).format(java.util.Date(s)) to dates.count { it in s until e }.toDouble()
            }
            return out
        }
        return days(period).map { d -> dateText(d).substringBeforeLast(" ") to dates.count { it in d until d + DAY }.toDouble() }
    }
}

// MARK: - Screens

@Composable
fun DashboardScreen(app: AppState, onBack: (() -> Unit)?) {
    val dashes = remember { mutableStateListOf<Dash>().apply { addAll(DashStore.load(app.store)) } }
    var currentID by remember { mutableStateOf(app.store.pref("dash.current")) }
    val idx = dashes.indexOfFirst { it.id == currentID }.let { if (it < 0) 0 else it }
    val dash = dashes[idx]
    var editing by remember { mutableStateOf<DashCard?>(null) }
    var adding by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<String?>(null) }
    var arrange by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    fun save() { DashStore.save(app.store, dashes.toList()); app.changed() }
    Scaffold(topBar = {
        PremiumTopBar(dash.name, onBack, actions = {
            TextButton({ arrange = !arrange }) { Text(tr(if (arrange) "Done" else "Arrange")) }
            IconButton({ scope.launch { runCatching { exportDash(ctx, app, dash) } } }) { Icon(Icons.Default.PictureAsPdf, tr("Export dashboard (PDF)")) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Default.Dashboard, tr("Dashboards")) }
                DropdownMenu(menu, { menu = false }) {
                    dashes.forEach { d -> DropdownMenuItem({ Text((if (d.id == dash.id) "✓ " else "") + d.name) }, { currentID = d.id; app.store.setPref("dash.current", d.id); menu = false }) }
                    HorizontalDivider()
                    DropdownMenuItem({ Text(tr("New dashboard")) }, { val d = Dash(name = "Dashboard ${dashes.size + 1}"); dashes.add(d); currentID = d.id; app.store.setPref("dash.current", d.id); save(); menu = false })
                    DropdownMenuItem({ Text(tr("Rename")) }, { rename = dash.name; menu = false })
                    if (dashes.size > 1) DropdownMenuItem({ Text(tr("Delete this dashboard"), color = MaterialTheme.colorScheme.error) }, { dashes.removeAt(idx); currentID = dashes.first().id; save(); menu = false })
                }
            }
        })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (dash.cards.isEmpty()) item { Text(tr("Add cards: approvals, attendance, tasks, money, stock, leads — as numbers, lists or charts (pie, bar, line, spider…)."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            itemsIndexed(dash.cards, key = { _, c -> c.id }) { i, c ->
                Box(Modifier.clickable(enabled = !arrange) { editing = c }) {
                    DashCardView(app, c)
                    if (arrange) Row(Modifier.align(Alignment.TopEnd)) {
                        IconButton({ if (i > 0) { dash.cards.add(i - 1, dash.cards.removeAt(i)); save() } }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, "Up") }
                        IconButton({ if (i < dash.cards.size - 1) { dash.cards.add(i + 1, dash.cards.removeAt(i)); save() } }, enabled = i < dash.cards.size - 1) { Icon(Icons.Default.KeyboardArrowDown, "Down") }
                        IconButton({ dash.cards.removeAt(i); save() }) { Icon(Icons.Default.Delete, "Remove") }
                    }
                }
            }
            item { OutlinedButton({ adding = true }, Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text(tr("Add a card")) } }
        }
    }
    if (adding) DashCardEditor(app, DashCard(), onDelete = null, onClose = { adding = false }) { dash.cards.add(it); save() }
    editing?.let { c -> DashCardEditor(app, c.copy(), onDelete = { dash.cards.removeAll { it.id == c.id }; save() }, onClose = { editing = null }) { n ->
        val i = dash.cards.indexOfFirst { it.id == n.id }; if (i >= 0) dash.cards[i] = n; save() } }
    rename?.let { r ->
        var t by remember { mutableStateOf(r) }
        AlertDialog(onDismissRequest = { rename = null }, title = { Text(tr("Rename dashboard")) }, text = { OutlinedTextField(t, { t = it }, singleLine = true) },
            confirmButton = { TextButton({ if (t.isNotBlank()) { dashes[idx] = dashes[idx].copy(name = t.trim()); save() }; rename = null }) { Text(tr("Save")) } },
            dismissButton = { TextButton({ rename = null }) { Text(tr("Cancel")) } })
    }
}

/** Dashboard as a PDF (numbers, lists, tables; pie / bar / line charts drawn on the first page). */
private fun exportDash(ctx: android.content.Context, app: AppState, dash: Dash) {
    val lines = mutableListOf<String>(); val charts = mutableListOf<Chart>()
    for (c in dash.cards) {
        val src = dashSource(c.source)
        lines += "## " + src.title
        when (val v = DashData.value(app, c)) {
            is DashValue.Number -> lines += v.big + "  " + v.small
            is DashValue.Lines -> lines += v.rows.map { "• $it" }
            is DashValue.Parts -> { lines += v.parts.joinToString(" · ") { "${it.first}: ${fmtQty(it.second)}" }
                charts += Chart(if (c.style in listOf("pie", "donut")) Chart.Kind.PIE else if (c.style in listOf("line", "area")) Chart.Kind.LINE else Chart.Kind.BAR, src.title, v.parts.map { it.first }, v.parts.map { it.second }) }
            is DashValue.Radar -> lines += v.rows.map { (n, vals) -> "$n: " + v.axes.zip(vals).joinToString(" · ") { "${it.first} ${(it.second * 100).toInt()}%" } }
            is DashValue.Gauge -> lines += v.text
            is DashValue.Heat -> lines += v.days.takeLast(14).joinToString(" · ") { dateText(it.first).substringBeforeLast(" ") + ": " + it.second.toInt() }
        }
    }
    Reports.share(ctx, "My Dashboard", dash.name, lines, listOf(0xFF5B5BF7, 0xFF00B4D8), charts.filter { it.usable })
}

private val dashPalette = listOf(0xFF5B8DEF, 0xFFF0567A, 0xFF34C759, 0xFFFF9500, 0xFFAF52DE, 0xFF30B0C7, 0xFFFFCC00, 0xFFFF3B30, 0xFF8E8E93, 0xFF5856D6).map { Color(it) }

@Composable
fun DashCardView(app: AppState, card: DashCard) {
    val src = dashSource(card.source)
    val v = remember(app.tick, card) { DashData.value(app, card) }
    val h = when (card.size) { "small" -> 120.dp; "large" -> 260.dp; else -> 180.dp }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(src.title), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
                if (src.company && card.company.isNotEmpty()) Text(app.store.attRec(card.company)?.d?.optString("name").orEmpty(), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            when (v) {
                is DashValue.Number -> { Text(v.big, fontSize = 32.sp, fontWeight = FontWeight.Bold); Text(v.small, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                is DashValue.Lines -> if (v.rows.isEmpty()) Text(tr("Nothing here"), fontSize = 12.sp) else v.rows.forEach { Text(it, fontSize = 13.sp, maxLines = 1) }
                is DashValue.Parts -> PartsChart(card.style, v.parts, h)
                is DashValue.Radar -> RadarView(v, h)
                is DashValue.Gauge -> GaugeView(v, h)
                is DashValue.Heat -> HeatView(v)
            }
        }
    }
}

@Composable
private fun PartsChart(style: String, parts: List<Pair<String, Double>>, h: androidx.compose.ui.unit.Dp) {
    if (parts.isEmpty() || parts.all { it.second == 0.0 }) { Text(tr("No data for this period yet"), fontSize = 12.sp); return }
    val kind = when (style) { "pie", "donut" -> Chart.Kind.PIE; "line", "area" -> Chart.Kind.LINE; else -> Chart.Kind.BAR }
    val surface = MaterialTheme.colorScheme.surface
    Canvas(Modifier.fillMaxWidth().height(h)) {
        drawIntoCanvas { cv -> Charts.draw(cv.nativeCanvas, Chart(kind, "", parts.map { it.first }, parts.map { it.second }), RectF(0f, -18f, size.width, size.height)) }
        if (style == "donut") {
            // Hole in the middle of the pie (the pie sits in the left part of the card).
            val r = minOf(size.height - 20f, size.width * 0.45f) * 0.28f
            drawCircle(surface, radius = r, center = Offset(10f + minOf(size.height - 20f, size.width * 0.45f) / 2, 8f + (size.height - 20f) / 2))
        }
    }
}

@Composable
private fun RadarView(v: DashValue.Radar, h: androidx.compose.ui.unit.Dp) {
    if (v.rows.isEmpty()) { Text(tr("Add people in Attendance to compare them"), fontSize = 12.sp); return }
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column {
        Canvas(Modifier.fillMaxWidth().height(h)) {
            val c = Offset(size.width / 2, size.height / 2); val r = minOf(size.width, size.height) / 2 - 24f
            val n = v.axes.size
            fun pt(i: Int, x: Double): Offset { val a = -Math.PI / 2 + 2 * Math.PI * i / n; return Offset(c.x + (cos(a) * x * r).toFloat(), c.y + (sin(a) * x * r).toFloat()) }
            for (ring in 1..4) { val p = Path(); for (i in 0 until n) { val q = pt(i, ring / 4.0); if (i == 0) p.moveTo(q.x, q.y) else p.lineTo(q.x, q.y) }; p.close(); drawPath(p, grid, style = Stroke(1f)) }
            for (i in 0 until n) drawLine(grid, c, pt(i, 1.0))
            val label = android.graphics.Paint().apply { isAntiAlias = true; textSize = 24f; color = android.graphics.Color.GRAY; textAlign = android.graphics.Paint.Align.CENTER }
            for (i in 0 until n) { val q = pt(i, 1.18); drawIntoCanvas { it.nativeCanvas.drawText(v.axes[i], q.x, q.y + 8f, label) } }
            v.rows.forEachIndexed { k, row ->
                val p = Path(); row.second.forEachIndexed { i, x -> val q = pt(i, x.coerceIn(0.0, 1.0)); if (i == 0) p.moveTo(q.x, q.y) else p.lineTo(q.x, q.y) }; p.close()
                val col = dashPalette[k % dashPalette.size]
                drawPath(p, col.copy(alpha = 0.18f)); drawPath(p, col, style = Stroke(4f))
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            v.rows.forEachIndexed { k, row -> Text("● " + row.first, color = dashPalette[k % dashPalette.size], fontSize = 11.sp, modifier = Modifier.padding(end = 10.dp)) }
        }
    }
}

@Composable
private fun GaugeView(v: DashValue.Gauge, h: androidx.compose.ui.unit.Dp) {
    val track = MaterialTheme.colorScheme.surfaceVariant; val fill = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth().height(minOf(h, 160.dp)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(minOf(h, 160.dp) - 20.dp)) {
            drawArc(track, 135f, 270f, false, style = Stroke(22f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            drawArc(fill, 135f, 270f * v.f, false, style = Stroke(22f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        Text(v.text, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun HeatView(v: DashValue.Heat) {
    val mx = (v.days.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        v.days.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { (d, x) ->
                    Box(Modifier.weight(1f).height(18.dp).background(Color(0xFF34C759).copy(alpha = if (x == 0.0) 0.08f else (0.2 + 0.8 * x / mx).toFloat()), RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center) { Text(dateText(d).substringBefore(" "), fontSize = 8.sp) }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DashCardEditor(app: AppState, start: DashCard, onDelete: (() -> Unit)?, onClose: () -> Unit, onSave: (DashCard) -> Unit) {
    var card by remember { mutableStateOf(start) }
    val src = dashSource(card.source)
    val comps = remember { DashData.companies(app) }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr(if (onDelete == null) "Add a card" else "Edit card")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(tr("What to show"), fontWeight = FontWeight.Bold)
            FlowRow { dashSources.forEach { s -> FilterChip(card.source == s.id, { card = card.copy(source = s.id, style = if (card.style in s.styles) card.style else s.styles[0]) }, { Text(tr(s.title)) }, Modifier.padding(end = 4.dp)) } }
            Text(tr("Show as"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            FlowRow { src.styles.forEach { s -> FilterChip(card.style == s, { card = card.copy(style = s) }, { Text(tr(dashStyleTitle(s))) }, Modifier.padding(end = 4.dp)) } }
            Text(tr("Period"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            FlowRow { listOf("week" to "Last 7 days", "month" to "Last 30 days", "quarter" to "Last 3 months", "year" to "Last 12 months").forEach { (k, l) ->
                FilterChip(card.period == k, { card = card.copy(period = k) }, { Text(tr(l)) }, Modifier.padding(end = 4.dp)) } }
            if (src.company) {
                val money = card.source in listOf("finance", "finCats", "due")
                Text(tr(if (money) "Book" else "Company"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                FlowRow {
                    FilterChip(card.company.isEmpty(), { card = card.copy(company = "") }, { Text(tr(if (money) "Personal" else "First company")) }, Modifier.padding(end = 4.dp))
                    comps.forEach { c -> FilterChip(card.company == c.id, { card = card.copy(company = c.id) }, { Text(c.d.optString("name")) }, Modifier.padding(end = 4.dp)) }
                }
            }
            Text(tr("Size"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            Row { listOf("small" to "Small", "wide" to "Wide", "large" to "Large").forEach { (k, l) -> FilterChip(card.size == k, { card = card.copy(size = k) }, { Text(tr(l)) }, Modifier.padding(end = 4.dp)) } }
            if (onDelete != null) TextButton({ onDelete(); onClose() }) { Text(tr("Remove card"), color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({ onSave(card); onClose() }) { Text(tr(if (onDelete == null) "Add" else "Save")) } },
        dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}
