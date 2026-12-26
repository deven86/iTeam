package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// The live dashboard on the PC (20 Dec 2026), from the same rules as the phones' Today (shared TodayCore.kt):
// what to decide, what needs attention, today's schedule and who is present. It refreshes by itself.

@Composable
private fun DashCard(title: String, count: Int?, color: Color, modifier: Modifier, delayMs: Int, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(modifier.enter(delayMs)) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Look.ink)
                if (count != null) Pill("$count", color)
            }
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

@Composable
private fun DashLine(r: TodayRow) {
    val go = r.go
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).then(if (go != null) Modifier.clickable { pcGo(go) } else Modifier).padding(vertical = 7.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background((if (r.red) Look.red else Look.acc).copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Text(r.icon, fontSize = 16.sp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(r.title, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(r.detail, color = if (r.red) Look.redText else Look.soft, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val t = r.timeText()
        if (t.isNotEmpty() && !r.red) Text(t, color = Look.soft, fontSize = 12.sp)
    }
}

@Composable
fun TodayTab() {
    var asList by remember { mutableStateOf(false) }
    if (Look.skin != null && !asList) { when (Look.design) { "loom" -> LoomToday { asList = true }; "living" -> LivingToday { asList = true }; "shape" -> ShapeToday { asList = true }; else -> CalmToday { asList = true } }; return }
    val tick by Engine.tick
    var beat by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); beat++ } }      // live: looked at again every minute
    val data by produceState<TodayData?>(null, tick, beat) { value = withContext(Dispatchers.Default) { runCatching { Engine.sync.today() }.getOrNull() } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Title("Today")
                Text(SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(java.util.Date()) + "  ·  live", color = Look.soft, fontSize = 13.sp)
            }
            if (Look.skin != null) { SoftBtn(if (Look.loom) "Back to the loom" else "Back to ${Look.t.name}") { asList = false }; Spacer(Modifier.width(8.dp)) }
            SoftBtn("Approvals") { Nav.goTab("chats") }
        }
        val d = data
        if (d == null) { Text("Reading…", Modifier.padding(top = 20.dp), color = Look.soft); return@Column }
        Spacer(Modifier.height(14.dp))
        val presentAll = d.present.sumOf { it.present }; val expected = d.present.sumOf { it.total }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("To decide", "${d.decide.size}", if (d.decide.isEmpty()) Look.green else Look.orange, Modifier.weight(1f), 0)
            StatTile("Needs attention", "${d.attention.size}", if (d.attention.isEmpty()) Look.green else Look.red, Modifier.weight(1f), 50)
            StatTile("On today's schedule", "${d.schedule.size}", Look.accText, Modifier.weight(1f), 100)
            StatTile("Present now", if (expected == 0) "—" else "$presentAll / $expected", Look.green, Modifier.weight(1f), 150) { Nav.goTab("attendance") }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                DashCard("Decide today", d.decide.size, if (d.decide.isEmpty()) Look.green else Look.orange, Modifier.fillMaxWidth(), 200) {
                    if (d.decide.isEmpty()) Text("Nothing is waiting on you.", color = Look.soft, fontSize = 13.sp)
                    else {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { d.groups.forEach { (m, n) -> Pill("$m  $n", Look.accText) } }
                        d.decide.take(8).forEach { i -> DashLine(TodayRow("✅", i.title, i.module + " · " + i.detail + (i.amount?.let { " · " + inr(it) } ?: "") +
                            (if (i.waitingDays > 0) " · ${i.waitingDays} d" else ""), null, i.open, i.waitingDays >= 7)) }
                        if (d.decide.size > 8) Text("and ${d.decide.size - 8} more in Approvals (top of Chats)", color = Look.soft, fontSize = 12.sp)
                    }
                }
                DashCard("Today's schedule", d.schedule.size, Look.accText, Modifier.fillMaxWidth(), 320) {
                    if (d.schedule.isEmpty()) Text("Nothing is listed for today.", color = Look.soft, fontSize = 13.sp)
                    d.schedule.forEach { DashLine(it) }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                DashCard("Needs your attention", d.attention.size, if (d.attention.isEmpty()) Look.green else Look.red, Modifier.fillMaxWidth(), 260) {
                    if (d.attention.isEmpty()) Text("Nothing is late or stuck.", color = Look.soft, fontSize = 13.sp)
                    d.attention.forEach { DashLine(it) }
                }
                DashCard("Present now", null, Look.green, Modifier.fillMaxWidth(), 380) {
                    if (d.present.isEmpty()) Text("Shown for companies where you are the owner or an admin.", color = Look.soft, fontSize = 13.sp)
                    d.present.forEach { p ->
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.company, Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${p.present} / ${p.total}", color = if (p.present * 2 >= p.total) Look.greenText else Look.orangeText, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.fillMaxWidth().padding(top = 5.dp).height(7.dp).clip(RoundedCornerShape(4.dp)).background(Look.line)) {
                            Box(Modifier.fillMaxWidth(if (p.total == 0) 0f else (p.present / p.total.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().background(Look.green))
                        }
                        val parts = listOfNotNull(if (p.notIn > 0) "${p.notIn} not in yet" else null, if (p.onLeave > 0) "${p.onLeave} on leave" else null, if (p.absent > 0) "${p.absent} absent" else null)
                        if (parts.isNotEmpty()) Text(parts.joinToString(" · "), Modifier.padding(top = 3.dp), color = Look.soft, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

// ───────────────────────── Faces and task cards ─────────────────────────

@Composable
fun FacesPc(users: List<String>, size: Int = 24, max: Int = 3) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        users.take(max).forEachIndexed { i, u ->
            Box(Modifier.offset(x = (-(size / 4) * i).dp).clip(CircleShape).background(Look.t.card).padding(1.5.dp)) { Avatar(Engine.store.name(u), size) }
        }
        if (users.size > max) Text("+${users.size - max}", Modifier.offset(x = (-(size / 4) * (max - 1)).dp).padding(start = 4.dp), color = Look.soft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The facts under a task's title on its card: checklist, files, comments, expenses, and a progress bar. */
@Composable
fun TaskFactsPc(t: TaskRec, info: TaskCardInfo?) {
    val done = t.status == "done"
    val progress: Float? = when {
        done -> 1f
        info != null && info.steps > 0 -> info.stepsDone / info.steps.toFloat()
        t.assignees.size > 1 -> t.doneBy.size / t.assignees.size.toFloat()
        else -> null
    }
    if (info != null && (info.steps > 0 || info.files > 0 || info.comments > 0 || info.spent > 0)) {
        Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (info.steps > 0) Text("☑️ ${info.stepsDone}/${info.steps}", color = Look.soft, fontSize = 12.sp)
            if (info.files > 0) Text("📎 ${info.files}", color = Look.soft, fontSize = 12.sp)
            if (info.comments > 0) Text("💬 ${info.comments}", color = Look.soft, fontSize = 12.sp)
            if (info.spent > 0) Text("💰 " + inr(info.spent), color = Look.soft, fontSize = 12.sp)
        }
    }
    if (progress != null) Box(Modifier.fillMaxWidth().padding(top = 7.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Look.line)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(if (done) Look.green else Look.acc))
    }
}

/** The top of a task: the people as a cluster of faces, each with its mark, and what the task is connected to. */
@Composable
fun TaskPeopleClusterPc(t: TaskRec, info: TaskCardInfo?) {
    val me = Engine.store.me
    val people = (listOf(t.createdBy) + t.assignees).filter { it.isNotEmpty() }.distinct()
    val sizes = listOf(64, 54, 48, 44, 42, 40)
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
                people.take(10).forEachIndexed { i, u ->
                    val a = t.acceptance[u]
                    val (label, col, mark) = when {
                        u == t.createdBy && u !in t.assignees -> Triple("Created it", Look.accText, "★")
                        t.doneBy.containsKey(u) || (t.status == "done" && t.assignees.size <= 1) -> Triple("Done", Look.greenText, "✓")
                        !t.needsAcceptance -> Triple("Working on it", Look.accText, "")
                        a == null -> Triple("Waiting", Look.orangeText, "…")
                        a.startsWith("accepted") -> Triple("Accepted", Look.accText, "✓")
                        else -> Triple("Declined", Look.redText, "✕")
                    }
                    val s = sizes.getOrElse(i) { 40 }
                    Column(Modifier.width((s + 36).dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            Box(Modifier.clip(CircleShape).border(2.5.dp, col, CircleShape).padding(3.dp)) { Avatar(Engine.store.name(u), s) }
                            if (mark.isNotEmpty()) Box(Modifier.align(Alignment.BottomEnd).clip(CircleShape).background(col).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                Text(mark, color = if (Look.dark) Color.Black else Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(if (u == me) "You" else Engine.store.name(u).substringBefore(' '), Modifier.padding(top = 4.dp), color = Look.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(label, color = col, fontSize = 10.5.sp, maxLines = 1)
                    }
                }
            }
            if (t.assignees.isEmpty()) Text("Everyone in the chat", Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 12.sp)
            if (info != null) {
                Text("Connected to this task", Modifier.padding(top = 12.dp, bottom = 6.dp), color = Look.soft, fontSize = 12.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Triple("☑️", "Checklist", if (info.steps == 0) "—" else "${info.stepsDone}/${info.steps}"), Triple("📎", "Files", if (info.files == 0) "—" else "${info.files}"),
                        Triple("💬", "Comments", if (info.comments == 0) "—" else "${info.comments}"), Triple("💰", "Expenses", if (info.spent == 0.0) "—" else inr(info.spent)),
                        Triple("📅", "Meetings", if (info.meetings == 0) "—" else "${info.meetings}")).forEach { (icon, name, value) ->
                        Row(Modifier.clip(RoundedCornerShape(50)).background(Look.accTint).padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(28.dp).clip(CircleShape).background(Look.t.card), contentAlignment = Alignment.Center) { Text(icon, fontSize = 14.sp) }
                            Spacer(Modifier.width(7.dp))
                            Column { Text(name, color = Look.soft, fontSize = 10.5.sp); Text(value, color = Look.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── Law Pro calendar ─────────────────────────

/** A month of hearings and deadlines with the chosen day's list beside it. */
@Composable
fun LawCalendarPc(all: List<LawLine>, open: (String) -> Unit) {
    val cal0 = remember { Calendar.getInstance() }
    var year by remember { mutableIntStateOf(cal0.get(Calendar.YEAR)) }
    var month by remember { mutableIntStateOf(cal0.get(Calendar.MONTH)) }
    val todayKey = remember { AttData.key(System.currentTimeMillis()) }
    var picked by remember { mutableStateOf(AttData.date(todayKey)) }
    val byDay = remember(all) { all.groupBy { AttData.key(it.ms) } }
    val days = remember(year, month) { calendarGrid(year, month) }
    val hearing = Look.accText; val deadline = Look.orangeText
    fun move(by: Int) { val m = month + by; if (m < 0) { month = 11; year-- } else if (m > 11) { month = 0; year++ } else month = m }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        GlassCard(Modifier.weight(1.25f)) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SoftBtn("‹") { move(-1) }
                    Text(SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(java.util.Date(days[15])), Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center)
                    SoftBtn("Today") { year = cal0.get(Calendar.YEAR); month = cal0.get(Calendar.MONTH); picked = AttData.date(todayKey) }
                    Spacer(Modifier.width(6.dp))
                    SoftBtn("›") { move(1) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach { Text(it, Modifier.weight(1f), color = Look.soft, fontSize = 11.sp, textAlign = TextAlign.Center) }
                }
                val c = remember { Calendar.getInstance() }
                for (w in 0 until 6) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    for (i in 0 until 7) {
                        val ms = days[w * 7 + i]
                        c.timeInMillis = ms
                        val inMonth = c.get(Calendar.MONTH) == month
                        val dayNo = c.get(Calendar.DAY_OF_MONTH)
                        val k = AttData.key(ms)
                        val list = byDay[k].orEmpty()
                        val on = k == AttData.key(picked); val today = k == todayKey
                        Column(Modifier.weight(1f).height(58.dp).padding(2.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Look.acc else if (list.isNotEmpty()) Look.accTint.copy(alpha = 0.08f) else Color.Transparent)
                            .then(if (today && !on) Modifier.border(1.5.dp, Look.acc, RoundedCornerShape(12.dp)) else Modifier).clickable { picked = ms },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("$dayNo", fontSize = 14.sp, fontWeight = if (list.isNotEmpty() || today) FontWeight.Bold else FontWeight.Normal,
                                color = if (on) Color.White else if (!inMonth) Look.soft.copy(alpha = 0.45f) else Look.ink)
                            Row(Modifier.height(9.dp).padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                if (list.any { !it.deadline }) Box(Modifier.size(6.dp).clip(CircleShape).background(if (on) Color.White else hearing))
                                if (list.any { it.deadline }) Box(Modifier.size(6.dp).clip(CircleShape).background(if (on) Color.White else deadline))
                            }
                            if (list.size > 1) Text("${list.size}", fontSize = 9.sp, color = if (on) Color.White else Look.soft)
                        }
                    }
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(hearing)); Text("  Hearing      ", color = Look.soft, fontSize = 11.5.sp)
                    Box(Modifier.size(7.dp).clip(CircleShape).background(deadline)); Text("  Deadline", color = Look.soft, fontSize = 11.5.sp)
                }
            }
        }
        Column(Modifier.weight(1f)) {
            val list = byDay[AttData.key(picked)].orEmpty().sortedBy { it.court + it.matter }
            Text(SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(java.util.Date(picked)) + (if (list.isEmpty()) "" else "  ·  ${list.size}"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            val matters = list.filter { !it.deadline }.map { it.matterID }.distinct().size
            if (matters > 1) Text("⚠️ $matters matters are listed on this day. Check the courts and times.",
                Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Look.orange.copy(alpha = 0.16f)).padding(10.dp), color = Look.ink, fontSize = 12.5.sp)
            if (list.isEmpty()) Text("Nothing listed on this day.", Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 13.sp)
            list.forEach { l ->
                val accent = if (l.deadline) deadline else hearing
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).background(Look.t.card).clickable { open(l.matterID) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).height(40.dp).clip(RoundedCornerShape(2.dp)).background(accent))
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(l.matter, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text((if (l.deadline) "Deadline · " else "") + l.purpose.ifEmpty { "Hearing" }, color = accent, fontSize = 13.sp, maxLines = 2)
                        val foot = listOf(l.court, l.caseNo, l.advocate).filter { it.isNotEmpty() }.joinToString(" · ")
                        if (foot.isNotEmpty()) Text(foot, color = Look.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
