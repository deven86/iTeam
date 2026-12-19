package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONObject
import java.util.Calendar

// Roster on the PC (18 Dec 2026): the same records as the phones (attendance records of kind "roster"). On a wide screen
// the day is a real timeline — every person a row, every half-hour a column — so a manager sees and fills the whole team.

private sealed class RD {
    data class Edit(val existing: String, val member: String, val day: Long, val start: Int, val repeat: Int = 0) : RD()
    data class Slot(val id: String) : RD()
    data class Cover(val id: String) : RD()
    data class NewCover(val member: String, val day: String, val toDay: String) : RD()
    data class Close(val day: String) : RD()
    object Template : RD()
    object Suggest : RD()
    object Copy : RD()
}

private fun stateColor(s: Int): Color = when (s) { 1 -> ROk; 2 -> RWarn; 3 -> RBad; 4 -> RLeaveC; else -> Color(0xFF9AA0A6) }
private fun slotColor(s: RSlot): Color = when (s.status) { "done" -> ROk; "waiting" -> RWarn; "declined" -> RBad; else -> if (s.tag == "Break") Color(0xFF9AA0A6) else Look.acc }
private fun hhmm(m: Int) = "%02d:%02d".format(minOf(m, 1440) / 60 % 25, m % 60)
private fun parseHm(s: String): Int? { val p = s.trim().split(":", "."); val h = p.getOrNull(0)?.toIntOrNull() ?: return null; val mi = p.getOrNull(1)?.toIntOrNull() ?: 0
    return if (h in 0..24 && mi in 0..59 && h * 60 + mi <= 1440) h * 60 + mi else null }

@Composable
fun RosterTab() {
    val tick by Engine.tick
    val me = Engine.store.me
    val companies = remember(tick) {
        val mine = Engine.store.attList().filter { it.ak == "member" && !it.deleted && it.d.optString("userID") == me && (!it.d.has("accepted") || it.d.optBoolean("accepted")) }.map { it.s("companyID") }.toSet()
        Engine.store.attList().filter { it.ak == "company" && !it.deleted && (isStaff(it.d, me) || it.id in mine) }.sortedBy { it.d.optString("name") }
    }
    var companyID by remember { mutableStateOf(Engine.store.pref("activeCompanyID")) }
    val company = companies.firstOrNull { it.id == companyID } ?: companies.firstOrNull()
    var mode by remember { mutableStateOf(ShotStart.rosterMode ?: Engine.store.pref("roster.mode", "day")) }
    var date by remember { mutableStateOf(AttData.date(AttData.key(System.currentTimeMillis()))) }
    var person by remember { mutableStateOf("") }
    var dialog by remember { mutableStateOf<RD?>(null) }

    if (company == null) {
        Box(Modifier.fillMaxSize().padding(24.dp)) { GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp)) {
            Title("Roster")
            Text("Plan every half-hour of the day for yourself or your team: daily, weekly, monthly and yearly. People accept the work, mark it done, and the admin closes the day.",
                Modifier.padding(vertical = 10.dp), color = Look.soft)
            Btn("Just for me — my own roster") {
                bg { val id = Engine.sync.attCreateCompany("My work", 570, 1110, listOf(1)); Engine.store.setPref("activeCompanyID", id)
                    Engine.store.attRec(id)?.let { c -> val parts = Engine.store.myName.trim().split(" ", limit = 2)
                        Engine.sync.attSaveMember(c, null, AttData.member(me, parts.firstOrNull().orEmpty().ifEmpty { "Me" }, parts.getOrNull(1).orEmpty(), "").put("accepted", true)) } }
            }
            Text("For a team, create the company and add people in Attendance first. The same company and people appear here.", Modifier.padding(top = 10.dp), color = Look.soft, fontSize = 12.sp)
        } } }
        return
    }
    val b = remember(tick, company.id, AttData.key(date)) { RBoard(company, date) }
    val sel = if (b.isStaff) person else b.myMember
    val dayKey = AttData.key(date)
    val today = AttData.key(System.currentTimeMillis())
    fun perform(a: RAct) {
        when (a) {
            is RAct.Slot -> dialog = RD.Slot(a.id)
            is RAct.Cover -> dialog = RD.Cover(a.id)
            is RAct.Handover -> dialog = RD.NewCover(a.member, a.day, a.toDay)
            is RAct.Close -> dialog = RD.Close(a.day)
            is RAct.Goto -> { if (b.isStaff) person = a.member; date = AttData.date(a.day); mode = "day"; dialog = null }
        }
    }
    fun step(n: Int) { date = when (mode) { "week" -> rAdd(date, Calendar.DAY_OF_YEAR, 7 * n); "month" -> rAdd(date, Calendar.MONTH, n); "year" -> rAdd(date, Calendar.YEAR, n); else -> rAdd(date, Calendar.DAY_OF_YEAR, n) } }
    val title = when (mode) {
        "week" -> rWeek(date).let { rFmt(it[0], "d MMM") + " – " + rFmt(it[6], "d MMM yyyy") }
        "month" -> rFmt(date, "MMMM yyyy"); "year" -> rFmt(date, "yyyy")
        else -> rFmt(date, "EEEE d MMMM yyyy") + b.dayNote(date).let { if (it.isEmpty()) "" else "  $it" }
    }
    val scope = b.slots.filter { sel.isEmpty() || it.memberID == sel }
    val who = if (sel.isEmpty()) b.people.map { it.id } else listOf(sel)

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Roster"); Spacer(Modifier.width(14.dp))
            if (companies.size > 1) { Pick("", companies.map { it.id to it.d.optString("name") }, company.id, Modifier.width(320.dp)) { companyID = it; person = ""; Engine.store.setPref("activeCompanyID", it) }; Spacer(Modifier.weight(1f)) }
            else { Text(company.d.optString("name"), color = Look.soft); Spacer(Modifier.weight(1f)) }
            SoftBtn("Week PDF") { rosterWeekPdf(b, company, date, if (!b.isStaff) b.people.filter { it.id == b.myMember } else if (person.isEmpty()) b.people else b.people.filter { it.id == person }) }
            Spacer(Modifier.width(8.dp))
            Btn("Add work") { val m = sel.ifEmpty { b.myMember }; dialog = RD.Edit("", m, date, b.slots(m, dayKey).maxOfOrNull { it.end } ?: b.dutyStart) }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Planned · " + rFmt(date, "d MMM"), Roster.hours(who.sumOf { b.minutes(it, dayKey) }), Look.accText, Modifier.weight(1f), 0)
            StatTile("Waiting to accept", "${scope.count { it.status == "waiting" && it.day >= today }}", Look.orange, Modifier.weight(1f), 50)
            StatTile("Not marked done", "${scope.count { it.status == "accepted" && it.day <= today && it.day !in b.closed }}", Look.blue, Modifier.weight(1f), 100)
            StatTile("Vacant spots", "${b.vacant.size}", Look.red, Modifier.weight(1f), 150)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Choice(listOf("day" to "Day", "week" to "Week", "month" to "Month", "year" to "Year"), mode) { mode = it; Engine.store.setPref("roster.mode", it) }
            Spacer(Modifier.width(14.dp))
            SoftBtn("‹") { step(-1) }
            Text(title, Modifier.padding(horizontal = 10.dp), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            SoftBtn("›") { step(1) }; Spacer(Modifier.width(8.dp)); SoftBtn("Today") { date = AttData.date(today) }
        }
        if (b.isStaff) Choice(listOf("" to "Everyone") + b.people.map { it.id to it.name }, person) { person = it }
        Choice(listOfNotNull("tpl" to "✨ Ready-made day", "copy" to "Copy last week", "cover" to "🤝 Hand over charge",
            if (b.isStaff) "close" to "🔒 Close day" else null, if (b.isStaff) "sug" to "💡 Suggestions (${b.suggestions.size})" else null), "") { a ->
            dialog = when (a) { "tpl" -> RD.Template; "copy" -> RD.Copy; "cover" -> RD.NewCover(sel.ifEmpty { b.myMember }, dayKey, dayKey); "close" -> RD.Close(dayKey); else -> RD.Suggest }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(2.2f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                when (mode) {
                    "week" -> WeekView(b, date, sel, { person = it }) { d -> date = d; mode = "day" }
                    "month" -> MonthView(b, date, sel) { d -> date = d; mode = "day" }
                    "year" -> YearView(b, date, sel) { d -> date = d; mode = "month" }
                    else -> if (sel.isEmpty()) DayBoard(b, date, { person = it }) { dialog = it } else PersonDay(b, company, date, sel) { dialog = it }
                }
                Spacer(Modifier.height(30.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                val notes = b.attention.take(10) + b.suggestions.take(if (b.attention.size >= 6) 1 else 3)
                GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                    CardTitle("Needs attention (${notes.size})")
                    if (notes.isEmpty()) Text("Nothing waiting. ✓", color = Look.soft, fontSize = 13.sp)
                    notes.forEach { n -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).androidxClick { perform(n.act) }.padding(vertical = 6.dp, horizontal = 4.dp)) {
                        Text(n.icon, Modifier.width(26.dp)); Text(n.text, Modifier.weight(1f), color = when (n.tint) { 2 -> Look.redText; 1 -> Look.orangeText; else -> Look.ink }, fontSize = 13.sp) } }
                } }
                if (b.isStaff && b.vacant.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                        CardTitle("Vacant spots (${b.vacant.size})")
                        b.vacant.forEach { v ->
                            Text("${Roster.span(v.slot.start, v.slot.end)} · ${v.slot.label}", Modifier.padding(top = 8.dp), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("${v.slot.name} — ${v.why}", color = Look.redText, fontSize = 12.sp)
                            if (v.suggest.isEmpty()) Text("Nobody is free in these hours.", color = Look.soft, fontSize = 12.sp)
                            v.suggest.forEach { p -> Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name + (if (p.visiting) " · visiting" else "") + (if (b.punches[p.id] != null) " · in" else ""), Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                                SoftBtn("Allot") { val old = Engine.store.attRec(v.slot.id)
                                    if (old != null) bg {
                                        val n = JSONObject(old.d.toString()).put("userID", p.userID).put("name", p.name).put("accept", if (p.userID == b.me) 1 else 0)
                                            .put("done", false).put("reason", "").put("notes", old.d.optString("notes").let { if (it.isEmpty()) "" else it + "\n" } + "Allotted in place of ${v.slot.name}")
                                        Engine.sync.rosterSave(company, p.id, v.slot.day, null, n, loud = true)
                                        Engine.sync.rosterSave(company, old.s("memberID"), old.s("day"), old, old.d, deleted = true) }; Toast.show("Allotted to ${p.name}") }
                            } }
                        }
                        Text("Free people: present and not rostered in those hours, regular staff first, least work this week. They are asked to accept.", Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 11.sp)
                    } }
                }
            }
        }
    }

    when (val d = dialog) {
        is RD.Edit -> EditWorkSheet(b, company, d) { dialog = null }
        is RD.Slot -> SlotSheet(b, company, d.id, { s -> dialog = RD.Edit(s.id, s.memberID, AttData.date(s.day), s.start) }) { dialog = null }
        is RD.Cover -> CoverSheet(b, company, d.id, "", "", "") { dialog = null }
        is RD.NewCover -> CoverSheet(b, company, "", d.member, d.day, d.toDay) { dialog = null }
        is RD.Close -> CloseSheet(b, company, d.day) { dialog = null }
        RD.Template -> TemplateSheet(b, company, date, sel.ifEmpty { b.myMember }) { dialog = null }
        RD.Suggest -> Sheet("Smart suggestions", { dialog = null }, 560) {
            if (b.suggestions.isEmpty()) Text("Nothing to fix: no clashes, long days, unset days or uncovered hours this week.", color = Look.ink)
            b.suggestions.forEach { n -> Row(Modifier.fillMaxWidth().androidxClick { perform(n.act) }.padding(vertical = 6.dp)) { Text(n.icon, Modifier.width(26.dp)); Text(n.text, color = Look.ink, fontSize = 13.sp) } }
            Text("From simple rules: clashes, days over 10 hours, weeks over 48 hours, days not set, empty half-hours, uneven load and hours with nobody on work.", Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 12.sp)
            ButtonBar { SoftBtn("Close") { dialog = null } }
        }
        RD.Copy -> Sheet("Copy last week's roster into this week?", { dialog = null }, 480) {
            Text("Work already entered this week is kept. People are asked to accept the copied work.", color = Look.ink)
            ButtonBar { SoftBtn("Cancel") { dialog = null }
                Btn("Copy last week") { val w = if (sel.isEmpty()) b.people else b.people.filter { it.id == sel }; val dt = date; bg { rosterCopyWeek(b, company, dt, w) }; Toast.show("Copied"); dialog = null } }
        }
        null -> {}
    }
}

// ───────────────────────── Day: the whole team on a timeline ─────────────────────────

@Composable
private fun DayBoard(b: RBoard, date: Long, pickPerson: (String) -> Unit, open: (RD) -> Unit) {
    val k = AttData.key(date)
    if (b.people.isEmpty()) { Text("Add people to the company in Attendance.", color = Look.soft); return }
    val w0 = b.people.minOf { b.window(it.id, k).first }; val w1 = b.people.maxOf { b.window(it.id, k).second }
    val cols = ((w1 - w0) / 30).coerceAtLeast(1)
    GlassCard(Modifier.fillMaxWidth()) { BoxWithConstraints(Modifier.padding(12.dp)) {
        val nameW = 160.dp; val cell = (maxWidth - nameW - 60.dp) / cols
        Column {
            Row { Spacer(Modifier.width(nameW)); (0 until cols).forEach { i -> val t = w0 + i * 30
                Text(if (t % 60 == 0) Roster.time(t).replace(":00", "") else "", Modifier.width(cell), color = Look.soft, fontSize = 10.sp, maxLines = 1) }
                Text("Hours", Modifier.width(60.dp), color = Look.soft, fontSize = 10.sp, textAlign = TextAlign.End) }
            b.people.forEach { p ->
                val list = b.slots(p.id, k); val st = b.state(p.id, date)
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(nameW).androidxClick { pickPerson(p.id) }) {
                        Text(p.name, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(b.punches[p.id] ?: st.second, color = if (b.punches[p.id] != null) ROk else stateColor(st.first), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(Modifier.width(cell * cols).height(40.dp)) {
                        (0 until cols).forEach { i -> val t = w0 + i * 30
                            Box(Modifier.offset(x = cell * i).width(cell).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(4.dp))
                                .background(if (t < b.dutyStart || t >= b.dutyEnd) Look.line.copy(alpha = 0.18f) else Look.accTint.copy(alpha = 0.45f))
                                .androidxClick { if (k !in b.closed) open(RD.Edit("", p.id, date, t)) }) }
                        b.leave(p.id, k)?.let { Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(RLeaveC.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                            Text(if (it.status == "approved") "On leave" else "Leave applied", color = RLeaveC, fontSize = 11.sp) } }
                        list.forEach { s -> val a = (maxOf(s.start, w0) - w0) / 30f; val e = (minOf(s.end, w1) - w0) / 30f
                            if (e > a) { val c = slotColor(s)
                                Box(Modifier.offset(x = cell * a).width(cell * (e - a)).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(6.dp)).background(c.copy(alpha = if (s.status == "declined") 0.25f else 0.85f))
                                    .androidxClick { open(RD.Slot(s.id)) }.padding(horizontal = 5.dp), contentAlignment = Alignment.CenterStart) {
                                    Text((if (s.status == "done") "✓ " else if (s.status == "waiting") "⏳ " else "") + s.label.ifEmpty { s.tag }, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) } }
                        }
                    }
                    Text(Roster.hours(b.minutes(p.id, k)), Modifier.width(60.dp), color = Look.ink, fontSize = 12.sp, textAlign = TextAlign.End)
                }
            }
            Text("Click an empty half-hour to add work for that person · click work to see it, accept, mark done or change · click a name for their day.",
                Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 11.sp)
            Row(Modifier.padding(top = 6.dp)) { listOf("Accepted" to Look.acc, "Waiting" to RWarn, "Done" to ROk, "Declined" to RBad, "Break" to Color(0xFF9AA0A6), "Leave" to RLeaveC).forEach { (l, c) ->
                Box(Modifier.size(10.dp).clip(CircleShape).background(c)); Text(" $l   ", color = Look.soft, fontSize = 11.sp) } }
        }
    } }
}

/** One person's day: every half-hour as a row (like the phones). */
@Composable
private fun PersonDay(b: RBoard, company: Rec, date: Long, sel: String, open: (RD) -> Unit) {
    val k = AttData.key(date); val list = b.slots(sel, k); val w = b.window(sel, k); val closed = k in b.closed
    GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardTitle((b.person(sel)?.name ?: "Roster") + " · " + Roster.hours(b.minutes(sel, k))); Spacer(Modifier.weight(1f))
            if (!closed && list.any { it.status == "accepted" }) SoftBtn("✓ Mark everything done") { val o = list.filter { it.status == "accepted" }; bg { rosterMarkDone(company, o) } }
            Spacer(Modifier.width(6.dp)); SoftBtn("Set the whole week") { open(RD.Edit("", sel, rWeek(date)[0], b.dutyStart, 1)) }
        }
        b.punches[sel]?.let { Text("🕘 $it", color = ROk, fontSize = 12.sp) }
        b.leave(sel, k)?.let { Text("🌴 " + if (it.status == "approved") "On leave this day" else "Leave applied for this day", color = RLeaveC, fontSize = 12.sp) }
        b.cover(sel, k)?.let { cv -> Text("🤝 " + if (cv.status == "accepted") "${cv.toName} is in charge" else "Asked ${cv.toName} to take charge — waiting", Modifier.androidxClick { open(RD.Cover(cv.id)) }, color = Look.accText, fontSize = 12.sp) }
        Spacer(Modifier.height(6.dp))
        (w.first until w.second step 30).forEach { t ->
            val s = list.firstOrNull { it.status != "declined" && it.start < t + 30 && t < it.end } ?: list.firstOrNull { it.start < t + 30 && t < it.end }
            val color = if (s == null) Look.line else slotColor(s)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).androidxClick { if (s != null) open(RD.Slot(s.id)) else if (!closed) open(RD.Edit("", sel, date, t)) }.padding(vertical = 3.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(Roster.time(t), Modifier.width(80.dp), color = Look.soft, fontSize = 12.sp)
                Box(Modifier.width(4.dp).height(28.dp).clip(RoundedCornerShape(2.dp)).background(color)); Spacer(Modifier.width(10.dp))
                if (s == null) Text("Not set — click to add", Modifier.weight(1f), color = Look.soft, fontSize = 12.sp)
                else if (t == s.start / 30 * 30) Column(Modifier.weight(1f)) { Text(s.label.ifEmpty { s.tag }, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("${s.tag} · ${Roster.span(s.start, s.end)}" + (if (s.linkTitle.isNotEmpty()) " · 🔗 ${s.linkTitle}" else ""), color = Look.soft, fontSize = 11.sp) }
                else Text("", Modifier.weight(1f))
                if (s != null && t == s.start / 30 * 30) Text(when (s.status) { "done" -> "✓ Done"; "waiting" -> "⏳ Waiting"; "declined" -> "✗ Declined"; else -> "○" }, color = color, fontSize = 12.sp)
            }
        }
        val g = b.gaps(sel, k)
        Text(if (closed) "This day is closed by the admin." else if (g > 0) "$g half-hour${if (g == 1) "" else "s"} inside the day still not set." else "Click an empty half-hour to add work. Click work to accept it or mark it done.",
            Modifier.padding(top = 8.dp), color = if (g > 0 && !closed) Look.orangeText else Look.soft, fontSize = 12.sp)
    } }
}

@Composable
private fun WeekView(b: RBoard, date: Long, sel: String, pick: (String) -> Unit, openDay: (Long) -> Unit) {
    val week = rWeek(date)
    GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
        val people = if (sel.isEmpty()) b.people else b.people.filter { it.id == sel }
        CardTitle((if (sel.isEmpty()) "Everyone" else people.firstOrNull()?.name ?: "") + " · hours per day")
        Row(Modifier.padding(top = 8.dp)) { Spacer(Modifier.weight(2f)); week.forEach { d -> Column(Modifier.weight(1f).androidxClick { openDay(d) }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(rFmt(d, "EEE"), color = if (b.isOff(d)) Look.soft else Look.ink, fontWeight = FontWeight.Bold, fontSize = 12.sp); Text(rFmt(d, "d MMM"), color = Look.soft, fontSize = 11.sp) } }
            Text("Week", Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.Center) }
        people.forEach { p -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(p.name, Modifier.weight(2f).androidxClick { pick(p.id) }, color = Look.ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            week.forEach { d -> val m = b.minutes(p.id, AttData.key(d)); val st = b.state(p.id, d)
                Column(Modifier.weight(1f).padding(2.dp).clip(RoundedCornerShape(8.dp)).background(stateColor(st.first).copy(alpha = if (st.first == 0) 0.06f else 0.14f)).androidxClick { pick(p.id); openDay(d) }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (m == 0) (if (st.first == 4) "Leave" else "–") else rHoursShort(m) + " h", color = stateColor(st.first), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text(st.second, color = Look.soft, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
            Text(Roster.hours(week.sumOf { b.minutes(p.id, AttData.key(it)) }), Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.Center)
        } }
        Text("Green: set · Orange: gaps or waiting · Red: not set · Purple: leave · Grey: off or closed. Click a day to open it.", Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 11.sp)
    } }
    Spacer(Modifier.height(14.dp))
    val totals = (if (sel.isEmpty()) b.people else b.people.filter { it.id == sel }).map { p -> p.name.substringBefore(' ') to week.sumOf { b.minutes(p.id, AttData.key(it)) } / 60.0 }
    Row { ChartCard(ChartData(ChartData.Kind.BAR, "Hours this week", totals.map { it.first }, totals.map { it.second }), Modifier.weight(1f), 0, 180)
        Spacer(Modifier.width(14.dp))
        val all = b.slots.filter { it.day in week.map { d -> AttData.key(d) } && (sel.isEmpty() || it.memberID == sel) }
        ChartCard(ChartData(ChartData.Kind.PIE, "Work status", listOf("Done", "Accepted", "Waiting", "Declined"), listOf("done", "accepted", "waiting", "declined").map { s -> all.count { it.status == s }.toDouble() }),
            Modifier.weight(1f), 100, 180) }
}

@Composable
private fun MonthView(b: RBoard, date: Long, sel: String, openDay: (Long) -> Unit) {
    val days = rMonth(date)
    val lead = (Calendar.getInstance().apply { timeInMillis = days[0] }.get(Calendar.DAY_OF_WEEK) + 5) % 7
    val cells: List<Long?> = List(lead) { null } + days
    fun mins(k: String) = if (sel.isEmpty()) b.people.sumOf { b.minutes(it.id, k) } else b.minutes(sel, k)
    fun state(ms: Long): Int { if (sel.isNotEmpty()) return b.state(sel, ms).first; if (AttData.key(ms) in b.closed) return 5
        val st = b.people.map { b.state(it.id, ms).first }; return if (3 in st && st.any { it == 1 || it == 2 }) 2 else (st.maxOrNull() ?: 0) }
    GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
        CardTitle((if (sel.isEmpty()) "Everyone" else b.person(sel)?.name ?: "") + " · " + Roster.hours(days.sumOf { mins(AttData.key(it)) }) + " this month")
        Row(Modifier.padding(top = 8.dp)) { listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach { Text(it, Modifier.weight(1f), color = Look.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) } }
        cells.chunked(7).forEach { row -> Row { row.forEach { d ->
            if (d == null) Spacer(Modifier.weight(1f)) else { val k = AttData.key(d); val m = mins(k); val st = state(d)
                Column(Modifier.weight(1f).padding(3.dp).height(64.dp).clip(RoundedCornerShape(10.dp)).background(if (k == AttData.key(System.currentTimeMillis())) Look.accTint else Look.t.card)
                    .androidxClick { openDay(d) }.padding(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text(rFmt(d, "d"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp); Spacer(Modifier.weight(1f))
                        if (st != 0) Box(Modifier.size(8.dp).clip(CircleShape).background(stateColor(st))) }
                    Text(if (m == 0) "" else rHoursShort(m) + " h", color = Look.soft, fontSize = 11.sp)
                    b.holiday(k)?.let { Text("🎌 $it", color = Look.accText, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                } }
        }; repeat(7 - row.size) { Spacer(Modifier.weight(1f)) } } }
        Text("Green: set · Orange: gaps or waiting · Red: not set · Purple: leave · Grey: closed. Click a day to open it.", Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 11.sp)
    } }
}

@Composable
private fun YearView(b: RBoard, date: Long, sel: String, openMonth: (Long) -> Unit) {
    val year = rFmt(date, "yyyy")
    val scope = b.slots.filter { (sel.isEmpty() || it.memberID == sel) && it.day.startsWith("$year-") }
    val byMonth = scope.groupBy { it.day.take(7) }
    GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
        CardTitle((if (sel.isEmpty()) "Everyone" else b.person(sel)?.name ?: "") + " · " + Roster.hours(scope.sumOf { it.minutes }) + " · " + year)
        (1..12).chunked(4).forEach { row -> Row { row.forEach { m ->
            val key = year + "-" + (if (m < 10) "0$m" else "$m"); val list = byMonth[key] ?: emptyList(); val first = AttData.date("$key-01")
            Column(Modifier.weight(1f).padding(4.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).androidxClick { openMonth(first) }.padding(12.dp)) {
                Text(rFmt(first, "MMMM"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(Roster.hours(list.sumOf { it.minutes }), color = Look.accText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(if (list.isEmpty()) "Nothing entered" else "${list.count { it.status == "done" }} of ${list.size} done · ${b.closed.count { it.startsWith(key) }} closed", color = Look.soft, fontSize = 11.sp)
            } } } }
    } }
}

// ───────────────────────── Sheets ─────────────────────────

@Composable
private fun PeoplePick(b: RBoard, chosen: Set<String>, toggle: (String) -> Unit) {
    Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
        b.people.forEach { p -> Row(Modifier.fillMaxWidth().androidxClick { toggle(p.id) }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(p.id in chosen, { toggle(p.id) }); Text(p.name + (if (p.role.isNotEmpty()) " · " + p.role else ""), color = Look.ink, fontSize = 13.sp) } }
    }
}

@Composable
private fun EditWorkSheet(b: RBoard, company: Rec, e: RD.Edit, onClose: () -> Unit) {
    val old = remember { if (e.existing.isEmpty()) null else Engine.store.attRec(e.existing) }
    val isEdit = old != null
    var title by remember { mutableStateOf(old?.d?.optString("title") ?: "") }
    var tag by remember { mutableStateOf(old?.d?.optString("tag")?.ifEmpty { "Work" } ?: "Work") }
    var notes by remember { mutableStateOf(old?.d?.optString("notes") ?: "") }
    var spot by remember { mutableStateOf(old?.d?.optString("spot") ?: "") }
    var start by remember { mutableStateOf(hhmm(minOf(old?.d?.optInt("start") ?: e.start, 1410))) }
    var end by remember { mutableStateOf(hhmm(old?.d?.optInt("end") ?: minOf(e.start + (if (e.repeat == 1) 60 else 30), 1440))) }
    var day by remember { mutableStateOf(e.day) }
    var repeat by remember { mutableIntStateOf(e.repeat) }
    var members by remember { mutableStateOf(if (e.member.isEmpty()) emptySet() else setOf(e.member)) }
    var link by remember { mutableStateOf(old?.d?.optString("link") ?: "") }
    var linkTitle by remember { mutableStateOf(old?.d?.optString("linkTitle") ?: "") }
    var holidayOk by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val repeats = listOf("Only this day", "Every working day this week", "Every working day this month", "Every working day for 3 months", "Every working day until the end of the year")
    val s = parseHm(start); val en = parseHm(end)
    fun days(): List<Long> {
        val st = AttData.date(AttData.key(day))
        val last = when (if (isEdit) 0 else repeat) { 1 -> rWeek(st).last(); 2 -> rMonth(st).last(); 3 -> rAdd(st, Calendar.MONTH, 3)
            4 -> Calendar.getInstance().apply { timeInMillis = st; set(Calendar.MONTH, 11); set(Calendar.DAY_OF_MONTH, 31) }.timeInMillis; else -> return listOf(st) }
        val out = mutableListOf<Long>(); var d = st
        while (d <= last && out.size < 370) { if (!b.isOff(d)) out.add(d); d = rAdd(d, Calendar.DAY_OF_YEAR, 1) }
        return out
    }
    val clash = if (s == null || en == null) 0 else members.count { m -> b.slots(m, AttData.key(day)).any { it.id != e.existing && it.status != "declined" && it.tag != "Break" && it.start < en && s < it.end } }
    val hName = if (isEdit || repeat == 0) b.holiday(AttData.key(day)) else null
    Sheet(if (isEdit) "Change work" else "Add work", onClose, 620) {
        Text("What has to be done", color = Look.soft, fontSize = 12.sp); Field(title, { title = it }, "e.g. Counter, Site visit, Drafting", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp)); Text("Spot / place (optional)", color = Look.soft, fontSize = 12.sp); Field(spot, { spot = it }, "Desk, counter, site…", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp)); Text("Kind", color = Look.soft, fontSize = 12.sp); Choice(Roster.tags.map { it to it }, tag) { tag = it }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoftBtn("‹") { day = rAdd(day, Calendar.DAY_OF_YEAR, -1) }; Text(rFmt(day, "EEE d MMM yyyy"), Modifier.padding(horizontal = 10.dp), color = Look.ink, fontWeight = FontWeight.SemiBold); SoftBtn("›") { day = rAdd(day, Calendar.DAY_OF_YEAR, 1) }
            Spacer(Modifier.width(16.dp)); Text("From", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.width(6.dp)); Field(start, { start = it }, "09:30", Modifier.width(90.dp))
            Spacer(Modifier.width(10.dp)); Text("To", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.width(6.dp)); Field(end, { end = it }, "18:30 or 24:00", Modifier.width(110.dp))
        }
        if (!isEdit) { Spacer(Modifier.height(6.dp)); Text("Repeat", color = Look.soft, fontSize = 12.sp); Choice(repeats.indices.map { it to repeats[it] }, repeat) { repeat = it } }
        Text(if (s == null || en == null || en <= s) "Write times as 24-hour like 09:30 and 18:30 (end after start; 24:00 = midnight)."
            else if (clash > 0) "⚠ Clashes with other work at this time for $clash ${if (clash == 1) "person" else "people"}."
            else "${Roster.hours(en - s)} per day × ${days().size} day${if (days().size == 1) "" else "s"}.", Modifier.padding(vertical = 6.dp),
            color = if (clash > 0 || s == null || en == null || en <= s) Look.orangeText else Look.soft, fontSize = 12.sp)
        hName?.let { h -> if (tag != "Holiday duty") Text("🎌 ${rFmt(day, "d MMM")} is a company holiday ($h). Saving asks: give it as holiday duty (counted separately) or anyway.", color = Look.orangeText, fontSize = 12.sp) }
        Text("Notes (optional)", color = Look.soft, fontSize = 12.sp); Field(notes, { notes = it }, "Notes", Modifier.fillMaxWidth(), singleLine = false, minHeight = 50)
        Spacer(Modifier.height(6.dp)); Text("Link to a task " + if (linkTitle.isEmpty()) "(optional)" else "— $linkTitle", color = Look.soft, fontSize = 12.sp)
        val tasks = remember { Engine.store.taskList().filter { it.status != "done" }.sortedByDescending { it.updated }.take(12) }
        Choice(listOf("" to "None") + tasks.map { "task:" + it.id to it.title.take(28) }, link) { v -> link = v; linkTitle = tasks.firstOrNull { "task:" + it.id == v }?.title ?: ""; if (title.isBlank()) title = linkTitle }
        if (b.isStaff && !isEdit) { Spacer(Modifier.height(6.dp)); Text("For whom", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            PeoplePick(b, members) { id -> members = if (id in members) members - id else members + id }
            Text("Each person is asked to accept the work. Work you give yourself starts at once.", color = Look.soft, fontSize = 12.sp) }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar {
            SoftBtn("Cancel") { onClose() }
            if (hName != null && tag != "Holiday duty" && !holidayOk) SoftBtn("Give as holiday duty") { tag = "Holiday duty"; holidayOk = true }
            Btn(if (hName != null && tag != "Holiday duty" && !holidayOk) "Save anyway" else "Save",
                enabled = title.isNotBlank() && members.isNotEmpty() && s != null && en != null && en > s && (clash == 0 || tag == "Break")) {
                val list = days(); val chosen = b.people.filter { it.id in members }; val t = title.trim(); val a = s!!; val z = en!!
                bg {
                    val items = mutableListOf<JSONObject>(); val users = mutableSetOf<String>(); val total = chosen.size * list.size
                    for (p in chosen) for (d in list) {
                        val x = (if (old != null) JSONObject(old.d.toString()) else Roster.data("work")).put("type", "work").put("userID", p.userID).put("name", p.name)
                            .put("start", a).put("end", z).put("title", t).put("tag", tag).put("notes", notes).put("link", link).put("linkTitle", linkTitle).put("spot", spot.trim())
                            .put("accept", if (p.userID.isEmpty() || p.userID == b.me) 1 else 0).put("done", false).put("doneBy", "").put("reason", "").put("quiet", items.isNotEmpty()).put("batch", "")
                        x.remove("doneAt")
                        if (items.isEmpty() && total > 1) x.put("batch", "rostered “$t” (${Roster.span(a, z)}) for ${if (chosen.size == 1) p.name else "${chosen.size} people"} on ${list.size} day${if (list.size == 1) "" else "s"}")
                        items.add(Engine.sync.rosterItem(company.id, p.id, AttData.key(d), old, x)); users.add(p.userID)
                    }
                    rosterSendChunks(company, items, users, "🗓 $t — ${Roster.span(a, z)}")
                }
                Toast.show("Saved — $t"); onClose()
            }
        }
    }
}

@Composable
private fun SlotSheet(b: RBoard, company: Rec, id: String, edit: (RSlot) -> Unit, onClose: () -> Unit) {
    val s = b.slots.firstOrNull { it.id == id }
    if (s == null) { Sheet("Work", onClose, 420) { Text("This work was removed.", color = Look.ink); ButtonBar { SoftBtn("Close") { onClose() } } }; return }
    var reason by remember { mutableStateOf("") }
    var declining by remember { mutableStateOf(false) }
    var giving by remember { mutableStateOf(false) }
    fun update(memberID: String? = null, loud: Boolean = false, deleted: Boolean = false, change: (JSONObject) -> Unit) {
        val r = Engine.store.attRec(id) ?: return
        val d = JSONObject(r.d.toString()).put("quiet", false).put("batch", ""); change(d)
        bg { Engine.sync.rosterSave(company, memberID ?: r.s("memberID"), r.s("day"), r, d, deleted, loud) }; onClose()
    }
    val mine = s.userID == b.me; val closed = s.day in b.closed
    val rd = Engine.store.attRec(id)?.d ?: JSONObject()
    Sheet(s.label.ifEmpty { s.tag }, onClose, 540) {
        Text("${rShort(s.day)} · ${Roster.span(s.start, s.end)} · ${Roster.hours(maxOf(s.end - s.start, 0))}", color = Look.soft)
        Text("For: ${s.name} · ${s.tag}", color = Look.ink); Text("Given by: " + (if (s.by == s.userID) "Self" else s.byName), color = Look.ink)
        Text(when (s.status) { "waiting" -> "Waiting for ${s.name} to accept"; "declined" -> "Declined" + (if (s.reason.isEmpty()) "" else " — ${s.reason}")
            "done" -> "Done" + (if (s.doneBy.isEmpty()) "" else " · marked by ${s.doneBy}"); else -> "Accepted — not marked done yet" }, fontWeight = FontWeight.SemiBold, color = slotColor(s))
        if (s.notes.isNotEmpty()) Text(s.notes, Modifier.padding(top = 4.dp), color = Look.ink)
        if (s.linkTitle.isNotEmpty()) Text("🔗 Task: ${s.linkTitle}", Modifier.padding(top = 4.dp), color = Look.accText)
        b.punches[s.memberID]?.let { Text("🕘 $it", color = ROk, fontSize = 12.sp) }
        listOf("inAt" to "Punched in on this work", "outAt" to "Punched out").forEach { (k, l) -> if (rd.has(k)) Text("📸 $l · " + hm(SwiftDate.toMillis(rd.optDouble(k))) +
            " (${(rd.optJSONArray(if (k == "inAt") "photosIn" else "photosOut")?.length() ?: 0)} photo(s) — see them on the phone)", color = Look.ink, fontSize = 12.sp) }
        if (closed) Text("🔒 The day is closed.", Modifier.padding(top = 8.dp), color = Look.soft)
        else {
            if (mine && s.status == "waiting") {
                ButtonBar { SoftBtn("Decline", color = Look.redText) { declining = true }; Btn("Accept") { update { it.put("accept", 1) } } }
                if (declining) { Field(reason, { reason = it }, "Reason", Modifier.fillMaxWidth()); ButtonBar { Btn("Send decline", enabled = reason.isNotBlank()) { update { it.put("accept", 2).put("reason", reason.trim()) } } } }
            }
            if ((b.isStaff || (mine && !b.photoRule)) && s.status == "accepted") ButtonBar { Btn("✓ Mark done", color = Look.green) { update { it.put("done", true).put("doneAt", SwiftDate.now()).put("doneBy", Engine.store.myName) } } }
            if (b.photoRule && s.status == "accepted") Text("Company rule: a photo is needed at the start and end of each work (taken on the phone).", color = Look.orangeText, fontSize = 11.sp)
            if ((mine || b.isStaff) && s.status == "done") ButtonBar { SoftBtn("Mark as not done") { update { it.put("done", false).put("doneBy", ""); it.remove("doneAt") } } }
            if (b.isStaff && (s.status == "declined" || s.status == "waiting")) {
                ButtonBar { SoftBtn("Give it to someone else") { giving = !giving } }
                if (giving) Choice(b.people.filter { it.id != s.memberID }.map { it.id to it.name }, "") { pid -> val p = b.person(pid)!!
                    update(memberID = p.id, loud = true) { it.put("userID", p.userID).put("name", p.name).put("accept", if (p.userID.isEmpty() || p.userID == b.me) 1 else 0).put("reason", "") } }
            }
        }
        ButtonBar {
            if (!closed && (b.isStaff || (mine && s.by == b.me))) { SoftBtn("Remove", color = Look.redText) { update(deleted = true) { } }; SoftBtn("Change") { edit(s) } }
            SoftBtn("Close") { onClose() }
        }
    }
}

@Composable
private fun CoverSheet(b: RBoard, company: Rec, id: String, member: String, day: String, toDay: String, onClose: () -> Unit) {
    if (id.isNotEmpty()) {
        val cv = b.covers.firstOrNull { it.id == id }
        if (cv == null) { Sheet("Charge handover", onClose, 420) { Text("This handover was cancelled.", color = Look.ink); ButtonBar { SoftBtn("Close") { onClose() } } }; return }
        var reason by remember { mutableStateOf("") }; var declining by remember { mutableStateOf(false) }
        fun update(loud: Boolean = false, deleted: Boolean = false, change: (JSONObject) -> Unit) {
            val r = Engine.store.attRec(id) ?: return; val d = JSONObject(r.d.toString()); change(d)
            bg { Engine.sync.rosterSave(company, r.s("memberID"), r.s("day"), r, d, deleted, loud) }; onClose()
        }
        Sheet("Charge handover", onClose, 540) {
            Text("Away: ${cv.name}", color = Look.ink); Text("Days: " + (if (cv.day == cv.lastDay) rShort(cv.day) else rShort(cv.day) + " – " + rShort(cv.lastDay)), color = Look.ink)
            Text("In charge: ${cv.toName}", color = Look.ink)
            Text(when (cv.status) { "accepted" -> "Accepted"; "declined" -> "Declined" + (if (cv.reason.isEmpty()) "" else " — ${cv.reason}"); else -> "Waiting for ${cv.toName}" },
                fontWeight = FontWeight.SemiBold, color = when (cv.status) { "accepted" -> ROk; "declined" -> RBad; else -> RWarn })
            Text("Work handed over", Modifier.padding(top = 8.dp), color = Look.ink, fontWeight = FontWeight.Bold)
            Text(cv.notes.ifEmpty { "No work listed." }, color = Look.ink, fontSize = 12.sp)
            if (cv.toUser == b.me && cv.status == "waiting") {
                ButtonBar { SoftBtn("I cannot", color = Look.redText) { declining = true }; Btn("Accept — I take charge") { update(loud = true) { it.put("accept", 1) } } }
                if (declining) { Field(reason, { reason = it }, "Reason", Modifier.fillMaxWidth()); ButtonBar { Btn("Send", enabled = reason.isNotBlank()) { update(loud = true) { it.put("accept", 2).put("reason", reason.trim()) } } } }
            }
            if (b.isStaff && cv.status != "accepted") { Text("Assign someone else", Modifier.padding(top = 8.dp), color = Look.ink, fontWeight = FontWeight.Bold)
                Choice(b.people.filter { it.id != cv.memberID && it.userID != cv.toUser && it.userID.isNotEmpty() }.map { it.id to it.name }, "") { pid -> val p = b.person(pid)!!
                    update(loud = true) { it.put("toUser", p.userID).put("toName", p.name).put("toMember", p.id).put("accept", if (p.userID == b.me) 1 else 0).put("reason", "") } } }
            ButtonBar { if (b.isStaff || cv.userID == b.me) SoftBtn("Cancel this handover", color = Look.redText) { update(deleted = true) { } }; SoftBtn("Close") { onClose() } }
        }
        return
    }
    var from by remember { mutableStateOf(member.ifEmpty { b.myMember }) }
    var first by remember { mutableStateOf(if (day.isEmpty()) AttData.date(AttData.key(System.currentTimeMillis())) else AttData.date(day)) }
    var last by remember { mutableStateOf(if (toDay.isEmpty()) first else AttData.date(toDay)) }
    val suggested = if (b.isStaff) b.suggestCover(from, AttData.key(first), AttData.key(last)) else null
    val choices: List<Triple<String, String, String>> = if (b.isStaff) b.people.filter { it.id != from && it.userID.isNotEmpty() }.map { Triple(it.id, it.userID, it.name) }
        else Engine.store.contactList().filter { it.userID != b.me && it.name.isNotEmpty() }.map { Triple("u:" + it.userID, it.userID, it.name) }
    var to by remember { mutableStateOf(suggested?.id ?: "") }
    val text = b.handoverText(from, AttData.key(first), AttData.key(last))
    Sheet("Hand over charge", onClose, 600) {
        if (b.isStaff) { Text("Who is away", color = Look.soft, fontSize = 12.sp); Choice(b.people.map { it.id to it.name }, from) { from = it } }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Text("From ", color = Look.soft); SoftBtn("‹") { first = rAdd(first, Calendar.DAY_OF_YEAR, -1) }; Text(rFmt(first, " d MMM "), color = Look.ink, fontWeight = FontWeight.SemiBold)
            SoftBtn("›") { first = rAdd(first, Calendar.DAY_OF_YEAR, 1); if (last < first) last = first }
            Spacer(Modifier.width(20.dp)); Text("To ", color = Look.soft); SoftBtn("‹") { if (rAdd(last, Calendar.DAY_OF_YEAR, -1) >= first) last = rAdd(last, Calendar.DAY_OF_YEAR, -1) }
            Text(rFmt(last, " d MMM "), color = Look.ink, fontWeight = FontWeight.SemiBold); SoftBtn("›") { last = rAdd(last, Calendar.DAY_OF_YEAR, 1) }
        }
        Spacer(Modifier.height(6.dp)); Text("Takes charge", color = Look.soft, fontSize = 12.sp)
        Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) { Choice(choices.map { it.first to it.third }, to) { to = it } }
        Text(if (suggested != null) "Suggested: ${suggested.name} — free on these days with the least work." else "They are asked to accept. If they cannot, an admin assigns someone so the work goes on.", color = Look.soft, fontSize = 12.sp)
        Text("Work handed over", Modifier.padding(top = 8.dp), color = Look.ink, fontWeight = FontWeight.Bold)
        Text(text.ifEmpty { "No work on the roster for these days." }, color = Look.ink, fontSize = 12.sp)
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Ask them to take charge", enabled = to.isNotEmpty() && from.isNotEmpty()) {
                val c = choices.firstOrNull { it.first == to } ?: return@Btn
                val d = Roster.data("cover").put("userID", b.person(from)?.userID ?: b.me).put("name", b.person(from)?.name ?: Engine.store.myName)
                    .put("toUser", c.second).put("toName", c.third).put("toMember", if (b.isStaff) c.first else "").put("toDay", AttData.key(last)).put("notes", text).put("accept", if (c.second == b.me) 1 else 0)
                val f = from; val k = AttData.key(first)
                bg { Engine.sync.rosterSave(company, f, k, null, d, loud = true) }; Toast.show("Asked ${c.third}"); onClose()
            } }
    }
}

@Composable
private fun CloseSheet(b: RBoard, company: Rec, day: String, onClose: () -> Unit) {
    val list = b.slots.filter { it.day == day && it.status != "declined" && it.tag != "Break" }
    val open = list.filter { it.status != "done" }
    val closed = day in b.closed
    fun setClosed(on: Boolean) {
        val d = Roster.data("close").put("notes", "${list.size - open.size} done" + (if (open.isNotEmpty()) ", ${open.size} not done" else ""))
        val old = Engine.store.attRec("attros_close_${company.id}_$day")
        bg { val item = Engine.sync.rosterItem(company.id, "", day, old, d, deleted = !on)
            Engine.sync.rosterSend(listOf(item), company.d, list.map { it.userID }.distinct(), loud = on, preview = if (on) "🔒 Roster closed for ${rShort(day)}" else null) }
        onClose()
    }
    Sheet("Close the day — " + rShort(day), onClose, 560) {
        Text("${list.size - open.size} of ${list.size} done", color = Look.ink, fontWeight = FontWeight.Bold)
        if (closed) Text("🔒 This day is closed.", color = Look.soft)
        b.people.filter { p -> list.any { it.memberID == p.id } }.forEach { p ->
            Text(p.name, Modifier.padding(top = 8.dp), color = Look.ink, fontWeight = FontWeight.SemiBold)
            b.punches[p.id]?.let { Text(it, color = ROk, fontSize = 11.sp) }
            list.filter { it.memberID == p.id }.forEach { s -> Text((if (s.status == "done") "✓ " else if (s.status == "waiting") "⏳ " else "○ ") + s.title + " · " + Roster.span(s.start, s.end),
                color = if (s.status == "done") Look.ink else Look.orangeText, fontSize = 13.sp) }
        }
        Text("People mark their own work done. You check it here and close the day; after that it cannot be changed unless you reopen it.", Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 12.sp)
        ButtonBar {
            SoftBtn("Close") { onClose() }
            if (b.isStaff && !closed && open.any { it.status == "accepted" }) SoftBtn("✓ Mark all work done") { val acc = open.filter { it.status == "accepted" }; bg { rosterMarkDone(company, acc) }; onClose() }
            if (b.isStaff) { if (closed) SoftBtn("🔓 Reopen the day") { setClosed(false) } else Btn("🔒 " + if (open.isEmpty()) "Close the day" else "Close the day with ${open.size} not done") { setClosed(true) } }
        }
    }
}

@Composable
private fun TemplateSheet(b: RBoard, company: Rec, date: Long, member: String, onClose: () -> Unit) {
    var pick by remember { mutableStateOf("office") }
    var members by remember { mutableStateOf(if (member.isEmpty()) emptySet() else setOf(member)) }
    var range by remember { mutableIntStateOf(0) }
    val t = Roster.templates.firstOrNull { it.id == pick } ?: Roster.templates[0]
    fun days(): List<Long> {
        val s = AttData.date(AttData.key(date)); val last = when (range) { 1 -> rWeek(s).last(); 2 -> rMonth(s).last(); else -> s }
        val out = mutableListOf<Long>(); var d = s
        while (d <= last && out.size < 40) { if (range == 0 || !b.isOff(d)) out.add(d); d = rAdd(d, Calendar.DAY_OF_YEAR, 1) }
        return out
    }
    Sheet("Ready-made day", onClose, 620) {
        Choice(Roster.templates.map { it.id to it.name }, pick) { pick = it }
        Text(t.about, Modifier.padding(top = 4.dp), color = Look.soft, fontSize = 12.sp)
        Column(Modifier.padding(vertical = 6.dp).clip(RoundedCornerShape(10.dp)).background(Look.t.card).padding(10.dp)) { t.parts.forEach { p -> Text("${Roster.span(p.start, p.end)} · ${p.title} [${p.tag}]", color = Look.ink, fontSize = 13.sp) } }
        Choice(listOf(0 to rFmt(date, "EEE d MMM"), 1 to "Rest of this week", 2 to "Rest of this month"), range) { range = it }
        if (b.isStaff) { Text("For whom", Modifier.padding(top = 6.dp), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp); PeoplePick(b, members) { id -> members = if (id in members) members - id else members + id } }
        Text("Days that already have work at the same time are skipped. You can change or remove any entry afterwards.", color = Look.soft, fontSize = 12.sp)
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Add", enabled = members.isNotEmpty()) {
                val list = days(); val chosen = b.people.filter { it.id in members }
                bg { val items = mutableListOf<JSONObject>(); val users = mutableSetOf<String>()
                    for (p in chosen) for (d in list) { val k = AttData.key(d); val now = b.slots(p.id, k).filter { it.status != "declined" }
                        for (part in t.parts) { if (now.any { it.start < part.end && part.start < it.end }) continue
                            val x = workData(p, part.start, part.end, part.title, part.tag, "", b.me).put("quiet", items.isNotEmpty())
                            if (items.isEmpty()) x.put("batch", "set the “${t.name}” roster for ${if (chosen.size == 1) p.name else "${chosen.size} people"} on ${list.size} day${if (list.size == 1) "" else "s"}")
                            items.add(Engine.sync.rosterItem(company.id, p.id, k, null, x)); users.add(p.userID) } }
                    rosterSendChunks(company, items, users, "🗓 ${t.name} roster") }
                Toast.show("${t.name} added"); onClose()
            } }
    }
}

// ───────────────────────── Week PDF ─────────────────────────

/** The week on paper: a summary grid (person × day, hours, coloured by state), then every block of work per person. */
private fun rosterWeekPdf(b: RBoard, company: Rec, date: Long, who: List<RPerson>) {
    val week = rWeek(date)
    fun soft(s: Int) = when (s) { 1 -> java.awt.Color(0xD4, 0xF3, 0xDC); 2 -> java.awt.Color(0xFF, 0xE3, 0xBF); 3 -> java.awt.Color(0xFF, 0xD0, 0xCC); 4 -> java.awt.Color(0xDE, 0xDC, 0xFA); 5 -> java.awt.Color(0xEC, 0xEC, 0xEF); else -> null }
    val grid = PdfTable("Hours per day", listOf("Name") + week.map { rFmt(it, "EEE d") } + "Week", who.map { p ->
        listOf(p.name) + week.map { d -> val m = b.minutes(p.id, AttData.key(d)); val st = b.state(p.id, d); if (m == 0) (if (st.first == 4) "Leave" else if (st.first == 0) "Off" else "—") else rHoursShort(m) + " h" } +
            Roster.hours(week.sumOf { b.minutes(p.id, AttData.key(it)) }) }, listOf(2.6f) + week.map { 1f } + 1.2f, size = 9f,
        note = "Green: set · Orange: gaps or waiting · Red: not set · Purple: leave · Grey: closed.",
        cellFill = { r, c, _ -> if (c in 1..7) soft(b.state(who[r].id, week[c - 1]).first) else null })
    val rows = mutableListOf<List<String>>()
    for (p in who) for (d in week) { val k = AttData.key(d)
        b.slots(p.id, k).sortedBy { it.start }.forEach { s -> rows += listOf(p.name, rShort(k), Roster.span(s.start, s.end), s.label.ifEmpty { s.tag }, s.tag,
            when (s.status) { "done" -> "Done"; "declined" -> "Declined"; "waiting" -> "Waiting"; else -> "Accepted" }) } }
    val detail = PdfTable("Every block of work", listOf("Person", "Day", "Time", "Work", "Kind", "Status"), rows, listOf(2f, 1.4f, 2f, 3f, 1.2f, 1.2f), size = 8.5f, centre = false, statusColumn = 5)
    val all = b.slots.filter { s -> s.day in week.map { AttData.key(it) } && who.any { it.id == s.memberID } }
    bg { val f = PdfMaker.make("Roster", company.d.optString("name") + " — " + rFmt(week[0], "d MMM") + " – " + rFmt(week[6], "d MMM yyyy"), emptyList(),
            listOf(ChartData(ChartData.Kind.BAR, "Hours this week", who.take(12).map { it.name.substringBefore(' ') }, who.take(12).map { p -> week.sumOf { b.minutes(p.id, AttData.key(it)) } / 60.0 })),
            AColorOf(Look.acc), qr = "iteam://open/roster", company = company.id, tables = listOf(grid, detail), landscape = true,
            summary = listOf("People" to "${who.size}", "Hours planned" to Roster.hours(all.sumOf { it.minutes }), "Done" to "${all.count { it.status == "done" }}",
                "Waiting" to "${all.count { it.status == "waiting" }}", "Declined" to "${all.count { it.status == "declined" }}"))
        Toast.show("PDF saved: ${f.name}") }
}
