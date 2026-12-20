package com.jondhale.iteam

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

// Salary logic shared by Android and the PC (split from Salary.kt, 19 Dec 2026): pay types, the month's payable days
// from Attendance, gross pay, saving setups and slips, marking a salary paid (into Finance), salary-day status.
object Pay {
    val types = listOf("month" to "Monthly", "day" to "Daily", "hour" to "Hourly")
    fun label(t: String) = types.firstOrNull { it.first == t }?.second ?: "Monthly"
    fun monthKey(ms: Long) = AttData.key(ms).take(7)
    fun monthStart(key: String): Long = AttData.date("$key-01")
    fun previousMonth(): Long = Calendar.getInstance().apply { add(Calendar.MONTH, -1); set(Calendar.DAY_OF_MONTH, 15) }.timeInMillis
    fun shift(key: String, by: Int): String = monthKey(Calendar.getInstance().apply { timeInMillis = monthStart(key); set(Calendar.DAY_OF_MONTH, 15); add(Calendar.MONTH, by) }.timeInMillis)
    fun monthName(key: String): String = java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(monthStart(key)))
    fun days(key: String): List<Long> {
        val c = Calendar.getInstance().apply { timeInMillis = monthStart(key); set(Calendar.HOUR_OF_DAY, 12) }
        return (0 until c.getActualMaximum(Calendar.DAY_OF_MONTH)).map { c.timeInMillis + it * 86_400_000L }
    }
}

/** Counts of each day status, minutes worked and payable days — the same rule as iPhone (present + ½ half days + paid leave + holidays + offs). */
class PaySum(val counts: Map<String, Int>, val minutes: Int) {
    fun n(s: String) = counts[s] ?: 0
    val present get() = n("present") + n("grace") + n("late")
    val payable get() = present + n("halfday") * 0.5 + n("leave") + n("holiday") + n("off")
    val working get() = present + n("halfday") + n("absent") + n("leave") + n("unpaid")
}

fun Sync.paySum(company: Rec, m: Rec, days: List<Long>): PaySum {
    val now = System.currentTimeMillis()
    val all = attAll("entry", company.id).filter { !it.deleted && it.s("memberID") == m.id }.associateBy { it.s("day") }
    val leaves = attAll("leave", company.id).filter { !it.deleted && it.s("memberID") == m.id }
    val hol = attAll("holiday", company.id).filter { !it.deleted }
    val counts = mutableMapOf<String, Int>(); var mins = 0
    for (d in days) {
        if (d > now) continue
        val e = all[AttData.key(d)]
        val st = attStatus(m, company.d, d, e, leaves, hol)
        counts[st] = (counts[st] ?: 0) + 1
        if (e != null) mins += attWorked(e.d)
    }
    return PaySum(counts, mins)
}

fun Sync.payAll(company: String) = attAll("pay", company).filter { !it.deleted }
fun Sync.payRules(company: String): JSONObject? = store.attRec("attpay_rules_$company")?.takeIf { !it.deleted }?.d
fun Sync.paySetup(member: String): JSONObject? = store.attRec("attpay_setup_$member")?.takeIf { !it.deleted }?.d
fun Sync.paySlip(member: String, month: String): Rec? = store.attRec("attpay_slip_${member}_$month")?.takeIf { !it.deleted }

/** Gross for a month: monthly × payable ÷ days in month; daily × payable; hourly × hours worked. */
fun payGross(setup: JSONObject, s: PaySum, daysInMonth: Int): Pair<Double, Double> {
    val a = setup.optDouble("amount", 0.0)
    return when (setup.optString("payType", "month")) {
        "day" -> s.payable to Math.round(a * s.payable).toDouble()
        "hour" -> { val h = Math.round(s.minutes / 6.0) / 10.0; h to Math.round(a * h).toDouble() }
        else -> s.payable to Math.round(a * s.payable / maxOf(1, daysInMonth)).toDouble()
    }
}

fun Sync.paySave(company: Rec, member: Rec?, id: String, data: JSONObject, status: String = "", loud: Boolean = false, preview: String? = null) {
    val d = JSONObject(data.toString())
    if (d.optString("byName").isEmpty()) d.put("byName", store.myName)
    if (member != null) {
        d.put("userID", member.d.optString("userID"))
        if (d.optString("name").isEmpty()) d.put("name", member.memberName.ifEmpty { store.name(member.d.optString("userID")) })
    }
    val item = JSONObject().put("id", id).put("kind", "pay").put("companyID", company.id).put("memberID", member?.id ?: "")
        .put("day", AttData.key(System.currentTimeMillis())).put("status", status).put("deleted", false).put("at", SwiftDate.now())
        .put("data", E2E.b64(d.toString().toByteArray())).put("by", me)
    attSend(listOf(item), company.d, about = if (d.optString("type") == "review") "" else member?.d?.optString("userID").orEmpty(), loud = loud, preview = preview)
}

fun Sync.payMarkPaid(company: Rec, member: Rec, slip: JSONObject) {
    val d = JSONObject(slip.toString()).put("type", "slip")
    if (!d.has("paidOn")) d.put("paidOn", SwiftDate.now())
    val id = "attpay_slip_${member.id}_${d.optString("month")}"
    val nm = member.memberName.ifEmpty { store.name(member.d.optString("userID")) }
    paySave(company, member, id, d, "paid", loud = true, preview = "💰 Salary paid — $nm · ${Pay.monthName(d.optString("month"))}")
    val f = JSONObject().put("title", "Salary — $nm — ${Pay.monthName(d.optString("month"))}").put("party", nm).put("mode", d.optString("mode", "Bank"))
        .put("note", d.optString("notes")).put("reference", "").put("chequeNo", "").put("chequeBank", "").put("chequeStatus", "").put("repeatRule", "none")
    finSave(null, company.id, System.currentTimeMillis(), d.optDouble("net", 0.0), "out", "paid", "Salary & wages", f, id = "fin_$id")
}

/** This month's salary day status: last month's salaries, how many people with pay set are not paid. */
fun Sync.payStatus(company: Rec): Triple<String, Long, Pair<Int, Int>>? {
    val rules = payRules(company.id) ?: return null
    val day = rules.optInt("salaryDay", 0); if (day <= 0) return null
    val due = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, minOf(day, 28)); set(Calendar.HOUR_OF_DAY, 10); set(Calendar.MINUTE, 0) }.timeInMillis
    val month = Pay.monthKey(Pay.previousMonth())
    val people = attAll("member", company.id).filter { !it.deleted && it.d.optBoolean("active", true) && paySetup(it.id) != null }
    val unpaid = people.count { paySlip(it.id, month)?.status != "paid" }
    return Triple(month, due, unpaid to people.size)
}

// Promotion review (moved here from Salary.kt on 20 Dec 2026 so the PC scores people the same way as the phones).
fun Sync.promotionScore(company: Rec, m: Rec, months: Int = 3): Pair<Int, List<String>> {
    val uid = m.d.optString("userID")
    val days = (0 until months).flatMap { i -> Pay.days(Pay.monthKey(Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 15); add(Calendar.MONTH, -i) }.timeInMillis)) }
    val s = paySum(company, m, days)
    var got = 0.0; var out = 0.0; val why = mutableListOf<String>()
    if (s.working > 0) {
        val p = (s.present + s.n("halfday") * 0.5 + s.n("leave")) / s.working
        got += 35 * p; out += 35
        why += "${if (p >= 0.92) "✅" else if (p >= 0.8) "➖" else "⚠️"} Attendance ${(p * 100).toInt()}% — ${s.present} present, ${s.n("absent")} absent, ${s.n("unpaid")} unpaid leave"
        if (s.present > 0) {
            val late = s.n("late").toDouble() / s.present
            got += 20 * (1 - late); out += 20
            why += "${if (late <= 0.05) "✅" else if (late <= 0.15) "➖" else "⚠️"} On time ${((1 - late) * 100).toInt()}% — late ${s.n("late")} times"
        }
    } else why += "➖ No attendance in this period"
    if (uid.isNotEmpty()) {
        val since = Calendar.getInstance().apply { add(Calendar.MONTH, -months) }.timeInMillis
        val tasks = store.taskList().filter { !it.deleted && uid in it.assignees && (it.p.optDoubleOrNull("createdAt")?.let { c -> SwiftDate.toMillis(c) } ?: 0L) >= since }
        val done = tasks.filter { it.status == "done" }
        val withDue = done.filter { it.due != null }
        val onTime = withDue.count { t -> (t.p.optDoubleOrNull("completedAt")?.let { SwiftDate.toMillis(it) } ?: Long.MAX_VALUE) <= (t.due ?: 0L) + 86_400_000L }
        val overdue = tasks.count { it.status != "done" && (it.due ?: Long.MAX_VALUE) < System.currentTimeMillis() }
        if (tasks.isNotEmpty()) {
            val doneRate = done.size.toDouble() / tasks.size
            val timeRate = if (withDue.isEmpty()) doneRate else onTime.toDouble() / withDue.size
            got += 30 * (doneRate * 0.5 + timeRate * 0.5); out += 30
            why += "${if (doneRate >= 0.8 && timeRate >= 0.8) "✅" else if (doneRate >= 0.6) "➖" else "⚠️"} Tasks: ${done.size} of ${tasks.size} done, $onTime of ${withDue.size} on time${if (overdue > 0) ", $overdue overdue" else ""}"
        } else why += "➖ No tasks given in this period"
    }
    // 13 Dec 2026 (fuller score, same as iPhone): meetings attended, approvals answered in time, CRM work.
    if (uid.isNotEmpty()) {
        val since = Calendar.getInstance().apply { add(Calendar.MONTH, -months) }.timeInMillis
        val nowMs = System.currentTimeMillis()
        val meets = store.miscList("meet").filter { !it.deleted && it.p.optString("status") != "cancelled" && SwiftDate.toMillis(it.p.optDouble("start")) >= since &&
            SwiftDate.toMillis(it.p.optDouble("end", it.p.optDouble("start"))) < nowMs && (it.p.optJSONArray("expected")?.strings() ?: emptyList()).contains(uid) }
        if (meets.isNotEmpty()) {
            val went = meets.count { (it.p.optJSONArray("attended")?.strings() ?: emptyList()).contains(uid) }; val r = went.toDouble() / meets.size
            got += 10 * r; out += 10
            why += "${if (r >= 0.85) "✅" else if (r >= 0.6) "➖" else "⚠️"} Meetings: attended $went of ${meets.size}"
        }
        val appr = store.miscList("appr").filter { !it.deleted && (it.p.optJSONArray("approvers")?.strings() ?: emptyList()).contains(uid) &&
            (it.p.optDoubleOrNull("createdAt")?.let { c -> SwiftDate.toMillis(c) } ?: 0L) >= since }
        if (appr.isNotEmpty()) {
            fun created(a: Rec) = a.p.optDoubleOrNull("createdAt")?.let { SwiftDate.toMillis(it) } ?: 0L
            val answered = appr.filter { it.p.optJSONObject("decisions")?.optJSONObject(uid) != null }
            val quick = answered.count { a -> (a.p.optJSONObject("decisions")!!.getJSONObject(uid).optDoubleOrNull("at")?.let { SwiftDate.toMillis(it) } ?: Long.MAX_VALUE) - created(a) <= 2 * 86_400_000L }
            val waiting = appr.count { it.p.optJSONObject("decisions")?.optJSONObject(uid) == null && nowMs - created(it) > 2 * 86_400_000L }
            val r = answered.size.toDouble() / appr.size * 0.5 + (if (answered.isEmpty()) 0.0 else quick.toDouble() / answered.size) * 0.5
            got += 10 * r; out += 10
            why += "${if (r >= 0.8) "✅" else if (r >= 0.5) "➖" else "⚠️"} Approvals: answered ${answered.size} of ${appr.size}, $quick within 2 days${if (waiting > 0) ", $waiting waiting over 2 days" else ""}"
        }
        val leads = store.miscList("crml").filter { !it.deleted && (it.s("ownerID") == uid || it.owner == uid || (it.p.optJSONArray("assignees")?.strings() ?: emptyList()).contains(uid)) &&
            (it.s("companyID").isEmpty() || it.s("companyID") == company.id) }
        if (leads.isNotEmpty()) {
            val won = leads.count { it.s("stage") == "won" }; val lost = leads.count { it.s("stage") == "lost" }
            val open = leads.filter { it.s("stage") != "won" && it.s("stage") != "lost" }
            val late = open.count { l -> l.p.optDoubleOrNull("nextFollowUp")?.let { SwiftDate.toMillis(it) < nowMs - 86_400_000L } == true }
            val r = (if (won + lost == 0) 0.5 else won.toDouble() / (won + lost)) * 0.5 + (if (open.isEmpty()) 1.0 else 1 - late.toDouble() / open.size) * 0.5
            got += 10 * r; out += 10
            why += "${if (r >= 0.7) "✅" else if (r >= 0.45) "➖" else "⚠️"} CRM: $won won, $lost lost, ${open.size} open${if (late > 0) ", $late follow-up(s) overdue" else ""}"
        }
    }
    val year = System.currentTimeMillis() - 365L * 86_400_000L
    val hr = attAll("hr", company.id).filter { !it.deleted && it.s("memberID") == m.id && it.status != "revoked" && it.created >= year }
    val w = hr.count { it.d.optString("type") == "warning" }; val memo = hr.count { it.d.optString("type") == "memo" }; val disc = hr.count { it.d.optString("type") == "disciplinary" }
    val conduct = if (disc > 0) 0.0 else if (memo > 0) 0.3 else if (w > 0) 0.6 else 1.0
    got += 15 * conduct; out += 15
    why += if (conduct == 1.0) "✅ No warnings this year" else "⚠️ Conduct: $w warning(s), $memo memo(s), $disc disciplinary"
    if (uid.isNotEmpty()) {
        val reqs = store.buildList().filter { it.bkind == "req" && !it.deleted && it.companyID == company.id }
        val pts = stockPoints(reqs).firstOrNull { it.first == uid }?.third ?: 0
        if (pts > 0) why += "⭐ $pts badge points in Stock & procurement"
    }
    return (if (out > 0) Math.round(got / out * 100).toInt() else 0) to why
}
