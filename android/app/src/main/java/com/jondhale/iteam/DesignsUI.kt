package com.jondhale.iteam

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

// Loom, Living Glass, Shape and Calm on the phone (26 Dec 2026). The colours, the day's data and the drawing are the
// same files as on the PC (LoomCore.kt, DesignCore.kt); here are the phone's screens.

val darkLook: Boolean @Composable get() = MaterialTheme.colorScheme.background.luminance() < 0.3f
/** The colours of the look in use, or null for the older looks. */
val designNow: DesignColors? @Composable get() = LookState.design.let { if (it.isEmpty() || it == "loom") null else Designs.of(if (darkLook) it + "night" else it) }
val loomNow: LoomColors @Composable get() = LoomColors.of(darkLook)

object DesignFonts {
    private val made = HashMap<String, FontFamily>()
    fun of(look: String): FontFamily = made.getOrPut(look) { when (look) {
        "loom" -> FontFamily(Font(R.font.anek_regular, FontWeight.Normal), Font(R.font.anek_medium, FontWeight.Medium), Font(R.font.anek_semibold, FontWeight.SemiBold), Font(R.font.anek_bold, FontWeight.Bold))
        "living" -> FontFamily(Font(R.font.figtree_regular, FontWeight.Normal), Font(R.font.figtree_medium, FontWeight.Medium), Font(R.font.figtree_semibold, FontWeight.SemiBold), Font(R.font.figtree_bold, FontWeight.Bold))
        "shape" -> FontFamily(Font(R.font.rubik_regular, FontWeight.Normal), Font(R.font.rubik_medium, FontWeight.Medium), Font(R.font.rubik_semibold, FontWeight.SemiBold), Font(R.font.rubik_bold, FontWeight.Bold))
        else -> FontFamily(Font(R.font.geist_regular, FontWeight.Normal), Font(R.font.geist_medium, FontWeight.Medium), Font(R.font.geist_semibold, FontWeight.SemiBold), Font(R.font.geist_bold, FontWeight.Bold))
    } }
}

/** Animations switched off in the phone's settings: the looks stand still. */
@Composable
fun rememberStill(): Boolean { val c = LocalContext.current; return remember { android.provider.Settings.Global.getFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f } }

/** Seconds since this first showed, moving with the screen. [fps] keeps quiet backgrounds cheap on the battery. */
@Composable
private fun clockOf(still: Boolean, fps: Int = 60, onFrame: (Float) -> Unit = {}): FloatState {
    val t = remember { mutableFloatStateOf(0f) }; val f by rememberUpdatedState(onFrame)
    LaunchedEffect(still) { if (still) return@LaunchedEffect; var last = 0L; val gap = 1_000_000_000L / fps - 4_000_000L
        while (isActive) withFrameNanos { n -> if (last == 0L) last = n else if (n - last >= gap) { val dt = ((n - last) / 1e9f).coerceIn(0f, 0.1f); t.floatValue += dt; f(dt); last = n } } }
    return t
}
@Composable
private fun once(key: Any?, ms: Int = 1300): Float {
    if (rememberStill()) return 1f
    val p = remember(key) { Animatable(0f) }; LaunchedEffect(key) { p.animateTo(1f, tween(ms, easing = CubicBezierEasing(0.4f, 0f, 0.1f, 1f))) }; return p.value
}
private fun Modifier.riseIn(i: Int): Modifier = composed {
    if (rememberStill()) return@composed this
    val p = remember { Animatable(0f) }; LaunchedEffect(Unit) { delay(i * 70L); p.animateTo(1f, tween(520, easing = CubicBezierEasing(0.2f, 1.1f, 0.3f, 1f))) }
    graphicsLayer { alpha = p.value.coerceIn(0f, 1f); translationY = (1 - p.value) * 60f }
}
private fun Modifier.popIn(i: Int): Modifier = composed {
    if (rememberStill()) return@composed this
    val p = remember { Animatable(0f) }; LaunchedEffect(Unit) { delay(i * 80L); p.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f)) }
    graphicsLayer { alpha = (p.value * 1.6f).coerceIn(0f, 1f); val s = 0.7f + 0.3f * p.value; scaleX = s; scaleY = s; rotationZ = -3f * (1 - p.value) }
}

// ───────────────────────── Behind the screens ─────────────────────────

/** What is behind Chats, a chat and Tasks in the four looks. */
@Composable
fun DesignBackdrop(modifier: Modifier) {
    val night by animateFloatAsState(if (darkLook) 1f else 0f, tween(1600), label = "night")
    if (LookState.design == "living") { val still = rememberStill(); val t = clockOf(still, 24)
        Canvas(modifier.clipToBounds()) { livingPhone(night, t.floatValue, if (still) 0f else sin(t.floatValue * 0.12f)) } }
    else Box(modifier.background(MaterialTheme.colorScheme.background))
}

/** The thread a chat hangs on, down its left side. */
@Composable
fun LoomSpinePhone(id: String, modifier: Modifier) {
    val col = loomNow.thread[LoomColors.pick(id)]; val t = clockOf(rememberStill(), 30)
    Canvas(modifier) { val s = t.floatValue; val p = Path(); var y = -10f; val d = density
        while (y <= size.height + 12 * d) { val x = 17 * d + sin(y / d * 0.018f + s * 0.8f) * 3 * d; if (y < 0) p.moveTo(x, y) else p.lineTo(x, y); y += 12 * d }
        drawPath(p, col, style = Stroke(4 * d, cap = StrokeCap.Round)) }
}
fun Modifier.loomStitchPhone(mine: Boolean, ink: Color, thread: Color): Modifier = drawBehind {
    val y = 16 * density; drawLine(if (mine) ink else thread, Offset(-8 * density, y), Offset(if (mine) 34 * density else 10 * density, y), 3 * density, StrokeCap.Round) }
@Composable
fun LoomChatThreadPhone(id: String, unread: Int) { val c = loomNow; val p = once(id)
    Canvas(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp).height(22.dp)) { loomLoops(c.thread[LoomColors.pick(id)], unread, if (unread > 0) 3.5f else 2.5f, density, p) } }

// ───────────────────────── Buttons and tiles ─────────────────────────

@Composable
fun DesignBtn(text: String, fill: Color, ink: Color, modifier: Modifier = Modifier, line: Color = Color.Transparent, r: Int = 23, morph: Boolean = false, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }; val press by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (press) 0.95f else 1f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "b"); val q by animateDpAsState(if (press && morph) 9.dp else r.dp, spring(dampingRatio = 0.4f, stiffness = 500f), label = "r")
    val shape = RoundedCornerShape(q.coerceAtLeast(0.dp))
    Box(modifier.graphicsLayer { scaleX = s; scaleY = s }.heightIn(min = 46.dp).clip(shape).background(fill).then(if (line != Color.Transparent) Modifier.border(1.5.dp, line, shape) else Modifier)
        .clickable(src, null) { onClick() }.padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { Text(text, color = ink, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
}
@Composable
private fun PhoneTile(ink: ShapeInk, modifier: Modifier, onClick: (() -> Unit)?, content: @Composable BoxScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }; val h by src.collectIsPressedAsState()
    val a by animateDpAsState(if (h) 56.dp else 34.dp, spring(dampingRatio = 0.42f, stiffness = 300f), label = "a"); val b by animateDpAsState(if (h) 16.dp else 34.dp, spring(dampingRatio = 0.42f, stiffness = 300f), label = "b")
    val sh = RoundedCornerShape(a.coerceAtLeast(0.dp), b.coerceAtLeast(0.dp), a.coerceAtLeast(0.dp), b.coerceAtLeast(0.dp))
    Box(modifier.clip(sh).background(ink.fill).then(if (onClick != null) Modifier.clickable(src, null) { onClick() } else Modifier)) { content() }
}
@Composable
private fun Turning(shape: Pair<Int, Float>, color: Color, modifier: Modifier, alpha: Float = 1f) { val t = clockOf(rememberStill(), 30); Canvas(modifier) { drawCookie(shape.first, shape.second, color, t.floatValue * 0.157f, alpha) } }

// ───────────────────────── Today ─────────────────────────

@Composable
fun DesignTodayScreen(app: AppState, onBack: () -> Unit, open: (Page) -> Unit, asList: () -> Unit) {
    val data by produceState<TodayData?>(null, app.tick) { value = withContext(Dispatchers.Default) { runCatching { app.sync.today() }.getOrNull() } ?: value }
    val ink = MaterialTheme.colorScheme.onBackground
    Box(Modifier.fillMaxSize()) {
        if (LookState.design == "calm") Box(Modifier.fillMaxSize().background(designNow?.card ?: Color.White)) else DesignBackdrop(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back"), tint = ink) }
                Spacer(Modifier.weight(1f))
                TextButton(asList) { Text(tr("As a list"), color = ink, fontWeight = FontWeight.SemiBold) }
                IconButton({ open(Page.Profile) }) { Avatar(app.store.myName, 30, photo = app.store.photoOf(app.store.me)) }
            }
            val d = data
            if (d == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else when (LookState.design) { "loom" -> LoomPhone(app, d, open); "living" -> LivingPhone(app, d, open); "shape" -> ShapePhone(app, d, open); else -> CalmPhone(app, d, open) }
        }
    }
}

private fun dayLine() = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
private fun later(d: TodayData) = d.schedule.filter { it.go !is Go.Task && it.go !== Go.Finance }
private fun hourOf(r: TodayRow) = r.timeText().takeIf { it.isNotEmpty() && it != "12:00 AM" } ?: "Today"

/** The question asked before rejecting. */
@Composable
private fun RejectBox(app: AppState, i: InboxItem?, close: () -> Unit, after: () -> Unit = {}) {
    if (i == null) return
    val scope = rememberCoroutineScope(); var why by remember(i.id) { mutableStateOf("") }
    AlertDialog(onDismissRequest = close, title = { Text(tr(i.rejectTitle)) }, text = { OutlinedTextField(why, { why = it }, label = { Text(tr("Why? (optional)")) }) },
        confirmButton = { TextButton({ val w = why.trim(); close(); after(); app.run(scope) { i.reject?.invoke(w) } }) { Text(tr("Send")) } }, dismissButton = { TextButton(close) { Text(tr("Cancel")) } })
}

@Composable
private fun LoomPhone(app: AppState, d: TodayData, open: (Page) -> Unit) {
    val c = loomNow; val still = rememberStill(); val scope = rememberCoroutineScope()
    var beat by remember { mutableIntStateOf(0) }; LaunchedEffect(Unit) { while (true) { delay(60_000); beat++ } }
    val loaded by produceState<LoomDay?>(null, app.tick, beat) { value = withContext(Dispatchers.Default) { runCatching { app.sync.loomDay(room = 2) }.getOrNull() } ?: value }
    val day = loaded ?: return
    var pick by remember { mutableStateOf<String?>(null) }; var rejecting by remember { mutableStateOf<InboxItem?>(null) }
    val done = remember { mutableStateListOf<LoomMotif>() }
    val sel = day.knots.firstOrNull { it.id == pick } ?: day.knots.firstOrNull { it.item != null } ?: day.knots.filter { it.at != null }.minByOrNull { it.at!! } ?: day.knots.firstOrNull { it.more == 0 }
    val painter = remember { LoomPainter() }; val clock = clockOf(still) { painter.strings.step(it) }; val den = LocalDensity.current
    Column(Modifier.fillMaxSize()) {
        Text(tr(day.heading), Modifier.padding(horizontal = 18.dp), color = c.ink, fontSize = 29.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp).semantics { contentDescription = "Your day as a loom. The finished part of the day is woven cloth; what is still to come is loose thread." }) {
            val dp = den.density; val w = constraints.maxWidth.toFloat(); val rh = ((constraints.maxHeight - 26 * dp) / 8f).coerceIn(30 * dp, 78 * dp)
            val g = remember(day, w, rh) { LoomGeo(day, 12 * dp, w - 14 * dp, 2 * dp, rh, dp, 0.36f) }
            Box(Modifier.fillMaxSize().pointerInput(g) { detectDragGestures { ch, by ->
                val p = ch.position; if (p.x > g.nx && p.x < g.x1 && !still) for (i in 0..7) { val y = g.ry(i); if ((p.y - by.y - y) * (p.y - y) <= 0 && by.y != 0f) painter.strings.kick(i, (p.x - g.nx) / (g.x1 - g.nx), (by.y / dp * 1.2f).coerceIn(-15f, 15f)) } } }) {
                Canvas(Modifier.fillMaxSize()) { val t = clock.floatValue; with(painter) { paint(g, c, sel, done, t, still) } }
                loomThreads.forEachIndexed { i, n -> Column(Modifier.offset { IntOffset((g.x0 + 5 * dp).toInt(), (g.ry(i) - 18 * dp).toInt()) }.widthIn(max = with(den) { (g.nx - g.x0 - 8 * dp).toDp() }).clip(RoundedCornerShape(7.dp)).background(c.bg.copy(alpha = 0.94f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text(tr(n), color = c.text[i], fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1); Text(day.notes[i], color = c.soft, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                for (row in 0..7) { val line = day.knots.filter { it.row == row }.sortedBy { g.knotX[it.id] ?: 0f }
                    line.forEachIndexed { n, k -> val x = g.knotX[k.id] ?: return@forEachIndexed; val next = line.getOrNull(n + 1)?.let { g.knotX[it.id] }?.minus(8 * dp) ?: (g.x1 + 8 * dp); val room = (next - x).coerceAtLeast(0f); val on = k.id == sel?.id
                        Box(Modifier.offset { IntOffset((x - 8 * dp).toInt(), (g.ry(row) - minOf(rh / 2, 32 * dp)).toInt()) }.size(with(den) { room.coerceAtLeast(44 * dp).toDp() }, with(den) { minOf(rh, 60 * dp).toDp() })
                            .clickable(remember { MutableInteractionSource() }, null) { pick = k.id; painter.strings.kick(row, (x - g.nx) / (g.x1 - g.nx), 16f) }.semantics { contentDescription = k.title }) {
                            if (room > 40 * dp) Text(k.title, Modifier.clip(RoundedCornerShape(5.dp)).background(c.bg.copy(alpha = 0.9f)).padding(horizontal = 3.dp), color = if (k.late) c.late else c.ink, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } } }
                val cal = remember { Calendar.getInstance() }
                (0..36).map { h -> cal.timeInMillis = AttData.date(AttData.key(day.now)); cal.add(Calendar.HOUR_OF_DAY, h); cal.timeInMillis }.filter { it in day.start..day.end && abs(it - day.now) > 2_400_000L }.forEach { h -> cal.timeInMillis = h; val n = cal.get(Calendar.HOUR_OF_DAY)
                    if (n % 4 == 0) Text(if (n == 12) "Noon" else if (n == 0) "Midnight" else if (n < 12) "$n am" else "${n - 12} pm", Modifier.offset { IntOffset((g.tx(h) - 26 * dp).coerceIn(2 * dp, w - 54 * dp).toInt(), (g.y0 + rh * 8 + 5 * dp).toInt()) }.width(52.dp), color = c.soft, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1) }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(22.dp)).background(c.card).border(1.dp, c.line, RoundedCornerShape(22.dp)).padding(16.dp)) {
            if (sel == null) { Text(tr("Nothing is hanging loose"), color = c.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold); Text(tr("Everything for today is woven in. New messages, tasks and approvals show up here by themselves."), color = c.soft) }
            else {
                Text(if (sel.more > 0) "${sel.more} more on ${tr(loomThreads[sel.row])}" else sel.title, color = c.ink, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text((sel.at?.let { "At " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(it)) + ". " } ?: "") + sel.detail, Modifier.padding(top = 4.dp), color = c.soft, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val ties = day.ties(sel).take(2)
                if (ties.isNotEmpty()) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(tr("Tied to"), color = c.soft, fontSize = 13.sp)
                    ties.forEach { t -> Text(t.title, Modifier.weight(1f, fill = false).clickable { pick = t.id }.padding(vertical = 6.dp), color = c.text[t.row], fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val i = sel.item; val go = sel.go; val quick = i != null && i.quick && i.approve != null
                    if (quick) DesignBtn(tr(i!!.approveTitle), c.ink, c.bg) {
                        // The knot is pulled tight: the thread jumps and the day's cloth gets one more motif.
                        repeat(3) { painter.strings.kick(sel.row, 0.12f, 24f) }; done += LoomMotif(sel.row, day.now, (sel.row + 5) % 8); pick = null; app.run(scope) { i.approve!!.invoke(); app.changed() } }
                    if (i?.reject != null) DesignBtn(tr(i.rejectTitle), Color.Transparent, c.ink, line = c.line) { rejecting = i }
                    if (go != null) DesignBtn(tr(if (quick) "Open" else if (go is Go.Chat) "Open the chat" else if (i != null) "Open to decide" else "Open"), if (quick) Color.Transparent else c.ink, if (quick) c.ink else c.bg, line = if (quick) c.line else Color.Transparent) { open(go.page()) }
                    else if (sel.more > 0) DesignBtn(tr("Show all"), c.ink, c.bg) { open(Page.Approvals) }
                }
            }
        }
    }
    RejectBox(app, rejecting, { rejecting = null })
}

@Composable
private fun LivingPhone(app: AppState, d: TodayData, open: (Page) -> Unit) {
    val c = designNow ?: return; val scope = rememberCoroutineScope(); val needs = remember(d) { d.needs() }
    val pane = Modifier.clip(RoundedCornerShape(28.dp)).background(if (c.night) Color(0x8C141E40) else Color(0x85FFFFFF)).border(1.dp, if (c.night) Color(0x57AAC3FF) else Color(0xD9FFFFFF), RoundedCornerShape(28.dp))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.padding(horizontal = 6.dp)) { Text(dayLine(), color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(greeting(app.store.myName) + ".\n" + needsHeading(needs.size) + ".", color = c.ink, fontSize = 30.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp) }
        Column(Modifier.fillMaxWidth().then(pane).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (needs.isEmpty()) Text(tr("Nothing is waiting on you and nothing is late."), Modifier.padding(8.dp), color = c.ink, fontSize = 17.sp)
            needs.take(8).forEachIndexed { i, n -> Row(Modifier.fillMaxWidth().riseIn(i).clip(RoundedCornerShape(20.dp)).background(c.card).clickable { n.go?.let { open(it.page()) } }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) { Text(n.title, color = c.ink, fontSize = if (i == 0) 20.sp else 16.5.sp, lineHeight = if (i == 0) 25.sp else 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text((n.amount?.let { money(it) + " · " } ?: "") + n.why, Modifier.padding(top = 2.dp), color = c.soft, fontSize = 14.5.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (n.late) Text(n.time, color = if (c.night) Color(0xFFFCA5A5) else Color(0xFFB3261E), fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                DesignBtn(tr(if (n.item != null && !n.quick) "Decide" else n.act), c.btn, c.btnInk) { if (n.quick) app.run(scope) { n.item!!.approve!!.invoke(); app.changed() } else n.go?.let { open(it.page()) } } } }
        }
        val inNow = d.present.sumOf { it.present }; val all = d.present.sumOf { it.total }; val away = d.present.sumOf { it.onLeave }
        if (all > 0) Column(Modifier.fillMaxWidth().then(pane).clickable { open(Page.AttCompany(d.present.first().companyID)) }.padding(18.dp)) {
            Text(tr("People in today"), color = c.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold); val p = once(all, 1600) * inNow / all
            Box(Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp), contentAlignment = Alignment.BottomCenter) { Canvas(Modifier.fillMaxSize()) { glassArc(p, c.card, c.btn, 22 * density) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("$inNow", color = c.ink, fontSize = 50.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold); Text("of $all" + (if (away > 0) ", $away on leave" else ""), color = c.soft, fontSize = 14.5.sp) } } }
        Column(Modifier.fillMaxWidth().then(pane).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(tr("Later today"), color = c.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold); val l = later(d)
            if (l.isEmpty()) Text(tr("Nothing else is planned."), color = c.soft)
            l.forEach { r -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card).clickable { r.go?.let { open(it.page()) } }.padding(14.dp, 12.dp)) { Text(hourOf(r), Modifier.width(82.dp), color = c.ink, fontWeight = FontWeight.Bold); Text(r.title, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis) } } }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ShapePhone(app: AppState, d: TodayData, open: (Page) -> Unit) {
    val c = designNow ?: return; val n = c.night; val scope = rememberCoroutineScope(); val needs = remember(d) { d.needs() }; val v = ShapeColors.violet(n); val y = ShapeColors.yellow(n); val m = ShapeColors.mint(n)
    fun go(x: NeedRow) { if (x.quick) app.run(scope) { x.item!!.approve!!.invoke(); app.changed() } else x.go?.let { open(it.page()) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val f = needs.firstOrNull()
        Box(Modifier.fillMaxWidth().popIn(0).clip(RoundedCornerShape(38.dp)).background(v.fill)) {
            Turning(12 to 0.07f, y.fill, Modifier.align(Alignment.TopEnd).offset(50.dp, (-50).dp).size(214.dp))
            Column(Modifier.align(Alignment.TopEnd).padding(top = if (f?.amount == null) 16.dp else 38.dp, end = 6.dp).width(132.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val big = f?.amount?.let { money(it) } ?: "${needs.size}"
                Text(big, color = y.ink, fontSize = if (big.length > 8) 21.sp else if (big.length > 3) 27.sp else 58.sp, lineHeight = if (big.length > 3) 32.sp else 60.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(tr(if (f?.amount != null) "to decide" else if (needs.isEmpty()) "all clear" else if (needs.size == 1) "needs you" else "need you"), color = y.ink, fontSize = 14.5.sp, fontWeight = FontWeight.Medium) }
            Column(Modifier.fillMaxWidth().padding(24.dp)) {
                Text(if (f == null) dayLine() else tr(if (f.late) "First, it has waited too long" else "First"), Modifier.widthIn(max = 170.dp), color = Color(0xFFDDD5FF), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(112.dp))
                Text(f?.title ?: tr("Nothing needs you right now"), color = Color.White, fontSize = 31.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(f?.why ?: tr("No decision is waiting and nothing is late."), Modifier.padding(top = 8.dp), color = Color(0xFFE6E0FF), fontSize = 16.sp, lineHeight = 21.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (f != null) Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { DesignBtn(tr(if (f.item != null && !f.quick) "Decide" else f.act), y.fill, y.ink, morph = true) { go(f) }; if (f.quick && f.go != null) DesignBtn(tr("Open"), Color(0x33FFFFFF), Color.White, morph = true) { open(f.go.page()) } }
            }
        }
        val inNow = d.present.sumOf { it.present }; val all = d.present.sumOf { it.total }; val away = d.present.sumOf { it.onLeave }
        if (all > 0) PhoneTile(y, Modifier.fillMaxWidth().popIn(1), { open(Page.AttCompany(d.present.first().companyID)) }) { Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(tr("People in today"), color = y.ink, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold); Text(if (away > 0) "$away on leave" else tr("Nobody is on leave"), Modifier.padding(top = 4.dp), color = y.ink, fontSize = 15.5.sp) }
            val p = once(all, 1800) * inNow / all; val t = clockOf(rememberStill(), 30)
            Box(Modifier.size(142.dp), contentAlignment = Alignment.Center) { Canvas(Modifier.fillMaxSize()) { wavyRing(p, y.ink, 9 * density, t.floatValue * 0.8f) }; Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("$inNow", color = y.ink, fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold); Text("of $all", color = y.ink, fontSize = 14.5.sp, fontWeight = FontWeight.Medium) } } } }
        if (needs.size > 1) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            listOf(needs[1] to ShapeColors.red(n), needs.getOrNull(2) to ShapeInk(c.card, c.ink)).forEachIndexed { i, (x, ink) -> if (x != null) PhoneTile(ink, Modifier.weight(1f).fillMaxHeight().popIn(2 + i), { x.go?.let { open(it.page()) } }) { Column(Modifier.fillMaxHeight().heightIn(min = 190.dp).padding(18.dp)) {
                Text(x.title, color = ink.ink, fontSize = 18.5.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(x.amount?.let { money(it) } ?: x.why, Modifier.padding(top = 5.dp), color = ink.ink.copy(alpha = 0.88f), fontSize = if (x.amount == null) 14.5.sp else 21.sp, lineHeight = if (x.amount == null) 19.sp else 26.sp, fontWeight = if (x.amount == null) FontWeight.Normal else FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f).heightIn(min = 10.dp)); DesignBtn(tr(if (x.item != null && !x.quick) "Decide" else x.act), ink.ink, ink.fill, morph = true) { go(x) } } } } }
        Column(Modifier.fillMaxWidth().popIn(4).clip(RoundedCornerShape(34.dp)).background(m.fill).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(tr("Later today"), color = m.ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold); val l = later(d)
            if (l.isEmpty()) Text(tr("Nothing else is planned."), color = m.ink, fontSize = 16.sp)
            l.forEach { r -> Row(Modifier.fillMaxWidth().clickable { r.go?.let { open(it.page()) } }.padding(vertical = 5.dp)) { Text(hourOf(r), Modifier.width(88.dp), color = m.ink, fontWeight = FontWeight.Bold); Text(r.title, color = m.ink, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
            if (needs.size > 3) Text("${needs.size - 3} more wait in Approvals and Tasks", Modifier.clip(RoundedCornerShape(16.dp)).background(m.ink.copy(alpha = 0.12f)).clickable { open(Page.Approvals) }.padding(14.dp, 9.dp), color = m.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CalmPhone(app: AppState, d: TodayData, open: (Page) -> Unit) {
    val c = designNow ?: return; val scope = rememberCoroutineScope(); val done = remember { mutableStateListOf<NeedRow>() }; val needs = remember(d) { d.needs() }; val live = needs.filter { n -> done.none { it.id == n.id } }
    var pick by remember { mutableStateOf<String?>(null) }; var rejecting by remember { mutableStateOf<NeedRow?>(null) }
    Column(Modifier.fillMaxSize().background(c.card).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text(needsHeading(live.size), Modifier.padding(top = 8.dp), color = c.ink, fontSize = 29.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
        Text(dayLine() + ". " + tr("Everything else is running."), Modifier.padding(top = 3.dp, bottom = 14.dp), color = c.soft)
        (live + done).forEach { n -> key(n.id) { val dn = done.any { it.id == n.id }; val on = pick == n.id && !dn; val bg by animateColorAsState(if (on) c.hi else Color.Transparent, label = "bg"); val fill by animateColorAsState(if (dn) c.accText else Color.Transparent, label = "f"); val tk by animateFloatAsState(if (dn) 1f else 0f, tween(350), label = "t")
            Column(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(16.dp)).background(bg).animateContentSizeSafe().clickable(enabled = !dn) { pick = if (on) null else n.id }.padding(horizontal = 12.dp, vertical = if (dn) 9.dp else 13.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(fill).border(2.dp, if (dn) c.accText else c.soft, RoundedCornerShape(8.dp))) { if (tk > 0) { val s = size.width / 24; clipRect(right = size.width * tk) { drawPath(Path().apply { moveTo(7 * s, 12.5f * s); lineTo(10.5f * s, 16 * s); lineTo(17 * s, 8.5f * s) }, c.card, style = Stroke(2.4f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)) } } }
                    Column(Modifier.weight(1f).padding(horizontal = 13.dp)) { Text(n.title, color = c.ink.copy(alpha = if (dn) 0.55f else 1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = if (on) 3 else 1, overflow = TextOverflow.Ellipsis); if (!dn) Text(n.why, color = c.soft, fontSize = 14.sp, lineHeight = 19.sp, maxLines = if (on) 4 else 1, overflow = TextOverflow.Ellipsis) }
                    Text(if (dn) tr("Done") else n.time, color = if (n.late && !dn) c.accText else c.soft, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                if (on) { Spacer(Modifier.height(10.dp))
                    listOfNotNull(n.item?.module?.let { "From" to it }, n.item?.company?.takeIf { it.isNotEmpty() }?.let { "Company" to it }, n.amount?.let { "Amount" to money(it) }, n.item?.let { "Asked on" to dateText(it.since) }).forEach { (a, b) -> HorizontalDivider(color = c.line); Row(Modifier.fillMaxWidth().padding(vertical = 11.dp)) { Text(tr(a), Modifier.weight(1f), color = c.soft, fontSize = 14.5.sp); Text(b, color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.Medium) } }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { DesignBtn(tr(if (n.item != null && !n.quick) "Decide" else n.act), c.btn, c.btnInk, Modifier.weight(1f), r = 12) { if (n.quick) { done += n; pick = null; app.run(scope) { n.item!!.approve!!.invoke(); app.changed() } } else n.go?.let { open(it.page()) } }
                        if (n.item?.reject != null) DesignBtn(tr(n.item.rejectTitle), c.card, c.ink, r = 12) { rejecting = n }; if (n.quick && n.go != null) DesignBtn(tr("Open"), c.card, c.ink, r = 12) { open(n.go.page()) } } }
            } } }
        val p = d.present.sumOf { it.present }; val a = d.present.sumOf { it.total }; val l = later(d).firstOrNull()
        Text(listOfNotNull(if (a > 0) "$p of $a people are in." else null, if (l == null) tr("Nothing else is planned today.") else "Next: ${l.title}, ${hourOf(l)}.").joinToString(" "), Modifier.padding(vertical = 20.dp), color = c.soft, fontSize = 14.5.sp)
    }
    RejectBox(app, rejecting?.item, { rejecting = null }) { rejecting?.let { done += it }; pick = null }
}
private fun Modifier.animateContentSizeSafe() = composed { if (rememberStill()) this else this.animateContentSize(spring(dampingRatio = 0.85f, stiffness = 380f)) }

// ───────────────────────── Task cards ─────────────────────────

/** A task in Loom (a promise as a thread) or in Shape (a tile in the colour of its day). */
@Composable
fun DesignTaskCard(app: AppState, t: TaskRec, info: TaskCardInfo?, onClick: () -> Unit) {
    val now = System.currentTimeMillis(); val done = t.status == "done"; val left = loomDaysLeft(t, now); val late = !done && (t.due ?: Long.MAX_VALUE) < now; val i = LoomColors.pick(t.id)
    if (LookState.design == "loom") {
        val c = loomNow; val col = if (late) c.late else c.thread[i]; val clock = clockOf(rememberStill(), 30); val still = rememberStill(); val p = once(t.id)
        Column(Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 18.dp, vertical = 9.dp)) {
            Row { Text(t.title, Modifier.weight(1f), color = if (done) c.soft else c.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(loomLeft(t, now), Modifier.padding(start = 10.dp), color = if (late) c.late else c.text[i], fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold) }
            Text(app.sync.loomPromise(t), color = c.soft, fontSize = 14.sp)
            val today = AttData.date(AttData.key(now)); val given = t.p.optDoubleOrNull("createdAt")?.let { SwiftDate.toMillis(it) } ?: t.updated; val end = if (done) (t.completedMs ?: t.updated) else t.due ?: (today + 6 * 86_400_000L)
            Canvas(Modifier.fillMaxWidth().height(40.dp)) { val w = size.width - 84 * density; fun x(ms: Long) = 6 * density + w * (((ms - today) / 86_400_000f + 7) / 14).coerceIn(0f, 1f)
                drawLine(c.ink, Offset(x(today), 0f), Offset(x(today), size.height), 2 * density); val b = x(end); val a = minOf(x(given), b - 14 * density).coerceAtLeast(6 * density)
                loomPromiseThread(col, a, maxOf(b, a + 14 * density), if (done) 0 else if (late && left == 0) -1 else left?.coerceAtMost(4), done, density * 0.85f, clock.floatValue, still, p) } }
    } else { val n = darkLook; val c = designNow ?: return
        val ink = when { done -> ShapeInk(c.card, c.soft); late -> ShapeColors.red(n); left == 0 -> ShapeColors.violet(n); left == 1 -> ShapeColors.yellow(n); left != null && left <= 4 -> ShapeColors.mint(n); else -> ShapeInk(c.card, c.ink) }
        PhoneTile(ink, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), onClick) { Row(Modifier.padding(20.dp, 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(t.title, color = ink.ink, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (t.assignees.isEmpty()) tr("Anyone") else t.assignees.take(2).joinToString(" and ") { app.store.name(it) }, Modifier.padding(top = 4.dp), color = ink.ink, fontSize = 15.sp); Text(loomLeft(t, now), Modifier.padding(top = 10.dp), color = ink.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) { Turning(cookieOf(t.id), ink.ink, Modifier.fillMaxSize(), 0.16f); Text(if (done) "✓" else if (info != null && info.steps > 0) "${info.stepsDone}/${info.steps}" else left?.let { "${abs(it)}" } ?: "–", color = ink.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold) } } } }
}

// ───────────────────────── In Settings ─────────────────────────

/** The four looks with a small moving picture of each. Loom is paid; it is not on sale on Android yet. */
@Composable
fun DesignLooks(app: AppState) {
    val t = clockOf(rememberStill(), 30); val owns = remember(app.tick) { LoomTheme.owns(app.store) }; var about by remember { mutableStateOf(false) }; val painter = remember { LoomPainter() }; val sample = remember { loomSample() }; val dark = darkLook
    (listOf("loom" to "Loom") + Designs.free).forEach { (id, name) -> val sel = LookState.design == id
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).border(if (sel) 2.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .clickable { if (id == "loom" && !owns) about = true else LookState.choose(app.store, id) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val l = LoomColors.of(dark); val d = Designs.of(if (dark) id + "night" else id)
            Canvas(Modifier.size(132.dp, 96.dp).clip(RoundedCornerShape(14.dp)).background(d?.bg ?: l.bg)) { val s = t.floatValue
                if (d != null) designPicture(id, d, s) else { val g = LoomGeo(sample, 6 * density, size.width - 5 * density, 5 * density, (size.height - 10 * density) / 8, density * 0.4f); with(painter) { paint(g, l, sample.knots[(s / 4).toInt() % 8], emptyList(), s + 2f, false) } } }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text(name, fontWeight = FontWeight.Bold, fontSize = 18.sp); Spacer(Modifier.width(8.dp))
                    Text(tr(if (id != "loom") "Free" else if (owns) "Yours" else LoomTheme.PRICE), Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.primary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold) }
                Text(tr(if (id == "loom") "Your day as cloth. What is done is woven, what is to come is loose thread, and things that depend on each other are tied." else Designs.about(id)), Modifier.padding(top = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp) } } }
    if (about) AlertDialog(onDismissRequest = { about = false }, title = { Text("Loom") }, text = { Text(tr("Loom is a paid theme: ₹1,000, once. It is not on sale on Android yet.")) }, confirmButton = { TextButton({ about = false }) { Text(tr("Close")) } })
}
