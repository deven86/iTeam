package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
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
import com.jondhale.iteam.Conv
import com.jondhale.iteam.Msg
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
            if (!askPin) {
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
                OutlinedButton({ note = "Apple sign-in on Windows needs one more setup step in your Apple Developer account. Use Google for now." },
                    Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp)) { Text("Continue with Apple") }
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

private fun title(c: Conv): String {
    if (c.title.isNotBlank()) return c.title
    if (c.id.startsWith("s_")) return "Notes to self"
    val other = Engine.sync.peerOf(c.id) ?: return "Chat"
    return Engine.store.name(other)
}

private fun preview(m: Msg): String = when {
    m.deleted -> "Message deleted"
    m.text.isNotBlank() -> m.text
    m.atts.isNotEmpty() -> "📎 " + m.atts.first().name
    else -> ""
}

private fun clock(ms: Long): String {
    val f = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
    val same = f.format(Date()) == f.format(Date(ms))
    return SimpleDateFormat(if (same) "h:mm a" else "d MMM", Locale.getDefault()).format(Date(ms))
}

@Composable
fun ChatsHome() {
    val tick by Engine.tick
    val status by Engine.status
    var open by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val convs = remember(tick, query) {
        synchronized(Engine.store) { Engine.store.convs.values.filter { !it.left }.map { it.copy() } }
            .filter { query.isBlank() || title(it).contains(query, true) }
            .sortedByDescending { it.updated }
    }
    Row(Modifier.fillMaxSize().padding(16.dp)) {
        GlassCard(Modifier.width(340.dp).fillMaxHeight()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.padding(16.dp, 16.dp, 16.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Chats", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Glass.ink, modifier = Modifier.weight(1f))
                    TextButton({ Engine.refreshNow() }) { Text("Refresh") }
                }
                OutlinedTextField(query, { query = it }, placeholder = { Text("Search") }, singleLine = true,
                    modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                if (status.isNotEmpty()) Text(status, Modifier.padding(12.dp, 6.dp), color = Color(0xFFB26A00), fontSize = 12.sp)
                if (convs.isEmpty()) {
                    Text("A new device starts empty: the server only keeps messages that haven't been collected yet. " +
                        "New messages arrive here from now on. To bring your old chats, use your phone's backup:",
                        Modifier.padding(16.dp, 10.dp, 16.dp, 6.dp), color = Glass.soft, fontSize = 13.sp)
                    RestoreButton()
                }
                LazyColumn(Modifier.fillMaxSize().padding(top = 6.dp)) {
                    items(convs, key = { it.id }) { c ->
                        val last = remember(tick, c.id) { Engine.store.messages(c.id).lastOrNull() }
                        val sel = c.id == open
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (sel) Glass.accent.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { open = c.id }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Initials(title(c))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(title(c), fontWeight = FontWeight.SemiBold, color = Glass.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(last?.let { (if (c.members.size > 2 && !it.system) Engine.store.name(it.from) + ": " else "") + preview(it) } ?: "",
                                    color = Glass.soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                last?.let { Text(clock(it.at), fontSize = 11.sp, color = Glass.soft) }
                                if (c.unread > 0) Box(Modifier.padding(top = 4.dp).clip(CircleShape).background(Glass.accent).padding(horizontal = 7.dp, vertical = 1.dp)) {
                                    Text("${c.unread}", color = Color.White, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        GlassCard(Modifier.weight(1f).fillMaxHeight()) {
            val id = open
            if (id == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Pick a chat", color = Glass.soft, fontSize = 16.sp)
            } else if (id == SETTINGS) SettingsPane() else ChatPane(id, tick)
        }
    }
}

@Composable
private fun Initials(name: String) {
    val letters = name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    Box(Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF5B5BF7), Color(0xFF00B4D8)))), contentAlignment = Alignment.Center) {
        Text(letters, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ChatPane(id: String, tick: Int) {
    val scope = rememberCoroutineScope()
    val conv = remember(tick, id) { Engine.store.conv(id) }
    val msgs = remember(tick, id) { Engine.store.messages(id).filter { it.showAt == null || it.showAt!! <= System.currentTimeMillis() } }
    val list = rememberLazyListState()
    var text by remember(id) { mutableStateOf("") }
    var err by remember(id) { mutableStateOf("") }
    LaunchedEffect(id, msgs.size) { if (msgs.isNotEmpty()) list.scrollToItem(msgs.size - 1) }
    LaunchedEffect(id) {
        withContext(Dispatchers.IO) { runCatching { synchronized(Engine.store) { Engine.store.convs[id]?.unread = 0 }; Engine.store.save(); Engine.sync.readReceipt(id) } }
        Engine.tick.intValue++
    }
    fun send() {
        val t = text.trim(); if (t.isEmpty()) return
        text = ""
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Engine.sync.sendText(id, t) } }
            r.exceptionOrNull()?.let { err = "Not sent: ${it.message}"; text = t }
            Engine.tick.intValue++
        }
    }
    Column(Modifier.fillMaxSize()) {
        Text(conv?.let { title(it) } ?: "", Modifier.padding(18.dp, 16.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Glass.ink)
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), state = list) {
            items(msgs, key = { it.id }) { m ->
                if (m.system) {
                    Text(m.text, Modifier.fillMaxWidth().padding(vertical = 4.dp), textAlign = TextAlign.Center, color = Glass.soft, fontSize = 12.sp)
                } else {
                    val mine = m.from == Engine.store.me
                    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                        Column(Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (mine) Glass.accent else Color.White.copy(alpha = 0.85f)).padding(12.dp, 8.dp)) {
                            if (!mine && (conv?.members?.size ?: 0) > 2) Text(Engine.store.name(m.from), color = Glass.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(preview(m), color = if (mine) Color.White else Glass.ink, fontSize = 14.sp)
                            Text(clock(m.at) + if (m.edited) " · edited" else "", color = if (mine) Color.White.copy(alpha = 0.75f) else Glass.soft, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
        if (err.isNotEmpty()) Text(err, Modifier.padding(horizontal = 16.dp), color = Color(0xFFD32F2F), fontSize = 12.sp)
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, placeholder = { Text("Message") }, shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f).onPreviewKeyEvent {
                    // Enter sends; Shift+Enter makes a new line.
                    if (it.type == KeyEventType.KeyDown && it.key == Key.Enter && !it.isShiftPressed) { send(); true } else false
                })
            Spacer(Modifier.width(8.dp))
            Button({ send() }, shape = RoundedCornerShape(18.dp), enabled = text.isNotBlank()) { Text("Send") }
        }
    }
}


/** Opens an Android backup file and puts its chats and records on this PC. */
@Composable
private fun RestoreButton() {
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf<java.io.File?>(null) }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 16.dp)) {
        OutlinedButton({
            val ch = javax.swing.JFileChooser().apply { dialogTitle = "Choose your iTeam Android backup file" }
            if (ch.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) { file = ch.selectedFile; note = "" }
        }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text(if (file == null) "Bring chats from my Android backup" else file!!.name, maxLines = 1) }
        if (file != null && !done) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(pass, { pass = it }, label = { Text("Backup password") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            Spacer(Modifier.height(8.dp))
            Button({
                busy = true; note = "Opening the backup… (a big one takes a few minutes)"
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { file!!.inputStream().buffered().use { PcRestore.restore(it, pass) } } }
                    busy = false
                    r.fold({ done = true; note = "Done. Close iTeam and open it again to see your chats." }, { note = it.message ?: "Couldn't open the backup." })
                }
            }, Modifier.fillMaxWidth(), enabled = !busy && pass.isNotEmpty(), shape = RoundedCornerShape(14.dp)) { Text(if (busy) "Restoring…" else "Restore") }
        }
        if (done) { Spacer(Modifier.height(8.dp)); Button({ kotlin.system.exitProcess(0) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("Close iTeam") } }
        if (note.isNotEmpty()) Text(note, Modifier.padding(top = 8.dp), color = if (done) Glass.accent else Color(0xFFB26A00), fontSize = 12.sp)
        Text("On the phone: iTeam → Settings → Backup. The file is in Google Drive or wherever you saved it — download it to this PC first.",
            Modifier.padding(top = 8.dp), color = Glass.soft, fontSize = 11.sp)
    }
}


private const val SETTINGS = "__settings"

@Composable
fun SettingsPane() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Text("Settings", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Glass.ink)
        Spacer(Modifier.height(12.dp))
        Text("Signed in as ${Engine.store.myName.ifBlank { "you" }}", color = Glass.ink)
        Text("iTeam for Windows ${Pc.version}", color = Glass.soft, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        StorageCard(canMove = false)
        Spacer(Modifier.height(16.dp))
        Text("Bring older chats from a phone backup", fontWeight = FontWeight.SemiBold, color = Glass.ink)
        Spacer(Modifier.height(6.dp))
        RestoreButton()
    }
}


/** Left rail: the modules on this PC. */
@Composable
fun Shell() {
    var tab by remember { mutableStateOf("chats") }
    val tick by Engine.tick
    val unread = remember(tick) { synchronized(Engine.store) { Engine.store.convs.values.sumOf { it.unread } } }
    val me = Engine.store.me
    val toAccept = remember(tick) { Engine.store.taskList().count { it.status != "done" && it.needsAcceptance && me in it.assignees && it.answer(me) == null } }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(92.dp).fillMaxHeight().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo()
            Spacer(Modifier.height(18.dp))
            listOf(Triple("chats", "💬", "Chats") to unread, Triple("tasks", "☑️", "Tasks") to toAccept,
                Triple("attendance", "🕘", "Attendance") to 0, Triple("settings", "⚙️", "Settings") to 0).forEach { (t, badge) ->
                val (id, icon, label) = t
                Column(Modifier.padding(vertical = 4.dp).width(78.dp).clip(RoundedCornerShape(16.dp))
                    .background(if (tab == id) Color.White.copy(alpha = 0.8f) else Color.Transparent).clickable { tab = id }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        Text(icon, fontSize = 22.sp)
                        if (badge > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-4).dp).clip(CircleShape).background(Red).padding(horizontal = 5.dp)) {
                            Text(if (badge > 99) "99+" else "$badge", color = Color.White, fontSize = 10.sp)
                        }
                    }
                    Text(label, fontSize = 11.sp, color = if (tab == id) Glass.accent else Glass.ink)
                }
            }
        }
        Box(Modifier.weight(1f)) {
            when (tab) {
                "tasks" -> TasksTab()
                "attendance" -> AttendanceTab()
                "settings" -> Box(Modifier.padding(16.dp)) { GlassCard(Modifier.fillMaxSize()) { SettingsPane() } }
                else -> ChatsHome()
            }
        }
    }
}
