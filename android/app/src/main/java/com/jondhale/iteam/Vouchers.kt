package com.jondhale.iteam

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Receipts (money received) and payment vouchers (money paid), the same as on iPhone: numbered, company logo, amount in
 *  words, signature lines. From any Finance entry or filled in by hand. */
object Vouchers {
    private fun key(receipt: Boolean, book: String) = "voucher.${if (receipt) "receipt" else "payment"}.$book.${Calendar.getInstance().get(Calendar.YEAR)}"
    fun next(store: Store, receipt: Boolean, book: String): String {
        val n = (store.pref(key(receipt, book)).toIntOrNull() ?: 0) + 1
        return "${if (receipt) "R" else "PV"}-${Calendar.getInstance().get(Calendar.YEAR)}-" + n.toString().padStart(4, '0')
    }
    fun use(store: Store, receipt: Boolean, book: String, number: String) {
        val n = number.substringAfterLast('-').toIntOrNull() ?: return
        if (n > (store.pref(key(receipt, book)).toIntOrNull() ?: 0)) store.setPref(key(receipt, book), n.toString())
    }

    private val ones = listOf("", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten", "Eleven", "Twelve",
        "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen")
    private val tens = listOf("", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety")
    private fun two(n: Int) = if (n < 20) ones[n] else tens[n / 10] + if (n % 10 > 0) " " + ones[n % 10] else ""
    private fun three(n: Int) = listOf(if (n / 100 > 0) ones[n / 100] + " Hundred" else "", if (n % 100 > 0) two(n % 100) else "").filter { it.isNotEmpty() }.joinToString(" ")
    /** Indian style: "Rupees One Lakh Twenty Five Thousand and Fifty Paise Only". */
    fun words(v: Double): String {
        if (!v.isFinite() || v < 0 || v >= 1e11) return ""
        var n = v.toLong(); val paise = Math.round((v - n) * 100).toInt()
        val parts = mutableListOf<String>()
        val crore = (n / 10_000_000).toInt(); n %= 10_000_000
        val lakh = (n / 100_000).toInt(); n %= 100_000
        val th = (n / 1000).toInt(); val rest = (n % 1000).toInt()
        if (crore > 0) parts += three(crore) + " Crore"
        if (lakh > 0) parts += two(lakh) + " Lakh"
        if (th > 0) parts += two(th) + " Thousand"
        if (rest > 0) parts += three(rest)
        var s = "Rupees " + (if (parts.isEmpty()) "Zero" else parts.joinToString(" "))
        if (paise > 0) s += " and " + two(paise) + " Paise"
        return "$s Only"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoucherDialog(app: AppState, book: String, from: Rec?, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val d0 = from?.d
    // Issued before: the same number and details, read-only — this makes a duplicate copy (19 Dec 2026).
    val issued = VoucherNo.of(from)
    var receipt by remember { mutableStateOf(if (issued.isNotEmpty()) d0?.optString("voucherKind") != "payment" else from?.let { it.s("direction") == "in" || it.s("direction") == "refundIn" } ?: true) }
    val number = if (issued.isNotEmpty()) issued else app.sync.voucherNext(receipt, book)
    var party by remember { mutableStateOf(d0?.optString("voucherParty")?.ifBlank { null } ?: d0?.optString("party") ?: "") }
    var amount by remember { mutableStateOf(from?.amount?.let { fmtQty(it) } ?: "") }
    var mode by remember { mutableStateOf(d0?.optString("voucherMode")?.ifBlank { null } ?: d0?.optString("mode")?.ifBlank { null } ?: "Cash") }
    var ref by remember { mutableStateOf(d0?.optString("voucherRef")?.ifBlank { null } ?: listOf(d0?.optString("chequeNo") ?: "", d0?.optString("reference") ?: "").filter { it.isNotBlank() }.joinToString(" ")) }
    var purpose by remember { mutableStateOf(d0?.optString("voucherPurpose")?.ifBlank { null } ?: d0?.optString("title")?.ifBlank { null } ?: (from?.s("category") ?: "")) }
    var by by remember { mutableStateOf(d0?.optString("voucherPreparedBy")?.ifBlank { null } ?: app.store.myName) }
    val date = from?.finDate ?: System.currentTimeMillis()
    val company = if (book == "personal") "" else app.sync.attCompany(book)?.optString("name") ?: ""
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr(if (receipt) "Receipt" else "Payment voucher")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (issued.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(receipt, { receipt = true }, { Text(tr("Receipt (money received)")) })
                FilterChip(!receipt, { receipt = false }, { Text(tr("Payment voucher (money paid)")) })
            }
            Text(if (issued.isNotEmpty()) "No. $issued — already issued. Its number and details can't be changed; this makes a duplicate copy."
                else if (!app.sync.canIssueVoucher(book)) "Only the owner (${app.store.name(app.sync.voucherOwner(book))}) can issue the original receipt or voucher. Once issued, you can make a copy."
                else "About no. $number — the final number comes from the iTeam server when you issue it (never repeated in this company), is saved with the Finance entry and can't be changed afterwards.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 6.dp))
            OutlinedTextField(enabled = issued.isEmpty(), value = party, onValueChange = { party = it }, label = { Text(tr(if (receipt) "Received from" else "Paid to")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(enabled = issued.isEmpty(), value = amount, onValueChange = { amount = it }, label = { Text(Currency.label("Amount")) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            if (num(amount) > 0) Text(Vouchers.words(num(amount)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow { Fin.modes.forEach { c -> FilterChip(mode == c, { if (issued.isEmpty()) mode = c }, label = { Text(c) }, modifier = Modifier.padding(end = 4.dp)) } }
            OutlinedTextField(enabled = issued.isEmpty(), value = ref, onValueChange = { ref = it }, label = { Text(tr("Cheque / UPI / transaction no.")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(enabled = issued.isEmpty(), value = purpose, onValueChange = { purpose = it }, label = { Text(tr("Towards (purpose)")) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(enabled = issued.isEmpty(), value = by, onValueChange = { by = it }, label = { Text(tr("Prepared by")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }, confirmButton = {
        TextButton({ if (!busy) { busy = true; scope.launch {
            val a = num(amount)
            // Issue it (saved in Finance, number locked) — or reprint the one already issued. Saved first, on the network thread.
            val res = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.sync.issueVoucher(from, book, receipt, date, party, a, mode, ref, purpose, by) } }
            val (saved, dup) = res.getOrElse { app.toast = it.message ?: "Could not save — check the internet and try again"; busy = false; return@launch }
            val no = VoucherNo.of(saved).ifEmpty { number }
            app.changed()
            val lines = listOf(
                "## " + (if (receipt) "RECEIPT" else "PAYMENT VOUCHER") + (if (dup) "  —  DUPLICATE COPY" else ""),
                (if (company.isNotBlank()) "$company    ·    " else "") + "No. $no    ·    " + tr("Date") + " " + dateText(date), "",
                (if (receipt) "Received with thanks from " else "Paid to ") + party.trim(),
                "the sum of " + Vouchers.words(a),
                "by $mode" + (if (ref.isBlank()) "" else " (ref. ${ref.trim()})") + (if (purpose.isBlank()) "" else "  towards ${purpose.trim()}"), "",
                "## " + money(a), "", "", "",
                "______________________          ______________________",
                (if (receipt) "Payer's signature" else "Receiver's signature") + "                    Authorised signatory" + (if (company.isBlank()) "" else " for $company"),
                if (by.isBlank()) "" else "Prepared by ${by.trim()}")
            // The company this money belongs to gives the logo on the PDF.
            val keep = app.store.pref("activeCompanyID")
            if (book != "personal") app.store.setPref("activeCompanyID", book)
            // QR: the entry it was made from (members of the book only), or that month's receipts / payments of the book.
            val qr = "iteam://item/fin/$book/${saved.id}"
            runCatching { Reports.share(ctx, "Finance", (if (receipt) "Receipt " else "Payment voucher ") + no + (if (dup) " (duplicate)" else ""), lines, qr = qr) }
            app.store.setPref("activeCompanyID", keep)
            busy = false
            onDone()
        } }         }, enabled = num(amount) > 0 && party.isNotBlank() && !busy && (issued.isNotEmpty() || app.sync.canIssueVoucher(book))) { Text(tr(if (issued.isNotEmpty()) "Make duplicate copy" else "Issue and share PDF")) }
    }, dismissButton = { TextButton(onDone) { Text(tr("Close")) } })
}
