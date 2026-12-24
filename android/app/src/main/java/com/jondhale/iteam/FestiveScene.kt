package com.jondhale.iteam

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.PI
import kotlin.math.roundToInt

// Christmas and New Year Home theme: the drawing, shared by Android and the PC.
// WRITTEN BY tools/festive/gen.py from tools/festive/scene.js — change it there.

@Suppress("UNUSED_VARIABLE", "UNUSED_PARAMETER", "MemberVisibilityCanBePrivate")
class FestivePainter(private val ds: DrawScope, private val tm: TextMeasurer, private val msg: List<String> = emptyList(),
                     private val cnt: String = "", private val yr: String = "", private val ten: String = "") {
    private fun sn(v: Double) = kotlin.math.sin(v)
    private fun cs(v: Double) = kotlin.math.cos(v)
    private fun fl(v: Double) = kotlin.math.floor(v)
    private fun ab(v: Double) = if (v < 0) -v else v
    private fun mn(a: Double, b: Double) = if (a < b) a else b
    private fun mx(a: Double, b: Double) = if (a > b) a else b
    private fun D(i: Int) = i.toDouble()
    private fun P(vararg v: Double) = v
    private fun mod(a: Double, b: Double): Double { val r = a % b; return if (r < 0) r + b else r }
    private fun rndd(v: Double): Double { val q = sn(v * 12.9898 + 78.233) * 43758.5453; return q - fl(q) }
    private fun rnd(i: Int) = rndd(i.toDouble())
    private fun pal(i: Int) = PAL[i % 6]
    private fun pal2(i: Int) = PAL2[i % 4]
    private fun mixc(a: Int, b: Int, f0: Double): Int {
        val f = mx(0.0, mn(1.0, f0))
        fun one(k: Int): Int { val x = ((a shr k) and 255).toDouble(); val y = ((b shr k) and 255).toDouble(); return (x + (y - x) * f).roundToInt() shl k }
        return one(16) or one(8) or one(0)
    }
    private fun col(c: Int, a: Double) = Color((c shr 16) and 255, (c shr 8) and 255, c and 255, (mx(0.0, mn(1.0, a)) * 255).roundToInt())
    private fun o(x: Double, y: Double) = Offset(x.toFloat(), y.toFloat())
    private fun z(w: Double, h: Double) = Size(w.toFloat(), h.toFloat())
    private fun oval(c: Int, a: Double, x: Double, y: Double, rx: Double, ry: Double) = ds.drawOval(col(c, a), o(x - rx, y - ry), z(mx(0.0, rx) * 2, mx(0.0, ry) * 2))
    private fun ring(c: Int, a: Double, x: Double, y: Double, rx: Double, ry: Double, lw: Double) = ds.drawOval(col(c, a), o(x - rx, y - ry), z(rx * 2, ry * 2), style = Stroke(lw.toFloat()))
    private fun dome(c: Int, a: Double, x: Double, y: Double, rx: Double, ry: Double) {
        val p = Path(); p.moveTo((x - rx).toFloat(), y.toFloat())
        p.cubicTo((x - rx).toFloat(), (y - ry * 1.333).toFloat(), (x + rx).toFloat(), (y - ry * 1.333).toFloat(), (x + rx).toFloat(), y.toFloat())
        p.close(); ds.drawPath(p, col(c, a))
    }
    private fun rect(c: Int, a: Double, x: Double, y: Double, w: Double, h: Double) = ds.drawRect(col(c, a), o(if (w < 0) x + w else x, if (h < 0) y + h else y), z(ab(w), ab(h)))
    private fun rrect(c: Int, a: Double, x: Double, y: Double, w: Double, h: Double, r: Double) = ds.drawRoundRect(col(c, a), o(x, y), z(w, h), CornerRadius(r.toFloat()))
    private fun poly(c: Int, a: Double, p: DoubleArray) {
        val q = Path(); q.moveTo(p[0].toFloat(), p[1].toFloat()); var i = 2
        while (i + 1 < p.size) { q.lineTo(p[i].toFloat(), p[i + 1].toFloat()); i += 2 }
        q.close(); ds.drawPath(q, col(c, a))
    }
    private fun tri(c: Int, a: Double, vararg p: Double) = poly(c, a, p)
    private fun quad(c: Int, a: Double, vararg p: Double) = poly(c, a, p)
    private fun line(c: Int, a: Double, x1: Double, y1: Double, x2: Double, y2: Double, lw: Double) = ds.drawLine(col(c, a), o(x1, y1), o(x2, y2), lw.toFloat(), StrokeCap.Round)
    private fun arcline(c: Int, a: Double, x1: Double, y1: Double, x: Double, y: Double, x2: Double, y2: Double, lw: Double) {
        val p = Path(); p.moveTo(x1.toFloat(), y1.toFloat()); p.quadraticBezierTo(x.toFloat(), y.toFloat(), x2.toFloat(), y2.toFloat())
        ds.drawPath(p, col(c, a), style = Stroke(lw.toFloat(), cap = StrokeCap.Round))
    }
    private fun glow(c: Int, a: Double, x: Double, y: Double, r: Double) {
        if (r <= 0.0 || a <= 0.01) return
        ds.drawCircle(Brush.radialGradient(listOf(col(c, a), col(c, 0.0)), o(x, y), r.toFloat()), r.toFloat(), o(x, y))
    }
    private fun grad3(c1: Int, c2: Int, c3: Int, x: Double, y: Double, w: Double, h: Double) =
        ds.drawRect(Brush.verticalGradient(listOf(col(c1, 1.0), col(c2, 1.0), col(c3, 1.0)), y.toFloat(), (y + h).toFloat()), o(x, y), z(w, h))
    private fun vfade(c: Int, a: Double, x: Double, y: Double, w: Double, h: Double) =
        ds.drawRect(Brush.verticalGradient(0f to col(c, 0.0), 0.7f to col(c, a), 1f to col(c, 0.0), startY = y.toFloat(), endY = (y + h).toFloat()), o(x, y), z(w, h))
    private fun starN(n: Int, k: Double, c: Int, a: Double, x: Double, y: Double, r: Double, rot: Double) {
        if (a <= 0.01) return
        val p = DoubleArray(n * 4)
        for (i in 0 until n * 2) { val q = if (i % 2 == 1) r * k else r; val b = rot - PI / 2 + i * PI / n; p[i * 2] = x + cs(b) * q; p[i * 2 + 1] = y + sn(b) * q }
        poly(c, a, p)
    }
    private fun star4(c: Int, a: Double, x: Double, y: Double, r: Double) = starN(4, 0.22, c, a, x, y, r, 0.0)
    private fun star5(c: Int, a: Double, x: Double, y: Double, r: Double, rot: Double) = starN(5, 0.45, c, a, x, y, r, rot)
    private fun hillY(w: Double, y: Double, amp: Double, f: Double, ph: Double, x: Double): Double { val q = x / w * 2 * PI * f; return y + amp * sn(q + ph) + amp * 0.4 * sn(q * 2.3 + ph * 1.7) }
    private fun hill(c: Int, a: Double, w: Double, h: Double, y: Double, amp: Double, f: Double, ph: Double) {
        val p = Path(); p.moveTo(0f, h.toFloat())
        for (i in 0..40) { val x = w * i / 40; p.lineTo(x.toFloat(), hillY(w, y, amp, f, ph, x).toFloat()) }
        p.lineTo(w.toFloat(), h.toFloat()); p.close(); ds.drawPath(p, col(c, a))
    }
    private fun at(x: Double, y: Double, sx: Double, sy: Double, r: Double) {
        ds.drawContext.canvas.save()
        ds.drawContext.transform.translate(x.toFloat(), y.toFloat())
        ds.drawContext.transform.rotate(Math.toDegrees(r).toFloat(), Offset.Zero)
        ds.drawContext.transform.scale(sx.toFloat(), sy.toFloat(), Offset.Zero)
    }
    private fun end() = ds.drawContext.canvas.restore()
    private fun lay(s: String, size: Double): TextLayoutResult = tm.measure(s, TextStyle(fontSize = with(ds) { size.toFloat().toSp() }, fontWeight = FontWeight.ExtraBold), softWrap = false, maxLines = 1)
    private fun label(s: String, c: Int, a: Double, x: Double, y: Double, size: Double) {
        val l = lay(s, size); ds.drawText(l, col(c, a), o(x - l.size.width / 2.0, y - l.size.height / 2.0))
    }
    private fun words() = msg.size
    private fun word(i: Int) = msg[i]
    private fun wordw(i: Int, size: Double) = lay(msg[i], size).size.width.toDouble()
    private fun count() = cnt
    private fun yearText() = yr
    private fun lastTen() = ten

    // Christmas and New Year Home theme: the one source of the drawing. gen.py turns it into Swift and Kotlin; preview.js draws it here.
    // Rules that keep it convertible: numbers passed as decimals, `const`/`let`, plain for loops, no ternaries, no arrays but P(…).
    // Parameters: c… = colour, i/n = whole number, txt = text, the rest are decimals. "//:D" / "//:C" after a function = what it returns.

    fun nightness(hour: Double): Double {
      if (hour < 5.5) { return 1.0 }
      if (hour < 7.5) { return 1.0 - (hour - 5.5) / 2.0 }
      if (hour < 17.0) { return 0.0 }
      if (hour < 19.0) { return (hour - 17.0) / 2.0 }
      return 1.0
    }

    fun duskness(hour: Double): Double {
      val a: Double = 1.0 - ab(hour - 6.6) / 1.4
      val b: Double = 1.0 - ab(hour - 17.9) / 1.4
      return mx(0.0, mx(a, b))
    }

    fun flake(x: Double, y: Double, r: Double, al: Double) {
      oval(0xFFFFFF, al, x, y, r, r)
    }

    fun gift(x: Double, y: Double, s: Double, ang: Double, c1: Int, c2: Int) {
      at(x, y, s, s, ang)
      rrect(c1, 1.0, -8.0, -7.0, 16.0, 14.0, 1.5)
      rect(0x000000, 0.10, 3.5, -7.0, 4.5, 14.0)
      rect(c2, 1.0, -1.8, -7.0, 3.6, 14.0)
      rect(c2, 1.0, -8.0, -1.6, 16.0, 3.2)
      rrect(c1, 1.0, -9.2, -9.5, 18.4, 4.6, 1.2)
      rect(c2, 1.0, -1.8, -9.5, 3.6, 4.6)
      ring(c2, 1.0, -3.6, -12.0, 3.4, 2.4, 1.6)
      ring(c2, 1.0, 3.6, -12.0, 3.4, 2.4, 1.6)
      end()
    }

    fun deer(x: Double, y: Double, s: Double, t: Double, ph: Double) {
      at(x, y, s, s, 0.05 * sn(t * 6.0 + ph))
      val k: Double = 5.0 * sn(t * 9.0 + ph)
      line(0x7A4A25, 1.0, -9.0, 4.0, -13.0 - k, 15.0, 2.4)
      line(0x7A4A25, 1.0, -7.0, 4.0, -5.0 + k, 15.0, 2.4)
      line(0x7A4A25, 1.0, 7.0, 4.0, 13.0 + k, 13.0, 2.4)
      line(0x7A4A25, 1.0, 5.0, 4.0, 7.0 - k, 15.0, 2.4)
      oval(0x9A6233, 1.0, 0.0, 0.0, 12.5, 6.2)
      oval(0xC99A6B, 0.8, -2.0, 3.0, 8.0, 2.6)
      oval(0xF6E7D2, 1.0, -12.5, -2.5, 2.6, 2.0)
      poly(0x9A6233, 1.0, P(7.0, -4.0, 13.0, -13.0, 17.0, -10.0, 12.0, 3.0))
      oval(0x9A6233, 1.0, 16.5, -12.5, 5.4, 3.6)
      oval(0xE8322E, 1.0, 21.6, -12.0, 1.7, 1.6)
      oval(0x1E130B, 1.0, 17.5, -13.6, 0.9, 0.9)
      line(0x5B3517, 1.0, 14.0, -15.0, 11.0, -23.0, 1.3)
      line(0x5B3517, 1.0, 12.4, -19.0, 8.0, -21.0, 1.2)
      line(0x5B3517, 1.0, 15.5, -15.5, 17.0, -24.0, 1.3)
      line(0x5B3517, 1.0, 16.2, -20.0, 20.0, -23.0, 1.2)
      line(0xD8262C, 1.0, 8.5, -6.0, 12.5, 1.0, 2.0)
      oval(0xFFD24A, 1.0, 11.0, 0.5, 1.5, 1.5)
      end()
    }

    fun sleigh(x: Double, y: Double, s: Double, t: Double) {
      at(x, y, s, s, -0.06 + 0.04 * sn(t * 1.7))
      // reins
      line(0x6B3A1A, 0.9, 20.0, -12.0, 62.0, -14.0, 1.0)
      line(0x6B3A1A, 0.9, 62.0, -14.0, 146.0, -18.0, 1.0)
      deer(58.0, -8.0, 1.0, t, 0.0)
      deer(97.0, -11.0, 1.0, t, 1.9)
      deer(136.0, -14.0, 1.0, t, 3.6)
      // sack of gifts
      oval(0x8A5A2B, 1.0, -21.0, -19.0, 13.0, 14.0)
      oval(0xA9713A, 0.8, -24.0, -22.0, 7.0, 9.0)
      gift(-25.0, -33.0, 0.62, -0.3, 0x2E9E5B, 0xFFE27A)
      gift(-14.0, -34.0, 0.58, 0.25, 0x3A7BE0, 0xFFFFFF)
      // Santa
      oval(0xD8262C, 1.0, 2.0, -17.0, 10.5, 12.0)
      rect(0x2A1A12, 1.0, -7.5, -14.0, 19.5, 3.2)
      rect(0xFFD24A, 1.0, 1.0, -14.6, 4.2, 4.4)
      val wave: Double = 5.0 * sn(t * 7.0)
      line(0xD8262C, 1.0, 9.0, -22.0, 17.0, -31.0 + wave, 5.4)
      line(0xFFFFFF, 1.0, 16.0, -30.0 + wave, 18.0, -32.0 + wave, 6.0)
      oval(0x2A1A12, 1.0, 19.5, -34.5 + wave, 3.2, 3.2)
      oval(0xF7CBA4, 1.0, 3.5, -33.0, 6.6, 6.6)
      oval(0xFFFFFF, 1.0, 4.0, -28.6, 7.4, 6.4)
      oval(0xF7CBA4, 1.0, 4.6, -34.2, 5.4, 3.6)
      oval(0xE9806E, 0.8, 8.0, -32.6, 1.7, 1.3)
      oval(0xE98A74, 1.0, 6.4, -33.0, 1.7, 1.4)
      oval(0x1E130B, 1.0, 3.4, -35.4, 0.9, 1.0)
      oval(0x1E130B, 1.0, 7.4, -35.4, 0.9, 1.0)
      poly(0xD8262C, 1.0, P(-3.5, -37.0, 10.0, -38.0, 3.0, -48.0, -9.0, -46.0))
      line(0xD8262C, 1.0, -2.0, -45.0, -12.0, -42.0, 4.6)
      oval(0xFFFFFF, 1.0, -13.0, -41.0, 3.0, 3.0)
      line(0xFFFFFF, 1.0, -3.0, -38.0, 10.0, -39.0, 4.4)
      // sleigh body
      poly(0xB5161C, 1.0, P(-40.0, -26.0, -34.0, -27.0, -30.0, -12.0, 10.0, -12.0, 19.0, -20.0, 26.0, -18.0, 22.0, 4.0, -30.0, 4.0, -38.0, -8.0))
      poly(0xE0373C, 1.0, P(-31.0, -10.0, 11.0, -10.0, 20.0, -16.0, 19.0, -5.0, -33.0, -5.0))
      line(0xFFD24A, 1.0, -39.0, -26.0, -30.0, -12.0, 2.2)
      line(0xFFD24A, 1.0, -30.0, -12.0, 10.0, -12.0, 2.2)
      line(0xFFD24A, 1.0, 10.0, -12.0, 25.0, -19.0, 2.2)
      line(0xFFD24A, 1.0, -20.0, 4.0, -20.0, 11.0, 1.8)
      line(0xFFD24A, 1.0, 12.0, 4.0, 12.0, 11.0, 1.8)
      line(0xFFD24A, 1.0, -36.0, 11.0, 28.0, 11.0, 2.4)
      arcline(0xFFD24A, 1.0, 28.0, 11.0, 39.0, 10.0, 36.0, 0.0, 2.4)
      end()
    }

    fun santaRun(w: Double, h: Double, t: Double, y: Double, s: Double) {
      val span: Double = w + 420.0 * s
      val every: Double = 21.0
      val go: Double = mod(t, every)
      // gifts that were thrown on the way, falling on small parachutes
      for (i in 0 until 7) {
        val born: Double = 2.0 + D(i) * 2.0
        val age: Double = go - born
        if (age > 0.0 && age < 9.0) {
          val gx: Double = -200.0 * s + span * born / 15.0 - 26.0 * s
          if (gx > -20.0 && gx < w + 20.0) {
            val gy: Double = y + 6.0 * sn(born * 1.1) + age * 34.0 * s
            val sway: Double = sn(age * 2.4 + D(i))
            val al: Double = mn(1.0, 9.0 - age)
            val px: Double = gx + sway * 9.0 * s
            val tall: Double = mn(1.0, age * 1.6)
            line(0xFFFFFF, 0.8 * al, px, gy - 10.0 * s, px - 11.0 * s * tall, gy - 25.0 * s, 0.8 * s)
            line(0xFFFFFF, 0.8 * al, px, gy - 10.0 * s, px + 11.0 * s * tall, gy - 25.0 * s, 0.8 * s)
            dome(pal(i + 2), al, px, gy - 24.0 * s, 13.0 * s * tall, 11.0 * s * tall)
            gift(px, gy, 1.0 * s, sway * 0.3, pal(i), 0xFFF3C4)
          }
        }
      }
      if (go < 15.0) {
        val x: Double = -200.0 * s + span * go / 15.0
        val yy: Double = y + 6.0 * sn(go * 1.1)
        // star dust behind the sleigh
        for (i in 0 until 26) {
          val f: Double = D(i) / 26.0
          val dx: Double = x - 44.0 * s - f * 190.0 * s
          val dy: Double = yy + 8.0 * s * sn(f * 9.0 - t * 2.0) + (rnd(i) - 0.5) * 22.0 * s
          val tw: Double = 0.5 + 0.5 * sn(t * 9.0 + D(i) * 2.1)
          star4(0xFFE9A0, (1.0 - f) * tw, dx, dy, (1.4 + 3.2 * rnd(i + 40)) * s)
        }
        glow(0xFFE9A0, 0.35, x + 40.0 * s, yy - 14.0 * s, 120.0 * s)
        sleigh(x, yy, s, t)
      }
    }

    fun pine(x: Double, y: Double, s: Double, c1: Int, c2: Int, snow: Double) {
      at(x, y, s, s, 0.0)
      rect(0x5B3A22, 1.0, -2.2, -6.0, 4.4, 7.0)
      poly(c1, 1.0, P(-16.0, -5.0, 16.0, -5.0, 0.0, -26.0))
      poly(c2, 1.0, P(-13.0, -16.0, 13.0, -16.0, 0.0, -36.0))
      poly(c1, 1.0, P(-9.5, -27.0, 9.5, -27.0, 0.0, -45.0))
      poly(0xFFFFFF, snow, P(-4.0, -37.5, 0.0, -45.0, 4.0, -37.5, 1.5, -39.0, -1.0, -37.0))
      poly(0xFFFFFF, snow, P(-7.0, -25.5, -2.0, -33.0, 3.0, -28.0, 0.0, -25.0, -3.0, -27.0))
      poly(0xFFFFFF, snow, P(-9.0, -14.0, -3.0, -22.0, 4.0, -17.0, 0.0, -13.5, -4.0, -16.0))
      end()
    }

    fun bigTree(x: Double, y: Double, s: Double, t: Double, dark: Double) {
      glow(0xFFD36A, 0.16 + 0.30 * dark, x, y - 70.0 * s, 120.0 * s)
      at(x, y, s, s, 0.012 * sn(t * 0.9))
      rect(0x5B3A22, 1.0, -6.0, -14.0, 12.0, 16.0)
      poly(0x0F5A36, 1.0, P(-52.0, -12.0, -26.0, -7.0, 0.0, -12.0, 26.0, -7.0, 52.0, -12.0, 0.0, -66.0))
      poly(0x15713F, 1.0, P(-43.0, -42.0, -21.0, -37.0, 0.0, -42.0, 21.0, -37.0, 43.0, -42.0, 0.0, -96.0))
      poly(0x1C8A4C, 1.0, P(-33.0, -72.0, -16.0, -67.0, 0.0, -72.0, 16.0, -67.0, 33.0, -72.0, 0.0, -124.0))
      poly(0x25A35A, 1.0, P(-21.0, -101.0, -10.0, -97.0, 0.0, -101.0, 10.0, -97.0, 21.0, -101.0, 0.0, -142.0))
      // garlands
      arcline(0xFFD86B, 0.9, -40.0, -22.0, 0.0, -6.0, 38.0, -30.0, 1.8)
      arcline(0xFFD86B, 0.9, -32.0, -52.0, 0.0, -36.0, 30.0, -60.0, 1.8)
      arcline(0xFFD86B, 0.9, -23.0, -81.0, 0.0, -68.0, 21.0, -88.0, 1.8)
      // lights and baubles, a wave of light running up the tree
      for (i in 0 until 34) {
        val v: Double = rnd(i + 7)
        val yy: Double = -16.0 - v * 108.0
        val half: Double = 40.0 * (1.0 - v) + 5.0
        val xx: Double = (rnd(i + 90) * 2.0 - 1.0) * half
        val on: Double = 0.5 + 0.5 * sn(t * 4.2 - v * 9.0 + D(i % 3) * 2.1)
        glow(pal(i), 0.75 * on, xx, yy, 9.0)
        oval(pal(i), 0.45 + 0.55 * on, xx, yy, 2.5, 2.5)
        oval(0xFFFFFF, 0.8 * on, xx - 0.7, yy - 0.8, 0.8, 0.8)
      }
      end()
      val pulse: Double = 1.0 + 0.10 * sn(t * 3.0)
      glow(0xFFF0A8, 0.85, x, y - 146.0 * s, 34.0 * s * pulse)
      star5(0xFFD645, 1.0, x, y - 146.0 * s, 12.0 * s * pulse, 0.25 * sn(t * 1.2))
      star5(0xFFF3B8, 1.0, x, y - 146.0 * s, 6.0 * s * pulse, 0.25 * sn(t * 1.2))
    }

    fun house(x: Double, y: Double, s: Double, c: Int, c2: Int, t: Double, i: Int, dark: Double) {
      at(x, y, s, s, 0.0)
      rect(c, 1.0, -16.0, -20.0, 32.0, 21.0)
      rect(0x000000, 0.12, 6.0, -20.0, 10.0, 21.0)
      rect(0x7C4B32, 1.0, 6.0, -40.0, 5.0, 14.0)
      poly(c2, 1.0, P(-20.0, -19.0, 20.0, -19.0, 0.0, -38.0))
      poly(0xFFFFFF, 1.0, P(-21.0, -18.0, -14.0, -27.0, 0.0, -40.0, 14.0, -27.0, 21.0, -18.0, 13.0, -21.0, 0.0, -33.0, -12.0, -21.0))
      rect(0x5A341F, 1.0, -3.5, -11.0, 7.0, 12.0)
      val lit: Double = 0.55 + 0.45 * dark
      rect(0xFFD36A, lit, -12.5, -15.0, 6.5, 6.5)
      rect(0xFFD36A, lit, 6.5, -15.0, 6.5, 6.5)
      line(0x5A341F, 0.8, -9.2, -15.0, -9.2, -8.5, 0.8)
      line(0x5A341F, 0.8, 9.7, -15.0, 9.7, -8.5, 0.8)
      for (k in 0 until 7) {
        val on: Double = 0.5 + 0.5 * sn(t * 5.0 + D(k) * 1.7 + D(i))
        oval(pal(k + i), 0.35 + 0.65 * on, -18.0 + D(k) * 6.0, -18.0, 1.4, 1.4)
      }
      end()
      glow(0xFFC45A, 0.42 * dark, x, y - 11.0 * s, 34.0 * s)
      for (k in 0 until 4) {
        val f: Double = mod(t * 0.22 + D(k) * 0.25 + D(i) * 0.13, 1.0)
        oval(0xFFFFFF, 0.34 * (1.0 - f), x + (8.0 + 16.0 * f) * s + 3.0 * sn(t + f * 6.0), y - (42.0 + 36.0 * f) * s, (2.5 + 6.0 * f) * s, (2.2 + 5.0 * f) * s)
      }
    }

    fun snowman(x: Double, y: Double, s: Double, t: Double) {
      at(x, y, s, s, 0.04 * sn(t * 2.2))
      oval(0x000000, 0.12, 0.0, 1.0, 20.0, 4.0)
      oval(0xF4F9FF, 1.0, 0.0, -14.0, 17.0, 15.5)
      oval(0xFFFFFF, 1.0, 0.0, -36.0, 12.5, 11.5)
      oval(0xFFFFFF, 1.0, 0.0, -53.0, 9.4, 9.0)
      oval(0xCFE0F2, 0.55, 6.0, -11.0, 8.0, 10.0)
      val wv: Double = 0.5 + 0.5 * sn(t * 6.0)
      line(0x6B4426, 1.0, 11.0, -39.0, 26.0, -47.0 - 9.0 * wv, 2.0)
      line(0x6B4426, 1.0, -11.0, -39.0, -26.0, -32.0, 2.0)
      oval(0x23262E, 1.0, -3.3, -55.0, 1.3, 1.5)
      oval(0x23262E, 1.0, 3.3, -55.0, 1.3, 1.5)
      poly(0xFF8A2A, 1.0, P(0.0, -53.6, 11.0, -51.4, 0.0, -50.8))
      oval(0x23262E, 1.0, 0.0, -39.0, 1.4, 1.4)
      oval(0x23262E, 1.0, 0.0, -33.5, 1.4, 1.4)
      line(0xD8262C, 1.0, -8.0, -45.6, 8.0, -45.6, 4.6)
      line(0xD8262C, 1.0, 5.0, -45.0, 8.0, -33.0 + 2.0 * sn(t * 3.0), 4.2)
      rect(0x23262E, 1.0, -11.0, -62.0, 22.0, 2.8)
      rect(0x23262E, 1.0, -7.0, -75.0, 14.0, 14.0)
      rect(0xD8262C, 1.0, -7.0, -65.4, 14.0, 3.2)
      end()
    }

    fun sled(x: Double, y: Double, s: Double, ang: Double, c: Int, t: Double) {
      at(x, y, s, s, ang)
      line(0xB9772F, 1.0, -13.0, -4.0, 13.0, -4.0, 2.6)
      line(0x8C5420, 1.0, -14.0, 0.0, 14.0, 0.0, 1.8)
      oval(c, 1.0, -1.0, -11.0, 5.2, 7.0)
      line(c, 1.0, 1.0, -13.0, 9.0, -18.0 + 3.0 * sn(t * 10.0), 2.6)
      oval(0xF7CBA4, 1.0, -1.0, -21.0, 4.0, 4.0)
      poly(c, 1.0, P(-5.0, -22.0, 3.0, -23.0, -4.0, -31.0))
      oval(0xFFFFFF, 1.0, -4.5, -31.0, 1.7, 1.7)
      line(0xFFD24A, 1.0, -4.0, -16.6, -13.0, -18.0 + 2.0 * sn(t * 12.0), 2.2)
      end()
      for (i in 0 until 6) {
        val f: Double = mod(t * 1.6 + D(i) / 6.0, 1.0)
        oval(0xFFFFFF, 0.8 * (1.0 - f), x - (12.0 + 26.0 * f) * s, y - (2.0 + 14.0 * f * rnd(i)) * s, 2.0 * s, 1.8 * s)
      }
    }

    fun balloon(x: Double, y: Double, s: Double, t: Double, c1: Int, c2: Int) {
      at(x, y, s, s, 0.05 * sn(t * 0.8))
      oval(c1, 1.0, 0.0, -30.0, 24.0, 27.0)
      oval(c2, 1.0, 0.0, -30.0, 14.5, 27.0)
      oval(c1, 1.0, 0.0, -30.0, 5.4, 27.0)
      oval(0xFFFFFF, 0.28, -9.0, -40.0, 6.0, 9.0)
      poly(c1, 1.0, P(-13.0, -8.0, 13.0, -8.0, 6.0, 1.0, -6.0, 1.0))
      line(0x6B4426, 1.0, -6.0, 0.0, -5.0, 9.0, 0.8)
      line(0x6B4426, 1.0, 6.0, 0.0, 5.0, 9.0, 0.8)
      rrect(0xA9713A, 1.0, -7.0, 9.0, 14.0, 9.0, 1.5)
      end()
      gift(x - 3.0 * s, y + 7.0 * s, 0.42 * s, 0.0, 0xD8262C, 0xFFE27A)
      gift(x + 4.0 * s, y + 7.0 * s, 0.38 * s, 0.1, 0x2E9E5B, 0xFFFFFF)
    }

    fun bird(x: Double, y: Double, s: Double, t: Double, c: Int) {
      val f: Double = sn(t * 10.0)
      oval(c, 1.0, x, y, 4.6 * s, 2.8 * s)
      oval(0xE2502E, 1.0, x + 2.2 * s, y + 0.8 * s, 2.4 * s, 2.0 * s)
      oval(c, 1.0, x + 4.6 * s, y - 1.8 * s, 2.3 * s, 2.2 * s)
      tri(0xF2A72E, 1.0, x + 6.6 * s, y - 2.2 * s, x + 9.0 * s, y - 1.4 * s, x + 6.6 * s, y - 0.8 * s)
      tri(c, 1.0, x - 2.4 * s, y - 0.8 * s, x + 2.0 * s, y - 0.8 * s, x - 1.6 * s, y - 9.0 * s * f)
      tri(c, 1.0, x - 4.0 * s, y - 0.6 * s, x - 9.0 * s, y - 2.0 * s, x - 8.4 * s, y + 1.4 * s)
    }

    fun garland(w: Double, y: Double, s: Double, t: Double, gold: Double) {
      // three swags of blinking bulbs along the top of the screen
      val n: Int = 3
      val span: Double = w / 3.0
      for (i in 0 until n) {
        val x0: Double = D(i) * span
        arcline(0x1E6B3C, 0.95, x0, y, x0 + span / 2.0, y + 30.0 * s, x0 + span, y, 2.0 * s)
        for (k in 0 until 7) {
          val f: Double = (D(k) + 0.5) / 7.0
          val bx: Double = x0 + span * f
          val by: Double = y + 60.0 * s * f * (1.0 - f) + 5.0 * s
          val on: Double = 0.5 + 0.5 * sn(t * 5.0 - D(i * 7 + k) * 0.9)
          if (gold > 0.5) {
            glow(0xFFD36A, 0.7 * on, bx, by, 13.0 * s)
            oval(0xFFE08A, 0.55 + 0.45 * on, bx, by, 2.8 * s, 3.8 * s)
          } else {
            glow(pal(i * 7 + k), 0.75 * on, bx, by, 13.0 * s)
            oval(pal(i * 7 + k), 0.55 + 0.45 * on, bx, by, 2.8 * s, 3.8 * s)
          }
          oval(0xFFFFFF, 0.7 * on, bx - 0.8 * s, by - 1.2 * s, 0.8 * s, 1.2 * s)
        }
      }
    }

    fun skyAll(w: Double, h: Double, t: Double, hour: Double, s: Double, gold: Double) {
      val n: Double = nightness(hour)
      val d: Double = duskness(hour)
      var c1: Int = mixc(0x3C94DB, 0x050A26, n)
      var c2: Int = mixc(0x9AD3F5, 0x14215A, n)
      var c3: Int = mixc(0xE8F6FF, 0x34468C, n)
      if (gold > 0.5) {
        c1 = mixc(0x4C6FE0, 0x0A0628, n)
        c2 = mixc(0xF08BB8, 0x2A1160, n)
        c3 = mixc(0xFFE3A6, 0x6A2A86, n)
      }
      c1 = mixc(c1, 0x43307F, d * 0.85)
      c2 = mixc(c2, 0xE0648A, d * 0.80)
      c3 = mixc(c3, 0xFFB66E, d * 0.85)
      grad3(c1, c2, c3, 0.0, 0.0, w, h * 0.50)
      rect(c3, 1.0, 0.0, h * 0.499, w, h * 0.501)
      if (n > 0.05) {
        for (i in 0 until 60) {
          val tw: Double = 0.35 + 0.65 * (0.5 + 0.5 * sn(t * (1.0 + rnd(i + 5) * 2.0) + D(i)))
          val r: Double = (0.6 + 1.1 * rnd(i + 200)) * s
          oval(0xFFFFFF, n * tw, rnd(i) * w, rnd(i + 100) * h * 0.42, r, r)
        }
        for (i in 0 until 5) {
          val tw: Double = 0.5 + 0.5 * sn(t * 2.0 + D(i) * 1.9)
          star4(0xFFFFFF, n * tw, rnd(i + 300) * w, (0.04 + 0.28 * rnd(i + 310)) * h, 6.0 * s)
        }
        // moon
        val mx: Double = w * 0.80
        val my: Double = h * 0.135
        glow(0xFFF4CC, 0.55 * n, mx, my, 74.0 * s)
        oval(0xFFF6DA, n, mx, my, 22.0 * s, 22.0 * s)
        oval(0xE9DDB4, 0.6 * n, mx - 6.0 * s, my - 4.0 * s, 4.0 * s, 4.0 * s)
        oval(0xE9DDB4, 0.6 * n, mx + 7.0 * s, my + 6.0 * s, 5.0 * s, 5.0 * s)
        oval(0xE9DDB4, 0.5 * n, mx + 5.0 * s, my - 9.0 * s, 2.4 * s, 2.4 * s)
        // a shooting star now and then
        val sh: Double = mod(t, 9.0)
        if (sh < 0.9) {
          val sx: Double = w * (0.15 + 0.5 * sh)
          val sy: Double = h * (0.05 + 0.09 * sh)
          line(0xFFFFFF, n * (0.9 - sh), sx - 46.0 * s, sy - 14.0 * s, sx, sy, 1.8 * s)
          star4(0xFFFFFF, n * (0.9 - sh), sx, sy, 6.0 * s)
        }
      }
      if (n < 0.95) {
        val p: Double = (hour - 6.0) / 12.0
        val sx: Double = w * (0.10 + 0.80 * p)
        val sy: Double = h * (0.30 - 0.20 * sn(PI * mn(1.0, mx(0.0, p))))
        glow(0xFFE79A, 0.8 * (1.0 - n), sx, sy, 110.0 * s)
        for (i in 0 until 12) {
          val a: Double = D(i) * PI / 6.0 + t * 0.12
          val r2: Double = (40.0 + 6.0 * sn(t * 2.0 + D(i))) * s
          line(0xFFF1B8, 0.55 * (1.0 - n), sx + cs(a) * 28.0 * s, sy + sn(a) * 28.0 * s, sx + cs(a) * r2, sy + sn(a) * r2, 2.6 * s)
        }
        oval(0xFFE27A, 1.0 - n, sx, sy, 21.0 * s, 21.0 * s)
        oval(0xFFF6CF, 1.0 - n, sx, sy, 15.0 * s, 15.0 * s)
        for (i in 0 until 4) {
          val cx: Double = mod(t * (7.0 + 3.0 * D(i)) * s + D(i) * w * 0.33, w + 160.0 * s) - 80.0 * s
          val cy: Double = h * (0.10 + 0.065 * D(i))
          val k: Double = (1.0 - 0.12 * D(i)) * s
          val al: Double = 0.80 * (1.0 - n)
          oval(0xFFFFFF, al, cx, cy, 30.0 * k, 9.0 * k)
          oval(0xFFFFFF, al, cx - 12.0 * k, cy - 7.0 * k, 13.0 * k, 11.0 * k)
          oval(0xFFFFFF, al, cx + 8.0 * k, cy - 9.0 * k, 16.0 * k, 13.0 * k)
        }
      }
    }

    fun aurora(w: Double, h: Double, t: Double, n: Double, s: Double) {
      for (i in 0 until 26) {
        val f: Double = D(i) / 25.0
        val y: Double = h * 0.17 + 24.0 * s * sn(f * 5.0 + t * 0.35) + 10.0 * s * sn(f * 11.0 - t * 0.5)
        val al: Double = n * (0.10 + 0.07 * sn(f * 9.0 + t * 0.8))
        vfade(mixc(0x3BF0B0, 0x7A6BFF, f), al, f * w - w / 48.0, y - 74.0 * s, w / 24.0, 96.0 * s)
      }
    }

    fun christmas(w: Double, h: Double, t: Double, hour: Double) {
      val s: Double = mn(w, h * 0.62) / 390.0
      val n: Double = nightness(hour)
      val gy: Double = h * 0.43
      skyAll(w, h, t, hour, s, 0.0)
      if (n > 0.5) { aurora(w, h, t, n, s) }
      // far mountains
      val m1: Int = mixc(0xA9CDEB, 0x24306B, n)
      val m2: Int = mixc(0xC9E2F5, 0x2E3D7E, n)
      for (i in 0 until 6) {
        val mx: Double = w * (D(i) * 0.2)
        val mh: Double = (54.0 + 34.0 * rnd(i + 20)) * s
        tri(m1, 1.0, mx - w * 0.17, gy + 4.0, mx + w * 0.17, gy + 4.0, mx, gy - mh)
        tri(0xFFFFFF, 0.85 - 0.35 * n, mx - w * 0.17 * 0.30, gy + 4.0 - (mh + 4.0) * 0.70, mx + w * 0.17 * 0.30, gy + 4.0 - (mh + 4.0) * 0.70, mx, gy - mh)
      }
      hill(m2, 1.0, w, h, gy, 10.0 * s, 1.4, 0.4)
      val g1: Int = mixc(0xEAF5FF, 0x5B6FB4, n)
      val g2: Int = mixc(0xF6FBFF, 0x7C90CF, n)
      val g3: Int = mixc(0xFFFFFF, 0x9DAFE4, n)
      val p1: Int = mixc(0x2C7A55, 0x123A3E, n)
      val p2: Int = mixc(0x38925F, 0x184A48, n)
      for (i in 0 until 13) {
        val px: Double = w * (D(i) + 0.4) / 13.0
        pine(px, gy + 9.0 * s, (0.42 + 0.30 * rnd(i + 60)) * s, p1, p2, 0.85)
      }
      hill(g1, 1.0, w, h, gy + 22.0 * s, 9.0 * s, 1.1, 2.0)
      // the village
      house(w * 0.13, gy + 27.0 * s, 0.95 * s, 0xC94F3D, 0x8E2F2A, t, 0, n)
      house(w * 0.30, gy + 35.0 * s, 1.10 * s, 0xE0A24A, 0x9A5B2A, t, 1, n)
      house(w * 0.48, gy + 28.0 * s, 0.86 * s, 0x4E86B8, 0x2E5578, t, 2, n)
      house(w * 0.92, gy + 30.0 * s, 0.92 * s, 0x7FA65A, 0x4E6E35, t, 3, n)
      pine(w * 0.215, gy + 34.0 * s, 0.8 * s, p1, p2, 0.9)
      pine(w * 0.40, gy + 36.0 * s, 0.7 * s, p1, p2, 0.9)
      hill(g2, 1.0, w, h, gy + 52.0 * s, 13.0 * s, 0.8, 0.6)
      bigTree(w * 0.72, gy + 74.0 * s, 1.12 * s, t, n)
      gift(w * 0.72 - 44.0 * s, gy + 72.0 * s, 1.15 * s, 0.0, 0xD8262C, 0xFFE27A)
      gift(w * 0.72 - 24.0 * s, gy + 77.0 * s, 0.9 * s, 0.05, 0x3A7BE0, 0xFFFFFF)
      gift(w * 0.72 + 30.0 * s, gy + 76.0 * s, 1.2 * s, -0.04, 0x8E4BD0, 0xFFE27A)
      gift(w * 0.72 + 52.0 * s, gy + 74.0 * s, 0.85 * s, 0.0, 0x2E9E5B, 0xFFF3C4)
      snowman(w * 0.17, gy + 96.0 * s, 1.0 * s, t)
      // children on sleds, racing across the snow
      hill(g3, 1.0, w, h, gy + 128.0 * s, 15.0 * s, 0.9, 3.4)
      for (i in 0 until 2) {
        val f: Double = mod(t / 7.0 + D(i) * 0.5, 1.0)
        val sx: Double = -40.0 * s + (w + 80.0 * s) * f
        sled(sx, hillY(w, gy + 128.0 * s, 15.0 * s, 0.9, 3.4, sx) - 1.0, 1.05 * s, 0.10 * cs(f * 6.0), pal(i * 3), t)
      }
      // trees and presents down the page, seen between and below the chats
      for (i in 0 until 12) {
        val row: Double = fl(D(i) / 3.0)
        val px: Double = w * (0.08 + 0.34 * (D(i) - row * 3.0) + 0.18 * rnd(i + 500))
        val py: Double = gy + (205.0 + row * 96.0 + 46.0 * rnd(i + 540)) * s
        if (py < h + 60.0 * s) {
          if (i == 1 || i == 5 || i == 6 || i == 10) { gift(px, py - 8.0 * s, 1.5 * s, 0.10 * sn(t * 2.0 + D(i)), pal(i), 0xFFF3C4) }
          else { pine(px, py, (1.0 + 0.4 * rnd(i + 520)) * s, p1, p2, 0.9) }
        }
      }
      if (n < 0.6) {
        for (i in 0 until 5) {
          val bx: Double = mod(t * (30.0 + 5.0 * D(i)) * s + D(i) * 90.0 * s, w + 80.0 * s) - 40.0 * s
          bird(bx, h * (0.13 + 0.035 * D(i)) + 9.0 * s * sn(t * 1.6 + D(i)), 1.05 * s, t + D(i) * 0.3, 0x6B4A35)
        }
        val bx: Double = mod(t * 13.0 * s + w * 0.25, w + 120.0 * s) - 60.0 * s
        balloon(bx, h * 0.24 + 8.0 * s * sn(t * 0.7), 1.0 * s, t, 0xD8262C, 0xFFFFFF)
        val bx2: Double = mod(t * 9.0 * s + w * 0.85, w + 120.0 * s) - 60.0 * s
        balloon(bx2, h * 0.32 + 8.0 * s * sn(t * 0.6 + 2.0), 0.66 * s, t, 0x2E9E5B, 0xFFE27A)
      }
      // snow, near and far
      for (i in 0 until 90) {
        val near: Double = rnd(i + 700)
        val v: Double = (22.0 + 46.0 * near) * s
        val fx: Double = mod(rnd(i) * w + 16.0 * s * sn(t * 0.7 + D(i)) + t * 5.0 * near, w)
        val fy: Double = mod(rnd(i + 800) * h + t * v, h + 10.0) - 5.0
        flake(fx, fy, (0.9 + 2.0 * near) * s, 0.45 + 0.5 * near)
      }
      if (n >= 0.6) { santaRun(w, h, t, h * 0.205, 0.92 * s) }
      garland(w, h * 0.052, s, t, 0.0)
    }

    fun burst(x: Double, y: Double, r: Double, c: Int, ph: Double, i: Int, s: Double) {
      // ph 0…1: the rocket climbs, then the shell opens, spreads, droops and goes out
      if (ph < 0.22) {
        val f: Double = ph / 0.22
        val ry: Double = y + (1.0 - f) * 230.0 * s
        line(0xFFE9B0, 0.9, x, ry + 24.0 * s, x, ry, 1.8 * s)
        oval(0xFFFFFF, 1.0, x, ry, 1.8 * s, 1.8 * s)
      } else {
        val f: Double = (ph - 0.22) / 0.78
        val e: Double = 1.0 - (1.0 - f) * (1.0 - f) * (1.0 - f)
        val al: Double = mn(1.0, 2.2 * (1.0 - f))
        if (f < 0.25) { glow(c, 0.9 * (1.0 - f * 4.0), x, y, r * 1.5) }
        glow(c, 0.28 * al, x, y, r * 1.25)
        for (k in 0 until 26) {
          val a: Double = D(k) * PI / 13.0 + D(i)
          val rr: Double = r * e * (0.80 + 0.20 * rnd(k + i * 31))
          val px: Double = x + cs(a) * rr
          val py: Double = y + sn(a) * rr + 26.0 * s * f * f
          val q: Double = r * mx(0.0, e - 0.16) * (0.80 + 0.20 * rnd(k + i * 31))
          line(c, 0.75 * al, x + cs(a) * q, y + sn(a) * q + 20.0 * s * f * f, px, py, 1.7 * s)
          oval(0xFFFFFF, al, px, py, 1.5 * s, 1.5 * s)
        }
        for (k in 0 until 12) {
          val a: Double = D(k) * PI / 6.0 + D(i) * 0.5
          val rr: Double = r * e * 0.5
          val tw: Double = 0.5 + 0.5 * sn(ph * 60.0 + D(k) * 2.0)
          star4(0xFFF6CF, al * tw, x + cs(a) * rr, y + sn(a) * rr + 20.0 * s * f * f, 3.4 * s)
        }
      }
    }

    fun fireworks(w: Double, h: Double, t: Double, s: Double, n: Int, y0: Double, y1: Double) {
      for (i in 0 until n) {
        val long: Double = 2.6 + 0.9 * rnd(i + 11)
        val u: Double = t / long + rnd(i + 31)
        val lap: Double = fl(u)
        val ph: Double = u - lap
        val q: Double = D(i) * 17.0 + lap * 7.0
        val x: Double = w * (0.08 + 0.84 * rndd(q))
        val y: Double = h * (y0 + (y1 - y0) * rndd(q + 3.0))
        burst(x, y, (44.0 + 40.0 * rndd(q + 5.0)) * s, pal(i + 1), ph, i, s)
      }
    }

    fun confetti(w: Double, h: Double, t: Double, s: Double, n: Int, al: Double) {
      for (i in 0 until n) {
        val v: Double = (34.0 + 50.0 * rnd(i + 5)) * s
        val x: Double = mod(rnd(i) * w + 20.0 * s * sn(t * 1.3 + D(i)), w)
        val y: Double = mod(rnd(i + 60) * h + t * v, h + 20.0) - 10.0
        val flip: Double = cs(t * 5.0 + D(i) * 1.3)
        at(x, y, s, s, t * 1.6 + D(i))
        rect(pal(i), al, -3.4, -2.2 * flip, 6.8, 4.4 * flip)
        end()
      }
    }

    fun toyBalloon(x: Double, y: Double, s: Double, c: Int, t: Double, i: Int) {
      val sw: Double = 4.0 * s * sn(t * 1.4 + D(i))
      arcline(0xFFFFFF, 0.7, x, y + 14.0 * s, x + sw, y + 30.0 * s, x - sw, y + 46.0 * s, 1.0 * s)
      tri(c, 1.0, x - 3.0 * s, y + 17.0 * s, x + 3.0 * s, y + 17.0 * s, x, y + 11.0 * s)
      oval(c, 1.0, x, y, 11.5 * s, 14.0 * s)
      oval(0xFFFFFF, 0.45, x - 4.0 * s, y - 5.0 * s, 2.8 * s, 4.2 * s)
    }

    fun city(w: Double, h: Double, t: Double, gy: Double, s: Double, n: Double) {
      val far: Int = mixc(0xC79BC9, 0x2B1A5C, n)
      val near: Int = mixc(0x8E6BB0, 0x170E3E, n)
      for (i in 0 until 18) {
        val bw: Double = w / 15.0
        val bh: Double = (40.0 + 78.0 * rnd(i + 410)) * s
        rect(far, 1.0, D(i) * w / 18.0 - 4.0, gy - bh, bw, bh + 4.0)
      }
      for (i in 0 until 12) {
        val bw: Double = w / 13.0
        val bh: Double = (30.0 + 66.0 * rnd(i + 440)) * s
        val bx: Double = D(i) * w / 12.0
        rect(near, 1.0, bx, gy - bh, bw, bh + 4.0)
        if (i % 3 == 0) {
          line(near, 1.0, bx + bw / 2.0, gy - bh - 16.0 * s, bx + bw / 2.0, gy - bh, 1.8 * s)
          oval(0xFF4B4B, 0.4 + 0.6 * (0.5 + 0.5 * sn(t * 4.0 + D(i))), bx + bw / 2.0, gy - bh - 16.0 * s, 1.8 * s, 1.8 * s)
        }
        for (k in 0 until 10) {
          val wx: Double = bx + bw * (0.18 + 0.32 * D(k % 3))
          val wy: Double = gy - bh + (7.0 + 9.0 * fl(D(k) / 3.0)) * s
          if (wy < gy - 5.0 * s) {
            val on: Double = rndd(D(i * 11 + k) + fl(t * 0.7 + rnd(i + k)))
            if (on > 0.35) { rect(pal2(i + k), 0.45 + 0.5 * n, wx, wy, bw * 0.15, 4.6 * s) }
          }
        }
      }
    }

    fun newYear(w: Double, h: Double, t: Double, hour: Double, eve: Double, year: Double) {
      val s: Double = mn(w, h * 0.62) / 390.0
      val n: Double = nightness(hour)
      val gy: Double = h * 0.43
      skyAll(w, h, t, hour, s, 1.0)
      if (n > 0.3) { fireworks(w, h, t, s, 7, 0.09, 0.31) }
      else { fireworks(w, h, t, s, 3, 0.10, 0.28) }
      city(w, h, t, gy, s, n)
      // the water, with the lights of the city and the sky in it
      val w1: Int = mixc(0x7FA6E8, 0x150B45, n)
      val w2: Int = mixc(0xF3B6D2, 0x3B1766, n)
      grad3(w1, w2, w1, 0.0, gy, w, h - gy)
      for (i in 0 until 70) {
        val f: Double = rnd(i + 610)
        val yy: Double = gy + 6.0 * s + f * (h - gy)
        val xx: Double = rnd(i + 640) * w + 6.0 * s * sn(t * 1.5 + D(i))
        val on: Double = 0.5 + 0.5 * sn(t * 3.0 + D(i) * 1.7)
        line(pal(i), 0.55 * on, xx - (6.0 + 12.0 * f) * s, yy, xx + (6.0 + 12.0 * f) * s, yy, 1.8 * s)
      }
      // the year in gold, over the water
      val ty: Double = gy + 62.0 * s
      glow(0xFFC94A, 0.45 + 0.15 * sn(t * 2.5), w / 2.0, ty, 170.0 * s)
      if (eve > 0.5) {
        label("NEW YEAR IN", 0xFFFFFF, 0.95, w / 2.0, ty - 42.0 * s, 17.0 * s)
        label(count(), 0xFFD86B, 1.0, w / 2.0, ty, 54.0 * s)
      } else {
        label("HAPPY NEW YEAR", 0xFFFFFF, 0.95, w / 2.0, ty - 46.0 * s, 21.0 * s)
        label(yearText(), 0xFFD86B, 1.0, w / 2.0, ty, 76.0 * s)
      }
      for (i in 0 until 10) {
        val a: Double = 0.5 + 0.5 * sn(t * 3.4 + D(i) * 2.2)
        star4(0xFFFFFF, a, w / 2.0 + (rnd(i + 900) - 0.5) * 250.0 * s, ty + (rnd(i + 920) - 0.5) * 96.0 * s, 7.0 * s)
      }
      for (i in 0 until 9) {
        val v: Double = (26.0 + 18.0 * rnd(i + 950)) * s
        val y: Double = h + 60.0 * s - mod(t * v + rnd(i + 960) * (h + 140.0 * s), h + 140.0 * s)
        toyBalloon(w * (0.06 + 0.11 * D(i)) + 10.0 * s * sn(t * 0.8 + D(i)), y, (0.8 + 0.5 * rnd(i + 970)) * s, pal(i), t, i)
      }
      confetti(w, h, t, s, 60, 0.9)
      if (eve < 0.5) { plane(w, h, t, h * 0.175, s, 0.0) }
      garland(w, h * 0.052, s, t, 1.0)
    }

    fun plane(w: Double, h: Double, t: Double, y: Double, s: Double, once: Double) {
      // flies to the left, so the first word of the banner is read first
      val size: Double = 19.0 * s
      val gap: Double = 7.0 * s
      var long: Double = 26.0 * s
      for (i in 0 until words()) { long = long + wordw(i, size) + gap }
      val speed: Double = 62.0 * s
      val every: Double = (w + long + 190.0 * s) / speed + 2.0
      var go: Double = mod(t, every)
      if (once > 0.5) { go = mn(t, every) }
      val x: Double = w + 60.0 * s - go * speed
      val yy: Double = y + 5.0 * s * sn(t * 1.2)
      val bx: Double = x + 74.0 * s
      // the banner: strips that ripple like cloth
      val bn: Int = 30
      val step: Double = long / 30.0
      for (i in 0 until bn) {
        val x1: Double = bx + D(i) * step
        val x2: Double = x1 + step + 0.7
        if (x2 > -4.0 && x1 < w + 4.0) {
          val y1: Double = yy + ripple(x1 - bx, t, s)
          val y2: Double = yy + ripple(x2 - bx, t, s)
          quad(0xFFFFFF, 1.0, x1, y1 - 18.0 * s, x2, y2 - 18.0 * s, x2, y2 + 18.0 * s, x1, y1 + 18.0 * s)
          quad(0xE23B4E, 1.0, x1, y1 - 18.0 * s, x2, y2 - 18.0 * s, x2, y2 - 14.6 * s, x1, y1 - 14.6 * s)
          quad(0xE23B4E, 1.0, x1, y1 + 14.6 * s, x2, y2 + 14.6 * s, x2, y2 + 18.0 * s, x1, y1 + 18.0 * s)
          val shade: Double = 0.10 * (0.5 + 0.5 * sn((x1 - bx) / (26.0 * s) - t * 5.0))
          quad(0x3A2A66, shade, x1, y1 - 18.0 * s, x2, y2 - 18.0 * s, x2, y2 + 18.0 * s, x1, y1 + 18.0 * s)
        }
      }
      val ex: Double = bx + long
      val ey: Double = yy + ripple(long, t, s)
      tri(0xE23B4E, 1.0, ex, ey - 18.0 * s, ex + 20.0 * s, ey - 18.0 * s, ex, ey)
      tri(0xE23B4E, 1.0, ex, ey + 18.0 * s, ex + 20.0 * s, ey + 18.0 * s, ex, ey)
      var cx: Double = bx + 14.0 * s
      for (i in 0 until words()) {
        val ww: Double = wordw(i, size)
        if (cx + ww > 0.0 && cx < w) { label(word(i), 0x3A1D6E, 1.0, cx + ww / 2.0, yy + ripple(cx + ww / 2.0 - bx, t, s), size) }
        cx = cx + ww + gap
      }
      val y0: Double = yy + ripple(0.0, t, s)
      line(0x3A2A66, 0.9, x + 30.0 * s, yy, bx, y0 - 18.0 * s, 1.2 * s)
      line(0x3A2A66, 0.9, x + 30.0 * s, yy, bx, y0 + 18.0 * s, 1.2 * s)
      // the plane
      at(x, yy, s, s, 0.05 * sn(t * 1.5))
      poly(0xF5B52E, 1.0, P(20.0, -4.0, 34.0, -19.0, 38.0, -19.0, 34.0, -1.0))
      poly(0xE23B4E, 1.0, P(-26.0, -6.0, -16.0, -10.0, 12.0, -10.0, 36.0, -3.0, 36.0, 1.0, 10.0, 8.0, -18.0, 8.0, -27.0, 4.0))
      poly(0xFFFFFF, 1.0, P(-26.5, -1.0, 36.0, -2.0, 36.0, 0.5, -26.5, 2.4))
      oval(0xBFE6FF, 1.0, -2.0, -10.0, 9.0, 6.0)
      oval(0xF7CBA4, 1.0, -1.0, -12.5, 3.6, 3.8)
      oval(0x7A4A25, 1.0, -0.6, -14.6, 3.9, 2.6)
      oval(0x23262E, 1.0, -3.2, -12.6, 1.6, 1.5)
      poly(0xF5B52E, 1.0, P(-12.0, 2.0, 12.0, 2.0, 20.0, 12.0, -4.0, 12.0))
      line(0x7A3A18, 1.0, -10.0, 8.0, -12.0, 15.0, 1.8)
      oval(0x23262E, 1.0, -12.0, 17.0, 3.6, 3.6)
      oval(0x9AA0AE, 1.0, -12.0, 17.0, 1.5, 1.5)
      oval(0xF5B52E, 1.0, -28.0, -1.0, 3.2, 4.2)
      oval(0xFFFFFF, 0.45, -31.0, -1.0, 2.0, 17.0)
      line(0x4A4F5E, 0.8, -31.0, -1.0 - 16.0 * sn(t * 40.0), -31.0, -1.0 + 16.0 * sn(t * 40.0), 1.8)
      end()
    }

    fun ripple(d: Double, t: Double, s: Double): Double {
      return 3.4 * s * sn(d / (26.0 * s) - t * 5.0) * mn(1.0, d / (60.0 * s) + 0.15)
    }

    fun frontPass(w: Double, h: Double, t: Double, kind: Double) {
      // In front of the chats, once when the app is opened: Santa on a Christmas night, the banner plane in the New Year.
      val s: Double = mn(w, h * 0.62) / 390.0
      if (kind < 0.5) { santaRun(w, h, t, h * 0.36, 0.95 * s) }
      else { plane(w, h, t, h * 0.36, s, 1.0) }
    }

    fun midnight(w: Double, h: Double, t: Double, left: Double) {
      // left > 0: the last ten seconds, counted down over everything. left <= 0: the New Year has begun.
      val s: Double = mn(w, h * 0.62) / 390.0
      if (left > 0.0) {
        val f: Double = left - fl(left)
        rect(0x0A0628, 0.35, 0.0, 0.0, w, h)
        glow(0xFFC94A, 0.7, w / 2.0, h * 0.42, 200.0 * s)
        label(lastTen(), 0xFFFFFF, 1.0, w / 2.0, h * 0.42, (120.0 + 70.0 * f) * s)
      } else {
        val al: Double = mn(1.0, (24.0 + left) / 3.0)
        rect(0x0A0628, 0.86 * al, 0.0, 0.0, w, h)
        fireworks(w, h, t, s, 11, 0.12, 0.62)
        confetti(w, h, t, s, 90, al)
        glow(0xFFC94A, 0.6 * al, w / 2.0, h * 0.44, 230.0 * s)
        label("HAPPY NEW YEAR", 0xFFFFFF, al, w / 2.0, h * 0.36, 30.0 * s)
        label(yearText(), 0xFFD86B, al, w / 2.0, h * 0.44, 108.0 * s)
      }
    }


    private companion object {
        val PAL = intArrayOf(0xFF3B4E, 0xFFC83D, 0x35C46A, 0x3FA2FF, 0xB45CFF, 0xFF7BB0)
        val PAL2 = intArrayOf(0xFFE08A, 0xFFD15C, 0xFFF2C2, 0x9AD8FF)
    }
}
