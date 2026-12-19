package com.jondhale.iteam.desktop

// 19 Dec 2026: Finance Pro on the PC, the same tools as the phones — cheques and bounce follow-ups, recurring payments,
// savings goals, an EMI calculator, Tally export and matching a bank statement. Works on the same Finance entries.

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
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
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

private fun numP(s: String) = Currency.strip(s).toDoubleOrNull() ?: 0.0

@Composable
fun FinanceProSheet(book: String, bookName: String, owner: Boolean, onClose: () -> Unit) {
    val tick by Engine.tick
    val all = remember(tick, book) { Engine.store.finList().filter { it.s("book") == book && !it.deleted } }
    var tab by remember { mutableStateOf(0) }
    Sheet("Finance Pro — $bookName", onClose, 900) {
        Choice(listOf(0 to "Cheques", 1 to "Recurring", 2 to "Savings goals", 3 to "EMI calculator", 4 to "Tally & bank"), tab) { tab = it }
        Spacer(Modifier.height(16.dp))
        when (tab) {
            0 -> Cheques(all, book, owner)
            1 -> Recurring(all)
            2 -> Goals(all, book, owner)
            3 -> EmiCalc()
            else -> TallyBank(all, book, bookName, owner)
        }
    }
}

@Composable
private fun Row2(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Look.t.card).padding(14.dp),
    verticalAlignment = Alignment.CenterVertically, content = content)

@Composable
private fun Cheques(all: List<Rec>, book: String, owner: Boolean) {
    val cheques = all.filter { it.s("kind") != "goal" && it.d.optString("mode") == "Cheque" }.sortedByDescending { it.finDate }
    val by = cheques.groupBy { it.d.optString("chequeStatus").ifEmpty { "issued" } }
    Row { listOf("issued", "deposited", "cleared", "bounced").forEachIndexed { i, s ->
        StatTile(s.replaceFirstChar { it.uppercase() }, "${by[s]?.size ?: 0}", if (s == "bounced") Look.red else if (s == "cleared") Look.green else Look.accText, Modifier.weight(1f), i * 50)
        if (i < 3) Spacer(Modifier.width(10.dp)) } }
    Spacer(Modifier.height(12.dp))
    if (cheques.isEmpty()) Text("No cheques yet. Choose “Cheque” as the mode when you add income or an expense.", color = Look.soft)
    cheques.forEach { r ->
        val st = r.d.optString("chequeStatus").ifEmpty { "issued" }
        Row2 {
            Column(Modifier.weight(1f)) {
                Text(inr(r.amount) + " · " + r.d.optString("title").ifEmpty { r.s("category") }, color = Look.ink, fontWeight = FontWeight.SemiBold)
                Text(listOf("No. " + r.d.optString("chequeNo").ifEmpty { "not written" }, r.d.optString("chequeBank"), day(r.finDate), if (r.isIn) "received" else "issued").filter { it.isNotBlank() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp)
                if (st == "bounced") Text("Bounced — moved back to due. Follow up with ${r.d.optString("party").ifEmpty { "the party" }}.", color = Look.redText, fontSize = 12.sp)
            }
            Choice(listOf("issued", "deposited", "cleared", "bounced").map { it to it.replaceFirstChar { c -> c.uppercase() } }, st) { s ->
                if (!owner) { Toast.show("Only the owner can change a cheque's status", ok = false); return@Choice }
                bg { Engine.sync.finSave(r, book, r.finDate, r.amount, r.s("direction"), if (s == "bounced") "due" else if (s == "cleared") "paid" else r.status, r.s("category"),
                    JSONObject(r.d.toString()).put("chequeStatus", s)); Engine.tick.intValue++ }
            }
        }
    }
}

@Composable
private fun Recurring(all: List<Rec>) {
    val rec = all.filter { it.s("kind") == "entry" && it.d.optString("repeatRule").let { r -> r.isNotEmpty() && r != "none" } }
        .groupBy { it.d.optString("title").ifEmpty { it.s("category") } + "|" + it.d.optString("repeatRule") }.values.map { l -> l.maxByOrNull { it.finDate }!! }
        .sortedBy { it.finDate }
    Text("Rent, salary, EMIs and other payments set to repeat. The phones remind you before each one.", color = Look.soft, fontSize = 13.sp)
    Spacer(Modifier.height(8.dp))
    if (rec.isEmpty()) Text("Nothing repeats yet. Choose Weekly, Monthly, Quarterly or Yearly under “Repeat” in an entry.", color = Look.soft)
    val monthly = rec.sumOf { r -> val a = r.amount * (if (r.isIn) 1 else -1)
        when (r.d.optString("repeatRule")) { "weekly" -> a * 52 / 12; "monthly" -> a; "quarterly" -> a / 3; "yearly" -> a / 12; else -> 0.0 } }
    if (rec.isNotEmpty()) Text("About " + inr(abs(monthly)) + (if (monthly < 0) " going out" else " coming in") + " each month from these.", color = Look.ink, fontWeight = FontWeight.SemiBold)
    rec.forEach { r ->
        val next = nextDue(r.finDate, r.d.optString("repeatRule"))
        Row2 {
            Column(Modifier.weight(1f)) {
                Text(r.d.optString("title").ifEmpty { r.s("category") }, color = Look.ink, fontWeight = FontWeight.SemiBold)
                Text(r.d.optString("repeatRule").replaceFirstChar { it.uppercase() } + " · last " + day(r.finDate) + " · next about " + day(next), color = Look.soft, fontSize = 12.sp)
            }
            Text((if (r.isIn) "+" else "−") + inr(r.amount), color = if (r.isIn) Look.greenText else Look.redText, fontWeight = FontWeight.Bold)
        }
    }
}

private fun nextDue(from: Long, rule: String): Long {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = from }
    val now = System.currentTimeMillis()
    var guard = 0
    while (c.timeInMillis <= now && guard++ < 600) when (rule) {
        "weekly" -> c.add(java.util.Calendar.DAY_OF_MONTH, 7); "quarterly" -> c.add(java.util.Calendar.MONTH, 3)
        "yearly" -> c.add(java.util.Calendar.YEAR, 1); else -> c.add(java.util.Calendar.MONTH, 1) }
    return c.timeInMillis
}

@Composable
private fun Goals(all: List<Rec>, book: String, owner: Boolean) {
    val goals = all.filter { it.s("kind") == "goal" }
    var name by remember { mutableStateOf("") }; var target by remember { mutableStateOf("") }
    var addTo by remember { mutableStateOf<Rec?>(null) }; var amt by remember { mutableStateOf("") }
    goals.forEach { g ->
        val t = g.d.optDouble("target", 0.0).let { if (it.isNaN()) 0.0 else it }
        val saved = all.filter { it.s("kind") == "entry" && it.d.optString("goalID") == g.id && it.status == "paid" }.sumOf { it.amount }
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Look.t.card).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.d.optString("title"), Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.SemiBold)
                Text(inr(saved) + " of " + inr(t), color = Look.ink); Spacer(Modifier.width(10.dp))
                if (owner) SoftBtn("Add savings") { addTo = g; amt = "" }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator({ if (t > 0) (saved / t).toFloat().coerceIn(0f, 1f) else 0f }, Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = Look.acc)
            if (addTo?.id == g.id) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                Field(amt, { amt = it.filter { c -> c.isDigit() || c == '.' } }, "0", Modifier.weight(1f), label = "Amount (₹)"); Spacer(Modifier.width(10.dp))
                Btn("Save", enabled = numP(amt) > 0) { val a = numP(amt)
                    bg { Engine.sync.finSave(null, book, System.currentTimeMillis(), a, "out", "paid", "Savings", Fin.data(title = "Savings — " + g.d.optString("title")).put("goalID", g.id)); Engine.tick.intValue++ }
                    addTo = null }
                Spacer(Modifier.width(6.dp)); SoftBtn("Cancel") { addTo = null }
            }
        }
    }
    if (owner) FormSection("New goal") {
        Row(verticalAlignment = Alignment.Bottom) {
            Field(name, { name = it }, "New car", Modifier.weight(1f), label = "Goal"); Spacer(Modifier.width(12.dp))
            Field(target, { target = it.filter { c -> c.isDigit() || c == '.' } }, "0", Modifier.weight(1f), label = "Target (₹)"); Spacer(Modifier.width(12.dp))
            Btn("Add goal", enabled = name.isNotBlank() && numP(target) > 0) { val n = name.trim(); val t = numP(target)
                bg { Engine.sync.finSave(null, book, System.currentTimeMillis(), 0.0, "out", "paid", "Savings", Fin.data(title = n).put("target", t), kind = "goal"); Engine.tick.intValue++ }
                name = ""; target = "" }
        }
    }
}

@Composable
private fun EmiCalc() {
    var p by remember { mutableStateOf("") }; var r by remember { mutableStateOf("") }; var n by remember { mutableStateOf("") }
    val principal = numP(p); val rate = numP(r); val months = n.toIntOrNull() ?: 0
    val emi = if (principal <= 0 || months <= 0) 0.0 else if (rate == 0.0) principal / months else {
        val m = rate / 12 / 100; val f = (1 + m).pow(months); principal * m * f / (f - 1) }
    FormSection("Loan") {
        Row { Field(p, { p = it.filter { c -> c.isDigit() || c == '.' } }, "500000", Modifier.weight(1f), label = "Loan amount (₹)"); Spacer(Modifier.width(12.dp))
            Field(r, { r = it.filter { c -> c.isDigit() || c == '.' } }, "9.5", Modifier.weight(1f), label = "Interest % a year"); Spacer(Modifier.width(12.dp))
            Field(n, { n = it.filter(Char::isDigit) }, "60", Modifier.weight(1f), label = "Months") }
    }
    if (emi > 0) {
        Row { StatTile("EMI each month", inr(emi), Look.accText, Modifier.weight(1f)); Spacer(Modifier.width(10.dp))
            StatTile("Total interest", inr(emi * months - principal), Look.orangeText, Modifier.weight(1f), 50); Spacer(Modifier.width(10.dp))
            StatTile("Total paid", inr(emi * months), Look.ink, Modifier.weight(1f), 100) }
        Spacer(Modifier.height(10.dp))
        var bal = principal; val m = rate / 12 / 100
        Text("First 12 months", color = Look.ink, fontWeight = FontWeight.SemiBold)
        (1..minOf(12, months)).forEach { i -> val interest = bal * m; val pr = emi - interest; bal = maxOf(0.0, bal - pr)
            Text("Month $i — principal ${inr(pr)} · interest ${inr(interest)} · balance ${inr(bal)}", color = Look.soft, fontSize = 12.5.sp) }
    }
}

@Composable
private fun TallyBank(all: List<Rec>, book: String, bookName: String, owner: Boolean) {
    var result by remember { mutableStateOf<String?>(null) }
    FormSection("Export to Tally (XML)", "This month's paid entries as Tally vouchers (Receipt / Payment). In Tally: Import → Vouchers.") {
        Btn("Save Tally file for this month") {
            val cal = java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0) }
            val rows = all.filter { it.s("kind") == "entry" && it.status == "paid" && it.finDate >= cal.timeInMillis }
            bg { val f = java.io.File(Pc.dataDir, "Exports").apply { mkdirs() }.let { java.io.File(it, "Tally ${bookName.replace(Regex("[^A-Za-z0-9 ._-]"), "")} ${SimpleDateFormat("MMM yyyy", Locale.US).format(java.util.Date())}.xml") }
                f.writeText(tallyXml(rows, bookName)); Toast.show("Saved ${rows.size} vouchers: ${f.name}"); runCatching { java.awt.Desktop.getDesktop().open(f.parentFile) } }
        }
    }
    FormSection("Match a bank statement (CSV)", "Date, description and amount (− for money out), or Debit / Credit columns. Entries with the same amount within 3 days are ticked as matched; the rest are added as new paid entries.") {
        Btn("Choose CSV file", enabled = owner) {
            val f = Files.pick("Bank statement (CSV)").firstOrNull() ?: return@Btn
            result = "Matching…"
            bg { result = runCatching { matchBank(book, all, f.readText()) }.getOrElse { "Couldn't read the file: ${it.message}" }; Engine.tick.intValue++ }
        }
        if (!owner) Text("Only the owner can import a statement.", color = Look.soft, fontSize = 12.sp)
        result?.let { Text(it, Modifier.padding(top = 8.dp), color = Look.accText, fontWeight = FontWeight.SemiBold) }
    }
}

private fun x(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** The same Tally voucher XML the phones make. */
fun tallyXml(rows: List<Rec>, company: String): String {
    val f = SimpleDateFormat("yyyyMMdd", Locale.US)
    val v = StringBuilder()
    rows.forEach { l ->
        val type = if (l.isIn) "Receipt" else "Payment"
        val ledger = x(l.d.optString("party").ifEmpty { l.s("category") })
        val cashBank = if (l.d.optString("mode", "Cash") == "Cash") "Cash" else "Bank"
        val amt = String.format(Locale.US, "%.2f", l.amount)
        v.append("""<TALLYMESSAGE xmlns:UDF="TallyUDF"><VOUCHER VCHTYPE="$type" ACTION="Create"><DATE>${f.format(java.util.Date(l.finDate))}</DATE><VOUCHERTYPENAME>$type</VOUCHERTYPENAME>""")
        l.d.optString("voucherNo").takeIf { it.isNotEmpty() }?.let { v.append("<VOUCHERNUMBER>${x(it)}</VOUCHERNUMBER>") }
        v.append("""<NARRATION>${x(l.d.optString("title"))}</NARRATION>""")
        v.append("""<ALLLEDGERENTRIES.LIST><LEDGERNAME>$ledger</LEDGERNAME><ISDEEMEDPOSITIVE>${if (l.isIn) "No" else "Yes"}</ISDEEMEDPOSITIVE><AMOUNT>${if (l.isIn) amt else "-$amt"}</AMOUNT></ALLLEDGERENTRIES.LIST>""")
        v.append("""<ALLLEDGERENTRIES.LIST><LEDGERNAME>$cashBank</LEDGERNAME><ISDEEMEDPOSITIVE>${if (l.isIn) "Yes" else "No"}</ISDEEMEDPOSITIVE><AMOUNT>${if (l.isIn) "-$amt" else amt}</AMOUNT></ALLLEDGERENTRIES.LIST></VOUCHER></TALLYMESSAGE>""").append('\n')
    }
    return """<ENVELOPE><HEADER><TALLYREQUEST>Import Data</TALLYREQUEST></HEADER><BODY><IMPORTDATA><REQUESTDESC><REPORTNAME>Vouchers</REPORTNAME><STATICVARIABLES><SVCURRENTCOMPANY>${x(company)}</SVCURRENTCOMPANY></STATICVARIABLES></REQUESTDESC><REQUESTDATA>
$v</REQUESTDATA></IMPORTDATA></BODY></ENVELOPE>"""
}

/** CSV lines (quotes allowed) → date, description, signed amount. Reads Debit / Credit columns when there is a header. */
private fun csvRows(text: String): List<List<String>> = text.lines().filter { it.isNotBlank() }.map { line ->
    val out = mutableListOf<String>(); val cur = StringBuilder(); var q = false
    line.forEach { ch -> when { ch == '"' -> q = !q; ch == ',' && !q -> { out += cur.toString().trim(); cur.clear() }; else -> cur.append(ch) } }
    out += cur.toString().trim(); out
}

fun matchBank(book: String, all: List<Rec>, csv: String): String {
    val fmts = listOf("dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "dd/MM/yy", "dd-MM-yy", "dd-MMM-yyyy", "dd MMM yyyy", "dd-MMM-yy").map { SimpleDateFormat(it, Locale.US).apply { isLenient = false } }
    fun date(s: String): Long? = fmts.firstNotNullOfOrNull { f -> runCatching { f.parse(s.trim())?.time }.getOrNull() }
    val table = csvRows(csv)
    val head = table.firstOrNull { r -> r.any { it.contains("debit", true) || it.contains("withdrawal", true) } }?.map { it.lowercase() }
    val di = head?.indexOfFirst { it.contains("debit") || it.contains("withdrawal") } ?: -1
    val ci = head?.indexOfFirst { it.contains("credit") || it.contains("deposit") } ?: -1
    val lines = table.mapNotNull { cols ->
        val d = cols.firstNotNullOfOrNull { date(it) } ?: return@mapNotNull null
        val amt = if (di >= 0 && ci >= 0) {
            val dr = cols.getOrNull(di)?.let { Currency.strip(it).toDoubleOrNull() } ?: 0.0
            val cr = cols.getOrNull(ci)?.let { Currency.strip(it).toDoubleOrNull() } ?: 0.0
            if (cr > 0) cr else -dr
        } else cols.reversed().firstNotNullOfOrNull { Currency.strip(it).toDoubleOrNull()?.takeIf { v -> v != 0.0 } } ?: return@mapNotNull null
        if (amt == 0.0) return@mapNotNull null
        Triple(d, cols.firstOrNull { c -> date(c) == null && Currency.strip(c).toDoubleOrNull() == null && c.isNotBlank() } ?: "Bank entry", amt)
    }
    var matched = 0; var added = 0
    val used = mutableSetOf<String>()
    for ((d, desc, amt) in lines) {
        val inFlow = amt > 0
        val hit = all.firstOrNull { r -> r.id !in used && r.s("kind") == "entry" && abs(r.amount - abs(amt)) < 0.01 && r.isIn == inFlow && abs(r.finDate - d) <= 3 * 86_400_000L }
        if (hit != null) {
            used += hit.id; matched++
            if (!hit.d.optBoolean("bankMatched")) Engine.sync.finSave(hit, book, hit.finDate, hit.amount, hit.s("direction"), "paid", hit.s("category"), JSONObject(hit.d.toString()).put("bankMatched", true))
        } else {
            added++
            Engine.sync.finSave(null, book, d, abs(amt), if (inFlow) "in" else "out", "paid", if (inFlow) "Other income" else "Bank charges",
                Fin.data(title = desc.take(60), mode = "Bank").put("bankMatched", true))
        }
    }
    return if (lines.isEmpty()) "No lines with a date and an amount were found in this file." else "✅ $matched matched · $added added from the statement"
}
