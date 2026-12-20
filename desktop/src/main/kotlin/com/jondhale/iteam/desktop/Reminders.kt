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
        // Medicine times (20 Dec 2026): for care profiles I made (myself, family, pets), at each dose time, once a day,
        // unless the dose is already marked; the phones remind too, so this is only while the PC is open.
        if (PcPrefs.on("notify.meds")) runCatching {
            val today = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
            val profs = Engine.store.miscList("care").filter { !it.p.optBoolean("deleted") && it.owner == Engine.store.me }.associateBy { it.id }
            val doses = Engine.store.miscList("dose").map { it.id }.toSet()
            for (m in Engine.store.miscList("med")) {
                if (m.p.optBoolean("deleted") || !m.p.optBoolean("active", true)) continue
                val pr = profs[m.s("profileID")] ?: continue
                val times = m.p.optJSONArray("times")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: continue
                for (t in times) {
                    val at = today + t * 60_000L
                    if (now < at || now > at + 30 * 60_000L || "${m.id}@${at / 60000}" in doses) continue
                    // One key per medicine: the last dose time already announced (no key per day piling up).
                    val key = "pc.medDone.${m.id}"
                    if ((Engine.store.pref(key).toLongOrNull() ?: 0L) >= at) continue
                    Engine.store.setPrefQuiet(key, at.toString())
                    Engine.notify("💊 " + m.s("name") + (if (m.s("dose").isNotEmpty()) " · " + m.s("dose") else ""), "For " + pr.s("name") + " — " + hm(at) + ". Mark it in iLife Care.")
                }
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
