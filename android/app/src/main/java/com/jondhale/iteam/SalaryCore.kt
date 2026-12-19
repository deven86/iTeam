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

