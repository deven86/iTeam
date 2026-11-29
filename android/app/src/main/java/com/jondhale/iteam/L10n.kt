package com.jondhale.iteam

import android.content.Context
import org.json.JSONObject

/** In-app languages. English text is the key; translations come from assets/l10n/<lang>.json (same table as iPhone). */
object L10n {
    val languages = listOf("en" to "English", "hi" to "हिन्दी", "mr" to "मराठी")
    @Volatile var lang = "en"; private set
    @Volatile var map: Map<String, String> = emptyMap(); private set

    fun load(ctx: Context, code: String) {
        lang = code
        map = if (code == "en") emptyMap() else runCatching {
            val o = JSONObject(ctx.assets.open("l10n/$code.json").bufferedReader().use { it.readText() })
            o.keys().asSequence().associateWith { o.optString(it) }.filterValues { it.isNotBlank() }
        }.getOrDefault(emptyMap())
    }
}

/** Translate a fixed English phrase (falls back to English). */
fun tr(s: String): String = L10n.map[s] ?: s
