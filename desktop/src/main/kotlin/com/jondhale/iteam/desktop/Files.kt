package com.jondhale.iteam.desktop

import com.jondhale.iteam.*
import java.io.File
import javax.imageio.ImageIO

/**
 * Files on the PC, the same way as the phones (android/…/Media.kt): each file gets its own key, is encrypted here and
 * uploaded once; the message or task carries the reference. Opening one downloads it, decrypts it and keeps a copy in
 * the iTeam data folder (Files), then opens it with the PC's own app.
 */
object Files {
    class Prepared(val att: Att, val blob: Pair<String, ByteArray>)

    private fun mime(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "gif" -> "image/gif"; "webp" -> "image/webp"; "heic" -> "image/heic"
        "pdf" -> "application/pdf"; "doc" -> "application/msword"; "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"; "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "csv" -> "text/csv"; "txt" -> "text/plain"; "mp4" -> "video/mp4"; "mov" -> "video/quicktime"; "mp3" -> "audio/mpeg"; "m4a" -> "audio/mp4"
        "zip" -> "application/zip"; else -> "application/octet-stream"
    }

    /** Up to 100 MB a file, like the phones. */
    fun prepare(f: File): Prepared {
        require(f.length() <= 100L * 1024 * 1024) { "${f.name} is over 100 MB." }
        val plain = f.readBytes(); val m = mime(f.name)
        val image = m.startsWith("image/") && m != "image/heic"
        var w: Double? = null; var h: Double? = null; var thumb: ByteArray? = null
        if (image) runCatching {
            val img = ImageIO.read(f)
            w = img.width.toDouble(); h = img.height.toDouble()
            val k = 320.0 / maxOf(img.width, img.height)
            val tw = maxOf(1, (img.width * minOf(k, 1.0)).toInt()); val th = maxOf(1, (img.height * minOf(k, 1.0)).toInt())
            val small = java.awt.image.BufferedImage(tw, th, java.awt.image.BufferedImage.TYPE_INT_RGB)
            small.createGraphics().apply { setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR); drawImage(img, 0, 0, tw, th, null); dispose() }
            thumb = java.io.ByteArrayOutputStream().also { ImageIO.write(small, "jpg", it) }.toByteArray()
        }
        val key = E2E.newKey(); val blob = "B" + newID()
        val att = Att(newID(), blob, E2E.b64(key), f.name, m, plain.size, if (image) "image" else if (m.startsWith("video/")) "video" else "file", w, h, thumb?.let { E2E.b64(it) }, null)
        return Prepared(att, blob to E2E.seal(plain, key))
    }

    /** Picks files with the Windows file window. */
    fun pick(title: String = "Choose files"): List<File> {
        val ch = javax.swing.JFileChooser().apply { dialogTitle = title; isMultiSelectionEnabled = true }
        return if (ch.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) ch.selectedFiles.toList() else emptyList()
    }

    private val dir get() = File(Pc.dataDir, "Files").apply { mkdirs() }

    private fun path(att: Att) = File(dir, att.blob + "-" + att.name.replace(Regex("[\\\\/:*?\"<>|]"), "-"))
    /** The kept copy only if this PC already has it (no download). */
    fun kept(att: Att): File? = path(att).takeIf { it.exists() && it.length() > 0 }

    /** The kept copy of a file (downloads and decrypts it the first time). */
    fun local(att: Att): File {
        val f = path(att)
        if (f.exists() && f.length() > 0) return f
        val sealed = Engine.sync.cloudKit.downloadBlob(att.blob)
        f.writeBytes(E2E.open(sealed, E2E.unb64(att.key)))
        return f
    }

    fun open(att: Att) = bg { val f = local(att); java.awt.Desktop.getDesktop().open(f) }

    fun size(n: Int): String = when { n >= 1_048_576 -> String.format("%.1f MB", n / 1_048_576.0); n >= 1024 -> "${n / 1024} KB"; else -> "$n B" }
}
