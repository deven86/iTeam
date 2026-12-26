package com.jondhale.iteam.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.jondhale.iteam.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

// Living Glass, Shape and Calm on the PC (26 Dec 2026): three free looks with a window, a Today and a task board of
// their own. Colours, pictures and "what needs me" are in the shared DesignCore.kt.

class DesignTab(val id: String, val label: String, val icon: String, val badge: Int)

private const val MOON = "M20 14A8.5 8.5 0 1 1 10 4a7 7 0 0 0 10 10z"
private const val SUN = "M12 2.5v3M12 18.5v3M2.5 12h3M18.5 12h3M5.3 5.3l2.1 2.1M16.6 16.6l2.1 2.1M18.7 5.3l-2.1 2.1M7.4 16.6l-2.1 2.1M12 8.2a3.8 3.8 0 1 0 0 7.6a3.8 3.8 0 1 0 0-7.6"

@Composable
private fun rememberToday(): TodayData? {
    val tick by Engine.tick; var beat by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); beat++ } }
    val d by produceState<TodayData?>(null, tick, beat) { value = withContext(Dispatchers.Default) { runCatching { Engine.sync.today() }.getOrNull() } ?: value }
    return d
}

/** Approves in place, or opens the screen where it is decided. */
private fun doNeed(n: NeedRow) { if (n.quick) bg { n.item!!.approve!!.invoke(); Toast.show("Done — ${n.title}") } else n.go?.let { pcGo(it) } }
private fun dateLine() = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
private fun laterRows(d: TodayData) = d.schedule.filter { it.go !is Go.Task && it.go !== Go.Finance }

// ───────────────────────── Living Glass ─────────────────────────

/** The night of the scene (0 day, 1 night) and how far the pointer is from the middle, for everything that shows the hills. */
private val LocalLiving = compositionLocalOf<Pair<State<ImageBitmap?>, State<IntSize>>?> { null }

@Composable
fun LivingBackground(content: @Composable () -> Unit) {
    val night = animateFloatAsState(if (Look.dark) 1f else 0f, tween(if (Look.calm) 1 else 1600, easing = FastOutSlowInEasing))
    var aim by remember { mutableStateOf(Offset.Zero) }
    val mx by animateFloatAsState(aim.x, spring(stiffness = 60f)); val my by animateFloatAsState(aim.y, spring(stiffness = 60f))
    val clock = loomClock(); val box = remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { box.value = it.size }.pointerInput(Unit) {
        awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.type == PointerEventType.Move && !Look.calm) { val p = e.changes.first().position; aim = Offset(p.x / size.width * 2 - 1, p.y / size.height * 2 - 1) } } }
    }) {
        Canvas(Modifier.fillMaxSize().clipToBounds()) { livingScene(night.value, clock.floatValue, mx, my) }
        val soft = remember { derivedStateOf { val s = box.value; if (s.width < 1) null else livingBlur(s.width, s.height, (night.value * 16).toInt() / 16f) } }
        CompositionLocalProvider(LocalLiving provides (soft to box)) { content() }
    }
}

/** A pane of frosted glass: the hills behind it, really blurred, under a thin white or midnight sheet. */
@Composable
fun GlassPane(modifier: Modifier = Modifier, r: Int = 28, delayMs: Int = 0, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(r.dp); val d = Designs.of(Look.themeId) ?: return; val live = LocalLiving.current
    var at by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.enter(delayMs).onGloballyPositioned { val p = it.positionInRoot(); if (abs(p.x - at.x) > 1 || abs(p.y - at.y) > 1) at = p }.clip(shape)) {
        if (live != null) Canvas(Modifier.matchParentSize()) {
            val full = live.second.value; val img = live.first.value
            if (img != null) drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(-at.x.toInt(), -at.y.toInt()), full, filterQuality = FilterQuality.High)
        }
        Box(Modifier.matchParentSize().background(d.pane.copy(alpha = if (d.night) 0.60f else 0.62f)).border(1.dp, if (d.night) Color(0x57AAC3FF) else Color(0xF2FFFFFF), shape))
        content()
    }
}

@Composable
fun LivingShell(tabs: List<DesignTab>, tab: String, go: (String) -> Unit, page: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        if (tab == "today") Box(Modifier.fillMaxSize().padding(start = 30.dp, end = 30.dp, top = 24.dp, bottom = 116.dp)) { page() }
        else GlassPane(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 116.dp), 30) { page() }
        // The dock: icons grow as the pointer comes near.
        val den = LocalDensity.current; var px by remember { mutableStateOf(-1f) }; val cell = 72.dp
        val all = tabs + DesignTab("flip", if (Look.dark) "Day" else "Night", if (Look.dark) SUN else MOON, 0)
        GlassPane(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).height(82.dp), 28, 150) {
            Row(Modifier.fillMaxHeight().padding(horizontal = 12.dp).pointerInput(Unit) {
                awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); px = if (e.type == PointerEventType.Exit) -1f else e.changes.first().position.x } }
            }, verticalAlignment = Alignment.CenterVertically) {
                all.forEachIndexed { i, k ->
                    val on = k.id == tab; val mid = with(den) { cell.toPx() } * (i + 0.5f)
                    val near = if (px < 0 || Look.calm) 0f else (1f - abs(px - mid) / with(den) { 120.dp.toPx() }).coerceIn(0f, 1f)
                    val z by animateFloatAsState(1f + 0.34f * near, spring(dampingRatio = 0.7f, stiffness = 700f))
                    val bg by animateColorAsState(if (on) Look.skin?.btn ?: Look.acc else Look.t.card, tween(300)); val fg = if (on) Look.skin?.btnInk ?: Color.White else Look.ink
                    Box(Modifier.width(cell), contentAlignment = Alignment.Center) {
                        Column(Modifier.graphicsLayer { scaleX = z; scaleY = z; transformOrigin = TransformOrigin(0.5f, 1f) }.size(62.dp, 60.dp).clip(RoundedCornerShape(19.dp)).background(bg)
                            .clickable(remember { MutableInteractionSource() }, null) { if (k.id == "flip") Look.flipNight() else go(k.id) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(PathIcon.of(k.icon), k.label, Modifier.size(23.dp), tint = fg)
                            Text(k.label, color = fg, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                        if (k.badge > 0) Badge(k.badge, Modifier.align(Alignment.TopEnd).offset(1.dp, (-5).dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Badge(n: Int, modifier: Modifier) = Box(modifier.clip(CircleShape).background(Color(0xFFD92D20)).padding(horizontal = 6.dp, vertical = 1.dp)) {
    Text(if (n > 99) "99+" else "$n", color = Color.White, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold) }

@Composable
fun LivingToday(asList: () -> Unit) {
    val d = rememberToday(); val sk = Look.skin ?: return
    Column(Modifier.fillMaxSize()) {
        val needs = remember(d) { d?.needs() ?: emptyList() }
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(dateLine(), color = Look.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(greeting(Engine.store.myName) + ".", color = Look.ink, fontSize = 34.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
                Text(if (d == null) "Looking at your day…" else needsHeading(needs.size) + ".", color = Look.ink, fontSize = 34.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
            }
            GlassPane(r = 22) { Text("As a list", Modifier.clickable { asList() }.padding(18.dp, 11.dp), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        }
        if (d == null) return@Column
        Spacer(Modifier.height(18.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            GlassPane(Modifier.weight(1.5f).fillMaxHeight(), 30, 60) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (needs.isEmpty()) item { Text("Nothing is waiting on you and nothing is late.", Modifier.padding(8.dp), color = Look.ink, fontSize = 18.sp) }
                    items(needs.withIndex().toList(), key = { it.value.id }) { (i, n) -> val src = remember { MutableInteractionSource() }
                        Row(Modifier.fillMaxWidth().enter(120 + i.coerceAtMost(6) * 80).nudge(src).clip(RoundedCornerShape(18.dp)).background(Look.t.card).clickable(src, null) { n.go?.let { pcGo(it) } }
                            .heightIn(min = if (i == 0) 108.dp else 80.dp).padding(18.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(n.title, color = Look.ink, fontSize = if (i == 0) 22.sp else 17.sp, lineHeight = if (i == 0) 27.sp else 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(n.why, Modifier.padding(top = 2.dp), color = Look.soft, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(n.amount?.let { inr(it) } ?: n.time, Modifier.padding(horizontal = 16.dp), color = if (n.late) Look.redText else Look.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Btn(n.act) { doNeed(n) }
                        } }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                GlassPane(Modifier.fillMaxWidth().weight(1.15f), 30, 160) {
                    val inNow = d.present.sumOf { it.present }; val all = d.present.sumOf { it.total }; val away = d.present.sumOf { it.onLeave }
                    Column(Modifier.fillMaxSize().padding(24.dp, 20.dp)) {
                        Text("People in today", color = Look.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        if (all == 0) Text("Shown for companies where you are the owner or an admin.", Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 15.sp)
                        else Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp).clickable(remember { MutableInteractionSource() }, null) { Nav.goTab("attendance") }, contentAlignment = Alignment.BottomCenter) {
                            val p = drawn(all, 250) * inNow / all
                            Canvas(Modifier.fillMaxSize()) { glassArc(p, if (Look.dark) Color(0x660A112A) else Color(0xB3FFFFFF), sk.btn, 22.dp.toPx()) }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$inNow", color = Look.ink, fontSize = 52.sp, lineHeight = 54.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp)
                                Text("of $all" + (if (away > 0) ", $away on leave" else ""), color = Look.soft, fontSize = 15.sp)
                            }
                        }
                    }
                }
                GlassPane(Modifier.fillMaxWidth().weight(1f), 30, 260) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp, 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Later today", color = Look.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        val later = laterRows(d)
                        if (later.isEmpty()) Text("Nothing else is planned.", color = Look.soft, fontSize = 15.sp)
                        later.forEach { r -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Look.t.card).clickable { r.go?.let { pcGo(it) } }.padding(16.dp, 11.dp)) {
                            Text(r.timeText().takeIf { it.isNotEmpty() && it != "12:00 AM" } ?: "Today", Modifier.width(82.dp), color = Look.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(r.title, color = Look.ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                    }
                }
            }
        }
    }
}

// ───────────────────────── The task boards ─────────────────────────

@Composable
fun TaskBoard(shown: List<TaskRec>, all: List<TaskRec>, info: Map<String, TaskCardInfo>, header: @Composable () -> Unit, open: (String) -> Unit) {
    when (Look.design) { "loom" -> LoomTasks(shown, header, open); "living" -> LivingTasks(shown, all, header, open); else -> ShapeTasks(shown, info, header, open) }
}

private fun taskWho(t: TaskRec) = if (t.assignees.isEmpty()) "Anyone" else t.assignees.take(2).joinToString(" and ") { Engine.store.name(it) } + (if (t.assignees.size > 2) " and ${t.assignees.size - 2} more" else "")

@Composable
private fun LivingTasks(shown: List<TaskRec>, all: List<TaskRec>, header: @Composable () -> Unit, open: (String) -> Unit) {
    val now = System.currentTimeMillis(); val tomorrow = startOfDay(now) + 86_400_000L
    val live = shown.filter { it.status != "done" }.sortedBy { it.due ?: Long.MAX_VALUE }
    val done = (if (live.isEmpty()) shown else all).filter { it.status == "done" }.sortedByDescending { it.completedMs ?: it.updated }.take(30)
    val cols = listOf("Today" to live.filter { (it.due ?: Long.MAX_VALUE) < tomorrow }, "Next" to live.filter { (it.due ?: Long.MAX_VALUE) >= tomorrow }, "Done" to done)
    Column(Modifier.fillMaxSize().padding(24.dp, 20.dp)) {
        val late = live.count { (it.due ?: Long.MAX_VALUE) < now }
        Text(if (late == 0) "No task is late" else if (late == 1) "One task is late" else "$late tasks are late", Modifier.padding(bottom = 12.dp), color = Look.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
        header()
        Row(Modifier.weight(1f).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            cols.forEachIndexed { ci, (name, list) ->
                Column(Modifier.weight(1f).fillMaxHeight().enter(ci * 110).clip(RoundedCornerShape(24.dp)).background(Look.t.card.copy(alpha = Look.t.card.alpha * 0.55f)).padding(14.dp)) {
                    Text("$name  ${list.size}", Modifier.padding(6.dp, 4.dp, 0.dp, 10.dp), color = Look.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) { items(list, key = { it.id }) { t -> val src = remember { MutableInteractionSource() }; val l = loomLeft(t, now); val red = t.status != "done" && (t.due ?: Long.MAX_VALUE) < now
                        Column(Modifier.fillMaxWidth().nudge(src).clip(RoundedCornerShape(18.dp)).background(Look.t.card).clickable(src, null) { open(t.id) }.padding(17.dp, 14.dp)) {
                            Text(t.title, color = Look.ink, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(taskWho(t), Modifier.padding(top = 3.dp), color = Look.soft, fontSize = 14.5.sp)
                            Text(if (t.status == "done") "Finished " + day(t.completedMs ?: t.updated) else l, Modifier.padding(top = 5.dp), color = if (red) Look.redText else Look.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                        } } }
                }
            }
        }
    }
}

// ───────────────────────── Shape ─────────────────────────

/** A person's own soft shape, for their picture. */
class CookieShape(val id: String) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val (n, a) = cookieOf(id); val r = size.minDimension / 2 / (1 + a); return Outline.Generic(cookie(n, r, r * a, size.width / 2, size.height / 2)) }
}

@Composable
internal fun chatRowShape(on: Boolean): RoundedCornerShape {
    val a by animateDpAsState(if (on) 34.dp else 24.dp, spring(dampingRatio = 0.4f, stiffness = 400f)); val b by animateDpAsState(if (on) 12.dp else 24.dp, spring(dampingRatio = 0.4f, stiffness = 400f))
    return RoundedCornerShape(a.coerceAtLeast(0.dp), b.coerceAtLeast(0.dp), a.coerceAtLeast(0.dp), b.coerceAtLeast(0.dp))
}

private fun Modifier.shapeIn(delayMs: Int): Modifier = composed {
    if (Look.calm) return@composed this
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); p.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f)) }
    graphicsLayer { alpha = (p.value * 1.6f).coerceIn(0f, 1f); val s = 0.7f + 0.3f * p.value; scaleX = s; scaleY = s; rotationZ = -3f * (1 - p.value) }
}

/** A tile whose corners change under the pointer. */
@Composable
private fun Tile(ink: ShapeInk, modifier: Modifier, delayMs: Int, onClick: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }; val h by src.collectIsHoveredAsState()
    val a by animateDpAsState(if (h && !Look.calm) 64.dp else 40.dp, spring(dampingRatio = 0.42f, stiffness = 300f)); val b by animateDpAsState(if (h && !Look.calm) 22.dp else 40.dp, spring(dampingRatio = 0.42f, stiffness = 300f))
    val bg by animateColorAsState(ink.fill, tween(600))
    val sh = RoundedCornerShape(a.coerceAtLeast(0.dp), b.coerceAtLeast(0.dp), a.coerceAtLeast(0.dp), b.coerceAtLeast(0.dp))
    Box(modifier.shapeIn(delayMs).hoverable(src).clip(sh).background(bg).then(if (onClick != null) Modifier.clickable(src, null) { onClick() } else Modifier)) { content() }
}

@Composable
private fun TileBtn(text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }; val h by src.collectIsHoveredAsState()
    val r by animateDpAsState(if (h) 14.dp else 26.dp, spring(dampingRatio = 0.4f, stiffness = 500f))
    Box(Modifier.springy(src).clip(RoundedCornerShape(r.coerceAtLeast(0.dp))).background(bg).clickable(src, null) { onClick() }.padding(26.dp, 14.dp)) { Text(text, color = fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
}

@Composable
fun ShapeShell(tabs: List<DesignTab>, tab: String, go: (String) -> Unit, page: @Composable () -> Unit) {
    val y = ShapeColors.yellow(Look.dark)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(100.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (tabs + DesignTab("flip", if (Look.dark) "Day" else "Night", if (Look.dark) SUN else MOON, 0)).forEach { k ->
                val on = k.id == tab; val flip = k.id == "flip"; val src = remember { MutableInteractionSource() }; val h by src.collectIsHoveredAsState()
                val r by animateDpAsState(if (on) 18.dp else if (h) 20.dp else 30.dp, spring(dampingRatio = 0.38f, stiffness = 420f)); val turn by animateFloatAsState(if (on && !Look.calm) -5f else 0f, spring(dampingRatio = 0.4f, stiffness = 300f))
                val bg by animateColorAsState(if (flip) y.fill else if (on) Look.acc else if (h) Look.t.card else Color.Transparent, tween(250)); val fg = if (flip) y.ink else if (on) Color.White else Look.soft
                Box {
                    Column(Modifier.graphicsLayer { rotationZ = turn }.size(74.dp, 64.dp).clip(RoundedCornerShape(r.coerceAtLeast(0.dp))).background(bg).clickable(src, null) { if (flip) Look.flipNight() else go(k.id) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(PathIcon.of(k.icon), k.label, Modifier.size(24.dp), tint = fg)
                        Text(k.label, Modifier.padding(top = 2.dp), color = fg, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                    }
                    if (k.badge > 0) Badge(k.badge, Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp))
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) { page() }
    }
}

@Composable
fun ShapeToday(asList: () -> Unit) {
    val d = rememberToday() ?: return; val n = Look.dark; val needs = remember(d) { d.needs() }; val clock = loomClock()
    val v = ShapeColors.violet(n); val y = ShapeColors.yellow(n); val r = ShapeColors.red(n); val m = ShapeColors.mint(n); val card = ShapeInk(Look.t.card, Look.ink)
    Column(Modifier.fillMaxSize().padding(start = 6.dp, end = 22.dp, top = 22.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.weight(1.6f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            val f = needs.firstOrNull()
            Tile(v, Modifier.weight(1.7f).fillMaxHeight(), 0) { BoxWithConstraints(Modifier.fillMaxSize()) {
                val small = maxWidth < 680.dp
                Canvas(Modifier.align(Alignment.TopEnd).offset(70.dp, (-66).dp).size(if (small) 310.dp else 390.dp)) { drawCookie(12, 0.07f, y.fill, clock.floatValue * 0.157f) }
                Column(Modifier.align(Alignment.TopEnd).padding(top = if (small) 46.dp else 84.dp, end = if (small) 0.dp else 26.dp).width(if (small) 190.dp else 230.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val big = f?.amount?.let { inr(it) } ?: "${needs.size}"
                    Text(big, color = y.ink, fontSize = if (big.length > 8) 36.sp else if (big.length > 4) 46.sp else 84.sp, lineHeight = if (big.length > 4) 50.sp else 86.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp, maxLines = 1)
                    Text(if (f?.amount != null) "to decide" else if (needs.size == 1) "thing needs you" else if (needs.isEmpty()) "all clear" else "things need you", color = y.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                }
                Column(Modifier.fillMaxHeight().fillMaxWidth(if (small) 0.62f else 0.6f).padding(30.dp)) {
                    Text(if (f == null) dateLine() else if (f.late) "First, it has waited too long" else "First", color = Color(0xFFDDD5FF), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    val title = f?.title ?: "Nothing needs you right now"
                    Text(title, Modifier.padding(top = 12.dp), color = v.ink, fontSize = if (small) 30.sp else if (title.length > 40) 34.sp else 45.sp, lineHeight = if (small) 34.sp else if (title.length > 40) 38.sp else 47.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Text(f?.why ?: "No decision is waiting and nothing is late.", Modifier.padding(top = 12.dp), color = Color(0xFFE6E0FF), fontSize = 17.sp, lineHeight = 23.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (f != null) { TileBtn(f.act, y.fill, y.ink) { doNeed(f) }; if (f.quick && f.go != null) TileBtn("Open", Color(0x33FFFFFF), v.ink) { pcGo(f.go!!) } }
                        else TileBtn("As a list", y.fill, y.ink) { asList() }
                    }
                }
            } }
            Tile(y, Modifier.weight(1f).fillMaxHeight(), 80, { Nav.goTab("attendance") }) {
                val inNow = d.present.sumOf { it.present }; val all = d.present.sumOf { it.total }
                Column(Modifier.fillMaxSize().padding(28.dp)) {
                    Text("People in today", color = y.ink, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                    if (all == 0) Text("Shown for companies where you are the owner or an admin.", Modifier.padding(top = 10.dp), color = y.ink, fontSize = 16.sp)
                    else Box(Modifier.weight(1f).fillMaxWidth().padding(top = 14.dp), contentAlignment = Alignment.Center) {
                        val p = drawn(all, 200) * inNow / all
                        Canvas(Modifier.fillMaxSize()) { wavyRing(p, y.ink, 14.dp.toPx(), clock.floatValue * 0.8f) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("$inNow", color = y.ink, fontSize = 86.sp, lineHeight = 88.sp, fontWeight = FontWeight.Bold, letterSpacing = (-4).sp); Text("of $all", color = y.ink, fontSize = 19.sp, fontWeight = FontWeight.Medium) }
                    }
                }
            }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            listOf(r, card).forEachIndexed { i, ink -> val x = needs.getOrNull(i + 1)
                Tile(ink, Modifier.weight(0.84f).fillMaxHeight(), 160 + i * 80, x?.go?.let { g -> { pcGo(g) } }) {
                    Column(Modifier.fillMaxSize().padding(26.dp)) {
                        Text(x?.title ?: if (i == 0) "Nothing else is waiting" else "Your tasks", color = ink.ink, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(x?.amount?.let { inr(it) } ?: x?.why ?: if (i == 0) "Enjoy the space." else "Open the board to plan ahead.", Modifier.padding(top = 6.dp), color = ink.ink.copy(alpha = 0.86f), fontSize = if (x?.amount != null) 34.sp else 15.5.sp, lineHeight = if (x?.amount != null) 40.sp else 20.sp,
                            fontWeight = if (x?.amount != null) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.weight(1f))
                        if (x != null) TileBtn(x.act, if (i == 0) ink.ink else Look.ink, if (i == 0) Color.White else Look.skin!!.bg) { doNeed(x) } else if (i == 1) TileBtn("Open tasks", Look.ink, Look.skin!!.bg) { Nav.goTab("tasks") }
                    }
                }
            }
            Tile(m, Modifier.weight(1f).fillMaxHeight(), 320) {
                Column(Modifier.fillMaxSize().padding(26.dp)) {
                    Row { Text("Later today", Modifier.weight(1f), color = m.ink, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (needs.size > 3) "${needs.size - 3} more, as a list" else "As a list", Modifier.clip(RoundedCornerShape(14.dp)).background(m.ink.copy(alpha = 0.12f)).clickable { asList() }.padding(14.dp, 7.dp), color = m.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    Column(Modifier.padding(top = 12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        val later = laterRows(d); if (later.isEmpty()) Text("Nothing else is planned.", color = m.ink, fontSize = 17.sp)
                        later.forEach { s -> Row(Modifier.clickable { s.go?.let { pcGo(it) } }) { Text(s.timeText().takeIf { it.isNotEmpty() && it != "12:00 AM" } ?: "Today", Modifier.width(92.dp), color = m.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold); Text(s.title, color = m.ink, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShapeTasks(shown: List<TaskRec>, info: Map<String, TaskCardInfo>, header: @Composable () -> Unit, open: (String) -> Unit) {
    val now = System.currentTimeMillis(); val n = Look.dark; val clock = loomClock(); val live = shown.filter { it.status != "done" }.size
    Column(Modifier.fillMaxSize().padding(start = 8.dp, end = 22.dp, top = 20.dp)) {
        Text(if (live == 0) "No task is open" else if (live == 1) "One task is open" else "$live tasks are open", Modifier.padding(start = 6.dp, bottom = 12.dp), color = Look.ink, fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        header()
        LazyVerticalGrid(GridCells.Fixed(6), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            shown.forEachIndexed { i, t -> item(key = t.id, span = { GridItemSpan(if (i < 2) 3 else 2) }) {
                val left = loomDaysLeft(t, now); val done = t.status == "done"; val late = !done && (t.due ?: Long.MAX_VALUE) < now
                val ink = when { done -> ShapeInk(Look.t.card, Look.soft); late -> ShapeColors.red(n); left == 0 -> ShapeColors.violet(n); left == 1 -> ShapeColors.yellow(n); left != null && left <= 4 -> ShapeColors.mint(n); else -> ShapeInk(Look.t.card, Look.ink) }
                val f = info[t.id]; val (w, a) = cookieOf(t.id); val big = i < 2
                Tile(ink, Modifier.fillMaxWidth().height(if (big) 230.dp else 196.dp), i.coerceAtMost(8) * 70, { open(t.id) }) {
                    Box(Modifier.align(Alignment.BottomEnd).padding(18.dp).size(if (big) 140.dp else 104.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) { drawCookie(w, a, ink.ink, clock.floatValue * 0.157f, 0.16f) }
                        Text(if (done) "✓" else if (f != null && f.steps > 0) "${f.stepsDone}/${f.steps}" else if (left == null) "–" else "${abs(left)}", color = ink.ink, fontSize = if (big) 36.sp else 28.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.fillMaxSize().padding(24.dp)) {
                        Text(t.title, Modifier.fillMaxWidth(if (big) 0.72f else 1f), color = ink.ink, fontSize = if (big) 28.sp else 21.sp, lineHeight = if (big) 32.sp else 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(taskWho(t), Modifier.padding(top = 6.dp), color = ink.ink, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.weight(1f)); Text(loomLeft(t, now), color = ink.ink, fontSize = if (big) 20.sp else 17.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } }
        }
    }
}

// ───────────────────────── Calm ─────────────────────────

@Composable
fun CalmShell(tabs: List<DesignTab>, tab: String, go: (String) -> Unit, page: @Composable () -> Unit) {
    val sk = Look.skin ?: return; val d = Designs.of(Look.themeId) ?: return; var find by remember { mutableStateOf(ShotStart.sub == "find") }; val focus = remember { FocusRequester() }
    val order = tabs; val idx = order.indexOfFirst { it.id == tab }.coerceAtLeast(0)
    val y by animateDpAsState((64 + idx * 44 + if (idx > 2) 22 else 0).dp, spring(dampingRatio = 0.62f, stiffness = 320f))
    val panel by animateColorAsState(d.pane, tween(500))
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && it.isCtrlPressed && it.key == Key.K) { find = true; true } else if (it.type == KeyEventType.KeyDown && it.key == Key.Escape && find) { find = false; true } else false }) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.width(206.dp).fillMaxHeight()) {
                Text("iTeam", Modifier.padding(start = 26.dp, top = 22.dp), color = Look.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
                Box(Modifier.offset(12.dp, y).size(182.dp, 44.dp).clip(RoundedCornerShape(12.dp)).background(panel).border(1.dp, d.line, RoundedCornerShape(12.dp)))
                Column(Modifier.padding(start = 12.dp, top = 64.dp)) {
                    order.forEachIndexed { i, k -> if (i == 3) Spacer(Modifier.height(22.dp))
                        Row(Modifier.size(182.dp, 44.dp).clip(RoundedCornerShape(12.dp)).clickable(remember { MutableInteractionSource() }, null) { go(k.id) }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (k.id == "modules") "All modules" else k.label, Modifier.weight(1f), color = if (k.id == tab) Look.ink else Look.soft, fontSize = 15.5.sp, fontWeight = if (k.id == tab) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                            if (k.badge > 0) Text(if (k.badge > 99) "99+" else "${k.badge}", color = Look.accText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        } }
                }
                Text(if (sk.night) "Go to day" else "Go to night", Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 16.dp).clip(RoundedCornerShape(12.dp)).clickable { Look.flipNight() }.padding(14.dp, 11.dp), color = Look.soft, fontSize = 15.sp)
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = 12.dp, end = 12.dp, bottom = 12.dp).clip(RoundedCornerShape(20.dp)).background(panel)) {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp).height(42.dp).clip(RoundedCornerShape(12.dp)).background(d.hi).clickable { find = true }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Find a person, chat, task, case or payment", Modifier.weight(1f), color = Look.soft, fontSize = 14.5.sp); Text("Ctrl K", color = Look.soft, fontSize = 13.sp)
                }
                Box(Modifier.weight(1f).fillMaxWidth()) { page() }
            }
        }
        if (find) {
            Box(Modifier.fillMaxSize().background(Color(0x730F1014)).clickable(remember { MutableInteractionSource() }, null) { find = false })
            FindBox(tabs, focus, go) { find = false }
        }
    }
}

private class Found(val title: String, val kind: String, val open: () -> Unit)

/** One search over the app: people and chats, tasks, court matters, payments and pages. */
@Composable
private fun BoxScope.FindBox(tabs: List<DesignTab>, focus: FocusRequester, go: (String) -> Unit, close: () -> Unit) {
    var q by remember { mutableStateOf("") }; val tick by Engine.tick; val d = Designs.of(Look.themeId) ?: return
    val hidden = remember(tick) { runCatching { PcLock.locked().toSet() }.getOrDefault(emptySet()) }
    val found by produceState(emptyList<Found>(), q, tick) { delay(120); value = withContext(Dispatchers.Default) { runCatching {
        val s = q.trim(); val out = ArrayList<Found>(); fun hit(t: String) = s.isEmpty() || t.contains(s, true)
        val convs = synchronized(Engine.store) { Engine.store.convs.values.filter { !it.left && it.id !in hidden }.map { it.copy() } }.sortedByDescending { it.updated }
        convs.filter { hit(chatTitle(it)) }.take(if (s.isEmpty()) 3 else 4).forEach { c -> out += Found(chatTitle(c), "Chat") { Nav.openChat(c.id) } }
        Engine.store.taskList().filter { it.status != "done" && hit(it.title) }.sortedBy { it.due ?: Long.MAX_VALUE }.take(3).forEach { t -> out += Found(t.title, "Task") { Nav.goTab("tasks") } }
        if (s.isNotEmpty()) {
            Engine.store.bizList("legal").filter { !it.deleted && it.parentID.isEmpty() && (hit(it.title) || hit(it.extra("Case number"))) }.take(3).forEach { m -> out += Found(m.title, "Court matter") { pcGo(Go.Matter(m.id)) } }
            val money = s.filter { it.isDigit() }
            Engine.store.finList().filter { !it.deleted && (hit(it.s("title")) || hit(it.s("party")) || (money.length >= 3 && it.amount.toLong().toString().startsWith(money))) }.sortedByDescending { it.finDate }.take(3)
                .forEach { f -> out += Found(f.s("title").ifEmpty { f.s("party") } + ", " + inr(f.amount), "Payment") { Nav.goTab("finance") } }
        }
        tabs.filter { s.isNotEmpty() && hit(it.label) }.forEach { t -> out += Found(t.label, "Page") { go(t.id) } }
        out.take(9)
    }.getOrDefault(emptyList()) } }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.align(Alignment.TopCenter).padding(top = 110.dp).width(620.dp).enter(0).clip(RoundedCornerShape(20.dp)).background(d.card).border(1.dp, d.line, RoundedCornerShape(20.dp)).padding(10.dp)) {
        Field(q, { q = it }, "Search: rent, a name, a case number", Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.Enter) { found.firstOrNull()?.let { f -> close(); f.open() }; true } else false })
        Spacer(Modifier.height(6.dp))
        if (found.isEmpty()) Text(if (q.isBlank()) "Type a name, a task or an amount." else "Nothing matches “$q”.", Modifier.padding(16.dp, 14.dp), color = Look.soft, fontSize = 15.sp)
        found.forEach { f -> val src = remember { MutableInteractionSource() }; val h by src.collectIsHoveredAsState()
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (h) d.hi else Color.Transparent).clickable(src, null) { close(); f.open() }.padding(16.dp, 13.dp)) {
                Text(f.title, Modifier.weight(1f), color = Look.ink, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(f.kind, color = Look.soft, fontSize = 14.sp) } }
    }
}

@Composable
fun CalmToday(asList: () -> Unit) {
    val d = rememberToday(); val c = Designs.of(Look.themeId) ?: return
    val done = remember { mutableStateListOf<NeedRow>() }
    val needs = remember(d) { d?.needs() ?: emptyList() }; val open = needs.filter { n -> done.none { it.id == n.id } }
    var pick by remember { mutableStateOf<String?>(null) }; val sel = open.firstOrNull { it.id == pick } ?: open.firstOrNull()
    var rejecting by remember { mutableStateOf<NeedRow?>(null) }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 24.dp, end = 24.dp, top = 18.dp)) {
            Row(Modifier.padding(start = 16.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(if (d == null) "Looking at your day…" else needsHeading(open.size), color = Look.ink, fontSize = 29.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.7).sp)
                    Text(dateLine() + ". Everything else is running.", Modifier.padding(top = 4.dp), color = Look.soft, fontSize = 15.5.sp) }
                SoftBtn("As a list") { asList() }
            }
            LazyColumn(Modifier.weight(1f)) {
                items((open + done).withIndex().toList(), key = { it.value.id }) { (i, n) ->
                    val dn = done.any { it.id == n.id }; val on = n.id == sel?.id && !dn; val src = remember { MutableInteractionSource() }; val hv by src.collectIsHoveredAsState()
                    val h by animateDpAsState(if (dn) 56.dp else if (i == 0) 92.dp else 76.dp, tween(420)); val fill by animateColorAsState(if (dn) Look.accText else Color.Transparent, tween(250)); val tk by animateFloatAsState(if (dn) 1f else 0f, tween(350))
                    Row(Modifier.fillMaxWidth().animateItem().enter(i.coerceAtMost(8) * 45).height(h).clip(RoundedCornerShape(14.dp)).background(if (on || hv) c.hi else Color.Transparent).clickable(src, null) { pick = n.id }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(fill).border(2.dp, if (dn) Look.accText else Look.soft, RoundedCornerShape(8.dp)).clickable(enabled = n.quick && !dn) { done += n; doNeed(n) }) {
                            if (tk > 0) { val s = size.width / 24; clipRect(right = size.width * tk) { drawPath(Path().apply { moveTo(7 * s, 12.5f * s); lineTo(10.5f * s, 16 * s); lineTo(17 * s, 8.5f * s) }, c.card, style = androidx.compose.ui.graphics.drawscope.Stroke(2.4f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(n.title, color = Look.ink.copy(alpha = if (dn) 0.55f else 1f), fontSize = if (i == 0 && !dn) 18.5.sp else 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!dn) Text(n.why, color = Look.soft, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Text(if (dn) "Done" else n.time, color = if (n.late && !dn) Look.accText else Look.soft, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            if (d != null) { val p = d.present.sumOf { it.present }; val a = d.present.sumOf { it.total }; val later = laterRows(d)
                Text(listOfNotNull(if (a > 0) "$p of $a people are in." else null, if (later.isEmpty()) "Nothing else is planned today." else "Next: " + later.first().title + (later.first().timeText().takeIf { it.isNotEmpty() && it != "12:00 AM" }?.let { ", $it" } ?: "") + ".").joinToString(" "),
                    Modifier.padding(16.dp, 14.dp, 0.dp, 20.dp), color = Look.soft, fontSize = 14.5.sp) }
        }
        if (sel != null) {
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
            AnimatedContent(sel, Modifier.width(360.dp).fillMaxHeight(), contentKey = { it.id }, transitionSpec = { (fadeIn(tween(if (Look.calm) 1 else 300)) + slideInHorizontally(tween(if (Look.calm) 1 else 420)) { 60 }) togetherWith fadeOut(tween(90)) }) { n ->
                Column(Modifier.fillMaxSize().padding(26.dp)) {
                    Text(n.title, color = Look.ink, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp)
                    Text(n.why, Modifier.padding(top = 12.dp, bottom = 18.dp), color = Look.soft, fontSize = 15.5.sp, lineHeight = 22.sp)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                    listOfNotNull(n.item?.module?.let { "From" to it }, n.item?.company?.takeIf { it.isNotEmpty() }?.let { "Company" to it }, n.amount?.let { "Amount" to inr(it) }, n.item?.let { "Asked on" to day(it.since) }, "When" to n.time).forEach { (a, b) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 13.dp)) { Text(a, Modifier.weight(1f), color = Look.soft, fontSize = 15.sp); Text(b, color = Look.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End) }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line)) }
                    Spacer(Modifier.weight(1f))
                    if (n.item?.reject != null) SoftBtn(n.item!!.rejectTitle, Modifier.fillMaxWidth().padding(bottom = 10.dp)) { rejecting = n }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn(n.act, Modifier.weight(1f)) { if (n.quick) done += n; doNeed(n) }; if (n.quick && n.go != null) SoftBtn("Open") { pcGo(n.go!!) } }
                }
            }
        }
    }
    rejecting?.let { n -> var why by remember(n.id) { mutableStateOf("") }
        Sheet(n.item!!.rejectTitle + " — " + n.title, { rejecting = null }, 520) { Field(why, { why = it }, "Why? (optional)", Modifier.fillMaxWidth(), label = "Reason")
            ButtonBar { SoftBtn("Cancel") { rejecting = null }; Btn("Send", color = Look.red) { val r = why.trim(); rejecting = null; done += n; bg { n.item!!.reject?.invoke(r) } } } } }
}

// ───────────────────────── In Settings ─────────────────────────

/** The three free looks with a small moving picture of each. */
@Composable
fun FreeDesignCards() {
    val clock = loomClock()
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Designs.free.forEachIndexed { i, (id, name) ->
            val on = Look.design == id; val night = Look.themeId == id + "night"; val d = Designs.of(if (night) id + "night" else id)!!
            GlassCard(Modifier.weight(1f).enter(60 + i * 60)) {
                Column(Modifier.padding(16.dp)) {
                    Canvas(Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(16.dp)).background(d.bg).clickable { Look.setTheme(if (night) id + "night" else id); Toast.show("Theme: $name") }) { designPicture(id, d, clock.floatValue) }
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text(name, Modifier.weight(1f), color = Look.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold); Pill("Free", if (Look.dark) Look.greenText else Look.green) }
                    Text(Designs.about(id), Modifier.padding(top = 4.dp, bottom = 12.dp).heightIn(min = 58.dp), color = Look.soft, fontSize = 13.5.sp, lineHeight = 19.sp)
                    Row { Chip("Day", on && !night) { Look.setTheme(id); Toast.show("Theme: $name") }; Chip("Night", night) { Look.setTheme(id + "night"); Toast.show("Theme: $name") } }
                }
            }
        }
    }
}
