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
