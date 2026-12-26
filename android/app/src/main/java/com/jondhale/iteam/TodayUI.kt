package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The screens designed on 20 Dec 2026 ("iTeam — five new screens"): Today, the task cards, the people cluster at the
// top of a task, and the month calendar of Law Pro. They read what the modules already keep (TodayCore.kt).

private val TdGreen = Color(0xFF22C55E)
private val TdAmber = Color(0xFFF59E0B)
private val TdRed = Color(0xFFDC2626)

// ───────────────────────── Today ─────────────────────────

/** The "Today" pill at the top left of Chats: the number is what waits on me plus what needs attention. */
@Composable
fun TodayPill(app: AppState, open: (Page) -> Unit) {
    val n by produceState(0, app.tick) {
        value = withContext(Dispatchers.Default) { runCatching { app.sync.today().let { it.decide.size + it.attention.size } }.getOrDefault(0) }
    }
    Row(Modifier.clip(RoundedCornerShape(50)).background(Brand).clickable { open(Page.Today) }.padding(start = 12.dp, end = if (n > 0) 6.dp else 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.WbSunny, null, Modifier.size(15.dp), tint = Color.White)
        Spacer(Modifier.width(5.dp))
        Text(tr("Today"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        if (n > 0) {
            Spacer(Modifier.width(6.dp))
            Text(if (n > 99) "99+" else "$n", Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 6.dp, vertical = 1.dp), color = Brand, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }
    }
}

@Composable
private fun TodayLine(r: TodayRow, onClick: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().clickable(enabled = onClick != null) { onClick?.invoke() }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background((if (r.red) TdRed else Brand).copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { Text(r.icon, fontSize = 17.sp) }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(r.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(r.detail, fontSize = 12.5.sp, color = if (r.red) TdRed else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val t = r.timeText()
        if (t.isNotEmpty() && !r.red) Text(t, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
        if (onClick != null) Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun TodayCard(title: String, count: Int?, color: Color = Brand, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (count != null) Text("$count", Modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 2.dp), color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(app: AppState, onBack: () -> Unit, open: (Page) -> Unit) {
    // The four looks show the day in their own way; "As a list" shows it as before.
    var asList by remember { mutableStateOf(false) }
    if (LookState.design.isNotEmpty() && !asList) { DesignTodayScreen(app, onBack, open) { asList = true }; return }
    val data by produceState<TodayData?>(null, app.tick) { value = withContext(Dispatchers.Default) { runCatching { app.sync.today() }.getOrNull() } }
    Scaffold(topBar = { PremiumTopBar(tr("Today"), onBack) {
        IconButton({ open(Page.Profile) }) { Avatar(app.store.myName, 30, photo = app.store.photoOf(app.store.me)) }
    } }) { pad ->
        val d = data
        if (d == null) { Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Scaffold }
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)) {
            item {
                Text(java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(java.util.Date()),
                    Modifier.padding(start = 20.dp, top = 6.dp, bottom = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Decide today: everything waiting on me, by module.
            item {
                TodayCard(tr("Decide today"), d.decide.size, if (d.decide.isEmpty()) TdGreen else TdAmber) {
                    if (d.decide.isEmpty()) Text(tr("Nothing is waiting on you. 🎉"), Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else {
                        Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            d.groups.forEach { (m, n) ->
                                Text("$m  $n", Modifier.clip(RoundedCornerShape(50)).background(Brand.copy(alpha = 0.10f)).padding(horizontal = 10.dp, vertical = 5.dp), color = Brand, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        d.decide.take(4).forEach { i ->
                            TodayLine(TodayRow("✅", i.title, i.module + " · " + i.detail + (i.amount?.let { " · " + money(it) } ?: ""), null, i.open, i.waitingDays >= 7)) { open(Page.Approvals) }
                        }
                        Button({ open(Page.Approvals) }, Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            Text(if (d.decide.size > 4) tr("Open all") + " (${d.decide.size})" else tr("Approve or reject"))
                        }
                    }
                }
            }
            // Needs your attention: what has waited too long.
            item {
                TodayCard(tr("Needs your attention"), d.attention.size, if (d.attention.isEmpty()) TdGreen else TdRed) {
                    if (d.attention.isEmpty()) Text(tr("Nothing is late or stuck."), Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    d.attention.forEach { r -> TodayLine(r, r.go?.let { g -> { open(g.page()) } }) }
                }
            }
            // Today's schedule, from every module.
            item {
                TodayCard(tr("Today's schedule"), d.schedule.size) {
                    if (d.schedule.isEmpty()) Text(tr("Nothing is listed for today."), Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    d.schedule.forEach { r -> TodayLine(r, r.go?.let { g -> { open(g.page()) } }) }
                }
            }
            // Present now, for the companies I run.
            if (d.present.isNotEmpty()) item {
                TodayCard(tr("Present now"), null) {
                    d.present.forEach { p ->
                        Column(Modifier.fillMaxWidth().clickable { open(Page.AttCompany(p.companyID)) }.padding(top = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.company, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${p.present} / ${p.total}", fontWeight = FontWeight.Bold, color = if (p.present * 2 >= p.total) TdGreen else TdAmber)
                            }
                            LinearProgressIndicator(progress = { if (p.total == 0) 0f else p.present / p.total.toFloat() },
                                Modifier.fillMaxWidth().padding(top = 6.dp).height(7.dp).clip(RoundedCornerShape(4.dp)), color = TdGreen)
                            val parts = listOfNotNull(if (p.notIn > 0) "${p.notIn} " + tr("not in yet") else null, if (p.onLeave > 0) "${p.onLeave} " + tr("on leave") else null,
                                if (p.absent > 0) "${p.absent} " + tr("absent") else null)
                            if (parts.isNotEmpty()) Text(parts.joinToString(" · "), Modifier.padding(top = 4.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── Faces ─────────────────────────

/** Round faces overlapping in a row, with "+3" for the rest. */
@Composable
fun FaceRow(app: AppState, users: List<String>, size: Int = 26, max: Int = 4) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        users.take(max).forEachIndexed { i, u ->
            Box(Modifier.offset(x = (-(size / 4) * i).dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface).padding(1.5.dp)) {
                Avatar(app.store.name(u), size, photo = app.store.photoOf(u))
            }
        }
        if (users.size > max) Text("+${users.size - max}", Modifier.offset(x = (-(size / 4) * (max - 1)).dp).padding(start = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A person's state on a task: (label, colour, mark on the face). */
private fun taskState(t: TaskRec, u: String): Triple<String, Color, String> {
    val a = t.acceptance[u]
    return when {
        t.doneBy.containsKey(u) || (t.status == "done" && t.assignees.size <= 1) -> Triple(tr("Done"), TdGreen, "✓")
        !t.needsAcceptance -> Triple(tr("Working on it"), Brand, "")
        a == null -> Triple(tr("Waiting"), TdAmber, "…")
        a.startsWith("accepted") -> Triple(tr("Accepted"), Brand, "✓")
        else -> Triple(tr("Declined"), TdRed, "✕")
    }
}

/** The top of a task: the people as a cluster of faces of different sizes, each with its mark, and what the task is
 *  connected to as round bubbles underneath. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskPeopleCluster(app: AppState, t: TaskRec, info: TaskCardInfo?) {
    val people = (listOf(t.createdBy) + t.assignees).filter { it.isNotEmpty() }.distinct()
    val sizes = listOf(64, 52, 46, 42, 40, 38)
    Card(Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                people.take(8).forEachIndexed { i, u ->
                    val creator = u == t.createdBy
                    val (label, col, mark) = if (creator && u !in t.assignees) Triple(tr("Created it"), Brand, "★") else taskState(t, u)
                    val s = sizes.getOrElse(i) { 38 }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width((s + 28).dp)) {
                        Box {
                            Box(Modifier.clip(CircleShape).border(2.5.dp, col, CircleShape).padding(3.dp)) { Avatar(app.store.name(u), s, photo = app.store.photoOf(u)) }
                            if (mark.isNotEmpty()) Text(mark, Modifier.align(Alignment.BottomEnd).clip(CircleShape).background(col).padding(horizontal = 5.dp, vertical = 1.dp),
                                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(if (u == app.store.me) tr("You") else app.store.name(u).substringBefore(' '), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp))
                        Text(label, fontSize = 10.5.sp, color = col, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (people.size > 8) Text("+${people.size - 8}", Modifier.padding(bottom = 26.dp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (t.assignees.isEmpty()) Text(tr("Everyone in the chat"), Modifier.padding(top = 8.dp), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (info != null) {
                Text(tr("Connected to this task"), Modifier.padding(top = 14.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinkBubble("☑️", tr("Checklist"), if (info.steps == 0) "—" else "${info.stepsDone}/${info.steps}")
                    LinkBubble("📎", tr("Files"), if (info.files == 0) "—" else "${info.files}")
                    LinkBubble("💬", tr("Comments"), if (info.comments == 0) "—" else "${info.comments}")
                    LinkBubble("💰", tr("Expenses"), if (info.spent == 0.0) "—" else money(info.spent))
                    LinkBubble("📅", tr("Meetings"), if (info.meetings == 0) "—" else "${info.meetings}")
                }
            }
        }
    }
}

@Composable
private fun LinkBubble(icon: String, label: String, value: String) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) { Text(icon, fontSize = 14.sp) }
        Spacer(Modifier.width(7.dp))
        Column { Text(label, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
    }
}

// ───────────────────────── Task card ─────────────────────────

/** One task as a card: priority, state, people, due date, checklist, files, comments, expenses, progress and the last
 *  change — the important things without opening it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskGlanceCard(app: AppState, t: TaskRec, info: TaskCardInfo?, onClick: () -> Unit) {
    if (LookState.design == "loom" || LookState.design == "shape") { DesignTaskCard(app, t, info, onClick); return }
    val now = System.currentTimeMillis()
    val pr = t.p.optInt("priority", 1)
    val done = t.status == "done"
    val overdue = !done && t.due != null && t.due!! < now
    val pc = priorityColor(pr)
    val people = t.assignees
    val progress: Float? = when {
        done -> 1f
        info != null && info.steps > 0 -> info.stepsDone / info.steps.toFloat()
        people.size > 1 -> t.doneBy.size / people.size.toFloat()
        else -> null
    }
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(if (done) TdGreen else pc))
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Tag(tr(priorities.getOrElse(pr) { "Normal" }), if (done) TdGreen else pc)
                    Spacer(Modifier.width(6.dp))
                    Tag(tr(statusTitle(t.status)), if (done) TdGreen else if (t.status == "inProgress") Brand else MaterialTheme.colorScheme.onSurfaceVariant)
                    val waiting = t.needsAcceptance && people.any { t.answer(it) == null }
                    if (waiting && !done) { Spacer(Modifier.width(6.dp)); Tag(tr("Waiting to accept"), TdAmber) }
                    Spacer(Modifier.weight(1f))
                    if (people.isNotEmpty()) FaceRow(app, people, 24, 3)
                }
                Text(t.title, Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold, fontSize = 16.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val where = t.conv?.let { app.store.conv(it)?.title } ?: tr("Personal")
                Text(where, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val dueText = t.due?.let { d ->
                        val days = dayDiff(d)
                        when { done -> dateText(d); overdue -> tr("Overdue") + " · " + dateText(d); days == 0 -> tr("Due today"); days == 1 -> tr("Due tomorrow"); else -> dateText(d) }
                    } ?: tr("No due date")
                    Fact("📅", dueText, if (overdue) TdRed else null)
                    if (info != null) {
                        if (info.steps > 0) Fact("☑️", "${info.stepsDone}/${info.steps}")
                        if (info.files > 0) Fact("📎", "${info.files}")
                        if (info.comments > 0) Fact("💬", "${info.comments}")
                        if (info.spent > 0) Fact("💰", money(info.spent))
                    }
                }
                if (progress != null) LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 10.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = if (done) TdGreen else Brand)
                if (t.updated > 0) Text(tr("Last change") + " " + dateText(t.updated) + " · " + java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(t.updated)), Modifier.padding(top = 7.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

@Composable
private fun Tag(text: String, color: Color) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.13f)).padding(horizontal = 8.dp, vertical = 3.dp), color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

@Composable
private fun Fact(icon: String, text: String, color: Color? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(icon, fontSize = 12.sp); Spacer(Modifier.width(3.dp))
        Text(text, fontSize = 12.5.sp, color = color ?: MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (color != null) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

// ───────────────────────── Law Pro calendar ─────────────────────────

/** A month of hearings and deadlines: a dot per kind on each day, today ringed, the chosen day's list underneath
 *  with a warning when two matters are listed on the same day. In the app's own look. */
@Composable
fun LawCalendar(all: List<LawLine>, openMatter: (String) -> Unit) {
    val cal0 = remember { java.util.Calendar.getInstance() }
    var year by remember { mutableIntStateOf(cal0.get(java.util.Calendar.YEAR)) }
    var month by remember { mutableIntStateOf(cal0.get(java.util.Calendar.MONTH)) }
    val todayStart = remember { AttData.date(AttData.key(System.currentTimeMillis())) }
    var picked by remember { mutableLongStateOf(todayStart) }
    val byDay = remember(all) { all.groupBy { AttData.key(it.ms) } }
    val days = remember(year, month) { calendarGrid(year, month) }
    val Hearing = Color(0xFF4F46E5); val Deadline = Color(0xFFEA580C)
    fun move(by: Int) { val m = month + by; if (m < 0) { month = 11; year-- } else if (m > 11) { month = 0; year++ } else month = m }
    Column(Modifier.fillMaxWidth().frostedCard(22).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ move(-1) }) { Icon(Icons.Default.ChevronLeft, tr("Earlier")) }
            Text(java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(days[15])), Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            IconButton({ move(1) }) { Icon(Icons.Default.ChevronRight, tr("Later")) }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        val c = remember { java.util.Calendar.getInstance() }
        for (w in 0 until 6) {
            Row(Modifier.fillMaxWidth().padding(top = 3.dp)) {
                for (i in 0 until 7) {
                    val ms = days[w * 7 + i]
                    c.timeInMillis = ms
                    val inMonth = c.get(java.util.Calendar.MONTH) == month
                    val dayNo = c.get(java.util.Calendar.DAY_OF_MONTH)
                    val list = byDay[AttData.key(ms)].orEmpty()
                    val on = AttData.key(ms) == AttData.key(picked)
                    val today = AttData.key(ms) == AttData.key(todayStart)
                    Column(Modifier.weight(1f).height(46.dp).padding(1.5.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) Brand else Color.Transparent)
                        .then(if (today && !on) Modifier.border(1.5.dp, Brand, RoundedCornerShape(12.dp)) else Modifier)
                        .clickable { picked = ms }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("$dayNo", fontSize = 14.sp, fontWeight = if (list.isNotEmpty() || today) FontWeight.Bold else FontWeight.Normal,
                            color = if (on) Color.White else if (!inMonth) MaterialTheme.colorScheme.outline.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface)
                        Row(Modifier.height(7.dp).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (list.any { !it.deadline }) Box(Modifier.size(5.dp).clip(CircleShape).background(if (on) Color.White else Hearing))
                            if (list.any { it.deadline }) Box(Modifier.size(5.dp).clip(CircleShape).background(if (on) Color.White else Deadline))
                            if (list.size > 2) Box(Modifier.size(5.dp).clip(CircleShape).background(if (on) Color.White.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline))
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Hearing)); Text("  " + tr("Hearing") + "     ", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.size(7.dp).clip(CircleShape).background(Deadline)); Text("  " + tr("Deadline"), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            TextButton({ year = cal0.get(java.util.Calendar.YEAR); month = cal0.get(java.util.Calendar.MONTH); picked = todayStart }) { Text(tr("Today")) }
        }
    }
    val list = byDay[AttData.key(picked)].orEmpty().sortedBy { it.court + it.matter }
    Text(java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(java.util.Date(picked)) + (if (list.isEmpty()) "" else "  ·  ${list.size}"),
        Modifier.padding(top = 14.dp, bottom = 4.dp), fontWeight = FontWeight.Bold)
    val hearingMatters = list.filter { !it.deadline }.map { it.matterID }.distinct().size
    if (hearingMatters > 1) Text("⚠️ " + "$hearingMatters " + tr("matters are listed on this day. Check the courts and times."),
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(TdAmber.copy(alpha = 0.15f)).padding(10.dp), fontSize = 12.5.sp)
    if (list.isEmpty()) Text(tr("Nothing listed on this day."), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    list.forEach { l ->
        val accent = if (l.deadline) Deadline else Hearing
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).frostedCard(16).clickable { openMatter(l.matterID) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).height(38.dp).clip(RoundedCornerShape(2.dp)).background(accent))
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(l.matter, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text((if (l.deadline) tr("Deadline") + " · " else "") + l.purpose, fontSize = 13.sp, color = if (l.deadline) accent else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                val foot = listOf(l.court, l.caseNo, l.advocate).filter { it.isNotEmpty() }.joinToString(" · ")
                if (foot.isNotEmpty()) Text(foot, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
