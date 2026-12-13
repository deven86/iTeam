package com.jondhale.iteam

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** No push server: Android checks the mailbox every 15 minutes in the background (the shortest Android allows). */
class PollWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val store = Store.get(applicationContext)
        if (store.me.isEmpty() || store.identity == null) return Result.success()
        if (store.webToken.isEmpty()) { Notify.signInNeeded(applicationContext); return Result.success() }
        return try {
            Notify.show(applicationContext, Sync(store).poll()); runCatching { Backup.autoIfDue(applicationContext) }; ITeamWidget.update(applicationContext); runCatching { Reminders.reschedule(applicationContext) }; Result.success()
        } catch (e: AuthNeeded) { Notify.signInNeeded(applicationContext); Result.success() } catch (e: Exception) { Result.retry() }
        finally { store.flushIfChanged() }      // Android may close the app as soon as this work ends
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<PollWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("poll", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

object Notify {
    const val CH = "messages"
    var foregroundConv: String? = null

    /** A single plain notification (Crush match and the like). */
    fun simple(ctx: Context, id: Int, title: String, text: String) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Messages", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        NotificationManagerCompat.from(ctx).notify(id, NotificationCompat.Builder(ctx, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle(title)
            .setContentText(text).setAutoCancel(true).setContentIntent(open).build())
    }

    /** Once every 12 hours at most: "sign in again", because messages are paused until then. */
    fun signInNeeded(ctx: Context) {
        if (Probe.on) return      // emulator check: there is no sign-in there, and the banner would cover the pictures
        val prefs = ctx.getSharedPreferences("notify", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("signin", 0) < 12 * 3_600_000L) return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        prefs.edit().putLong("signin", System.currentTimeMillis()).apply()
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Messages", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 77, Intent(ctx, MainActivity::class.java).putExtra("signin", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note = NotificationCompat.Builder(ctx, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle("iTeam: sign in again")
            .setContentText(tr("Your Apple ID sign-in expired, so messages are paused. Tap to sign in.")).setAutoCancel(true).setContentIntent(open).build()
        NotificationManagerCompat.from(ctx).notify(77, note)
    }

    /** When a push came but the phone couldn't fetch it yet (no network in deep sleep): still say something arrived. */
    fun generic(ctx: Context) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Messages", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 78, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note = NotificationCompat.Builder(ctx, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle("iTeam")
            .setContentText(tr("You have new activity. Tap to open.")).setAutoCancel(true).setContentIntent(open).build()
        NotificationManagerCompat.from(ctx).notify(78, note)
    }

    /** True when something stops notifications arriving on time: notifications off, or battery optimisation on. */
    fun healthIssue(ctx: Context): String? {
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return "notif"
        val pm = ctx.getSystemService(android.os.PowerManager::class.java)
        if (pm != null && !pm.isIgnoringBatteryOptimizations(ctx.packageName)) return "battery"
        return null
    }

    fun fixHealth(ctx: Context, issue: String) {
        val i = if (issue == "notif") Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                else Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
            runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    fun show(ctx: Context, all: List<Sync.Notice>) {
        val muted = runCatching { Store.get(ctx).prefList("chats.muted", emptyList()).toSet() }.getOrDefault(emptySet())
        val notices = all.filter { it.conv !in muted }
        if (notices.isEmpty()) return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Messages", NotificationManager.IMPORTANCE_HIGH))
        val inFront = android.app.ActivityManager.RunningAppProcessInfo().also { android.app.ActivityManager.getMyMemoryState(it) }.importance <=
            android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        for (n in notices.filter { !inFront || it.conv != foregroundConv }.takeLast(5)) {
            val open = PendingIntent.getActivity(ctx, (n.conv + n.approval).hashCode(), Intent(ctx, MainActivity::class.java).apply { if (n.approval) putExtra("approvals", true) else putExtra("conv", n.conv) },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val b = NotificationCompat.Builder(ctx, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle(n.title)
                .setContentText(n.text).setStyle(NotificationCompat.BigTextStyle().bigText(n.text)).setAutoCancel(true).setContentIntent(open)
            val id = if (n.link != null) n.link.hashCode() else n.conv.hashCode()
            if (n.link != null) {
                val pi = PendingIntent.getBroadcast(ctx, n.link.hashCode(), Intent(ctx, QuickApproveReceiver::class.java).putExtra("link", n.link).putExtra("nid", id),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                b.addAction(NotificationCompat.Action.Builder(0, tr("Approve ✓"), pi).setAuthenticationRequired(true).build())
            }
            NotificationManagerCompat.from(ctx).notify(id, b.build())
        }
    }
}
