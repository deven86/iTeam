package com.jondhale.iteam.desktop

import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Brings an Android backup (Settings → Backup on the phone: "ITMB", AES-256-GCM, PBKDF2 210,000 rounds — same format as
 * android/…/Backup.kt) onto this PC. The PC keeps its own server sign-in: copying the phone's device ID would make the
 * phone and the PC take each other's messages.
 */
object PcRestore {
    private val MAGIC = "ITMB".toByteArray()
    /** Secrets that belong to this PC, never taken from the phone's backup. */
    private val pcOwn = listOf("ck.web", "relay.device", "relay.seq", "relay.acked", "relay.user", "relay.push")
    /** Phone-only settings that mean nothing on a PC. */
    private val phoneOnly = listOf("backup.uri", "backup.tried", "nearby.until")

    fun restore(input: InputStream, password: String) {
        val store = Engine.store
        val head = ByteArray(5 + 16 + 12)
        var n = 0; while (n < head.size) { val r = input.read(head, n, head.size - n); if (r < 0) break; n += r }
        if (n < head.size || !head.copyOfRange(0, 4).contentEquals(MAGIC))
            throw IllegalArgumentException("This isn't an iTeam backup file. Make one on a phone (Settings → Backup) or a PC (Settings → Storage & backup).")
        val salt = head.copyOfRange(5, 21); val nonce = head.copyOfRange(21, 33)
        val key = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, 210_000, 256)).encoded, "AES")
        // Bouncy Castle streams; Java's own GCM would hold the whole backup in memory first.
        val gcm = org.bouncycastle.crypto.modes.GCMBlockCipher.newInstance(org.bouncycastle.crypto.engines.AESEngine.newInstance()).apply {
            init(false, org.bouncycastle.crypto.params.AEADParameters(org.bouncycastle.crypto.params.KeyParameter(key.encoded), 128, nonce))
        }

        val dir = Pc.dataDir
        val tmp = File(dir, "restore-tmp").apply { deleteRecursively(); mkdirs() }
        var secrets: Map<String, String> = emptyMap()
        try {
            ZipInputStream(org.bouncycastle.crypto.io.CipherInputStream(input, gcm)).use { zip ->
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
        } catch (e: Exception) { tmp.deleteRecursively(); throw IllegalArgumentException("Wrong backup password, or the file is damaged.") }
        finish(tmp, secrets)
    }

    /** The full copy of a PC's second backup (an "iTeam Backup" folder, or the folder that holds it). */
    fun restoreFolder(folder: File, password: String) {
        val root = listOf(folder, File(folder, PcAutoBackup.FOLDER), folder.parentFile).firstOrNull { it != null && PcMirror.exists(it) }
            ?: throw IllegalArgumentException("This folder has no full copy. Choose the \"${PcAutoBackup.FOLDER}\" folder of your second backup.")
        val tmp = File(Pc.dataDir, "restore-tmp").apply { deleteRecursively(); mkdirs() }
        val secrets = try { PcMirror.restoreInto(root, password, tmp) } catch (e: IllegalArgumentException) { tmp.deleteRecursively(); throw e }
            catch (e: Exception) { tmp.deleteRecursively(); throw IllegalArgumentException("The backup folder could not be read (${e.message}).") }
        finish(tmp, secrets)
    }

    private fun finish(tmp: File, secrets: Map<String, String>) {
        val store = Engine.store
        val dir = Pc.dataDir
        if (secrets["identity.v1"] == null) { tmp.deleteRecursively(); throw IllegalArgumentException("This backup is incomplete.") }
        val owner = secrets["me"].orEmpty()
        if (store.me.isNotEmpty() && owner.isNotEmpty() && owner != store.me) {
            tmp.deleteRecursively()
            throw IllegalArgumentException("This backup belongs to another iTeam account. Sign in on this PC with the Google account used on that phone.")
        }

        val keep = pcOwn.associateWith { store.secret(it) }
        Engine.stop()
        store.freeze()
        dir.listFiles()?.forEach { f ->
            if (f.name != "location.txt" && f.name != "restore-tmp" && !f.name.startsWith("iteam.keys")) f.deleteRecursively()
        }
        tmp.listFiles()?.forEach { it.copyRecursively(File(dir, it.name), overwrite = true) }
        tmp.deleteRecursively()
        store.importSecrets(secrets.filterKeys { it !in pcOwn && it !in phoneOnly })
        keep.forEach { (k, v) -> store.setSecret(k, v) }
    }
}
