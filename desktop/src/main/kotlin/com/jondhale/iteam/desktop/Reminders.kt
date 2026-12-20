package com.jondhale.iteam.desktop

import com.jondhale.iteam.*

/**
 * "My reminder" on a task, just for me on this PC (like the iPhone's: at due time, 15 min, 1 hour or 1 day before).
 * Kept in this PC's preferences; checked every time iTeam collects messages and once a minute.
 */
object Reminders {
    val choices = listOf(-1 to "None", 0 to "At due time", 15 to "15 min before", 60 to "1 hour before", 1440 to "1 day before")
    fun get(taskID: String): Int = Engine.store.pref("pc.remind.$taskID").toIntOrNull() ?: -1
    fun set(taskID: String, minutes: Int) { Engine.store.setPref("pc.remind.$taskID", if (minutes < 0) null else minutes.toString()); Engine.store.setPref("pc.remindDone.$taskID", null) }

    @Synchronized fun check() {
        val now = System.currentTimeMillis()
        for (t in runCatching { Engine.store.taskList() }.getOrDefault(emptyList())) {
            val m = get(t.id); val due = t.due ?: continue
            if (m < 0 || t.status == "done") continue
            val at = due - m * 60_000L
            val key = "pc.remindDone.${t.id}"
            if (now >= at && now < due + 6 * 3_600_000L && Engine.store.pref(key) != due.toString()) {
                Engine.store.setPref(key, due.toString())
                if (PcPrefs.on("notify.tasks")) Engine.notify("Task reminder", t.title + " — due " + hm(due))
            }
        }
        // CRM follow-ups that have come (20 Dec 2026): once per lead and date, for leads I own or work on.
        val me = Engine.store.me
        for (l in runCatching { Engine.sync.xs("crml") }.getOrDefault(emptyList())) {
            if (l.deleted || l.p.optBoolean("clientCopy") || l.s("stage") in listOf("won", "lost")) continue
            if (l.s("ownerID") != me && l.p.optJSONArray("assignees")?.let { a -> (0 until a.length()).any { a.optString(it) == me } } != true) continue
            val fu = l.p.optDoubleOrNull("nextFollowUp")?.let { SwiftDate.toMillis(it) } ?: continue
            if (now < fu || now > fu + 3 * 86_400_000L) continue
            val key = "pc.crmDone.${l.id}"
            if (Engine.store.pref(key) == fu.toString()) continue
            Engine.store.setPref(key, fu.toString())
            if (PcPrefs.on("notify.tasks")) Engine.notify("Follow up today", l.s("name") + (if (l.s("company").isNotEmpty()) " · " + l.s("company") else ""))
        }
    }

    init {
        Thread({ while (true) { runCatching { Thread.sleep(60_000); if (Engine.signedIn) check() } } }, "iteam-reminders").apply { isDaemon = true; start() }
    }
}
