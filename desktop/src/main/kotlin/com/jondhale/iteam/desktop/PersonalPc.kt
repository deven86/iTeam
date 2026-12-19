package com.jondhale.iteam.desktop

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// My Day, Wallet and Mindfulness on the PC. Wallet and Mindfulness stay on this PC only (like on the phones: encrypted, never sent).

@Composable
fun PersonalTab(onBack: () -> Unit) {
    var view by remember { mutableStateOf(ShotStart.sub ?: "day") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftBtn("‹ Modules") { onBack() }; Spacer(Modifier.width(14.dp))
            Choice(listOf("day" to "☀️ My Day", "wallet" to "🪪 Wallet", "mind" to "🧘 Mindfulness"), view) { view = it } }
        when (view) { "day" -> MyDayPane(); "wallet" -> WalletPane(); else -> MindPane() }
    }
}

// MARK: My Day

@Composable
private fun MyDayPane() {
    val tick by Engine.tick
    val s = Engine.store; val me = s.me
    val now = System.currentTimeMillis(); val day0 = startOfDay(now); val dayEnd = day0 + 86_400_000L
    data class Item(val at: Long, val icon: String, val text: String, val color: Color)
    val rows = remember(tick) { val out = mutableListOf<Item>()
        s.taskList().filter { it.status != "done" && (me in it.assignees || it.createdBy == me) && (it.due ?: Long.MAX_VALUE) < dayEnd }.forEach { out += Item(it.due ?: now, "☑", it.title + if ((it.due ?: now) < day0) "  (overdue)" else "", if ((it.due ?: now) < now) Look.red else Look.blue) }
        s.miscList("event").filter { !it.p.optBoolean("deleted") && SwiftDate.toMillis(it.p.optDouble("start")) in day0..dayEnd }.forEach { out += Item(SwiftDate.toMillis(it.p.optDouble("start")), "🎉", it.s("title"), Look.orange) }
        s.miscList("meet").filter { !it.p.optBoolean("deleted") && SwiftDate.toMillis(it.p.optDouble("start")) in day0..dayEnd }.forEach { out += Item(SwiftDate.toMillis(it.p.optDouble("start")), "📅", it.s("title"), Look.accText) }
        s.miscList("med").filter { !it.p.optBoolean("deleted") && it.p.optBoolean("active", true) }.forEach { m -> (m.p.optJSONArray("times")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: emptyList())
            .forEach { t -> out += Item(day0 + t * 60_000L, "💊", m.s("name") + " " + m.s("dose"), Look.green) } }
        s.bizList().filter { !it.deleted && it.owner == me && it.status in listOf("Due", "Upcoming", "Booked") && (it.due ?: it.date ?: Long.MAX_VALUE) < dayEnd }
            .forEach { out += Item(it.due ?: it.date ?: now, "📌", (BizSpecs.spec(it.module)?.kind(it.kind)?.label ?: "") + " · " + it.title, Look.orange) }
        s.miscList("crml").filter { !it.p.optBoolean("deleted") && it.s("stage") !in listOf("won", "lost") && (it.p.optDoubleOrNull("nextFollowUp")?.let { f -> SwiftDate.toMillis(f) } ?: Long.MAX_VALUE) < dayEnd }
            .forEach { out += Item(SwiftDate.toMillis(it.p.optDouble("nextFollowUp")), "📈", "Follow up " + it.s("name"), Look.blue) }
        out.sortedBy { it.at } }
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 20.dp)) {
        Text("${if (hour < 12) "Good morning" else if (hour < 17) "Good afternoon" else "Good evening"}, ${s.myName.substringBefore(" ")}", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Look.ink, modifier = Modifier.enter(0))
        Text(java.text.SimpleDateFormat("EEEE, d MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date()), color = Look.soft, fontSize = 15.sp, modifier = Modifier.enter(60))
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Tasks", "${rows.count { it.icon == "☑" }}", Look.blue, Modifier.weight(1f), 80)
            StatTile("Meetings & events", "${rows.count { it.icon == "📅" || it.icon == "🎉" }}", Look.accText, Modifier.weight(1f), 140)
            StatTile("Medicines", "${rows.count { it.icon == "💊" }}", Look.green, Modifier.weight(1f), 200)
            StatTile("Dues & follow-ups", "${rows.count { it.icon == "📌" || it.icon == "📈" }}", Look.orange, Modifier.weight(1f), 260) }
        Spacer(Modifier.height(18.dp))
        if (rows.isEmpty()) Text("Nothing due today. 🎉", fontSize = 18.sp, color = Look.soft, modifier = Modifier.enter(300))
        rows.forEachIndexed { i, r -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).enter(300 + minOf(i, 14) * 45).clip(RoundedCornerShape(16.dp)).background(Look.t.card).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(hm(r.at), Modifier.width(90.dp), color = r.color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Box(Modifier.size(38.dp).clip(CircleShape).background(r.color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Text(r.icon, fontSize = 18.sp) }
            Spacer(Modifier.width(14.dp)); Text(r.text, color = Look.ink, fontSize = 15.sp) } }
    }
}

// MARK: Wallet

private val walletDir get() = File(Engine.store.dir, "wallet").also { it.mkdirs() }
private fun walletKey(): ByteArray = Engine.store.secret("wallet.key")?.let { E2E.unb64(it) } ?: E2E.newKey().also { Engine.store.setSecret("wallet.key", E2E.b64(it)) }

@Composable
private fun WalletPane() {
    val tick by Engine.tick
    val docs = remember(tick) { Engine.store.prefs.optJSONArray("wallet")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList() }
    var add by remember { mutableStateOf(false) }; var showing by remember { mutableStateOf<JSONObject?>(null) }
    fun save(list: List<JSONObject>) { Engine.store.setPref("wallet", JSONArray(list)); Engine.tick.intValue++ }
    val soon = docs.filter { it.optLong("expires") in 1..(System.currentTimeMillis() + 60 * 86_400_000L) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Title("Wallet")
            Text("Aadhaar, PAN, passport, licence… kept only on this PC, encrypted. Never sent anywhere.", color = Look.soft, fontSize = 14.sp) }
            Btn("+ Add document") { add = true } }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Documents", "${docs.size}", Look.accText, Modifier.weight(1f), 0)
            StatTile("Expiring in 60 days", "${soon.size}", if (soon.isEmpty()) Look.green else Look.orange, Modifier.weight(1f), 60) }
        Spacer(Modifier.height(16.dp))
        if (docs.isEmpty()) Text("No documents yet.", color = Look.soft, fontSize = 15.sp)
        BoxWithConstraints { val cols = if (maxWidth > 1100.dp) 3 else 2
            Column { docs.chunked(cols).forEachIndexed { ri, row -> Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEachIndexed { ci, d -> val src = remember(d.optString("id")) { MutableInteractionSource() }
                    Column(Modifier.weight(1f).height(150.dp).enter((ri * cols + ci) * 50).lift(src).background(Brush.linearGradient(listOf(Color(0xFF0F2027), Color(0xFF2C5364))))
                        .clickable(src, null) { showing = d }.padding(20.dp)) {
                        Text(d.optString("kind").uppercase(), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                        Spacer(Modifier.weight(1f))
                        Text(d.optString("title"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(listOf(d.optString("number").takeLast(4).let { if (it.isEmpty()) "" else "•••• $it" }, d.optLong("expires").let { if (it > 0) "expires " + dateText(it) else "" }).filter { it.isNotEmpty() }.joinToString("   "),
                            color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp) } }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) } } } } }
    }
    if (add) { var title by remember { mutableStateOf("") }; var kind by remember { mutableStateOf("Aadhaar") }; var number by remember { mutableStateOf("") }; var holder by remember { mutableStateOf("") }
        var expires by remember { mutableStateOf("") }; var photo by remember { mutableStateOf<File?>(null) }; var err by remember { mutableStateOf("") }
        Sheet("Add document", { add = false }) {
            FormSection("Document") {
                Pick("Kind", listOf("Aadhaar", "PAN", "Passport", "Licence", "Voter ID", "Vehicle", "Insurance", "Health", "Bank", "Education", "Property", "Other").map { it to it }, kind, Modifier.width(320.dp).padding(bottom = 14.dp)) { kind = it }
                FieldGrid(listOf("Title", "Number", "Holder", "Expiry (dd-mm-yyyy, optional)"), 2, { when (it) { "Title" -> title; "Number" -> number; "Holder" -> holder; else -> expires } }) { k, v ->
                    when (k) { "Title" -> title = v; "Number" -> number = v; "Holder" -> holder = v; else -> expires = v } }
                SoftBtn(if (photo == null) "📎 Add a photo or scan" else "✓ ${photo!!.name}") { Files.pick("Photo of the document").firstOrNull()?.let { photo = it } }
            }
            if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 14.sp)
            ButtonBar { SoftBtn("Cancel") { add = false }
                Btn("Save", enabled = title.isNotBlank()) {
                    val exp = if (expires.isBlank()) 0L else parseDay(expires) ?: run { err = "Write the expiry like 25-12-2030."; return@Btn }
                    val id = newID()
                    photo?.let { f -> File(walletDir, id).writeBytes(E2E.seal(f.readBytes(), walletKey())) }
                    save(docs + JSONObject().put("id", id).put("title", title.trim()).put("kind", kind).put("number", number.trim()).put("holder", holder.trim()).put("expires", exp).put("photo", photo != null))
                    Toast.show("Saved in Wallet"); add = false } }
        } }
    showing?.let { d ->
        val img = remember(d.optString("id")) { runCatching { E2E.open(File(walletDir, d.optString("id")).readBytes(), walletKey()) }.getOrNull()
            ?.let { b -> runCatching { org.jetbrains.skia.Image.makeFromEncoded(b).toComposeImageBitmap() }.getOrNull() } }
        Sheet(d.optString("title"), { showing = null }) {
            FormSection(d.optString("kind")) {
                listOf("Number" to d.optString("number"), "Holder" to d.optString("holder"), "Expires" to d.optLong("expires").let { if (it > 0) dateText(it) else "" }).filter { it.second.isNotEmpty() }
                    .forEach { (k, v) -> InfoLine(k, v) }
                if (d.optString("number").isNotEmpty()) SoftBtn("Copy number") { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(d.optString("number")), null); Toast.show("Copied") }
            }
            img?.let { Image(it, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))) }
            ButtonBar { SoftBtn("Delete", color = Look.redText) { File(walletDir, d.optString("id")).delete(); save(docs.filter { it.optString("id") != d.optString("id") }); showing = null } }
        } }
}

// MARK: Mindfulness

@Composable
private fun MindPane() {
    val tick by Engine.tick
    val log = remember(tick) { Engine.store.prefs.optJSONArray("mind")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList() }
    var running by remember { mutableStateOf(false) }; var minutes by remember { mutableIntStateOf(5) }; var left by remember { mutableIntStateOf(0) }
    var kind by remember { mutableStateOf("Box breathing") }
    val breath = rememberInfiniteTransition(label = "b")
    val pulse by breath.animateFloat(0.72f, 1.12f, infiniteRepeatable(tween(4000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    LaunchedEffect(running) {
        if (running) { left = minutes * 60
            while (left > 0 && running) { delay(1000); left-- }
            if (running) { running = false
                Engine.store.setPref("mind", JSONArray(log + JSONObject().put("t", kind).put("m", minutes).put("at", System.currentTimeMillis()))); Engine.tick.intValue++; Toast.show("Well done — $minutes mindful minutes") } }
    }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(300.dp).graphicsLayer { val k = if (running) pulse else 1f; scaleX = k; scaleY = k }.clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFFB79CF7), Color(0xFF6A5ACD), Color(0xFF4F7A68)))), contentAlignment = Alignment.Center) {
                Text(if (running) "%d:%02d".format(left / 60, left % 60) else "$minutes min", color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(18.dp))
            Text(if (running) (if (pulse > 0.92f) "Breathe in…" else "Breathe out…") else kind, fontSize = 20.sp, color = Look.ink, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(18.dp))
            if (!running) { Choice(listOf("Box breathing", "Calm focus", "Sleep wind-down", "Gratitude", "Body scan").map { it to it }, kind) { kind = it }
                Spacer(Modifier.height(10.dp)); Choice(listOf(3, 5, 10, 15, 20).map { it to "$it min" }, minutes) { minutes = it } }
            Spacer(Modifier.height(18.dp))
            Btn(if (running) "Stop" else "Start", Modifier.width(200.dp), color = if (running) Look.red else Look.acc) { running = !running }
            Text("Not medical advice.", color = Look.soft, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Column(Modifier.width(380.dp).fillMaxHeight().background(Look.t.list).verticalScroll(rememberScrollState()).padding(24.dp)) {
            Title("Your practice"); Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Minutes", "${log.sumOf { it.optInt("m") }}", Look.accText, Modifier.weight(1f), 0)
                StatTile("This week", "${log.count { System.currentTimeMillis() - it.optLong("at") < 7 * 86_400_000L }}", Look.green, Modifier.weight(1f), 60) }
            Spacer(Modifier.height(14.dp))
            if (log.isEmpty()) Text("Your sessions show here.", color = Look.soft, fontSize = 14.sp)
            log.reversed().take(40).forEachIndexed { i, l -> Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).enter(minOf(i, 10) * 40).clip(RoundedCornerShape(14.dp)).background(Look.t.card).padding(14.dp)) {
                Column(Modifier.weight(1f)) { Text(l.optString("t"), color = Look.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold); Text(dateText(l.optLong("at")) + " · " + hm(l.optLong("at")), color = Look.soft, fontSize = 12.sp) }
                Text("${l.optInt("m")} min", color = Look.accText, fontWeight = FontWeight.Bold, fontSize = 14.sp) } }
        }
    }
}
