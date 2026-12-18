package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jondhale.iteam.SwiftDate
import com.jondhale.iteam.TaskRec
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// Tasks on the PC: the same task events as the phones (Sync.createTask, setTaskStatus, answerTask, comment, deleteTask).

private fun statusLabel(s: String) = when (s) { "done" -> "Done"; "inProgress" -> "In progress"; else -> "To do" }
private fun statusColor(s: String) = when (s) { "done" -> Green; "inProgress" -> Blue; else -> Orange }

private fun dueText(t: TaskRec, now: Long): String {
    val d = t.due ?: return "No due date"
    val days = ((d - now) / 86_400_000L).toInt()
    return when { t.status == "done" -> "Due " + day(d); d < now -> "Overdue · " + day(d); days == 0 -> "Due today"; days == 1 -> "Due tomorrow"; else -> "Due " + day(d) }
}

@Composable
fun TasksTab() {
    val tick by Engine.tick
    val me = Engine.store.me
    val now = System.currentTimeMillis()
    var filter by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    val all = remember(tick) { Engine.store.taskList() }
    val active = all.filter { it.status != "done" }
    val mine = active.filter { me in it.assignees || it.assignees.isEmpty() }
    val overdue = active.filter { (it.due ?: Long.MAX_VALUE) < now }
    val toAccept = active.filter { it.needsAcceptance && me in it.assignees && it.answer(me) == null }
    val weekAgo = now - 7 * 86_400_000L
    val doneWeek = all.count { it.status == "done" && it.updated >= weekAgo }
    val shown = when (filter) {
        0 -> mine
        1 -> active.filter { it.createdBy == me }
        2 -> overdue
        3 -> toAccept
        else -> all.filter { it.status == "done" }
    }.sortedWith(compareBy<TaskRec> { it.due ?: Long.MAX_VALUE }.thenByDescending { it.updated })

    Row(Modifier.fillMaxSize().padding(16.dp)) {
        GlassCard(Modifier.width(470.dp).fillMaxHeight()) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tasks", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Glass.ink, modifier = Modifier.weight(1f))
                    Button({ creating = true }, shape = RoundedCornerShape(14.dp)) { Text("New task") }
                }
                Spacer(Modifier.height(12.dp))
                Row {
                    StatTile("For me", "${mine.size}", Glass.accent, Modifier.weight(1f)) { filter = 0 }
                    Spacer(Modifier.width(8.dp))
                    StatTile("Overdue", "${overdue.size}", Red, Modifier.weight(1f)) { filter = 2 }
                    Spacer(Modifier.width(8.dp))
                    StatTile("To accept", "${toAccept.size}", Orange, Modifier.weight(1f)) { filter = 3 }
                    Spacer(Modifier.width(8.dp))
                    StatTile("Done this week", "$doneWeek", Green, Modifier.weight(1f)) { filter = 4 }
                }
                Spacer(Modifier.height(12.dp))
                Row { listOf("For me", "I assigned", "Overdue", "To accept", "Done").forEachIndexed { i, s -> Chip(s, filter == i) { filter = i } } }
                Spacer(Modifier.height(8.dp))
                if (shown.isEmpty()) Text("Nothing here.", Modifier.padding(8.dp), color = Glass.soft)
                LazyColumn(Modifier.fillMaxSize()) {
                    items(shown, key = { it.id }) { t ->
                        val sel = t.id == open
                        Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (sel) Glass.accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.55f)).clickable { open = t.id }.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(t.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = Glass.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Pill(statusLabel(t.status), statusColor(t.status))
                            }
                            val chat = t.conv?.let { Engine.store.conv(it) }?.let { chatTitle(it) } ?: "Notes to self"
                            val late = t.status != "done" && (t.due ?: Long.MAX_VALUE) < now
                            Text("$chat · ${dueText(t, now)}", fontSize = 12.sp, color = if (late) Red else Glass.soft, maxLines = 1)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        GlassCard(Modifier.weight(1f).fillMaxHeight()) {
            val t = open?.let { id -> all.firstOrNull { it.id == id } ?: Engine.store.task(id) }
            if (t == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Pick a task", color = Glass.soft) }
            else TaskDetail(t) { open = null }
        }
    }
    if (creating) NewTaskDialog { creating = false }
}

@Composable
private fun TaskDetail(t: TaskRec, onGone: () -> Unit) {
    val me = Engine.store.me
    var comment by remember(t.id) { mutableStateOf("") }
    var declineNote by remember(t.id) { mutableStateOf("") }
    var confirmDelete by remember(t.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Text(t.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Glass.ink)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(statusLabel(t.status), statusColor(t.status)); Spacer(Modifier.width(8.dp))
            Text(dueText(t, System.currentTimeMillis()), color = Glass.soft, fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        val chat = t.conv?.let { Engine.store.conv(it) }?.let { chatTitle(it) } ?: "Notes to self"
        Text("In: $chat", color = Glass.soft, fontSize = 13.sp)
        Text("By: ${Engine.store.name(t.createdBy)}", color = Glass.soft, fontSize = 13.sp)
        Text("For: " + (if (t.assignees.isEmpty()) "everyone in the chat" else t.assignees.joinToString {
            Engine.store.name(it) + when (t.answer(it)) { "accept", "accepted" -> " ✓"; "decline", "declined" -> " ✗"; else -> if (t.needsAcceptance) " (waiting)" else "" }
        }), color = Glass.soft, fontSize = 13.sp)
        if (t.p.optString("notes").isNotBlank()) { Spacer(Modifier.height(12.dp)); Text(t.p.optString("notes"), color = Glass.ink) }

        if (t.needsAcceptance && me in t.assignees && t.answer(me) == null) {
            Spacer(Modifier.height(16.dp))
            Text("This was assigned to you. Accept it?", fontWeight = FontWeight.SemiBold, color = Glass.ink)
            Row(Modifier.padding(top = 6.dp)) {
                Button({ bg { Engine.sync.answerTask(t.id, true, "") } }, shape = RoundedCornerShape(14.dp)) { Text("Accept") }
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(declineNote, { declineNote = it }, placeholder = { Text("Reason (to decline)") }, singleLine = true, modifier = Modifier.width(260.dp))
                Spacer(Modifier.width(8.dp))
                OutlinedButton({ bg { Engine.sync.answerTask(t.id, false, declineNote) } }, enabled = declineNote.isNotBlank(), shape = RoundedCornerShape(14.dp)) { Text("Decline") }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Status", fontWeight = FontWeight.SemiBold, color = Glass.ink)
        Row(Modifier.padding(top = 6.dp)) {
            listOf("open" to "To do", "inProgress" to "In progress", "done" to "Done").forEach { (s, l) ->
                Chip(l, t.status == s || (s == "open" && t.status !in listOf("inProgress", "done"))) { if (t.status != s) bg { Engine.sync.setTaskStatus(t.id, s) } }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("Comments", fontWeight = FontWeight.SemiBold, color = Glass.ink)
        if (t.comments.isEmpty()) Text("No comments yet.", color = Glass.soft, fontSize = 13.sp)
        t.comments.sortedBy { it.optDouble("at", 0.0) }.forEach { c ->
            val at = c.optDouble("at", 0.0).takeIf { it > 0 }?.let { " · " + day(SwiftDate.toMillis(it)) } ?: ""
            Column(Modifier.padding(vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.7f)).padding(10.dp)) {
                Text(Engine.store.name(c.optString("from", c.optString("by"))) + at, fontSize = 11.sp, color = Glass.accent)
                Text(c.optString("body", c.optString("text")), color = Glass.ink)
            }
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(comment, { comment = it }, placeholder = { Text("Add a comment") }, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button({ val c = comment.trim(); comment = ""; bg { Engine.sync.comment(t.id, c) } }, enabled = comment.isNotBlank(), shape = RoundedCornerShape(14.dp)) { Text("Send") }
        }

        if (t.createdBy == me) {
            Spacer(Modifier.height(24.dp))
            if (!confirmDelete) TextButton({ confirmDelete = true }) { Text("Delete task", color = Red) }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Delete for everyone in the chat?", color = Red); Spacer(Modifier.width(8.dp))
                Button({ bg { Engine.sync.deleteTask(t.id) }; onGone() }, colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("Delete") }
                TextButton({ confirmDelete = false }) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun NewTaskDialog(onClose: () -> Unit) {
    val me = Engine.store.me
    val chats = remember { synchronized(Engine.store) { Engine.store.convs.values.filter { !it.left }.map { it.copy() } }.sortedByDescending { it.updated } }
    var convID by remember { mutableStateOf(chats.firstOrNull()?.id ?: "") }
    var chatQuery by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    var people by remember { mutableStateOf(setOf<String>()) }
    var error by remember { mutableStateOf("") }
    val conv = chats.firstOrNull { it.id == convID }
    val members = conv?.members?.filter { it != me && it.isNotEmpty() } ?: emptyList()
    LaunchedEffect(convID) { people = if (conv != null && !conv.isGroup) members.toSet() else emptySet() }
    Dialog(onCloseRequest = onClose) {
        Column(Modifier.width(560.dp).heightIn(max = 680.dp).clip(RoundedCornerShape(22.dp)).background(Color.White).verticalScroll(rememberScrollState()).padding(22.dp)) {
            Text("New task", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Glass.ink)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(notes, { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(due, { due = it }, label = { Text("Due date (dd-mm-yyyy, optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Text("In which chat", fontWeight = FontWeight.SemiBold, color = Glass.ink)
            OutlinedTextField(chatQuery, { chatQuery = it }, placeholder = { Text("Search chats") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                chats.filter { chatQuery.isBlank() || chatTitle(it).contains(chatQuery, true) }.take(40).forEach { c ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (c.id == convID) Glass.accent.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { convID = c.id }.padding(8.dp)) { Text(chatTitle(c), color = Glass.ink) }
                }
            }
            if (conv != null && conv.isGroup && members.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("For whom (none ticked = everyone in the group)", fontWeight = FontWeight.SemiBold, color = Glass.ink)
                Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                    members.forEach { u ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { people = if (u in people) people - u else people + u }) {
                            Checkbox(u in people, { people = if (it) people + u else people - u })
                            Text(Engine.store.name(u), color = Glass.ink)
                        }
                    }
                }
                Text("People you pick must accept the task first.", color = Glass.soft, fontSize = 12.sp)
            }
            if (error.isNotEmpty()) Text(error, color = Red, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(14.dp))
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClose) { Text("Cancel") }
                Button({
                    val dueMs = if (due.isBlank()) null else runCatching {
                        val d = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).apply { isLenient = false }.parse(due.trim())!!
                        Calendar.getInstance().apply { time = d; set(Calendar.HOUR_OF_DAY, 18) }.timeInMillis
                    }.getOrNull()
                    if (due.isNotBlank() && dueMs == null) { error = "Write the date like 25-12-2026."; return@Button }
                    val everyone = conv?.isGroup == true && people.isEmpty()
                    val who = if (conv?.isGroup == true) people.toList() else members
                    val t = title.trim(); val n = notes.trim(); val c = convID
                    bg { Engine.sync.createTask(c, t, n, who, dueMs, 1, everyone) }
                    onClose()
                }, enabled = title.isNotBlank() && convID.isNotEmpty(), shape = RoundedCornerShape(14.dp)) { Text("Create task") }
            }
        }
    }
}
