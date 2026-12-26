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
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Restores a backup file in a foreground service (a notification shows the progress), so it keeps going when the
 * phone is locked or another app is opened. The file is first copied into the phone; a copy that stopped part-way
 * continues from where it stopped. Then the restore runs from that local copy and the app restarts.
 */
class RestoreService : Service() {
    companion object {
        private const val CH = "restore"
        private const val NID = 7731
        /** Shown on the Backup screen while a restore runs. */
        @Volatile var status: String? = null
        @Volatile var fraction: Float = 0f
        @Volatile var running = false

        fun start(ctx: Context, uri: Uri, password: String) {
            val i = Intent(ctx, RestoreService::class.java).putExtra("uri", uri.toString()).putExtra("pass", password)
            if (Build.VERSION.SDK_INT >= 26 && !BuildConfig.PLAY) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun partial(ctx: Context): File = File(ctx.noBackupFilesDir, "restore-copy.part")
        /** A copy that stopped part-way: bytes already on the phone and the file it belongs to. */
        fun resumeInfo(ctx: Context): Pair<Long, String>? {
            val f = partial(ctx); if (!f.exists() || f.length() == 0L) return null
            val src = ctx.getSharedPreferences("restore", MODE_PRIVATE).getString("uri", null) ?: return null
            return f.length() to src
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uri = intent?.getStringExtra("uri")?.let(Uri::parse)
        val pass = intent?.getStringExtra("pass")
        if (uri == null || pass == null || running) { stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, "Restore", NotificationManager.IMPORTANCE_LOW))
        val first = note("Preparing restore…", 0, true)
        if (BuildConfig.PLAY) nm.notify(NID, first)      // the Play version has no foreground service: iTeam stays open
        else if (Build.VERSION.SDK_INT >= 29) startForeground(NID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(NID, first)
        running = true; status = "Preparing restore…" + (if (BuildConfig.PLAY) " Keep iTeam open until it is done." else ""); fraction = 0f
        Thread {
            try {
                val local = copyWithResume(uri)
                status = "Restoring…"; nm.notify(NID, note("Restoring your data…", 100, true))
                FileInputStream(local).use { Backup.restore(this, Store.get(this), it, pass) }
                local.delete(); getSharedPreferences("restore", MODE_PRIVATE).edit().clear().apply()
                status = "Restored — restarting…"
                nm.notify(NID, note("Restored — opening iTeam", 100, false))
                val launch = packageManager.getLaunchIntentForPackage(packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
                Thread.sleep(600)
                startActivity(launch)
                Runtime.getRuntime().exit(0)
            } catch (e: Exception) {
                status = "Restore stopped: ${e.message ?: "error"} — tap Restore again to continue"
                nm.notify(NID, note(status!!, (fraction * 100).toInt(), false))
                running = false
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
            }
        }.start()
        return START_NOT_STICKY
    }

    /** Copies the picked file into the phone, continuing a copy of the same file that stopped part-way. */
    private fun copyWithResume(uri: Uri): File {
        val prefs = getSharedPreferences("restore", MODE_PRIVATE)
        val dst = partial(this)
        if (prefs.getString("uri", null) != uri.toString()) { dst.delete(); prefs.edit().putString("uri", uri.toString()).apply() }
        val total = contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L } ?: -1L
        val done0 = if (dst.exists()) dst.length() else 0L
        if (total > 0 && done0 >= total) return dst
        val nm = getSystemService(NotificationManager::class.java)
        contentResolver.openInputStream(uri)!!.use { input ->
            var skipped = 0L
            while (skipped < done0) { val s = input.skip(done0 - skipped); if (s <= 0) break; skipped += s }
            if (skipped < done0) { dst.delete() }   // couldn't skip: start this copy again
            FileOutputStream(dst, skipped == done0 && done0 > 0).use { out ->
                val buf = ByteArray(256 * 1024)
                var done = if (skipped == done0) done0 else 0L
                var lastNote = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    val now = System.currentTimeMillis()
                    if (now - lastNote > 700) {
                        lastNote = now
                        fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                        val mb = done / 1_048_576; val tmb = if (total > 0) total / 1_048_576 else 0
                        status = "Copying backup into the phone · $mb MB" + (if (tmb > 0) " of $tmb MB · ${(fraction * 100).toInt()}%" else "")
                        nm.notify(NID, note(status!!, (fraction * 100).toInt(), true))
                    }
                }
                out.flush(); out.fd.sync()
            }
        }
        return dst
    }

    private fun note(text: String, pct: Int, ongoing: Boolean) = NotificationCompat.Builder(this, CH)
        .setSmallIcon(R.drawable.ic_stat).setContentTitle("iTeam restore").setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setOnlyAlertOnce(true).setOngoing(ongoing).setProgress(100, pct, pct == 0 && ongoing)
        .setContentIntent(PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE))
        .build()
}
