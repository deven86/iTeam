package com.jondhale.iteam

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// Loom (26 Dec 2026): iTeam's own look, shared by the PC and Android. The day is a loom of eight threads. What is
// finished is woven cloth, what is still to come is loose thread, and things that depend on each other are tied.
// This file holds the colours, what goes on the loom (read from what the modules already keep) and the drawing.

/** Loom is a paid theme: ₹1,000 once. Free for the owner and the co-owners, family and friends the owner added. */
object LoomTheme {
    const val SLUG = "loom"
    const val PRICE = "₹1,000"
    /** The owner's list comes from the server; the last answer is kept so the look does not drop out when offline. */
    fun owns(store: Store): Boolean {
        val me = store.me
        if (me.isEmpty()) return false
        if (Chairman.id.isNotEmpty()) {
            val free = Chairman.id == me || me in Chairman.people
            val kept = if (free) me else ""
            if (store.pref("loom.free") != kept) store.setPref("loom.free", kept)
            if (free) return true
        } else if (store.pref("loom.free") == me) return true
        return store.pref("theme.owned").split(',').contains(SLUG)
    }
}

class LoomColors(val night: Boolean, val bg: Color, val ink: Color, val soft: Color, val line: Color, val card: Color,
                 val warp: Color, val warp2: Color, val thread: List<Color>, val text: List<Color>, val late: Color) {
    companion object {
        private fun l(vararg v: Long) = v.map { Color(0xFF000000 or it) }
        val day = LoomColors(false, Color(0xFFF8F9F8), Color(0xFF20223A), Color(0xFF5A5D74), Color(0xFFD5D7DE), Color.White, Color(0xFFDADCE3), Color(0xFFEBECEF),
            l(0xC4213F, 0x8A2F8F, 0x007C85, 0x3F7D1E, 0x2A3FA8, 0xE09A00, 0xD4571A, 0x20223A),
            l(0xC4213F, 0x8A2F8F, 0x007C85, 0x3F7D1E, 0x2A3FA8, 0x8F5C00, 0xB24410, 0x20223A), Color(0xFFC4213F))
        private val n = l(0xFF7C90, 0xDD95E8, 0x4AD5DA, 0xA3DB66, 0x9AACFF, 0xFFC845, 0xFFA36B, 0xF1F0FF)
        val dark = LoomColors(true, Color(0xFF14163A), Color(0xFFF1F0FF), Color(0xFFB3B5DA), Color(0xFF383B72), Color(0xFF1E2150), Color(0xFF262A63), Color(0xFF1C1F4C), n, n, Color(0xFFFF7C90))
        fun of(night: Boolean) = if (night) dark else day
        /** Always the same thread colour for the same chat or task. */
        fun pick(id: String) = (id.fold(7) { h, c -> h * 31 + c.code } and 0x7fffffff) % 7
    }
}

/** The eight threads, in this order everywhere. */
val loomThreads = listOf("People", "Approvals", "Tasks", "Meetings", "Court", "Money", "Attendance", "Duties")

/** One thing on a thread. [at] is its time today; null means it is waiting and has no set time. */
class LoomKnot(val id: String, val row: Int, val at: Long?, val title: String, val detail: String, val late: Boolean, val item: InboxItem?, val go: Go?,
               val keys: Set<String>, val more: Int = 0)

/** Something already finished today: a motif in the cloth. */
class LoomMotif(val row: Int, val at: Long, val color: Int)

class LoomDay(val now: Long, val start: Long, val end: Long, val knots: List<LoomKnot>, val past: List<LoomMotif>, val notes: List<String>) {
    /** What [k] hangs together with: the same person, chat, company, matter or voucher number. At most three. */
    fun ties(k: LoomKnot): List<LoomKnot> = if (k.more > 0) emptyList() else
        knots.filter { it !== k && it.more == 0 }.map { it to it.keys.count { x -> x in k.keys } }.filter { it.second > 0 }.sortedByDescending { it.second }.take(3).map { it.first }
    val woven: Float get() = ((now - start).toFloat() / (end - start)).coerceIn(0f, 1f)
    val heading: String get() = when {
        woven < 0.12f -> "The loom is set for today"
        woven < 0.4f -> "Your day is taking shape"
        woven < 0.6f -> "Half your day is woven"
        woven < 0.82f -> "Most of your day is woven"
        else -> "The last threads of the day"
    }
}

private fun loomRow(module: String, go: Go?): Int = when {
    module == "Tasks" || module == "Task" || go is Go.Task -> 2
    module in listOf("Finance", "Accounts", "Refunds") || go === Go.Finance -> 5
    module in listOf("Leave", "Attendance", "Visits", "Holidays", "Company") || go is Go.Company -> 6
    module == "Roster" || go === Go.Roster -> 7
    go is Go.Matter -> 4
    go === Go.Meetings || go === Go.Events -> 3
    else -> 1
}

private val paperNo = Regex("[A-Z]{2,}[-/]\\d{2,4}[-/]\\d+")

/** Today as threads. It reads the same things as Today and the chat list; nothing new is stored or sent. */
fun Sync.loomDay(now: Long = System.currentTimeMillis(), room: Int = 0): LoomDay {
    val d = today()
    val dayStart = AttData.date(AttData.key(now)); val dayEnd = dayStart + 86_400_000L; val hour = 3_600_000L
    val start = min(dayStart + 8 * hour, now - hour)
    val end = maxOf(dayStart + 20 * hour, now + 3 * hour)
    val hidden = (store.prefList("chats.muted", emptyList()) + store.prefList("chats.locked", emptyList())).toSet()
    val people = store.contactList().map { it.userID to it.name }.filter { it.first != me && it.second.length >= 4 }
    val att = store.attList().filter { !it.deleted }
    val companies = att.filter { it.ak == "company" }.map { it.id to it.d.optString("name") }.filter { it.second.length >= 4 }
    val matters = store.bizList("legal").filter { !it.deleted && it.parentID.isEmpty() && it.title.length >= 6 }.map { it.id to it.title }
    fun chatName(c: Conv) = c.title.ifEmpty { peerOf(c.id)?.let { store.name(it) } ?: "Chat" }

    fun keys(text: String, go: Go?): Set<String> {
        val k = HashSet<String>()
        people.forEach { (id, n) -> if (text.contains(n, true)) k += "p:$id" }
        companies.forEach { (id, n) -> if (text.contains(n, true)) k += "c:$id" }
        matters.forEach { (id, n) -> if (text.contains(n, true)) k += "m:$id" }
        paperNo.findAll(text).forEach { k += "n:" + it.value }
        fun chat(id: String?) { if (!id.isNullOrEmpty()) { if (id.startsWith("g_")) k += "v:$id" else peerOf(id)?.takeIf { it != me }?.let { k += "p:$it" } } }
        when (go) {
            is Go.Chat -> chat(go.conv)
            is Go.Task -> store.taskList().firstOrNull { it.id == go.id }?.let { t -> chat(t.conv); (t.assignees + t.createdBy).filter { it != me && it.isNotEmpty() }.forEach { k += "p:$it" } }
            is Go.Matter -> k += "m:" + go.id
            is Go.Company -> k += "c:" + go.id
            else -> {}
        }
        return k
    }
    val all = ArrayList<LoomKnot>(); val past = ArrayList<LoomMotif>()
    fun add(row: Int, at: Long?, title: String, detail: String, late: Boolean, item: InboxItem?, go: Go?, extra: String = "") {
        val id = "$row|$title|$detail".take(200)
        if (all.none { it.id == id }) all += LoomKnot(id, row, at, title, detail, late, item, go, keys("$title $detail $extra", go))
    }
    // People: chats with something unread hang loose; chats that moved today are in the cloth.
    var unread = 0
    val convs = synchronized(store) { store.convs.values.filter { !it.left && it.id !in hidden && !it.id.startsWith("s_") }.map { it.copy() } }.sortedByDescending { it.updated }
    convs.forEach { c ->
        if (c.unread == 0 && c.updated < dayStart) return@forEach
        val last = store.messages(c.id).lastOrNull { !it.deleted && !it.system && (it.showAt == null || it.showAt <= now) } ?: return@forEach
        if (last.at in dayStart..now) past += LoomMotif(0, last.at, LoomColors.pick(c.id))
        if (c.unread > 0) {
            unread += c.unread
            val said = last.text.ifBlank { last.atts.firstOrNull()?.name ?: "a file" }.replace('\n', ' ').take(160)
            add(0, null, chatName(c), (if (c.isGroup && last.from != me) store.name(last.from).substringBefore(' ') + ": " else "") + said, false, null, Go.Chat(c.id))
        }
    }
    // Decisions waiting on me, each on the thread it belongs to.
    d.decide.forEach { i ->
        val wait = when (i.waitingDays) { 0 -> ""; 1 -> "Waiting since yesterday. "; else -> "Waiting for ${i.waitingDays} days. " }
        add(loomRow(i.module, i.open), null, i.title, wait + i.detail + (i.amount?.let { ". " + money(it) } ?: ""), i.waitingDays >= 7, i, i.open, i.company)
    }
    // Late things, without the ones already listed above as decisions.
    d.attention.filter { it.icon != "⏳" }.forEach { add(loomRow(it.detail.substringBefore(" · "), it.go), null, it.title, it.detail, true, null, it.go) }
    // Today's schedule: a time still to come is a knot at that time, a time gone by is cloth.
    d.schedule.forEach { r ->
        val at = r.at?.takeIf { it > dayStart }                         // midnight means "today, no time given"
        val row = loomRow(r.detail.substringBefore(" · "), r.go)
        if (at != null && at <= now && row != 2) past += LoomMotif(row, at, (row + 3) % 8)
        else add(row, at?.takeIf { it > now }, r.title, r.detail, at != null && at <= now, null, r.go)
    }
    // More of what is finished: tasks closed, money written and attendance marked today.
    store.taskList().forEach { t -> t.completedMs?.let { if (t.status == "done" && it in dayStart..now) past += LoomMotif(2, it, LoomColors.pick(t.id)) } }
    runCatching { store.finList().filter { !it.deleted && it.created in dayStart..now }.forEach { past += LoomMotif(5, it.created, if (it.isIn) 3 else 0) } }
    val todayKey = AttData.key(now)
    att.filter { it.ak == "entry" && it.s("day") == todayKey && it.created in dayStart..now }.forEach { past += LoomMotif(6, it.created, 2) }
    // One motif in twenty minutes on a thread is enough to see.
    val motifs = past.filter { it.at >= start }.distinctBy { it.row to it.at / 1_200_000L }

    // A key that nearly everything shares says nothing.
    val common = all.flatMap { it.keys }.groupingBy { it }.eachCount().filter { it.value > 5 }.keys
    val shown = ArrayList<LoomKnot>()
    for (row in 0..7) {
        val mine = all.filter { it.row == row }
        val timed = mine.filter { it.at != null }.sortedBy { it.at }.take(if (room > 0) room else 5)
        val waiting = mine.filter { it.at == null }.sortedWith(compareByDescending<LoomKnot> { it.item != null }.thenByDescending { it.late })
        val space = if (room > 0) (room - timed.size).coerceAtLeast(1) else if (timed.size >= 2) 2 else 3
        val keep = if (waiting.size > space) waiting.take(space - 1) else waiting
        (timed + keep).forEach { k -> shown += LoomKnot(k.id, k.row, k.at, k.title, k.detail, k.late, k.item, k.go, k.keys - common) }
        val rest = waiting.size - keep.size
        if (rest > 0) shown += LoomKnot("more$row", row, null, "$rest more", waiting.drop(keep.size).take(4).joinToString(", ") { it.title } + (if (rest > 4) " and others" else ""),
            waiting.drop(keep.size).any { it.late }, null, waiting.drop(keep.size).first().let { if (it.item != null) null else it.go }, emptySet(), rest)
    }
    fun count(row: Int) = all.count { it.row == row }
    val p = d.present.sumOf { it.present }; val total = d.present.sumOf { it.total }
    fun say(n: Int, what: String, none: String) = if (n == 0) none else "$n $what"
    val notes = listOf(say(unread, "unread", "all read"), say(count(1), "waiting", "none waiting"), say(count(2), "open today", "none today"), say(count(3), "to come", "none left"),
        say(count(4), "to see to", "nothing listed"), say(count(5), "to see to", "nothing due"), if (total > 0) "$p of $total in" else say(count(6), "waiting", "nothing waiting"), say(count(7), "to come", "nothing left"))
    return LoomDay(now, start, end, shown, motifs, notes)
}

/** A made-up day for the theme's preview. */
fun loomSample(): LoomDay {
    val h = 3_600_000L
    fun k(row: Int, hour: Double, key: String) = LoomKnot("s$row", row, (hour * h).toLong(), "", "", false, null, null, setOf(key))
    val knots = listOf(k(0, 14.6, "a"), k(1, 16.0, "b"), k(2, 15.2, "a"), k(3, 17.6, "a"), k(4, 18.5, "b"), k(5, 16.6, "a"), k(6, 19.0, "c"), k(7, 17.0, "c"))
    val past = listOf(0 to 9.0, 0 to 11.6, 1 to 8.9, 1 to 12.4, 2 to 9.9, 3 to 10.6, 3 to 12.8, 4 to 11.2, 5 to 9.4, 5 to 12.6, 6 to 8.8, 6 to 10.4, 7 to 9.6, 7 to 12.2).map { (r, t) -> LoomMotif(r, (t * h).toLong(), (r + 5) % 8) }
    return LoomDay((13.5 * h).toLong(), 8 * h, 20 * h, knots, past, List(8) { "" })
}

// ───────────────────────── Promises (tasks) ─────────────────────────

/** Who promised whom, in words. */
fun Sync.loomPromise(t: TaskRec): String {
    fun n(u: String) = store.name(u).substringBefore(' ')
    val others = t.assignees.filter { it != me }
    val by = t.createdBy
    return when {
        t.assignees.isEmpty() -> if (t.conv?.startsWith("g_") == true) "Anyone in " + (store.conv(t.conv!!)?.title ?: "the group") else "A promise to yourself"
        me in t.assignees && by == me && others.isEmpty() -> "A promise to yourself"
        me in t.assignees && by != me && by.isNotEmpty() -> "You promised " + n(by)
        else -> (others.take(2).joinToString(" and ") { n(it) } + (if (others.size > 2) " and ${others.size - 2} more" else "")) + " promised " + (if (by == me || by.isEmpty()) "you" else n(by))
    }
}

/** Whole days from today to the due day: 0 today, 1 tomorrow, −1 yesterday; null without a due date. */
fun loomDaysLeft(t: TaskRec, now: Long): Int? = t.due?.let { ((AttData.date(AttData.key(it)) - AttData.date(AttData.key(now))) / 86_400_000.0).roundToInt() }

/** How much thread is left, in words. */
fun loomLeft(t: TaskRec, now: Long): String {
    if (t.status == "done") return "Kept"
    val due = t.due ?: return "No end tied yet"
    val left = loomDaysLeft(t, now)!!
    val minute = ((due - AttData.date(AttData.key(due))) / 60_000L).toInt(); val timed = minute in 1..1438     // midnight and 11:59 pm mean "that day"
    val at = if (timed) ", " + java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(due)) else ""
    return when {
        left < -1 -> "${-left} days late"
        left == -1 -> "One day late"
        left == 0 -> if (due < now && timed) "Late since" + at.removePrefix(",") else "Due today$at"
        left == 1 -> "Tomorrow$at"
        else -> "$left days left"
    }
}

// ───────────────────────── The drawing ─────────────────────────

/** Eight strings that can be plucked. */
class LoomStrings(rows: Int = 8) {
    val n = 72
    private val u = Array(rows) { FloatArray(n + 1) }; private val v = Array(rows) { FloatArray(n + 1) }
    private var owed = 0f
    /** Plucks thread [row] at [at] (0 = now, 1 = end of the day). */
    fun kick(row: Int, at: Float, force: Float) {
        if (row !in u.indices) return
        val j = (at * n).roundToInt()
        for (d in -4..4) { val i = j + d; if (i in 1 until n) v[row][i] += force * exp(-d * d / 5f) * 0.55f }
    }
    fun step(dt: Float) {
        owed = min(owed + dt * 120f, 8f)
        while (owed >= 1f) { owed -= 1f
            for (i in u.indices) { val a = u[i]; val b = v[i]
                for (j in 1 until n) b[j] = (b[j] + (a[j - 1] + a[j + 1] - 2 * a[j]) * 0.34f - a[j] * 0.012f) * 0.982f
                for (j in 1 until n) a[j] += b[j] * 0.6f } }
    }
    fun at(row: Int, p: Float): Float { val x = (p * n).coerceIn(0f, n - 0.001f); val a = x.toInt(); val b = x - a; return u[row][a] * (1 - b) + u[row][a + 1] * b }
}

/** Where things are, in pixels: threads run from [x0] to [x1]; [dp] is one dp. */
class LoomGeo(val day: LoomDay, val x0: Float, val x1: Float, val y0: Float, val rh: Float, val dp: Float, private val most: Float = 1f) {
    /** Where "now" is. On a phone the finished part takes at most [most] of the width, so there is room for what is to come. */
    val nx = x0 + (x1 - x0) * min(most, day.woven.coerceAtLeast(if (most < 1f) 0.12f else 0f))
    fun tx(ms: Long) = if (ms <= day.now) x0 + (nx - x0) * (ms - day.start).toFloat() / (day.now - day.start).coerceAtLeast(1)
        else nx + (x1 - nx) * (ms - day.now).toFloat() / (day.end - day.now).coerceAtLeast(1)
    fun ry(row: Int) = y0 + rh * row + rh / 2
    /** Every knot's place: a set time sits at that time; a waiting one takes the first free place after now. */
    val knotX: Map<String, Float> = HashMap<String, Float>().also { out ->
        for (row in 0..7) {
            val timed = day.knots.filter { it.row == row && it.at != null }
            timed.forEach { out[it.id] = tx(it.at!!).coerceIn(nx + 16 * dp, x1 - 12 * dp) }
            val waiting = day.knots.filter { it.row == row && it.at == null }
            if (waiting.isEmpty()) continue
            val taken = timed.map { out[it.id]!! }.toMutableList()
            val step = min(230 * dp, (x1 - nx - 30 * dp) / waiting.size)
            var x = nx + 26 * dp
            waiting.forEach { k ->
                var tries = 0
                while (tries++ < 20 && taken.any { abs(it - x) < min(step * 0.8f, 110 * dp) } && x + 24 * dp < x1 - 60 * dp) x += 24 * dp
                out[k.id] = min(x, x1 - 12 * dp); taken += x; x += step
            }
        }
    }
}

class LoomPainter {
    val strings = LoomStrings()
    private var cloth: ImageBitmap? = null
    private var clothKey = ""

    /** The woven part: over and under in the warp's colours, a band of each thread's colour, and a motif for each finished thing. */
    private fun weave(g: LoomGeo, c: LoomColors, extra: List<LoomMotif>): ImageBitmap? {
        val s = g.rh / 11f; val w = ((g.nx - g.x0) / s).toInt(); val h = 88
        if (w < 1 || s < 1f) return null
        val key = "${c.night}|$w|${g.rh}|${g.day.past.sumOf { it.at }}|${extra.size}|${g.day.start}"
        if (key == clothKey) return cloth
        val img = ImageBitmap((w * s).roundToInt().coerceAtLeast(1), (h * s).roundToInt().coerceAtLeast(1))
        val canvas = Canvas(img); val paint = Paint().apply { isAntiAlias = false }
        val motifs = (g.day.past + extra).groupBy { it.row }
        val gap = s * 0.12f
        for (y in 0 until h) { val r = y / 11; val a = abs(y % 11 - 5)
            for (x in 0 until w) {
                val over = (x + y) % 2 == 0
                var col = if (over) c.warp else c.warp2
                if (a <= 2 && over) col = c.thread[r]
                if (a == 4 && over && x % 4 < 2) col = c.thread[r]
                motifs[r]?.forEach { e -> val ex = ((g.tx(e.at) - g.x0) / s).roundToInt(); val d = abs(x - ex) + a
                    if (d <= 5) col = if (d % 2 == 1) c.thread[e.color] else c.bg
                    if (d == 6) col = c.thread[r] }
                paint.color = col
                canvas.drawRect(Rect(x * s, y * s, (x + 1) * s - gap, (y + 1) * s - gap), paint)
            } }
        cloth = img; clothKey = key
        return img
    }

    /** The height of thread [row] at [x]: where it hangs, what a pluck adds and its slow sway. */
    fun y(g: LoomGeo, row: Int, x: Float, t: Float, still: Boolean): Float {
        if (x <= g.nx) return g.ry(row)
        val p = (x - g.nx) / (g.x1 - g.nx)
        return g.ry(row) + strings.at(row, p) * g.dp + (if (still) 0f else sin(x / g.dp * 0.012f + t * 1.1f + row * 1.7f) * 2.2f * min(1f, (x - g.nx) / (160 * g.dp)) * g.dp)
    }

    fun DrawScope.paint(g: LoomGeo, c: LoomColors, sel: LoomKnot?, done: List<LoomMotif>, t: Float, still: Boolean) {
        val dp = g.dp; val ties = sel?.let { g.day.ties(it) } ?: emptyList()
        val rows = if (sel == null) (0..7).toSet() else (ties.map { it.row } + sel.row).toSet()
        val open = if (still) 1f else min(1f, t / 1.5f); val e = 1f - (1f - open).pow(3)
        val w = (g.nx - g.x0) * e
        weave(g, c, done)?.let { img ->
            val sw = (img.width * e).toInt().coerceAtLeast(1)
            drawImage(img, IntOffset.Zero, IntSize(sw, img.height), IntOffset(g.x0.roundToInt(), g.y0.roundToInt()), IntSize(w.roundToInt().coerceAtLeast(1), img.height))
        }
        val s = g.x0 + w
        for (i in 0..7) { val on = i in rows
            for (q in -1..1) {
                val path = Path(); var x = s; var first = true
                while (x <= g.x1 + 0.5f) {
                    val yy = y(g, i, x, t, still) + q * (3.4f + sin(x / dp * 0.05f + i) * 1.1f) * dp
                    if (first) { path.moveTo(x, yy); first = false } else path.lineTo(x, yy)
                    x += 9 * dp
                }
                drawPath(path, c.thread[i], if (on) 1f else 0.5f, Stroke((if (on) 2.1f else 1.4f) * dp, cap = StrokeCap.Round))
            } }
        val k0 = sel?.let { g.knotX[it.id] }
        if (sel != null && k0 != null) { val ky = y(g, sel.row, k0, t, still)
            ties.forEach { o -> val x = g.knotX[o.id] ?: return@forEach; val yy = y(g, o.row, x, t, still); val m = (k0 + x) / 2
                drawPath(Path().apply { moveTo(k0, ky); cubicTo(m, ky, m, yy, x, yy) }, c.thread[o.row],
                    style = Stroke(3 * dp, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * dp, 9 * dp), if (still) 0f else -t * 22 * dp))) } }
        for (k in g.day.knots) { val x = g.knotX[k.id] ?: continue; if (x < s) continue
            val on = k.id == sel?.id; val tied = ties.any { it.id == k.id }; val a = if (sel == null || on || tied) 1f else 0.6f
            val r = ((if (on) 11f else 7.5f) + (if (on && !still) sin(t * 3f) * 1.2f else 0f)) * dp
            val at = Offset(x, y(g, k.row, x, t, still)); val col = c.thread[k.row]
            // A diamond has a set time today; a loop is waiting with no set time.
            if (k.at != null) rotate(45f, at) {
                drawRect(col, Offset(at.x - r, at.y - r), Size(2 * r, 2 * r), a); val q = r * 0.42f; drawRect(c.bg, Offset(at.x - q, at.y - q), Size(2 * q, 2 * q))
            } else { drawCircle(c.bg, r * 1.1f, at); drawCircle(col, r, at, a, Stroke(r * 0.55f)) } }
        // The shuttle runs up and down at "now".
        val sy = if (still) g.ry(3) + g.rh / 2 else g.y0 + g.rh * 4 + sin(t * 0.55f) * g.rh * 3.6f; val sx = s + 3 * dp; val hh = 32 * dp
        drawPath(Path().apply { moveTo(sx, sy - hh); quadraticTo(sx + 13 * dp, sy, sx, sy + hh); quadraticTo(sx - 13 * dp, sy, sx, sy - hh); close() }, c.thread[7])
        drawRect(c.thread[((sy - g.y0) / g.rh).toInt().coerceIn(0, 6)], Offset(sx - 2 * dp, sy - 13 * dp), Size(4 * dp, 26 * dp))
    }
}

/** The thread under a chat's name: a loop for each message not read yet. Drawn from the left as [p] goes from 0 to 1. */
fun DrawScope.loomLoops(color: Color, loops: Int, width: Float, dp: Float, p: Float = 1f) {
    val mid = size.height / 2; val path = Path().apply { moveTo(2 * dp, mid) }
    val k = if (loops <= 0) 0 else min(loops + 2, min(12, ((size.width / dp - 40) / 24).toInt()))
    for (i in 0 until k) { val a = (2 + i * 24) * dp
        path.cubicTo(a + 20 * dp, mid - 14 * dp, a + 26 * dp, mid + 12 * dp, a + 12 * dp, mid + 8 * dp)
        path.cubicTo(a - 2 * dp, mid + 4 * dp, a + 4 * dp, mid - 6 * dp, a + 24 * dp, mid) }
    path.lineTo(size.width - 2 * dp, mid)
    if (p >= 1f) drawPath(path, color, style = Stroke(width * dp, cap = StrokeCap.Round))
    else drawContext.canvas.run { save(); clipRect(0f, -20 * dp, size.width * p, size.height + 20 * dp); drawPath(path, color, style = Stroke(width * dp, cap = StrokeCap.Round)); restore() }
}

/** A small wave (the line under the open tab). */
fun DrawScope.loomWave(color: Color, width: Float) {
    val h = size.height; val path = Path().apply { moveTo(0f, h / 2) }; val n = 24
    for (i in 1..n) path.lineTo(size.width * i / n, h / 2 + sin(i / n.toFloat() * 6.2832f * 2) * h * 0.28f)
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round))
}

/** One promise: a thread from the day it was given to the day it is due. Slack means time left; past its day it frays. */
fun DrawScope.loomPromiseThread(color: Color, from: Float, to: Float, left: Int?, done: Boolean, dp: Float, t: Float, still: Boolean, p: Float = 1f) {
    val y = size.height * 0.44f; val b = from + (to - from) * p
    drawCircle(color, 6 * dp, Offset(from, y))
    if (done) {     // kept: stitched down
        drawLine(color, Offset(from, y), Offset(b, y), 5 * dp, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(9 * dp, 9 * dp)))
        if (p >= 1f) rotate(45f, Offset(to, y)) { drawRect(color, Offset(to - 6 * dp, y - 6 * dp), Size(12 * dp, 12 * dp)) }
        return
    }
    val slack = if (left == null) 10f else if (left <= 1) 0f else min(34f, 6f + left * 4f)
    val sway = if (still) 0f else sin(t * 0.9f + from) * min(3f, slack * 0.2f)
    drawPath(Path().apply { moveTo(from, y); quadraticTo((from + b) / 2, y + (slack + sway) * dp, b, y) }, color,
        style = Stroke((if (left != null && left <= 1) 6f else 4f) * dp, cap = StrokeCap.Round, pathEffect = if (left == null) PathEffect.dashPathEffect(floatArrayOf(2 * dp, 9 * dp)) else null))
    if (left != null && left < 0 && p >= 1f) rotate(if (still) 0f else sin(t * 1.3f + from) * 2.5f, Offset(to, y)) {
        listOf(floatArrayOf(30f, -2f, 50f, -23f, 104f, -31f), floatArrayOf(34f, -1f, 60f, -9f, 108f, -13f), floatArrayOf(30f, 1f, 60f, 5f, 102f, 6f),
            floatArrayOf(30f, 3f, 50f, 17f, 106f, 23f), floatArrayOf(24f, 5f, 44f, 25f, 88f, 33f)).forEach { f ->
            drawPath(Path().apply { moveTo(to, y); cubicTo(to + f[0] * dp * 0.7f, y + f[1] * dp * 0.7f, to + f[2] * dp * 0.7f, y + f[3] * dp * 0.7f, to + f[4] * dp * 0.7f, y + f[5] * dp * 0.7f) }, color, style = Stroke(2 * dp, cap = StrokeCap.Round)) }
    }
}
