package com.jondhale.iteam

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.launch

// Settings: my details & photo, privacy, Module Store, appearance (the iPhone's three looks), bottom bar.

/** The three looks from the iPhone, plus light / dark / system. */
object LookState {
    data class Look(val id: String, val name: String, val primary: Color, val secondary: Color, val lightBg: Color, val darkBg: Color)
    val looks = listOf(
        Look("violet", "Violet (new)", Color(0xFF6C3EF4), Color(0xFFB794F6), Color(0xFFF4F2FC), Color(0xFF121022)),
        Look("prism", "Prism Glass", Color(0xFF5B5BF7), Color(0xFF00B4D8), Color(0xFFF4F5FB), Color(0xFF0E0F1A)),
        Look("zen", "Zen Calm", Color(0xFF4F7A68), Color(0xFFB59A72), Color(0xFFF5F3EE), Color(0xFF151816)),
        Look("pastel", "Pastel Breeze", Color(0xFF9C7CF4), Color(0xFFF28DB2), Color(0xFFFBF6FF), Color(0xFF1A1520)),
    )
    /** The four looks of 26 Dec 2026 (DesignsUI.kt), each with a Today, a chat look and letters of its own. */
    val designs = listOf(
        Look("loom", "Loom", Color(0xFF4A5FD0), Color(0xFF8A2F8F), Color(0xFFF8F9F8), Color(0xFF14163A)),
        Look("living", "Living Glass", Color(0xFF2A7FBF), Color(0xFF3F7F7A), Color(0xFFE2F2FB), Color(0xFF16204A)),
        Look("shape", "Shape", Color(0xFF6E4DF5), Color(0xFFFF7A5C), Color(0xFFEFEBFC), Color(0xFF150F2B)),
        Look("calm", "Calm", Color(0xFFD6336C), Color(0xFF5E6069), Color(0xFFF4F4F6), Color(0xFF141518)),
    )
    /** "loom", "living", "shape", "calm", or "" for the older looks. */
    val design: String get() = if (designs.any { it.id == look.id }) look.id else ""
    fun choose(store: Store, id: String) { look = (looks + designs).firstOrNull { it.id == id } ?: looks[0]; store.setPref("look", id) }
    /** Loom needs the right to it; asked again whenever the owner's list arrives. */
    fun checkLoom(store: Store) { if (store.pref("look") == "loom") { val ok = LoomTheme.owns(store); if (!ok && look.id == "loom") look = looks[0] else if (ok && look.id != "loom") look = designs[0] } }

    var look by mutableStateOf(looks[0])
    var mode by mutableStateOf("light")
    /** Day or night on the screen now (set where the colours are made). */
    var darkNow by mutableStateOf(false)
    private fun shade(dark: Boolean) = if (dark) when (design) { "loom" -> Color(0xFF6E82F0); "living" -> Color(0xFF4A94D8); "shape" -> Color(0xFF8A6BFF); "calm" -> Color(0xFFE8457C); else -> look.primary } else look.primary
    val primary get() = shade(darkNow)
    val secondary get() = look.secondary

    fun load(store: Store) {
        look = (looks + designs).firstOrNull { it.id == store.pref("look", "violet") && (it.id != "loom" || LoomTheme.owns(store)) } ?: looks[0]
        mode = store.pref("mode", "light")
    }
    /** Premium, Apple-like palette: grouped grey background, white cards, quiet greys; true black + graphite in dark. */
    fun scheme(dark: Boolean): ColorScheme = if (design.isNotEmpty()) designScheme(dark) else if (dark) darkColorScheme(primary = look.primary, secondary = look.secondary,
            background = Color(0xFF000000), surface = Color(0xFF000000), onBackground = Color(0xFFF5F5F7), onSurface = Color(0xFFF5F5F7),
            surfaceVariant = Color(0xFF2C2C2E), onSurfaceVariant = Color(0xFF98989F), primaryContainer = look.primary.copy(alpha = 0.28f),
            surfaceContainerLowest = Color(0xFF0A0A0B), surfaceContainerLow = Color(0xFF141416), surfaceContainer = Color(0xFF1C1C1E),
            surfaceContainerHigh = Color(0xFF1C1C1E), surfaceContainerHighest = Color(0xFF2C2C2E),
            outline = Color(0xFF48484A), outlineVariant = Color(0xFF2C2C2E))
        else lightColorScheme(primary = look.primary, secondary = look.secondary,
            background = Color(0xFFF2F2F7), surface = Color(0xFFF2F2F7), onBackground = Color(0xFF111114), onSurface = Color(0xFF111114),
            surfaceVariant = Color(0xFFE9E9EE), onSurfaceVariant = Color(0xFF6E6E73), primaryContainer = look.primary.copy(alpha = 0.12f),
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F7FA), surfaceContainer = Color.White,
            surfaceContainerHigh = Color.White, surfaceContainerHighest = Color.White,
            outline = Color(0xFFC7C7CC), outlineVariant = Color(0xFFE5E5EA))

    private fun designScheme(dark: Boolean): ColorScheme {
        val l = LoomColors.of(dark); val d = Designs.of(if (dark) design + "night" else design)
        val bg = if (dark) look.darkBg else look.lightBg; val ink = d?.ink ?: l.ink; val soft = d?.soft ?: l.soft
        val card = if (design == "living") Color(if (dark) 0xFF1E2A58 else 0xFFFFFFFF) else d?.card ?: l.card
        val hi = if (design == "living") Color(if (dark) 0xFF2A3870 else 0xFFD3E8F4) else d?.hi ?: Color(if (dark) 0xFF262A63 else 0xFFEEEFF3)
        val line = if (design == "living") Color(if (dark) 0xFF3A4A85 else 0xFFBFD8E6) else d?.line ?: l.line
        val p = shade(dark)
        return if (dark) darkColorScheme(primary = p, onPrimary = Color.White, secondary = look.secondary, background = bg, surface = bg, onBackground = ink, onSurface = ink, surfaceVariant = hi, onSurfaceVariant = soft, primaryContainer = p.copy(alpha = 0.28f),
            secondaryContainer = hi, onSecondaryContainer = ink, tertiaryContainer = hi, onTertiaryContainer = ink, surfaceContainerLowest = bg, surfaceContainerLow = card, surfaceContainer = card, surfaceContainerHigh = card, surfaceContainerHighest = hi, outline = soft, outlineVariant = line)
        else lightColorScheme(primary = p, onPrimary = Color.White, secondary = look.secondary, background = bg, surface = bg, onBackground = ink, onSurface = ink, surfaceVariant = hi, onSurfaceVariant = soft, primaryContainer = p.copy(alpha = 0.12f),
            secondaryContainer = p.copy(alpha = 0.14f), onSecondaryContainer = ink, tertiaryContainer = hi, onTertiaryContainer = ink, surfaceContainerLowest = Color.White, surfaceContainerLow = card, surfaceContainer = card, surfaceContainerHigh = card, surfaceContainerHighest = card, outline = soft, outlineVariant = line)
    }
    /** The letters of the look in use. */
    val type: androidx.compose.material3.Typography get() = if (design.isEmpty()) typography else typed.getOrPut(design) {
        val family = DesignFonts.of(design); val t = typography
        fun androidx.compose.ui.text.TextStyle.f() = copy(fontFamily = family)
        t.copy(t.displayLarge.f(), t.displayMedium.f(), t.displaySmall.f(), t.headlineLarge.f(), t.headlineMedium.f(), t.headlineSmall.f(), t.titleLarge.f(), t.titleMedium.f(), t.titleSmall.f(),
            t.bodyLarge.f(), t.bodyMedium.f(), t.bodySmall.f(), t.labelLarge.f(), t.labelMedium.f(), t.labelSmall.f()) }
    private val typed = HashMap<String, androidx.compose.material3.Typography>()

    /** Crisper type: bolder titles with tight spacing, comfortable body text. */
    val typography: androidx.compose.material3.Typography = androidx.compose.material3.Typography().let { t ->
        fun androidx.compose.ui.text.TextStyle.w(size: Int, weight: androidx.compose.ui.text.font.FontWeight, ls: Double = 0.0, lh: Int? = null) =
            copy(fontSize = size.sp, fontWeight = weight, letterSpacing = ls.sp, lineHeight = (lh ?: (size + 6)).sp)
        val B = androidx.compose.ui.text.font.FontWeight.Bold; val SB = androidx.compose.ui.text.font.FontWeight.SemiBold
        val M = androidx.compose.ui.text.font.FontWeight.Medium; val N = androidx.compose.ui.text.font.FontWeight.Normal
        t.copy(
            displaySmall = t.displaySmall.w(32, B, -0.6), headlineLarge = t.headlineLarge.w(30, B, -0.5), headlineMedium = t.headlineMedium.w(26, B, -0.4),
            headlineSmall = t.headlineSmall.w(22, SB, -0.3), titleLarge = t.titleLarge.w(20, SB, -0.3), titleMedium = t.titleMedium.w(16, SB, -0.1),
            titleSmall = t.titleSmall.w(14, SB), bodyLarge = t.bodyLarge.w(16, N, -0.1, 22), bodyMedium = t.bodyMedium.w(15, N, -0.1, 20),
            bodySmall = t.bodySmall.w(13, N, 0.0, 18), labelLarge = t.labelLarge.w(15, SB), labelMedium = t.labelMedium.w(13, M), labelSmall = t.labelSmall.w(11, M, 0.1),
        )
    }
    /** Soft, rounded shapes used across the app (cards 24dp, buttons/pills 18dp). */
    val shapes = androidx.compose.material3.Shapes(
        extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
        small = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(30.dp))
}

/** Tabs that can sit in the bottom bar between Chats and Modules. */
data class TabOption(val id: String, val title: String, val icon: ImageVector)
val tabOptions: List<TabOption> get() = (listOf(
    TabOption("approvals", "Approvals", Icons.Default.Verified),
    TabOption("dashboard", "Dashboard", Icons.Default.Dashboard),
    TabOption("myday", "My Day", Icons.Default.WbSunny),
    TabOption("views", "mini", Icons.Default.PlayCircle),
    TabOption("meetings", "Meetings", Icons.Default.Groups),
    TabOption("wallet", "Wallet", Icons.Default.Wallet),
    TabOption("tasks", "Tasks", Icons.Default.Checklist),
    TabOption("events", "Events", Icons.Default.Celebration),
    TabOption("safety", "Safety", Icons.Default.Sos),
    TabOption("care", "Care", Icons.Default.MedicalServices),
    TabOption("rooms", "Rooms", Icons.Default.Forum),
    TabOption("build", "Builder", Icons.Default.Apartment),
    TabOption("stock", "Stock", Icons.Default.Inventory2),
    TabOption("attendance", "Attendance", Icons.Default.Fingerprint),
    TabOption("finance", "Finance", Icons.Default.AccountBalanceWallet),
    TabOption("crm", "CRM", Icons.Default.Handshake),
    TabOption("society", "Society", Icons.Default.Apartment),
    TabOption("gym", "Gym", Icons.Default.FitnessCenter),
    TabOption("nearby", "Nearby", Icons.Default.NearMe),
) + BizSpecs.all.map { TabOption(it.module, it.title.substringBefore(" &").substringBefore(" Planner").substringBefore(" Desk").substringBefore(" Matters"), moduleIcon(it.module)) }).filter { !PlayCut.hides(it.id) }

/** Modules the user added from the Module Store (opt-in, like the iPhone). Shared data always shows its module. */
fun visibleModules(store: Store): List<String> {
    val added = store.prefList("modules", emptyList())
    val withData = (store.bizList().filter { !it.deleted }.map { it.module } + (if (store.buildList().any { !it.deleted }) listOf("build") else emptyList()) +
        (if (store.attList().any { !it.deleted }) listOf("attendance") else emptyList()) + (if (store.finList().any { !it.deleted }) listOf("finance") else emptyList()) +
        store.misc.values.filter { !it.deleted }.mapNotNull { when (it.s("t")) { "crml", "crmg" -> "crm"; "soc" -> "society"; "gymm" -> "gym"; else -> null } }).toSet()
    return (listOf("attendance", "finance", "crm", "society", "gym", "build") + BizSpecs.all.map { it.module }).filter { it in added || it in withData }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsTab(app: AppState, open: (Page) -> Unit) {
    var invite by remember { mutableStateOf(false) }
    var kioskPin by remember { mutableStateOf(false) }
    var restoreAsk by remember { mutableStateOf(false) }
    var webOpen by remember { mutableStateOf(false) }
    if (restoreAsk) RestoreCompanyDialog(app) { restoreAsk = false }
    if (webOpen) WebNetworkScreen(app, onAskOne = { webOpen = false; restoreAsk = true }) { webOpen = false }
    if (kioskPin) MyKioskPinDialog(app) { kioskPin = false }
    var deleteAcc by remember { mutableStateOf(false) }
    var signOut by remember { mutableStateOf(false) }
    var pinSet by remember { mutableStateOf<Boolean?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    if (deleteAcc) AlertDialog(onDismissRequest = { deleteAcc = false }, title = { Text(tr("Delete your iTeam account?")) },
        text = { Text(tr("Your profile, Nearby listing and room memberships are removed from iCloud, and all iTeam data on this phone is erased (chats, records, wallet, keys). Messages you already sent stay on the other person's phone. This can't be undone.")) },
        confirmButton = { DangerButton({
            deleteAcc = false
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { app.sync.cloudKit.modify(listOf(app.sync.cloudKit.delete("P" + app.store.me))) }
                runCatching { app.nearby.remove() }
                if (BuildConfig.RELAY) runCatching { RelayCloud(app.store).deleteMe() }
                runCatching { app.rooms.joinedRooms().forEach { app.rooms.leave(it) } }
                app.store.wipe()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    (ctx as? android.app.Activity)?.finishAffinity(); android.os.Process.killProcess(android.os.Process.myPid())
                }
            }
        }) { Text(tr("Delete")) } },
        dismissButton = { TextButton({ deleteAcc = false }) { Text(tr("Cancel")) } })
    // 21 Dec 2026: sign out so someone else can sign in on this phone. The account stays; this phone's copy is erased.
    if (signOut) AlertDialog(onDismissRequest = { signOut = false }, title = { Text(tr("Sign out of this phone?")) },
        text = { Column {
            Text(tr("Everything iTeam keeps on this phone is erased: chats, records, wallet and this phone's key. Your account is not deleted. Sign in again any time with Google or by linking your iPhone."))
            Spacer(Modifier.height(8.dp))
            Text(when (pinSet) {
                true -> tr("Your Recovery PIN is set, so your key comes back when you sign in again.")
                false -> tr("Your Recovery PIN is not set. Messages that only this phone has can't be opened after you sign in again. Set the PIN first (Settings → Backup), or save a backup.")
                else -> tr("Checking your Recovery PIN…") }, color = if (pinSet == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        } },
        confirmButton = { DangerButton({
            signOut = false
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                app.store.wipe()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    (ctx as? android.app.Activity)?.finishAffinity(); android.os.Process.killProcess(android.os.Process.myPid())
                }
            }
        }) { Text(tr("Sign out")) } },
        dismissButton = { TextButton({ signOut = false }) { Text(tr("Cancel")) } })
    val store = app.store
    Scaffold(topBar = { PremiumTopBar(tr("Settings"), null) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item {
                PersonThemed(app, app.sync.me) { ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent), modifier = Modifier.clickable { open(Page.Profile) }, leadingContent = { Avatar(store.myName, 56, photo = store.pref("photo")) },
                    headlineContent = { Text(store.myName, fontWeight = FontWeight.Bold) },
                    supportingContent = { Text(store.pref("about").ifEmpty { "Name, photo, age, mobile, email" }) }) }
                HorizontalDivider()
                // Invite — at the top so it's easy to find.
                var invitePop by remember { mutableStateOf(false) }
                if (invitePop) InvitePopup(app) { invitePop = false }
                Card(onClick = { invitePop = true }, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = LookState.primary.copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Send, null, tint = LookState.primary); Spacer(Modifier.width(12.dp))
                        Column { Text(tr("Invite friends to iTeam"), fontWeight = FontWeight.Bold); Text(tr("Share your code and win a new chat box"), style = MaterialTheme.typography.bodySmall) }
                    }
                }
                Row1(Icons.Default.QrCode, "My QR code") { invite = true }
                Row1(Icons.Default.CardGiftcard, "Rewards and themes") { open(Page.Rewards) }
                Row1(Icons.Default.Business, "Companies, roles & kiosk", "Company profile, people & roles, report, Kiosk Pro") { open(Page.Companies) }
                Row1(Icons.Default.Lock, "My kiosk PIN", "Set or change your own PIN for the company kiosk") { kioskPin = true }
                Row1(Icons.Default.Badge, "My portfolio", "Company terms, your warnings, documents asked for and your certificates") { open(Page.Portfolio) }
                Row1(Icons.Default.Storefront, "Module Store", "Add or remove modules — all free on Android") { open(Page.ModuleStore) }
                Row1(Icons.Default.Palette, "Appearance", "${LookState.look.name} · ${modeName(LookState.mode)}") { open(Page.Appearance) }
                Row1(Icons.Default.ViewWeek, "Bottom bar", store.prefList("pinned", listOf("tasks", "views")).joinToString(" · ") { id -> tabOptions.firstOrNull { it.id == id }?.title ?: id }) { open(Page.BottomBar) }
                Row1(Icons.Default.ChatBubble, "Chat bubble colour") { open(Page.BubbleColor) }
                Row1(Icons.Default.Lock, "Privacy & lock", "Fingerprint lock, photo, About, read receipts") { open(Page.Privacy) }
                Row1(Icons.Default.Lightbulb, "Request a module") { open(Page.ModuleRequest) }
                Row1(Icons.Default.Email, "Email drafts (Gmail)") { open(Page.EmailBox) }
                Row1(Icons.Default.NotificationsActive, "Company desk (kiosk)") { open(Page.Desk) }
                Row1(Icons.Default.Feedback, "Help & grievances") { open(Page.Help) }
                HorizontalDivider()
                Row1(Icons.Default.NearMe, "People & businesses nearby") { open(Page.Nearby) }
                Row1(Icons.Default.GroupAdd, "New group") { open(Page.NewGroup) }
                Row1(Icons.Default.CloudUpload, "Backup & restore", "Google Drive, OneDrive, phone — encrypted") { open(Page.BackupPage) }
                Row1(Icons.Default.Storage, "Private server & vault phone", "Your company's own server · a spare phone as vault") { open(Page.PrivateServerPage) }
                Row1(Icons.Default.AutoAwesome, "AI", AiSettings.statusText(app.store)) { open(Page.AiPage) }
                OwnerStatsRow(app) { open(Page.UserStatsPage) }
                Row1(Icons.Default.Hub, "Deven's Web Network", "Get my data back from my team's phones · daily self-check") { webOpen = true }
                // Version control: what's installed, what's newest, one tap to update.
                var latest by remember { mutableStateOf<String?>(null) }
                var checking by remember { mutableStateOf(false) }
                val ctxV = androidx.compose.ui.platform.LocalContext.current
                val scopeV = rememberCoroutineScope()
                Row1(Icons.Default.SystemUpdate, "App version ${BuildConfig.VERSION_NAME}",
                    when { checking -> "Checking…"; latest == null -> "Tap to check for updates"; latest == "" -> "You have the latest version"; else -> "Update available: $latest — tap to download" }) {
                    if (latest != null && latest != "") ctxV.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(AppVersion.updateUrl)))
                    else { checking = true; scopeV.launch {
                        latest = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppVersion.newer() ?: "" }; checking = false } }
                }
                var langOpen by remember { mutableStateOf(false) }
                val actL = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
                var curOpen by remember { mutableStateOf(false) }
                Row1(Icons.Default.Payments, tr("Country & currency"), (Currency.places.firstOrNull { it.id == Currency.region }?.let { it.flag + " " + it.country + " · " } ?: "") + Currency.code) { curOpen = true }
                if (curOpen) AlertDialog({ curOpen = false }, confirmButton = { TextButton({ curOpen = false }) { Text(tr("Done")) } }, text = { CurrencyPicker(app.store) })
                Row1(Icons.Default.Language, tr("Language"), L10n.languages.first { it.first == L10n.lang }.second + " · Hindi/Marathi partial — full in next update") { langOpen = true }
                if (langOpen) AlertDialog({ langOpen = false }, confirmButton = { PlainButton({ langOpen = false }) { Text(tr("Close")) } }, title = { Text(tr("Language")) }, text = {
                    Column { Text(tr("Hindi and Marathi are fully translated."), style = MaterialTheme.typography.bodySmall)
                        L10n.languages.forEach { (code, name) ->
                        Row(Modifier.fillMaxWidth().clickable {
                            actL?.getSharedPreferences("iteam.ui", android.content.Context.MODE_PRIVATE)?.edit()?.putString("lang", code)?.apply()
                            langOpen = false; actL?.recreate()
                        }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(L10n.lang == code, null); Spacer(Modifier.width(8.dp)); Text(name)
                        }
                    } }
                })
                var cardOpen by remember { mutableStateOf(false) }
                Row1(Icons.Default.Badge, "My business card", "Your details + iTeam QR to share") { cardOpen = true }
                if (cardOpen) BusinessCardDialog(app) { cardOpen = false }
                val guideCtx = androidx.compose.ui.platform.LocalContext.current
                Row1(Icons.Default.MenuBook, "How to use iTeam", "The illustrated user guide (PDF)") { openGuide(guideCtx) }
                Row1(Icons.Default.Archive, "Archive finished work", "Free space: finished records keep a line, their files go into an archive file") { open(Page.Archive) }
                var faqOpen by remember { mutableStateOf(false) }
                Row1(Icons.Default.Help, "Questions & answers", "Common questions about iTeam") { faqOpen = true }
                if (faqOpen) AlertDialog({ faqOpen = false }, confirmButton = { PlainButton({ faqOpen = false }) { Text(tr("Close")) } }, title = { Text(tr("Questions & answers")) }, text = {
                    LazyColumn(Modifier.heightIn(max = 480.dp)) {
                        items(FAQ_ITEMS) { (q, a) ->
                            var open by remember { mutableStateOf(false) }
                            Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp)) {
                                Text(q, fontWeight = FontWeight.SemiBold)
                                if (open) Text(a, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                            }
                            HorizontalDivider()
                        }
                    }
                })
                var permsOpen by remember { mutableStateOf(false) }
                Row1(Icons.Default.Lock, "Permissions", "Notifications, camera, microphone, location") { permsOpen = true }
                if (permsOpen) AlertDialog({ permsOpen = false }, confirmButton = { TextButton({ permsOpen = false }) { Text(tr("Done")) } },
                    title = { Text(tr("Permissions")) }, text = { PermissionsList(Modifier.heightIn(max = 460.dp)) })
                if (BuildConfig.RELAY) Row1(Icons.Default.Refresh, "Sign in with Google again", "Use this if messages stop sending") { app.signIn(app.reconnect) }
                else Row1(Icons.Default.Refresh, "Sign in with Apple ID again", "Use this if messages stop sending or say “sign in”") { app.signIn(app.reconnect) }
                if (BuildConfig.RELAY) {
                    var pinOpen by remember { mutableStateOf(false) }
                    val pinSet = remember(app.tick, pinOpen) { app.store.pref("keybox.set") == "1" }
                    Row1(Icons.Default.Key, tr("Recovery PIN"), tr(if (pinSet) "Set — your key comes back after a reinstall. Tap to change." else "Not set — if you delete iTeam, your chats lock and company data stops arriving")) { pinOpen = true }
                    if (pinOpen) RecoveryPinDialog(app) { pinOpen = false }
                    // 19 Dec 2026: this phone can use the account of the iPhone (scan a QR code with the iPhone).
                    var linkAsk by remember { mutableStateOf(false) }
                    var linkOpen by remember { mutableStateOf(false) }
                    var linked by remember { mutableStateOf(false) }
                    Row1(Icons.Default.Key, tr("Use my iPhone's account on this phone"), tr("Like WhatsApp Web: the same chats, matters and meetings as your iPhone")) { linkAsk = true }
                    if (linkAsk) AlertDialog(onDismissRequest = { linkAsk = false }, title = { Text(tr("Switch this phone to your iPhone's account?")) },
                        text = { Text(tr("The chats and records of the account this phone uses now stay on the server and on its other devices, but leave this phone.")) },
                        confirmButton = { TextButton({ linkAsk = false; linkOpen = true }) { Text(tr("Show the QR code")) } },
                        dismissButton = { TextButton({ linkAsk = false }) { Text(tr("Cancel")) } })
                    if (linkOpen) LinkWithIPhoneDialog(app.store, { linkOpen = false }) { linkOpen = false; linked = true }
                    if (linked) AlertDialog(onDismissRequest = {}, title = { Text(tr("Linked")) },
                        text = { Text(tr("iTeam closes now. Open it again to finish.")) },
                        confirmButton = { TextButton({ kotlin.system.exitProcess(0) }) { Text(tr("OK")) } })
                }
                Row1(Icons.Default.ExitToApp, "Sign out of this phone", "So someone else can sign in here. Your account stays.") {
                    signOut = true; pinSet = null; scope.launch(kotlinx.coroutines.Dispatchers.IO) { pinSet = runCatching { app.sync.recoveryPinSet() }.getOrNull() } }
                Row1(Icons.Default.PersonRemove, "Delete my account") { deleteAcc = true }
                Text(if (BuildConfig.RELAY) "Messages are end-to-end encrypted with a key that lives on this phone. With a recovery PIN, a copy locked with your PIN is kept on the server so the same key comes back after a reinstall; the server cannot open it. The iTeam relay only passes them on and deletes them once delivered — it can't read them.\n\nApp version ${BuildConfig.VERSION_NAME}" else "Messages are end-to-end encrypted with a key that lives on this phone. With a recovery PIN, a copy locked with your PIN is kept on the server so the same key comes back after a reinstall; the server cannot open it. They travel through Apple's iCloud — there is no iTeam server.\n\nApp version ${BuildConfig.VERSION_NAME}",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (invite) InviteDialog(app.sync) { invite = false }
}

@Composable
internal fun Row1(icon: ImageVector, title: String, sub: String? = null, onClick: () -> Unit) =
    ListItem(modifier = Modifier.clickable(onClick = onClick), leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(title) }, supportingContent = sub?.let { { Text(it) } }, trailingContent = { Icon(Icons.Default.ChevronRight, null) })

private fun modeName(m: String) = when (m) { "light" -> "Light"; "dark" -> "Dark"; else -> "Automatic" }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Back(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(topBar = { PremiumTopBar(title, onBack) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), content = content)
    }
}

// MARK: - My details

private fun shrinkPhoto(b: Bitmap): ByteArray {
    val side = minOf(b.width, b.height)
    val sq = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
    val out = if (side > 512) Bitmap.createScaledBitmap(sq, 512, 512, true) else sq
    return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyDetailsScreen(app: AppState, onBack: () -> Unit) {
    val s = app.store
    val ctx = LocalContext.current
    val parts = s.myName.split(" ", limit = 2)
    var first by remember { mutableStateOf(s.pref("first", parts.getOrElse(0) { "" })) }
    var last by remember { mutableStateOf(s.pref("last", parts.getOrElse(1) { "" })) }
    var age by remember { mutableStateOf(s.pref("age")) }
    var sex by remember { mutableStateOf(s.pref("sex")) }
    var mobile by remember { mutableStateOf(s.pref("mobile")) }
    var email by remember { mutableStateOf(s.pref("email")) }
    var about by remember { mutableStateOf(s.pref("about")) }
    var photo by remember { mutableStateOf(s.pref("photo")) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
            photo = E2E.b64(shrinkPhoto(bmp))
        }.onFailure { app.toast = "Couldn't read that photo" }
    }
    Back(tr("My details"), onBack) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Avatar(listOf(first, last).joinToString(" ").ifBlank { "?" }, 110, photo = photo)
                Icon(Icons.Default.PhotoCamera, null, Modifier.align(Alignment.BottomEnd).background(MaterialTheme.colorScheme.primary, CircleShape).padding(6.dp), tint = Color.White)
            }
        }
        if (photo.isNotEmpty()) TextButton({ photo = "" }, Modifier.align(Alignment.CenterHorizontally)) { Text(tr("Remove photo")) }
        OutlinedTextField(first, { first = it }, label = { Text(tr("First name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(last, { last = it }, label = { Text(tr("Last name")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        OutlinedTextField(age, { v -> age = v.filter { it.isDigit() }.take(3) }, label = { Text(tr("Age")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Text(tr("Sex"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 10.dp))
        FlowRow { listOf("Male", "Female", "Other", "Prefer not to say").forEach { o -> FilterChip(sex == o, { sex = if (sex == o) "" else o }, label = { Text(o) }, modifier = Modifier.padding(end = 6.dp)) } }
        OutlinedTextField(mobile, { mobile = it }, label = { Text(tr("Mobile")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        OutlinedTextField(email, { email = it }, label = { Text(tr("Email")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        OutlinedTextField(about, { about = it.take(140) }, label = { Text(tr("About (e.g. Available, At work)")) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        // Birthday: the day and month are shared so your chat card shows Happy birthday on the day.
        var bday by remember { mutableStateOf(s.pref("birthday.md", "")) }
        val ctxB = androidx.compose.ui.platform.LocalContext.current
        OutlinedButton({
            val now = java.util.Calendar.getInstance()
            val parts = bday.split("-").mapNotNull { it.toIntOrNull() }
            android.app.DatePickerDialog(ctxB, { _, y, m, d ->
                bday = "%02d-%02d".format(m + 1, d); s.setPref("birthday.year", y)
            }, s.pref("birthday.year", "").toIntOrNull() ?: (now.get(java.util.Calendar.YEAR) - 25),
                (parts.getOrNull(0) ?: 1) - 1, parts.getOrNull(1) ?: 1).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
        }, Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Icon(Icons.Default.Cake, null); Spacer(Modifier.width(8.dp))
            Text(if (bday.isEmpty()) tr("Add my birthday") else tr("Birthday") + ": " + runCatching {
                java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.text.SimpleDateFormat("MM-dd", java.util.Locale.US).parse(bday)!!) }.getOrDefault(bday))
        }
        Text(tr("Your name and photo are shared with people you chat with. Age, sex, mobile and email stay on this phone — they're used to fill forms in modules and are never uploaded."),
            Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({
            busy = true
            val photoChanged = photo != s.pref("photo")
            val aboutChanged = about != s.pref("about")
            listOf("first" to first.trim(), "last" to last.trim(), "age" to age, "sex" to sex, "mobile" to mobile.trim(), "email" to email.trim(), "about" to about.trim(), "photo" to photo)
                .forEach { (k, v) -> s.setPref(k, v) }
            val bdayChanged = bday != s.pref("birthday.md", "")
            s.setPref("birthday.md", bday)
            app.run(scope) {
                if (bdayChanged) runCatching { Rewards.publish(s, app.sync.cloudKit, s.pref("rewards.theme", "0").toIntOrNull() ?: 0) }
                app.sync.saveMyDetails(first, last, if (photo.isEmpty()) null else E2E.unb64(photo), photoChanged)
                if (aboutChanged) app.sync.sendAbout()
                app.toast = "Saved"
                busy = false
            }
        }, enabled = first.isNotBlank() && !busy, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) { Text(if (busy) "Saving…" else "Save") }
    }
}

// MARK: - Privacy

@Composable
fun PrivacyScreen(app: AppState, onBack: () -> Unit) {
    val s = app.store
    var contactsOnly by remember { mutableStateOf(s.prefBool("photoContactsOnly", true)) }
    var aboutContacts by remember { mutableStateOf(s.prefBool("aboutContacts", true)) }
    var receipts by remember { mutableStateOf(s.prefBool("readReceipts", true)) }
    val scope = rememberCoroutineScope()
    Back(tr("Privacy"), onBack) {
        Toggle(tr("Profile photo: only people I chat with"), "Off = anyone with your iTeam ID sees it", contactsOnly) {
            contactsOnly = it; s.setPref("photoContactsOnly", it)
            app.run(scope) { app.sync.saveMyDetails(s.pref("first"), s.pref("last"), s.pref("photo").takeIf { p -> p.isNotEmpty() }?.let { p -> E2E.unb64(p) }, true) }
        }
        Toggle(tr("Show my About to contacts"), null, aboutContacts) { aboutContacts = it; s.setPref("aboutContacts", it); app.run(scope) { app.sync.sendAbout() } }
        Toggle(tr("Read receipts"), "Off = others don't see blue ticks from you", receipts) { receipts = it; s.setPref("readReceipts", it) }
        var crashes by remember { mutableStateOf(CrashReport.enabled) }
        Toggle(tr("Send crash reports"), "Helps us fix the app. No messages are included.", crashes) { crashes = it; CrashReport.enabled = it }
        var rem by remember { mutableStateOf(s.prefBool("reminders", true)) }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var digest by remember { mutableStateOf(s.prefBool("digest", true)) }
        Toggle(tr("Daily digest at 8 am"), "One morning alert: what is stuck, due, pending or waiting for you.", digest) { digest = it; s.setPref("digest", it); runCatching { Reminders.reschedule(ctx) } }
        Toggle(tr("Reminders on this phone"), if (PlayCut.medical) "Punch-in, bills, events, meetings, tasks" else "Medicines, punch-in, bills, events, meetings, tasks", rem) { rem = it; s.setPref("reminders", it); Reminders.reschedule(ctx) }
        var lock by remember { mutableStateOf(s.prefBool("appLock", false)) }
        Toggle(tr("Lock with fingerprint / face / PIN"), "Asks when you open iTeam after 30 seconds away", lock) { lock = it; s.setPref("appLock", it) }
    }
}

@Composable
private fun Toggle(title: String, sub: String?, value: Boolean, onChange: (Boolean) -> Unit) =
    ListItem(headlineContent = { Text(title) }, supportingContent = sub?.let { { Text(it) } }, trailingContent = { Switch(value, onChange) })

// MARK: - Appearance

@Composable
fun AppearanceScreen(app: AppState, onBack: () -> Unit) {
    Back(tr("Appearance"), onBack) {
        Text(tr("Look"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        DesignLooks(app)
        LookState.looks.forEach { l ->
            val sel = LookState.look.id == l.id
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).border(if (sel) 2.dp else 1.dp, if (sel) l.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                .clickable { LookState.look = l; app.store.setPref("look", l.id) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(Brush.linearGradient(listOf(l.primary, l.secondary)), RoundedCornerShape(12.dp)))
                Spacer(Modifier.width(12.dp))
                Text(l.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                if (sel) Icon(Icons.Default.CheckCircle, null, tint = l.primary)
            }
        }
        Text(tr("Light or dark"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        Row { listOf("system", "light", "dark").forEach { m -> FilterChip(LookState.mode == m, { LookState.mode = m; app.store.setPref("mode", m) }, label = { Text(modeName(m)) }, modifier = Modifier.padding(end = 6.dp)) } }
        var sky by remember { mutableStateOf(app.store.prefBool("sky", true)) }
        var nightDark by remember { mutableStateOf(app.store.prefBool("nightDark", true)) }
        var tipsOn by remember { mutableStateOf(app.store.prefBool("tips.on", true)) }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(tr("Tips and suggestions"), fontWeight = FontWeight.SemiBold)
                Text(tr("A small pop-up now and then: a game to play, or something iTeam can do. At most one a day."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Switch(tipsOn, { tipsOn = it; app.store.setPref("tips.on", it) })
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(tr("Chat list background"), fontWeight = FontWeight.SemiBold)
                Text(tr("Sunrise, afternoon, sunset and night sky behind your chats."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Switch(sky, { sky = it; app.store.setPref("sky", it); app.changed() })
        }
        // Home screen theme: on sale on iPhone; here "Coming soon" until Play billing (owner's people can use it).
        val themesOpen = Rewards.allUnlocked(app.store)
        var homeScene by remember { mutableStateOf(app.store.pref("homeScene", "")) }
        var festive by remember { mutableStateOf(app.store.prefBool(Festive.PREF, true)) }
        val season = Festive.active()
        fun pickHome(v: String) { homeScene = v; app.store.setPref("homeScene", v); if (season) { festive = false; app.store.setPref(Festive.PREF, false) }; app.changed() }
        if (season) Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("🎄 " + tr("Christmas and New Year theme"), fontWeight = FontWeight.SemiBold)
                Text(tr("Free for everyone until 15 January. Then your own Home screen comes back."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Switch(festive, { festive = it; app.store.setPref(Festive.PREF, it); app.changed() })
        }
        Text(tr("Home screen theme") + (if (themesOpen) "" else " · " + tr("Coming soon")), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
        Text(tr("Wonders of the World, Mumbai skyline and more — changing through the day."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp)) {
            if (themesOpen) FilterChip(homeScene.isEmpty() && !(season && festive), { pickHome("") }, label = { Text(tr("Sky (free)")) }, modifier = Modifier.padding(end = 6.dp))
            SceneSpecs.walls.forEach { wl ->
                FilterChip(homeScene == wl.slug && !(season && festive), { pickHome(wl.slug) }, label = { Text(tr(wl.name)) }, enabled = themesOpen, modifier = Modifier.padding(end = 6.dp))
            }
        }
        // Wonders of the World: ten scenes from dawn to night. The whole day can be played before choosing it.
        var wonderTour by remember { mutableStateOf(false) }
        val tourPack = if (Wonders.isPack(homeScene)) homeScene else Wonders.SLUG
        if (Wonders.isPack(homeScene)) {
            Text(tr(Wonders.pack(homeScene).blurb), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            WonderStrip(homeScene)
        }
        TextButton({ wonderTour = true }) { Text("▶ " + tr(Wonders.pack(tourPack).name) + " · " + tr("Play the whole day")) }
        if (wonderTour) WonderTour(tourPack) { wonderTour = false }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(tr("Dark mode at night"), fontWeight = FontWeight.SemiBold)
                Text(tr("From 8 pm to 5 am."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Switch(nightDark, { nightDark = it; app.store.setPref("nightDark", it); app.changed() })
        }
    }
}

// MARK: - Bottom bar

@Composable
fun BottomBarScreen(app: AppState, onBack: () -> Unit) {
    var pinned by remember { mutableStateOf(app.store.prefList("pinned", listOf("tasks", "views"))) }
    Back(tr("Bottom bar"), onBack) {
        var auto by remember { mutableStateOf(app.store.prefBool("bar.auto", true)) }
        ListItem(headlineContent = { Text(tr("Arrange by my usage")) }, supportingContent = { Text(tr("The two slots fill with the modules you open most (checked once a day).")) },
            trailingContent = { Switch(auto, { auto = it; app.store.setPref("bar.auto", it) }) })
        Text(tr("Chats · two of your choice · Modules · Settings. Pick two:"), style = MaterialTheme.typography.bodyMedium)
        tabOptions.forEach { t ->
            val on = t.id in pinned
            ListItem(modifier = Modifier.clickable {
                pinned = if (on) pinned - t.id else (pinned + t.id).takeLast(2)
                app.store.setPref("pinned", pinned); app.store.setPref("bar.autoDay", (System.currentTimeMillis() / 86_400_000L).toString()); app.changed()
            }, leadingContent = { Icon(t.icon, null) }, headlineContent = { Text(t.title) },
                trailingContent = { if (on) Text("${pinned.indexOf(t.id) + 1}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) })
        }
    }
}

// MARK: - Module Store

@Composable
fun ModuleStoreScreen(app: AppState, onBack: () -> Unit, open: (Page) -> Unit) {
    var added by remember { mutableStateOf(app.store.prefList("modules", emptyList())) }
    val shown = remember(app.tick, added) { visibleModules(app.store) }
    fun toggle(id: String) {
        added = if (id in added) added - id else added + id
        app.store.setPref("modules", added); app.changed()
    }
    Back(tr("Module Store"), onBack) {
        Text(tr("Everything is free on Android. Remove only hides a module — your records stay. A module also appears when someone shares something with you in it."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        StoreRow(tr("Attendance"), "Punch in/out, leave, holidays, monthly register for your team", listOf(Color(0xFF11998E), Color(0xFF38EF7D)), Icons.Default.Fingerprint, "attendance" in shown, "attendance" in added, { toggle("attendance") }) { open(Page.Attendance) }
        StoreRow(tr("Finance"), "Income, expenses, dues, approvals — personal and company books", listOf(Color(0xFF2193B0), Color(0xFF6DD5ED)), Icons.Default.AccountBalanceWallet, "finance" in shown, "finance" in added, { toggle("finance") }) { open(Page.Finance) }
        StoreRow(tr("CRM"), "Leads, pipeline, follow-ups, quotes your client accepts", listOf(Color(0xFFFF512F), Color(0xFFDD2476)), Icons.Default.Handshake, "crm" in shown, "crm" in added, { toggle("crm") }) { open(Page.CRM) }
        StoreRow(tr("Society"), "Flats, maintenance bills, complaints, visitors, notices", listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)), Icons.Default.Apartment, "society" in shown, "society" in added, { toggle("society") }) { open(Page.Societies) }
        StoreRow(tr("Gym & Training"), "Sessions, memberships, payments, trainer requests", listOf(Color(0xFFF7971E), Color(0xFFFFD200)), Icons.Default.FitnessCenter, "gym" in shown, "gym" in added, { toggle("gym") }) { open(Page.Gym) }
        StoreRow(tr("Builder & Infra"), "Projects, units, sales, stock, machines, approvals, FSI", listOf(Color(0xFFF7971E), Color(0xFF8E2DE2)), moduleIcon("build"), "build" in shown, "build" in added, { toggle("build") }) { open(Page.Builder) }
        BizSpecs.all.forEach { s ->
            StoreRow(s.title, (listOfNotNull(s.parent?.plural) + s.children.map { it.plural }).joinToString(", "), specColors(s), moduleIcon(s.module),
                s.module in shown, s.module in added, { toggle(s.module) }) { open(Page.BizModule(s.module)) }
        }
        Text(tr(if (PlayCut.medical) "Free on every phone: chat, Tasks, mini, Events, Family Safety, Rooms and Fluffy Fight practice (Modules tab)." else "Free on every phone: chat, Tasks, mini, Events, Family Safety, Care, Rooms and Fluffy Fight practice (Modules tab)."), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun StoreRow(title: String, sub: String, colors: List<Color>, icon: ImageVector, shown: Boolean, added: Boolean, toggle: () -> Unit, open: () -> Unit) {
    ListItem(modifier = Modifier.clickable(enabled = shown, onClick = open),
        leadingContent = { Box(Modifier.size(44.dp).background(Brush.linearGradient(colors), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White) } },
        headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
        supportingContent = { Text(sub, maxLines = 2) },
        trailingContent = { if (added) OutlinedButton(toggle) { Text(tr("Remove")) } else Button(toggle) { Text(if (shown) "Add" else "Get — Free") } })
}

@OptIn(ExperimentalMaterial3Api::class)
/** Backup & restore: one encrypted file, saved wherever the user picks (Google Drive, OneDrive, phone…). */
@Composable
fun BackupScreen(app: AppState, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    var auto by remember { mutableStateOf(app.store.secret("backup.uri") != null) }
    val last = app.store.secret("backup.last")?.toLongOrNull()
    val okPass = pass.length >= 6 && pass == pass2
    val saveTo = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Kept for the daily backup, and so the service may write there after this screen is closed.
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        if (auto) { app.store.setSecret("backup.uri", uri.toString()); app.store.setSecret("backup.pass", pass) }
        // Runs in a service with a notification: it keeps going with the screen off or another app open (16 Dec 2026).
        runCatching { BackupService.start(ctx, uri, pass) }.onFailure { app.toast = "Backup could not start: ${it.message}" }
    }
    var bStatus by remember { mutableStateOf(BackupService.status) }
    var bFraction by remember { mutableStateOf(BackupService.fraction) }
    var bRunning by remember { mutableStateOf(BackupService.running) }
    LaunchedEffect(Unit) { while (true) { bStatus = BackupService.status; bFraction = BackupService.fraction; bRunning = BackupService.running; kotlinx.coroutines.delay(500) } }
    // Restore runs in a foreground service (notification with progress): it keeps going when the phone is locked or
    // another app is opened, and a copy that stopped part-way continues from where it stopped.
    val openFile = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        RestoreService.start(ctx, uri, pass)
    }
    var rStatus by remember { mutableStateOf(RestoreService.status) }
    var rFraction by remember { mutableStateOf(RestoreService.fraction) }
    LaunchedEffect(Unit) { while (true) { rStatus = RestoreService.status; rFraction = RestoreService.fraction; kotlinx.coroutines.delay(500) } }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(RestoreService.running, bRunning) { view.keepScreenOn = RestoreService.running || bRunning; onDispose { view.keepScreenOn = false } }
    Scaffold(topBar = { PremiumTopBar(tr("Backup & restore"), onBack) }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Your chats, tasks, files and keys in one encrypted file. Save it to Google Drive, OneDrive, Dropbox or your phone — you choose on the next screen."),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (last != null) Text("Last backup: ${dateText(last)} ${time(last)}" + (app.store.secret("backup.where")?.let { " · $it" } ?: "") +
                (app.store.secret("backup.size")?.toLongOrNull()?.let { " · ${it / 1_048_576} MB" } ?: ""), fontWeight = FontWeight.SemiBold)
            bStatus?.let { st ->
                ElevatedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                    Text(st, fontWeight = FontWeight.SemiBold, color = if (BackupService.lastOK == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    if (bRunning) LinearProgressIndicator(progress = { bFraction }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    if (bRunning) Text(tr("Keeps going when the phone is locked or you switch apps (see the notification)."), style = MaterialTheme.typography.labelSmall)
                } }
            }
            rStatus?.let { st ->
                ElevatedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                    Text(st, fontWeight = FontWeight.SemiBold)
                    if (RestoreService.running) LinearProgressIndicator(progress = { rFraction }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    Text(tr("Keeps going when the phone is locked or you switch apps (see the notification). If it stops, pick the same file again — it continues from where it stopped."),
                        style = MaterialTheme.typography.labelSmall)
                } }
            }
            RestoreService.resumeInfo(ctx)?.takeIf { !RestoreService.running }?.let { (bytes, _) ->
                Text("⏸ " + tr("A restore stopped part-way") + " (${bytes / 1_048_576} MB " + tr("already copied") + "). " + tr("Enter the password and pick the same file to continue."),
                    style = MaterialTheme.typography.bodySmall)
            }
            OutlinedTextField(pass, { pass = it }, label = { Text(tr("Backup password (6+ characters)")) }, singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pass2, { pass2 = it }, label = { Text(tr("Type it again")) }, singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Text(tr("⚠️ Remember this password. Without it the backup can't be opened — not even by iTeam."), style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(auto, { auto = it; if (!it) { app.store.setSecret("backup.uri", null); app.store.setSecret("backup.pass", null) } })
                Spacer(Modifier.width(10.dp)); Text(tr("Back up automatically every day"))
            }
            var incl by remember { mutableStateOf(app.store.pref("backup.include", "all")) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "Everything", "data" to "Chats & data only (no media files)").forEach { (k, n) ->
                    FilterChip(incl == k, { incl = k; app.store.setPref("backup.include", k) }, label = { Text(n) })
                }
            }
            Button({ saveTo.launch("iTeam-backup-${java.text.SimpleDateFormat("yyyy-MM-dd").format(java.util.Date())}.itb") },
                enabled = okPass && busy == null && !bRunning, modifier = Modifier.fillMaxWidth().height(52.dp)) { Icon(Icons.Default.CloudUpload, null); Spacer(Modifier.width(8.dp)); Text(tr("Back up now")) }
            OutlinedButton({ openFile.launch(arrayOf("*/*")) }, enabled = pass.length >= 6 && busy == null, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Icons.Default.Restore, null); Spacer(Modifier.width(8.dp)); Text(tr("Restore from a backup"))
            }
            Text(tr("Where is my backup? In the app and account you pick on the next screen, under the name iTeam-backup-(date).itb. With Google Drive, the file appears only after Drive itself has uploaded it: open Drive, check you are in the same Google account, and wait until the upload finishes. For a large backup, \"Chats & data only\" is much smaller and faster."), style = MaterialTheme.typography.bodySmall)
            Text(tr("Restoring replaces everything on this phone with the backup. Enter the backup's password above first."), style = MaterialTheme.typography.bodySmall)
            busy?.let { Text(it, fontWeight = FontWeight.SemiBold); LinearProgressIndicator({ progress }, Modifier.fillMaxWidth()) }
        }
    }
}


/** One wording, used everywhere a person adds or opens files. */
object FileKeep {
    const val short = "Files stay on the server for 45 days. Each phone keeps its own copy once the file is opened there — open important files within 45 days on every phone that needs them."
    const val full = "• When you open a file, this phone keeps its own copy. It opens from the phone after that — even after 45 days and without internet.\n" +
        "• Files stay on the server for 45 days. A phone that never opened a file in that time can't download it any more.\n" +
        "• A copy on a phone is lost if you clear iTeam's storage, uninstall iTeam or move to a new phone (a backup keeps chats, not files).\n" +
        "• For anything important, open it in time on each phone."
}

val FAQ_ITEMS = listOf(
    "How long are files kept? What if I don't open them?" to FileKeep.full,
    "How do I add someone?" to "Chats → ＋ → show your QR code, scan theirs, or share your invite link. They tap it and you're connected.",
    "Can I chat with iPhone users?" to "Yes. The iPhone user turns on Settings → Talk to Android users once. Then add each other by QR or link.",
    "A message didn't arrive after someone reinstalled iTeam" to "Their phone made a new security key. Add them again with their QR code or link — new messages will then work. Old messages on a deleted app can't come back without a backup.",
    "Are my chats private?" to "Yes. Messages and files are end-to-end encrypted on your phone. Nobody else — not even iTeam — can read them.",
    "How do I back up?" to "Settings → Backup & restore: encrypted with your password to Google Drive, OneDrive or the phone. Turn on daily backup.",
    "I got a new phone — how do I get my chats?" to "Install iTeam, sign in with the same Google account, then Settings → Backup & restore → Restore and enter your password.",
    "How do I update iTeam?" to "When 'Update available' shows above your chats, tap it, or open iteamchat.in/get.html. Your chats stay.",
    "How does attendance with QR and selfie work?" to "The owner sets Punch rules. Employees open Attendance → Punch in, scan the QR and take a selfie.",
    "How do I leave a company?" to "Attendance → your company → Resign. You leave its chats and stop punching; your past records stay.",
    "Notifications are late or missing" to "Settings → Permissions → allow Notifications, and turn off battery optimisation for iTeam in phone settings.",
    "How do I report a problem?" to "Write to deven86@me.com.",
)

/** My business card: details + iTeam QR, shared as an image. */
@Composable
fun BusinessCardDialog(app: AppState, onDone: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val st = app.store
    var title by remember { mutableStateOf(st.pref("card.title", "")) }
    var company by remember { mutableStateOf(st.pref("card.company", "")) }
    var phone by remember { mutableStateOf(st.pref("card.phone", "")) }
    var email by remember { mutableStateOf(st.pref("card.email", "")) }
    fun save() { st.setPref("card.title", title); st.setPref("card.company", company); st.setPref("card.phone", phone); st.setPref("card.email", email) }
    fun render(): android.graphics.Bitmap {
        val w = 1050; val h = 630
        val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF6C3EF4.toInt(), 0xFFB794F6.toInt(), android.graphics.Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 60f, 60f, p)
        p.shader = null; p.color = android.graphics.Color.WHITE
        var y = 110f
        fun line(t: String, size: Float, bold: Boolean = false) {
            if (t.isBlank()) return
            p.textSize = size; p.typeface = if (bold) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
            c.drawText(t, 60f, y, p); y += size * 1.35f
        }
        line(st.myName.ifBlank { st.name(st.me) }, 64f, true); line(title, 38f); line(company, 40f, true); y += 20f
        line(phone, 34f); line(email, 34f)
        p.textSize = 28f; c.drawText(tr("Chat with me on iTeam"), 60f, h - 50f, p)
        runCatching {
            val qr = com.journeyapps.barcodescanner.BarcodeEncoder().encodeBitmap(app.sync.inviteLink(), com.google.zxing.BarcodeFormat.QR_CODE, 320, 320)
            p.color = android.graphics.Color.WHITE
            c.drawRoundRect(w - 400f, 140f, w - 60f, 480f, 30f, 30f, p)
            c.drawBitmap(qr, w - 390f, 150f, null)
        }
        return b
    }
    AlertDialog(onDone, title = { Text(tr("My business card")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text(tr("Title (e.g. Advocate, Director)")) }, singleLine = true)
            OutlinedTextField(company, { company = it }, label = { Text(tr("Company / firm")) }, singleLine = true)
            OutlinedTextField(phone, { phone = it }, label = { Text(tr("Phone")) }, singleLine = true)
            OutlinedTextField(email, { email = it }, label = { Text(tr("Email")) }, singleLine = true)
            Text(tr("The QR adds you on iTeam."), style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton({
        save()
        runCatching {
            val f = java.io.File(ctx.cacheDir, "business-card.png"); f.outputStream().use { render().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/png")
                .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share business card"))
        }
        onDone()
    }) { Text(tr("Share")) } }, dismissButton = { TextButton({ save(); onDone() }) { Text(tr("Save")) } })
}


/** Android version control: newest APK info from the install page's release (version.json: code, name, min). */
object AppVersion {
    private const val URL = "https://iteamchat.in/version.json"
    @Volatile var minCode = 0; private set
    /** Newer version name, or null if this is the newest (or offline). Also reads the minimum supported version. */
    /** Where updates come from: Google Play for the Play build, the website for the sideload APK. */
    val updateUrl get() = if (BuildConfig.PLAY) "https://play.google.com/store/apps/details?id=" + BuildConfig.APPLICATION_ID else "https://iteamchat.in/get.html"
    /** Minimum Android version set by the owner from the Owner panel (admin config "minAndroidCode"). */
    @Volatile var configMin = 0
    fun newer(): String? = if (BuildConfig.PLAY) null else runCatching {
        val j = org.json.JSONObject(java.net.URL(URL).readText())
        minCode = j.optInt("min", 0)
        j.optString("name").takeIf { j.optInt("code") > BuildConfig.VERSION_CODE }
    }.getOrNull()
    /** Website APK: the website's minimum or the owner's; Play build: only the owner's (Play hosts the update). */
    val mustUpdate get() = maxOf(if (BuildConfig.PLAY) 0 else minCode, configMin) > BuildConfig.VERSION_CODE
}


/** "How to use iTeam": the user guide PDF that ships inside the app, opened in the phone's PDF viewer. */
fun openGuide(ctx: android.content.Context) {
    runCatching {
        val out = java.io.File(java.io.File(ctx.cacheDir, "open").also { it.mkdirs() }, "iTeam-guide.pdf")
        ctx.assets.open("guide/iTeamGuide.pdf").use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", out)
        ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION), "How to use iTeam").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { android.widget.Toast.makeText(ctx, "No app to open PDF files was found on this phone.", android.widget.Toast.LENGTH_LONG).show() }
}


/** After a reinstall: ask the company's owner or an admin to send my company data again (same as the iPhone). */
@Composable
fun RestoreCompanyDialog(app: AppState, onClose: () -> Unit) {
    val contacts = remember(app.tick) { app.store.contactList().filter { it.userID != app.store.me } }
    var picked by remember { mutableStateOf(setOf<String>()) }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Restore company data")) }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            Text(tr("Lost your data after deleting or reinstalling iTeam? The company's owner and admins still have it. Pick one of them — their phone sends your company data back automatically when it next opens."),
                style = MaterialTheme.typography.bodySmall)
            if (contacts.isEmpty()) Text(tr("Add your owner or admin first: Chats → + → scan their iTeam code or open their invite link."), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp))
            contacts.forEach { c ->
                Row(Modifier.fillMaxWidth().clickable { picked = if (c.userID in picked) picked - c.userID else picked + c.userID }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(c.userID in picked, null); Spacer(Modifier.width(8.dp)); Text(c.name)
                }
            }
            Text(tr("What comes back: the company, your profile there, your attendance days, leaves and roster, and the groups you share. Private chats from before the reinstall can't be read again — they were locked with your old key."),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
    }, confirmButton = { TextButton(enabled = picked.isNotEmpty(), onClick = {
        val who = picked
        app.bg { who.forEach { u -> runCatching { app.sync.sendText(app.sync.ensureDirect(u), RESTORE_ASK) } } }
        app.toast = tr("Asked — the data arrives when their phone syncs"); onClose()
    }) { Text(tr("Ask for my company data")) } }, dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}


/** Settings → Deven's Web Network: what it is, getting my data back, and what happened (same as the iPhone). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebNetworkScreen(app: AppState, onAskOne: () -> Unit, onDone: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(5000); tick++ } }
    val s = app.store
    val recovering = remember(tick, app.tick) { Web.recovering(s) }
    val helpers = remember(tick, app.tick) { Web.helpers(s) }
    FullPage(onDone, look = null) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(topBar = { PremiumTopBar(tr("Deven's Web Network"), onDone) }) { pad ->
                Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(shape = RoundedCornerShape(22.dp)) { Column(Modifier.padding(16.dp)) {
                        Text("🕸️ " + tr("Your team's phones protect each other"), fontWeight = FontWeight.Bold)
                        Text(tr("iTeam has no server. Every phone keeps the part of the company's data its person may see. If a phone loses its data — even the owner's — the other phones put it back. Once a day the owner's and admins' phones also compare what they hold and fill each other's gaps."),
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    } }
                    Card(shape = RoundedCornerShape(22.dp)) { Column(Modifier.padding(16.dp)) {
                        Text(tr("Get my data back"), fontWeight = FontWeight.Bold)
                        if (recovering) {
                            val hours = maxOf(1, ((Web.recoverUntil(s) - System.currentTimeMillis()) / 3_600_000L).toInt())
                            Text("🔄 " + tr("Getting your data back") + " — $hours h", color = Brand, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                            Text(tr("People asked") + ": ${Web.asked(s).size}  ·  " + tr("Phones that answered") + ": ${helpers.length()}")
                            Text(tr("Items put back") + ": ${Web.received(s)}", fontWeight = FontWeight.SemiBold)
                            helpers.keys().asSequence().toList().sortedByDescending { helpers.optInt(it) }.take(12).forEach { u ->
                                Text("• ${s.name(u)} — ${helpers.optInt(u)}", style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton({ app.sync.webStopRecovery(); tick++ }, Modifier.padding(top = 8.dp), shape = RoundedCornerShape(50)) { Text(tr("Stop accepting copies now")) }
                        } else {
                            Button({ confirm = true }, Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(50)) { Text(tr("Get my data back from my team")) }
                        }
                        Text(tr("Use this after a reinstall, a new phone or an old backup. Your teammates' phones answer by themselves when they are online; data keeps arriving for up to two days. For those 48 hours this phone accepts copies of your shared data from any teammate. Photos and files older than 45 days, Notes to self and personal Finance are on no other phone — they come back only from your own backup."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    } }
                    Card(shape = RoundedCornerShape(22.dp)) { Column(Modifier.padding(16.dp)) {
                        Text(tr("Daily self-check"), fontWeight = FontWeight.Bold)
                        val last = remember(tick) { s.pref("web.lastCheck", "0").toLongOrNull() ?: 0L }
                        Text(tr("Last check") + ": " + (if (last > 0) dateText(last) + " " + time(last) else tr("Not yet")), modifier = Modifier.padding(top = 6.dp))
                        val healed = s.pref("web.lastHealed", "0").toIntOrNull() ?: 0
                        if (healed > 0) Text(tr("Records sent to fill a gap") + ": $healed")
                        OutlinedButton({ app.bg { app.sync.webDailyCheck(force = true) }; app.toast = tr("Checking…"); tick++ }, Modifier.padding(top = 8.dp), shape = RoundedCornerShape(50)) { Text(tr("Check now")) }
                        Text(tr("For companies where you are the owner or an admin: attendance and company finance are compared with the other owner / admins, and only the missing records are sent."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    } }
                    TextButton(onAskOne) { Text(tr("Ask one person (older app versions)")) }
                }
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(tr("Get my data back from my team?")) },
        text = { Text(tr("iTeam quietly asks everyone you know on iTeam. For 48 hours this phone accepts copies of your shared data from any of them.")) },
        confirmButton = { TextButton({ confirm = false; app.sync.webStartRecovery(); app.bg { app.sync.webAskEveryone() }; tick++ }) { Text(tr("Ask my team")) } },
        dismissButton = { TextButton({ confirm = false }) { Text(tr("Cancel")) } })
}


/** Set or change the recovery PIN (see KeyBox). */
@Composable
fun RecoveryPinDialog(app: AppState, onClose: () -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val hide = androidx.compose.ui.text.input.PasswordVisualTransformation()
    AlertDialog(onDismissRequest = { if (!busy) onClose() }, title = { Text(tr("Recovery PIN")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(tr("Choose a PIN of 6 or more digits or letters. If you delete iTeam or change phone, sign in and enter this PIN: your same security key comes back, so chats open and attendance keeps arriving."), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(a, { a = it; msg = null }, label = { Text(tr("New PIN")) }, singleLine = true, visualTransformation = hide, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            OutlinedTextField(b, { b = it; msg = null }, label = { Text(tr("Type it again")) }, singleLine = true, visualTransformation = hide, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            Text(tr("iTeam cannot see or reset this PIN. Write it down. A longer PIN with letters is safer. If you forget it, you start with a new key, as before."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            msg?.let { Text(tr(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (busy) Text(tr("Saving… this takes a few seconds."), style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton({
        if (a != b) { msg = "The two PINs are not the same"; return@TextButton }
        if (!KeyBox.okPin(a)) { msg = "Use at least 6 characters, not all the same"; return@TextButton }
        busy = true
        scope.launch {
            val p = a
            val err = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.sync.setRecoveryPin(p) } }.exceptionOrNull()
            busy = false
            if (err == null) { app.toast = tr("Recovery PIN saved"); onClose() } else msg = err.message ?: "Couldn't save. Check the internet and try again."
        }
    }, enabled = a.length >= 6 && b.isNotEmpty() && !busy) { Text(tr("Save")) } },
    dismissButton = { TextButton(onClose, enabled = !busy) { Text(tr("Cancel")) } })
}
