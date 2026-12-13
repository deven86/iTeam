package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Roster: who does what, half-hour by half-hour. Same data and rules as iPhone (RosterViews.swift).
// Records are attendance records of kind "roster": work, handover of charge ("cover") and day close.

private val ROk = Color(0xFF2E9E4F)
private val RWarn = Color(0xFFF57C00)
private val RBad = Color(0xFFD32F2F)
private val RLeaveC = Color(0xFF8E44AD)

data class RSlot(val id: String, val memberID: String, val userID: String, val name: String, val day: String, val start: Int, val end: Int,
                 val title: String, val tag: String, val notes: String, val status: String, val by: String, val byName: String, val reason: String,
                 val doneBy: String, val linkTitle: String, val link: String = "", val spot: String = "",
                 val hasInPhoto: Boolean = false, val hasOutPhoto: Boolean = false) {
    val minutes: Int get() = if (status == "declined") 0 else maxOf(end - start, 0)
    /** "Title @ spot" */
    val label: String get() = if (spot.isEmpty()) title else "$title @ $spot"
}
/** A roster spot nobody is covering (same as the iPhone). */
data class RVacant(val slot: RSlot, val why: String, val suggest: List<RPerson>)
data class RCover(val id: String, val memberID: String, val userID: String, val name: String, val toUser: String, val toName: String,
                  val day: String, val toDay: String, val status: String, val reason: String, val notes: String) {
    val lastDay: String get() = toDay.ifEmpty { day }
    fun covers(k: String) = k >= day && k <= lastDay
}
data class RPerson(val id: String, val userID: String, val name: String, val role: String, val visiting: Boolean = false)
data class RLeave(val id: String, val memberID: String, val from: String, val to: String, val status: String)

sealed class RAct {
    data class Slot(val id: String) : RAct()
    data class Cover(val id: String) : RAct()
    data class Handover(val member: String, val day: String, val toDay: String) : RAct()
    data class Close(val day: String) : RAct()
    data class Goto(val member: String, val day: String) : RAct()
}
data class RNote(val id: String, val icon: String, val text: String, val tint: Int, val act: RAct)

private fun rShort(key: String): String = SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(AttData.date(key)))
private fun rFmt(ms: Long, pattern: String): String = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
private fun rAdd(ms: Long, field: Int, n: Int): Long = Calendar.getInstance().apply { timeInMillis = ms; add(field, n) }.timeInMillis
private fun rWeek(ms: Long): List<Long> {
    val c = Calendar.getInstance().apply { timeInMillis = AttData.date(AttData.key(ms)) }
    val back = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
    c.add(Calendar.DAY_OF_YEAR, -back)
    return (0 until 7).map { i -> rAdd(c.timeInMillis, Calendar.DAY_OF_YEAR, i) }
}
private fun rMonth(ms: Long): List<Long> {
    val c = Calendar.getInstance().apply { timeInMillis = AttData.date(AttData.key(ms)); set(Calendar.DAY_OF_MONTH, 1) }
    val n = c.getActualMaximum(Calendar.DAY_OF_MONTH)
    return (0 until n).map { i -> rAdd(c.timeInMillis, Calendar.DAY_OF_YEAR, i) }
}
private fun rHoursShort(m: Int): String = if (m % 60 == 0) "${m / 60}" else "${m / 60}.5"

class RBoard(val app: AppState, val company: Rec, dateMs: Long) {
    val me: String = app.store.me
    val c: JSONObject = company.d
    val isStaff: Boolean = isStaff(c, me)
    /** A25: owner/admin rule — a photo at the start and end of each work. */
    val photoRule: Boolean = c.optBoolean("rosterPhotos")
    val dutyStart: Int = c.optInt("dutyStart", 570) / 30 * 30
    val dutyEnd: Int = (c.optInt("dutyEnd", 1110) + 29) / 30 * 30
    private val weeklyOff: List<Int> = c.optJSONArray("weeklyOff")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: listOf(1)
    var myMember = ""
    val people: List<RPerson>
    val slots: List<RSlot>
    val covers: List<RCover>
    val closed: Set<String>
    val leaves: List<RLeave>
    val punches: Map<String, String>
    private val byKey: Map<String, List<RSlot>>
    val suggestions: List<RNote>
    val attention: List<RNote>
    var vacant: List<RVacant> = emptyList()
    /** Approved company holidays from Attendance: day key → name. */
    val holidays: Map<String, String> = app.sync.attAll("holiday", company.id).filter { !it.deleted && it.status == "approved" }
        .associate { it.s("day") to it.d.optString("name") }
    fun holiday(day: String): String? = holidays[day]
    fun dayNote(ms: Long): String = holidays[AttData.key(ms)]?.let { "🎌 $it" } ?: ""

    init {
        val ppl = mutableListOf<RPerson>()
        for (m in app.sync.attAll("member", company.id)) {
            val d = m.d
            if (m.deleted || !d.optBoolean("active", true) || (d.has("accepted") && !d.optBoolean("accepted"))) continue
            val user = d.optString("userID")
            if (user == me) myMember = m.id
            if (!isStaff && user != me) continue
            ppl.add(RPerson(m.id, user, m.memberName.ifEmpty { app.store.name(user) }, d.optString("designation"), d.optBoolean("visiting")))
        }
        people = ppl.sortedBy { it.name.lowercase() }
        val sl = mutableListOf<RSlot>(); val cv = mutableListOf<RCover>(); val cl = mutableSetOf<String>()
        for (r in app.sync.attAll("roster", company.id)) {
            if (r.deleted) continue
            val d = r.d
            when (d.optString("type", "work").ifEmpty { "work" }) {
                "close" -> cl.add(r.s("day"))
                "cover" -> cv.add(RCover(r.id, r.s("memberID"), d.optString("userID"), d.optString("name"), d.optString("toUser"), d.optString("toName"),
                    r.s("day"), d.optString("toDay"), r.status, d.optString("reason"), d.optString("notes")))
                else -> if (isStaff || d.optString("userID") == me) sl.add(RSlot(r.id, r.s("memberID"), d.optString("userID"), d.optString("name"), r.s("day"),
                    d.optInt("start"), d.optInt("end"), d.optString("title"), d.optString("tag", "Work"), d.optString("notes"), r.status,
                    r.s("by").ifEmpty { r.owner }, d.optString("byName"), d.optString("reason"), d.optString("doneBy"), d.optString("linkTitle"), d.optString("link"), d.optString("spot"),
                    (d.optJSONArray("photosIn")?.length() ?: 0) > 0, (d.optJSONArray("photosOut")?.length() ?: 0) > 0))
            }
        }
        slots = sl.sortedWith(compareBy({ it.day }, { it.start })); covers = cv; closed = cl
        byKey = slots.groupBy { it.memberID + "|" + it.day }
        leaves = app.sync.attAll("leave", company.id).filter { !it.deleted && it.status != "rejected" }.map {
            RLeave(it.id, it.s("memberID"), AttData.key(it.d.dateMs("from") ?: 0), AttData.key(it.d.dateMs("to") ?: 0), it.status)
        }
        val key = AttData.key(dateMs)
        val pm = mutableMapOf<String, String>()
        for (p in app.sync.attAll("entry", company.id)) {
            if (p.deleted || p.s("day") != key) continue
            val i = p.d.dateMs("inAt") ?: continue
            var t = "Punched in " + rFmt(i, "h:mm a")
            p.d.dateMs("outAt")?.let { t += " · out " + rFmt(it, "h:mm a") }
            pm[p.s("memberID")] = t
        }
        punches = pm
        if (isStaff) vacant = buildVacant(key)
        suggestions = buildSuggestions(dateMs)
        attention = buildAttention()
    }

    fun slots(member: String, day: String): List<RSlot> = byKey[member + "|" + day] ?: emptyList()

    /** Spots without their person: on leave (no accepted handover), said no, or — today — not punched in 30 min after the start. */
    private fun buildVacant(day: String): List<RVacant> {
        val today = AttData.key(System.currentTimeMillis())
        val cal = Calendar.getInstance(); val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val anyPunch = punches.isNotEmpty()
        return slots.filter { it.day == day && it.tag != "Break" }.mapNotNull { s ->
            val onLeave = leaves.any { it.memberID == s.memberID && it.status == "approved" && it.from <= day && it.to >= day }
            val covered = covers.any { it.memberID == s.memberID && it.covers(day) && it.status == "accepted" }
            val why = when {
                s.status == "declined" -> "Said no" + (if (s.reason.isEmpty()) "" else " — ${s.reason}")
                onLeave && !covered -> "On leave"
                day == today && anyPunch && punches[s.memberID] == null && nowMin > s.start + 30 && nowMin < s.end -> "Not punched in"
                else -> return@mapNotNull null
            }
            RVacant(s, why, free(s))
        }
    }

    /** Free for a spot: not on leave, nothing overlapping; punched-in and regular people first, then least work this week. */
    fun free(s: RSlot): List<RPerson> {
        val week = rWeek(AttData.date(s.day)).map { AttData.key(it) }.toSet()
        return people.filter { p -> p.id != s.memberID && p.userID.isNotEmpty() &&
            leaves.none { it.memberID == p.id && it.status == "approved" && it.from <= s.day && it.to >= s.day } &&
            slots(p.id, s.day).none { it.status != "declined" && it.start < s.end && s.start < it.end } }
            .sortedWith(compareBy<RPerson>({ it.visiting }, { punches[it.id] == null }, { p -> slots.filter { it.memberID == p.id && it.day in week }.sumOf { it.minutes } }))
            .take(4)
    }
    fun minutes(member: String, day: String): Int = slots(member, day).sumOf { it.minutes }
    fun person(id: String): RPerson? = people.firstOrNull { it.id == id }
    fun leave(member: String, day: String): RLeave? = leaves.firstOrNull { it.memberID == member && day >= it.from && day <= it.to }
    fun cover(member: String, day: String): RCover? = covers.firstOrNull { it.memberID == member && it.covers(day) && it.status != "declined" }
    fun isOff(ms: Long): Boolean = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.DAY_OF_WEEK) in weeklyOff || holidays.containsKey(AttData.key(ms))

    fun gaps(member: String, day: String): Int {
        val live = slots(member, day).filter { it.status != "declined" }
        val a = live.minOfOrNull { it.start } ?: return 0
        val b = live.maxOfOrNull { it.end } ?: return 0
        return (a / 30 * 30 until b step 30).count { t -> live.none { it.start < t + 30 && t < it.end } }
    }
    fun overlaps(member: String, day: String): Boolean {
        val live = slots(member, day).filter { it.status != "declined" }.sortedBy { it.start }
        return (1 until live.size).any { live[it].start < live[it - 1].end }
    }
    fun window(member: String, day: String): Pair<Int, Int> {
        val live = slots(member, day)
        val a = minOf(dutyStart, live.minOfOrNull { it.start } ?: dutyStart)
        val b = maxOf(maxOf(dutyEnd, dutyStart + 60), live.maxOfOrNull { it.end } ?: dutyEnd)
        return maxOf(0, a / 30 * 30) to minOf(1440, (b + 29) / 30 * 30)
    }
    /** 0 nothing to say · 1 complete · 2 gaps / waiting · 3 not set · 4 leave · 5 closed */
    fun state(member: String, ms: Long): Pair<Int, String> {
        val day = AttData.key(ms)
        val list = slots(member, day)
        if (day in closed && list.isNotEmpty()) return 5 to "Closed"
        leave(member, day)?.let { return 4 to (if (it.status == "approved") "On leave" else "Leave applied") }
        if (list.isEmpty()) holidays[day]?.let { return 0 to "Holiday · $it" }
        if (list.isEmpty()) return if (isOff(ms)) 0 to "Off" else 3 to "Not set"
        holidays[day]?.let { h -> if (list.any { it.status != "declined" && it.tag != "Holiday duty" }) return 2 to "Holiday · $h" }
        val waiting = list.count { it.status == "waiting" }
        if (waiting > 0) return 2 to "$waiting waiting"
        if (list.any { it.status == "declined" }) return 2 to "Declined"
        val g = gaps(member, day)
        if (g > 0) return 2 to "$g empty half-hour${if (g == 1) "" else "s"}"
        return if (list.all { it.status == "done" }) 1 to "All done" else 1 to "Set"
    }

    private fun buildAttention(): List<RNote> {
        val out = mutableListOf<RNote>()
        val today = AttData.key(System.currentTimeMillis())
        val weekAgo = AttData.key(rAdd(System.currentTimeMillis(), Calendar.DAY_OF_YEAR, -7))
        val now = AttData.minutes(System.currentTimeMillis())
        for (s in slots) if (s.userID == me && s.status == "waiting" && s.day >= today)
            out.add(RNote("w" + s.id, "✋", "Accept or decline: ${s.title} — ${rShort(s.day)}, ${Roster.span(s.start, s.end)}", 0, RAct.Slot(s.id)))
        // Work on a company holiday (holiday added later, or given by mistake): move it, keep it as holiday duty or cancel it.
        for (s in slots) {
            if (s.day < today || s.status == "declined" || s.status == "done" || s.tag == "Holiday duty" || s.tag == "Break") continue
            val h = holidays[s.day] ?: continue
            if (!isStaff && s.userID != me) continue
            out.add(RNote("h" + s.id, "🎌", "${if (s.userID == me) "You have" else s.name + " has"} “${s.title}” on ${rShort(s.day)} — company holiday ($h). Move it, keep it as holiday duty or cancel it.", 2, RAct.Slot(s.id)))
        }
        for (cv in covers) if (cv.toUser == me && cv.status == "waiting")
            out.add(RNote("c" + cv.id, "🤝", "${cv.name} asks you to take charge — ${rShort(cv.day)}", 0, RAct.Cover(cv.id)))
        var late = 0
        for (s in slots) {
            if (s.userID != me || s.status != "accepted" || s.day < weekAgo || s.day in closed) continue
            if (!(s.day < today || (s.day == today && s.end <= now)) || late >= 4) continue
            late++
            out.add(RNote("d" + s.id, "☑️", "Mark done: ${s.title} — ${rShort(s.day)}", 1, RAct.Slot(s.id)))
        }
        // A25: managers see works missing the start or end photo when the rule is on.
        if (photoRule && isStaff) {
            val miss = slots.filter { it.day <= today && it.status != "declined" && it.tag != "Break" &&
                ((!it.hasInPhoto && (it.day < today || it.start <= now)) || (it.status == "done" && !it.hasOutPhoto)) && it.day >= weekAgo }
            if (miss.isNotEmpty()) out.add(RNote("ph", "📷", "${miss.size} work${if (miss.size == 1) "" else "s"} without the start or end photo (${miss.map { it.name }.distinct().take(3).joinToString(", ")})",
                1, RAct.Slot(miss.first().id)))
        }
        for (l in leaves) {
            if (l.to < today || !(isStaff || l.memberID == myMember)) continue
            val has = slots.any { it.memberID == l.memberID && it.day >= l.from && it.day <= l.to && it.status != "declined" }
            val covered = covers.any { it.memberID == l.memberID && it.status != "declined" && it.day <= l.to && it.lastDay >= l.from }
            if (!has || covered) continue
            val who = if (l.memberID == myMember) "You are" else "${person(l.memberID)?.name ?: "Someone"} is"
            out.add(RNote("l" + l.id, "🌴", "$who on leave ${rShort(l.from)} with work on the roster — choose who takes charge", 2, RAct.Handover(l.memberID, l.from, l.to)))
        }
        if (!isStaff) return out
        for (cv in covers) if (cv.status == "declined" && cv.lastDay >= today)
            out.add(RNote("x" + cv.id, "⚠️", "${cv.toName} cannot take charge for ${cv.name} — assign someone", 2, RAct.Cover(cv.id)))
        for (s in slots) if (s.status == "declined" && s.day >= today)
            out.add(RNote("n" + s.id, "❌", "${s.name} declined “${s.title}” (${rShort(s.day)}) — give it to someone else", 2, RAct.Slot(s.id)))
        val open = slots.filter { it.day < today && it.day >= weekAgo }.map { it.day }.toSet().minus(closed).sorted()
        for (d in open) {
            val left = slots.count { it.day == d && it.status == "accepted" }
            out.add(RNote("o$d", "🔓", "Close the roster for ${rShort(d)}" + (if (left > 0) " — $left not marked done" else ""), 1, RAct.Close(d)))
        }
        return out
    }

    /** Plain rules, worked out on the phone: clashes, long days, unset days, uneven load, hours nobody covers. */
    private fun buildSuggestions(dateMs: Long): List<RNote> {
        if (!isStaff || people.isEmpty()) return emptyList()
        val out = mutableListOf<RNote>()
        val week = rWeek(dateMs)
        val today = AttData.key(System.currentTimeMillis())
        val totals = mutableListOf<Pair<RPerson, Int>>()
        val weekHasWork = week.any { d -> people.any { slots(it.id, AttData.key(d)).isNotEmpty() } }
        for (p in people) {
            var total = 0
            val unset = mutableListOf<String>()
            for (d in week) {
                val k = AttData.key(d)
                val m = minutes(p.id, k)
                total += m
                if (overlaps(p.id, k)) out.add(RNote("ov" + p.id + k, "‼️", "${p.name} has two things at the same time on ${rShort(k)}", 2, RAct.Goto(p.id, k)))
                if (m > 600) out.add(RNote("lg" + p.id + k, "⏰", "${p.name} has ${Roster.hours(m)} on ${rShort(k)} — more than 10 hours", 1, RAct.Goto(p.id, k)))
                val g = gaps(p.id, k)
                if (g > 0 && k >= today) out.add(RNote("gp" + p.id + k, "⬜", "${p.name} has $g empty half-hour${if (g == 1) "" else "s"} on ${rShort(k)}", 1, RAct.Goto(p.id, k)))
                if (m == 0 && k >= today && !isOff(d) && leave(p.id, k) == null) unset.add(k)
            }
            totals.add(p to total)
            if (total > 2880) out.add(RNote("wk" + p.id, "🔥", "${p.name} has ${Roster.hours(total)} this week — more than 48 hours", 2, RAct.Goto(p.id, AttData.key(week[0]))))
            if (weekHasWork && unset.isNotEmpty())
                out.add(RNote("un" + p.id, "🗓", "Roster not set for ${p.name}: " + unset.joinToString(", ") { rFmt(AttData.date(it), "EEE") }, 1, RAct.Goto(p.id, unset[0])))
        }
        val hi = totals.maxByOrNull { it.second }; val lo = totals.minByOrNull { it.second }
        if (hi != null && lo != null && hi.first.id != lo.first.id && hi.second - lo.second >= 720)
            out.add(RNote("bal", "⚖️", "Uneven week: ${hi.first.name} has ${Roster.hours(hi.second)}, ${lo.first.name} has ${Roster.hours(lo.second)} — move some work across", 0,
                RAct.Goto(hi.first.id, AttData.key(week[0]))))
        val k = AttData.key(dateMs)
        if (people.size > 1 && people.any { slots(it.id, k).isNotEmpty() }) {
            val empty = (dutyStart until dutyEnd step 30).filter { t -> people.none { p -> slots(p.id, k).any { it.status != "declined" && it.tag != "Break" && it.start < t + 30 && t < it.end } } }
            if (empty.isNotEmpty()) out.add(RNote("cv$k", "❓", "Nobody is on work for ${empty.size} half-hour${if (empty.size == 1) "" else "s"} on ${rShort(k)} (between ${Roster.time(empty.first())} and ${Roster.time(empty.last() + 30)})",
                1, RAct.Goto("", k)))
        }
        return out
    }

    fun suggestCover(member: String, from: String, to: String): RPerson? =
        people.filter { p -> p.id != member && p.userID.isNotEmpty() && leaves.none { it.memberID == p.id && it.from <= to && it.to >= from } }
            .minByOrNull { p -> slots.filter { it.memberID == p.id && it.day >= from && it.day <= to }.sumOf { it.minutes } }

    fun handoverText(member: String, from: String, to: String): String =
        slots.filter { it.memberID == member && it.day >= from && it.day <= to && it.status != "declined" && it.tag != "Break" }.take(40)
            .joinToString("\n") { "${rShort(it.day)} · ${Roster.span(it.start, it.end)} · ${it.title}" }
}

private sealed class RDialog {
    data class Edit(val existing: String, val member: String, val day: Long, val start: Int, val repeat: Int = 0) : RDialog()
    data class Slot(val id: String) : RDialog()
    data class Cover(val id: String) : RDialog()
    data class NewCover(val member: String, val day: String, val toDay: String) : RDialog()
    data class Close(val day: String) : RDialog()
    object Template : RDialog()
    object Suggest : RDialog()
    object Copy : RDialog()
}

private fun stateColor(s: Int): Color = when (s) { 1 -> ROk; 2 -> RWarn; 3 -> RBad; 4 -> RLeaveC; 5 -> Color.Gray; else -> Color.Gray }
private fun tintColor(t: Int, primary: Color): Color = when (t) { 2 -> RBad; 1 -> RWarn; else -> primary }

@Composable
fun RosterHome(app: AppState, onBack: (() -> Unit)?, open: (Page) -> Unit) {
    val me = app.store.me
    val companies = remember(app.tick) {
        val mine = app.store.attList().filter { it.ak == "member" && !it.deleted && it.d.optString("userID") == me && (!it.d.has("accepted") || it.d.optBoolean("accepted")) }.map { it.s("companyID") }.toSet()
        app.store.attList().filter { it.ak == "company" && !it.deleted && (isStaff(it.d, me) || it.id in mine) }.sortedBy { it.d.optString("name") }
    }
    var companyID by remember { mutableStateOf(app.store.pref("activeCompanyID")) }
    val company = companies.firstOrNull { it.id == companyID } ?: companies.firstOrNull()
    var mode by remember { mutableStateOf(app.store.pref("roster.mode", "day")) }
    var date by remember { mutableStateOf(AttData.date(AttData.key(System.currentTimeMillis()))) }
    var person by remember { mutableStateOf("") }
    var dialog by remember { mutableStateOf<RDialog?>(null) }

    val ctx = androidx.compose.ui.platform.LocalContext.current
    Scaffold(topBar = { PremiumTopBar(tr("Roster"), onBack) {
        // The week on paper (or sent in a chat): every person, every day, every half-hour block.
        if (company != null) IconButton({ runCatching {
            val bb = RBoard(app, company, date); val week = rWeek(date)
            val who = if (!bb.isStaff) bb.people.filter { it.id == bb.myMember } else if (person.isEmpty()) bb.people else bb.people.filter { it.id == person }
            // A25 (13 Dec 2026): the week's punch photos follow the table, one per page with who, when and where
            // (from the picture that travels with each photo; at most 24), and a line for works missing a photo.
            val keys = week.map { AttData.key(it) }.toSet(); val ids = who.map { it.id }.toSet()
            val recs = app.store.attList().filter { it.ak == "roster" && !it.deleted && it.s("companyID") == company.id && it.s("day") in keys && it.s("memberID") in ids && it.status != "declined" }
                .sortedWith(compareBy({ it.s("day") }, { it.d.optInt("start") }))
            val extras = mutableListOf<Pair<java.io.File, String>>(); var missing = 0
            recs.forEach { r ->
                val d = r.d; val name = bb.people.firstOrNull { it.id == r.s("memberID") }?.name.orEmpty()
                val ins = d.optJSONArray("photosIn"); val outs = d.optJSONArray("photosOut")
                if ((ins?.length() ?: 0) == 0 && (outs?.length() ?: 0) == 0) { if (bb.photoRule && r.s("day") <= AttData.key(System.currentTimeMillis())) missing++; return@forEach }
                listOf(Triple(ins, "Start", "in"), Triple(outs, "End", "out")).forEach { (arr, label, k) ->
                    for (i in 0 until (arr?.length() ?: 0)) {
                        if (extras.size >= 24) break
                        val th = arr!!.optJSONObject(i)?.optString("thumb").orEmpty(); if (th.isEmpty()) continue
                        val f = java.io.File(ctx.cacheDir, "punch_${r.id}_${k}_$i.jpg")
                        runCatching { f.writeBytes(android.util.Base64.decode(th, android.util.Base64.DEFAULT)) }.onSuccess {
                            val at = d.optDoubleOrNull("${k}At")?.let { rFmt(SwiftDate.toMillis(it), "d MMM h:mm a") }.orEmpty()
                            val place = if (d.has("${k}Lat")) " · %.4f, %.4f".format(d.optDouble("${k}Lat"), d.optDouble("${k}Lon")) else ""
                            extras += f to "$name · ${d.optString("title")} · $label $at$place"
                        }
                    }
                }
            }
            val lines = rosterWeekLines(bb, week, who) + (if (missing > 0) listOf("", "⚠️ $missing work(s) this week without a photo (company rule).") else emptyList())
            Reports.share(ctx, "Roster", company.d.optString("name") + " — " + rFmt(week[0], "d MMM") + " – " + rFmt(week[6], "d MMM yyyy"), lines, extras = extras)
        } }) { Text("PDF", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
    } }) { pad ->
        if (company == null) {
            Column(Modifier.padding(pad).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("Roster"), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(tr("Plan every half-hour of the day for yourself or your team: daily, weekly, monthly and yearly. People accept the work, mark it done, and the admin closes the day."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 10.dp))
                Button({
                    app.bg {
                        val id = app.sync.attCreateCompany("My work", 570, 1110, listOf(1))
                        app.store.setPref("activeCompanyID", id)
                        app.store.attRec(id)?.let { c ->
                            val parts = app.store.myName.trim().split(" ", limit = 2)
                            app.sync.attSaveMember(c, null, AttData.member(me, parts.firstOrNull().orEmpty().ifEmpty { "Me" }, parts.getOrNull(1).orEmpty(), "").put("accepted", true))
                        }
                    }
                }) { Text(tr("Just for me — my own roster")) }
                Text(tr("For a team, create the company and add people in Attendance first. The same company and people appear here."),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
            }
            return@Scaffold
        }
        val b = remember(app.tick, company.id, AttData.key(date)) { RBoard(app, company, date) }
        val sel = if (b.isStaff) person else b.myMember
        val dayKey = AttData.key(date)
        val primary = MaterialTheme.colorScheme.primary
        fun perform(a: RAct) {
            when (a) {
                is RAct.Slot -> dialog = RDialog.Slot(a.id)
                is RAct.Cover -> dialog = RDialog.Cover(a.id)
                is RAct.Handover -> dialog = RDialog.NewCover(a.member, a.day, a.toDay)
                is RAct.Close -> dialog = RDialog.Close(a.day)
                is RAct.Goto -> { if (b.isStaff) person = a.member; date = AttData.date(a.day); mode = "day"; dialog = null }
            }
        }
        fun step(n: Int) {
            date = when (mode) {
                "week" -> rAdd(date, Calendar.DAY_OF_YEAR, 7 * n)
                "month" -> rAdd(date, Calendar.MONTH, n)
                "year" -> rAdd(date, Calendar.YEAR, n)
                else -> rAdd(date, Calendar.DAY_OF_YEAR, n)
            }
        }
        fun dayMinutes(k: String): Int = if (sel.isEmpty()) b.people.sumOf { b.minutes(it.id, k) } else b.minutes(sel, k)
        fun dayState(ms: Long): Int {
            if (sel.isNotEmpty()) return b.state(sel, ms).first
            if (AttData.key(ms) in b.closed) return 5
            val st = b.people.map { b.state(it.id, ms).first }
            return if (3 in st && st.any { it == 1 || it == 2 }) 2 else (st.maxOrNull() ?: 0)
        }
        val title = when (mode) {
            "week" -> rWeek(date).let { rFmt(it[0], "d MMM") + " – " + rFmt(it[6], "d MMM") }
            "month" -> rFmt(date, "MMMM yyyy")
            "year" -> rFmt(date, "yyyy")
            else -> rFmt(date, "EEEE d MMM") + b.dayNote(date).let { if (it.isEmpty()) "" else " · $it" }
        }

        LazyColumn(Modifier.padding(pad)) {
            if (companies.size > 1) item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                    companies.forEach { c -> FilterChip(company.id == c.id, { companyID = c.id; person = ""; app.store.setPref("activeCompanyID", c.id) }, { Text(c.d.optString("name")) }, Modifier.padding(end = 6.dp)) }
                }
            }
            item {
                val who = if (sel.isEmpty()) b.people.map { it.id } else listOf(sel)
                val today = AttData.key(System.currentTimeMillis())
                val scope = b.slots.filter { sel.isEmpty() || it.memberID == sel }
                val waiting = scope.count { it.status == "waiting" && it.day >= today }
                val openN = scope.count { it.status == "accepted" && it.day <= today && it.day !in b.closed }
                StatTiles(Roster.hours(who.sumOf { b.minutes(it, dayKey) }) to (tr("Planned") + " · " + rFmt(date, "d MMM")), "$waiting" to "Waiting to accept", "$openN" to "Not marked done")
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                    listOf("day" to "Day", "week" to "Week", "month" to "Month", "year" to "Year").forEach { (id, label) ->
                        FilterChip(mode == id, { mode = id; app.store.setPref("roster.mode", id) }, { Text(tr(label)) }, Modifier.padding(end = 6.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ step(-1) }) { Text("‹", fontSize = 22.sp) }
                    Text(title, Modifier.weight(1f).clickable { date = AttData.date(AttData.key(System.currentTimeMillis())) }, fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    TextButton({ step(1) }) { Text("›", fontSize = 22.sp) }
                }
                if (b.isStaff) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                    FilterChip(person.isEmpty(), { person = "" }, { Text(tr("Everyone")) }, Modifier.padding(end = 6.dp))
                    b.people.forEach { p -> FilterChip(person == p.id, { person = p.id }, { Text(p.name) }, Modifier.padding(end = 6.dp)) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 6.dp, top = 6.dp)) {
                    ActionPill(Icons.Default.Add, "Add work") { dialog = RDialog.Edit("", sel.ifEmpty { b.myMember }, date, b.slots(sel.ifEmpty { b.myMember }, dayKey).maxOfOrNull { it.end } ?: b.dutyStart) }
                    ActionPill(Icons.Default.AutoAwesome, "Ready-made day") { dialog = RDialog.Template }
                    ActionPill(Icons.Default.ContentCopy, "Copy last week") { dialog = RDialog.Copy }
                    ActionPill(Icons.Default.SwapHoriz, "Hand over charge") { dialog = RDialog.NewCover(sel.ifEmpty { b.myMember }, dayKey, dayKey) }
                    if (b.isStaff) ActionPill(Icons.Default.Lock, "Close day") { dialog = RDialog.Close(dayKey) }
                    if (b.isStaff) ActionPill(Icons.Default.Lightbulb, tr("Suggestions") + " (${b.suggestions.size})") { dialog = RDialog.Suggest }
                }
            }
            val notes = b.attention.take(8) + b.suggestions.take(if (b.attention.size >= 6) 1 else 3)
            if (notes.isNotEmpty()) {
                item { SectionHeader(tr("Needs attention")) }
                items(notes, key = { "n" + it.id }) { n -> RNoteRow(n, primary) { perform(n.act) } }
            }
            if (b.isStaff && b.vacant.isNotEmpty()) {
                item { SectionHeader(tr("Vacant spots") + " (${b.vacant.size})") }
                items(b.vacant, key = { "v" + it.slot.id }) { v ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text("${Roster.span(v.slot.start, v.slot.end)} · ${v.slot.label}", fontWeight = FontWeight.SemiBold)
                        Text("${v.slot.name} — ${v.why}", fontSize = 12.sp, color = RBad)
                        if (v.suggest.isEmpty()) Text(tr("Nobody is free in these hours."), fontSize = 12.sp)
                        v.suggest.forEach { p ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name + (if (p.visiting) " · " + tr("Visiting") else "") + (if (b.punches[p.id] != null) " · in" else ""), Modifier.weight(1f), fontSize = 13.sp)
                                Button({
                                    // Allot: the spot moves to them; they are asked to accept; logged in the roster.
                                    val old = app.store.attRec(v.slot.id)
                                    if (old != null) app.bg {
                                        val n = JSONObject(old.d.toString()).put("userID", p.userID).put("name", p.name).put("accept", if (p.userID == b.me) 1 else 0)
                                            .put("done", false).put("reason", "").put("notes", old.d.optString("notes").let { if (it.isEmpty()) "" else it + "\n" } + "Allotted in place of ${v.slot.name}")
                                        app.sync.rosterSave(company, p.id, v.slot.day, null, n, loud = true)
                                        app.sync.rosterSave(company, old.s("memberID"), old.s("day"), old, old.d, deleted = true)
                                    }
                                }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) { Text(tr("Allot"), fontSize = 12.sp) }
                            }
                        }
                    }
                }
                item { Text(tr("Free people: present and not rostered in those hours, regular staff first, least work this week. The person is asked to accept."), fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 16.dp)) }
            }
            when (mode) {
                "week" -> {
                    val week = rWeek(date)
                    if (sel.isEmpty()) {
                        item { SectionHeader(tr("Everyone · hours per day")) }
                        item {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                                Spacer(Modifier.weight(1f))
                                week.forEach { d -> Text(rFmt(d, "EEEEE"), Modifier.width(30.dp), fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                            }
                        }
                        items(b.people, key = { "wk" + it.id }) { p ->
                            Row(Modifier.fillMaxWidth().clickable { person = p.id }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Text(p.name, Modifier.weight(1f), maxLines = 1)
                                week.forEach { d ->
                                    val m = b.minutes(p.id, AttData.key(d)); val st = b.state(p.id, d)
                                    Text(if (m == 0) (if (st.first == 4) "L" else "–") else rHoursShort(m), Modifier.width(30.dp), fontSize = 11.sp, color = stateColor(st.first),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                        }
                    } else {
                        item { SectionHeader((b.person(sel)?.name ?: "") + " · " + Roster.hours(week.sumOf { b.minutes(sel, AttData.key(it)) }) + " " + tr("this week")) }
                        items(week, key = { "wd$it" }) { d ->
                            val k = AttData.key(d); val st = b.state(sel, d)
                            val list = b.slots(sel, k).filter { it.status != "declined" }
                            ListItem(headlineContent = { Text(rFmt(d, "EEEE d MMM") + b.dayNote(d).let { if (it.isEmpty()) "" else "  $it" }, fontWeight = FontWeight.SemiBold) },
                                supportingContent = { Text(if (list.isEmpty()) tr("No work entered") else Roster.span(list.minOf { it.start }, list.maxOf { it.end })) },
                                trailingContent = { Column(horizontalAlignment = Alignment.End) { Text(Roster.hours(b.minutes(sel, k))); Text(st.second, fontSize = 11.sp, color = stateColor(st.first)) } },
                                modifier = Modifier.clickable { date = d; mode = "day" })
                        }
                        item {
                            TextButton({ dialog = RDialog.Edit("", sel, week[0], b.dutyStart, 1) }, Modifier.padding(horizontal = 8.dp)) { Text("🗓 " + tr("Set work for the whole week")) }
                            Text(tr("Every working day should be set. Tap a day to fill its half-hours, or use “Copy last week”."), fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
                "month" -> {
                    val days = rMonth(date)
                    val lead = (Calendar.getInstance().apply { timeInMillis = days[0] }.get(Calendar.DAY_OF_WEEK) + 5) % 7
                    val cells: List<Long?> = List(lead) { null } + days
                    item { SectionHeader((if (sel.isEmpty()) tr("Everyone") else (b.person(sel)?.name ?: "")) + " · " + Roster.hours(days.sumOf { dayMinutes(AttData.key(it)) }) + " " + tr("this month")) }
                    item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                            listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, Modifier.weight(1f), fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        }
                    }
                    items(cells.chunked(7)) { row ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                            row.forEach { d ->
                                if (d == null) Spacer(Modifier.weight(1f)) else {
                                    val k = AttData.key(d); val m = dayMinutes(k); val st = dayState(d)
                                    Column(Modifier.weight(1f).padding(2.dp).clip(RoundedCornerShape(8.dp))
                                        .background(if (k == AttData.key(System.currentTimeMillis())) primary.copy(alpha = 0.15f) else Color.Transparent)
                                        .clickable { date = d; mode = "day" }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(rFmt(d, "d"), fontSize = 13.sp)
                                        Text(if (m == 0) " " else rHoursShort(m), fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Box(Modifier.size(5.dp).clip(CircleShape).background(if (st == 0) Color.Transparent else stateColor(st)))
                                    }
                                }
                            }
                            repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    item { Text(tr("Green: set · Orange: gaps or waiting · Red: not set · Purple: leave · Grey: closed. Tap a day to open it."), fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp)) }
                }
                "year" -> {
                    val year = rFmt(date, "yyyy")
                    val scope = b.slots.filter { (sel.isEmpty() || it.memberID == sel) && it.day.startsWith("$year-") }
                    val byMonth = scope.groupBy { it.day.take(7) }
                    item { SectionHeader((if (sel.isEmpty()) tr("Everyone") else (b.person(sel)?.name ?: "")) + " · " + Roster.hours(scope.sumOf { it.minutes }) + " · " + year) }
                    items((1..12).toList(), key = { "y$it" }) { m ->
                        val key = year + "-" + (if (m < 10) "0$m" else "$m")
                        val list = byMonth[key] ?: emptyList()
                        val first = AttData.date("$key-01")
                        val closedN = b.closed.count { it.startsWith(key) }
                        ListItem(headlineContent = { Text(rFmt(first, "MMMM"), fontWeight = FontWeight.SemiBold) },
                            supportingContent = { Text(if (list.isEmpty()) tr("Nothing entered") else "${list.count { it.status == "done" }} of ${list.size} done · $closedN day${if (closedN == 1) "" else "s"} closed") },
                            trailingContent = { Text(Roster.hours(list.sumOf { it.minutes })) },
                            modifier = Modifier.clickable { date = first; mode = "month" })
                    }
                }
                else -> if (sel.isEmpty()) {
                    item { SectionHeader(tr("Everyone") + " · " + rFmt(date, "EEE d MMM")) }
                    if (b.people.isEmpty()) item { Text(tr("Add people to the company in Attendance."), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(b.people, key = { "p" + it.id }) { p ->
                        val list = b.slots(p.id, dayKey).filter { it.status != "declined" }
                        val st = b.state(p.id, date)
                        val span = if (list.isEmpty()) p.role.ifEmpty { tr("No work entered") } else Roster.span(list.minOf { it.start }, list.maxOf { it.end }) + " · " + Roster.hours(b.minutes(p.id, dayKey))
                        ListItem(headlineContent = { Text(p.name, fontWeight = FontWeight.SemiBold) },
                            supportingContent = { Column { Text(span); b.punches[p.id]?.let { Text(it, fontSize = 11.sp, color = ROk) } } },
                            trailingContent = { Text(st.second, fontSize = 12.sp, color = stateColor(st.first), fontWeight = FontWeight.SemiBold) },
                            modifier = Modifier.clickable { person = p.id })
                    }
                } else {
                    val list = b.slots(sel, dayKey)
                    val w = b.window(sel, dayKey)
                    val closed = dayKey in b.closed
                    item {
                        SectionHeader((b.person(sel)?.name ?: tr("Roster")) + " · " + Roster.hours(b.minutes(sel, dayKey)))
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            b.punches[sel]?.let { Text("🕘 $it", fontSize = 12.sp, color = ROk) }
                                ?: run { if (list.isNotEmpty() && dayKey == AttData.key(System.currentTimeMillis()) && b.punches.isNotEmpty())
                                    Text("🕘 " + tr("Not punched in yet"), fontSize = 12.sp, color = Color(0xFFE65100)) }
                            b.leave(sel, dayKey)?.let { Text("🌴 " + tr(if (it.status == "approved") "On leave this day" else "Leave applied for this day"), fontSize = 12.sp, color = RLeaveC) }
                            b.cover(sel, dayKey)?.let { cv ->
                                Text("🤝 " + (if (cv.status == "accepted") "${cv.toName} is in charge" else "Asked ${cv.toName} to take charge — waiting"), fontSize = 12.sp, color = primary,
                                    modifier = Modifier.clickable { dialog = RDialog.Cover(cv.id) })
                            }
                            val myUser = b.person(sel)?.userID.orEmpty()
                            b.covers.filter { myUser.isNotEmpty() && it.toUser == myUser && it.covers(dayKey) && it.status == "accepted" }.forEach { cv ->
                                Text("🤝 In charge for ${cv.name} today", fontSize = 12.sp, color = primary, modifier = Modifier.clickable { dialog = RDialog.Cover(cv.id) })
                            }
                        }
                    }
                    items((w.first until w.second step 30).toList(), key = { "t$it" }) { t ->
                        // 12 Dec 2026: work can start and end at any minute; it fills every half-hour row it touches.
                        val s = list.firstOrNull { it.status != "declined" && it.start < t + 30 && t < it.end } ?: list.firstOrNull { it.start < t + 30 && t < it.end }
                        val color = if (s == null) Color.Gray.copy(alpha = 0.3f) else when (s.status) { "done" -> ROk; "waiting" -> RWarn; "declined" -> RBad; else -> if (s.tag == "Break") Color.Gray else primary }
                        Row(Modifier.fillMaxWidth().clickable(enabled = s != null || !closed) { dialog = if (s != null) RDialog.Slot(s.id) else RDialog.Edit("", sel, date, t) }
                            .padding(horizontal = 16.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(Roster.time(t), Modifier.width(74.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Box(Modifier.width(4.dp).height(30.dp).clip(RoundedCornerShape(2.dp)).background(color))
                            Spacer(Modifier.width(10.dp))
                            if (s == null) Text(tr("Not set"), Modifier.weight(1f), fontSize = 12.sp, color = Color.Gray)
                            else if (t == s.start / 30 * 30) Column(Modifier.weight(1f)) {
                                Text(s.title.ifEmpty { s.tag }, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text("${s.tag} · ${Roster.time(s.start)} – ${if (s.end >= 1440) tr("Midnight") else Roster.time(s.end)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else Text(s.title.ifEmpty { s.tag }, Modifier.weight(1f), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(if (s == null) "＋" else if (t != s.start / 30 * 30) "" else when (s.status) { "done" -> "✔️"; "waiting" -> "⏳"; "declined" -> "✖️"; else -> "○" }, color = color)
                        }
                    }
                    item {
                        val g = b.gaps(sel, dayKey)
                        Text(if (closed) tr("This day is closed by the admin.") else if (g > 0) "$g half-hour${if (g == 1) "" else "s"} inside the day still not set. Tap an empty row to fill it."
                            else tr("Tap an empty half-hour to add work. Tap work to accept it or mark it done."), fontSize = 12.sp,
                            color = if (g > 0 && !closed) RWarn else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                        if (!closed && list.any { it.status == "accepted" }) TextButton({
                            val open2 = list.filter { it.status == "accepted" }
                            app.bg { rosterMarkDone(app, company, open2) }
                        }, Modifier.padding(horizontal = 8.dp)) { Text("✔️ " + tr("Mark everything done")) }
                    }
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }

        when (val d = dialog) {
            is RDialog.Edit -> RosterEditDialog(app, b, company, d) { dialog = null }
            is RDialog.Slot -> RosterSlotDialog(app, b, company, d.id, { s -> dialog = RDialog.Edit(s.id, s.memberID, AttData.date(s.day), s.start) }, { id -> dialog = null; open(Page.Task(id)) }) { dialog = null }
            is RDialog.Cover -> RosterCoverDialog(app, b, company, d.id, "", "", "") { dialog = null }
            is RDialog.NewCover -> RosterCoverDialog(app, b, company, "", d.member, d.day, d.toDay) { dialog = null }
            is RDialog.Close -> RosterCloseDialog(app, b, company, d.day) { dialog = null }
            RDialog.Template -> RosterTemplateDialog(app, b, company, date, sel.ifEmpty { b.myMember }) { dialog = null }
            RDialog.Suggest -> AlertDialog(onDismissRequest = { dialog = null }, title = { Text(tr("Smart suggestions")) }, text = {
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    if (b.suggestions.isEmpty()) Text(tr("Nothing to fix: no clashes, long days, unset days or uncovered hours this week."))
                    b.suggestions.forEach { n -> RNoteRow(n, primary) { perform(n.act) } }
                    Text(tr("Suggestions come from simple rules on your phone: clashes, days over 10 hours, weeks over 48 hours, days not set, empty half-hours, uneven load and hours with nobody on work."),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }, confirmButton = { PlainButton({ dialog = null }) { Text(tr("Close")) } })
            RDialog.Copy -> AlertDialog(onDismissRequest = { dialog = null }, title = { Text(tr("Copy last week's roster into this week?")) },
                text = { Text(tr("Work already entered this week is kept. People are asked to accept the copied work.")) },
                confirmButton = { TextButton({ val who = if (sel.isEmpty()) b.people else b.people.filter { it.id == sel }; app.bg { rosterCopyWeek(app, b, company, date, who) }; dialog = null }) { Text(tr("Copy last week")) } },
                dismissButton = { TextButton({ dialog = null }) { Text(tr("Cancel")) } })
            null -> {}
        }
    }
}

@Composable
private fun RTile(value: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(value, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = color); Text(label, fontSize = 11.sp) }
}

@Composable
private fun RNoteRow(n: RNote, primary: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(n.icon, Modifier.width(30.dp))
        Text(n.text, Modifier.weight(1f), fontSize = 14.sp, color = if (n.tint == 0) MaterialTheme.colorScheme.onSurface else tintColor(n.tint, primary))
        Text("›", color = Color.Gray)
    }
}

// ---------------------------------------------------------------- Saving

private fun workData(p: RPerson, start: Int, end: Int, title: String, tag: String, notes: String, me: String): JSONObject =
    Roster.data("work").put("userID", p.userID).put("name", p.name).put("start", start).put("end", end).put("title", title).put("tag", tag).put("notes", notes)
        .put("accept", if (p.userID.isEmpty() || p.userID == me) 1 else 0)

private fun sendChunks(app: AppState, company: Rec, items: List<JSONObject>, users: Set<String>, preview: String) {
    items.chunked(120).forEachIndexed { i, part -> app.sync.rosterSend(part, company.d, users.toList(), loud = i == 0, preview = if (i == 0) preview else null) }
}

private fun rosterMarkDone(app: AppState, company: Rec, open: List<RSlot>) {
    val items = mutableListOf<JSONObject>(); val users = mutableSetOf<String>()
    for (s in open) {
        val r = app.store.attRec(s.id) ?: continue
        val d = JSONObject(r.d.toString()).put("done", true).put("doneAt", SwiftDate.now()).put("doneBy", app.store.myName).put("batch", "").put("quiet", items.isNotEmpty())
        items.add(app.sync.rosterItem(company.id, r.s("memberID"), r.s("day"), r, d)); users.add(s.userID)
    }
    app.sync.rosterSend(items, company.d, users.toList())
}

private fun rosterCopyWeek(app: AppState, b: RBoard, company: Rec, date: Long, who: List<RPerson>) {
    val week = rWeek(date)
    val items = mutableListOf<JSONObject>(); val users = mutableSetOf<String>()
    for (p in who) for (d in week) {
        val k = AttData.key(d)
        val old = b.slots(p.id, AttData.key(rAdd(d, Calendar.DAY_OF_YEAR, -7))).filter { it.status != "declined" }
        val now = b.slots(p.id, k)
        for (s in old) {
            if (now.any { it.start == s.start && it.end == s.end }) continue
            val x = workData(p, s.start, s.end, s.title, s.tag, s.notes, b.me).put("quiet", items.isNotEmpty())
            if (items.isEmpty()) x.put("batch", "copied last week's roster into the week of ${rFmt(week[0], "d MMM")}")
            items.add(app.sync.rosterItem(company.id, p.id, k, null, x)); users.add(p.userID)
        }
    }
    sendChunks(app, company, items, users, "🗓 Roster for the week")
}

// ---------------------------------------------------------------- Dialogs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RTimePick(label: String, value: Int, midnight: Boolean = false, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }) { Text("$label: " + (if (value >= 1440) tr("Midnight") else Roster.time(value))) }
    if (open) {
        val st = rememberTimePickerState(minOf(value, 1439) / 60, minOf(value, 1439) % 60)
        AlertDialog({ open = false }, title = { Text(label) }, text = { TimePicker(st) },
            confirmButton = { TextButton({ onPick(st.hour * 60 + st.minute); open = false }) { Text(tr("OK")) } },
            dismissButton = { Row {
                if (midnight) TextButton({ onPick(1440); open = false }) { Text(tr("Midnight")) }
                TextButton({ open = false }) { Text(tr("Cancel")) }
            } })
    }
}

@Composable
private fun RTimeMenu(label: String, value: Int, options: List<Int>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }) { Text("$label: " + (if (value == 1440) "Midnight" else Roster.time(value))) }
        DropdownMenu(open, { open = false }) {
            options.forEach { t -> DropdownMenuItem({ Text(if (t == 1440) "Midnight" else Roster.time(t)) }, { onPick(t); open = false }) }
        }
    }
}

@Composable
private fun RPeoplePick(b: RBoard, chosen: Set<String>, toggle: (String) -> Unit) {
    b.people.forEach { p ->
        Row(Modifier.fillMaxWidth().clickable { toggle(p.id) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(p.id in chosen, { toggle(p.id) }); Text(p.name)
        }
    }
}

@Composable
private fun RosterEditDialog(app: AppState, b: RBoard, company: Rec, e: RDialog.Edit, onClose: () -> Unit) {
    val old = remember { if (e.existing.isEmpty()) null else app.store.attRec(e.existing) }
    val isEdit = old != null
    var title by remember { mutableStateOf(old?.d?.optString("title") ?: "") }
    var tag by remember { mutableStateOf(old?.d?.optString("tag") ?: "Work") }
    var notes by remember { mutableStateOf(old?.d?.optString("notes") ?: "") }
    var start by remember { mutableStateOf(minOf(old?.d?.optInt("start") ?: e.start, 1410)) }
    var end by remember { mutableStateOf(old?.d?.optInt("end") ?: minOf(e.start + (if (e.repeat == 1) 60 else 30), 1440)) }
    var day by remember { mutableStateOf(e.day) }
    var repeat by remember { mutableStateOf(e.repeat) }
    var members by remember { mutableStateOf(if (e.member.isEmpty()) emptySet() else setOf(e.member)) }
    var linkTitle by remember { mutableStateOf(old?.d?.optString("linkTitle") ?: "") }
    var link by remember { mutableStateOf(old?.d?.optString("link") ?: "") }
    var spot by remember { mutableStateOf(old?.d?.optString("spot") ?: "") }
    var tagOpen by remember { mutableStateOf(false) }
    var holidayAsk by remember { mutableStateOf<String?>(null) }
    var holidayOk by remember { mutableStateOf(false) }
    holidayAsk?.let { h ->
        AlertDialog(onDismissRequest = { holidayAsk = null }, title = { Text("$h — " + tr("company holiday")) },
            text = { Text(tr("Holiday duty is counted separately (for comp-off or extra pay).")) },
            confirmButton = { TextButton({ tag = "Holiday duty"; holidayAsk = null; holidayOk = true }) { Text(tr("Assign as holiday duty")) } },
            dismissButton = { TextButton({ holidayAsk = null; holidayOk = true }) { Text(tr("Assign anyway")) } })
    }
    var repOpen by remember { mutableStateOf(false) }
    var taskOpen by remember { mutableStateOf(false) }
    val repeats = listOf("Only this day", "Every working day this week", "Every working day this month", "Every working day for 3 months", "Every working day until the end of the year")
    fun days(): List<Long> {
        val s = AttData.date(AttData.key(day))
        val last = when (if (isEdit) 0 else repeat) {
            1 -> rWeek(s).last()
            2 -> rMonth(s).last()
            3 -> rAdd(s, Calendar.MONTH, 3)
            4 -> Calendar.getInstance().apply { timeInMillis = s; set(Calendar.MONTH, 11); set(Calendar.DAY_OF_MONTH, 31) }.timeInMillis
            else -> return listOf(s)
        }
        val out = mutableListOf<Long>(); var d = s
        while (d <= last && out.size < 370) { if (!b.isOff(d)) out.add(d); d = rAdd(d, Calendar.DAY_OF_YEAR, 1) }
        return out
    }
    val clash = members.count { m -> b.slots(m, AttData.key(day)).any { it.id != e.existing && it.status != "declined" && it.tag != "Break" && it.start < end && start < it.end } }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr(if (isEdit) "Change work" else "Add work")) }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            OutlinedTextField(title, { title = it }, label = { Text(tr("What has to be done")) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(spot, { spot = it }, label = { Text(tr("Spot / place (desk, counter, site…)")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Box { TextButton({ tagOpen = true }) { Text(tr("Kind") + ": $tag") }
                DropdownMenu(tagOpen, { tagOpen = false }) { Roster.tags.forEach { t -> DropdownMenuItem({ Text(t) }, { tag = t; tagOpen = false }) } } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ day = rAdd(day, Calendar.DAY_OF_YEAR, -1) }) { Text("‹") }
                Text(rFmt(day, "EEE d MMM yyyy"), fontWeight = FontWeight.SemiBold)
                TextButton({ day = rAdd(day, Calendar.DAY_OF_YEAR, 1) }) { Text("›") }
            }
            Row {
                // 12 Dec 2026 (his ask): any hour and minute, not only half-hours.
                RTimePick(tr("From"), start) { start = it; if (end <= it) end = minOf(it + 30, 1440) }
                RTimePick(tr("To"), end, midnight = true) { end = if (it <= start) minOf(start + 30, 1440) else it }
            }
            if (!isEdit) Box { TextButton({ repOpen = true }) { Text(tr("Repeat") + ": " + tr(repeats[repeat])) }
                DropdownMenu(repOpen, { repOpen = false }) { repeats.forEachIndexed { i, r -> DropdownMenuItem({ Text(tr(r)) }, { repeat = i; repOpen = false }) } } }
            Text(if (clash > 0) "⚠️ Clashes with other work at this time for $clash ${if (clash == 1) "person" else "people"}."
                else "Time is entered in half-hours. ${Roster.hours(maxOf(end - start, 0))} per day × ${days().size} day${if (days().size == 1) "" else "s"}.",
                fontSize = 12.sp, color = if (clash > 0) RWarn else MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(notes, { notes = it }, label = { Text(tr("Notes (optional)")) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            Box { TextButton({ taskOpen = true }) { Text("🔗 " + (if (linkTitle.isEmpty()) tr("Link to a task") else tr("Task") + ": $linkTitle")) }
                DropdownMenu(taskOpen, { taskOpen = false }) {
                    DropdownMenuItem({ Text(tr("None")) }, { link = ""; linkTitle = ""; taskOpen = false })
                    app.store.tasks.values.filter { !it.deleted && it.p.optString("title").isNotEmpty() }.sortedByDescending { it.updated }.take(25).forEach { t ->
                        DropdownMenuItem({ Text(t.p.optString("title"), maxLines = 1) }, { link = "task:" + t.id; linkTitle = t.p.optString("title"); if (title.isEmpty()) title = linkTitle; taskOpen = false })
                    }
                } }
            if (b.isStaff && !isEdit) {
                Text(tr("For whom"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                RPeoplePick(b, members) { id -> members = if (id in members) members - id else members + id }
                Text(tr("Each person is asked to accept the work. Work you give yourself starts at once."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }, confirmButton = { TextButton({
        val hName = if (isEdit || repeat == 0) b.holiday(AttData.key(day)) else null
        if (hName != null && tag != "Holiday duty" && !holidayOk) { holidayAsk = hName; return@TextButton }
        val list = days(); val chosen = b.people.filter { it.id in members }
        val t = title.trim()
        app.bg {
            val items = mutableListOf<JSONObject>(); val users = mutableSetOf<String>()
            val total = chosen.size * list.size
            for (p in chosen) for (d in list) {
                val x = (if (old != null) JSONObject(old.d.toString()) else Roster.data("work")).put("type", "work").put("userID", p.userID).put("name", p.name)
                    .put("start", start).put("end", end).put("title", t).put("tag", tag).put("notes", notes).put("link", link).put("linkTitle", linkTitle)
                    .put("spot", spot.trim())
                    .put("accept", if (p.userID.isEmpty() || p.userID == b.me) 1 else 0).put("done", false).put("doneBy", "").put("reason", "")
                    .put("quiet", items.isNotEmpty()).put("batch", "")
                x.remove("doneAt")
                if (items.isEmpty() && total > 1) x.put("batch", "rostered “$t” (${Roster.span(start, end)}) for ${if (chosen.size == 1) p.name else "${chosen.size} people"} on ${list.size} day${if (list.size == 1) "" else "s"}")
                items.add(app.sync.rosterItem(company.id, p.id, AttData.key(d), old, x)); users.add(p.userID)
            }
            sendChunks(app, company, items, users, "🗓 $t — ${Roster.span(start, end)}")
        }
        onClose()
    }, enabled = title.isNotBlank() && members.isNotEmpty() && end > start && (clash == 0 || tag == "Break")) { Text(tr("Save")) } }, dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}

/** A punch photo, small (from the picture that travels with the attachment). */
@Composable
private fun PunchThumb(thumb: String?, onClick: () -> Unit) {
    val img = remember(thumb) { thumb?.let { runCatching { val x = android.util.Base64.decode(it, android.util.Base64.DEFAULT); android.graphics.BitmapFactory.decodeByteArray(x, 0, x.size) }.getOrNull() } }
    Box(Modifier.padding(end = 6.dp).size(72.dp, 96.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick)) {
        if (img != null) androidx.compose.foundation.Image(img.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
    }
}

/** A punch photo, full size. */
@Composable
private fun PunchPhotoViewer(app: AppState, att: Att, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(att.id) {
        bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { android.graphics.BitmapFactory.decodeFile(Media.load(ctx, app.sync.cloudKit, att).absolutePath) }.getOrNull()
        }
    }
    FullPage(onClose, look = "attendance") {
        Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
            val x = bmp
            if (x != null) androidx.compose.foundation.Image(x.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            else CircularProgressIndicator(color = Color.White)
        }
    }
}

@Composable
private fun RosterSlotDialog(app: AppState, b: RBoard, company: Rec, id: String, edit: (RSlot) -> Unit, openTask: (String) -> Unit, onClose: () -> Unit) {
    val s = b.slots.firstOrNull { it.id == id }
    if (s == null) { AlertDialog(onDismissRequest = onClose, text = { Text(tr("This work was removed.")) }, confirmButton = { PlainButton(onClose) { Text(tr("Close")) } }); return }
    var reason by remember { mutableStateOf("") }
    var declining by remember { mutableStateOf(false) }
    var giving by remember { mutableStateOf(false) }
    // Punch in / punch out on this work with photos taken now (asked 10 Dec 2026; same as the iPhone): camera only,
    // each photo stamped with the place, date and time, several allowed. Punch out also marks the work done.
    val pctx = androidx.compose.ui.platform.LocalContext.current
    val pscope = rememberCoroutineScope()
    val shots = remember { mutableStateListOf<Media.Prepared>() }
    var punchBusy by remember { mutableStateOf(false) }
    var punchNote by remember { mutableStateOf("") }
    var punchLoc by remember { mutableStateOf<android.location.Location?>(null) }
    var askedLoc by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Att?>(null) }
    val rd = app.store.attRec(id)?.d ?: org.json.JSONObject()
    val punchKind = if (!rd.has("inAt")) "in" else if (!rd.has("outAt")) "out" else ""
    val shotFile = remember { java.io.File(pctx.cacheDir, "open").apply { mkdirs() }.let { java.io.File(it, "roster-punch.jpg") } }
    val takePhoto = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok ->
        if (!ok || !shotFile.exists()) return@rememberLauncherForActivityResult
        punchBusy = true
        val label = (if (punchKind == "in") "Punch in" else "Punch out") + " · " + s.title
        app.run(pscope) {
            try {
                val bmp = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(shotFile)) { d, info, _ ->
                    val big = maxOf(info.size.width, info.size.height); if (big > 1600) d.setTargetSampleSize(big / 1600); d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE }
                val loc = runCatching { Nearby.locate(pctx) }.getOrNull() ?: punchLoc
                if (loc != null) punchLoc = loc
                val stamped = GeoStamp.make(pctx, bmp, loc, label)
                val out = java.io.File(shotFile.parentFile, "roster-stamped.jpg")
                out.outputStream().use { stamped.compress(android.graphics.Bitmap.CompressFormat.JPEG, 72, it) }
                val p = Media.image(pctx, android.net.Uri.fromFile(out))
                shotFile.delete(); out.delete()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { shots.add(p) }
            } finally { punchBusy = false }
        }
    }
    fun openCamera() {
        runCatching { takePhoto.launch(androidx.core.content.FileProvider.getUriForFile(pctx, pctx.packageName + ".files", shotFile)) }
            .onFailure { punchNote = tr("Couldn't open the camera.") }
    }
    val camPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) openCamera() else punchNote = tr("Allow the camera for iTeam to take the punch photo.")
    }
    fun cameraOrAsk() {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(pctx, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) openCamera() else camPerm.launch(android.Manifest.permission.CAMERA)
    }
    val locPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { cameraOrAsk() }
    fun shoot() {
        punchNote = ""
        val hasFine = androidx.core.content.ContextCompat.checkSelfPermission(pctx, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        // The place goes on the photo: ask for Location once, then carry on whatever the answer.
        if (!hasFine && !askedLoc) { askedLoc = true; locPerm.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)); return }
        cameraOrAsk()
    }
    fun finishPunch() {
        val r = app.store.attRec(id) ?: return
        if (punchBusy || shots.isEmpty() || punchKind.isEmpty()) return
        punchBusy = true
        val d = org.json.JSONObject(r.d.toString()).put("quiet", false).put("batch", "")
        val arr = org.json.JSONArray(); shots.forEach { arr.put(it.att.json()) }
        val files = shots.associate { it.blob }
        val now = SwiftDate.now()
        if (punchKind == "in") {
            d.put("inAt", now).put("photosIn", arr); punchLoc?.let { d.put("inLat", it.latitude).put("inLon", it.longitude) }
        } else {
            d.put("outAt", now).put("photosOut", arr); punchLoc?.let { d.put("outLat", it.latitude).put("outLon", it.longitude) }
            d.put("done", true).put("doneAt", now).put("doneBy", app.store.myName)
        }
        app.bg { app.sync.rosterSave(company, r.s("memberID"), r.s("day"), r, d, files = files) }
        onClose()
    }
    viewing?.let { a -> PunchPhotoViewer(app, a) { viewing = null } }
    fun update(memberID: String? = null, loud: Boolean = false, deleted: Boolean = false, change: (JSONObject) -> Unit) {
        val r = app.store.attRec(id) ?: return
        val d = JSONObject(r.d.toString()).put("quiet", false).put("batch", "")
        change(d)
        app.bg { app.sync.rosterSave(company, memberID ?: r.s("memberID"), r.s("day"), r, d, deleted, loud) }
        onClose()
    }
    val mine = s.userID == b.me
    val closed = s.day in b.closed
    val statusText = when (s.status) {
        "waiting" -> "Waiting for ${s.name} to accept"
        "declined" -> "Declined" + (if (s.reason.isEmpty()) "" else " — ${s.reason}")
        "done" -> "Done" + (if (s.doneBy.isEmpty()) "" else " · marked by ${s.doneBy}")
        else -> "Accepted — not marked done yet"
    }
    AlertDialog(onDismissRequest = onClose, title = { Text(s.title) }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            Text("${rShort(s.day)} · ${Roster.span(s.start, s.end)} · ${Roster.hours(maxOf(s.end - s.start, 0))}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(tr("For") + ": ${s.name} · ${s.tag}")
            Text(tr("Given by") + ": " + (if (s.by == s.userID) tr("Self") else s.byName))
            Text(statusText, fontWeight = FontWeight.SemiBold, color = when (s.status) { "done" -> ROk; "declined" -> RBad; "waiting" -> RWarn; else -> MaterialTheme.colorScheme.onSurface })
            if (s.notes.isNotEmpty()) Text(s.notes, Modifier.padding(top = 4.dp))
            if (s.linkTitle.isNotEmpty()) {
                val tid = s.link.removePrefix("task:")
                val there = s.link.startsWith("task:") && app.store.taskList().any { it.id == tid }
                Text("🔗 " + tr("Task") + ": ${s.linkTitle}" + if (there) "  ›" else "", (if (there) Modifier.clickable { openTask(tid) } else Modifier).padding(top = 4.dp),
                    color = if (there) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            b.punches[s.memberID]?.let { Text("🕘 $it", fontSize = 12.sp, color = ROk) }
            // What was recorded at punch in and punch out: the time and the photos, for everyone who can see this work.
            listOf("inAt" to "photosIn", "outAt" to "photosOut").forEach { (tk, pk) ->
                if (rd.has(tk)) {
                    val at = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(SwiftDate.toMillis(rd.optDouble(tk))))
                    Text("📸 " + tr(if (tk == "inAt") "Punched in" else "Punched out") + " · $at", Modifier.padding(top = 6.dp), fontWeight = FontWeight.SemiBold)
                    val atts = rd.optJSONArray(pk)?.let { a -> (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o -> Att.from(o) } } } ?: emptyList()
                    if (atts.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp)) { atts.forEach { a -> PunchThumb(a.thumb) { viewing = a } } }
                }
            }
            if (closed) Text("🔒 " + tr("The day is closed."), Modifier.padding(top = 8.dp), color = Color.Gray)
            else {
                if (mine && s.status == "waiting") {
                    Button({ update { it.put("accept", 1) } }, Modifier.padding(top = 8.dp)) { Text(tr("Accept")) }
                    TextButton({ declining = true }) { Text(tr("Decline"), color = RBad) }
                    if (declining) {
                        OutlinedTextField(reason, { reason = it }, label = { Text(tr("Reason")) }, modifier = Modifier.fillMaxWidth())
                        TextButton({ update { it.put("accept", 2).put("reason", reason.trim()) } }, enabled = reason.isNotBlank()) { Text(tr("Send decline")) }
                    }
                }
                if (mine && s.status == "accepted" && punchKind.isNotEmpty()) {
                    Text(tr(if (punchKind == "in") "Punch in" else "Punch out"), Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold)
                    if (shots.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp)) { shots.toList().forEach { p -> PunchThumb(p.att.thumb) { shots.remove(p) } } }
                        Text(tr("Tap a photo to remove it."), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton({ shoot() }, Modifier.padding(top = 6.dp), enabled = !punchBusy && shots.size < 6) {
                        Text("📷 " + tr(if (punchBusy) "Please wait…" else if (shots.isEmpty()) (if (punchKind == "in") "Punch in: take a photo" else "Punch out: take a photo") else "Take another photo"))
                    }
                    if (shots.isNotEmpty()) Button({ finishPunch() }, Modifier.padding(top = 4.dp), enabled = !punchBusy) { Text("✔️ " + tr(if (punchKind == "in") "Punch in now" else "Punch out now")) }
                    if (punchNote.isNotEmpty()) Text(punchNote, fontSize = 12.sp, color = RWarn)
                    Text(tr("Photos are taken with the camera now (not from the gallery) and stamped with the place, date and time. Up to 6 photos. Punch out also marks the work done."), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // A25: with the photo rule on, the person finishes their own work only by punching out with a photo.
                if ((b.isStaff || (mine && !b.photoRule)) && s.status == "accepted")
                    Button({ update { it.put("done", true).put("doneAt", SwiftDate.now()).put("doneBy", app.store.myName) } }, Modifier.padding(top = 8.dp)) { Text("✔️ " + tr("Mark done")) }
                if (b.photoRule && s.status == "accepted") Text(tr("Company rule: a photo is needed at the start and the end of each work."), fontSize = 11.sp, color = RWarn)
                if ((mine || b.isStaff) && s.status == "done")
                    TextButton({ update { it.put("done", false).put("doneBy", ""); it.remove("doneAt") } }) { Text(tr("Mark as not done")) }
                if (b.isStaff && (s.status == "declined" || s.status == "waiting")) {
                    TextButton({ giving = !giving }) { Text(tr("Give it to someone else")) }
                    if (giving) b.people.filter { it.id != s.memberID }.forEach { p ->
                        TextButton({ update(memberID = p.id, loud = true) { it.put("userID", p.userID).put("name", p.name).put("accept", if (p.userID.isEmpty() || p.userID == b.me) 1 else 0).put("reason", "") } }) { Text("→ ${p.name}") }
                    }
                }
                if (b.isStaff || (mine && s.by == b.me)) Row {
                    TextButton({ edit(s) }) { Text(tr("Change")) }
                    TextButton({ update(deleted = true) { } }) { Text(tr("Remove"), color = RBad) }
                }
            }
        }
    }, confirmButton = { PlainButton(onClose) { Text(tr("Close")) } })
}

@Composable
private fun RosterCoverDialog(app: AppState, b: RBoard, company: Rec, id: String, member: String, day: String, toDay: String, onClose: () -> Unit) {
    if (id.isNotEmpty()) {
        val cv = b.covers.firstOrNull { it.id == id }
        if (cv == null) { AlertDialog(onDismissRequest = onClose, text = { Text(tr("This handover was cancelled.")) }, confirmButton = { PlainButton(onClose) { Text(tr("Close")) } }); return }
        var reason by remember { mutableStateOf("") }
        var declining by remember { mutableStateOf(false) }
        fun update(loud: Boolean = false, deleted: Boolean = false, change: (JSONObject) -> Unit) {
            val r = app.store.attRec(id) ?: return
            val d = JSONObject(r.d.toString()); change(d)
            app.bg { app.sync.rosterSave(company, r.s("memberID"), r.s("day"), r, d, deleted, loud) }
            onClose()
        }
        AlertDialog(onDismissRequest = onClose, title = { Text(tr("Charge handover")) }, text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text(tr("Away") + ": ${cv.name}")
                Text(tr("Days") + ": " + (if (cv.day == cv.lastDay) rShort(cv.day) else rShort(cv.day) + " – " + rShort(cv.lastDay)))
                Text(tr("In charge") + ": ${cv.toName}")
                Text(when (cv.status) { "accepted" -> "Accepted"; "declined" -> "Declined" + (if (cv.reason.isEmpty()) "" else " — ${cv.reason}"); else -> "Waiting for ${cv.toName}" },
                    fontWeight = FontWeight.SemiBold, color = when (cv.status) { "accepted" -> ROk; "declined" -> RBad; else -> RWarn })
                Text(tr("Work handed over"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                Text(cv.notes.ifEmpty { tr("No work listed.") }, fontSize = 12.sp)
                if (cv.toUser == b.me && cv.status == "waiting") {
                    Button({ update(loud = true) { it.put("accept", 1) } }, Modifier.padding(top = 8.dp)) { Text(tr("Accept — I take charge")) }
                    TextButton({ declining = true }) { Text(tr("I cannot"), color = RBad) }
                    if (declining) {
                        OutlinedTextField(reason, { reason = it }, label = { Text(tr("Reason")) }, modifier = Modifier.fillMaxWidth())
                        TextButton({ update(loud = true) { it.put("accept", 2).put("reason", reason.trim()) } }, enabled = reason.isNotBlank()) { Text(tr("Send")) }
                    }
                }
                if (b.isStaff && cv.status != "accepted") {
                    Text(tr("Assign someone else"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    b.people.filter { it.id != cv.memberID && it.userID != cv.toUser && it.userID.isNotEmpty() }.forEach { p ->
                        TextButton({ update(loud = true) { it.put("toUser", p.userID).put("toName", p.name).put("toMember", p.id).put("accept", if (p.userID == b.me) 1 else 0).put("reason", "") } }) { Text("→ ${p.name}") }
                    }
                }
                if (b.isStaff || cv.userID == b.me) TextButton({ update(deleted = true) { } }) { Text(tr("Cancel this handover"), color = RBad) }
            }
        }, confirmButton = { PlainButton(onClose) { Text(tr("Close")) } })
        return
    }
    var from by remember { mutableStateOf(member.ifEmpty { b.myMember }) }
    var first by remember { mutableStateOf(if (day.isEmpty()) AttData.date(AttData.key(System.currentTimeMillis())) else AttData.date(day)) }
    var last by remember { mutableStateOf(if (toDay.isEmpty()) first else AttData.date(toDay)) }
    val suggested = if (b.isStaff) b.suggestCover(from, AttData.key(first), AttData.key(last)) else null
    var to by remember { mutableStateOf(suggested?.id ?: "") }
    var fromOpen by remember { mutableStateOf(false) }
    var toOpen by remember { mutableStateOf(false) }
    // The company's people for owner and admins; my iTeam contacts for everyone else.
    val choices: List<Triple<String, String, String>> = if (b.isStaff) b.people.filter { it.id != from && it.userID.isNotEmpty() }.map { Triple(it.id, it.userID, it.name) }
        else app.store.contacts.values.filter { it.userID != b.me && it.name.isNotEmpty() }.sortedBy { it.name.lowercase() }.map { Triple("u:" + it.userID, it.userID, it.name) }
    val text = b.handoverText(from, AttData.key(first), AttData.key(last))
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Hand over charge")) }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            if (b.isStaff) Box { TextButton({ fromOpen = true }) { Text(tr("Who is away") + ": " + (b.person(from)?.name ?: tr("Choose"))) }
                DropdownMenu(fromOpen, { fromOpen = false }) { b.people.forEach { p -> DropdownMenuItem({ Text(p.name) }, { from = p.id; fromOpen = false }) } } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("From") + " "); TextButton({ first = rAdd(first, Calendar.DAY_OF_YEAR, -1) }) { Text("‹") }; Text(rFmt(first, "d MMM"))
                TextButton({ first = rAdd(first, Calendar.DAY_OF_YEAR, 1); if (last < first) last = first }) { Text("›") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("To") + " "); TextButton({ if (rAdd(last, Calendar.DAY_OF_YEAR, -1) >= first) last = rAdd(last, Calendar.DAY_OF_YEAR, -1) }) { Text("‹") }; Text(rFmt(last, "d MMM"))
                TextButton({ last = rAdd(last, Calendar.DAY_OF_YEAR, 1) }) { Text("›") }
            }
            Box { TextButton({ toOpen = true }) { Text(tr("Takes charge") + ": " + (choices.firstOrNull { it.first == to }?.third ?: tr("Choose"))) }
                DropdownMenu(toOpen, { toOpen = false }) { choices.forEach { c -> DropdownMenuItem({ Text(c.third) }, { to = c.first; toOpen = false }) } } }
            Text(if (suggested != null) "Suggested: ${suggested.name} — free on these days with the least work." else tr("They are asked to accept. If they cannot, an admin assigns someone so the work goes on."),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(tr("Work handed over"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            Text(text.ifEmpty { tr("No work on the roster for these days.") }, fontSize = 12.sp)
        }
    }, confirmButton = { TextButton({
        val c = choices.firstOrNull { it.first == to } ?: return@TextButton
        val d = Roster.data("cover").put("userID", b.person(from)?.userID ?: b.me).put("name", b.person(from)?.name ?: app.store.myName)
            .put("toUser", c.second).put("toName", c.third).put("toMember", if (b.isStaff) c.first else "").put("toDay", AttData.key(last)).put("notes", text)
            .put("accept", if (c.second == b.me) 1 else 0)
        app.bg { app.sync.rosterSave(company, from, AttData.key(first), null, d, loud = true) }
        onClose()
    }, enabled = to.isNotEmpty() && from.isNotEmpty()) { Text(tr("Ask them to take charge")) } }, dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}

@Composable
private fun RosterCloseDialog(app: AppState, b: RBoard, company: Rec, day: String, onClose: () -> Unit) {
    val list = b.slots.filter { it.day == day && it.status != "declined" && it.tag != "Break" }
    val open = list.filter { it.status != "done" }
    val closed = day in b.closed
    fun setClosed(on: Boolean) {
        val d = Roster.data("close").put("notes", "${list.size - open.size} done" + (if (open.isNotEmpty()) ", ${open.size} not done" else ""))
        val old = app.store.attRec("attros_close_${company.id}_$day")
        app.bg {
            val item = app.sync.rosterItem(company.id, "", day, old, d, deleted = !on)
            app.sync.rosterSend(listOf(item), company.d, list.map { it.userID }.distinct(), loud = on, preview = if (on) "🔒 Roster closed for ${rShort(day)}" else null)
        }
        onClose()
    }
    AlertDialog(onDismissRequest = onClose, title = { Text(rShort(day)) }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            Text("${list.size - open.size} of ${list.size} " + tr("done"), fontWeight = FontWeight.Bold)
            if (closed) Text("🔒 " + tr("This day is closed."), color = Color.Gray)
            b.people.filter { p -> list.any { it.memberID == p.id } }.forEach { p ->
                Text(p.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                b.punches[p.id]?.let { Text(it, fontSize = 11.sp, color = ROk) }
                list.filter { it.memberID == p.id }.forEach { s ->
                    Text((if (s.status == "done") "✔️ " else if (s.status == "waiting") "⏳ " else "○ ") + s.title + " · " + Roster.span(s.start, s.end), fontSize = 13.sp,
                        color = if (s.status == "done") MaterialTheme.colorScheme.onSurface else RWarn)
                }
            }
            if (b.isStaff) {
                if (!closed && open.any { it.status == "accepted" })
                    TextButton({ val acc = open.filter { it.status == "accepted" }; app.bg { rosterMarkDone(app, company, acc) }; onClose() }, Modifier.padding(top = 8.dp)) { Text("✔️ " + tr("Mark all work done")) }
                if (closed) TextButton({ setClosed(false) }) { Text("🔓 " + tr("Reopen the day")) }
                else Button({ setClosed(true) }) { Text("🔒 " + (if (open.isEmpty()) tr("Close the day") else "Close the day with ${open.size} not done")) }
                Text(tr("People mark their own work done. You check it here and close the day; after that the day cannot be changed unless you reopen it."),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }, confirmButton = { PlainButton(onClose) { Text(tr("Close")) } })
}

@Composable
private fun RosterTemplateDialog(app: AppState, b: RBoard, company: Rec, date: Long, member: String, onClose: () -> Unit) {
    var pick by remember { mutableStateOf("office") }
    var members by remember { mutableStateOf(if (member.isEmpty()) emptySet() else setOf(member)) }
    var range by remember { mutableStateOf(0) }
    var open by remember { mutableStateOf(false) }
    val t = Roster.templates.firstOrNull { it.id == pick } ?: Roster.templates[0]
    fun days(): List<Long> {
        val s = AttData.date(AttData.key(date))
        val last = when (range) { 1 -> rWeek(s).last(); 2 -> rMonth(s).last(); else -> s }
        val out = mutableListOf<Long>(); var d = s
        while (d <= last && out.size < 40) { if (range == 0 || !b.isOff(d)) out.add(d); d = rAdd(d, Calendar.DAY_OF_YEAR, 1) }
        return out
    }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Ready-made day")) }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            Box { TextButton({ open = true }) { Text(tr("Roster") + ": ${t.name}") }
                DropdownMenu(open, { open = false }) { Roster.templates.forEach { x -> DropdownMenuItem({ Text(x.name) }, { pick = x.id; open = false }) } } }
            Text(t.about, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            t.parts.forEach { p -> Text("${Roster.span(p.start, p.end)} · ${p.title}", fontSize = 13.sp) }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp)) {
                listOf(rFmt(date, "EEE d MMM"), tr("Rest of this week"), tr("Rest of this month")).forEachIndexed { i, l -> FilterChip(range == i, { range = i }, { Text(l) }, Modifier.padding(end = 6.dp)) }
            }
            if (b.isStaff) { Text(tr("For whom"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)); RPeoplePick(b, members) { id -> members = if (id in members) members - id else members + id } }
            Text(tr("You can change or remove any entry after it is added. Days that already have work at the same time are skipped."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({
        val list = days(); val chosen = b.people.filter { it.id in members }
        app.bg {
            val items = mutableListOf<JSONObject>(); val users = mutableSetOf<String>()
            for (p in chosen) for (d in list) {
                val k = AttData.key(d)
                val now = b.slots(p.id, k).filter { it.status != "declined" }
                for (part in t.parts) {
                    if (now.any { it.start < part.end && part.start < it.end }) continue
                    val x = workData(p, part.start, part.end, part.title, part.tag, "", b.me).put("quiet", items.isNotEmpty())
                    if (items.isEmpty()) x.put("batch", "set the “${t.name}” roster for ${if (chosen.size == 1) p.name else "${chosen.size} people"} on ${list.size} day${if (list.size == 1) "" else "s"}")
                    items.add(app.sync.rosterItem(company.id, p.id, k, null, x)); users.add(p.userID)
                }
            }
            sendChunks(app, company, items, users, "🗓 ${t.name} roster")
        }
        onClose()
    }, enabled = members.isNotEmpty()) { Text(tr("Add")) } }, dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}

/** The week as plain lines for the PDF: person, then each day with its blocks, hours and what is still open. */
private fun rosterWeekLines(b: RBoard, week: List<Long>, who: List<RPerson>): List<String> {
    val out = mutableListOf<String>()
    for (p in who) {
        var total = 0
        out += ""; out += p.name.uppercase() + (if (p.role.isNotEmpty()) "  ·  " + p.role else "")
        for (d in week) {
            val k = AttData.key(d); val sl = b.slots(p.id, k).sortedBy { it.start }
            val lv = b.leave(p.id, k)
            if (sl.isEmpty() && lv == null) { b.holiday(k)?.let { out += "  " + rShort(k) + ": holiday — $it" } ?: run { if (!b.isOff(d)) out += "  " + rShort(k) + ": —" }; continue }
            total += b.minutes(p.id, k)
            out += "  " + rShort(k) + (b.holiday(k)?.let { "  ·  HOLIDAY ($it)" } ?: "") + "  ·  " + Roster.hours(b.minutes(p.id, k)) + (if (lv != null) "  ·  ON LEAVE" else "") + (b.cover(p.id, k)?.let { "  ·  charge with " + it.toName } ?: "")
            for (s in sl) out += "      " + Roster.span(s.start, s.end) + "   " + s.title + "  [" + s.tag + "]  " +
                when (s.status) { "done" -> "✓ done"; "declined" -> "✗ declined"; "waiting" -> "… waiting"; else -> "" }
        }
        out += "  Week total: " + Roster.hours(total)
    }
    if (out.isEmpty()) out += "No work planned this week."
    return out
}
