package com.jondhale.iteam

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Paid chat themes — same 12 scenes, IDs and prices as the iPhone (PaidThemes.swift). Buy once, yours forever. */
enum class ThemeTier(val title: String, val price: String) {
    SIMPLE("Simple", "₹49"), PREMIUM("Premium", "₹99"), DIAMOND("Diamond", "₹499"), SIGNATURE("Signature (new)", "₹300");
    val luxury get() = this != SIMPLE
}

object PaidThemes {
    private fun t(id: Int, name: String, sky: Long, slug: String, tier: ThemeTier) =
        RewardTheme(id, name, Int.MAX_VALUE, sky, listOf("lux$slug"), tier, slug)
    val all = listOf(
        t(101, "Moonlit Lake", 0xFF46598F, "moonlake", ThemeTier.SIMPLE),
        t(102, "Marine Drive Night", 0xFF0E1440, "marinedrive", ThemeTier.SIMPLE),
        t(103, "Tea Garden Hills", 0xFFE3F5D8, "teagarden", ThemeTier.SIMPLE),
        t(104, "Origami Cranes", 0xFFFAF0EB, "origami", ThemeTier.SIMPLE),
        t(105, "Black Marble & Gold", 0xFF0A0A0C, "marble", ThemeTier.PREMIUM),
        t(106, "Private Jet Sunset", 0xFF2A1E17, "jetsunset", ThemeTier.PREMIUM),
        t(107, "Champagne Toast", 0xFF261A0C, "champagne", ThemeTier.PREMIUM),
        t(108, "Midnight Yacht", 0xFF060A1C, "yacht", ThemeTier.PREMIUM),
        t(109, "Emerald Baguette", 0xFF0A3A2C, "emerald", ThemeTier.DIAMOND),
        t(110, "Diamond Solitaire", 0xFF19203A, "diamond", ThemeTier.DIAMOND),
        t(111, "Ruby Heart", 0xFF32050F, "ruby", ThemeTier.DIAMOND),
        t(112, "24K Gold Bars", 0xFF46320A, "goldbars", ThemeTier.DIAMOND),
    ) + SceneSpecs.boxes.mapIndexed { i, b -> t(201 + i, b.name, 0xFF000000 or SceneSpecs.first(b.layers, 1), b.slug, ThemeTier.SIGNATURE) }
    fun productID(th: RewardTheme) = th.slug?.let { "com.jondhale.iteam.theme.$it" }
    /** Bought themes (Google Play Billing comes with the Play release; until then owner, family & friends). */
    /** Selling is off for now: all 12 are free for everyone (same as iPhone's ThemeSale.on = false). */
    const val selling = false
    fun owns(store: Store, th: RewardTheme): Boolean =
        // Not on sale yet: "Coming soon" for everyone except the owner's people.
        Rewards.allUnlocked(store) || OfferTrial.on(store, th.slug) || (selling && store.pref("theme.owned", "").split(',').contains(th.slug))
    val gold = listOf(0xFFB8862B, 0xFFF5D78C, 0xFFC99A3E, 0xFFFFF0B8, 0xFFB8862B).map { Color(it) }
}

private class Rand(var s: Long) {
    fun next(): Double { s = s * 6364136223846793005L + 1442695040888963407L; return ((s ushr 33) % 10_000).toDouble() / 10_000 }
}

fun DrawScope.paintLux(name: String, w: Double, h: Double, t: Double) {
    val k = h / 100
    fun f(x: Double) = x.toFloat()
    fun c(hex: Long, a: Double = 1.0) = Color(0xFF000000 or hex).copy(alpha = a.toFloat().coerceIn(0f, 1f))
    fun dot(x: Double, y: Double, r: Double, col: Color) = drawCircle(col, f(r), Offset(f(x), f(y)))
    fun rect(x: Double, y: Double, ww: Double, hh: Double, col: Color) = drawRect(col, Offset(f(x), f(y)), Size(f(ww), f(hh)))
    fun poly(vararg p: Pair<Double, Double>) = Path().apply { moveTo(f(p[0].first), f(p[0].second)); p.drop(1).forEach { lineTo(f(it.first), f(it.second)) }; close() }
    fun vgrad(a: Long, b: Long) = drawRect(Brush.verticalGradient(listOf(c(a), c(b)), 0f, f(h)), Offset.Zero, Size(f(w), f(h)))
    fun glow(x: Double, y: Double, r: Double, col: Long, a: Double) =
        drawCircle(Brush.radialGradient(listOf(c(col, a), c(col, 0.0)), Offset(f(x), f(y)), f(r)), f(r), Offset(f(x), f(y)))
    fun sparkle(x: Double, y: Double, r: Double, a: Double) = drawPath(poly(x to y - r, x + r * .22 to y - r * .22, x + r to y, x + r * .22 to y + r * .22,
        x to y + r, x - r * .22 to y + r * .22, x - r to y, x - r * .22 to y - r * .22), Color.White.copy(alpha = f(a).coerceIn(0f, 1f)))
    fun sparkles() { for (i in 0 until 9) {
        sparkle(w * (0.52 + ((i * 41) % 46) / 100.0), h * (0.1 + ((i * 29) % 80) / 100.0), (3 + (i % 3) * 1.5) * k, max(0.0, sin(t * 2.2 + i * 1.7))) } }
    val cx = w * 0.8; val cy = h * 0.5
    when (name) {
        "moonlake" -> {
            vgrad(0x46598F, 0x9DB0D8); val mx = w * 0.8; val my = h * 0.3
            glow(mx, my, 34 * k, 0xFFFFF0, 0.45); dot(mx, my, 11 * k, c(0xFAFAEB))
            drawPath(poly(w * .3 to h * .74, w * .55 to h * .36, w * .75 to h * .74), c(0x283768))
            drawPath(poly(w * .6 to h * .74, w * .8 to h * .48, w * 1.02 to h * .74), c(0x37467E))
            rect(0.0, h * .74, w, h * .26, c(0x34497E))
            for (i in 0 until 5) { val half = (9 - i) * k * (1 + .25 * sin(t * 1.5 + i)); rect(mx - half, h * (.79 + i * .04), half * 2, 1.6 * k, c(0xF0F0E1, .8 - i * .12)) }
        }
        "marinedrive" -> {
            vgrad(0x0E1440, 0x2A2C6E)
            for (i in 0 until 10) dot(w * (.3 + ((i * 37) % 70) / 100.0), h * (.08 + ((i * 17) % 30) / 100.0), 1.1 * k, Color.White.copy(alpha = f(.3 + .7 * max(0.0, sin(t * 1.5 + i)))))
            glow(w * .72, h * .6, 40 * k, 0xFFC85A, .22)
            for (i in 0 until 44) { val s = i / 43.0; dot(w * (.32 + .68 * s), h * .8 - h * .3 * sin(s * PI * .92), 1.7 * k, c(0xFFDC78, .65 + .35 * sin(t * 3 + i * .7))) }
            rect(0.0, h * .84, w, h * .16, c(0x141E4A))
            for (i in 0 until 14) rect(w * (.32 + i * .05) + sin(t + i) * 2 * k, h * .9, 8 * k, 1.4 * k, c(0xFFD278, .6))
        }
        "teagarden" -> {
            vgrad(0xE3F5D8, 0xBFE3AE); dot(w * .85, h * .2, 10 * k, c(0xFFF6D2))
            listOf(0x78B464L, 0x5AA050L, 0x3C823CL).forEachIndexed { j, col ->
                val top = h * (.45 + j * .16)
                drawPath(Path().apply { moveTo(0f, f(h)); lineTo(0f, f(top + 18 * k)); quadraticTo(f(w * (.45 + j * .15)), f(top - 22 * k), f(w), f(top + 8 * k)); lineTo(f(w), f(h)); close() }, c(col))
                var x = w * .3 + j * 9 * k
                while (x < w) { drawArc(c(0x2D6E2D, .7), 180f, 180f, false, Offset(f(x - 5 * k), f(top + 9 * k)), Size(f(10 * k), f(10 * k)), style = Stroke(f(1.2 * k))); x += 13 * k }
            }
        }
        "origami" -> {
            vgrad(0xFAF0EB, 0xF2DCE6)
            listOf(Triple(.66 to .42, 1.0, 0xEB5A6EL), Triple(.86 to .66, .7, 0x5A8CDCL), Triple(.82 to .22, .5, 0xFAAA3CL)).forEachIndexed { i, (pos, s, col) ->
                val x = w * pos.first; val y = h * pos.second + sin(t * 1.4 + i) * 3 * k; val z = 30 * k * s
                drawPath(poly(x - z * 1.6 to y, x to y - z, x + z * 1.8 to y - z * .25, x to y + z * .5), c(col))
                drawPath(poly(x to y - z, x + z * .5 to y + z * .12, x to y + z * .5), Color.Black.copy(alpha = .18f))
            }
        }
        "marble" -> {
            vgrad(0x0A0A0C, 0x18181C)
            listOf(Triple(0x5A5A5FL, 4.0, 9), Triple(0xC8C8CDL, 1.2, 8), Triple(0xE6BE6EL, 1.8, 6), Triple(0xFFE196L, .8, 5)).forEachIndexed { layer, (col, wd, n) ->
                val r = Rand(11L + layer)
                repeat(n) {
                    var x = -.1 * w + r.next() * w * .6; var y = r.next() * h; var ang = r.next() - .55
                    val p = Path().apply { moveTo(f(x), f(y)) }
                    repeat(40) { ang += (r.next() - .5) * .7; x += 9 * k * cos(ang) * (if (w / h > 3) 1.6 else 1.0); y += 9 * k * sin(ang); p.lineTo(f(x), f(y)) }
                    drawPath(p, c(col, if (layer == 0) .5 else .85), style = Stroke(f(wd * k)))
                }
            }
            val sx = (t * .25) % 1.6 - .3
            drawRect(Brush.linearGradient(listOf(Color.Transparent, c(0xFFE6A0, .18), Color.Transparent), Offset(f(w * (sx - .15)), 0f), Offset(f(w * (sx + .15)), f(h))), Offset.Zero, Size(f(w), f(h)))
        }
        "jetsunset" -> {
            vgrad(0x2A1E17, 0x0E0A08)
            var x = 0.0; while (x < w) { rect(x, 0.0, 1.0, h, c(0x3A2A20, .35)); x += 4 * k }
            var sx = 0.0; while (sx < w) { dot(sx, h * .86, .9 * k, c(0xC8A050, .8)); sx += 10 * k }
            val ww = 52 * k; val wh = 78 * k
            glow(cx, cy, 70 * k, 0xFF9640, .4)
            drawRoundRect(Brush.linearGradient(PaidThemes.gold, Offset(f(cx - ww), 0f), Offset(f(cx + ww), f(h))), Offset(f(cx - ww / 2 - 7 * k), f(cy - wh / 2 - 7 * k)), Size(f(ww + 14 * k), f(wh + 14 * k)), CornerRadius(f((ww + 14 * k) / 2)))
            drawRoundRect(c(0x281E19), Offset(f(cx - ww / 2 - 3 * k), f(cy - wh / 2 - 3 * k)), Size(f(ww + 6 * k), f(wh + 6 * k)), CornerRadius(f((ww + 6 * k) / 2)))
            val win = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(f(cx - ww / 2), f(cy - wh / 2), f(cx + ww / 2), f(cy + wh / 2), CornerRadius(f(ww / 2)))) }
            clipPath(win) {
                drawRect(Brush.verticalGradient(listOf(c(0xFF8C46), c(0xFFC88C)), f(cy - wh / 2), f(cy + wh / 2)), Offset(f(cx - ww / 2), f(cy - wh / 2)), Size(f(ww), f(wh)))
                dot(cx + 8 * k, cy + 8 * k, 9 * k, c(0xFFF0C8))
                for (i in 0 until 7) { val dx = (t * 4 * k + i * 17 * k) % (ww + 40 * k) - 20 * k
                    drawOval(c(0xFFE1BE, .9), Offset(f(cx - ww / 2 + dx), f(cy + wh * (.12 + (i % 3) * .1))), Size(f(26 * k), f(10 * k))) }
            }
        }
        "champagne" -> {
            vgrad(0x261A0C, 0x080604)
            for (i in 0 until 14) glow(w * ((i * 53) % 100) / 100.0 + sin(t * .3 + i) * 4 * k, h * ((i * 31) % 100) / 100.0, (6 + (i % 4) * 3) * k, 0xFFC86E, .25 + .15 * sin(t + i))
            listOf(0 to -0.12, 1 to 0.12).forEach { (j, tilt) ->
                val bx = w * (if (j == 0) .72 else .84); val top = h * .12
                rotate(Math.toDegrees(tilt).toFloat(), Offset(f(bx), f(h * .9))) {
                    drawPath(poly(bx - 9 * k to top, bx + 9 * k to top, bx + 7 * k to top + 42 * k, bx - 7 * k to top + 42 * k), Brush.verticalGradient(listOf(c(0xFFF0C8, .75), c(0xF0B450, .85)), f(top), f(top + 42 * k)))
                    rect(bx - .9 * k, top + 42 * k, 1.8 * k, 28 * k, c(0xF0E6D2, .85))
                    drawOval(c(0xF0E6D2, .85), Offset(f(bx - 9 * k), f(top + 69 * k)), Size(f(18 * k), f(4 * k)))
                    for (b in 0 until 6) { val rise = (t * 12 * k + b * 7 * k) % (38 * k); dot(bx - 4 * k + ((b * 3) % 8) * k, top + 40 * k - rise, .9 * k, Color.White.copy(alpha = .9f)) }
                }
            }
        }
        "yacht" -> {
            vgrad(0x060A1C, 0x0E1838)
            for (i in 0 until 16) dot(w * ((i * 61) % 100) / 100.0, h * ((i * 37) % 60) / 100.0, .8 * k, Color.White.copy(alpha = f(.4 + .6 * max(0.0, sin(t * 1.3 + i)))))
            val mx = w * .9; val my = h * .22
            glow(mx, my, 26 * k, 0xFFF0C8, .5); dot(mx, my, 7 * k, c(0xFFF8E1))
            rect(0.0, h * .72, w, h * .28, c(0x050C1E))
            for (i in 0 until 6) { val half = (14 - i * 2) * k + sin(t * 2 + i) * 2 * k; rect(mx - half, h * (.76 + i * .04), half * 2, 1.4 * k, c(0xDCC896, .7)) }
            val yx = w * .66; val yy = h * .7 + sin(t * 1.2) * 1.5 * k
            drawPath(poly(yx - 46 * k to yy, yx + 46 * k to yy, yx + 36 * k to yy + 10 * k, yx - 38 * k to yy + 10 * k), c(0xEBEBF0))
            rect(yx - 46 * k, yy - k, 92 * k, 1.6 * k, c(0xC8AA64))
            drawPath(poly(yx - 30 * k to yy, yx + 28 * k to yy, yx + 20 * k to yy - 10 * k, yx - 24 * k to yy - 10 * k), c(0xE1E1E8))
            drawPath(poly(yx - 16 * k to yy - 10 * k, yx + 14 * k to yy - 10 * k, yx + 9 * k to yy - 18 * k, yx - 12 * k to yy - 18 * k), c(0xD7D7E1))
            for (i in 0 until 7) rect(yx - 26 * k + i * 7.5 * k, yy - 7 * k, 4 * k, 3 * k, c(0xFFC86E, .75 + .25 * sin(t * 3 + i)))
            glow(yx, yy + 6 * k, 30 * k, 0xFFBE5A, .2)
        }
        "emerald" -> {
            vgrad(0x0A3A2C, 0x041A14); glow(cx, cy, 60 * k, 0x28DC8C, .45)
            for (i in 0 until 12) { val a = i * PI / 6 + t * .15; drawLine(c(0x3CC88C, .35), Offset(f(cx), f(cy)), Offset(f(cx + cos(a) * 70 * k), f(cy + sin(a) * 70 * k)), f(.8 * k)) }
            val gw = 34 * k; val gh = 44 * k; val o = gw * .22
            val outer = listOf(cx - gw / 2 + o to cy - gh / 2, cx + gw / 2 - o to cy - gh / 2, cx + gw / 2 to cy - gh / 2 + o, cx + gw / 2 to cy + gh / 2 - o,
                cx + gw / 2 - o to cy + gh / 2, cx - gw / 2 + o to cy + gh / 2, cx - gw / 2 to cy + gh / 2 - o, cx - gw / 2 to cy - gh / 2 + o)
            drawPath(poly(*outer.toTypedArray()), c(0x0A6E3C))
            val inner = outer.map { (cx + (it.first - cx) * .55) to (cy + (it.second - cy) * .55) }
            for (i in 0 until 8) drawPath(poly(outer[i], outer[(i + 1) % 8], inner[(i + 1) % 8], inner[i]), c(if (i % 2 == 0) 0x78F0B4 else 0x1EAA64))
            drawPath(poly(*inner.toTypedArray()), c(0x1EAA64)); drawPath(poly(*inner.toTypedArray()), c(0xB4FFDC, .8), style = Stroke(f(.8 * k)))
            sparkles()
        }
        "diamond" -> {
            vgrad(0x19203A, 0x0A0C19); glow(cx, cy, 55 * k, 0xB4DCFF, .5)
            val top = cy - 18 * k
            drawPath(poly(cx - 26 * k to top + 10 * k, cx - 14 * k to top, cx + 14 * k to top, cx + 26 * k to top + 10 * k), c(0xD2EBFF))
            drawPath(poly(cx - 26 * k to top + 10 * k, cx + 26 * k to top + 10 * k, cx to top + 46 * k), c(0x96C8F5))
            for (x in listOf(-14.0, -5.0, 5.0, 14.0)) drawLine(Color.White.copy(alpha = .7f), Offset(f(cx + x * k), f(top)), Offset(f(cx), f(top + 46 * k)), f(.6 * k))
            drawLine(Color.White, Offset(f(cx - 26 * k), f(top + 10 * k)), Offset(f(cx + 26 * k), f(top + 10 * k)), f(k))
            glow(cx - 8 * k, top + 6 * k, 10 * k, 0xFFFFFF, max(0.0, sin(t * 1.4)) * .9)
            sparkles()
        }
        "ruby" -> {
            vgrad(0x32050F, 0x190008); glow(cx, cy, 55 * k, 0xFF2850, .45)
            val r = 26 * k * (1 + .03 * sin(t * 2)); val x = cx; val y = cy + 4 * k
            drawPath(Path().apply {
                moveTo(f(x), f(y + r))
                cubicTo(f(x - r * .6), f(y + r * .6), f(x - r), f(y + r * .2), f(x - r), f(y - r * .3))
                cubicTo(f(x - r), f(y - r * .95), f(x), f(y - r * .95), f(x), f(y - r * .4))
                cubicTo(f(x), f(y - r * .95), f(x + r), f(y - r * .95), f(x + r), f(y - r * .3))
                cubicTo(f(x + r), f(y + r * .2), f(x + r * .6), f(y + r * .6), f(x), f(y + r)); close()
            }, c(0xC8143A))
            drawPath(poly(cx - r * .55 to cy - r * .35, cx to cy - r * .05, cx to cy + r), c(0xF04664))
            drawPath(poly(cx + r * .55 to cy - r * .35, cx to cy - r * .05, cx + r * .6 to cy + r * .2), c(0xFF7890))
            drawPath(poly(cx - r * .85 to cy - r * .05, cx - r * .55 to cy - r * .35, cx - r * .3 to cy + r * .4), c(0x8C0A28))
            sparkles()
        }
        "goldbars" -> {
            vgrad(0x46320A, 0x1E1605); glow(cx, cy, 60 * k, 0xFFC83C, .4)
            val paint = android.graphics.Paint().apply { color = 0xFF8C5A0A.toInt(); textSize = f(6 * k); textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true; isAntiAlias = true }
            for ((dx, dy) in listOf(-13.0 to 10.0, 13.0 to 10.0, 0.0 to -8.0)) {
                val x = cx + dx * k; val y = cy + dy * k; val bw = 24 * k; val bh = 13 * k
                drawPath(poly(x - bw / 2 to y, x + bw / 2 to y, x + bw / 2 - 4 * k to y + bh, x - bw / 2 + 4 * k to y + bh), Brush.linearGradient(PaidThemes.gold, Offset(f(x - bw / 2), f(y)), Offset(f(x + bw / 2), f(y + bh))))
                drawPath(poly(x - bw / 2 to y, x + bw / 2 to y, x + bw / 2 - 3 * k to y - 4 * k, x - bw / 2 + 3 * k to y - 4 * k), c(0xFFEB9B))
                drawContext.canvas.nativeCanvas.drawText("24K", f(x), f(y + bh / 2 + 2 * k), paint)
            }
            sparkles()
        }
    }
}
