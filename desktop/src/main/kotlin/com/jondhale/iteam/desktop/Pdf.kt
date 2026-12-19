package com.jondhale.iteam.desktop

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDFont
import org.apache.pdfbox.pdmodel.font.PDType0Font
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
import java.awt.Color as AColor
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.cos
import kotlin.math.sin
import com.jondhale.iteam.*

/**
 * Branded A4 PDFs like the phones' (android/…/Extras.kt Reports.share): the company's logo and name (or the iT logo),
 * the module's name in its colour, a QR that opens the module in iTeam, "Page n", the title and date, charts two per row,
 * then the lines ("## " starts a heading). Saved in the iTeam data folder under PDF and opened.
 */
object PdfMaker {
    private var W = 595f; private var H = 842f; private const val L = 40f

    fun moduleLink(module: String): String = "iteam://open/" + when (module.trim().lowercase()) {
        "tasks", "business tasks" -> "tasks"; "attendance" -> "attendance"; "finance" -> "finance"; else -> module.trim().lowercase().substringBefore(' ')
    }

    /** Returns the saved file. [company]: whose logo and name go on top (the book's or record's company), else the iT logo. */
    @Synchronized
    fun make(module: String, title: String, lines: List<String>, charts: List<ChartData> = emptyList(), color: AColor = AColor(0x5B, 0x5B, 0xF7),
             qr: String? = null, company: String? = null, open: Boolean = true, tables: List<PdfTable> = emptyList(),
             landscape: Boolean = false, legend: List<Pair<String, AColor>> = emptyList(), summary: List<Pair<String, String>> = emptyList()): File {
        if (landscape) { W = 842f; H = 595f } else { W = 595f; H = 842f }
        val doc = PDDocument()
        val fonts = loadFonts(doc)
        val f = fonts.first; val b = fonts.second; val canRupee = fonts.third
        fun txt(s: String) = if (canRupee) s else s.replace("₹", "Rs.").replace("−", "-").replace("—", "-").replace("·", "|").replace("→", "->")
        fun width(font: PDFont, s: String, size: Float) = runCatching { font.getStringWidth(txt(s)) / 1000f * size }.getOrDefault(s.length * size * 0.5f)

        val brand: Pair<java.awt.image.BufferedImage?, String>? = company?.let { id ->
            Engine.store.attRec(id)?.let { rec ->
                val img = runCatching { ImageIO.read(ByteArrayInputStream(java.util.Base64.getMimeDecoder().decode(rec.d.optString("logo")))) }.getOrNull()
                img to rec.d.optString("name")
            }
        }
        val qrLink = qr ?: moduleLink(module)
        var page: PDPage? = null; var cs: PDPageContentStream? = null; var pageNo = 0; var y = 0f

        fun text(s: String, x: Float, top: Float, size: Float, font: PDFont = f, c: AColor = AColor.BLACK) {
            val c2 = cs!!; c2.beginText(); c2.setFont(font, size); c2.setNonStrokingColor(c); c2.newLineAtOffset(x, H - top)
            c2.showText(txt(s).filter { ch -> runCatching { font.encode(ch.toString()); true }.getOrDefault(false) }); c2.endText()
        }
        fun rect(x: Float, top: Float, w: Float, h: Float, c: AColor) { cs!!.setNonStrokingColor(c); cs!!.addRect(x, H - top - h, w, h); cs!!.fill() }

        fun header() {
            cs?.close(); pageNo++
            page = PDPage(if (landscape) PDRectangle(842f, 595f) else PDRectangle.A4); doc.addPage(page); cs = PDPageContentStream(doc, page)
            val logo = brand?.first
            if (brand != null && logo != null) {
                // 19 Dec 2026: bigger (up to 140 × 44, was 110 × 30), as on the phones.
                val k = minOf(140f / logo.width, 44f / logo.height); val bw = logo.width * k; val bh = logo.height * k
                cs!!.drawImage(LosslessFactory.createFromImage(doc, logo), L, H - 16f - (44 - bh) / 2 - bh, bw, bh)
                text(brand.second.let { if (it.length > 34) it.take(33) + "…" else it }, L + bw + 10, 43f, 13.5f, b)
            } else {
                val mark = runCatching { ImageIO.read(PdfMaker::class.java.getResourceAsStream("/logo.png")) }.getOrNull()
                if (mark != null) cs!!.drawImage(LosslessFactory.createFromImage(doc, mark), L, H - 54f, 30f, 30f)
                else { rect(L, 24f, 30f, 30f, AColor(0x5B, 0x5B, 0xF7)); text("iT", L + 7, 45f, 14f, b, AColor.WHITE) }
                text(brand?.second?.takeIf { it.isNotEmpty() } ?: "iTeam", L + 38, 44f, 14f, b)
            }
            text(module, W - L - width(b, module, 12f), 44f, 12f, b, color)
            if (pageNo == 1) runCatching {
                val m = com.google.zxing.qrcode.QRCodeWriter().encode(qrLink, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0)
                val size = 34f; val cell = size / m.width; val x0 = W / 2f - 17; val top0 = 22f
                for (yy in 0 until m.height) for (xx in 0 until m.width) if (m.get(xx, yy)) rect(x0 + xx * cell, top0 + yy * cell, cell + 0.05f, cell + 0.05f, AColor.BLACK)
                text("Scan: open in iTeam", W / 2f + 20, 42f, 6.5f, f, AColor(0x88, 0x88, 0x88))
            }
            cs!!.setStrokingColor(AColor(0xDD, 0xDD, 0xDD)); cs!!.moveTo(L, H - 62f); cs!!.lineTo(W - L, H - 62f); cs!!.stroke()
            text("Made with iTeam · $module · Page $pageNo", L, H - 24f, 8.5f, f, AColor(0x88, 0x88, 0x88))
            y = 82f
            if (pageNo == 1) {
                text(title, L, y + 8, 18f, b); y += 24
                text("Generated " + day(System.currentTimeMillis()) + " " + hm(System.currentTimeMillis()), L, y + 6, 9f, f, AColor(0x88, 0x88, 0x88)); y += 22
            }
        }
        header()

        // Big, plain numbers first: what a reader wants at a glance.
        if (summary.isNotEmpty()) {
            val per = minOf(summary.size, 6); val gap = 8f; val bw = (W - 2 * L - gap * (per - 1)) / per; val bh = 46f
            summary.chunked(per).forEach { row ->
                if (y + bh > H - 50) header()
                row.forEachIndexed { i, (label, value) ->
                    val x = L + i * (bw + gap)
                    rect(x, y, bw, bh, AColor(0xF4, 0xF4, 0xF8)); rect(x, y, 3f, bh, color)
                    text(value, x + 10, y + 22, 15f, b); text(label, x + 10, y + 37, 8.5f, f, AColor(0x66, 0x66, 0x70))
                }
                y += bh + 10
            }
            y += 4
        }
        if (legend.isNotEmpty()) {
            var x = L
            text("Key:", x, y + 9, 9f, b); x += width(b, "Key:", 9f) + 8
            for ((label, c) in legend) {
                val w = width(f, label, 8.5f) + 22
                if (x + w > W - L) { x = L; y += 14 }
                rect(x, y + 1.5f, 10f, 10f, c); text(label, x + 13, y + 9.5f, 8.5f, f, AColor(0x33, 0x33, 0x33)); x += w + 6
            }
            y += 20
        }

        val usable = charts.filter { it.usable }
        if (usable.isNotEmpty()) {
            val cw = (W - 2 * L - 12) / 2; val chh = 160f
            usable.chunked(2).forEach { row ->
                if (y + chh > H - 50) header()
                row.forEachIndexed { i, ch -> drawChart(cs!!, ch, L + i * (cw + 12), y, cw, chh, f, b, ::txt, color) }
                y += chh + 14
            }
            y += 4
        }
        for (raw in lines) {
            val head = raw.startsWith("## "); val font = if (head) b else f; val size = if (head) 13f else 10.5f
            val words = raw.removePrefix("## ").split(" "); var line = ""; val out = mutableListOf<String>()
            for (wd in words) { val t = if (line.isEmpty()) wd else "$line $wd"; if (width(font, t, size) > W - 2 * L) { out += line; line = wd } else line = t }
            out += line
            if (head) y += 8
            for (l in out) { if (y > H - 50) header(); text(l, L, y, size, font); y += size + 5 }
        }
        for (t in tables) {
            val total = t.widths.sum(); val tw = W - 2 * L
            val cols = t.widths.map { it / total * tw }
            val size = t.size; val rowH = size + 9f
            fun fit(s: String, font: PDFont, w: Float): String { var v = s; while (v.isNotEmpty() && width(font, v, size) > w - 6) v = v.dropLast(1); return if (v.length < s.length && v.length > 1) v.dropLast(1) + "…" else v }
            fun headRow() {
                rect(L, y, tw, rowH, color); var x = L
                t.head.forEachIndexed { i, h -> val c = fit(h, b, cols[i]); val tx = if (i == 0 || !t.centre) x + 4 else x + (cols[i] - width(b, c, size)) / 2; text(c, tx, y + rowH - 6, size, b, AColor.WHITE); x += cols[i] }
                y += rowH
            }
            if (y + 22 + rowH * 3 > H - 50) header()
            if (t.title.isNotEmpty()) { y += 6; text(t.title, L, y + 10, 12.5f, b); y += 18 }
            headRow()
            t.rows.forEachIndexed { r, row ->
                if (y + rowH > H - 46) { header(); headRow() }
                val bold = t.boldLast && r == t.rows.lastIndex
                rect(L, y, tw, rowH, if (bold) AColor(0xEC, 0xEC, 0xF4) else if (r % 2 == 0) AColor.WHITE else AColor(0xF7, 0xF7, 0xFA))
                var x = L
                row.forEachIndexed { i, cell ->
                    val fill = t.cellColor(r, i, cell)
                    if (fill != null) rect(x + 1, y + 1, cols[i] - 2, rowH - 2, fill)
                    val font = if (bold || i == 0) b else f
                    val c = fit(cell, font, cols[i])
                    var col = if (fill != null) t.cellText(fill) else AColor(0x22, 0x22, 0x22)
                    if (t.statusColumn == i) col = statusInk(cell)
                    val tx = if (i == 0 || !t.centre) x + 4 else x + (cols[i] - width(font, c, size)) / 2
                    text(c, tx, y + rowH - 6, size, font, col); x += cols[i]
                }
                cs!!.setStrokingColor(AColor(0xE4, 0xE4, 0xEA)); cs!!.moveTo(L, H - y - rowH); cs!!.lineTo(L + tw, H - y - rowH); cs!!.stroke()
                y += rowH
            }
            if (t.note.isNotEmpty()) { y += 4; text(t.note, L, y + 9, 8.5f, f, AColor(0x77, 0x77, 0x80)); y += 14 }
            y += 12
        }
        cs?.close()
        val dir = File(Pc.dataDir, "PDF").apply { mkdirs() }
        val name = "$module – $title".replace(Regex("[\\\\/:*?\"<>|]"), "-").take(120)
        var file = File(dir, "$name.pdf"); var n = 2
        while (file.exists() && !file.delete()) { file = File(dir, "$name ($n).pdf"); n++ }   // still open in a PDF viewer: a new name
        doc.save(file); doc.close()
        if (open) runCatching { java.awt.Desktop.getDesktop().open(file) }
        return file
    }

    /** Segoe UI (has ₹) from Windows; else Arial; else the built-in Helvetica with "Rs.". */
    private fun loadFonts(doc: PDDocument): Triple<PDFont, PDFont, Boolean> {
        val dir = File((System.getenv("WINDIR") ?: "C:\\Windows") + "\\Fonts")
        for ((reg, bold) in listOf("segoeui.ttf" to "segoeuib.ttf", "arial.ttf" to "arialbd.ttf", "Nirmala.ttc" to "Nirmala.ttc")) {
            val r = File(dir, reg); val bb = File(dir, bold)
            if (r.exists() && bb.exists() && reg.endsWith(".ttf")) runCatching { return Triple(PDType0Font.load(doc, r), PDType0Font.load(doc, bb), true) }
        }
        return Triple(PDType1Font(Standard14Fonts.FontName.HELVETICA), PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), false)
    }

    private val palette = listOf(AColor(0x5B, 0x5B, 0xF7), AColor(0xE5, 0x48, 0x4D), AColor(0x2E, 0xB8, 0x72), AColor(0xF5, 0x9E, 0x0B),
        AColor(0x8B, 0x5C, 0xF6), AColor(0x06, 0xB6, 0xD4), AColor(0x94, 0xA3, 0xB8))

    private fun drawChart(cs: PDPageContentStream, ch: ChartData, x: Float, top: Float, w: Float, h: Float, f: PDFont, b: PDFont, txt: (String) -> String, accent: AColor) {
        // Fixed colours per label when the chart has them (attendance: green = present, red = absent…).
        val cols = ch.colors?.map { AColor((it shr 16 and 0xFF).toInt(), (it shr 8 and 0xFF).toInt(), (it and 0xFF).toInt()) }?.ifEmpty { null } ?: (listOf(accent) + palette.drop(1))
        fun text(s: String, xx: Float, tt: Float, size: Float, font: PDFont = f, c: AColor = AColor.DARK_GRAY) {
            cs.beginText(); cs.setFont(font, size); cs.setNonStrokingColor(c); cs.newLineAtOffset(xx, H - tt)
            cs.showText(txt(s).filter { chh -> runCatching { font.encode(chh.toString()); true }.getOrDefault(false) }); cs.endText()
        }
        cs.setNonStrokingColor(AColor(0xF6, 0xF6, 0xF8)); cs.addRect(x, H - top - h, w, h); cs.fill()
        text(ch.title, x + 10, top + 16, 10f, b, AColor.BLACK)
        val px = x + 12; val pTop = top + 28; val pw = w - 24; val ph = h - 52
        when (ch.kind) {
            ChartData.Kind.BAR -> {
                val max = (ch.values + (ch.values2 ?: emptyList())).maxOrNull()?.takeIf { it > 0 } ?: 1.0
                val n = ch.labels.size.coerceAtLeast(1); val slot = pw / n; val series = if (ch.values2 != null) 2 else 1
                val bw = (slot * 0.7f) / series
                ch.labels.forEachIndexed { i, l ->
                    listOfNotNull(ch.values.getOrNull(i), ch.values2?.getOrNull(i)).forEachIndexed { s, v ->
                        val bh = (v / max * ph).toFloat()
                        cs.setNonStrokingColor(cols[s]); cs.addRect(px + i * slot + slot * 0.15f + s * bw, H - (pTop + ph), bw - 1f, bh); cs.fill()
                    }
                    text(l.take(8), px + i * slot + 2, pTop + ph + 12, 7f)
                }
            }
            ChartData.Kind.LINE -> {
                val max = (ch.values + (ch.values2 ?: emptyList())).maxOrNull()?.takeIf { it > 0 } ?: 1.0
                listOfNotNull(ch.values, ch.values2).forEachIndexed { s, vals ->
                    if (vals.size < 2) return@forEachIndexed
                    val step = pw / (vals.size - 1)
                    cs.setStrokingColor(cols[s]); cs.setLineWidth(1.6f)
                    vals.forEachIndexed { i, v -> val xx = px + i * step; val yy = H - (pTop + ph) + (v / max * ph).toFloat(); if (i == 0) cs.moveTo(xx, yy) else cs.lineTo(xx, yy) }
                    cs.stroke()
                }
                val every = (ch.labels.size / 6).coerceAtLeast(1)
                ch.labels.forEachIndexed { i, l -> if (i % every == 0) text(l.take(6), px + i * pw / (ch.labels.size - 1).coerceAtLeast(1) - 6, pTop + ph + 12, 7f) }
            }
            ChartData.Kind.PIE -> {
                val total = ch.values.sum().takeIf { it > 0 } ?: 1.0
                val r = minOf(ph, pw * 0.45f) / 2f; val cx = px + r + 2; val cy = H - (pTop + ph / 2f)
                var a0 = 90.0
                ch.values.forEachIndexed { i, v ->
                    val sweep = v / total * 360.0
                    cs.setNonStrokingColor(cols[i % cols.size]); cs.moveTo(cx, cy)
                    val steps = (sweep / 4).toInt().coerceAtLeast(2)
                    for (k in 0..steps) { val ang = Math.toRadians(a0 - sweep * k / steps); cs.lineTo(cx + (r * cos(ang)).toFloat(), cy + (r * sin(ang)).toFloat()) }
                    cs.closePath(); cs.fill(); a0 -= sweep
                }
                ch.labels.take(7).forEachIndexed { i, l ->
                    val ly = pTop + 8 + i * 12f
                    cs.setNonStrokingColor(cols[i % cols.size]); cs.addRect(cx + r + 12, H - ly, 7f, 7f); cs.fill()
                    text("$l  ${Math.round(ch.values[i] / total * 100)}%", cx + r + 23, ly, 7.5f)
                }
            }
        }
    }
}


private fun statusInk(s: String) = when (s) { "Done", "Present", "Approved" -> AColor(0x1E, 0x8E, 0x3E); "Overdue", "Absent", "Rejected" -> AColor(0xC6, 0x28, 0x28); "In progress" -> AColor(0x3B, 0x5B, 0xDB); else -> AColor(0xB2, 0x6A, 0x00) }

/**
 * A real table in a PDF: a coloured header row (repeated on each new page), striped rows, cells cut with "…" instead of
 * running over. [cellFill] colours a cell (the attendance register uses it for P / A / L…).
 */
class PdfTable(
    val title: String, val head: List<String>, val rows: List<List<String>>, val widths: List<Float> = head.map { 1f },
    val statusColumn: Int = -1, val size: Float = 9f, val centre: Boolean = true, val boldLast: Boolean = false, val note: String = "",
    val cellFill: ((row: Int, col: Int, value: String) -> AColor?)? = null,
) {
    fun cellColor(r: Int, c: Int, v: String) = cellFill?.invoke(r, c, v)
    fun cellText(fill: AColor): AColor = if ((fill.red * 299 + fill.green * 587 + fill.blue * 114) / 1000 < 150) AColor.WHITE else AColor(0x22, 0x22, 0x22)
}
