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
import kotlinx.coroutines.launch

/** Shop & Khata → counter sale (POS), same rules as iPhone: item lines, discount, tax, payment mode.
 *  Saves the sale in Finance; with a customer picked it also goes into their khata.
 *  With a store picked, items come from its stock (scan or pick), a sale takes them out and a return puts them back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickBillScreen(app: AppState, customers: List<Rec>, onDone: () -> Unit) {
    val names = remember { mutableStateListOf("") }
    val qtys = remember { mutableStateListOf("1") }
    val rates = remember { mutableStateListOf("") }
    val itemIDs = remember { mutableStateListOf("") }
    var discountText by remember { mutableStateOf("") }
    var taxText by remember { mutableStateOf(app.store.pref("pos.tax", "0")) }
    var mode by remember { mutableStateOf("Cash") }
    var customer by remember { mutableStateOf<Rec?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    var isReturn by remember { mutableStateOf(false) }
    var againstBill by remember { mutableStateOf("") }
    var dayEnd by remember { mutableStateOf(false) }
    var pickItem by remember { mutableStateOf(false) }
    var scanNote by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val me = app.store.me
    // Whose money: "" = Personal, or a company. Asked here instead of taking the company that happens to be open.
    val companies = remember(app.tick) { app.sync.crmCompanies() }
    var book by remember { mutableStateOf(app.store.pref("activeCompanyID", "").let { id -> if (companies.any { it.first == id }) id else "" }) }
    // The store (or site) whose stock is sold at this counter. Empty: the bill is typed, stock is not touched.
    var storeID by remember { mutableStateOf(app.store.pref("pos.store", "")) }
    val build = remember(app.tick) { app.store.buildList().filter { !it.deleted } }
    val places = build.filter { (it.bkind == "store" || it.bkind == "project") && (it.ownerID == me || me in it.team || me in it.admins) }.sortedBy { it.btitle }
    val stockItems = if (storeID.isEmpty()) emptyList() else build.filter { it.bkind == "material" && it.projectID == storeID && it.f("dead").isEmpty() }.sortedBy { it.btitle.lowercase() }
    fun n(s: String) = s.replace(",", "").trim().toDoubleOrNull() ?: 0.0
    fun whole(v: Double) = if (v == Math.rint(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v)
    val good = names.indices.filter { names[it].isNotBlank() && n(rates[it]) > 0 && n(qtys[it]) > 0 }
    val subtotal = good.sumOf { n(qtys[it]) * n(rates[it]) }
    val discount = minOf(n(discountText), subtotal)
    val tax = Math.round((subtotal - discount) * n(taxText) / 100).toDouble()
    val total = subtotal - discount + tax
    val credit = mode.startsWith("Credit")
    // A sale line that asks for more than the store holds: the bill cannot be saved (stock would go below zero).
    val shortStock = !isReturn && good.any { i -> stockItems.firstOrNull { it.id == itemIDs.getOrNull(i) }?.let { n(qtys[i]) > app.sync.bStock(it) + 0.0001 } ?: false }
    val num = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val comp = app.store.attList().firstOrNull { it.id == book && it.ak == "company" && !it.deleted }
    val shop = comp?.d?.optString("name")?.takeIf { it.isNotEmpty() } ?: app.store.myName

    /** Adds a stock item to the bill; the same item again adds one more. */
    fun add(m: Rec) {
        val i = itemIDs.indexOf(m.id)
        if (i >= 0) qtys[i] = whole(n(qtys[i]) + 1)
        else {
            val price = m.f("sell").ifEmpty { m.f("rate") }
            val blank = names.indices.firstOrNull { names[it].isBlank() && rates[it].isBlank() }
            if (blank != null) { names[blank] = m.btitle; qtys[blank] = "1"; rates[blank] = price; itemIDs[blank] = m.id }
            else { names.add(m.btitle); qtys.add("1"); rates.add(price); itemIDs.add(m.id) }
        }
    }
    val scan = androidx.activity.compose.rememberLauncherForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
        val text = r.contents?.trim() ?: return@rememberLauncherForActivityResult
        scanNote = ""
        val id = when { text.startsWith("iteam-build:") -> text.removePrefix("iteam-build:"); else -> "" }
        val found = stockItems.firstOrNull { it.id == id } ?: stockItems.firstOrNull { it.f("barcode").isNotEmpty() && it.f("barcode") == text }
        if (found != null) add(found) else scanNote = tr("No item with this code in the chosen store. Open the item in Stock and fill in its barcode, or print its QR sticker.")
    }

    // Bill numbers (19 Dec 2026) come from the iTeam server, one counter per company shared by everyone billing in it,
    // so two bills of a shop never carry the same number — even from two counters at once.
    var numbering by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun finish(billNo: Long) {
        app.store.setPref("pos.billNo", billNo.toString()); app.store.setPref("pos.tax", taxText)
        val items = good.map { "${names[it].trim()} — ${qtys[it]} × ${money(n(rates[it]))} = ${money(n(qtys[it]) * n(rates[it]))}" }
        val against = againstBill.trim(); val ret = isReturn
        val sb = StringBuilder("$shop\n${if (ret) "RETURN no." else "Bill no."} $billNo · ${dateText(System.currentTimeMillis())}\n")
        if (ret && against.isNotEmpty()) sb.append("Against bill no. $against\n")
        customer?.let { sb.append("Customer: ${it.title}\n") }
        sb.append("\n" + items.joinToString("\n") + "\n\nSubtotal: ${money(subtotal)}")
        if (discount > 0) sb.append("\nDiscount: −${money(discount)}")
        if (tax > 0) sb.append("\nTax ($taxText%): ${money(tax)}")
        if (ret) sb.append("\nREFUND: ${money(total)}\nRefund by: ${if (credit) "Credit note" else mode}")
        else sb.append("\nTOTAL: ${money(total)}\nPayment: ${if (credit) "Credit (to pay later)" else mode}\n\nThank you!")
        val text = sb.toString(); val c = customer; val m = mode; val t = total; val cr = credit
        val bookID = if (comp != null) book else "personal"
        // Stock lines, read now: the lists are cleared for the next bill.
        val moves = good.mapNotNull { i -> stockItems.firstOrNull { it.id == itemIDs[i] }?.let { Triple(it, qtys[i], rates[i]) } }
        app.bg {
            // Finance: a sale is income (due when sold on credit); a return is a refund paid.
            if (ret) app.sync.finSave(null, bookID, System.currentTimeMillis(), t, "refundOut", "paid", "Sales return",
                Fin.data(title = "Sales return · no. $billNo" + (if (against.isEmpty()) "" else " (bill $against)"), party = c?.title ?: "Walk-in", note = items.joinToString("; "), mode = if (cr) "Credit note" else m))
            else app.sync.finSave(null, bookID, System.currentTimeMillis(), t, "in", if (cr) "due" else "paid", "Sales",
                Fin.data(title = "Sale · bill $billNo", party = c?.title ?: "Walk-in", note = items.joinToString("; "), mode = if (cr) "Cash" else m))
            // Khata. Sale: what they took, and the payment when paid now. Return on a credit note: they owe that much less.
            if (c != null) {
                if (ret) { if (cr) app.sync.saveBiz(Biz.new("khata", "got", c.id).put("subjectID", c.subjectID).put("amount", t).put("date", SwiftDate.now()).put("subtitle", "Credit note").put("notes", "Return no. $billNo: " + items.joinToString("; ")), c.conv) }
                else {
                    app.sync.saveBiz(Biz.new("khata", "gave", c.id).put("subjectID", c.subjectID).put("amount", t).put("date", SwiftDate.now()).put("notes", "Bill $billNo: " + items.joinToString("; ")), c.conv)
                    if (!cr) app.sync.saveBiz(Biz.new("khata", "got", c.id).put("subjectID", c.subjectID).put("amount", t).put("date", SwiftDate.now()).put("subtitle", m).put("notes", "Bill $billNo"), c.conv)
                }
            }
            // Stock: sold items leave the store, returned items come back.
            moves.forEach { (item, q, rate) ->
                app.sync.bSave("move", null, item.companyID, item.projectID, item.id, "", BuildData.new(mapOf("type" to (if (ret) "Returned" else "Issued"), "qty" to q, "rate" to rate,
                    "date" to BuildData.dateString(System.currentTimeMillis()), "party" to (c?.title ?: "Counter sale"), "challan" to (if (ret) "Return " else "Bill ") + billNo)))
            }
        }
        saved = text
    }
    fun save() {
        if (numbering) return
        numbering = true
        val bookID = if (comp != null) book else "personal"
        val floor = app.store.pref("pos.billNo", "0").toLongOrNull() ?: 0L
        scope.launch {
            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { app.sync.docNumber(bookID, "BILL", floor) } }
            numbering = false
            r.onSuccess { finish(it) }.onFailure { app.toast = it.message ?: "Couldn't get a bill number — check the internet and try again" }
        }
    }

    FullPage(onDone) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(topBar = { TopAppBar(title = { Text(tr("Counter sale")) }, navigationIcon = { IconButton(onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) }) { pad ->
                Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val done = saved
                    if (done != null) {
                        Card(shape = RoundedCornerShape(20.dp)) { Text(done, Modifier.padding(14.dp), fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
                        Button({ ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, done), null)) },
                            Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) { Text(tr("Share receipt")) }
                        OutlinedButton({ names.clear(); qtys.clear(); rates.clear(); itemIDs.clear(); names.add(""); qtys.add("1"); rates.add(""); itemIDs.add(""); discountText = ""; againstBill = ""; saved = null }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) { Text(tr("New bill")) }
                    } else {
                        Row {
                            FilterChip(!isReturn, { isReturn = false; mode = "Cash" }, { Text(tr("Sale")) }, Modifier.padding(end = 6.dp))
                            FilterChip(isReturn, { isReturn = true; mode = "Cash" }, { Text(tr("Return")) })
                        }
                        if (isReturn) OutlinedTextField(againstBill, { againstBill = it }, label = { Text(tr("Against bill no. (if known)")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                        Text(tr("Whose money"), fontWeight = FontWeight.Bold)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            (listOf("" to tr("Personal")) + companies).forEach { (id, name) -> FilterChip(book == id, { book = id }, { Text(name) }, Modifier.padding(end = 6.dp)) }
                        }
                        Text(tr("Stock from"), fontWeight = FontWeight.Bold)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(storeID.isEmpty(), { storeID = ""; app.store.setPref("pos.store", "") }, { Text(tr("No stock (type the items)")) }, Modifier.padding(end = 6.dp))
                            places.forEach { p -> FilterChip(storeID == p.id, { storeID = p.id; app.store.setPref("pos.store", p.id) }, { Text(p.btitle) }, Modifier.padding(end = 6.dp)) }
                        }
                        Text(tr(if (storeID.isEmpty()) "Pick a store from Stock & Inventory and each sale takes its items out of that store's stock; a return puts them back."
                                else if (isReturn) "Returned items go back into this store's stock." else "Sold items are taken out of this store's stock (an Issued entry with the bill number)."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(tr("Items"), fontWeight = FontWeight.Bold)
                        if (storeID.isNotEmpty()) {
                            Row {
                                FilledTonalButton({ scan.launch(codeScan("The barcode printed on the pack, or the item's iTeam QR sticker")) }, shape = RoundedCornerShape(50)) { Text("📷 " + tr("Scan an item")) }
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton({ pickItem = true }, shape = RoundedCornerShape(50)) { Text(tr("Pick from stock")) }
                            }
                            if (scanNote.isNotEmpty()) Text(scanNote, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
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
                                    stockItems.firstOrNull { it.id == itemIDs.getOrNull(i) }?.let { m ->
                                        val have = app.sync.bStock(m)
                                        Text(tr("In stock") + ": " + whole(have) + " " + m.f("unit"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (!isReturn && n(qtys[i]) > have) Text(tr("More than the stock holds. Receive the stock first, or lower the quantity."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                        TextButton({ names.add(""); qtys.add("1"); rates.add(""); itemIDs.add("") }) { Text("+ " + tr("Add item")) }
                        Row {
                            OutlinedTextField(discountText, { discountText = it }, label = { Text(tr("Discount")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            OutlinedTextField(taxText, { taxText = it }, label = { Text(tr("Tax %")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                        }
                        Text(tr("Subtotal") + ": " + money(subtotal) + (if (tax > 0) "  ·  " + tr("Tax") + ": " + money(tax) else ""))
                        Text(tr(if (isReturn) "Refund" else "Total") + ": " + money(total), fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        Text(tr(if (isReturn) "Refund by" else "Payment"), fontWeight = FontWeight.Bold)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            (listOf("Cash", "UPI", "Card", "Bank") + (if (isReturn) "Credit note (reduce what they owe)" else "Credit (pay later)")).forEach { k -> FilterChip(mode == k, { mode = k }, { Text(tr(k)) }, Modifier.padding(end = 6.dp)) }
                        }
                        Text(tr("Customer"), fontWeight = FontWeight.Bold)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            FilterChip(customer == null, { customer = null }, { Text(tr("Walk-in")) }, Modifier.padding(end = 6.dp))
                            customers.forEach { c -> FilterChip(customer?.id == c.id, { customer = c }, { Text(c.title) }, Modifier.padding(end = 6.dp)) }
                        }
                        Text(tr(if (isReturn) (if (credit) "A credit note needs a customer: it reduces what they owe you." else "The refund is written in Finance as a refund paid.")
                                else if (credit) "A credit sale needs a customer: it is added to what they owe you." else "With a customer picked, the sale and the payment both go into their khata."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button({ save() }, Modifier.fillMaxWidth(), enabled = good.isNotEmpty() && !(credit && customer == null) && !shortStock && !numbering, shape = RoundedCornerShape(50)) { Text(tr(if (isReturn) "Save return" else "Save bill")) }
                    }
                    OutlinedButton({ dayEnd = true }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) { Text("🌙 " + tr("Day-end report")) }
                    Text(tr("Today's bills, money by payment mode, returns and the cash that should be in the drawer."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (pickItem) AlertDialog(onDismissRequest = { pickItem = false }, title = { Text(tr("Pick from stock")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (stockItems.isEmpty()) Text(tr("This store has no items yet. Add them in Stock & Inventory."))
                stockItems.take(150).forEach { m -> TextButton({ add(m); pickItem = false }) { Text(m.btitle + " · " + whole(app.sync.bStock(m)) + " " + m.f("unit")) } }
            }
        }, confirmButton = { TextButton({ pickItem = false }) { Text(tr("Close")) } })
    if (dayEnd) DayEndDialog(app, if (comp != null) book else "personal", shop) { dayEnd = false }
}

/** Shop & Khata → day-end report: today's counter bills from Finance (same sums as the iPhone). */
@Composable
fun DayEndDialog(app: AppState, book: String, shop: String, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var back by remember { mutableIntStateOf(0) }      // 0 = today, 1 = yesterday …
    val start = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0); add(java.util.Calendar.DAY_OF_MONTH, -back) }.timeInMillis
    val today = remember(app.tick, back, book) {
        app.store.finList().filter { !it.deleted && it.s("kind") != "goal" && it.s("book") == book && it.s("category") in listOf("Sales", "Sales return") && it.finDate >= start && it.finDate < start + 86_400_000L }
    }
    fun mode(r: Rec) = r.d.optString("mode").ifEmpty { "Cash" }
    val sales = today.filter { it.s("category") == "Sales" && it.s("direction") == "in" }
    val returns = today.filter { it.s("category") == "Sales return" }
    fun byMode(list: List<Rec>, sale: Boolean) = list.groupBy { if (sale && it.s("status") == "due") "Credit (to pay later)" else mode(it) }.map { it.key to it.value.sumOf { r -> r.amount } }.sortedBy { it.first }
    val cash = sales.filter { it.s("status") != "due" && mode(it) == "Cash" }.sumOf { it.amount } - returns.filter { mode(it) == "Cash" }.sumOf { it.amount }
    val lines = buildList {
        add(shop); add(tr("Day-end report") + " · " + dateText(start)); add("")
        add("## " + tr("Sales")); add(tr("Bills") + ": ${sales.size}"); add(tr("Sales") + ": " + money(sales.sumOf { it.amount }))
        byMode(sales, true).forEach { (m, a) -> add("• " + tr(m) + ": " + money(a)) }
        add("## " + tr("Returns")); add(tr("Returns") + ": ${returns.size}"); add(tr("Refunds") + ": " + money(returns.sumOf { it.amount }))
        byMode(returns, false).forEach { (m, a) -> add("• " + tr(m) + ": " + money(a)) }
        add("## " + tr("Net sales") + ": " + money(sales.sumOf { it.amount } - returns.sumOf { it.amount }))
        add("## " + tr("Cash that should be in the drawer") + ": " + money(cash))
    }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Day-end report")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    listOf(0 to "Today", 1 to "Yesterday", 2 to "2 days ago").forEach { (d, l) -> FilterChip(back == d, { back = d }, { Text(tr(l)) }, Modifier.padding(end = 6.dp)) }
                }
                lines.drop(1).forEach { l -> if (l.isEmpty()) Spacer(Modifier.height(6.dp)) else Text(l.removePrefix("## "), fontWeight = if (l.startsWith("## ")) FontWeight.Bold else FontWeight.Normal) }
                Text(tr("Counts the counter bills and returns saved on this day in this book. Cash in the drawer = cash sales minus cash refunds; money you put in or took out of the drawer is not counted."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton({
                val bills = listOf("", "## " + tr("Bills")) + today.sortedBy { it.finDate }.map { r ->
                    "• " + time(r.finDate) + " · " + r.d.optString("title") + " · " + r.d.optString("party") + " · " + (if (r.s("status") == "due") "Credit" else mode(r)) + " · " + (if (r.s("category") == "Sales return") "−" else "") + money(r.amount) }
                runCatching { Reports.share(ctx, tr("Shop & Khata"), tr("Day-end report") + " " + dateText(start), lines.drop(2) + bills, colors = listOf(0xFFF7971E, 0xFFFFD200)) }
            }) { Text(tr("Share report (PDF)")) }
        },
        dismissButton = { TextButton(onDone) { Text(tr("Close")) } })
}
