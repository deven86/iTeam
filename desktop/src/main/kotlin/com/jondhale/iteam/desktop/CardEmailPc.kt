package com.jondhale.iteam.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File

// 20 Dec 2026, as on the phones: My business card (details + the iTeam QR that adds you) and Email drafts
// (written in iTeam, sent through Gmail or the PC's mail app with the files attached).

object PcCard {
    fun render(name: String, title: String, company: String, phone: String, email: String, link: String): BufferedImage {
        val w = 1050; val h = 630
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = java.awt.Color.WHITE; g.fillRect(0, 0, w, h)
        g.paint = java.awt.GradientPaint(0f, 0f, java.awt.Color(0x6C3EF4), w.toFloat(), h.toFloat(), java.awt.Color(0xB794F6))
        g.fill(java.awt.geom.RoundRectangle2D.Float(0f, 0f, w.toFloat(), h.toFloat(), 60f, 60f))
        g.color = java.awt.Color.WHITE
        var y = 110
        fun line(t: String, size: Int, bold: Boolean = false) {
            if (t.isBlank()) return
            var s = size
            do { g.font = java.awt.Font("Segoe UI", if (bold) java.awt.Font.BOLD else java.awt.Font.PLAIN, s); s -= 2 } while (g.fontMetrics.stringWidth(t) > 570 && s > 16)
            g.drawString(t, 60, y); y += (g.font.size * 1.35).toInt()
        }
        line(name, 64, true); line(title, 38); line(company, 40, true); y += 20
        line(phone, 34); line(email, 34)
        g.font = java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 28); g.drawString("Chat with me on iTeam", 60, h - 50)
        runCatching {
            val m = com.google.zxing.qrcode.QRCodeWriter().encode(link, com.google.zxing.BarcodeFormat.QR_CODE, 320, 320)
            g.color = java.awt.Color.WHITE; g.fill(java.awt.geom.RoundRectangle2D.Float(w - 400f, 140f, 340f, 340f, 30f, 30f))
            for (x in 0 until m.width) for (yy in 0 until m.height) if (m.get(x, yy)) img.setRGB(w - 390 + x, 150 + yy, 0)
        }
        g.dispose(); return img
    }
}

private class ImageSelection(val img: java.awt.Image) : java.awt.datatransfer.Transferable {
    override fun getTransferDataFlavors() = arrayOf(java.awt.datatransfer.DataFlavor.imageFlavor)
    override fun isDataFlavorSupported(f: java.awt.datatransfer.DataFlavor) = f == java.awt.datatransfer.DataFlavor.imageFlavor
    override fun getTransferData(f: java.awt.datatransfer.DataFlavor): Any = img
}

@Composable
fun BusinessCardSheet(onClose: () -> Unit) {
    val st = Engine.store
    var title by remember { mutableStateOf(st.pref("card.title")) }
    var company by remember { mutableStateOf(st.pref("card.company")) }
    var phone by remember { mutableStateOf(st.pref("card.phone")) }
    var email by remember { mutableStateOf(st.pref("card.email")) }
    val link = remember { runCatching { Engine.sync.inviteLink() }.getOrDefault("https://iteamchat.in") }
    val card = remember(title, company, phone, email) { PcCard.render(st.myName.ifBlank { "Me" }, title, company, phone, email, link) }
    fun save() { st.setPref("card.title", title); st.setPref("card.company", company); st.setPref("card.phone", phone); st.setPref("card.email", email) }
    Sheet("My business card", { save(); onClose() }, 900) {
        Row {
            Column(Modifier.weight(1f)) {
                Field(title, { title = it }, "Title (e.g. Advocate, Director)", Modifier.fillMaxWidth(), label = "Title"); Spacer(Modifier.height(8.dp))
                Field(company, { company = it }, "Company / firm", Modifier.fillMaxWidth(), label = "Company / firm"); Spacer(Modifier.height(8.dp))
                Field(phone, { phone = it }, "Phone", Modifier.fillMaxWidth(), label = "Phone"); Spacer(Modifier.height(8.dp))
                Field(email, { email = it }, "Email", Modifier.fillMaxWidth(), label = "Email")
                Text("The QR adds you on iTeam. Your name comes from Settings → My profile.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.width(20.dp))
            Image(card.toComposeImageBitmap(), "Business card", Modifier.width(420.dp).height(252.dp).clip(RoundedCornerShape(14.dp)))
        }
        ButtonBar {
            SoftBtn("Copy picture") { save(); runCatching { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(ImageSelection(card), null) }; Toast.show("Card copied — paste it into WhatsApp, email or a document") }
            Btn("Save as picture…") {
                save()
                val ch = javax.swing.JFileChooser().apply { dialogTitle = "Save the business card"; selectedFile = File("Business card.png") }
                if (ch.showSaveDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                    val out = ch.selectedFile.let { if (it.name.endsWith(".png", true)) it else File(it.path + ".png") }
                    runCatching { javax.imageio.ImageIO.write(card, "png", out) }.onSuccess { Toast.show("Saved: ${out.name}") }.onFailure { Toast.show("Couldn't save the picture", ok = false) }
                }
            }
        }
    }
}

// ───────────────────────── Email drafts ─────────────────────────

object PcEmail {
    private val dir get() = File(Pc.dataDir, "email_drafts").apply { mkdirs() }
    fun all(): List<JSONObject> = runCatching { JSONArray(Engine.store.pref("email.drafts").ifBlank { "[]" }).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }
        .getOrDefault(emptyList()).sortedByDescending { it.optLong("updated") }
    fun save(d: JSONObject) {
        d.put("updated", System.currentTimeMillis())
        Engine.store.setPref("email.drafts", JSONArray(listOf(d) + all().filter { it.optString("id") != d.optString("id") }).toString())
    }
    fun delete(d: JSONObject) {
        files(d).forEach { File(dir, it).delete() }
        Engine.store.setPref("email.drafts", JSONArray(all().filter { it.optString("id") != d.optString("id") }).toString())
    }
    fun files(d: JSONObject): List<String> = d.optJSONArray("files")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
    fun keep(f: File): String? = runCatching { val n = java.util.UUID.randomUUID().toString().take(6) + "-" + f.name; f.copyTo(File(dir, n)); n }.getOrNull()
    fun display(n: String) = n.substringAfter('-')
    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun b64(s: String) = java.util.Base64.getEncoder().encodeToString(s.toByteArray())
    private fun word(s: String) = if (s.all { it.code in 32..126 }) s else "=?UTF-8?B?${b64(s)}?="

    /** Gmail in the browser with the address, subject and message filled in. Gmail's web link can't carry files,
     *  so they open in a folder next to it to drag in. */
    fun gmail(d: JSONObject) {
        val url = "https://mail.google.com/mail/?view=cm&fs=1&to=${enc(d.optString("to"))}&cc=${enc(d.optString("cc"))}&su=${enc(d.optString("subject"))}&body=${enc(d.optString("body"))}"
        java.awt.Desktop.getDesktop().browse(java.net.URI(url))
        val fs = files(d).map { File(dir, it) }.filter { it.exists() }
        if (fs.isNotEmpty()) {
            val out = File(dir, "to-attach-" + d.optString("id").take(8)).apply { deleteRecursively(); mkdirs() }
            fs.forEach { it.copyTo(File(out, display(it.name)), overwrite = true) }
            java.awt.Desktop.getDesktop().open(out)
        }
    }

    /** A ready-to-send message file (.eml) with the files attached, opened in the PC's mail app (Outlook opens it as a new email). */
    fun mailApp(d: JSONObject) {
        val b = "iTeam-" + java.util.UUID.randomUUID().toString().take(12)
        val sb = StringBuilder()
        sb.append("X-Unsent: 1\r\n")
        if (d.optString("to").isNotBlank()) sb.append("To: ${d.optString("to")}\r\n")
        if (d.optString("cc").isNotBlank()) sb.append("Cc: ${d.optString("cc")}\r\n")
        sb.append("Subject: ${word(d.optString("subject"))}\r\nMIME-Version: 1.0\r\nContent-Type: multipart/mixed; boundary=\"$b\"\r\n\r\n")
        sb.append("--$b\r\nContent-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n")
        sb.append(java.util.Base64.getMimeEncoder().encodeToString(d.optString("body").toByteArray())).append("\r\n")
        files(d).map { File(dir, it) }.filter { it.exists() }.forEach { f ->
            val n = word(display(f.name))
            sb.append("--$b\r\nContent-Type: application/octet-stream; name=\"$n\"\r\nContent-Disposition: attachment; filename=\"$n\"\r\nContent-Transfer-Encoding: base64\r\n\r\n")
            sb.append(java.util.Base64.getMimeEncoder().encodeToString(f.readBytes())).append("\r\n")
        }
        sb.append("--$b--\r\n")
        val safe = d.optString("subject").replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(60).ifEmpty { "Email" }
        val out = File(dir, "$safe.eml"); out.writeText(sb.toString())
        java.awt.Desktop.getDesktop().open(out)
    }
}

@Composable
fun EmailDraftsGroup() {
    var list by remember { mutableStateOf(PcEmail.all()) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    Group("Email drafts", "Write an email here, attach PDFs and files from any module, and send it through Gmail or your mail app when it's ready.") {
        if (list.isEmpty()) Text("No drafts yet.", color = Look.soft, fontSize = 13.sp)
        list.forEach { d ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Look.accTint.copy(alpha = 0.35f)).androidxClick { editing = d }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.optString("subject").ifBlank { "(no subject)" }, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(d.optString("to").ifBlank { "No recipient yet" } + "  ·  " + dateText(d.optLong("updated")) +
                        (PcEmail.files(d).size.takeIf { it > 0 }?.let { "  ·  📎 $it" } ?: "") +
                        (if (d.optString("sentVia").isNotEmpty()) "  ·  opened in " + d.optString("sentVia") else ""), color = Look.soft, fontSize = 12.sp)
                }
                SoftBtn("Delete", color = Look.redText) { PcEmail.delete(d); list = PcEmail.all() }
            }
        }
        ButtonBar { Btn("✉️ New email") { editing = JSONObject() } }
    }
    editing?.let { e -> EmailDraftSheet(e) { editing = null; list = PcEmail.all() } }
}

@Composable
fun EmailDraftSheet(start: JSONObject, attach: List<File> = emptyList(), onDone: () -> Unit) {
    val d = remember { JSONObject(start.toString()).apply {
        if (optString("id").isEmpty()) put("id", java.util.UUID.randomUUID().toString())
        if (!has("files")) put("files", JSONArray())
        attach.forEach { f -> PcEmail.keep(f)?.let { getJSONArray("files").put(it) } }
        if (optString("subject").isEmpty() && attach.isNotEmpty()) put("subject", attach.first().nameWithoutExtension)
    } }
    var to by remember { mutableStateOf(d.optString("to")) }
    var cc by remember { mutableStateOf(d.optString("cc")) }
    var subject by remember { mutableStateOf(d.optString("subject")) }
    var body by remember { mutableStateOf(d.optString("body")) }
    var files by remember { mutableStateOf(PcEmail.files(d)) }
    fun current() = d.put("to", to.trim()).put("cc", cc.trim()).put("subject", subject).put("body", body).put("files", JSONArray(files))
    Sheet("Email", { PcEmail.save(current()); onDone() }, 820) {
        Field(to, { to = it }, "To (email addresses, separated by commas)", Modifier.fillMaxWidth(), label = "To"); Spacer(Modifier.height(8.dp))
        Field(cc, { cc = it }, "Cc", Modifier.fillMaxWidth(), label = "Cc"); Spacer(Modifier.height(8.dp))
        Field(subject, { subject = it }, "Subject", Modifier.fillMaxWidth(), label = "Subject"); Spacer(Modifier.height(8.dp))
        Field(body, { body = it }, "Message", Modifier.fillMaxWidth(), singleLine = false, minHeight = 220, label = "Message")
        Spacer(Modifier.height(8.dp))
        files.forEach { f -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text("📎 " + PcEmail.display(f), Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
            SoftBtn("Remove") { files = files - f } } }
        SoftBtn("📎 Attach files…") { val add = Files.pick("Files to attach").mapNotNull { PcEmail.keep(it) }; files = files + add }
        Text("Gmail opens in your browser with everything filled in; Gmail's link can't carry files, so they open in a folder next to it to drag in. \"Mail app\" opens a new email with the files already attached (Outlook).",
            color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        ButtonBar {
            SoftBtn("Save draft") { PcEmail.save(current()); Toast.show("Saved"); onDone() }
            SoftBtn("Open in mail app (Outlook)") { val c = current(); c.put("sentVia", "mail app"); PcEmail.save(c); runCatching { PcEmail.mailApp(c) }.onFailure { Toast.show("No mail app could open it — try Gmail", ok = false) }; onDone() }
            Btn("Open in Gmail") { val c = current(); c.put("sentVia", "Gmail"); PcEmail.save(c); runCatching { PcEmail.gmail(c) }.onFailure { Toast.show("Couldn't open the browser", ok = false) }; onDone() }
        }
    }
}
