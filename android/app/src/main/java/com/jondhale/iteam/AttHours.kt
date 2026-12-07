package com.jondhale.iteam

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

/**
 * Working hours per person — owner and admins only (same as the iPhone's AttHours.swift).
 * Day / week / month / quarter / year; regular and visiting staff in separate sections, never added together;
 * visiting staff with pay (hours × rate); a missing punch-out is flagged, never guessed.
 */
object AttHoursK {
    fun hm(m: Int) = if (m == 0) "0h" else "${m / 60}h" + (if (m % 60 == 0) "" else " ${m % 60}m")
    val periods = listOf("Day", "Week", "Month", "Quarter", "Year")

    fun range(p: String, d: Long): Pair<Long, Long> {
        val c = Calendar.getInstance().apply { timeInMillis = d; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        when (p) {
            "Week" -> { c.firstDayOfWeek = Calendar.MONDAY; while (c.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) c.add(Calendar.DAY_OF_MONTH, -1) }
            "Month" -> c.set(Calendar.DAY_OF_MONTH, 1)
            "Quarter" -> { c.set(Calendar.DAY_OF_MONTH, 1); c.set(Calendar.MONTH, (c.get(Calendar.MONTH) / 3) * 3) }
            "Year" -> c.set(Calendar.DAY_OF_YEAR, 1)
        }
        val start = c.timeInMillis
        when (p) { "Day" -> c.add(Calendar.DAY_OF_MONTH, 1); "Week" -> c.add(Calendar.DAY_OF_MONTH, 7); "Month" -> c.add(Calendar.MONTH, 1)
            "Quarter" -> c.add(Calendar.MONTH, 3); else -> c.add(Calendar.YEAR, 1) }
        return start to c.timeInMillis
    }
    fun step(p: String, d: Long, n: Int): Long = Calendar.getInstance().apply { timeInMillis = d
        when (p) { "Day" -> add(Calendar.DAY_OF_MONTH, n); "Week" -> add(Calendar.DAY_OF_MONTH, 7 * n); "Month" -> add(Calendar.MONTH, n)
            "Quarter" -> add(Calendar.MONTH, 3 * n); else -> add(Calendar.YEAR, n) } }.timeInMillis
    fun title(p: String, d: Long): String {
        val (a, b) = range(p, d)
        return when (p) {
            "Day" -> dateText(a)
            "Month" -> java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.ENGLISH).format(java.util.Date(a))
            "Year" -> java.text.SimpleDateFormat("yyyy", java.util.Locale.ENGLISH).format(java.util.Date(a))
            else -> dateText(a) + " – " + dateText(b - 1)
        }
    }

    data class Row(val id: String, val name: String, val minutes: Int, val days: Int, val open: Int, val rate: Double) { val pay get() = minutes / 60.0 * rate }

    fun rows(app: AppState, all: List<Rec>, people: List<Rec>, from: Long, to: Long): List<Row> {
        val a = AttData.key(from); val b = AttData.key(to - 1); val today = AttData.key(System.currentTimeMillis())
        val ids = people.map { it.id }.toSet()
        val mins = mutableMapOf<String, Int>(); val days = mutableMapOf<String, Int>(); val open = mutableMapOf<String, Int>()
        all.filter { it.ak == "entry" && !it.deleted && it.s("memberID") in ids && it.s("day") >= a && it.s("day") <= b }.forEach { e ->
            val w = attWorked(e.d); val k = e.s("memberID")
            mins[k] = (mins[k] ?: 0) + w
            if (w > 0) days[k] = (days[k] ?: 0) + 1
            if (attOpen(e.d) && e.s("day") < today) open[k] = (open[k] ?: 0) + 1
        }
        return people.map { m -> Row(m.id, m.memberName.ifEmpty { app.store.name(m.d.optString("userID")) }, mins[m.id] ?: 0, days[m.id] ?: 0, open[m.id] ?: 0,
            m.d.optDouble("hourlyRate", 0.0).let { if (it.isNaN()) 0.0 else it }) }.sortedByDescending { it.minutes }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttHoursScreen(app: AppState, comp: Rec, onDone: () -> Unit) {
    val all = remember(app.tick) { app.store.attList().filter { it.s("companyID") == comp.id } }
    val c = comp.d
    val staff = isStaff(c, app.store.me)
    var period by remember { mutableStateOf("Month") }
    var date by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val (from, to) = AttHoursK.range(period, date)
    val people = all.filter { it.ak == "member" && !it.deleted && it.d.optBoolean("active", true) }
    val regular = AttHoursK.rows(app, all, people.filter { !it.isVisiting }, from, to)
    val visiting = AttHoursK.rows(app, all, people.filter { it.isVisiting }, from, to)
    androidx.compose.ui.window.Dialog(onDone, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(topBar = {
                TopAppBar(title = { Text(tr("Working hours")) }, navigationIcon = { IconButton(onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }, actions = {
                    if (staff) PdfButton("Attendance", tr("Working hours") + " — " + AttHoursK.title(period, date), charts = {
                        listOfNotNull(
                            regular.takeIf { it.isNotEmpty() }?.let { r -> Chart(Chart.Kind.BAR, "Regular — hours", r.take(12).map { it.name }, r.take(12).map { it.minutes / 60.0 }) },
                            visiting.takeIf { it.isNotEmpty() }?.let { r -> Chart(Chart.Kind.BAR, "Visiting — hours", r.take(12).map { it.name }, r.take(12).map { it.minutes / 60.0 }) })
                    }) {
                        listOf("${c.optString("name")} · $period: ${AttHoursK.title(period, date)}",
                            "## Regular employees — ${AttHoursK.hm(regular.sumOf { it.minutes })}") +
                            regular.map { "${it.name}: ${AttHoursK.hm(it.minutes)} · ${it.days} days" + (if (it.open > 0) " · ${it.open} missing punch-out" else "") } +
                            listOf("## Visiting staff — ${AttHoursK.hm(visiting.sumOf { it.minutes })} · pay ${money(visiting.sumOf { it.pay })}") +
                            visiting.map { "${it.name}: ${AttHoursK.hm(it.minutes)} · ${it.days} days · ${money(it.rate)}/h · pay ${money(it.pay)}" + (if (it.open > 0) " · ${it.open} missing punch-out" else "") }
                    }
                })
            }) { pad ->
                if (!staff) { Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { Text(tr("Working hours are visible to the company's owner and admins.")) }; return@Scaffold }
                LazyColumn(Modifier.padding(pad).padding(horizontal = 12.dp)) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { AttHoursK.periods.forEach { p -> FilterChip(period == p, { period = p }, { Text(tr(p), fontSize = 12.sp) }) } }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ date = AttHoursK.step(period, date, -1) }) { Icon(Icons.Default.ChevronLeft, "Previous") }
                            Text(AttHoursK.title(period, date), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            IconButton({ date = AttHoursK.step(period, date, 1) }) { Icon(Icons.Default.ChevronRight, "Next") }
                        }
                    }
                    listOf(false to regular, true to visiting).forEach { (vis, rows) ->
                        item {
                            Text((if (vis) tr("Visiting staff") else tr("Regular employees")) + " · " + AttHoursK.hm(rows.sumOf { it.minutes }) +
                                (if (vis && rows.any { it.rate > 0 }) " · " + tr("pay") + " " + money(rows.sumOf { it.pay }) else ""),
                                fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                            if (rows.isEmpty()) Text(tr(if (vis) "No visiting staff. Mark a member “Visiting staff” in their profile." else "No employees yet."), fontSize = 12.sp)
                        }
                        items(rows, key = { (if (vis) "v" else "r") + it.id }) { r ->
                            ListItem(headlineContent = { Text(r.name + if (vis) " · " + tr("Visiting") else "") },
                                supportingContent = { Text("${r.days} " + tr("days") + if (r.open > 0) " · ${r.open} " + tr("missing punch-out") else "",
                                    color = if (r.open > 0) Color(0xFFC62828) else Color.Unspecified) },
                                trailingContent = { Column(horizontalAlignment = Alignment.End) {
                                    Text(AttHoursK.hm(r.minutes), fontWeight = FontWeight.Bold)
                                    if (vis && r.rate > 0) Text(money(r.pay), color = Color(0xFF2E7D32), fontSize = 12.sp)
                                } })
                        }
                    }
                    item { Text(tr("Only closed in–out pairs count. A missing punch-out is never guessed — fix it from the person's day."), fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp)) }
                }
            }
        }
    }
}
