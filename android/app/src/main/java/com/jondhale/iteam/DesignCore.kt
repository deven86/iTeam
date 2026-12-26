package com.jondhale.iteam

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// The other three looks of 26 Dec 2026, shared by the PC and Android: Living Glass, Shape and Calm. All free.
// Here are their colours, what needs a person today (the same on every look) and the pictures they draw.

/** One look in its day or night colours. */
class DesignColors(val night: Boolean, val bg: Color, val ink: Color, val soft: Color, val line: Color, val card: Color, val pane: Color, val hi: Color,
                   val acc: Color, val accText: Color, val btn: Color, val btnInk: Color, val mine: Color, val mineInk: Color, val theirs: Color, val theirsInk: Color)

object Designs {
    private fun c(v: Long) = Color(v)
    /** id → name, in the order they are shown. Loom is first and paid; these are free. */
    val free = listOf("living" to "Living Glass", "shape" to "Shape", "calm" to "Calm")
    fun about(id: String) = when (id) {
        "living" -> "Frosted glass over hills that move with you. The sun sets when you go to night."
        "shape" -> "Big colour and soft shapes that change under your hand. The first thing to do is the largest."
        else -> "Quiet and quick. One list, one thing open beside it, and a search that finds everything."
    }
    /** "shapenight" → "shape". */
    fun base(theme: String) = theme.removeSuffix("night")
    fun of(theme: String): DesignColors? = when (theme) {
        "living" -> DesignColors(false, c(0xFFE2F2FB), c(0xFF0C2338), c(0xFF3F566B), c(0x240C2338), c(0xB8FFFFFF), c(0xBDFFFFFF), c(0xB8FFFFFF),
            c(0xFF0A5F96), c(0xFF0A5F96), c(0xFF0A5F96), Color.White, c(0xFF0A5F96), Color.White, c(0xD9FFFFFF), c(0xFF0C2338))
        "livingnight" -> DesignColors(true, c(0xFF33467F), c(0xFFF2F6FF), c(0xFFBECAE4), c(0x33AAC3FF), c(0x9E0A112A), c(0xA8141E40), c(0x9E0A112A),
            c(0xFF2F74B8), c(0xFF9CC8FF), c(0xFF9CC8FF), c(0xFF0B1430), c(0xFF9CC8FF), c(0xFF0B1430), c(0x9E0A112A), c(0xFFF2F6FF))
        "shape" -> DesignColors(false, c(0xFFEFEBFC), c(0xFF1D1533), c(0xFF544B70), c(0xFFDCD5F2), Color.White, c(0xFFEFEBFC), c(0xFFE3DCFA),
            c(0xFF5531E0), c(0xFF5531E0), c(0xFF5531E0), Color.White, c(0xFF5531E0), Color.White, c(0xFFA6E8C9), c(0xFF06301E))
        "shapenight" -> DesignColors(true, c(0xFF150F2B), c(0xFFF4F0FF), c(0xFFB9AEDD), c(0xFF3A2E66), c(0xFF241B45), c(0xFF150F2B), c(0xFF31265C),
            c(0xFF6E4DF5), c(0xFFB9A6FF), c(0xFF6E4DF5), Color.White, c(0xFF6E4DF5), Color.White, c(0xFF7FD0AB), c(0xFF06301E))
        "calm" -> DesignColors(false, c(0xFFF4F4F6), c(0xFF17181C), c(0xFF5E6069), c(0xFFE4E5E9), Color.White, Color.White, c(0xFFECECF0),
            c(0xFFC81E57), c(0xFFC01E54), c(0xFF17181C), Color.White, c(0xFF17181C), Color.White, c(0xFFECECF0), c(0xFF17181C))
        "calmnight" -> DesignColors(true, c(0xFF141518), c(0xFFF3F3F5), c(0xFFA6A8B2), c(0xFF31333A), c(0xFF1C1D21), c(0xFF1C1D21), c(0xFF282A30),
            c(0xFFD6336C), c(0xFFFF6A98), c(0xFFF3F3F5), c(0xFF1C1D21), c(0xFFF3F3F5), c(0xFF1C1D21), c(0xFF282A30), c(0xFFF3F3F5))
        else -> null
    }
}

/** Shape's four strong colours with the ink that is readable on each. */
class ShapeInk(val fill: Color, val ink: Color)
object ShapeColors {
    fun yellow(n: Boolean) = ShapeInk(Color(if (n) 0xFFE9B21C else 0xFFFFC629), Color(0xFF2B1D00))
    fun red(n: Boolean) = ShapeInk(Color(if (n) 0xFFF0694B else 0xFFFF7A5C), Color(0xFF2E0A00))
    fun mint(n: Boolean) = ShapeInk(Color(if (n) 0xFF7FD0AB else 0xFFA6E8C9), Color(0xFF06301E))
    fun violet(n: Boolean) = ShapeInk(Color(if (n) 0xFF5E3CE6 else 0xFF5531E0), Color.White)
    fun pick(id: String, n: Boolean) = listOf(yellow(n), red(n), mint(n), violet(n))[LoomColors.pick(id) % 4]
}

// ───────────────────────── What needs a person today ─────────────────────────

/** One thing that needs me: a decision, or something late. */
class NeedRow(val id: String, val title: String, val why: String, val time: String, val amount: Double?, val item: InboxItem?, val go: Go?, val late: Boolean) {
    val quick: Boolean get() = item != null && item.quick && item.approve != null
    /** What the button does. */
    val act: String get() = if (quick) item!!.approveTitle else if (item != null) "Open to decide" else "Open"
}

/** Decisions first (oldest first, as in Approvals), then tasks of today, then what is late. */
fun TodayData.needs(): List<NeedRow> {
    val out = ArrayList<NeedRow>()
    decide.forEach { i -> out += NeedRow("d" + i.id, i.title, listOf(i.detail, i.company).filter { it.isNotEmpty() }.joinToString(" · "),
        when (i.waitingDays) { 0 -> "Today"; 1 -> "Since yesterday"; else -> "${i.waitingDays} days" }, i.amount, i, i.open, i.waitingDays >= 7) }
    schedule.filter { it.go is Go.Task || it.go === Go.Finance }.forEach { out += NeedRow("s" + it.title, it.title, it.detail, it.timeText().takeIf { t -> t.isNotEmpty() && t != "12:00 AM" } ?: "Today", null, null, it.go, false) }
    attention.filter { it.icon != "⏳" }.forEach { out += NeedRow("a" + it.title, it.title, it.detail, "Late", null, null, it.go, it.red) }
    return out.distinctBy { it.id }
}

/** "Four things need you". */
fun needsHeading(n: Int): String {
    val w = listOf("Nothing needs you", "One thing needs you", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten")
    return if (n <= 1) w[n.coerceAtLeast(0)] else (w.getOrNull(n) ?: "$n") + " things need you"
}

fun greeting(name: String): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val first = name.trim().substringBefore(' ')
    return (if (h < 5) "Good night" else if (h < 12) "Good morning" else if (h < 17) "Good afternoon" else "Good evening") + (if (first.isEmpty()) "" else ", $first")
}

// ───────────────────────── Living Glass: the hills ─────────────────────────

private val hillDay = listOf(0xFFA9CFE6, 0xFF6FA9B9, 0xFF3F7F7A, 0xFF1F5A54).map { Color(it) }
private val hillNight = listOf(0xFF2A3A70, 0xFF1D2B58, 0xFF131F44, 0xFF0A1330).map { Color(it) }
private val stars = listOf(110 to 70, 260 to 150, 420 to 50, 560 to 120, 700 to 40, 860 to 100, 1240 to 60, 1180 to 210, 50 to 260, 330 to 90, 620 to 190, 980 to 50)

private fun hill(i: Int) = Path().apply {
    when (i) {
        0 -> { moveTo(-60f, 470f); listOf(130 to 330, 260 to 420, 450 to 250, 640 to 430, 800 to 320, 980 to 440, 1140 to 300, 1420 to 460).forEach { (x, y) -> lineTo(x.toFloat(), y.toFloat()) } }
        1 -> { moveTo(-60f, 560f); cubicTo(120f, 470f, 260f, 500f, 420f, 540f); cubicTo(580f, 580f, 720f, 440f, 900f, 520f); cubicTo(1080f, 600f, 1200f, 480f, 1420f, 560f) }
        2 -> { moveTo(-60f, 650f); cubicTo(160f, 580f, 360f, 640f, 560f, 620f); cubicTo(760f, 600f, 920f, 580f, 1100f, 640f); cubicTo(1280f, 700f, 1300f, 620f, 1420f, 650f) }
        else -> { moveTo(-60f, 760f); cubicTo(200f, 700f, 420f, 750f, 700f, 735f); cubicTo(980f, 720f, 1140f, 710f, 1420f, 770f) }
    }
    lineTo(1420f, 1100f); lineTo(-60f, 1100f); close()
}
private val hills by lazy { List(4) { hill(it) } }

/** Sky, sun or moon, birds or stars and four hills. [night] runs from 0 (day) to 1; [mx], [my] (−1…1) lean the hills; [t] is in seconds. */
fun DrawScope.livingScene(night: Float, t: Float, mx: Float = 0f, my: Float = 0f) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(lerp(Color(0xFF6DB6EA), Color(0xFF081029), night), lerp(Color(0xFFE2F2FB), Color(0xFF33467F), night)), 0f, h))
    val s = max(w / 1340f, h / 840f)
    val left = (w - 1340 * s) / 2; val top = h - 840 * s
    translate(left, top) { scale(s, s, Offset.Zero) {
        if (night > 0.02f) stars.forEachIndexed { i, (x, y) -> drawCircle(Color.White, 1.3f + i % 3 * 0.4f, Offset(x.toFloat(), y - top / s * 0.6f), alpha = night * (0.62f + 0.38f * sin(t * 1.05f + i * 1.9f))) }
        // The sun goes down behind the hills and the moon comes up (one light, two halves of the way).
        val low = 1f - abs(night * 2 - 1f)
        val orb = Offset(if (night < 0.5f) 1130f else 1000f, 118f + low * 420f); val col = if (night < 0.5f) Color(0xFFFFE9A8) else Color(0xFFF4F1DC)
        drawCircle(col, 118f, orb, alpha = 0.18f); drawCircle(col, 58f, orb)
        if (night < 0.5f) { val b = (t / 26f) % 1f; val x = 560f + b * 840f; val y = 20f - b * 80f; val flap = sin(t * 7f) * 3f
            val bird = Path().apply { fun one(x0: Float, y0: Float, k: Float) { moveTo(x0, y0 - flap * k); quadraticBezierTo(x0 + 9 * k, y0 - 10 * k, x0 + 18 * k, y0); quadraticBezierTo(x0 + 27 * k, y0 - 10 * k, x0 + 36 * k, y0 - flap * k) }
                one(x, y + 100f, 1f); one(x + 44f, y + 118f, 0.78f) }
            drawPath(bird, Color(0xFF24536F), alpha = (b * 12f).coerceIn(0f, 1f) * (1 - night * 2), style = Stroke(2.4f, cap = StrokeCap.Round)) }
        hills.forEachIndexed { i, p -> translate(-mx * (i + 1) * 5f, -my * (i + 1) * 1.6f) { drawPath(p, lerp(hillDay[i], hillNight[i], night)) } }
    } }
}

/** The hills on a tall phone: smaller, on the lower half, with the sun in the open sky above them. */
fun DrawScope.livingPhone(night: Float, t: Float, lean: Float) {
    val w = size.width; val h = size.height
    if (w > h) { livingScene(night, t, lean); return }
    drawRect(Brush.verticalGradient(listOf(lerp(Color(0xFF6DB6EA), Color(0xFF081029), night), lerp(Color(0xFFE2F2FB), Color(0xFF33467F), night)), 0f, h))
    val s = w / 760f; val up = (h - 800 * s) / s
    translate(w / 2 - 670 * s, h - 800 * s) { scale(s, s, Offset.Zero) {
        if (night > 0.02f) stars.forEachIndexed { i, (x, y) -> drawCircle(Color.White, 1.6f + i % 3 * 0.5f, Offset(300f + x * 0.6f, y - up * (0.25f + i % 4 * 0.2f)), alpha = night * (0.62f + 0.38f * sin(t * 1.05f + i * 1.9f))) }
        val low = 1f - abs(night * 2 - 1f); val orb = Offset(if (night < 0.5f) 890f else 830f, 118f - up * 0.72f + low * 520f); val col = if (night < 0.5f) Color(0xFFFFE9A8) else Color(0xFFF4F1DC)
        drawCircle(col, 118f, orb, alpha = 0.18f); drawCircle(col, 58f, orb)
        if (night < 0.5f) { val b = (t / 26f) % 1f; val x = 300f + b * 800f; val y = 60f - up * 0.4f - b * 80f; val flap = sin(t * 7f) * 3f
            val bird = Path().apply { fun one(x0: Float, y0: Float, k: Float) { moveTo(x0, y0 - flap * k); quadraticBezierTo(x0 + 9 * k, y0 - 10 * k, x0 + 18 * k, y0); quadraticBezierTo(x0 + 27 * k, y0 - 10 * k, x0 + 36 * k, y0 - flap * k) }
                one(x, y + 100f, 1f); one(x + 44f, y + 118f, 0.78f) }
            drawPath(bird, Color(0xFF24536F), alpha = (b * 12f).coerceIn(0f, 1f) * (1 - night * 2), style = Stroke(2.4f, cap = StrokeCap.Round)) }
        hills.forEachIndexed { i, p -> translate(-lean * (i + 1) * 7f, 0f) { drawPath(p, lerp(hillDay[i], hillNight[i], night)) } }
    } }
}

/** The same hills out of focus, small and once: glass panes stretch it, which costs almost nothing on a slow machine. */
fun livingBlur(w: Int, h: Int, night: Float): androidx.compose.ui.graphics.ImageBitmap {
    val k = 14f; val sw = (w / k).toInt().coerceAtLeast(8); val sh = (h / k).toInt().coerceAtLeast(8)
    var img = androidx.compose.ui.graphics.ImageBitmap(sw, sh); val d = androidx.compose.ui.unit.Density(1f); val dir = androidx.compose.ui.unit.LayoutDirection.Ltr
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(d, dir, androidx.compose.ui.graphics.Canvas(img), Size(sw.toFloat(), sh.toFloat())) { livingScene(night, 9f) }
    repeat(2) { n -> val from = img; val to = androidx.compose.ui.graphics.ImageBitmap(sw, sh); val step = if (n == 0) 1.4f else 0.8f
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(d, dir, androidx.compose.ui.graphics.Canvas(to), Size(sw.toFloat(), sh.toFloat())) {
            drawImage(from); var i = 1       // an even mix of the picture moved a little each way
            for (dx in -1..1) for (dy in -1..1) { i++; drawImage(from, Offset(dx * step, dy * step), alpha = 1f / i) } }
        img = to }
    return img
}

// ───────────────────────── Shape: cookies and wavy rings ─────────────────────────

/** A soft shape with [n] waves: a circle of radius [r] that goes in and out by [a]. */
fun cookie(n: Int, r: Float, a: Float, cx: Float = 0f, cy: Float = 0f, turn: Float = 0f): Path = Path().apply {
    for (i in 0..180) { val t = i / 180f * 2 * PI.toFloat(); val q = r + a * cos(n * t); val x = cx + q * cos(t + turn); val y = cy + q * sin(t + turn); if (i == 0) moveTo(x, y) else lineTo(x, y) }
    close()
}
/** Each person or task keeps its own shape. */
fun cookieOf(id: String): Pair<Int, Float> = listOf(12 to 0.05f, 4 to 0.11f, 7 to 0.075f, 5 to 0.1f, 9 to 0.06f, 3 to 0.11f, 6 to 0.09f)[LoomColors.pick(id)]
fun DrawScope.drawCookie(n: Int, wave: Float, color: Color, turn: Float = 0f, alpha: Float = 1f) {
    val r = size.minDimension / 2 / (1 + wave); drawPath(cookie(n, r, r * wave, size.width / 2, size.height / 2, turn), color, alpha)
}
/** A ring that ripples, filled up to [part] of the way round. */
fun DrawScope.wavyRing(part: Float, color: Color, width: Float, t: Float = 0f) {
    val r = size.minDimension / 2 - width; fun ring(f: Float) = Path().apply { val n = (240 * f).toInt()
        for (i in 0..n) { val a = i / 240f * 2 * PI.toFloat() - PI.toFloat() / 2; val q = r + r * 0.045f * cos(20 * a + t); val x = size.width / 2 + q * cos(a); val y = size.height / 2 + q * sin(a); if (i == 0) moveTo(x, y) else lineTo(x, y) } }
    drawPath(ring(1f), color, 0.2f, Stroke(width, cap = StrokeCap.Round))
    if (part > 0) drawPath(ring(part.coerceAtMost(1f)), color, 1f, Stroke(width, cap = StrokeCap.Round))
}
/** Living Glass's half circle of people. */
fun DrawScope.glassArc(part: Float, track: Color, color: Color, width: Float) {
    val r = minOf(size.width / 2, size.height) - width; val tl = Offset(size.width / 2 - r, size.height - width / 2 - r); val s = Size(r * 2, r * 2)
    drawArc(track, 180f, 180f, false, tl, s, style = Stroke(width, cap = StrokeCap.Round))
    if (part > 0) drawArc(color, 180f, 180f * part.coerceAtMost(1f), false, tl, s, style = Stroke(width, cap = StrokeCap.Round))
}

/** A small moving picture of a look, for the theme gallery. */
fun DrawScope.designPicture(id: String, d: DesignColors, t: Float) {
    val w = size.width; val h = size.height; val u = h / 130f
    fun box(x: Float, y: Float, bw: Float, bh: Float, c: Color, r: Float) = drawRoundRect(c, Offset(x, y), Size(bw, bh), androidx.compose.ui.geometry.CornerRadius(r * u))
    when (id) {
        "living" -> { livingScene(if (d.night) 1f else 0f, t, sin(t * 0.5f), 0f)
            box(w * .06f, 22 * u, w * .5f, 76 * u, d.pane, 12f); for (i in 0..2) box(w * .09f, (30 + i * 21) * u, w * .44f, 16 * u, d.hi, 6f)
            box(w * .60f, 22 * u, w * .34f, 76 * u, d.pane, 12f)
            drawArc(d.btn, 180f, 160f, false, Offset(w * .77f - 24 * u, 46 * u), Size(48 * u, 48 * u), style = Stroke(6 * u, cap = StrokeCap.Round)); box(w * .3f, 108 * u, w * .4f, 14 * u, d.pane, 7f) }
        "shape" -> { val n = d.night; val g = 6 * u; val a = w * .52f; val m = 10 * u
            box(m, m, a, 66 * u, ShapeColors.violet(n).fill, 16f); drawPath(cookie(12, 24 * u, 2 * u, m + a - 30 * u, m + 30 * u, t * 0.3f), ShapeColors.yellow(n).fill)
            box(m + 10 * u, m + 14 * u, a * .4f, 8 * u, Color.White, 4f); box(m + 10 * u, m + 27 * u, a * .3f, 8 * u, Color.White, 4f)
            box(m + a + g, m, w - a - 2 * m - g, 66 * u, ShapeColors.yellow(n).fill, 16f); drawPath(cookie(9, 18 * u, 1.6f * u, m + a + g + (w - a - 2 * m - g) / 2, m + 33 * u, -t * 0.3f), ShapeColors.yellow(n).ink, style = Stroke(4 * u))
            val b = (w - 2 * m - 2 * g) / 3; listOf(ShapeColors.red(n).fill, d.card, ShapeColors.mint(n).fill).forEachIndexed { i, c -> box(m + i * (b + g), m + 66 * u + g, b, 38 * u, c, 13f + 5f * sin(t * 1.4f + i)) } }
        else -> { box(w * .24f, 8 * u, w * .72f, h - 16 * u, d.card, 10f); val on = ((t / 1.6f).toInt() % 3)
            for (i in 0..3) box(w * .05f, (22 + i * 17) * u, w * .12f, 6 * u, if (i == on) d.ink else d.line, 3f)
            for (i in 0..2) { if (i == on) box(w * .27f, (20 + i * 31) * u, w * .42f, 27 * u, d.hi, 7f); box(w * .3f, (29 + i * 31) * u, 9 * u, 9 * u, if (i < on) d.accText else d.line, 3f); box(w * .3f + 16 * u, (30 + i * 31) * u, w * .26f, 6 * u, d.ink, 3f) }
            drawLine(d.line, Offset(w * .71f, 8 * u), Offset(w * .71f, h - 8 * u), u); box(w * .74f, 24 * u, w * .17f, 8 * u, d.ink, 4f); box(w * .74f, 98 * u, w * .17f, 14 * u, d.btn, 5f) }
    }
}
