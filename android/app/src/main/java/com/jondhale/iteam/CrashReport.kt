package com.jondhale.iteam

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.io.File

/** Crash and "closed by Android" reports, sent to the owner's Crash reports list through the relay.
 *  - Uncaught errors are written to a file as the app dies and sent on the next start.
 *  - Android 11+: the reasons the system closed the app (memory, freeze/ANR, native crash).
 *  - A short trail of the last screens. Switch: Settings → "Send crash reports". */
object CrashReport {
    private lateinit var ctx: Context
    private val prefs get() = ctx.getSharedPreferences("iteam.crash", Context.MODE_PRIVATE)
    private val file get() = File(ctx.filesDir, "last_crash.txt")
    var enabled: Boolean
        get() = prefs.getBoolean("send", true)
        set(v) { prefs.edit().putBoolean("send", v).apply() }

    fun install(c: Context) {
        ctx = c.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { file.writeText("Thread ${t.name}\n" + android.util.Log.getStackTraceString(e).take(60_000)) }
            // Whatever was changed in the last moment is written before the app goes down (on a helper thread with a
            // time limit, so a crash can never hang here).
            runCatching { val w = Thread { Store.opened()?.flushIfChanged() }; w.isDaemon = true; w.start(); w.join(1500) }
            prev?.uncaughtException(t, e)
        }
    }

    fun crumb(s: String) {
        if (!::ctx.isInitialized) return
        val list = (prefs.getString("crumbs", "") ?: "").lines().filter { it.isNotBlank() }.takeLast(24) +
            (java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + " " + s)
        prefs.edit().putString("crumbs", list.joinToString("\n")).apply()
    }

    /** Call on a background thread once signed in. */
    fun sendPending(store: Store, cloud: CloudKit) {
        if (!::ctx.isInitialized || !enabled) { runCatching { file.delete() }; return }
        val crumbs = prefs.getString("crumbs", "") ?: ""
        if (file.exists()) {
            val text = runCatching { file.readText() }.getOrDefault("")
            if (send(store, cloud, "Crash", text.lineSequence().drop(1).firstOrNull()?.take(300) ?: "Crash", text, crumbs, "Critical")) file.delete()
        }
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val am = ctx.getSystemService(ActivityManager::class.java)
            val last = prefs.getLong("exitSeen", System.currentTimeMillis() - 86_400_000L)
            var newest = last
            am.getHistoricalProcessExitReasons(null, 0, 10).filter { it.timestamp > last }.forEach { x ->
                newest = maxOf(newest, x.timestamp)
                // Android closing iTeam in the background to free memory is normal — report it only if it happened on screen.
                if (x.reason == ApplicationExitInfo.REASON_LOW_MEMORY && x.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) return@forEach
                val (kind, grade) = when (x.reason) {
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "Closed: low memory" to "High"
                    ApplicationExitInfo.REASON_ANR -> "Frozen screen (ANR), closed" to "High"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "Crash (native)" to "Critical"
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Closed: too much resource use" to "High"
                    else -> null
                } ?: return@forEach
                val trace = runCatching { x.traceInputStream?.bufferedReader()?.readText()?.take(40_000) }.getOrNull() ?: ""
                send(store, cloud, kind, x.description ?: kind, trace, crumbs, grade, "Memory at exit: ${x.pss / 1024} MB (PSS)")
            }
            prefs.edit().putLong("exitSeen", newest).apply()
        }
    }

    /** Phone and app state: memory, battery, heat, storage, network. */
    private fun state(store: Store, extra: String): String = runCatching {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val rt = Runtime.getRuntime()
        val bm = ctx.getSystemService(android.os.BatteryManager::class.java)
        val pm = ctx.getSystemService(android.os.PowerManager::class.java)
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val net = when {
            caps == null -> "offline"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            else -> "online"
        }
        val heat = if (Build.VERSION.SDK_INT >= 29) listOf("normal", "light", "moderate", "severe", "critical", "emergency", "shutdown").getOrElse(pm.currentThermalStatus) { "?" } else "?"
        val freeGB = ctx.filesDir.usableSpace / 1_073_741_824
        listOf(
            "App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "Phone: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Memory: app heap ${(rt.totalMemory() - rt.freeMemory()) / 1_048_576}/${rt.maxMemory() / 1_048_576} MB · phone free ${mi.availMem / 1_048_576} MB${if (mi.lowMemory) " (LOW)" else ""}",
            "Battery: ${bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)}%${if (bm.isCharging) " charging" else ""}${if (pm.isPowerSaveMode) " · battery saver" else ""} · heat $heat",
            "Storage free: $freeGB GB · Network: $net",
            "Data: chats ${store.convList().size}",
            extra,
        ).filter { it.isNotBlank() }.joinToString("\n")
    }.getOrDefault(extra)

    private fun send(store: Store, cloud: CloudKit, kind: String, summary: String, detail: String, crumbs: String, grade: String = "High", extra: String = ""): Boolean = runCatching {
        val f = JSONObject().put("platform", cloud.v("Android")).put("grade", cloud.v(grade)).put("state", cloud.v(state(store, extra)))
            .put("kind", cloud.v(kind)).put("summary", cloud.v(summary.take(500)))
            .put("detail", cloud.v(detail.take(60_000))).put("crumbs", cloud.v(crumbs))
            .put("app", cloud.v("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"))
            .put("device", cloud.v("${Build.MANUFACTURER} ${Build.MODEL}")).put("os", cloud.v("Android ${Build.VERSION.RELEASE}"))
            .put("user", cloud.v(store.me)).put("name", cloud.v(store.myName))
            .put("at", JSONObject().put("value", System.currentTimeMillis()).put("type", "TIMESTAMP"))
        cloud.modify(listOf(cloud.create("Crash", null, f)))
        true
    }.getOrDefault(false)
}
