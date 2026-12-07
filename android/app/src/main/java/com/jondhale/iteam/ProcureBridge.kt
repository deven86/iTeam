package com.jondhale.iteam

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

/**
 * Procurement → Stock → Finance (same as the iPhone's ProcureBridge.swift):
 * item lines on a requisition (extra.lines), "Receive delivery" makes a GRN and stock-in entries per line,
 * ordered vs received with automatic "Partly delivered" / "Delivered", supplier bills → Finance (to pay / paid),
 * 3-way check, and a deleted GRN takes its stock entries back out.
 */
object Proc {
    val receivedOK = listOf("Received OK", "Short")
    data class Line(val id: String, val name: String, val materialID: String, val storeID: String, val qty: Double, val unit: String, val rate: Double) {
        val value get() = qty * rate
        fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("materialID", materialID).put("storeID", storeID)
            .put("qty", qty).put("unit", unit).put("rate", rate)
    }
    fun lines(r: Rec): List<Line> = decode(r.extra("lines"))
    fun decode(s: String): List<Line> = runCatching {
        val a = JSONArray(s.ifEmpty { "[]" })
        (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            Line(o.optString("id"), o.optString("name"), o.optString("materialID"), o.optString("storeID"), o.optDouble("qty", 0.0), o.optString("unit"), o.optDouble("rate", 0.0))
        }
    }.getOrDefault(emptyList())
    fun encode(l: List<Line>) = JSONArray(l.map { it.json() }).toString()
    fun recv(g: Rec): Map<String, Double> = runCatching { val o = JSONObject(g.extra("recv").ifEmpty { "{}" }); o.keys().asSequence().associateWith { o.optDouble(it, 0.0) } }.getOrDefault(emptyMap())
    fun received(kids: List<Rec>): Map<String, Double> {
        val out = mutableMapOf<String, Double>()
        kids.filter { it.kind == "delivery" && !it.deleted && it.status in receivedOK }.forEach { g -> recv(g).forEach { (k, v) -> out[k] = (out[k] ?: 0.0) + v } }
        return out
    }
    fun q(v: Double) = if (v == Math.rint(v)) v.toLong().toString() else "%.2f".format(v)
}

/** Called after saveBiz. */
fun Sync.procBridge(p: JSONObject) {
    val module = p.optString("module"); val kind = p.optString("kind")
    if (module != "procurement" && module != "vendors") return
    if (kind == "bill" || (module == "vendors" && kind == "payment")) procBillToFinance(p)
    if (module == "procurement" && kind == "delivery" && p.optBoolean("deleted")) {
        p.optJSONObject("extra")?.optString("moves").orEmpty().split(",").filter { it.isNotEmpty() }.forEach { id -> store.buildRec(id)?.takeIf { !it.deleted }?.let { bDelete(it) } }
        procUpdateStatus(p.optString("parentID"))
    }
}

private fun Sync.procBillToFinance(p: JSONObject) {
    val parent = store.bizRec(p.optString("parentID"))
    var book = parent?.extra("company").orEmpty()
    if (book.isEmpty() || attCompany(book)?.let { c -> c.optString("ownerID") == me || (c.optJSONArray("admins")?.let { a -> (0 until a.length()).any { a.optString(it) == me } } == true) } != true) book = "personal"
    val finID = "fin_p_" + p.optString("id")
    val existing = store.finList().firstOrNull { it.id == finID }
    val amount = p.optDouble("amount", 0.0).let { if (it.isNaN()) 0.0 else it }
    if (amount <= 0 && existing == null) return
    val isPayment = p.optString("kind") == "payment"
    val paid = isPayment || p.optString("status") == "Paid"
    val d = existing?.d?.let { JSONObject(it.toString()) } ?: JSONObject()
    d.put("title", (if (p.optString("module") == "vendors") "Vendor " else "Supplier ") + (if (isPayment) "payment" else "bill") + ": " + p.optString("title"))
        .put("party", parent?.title.orEmpty()).put("reference", p.optString("title"))
    val whenSwift = (if (paid) p.optDoubleOrNull("date") else p.optDoubleOrNull("due")) ?: p.optDoubleOrNull("date")
    val date = whenSwift?.let { SwiftDate.toMillis(it) } ?: System.currentTimeMillis()
    finSave(existing, book, date, amount, "out", if (paid) "paid" else "due", "Purchase", d, deleted = p.optBoolean("deleted") || amount == 0.0, id = finID)
}

fun Sync.procUpdateStatus(parentID: String) {
    val r = store.bizRec(parentID) ?: return
    val lines = Proc.lines(r)
    if (lines.isEmpty() || r.status in listOf("Rejected", "Closed")) return
    val got = Proc.received(store.bizList("procurement").filter { it.parentID == parentID && !it.deleted })
    val any = lines.any { (got[it.id] ?: 0.0) > 0 }
    val all = lines.all { (got[it.id] ?: 0.0) + 0.0001 >= it.qty }
    val next = if (all) "Delivered" else if (any) "Partly delivered" else if (r.status in listOf("Partly delivered", "Delivered")) "Ordered" else r.status
    if (next != r.status) saveBiz(JSONObject(r.p.toString()).put("status", next), r.conv)
}

fun Sync.procReceive(req: Rec, lines: List<Proc.Line>, qty: Map<String, Double>, condition: String, challan: String, supplier: String, note: String) {
    val moves = mutableListOf<String>()
    val now = System.currentTimeMillis()
    if (condition in Proc.receivedOK) for (l in lines) {
        val q = qty[l.id] ?: 0.0
        val store0 = store.buildRec(l.storeID)
        if (q <= 0 || store0 == null) continue
        val mats = store.buildList().filter { it.bkind == "material" && it.projectID == store0.id && !it.deleted }
        val matID = mats.firstOrNull { it.id == l.materialID }?.id ?: mats.firstOrNull { it.btitle.equals(l.name, true) }?.id
            ?: bSave("material", null, store0.companyID, store0.id, "", "", JSONObject().put("f", JSONObject().put("name", l.name).put("unit", l.unit)
                .put("rate", if (l.rate > 0) Proc.q(l.rate) else "").put("supplier", supplier)))
        val f = JSONObject().put("type", "Received").put("qty", Proc.q(q)).put("date", BuildData.dateString(now)).put("party", supplier)
            .put("challan", challan.ifEmpty { "GRN · ${req.title}" }).put("rate", if (l.rate > 0) Proc.q(l.rate) else "").put("note", "Procurement: ${req.title}")
        moves += bSave("move", null, store0.companyID, store0.id, matID, "", JSONObject().put("f", f))
    }
    val summary = lines.mapNotNull { l -> (qty[l.id] ?: 0.0).takeIf { it > 0 }?.let { "${Proc.q(it)} ${l.unit} ${l.name}" } }.joinToString(", ")
    val recv = JSONObject().also { o -> qty.filter { it.value > 0 }.forEach { (k, v) -> o.put(k, v) } }
    val g = JSONObject().put("id", "p_" + newID()).put("module", "procurement").put("kind", "delivery").put("parentID", req.id).put("subjectID", req.s("subjectID"))
        .put("title", challan.ifEmpty { "GRN " + dateText(now) }).put("subtitle", "").put("phone", "").put("amount", 0.0)
        .put("date", SwiftDate.from(now)).put("status", condition)
        .put("notes", listOf(summary, if (supplier.isEmpty()) "" else "From $supplier", note, if (moves.isEmpty()) "Not added to stock" else "Added to stock").filter { it.isNotEmpty() }.joinToString(" · "))
        .put("deleted", false).put("extra", JSONObject().put("recv", recv.toString()).put("moves", moves.joinToString(",")))
    saveBiz(g, req.conv)
    procUpdateStatus(req.id)
}

/** Low stock → a requisition in Procurement with the item and re-order quantity. */
fun Sync.procRequisition(m: Rec): String {
    val reorder = maxOf(m.fnum("reorder"), 1.0)
    val line = Proc.Line(newID(), m.btitle, m.id, m.projectID, reorder, m.f("unit"), m.fnum("rate"))
    val id = "p_" + newID()
    val p = JSONObject().put("id", id).put("module", "procurement").put("kind", "request").put("parentID", "").put("subjectID", "")
        .put("title", "${Proc.q(reorder)} ${m.f("unit")} ${m.btitle}".trim()).put("subtitle", store.buildRec(m.projectID)?.btitle.orEmpty()).put("phone", "")
        .put("amount", line.value).put("due", SwiftDate.from(System.currentTimeMillis() + 7 * 86_400_000L)).put("status", "Waiting for approval")
        .put("notes", "Low stock: ${Proc.q(bStock(m))} ${m.f("unit")} left").put("deleted", false)
        .put("extra", JSONObject().put("lines", Proc.encode(listOf(line))).put("company", m.companyID))
    saveBiz(p, "")
    return id
}

@Composable
fun ProcItemsCard(app: AppState, req: Rec, kids: List<Rec>, owner: Boolean) {
    val lines = Proc.lines(req)
    val got = Proc.received(kids)
    var editing by remember { mutableStateOf(false) }
    var receiving by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("Items"), fontWeight = FontWeight.Bold)
            if (lines.isEmpty()) Text(tr("No items yet. Add the items with quantity, rate and the store they go to — deliveries can then go straight into Stock."), fontSize = 12.sp)
            lines.forEach { l ->
                val r = got[l.id] ?: 0.0
                Row { Text(l.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold); Text(money(l.value)) }
                Text("${tr("Ordered")} ${Proc.q(l.qty)} ${l.unit} @ ${money(l.rate)} · ${tr("received")} ${Proc.q(r)}" + (app.store.buildRec(l.storeID)?.btitle?.let { " · $it" } ?: ""),
                    fontSize = 12.sp, color = if (r + 0.0001 >= l.qty) Color(0xFF2E7D32) else if (r > 0) Color(0xFFE65100) else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (lines.isNotEmpty()) {
                val ordered = lines.sumOf { it.value }
                val po = kids.filter { it.kind == "po" && !it.deleted && it.status != "Cancelled" }.sumOf { it.amount }
                val received = lines.sumOf { (got[it.id] ?: 0.0) * it.rate }
                val billed = kids.filter { it.kind == "bill" && !it.deleted }.sumOf { it.amount }
                fun off(a: Double, b: Double) = a > 0 && b > 0 && Math.abs(a - b) > maxOf(1.0, a * 0.01)
                Text("${tr("Ordered")} ${money(ordered)} · PO ${money(po)} · ${tr("Received")} ${money(received)} · ${tr("Billed")} ${money(billed)}", fontSize = 12.sp)
                if (off(po, ordered)) Text("⚠️ " + tr("PO amount differs from the items ordered"), fontSize = 12.sp, color = Color(0xFFE65100))
                if (off(billed, received)) Text("⚠️ " + tr("Bill differs from what was received"), fontSize = 12.sp, color = Color(0xFFC62828))
                if (billed > 0 && received == 0.0) Text("⚠️ " + tr("Billed but nothing received yet"), fontSize = 12.sp, color = Color(0xFFC62828))
            }
            if (owner) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ editing = true }) { Text(tr(if (lines.isEmpty()) "Add items" else "Edit items")) }
                if (lines.isNotEmpty()) Button({ receiving = true }) { Text(tr("Receive delivery")) }
            }
        }
    }
    if (editing) ProcLinesDialog(app, req) { editing = false }
    if (receiving) ProcReceiveDialog(app, req, kids) { receiving = false }
}

@Composable
private fun ProcLinesDialog(app: AppState, req: Rec, onClose: () -> Unit) {
    val company = req.extra("company")
    val stores = remember(app.tick) { app.store.buildList().filter { it.bkind == "store" && !it.deleted && (company.isEmpty() || it.companyID == company) }.sortedBy { it.btitle } }
    val mats = remember(app.tick) { app.store.buildList().filter { it.bkind == "material" && !it.deleted } }
    var lines by remember { mutableStateOf(Proc.lines(req)) }
    fun upd(i: Int, f: (Proc.Line) -> Proc.Line) { lines = lines.toMutableList().also { it[i] = f(it[i]) } }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Items")) }, text = {
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            lines.forEachIndexed { i, l ->
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        OutlinedTextField(l.name, { v -> upd(i) { it.copy(name = v, materialID = "") } }, label = { Text(tr("Item")) }, singleLine = true)
                        if (l.materialID.isEmpty() && l.name.isNotBlank()) mats.filter { it.btitle.contains(l.name, true) }.take(3).forEach { m ->
                            TextButton({ upd(i) { it.copy(name = m.btitle, materialID = m.id, storeID = m.projectID, unit = m.f("unit"), rate = if (it.rate == 0.0) m.fnum("rate") else it.rate) } }) {
                                Text(tr("Use stock item") + ": ${m.btitle} (${app.store.buildRec(m.projectID)?.btitle.orEmpty()})", fontSize = 12.sp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(if (l.qty == 0.0) "" else Proc.q(l.qty), { v -> upd(i) { it.copy(qty = v.toDoubleOrNull() ?: 0.0) } }, Modifier.weight(1f), label = { Text(tr("Quantity")) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                            OutlinedTextField(l.unit, { v -> upd(i) { it.copy(unit = v) } }, Modifier.weight(1f), label = { Text(tr("Unit")) }, singleLine = true)
                        }
                        OutlinedTextField(if (l.rate == 0.0) "" else Proc.q(l.rate), { v -> upd(i) { it.copy(rate = v.toDoubleOrNull() ?: 0.0) } }, label = { Text(tr("Rate")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                        Text(tr("Store / site"), fontSize = 12.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            stores.forEach { s -> FilterChip(l.storeID == s.id, { upd(i) { it.copy(storeID = s.id) } }, { Text(s.btitle) }) }
                        }
                        TextButton({ lines = lines.filterIndexed { j, _ -> j != i } }) { Text(tr("Remove"), color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            OutlinedButton({ lines = lines + Proc.Line(newID(), "", "", stores.firstOrNull()?.id.orEmpty(), 0.0, "", 0.0) }) { Text("+ " + tr("Add an item")) }
            if (stores.isEmpty()) Text(tr("No store yet. Create one in Stock so deliveries can be added to it."), fontSize = 12.sp)
        }
    }, confirmButton = { TextButton({
        val clean = lines.filter { it.name.isNotBlank() && it.qty > 0 }
        val p = JSONObject(req.p.toString())
        val x = p.optJSONObject("extra") ?: JSONObject()
        x.put("lines", Proc.encode(clean)); p.put("extra", x)
        val total = clean.sumOf { it.value }; if (total > 0) p.put("amount", total)
        app.bg { app.sync.saveBiz(p, req.conv) }
        onClose()
    }) { Text(tr("Save")) } }, dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}

@Composable
private fun ProcReceiveDialog(app: AppState, req: Rec, kids: List<Rec>, onClose: () -> Unit) {
    val lines = Proc.lines(req)
    val got = Proc.received(kids)
    var challan by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf(kids.firstOrNull { it.kind == "quote" && it.status == "Selected" }?.title ?: kids.firstOrNull { it.kind == "po" }?.title.orEmpty()) }
    var condition by remember { mutableStateOf("Received OK") }
    var note by remember { mutableStateOf("") }
    val qty = remember { mutableStateMapOf<String, String>().also { m -> lines.forEach { l -> m[l.id] = Proc.q(maxOf(l.qty - (got[l.id] ?: 0.0), 0.0)) } } }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Receive delivery")) }, text = {
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(challan, { challan = it }, label = { Text(tr("Challan / GRN no.")) }, singleLine = true)
            OutlinedTextField(supplier, { supplier = it }, label = { Text(tr("Supplier")) }, singleLine = true)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Received OK", "Short", "Damaged", "Rejected").forEach { c -> FilterChip(condition == c, { condition = c }, { Text(tr(c)) }) }
            }
            Text(tr(if (condition in Proc.receivedOK) "Each item below is added to its store as “Received”." else "Damaged or rejected goods are recorded but not added to stock."), fontSize = 12.sp)
            lines.forEach { l ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.name)
                        Text("${tr("Left")} ${Proc.q(maxOf(l.qty - (got[l.id] ?: 0.0), 0.0))} ${l.unit} · ${app.store.buildRec(l.storeID)?.btitle ?: tr("no store — not added")}", fontSize = 11.sp)
                    }
                    OutlinedTextField(qty[l.id].orEmpty(), { qty[l.id] = it }, Modifier.width(90.dp), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            }
            OutlinedTextField(note, { note = it }, label = { Text(tr("Note")) })
        }
    }, confirmButton = { TextButton({
        val q = lines.associate { it.id to (qty[it.id]?.toDoubleOrNull() ?: 0.0) }
        app.bg { app.sync.procReceive(req, lines, q, condition, challan, supplier, note) }
        onClose()
    }) { Text(tr("Save")) } }, dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}
