package com.jondhale.iteam.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jondhale.iteam.SwiftDate
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// Tasks on the PC: the same task events as the phones (createTask, updateTask, setTaskStatus, answerTask, comment, checklist,
// deleteTask), with the dashboard, graphs and the "Tasks report" PDF.

private val priorities = listOf("Low", "Normal", "High", "Urgent")
private fun priorityColor(p: Int) = when (p) { 3 -> Look.red; 2 -> Look.orange; 0 -> Look.soft; else -> Look.accText }
private fun statusLabel(s: String) = when (s) { "done" -> "Done"; "inProgress" -> "In progress"; else -> "To do" }
private fun statusColor(s: String) = when (s) { "done" -> Look.greenText; "inProgress" -> Look.accText; else -> Look.orangeText }

private fun dueText(t: TaskRec, now: Long): String {
    val d = t.due ?: return "No due date"
    val days = Math.floorDiv(d - startOfDay(now), 86_400_000L).toInt()
    return when { t.noPoint -> "No badge point — finished late · " + day(d); t.status == "done" -> "Due " + day(d)
        t.owesCause(Engine.store.me) -> "Deadline missed — give the reason · " + day(d)
        t.createdBy == Engine.store.me && t.awaitsReview -> "Deadline missed — review · " + day(d)
        d < now -> "Overdue · " + day(d); days == 0 -> "Due today"; days == 1 -> "Due tomorrow"; else -> "Due " + day(d) + " · $days days left" }
}
fun startOfDay(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

private fun chatOf(t: TaskRec) = t.conv?.let { Engine.store.conv(it) }?.let { chatTitle(it) } ?: "Notes to self"
private fun steps(taskID: String) = Engine.store.miscList("chk").filter { it.p.optString("taskID") == taskID && !it.p.optBoolean("deleted") }.sortedBy { it.p.optDouble("position", 0.0) }

/** The task charts (same as the phone's Tasks report). */
private fun taskCharts(all: List<TaskRec>): List<ChartData> {
    val open = all.count { it.status != "done" }; val done = all.count { it.status == "done" }
    val days = (13 downTo 0).map { startOfDay(System.currentTimeMillis()) - it * 86_400_000L }
    val doneAt = { t: TaskRec -> t.p.optDouble("completedAt", 0.0).takeIf { it > 0 }?.let { SwiftDate.toMillis(it) } ?: t.updated }
    return listOf(
        ChartData(ChartData.Kind.PIE, "Open vs done", listOf("Open", "Done"), listOf(open.toDouble(), done.toDouble())),
        ChartData(ChartData.Kind.LINE, "Done per day (last 14 days)", days.map { SimpleDateFormat("d MMM", Locale.getDefault()).format(java.util.Date(it)) },
            days.map { s -> all.count { it.status == "done" && doneAt(it) in s until s + 86_400_000L }.toDouble() }),
        ChartData.grouped("Open tasks by chat", all.filter { it.status != "done" }, key = { chatOf(it) }).copy(kind = ChartData.Kind.BAR),
        ChartData(ChartData.Kind.PIE, "Open tasks by priority", priorities, priorities.indices.map { p -> all.count { it.status != "done" && it.p.optInt("priority", 1) == p }.toDouble() }),
    )
}

private fun exportTasks(title: String, list: List<TaskRec>, all: List<TaskRec>) {
    val now = System.currentTimeMillis()
    val lines = mutableListOf("## Summary", "${all.count { it.status != "done" }} open · ${all.count { it.status == "done" }} done · ${all.count { it.status != "done" && (it.due ?: Long.MAX_VALUE) < now }} overdue",
        "## $title (${list.size})")
    list.forEach { t ->
        lines += listOf(t.title, statusLabel(t.status), priorities.getOrElse(t.p.optInt("priority", 1)) { "Normal" } + " priority", dueText(t, now), chatOf(t),
            if (t.assignees.isEmpty()) "Everyone in the chat" else t.assignees.joinToString { Engine.store.name(it) }).joinToString(" · ")
    }
    bg { val f = PdfMaker.make("Tasks", "Tasks report", lines, taskCharts(all), qr = "iteam://open/tasks"); Toast.show("PDF saved: ${f.name}") }
}

@Composable
fun TasksTab() {
    val tick by Engine.tick
    val me = Engine.store.me
    val now = System.currentTimeMillis()
    var filter by remember { mutableIntStateOf(if (Look.skin != null && Look.design != "calm") 7 else 0) }     // Loom opens on every open promise
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf(ShotStart.task) }
    var creating by remember { mutableStateOf(ShotStart.form == "task") }
    var reports by remember { mutableStateOf(false) }
    var badges by remember { mutableStateOf(false) }
    if (badges) BadgesSheet { badges = false }
    val all = remember(tick) { Engine.store.taskList() }
    val cardInfo = remember(tick) { runCatching { Engine.sync.taskCardInfo() }.getOrDefault(emptyMap()) }
    val active = all.filter { it.status != "done" }
    val mine = active.filter { me in it.assignees || it.assignees.isEmpty() }
    val overdue = active.filter { (it.due ?: Long.MAX_VALUE) < now }
    val toAccept = active.filter { it.needsAcceptance && me in it.assignees && it.answer(me) == null }
    val doneWeek = all.count { it.status == "done" && it.updated >= now - 7 * 86_400_000L }
    val names = listOf("For me", "I assigned", "Overdue", "To accept", "Group tasks", "Done", "All", "Open")
    val shown = when (filter) {
        0 -> mine; 1 -> active.filter { it.createdBy == me }; 2 -> overdue; 3 -> toAccept
        4 -> active.filter { it.conv?.startsWith("g_") == true }; 5 -> all.filter { it.status == "done" }; 7 -> active; else -> all
    }.filter { query.isBlank() || it.title.contains(query, true) || chatOf(it).contains(query, true) }
        .sortedWith(compareBy<TaskRec> { if (it.status == "done") 1 else 0 }.thenBy { it.due ?: Long.MAX_VALUE }.thenByDescending { it.p.optInt("priority", 1) })

    val board = Look.skin != null && Look.design != "calm"
    if (board && open == null) TaskBoard(shown, all, cardInfo, {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(query, { query = it }, "Search tasks or chats", Modifier.weight(1f))
                SoftBtn("Badges") { badges = true }; SoftBtn("Reports") { reports = true }; SoftBtn("Export PDF") { exportTasks(names[filter], shown, all) }
                Btn("New task") { creating = true }
            }
            Spacer(Modifier.height(10.dp))
            Choice(listOf(7, 0, 1, 2, 3, 4, 5, 6).map { it to names[it] + when (it) { 7 -> "  ${active.size}"; 0 -> "  ${mine.size}"; 2 -> if (overdue.isEmpty()) "" else "  ${overdue.size}"; 3 -> if (toAccept.isEmpty()) "" else "  ${toAccept.size}"; else -> "" } }, filter) { filter = it }
            Spacer(Modifier.height(8.dp))
        }
    }) { open = it }
    else Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(500.dp).fillMaxHeight().background(Look.t.list).padding(18.dp)) {
            // The title has a line of its own: beside four buttons it was squeezed into one letter per line.
            if (board) SoftBtn(if (Look.loom) "All threads" else "All tasks") { open = null } else Title("Tasks")
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                SoftBtn("🏅 Badges") { badges = true }
                Spacer(Modifier.width(8.dp))
                SoftBtn("Reports") { reports = true }
                Spacer(Modifier.width(8.dp))
                SoftBtn("Export PDF") { exportTasks(names[filter], shown, all) }
                Spacer(Modifier.width(8.dp))
                Btn("New task") { creating = true }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("For me", "${mine.size}", Look.accText, Modifier.weight(1f), 0) { filter = 0 }
                StatTile("Overdue", "${overdue.size}", Look.red, Modifier.weight(1f), 50) { filter = 2 }
                StatTile("To accept", "${toAccept.size}", Look.orange, Modifier.weight(1f), 100) { filter = 3 }
                StatTile("Done this week", "$doneWeek", Look.green, Modifier.weight(1f), 150) { filter = 5 }
            }
            Spacer(Modifier.height(12.dp))
            Field(query, { query = it }, "Search tasks or chats", Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Choice(names.indices.filter { it != 7 || board }.map { it to names[it] }, filter) { filter = it }
            Spacer(Modifier.height(8.dp))
            if (shown.isEmpty()) Text("Nothing here.", Modifier.padding(8.dp), color = Look.soft)
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Grouped like the iPhone: Overdue · Due today · Upcoming · No due date · Completed.
                val today = startOfDay(now); val tomorrow = today + 86_400_000L
                val groups = shown.groupBy { t -> when {
                    t.status == "done" -> 4; t.due == null -> 3; t.due!! < now -> 0; t.due!! < tomorrow -> 1; else -> 2 } }
                val labels = listOf("Overdue", "Due today", "Upcoming", "No due date", "Completed")
                for (g in 0..4) { val list = groups[g] ?: continue
                    item(key = "h$g") { Text("${labels[g]} · ${list.size}", Modifier.padding(top = 8.dp, bottom = 2.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = if (g == 0) Look.redText else Look.soft) }
                    items(list, key = { it.id }) { t -> TaskRow(t, t.id == open, now, cardInfo[t.id]) { open = t.id } }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val t = open?.let { id -> all.firstOrNull { it.id == id } }
            if (t == null) TaskDashboard(all) else TaskDetail(t, tick) { open = null }
        }
    }
    if (creating) NewTaskDialog { creating = false }
    if (reports) TaskReportsSheet { reports = false }
}

private fun Modifier.horizontalScrollRow(): Modifier = this.composed { this.horizontalScroll(rememberScrollState()) }

@Composable
private fun TaskRow(t: TaskRec, selected: Boolean, now: Long, info: TaskCardInfo? = null, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val bgc by animateColorAsState(if (selected) Look.accTint else Look.t.card, tween(220))
    val done = t.status == "done"
    val late = !done && (t.due ?: Long.MAX_VALUE) < now
    Row(Modifier.fillMaxWidth().enter().nudge(src).clip(RoundedCornerShape((Look.r + 2).dp)).background(bgc).border(1.dp, Look.t.cardLine, RoundedCornerShape((Look.r + 2).dp))
        .clickable(src, null) { onClick() }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val pressed = remember { MutableInteractionSource() }
        val s by animateFloatAsState(if (done) 1.08f else 1f, spring(dampingRatio = 0.45f))
        Box(Modifier.size(24.dp).graphicsLayer { scaleX = s; scaleY = s }.clip(CircleShape).background(if (done) Look.green else Color.Transparent)
            .border(2.dp, if (done) Look.green else priorityColor(t.p.optInt("priority", 1)), CircleShape)
            .clickable(pressed, null) { bg { Engine.sync.setTaskStatus(t.id, if (done) "open" else "done") }; if (!done) Toast.show("Marked done — ${t.title}") },
            contentAlignment = Alignment.Center) { if (done) Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, fontWeight = FontWeight.SemiBold, color = if (done) Look.soft else Look.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textDecoration = if (done) TextDecoration.LineThrough else null)
            Text(chatOf(t) + " · " + dueText(t, now), fontSize = 12.sp, color = if (late) Look.redText else Look.soft, maxLines = 1)
            // 20 Dec 2026: the card shows the important things without opening the task.
            TaskFactsPc(t, info)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val pr = t.p.optInt("priority", 1)
                if (pr >= 2 && !done) { Pill(priorities.getOrElse(pr) { "High" }, priorityColor(pr)); Spacer(Modifier.width(6.dp)) }
                Pill(statusLabel(t.status), statusColor(t.status))
            }
            if (t.assignees.isNotEmpty()) { Spacer(Modifier.height(6.dp)); FacesPc(t.assignees) }
        }
    }
}

@Composable
private fun TaskDashboard(all: List<TaskRec>) {
    val charts = remember(all) { taskCharts(all) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Overview", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Look.ink)
        Text("Pick a task on the left to open it.", color = Look.soft, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        Row { ChartCard(charts[0], Modifier.weight(1f), 0, 170); Spacer(Modifier.width(14.dp)); ChartCard(charts[3], Modifier.weight(1f), 80, 170) }
        Spacer(Modifier.height(14.dp))
        ChartCard(charts[1], Modifier.fillMaxWidth(), 140, 180)
        Spacer(Modifier.height(14.dp))
        ChartCard(charts[2], Modifier.fillMaxWidth(), 200, 180)
    }
}

@Composable
private fun TaskDetail(t: TaskRec, tick: Int, onGone: () -> Unit) {
    val me = Engine.store.me
    var comment by remember(t.id) { mutableStateOf("") }
    var declineNote by remember(t.id) { mutableStateOf("") }
    var confirmDelete by remember(t.id) { mutableStateOf(false) }
    var newStep by remember(t.id) { mutableStateOf("") }
    var editing by remember(t.id) { mutableStateOf(false) }
    var addPeople by remember(t.id) { mutableStateOf(false) }
    var reopening by remember(t.id) { mutableStateOf(false) }
    var followEdit by remember(t.id) { mutableStateOf(false) }
    var saveTemplate by remember(t.id) { mutableStateOf(false) }
    var remind by remember(t.id) { mutableIntStateOf(Reminders.get(t.id)) }
    val conv = t.conv?.let { Engine.store.conv(it) }
    val stepList = remember(tick, t.id) { steps(t.id) }
    val history = remember(tick, t.id) {
        val a = runCatching { JSONArray(Engine.store.pref("tasklog.${t.id}", "[]")) }.getOrDefault(JSONArray())
        (0 until a.length()).map { a.getJSONObject(it) }.reversed()
    }
    val canEdit = t.createdBy == me || conv?.canManage(me) == true
    Column(Modifier.fillMaxSize().slideIn(t.id).verticalScroll(rememberScrollState()).padding(24.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(t.title, Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Look.ink)
            if (t.conv != null) { SoftBtn("Open chat") { Nav.openChat(t.conv!!) }; Spacer(Modifier.width(8.dp)) }
            SoftBtn("Save as template") { saveTemplate = true }; Spacer(Modifier.width(8.dp))
            if (canEdit) SoftBtn("Edit") { editing = true }
            Spacer(Modifier.width(8.dp))
            SoftBtn("Close") { onGone() }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(statusLabel(t.status), statusColor(t.status)); Spacer(Modifier.width(6.dp))
            val pr = t.p.optInt("priority", 1)
            Pill(priorities.getOrElse(pr) { "Normal" } + " priority", priorityColor(pr)); Spacer(Modifier.width(8.dp))
            Text(dueText(t, System.currentTimeMillis()), color = Look.soft, fontSize = 13.sp)
        }
        Spacer(Modifier.height(14.dp))
        // The people as a cluster of faces, and what the task is connected to (20 Dec 2026).
        TaskPeopleClusterPc(t, remember(tick, t.id) { runCatching { Engine.sync.taskCardInfo()[t.id] }.getOrNull() })
        Spacer(Modifier.height(14.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                InfoLine("In", chatOf(t))
                InfoLine("Created by", Engine.store.name(t.createdBy))
                t.p.optDouble("createdAt", 0.0).takeIf { it > 0 }?.let { InfoLine("Created on", day(SwiftDate.toMillis(it))) }
                InfoLine("For", if (t.assignees.isEmpty()) "Everyone in the chat" else t.assignees.joinToString { Engine.store.name(it) + when (t.answer(it)) {
                    "accepted" -> " ✓"; "declined" -> " ✗ declined"; else -> if (t.needsAcceptance) " (waiting)" else "" } })
                if (t.p.optString("notes").isNotBlank()) { Spacer(Modifier.height(8.dp)); Text(t.p.optString("notes"), color = Look.ink, fontSize = 14.sp) }
            }
        }

        TaskDeadlinePc(t)

        if (t.needsAcceptance && me in t.assignees && t.answer(me) == null) {
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    CardTitle("This was assigned to you — accept it?")
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Btn("Accept", color = Look.green) { bg { Engine.sync.answerTask(t.id, true, "") }; Toast.show("Accepted") }
                        Spacer(Modifier.width(8.dp))
                        Field(declineNote, { declineNote = it }, "Reason (to decline)", Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        SoftBtn("Decline", color = Look.redText) { bg { Engine.sync.answerTask(t.id, false, declineNote) } }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        CardTitle("Status")
        Row(Modifier.padding(top = 6.dp)) {
            listOf("open" to "To do", "inProgress" to "In progress", "done" to "Done").forEach { (s, l) ->
                Chip(l, t.status == s || (s == "open" && t.status !in listOf("inProgress", "done"))) {
                    if (t.status == "done" && s != "done") reopening = true
                    else if (t.status != s) { bg { Engine.sync.setTaskStatus(t.id, s) }; if (s == "done") Toast.show("Marked done — ${t.title}") }
                }
            }
        }
        // "Everyone must finish": each person marks their own part; the task completes when the last one does.
        if (t.p.optString("policy") == "all" && me in t.assignees && t.status != "done") {
            val mineDone = t.doneBy.containsKey(me)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Everyone must finish · ${t.doneBy.size}/${t.assignees.size} done", color = Look.soft, fontSize = 13.sp); Spacer(Modifier.width(10.dp))
                Btn(if (mineDone) "Undo my part" else "Mark my part done", color = if (mineDone) Look.orange else Look.green) { bg { Engine.sync.taskPart(t.id, !mineDone) } }
            }
        }

        Spacer(Modifier.height(16.dp))
        CardTitle("Repeat")
        Choice(repeatRules, t.p.optString("repeatRule").ifEmpty { "none" }) { k -> if (canEdit) bg { Engine.sync.updateTask(t.id, "set repeat: ${repeatRules.first { it.first == k }.second}") { p -> p.put("repeatRule", k); listOf("repeat") } } else Toast.show("Only the creator or a group admin can change this") }
        if (t.p.optString("repeatRule").let { it.isNotEmpty() && it != "none" }) Text("When it's done, the next one is created automatically.", color = Look.soft, fontSize = 12.sp)

        if (t.due != null && t.status != "done") {
            Spacer(Modifier.height(12.dp))
            CardTitle("My reminder (on this PC)")
            Choice(Reminders.choices, remind) { remind = it; Reminders.set(t.id, it); if (it >= 0) Toast.show("I'll remind you — " + Reminders.choices.first { c -> c.first == it }.second.lowercase()) }
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardTitle("Steps (${stepList.count { it.p.optBoolean("done") }}/${stepList.size})")
            Spacer(Modifier.weight(1f))
            if (conv != null && canEdit) SoftBtn("People…") { addPeople = true }
        }
        if (stepList.isNotEmpty()) {
            val frac = stepList.count { it.p.optBoolean("done") }.toFloat() / stepList.size
            val f by animateFloatAsState(frac, tween(500))
            Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Look.accTint)) {
                Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Look.acc))
            }
        }
        stepList.forEach { st ->
            val done = st.p.optBoolean("done")
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(done, { v -> t.conv?.let { c -> bg { Engine.sync.checklistSave(t.id, c, st.p.optString("id"), st.p.optString("title"), v, st.p.optDouble("position", 0.0),
                    assignee = st.p.optString("assignee").ifEmpty { null }) } } })
                Text(st.p.optString("title"), Modifier.weight(1f), color = if (done) Look.soft else Look.ink, textDecoration = if (done) TextDecoration.LineThrough else null)
                st.p.optString("assignee").takeIf { it.isNotEmpty() }?.let { Text(Engine.store.name(it), fontSize = 12.sp, color = Look.soft) }
            }
        }
        if (t.conv != null) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(newStep, { newStep = it }, "Add a step", Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            SoftBtn("Add", enabled = newStep.isNotBlank()) {
                val title = newStep.trim(); newStep = ""
                val pos = (stepList.maxOfOrNull { it.p.optDouble("position", 0.0) } ?: -1.0) + 1
                bg { Engine.sync.checklistSave(t.id, t.conv!!, null, title, false, pos) }
            }
        }

        if (t.conv != null) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardTitle("Follow-up reminders"); Spacer(Modifier.weight(1f))
                if (canEdit) SoftBtn(if (t.followUp() == null) "Set up" else "Change") { followEdit = true }
            }
            val fu = t.followUp()
            val active = fu != null && fu.optDouble("until", 0.0).let { it <= 0 || SwiftDate.toMillis(it) > System.currentTimeMillis() }
            Text(if (fu != null && active) followUpText(fu) else "None — the people on it get reminded at the times you pick until it's done.", color = Look.soft, fontSize = 13.sp)
        }
        TaskFilesBlock(t, tick)
        TaskExpensesBlock(t, tick)

        Spacer(Modifier.height(18.dp))
        CardTitle("Comments")
        if (t.comments.isEmpty()) Text("No comments yet.", color = Look.soft, fontSize = 13.sp)
        t.comments.sortedBy { it.optDouble("at", 0.0) }.forEach { c ->
            val at = c.optDouble("at", 0.0).takeIf { it > 0 }?.let { " · " + day(SwiftDate.toMillis(it)) + " " + hm(SwiftDate.toMillis(it)) } ?: ""
            Column(Modifier.padding(vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Look.t.card).padding(12.dp)) {
                Text(Engine.store.name(c.optString("from")) + at, fontSize = 11.sp, color = Look.accText)
                Text(c.optString("body"), color = Look.ink)
            }
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(comment, { comment = it }, "Add a comment", Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Btn("Send", enabled = comment.isNotBlank()) { val c = comment.trim(); comment = ""; bg { Engine.sync.comment(t.id, c) } }
        }

        Spacer(Modifier.height(18.dp))
        CardTitle("History — everything that happened")
        if (history.isEmpty()) Text("Changes made from now on are kept here.", color = Look.soft, fontSize = 13.sp)
        history.take(40).forEach { h ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text(day(h.optLong("at")) + " " + hm(h.optLong("at")), Modifier.width(150.dp), fontSize = 12.sp, color = Look.soft)
                Text(h.optString("t"), fontSize = 13.sp, color = Look.ink)
            }
        }

        if (t.createdBy == me) {
            Spacer(Modifier.height(20.dp))
            if (!confirmDelete) SoftBtn("Delete task", color = Look.redText) { confirmDelete = true }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Delete for everyone in the chat?", color = Look.redText); Spacer(Modifier.width(8.dp))
                Btn("Delete", color = Look.red) { bg { Engine.sync.deleteTask(t.id) }; onGone() }
                Spacer(Modifier.width(6.dp)); SoftBtn("Cancel") { confirmDelete = false }
            }
        }
    }
    if (editing) EditTaskDialog(t) { editing = false }
    if (reopening) {
        var why by remember { mutableStateOf("") }
        Sheet("Reopen task", { reopening = false }, 460) {
            Text("“${t.title}” goes back to To do. The reason is added as a comment for everyone on it.", color = Look.soft, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp)); Field(why, { why = it }, "Reason (optional)", Modifier.fillMaxWidth())
            ButtonBar { SoftBtn("Cancel") { reopening = false }
                Btn("Reopen") { val r = why.trim(); bg { Engine.sync.setTaskStatus(t.id, "open"); if (r.isNotEmpty()) Engine.sync.comment(t.id, "Reopened: $r") }; reopening = false } }
        }
    }
    if (followEdit) FollowUpSheet(t.followUp(), conv?.isGroup == true, { followEdit = false }) { f ->
        bg { if (f == null) Engine.sync.updateTask(t.id, "stopped follow-ups") { p -> p.put("followUp", JSONObject(t.followUp().toString()).put("until", SwiftDate.now()).toString()); listOf("followUp") }
             else Engine.sync.updateTask(t.id, "set follow-ups: ${followUpText(f)}") { p -> p.put("followUp", f.toString()); listOf("followUp") } }
    }
    if (saveTemplate) {
        var nm by remember { mutableStateOf(t.title) }
        Sheet("Save as template", { saveTemplate = false }, 440) {
            Text("Keeps the title, details, priority and steps so you can start the same task again in one click.", color = Look.soft, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp)); Field(nm, { nm = it }, "Template name", Modifier.fillMaxWidth())
            ButtonBar { SoftBtn("Cancel") { saveTemplate = false }
                Btn("Save", enabled = nm.isNotBlank()) { TaskTemplates.save(nm.trim(), t, stepList.map { it.p.optString("title") }); Toast.show("Template saved"); saveTemplate = false } }
        }
    }
    if (addPeople && conv != null) PeopleDialog(t, conv.members.filter { it != me && it.isNotEmpty() }) { addPeople = false }
}

/** Title, details, priority and due date of an existing task (last change wins per field, like the phones). */
@Composable
private fun EditTaskDialog(t: TaskRec, onClose: () -> Unit) {
    var title by remember { mutableStateOf(t.title) }
    var notes by remember { mutableStateOf(t.p.optString("notes")) }
    var pr by remember { mutableIntStateOf(t.p.optInt("priority", 1)) }
    var due by remember { mutableStateOf(t.due?.let { SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date(it)) } ?: "") }
    var err by remember { mutableStateOf("") }
    Sheet("Edit task", onClose) {
        Field(title, { title = it }, "Title", Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp))
        Field(notes, { notes = it }, "Details (optional)", Modifier.fillMaxWidth(), singleLine = false, minHeight = 80); Spacer(Modifier.height(8.dp))
        Field(due, { due = it }, "Due date dd-mm-yyyy (empty = none)", Modifier.fillMaxWidth()); Spacer(Modifier.height(10.dp))
        Text("Priority", color = Look.soft, fontSize = 12.sp); Choice(priorities.indices.map { it to priorities[it] }, pr) { pr = it }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        ButtonBar { SoftBtn("Cancel") { onClose() }; Spacer(Modifier.width(8.dp))
            Btn("Save", enabled = title.isNotBlank()) {
                val dueMs = parseDay(due)
                if (due.isNotBlank() && dueMs == null) { err = "Write the date like 25-12-2026."; return@Btn }
                val nt = title.trim(); val nn = notes.trim(); val np = pr
                bg { Engine.sync.updateTask(t.id, "edited it") { p ->
                    p.put("title", nt).put("notes", nn).put("priority", np)
                    if (dueMs == null) p.remove("dueAt") else p.put("dueAt", SwiftDate.from(dueMs))
                    listOf("title", "notes", "priority", "dueAt") } }
                Toast.show("Saved"); onClose()
            } }
    }
}

/** Who the task is for. New people get it as a request and start once they accept. */
@Composable
private fun PeopleDialog(t: TaskRec, members: List<String>, onClose: () -> Unit) {
    var pick by remember { mutableStateOf(t.assignees.toSet()) }
    Sheet("People on this task", onClose) {
        Text("New people get it as a request and start once they accept.", color = Look.soft, fontSize = 13.sp)
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            members.forEach { u -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.androidxClick { pick = if (u in pick) pick - u else pick + u }) {
                Checkbox(u in pick, { pick = if (it) pick + u else pick - u }); Text(Engine.store.name(u), color = Look.ink) } }
        }
        Spacer(Modifier.height(12.dp))
        ButtonBar { SoftBtn("Cancel") { onClose() }; Spacer(Modifier.width(8.dp))
            Btn("Save") { val list = pick.toList()
                bg { Engine.sync.updateTask(t.id, "changed who it's for", loud = true) { p -> p.put("assignees", JSONArray(list)); if (list.any { it != Engine.store.me }) p.put("needsAcceptance", true); listOf("assignees") } }
                onClose() } }
    }
}

fun parseDay(s: String): Long? = if (s.isBlank()) null else runCatching {
    // 21 Dec 2026: 5/1/2027, 05.01.2027, 5-1-27 and "5 1 2027" are read too (only 05-01-2027 was, so dates "would not save").
    val parts = s.trim().split(Regex("[-/. ]+")).filter { it.isNotEmpty() }
    require(parts.size == 3 && parts.all { p -> p.all { it.isDigit() } })
    val year = parts[2].toInt().let { if (it < 100) 2000 + it else it }
    val d = SimpleDateFormat("dd-MM-yyyy", Locale.US).apply { isLenient = false }.parse("%02d-%02d-%04d".format(parts[0].toInt(), parts[1].toInt(), year))!!
    Calendar.getInstance().apply { time = d; set(Calendar.HOUR_OF_DAY, 18) }.timeInMillis
}.getOrNull()

@Composable
private fun NewTaskDialog(onClose: () -> Unit) {
    val me = Engine.store.me
    val chats = remember { synchronized(Engine.store) { Engine.store.convs.values.filter { !it.left }.map { it.copy() } }.sortedByDescending { it.updated } }
    var convID by remember { mutableStateOf(chats.firstOrNull()?.id ?: "") }
    var chatQuery by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    var pr by remember { mutableIntStateOf(1) }
    var people by remember { mutableStateOf(setOf<String>()) }
    var stepsText by remember { mutableStateOf("") }
    var startNow by remember { mutableStateOf(false) }
    var policy by remember { mutableStateOf("any") }
    var eachSteps by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val templates = remember { TaskTemplates.all() }
    val conv = chats.firstOrNull { it.id == convID }
    val members = conv?.members?.filter { it != me && it.isNotEmpty() } ?: emptyList()
    LaunchedEffect(convID) { people = if (conv != null && !conv.isGroup) members.toSet() else emptySet() }
    Sheet("New task", onClose, 600) {
        ScanButtonPc(remember { ScanSpec("Scan a letter or notice into a task", "a letter, notice, circular or instruction that asks for something to be done",
            listOf(ScanField("title", "What has to be done (short)"), ScanField("notes", "Details", ScanType.LONG), ScanField("due", "Last date / deadline", ScanType.DATE))) }) { o ->
            o.str("title")?.let { title = it }; o.str("notes")?.let { notes = it }
            o.date("due")?.let { due = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date(it)) }
        }
        if (templates.isNotEmpty()) {
            Text("Start from a template", color = Look.soft, fontSize = 12.sp)
            Choice(templates.map { it.optString("name") to it.optString("name") }, "") { n -> templates.firstOrNull { it.optString("name") == n }?.let { tp ->
                title = tp.optString("title"); notes = tp.optString("notes"); pr = tp.optInt("priority", 1)
                stepsText = tp.optJSONArray("steps")?.let { a -> (0 until a.length()).joinToString("\n") { a.optString(it) } } ?: "" } }
            Spacer(Modifier.height(10.dp))
        }
        FormSection("1  The task", "What needs doing, and by when.") {
            Field(title, { title = it }, "", Modifier.fillMaxWidth(), label = "Title")
            Spacer(Modifier.height(14.dp))
            Field(notes, { notes = it }, "", Modifier.fillMaxWidth(), singleLine = false, minHeight = 90, label = "Details (optional)")
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Field(due, { due = it }, "25-12-2026", Modifier.weight(1f), label = "Due date (optional)"); Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) { Text("Priority", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(4.dp)); Choice(priorities.indices.map { it to priorities[it] }, pr) { pr = it } }
            }
        }
        FormSection("2  Where and for whom", "The task lives in one chat; everyone in it sees the updates.") {
        Field(chatQuery, { chatQuery = it }, "Type to find a chat", Modifier.fillMaxWidth(), label = "In which chat")
        Spacer(Modifier.height(8.dp))
        Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
            chats.filter { chatQuery.isBlank() || chatTitle(it).contains(chatQuery, true) }.take(40).forEach { c ->
                Text(chatTitle(c), Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (c.id == convID) Look.accTint else Color.Transparent)
                    .androidxClick { convID = c.id }.padding(8.dp), color = Look.ink)
            }
        }
        if (conv != null && conv.isGroup && members.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            CardTitle("For whom (none ticked = everyone in the group)")
            Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
                members.forEach { u -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.androidxClick { people = if (u in people) people - u else people + u }) {
                    Checkbox(u in people, { people = if (it) people + u else people - u }); Text(Engine.store.name(u), color = Look.ink) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(startNow, { startNow = it }); Text("Starts at once (no Accept needed)", color = Look.ink, fontSize = 13.sp) }
            if (people.size > 1) {
                Text("When is it done?", color = Look.soft, fontSize = 12.sp)
                Choice(listOf("any" to "When anyone finishes", "all" to "When everyone finishes"), policy) { policy = it }
                if (policy == "all") Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(eachSteps, { eachSteps = it }); Text("Each person gets their own copy of the steps", color = Look.ink, fontSize = 13.sp) }
            }
        }
        }
        FormSection("3  Steps (optional)", "One step per line — each becomes a tick box.") {
            Field(stepsText, { stepsText = it }, "", Modifier.fillMaxWidth(), singleLine = false, minHeight = 90, label = "Steps")
        }
        if (error.isNotEmpty()) Text(error, color = Look.redText, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Create task", enabled = title.isNotBlank() && convID.isNotEmpty()) {
                val dueMs = parseDay(due)
                if (due.isNotBlank() && dueMs == null) { error = "Write the date like 25-12-2026."; return@Btn }
                val everyone = (conv?.isGroup == true && people.isEmpty()) || startNow
                val who = if (conv?.isGroup == true) people.toList() else members
                val t = title.trim(); val n = notes.trim(); val c = convID; val p = pr
                val st = stepsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val id = com.jondhale.iteam.newID()
                val pol = if (who.size > 1) policy else "any"; val each = pol == "all" && eachSteps
                bg {
                    Engine.sync.createTask(c, t, n, who, dueMs, p, everyone, policy = pol, personSteps = if (each) who.associateWith { st } else emptyMap(), taskID = id)
                    if (!each) st.forEachIndexed { i, s -> Engine.sync.checklistSave(id, c, null, s, false, i.toDouble()) }
                }
                Toast.show("Task created — $t"); onClose()
            } }
    }
}
