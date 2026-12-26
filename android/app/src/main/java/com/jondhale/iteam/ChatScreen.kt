package com.jondhale.iteam

import androidx.compose.ui.zIndex

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.text.withLink
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import java.io.File

val reactionsRow = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(app: AppState, convID: String, onBack: () -> Unit, open: (Page) -> Unit) {
    val ctx = LocalContext.current
    val conv = remember(app.tick, convID) { app.store.conv(convID) } ?: return
    val msgs = remember(app.tick, convID) { app.store.messages(convID) }
    val me = app.store.me
    var text by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<Msg?>(null) }
    var editing by remember { mutableStateOf<Msg?>(null) }
    var actionsFor by remember { mutableStateOf<Msg?>(null) }
    var attachMenu by remember { mutableStateOf(false) }
    var newTask by remember { mutableStateOf(false) }
    var pickOpponent by remember { mutableStateOf(false) }
    var openGame by remember { mutableStateOf<String?>(null) }
    var viewer by remember { mutableStateOf<File?>(null) }
    var extra by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(0) }
    var recording by remember { mutableStateOf(false) }
    val recorder = remember { VoiceRecorder(ctx) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    Notify.foregroundConv = convID
    DisposableEffect(convID) { onDispose { Notify.foregroundConv = null } }

    LaunchedEffect(msgs.size) {
        if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size - 1)
        withContext(Dispatchers.IO) { app.store.markRead(convID); app.sync.readReceipt(convID) }
    }
    LaunchedEffect(convID) { app.hurry() }

    fun sendFiles(prep: suspend () -> List<Media.Prepared>, caption: String = "") {
        sending++
        scope.launch {
            try {
                val p = withContext(Dispatchers.IO) { prep() }
                withContext(Dispatchers.IO) { app.sync.sendText(convID, caption, replyTo?.id, p.map { it.att }, p.associate { it.blob }) }
                replyTo = null; app.hurry(); app.changed()
            } catch (e: AuthNeeded) { app.reconnect = e.redirectURL; app.toast = "Not sent — sign in again (top of the screen), then resend."
            } catch (e: Exception) { app.toast = "Not sent: ${e.message}" }
            sending--
        }
    }
    var wallOpen by remember { mutableStateOf(false) }
    if (wallOpen) WallpaperDialog(app, convID) { wallOpen = false }
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNotEmpty()) sendFiles({ uris.map { Media.file(ctx, it) } })
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) sendFiles({ listOf(Media.file(ctx, uri)) })
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) runCatching { recorder.start(); recording = true }.onFailure { app.toast = "Microphone unavailable" }
    }
    fun startVoice() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            runCatching { recorder.start(); recording = true }.onFailure { app.toast = "Microphone unavailable" }
        } else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    // Presence (iTeam Next): share mine and read theirs every 40 s while the chat is open.
    var peerSeen by remember { mutableStateOf(0L) }
    var recommend by remember { mutableStateOf(false) }
    var missed by remember { mutableStateOf(false) }
    if (missed) AiAnswerDialog(tr("What did I miss?"), { Ai.chatSummary(app.store, convID) }) { missed = false }
    var groupReport by remember { mutableStateOf(false) }
    if (groupReport) AiAnswerDialog(tr("Group report"), { GroupAi.report(app.store, convID) },
        onPost = { t -> app.bg { app.sync.sendText(convID, "🤖 " + tr("Group report") + "\n\n" + t) } }) { groupReport = false }
    if (recommend) {
        val ctxRec = LocalContext.current
        val people = remember(app.tick) { app.store.contacts.values.filter { it.userID != me && it.userID !in conv.members }.sortedBy { it.name.lowercase() } }
        AlertDialog({ recommend = false }, confirmButton = { PlainButton({ recommend = false }) { Text(tr("Cancel")) } },
            title = { Text(tr("Recommend a contact")) },
            text = {
                if (people.isEmpty()) Text(tr("No other contacts to recommend yet."))
                else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(people, key = { it.userID }) { c ->
                        ListItem(modifier = Modifier.clickable { recommend = false; app.run(scope) { app.sync.recommend(c.userID, convID, ctxRec) } },
                            leadingContent = { Avatar(c.name, size = 36, photo = c.photo) }, headlineContent = { Text(c.name) })
                    }
                }
            })
    }
    if (BuildConfig.RELAY && !conv.isGroup) LaunchedEffect(convID) {
        val peer = app.sync.peerOf(convID)
        while (true) {
            withContext(Dispatchers.IO) {
                val rc = RelayCloud(app.store)
                if (app.store.prefBool("shareSeen", true)) runCatching { rc.touchSeen() }
                if (peer != null) runCatching { rc.seen(listOf(peer))[peer]?.let { peerSeen = it } }
            }
            kotlinx.coroutines.delay(40_000)
        }
    }
    val online = peerSeen > 0 && System.currentTimeMillis() - peerSeen < 180_000
    Scaffold(topBar = {
        TopAppBar(title = {
            PersonThemed(app, if (conv.isGroup) null else app.sync.peerOf(convID)) {
            Column(Modifier.clickable(enabled = conv.isGroup) { open(Page.GroupInfo(convID)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(conv.title + (if (conv.isGroup) "" else app.sync.peerOf(conv.id)?.let { app.store.contacts[it]?.nick }.orEmpty().let { n -> if (n.isEmpty()) "" else " · $n" }), fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    NameBadge(if (conv.isGroup) null else app.sync.peerOf(convID))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (online) { Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF34C759))); Spacer(Modifier.width(5.dp)) }
                    Text(when {
                        conv.isGroup -> "${conv.members.size} members · tap for info"
                        online -> "online"
                        peerSeen > 0 -> "last seen " + (if (dateText(peerSeen) == dateText(System.currentTimeMillis())) "today" else dateText(peerSeen)) + " at " + time(peerSeen)
                        else -> "🔒 End-to-end encrypted"
                    }, style = MaterialTheme.typography.labelSmall)
                }
            }
            }
        }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }, actions = {
            IconButton({ newTask = true }) { Icon(Icons.Default.AddTask, "New task") }
            var more by remember { mutableStateOf(false) }
            var confirmDelete by remember { mutableStateOf(false) }
            Box {
                IconButton({ more = true }) { Icon(Icons.Default.MoreVert, "More") }
                DropdownMenu(more, { more = false }) {
                    DropdownMenuItem({ Text(tr(if (conv.timer > 0) "Disappearing messages: on" else "Disappearing messages")) }, { more = false; extra = "timer" },
                        leadingIcon = { Icon(if (conv.timer > 0) Icons.Default.TimerOff else Icons.Default.Timer, null) })
                    if (AiSettings.enabled(app.store)) DropdownMenuItem({ Text(tr("✨ What did I miss?")) }, { more = false; missed = true }, leadingIcon = { Icon(Icons.Default.AutoAwesome, null) })
                    if (conv.isGroup && GroupAi.isOn(app.store, convID) && AiSettings.allows(app.store, AiFeature.GROUP))
                        DropdownMenuItem({ Text(tr("📊 Group report (AI)")) }, { more = false; groupReport = true }, leadingIcon = { Icon(Icons.Default.AutoAwesome, null) })
                    DropdownMenuItem({ Text(tr("Recommend a contact")) }, { more = false; recommend = true }, leadingIcon = { Icon(Icons.Default.PersonAddAlt, null) })
                    DropdownMenuItem({ Text(tr("Play X and O")) }, { more = false
                        if (conv.isGroup) pickOpponent = true else app.sync.peerOf(convID)?.let { o -> app.run(scope) { app.sync.gameInvite(convID, o) } }
                    }, leadingIcon = { Icon(Icons.Default.Grid3x3, null) })
                    DropdownMenuItem({ Text(tr("Chat wallpaper")) }, { more = false; wallOpen = true }, leadingIcon = { Icon(Icons.Default.Wallpaper, null) })
                    HorizontalDivider()
                    DropdownMenuItem({ Text(tr(if (conv.isGroup) "Delete chat and its data" else "Delete contact and all data"), color = MaterialTheme.colorScheme.error) },
                        { more = false; confirmDelete = true }, leadingIcon = { Icon(Icons.Default.DeleteForever, null, tint = MaterialTheme.colorScheme.error) })
                }
            }
            if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
                title = { Text(tr(if (conv.isGroup) "Delete this chat?" else "Delete ${conv.title}?")) },
                text = { Text(tr(if (conv.isGroup) "Removes the chat, its messages, photos, files and tasks from this phone and leaves the group. This can't be undone."
                    else "Removes the contact, the chat, every message, photo, file and task with them from this phone. They are not told. This can't be undone.")) },
                confirmButton = { DangerButton({ confirmDelete = false; app.run(scope) { app.sync.deleteChatAndData(convID) }; app.changed(); onBack() }) {
                    Text(tr("Delete")) } },
                dismissButton = { TextButton({ confirmDelete = false }) { Text(tr("Cancel")) } })
        })
    }, bottomBar = {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
            if (sending > 0) LinearProgressIndicator(Modifier.fillMaxWidth())
            // @mentions: typing "@" in a group suggests members.
            val lastWord = text.substringAfterLast(' ')
            if (conv.isGroup && lastWord.startsWith("@")) {
                val q = lastWord.drop(1).lowercase()
                val hits = conv.members.filter { it != me && (q.isEmpty() || app.store.name(it).lowercase().contains(q)) }.take(8)
                if (hits.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    hits.forEach { id ->
                        AssistChip({ text = text.dropLast(lastWord.length) + "@" + app.store.name(id).replace(' ', '_') + " " }, { Text(app.store.name(id)) },
                            leadingIcon = { Icon(Icons.Default.AlternateEmail, null, Modifier.size(16.dp)) })
                    }
                }
            }
            (replyTo ?: editing)?.let { r ->
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (editing != null) "Edit message" else "Reply to ${app.store.name(r.from)}", style = MaterialTheme.typography.labelSmall, color = Brand)
                        Text(preview(r), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton({ replyTo = null; if (editing != null) { editing = null; text = "" } }) { Icon(Icons.Default.Close, "Cancel") }
                }
            }
            // Relax: re-check every 20 s so the chat unlocks by itself.
            var relaxNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(convID) { while (true) { kotlinx.coroutines.delay(20_000); relaxNow = System.currentTimeMillis() } }
            val relax = remember(app.tick, relaxNow) { app.sync.relaxing(convID) }
            val hm = { ms: Long -> java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(ms)) }
            if (relax != null && relax.second == me) Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF22C55E).copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Spa, null, tint = Color(0xFF16A34A)); Spacer(Modifier.width(8.dp))
                Text(tr("You're relaxing till") + " " + hm(relax.first), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                TextButton({ app.run(scope) { app.sync.relax(convID, 0) } }) { Text(tr("End now")) }
            }
            if (relax != null && relax.second != me && conv.isGroup) Text("😌 ${app.store.name(relax.second)} " + tr("is relaxing till") + " " + hm(relax.first),
                Modifier.fillMaxWidth().padding(4.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
            if (relax != null && relax.second != me && !conv.isGroup) Column(Modifier.fillMaxWidth().padding(10.dp).clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF5DCAA5).copy(alpha = 0.3f), Color(0xFF7F77DD).copy(alpha = 0.25f)))).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("😌", style = MaterialTheme.typography.headlineMedium)
                Text("${app.store.name(relax.second)} " + tr("is relaxing"), fontWeight = FontWeight.Bold)
                Text(tr("You can message again at") + " " + hm(relax.first), style = MaterialTheme.typography.bodySmall)
            }
            else if (conv.left) Text(tr("You're no longer in this group."), Modifier.padding(16.dp).fillMaxWidth(), textAlign = TextAlign.Center)
            else if (!conv.canReply(me)) Text("🔒 " + tr(if (conv.replyRule == "owner") "Only the creator can send messages in this group." else "Only admins and the creator can send messages in this group."),
                Modifier.padding(16.dp).fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
            else if (recording) Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.FiberManualRecord, null, tint = Color.Red); Spacer(Modifier.width(8.dp))
                Text(tr("Recording voice note…"), Modifier.weight(1f))
                TextButton({ recorder.cancel(); recording = false }) { Text(tr("Cancel")) }
                Button({
                    recording = false
                    val secs = recorder.stop()
                    if (secs == null) app.toast = "Too short" else sendFiles({ listOf(Media.voice(ctx, recorder.file, secs)) })
                }) { Text(tr("Send")) }
            } else Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton({ attachMenu = true }) { Icon(Icons.Default.Add, "Attach", tint = Brand) }
                    DropdownMenu(attachMenu, { attachMenu = false }) {
                        if (conv.mayUse("photos", me)) DropdownMenuItem({ Text(tr("Photos & videos")) }, { attachMenu = false; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                            leadingIcon = { Icon(Icons.Default.Photo, null) })
                        if (conv.mayUse("document", me)) DropdownMenuItem({ Text(tr("Document")) }, { attachMenu = false; pickFile.launch(arrayOf("*/*")) }, leadingIcon = { Icon(Icons.Default.Description, null) })
                        if (conv.mayUse("task", me)) DropdownMenuItem({ Text(tr("Task")) }, { attachMenu = false; newTask = true }, leadingIcon = { Icon(Icons.Default.AddTask, null) })
                        HorizontalDivider()
                        Text("🕒 " + tr(FileKeep.short), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(max = 280.dp).padding(horizontal = 14.dp, vertical = 8.dp))
                        if (conv.mayUse("recommend", me)) DropdownMenuItem({ Text(tr("Recommend a contact")) }, { attachMenu = false; recommend = true }, leadingIcon = { Icon(Icons.Default.PersonAddAlt, null) })
                        if (conv.mayUse("once", me)) DropdownMenuItem({ Text(tr("View-once photo")) }, { attachMenu = false; extra = "once" }, leadingIcon = { Icon(Icons.Default.VisibilityOff, null) })
                        if (conv.mayUse("relax", me)) DropdownMenuItem({ Text(tr("😌 Relax 15 min")) }, { attachMenu = false; app.run(scope) { app.sync.relax(convID, 15) } }, leadingIcon = { Icon(Icons.Default.Spa, null) })
                        if (conv.mayUse("magic", me)) DropdownMenuItem({ Text(tr("✨ Magic moment")) }, { attachMenu = false; extra = "magic" }, leadingIcon = { Icon(Icons.Default.AutoAwesome, null) })
                        if (conv.mayUse("poll", me)) DropdownMenuItem({ Text(tr("Poll")) }, { attachMenu = false; extra = "poll" }, leadingIcon = { Icon(Icons.Default.Poll, null) })
                        if (conv.mayUse("approval", me)) DropdownMenuItem({ Text(tr("Ask for approval")) }, { attachMenu = false; extra = "approval" }, leadingIcon = { Icon(Icons.Default.Approval, null) })
                        if (conv.mayUse("meeting", me)) DropdownMenuItem({ Text(tr("Meeting")) }, { attachMenu = false; extra = "meeting" }, leadingIcon = { Icon(Icons.Default.Event, null) })
                    }
                }
                OutlinedTextField(text, { text = it }, placeholder = { Text(tr("Message")) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp), maxLines = 5)
                if (text.isBlank() && editing == null && conv.mayUse("voice", me)) IconButton({ startVoice() }) { Icon(Icons.Default.Mic, "Voice note", tint = Brand) }
                else IconButton({
                    val t = text.trim(); if (t.isEmpty()) return@IconButton
                    text = ""
                    val ed = editing; val re = replyTo
                    editing = null; replyTo = null
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { if (ed != null) app.sync.edit(convID, ed.id, t) else app.sync.sendText(convID, t, re?.id) }
                            app.hurry(); app.changed()
                        } catch (e: AuthNeeded) { app.reconnect = e.redirectURL; app.toast = "Not sent — sign in again (top of the screen), then tap send."; text = t
                        } catch (e: Exception) { app.toast = "Not sent: ${e.message}"; text = t }
                    }
                }) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Brand) }
            }
        }
    }) { pad ->
        ChatWallpaper(app, convID, Modifier.padding(pad).fillMaxSize())
        // Open tasks of this chat as chips at the top (17 Dec 2026, same as iPhone): tap one to open it.
        val chatTasks = remember(app.tick, convID) {
            app.store.taskList().filter { it.conv == convID && !it.deleted && it.status != "done" }
                .sortedByDescending { it.p.optDouble("createdAt", 0.0) }.take(12)
        }
        val taskPad = if (chatTasks.isEmpty()) 0.dp else 44.dp
        if (chatTasks.isNotEmpty()) Row(Modifier.padding(pad).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp).zIndex(2f)) {
            chatTasks.forEach { t ->
                val fresh = t.p.optDoubleOrNull("createdAt")?.let { SwiftDate.toMillis(it) > System.currentTimeMillis() - 86_400_000L } == true
                Surface(onClick = { open(Page.Task(t.id)) }, shape = RoundedCornerShape(50), tonalElevation = 3.dp, shadowElevation = 2.dp, modifier = Modifier.padding(end = 6.dp)) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Checklist, null, Modifier.size(16.dp))
                        Text(" " + t.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.widthIn(max = 220.dp), overflow = TextOverflow.Ellipsis)
                        if (fresh) Text(" " + tr("NEW"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color(0xFFF59E0B))
                    }
                }
            }
        }
        LazyColumn(state = list, modifier = Modifier.padding(pad).padding(top = taskPad).fillMaxSize().padding(horizontal = 10.dp)) {
            // First visit to a group someone else added me to: what members can see.
            val seenGroups = app.store.prefList("groupNotice.seen", emptyList())
            if (conv.isGroup && conv.owner != me && !conv.left && convID !in seenGroups) item {
                Card(Modifier.fillMaxWidth().padding(vertical = 8.dp), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("You were added to ${conv.title}", fontWeight = FontWeight.Bold)
                        Text(tr("All members — including people who join later — can see your name and photo and can add you as a contact. They can message you privately only after you add them back."),
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
                        Row {
                            Button({ app.store.setPref("groupNotice.seen", seenGroups + convID); app.changed() }) { Text(tr("Got it")) }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton({ app.store.setPref("groupNotice.seen", seenGroups + convID); app.run(scope) { app.sync.leave(convID) }; onBack() }) { Text(tr("Leave group")) }
                        }
                    }
                }
            }
            items(msgs, key = { it.id }) { m ->
                when {
                    m.card?.startsWith("task:") == true -> TaskCard(app, m, m.card.removePrefix("task:")) { open(Page.Task(it)) }
                    m.card?.startsWith("game:") == true -> SystemLine(m.text) { openGame = m.card.removePrefix("game:") }
                    m.card != null && m.card.substringBefore(":") in listOf("poll", "approval", "meeting", "rx") -> ChatCard(app, m, open)
                    m.system -> SystemLine(m.text, null)
                    else -> SwipeBubble(onReply = { if (!m.deleted) replyTo = m }, onMore = { actionsFor = m }) {
                        Bubble(app, m, conv, msgs, onLong = { actionsFor = m }, onView = { viewer = it })
                    }
                }
            }
        }
    }

    var forwarding by remember { mutableStateOf<Msg?>(null) }
    actionsFor?.let { m ->
        MessageSheet(app, m, conv, onDismiss = { actionsFor = null }, react = { e ->
            val mineR = m.reactions[me] == e
            app.run(scope) { app.sync.react(convID, m.id, if (mineR) null else e) }
        }, reply = { replyTo = m }, addContact = {
            app.run(scope) { val id = app.sync.addContact(m.text); app.changed(); open(Page.Chat(id)) }
        }, copy = { ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(tr("iTeam"), m.text)) },
            edit = { editing = m; text = m.text },
            makeTask = { app.run(scope) { app.sync.createTask(convID, m.text.take(120), "", emptyList(), null, 1, true) } },
            unsend = { app.run(scope) { app.sync.unsend(convID, m.id) } },
            deleteForMe = { app.sync.deleteForMe(m); app.changed() },
            forward = { forwarding = m })
    }
    forwarding?.let { fm ->
        ChatPicker(app) { to ->
            forwarding = null
            if (to != null) app.run(scope) { app.sync.sendText(to, fm.text, atts = fm.atts); app.toast = tr("Forwarded") }
        }
    }
    if (newTask) TaskEditorDialog(app, conv) { newTask = false }
    if (extra.isNotEmpty()) ChatExtrasMenu(app, convID, extra) { extra = ""; app.changed() }
    if (pickOpponent) AlertDialog(onDismissRequest = { pickOpponent = false }, title = { Text(tr("Play X and O with…")) }, confirmButton = {},
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(conv.members.filter { it != me }) { u ->
                    ListItem(modifier = Modifier.clickable { pickOpponent = false; app.run(scope) { app.sync.gameInvite(convID, u) } },
                        leadingContent = { Avatar(app.store.name(u), 36) }, headlineContent = { Text(app.store.name(u)) })
                }
            }
        })
    openGame?.let { GameDialog(app, it) { openGame = null } }
    viewer?.let { f ->
        val images = remember(msgs) { msgs.filter { !it.deleted }.flatMap { m -> m.atts.filter { it.kind == "image" } } }
        PhotoSwiper(app, images, images.indexOfFirst { it.id == f.name }.coerceAtLeast(0)) { viewer = null }
    }
}

@Composable
fun SystemLine(text: String, onTap: (() -> Unit)?) {
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                .then(if (onTap != null) Modifier.clickable { onTap() } else Modifier).padding(horizontal = 10.dp, vertical = 5.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Bubble(app: AppState, m: Msg, conv: Conv, all: List<Msg>, onLong: () -> Unit, onView: (File) -> Unit) {
    val me = app.store.me
    val mine = m.from == me
    // Loom: no bubble, the words are stitched to the thread on the left (unless the chat has a wallpaper of its own).
    val loom = LookState.design == "loom"; val lc = loomNow; val shaped = LookState.design == "shape"
    Column(Modifier.fillMaxWidth().padding(vertical = if (loom) 6.dp else 3.dp).then(if (loom) Modifier.padding(start = 16.dp).loomStitchPhone(mine, lc.ink, lc.thread[LoomColors.pick(conv.id)]) else Modifier), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        Column(Modifier.widthIn(max = if (loom && mine) 270.dp else 300.dp)
            .clip(if (shaped) (if (mine) RoundedCornerShape(24.dp, 7.dp, 24.dp, 24.dp) else RoundedCornerShape(7.dp, 24.dp, 24.dp, 24.dp)) else if (mine) RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp) else RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp))
            .background(bubbleBrush(app, mine))
            .combinedClickable(onClick = {}, onLongClick = onLong)
            .padding(horizontal = 12.dp, vertical = 8.dp)) {
            val fg = bubbleText(app, mine)
            if (conv.isGroup && !mine) PersonThemed(app, m.from) { Text(app.store.name(m.from), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = if (loom) lc.text[LoomColors.pick(m.from)] else if (LookState.design.isNotEmpty()) fg.copy(alpha = 0.75f) else Teal, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)) }
            m.replyTo?.let { rid ->
                all.firstOrNull { it.id == rid }?.let { r ->
                    Column(Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.12f)).padding(6.dp)) {
                        Text(app.store.name(r.from), style = MaterialTheme.typography.labelSmall, color = fg, fontWeight = FontWeight.Bold)
                        Text(preview(r), style = MaterialTheme.typography.bodySmall, color = fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (!m.deleted && m.once) ViewOnceBubble(app, m, mine, fg)
            else if (!m.deleted) m.atts.forEach { a -> AttachmentView(app, a, fg, onLong, onView) }
            m.expires?.let { Text("⏱", style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.6f)) }
            m.showAt?.takeIf { mine && it > System.currentTimeMillis() }?.let { Text("✨ shows ${dateText(it)} ${time(it)}", style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f)) }
            if (m.deleted) Text(m.text, color = fg.copy(alpha = 0.6f))
            else if (m.text.isNotBlank()) {
                val linkScope = rememberCoroutineScope()
                Text(linkified(m.text, fg) { url ->
                    app.run(linkScope) { app.sync.addContact(url); app.toast = "Contact added"; app.changed() }
                }, color = fg)
                if (m.from != app.store.me && isInviteLink(m.text)) OutlinedButton({
                    app.run(linkScope) { app.sync.addContact(m.text); app.toast = "Contact added — find them in Chats"; app.changed() }
                }, modifier = Modifier.padding(top = 4.dp)) { Text(tr("➕ Add this contact"), color = fg) }
            }
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                if (m.edited) Text(tr("edited · "), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.75f))
                Text(time(m.at), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f))
                if (mine) {
                    val t = SwiftDate.from(m.at) - 1
                    val others = conv.members.filter { it != me }
                    val read = others.isNotEmpty() && others.all { (conv.receipts[it]?.get(1) ?: 0.0) >= t }
                    val delivered = others.isNotEmpty() && others.all { (conv.receipts[it]?.get(0) ?: 0.0) >= t }
                    Text(if (read || delivered) " ✓✓" else " ✓", style = MaterialTheme.typography.labelSmall,
                        color = if (read) (if (fg.luminance() < 0.4f) Color(0xFF0B6BC2) else Color(0xFF7DF9FF)) else fg.copy(alpha = 0.8f), fontWeight = FontWeight.Bold)
                }
            }
        }
        if (m.reactions.isNotEmpty()) {
            Text(m.reactions.values.groupingBy { it }.eachCount().entries.joinToString(" ") { (e, n) -> if (n > 1) "$e$n" else e },
                Modifier.padding(top = 2.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 6.dp, vertical = 2.dp))
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AttachmentView(app: AppState, a: Att, fg: Color, onLong: (() -> Unit)? = null, onView: (File) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    fun withFile(then: (File) -> Unit) {
        busy = true
        scope.launch {
            try { val f = withContext(Dispatchers.IO) { Media.load(ctx, app.sync.cloudKit, a) }; then(f) }
            catch (e: Exception) { app.toast = e.message ?: "Couldn't open the file" }
            busy = false
        }
    }
    when (a.kind) {
        "image", "video" -> {
            val thumb = remember(a.id) { Media.thumb(a) }
            // 19 Dec 2026: the full photo downloads by itself (it used to stay a stretched 240-px preview until tapped),
            // and tries again a few times if the sender's upload is still finishing.
            var full by remember(a.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
            if (a.kind == "image") LaunchedEffect(a.id) {
                for (wait in listOf(0L, 3_000L, 8_000L, 20_000L)) {
                    if (wait > 0) kotlinx.coroutines.delay(wait)
                    val bmp = withContext(Dispatchers.IO) { runCatching { decodeScaled(Media.load(ctx, app.sync.cloudKit, a), 1080) }.getOrNull() }
                    if (bmp != null) { full = bmp; break }
                }
            }
            Box(Modifier.padding(bottom = 4.dp).size(220.dp, ((a.height ?: 3.0) / (a.width ?: 4.0) * 220).coerceIn(90.0, 300.0).dp)
                .clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.2f))
                .combinedClickable(onClick = { withFile { f -> if (a.kind == "image") onView(f) else Media.open(ctx, f, a) } }, onLongClick = onLong), contentAlignment = Alignment.Center) {
                (full ?: thumb)?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                if (a.kind == "video") Icon(Icons.Default.PlayCircle, null, tint = Color.White, modifier = Modifier.size(48.dp))
                if (busy) CircularProgressIndicator(color = Color.White)
            }
        }
        "audio" -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
            IconButton({ withFile { f -> playing = true; Player.toggle(f, a.id) { playing = false } } }) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = fg)
                else Icon(if (playing) Icons.Default.StopCircle else Icons.Default.PlayCircle, "Play", tint = fg, modifier = Modifier.size(34.dp))
            }
            Text("🎤 Voice note · ${(a.duration ?: 0.0).toInt()} s", color = fg)
        }
        else -> Row(Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.12f))
            .combinedClickable(onClick = { withFile { f -> Media.open(ctx, f, a) } }, onLongClick = onLong).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = fg) else Icon(Icons.Default.Description, null, tint = fg)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(a.name, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Media.size(a.size), color = fg.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
fun TaskCard(app: AppState, m: Msg, taskID: String, open: (String) -> Unit) {
    val t = remember(app.tick, taskID) { app.store.task(taskID) }
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Card(Modifier.widthIn(max = 320.dp).clickable { open(taskID) }) {
            Column(Modifier.padding(12.dp)) {
                Text(m.text, style = MaterialTheme.typography.labelMedium)
                if (t != null) {
                    Text(t.title, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                    Text(statusTitle(t.status) + (t.due?.let { " · due ${dateText(it)}" } ?: "") + if (t.deleted) " · deleted" else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

fun statusTitle(s: String) = when (s) { "inProgress" -> "In progress"; "done" -> "Done ✅"; else -> "To do" }

@Composable
fun GameDialog(app: AppState, id: String, onClose: () -> Unit) {
    // While the board is open, check for the other player's move every 2 seconds (same as iPhone).
    LaunchedEffect(id) {
        while (true) {
            delay(2000)
            val st = app.store.game(id)?.status
            if (st == "won" || st == "draw" || st == "resigned" || st == "declined") break
            runCatching { withContext(Dispatchers.IO) { app.sync.poll() } }
            app.changed()
        }
    }
    val g = remember(app.tick, id) { app.store.game(id) } ?: return
    val me = app.store.me
    val scope = rememberCoroutineScope()
    val other = if (g.x == me) g.o else g.x
    val win = Sync.winner(g.board)
    AlertDialog(onDismissRequest = onClose, title = { Text("X and O vs ${app.store.name(other)}") }, confirmButton = { PlainButton(onClose) { Text(tr("Close")) } },
        dismissButton = { if (g.status == "playing") TextButton({ app.run(scope) { app.sync.gameAct(id, "resign") } }) { Text(tr("Resign")) } },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(when (g.status) {
                    "invite" -> if (g.createdBy == me) "Waiting for ${app.store.name(other)} to accept…" else "${app.store.name(other)} challenged you!"
                    "playing" -> if (g.turn == me) "Your move (${g.mark(me)})" else "${app.store.name(g.turn)}'s move"
                    "won" -> if (g.winner == me) "🏆 You won!" else "${app.store.name(g.winner)} won"
                    "draw" -> "🤝 Draw"
                    else -> "Declined"
                }, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp))
                for (r in 0..2) Row {
                    for (c in 0..2) {
                        val i = r * 3 + c
                        val ch = g.board[i]
                        val canMove = g.status == "playing" && g.turn == me && ch == '-'
                        Box(Modifier.size(74.dp).padding(3.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (win != null && ch == win) Teal.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = canMove) { app.run(scope) { app.sync.gameAct(id, "move", i) } }, contentAlignment = Alignment.Center) {
                            Text(if (ch == '-') "" else ch.toString(), fontSize = 34.sp, fontWeight = FontWeight.Black, color = if (ch == 'X') Brand else Color(0xFFE5484D))
                        }
                    }
                }
                if (g.status == "invite" && g.createdBy != me) Row(Modifier.padding(top = 12.dp)) {
                    Button({ app.run(scope) { app.sync.gameAct(id, "accept") } }) { Text(tr("Accept")) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton({ app.run(scope) { app.sync.gameAct(id, "decline") } }) { Text(tr("Decline")) }
                }
            }
        })
}


/** Full-screen photos: swipe left/right through every photo in the chat, like the iPhone. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PhotoSwiper(app: AppState, images: List<Att>, start: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = start) { images.size.coerceAtLeast(1) }
    Dialog(onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                val a = images.getOrNull(i)
                var bmp by remember(a?.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
                LaunchedEffect(a?.id) { if (a != null) bmp = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(Media.load(ctx, app.sync.cloudKit, a).absolutePath) }.getOrNull() } }
                Box(Modifier.fillMaxSize().clickable { onClose() }, contentAlignment = Alignment.Center) {
                    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) } ?: CircularProgressIndicator(color = Color.White)
                }
            }
            if (images.size > 1) Text("${pager.currentPage + 1} / ${images.size}", Modifier.align(Alignment.TopCenter).padding(24.dp), color = Color.White)
        }
    }
}

/** Chat bubble colours from Settings (the iPhone's palette); default = the look's gradient. */
@Composable
fun bubbleBrush(app: AppState, mine: Boolean): Brush {
    val d = designNow
    if (LookState.design == "loom") return androidx.compose.ui.graphics.SolidColor(Color.Transparent)
    if (d != null) return androidx.compose.ui.graphics.SolidColor(if (mine) d.mine else d.theirs)
    val c = app.store.pref(if (mine) "bubbleOut" else "bubbleIn").toLongOrNull()
    return when {
        c != null -> Brush.linearGradient(listOf(Color(c), Color(c)))
        mine -> Brush.linearGradient(listOf(Brand, Teal))
        else -> Brush.linearGradient(listOf(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surfaceVariant))
    }
}

@Composable
fun bubbleText(app: AppState, mine: Boolean): Color {
    val d = designNow
    if (LookState.design == "loom") return loomNow.ink
    if (d != null) return if (mine) d.mineInk else d.theirsInk
    val c = app.store.pref(if (mine) "bubbleOut" else "bubbleIn").toLongOrNull()
    return when {
        c != null -> if (isLightColor(c)) Color.Black else Color.White
        mine -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
}

fun isLightColor(c: Long): Boolean { val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF; return (0.299 * r + 0.587 * g + 0.114 * b) > 160 }


private val urlRe = Regex("""(https?://[^\s]+|iteam://[^\s]+|www\.[^\s]+)""")

/** True for iTeam invite / recommend links (app link or web link with ?u=). */
fun isInviteLink(t: String) = t.contains("iteam://add?") || Regex("""iteamchat\.in/\S*[?&]u=|github\.io/iteam-web/\S*[?&]u=""").containsMatchIn(t)

/** Message text with tappable links; iTeam invite links add the contact instead of opening a browser. */
fun linkified(text: String, fg: Color, onInvite: (String) -> Unit): androidx.compose.ui.text.AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        var last = 0
        for (mt in urlRe.findAll(text)) {
            append(text.substring(last, mt.range.first))
            val raw = mt.value.trimEnd('.', ',', ')', '!', '?')
            val url = if (raw.startsWith("www.")) "https://$raw" else raw
            val style = androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = fg, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline, fontWeight = FontWeight.SemiBold))
            if (isInviteLink(url)) withLink(androidx.compose.ui.text.LinkAnnotation.Clickable("invite", style) { onInvite(url) }) { append(raw) }
            else withLink(androidx.compose.ui.text.LinkAnnotation.Url(url, style)) { append(raw) }
            append(mt.value.substring(raw.length))
            last = mt.range.last + 1
        }
        append(text.substring(last))
    }


// MARK: Chat wallpaper — colour, gradient or own photo; for one chat or all chats (like iPhone).

private val wallColors = listOf(0xFFF3EEFF, 0xFFE8F5E9, 0xFFE3F2FD, 0xFFFFF3E0, 0xFFFCE4EC, 0xFFECEFF1, 0xFF1E1B2E, 0xFF0D1B2A)
private val wallGradients = listOf(listOf(0xFFB794F6, 0xFF6C3EF4), listOf(0xFF89F7FE, 0xFF66A6FF), listOf(0xFFFFD3A5, 0xFFFD6585), listOf(0xFFA8E063, 0xFF56AB2F), listOf(0xFF232526, 0xFF414345))

private fun wallValue(app: AppState, conv: String) = app.store.pref("wall.$conv", "").ifEmpty { app.store.pref("wall.default", "") }

@Composable
fun ChatWallpaper(app: AppState, conv: String, modifier: Modifier) {
    val v = remember(app.tick, conv) { wallValue(app, conv) }
    if (v.isEmpty() && LookState.design.isNotEmpty()) { DesignBackdrop(modifier); if (LookState.design == "loom") LoomSpinePhone(conv, modifier); return }
    when {
        v.startsWith("color:") -> Box(modifier.background(Color(v.removePrefix("color:").toLong())))
        v.startsWith("grad:") -> v.removePrefix("grad:").toIntOrNull()?.let { wallGradients.getOrNull(it) }?.let { g ->
            Box(modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(g.map { Color(it) }))) }
        v.startsWith("scene:") -> SceneSpecs.wallLayers(v.removePrefix("scene:"))?.let { layers ->
            val first = layers.firstOrNull()?.split(" ") ?: emptyList()
            if (first.firstOrNull() == Wonders.SLUG) {           // scenes by the clock, moving smoothly
                val clock = rememberWonderClock()
                val themeSlug = first.getOrNull(1) ?: Wonders.SLUG
                androidx.compose.foundation.Canvas(modifier) { paintWondersNow(size.width.toDouble(), size.height.toDouble(), clock.value, themeSlug) }
            } else {
                val t by produceState(0.0) { while (true) { kotlinx.coroutines.delay(100); value += 0.1 } }
                androidx.compose.foundation.Canvas(modifier) { paintScene(layers, size.width.toDouble(), size.height.toDouble(), t) }
            }
        }
        v.startsWith("photo:") -> {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val bmp = remember(v) { runCatching { android.graphics.BitmapFactory.decodeFile(java.io.File(ctx.filesDir, "wall/" + v.removePrefix("photo:")).path) }.getOrNull() }
            if (bmp != null) androidx.compose.foundation.Image(bmp.asImageBitmap(), null, modifier, contentScale = androidx.compose.ui.layout.ContentScale.Crop, alpha = 0.9f)
        }
    }
}

@Composable
fun WallpaperDialog(app: AppState, conv: String, onDone: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var all by remember { mutableStateOf(false) }
    fun set(v: String) {
        app.store.setPref(if (all) "wall.default" else "wall.$conv", v)
        if (all) app.store.setPref("wall.$conv", "")
        app.changed(); onDone()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val dir = java.io.File(ctx.filesDir, "wall").apply { mkdirs() }
            val name = "w_${System.currentTimeMillis()}.jpg"
            val src = ctx.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it) }
            val scale = minOf(1f, 1600f / maxOf(src.width, src.height))
            val b = android.graphics.Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true)
            java.io.File(dir, name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
            set("photo:$name")
        }.onFailure { app.toast = "Couldn't use that photo" }
    }
    AlertDialog(onDone, confirmButton = { PlainButton(onDone) { Text(tr("Close")) } }, title = { Text(tr("Chat wallpaper")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Switch(all, { all = it }); Spacer(Modifier.width(8.dp)); Text(tr("Use for all chats")) }
            Text(tr("Colours"), style = MaterialTheme.typography.labelMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                wallColors.forEach { c -> Box(Modifier.size(40.dp).clip(CircleShape).background(Color(c)).border(1.dp, Color.Gray.copy(alpha = 0.4f), CircleShape).clickable { set("color:$c") }) }
            }
            Text(tr("Gradients"), style = MaterialTheme.typography.labelMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                wallGradients.forEachIndexed { i, g -> Box(Modifier.size(40.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.linearGradient(g.map { Color(it) })).clickable { set("grad:$i") }) }
            }
            OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth()) { Text(tr("Choose a photo")) }
            // Premium backgrounds: on sale on iPhone; here "Coming soon" until Play billing (owner's people can use them).
            val unlocked = Rewards.allUnlocked(app.store)
            Text(tr("Premium backgrounds") + (if (unlocked) "" else " · " + tr("Coming soon")), style = MaterialTheme.typography.labelMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SceneSpecs.walls.forEach { wl ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(70.dp).clickable(enabled = unlocked) { set("scene:" + wl.slug) }) {
                        androidx.compose.foundation.Canvas(Modifier.size(64.dp, 96.dp).clip(RoundedCornerShape(10.dp))) { paintScene(wl.layers, size.width.toDouble(), size.height.toDouble(), 3.0) }
                        Text(wl.name, fontSize = 10.sp, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            TextButton({ set("") }) { Text(tr("Reset to default")) }
        }
    })
}


/** Swipe a message: right → reply, left → its details and actions (like long-press). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeBubble(onReply: () -> Unit, onMore: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> onReply()
            SwipeToDismissBoxValue.EndToStart -> onMore()
            else -> {}
        }
        false   // never actually dismiss — it springs back
    }, positionalThreshold = { it * 0.28f })
    SwipeToDismissBox(state, backgroundContent = {
        val dir = state.dismissDirection
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (dir == SwipeToDismissBoxValue.StartToEnd) Arrangement.Start else Arrangement.End) {
            if (dir == SwipeToDismissBoxValue.StartToEnd) Icon(Icons.AutoMirrored.Filled.Reply, "Reply", tint = MaterialTheme.colorScheme.primary)
            else if (dir == SwipeToDismissBoxValue.EndToStart) Icon(Icons.Default.MoreHoriz, "More", tint = MaterialTheme.colorScheme.primary)
        }
    }) { content() }
}

/** Long-press / swipe sheet: what it is (photo, video, document, message), details, and clear actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageSheet(app: AppState, m: Msg, conv: Conv, onDismiss: () -> Unit, react: (String) -> Unit, reply: () -> Unit, addContact: () -> Unit,
                 copy: () -> Unit, edit: () -> Unit, makeTask: () -> Unit, unsend: () -> Unit, deleteForMe: () -> Unit, forward: () -> Unit = {}) {
    val me = app.store.me
    val first = m.atts.firstOrNull()
    val kind = when {
        m.deleted -> "Deleted message"
        first == null -> "Message"
        m.atts.size > 1 -> "${m.atts.size} items"
        first.kind == "image" -> "Photo"
        first.kind == "video" -> "Video"
        first.kind == "audio" -> "Voice note"
        else -> "Document"
    }
    val icon = when (kind) { "Photo" -> Icons.Default.Image; "Video" -> Icons.Default.Movie; "Voice note" -> Icons.Default.Mic; "Document" -> Icons.Default.Description; else -> Icons.Default.ChatBubble }
    fun act(f: () -> Unit) { onDismiss(); f() }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            // Details
            Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr(kind), style = MaterialTheme.typography.titleMedium)
                    val size = m.atts.sumOf { it.size }
                    Text(listOfNotNull(if (m.from == me) "You" else app.store.name(m.from), "${dateText(m.at)} ${time(m.at)}",
                        if (size > 0) Media.size(size) else null, first?.name?.takeIf { kind == "Document" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!m.deleted) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("👍", "❤️", "😂", "😮", "😢", "🙏").forEach { e ->
                    Box(Modifier.size(46.dp).clip(CircleShape).background(if (m.reactions[me] == e) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { act { react(e) } }, contentAlignment = Alignment.Center) { Text(e, fontSize = 22.sp) }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            @Composable fun Item(label: String, ic: androidx.compose.ui.graphics.vector.ImageVector, danger: Boolean = false, f: () -> Unit) {
                val c = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                Row(Modifier.fillMaxWidth().clickable { act(f) }.padding(horizontal = 22.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ic, null, tint = c); Spacer(Modifier.width(16.dp)); Text(tr(label), color = c, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (!m.deleted) Item("Reply", Icons.AutoMirrored.Filled.Reply, f = reply)
            if (!m.deleted && !m.system && (m.text.isNotBlank() || m.atts.isNotEmpty())) Item("Forward", Icons.AutoMirrored.Filled.Forward, f = forward)
            if (!m.deleted && m.from != me && isInviteLink(m.text)) Item("Add this contact", Icons.Default.PersonAdd, f = addContact)
            if (m.text.isNotBlank() && !m.deleted) Item("Copy text", Icons.Default.ContentCopy, f = copy)
            if (m.from == me && !m.deleted && m.atts.isEmpty()) Item("Edit", Icons.Default.Edit, f = edit)
            if (!m.deleted && m.text.isNotBlank()) Item("Make a task", Icons.Default.AddTask, f = makeTask)
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            val what = when (kind) { "Photo" -> "photo"; "Video" -> "video"; "Document" -> "document"; "Voice note" -> "voice note"; else -> if (m.atts.size > 1) "items" else "message" }
            if (app.sync.canUnsend(m)) Item(if (m.from == me) "Delete $what for everyone" else "Delete $what for everyone (admin)", Icons.Default.DeleteForever, danger = true, f = unsend)
            Item("Delete $what for me", Icons.Default.Delete, danger = true, f = deleteForMe)
            if (!app.sync.canUnsend(m) && m.from == me && !m.deleted)
                Text(tr("“Delete for everyone” is available for 15 minutes after sending."), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp))
        }
    }
}

/** A photo file decoded at most about [maxPx] on its long side (a full 2048-px photo per bubble would use too much memory). */
private fun decodeScaled(f: java.io.File, maxPx: Int): android.graphics.Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.absolutePath, o)
    var s = 1
    while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxPx) s *= 2
    return BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s })
}
