package com.jondhale.iteam

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shop & Khata → counter sale (POS), same rules as iPhone: item lines, discount, tax, payment mode.
 *  Saves the sale in Finance; with a customer picked it also goes into their khata. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickBillScreen(app: AppState, customers: List<Rec>, onDone: () -> Unit) {
    val names = remember { mutableStateListOf("") }
    val qtys = remember { mutableStateListOf("1") }
    val rates = remember { mutableStateListOf("") }
    var discountText by remember { mutableStateOf("") }
    var taxText by remember { mutableStateOf(app.store.pref("pos.tax", "0")) }
    var mode by remember { mutableStateOf("Cash") }
    var customer by remember { mutableStateOf<Rec?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    fun n(s: String) = s.replace(",", "").trim().toDoubleOrNull() ?: 0.0
    val good = names.indices.filter { names[it].isNotBlank() && n(rates[it]) > 0 && n(qtys[it]) > 0 }
    val subtotal = good.sumOf { n(qtys[it]) * n(rates[it]) }
    val discount = minOf(n(discountText), subtotal)
    val tax = Math.round((subtotal - discount) * n(taxText) / 100).toDouble()
    val total = subtotal - discount + tax
    val credit = mode.startsWith("Credit")
    val num = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    fun save() {
        val billNo = (app.store.pref("pos.billNo", "0").toIntOrNull() ?: 0) + 1
        app.store.setPref("pos.billNo", billNo.toString()); app.store.setPref("pos.tax", taxText)
        val companyID = app.store.pref("activeCompanyID", "")
        val comp = app.store.attList().firstOrNull { it.id == companyID && it.ak == "company" && !it.deleted }
        val shop = comp?.d?.optString("name")?.takeIf { it.isNotEmpty() } ?: app.store.myName
        val items = good.map { "${names[it].trim()} — ${qtys[it]} × ${money(n(rates[it]))} = ${money(n(qtys[it]) * n(rates[it]))}" }
        val sb = StringBuilder("$shop\nBill no. $billNo · ${dateText(System.currentTimeMillis())}\n")
        customer?.let { sb.append("Customer: ${it.title}\n") }
        sb.append("\n" + items.joinToString("\n") + "\n\nSubtotal: ${money(subtotal)}")
        if (discount > 0) sb.append("\nDiscount: −${money(discount)}")
        if (tax > 0) sb.append("\nTax ($taxText%): ${money(tax)}")
        sb.append("\nTOTAL: ${money(total)}\nPayment: ${if (credit) "Credit (to pay later)" else mode}\n\nThank you!")
        val text = sb.toString(); val c = customer; val m = mode; val t = total
        app.bg {
            app.sync.finSave(null, if (comp != null) companyID else "personal", System.currentTimeMillis(), t, "in", if (credit) "due" else "paid", "Sales",
                Fin.data(title = "Sale · bill $billNo", party = c?.title ?: "Walk-in", note = items.joinToString("; "), mode = if (credit) "Cash" else m))
            if (c != null) {
                app.sync.saveBiz(Biz.new("khata", "gave", c.id).put("subjectID", c.subjectID).put("amount", t).put("date", SwiftDate.now()).put("notes", "Bill $billNo: " + items.joinToString("; ")), c.conv)
                if (!credit) app.sync.saveBiz(Biz.new("khata", "got", c.id).put("subjectID", c.subjectID).put("amount", t).put("date", SwiftDate.now()).put("subtitle", m).put("notes", "Bill $billNo"), c.conv)
            }
        }
        saved = text
    }

    androidx.compose.ui.window.Dialog(onDone, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(topBar = { TopAppBar(title = { Text(tr("Counter sale")) }, navigationIcon = { IconButton(onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) }) { pad ->
                Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val done = saved
                    if (done != null) {
                        Card(shape = RoundedCornerShape(20.dp)) { Text(done, Modifier.padding(14.dp), fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
                        Button({ ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, done), null)) },
                            Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) { Text(tr("Share receipt")) }
                        OutlinedButton({ names.clear(); qtys.clear(); rates.clear(); names.add(""); qtys.add("1"); rates.add(""); discountText = ""; saved = null }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) { Text(tr("New bill")) }
                    } else {
                        Text(tr("Items"), fontWeight = FontWeight.Bold)
                        names.indices.forEach { i ->
                            Card(shape = RoundedCornerShape(20.dp)) {
                                Column(Modifier.padding(10.dp)) {
                                    OutlinedTextField(names[i], { names[i] = it }, label = { Text(tr("Item")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                    Row {
                                        OutlinedTextField(qtys[i], { qtys[i] = it }, label = { Text(tr("Qty")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                                        Spacer(Modifier.width(8.dp))
                                        OutlinedTextField(rates[i], { rates[i] = it }, label = { Text(tr("Rate")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1.4f))
                                    }
                                    Text(money(n(qtys[i]) * n(rates[i])), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        TextButton({ names.add(""); qtys.add("1"); rates.add("") }) { Text("+ " + tr("Add item")) }
                        Row {
                            OutlinedTextField(discountText, { discountText = it }, label = { Text(tr("Discount")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            OutlinedTextField(taxText, { taxText = it }, label = { Text(tr("Tax %")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                        }
                        Text(tr("Subtotal") + ": " + money(subtotal) + (if (tax > 0) "  ·  " + tr("Tax") + ": " + money(tax) else ""))
                        Text(tr("Total") + ": " + money(total), fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        Text(tr("Payment"), fontWeight = FontWeight.Bold)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("Cash", "UPI", "Card", "Bank", "Credit (pay later)").forEach { k -> FilterChip(mode == k, { mode = k }, { Text(tr(k)) }, Modifier.padding(end = 6.dp)) }
                        }
                        Text(tr("Customer"), fontWeight = FontWeight.Bold)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(customer == null, { customer = null }, { Text(tr("Walk-in")) }, Modifier.padding(end = 6.dp))
                            customers.forEach { c -> FilterChip(customer?.id == c.id, { customer = c }, { Text(c.title) }, Modifier.padding(end = 6.dp)) }
                        }
                        Text(tr(if (credit) "A credit sale needs a customer: it is added to what they owe you." else "With a customer picked, the sale and the payment both go into their khata."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button({ save() }, Modifier.fillMaxWidth(), enabled = good.isNotEmpty() && !(credit && customer == null), shape = RoundedCornerShape(50)) { Text(tr("Save bill")) }
                    }
                }
            }
        }
    }
}
