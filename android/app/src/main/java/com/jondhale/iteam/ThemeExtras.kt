package com.jondhale.iteam

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.cos
import kotlin.math.sin

/** Themes 22–28, same drawings as iPhone (design/chat-card-themes.md). Sizes in dp × density. */
fun DrawScope.paintExtra(name: String, w: Double, h: Double, t: Double, d: Float): Boolean {
    fun c(hex: Long, a: Double = 1.0) = Color(0xFF000000 or hex).copy(alpha = a.toFloat().coerceIn(0f, 1f))
    fun f(x: Double) = x.toFloat()
    fun s(x: Double) = x * d
    fun dot(x: Double, y: Double, r: Double, col: Color) = drawCircle(col, f(r), Offset(f(x), f(y)))
    fun oval(x: Double, y: Double, rx: Double, ry: Double, rot: Double, col: Color) =
        rotate(Math.toDegrees(rot).toFloat(), Offset(f(x), f(y))) { drawOval(col, Offset(f(x - rx), f(y - ry)), Size(f(rx * 2), f(ry * 2))) }
    fun rect(x: Double, y: Double, ww: Double, hh: Double, col: Color) = drawRect(col, Offset(f(x), f(y)), Size(f(ww), f(hh)))
    fun cloud(x: Double, y: Double, k: Double) = listOf(Triple(0.0, 0.0, 1.0), Triple(0.9, -0.35, 0.8), Triple(1.7, 0.0, 0.9), Triple(0.9, 0.15, 0.9)).forEach { (dx, dy, r) ->
        dot(x + s(dx * 20 * k), y + s(dy * 20 * k), s(22 * k * r), Color.White.copy(alpha = 0.95f)) }
    when (name) {
        "rainbow" -> {
            val cols = listOf(0xFF6B6BL, 0xFFA94DL, 0xFFD43BL, 0x69DB7CL, 0x4DABF7L, 0x748FFCL, 0xB197FCL)
            val cx = w * 0.62; val cy = h * 1.15; val sh = sin(t) * 0.03
            cols.forEachIndexed { i, col ->
                val r = h * 0.95 - s(i * 5.0)
                drawArc(c(col), f(180 * (1.05 + sh)), 162f, false, Offset(f(cx - r), f(cy - r)), Size(f(r * 2), f(r * 2)), style = Stroke(s(5.0).toFloat()))
            }
            cloud(w * 0.32, h * 0.85, 0.55); cloud(w * 0.85, h * 0.88, 0.5)
        }
        "unicorn" -> {
            for (i in 0 until 10) dot(((i * 37) % 200) / 200.0 * w, ((i * 23) % 60) / 60.0 * h + s(4.0), s(1.6), c(0xFFD75A, (sin(t * 2 + i) + 1) / 2))
            val x = w * 0.7; val y = h * 0.58 + s(sin(t * 2) * 2)
            oval(x, y, s(17.0), s(13.0), -0.3, Color.White); oval(x + s(14.0), y + s(8.0), s(9.0), s(7.0), 0.2, Color.White)
            drawPath(Path().apply { moveTo(f(x + s(2.0)), f(y - s(12.0))); lineTo(f(x + s(10.0)), f(y - s(34.0))); lineTo(f(x + s(10.0)), f(y - s(11.0))); close() }, c(0xFFD166))
            listOf(0xFF8FABL, 0xA78BFAL, 0x7DD3FCL).forEachIndexed { i, col -> oval(x - s(12.0 + i * 3), y + s(-6.0 + i * 7), s(7.0), s(5.0), 0.8, c(col)) }
            dot(x + s(6.0), y - s(1.0), s(1.8), c(0x333333))
        }
        "dino" -> {
            drawPath(Path().apply { moveTo(0f, f(h)); lineTo(0f, f(h * 0.82)); var xx = 0.0
                while (xx <= w) { lineTo(f(xx), f(h * 0.82 + sin(xx / w * 7.5) * s(4.0))); xx += 8 }; lineTo(f(w), f(h)); close() }, c(0xC8E6A0))
            val x = w * 0.35 + (t * s(14.0)) % (w * 0.5); val y = h * 0.62; val b = s(sin(t * 6) * 1.5); val g = c(0x69B34C)
            oval(x, y + b, s(20.0), s(11.0), 0.0, g)
            drawPath(Path().apply { moveTo(f(x + s(12.0)), f(y - s(4.0) + b)); quadraticTo(f(x + s(22.0)), f(y - s(26.0)), f(x + s(30.0)), f(y - s(28.0) + b))
                lineTo(f(x + s(33.0)), f(y - s(24.0) + b)); quadraticTo(f(x + s(24.0)), f(y - s(20.0)), f(x + s(18.0)), f(y + s(2.0) + b)); close() }, g)
            drawPath(Path().apply { moveTo(f(x - s(18.0)), f(y + b)); quadraticTo(f(x - s(34.0)), f(y + s(4.0)), f(x - s(40.0)), f(y + s(10.0))); lineTo(f(x - s(16.0)), f(y + s(6.0) + b)); close() }, g)
            listOf(-10.0, -2.0, 6.0, 12.0).forEachIndexed { i, dx -> rect(x + s(dx), y + s(8.0) + b, s(4.0), s(10 + (if (i % 2 == 1) sin(t * 6) else -sin(t * 6)) * 2), g) }
            dot(x + s(30.0), y - s(26.0) + b, s(1.6), Color.White)
            for (i in 0 until 3) { val bx = w * 0.9 - s(i * 10.0)
                drawPath(Path().apply { moveTo(f(bx), f(h * 0.86)); lineTo(f(bx + s(2.0)), f(h * 0.55)); lineTo(f(bx + s(4.0)), f(h * 0.86)); close() }, c(0x2F7A2F)) }
        }
        "tiger" -> {
            for (i in 0 until 9) { val bx = w * 0.35 + s(i * 16.0)
                drawPath(Path().apply { moveTo(f(bx), f(h)); quadraticTo(f(bx + s(sin(t + i) * 6)), f(h * 0.55), f(bx + s(5.0)), f(h * 0.35)); lineTo(f(bx + s(8.0)), f(h)); close() }, c(0x4F9D5A)) }
            val x = w * 0.74; val y = h * 0.55; val o = c(0xF08C2E); val ink = c(0x2B2B2B)
            dot(x, y, s(22.0), o); dot(x - s(16.0), y - s(17.0), s(7.0), o); dot(x + s(16.0), y - s(17.0), s(7.0), o)
            oval(x, y + s(9.0), s(12.0), s(8.0), 0.0, Color.White)
            listOf(-14.0 to -6.0, 14.0 to -6.0, -17.0 to 3.0, 17.0 to 3.0).forEach { (dx, dy) ->
                drawLine(ink, Offset(f(x + s(dx)), f(y + s(dy - 4))), Offset(f(x + s(dx * 0.6)), f(y + s(dy))), s(2.2).toFloat()) }
            drawLine(ink, Offset(f(x - s(4.0)), f(y - s(20.0))), Offset(f(x), f(y - s(12.0))), s(2.2).toFloat())
            drawLine(ink, Offset(f(x), f(y - s(12.0))), Offset(f(x + s(4.0)), f(y - s(20.0))), s(2.2).toFloat())
            if (sin(t * 1.3) > 0.97) { rect(x - s(9.0), y - s(4.0), s(6.0), s(1.5), ink); rect(x + s(3.0), y - s(4.0), s(6.0), s(1.5), ink) }
            else { dot(x - s(6.0), y - s(3.0), s(2.5), ink); dot(x + s(6.0), y - s(3.0), s(2.5), ink) }
            dot(x, y + s(5.0), s(2.5), ink)
        }
        "elephant" -> {
            rect(0.0, h * 0.82, w, h, c(0xE9D9B8))
            val x = w * 0.68; val y = h * 0.58; val g = c(0x9AA3B2); val sw = s(sin(t * 1.8) * 8)
            oval(x, y, s(26.0), s(17.0), 0.0, g); dot(x + s(24.0), y - s(8.0), s(13.0), g); oval(x + s(18.0), y - s(8.0), s(8.0), s(11.0), 0.0, c(0xB5BDCA))
            drawPath(Path().apply { moveTo(f(x + s(34.0)), f(y - s(4.0))); quadraticTo(f(x + s(40.0) + sw * 0.3), f(y + s(10.0)), f(x + s(36.0) + sw), f(y + s(18.0))) }, g, style = Stroke(s(6.0).toFloat(), cap = StrokeCap.Round))
            listOf(-16.0, -6.0, 8.0, 18.0).forEach { dx -> rect(x + s(dx), y + s(10.0), s(7.0), s(14.0), g) }
            dot(x + s(28.0), y - s(11.0), s(1.8), c(0x333333))
            for (i in 0 until 4) { val p = (t * 0.5 + i * 0.25) % 1.0; dot(x + s(36.0) + sw + s(p * 18), y + s(18 - p * 30), s(2.5), c(0x7DC8FF, 1 - p)) }
        }
        "tiranga" -> {
            // India's flag, drawn correctly with nothing over it.
            val x0 = w * 0.48; val fw = w * 0.42; val fh = h * 0.6; val y0 = h * 0.18
            rect(x0 - s(3.0), y0 - s(4.0), s(3.0), h * 0.8, c(0x8A8F99))
            fun wave(i: Int) = s(sin(t * 3 - i * 0.35) * 3 * i / 20)
            listOf(0xFF9933L, 0xFFFFFFL, 0x138808L).forEachIndexed { k, col ->
                drawPath(Path().apply {
                    for (i in 0..20) { val xx = x0 + fw * i / 20; val yy = y0 + fh * k / 3 + wave(i); if (i == 0) moveTo(f(xx), f(yy)) else lineTo(f(xx), f(yy)) }
                    for (i in 20 downTo 0) lineTo(f(x0 + fw * i / 20), f(y0 + fh * (k + 1) / 3 + wave(i)))
                    close() }, c(col))
            }
            val cx = x0 + fw / 2; val cy = y0 + fh / 2 + s(sin(t * 3 - 3.5) * 1.5); val r = fh / 6 * 0.9
            drawCircle(c(0x000080), f(r), Offset(f(cx), f(cy)), style = Stroke(d))
            for (i in 0 until 24) { val a = i / 24.0 * Math.PI * 2; drawLine(c(0x000080), Offset(f(cx), f(cy)), Offset(f(cx + cos(a) * r), f(cy + sin(a) * r)), 0.6f * d) }
        }
        "birthday" -> {
            val conf = listOf(0xFF6B6BL, 0xFFD43BL, 0x4DABF7L, 0x69DB7CL, 0xB197FCL)
            for (i in 0 until 14) { val y = (t * s(30.0) + s(i * 23.0)) % (h + s(10.0)) - s(5.0)
                translate(f(w * 0.4 + ((i * 31) % 120) / 120.0 * w * 0.6), f(y)) { rotate(Math.toDegrees(t * 3 + i).toFloat(), Offset.Zero) {
                    drawRect(c(conf[i % 5]), Offset(f(-s(2.0)), f(-s(1.0))), Size(f(s(4.0)), f(s(2.5)))) } } }
            val x = w * 0.72; val y = h * 0.62
            rect(x - s(22.0), y, s(44.0), s(18.0), c(0xF8C8DC)); rect(x - s(22.0), y, s(44.0), s(4.0), Color.White); rect(x - s(16.0), y - s(12.0), s(32.0), s(12.0), c(0xFFE3EC))
            listOf(-8.0, 0.0, 8.0).forEachIndexed { i, dx -> rect(x + s(dx - 1), y - s(20.0), s(2.0), s(8.0), c(0x74C0FC))
                val k = 1 + sin(t * 12 + i) * 0.25; oval(x + s(dx), y - s(23.0), s(2 * k), s(3.5 * k), 0.0, c(0xFFB703)) }
            listOf(0xFF8FABL to 0.45, 0x74C0FCL to 0.92).forEachIndexed { i, (col, k) -> val bx = w * k; val by = h * 0.32 + s(sin(t * 1.5 + i) * 4)
                oval(bx, by, s(8.0), s(10.0), 0.0, c(col))
                drawPath(Path().apply { moveTo(f(bx), f(by + s(10.0))); quadraticTo(f(bx - s(4.0)), f(by + s(22.0)), f(bx), f(by + s(34.0))) }, c(0xAAAAAA), style = Stroke(0.8f * d)) }
        }
        "peacock" -> {
            drawRect(Brush.linearGradient(listOf(c(0x0B4F4A), c(0x0E6B6B), c(0x1D3F8F)), Offset.Zero, Offset(f(w), f(h))), Offset.Zero, Size(f(w), f(h)))
            val n = maxOf(7, (w / s(34.0)).toInt())
            for (i in 0 until n) {
                val bx = w * (0.04 + i.toDouble() / n * 0.96); val sw = s(sin(t * 1.3 + i) * 6)
                drawPath(Path().apply { moveTo(f(bx), f(h + s(4.0))); quadraticTo(f(bx + sw), f(h * 0.6), f(bx + sw * 1.5), f(h * 0.3)) },
                    c(0x97C459, 0.7), style = Stroke(s(1.2).toFloat()))
                val ex = bx + sw * 1.5; val ey = h * 0.3; val p = 0.75 + 0.25 * sin(t * 2 + i)
                oval(ex, ey, s(9.0), s(12.0), 0.0, c(0x1D9E75, 0.9))
                oval(ex, ey + s(1.0), s(6.0), s(8.0), 0.0, c(0xEF9F27, p))
                oval(ex, ey + s(2.0), s(3.2), s(4.2), 0.0, c(0x173D8F))
                dot(ex - s(1.0), ey, s(1.1), Color.White.copy(alpha = (p * 0.8).toFloat()))
            }
        }
        else -> return false
    }
    return true
}

/** My birthday ("MM-dd" shared, never the year). */
object Birthday {
    fun monthDay(store: Store) = store.pref("birthday.md", "")
    fun today(): String = java.text.SimpleDateFormat("MM-dd", java.util.Locale.US).format(java.util.Date())
}

/** Reward themes may become a paid add-on later. Off for now. */
object ThemesPlan { const val paid = false; const val productID = "com.jondhale.iteam.themes.monthly" }
