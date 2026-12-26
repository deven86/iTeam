package com.jondhale.iteam

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

/** Decoded profile photos, kept so a row scrolling back into view doesn't decode its picture again. */
object AvatarCache {
    private val cache = android.util.LruCache<Int, androidx.compose.ui.graphics.ImageBitmap>(120)
    fun get(photo: String): androidx.compose.ui.graphics.ImageBitmap? {
        if (photo.isEmpty()) return null
        val k = photo.hashCode() * 31 + photo.length
        cache.get(k)?.let { return it }
        val b = runCatching { E2E.unb64(photo).let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }.getOrNull()
        if (b != null) cache.put(k, b)
        return b
    }
}

@Composable
fun Avatar(name: String, size: Int = 46, group: Boolean = false, photo: String = "") {
    val bmp = remember(photo) { AvatarCache.get(photo) }
    // 21 Dec 2026: no picture → a Fluffy cat on a soft colour (the same one for the same name).
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val cat = remember(name, group, bmp == null) { if (bmp == null && !group && name.isNotBlank()) ctx.resources.getIdentifier("fx_${FluffyCats.pick(name)}_idle", "drawable", ctx.packageName) else 0 }
    val back = if (cat != 0) Brush.linearGradient(listOf(Color(FluffyCats.tint(name)), Color(FluffyCats.tint(name)))) else Brush.linearGradient(listOf(LookState.primary, LookState.secondary))
    Box(Modifier.size(size.dp).clip(CircleShape).background(back, CircleShape), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else if (group) Icon(Icons.Default.Groups, null, tint = Color.White)
        else if (cat != 0) Image(androidx.compose.ui.res.painterResource(cat), null, Modifier.fillMaxSize().padding(top = (size * 0.08f).dp), contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter)
        else Text(name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ChatList(app: AppState, status: StatusInfo, pastedInvite: MutableState<String?>, open: (Page) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var showInvite by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Conv?>(null) }
    var actions by remember { mutableStateOf<Conv?>(null) }
    val crushScope = rememberCoroutineScope()
    var pinTick by remember { mutableStateOf(0) }
    val pinned = remember(app.tick, pinTick) { app.store.pref("chats.pinned", "").split(',').filter { it.isNotBlank() } }
    var pinLimit by remember { mutableStateOf(false) }
    val muted = remember(app.tick, pinTick) { app.store.prefList("chats.muted", emptyList()).toSet() }
    val archived = remember(app.tick, pinTick) { app.store.prefList("chats.archived", emptyList()).toSet() }
    var showArchived by remember { mutableStateOf(false) }
    // Chat lock (19 Dec 2026, as on iPhone): locked chats leave the list and open only after the phone's fingerprint,
    // face or screen lock. "unlocked" lasts until the app goes to the background.
    val locked = remember(app.tick, pinTick) { app.store.prefList("chats.locked", emptyList()).toSet() }
    var showLocked by remember { mutableStateOf(false) }
    val lockAct = LocalContext.current as? androidx.fragment.app.FragmentActivity
    fun deviceAuth(title: String, done: () -> Unit) {
        val a = lockAct ?: return
        val prompt = androidx.biometric.BiometricPrompt(a, androidx.core.content.ContextCompat.getMainExecutor(a),
            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) { done() }
            })
        val info = androidx.biometric.BiometricPrompt.PromptInfo.Builder().setTitle(tr(title))
            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
        runCatching { prompt.authenticate(info) }.onFailure { app.toast = tr("Set a screen lock on this phone to use chat lock.") }
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { showLocked = false }
    var blocking by remember { mutableStateOf<Conv?>(null) }
    var naming by remember { mutableStateOf<Conv?>(null) }
    LaunchedEffect(pastedInvite.value) { if (pastedInvite.value != null) adding = true }
    InvitePopupHost(app)
    OffersHost(app)        // Latest offers: 3-second pop-up, then the curved Offers tab at the top
    TipsHost(app, open)
    val convs = remember(app.tick) { app.store.convList() }
    val lastMsgs = remember(app.tick) { app.store.lastMessages() }
    LaunchedEffect(Unit) {
        Rewards.referrals = app.store.pref("rewards.referrals", "0").toIntOrNull() ?: 0
        while (true) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Rewards.refresh(app.store, app.sync.cloudKit) }; kotlinx.coroutines.delay(60_000) }
    }
    var filter by remember { mutableStateOf(0) } // 0 all, 1 direct, 2 groups
    val unread = convs.sumOf { it.unread }
    val shown = when (filter) { 1 -> convs.filter { !it.isGroup }; 2 -> convs.filter { it.isGroup }; else -> convs }
        .filter { if (showLocked) it.id in locked else (it.id !in locked && (it.id in archived) == showArchived) }
    var query by remember { mutableStateOf("") }
    val shownQ = (if (query.isBlank()) shown else shown.filter { it.title.contains(query.trim(), true) || (lastMsgs[it.id]?.text ?: "").contains(query.trim(), true) })
        .sortedBy { if (it.id in pinned) pinned.indexOf(it.id) else Int.MAX_VALUE }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    // Time-of-day sky (Settings → Appearance). Night sky only in dark mode.
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f
    val homeScene = app.store.pref("homeScene", "")
    // Christmas and New Year, free and on for everyone until 15 January; Settings → Appearance switches it off.
    val festive = Festive.active() && app.store.prefBool(Festive.PREF, true)
    if (LookState.design.isNotEmpty()) DesignBackdrop(Modifier.fillMaxSize())
    else if (festive) FestiveBackdrop(Modifier.fillMaxSize(), isDark)
    else if (homeScene.isNotEmpty() && Rewards.allUnlocked(app.store)) SceneHomeBackdrop(homeScene, Modifier.fillMaxSize())
    else if (app.store.prefBool("sky", true) && (dayPart() != 3 || isDark)) SkyBackdrop(Modifier.fillMaxSize())
    // The emulator check only: one scene of Wonders of the World, or its preview, over the whole screen.
    if (Probe.on && Probe.page.startsWith("wonder") && Probe.page != "wonderhome") WonderProbe(Probe.page)
    Scaffold(containerColor = Color.Transparent, floatingActionButton = {
        FloatingActionButton({ adding = true }, containerColor = Brand, contentColor = Color.White, shape = CircleShape) { Icon(Icons.Default.Add, "Add contact") }
    }) { pad ->
        var restoreOpen by remember { mutableStateOf(false) }
        var restoreOne by remember { mutableStateOf(false) }
        if (restoreOpen) WebNetworkScreen(app, onAskOne = { restoreOpen = false; restoreOne = true }) { restoreOpen = false; app.store.setPref("restore.banner.done", true); app.changed() }
        if (restoreOne) RestoreCompanyDialog(app) { restoreOne = false; app.store.setPref("restore.banner.done", true); app.changed() }
        // One question at a time: while "New on this phone?" is waiting for an answer, the backup and notification
        // warnings below stay hidden (they used to stack up and push the chats off the first screen).
        val restoreBanner = !app.store.prefBool("restore.banner.done", false) && convs.size <= 3
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 76.dp)) {
            // New on this phone (almost no chats): offer to get company data back from the owner or an admin.
            if (restoreBanner) item(key = "restoreBanner") {
                ElevatedCard(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(tr("New on this phone?"), fontWeight = FontWeight.Bold)
                        Text(tr("Get your chats, tasks and company data back from your team's phones (Deven's Web Network)."), style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.padding(top = 6.dp)) {
                            Button({ restoreOpen = true }) { Text(tr("Get my data back")) }; Spacer(Modifier.width(8.dp))
                            OutlinedButton({ app.store.setPref("restore.banner.done", true); app.changed() }) { Text(tr("Not needed")) }
                        }
                    }
                }
            }
            // Header card: greeting, unread count, quick actions, recent people.
            item {
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 6.dp)) {
                    // "Good morning, Devendra" — changes with the time of day. On a line of its own since the Today pill
                    // took its place in the row (beside the pill and five buttons it shrank to "…").
                    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                    val hello = tr(when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..20 -> "Good evening"; else -> "Good night" })
                    // My own name, not name(me): that answers "You" for myself, so the header read "Good morning, You".
                    val first = app.store.pref("first").ifBlank { app.store.myName }.trim().split(" ").firstOrNull().orEmpty()
                    Text(if (first.isEmpty()) hello else "$hello, $first", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Today (20 Dec 2026): what to decide, what needs attention, today's schedule. Top left, where the eye starts.
                        TodayPill(app, open)
                        Spacer(Modifier.weight(1f))
                        ApprovalsBell(app, open, Modifier.frostedCircle())
                        IconButton({ open(Page.RoomsPage) }, Modifier.frostedCircle()) { Icon(Icons.Default.Groups, "Rooms", tint = Brand) }
                        Spacer(Modifier.width(6.dp))
                        IconButton({ open(Page.Views) }, Modifier.frostedCircle()) { Icon(Icons.Default.PlayArrow, "Views", tint = Brand) }
                        Spacer(Modifier.width(8.dp))
                        IconButton({ showInvite = true }, Modifier.frostedCircle()) { Icon(Icons.Default.QrCode, "My QR", tint = Brand) }
                        Spacer(Modifier.width(8.dp))
                        Box {
                            IconButton({ menu = true }, Modifier.frostedCircle()) { Icon(Icons.Default.Edit, "New", tint = Brand) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text(tr("Add contact")) }, { menu = false; adding = true }, leadingIcon = { Icon(Icons.Default.PersonAdd, null) })
                                DropdownMenuItem({ Text(tr("New group")) }, { menu = false; open(Page.NewGroup) }, leadingIcon = { Icon(Icons.Default.GroupAdd, null) })
                                DropdownMenuItem({ Text(tr("New broadcast")) }, { menu = false; open(Page.Broadcast) }, leadingIcon = { Icon(Icons.Default.Campaign, null) })
                                val ctxI = androidx.compose.ui.platform.LocalContext.current
                                DropdownMenuItem({ Text(tr("Invite friends to iTeam")) }, { menu = false
                                    ctxI.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                        .putExtra(android.content.Intent.EXTRA_TEXT, "Join me on iTeam — free, private chat and team work on iPhone and Android: https://iteamchat.in/get.html\n\nAdd me: ${app.sync.inviteLink()}"), "Invite friends"))
                                }, leadingIcon = { Icon(Icons.Default.Send, null) })
                                DropdownMenuItem({ Text(tr("People nearby")) }, { menu = false; open(Page.Nearby) }, leadingIcon = { Icon(Icons.Default.NearMe, null) })
                            }
                        }
                    }
                    Text(tr("Chats"), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
                    Text(if (unread > 0) "$unread new message${if (unread == 1) "" else "s"}" else tr("You're all caught up"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.padding(top = 10.dp, end = 12.dp).fillMaxWidth().frostedCard(14).padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextField(query, { query = it }, placeholder = { Text(tr("Search")) }, singleLine = true, modifier = Modifier.weight(1f),
                            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
                        if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "Clear") }
                    }
                    val people0 = convs.filter { !it.isGroup }.take(20)
                    val peers = people0.mapNotNull { c -> app.sync.peerOf(c.id)?.let { c.id to it } }.toMap()
                    var seenMap by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
                    if (BuildConfig.RELAY) LaunchedEffect(peers.values.toList()) {
                        while (true) {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { seenMap = RelayCloud(app.store).seen(peers.values.toList()) } }
                            kotlinx.coroutines.delay(60_000)
                        }
                    }
                    val nowMs = System.currentTimeMillis()
                    fun ago(id: String): Long = peers[id]?.let { seenMap[it] }?.let { nowMs - it } ?: Long.MAX_VALUE
                    val people = people0.sortedBy { ago(it.id) }.take(12)
                    if (people.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            people.forEach { c ->
                                Column(Modifier.width(60.dp).clickable { open(Page.Chat(c.id)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                    val ag = ago(c.id)
                                    Box {
                                        Box(Modifier.border(2.dp, Brush.linearGradient(listOf(LookState.primary, LookState.secondary)), CircleShape).padding(3.dp)) {
                                            Avatar(c.title, size = 50, photo = app.sync.peerOf(c.id)?.let { app.store.photoOf(it) } ?: "")
                                        }
                                        if (ag < 180_000) Box(Modifier.align(Alignment.BottomEnd).size(14.dp).border(2.dp, Color.White, CircleShape).background(Color(0xFF34C759), CircleShape))
                                    }
                                    Text(c.title.substringBefore(' '), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val lbl = when { ag < 180_000 -> "online"; ag < 3_600_000 -> "${ag / 60_000}m"; ag < 86_400_000 -> "${ag / 3_600_000}h"; else -> "" }
                                    if (lbl.isNotEmpty()) Text(lbl, color = if (ag < 180_000) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
            // Backup warning: chats live only on this phone. Shown until a backup exists; "Later" hides it for 30 days.
            item {
                val st = app.store
                var hideUntil by remember { mutableStateOf(st.pref("backupWarn.until", "0").toLongOrNull() ?: 0L) }
                if (!restoreBanner && st.secret("backup.last") == null && System.currentTimeMillis() > hideUntil) {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE))) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, null, tint = Color(0xFFC62828))
                                Spacer(Modifier.width(8.dp))
                                Text(tr("Back up your chats"), fontWeight = FontWeight.SemiBold, color = Color(0xFF5F1010))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(tr("Your chats, tasks and files are kept only on this phone. If you lose or reset it, or uninstall iTeam, without a backup they are gone forever — iTeam can't recover them."),
                                style = MaterialTheme.typography.bodySmall, color = Color(0xFF5F1010))
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                                TextButton({ val u = System.currentTimeMillis() + 30L * 86_400_000; st.setPref("backupWarn.until", u.toString()); hideUntil = u }) { Text(tr("Later")) }
                                Button({ open(Page.BackupPage) }) { Text(tr("Set up backup")) }
                            }
                        }
                    }
                }
            }
            // Notification health: notifications off or battery saver holding back pushes (common on Samsung, Xiaomi, Oppo, Vivo).
            item {
                val ctx = LocalContext.current
                var issue by remember { mutableStateOf(Notify.healthIssue(ctx)) }
                val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                DisposableEffect(owner) {
                    val obs = androidx.lifecycle.LifecycleEventObserver { _, ev -> if (ev == androidx.lifecycle.Lifecycle.Event.ON_RESUME) issue = Notify.healthIssue(ctx) }
                    owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
                }
                issue?.takeIf { !restoreBanner }?.let { iss ->
                    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.NotificationsOff, null, tint = Color(0xFFE65100))
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(tr("Notifications may be late"), fontWeight = FontWeight.SemiBold, color = Color(0xFF5D2A00))
                                Text(tr(if (iss == "notif") "Notifications are turned off for iTeam." else "Battery saver can stop tasks, follow-ups and attendance alerts. Choose iTeam → Don't optimise / Unrestricted."),
                                    style = MaterialTheme.typography.bodySmall, color = Color(0xFF5D2A00))
                            }
                            Button({ Notify.fixHealth(ctx, iss) }) { Text(tr("Fix")) }
                        }
                    }
                }
            }
            if (status.reconnect != null || status.error != null) item { StatusBar(status) }
            // "Update available" — compares with the newest APK on the install page.
            item {
                var newer by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) {
                    newer = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            val j = org.json.JSONObject(java.net.URL("https://iteamchat.in/version.json").readText())
                            j.optString("name").takeIf { !BuildConfig.PLAY && j.optInt("code") > BuildConfig.VERSION_CODE }
                        }.getOrNull()
                    }
                }
                val ctxU = androidx.compose.ui.platform.LocalContext.current
                newer?.let { v ->
                    Card(onClick = { ctxU.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(AppVersion.updateUrl))) },
                        shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = LookState.primary.copy(alpha = 0.12f)),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("⬆️", style = MaterialTheme.typography.titleLarge); Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Update available ($v)", fontWeight = FontWeight.SemiBold)
                                Text(tr("Tap to download — your chats stay."), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            // Recent activity (like iPhone): newest 10 things from others; opening one dismisses it.
            item {
                val seenAct = remember(app.tick) { app.store.prefList("activity.seen", emptyList()).toSet() }
                val acts = remember(app.tick) {
                    val since = System.currentTimeMillis() - 7 * 86_400_000L
                    synchronized(app.store) { app.store.msgs.filter { it.from != app.store.me && !it.deleted && it.at > since && it.id !in seenAct && (it.showAt ?: 0) <= System.currentTimeMillis() }.takeLast(40) }
                        .sortedByDescending { it.at }.take(10)
                }
                // The Scan button sits at the start of this row, always (16 Dec 2026): any iTeam QR opens what it points to.
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val scanAny = rememberLauncherForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
                    val text = r.contents?.trim() ?: return@rememberLauncherForActivityResult
                    val iteamLink = text.startsWith("iteam://") || text.startsWith("iteam:") || text.startsWith("iteam-build:")
                    val page = linkPage(app, text)
                    when {
                        page != null -> open(page)
                        text.startsWith("iteam://add") -> pastedInvite.value = text
                        iteamLink -> app.toast = tr("You are not a member") + " — " + tr("this belongs to a store, site or company you are not part of, or it was deleted.")
                        text.startsWith("https://") || text.startsWith("http://") ->
                            runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(text))) }
                        else -> {
                            (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("code", text))
                            app.toast = tr("Not an iTeam code") + ": " + text.take(80) + " — " + tr("copied")
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.width(64.dp).height(58.dp).frostedCard(18).clickable {
                        scanAny.launch(codeScan("A task QR, a stock sticker, a requirement or any iTeam code"))
                    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Default.QrCodeScanner, tr("Scan a QR code"), tint = Brand)
                        Text(tr("Scan"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = Brand)
                    }
                    acts.forEach { m ->
                        val title = app.store.conv(m.conv)?.title ?: ""
                        Column(Modifier.width(170.dp).frostedCard(18)
                            .clickable {
                                app.store.setPref("activity.seen", (app.store.prefList("activity.seen", emptyList()) + m.id).takeLast(300)); app.changed(); open(Page.Chat(m.conv))
                            }.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(if (m.system) preview(m) else "${app.store.name(m.from).substringBefore(' ')} · $title: ${preview(m)}",
                                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(android.text.format.DateUtils.getRelativeTimeSpanString(m.at).toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            // Pill filter: All / Direct / Groups
            item {
                // iPhone-style segmented control
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().frostedCard(12).padding(3.dp)) {
                    listOf("All", "Direct", "Groups").forEachIndexed { i, t ->
                        val on = filter == i
                        Text(tr(t), Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (on) MaterialTheme.colorScheme.surface else Color.Transparent)
                            .clickable { filter = i }.padding(vertical = 7.dp), textAlign = TextAlign.Center,
                            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            val lockCount = convs.count { it.id in locked }
            if (lockCount > 0 || showLocked) item {
                TextButton({ if (showLocked) showLocked = false else deviceAuth("Open locked chats") { showLocked = true } }, Modifier.padding(horizontal = 12.dp)) {
                    Icon(if (showLocked) Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Lock, null); Spacer(Modifier.width(8.dp))
                    Text(if (showLocked) tr("Back to chats") else tr("Locked chats") + " ($lockCount)")
                }
            }
            val archCount = convs.count { it.id in archived }
            if (archCount > 0 || showArchived) item {
                TextButton({ showArchived = !showArchived }, Modifier.padding(horizontal = 12.dp)) {
                    Icon(if (showArchived) Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Archive, null); Spacer(Modifier.width(8.dp))
                    Text(if (showArchived) tr("Back to chats") else tr("Archived") + " ($archCount)")
                }
            }
            if (shownQ.isEmpty()) item {
                Text(if (convs.isEmpty()) "No chats yet.\n\nTap ＋ to scan an iTeam QR code or paste an invite link, or find people nearby." else "Nothing here yet.",
                    Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            itemsIndexed(shownQ, key = { _, c -> c.id }) { i, c ->
                val last = lastMsgs[c.id]
                val top = if (i == 0) 20.dp else 0.dp; val bot = if (i == shownQ.lastIndex) 20.dp else 0.dp
                val peerTheme = if (c.isGroup) 0 else app.sync.peerOf(c.id)?.let { Rewards.themeFor(it) } ?: 0
                val apart = LookState.design == "shape" || LookState.design == "living"
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (apart) 4.dp else 0.dp).frostedCard(0, if (apart) RoundedCornerShape(24.dp) else RoundedCornerShape(top, top, bot, bot), border = false)) {
                Box {
                if (peerTheme > 0) ThemeCardBackdrop(peerTheme, Modifier.matchParentSize())
                Row(Modifier.fillMaxWidth().combinedClickable(onClick = { open(Page.Chat(c.id)) }, onLongClick = { actions = c }).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.title, size = 50, group = c.isGroup, photo = app.sync.peerOf(c.id)?.let { app.store.photoOf(it) } ?: "")
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.title + (if (c.isGroup) "" else app.sync.peerOf(c.id)?.let { app.store.contacts[it]?.nick }.orEmpty().let { n -> if (n.isEmpty()) "" else " · $n" }), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            NameBadge(if (c.isGroup) null else app.sync.peerOf(c.id))
                            if (c.id in pinned) Icon(Icons.Default.PushPin, tr("Pinned"), Modifier.padding(start = 4.dp).size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(last?.let { (if (c.isGroup && !it.system) app.store.name(it.from) + ": " else "") + preview(it) } ?: "Say hello 👋",
                            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (c.updated > 0) time(c.updated) else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = if (peerTheme > 0) Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.75f)).padding(horizontal = 5.dp, vertical = 1.dp) else Modifier)
                        if (c.unread > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text("${c.unread}", Modifier.clip(CircleShape).background(Brand).padding(horizontal = 7.dp, vertical = 1.dp),
                                color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                }
                if (LookState.design == "loom") LoomChatThreadPhone(c.id, c.unread)
                else if (i != shownQ.lastIndex && !apart) HorizontalDivider(Modifier.padding(start = 76.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }
        }
    }
        if (festive && LookState.design.isEmpty()) FestiveFront(Modifier.fillMaxSize())      // Santa or the banner plane, once when the app is opened
    }
    actions?.let { c ->
        val isPinned = c.id in pinned
        AlertDialog(onDismissRequest = { actions = null }, title = { Text(c.title) },
            text = {
                Column {
                    TextButton({
                        actions = null
                        if (isPinned) { app.store.setPref("chats.pinned", (pinned - c.id).joinToString(",")); pinTick++ }
                        else if (pinned.size >= 3) pinLimit = true
                        else { app.store.setPref("chats.pinned", (pinned + c.id).joinToString(",")); pinTick++ }
                    }) { Icon(Icons.Default.PushPin, null); Spacer(Modifier.width(10.dp)); Text(tr(if (isPinned) "Unpin" else "Pin")) }
                    val isMuted = c.id in muted; val isArch = c.id in archived
                    TextButton({ actions = null; app.store.setPref("chats.muted", (if (isMuted) muted - c.id else muted + c.id).toList()); pinTick++ }) {
                        Icon(if (isMuted) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff, null); Spacer(Modifier.width(10.dp)); Text(tr(if (isMuted) "Unmute" else "Mute notifications")) }
                    TextButton({ actions = null; app.store.setPref("chats.archived", (if (isArch) archived - c.id else archived + c.id).toList()); pinTick++ }) {
                        Icon(if (isArch) Icons.Default.Unarchive else Icons.Default.Archive, null); Spacer(Modifier.width(10.dp)); Text(tr(if (isArch) "Unarchive" else "Archive")) }
                    val isLocked = c.id in locked
                    TextButton({ actions = null; deviceAuth(if (isLocked) "Unlock this chat" else "Lock this chat") {
                        app.store.setPref("chats.locked", (if (isLocked) locked - c.id else locked + c.id).toList()); pinTick++ } }) {
                        Icon(if (isLocked) Icons.Default.LockOpen else Icons.Default.Lock, null); Spacer(Modifier.width(10.dp)); Text(tr(if (isLocked) "Unlock chat" else "Lock chat")) }
                    if (!c.isGroup) TextButton({ actions = null; naming = c }) {
                        Icon(Icons.Default.Edit, null); Spacer(Modifier.width(10.dp)); Text(tr("Nickname & tags")) }
                    // Crush 💗 (13 Dec 2026): a secret heart to someone you chat with — 18+, same rules as Rooms.
                    val peer = if (c.isGroup) "" else c.members.firstOrNull { it != app.store.me }.orEmpty()
                    if (peer.isNotEmpty()) {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        val had = Crush.hasHeart(peer)
                        TextButton({
                            actions = null
                            crushScope.launch {
                                runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    if (Crush.state == null) Crush.call(app.store, null, ctx)
                                    when {
                                        !Crush.adult() -> throw Exception(tr("Open Rooms → 💗 and confirm you are 18 or older first."))
                                        had -> Crush.call(app.store, org.json.JSONObject().put("to", peer).put("remove", true), ctx)
                                        else -> Crush.heart(app.store, peer, app.store.name(peer), "", ctx)
                                    }
                                } }.onSuccess { app.toast = tr(if (had) "Secret heart withdrawn" else "Secret heart sent 💗") }.onFailure { app.toast = it.message }
                            }
                        }) { Text(if (had) "💔  " + tr("Withdraw secret heart") else "💗  " + tr("Secret heart") + " (18+)") }
                    }
                    if (!c.isGroup) TextButton({ actions = null; blocking = c }) {
                        Icon(Icons.Default.Block, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(10.dp))
                        Text(tr(if (c.members.any { it in app.store.prefList("blocked", emptyList()) }) "Unblock" else "Block"), color = MaterialTheme.colorScheme.error) }
                    TextButton({ actions = null; deleting = c }) {
                        Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(10.dp))
                        Text(tr(if (c.isGroup) "Delete chat" else "Delete contact and data"), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { PlainButton({ actions = null }) { Text(tr("Cancel")) } })
    }
    naming?.let { c ->
        val other = c.members.firstOrNull { it != app.store.me } ?: ""
        val ct = app.store.contacts[other]
        var nick by remember(other) { mutableStateOf(ct?.nick.orEmpty()) }
        var tags by remember(other) { mutableStateOf(ct?.tags.orEmpty()) }
        AlertDialog(onDismissRequest = { naming = null }, title = { Text(tr("Nickname & tags")) }, text = {
            Column {
                OutlinedTextField(nick, { nick = it }, label = { Text(tr("Nickname (only you see it)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tags, { tags = it }, label = { Text(tr("Tags, comma separated")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(tr("Private to you. Use a nickname to tell apart people with the same name, and tags to find people or add a whole tag to a group."), style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton({ ct?.let { it.nick = nick.trim(); it.tags = tags.trim() }; app.bg { synchronized(app.store) { app.store.save() } }; naming = null }) { Text(tr("Save")) } },
            dismissButton = { TextButton({ naming = null }) { Text(tr("Cancel")) } })
    }
    blocking?.let { c ->
        val other = c.members.firstOrNull { it != app.store.me } ?: ""
        val bl = app.store.prefList("blocked", emptyList())
        val isB = other in bl
        AlertDialog(onDismissRequest = { blocking = null }, title = { Text(tr(if (isB) "Unblock %s?" else "Block %s?").replace("%s", c.title)) },
            text = { Text(tr(if (isB) "They can message you again." else "You won't get their messages, calls or notifications. They aren't told.")) },
            confirmButton = { DangerButton({ app.store.setPref("blocked", if (isB) bl - other else bl + other); blocking = null; app.changed() }) { Text(tr(if (isB) "Unblock" else "Block")) } },
            dismissButton = { Row {
                // Report a person (26 Dec 2026): blocks them and tells the iTeam team who, never what was written in the chat.
                if (!isB) TextButton({ blocking = null; app.store.setPref("blocked", bl + other); app.changed(); val cl = app.sync.cloudKit
                    app.bg { cl.modify(listOf(cl.create("Complaint", null, org.json.JSONObject().put("user", cl.v(app.store.me)).put("name", cl.v(app.store.myName)).put("cat", cl.v("Abuse / safety"))
                        .put("text", cl.v("Person reported from a private chat: ${c.title} ($other). No messages are included."))))) }
                    app.toast = "Reported and blocked. Thank you." }) { Text(tr("Report and block"), color = MaterialTheme.colorScheme.error) }
                TextButton({ blocking = null }) { Text(tr("Cancel")) } } })
    }
    if (pinLimit) AlertDialog(onDismissRequest = { pinLimit = false }, title = { Text(tr("You can pin up to 3 chats")) },
        text = { Text(tr("Unpin one to pin this chat.")) }, confirmButton = { TextButton({ pinLimit = false }) { Text(tr("OK")) } })
    deleting?.let { c ->
        val scope = rememberCoroutineScope()
        AlertDialog(onDismissRequest = { deleting = null },
            title = { Text(if (c.isGroup) "Delete “${c.title}”?" else "Delete ${c.title}?") },
            text = { Text(tr(if (c.isGroup) "Removes the chat, its messages, photos, files and tasks from this phone and leaves the group. This can't be undone."
                else "Removes the contact, the chat, every message, photo, file and task with them from this phone. They are not told. This can't be undone.")) },
            confirmButton = { DangerButton({ val id = c.id; deleting = null; app.run(scope) { app.sync.deleteChatAndData(id) }; app.changed() }) {
                Text(tr(if (c.isGroup) "Delete chat" else "Delete contact and data")) } },
            dismissButton = { TextButton({ deleting = null }) { Text(tr("Cancel")) } })
    }
    if (adding) AddContactDialog(app, pastedInvite.value ?: "") { id -> adding = false; pastedInvite.value = null; app.changed(); if (id != null) open(Page.Chat(id)) }
    if (showInvite) InviteDialog(app.sync) { showInvite = false }
}

/** Blue tick + title ("Chairman") for the owner. */
@Composable
fun NameBadge(user: String?) {
    // The blue ✓: iTeam Plus (a supporter badge, bought on the iPhone) or the chairman's title, as on the iPhone.
    val t = Chairman.of(user)
    if (t == null && !PlusUsers.has(user)) return
    Spacer(Modifier.width(4.dp))
    Icon(Icons.Default.Verified, if (t != null) "Verified" else "iTeam Plus", tint = Color(0xFF1D9BF0), modifier = Modifier.size(16.dp))
    if (t == null) return
    Spacer(Modifier.width(4.dp))
    Text(t, color = Color(0xFF1D9BF0), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x1F1D9BF0)).padding(horizontal = 6.dp, vertical = 1.dp))
}

fun preview(m: Msg): String = when {
    m.deleted -> "This message was deleted"
    m.text.isNotBlank() -> m.text
    m.atts.isNotEmpty() -> when (m.atts.first().kind) { "image" -> "📷 Photo"; "video" -> "🎬 Video"; "audio" -> "🎤 Voice note"; else -> "📎 " + m.atts.first().name }
    else -> ""
}

@Composable
fun AddContactDialog(app: AppState, initial: String, onDone: (String?) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun add(t: String) {
        busy = true
        scope.launch {
            try { onDone(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.sync.addContact(t) }) } catch (e: Exception) { msg = e.message }
            busy = false
        }
    }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let { text = it; add(it) } }
    val ctxQ = LocalContext.current
    val fromPhoto = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val found = runCatching { Media.decodeQR(ctxQ, uri) }.getOrNull()
            if (found != null) { text = found; add(found) } else msg = tr("No QR code found in that photo.")
        }
    }
    AlertDialog(onDismissRequest = { onDone(null) }, title = { Text(tr("Add contact")) },
        text = {
            Column {
                OutlinedButton({
                    scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Scan an iTeam QR code").setBeepEnabled(false).setOrientationLocked(true))
                }, Modifier.fillMaxWidth()) { Icon(Icons.Default.QrCodeScanner, null); Spacer(Modifier.width(8.dp)); Text(tr("Scan QR code")) }
                OutlinedButton({ fromPhoto.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    Modifier.fillMaxWidth().padding(top = 6.dp)) { Icon(Icons.Default.PhotoLibrary, null); Spacer(Modifier.width(8.dp)); Text(tr("Scan from a photo")) }
                Text(tr("…or paste the invite link they shared (iPhone or Android)."), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
                OutlinedTextField(text, { text = it }, minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                msg?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton({ add(text) }, enabled = !busy && text.isNotBlank()) { Text(if (busy) "Checking…" else "Add") } },
        dismissButton = { TextButton({ onDone(null) }) { Text(tr("Cancel")) } })
}

@Composable
fun InviteDialog(sync: Sync, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val link = remember { sync.inviteLink() }
    val qr = remember(link) { runCatching { BarcodeEncoder().encodeBitmap(link, BarcodeFormat.QR_CODE, 640, 640) }.getOrNull() }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("My iTeam code")) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                qr?.let { Image(it.asImageBitmap(), "QR", Modifier.size(240.dp).background(Color.White)) }
                Text(tr("Others scan this in iTeam (iPhone, iPad or Android) to add you, or share the link."), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 10.dp))
            }
        },
        confirmButton = {
            TextButton({
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Add me on iTeam: $link"), "Share invite"))
                onDone()
            }) { Text(tr("Share link")) }
        },
        dismissButton = {
            TextButton({ ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(tr("iTeam"), link)); onDone() }) { Text(tr("Copy")) }
        })
}

/** Tick-list of contacts. */
@Composable
fun ContactPicker(app: AppState, picked: SnapshotStateList<String>, exclude: List<String> = emptyList()) {
    val all = remember(app.tick) { app.store.contactList().filter { it.userID !in exclude && it.userID != app.store.me } }
    if (all.isEmpty()) Text(tr("No contacts yet — add people first."), Modifier.padding(16.dp))
    var search by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("") }
    val tags = remember(all) { all.flatMap { it.tagList }.distinct().sorted() }
    val contacts = all.filter { it.matches(search) && (tag.isEmpty() || tag in it.tagList) }
    LazyColumn {
        if (all.size > 5) item {
            OutlinedTextField(search, { search = it }, placeholder = { Text(tr("Search name, nickname or tag")) }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
        }
        if (tags.isNotEmpty()) item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                tags.forEach { t -> FilterChip(tag == t, { tag = if (tag == t) "" else t }, { Text("#$t") }, Modifier.padding(end = 6.dp)) }
            }
            if (tag.isNotEmpty()) TextButton({ all.filter { tag in it.tagList }.forEach { if (it.userID !in picked) picked.add(it.userID) } }) { Text(tr("Add everyone tagged") + " #$tag") }
        }
        items(contacts, key = { it.userID }) { c ->
            ListItem(modifier = Modifier.clickable { if (c.userID in picked) picked.remove(c.userID) else picked.add(c.userID) },
                leadingContent = { Avatar(c.name, 40, photo = c.photo) },
                headlineContent = { Text(c.name + if (c.nick.isEmpty()) "" else " · " + c.nick) },
                trailingContent = { Checkbox(c.userID in picked, { if (it) picked.add(c.userID) else picked.remove(c.userID) }) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewGroupScreen(app: AppState, onBack: () -> Unit, created: (String) -> Unit) {
    var title by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Scaffold(topBar = {
        PremiumTopBar(tr("New group"), onBack, actions = {
            TextButton({
                busy = true
                scope.launch {
                    try { created(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.sync.createGroup(title.trim(), picked.toList()) }) }
                    catch (e: Exception) { app.toast = e.message }
                    busy = false
                }
            }, enabled = !busy && title.isNotBlank() && picked.isNotEmpty()) { Text(if (busy) "Creating…" else "Create") }
        })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            OutlinedTextField(title, { title = it }, label = { Text(tr("Group name")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp))
            Text("Members (${picked.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp))
            ContactPicker(app, picked)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun GroupInfoScreen(app: AppState, id: String, onBack: () -> Unit) {
    val conv = remember(app.tick) { app.store.conv(id) } ?: return
    var adding by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<String?>(null) }
    var askHistory by remember { mutableStateOf<List<String>?>(null) }
    val picked = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()
    val me = app.store.me
    Scaffold(topBar = {
        PremiumTopBar(conv.title, onBack)
    }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item { Text("${conv.members.size} members · end-to-end encrypted", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(tr("Who can reply"), fontWeight = FontWeight.SemiBold)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("all" to "Everyone", "admins" to "Only admins and the creator", "owner" to "Only the creator").forEach { (k, l) ->
                            FilterChip(conv.replyRule.ifEmpty { "all" } == k, { if (conv.canManage(me) && !conv.left) app.run(scope) { app.sync.setReplyRule(id, k) } }, { Text(tr(l)) },
                                Modifier.padding(end = 6.dp), enabled = conv.canManage(me) && !conv.left)
                        }
                    }
                    Text(tr("Others can still read everything. Only the creator and admins can change this."), style = MaterialTheme.typography.bodySmall)
                }
            }
            // 17 Dec 2026: the creator chooses which chat tools members can use (the creator and admins keep all).
            item {
                val mine = conv.owner == me && !conv.left
                fun set(off: List<String>) = app.run(scope) { app.sync.setToolsOff(id, off) }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(tr("What members can use"), fontWeight = FontWeight.SemiBold)
                    Row {
                        TextButton({ set(GroupTools.all.map { it.first }) }, enabled = mine) { Text(tr("Only chat")) }
                        TextButton({ set(emptyList()) }, enabled = mine) { Text(tr("Allow everything")) }
                    }
                    FlowRow {
                        GroupTools.all.forEach { (k, l) ->
                            FilterChip(k !in conv.toolsOff, { set(if (k in conv.toolsOff) conv.toolsOff - k else conv.toolsOff + k) }, { Text(tr(l)) },
                                Modifier.padding(end = 6.dp), enabled = mine)
                        }
                    }
                    Text(tr("Switched-off tools disappear from members' chat. You and the admins keep every tool. Only the creator can change this."), style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                // Group AI (20 Dec 2026), as on the iPhone: reports run on my phone with my own AI; no key is shared.
                Column(Modifier.padding(16.dp)) {
                    Text(tr("Group AI"), fontWeight = FontWeight.SemiBold)
                    var gOn by remember { mutableStateOf(GroupAi.isOn(app.store, id)) }
                    val ready = AiSettings.enabled(app.store) && AiSettings.ready(app.store)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Run this group's AI on my phone"), Modifier.weight(1f))
                        Switch(gOn, { v -> gOn = v; app.bg { GroupAi.set(app.sync, id, v) } }, enabled = (ready || gOn) && !conv.left)
                    }
                    Text(tr(if (ready) "Adds “Group report (AI)” to this chat's menu: a weekly report you can post for everyone. It uses your own AI — no key is shared." else "Turn on AI in Settings → AI first."),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            items(conv.members) { m ->
                PersonThemed(app, m) { ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent), leadingContent = { Avatar(app.store.name(m), 40, photo = app.store.photoOf(m)) }, headlineContent = { Text(if (m == me) "You" else app.store.name(m)) },
                    trailingContent = { Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (m == conv.owner) tr("Owner") else if (m in conv.admins) tr("Admin") else "", style = MaterialTheme.typography.labelSmall)
                        // Owner and admins: make a member admin, or remove admin (same as iPhone's member menu).
                        if (conv.canManage(me) && !conv.left && m != me && m != conv.owner) {
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, tr("Member options")) }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem({ Text(tr("Remove from group"), color = MaterialTheme.colorScheme.error) }, { menu = false; removing = m },
                                        leadingIcon = { Icon(Icons.Default.PersonRemove, null, tint = MaterialTheme.colorScheme.error) })
                                    if (m in conv.admins) DropdownMenuItem({ Text(tr("Remove admin")) }, { menu = false; app.run(scope) { app.sync.setAdmin(id, m, false) } },
                                        leadingIcon = { Icon(Icons.Default.StarBorder, null) })
                                    else DropdownMenuItem({ Text(tr("Make admin")) }, { menu = false; app.run(scope) { app.sync.setAdmin(id, m, true) } },
                                        leadingIcon = { Icon(Icons.Default.Star, null) })
                                }
                            }
                        }
                    } }) }
            }
            item {
                if (conv.canManage(me) && !conv.left) TextButton({ picked.clear(); adding = true }, Modifier.padding(8.dp)) { Icon(Icons.Default.PersonAdd, null); Spacer(Modifier.width(8.dp)); Text(tr("Add members")) }
                if (!conv.left) TextButton({ confirmLeave = true }, Modifier.padding(8.dp)) { Text(tr("Leave group"), color = MaterialTheme.colorScheme.error) }
                else Text(tr("You're no longer in this group."), Modifier.padding(16.dp))
            }
        }
    }
    if (adding) AlertDialog(onDismissRequest = { adding = false }, title = { Text(tr("Add members")) },
        text = { Box(Modifier.heightIn(max = 420.dp)) { ContactPicker(app, picked, exclude = conv.members) } },
        confirmButton = { TextButton({ adding = false; askHistory = picked.toList() }, enabled = picked.isNotEmpty()) { Text(tr("Add")) } },
        dismissButton = { TextButton({ adding = false }) { Text(tr("Cancel")) } })
    // Group duties: my open tasks in this group must be handed to someone before I leave (same rule as iPhone).
    val myDuties = remember(app.tick) { app.store.taskList().filter { it.conv == id && !it.deleted && it.status != "done" && me in it.assignees } }
    var handTo by remember { mutableStateOf("") }
    // 16 Dec 2026: the person adding chooses whether the new members get the group's past messages and tasks.
    askHistory?.let { people ->
        fun go(history: Boolean) {
            askHistory = null
            app.run(scope) {
                app.sync.addMembers(id, people)
                if (history) { kotlinx.coroutines.delay(2000); people.forEach { u -> app.sync.resendShared(u, only = setOf(id), share = true) } }
            }
        }
        AlertDialog(onDismissRequest = { askHistory = null }, title = { Text(tr("Share past messages?")) },
            text = { Text(tr("The new members can get this group's earlier messages, tasks and records.")) },
            confirmButton = { TextButton({ go(true) }) { Text(tr("Yes, share past messages")) } },
            dismissButton = { TextButton({ go(false) }) { Text(tr("No, only new messages")) } })
    }
    // Remove a member (owner / admins): their open tasks in this group are handed to someone first (same rule as iPhone).
    removing?.let { who ->
        val duties = remember(app.tick, who) { app.store.taskList().filter { it.conv == id && !it.deleted && it.status != "done" && who in it.assignees } }
        var to by remember(who) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { removing = null }, title = { Text(tr("Remove %@ from the group?").replace("%@", app.store.name(who))) },
            text = { Column {
                Text(tr("They will no longer see new messages or changes in this group."), style = MaterialTheme.typography.bodySmall)
                if (duties.isNotEmpty()) {
                    Text(tr("They have %d open tasks here. Hand them over first:").replace("%d", duties.size.toString()), Modifier.padding(top = 8.dp))
                    duties.take(5).forEach { Text("• " + it.title, style = MaterialTheme.typography.bodySmall) }
                    FlowRow { conv.members.filter { it != who }.forEach { u -> FilterChip(to == u, { to = u }, { Text(if (u == me) tr("Me") else app.store.name(u)) }, Modifier.padding(end = 4.dp)) } }
                }
            } },
            confirmButton = { TextButton({
                removing = null
                app.run(scope) {
                    for (t in duties) app.sync.updateTask(t.id, "handed over to ${if (to == me) app.store.myName else app.store.name(to)}", loud = true) { p ->
                        p.put("assignees", org.json.JSONArray(t.assignees.map { if (it == who) to else it }.distinct())); listOf("assignees") }
                    app.sync.removeMember(id, who)
                }
            }, enabled = duties.isEmpty() || to.isNotEmpty()) { Text(tr(if (duties.isEmpty()) "Remove" else "Hand over & remove"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ removing = null }) { Text(tr("Cancel")) } })
    }
    if (confirmLeave) AlertDialog(onDismissRequest = { confirmLeave = false }, title = { Text("Leave “${conv.title}”?") },
        text = { if (myDuties.isNotEmpty()) Column {
            Text(tr("You have %d open tasks here. Hand them over first:").replace("%d", myDuties.size.toString()))
            myDuties.take(5).forEach { Text("• " + it.title, style = MaterialTheme.typography.bodySmall) }
            FlowRow { conv.members.filter { it != me }.forEach { u -> FilterChip(handTo == u, { handTo = u }, { Text(app.store.name(u)) }, Modifier.padding(end = 4.dp)) } }
        } },
        confirmButton = { TextButton({
            confirmLeave = false
            val to = handTo
            app.run(scope) {
                for (t in myDuties) app.sync.updateTask(t.id, "handed over to ${app.store.name(to)}", loud = true) { p ->
                    p.put("assignees", org.json.JSONArray(t.assignees.map { if (it == me) to else it }.distinct())); listOf("assignees") }
                app.sync.leave(id)
            }
            onBack()
        }, enabled = myDuties.isEmpty() || handTo.isNotEmpty()) { Text(tr(if (myDuties.isEmpty()) "Leave" else "Hand over & leave")) } },
        dismissButton = { TextButton({ confirmLeave = false }) { Text(tr("Cancel")) } })
}


/** Broadcast: one message, delivered privately to up to 200 people in each one-to-one chat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BroadcastScreen(app: AppState, onBack: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<String>().apply { addAll(app.store.prefList("broadcast.last", emptyList()).filter { app.store.contacts[it] != null }) } }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val max = 200
    Scaffold(topBar = {
        PremiumTopBar(tr("Broadcast"), onBack, actions = {
            TextButton({
                busy = true
                val list = picked.take(max).toList()
                app.store.setPref("broadcast.last", list)
                scope.launch {
                    var ok = 0
                    list.forEachIndexed { i, u ->
                        progress = "Sending ${i + 1} of ${list.size}…"
                        runCatching {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                val me = app.store.me; val d = app.sync.directID(me, u)
                                synchronized(app.store) { app.store.convs.getOrPut(d) { Conv(d, app.store.name(u), listOf(me, u)) } }
                                app.sync.sendText(d, text.trim())
                            }
                        }.onSuccess { ok++ }
                    }
                    app.toast = "Sent to $ok of ${list.size}"; busy = false; app.changed(); onBack()
                }
            }, enabled = !busy && text.isNotBlank() && picked.isNotEmpty()) { Text(if (busy) "Sending…" else "Send") }
        })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            OutlinedTextField(text, { text = it }, label = { Text(tr("Message")) }, minLines = 3, modifier = Modifier.fillMaxWidth().padding(16.dp))
            Text(tr("Each person gets it in your private chat with them and replies only to you. They can't see who else got it."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (busy) progress else "Send to ${picked.size} / $max", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton({ if (picked.isNotEmpty()) picked.clear() else picked.addAll(app.store.contacts.keys.filter { it != app.store.me }.take(max)) }) {
                    Text(if (picked.isNotEmpty()) "None" else "All")
                }
            }
            if (picked.size > max) Text("Only the first $max will get it.", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
            ContactPicker(app, picked)
        }
    }
}
