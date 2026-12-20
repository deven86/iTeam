package com.jondhale.iteam

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val priorities = listOf("Low", "Normal", "High", "Urgent")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksTab(app: AppState, open: (Page) -> Unit) {
    val me = app.store.me
    var filter by remember { mutableIntStateOf(0) }
    val all = remember(app.tick) { app.store.taskList() }
    val shown = all.filter { t ->
        when (filter) {
            0 -> t.status != "done" && (t.assignees.contains(me) || t.assignees.isEmpty())
            1 -> t.status != "done" && t.createdBy == me
            2 -> t.needsAcceptance && t.assignees.contains(me) && t.answer(me) == null
            3 -> t.status != "done" && t.conv?.let { app.store.conv(it)?.isGroup } == true
            else -> t.status == "done"
        }
    }.sortedWith(compareBy<TaskRec> { it.due ?: Long.MAX_VALUE }.thenByDescending { it.updated })
    val now = System.currentTimeMillis()
    val open = all.filter { it.status != "done" && !it.deleted }
    val mine = open.filter { it.assignees.contains(me) || it.assignees.isEmpty() }
    val endOfToday = lastDays(1)[0].second + 86_400_000L
    val today = mine.filter { (it.due ?: Long.MAX_VALUE) < endOfToday }
    val overdue = open.filter { (it.due ?: Long.MAX_VALUE) < now }
    val toAccept = open.filter { it.needsAcceptance && it.assignees.contains(me) && it.answer(me) == null }
    val upcoming = open.sortedBy { it.due ?: Long.MAX_VALUE }.take(8)
    val days = lastDays(7)
    val doneByDay = days.map { (_, start) -> all.count { it.status == "done" && it.updated in start until start + 86_400_000L }.toFloat() }
    fun people(t: TaskRec) = t.assignees.map { app.store.name(it) }
    val badgeCounts = remember(app.tick) { TaskBadges.counts(app.store) }
    fun leftText(t: TaskRec) = t.due?.let { d -> val days2 = ((d - now) / 86_400_000L).toInt()
        when { d < now -> "Overdue"; days2 == 0 -> "Due today"; days2 == 1 -> "1 day remaining"; else -> "$days2 days remaining" } } ?: "No due date"
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 100.dp)) {
            item {
                DashHeader("Hello, " + app.store.myName.substringBefore(' ').ifBlank { "there" },
                    "You have ${today.size} task${if (today.size == 1) "" else "s"} today") {
                    Row {
                    IconButton({ open(Page.Meetings) }) { Icon(Icons.Default.Groups, "Meetings", tint = Brand) }
                    // The same lists with a QR per task: scan one to open that task (members of its chat only).
                    TaskQRButton(app, open)
                    // All open and finished tasks as a PDF (with the company logo when a company is selected).
                    PdfButton("Tasks", tr("Tasks report"), charts = { listOf(Chart(Chart.Kind.PIE, tr("Open vs done"),
                        listOf(tr("Open"), tr("Done")), listOf(open.size.toDouble(), all.count { it.status == "done" && !it.deleted }.toDouble()))) }) {
                        fun line(t: TaskRec) = "• " + t.title + (t.due?.let { "  ·  " + tr("due") + " " + dateText(it) } ?: "") +
                            (if (t.assignees.isEmpty()) "" else "  ·  " + t.assignees.joinToString { app.store.name(it) }) +
                            (if (t.due != null && t.due!! < now && t.status != "done") "  ·  " + tr("Overdue") else "")
                        listOf("## " + tr("Open") + " (${open.size})") + open.sortedBy { it.due ?: Long.MAX_VALUE }.map(::line) +
                            listOf("", "## " + tr("Done") + " (${all.count { it.status == "done" && !it.deleted }})") +
                            all.filter { it.status == "done" && !it.deleted }.sortedByDescending { it.updated }.take(300).map(::line)
                    }
                    }
                }
            }
            item { StatRow(Triple("Open", "${mine.size}", null), Triple("Overdue", "${overdue.size}", null), Triple("To accept", "${toAccept.size}", { filter = 2 })) }
            item { MyBadgeCard(app.store) { open(Page.Rewards) } }
            item { ModuleBadgesCard(app.store) }
            item {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip({ open(Page.Meetings) }, { Text(tr("Meetings")) }, leadingIcon = { Icon(Icons.Default.Groups, null, Modifier.size(18.dp)) })
                    AssistChip({ open(Page.MyDay) }, { Text(tr("My Day")) }, leadingIcon = { Icon(Icons.Default.WbSunny, null, Modifier.size(18.dp)) })
                    AssistChip({ open(Page.Events) }, { Text(tr("Events")) }, leadingIcon = { Icon(Icons.Default.Celebration, null, Modifier.size(18.dp)) })
                }
            }
            if (upcoming.isNotEmpty()) {
                item { SectionTitle(tr("Upcoming tasks"), upcoming.size) }
                item {
                    HorizontalCards {
                        upcoming.forEachIndexed { i, t ->
                            val n = t.assignees.size.coerceAtLeast(1)
                            VioletCard(t.title, t.conv?.let { app.store.conv(it)?.title } ?: "Personal",
                                t.due?.let { dateText(it) } ?: "", leftText(t), people(t),
                                progress = if (t.assignees.size > 1) t.doneBy.size.toFloat() / n else null,
                                modifier = Modifier.width(250.dp), filled = i % 2 == 0) { open(Page.Task(t.id)) }
                        }
                    }
                }
            }
            item { BarChartCard("Completed this week", "${doneByDay.sum().toInt()} done", days.map { it.first }, doneByDay) }
            item {
                ScrollableTabRow(filter, edgePadding = 8.dp, containerColor = Color.Transparent) {
                    listOf("For me", "I assigned", "To accept", "Groups", "Done").forEachIndexed { i, s -> Tab(filter == i, { filter = i }, text = { Text(tr(s)) }) }
                }
            }
            if (shown.isEmpty()) item { Centered(tr("No tasks here.\n\nCreate a task from any chat with the ✓+ button, or long-press a message → Make a task.")) }
            if (filter == 3) {
                // Group tasks, grouped by group, with each person's progress and badge.
                val byGroup = shown.groupBy { t -> t.conv?.let { app.store.conv(it)?.title } ?: "Group" }.toSortedMap()
                byGroup.forEach { (group, list) ->
                    item(key = "g-$group") { SectionTitle(group, list.size) }
                    items(list, key = { "g-" + it.id }) { t ->
                        Card(onClick = { open(Page.Task(t.id)) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(t.title, fontWeight = FontWeight.SemiBold)
                                Text(leftText(t), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                val ppl = t.assignees.ifEmpty { t.conv?.let { app.store.conv(it)?.members } ?: emptyList() }
                                if (ppl.isNotEmpty()) Column(Modifier.padding(top = 6.dp)) {
                                    ppl.take(8).forEach { u ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(if (t.doneBy.containsKey(u)) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null, Modifier.size(16.dp),
                                                tint = if (t.doneBy.containsKey(u)) Color(0xFF22C55E) else MaterialTheme.colorScheme.outline)
                                            Spacer(Modifier.width(6.dp))
                                            Text(app.store.name(u), style = MaterialTheme.typography.bodyMedium)
                                            NameMedal(badgeCounts, u)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else run {
                items(shown, key = { it.id }) { t ->
                    ListItem(modifier = Modifier.clickable { open(Page.Task(t.id)) },
                        leadingContent = {
                            Icon(if (t.status == "done") Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                                tint = if (t.status == "done") Color(0xFF22C55E) else priorityColor(t.p.optInt("priority", 1)))
                        },
                        headlineContent = { Text(t.title, fontWeight = FontWeight.SemiBold) },
                        supportingContent = {
                            val conv = t.conv?.let { app.store.conv(it)?.title } ?: "Personal"
                            val due = t.due?.let { (if (it < System.currentTimeMillis() && t.status != "done") "⚠️ overdue " else "due ") + dateText(it) } ?: ""
                            Text(listOf(statusTitle(t.status), due, conv).filter { it.isNotEmpty() }.joinToString(" · "))
                        })
                    HorizontalDivider()
                }
            }
        }
    }
}

fun priorityColor(p: Int) = when (p) { 3 -> Color(0xFFE5484D); 2 -> Color(0xFFF59E0B); 0 -> Color.Gray; else -> Brand }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskScreen(app: AppState, id: String, onBack: () -> Unit, open: (Page) -> Unit) {
    val ctxR = androidx.compose.ui.platform.LocalContext.current
    val t = remember(app.tick, id) { app.store.task(id) } ?: run {
        // Opened from a link or a scanned code on a phone that does not hold the task.
        Scaffold(topBar = { TopAppBar(title = { Text(tr("Task")) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) }) { pad ->
            Box(Modifier.padding(pad)) { Centered(tr("You are not a member") + "\n\n" + tr("This task belongs to a chat or group you are not part of, or it was deleted. Ask the person who shared it to add you.")) }
        }
        return
    }
    val me = app.store.me
    val scope = rememberCoroutineScope()
    var comment by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(false) }
    if (history) TaskHistoryDialog(app, id, t.title) { history = false }
    var declining by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val myAnswer = t.answer(me)
    val mustAnswer = t.needsAcceptance && t.assignees.contains(me) && myAnswer == null && t.createdBy != me
    Scaffold(topBar = {
        TopAppBar(title = { Text(tr("Task")) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }, actions = {
            t.conv?.let { c -> IconButton({ open(Page.Chat(c)) }) { Icon(Icons.Default.Chat, "Chat") } }
            if (t.createdBy == me && !t.deleted) IconButton({ confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete") }
        })
    }, bottomBar = {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(comment, { comment = it }, placeholder = { Text(tr("Comment")) }, modifier = Modifier.weight(1f), maxLines = 4)
            IconButton({ val c = comment.trim(); if (c.isNotEmpty()) { comment = ""; app.run(scope) { app.sync.comment(id, c) } } }) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Brand)
            }
        }
    }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
            val badgeCounts = remember(app.tick) { TaskBadges.counts(app.store) }
            val pr = t.p.optInt("priority", 1)
            val overdue = t.due != null && t.due!! < System.currentTimeMillis() && t.status != "done"
            // Hero card: title, priority, due, creator.
            Box(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Brand, Color(0xFF9F7AEA), priorityColor(pr).copy(alpha = 0.85f))))
                .padding(18.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(priorities.getOrElse(pr) { "Normal" } + " " + tr("priority"))
                        if (t.due != null) { Spacer(Modifier.width(6.dp)); Pill((if (overdue) "⚠️ " else "📅 ") + dateText(t.due!!)) }
                        if (t.p.optString("repeatRule", "none") != "none") { Spacer(Modifier.width(6.dp)); Pill("🔁") }
                    }
                    Text(t.title, Modifier.padding(top = 10.dp), color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (t.p.optString("notes").isNotBlank()) Text(t.p.optString("notes"), Modifier.padding(top = 6.dp), color = Color.White.copy(alpha = 0.9f))
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(app.store.name(t.createdBy), 26, photo = app.store.photoOf(t.createdBy))
                        Spacer(Modifier.width(8.dp))
                        PersonThemed(app, t.createdBy) { Text(tr("Created by") + " " + (if (t.createdBy == me) tr("you") else app.store.name(t.createdBy)) +
                            (t.conv?.let { " · " + (app.store.conv(it)?.title ?: "") } ?: ""), color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) }
                    }
                }
            }
            if (t.deleted) Text(tr("Deleted by the creator"), Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error)

            if (mustAnswer) PremiumCard {
                Text("${app.store.name(t.createdBy)} " + tr("assigned this to you"), fontWeight = FontWeight.Bold)
                Row(Modifier.padding(top = 8.dp)) {
                    Button({ app.run(scope) { app.sync.answerTask(id, true, "") } }) { Text(tr("Accept")) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton({ declining = true }) { Text(tr("Decline")) }
                }
            }

            TextButton({ history = true }) { Text("🕘 " + tr("History — everything that happened")) }
            TrailBlock(app, "task:$id", t.title, t.conv.orEmpty(), open)
            LedgerBlock(app, "task:$id", t.title, t.conv.orEmpty(), "")
            // Status: three big segments.
            PremiumCard {
                Text(tr("Status"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp)) {
                    listOf(Triple("open", "To do", Icons.Default.RadioButtonUnchecked), Triple("inProgress", "In progress", Icons.Default.Autorenew), Triple("done", "Done", Icons.Default.CheckCircle)).forEach { (st, label, icon) ->
                        val on = t.status == st
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) (if (st == "done") Color(0xFF22C55E) else Brand) else Color.Transparent)
                            .clickable(enabled = !t.deleted && !mustAnswer && !on) { app.run(scope) { app.sync.setTaskStatus(id, st) } }.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, null, Modifier.size(16.dp), tint = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(4.dp))
                            Text(tr(label), color = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
                if (t.p.optString("policy") == "all" && t.assignees.contains(me)) {
                    val mine = t.doneBy.containsKey(me)
                    OutlinedButton({ app.run(scope) { app.sync.taskPart(id, !mine) } }, Modifier.padding(top = 8.dp).fillMaxWidth()) {
                        Text(tr(if (mine) "Mark my part not done" else "Mark my part done"))
                    }
                }
            }

            // People with photos, answers, badges — and a little motivation.
            PremiumCard {
                val people = t.assignees
                val done = people.count { t.doneBy.containsKey(it) } + if (t.status == "done" && people.isEmpty()) 1 else 0
                val total = maxOf(1, people.size)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("People"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (people.size > 1) Text("$done / ${people.size} " + tr("done"), style = MaterialTheme.typography.labelLarge, color = Brand)
                }
                if (people.size > 1 || t.status == "done") LinearProgressIndicator(progress = { if (t.status == "done") 1f else done / total.toFloat() },
                    Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)), color = Color(0xFF22C55E))
                if (people.isEmpty()) Text(tr("Everyone in the chat"), Modifier.padding(top = 8.dp))
                people.forEach { u ->
                    val a = t.acceptance[u]
                    val (stateText, stateCol) = when {
                        t.doneBy.containsKey(u) || (t.status == "done" && people.size == 1) -> tr("Done") to Color(0xFF22C55E)
                        !t.needsAcceptance -> tr("Working on it") to Brand
                        a == null -> tr("Waiting") to Color(0xFFF59E0B)
                        a.startsWith("accepted") -> tr("Accepted") to Brand
                        else -> (tr("Declined") + (a.substringAfter("|", "").let { if (it.isEmpty()) "" else ": $it" })) to MaterialTheme.colorScheme.error
                    }
                    val n = badgeCounts[u] ?: 0
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(app.store.name(u), 40, photo = app.store.photoOf(u))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PersonThemed(app, u) { Text(if (u == me) tr("You") else app.store.name(u), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) }
                                Spacer(Modifier.width(4.dp)); NameMedal(badgeCounts, u)
                            }
                            val lv = TaskBadges.level(n); val nx = TaskBadges.next(n)
                            Text((lv?.let { TaskBadges.tier(it.tier).name + " · " } ?: "") + "$n " + tr("tasks done") + (nx?.let { " · " + (it.threshold - n) + " " + tr("to next badge") } ?: ""),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(stateText, Modifier.clip(RoundedCornerShape(50)).background(stateCol.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
                            color = stateCol, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                val cheer = when {
                    t.status == "done" -> tr("🎉 Done! Every finished task moves your badge up.")
                    overdue -> tr("⏰ It's past due — a quick update keeps everyone on track.")
                    people.size > 1 && done > 0 && done < people.size -> tr("💪 Almost there — finish together for the team badge.")
                    t.due != null -> tr("🏅 Finish on time for 3× points on the leaderboard.")
                    else -> tr("✨ Small steps count — every task done lifts your badge.")
                }
                Text(cheer, Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brand.copy(alpha = 0.08f)).padding(10.dp),
                    style = MaterialTheme.typography.bodySmall)
            }

            var editFollow by remember { mutableStateOf(false) }
            val fu = t.p.followUpObj()?.takeIf { f -> f.optDoubleOrNull("until")?.let { SwiftDate.toMillis(it) > System.currentTimeMillis() } ?: true }
            PremiumCard {
            CardTitle(Icons.Default.NotificationsActive, tr("Follow-ups"))
            Text(fu?.let { followUpText(it) } ?: tr("None"), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
            if (t.createdBy == me && t.status != "done") Row {
                TextButton({ editFollow = true }) { Text(if (fu == null) "Add follow-ups" else "Change") }
                if (fu != null) TextButton({ app.run(scope) { app.sync.updateTask(id, "stopped follow-ups") { p -> p.put("followUp", org.json.JSONObject(fu.toString()).put("until", SwiftDate.now()).toString()); listOf("followUp") } } }) { Text(tr("Stop")) }
            }
            }
            if (editFollow) FollowUpDialog(fu, app.store.conv(t.conv ?: "")?.isGroup == true, onDone = { editFollow = false }) { f ->
                if (f != null) app.run(scope) { app.sync.updateTask(id, "set follow-ups: ${followUpText(f)}") { p -> p.put("followUp", f.toString()); listOf("followUp") } }
            }

            TaskExtras(app, t)

            // Group tasks: the creator can add or remove people after creating the task.
            val gconv = t.conv?.let { app.store.conv(it) }
            if (gconv != null && gconv.isGroup && t.createdBy == me && t.status != "done") {
                PremiumCard {
                CardTitle(Icons.Default.GroupAdd, tr("People on this task"))
                t.assignees.forEach { u ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(if (u == me) "Me" else app.store.name(u), modifier = Modifier.weight(1f))
                        TextButton({ app.run(scope) { app.sync.updateTask(id, "removed ${app.store.name(u)}", loud = true) { p ->
                            p.put("assignees", org.json.JSONArray(t.assignees.filter { it != u })); listOf("assignees") } } }) { Text(tr("Remove"), color = MaterialTheme.colorScheme.error) }
                    }
                }
                var addOpen by remember { mutableStateOf(false) }
                val others = gconv.members.filter { it !in t.assignees }
                if (others.isNotEmpty()) Box {
                    OutlinedButton({ addOpen = true }) { Text("＋ Add people from ${gconv.title}") }
                    DropdownMenu(addOpen, { addOpen = false }) {
                        others.forEach { u -> DropdownMenuItem({ Text(if (u == me) "Me" else app.store.name(u)) }, {
                            addOpen = false
                            app.run(scope) { app.sync.updateTask(id, "added ${app.store.name(u)}", loud = true) { p ->
                                p.put("assignees", org.json.JSONArray(t.assignees + u)); listOf("assignees") } }
                        }) }
                    }
                }
                Text(tr("New people get it as a request and start once they accept."), style = MaterialTheme.typography.labelSmall)
                }
            }

            // Repeat (shared) and extra reminders (just for me) — for renewals and deadlines.
            PremiumCard {
            CardTitle(Icons.Default.Repeat, tr("Repeat & reminders"))
            val rules = listOf("none" to "Never", "daily" to "Every day", "weekly" to "Every week", "monthly" to "Every month", "yearly" to "Every year")
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                rules.forEach { (k, label) ->
                    FilterChip(t.p.optString("repeatRule", "none") == k, {
                        app.run(scope) { app.sync.updateTask(id, "set it to repeat ${label.lowercase()}") { p -> p.put("repeatRule", k); listOf("repeat") } }
                    }, { Text(label) }, modifier = Modifier.padding(end = 6.dp))
                }
            }
            if (t.due != null) {
                var picked by remember(id) { mutableStateOf(app.store.prefList("task.remind.$id", emptyList()).toSet()) }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TaskExtraReminders.options.forEach { (code, label) ->
                        FilterChip(code in picked, {
                            picked = if (code in picked) picked - code else picked + code
                            app.store.setPref("task.remind.$id", picked.toList()); Reminders.reschedule(ctxR)
                        }, { Text(label) })
                    }
                }
            }
            }
            PremiumCard {
                CardTitle(Icons.Default.Forum, tr("Comments"), if (t.comments.isEmpty()) "" else t.comments.size.toString())
                if (t.comments.isEmpty()) Text(tr("No comments yet."), Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                t.comments.sortedBy { it.optLong("at") }.forEach { c ->
                    val from = c.optString("from"); val mine = from == me
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Top) {
                        Avatar(app.store.name(from), 30, photo = app.store.photoOf(from)); Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp))
                            .background(if (mine) Brand.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant).padding(10.dp)) {
                            Text((if (mine) tr("You") else app.store.name(from)) + " · " + time(c.optLong("at")), style = MaterialTheme.typography.labelSmall, color = Brand, fontWeight = FontWeight.SemiBold)
                            Text(c.optString("body"), Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
    if (declining) AlertDialog(onDismissRequest = { declining = false }, title = { Text(tr("Decline the task?")) },
        text = { OutlinedTextField(note, { note = it }, label = { Text(tr("Reason (optional)")) }) },
        confirmButton = { TextButton({ declining = false; app.run(scope) { app.sync.answerTask(id, false, note.trim()) } }) { Text(tr("Decline")) } },
        dismissButton = { TextButton({ declining = false }) { Text(tr("Cancel")) } })
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text(tr("Delete this task for everyone?")) },
        confirmButton = { TextButton({ confirmDelete = false; app.run(scope) { app.sync.deleteTask(id) } }) { Text(tr("Delete")) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text(tr("Cancel")) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditorDialog(app: AppState, conv: Conv, onDone: () -> Unit) {
    val me = app.store.me
    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var priority by remember { mutableIntStateOf(1) }
    var due by remember { mutableStateOf<Long?>(null) }
    var pickDate by remember { mutableStateOf(false) }
    val people = remember { mutableStateListOf<String>().also { l -> if (!conv.isGroup) app.sync.peerOf(conv.id)?.let { l.add(it) } } }
    var everyone by remember { mutableStateOf(false) }
    // Group chats: 0 Everyone · 1 One person · 2 Each a checklist (same as iPhone).
    var mode by remember { mutableIntStateOf(0) }
    val steps = remember { mutableStateMapOf<String, String>() }
    val badgeCounts = remember(app.tick) { TaskBadges.counts(app.store) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var followUp by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var editFollow by remember { mutableStateOf(false) }
    if (editFollow) FollowUpDialog(followUp, conv.isGroup, onDone = { editFollow = false }) { followUp = it }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("New task")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ScanButton(app, remember { ScanSpec("Scan a letter or notice into a task", "a letter, notice, circular or instruction that asks for something to be done",
                    listOf(ScanField("title", "What has to be done (short)"), ScanField("notes", "Details", ScanType.LONG), ScanField("due", "Last date / deadline", ScanType.DATE))) }) { o ->
                    o.str("title")?.let { title = it }; o.str("notes")?.let { notes = it }; o.date("due")?.let { due = it }
                }
                OutlinedTextField(title, { title = it }, label = { Text(tr("Task")) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text(tr("Details (optional)")) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), maxLines = 4)
                FormLabel("Priority")
                Row { priorities.forEachIndexed { i, p -> FilterChip(priority == i, { priority = i }, label = { Text(p) }, modifier = Modifier.padding(end = 4.dp)) } }
                FormLabel("When")
                PickRow("Due date", due?.let { dateText(it) } ?: tr("No due date")) { pickDate = true }
                PickRow("Follow-up reminders", followUp?.let { followUpText(it) } ?: tr("None"), icon = Icons.Default.NotificationsActive) { editFollow = true }
                FormLabel("Assign to")
                if (conv.isGroup) {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("Everyone", "One person", "Each a checklist").forEachIndexed { i, l ->
                            FilterChip(mode == i, { mode = i; if (i == 1 && people.size > 1) { val f = people.first(); people.clear(); people.add(f) } },
                                { Text(tr(l)) }, modifier = Modifier.padding(end = 6.dp))
                        }
                    }
                    Text(tr(when (mode) { 0 -> "Shared with everyone in the chat — starts right away."
                        1 -> "One person does it. They must accept before it starts."
                        else -> "Each person gets their own steps. When they tick all of theirs, their part is done; the task completes when everyone's is." }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!conv.isGroup || mode != 0) conv.members.forEach { u ->
                    Row(Modifier.fillMaxWidth().clickable {
                        if (conv.isGroup && mode == 1) { people.clear(); people.add(u) } else if (u in people) people.remove(u) else people.add(u)
                    }, verticalAlignment = Alignment.CenterVertically) {
                        if (conv.isGroup && mode == 1) RadioButton(u in people, { people.clear(); people.add(u) })
                        else Checkbox(u in people, { if (it) people.add(u) else people.remove(u) })
                        Text(if (u == me) tr("Me") else app.store.name(u))
                        Spacer(Modifier.width(6.dp)); NameMedal(badgeCounts, u)
                    }
                }
                if (conv.isGroup && mode == 2) people.toList().forEach { u ->
                    OutlinedTextField(steps[u] ?: "", { steps[u] = it }, label = { Text(tr("Steps for") + " " + (if (u == me) tr("Me") else app.store.name(u))) },
                        placeholder = { Text(tr("One step per line")) }, minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
                if (!conv.isGroup) Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(everyone, { everyone = it }); Spacer(Modifier.width(8.dp))
                    Text(tr("Starts at once (no Accept needed)"), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            if (conv.isGroup && mode == 0) app.sync.createTask(conv.id, title.trim(), notes.trim(), emptyList(), due, priority, true, followUp)
                            else if (conv.isGroup && mode == 2) app.sync.createTask(conv.id, title.trim(), notes.trim(), people.toList(), due, priority, false, followUp,
                                policy = "all", personSteps = people.associateWith { (steps[it] ?: "").split('\n') })
                            else app.sync.createTask(conv.id, title.trim(), notes.trim(), people.toList(), due, priority, everyone, followUp)
                        }
                        app.changed(); onDone()
                    } catch (e: Exception) { app.toast = e.message }
                    busy = false
                }
            }, enabled = title.isNotBlank() && !busy && (!conv.isGroup || mode == 0 || people.isNotEmpty())) { Text(tr(if (busy) "Creating…" else "Create")) }
        },
        dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = due ?: System.currentTimeMillis())
        DatePickerDialog(onDismissRequest = { pickDate = false },
            confirmButton = { TextButton({ due = state.selectedDateMillis?.let { it + 18 * 3_600_000L }; pickDate = false }) { Text(tr("OK")) } },
            dismissButton = { TextButton({ due = null; pickDate = false }) { Text(tr("No date")) } }) { DatePicker(state) }
    }
}


/** "10:00 AM, 6:00 PM · Mon–Fri · until done" */
/** Extra reminders around the due date (same choices as the iPhone). Minutes: + before, - after; "D" daily after until done. */
object TaskExtraReminders {
    val options = listOf("43200" to "1 month before", "21600" to "15 days before", "10080" to "1 week before", "1440" to "1 day before", "60" to "1 hour before",
        "-1440" to "1 day after", "D" to "Every day after, until done", "-10080" to "1 week after", "-21600" to "15 days after", "-43200" to "1 month after")
}

fun followUpText(f: org.json.JSONObject): String {
    val times = f.optJSONArray("times")?.let { a -> (0 until a.length()).map { AttData.clock(a.optInt(it)) } } ?: emptyList()
    val wd = f.optJSONArray("weekdays")?.let { a -> (0 until a.length()).map { a.optInt(it) } }?.sorted() ?: emptyList()
    val names = listOf("", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    val days = when (wd) { listOf(2, 3, 4, 5, 6) -> "Mon–Fri"; (1..7).toList() -> "Every day"; listOf(2, 3, 4, 5, 6, 7) -> "Mon–Sat"; else -> wd.joinToString { names.getOrElse(it) { "" } } }
    val until = f.optDoubleOrNull("until")?.let { "until ${dateText(SwiftDate.toMillis(it))}" } ?: "until done"
    return "${times.joinToString()} · $days · $until${if (f.optBoolean("wholeGroup")) " · whole group" else ""}"
}

/** Pro follow-ups: 1–4 times a day, chosen weekdays, until a date or until done, optionally for the whole group. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FollowUpDialog(current: org.json.JSONObject?, group: Boolean, onDone: () -> Unit, onSave: (org.json.JSONObject?) -> Unit) {
    val times = remember { mutableStateListOf<Int>().apply { addAll(current?.optJSONArray("times")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: listOf(600)) } }
    val days = remember { mutableStateListOf<Int>().apply { addAll(current?.optJSONArray("weekdays")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: listOf(2, 3, 4, 5, 6)) } }
    var until by remember { mutableStateOf(current?.optDoubleOrNull("until")?.let { SwiftDate.toMillis(it) }) }
    var whole by remember { mutableStateOf(current?.optBoolean("wholeGroup") ?: false) }
    var pick by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Follow-up reminders")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(tr("Times a day (up to 4)"), style = MaterialTheme.typography.labelMedium)
            FlowRow { listOf(480, 540, 600, 660, 720, 840, 960, 1080, 1200).forEach { t ->
                FilterChip(t in times, { if (t in times) { if (times.size > 1) times.remove(t) } else if (times.size < 4) times.add(t) }, { Text(AttData.clock(t)) }, Modifier.padding(end = 4.dp)) } }
            Text(tr("Days"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
            FlowRow { listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEachIndexed { i, d -> val w = i + 1
                FilterChip(w in days, { if (w in days) { if (days.size > 1) days.remove(w) } else days.add(w) }, { Text(d) }, Modifier.padding(end = 4.dp)) } }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Switch(until == null, { until = if (it) null else System.currentTimeMillis() + 7 * 86_400_000L }); Spacer(Modifier.width(8.dp)); Text(tr("Until the task is done"))
            }
            until?.let { u -> TextButton({ pick = true }) { Text("Until ${dateText(u)}") } }
            if (group) Row(verticalAlignment = Alignment.CenterVertically) { Switch(whole, { whole = it }); Spacer(Modifier.width(8.dp)); Text(tr("Remind the whole group")) }
            Text(tr("Reminders ring on each involved phone (after they accept) until the task is completed."), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        }
    }, confirmButton = { TextButton({
        val f = org.json.JSONObject().put("times", org.json.JSONArray(times.sorted())).put("weekdays", org.json.JSONArray(days.sorted())).put("wholeGroup", whole)
        until?.let { f.put("until", SwiftDate.from(it)) }
        onSave(f); onDone()
    }) { Text(tr("Save")) } }, dismissButton = { Row {
        if (current != null) TextButton({ onSave(null); onDone() }) { Text(tr("Remove")) }
        TextButton(onDone) { Text(tr("Cancel")) }
    } })
    if (pick) { val st = rememberDatePickerState(initialSelectedDateMillis = until ?: System.currentTimeMillis())
        DatePickerDialog(onDismissRequest = { pick = false }, confirmButton = { TextButton({ until = st.selectedDateMillis?.let { it + 20 * 3_600_000L }; pick = false }) { Text(tr("OK")) } }) { DatePicker(st) } }
}


/** A soft white pill on the task hero card. */
@Composable
private fun Pill(text: String) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f)).padding(horizontal = 10.dp, vertical = 4.dp),
        color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
}

/** Rounded section card used on the task screen. */
@Composable
fun PremiumCard(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) { Column(Modifier.padding(16.dp), content = content) }
}


/** Section title inside a PremiumCard: icon, title, and a value on the right. */
@Composable
fun CardTitle(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, trailing: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Brand.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(17.dp), tint = Brand)
        }
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (trailing.isNotEmpty()) Text(trailing, style = MaterialTheme.typography.labelLarge, color = Brand, fontWeight = FontWeight.SemiBold)
    }
}
