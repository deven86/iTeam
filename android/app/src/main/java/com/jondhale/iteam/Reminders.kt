package com.jondhale.iteam

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

// Split from Extras2.kt on 18 Dec 2026 so Extras2.kt (events only) is shared with the Windows app.

// MARK: - Local reminders (medicines, punch-in, bills, events, tasks, meetings, Magic moments)

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 7, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, "reminders").setSmallIcon(R.drawable.ic_stat).setContentTitle(i.getStringExtra("title"))
            .setContentText(i.getStringExtra("body")).setAutoCancel(true).setContentIntent(open).build()
        // Android 13+: without the notification permission nothing can be shown (checked, not left to fail).
        if (android.os.Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        runCatching { NotificationManagerCompat.from(ctx).notify(i.getIntExtra("id", 0), n) }
    }
}

object Reminders {
    private const val MAX = 60
    fun reschedule(ctx: Context) {
        val store = Store.get(ctx)
        if (!store.prefBool("reminders", true)) { cancelAll(ctx, store); return }
        val now = System.currentTimeMillis()
        val horizon = now + 3 * 86_400_000L
        val out = mutableListOf<Triple<Long, String, String>>()
        val me = store.me
        val day0 = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        // Medicines: today and the next two days.
        val profiles = store.miscList("care").filter { !it.deleted }.associateBy { it.id }
        if (!PlayCut.medical) for (m in store.miscList("med").filter { !it.deleted && it.p.optBoolean("active", true) }) {
            val prof = profiles[m.s("profileID")] ?: continue
            val end = m.p.optDoubleOrNull("endDate")?.let { SwiftDate.toMillis(it) } ?: Long.MAX_VALUE
            val times = m.p.optJSONArray("times")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: emptyList()
            for (d in 0..2) for (t in times) { val at = day0 + d * 86_400_000L + t * 60_000L; if (at in (now + 1)..minOf(end, horizon)) out += Triple(at, "💊 ${prof.s("name")}: ${m.s("name")}", "${m.s("dose")} — tap Taken / Skip in Care") }
        }
        // Punch in / out on working days.
        store.attList().filter { it.ak == "member" && !it.deleted && it.d.optString("userID") == me && it.d.optBoolean("accepted") }.forEach { m ->
            val c = store.att[m.s("companyID")]?.d ?: return@forEach
            if (!c.optBoolean("selfPunch", true)) return@forEach
            val off = c.optJSONArray("weeklyOff")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: emptyList()
            for (d in 0..2) {
                val base = day0 + d * 86_400_000L
                val wd = Calendar.getInstance().apply { timeInMillis = base }.get(Calendar.DAY_OF_WEEK)
                if (wd in off) continue
                val s = base + (m.dutyStart(c) - 5) * 60_000L; val e = base + m.dutyEnd(c) * 60_000L
                if (s > now) out += Triple(s, "Time to punch in", c.optString("name"))
                if (e > now) out += Triple(e, "Punch out before you leave", c.optString("name"))
            }
        }
        // Owners and admins: 11 am on working days — see who hasn't punched in.
        store.attList().filter { it.ak == "company" && !it.deleted && isStaff(it.d, me) }.firstOrNull()?.let { c ->
            val off = c.d.optJSONArray("weeklyOff")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: emptyList()
            for (d in 0..2) { val base = day0 + d * 86_400_000L
                if (Calendar.getInstance().apply { timeInMillis = base }.get(Calendar.DAY_OF_WEEK) in off) continue
                val at = base + 11 * 3_600_000L; if (at > now) out += Triple(at, tr("Attendance check"), tr("See who hasn't punched in today") + " · " + c.d.optString("name")) }
        }
        // Law deadlines (reply, limitation, compliance), status Open: 7 days before, 1 day before and on the day, 9 am —
        // for the person who made it and everyone on the case team (15 Dec 2026; Android did not remind these at all).
        run {
            val legal = store.bizList("legal").filter { !it.deleted }
            legal.filter { it.kind == "deadline" && it.status == "Open" && it.due != null }.forEach { r ->
                val team = store.conv(r.conv)?.let { it.isGroup && !it.left && me in it.members } == true
                if (r.owner != me && !team) return@forEach
                val matter = legal.firstOrNull { it.id == r.parentID }?.title.orEmpty()
                val day = AttData.date(AttData.key(r.due!!)) + 9 * 3_600_000L
                listOf(7 to "Deadline in 7 days", 1 to "Deadline in 1 day", 0 to "Deadline today").forEach { (ahead, label) ->
                    val at = day - ahead * 86_400_000L
                    if (at in now..horizon) out += Triple(at, "⚖️ $label: ${r.title.ifEmpty { matter }}", matter)
                }
            }
        }
        // Bills, fees, rent, instalments due (9 am on the day).
        store.bizList().filter { !it.deleted && it.owner == me && it.status in listOf("Due", "Upcoming", "Booked") }.forEach { r ->
            (r.due ?: r.date)?.let { d -> val at = AttData.date(AttData.key(d)) + 9 * 3_600_000L; if (at in now..horizon) out += Triple(at, "📒 ${BizSpecs.spec(r.module)?.title}: ${r.title.ifEmpty { r.status }}", if (r.amount != 0.0) money(r.amount) else "") }
        }
        store.finList().filter { !it.deleted && it.status == "due" }.forEach { r -> val at = AttData.date(AttData.key(r.finDate)) + 9 * 3_600_000L + 1_800_000L
            if (at in now..horizon) out += Triple(at, if (r.isIn) "Money to receive today" else "Payment due today", "${money(r.amount)} — ${r.d.optString("title").ifEmpty { r.s("category") }}") }
        store.miscList("soc").filter { !it.deleted && it.s("kind") == "bill" && it.status == "due" }.forEach { b -> val at = AttData.date(AttData.key(SwiftDate.toMillis(b.d.optDouble("due")))) + 9 * 3_600_000L
            if (at in now..horizon) out += Triple(at, "🧾 ${b.d.optString("title")}", money(b.d.optDouble("amount"))) }
        // Dated records with a status (hearings, appointments, classes, sessions, visits): evening before, morning of, 1 hour before (same as iPhone).
        store.bizList().filter { !it.deleted }.forEach { r ->
            val kind = BizSpecs.spec(r.module)?.kind(r.kind) ?: return@forEach
            if (kind.statuses.isEmpty() || r.status in kind.doneStatuses) return@forEach
            val d = r.date ?: return@forEach
            if (d <= now) return@forEach
            val what = r.title.ifEmpty { kind.label }
            val dc = Calendar.getInstance().apply { timeInMillis = d }
            val hm = String.format("%d:%02d", dc.get(Calendar.HOUR).let { if (it == 0) 12 else it }, dc.get(Calendar.MINUTE)) + if (dc.get(Calendar.AM_PM) == 0) " am" else " pm"
            val dayStart = Calendar.getInstance().apply { timeInMillis = d; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
            val eve = dayStart - 5 * 3_600_000L; val morning = dayStart + 8 * 3_600_000L; val hour = d - 3_600_000L
            if (eve in now..horizon) out += Triple(eve, "${kind.label} ${tr("tomorrow")} $hm", what)
            if (morning in now..horizon && morning < hour) out += Triple(morning, "${kind.label} ${tr("today")} $hm", what)
            if (hour in now..horizon) out += Triple(hour, "${kind.label} ${tr("in 1 hour")}", what)
        }
        // Events and meetings: one hour before.
        store.miscList("event").filter { !it.deleted }.forEach { e -> val at = SwiftDate.toMillis(e.p.optDouble("start")) - 3_600_000L; if (at in now..horizon) out += Triple(at, "🎉 In 1 hour: ${e.s("title")}", e.s("place")) }
        store.miscList("meet").filter { !it.deleted && it.s("status") == "scheduled" }.forEach { e -> val at = SwiftDate.toMillis(e.p.optDouble("start")) - 900_000L; if (at in now..horizon) out += Triple(at, "📅 In 15 min: ${e.s("title")}", if (e.p.optBoolean("online")) e.s("link") else e.s("place")) }
        // Tasks due.
        store.taskList().filter { it.status != "done" && (it.assignees.contains(me) || it.createdBy == me) && it.answer(me) != "declined" }.forEach { t -> t.due?.let { due ->
            if (due in now..horizon) out += Triple(due, "☑ Task due: ${t.title}", "")
            // A minute after a missed deadline: the owner is told to review, the people it was given to are asked why.
            val miss = due + 60_000L
            if (miss in now..horizon) {
                if (t.createdBy == me) out += Triple(miss, "🔴 Deadline missed: ${t.title}", "Review it: extend the deadline or take action")
                else if (t.answerable.contains(me)) out += Triple(miss, "🔴 Deadline missed: ${t.title}", "Give the reason in the task")
            }
            for (code in store.prefList("task.remind.${t.id}", emptyList())) {
                if (code == "D") { for (k in 1..30) { val at = due + k * 86_400_000L; if (at in now..horizon) out += Triple(at, "🔁 Still pending: ${t.title}", "Due ${dateText(due)}") } }
                else code.toLongOrNull()?.let { m -> val at = due - m * 60_000L; if (at in now..horizon) out += Triple(at, if (m > 0) "⏰ Coming up: ${t.title}" else "⚠️ Overdue: ${t.title}", "Due ${dateText(due)}") }
            }
        } }
        // Task follow-ups (1–4 times a day on chosen weekdays, until done or a date).
        store.taskList().filter { it.status != "done" && !it.deleted }.forEach { t ->
            val f = t.p.followUpObj() ?: return@forEach
            val accepted = t.assignees.contains(me) && (!t.needsAcceptance || t.answer(me)?.startsWith("accepted") == true)
            val group = f.optBoolean("wholeGroup") && store.conv(t.conv ?: "")?.members?.contains(me) == true
            if (!(t.createdBy == me || accepted || group)) return@forEach
            val until = f.optDoubleOrNull("until")?.let { SwiftDate.toMillis(it) } ?: Long.MAX_VALUE
            val times = f.optJSONArray("times")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: listOf(600)
            val days = f.optJSONArray("weekdays")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: listOf(2, 3, 4, 5, 6)
            for (d in 0..2) { val base = day0 + d * 86_400_000L
                if (Calendar.getInstance().apply { timeInMillis = base }.get(Calendar.DAY_OF_WEEK) !in days) continue
                for (m in times) { val at = base + m * 60_000L; if (at in (now + 1)..minOf(until, horizon)) out += Triple(at, "🔔 Follow up: ${t.title}", if (t.createdBy == me) "Check progress with ${t.assignees.filter { it != me }.joinToString { store.name(it) }.ifEmpty { "the group" }}" else "From ${store.name(t.createdBy)}") }
            }
        }
        // Magic moments arriving.
        store.msgs.filter { it.showAt != null && it.showAt > now && it.from != me }.forEach { out += Triple(it.showAt!!, "✨ ${store.name(it.from)}", it.text.ifEmpty { "Sent you a Magic moment" }) }

        // A25: roster photo rule — remind me at the start and end of my accepted works today and tomorrow.
        runCatching {
            val rules = store.attList().filter { it.ak == "company" && !it.deleted && it.d.optBoolean("rosterPhotos") }.map { it.id to it.d.optString("name") }.toMap()
            if (rules.isNotEmpty()) {
                val days = listOf(AttData.key(now), AttData.key(now + 86_400_000L))
                store.attList().filter { it.ak == "roster" && !it.deleted && it.status == "accepted" && it.s("companyID") in rules && it.s("day") in days }.forEach { r ->
                    val d = r.d
                    if (d.optString("userID") != me || d.optString("tag") == "Break" || d.optString("type", "work").let { it.isNotEmpty() && it != "work" }) return@forEach
                    val base = AttData.date(r.s("day")).let { Calendar.getInstance().apply { timeInMillis = it; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis }
                    val what = d.optString("title").ifEmpty { d.optString("tag") } + " · " + rules[r.s("companyID")]
                    if (!d.has("inAt")) (base + d.optInt("start") * 60_000L).let { if (it > now) out += Triple(it, "Punch in with a photo", what) }
                    if (!d.has("outAt")) (base + minOf(d.optInt("end"), 1439) * 60_000L).let { if (it > now) out += Triple(it, "Punch out with a photo", what) }
                }
            }
        }

        // Salary day (12 Dec 2026): Accounts is reminded 2 days before and on the day; after it, Accounts is followed up
        // and the owner alerted daily for a week while salaries are not marked paid. Same as iPhone.
        runCatching {
            val sy = Sync(store)
            store.attList().filter { it.ak == "company" && !it.deleted && isStaff(it.d, me) }.forEach { comp ->
                val st = sy.payStatus(comp) ?: return@forEach
                val (month, due, n) = st
                if (n.first <= 0) return@forEach
                val rules = sy.payRules(comp.id) ?: return@forEach
                val owner = comp.d.optString("ownerID") == me
                val accounts = if (rules.optString("accountsID").isEmpty()) owner else rules.optString("accountsID") == me
                val what = "${n.first} salar${if (n.first == 1) "y" else "ies"} for ${Pay.monthName(month)} — ${comp.d.optString("name")}"
                val dueDay = Calendar.getInstance().apply { timeInMillis = due; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                if (accounts) {
                    (dueDay - 2 * 86_400_000L + 10 * 3_600_000L).let { if (it > now) out += Triple(it, "Salary day in 2 days", what) }
                    (dueDay + 10 * 3_600_000L).let { if (it > now) out += Triple(it, "Salary day today", "$what to pay") }
                }
                for (i in 1..7) {
                    val at = dueDay + i * 86_400_000L + (if (owner) 11 else 10) * 3_600_000L
                    if (at <= now) continue
                    if (owner) out += Triple(at, "Salaries not paid yet", "$what · salary day was ${dateText(due)}")
                    else if (accounts) out += Triple(at, "Salaries still due", what)
                }
            }
        }

        // Daily digest at 8 am: what is stuck, pending or waiting for me (Settings → Daily digest).
        if (store.prefBool("digest", true)) runCatching {
            val att = store.attList().filter { !it.deleted }
            val mine = att.filter { it.ak == "company" && (it.d.optString("ownerID") == me || it.d.optJSONArray("admins")?.strings()?.contains(me) == true) }.map { it.id }.toSet()
            val reqs = store.buildList().filter { it.bkind == "req" && !it.deleted && ReqFlow.isOpen(it) }
            val lines = mutableListOf<String>()
            val forMe = reqs.count { r -> val i = ReqFlow.index(r.status); r.f("o_$i") == me || att.firstOrNull { it.id == r.companyID }?.d?.roles()?.any { it.optString("userID") == me && it.optString("title") == ReqFlow.roleFor.getOrNull(i) } == true }
            if (forMe > 0) lines += "$forMe requirement step(s) waiting for you"
            val stuck = reqs.count { ReqFlow.waitingDays(it) >= 2 }
            if (stuck > 0) lines += "$stuck requirement(s) stuck 2+ days"
            runCatching {
                val sy = Sync(store)
                val risky = store.buildList().filter { it.bkind == "material" && !it.deleted && sy.stockRisk(it) != 0 && sy.stockOpenReq(it) == null }
                val done = risky.count { sy.stockRisk(it) == 2 }
                if (done > 0) lines += "$done stock item(s) finished — buy now"
                if (risky.size - done > 0) lines += "${risky.size - done} stock item(s) about to finish"
            }
            val approvals = store.finList().count { !it.deleted && it.status == "pending" }
            if (approvals > 0) lines += "$approvals payment approval(s) pending"
            val voices = att.count { it.ak == "voice" && it.status == "Open" && it.d.optString("type") != "feedback" && it.s("companyID") in mine }
            if (voices > 0) lines += "$voices open grievance(s)"
            val leaves = att.count { it.ak == "leave" && it.status == "pending" && it.s("companyID") in mine }
            if (leaves > 0) lines += "$leaves leave request(s) to decide"
            if (lines.isNotEmpty()) {
                val eight = day0 + 8 * 3_600_000L
                out += Triple(if (eight > now) eight else eight + 86_400_000L, "Your day on iTeam", lines.joinToString(" · "))
            }
        }

        cancelAll(ctx, store)
        val am = ctx.getSystemService(AlarmManager::class.java)
        val list = out.sortedBy { it.first }.take(MAX)
        list.forEachIndexed { i, (at, title, body) ->
            val pi = PendingIntent.getBroadcast(ctx, 9000 + i, Intent(ctx, ReminderReceiver::class.java).putExtra("title", title).putExtra("body", body).putExtra("id", 9000 + i),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
        }
        store.setPref("remCount", list.size)
    }

    private fun cancelAll(ctx: Context, store: Store) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        for (i in 0 until store.pref("remCount", "0").toIntOrNull().let { it ?: MAX }.coerceAtLeast(MAX)) {
            PendingIntent.getBroadcast(ctx, 9000 + i, Intent(ctx, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)?.let { am.cancel(it) }
        }
    }
}


/** A task's follow-up plan. iPhone sends it as a JSON string; older Android builds sent an object — read both. */
