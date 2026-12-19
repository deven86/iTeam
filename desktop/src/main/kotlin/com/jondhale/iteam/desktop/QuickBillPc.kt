package com.jondhale.iteam.desktop

// 19 Dec 2026: Quick Bill on the PC (a shop counter is usually a computer) — same rules as the phones: item lines,
// discount, tax, payment mode, bill numbers from the iTeam server (never repeated in a company), the sale into
// Finance, the customer's khata, and stock out of the chosen store. A USB barcode scanner types into the code box.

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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key

@Composable
fun QuickBillSheet(customers: List<Rec>, onClose: () -> Unit) {
    val me = Engine.store.me
    val names = remember { mutableStateListOf("") }; val qtys = remember { mutableStateListOf("1") }
    val rates = remember { mutableStateListOf("") }; val itemIDs = remember { mutableStateListOf("") }
    var discountText by remember { mutableStateOf("") }
    var taxText by remember { mutableStateOf(Engine.store.pref("pos.tax", "0")) }
    var mode by remember { mutableStateOf("Cash") }
    var customer by remember { mutableStateOf<Rec?>(null) }
    var isReturn by remember { mutableStateOf(false) }
    var againstBill by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }; var codeNote by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf<String?>(null) }
    var numbering by remember { mutableStateOf(false) }
    val companies = remember { Engine.sync.crmCompanies() }
    var book by remember { mutableStateOf(Engine.store.pref("activeCompanyID", "").let { id -> if (companies.any { it.first == id }) id else "" }) }
    var storeID by remember { mutableStateOf(Engine.store.pref("pos.store", "")) }
    val build = remember { Engine.store.buildList().filter { !it.deleted } }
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
    val shortStock = !isReturn && good.any { i -> stockItems.firstOrNull { it.id == itemIDs.getOrNull(i) }?.let { n(qtys[i]) > Engine.sync.bStock(it) + 0.0001 } ?: false }
    val comp = Engine.store.attList().firstOrNull { it.id == book && it.ak == "company" && !it.deleted }
    val shop = comp?.d?.optString("name")?.takeIf { it.isNotEmpty() } ?: Engine.store.myName

    fun add(m: Rec) {
        val i = itemIDs.indexOf(m.id)
        if (i >= 0) qtys[i] = whole(n(qtys[i]) + 1)
        else { val price = m.f("sell").ifEmpty { m.f("rate") }
            val blank = names.indices.firstOrNull { names[it].isBlank() && rates[it].isBlank() }
            if (blank != null) { names[blank] = m.btitle; qtys[blank] = "1"; rates[blank] = price; itemIDs[blank] = m.id }
            else { names.add(m.btitle); qtys.add("1"); rates.add(price); itemIDs.add(m.id) } }
    }
    fun scan() {
        val t = code.trim(); if (t.isEmpty()) return
        val id = if (t.startsWith("iteam-build:")) t.removePrefix("iteam-build:") else ""
        val found = stockItems.firstOrNull { it.id == id } ?: stockItems.firstOrNull { it.f("barcode").isNotEmpty() && it.f("barcode") == t }
            ?: stockItems.firstOrNull { it.btitle.equals(t, true) }
        if (found != null) { add(found); codeNote = "" } else codeNote = if (storeID.isEmpty()) "Choose the store first." else "No item with this code in the chosen store."
        code = ""
    }
    fun finish(billNo: Long) {
        Engine.store.setPref("pos.billNo", billNo.toString()); Engine.store.setPref("pos.tax", taxText); Engine.store.setPref("pos.store", storeID)
        val items = good.map { "${names[it].trim()} — ${qtys[it]} × ${inr(n(rates[it]))} = ${inr(n(qtys[it]) * n(rates[it]))}" }
        val against = againstBill.trim(); val ret = isReturn
        val sb = StringBuilder("$shop\n${if (ret) "RETURN no." else "Bill no."} $billNo · ${day(System.currentTimeMillis())}\n")
        if (ret && against.isNotEmpty()) sb.append("Against bill no. $against\n")
        customer?.let { sb.append("Customer: ${it.title}\n") }
        sb.append("\n" + items.joinToString("\n") + "\n\nSubtotal: ${inr(subtotal)}")
        if (discount > 0) sb.append("\nDiscount: −${inr(discount)}")
        if (tax > 0) sb.append("\nTax ($taxText%): ${inr(tax)}")
        if (ret) sb.append("\nREFUND: ${inr(total)}\nRefund by: ${if (credit) "Credit note" else mode}")
        else sb.append("\nTOTAL: ${inr(total)}\nPayment: ${if (credit) "Credit (to pay later)" else mode}\n\nThank you!")
        val text = sb.toString(); val c = customer; val m = mode; val t = total; val cr = credit
        val bookID = if (comp != null) book else "personal"
        val moves = good.mapNotNull { i -> stockItems.firstOrNull { it.id == itemIDs[i] }?.let { Triple(it, qtys[i], rates[i]) } }
        bg {
            if (ret) Engine.sync.finSave(null, bookID, System.currentTimeMillis(), t, "refundOut", "paid", "Sales return",
                Fin.data(title = "Sales return · no. $billNo" + (if (against.isEmpty()) "" else " (bill $against)"), party = c?.title ?: "Walk-in", note = items.joinToString("; "), mode = if (cr) "Credit note" else m))
            else Engine.sync.finSave(null, bookID, System.currentTimeMillis(), t, "in", if (cr) "due" else "paid", "Sales",
                Fin.data(title = "Sale · bill $billNo", party = c?.title ?: "Walk-in", note = items.joinToString("; "), mode = if (cr) "Cash" else m))
            if (c != null) {
                if (ret) { if (cr) Engine.sync.saveBiz(Biz.new("khata", "got", c.id).put("subjectID", c.subjectID).put("amount", t).put("date", SwiftDate.now()).put("subtitle", "Credit note").put("notes", "Return no. $billNo: " + items.joinToString("; ")), c.conv) }
                else {
                    Engine.sync.saveBiz(Biz.new("khata", "gave", c.id).put("subjectID", c.subjectID).put("amount", t).put("date", SwiftDate.now()).put("notes", "Bill $billNo: " + items.joinToString("; ")), c.conv)
                    if (!cr) Engine.sync.saveBiz(Biz.new("khata", "got", c.id).put("subjectID", c.subjectID).put("amount", t).put("date", SwiftDate.now()).put("subtitle", m).put("notes", "Bill $billNo"), c.conv)
                }
            }
            moves.forEach { (item, q, rate) ->
                Engine.sync.bSave("move", null, item.companyID, item.projectID, item.id, "", BuildData.new(mapOf("type" to (if (ret) "Returned" else "Issued"), "qty" to q, "rate" to rate,
                    "date" to BuildData.dateString(System.currentTimeMillis()), "party" to (c?.title ?: "Counter sale"), "challan" to (if (ret) "Return " else "Bill ") + billNo)))
            }
            Engine.tick.intValue++
        }
        saved = text
    }
    fun save() {
        if (numbering) return
        numbering = true
        val bookID = if (comp != null) book else "personal"
        val floor = Engine.store.pref("pos.billNo", "0").toLongOrNull() ?: 0L
        bg {
            val r = runCatching { Engine.sync.docNumber(bookID, "BILL", floor) }
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                numbering = false
                r.onSuccess { finish(it) }.onFailure { Toast.show(it.message ?: "Couldn't get a bill number — check the internet and try again", ok = false) }
            }
        }
    }

    Sheet(if (isReturn) "Sales return" else "Quick Bill", onClose, 980) {
        saved?.let { text ->
            FormSection("Saved") {
                Text(text, color = Look.ink, fontSize = 14.sp, lineHeight = 21.sp)
                ButtonBar {
                    SoftBtn("Copy") { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null); Toast.show("Copied") }
                    SoftBtn("PDF") { bg { val f = PdfMaker.make("Shop & Khata", text.lines().getOrNull(1) ?: "Bill", text.lines()); Toast.show("PDF saved: ${f.name}") } }
                    Btn("Next bill") { names.clear(); names.add(""); qtys.clear(); qtys.add("1"); rates.clear(); rates.add(""); itemIDs.clear(); itemIDs.add("")
                        discountText = ""; customer = null; againstBill = ""; isReturn = false; saved = null }
                }
            }
            return@Sheet
        }
        FormSection("1  Shop and store") {
            Row {
                Pick("Whose money", listOf("" to "Personal") + companies, book, Modifier.weight(1f)) { book = it }
                Spacer(Modifier.width(16.dp))
                Pick("Store (stock to sell from)", listOf("" to "None — type the items") + places.map { it.id to it.btitle }, storeID, Modifier.weight(1f)) { storeID = it }
            }
            Spacer(Modifier.height(12.dp))
            Choice(listOf(false to "Sale", true to "Return"), isReturn) { isReturn = it }
            if (isReturn) Field(againstBill, { againstBill = it }, "", Modifier.fillMaxWidth().padding(top = 12.dp), label = "Against bill no. (optional)")
        }
        FormSection("2  Items", if (storeID.isEmpty()) "Type each item, or choose a store above to pick or scan from its stock." else "Scan a barcode (the scanner types into the code box) or type the item name and press Enter.") {
            if (storeID.isNotEmpty()) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.weight(1f).onEnter { scan() }) { Field(code, { code = it }, "", Modifier.fillMaxWidth(), label = "Barcode / item code") }
                    Spacer(Modifier.width(10.dp)); Btn("Add") { scan() }
                    Spacer(Modifier.width(10.dp))
                    Pick("Pick an item", listOf("" to "Choose…") + stockItems.map { it.id to "${it.btitle} · ${whole(Engine.sync.bStock(it))} in stock" }, "", Modifier.weight(1f)) { id ->
                        stockItems.firstOrNull { it.id == id }?.let { add(it) } }
                }
                if (codeNote.isNotEmpty()) Text(codeNote, color = Look.redText, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
            }
            names.indices.forEach { i ->
                val stock = stockItems.firstOrNull { it.id == itemIDs.getOrNull(i) }
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
                    Field(names[i], { names[i] = it; itemIDs[i] = "" }, "", Modifier.weight(2.2f), label = "Item ${i + 1}"); Spacer(Modifier.width(10.dp))
                    Field(qtys[i], { qtys[i] = it.filter { c -> c.isDigit() || c == '.' } }, "1", Modifier.weight(0.7f), label = "Qty"); Spacer(Modifier.width(10.dp))
                    Field(rates[i], { rates[i] = it.filter { c -> c.isDigit() || c == '.' } }, "0", Modifier.weight(1f), label = "Rate (₹)"); Spacer(Modifier.width(10.dp))
                    Text(inr(n(qtys[i]) * n(rates[i])), Modifier.width(110.dp).padding(bottom = 14.dp), color = Look.ink, fontWeight = FontWeight.SemiBold)
                    if (names.size > 1) SoftBtn("✕", color = Look.redText) { names.removeAt(i); qtys.removeAt(i); rates.removeAt(i); itemIDs.removeAt(i) }
                }
                if (stock != null && !isReturn && n(qtys[i]) > Engine.sync.bStock(stock) + 0.0001) Text("Only ${whole(Engine.sync.bStock(stock))} in stock", color = Look.redText, fontSize = 12.sp)
            }
            SoftBtn("+ Add a line") { names.add(""); qtys.add("1"); rates.add(""); itemIDs.add("") }
        }
        FormSection("3  Payment") {
            Row {
                Field(discountText, { discountText = it.filter { c -> c.isDigit() || c == '.' } }, "0", Modifier.weight(1f), label = "Discount (₹)"); Spacer(Modifier.width(16.dp))
                Field(taxText, { taxText = it.filter { c -> c.isDigit() || c == '.' } }, "0", Modifier.weight(1f), label = "Tax %"); Spacer(Modifier.width(16.dp))
                Pick("Customer (khata)", listOf("" to "Walk-in") + customers.map { it.id to it.title }, customer?.id ?: "", Modifier.weight(1.4f)) { id -> customer = customers.firstOrNull { it.id == id } }
            }
            Spacer(Modifier.height(12.dp))
            Choice(listOf("Cash", "UPI", "Card", "Bank", "Credit (pay later)").map { it to it }, mode) { mode = it }
            if (credit && customer == null) Text("Pick the customer to sell on credit — it goes into their khata.", color = Look.redText, fontSize = 12.sp)
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Look.accTint).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Subtotal ${inr(subtotal)}" + (if (discount > 0) " · discount −${inr(discount)}" else "") + (if (tax > 0) " · tax ${inr(tax)}" else ""), color = Look.soft, fontSize = 13.sp)
                Text((if (isReturn) "Refund " else "Total ") + inr(total), color = Look.ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
            Btn(if (numbering) "Getting the number…" else if (isReturn) "Save return" else "Save bill", enabled = good.isNotEmpty() && !(credit && customer == null) && !shortStock && !numbering) { save() }
        }
    }
}

/** Runs [action] when Enter is pressed inside (for the barcode box). */
fun Modifier.onEnter(action: () -> Unit): Modifier = this.onPreviewKeyEvent { e ->
    if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp && (e.key == androidx.compose.ui.input.key.Key.Enter || e.key == androidx.compose.ui.input.key.Key.NumPadEnter)) { action(); true } else false
}
