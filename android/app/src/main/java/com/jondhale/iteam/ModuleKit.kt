package com.jondhale.iteam

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The shared look and motion of the Android modules (9 Dec 2026): one hero header, tiles that count up,
 * rows that slide in and press down, a first-time guide and friendly empty states. Every module that uses
 * StatTile / RowCard / Empty gets the motion; the priority modules also show the hero and the guide.
 * Motion is short (≤ 400 ms) and follows the phone's "remove animations" setting through Compose.
 */

/** 0 → 1 once, when the item first appears (optionally a little later, for a staggered row). */
@Composable
fun appearProgress(delayMs: Int = 0): Float {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) kotlinx.coroutines.delay(delayMs.toLong())
        a.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
    }
    return a.value
}

/** Fade + rise for a value from appearProgress(). */
fun Modifier.appear(p: Float): Modifier = graphicsLayer { alpha = p; translationY = (1f - p) * 28f; scaleX = 0.97f + 0.03f * p; scaleY = 0.97f + 0.03f * p }

/** Gentle press-down for cards. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.6f, stiffness = 600f), label = "press")
    return graphicsLayer { scaleX = s; scaleY = s }
}

/** "12" counts up from 0; "8/13" counts the first number; anything else is shown as it is. */
@Composable
fun countUp(value: String): String {
    val m = remember(value) { Regex("^(\\d{1,6})(/\\d+)?$").find(value.trim()) } ?: return value
    val target = m.groupValues[1].toInt()
    val a = remember { Animatable(0f) }
    LaunchedEffect(target) { a.animateTo(target.toFloat(), tween(650, easing = FastOutSlowInEasing)) }
    return a.value.toInt().toString() + m.groupValues[2]
}

/** The header of a module: colour, icon and one line that says what the module is for. */
@Composable
fun ModuleHero(title: String, tagline: String, colors: List<Color>, icon: ImageVector) {
    val p = appearProgress()
    val t = rememberInfiniteTransition(label = "hero")
    val shift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(6000), RepeatMode.Reverse), label = "shift")
    val pulse by t.animateFloat(1f, 1.07f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val two = if (colors.size >= 2) colors else listOf(Brand, Brand.copy(alpha = 0.7f))
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).appear(p)
        .shadow(10.dp, RoundedCornerShape(28.dp), spotColor = two[0])
        .clip(RoundedCornerShape(28.dp))
        .background(Brush.linearGradient(two, start = Offset(600f * shift, 0f), end = Offset(900f + 600f * shift, 700f)))
        .padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(54.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }.background(Color.White.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(28.dp), tint = Color.White)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(tr(title), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            if (tagline.isNotEmpty()) Text(tr(tagline), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall, lineHeight = 17.sp)
        }
    }
}

/** First-time guide: three plain steps in a compact card. "Got it" closes it; the small ? chip opens it again.
 *  Once the module has records of its own the guide starts closed (the person's work comes first), unless they opened it. */
@Composable
fun GuideCard(app: AppState, key: String, steps: List<String>, hasData: Boolean = false) {
    if (steps.isEmpty()) return
    var open by remember(key, hasData) { mutableStateOf(when (app.store.pref("guide.done.$key", "")) { "1" -> false; "0" -> true; else -> !hasData }) }
    AnimatedVisibility(!open, enter = fadeIn(), exit = fadeOut()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
            Text("? " + tr("How it works"), Modifier.clip(RoundedCornerShape(50)).clickable { open = true; app.store.setPref("guide.done.$key", "0") }
                .padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = Brand)
        }
    }
    AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("👋 " + tr("How it works"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton({ open = false; app.store.setPref("guide.done.$key", "1") }) { Text(tr("Got it"), fontWeight = FontWeight.Bold) }
            }
            steps.forEachIndexed { i, s ->
                val p = appearProgress(100 * (i + 1))
                Row(Modifier.padding(top = if (i == 0) 0.dp else 7.dp, end = 8.dp).appear(p), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(20.dp).background(Brand, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    Spacer(Modifier.width(9.dp))
                    Text(tr(s), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), lineHeight = 17.sp)
                }
            }
        }
    }
}

/** An action with its name written on it (instead of a row of bare icons in the top bar). */
@Composable
fun ActionPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(Modifier.padding(end = 8.dp).pressScale(source).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(interactionSource = source, indication = ripple(), onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = Brand)
        Spacer(Modifier.width(7.dp))
        Text(tr(label), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** A status with its word, in its colour ("Present", "Late") — not a one-letter square. */
@Composable
fun StatusChip(text: String, color: Color) {
    Text(tr(text), Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp),
        color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

/** A friendly empty state instead of one grey line. */
@Composable
fun EmptyCard(text: String) {
    val p = appearProgress(80)
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).appear(p)
        .clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("✨", fontSize = 28.sp)
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Tagline and first-time steps for the priority modules. */
object ModuleGuides {
    val tagline = mapOf(
        "legal" to "Every matter, hearing, fee and paper in one place.",
        "attendance" to "Punch in, leave, roster and salary days for your team.",
        "stock" to "What you have, where it is, and what the site is asking for.",
        "procurement" to "From a request to quotations, order and delivery.",
        "vendors" to "Your suppliers, their bills and what you owe them.",
        "finance" to "Money in, money out, and what is still due.",
    )
    val steps = mapOf(
        "legal" to listOf("Tap “New matter” and enter the case name, court and client.", "Open the matter to add hearings, fees, papers and notes.", "Next dates appear on top, and iTeam reminds you before each hearing."),
        "attendance" to listOf("Tap “New company”, then add your people.", "Set the punch rules: QR, selfie and office location.", "People punch from their phone; you see who is in, late or on leave, and approve requests."),
        "stock" to listOf("Create a store or site, then add your items.", "Record stock coming in and going out; low items are marked.", "Site staff raise a requirement; it moves from approval to purchase to delivery."),
        "procurement" to listOf("Create a requisition for what you need to buy.", "Add the quotations you receive; compare them and select one.", "Add the purchase order and mark the delivery when it arrives."),
        "vendors" to listOf("Add a supplier with phone and what they supply.", "Open the supplier to add bills, payments and documents.", "The top shows what you still owe; share a statement as PDF."),
        "finance" to listOf("Choose Personal or a company at the top.", "Tap Income or Expense and enter the amount.", "See totals, dues and approvals; export a report as PDF."),
    )
    /** The first-time guide of a priority module (the top bar or the module's summary card already names the module). */
    @Composable
    fun Top(app: AppState, key: String, title: String, colors: List<Color>, icon: ImageVector, hasData: Boolean = false) {
        GuideCard(app, key, steps[key].orEmpty(), hasData)
    }
}
