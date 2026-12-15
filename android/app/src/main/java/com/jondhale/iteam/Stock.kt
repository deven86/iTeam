package com.jondhale.iteam

import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp

/** 📦 Stock & Inventory — same data as iPhone and Builder: a store is a Builder record of kind "store", items are "material"
 *  records under a store or a site, stock comes from "move" entries (open an item to receive / issue). */
@Composable
fun StockHome(app: AppState, onBack: (() -> Unit)?, open: (Page) -> Unit) {
    val me = app.store.me
    val all = remember(app.tick) { app.store.buildList().filter { !it.deleted } }
    fun canSee(p: Rec) = p.ownerID == me || me in p.team || me in p.admins
    val places = all.filter { (it.bkind == "store" || it.bkind == "project") && canSee(it) }.sortedBy { it.btitle }
    var placeID by remember { mutableStateOf(places.firstOrNull()?.id ?: "") }
    val place = places.firstOrNull { it.id == placeID } ?: places.firstOrNull()
    // Items and fixed assets of this place. One the owner's phone wrote again for a delivered requirement is left out
    // where the first item of that name is here too. What is in the dead stock register is not live stock.
    val every = all.filter { (it.bkind == "material" || it.bkind == "asset") && it.projectID == place?.id }.let { list ->
        val firsts = list.filter { !it.id.startsWith(REQ_ITEM) }.map { it.btitle.lowercase() }.toSet()
        list.filter { !(it.id.startsWith(REQ_ITEM) && it.btitle.lowercase() in firsts) }
    }.sortedBy { it.btitle }
    val deadWhy = remember(app.tick, place?.id) { every.associate { it.id to app.sync.stockDeadWhy(it) } }
    val dead = every.filter { deadWhy[it.id] != null }
    val live = every.filter { deadWhy[it.id] == null }
    val items = live.filter { it.bkind == "material" }
    val assets = live.filter { it.bkind == "asset" }
    val canEdit = place != null && (app.sync.bIsAdmin(place) || me in place.team)
    var deadFor by remember { mutableStateOf<Rec?>(null) }
    var deadOpen by remember { mutableStateOf(false) }
    val low = remember(app.tick, place?.id) { items.filter { app.sync.stockRisk(it) != 0 }.sortedByDescending { app.sync.stockRisk(it) } }
    var reorder by remember { mutableStateOf<Rec?>(null) }
    val value = items.sumOf { maxOf(app.sync.bStock(it), 0.0) * it.fnum("rate") }
    var newStore by remember { mutableStateOf(false) }
    var newItem by remember { mutableStateOf(false) }
    val scanReq = androidx.activity.compose.rememberLauncherForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
        r.contents?.let { t -> scanPage(app, t)?.let(open) ?: run { app.toast = tr("Not found on this phone") } }
    }
    Scaffold(topBar = { PremiumTopBar(tr("Stock Pro"), onBack) {
            IconButton({ scanReq.launch(com.journeyapps.barcodescanner.ScanOptions().setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE).setPrompt(tr("Scan a requirement or item QR")).setBeepEnabled(false)) }) { Icon(androidx.compose.material.icons.Icons.Default.QrCodeScanner, tr("Scan")) }
            if (place != null) {
                val ctxQ = androidx.compose.ui.platform.LocalContext.current
                IconButton({ shareReqList(ctxQ, app, place, all.filter { it.bkind == "req" && it.projectID == place.id }) }) { Icon(androidx.compose.material.icons.Icons.Default.QrCode, tr("Requirements list (PDF with QR)")) }
            }
            // This store / site: items in stock and every entry (received, issued, returned, transferred, corrected).
            if (place != null) PdfButton("Stock Pro", tr("Stock") + " — " + place.btitle, qr = "iteam://open/stock") {
                fun fmtNum(v: Double) = if (v == Math.rint(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v)
                val moves = items.flatMap { m -> all.filter { it.bkind == "move" && it.parentID == m.id }.map { m to it } }.sortedByDescending { it.second.created }
                listOf(tr("Stock value") + ": " + money(value), "", "## " + tr("Items") + " (${items.size})") +
                    items.map { "• " + it.btitle + ": " + fmtNum(app.sync.bStock(it)) + " " + it.f("unit") + (if (app.sync.stockRisk(it) != 0) "  ⚠️ " + tr("low") else "") } +
                    listOf("", "## " + tr("Entries") + " (${moves.size})") +
                    moves.take(1500).map { (m, mv) -> dateText(mv.created) + "  ·  " + m.btitle + "  ·  " + mv.f("type") + "  " + fmtNum(mv.fnum("qty")) + " " + m.f("unit") +
                        "  ·  " + app.store.name(mv.owner) + (mv.f("note").let { if (it.isBlank()) "" else "  ·  $it" }) }
            }
        } },
        floatingActionButton = { if (place != null) ExtendedFloatingActionButton(onClick = { newItem = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(tr("New item")) }, modifier = Modifier.semantics { contentDescription = tr("New item") }) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item { ModuleGuides.Top(app, "stock", "Stock", listOf(Color(0xFFF7971E), Color(0xFFFF5E62)), Icons.Default.Inventory2, hasData = items.isNotEmpty()) }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
                    places.forEach { p -> FilterChip(p.id == place?.id, { placeID = p.id }, { Text((if (p.bkind == "store") "🏬 " else "🏗️ ") + p.btitle) }, Modifier.padding(end = 6.dp)) }
                    AssistChip({ newStore = true }, { Text(tr("+ New store")) })
                }
            }
            item { StatTiles("${items.size}" to "Items", "${low.size}" to "Finishing / finished", money(value) to "Stock value") }
            if (place == null) item { Empty(tr("Add a store (shop, warehouse, office) — or a Builder site — then add items and receive / issue stock.")) }
            if (low.isNotEmpty()) {
                item { SectionTitle(tr("Finishing or finished"), low.size) }
                items(low, key = { "low" + it.id }) { r ->
                    val finished = app.sync.stockRisk(r) == 2
                    val req = remember(app.tick, r.id) { app.sync.stockOpenReq(r) }
                    // Each warning in its own tinted card (red = finished, amber = finishing), with its actions inside.
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp).clip(RoundedCornerShape(20.dp))
                        .background((if (finished) MaterialTheme.colorScheme.error else Color(0xFFF57C00)).copy(alpha = 0.09f))
                        .clickable { open(Page.BuildRec(r.id)) }.padding(14.dp)) {
                        Text((if (finished) "⛔ " else "⚠️ ") + r.btitle + (if (r.f("always") == "Yes") "  · ALWAYS" else ""), fontWeight = FontWeight.SemiBold,
                            color = if (finished) MaterialTheme.colorScheme.error else Color(0xFFF57C00))
                        Text(app.sync.stockRiskText(r), style = MaterialTheme.typography.bodySmall)
                        if (req != null) Text("🔄 " + tr("Already raised") + ": ${req.f("code")} — ${req.status}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        else {
                            val overdue = remember(r.id) {
                                val seen = app.store.pref("stockSeen." + r.id).toLongOrNull()
                                if (seen == null) { app.store.setPref("stockSeen." + r.id, System.currentTimeMillis().toString()); false } else System.currentTimeMillis() - seen > 86_400_000L
                            }
                            if (overdue) {
                                Text("⏫ " + tr("Not ordered for over 24 hours — escalate to procurement or the owner"), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                val chat = place?.conv.orEmpty()
                                if (chat.isNotEmpty()) TextButton({
                                    val msg = "⏫ ${r.btitle} — ${app.sync.stockRiskText(r)} in ${place?.btitle.orEmpty()}. Not ordered for over 24 hours. Procurement / owner, please act."
                                    app.store.setPref("stockSnooze." + r.id, (System.currentTimeMillis() + 86_400_000L).toString())
                                    app.bg { app.sync.sendText(chat, msg) }; app.tick++
                                }) { Text(tr("Tell the team now")) }
                            }
                            Button({ reorder = r }, Modifier.padding(top = 4.dp)) { Text(tr(if (finished) "Finished — buy now?" else "Raise requirement")) }
                            OutlinedButton({ app.bg { app.sync.procRequisition(r) }; app.store.setPref("stockSnooze." + r.id, (System.currentTimeMillis() + 86_400_000L).toString()); app.tick++ }) {
                                Text(tr("Create requisition in Procurement"))
                            }
                            Row {
                                TextButton({ app.store.setPref("stockSnooze." + r.id, (System.currentTimeMillis() + 86_400_000L).toString()); app.tick++ }) { Text(tr("Remind tomorrow")) }
                                TextButton({ app.store.setPref("stockSnooze." + r.id, (System.currentTimeMillis() + 30 * 86_400_000L).toString()); app.tick++ }) { Text(tr("Not needed")) }
                            }
                        }
                    }
                }
                item { NoteCard(tr("Mark an item “Always in stock” and set its delivery time in the item. The warning comes early enough to re-order.")) }
            }
            if (items.isNotEmpty()) {
                item { SectionTitle(tr("Items"), items.size) }
                items(items, key = { it.id }) { r -> StockRow(app, r, onLong = if (canEdit) ({ deadFor = r }) else null) { open(Page.BuildRec(r.id)) } }
            }
            if (assets.isNotEmpty()) {
                item { SectionTitle(tr("Fixed assets"), assets.size) }
                items(assets, key = { it.id }) { r ->
                    ListItem(modifier = Modifier.clickable { open(Page.BuildRec(r.id)) },
                        leadingContent = { Icon(Icons.Default.Inventory2, null, tint = MaterialTheme.colorScheme.primary) },
                        trailingContent = { if (canEdit) TextButton({ deadFor = r }) { Text(tr("Dead stock…")) } },
                        headlineContent = { Text(r.btitle, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text(listOf(r.status, r.f("qty"), if (r.f("holder").isEmpty()) "" else tr("In custody of") + " " + r.f("holder")).filter { it.isNotEmpty() }.joinToString(" · ")) })
                }
            }
            if (place != null && (dead.isNotEmpty() || canEdit)) item {
                ListItem(modifier = Modifier.clickable { deadOpen = true }, leadingContent = { Icon(Icons.Default.Inventory2, null) },
                    headlineContent = { Text(tr("Dead stock register") + if (dead.isEmpty()) "" else " · ${dead.size}") },
                    supportingContent = { Text(tr("Items no longer in use, used up, lost or disposed")) })
            }
            // Requirements grow without end, so they sit at the bottom: newest first, more while scrolling.
            if (place != null) item(key = "reqs") { ReqSection(app, place, open) }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }
    if (newStore) {
        var name by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { newStore = false }, title = { Text(tr("New store")) },
            text = { OutlinedTextField(name, { name = it }, label = { Text(tr("Store / warehouse name")) }, singleLine = true) },
            confirmButton = { TextButton({
                val id = app.sync.bSave("store", null, "", "", "", "Active", BuildData.new(mapOf("name" to name.trim())))
                placeID = id; newStore = false
            }, enabled = name.isNotBlank()) { Text(tr("Save")) } },
            dismissButton = { TextButton({ newStore = false }) { Text(tr("Cancel")) } })
    }
    reorder?.let { m -> if (place != null) ReqRaiseDialog(app, place, prefill = m) { reorder = null } }
    deadFor?.let { r ->
        var reason by remember(r.id) { mutableStateOf(deadReasons[0]) }
        var note by remember(r.id) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { deadFor = null }, title = { Text(tr("Move to dead stock")) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(r.btitle, fontWeight = FontWeight.SemiBold)
                deadReasons.forEach { x -> Row(Modifier.fillMaxWidth().clickable { reason = x }, verticalAlignment = Alignment.CenterVertically) { RadioButton(reason == x, { reason = x }); Text(tr(x)) } }
                OutlinedTextField(note, { note = it }, label = { Text(tr("Note")) }, modifier = Modifier.fillMaxWidth())
                Text(tr("The item leaves this store's list and shows in the dead stock register, with your name and today's date. It can be brought back from there."), fontSize = 12.sp)
            }
        }, confirmButton = { TextButton({ val x = reason; val n = note; deadFor = null; app.bg { app.sync.stockSetDead(r, x, n) } }) { Text(tr("Move")) } },
            dismissButton = { TextButton({ deadFor = null }) { Text(tr("Cancel")) } })
    }
    if (deadOpen && place != null) {
        fun line(r: Rec) = listOf(deadWhy[r.id].orEmpty(), r.f("deadQty"), BuildData.date(r.f("deadOn"))?.let { dateText(it) }.orEmpty(), r.f("deadBy"), r.f("deadNote")).filter { it.isNotEmpty() }.joinToString(" · ")
        AlertDialog(onDismissRequest = { deadOpen = false }, title = { Text(tr("Dead stock register")) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (dead.isEmpty()) Text(tr("Nothing in the dead stock register."))
                dead.forEach { r ->
                    Column(Modifier.fillMaxWidth().clickable { deadOpen = false; open(Page.BuildRec(r.id)) }.padding(vertical = 6.dp)) {
                        Text(r.btitle, fontWeight = FontWeight.SemiBold)
                        Text(line(r), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (canEdit && r.f("dead") == "Yes") TextButton({ app.bg { app.sync.stockSetDead(r, null) } }) { Text(tr("Bring back")) }
                    }
                }
                Text(tr("Shown here: items moved to dead stock, items that were received and are now fully used up, and fixed assets marked Lost or Disposed."), fontSize = 12.sp)
                if (dead.isNotEmpty()) PdfButton("Stock Pro", tr("Dead stock register") + " — " + place.btitle) { dead.map { "• " + it.btitle + "  ·  " + line(it) } }
            }
        }, confirmButton = { TextButton({ deadOpen = false }) { Text(tr("Done")) } })
    }
    if (newItem && place != null) BuildEditor(app, "material", null, place.companyID, place.id, "") { newItem = false }
}

/** 13 Dec 2026 redesign: a card per item — coloured box icon, name, rate, the quantity big on the right and a level bar
 *  against the reorder point (green fine, orange about to finish, red finished), with the reason under it. */
@Composable
private fun StockRow(app: AppState, r: Rec, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val q = app.sync.bStock(r); val reorder = r.fnum("reorder")
    val risk = runCatching { app.sync.stockRisk(r) }.getOrDefault(0)
    val c = when (risk) { 2 -> Color(0xFFDC2626); 1 -> Color(0xFFEA580C); else -> Color(0xFF16A34A) }
    val why = runCatching { app.sync.stockRiskText(r) }.getOrDefault("")
    RowCard(onClick) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Inventory2, null, tint = c, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(r.btitle, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(listOf(r.f("category"), if (r.fnum("rate") > 0) money(r.fnum("rate")) + "/" + r.f("unit") else "").filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (reorder > 0) {
                val f = (q / (reorder * 3)).toFloat().coerceIn(0.03f, 1f)
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(50)).background(c))
                }
            }
            if (risk > 0 && why.isNotEmpty()) Text(why, style = MaterialTheme.typography.labelSmall, color = c, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
            if (r.f("holder").isNotEmpty()) Text(tr("In custody of") + " " + r.f("holder"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (onLong != null) Text(tr("Dead stock…"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { onLong() }.padding(top = 2.dp))
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 10.dp)) {
            Text(fmtQty(q), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = if (risk > 0) c else MaterialTheme.colorScheme.onSurface)
            Text(r.f("unit"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
