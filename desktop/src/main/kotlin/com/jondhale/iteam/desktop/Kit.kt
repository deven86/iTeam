package com.jondhale.iteam.desktop

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.Conv
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Small shared pieces for the PC screens, all in the chosen look.

/** Runs [work] off the screen thread, then refreshes every screen. */
fun bg(work: () -> Unit) { Thread { runCatching(work).onFailure { Toast.show(it.message ?: "Something went wrong", ok = false) }; Engine.tick.intValue++ }.start() }

fun day(ms: Long): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))
fun hm(ms: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))
fun inr(v: Double): String {
    val neg = v < 0; val n = kotlin.math.abs(v)
    val whole = n.toLong(); val paise = Math.round((n - whole) * 100)
    val s = whole.toString()
    val grouped = if (s.length <= 3) s else { val last3 = s.takeLast(3); var rest = s.dropLast(3); val parts = mutableListOf<String>()
        while (rest.length > 2) { parts.add(0, rest.takeLast(2)); rest = rest.dropLast(2) }; if (rest.isNotEmpty()) parts.add(0, rest); parts.joinToString(",") + "," + last3 }
    return (if (neg) "−" else "") + "₹" + grouped + if (paise > 0) "." + paise.toString().padStart(2, '0') else ""
}

fun chatTitle(c: Conv): String {
    if (c.title.isNotBlank()) return c.title
    if (c.id.startsWith("s_")) return "Notes to self"
    val other = Engine.sync.peerOf(c.id) ?: return "Chat"
    return Engine.store.name(other)
}
fun initials(name: String) = name.replace("—", "").split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }

/** Messages that slide up at the bottom of the window for a moment ("Marked done", "PDF saved"). */
object Toast {
    val text = mutableStateOf(""); val good = mutableStateOf(true); val n = mutableIntStateOf(0)
    fun show(t: String, ok: Boolean = true) { text.value = t; good.value = ok; n.intValue++ }
}

@Composable
fun ToastHost(modifier: Modifier = Modifier) {
    val t by Toast.text; val ok by Toast.good; val n by Toast.n
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(n) { if (t.isNotEmpty()) { shown = true; delay(2600); shown = false } }
    AnimatedVisibility(shown, modifier, enter = fadeIn() + slideInVertically { it / 2 } + scaleIn(initialScale = 0.96f), exit = fadeOut() + slideOutVertically { it / 2 }) {
        Row(Modifier.clip(RoundedCornerShape(50)).background(if (Look.dark) Color(0xFFF2F2F7) else Color(0xFF1C1C1E)).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (ok) "✓" else "!", color = if (ok) Look.green else Look.red, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(t, color = if (Look.dark) Color(0xFF111111) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** One number with its label (every module opens on these). */
@Composable
fun StatTile(label: String, value: String, color: Color, modifier: Modifier = Modifier, delayMs: Int = 0, onClick: (() -> Unit)? = null) {
    val src = remember { MutableInteractionSource() }
    GlassCard(modifier.enter(delayMs).then(if (onClick != null) Modifier.springy(src).clickable(src, null) { onClick() } else Modifier)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            // Shrinks to fit instead of cutting the number ("₹47,400" in a narrow tile).
            var size by remember(value) { mutableStateOf(26f) }
            Text(value, fontSize = size.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false,
                onTextLayout = { if (it.hasVisualOverflow && size > 13f) size -= 2f })
            Text(label, fontSize = 12.sp, color = Look.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val sk = Look.skin
    val bgc by animateColorAsState(if (sk != null) (if (selected) sk.btn else sk.quiet) else if (selected) Look.acc else Look.accTint, tween(250))
    val shape = RoundedCornerShape(if (sk == null || sk.id == "loom") 50.dp else if (sk.id == "shape") animateDpAsState(if (selected) 12.dp else 22.dp, spring(dampingRatio = 0.45f, stiffness = 500f)).value else sk.btnR.coerceAtMost(20).dp)
    Box(Modifier.padding(end = 8.dp).springy(src).clip(shape).background(bgc).then(if (sk != null && !selected && sk.quietLine != Color.Transparent) Modifier.border(1.dp, sk.quietLine, shape) else Modifier).clickable(src, null) { onClick() }
        .padding(horizontal = 16.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (sk != null) (if (selected) sk.btnInk else sk.quietInk) else if (selected) Color.White else Look.accText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

@Composable
fun Pill(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/** The corners of a button. In Shape they pull in under the pointer and more when pressed. */
@Composable
private fun buttonShape(src: MutableInteractionSource): RoundedCornerShape {
    val sk = Look.skin
    if (sk?.id == "shape") {
        val hover by src.collectIsHoveredAsState(); val press by src.collectIsPressedAsState()
        val r by animateDpAsState(if (press) 9.dp else if (hover) 14.dp else 24.dp, spring(dampingRatio = 0.4f, stiffness = 500f))
        return RoundedCornerShape(r.coerceAtLeast(0.dp))
    }
    return RoundedCornerShape(if (Look.themeId == "fluent") 6.dp else (sk?.btnR ?: 50).dp)
}

/** The main button: filled with the accent colour. */
@Composable
fun Btn(text: String, modifier: Modifier = Modifier, color: Color = Look.acc, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val shape = buttonShape(src)
    val sk = Look.skin; val ownInk = sk != null && color == Look.acc     // each new look has its own main button
    Box(modifier.springy(src).clip(shape).background(if (!enabled) Look.soft.copy(alpha = 0.35f) else if (ownInk) sk!!.btn else color)
        .clickable(src, null, enabled = enabled) { onClick() }.padding(horizontal = 22.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (ownInk) sk!!.btnInk else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, maxLines = 1)
    }
}

/** A quieter button: tinted with the accent colour. */
@Composable
fun SoftBtn(text: String, modifier: Modifier = Modifier, color: Color = Look.accText, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val shape = buttonShape(src)
    val sk = Look.skin; val plain = sk != null && color == Look.accText
    Box(modifier.springy(src).clip(shape).background(if (plain) sk!!.quiet else color.copy(alpha = if (Look.dark) 0.20f else 0.11f)).then(if (plain && sk!!.quietLine != Color.Transparent) Modifier.border(1.5.dp, sk.quietLine, shape) else Modifier)
        .clickable(src, null, enabled = enabled) { onClick() }.padding(horizontal = 18.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (!enabled) Look.soft else if (plain) sk!!.quietInk else color, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
fun Avatar(name: String, size: Int = 42, selected: Boolean = false) {
    // 21 Dec 2026: no picture → a Fluffy cat on a soft colour (the same one for the same name, as on the phones).
    val cat = remember(name) { if (name.isBlank()) null else fluffyCat(com.jondhale.iteam.FluffyCats.pick(name)) }
    val clip: androidx.compose.ui.graphics.Shape = if (Look.design == "shape") remember(name) { CookieShape(name) } else CircleShape
    Box(Modifier.size(size.dp).clip(clip).background(if (cat != null) Color(com.jondhale.iteam.FluffyCats.tint(name)) else if (selected) Color.White else Look.accTint), contentAlignment = Alignment.Center) {
        if (cat != null) androidx.compose.foundation.Image(cat, null, Modifier.fillMaxSize().padding(top = (size * 0.08f).dp), contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter)
        else Text(initials(name), color = if (selected) Look.acc else Look.accText, fontWeight = FontWeight.Bold, fontSize = (size * 0.34f).sp)
    }
}

private val fluffyCats = java.util.concurrent.ConcurrentHashMap<String, androidx.compose.ui.graphics.ImageBitmap>()
/** A Fluffy cat picture from the app's own files (read once). */
private fun fluffyCat(id: String): androidx.compose.ui.graphics.ImageBitmap? = fluffyCats[id] ?: runCatching {
    val bytes = object {}.javaClass.getResourceAsStream("/fluffy/$id.png")!!.use { it.readBytes() }
    org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
}.getOrNull()?.also { fluffyCats[id] = it }

/** A text box in the current theme: roomy, with the accent line when you type in it. With [label] the label sits above it. */
@Composable
fun Field(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, singleLine: Boolean = true, minHeight: Int = 48, label: String? = null) {
    // 19 Dec 2026: inside a form window every box gets its name above it (the hint used to vanish once you typed,
    // so you couldn't tell which box was which) and a little room below. Search boxes keep a plain hint.
    val auto = label == null && LocalInSheet.current && placeholder.isNotBlank() && !placeholder.startsWith("Search") && !placeholder.startsWith("Type")
    FieldBox(value, onChange, if (auto) "" else placeholder, if (auto) modifier.padding(bottom = 10.dp) else modifier, singleLine, minHeight, if (auto) placeholder else label)
}

@Composable
private fun FieldBox(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier, singleLine: Boolean, minHeight: Int, label: String?) {
    val t = Look.t
    val shape = RoundedCornerShape(if (Look.themeId == "fluent") 6.dp else 14.dp)
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val line by animateColorAsState(if (focused) Look.acc else t.fieldLine, tween(200))
    // 19 Dec 2026: every date box gets a calendar and every time box a clock (typing still works too).
    val pick = remember(placeholder, label) { pickKindOf((label ?: "") + " " + placeholder) }
    var picking by remember { mutableStateOf(false) }
    val box = @Composable { m: Modifier ->
        Box(m.heightIn(min = minHeight.dp).clip(shape).background(t.field).border(if (focused) 2.dp else 1.dp, line, shape)
            .padding(start = 16.dp, end = if (pick == 0) 16.dp else 8.dp, top = 13.dp, bottom = 13.dp),
            contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = Look.soft.copy(alpha = 0.75f), fontSize = 15.sp, maxLines = if (singleLine) 1 else 3, overflow = TextOverflow.Ellipsis)
                    BasicTextField(value, onChange, singleLine = singleLine, textStyle = TextStyle(color = Look.ink, fontSize = 15.sp, fontFamily = Look.font), cursorBrush = SolidColor(Look.acc),
                        interactionSource = src, modifier = Modifier.fillMaxWidth())
                }
                if (pick != 0) androidx.compose.material3.Icon(
                    if (pick == 1) Icons.Outlined.CalendarMonth else Icons.Outlined.Schedule,
                    if (pick == 1) "Pick a date" else "Pick a time",
                    Modifier.size(22.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable { picking = true }, tint = Look.accText)
            }
            if (picking) PickerPopup(pick, value, { onChange(it); picking = false }) { picking = false }
        }
    }
    if (label == null) box(modifier)
    else Column(modifier) {
        Text(label, color = if (focused) Look.accText else Look.soft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        box(Modifier.fillMaxWidth())
    }
}

/** True inside a form window (Sheet): boxes there always show their names above them. */
val LocalInSheet = androidx.compose.runtime.staticCompositionLocalOf { false }

/** A labelled dropdown: one tidy box instead of a long row of chips. */
@Composable
fun <T> Pick(label: String, options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(if (Look.themeId == "fluent") 6.dp else 14.dp)
    val src = remember { MutableInteractionSource() }
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(220))
    Column(modifier) {
        if (label.isNotEmpty()) Text(label, color = Look.soft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        Box {
            Row(Modifier.fillMaxWidth().height(48.dp).springy(src).clip(shape).background(Look.t.field).border(1.dp, if (open) Look.acc else Look.t.fieldLine, shape)
                .clickable(src, null) { open = true }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(options.firstOrNull { it.first == selected }?.second ?: "Choose…", Modifier.weight(1f), color = Look.ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("▾", color = Look.accText, fontSize = 14.sp, modifier = Modifier.graphicsLayer { rotationZ = turn })
            }
            androidx.compose.material3.DropdownMenu(open, { open = false }, Modifier.heightIn(max = 420.dp).widthIn(min = 240.dp)) {
                options.forEach { (v, l) -> androidx.compose.material3.DropdownMenuItem(text = {
                    Text(l, fontSize = 15.sp, fontWeight = if (v == selected) FontWeight.Bold else FontWeight.Normal, color = if (v == selected) Look.accText else Look.ink) },
                    onClick = { open = false; onPick(v) }, modifier = Modifier.height(44.dp)) }
            }
        }
    }
}

/** A titled group inside a form, so a long form reads in parts. */
@Composable
fun FormSection(title: String, hint: String = "", content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).enter(60).clip(RoundedCornerShape(18.dp)).background(Look.accTint.copy(alpha = 0.16f)).padding(20.dp)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Look.ink)
        if (hint.isNotEmpty()) Text(hint, fontSize = 12.5.sp, color = Look.soft, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(14.dp))
        content()
    }
}

/** Two (or more) fields side by side with even gaps, wrapping rows with room between them. */
@Composable
fun FieldGrid(labels: List<String>, cols: Int = 2, value: (String) -> String, onChange: (String, String) -> Unit) {
    labels.chunked(cols).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            row.forEach { l -> Field(value(l), { onChange(l, it) }, "", Modifier.weight(1f), label = l) }
            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) = Text(text, modifier, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Look.ink, letterSpacing = (-0.4).sp)

@Composable
fun CardTitle(text: String) = Text(text, fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 15.sp)

/** A label and a value in one row. */
@Composable
fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.width(150.dp), color = Look.soft, fontSize = 13.sp)
        Text(value, Modifier.weight(1f), color = Look.ink, fontSize = 13.sp, overflow = TextOverflow.Ellipsis)
    }
}

/** Picks one of a few options (shown as chips). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    // Wraps onto more lines instead of running off the side (a mouse wheel can't scroll sideways).
    FlowRow(verticalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { (v, l) -> Chip(l, v == selected) { onPick(v) } } }
}

/** Buttons at the foot of a sheet: they wrap instead of squeezing ("Sav"). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ButtonBar(content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/**
 * A dialog as its own window with a real title and size: it scrolls inside, and its buttons never get cut
 * (18 Dec 2026: the first dialogs opened as tiny "Untitled" windows).
 */
@Composable
fun Sheet(title: String, onClose: () -> Unit, width: Int = 560, content: @Composable ColumnScope.() -> Unit) {
    // 19 Dec 2026: dialogs were too small to work in. Now big (most of the screen), with room around every field.
    val screen = remember { java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
    val w = minOf(maxOf(width + 260, 860), (screen.width * 0.9).toInt()).dp
    val h = minOf(980, (screen.height * 0.9).toInt()).dp
    val body: @Composable () -> Unit = {
        androidx.compose.runtime.CompositionLocalProvider(LocalInSheet provides true) {
        androidx.compose.material3.MaterialTheme(colorScheme = Look.colors) {
            val p = remember { Animatable(if (Look.calm) 1f else 0f) }
            LaunchedEffect(Unit) { p.animateTo(1f, tween(420, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.08f))) }
            Column(Modifier.fillMaxSize().background(if (Look.dark) Color(0xFF1C1C24) else Color(0xFFFBFBFE))) {
                Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Look.acc.copy(alpha = 0.14f), Look.acc.copy(alpha = 0.03f)))).padding(horizontal = 32.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).graphicsLayer { alpha = p.value; translationX = (1f - p.value) * -30f }, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Look.ink)
                    SoftBtn("Close") { onClose() }
                }
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(androidx.compose.foundation.rememberScrollState())
                    .graphicsLayer { alpha = p.value; translationY = (1f - p.value) * 40f }.padding(horizontal = 32.dp, vertical = 24.dp)) {
                    content()
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
        }
    }
    // Pictures for checking (shots): a window can't be drawn off screen, so the form is drawn over the page instead.
    if (ShotStart.form != null) androidx.compose.ui.window.Popup(alignment = Alignment.Center) {
        Box(Modifier.size(1040.dp, 860.dp).clip(RoundedCornerShape(16.dp))) { body() } }
    else {
        val state = androidx.compose.ui.window.rememberDialogState(size = androidx.compose.ui.unit.DpSize(w, h))
        androidx.compose.ui.window.DialogWindow(onCloseRequest = onClose, state = state, title = title, resizable = true,
            icon = androidx.compose.ui.res.painterResource("logo.png")) { body() }
    }
}

val Green get() = Look.green
val Orange get() = Look.orange
val Red get() = Look.red
val Blue get() = Look.blue

// ───────────────────────── Date and time pickers (19 Dec 2026) ─────────────────────────

/** 1 = a date box (its name says dd-mm-yyyy), 2 = a time box (24h / hh:mm, or named "Time…"), 0 = neither. */
private fun pickKindOf(hint: String): Int {
    val h = hint.lowercase().trim()
    return when {
        "dd-mm-yyyy" in h || "dd/mm/yyyy" in h -> 1
        "24h" in h || "hh:mm" in h || h.startsWith("time") -> 2
        else -> 0
    }
}

private val dmyUtc get() = java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC"); isLenient = false }
private fun parseDmyUtc(s: String): Long? = runCatching { dmyUtc.parse(s.trim())?.time }.getOrNull()
private fun parseHm(s: String): Pair<Int, Int> = Regex("""(\d{1,2})[:.](\d{2})""").find(s)?.let { it.groupValues[1].toInt().coerceIn(0, 23) to it.groupValues[2].toInt().coerceIn(0, 59) }
    ?: (java.time.LocalTime.now().hour to 0)

/** Opens below its box (or above it when there is no room), always inside the window. */
private object PickerPosition : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize,
                                   layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize): androidx.compose.ui.unit.IntOffset {
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width))
        val below = anchorBounds.bottom + 6
        val y = if (below + popupContentSize.height <= windowSize.height) below else (anchorBounds.top - popupContentSize.height - 6)
        return androidx.compose.ui.unit.IntOffset(x, y.coerceIn(0, maxOf(0, windowSize.height - popupContentSize.height)))
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PickerPopup(kind: Int, value: String, onPick: (String) -> Unit, onClose: () -> Unit) {
    androidx.compose.ui.window.Popup(popupPositionProvider = PickerPosition, onDismissRequest = onClose,
        properties = androidx.compose.ui.window.PopupProperties(focusable = true)) {
        androidx.compose.material3.MaterialTheme(colorScheme = androidx.compose.material3.lightColorScheme(primary = Look.acc, onPrimary = Color.White,
            surface = Color.White, surfaceContainerHigh = Color.White, onSurface = Color(0xFF1C1B1F))) {
            Column(Modifier.shadow(14.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(8.dp)) {
                if (kind == 1) {
                    val st = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = parseDmyUtc(value))
                    androidx.compose.material3.DatePicker(st, Modifier.width(360.dp), title = null, headline = null, showModeToggle = false)
                    androidx.compose.foundation.layout.Row(Modifier.align(Alignment.End)) {
                        androidx.compose.material3.TextButton(onClose) { Text("Cancel") }
                        androidx.compose.material3.TextButton({ st.selectedDateMillis?.let { onPick(dmyUtc.format(java.util.Date(it))) } ?: onClose() }) { Text("OK") }
                    }
                } else {
                    val (h0, m0) = remember { parseHm(value) }
                    val ts = androidx.compose.material3.rememberTimePickerState(h0, m0, is24Hour = true)
                    Box(Modifier.padding(16.dp)) { androidx.compose.material3.TimePicker(ts) }
                    androidx.compose.foundation.layout.Row(Modifier.align(Alignment.End)) {
                        androidx.compose.material3.TextButton(onClose) { Text("Cancel") }
                        androidx.compose.material3.TextButton({ onPick("%02d:%02d".format(ts.hour, ts.minute)) }) { Text("OK") }
                    }
                }
            }
        }
    }
}
