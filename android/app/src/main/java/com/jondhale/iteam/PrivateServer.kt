package com.jondhale.iteam

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Private server & Vault phone (11 Dec 2026) — same as the iPhone.
 * Line: iteam-vault:<host>/<vault id>#<access key>, kept in the encrypted secret store, never sent anywhere else.
 * What goes up is the same password-locked backup as Settings → Backup, so the server only holds locked files.
 */
data class VaultLine(val host: String, val id: String, val access: String) {
    val text get() = "iteam-vault:${host.removePrefix("https://").removePrefix("http://")}/$id#$access"
    companion object {
        fun parse(t: String?): VaultLine? {
            var s = t?.trim() ?: return null
            if (!s.startsWith("iteam-vault:")) return null
            s = s.removePrefix("iteam-vault:")
            val hash = s.indexOf('#'); if (hash < 0) return null
            val access = s.substring(hash + 1).substringBefore('.')
            val left = s.substring(0, hash); val slash = left.lastIndexOf('/'); if (slash < 0) return null
            val id = left.substring(slash + 1); var host = left.substring(0, slash)
            if (!host.startsWith("http")) host = "https://$host"
            return if (id.isNotEmpty() && access.length >= 16) VaultLine(host.trimEnd('/'), id, access) else null
        }
    }
}

object PrivateServer {
    data class VFile(val name: String, val size: Long, val at: Long)

    fun line(store: Store) = VaultLine.parse(store.secret("vault.line"))

    private fun open(l: VaultLine, method: String, path: String): HttpURLConnection =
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

    /** Network. Returns used, quota and the backups kept there (newest first). */
    fun info(l: VaultLine): Triple<Long, Long, List<VFile>> {
        val i = read(open(l, "GET", ""))
        val a = read(open(l, "GET", "/list")).optJSONArray("files")
        val files = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.map { VFile(it.optString("name"), it.optLong("size"), it.optLong("at")) }.sortedByDescending { it.at }
        return Triple(i.optLong("used"), i.optLong("quota"), files)
    }

    /** Network: sends a finished locked backup; keeps this phone's newest 7. The caller (BackupService) built the file
     *  and tries again when the connection drops. */
    fun send(store: Store, tmp: File, progress: (Float) -> Unit = {}) {
        val l = line(store) ?: throw Exception("No server set")
        val prefix = "android-" + store.me.take(8).replace(Regex("[^A-Za-z0-9_-]"), "") + "-"
        // The same finished file keeps the same name across tries, so a dropped upload carries on where it stopped.
        val fileKey = "${tmp.length()}-${tmp.lastModified()}"
        val name = store.pref("vault.upName", "").takeIf { it.isNotEmpty() && store.pref("vault.upKey", "") == fileKey }
            ?: (prefix + java.text.SimpleDateFormat("yyyyMMdd'T'HHmmss", java.util.Locale.US).format(java.util.Date()) + ".itbackup").also {
                store.setPref("vault.upName", it); store.setPref("vault.upKey", fileKey) }
        // 13 Dec 2026 (same as iPhone): make room first — remove this phone's older copies, oldest first, keeping the newest.
        val (used, quota, files) = info(l)
        if (quota > 0) {
            var free = quota - used
            files.filter { it.name.startsWith(prefix) }.drop(1).reversed().forEach { old ->
                if (free < tmp.length() && runCatching { read(open(l, "DELETE", "/f/${old.name}")) }.isSuccess) free += old.size
            }
            if (free < tmp.length()) throw Exception("this backup is ${tmp.length() / 1_048_576} MB, but the server space has ${maxOf(0, free) / 1_048_576} MB free of ${quota / 1_048_576} MB. Ask for a bigger space, or choose \"Chats & data only\"")
        }
        val total = tmp.length().coerceAtLeast(1)
        if (!sendInPieces(l, name, tmp, progress)) {
        val c = open(l, "PUT", "/f/$name").apply { doOutput = true; setFixedLengthStreamingMode(tmp.length()); readTimeout = 1_800_000; setRequestProperty("Content-Type", "application/octet-stream") }
        try {
            c.outputStream.use { out ->
                tmp.inputStream().use { input ->
                    val buf = ByteArray(256 * 1024); var done = 0L
                    while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); done += n; progress(done.toFloat() / total) }
                }
            }
            read(c)
        } finally { c.disconnect() }
        }
        // Proof, not hope: the server must now list the file at its full size.
        val after = info(l).third
        if (after.none { it.name == name && it.size == tmp.length() }) throw Exception("the server did not keep the whole file")
        store.setPref("vault.upName", ""); store.setPref("vault.upKey", "")
        after.filter { it.name.startsWith(prefix) }.drop(7).forEach { runCatching { read(open(l, "DELETE", "/f/${it.name}")) } }
    }

    /** 19 Dec 2026: sends the file in 8 MB pieces; after a drop the next try asks the server how much it already has and
     *  goes on from there (a big backup on a shaky connection no longer starts again from zero). False = the server
     *  is older and has no resumable upload, so the caller sends the file in one go. */
    private fun sendInPieces(l: VaultLine, name: String, tmp: File, progress: (Float) -> Unit): Boolean {
        val total = tmp.length()
        val ask = open(l, "GET", "/r/$name")
        if (ask.responseCode == 404 || ask.responseCode == 405) { ask.disconnect(); return false }
        var have = read(ask).optLong("have")
        java.io.RandomAccessFile(tmp, "r").use { raf ->
            val buf = ByteArray(256 * 1024)
            while (have < total) {
                val len = minOf(8L * 1_048_576, total - have)
                val c = open(l, "PUT", "/r/$name?offset=$have&total=$total").apply {
                    doOutput = true; setFixedLengthStreamingMode(len); readTimeout = 300_000; setRequestProperty("Content-Type", "application/octet-stream") }
                try {
                    raf.seek(have)
                    c.outputStream.use { out ->
                        var left = len
                        while (left > 0) { val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (n < 0) break; out.write(buf, 0, n); left -= n
                            progress((have + (len - left)).toFloat() / total) }
                    }
                    val code = c.responseCode
                    val body = runCatching { (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().readText() }.getOrDefault("")
                    val o = runCatching { JSONObject(body) }.getOrDefault(JSONObject())
                    if (code !in listOf(200, 202, 409)) throw Exception(o.optString("error").ifEmpty { "The server said no ($code)." })
                    have = o.optLong("have", have)
                } finally { c.disconnect() }
            }
        }
        return true
    }

    /** Network: downloads one backup; the restore then runs like a picked file. */
    fun download(ctx: Context, store: Store, f: VFile): File {
        val l = line(store) ?: throw Exception("No server set")
        val out = File(ctx.cacheDir, "vault-down.itb")
        val c = open(l, "GET", "/f/${f.name}").apply { readTimeout = 1_800_000 }
        if (c.responseCode != 200) throw Exception("Couldn't download that backup")
        c.inputStream.use { inp -> out.outputStream().use { inp.copyTo(it) } }
        return out
    }

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateServerScreen(app: AppState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var line by remember { mutableStateOf(PrivateServer.line(app.store)) }
    var paste by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf(app.store.secret("vault.pass") ?: app.store.secret("backup.pass") ?: "") }
    var info by remember { mutableStateOf<Triple<Long, Long, List<PrivateServer.VFile>>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    var restoring by remember { mutableStateOf<PrivateServer.VFile?>(null) }
    var vaultPhone by remember { mutableStateOf(app.store.prefBool("vault.phone", false)) }
    var reload by remember { mutableStateOf(0) }
    var bStatus by remember { mutableStateOf(BackupService.status) }
    var bFraction by remember { mutableStateOf(BackupService.fraction) }
    var bRunning by remember { mutableStateOf(BackupService.running) }
    LaunchedEffect(Unit) {
        while (true) {
            val was = bRunning
            bStatus = BackupService.status; bFraction = BackupService.fraction; bRunning = BackupService.running
            if (was && !bRunning) reload++          // a backup just ended: show the server's new list
            kotlinx.coroutines.delay(500)
        }
    }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(vaultPhone) { view.keepScreenOn = vaultPhone; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(line, reload) {
        val l = line ?: return@LaunchedEffect
        err = null
        info = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { PrivateServer.info(l) }.onFailure { err = it.message }.getOrNull() }
    }
    fun mb(b: Long) = if (b >= 1L shl 30) "%.1f GB".format(b / 1073741824.0) else "${b / 1_048_576} MB"
    Scaffold(topBar = { PremiumTopBar(tr("Private server"), onBack) }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val l = line
            if (l == null) {
                Text(tr("Your company's own server"), fontWeight = FontWeight.Bold)
                Text(tr("Paste the server line from your company's server (it starts with iteam-vault:). Your company's data then has a copy there, always online, under your control."), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(paste, { paste = it }, label = { Text("iteam-vault:…") }, textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.fillMaxWidth())
                Button({
                    val v = VaultLine.parse(paste)
                    if (v == null) err = tr("That isn't a server line. It starts with iteam-vault:") else { app.store.setSecret("vault.line", v.text); line = v; paste = "" }
                }, enabled = paste.isNotBlank()) { Text(tr("Connect")) }
            } else {
                ElevatedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Server") + ": " + l.host.removePrefix("https://"), fontWeight = FontWeight.SemiBold)
                    info?.let { (used, quota, _) ->
                        Text("✅ " + tr("Connected") + " · " + mb(used) + " / " + mb(quota))
                        LinearProgressIndicator(progress = { if (quota > 0) used.toFloat() / quota else 0f }, modifier = Modifier.fillMaxWidth())
                    }
                    app.store.secret("vault.last")?.toLongOrNull()?.let { Text(tr("Last sent") + ": ${dateText(it)} ${time(it)}", style = MaterialTheme.typography.labelMedium) }
                } }
                OutlinedTextField(pass, { pass = it }, label = { Text(tr("Backup password (6+ characters)")) }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Text(tr("⚠️ Remember this password. Without it the backup can't be opened — not even by iTeam."), style = MaterialTheme.typography.bodySmall)
                Button({
                    app.store.setSecret("vault.pass", pass)
                    err = null
                    // Runs in a service with a notification: it keeps going with the screen off or another app open.
                    runCatching { BackupService.start(ctx, null, pass) }.onFailure { err = it.message }
                }, enabled = busy == null && !bRunning && pass.length >= 6, modifier = Modifier.fillMaxWidth()) { Text("⬆ " + tr("Back up to my server now")) }
                bStatus?.let { st ->
                    Text(st, fontWeight = FontWeight.SemiBold, color = if (BackupService.lastOK == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    if (bRunning) LinearProgressIndicator(progress = { bFraction }, modifier = Modifier.fillMaxWidth())
                }
                Text(tr("Every day a copy goes to this server. The newest 7 are kept. Files are locked on this phone before they leave; the server can't open them."), style = MaterialTheme.typography.labelSmall)
                Text(tr("Recover from the server"), fontWeight = FontWeight.Bold)
                val files = info?.third ?: emptyList()
                if (files.isEmpty()) Text(tr("No backups on the server yet."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                files.forEach { f ->
                    Column(Modifier.fillMaxWidth().clickable { restoring = f }.padding(vertical = 6.dp)) {
                        Text("${dateText(f.at)} ${time(f.at)}")
                        Text((if (f.name.startsWith("android")) "Android" else if (f.name.startsWith("ipad")) "iPad" else "iPhone") + " · " + mb(f.size), style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text(tr("iPhone backups open only on an iPhone with the same Apple ID; Android backups need their password."), style = MaterialTheme.typography.labelSmall)
                TextButton({ app.store.setSecret("vault.line", null); line = null; info = null }) { Text(tr("Stop using this server"), color = MaterialTheme.colorScheme.error) }
                Text(tr("The server line is a key. Paste it only into iTeam on your own phones; never send it in a chat or email."), style = MaterialTheme.typography.labelSmall)
            }
            busy?.let { Row { CircularProgressIndicator(Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(it) }; if (progress > 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth()) }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            HorizontalDivider()
            Text(tr("Vault phone"), fontWeight = FontWeight.Bold)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(tr("This is the company's vault phone"), Modifier.weight(1f))
                Switch(vaultPhone, { vaultPhone = it; app.store.setPref("vault.phone", it) })
            }
            Text(tr("For a company without a server: use a spare phone with iTeam, signed in and added to the company's groups. Keep it plugged in, on Wi-Fi, with iTeam open. It receives everything shared in those chats, keeps documents for good, backs itself up every day (to the private server too, if one is set) and stays awake while charging. It is a copy, not a server: other phones don't send it their own backups."),
                style = MaterialTheme.typography.bodySmall)
            if (vaultPhone && app.store.secret("backup.uri") == null && line == null)
                Text(tr("Set up daily backup in Settings → Backup, or add a private server, so the vault phone also keeps a backup."), color = Color(0xFFE67E22), style = MaterialTheme.typography.bodySmall)
        }
    }
    restoring?.let { f ->
        AlertDialog(onDismissRequest = { restoring = null }, title = { Text(tr("Bring back this backup?")) },
            text = { Text(tr("This phone's data is replaced by the backup. Enter the backup's password above first.")) },
            confirmButton = { TextButton({
                restoring = null; busy = tr("Downloading the backup…"); err = null
                Thread {
                    runCatching { val file = PrivateServer.download(ctx, app.store, f); RestoreService.start(ctx, Uri.fromFile(file), pass) }.onFailure { err = it.message }
                    busy = null
                }.start()
            }, enabled = pass.length >= 6) { Text(tr("Download and restore")) } },
            dismissButton = { TextButton({ restoring = null }) { Text(tr("Cancel")) } })
    }
}
