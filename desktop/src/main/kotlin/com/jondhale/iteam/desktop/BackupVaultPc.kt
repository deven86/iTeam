package com.jondhale.iteam.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

// Backup to a file and the Private server on the PC (20 Dec 2026).
// The backup is the same locked format as Android's (android/…/Backup.kt): "ITMB", version 1, salt, nonce, then
// AES-256-GCM over a zip of secrets.json and files/… — so this PC's Restore opens it. The private server part mirrors
// android/…/PrivateServer.kt: a server line, room made by removing this PC's older copies, upload in 8 MB pieces that
// carry on after a dropped connection, and a check that the server kept the whole file.
// iTeam's own server: only the owner's account may make a space there (the server refuses everyone else); every
// other company connects its own server's line.

object PcBackup {
    private val MAGIC = "ITMB".toByteArray()

    fun write(out: OutputStream, password: String, dataOnly: Boolean, progress: (Float) -> Unit = {}) {
        val store = Engine.store
        store.flush()
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        out.write(MAGIC); out.write(1); out.write(salt); out.write(nonce)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, 210_000, 256)).encoded
        val gcm = org.bouncycastle.crypto.modes.GCMBlockCipher.newInstance(org.bouncycastle.crypto.engines.AESEngine.newInstance()).apply {
            init(true, org.bouncycastle.crypto.params.AEADParameters(org.bouncycastle.crypto.params.KeyParameter(key), 128, nonce))
        }
        val dir = Pc.dataDir
        val media = setOf("Files", "media", "files", "wall", "att", "blobs", "cache")
        val files = dir.walkTopDown().filter { f ->
            if (!f.isFile || f.name.endsWith(".tmp")) return@filter false
            val top = f.relativeTo(dir).path.replace('\\', '/').substringBefore('/')
            top != "location.txt" && top != "restore-tmp" && !top.startsWith("iteam.keys") && !(dataOnly && top in media && f.parentFile != dir)
        }.toList()
        val total = files.sumOf { it.length() }.coerceAtLeast(1)
        var done = 0L
        ZipOutputStream(org.bouncycastle.crypto.io.CipherOutputStream(out, gcm)).use { zip ->
            zip.putNextEntry(ZipEntry("secrets.json")); zip.write(JSONObject(store.exportSecrets()).toString().toByteArray()); zip.closeEntry()
            for (f in files) {
                zip.putNextEntry(ZipEntry("files/" + f.relativeTo(dir).path.replace('\\', '/')))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                done += f.length(); progress(done.toFloat() / total)
            }
        }
    }
}

data class PcVaultLine(val host: String, val id: String, val access: String) {
    companion object {
        fun parse(t: String?): PcVaultLine? {
            var s = t?.trim() ?: return null
            if (!s.startsWith("iteam-vault:")) return null
            s = s.removePrefix("iteam-vault:")
            val hash = s.indexOf('#'); if (hash < 0) return null
            val access = s.substring(hash + 1).substringBefore('.')
            val left = s.substring(0, hash); val slash = left.lastIndexOf('/'); if (slash < 0) return null
            val id = left.substring(slash + 1); var host = left.substring(0, slash)
            if (!host.startsWith("http")) host = "https://$host"
            return if (id.isNotEmpty() && access.length >= 16) PcVaultLine(host.trimEnd('/'), id, access) else null
        }
    }
}

object PcVault {
    data class VFile(val name: String, val size: Long, val at: Long)

    fun line() = PcVaultLine.parse(Engine.store.secret("vault.line"))
    fun iTeamHost(l: PcVaultLine) = l.host.contains("iteamchat.in")

    private fun open(l: PcVaultLine, method: String, path: String): HttpURLConnection =
        (URL("${l.host}/v1/vault/${l.id}$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method; setRequestProperty("X-Vault-Access", l.access); connectTimeout = 20_000; readTimeout = 120_000
        }
    private fun read(c: HttpURLConnection): JSONObject {
        val ok = c.responseCode == 200
        val body = runCatching { (if (ok) c.inputStream else c.errorStream).bufferedReader().readText() }.getOrDefault("")
        val o = runCatching { JSONObject(body) }.getOrDefault(JSONObject())
        if (!ok) throw Exception(o.optString("error").ifEmpty { "The server said no. Check the server line." })
        return o
    }

    fun info(l: PcVaultLine): Triple<Long, Long, List<VFile>> {
        val i = read(open(l, "GET", ""))
        val a = read(open(l, "GET", "/list")).optJSONArray("files")
        val files = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map { VFile(it.optString("name"), it.optLong("size"), it.optLong("at")) }.sortedByDescending { it.at }
        return Triple(i.optLong("used"), i.optLong("quota"), files)
    }

    /** Sends a finished locked backup; keeps this PC's newest 7. */
    fun send(tmp: File, progress: (Float) -> Unit = {}) {
        val l = line() ?: throw Exception("No server set")
        val prefix = "windows-" + Engine.store.me.take(8).replace(Regex("[^A-Za-z0-9_-]"), "") + "-"
        val name = prefix + java.text.SimpleDateFormat("yyyyMMdd'T'HHmmss", java.util.Locale.US).format(java.util.Date()) + ".itbackup"
        val (used, quota, files) = info(l)
        if (quota > 0) {
            var free = quota - used
            files.filter { it.name.startsWith(prefix) }.drop(1).reversed().forEach { old ->
                if (free < tmp.length() && runCatching { read(open(l, "DELETE", "/f/${old.name}")) }.isSuccess) free += old.size
            }
            if (free < tmp.length()) throw Exception("This backup is ${tmp.length() / 1_048_576} MB, but the server space has ${maxOf(0, free) / 1_048_576} MB free.")
        }
        val total = tmp.length()
        var have = read(open(l, "GET", "/r/$name")).optLong("have")
        java.io.RandomAccessFile(tmp, "r").use { raf ->
            val buf = ByteArray(256 * 1024)
            while (have < total) {
                val len = minOf(8L * 1_048_576, total - have)
                val c = open(l, "PUT", "/r/$name?offset=$have&total=$total").apply { doOutput = true; setFixedLengthStreamingMode(len); readTimeout = 300_000; setRequestProperty("Content-Type", "application/octet-stream") }
                try {
                    raf.seek(have)
                    c.outputStream.use { out ->
                        var left = len
                        while (left > 0) { val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (n < 0) break; out.write(buf, 0, n); left -= n; progress((have + (len - left)).toFloat() / total) }
                    }
                    val code = c.responseCode
                    val o = runCatching { JSONObject((if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()) }.getOrDefault(JSONObject())
                    if (code !in listOf(200, 202, 409)) throw Exception(o.optString("error").ifEmpty { "The server said no ($code)." })
                    have = o.optLong("have", have)
                } finally { c.disconnect() }
            }
        }
        val after = info(l).third
        if (after.none { it.name == name && it.size == tmp.length() }) throw Exception("The server did not keep the whole file. Try again.")
        after.filter { it.name.startsWith(prefix) }.drop(7).forEach { runCatching { read(open(l, "DELETE", "/f/${it.name}")) } }
    }
}

/** Settings card: back this PC up to a file, and keep copies on the company's own server. */
@Composable
fun BackupAndServerCard() {
    var pass by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var dataOnly by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var line by remember { mutableStateOf(PcVault.line()) }
    var paste by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<String?>(null) }
    var owner by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { owner = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { (Engine.sync.cloudKit as? RelayCloud)?.isServerOwner() ?: false } }
    LaunchedEffect(line) {
        val l = line ?: run { info = null; return@LaunchedEffect }
        info = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { PcVault.info(l).let { (u, q, f) -> "${u / 1_048_576} MB used of ${q / 1_048_576} MB · ${f.size} backup${if (f.size == 1) "" else "s"} kept" } }.getOrElse { "Can't reach the server: ${it.message}" }
        }
    }
    val okPass = pass.length >= 8 && pass == pass2
    fun build(): File {
        val tmp = File.createTempFile("iteam-backup", ".itbackup").apply { deleteOnExit() }
        tmp.outputStream().buffered().use { PcBackup.write(it, pass, dataOnly) { p -> busy = "Locking the backup… ${(p * 100).toInt()}%" } }
        return tmp
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            CardTitle("Backup of this PC")
            Text("Everything on this PC (chats, records, keys) in one locked file. Without the password nobody can open it — keep it safe; iTeam can't reset it.", color = Look.soft, fontSize = 12.sp)
            Row { Field(pass, { pass = it }, "", Modifier.weight(1f), label = "Backup password (8+ characters)"); Spacer(Modifier.width(10.dp)); Field(pass2, { pass2 = it }, "", Modifier.weight(1f), label = "Password again") }
            Choice(listOf(false to "Everything", true to "Chats and records only (no photos or files)"), dataOnly) { dataOnly = it }
            ButtonBar {
                Btn("Save backup to a file…", enabled = okPass && busy == null) {
                    val ch = javax.swing.JFileChooser().apply { dialogTitle = "Save the iTeam backup"; selectedFile = File("iTeam-PC-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) + ".itbackup") }
                    if (ch.showSaveDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                        val target = ch.selectedFile
                        busy = "Locking the backup…"
                        bg { runCatching { val t = build(); t.copyTo(target, overwrite = true); t.delete() }
                            .onSuccess { Toast.show("Backup saved: ${target.name}") }.onFailure { Toast.show("Backup failed: ${it.message}", ok = false) }; busy = null }
                    }
                }
                if (line != null) Btn("Send a backup to the server", enabled = okPass && busy == null) {
                    busy = "Locking the backup…"
                    bg { runCatching { val t = build(); busy = "Sending…"; PcVault.send(t) { p -> busy = "Sending… ${(p * 100).toInt()}%" }; t.delete() }
                        .onSuccess { Toast.show("Backup kept on the server"); line = PcVault.line() }.onFailure { Toast.show("Not sent: ${it.message}", ok = false) }; busy = null }
                }
            }
            busy?.let { Text(it, color = Look.accText, fontSize = 12.sp) }
            Spacer(Modifier.height(14.dp))
            CardTitle("Private server")
            val l = line
            if (l != null) {
                Text((if (PcVault.iTeamHost(l)) "iTeam's server (owner)" else l.host.removePrefix("https://")) + (info?.let { " · $it" } ?: ""), color = Look.ink, fontSize = 13.sp)
                ButtonBar { SoftBtn("Disconnect this PC") { Engine.store.setSecret("vault.line", null); line = null } }
            } else {
                Text("Paste your company's server line (it starts with iteam-vault:). Copies of this PC's backup are then kept there, under your control.", color = Look.soft, fontSize = 12.sp)
                Field(paste, { paste = it }, "iteam-vault:…", Modifier.fillMaxWidth())
                ButtonBar {
                    Btn("Connect", enabled = paste.isNotBlank()) {
                        val p = PcVaultLine.parse(paste)
                        if (p == null) Toast.show("That isn't a server line. It starts with iteam-vault:", ok = false)
                        else if (PcVault.iTeamHost(p) && !owner) Toast.show("iTeam's own server is only for iTeam's owner. Connect your company's own server.", ok = false)
                        else { Engine.store.setSecret("vault.line", paste.trim()); paste = ""; line = PcVault.line() }
                    }
                    if (owner) SoftBtn("Use iTeam's server (owner)") {
                        bg { runCatching { (Engine.sync.cloudKit as RelayCloud).makeOwnerVault("jondhale-companies-pc") }
                            .onSuccess { Engine.store.setSecret("vault.line", it); line = PcVault.line(); Toast.show("Space made on iTeam's server") }
                            .onFailure { Toast.show("Couldn't make the space: ${it.message}", ok = false) } }
                    }
                }
                Text("The server line is a key: paste it only into iTeam on your own devices.", color = Look.soft, fontSize = 11.sp)
            }
        }
    }
}


/**
 * Second backup on another drive (21 Dec 2026, PC only). While iTeam is open, every hour:
 *  1. The full copy ("Mirror"): EVERY file of iTeam's data (chats, records, photos, documents), each locked on its own
 *     with the password. Only files that changed since the last hour are written again, so a large PC stays quick and
 *     the copy is always the whole data, never a part of it. Nothing is removed from it when it leaves the PC.
 *  2. A small locked file of chats and records, the last 24 kept, to go back to an earlier hour.
 * The password is kept on this PC in the Windows-locked key store, so it runs by itself. Restore on any PC:
 * Settings → Storage & backup → Restore, and choose the "iTeam Backup" folder (or one of its files).
 */
object PcAutoBackup {
    const val FOLDER = "iTeam Backup"
    private const val HOUR = 3_600_000L
    @Volatile var running = false
    @Volatile var lastError = ""
    @Volatile var progress = ""

    fun dir(): File? = Pc.setting("backup2.dir").takeIf { it.isNotBlank() }?.let { File(it) }
    private fun pass(): String? = Engine.store.secret("backup.auto.pass")
    fun on() = dir() != null && pass() != null
    fun lastAt(): Long = Pc.setting("backup2.last").toLongOrNull() ?: 0L

    /** Same drive as the data? Then the second copy would be lost with it. */
    fun sameDrive(d: File) = d.absoluteFile.toPath().root == Pc.dataDir.absoluteFile.toPath().root

    fun set(folder: File, password: String): String? {
        val target = if (folder.name == FOLDER) folder else File(folder, FOLDER)
        if (sameDrive(target)) return "Choose another drive: the second backup must not be on the same drive as iTeam's data (${Pc.dataDir.absoluteFile.toPath().root})."
        if (!target.isDirectory && !target.mkdirs()) return "iTeam can't create a folder in ${folder.absolutePath}."
        if (runCatching { File(target, ".write-test").apply { writeText("ok") }.delete() }.isFailure) return "iTeam can't write to ${target.absolutePath}."
        if (PcMirror.exists(target) && PcMirror.key(target, password) == null) return "That folder already has an iTeam backup with another password. Use that password, or choose another folder."
        Engine.store.setSecret("backup.auto.pass", password)
        Pc.setSetting("backup2.dir", target.absolutePath)
        Pc.setSetting("backup2.last", "0")
        return null
    }

    fun off() { Pc.setSetting("backup2.dir", ""); Engine.store.setSecret("backup.auto.pass", null) }

    /** Called by the sync loop; does the work on its own thread when one is due. */
    fun tick() {
        if (running || !on() || System.currentTimeMillis() - lastAt() < HOUR) return
        running = true
        Thread({ try { runNow() } finally { running = false; progress = "" } }, "iteam-autobackup").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
    }

    fun runNow() {
        val d = dir() ?: return
        val pw = pass() ?: return
        val now = System.currentTimeMillis()
        val name = "iTeam-PC-hourly-" + java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date(now)) + ".itbackup"
        try {
            if (!d.isDirectory && !d.mkdirs()) error("the drive ${d.absoluteFile.toPath().root} is not connected")
            // 1. The full copy of every file.
            PcMirror.update(d, pw) { done, total -> progress = "Full copy: ${Pc.size(done)} of ${Pc.size(total)}" }
            // 2. This hour's chats and records.
            progress = "Chats and records…"
            val tmp = File(d, "$name.tmp")
            tmp.outputStream().buffered().use { PcBackup.write(it, pw, dataOnly = true) }
            if (!tmp.renameTo(File(d, name))) error("could not finish the file")
            Pc.setSetting("backup2.last", now.toString())
            lastError = ""
            (d.listFiles { f -> f.name.startsWith("iTeam-PC-hourly-") && f.name.endsWith(".itbackup") } ?: emptyArray())
                .sortedByDescending { it.name }.drop(24).forEach { it.delete() }
        } catch (e: Throwable) {
            File(d, "$name.tmp").delete()
            lastError = e.message ?: e.javaClass.simpleName
            // Try again in 10 minutes, not every few seconds.
            Pc.setSetting("backup2.last", (now - HOUR + 10 * 60_000L).toString())
        }
    }

    fun files(): List<File> = dir()?.listFiles { f -> f.name.endsWith(".itbackup") }?.sortedByDescending { it.lastModified() }.orEmpty()
    fun mirrorSize(): Long = dir()?.let { File(it, PcMirror.NAME) }?.takeIf { it.isDirectory }?.let { Pc.folderSize(it) } ?: 0L
}

/**
 * The full copy: every file of the data folder, each locked with AES-256-GCM (key from the password, PBKDF2 210,000
 * rounds, as the backup files). "_key.bin" holds the salt and a check, "_secrets.ite" this PC's keys, "files/" the data.
 */
object PcMirror {
    const val NAME = "Mirror"
    private val MAGIC = "ITMR".toByteArray()
    private val CHECK = "iteam-mirror".toByteArray()

    fun exists(root: File) = File(File(root, NAME), "_key.bin").isFile

    private fun gcm(key: ByteArray, nonce: ByteArray, enc: Boolean) =
        org.bouncycastle.crypto.modes.GCMBlockCipher.newInstance(org.bouncycastle.crypto.engines.AESEngine.newInstance()).apply {
            init(enc, org.bouncycastle.crypto.params.AEADParameters(org.bouncycastle.crypto.params.KeyParameter(key), 128, nonce))
        }
    private fun derive(pw: String, salt: ByteArray) =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw.toCharArray(), salt, 210_000, 256)).encoded

    /** The key for this folder's copy, or null when the password is wrong. */
    fun key(root: File, pw: String): ByteArray? {
        val raw = runCatching { File(File(root, NAME), "_key.bin").readBytes() }.getOrNull() ?: return null
        if (raw.size < 4 + 16 + 12 + 16 || !raw.copyOfRange(0, 4).contentEquals(MAGIC)) return null
        val salt = raw.copyOfRange(4, 20); val nonce = raw.copyOfRange(20, 32); val ct = raw.copyOfRange(32, raw.size)
        val k = derive(pw, salt)
        val g = gcm(k, nonce, false); val out = ByteArray(g.getOutputSize(ct.size))
        return runCatching { val n = g.processBytes(ct, 0, ct.size, out, 0); g.doFinal(out, n); k }.getOrNull()?.takeIf { out.copyOf(CHECK.size).contentEquals(CHECK) }
    }

    private fun newKey(root: File, pw: String): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }; val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val k = derive(pw, salt)
        val g = gcm(k, nonce, true); val out = ByteArray(g.getOutputSize(CHECK.size))
        val n = g.processBytes(CHECK, 0, CHECK.size, out, 0); g.doFinal(out, n)
        File(root, NAME).mkdirs()
        File(File(root, NAME), "_key.bin").writeBytes(MAGIC + salt + nonce + out)
        return k
    }

    private fun lock(key: ByteArray, from: java.io.InputStream, to: File) {
        val tmp = File(to.path + ".tmp"); to.parentFile.mkdirs()
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        tmp.outputStream().buffered().use { o -> o.write(nonce); org.bouncycastle.crypto.io.CipherOutputStream(o, gcm(key, nonce, true)).use { c -> from.copyTo(c) } }
        java.nio.file.Files.move(tmp.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    fun unlock(key: ByteArray, from: File, to: File) {
        to.parentFile?.mkdirs()
        from.inputStream().buffered().use { i ->
            val nonce = ByteArray(12); var n = 0; while (n < 12) { val r = i.read(nonce, n, 12 - n); if (r < 0) error("damaged file"); n += r }
            org.bouncycastle.crypto.io.CipherInputStream(i, gcm(key, nonce, false)).use { c -> to.outputStream().use { c.copyTo(it) } }
        }
    }

    /** Writes every new or changed file of the data folder into the copy. */
    fun update(root: File, pw: String, progress: (Long, Long) -> Unit) =
        update(root, pw, Pc.dataDir, { runCatching { Engine.store.flush() }; JSONObject(Engine.store.exportSecrets()).toString() }, progress)

    fun update(root: File, pw: String, dir: File, secrets: () -> String, progress: (Long, Long) -> Unit) {
        val key = key(root, pw) ?: if (exists(root)) error("the password does not open the backup there") else newKey(root, pw)
        val m = File(root, NAME); val filesDir = File(m, "files")
        val manFile = File(m, "_manifest.json")
        val man = runCatching { JSONObject(manFile.readText()) }.getOrDefault(JSONObject())
        val secretsText = secrets()
        val files = dir.walkTopDown().filter { f ->
            if (!f.isFile || f.name.endsWith(".tmp")) return@filter false
            val top = f.relativeTo(dir).path.replace('\\', '/').substringBefore('/')
            top != "location.txt" && top != "settings.properties" && top != "restore-tmp" && !top.startsWith("iteam.keys")
        }.toList()
        val changed = files.filter { f -> man.optString(f.relativeTo(dir).path.replace('\\', '/')) != "${f.length()}:${f.lastModified()}" }
        val total = changed.sumOf { it.length() }.coerceAtLeast(1)
        var done = 0L; var sinceSave = 0
        for (f in changed) {
            val rel = f.relativeTo(dir).path.replace('\\', '/')
            val stamp = "${f.length()}:${f.lastModified()}"
            runCatching { f.inputStream().buffered().use { lock(key, it, File(filesDir, "$rel.ite")) } }.onSuccess { man.put(rel, stamp) }
            done += f.length(); progress(done, total)
            if (++sinceSave >= 200) { sinceSave = 0; manFile.writeText(man.toString()) }
        }
        lock(key, secretsText.toByteArray().inputStream(), File(m, "_secrets.ite"))
        manFile.writeText(man.toString())
    }

    /** Unlocks the whole copy into [into] and returns this PC's keys from it. */
    fun restoreInto(root: File, pw: String, into: File): Map<String, String> {
        val key = key(root, pw) ?: throw IllegalArgumentException("Wrong password for this backup folder.")
        val m = File(root, NAME); val filesDir = File(m, "files")
        filesDir.walkTopDown().filter { it.isFile && it.name.endsWith(".ite") }.forEach { f ->
            val rel = f.relativeTo(filesDir).path.removeSuffix(".ite")
            if (!rel.contains("..")) unlock(key, f, File(into, rel))
        }
        val tmp = File.createTempFile("iteam-secrets", ".json"); tmp.deleteOnExit()
        unlock(key, File(m, "_secrets.ite"), tmp)
        val o = JSONObject(tmp.readText()); tmp.delete()
        return o.keys().asSequence().associateWith { o.getString(it) }
    }
}

/** Settings card: the second backup on another drive. */
@Composable
fun AutoBackupCard() {
    val tick by Engine.tick
    var pass by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf<File?>(null) }
    var err by remember { mutableStateOf("") }
    var on by remember { mutableStateOf(PcAutoBackup.on()) }
    var busy by remember { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            CardTitle("Second backup on another drive (every hour)")
            Text("While iTeam is open, every hour: a full copy of ALL iTeam data on this PC (chats, records, photos, documents) is brought up to date on the drive you choose. Only what changed is written, so even a large PC stays quick. The last 24 hours of chats and records are also kept, to go back to an earlier hour. Everything is locked with your password. If this drive fails, restore from there on any PC.", color = Look.soft, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            if (on) {
                val files = remember(tick, busy) { PcAutoBackup.files() }
                val last = PcAutoBackup.lastAt()
                Text("On · ${PcAutoBackup.dir()?.absolutePath}", color = Look.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                val full = remember(tick, busy) { PcAutoBackup.mirrorSize() }
                Text(if (last > 0) "Last copy: " + java.text.SimpleDateFormat("dd MMM, h:mm a", java.util.Locale.getDefault()).format(java.util.Date(last)) + " · full copy ${Pc.size(full)} · ${files.size} hourly" else "The first full copy starts within a minute (a large PC takes a while the first time).", color = Look.soft, fontSize = 12.sp)
                if (PcAutoBackup.running && PcAutoBackup.progress.isNotEmpty()) Text(PcAutoBackup.progress, color = Look.accText, fontSize = 12.sp)
                if (PcAutoBackup.lastError.isNotEmpty()) Text("Last try failed: ${PcAutoBackup.lastError}. iTeam tries again in 10 minutes.", color = Look.redText, fontSize = 12.sp)
                ButtonBar {
                    Btn(if (busy) "Saving…" else "Save a copy now", enabled = !busy && !PcAutoBackup.running) { busy = true; bg { PcAutoBackup.runNow(); busy = false; Toast.show(if (PcAutoBackup.lastError.isEmpty()) "Copy saved" else "Not saved: ${PcAutoBackup.lastError}", ok = PcAutoBackup.lastError.isEmpty()) } }
                    SoftBtn("Turn off") { PcAutoBackup.off(); on = false }
                }
            } else {
                Row { Field(pass, { pass = it }, "", Modifier.weight(1f), label = "Password for these copies (8+ characters)"); Spacer(Modifier.width(10.dp)); Field(pass2, { pass2 = it }, "", Modifier.weight(1f), label = "Type it again") }
                Text("Write the password down: without it the copies can't be opened, and iTeam can't reset it.", color = Look.soft, fontSize = 11.sp)
                val need = remember { Pc.folderSize(Pc.dataDir) }
                val drives = remember { Pc.drives().filter { !PcAutoBackup.sameDrive(File(it.first)) } }
                Text("iTeam data on this PC now: ${Pc.size(need)}. Choose a drive with room for it and more.", color = Look.soft, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                if (drives.isEmpty()) Text("This PC has no other drive. Connect an external drive to use a second backup.", color = Look.soft, fontSize = 12.sp)
                else Row(Modifier.horizontalScroll(rememberScrollState())) { drives.forEach { (p, free) -> Chip("$p  ${Pc.size(free)} free", folder?.path == File(p).path) { folder = File(p) }; Spacer(Modifier.width(6.dp)) }
                    Chip("Another folder…", false) { val ch = javax.swing.JFileChooser().apply { fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY; dialogTitle = "Choose where the second backup goes" }
                        if (ch.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) folder = ch.selectedFile } }
                folder?.let { Text("Copies go to ${File(it, PcAutoBackup.FOLDER).absolutePath}", Modifier.padding(top = 4.dp), color = Look.ink, fontSize = 12.sp) }
                ButtonBar {
                    Btn("Turn on", enabled = folder != null && pass.length >= 8 && pass == pass2) {
                        val e = PcAutoBackup.set(folder!!, pass)
                        if (e != null) err = e else { err = ""; pass = ""; pass2 = ""; on = true; Toast.show("Second backup is on") }
                    }
                }
            }
            if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 12.sp)
        }
    }
}

/** Settings → Storage & backup: Deven's Web Network on the PC (22 Dec 2026; the phones had this screen, the PC did not). */
@Composable
fun WebNetworkCard() {
    val tick by Engine.tick
    var n by remember { mutableStateOf(0) }
    var ask by remember { mutableStateOf(false) }
    val s = Engine.store
    val recovering = remember(tick, n) { com.jondhale.iteam.Web.recovering(s) }
    val helpers = remember(tick, n) { com.jondhale.iteam.Web.helpers(s) }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            CardTitle("Deven's Web Network")
            Text("Your team's devices protect each other. Every device keeps the part of the company's data its person may see. If this PC loses its data, the others put it back; once a day owners' and admins' devices also compare attendance and company finance and send only what is missing.", color = Look.soft, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            if (recovering) {
                val hours = maxOf(1, ((com.jondhale.iteam.Web.recoverUntil(s) - System.currentTimeMillis()) / 3_600_000L).toInt())
                Text("Getting your data back — $hours h left", color = Look.accText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("People asked: ${com.jondhale.iteam.Web.asked(s).size} · devices that answered: ${helpers.length()} · items put back: ${com.jondhale.iteam.Web.received(s)}", color = Look.ink, fontSize = 13.sp)
                helpers.keys().asSequence().toList().sortedByDescending { helpers.optInt(it) }.take(8).forEach { u -> Text("• ${s.name(u)} — ${helpers.optInt(u)}", color = Look.soft, fontSize = 12.sp) }
            }
            val last = remember(tick, n) { s.pref("web.lastCheck", "0").toLongOrNull() ?: 0L }
            val healed = s.pref("web.lastHealed", "0").toIntOrNull() ?: 0
            Text("Daily self-check: " + (if (last > 0) java.text.SimpleDateFormat("dd MMM, h:mm a", java.util.Locale.getDefault()).format(java.util.Date(last)) else "not yet") +
                (if (healed > 0) " · records sent to fill a gap: $healed" else ""), color = Look.soft, fontSize = 12.sp)
            ButtonBar {
                if (recovering) SoftBtn("Stop accepting copies now") { Engine.sync.webStopRecovery(); n++ }
                else Btn("Get my data back from my team") { ask = true }
                SoftBtn("Check now") { bg { Engine.sync.webDailyCheck(force = true); n++ }; Toast.show("Checking…") }
            }
            Text("Use \"Get my data back\" after a reinstall, a new PC or an old backup. Teammates' devices answer by themselves when they are online; data keeps arriving for up to two days.", color = Look.soft, fontSize = 11.sp)
        }
    }
    if (ask) Sheet("Get my data back from my team?", { ask = false }, 520) {
        Text("iTeam quietly asks everyone you know on iTeam. For 48 hours this PC accepts copies of your shared data from any of them.", color = Look.ink, fontSize = 14.sp)
        ButtonBar {
            SoftBtn("Cancel") { ask = false }
            Btn("Ask my team") { ask = false; Engine.sync.webStartRecovery(); bg { Engine.sync.webAskEveryone(); n++ } }
        }
    }
}
