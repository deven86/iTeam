package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jondhale.iteam.*
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// Attendance on the PC: the same records as the phones (attPunch, attSaveEntry, attSaveMember, attDecideLeave, attDecideVisit).
// Punching from a computer follows the company's own rule (18 Dec 2026, his question "what if the employee installs it on his laptop
// and punches in and out on it"): off unless the owner allows it, either from any computer or only from PCs the owner approved
// (the office PC). The kiosk is separate: a PC an owner or admin set up, where staff type their own PIN.

/** Same hash as the phones (android/…/StockPro.kt kioskPinHash): the member's PIN is never stored as it is. */
fun kioskPinHash(pin: String) = if (pin.isEmpty()) "" else MessageDigest.getInstance("SHA-256").digest("att.pin.$pin".toByteArray()).joinToString("") { "%02x".format(it) }

private fun companies(): List<Rec> {
    val me = Engine.store.me
    val all = Engine.store.attList()
    val mine = all.filter { it.ak == "member" && !it.deleted && it.d.optString("userID") == me }.map { it.s("companyID") }.toSet()
    return all.filter { it.ak == "company" && !it.deleted && (isStaff(it.d, me) || it.id in mine) }.sortedBy { it.d.optString("name").lowercase() }
}

fun members(company: String) = Engine.sync.attAll("member", company).filter { !it.deleted && it.d.optBoolean("active", true) }
    .sortedBy { name(it).lowercase() }

fun name(m: Rec): String = m.memberName.ifBlank { m.d.optString("userID").takeIf { it.isNotEmpty() }?.let { Engine.store.name(it) } ?: "Member" }

/** "In 9:02 AM · Out 6:10 PM", or "Not in yet". */
private fun todayLine(m: Rec): Pair<String, Color> {
    val e = Engine.sync.attTodayEntry(m) ?: return "Not in yet" to Look.soft
    val pairs = attPairs(e.d)
    if (pairs.isEmpty()) return (AttData.label(e.status).ifBlank { "Marked" }) to Look.blue
    val (a, b) = pairs.last()
    return if (b == null) "In since ${hm(a)}" to Look.green else "In ${hm(pairs.first().first)} · Out ${hm(b)}" to Look.ink
}

private fun punchResult(r: String, who: String) = when (r) {
    "in" -> "$who — punched in at ${hm(System.currentTimeMillis())}"
    "out" -> "$who — punched out at ${hm(System.currentTimeMillis())}"
    "soon" -> "$who — you just punched. Wait a minute before punching out."
    "done" -> "$who — already punched in and out today."
    else -> r
}


/** This PC's id for the "approved computers" list: its server device id, or one made once and kept. */
private fun pcID(): String = (Engine.store.secret("relay.device") ?: "").ifEmpty {
    Engine.store.pref("pc.id").ifEmpty { newID().also { Engine.store.setPref("pc.id", it) } }
}
private fun pcRule(c: JSONObject) = c.optString("pcPunch").ifEmpty { "off" }
private fun pcApproved(c: JSONObject) = c.optJSONArray("pcDevices")?.let { a -> (0 until a.length()).any { a.optString(it) == pcID() } } == true

/** Why I can't punch myself on this PC, or null when I can. */
fun pcBlock(c: JSONObject, m: Rec): String? {
    when (pcRule(c)) {
        "off" -> return "Punching from a computer is off for this company. Use your phone, or the office kiosk."
        "approved" -> if (!pcApproved(c)) return "This computer isn't one of the company's approved computers. Use your phone or the office kiosk."
    }
    val rules = attRules(c, m.d)
    val need = listOfNotNull("a selfie".takeIf { rules.optBoolean("needPhoto") }, "the office QR".takeIf { rules.optBoolean("needQR") },
        "your location".takeIf { rules.optBoolean("needGeo") })
    if (!rules.optBoolean("selfPunch", true)) return "Your admin marks attendance for you."
    if (need.isNotEmpty()) return "Your company needs ${need.joinToString(" and ")} to punch — use your phone or the kiosk."
    return null
}

fun attColor(s: String) = Color(AttData.color(s))

fun monthDays(y: Int, m: Int): List<Long> {
    val c = Calendar.getInstance().apply { clear(); set(y, m, 1, 12, 0) }
    val n = c.getActualMaximum(Calendar.DAY_OF_MONTH)
    return (0 until n).map { c.timeInMillis + it * 86_400_000L }
}

/** Each member's status for each day of the month. */
fun monthGrid(company: Rec, people: List<Rec>, y: Int, m: Int): Map<String, List<String>> {
    val all = Engine.store.attList().filter { it.s("companyID") == company.id && !it.deleted }
    val entries = all.filter { it.ak == "entry" }.groupBy { it.s("memberID") to it.s("day") }
    val leaves = all.filter { it.ak == "leave" }; val hols = all.filter { it.ak == "holiday" }
    val days = monthDays(y, m)
    return people.associate { p -> p.id to days.map { d -> attStatus(p, company.d, d, entries[p.id to AttData.key(d)]?.firstOrNull(), leaves, hols) } }
}

/** Soft cell colours for printed registers: easy to read in black and white too, unlike the strong app colours. */
fun attSoft(st: String): java.awt.Color? = when (st) {
    "present" -> java.awt.Color(0xD4, 0xF3, 0xDC); "grace" -> java.awt.Color(0xCF, 0xEE, 0xF4); "late" -> java.awt.Color(0xFF, 0xE3, 0xBF)
    "halfday" -> java.awt.Color(0xFF, 0xF2, 0xB3); "absent" -> java.awt.Color(0xFF, 0xD0, 0xCC); "leave" -> java.awt.Color(0xDE, 0xDC, 0xFA)
    "unpaid" -> java.awt.Color(0xEE, 0xD6, 0xF7); "holiday" -> java.awt.Color(0xD2, 0xE6, 0xFF); "off" -> java.awt.Color(0xEC, 0xEC, 0xEF); else -> null
}

class AttSummary(val present: Int, val late: Int, val half: Int, val absent: Int, val leave: Int, val unpaid: Int, val holiday: Int, val working: Int) {
    val pct: Int get() = if (working == 0) 0 else Math.round((present + late + half * 0.5 + leave) * 100.0 / working).toInt()
    companion object {
        fun of(s: List<String>) = AttSummary(s.count { it == "present" || it == "grace" }, s.count { it == "late" }, s.count { it == "halfday" }, s.count { it == "absent" },
            s.count { it == "leave" }, s.count { it == "unpaid" }, s.count { it == "holiday" }, s.count { it in listOf("present", "grace", "late", "halfday", "absent", "leave", "unpaid") })
    }
}

/**
 * Month report, written to be read by anyone (18 Dec 2026: "some attendance PDFs look very complicated"):
 * page 1 = big totals, a colour key and charts; then one plain table (one line per person, words not codes);
 * then the day-by-day register as a coloured grid, landscape so the whole month fits on one line.
 */
fun monthReport(company: Rec, people: List<Rec>, y: Int, m: Int) {
    val grid = monthGrid(company, people, y, m)
    val days = monthDays(y, m)
    val name = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(java.util.Date(days.first()))
    val sums = people.associate { it.id to AttSummary.of(grid[it.id] ?: emptyList()) }
    val all = grid.values.flatten()
    val tot = AttSummary.of(all)
    val summary = listOf("People" to "${people.size}", "Attendance" to "${tot.pct}%", "Days present" to "${tot.present + tot.late}",
        "Late arrivals" to "${tot.late}", "Absences" to "${tot.absent}", "Leave days" to "${tot.leave + tot.unpaid}")
    val legend = listOf("present", "grace", "late", "halfday", "absent", "leave", "unpaid", "holiday", "off").map { "${AttData.code(it)} = ${AttData.label(it)}" to (attSoft(it) ?: java.awt.Color.WHITE) }
    val sorted = people.sortedByDescending { sums[it.id]?.pct ?: 0 }
    val charts = listOf(
        ChartData.groupedColored("How the month went", all.filter { it !in listOf("none", "open", "off") }, { it }, { AttData.label(it) }, { AttData.color(it) }),
        ChartData(ChartData.Kind.BAR, "People present each day", days.map { SimpleDateFormat("d", Locale.getDefault()).format(java.util.Date(it)) },
            days.indices.map { i -> grid.values.count { it.getOrNull(i) in listOf("present", "grace", "late", "halfday") }.toDouble() }),
        ChartData(ChartData.Kind.BAR, "Attendance % by person", sorted.take(12).map { name(it).substringBefore(' ') }, sorted.take(12).map { (sums[it.id]?.pct ?: 0).toDouble() }),
        ChartData(ChartData.Kind.BAR, "Late arrivals by person", sorted.take(12).map { name(it).substringBefore(' ') }, sorted.take(12).map { (sums[it.id]?.late ?: 0).toDouble() }))
    val sumRows = sorted.map { p -> val a = sums[p.id]!!
        listOf(name(p), "${a.present}", "${a.late}", "${a.half}", "${a.absent}", "${a.leave}", "${a.unpaid}", "${a.holiday}", "${a.working}", "${a.pct}%") } +
        listOf(listOf("Total", "${tot.present}", "${tot.late}", "${tot.half}", "${tot.absent}", "${tot.leave}", "${tot.unpaid}", "${tot.holiday}", "${tot.working}", "${tot.pct}%"))
    val summaryTable = PdfTable("Each person this month", listOf("Name", "Present", "Late", "Half day", "Absent", "Paid leave", "Unpaid", "Holiday", "Working days", "Attendance"),
        sumRows, listOf(3.2f, 1f, 1f, 1f, 1f, 1.1f, 1f, 1f, 1.3f, 1.3f), size = 9.5f, boldLast = true,
        note = "Present includes arrivals within the grace time. Attendance = (present + late + ½ half days + paid leave) ÷ working days.",
        cellFill = { _, c, v -> when { c == 9 && v.endsWith("%") -> v.removeSuffix("%").toIntOrNull()?.let { if (it >= 90) attSoft("present") else if (it >= 75) attSoft("halfday") else attSoft("absent") }
            c == 4 && v != "0" -> attSoft("absent"); c == 2 && v != "0" -> attSoft("late"); else -> null } })
    val wd = SimpleDateFormat("EEE", Locale.ENGLISH)
    val regRows = listOf(listOf("Day") + days.map { wd.format(java.util.Date(it)).take(2) } + "") + people.map { p ->
        val st = grid[p.id] ?: emptyList()
        listOf(name(p)) + st.map { if (it in listOf("none", "open")) "" else AttData.code(it) } + "${sums[p.id]!!.pct}%" }
    val register = PdfTable("Day-by-day register — $name", listOf("Name") + days.indices.map { "${it + 1}" } + "%", regRows,
        listOf(5.5f) + days.map { 1f } + 1.8f, size = 7f,
        note = "Blank = not marked yet or a future day. Colours match the key on page 1.",
        cellFill = { r, c, _ -> if (r == 0) java.awt.Color(0xF0, 0xF0, 0xF4) else if (c in 1..days.size) attSoft(grid[people[r - 1].id]?.getOrNull(c - 1) ?: "") else null })
    bg { val f = PdfMaker.make("Attendance", "${company.d.optString("name")} — $name", emptyList(), charts, AColorOf(Look.acc), qr = "iteam://open/attendance",
            company = company.id, tables = listOf(summaryTable, register), landscape = true, legend = legend, summary = summary)
        Toast.show("PDF saved: ${f.name}") }
}

@Composable
fun AttendanceTab() {
    val tick by Engine.tick
    val me = Engine.store.me
    val list = remember(tick) { companies() }
    var cid by remember { mutableStateOf(Engine.store.pref("pc.attCompany")) }
    if (list.isNotEmpty() && list.none { it.id == cid }) cid = list.first().id
    val company = list.firstOrNull { it.id == cid }
    var pinFor by remember { mutableStateOf<Rec?>(null) }
    var memberOpen by remember { mutableStateOf<Rec?>(null) }
    var kioskAsk by remember { mutableStateOf(false) }
    var rulesOpen by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf(ShotStart.attView) }
    var resign by remember { mutableStateOf(false) }
    val now = Calendar.getInstance()
    val y = now.get(Calendar.YEAR); val mo = now.get(Calendar.MONTH)

    if (company == null) {
        Box(Modifier.fillMaxSize().padding(24.dp)) { GlassCard(Modifier.fillMaxWidth()) {
            Text("You're not in any company yet. A company is made on the phone (Attendance → Set up my company); it appears here by itself.", Modifier.padding(20.dp), color = Look.soft) } }
        return
    }
    val c = company.d
    val staff = isStaff(c, me)
    val people = remember(tick, company.id) { members(company.id) }
    val mine = people.firstOrNull { it.d.optString("userID") == me }
    val today = remember(tick, company.id) { people.associate { it.id to Engine.sync.attTodayEntry(it) } }
    val inNow = today.values.count { it != null && attOpen(it.d) }
    val came = today.values.count { it != null && attPairs(it.d).isNotEmpty() }
    val waiting = remember(tick, company.id) { Engine.store.attList().filter { it.s("companyID") == company.id && !it.deleted && it.ak in listOf("leave", "visit", "change") && it.status == "pending" } }
    val grid = remember(tick, company.id) { monthGrid(company, people, y, mo) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Attendance")
            Spacer(Modifier.width(14.dp))
            list.forEach { co -> Chip(co.d.optString("name"), co.id == company.id) { cid = co.id; Engine.store.setPref("pc.attCompany", co.id) } }
        }
        // 19 Dec 2026: the actions get their own row — with two companies the kiosk button was cut off.
        if (staff) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (staff) { SoftBtn("Month report PDF") { monthReport(company, people, y, mo) }; Spacer(Modifier.width(8.dp)); SoftBtn("Computer punching") { rulesOpen = true }; Spacer(Modifier.width(8.dp)) }
            if (staff && c.optBoolean("kiosk", true)) Btn("Start kiosk on this PC") { kioskAsk = true }
        }
        TermsBanner(company, mine)
        Spacer(Modifier.height(12.dp))
        val views = if (staff) listOf("today" to "Today", "leaves" to "Leaves", "holidays" to "Holidays", "requests" to "Visits & changes", "reports" to "Reports & hours", "salaries" to "Salaries", "members" to "Members", "rules" to "Rules & QR")
            else listOf("today" to "Today", "leaves" to "My leaves", "holidays" to "Holidays", "requests" to "My requests", "reports" to "My reports")
        Choice(views, view) { view = it }
        when (view) {
            "leaves" -> AttLeaves(company, staff, tick)
            "holidays" -> AttHolidays(company, staff, tick)
            "requests" -> AttRequests(company, staff, tick)
            "reports" -> AttReports(company, staff, tick)
            "members" -> AttMembers(company, tick)
            "rules" -> { AttRulesPane(company) { rulesOpen = true }; Spacer(Modifier.height(12.dp)); CompanyTermsCard(company) }
            "salaries" -> AttSalaries(company, tick)
        }
        if (view == "today") {
        if (mine != null && c.optString("ownerID") != me) Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) { SoftBtn("Resign from ${c.optString("name")}", color = Look.redText) { resign = true } }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Team", "${people.size}", Look.accText, Modifier.weight(1f), 0)
            StatTile("Came today", "$came", Look.green, Modifier.weight(1f), 50)
            StatTile("In now", "$inNow", Look.blue, Modifier.weight(1f), 100)
            StatTile("Not in yet", "${people.size - came}", Look.orange, Modifier.weight(1f), 150)
        }

        if (mine != null) {
            Spacer(Modifier.height(14.dp))
            val e = today[mine.id]
            val isIn = e != null && attOpen(e.d)
            val block = pcBlock(c, mine)
            GlassCard(Modifier.fillMaxWidth().enter(180)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name(mine), 48)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Me — ${name(mine)}", fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 15.sp)
                        val (t, col) = todayLine(mine); Text(t, color = col, fontSize = 13.sp)
                        if (block != null) Text(block, color = Look.soft, fontSize = 12.sp)
                    }
                    if (block == null) Btn(if (isIn) "Punch out" else "Punch in", color = if (isIn) Look.red else Look.green) {
                        val who = name(mine)
                        Thread { val r = runCatching { Engine.sync.attPunch(mine, company) }.getOrElse { it.message ?: "Not saved" }
                            Toast.show(punchResult(r, who), ok = r in listOf("in", "out")); Engine.tick.intValue++ }.start()
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val myMonth = grid[mine.id] ?: emptyList()
            Row { ChartCard(ChartData.groupedColored("My ${SimpleDateFormat("MMMM", Locale.getDefault()).format(java.util.Date())}", myMonth.filter { it !in listOf("none", "open", "off") },
                { it }, { AttData.label(it) }, { AttData.color(it) }), Modifier.weight(1f), 220, 160)
                Spacer(Modifier.width(14.dp))
                GlassCard(Modifier.weight(1f).enter(260)) { Column(Modifier.padding(16.dp)) { CardTitle("My month"); Spacer(Modifier.height(8.dp)); MonthStrip(myMonth) } } }
        }

        if (staff && waiting.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth().enter(220)) {
                Column(Modifier.padding(16.dp)) {
                    CardTitle("Needs your approval (${waiting.size})")
                    waiting.forEach { r ->
                        val m = people.firstOrNull { it.id == r.s("memberID") }
                        val who = m?.let { name(it) } ?: "Someone"
                        val what = when (r.ak) {
                            "leave" -> "Leave (${r.d.optString("type")}) " + (r.d.dateMs("from")?.let { day(it) } ?: "") + " → " + (r.d.dateMs("to")?.let { day(it) } ?: "") +
                                r.d.optString("reason").takeIf { it.isNotEmpty() }?.let { " — $it" }.orEmpty()
                            "visit" -> "Visit to ${r.d.optString("place")}" + r.d.optString("purpose").takeIf { it.isNotEmpty() }?.let { " — $it" }.orEmpty()
                            else -> "Change to ${r.s("day")}: ${AttData.label(r.d.optString("proposedStatus"))}"
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(who, 32); Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) { Text(who, color = Look.ink, fontWeight = FontWeight.SemiBold); Text(what, color = Look.soft, fontSize = 12.sp) }
                            when (r.ak) {
                                "leave" -> { SoftBtn("Approve paid", color = Look.greenText) { bg { Engine.sync.attDecideLeave(r, true, true) }; Toast.show("Leave approved") }; Spacer(Modifier.width(6.dp))
                                    SoftBtn("Unpaid") { bg { Engine.sync.attDecideLeave(r, true, false) } }; Spacer(Modifier.width(6.dp))
                                    SoftBtn("Reject", color = Look.redText) { bg { Engine.sync.attDecideLeave(r, false, false) } } }
                                "visit" -> { SoftBtn("Approve", color = Look.greenText) { bg { Engine.sync.attDecideVisit(r, true, "") } }; Spacer(Modifier.width(6.dp))
                                    SoftBtn("Reject", color = Look.redText) { bg { Engine.sync.attDecideVisit(r, false, "") } } }
                                else -> if (c.optString("ownerID") == me) { SoftBtn("Approve", color = Look.greenText) { bg { Engine.sync.attDecideChange(r, true) } }; Spacer(Modifier.width(6.dp))
                                    SoftBtn("Reject", color = Look.redText) { bg { Engine.sync.attDecideChange(r, false) } } }
                            }
                        }
                    }
                }
            }
        }

        if (staff) {
            Spacer(Modifier.height(14.dp))
            val days = monthDays(y, mo)
            val todayIdx = now.get(Calendar.DAY_OF_MONTH) - 1
            Row {
                ChartCard(ChartData.groupedColored("Today", people.map { grid[it.id]?.getOrNull(todayIdx) ?: "open" }, { it }, { AttData.label(it) }, { AttData.color(it) }), Modifier.weight(1f), 260, 170)
                Spacer(Modifier.width(14.dp))
                ChartCard(ChartData(ChartData.Kind.BAR, "People present each day", days.map { SimpleDateFormat("d", Locale.getDefault()).format(java.util.Date(it)) },
                    days.indices.map { i -> grid.values.count { it.getOrNull(i) in listOf("present", "grace", "late", "halfday") }.toDouble() }), Modifier.weight(2f), 300, 170)
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth().enter(320)) {
                Column(Modifier.padding(16.dp)) {
                    CardTitle("Today · ${people.size} people")
                    people.forEach { m ->
                        val src = remember { MutableInteractionSource() }
                        val st = grid[m.id]?.getOrNull(todayIdx) ?: "open"
                        Row(Modifier.fillMaxWidth().nudge(src).clickable(src, null) { memberOpen = m }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(name(m), 32); Spacer(Modifier.width(12.dp))
                            Text(name(m), Modifier.weight(1f), color = Look.ink)
                            val (t, col) = todayLine(m)
                            Text(t, Modifier.width(220.dp), color = col, fontSize = 13.sp)
                            Box(Modifier.width(110.dp)) { Pill(AttData.label(st), attColor(st)) }
                            SoftBtn(if (m.d.optString("pinHash").isEmpty()) "Set kiosk PIN" else "Change PIN") { pinFor = m }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Look.line))
                    }
                }
            }
        }
        }
    }

    if (resign && mine != null) Sheet("Resign", { resign = false }, 460) {
        Text("You leave “${c.optString("name")}”. The owner gets a message; your attendance history stays with the company.", color = Look.ink, fontSize = 14.sp)
        ButtonBar { SoftBtn("Cancel") { resign = false }
            Btn("Resign", color = Look.red) { bg { Engine.sync.attResign(mine, company) }; Toast.show("You have resigned"); resign = false } }
    }
        pinFor?.let { m -> SetPinDialog(m, company) { ok -> pinFor = null; if (ok) Toast.show("Kiosk PIN saved for ${name(m)}") } }
    memberOpen?.let { m -> MemberSheet(company, m, grid[m.id] ?: emptyList(), y, mo) { memberOpen = null } }
    if (kioskAsk) StartKioskDialog(company) { kioskAsk = false }
    if (rulesOpen) PcPunchDialog(company) { rulesOpen = false }
}

/** One coloured square per day of the month, with the day number. */
@Composable
private fun MonthStrip(days: List<String>) {
    Column { days.chunked(10).forEachIndexed { row, chunk ->
        Row(Modifier.padding(vertical = 2.dp)) { chunk.forEachIndexed { i, s ->
            Box(Modifier.padding(2.dp).size(26.dp).clip(RoundedCornerShape(6.dp)).background(if (s in listOf("none", "open")) Look.line else attColor(s).copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center) { Text("${row * 10 + i + 1}", fontSize = 10.sp, color = if (s in listOf("none", "open")) Look.soft else Color.White, fontWeight = FontWeight.Bold) }
        } }
    } }
}

/** A member: this month day by day, mark or change a day, their leaves. A change by an admin goes to the owner for approval. */
@Composable
private fun MemberSheet(company: Rec, m: Rec, month: List<String>, y: Int, mo: Int, onClose: () -> Unit) {
    var markDay by remember { mutableStateOf<Int?>(null) }
    val leaves = remember { Engine.store.attList().filter { it.ak == "leave" && it.s("memberID") == m.id && !it.deleted }.sortedByDescending { it.d.dateMs("from") ?: 0 } }
    Sheet(name(m), onClose, 640) {
        Text(listOf(m.d.optString("designation"), m.d.optString("department"), m.d.optString("mobile")).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "Member" }, color = Look.soft, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        CardTitle(SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(java.util.Date(monthDays(y, mo).first())) + " — tap a day to mark it")
        Spacer(Modifier.height(6.dp))
        Column { month.chunked(7).forEachIndexed { row, chunk -> Row { chunk.forEachIndexed { i, s ->
            val d = row * 7 + i
            Column(Modifier.padding(3.dp).width(78.dp).clip(RoundedCornerShape(10.dp)).background(if (s in listOf("none", "open")) Look.line else attColor(s).copy(alpha = 0.18f))
                .androidxClick { markDay = d }.padding(6.dp)) {
                Text("${d + 1}", fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 12.sp)
                Text(AttData.label(s), color = if (s in listOf("none", "open")) Look.soft else attColor(s), fontSize = 10.sp, maxLines = 1)
            }
        } } } }
        Spacer(Modifier.height(12.dp))
        CardTitle("Leaves")
        if (leaves.isEmpty()) Text("No leaves.", color = Look.soft, fontSize = 13.sp)
        leaves.take(12).forEach { l -> Text("${l.d.optString("type")} · ${l.d.dateMs("from")?.let { day(it) }} → ${l.d.dateMs("to")?.let { day(it) }} · ${l.status}" +
            (if (l.d.optBoolean("paid", true)) "" else " · unpaid"), color = Look.ink, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp)) }
        MemberHrExtras(company, m)
        Spacer(Modifier.height(12.dp))
        Row { Spacer(Modifier.weight(1f)); Btn("Close") { onClose() } }
    }
    markDay?.let { d ->
        val dayMs = monthDays(y, mo)[d]
        Sheet("${name(m)} · ${day(dayMs)}", { markDay = null }, 460) {
            if (company.d.optString("ownerID") != Engine.store.me) Text("Changing a marked day goes to the owner for approval.", color = Look.orangeText, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            listOf("present", "late", "halfday", "absent", "leave", "unpaid").chunked(3).forEach { row -> Row { row.forEach { s ->
                Chip(AttData.label(s), month.getOrNull(d) == s) {
                    val existing = Engine.store.attList().firstOrNull { it.ak == "entry" && it.s("memberID") == m.id && it.s("day") == AttData.key(dayMs) && !it.deleted }
                    bg { Engine.sync.attSaveEntry(company, m, existing, dayMs, s) }; Toast.show("${name(m)}: ${AttData.label(s)}"); markDay = null }
            } } }
            // Owner: also write the punch times (e.g. someone forgot to punch). Others' changes go for approval without times.
            if (company.d.optString("ownerID") == Engine.store.me) {
                val ex = remember(d) { Engine.store.attList().firstOrNull { it.ak == "entry" && it.s("memberID") == m.id && it.s("day") == AttData.key(dayMs) && !it.deleted } }
                val pr = ex?.let { attPairs(it.d) } ?: emptyList()
                var inT by remember(d) { mutableStateOf(pr.firstOrNull()?.first?.let { SimpleDateFormat("HH:mm", Locale.US).format(java.util.Date(it)) } ?: "") }
                var outT by remember(d) { mutableStateOf(pr.lastOrNull()?.second?.let { SimpleDateFormat("HH:mm", Locale.US).format(java.util.Date(it)) } ?: "") }
                var err by remember(d) { mutableStateOf("") }
                Spacer(Modifier.height(12.dp)); CardTitle("Punch times")
                Row { Field(inT, { inT = it }, "In (09:30)", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(outT, { outT = it }, "Out (18:30, optional)", Modifier.weight(1f)) }
                if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
                ButtonBar { Btn("Save times") {
                    fun at(t: String): Long? { val p2 = t.trim().split(":"); val h = p2.getOrNull(0)?.toIntOrNull() ?: return null; val mi = p2.getOrNull(1)?.toIntOrNull() ?: 0
                        return if (h in 0..23 && mi in 0..59) startOfDay(dayMs) + (h * 60 + mi) * 60_000L else null }
                    val i = at(inT); val o = if (outT.isBlank()) null else at(outT)
                    if (i == null || (outT.isNotBlank() && (o == null || o <= i))) { err = "Write times like 09:30 and 18:30 (out after in)."; return@Btn }
                    val data = (ex?.d?.let { JSONObject(it.toString()) } ?: AttData.entry().put("method", "edit").put("markedBy", Engine.store.me))
                    data.put("inAt", SwiftDate.from(i)); if (o != null) data.put("outAt", SwiftDate.from(o)) else data.remove("outAt"); data.remove("more")
                    val rec = ex?.let { Rec(it.id, it.conv, it.owner, it.by, it.created, JSONObject(it.p.toString()).put("d", data)) }
                        ?: Rec("atte_${m.id}_${AttData.key(dayMs)}_${newID().take(6)}", "", Engine.store.me, Engine.store.me, System.currentTimeMillis(), JSONObject().put("d", data))
                    bg { Engine.sync.attSaveEntry(company, m, rec, dayMs, "") }; Toast.show("Times saved for ${name(m)}"); markDay = null
                } }
            }
        }
    }
}

/** The owner's rule for punching from computers, and approving this PC as an office computer. */
@Composable
private fun PcPunchDialog(company: Rec, onClose: () -> Unit) {
    val c = company.d
    var rule by remember { mutableStateOf(pcRule(c)) }
    var thisPc by remember { mutableStateOf(pcApproved(c)) }
    val owner = c.optString("ownerID") == Engine.store.me
    Sheet("Punching from computers", onClose, 560) {
        Text("Staff who install iTeam on their own laptop could punch from home. Choose what this company allows. The kiosk is not affected.", color = Look.soft, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        listOf("off" to "Off — phones and the kiosk only (safest)", "approved" to "Only from approved office computers", "any" to "From any computer").forEach { (id, label) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().androidxClick { if (owner) rule = id }) {
                RadioButton(rule == id, { if (owner) rule = id }); Text(label, color = Look.ink)
            }
        }
        if (rule == "approved") Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Checkbox(thisPc, { if (owner) thisPc = it }); Text("This computer is an approved office computer", color = Look.ink)
        }
        if (!owner) Text("Only the owner can change this.", color = Look.orangeText, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        Text("Phones don't show this setting yet; it is kept with the company and applies to every iTeam PC.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(14.dp))
        ButtonBar { SoftBtn("Cancel") { onClose() }; Spacer(Modifier.width(8.dp))
            Btn("Save", enabled = owner) {
                val d = JSONObject(c.toString()).put("pcPunch", rule)
                val list = (c.optJSONArray("pcDevices")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()).toMutableSet()
                if (thisPc) list += pcID() else list -= pcID()
                d.put("pcDevices", JSONArray(list.toList()))
                bg { Engine.sync.attSaveCompany(company, d) }; Toast.show("Saved"); onClose()
            } }
    }
}

@Composable
private fun SetPinDialog(m: Rec, company: Rec, onDone: (Boolean) -> Unit) {
    var pin by remember { mutableStateOf("") }
    Sheet("Kiosk PIN · ${name(m)}", { onDone(false) }, 420) {
        Text("6 digits. ${name(m)} types it at the kiosk to punch.", color = Look.soft, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6) }, label = { Text("New PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        Spacer(Modifier.height(12.dp))
        ButtonBar { SoftBtn("Cancel") { onDone(false) }; Spacer(Modifier.width(8.dp))
            Btn("Save", enabled = pin.length == 6) { val d = JSONObject(m.d.toString()).put("pinHash", kioskPinHash(pin)); bg { Engine.sync.attSaveMember(company, m, d) }; onDone(true) } }
    }
}

@Composable
private fun StartKioskDialog(company: Rec, onClose: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    Sheet("Kiosk for ${company.d.optString("name")}", onClose, 460) {
        Text("This PC becomes the punch-in screen: full screen, staff tap their name and type their own PIN. Set an exit PIN now — it's needed to leave the kiosk.",
            color = Look.soft, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("Exit PIN (4–8 digits)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        Spacer(Modifier.height(12.dp))
        ButtonBar { SoftBtn("Cancel") { onClose() }; Spacer(Modifier.width(8.dp))
            Btn("Start kiosk", enabled = pin.length >= 4) {
                Engine.store.setSecret("pc.kioskExit", kioskPinHash(pin)); Engine.store.setPref("pc.kiosk", company.id); Engine.kiosk.value = company.id; onClose()
            } }
    }
}

/** Full-screen punch screen. Stays on the PC across restarts until the exit PIN is typed. */
@Composable
fun KioskScreen(companyID: String) {
    val tick by Engine.tick
    val company = remember(tick, companyID) { Engine.store.attRec(companyID) }
    var clock by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); clock = System.currentTimeMillis() } }
    var who by remember { mutableStateOf<Rec?>(null) }
    var pin by remember { mutableStateOf("") }
    var banner by remember { mutableStateOf("") }
    var bannerOk by remember { mutableStateOf(true) }
    var exit by remember { mutableStateOf(false) }
    var exitPin by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    val fails = remember { mutableStateMapOf<String, Pair<Int, Long>>() }
    LaunchedEffect(banner) { if (banner.isNotEmpty()) { delay(4000); banner = "" } }
    LaunchedEffect(who) { if (who != null) { delay(30_000); who = null; pin = "" } }   // walked away mid-PIN
    if (company == null) { Engine.kiosk.value = null; return }
    val people = remember(tick, companyID) { members(companyID) }

    GlassBackground {
        Column(Modifier.fillMaxSize().padding(28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(company.d.optString("name"), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Look.ink)
                    Text("Tap your name, then type your PIN to punch in or out", color = Look.soft, fontSize = 16.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(hm(clock), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Look.accText)
                    Text(day(clock), color = Look.soft)
                }
                Spacer(Modifier.width(16.dp))
                TextButton({ exit = true; exitPin = "" }) { Text("Exit", color = Look.soft) }
            }
            if (banner.isNotEmpty()) Text(banner, Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(if (bannerOk) Green else Red).padding(16.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(query, { query = it }, placeholder = { Text("Find your name") }, singleLine = true, modifier = Modifier.width(360.dp))
            Spacer(Modifier.height(14.dp))
            LazyVerticalGrid(GridCells.Adaptive(200.dp), Modifier.fillMaxSize()) {
                items(people.filter { query.isBlank() || name(it).contains(query, true) }, key = { it.id }) { m ->
                    val (t, col) = todayLine(m)
                    Column(Modifier.padding(6.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.75f))
                        .clickable {
                            when {
                                m.d.optString("pinHash").isEmpty() -> { bannerOk = false; banner = "${name(m)} has no kiosk PIN yet — ask the admin to set one." }
                                (fails[m.id]?.second ?: 0) > System.currentTimeMillis() && (fails[m.id]?.first ?: 0) >= 5 -> { bannerOk = false; banner = "Too many wrong PINs — try again in 15 minutes." }
                                else -> { who = m; pin = "" }
                            }
                        }.padding(16.dp)) {
                        Text(name(m), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Look.ink)
                        Text(t, color = col, fontSize = 13.sp)
                    }
                }
            }
        }
    }

    who?.let { m ->
        Dialog(onCloseRequest = { who = null }) {
            Column(Modifier.width(380.dp).clip(RoundedCornerShape(22.dp)).background(Color.White).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(name(m), fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Look.ink)
                Text("Type your PIN", color = Look.soft)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(pin, { p ->
                    pin = p.filter(Char::isDigit).take(6)
                    if (pin.length == 6) {
                        if (kioskPinHash(pin) == m.d.optString("pinHash")) {
                            fails.remove(m.id); who = null; pin = ""
                            val nm = name(m)
                            Thread {
                                val r = runCatching { Engine.sync.attPunch(m, company) }.getOrElse { it.message ?: "Not saved — try again" }
                                bannerOk = r in listOf("in", "out"); banner = punchResult(r, nm); Engine.tick.intValue++
                            }.start()
                        } else {
                            val n = (fails[m.id]?.first ?: 0) + 1
                            fails[m.id] = n to System.currentTimeMillis() + 15 * 60_000
                            pin = ""
                            if (n >= 5) { who = null; bannerOk = false; banner = "Too many wrong PINs — locked for 15 minutes." }
                        }
                    }
                }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.width(200.dp))
                TextButton({ who = null }) { Text("Cancel") }
            }
        }
    }
    if (exit) Dialog(onCloseRequest = { exit = false }) {
        Column(Modifier.width(360.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(22.dp)) {
            Text("Leave the kiosk", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Look.ink)
            OutlinedTextField(exitPin, { exitPin = it.filter(Char::isDigit).take(8) }, label = { Text("Exit PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row(Modifier.padding(top = 12.dp)) {
                Spacer(Modifier.weight(1f)); TextButton({ exit = false }) { Text("Cancel") }
                Button({
                    if (kioskPinHash(exitPin) == Engine.store.secret("pc.kioskExit")) { Engine.store.setPref("pc.kiosk", null); Engine.kiosk.value = null; exit = false }
                    else exitPin = ""
                }) { Text("Leave") }
            }
        }
    }
}
