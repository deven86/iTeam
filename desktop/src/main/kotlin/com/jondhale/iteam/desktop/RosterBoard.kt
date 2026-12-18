package com.jondhale.iteam.desktop

import androidx.compose.ui.graphics.Color
import com.jondhale.iteam.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Roster planning rules, ported as-is from android/…/RosterUI.kt (same as iPhone RosterViews.swift): who does what,
// half-hour by half-hour; attention notes, suggestions and vacant spots. Keep in step with the phones.

val ROk = Color(0xFF2E9E4F)
val RWarn = Color(0xFFF57C00)
val RBad = Color(0xFFD32F2F)
val RLeaveC = Color(0xFF8E44AD)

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

fun rShort(key: String): String = SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(AttData.date(key)))
fun rFmt(ms: Long, pattern: String): String = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
fun rAdd(ms: Long, field: Int, n: Int): Long = Calendar.getInstance().apply { timeInMillis = ms; add(field, n) }.timeInMillis
fun rWeek(ms: Long): List<Long> {
    val c = Calendar.getInstance().apply { timeInMillis = AttData.date(AttData.key(ms)) }
    val back = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
    c.add(Calendar.DAY_OF_YEAR, -back)
    return (0 until 7).map { i -> rAdd(c.timeInMillis, Calendar.DAY_OF_YEAR, i) }
}
fun rMonth(ms: Long): List<Long> {
    val c = Calendar.getInstance().apply { timeInMillis = AttData.date(AttData.key(ms)); set(Calendar.DAY_OF_MONTH, 1) }
    val n = c.getActualMaximum(Calendar.DAY_OF_MONTH)
    return (0 until n).map { i -> rAdd(c.timeInMillis, Calendar.DAY_OF_YEAR, i) }
}
fun rHoursShort(m: Int): String = if (m % 60 == 0) "${m / 60}" else "${m / 60}.5"

class RBoard(val company: Rec, dateMs: Long) {
    val me: String = Engine.store.me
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
    val holidays: Map<String, String> = Engine.sync.attAll("holiday", company.id).filter { !it.deleted && it.status == "approved" }
        .associate { it.s("day") to it.d.optString("name") }
    fun holiday(day: String): String? = holidays[day]
    fun dayNote(ms: Long): String = holidays[AttData.key(ms)]?.let { "🎌 $it" } ?: ""

    init {
        val ppl = mutableListOf<RPerson>()
        for (m in Engine.sync.attAll("member", company.id)) {
            val d = m.d
            if (m.deleted || !d.optBoolean("active", true) || (d.has("accepted") && !d.optBoolean("accepted"))) continue
            val user = d.optString("userID")
            if (user == me) myMember = m.id
            if (!isStaff && user != me) continue
            ppl.add(RPerson(m.id, user, m.memberName.ifEmpty { Engine.store.name(user) }, d.optString("designation"), d.optBoolean("visiting")))
        }
        people = ppl.sortedBy { it.name.lowercase() }
        val sl = mutableListOf<RSlot>(); val cv = mutableListOf<RCover>(); val cl = mutableSetOf<String>()
        for (r in Engine.sync.attAll("roster", company.id)) {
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
        leaves = Engine.sync.attAll("leave", company.id).filter { !it.deleted && it.status != "rejected" }.map {
            RLeave(it.id, it.s("memberID"), AttData.key(it.d.dateMs("from") ?: 0), AttData.key(it.d.dateMs("to") ?: 0), it.status)
        }
        val key = AttData.key(dateMs)
        val pm = mutableMapOf<String, String>()
        for (p in Engine.sync.attAll("entry", company.id)) {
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



fun workData(p: RPerson, start: Int, end: Int, title: String, tag: String, notes: String, me: String): JSONObject =
    Roster.data("work").put("userID", p.userID).put("name", p.name).put("start", start).put("end", end).put("title", title).put("tag", tag).put("notes", notes)
        .put("accept", if (p.userID.isEmpty() || p.userID == me) 1 else 0)

fun rosterSendChunks(company: Rec, items: List<JSONObject>, users: Set<String>, preview: String) {
    items.chunked(120).forEachIndexed { i, part -> Engine.sync.rosterSend(part, company.d, users.toList(), loud = i == 0, preview = if (i == 0) preview else null) }
}

fun rosterMarkDone(company: Rec, open: List<RSlot>) {
    val items = mutableListOf<JSONObject>(); val users = mutableSetOf<String>()
    for (s in open) {
        val r = Engine.store.attRec(s.id) ?: continue
        val d = JSONObject(r.d.toString()).put("done", true).put("doneAt", SwiftDate.now()).put("doneBy", Engine.store.myName).put("batch", "").put("quiet", items.isNotEmpty())
        items.add(Engine.sync.rosterItem(company.id, r.s("memberID"), r.s("day"), r, d)); users.add(s.userID)
    }
    Engine.sync.rosterSend(items, company.d, users.toList())
}

fun rosterCopyWeek(b: RBoard, company: Rec, date: Long, who: List<RPerson>) {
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
            items.add(Engine.sync.rosterItem(company.id, p.id, k, null, x)); users.add(p.userID)
        }
    }
    rosterSendChunks(company, items, users, "🗓 Roster for the week")
}
