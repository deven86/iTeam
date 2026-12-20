package com.jondhale.iteam.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.random.Random

// Fluffy Fight practice on the PC (20 Dec 2026): the phones' fighters and rules (Phase4UI.kt FightArena), played with
// the keyboard (← → move, A punch, S kick, hold D to shield, Space super) or the buttons. Online fights stay on iPhone.

private object FightArt {
    private val cache = HashMap<String, ImageBitmap?>()
    fun get(id: String, pose: String): ImageBitmap? {
        val k = "$id/$pose"
        val img = synchronized(cache) {
            if (cache.containsKey(k)) cache[k] else runCatching {
                FightArt::class.java.getResourceAsStream("/fight/fx_${id}_$pose.webp")?.use { org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }
            }.getOrNull().also { cache[k] = it }
        }
        return img ?: if (pose != "idle") get(id, "idle") else null
    }
}

private class PcFighter(val f: Fighter, var x: Float, var hp: Float = 100f, var pose: String = "idle", var poseUntil: Long = 0, var blocking: Boolean = false, var superCharge: Float = 0f)

@Composable
fun FightPane() {
    var me by remember { mutableStateOf<Fighter?>(null) }
    var cpu by remember { mutableStateOf<Fighter?>(null) }
    var level by remember { mutableIntStateOf(1) }
    val a = me; val b = cpu
    if (a != null && b != null) { FightArenaPc(a, b, level) { me = null; cpu = null }; return }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 22.dp)) {
        Title("Fluffy Fight")
        Text("Practice against the computer. Pick your fighter, then your opponent. Online fights with friends stay on the iPhone.", color = Look.soft, fontSize = 14.sp)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Level", color = Look.soft, fontSize = 13.sp); Spacer(Modifier.width(10.dp))
            Choice(listOf(1 to "Easy", 2 to "Normal", 3 to "Hard"), level) { level = it }
            if (a != null) { Spacer(Modifier.width(16.dp)); SoftBtn("‹ Change my fighter") { me = null } }
        }
        Spacer(Modifier.height(16.dp))
        Text(if (a == null) "Choose your fighter" else "You are ${a.name}. Now choose your opponent.", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints {
            val cols = when { maxWidth > 1400.dp -> 7; maxWidth > 1100.dp -> 6; maxWidth > 800.dp -> 5; else -> 4 }
            Column {
                fighters.chunked(cols).forEach { row ->
                    Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { f ->
                            val pic = remember(f.id) { FightArt.get(f.id, "idle") }
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(f.tint).copy(alpha = if (a?.id == f.id) 0.45f else 0.18f))
                                .androidxClick { if (a == null) me = f else cpu = f }.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (pic != null) Image(pic, f.name, Modifier.size(110.dp)) else Text("🧸", fontSize = 48.sp)
                                Text(f.name, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 2)
                                Text("⚡ ${"%.1f".format(f.speed)}   💪 ${"%.1f".format(f.power)}   🛡 ${"%.1f".format(f.guard)}", color = Look.soft, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1)
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FightArenaPc(meF: Fighter, cpuF: Fighter, level: Int, onBack: () -> Unit) {
    val p1 = remember { PcFighter(meF, 0.25f) }
    val p2 = remember { PcFighter(cpuF, 0.75f) }
    var frame by remember { mutableIntStateOf(0) }
    var msg by remember { mutableStateOf("Fight!") }
    var moveDir by remember { mutableIntStateOf(0) }
    var over by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    fun now() = System.currentTimeMillis()
    fun attack(a: PcFighter, d: PcFighter, kind: String) {
        if (over || now() < a.poseUntil) return
        if (kind == "super" && a.superCharge < 100f) return
        a.pose = kind; a.poseUntil = now() + if (kind == "super") 600 else 320; a.blocking = false
        val reach = if (kind == "kick") 0.22f else 0.17f
        if (abs(a.x - d.x) <= reach || kind == "super") {
            var dmg = when (kind) { "kick" -> 9f; "super" -> 22f; else -> 6f } * a.f.power
            if (d.blocking) dmg *= (0.25f / d.f.guard)
            d.hp = (d.hp - dmg).coerceAtLeast(0f)
            a.superCharge = (a.superCharge + dmg * 2).coerceAtMost(100f)
            d.x = (d.x + (if (d.x > a.x) 0.03f else -0.03f)).coerceIn(0.05f, 0.95f)
            msg = if (d.blocking) "${d.f.shield}!" else when (kind) { "kick" -> "${a.f.kick}!"; "super" -> "✨ SUPER ✨"; else -> "${a.f.punch}!" }
        }
        if (kind == "super") a.superCharge = 0f
        if (d.hp <= 0f) { over = true; msg = if (d === p2) "You win! 🌟" else "${cpuF.name} wins — try again" }
    }
    fun shield(on: Boolean) { if (over) return; p1.blocking = on; p1.pose = if (on) "block" else "idle" }
    fun restart() {
        listOf(p1, p2).forEach { it.hp = 100f; it.superCharge = 0f; it.pose = "idle"; it.poseUntil = 0; it.blocking = false }
        p1.x = 0.25f; p2.x = 0.75f; over = false; msg = "Fight!"; focus.requestFocus()
    }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        while (true) {
            delay(33)
            if (!over) {
                if (moveDir != 0 && now() >= p1.poseUntil) p1.x = (p1.x + moveDir * 0.012f * meF.speed).coerceIn(0.05f, 0.95f)
                // The computer: comes closer, attacks in reach, sometimes shields (the phones' rules).
                val dist = abs(p2.x - p1.x)
                if (now() >= p2.poseUntil) {
                    p2.blocking = p1.pose != "idle" && Random.nextFloat() < 0.15f * level
                    when {
                        dist > 0.18f -> p2.x += (if (p1.x < p2.x) -1 else 1) * 0.008f * cpuF.speed * (0.7f + level * 0.15f)
                        Random.nextFloat() < 0.04f * level -> attack(p2, p1, if (p2.superCharge >= 100f) "super" else if (Random.nextBoolean()) "kick" else "fist")
                    }
                    p2.x = p2.x.coerceIn(0.05f, 0.95f)
                }
                listOf(p1, p2).forEach { if (now() >= it.poseUntil && it.pose != "block") it.pose = if (it.blocking) "block" else "idle" }
            }
            frame++
        }
    }
    val keys = Modifier.focusRequester(focus).focusable().onPreviewKeyEvent { e ->
        val down = e.type == KeyEventType.KeyDown; val up = e.type == KeyEventType.KeyUp
        when (e.key) {
            Key.DirectionLeft -> { if (down) moveDir = -1 else if (up && moveDir == -1) moveDir = 0; true }
            Key.DirectionRight -> { if (down) moveDir = 1 else if (up && moveDir == 1) moveDir = 0; true }
            Key.A, Key.J -> { if (down) attack(p1, p2, "fist"); true }
            Key.S, Key.K -> { if (down) attack(p1, p2, "kick"); true }
            Key.D, Key.L -> { if (down && !p1.blocking) shield(true) else if (up) shield(false); true }
            Key.Spacebar -> { if (down) attack(p1, p2, "super"); true }
            Key.Enter -> { if (down && over) restart(); true }
            Key.Escape -> { if (down) onBack(); true }
            else -> false
        }
    }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF8EC5FC), Color(0xFFE0C3FC)))).then(keys)) {
        if (frame < 0) Text("")
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftBtn("‹ Fighters") { onBack() }; Spacer(Modifier.width(16.dp))
            FightHp(meF.name + " (you)", p1.hp, p1.superCharge, Modifier.weight(1f)); Spacer(Modifier.width(18.dp))
            FightHp(cpuF.name, p2.hp, p2.superCharge, Modifier.weight(1f))
        }
        Text(msg, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Black, fontSize = 30.sp, color = Color.White)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val w = maxWidth; val size = minOf(maxHeight * 0.8f, 260.dp)
            listOf(p1, p2).forEach { s ->
                val pic = FightArt.get(s.f.id, s.pose)
                val facesRight = (s === p1) == (p1.x < p2.x)
                val drawnLeft = if (s.pose == "kick" || s.pose == "fist") s.f.kickFacesLeft else true
                val flip = if (drawnLeft) facesRight else !facesRight
                if (pic != null) Image(pic, s.f.name, Modifier.size(size).offset(x = w * s.x - size / 2, y = maxHeight - size - 10.dp).graphicsLayer { scaleX = if (flip) -1f else 1f })
            }
        }
        if (over) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Btn("Play again") { restart() }; Spacer(Modifier.width(10.dp)); SoftBtn("Other fighters") { onBack() } }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row { FightHold("◀") { moveDir = -it; focus.requestFocus() }; Spacer(Modifier.width(10.dp)); FightHold("▶") { moveDir = it; focus.requestFocus() } }
            Text("Keyboard: ← → move · A punch · S kick · hold D to shield · Space super · Esc back", color = Color(0xFF3A3A5A), fontSize = 12.sp)
            Row {
                FightKey("👊") { attack(p1, p2, "fist"); focus.requestFocus() }
                FightKey("🦶") { attack(p1, p2, "kick"); focus.requestFocus() }
                FightKey("🛡") { shield(!p1.blocking); focus.requestFocus() }
                FightKey(if (p1.superCharge >= 100f) "✨" else "·", p1.superCharge >= 100f) { attack(p1, p2, "super"); focus.requestFocus() }
            }
        }
    }
}

@Composable
private fun FightHp(name: String, hp: Float, sp: Float, modifier: Modifier) = Column(modifier) {
    Text(name, color = Color(0xFF1C1C3A), fontWeight = FontWeight.Bold, fontSize = 14.sp)
    Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.6f))) {
        Box(Modifier.fillMaxWidth((hp / 100f).coerceIn(0f, 1f)).fillMaxHeight().background(Color(0xFF34C759))) }
    Spacer(Modifier.height(3.dp))
    Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.5f))) {
        Box(Modifier.fillMaxWidth((sp / 100f).coerceIn(0f, 1f)).fillMaxHeight().background(Color(0xFFFFCC00))) }
}

@Composable
private fun FightKey(t: String, enabled: Boolean = true, onClick: () -> Unit) =
    Box(Modifier.padding(5.dp).size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = if (enabled) 0.88f else 0.4f)).androidxClick { if (enabled) onClick() },
        contentAlignment = Alignment.Center) { Text(t, fontSize = 28.sp) }

@Composable
private fun FightHold(t: String, onHold: (Int) -> Unit) =
    Box(Modifier.size(66.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.88f)).pointerInput(Unit) { detectTapGestures(onPress = { onHold(1); tryAwaitRelease(); onHold(0) }) },
        contentAlignment = Alignment.Center) { Text(t, fontSize = 28.sp) }
