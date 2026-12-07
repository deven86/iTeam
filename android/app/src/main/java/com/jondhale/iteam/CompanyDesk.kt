package com.jondhale.iteam

import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/**
 * 🛎️ Company desk — same as the iPhone's CompanyDesk.swift. A company phone/tablet that outsiders chat with:
 * auto-welcome with the company profile, auto-answers, away message, and an informant line in the admin group.
 * (Android has no message requests: chats from new people already open directly, so "auto-accept" is built in.)
 */
object CompanyDesk {
    private fun cfg(store: Store): JSONObject = runCatching { JSONObject(store.pref("desk.settings", "{}")) }.getOrDefault(JSONObject())
    fun get(store: Store) = cfg(store)
    fun put(store: Store, o: JSONObject) = store.setPref("desk.settings", o.toString())
    fun on(store: Store) = cfg(store).optBoolean("on")
    const val defWelcome = "Welcome! 🙏 Thank you for contacting us. Our team will reply soon. Type “menu” to see quick answers."
    const val defAway = "We're closed right now. We'll reply when the office opens."

    fun hash(pin: String): String = java.security.MessageDigest.getInstance("SHA-256").digest(("desk:$pin").toByteArray()).joinToString("") { "%02x".format(it) }
    fun time(m: Int) = "%d:%02d".format(m / 60, m % 60)

    private fun last(store: Store, k: String): Long = runCatching { JSONObject(store.pref("desk.seen", "{}")).optLong(k, 0) }.getOrDefault(0)
    private fun mark(store: Store, k: String) {
        val o = runCatching { JSONObject(store.pref("desk.seen", "{}")) }.getOrDefault(JSONObject())
        o.put(k, System.currentTimeMillis()); store.setPref("desk.seen", o.toString())
    }

    fun company(store: Store): JSONObject? = cfg(store).optString("company").takeIf { it.isNotEmpty() }?.let { store.attRec(it)?.d }
    fun companyName(store: Store) = company(store)?.optString("name")?.ifEmpty { null } ?: store.myName

    fun openNow(c: JSONObject): Boolean {
        if (!c.optBoolean("hoursOn")) return true
        val cal = java.util.Calendar.getInstance()
        val m = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        val days = c.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: listOf(2, 3, 4, 5, 6, 7)
        return cal.get(java.util.Calendar.DAY_OF_WEEK) in days && m >= c.optInt("open", 570) && m < c.optInt("close", 1110)
    }

    fun faqs(c: JSONObject): List<Pair<List<String>, String>> = c.optJSONArray("faqs")?.let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { f -> f.optString("keywords").lowercase().split(",").map { it.trim() }.filter { it.isNotEmpty() } to f.optString("answer") }
    } ?: emptyList()

    fun profileText(store: Store): String {
        val c = cfg(store); val co = company(store)
        val l = mutableListOf("🏢 " + companyName(store))
        listOf("about" to "", "address" to "📍 ", "phone" to "📞 ", "email" to "✉️ ", "website" to "🌐 ").forEach { (k, e) -> c.optString(k).takeIf { it.isNotBlank() }?.let { l += e + it } }
        if (c.optBoolean("hoursOn")) {
            val names = java.text.DateFormatSymbols().shortWeekdays
            val days = c.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: listOf(2, 3, 4, 5, 6, 7)
            l += "🕘 " + days.sorted().joinToString(", ") { names[it] } + " · ${time(c.optInt("open", 570))}–${time(c.optInt("close", 1110))}"
        }
        co?.optJSONArray("roles")?.let { a -> if (a.length() > 0) l += "👥 " + (0 until minOf(a.length(), 8)).map { a.getJSONObject(it) }.joinToString("\n") { r ->
            r.optString("title") + (r.optString("name").takeIf { it.isNotEmpty() }?.let { " — $it" } ?: "") + (r.optString("phone").takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: "") } }
        return l.joinToString("\n")
    }

    fun menu(c: JSONObject): String = faqs(c).mapNotNull { it.first.firstOrNull() }.let { if (it.isEmpty()) "" else "📋 Ask me about:\n" + it.joinToString("\n") { w -> "• $w" } }

    /** After a message from someone else is saved (runs off the sync thread). */
    fun incoming(sync: Sync, convID: String, from: String, text: String, at: Long) {
        val store = sync.store
        val c = cfg(store)
        if (!c.optBoolean("on") || from == store.me || !convID.startsWith("d_") || at < System.currentTimeMillis() - 15 * 60_000) return
        val co = company(store)
        if (co != null && (co.optString("ownerID") == from || (co.optJSONArray("admins")?.let { a -> (0 until a.length()).any { a.optString(it) == from } } == true))) return
        val lower = text.lowercase().trim()
        val replies = mutableListOf<String>()
        val welcome = c.optString("welcome").ifBlank { defWelcome }
        var isNew = false
        if (last(store, "welcome.$from") == 0L) {
            mark(store, "welcome.$from"); isNew = true
            replies += welcome; replies += profileText(store); menu(c).takeIf { it.isNotEmpty() }?.let { replies += it }
        } else if (lower.trim('!', '.', '?', ' ') in listOf("menu", "help", "hi", "hello", "options")) menu(c).takeIf { it.isNotEmpty() }?.let { replies += it }
        if (!openNow(c) && System.currentTimeMillis() - last(store, "away.$from") > 6 * 3600_000) { mark(store, "away.$from"); replies += c.optString("away").ifBlank { defAway } }
        faqs(c).forEachIndexed { i, (words, answer) ->
            if (answer.isNotBlank() && words.any { lower.contains(it) } && System.currentTimeMillis() - last(store, "faq.$i.$from") > 10 * 60_000) { mark(store, "faq.$i.$from"); replies += answer }
        }
        replies.filter { it.isNotBlank() }.forEach { runCatching { sync.sendText(convID, "🤖 $it") } }
        if (c.optBoolean("informant", true)) co?.optString("adminConvID")?.takeIf { it.isNotEmpty() && store.convs.containsKey(it) }?.let { g ->
            runCatching { sync.sendText(g, "🛎️ Desk · ${store.name(from)}${if (isNew) " (new)" else ""}: ${text.take(300)}") }
        }
    }
}

@Composable
fun CompanyDeskScreen(app: AppState, onBack: () -> Unit, openDesk: () -> Unit) {
    var c by remember { mutableStateOf(CompanyDesk.get(app.store)) }
    fun set(k: String, v: Any) { c = JSONObject(c.toString()).put(k, v); CompanyDesk.put(app.store, c) }
    val companies = remember(app.tick) {
        app.store.attList().filter { it.s("kind") == "company" && !it.deleted }.filter { r ->
            r.d.optString("ownerID") == app.store.me || r.d.optJSONArray("admins")?.let { a -> (0 until a.length()).any { a.optString(it) == app.store.me } } == true
        }
    }
    var pin by remember { mutableStateOf("") }
    Scaffold(topBar = { PremiumTopBar(tr("Company desk"), onBack) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Use a company phone or tablet on the counter. Vendors, clients and visitors scan its QR code and chat with your company. Settings stay on this device."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) { Text(tr("Company desk on this device"), Modifier.weight(1f)); Switch(c.optBoolean("on"), { set("on", it) }) }
            Text(tr("Company"), fontWeight = FontWeight.Bold)
            if (companies.isEmpty()) Text(tr("Create your company in Attendance first."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                companies.forEach { r -> FilterChip(c.optString("company") == r.id, { set("company", r.id) }, { Text(r.d.optString("name")) }) }
            }
            if (c.optBoolean("on") && c.optString("company").isNotEmpty())
                Button(openDesk, Modifier.fillMaxWidth()) { Text("🛎️ " + tr("Start the desk screen (kiosk)")) }
            Row(verticalAlignment = Alignment.CenterVertically) { Text(tr("Tell the admin group about every message (informant)"), Modifier.weight(1f)); Switch(c.optBoolean("informant", true), { set("informant", it) }) }
            OutlinedTextField(c.optString("welcome").ifEmpty { CompanyDesk.defWelcome }, { set("welcome", it) }, Modifier.fillMaxWidth(), label = { Text(tr("Welcome message")) })
            Text(tr("Company profile"), fontWeight = FontWeight.Bold)
            listOf("about" to "About the company", "address" to "Address", "phone" to "Phone", "email" to "Email", "website" to "Website").forEach { (k, l) ->
                OutlinedTextField(c.optString(k), { set(k, it) }, Modifier.fillMaxWidth(), label = { Text(tr(l)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Text(tr("Use office hours"), Modifier.weight(1f)); Switch(c.optBoolean("hoursOn"), { set("hoursOn", it) }) }
            if (c.optBoolean("hoursOn")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Opens") + " " + CompanyDesk.time(c.optInt("open", 570)), Modifier.weight(1f))
                    TextButton({ set("open", (c.optInt("open", 570) - 30).coerceAtLeast(0)) }) { Text("−") }; TextButton({ set("open", (c.optInt("open", 570) + 30).coerceAtMost(1410)) }) { Text("+") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Closes") + " " + CompanyDesk.time(c.optInt("close", 1110)), Modifier.weight(1f))
                    TextButton({ set("close", (c.optInt("close", 1110) - 30).coerceAtLeast(30)) }) { Text("−") }; TextButton({ set("close", (c.optInt("close", 1110) + 30).coerceAtMost(1440)) }) { Text("+") }
                }
                val days = c.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: listOf(2, 3, 4, 5, 6, 7)
                val names = java.text.DateFormatSymbols().shortWeekdays
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..7).forEach { d -> FilterChip(d in days, { set("days", JSONArray(if (d in days) days - d else days + d)) }, { Text(names[d].take(2)) }) }
                }
                OutlinedTextField(c.optString("away").ifEmpty { CompanyDesk.defAway }, { set("away", it) }, Modifier.fillMaxWidth(), label = { Text(tr("Away message")) })
            }
            Text(tr("Auto-answers (bot)"), fontWeight = FontWeight.Bold)
            Text(tr("When a message has one of the words, the answer is sent at once. “menu” lists the topics."), style = MaterialTheme.typography.bodySmall)
            val faqs = c.optJSONArray("faqs") ?: JSONArray()
            (0 until faqs.length()).forEach { i ->
                val f = faqs.getJSONObject(i)
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(10.dp)) {
                        OutlinedTextField(f.optString("keywords"), { v -> set("faqs", JSONArray(faqs.toString()).also { it.getJSONObject(i).put("keywords", v) }) }, Modifier.fillMaxWidth(),
                            label = { Text(tr("Words (e.g. price, rate, cost)")) })
                        OutlinedTextField(f.optString("answer"), { v -> set("faqs", JSONArray(faqs.toString()).also { it.getJSONObject(i).put("answer", v) }) }, Modifier.fillMaxWidth(),
                            label = { Text(tr("Answer")) })
                        TextButton({ set("faqs", JSONArray(faqs.toString()).also { it.remove(i) }) }) { Text(tr("Remove"), color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            OutlinedButton({ set("faqs", JSONArray(faqs.toString()).put(JSONObject().put("keywords", "").put("answer", ""))) }) { Text("+ " + tr("Add an auto-answer")) }
            Text(tr("Leaving the desk screen"), fontWeight = FontWeight.Bold)
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, Modifier.fillMaxWidth(), label = { Text(tr(if (c.optString("pinHash").isEmpty()) "Set a 4-digit PIN" else "PIN is set — type a new one to change")) },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            Button({ set("pinHash", CompanyDesk.hash(pin)); pin = "" }, enabled = pin.length >= 4) { Text(tr("Save PIN")) }
            Text(tr("The PIN is asked before leaving the desk screen. For a locked kiosk also use Android's screen pinning (Settings → Security → App pinning)."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Full-screen desk: company card with QR code, and the conversations. Leaving asks for the PIN. */
@Composable
fun DeskKioskScreen(app: AppState, onLeave: () -> Unit, openChat: (String) -> Unit) {
    val ctx = LocalContext.current
    val c = remember(app.tick) { CompanyDesk.get(app.store) }
    var leaving by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    DisposableEffect(Unit) {
        (ctx as? Activity)?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { (ctx as? Activity)?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    androidx.activity.compose.BackHandler { leaving = true }
    val qr = remember { runCatching { Media.qrCard(app.sync.inviteLink(), tr("Scan with iTeam to chat with us")) }.getOrNull() }
    val chats = remember(app.tick) { app.store.convList().filter { it.id.startsWith("d_") && !it.left } }
    Scaffold(topBar = { PremiumTopBar(CompanyDesk.companyName(app.store), { leaving = true }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(CompanyDesk.companyName(app.store), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    c.optString("about").takeIf { it.isNotBlank() }?.let { Text(it, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    qr?.let { Image(it.asImageBitmap(), null, Modifier.size(260.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)) }
                    Text(tr(if (CompanyDesk.openNow(c)) "We're open — we reply quickly." else c.optString("away").ifBlank { CompanyDesk.defAway }), textAlign = TextAlign.Center)
                }
            }
            Text(tr("Conversations"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (chats.isEmpty()) Text(tr("No chats yet. When someone scans the code and writes, they appear here."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            chats.take(60).forEach { cv ->
                val last = app.store.msgs.lastOrNull { it.conv == cv.id }?.text.orEmpty()
                Card(Modifier.fillMaxWidth().clickable { openChat(cv.id) }, shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(cv.title, fontWeight = FontWeight.SemiBold); Text(last, maxLines = 1, style = MaterialTheme.typography.bodySmall) }
                        if (cv.unread > 0) Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                            Text("${cv.unread}", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
    if (leaving) AlertDialog(onDismissRequest = { leaving = false; pin = "" }, title = { Text(tr("Leave the desk screen?")) },
        text = { if (c.optString("pinHash").isNotEmpty()) OutlinedTextField(pin, { pin = it.filter(Char::isDigit) }, label = { Text(tr("PIN")) },
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)) },
        confirmButton = { TextButton({
            if (c.optString("pinHash").isEmpty() || CompanyDesk.hash(pin) == c.optString("pinHash")) { leaving = false; onLeave() }
            pin = ""
        }) { Text(tr("Leave")) } },
        dismissButton = { TextButton({ leaving = false; pin = "" }) { Text(tr("Cancel")) } })
}
