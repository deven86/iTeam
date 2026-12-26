package com.jondhale.iteam.desktop

import com.jondhale.iteam.today
import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.paintScene
import com.jondhale.iteam.Conv
import com.jondhale.iteam.Msg
import com.jondhale.iteam.RelayCloud
import com.jondhale.iteam.Chairman
import com.jondhale.iteam.PlusUsers
import com.jondhale.iteam.dateText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Sign-in steps: Google → (Recovery PIN if this account already has a key) → chats. */
@Composable
fun SignInFlow(onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var askPin by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var linking by remember { mutableStateOf(false) }

    fun finish(result: String?) {
        when (result) {
            null -> onDone()
            "pin" -> { askPin = true; note = "" }
            "conflict" -> note = "This account already has a security key on your phone, and no Recovery PIN is set. " +
                "On your phone open iTeam → Settings → Privacy → Recovery PIN, set one, then sign in here again. " +
                "(iTeam won't make a new key here: your phone would lose its chats.)"
            else -> note = result
        }
    }

    GlassCard(Modifier.width(460.dp)) {
        Column(Modifier.padding(28.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo()
            Spacer(Modifier.height(14.dp))
            Text("iTeam Chat", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Glass.ink)
            Text("for Windows", fontSize = 15.sp, color = Glass.soft)
            Spacer(Modifier.height(22.dp))
            if (linking) {
                LinkWithIPhone(Glass.ink, Glass.soft) { onDone() }
                Spacer(Modifier.height(10.dp))
                OutlinedButton({ linking = false }, Modifier.fillMaxWidth().height(42.dp), shape = RoundedCornerShape(14.dp)) { Text("Back") }
            } else if (!askPin) {
                Button({
                    busy = true; note = "Finish signing in with Google in your browser…"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            runCatching { Engine.login(Engine.googleToken()); Engine.sync.connect("", replaceIfConflict = false) }
                        }
                        busy = false
                        r.fold({ finish(it) }, { note = it.message ?: "Sign-in didn't finish." })
                    }
                }, Modifier.fillMaxWidth().height(46.dp), enabled = !busy, shape = RoundedCornerShape(14.dp)) { Text(if (busy) "Waiting for the browser…" else "Continue with Google") }
                Spacer(Modifier.height(10.dp))
                // 19 Dec 2026: an iPhone (Apple) account comes to this PC by scanning a QR code with the iPhone.
                OutlinedButton({ linking = true; note = "" },
                    Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp)) { Text("Link with my iPhone") }
                Spacer(Modifier.height(10.dp))
                OutlinedButton({ note = "Kiosk mode arrives with Attendance in a later build." },
                    Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp)) { Text("Use this PC as a kiosk") }
            } else {
                Text("Enter your Recovery PIN", fontWeight = FontWeight.SemiBold, color = Glass.ink)
                Text("The one you set on your phone. It brings your security key to this PC, so your chats open here.",
                    color = Glass.soft, fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(12) }, label = { Text("Recovery PIN") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Button({
                    busy = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { Engine.sync.connectWithPin("", pin) } }
                        busy = false
                        r.fold({ if (it == null) onDone() else note = it }, { note = it.message ?: "Couldn't check the PIN." })
                    }
                }, Modifier.fillMaxWidth().height(46.dp), enabled = !busy && pin.length >= 4, shape = RoundedCornerShape(14.dp)) { Text(if (busy) "Checking…" else "Continue") }
            }
            if (note.isNotEmpty()) { Spacer(Modifier.height(14.dp)); Text(note, color = Glass.accent, fontSize = 14.sp, textAlign = TextAlign.Center) }
            Spacer(Modifier.height(18.dp))
            Text("Test build ${Pc.version}", color = Glass.soft, fontSize = 12.sp)
        }
    }
}

// MARK: - Chats

private fun preview(m: Msg): String = when {
    m.deleted -> "Message deleted"
    m.text.isNotBlank() -> m.text
    m.atts.isNotEmpty() -> "📎 " + m.atts.first().name
    else -> ""
}

internal fun clock(ms: Long): String {
    val f = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
    val same = f.format(Date()) == f.format(Date(ms))
    return SimpleDateFormat(if (same) "h:mm a" else "d MMM", Locale.getDefault()).format(Date(ms))
}

@Composable
fun ChatsHome(startChat: String? = null, openTasks: () -> Unit) {
    val tick by Engine.tick
    val status by Engine.status
    var open by remember { mutableStateOf(startChat) }
    var query by remember { mutableStateOf("") }
    var newChat by remember { mutableStateOf(false) }
    if (newChat) NewChatSheet({ newChat = false }) { id -> open = id }
    val t = Look.t
    val lockedSet = remember(tick) { PcLock.locked() }
    var askPin by remember { mutableStateOf<(() -> Unit)?>(null) }
    askPin?.let { after -> LockPinSheet("Locked chats", { askPin = null }) { askPin = null; PcLock.open = true; after() } }
    // A locked chat asked for from elsewhere (Activity, Approvals) waits for the PIN.
    LaunchedEffect(startChat) { val s = startChat; if (s != null && s in lockedSet && !PcLock.open) { open = null; askPin = { open = s } } }
    // Locked chats close again when iTeam's window is left (the phones: when the app goes to the background).
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1500); if (PcLock.open && !Engine.focused) { PcLock.open = false; if (open?.let { o -> PcLock.isLocked(o) } == true) open = null } } }
    val inboxN = rememberInboxCount()
    // "Notes to self" (20 Dec 2026): a chat with only me, as on the phones (modules already keep things there).
    LaunchedEffect(Engine.store.me) {
        val me = Engine.store.me
        if (me.isNotEmpty() && synchronized(Engine.store) { val id = "s_$me"; if (Engine.store.convs.containsKey(id)) false
                else { Engine.store.convs[id] = Conv(id, "Notes to self", listOf(me), updated = System.currentTimeMillis()); Engine.store.save(); true } }) Engine.tick.intValue++
    }
    val convs = remember(tick, query, PcLock.open) {
        synchronized(Engine.store) { Engine.store.convs.values.filter { !it.left }.map { it.copy() } }
            .filter { (it.id in lockedSet) == PcLock.open }
            .filter { query.isBlank() || chatTitle(it).contains(query, true) }
            .sortedByDescending { it.updated }
    }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(if (Look.loom) 372.dp else 330.dp).fillMaxHeight().background(t.list)) {
            Row(Modifier.padding(16.dp, 16.dp, 16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (Look.loom && !PcLock.open) Field(query, { query = it }, "Search", Modifier.weight(1f).padding(end = 8.dp)) else Title(if (PcLock.open) "Locked chats" else "Chats", Modifier.weight(1f))
                Btn("+ New") { newChat = true }
                Spacer(Modifier.width(8.dp))
                SoftBtn("↻") { Engine.refreshNow() }
            }
            if (!Look.loom || PcLock.open) Field(query, { query = it }, "Search", Modifier.padding(horizontal = 16.dp).fillMaxWidth())
            if (inboxN > 0 && !PcLock.open) SoftBtn("✅ Approvals: $inboxN waiting", Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp)) { Nav.module = "approvals"; Nav.moduleKey++; Nav.goTab("modules") }
            if (PcLock.open) SoftBtn("‹ Back to chats (lock again)", Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp)) { PcLock.open = false; if (open?.let { o -> o in lockedSet } == true) open = null }
            else if (lockedSet.isNotEmpty()) SoftBtn("🔒 Locked chats (${lockedSet.size})", Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp)) { askPin = {} }
            if (status.isNotEmpty()) Text(status, Modifier.padding(16.dp, 8.dp), color = Look.orangeText, fontSize = 12.sp)
            if (convs.isEmpty()) {
                Text("A new device starts empty: the server only keeps messages that haven't been collected yet. New messages arrive here from now on. " +
                    "To bring your old chats, use your phone's backup (Settings).", Modifier.padding(16.dp), color = Look.soft, fontSize = 13.sp)
            }
            LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
                items(convs, key = { it.id }) { c ->
                    val last = remember(tick, c.id) { Engine.store.messages(c.id).lastOrNull() }
                    val sel = c.id == open
                    if (Look.loom) {
                        LoomChatRow(chatTitle(c), last?.let { (if (c.members.size > 2 && !it.system && it.from != Engine.store.me) Engine.store.name(it.from).substringBefore(' ') + ": " else if (it.from == Engine.store.me) "You: " else "") + preview(it) } ?: "",
                            last?.let { clock(it.at) } ?: "", c.unread, com.jondhale.iteam.LoomColors.pick(c.id), sel, if (c.isGroup) null else Engine.sync.peerOf(c.id)) { open = c.id }
                        return@items
                    }
                    val filled = Look.themeId == "glass" || Look.design == "living" || Look.design == "shape"
                    val white = sel && filled
                    val bgc by animateColorAsState(if (!sel) (if (Look.design == "living" || Look.design == "shape") Look.t.card else Color.Transparent) else if (Look.design == "calm") Look.t.field else if (filled) Look.acc else Look.acc.copy(alpha = if (Look.dark) 0.28f else 0.14f), tween(250))
                    val src = remember { MutableInteractionSource() }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (Look.design == "living" || Look.design == "shape") 3.dp else 1.dp).nudge(src).clip(if (Look.design == "shape") chatRowShape(sel) else RoundedCornerShape(Look.r.dp))
                        .background(bgc).clickable(src, null) { open = c.id }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(chatTitle(c), 44, white)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // 20 Dec 2026: the name gets all the room the time does not need. It shared the row
                                // half-and-half with an empty spacer, so "Accounts team" showed as "Accounts…" with
                                // blank space beside it.
                                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    Text(chatTitle(c), Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = if (white) Color.White else Look.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (!c.isGroup) PlusTick(Engine.sync.peerOf(c.id))
                                }
                                Spacer(Modifier.width(6.dp))
                                last?.let { Text(clock(it.at), fontSize = 11.sp, color = if (white) Color.White.copy(alpha = 0.85f) else Look.soft) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(last?.let { (if (c.members.size > 2 && !it.system && it.from != Engine.store.me) Engine.store.name(it.from).substringBefore(' ') + ": " else if (it.from == Engine.store.me) "You: " else "") + preview(it) } ?: "",
                                    Modifier.weight(1f), color = if (white) Color.White.copy(alpha = 0.85f) else Look.soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (c.unread > 0) Box(Modifier.padding(start = 6.dp).clip(CircleShape).background(if (white) Color.White else Look.acc).padding(horizontal = 7.dp, vertical = 1.dp)) {
                                    Text("${c.unread}", color = if (white) Look.acc else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Box(Modifier.weight(1f).fillMaxHeight().background(t.pane)) {
            val id = open
            if (id == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Pick a chat", color = Look.soft, fontSize = 16.sp) }
            else ChatPane(id, tick, openTasks)
        }
    }
}

/** Read and delivered for my message [m]: true when every other member's receipt is at or after it (same rule as Android). */
internal fun ticksOf(c: com.jondhale.iteam.Conv, m: com.jondhale.iteam.Msg): Pair<Boolean, Boolean> {
    val t = com.jondhale.iteam.SwiftDate.from(m.at) - 1
    val others = c.members.filter { it != Engine.store.me }
    val read = others.isNotEmpty() && others.all { (c.receipts[it]?.get(1) ?: 0.0) >= t }
    val delivered = others.isNotEmpty() && others.all { (c.receipts[it]?.get(0) ?: 0.0) >= t }
    return read to delivered
}

/** My bubble and theirs in the chosen bubble style. */
private fun bubbleShape(mine: Boolean): RoundedCornerShape = if (Look.design == "shape") (if (mine) RoundedCornerShape(26.dp, 7.dp, 26.dp, 26.dp) else RoundedCornerShape(7.dp, 26.dp, 26.dp, 26.dp))
    else if (Look.design == "calm") RoundedCornerShape(16.dp) else if (Look.design == "living") RoundedCornerShape(22.dp) else when (Look.bubble) {
    "classic" -> if (mine) RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp) else RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
    "soft" -> RoundedCornerShape(12.dp)
    else -> RoundedCornerShape(18.dp)
}

/** The chosen chat background drawn behind the messages. */
private fun Modifier.chatBackground(): Modifier = this.drawBehind {
    val c = Look.acc
    when (Look.chatBg) {
        "dots" -> { val step = 18.dp.toPx(); var y = step / 2; while (y < size.height) { var x = step / 2; while (x < size.width) { drawCircle(c.copy(alpha = 0.22f), 1.4.dp.toPx(), Offset(x, y)); x += step }; y += step } }
        "grid" -> { val step = 24.dp.toPx(); var x = 0f; while (x < size.width) { drawLine(c.copy(alpha = 0.10f), Offset(x, 0f), Offset(x, size.height)); x += step }
                    var y = 0f; while (y < size.height) { drawLine(c.copy(alpha = 0.10f), Offset(0f, y), Offset(size.width, y)); y += step } }
        "tint" -> drawRect(Brush.radialGradient(listOf(c.copy(alpha = 0.20f), Color.Transparent), center = Offset(size.width, size.height), radius = size.maxDimension * 0.9f))
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChatPane(id: String, tick: Int, openTasks: () -> Unit) {
    val scope = rememberCoroutineScope()
    val conv = remember(tick, id) { Engine.store.conv(id) }
    val msgs = remember(tick, id) { Engine.store.messages(id).filter { it.showAt == null || it.showAt!! <= System.currentTimeMillis() } }
    val tasks = remember(tick, id) { Engine.store.taskList().filter { it.conv == id && it.status != "done" }.sortedBy { it.due ?: Long.MAX_VALUE }.take(4) }
    val list = rememberLazyListState()
    var text by remember(id) { mutableStateOf("") }
    var replyTo by remember(id) { mutableStateOf<Msg?>(null) }
    var editing by remember(id) { mutableStateOf<Msg?>(null) }
    var forwarding by remember(id) { mutableStateOf<Msg?>(null) }
    var info by remember(id) { mutableStateOf(false) }
    var magic by remember(id) { mutableStateOf(false) }
    var media by remember(id) { mutableStateOf(false) }
    var missed by remember(id) { mutableStateOf(false) }
    if (missed) AiAnswerSheet("What did I miss?", { com.jondhale.iteam.Ai.chatSummary(Engine.store, id) }) { missed = false }
    var groupReport by remember(id) { mutableStateOf(false) }
    if (groupReport) AiAnswerSheet("Group report", { com.jondhale.iteam.GroupAi.report(Engine.store, id) },
        onPost = { t -> bg { Engine.sync.sendText(id, "🤖 Group report\n\n$t") } }) { groupReport = false }
    var taskFrom by remember(id) { mutableStateOf<Msg?>(null) }
    if (magic) MagicMomentSheet(id, text) { magic = false; text = "" }
    if (media) ChatMediaSheet(id) { media = false }
    taskFrom?.let { TaskFromMessageSheet(it) { taskFrom = null } }
    editing?.let { EditMessageSheet(it) { editing = null } }
    forwarding?.let { ForwardSheet(it) { forwarding = null } }
    if (info) GroupInfoSheet(id) { info = false }
    val seen = remember(id) { msgs.map { it.id }.toHashSet() }
    LaunchedEffect(id, msgs.size) { if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size - 1) }
    // Opening the chat, and every new message while it is open, marks it read (blue ticks on the sender's phone).
    LaunchedEffect(id, msgs.size) {
        val had = Engine.store.convs[id]?.unread ?: 0
        withContext(Dispatchers.IO) { runCatching { synchronized(Engine.store) { Engine.store.convs[id]?.unread = 0 }; if (had > 0) Engine.store.save(); Engine.sync.readReceipt(id) } }
        if (had > 0) Engine.tick.intValue++
    }
    fun send() {
        val t = text.trim(); if (t.isEmpty()) return
        text = ""
        scope.launch {
            val rp = replyTo?.id; replyTo = null
            val r = withContext(Dispatchers.IO) { runCatching { Engine.sync.sendText(id, t, replyTo = rp) } }
            r.exceptionOrNull()?.let { Toast.show("Not sent: ${it.message}", ok = false); text = t }
            Engine.tick.intValue++
        }
    }
    val group = (conv?.members?.size ?: 0) > 2
    fun attach() {
        val files = Files.pick("Send files to ${conv?.let { chatTitle(it) } ?: "this chat"}")
        if (files.isEmpty()) return
        Toast.show("Sending ${files.size} file${if (files.size == 1) "" else "s"}…")
        bg { files.forEach { f -> val p = Files.prepare(f); Engine.sync.sendText(id, "", atts = listOf(p.att), files = mapOf(p.blob)) }; Toast.show("Sent") }
    }
    Column(Modifier.fillMaxSize().slideIn(id)) {
        Row(Modifier.padding(20.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(conv?.let { chatTitle(it) } ?: "", 38)
            Spacer(Modifier.width(12.dp))
            Column {
                val peer = remember(id) { if (group) null else Engine.sync.peerOf(id) }
                var seenAt by remember(id) { mutableStateOf(0L) }
                if (peer != null) LaunchedEffect(peer) {
                    while (true) { withContext(Dispatchers.IO) { runCatching { (Engine.sync.cloudKit as? RelayCloud)?.seen(listOf(peer))?.get(peer)?.let { seenAt = it } } }; kotlinx.coroutines.delay(60_000) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(conv?.let { chatTitle(it) } ?: "", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Look.ink)
                    PlusTick(peer)
                }
                val online = seenAt > 0 && System.currentTimeMillis() - seenAt < 180_000
                Text((if (group) "${conv?.members?.size} members" else if (online) "🟢 online" else if (seenAt > 0) "last seen " + (if (dateText(seenAt) == dateText(System.currentTimeMillis())) "today" else dateText(seenAt)) + " at " + hm(seenAt) else "Direct chat") +
                    " · right-click a message for reply, react, forward, edit, delete", fontSize = 12.sp, color = Look.soft)
            }
            Spacer(Modifier.width(12.dp))
            val muted = remember(tick, id) { isMuted(id) }
            val chatLocked = remember(tick, id) { PcLock.isLocked(id) }
            var lockAsk by remember(id) { mutableStateOf(false) }
            if (lockAsk) LockPinSheet(if (chatLocked) "Unlock this chat" else "Lock this chat", { lockAsk = false }) {
                lockAsk = false; PcLock.setLocked(id, !chatLocked)
                Toast.show(if (chatLocked) "Chat unlocked" else "Chat locked — it's under 🔒 Locked chats, behind your PIN") }
            val xoPeer = remember(id) { Engine.sync.peerOf(id) }
            // The buttons wrap onto a second line instead of running off the edge (20 Dec 2026).
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SoftBtn(if (muted) "🔕 Muted" else "🔔 Mute") { setMuted(id, !muted) }
                SoftBtn(if (chatLocked) "🔓 Unlock" else "🔒 Lock") { lockAsk = true }
                if (xoPeer != null && !id.startsWith("s_")) SoftBtn("🎮 X and O") {
                    bg { Engine.sync.gameInvite(id, xoPeer) }; Toast.show("Challenge sent — play it in Modules → Rooms & Games → Games") }
                if (com.jondhale.iteam.AiSettings.enabled(Engine.store)) SoftBtn("✨ What did I miss?") { missed = true }
                if (conv != null && conv.isGroup && com.jondhale.iteam.GroupAi.isOn(Engine.store, id) && com.jondhale.iteam.AiSettings.allows(Engine.store, com.jondhale.iteam.AiFeature.GROUP))
                    SoftBtn("📊 Group report") { groupReport = true }
                SoftBtn("Media") { media = true }
                SoftBtn("Export PDF") { exportChatPdf(id) }
                if (conv != null && conv.id.startsWith("g_")) SoftBtn("Group info") { info = true }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Look.line))
        if (tasks.isNotEmpty()) {
            Row(Modifier.padding(20.dp, 10.dp)) { tasks.forEach { tk -> Chip(tk.title.take(32) + (tk.due?.let { " · " + day(it).substringBeforeLast(' ') } ?: ""), false) { openTasks() } } }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Look.line))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // Chat box theme (same scenes as the phones' chat themes; free on the PC).
            val cs = if (Look.chatScene == "home") Look.scene.ifEmpty { "" } else Look.chatScene
            if (Look.loom) LoomSpine(id, Modifier.fillMaxSize().padding(horizontal = 24.dp))
            else if (cs.isNotEmpty()) {
                ThemeScene(cs, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(if (Look.dark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.12f)))
            }
            LazyColumn(Modifier.fillMaxSize().then(if (Look.loom) Modifier else Modifier.chatBackground()).padding(horizontal = 24.dp), state = list, verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 16.dp)) {
                items(msgs, key = { it.id }) { m ->
                    val fresh = m.id !in seen
                    if (m.system) {
                        Text(m.text, Modifier.fillMaxWidth().then(if (Look.loom) Modifier.wrapContentWidth().background(Look.loomColors.bg) else Modifier).padding(vertical = 2.dp, horizontal = 8.dp).then(if (fresh) Modifier.enter() else Modifier), textAlign = TextAlign.Center, color = Look.soft, fontSize = 12.sp)
                    } else if (Look.loom && !m.deleted && m.card?.startsWith("task:") == true) {
                        LoomKnotCard(m.text.ifBlank { "This became a task" } + "  See the thread", com.jondhale.iteam.LoomColors.pick(m.card!!.removePrefix("task:")), openTasks)
                    } else {
                        val mine = m.from == Engine.store.me
                        val sk = Look.skin; val soft = Look.bubble == "soft" && sk == null
                        val loom = Look.loom
                        val bubbleBg = if (loom) Color.Transparent else if (sk != null) (if (mine) sk.mine else Look.t.theirs) else if (mine) (if (soft) Look.acc.copy(alpha = if (Look.dark) 0.32f else 0.16f) else Look.acc) else Look.t.theirs
                        val ink = if (loom) Look.ink else if (sk != null && mine) sk.mineInk else if (mine) (if (soft) (if (Look.dark) Color.White else Look.acc) else Color.White) else Look.t.theirsInk
                        // In Loom the words hang on the thread in the middle: theirs to its left, mine to its right.
                        Row(Modifier.fillMaxWidth().then(if (loom) Modifier.padding(vertical = 5.dp).loomStitch(mine, fresh, if (mine) Look.ink else Look.loomColors.thread[com.jondhale.iteam.LoomColors.pick(id)]) else Modifier)) {
                        if (loom && mine) Spacer(Modifier.weight(1f))
                        Column(Modifier.weight(1f).then(if (loom) (if (mine) Modifier.padding(start = 40.dp) else Modifier.padding(end = 40.dp)) else Modifier).then(if (fresh) Modifier.enter() else Modifier),
                            horizontalAlignment = if (mine != loom) Alignment.End else Alignment.Start) {
                            androidx.compose.foundation.ContextMenuArea(items = { messageMenu(m, mine, { replyTo = m }, { forwarding = m }, { editing = m }, { taskFrom = m }) }) {
                            Column(Modifier.widthIn(max = 520.dp).clip(bubbleShape(mine)).background(bubbleBg)
                                .pointerInput(m.id) { detectTapGestures(onDoubleTap = { replyTo = m }) }.padding(14.dp, 9.dp)) {
                                if (!mine && group) Text(Engine.store.name(m.from), color = if (loom) Look.loomColors.text[com.jondhale.iteam.LoomColors.pick(m.from)] else if (Look.design == "shape") ink else Look.accText, fontSize = if (loom) 13.5.sp else 12.sp, fontWeight = FontWeight.SemiBold, modifier = if (loom) Modifier.align(Alignment.End) else Modifier)
                                m.replyTo?.let { rid -> msgs.firstOrNull { it.id == rid } }?.let { q ->
                                    Column(Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.08f)).padding(8.dp, 4.dp)) {
                                        Text(Engine.store.name(q.from), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ink)
                                        Text(preview(q), fontSize = 12.sp, color = ink.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                m.atts.forEach { att -> AttachmentView(att, ink) }
                                if (m.text.isNotBlank() || m.atts.isEmpty()) Text(if (m.deleted) "Message deleted" else m.text, color = ink, fontSize = if (loom) 17.sp else 14.sp, lineHeight = if (loom) 23.sp else 20.sp, textAlign = if (loom && !mine) TextAlign.End else TextAlign.Start, modifier = if (loom && !mine) Modifier.align(Alignment.End) else Modifier)
                                Row(Modifier.align(if (loom && mine) Alignment.Start else Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                                    Text(clock(m.at) + if (m.edited) " · edited" else "", color = if (sk != null && !loom) ink.copy(alpha = 0.78f) else if (mine && !soft && !loom) Color.White.copy(alpha = 0.8f) else Look.soft, fontSize = if (loom) 12.5.sp else 10.sp)
                                    // 20 Dec 2026: delivered / read ticks like the phones (✓ sent, ✓✓ delivered, blue ✓✓ read by everyone).
                                    if (mine && conv != null && !m.deleted) {
                                        val (read, delivered) = ticksOf(conv, m)
                                        Text(if (read || delivered) " ✓✓" else " ✓", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                            color = if (sk != null && !loom) (if (read) (if (sk.mine.luminance() > 0.4f) Color(0xFF0B6BC2) else Color(0xFF7DF9FF)) else ink.copy(alpha = 0.78f)) else if (read) (if (soft || (loom && !Look.dark)) Color(0xFF1E88E5) else Color(0xFF7DF9FF)) else if (!soft && !loom) Color.White.copy(alpha = 0.8f) else Look.soft)
                                    }
                                }
                            }
                            }
                            if (m.reactions.isNotEmpty()) Text(m.reactions.values.groupingBy { it }.eachCount().entries.joinToString("  ") { (e, n) -> if (n > 1) "$e $n" else e },
                                Modifier.padding(top = 2.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).padding(8.dp, 3.dp), fontSize = 13.sp, color = Look.ink)
                        }
                        if (loom && !mine) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        replyTo?.let { q ->
            Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 0.dp).clip(RoundedCornerShape(10.dp)).background(Look.accTint).padding(10.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Replying to ${Engine.store.name(q.from)}", fontSize = 11.sp, color = Look.accText, fontWeight = FontWeight.SemiBold)
                    Text(preview(q), fontSize = 12.sp, color = Look.ink, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                SoftBtn("✕") { replyTo = null }
            }
        }
        if (Voice.forChat == id) RecordingBar(id)
        else Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp, 16.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftBtn("📎") { attach() }; Spacer(Modifier.width(6.dp)); SoftBtn("✨") { magic = true }
            if (conv?.mayUse("voice", Engine.store.me) != false) {
                Spacer(Modifier.width(6.dp))
                SoftBtn("🎤") {
                    if (Voice.forChat != null) Toast.show("A voice note is already being recorded in another chat.", ok = false)
                    else Voice.start(id)?.let { Toast.show(it, ok = false) }
                }
            }
            Spacer(Modifier.width(8.dp))
            Field(text, { text = it }, "Type a message and press Enter", Modifier.weight(1f).onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.Enter && !it.isShiftPressed && (it.isCtrlPressed || PcPrefs.on("chat.enterSends"))) { send(); true } else false
            }, singleLine = false)
            Spacer(Modifier.width(10.dp))
            Btn("Send", enabled = text.isNotBlank()) { send() }
        }
    }
}

/** Opens an Android backup file and puts its chats and records on this PC. */
@Composable
internal fun RestoreButton() {
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf<java.io.File?>(null) }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 16.dp)) {
        OutlinedButton({
            val ch = javax.swing.JFileChooser().apply { dialogTitle = "Choose your iTeam backup file, or the \"iTeam Backup\" folder of a PC's second backup"; fileSelectionMode = javax.swing.JFileChooser.FILES_AND_DIRECTORIES }
            if (ch.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) { file = ch.selectedFile; note = "" }
        }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text(if (file == null) "Restore from a backup file (phone or PC)" else file!!.name, maxLines = 1) }
        if (file != null && !done) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(pass, { pass = it }, label = { Text("Backup password") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            Spacer(Modifier.height(8.dp))
            Button({
                busy = true; note = "Opening the backup… (a big one takes a few minutes)"
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { val f = file!!; if (f.isDirectory) PcRestore.restoreFolder(f, pass) else f.inputStream().buffered().use { PcRestore.restore(it, pass) } } }
                    busy = false
                    r.fold({ done = true; note = "Done. Close iTeam and open it again to see your chats." }, { note = it.message ?: "Couldn't open the backup." })
                }
            }, Modifier.fillMaxWidth(), enabled = !busy && pass.isNotEmpty(), shape = RoundedCornerShape(14.dp)) { Text(if (busy) "Restoring…" else "Restore") }
        }
        if (done) { Spacer(Modifier.height(8.dp)); Button({ kotlin.system.exitProcess(0) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("Close iTeam") } }
        if (note.isNotEmpty()) Text(note, Modifier.padding(top = 8.dp), color = if (done) Glass.accent else Color(0xFFB26A00), fontSize = 12.sp)
        Text("From an Android phone: iTeam → Settings → Backup (download the file to this PC first). From a PC: Settings → Storage & backup → Save backup to a file, or choose the \"iTeam Backup\" folder of the second backup (the full copy). " +
            "Restoring replaces what iTeam has on this PC now with what's in the backup.",
            Modifier.padding(top = 8.dp), color = Glass.soft, fontSize = 11.sp)
    }
}



/** Theme, colour scheme, app background, chat bubbles and chat background: each changes the whole app at once. */
@Composable
internal fun Appearance() {
    val ring: @Composable (Boolean) -> Modifier = { on -> if (on) Modifier.border(3.dp, Look.acc, RoundedCornerShape(12.dp)) else Modifier.border(1.dp, Look.line, RoundedCornerShape(12.dp)) }
    LoomCard()
    Spacer(Modifier.height(16.dp))
    FreeDesignCards()
    Spacer(Modifier.height(16.dp))
    if (Look.skin != null) {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("${Look.t.name} brings its own colours, letters, background and chat look, so those choices are not shown. Pick a theme below to go back to them.", color = Look.soft, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(Look.calm, { Look.chooseCalm(it) }); Text("Calm motion (fewer animations, for slow PCs)", color = Look.ink, fontSize = 13.sp) }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    Row {
        GlassCard(Modifier.weight(1f).enter()) {
            Column(Modifier.padding(16.dp)) {
                CardTitle(if (Look.skin != null) "Go back to" else "Classic themes"); Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Look.themes.forEach { th ->
                        val wall = Look.w
                        Column(Modifier.weight(1f).androidxClick { Look.setTheme(th.id); Toast.show("Theme: ${th.name}") }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth().height(74.dp).then(ring(Look.themeId == th.id)).clip(RoundedCornerShape(12.dp)).background(if (th.dark) wall.baseDark else wall.base).padding(10.dp)) {
                                Row(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(if (th.dark) Color(0xCC1E1E28) else th.win.copy(alpha = 0.9f)).padding(6.dp)) {
                                    Box(Modifier.width(16.dp).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(if (th.dark) Color(0x1FFFFFFF) else Color(0x14000000)))
                                    Spacer(Modifier.width(5.dp))
                                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
                                        Box(Modifier.fillMaxWidth(0.6f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(th.theirs)); Spacer(Modifier.height(4.dp))
                                        Box(Modifier.fillMaxWidth(0.5f).height(8.dp).align(Alignment.End).clip(RoundedCornerShape(4.dp)).background(Look.acc))
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(th.name, fontSize = 12.sp, color = if (Look.themeId == th.id) Look.accText else Look.soft, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        if (Look.skin == null) Spacer(Modifier.width(16.dp))
        if (Look.skin == null) GlassCard(Modifier.weight(1f).enter(60)) {
            Column(Modifier.padding(16.dp)) {
                CardTitle("Colour scheme"); Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Look.accents.forEach { a ->
                        val on = Look.accentId == a.id
                        val s by animateFloatAsState(if (on) 1.12f else 1f, spring(dampingRatio = 0.5f))
                        Column(Modifier.width(54.dp).androidxClick { Look.setAccent(a.id); Toast.show("Colour scheme: ${a.name}") }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(36.dp).graphicsLayer { scaleX = s; scaleY = s }.then(if (on) Modifier.border(3.dp, Look.t.card, CircleShape).padding(3.dp) else Modifier)
                                .clip(CircleShape).background(a.hex))
                            Spacer(Modifier.height(5.dp))
                            Text(a.name, fontSize = 11.sp, color = if (on) Look.accText else Look.soft)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(Look.calm, { Look.chooseCalm(it) })
                    Text("Calm motion (fewer animations, for slow PCs)", color = Look.ink, fontSize = 13.sp)
                }
            }
        }
    }
    if (Look.skin != null) return
    Spacer(Modifier.height(16.dp))
    GlassCard(Modifier.fillMaxWidth().enter(120)) {
        Column(Modifier.padding(16.dp)) {
            CardTitle("App background")
            Text("Shows behind the whole app — every module, not only chats.", color = Look.soft, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Look.walls.forEach { w ->
                    val on = Look.wallId == w.id
                    val cols = if (Look.dark) w.cd else w.c
                    Column(Modifier.weight(1f).androidxClick { Look.setWall(w.id); Toast.show("App background: ${w.name}") }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(58.dp).then(ring(on)).clip(RoundedCornerShape(12.dp)).background(if (Look.dark) w.baseDark else w.base)
                            .drawBehind {
                                drawCircle(Brush.radialGradient(listOf(cols[0], Color.Transparent), Offset(size.width * 0.15f, size.height * 0.2f), size.width * 0.7f), size.width, Offset(size.width * 0.15f, size.height * 0.2f))
                                drawCircle(Brush.radialGradient(listOf(cols[1], Color.Transparent), Offset(size.width * 0.9f, size.height * 0.9f), size.width * 0.7f), size.width, Offset(size.width * 0.9f, size.height * 0.9f))
                                drawCircle(Brush.radialGradient(listOf(cols[2], Color.Transparent), Offset(size.width * 0.7f, size.height * 0.1f), size.width * 0.5f), size.width, Offset(size.width * 0.7f, size.height * 0.1f))
                            })
                        Spacer(Modifier.height(5.dp))
                        Text(w.name, fontSize = 11.sp, color = if (on) Look.accText else Look.soft)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    SceneGallery("Home screen themes — free on the PC",
        "Behind the whole app, every module. Wonders of the World, Wonders II, Incredible India, Festivals and more — the scene follows your clock from dawn to night.",
        (if (com.jondhale.iteam.Festive.active()) listOf(com.jondhale.iteam.Festive.SLUG to "Christmas and New Year (until 15 January)") else emptyList()) +
            listOf("" to "Colour lights") + com.jondhale.iteam.SceneSpecs.walls.map { it.slug to it.name }, Look.shownScene, 140) { v -> Look.chooseScene(v); Toast.show(if (v.isEmpty()) "Home theme off" else "Home theme on") }
    var tour by remember { mutableStateOf(false) }
    val pack = if (com.jondhale.iteam.Wonders.isPack(Look.scene)) Look.scene else com.jondhale.iteam.Wonders.SLUG
    Row(Modifier.padding(top = 8.dp)) { SoftBtn("▶ " + com.jondhale.iteam.Wonders.pack(pack).name + " · play the whole day") { tour = true } }
    if (tour) com.jondhale.iteam.WonderTour(pack) { tour = false }
    Spacer(Modifier.height(16.dp))
    SceneGallery("Chat box themes — free on the PC",
        "Behind the messages in every chat. Pick a chat theme, the same as the home screen, or a pattern below.",
        listOf("" to "Pattern", "home" to "Same as home") + com.jondhale.iteam.SceneSpecs.boxes.map { "box:" + it.slug to it.name } +
            com.jondhale.iteam.SceneSpecs.walls.map { "wall:" + it.slug to it.name }, Look.chatScene, 220) { v -> Look.chooseChatScene(v); Toast.show("Chat theme saved") }
    Spacer(Modifier.height(16.dp))
    Row {
        GlassCard(Modifier.weight(1f).enter(180)) {
            Column(Modifier.padding(16.dp)) {
                CardTitle("Chat bubbles"); Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Look.bubbleStyles.forEach { (id, name) ->
                        val on = Look.bubble == id
                        val mineShape = when (id) { "classic" -> RoundedCornerShape(12.dp, 12.dp, 3.dp, 12.dp); "soft" -> RoundedCornerShape(10.dp); else -> RoundedCornerShape(14.dp) }
                        val theirShape = when (id) { "classic" -> RoundedCornerShape(12.dp, 12.dp, 12.dp, 3.dp); "soft" -> RoundedCornerShape(10.dp); else -> RoundedCornerShape(14.dp) }
                        Column(Modifier.weight(1f).androidxClick { Look.chooseBubble(id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Column(Modifier.fillMaxWidth().height(70.dp).then(ring(on)).clip(RoundedCornerShape(12.dp)).background(Look.t.pane).padding(10.dp), verticalArrangement = Arrangement.Center) {
                                Text("Hello", Modifier.clip(theirShape).background(Look.t.theirs).padding(8.dp, 3.dp), fontSize = 10.sp, color = Look.t.theirsInk)
                                Spacer(Modifier.height(5.dp))
                                Text("Hi there", Modifier.align(Alignment.End).clip(mineShape).background(if (id == "soft") Look.acc.copy(alpha = if (Look.dark) 0.32f else 0.16f) else Look.acc).padding(8.dp, 3.dp),
                                    fontSize = 10.sp, color = if (id == "soft") (if (Look.dark) Color.White else Look.acc) else Color.White)
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(name, fontSize = 11.sp, color = if (on) Look.accText else Look.soft)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        GlassCard(Modifier.weight(1f).enter(220)) {
            Column(Modifier.padding(16.dp)) {
                CardTitle("Chat background"); Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Look.chatBackgrounds.forEach { (id, name) ->
                        val on = Look.chatBg == id
                        Column(Modifier.weight(1f).androidxClick { Look.chooseChatBg(id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth().height(70.dp).then(ring(on)).clip(RoundedCornerShape(12.dp)).background(Look.t.pane).drawBehind {
                                val c = Look.acc
                                when (id) {
                                    "dots" -> { val st = 14.dp.toPx(); var y = st / 2; while (y < size.height) { var x = st / 2; while (x < size.width) { drawCircle(c.copy(alpha = 0.3f), 1.3.dp.toPx(), Offset(x, y)); x += st }; y += st } }
                                    "grid" -> { val st = 16.dp.toPx(); var x = 0f; while (x < size.width) { drawLine(c.copy(alpha = 0.15f), Offset(x, 0f), Offset(x, size.height)); x += st }
                                                var y = 0f; while (y < size.height) { drawLine(c.copy(alpha = 0.15f), Offset(0f, y), Offset(size.width, y)); y += st } }
                                    "tint" -> drawRect(Brush.radialGradient(listOf(c.copy(alpha = 0.3f), Color.Transparent), Offset(size.width, size.height), size.maxDimension))
                                }
                            })
                            Spacer(Modifier.height(5.dp))
                            Text(name, fontSize = 11.sp, color = if (on) Look.accText else Look.soft)
                        }
                    }
                }
            }
        }
    }
}

/** The window: a frosted glass pane over the app background, with the module rail on the left. */
@Composable
fun Shell(startTab: String = "chats", startChat: String? = null) {
    var tab by remember { mutableStateOf(startTab) }
    LaunchedEffect(Unit) { Nav.goTab = { tab = it } }
    val tick by Engine.tick
    val unread = remember(tick) { synchronized(Engine.store) { Engine.store.convs.values.sumOf { it.unread } } }
    val me = Engine.store.me
    val openTasks = remember(tick) { Engine.store.taskList().count { it.status != "done" && (me in it.assignees || it.assignees.isEmpty()) } }
    val t = Look.t
    // Today (20 Dec 2026): the live dashboard — what to decide, what needs attention, the schedule, who is present.
    val todayCount by produceState(0, tick) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        runCatching { Engine.sync.today().let { it.decide.size + it.attention.size } }.getOrDefault(0) } }
    val tabs = listOf(Triple("today", "Today", "M12 7a5 5 0 1 0 0 10a5 5 0 1 0 0-10M12 2v2M12 20v2M2 12h2M20 12h2M5 5l1.5 1.5M17.5 17.5L19 19M5 19l1.5-1.5M17.5 6.5L19 5") to todayCount,
        Triple("chats", "Chats", "M4 5h16v10H9l-5 4z") to unread, Triple("tasks", "Tasks", "M5 12l4 4 10-10") to openTasks,
        Triple("attendance", "Attendance", "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0-16M12 8v4l3 2") to 0, Triple("finance", "Finance", "M7 5h10M7 9h10M9 5c5 0 5 8 0 8H7l7 6") to 0,
        Triple("law", "Law", "M12 3v18M5 7h14M7 7l-3 7h6zM17 7l-3 7h6zM8 21h8") to 0,
        Triple("roster", "Roster", "M4 6h16v14H4zM4 10h16M9 6V3M15 6V3M8 14h3M13 14h3M8 17h3") to 0,
        Triple("modules", "Modules", "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z") to 0,
        Triple("settings", "Settings", "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1") to 0)
    val idx = tabs.indexOfFirst { it.first.first == tab }.coerceAtLeast(0)
    val pillY by animateDpAsState((66 + idx * 64).dp, spring(dampingRatio = 0.6f, stiffness = 380f))
    val winBg by animateColorAsState(t.win, tween(600))
    if (Look.skin != null) {
        val pages: @Composable () -> Unit = { androidx.compose.animation.Crossfade(tab, animationSpec = tween(if (Look.calm) 1 else 320)) { ShellPage(it, startChat) } }
        val list = tabs.map { DesignTab(it.first.first, it.first.second, it.first.third, it.second) }
        Box(Modifier.fillMaxSize()) {
            when (Look.design) {
                "loom" -> LoomShell(tabs.map { Triple(it.first.first, it.first.second, it.second) }, tab, loomHeading(tab), { tab = it }, pages)
                "living" -> LivingShell(list, tab, { tab = it }, pages)
                "shape" -> ShapeShell(list, tab, { tab = it }, pages)
                else -> CalmShell(list, tab, { tab = it }, pages)
            }
            ToastHost(Modifier.align(Alignment.BottomCenter).padding(bottom = if (Look.design == "living") 110.dp else 40.dp))
        }
        return
    }
    Box(Modifier.fillMaxSize().padding(14.dp)) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape((t.r + 6).dp)).background(winBg).border(1.dp, t.winLine, RoundedCornerShape((t.r + 6).dp))) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(92.dp).fillMaxHeight().background(t.rail)) {
                    Box(Modifier.fillMaxWidth().padding(top = 12.dp).enter(0), contentAlignment = Alignment.TopCenter) { Logo(44) }
                    Box(Modifier.offset(10.dp, pillY).size(72.dp, 60.dp).clip(RoundedCornerShape(t.r.dp)).background(t.railSel))
                    Column(Modifier.fillMaxSize().padding(top = 66.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        tabs.forEachIndexed { ti, (info, badge) ->
                            val (id, label, d) = info
                            val on = id == tab
                            val src = remember { MutableInteractionSource() }
                            val col by animateColorAsState(if (on) Look.accText else Look.soft, tween(250))
                            Box(Modifier.size(72.dp, 60.dp).enterFromLeft(150 + ti * 85).springy(src).clickable(src, null) { tab = id }, contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(PathIcon.of(d), label, Modifier.size(22.dp), tint = col)
                                    Spacer(Modifier.height(4.dp))
                                    Text(label, fontSize = 10.5.sp, color = col, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false)
                                }
                                if (badge > 0) Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 12.dp).clip(CircleShape).background(Color(0xFFFF3B30)).padding(horizontal = 5.dp)) {
                                    Text(if (badge > 99) "99+" else "$badge", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
                androidx.compose.animation.AnimatedContent(tab, Modifier.weight(1f).fillMaxHeight(), transitionSpec = {
                    if (Look.calm) androidx.compose.animation.fadeIn(tween(1)) togetherWith androidx.compose.animation.fadeOut(tween(1))
                    else (androidx.compose.animation.fadeIn(tween(320, 80)) + androidx.compose.animation.slideInVertically(tween(420, easing = Look.springOut)) { it / 14 } +
                        androidx.compose.animation.scaleIn(tween(420, easing = Look.springOut), 0.97f)) togetherWith androidx.compose.animation.fadeOut(tween(160))
                }, label = "page") { tab ->
                ShellPage(tab, startChat)
                }
            }
        }
        ToastHost(Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp))
    }
}

@Composable
private fun ShellPage(tab: String, startChat: String?) {
    Box(Modifier.fillMaxSize()) {
        when (tab) {
            "today" -> TodayTab()
            "tasks" -> WithConnected("tasks") { TasksTab() }
            "attendance" -> WithConnected("attendance") { AttendanceTab() }
            "finance" -> WithConnected("finance") { FinanceTab() }
            "law" -> WithConnected("legal") { LawTab() }
            "roster" -> RosterTab()
            "modules" -> ModulesTab()
            "settings" -> SettingsHome()
            else -> key(Nav.chatKey) { ChatsHome(Nav.chat ?: startChat) { Nav.goTab("tasks") } }
        }
    }
}

/** Thin line icons from an SVG path (24×24), like the phone apps' symbols. */
object PathIcon {
    private val cache = HashMap<String, androidx.compose.ui.graphics.vector.ImageVector>()
    fun of(d: String) = cache.getOrPut(d) {
        androidx.compose.ui.graphics.vector.ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toNodes(), fill = null,
                stroke = androidx.compose.ui.graphics.SolidColor(Color.Black), strokeLineWidth = 1.8f,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round).build()
    }
}


/** A file or photo in a message: a picture preview when there is one, else its name and size. Click opens it. */
@Composable
fun AttachmentView(att: com.jondhale.iteam.Att, ink: Color) {
    if (att.kind == "audio") { VoiceBubble(att, ink); return }
    val thumb = remember(att.id) { att.thumb?.let { runCatching { org.jetbrains.skia.Image.makeFromEncoded(com.jondhale.iteam.E2E.unb64(it)).toComposeImageBitmap() }.getOrNull() } }
    // 19 Dec 2026: the full photo loads by itself (the chat used to show only the small preview), retrying a few times
    // if the sender's upload is still finishing.
    var full by remember(att.id) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    if (att.kind == "image") LaunchedEffect(att.id) {
        for (wait in listOf(0L, 3_000L, 8_000L, 20_000L)) {
            if (wait > 0) kotlinx.coroutines.delay(wait)
            val img = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { org.jetbrains.skia.Image.makeFromEncoded(Files.local(att).readBytes()).toComposeImageBitmap() }.getOrNull()
            }
            if (img != null) { full = img; break }
        }
    }
    val shown = full ?: thumb
    if (shown != null) {
        androidx.compose.foundation.Image(shown, att.name, Modifier.padding(bottom = 4.dp).widthIn(max = 300.dp).heightIn(max = 220.dp).clip(RoundedCornerShape(10.dp))
            .androidxClick { Files.open(att) }, contentScale = androidx.compose.ui.layout.ContentScale.Fit)
    } else {
        Row(Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.08f)).androidxClick { Files.open(att) }.padding(10.dp, 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("📄", fontSize = 18.sp); Spacer(Modifier.width(8.dp))
            Column { Text(att.name, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Files.size(att.size) + " · click to open", color = ink.copy(alpha = 0.7f), fontSize = 11.sp) }
        }
    }
}


/** Jumps between modules (e.g. "Open chat" on a task). */
object Nav {
    var goTab: (String) -> Unit = {}
    var chat: String? by mutableStateOf(null)
    var chatKey by mutableIntStateOf(0)
    fun openChat(id: String) { chat = id; chatKey++; goTab("chats") }
    /** A module to open in the Modules tab ("Connected to"). */
    var module: String? by mutableStateOf(null)
    var moduleKey by mutableIntStateOf(0)
}


/** A gallery of theme scenes (small pictures painted by the same code as the phones). All free on the PC. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SceneGallery(title: String, about: String, items: List<Pair<String, String>>, selected: String, delay: Int, onPick: (String) -> Unit) {
    GlassCard(Modifier.fillMaxWidth().enter(delay)) {
        Column(Modifier.padding(16.dp)) {
            CardTitle(title)
            Text(about, color = Look.soft, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.forEach { (key, name) ->
                    val on = selected == key
                    Column(Modifier.width(96.dp).androidxClick { onPick(key) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(96.dp, 120.dp).clip(RoundedCornerShape(12.dp)).border(if (on) 3.dp else 1.dp, if (on) Look.acc else Look.line, RoundedCornerShape(12.dp))
                            .background(Look.t.pane)) {
                            val layers = when {
                                key.isEmpty() || key == "home" || key == com.jondhale.iteam.Festive.SLUG -> null
                                key.startsWith("box:") -> com.jondhale.iteam.SceneSpecs.box[key.removePrefix("box:")]
                                else -> com.jondhale.iteam.SceneSpecs.wallLayers(key.removePrefix("wall:"))
                            }
                            if (layers != null) androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { paintScene(layers, size.width.toDouble(), size.height.toDouble(), 3.0) }
                            else if (key == com.jondhale.iteam.Festive.SLUG) com.jondhale.iteam.FestiveBackdrop(Modifier.fillMaxSize(), Look.dark, still = true)
                            else Text(if (key == "home") "🏠" else "◌", Modifier.align(Alignment.Center), fontSize = 26.sp, color = Look.soft)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(name, fontSize = 11.sp, color = if (on) Look.accText else Look.soft, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** The blue ✓ next to a name: iTeam Plus (a supporter badge bought on the iPhone) or the chairman, as on the phones. */
@Composable
fun PlusTick(user: String?) {
    val t = Chairman.of(user)
    if (t == null && !PlusUsers.has(user)) return
    Spacer(Modifier.width(5.dp))
    Box(Modifier.size(16.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF1D9BF0)), contentAlignment = Alignment.Center) {
        Text("✓", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
    if (t != null) { Spacer(Modifier.width(4.dp)); Text(t, color = Color(0xFF1D9BF0), fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
}
