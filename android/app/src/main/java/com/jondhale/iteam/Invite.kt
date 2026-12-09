package com.jondhale.iteam

import androidx.compose.ui.graphics.asImageBitmap
import android.content.Intent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONObject

/** "Recommend iTeam" popup — every N days as set in the owner panel (iteam-config → inviteDays; 0 = off; inviteTheme = reward). */
object InvitePrompt {
    @Volatile var themeID = 29
    /** The chat box offered: the owner's pick, or — once earned — the next one I haven't. */
    fun featured(store: Store): RewardTheme? {
        val picked = Rewards.base.firstOrNull { it.id == themeID } ?: Rewards.base.firstOrNull { it.id == 29 }
        if (picked != null && (!Rewards.unlocked(store, picked) || Rewards.allUnlocked(store))) return picked
        return Rewards.base.firstOrNull { it.id != Rewards.birthdayID && it.unlockAt > Rewards.referrals } ?: picked
    }
    /** Reads the owner's setting and returns true when the popup is due now (and marks it shown). */
    fun due(store: Store, cloud: CloudKit): Boolean {
        val days = runCatching {
            val f = cloud.icloudRecord("iteam-config")?.optJSONObject("fields")?.optJSONObject("data")?.optString("value") ?: ""
            if (f.isEmpty()) 1 else JSONObject(String(android.util.Base64.decode(f, android.util.Base64.DEFAULT))).let {
                themeID = it.optInt("inviteTheme", 29).takeIf { id -> id > 0 } ?: 29
                if (it.has("inviteDays") && !it.isNull("inviteDays")) it.optInt("inviteDays", 1) else 1 }
        }.getOrDefault(1)
        if (days <= 0) return false
        // New key: 1.0.156 marked the popup "shown" and then crashed drawing it, hiding it for days.
        val last = store.pref("invite.shownAt", "0").toLongOrNull() ?: 0L
        return last == 0L || System.currentTimeMillis() - last >= days * 86_400_000L - 3_600_000L
    }
    /** Counted as shown only once it was really on screen and closed. */
    fun markShown(store: Store) = store.setPref("invite.shownAt", System.currentTimeMillis().toString())
}

@Composable
fun InvitePopupHost(app: AppState) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(app.store.me) {
        if (app.store.me.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.delay(4_000)
        show = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { Rewards.refresh(app.store, app.sync.cloudKit) }
            InvitePrompt.due(app.store, app.sync.cloudKit)
        }
    }
    if (show && !Probe.on) InvitePopup(app) { InvitePrompt.markShown(app.store); show = false }
}

@Composable
fun InvitePopup(app: AppState, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val code = Rewards.code(app.store.me)
    val featured = remember { InvitePrompt.featured(app.store) }
    val goal = (featured?.unlockAt ?: 5).coerceAtLeast(1)
    val joined = Rewards.referrals
    var appear by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appear = true }
    val pop by animateFloatAsState(if (appear) 1f else 0.6f, spring(dampingRatio = 0.55f, stiffness = 180f), label = "pop")
    val msg = "Join me on iTeam Chat 💬 — private chat, teams, tasks & business in one app (iPhone and Android).\n" +
        "Download: https://iteamchat.in/get.html\nUse my reference code $code when you join 🎁"
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(Modifier.fillMaxWidth(0.92f), shape = RoundedCornerShape(32.dp)) {
            Box {
                Column(Modifier.padding(22.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    // The launcher icon is an adaptive icon (XML), which painterResource can't draw on some phones (crashed on Android 12).
                    val ctxI = androidx.compose.ui.platform.LocalContext.current
                    val icon = remember { runCatching { androidx.core.content.ContextCompat.getDrawable(ctxI, R.mipmap.ic_app)?.let { android.graphics.Bitmap.createBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888).also { b -> val cv = android.graphics.Canvas(b); it.setBounds(0, 0, 192, 192); it.draw(cv) }.asImageBitmap() } }.getOrNull() }
                    if (icon != null) androidx.compose.foundation.Image(icon, null, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
                    Spacer(Modifier.height(12.dp))
                    Text(tr("Recommend iTeam to family & friends"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text(tr("…and win rewards 🎁"), Modifier.padding(top = 4.dp), fontWeight = FontWeight.Black, fontSize = 19.sp,
                        style = MaterialTheme.typography.titleMedium.copy(brush = Brush.linearGradient(listOf(Color(0xFFF0567A), Color(0xFF7B3FE4)))))
                    // The reward: animated Peacock chat box popping in.
                    Box(Modifier.padding(top = 16.dp).fillMaxWidth().height(86.dp).scale(pop).clip(RoundedCornerShape(24.dp))) {
                        featured?.let { ThemeScene(it, Modifier.fillMaxSize()) }
                        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.92f)), contentAlignment = Alignment.Center) {
                                Text(app.store.myName.take(1).uppercase().ifEmpty { "Y" }, color = Color(0xFF7F77DD), fontWeight = FontWeight.Bold)
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(app.store.myName.ifEmpty { tr("You") }, color = Color.White, fontWeight = FontWeight.Bold)
                                Text("🎁 " + tr("%s chat box unlocked!").replace("%s", featured?.name ?: "Peacock"), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(Icons.Default.WorkspacePremium, null, tint = Color(0xFFFAC775))
                        }
                    }
                    Text(tr("When %d people join with your code, the %s chat box is yours — everyone sees it on your card.").replace("%d", goal.toString()).replace("%s", featured?.name ?: "Peacock"),
                        Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(progress = { (joined.toFloat() / goal).coerceAtMost(1f) }, Modifier.padding(top = 10.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = Color(0xFF1D9E75))
                    Text("${minOf(joined, goal)} / $goal " + tr("joined"), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                    Text(tr("Your reference code"), Modifier.padding(top = 14.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(Color(0xFF7B3FE4).copy(alpha = 0.1f))
                        .clickable {
                            (ctx.getSystemService(android.content.ClipboardManager::class.java))?.setPrimaryClip(android.content.ClipData.newPlainText("code", code))
                            app.toast = tr("Code copied")
                        }.padding(horizontal = 22.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = 4.sp)
                        Spacer(Modifier.width(8.dp)); Icon(Icons.Default.ContentCopy, tr("Copy"))
                    }
                    Button({ ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), tr("Share iTeam"))) },
                        Modifier.padding(top = 16.dp).fillMaxWidth().height(52.dp), shape = RoundedCornerShape(50)) {
                        Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text(tr("Share with family & friends"), fontWeight = FontWeight.Bold)
                    }
                }
                IconButton(onClose, Modifier.align(Alignment.TopEnd).padding(8.dp)) { Icon(Icons.Default.Close, tr("Close")) }
            }
        }
    }
}
