package com.jondhale.iteam

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted backup for Android: everything (chats, tasks, modules, files, keys) in one file,
 * locked with the user's backup password. Saved wherever the user picks — Google Drive, OneDrive,
 * Dropbox, phone storage — through Android's own "Save to" screen. Nobody can open it without the password.
 * File: "ITMB" magic, version 1, 16-byte salt, 12-byte nonce, then AES-256-GCM(zip).
 */
object Backup {
    private val MAGIC = "ITMB".toByteArray()
    private const val ROUNDS = 210_000

    private fun key(password: String, salt: ByteArray): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(f.generateSecret(PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).encoded, "AES")
    }

    // 18 Dec 2026: Android's own AES-GCM keeps the WHOLE backup in memory until the end ("Failed to allocate a 221159216
    // byte allocation … OOM": no backup since 16 Dec on a large phone). Bouncy Castle's GCM streams a piece at a time.
    // Same file format (AES-256-GCM, 128-bit tag), so old backups still open and new ones open on old builds and on the PC.
    // A wrong password or a damaged file still fails: the tag is checked at the end, and restore writes to a temp folder first.
    private fun gcm(encrypt: Boolean, key: SecretKeySpec, nonce: ByteArray) =
        org.bouncycastle.crypto.modes.GCMBlockCipher.newInstance(org.bouncycastle.crypto.engines.AESEngine.newInstance()).apply {
            init(encrypt, org.bouncycastle.crypto.params.AEADParameters(org.bouncycastle.crypto.params.KeyParameter(key.encoded), 128, nonce))
        }
    private fun gcmOut(out: OutputStream, key: SecretKeySpec, nonce: ByteArray): OutputStream =
        org.bouncycastle.crypto.io.CipherOutputStream(out, gcm(true, key, nonce))
    private fun gcmIn(input: InputStream, key: SecretKeySpec, nonce: ByteArray): InputStream =
        org.bouncycastle.crypto.io.CipherInputStream(input, gcm(false, key, nonce))

    fun write(ctx: Context, store: Store, out: OutputStream, password: String, progress: (Float) -> Unit = {}) {
        store.flush()       // the backup copies the file on disk: it must hold everything up to this moment
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        out.write(MAGIC); out.write(1); out.write(salt); out.write(nonce)
        // "data" = chats, tasks and module data without media files (photos/videos/files kept on the phone, wallpapers).
        val dataOnly = store.pref("backup.include", "all") == "data"
        val mediaDirs = setOf("media", "files", "wall", "att", "blobs", "cache")
        val files = ctx.filesDir.walkTopDown().filter { f ->
            f.isFile && !f.name.endsWith(".tmp") &&
                !(dataOnly && f.relativeTo(ctx.filesDir).path.substringBefore('/').let { it in mediaDirs && f.parentFile != ctx.filesDir })
        }.toList()
        val total = files.sumOf { it.length() }.coerceAtLeast(1)
        var done = 0L
        ZipOutputStream(gcmOut(out, key(password, salt), nonce)).use { zip ->
            zip.putNextEntry(ZipEntry("secrets.json"))
            zip.write(JSONObject(store.exportSecrets()).toString().toByteArray()); zip.closeEntry()
            for (f in files) {
                zip.putNextEntry(ZipEntry("files/" + f.relativeTo(ctx.filesDir).path))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                done += f.length(); progress(done.toFloat() / total)
            }
        }
    }

    /** Restores a backup. Wrong password -> throws "Wrong backup password". The app restarts afterwards. */
    fun restore(ctx: Context, store: Store, input: InputStream, password: String) {
        val head = ByteArray(5 + 16 + 12)
        var n = 0; while (n < head.size) { val r = input.read(head, n, head.size - n); if (r < 0) break; n += r }
        if (n < head.size || !head.copyOfRange(0, 4).contentEquals(MAGIC)) throw IllegalArgumentException("This isn't an iTeam backup file")
        val salt = head.copyOfRange(5, 21); val nonce = head.copyOfRange(21, 33)
        // Decrypt fully into a temp folder first, so a wrong password never touches current data.
        val tmp = File(ctx.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        var secrets: Map<String, String> = emptyMap()
        try {
            ZipInputStream(gcmIn(input, key(password, salt), nonce)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name == "secrets.json") {
                        val o = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                        secrets = o.keys().asSequence().associateWith { o.getString(it) }
                    } else if (e.name.startsWith("files/") && !e.name.contains("..")) {
                        File(tmp, e.name.removePrefix("files/")).apply { parentFile?.mkdirs() }.outputStream().use { zip.copyTo(it) }
                    }
                }
            }
        } catch (e: Exception) { tmp.deleteRecursively(); throw IllegalArgumentException("Wrong backup password, or the file is damaged") }
        if (secrets["identity.v1"] == null) { tmp.deleteRecursively(); throw IllegalArgumentException("Backup is incomplete") }
        // From here the files on disk are the restored ones. The app still holds the old data in memory until it
        // restarts: a save in that gap (a message arriving, a tab change) used to write the old data over the restore.
        store.freeze()
        ctx.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        tmp.copyRecursively(ctx.filesDir, overwrite = true); tmp.deleteRecursively()
        store.importSecrets(secrets)
    }

    /** Daily backup to the place the user chose and to the private server. The work runs in BackupService (a
     *  foreground service): here, inside the 15-minute mailbox check, a large backup never finished and left an empty
     *  or broken file where yesterday's good backup had been (16 Dec 2026). */
    fun autoIfDue(ctx: Context) = BackupService.autoIfDue(ctx)
}
