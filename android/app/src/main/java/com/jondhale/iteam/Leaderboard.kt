package com.jondhale.iteam

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One company leaderboard (same rules as iPhone): task done within its deadline = 3, after it = 0, no deadline = 1; roster duty done = 1, stock requirement step = 1. */
data class LbRow(val id: String, val name: String, var tasks: Int = 0, var duties: Int = 0, var stock: Int = 0, var points: Int = 0)

fun companyLeaderboard(app: AppState, comp: Rec, monthOnly: Boolean): List<LbRow> {
    val store = app.store
    val att = store.attList().filter { it.s("companyID") == comp.id && !it.deleted }
    val map = linkedMapOf<String, LbRow>()
    att.filter { it.ak == "member" }.forEach { m ->
        val u = m.d.optString("userID")
        if (u.isNotEmpty()) map[u] = LbRow(u, listOf(m.d.optString("first"), m.d.optString("last")).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { store.name(u) })
    }
    val cal = java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
    val start = cal.timeInMillis
    val monthKey = java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.US).format(java.util.Date())
    att.filter { it.ak == "roster" && it.status == "done" }.forEach { d ->
        val r = map[d.d.optString("userID")] ?: return@forEach
        if (monthOnly && !d.s("day").startsWith(monthKey)) return@forEach
        r.duties++; r.points++
    }
    for (t in store.taskList()) {
        if (t.status != "done" || t.deleted) continue
        val doneAt = t.p.optDoubleOrNull("completedAt")?.let { SwiftDate.toMillis(it) } ?: t.updated
        val who = t.doneBy.mapValues { SwiftDate.toMillis(it.value) }.toMutableMap()
        t.p.optString("completedBy").takeIf { it.isNotEmpty() && !who.containsKey(it) }?.let { who[it] = doneAt }
        for ((u, at) in who) {
            val r = map[u] ?: continue
            if (monthOnly && at < start) continue
            r.tasks++; r.points += if (t.due == null) 1 else if (at <= t.due!!) 3 else 0   // after the deadline: no point (23 Dec 2026)
        }
    }
    store.buildList().filter { it.s("kind") == "req" && !it.deleted && it.companyID == comp.id }.forEach { q ->
        if (monthOnly && SwiftDate.toMillis(q.updated) < start) return@forEach
        for (k in listOf("r") + ReqFlow.stages.indices.map { "$it" }) { val r = map[q.f("a_$k")] ?: continue; r.stock++; r.points += ReqFlow.points }
    }
    return map.values.filter { it.points > 0 }.sortedByDescending { it.points }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardScreen(app: AppState, comp: Rec, onDone: () -> Unit) {
    var monthOnly by remember { mutableStateOf(true) }
    val rows = remember(app.tick, monthOnly) { companyLeaderboard(app, comp, monthOnly) }
    val ctx = LocalContext.current
    FullPage(onDone, look = "attendance") {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(topBar = {
                TopAppBar(title = { Text(tr("Leaderboard")) }, navigationIcon = { IconButton(onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }, actions = {
                    IconButton({
                        val text = "🏆 " + comp.d.optString("name") + " — " + tr(if (monthOnly) "This month" else "All time") + "\n" +
                            rows.take(10).mapIndexed { i, r -> "${i + 1}. ${r.name} — ${r.points} pts" }.joinToString("\n")
                        ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), null))
                    }) { Icon(Icons.Default.Share, "Share") }
                })
            }) { pad ->
                LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Row { listOf(true to "This month", false to "All time").forEach { (k, n) -> FilterChip(monthOnly == k, { monthOnly = k }, { Text(tr(n)) }, Modifier.padding(end = 6.dp)) } }
                        Text(tr("Task done within its deadline = 3 points, after the deadline = no point, no deadline = 1. Roster duty done = 1. Stock requirement step = 1. Only people on iTeam are listed."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (rows.isEmpty()) item { Text(tr("No points yet — finish a task or a duty to appear here."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    itemsIndexed(rows) { i, r ->
                        Card(shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (i < 3) listOf("🥇", "🥈", "🥉")[i] else "${i + 1}.", fontSize = 20.sp, modifier = Modifier.width(36.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(if (r.id == app.store.me) r.name + " (" + tr("you") + ")" else r.name, fontWeight = FontWeight.SemiBold)
                                    Text("${r.tasks} ${tr("tasks")} · ${r.duties} ${tr("duties")} · ${r.stock} ${tr("stock steps")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("${r.points}", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color(0xFFFF9500))
                            }
                        }
                    }
                }
            }
        }
    }
}
