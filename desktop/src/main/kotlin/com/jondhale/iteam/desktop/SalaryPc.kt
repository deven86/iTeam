package com.jondhale.iteam.desktop

// 19 Dec 2026: Salaries on the PC (owner and admins), with the phones' own calculation (SalaryCore.kt, shared):
// pay set per person, payable days or hours from Attendance, bonus / deductions / advance, mark paid → Finance
// (Salary & wages) and the slip goes to the person; salary day and who in Accounts pays.

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONObject

private fun payName(m: Rec) = m.memberName.ifEmpty { Engine.store.name(m.d.optString("userID")) }
private fun f0(v: Double) = if (v > 0) "%.0f".format(v) else ""

@Composable
fun AttSalaries(company: Rec, tick: Int) {
    var month by remember { mutableStateOf(Pay.monthKey(Pay.previousMonth())) }
    var open by remember { mutableStateOf<Rec?>(null) }
    var rules by remember { mutableStateOf(false) }
    class R(val m: Rec, val name: String, val setup: JSONObject?, val units: Double, val gross: Double, val slip: Rec?)
    val rows = remember(tick, month, company.id) {
        val days = Pay.days(month)
        Engine.sync.attAll("member", company.id).filter { !it.deleted && it.d.optBoolean("active", true) }.sortedBy { payName(it) }.map { m ->
            val setup = Engine.sync.paySetup(m.id); val sum = Engine.sync.paySum(company, m, days)
            val g = setup?.let { payGross(it, sum, days.size) } ?: (sum.payable to 0.0)
            R(m, payName(m), setup, g.first, g.second, Engine.sync.paySlip(m.id, month))
        }
    }
    val st = remember(tick) { Engine.sync.payStatus(company) }
    val sday = Engine.sync.payRules(company.id)?.optInt("salaryDay", 0) ?: 0
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("Paid", inr(rows.filter { it.slip?.status == "paid" }.sumOf { it.slip!!.d.optDouble("net") }), Look.green, Modifier.weight(1f), 0)
        StatTile("To pay", inr(rows.filter { it.setup != null && it.slip?.status != "paid" }.sumOf { it.gross }), Look.orange, Modifier.weight(1f), 50)
        StatTile("Pay not set", "${rows.count { it.setup == null }}", Look.red, Modifier.weight(1f), 100)
    }
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SoftBtn("‹") { month = Pay.shift(month, -1) }; Text(Pay.monthName(month), Modifier.padding(horizontal = 14.dp), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        SoftBtn("›") { month = Pay.shift(month, 1) }
        Spacer(Modifier.weight(1f))
        SoftBtn("Salary day: " + if (sday > 0) "$sday of every month" else "not set") { rules = true }
        Spacer(Modifier.width(8.dp))
        SoftBtn("PDF") { bg { val f = PdfMaker.make("HR · Salaries", "Salaries — " + Pay.monthName(month), rows.map { r ->
            "${r.name}: ${if (r.slip?.status == "paid") "paid " + inr(r.slip.d.optDouble("net")) else if (r.setup != null) inr(r.gross) + " due" else "pay not set"}" }); Toast.show("PDF saved: ${f.name}") } }
    }
    st?.let { (m, due, n) -> if (n.first > 0) Text("${n.first} of ${n.second} salaries for ${Pay.monthName(m)} not paid · salary day ${day(due)}",
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background((if (due < System.currentTimeMillis()) Look.red else Look.orange).copy(alpha = 0.12f)).padding(12.dp),
        color = if (due < System.currentTimeMillis()) Look.redText else Look.orangeText, fontSize = 13.sp) }
    Text("Worked out from Attendance: monthly pay × payable days ÷ days in the month; daily pay × payable days; hourly pay × hours worked. Paid salaries go into Finance under “Salary & wages”.",
        Modifier.padding(vertical = 8.dp), color = Look.soft, fontSize = 12.sp)
    rows.forEach { r ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp)).background(Look.t.card).androidxClick { open = r.m }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(r.name, 34); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.name, color = Look.ink, fontWeight = FontWeight.SemiBold)
                Text(r.setup?.let { "${Pay.label(it.optString("payType"))} ${inr(it.optDouble("amount"))} · ${r.units} ${if (it.optString("payType") == "hour") "h" else "days"}" } ?: "Set pay", color = Look.soft, fontSize = 12.sp)
            }
            if (r.slip?.status == "paid") Text("Paid " + inr(r.slip.d.optDouble("net")), color = Look.greenText, fontWeight = FontWeight.Bold)
            else if (r.setup != null) Text(inr(r.gross), color = Look.ink, fontWeight = FontWeight.Bold)
        }
    }
    if (rules) SalaryRulesSheet(company) { rules = false }
    open?.let { m -> SalarySlipSheet(company, m, month) { open = null } }
}

@Composable
private fun SalaryRulesSheet(company: Rec, onClose: () -> Unit) {
    val cur = Engine.sync.payRules(company.id)
    var dayN by remember { mutableStateOf(cur?.optInt("salaryDay", 0) ?: 0) }
    var accounts by remember { mutableStateOf(cur?.optString("accountsID").orEmpty()) }
    val admins = company.d.optJSONArray("admins")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
    Sheet("Salary day", onClose, 560) {
        FormSection("1  Day of the month") {
            Pick("Salary day", listOf(0 to "Not set") + (1..28).map { it to "$it of every month" }, dayN, Modifier.width(320.dp)) { dayN = it }
        }
        FormSection("2  Who pays (Accounts)", "On the salary day last month's salaries are due. Accounts is reminded 2 days before and on the day; if not paid, the owner is alerted every day for a week.") {
            Pick("Accounts", listOf("" to "Owner") + admins.map { it to Engine.store.name(it) }, accounts, Modifier.width(320.dp)) { accounts = it }
        }
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Save") { val d = JSONObject().put("type", "rules").put("salaryDay", dayN).put("accountsID", accounts); bg { Engine.sync.paySave(company, null, "attpay_rules_${company.id}", d); Engine.tick.intValue++ }; onClose() } }
    }
}

@Composable
private fun SalarySlipSheet(company: Rec, m: Rec, month: String, onClose: () -> Unit) {
    val tick by Engine.tick
    val existing = Engine.sync.paySlip(m.id, month); val paid = existing?.status == "paid"
    val setup0 = Engine.sync.paySetup(m.id); val ex = existing?.d
    var payType by remember { mutableStateOf(setup0?.optString("payType", "month") ?: "month") }
    var amount by remember { mutableStateOf(setup0?.optDouble("amount")?.let { f0(it) } ?: "") }
    var bonus by remember { mutableStateOf(ex?.optDouble("bonus")?.let { f0(it) } ?: "") }
    var deduct by remember { mutableStateOf(ex?.optDouble("deduct")?.let { f0(it) } ?: "") }
    var advance by remember { mutableStateOf(ex?.optDouble("advance")?.let { f0(it) } ?: "") }
    var mode by remember { mutableStateOf(ex?.optString("mode")?.ifEmpty { null } ?: "Bank") }
    var notes by remember { mutableStateOf(ex?.optString("notes").orEmpty()) }
    fun n(s: String) = s.toDoubleOrNull() ?: 0.0
    val setup = JSONObject().put("type", "setup").put("payType", payType).put("amount", n(amount))
    val days = Pay.days(month)
    val (units, gross) = if (paid) ex!!.optDouble("payable") to ex.optDouble("gross") else remember(payType, amount, tick) { payGross(setup, Engine.sync.paySum(company, m, days), days.size) }
    val net = maxOf(0.0, gross + n(bonus) - n(deduct) - n(advance))
    fun dec(s: String) = s.filter { c -> c.isDigit() || c == '.' }
    Sheet(payName(m) + " · " + Pay.monthName(month), onClose, 720) {
        FormSection("1  How they are paid") {
            Choice(Pay.types, payType) { payType = it }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Field(amount, { amount = dec(it) }, "0", Modifier.weight(1f), label = if (payType == "hour") "Rate per hour (₹)" else if (payType == "day") "Pay per day (₹)" else "Monthly salary (₹)")
                Spacer(Modifier.width(12.dp)); SoftBtn("Save pay", enabled = n(amount) > 0) { bg { Engine.sync.paySave(company, m, "attpay_setup_${m.id}", setup); Engine.tick.intValue++ }; Toast.show("Pay saved") }
            }
        }
        FormSection("2  This month", "${if (payType == "hour") "Hours worked" else "Payable days"}: $units · Gross ${inr(gross)}") {
            Row { Field(bonus, { bonus = dec(it) }, "0", Modifier.weight(1f), label = "Bonus / overtime (₹)"); Spacer(Modifier.width(12.dp))
                Field(deduct, { deduct = dec(it) }, "0", Modifier.weight(1f), label = "Deductions (₹)"); Spacer(Modifier.width(12.dp))
                Field(advance, { advance = dec(it) }, "0", Modifier.weight(1f), label = "Advance taken (₹)") }
            Spacer(Modifier.height(10.dp))
            Choice(listOf("Bank", "UPI", "Cash", "Cheque").map { it to it }, mode) { mode = it }
            Spacer(Modifier.height(10.dp))
            Field(notes, { notes = it }, "", Modifier.fillMaxWidth(), label = "Notes")
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Look.accTint).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Net pay " + inr(net), color = Look.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(if (paid) "Already paid. Saving again updates the slip." else "Marking paid adds it to Finance (Salary & wages) and sends the slip to the person.", color = Look.soft, fontSize = 12.sp)
            }
            Btn(if (paid) "Update" else "Mark paid · " + inr(net), enabled = net > 0) {
                val d = JSONObject().put("type", "slip").put("month", month).put("payable", units).put("gross", gross).put("bonus", n(bonus)).put("deduct", n(deduct))
                    .put("advance", n(advance)).put("net", net).put("mode", mode).put("notes", notes)
                ex?.optDoubleOrNull("paidOn")?.let { d.put("paidOn", it) }
                val s0 = setup0; val st = setup
                bg { if (s0 == null || s0.optString("payType") != st.optString("payType") || s0.optDouble("amount") != st.optDouble("amount")) Engine.sync.paySave(company, m, "attpay_setup_${m.id}", st)
                    Engine.sync.payMarkPaid(company, m, d); Engine.tick.intValue++ }
                onClose()
            }
        }
    }
}
