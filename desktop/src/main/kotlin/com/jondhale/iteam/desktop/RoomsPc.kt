package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Rooms (public rooms with an anonymous name, private chats inside a room) and Games (X and O with anyone in a chat)
// on the PC — the same shared code and server records as the phones.

object PcRooms { val r by lazy { Rooms(Engine.store, Engine.sync.cloudKit) } }

@Composable
fun RoomsGamesTab(onBack: () -> Unit) {
    var view by remember { mutableStateOf(ShotStart.sub ?: "rooms") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftBtn("‹ Modules") { onBack() }; Spacer(Modifier.width(14.dp))
            Choice(listOf("rooms" to "💬 Rooms", "games" to "🎮 Games", "fight" to "🥊 Fluffy Fight"), view) { view = it } }
        when (view) { "rooms" -> RoomsPane(); "fight" -> FightPane(); else -> GamesPane() }
    }
}

// MARK: Rooms

@Composable
private fun RoomsPane() {
    val rooms = PcRooms.r
    var tick by remember { mutableIntStateOf(0) }
    var discover by remember { mutableStateOf<List<Rooms.Room>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var open by remember { mutableStateOf<Rooms.Room?>(null) }
    var dm by remember { mutableStateOf<Pair<String, String>?>(null) }
    var joining by remember { mutableStateOf<Rooms.Room?>(null) }
    var q by remember { mutableStateOf("") }
    val joined = remember(tick) { rooms.joinedRooms() }
    val threads = remember(tick) { rooms.threads() }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { rooms.loadBans() }; discover = runCatching { rooms.discover() }.getOrDefault(Rooms.countryRooms); loading = false }
        while (true) { withContext(Dispatchers.IO) { runCatching { if (rooms.pollDMs() > 0) tick++ } }; delay(20_000) }
    }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(420.dp).fillMaxHeight().background(Look.t.list).verticalScroll(rememberScrollState()).padding(24.dp)) {
            Title("Rooms")
            Text("Meet people with a room name only — you stay anonymous until you both reveal.", color = Look.soft, fontSize = 13.sp)
            Spacer(Modifier.height(18.dp))
            if (joined.isNotEmpty()) { Text("My rooms", fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 15.sp); Spacer(Modifier.height(8.dp)) }
            joined.forEachIndexed { i, r -> RoomRow(r, rooms.persona(r.id)?.optString("alias") ?: "", open?.id == r.id && dm == null, i) { open = r; dm = null } }
            if (threads.isNotEmpty()) { Spacer(Modifier.height(14.dp)); Text("Private chats", fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 15.sp); Spacer(Modifier.height(8.dp)) }
            threads.forEachIndexed { i, (room, other) -> val m = rooms.member(other); val un = rooms.unread(room, other)
                val src = remember { MutableInteractionSource() }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).enter(i * 40).lift(src).background(if (dm == room to other) Look.accTint else Look.t.card)
                    .clickable(src, null) { dm = room to other; open = joined.firstOrNull { it.id == room } }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(m?.alias ?: "?", 40); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text((m?.alias ?: "Someone") + " " + Rooms.symbol(m?.gender ?: ""), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(joined.firstOrNull { it.id == room }?.name ?: "", color = Look.soft, fontSize = 12.sp) }
                    if (un > 0) Pill("$un", Look.red) } }
            Spacer(Modifier.height(18.dp))
            Text("Find a room", fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 15.sp); Spacer(Modifier.height(8.dp))
            Field(q, { q = it }, "🔍  Country or room name", Modifier.fillMaxWidth()); Spacer(Modifier.height(10.dp))
            if (loading) Text("Loading rooms…", color = Look.soft, fontSize = 13.sp)
            discover.filter { d -> joined.none { it.id == d.id } && (q.isBlank() || d.name.contains(q, true)) }.take(40).forEachIndexed { i, r ->
                RoomRow(r, "", false, i) { joining = r } }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val r = open
            when {
                r != null && dm != null -> DmPane(r, dm!!.second) { tick++ }
                r != null -> RoomChat(r) { other -> dm = r.id to other }
                else -> Column(Modifier.fillMaxSize().padding(40.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("💬", fontSize = 64.sp, modifier = Modifier.enter(0)); Spacer(Modifier.height(12.dp))
                    Text("Pick a room on the left", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Look.ink, modifier = Modifier.enter(80))
                    Text("Join your country's room or any room people made. Tap a name in a room to chat privately.", color = Look.soft, fontSize = 14.sp, modifier = Modifier.enter(160)) }
            }
        }
    }
    joining?.let { r -> JoinRoomSheet(r) { ok -> joining = null; if (ok) { tick++; open = r; dm = null } } }
}

@Composable
private fun RoomRow(r: Rooms.Room, alias: String, selected: Boolean, i: Int, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).enter(minOf(i, 10) * 40).lift(src).background(if (selected) Look.accTint else Look.t.card).clickable(src, null) { onClick() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)))), contentAlignment = Alignment.Center) {
            Text(r.name.take(2).let { if (it.first().isLetter()) it.take(1).uppercase() else it }, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
            Text(if (alias.isNotEmpty()) "You are $alias" else r.about, color = Look.soft, fontSize = 12.sp, maxLines = 1) }
        Text("›", color = Look.soft, fontSize = 20.sp)
    }
}

@Composable
private fun JoinRoomSheet(r: Rooms.Room, onDone: (Boolean) -> Unit) {
    var alias by remember { mutableStateOf("") }; var gender by remember { mutableStateOf(Rooms.genders.last()) }; var err by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    Sheet("Join " + r.name, { onDone(false) }) {
        FormSection("Your room name", "People in this room see only this name — not your number or iTeam name.") {
            Field(alias, { alias = it.take(24) }, "e.g. Sunny", Modifier.fillMaxWidth().padding(bottom = 14.dp), label = "Room name *")
            Text("Gender (shown as a small symbol)", color = Look.soft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
            Choice(Rooms.genders.map { it to it }, gender) { gender = it }
        }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 14.sp)
        ButtonBar { SoftBtn("Cancel") { onDone(false) }
            Btn(if (busy) "Joining…" else "Join room", enabled = alias.isNotBlank() && !busy) { busy = true; val a = alias.trim()
                Thread { runCatching { PcRooms.r.join(r, a, gender) }.onSuccess { Toast.show("Joined ${r.name}"); onDone(true) }.onFailure { err = it.message ?: "Could not join"; busy = false }; Engine.tick.intValue++ }.start() } }
    }
}

@Composable
private fun RoomChat(r: Rooms.Room, onDm: (String) -> Unit) {
    val rooms = PcRooms.r
    var msgs by remember(r.id) { mutableStateOf<List<Rooms.RMsg>>(emptyList()) }
    var text by remember(r.id) { mutableStateOf("") }
    var refresh by remember(r.id) { mutableIntStateOf(0) }
    val mine = rooms.persona(r.id)?.optString("id") ?: ""
    val list = rememberLazyListState()
    LaunchedEffect(r.id, refresh) { while (true) { val m = withContext(Dispatchers.IO) { runCatching { rooms.roomChat(r) }.getOrDefault(msgs) }
        if (m.size != msgs.size) { msgs = m; if (m.isNotEmpty()) list.animateScrollToItem(m.size - 1) }; delay(8000) } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xFF8E2DE2).copy(alpha = 0.16f), Color.Transparent))).padding(horizontal = 28.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(r.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Look.ink); Text(r.about, color = Look.soft, fontSize = 13.sp, maxLines = 1) }
            SoftBtn("Leave room", color = Look.redText) { bg { rooms.leave(r) }; Toast.show("Left ${r.name}") }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp), state = list, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            if (msgs.isEmpty()) item { Text("No messages in the last 3 days. Say hello!", color = Look.soft, fontSize = 14.sp) }
            itemsIndexed(msgs, key = { _, m -> m.id }) { _, m -> val me = m.sndr == mine; val who = rooms.member(m.sndr)
                Row(Modifier.fillMaxWidth().enter(0), horizontalArrangement = if (me) Arrangement.End else Arrangement.Start) {
                    Column(Modifier.widthIn(max = 560.dp).clip(RoundedCornerShape(18.dp)).background(if (me) Look.acc else Look.t.card).padding(horizontal = 16.dp, vertical = 10.dp)) {
                        if (!me) Text((who?.alias ?: "Guest") + " " + Rooms.symbol(who?.gender ?: "") + "  ·  chat privately ›", Modifier.clickable { onDm(m.sndr) }, color = Look.accText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(m.text, color = if (me) Color.White else Look.ink, fontSize = 15.sp)
                        Text(hm(m.at), color = if (me) Color.White.copy(alpha = 0.75f) else Look.soft, fontSize = 11.sp)
                    } } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(text, { text = it }, "Message the room", Modifier.weight(1f)); Spacer(Modifier.width(12.dp))
            Btn("Send", enabled = text.isNotBlank() && mine.isNotEmpty()) { val t = text.trim(); text = ""; Thread { runCatching { rooms.sendRoom(r, t) }; refresh++ }.start() }
        }
    }
}

@Composable
private fun DmPane(r: Rooms.Room, other: String, changed: () -> Unit) {
    val rooms = PcRooms.r
    var tick by remember { mutableIntStateOf(0) }
    val msgs = remember(tick, other) { rooms.dms(r.id, other) }
    var text by remember(other) { mutableStateOf("") }
    val mine = rooms.persona(r.id)?.optString("id") ?: ""
    val who = rooms.member(other)
    LaunchedEffect(other) { rooms.markRead(r.id, other); changed(); while (true) { delay(10_000); withContext(Dispatchers.IO) { runCatching { rooms.pollDMs() } }; tick++ } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(Look.accTint.copy(alpha = 0.5f)).padding(horizontal = 28.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(who?.alias ?: "?", 46); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text((who?.alias ?: "Someone") + " " + Rooms.symbol(who?.gender ?: ""), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Look.ink)
                Text("Private chat in ${r.name} · end-to-end encrypted" + (rooms.theirReveal(r.id, other)?.let { " · they shared: $it" } ?: ""), color = Look.soft, fontSize = 12.sp) }
            if (!rooms.iRevealed(r.id, other)) SoftBtn("Reveal my iTeam") { bg { rooms.reveal(r.id, other, "iteam://add/" + Engine.store.me) }; Toast.show("Shared your iTeam with them") }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (msgs.isEmpty()) Text("Say hello — only the two of you see this.", color = Look.soft, fontSize = 14.sp)
            msgs.forEach { m -> val me = m.sndr == mine
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (me) Arrangement.End else Arrangement.Start) {
                    Column(Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(18.dp)).background(if (me) Look.acc else Look.t.card).padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(m.text, color = if (me) Color.White else Look.ink, fontSize = 15.sp); Text(hm(m.at), color = if (me) Color.White.copy(alpha = 0.75f) else Look.soft, fontSize = 11.sp) } } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(text, { text = it }, "Private message", Modifier.weight(1f)); Spacer(Modifier.width(12.dp))
            Btn("Send", enabled = text.isNotBlank()) { val t = text.trim(); text = ""; Thread { runCatching { rooms.sendDM(r.id, other, t) }.onFailure { Toast.show(it.message ?: "Not sent", ok = false) }; tick++ }.start() }
        }
    }
}

// MARK: Games — X and O

@Composable
private fun GamesPane() {
    val tick by Engine.tick
    val me = Engine.store.me
    val games = remember(tick) { synchronized(Engine.store) { Engine.store.games.values.map { it.copy() } }.sortedByDescending { it.updated } }
    var open by remember { mutableStateOf<String?>(if (ShotStart.sub == "games") "xo1" else null) }
    var challenge by remember { mutableStateOf(false) }
    val live = games.filter { it.status in listOf("invite", "playing") }
    val wins = games.count { it.status == "won" && it.winner == me }; val losses = games.count { it.status == "won" && it.winner.isNotEmpty() && it.winner != me }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(420.dp).fillMaxHeight().background(Look.t.list).verticalScroll(rememberScrollState()).padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Title("Games", Modifier.weight(1f)); Btn("Challenge") { challenge = true } }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Playing", "${live.size}", Look.accText, Modifier.weight(1f), 0)
                StatTile("Won", "$wins", Look.green, Modifier.weight(1f), 60)
                StatTile("Lost", "$losses", Look.red, Modifier.weight(1f), 120) }
            Spacer(Modifier.height(14.dp))
            if (games.isEmpty()) Text("No games yet. Challenge anyone in a chat to X and O.", color = Look.soft, fontSize = 14.sp)
            games.forEachIndexed { i, g -> val other = if (g.x == me) g.o else g.x; val src = remember(g.id) { MutableInteractionSource() }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).enter(minOf(i, 10) * 40).lift(src).background(if (open == g.id) Look.accTint else Look.t.card).clickable(src, null) { open = g.id }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("❌⭕", fontSize = 18.sp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("vs " + Engine.store.name(other), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(gameSay(g, me), color = if (g.status == "playing" && g.turn == me) Look.accText else Look.soft, fontSize = 12.sp) } } }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            val g = games.firstOrNull { it.id == open }
            if (g == null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🎮", fontSize = 64.sp, modifier = Modifier.enter(0)); Text("Pick a game or challenge someone", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Look.ink, modifier = Modifier.enter(80)) }
            else key(g.id) { Board(g, me) }
        }
    }
    if (challenge) Sheet("Challenge to X and O", { challenge = false }) {
        val people = remember { Engine.store.convList().filter { !it.isGroup && !it.left && it.members.size == 2 }.mapNotNull { c -> c.members.firstOrNull { it != me }?.let { c to it } } }
        var q by remember { mutableStateOf("") }
        Field(q, { q = it }, "🔍  Search people", Modifier.fillMaxWidth().padding(bottom = 12.dp))
        people.filter { q.isBlank() || chatTitle(it.first).contains(q, true) }.forEachIndexed { i, (c, u) -> val src = remember(c.id) { MutableInteractionSource() }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).enter(minOf(i, 10) * 30).lift(src).background(Look.t.card).clickable(src, null) {
                bg { Engine.sync.gameInvite(c.id, u) }; Toast.show("Challenge sent to ${chatTitle(c)}"); challenge = false }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(chatTitle(c), 40); Spacer(Modifier.width(12.dp)); Text(chatTitle(c), color = Look.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) } }
    }
}

private fun gameSay(g: Game, me: String) = when (g.status) {
    "invite" -> if (g.createdBy == me) "Waiting for them to accept" else "Challenged you — accept?"
    "playing" -> if (g.turn == me) "Your move" else "Their move"
    "won" -> if (g.winner == me) "🏆 You won" else "They won"
    "declined" -> "Declined"
    else -> if (g.board.none { it == '-' }) "Draw" else g.status.replaceFirstChar { it.uppercase() }
}

@Composable
private fun Board(g: Game, me: String) {
    val mine = g.mark(me)
    val myTurn = g.status == "playing" && g.turn == me
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.enter(0)) {
        Text("You are ${mine}  ·  vs ${Engine.store.name(if (g.x == me) g.o else g.x)}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Look.ink)
        Text(gameSay(g, me), fontSize = 15.sp, color = if (myTurn) Look.accText else Look.soft, modifier = Modifier.padding(top = 4.dp, bottom = 22.dp))
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(Look.t.card).border(1.dp, Look.t.cardLine, RoundedCornerShape(24.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            (0 until 3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { (0 until 3).forEach { col -> val i = row * 3 + col; val c = g.board[i]
                val src = remember(i) { MutableInteractionSource() }
                Box(Modifier.size(110.dp).enter(i * 50).lift(src).background(if (c == '-') Look.accTint.copy(alpha = 0.18f) else Look.t.card)
                    .clickable(src, null, enabled = myTurn && c == '-') { bg { Engine.sync.gameAct(g.id, "move", i) } }, contentAlignment = Alignment.Center) {
                    Text(when (c) { 'X' -> "❌"; 'O' -> "⭕"; else -> "" }, fontSize = 46.sp) } } } }
        }
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (g.status == "invite" && g.createdBy != me) { Btn("Accept") { bg { Engine.sync.gameAct(g.id, "accept") } }; SoftBtn("Decline", color = Look.redText) { bg { Engine.sync.gameAct(g.id, "decline") } } }
            if (g.status == "playing") SoftBtn("Resign", color = Look.redText) { bg { Engine.sync.gameAct(g.id, "resign") } }
            SoftBtn("💬 Open chat") { Nav.openChat(g.conv) }
            if (g.status !in listOf("invite", "playing")) Btn("Play again") { val other = if (g.x == me) g.o else g.x; bg { Engine.sync.gameInvite(g.conv, other) }; Toast.show("New challenge sent") }
        }
    }
}
