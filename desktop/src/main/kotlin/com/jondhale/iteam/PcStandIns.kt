package com.jondhale.iteam

import android.content.Context

// Windows versions of small Android-only pieces the shared code calls.

object BuildConfig {
    const val RELAY = true
    const val RELAY_URL = "https://relay.iteamchat.in"
    const val CK_ENV = "production"
    const val CK_TOKEN = ""
    const val GOOGLE_WEB_CLIENT_ID = "603856666333-7inq30o6ldtb0ajp0mvuul53ifel8f3i.apps.googleusercontent.com"
    val VERSION_NAME: String = System.getProperty("jpackage.app-version") ?: "dev"
    val VERSION_CODE: Int = VERSION_NAME.substringAfterLast('.').toIntOrNull() ?: 0
}

/** Languages come later on the PC: English for now. */
object L10n {
    val languages = listOf("en" to "English")
    @Volatile var lang = "en"
    @Volatile var map: Map<String, String> = emptyMap()
}
fun tr(s: String): String = L10n.map[s] ?: s

object CrashReport {
    fun crumb(s: String) { System.err.println("iTeam: $s") }
}

/** The company desk (auto-answers) is a phone feature for now. */
object CompanyDesk {
    fun on(store: Store) = false
    fun incoming(sync: Sync, convID: String, from: String, text: String, at: Long) {}
}

/** Pictures made by the app (QR cards). Not on the PC yet: callers fall back to plain text. */
object Media {
    class Prepared(val att: Att, val blob: Pair<String, ByteArray>)
    fun qrCard(text: String, caption: String): Any = throw UnsupportedOperationException("QR cards are not on the PC yet")
    fun bitmap(ctx: Context, b: Any, name: String = "Photo.jpg"): Prepared = throw UnsupportedOperationException()
}

// ---- Shared helpers that live inside Android screen files today -----------------------------------------------
// Debt (design/windows.md): Trail.kt, LegalMoney.kt, ProcureBridge.kt, Salary.kt and StockPro.kt mix screens with
// logic. Until their logic is split out and shared, the PC keeps the records but skips these side effects.

fun time(ms: Long): String {
    val f = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.getDefault())
    val same = f.format(java.util.Date()) == f.format(java.util.Date(ms))
    return java.text.SimpleDateFormat(if (same) "HH:mm" else "d MMM", java.util.Locale.getDefault()).format(java.util.Date(ms))
}
fun dateText(ms: Long): String = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(ms))
fun fmtQty(v: Double) = if (v % 1.0 == 0.0) "%.0f".format(v) else "%.2f".format(v)

object Pay {
    fun monthName(key: String): String = runCatching {
        val d = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse("$key-01")!!
        java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(d)
    }.getOrDefault(key)
}

object Trail {
    data class Kind(val id: String, val title: String, val sign: Int, val category: String)
    fun kind(id: String): Kind? = null
}
fun Sync.trailCanCut(link: Rec, user: String): Boolean = false
fun Sync.ledgerCanConfirm(company: String, user: String): Boolean = false
fun Sync.ledgerIsOwner(company: String, user: String) = store.attRec(company)?.d?.optString("ownerID") == user
fun Sync.ledgerFollow(r: Rec) {}
/** Same as android/…/Trail.kt: the task's own history, kept on this device. */
fun Sync.taskHist(taskID: String, text: String, at: Long = System.currentTimeMillis()) {
    if (taskID.isEmpty()) return
    val k = "tasklog.$taskID"
    val arr = runCatching { org.json.JSONArray(store.pref(k, "[]")) }.getOrDefault(org.json.JSONArray())
    arr.put(org.json.JSONObject().put("t", text.replace(" You ", " ${store.myName} ")).put("at", at))
    while (arr.length() > 400) arr.remove(0)
    store.setPrefQuiet(k, arr.toString())
}
fun Sync.procBridge(p: org.json.JSONObject) {}
fun Sync.reqRepairStock() {}


/** The phones' full-screen page (Premium.kt), as a large window on the PC (used by the Wonders "play the whole day"). */
@androidx.compose.runtime.Composable
fun FullPage(onDismissRequest: () -> Unit, look: String? = "", content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.ui.window.DialogWindow(onCloseRequest = onDismissRequest, title = "iTeam",
        state = androidx.compose.ui.window.rememberDialogState(size = androidx.compose.ui.unit.DpSize(androidx.compose.ui.unit.Dp(1100f), androidx.compose.ui.unit.Dp(720f)))) { content() }
}

/** Phone-only pieces that Rooms.kt touches when it reads the app's settings (not used on the PC). */
object AppVersion { var configMin = 0 }
object Offers { fun parse(a: org.json.JSONArray?) {} }
