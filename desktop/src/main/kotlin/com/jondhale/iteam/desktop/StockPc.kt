package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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

/**
 * 📦 Stock Pro on the PC (20 Dec 2026) — the same stores, items and rules as the phones (StockCore.kt is shared):
 * stores and Construction sites, items with stock on hand, receive / issue entries, "finishing or finished" warnings,
 * requirements through the five stages (Procurement → Vendor & supply → Accounts → Delivery → Check & add to stock),
 * fixed assets and the dead stock register.
 */
@Composable
fun StockTab(onBack: () -> Unit) {
    val tick by Engine.tick
    val me = Engine.store.me
    val all = remember(tick) { Engine.store.buildList().filter { !it.deleted } }
    fun canSee(p: Rec) = p.ownerID == me || me in p.team || me in p.admins
    val places = all.filter { (it.bkind == "store" || it.bkind == "project") && canSee(it) }.sortedBy { it.btitle }
    var placeID by remember { mutableStateOf(Engine.store.pref("stock.place")) }
    val place = places.firstOrNull { it.id == placeID } ?: places.firstOrNull()
    // Items and fixed assets here. An item the owner's phone wrote again for a delivered requirement is left out where
    // the first item of that name is here too (same as the phones).
    val every = all.filter { (it.bkind == "material" || it.bkind == "asset") && it.projectID == place?.id }.let { list ->
        val firsts = list.filter { !it.id.startsWith(REQ_ITEM) }.map { it.btitle.lowercase() }.toSet()
        list.filter { !(it.id.startsWith(REQ_ITEM) && it.btitle.lowercase() in firsts) }
    }.sortedBy { it.btitle }
    val deadWhy = remember(tick, place?.id) { every.associate { it.id to runCatching { Engine.sync.stockDeadWhy(it) }.getOrNull() } }
    val dead = every.filter { deadWhy[it.id] != null }
    val live = every.filter { deadWhy[it.id] == null }
    val items = live.filter { it.bkind == "material" }
    val assets = live.filter { it.bkind == "asset" }
    val canEdit = place != null && (Engine.sync.bIsAdmin(place) || me in place.team)
    val risk = remember(tick, place?.id) { items.associate { it.id to runCatching { Engine.sync.stockRisk(it) }.getOrDefault(0) } }
    val low = items.filter { (risk[it.id] ?: 0) != 0 }.sortedByDescending { risk[it.id] ?: 0 }
    val reqs = all.filter { it.bkind == "req" && it.projectID == place?.id }.sortedByDescending { it.created }
    val open = reqs.filter { ReqFlow.isOpen(it) }
    val value = items.sumOf { maxOf(Engine.sync.bStock(it), 0.0) * it.fnum("rate") }

    var newStore by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf<Triple<String, Rec?, String>?>(null) }   // kind, record, preset parent
    var itemOpen by remember { mutableStateOf<String?>(null) }
    var raise by remember { mutableStateOf<Pair<Boolean, Rec?>?>(null) }            // (open, prefilled item)
    var act by remember { mutableStateOf<Rec?>(null) }
    var deadFor by remember { mutableStateOf<Rec?>(null) }
    var showDead by remember { mutableStateOf(false) }
    var showDone by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(320.dp).fillMaxHeight().background(Look.t.list).verticalScroll(rememberScrollState()).padding(18.dp)) {
            SoftBtn("‹ Modules") { onBack() }
            Title("Stock Pro")
            ButtonBar { Btn("+ New store") { newStore = true } }
            places.forEach { p ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(if (p.id == place?.id) Look.accTint else Look.t.card)
                    .androidxClick { placeID = p.id; Engine.store.setPref("stock.place", p.id) }.padding(10.dp)) {
                    Text((if (p.bkind == "store") "🏬 " else "🏗️ ") + p.btitle, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text((if (p.bkind == "store") "Store" else "Construction site") + " · ${all.count { it.bkind == "material" && it.projectID == p.id }} items", color = Look.soft, fontSize = 12.sp)
                }
            }
            if (places.isEmpty()) Text("Add a store (shop, warehouse, office) — or a Construction site — then add items and receive / issue stock.", color = Look.soft, fontSize = 13.sp)
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(22.dp)) {
            if (place == null) { Text("Pick a store on the left, or add one.", color = Look.soft); return@Column }
            Title(place.btitle)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Items", "${items.size}", Look.accText, Modifier.weight(1f), 0)
                StatTile("Finishing / finished", "${low.size}", Look.orange, Modifier.weight(1f), 40)
                StatTile("Open requirements", "${open.size}", Look.blue, Modifier.weight(1f), 80)
                StatTile("Stock value", inr(value), Look.green, Modifier.weight(1f), 120)
            }
            ButtonBar {
                if (canEdit) Btn("+ New item") { form = Triple("material", null, "") }
                SoftBtn("+ Raise requirement") { raise = true to null }
                SoftBtn("Stock PDF") { stockPdf(place, items, all) }
                SoftBtn("Dead stock register · ${dead.size}") { showDead = true }
            }
            if (low.isNotEmpty()) {
                Spacer(Modifier.height(8.dp)); CardTitle("Finishing or finished (${low.size})")
                low.forEach { r ->
                    val finished = risk[r.id] == 2
                    val c = if (finished) Color(0xFFDC2626) else Color(0xFFEA580C)
                    val req = remember(tick, r.id) { runCatching { Engine.sync.stockOpenReq(r) }.getOrNull() }
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(c.copy(alpha = 0.09f)).padding(14.dp)) {
                        Text((if (finished) "⛔ " else "⚠️ ") + r.btitle + if (r.f("always") == "Yes") "  · ALWAYS" else "", color = c, fontWeight = FontWeight.SemiBold)
                        Text(runCatching { Engine.sync.stockRiskText(r) }.getOrDefault(""), color = Look.ink, fontSize = 12.sp)
                        if (req != null) Text("🔄 Already raised: ${req.f("code")} — ${req.status}", color = Look.accText, fontSize = 12.sp)
                        else Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Btn(if (finished) "Finished — buy now?" else "Raise requirement") { raise = true to r }
                            Spacer(Modifier.width(8.dp))
                            SoftBtn("Remind tomorrow") { Engine.store.setPref("stockSnooze." + r.id, (System.currentTimeMillis() + 86_400_000L).toString()); Engine.tick.intValue++ }
                            Spacer(Modifier.width(6.dp))
                            SoftBtn("Not needed") { Engine.store.setPref("stockSnooze." + r.id, (System.currentTimeMillis() + 30 * 86_400_000L).toString()); Engine.tick.intValue++ }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp)); CardTitle("Items (${items.size})")
            if (items.isEmpty()) Text("No items yet. Add one, then receive stock into it.", color = Look.soft, fontSize = 13.sp)
            items.forEach { r -> StockItemRow(r, risk[r.id] ?: 0) { itemOpen = r.id } }
            if (assets.isNotEmpty()) {
                Spacer(Modifier.height(10.dp)); CardTitle("Fixed assets (${assets.size})")
                assets.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).androidxClick { form = Triple("asset", r, "") }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.btitle, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(listOf(r.status, r.f("qty"), if (r.f("holder").isEmpty()) "" else "In custody of " + r.f("holder")).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp)
                        }
                        if (canEdit) SoftBtn("Dead stock…") { deadFor = r }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardTitle("Requirements · ${open.size} open"); Spacer(Modifier.weight(1f))
                val done = reqs.size - open.size
                if (done > 0) SoftBtn(if (showDone) "Hide finished" else "Show finished · $done") { showDone = !showDone }
            }
            if (reqs.isEmpty()) Text("No requirements yet. Raise one when something is needed; it goes Procurement → Vendor & supply → Accounts → Delivery → Check & add to stock.", color = Look.soft, fontSize = 13.sp)
            (open + if (showDone) reqs.filter { !ReqFlow.isOpen(it) }.take(40) else emptyList()).forEach { r -> ReqRowPc(r) { act = r } }
        }
    }

    if (newStore) {
        var name by remember { mutableStateOf("") }
        Sheet("New store", { newStore = false }, 460) {
            Field(name, { name = it }, "", Modifier.fillMaxWidth(), label = "Store / warehouse name")
            ButtonBar { SoftBtn("Cancel") { newStore = false }
                Btn("Save", enabled = name.isNotBlank()) { val n = name.trim(); bg { val id = Engine.sync.bSave("store", null, "", "", "", "Active", BuildData.new(mapOf("name" to n))); placeID = id; Engine.store.setPref("stock.place", id) }; newStore = false } }
        }
    }
    form?.let { (k, r, parent) -> if (place != null) BuildForm(BuildKinds.of(k), r, place.companyID, place.id, all, parent) { form = null } }
    itemOpen?.let { id -> all.firstOrNull { it.id == id }?.let { r ->
        StockItemSheet(r, all, canEdit, { itemOpen = null }, { form = it }, { raise = true to r; itemOpen = null }, { deadFor = r; itemOpen = null })
    } ?: run { itemOpen = null } }
    raise?.let { (_, prefill) -> if (place != null) RaiseReqSheet(place, items, prefill) { raise = null } }
    act?.let { r -> ReqActSheet(r) { act = null } }
    deadFor?.let { r ->
        var reason by remember(r.id) { mutableStateOf(deadReasons[0]) }
        var note by remember(r.id) { mutableStateOf("") }
        Sheet("Move to dead stock — ${r.btitle}", { deadFor = null }, 520) {
            Choice(deadReasons.map { it to it }, reason) { reason = it }
            Field(note, { note = it }, "", Modifier.fillMaxWidth(), label = "Note")
            Text("The item leaves this store's list and shows in the dead stock register, with your name and today's date. It can be brought back from there.", color = Look.soft, fontSize = 12.sp)
            ButtonBar { SoftBtn("Cancel") { deadFor = null }; Btn("Move") { val x = reason; val n = note; deadFor = null; bg { Engine.sync.stockSetDead(r, x, n) } } }
        }
    }
    if (showDead && place != null) {
        fun line(r: Rec) = listOf(deadWhy[r.id].orEmpty(), r.f("deadQty"), BuildData.date(r.f("deadOn"))?.let { dateText(it) }.orEmpty(), r.f("deadBy"), r.f("deadNote")).filter { it.isNotEmpty() }.joinToString(" · ")
        Sheet("Dead stock register — ${place.btitle}", { showDead = false }, 640) {
            if (dead.isEmpty()) Text("Nothing in the dead stock register.", color = Look.soft)
            dead.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(r.btitle, color = Look.ink, fontWeight = FontWeight.SemiBold); Text(line(r), color = Look.soft, fontSize = 12.sp) }
                    if (canEdit && r.f("dead") == "Yes") SoftBtn("Bring back") { bg { Engine.sync.stockSetDead(r, null) } }
                }
            }
            Text("Shown here: items moved to dead stock, items that were received and are now fully used up, and fixed assets marked Lost or Disposed.", color = Look.soft, fontSize = 12.sp)
            ButtonBar {
                if (dead.isNotEmpty()) SoftBtn("PDF") { bg { PdfMaker.make("Stock Pro", "Dead stock register — ${place.btitle}", dead.map { "• " + it.btitle + "  ·  " + line(it) }, color = java.awt.Color(0xF7, 0x97, 0x1E), company = place.companyID.ifEmpty { null }) } }
                Btn("Done") { showDead = false }
            }
        }
    }
}

/** One item: stock on hand big on the right, a level bar against the reorder point, and why it is low. */
@Composable
private fun StockItemRow(r: Rec, risk: Int, onClick: () -> Unit) {
    val q = Engine.sync.bStock(r); val reorder = r.fnum("reorder")
    val c = when (risk) { 2 -> Color(0xFFDC2626); 1 -> Color(0xFFEA580C); else -> Color(0xFF16A34A) }
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp)).background(Look.t.card).androidxClick(onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(c.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Text("📦", fontSize = 16.sp) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(r.btitle, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(r.f("category"), if (r.fnum("rate") > 0) inr(r.fnum("rate")) + "/" + r.f("unit") else "", if (r.f("holder").isEmpty()) "" else "In custody of " + r.f("holder"))
                .filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 11.sp, maxLines = 1)
            if (reorder > 0) Box(Modifier.padding(top = 5.dp).fillMaxWidth(0.6f).height(5.dp).clip(RoundedCornerShape(50)).background(Look.line)) {
                Box(Modifier.fillMaxWidth((q / (reorder * 3)).toFloat().coerceIn(0.03f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(c))
            }
            if (risk > 0) Text(runCatching { Engine.sync.stockRiskText(r) }.getOrDefault(""), color = c, fontSize = 11.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(fmtQty(q), color = if (risk > 0) c else Look.ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(r.f("unit"), color = Look.soft, fontSize = 11.sp)
        }
    }
}

/** An item: its stock, every entry (received, issued, returned, transferred, corrected) and what can be done with it. */
@Composable
private fun StockItemSheet(r: Rec, all: List<Rec>, canEdit: Boolean, onClose: () -> Unit, openForm: (Triple<String, Rec?, String>) -> Unit, raise: () -> Unit, dead: () -> Unit) {
    val moves = all.filter { it.bkind == "move" && it.s("parentID") == r.id }.sortedByDescending { it.created }
    Sheet(r.btitle, onClose, 720) {
        Text("In stock: ${fmtQty(Engine.sync.bStock(r))} ${r.f("unit")}", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        runCatching { Engine.sync.stockRiskText(r) }.getOrDefault("").takeIf { it.isNotEmpty() }?.let { Text(it, color = Look.orangeText, fontSize = 12.sp) }
        Text(listOf(if (r.fnum("reorder") > 0) "Reorder at ${fmtQty(r.fnum("reorder"))}" else "", if (r.fnum("lead") > 0) "Delivery ${fmtQty(r.fnum("lead"))} days" else "",
            if (r.f("always") == "Yes") "Always in stock" else "").filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp)
        ButtonBar {
            if (canEdit) Btn("+ Entry (receive / issue)") { openForm(Triple("move", null, r.id)); onClose() }
            SoftBtn("Raise requirement") { raise() }
            if (canEdit) SoftBtn("Edit item") { openForm(Triple("material", r, "")); onClose() }
            if (canEdit) SoftBtn("Dead stock…") { dead() }
        }
        CardTitle("Entries (${moves.size})")
        if (moves.isEmpty()) Text("No entries yet. Receive stock to start.", color = Look.soft, fontSize = 13.sp)
        moves.take(200).forEach { mv ->
            val out = mv.f("type") !in listOf("Received", "Returned", "Count correction")
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp)).background(Look.t.card).androidxClick { openForm(Triple("move", mv, r.id)); onClose() }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${mv.f("type").ifEmpty { "Entry" }} · ${fmtQty(mv.fnum("qty"))} ${r.f("unit")}", color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(listOf(dateText(BuildData.date(mv.f("date")) ?: mv.created), Engine.store.name(mv.owner), mv.f("party"), mv.f("note")).filter { it.isNotEmpty() }.joinToString(" · "),
                        color = Look.soft, fontSize = 11.sp, maxLines = 1)
                }
                Text(if (out) "−" else "+", color = if (out) Look.orangeText else Look.green, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        }
    }
}

/** A requirement with its five-stage tracker; "Act" moves it to the next stage when it is this person's turn. */
@Composable
private fun ReqRowPc(r: Rec, onAct: () -> Unit) {
    val i = ReqFlow.index(r.status)
    val canAct = runCatching { Engine.sync.reqCanAct(r) }.getOrDefault(false)
    val owner = runCatching { Engine.sync.reqOwner(r) }.getOrDefault("")
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Look.t.card).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${r.f("code")} · ${r.btitle} · ${r.f("qty")} ${r.f("unit")}", color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(listOf(r.f("priority"), "Raised by ${r.f("an_r").ifEmpty { Engine.store.name(r.owner) }}",
                    if (ReqFlow.isOpen(r)) (reqPartLabel(r)?.let { "$it · " } ?: "") + "waiting ${ReqFlow.waitingDays(r)} d at ${r.status}" + (if (owner.isNotEmpty()) " (${Engine.store.name(owner)})" else "") else r.status)
                    .filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 11.sp)
            }
            if (canAct) Btn(ReqFlow.actions.getOrElse(i) { "Act" }) { onAct() }
            if (ReqFlow.isOpen(r)) { Spacer(Modifier.width(6.dp)); SoftBtn("🔔 Follow up") { bg { Engine.sync.reqFollowUp(r) }; Toast.show("Follow-up sent in the store's chat") } }
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ReqFlow.stages.forEachIndexed { n, st ->
                val done = n < i || r.status == ReqFlow.done
                val cur = n == i && ReqFlow.isOpen(r)
                Box(Modifier.size(if (cur) 12.dp else 9.dp).clip(CircleShape).background(if (done) Look.green else if (cur) Look.acc else Look.line))
                Text(" " + st, color = if (cur) Look.ink else Look.soft, fontSize = 10.sp, fontWeight = if (cur) FontWeight.SemiBold else FontWeight.Normal)
                if (n < ReqFlow.stages.size - 1) Box(Modifier.padding(horizontal = 6.dp).width(18.dp).height(2.dp).background(if (done) Look.green else Look.line))
            }
        }
    }
}

/** Raise a requirement for this store: an item from the list (or a new one), quantity, priority and notes. */
@Composable
private fun RaiseReqSheet(place: Rec, items: List<Rec>, prefill: Rec?, onClose: () -> Unit) {
    val usual = prefill?.let { if (it.fnum("usual") > 0) it.fnum("usual") else it.fnum("reorder") * 2 } ?: 0.0
    var itemID by remember { mutableStateOf(prefill?.id.orEmpty()) }
    var name by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(prefill?.f("unit").orEmpty()) }
    var qty by remember { mutableStateOf(if (usual > 0) fmtQty(usual) else "") }
    var priority by remember { mutableStateOf(if (prefill != null && runCatching { Engine.sync.stockRisk(prefill) }.getOrDefault(0) == 2) "Urgent" else "Normal") }
    var notes by remember { mutableStateOf("") }
    Sheet("Raise requirement — ${place.btitle}", onClose, 640) {
        Text("From the stock list", color = Look.soft, fontSize = 12.sp)
        Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
            Choice(listOf("" to "New item") + items.map { it.id to it.btitle }, itemID) { itemID = it; items.firstOrNull { m -> m.id == it }?.let { m -> unit = m.f("unit") } }
        }
        if (itemID.isEmpty()) {
            Field(name, { name = it }, "", Modifier.fillMaxWidth(), label = "Item name")
            Text("Unit", color = Look.soft, fontSize = 12.sp)
            Column(Modifier.heightIn(max = 100.dp).verticalScroll(rememberScrollState())) {
                Choice((listOf("") + BuildCatalog.units).map { it to it.ifEmpty { "No unit" } }, unit) { unit = it }
            }
        }
        Field(qty, { qty = it.filter { c -> c.isDigit() || c == '.' } }, "", Modifier.fillMaxWidth(), label = "Quantity needed")
        Choice(listOf("Normal", "Urgent", "Critical").map { it to it }, priority) { priority = it }
        Field(notes, { notes = it }, "", Modifier.fillMaxWidth(), label = "Notes (size, brand, spec…)")
        Text("It goes to Procurement first, then Vendor & supply, Accounts, Delivery, and the stockist's check adds it to stock.", color = Look.soft, fontSize = 12.sp)
        ButtonBar {
            SoftBtn("Cancel") { onClose() }
            Btn("Raise", enabled = qty.isNotBlank() && (itemID.isNotEmpty() || name.isNotBlank())) {
                val d = BuildData.new(mapOf("name" to name.trim(), "unit" to (if (unit.trim().toDoubleOrNull() != null) "" else unit), "qty" to qty, "priority" to priority, "notes" to notes.trim(),
                    "needBy" to BuildData.dateString(System.currentTimeMillis() + 7 * 86_400_000L)))
                val it0 = items.firstOrNull { it.id == itemID }
                bg { Engine.sync.reqRaise(place, it0, d); Toast.show("Requirement raised") }
                onClose()
            }
        }
    }
}

/** The next stage's form (same fields as the phones): PO, vendor and rate, payment, delivery, then the stockist's check. */
@Composable
private fun ReqActSheet(r: Rec, onClose: () -> Unit) {
    val i = ReqFlow.index(r.status)
    val d = remember { JSONObject(r.d.toString()) }
    val already = if (reqIsPart(r)) r.fnum("recvQty") else 0.0
    var moreToCome by remember { mutableStateOf(true) }
    val fields = when (i) {
        0 -> listOf("po" to "PO / indent number (optional)", "pnote" to "Note")
        1 -> listOf("vendor" to "Vendor / supplier", "rate" to "Rate per ${r.f("unit")}", "eta" to "Expected delivery (days)")
        2 -> listOf("amount" to "Amount paid", "mode" to "Mode (Bank, Cash, UPI, Cheque…)", "ref" to "Reference / cheque no.")
        3 -> listOf("challan" to "Challan / invoice no.", "vehicle" to "Vehicle / courier")
        else -> listOf("recvQty" to (if (already > 0) "Quantity received now" else "Quantity received in good condition"), "recvNote" to "Remarks (short, damaged…)")
    }
    if (i == 2 && d.fget("amount").isEmpty() && r.fnum("rate") > 0) d.fset("amount", (r.fnum("rate") * r.fnum("qty")).toString())
    // 22 Dec 2026: the box holds what came THIS time; the total so far is added when it is saved.
    if (i == 4) d.fset("recvQty", plainQty(maxOf(0.0, r.fnum("qty") - already)))
    val values = remember { mutableStateMapOf<String, String>().apply { fields.forEach { put(it.first, d.fget(it.first)) } } }
    var asAsset by remember { mutableStateOf(d.fget("asAsset") == "Yes") }
    Sheet("${r.status} — ${r.f("code")}", onClose, 560) {
        Text("${r.btitle} · ${r.f("qty")} ${r.f("unit")}", color = Look.ink, fontWeight = FontWeight.SemiBold)
        fields.forEach { (k, label) -> Field(values[k] ?: "", { values[k] = it }, "", Modifier.fillMaxWidth(), label = label) }
        if (i == 2) Text("This payment is added to the company's Finance book as a purchase.", color = Look.soft, fontSize = 12.sp)
        if (i == 4) {
            if (already > 0) Text("Ordered ${r.f("qty")} ${r.f("unit")} · received so far ${r.f("recvQty")}", color = Look.ink, fontSize = 13.sp)
            if (already + num(values["recvQty"] ?: "") < r.fnum("qty"))
                Choice(listOf(true to "More is still to come (partly delivered)", false to "This is all — close the requirement"), moreToCome) { moreToCome = it }
            Choice(listOf(false to "Add to stock", true to "This is a fixed asset"), asAsset) { asAsset = it }
            Text(if (asAsset) "It is added to this store's fixed assets, in your custody. It is not counted as stock to issue."
                else "The received quantity is added to this store's stock, in your custody.", color = Look.soft, fontSize = 12.sp)
        }
        ButtonBar {
            SoftBtn("Cancel") { onClose() }
            Btn(ReqFlow.actions.getOrElse(i) { "Done" }) {
                values.forEach { (k, v) -> d.fset(k, v.trim()) }
                if (i == 4) d.fset("asAsset", if (asAsset) "Yes" else "")
                if (i == 1 && num(d.fget("rate")) > 0 && d.fget("amount").isEmpty()) d.fset("amount", (num(d.fget("rate")) * r.fnum("qty")).toString())
                if (i == 4) {
                    val now = d.fget("recvQty"); val total = already + num(now)
                    d.fset("recvQty", plainQty(total))
                    if (total < r.fnum("qty") && moreToCome) { bg { Engine.sync.reqPartReceive(r, d, now); Toast.show("Partly delivered: ${plainQty(total)} of ${r.f("qty")}") }; onClose(); return@Btn }
                    d.fset("part", "")
                }
                bg { Engine.sync.reqAdvance(r, d); Toast.show("Moved on: ${ReqFlow.stages.getOrElse(i + 1) { ReqFlow.done }}") }
                onClose()
            }
        }
    }
}

/** Items in stock and every entry, as a branded PDF (same content as the phones' Stock PDF). */
private fun stockPdf(place: Rec, items: List<Rec>, all: List<Rec>) = bg {
    val moves = items.flatMap { m -> all.filter { it.bkind == "move" && it.s("parentID") == m.id }.map { m to it } }.sortedByDescending { it.second.created }
    val value = items.sumOf { maxOf(Engine.sync.bStock(it), 0.0) * it.fnum("rate") }
    PdfMaker.make("Stock Pro", "Stock — ${place.btitle}", color = java.awt.Color(0xF7, 0x97, 0x1E), company = place.companyID.ifEmpty { null }, qr = "iteam://open/stock", lines = listOf("Stock value: " + inr(value), "", "## Items (${items.size})") +
        items.map { "• " + it.btitle + ": " + fmtQty(Engine.sync.bStock(it)) + " " + it.f("unit") + (if (runCatching { Engine.sync.stockRisk(it) }.getOrDefault(0) != 0) "  ⚠️ low" else "") } +
        listOf("", "## Entries (${moves.size})") +
        moves.take(1500).map { (m, mv) -> dateText(mv.created) + "  ·  " + m.btitle + "  ·  " + mv.f("type") + "  " + fmtQty(mv.fnum("qty")) + " " + m.f("unit") + "  ·  " + Engine.store.name(mv.owner) +
            (mv.f("note").let { if (it.isBlank()) "" else "  ·  $it" }) })
}
