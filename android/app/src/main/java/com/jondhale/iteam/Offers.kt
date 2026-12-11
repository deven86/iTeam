package com.jondhale.iteam

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil

/** Latest offers (11 Dec 2026) — same list as the iPhone, written by the owner in the iPhone owner panel. */
data class Offer(
    val id: String, val title: String, val text: String, val untilMs: Long, val photo: String?, val video: String?,
    val button: String?, val link: String?, val code: String?, val themes: List<String>, val trialDays: Int, val pollQ: String?, val poll: List<String>, val off: Boolean,
) {
    val live get() = !off && untilMs > System.currentTimeMillis()
}

object Offers {
    @Volatile var list: List<Offer> = emptyList()
        private set
    val live get() = list.filter { it.live }

    fun parse(a: JSONArray?) {
        if (a == null) { list = emptyList(); return }
        fun JSONObject.str(k: String) = optString(k).takeIf { has(k) && !isNull(k) && it.isNotEmpty() }
        fun JSONArray?.strs() = this?.let { x -> (0 until x.length()).map { x.optString(it) } } ?: emptyList()
        list = (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            Offer(o.optString("id"), o.optString("title"), o.optString("text"), SwiftDate.toMillis(o.optDouble("until", 0.0)),
                o.str("photo"), o.str("video"), o.str("button"), o.str("link"), o.str("code"),
                o.optJSONArray("themes").strs(), o.optInt("trialDays", 7), o.str("pollQ"), o.optJSONArray("poll").strs(), o.optBoolean("off", false))
        }
    }

    /** Newest live offer this phone hasn't popped up yet (marks it seen). */
    fun takeNew(store: Store): Offer? {
        val seen = store.prefList("offer.seen", emptyList())
        val o = live.lastOrNull { it.id !in seen } ?: return null
        store.setPref("offer.seen", seen + o.id)
        return o
    }

    /** Network: one vote per person per poll, kept on iTeam's server (counted with iPhone votes). */
    fun vote(app: AppState, o: Offer, choice: String) {
        val cloud = app.sync.cloudKit
        cloud.modify(listOf(cloud.create("OfferVote", "ov-${o.id}-${app.store.me}", JSONObject().put("offer", cloud.v(o.id)).put("choice", cloud.v(choice)))))
        app.store.setPref("offer.vote.${o.id}", choice)
    }
}

/** Free theme trials: start from the person's own tap, run on this phone only, never extended by tapping again. */
object OfferTrial {
    fun on(store: Store, slug: String?): Boolean = slug != null && (store.pref("offer.trial.$slug", "0").toLongOrNull() ?: 0L) > System.currentTimeMillis()
    fun started(store: Store, o: Offer) = store.prefBool("offer.started.${o.id}", false)
    fun start(store: Store, o: Offer) {
        if (started(store, o)) return
        store.setPref("offer.started.${o.id}", true)
        val end = System.currentTimeMillis() + o.trialDays * 86_400_000L
        o.themes.forEach { s -> if ((store.pref("offer.trial.$s", "0").toLongOrNull() ?: 0L) < end) store.setPref("offer.trial.$s", end.toString()) }
    }
}

private val offerGrad = Brush.horizontalGradient(listOf(Color(0xFFFF9500), Color(0xFFFF2D78)))

@Composable
fun OffersHost(app: AppState) {
    var popup by remember { mutableStateOf<Offer?>(null) }
    var held by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(Offers.live) }
    LaunchedEffect(app.store.me) {
        if (app.store.me.isEmpty() || Probe.on && !Probe.page.startsWith("offer")) return@LaunchedEffect
        kotlinx.coroutines.delay(6_000)          // after the invite popup's turn
        live = Offers.live
        popup = Offers.takeNew(app.store)
    }
    LaunchedEffect(popup?.id) {
        if (popup == null) return@LaunchedEffect
        held = false
        kotlinx.coroutines.delay(3_000)
        if (!held) popup = null
    }
    val top = with(LocalDensity.current) { (WindowInsets.statusBars.getTop(this) + 56.dp.roundToPx()) }
    val p = popup
    if (p != null) {
        Popup(alignment = Alignment.TopCenter, offset = IntOffset(0, top), onDismissRequest = { popup = null }, properties = PopupProperties(focusable = false)) {
            Box(Modifier.padding(horizontal = 14.dp).clickable { held = true }) { OfferCard(app, p, compact = true) { popup = null } }
        }
    } else if (live.isNotEmpty()) {
        Popup(alignment = Alignment.TopCenter, offset = IntOffset(0, top), properties = PopupProperties(focusable = false)) {
            Row(Modifier.clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)).background(offerGrad).clickable { list = true }.padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("🎁 " + tr("Offers") + " · ${live.size} ▾", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    if (list) {
        AlertDialog(onDismissRequest = { list = false }, confirmButton = { TextButton({ list = false }) { Text(tr("Close")) } }, title = { Text(tr("Latest offers")) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { live.reversed().forEach { OfferCard(app, it) } } })
    }
}

@Composable
fun OfferCard(app: AppState, o: Offer, compact: Boolean = false, close: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun open(url: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (url.startsWith("http")) url else "https://$url"))) }
    Surface(shape = RoundedCornerShape(22.dp), tonalElevation = 6.dp, shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth().border(1.5.dp, offerGrad, RoundedCornerShape(22.dp))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text("🎁 " + o.title, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (close != null) TextButton(close) { Text("✕") }
            }
            o.photo?.let { b64 ->
                val bmp = remember(b64) { runCatching { val d = android.util.Base64.decode(b64, 0); BitmapFactory.decodeByteArray(d, 0, d.size) }.getOrNull() }
                if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxWidth().height(if (compact) 120.dp else 170.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
            }
            if (o.text.isNotEmpty()) Text(o.text, style = MaterialTheme.typography.bodyMedium)
            val days = ceil((o.untilMs - System.currentTimeMillis()) / 86_400_000.0).toInt()
            Text(if (days <= 1) tr("Ends today") else tr("Ends in %d days").replace("%d", "$days").replace("%lld", "$days"), color = Color(0xFFFF9500), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
            if (o.themes.isNotEmpty()) {
                val started = remember(tick) { OfferTrial.started(app.store, o) }
                Button({ OfferTrial.start(app.store, o); tick++; app.changed() }, enabled = !started, modifier = Modifier.fillMaxWidth()) {
                    Text(if (started) "✓ " + tr("Free themes are on — try them in Settings → Chat box") else "✨ " + tr("Try free for %d days").replace("%d", "${o.trialDays}").replace("%lld", "${o.trialDays}"))
                }
                Text(tr("The days start when you tap. Nothing to pay; the themes simply lock again after that."), style = MaterialTheme.typography.labelSmall)
            }
            if (!o.button.isNullOrEmpty() && !o.link.isNullOrEmpty()) OutlinedButton({ open(o.link) }, Modifier.fillMaxWidth()) { Text(o.button + " ↗") }
            if (!o.video.isNullOrEmpty()) OutlinedButton({ open(o.video) }, Modifier.fillMaxWidth()) { Text("▶ " + tr("Watch the video")) }
            if (!o.code.isNullOrEmpty()) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1FFF9500)).clickable {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", o.code)); copied = true
            }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Code") + "  ", style = MaterialTheme.typography.labelSmall)
                Text(o.code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(if (copied) "✓" else tr("Copy"))
            }
            if (o.poll.isNotEmpty()) {
                o.pollQ?.let { Text(it, fontWeight = FontWeight.SemiBold) }
                val mine = remember(tick) { app.store.pref("offer.vote.${o.id}", "") }
                o.poll.forEach { c ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (c == mine) MaterialTheme.colorScheme.primary.copy(alpha = .18f) else Color(0x14808080))
                        .clickable { app.bg { failed = runCatching { Offers.vote(app, o, c) }.isFailure; tick++ } }.padding(10.dp)) {
                        Text(c, Modifier.weight(1f)); if (c == mine) Text("✓")
                    }
                }
                if (failed) Text(tr("Couldn't send your vote. Check the internet and try again."), color = Color.Red, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
