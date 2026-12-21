package com.jondhale.iteam

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/** Legal: case expenses (separate from fees) and the case discussion — same as the iPhone's LegalMoney.swift. */
object LegalMoney {
    val expenseTypes = listOf("Court fee stamps", "Filing & process fees", "Typing & xerox", "Certified copies", "Notary & affidavit",
        "Travel", "Courier & postage", "Clerk charges", "Counsel / senior advocate fees", "Other")
    const val TEAM_ONLY = "Team only (not the client)"

    data class Totals(val feesDue: Double, val feesPaid: Double, val toRecover: Double, val recovered: Double, val spent: Double) { val totalDue get() = feesDue + toRecover }
    fun totals(kids: List<Rec>): Totals {
        val live = kids.filter { !it.deleted }
        val fees = live.filter { it.kind == "fee" }; val ex = live.filter { it.kind == "expense" }
        return Totals(fees.filter { it.status != "Paid" }.sumOf { it.amount }, fees.filter { it.status == "Paid" }.sumOf { it.amount },
            ex.filter { it.status == "To recover" }.sumOf { it.amount }, ex.filter { it.status == "Recovered" }.sumOf { it.amount }, ex.sumOf { it.amount })
    }
    fun clientCanSee(c: Rec): Boolean = when (c.kind) {
        "expense" -> c.status != "Not recoverable"
        "comment" -> c.s("subtitle") != TEAM_ONLY
        else -> true
    }
}

/** Legal expense → Finance (spent), and its recovery → Finance (received back). Called after saveBiz. */
fun Sync.legalBridge(p: JSONObject) {
    if (p.optString("module") != "legal" || p.optString("kind") != "expense") return
    val matter = store.bizRec(p.optString("parentID"))
    var book = matter?.extra("company").orEmpty()
    if (book.isEmpty() || attCompany(book)?.let { c -> c.optString("ownerID") == me || (c.optJSONArray("admins")?.let { a -> (0 until a.length()).any { a.optString(it) == me } } == true) } != true) book = "personal"
    val ex = p.optJSONObject("extra") ?: JSONObject()
    val byClient = ex.optString("Paid by (advocate / client / firm)").contains("client", true)
    val amount = p.optDouble("amount", 0.0).let { if (it.isNaN()) 0.0 else it }
    val date = p.optDoubleOrNull("date")?.let { SwiftDate.toMillis(it) } ?: System.currentTimeMillis()
    val caseName = matter?.title.orEmpty(); val type = p.optString("subtitle")
    fun put(id: String, dir: String, cat: String, title: String, on: Boolean) {
        val existing = store.finList().firstOrNull { it.id == id }
        if (!on && existing == null) return
        val d = existing?.d?.let { JSONObject(it.toString()) } ?: JSONObject()
        d.put("title", title).put("party", caseName).put("reference", type)
        ex.optString("Payment mode").takeIf { it.isNotEmpty() }?.let { d.put("mode", it) }
        finSave(existing, book, date, amount, dir, "paid", cat, d, deleted = p.optBoolean("deleted") || !on || amount == 0.0, id = id)
    }
    put("fin_le_" + p.optString("id"), "out", "Legal expenses", "Case expense: $type — $caseName", !byClient)
    put("fin_lr_" + p.optString("id"), "in", "Reimbursements", "Expense recovered: $type — $caseName", p.optString("status") == "Recovered" && !byClient)
}

@Composable
fun LegalMoneyCard(kids: List<Rec>, app: AppState? = null, matter: Rec? = null) {
    val t = LegalMoney.totals(kids)
    if (t.feesDue + t.feesPaid + t.spent <= 0) return
    var asking by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr("Money on this matter"), fontWeight = FontWeight.Bold)
            listOf("Fees due" to t.feesDue, "Expenses to recover" to t.toRecover, "Total due from client" to t.totalDue,
                "Received (fees + expenses)" to t.feesPaid + t.recovered, "All case expenses" to t.spent).forEach { (l, v) ->
                Row { Text(tr(l), Modifier.weight(1f), fontWeight = if (l.startsWith("Total")) FontWeight.Bold else null); Text(money(v), fontWeight = if (l.startsWith("Total")) FontWeight.Bold else null) }
            }
            // The advocate may remind the client: in our own chat when the client is on iTeam, else through another app.
            if (app != null && matter != null && t.totalDue > 0) {
                val parts = listOfNotNull(if (t.feesDue > 0) "fees " + money(t.feesDue) else null, if (t.toRecover > 0) "case expenses " + money(t.toRecover) else null)
                val text = "Reminder: " + money(t.totalDue) + " is due on \"" + matter.title + "\"" + (if (parts.isEmpty()) "" else " (" + parts.joinToString(", ") + ")") + ". Kindly arrange the payment. — " + app.store.myName
                val onITeam = matter.subjectID.isNotEmpty() && matter.subjectID != app.store.me
                TextButton({ if (onITeam) asking = true else ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), null)) },
                    enabled = !sent) { Text("🔔 " + tr(if (sent) "Reminder sent" else if (onITeam) "Remind the client" else "Send a reminder to the client")) }
                if (asking) AlertDialog(onDismissRequest = { asking = false }, title = { Text(tr("Send this in your chat?")) }, text = { Text(text) },
                    confirmButton = { TextButton({ asking = false; sent = true; app.bg { app.sync.sendText(app.sync.directID(app.store.me, matter.subjectID), text) } }) { Text(tr("Send reminder")) } },
                    dismissButton = { TextButton({ asking = false }) { Text(tr("Cancel")) } })
            }
        }
    }
}


/** A one-page paper for a fee or a case expense: Bill while it is due, Receipt once paid; on the client's phone the
 *  paid one is a Payment voucher (15 Dec 2026, same as the iPhone). */
object LegalPaper {
    fun paid(c: Rec) = c.status in listOf("Paid", "Recovered")
    fun name(c: Rec, isClient: Boolean) = if (paid(c)) (if (isClient) "Payment voucher" else "Receipt") else "Bill"
    fun lines(app: AppState, matter: Rec, c: Rec, isClient: Boolean): List<String> {
        val me = app.store.me
        val own = LawPro.ownClient(app.store, matter)
        val isClient = isClient && !own
        val advocate = if (own) LawPro.advocateOf(matter) else if (matter.owner == me) app.store.myName else app.store.name(matter.owner)
        val client = if (own) (runCatching { app.sync.crmCompanies() }.getOrDefault(emptyList()).firstOrNull { it.first == matter.extra("company") }?.second ?: app.store.myName)
            else matter.subjectID.let { if (it.isEmpty()) "" else if (it == me) app.store.myName else app.store.name(it) }
        val court = listOf(matter.s("subtitle"), matter.extra("Case number"), matter.extra("CNR")).filter { it.isNotEmpty() }.joinToString(" · ")
        val what = (if (c.kind == "fee") "Professional fee" else "Case expense" + c.s("subtitle").let { if (it.isEmpty()) "" else " — $it" }) + c.title.let { if (it.isEmpty()) "" else ": $it" }
        val whenMs = if (paid(c)) (c.date ?: c.created) else (c.due ?: c.date ?: c.created)
        fun row(k: String, v: String) = if (v.isEmpty()) null else "$k: $v"
        return listOfNotNull(
            "## " + name(c, isClient) + " L-" + c.id.takeLast(6).uppercase(),
            row("Matter", matter.title), row("Court / case no.", court),
            row(if (paid(c)) (if (isClient) "Paid to" else "Received by") else "From", advocate),
            row(if (paid(c)) (if (isClient) "Paid by" else "Received from") else "To", client),
            row("For", what), row("Amount", money(c.amount)), row(if (paid(c)) "Date" else "Due by", dateText(whenMs)),
            row("Status", c.status), row("Note", c.s("notes")), "", (if (own && paid(c)) "Advocate's signature" else "Signature") + ": ______________________", "",
            "Made from the matter's records in iTeam. Not a tax invoice.")
    }
}

/** Fees and case expenses of a matter, each with its Bill / Receipt / Payment voucher as a PDF. */
@Composable
fun LegalPapersCard(app: AppState, matter: Rec, kids: List<Rec>, isClient: Boolean) {
    val items = kids.filter { !it.deleted && it.kind in listOf("fee", "expense") && it.amount > 0 && it.status != "Not recoverable" }.sortedByDescending { it.created }
    if (items.isEmpty()) return
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(tr("Bills, receipts and vouchers"), fontWeight = FontWeight.Bold)
            items.forEach { c ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text((c.title.ifEmpty { if (c.kind == "fee") tr("Fee") else tr("Case expense") }) + " · " + money(c.amount), maxLines = 1)
                        Text(tr(LegalPaper.name(c, isClient)) + " · " + tr(c.status), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    PdfButton("Law", tr(LegalPaper.name(c, isClient)) + " L-" + c.id.takeLast(6).uppercase()) { LegalPaper.lines(app, matter, c, isClient) }
                }
            }
        }
    }
}
