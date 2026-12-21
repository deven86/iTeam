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
 * Second backup on another drive (21 Dec 2026, PC only). While iTeam is open it writes a locked backup there every hour:
 * chats and records every hour, everything (photos and files too) once a day. It keeps the last 24 hourly ones and the
 * last 7 daily ones. The password is kept on this PC in the Windows-locked key store, so it runs by itself; the files
 * open on any PC with the same password (Settings → Storage & backup → Restore from a backup file).
 */
object PcAutoBackup {
    const val FOLDER = "iTeam Backup"
    private const val HOUR = 3_600_000L
    @Volatile var running = false
    @Volatile var lastError = ""

    fun dir(): File? = Pc.setting("backup2.dir").takeIf { it.isNotBlank() }?.let { File(it) }
    private fun pass(): String? = Engine.store.secret("backup.auto.pass")
    fun on() = dir() != null && pass() != null
    fun lastAt(): Long = Pc.setting("backup2.last").toLongOrNull() ?: 0L
    fun lastFullAt(): Long = Pc.setting("backup2.lastFull").toLongOrNull() ?: 0L

    /** Same drive as the data? Then the second copy would be lost with it. */
    fun sameDrive(d: File) = d.absoluteFile.toPath().root == Pc.dataDir.absoluteFile.toPath().root

    fun set(folder: File, password: String): String? {
        val target = File(folder, FOLDER)
        if (sameDrive(target)) return "Choose another drive: the second backup must not be on the same drive as iTeam's data (${Pc.dataDir.absoluteFile.toPath().root})."
        if (!target.isDirectory && !target.mkdirs()) return "iTeam can't create a folder in ${folder.absolutePath}."
        if (runCatching { File(target, ".write-test").apply { writeText("ok") }.delete() }.isFailure) return "iTeam can't write to ${target.absolutePath}."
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
        Thread({ try { runNow() } finally { running = false } }, "iteam-autobackup").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
    }

    fun runNow() {
        val d = dir() ?: return
        val pw = pass() ?: return
        val now = System.currentTimeMillis()
        val full = now - lastFullAt() > 24 * HOUR
        val name = "iTeam-PC-" + (if (full) "daily-" else "hourly-") + java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date(now)) + ".itbackup"
        try {
            if (!d.isDirectory && !d.mkdirs()) error("the drive ${d.absoluteFile.toPath().root} is not connected")
            val tmp = File(d, "$name.tmp")
            tmp.outputStream().buffered().use { PcBackup.write(it, pw, dataOnly = !full) }
            if (!tmp.renameTo(File(d, name))) error("could not finish the file")
            Pc.setSetting("backup2.last", now.toString())
            if (full) Pc.setSetting("backup2.lastFull", now.toString())
            lastError = ""
            prune(d)
        } catch (e: Throwable) {
            File(d, "$name.tmp").delete()
            lastError = e.message ?: e.javaClass.simpleName
            // Try again in 10 minutes, not every few seconds.
            Pc.setSetting("backup2.last", (now - HOUR + 10 * 60_000L).toString())
        }
    }

    private fun prune(d: File) {
        fun keep(prefix: String, n: Int) = (d.listFiles { f -> f.name.startsWith(prefix) && f.name.endsWith(".itbackup") } ?: emptyArray())
            .sortedByDescending { it.name }.drop(n).forEach { it.delete() }
        keep("iTeam-PC-hourly-", 24); keep("iTeam-PC-daily-", 7)
    }

    fun files(): List<File> = dir()?.listFiles { f -> f.name.endsWith(".itbackup") }?.sortedByDescending { it.lastModified() }.orEmpty()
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
            Text("While iTeam is open, a locked copy is saved every hour on a drive you choose: chats and records every hour, everything (photos and files too) once a day. The last 24 hourly and 7 daily copies are kept. If this drive fails, restore from there on any PC with the password.", color = Look.soft, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            if (on) {
                val files = remember(tick, busy) { PcAutoBackup.files() }
                val last = PcAutoBackup.lastAt()
                Text("On · ${PcAutoBackup.dir()?.absolutePath}", color = Look.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(if (last > 0) "Last copy: " + java.text.SimpleDateFormat("dd MMM, h:mm a", java.util.Locale.getDefault()).format(java.util.Date(last)) + " · ${files.size} kept · ${Pc.size(files.sumOf { it.length() })}" else "The first copy is made within a minute.", color = Look.soft, fontSize = 12.sp)
                if (PcAutoBackup.lastError.isNotEmpty()) Text("Last try failed: ${PcAutoBackup.lastError}. iTeam tries again in 10 minutes.", color = Look.redText, fontSize = 12.sp)
                ButtonBar {
                    Btn(if (busy) "Saving…" else "Save a copy now", enabled = !busy && !PcAutoBackup.running) { busy = true; bg { PcAutoBackup.runNow(); busy = false; Toast.show(if (PcAutoBackup.lastError.isEmpty()) "Copy saved" else "Not saved: ${PcAutoBackup.lastError}", ok = PcAutoBackup.lastError.isEmpty()) } }
                    SoftBtn("Turn off") { PcAutoBackup.off(); on = false }
                }
            } else {
                Row { Field(pass, { pass = it }, "", Modifier.weight(1f), label = "Password for these copies (8+ characters)"); Spacer(Modifier.width(10.dp)); Field(pass2, { pass2 = it }, "", Modifier.weight(1f), label = "Type it again") }
                Text("Write the password down: without it the copies can't be opened, and iTeam can't reset it.", color = Look.soft, fontSize = 11.sp)
                val drives = remember { Pc.drives().filter { !PcAutoBackup.sameDrive(File(it.first)) } }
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
