package com.jondhale.iteam.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import java.awt.image.BufferedImage
import java.io.File

// ✨ Scan & fill on the PC (20 Dec 2026): a PDF with text is read on this PC; a photo or scanned page is read by the
// person's own AI (ChatGPT, Claude or Gemini read pictures). The values go into the form; nothing is saved until Save.

object PcScanRead {
    /** The picture as a JPEG of at most 1600 px (enough to read, small to send). */
    fun jpeg(src: BufferedImage): ByteArray {
        val k = minOf(1.0, 1600.0 / maxOf(src.width, src.height))
        val w = maxOf(1, (src.width * k).toInt()); val h = maxOf(1, (src.height * k).toInt())
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.color = java.awt.Color.WHITE; g.fillRect(0, 0, w, h)
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.drawImage(src, 0, 0, w, h, null); g.dispose()
        val bos = java.io.ByteArrayOutputStream()
        val wr = javax.imageio.ImageIO.getImageWritersByFormatName("jpg").next()
        val p = wr.defaultWriteParam; p.compressionMode = javax.imageio.ImageWriteParam.MODE_EXPLICIT; p.compressionQuality = 0.85f
        javax.imageio.ImageIO.createImageOutputStream(bos).use { ios -> wr.output = ios; wr.write(null, javax.imageio.IIOImage(out, null, null), p) }
        wr.dispose()
        return bos.toByteArray()
    }
    fun pdfText(f: File): String = org.apache.pdfbox.Loader.loadPDF(f).use { doc ->
        org.apache.pdfbox.text.PDFTextStripper().apply { startPage = 1; endPage = minOf(5, doc.numberOfPages) }.getText(doc) }
    fun pdfImage(f: File): BufferedImage = org.apache.pdfbox.Loader.loadPDF(f).use { doc -> org.apache.pdfbox.rendering.PDFRenderer(doc).renderImageWithDPI(0, 150f) }

    fun read(f: File, spec: ScanSpec): ScanFill.Result {
        val store = Engine.store
        if (f.extension.equals("pdf", true)) {
            val text = runCatching { pdfText(f) }.getOrDefault("")
            if (text.trim().length > 40) return ScanFill.fill(store, text, spec)
            return ScanFill.fillImage(store, jpeg(pdfImage(f)), spec)
        }
        val img = runCatching { javax.imageio.ImageIO.read(f) }.getOrNull() ?: throw Exception("That file isn't a picture or PDF iTeam can read (use JPG, PNG or PDF).")
        return ScanFill.fillImage(store, jpeg(img), spec)
    }
}

/** The ✨ button for a form: hidden unless AI is on and Scan & fill is allowed (as on the phones). */
@Composable
fun ScanButtonPc(spec: ScanSpec, onApply: (ScanOutput) -> Unit) {
    if (!ScanFill.allowed(Engine.store)) return
    var open by remember { mutableStateOf(false) }
    SoftBtn("✨ " + spec.title + " (photo or PDF)") { open = true }
    Spacer(Modifier.height(10.dp))
    if (open) ScanSheetPc(spec, { open = false }, onApply)
}

@Composable
private fun ScanSheetPc(spec: ScanSpec, onClose: () -> Unit, onApply: (ScanOutput) -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ScanFill.Result?>(null) }
    var err by remember { mutableStateOf("") }
    Sheet("✨ " + spec.title, onClose, 640) {
        val r = result
        if (r == null) {
            Text("Choose a photo, scan or PDF of the paper. A PDF with text is read on this PC; a picture is read by your own AI (Settings → AI assistant). Nothing is saved until you save the form.",
                color = Look.ink, fontSize = 14.sp)
            if (!ScanFill.aiReady(Engine.store)) Text("AI isn't ready: only PDFs with text can be read, with simple rules. Set up AI in Settings → AI assistant.", color = Look.orangeText, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            ButtonBar {
                SoftBtn("Cancel") { onClose() }
                Btn(if (busy) "Reading the paper…" else "Choose a photo or PDF…", enabled = !busy) {
                    val f = Files.pick("The paper (photo, scan or PDF)").firstOrNull() ?: return@Btn
                    busy = true; err = ""
                    Thread { try { result = PcScanRead.read(f, spec) } catch (e: Exception) { err = e.message ?: "Couldn't read it." } finally { busy = false } }.start()
                }
            }
        } else {
            r.note?.let { Text(it, color = Look.orangeText, fontSize = 13.sp) }
            Text(if (r.usedAI) "Read with AI — check each value:" else "Read on this PC — check each value:", color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            val shown = spec.fields.filter { r.out.values[it.key].orEmpty().isNotBlank() }
            if (shown.isEmpty()) Text("Nothing on the paper matched this form. Try a clearer picture.", color = Look.soft, fontSize = 13.sp)
            shown.forEach { f -> InfoLine(f.label, r.out.values[f.key].orEmpty().take(300)) }
            Text("AI can be wrong — check before saving.", color = Look.soft, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            ButtonBar { SoftBtn("Scan again") { result = null }; Btn("Fill the form", enabled = shown.isNotEmpty()) { onApply(r.out); onClose() } }
        }
    }
}
