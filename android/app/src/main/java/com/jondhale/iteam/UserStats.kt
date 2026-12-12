package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.util.Locale

/**
 * Owner-only user counts (12 Dec 2026), same as the iPhone Admin page: every account on iTeam's server, with
 * counts by phone, phone region and app version. The server keeps no email, age or nationality.
 * The row shows only for the owner: the first time Settings opens, the app asks the server once; anyone else gets "no".
 */
@Composable
fun OwnerStatsRow(app: AppState, open: () -> Unit) {
    if (!BuildConfig.RELAY) return
    var owner by remember { mutableStateOf(app.store.prefBool("owner.stats", false)) }
    LaunchedEffect(Unit) {
        // Asks at most once a day while the answer is "no" (signing in again with the owner's Google account turns it on).
        val last = app.store.pref("owner.stats.at", "0").toLongOrNull() ?: 0L
        if (owner || System.currentTimeMillis() - last < 86_400_000L) return@LaunchedEffect
        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { RelayCloud(app.store).adminStats() }.isSuccess }
        app.store.setPref("owner.stats.at", System.currentTimeMillis().toString()); app.store.setPref("owner.stats", ok); owner = ok
    }
    if (owner) Row1(Icons.Default.BarChart, "Users (owner)", "Android, iPhone, new, active, regions, versions") { open() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserStatsScreen(app: AppState, onBack: () -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        err = null
        data = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { RelayCloud(app.store).adminStats() }.onFailure { err = it.message }.getOrNull() }
    }
    fun pairs(o: JSONObject?, k: String): List<Pair<String, Int>> {
        val m = o?.optJSONObject(k) ?: return emptyList()
        return m.keys().asSequence().map { it to m.optInt(it) }.sortedByDescending { it.second }.toList()
    }
    fun country(c: String) = if (c == "?") tr("Not known yet") else Locale("", c).displayCountry.ifEmpty { c } + " ($c)"
    Scaffold(topBar = { PremiumTopBar(tr("Users"), onBack) }) { pad ->
        val d = data
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (d == null) { item { if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error) else CircularProgressIndicator() }; return@LazyColumn }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile(Modifier.weight(1f), "${d.optInt("android")}", tr("Android"), Color(0xFF10B981))
                    Tile(Modifier.weight(1f), "${d.optInt("ios")}", tr("iPhone on server"), Color(0xFF111827))
                    Tile(Modifier.weight(1f), "${d.optInt("total")}", tr("Total on server"), Color(0xFF6366F1))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile(Modifier.weight(1f), "${d.optInt("active7")}", tr("Active 7 days"), Color(0xFF0EA5E9))
                    Tile(Modifier.weight(1f), "${d.optInt("new7")}", tr("New 7 days"), Color(0xFFF59E0B))
                    Tile(Modifier.weight(1f), "${d.optInt("new30")}", tr("New 30 days"), Color(0xFFEC4899))
                }
            }
            item { Text(tr("iPhone users who only use iCloud are counted on the iPhone Admin page."), style = MaterialTheme.typography.labelSmall) }
            val days = pairs(d, "newByDay").sortedBy { it.first }
            if (days.isNotEmpty()) {
                item { Text(tr("New sign-ups, last 30 days"), fontWeight = FontWeight.Bold) }
                val top = days.maxOf { it.second }.coerceAtLeast(1)
                items(days, key = { "d" + it.first }) { (k, v) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(k.drop(5), style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(48.dp))
                        Box(Modifier.weight(1f)) { Box(Modifier.fillMaxWidth(v.toFloat() / top).height(12.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))) }
                        Text("$v", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(30.dp))
                    }
                }
            }
            item { Text(tr("Phone region"), fontWeight = FontWeight.Bold) }
            item { Text(tr("The region set on each phone. It is not nationality. People who haven't updated yet show as not known."), style = MaterialTheme.typography.labelSmall) }
            items(pairs(d, "byRegion"), key = { "r" + it.first }) { (k, v) -> Row { Text(country(k), Modifier.weight(1f)); Text("$v") } }
            val vers = pairs(d, "androidVersions")
            if (vers.isNotEmpty()) {
                item { Text(tr("Android app versions"), fontWeight = FontWeight.Bold) }
                items(vers, key = { "v" + it.first }) { (k, v) -> Row { Text(if (k == "?") tr("Not reported yet (older app)") else k, Modifier.weight(1f)); Text("$v") } }
            }
            item { Text(tr("People on the server"), fontWeight = FontWeight.Bold) }
            val users = d.optJSONArray("users")
            items((0 until (users?.length() ?: 0)).map { users!!.getJSONObject(it) }, key = { "u" + it.optString("id") }) { u ->
                Column {
                    Row { Text(u.optString("name"), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(when (u.optString("platform")) { "ios" -> "iPhone"; "android" -> "Android"; "both" -> "iPhone + Android"; else -> "—" }, style = MaterialTheme.typography.labelSmall) }
                    Text(listOf(tr("Joined") + " " + u.optString("joined").take(10), u.optString("region"), u.optString("ver")).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
            item { TextButton({ reload++ }) { Text(tr("Refresh")) } }
        }
    }
}

@Composable
private fun Tile(m: Modifier, value: String, label: String, c: Color) {
    Surface(m, shape = RoundedCornerShape(16.dp), color = c.copy(alpha = .12f)) {
        Column(Modifier.padding(12.dp)) { Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = c); Text(label, style = MaterialTheme.typography.labelSmall) }
    }
}
