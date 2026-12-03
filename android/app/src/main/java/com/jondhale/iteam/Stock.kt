package com.jondhale.iteam

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
    val items = all.filter { it.bkind == "material" && it.projectID == place?.id }.sortedBy { it.btitle }
    val low = items.filter { it.fnum("reorder") > 0 && app.sync.bStock(it) <= it.fnum("reorder") }
    val value = items.sumOf { maxOf(app.sync.bStock(it), 0.0) * it.fnum("rate") }
    var newStore by remember { mutableStateOf(false) }
    var newItem by remember { mutableStateOf(false) }
    Scaffold(topBar = { PremiumTopBar(tr("Stock Pro"), onBack) },
        floatingActionButton = { if (place != null) ExtendedFloatingActionButton(onClick = { newItem = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(tr("New item")) }) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
                    places.forEach { p -> FilterChip(p.id == place?.id, { placeID = p.id }, { Text((if (p.bkind == "store") "🏬 " else "🏗️ ") + p.btitle) }, Modifier.padding(end = 6.dp)) }
                    AssistChip({ newStore = true }, { Text(tr("+ New store")) })
                }
            }
            item { StatTiles("${items.size}" to "Items", "${low.size}" to "Low stock", money(value) to "Stock value") }
            if (place != null) item { ReqSection(app, place, open) }
            if (place == null) item { Empty(tr("Add a store (shop, warehouse, office) — or a Builder site — then add items and receive / issue stock.")) }
            if (low.isNotEmpty()) {
                item { SectionTitle(tr("Re-order now"), low.size) }
                items(low, key = { "low" + it.id }) { r -> StockRow(app, r) { open(Page.BuildRec(r.id)) } }
            }
            if (items.isNotEmpty()) {
                item { SectionTitle(tr("Items"), items.size) }
                items(items, key = { it.id }) { r -> StockRow(app, r) { open(Page.BuildRec(r.id)) } }
            }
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
    if (newItem && place != null) BuildEditor(app, "material", null, place.companyID, place.id, "") { newItem = false }
}

@Composable
private fun StockRow(app: AppState, r: Rec, onClick: () -> Unit) {
    val q = app.sync.bStock(r); val reorder = r.fnum("reorder")
    ListItem(modifier = Modifier.clickable(onClick = onClick), headlineContent = { Text(r.btitle, fontWeight = FontWeight.SemiBold) },
        supportingContent = { Text(listOf(r.f("category"), if (r.fnum("rate") > 0) money(r.fnum("rate")) + "/" + r.f("unit") else "").filter { it.isNotEmpty() }.joinToString(" · ")) },
        trailingContent = { Text("${fmtQty(q)} ${r.f("unit")}", fontWeight = FontWeight.Bold, color = if (reorder > 0 && q <= reorder) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) })
}
