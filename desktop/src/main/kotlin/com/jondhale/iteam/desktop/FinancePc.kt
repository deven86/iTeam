package com.jondhale.iteam.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// Finance on the PC: the same books and records as the phones (finSave, finDecide, finMarkPaid, finDelete).
// Personal book plus every company I run; company money added by an admin goes to the owner for approval.

private fun monthStart(y: Int, m: Int) = Calendar.getInstance().apply { clear(); set(y, m, 1) }.timeInMillis
private fun monthEnd(y: Int, m: Int) = Calendar.getInstance().apply { clear(); set(y, m, 1); add(Calendar.MONTH, 1) }.timeInMillis
private fun monthName(y: Int, m: Int) = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(java.util.Date(monthStart(y, m)))

private fun bookRows(book: String) = Engine.store.finList().filter { !it.deleted && it.s("book") == book && it.s("kind").ifEmpty { "entry" } == "entry" }
private fun isOwnerOf(book: String) = book == "personal" || Engine.store.attRec(book)?.d?.optString("ownerID") == Engine.store.me

/** Running balance after each paid entry, oldest first (a bank statement). */
private fun balances(rows: List<Rec>): Map<String, Double> {
    var b = 0.0; val m = HashMap<String, Double>()
    rows.sortedBy { it.finDate }.forEach { r -> if (r.status == "paid") { b += if (r.isIn) r.amount else -r.amount; m[r.id] = b } }
    return m
}

private fun finCharts(rows: List<Rec>, y: Int, mo: Int): List<ChartData> {
    val months = (5 downTo 0).map { k -> Calendar.getInstance().apply { clear(); set(y, mo, 1); add(Calendar.MONTH, -k) } }
    val paid = rows.filter { it.status == "paid" }
    val inc = months.map { c -> val a = c.timeInMillis; val b = (c.clone() as Calendar).apply { add(Calendar.MONTH, 1) }.timeInMillis
        paid.filter { it.isIn && it.finDate in a until b }.sumOf { it.amount } }
    val exp = months.map { c -> val a = c.timeInMillis; val b = (c.clone() as Calendar).apply { add(Calendar.MONTH, 1) }.timeInMillis
        paid.filter { !it.isIn && it.finDate in a until b }.sumOf { it.amount } }
    val inMonth = paid.filter { it.finDate in monthStart(y, mo) until monthEnd(y, mo) }
    val days = Calendar.getInstance().apply { timeInMillis = monthStart(y, mo) }.getActualMaximum(Calendar.DAY_OF_MONTH)
    var bal = paid.filter { it.finDate < monthStart(y, mo) }.sumOf { if (it.isIn) it.amount else -it.amount }
    val balLine = (1..days).map { d -> val a = monthStart(y, mo) + (d - 1) * 86_400_000L
        bal += inMonth.filter { it.finDate in a until a + 86_400_000L }.sumOf { if (it.isIn) it.amount else -it.amount }; bal }
    return listOf(
        ChartData(ChartData.Kind.BAR, "Last 6 months", months.map { SimpleDateFormat("MMM", Locale.getDefault()).format(it.time) }, inc, exp, "Income" to "Expenses"),
        ChartData.grouped("Expenses by category", inMonth.filter { !it.isIn }, key = { it.s("category") }, value = { it.amount }),
        ChartData.grouped("Income by category", inMonth.filter { it.isIn }, key = { it.s("category") }, value = { it.amount }),
        ChartData(ChartData.Kind.LINE, "Balance through the month", (1..days).map { "$it" }, balLine),
    )
}

@Composable
fun FinanceTab() {
    val tick by Engine.tick
    val books = remember(tick) { Engine.sync.finBooks() }
    var book by remember { mutableStateOf(Engine.store.pref("pc.finBook").ifEmpty { "personal" }) }
    if (books.none { it.first == book }) book = "personal"
    val now = Calendar.getInstance()
    var y by remember { mutableIntStateOf(now.get(Calendar.YEAR)) }
    var mo by remember { mutableIntStateOf(now.get(Calendar.MONTH)) }
    var what by remember { mutableStateOf("both") }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Rec?>(null) }
    var adding by remember { mutableStateOf<Boolean?>(if (ShotStart.form == "fin") true else null) }
    var exporting by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var pro by remember { mutableStateOf(ShotStart.form == "finpro") }
    val all = remember(tick, book) { bookRows(book) }
    val month = all.filter { it.finDate in monthStart(y, mo) until monthEnd(y, mo) }
    val paid = month.filter { it.status == "paid" }
    val inc = paid.filter { it.isIn }.sumOf { it.amount }; val exp = paid.filter { !it.isIn }.sumOf { it.amount }
    val waiting = all.filter { it.status == "pending" || it.status == "due" }.sortedBy { it.finDate }
    val charts = remember(tick, book, y, mo) { finCharts(all, y, mo) }
    val bal = remember(all) { balances(all) }
    val bookName = books.firstOrNull { it.first == book }?.second ?: "Personal"
    if (pro) FinanceProSheet(book, bookName, isOwnerOf(book)) { pro = false }
    fun shift(k: Int) { val c = Calendar.getInstance().apply { clear(); set(y, mo, 1); add(Calendar.MONTH, k) }; y = c.get(Calendar.YEAR); mo = c.get(Calendar.MONTH) }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title("Finance")
                Spacer(Modifier.width(14.dp))
                Spacer(Modifier.weight(1f))
                Pick("", books, book, Modifier.width(340.dp)) { id -> book = id; Engine.store.setPref("pc.finBook", id) }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftBtn("‹") { shift(-1) }
                Text(monthName(y, mo), Modifier.width(170.dp).androidxClick { picking = true }, fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 16.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                SoftBtn("›") { shift(1) }
                Spacer(Modifier.weight(1f))
                SoftBtn("Export") { exporting = true }
                Spacer(Modifier.width(8.dp))
                Btn("Finance Pro") { pro = true }
                Spacer(Modifier.width(8.dp))
                SoftBtn("+ Income", color = Look.greenText) { adding = true }
                Spacer(Modifier.width(8.dp))
                Btn("+ Expense", color = Look.red) { adding = false }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Income", inr(inc), Look.green, Modifier.weight(1f), 0)
                StatTile("Expenses", inr(exp), Look.red, Modifier.weight(1f), 50)
                StatTile("Balance", inr(inc - exp), if (inc - exp < 0) Look.red else Look.accText, Modifier.weight(1f), 100)
                StatTile("Due & approval", "${waiting.size}", Look.orange, Modifier.weight(1f), 150)
            }
            Spacer(Modifier.height(14.dp))
            ChartCard(charts[0], Modifier.fillMaxWidth(), 120, 210, 5) { i -> shift(i - 5) }
            Spacer(Modifier.height(14.dp))
            Row { ChartCard(charts[1], Modifier.weight(1f), 180, 170); Spacer(Modifier.width(14.dp)); ChartCard(charts[2], Modifier.weight(1f), 220, 170) }
            Spacer(Modifier.height(14.dp))
            ChartCard(charts[3], Modifier.fillMaxWidth(), 260, 170)
            if (waiting.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                GlassCard(Modifier.fillMaxWidth().enter(300)) {
                    Column(Modifier.padding(16.dp)) {
                        CardTitle("Due & waiting approval")
                        waiting.forEach { r ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.d.optString("title").ifEmpty { r.s("category") }, color = Look.ink, fontWeight = FontWeight.SemiBold)
                                    Text(day(r.finDate) + " · " + (if (r.status == "pending") "waiting for the owner" else "due") + " · by " + Engine.store.name(r.by), color = Look.soft, fontSize = 12.sp)
                                }
                                Text((if (r.isIn) "+" else "−") + inr(r.amount), color = if (r.isIn) Look.greenText else Look.redText, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(10.dp))
                                if (r.status == "pending" && isOwnerOf(book)) {
                                    SoftBtn("Approve", color = Look.greenText) { bg { Engine.sync.finDecide(r, true, "") }; Toast.show("Approved") }
                                    Spacer(Modifier.width(6.dp))
                                    SoftBtn("Reject", color = Look.redText) { bg { Engine.sync.finDecide(r, false, "") } }
                                } else if (r.status == "due") SoftBtn("Mark paid") { bg { Engine.sync.finMarkPaid(r) }; Toast.show("Marked paid") }
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Column(Modifier.width(380.dp).fillMaxHeight().background(Look.t.list).padding(16.dp)) {
            CardTitle("All entries · $bookName")
            Spacer(Modifier.height(8.dp))
            Field(query, { query = it }, "Search party, what, category…", Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Choice(listOf("both" to "All", "income" to "Income", "expense" to "Expenses"), what) { what = it }
            Spacer(Modifier.height(8.dp))
            val q = query.trim().lowercase()
            val list = all.filter { (what == "both" || (what == "income") == it.isIn) &&
                (q.isEmpty() || listOf(it.d.optString("title"), it.d.optString("party"), it.s("category"), it.d.optString("mode"), it.d.optString("reference")).any { s -> s.lowercase().contains(q) }) }
                .sortedByDescending { it.finDate }
            if (list.isEmpty()) Text("No money recorded yet. Add income or an expense.", color = Look.soft, fontSize = 13.sp)
            val heads = list.mapIndexed { i, r -> i == 0 || day(list[i - 1].finDate) != day(r.finDate) }
            LazyColumn(Modifier.fillMaxSize()) {
                items(list.size, key = { list[it].id }) { i ->
                    val r = list[i]
                    val src = remember { MutableInteractionSource() }
                    val dl = day(r.finDate)
                    Column(Modifier.fillMaxWidth().nudge(src).clickable(src, null) { editing = r }) {
                        if (heads[i]) Text(dl, Modifier.padding(top = 10.dp, bottom = 2.dp), fontSize = 11.sp, color = Look.soft, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background((if (r.isIn) Look.green else Look.red).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                                Text(if (r.isIn) "+" else "−", color = if (r.isIn) Look.green else Look.red, fontWeight = FontWeight.Bold) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.d.optString("party").ifEmpty { r.d.optString("title") }.ifEmpty { r.s("category") }, color = Look.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOf(r.d.optString("mode"), r.d.optString("chequeNo").takeIf { it.isNotEmpty() }?.let { "Cheque $it" }, r.d.optString("title").takeIf { r.d.optString("party").isNotEmpty() }, r.s("category"))
                                    .filterNotNull().filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text((if (r.isIn) "+" else "−") + inr(r.amount), color = if (r.isIn) Look.greenText else Look.redText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(if (r.status == "paid") "Bal " + inr(bal[r.id] ?: 0.0) else r.status, color = Look.soft, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
    adding?.let { isIn -> EntryDialog(null, book, isIn) { adding = null } }
    editing?.let { r -> EntryDialog(r, book, r.isIn) { editing = null } }
    if (exporting) ExportDialog(book, bookName, y, mo) { exporting = false }
    if (picking) MonthPicker(y, mo, { ny, nm -> y = ny; mo = nm }) { picking = false }
}

@Composable
private fun MonthPicker(y0: Int, m0: Int, onPick: (Int, Int) -> Unit, onClose: () -> Unit) {
    var y by remember { mutableIntStateOf(y0) }
    Sheet("Choose month", onClose, 420) {
        Row(verticalAlignment = Alignment.CenterVertically) { SoftBtn("‹") { y-- }; Text("$y", Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 18.sp); SoftBtn("›") { y++ } }
        Spacer(Modifier.height(12.dp))
        (0 until 12).chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { m ->
                    val on = y == y0 && m == m0
                    Box(Modifier.weight(1f).padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Look.acc else Look.accTint)
                        .androidxClick { onPick(y, m); onClose() }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text(SimpleDateFormat("MMM", Locale.getDefault()).format(java.util.Date(monthStart(y, m))), color = if (on) Color.White else Look.accText, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** New or existing entry: every field the phones have. Saving a company entry as an admin sends it to the owner for approval. */
@Composable
private fun EntryDialog(existing: Rec?, book: String, isIn0: Boolean, onClose: () -> Unit) {
    val d0 = existing?.d
    var isIn by remember { mutableStateOf(isIn0) }
    var amount by remember { mutableStateOf(existing?.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var date by remember { mutableStateOf(SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date(existing?.finDate ?: System.currentTimeMillis()))) }
    var category by remember { mutableStateOf(existing?.s("category") ?: "") }
    var title by remember { mutableStateOf(d0?.optString("title") ?: "") }
    var party by remember { mutableStateOf(d0?.optString("party") ?: "") }
    var mode by remember { mutableStateOf(d0?.optString("mode")?.ifEmpty { "Cash" } ?: "Cash") }
    var reference by remember { mutableStateOf(d0?.optString("reference") ?: "") }
    var chequeNo by remember { mutableStateOf(d0?.optString("chequeNo") ?: "") }
    var chequeBank by remember { mutableStateOf(d0?.optString("chequeBank") ?: "") }
    var repeat by remember { mutableStateOf(d0?.optString("repeatRule")?.ifEmpty { "none" } ?: "none") }
    var note by remember { mutableStateOf(d0?.optString("note") ?: "") }
    var err by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val cats = if (isIn) Fin.incomeCategories else Fin.expenseCategories
    if (category.isEmpty() || category !in cats && existing == null) category = cats.first()
    val owner = isOwnerOf(book)
    Sheet(if (existing == null) (if (isIn) "New income" else "New expense") else "Entry", onClose, 620) {
        val issuedNo = existing?.let { VoucherNo.of(it) }.orEmpty()
        if (issuedNo.isNotEmpty()) Text("Receipt / voucher $issuedNo has been issued for this entry: its amount and type can't change.",
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Look.accTint).padding(12.dp), color = Look.ink, fontSize = 13.sp)
        ScanButtonPc(remember { ScanSpec("Scan a bill or receipt", "a bill, invoice, receipt or payment slip", listOf(ScanField("title", "What it is for"),
            ScanField("party", if (isIn) "Received from" else "Paid to"), ScanField("amount", "Total amount", ScanType.MONEY), ScanField("date", "Date", ScanType.DATE),
            ScanField("chequeNo", "Cheque number"), ScanField("reference", "Reference / UTR / bill no."))) }) { o ->
            if (issuedNo.isEmpty()) o.amountText("amount")?.let { amount = it }
            o.str("title")?.let { title = it }; o.str("party")?.let { party = it }; o.str("chequeNo")?.let { chequeNo = it }; o.str("reference")?.let { reference = it }
            o.date("date")?.let { date = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date(it)) }
        }
        FormSection("1  Money", "How much, when, and with whom.") {
            if (issuedNo.isEmpty()) { Choice(listOf(true to "Income", false to "Expense"), isIn) { isIn = it; category = "" }; Spacer(Modifier.height(14.dp)) }
            Row { Field(amount, { if (issuedNo.isEmpty()) amount = it.filter { c -> c.isDigit() || c == '.' } }, "0", Modifier.weight(1f), label = "Amount (₹)"); Spacer(Modifier.width(16.dp))
                Field(date, { date = it }, "25-12-2026", Modifier.weight(1f), label = "Date") }
            Spacer(Modifier.height(14.dp))
            Row { Field(title, { title = it }, "", Modifier.weight(1f), label = "What for"); Spacer(Modifier.width(16.dp))
                Field(party, { party = it }, "", Modifier.weight(1f), label = if (isIn) "Received from" else "Paid to") }
        }
        FormSection("2  Category and payment") {
            Text("Category", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(4.dp))
            FlowRowChips(cats, category) { category = it }
            Spacer(Modifier.height(14.dp))
            Text("Paid by", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(4.dp))
            FlowRowChips(Fin.modes, mode) { mode = it }
            if (mode == "Cheque") Row(Modifier.padding(top = 14.dp)) { Field(chequeNo, { chequeNo = it }, "", Modifier.weight(1f), label = "Cheque no."); Spacer(Modifier.width(16.dp)); Field(chequeBank, { chequeBank = it }, "", Modifier.weight(1f), label = "Bank") }
            else if (mode != "Cash") Field(reference, { reference = it }, "", Modifier.fillMaxWidth().padding(top = 14.dp), label = "UPI / transaction no.")
            Spacer(Modifier.height(14.dp))
            Text("Repeat", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(4.dp))
            Choice(Fin.repeats.map { it to it.replaceFirstChar { c -> c.uppercase() } }, repeat) { repeat = it }
        }
        FormSection("3  Note (optional)") {
            Field(note, { note = it }, "", Modifier.fillMaxWidth(), singleLine = false, minHeight = 70, label = "Note")
        }
        if (!owner) Text("Company money you add goes to the owner for approval.", Modifier.padding(top = 8.dp), color = Look.orangeText, fontSize = 13.sp)
        if (existing != null) Text("Added by ${Engine.store.name(existing.by)} · ${existing.status}", Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 12.sp)
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (existing != null) {
                if (!confirmDelete) SoftBtn("Delete", color = Look.redText) { confirmDelete = true }
                else Btn("Delete for everyone", color = Look.red) { bg { Engine.sync.finDelete(existing) }; Toast.show("Deleted"); onClose() }
                Spacer(Modifier.width(8.dp))
                SoftBtn(VoucherNo.of(existing).let { if (it.isNotEmpty()) "$it — duplicate PDF" else if (existing.isIn) "Issue receipt (PDF)" else "Issue voucher (PDF)" }) { voucherPdf(existing, book) }
            }
            Spacer(Modifier.weight(1f))
            SoftBtn("Cancel") { onClose() }; Spacer(Modifier.width(8.dp))
            Btn("Save") {
                val amt = amount.toDoubleOrNull(); val ms = parseDay(date)?.let { startOfDay(it) + 12 * 3_600_000L }
                if (amt == null || amt <= 0) { err = "Write the amount."; return@Btn }
                if (existing != null && VoucherNo.of(existing).isNotEmpty() && (amt != existing.amount || isIn != existing.isIn)) { err = "A receipt / voucher was issued for this entry — its amount and type can't change."; return@Btn }
                if (ms == null) { err = "Write the date like 25-12-2026."; return@Btn }
                val data = (d0?.let { JSONObject(it.toString()) } ?: Fin.data()).put("title", title.trim()).put("party", party.trim()).put("mode", mode).put("repeatRule", repeat)
                    .put("note", note.trim()).put("reference", reference.trim())
                if (mode == "Cheque") { data.put("chequeNo", chequeNo.trim()).put("chequeBank", chequeBank.trim()); if (data.optString("chequeStatus").isEmpty()) data.put("chequeStatus", "issued") }
                val due = ms > System.currentTimeMillis() + 86_400_000L
                val status = if (!owner && existing == null) "pending" else if (existing?.status == "pending") "pending" else if (due) "due" else "paid"
                val cat = category; val dir = if (isIn) "in" else "out"
                bg { Engine.sync.finSave(existing, book, ms, amt, dir, status, cat, data) }
                Toast.show(if (status == "pending") "Sent to the owner for approval" else "Saved"); onClose()
            }
        }
    }
}

@Composable
private fun FlowRowChips(options: List<String>, selected: String, onPick: (String) -> Unit) = Choice(options.map { it to it }, selected, onPick)

/** A receipt (money received) or payment voucher (money paid) as a PDF with the book's company logo and a QR for this entry.
 *  19 Dec 2026: issued once — the number is saved in the Finance entry and locked; printing again makes a "Duplicate copy". */
internal fun voucherPdf(r: Rec, book: String) = bg {
    val d0 = r.d
    val ref0 = d0.optString("chequeNo").takeIf { it.isNotEmpty() }?.let { it + (d0.optString("chequeBank").takeIf { b -> b.isNotEmpty() }?.let { b -> ", $b" } ?: "") } ?: d0.optString("reference")
    val (saved, dup) = runCatching { Engine.sync.issueVoucher(r, book, r.isIn, r.finDate, d0.optString("party"), r.amount, d0.optString("mode").ifEmpty { "Cash" }, ref0,
        d0.optString("title").ifEmpty { r.s("category") }, Engine.store.myName) }.getOrElse { Toast.show(it.message ?: "Could not issue — try again"); return@bg }
    val d = saved.d; val no = d.optString("voucherNo"); val receipt = d.optString("voucherKind") != "payment"
    val party = d.optString("voucherParty").ifEmpty { d.optString("party") }; val ref = d.optString("voucherRef")
    val lines = listOf("## " + (if (receipt) "Receipt" else "Payment voucher") + (if (dup) "  —  DUPLICATE COPY" else ""),
        "No. $no    ·    Date: " + day(saved.finDate), (if (receipt) "Received with thanks from: " else "Paid to: ") + party.ifEmpty { "—" },
        "The sum of " + inr(saved.amount), "By " + d.optString("voucherMode").ifEmpty { d.optString("mode") } + (if (ref.isNotEmpty()) " (ref. $ref)" else ""),
        "Towards: " + d.optString("voucherPurpose").ifEmpty { d.optString("title").ifEmpty { saved.s("category") } },
        "Prepared by: " + d.optString("voucherPreparedBy").ifEmpty { Engine.store.name(saved.by) }, "", "",
        "______________________          ______________________", (if (receipt) "Payer's signature" else "Receiver's signature") + "                    Authorised signatory")
    val f = PdfMaker.make("Finance", (if (receipt) "Receipt " else "Payment voucher ") + no + (if (dup) " (duplicate)" else ""), lines,
        qr = "iteam://item/fin/$book/${saved.id}", company = book.takeIf { it != "personal" })
    Toast.show((if (dup) "Duplicate copy of $no" else "Issued $no") + " — PDF saved: ${f.name}")
}

/** Export: this month, a range of months or all data × income / expenses / both, as a PDF with charts or a CSV for Excel. */
@Composable
private fun ExportDialog(book: String, bookName: String, y: Int, mo: Int, onClose: () -> Unit) {
    var period by remember { mutableStateOf("month") }
    var from by remember { mutableStateOf(SimpleDateFormat("MM-yyyy", Locale.getDefault()).format(java.util.Date(monthStart(y, mo)))) }
    var until by remember { mutableStateOf(from) }
    var what by remember { mutableStateOf("both") }
    var err by remember { mutableStateOf("") }
    fun range(): Pair<Long, Long>? = when (period) {
        "month" -> monthStart(y, mo) to monthEnd(y, mo)
        "all" -> 0L to Long.MAX_VALUE
        else -> runCatching { val f = SimpleDateFormat("MM-yyyy", Locale.getDefault()).apply { isLenient = false }
            val a = f.parse(from)!!.time; val b = Calendar.getInstance().apply { time = f.parse(until)!!; add(Calendar.MONTH, 1) }.timeInMillis; if (b <= a) null else a to b }.getOrNull()
    }
    val label = { when (period) { "month" -> monthName(y, mo); "all" -> "All data"; else -> "$from to $until" } + when (what) { "income" -> " · Income"; "expense" -> " · Expenses"; else -> "" } }
    fun rows(): List<Rec>? { val r = range() ?: return null
        return bookRows(book).filter { it.finDate in r.first until r.second && (what == "both" || (what == "income") == it.isIn) }.sortedBy { it.finDate } }
    Sheet("Export · $bookName", onClose, 520) {
        Text("Period", color = Look.soft, fontSize = 12.sp)
        Choice(listOf("month" to "This month", "range" to "Choose months", "all" to "All data"), period) { period = it }
        if (period == "range") Row(Modifier.padding(top = 8.dp)) { Field(from, { from = it }, "From mm-yyyy", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(until, { until = it }, "Until mm-yyyy", Modifier.weight(1f)) }
        Spacer(Modifier.height(10.dp))
        Text("Entries", color = Look.soft, fontSize = 12.sp)
        Choice(listOf("both" to "Both", "income" to "Only income", "expense" to "Only expenses"), what) { what = it }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(16.dp))
        ButtonBar { SoftBtn("Cancel") { onClose() }; Spacer(Modifier.width(8.dp))
            SoftBtn("CSV (Excel)") { val rs = rows() ?: run { err = "Write months like 04-2026."; return@SoftBtn }
                if (rs.isEmpty()) { err = "Nothing in this period."; return@SoftBtn }
                bg { val f = finCsv(rs, "$bookName – ${label()}"); runCatching { java.awt.Desktop.getDesktop().open(f) }; Toast.show("CSV saved: ${f.name}") }; onClose() }
            Spacer(Modifier.width(8.dp))
            Btn("PDF") { val rs = rows() ?: run { err = "Write months like 04-2026."; return@Btn }
                if (rs.isEmpty()) { err = "Nothing in this period."; return@Btn }
                val paid = rs.filter { it.status == "paid" }
                val inc = paid.filter { it.isIn }.sumOf { it.amount }; val exp = paid.filter { !it.isIn }.sumOf { it.amount }
                var b = 0.0
                val lines = mutableListOf("## Summary", "Income ${inr(inc)} · Expenses ${inr(exp)} · Net ${inr(inc - exp)}", "## Entries (${rs.size})")
                rs.forEach { r -> if (r.status == "paid") b += if (r.isIn) r.amount else -r.amount
                    lines += listOf(day(r.finDate), (if (r.isIn) "+" else "−") + inr(r.amount), r.s("category"), r.d.optString("title"), r.d.optString("party"), r.d.optString("mode"),
                        if (r.status == "paid") "Bal " + inr(b) else r.status).filter { it.isNotEmpty() }.joinToString(" · ") }
                val charts = listOf(ChartData(ChartData.Kind.PIE, "Income and expenses", listOf("Income", "Expenses"), listOf(inc, exp)),
                    ChartData.grouped("Expenses by category", paid.filter { !it.isIn }, key = { it.s("category") }, value = { it.amount }),
                    ChartData.grouped("Income by category", paid.filter { it.isIn }, key = { it.s("category") }, value = { it.amount }))
                bg { val f = PdfMaker.make("Finance", "$bookName — ${label()}", lines, charts, AColorOf(Look.acc), qr = "iteam://open/finance?book=$book",
                    company = book.takeIf { it != "personal" }); Toast.show("PDF saved: ${f.name}") }
                onClose() } }
    }
}

fun AColorOf(c: Color) = java.awt.Color(c.red, c.green, c.blue)

private fun finCsv(rows: List<Rec>, name: String): java.io.File {
    fun c(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
    val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val csv = (listOf("Date,Type,Amount,Status,Category,What,Party,Mode,Reference,Cheque") + rows.map { r ->
        listOf(f.format(java.util.Date(r.finDate)), if (r.isIn) "Income" else "Expense", String.format(Locale.US, "%.2f", r.amount), r.status,
            c(r.s("category")), c(r.d.optString("title")), c(r.d.optString("party")), c(r.d.optString("mode")), c(r.d.optString("reference")), c(r.d.optString("chequeNo"))).joinToString(",")
    }).joinToString("\r\n")
    val dir = java.io.File(Pc.dataDir, "Exports").apply { mkdirs() }
    return java.io.File(dir, name.replace(Regex("[\\\\/:*?\"<>|]"), "-") + ".csv").apply { writeText("\uFEFF" + csv) }
}
