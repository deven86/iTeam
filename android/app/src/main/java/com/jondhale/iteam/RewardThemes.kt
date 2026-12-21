package com.jondhale.iteam

import android.content.Intent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Reward themes (design/chat-card-themes.md) — same scenes, unlock counts and reference codes as the iPhone. */
data class RewardTheme(val id: Int, val name: String, val unlockAt: Int, val sky: Long, val parts: List<String>, val tier: ThemeTier? = null, val slug: String? = null) {
    /** Themes past the first 20 are premium. */
    val premium get() = id > 20
}

object Rewards {
    /** Paid themes (PaidThemes.kt) come after the reward themes. */
    val all by lazy { base + PaidThemes.all }
    val base = listOf(
        RewardTheme(1, "Tropical shore", 1, 0xFFE6F1FB, listOf("sun:FAC775", "waves:85B7EB", "sand:FAEEDA", "palm")),
        RewardTheme(2, "Morning meadow", 3, 0xFFEAF3DE, listOf("sun:FAC775", "hills:C0DD97", "grass:97C459", "tree:639922", "birds")),
        RewardTheme(3, "Night lake", 5, 0xFF26215C, listOf("stars", "moon", "mountains:3C3489", "waves:534AB7")),
        RewardTheme(4, "Garden friends", 8, 0xFFEAF3DE, listOf("grass:97C459", "tree:639922", "dog")),
        RewardTheme(5, "Desert dusk", 10, 0xFFF5C4B3, listOf("sun:FAC775", "dunes:EF9F27", "camel")),
        RewardTheme(6, "Ocean sail", 15, 0xFFB5D4F4, listOf("sun:FAEEDA", "birds", "waves:378ADD", "sailboat")),
        RewardTheme(7, "Snowy pines", 20, 0xFFE6F1FB, listOf("mountains:B5D4F4", "sand:FFFFFF", "pines", "snow")),
        RewardTheme(8, "Cherry blossom", 25, 0xFFFBEAF0, listOf("hills:F4C0D1", "tree:ED93B1", "petals")),
        RewardTheme(9, "Cosy cat", 30, 0xFFFAECE7, listOf("sand:F5C4B3", "cat")),
        RewardTheme(10, "Firefly forest", 40, 0xFF04342C, listOf("pines", "grass:085041", "fireflies")),
        RewardTheme(11, "Balloon sky", 50, 0xFFE6F1FB, listOf("sun:FAC775", "hills:C0DD97", "balloons")),
        RewardTheme(12, "Lighthouse", 60, 0xFF3C3489, listOf("stars", "waves:185FA5", "lighthouse")),
        RewardTheme(13, "Rainy day", 70, 0xFFD3D1C7, listOf("hills:B4B2A9", "rain")),
        RewardTheme(14, "Autumn leaves", 80, 0xFFFAEEDA, listOf("hills:FAC775", "tree:BA7517", "leaves")),
        RewardTheme(15, "Koi pond", 90, 0xFF9FE1CB, listOf("waves:5DCAA5", "fish")),
        RewardTheme(16, "Mountain sunrise", 100, 0xFFFAC775, listOf("sun:F0997B", "mountains:993C1D", "birds")),
        RewardTheme(17, "Starry rocket", 125, 0xFF042C53, listOf("stars", "moon", "rocket")),
        RewardTheme(18, "Under the sea", 150, 0xFF185FA5, listOf("bubbles", "fish", "sand:FAC775")),
        RewardTheme(19, "Northern lights", 175, 0xFF04342C, listOf("stars", "aurora", "mountains:2C2C2A")),
        RewardTheme(20, "Golden palace", 200, 0xFFFAC775, listOf("sun:FAEEDA", "domes", "birds", "sand:EF9F27")),
        RewardTheme(21, "Flying hearts", 300, 0xFFFBEAF0, listOf("hearts")),
        RewardTheme(22, "Rainbow", 350, 0xFFE6F4FF, listOf("rainbow")),
        RewardTheme(23, "Unicorn", 400, 0xFFF6E2F6, listOf("unicorn")),
        RewardTheme(24, "Dinosaurs", 450, 0xFFEDF7E0, listOf("dino")),
        RewardTheme(25, "Tiger", 500, 0xFFFFEBC6, listOf("tiger")),
        RewardTheme(26, "Elephant", 550, 0xFFEDEDEA, listOf("elephant")),
        RewardTheme(27, "Tiranga", 600, 0xFFF2F8FF, listOf("tiranga")),
        // Shown automatically on the person's birthday (free); can't be picked.
        RewardTheme(28, "Happy birthday", Int.MAX_VALUE, 0xFFFFF4F0, listOf("birthday")),
        // Invite reward (daily "Recommend iTeam" popup): 5 people join with your code.
        RewardTheme(29, "Peacock", 5, 0xFF0E6B6B, listOf("peacock")),
    )
    fun byId(id: Int) = all.firstOrNull { it.id == id }

    /** 6-character code from my iTeam ID — identical to the iPhone's. */
    fun code(user: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(("iteam-ref|$user").toByteArray())
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (0 until 6).joinToString("") { chars[(d[it].toInt() and 0xFF) % chars.length].toString() }
    }

    var referrals by mutableIntStateOf(0)
    var others by mutableStateOf<Map<String, Int>>(emptyMap())
    var birthdays by mutableStateOf<Map<String, String>>(emptyMap())
    const val birthdayID = 28
    /** Theme on someone's card today (their birthday wins). */
    fun themeFor(user: String): Int = if (birthdays[user]?.let { it.isNotEmpty() && it == Birthday.today() } == true) birthdayID else others[user] ?: 0
    private var loadedAt = 0L

    /** 21 Dec 2026: on Android every theme, chat background and Home screen theme is free for a person's first year
     *  (counted from the first time this version runs on the phone). */
    fun freeYear(store: Store): Boolean {
        val now = System.currentTimeMillis()
        var first = store.pref("free.first", "0").toLongOrNull() ?: 0L
        if (first <= 0L) { first = now; store.setPref("free.first", now.toString()) }
        return now < first + 365L * 86_400_000L
    }
    fun freeDaysLeft(store: Store): Int {
        val first = store.pref("free.first", "0").toLongOrNull() ?: System.currentTimeMillis()
        return (((first + 365L * 86_400_000L) - System.currentTimeMillis()) / 86_400_000L).toInt().coerceAtLeast(0)
    }
    /** Owner, family and friends get every theme — and so does everyone in their free first year. */
    fun allUnlocked(store: Store) = freeYear(store) || Chairman.id == store.me || store.me in Chairman.people || (Probe.on && Probe.page.startsWith("wonder"))   // (the emulator check looks at the new theme)
    fun unlocked(store: Store, t: RewardTheme) = when {
        t.id == birthdayID -> false                      // only on your birthday, automatically
        t.tier != null -> PaidThemes.owns(store, t)       // paid theme
        allUnlocked(store) -> true
        ThemesPlan.paid && t.premium -> false            // future paid add-on (off today)
        else -> t.unlockAt <= referrals
    }

    /** Network: call off the main thread. */
    fun refresh(store: Store, cloud: CloudKit) {
        if (System.currentTimeMillis() - loadedAt < 60_000) return
        loadedAt = System.currentTimeMillis()
        runCatching {
            val mine = cloud.query("Referral", org.json.JSONArray().put(cloud.eq("code", code(store.me))), limit = 500)
            referrals = mine.mapNotNull { it.optJSONObject("created")?.optString("userRecordName") }.toSet().size
            store.setPref("rewards.referrals", referrals)
        }
        runCatching {
            val m = mutableMapOf<String, Int>(); val b = mutableMapOf<String, String>()
            cloud.query("Theme", org.json.JSONArray(), limit = 500).forEach { r ->
                val u = r.optJSONObject("created")?.optString("userRecordName") ?: return@forEach
                val v = (r.field("theme") as? Number)?.toInt() ?: 0
                if (v > 0) m[u] = v
                (r.field("bday") as? String)?.takeIf { it.isNotEmpty() }?.let { b[u] = it }
            }
            others = m; birthdays = b
        }
    }

    fun publish(store: Store, cloud: CloudKit, theme: Int) {
        cloud.modify(listOf(cloud.create("Theme", "th-" + store.me, JSONObject().put("theme", cloud.v(theme)).put("bday", cloud.v(Birthday.monthDay(store))), "forceReplace")))
    }

    fun useCode(store: Store, cloud: CloudKit, input: String): String? {
        val c = input.trim().uppercase()
        if (c.length != 6) return "Codes have 6 letters and numbers."
        if (c == code(store.me)) return "That's your own code."
        if (store.pref("rewards.usedCode", "").isNotEmpty()) return "You've already used a code."
        return runCatching {
            cloud.modify(listOf(cloud.create("Referral", "ref-" + store.me, JSONObject().put("code", cloud.v(c)), "forceReplace")))
            store.setPref("rewards.usedCode", c); null
        }.getOrElse { "Couldn't save the code. Try again." }
    }
}

private fun hex(s: String) = Color(0xFF000000 or s.toLong(16))

/** The animated scene (Canvas; ~12 fps feel via a slow infinite clock). */
@Composable
fun ThemeScene(theme: RewardTheme, modifier: Modifier = Modifier, animated: Boolean = true) {
    val t = if (animated) {
        val tr = rememberInfiniteTransition(label = "theme")
        tr.animateFloat(0f, 600f, infiniteRepeatable(tween(600_000, easing = LinearEasing)), label = "t").value.toDouble()
    } else 0.0
    Canvas(modifier) { paintTheme(theme, t) }
}

private fun DrawScope.paintTheme(th: RewardTheme, t: Double) {
    val w = size.width.toDouble(); val h = size.height.toDouble()
    val d = density
    fun f(x: Double) = x.toFloat()
    drawRect(Color(th.sky))
    for (part in th.parts) {
        val name = part.substringBefore(':'); val col = part.substringAfter(':', "").takeIf { it.isNotEmpty() }?.let { hex(it) }
        if (name.startsWith("lux")) {
            val s = name.removePrefix("lux"); val scene = SceneSpecs.box[s]
            if (scene != null) paintScene(scene, w, h, t, 0.3) else paintLux(s, w, h, t)
            continue
        }
        if (paintExtra(name, w, h, t, d)) continue
        when (name) {
            "sun" -> drawCircle(col!!, f(h * 0.13), Offset(f(w * 0.62 + h * 0.13), f(h * 0.25)))
            "moon" -> drawCircle(Color(0xFFF1EFE8), f(h * 0.12), Offset(f(w * 0.80 + h * 0.12), f(h * 0.24)))
            "stars" -> for (i in 0 until 9) {
                val x = w * (0.35 + ((i * 37) % 60) / 100.0); val y = h * (0.08 + ((i * 23) % 35) / 100.0)
                val o = 0.35 + 0.65 * (0.5 + 0.5 * sin(t * 2 + i))
                drawCircle(Color.White.copy(alpha = f(o)), 1.1f * d, Offset(f(x), f(y)))
            }
            "waves" -> {
                val base = h * 0.74; val shift = (t * 18 * d) % (40 * d)
                val p = Path().apply {
                    moveTo(0f, f(h)); lineTo(0f, f(base)); var x = -shift
                    while (x < w + 40 * d) { quadraticTo(f(x + 10 * d), f(base - 5 * d), f(x + 20 * d), f(base)); x += 20 * d }
                    lineTo(f(w), f(h)); close()
                }
                drawPath(p, col!!)
            }
            "sand" -> drawRect(col!!, Offset(0f, f(h * 0.86)), Size(f(w), f(h * 0.14)))
            "grass" -> drawRect(col!!, Offset(0f, f(h * 0.80)), Size(f(w), f(h * 0.2)))
            "hills", "dunes" -> {
                val p = Path().apply {
                    moveTo(0f, f(h)); lineTo(0f, f(h * (if (name == "hills") 0.72 else 0.82)))
                    quadraticTo(f(w * 0.3), f(h * (if (name == "hills") 0.52 else 0.6)), f(w * (if (name == "hills") 0.55 else 0.6)), f(h * (if (name == "hills") 0.70 else 0.74)))
                    quadraticTo(f(w * 0.8), f(h * 0.85), f(w), f(h * (if (name == "hills") 0.66 else 0.70))); lineTo(f(w), f(h)); close()
                }
                drawPath(p, col!!)
            }
            "mountains" -> drawPath(Path().apply {
                moveTo(0f, f(h)); lineTo(0f, f(h * 0.74)); lineTo(f(w * 0.16), f(h * 0.52)); lineTo(f(w * 0.30), f(h * 0.68)); lineTo(f(w * 0.45), f(h * 0.46))
                lineTo(f(w * 0.58), f(h * 0.64)); lineTo(f(w * 0.74), f(h * 0.40)); lineTo(f(w), f(h * 0.70)); lineTo(f(w), f(h)); close()
            }, col!!)
            "palm" -> {
                val sway = sin(t * 1.6) * 3 * d
                drawPath(Path().apply { moveTo(f(w * 0.86), f(h * 0.88)); quadraticTo(f(w * 0.82), f(h * 0.6), f(w * 0.88 + sway), f(h * 0.32)) },
                    Color(0xFF854F0B), style = Stroke(3 * d))
                val tx = w * 0.88 + sway; val ty = h * 0.32
                listOf(-16.0 to 6.0, 16.0 to 6.0, -12.0 to -8.0, 12.0 to -8.0, 0.0 to -12.0).forEach { (dx, dy) ->
                    drawPath(Path().apply { moveTo(f(tx), f(ty)); quadraticTo(f(tx + dx * 0.5 * d), f(ty + (dy - 6) * d), f(tx + (dx * d) + sway), f(ty + (dy + 4) * d)) },
                        Color(0xFF3B6D11), style = Stroke(4 * d, cap = StrokeCap.Round))
                }
            }
            "tree" -> {
                val sway = sin(t * 1.2) * 2 * d
                drawRect(Color(0xFF854F0B), Offset(f(w * 0.88), f(h * 0.48)), Size(4 * d, f(h * 0.34)))
                drawOval(col!!, Offset(f(w * 0.88 - 13 * d + sway), f(h * 0.22)), Size(30 * d, 28 * d))
            }
            "pines" -> listOf(0.62, 0.74, 0.86, 0.95).forEachIndexed { i, x ->
                val ph = h * (0.42 + (i % 2) * 0.1)
                drawPath(Path().apply { moveTo(f(w * x), f(h * 0.86 - ph)); lineTo(f(w * x - 10 * d), f(h * 0.86)); lineTo(f(w * x + 10 * d), f(h * 0.86)); close() }, Color(0xFF27500A))
            }
            "dog" -> {
                val walk = sin(t * 0.7) * 14 * d; val bob = abs(sin(t * 4)) * 3 * d
                val bx = w * 0.70 + walk; val by = h * 0.72 - bob
                drawOval(Color(0xFFFAC775), Offset(f(bx), f(by)), Size(22 * d, 13 * d))
                drawOval(Color(0xFFFAC775), Offset(f(bx - 8 * d), f(by - 7 * d)), Size(13 * d, 13 * d))
                drawOval(Color(0xFFBA7517), Offset(f(bx - 9 * d), f(by - 9 * d)), Size(5 * d, 8 * d))
                drawCircle(Color(0xFF412402), 1f * d, Offset(f(bx - 4 * d), f(by - 2 * d)))
                drawCircle(Color(0xFFE24B4A), 4 * d, Offset(f(bx - 20 * d + walk * 0.4), f(h * 0.78 - abs(sin(t * 3)) * 10 * d + 4 * d)))
            }
            "cat" -> {
                val tail = sin(t * 2) * 6 * d; val cx = w * 0.78; val cy = h * 0.66; val g = Color(0xFF888780)
                drawOval(g, Offset(f(cx), f(cy)), Size(24 * d, 16 * d)); drawOval(g, Offset(f(cx - 8 * d), f(cy - 8 * d)), Size(14 * d, 14 * d))
                drawPath(Path().apply { moveTo(f(cx - 7 * d), f(cy - 4 * d)); lineTo(f(cx - 6 * d), f(cy - 12 * d)); lineTo(f(cx - 2 * d), f(cy - 7 * d)); close()
                    moveTo(f(cx + 1 * d), f(cy - 7 * d)); lineTo(f(cx + 4 * d), f(cy - 12 * d)); lineTo(f(cx + 5 * d), f(cy - 3 * d)); close() }, g)
                drawPath(Path().apply { moveTo(f(cx + 24 * d), f(cy + 8 * d)); quadraticTo(f(cx + 36 * d), f(cy + 8 * d), f(cx + 34 * d), f(cy - 4 * d + tail)) }, g, style = Stroke(3 * d, cap = StrokeCap.Round))
                drawCircle(Color(0xFFD4537E), 5 * d, Offset(f(cx - 21 * d), f(cy + 11 * d + sin(t * 2.5) * 2 * d)))
            }
            "camel" -> {
                val x = w * 0.70 - (t * 4 * d) % (w * 0.3); val y = h * 0.70
                drawPath(Path().apply {
                    moveTo(f(x), f(y)); quadraticTo(f(x + 2 * d), f(y - 12 * d), f(x + 10 * d), f(y - 10 * d)); quadraticTo(f(x + 15 * d), f(y - 16 * d), f(x + 20 * d), f(y - 6 * d))
                    lineTo(f(x + 22 * d), f(y)); moveTo(f(x + 4 * d), f(y)); lineTo(f(x + 4 * d), f(y + 9 * d)); moveTo(f(x + 18 * d), f(y)); lineTo(f(x + 18 * d), f(y + 9 * d))
                    moveTo(f(x + 22 * d), f(y)); lineTo(f(x + 27 * d), f(y - 9 * d))
                }, Color(0xFF4A1B0C), style = Stroke(2.5f * d, cap = StrokeCap.Round))
            }
            "sailboat" -> {
                val bob = sin(t * 2) * 2 * d; val x = w * 0.76; val y = h * 0.70 + bob
                drawPath(Path().apply { moveTo(f(x - 12 * d), f(y)); lineTo(f(x + 12 * d), f(y)); lineTo(f(x + 8 * d), f(y + 5 * d)); lineTo(f(x - 8 * d), f(y + 5 * d)); close() }, Color(0xFF712B13))
                drawPath(Path().apply { moveTo(f(x), f(y - 2 * d)); lineTo(f(x), f(y - 22 * d)); lineTo(f(x + 11 * d), f(y - 4 * d)); close() }, Color.White)
            }
            "birds" -> for (i in 0 until 3) {
                val x = (w * 0.4 + i * 14 * d + t * 8 * d) % (w * 0.6) + w * 0.4; val y = h * (0.18 + i * 0.05) + sin(t * 3 + i) * 2 * d
                drawPath(Path().apply { moveTo(f(x - 4 * d), f(y)); quadraticTo(f(x - 2 * d), f(y - 3 * d), f(x), f(y)); quadraticTo(f(x + 2 * d), f(y - 3 * d), f(x + 4 * d), f(y)) },
                    Color(0xB32C2C2A), style = Stroke(1.2f * d))
            }
            "snow", "petals", "leaves", "fireflies", "bubbles", "rain" -> {
                for (i in 0 until 14) {
                    val seed = i * 37.7; val x = w * (0.35 + (seed % 65) / 100); val speed = (6 + (i % 4) * 3) * d
                    var y = (t * speed + seed * 3 * d) % h; if (name == "bubbles") y = h - y
                    val drift = sin(t + seed) * 4 * d
                    when (name) {
                        "snow" -> drawCircle(Color.White, 1.5f * d, Offset(f(x + drift), f(y)))
                        "petals" -> drawOval(Color(0xFFED93B1), Offset(f(x + drift), f(y)), Size(5 * d, 3 * d))
                        "leaves" -> drawOval(if (i % 2 == 0) Color(0xFFD85A30) else Color(0xFFBA7517), Offset(f(x + drift), f(y)), Size(5 * d, 3 * d))
                        "fireflies" -> drawCircle(Color(0xFFFAC775).copy(alpha = f(0.3 + 0.7 * (0.5 + 0.5 * sin(t * 3 + seed)))), 1.5f * d,
                            Offset(f(x + drift * 2), f(h * 0.3 + (seed % 40) / 100 * h + sin(t + seed) * 4 * d)))
                        "bubbles" -> drawCircle(Color.White.copy(alpha = 0.7f), 2.5f * d, Offset(f(x + drift), f(y)), style = Stroke(1f * d))
                        else -> drawLine(Color(0x99378ADD), Offset(f(x), f(y)), Offset(f(x - 2 * d), f(y + 7 * d)), 1.2f * d)
                    }
                }
                if (name == "rain") { drawOval(Color(0xFFB4B2A9), Offset(f(w * 0.66), f(h * 0.06)), Size(44 * d, 18 * d)); drawOval(Color(0xFFB4B2A9), Offset(f(w * 0.74), f(h * 0.02)), Size(34 * d, 18 * d)) }
            }
            "balloons" -> listOf(0xFFE24B4A, 0xFFFAC775, 0xFF7F77DD).forEachIndexed { i, c ->
                val x = w * (0.58 + i * 0.14); val y = h * (0.20 + (i % 2) * 0.12) + sin(t * 1.5 + i) * 4 * d
                drawOval(Color(c), Offset(f(x), f(y)), Size(13 * d, 16 * d)); drawRect(Color(0xFF854F0B), Offset(f(x + 4 * d), f(y + 18 * d)), Size(5 * d, 4 * d))
            }
            "lighthouse" -> {
                val x = w * 0.84
                drawRect(Color.White, Offset(f(x), f(h * 0.38)), Size(9 * d, f(h * 0.38)))
                drawRect(Color(0xFFE24B4A), Offset(f(x), f(h * 0.50)), Size(9 * d, 4 * d))
                drawRect(Color(0xFFFAC775), Offset(f(x - d), f(h * 0.32)), Size(11 * d, 6 * d))
                val a = sin(t * 1.2) * 0.5
                drawPath(Path().apply { moveTo(f(x + 4 * d), f(h * 0.35)); lineTo(f(x - 60 * d), f(h * (0.22 + a * 0.2))); lineTo(f(x - 60 * d), f(h * (0.42 + a * 0.2))); close() }, Color(0x40FAC775))
            }
            "fish" -> for (i in 0 until 3) {
                val x = w - ((t * (10 + i * 4) * d + i * 50 * d) % (w * 0.7)); val y = h * (0.45 + i * 0.12) + sin(t * 2 + i) * 2 * d
                val c = if (i == 1) Color(0xFFF0997B) else Color(0xFFEF9F27)
                drawOval(c, Offset(f(x), f(y)), Size(12 * d, 6 * d))
                drawPath(Path().apply { moveTo(f(x + 11 * d), f(y + 3 * d)); lineTo(f(x + 16 * d), f(y)); lineTo(f(x + 16 * d), f(y + 6 * d)); close() }, c)
            }
            "rocket" -> {
                val x = w * 0.80; val y = h * 0.42 + sin(t * 2) * 4 * d
                drawPath(Path().apply { moveTo(f(x), f(y - 14 * d)); quadraticTo(f(x + 7 * d), f(y - 6 * d), f(x + 6 * d), f(y + 6 * d)); lineTo(f(x - 6 * d), f(y + 6 * d)); quadraticTo(f(x - 7 * d), f(y - 6 * d), f(x), f(y - 14 * d)) }, Color.White)
                drawCircle(Color(0xFF378ADD), 2.5f * d, Offset(f(x), f(y - 3.5 * d)))
                drawOval(Color(0xFFEF9F27), Offset(f(x - 3 * d), f(y + 6 * d)), Size(6 * d, f(6 * d + abs(sin(t * 8)) * 5 * d)))
            }
            "aurora" -> for (i in 0 until 3) {
                // Soft curtains across the whole sky: wide glow, body, bright edge.
                val col = listOf(0xFF97C459, 0xFF5DCAA5, 0xFF7F77DD)[i]
                val base = h * (0.20 + i * 0.10)
                val p = Path().apply { var x = 0.0; moveTo(0f, f(base + sin(t * 0.8 + i) * 6 * d))
                    while (x <= w) { x += 5 * d; lineTo(f(x), f(base + sin(x / (22 * d) + t * 0.8 + i) * 7 * d + sin(x / (9 * d) + t * 1.3) * 2 * d)) } }
                drawPath(p, Color(col).copy(alpha = 0.18f), style = Stroke(18 * d))
                drawPath(p, Color(col).copy(alpha = 0.55f), style = Stroke(6 * d))
                drawPath(p, Color(0xFFE1F5EE).copy(alpha = 0.5f), style = Stroke(1.2f * d))
            }
            "hearts" -> {
                val cols = listOf(0xFFE24B4A, 0xFFED93B1, 0xFFD4537E, 0xFFF4C0D1)
                for (i in 0 until 9) {
                    val seed = i * 1.7
                    val speed = 0.10 + (i % 3) * 0.035
                    val prog = ((t * speed + seed / 9) % 1.0 + 1.0) % 1.0
                    val y = h * (1.05 - prog * 1.15)
                    val x = w * (0.30 + ((i * 29) % 66) / 100.0) + sin(t * 1.6 + seed) * 6 * d
                    val r = (4.0 + (i % 3) * 2) * d
                    val o = if (prog < 0.8) 0.95 else ((1 - prog) * 4.75).coerceAtLeast(0.0)
                    drawPath(heartPath(x, y, r), Color(cols[i % cols.size]).copy(alpha = o.toFloat()))
                }
            }
            "domes" -> {
                val base = h * 0.86
                listOf(0.66 to 14.0, 0.80 to 20.0, 0.93 to 12.0).forEach { (x, r0) ->
                    val r = r0 * d
                    drawRect(Color.White, Offset(f(w * x - r), f(base - r * 1.4)), Size(f(r * 2), f(r * 1.4)))
                    drawOval(Color(0xFF378ADD), Offset(f(w * x - r), f(base - r * 2.4)), Size(f(r * 2), f(r * 2)))
                }
            }
        }
    }
}

/** A heart centred at (x, y), about 2r wide. */
private fun heartPath(x: Double, y: Double, r: Double) = Path().apply {
    val f = { v: Double -> v.toFloat() }
    moveTo(f(x), f(y + r))
    cubicTo(f(x - r * 0.6), f(y + r * 0.6), f(x - r), f(y + r * 0.2), f(x - r), f(y - r * 0.3))
    cubicTo(f(x - r), f(y - r * 0.95), f(x), f(y - r * 0.95), f(x), f(y - r * 0.4))
    cubicTo(f(x), f(y - r * 0.95), f(x + r), f(y - r * 0.95), f(x + r), f(y - r * 0.3))
    cubicTo(f(x + r), f(y + r * 0.2), f(x + r * 0.6), f(y + r * 0.6), f(x), f(y + r))
    close()
}

/** Gold "Reward" pill shown next to badges. */
@Composable
fun RewardPill(onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(Color(0xFFFAEEDA), Color(0xFFFAC775))))
        .border(0.5.dp, Color(0x80EF9F27), RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.CardGiftcard, null, Modifier.size(13.dp), tint = Color(0xFF633806)); Spacer(Modifier.width(4.dp))
        Text(tr("Reward"), style = MaterialTheme.typography.labelSmall, color = Color(0xFF633806), fontWeight = FontWeight.SemiBold)
    }
}

/** Their theme behind the right side of a chat card, fading in. */
@Composable
fun ThemeCardBackdrop(themeId: Int, modifier: Modifier = Modifier) {
    val th = Rewards.byId(themeId) ?: return
    Box(modifier) {
        ThemeScene(th, Modifier.fillMaxHeight().width(210.dp).align(Alignment.CenterEnd))
        Box(Modifier.fillMaxHeight().width(210.dp).align(Alignment.CenterEnd)
            .background(Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.surfaceContainer, Color.Transparent), endX = 260f)))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RewardsScreen(app: AppState, onBack: () -> Unit) {
    val store = app.store
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableIntStateOf(store.pref("rewards.theme", "0").toIntOrNull() ?: 0) }
    var codeIn by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var buyInfo by remember { mutableStateOf<RewardTheme?>(null) }
    buyInfo?.let { th ->
        AlertDialog({ buyInfo = null }, confirmButton = { TextButton({ buyInfo = null }) { Text(tr("OK")) } },
            title = { Text("${th.name} · ${th.tier?.price ?: ""}") },
            text = { Text(tr("Buying themes on Android comes with the Google Play version of iTeam, very soon. On iPhone you can buy it now.")) })
    }
    LaunchedEffect(Unit) {
        Rewards.referrals = store.pref("rewards.referrals", "0").toIntOrNull() ?: 0
        withContext(Dispatchers.IO) { Rewards.refresh(store, app.sync.cloudKit) }
    }
    val all = Rewards.allUnlocked(store)
    val next = if (all) null else Rewards.base.firstOrNull { it.unlockAt > Rewards.referrals && it.id != Rewards.birthdayID }
    val code = Rewards.code(store.me)
    Scaffold(topBar = { TopAppBar(title = { Text(tr("Rewards")) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) }) { pad ->
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(2) }) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.padding(14.dp)) {
                        ThemeScene(next ?: Rewards.byId(chosen.coerceAtLeast(1))!!, Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(18.dp)))
                        Spacer(Modifier.height(10.dp))
                        if (next != null) {
                            Text("Next: ${next.name}", style = MaterialTheme.typography.titleLarge)
                            val left = next.unlockAt - Rewards.referrals
                            Text("$left more ${if (left == 1) "person" else "people"} joining with your code unlocks it.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LinearProgressIndicator({ (Rewards.referrals.toFloat() / next.unlockAt).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 8.dp), color = Color(0xFFEF9F27))
                        } else {
                            Text(tr("Every theme is yours"), style = MaterialTheme.typography.titleLarge)
                            Text(if (all) "Free in your first year: all ${Rewards.base.size} themes (${Rewards.freeDaysLeft(store)} days left)." else "You've unlocked all ${Rewards.base.size} — thank you!", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(tr("Each person who joins also counts as a completed task for your badge."), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            item(span = { GridItemSpan(2) }) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(tr("Your reference code"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(code, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace)
                            }
                            Text("${Rewards.referrals} joined", color = Color(0xFF854F0B), fontWeight = FontWeight.SemiBold)
                        }
                        Button({
                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                                "Join me on iTeam — free, private chat and team work on iPhone and Android: https://iteamchat.in/get.html\n\nUse my reference code $code when you sign up (Settings → Rewards)."), "Share iTeam"))
                        }, Modifier.fillMaxWidth().padding(top = 10.dp)) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text(tr("Share iTeam and get rewards")) }
                    }
                }
            }
            item(span = { GridItemSpan(2) }) { Text(tr(if (PaidThemes.selling || all) "Premium themes" else "Premium themes · Coming soon"), style = MaterialTheme.typography.titleLarge) }
            item(span = { GridItemSpan(2) }) { Text(tr(if (PaidThemes.selling) "Buy once, yours forever. Everyone sees it on your chat card." else if (all) "Free for you in your first year on Android." else "Coming soon — these will be available to buy shortly."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            for (tier in ThemeTier.values()) {
                item(span = { GridItemSpan(2) }) { Text(if (PaidThemes.selling) "${tier.title} · ${tier.price}" else tier.title, fontWeight = FontWeight.Bold, color = if (tier.luxury) Color(0xFFC99A3E) else Color(0xFF2EA06E)) }
                items(PaidThemes.all.filter { it.tier == tier }, key = { it.id }) { th ->
                    val owned = PaidThemes.owns(store, th)
                    Column(Modifier.clickable {
                        if (owned) {
                            chosen = if (chosen == th.id) 0 else th.id
                            store.setPref("rewards.theme", chosen.toString())
                            scope.launch(Dispatchers.IO) { runCatching { Rewards.publish(store, app.sync.cloudKit, chosen) } }
                        } else if (PaidThemes.selling) buyInfo = th
                    }) {
                        Box(Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(12.dp))
                            .border(if (tier.luxury) 2.dp else 0.dp, if (tier.luxury) Brush.linearGradient(PaidThemes.gold) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)), RoundedCornerShape(12.dp))
                            .border(if (chosen == th.id) 2.5.dp else 0.dp, if (chosen == th.id) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))) {
                            ThemeScene(th, Modifier.fillMaxSize())
                            Row(Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(50))
                                .background(if (tier.luxury) Color(0xFF120E0A) else Color(0xFF2EA06E))
                                .border(if (tier.luxury) 1.dp else 0.dp, if (tier.luxury) Color(0xFFE1B95F) else Color.Transparent, RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 2.dp)) {
                                if (owned) Icon(Icons.Default.Check, null, tint = if (tier.luxury) Color(0xFFFFD778) else Color.White, modifier = Modifier.size(14.dp))
                                else Text(if (PaidThemes.selling) tier.price else tr("Soon"), color = if (tier.luxury) Color(0xFFFFD778) else Color.White, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Text(th.name, style = MaterialTheme.typography.labelLarge, color = if (tier.luxury) Color(0xFFC99A3E) else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 4.dp), maxLines = 1)
                        Text(if (owned) (if (chosen == th.id) "On your card" else "Tap to use") else if (PaidThemes.selling) "Tap to buy · ${tier.title}" else tr("Coming soon"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item(span = { GridItemSpan(2) }) { Text("Reward themes · ${if (all) Rewards.base.size else Rewards.base.count { Rewards.unlocked(store, it) }} of ${Rewards.base.size} unlocked", style = MaterialTheme.typography.titleMedium) }
            items(Rewards.base, key = { it.id }) { th ->
                val open = Rewards.unlocked(store, th)
                Column(Modifier.clickable(enabled = open) {
                    chosen = if (chosen == th.id) 0 else th.id
                    store.setPref("rewards.theme", chosen.toString())
                    scope.launch(Dispatchers.IO) { runCatching { Rewards.publish(store, app.sync.cloudKit, chosen) } }
                }) {
                    Box(Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(12.dp))
                        .border(if (chosen == th.id) 2.5.dp else 0.dp, if (chosen == th.id) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center) {
                        ThemeScene(th, Modifier.fillMaxSize(), animated = open)
                        if (!open) { Box(Modifier.fillMaxSize().background(Color(0x59000000))); Icon(Icons.Default.Lock, null, tint = Color.White) }
                        if (th.premium) Row(Modifier.align(Alignment.TopStart).padding(5.dp).clip(RoundedCornerShape(50)).background(Color(0xFFEF9F27)).padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Star, null, tint = Color.White, modifier = Modifier.size(11.dp))
                            Text(tr(" Premium"), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(th.name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                    Text(if (th.id == Rewards.birthdayID) tr("On your birthday") else if (open) (if (chosen == th.id) "On your card" else "Tap to use") else "${th.unlockAt} ${if (th.unlockAt == 1) "person" else "people"}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item(span = { GridItemSpan(2) }) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(tr("Joined with someone's code?"), style = MaterialTheme.typography.titleMedium)
                        val used = store.pref("rewards.usedCode", "")
                        if (used.isNotEmpty()) Text("You used code $used. Thank you!", color = Color(0xFF22C55E))
                        else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(codeIn, { codeIn = it.uppercase().take(6) }, Modifier.weight(1f), singleLine = true, placeholder = { Text(tr("6-letter code")) })
                                Spacer(Modifier.width(8.dp))
                                Button({ scope.launch { msg = withContext(Dispatchers.IO) { Rewards.useCode(store, app.sync.cloudKit, codeIn) } ?: "Thanks! Your friend gets a reward." } },
                                    enabled = codeIn.length == 6) { Text(tr("Use")) }
                            }
                            msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                        }
                    }
                }
            }
        }
    }
}


/** A person's chosen chat-box theme behind their name, anywhere in the app (lists, headers, tiles). Nothing if they have none. */
@Composable
fun PersonThemed(app: AppState, user: String?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val th = if (user.isNullOrEmpty()) 0 else if (user == app.sync.me) (app.store.pref("rewards.theme", "0").toIntOrNull() ?: 0) else Rewards.themeFor(user)
    Box(modifier) {
        if (th > 0) ThemeCardBackdrop(th, Modifier.matchParentSize())
        content()
    }
}
