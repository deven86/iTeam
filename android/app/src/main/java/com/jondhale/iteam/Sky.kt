package com.jondhale.iteam

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import java.util.Calendar
import kotlin.math.sin

/** Time of day: 0 morning (5–12), 1 afternoon (12–17), 2 evening (17–20), 3 night. Same as iPhone. */
fun dayPart(): Int = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) { in 5..11 -> 0; in 12..16 -> 1; in 17..19 -> 2; else -> 3 }

/** The chat list's sky: sunrise, drifting clouds, sunset, stars. Settings → Appearance → Chat list background. */
@androidx.compose.runtime.Composable
fun SkyBackdrop(modifier: Modifier = Modifier) {
    var t by remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(Unit) { while (true) { withFrameMillis { t = (it % 100_000_000) / 1000.0 }; kotlinx.coroutines.delay(80) } }
    val part = remember(t.toLong() / 60) { dayPart() }
    Canvas(modifier) { sky(part, size.width.toDouble(), size.height.toDouble(), t, density) }
}

private fun col(hex: Long, a: Float = 1f) = Color(0xFF000000 or hex).copy(alpha = a)

private fun DrawScope.sky(part: Int, w: Double, h: Double, t: Double, d: Float) {
    val sh = minOf(h, 420.0 * d)
    fun grad(vararg stops: Pair<Float, Long>) = drawRect(Brush.verticalGradient(*stops.map { it.first to col(it.second) }.toTypedArray(), startY = 0f, endY = h.toFloat()))
    fun sun(x: Double, y: Double, r: Double, c: Long, glow: Long) {
        drawCircle(col(glow, 0.35f), (r * 1.7 * d).toFloat(), Offset(x.toFloat(), y.toFloat()))
        drawCircle(col(c), (r * d).toFloat(), Offset(x.toFloat(), y.toFloat()))
    }
    fun hills(c: Long, base: Double, amp: Double, ph: Double) {
        val p = Path().apply { moveTo(0f, h.toFloat()); var x = 0.0
            while (x <= w) { lineTo(x.toFloat(), (sh * base + sin(x / w * Math.PI * 2.4 + ph) * amp * d).toFloat()); x += 8 }
            lineTo(w.toFloat(), h.toFloat()); close() }
        drawPath(p, col(c))
    }
    fun cloud(x: Double, y: Double, s: Double) = listOf(Triple(0.0, 0.0, 1.0), Triple(0.9, -0.35, 0.8), Triple(1.7, 0.0, 0.9), Triple(0.9, 0.15, 0.9)).forEach { (dx, dy, r) ->
        drawCircle(Color.White.copy(alpha = 0.85f), (22 * s * r * d).toFloat(), Offset((x + dx * 20 * s * d).toFloat(), (y + dy * 20 * s * d).toFloat())) }
    fun bird(x: Double, y: Double, s: Double, tt: Double) {
        val f = sin(tt * 6) * 4 * s * d; val k = s * d
        val p = Path().apply { moveTo((x - 8 * k).toFloat(), (y - f).toFloat()); quadraticTo((x - 4 * k).toFloat(), (y - 4 * k).toFloat(), x.toFloat(), y.toFloat())
            quadraticTo((x + 4 * k).toFloat(), (y - 4 * k).toFloat(), (x + 8 * k).toFloat(), (y - f).toFloat()) }
        drawPath(p, col(0x3C3C46, 0.6f), style = Stroke(1.6f * d))
    }
    when (part) {
        0 -> { grad(0f to 0xFFD9B8, 0.25f to 0xFFE9D6, 0.5f to 0xFFF6EC, 1f to 0xF6F1EC)
            val rise = (sin(t * 0.15) + 1) / 2
            sun(w * 0.78, sh * (0.62 - 0.12 * rise), 34.0, 0xFFB35C, 0xFFAA50)
            hills(0xF6CFA6, 0.72, 12.0, 0.0); hills(0xEEC49B, 0.8, 9.0, 2.0)
            drawRect(col(0xEEC49B), Offset(0f, (sh * 0.86).toFloat()), Size(w.toFloat(), h.toFloat()))
            bird(w * 0.3 + sin(t * 0.3) * 20 * d, sh * 0.3, 1.0, t); bird(w * 0.38 + sin(t * 0.3) * 20 * d, sh * 0.27, 0.8, t + 1) }
        1 -> { grad(0f to 0x7CC0FF, 0.3f to 0xB9DCFF, 0.6f to 0xE6F2FF, 1f to 0xF0F6FF)
            sun(w * 0.82, sh * 0.14, 26.0, 0xFFF3B0, 0xFFF0AA)
            for (i in 0 until 4) { val x = ((t * 12 * d + i * 130 * d) % (w + 200 * d)) - 100 * d; cloud(x, sh * (0.12 + i * 0.07), 0.9 - i * 0.1) } }
        2 -> { grad(0f to 0x3B2A6B, 0.2f to 0xC4577E, 0.38f to 0xFF9E5E, 0.55f to 0xFFCF8A, 1f to 0x5A3560)
            sun(w * 0.5, sh * (0.64 + 0.06 * (sin(t * 0.12) + 1) / 2), 40.0, 0xFFB15E, 0xFF8C3C)
            hills(0x5A3560, 0.78, 10.0, 1.0)
            drawRect(col(0x5A3560), Offset(0f, (sh * 0.86).toFloat()), Size(w.toFloat(), h.toFloat())) }
        else -> { grad(0f to 0x060A1F, 0.4f to 0x101A3D, 1f to 0x0B1026)
            for (i in 0 until 70) { val a = 0.3 + (sin(t * 1.5 + i * 1.7) + 1) / 2 * 0.7
                drawCircle(Color.White.copy(alpha = a.toFloat()), (if (i % 5 == 0) 1.6f else 0.9f) * d, Offset(((i * 97.3 * d) % w).toFloat(), ((i * 53.7 * d) % (sh * 0.9)).toFloat())) }
            sun(w * 0.8, sh * 0.12, 20.0, 0xF4F1DC, 0xF0F0DC)
            drawCircle(col(0x101A3D), 18 * d, Offset((w * 0.8 + 8 * d).toFloat(), (sh * 0.12 - 5 * d).toFloat())) }
    }
}


/** A premium Home screen theme behind the chat list; its sky follows the time of day (same as iPhone). */
@androidx.compose.runtime.Composable
fun SceneHomeBackdrop(key: String, modifier: Modifier = Modifier) {
    val themeSlug = key.split("#")[0]
    if (themeSlug == Festive.SLUG) { FestiveBackdrop(modifier, androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() < 0.3f); return }
    if (Wonders.isPack(themeSlug)) {                         // scenes by the clock, moving smoothly
        val clock = rememberWonderClock()
        val dark = androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() < 0.3f
        Canvas(modifier) {
            paintWondersNow(size.width.toDouble(), size.height.toDouble(), clock.value, themeSlug)
            // Keep the title readable: soften a dark sky in the light look and a bright one in the dark look.
            val bright = Wonders.tone(themeSlug)
            // Only at the top, gone by the middle of the screen: the monument and the water keep their colours.
            if (!dark && bright < 0.42) drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.47f), 0.2f to Color.White.copy(alpha = 0.33f), 0.5f to Color.White.copy(alpha = 0f)))
            else if (dark && bright > 0.55) drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.42f), 0.2f to Color.Black.copy(alpha = 0.3f), 0.5f to Color.Black.copy(alpha = 0f)))
        }
        return
    }
    var t by remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(100); t += 0.1 } }
    val layers = remember(key, t.toLong() / 60) { SceneSpecs.homeLayers(key, dayPart()) }
    Canvas(modifier) { paintScene(layers, size.width.toDouble(), size.height.toDouble(), t) }
}
