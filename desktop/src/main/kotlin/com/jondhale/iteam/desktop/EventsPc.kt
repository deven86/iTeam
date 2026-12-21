package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.Color
import com.jondhale.iteam.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

// Events, Views (posts) and Care on the PC — the same events as the phones (invite / rsvp, post / react / comment,
// care / medicine / dose), so everything made here shows on the iPhone and Android and the other way round.

@Composable
fun LifeTab(onBack: () -> Unit) {
    var view by remember { mutableStateOf("events") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftBtn("‹ Modules") { onBack() }; Spacer(Modifier.width(12.dp))
            Choice(listOf("events" to "Events", "views" to "Views & posts", "care" to "iLife Care", "rx" to "Doctor Rx"), view) { view = it } }
        when (view) { "events" -> EventsPane(); "views" -> ViewsPane(); "rx" -> RxPane(); else -> CarePane() }
    }
}

// MARK: Events

@Composable
private fun EventsPane() {
    val tick by Engine.tick
    val me = Engine.store.me
    val now = System.currentTimeMillis()
    val evs = remember(tick) { Engine.store.miscList("event").filter { !it.p.optBoolean("deleted") }.sortedBy { it.p.optDouble("start", 0.0) } }
    val up = evs.filter { SwiftDate.toMillis(it.p.optDouble("end", it.p.optDouble("start", 0.0))) >= now }
    val past = evs.filter { it !in up }.reversed()
    var edit by remember { mutableStateOf<Rec?>(null) }; var add by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Rec?>(null) }
    val noAnswer = up.count { it.owner != me && it.p.optJSONObject("rsvps")?.has(me) != true }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Title("Events", Modifier.weight(1f)); Btn("New event") { add = true } }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Upcoming", "${up.size}", Look.accText, Modifier.weight(1f), 0) {}
            StatTile("Next 7 days", "${up.count { SwiftDate.toMillis(it.p.optDouble("start", 0.0)) < now + 7 * 86_400_000L }}", Look.blue, Modifier.weight(1f), 50) {}
            StatTile("Waiting for my answer", "$noAnswer", Look.orange, Modifier.weight(1f), 100) {}
        }
        Spacer(Modifier.height(12.dp))
        if (evs.isEmpty()) Text("No events yet. Invite a chat to a party, puja, school function or site visit — everyone in it can answer Going / Maybe / Can't.", color = Look.soft)
        // 21 Dec 2026: picture cards first; click one for its answers, album and money.
        if (up.isNotEmpty()) EventDeckPc(up) { detail = it }
        if (up.isNotEmpty()) Text("Coming up", color = Look.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        up.forEach { EventCard(it, me) { edit = it } }
        if (past.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Text("Past", color = Look.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        past.take(30).forEach { EventCard(it, me) { edit = it } }
    }
    if (add || edit != null) EventSheet(edit) { add = false; edit = null }
    detail?.let { d -> if (edit == null) EventDetailSheet(d, { edit = d }) { detail = null } }
}

@Composable
private fun EventCard(e: Rec, me: String, onEdit: () -> Unit) {
    val st = SwiftDate.toMillis(e.p.optDouble("start", 0.0)); val en = SwiftDate.toMillis(e.p.optDouble("end", 0.0))
    val rs = e.p.optJSONObject("rsvps") ?: JSONObject()
    val ans = rs.keys().asSequence().map { it to rs.optString(it) }.toList()
    val mine = rs.optString(me)
    var album by remember(e.id) { mutableStateOf(false) }
    var money by remember(e.id) { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(64.dp).clip(RoundedCornerShape(12.dp)).background(Look.accTint).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(SimpleDateFormat("MMM", Locale.getDefault()).format(java.util.Date(st)).uppercase(), color = Look.accText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(SimpleDateFormat("d", Locale.getDefault()).format(java.util.Date(st)), color = Look.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.s("title"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(hm(st) + (if (en > st) " – " + hm(en) else "") + (if (e.s("place").isNotEmpty()) " · " + e.s("place") else "") + " · in " + (Engine.store.conv(e.conv)?.let { chatTitle(it) } ?: "chat") + " · by " + Engine.store.name(e.owner), color = Look.soft, fontSize = 12.sp)
            if (e.s("notes").isNotEmpty()) Text(e.s("notes"), color = Look.ink, fontSize = 12.sp)
            Text("✅ ${ans.count { it.second == "going" }} going · 🤔 ${ans.count { it.second == "maybe" }} maybe · ❌ ${ans.count { it.second == "no" }} can't" +
                (if (ans.isNotEmpty()) "  (" + ans.joinToString { Engine.store.name(it.first) + " " + when (it.second) { "going" -> "✓"; "maybe" -> "?"; else -> "✗" } } + ")" else ""), color = Look.soft, fontSize = 12.sp)
        }
        listOf("going" to "Going", "maybe" to "Maybe", "no" to "Can't").forEach { (k, t) ->
            Spacer(Modifier.width(6.dp))
            if (mine == k) Btn(t) {} else SoftBtn(t) { bg { Engine.sync.rsvp(e, k) }; Toast.show("Answered: $t") } }
        if (e.owner == me) { Spacer(Modifier.width(6.dp)); SoftBtn("Edit") { onEdit() } }
        Spacer(Modifier.width(6.dp)); SoftBtn("Money") { money = true }
        Spacer(Modifier.width(6.dp)); SoftBtn("Album") { album = true }
        Spacer(Modifier.width(6.dp)); SoftBtn("Chat") { Nav.openChat(e.conv) }
    } }
    if (album) AlbumSheet(e.id, e.conv, e.s("title")) { album = false }
    if (money) EventDetailSheet(e, null) { money = false }
}

@Composable
private fun EventSheet(e: Rec?, onClose: () -> Unit) {
    val f = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()); val tf = SimpleDateFormat("HH:mm", Locale.getDefault())
    val st0 = e?.let { SwiftDate.toMillis(it.p.optDouble("start", 0.0)) }; val en0 = e?.let { SwiftDate.toMillis(it.p.optDouble("end", 0.0)) }
    var conv by remember { mutableStateOf(e?.conv ?: "") }; var title by remember { mutableStateOf(e?.s("title") ?: "") }
    var place by remember { mutableStateOf(e?.s("place") ?: "") }; var notes by remember { mutableStateOf(e?.s("notes") ?: "") }
    var date by remember { mutableStateOf(f.format(java.util.Date(st0 ?: System.currentTimeMillis()))) }
    var from by remember { mutableStateOf(st0?.let { tf.format(java.util.Date(it)) } ?: "18:00") }; var to by remember { mutableStateOf(en0?.let { tf.format(java.util.Date(it)) } ?: "20:00") }
    var err by remember { mutableStateOf("") }
    fun at(d: Long, s: String): Long? { val p = s.split(":"); val h = p.getOrNull(0)?.trim()?.toIntOrNull() ?: return null; return startOfDay(d) + (h * 60 + (p.getOrNull(1)?.trim()?.toIntOrNull() ?: 0)) * 60_000L }
    Sheet(if (e == null) "New event" else "Edit event", onClose, 580) {
        Field(title, { title = it }, "What (birthday, annual day, site visit…)", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
        Row { Field(date, { date = it }, "Date dd-mm-yyyy", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(from, { from = it }, "From 24h", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(to, { to = it }, "To 24h", Modifier.weight(1f)) }
        Spacer(Modifier.height(6.dp)); Field(place, { place = it }, "Where", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp)); Field(notes, { notes = it }, "Notes (dress code, what to bring…)", Modifier.fillMaxWidth(), singleLine = false, minHeight = 50)
        if (e == null) { Spacer(Modifier.height(6.dp)); ChatPick(conv) { conv = it } }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar {
            if (e != null) SoftBtn("Cancel event", color = Look.redText) { bg { Engine.sync.saveEvent(e.conv, e, e.s("title"), e.s("place"), st0 ?: 0, en0 ?: 0, e.s("notes"), deleted = true) }; Toast.show("Event cancelled"); onClose() }
            SoftBtn("Close") { onClose() }
            Btn(if (e == null) "Invite" else "Save", enabled = title.isNotBlank() && conv.isNotEmpty()) {
                val d = parseDay(date); val s = d?.let { at(it, from) }; val en = d?.let { at(it, to) }
                if (s == null || en == null) { err = "Write the date like 25-12-2026 and times like 18:30."; return@Btn }
                val c = conv; val t = title.trim(); val pl = place.trim(); val n = notes.trim()
                bg { Engine.sync.saveEvent(c, e, t, pl, s, if (en > s) en else s + 3_600_000L, n) }; Toast.show(if (e == null) "Invitation sent" else "Event updated"); onClose()
            } }
    }
}

// MARK: Views & posts

@Composable
private fun ViewsPane() {
    val tick by Engine.tick
    val me = Engine.store.me
    val now = SwiftDate.now()
    val posts = remember(tick) { Engine.store.miscList("post").filter { !it.p.optBoolean("deleted") && (!it.p.has("expires") || it.p.optDouble("expires") > now) }.sortedByDescending { it.p.optDouble("at", 0.0) } }
    var compose by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Title("Views & posts", Modifier.weight(1f)); Btn("New post") { compose = true } }
        Text("Posts and 24-hour statuses from your chats — with photos and videos. Click a photo or video to open it.", color = Look.soft, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Posts", "${posts.count { !it.p.optBoolean("status") }}", Look.accText, Modifier.weight(1f), 0) {}
            StatTile("Statuses today", "${posts.count { it.p.optBoolean("status") }}", Look.blue, Modifier.weight(1f), 50) {}
            StatTile("Mine", "${posts.count { it.owner == me }}", Look.orange, Modifier.weight(1f), 100) {}
        }
        Spacer(Modifier.height(10.dp))
        if (posts.isEmpty()) Text("Nothing posted yet.", color = Look.soft)
        posts.forEach { p -> PostCard(p, me) }
    }
    if (compose) PostSheet { compose = false }
}

@Composable
private fun PostCard(p: Rec, me: String) {
    var comment by remember(p.id) { mutableStateOf("") }
    val reacts = p.p.optJSONObject("reacts") ?: JSONObject()
    val coms = p.p.optJSONArray("comments")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { !it.optBoolean("deleted") } } ?: emptyList()
    val media = p.p.optJSONArray("media")?.length() ?: 0
    val at = SwiftDate.toMillis(p.p.optDouble("at", 0.0))
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Engine.store.name(p.owner), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text((if (p.p.optBoolean("status")) "Status · " else "") + dateText(at) + " " + hm(at), color = Look.soft, fontSize = 11.sp)
            if (p.owner == me) { Spacer(Modifier.width(8.dp)); SoftBtn("Delete", color = Look.redText) { bg { Engine.sync.deletePost(p) }; Toast.show("Post deleted") } } }
        if (p.s("text").isNotEmpty()) Text(p.s("text"), color = Look.ink, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        val atts = Att.list(p.p.optJSONArray("media"))
        if (atts.isNotEmpty()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { atts.take(6).forEach { a ->
            val img = remember(a.id) { a.thumb?.let { runCatching { org.jetbrains.skia.Image.makeFromEncoded(E2E.unb64(it)).toComposeImageBitmap() }.getOrNull() } }
            Box(Modifier.size(140.dp).clip(RoundedCornerShape(14.dp)).background(Look.accTint).androidxClick { Files.open(a) }, contentAlignment = Alignment.Center) {
                if (img != null) androidx.compose.foundation.Image(img, a.name, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                else Text(if (a.kind == "video") "🎬" else "📄", fontSize = 34.sp)
                if (a.kind == "video") Text("▶", color = Color.White, fontSize = 30.sp)
            } } }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val mine = reacts.optString(me)
            listOf("❤️", "👍", "😂", "🎉", "🙏").forEach { em -> val n = reacts.keys().asSequence().count { reacts.optString(it) == em }
                Text(em + if (n > 0) " $n" else "", Modifier.padding(end = 6.dp).clip(RoundedCornerShape(10.dp)).background(if (mine == em) Look.accTint else Look.t.card)
                    .androidxClick { bg { Engine.sync.reactPost(p, if (mine == em) null else em) } }.padding(horizontal = 8.dp, vertical = 4.dp), fontSize = 13.sp) } }
        coms.forEach { c -> Text(Engine.store.name(c.optString("from")) + ": " + c.optString("text"), color = Look.ink, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)) }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(comment, { comment = it }, "Write a comment", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
            SoftBtn("Send") { val t = comment.trim(); if (t.isNotEmpty()) { bg { Engine.sync.commentPost(p, t) }; comment = "" } } }
    } }
}

@Composable
private fun PostSheet(onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }; var status by remember { mutableStateOf(false) }
    var picked0 by remember { mutableStateOf<List<java.io.File>>(emptyList()) }; var busy by remember { mutableStateOf(false) }
    val convs = remember { Engine.store.convList().filter { !it.left }.take(80) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    Sheet("New post", onClose, 560) {
        Field(text, { text = it }, "What's new?", Modifier.fillMaxWidth(), singleLine = false, minHeight = 90)
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoftBtn("📷 Add photos or videos") { picked0 = (picked0 + Files.pick("Photos or videos").filter { f -> f.extension.lowercase() in listOf("jpg", "jpeg", "png", "gif", "webp", "mp4", "mov") }).take(10) }
            Spacer(Modifier.width(10.dp)); if (picked0.isNotEmpty()) Text("${picked0.size} chosen: " + picked0.joinToString { it.name }.take(80), color = Look.soft, fontSize = 13.sp) }
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(status, { status = it }); Text("Status — disappears after 24 hours", color = Look.ink) }
        Text("Who sees it (pick chats)", color = Look.soft, fontSize = 12.sp)
        Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
            convs.forEach { c -> Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(c.id in picked, { picked = if (it) picked + c.id else picked - c.id }); Text(chatTitle(c), color = Look.ink, fontSize = 13.sp) } } }
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn(if (busy) "Posting…" else "Post", enabled = (text.isNotBlank() || picked0.isNotEmpty()) && picked.isNotEmpty() && !busy) {
                val t = text.trim(); val s = status; val cs = picked.toList(); val fs = picked0; busy = true
                bg { val prep = fs.map { Files.prepare(it) }; Engine.sync.publishPost(t, prep.map { it.att }, prep.associate { it.blob }, s, cs) }
                Toast.show("Posting to ${cs.size} chat(s)…"); onClose() } }
    }
}

// MARK: iLife Care

@Composable
private fun CarePane() {
    val tick by Engine.tick
    val profs = remember(tick) { Engine.store.miscList("care").filter { !it.p.optBoolean("deleted") }.sortedBy { it.s("name") } }
    val meds = remember(tick) { Engine.store.miscList("med").filter { !it.p.optBoolean("deleted") && it.p.optBoolean("active", true) } }
    val doses = remember(tick) { Engine.store.miscList("dose") }
    var open by remember { mutableStateOf<String?>(null) }
    var editProf by remember { mutableStateOf<Rec?>(null) }; var addProf by remember { mutableStateOf(false) }
    var medFor by remember { mutableStateOf<Rec?>(null) }; var editMed by remember { mutableStateOf<Rec?>(null) }
    val today = startOfDay(System.currentTimeMillis())
    fun todays(m: Rec) = (m.p.optJSONArray("times")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: emptyList()).map { today + it * 60_000L }
    fun doseOf(m: Rec, ms: Long) = doses.firstOrNull { it.id == "${m.id}@${ms / 60000}" }
    val dueToday = meds.sumOf { todays(it).size }; val doneToday = meds.sumOf { m -> todays(m).count { doseOf(m, it) != null } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Title("iLife Care", Modifier.weight(1f)); Btn("Add a person or pet") { addProf = true } }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("People & pets", "${profs.size}", Look.accText, Modifier.weight(1f), 0) {}
            StatTile("Medicines", "${meds.size}", Look.blue, Modifier.weight(1f), 50) {}
            StatTile("Doses today", "$doneToday / $dueToday", if (doneToday < dueToday) Look.orange else Look.green, Modifier.weight(1f), 100) {}
        }
        Spacer(Modifier.height(10.dp))
        if (profs.isEmpty()) Text("Add yourself, a parent, a child or a pet — medicines and doses are shared with the chat you pick, so caretakers see them too.", color = Look.soft)
        profs.forEach { pr ->
            val pm = meds.filter { it.s("profileID") == pr.id }
            GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).androidxClick { open = if (open == pr.id) null else pr.id }) {
                        Text((if (pr.p.has("pet")) "🐾 " else "") + pr.s("name") + (if (pr.s("relation").isNotEmpty()) " · " + pr.s("relation") else ""), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(listOf("Blood " to pr.s("bloodGroup"), "Allergies: " to pr.s("allergies"), "Emergency: " to pr.s("emergencyContact")).filter { it.second.isNotEmpty() }.joinToString(" · ") { it.first + it.second }.ifEmpty { "${pm.size} medicine(s)" }, color = Look.soft, fontSize = 12.sp) }
                    SoftBtn("Add medicine") { medFor = pr; editMed = null }; Spacer(Modifier.width(6.dp)); SoftBtn("Edit") { editProf = pr } }
                if (open == pr.id || pm.isNotEmpty()) {
                    if (pr.s("conditions").isNotEmpty() && open == pr.id) Text("Conditions: " + pr.s("conditions"), color = Look.ink, fontSize = 12.sp)
                    pm.forEach { m -> Row(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Look.t.card).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).androidxClick { medFor = pr; editMed = m }) {
                            Text("💊 " + m.s("name") + " " + m.s("dose"), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            if (m.s("instructions").isNotEmpty()) Text(m.s("instructions"), color = Look.soft, fontSize = 11.sp) }
                        todays(m).forEach { ms -> val d = doseOf(m, ms); Spacer(Modifier.width(6.dp))
                            when (d?.s("status")) {
                                "taken" -> Text("✓ " + hm(ms), color = Look.green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                "skipped" -> Text("✗ " + hm(ms), color = Look.redText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                else -> SoftBtn("Taken " + hm(ms)) { bg { Engine.sync.logDose(m, pr, ms, true) }; Toast.show("Marked taken") } } }
                    } }
                }
            } }
        }
    }
    if (addProf || editProf != null) CareSheet(editProf) { addProf = false; editProf = null }
    medFor?.let { pr -> MedSheet(pr, editMed) { medFor = null; editMed = null } }
}

@Composable
private fun CareSheet(p: Rec?, onClose: () -> Unit) {
    var conv by remember { mutableStateOf(p?.conv ?: "") }
    var name by remember { mutableStateOf(p?.s("name") ?: "") }; var rel by remember { mutableStateOf(p?.s("relation") ?: "") }
    var blood by remember { mutableStateOf(p?.s("bloodGroup") ?: "") }; var allergies by remember { mutableStateOf(p?.s("allergies") ?: "") }
    var cond by remember { mutableStateOf(p?.s("conditions") ?: "") }; var emer by remember { mutableStateOf(p?.s("emergencyContact") ?: "") }; var notes by remember { mutableStateOf(p?.s("notes") ?: "") }
    Sheet(if (p == null) "Add to Care" else "Edit " + p.s("name"), onClose, 580) {
        Row { Field(name, { name = it }, "Name", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(rel, { rel = it }, "Relation (Me, Mother, Son, Dog…)", Modifier.weight(1f)) }
        Spacer(Modifier.height(6.dp))
        Row { Field(blood, { blood = it }, "Blood group", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(emer, { emer = it }, "Emergency contact", Modifier.weight(1f)) }
        Spacer(Modifier.height(6.dp)); Field(allergies, { allergies = it }, "Allergies", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp)); Field(cond, { cond = it }, "Conditions", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp)); Field(notes, { notes = it }, "Notes", Modifier.fillMaxWidth(), singleLine = false, minHeight = 50)
        if (p == null) { Spacer(Modifier.height(6.dp)); ChatPick(conv) { conv = it }; Text("Pick Notes to self to keep it only for you, or a family chat so caretakers see it.", color = Look.soft, fontSize = 11.sp) }
        ButtonBar {
            if (p != null && p.owner == Engine.store.me) SoftBtn("Remove", color = Look.redText) { bg { Engine.sync.saveCareProfile(p.conv, p, p.s("name"), p.s("relation"), p.s("bloodGroup"), p.s("allergies"), p.s("conditions"), p.s("emergencyContact"), p.s("notes"), deleted = true) }; onClose() }
            SoftBtn("Cancel") { onClose() }
            Btn("Save", enabled = name.isNotBlank() && conv.isNotEmpty()) {
                val c = conv; val v = listOf(name, rel, blood, allergies, cond, emer, notes).map { it.trim() }
                bg { Engine.sync.saveCareProfile(c, p, v[0], v[1], v[2], v[3], v[4], v[5], v[6]) }; Toast.show("Saved"); onClose() } }
    }
}

@Composable
private fun MedSheet(pr: Rec, m: Rec?, onClose: () -> Unit) {
    var name by remember { mutableStateOf(m?.s("name") ?: "") }; var dose by remember { mutableStateOf(m?.s("dose") ?: "") }
    var form by remember { mutableStateOf(m?.s("form")?.ifEmpty { null } ?: "tablet") }; var instr by remember { mutableStateOf(m?.s("instructions") ?: "") }
    var times by remember { mutableStateOf(m?.p?.optJSONArray("times")?.let { a -> (0 until a.length()).joinToString(", ") { val x = a.optInt(it); "%02d:%02d".format(x / 60, x % 60) } } ?: "09:00, 21:00") }
    var err by remember { mutableStateOf("") }
    Sheet((if (m == null) "Add medicine for " else "Edit medicine for ") + pr.s("name"), onClose, 540) {
        Row { Field(name, { name = it }, "Medicine", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(dose, { dose = it }, "Dose (500 mg, 1 tab)", Modifier.weight(1f)) }
        Choice(listOf("tablet" to "Tablet", "capsule" to "Capsule", "syrup" to "Syrup", "drops" to "Drops", "injection" to "Injection", "other" to "Other"), form) { form = it }
        Field(times, { times = it }, "Times, 24h, comma separated", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp)); Field(instr, { instr = it }, "Instructions (after food…)", Modifier.fillMaxWidth())
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar {
            if (m != null) SoftBtn("Stop medicine", color = Look.redText) { bg { Engine.sync.saveMedicine(pr, m, m.s("name"), m.s("dose"), m.s("form"), emptyList(), m.s("instructions"), deleted = true) }; onClose() }
            SoftBtn("Cancel") { onClose() }
            Btn("Save", enabled = name.isNotBlank()) {
                val ts = times.split(",").map { it.trim() }.filter { it.isNotEmpty() }.map { s -> s.split(":").let { (it[0].toIntOrNull() ?: -1) * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) } }
                if (ts.any { it < 0 || it >= 1440 }) { err = "Write times like 09:00, 21:00."; return@Btn }
                val v = listOf(name, dose, instr).map { it.trim() }; val f = form
                bg { Engine.sync.saveMedicine(pr, m, v[0], v[1], f, ts.sorted(), v[2]) }; Toast.show("Saved"); onClose() } }
    }
}

// MARK: Doctor Rx

@Composable
private fun RxPane() {
    val tick by Engine.tick
    val me = Engine.store.me
    val rxs = remember(tick) { Engine.store.miscList("rx").filter { !it.p.optBoolean("deleted") }.sortedByDescending { it.p.optDouble("at", 0.0) } }
    val sent = rxs.filter { it.owner == me }; val got = rxs.filter { it.owner != me }
    var add by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Title("Doctor Rx", Modifier.weight(1f)); Btn("New prescription") { add = true } }
        Text("A doctor sends a prescription to a patient's chat. When the patient accepts, the medicines go into their iLife Care with dose reminders.", color = Look.soft, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Sent by me", "${sent.size}", Look.accText, Modifier.weight(1f), 0) {}
            StatTile("Waiting for patient", "${sent.count { it.s("status").isEmpty() }}", Look.orange, Modifier.weight(1f), 50) {}
            StatTile("For me", "${got.size}", Look.blue, Modifier.weight(1f), 100) {}
        }
        Spacer(Modifier.height(10.dp))
        if (rxs.isEmpty()) Text("No prescriptions yet.", color = Look.soft)
        rxs.forEach { r -> RxCard(r, me) }
    }
    if (add) RxSheet { add = false }
}

@Composable
private fun RxCard(r: Rec, me: String) {
    val at = SwiftDate.toMillis(r.p.optDouble("at", 0.0))
    val items = r.p.optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
    var note by remember(r.id) { mutableStateOf("") }
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((if (r.owner == me) "To " + r.s("patientName").ifEmpty { Engine.store.name(r.s("patientID")) } else "From Dr. " + Engine.store.name(r.owner)), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(dateText(at) + " · " + when (r.s("status")) { "accepted" -> "✅ Accepted"; "declined" -> "✋ Declined"; else -> "Waiting" }, color = Look.soft, fontSize = 12.sp) }
        if (r.s("diagnosis").isNotEmpty()) Text("Diagnosis: " + r.s("diagnosis"), color = Look.ink, fontSize = 13.sp)
        items.forEach { i -> val ts = i.optJSONArray("times")?.let { a -> (0 until a.length()).joinToString(", ") { val x = a.optInt(it); "%02d:%02d".format(x / 60, x % 60) } } ?: ""
            Text("💊 " + i.optString("name") + " " + i.optString("dose") + (if (ts.isNotEmpty()) " · $ts" else "") + (if (i.optString("instructions").isNotEmpty()) " · " + i.optString("instructions") else ""), color = Look.ink, fontSize = 13.sp) }
        if (r.s("advice").isNotEmpty()) Text("Advice: " + r.s("advice"), color = Look.ink, fontSize = 12.sp)
        r.p.optDoubleOrNull("nextVisit")?.let { Text("Next visit: " + dateText(SwiftDate.toMillis(it)), color = Look.accText, fontSize = 12.sp) }
        if (r.s("answerNote").isNotEmpty()) Text("Patient's note: " + r.s("answerNote"), color = Look.soft, fontSize = 12.sp)
        if (r.owner != me && r.s("patientID") == me && r.s("status").isEmpty()) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(note, { note = it }, "Note to the doctor (optional)", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
            SoftBtn("Decline", color = Look.redText) { bg { Engine.sync.answerRx(r, false, note) } }; Spacer(Modifier.width(6.dp))
            Btn("Accept — add to my Care", color = Look.green) { bg { Engine.sync.answerRx(r, true, note) }; Toast.show("Medicines added to iLife Care") } }
    } }
}

@Composable
private fun RxSheet(onClose: () -> Unit) {
    val me = Engine.store.me
    val people = remember { Engine.store.convList().filter { !it.isGroup && !it.left && it.members.size == 2 }.mapNotNull { c -> c.members.firstOrNull { it != me }?.let { it to chatTitle(c) } } }
    var patient by remember { mutableStateOf("") }; var q by remember { mutableStateOf("") }
    var diag by remember { mutableStateOf("") }; var advice by remember { mutableStateOf("") }; var next by remember { mutableStateOf("") }
    var meds by remember { mutableStateOf("") }; var err by remember { mutableStateOf("") }
    Sheet("New prescription", onClose, 600) {
        Text("Patient (an iTeam contact)", color = Look.soft, fontSize = 12.sp)
        Field(q, { q = it }, "Search", Modifier.fillMaxWidth())
        Column(Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState())) {
            people.filter { q.isBlank() || it.second.contains(q, true) }.forEach { (u, n) ->
                Text(n, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (u == patient) Look.accTint else androidx.compose.ui.graphics.Color.Transparent).androidxClick { patient = u }.padding(8.dp), color = Look.ink, fontSize = 13.sp) } }
        Spacer(Modifier.height(6.dp)); Field(diag, { diag = it }, "Diagnosis", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp)); Field(meds, { meds = it }, "Medicines — one per line: name | dose | 09:00, 21:00 | instructions", Modifier.fillMaxWidth(), singleLine = false, minHeight = 80)
        Spacer(Modifier.height(6.dp)); Field(advice, { advice = it }, "Advice (diet, rest, tests…)", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp)); Field(next, { next = it }, "Next visit dd-mm-yyyy (optional)", Modifier.fillMaxWidth())
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Send", enabled = patient.isNotEmpty() && meds.isNotBlank()) {
                val items = meds.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { l -> val f = l.split("|").map { it.trim() }
                    val ts = f.getOrNull(2)?.split(",")?.mapNotNull { t -> t.trim().split(":").let { x -> x[0].toIntOrNull()?.let { h -> h * 60 + (x.getOrNull(1)?.toIntOrNull() ?: 0) } } }?.filter { it in 0..1439 }?.ifEmpty { null } ?: listOf(540)
                    JSONObject().put("name", f[0]).put("dose", f.getOrNull(1) ?: "").put("form", "Tablet").put("times", org.json.JSONArray(ts)).put("instructions", f.getOrNull(3) ?: "") }
                val nv = if (next.isBlank()) null else parseDay(next)
                if (next.isNotBlank() && nv == null) { err = "Write the next visit like 25-12-2026."; return@Btn }
                val pt = patient; val pn = people.firstOrNull { it.first == pt }?.second ?: ""; val d = diag.trim(); val a = advice.trim()
                bg { Engine.sync.prescribe(pt, pn, d, a, items, nv) }; Toast.show("Prescription sent"); onClose() } }
    }
}
