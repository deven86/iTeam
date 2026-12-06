package com.jondhale.iteam

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlin.concurrent.thread

/**
 * One-tap "Approve ✓" on an alert (the phone must be unlocked first).
 * Approves only what needs no form: a requirement at the Procurement step, a pending payment in a book I own.
 * Anything else opens the app instead. Same rules as the iPhone.
 */
class QuickApproveReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val link = intent.getStringExtra("link") ?: return
        val nid = intent.getIntExtra("nid", 0)
        val pending = goAsync()
        thread {
            var done = false
            runCatching {
                val store = Store.get(ctx)
                val sync = Sync(store)
                runCatching { sync.poll() }
                val (kind, id) = link.split("/", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                if (kind == "req") {
                    val r = store.buildRec(id)
                    if (r != null && ReqFlow.isOpen(r) && ReqFlow.index(r.status) == 0 && sync.reqCanAct(r)) {
                        sync.reqAdvance(r, org.json.JSONObject(r.d.toString()).fset("pnote", "Approved from the notification")); done = true
                    }
                } else if (kind == "fin") {
                    val r = store.finList().firstOrNull { it.id == id }
                    val book = r?.s("book").orEmpty()
                    if (r != null && r.status == "pending" && (book == "personal" || store.attRec(book)?.d?.optString("ownerID") == sync.me)) {
                        sync.finDecide(r, true, "Approved from the notification"); done = true
                    }
                }
            }
            runCatching {
                ctx.getSystemService(NotificationManager::class.java).cancel(nid)
                val open = android.app.PendingIntent.getActivity(ctx, nid, Intent(ctx, MainActivity::class.java),
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
                val note = NotificationCompat.Builder(ctx, Notify.CH).setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle(if (done) tr("Approved ✓") else tr("Open iTeam to finish"))
                    .setContentText(if (done) tr("Saved and sent to the team.") else tr("This step needs details or another person — tap to open it."))
                    .setAutoCancel(true).setContentIntent(open).build()
                if (android.os.Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                    NotificationManagerCompat.from(ctx).notify(nid + 1, note)
            }
            runCatching { Store.get(ctx).flushIfChanged() }     // the approval must be on disk before Android lets the app go
            pending.finish()
        }
    }
}
