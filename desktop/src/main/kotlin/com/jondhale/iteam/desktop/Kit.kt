package com.jondhale.iteam.desktop

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
    val bgc by animateColorAsState(if (selected) Look.acc else Look.accTint, tween(250))
    Box(Modifier.padding(end = 6.dp).springy(src).clip(RoundedCornerShape(50)).background(bgc).clickable(src, null) { onClick() }
        .padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (selected) Color.White else Look.accText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

@Composable
fun Pill(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/** The main button: filled with the accent colour. */
@Composable
fun Btn(text: String, modifier: Modifier = Modifier, color: Color = Look.acc, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(if (Look.themeId == "fluent") 6.dp else 50.dp)
    Box(modifier.springy(src).clip(shape).background(if (enabled) color else Look.soft.copy(alpha = 0.35f))
        .clickable(src, null, enabled = enabled) { onClick() }.padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }
}

/** A quieter button: tinted with the accent colour. */
@Composable
fun SoftBtn(text: String, modifier: Modifier = Modifier, color: Color = Look.accText, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(if (Look.themeId == "fluent") 6.dp else 50.dp)
    Box(modifier.springy(src).clip(shape).background(color.copy(alpha = if (Look.dark) 0.20f else 0.11f))
        .clickable(src, null, enabled = enabled) { onClick() }.padding(horizontal = 16.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (enabled) color else Look.soft, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
fun Avatar(name: String, size: Int = 42, selected: Boolean = false) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(if (selected) Color.White else Look.accTint), contentAlignment = Alignment.Center) {
        Text(initials(name), color = if (selected) Look.acc else Look.accText, fontWeight = FontWeight.Bold, fontSize = (size * 0.34f).sp)
    }
}

/** A text box in the current theme. */
@Composable
fun Field(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, singleLine: Boolean = true, minHeight: Int = 40) {
    val t = Look.t
    val shape = RoundedCornerShape(if (Look.themeId == "fluent") 4.dp else 12.dp)
    Box(modifier.heightIn(min = minHeight.dp).clip(shape).background(t.field).border(1.dp, t.fieldLine, shape).padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) Text(placeholder, color = Look.soft, fontSize = 14.sp)
        BasicTextField(value, onChange, singleLine = singleLine, textStyle = TextStyle(color = Look.ink, fontSize = 14.sp), cursorBrush = SolidColor(Look.acc), modifier = Modifier.fillMaxWidth())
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
    FlowRow(verticalArrangement = Arrangement.spacedBy(6.dp)) { options.forEach { (v, l) -> Chip(l, v == selected) { onPick(v) } } }
}

/** Buttons at the foot of a sheet: they wrap instead of squeezing ("Sav"). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ButtonBar(content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/**
 * A dialog as its own window with a real title and size: it scrolls inside, and its buttons never get cut
 * (18 Dec 2026: the first dialogs opened as tiny "Untitled" windows).
 */
@Composable
fun Sheet(title: String, onClose: () -> Unit, width: Int = 560, content: @Composable ColumnScope.() -> Unit) {
    val state = androidx.compose.ui.window.rememberDialogState(size = androidx.compose.ui.unit.DpSize((width + 16).dp, androidx.compose.ui.unit.Dp.Unspecified))
    androidx.compose.ui.window.DialogWindow(onCloseRequest = onClose, state = state, title = title, resizable = true,
        icon = androidx.compose.ui.res.painterResource("logo.png")) {
        androidx.compose.material3.MaterialTheme(colorScheme = Look.colors) {
            Column(Modifier.fillMaxWidth().heightIn(max = 760.dp).background(if (Look.dark) Color(0xFF1C1C24) else Color.White)
                .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(22.dp)) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Look.ink)
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }
}

val Green get() = Look.green
val Orange get() = Look.orange
val Red get() = Look.red
val Blue get() = Look.blue
