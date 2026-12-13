package com.jondhale.iteam

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Crush 💗 (A29, 13 Dec 2026) — same as iPhone: secret hearts inside Rooms, 18+ only. The server keeps account IDs only;
 *  the room nickname and room are kept on this phone when the heart is sent. */
object Crush {
    var state by mutableStateOf<JSONObject?>(null)
    fun names(store: Store): JSONObject = runCatching { JSONObject(store.pref("crush.names").ifEmpty { "{}" }) }.getOrDefault(JSONObject())
    fun label(store: Store, id: String) = names(store).optString(id).ifEmpty { tr("Someone from Rooms") }
    fun adult() = state?.optBoolean("adult") == true
    fun hasHeart(id: String): Boolean { val a = state?.optJSONArray("sent") ?: return false; return (0 until a.length()).any { a.getJSONObject(it).optString("to") == id } }

    /** Network: call on a background thread. Celebrates a new match once. */
    fun call(store: Store, body: JSONObject? = null, ctx: android.content.Context? = null): JSONObject {
        val o = RelayCloud(store).crush(body)
        val seen = store.pref("crush.seen").split(",").filter { it.isNotEmpty() }.toMutableSet()
        val m = o.optJSONArray("matches")
        val first = state == null
        for (i in 0 until (m?.length() ?: 0)) {
            val id = m!!.getJSONObject(i).optString("user")
            if (seen.add(id) && !first) ctx?.let { c -> runCatching { Notify.simple(c, 7000 + (id.hashCode() and 0xfff), "💗 It's a match!", label(store, id) + " " + tr("picked you too.")) } }
        }
        store.setPref("crush.seen", seen.joinToString(","))
        state = o
        return o
    }
    fun heart(store: Store, id: String, nick: String, room: String, ctx: android.content.Context? = null) {
        val n = names(store); n.put(id, if (room.isEmpty()) nick else "$nick · $room"); store.setPref("crush.names", n.toString())
        call(store, JSONObject().put("to", id), ctx)
    }
}

@Composable
fun CrushScreen(app: AppState, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var err by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    fun run(body: JSONObject? = null) { scope.launch { err = null; runCatching { withContext(Dispatchers.IO) { Crush.call(app.store, body, ctx) } }.onFailure { err = it.message } } }
    LaunchedEffect(Unit) { run() }
    val st = Crush.state
    Scaffold(topBar = { PremiumTopBar("Crush 💗", onBack) }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            if (st != null && !Crush.adult()) item {
                Card(Modifier.fillMaxWidth().padding(top = 12.dp)) { Column(Modifier.padding(16.dp)) {
                    Text(tr("💗 Crush is for adults"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(tr("Send a secret heart to someone in a room. They only see that someone likes them — never who — unless they pick you too. Then you both see it, with the times."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) { Checkbox(confirm, { confirm = it }); Text(tr("I am 18 or older")) }
                    Button({ run(JSONObject().put("adult", true)) }, enabled = confirm) { Text(tr("Turn on Crush")) }
                } }
            }
            if (st != null && Crush.adult()) {
                val received = st.optInt("received")
                item {
                    Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("💗", fontSize = 44.sp)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(if (received == 0) tr("No secret hearts yet") else "$received " + tr(if (received == 1) "person has a crush on you" else "people have a crush on you"), fontWeight = FontWeight.Bold)
                            Text(tr("Pick someone too — if it's mutual, you'll both know."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item { SectionHeader(tr("Matches")) }
                val ms = st.optJSONArray("matches"); val ml = (0 until (ms?.length() ?: 0)).map { ms!!.getJSONObject(it) }
                if (ml.isEmpty()) item { Text(tr("No matches yet."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(ml, key = { "m" + it.optString("user") }) { m ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(12.dp)) {
                        Text("💞 " + Crush.label(app.store, m.optString("user")), fontWeight = FontWeight.Bold)
                        Text(tr("You picked them") + " " + dateText(m.optLong("mine")) + " " + time(m.optLong("mine")), fontSize = 12.sp)
                        Text(tr("They picked you") + " " + dateText(m.optLong("theirs")) + " " + time(m.optLong("theirs")), fontSize = 12.sp)
                    } }
                }
                val ss = st.optJSONArray("sent"); val sl = (0 until (ss?.length() ?: 0)).map { ss!!.getJSONObject(it) }
                item { SectionHeader(tr("My hearts") + " (${sl.size} " + tr("of") + " 20)") }
                if (sl.isEmpty()) item { Text(tr("Long-press someone's message in a room and tap “Secret heart”."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(sl, key = { "s" + it.optString("to") }) { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(Crush.label(app.store, s.optString("to"))); Text(dateText(s.optLong("at")), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        OutlinedButton({ run(JSONObject().put("to", s.optString("to")).put("remove", true)) }) { Text(tr("Withdraw")) }
                    }
                }
                item { Text(tr("Withdrawing leaves no trace. Nobody can see who you picked."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp)) }
            }
            err?.let { item { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) } }
            if (st == null && err == null) item { CircularProgressIndicator(Modifier.padding(24.dp)) }
        }
    }
}
