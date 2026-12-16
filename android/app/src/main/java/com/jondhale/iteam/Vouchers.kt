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
    var receipt by remember { mutableStateOf(from?.let { it.s("direction") == "in" || it.s("direction") == "refundIn" } ?: true) }
    var number by remember { mutableStateOf(Vouchers.next(app.store, receipt, book)) }
    var party by remember { mutableStateOf(d0?.optString("party") ?: "") }
    var amount by remember { mutableStateOf(from?.amount?.let { fmtQty(it) } ?: "") }
    var mode by remember { mutableStateOf(d0?.optString("mode")?.ifBlank { null } ?: "Cash") }
    var ref by remember { mutableStateOf(listOf(d0?.optString("chequeNo") ?: "", d0?.optString("reference") ?: "").filter { it.isNotBlank() }.joinToString(" ")) }
    var purpose by remember { mutableStateOf(d0?.optString("title")?.ifBlank { null } ?: (from?.s("category") ?: "")) }
    var by by remember { mutableStateOf(app.store.myName) }
    val date = from?.finDate ?: System.currentTimeMillis()
    val company = if (book == "personal") "" else app.sync.attCompany(book)?.optString("name") ?: ""
    AlertDialog(onDismissRequest = onDone, title = { Text(tr(if (receipt) "Receipt" else "Payment voucher")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(receipt, { receipt = true; number = Vouchers.next(app.store, true, book) }, { Text(tr("Receipt (money received)")) })
                FilterChip(!receipt, { receipt = false; number = Vouchers.next(app.store, false, book) }, { Text(tr("Payment voucher (money paid)")) })
            }
            OutlinedTextField(number, { number = it }, label = { Text(tr("Number")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(party, { party = it }, label = { Text(tr(if (receipt) "Received from" else "Paid to")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(amount, { amount = it }, label = { Text(Currency.label("Amount")) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            if (num(amount) > 0) Text(Vouchers.words(num(amount)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow { Fin.modes.forEach { c -> FilterChip(mode == c, { mode = c }, label = { Text(c) }, modifier = Modifier.padding(end = 4.dp)) } }
            OutlinedTextField(ref, { ref = it }, label = { Text(tr("Cheque / UPI / transaction no.")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(purpose, { purpose = it }, label = { Text(tr("Towards (purpose)")) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(by, { by = it }, label = { Text(tr("Prepared by")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }, confirmButton = {
        TextButton({
            Vouchers.use(app.store, receipt, book, number)
            val a = num(amount)
            val lines = listOf(
                "## " + (if (receipt) "RECEIPT" else "PAYMENT VOUCHER"),
                (if (company.isNotBlank()) "$company    ·    " else "") + "No. $number    ·    " + tr("Date") + " " + dateText(date), "",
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
            val qr = from?.let { "iteam://item/fin/$book/${it.id}" }
                ?: FinLink(book, app.store.me, FinPeriod(System.currentTimeMillis(), System.currentTimeMillis()), if (receipt) "income" else "expenses").url
            runCatching { Reports.share(ctx, "Finance", (if (receipt) "Receipt " else "Payment voucher ") + number, lines, qr = qr) }
            app.store.setPref("activeCompanyID", keep)
            onDone()
        }, enabled = num(amount) > 0 && party.isNotBlank()) { Text(tr("Make PDF and share")) }
    }, dismissButton = { TextButton(onDone) { Text(tr("Close")) } })
}
