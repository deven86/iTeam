package com.jondhale.iteam

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

// Salary, salary day and promotion review (HR · owner and admins) — asked 11 Dec 2026 (A30). Same records as iPhone:
// attendance kind "pay" — setup "attpay_setup_<member>", slip "attpay_slip_<member>_<yyyy-MM>", rules "attpay_rules_<company>",
// review "attpay_rev_<id>". Only the owner and admins write them; the person receives their own setup and slips.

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

/** Promotion review from Attendance, punctuality, Tasks and HR conduct over the last 3 months — the same weights as iPhone. */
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

private val Warn = Color(0xFFF57C00)
private val Bad = Color(0xFFD32F2F)

private fun payName(app: AppState, m: Rec) = m.memberName.ifEmpty { app.store.name(m.d.optString("userID")) }

@Composable
fun SalaryScreen(app: AppState, companyID: String, onBack: () -> Unit) {
    val company = app.store.attRec(companyID)
    if (company == null) { Scaffold(topBar = { PremiumTopBar(tr("Salaries"), onBack) }) { Text(tr("Not available"), Modifier.padding(it).padding(24.dp)) }; return }
    var month by remember { mutableStateOf(Pay.monthKey(Pay.previousMonth())) }
    var rules by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Rec?>(null) }
    data class Row(val m: Rec, val name: String, val setup: JSONObject?, val units: Double, val gross: Double, val slip: Rec?)
    val rows = remember(app.tick, month) {
        val days = Pay.days(month)
        app.sync.attAll("member", companyID).filter { !it.deleted && it.d.optBoolean("active", true) }.sortedBy { payName(app, it) }.map { m ->
            val setup = app.sync.paySetup(m.id)
            val sum = app.sync.paySum(company, m, days)
            val g = setup?.let { payGross(it, sum, days.size) } ?: (sum.payable to 0.0)
            Row(m, payName(app, m), setup, g.first, g.second, app.sync.paySlip(m.id, month))
        }
    }
    val st = remember(app.tick) { app.sync.payStatus(company) }
    val day = app.sync.payRules(companyID)?.optInt("salaryDay", 0) ?: 0
    Scaffold(topBar = { PremiumTopBar(tr("Salaries"), onBack) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        IconButton({ runCatching { Reports.share(ctx, "HR · Salaries", "Salaries — " + Pay.monthName(month), rows.map { r ->
            "${r.name}: ${if (r.slip?.status == "paid") "paid " + money(r.slip.d.optDouble("net")) else if (r.setup != null) money(r.gross) + " due" else "pay not set"}" }) } }) {
            Text("PDF", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
    } }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            item {
                StatTiles(money(rows.filter { it.slip?.status == "paid" }.sumOf { it.slip!!.d.optDouble("net") }) to "Paid",
                    money(rows.filter { it.setup != null && it.slip?.status != "paid" }.sumOf { it.gross }) to "To pay",
                    "${rows.count { it.setup == null }}" to "Pay not set")
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    TextButton({ month = Pay.shift(month, -1) }) { Text("‹") }
                    Text(Pay.monthName(month), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton({ month = Pay.shift(month, 1) }) { Text("›") }
                }
                ListItem(headlineContent = { Text(tr("Salary day")) }, supportingContent = { Text(if (day > 0) "$day " + tr("of every month") else tr("Not set")) },
                    modifier = Modifier.clickable { rules = true })
                st?.let { (m, due, n) -> if (n.first > 0) NoteCard("${n.first} of ${n.second} " + tr("salaries for") + " ${Pay.monthName(m)} " + tr("not paid") + " · " + tr("salary day") + " " + dateText(due), warn = due < System.currentTimeMillis()) }
                Text(tr("Worked out from Attendance: monthly pay × payable days ÷ days in the month; daily pay × payable days; hourly pay × hours worked. Paid salaries go into Finance under “Salary & wages”."),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
            }
            items(rows, key = { it.m.id }) { r ->
                ListItem(headlineContent = { Text(r.name, fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text(r.setup?.let { "${Pay.label(it.optString("payType"))} ${money(it.optDouble("amount"))} · ${r.units} ${if (it.optString("payType") == "hour") "h" else tr("days")}" } ?: tr("Set pay")) },
                    trailingContent = {
                        if (r.slip?.status == "paid") Text(tr("Paid") + " " + money(r.slip.d.optDouble("net")), color = Color(0xFF2E7D32), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        else if (r.setup != null) Text(money(r.gross), fontWeight = FontWeight.Bold)
                    }, modifier = Modifier.clickable { open = r.m })
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
    if (rules) SalaryRulesDialog(app, company) { rules = false }
    open?.let { m -> SalarySlipDialog(app, company, m, month) { open = null } }
}

@Composable
private fun SalaryRulesDialog(app: AppState, company: Rec, onClose: () -> Unit) {
    val cur = app.sync.payRules(company.id)
    var day by remember { mutableStateOf(cur?.optInt("salaryDay", 0) ?: 0) }
    var accounts by remember { mutableStateOf(cur?.optString("accountsID").orEmpty()) }
    val admins = company.d.optJSONArray("admins")?.strings().orEmpty()
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Salary day")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ day = (day - 1).coerceAtLeast(0) }) { Text("−") }
                Text(if (day == 0) tr("Not set") else "$day " + tr("of every month"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton({ day = (day + 1).coerceAtMost(28) }) { Text("+") }
            }
            Text(tr("Accounts (pays salaries)"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().clickable { accounts = "" }, verticalAlignment = Alignment.CenterVertically) { RadioButton(accounts.isEmpty(), { accounts = "" }); Text(tr("Owner")) }
            admins.forEach { a -> Row(Modifier.fillMaxWidth().clickable { accounts = a }, verticalAlignment = Alignment.CenterVertically) { RadioButton(accounts == a, { accounts = a }); Text(app.store.name(a)) } }
            Text(tr("On the salary day, last month's salaries are due. Accounts is reminded 2 days before and on the day. If they are not marked paid, Accounts is followed up and the owner is alerted every day for a week."),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({
        val d = JSONObject().put("type", "rules").put("salaryDay", day).put("accountsID", accounts)
        app.bg { app.sync.paySave(company, null, "attpay_rules_${company.id}", d) }; onClose()
    }) { Text(tr("Save")) } }, dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}

@Composable
private fun SalarySlipDialog(app: AppState, company: Rec, m: Rec, month: String, onClose: () -> Unit) {
    val name = payName(app, m)
    val existing = app.sync.paySlip(m.id, month)
    val paid = existing?.status == "paid"
    val setup0 = app.sync.paySetup(m.id)
    var payType by remember { mutableStateOf(setup0?.optString("payType", "month") ?: "month") }
    var amount by remember { mutableStateOf(setup0?.optDouble("amount")?.takeIf { it > 0 }?.let { "%.0f".format(it) } ?: "") }
    val ex = existing?.d
    var bonus by remember { mutableStateOf(ex?.optDouble("bonus")?.takeIf { it > 0 }?.let { "%.0f".format(it) } ?: "") }
    var deduct by remember { mutableStateOf(ex?.optDouble("deduct")?.takeIf { it > 0 }?.let { "%.0f".format(it) } ?: "") }
    var advance by remember { mutableStateOf(ex?.optDouble("advance")?.takeIf { it > 0 }?.let { "%.0f".format(it) } ?: "") }
    var mode by remember { mutableStateOf(ex?.optString("mode")?.ifEmpty { null } ?: "Bank") }
    var notes by remember { mutableStateOf(ex?.optString("notes").orEmpty()) }
    val setup = JSONObject().put("type", "setup").put("payType", payType).put("amount", amount.toDoubleOrNull() ?: 0.0)
    val days = Pay.days(month)
    val (units, gross) = if (paid) ex!!.optDouble("payable") to ex.optDouble("gross") else remember(payType, amount, app.tick) { payGross(setup, app.sync.paySum(company, m, days), days.size) }
    val net = maxOf(0.0, gross + (bonus.toDoubleOrNull() ?: 0.0) - (deduct.toDoubleOrNull() ?: 0.0) - (advance.toDoubleOrNull() ?: 0.0))
    AlertDialog(onDismissRequest = onClose, title = { Text("$name · ${Pay.monthName(month)}") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(tr("How they are paid"), fontWeight = FontWeight.SemiBold)
            Row { Pay.types.forEach { (k, l) -> FilterChip(payType == k, { payType = k }, { Text(tr(l)) }, Modifier.padding(end = 6.dp)) } }
            OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text(if (payType == "hour") Currency.label("Rate per hour") else if (payType == "day") Currency.label("Pay per day") else Currency.label("Monthly salary")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
            TextButton({ app.bg { app.sync.paySave(company, m, "attpay_setup_${m.id}", setup) } }, enabled = (amount.toDoubleOrNull() ?: 0.0) > 0) { Text(tr("Save pay")) }
            HorizontalDivider()
            Text("${tr(if (payType == "hour") "Hours worked" else "Payable days")}: $units · ${tr("Gross")} ${money(gross)}", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            listOf(Triple(Currency.label("Bonus / overtime"), bonus) { v: String -> bonus = v }, Triple(Currency.label("Deductions"), deduct) { v: String -> deduct = v },
                Triple(Currency.label("Advance taken"), advance) { v: String -> advance = v }).forEach { (l, v, set) ->
                OutlinedTextField(v, { set(it.filter { c -> c.isDigit() || c == '.' }) }, label = { Text(l) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            Row { listOf("Bank", "UPI", "Cash", "Cheque").forEach { k -> FilterChip(mode == k, { mode = k }, { Text(k) }, Modifier.padding(end = 6.dp)) } }
            OutlinedTextField(notes, { notes = it }, label = { Text(tr("Notes")) }, modifier = Modifier.fillMaxWidth())
            Text(tr("Net pay") + ": " + money(net), fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 6.dp))
            Text(if (paid) tr("Already paid. Saving again updates the slip.") else tr("Marking paid adds it to Finance (Salary & wages) and sends the slip to the person."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({
        val d = JSONObject().put("type", "slip").put("month", month).put("payable", units).put("gross", gross).put("bonus", bonus.toDoubleOrNull() ?: 0.0)
            .put("deduct", deduct.toDoubleOrNull() ?: 0.0).put("advance", advance.toDoubleOrNull() ?: 0.0).put("net", net).put("mode", mode).put("notes", notes)
        ex?.optDoubleOrNull("paidOn")?.let { d.put("paidOn", it) }
        app.bg {
            if (setup0 == null || setup0.optString("payType") != payType || setup0.optDouble("amount") != (amount.toDoubleOrNull() ?: 0.0)) app.sync.paySave(company, m, "attpay_setup_${m.id}", setup)
            app.sync.payMarkPaid(company, m, d)
        }; onClose()
    }, enabled = net > 0) { Text(if (paid) tr("Update") else tr("Mark paid") + " · " + money(net)) } }, dismissButton = { TextButton(onClose) { Text(tr("Close")) } })
}

/** Salary (and, for owner/admins, promotion review) on a person's HR file. */
@Composable
fun PayFileSection(app: AppState, company: Rec, m: Rec, staff: Boolean) {
    val setup = app.sync.paySetup(m.id)
    val slips = remember(app.tick) { app.sync.payAll(company.id).filter { it.s("memberID") == m.id && it.d.optString("type") == "slip" && it.status == "paid" }.sortedByDescending { it.d.optString("month") } }
    var slipFor by remember { mutableStateOf<String?>(null) }
    var show by remember { mutableStateOf<Rec?>(null) }
    Column {
        SectionHeader(tr("Salary"))
        Text(setup?.let { "${tr(Pay.label(it.optString("payType")))} ${money(it.optDouble("amount"))}" } ?: tr(if (staff) "Pay not set yet." else "No salary details yet."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        slips.take(12).forEach { r ->
            Row(Modifier.fillMaxWidth().clickable { if (staff) slipFor = r.d.optString("month") else show = r }.padding(vertical = 6.dp)) {
                Text(Pay.monthName(r.d.optString("month")), Modifier.weight(1f)); Text(tr("Paid") + " " + money(r.d.optDouble("net")), fontWeight = FontWeight.SemiBold)
            }
        }
        if (staff) TextButton({ slipFor = Pay.monthKey(Pay.previousMonth()) }) { Text(tr("Salary for") + " " + Pay.monthName(Pay.monthKey(Pay.previousMonth()))) }
        if (staff) PromotionBlock(app, company, m)
    }
    slipFor?.let { mk -> SalarySlipDialog(app, company, m, mk) { slipFor = null } }
    show?.let { r -> val d = r.d
        AlertDialog(onDismissRequest = { show = null }, title = { Text(Pay.monthName(d.optString("month"))) }, text = { Column {
            Text(company.d.optString("name"), fontWeight = FontWeight.SemiBold)
            Text(tr("Payable days / hours") + ": " + d.optDouble("payable")); Text(tr("Gross") + ": " + money(d.optDouble("gross")))
            if (d.optDouble("bonus") > 0) Text(tr("Bonus / overtime") + ": " + money(d.optDouble("bonus")))
            if (d.optDouble("deduct") > 0) Text(tr("Deductions") + ": − " + money(d.optDouble("deduct")))
            if (d.optDouble("advance") > 0) Text(tr("Advance") + ": − " + money(d.optDouble("advance")))
            Text(tr("Net pay") + ": " + money(d.optDouble("net")), fontWeight = FontWeight.Bold)
            Text(d.optString("mode") + (d.dateMs("paidOn")?.let { " · " + dateText(it) } ?: ""))
        } }, confirmButton = { TextButton({ show = null }) { Text(tr("Close")) } })
    }
}

@Composable
private fun PromotionBlock(app: AppState, company: Rec, m: Rec) {
    val res = remember(app.tick, m.id) { app.sync.promotionScore(company, m) }
    val past = remember(app.tick) { app.sync.payAll(company.id).filter { it.s("memberID") == m.id && it.d.optString("type") == "review" }.sortedByDescending { it.created } }
    var notes by remember { mutableStateOf("") }
    val (score, why) = res
    val ready = score >= 75 && why.none { it.contains("disciplinary") && !it.contains("0 disciplinary") }
    SectionHeader(tr("Promotion review"))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$score", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = if (ready) Color(0xFF2E7D32) else if (score >= 60) Warn else Bad)
        Column(Modifier.padding(start = 10.dp)) {
            Text(tr(if (ready) "Promote — ready" else if (score >= 60) "Not yet — close" else "Not yet"), fontWeight = FontWeight.Bold)
            Text(tr("Score out of 100, last 3 months"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    why.forEach { Text(it, fontSize = 12.sp) }
    OutlinedTextField(notes, { notes = it }, label = { Text(tr("Your note (why)")) }, modifier = Modifier.fillMaxWidth())
    Row {
        listOf("promote" to "Promote", "notYet" to "Not yet").forEach { (k, l) ->
            Button({ val d = JSONObject().put("type", "review").put("decision", k).put("score", score).put("reasons", JSONArray(why)).put("notes", notes)
                app.bg { app.sync.paySave(company, m, "attpay_rev_" + newID(), d, k) }; notes = "" }, Modifier.padding(end = 8.dp)) { Text(tr(l)) }
        }
    }
    past.take(5).forEach { p ->
        Text("${if (p.d.optString("decision") == "promote") "⬆️ " + tr("Promoted") else "⏸ " + tr("Not yet")} · ${p.d.optInt("score")} · ${dateText(p.created)} · ${p.d.optString("byName")}" +
            p.d.optString("notes").let { if (it.isEmpty()) "" else " — $it" }, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
    Text(tr("Worked out from Attendance, punctuality, Tasks, Meetings, Approvals, CRM and HR conduct (with Stock badge points shown). Only the parts with data count. The score explains; you decide. Decisions stay with the owner and admins."),
        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
}
