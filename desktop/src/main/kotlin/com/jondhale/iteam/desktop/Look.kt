package com.jondhale.iteam.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.jondhale.iteam.paintScene

/**
 * The look of iTeam on this PC, as approved on the design canvas (18 Dec 2026): a theme, a colour scheme, an app background
 * behind every module, and the chat bubble and chat background styles. Each person's choice is kept on this PC.
 */
object Look {
    /** A quick start with a soft overshoot: things settle into place instead of just appearing. */
    val springOut = CubicBezierEasing(0.22f, 1.25f, 0.36f, 1f)
    data class Theme(val id: String, val name: String, val dark: Boolean, val r: Int, val win: Color, val winLine: Color, val rail: Color, val list: Color,
                     val pane: Color, val card: Color, val cardLine: Color, val line: Color, val ink: Color, val soft: Color, val field: Color,
                     val fieldLine: Color, val railSel: Color, val theirs: Color, val theirsInk: Color)
    data class Accent(val id: String, val name: String, val hex: Color, val light: Color)
    data class Wall(val id: String, val name: String, val base: Color, val c: List<Color>, val baseDark: Color, val cd: List<Color>)

    private fun c(v: Long) = Color(v)
    val themes = listOf(
        Theme("glass", "Liquid Glass", false, 14, Color(1f, 1f, 1f, 0.40f), Color(1f, 1f, 1f, 0.75f), Color(1f, 1f, 1f, 0.38f), Color(1f, 1f, 1f, 0.48f),
            Color(1f, 1f, 1f, 0.24f), Color(1f, 1f, 1f, 0.72f), Color(1f, 1f, 1f, 0.92f), Color(0f, 0f, 0f, 0.07f), c(0xFF1C1C1E), c(0xFF5E5E66),
            Color(0.46f, 0.46f, 0.50f, 0.12f), Color.Transparent, Color(1f, 1f, 1f, 0.92f), Color(1f, 1f, 1f, 0.94f), c(0xFF1C1C1E)),
        Theme("fluent", "Windows 11", false, 8, Color(0.953f, 0.953f, 0.953f, 0.88f), c(0xFFD6D6D6), Color(0.93f, 0.94f, 0.95f, 0.6f), Color(0.976f, 0.976f, 0.976f, 0.9f),
            Color(0.984f, 0.984f, 0.984f, 0.94f), c(0xFFFFFFFF), c(0xFFE5E5E5), c(0xFFE5E5E5), c(0xFF1B1B1B), c(0xFF5D5D5D),
            c(0xFFFFFFFF), c(0xFFD6D6D6), c(0xFFE3E6EA), c(0xFFFFFFFF), c(0xFF1B1B1B)),
        Theme("midnight", "Midnight Glass", true, 14, Color(0.086f, 0.086f, 0.118f, 0.60f), Color(1f, 1f, 1f, 0.10f), Color(1f, 1f, 1f, 0.04f), Color(1f, 1f, 1f, 0.05f),
            Color(0f, 0f, 0f, 0.15f), Color(1f, 1f, 1f, 0.07f), Color(1f, 1f, 1f, 0.09f), Color(1f, 1f, 1f, 0.08f), c(0xFFF2F2F7), c(0xFFA1A1AA),
            Color(1f, 1f, 1f, 0.08f), Color(1f, 1f, 1f, 0.08f), Color(1f, 1f, 1f, 0.12f), Color(1f, 1f, 1f, 0.11f), c(0xFFF2F2F7)),
    )
    /** The four looks of 26 Dec 2026 that bring screens, letters and buttons of their own: Loom (LoomPc.kt, paid) and
     *  Living Glass, Shape and Calm (DesignsPc.kt, free). The rest of the app takes its colours and shapes from here. */
    class Skin(val id: String, val night: Boolean, val theme: Theme, val accent: Accent, val bg: Color, val btn: Color, val btnInk: Color, val quiet: Color, val quietInk: Color, val quietLine: Color,
               val btnR: Int, val mine: Color, val mineInk: Color, val font: String)
    private fun design(theme: String): Skin {
        val d = com.jondhale.iteam.Designs.of(theme)!!; val id = com.jondhale.iteam.Designs.base(theme)
        val r = when (id) { "living" -> 20; "shape" -> 30; else -> 12 }
        val t = Theme(theme, com.jondhale.iteam.Designs.free.first { it.first == id }.second, d.night, r, Color.Transparent, Color.Transparent, Color.Transparent, Color.Transparent, Color.Transparent, d.card,
            if (id == "calm") d.line else if (id == "living") Color.White.copy(alpha = if (d.night) 0.12f else 0.6f) else Color.Transparent, d.line, d.ink, d.soft, d.hi, Color.Transparent, d.card, d.theirs, d.theirsInk)
        return Skin(id, d.night, t, Accent(theme, t.name, d.acc, d.accText), d.bg, d.btn, d.btnInk, d.hi, d.ink, Color.Transparent, if (id == "calm") 12 else 28, d.mine, d.mineInk,
            when (id) { "living" -> "figtree"; "shape" -> "rubik"; else -> "geist" })
    }
    private fun loomSkin(id: String, l: com.jondhale.iteam.LoomColors) = Skin("loom", l.night, Theme(id, "Loom", l.night, 16, Color.Transparent, Color.Transparent, Color.Transparent, Color.Transparent, Color.Transparent,
        l.card, l.line.copy(alpha = 0.6f), l.line, l.ink, l.soft, if (l.night) l.card else c(0xFFEEEFF3), Color.Transparent, l.card, l.card, l.ink),
        Accent("loom", "Loom", c(0xFF2A3FA8), c(0xFF9AACFF)), l.bg, l.ink, l.bg, Color.Transparent, l.ink, l.line, 50, Color.Transparent, l.ink, "anek")
    private val skins: Map<String, Skin> by lazy { listOf("living", "livingnight", "shape", "shapenight", "calm", "calmnight").associateWith { design(it) } +
        mapOf("loom" to loomSkin("loom", com.jondhale.iteam.LoomColors.day), "loomnight" to loomSkin("loomnight", com.jondhale.iteam.LoomColors.dark)) }
    val skin: Skin? get() = skins[themeId]?.takeIf { it.id != "loom" || LoomPass.ok }
    /** "loom", "living", "shape", "calm", or "" for the older themes. */
    val design: String get() = skin?.id ?: ""
    val loom: Boolean get() = design == "loom"
    val loomColors get() = com.jondhale.iteam.LoomColors.of(themeId == "loomnight")
    fun flipNight() = setTheme(if (themeId.endsWith("night")) themeId.removeSuffix("night") else themeId + "night")
    val type: androidx.compose.material3.Typography get() = skin?.let { DesignType.type(it.font) } ?: plainType
    private val plainType = androidx.compose.material3.Typography()
    val font: androidx.compose.ui.text.font.FontFamily? get() = skin?.let { DesignType.family(it.font) }
    val accents = listOf(
        Accent("blue", "Blue", c(0xFF0A7AFF), c(0xFF7DB8FF)), Accent("violet", "Violet", c(0xFF6E56F8), c(0xFFB3A6FF)),
        Accent("teal", "Teal", c(0xFF0B8F8E), c(0xFF6FD6D4)), Accent("green", "Green", c(0xFF1F8F4E), c(0xFF7BD9A0)),
        Accent("orange", "Orange", c(0xFFD9620B), c(0xFFFFB27A)), Accent("pink", "Pink", c(0xFFD63A73), c(0xFFFF9FC2)),
        Accent("graphite", "Graphite", c(0xFF4B5563), c(0xFFC3C8D0)),
    )
    val walls = listOf(
        Wall("aurora", "Aurora", c(0xFFEEF1F7), listOf(c(0xFF9EC5FF), c(0xFFFFC2E0), c(0xFFB8F0DC)), c(0xFF0B0C12), listOf(c(0xFF3A2F8F), c(0xFF0E5B6E), c(0xFF5B2A6E))),
        Wall("sunset", "Sunset", c(0xFFFFF3EC), listOf(c(0xFFFFB38A), c(0xFFFF8FB1), c(0xFFC9A7FF)), c(0xFF120A0E), listOf(c(0xFF6B2A1F), c(0xFF6B1F45), c(0xFF3B2A6E))),
        Wall("ocean", "Ocean", c(0xFFEAF4FA), listOf(c(0xFF7CC6FF), c(0xFF7EE0D6), c(0xFFA6B8FF)), c(0xFF071018), listOf(c(0xFF0B3B66), c(0xFF0B5B5A), c(0xFF26326E))),
        Wall("forest", "Forest", c(0xFFEFF6EF), listOf(c(0xFF9ED8A8), c(0xFFCFE8A0), c(0xFF8FD3C8)), c(0xFF08110C), listOf(c(0xFF1C4D2E), c(0xFF3B4D1C), c(0xFF134D46))),
        Wall("lavender", "Lavender", c(0xFFF4F0FB), listOf(c(0xFFCDB8FF), c(0xFFF5C2E7), c(0xFFB8C8FF)), c(0xFF0E0B16), listOf(c(0xFF3E2A7A), c(0xFF5E2A5A), c(0xFF2A3A7A))),
        Wall("graphite", "Graphite", c(0xFFECEDEF), listOf(c(0xFFC9CCD3), c(0xFFDADCE1), c(0xFFB9BDC6)), c(0xFF0C0D10), listOf(c(0xFF2A2D35), c(0xFF1F2228), c(0xFF33363F))),
        Wall("plain", "Plain", c(0xFFF2F3F6), List(3) { c(0xFFF2F3F6) }, c(0xFF101116), List(3) { c(0xFF101116) }),
    )
    val bubbleStyles = listOf("round" to "Rounded", "soft" to "Soft tint", "classic" to "Classic tail")
    val chatBackgrounds = listOf("clear" to "Clear", "dots" to "Dots", "grid" to "Grid", "tint" to "Glow")

    private fun saved(k: String, def: String) = Pc.setting("look.$k").ifEmpty { def }
    var themeId by mutableStateOf(saved("theme", "glass")); private set
    var accentId by mutableStateOf(saved("accent", "blue")); private set
    var wallId by mutableStateOf(saved("wall", "aurora")); private set
    var bubble by mutableStateOf(saved("bubble", "round")); private set
    var chatBg by mutableStateOf(saved("chatbg", "clear")); private set
    var calm by mutableStateOf(saved("calm", "no") == "yes"); private set
    /** Home screen theme behind the whole app ("" = the colour lights above): a slug from SceneSpecs.walls (Wonders…). Free on the PC. */
    var scene by mutableStateOf(saved("scene", "")); private set
    /** Christmas and New Year theme (Festive.kt): on for everyone until 15 January unless switched off. */
    var festive by mutableStateOf(saved("festive", "yes") == "yes"); private set
    val festiveNow: Boolean get() = festive && com.jondhale.iteam.Festive.active()
    /** What is behind the app now: the festive theme, or the chosen one. */
    val shownScene: String get() = if (festiveNow) com.jondhale.iteam.Festive.SLUG else scene
    /** Chat box theme: "" = the pattern above, "home" = same as the app background, "box:slug" / "wall:slug" = a scene. Free on the PC. */
    var chatScene by mutableStateOf(saved("chatscene", "")); private set

    /** Loads the saved choice once the store is open (the store opens after the data folder is chosen). */
    fun reload() { themeId = saved("theme", "glass"); accentId = saved("accent", "blue"); wallId = saved("wall", "aurora")
        bubble = saved("bubble", "round"); chatBg = saved("chatbg", "clear"); calm = saved("calm", "no") == "yes"
        festive = saved("festive", "yes") == "yes"; scene = saved("scene", ""); chatScene = saved("chatscene", "") }
    private fun keep(k: String, v: String) { Pc.setSetting("look.$k", v) }
    fun setTheme(v: String) { themeId = v; keep("theme", v) }
    fun setAccent(v: String) { accentId = v; keep("accent", v) }
    fun setWall(v: String) { wallId = v; keep("wall", v) }
    fun chooseBubble(v: String) { bubble = v; keep("bubble", v) }
    fun chooseChatBg(v: String) { chatBg = v; keep("chatbg", v) }
    fun chooseScene(v: String) {
        festive = v == com.jondhale.iteam.Festive.SLUG; keep("festive", if (festive) "yes" else "no")
        if (!festive) { scene = v; keep("scene", v) }
    }
    fun chooseChatScene(v: String) { chatScene = v; keep("chatscene", v) }
    fun chooseCalm(v: Boolean) { calm = v; keep("calm", if (v) "yes" else "no") }

    val t: Theme get() = skin?.theme ?: themes.firstOrNull { it.id == themeId } ?: themes[0]
    val a: Accent get() = skin?.accent ?: accents.firstOrNull { it.id == accentId } ?: accents[0]
    val w: Wall get() = walls.firstOrNull { it.id == wallId } ?: walls[0]
    val dark get() = t.dark
    val acc get() = a.hex
    /** The accent as text or an icon: the lighter shade on dark glass, so it stays readable. */
    val accText get() = if (dark) a.light else a.hex
    val accTint get() = acc.copy(alpha = if (dark) 0.22f else 0.12f)
    val ink get() = t.ink
    val soft get() = t.soft
    val line get() = t.line
    val r get() = t.r
    val green = c(0xFF2EB872); val red = c(0xFFE5484D); val orange = c(0xFFD97706); val blue = c(0xFF2563EB)
    val greenText get() = if (dark) c(0xFF6EE7A8) else c(0xFF17804A)
    val redText get() = if (dark) c(0xFFFCA5A5) else c(0xFFC2272D)
    val orangeText get() = if (dark) c(0xFFFDBA74) else c(0xFFB45309)
    val colors get() = if (dark) darkColorScheme(primary = acc, secondary = a.light, surface = if (loom || design == "shape") t.card else if (design == "calm") c(0xFF1C1D21) else if (design == "living") c(0xFF18224A) else c(0xFF1C1C22), onSurface = ink, background = c(0xFF101116))
                       else lightColorScheme(primary = acc, secondary = a.light, surface = Color.White, onSurface = ink)
}

/** Backwards names used by the first screens. */
object Glass {
    val ink get() = Look.ink
    val soft get() = Look.soft
    val accent get() = Look.accText
    val colors get() = Look.colors
}

private fun spec(ms: Int) = tween<Color>(ms, easing = FastOutSlowInEasing)

/** The app background behind everything: soft lights that drift slowly and change colour smoothly with the chosen background. */
@Composable
fun GlassBackground(content: @Composable () -> Unit) {
    Look.skin?.let { sk ->
        if (sk.id == "living") LivingBackground(content)
        else { val bg by animateColorAsState(sk.bg, spec(800)); Box(Modifier.fillMaxSize().background(bg)) { content() } }
        return
    }
    val dark = Look.dark; val w = Look.w
    val base by animateColorAsState(if (dark) w.baseDark else w.base, spec(900))
    val cols = (if (dark) w.cd else w.c).map { animateColorAsState(it, spec(1200)).value }
    val drift = rememberInfiniteTransition()
    val k by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(24_000, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    val move = if (Look.calm) 0f else k
    val alpha = if (w.id == "plain") 0f else if (dark) 0.85f else 0.9f
    Box(Modifier.fillMaxSize().background(base)) {
        if (Look.shownScene.isNotEmpty()) {
            // A home screen theme (Wonders of the World, Mumbai skyline…) behind every module, following the clock.
            if (Look.festiveNow) com.jondhale.iteam.FestiveBackdrop(Modifier.fillMaxSize().clipToBounds(), dark, still = Look.calm)
            else ThemeScene(Look.scene, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(if (dark) Color.Black.copy(alpha = 0.30f) else Color.White.copy(alpha = if (Look.festiveNow && com.jondhale.iteam.Festive.tone() < 0.42) 0.45f else 0.18f)))
        } else listOf(Triple(-160, -220, 0), Triple(760, 360, 1), Triple(480, -280, 2)).forEachIndexed { i, (x, y, _) ->
            val dx = (if (i == 1) -60 else 70) * move; val dy = (if (i == 2) 50 else -50) * move
            // A soft round light: a radial gradient (cheap on any PC, no square edges like a blurred layer).
            Box(Modifier.offset((x + dx - 160).dp, (y + dy - 160).dp).size(940.dp).graphicsLayer { this.alpha = alpha }
                .background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(cols[i], cols[i].copy(alpha = 0.55f), cols[i].copy(alpha = 0f)))))
        }
        content()
        if (Look.festiveNow && !Look.calm) com.jondhale.iteam.FestiveFront(Modifier.fillMaxSize().clipToBounds())   // Santa or the banner plane, once when the app is opened
    }
}

/** A frosted card in the current theme. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val t = Look.t
    val shape = RoundedCornerShape((t.r + 4).dp)
    val bg by animateColorAsState(t.card, spec(500))
    Box(modifier.clip(shape).background(bg).border(1.dp, t.cardLine, shape)) { content() }
}

/** A see-through panel of the window (rail, list, pane). */
fun Modifier.panel(color: Color): Modifier = this.background(color)

/** Rises, grows and fades in once when it first appears (staggered with [delayMs]); off when the person chose calm motion. */
fun Modifier.enter(delayMs: Int = 0): Modifier = composed {
    if (Look.calm) return@composed this
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); p.animateTo(1f, tween(560, easing = Look.springOut)) }
    this.graphicsLayer { alpha = p.value.coerceIn(0f, 1f); translationY = (1f - p.value) * 46f; val s = 0.92f + 0.08f * p.value; scaleX = s; scaleY = s }
}

/** Slides in from the left once, one after another (the side rail). */
fun Modifier.enterFromLeft(delayMs: Int = 0): Modifier = composed {
    if (Look.calm) return@composed this
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); p.animateTo(1f, tween(520, easing = Look.springOut)) }
    this.graphicsLayer { alpha = p.value.coerceIn(0f, 1f); translationX = (1f - p.value) * -70f }
}

/** Lifts with a shadow on hover (tiles and cards). */
fun Modifier.lift(source: MutableInteractionSource): Modifier = composed {
    val hover by source.collectIsHoveredAsState()
    val press by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (press) 0.96f else if (hover && !Look.calm) 1.035f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f))
    val y by animateFloatAsState(if (hover && !Look.calm) -6f else 0f, spring(dampingRatio = 0.6f, stiffness = 400f))
    this.hoverable(source).graphicsLayer { scaleX = s; scaleY = s; translationY = y; shadowElevation = if (hover) 18f else 4f; shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp); clip = true }
}

/** Slides in from the right once (a newly opened screen). */
fun Modifier.slideIn(key: Any?): Modifier = composed {
    if (Look.calm) return@composed this
    val p = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { p.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) }
    this.graphicsLayer { alpha = p.value; translationX = (1f - p.value) * 26f }
}

/** Brightens on hover and presses in when clicked. */
fun Modifier.springy(source: MutableInteractionSource): Modifier = composed {
    val hover by source.collectIsHoveredAsState()
    val press by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (press) 0.93f else if (hover) 1.02f else 1f, spring(dampingRatio = 0.55f, stiffness = 600f))
    this.hoverable(source).graphicsLayer { scaleX = s; scaleY = s }
}

/** Slides a little to the right on hover (list rows). */
fun Modifier.nudge(source: MutableInteractionSource): Modifier = composed {
    val hover by source.collectIsHoveredAsState()
    val x by animateFloatAsState(if (hover && !Look.calm) 4f else 0f, tween(180))
    this.hoverable(source).graphicsLayer { translationX = x }
}

val Int.rdp: Dp get() = this.dp


/**
 * A theme scene from the phones (Scenes.kt / Wonders.kt, shared): a Home wall ("wonders", "mumbai"…) or a chat box
 * ("box:peacock"). Moves gently unless Calm motion is on.
 */
@Composable
fun ThemeScene(key: String, modifier0: Modifier = Modifier) {
    val modifier = modifier0.then(Modifier.clipToBounds())   // scenes draw clouds past their edge; keep them inside the chat box
    if (key.startsWith("box:")) {
        val layers = remember(key) { com.jondhale.iteam.SceneSpecs.box[key.removePrefix("box:")] ?: emptyList() }
        var t by remember { mutableStateOf(3.0) }
        LaunchedEffect(Look.calm) { if (!Look.calm) while (true) { kotlinx.coroutines.delay(100); t += 0.1 } }
        androidx.compose.foundation.Canvas(modifier) { paintScene(layers, size.width.toDouble(), size.height.toDouble(), t) }
    } else com.jondhale.iteam.SceneHomeBackdrop(key.removePrefix("wall:"), modifier)
}
