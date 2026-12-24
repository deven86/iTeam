#!/usr/bin/env python3
"""scene.js → iTeam/Features/Rewards/FestiveScene.swift and android/.../FestiveScene.kt (shared with the PC)."""
import re, os
here = os.path.dirname(os.path.abspath(__file__)); root = os.path.join(here, '..', '..')
src = open(os.path.join(here, 'scene.js')).read()
DOUBLE_N = {'aurora', 'city'}
FN = {'sin': 'sn', 'cos': 'cs', 'floor': 'fl', 'min': 'mn', 'max': 'mx', 'abs': 'ab'}

def ptype(fn, p, lang):
    if re.fullmatch(r'c\d?', p): return 'Int'
    if p in ('n', 'i') and not (p == 'n' and fn in DOUBLE_N): return 'Int'
    return 'Double'

def conv(lang):
    out = []
    for l in src.split('\n'):
        m = re.match(r'function (\w+)\((.*?)\) \{(?: //:(\w))?', l)
        if m:
            fn, ps, ret = m.groups(); ps = [p.strip() for p in ps.split(',')]
            if lang == 'swift':
                l = 'func %s(%s)%s {' % (fn, ', '.join('_ %s: %s' % (p, ptype(fn, p, lang)) for p in ps), ' -> Double' if ret else '')
            else:
                l = 'fun %s(%s)%s {' % (fn, ', '.join('%s: %s' % (p, ptype(fn, p, lang)) for p in ps), ': Double' if ret else '')
        l = re.sub(r'for \(let (\w+) = 0; \w+ < (.+?); \w+\+\+\) \{', (r'for \1 in 0..<\2 {' if lang == 'swift' else r'for (\1 in 0 until \2) {'), l)
        m = re.match(r'(\s*)(const|let) (\w+) = (.*);$', l)
        if m:
            sp, k, name, val = m.groups()
            ty = 'Int' if re.fullmatch(r'\d+', val) or re.match(r'(mixc|pal2?)\(', val) else 'Double'
            kw = {'swift': {'const': 'let', 'let': 'var'}, 'kotlin': {'const': 'val', 'let': 'var'}}[lang][k]
            l = '%s%s %s: %s = %s' % (sp, kw, name, ty, val)
        l = re.sub(r'\b(sin|cos|floor|min|max|abs)\(', lambda q: FN[q.group(1)] + '(', l)
        l = re.sub(r';(\s*)$', r'\1', l); l = re.sub(r'; \}', ' }', l)
        out.append(('    ' + l) if l.strip() else l)
    return '\n'.join(out)

swift = '''import SwiftUI

// MARK: - Christmas and New Year Home theme: the drawing. WRITTEN BY tools/festive/gen.py from tools/festive/scene.js — change it there.

final class FestivePainter {
    var g: GraphicsContext
    private var saved: [GraphicsContext] = []
    private let msg: [String], cnt: String, yr: String, ten: String
    private let PI = Double.pi
    init(_ g: GraphicsContext, message: [String] = [], count: String = "", year: String = "", ten: String = "") { self.g = g; msg = message; cnt = count; yr = year; self.ten = ten }

    @inline(__always) private func sn(_ v: Double) -> Double { Foundation.sin(v) }
    @inline(__always) private func cs(_ v: Double) -> Double { Foundation.cos(v) }
    @inline(__always) private func fl(_ v: Double) -> Double { v.rounded(.down) }
    @inline(__always) private func ab(_ v: Double) -> Double { v < 0 ? -v : v }
    @inline(__always) private func mn(_ a: Double, _ b: Double) -> Double { a < b ? a : b }
    @inline(__always) private func mx(_ a: Double, _ b: Double) -> Double { a > b ? a : b }
    @inline(__always) private func D(_ i: Int) -> Double { Double(i) }
    @inline(__always) private func P(_ v: Double...) -> [Double] { v }
    @inline(__always) private func mod(_ a: Double, _ b: Double) -> Double { let r = a.truncatingRemainder(dividingBy: b); return r < 0 ? r + b : r }
    private func rndd(_ v: Double) -> Double { let q = sn(v * 12.9898 + 78.233) * 43758.5453; return q - fl(q) }
    private func rnd(_ i: Int) -> Double { rndd(Double(i)) }
    private static let palA = [0xFF3B4E, 0xFFC83D, 0x35C46A, 0x3FA2FF, 0xB45CFF, 0xFF7BB0], palB = [0xFFE08A, 0xFFD15C, 0xFFF2C2, 0x9AD8FF]
    private func pal(_ i: Int) -> Int { Self.palA[i % 6] }
    private func pal2(_ i: Int) -> Int { Self.palB[i % 4] }
    private func mixc(_ a: Int, _ b: Int, _ f0: Double) -> Int {
        let f = mx(0, mn(1, f0)); var r = 0
        for k in [16, 8, 0] { let x = Double((a >> k) & 255), y = Double((b >> k) & 255); r |= Int((x + (y - x) * f).rounded()) << k }
        return r
    }
    private func col(_ c: Int, _ a: Double) -> Color {
        Color(.sRGB, red: Double((c >> 16) & 255) / 255, green: Double((c >> 8) & 255) / 255, blue: Double(c & 255) / 255, opacity: mx(0, mn(1, a)))
    }
    private func box(_ x: Double, _ y: Double, _ rx: Double, _ ry: Double) -> CGRect { CGRect(x: x - mx(0, rx), y: y - mx(0, ry), width: mx(0, rx) * 2, height: mx(0, ry) * 2) }
    private func oval(_ c: Int, _ a: Double, _ x: Double, _ y: Double, _ rx: Double, _ ry: Double) { g.fill(Path(ellipseIn: box(x, y, rx, ry)), with: .color(col(c, a))) }
    private func ring(_ c: Int, _ a: Double, _ x: Double, _ y: Double, _ rx: Double, _ ry: Double, _ lw: Double) { g.stroke(Path(ellipseIn: box(x, y, rx, ry)), with: .color(col(c, a)), lineWidth: lw) }
    private func dome(_ c: Int, _ a: Double, _ x: Double, _ y: Double, _ rx: Double, _ ry: Double) {
        var p = Path(); p.move(to: CGPoint(x: x - rx, y: y))
        p.addCurve(to: CGPoint(x: x + rx, y: y), control1: CGPoint(x: x - rx, y: y - ry * 1.333), control2: CGPoint(x: x + rx, y: y - ry * 1.333))
        p.closeSubpath(); g.fill(p, with: .color(col(c, a)))
    }
    private func rect(_ c: Int, _ a: Double, _ x: Double, _ y: Double, _ w: Double, _ h: Double) { g.fill(Path(CGRect(x: x, y: y, width: w, height: h).standardized), with: .color(col(c, a))) }
    private func rrect(_ c: Int, _ a: Double, _ x: Double, _ y: Double, _ w: Double, _ h: Double, _ r: Double) { g.fill(Path(roundedRect: CGRect(x: x, y: y, width: w, height: h), cornerRadius: r), with: .color(col(c, a))) }
    private func poly(_ c: Int, _ a: Double, _ p: [Double]) {
        var q = Path(); q.move(to: CGPoint(x: p[0], y: p[1])); var i = 2
        while i + 1 < p.count { q.addLine(to: CGPoint(x: p[i], y: p[i + 1])); i += 2 }
        q.closeSubpath(); g.fill(q, with: .color(col(c, a)))
    }
    private func tri(_ c: Int, _ a: Double, _ x1: Double, _ y1: Double, _ x2: Double, _ y2: Double, _ x3: Double, _ y3: Double) { poly(c, a, [x1, y1, x2, y2, x3, y3]) }
    private func quad(_ c: Int, _ a: Double, _ x1: Double, _ y1: Double, _ x2: Double, _ y2: Double, _ x3: Double, _ y3: Double, _ x4: Double, _ y4: Double) { poly(c, a, [x1, y1, x2, y2, x3, y3, x4, y4]) }
    private func line(_ c: Int, _ a: Double, _ x1: Double, _ y1: Double, _ x2: Double, _ y2: Double, _ lw: Double) {
        var p = Path(); p.move(to: CGPoint(x: x1, y: y1)); p.addLine(to: CGPoint(x: x2, y: y2))
        g.stroke(p, with: .color(col(c, a)), style: StrokeStyle(lineWidth: lw, lineCap: .round))
    }
    private func arcline(_ c: Int, _ a: Double, _ x1: Double, _ y1: Double, _ x: Double, _ y: Double, _ x2: Double, _ y2: Double, _ lw: Double) {
        var p = Path(); p.move(to: CGPoint(x: x1, y: y1)); p.addQuadCurve(to: CGPoint(x: x2, y: y2), control: CGPoint(x: x, y: y))
        g.stroke(p, with: .color(col(c, a)), style: StrokeStyle(lineWidth: lw, lineCap: .round))
    }
    private func glow(_ c: Int, _ a: Double, _ x: Double, _ y: Double, _ r: Double) {
        guard r > 0, a > 0.01 else { return }
        g.fill(Path(ellipseIn: box(x, y, r, r)), with: .radialGradient(Gradient(colors: [col(c, a), col(c, 0)]), center: CGPoint(x: x, y: y), startRadius: 0, endRadius: r))
    }
    private func grad3(_ c1: Int, _ c2: Int, _ c3: Int, _ x: Double, _ y: Double, _ w: Double, _ h: Double) {
        g.fill(Path(CGRect(x: x, y: y, width: w, height: h)), with: .linearGradient(Gradient(colors: [col(c1, 1), col(c2, 1), col(c3, 1)]), startPoint: CGPoint(x: 0, y: y), endPoint: CGPoint(x: 0, y: y + h)))
    }
    private func vfade(_ c: Int, _ a: Double, _ x: Double, _ y: Double, _ w: Double, _ h: Double) {
        g.fill(Path(CGRect(x: x, y: y, width: w, height: h)), with: .linearGradient(Gradient(stops: [.init(color: col(c, 0), location: 0), .init(color: col(c, a), location: 0.7), .init(color: col(c, 0), location: 1)]), startPoint: CGPoint(x: 0, y: y), endPoint: CGPoint(x: 0, y: y + h)))
    }
    private func starN(_ n: Int, _ k: Double, _ c: Int, _ a: Double, _ x: Double, _ y: Double, _ r: Double, _ rot: Double) {
        guard a > 0.01 else { return }
        var p: [Double] = []
        for i in 0..<(n * 2) { let q = i % 2 == 1 ? r * k : r, b = rot - PI / 2 + Double(i) * PI / Double(n); p.append(x + cs(b) * q); p.append(y + sn(b) * q) }
        poly(c, a, p)
    }
    private func star4(_ c: Int, _ a: Double, _ x: Double, _ y: Double, _ r: Double) { starN(4, 0.22, c, a, x, y, r, 0) }
    private func star5(_ c: Int, _ a: Double, _ x: Double, _ y: Double, _ r: Double, _ rot: Double) { starN(5, 0.45, c, a, x, y, r, rot) }
    private func hillY(_ w: Double, _ y: Double, _ amp: Double, _ f: Double, _ ph: Double, _ x: Double) -> Double {
        let q = x / w * 2 * PI * f
        return y + amp * sn(q + ph) + amp * 0.4 * sn(q * 2.3 + ph * 1.7)
    }
    private func hill(_ c: Int, _ a: Double, _ w: Double, _ h: Double, _ y: Double, _ amp: Double, _ f: Double, _ ph: Double) {
        var p = Path(); p.move(to: CGPoint(x: 0, y: h))
        for i in 0...40 { let x = w * Double(i) / 40; p.addLine(to: CGPoint(x: x, y: hillY(w, y, amp, f, ph, x))) }
        p.addLine(to: CGPoint(x: w, y: h)); p.closeSubpath(); g.fill(p, with: .color(col(c, a)))
    }
    private func at(_ x: Double, _ y: Double, _ sx: Double, _ sy: Double, _ r: Double) { saved.append(g); g.translateBy(x: x, y: y); g.rotate(by: .radians(r)); g.scaleBy(x: sx, y: sy) }
    private func end() { if let s = saved.popLast() { g = s } }
    private func text(_ s: String, _ z: Double) -> Text { Text(verbatim: s).font(.system(size: z, weight: .heavy, design: .rounded)) }
    private func label(_ s: String, _ c: Int, _ a: Double, _ x: Double, _ y: Double, _ z: Double) { g.draw(text(s, z).foregroundStyle(col(c, a)), at: CGPoint(x: x, y: y), anchor: .center) }
    private func words() -> Int { msg.count }
    private func word(_ i: Int) -> String { msg[i] }
    private var widths: [Int: Double] = [:]
    private func wordw(_ i: Int, _ z: Double) -> Double {
        if let w = widths[i] { return w }
        let w = Double(g.resolve(text(msg[i], z)).measure(in: CGSize(width: 2000, height: 400)).width); widths[i] = w; return w
    }
    private func count() -> String { cnt }
    private func yearText() -> String { yr }
    private func lastTen() -> String { ten }

%s
}
'''.replace('%s', conv('swift'))

kotlin = '''package com.jondhale.iteam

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
    private fun mod(a: Double, b: Double): Double { val r = a %% b; return if (r < 0) r + b else r }
    private fun rndd(v: Double): Double { val q = sn(v * 12.9898 + 78.233) * 43758.5453; return q - fl(q) }
    private fun rnd(i: Int) = rndd(i.toDouble())
    private fun pal(i: Int) = PAL[i %% 6]
    private fun pal2(i: Int) = PAL2[i %% 4]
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
        for (i in 0 until n * 2) { val q = if (i %% 2 == 1) r * k else r; val b = rot - PI / 2 + i * PI / n; p[i * 2] = x + cs(b) * q; p[i * 2 + 1] = y + sn(b) * q }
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

%s

    private companion object {
        val PAL = intArrayOf(0xFF3B4E, 0xFFC83D, 0x35C46A, 0x3FA2FF, 0xB45CFF, 0xFF7BB0)
        val PAL2 = intArrayOf(0xFFE08A, 0xFFD15C, 0xFFF2C2, 0x9AD8FF)
    }
}
'''.replace('%s', conv('kotlin')).replace('%%', '%')
open(os.path.join(root, 'iTeam/Features/Rewards/FestiveScene.swift'), 'w').write(swift)
open(os.path.join(root, 'android/app/src/main/java/com/jondhale/iteam/FestiveScene.kt'), 'w').write(kotlin)
print('ok')
