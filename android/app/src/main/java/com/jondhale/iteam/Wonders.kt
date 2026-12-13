package com.jondhale.iteam

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// "Wonders of the World": ten scenes from dawn to night, behind the chat list (and in chats).
// The scenes are layer lists in WonderSpecs.kt, written by tools/wonders.py, which also holds the
// reference painter this one follows line by line. The same painter is on iPhone (Wonders.swift).

/** One layer of a scene, read once: its numbers, colours and (for shapes) its outline in stage units. */
class WonderLayer(line: String) {
    val a: List<String> = line.split(" ")
    val op: String = a[0]
    val d: DoubleArray = DoubleArray(a.size) { a[it].toDoubleOrNull() ?: 0.0 }
    val col: List<Color> = a.map { if (it.length == 6) hex(it) else Color.Transparent }
    val cols: List<Color> = (if (op == "motes") a.getOrNull(2) else if (op == "flock" || op == "fall" || op == "fire" || op == "flags" || op == "koi") a.getOrNull(3) else null)?.split(",")?.map { hex(it) } ?: emptyList()
    val path: Path? = if (op == "mon" || op == "shape" || op == "line" || op == "drift") parsePath(a.last()) else null
    val stroke: Stroke? = if (op == "line") Stroke(width = d[3].toFloat(), cap = StrokeCap.Round, join = StrokeJoin.Round) else null

    companion object {
        fun hex(s: String) = Color(0xFF000000 or (s.toLongOrNull(16) ?: 0L))

        /** "M1,2L3,4Q…C…Z": absolute numbers, commas between them. */
        fun parsePath(s: String): Path {
            val p = Path()
            var cmd = ' '
            val buf = StringBuilder()
            var lx = 0f
            var ly = 0f
            fun flush() {
                if (cmd == ' ') return
                val v = if (buf.isEmpty()) emptyList() else buf.split(",").map { it.toFloatOrNull() ?: 0f }
                when (cmd) {
                    'M' -> if (v.size >= 2) { p.moveTo(v[0], v[1]); lx = v[0]; ly = v[1] }
                    'L' -> if (v.size >= 2) { p.lineTo(v[0], v[1]); lx = v[0]; ly = v[1] }
                    'Q' -> if (v.size >= 4) {
                        p.cubicTo(lx + 2f / 3f * (v[0] - lx), ly + 2f / 3f * (v[1] - ly), v[2] + 2f / 3f * (v[0] - v[2]), v[3] + 2f / 3f * (v[1] - v[3]), v[2], v[3])
                        lx = v[2]; ly = v[3]
                    }
                    'C' -> if (v.size >= 6) { p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]); lx = v[4]; ly = v[5] }
                    'Z' -> p.close()
                }
            }
            for (ch in s) {
                if (ch == 'M' || ch == 'L' || ch == 'Q' || ch == 'C' || ch == 'Z') { flush(); cmd = ch; buf.setLength(0) } else buf.append(ch)
            }
            flush()
            return p
        }
    }
}

/** One theme: a set of scenes that follows the clock. "Wonders of the World" is the first; the rest are in WonderPacks.kt. */
class WonderPack(val slug: String, val name: String, val blurb: String, val scenes: List<WonderScene>) {
    /** Every scene, read once when first needed. */
    val layers: List<List<WonderLayer>> by lazy { scenes.map { sc -> sc.parts.joinToString("\n").split("\n").filter { it.isNotEmpty() }.map { WonderLayer(it) } } }
    val count get() = scenes.size
}

object Wonders {
    const val SLUG = "wonders"
    val packs: List<WonderPack> by lazy {
        listOf(WonderPack(SLUG, "Wonders of the World", "Ten wonders, from dawn at the Great Wall to night at the Taj Mahal. The scene follows your clock.", WonderSpecs.scenes)) +
            WonderPackSpecs.packs.map { WonderPack(it.slug, it.name, it.blurb, it.scenes) }
    }
    fun pack(slug: String): WonderPack = packs.firstOrNull { it.slug == slug } ?: packs[0]
    fun isPack(slug: String): Boolean = packs.any { it.slug == slug }
    /** The first theme's scenes, read once. */
    val all: List<List<WonderLayer>> get() = packs[0].layers
    val count get() = WonderSpecs.scenes.size

    /** The hour of the day on this phone's clock, 0 ..< 24. */
    fun hour(): Double {
        val now = System.currentTimeMillis()
        val local = now + java.util.TimeZone.getDefault().getOffset(now)
        return ((local % 86_400_000L + 86_400_000L) % 86_400_000L) / 3_600_000.0
    }

    /** Which scene this hour shows, how far through its part of the day (0…1), and the seconds left in it. */
    fun state(hour: Double, pack: String = SLUG): Triple<Int, Double, Double> {
        val sc = pack(pack).scenes; val n = sc.size
        var i = n - 1
        for (k in 0 until n) if (hour >= sc[k].start) i = k
        val s0 = sc[i].start; val s1 = if (i + 1 < n) sc[i + 1].start else sc[0].start + 24
        val hh = if (hour < s0) hour + 24 else hour
        return Triple(i, ((hh - s0) / (s1 - s0)).coerceIn(0.0, 1.0), (s1 - hh) * 3600)
    }

    /** How light the scene on show is behind the title (0 dark … 1 light), to keep the title readable. */
    fun tone(pack: String = SLUG): Double = pack(pack).scenes[state(hour(), pack).first].tone

    /** "5 am – 6:30 am" for a scene. */
    fun hours(i: Int, pack: String = SLUG): String {
        val sc = pack(pack).scenes
        fun label(h: Double): String {
            val m = Math.round(h * 60).toInt() % (24 * 60); val hh = m / 60; val mm = m % 60
            val h12 = if (hh % 12 == 0) 12 else hh % 12
            val ap = if (hh < 12) "am" else "pm"
            return if (mm == 0) "$h12 $ap" else "$h12:${mm.toString().padStart(2, '0')} $ap"
        }
        return label(sc[i].start) + " – " + label(sc[(i + 1) % sc.size].start)
    }
}

private fun wRnd(i: Int, s: Int): Double { val v = sin(i * 12.9898 + s * 78.233) * 43758.5453; return v - floor(v) }
private fun wFrac(v: Double) = v - floor(v)
private fun wMod(v: Double, m: Double): Double { val r = v % m; return if (r < 0) r + m else r }

/** The scene for the clock right now; in its last seconds the next scene fades in over it. */
fun DrawScope.paintWondersNow(w: Double, h: Double, t: Double, pack: String = Wonders.SLUG) {
    val all = Wonders.pack(pack).layers
    val st = Wonders.state(Wonders.hour(), pack)
    val horizon = if (h / density < 300) 0.64 else 0.30
    paintWonder(all[st.first], w, h, t, st.second, horizon)
    if (st.third < 24) fadeIn(w, h, (1 - st.third / 24).coerceIn(0.0, 1.0)) { paintWonder(all[(st.first + 1) % all.size], w, h, t, 0.0, horizon) }
}

/** The whole day in a minute: each scene gets `each` seconds, with a one-second dissolve into the next. Returns the scene on show. */
fun DrawScope.paintWonderTour(w: Double, h: Double, t: Double, each: Double = 6.0, horizon: Double = 0.46, pack: String = Wonders.SLUG): Int {
    val all = Wonders.pack(pack).layers
    val n = all.size
    val pos = t / each
    val i = pos.toInt() % n
    val f = pos - floor(pos)
    paintWonder(all[i], w, h, t, f, horizon)
    val fade = 1.0 / each
    if (f > 1 - fade) fadeIn(w, h, (f - (1 - fade)) / fade) { paintWonder(all[(i + 1) % n], w, h, t, 0.0, horizon) }
    return i
}

private fun DrawScope.fadeIn(w: Double, h: Double, alpha: Double, body: DrawScope.() -> Unit) {
    drawIntoCanvas { cv ->
        cv.saveLayer(Rect(0f, 0f, w.toFloat(), h.toFloat()), Paint().apply { this.alpha = alpha.toFloat().coerceIn(0f, 1f) })
        body()
        cv.restore()
    }
}

/**
 * Paints one scene. `p` is 0…1 through its part of the day (the sun or moon moves with it);
 * `horizon` is where the ground line sits, as a fraction of the height.
 */
fun DrawScope.paintWonder(layers: List<WonderLayer>, W: Double, H: Double, t: Double, p: Double, horizon: Double) {
    val u = min(W / 100, H * horizon / 54); val hy = H * horizon; val ox = (W - 100 * u) / 2
    val drift = sin(t * 0.07); val shift = 0.6 * drift * u
    val dp = density.toDouble()
    val scratch = Path()
    fun f(v: Double) = v.toFloat()
    fun X(x: Double) = ox + x * u
    fun Y(y: Double) = hy + y * u
    fun Color.a(al: Double) = copy(alpha = al.toFloat().coerceIn(0f, 1f))
    fun oval(c: Color, x: Double, y: Double, rx: Double, ry: Double) = drawOval(c, Offset(f(x - rx), f(y - ry)), Size(f(rx * 2), f(ry * 2)))
    fun rect(c: Color, x: Double, y: Double, ww: Double, hh: Double) = drawRect(c, Offset(f(x), f(y)), Size(f(ww), f(hh)))
    fun glow(x: Double, y: Double, r: Double, c: Color, al: Double) {
        if (r > 0.5) drawCircle(Brush.radialGradient(listOf(c.a(al), c.a(0.0)), Offset(f(x), f(y)), f(r)), f(r), Offset(f(x), f(y)))
    }
    fun seg(c: Color, x1: Double, y1: Double, x2: Double, y2: Double, lw: Double) = drawLine(c, Offset(f(x1), f(y1)), Offset(f(x2), f(y2)), f(lw), StrokeCap.Round)
    fun tri(c: Color, x1: Double, y1: Double, x2: Double, y2: Double, x3: Double, y3: Double) {
        scratch.reset(); scratch.moveTo(f(x1), f(y1)); scratch.lineTo(f(x2), f(y2)); scratch.lineTo(f(x3), f(y3)); scratch.close(); drawPath(scratch, c)
    }
    fun curve(c: Color, lw: Double, x0: Double, y0: Double, ax: Double, ay: Double, bx: Double, by: Double, x1: Double, y1: Double) {
        scratch.reset(); scratch.moveTo(f(x0), f(y0)); scratch.cubicTo(f(ax), f(ay), f(bx), f(by), f(x1), f(y1))
        drawPath(scratch, c, style = Stroke(f(lw), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    // A small bird: two curved wings from the body; `a` (−1…1) is where the wing beat is.
    fun bird(x: Double, y: Double, s: Double, a: Double, c: Color) {
        scratch.reset()
        scratch.moveTo(f(x - s), f(y - s * 0.55 * a))
        scratch.cubicTo(f(x - s * 0.6), f(y - s * 0.35 - s * 0.3 * a), f(x - s * 0.25), f(y - s * 0.1), f(x), f(y))
        scratch.cubicTo(f(x + s * 0.25), f(y - s * 0.1), f(x + s * 0.6), f(y - s * 0.35 - s * 0.3 * a), f(x + s), f(y - s * 0.55 * a))
        drawPath(scratch, c, style = Stroke(f(max(0.6 * dp, s * 0.2)), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    // A crane or a swan in flight: long neck, slow wings.
    fun longBird(x: Double, y: Double, s: Double, a: Double, dr: Double, c: Color) {
        tri(c.a(0.55), x - s * 0.2, y, x + s * 0.2, y, x - dr * s * 0.25, y - s * a * 0.8 - s * 0.12)
        oval(c, x, y, s * 0.55, s * 0.15)
        seg(c, x + dr * s * 0.45, y, x + dr * s * 1.2, y - s * 0.1, max(0.6 * dp, s * 0.13))
        oval(c, x + dr * s * 1.24, y - s * 0.11, s * 0.1, s * 0.08)
        seg(c, x - dr * s * 0.5, y, x - dr * s * 1.0, y + s * 0.06, max(0.5 * dp, s * 0.07))
        tri(c, x - s * 0.28, y, x + s * 0.24, y, x - dr * s * 0.1, y - s * 1.05 * a)
    }
    fun shape(L: WonderLayer) {
        val pth = L.path ?: return
        val al = f(L.d[2]).coerceIn(0f, 1f)
        if (L.stroke != null) drawPath(pth, L.col[1], al, L.stroke) else drawPath(pth, L.col[1], al)
    }
    for (L in layers) {
        val d = L.d
        when (L.op) {
            "sky" -> drawRect(Brush.verticalGradient(0f to L.col[1], f(d[4]) to L.col[2], 1f to L.col[3], startY = 0f, endY = f(hy)), Offset.Zero, Size(f(W), f(hy + 1)))
            "orb" -> {
                val x = X(d[1] + (d[3] - d[1]) * p); val y = Y(d[2] + (d[4] - d[2]) * p); val r = d[5] * u
                glow(x, y, d[8] * u, L.col[7], d[9] * (0.92 + 0.08 * sin(t * 0.5)))
                glow(x, y, r * 2.2, L.col[6], 0.55)
                oval(L.col[6], x, y, r, r)
                if (L.a[10] == "moon") {
                    val spot = Color(0xFF8E9AC8).a(0.16)
                    oval(spot, x - 0.3 * r, y - 0.25 * r, 0.22 * r, 0.22 * r); oval(spot, x + 0.28 * r, y + 0.1 * r, 0.16 * r, 0.16 * r)
                    oval(spot, x - 0.05 * r, y + 0.42 * r, 0.13 * r, 0.13 * r); oval(spot, x + 0.35 * r, y - 0.4 * r, 0.1 * r, 0.1 * r)
                }
            }
            "stars" -> {
                val n = d[1].toInt(); val a0 = d[2]
                for (i in 0 until n) {
                    val x = wRnd(i, 1) * W; val y = wRnd(i, 2) * hy * 0.96
                    val tw = 0.5 + 0.5 * sin(t * (0.6 + 1.9 * wRnd(i, 3)) + 6.2832 * wRnd(i, 4))
                    val al = a0 * (0.3 + 0.7 * tw) * (1 - 0.55 * y / hy)
                    val r = (0.1 + 0.17 * wRnd(i, 5)) * u
                    oval(Color.White.a(al), x, y, r, r)
                    if (i % 9 == 0) {
                        val c = Color.White.a(al * 0.8); val lw = max(0.5 * dp, 0.09 * u)
                        seg(c, x - r * 3.4, y, x + r * 3.4, y, lw); seg(c, x, y - r * 3.4, x, y + r * 3.4, lw)
                    }
                }
            }
            "shoot" -> {
                val per = max(1.0, d[1]); val tau = t % per; val c = (t / per).toInt()
                if (tau < 1.2) {
                    val q = tau / 1.2
                    val sx = (0.15 + 0.6 * wRnd(c, 11)) * W; val sy = (0.06 + 0.3 * wRnd(c, 12)) * hy
                    val hx = sx + q * 34 * u; val hyy = sy + q * 13 * u; val fade = sin(q * 3.1416)
                    for (k in 0 until 6) {
                        val f0 = k / 6.0; val f1 = (k + 1) / 6.0
                        seg(Color.White.a(fade * (1 - f0) * 0.9), hx - f0 * 12 * u, hyy - f0 * 4.6 * u, hx - f1 * 12 * u, hyy - f1 * 4.6 * u, max(0.6 * dp, 0.28 * u * (1 - f0)))
                    }
                    glow(hx, hyy, 1.6 * u, Color.White, fade)
                }
            }
            "ridge" -> {
                val base = d[2]; val amp = d[3]; val fq = d[4]; val ph = d[5]; val par = d[7]; val n = 56
                scratch.reset(); scratch.moveTo(0f, f(H))
                for (k in 0..n) {
                    val x = W * k / n; val sx = (x - ox) / u + par * drift
                    scratch.lineTo(f(x), f(Y(base + amp * (0.6 * sin(fq * sx + ph) + 0.4 * sin(2.3 * fq * sx + 1.7 * ph)))))
                }
                scratch.lineTo(f(W), f(H)); scratch.close()
                drawPath(scratch, L.col[1].a(d[6]))
            }
            "ground" -> drawRect(Brush.verticalGradient(listOf(L.col[1], L.col[2]), f(hy), f(H)), Offset(0f, f(hy)), Size(f(W), f(H - hy)))
            "reflect" -> drawIntoCanvas { cv ->
                cv.saveLayer(Rect(0f, f(hy), f(W), f(H)), Paint().apply { alpha = f(d[1]).coerceIn(0f, 1f) })
                withTransform({ translate(f(ox + shift), f(hy)); scale(f(u), f(-u * 0.78), Offset.Zero) }) {
                    for (M in layers) if (M.op == "mon" || M.op == "line") shape(M)
                }
                cv.restore()
            }
            "ripple" -> {
                val m = 16
                for (i in 0 until m) {
                    val fy = ((i + 0.5) / m).pow(1.5); val y = hy + fy * (H - hy) * 0.92 + 0.8 * u
                    val dir = if (i % 2 == 1) 1.0 else -1.0
                    for (j in 0 until 4) {
                        val x = wFrac(wRnd(i * 7 + j, 9) + t * 0.006 * (1 + i % 3) * dir) * (W + 40 * u) - 20 * u
                        val ln = (4 + 9 * wRnd(i * 5 + j, 3)) * u * (0.6 + 1.6 * fy)
                        val al = d[2] * (0.25 + 0.75 * wRnd(i + j * 3, 4)) * (0.6 + 0.4 * sin(t * 0.9 + (i + j)))
                        rect(L.col[1].a(al), x, y, ln, max(0.6 * dp, 0.16 * u * (1 + 2 * fy)))
                    }
                }
            }
            "mon", "shape", "line" -> withTransform({ translate(f(ox + shift), f(hy)); scale(f(u), f(u), Offset.Zero) }) { shape(L) }
            "lamp" -> {
                val fq = d[6]
                val fl = if (fq <= 0) 1.0 else 0.78 + 0.22 * sin(t * fq + d[1] * 3.7) * sin(t * fq * 0.37 + d[2])
                val x = X(d[1]) + shift; val y = Y(d[2])
                glow(x, y, d[3] * u, L.col[4], d[5] * fl)
                if (d[3] < 8) oval(Color.White.a(0.85), x, y, d[3] * u * 0.09, d[3] * u * 0.09)
            }
            "flames" -> {
                val n = d[1].toInt(); val s = d[5] * u
                for (i in 0 until n) {
                    val x = X(d[2] + (d[3] - d[2]) * ((i + 0.5) / n) + (wRnd(i, 41 + n) - 0.5) * 2.2)
                    val y = Y(d[4] + (wRnd(i, 43 + n) - 0.5) * 0.8)
                    val fl = 0.72 + 0.28 * sin(t * (7 + 5 * wRnd(i, 44)) + i * 2.1) * sin(t * 2.3 + i)
                    glow(x, y - s * 0.4, s * 4.2, L.col[6], 0.42 * fl)
                    rect(Color(0xFFB8684E).a(0.9), x - s * 0.42, y, s * 0.84, s * 0.9)
                    oval(L.col[6], x, y - s * 0.45 * fl, s * 0.3, s * 0.62 * fl)
                    oval(Color(0xFFFFF6D8), x, y - s * 0.3 * fl, s * 0.13, s * 0.3 * fl)
                }
            }
            "flock" -> {
                val n = d[2].toInt(); val s = d[6] * u; val per = max(1.0, d[7]); val dur = d[8]; val dr = d[9]; val seed = d[10].toInt()
                val tt = t + seed * 7.3; val tau = tt % per; val c = (tt / per).toInt()
                if (tau < dur && L.cols.isNotEmpty()) {
                    val q = tau / dur; val M = (n * 1.4 + 4) * s
                    val xl = -M + q * (W + 2 * M); val x0 = if (dr > 0) xl else W - xl
                    val y0 = Y(d[4] + (d[5] - d[4]) * wRnd(c, seed + 50)) - sin(q * 3.1416) * 3 * u
                    for (i in 0 until n) {
                        val row = ((i + 1) / 2).toDouble(); val side = if (i % 2 == 1) 1.0 else -1.0
                        val bx = x0 - dr * row * s * 2.3 + (wRnd(i, seed + 51) - 0.5) * s
                        val by = y0 + side * row * s * 0.95 + sin(t * 0.9 + i * 1.7) * 0.3 * s
                        val cl = L.cols[i % L.cols.size]
                        if (L.a[1] == "long") longBird(bx, by, s, sin(t * 4.2 + i * 0.9), dr, cl)
                        else bird(bx, by, s, sin(t * 9 + i * 1.3) * (0.55 + 0.45 * sin(t * 0.7 + i)), cl)
                    }
                }
            }
            "wheel" -> {
                val an = t * 6.2832 / max(1.0, d[7]); val s = d[6] * u
                bird(X(d[1] + d[3] * cos(an)), Y(d[2] + d[4] * sin(an)), s * (0.62 + 0.38 * abs(sin(an))), 0.25 + 0.12 * sin(t * 1.3), L.col[5])
            }
            "swarm" -> {
                val n = d[1].toInt(); val s = d[7] * u
                for (i in 0 until n) {
                    val x = X(d[2] + d[4] * sin(t * (0.22 + 0.2 * wRnd(i, 61)) + 6.2832 * wRnd(i, 62)) * (0.45 + 0.55 * wRnd(i, 63)))
                    val y = Y(d[3] + d[5] * sin(t * (0.31 + 0.24 * wRnd(i, 64)) + 6.2832 * wRnd(i, 65)))
                    bird(x, y, s * (0.8 + 0.4 * wRnd(i, 66)), sin(t * 11 + i * 2.1), L.col[6])
                }
            }
            "clouds" -> {
                val n = d[1].toInt(); val wd = W + 60 * u; val c = L.col[5].a(d[6] * 0.62)
                for (i in 0 until n) {
                    val x = wMod(wRnd(i, 71 + n) * wd + t * d[4] * u * (0.6 + 0.8 * wRnd(i, 72)), wd) - 30 * u
                    val y = Y(d[2] + (d[3] - d[2]) * wRnd(i, 73 + n)); val sc = d[7] * (0.7 + 0.6 * wRnd(i, 74)) * u
                    oval(c, x, y, 3.2 * sc, 0.95 * sc); oval(c, x - 1.7 * sc, y + 0.2 * sc, 2.1 * sc, 0.75 * sc); oval(c, x + 1.8 * sc, y + 0.28 * sc, 2.3 * sc, 0.7 * sc)
                    oval(c, x + 0.4 * sc, y - 0.62 * sc, 1.7 * sc, 0.85 * sc); oval(c, x - 0.9 * sc, y - 0.4 * sc, 1.2 * sc, 0.6 * sc)
                }
            }
            "mist" -> {
                val y0 = d[3]; val th = d[4] * u; val n = 28
                for (k in 0 until 3) {
                    val wm = if (k == 0) 1.0 else if (k == 1) 0.66 else 0.36
                    val am = if (k == 0) 0.45 else if (k == 1) 0.35 else 0.3
                    scratch.reset()
                    for (j in 0..n) {
                        val x = -20 * u + (W + 40 * u) * j / n
                        val y = Y(y0 + 0.9 * sin(x / u * 0.045 + t * d[5] + k * 1.3) + 0.5 * sin(x / u * 0.11 - t * d[5] * 0.6 + k))
                        if (j == 0) scratch.moveTo(f(x), f(y)) else scratch.lineTo(f(x), f(y))
                    }
                    drawPath(scratch, L.col[1].a(d[2] * am), style = Stroke(f(th * wm), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            "swans" -> {
                val n = d[1].toInt(); val wd = W + 30 * u; val c = L.col[5]
                for (i in 0 until n) {
                    val dr = if (i % 2 == 0) 1.0 else -1.0
                    val x = wMod(wRnd(i, 81) * wd + dr * t * d[4] * u * (0.7 + 0.6 * wRnd(i, 82)), wd) - 15 * u
                    val fy = wRnd(i, 83); val y = Y(d[2] + (d[3] - d[2]) * fy) + sin(t * 0.8 + i) * 0.06 * u; val s = (2.0 + 1.0 * fy) * u
                    oval(c.a(0.2), x, y + s * 0.42, s * 0.95, s * 0.2)
                    for (k in 1..2) seg(c.a(0.25), x - dr * s * (0.9 + 0.5 * k), y + s * 0.12 * k, x - dr * s * (1.9 + 0.9 * k), y + s * (0.12 * k + 0.1 * sin(t + k)), max(0.5 * dp, s * 0.05))
                    oval(c, x, y, s, s * 0.4)
                    tri(c, x - dr * s * 0.55, y - s * 0.2, x - dr * s * 1.3, y - s * 0.62, x - dr * s * 0.9, y + s * 0.1)
                    curve(c, s * 0.22, x + dr * s * 0.7, y - s * 0.12, x + dr * s * 1.25, y - s * 0.35, x + dr * s * 0.55, y - s * 1.0, x + dr * s * 0.98, y - s * 1.32)
                    oval(c, x + dr * s * 1.04, y - s * 1.34, s * 0.17, s * 0.13)
                    tri(Color(0xFFF2A03D), x + dr * s * 1.15, y - s * 1.4, x + dr * s * 1.42, y - s * 1.26, x + dr * s * 1.15, y - s * 1.25)
                }
            }
            "caravan" -> {
                val n = d[1].toInt(); val s = d[5] * u; val dr = d[6]; val wd = W + 60 * u; val c = L.col[4]
                for (i in 0 until n) {
                    val x = wMod(0.6 * wd + dr * (t * d[3] * u) - dr * i * 8.5 * s, wd) - 30 * u
                    val y = Y(d[2]) + sin(x / u * 0.05 + 2.0) * 1.2 * u
                    oval(c, x, y - 2.0 * s, 1.7 * s, 0.75 * s); oval(c, x - dr * 0.15 * s, y - 2.75 * s, 0.75 * s, 0.6 * s)
                    curve(c, 0.5 * s, x + dr * 1.45 * s, y - 2.15 * s, x + dr * 2.0 * s, y - 2.3 * s, x + dr * 1.9 * s, y - 3.0 * s, x + dr * 2.35 * s, y - 3.45 * s)
                    oval(c, x + dr * 2.62 * s, y - 3.48 * s, 0.5 * s, 0.28 * s)
                    for (k in 0 until 4) {
                        val lx = when (k) { 0 -> -1.15; 1 -> -0.75; 2 -> 0.85; else -> 1.2 }
                        val sw = sin(t * 2.4 + i * 1.1 + k * 1.57) * 0.5 * s
                        seg(c, x + lx * s, y - 1.6 * s, x + lx * s + sw, y, 0.3 * s)
                    }
                    seg(c, x - dr * 1.65 * s, y - 2.1 * s, x - dr * 1.9 * s, y - 1.3 * s, 0.14 * s)
                }
            }
            "sail" -> {
                val n = d[1].toInt(); val wd = W + 30 * u; val c = L.col[5]
                for (i in 0 until n) {
                    val dr = if (i % 2 == 0) 1.0 else -1.0
                    val x = wMod(wRnd(i, 91) * wd + dr * t * d[4] * u * (0.6 + 0.8 * wRnd(i, 92)), wd) - 15 * u
                    val fy = wRnd(i, 93); val y = Y(d[2] + (d[3] - d[2]) * fy) + sin(t * 0.9 + i) * 0.08 * u; val s = d[6] * (0.6 + 0.7 * fy) * u
                    tri(c.a(0.2), x - s * 0.1, y + s * 0.18, x + s * 0.7, y + s * 0.18, x - s * 0.1, y + s * 1.3)
                    scratch.reset(); scratch.moveTo(f(x - s * 0.9), f(y - s * 0.12)); scratch.lineTo(f(x + s * 0.95), f(y - s * 0.12))
                    scratch.lineTo(f(x + s * 0.65), f(y + s * 0.16)); scratch.lineTo(f(x - s * 0.7), f(y + s * 0.16)); scratch.close()
                    drawPath(scratch, Color(0xFF35506E))
                    tri(c, x - s * 0.06, y - s * 0.2, x - s * 0.06, y - s * 1.9, x + s * 0.8, y - s * 0.2)
                    tri(c.a(0.85), x - s * 0.16, y - s * 0.2, x - s * 0.16, y - s * 1.5, x - s * 0.7, y - s * 0.2)
                }
            }
            "motes" -> if (L.cols.isNotEmpty()) {
                val n = d[1].toInt()
                for (i in 0 until n) {
                    val x = wFrac(wRnd(i, 101) + t * d[7] * (0.5 + wRnd(i, 102)) * 0.01) * W
                    val y = Y(d[4] + (d[5] - d[4]) * wRnd(i, 103)) + sin(t * 0.7 + wRnd(i, 104) * 6) * 0.7 * u
                    val sn = sin(t * (0.8 + wRnd(i, 106)) + wRnd(i, 107) * 6)
                    val al = d[3] * (0.35 + 0.65 * sn * sn); val r = d[6] * u * (0.6 + 0.8 * wRnd(i, 105)); val c = L.cols[i % L.cols.size]
                    glow(x, y, r * 3, c, al * 0.4)
                    oval(c.a(al), x, y, r, r)
                }
            }
            "fall" -> {
                val n = d[2].toInt(); val y0 = d[5]; val y1 = d[6]; val sz = d[8] * u; val sl = d[9]; val kind = L.a[1]
                if (L.cols.isNotEmpty() && y1 != y0) for (i in 0 until n) {
                    val q = wFrac(wRnd(i, 112) + t * d[7] * (0.6 + 0.8 * wRnd(i, 113)) / (y1 - y0))
                    var x = wFrac(wRnd(i, 111) + sl * q * 0.25) * (W + 20 * u) - 10 * u
                    val y = Y(y0 + (y1 - y0) * q)
                    val c = L.cols[i % L.cols.size].a(d[4] * (0.4 + 0.6 * wRnd(i, 114)))
                    if (kind == "rain") seg(c, x, y, x + sl * sz * 0.25, y + sz, max(0.5 * dp, 0.1 * u))
                    else {
                        x += sin(t * 0.8 + i * 1.3) * 1.6 * u
                        val r = sz * (0.5 + 0.7 * wRnd(i, 115))
                        oval(c, x, y, r, if (kind == "snow") r else r * (0.35 + 0.3 * abs(sin(t * 1.4 + i))))
                    }
                }
            }
            "fire" -> {
                val per = d[1]; val n = d[2].toInt(); val sz = d[8] * u
                if (L.cols.isNotEmpty() && per > 0 && n > 0) for (k in 0 until n) {
                    val tt = t + k * per / n + 3.0; val tau = tt % per; val c = floor(tt / per).toInt() * 7 + k
                    if (tau < 1.9) {
                        val q = tau / 1.9
                        val cx = X(d[4] + (d[5] - d[4]) * wRnd(c, 121)); val cy = Y(d[6] + (d[7] - d[6]) * wRnd(c, 122))
                        val R = sz * (0.6 + 0.6 * wRnd(c, 123)) * (1 - (1 - q).pow(3)); val al = (1 - q).pow(1.3)
                        val hue = L.cols[c % L.cols.size]; val drop = q * q * sz
                        if (q < 0.3) glow(cx, cy, R * 1.6, Color.White, 0.5 * (1 - q / 0.3))
                        glow(cx, cy, R * 1.5, hue, 0.22 * al)
                        val dot = max(0.6 * dp, 0.14 * u); val turn = wRnd(c, 124) * 3
                        for (j in 0 until 16) {
                            val an = 6.2832 * j / 16 + turn; val rr = R * (0.75 + 0.25 * wRnd(c * 3 + j, 125))
                            val px = cx + cos(an) * rr; val py = cy + sin(an) * rr + drop * 0.3
                            seg(hue.a(al), cx + cos(an) * rr * 0.72, cy + sin(an) * rr * 0.72 + drop * 0.2, px, py, max(0.6 * dp, 0.16 * u))
                            oval(Color.White.a(al), px, py, dot, dot)
                        }
                    }
                }
            }
            "flash" -> {
                val per = d[1]
                if (per > 0) {
                    val tau = t % per; val c = floor(t / per).toInt()
                    if (tau < 0.6) {
                        val amp = d[3] * abs(sin(tau * 3.1416 / 0.6)) * (0.65 + 0.35 * sin(tau * 42))
                        rect(L.col[2].a(amp * 0.45), 0.0, 0.0, W, H)
                        var x = (0.15 + 0.7 * wRnd(c, 131)) * W; var y = 0.0
                        scratch.reset(); scratch.moveTo(f(x), f(y))
                        for (j in 0 until 7) { x += (wRnd(c * 5 + j, 132) - 0.5) * 9 * u; y += hy * 0.9 / 7; scratch.lineTo(f(x), f(y)) }
                        drawPath(scratch, Color.White.a(amp * 1.6), style = Stroke(f(max(0.8 * dp, 0.3 * u)), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            "drift" -> {
                val pth = L.path
                if (pth != null) {
                    val vx = d[3]; val px = if (vx == 0.0) 0.0 else -60 + wFrac(d[5] + t * vx / 220) * 220; val py = d[4] * sin(t * 0.6 + d[5] * 6.2832)
                    withTransform({ translate(f(ox + px * u), f(hy + py * u)); scale(f(u), f(u), Offset.Zero) }) { drawPath(pth, L.col[1], f(d[2]).coerceIn(0f, 1f)) }
                }
            }
            "flags" -> {
                val n = d[2].toInt(); val s = d[9] * u; val kind = L.a[1]
                if (n > 0 && L.cols.isNotEmpty()) {
                    fun ax(fr: Double) = X(d[4] + (d[6] - d[4]) * fr) + shift
                    fun ay(fr: Double) = Y(d[5] + (d[7] - d[5]) * fr + d[8] * 4 * fr * (1 - fr))
                    scratch.reset()
                    for (j in 0..n) { val fr = j.toDouble() / n; if (j == 0) scratch.moveTo(f(ax(fr)), f(ay(fr))) else scratch.lineTo(f(ax(fr)), f(ay(fr))) }
                    drawPath(scratch, Color(0xFF2A2A33).a(0.55), style = Stroke(f(max(0.5 * dp, 0.08 * u))))
                    for (j in 0 until n) {
                        val fr = (j + 0.5) / n; val x = ax(fr); val y = ay(fr); val c = L.cols[j % L.cols.size]
                        if (kind == "bulb") {
                            val tw = 0.55 + 0.45 * sin(t * (1.5 + wRnd(j, 141)) + j * 1.7)
                            glow(x, y + s * 0.5, s * 3.2, c, 0.5 * tw); oval(c.a(0.6 + 0.4 * tw), x, y + s * 0.5, s * 0.5, s * 0.5)
                        } else {
                            val wv = s * 0.35 * sin(t * 2.2 + j * 0.9)
                            scratch.reset(); scratch.moveTo(f(x - s * 0.5), f(y)); scratch.lineTo(f(x + s * 0.5), f(y))
                            if (kind == "tri") scratch.lineTo(f(x + wv), f(y + s * 1.3))
                            else { scratch.lineTo(f(x + s * 0.5 + wv), f(y + s * 1.2)); scratch.lineTo(f(x - s * 0.5 + wv), f(y + s * 1.2)) }
                            scratch.close(); drawPath(scratch, c)
                        }
                    }
                }
            }
            "jets" -> {
                val n = d[1].toInt(); val c = L.col[6]; val al = d[7]
                for (i in 0 until n) {
                    val x = X(d[2] + (d[3] - d[2]) * (i + 0.5) / n); val y = Y(d[4])
                    val hg = d[5] * u * (0.3 + 0.7 * (0.5 + 0.5 * sin(t * 1.1 - i * 0.5)))
                    seg(c.a(al), x, y, x, y - hg, max(0.7 * dp, 0.34 * u))
                    seg(c.a(al * 0.5), x, y, x, y - hg * 0.45, max(1.0 * dp, 0.8 * u))
                    glow(x, y - hg, 1.1 * u, c, al * 0.5); glow(x, y, 2.6 * u, c, al * 0.4)
                }
            }
            "koi" -> {
                val n = d[1].toInt(); val Wd = W + 30 * u
                if (L.cols.isNotEmpty()) for (i in 0 until n) {
                    val dr = if (i % 2 == 0) 1.0 else -1.0
                    val x = wMod(wRnd(i, 151) * Wd + dr * t * d[6] * u * (0.6 + 0.8 * wRnd(i, 152)), Wd) - 15 * u
                    val y = Y(d[4] + (d[5] - d[4]) * wRnd(i, 153)) + sin(t * 0.5 + i * 2.1) * 1.5 * u
                    val s = d[7] * u * (0.7 + 0.6 * wRnd(i, 154))
                    val wag = sin(t * 5 + i * 1.9) * 0.3 * s; val c = L.cols[i % L.cols.size].a(0.92)
                    oval(Color(0xFF0A2A33).a(0.18), x + s * 0.2, y + s * 0.5, s * 1.05, s * 0.3)
                    tri(c, x - dr * s * 0.8, y, x - dr * s * 1.7, y - s * 0.42 + wag, x - dr * s * 1.7, y + s * 0.42 + wag)
                    oval(c, x, y, s, s * 0.34)
                    oval(Color.White.a(0.85), x + dr * s * 0.35, y - s * 0.04, s * 0.34, s * 0.2)
                }
            }
            "smoke" -> {
                val x0 = d[1]; val y0 = d[2]; val hg = d[3]; val wd = d[4]
                for (k in 0 until 2) for (j in 0 until 10) {
                    val fr = wFrac(j / 10.0 + t * 0.05 + k * 0.05)
                    val x = X(x0 + (k - 0.5) * wd * 0.25 + sin(fr * 5 + t * 0.5 + k * 2.0) * wd * fr * 0.45) + shift
                    glow(x, Y(y0 - hg * fr), (0.5 + 1.6 * fr) * wd * 0.42 * u, L.col[5], d[6] * sin(fr * 3.1416).pow(0.7))
                }
            }
        }
    }
}

/** Seconds since this composable appeared, moving about 30 times a second while it is on screen (read `.value` while drawing). */
@Composable
fun rememberWonderClock(): State<Double> {
    val t = remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        var last = start
        while (true) {
            val now = withFrameNanos { it }
            if (now - last >= 30_000_000L) { last = now; t.doubleValue = (now - start) / 1e9 }
        }
    }
    return t
}

/** Plays the whole day: every scene for a few seconds, with its name and hours. */
@Composable
fun WonderTour(pack: String = Wonders.SLUG, onClose: () -> Unit) {
    val clock = rememberWonderClock()
    val each = 6.0
    val pk = Wonders.pack(pack)
    val shown by remember { derivedStateOf { (clock.value / each).toInt() % pk.count } }
    val shade = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 10f))
    FullPage(onClose, look = null) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Canvas(Modifier.fillMaxSize()) { paintWonderTour(size.width.toDouble(), size.height.toDouble(), clock.value, each, pack = pack) }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr(pk.scenes[shown].name), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, style = shade)
                Text(Wonders.hours(shown, pack), color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, style = shade, modifier = Modifier.padding(top = 2.dp))
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (i in 0 until pk.count) Box(Modifier.size(if (i == shown) 16.dp else 6.dp, 6.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == shown) 1f else 0.35f)))
                }
                Button(onClose, colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.22f), contentColor = Color.White), modifier = Modifier.padding(top = 16.dp)) { Text(tr("Close")) }
            }
        }
    }
}

/** The ten scenes side by side with their hours (under the Home screen theme chips). */
@Composable
fun WonderStrip(pack: String = Wonders.SLUG) {
    val pk = Wonders.pack(pack)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in 0 until pk.count) {
            Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.width(96.dp).height(150.dp).clip(RoundedCornerShape(12.dp))) {
                    paintWonder(pk.layers[i], size.width.toDouble(), size.height.toDouble(), 3.0, 0.5, 0.64)
                }
                Text(tr(pk.scenes[i].name), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
                Text(Wonders.hours(i, pack), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

/** For the emulator check: one scene held as on the Home screen ("wonder3"), or the whole-day preview ("wondertour"). */
@Composable
fun WonderProbe(page: String) {
    if (page == "wondertour") { WonderTour {}; return }
    if (page.startsWith("wonderpack")) {                      // "wonderpack2_3": theme 2 (1 = the first), scene 3, held as on the Home screen
        val pr = page.removePrefix("wonderpack").split("_"); val pk = Wonders.packs.getOrNull((pr.getOrNull(0)?.toIntOrNull() ?: 1) - 1) ?: return
        val si = ((pr.getOrNull(1)?.toIntOrNull() ?: 1) - 1).coerceIn(0, pk.count - 1)
        val ck = rememberWonderClock()
        FullPage({}, look = null) { Canvas(Modifier.fillMaxSize()) { paintWonder(pk.layers[si], size.width.toDouble(), size.height.toDouble(), 20.0 + ck.value, 0.5, 0.30) } }
        return
    }
    val i = (page.removePrefix("wonder").toIntOrNull() ?: return).coerceIn(1, Wonders.count) - 1
    val clock = rememberWonderClock()
    FullPage({}, look = null) {
        Canvas(Modifier.fillMaxSize()) { paintWonder(Wonders.all[i], size.width.toDouble(), size.height.toDouble(), 20.0 + clock.value, 0.5, 0.30) }
    }
}
