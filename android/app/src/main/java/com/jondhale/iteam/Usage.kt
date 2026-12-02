package com.jondhale.iteam

import org.json.JSONObject

/** Counts which modules this person opens (last 14 days, on this phone only) and, if allowed,
 *  fills the 2 bottom-bar slots with the most used ones — at most once a day, so the bar doesn't jump around. */
object Usage {
    private const val KEY = "usage.v1"
    fun record(store: Store, id: String) {
        if (tabOptions.none { it.id == id }) return
        runCatching {
            val o = JSONObject(store.pref(KEY, "{}"))
            val day = (System.currentTimeMillis() / 86_400_000L).toString()
            val d = o.optJSONObject(day) ?: JSONObject().also { o.put(day, it) }
            d.put(id, d.optInt(id) + 1)
            val keep = (System.currentTimeMillis() / 86_400_000L) - 14
            o.keys().asSequence().toList().filter { (it.toLongOrNull() ?: 0) < keep }.forEach { o.remove(it) }
            store.setPref(KEY, o.toString())
        }
    }

    fun counts(store: Store): Map<String, Int> = runCatching {
        val o = JSONObject(store.pref(KEY, "{}")); val out = mutableMapOf<String, Int>()
        o.keys().forEach { day -> o.optJSONObject(day)?.let { d -> d.keys().forEach { k -> out[k] = (out[k] ?: 0) + d.optInt(k) } } }
        out
    }.getOrDefault(emptyMap())

    /** Returns true when the bar changed. */
    fun autoArrange(store: Store): Boolean {
        if (!store.prefBool("bar.auto", true)) return false
        val today = (System.currentTimeMillis() / 86_400_000L)
        if (store.pref("bar.autoDay", "0").toLongOrNull() == today) return false
        store.setPref("bar.autoDay", today.toString())
        val c = counts(store)
        val top = c.filter { it.value >= 3 }.entries.sortedByDescending { it.value }.map { it.key }.take(2)
        if (top.isEmpty()) return false
        val now = store.prefList("pinned", listOf("tasks", "views"))
        // Keep a current pin unless something is used clearly more (1.5×).
        val next = (top + now).distinct().take(2).let { cand ->
            if (cand.toSet() == now.toSet()) now
            else cand.filter { id -> id in now || (c[id] ?: 0) * 2 >= 3 * (now.minOfOrNull { c[it] ?: 0 } ?: 0) }.let { (it + now).distinct().take(2) }
        }
        if (next == now) return false
        store.setPref("pinned", next); return true
    }
}
