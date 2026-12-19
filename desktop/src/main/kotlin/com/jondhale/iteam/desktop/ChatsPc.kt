package com.jondhale.iteam.desktop

// 19 Dec 2026: what the phones can do in a chat, now on the PC — the message menu (reply, react, copy, forward, edit,
// delete), a new group, a chat with any contact, and the group info page with every admin power.

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
fun messageMenu(m: Msg, mine: Boolean, onReply: () -> Unit, onForward: () -> Unit, onEdit: () -> Unit): List<androidx.compose.foundation.ContextMenuItem> {
    val items = mutableListOf<androidx.compose.foundation.ContextMenuItem>()
    if (m.deleted) return items
    items += androidx.compose.foundation.ContextMenuItem("Reply", onReply)
    Reactions.forEach { e -> items += androidx.compose.foundation.ContextMenuItem("React $e") {
        bg { Engine.sync.react(m.conv, m.id, if (m.reactions[Engine.store.me] == e) null else e) } } }
    if (m.text.isNotBlank()) items += androidx.compose.foundation.ContextMenuItem("Copy") {
        java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(m.text), null); Toast.show("Copied") }
    items += androidx.compose.foundation.ContextMenuItem("Forward…", onForward)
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
    var group by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    var people by remember { mutableStateOf(listOf<String>()) }
    if (picking) ContactPicker(if (group) "Add people" else "Chat with", group, { picking = false }) { ids ->
        picking = false
        if (!group) { ids.firstOrNull()?.let { onOpen(Engine.sync.directID(Engine.store.me, it)) }; onClose() } else people = (people + ids).distinct()
    }
    Sheet("New chat", onClose, 560) {
        Choice(listOf(false to "Chat with a person", true to "New group"), group) { group = it }
        Spacer(Modifier.height(16.dp))
        if (!group) { Btn("Pick a contact") { picking = true } }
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
        FormSection("5  Disappearing messages") {
            Choice(listOf(0 to "Off", 86_400 to "24 hours", 7 * 86_400 to "7 days", 90 * 86_400 to "90 days"), c.timer) { s -> bg { Engine.sync.setTimer(convID, s); Engine.tick.intValue++ } }
        }
        if (!c.left) ButtonBar { SoftBtn("Close") { onClose() }; Btn(if (leaving) "Tap again to leave" else "Leave group", color = Look.red) {
            if (!leaving) leaving = true else { bg { Engine.sync.leave(convID); Engine.tick.intValue++ }; onClose() } } }
    }
}
