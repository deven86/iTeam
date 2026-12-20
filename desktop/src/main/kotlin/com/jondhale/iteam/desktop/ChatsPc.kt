package com.jondhale.iteam.desktop

// 19 Dec 2026: what the phones can do in a chat, now on the PC — the message menu (reply, react, copy, forward, edit,
// delete), a new group, a chat with any contact, and the group info page with every admin power.

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*

val Reactions = listOf("👍", "❤️", "😂", "😮", "🙏", "👏")

/** The right-click menu of one message. */
fun messageMenu(m: Msg, mine: Boolean, onReply: () -> Unit, onForward: () -> Unit, onEdit: () -> Unit, onTask: () -> Unit = {}): List<androidx.compose.foundation.ContextMenuItem> {
    val items = mutableListOf<androidx.compose.foundation.ContextMenuItem>()
    if (m.deleted) return items
    items += androidx.compose.foundation.ContextMenuItem("Reply", onReply)
    Reactions.forEach { e -> items += androidx.compose.foundation.ContextMenuItem("React $e") {
        bg { Engine.sync.react(m.conv, m.id, if (m.reactions[Engine.store.me] == e) null else e) } } }
    if (m.text.isNotBlank()) items += androidx.compose.foundation.ContextMenuItem("Copy") {
        java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(m.text), null); Toast.show("Copied") }
    items += androidx.compose.foundation.ContextMenuItem("Forward…", onForward)
    if (m.text.isNotBlank()) items += androidx.compose.foundation.ContextMenuItem("Make a task from this…", onTask)
    if (mine && m.text.isNotBlank() && m.atts.isEmpty()) items += androidx.compose.foundation.ContextMenuItem("Edit", onEdit)
    if (mine) items += androidx.compose.foundation.ContextMenuItem("Delete for everyone") { bg { Engine.sync.unsend(m.conv, m.id) } }
    items += androidx.compose.foundation.ContextMenuItem("Delete for me") { bg { Engine.sync.deleteForMe(m) } }
    return items
}

@Composable
fun EditMessageSheet(m: Msg, onClose: () -> Unit) {
    var t by remember { mutableStateOf(m.text) }
    Sheet("Edit message", onClose, 560) {
        Field(t, { t = it }, "", Modifier.fillMaxWidth(), singleLine = false, minHeight = 110, label = "Message")
        Text("Everyone in the chat sees it marked “edited”.", color = Look.soft, fontSize = 12.sp)
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Save", enabled = t.isNotBlank() && t != m.text) { val nt = t.trim(); bg { Engine.sync.edit(m.conv, m.id, nt) }; onClose() } }
    }
}

@Composable
fun ForwardSheet(m: Msg, onClose: () -> Unit) {
    val convs = remember { synchronized(Engine.store) { Engine.store.convs.values.filter { !it.left }.map { it.copy() } }.sortedByDescending { it.updated } }
    var q by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(setOf<String>()) }
    Sheet("Forward to…", onClose, 520) {
        Field(q, { q = it }, "Search chats", Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        convs.filter { q.isBlank() || chatTitle(it).contains(q, true) }.take(60).forEach { c ->
            val on = c.id in picked
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (on) Look.accTint else Look.t.card)
                .androidxClick { picked = if (on) picked - c.id else picked + c.id }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(chatTitle(c), 30); Spacer(Modifier.width(10.dp))
                Text(chatTitle(c), Modifier.weight(1f), color = Look.ink); if (on) Text("✓", color = Look.accText, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
        }
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Forward (${picked.size})", enabled = picked.isNotEmpty()) {
                val to = picked.toList()
                // Files go by reference: the same encrypted file, not a new upload.
                bg { to.forEach { Engine.sync.sendText(it, m.text, atts = m.atts) }; Toast.show("Forwarded to ${to.size} chat" + if (to.size == 1) "" else "s") }
                onClose()
            } }
    }
}

@Composable
fun NewChatSheet(onClose: () -> Unit, onOpen: (String) -> Unit) {
    // "chat", "group" or "broadcast" (20 Dec 2026: broadcast lists like the phones).
    var mode by remember { mutableStateOf("chat") }
    val group = mode == "group"
    var title by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    var people by remember { mutableStateOf(listOf<String>()) }
    if (picking) ContactPicker(if (group) "Add people" else if (mode == "broadcast") "Send to" else "Chat with", mode != "chat", { picking = false }) { ids ->
        picking = false
        if (mode == "chat") { ids.firstOrNull()?.let { u -> bg { val cid = Engine.sync.ensureDirect(u); Engine.tick.intValue++; Nav.openChat(cid) } }; onClose() }
        else people = (people + ids).distinct()
    }
    Sheet("New chat", onClose, 560) {
        Choice(listOf("chat" to "Chat with a person", "group" to "New group", "broadcast" to "Broadcast"), mode) {
            mode = it
            people = if (it == "broadcast") Engine.store.prefList("broadcast.last", emptyList()).filter { u -> Engine.store.contacts[u] != null } else emptyList()
        }
        Spacer(Modifier.height(16.dp))
        if (mode == "chat") { Btn("Pick a contact") { picking = true } }
        else if (mode == "broadcast") BroadcastForm(people, { people = it }, { picking = true }, onClose)
        else {
            Field(title, { title = it }, "", Modifier.fillMaxWidth(), label = "Group name")
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Members (${people.size})", Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.SemiBold); SoftBtn("Add people") { picking = true } }
            people.forEach { p -> Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Engine.store.name(p), Modifier.weight(1f), color = Look.ink); SoftBtn("Remove") { people = people - p } } }
            ButtonBar { SoftBtn("Cancel") { onClose() }
                Btn("Create group", enabled = title.isNotBlank() && people.isNotEmpty()) {
                    val t = title.trim(); val ps = people
                    bg { val id = Engine.sync.createGroup(t, ps); Engine.tick.intValue++; Nav.openChat(id) }
                    onClose()
                } }
        }
    }
}

/** Group info: members and roles, and every admin power the phones have. */
@Composable
fun GroupInfoSheet(convID: String, onClose: () -> Unit) {
    val tick by Engine.tick
    val c = remember(tick) { Engine.store.conv(convID)?.copy() } ?: run { onClose(); return }
    val me = Engine.store.me
    val manage = c.canManage(me) && !c.left
    val creator = c.owner == me && !c.left
    var title by remember { mutableStateOf(c.title) }
    var adding by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    if (adding) ContactPicker("Add members", true, { adding = false }) { ids -> adding = false
        bg { runCatching { Engine.sync.addMembers(convID, ids) }.onFailure { Toast.show(it.message ?: "Couldn't add", ok = false) }; Engine.tick.intValue++ } }
    Sheet("Group info", onClose, 760) {
        FormSection("1  Name") {
            Row(verticalAlignment = Alignment.Bottom) {
                Field(title, { if (manage) title = it }, "", Modifier.weight(1f), label = "Group name")
                if (manage) { Spacer(Modifier.width(12.dp)); Btn("Rename", enabled = title.isNotBlank() && title != c.title) { val t = title; bg { Engine.sync.renameGroup(convID, t); Engine.tick.intValue++ } } }
            }
            if (!manage) Text("Only the creator and admins can change the group.", color = Look.soft, fontSize = 12.sp)
        }
        FormSection("2  Members (${c.members.size})", "Removing someone gives the group a new key, so they can't read anything sent after.") {
            if (manage) { SoftBtn("+ Add members") { adding = true }; Spacer(Modifier.height(8.dp)) }
            c.members.sortedWith(compareBy({ it != c.owner }, { it !in c.admins }, { Engine.store.name(it) })).forEach { u ->
                val role = if (u == c.owner) "Creator" else if (u in c.admins) "Admin" else "Member"
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).padding(12.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(Engine.store.name(u), 32); Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) { Text(if (u == me) "You" else Engine.store.name(u), color = Look.ink, fontWeight = FontWeight.SemiBold); Text(role, color = Look.soft, fontSize = 12.sp) }
                    if (manage && u != c.owner && u != me) {
                        SoftBtn(if (u in c.admins) "Remove admin" else "Make admin") { val a = u !in c.admins; bg { Engine.sync.setAdmin(convID, u, a); Engine.tick.intValue++ } }
                        Spacer(Modifier.width(8.dp))
                        SoftBtn("Remove", color = Look.redText) { bg { Engine.sync.removeMember(convID, u); Engine.tick.intValue++ } }
                    }
                }
            }
        }
        FormSection("3  Who can send messages", "Everyone can still read. Only the creator and admins can change this.") {
            Choice(listOf("all" to "Everyone", "admins" to "Only admins and the creator", "owner" to "Only the creator"), c.replyRule.ifEmpty { "all" }) { k ->
                if (manage) bg { Engine.sync.setReplyRule(convID, k); Engine.tick.intValue++ } }
        }
        FormSection("4  What members can use", "Switched-off tools disappear from members' chat. Only the creator can change this.") {
            Row { SoftBtn("Only chat") { if (creator) bg { Engine.sync.setToolsOff(convID, GroupTools.all.map { it.first }); Engine.tick.intValue++ } }
                Spacer(Modifier.width(8.dp)); SoftBtn("Allow everything") { if (creator) bg { Engine.sync.setToolsOff(convID, emptyList()); Engine.tick.intValue++ } } }
            Spacer(Modifier.height(8.dp))
            GroupTools.all.chunked(5).forEach { row -> Row(Modifier.padding(vertical = 3.dp)) { row.forEach { (k, l) ->
                Chip(l, k !in c.toolsOff) { if (creator) bg { Engine.sync.setToolsOff(convID, if (k in c.toolsOff) c.toolsOff - k else c.toolsOff + k); Engine.tick.intValue++ } } } } }
            Text("Off now: " + c.toolsOff.mapNotNull { k -> GroupTools.all.firstOrNull { it.first == k }?.second }.ifEmpty { listOf("nothing") }.joinToString(", "), color = Look.soft, fontSize = 12.sp)
        }
        FormSection("Task ranks in this group") { GroupRanks(convID) }
        FormSection("Group AI", "Reports run on this PC with your own AI (Settings → AI assistant); no key is shared.") {
            var gOn by remember { mutableStateOf(GroupAi.isOn(Engine.store, convID)) }
            val ready = AiSettings.enabled(Engine.store) && AiSettings.ready(Engine.store)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(gOn, { v -> gOn = v; bg { GroupAi.set(Engine.sync, convID, v) } }, enabled = (ready || gOn) && !c.left)
                Text("Run this group's AI on this PC (adds “📊 Group report” to the chat)", color = Look.ink, fontSize = 13.sp)
            }
            if (!ready) Text("Turn on AI in Settings → AI assistant first.", color = Look.soft, fontSize = 12.sp)
        }
        FormSection("5  Disappearing messages") {
            Choice(listOf(0 to "Off", 86_400 to "24 hours", 7 * 86_400 to "7 days", 90 * 86_400 to "90 days"), c.timer) { s -> bg { Engine.sync.setTimer(convID, s); Engine.tick.intValue++ } }
        }
        if (!c.left) ButtonBar { SoftBtn("Close") { onClose() }; Btn(if (leaving) "Tap again to leave" else "Leave group", color = Look.red) {
            if (!leaving) leaving = true else { bg { Engine.sync.leave(convID); Engine.tick.intValue++ }; onClose() } } }
    }
}


fun isMuted(id: String) = id in Engine.store.prefList("chats.muted", emptyList())
fun setMuted(id: String, on: Boolean) { val l = Engine.store.prefList("chats.muted", emptyList()).toSet(); Engine.store.setPref("chats.muted", (if (on) l + id else l - id).toList()); Engine.tick.intValue++ }

private fun parseWhen(d: String, t: String): Long? = runCatching {
    java.text.SimpleDateFormat("dd-MM-yyyy HH:mm", java.util.Locale.US).apply { isLenient = false }.parse(d.trim() + " " + t.trim().ifEmpty { "09:00" })?.time }.getOrNull()

/** ✨ Magic moment: the message is sent now but shows (and rings) at the chosen time — the same as the phones. */
@Composable
fun MagicMomentSheet(convID: String, start: String, onClose: () -> Unit) {
    var text by remember { mutableStateOf(start) }
    val tomorrow = System.currentTimeMillis() + 86_400_000L
    var d by remember { mutableStateOf(java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).format(java.util.Date(tomorrow))) }
    var t by remember { mutableStateOf("09:00") }
    val at = parseWhen(d, t)
    Sheet("✨ Magic moment (send later)", onClose, 620) {
        Field(text, { text = it }, "", Modifier.fillMaxWidth(), singleLine = false, minHeight = 100, label = "Message")
        Row { Field(d, { d = it }, "25-12-2026", Modifier.weight(1f), label = "Date"); Spacer(Modifier.width(16.dp)); Field(t, { t = it }, "09:00", Modifier.weight(1f), label = "Time (24 h)") }
        Text(if (at == null) "Write the date as dd-mm-yyyy and the time as hh:mm." else if (at <= System.currentTimeMillis()) "Pick a time in the future." else "Shows in the chat on " + day(at) + " at " + t.trim() + ".",
            color = if (at != null && at > System.currentTimeMillis()) Look.soft else Look.redText, fontSize = 12.sp)
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Schedule", enabled = text.isNotBlank() && at != null && at > System.currentTimeMillis()) { val tx = text.trim(); val a = at!!
                bg { Engine.sync.sendText(convID, tx, showAt = a); Toast.show("Scheduled ✨"); Engine.tick.intValue++ }; onClose() } }
    }
}

/** A task made from a message, in the same chat (the creator then assigns it from Tasks). */
@Composable
fun TaskFromMessageSheet(m: Msg, onClose: () -> Unit) {
    var title by remember { mutableStateOf(m.text.lines().first().take(90)) }
    var notes by remember { mutableStateOf(if (m.text.length > 90 || m.text.lines().size > 1) m.text else "") }
    var due by remember { mutableStateOf("") }
    var everyone by remember { mutableStateOf(false) }
    Sheet("Task from a message", onClose, 640) {
        Field(title, { title = it }, "", Modifier.fillMaxWidth(), label = "Title")
        Field(notes, { notes = it }, "", Modifier.fillMaxWidth(), singleLine = false, minHeight = 80, label = "Details (optional)")
        Field(due, { due = it }, "25-12-2026", Modifier.fillMaxWidth(), label = "Due date (optional)")
        Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Checkbox(everyone, { everyone = it }); Text("For everyone in this chat (else it's mine to assign later)", color = Look.ink) }
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Create task", enabled = title.isNotBlank()) {
                val dueMs = if (due.isBlank()) null else parseWhen(due, "18:00")
                val ti = title.trim(); val no = notes.trim() + (if (notes.isBlank()) "" else "\n") + "From a message by " + Engine.store.name(m.from); val ev = everyone
                bg { Engine.sync.createTask(m.conv, ti, no, emptyList(), dueMs, 1, ev); Toast.show("Task created"); Engine.tick.intValue++ }; onClose() } }
    }
}

/** Photos, videos and documents of one chat, newest first. */
@Composable
fun ChatMediaSheet(convID: String, onClose: () -> Unit) {
    val msgs = remember { Engine.store.messages(convID).filter { !it.deleted && it.atts.isNotEmpty() }.sortedByDescending { it.at } }
    val links = remember { Engine.store.messages(convID).filter { !it.deleted }.flatMap { m -> Regex("https?://\\S+").findAll(m.text).map { it.value to m.at }.toList() } }
    var tab by remember { mutableStateOf(0) }
    Sheet("Media, links and docs", onClose, 860) {
        Choice(listOf(0 to "Media & docs (${msgs.sumOf { it.atts.size }})", 1 to "Links (${links.size})"), tab) { tab = it }
        Spacer(Modifier.height(12.dp))
        if (tab == 0) { if (msgs.isEmpty()) Text("Nothing shared yet.", color = Look.soft)
            msgs.forEach { m -> Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).padding(12.dp)) {
                Text(Engine.store.name(m.from) + " · " + day(m.at), color = Look.soft, fontSize = 12.sp)
                m.atts.forEach { a -> AttachmentView(a, Look.ink) } } } }
        else { if (links.isEmpty()) Text("No links yet.", color = Look.soft)
            links.sortedByDescending { it.second }.forEach { (u, at) -> Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp)).background(Look.t.card)
                .androidxClick { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(u)) } }.padding(12.dp)) {
                Text(u, Modifier.weight(1f), color = Look.accText, maxLines = 1); Text(day(at), color = Look.soft, fontSize = 12.sp) } } }
    }
}

/** The whole chat as a PDF (who, when, what; files listed by name). */
fun exportChatPdf(convID: String) = bg {
    val c = Engine.store.conv(convID)
    val lines = Engine.store.messages(convID).filter { !it.deleted }.sortedBy { it.at }.map { m ->
        if (m.system) "— " + m.text else java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(m.at)) + " · " + Engine.store.name(m.from) + ": " +
            m.text + (if (m.atts.isEmpty()) "" else " [" + m.atts.joinToString { it.name.ifEmpty { "file" } } + "]") }
    val f = PdfMaker.make("Chat", (c?.let { chatTitle(it) } ?: "Chat") + " — chat export", lines)
    Toast.show("PDF saved: ${f.name}")
}


/**
 * Broadcast (20 Dec 2026, same as Android): one message, delivered privately to up to 200 people, each in your
 * one-to-one chat with them. They reply only to you and can't see who else got it. The last list is remembered.
 */
@Composable
private fun BroadcastForm(people: List<String>, setPeople: (List<String>) -> Unit, pick: () -> Unit, onClose: () -> Unit) {
    val max = 200
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Field(text, { text = it }, "", Modifier.fillMaxWidth(), label = "Message", singleLine = false)
    Text("Each person gets it in your private chat with them and replies only to you. They can't see who else got it.", color = Look.soft, fontSize = 12.sp)
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Send to ${people.size} / $max", Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.SemiBold)
        SoftBtn("Add people") { pick() }
        Spacer(Modifier.width(8.dp))
        SoftBtn(if (people.isEmpty()) "Everyone" else "Clear") {
            setPeople(if (people.isEmpty()) Engine.store.contacts.keys.filter { it != Engine.store.me }.take(max) else emptyList())
        }
    }
    if (people.size > max) Text("Only the first $max will get it.", color = Look.orangeText, fontSize = 12.sp)
    people.take(60).forEach { p -> Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(Engine.store.name(p), Modifier.weight(1f), color = Look.ink); SoftBtn("Remove") { setPeople(people - p) } } }
    if (people.size > 60) Text("…and ${people.size - 60} more", color = Look.soft, fontSize = 12.sp)
    ButtonBar {
        SoftBtn("Cancel") { onClose() }
        Btn(if (busy) "Sending…" else "Send to ${minOf(people.size, max)}", enabled = !busy && text.isNotBlank() && people.isNotEmpty()) {
            busy = true
            val list = people.take(max); val msg = text.trim()
            Engine.store.setPref("broadcast.last", list)
            bg {
                var ok = 0
                list.forEach { u -> runCatching { val d = Engine.sync.ensureDirect(u); Engine.sync.sendText(d, msg) }.onSuccess { ok++ } }
                Toast.show("Broadcast sent to $ok of ${list.size}", ok = ok == list.size)
            }
            onClose()
        }
    }
}
