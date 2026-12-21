package com.jondhale.iteam.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

// Events and trips as picture cards on the PC (21 Dec 2026), like the phones: the picture is the newest photo in
// the event's or trip's own album; without one the card is drawn in colours chosen from its name. An event opens
// with its answers and its money: an entry is Personal or a company's, and goes to that book in Finance once
// it is confirmed (the shared rules of TrailCore.kt).

private fun albumCoversPc(): Map<String, JSONObject> {
    val out = HashMap<String, Pair<Long, JSONObject>>()
    for (a in Engine.sync.xs("album")) {
        if (a.deleted) continue
        val ref = a.p.optJSONObject("ref") ?: continue
        if (ref.optString("kind") == "video") continue
        val o = a.s("owner"); val cur = out[o]
        if (cur == null || a.created > cur.first) out[o] = a.created to ref
    }
    return out.mapValues { it.value.second }
}

private val palettes = listOf(
    listOf(Color(0xFF4F46E5), Color(0xFF9333EA)), listOf(Color(0xFF0EA5E9), Color(0xFF2563EB)), listOf(Color(0xFFF97316), Color(0xFFDB2777)),
    listOf(Color(0xFF059669), Color(0xFF0D9488)), listOf(Color(0xFFE11D48), Color(0xFF7C3AED)), listOf(Color(0xFFCA8A04), Color(0xFFEA580C)))

@Composable
private fun CoverPc(ref: JSONObject?, seed: String, emoji: String, modifier: Modifier, onClick: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    val img: ImageBitmap? = remember(ref?.optString("id")) {
        ref?.let { Att.from(it).thumb }?.let { t -> runCatching { org.jetbrains.skia.Image.makeFromEncoded(E2E.unb64(t)).toComposeImageBitmap() }.getOrNull() }
    }
    val colors = palettes[Math.floorMod(seed.hashCode(), palettes.size)]
    Box(modifier.clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(colors)).then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)) {
        if (img != null) Image(img, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else Text(emoji, Modifier.align(Alignment.TopEnd).padding(14.dp), fontSize = 44.sp)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp), content = content)
    }
}

@Composable
private fun WhitePillPc(text: String) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f)).padding(horizontal = 9.dp, vertical = 3.dp), color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

private fun eventEmojiPc(title: String): String {
    val t = title.lowercase()
    return when {
        listOf("birthday", "bday").any { it in t } -> "🎂"; listOf("wedding", "marriage", "engagement").any { it in t } -> "💍"
        listOf("puja", "pooja", "aarti", "festival").any { it in t } -> "🪔"; listOf("visit", "site").any { it in t } -> "🏗️"
        listOf("meeting", "agm", "review").any { it in t } -> "👥"; listOf("trip", "tour", "picnic").any { it in t } -> "🧳"
        listOf("annual", "school", "function").any { it in t } -> "🎓"; else -> "🎉"
    }
}

/** Events coming up, as a row of picture cards. */
@Composable
fun EventDeckPc(events: List<Rec>, onOpen: (Rec) -> Unit) {
    val tick by Engine.tick
    val covers = remember(tick) { runCatching { albumCoversPc() }.getOrDefault(emptyMap()) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        events.take(12).forEachIndexed { i, e ->
            val st = SwiftDate.toMillis(e.p.optDouble("start", 0.0))
            val rs = e.p.optJSONObject("rsvps") ?: JSONObject()
            val going = rs.keys().asSequence().count { rs.optString(it) == "going" }
            CoverPc(covers[e.id], e.id + e.s("title"), eventEmojiPc(e.s("title")), Modifier.size(330.dp, 210.dp).enter(i * 60), { onOpen(e) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WhitePillPc(SimpleDateFormat("EEE d MMM · h:mm a", Locale.getDefault()).format(java.util.Date(st)))
                    if (going > 0) WhitePillPc("$going going")
                }
                Text(e.s("title"), Modifier.padding(top = 8.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val where = listOf(e.s("place"), Engine.store.conv(e.conv)?.let { chatTitle(it) } ?: "").filter { it.isNotEmpty() }.joinToString(" · ")
                if (where.isNotEmpty()) Text(where, color = Color.White.copy(alpha = 0.9f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Trips as a row of picture cards (Travel Planner). */
@Composable
fun TripDeckPc(sp: BizSpec, trips: List<Rec>, kids: List<Rec>, onOpen: (String) -> Unit) {
    val tick by Engine.tick
    val covers = remember(tick) { runCatching { albumCoversPc() }.getOrDefault(emptyMap()) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        trips.take(10).forEachIndexed { i, p ->
            val mine = kids.filter { it.parentID == p.id }
            val spent = mine.filter { it.amount > 0 }.sumOf { it.amount }
            CoverPc(covers[p.id], p.id + p.title, "✈️", Modifier.size(250.dp, 150.dp).enter(i * 60), { onOpen(p.id) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (p.status.isNotEmpty()) WhitePillPc(p.status)
                    if (spent > 0) WhitePillPc(inr(spent))
                }
                Text(p.title, Modifier.padding(top = 6.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOf(p.s("subtitle"), if (mine.isEmpty()) "" else "${mine.size} entries").filter { it.isNotEmpty() }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** An event opened: its picture, when and where, the answers, and its money. */
@Composable
fun EventDetailSheet(e: Rec, onEdit: (() -> Unit)?, onClose: () -> Unit) {
    val tick by Engine.tick
    val me = Engine.store.me
    val live = remember(tick, e.id) { Engine.store.miscList("event").firstOrNull { it.id == e.id } ?: e }
    val cover = remember(tick, e.id) { runCatching { albumCoversPc()[e.id] }.getOrNull() }
    var album by remember { mutableStateOf(false) }
    val st = SwiftDate.toMillis(live.p.optDouble("start", 0.0)); val en = SwiftDate.toMillis(live.p.optDouble("end", 0.0))
    val rs = live.p.optJSONObject("rsvps") ?: JSONObject()
    val mine = rs.optString(me)
    Sheet("Event", onClose, 640) {
        CoverPc(cover, live.id + live.s("title"), eventEmojiPc(live.s("title")), Modifier.fillMaxWidth().height(220.dp), null) {
            WhitePillPc(SimpleDateFormat("EEEE d MMMM · h:mm a", Locale.getDefault()).format(java.util.Date(st)) + (if (en > st) " – " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(java.util.Date(en)) else ""))
            Text(live.s("title"), Modifier.padding(top = 8.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val where = listOf(live.s("place"), Engine.store.conv(live.conv)?.let { chatTitle(it) } ?: "", "by " + Engine.store.name(live.owner)).filter { it.isNotEmpty() }.joinToString(" · ")
            Text(where, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoftBtn("Album and picture") { album = true }
            Spacer(Modifier.width(8.dp)); SoftBtn("Open chat") { onClose(); Nav.openChat(live.conv) }
            if (onEdit != null && live.owner == me) { Spacer(Modifier.width(8.dp)); SoftBtn("Edit") { onEdit() } }
        }
        Text("The card's picture is the newest photo in the album.", Modifier.padding(top = 4.dp), color = Look.soft, fontSize = 12.sp)
        if (live.s("notes").isNotEmpty()) Text(live.s("notes"), Modifier.padding(top = 10.dp), color = Look.ink, fontSize = 14.sp)
        Spacer(Modifier.height(14.dp))
        Text("Your answer", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Row(Modifier.padding(top = 6.dp)) {
            listOf("going" to "Going", "maybe" to "Maybe", "no" to "Can't").forEach { (k, t) ->
                if (mine == k) Btn(t) {} else SoftBtn(t) { bg { Engine.sync.rsvp(live, k) }; Toast.show("Answered: $t") }
                Spacer(Modifier.width(8.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Answers", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        var any = false
        listOf("going" to "Going", "maybe" to "Maybe", "no" to "Can't").forEach { (k, t) ->
            val who = rs.keys().asSequence().filter { rs.optString(it) == k }.toList()
            if (who.isNotEmpty()) {
                any = true
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("$t · ${who.size}", Modifier.width(96.dp), color = Look.soft, fontSize = 13.sp)
                    FacesPc(who, 28, 6)
                    Spacer(Modifier.width(8.dp))
                    Text(who.take(4).joinToString { Engine.store.name(it).substringBefore(' ') }, color = Look.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (!any) Text("Nobody has answered yet.", Modifier.padding(top = 4.dp), color = Look.soft, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        // 21 Dec 2026: whose event (Personal or a company); its money goes to that book by default.
        WhosePc(live.s("company"), live.owner == Engine.store.me && !live.deleted) { c ->
            val st = SwiftDate.toMillis(live.p.optDouble("start")); val en = SwiftDate.toMillis(live.p.optDouble("end", live.p.optDouble("start")))
            bg { Engine.sync.saveEvent(live.conv, live, live.s("title"), live.s("place"), st, en, live.s("notes"), company = c) }
        }
        Spacer(Modifier.height(12.dp))
        MoneyBlockPc("event:" + live.id, live.s("title"), live.conv, live.s("company"))
    }
    if (album) AlbumSheet(live.id, live.conv, live.s("title")) { album = false }
}

/** Whose event or trip: Personal or one of my companies. Only its maker can change it. */
@Composable
fun WhosePc(company: String, canEdit: Boolean, pick: (String) -> Unit) {
    val tick by Engine.tick
    val companies = remember(tick) { runCatching { Engine.sync.crmCompanies() }.getOrDefault(emptyList()) }
    if (!canEdit && company.isEmpty()) return
    Text("Company", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        (listOf("" to "Personal") + companies).filter { canEdit || it.first == company }.forEach { (id, n) ->
            Chip(n, company == id) { if (canEdit && id != company) { pick(id); Toast.show(if (id.isEmpty()) "Now Personal" else "Now under $n") } }
            Spacer(Modifier.width(6.dp))
        }
        if (!canEdit && companies.none { it.first == company }) Chip("Company", true) {}
    }
    if (canEdit && companies.isEmpty()) Text("Create a company in Attendance or Finance and it appears here.", Modifier.padding(top = 4.dp), color = Look.soft, fontSize = 12.sp)
}

/** Money against one record: Personal or a company's; confirmed money goes to that book in Finance. */
@Composable
fun MoneyBlockPc(key: String, title: String, conv: String, company: String = "") {
    val tick by Engine.tick
    val me = Engine.store.me
    val entries = remember(tick, key) { Engine.store.bizList("ledger").filter { it.parentID == key && !it.deleted }.sortedBy { it.created } }
    val confirmed = entries.filter { it.status == "Confirmed" }
    val out = confirmed.filter { (Trail.kind(it.kind)?.sign ?: 0) < 0 }.sumOf { it.amount }
    val inn = confirmed.filter { (Trail.kind(it.kind)?.sign ?: 0) > 0 }.sumOf { it.amount }
    val companies = remember(tick) { runCatching { Engine.sync.crmCompanies() }.getOrDefault(emptyList()) }
    var adding by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf("payOut") }; var amount by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("Cash") }; var note by remember { mutableStateOf("") }
    var whose by remember(key, company) { mutableStateOf(company.ifEmpty { entries.lastOrNull()?.extra("company") ?: "" }) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Money", Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        SoftBtn(if (adding) "Close" else "Add expense or payment") { adding = !adding }
    }
    if (entries.isNotEmpty()) Text("Paid out ${inr(out)} · Received ${inr(inn)} · Net ${inr(inn - out)}", Modifier.padding(top = 4.dp), color = Look.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    else if (!adding) Text("No money entered for this yet.", Modifier.padding(top = 4.dp), color = Look.soft, fontSize = 13.sp)
    entries.forEach { r ->
        val k = Trail.kind(r.kind)
        val comp = r.extra("company")
        val book = if (comp.isEmpty()) "Personal" else (companies.firstOrNull { it.first == comp }?.second ?: "Company")
        val waiting = r.status in listOf("Claimed", "Owner approved")
        val mayConfirm = waiting && (if (comp.isEmpty()) r.owner == me else runCatching { Engine.sync.ledgerCanConfirm(comp, me) }.getOrDefault(false)) &&
            !(r.status == "Claimed" && runCatching { Engine.sync.ledgerNeedsOwner(r) }.getOrDefault(false))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${k?.title ?: r.kind} · ${inr(r.amount)}", color = Look.ink, fontSize = 14.sp)
                Text(listOf(book, r.extra("mode"), dateText(r.created), "by " + r.extra("byName"), r.s("notes")).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            when {
                r.status == "Confirmed" -> Pill("In Finance", Look.greenText)
                r.status == "Rejected" -> Pill("Rejected", Look.redText)
                mayConfirm -> Btn("Confirm") { bg { Engine.sync.ledgerDecide(r, "Confirmed") }; Toast.show("Confirmed — added to Finance ($book)") }
                else -> Pill("Waiting for Accounts", Look.orangeText)
            }
        }
    }
    if (adding) {
        Spacer(Modifier.height(10.dp))
        Text("Whose money", color = Look.soft, fontSize = 12.sp)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Chip("Personal", whose.isEmpty()) { whose = "" }
            companies.forEach { c -> Chip(c.second, whose == c.first) { whose = c.first } }
        }
        Text(if (whose.isEmpty()) "Goes to your Personal book in Finance when you confirm it." else "Goes to this company's book in Finance, after its Accounts confirm it.", color = Look.soft, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) { Trail.kinds.take(6).forEach { k -> Chip(k.title, kind == k.id) { kind = k.id } } }
        Spacer(Modifier.height(6.dp))
        Row { Field(amount, { amount = it }, "Amount", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(note, { note = it }, "What for", Modifier.weight(2f)) }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) { Trail.modes.forEach { m -> Chip(m, mode == m) { mode = m } } }
        Spacer(Modifier.height(8.dp))
        Btn("Save") {
            val a = amount.replace(",", "").trim().toDoubleOrNull() ?: 0.0
            if (a <= 0) { Toast.show("Enter the amount"); return@Btn }
            val k = kind; val m = mode; val n = note; val w = whose
            bg { Engine.sync.ledgerAdd(key, title, conv, w, k, a, m, "", n) }
            amount = ""; note = ""; adding = false
            Toast.show("Saved. It is counted once it is confirmed.")
        }
    }
}
