package com.jondhale.iteam

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

// Events and trips as swipe cards with a display picture (21 Dec 2026, from the designs of 20 Dec).
// The picture is the newest photo in the event's or trip's own album, so everyone in its chat sees the same one;
// without a photo the card is drawn in colours chosen from its name. Money, links and comments use the blocks that
// tasks, matters and stock already use (Trail.kt): an expense goes to Finance under Personal or the chosen company.

/** The newest album photo of each owner (an event or a trip): its attachment reference. */
fun Sync.albumCovers(): Map<String, JSONObject> {
    val out = HashMap<String, Pair<Long, JSONObject>>()
    for (a in xs("album")) {
        if (a.deleted) continue
        val ref = a.p.optJSONObject("ref") ?: continue
        if (ref.optString("kind") == "video") continue
        val o = a.s("owner"); val cur = out[o]
        if (cur == null || a.created > cur.first) out[o] = a.created to ref
    }
    return out.mapValues { it.value.second }
}

@Composable
private fun coverImage(ref: JSONObject?): ImageBitmap? = remember(ref?.optString("id")) {
    ref?.let { Att.from(it).thumb }?.let { t -> runCatching { E2E.unb64(t).let { b -> BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() } }.getOrNull() }
}

private val coverPalettes = listOf(
    listOf(Color(0xFF4F46E5), Color(0xFF9333EA)), listOf(Color(0xFF0EA5E9), Color(0xFF2563EB)), listOf(Color(0xFFF97316), Color(0xFFDB2777)),
    listOf(Color(0xFF059669), Color(0xFF0D9488)), listOf(Color(0xFFE11D48), Color(0xFF7C3AED)), listOf(Color(0xFF2193B0), Color(0xFF6DD5ED)))

/** A card with a picture (or drawn colours) behind white text at the bottom. */
@Composable
fun CoverCard(ref: JSONObject?, seed: String, emoji: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val img = coverImage(ref)
    val colors = coverPalettes[(seed.hashCode() and 0x7fffffff) % coverPalettes.size]
    Box(modifier.clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(colors)).then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)) {
        if (img != null) Image(img, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else Text(emoji, Modifier.align(Alignment.TopEnd).padding(18.dp), fontSize = 64.sp)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp), content = content)
    }
}

/** Cards to swipe through, one at a time, with the next one peeking in and dots underneath. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> SwipeDeck(items: List<T>, height: Int = 320, card: @Composable (T) -> Unit) {
    val pager = rememberPagerState { items.size }
    Column {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(height.dp), contentPadding = PaddingValues(horizontal = 26.dp), pageSpacing = 12.dp) { i ->
            if (i < items.size) card(items[i])
        }
        if (items.size > 1) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
            repeat(items.size.coerceAtMost(12)) { i ->
                Box(Modifier.padding(horizontal = 3.dp).size(if (i == pager.currentPage) 8.dp else 6.dp).clip(CircleShape)
                    .background(if (i == pager.currentPage) Brand else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)))
            }
        }
    }
}

@Composable
private fun WhitePill(text: String) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f)).padding(horizontal = 10.dp, vertical = 4.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

private fun rsvpCounts(e: Rec): Map<String, Int> {
    val rs = e.p.optJSONObject("rsvps")
    return listOf("going", "maybe", "no").associateWith { a -> rs?.let { o -> o.keys().asSequence().count { o.optString(it) == a } } ?: 0 }
}

private fun eventEmoji(title: String): String {
    val t = title.lowercase()
    return when {
        listOf("birthday", "bday", "वाढदिवस", "जन्मदिन").any { it in t } -> "🎂"
        listOf("wedding", "marriage", "लग्न", "शादी").any { it in t } -> "💍"
        listOf("puja", "pooja", "पूजा").any { it in t } -> "🪔"
        listOf("meet", "review", "agm").any { it in t } -> "🤝"
        listOf("trip", "tour", "picnic").any { it in t } -> "🧳"
        listOf("dinner", "lunch", "party").any { it in t } -> "🍽️"
        else -> "🎉"
    }
}

/** One event as a swipe card. */
@Composable
fun EventCoverCard(app: AppState, e: Rec, cover: JSONObject?, modifier: Modifier = Modifier, onClick: (() -> Unit)?) {
    val start = SwiftDate.toMillis(e.p.optDouble("start"))
    val counts = rsvpCounts(e)
    val mine = e.p.optJSONObject("rsvps")?.optString(app.store.me).orEmpty()
    CoverCard(cover, e.id, eventEmoji(e.s("title")), modifier, onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WhitePill(dateText(start) + " · " + java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(start)))
            val d = dayDiff(start)
            if (d == 0) WhitePill(tr("Today")) else if (d == 1) WhitePill(tr("Tomorrow")) else if (d in 2..30) WhitePill("$d " + tr("days"))
        }
        Text(e.s("title"), Modifier.padding(top = 8.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (e.s("place").isNotEmpty()) Text("📍 " + e.s("place"), color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text((app.store.conv(e.conv)?.title ?: "") + " · " + tr("by") + " " + app.store.name(e.owner), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WhitePill("✅ ${counts["going"]}"); WhitePill("🤔 ${counts["maybe"]}"); WhitePill("✋ ${counts["no"]}")
            if (mine.isNotEmpty()) WhitePill(tr("You") + ": " + tr(when (mine) { "going" -> "Going"; "maybe" -> "Maybe"; else -> "Can't" }))
        }
    }
}

/** One trip as a swipe card. */
@Composable
fun TripCoverCard(app: AppState, spec: BizSpec, p: Rec, kids: List<Rec>, cover: JSONObject?, modifier: Modifier = Modifier, onClick: (() -> Unit)?) {
    val spent = Biz.balance(spec, kids)
    CoverCard(cover, p.id, "✈️", modifier, onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (p.due ?: p.date)?.let { WhitePill(dateText(it)) }
            if (p.status.isNotEmpty()) WhitePill(tr(p.status))
        }
        Text(p.title.ifEmpty { tr("Trip") }, Modifier.padding(top = 8.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (p.s("subtitle").isNotEmpty()) Text("📍 " + p.s("subtitle"), color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (kids.isNotEmpty()) WhitePill("${kids.size} " + tr("entries"))
            if (spent != 0.0) WhitePill(tr(spec.balanceLabel) + ": " + money(kotlin.math.abs(spent)))
            app.store.conv(p.conv)?.title?.let { if (it.isNotEmpty()) WhitePill(it) }
        }
    }
}

/** "Change picture" and "Album" for an event or a trip. A chosen photo goes into its album and becomes the picture. */
@Composable
fun CoverActions(app: AppState, owner: String, conv: String, title: String, open: (Page) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) app.run(scope) { val f = Media.image(ctx, u); app.sync.albumAdd(owner, conv, f.att, mapOf(f.blob)) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f)) {
            Icon(Icons.Default.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Change picture"), maxLines = 1)
        }
        OutlinedButton({ open(Page.Album(owner, conv, title)) }, Modifier.weight(1f)) {
            Icon(Icons.Default.PhotoLibrary, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Album"), maxLines = 1)
        }
    }
}

/** Whose event or trip this is: Personal or one of my companies (21 Dec 2026). Its money goes to that book by default.
 *  Only the person who made it can change it; everyone else sees it. */
@Composable
fun WhoseRow(app: AppState, company: String, canEdit: Boolean, pick: (String) -> Unit) {
    val companies = remember(app.tick) { runCatching { app.sync.crmCompanies() }.getOrDefault(emptyList()) }
    var menu by remember { mutableStateOf(false) }
    val name = if (company.isEmpty()) tr("Personal") else companies.firstOrNull { it.first == company }?.second ?: tr("Company")
    if (!canEdit && company.isEmpty()) return
    Box(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
        AssistChip(onClick = { if (canEdit) menu = true }, label = { Text(tr("Company") + ": " + name, maxLines = 1) },
            leadingIcon = { Icon(Icons.Default.Business, null, Modifier.size(18.dp)) })
        DropdownMenu(menu, { menu = false }) {
            (listOf("" to tr("Personal")) + companies).forEach { (id, n) -> DropdownMenuItem(text = { Text(n) }, onClick = { menu = false; if (id != company) pick(id) }) }
            if (companies.isEmpty()) DropdownMenuItem(text = { Text(tr("Create a company in Attendance or Finance and it appears here.")) }, onClick = { menu = false }, enabled = false)
        }
    }
}

/** An event opened: its picture, when and where, the answers, and its money, links and comments. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetailScreen(app: AppState, id: String, onBack: () -> Unit, open: (Page) -> Unit) {
    val e = remember(app.tick) { app.store.miscList("event").firstOrNull { it.id == id } }
    val cover = remember(app.tick) { app.sync.albumCovers()[id] }
    val scope = rememberCoroutineScope()
    var confirmCancel by remember { mutableStateOf(false) }
    Scaffold(topBar = { PremiumTopBar(tr("Event"), onBack) }) { pad ->
        if (e == null) { Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { Text(tr("Event not found")) }; return@Scaffold }
        val title = e.s("title")
        val start = SwiftDate.toMillis(e.p.optDouble("start"))
        val rs = e.p.optJSONObject("rsvps")
        val mine = rs?.optString(app.store.me).orEmpty()
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 40.dp)) {
            item { EventCoverCard(app, e, cover, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).height(250.dp), null) }
            item { CoverActions(app, id, e.conv, title, open) }
            item { WhoseRow(app, e.s("company"), e.owner == app.store.me && !e.deleted) { c ->
                app.run(scope) { app.sync.saveEvent(e.conv, e, title, e.s("place"), start, SwiftDate.toMillis(e.p.optDouble("end", e.p.optDouble("start"))), e.s("notes"), company = c) } } }
            if (e.deleted) item { Text(tr("Cancelled"), Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
            if (e.s("notes").isNotEmpty()) item { Text(e.s("notes"), Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) }
            if (!e.deleted) item {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Text(tr("Your answer"), fontWeight = FontWeight.Bold)
                    Row(Modifier.padding(top = 4.dp)) {
                        listOf("going" to "Going", "maybe" to "Maybe", "no" to "Can't").forEach { (k, t) ->
                            FilterChip(mine == k, { app.run(scope) { app.sync.rsvp(e, k) } }, { Text(tr(t)) }, Modifier.padding(end = 6.dp))
                        }
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Text(tr("Answers"), fontWeight = FontWeight.Bold)
                    listOf("going" to "Going", "maybe" to "Maybe", "no" to "Can't").forEach { (k, t) ->
                        val who = rs?.let { o -> o.keys().asSequence().filter { o.optString(it) == k }.toList() }.orEmpty()
                        if (who.isNotEmpty()) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(t) + " · ${who.size}", Modifier.width(96.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FaceRow(app, who, 28, 6)
                        }
                    }
                    if (rs == null || rs.length() == 0) Text(tr("Nobody has answered yet."), Modifier.padding(top = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // Connected to, money (Personal or a company, into Finance) and comments — the same blocks as on a task or a matter.
            item(key = "extras") {
                TrailBlock(app, "event:$id", title, e.conv, open)
                LedgerBlock(app, "event:$id", title, e.conv, e.s("company"), cancelled = e.deleted)
                TalkBlock(app, "event:$id", title, e.conv)
            }
            if (e.owner == app.store.me && !e.deleted) item {
                TextButton({ confirmCancel = true }, Modifier.padding(horizontal = 10.dp)) { Text(tr("Cancel event"), color = MaterialTheme.colorScheme.error) }
            }
        }
        if (confirmCancel) AlertDialog(onDismissRequest = { confirmCancel = false }, title = { Text(tr("Cancel event")) }, text = { Text(tr("Everyone invited is told.")) },
            confirmButton = { TextButton({
                confirmCancel = false
                app.run(scope) { app.sync.saveEvent(e.conv, e, title, e.s("place"), start, SwiftDate.toMillis(e.p.optDouble("end", e.p.optDouble("start"))), e.s("notes"), deleted = true) }
                onBack()
            }) { Text(tr("Cancel event"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ confirmCancel = false }) { Text(tr("Keep")) } })
    }
}
