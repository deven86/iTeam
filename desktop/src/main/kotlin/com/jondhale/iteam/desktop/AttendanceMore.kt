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
import androidx.compose.ui.composed
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// The rest of the iPhone's Attendance on the PC (18 Dec 2026): leaves, holidays, requests, reports & exports,
// working hours, leaderboard, members, rules and the office QR — all on the same shared records as the phones.

private fun attAllOf(company: Rec, kind: String) = Engine.sync.attAll(kind, company.id).filter { !it.deleted }
private fun memberName(id: String) = Engine.store.attRec(id)?.let { name(it) } ?: "Someone"
private fun dmy(ms: Long) = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date(ms))
private fun statusPill(s: String) = when (s) { "approved" -> "Approved" to Look.greenText; "rejected" -> "Rejected" to Look.redText; "pending" -> "Waiting" to Look.orangeText; else -> s to Look.soft }
private fun myMember(company: Rec) = members(company.id).firstOrNull { it.d.optString("userID") == Engine.store.me }

@Composable
internal fun Section(title: String, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(14.dp))
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { CardTitle(title); Spacer(Modifier.weight(1f)); action?.invoke() }
            Spacer(Modifier.height(6.dp)); content()
        }
    }
}

@Composable
private fun LineRow(title: String, sub: String, pill: Pair<String, Color>? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(title, 30); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) { Text(title, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp); if (sub.isNotEmpty()) Text(sub, color = Look.soft, fontSize = 12.sp) }
        pill?.let { Pill(it.first, it.second); Spacer(Modifier.width(8.dp)) }
        trailing()
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Look.line))
}

// ───────────────────────── Leaves ─────────────────────────

@Composable
fun AttLeaves(company: Rec, staff: Boolean, tick: Int) {
    val me = Engine.store.me
    var filter by remember { mutableStateOf("pending") }
    var applying by remember { mutableStateOf(false) }
    val mine = myMember(company)
    val all = remember(tick, company.id) { attAllOf(company, "leave").sortedByDescending { it.d.optDouble("from", 0.0) } }
    val shown = (if (staff) all else all.filter { it.s("memberID") == mine?.id }).filter { filter == "all" || it.status == filter }
    Section(if (staff) "Leaves" else "My leaves", { Btn(if (staff) "Record / apply leave" else "Apply for leave") { applying = true } }) {
        Choice(listOf("pending" to "Waiting", "approved" to "Approved", "rejected" to "Rejected", "all" to "All"), filter) { filter = it }
        if (shown.isEmpty()) Text("No leaves here.", color = Look.soft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        shown.forEach { l ->
            val from = l.d.dateMs("from"); val to = l.d.dateMs("to")
            val days = if (from != null && to != null) ((startOfDay(to) - startOfDay(from)) / 86_400_000L + 1) else 1
            val sub = "${l.d.optString("type")} · ${from?.let { dmy(it) } ?: ""}" + (if (to != null && from != null && AttData.key(to) != AttData.key(from)) " → ${dmy(to)}" else "") +
                (if (l.d.optBoolean("halfDay")) " · half day" else " · $days day${if (days == 1L) "" else "s"}") + (if (l.status == "approved") (if (l.d.optBoolean("paid", true)) " · paid" else " · unpaid") else "") +
                l.d.optString("reason").takeIf { it.isNotEmpty() }?.let { " — $it" }.orEmpty()
            val q = if (staff && l.status == "pending") Engine.sync.casualState(company, l) else null
            LineRow(memberName(l.s("memberID")), sub + (q?.let { " · " + it.staffText + (if (it.over) " Over the limit." else "") } ?: ""), statusPill(l.status)) {
                if (staff && l.status == "pending") {
                    SoftBtn("Approve paid", color = Look.greenText) { bg { Engine.sync.attDecideLeave(l, true, true) }; Toast.show("Leave approved") }; Spacer(Modifier.width(4.dp))
                    SoftBtn("Unpaid") { bg { Engine.sync.attDecideLeave(l, true, false) } }; Spacer(Modifier.width(4.dp))
                    SoftBtn("Reject", color = Look.redText) { bg { Engine.sync.attDecideLeave(l, false, false) } }
                } else if (l.status == "pending" && l.s("memberID") == mine?.id) SoftBtn("Cancel request", color = Look.redText) { bg { Engine.sync.attDelete(l) } }
            }
        }
    }
    if (applying) LeaveSheet(company, staff, mine) { applying = false }
}

@Composable
private fun LeaveSheet(company: Rec, staff: Boolean, mine: Rec?, onClose: () -> Unit) {
    val people = remember { members(company.id) }
    var who by remember { mutableStateOf(mine?.id ?: people.firstOrNull()?.id ?: "") }
    val types = company.d.optJSONArray("leaveTypes")?.let { a -> (0 until a.length()).map { a.optString(it) } }?.ifEmpty { null } ?: listOf("Casual", "Sick", "Earned")
    var type by remember { mutableStateOf(types.first()) }
    var from by remember { mutableStateOf(dmy(System.currentTimeMillis())) }
    var to by remember { mutableStateOf("") }
    var half by remember { mutableStateOf(false) }
    var paid by remember { mutableStateOf(true) }
    var reason by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    val forOther = who != mine?.id
    Sheet(if (staff && forOther) "Record leave" else "Apply for leave", onClose, 560) {
        FormSection("1  Who and what kind") {
            if (staff) { Pick("For", people.map { it.id to name(it) }, who, Modifier.width(420.dp)) { who = it }; Spacer(Modifier.height(14.dp)) }
            Text("Type of leave", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(4.dp)); Choice(types.map { it to it }, type) { type = it }
        }
        FormSection("2  Dates", "Leave the end date empty for a single day.") {
            Row { Field(from, { from = it }, "25-12-2026", Modifier.weight(1f), label = "From"); Spacer(Modifier.width(16.dp)); Field(to, { to = it }, "25-12-2026", Modifier.weight(1f), label = "To (optional)") }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(half, { half = it }); Text("Half day", color = Look.ink)
                if (staff && forOther) { Spacer(Modifier.width(16.dp)); Checkbox(paid, { paid = it }); Text("Paid leave", color = Look.ink) } }
        }
        val fMs = parseDay(from); val tMs = if (to.isBlank()) fMs else parseDay(to)
        val casual = if (fMs != null && tMs != null && who.isNotEmpty()) Engine.sync.casualState(company, who, type, fMs, tMs, half, waiting = true) else null
        if (casual != null) {
            Text("Casual leave left this year: " + casual.leftText, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            if (casual.over) Text(if (staff && forOther) "More than the casual leave left. Untick Paid leave, or keep it as an exception."
                else if (company.d.optBoolean("casualBlock")) "More than the casual leave left. Make it shorter, choose another type, or speak to your admin."
                else "More than the casual leave left — this leave will be unpaid. To keep the days you have paid, ask for them separately.", color = Look.redText, fontSize = 13.sp)
        }
        FormSection("3  Reason") { Field(reason, { reason = it }, "", Modifier.fillMaxWidth(), singleLine = false, minHeight = 70, label = "Reason") }
        Text(if (staff && forOther) "Recorded by you, so it's approved at once." else "Goes to the owner and admins for approval.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn(if (staff && forOther) "Save leave" else "Send request", enabled = who.isNotEmpty()) {
                val f = parseDay(from); val t = if (to.isBlank()) f else parseDay(to)
                if (f == null || t == null) { err = "Write dates like 25-12-2026."; return@Btn }
                if (t < f) { err = "The end date is before the start date."; return@Btn }
                val member = Engine.store.attRec(who) ?: return@Btn
                val direct = staff && forOther
                val over = !direct && casual?.over == true
                if (over && company.d.optBoolean("casualBlock")) { err = "Not enough casual leave left this year."; return@Btn }
                val d = AttData.leave(f, t, half, type, if (direct) paid else !over, reason.trim())
                bg { Engine.sync.attSaveLeave(company, member, null, d, if (direct) "approved" else "pending") }
                Toast.show(if (direct) "Leave saved" else "Leave request sent"); onClose()
            } }
    }
}

// ───────────────────────── Holidays ─────────────────────────

@Composable
fun AttHolidays(company: Rec, staff: Boolean, tick: Int) {
    val me = Engine.store.me
    val owner = company.d.optString("ownerID") == me
    var adding by remember { mutableStateOf(false) }
    val year = Calendar.getInstance().get(Calendar.YEAR)
    val list = remember(tick, company.id) { attAllOf(company, "holiday").filter { it.s("day").startsWith("$year") || it.s("day") >= AttData.key(System.currentTimeMillis()) }.sortedBy { it.s("day") } }
    val today = AttData.key(System.currentTimeMillis())
    Section("Holidays $year", if (staff) ({ Btn("Add holiday") { adding = true } }) else null) {
        if (list.isEmpty()) Text("No holidays yet.", color = Look.soft, fontSize = 13.sp)
        list.forEach { h ->
            val ms = AttData.date(h.s("day"))
            LineRow(h.d.optString("name"), SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(java.util.Date(ms)) + if (h.s("day") < today) " · past" else "",
                if (h.status == "approved") null else statusPill(h.status)) {
                if (owner && h.status == "pending") { SoftBtn("Approve", color = Look.greenText) { bg { Engine.sync.attSaveHoliday(company, ms, h.d.optString("name"), h, "approved") } }; Spacer(Modifier.width(4.dp))
                    SoftBtn("Reject", color = Look.redText) { bg { Engine.sync.attSaveHoliday(company, ms, h.d.optString("name"), h, "rejected") } } }
                if (owner) SoftBtn("Remove", color = Look.redText) { bg { Engine.sync.attSaveHoliday(company, ms, h.d.optString("name"), h, h.status, deleted = true) } }
            }
        }
    }
    if (adding) {
        var nm by remember { mutableStateOf("") }; var dt by remember { mutableStateOf("") }; var err by remember { mutableStateOf("") }
        Sheet("Add holiday", { adding = false }, 460) {
            Field(nm, { nm = it }, "Name (e.g. Diwali)", Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp))
            Field(dt, { dt = it }, "Date dd-mm-yyyy", Modifier.fillMaxWidth())
            Text(if (owner) "Saved for everyone at once." else "The owner approves it first.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
            ButtonBar { SoftBtn("Cancel") { adding = false }
                Btn("Save", enabled = nm.isNotBlank()) { val d = parseDay(dt); if (d == null) { err = "Write the date like 26-01-2027."; return@Btn }
                    val n = nm.trim(); bg { Engine.sync.attSaveHoliday(company, d, n) }; adding = false } }
        }
    }
}

// ───────────────────────── Requests (visits + day changes) ─────────────────────────

@Composable
fun AttRequests(company: Rec, staff: Boolean, tick: Int) {
    val mine = myMember(company)
    var filter by remember { mutableStateOf("pending") }
    var visiting by remember { mutableStateOf(false) }
    val owner = company.d.optString("ownerID") == Engine.store.me
    val all = remember(tick, company.id) { Engine.store.attList().filter { it.s("companyID") == company.id && !it.deleted && it.ak in listOf("visit", "change") }
        .sortedByDescending { it.s("day") } }
    val shown = (if (staff) all else all.filter { it.s("memberID") == mine?.id }).filter { filter == "all" || it.status == filter }
    Section("Visits and change requests", if (mine != null) ({ Btn("Request a visit") { visiting = true } }) else null) {
        Choice(listOf("pending" to "Waiting", "approved" to "Approved", "rejected" to "Rejected", "all" to "All"), filter) { filter = it }
        if (shown.isEmpty()) Text("Nothing here.", color = Look.soft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        shown.forEach { r ->
            val sub = if (r.ak == "visit") "Visit · ${r.d.optString("place")}" + (r.d.dateMs("from")?.let { " · ${dmy(it)} ${hm(it)}" } ?: "") + (r.d.dateMs("to")?.let { "–${hm(it)}" } ?: "") +
                r.d.optString("purpose").takeIf { it.isNotEmpty() }?.let { " — $it" }.orEmpty()
                else "Change ${r.s("day")} → ${AttData.label(r.d.optString("proposedStatus"))}" + r.d.optString("reason").takeIf { it.isNotEmpty() }?.let { " — $it" }.orEmpty()
            LineRow(memberName(r.s("memberID")), sub, statusPill(r.status)) {
                if (staff && r.status == "pending") when (r.ak) {
                    "visit" -> { SoftBtn("Approve", color = Look.greenText) { bg { Engine.sync.attDecideVisit(r, true, "") } }; Spacer(Modifier.width(4.dp))
                        SoftBtn("Reject", color = Look.redText) { bg { Engine.sync.attDecideVisit(r, false, "") } } }
                    else -> if (owner) { SoftBtn("Approve", color = Look.greenText) { bg { Engine.sync.attDecideChange(r, true) } }; Spacer(Modifier.width(4.dp))
                        SoftBtn("Reject", color = Look.redText) { bg { Engine.sync.attDecideChange(r, false) } } } else Text("Owner decides", color = Look.soft, fontSize = 12.sp)
                }
            }
        }
    }
    if (visiting && mine != null) {
        var place by remember { mutableStateOf("") }; var purpose by remember { mutableStateOf("") }
        var date by remember { mutableStateOf(dmy(System.currentTimeMillis())) }; var leave by remember { mutableStateOf("11:00") }; var back by remember { mutableStateOf("13:00") }
        var err by remember { mutableStateOf("") }
        fun at(d: Long, t: String): Long? { val p = t.trim().split(":"); val h = p.getOrNull(0)?.toIntOrNull() ?: return null; val m = p.getOrNull(1)?.toIntOrNull() ?: 0
            if (h !in 0..23 || m !in 0..59) return null; return startOfDay(d) + (h * 60 + m) * 60_000L }
        Sheet("Request a visit", { visiting = false }, 500) {
            Field(place, { place = it }, "Where (client, site, court…)", Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp))
            Field(purpose, { purpose = it }, "Why", Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp))
            Row { Field(date, { date = it }, "Date dd-mm-yyyy", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
                Field(leave, { leave = it }, "Leave at (24h)", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(back, { back = it }, "Back by (24h)", Modifier.weight(1f)) }
            Text("Goes to the owner and admins. Approved visit time counts as working time.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
            ButtonBar { SoftBtn("Cancel") { visiting = false }
                Btn("Send request", enabled = place.isNotBlank()) {
                    val d = parseDay(date); val f = d?.let { at(it, leave) }; val t = d?.let { at(it, back) }
                    if (f == null || t == null) { err = "Write the date like 25-12-2026 and times like 14:30."; return@Btn }
                    val js = JSONObject().put("place", place.trim()).put("purpose", purpose.trim()).put("from", SwiftDate.from(f)).put("to", SwiftDate.from(maxOf(t, f)))
                        .put("decidedBy", "").put("note", "")
                    bg { Engine.sync.attSaveVisit(company, mine, null, js, "pending") }; Toast.show("Visit request sent"); visiting = false } }
        }
    }
}

// ───────────────────────── Reports, hours, leaderboard ─────────────────────────

private fun csvSave(name: String, rows: List<List<String>>) {
    val csv = rows.joinToString("\r\n") { r -> r.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" } }
    val f = java.io.File(java.io.File(Pc.dataDir, "Exports").apply { mkdirs() }, "$name.csv".replace(Regex("[\\\\/:*?\"<>|]"), "-")).apply { writeText("\uFEFF" + csv) }
    runCatching { java.awt.Desktop.getDesktop().open(f) }; Toast.show("Saved: ${f.name}")
}

private fun hours(min: Int) = if (min <= 0) "0h" else "${min / 60}h ${"%02d".format(min % 60)}m"

/** Worked minutes per person per day of the month: punches + approved visit time (like the iPhone's Working hours). */
private fun workedGrid(company: Rec, people: List<Rec>, y: Int, m: Int): Map<String, Pair<List<Int>, List<Int>>> {
    val all = Engine.store.attList().filter { it.s("companyID") == company.id && !it.deleted }
    val entries = all.filter { it.ak == "entry" }.groupBy { it.s("memberID") to it.s("day") }
    val visits = all.filter { it.ak == "visit" && it.status == "approved" }
    val days = monthDays(y, m)
    return people.associate { p -> p.id to Pair(
        days.map { d -> entries[p.id to AttData.key(d)]?.firstOrNull()?.let { attWorked(it.d) } ?: 0 },
        days.map { d -> visits.filter { it.s("memberID") == p.id && it.s("day") == AttData.key(d) }.sumOf { v ->
            val f = v.d.dateMs("from") ?: 0; val t = v.d.dateMs("to") ?: f; ((t - f) / 60_000).toInt().coerceAtLeast(0) } }) }
}

@Composable
fun AttReports(company: Rec, staff: Boolean, tick: Int) {
    val cal = Calendar.getInstance()
    var y by remember { mutableIntStateOf(cal.get(Calendar.YEAR)) }
    var mo by remember { mutableIntStateOf(cal.get(Calendar.MONTH)) }
    val me = myMember(company)
    val people = remember(tick, company.id) { if (staff) members(company.id) else listOfNotNull(me) }
    val grid = remember(tick, company.id, y, mo) { monthGrid(company, people, y, mo) }
    val worked = remember(tick, company.id, y, mo) { workedGrid(company, people, y, mo) }
    val days = monthDays(y, mo)
    val label = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(java.util.Date(days.first()))
    val sums = people.associate { it.id to AttSummary.of(grid[it.id] ?: emptyList()) }
    fun shift(d: Int) { var m2 = mo + d; var y2 = y; if (m2 < 0) { m2 = 11; y2-- }; if (m2 > 11) { m2 = 0; y2++ }; mo = m2; y = y2 }

    Spacer(Modifier.height(14.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        SoftBtn("‹") { shift(-1) }; Text(label, Modifier.padding(horizontal = 12.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Look.ink); SoftBtn("›") { shift(1) }
    }
    Section("Reports and exports") {
        Text("Clear, ready to print or send to the accountant.", color = Look.soft, fontSize = 13.sp)
        ButtonBar {
            if (staff) Btn("Attendance register (PDF)") { monthReport(company, people, y, mo) }
            SoftBtn("Working hours (PDF)") {
                val rows = people.map { p -> val (w, v) = worked[p.id]!!; val total = w.sum() + v.sum(); val dw = w.count { it > 0 }
                    listOf(name(p), "$dw", hours(w.sum()), hours(v.sum()), hours(total), if (dw > 0) hours(total / dw) else "—") }
                val t = PdfTable("Hours worked — $label", listOf("Name", "Days worked", "In office", "On visits", "Total", "Average a day"), rows, listOf(3f, 1.2f, 1.3f, 1.3f, 1.3f, 1.5f), size = 10f,
                    note = "From punch in / punch out times. Approved visit time is counted separately.")
                val ch = listOf(ChartData(ChartData.Kind.BAR, "Hours by person", people.take(12).map { name(it).substringBefore(' ') }, people.take(12).map { p -> worked[p.id]!!.let { (w, v) -> (w.sum() + v.sum()) / 60.0 } }),
                    ChartData(ChartData.Kind.LINE, "Hours worked each day (all)", days.map { SimpleDateFormat("d", Locale.getDefault()).format(java.util.Date(it)) },
                        days.indices.map { i -> people.sumOf { p -> worked[p.id]!!.let { (w, v) -> w[i] + v[i] } } / 60.0 }))
                bg { val f = PdfMaker.make("Attendance", "Working hours — ${company.d.optString("name")} — $label", emptyList(), ch, AColorOf(Look.acc), company = company.id, tables = listOf(t)); Toast.show("PDF saved: ${f.name}") }
            }
            SoftBtn("Daily log (Excel CSV)") {
                val ent = Engine.store.attList().filter { it.s("companyID") == company.id && !it.deleted && it.ak == "entry" }.groupBy { it.s("memberID") to it.s("day") }
                csvSave("Attendance daily log ${company.d.optString("name")} $label", listOf(listOf("Date", "Name", "Status", "In", "Out", "Worked", "Method", "Note")) +
                    days.flatMap { d -> people.map { p -> val e = ent[p.id to AttData.key(d)]?.firstOrNull(); val pr = e?.let { attPairs(it.d) } ?: emptyList()
                        listOf(dmy(d), name(p), AttData.label(grid[p.id]?.getOrNull(days.indexOf(d)) ?: ""), pr.firstOrNull()?.first?.let { hm(it) } ?: "",
                            pr.lastOrNull()?.second?.let { hm(it) } ?: "", e?.let { hours(attWorked(it.d)) } ?: "", e?.d?.optString("method") ?: "", e?.d?.optString("note") ?: "") } })
            }
            SoftBtn("Monthly summary (Excel CSV)") {
                csvSave("Attendance summary ${company.d.optString("name")} $label", listOf(listOf("Name", "Present", "Late", "Half day", "Absent", "Paid leave", "Unpaid leave", "Holiday", "Working days", "Attendance %", "Hours")) +
                    people.map { p -> val a = sums[p.id]!!; listOf(name(p), "${a.present}", "${a.late}", "${a.half}", "${a.absent}", "${a.leave}", "${a.unpaid}", "${a.holiday}", "${a.working}", "${a.pct}",
                        hours(worked[p.id]!!.let { (w, v) -> w.sum() + v.sum() })) })
            }
        }
    }
    Section("Leaderboard — on time this month") {
        val ranked = people.map { p -> val s = grid[p.id] ?: emptyList(); val came = s.count { it in listOf("present", "grace", "late", "halfday") }
            Triple(p, came, if (came == 0) 0 else s.count { it == "present" || it == "grace" } * 100 / came) }.filter { it.second > 0 }.sortedWith(compareByDescending<Triple<Rec, Int, Int>> { it.third }.thenByDescending { it.second })
        if (ranked.isEmpty()) Text("No punches this month yet.", color = Look.soft, fontSize = 13.sp)
        ranked.forEachIndexed { i, (p, came, pct) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(when (i) { 0 -> "🥇"; 1 -> "🥈"; 2 -> "🥉"; else -> "${i + 1}." }, Modifier.width(34.dp), fontSize = 16.sp, color = Look.ink)
                Text(name(p), Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.SemiBold)
                Text("$came days", Modifier.width(80.dp), color = Look.soft, fontSize = 12.sp)
                Box(Modifier.width(160.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Look.accTint)) {
                    Box(Modifier.fillMaxWidth(pct / 100f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(if (pct >= 90) Look.green else if (pct >= 75) Look.orange else Look.red)) }
                Text("$pct%", Modifier.width(64.dp).padding(start = 8.dp), color = Look.ink, fontWeight = FontWeight.Bold)
            }
        }
    }
    Section("Hours worked — $label") {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { listOf("Name" to 3f, "Days" to 1f, "Office" to 1.2f, "Visits" to 1.2f, "Total" to 1.2f).forEach { (h, w) ->
            Text(h, Modifier.weight(w), color = Look.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold) } }
        people.forEach { p -> val (w, v) = worked[p.id]!!
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(name(p), Modifier.weight(3f), color = Look.ink, fontSize = 13.sp); Text("${w.count { it > 0 }}", Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                Text(hours(w.sum()), Modifier.weight(1.2f), color = Look.ink, fontSize = 13.sp); Text(hours(v.sum()), Modifier.weight(1.2f), color = Look.ink, fontSize = 13.sp)
                Text(hours(w.sum() + v.sum()), Modifier.weight(1.2f), color = Look.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold) } }
    }
}

// ───────────────────────── Members ─────────────────────────

@Composable
fun AttMembers(company: Rec, tick: Int) {
    val owner = company.d.optString("ownerID") == Engine.store.me
    val people = remember(tick, company.id) { Engine.sync.attAll("member", company.id).filter { !it.deleted }.sortedBy { name(it) } }
    var editing by remember { mutableStateOf<Rec?>(null) }
    var adding by remember { mutableStateOf(false) }
    Section("Members (${people.size})", { Btn("Add member") { adding = true } }) {
        people.forEach { m ->
            val role = when { m.d.optString("userID") == company.d.optString("ownerID") -> "Owner"; isStaff(company.d, m.d.optString("userID")) -> "Admin"; else -> "" }
            val sub = listOf(role, m.d.optString("designation"), m.d.optString("department"), m.d.optString("mobile"),
                if (m.d.optString("userID").isEmpty()) "not on iTeam" else "", if (!m.d.optBoolean("active", true)) "inactive" else "",
                if (m.d.has("dutyStart") && !m.d.isNull("dutyStart")) "own duty ${AttData.clock(m.dutyStart(company.d))}–${AttData.clock(m.dutyEnd(company.d))}" else "").filter { it.isNotEmpty() }.joinToString(" · ")
            LineRow(name(m), sub) { SoftBtn("Edit") { editing = m } }
        }
    }
    if (adding) MemberEditSheet(company, null, owner) { adding = false }
    editing?.let { m -> MemberEditSheet(company, m, owner) { editing = null } }
}

@Composable
private fun MemberEditSheet(company: Rec, m: Rec?, owner: Boolean, onClose: () -> Unit) {
    val d0 = m?.d ?: JSONObject()
    val contacts = remember { synchronized(Engine.store) { Engine.store.contacts.keys.toList() }.filter { it != Engine.store.me }.map { it to Engine.store.name(it) }.sortedBy { it.second } }
    var user by remember { mutableStateOf(d0.optString("userID")) }
    var contactQuery by remember { mutableStateOf("") }
    var first by remember { mutableStateOf(d0.optString("first")) }
    var last by remember { mutableStateOf(d0.optString("last")) }
    var mobile by remember { mutableStateOf(d0.optString("mobile")) }
    var dept by remember { mutableStateOf(d0.optString("department")) }
    var desig by remember { mutableStateOf(d0.optString("designation")) }
    var extra by remember { mutableStateOf(customFields(d0)) }
    val ownDuty0 = d0.has("dutyStart") && !d0.isNull("dutyStart")
    var ownDuty by remember { mutableStateOf(ownDuty0) }
    var start by remember { mutableStateOf(if (ownDuty0) clockIn(d0.optInt("dutyStart")) else clockIn(company.d.optInt("dutyStart", 570))) }
    var end by remember { mutableStateOf(if (ownDuty0) clockIn(d0.optInt("dutyEnd")) else clockIn(company.d.optInt("dutyEnd", 1110))) }
    var active by remember { mutableStateOf(d0.optBoolean("active", true)) }
    var visiting by remember { mutableStateOf(d0.optBoolean("visiting")) }
    val rule = { k: String -> if (d0.has(k) && !d0.isNull(k)) (if (d0.optBoolean(k)) 1 else 2) else 0 }
    var qr by remember { mutableIntStateOf(rule("needQR")) }; var photo by remember { mutableIntStateOf(rule("needPhoto")) }; var geo by remember { mutableIntStateOf(rule("needGeo")) }
    var confirmRemove by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    Sheet(if (m == null) "Add member" else "Edit ${name(m)}", onClose, 620) {
        if (m == null) FormSection("1  iTeam contact (optional)", "Pick them if they use iTeam, so they punch from their own phone. Or leave it empty.") {
            Field(contactQuery, { contactQuery = it }, "Type a name", Modifier.fillMaxWidth(), label = "Search contacts")
            Spacer(Modifier.height(8.dp))
            Column(Modifier.heightIn(max = 180.dp).verticalScrollable()) {
                contacts.filter { contactQuery.isBlank() || it.second.contains(contactQuery, true) }.take(40).forEach { (id, nm) ->
                    Text(nm, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (id == user) Look.accTint else Color.Transparent)
                        .androidxClick { user = if (user == id) "" else id; if (user.isNotEmpty() && first.isBlank()) { first = nm.substringBefore(' '); last = nm.substringAfter(' ', "") } }.padding(10.dp), color = Look.ink) }
            }
        }
        FormSection((if (m == null) "2" else "1") + "  Details") {
            Row { Field(first, { first = it }, "", Modifier.weight(1f), label = "First name"); Spacer(Modifier.width(16.dp)); Field(last, { last = it }, "", Modifier.weight(1f), label = "Last name") }
            Spacer(Modifier.height(14.dp))
            Row { Field(mobile, { mobile = it }, "", Modifier.weight(1f), label = "Mobile"); Spacer(Modifier.width(16.dp)); Field(desig, { desig = it }, "", Modifier.weight(1f), label = "Designation"); Spacer(Modifier.width(16.dp)); Field(dept, { dept = it }, "", Modifier.weight(1f), label = "Department") }
        }
        FormSection((if (m == null) "2b" else "1b") + "  Custom fields", "Your own details for this person: PF no., blood group, joining date…") {
            CustomFieldsEditor(extra) { extra = it }
        }
        FormSection((if (m == null) "3" else "2") + "  Duty time") {
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(ownDuty, { ownDuty = it }); Text("Own duty time (else the company's)", color = Look.ink) }
            if (ownDuty) Row(Modifier.padding(vertical = 8.dp)) { Field(start, { start = it }, "09:30", Modifier.weight(1f), label = "Starts (24 h)"); Spacer(Modifier.width(16.dp)); Field(end, { end = it }, "18:30", Modifier.weight(1f), label = "Ends (24 h)") }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(visiting, { visiting = it }); Text("Visiting staff (works outside: punches anywhere)", color = Look.ink) }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(active, { active = it }); Text("Active", color = Look.ink) }
        }
        FormSection((if (m == null) "4" else "3") + "  Punch rules for this person") {
            val opts = listOf(0 to "Company rule", 1 to "Needed", 2 to "Not needed")
            listOf(Triple("Office QR", qr) { v: Int -> qr = v }, Triple("Selfie", photo) { v: Int -> photo = v }, Triple("Location", geo) { v: Int -> geo = v }).forEach { (lbl, cur, set) ->
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text(lbl, Modifier.width(110.dp), color = Look.ink, fontSize = 13.5.sp); Choice(opts, cur) { set(it) } }
            }
        }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar {
            if (m != null && owner) { if (!confirmRemove) SoftBtn("Remove from company", color = Look.redText) { confirmRemove = true }
                else Btn("Yes, remove ${name(m)}", color = Look.red) { bg { Engine.sync.attRemoveEverywhere(company, m) }; Toast.show("Removed — history kept"); onClose() } }
            SoftBtn("Cancel") { onClose() }
            Btn("Save", enabled = first.isNotBlank()) {
                val s = clockOut(start); val e = clockOut(end)
                if (ownDuty && (s == null || e == null)) { err = "Write times like 09:30 and 18:30."; return@Btn }
                val d = if (m == null) AttData.member(user, first.trim(), last.trim(), mobile.trim()) else JSONObject(m.d.toString())
                d.put("first", first.trim()).put("last", last.trim()).put("mobile", mobile.trim()).put("department", dept.trim()).put("designation", desig.trim()).put("active", active)
                d.put("fields", customFieldsJson(extra))
                if (visiting) d.put("visiting", true) else d.remove("visiting")
                if (ownDuty) d.put("dutyStart", s).put("dutyEnd", e) else { d.remove("dutyStart"); d.remove("dutyEnd") }
                listOf("needQR" to qr, "needPhoto" to photo, "needGeo" to geo).forEach { (k, v) -> if (v == 0) d.remove(k) else d.put(k, v == 1) }
                if (m == null && user.isNotEmpty()) d.put("userID", user)
                bg { Engine.sync.attSaveMember(company, m, d) }; Toast.show("Saved"); onClose()
            }
        }
    }
}

private fun clockIn(min: Int) = "%02d:%02d".format(min / 60, min % 60)
private fun clockOut(s: String): Int? { val p = s.trim().split(":"); val h = p.getOrNull(0)?.toIntOrNull() ?: return null; val m = p.getOrNull(1)?.toIntOrNull() ?: 0
    return if (h in 0..23 && m in 0..59) h * 60 + m else null }
private fun Modifier.verticalScrollable(): Modifier = this.composed { this.verticalScroll(androidx.compose.foundation.rememberScrollState()) }

// ───────────────────────── Rules & settings ─────────────────────────

@Composable
fun AttRulesPane(company: Rec, onPcPunch: () -> Unit) {
    val c = company.d
    var name by remember(company.id) { mutableStateOf(c.optString("name")) }
    var start by remember(company.id) { mutableStateOf(clockIn(c.optInt("dutyStart", 570))) }
    var end by remember(company.id) { mutableStateOf(clockIn(c.optInt("dutyEnd", 1110))) }
    var grace by remember(company.id) { mutableStateOf("${c.optInt("grace", 15)}") }
    var half by remember(company.id) { mutableStateOf("${c.optInt("halfDayAfter", 60)}") }
    var off by remember(company.id) { mutableStateOf(c.optJSONArray("weeklyOff")?.let { a -> (0 until a.length()).map { a.optInt(it) }.toSet() } ?: setOf(1)) }
    var selfPunch by remember(company.id) { mutableStateOf(c.optBoolean("selfPunch", true)) }
    var needQR by remember(company.id) { mutableStateOf(c.optBoolean("needQR")) }
    var needPhoto by remember(company.id) { mutableStateOf(c.optBoolean("needPhoto")) }
    var needGeo by remember(company.id) { mutableStateOf(c.optBoolean("needGeo")) }
    var kiosk by remember(company.id) { mutableStateOf(c.optBoolean("kiosk", true)) }
    var types by remember(company.id) { mutableStateOf(c.optJSONArray("leaveTypes")?.let { a -> (0 until a.length()).joinToString(", ") { a.optString(it) } } ?: "Casual, Sick, Earned") }
    var err by remember(company.id) { mutableStateOf("") }
    val owner = c.optString("ownerID") == Engine.store.me
    Section("Rules and settings", { SoftBtn("Computer punching…") { onPcPunch() } }) {
        if (!owner) Text("Only the owner can change the rules. You can see them here.", color = Look.orangeText, fontSize = 13.sp)
        Text("Company name", color = Look.soft, fontSize = 12.sp)
        Field(name, { name = it }, "Company name", Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp))
        Row { listOf("Duty starts", "Duty ends", "Grace (minutes)", "Half day if later by (minutes)").forEach { Text(it, Modifier.weight(1f).padding(start = 2.dp), color = Look.soft, fontSize = 12.sp) } }
        Row { Field(start, { start = it }, "Duty starts (09:30)", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(end, { end = it }, "Duty ends (18:30)", Modifier.weight(1f))
            Spacer(Modifier.width(8.dp)); Field(grace, { grace = it.filter(Char::isDigit) }, "Grace minutes", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(half, { half = it.filter(Char::isDigit) }, "Half day after (min late)", Modifier.weight(1f)) }
        Text("Late after duty start + grace. Coming later than the half-day minutes counts as a half day.", color = Look.soft, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp)); Text("Weekly off", color = Look.soft, fontSize = 12.sp)
        val dn = listOf("", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        Choice((1..7).map { it to (if (it in off) "✓ " else "") + dn[it] }, -1) { d -> off = if (d in off) off - d else off + d }
        Spacer(Modifier.height(8.dp))
        listOf(Triple("People punch themselves on their phones", selfPunch) { v: Boolean -> selfPunch = v }, Triple("Office QR needed to punch", needQR) { v: Boolean -> needQR = v },
            Triple("Selfie needed to punch", needPhoto) { v: Boolean -> needPhoto = v }, Triple("Must be at the office (location)", needGeo) { v: Boolean -> needGeo = v },
            Triple("Kiosk allowed (PC or tablet at the door)", kiosk) { v: Boolean -> kiosk = v }).forEach { (l, v, set) ->
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(v, { set(it) }, enabled = owner); Text(l, color = Look.ink, fontSize = 13.sp) } }
        if (needGeo) Text("The office location is set from a phone at the office (Attendance → Rules → Use my location).", color = Look.soft, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp)); Text("Leave types", color = Look.soft, fontSize = 12.sp); Field(types, { types = it }, "Leave types, separated by commas", Modifier.fillMaxWidth())
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        if (owner) ButtonBar { Btn("Save rules") {
            val s = clockOut(start); val e = clockOut(end)
            if (s == null || e == null || e <= s) { err = "Write duty times like 09:30 and 18:30 (end after start)."; return@Btn }
            val g = grace.toIntOrNull() ?: 15; val h = maxOf(half.toIntOrNull() ?: 60, g)
            val d = JSONObject(c.toString()).put("name", name.trim().ifEmpty { c.optString("name") }).put("dutyStart", s).put("dutyEnd", e).put("grace", g).put("halfDayAfter", h)
                .put("weeklyOff", JSONArray(off.sorted())).put("selfPunch", selfPunch).put("needQR", needQR).put("needPhoto", needPhoto).put("needGeo", needGeo).put("kiosk", kiosk)
                .put("leaveTypes", JSONArray(types.split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("Casual") }))
            bg { Engine.sync.attSaveCompany(company, d) }; err = ""; Toast.show("Rules saved")
        } }
    }
    OfficeQR(company)
}

/** The office QR on this PC's screen (a live code every 30 s, or today's code to print) — same codes as the phones. */
@Composable
fun OfficeQR(company: Rec) {
    val secret = company.d.optString("qrSecret")
    var daily by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); now = System.currentTimeMillis() } }
    val token = if (secret.isEmpty()) "" else if (daily) AttQR.daily(company.id, secret, now) else AttQR.live(company.id, secret, now)
    val img = remember(token) { if (token.isEmpty()) null else runCatching {
        val m = com.google.zxing.qrcode.QRCodeWriter().encode(token, com.google.zxing.BarcodeFormat.QR_CODE, 600, 600)
        val bi = java.awt.image.BufferedImage(m.width, m.height, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (x in 0 until m.width) for (yy in 0 until m.height) bi.setRGB(x, yy, if (m.get(x, yy)) 0 else 0xFFFFFF)
        bi }.getOrNull() }
    Section("Office QR", { Choice(listOf(false to "Live (30 s)", true to "Today's QR (print)"), daily) { daily = it } }) {
        if (img == null) Text("This PC hasn't received the company's QR key yet (only the owner and admins get it).", color = Look.soft, fontSize = 13.sp)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(img.toComposeImageBitmap(), "Office QR", Modifier.size(240.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(8.dp))
            Spacer(Modifier.width(18.dp))
            Column {
                Text(if (daily) "Valid all day today — print it for the door. A new code is made every day." else "New code in ${AttQR.secondsLeft(now)} s — a photo of it can't be reused later.", color = Look.ink, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                if (daily) SoftBtn("Save as picture to print") {
                    val f = java.io.File(java.io.File(Pc.dataDir, "Exports").apply { mkdirs() }, "Attendance QR ${company.d.optString("name").replace(Regex("[\\\\/:*?\"<>|]"), "-")} ${AttData.key(now)}.png")
                    javax.imageio.ImageIO.write(img, "png", f); runCatching { java.awt.Desktop.getDesktop().open(f) }; Toast.show("Saved: ${f.name}")
                }
            }
        }
    }
}
