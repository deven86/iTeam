package com.jondhale.iteam

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import java.io.File

/**
 * Makes a backup and delivers it in a foreground service (16 Dec 2026).
 *
 * Before this the backup ran on the Backup screen itself and wrote straight into Google Drive or the server:
 *  - when the screen went off or another app was opened, Android cut iTeam's network and the backup stopped with a
 *    "no internet" error although the internet was fine;
 *  - the daily backup ran inside the 15-minute mailbox check (about ten minutes at most) and opened yesterday's file
 *    for writing first, so a large backup that did not finish left an empty or broken file in Drive.
 *
 * Now: 1. the locked backup is built into a file on the phone (no network needed); 2. that finished file is delivered
 * to the place the user picked or to the private server, and a delivery that fails is tried again (the file is not
 * built again); 3. the result is checked and said plainly. A notification shows the progress; it keeps going with the
 * screen off.
 */
class BackupService : Service() {
    companion object {
        private const val CH = "backup"
        private const val NID = 7732
        @Volatile var status: String? = null
        @Volatile var fraction: Float = 0f
        @Volatile var running = false
        /** True when the last run ended well; false when it failed; null while none has ended yet. */
        @Volatile var lastOK: Boolean? = null

        /** [uri] = the file the user picked in "Save to"; null = send to the private server. */
        fun start(ctx: Context, uri: Uri?, password: String, auto: Boolean = false) {
            val i = Intent(ctx, BackupService::class.java).putExtra("pass", password).putExtra("auto", auto)
            if (uri != null) i.putExtra("uri", uri.toString())
            // Play version (27 Dec 2026): no foreground service, so the backup runs while iTeam is open.
            if (Build.VERSION.SDK_INT >= 26 && !BuildConfig.PLAY) ctx.startForegroundService(i) else ctx.startService(i)
        }

        /** The daily backup, when one is due. Called when iTeam is opened (a foreground service may start then) and
         *  from the background check (Android may refuse there; the next opening of iTeam does it). */
        fun autoIfDue(ctx: Context) {
            if (running) return
            val store = Store.get(ctx)
            val now = System.currentTimeMillis()
            val pass = store.secret("backup.pass")
            val uri = store.secret("backup.uri")?.let(Uri::parse)
            val fileDue = uri != null && pass != null && now - (store.secret("backup.last")?.toLongOrNull() ?: 0) >= 24 * 3600_000L
            val vaultPass = store.secret("vault.pass") ?: pass
            val serverDue = PrivateServer.line(store) != null && vaultPass != null && now - (store.secret("vault.last")?.toLongOrNull() ?: 0) >= 20 * 3600_000L
            // Not more than one try every 3 hours, so a destination that keeps failing does not drain the battery.
            if (now - (store.secret("backup.tried")?.toLongOrNull() ?: 0) < 3 * 3600_000L) return
            if (!fileDue && !serverDue) return
            // Android refuses to start it from the background on newer phones: then the next opening of iTeam does it.
            if (runCatching { if (fileDue) start(ctx, uri, pass!!, auto = true) else start(ctx, null, vaultPass!!, auto = true) }.isSuccess)
                store.setSecret("backup.tried", now.toString())
        }

        fun local(ctx: Context): File = File(ctx.noBackupFilesDir, "backup-out.itb")

        /** Words a person can act on, instead of Java's. */
        fun plain(e: Throwable): String = when (e) {
            is java.net.UnknownHostException, is java.net.SocketException, is java.net.SocketTimeoutException, is javax.net.ssl.SSLException ->
                "the connection dropped while sending"
            is java.io.FileNotFoundException -> "the place picked for the backup can no longer be opened (pick it again with Back up now)"
            is SecurityException -> "iTeam is no longer allowed to write to the place picked (pick it again with Back up now)"
            else -> e.message ?: "error"
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val pass = intent?.getStringExtra("pass")
        val uri = intent?.getStringExtra("uri")?.let(Uri::parse)
        val auto = intent?.getBooleanExtra("auto", false) ?: false
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, "Backup", NotificationManager.IMPORTANCE_LOW))
        val first = note("Preparing the backup…", 0, true)
        if (!BuildConfig.PLAY) runCatching { if (Build.VERSION.SDK_INT >= 29) startForeground(NID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(NID, first) }
        if (pass == null || running) { if (!running) stopSelf(); return START_NOT_STICKY }
        running = true; lastOK = null; status = "Preparing the backup…" + (if (BuildConfig.PLAY) " Keep iTeam open until it is done." else ""); fraction = 0f
        val store = Store.get(this)
        Thread {
            // The phone's processor stays awake for the backup even with the screen off.
            val wake = runCatching { (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "iteam:backup").apply { acquire(6 * 3600_000L) } }.getOrNull()
            val file = local(this)
            try {
                // 1. Build the locked file on the phone. Needs room: about the size of the data being backed up.
                file.delete()
                val dataOnly = store.pref("backup.include", "all") == "data"
                val need = filesDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                val free = noBackupFilesDir.usableSpace
                if (!dataOnly && free < need + 200L * 1_048_576) throw Exception("not enough free space on the phone: the backup needs about ${need / 1_048_576} MB, ${free / 1_048_576} MB is free. Free some space, or choose \"Chats & data only\"")
                var lastNote = 0L
                file.outputStream().use { out ->
                    Backup.write(this, store, out, pass) { p ->
                        fraction = p * 0.5f
                        val now = System.currentTimeMillis()
                        if (now - lastNote > 800) { lastNote = now; say(nm, "Step 1 of 2 · making the locked backup · ${(p * 100).toInt()}%") }
                    }
                }
                val size = file.length()
                // 2. Deliver the finished file; a failed delivery is tried again, the file is not built again.
                var err: Throwable? = null
                // 19 Dec 2026: more patience — the server keeps what arrived, so each try only sends what is left.
                for (attempt in 1..8) {
                    try {
                        if (uri != null) deliverFile(nm, uri, file) else deliverServer(nm, store, file)
                        err = null; break
                    } catch (e: Throwable) {
                        err = e
                        if (e is SecurityException || e is java.io.FileNotFoundException || e.message?.contains("server space") == true) break
                        if (attempt < 8) { say(nm, "Connection dropped (${plain(e)}). Carrying on from where it stopped in ${minOf(90, 15 * attempt)} s… (try $attempt of 7)"); Thread.sleep(1000L * minOf(90, 15 * attempt)) }
                    }
                }
                if (err != null) throw err
                val now = System.currentTimeMillis().toString()
                if (uri != null) {
                    store.setSecret("backup.last", now)
                    store.setSecret("backup.where", where(uri)); store.setSecret("backup.size", size.toString())
                } else store.setSecret("vault.last", now)
                lastOK = true
                val drive = uri?.authority?.contains("google") == true
                status = if (uri == null) "✅ Backup is on your server (${size / 1_048_576} MB)."
                    else "✅ Backup saved: ${where(uri)} (${size / 1_048_576} MB)." + (if (drive) " Google Drive uploads it by itself now — open Drive and keep it open until the file no longer shows as uploading. Drive's setting \"Transfer files only over Wi-Fi\" holds it back on mobile data." else "")
                nm.notify(NID, note(status!!, 100, false))
            } catch (e: Throwable) {
                lastOK = false
                status = "⚠️ Backup not saved: ${plain(e)}." + (if (auto) " It will be tried again later." else " Tap Back up again.")
                nm.notify(NID, note(status!!, (fraction * 100).toInt(), false))
            } finally {
                file.delete()
                runCatching { wake?.release() }
                running = false
                runCatching { stopForeground(STOP_FOREGROUND_DETACH) }
                stopSelf()
            }
        }.start()
        return START_NOT_STICKY
    }

    private fun say(nm: NotificationManager, text: String) { status = text; nm.notify(NID, note(text, (fraction * 100).toInt(), true)) }

    /** The picked file's name (and whose app holds it), for "Last backup". */
    private fun where(uri: Uri): String {
        val name = runCatching { contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull() ?: "backup file"
        val place = when {
            uri.authority?.contains("google") == true -> "Google Drive"
            uri.authority?.contains("microsoft") == true || uri.authority?.contains("skydrive") == true -> "OneDrive"
            uri.authority?.contains("dropbox") == true -> "Dropbox"
            uri.authority?.contains("downloads") == true || uri.authority?.contains("externalstorage") == true -> "this phone"
            else -> ""
        }
        return if (place.isEmpty()) name else "$name in $place"
    }

    /** Copies the finished backup into the picked file and checks that all of it arrived. */
    private fun deliverFile(nm: NotificationManager, uri: Uri, file: File) {
        val total = file.length().coerceAtLeast(1)
        var done = 0L; var lastNote = 0L
        (contentResolver.openOutputStream(uri, "wt") ?: throw java.io.FileNotFoundException()).use { out ->
            file.inputStream().use { input ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    val now = System.currentTimeMillis()
                    if (now - lastNote > 800) { lastNote = now; fraction = 0.5f + 0.5f * done / total; say(nm, "Step 2 of 2 · saving the backup · ${done / 1_048_576} of ${total / 1_048_576} MB") }
                }
                out.flush()
            }
        }
        // Some places report the size at once (phone storage); cloud apps may not until they have uploaded.
        val got = runCatching { contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L } }.getOrNull() ?: -1L
        if (got in 1 until file.length()) throw Exception("only ${got / 1_048_576} of ${file.length() / 1_048_576} MB reached the place picked")
    }

    private fun deliverServer(nm: NotificationManager, store: Store, file: File) {
        var lastNote = 0L
        PrivateServer.send(store, file) { p ->
            fraction = 0.5f + 0.5f * p
            val now = System.currentTimeMillis()
            if (now - lastNote > 800) { lastNote = now; say(nm, "Step 2 of 2 · sending to your server · ${(p * 100).toInt()}%") }
        }
    }

    private fun note(text: String, pct: Int, ongoing: Boolean) = NotificationCompat.Builder(this, CH)
        .setSmallIcon(R.drawable.ic_stat).setContentTitle("iTeam backup").setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setOnlyAlertOnce(true).setOngoing(ongoing).setProgress(if (ongoing) 100 else 0, pct, pct == 0 && ongoing)
        .setContentIntent(PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE))
        .build()
}
