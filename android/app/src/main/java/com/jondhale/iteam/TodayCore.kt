package com.jondhale.iteam

// Today (20 Dec 2026), shared by the phone and the PC: one place for what the owner has to decide today, what needs
// attention because it has waited too long, today's schedule from every module, and who is present.
// It only reads what the modules already keep: nothing new is stored or sent.

/** 21 Dec 2026: someone with no profile picture gets one of the Fluffy cats on a soft colour —
 *  always the same cat and colour for the same name, so it does not change from screen to screen. */
object FluffyCats {
    val ids = listOf("skykit", "batcat")
    val tints = listOf(0xFFBFE9F7, 0xFFFFD3C2, 0xFFC8F0DA, 0xFFE2D2FF, 0xFFFFE9B8, 0xFFC9EEF1, 0xFFFFD1E3, 0xFFD6EFC2)
    private fun hash(name: String) = name.trim().lowercase().fold(5381) { h, c -> h * 33 + c.code } and 0x7fffffff
    fun pick(name: String): String = ids[hash(name) % ids.size]
    fun tint(name: String): Long = tints[(hash(name) / 7) % tints.size]
}

/** One line on Today: where it opens is each app's own screen (Go). */
class TodayRow(val icon: String, val title: String, val detail: String, val at: Long?, val go: Go?, val red: Boolean = false)

class PresentRow(val company: String, val companyID: String, val present: Int, val total: Int, val onLeave: Int, val notIn: Int, val absent: Int)

class TodayData(
    val decide: List<InboxItem>,              // waiting on me, oldest first (the Approvals inbox)
    val groups: List<Pair<String, Int>>,      // …counted by module: "Attendance" to 3
    val attention: List<TodayRow>,
    val schedule: List<TodayRow>,
    val present: List<PresentRow>,
)

/** A hearing or a deadline of a matter I own or am on the case team of (the Law Pro diary's rule). */
class LawDate(val id: String, val matterID: String, val ms: Long, val deadline: Boolean, val matter: String, val court: String, val caseNo: String, val purpose: String)

fun Sync.lawDates(): List<LawDate> {
    val all = store.bizList("legal").filter { !it.deleted }
    val matters = all.filter { it.parentID.isEmpty() }.associateBy { it.id }
    return all.filter { it.kind == "hearing" || it.kind == "deadline" }.mapNotNull { r ->
        val m = matters[r.parentID] ?: return@mapNotNull null
        if (m.owner != me && store.conv(m.conv)?.isGroup != true) return@mapNotNull null
        val deadline = r.kind == "deadline"
        val st = r.status
        if (if (deadline) st == "Done" else st in listOf("Done", "Adjourned")) return@mapNotNull null
        val ms = (if (deadline) r.due else r.date) ?: return@mapNotNull null
        val court = m.extra("Court / bench").ifEmpty { m.s("subtitle").substringBefore(",").trim() }
        LawDate(r.id, m.id, ms, deadline, m.title, court, m.extra("Case number"), r.title)
    }.sortedBy { it.ms }
}

/** What a task card shows without opening the task. */
class TaskCardInfo(val steps: Int, val stepsDone: Int, val files: Int, val comments: Int, val spent: Double, val meetings: Int)

fun Sync.taskCardInfo(): Map<String, TaskCardInfo> {
    val steps = HashMap<String, IntArray>(); val files = HashMap<String, Int>(); val spent = HashMap<String, Double>(); val meets = HashMap<String, Int>()
    for (c in xs("chk")) { if (c.deleted) continue; val a = steps.getOrPut(c.s("taskID")) { IntArray(2) }; a[0]++; if (c.p.optBoolean("done")) a[1]++ }
    for (f in xs("tfile")) if (!f.deleted) files[f.s("taskID")] = (files[f.s("taskID")] ?: 0) + 1
    for (e in xs("exp")) if (!e.deleted) spent[e.s("taskID")] = (spent[e.s("taskID")] ?: 0.0) + e.p.optDouble("amount", 0.0).let { if (it.isNaN()) 0.0 else it }
    for (m in xs("meet")) if (!m.deleted && m.s("taskID").isNotEmpty()) meets[m.s("taskID")] = (meets[m.s("taskID")] ?: 0) + 1
    val out = HashMap<String, TaskCardInfo>()
    for (t in store.taskList()) {
        val s = steps[t.id]
        out[t.id] = TaskCardInfo(s?.get(0) ?: 0, s?.get(1) ?: 0, files[t.id] ?: 0, t.comments.size, spent[t.id] ?: 0.0, meets[t.id] ?: 0)
    }
    return out
}

private fun plural(n: Int, one: String, many: String = one + "s") = "$n " + (if (n == 1) one else many)
private fun clock(ms: Long): String = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(ms))

fun Sync.today(): TodayData {
    val now = System.currentTimeMillis()
    val todayKey = AttData.key(now)
    val dayStart = AttData.date(todayKey)
    val dayEnd = dayStart + 86_400_000L
    val yesterdayKey = AttData.key(dayStart - 43_200_000L)
    fun daysSince(ms: Long) = ((dayStart - ms) / 86_400_000L).toInt() + 1

    val (forMe, byMe) = runCatching { inbox() }.getOrDefault(emptyList<InboxItem>() to emptyList())
    val groups = forMe.groupBy { it.module }.map { it.key to it.value.size }.sortedByDescending { it.second }

    val attention = mutableListOf<TodayRow>()
    val schedule = mutableListOf<TodayRow>()

    // 1. Waiting on me for three days or more.
    forMe.filter { it.waitingDays >= 3 }.take(6).forEach {
        attention += TodayRow("⏳", it.title, it.module + " · waiting on you for " + plural(it.waitingDays, "day"), it.since, it.open, it.waitingDays >= 7)
    }
    // 2. Raised by me and stuck with someone else for five days or more (stock, procurement, payments…).
    byMe.filter { it.waitingDays >= 5 }.sortedBy { it.since }.take(5).forEach {
        attention += TodayRow("🕰", it.title, it.module + " · with others for " + plural(it.waitingDays, "day"), it.since, it.open, it.waitingDays >= 10)
    }

    // Tasks: overdue (attention) and due today (schedule).
    runCatching {
        val tasks = store.taskList().filter { it.status != "done" && !it.deleted && (it.assignees.contains(me) || it.createdBy == me || it.assignees.isEmpty()) }
        tasks.filter { (it.due ?: Long.MAX_VALUE) < dayStart }.sortedBy { it.due }.take(6).forEach { t ->
            val who = t.assignees.filter { it != me }.take(2).joinToString { store.name(it) }
            attention += TodayRow("☑️", t.title, "Task · overdue by " + plural(daysSince(t.due!!), "day") + (if (who.isEmpty()) "" else " · $who"), t.due, Go.Task(t.id), true)
        }
        tasks.filter { (it.due ?: Long.MAX_VALUE) in dayStart until dayEnd }.forEach { t ->
            schedule += TodayRow("☑️", t.title, "Task" + (t.conv?.let { c -> store.conv(c)?.title }?.let { " · $it" } ?: ""), t.due, Go.Task(t.id))
        }
    }

    // Attendance and roster, for companies where I am the owner or an admin.
    val present = mutableListOf<PresentRow>()
    runCatching {
        val att = store.attList().filter { !it.deleted }
        val companies = att.filter { it.ak == "company" && isStaff(it.d, me) && !it.d.optBoolean("archived") }
        for (c in companies) {
            val mine = att.filter { it.s("companyID") == c.id }
            val members = mine.filter { it.ak == "member" && it.d.optBoolean("active", true) && (it.d.optString("userID").isEmpty() || it.d.optBoolean("accepted", false)) }
            if (members.isNotEmpty()) {
                val leaves = mine.filter { it.ak == "leave" }; val holidays = mine.filter { it.ak == "holiday" }
                val entries = mine.filter { it.ak == "entry" && it.s("day") == todayKey }.associateBy { it.s("memberID") }
                var p = 0; var l = 0; var open = 0; var absent = 0; var counted = 0
                for (m in members) {
                    when (attStatus(m, c.d, now, entries[m.id], leaves, holidays)) {
                        "present", "grace", "late", "halfday" -> { p++; counted++ }
                        "leave", "unpaid" -> { l++; counted++ }
                        "open" -> { open++; counted++ }
                        "absent" -> { absent++; counted++ }
                        else -> {}     // holiday, weekly off, not joined yet: not expected today
                    }
                }
                if (counted > 0) present += PresentRow(c.d.optString("name"), c.id, p, counted, l, open, absent)
            }
            // Roster: today's duties nobody accepted or that were declined; yesterday's work not marked done.
            val duties = mine.filter { it.ak == "roster" && it.d.optString("type", "work").ifEmpty { "work" } == "work" }
            val todays = duties.filter { it.s("day") == todayKey }
            val waiting = todays.count { Roster.status(it.d) == "waiting" }
            val declined = todays.count { Roster.status(it.d) == "declined" }
            val closedYesterday = mine.any { it.ak == "roster" && it.s("day") == yesterdayKey && it.d.optString("type") == "close" }
            val notDone = if (closedYesterday) 0 else duties.count { it.s("day") == yesterdayKey && Roster.status(it.d) == "accepted" && it.d.optString("tag") != "Break" }
            val parts = listOfNotNull(
                if (declined > 0) plural(declined, "duty", "duties") + " declined today" else null,
                if (waiting > 0) plural(waiting, "duty", "duties") + " not accepted yet" else null,
                if (notDone > 0) plural(notDone, "duty", "duties") + " not marked done yesterday" else null)
            if (parts.isNotEmpty()) attention += TodayRow("🗓", "Roster not followed — " + c.d.optString("name"), parts.joinToString(" · "), null, Go.Roster, declined > 0)
            // My own duties today.
            todays.filter { it.d.optString("userID") == me && Roster.status(it.d) != "declined" }.forEach { r ->
                val at = dayStart + r.d.optInt("start") * 60_000L
                schedule += TodayRow("🗓", r.d.optString("title").ifEmpty { r.d.optString("tag") }, "Roster · " + Roster.span(r.d.optInt("start"), r.d.optInt("end")) + " · " + c.d.optString("name"), at, Go.Roster)
            }
        }
    }

    // Law: a hearing whose date has passed with nothing written; today's hearings and deadlines.
    runCatching {
        val law = lawDates()
        law.filter { it.ms < dayStart }.take(5).forEach {
            attention += TodayRow("⚖️", it.matter, (if (it.deadline) "Deadline passed on " else "Hearing on ") + dateText(it.ms) + (if (it.deadline) "" else " — write what happened"), it.ms, Go.Matter(it.matterID), true)
        }
        law.filter { it.ms in dayStart until dayEnd }.forEach {
            schedule += TodayRow("⚖️", it.matter, listOf(if (it.deadline) "Deadline" else "Hearing", it.purpose, it.court).filter { s -> s.isNotEmpty() }.joinToString(" · "), it.ms, Go.Matter(it.matterID))
        }
    }

    // Finance: dues that are late, and dues of today.
    runCatching {
        val dues = store.finList().filter { !it.deleted && it.status == "due" }
        dues.filter { it.finDate < dayStart }.sortedBy { it.finDate }.take(4).forEach {
            attention += TodayRow("💸", (if (it.isIn) "Receive " else "Pay ") + money(it.amount) + " — " + it.d.optString("title").ifEmpty { it.d.optString("party") },
                "Finance · due " + dateText(it.finDate) + " · late by " + plural(daysSince(it.finDate), "day"), it.finDate, Go.Finance, daysSince(it.finDate) >= 7)
        }
        dues.filter { it.finDate in dayStart until dayEnd }.forEach {
            schedule += TodayRow("💸", (if (it.isIn) "Receive " else "Pay ") + money(it.amount) + " — " + it.d.optString("title").ifEmpty { it.d.optString("party") }, "Finance · due today", null, Go.Finance)
        }
    }

    // Meetings and events of today.
    runCatching {
        store.miscList("meet").filter { !it.deleted }.forEach { m ->
            val at = SwiftDate.toMillis(m.p.optDouble("start"))
            if (at in dayStart until dayEnd) schedule += TodayRow("📅", m.s("title"), "Meeting · " + (if (m.p.optBoolean("online")) "online" else m.s("place").ifEmpty { "in person" }), at, Go.Meetings)
        }
        store.miscList("event").filter { !it.deleted }.forEach { e ->
            val at = SwiftDate.toMillis(e.p.optDouble("start"))
            if (at in dayStart until dayEnd) schedule += TodayRow("🎉", e.s("title"), "Event" + (e.s("place").let { if (it.isEmpty()) "" else " · $it" }), at, Go.Events)
        }
    }

    return TodayData(forMe, groups, attention, schedule.sortedBy { it.at ?: (dayEnd - 1) }, present.sortedBy { it.company })
}

/** "9:30 AM" for a row with a time today, "" for one without. */
fun TodayRow.timeText(): String = at?.let { clock(it) } ?: ""

/** A month of days for a calendar: 6 weeks starting on Monday, each with its day start in ms. */
fun calendarGrid(year: Int, month0: Int): List<Long> {
    val c = java.util.Calendar.getInstance().apply { clear(); set(year, month0, 1, 0, 0, 0) }
    val back = (c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7      // Monday = 0
    c.add(java.util.Calendar.DAY_OF_MONTH, -back)
    return (0 until 42).map { val ms = c.timeInMillis; c.add(java.util.Calendar.DAY_OF_MONTH, 1); ms }
}
