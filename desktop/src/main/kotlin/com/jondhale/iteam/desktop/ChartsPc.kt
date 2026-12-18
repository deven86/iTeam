package com.jondhale.iteam.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One chart, for the screen and for PDFs (same kinds as the phones: pie = shares of a whole, bar = amount per item or month,
 * line = trend over time). [values2] draws a second bar or line beside the first (income and expenses).
 */
data class ChartData(val kind: Kind, val title: String, val labels: List<String>, val values: List<Double>,
                     val values2: List<Double>? = null, val names: Pair<String, String>? = null,
                     /** Fixed colours per label (attendance statuses), else the accent and the series colours. */ val colors: List<Long>? = null) {
    enum class Kind { PIE, BAR, LINE }
    val usable get() = labels.isNotEmpty() && (values.any { it != 0.0 } || values2?.any { it != 0.0 } == true)

    companion object {
        /** The last [n] months, oldest first: short label and start/end of each. */
        fun months(n: Int = 6): List<Triple<String, Long, Long>> {
            val c = java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0); add(java.util.Calendar.MONTH, -(n - 1)) }
            return (0 until n).map { val a = c.timeInMillis; val label = java.text.SimpleDateFormat("MMM", java.util.Locale.getDefault()).format(c.time)
                c.add(java.util.Calendar.MONTH, 1); Triple(label, a, c.timeInMillis) }
        }
        fun <T> grouped(title: String, items: List<T>, top: Int = 6, key: (T) -> String, value: (T) -> Double = { 1.0 }): ChartData {
            val m = items.groupBy(key).mapValues { (_, v) -> v.sumOf(value) }.toList().sortedByDescending { it.second }
            val head = m.take(top); val rest = m.drop(top).sumOf { it.second }
            val all = if (rest > 0) head + ("Other" to rest) else head
            return ChartData(Kind.PIE, title, all.map { it.first.ifBlank { "—" } }, all.map { it.second })
        }
        /** Like [grouped], with a fixed colour for each key (statuses). */
        fun <T> groupedColored(title: String, items: List<T>, key: (T) -> String, label: (String) -> String, color: (String) -> Long): ChartData {
            val m = items.groupBy(key).mapValues { it.value.size.toDouble() }.toList().sortedByDescending { it.second }
            return ChartData(Kind.PIE, title, m.map { label(it.first) }, m.map { it.second }, colors = m.map { color(it.first) })
        }
    }
}

/** Series colours: the accent first, then a fixed set that stays apart in lightness too. */
fun chartColors(): List<Color> = listOf(Look.acc, Color(0xFFE5484D), Color(0xFF2EB872), Color(0xFFF59E0B), Color(0xFF8B5CF6), Color(0xFF06B6D4), Color(0xFF94A3B8))

private fun short(v: Double): String = when {
    v >= 1_00_00_000 -> String.format("%.1fCr", v / 1_00_00_000)
    v >= 1_00_000 -> String.format("%.1fL", v / 1_00_000)
    v >= 1000 -> String.format("%.1fk", v / 1000)
    v % 1.0 == 0.0 -> v.toLong().toString()
    else -> String.format("%.1f", v)
}

/** Grows from zero when the data changes. */
@Composable
private fun grow(key: Any): Float {
    val p = remember(key) { Animatable(if (Look.calm) 1f else 0f) }
    LaunchedEffect(key) { p.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    return p.value
}

@Composable
fun ChartCard(ch: ChartData, modifier: Modifier = Modifier, delayMs: Int = 0, height: Int = 200, selected: Int = -1, onPick: ((Int) -> Unit)? = null) {
    GlassCard(modifier.enter(delayMs)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ch.title, Modifier.weight(1f), fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 14.sp)
                ch.names?.let { (a, b) -> Legend(a, chartColors()[0]); Spacer(Modifier.width(10.dp)); Legend(b, chartColors()[1]) }
            }
            Spacer(Modifier.height(10.dp))
            if (!ch.usable) Box(Modifier.fillMaxWidth().height(height.dp), contentAlignment = Alignment.Center) { Text("Nothing to show yet", color = Look.soft, fontSize = 13.sp) }
            else when (ch.kind) {
                ChartData.Kind.PIE -> Pie(ch, height)
                ChartData.Kind.BAR -> Bars(ch, height, selected, onPick)
                ChartData.Kind.LINE -> Lines(ch, height)
            }
        }
    }
}

@Composable
private fun Legend(name: String, c: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(5.dp)); Text(name, fontSize = 11.sp, color = Look.soft)
    }
}

@Composable
private fun Bars(ch: ChartData, height: Int, selected: Int, onPick: ((Int) -> Unit)?) {
    val p = grow(ch.values + (ch.values2 ?: emptyList()))
    val max = (ch.values + (ch.values2 ?: emptyList())).maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val cols = chartColors(); val two = ch.values2 != null
    val selBg = Look.accTint
    Row(Modifier.fillMaxWidth().height(height.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        ch.labels.forEachIndexed { i, label ->
            Column(Modifier.weight(1f).fillMaxHeight().clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                .background(if (i == selected) selBg else Color.Transparent)
                .then(if (onPick != null) Modifier.androidxClick { onPick(i) } else Modifier).padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Text(short(ch.values[i]), fontSize = 10.sp, color = Look.soft, maxLines = 1)
                Canvas(Modifier.weight(1f).fillMaxWidth(0.8f)) {
                    val n = if (two) 2 else 1; val gap = 4f; val bw = (size.width - gap * (n - 1)) / n
                    listOfNotNull(ch.values[i], ch.values2?.getOrNull(i)).forEachIndexed { s, v ->
                        val h = (v / max * size.height * p).toFloat()
                        drawRoundRect(cols[s], Offset(s * (bw + gap), size.height - h), Size(bw, h), CornerRadius(6f, 6f))
                    }
                }
                Text(label, fontSize = 11.sp, color = if (i == selected) Look.accText else Look.soft, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Lines(ch: ChartData, height: Int) {
    val p = grow(ch.values + (ch.values2 ?: emptyList()))
    val all = ch.values + (ch.values2 ?: emptyList())
    val lo = minOf(0.0, all.minOrNull() ?: 0.0)
    val max = ((all.maxOrNull() ?: 0.0) - lo).takeIf { it > 0 } ?: 1.0
    val cols = chartColors(); val grid = Look.line
    Column {
        Canvas(Modifier.fillMaxWidth().height((height - 20).dp)) {
            for (g in 0..3) { val y = size.height * g / 3f; drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f) }
            listOfNotNull(ch.values, ch.values2).forEachIndexed { s, vals ->
                if (vals.size < 2) return@forEachIndexed
                val step = size.width / (vals.size - 1)
                val path = Path()
                val shown = (vals.size - 1) * p
                vals.forEachIndexed { i, v ->
                    if (i > shown + 1) return@forEachIndexed
                    val x = i * step; val y = size.height - ((v - lo) / max * size.height).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, cols[s], style = Stroke(width = 3.5f, cap = StrokeCap.Round))
                vals.forEachIndexed { i, v -> if (i <= shown) drawCircle(cols[s], 4.5f, Offset(i * step, size.height - ((v - lo) / max * size.height).toFloat())) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            val every = (ch.labels.size / 8).coerceAtLeast(1)
            ch.labels.forEachIndexed { i, l -> Text(if (i % every == 0) l else "", Modifier.weight(1f), fontSize = 10.sp, color = Look.soft, maxLines = 1) }
        }
    }
}

@Composable
private fun Pie(ch: ChartData, height: Int) {
    val p = grow(ch.values)
    val total = ch.values.sum().takeIf { it > 0 } ?: 1.0
    val cols = ch.colors?.map { Color(it) } ?: chartColors()
    Row(Modifier.fillMaxWidth().height(height.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size((height - 20).dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                var start = -90f
                val stroke = size.minDimension * 0.22f
                ch.values.forEachIndexed { i, v ->
                    val sweep = (v / total * 360f * p).toFloat()
                    drawArc(cols[i % cols.size], start, (sweep - 1.5f).coerceAtLeast(0f), false,
                        topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke), style = Stroke(stroke))
                    start += sweep
                }
            }
            Text(short(ch.values.sum()), fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 15.sp)
        }
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            ch.labels.forEachIndexed { i, l ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(cols[i % cols.size])); Spacer(Modifier.width(6.dp))
                    Text("$l — ${short(ch.values[i])} (${Math.round(ch.values[i] / total * 100)}%)", fontSize = 12.sp, color = Look.ink, maxLines = 1)
                }
            }
        }
    }
}

/** A plain click without the ripple (the springy look is enough). */
fun Modifier.androidxClick(onClick: () -> Unit): Modifier =
    this.clickable(interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(), indication = null, onClick = onClick)
