package com.jondhale.iteam.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.sin

// Loom on the PC (26 Dec 2026). The data and the drawing are in the shared LoomCore.kt; this file is the PC's screens:
// the window with its threads on top, the day, the thread a chat hangs on, and promises.

/** Whether this person has Loom. Asked for at the start and whenever the owner's list arrives. */
object LoomPass {
    var ok by mutableStateOf(false); private set
    fun check() { ok = runCatching { LoomTheme.owns(Engine.store) }.getOrDefault(false) }
    /** Reads the owner's list from the server (co-owners, family and friends), then looks again. */
    fun refresh() { Thread { runCatching { PcRooms.r.loadBans() }; check() }.start() }
}

/** The letters of each look (open-licence fonts inside the app). */
object DesignType {
    private val fams = HashMap<String, FontFamily>(); private val types = HashMap<String, Typography>()
    fun family(n: String): FontFamily = fams.getOrPut(n) {
        FontFamily(listOf("regular" to FontWeight.Normal, "medium" to FontWeight.Medium, "semibold" to FontWeight.SemiBold, "bold" to FontWeight.Bold).map { (f, w) -> androidx.compose.ui.text.platform.Font("fonts/${n}_$f.ttf", w) })
    }
    fun type(n: String): Typography = types.getOrPut(n) {
        val b = Typography(); fun f(s: TextStyle) = s.copy(fontFamily = family(n), letterSpacing = 0.sp)
        Typography(f(b.displayLarge), f(b.displayMedium), f(b.displaySmall), f(b.headlineLarge), f(b.headlineMedium), f(b.headlineSmall), f(b.titleLarge), f(b.titleMedium), f(b.titleSmall),
            f(b.bodyLarge), f(b.bodyMedium), f(b.bodySmall), f(b.labelLarge), f(b.labelMedium), f(b.labelSmall))
    }
}

/** Finished on this PC since the app was opened: they stay in today's cloth. */
private object LoomDone { val list = mutableStateListOf<LoomMotif>() }

/** Seconds since this first showed, moving with every frame. Stands still with calm motion. */
@Composable
internal fun loomClock(onFrame: (Float) -> Unit = {}): FloatState {
    val t = remember { mutableFloatStateOf(0f) }
    val f by rememberUpdatedState(onFrame)
    LaunchedEffect(Look.calm) {
        if (Look.calm) return@LaunchedEffect
        var last = 0L
        while (isActive) withFrameNanos { n -> if (last != 0L) { val dt = ((n - last) / 1e9f).coerceIn(0f, 0.1f); t.floatValue += dt; f(dt) }; last = n }
    }
    return t
}

/** 0 → 1 once, for a thread that draws itself. */
@Composable
internal fun drawn(key: Any?, delayMs: Int = 0): Float {
    if (Look.calm) return 1f
    val p = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { delay(delayMs.toLong()); p.animateTo(1f, tween(1300, easing = CubicBezierEasing(0.5f, 0f, 0.1f, 1f))) }
    return p.value
}

// ───────────────────────── The window ─────────────────────────

/** The thread colour of each tab. */
private fun tabThread(id: String) = when (id) { "today" -> 7; "chats" -> 0; "tasks" -> 2; "attendance" -> 6; "finance" -> 5; "law" -> 4; "roster" -> 3; "modules" -> 1; else -> 7 }

@Composable
fun LoomShell(tabs: List<Triple<String, String, Int>>, tab: String, heading: String, go: (String) -> Unit, page: @Composable () -> Unit) {
    val c = Look.loomColors; val den = LocalDensity.current
    val spots = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    val (tx, tw) = spots[tab] ?: (0f to 0f)
    val x by animateFloatAsState(tx, spring(dampingRatio = 0.62f, stiffness = 180f)); val w by animateFloatAsState(tw, spring(dampingRatio = 0.62f, stiffness = 180f))
    val col by animateColorAsState(c.thread[tabThread(tab)], tween(500))
    val clock = loomClock()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(76.dp).padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(heading, Modifier.weight(1f), color = c.ink, fontSize = 29.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(20.dp))
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    tabs.forEach { (id, label, badge) ->
                        val on = id == tab
                        Row(Modifier.height(48.dp).onGloballyPositioned { val v = it.positionInParent().x to it.size.width.toFloat(); if (spots[id] != v) spots[id] = v }
                            .clickable(remember { MutableInteractionSource() }, null) { go(id) }, verticalAlignment = Alignment.CenterVertically) {
                            Text(label, color = if (on) c.ink else c.soft, fontSize = 16.5.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false)
                            if (badge > 0) Text(if (badge > 99) "99+" else "$badge", Modifier.padding(start = 4.dp, bottom = 9.dp), color = c.text[tabThread(id)], fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (tw > 0) Canvas(Modifier.offset { IntOffset(x.toInt(), with(den) { 37.dp.roundToPx() }) }.size(with(den) { w.coerceAtLeast(1f).toDp() }, 12.dp)) { clock.floatValue; loomWave(col, 3.dp.toPx()) }
            }
            Spacer(Modifier.width(22.dp))
            LoomQuiet(if (c.night) "Go to day" else "Go to night") { Look.setTheme(if (c.night) "loom" else "loomnight") }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { page() }
    }
}

/** The outlined button of Loom. */
@Composable
fun LoomQuiet(text: String, onClick: () -> Unit) {
    val c = Look.loomColors; val src = remember { MutableInteractionSource() }
    Box(Modifier.springy(src).clip(RoundedCornerShape(22.dp)).border(1.5.dp, c.line, RoundedCornerShape(22.dp)).clickable(src, null) { onClick() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
        Text(text, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

/** The filled button of Loom. */
@Composable
private fun LoomAct(text: String, onClick: () -> Unit) {
    val c = Look.loomColors; val src = remember { MutableInteractionSource() }
    Box(Modifier.springy(src).clip(RoundedCornerShape(22.dp)).background(c.ink).clickable(src, null) { onClick() }.padding(horizontal = 22.dp, vertical = 11.dp)) {
        Text(text, color = c.bg, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

/** The day's own words for the top of the window; other pages say what they are. */
@Composable
fun loomHeading(tab: String): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = System.currentTimeMillis() } }
    return when (tab) {
        "today" -> { val s = AttData.date(AttData.key(now)); val h = 3_600_000L
            LoomDay(now, minOf(s + 8 * h, now - h), maxOf(s + 20 * h, now + 3 * h), emptyList(), emptyList(), emptyList()).heading }
        "chats" -> "Talk"
        "tasks" -> "How much thread is left"
        else -> SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now))
    }
}

// ───────────────────────── The day ─────────────────────────

@Composable
fun LoomToday(asList: () -> Unit) {
    val tick by Engine.tick
    var beat by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); beat++ } }
    val loaded by produceState<LoomDay?>(null, tick, beat) { value = withContext(Dispatchers.Default) { runCatching { Engine.sync.loomDay() }.getOrNull() } ?: value }
    val c = Look.loomColors
    val day = loaded ?: run { Text("Setting up the loom…", Modifier.padding(28.dp), color = c.soft, fontSize = 16.sp); return }
    var pick by remember { mutableStateOf<String?>(null) }
    val sel = day.knots.firstOrNull { it.id == pick } ?: day.knots.firstOrNull { it.item != null } ?: day.knots.filter { it.at != null }.minByOrNull { it.at!! } ?: day.knots.firstOrNull { it.more == 0 }
    var rejecting by remember { mutableStateOf<LoomKnot?>(null) }
    val painter = remember { LoomPainter() }
    val clock = loomClock { painter.strings.step(it) }
    val den = LocalDensity.current
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "Your day as a loom. The finished part of the day is woven cloth; what is still to come is loose thread." }) {
            val d = den.density
            val wpx = constraints.maxWidth.toFloat(); val hpx = constraints.maxHeight.toFloat()
            val rh = ((hpx - 40 * d) / 8f).coerceIn(30 * d, 78 * d)
            val g = remember(day, wpx, rh, d) { LoomGeo(day, 172 * d, wpx - 24 * d, 6 * d, rh, d) }
            // Crossing a loose thread with the pointer plucks it.
            Box(Modifier.fillMaxSize().pointerInput(g) {
                awaitPointerEventScope {
                    var last: Offset? = null
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.type == PointerEventType.Exit) { last = null; continue }
                        if (e.type != PointerEventType.Move && e.type != PointerEventType.Enter) continue
                        val p = e.changes.first().position; val l = last; last = p
                        if (l == null || p.x <= g.nx || p.x >= g.x1 || l.y == p.y || Look.calm) continue
                        for (i in 0..7) { val y = g.ry(i); if ((l.y - y) * (p.y - y) <= 0) painter.strings.kick(i, (p.x - g.nx) / (g.x1 - g.nx), ((p.y - l.y) / d * 1.2f).coerceIn(-15f, 15f)) }
                    }
                }
            }) {
                Canvas(Modifier.fillMaxSize()) { val t = clock.floatValue
                    with(painter) { paint(g, c, sel, LoomDone.list.filter { it.at >= day.start && it.at <= day.now }, t, Look.calm) } }
                // The names of the threads.
                loomThreads.forEachIndexed { i, name ->
                    Column(Modifier.offset { IntOffset((28 * d).toInt(), (g.y0 + g.rh * i).toInt()) }.size(140.dp, with(den) { g.rh.toDp() }).enter(i * 60), verticalArrangement = Arrangement.Center) {
                        Text(name, color = c.text[i], fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(day.notes[i], color = c.soft, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                // The knots' names, above their threads.
                val ties = remember(day, sel?.id) { sel?.let { s -> day.ties(s).map { it.id }.toSet() } ?: emptySet() }
                for (row in 0..7) {
                    val line = day.knots.filter { it.row == row }.sortedBy { g.knotX[it.id] ?: 0f }
                    line.forEachIndexed { n, k ->
                        val x = g.knotX[k.id] ?: return@forEachIndexed
                        val next = line.getOrNull(n + 1)?.let { g.knotX[it.id] } ?: (g.x1 + 12 * d)
                        val prev = line.getOrNull(n - 1)?.let { (g.knotX[it.id] ?: 0f) + 30 * d } ?: (g.nx + 20 * d)
                        val leftward = next - x < 120 * d && x - prev > next - x && n == line.lastIndex
                        val room = if (leftward) x - prev else next - x - 14 * d
                        val on = k.id == sel?.id
                        val choose = { pick = k.id; painter.strings.kick(row, (x - g.nx) / (g.x1 - g.nx), 16f) }
                        val a = if (on || k.id in ties || sel == null) 1f else 0.82f
                        Box(Modifier.offset { IntOffset((x - 17 * d).toInt(), (g.ry(row) - 17 * d).toInt()) }.size(34.dp).clip(CircleShape).clickable(remember { MutableInteractionSource() }, null) { choose() }
                            .semantics { contentDescription = k.title })
                        if (room > 44 * d) Box(Modifier.offset { IntOffset((if (leftward) x - room else x + 2 * d).toInt(), (g.ry(row) - 34 * d).toInt()) }
                            .width(with(den) { room.toDp() }).height(22.dp).alpha(a).clickable(remember { MutableInteractionSource() }, null) { choose() }, contentAlignment = if (leftward) Alignment.CenterEnd else Alignment.CenterStart) {
                            Text(k.title, Modifier.clip(RoundedCornerShape(6.dp)).background(c.bg).padding(horizontal = 6.dp), color = if (k.late) c.late else c.ink, fontSize = 14.5.sp, lineHeight = 18.sp,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                // The hours.
                val cal = remember(day.start) { Calendar.getInstance() }
                val hours = remember(day.start / 3_600_000, day.end / 3_600_000) { val out = ArrayList<Long>(); cal.timeInMillis = day.start; cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
                    if (cal.timeInMillis < day.start) cal.add(Calendar.HOUR_OF_DAY, 1); while (cal.timeInMillis <= day.end) { if (cal.get(Calendar.HOUR_OF_DAY) % 2 == 0) out += cal.timeInMillis; cal.add(Calendar.HOUR_OF_DAY, 1) }; out }
                hours.forEach { h -> cal.timeInMillis = h; val n = cal.get(Calendar.HOUR_OF_DAY)
                    Text(if (n == 12) "Noon" else if (n == 0) "Midnight" else if (n < 12) "$n am" else "${n - 12} pm", Modifier.offset { IntOffset((g.tx(h) - 34 * d).toInt(), (g.y0 + g.rh * 8 + 8 * d).toInt()) }.width(68.dp),
                        color = c.soft, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1) }
            }
        }
        // What the chosen knot is, what it hangs together with, and what can be done.
        Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, bottom = 22.dp, top = 8.dp).heightIn(min = 112.dp)
            .clip(RoundedCornerShape(20.dp)).background(c.card).border(1.dp, c.line, RoundedCornerShape(20.dp)).padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            if (sel == null) Column(Modifier.weight(1f)) {
                Text("Nothing is hanging loose", color = c.ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("Everything for today is woven in. New messages, tasks and approvals show up here by themselves.", Modifier.padding(top = 5.dp), color = c.soft, fontSize = 15.5.sp)
            } else {
                Column(Modifier.weight(1f)) {
                    Text(if (sel.more > 0) "${sel.more} more on ${loomThreads[sel.row]}" else sel.title, color = c.ink, fontSize = 22.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val time = sel.at?.let { "At " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(it)) + ". " } ?: ""
                    Text(time + sel.detail, Modifier.padding(top = 5.dp), color = c.soft, fontSize = 15.5.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val ties = day.ties(sel)
                if (ties.isNotEmpty()) Column(Modifier.width(280.dp)) {
                    Text("Tied to", color = c.soft, fontSize = 13.5.sp)
                    ties.forEach { k -> Text(k.title, Modifier.padding(top = 3.dp).clickable(remember { MutableInteractionSource() }, null) { pick = k.id; painter.strings.kick(k.row, ((g0(day, k)) ), 16f) },
                        color = c.text[k.row], fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val i = sel.item; val go = sel.go
                    val quick = i != null && i.quick && i.approve != null
                    if (go != null && (quick || i?.reject != null)) LoomQuiet("Open") { pcGo(go) }
                    if (i?.reject != null) LoomQuiet(i.rejectTitle) { rejecting = sel }
                    if (quick) LoomAct(i!!.approveTitle) {
                        // The knot is pulled tight: the thread jumps and the day's cloth gets one more motif.
                        repeat(3) { painter.strings.kick(sel.row, g0(day, sel), 24f) }
                        LoomDone.list += LoomMotif(sel.row, System.currentTimeMillis(), (sel.row + 5) % 8)
                        bg { i.approve!!.invoke(); Toast.show("Done — ${sel.title}") }
                    }
                    else if (go != null) LoomAct(if (go is Go.Chat) "Open the chat" else if (i != null) "Open to decide" else "Open") { pcGo(go) }
                    else if (sel.more > 0) LoomAct("Show all") { Nav.module = "approvals"; Nav.moduleKey++; Nav.goTab("modules") }
                }
            }
            LoomQuiet("As a list") { asList() }
        }
    }
    rejecting?.let { k -> val i = k.item!!
        var reason by remember(k.id) { mutableStateOf("") }
        Sheet(i.rejectTitle + " — " + i.title, { rejecting = null }, 520) {
            Field(reason, { reason = it }, "Why? (optional)", Modifier.fillMaxWidth(), label = "Reason")
            ButtonBar { SoftBtn("Cancel") { rejecting = null }; Btn("Send", color = Look.red) { val r = reason.trim(); rejecting = null; bg { i.reject?.invoke(r) } } }
        }
    }
}

/** Roughly where a knot is on its loose thread, 0 to 1 (for a pluck from the card below). */
private fun g0(day: LoomDay, k: LoomKnot): Float = k.at?.let { ((it - day.now).toFloat() / (day.end - day.now)).coerceIn(0.05f, 0.95f) } ?: 0.12f

// ───────────────────────── Talk ─────────────────────────

/** One chat in the list: a name, the last words, and its thread with a loop for each unread message. */
@Composable
fun LoomChatRow(name: String, last: String, time: String, unread: Int, colour: Int, selected: Boolean, tickOf: String?, onClick: () -> Unit) {
    val c = Look.loomColors; val src = remember { MutableInteractionSource() }
    val size by animateFloatAsState(if (selected) 22f else 18f, tween(350)); val line by animateFloatAsState(if (selected) 5f else 2.5f, tween(350))
    val p = drawn(name, 80)
    Column(Modifier.fillMaxWidth().nudge(src).clickable(src, null) { onClick() }.padding(start = 28.dp, end = 18.dp, top = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f, fill = false), color = c.ink, fontSize = size.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis); PlusTick(tickOf) }
            Text(time, Modifier.padding(start = 8.dp), color = c.soft, fontSize = 13.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(last, Modifier.weight(1f), color = c.soft, fontSize = 14.5.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (unread > 0) Text("$unread new", Modifier.padding(start = 8.dp), color = c.text[colour], fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Canvas(Modifier.fillMaxWidth().height(26.dp)) { loomLoops(c.thread[colour], unread, line, density, p) }
    }
}

/** The thread a conversation hangs on, down the middle of the chat. */
@Composable
fun LoomSpine(id: String, modifier: Modifier) {
    val c = Look.loomColors; val col = c.thread[LoomColors.pick(id)]; val clock = loomClock(); val p = drawn(id)
    Canvas(modifier) {
        val t = clock.floatValue; val path = Path(); var y = 0f; val step = 12 * density; val bottom = size.height * p
        while (y <= bottom) { val x = size.width / 2 + loomSpineSway(y / density, t) * density; if (y == 0f) path.moveTo(x, y) else path.lineTo(x, y); y += step }
        drawPath(path, col, style = Stroke(4 * density, cap = StrokeCap.Round))
    }
}
private fun loomSpineSway(y: Float, t: Float) = sin(y * 0.018f + t * 0.8f) * 3.5f

/** The stitch from a message to the thread. */
fun Modifier.loomStitch(mine: Boolean, fresh: Boolean, color: Color): Modifier = composed {
    val p = if (fresh) drawn(Unit, 120) else 1f
    this.drawBehind {
        val mid = size.width / 2; val y = 17 * density; val far = 40 * density
        val a = if (mine) mid + far else mid - far
        drawLine(color, Offset(a, y), Offset(a + (mid - a) * p, y), 3 * density, StrokeCap.Round)
    }
}

/** A message that is a task: a knot on the thread. */
@Composable
fun LoomKnotCard(text: String, colour: Int, onClick: () -> Unit) {
    val c = Look.loomColors; val src = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(text, Modifier.widthIn(max = 380.dp).springy(src).clip(RoundedCornerShape(16.dp)).background(c.text[colour]).clickable(src, null) { onClick() }.padding(18.dp, 12.dp),
            color = if (c.night) c.bg else Color.White, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ───────────────────────── Promises ─────────────────────────

/** Every task as a thread from the day it was given to the day it is due. */
@Composable
fun LoomTasks(list: List<TaskRec>, header: @Composable () -> Unit, open: (String) -> Unit) {
    val c = Look.loomColors; val now = System.currentTimeMillis(); val today = startOfDay(now); val day = 86_400_000f
    val clock = loomClock()
    val sorted = remember(list) { list.sortedWith(compareBy<TaskRec> { if (it.status == "done") 2 else if (it.due == null) 1 else 0 }.thenBy { it.due ?: Long.MAX_VALUE }.thenByDescending { it.completedMs ?: 0L }) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val left = 390.dp; val right = 190.dp; val span = maxWidth - left - right
        fun x(ms: Long) = left + span * (((ms - today) / day + 7f) / 14f).coerceIn(0f, 1f)
        val marks = listOf(-7 to "A week ago", -3 to null, 0 to "Today", 3 to null, 7 to "In a week")
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(horizontal = 28.dp)) { header() }
            Box(Modifier.fillMaxWidth().height(26.dp)) {
                marks.forEach { (d, name) -> Text(name ?: SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(today + d * 86_400_000L)), Modifier.offset(x(today + d * 86_400_000L) + 8.dp, 4.dp),
                    color = if (d == 0) c.ink else c.soft, fontSize = 13.5.sp, fontWeight = if (d == 0) FontWeight.Bold else FontWeight.Normal) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().drawBehind {
                marks.forEach { (d, _) -> val px = x(today + d * 86_400_000L).toPx(); drawLine(if (d == 0) c.ink else c.line, Offset(px, 0f), Offset(px, size.height), if (d == 0) 3 * density else density) }
            }) {
                if (sorted.isEmpty()) Text("No threads here. Give or take a task and it hangs on this line until it is done.", Modifier.padding(28.dp).background(c.bg), color = c.soft, fontSize = 16.sp)
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 30.dp)) {
                    items(sorted, key = { it.id }) { t ->
                        val done = t.status == "done"; val n = loomDaysLeft(t, now); val late = !done && (t.due ?: Long.MAX_VALUE) < now
                        val col = if (late) c.late else c.thread[LoomColors.pick(t.id)]; val txt = if (late) c.late else c.text[LoomColors.pick(t.id)]
                        val given = t.p.optDoubleOrNull("createdAt")?.let { SwiftDate.toMillis(it) } ?: t.updated
                        val end = if (done) (t.completedMs ?: t.updated) else t.due ?: (today + 6 * 86_400_000L)
                        val from = x(given).coerceAtMost(x(end) - 14.dp).coerceAtLeast(left); val to = x(end).coerceAtLeast(from + 14.dp)
                        val p = drawn(t.id, 60); val src = remember { MutableInteractionSource() }
                        Box(Modifier.fillMaxWidth().height(84.dp).nudge(src).clickable(src, null) { open(t.id) }) {
                            Column(Modifier.padding(start = 28.dp, top = 14.dp).width(left - 52.dp)) {
                                Text(t.title, color = if (done) c.soft else c.ink, fontSize = 17.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Engine.sync.loomPromise(t), Modifier.padding(top = 2.dp), color = c.soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Canvas(Modifier.fillMaxSize()) { loomPromiseThread(col, from.toPx(), to.toPx(), if (done) 0 else if (late && n == 0) -1 else n, done, density, clock.floatValue, Look.calm, p) }
                            Text(loomLeft(t, now), Modifier.offset(to + (if (late) 84.dp else 16.dp), 25.dp).background(c.bg.copy(alpha = 0.85f)), color = txt, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── In Settings ─────────────────────────

/** Loom in Appearance: a small loom that moves, its price, and who has it. */
@Composable
fun LoomCard() {
    val night = Look.themeId == "loomnight"; val c = LoomColors.of(night); val on = Look.loom
    var about by remember { mutableStateOf(false) }
    val painter = remember { LoomPainter() }; val sample = remember { loomSample() }; val clock = loomClock { painter.strings.step(it) }
    fun choose(id: String) { if (LoomPass.ok) { Look.setTheme(id); Toast.show("Theme: Loom") } else about = true }
    GlassCard(Modifier.fillMaxWidth().enter()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.width(330.dp).height(180.dp).clip(RoundedCornerShape(16.dp)).background(c.bg).clickable { choose(if (night) "loomnight" else "loom") }) {
                val g = LoomGeo(sample, 14 * density, size.width - 14 * density, 11 * density, (size.height - 22 * density) / 8, density * 0.55f)
                val t = clock.floatValue; if (!Look.calm && (t % 4f) < 0.02f) painter.strings.kick((t / 4).toInt() % 8, 0.4f, 18f)
                with(painter) { paint(g, c, sample.knots[(t / 4).toInt() % 8], emptyList(), t, Look.calm) }
            }
            Column(Modifier.weight(1f).padding(start = 22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Loom", color = Look.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.width(12.dp))
                    Pill(if (LoomPass.ok) "Free for you" else LoomTheme.PRICE, if (LoomPass.ok) Look.green else Look.accText)
                }
                Text("Your day as cloth. What is finished is woven, what is still to come hangs as loose thread, and things that depend on each other are tied. It changes Today, Chats and Tasks, and dresses every other screen.",
                    Modifier.padding(top = 6.dp, bottom = 14.dp), color = Look.soft, fontSize = 14.sp, lineHeight = 20.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (LoomPass.ok) { Chip("Day", Look.themeId == "loom") { choose("loom") }; Chip("Night", Look.themeId == "loomnight") { choose("loomnight") } }
                    else SoftBtn("How to get it") { about = true }
                    if (on) SoftBtn("Turn off") { Look.setTheme("glass") }
                }
            }
        }
    }
    if (about) Sheet("Loom", { about = false }, 460) {
        Text("Loom is a paid theme: ${LoomTheme.PRICE}, once. It is not on sale yet. When it is, you will be able to buy it in iTeam on your phone.", color = Look.ink, fontSize = 15.sp, lineHeight = 21.sp)
        ButtonBar { Btn("Close") { about = false } }
    }
}
