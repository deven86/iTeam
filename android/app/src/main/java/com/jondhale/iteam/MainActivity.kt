package com.jondhale.iteam

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val Brand: Color get() = LookState.primary
val Teal: Color get() = LookState.secondary

class MainActivity : androidx.fragment.app.FragmentActivity() {
    /** Fingerprint / face / PIN lock (Settings → Privacy). */
    private var locked = mutableStateOf(false)
    private var stoppedAt = 0L
    private fun lockOn() = Store.opened()?.prefBool("appLock", false) ?: false
    /** False while the data file is still being read at a cold start (see onCreate). */
    private var ready = mutableStateOf(Store.opened() != null)
    private fun unlock() {
        val prompt = androidx.biometric.BiometricPrompt(this, androidx.core.content.ContextCompat.getMainExecutor(this),
            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) { locked.value = false }
            })
        val info = androidx.biometric.BiometricPrompt.PromptInfo.Builder().setTitle("Unlock iTeam")
            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
        runCatching { prompt.authenticate(info) }.onFailure { locked.value = false }
    }
    override fun onStop() {
        super.onStop(); stoppedAt = System.currentTimeMillis()
        Store.opened()?.flushSoon()      // Android may close the app any time after this: write now (in the background, so leaving never stalls)
    }
    override fun onStart() {
        super.onStart()
        if (lockOn() && (stoppedAt == 0L || System.currentTimeMillis() - stoppedAt > 30_000)) { locked.value = true; unlock() }
    }

    private var openConv = mutableStateOf<String?>(null)
    private var pastedInvite = mutableStateOf<String?>(null)
    private var signInTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashReport.install(this)
        runCatching { DeviceAi.install() }   // the phone's own AI, where it has one
        L10n.load(this, getSharedPreferences("iteam.ui", MODE_PRIVATE).getString("lang", "en") ?: "en")
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        // The data file is read off the screen's thread (16 Dec 2026). It used to be read right here: with a lot of
        // data the phone showed the start picture for 20 seconds and then "iTeam isn't responding".
        if (ready.value) afterStore(cold = false)
        else Thread({
            val ok = runCatching { Store.get(applicationContext) }.isSuccess
            runOnUiThread { if (!isDestroyed) { if (ok) afterStore(cold = true) else openFailed.value = true } }
        }, "iteam-open").start()
        setContent {
            if (!ready.value) {
                // Shown only while the data is read; a second or two on most phones.
                MaterialTheme { Surface(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Logo(); Spacer(Modifier.height(18.dp))
                    if (openFailed.value) Text(tr("iTeam could not open its data on this phone. Restart the phone and open iTeam again."), Modifier.padding(horizontal = 32.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    else { CircularProgressIndicator(); Spacer(Modifier.height(12.dp)); Text(tr("Opening your data…")) }
                } } }
            } else {
            // Dark mode at night (8 pm – 5 am), unless turned off in Settings → Appearance.
            var night by remember { mutableStateOf(dayPart() == 3) }
            LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000); val n = dayPart() == 3; if (n != night) night = n } }
            val nightDark = night && Store.get(this).prefBool("nightDark", true)
            val dark = nightDark || when (LookState.mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            SideEffect { if (LookState.darkNow != dark) LookState.darkNow = dark }
            // The four looks reach up behind the clock and down behind the buttons; the older looks keep their black strips.
            val whole = LookState.design.isNotEmpty(); val bars = LookState.scheme(dark); val wasWhole = remember { mutableStateOf(false) }
            SideEffect { if (whole || wasWhole.value) { wasWhole.value = whole; val w = window
                @Suppress("DEPRECATION") run { w.statusBarColor = if (whole) bars.background.toArgb() else android.graphics.Color.BLACK; w.navigationBarColor = if (whole) bars.surfaceContainer.toArgb() else android.graphics.Color.BLACK }
                androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).let { it.isAppearanceLightStatusBars = whole && !dark; it.isAppearanceLightNavigationBars = whole && !dark } } }
            MaterialTheme(colorScheme = LookState.scheme(dark), shapes = LookState.shapes, typography = LookState.type) {
                Surface(Modifier.fillMaxSize()) {
                    // SheetRoot: the forms ("sheets") are drawn in this window, above the page (see Premium.kt).
                    SheetRoot {
                        if (locked.value) Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Logo(); Spacer(Modifier.height(16.dp)); Button({ unlock() }) { Text(tr("Unlock")) }
                        } else App(Store.get(this), openConv, pastedInvite, signInTick, openSignIn)
                    }
                }
            }
            }
        }
    }

    private val openFailed = mutableStateOf(false)
    /** Everything that needs the data, once it is in memory. [cold] = it was read just now, in the background. */
    private fun afterStore(cold: Boolean) {
        val store = Store.get(this)
        Probe.start(this, store)      // test builds in the emulator only; ignored by the app people install
        PollWorker.schedule(this)
        // The daily backup, when one is due: started here because Android lets a foreground service start only while
        // the app is open (16 Dec 2026).
        runCatching { BackupService.autoIfDue(this) }
        Push.register(this)
        handle(intent)
        LookState.load(store)
        // onStart ran before the data was there, so the app lock is asked for here.
        if (cold && lockOn()) { locked.value = true; unlock() }
        ready.value = true
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); if (ready.value) handle(intent) }
    private val openSignIn = mutableStateOf(false)
    private fun handle(i: Intent?) {
        i?.getStringExtra("conv")?.let { openConv.value = it }
        if (i?.getBooleanExtra("approvals", false) == true) openConv.value = "@approvals"
        if (i?.getBooleanExtra("signin", false) == true) openSignIn.value = true
        i?.data?.toString()?.takeIf { it.startsWith("iteam://add") }?.let { pastedInvite.value = it }
        // A scanned code: iteam://task/<id>, iteam://item/build/<id>, iteam://open/<module>.
        i?.data?.toString()?.takeIf { it.startsWith("iteam://task/") || it.startsWith("iteam://item/") || it.startsWith("iteam://open/") }?.let { openConv.value = "@link:$it" }
        // Back from Apple ID sign-in in the browser.
        i?.data?.toString()?.let { u ->
            val t = android.net.Uri.parse(u).getQueryParameter("ckWebAuthToken")
                ?: Regex("ckWebAuthToken=([^&#]+)").find(u)?.groupValues?.get(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") }
            if (t != null) { Store.get(this).webToken = t; signInTick.intValue++ }
        }
    }
}

/** Everything the screens share. */
class AppState(val store: Store, val sync: Sync) {
    val rooms = Rooms(store, sync.cloudKit)
    val nearby = Nearby(store, sync.cloudKit)
    var tick by mutableIntStateOf(0)
    val fastUntil = mutableLongStateOf(0L)
    val nextPoll = mutableLongStateOf(0L)
    /** How many files are being fetched to open right now (shows "Opening…"). */
    val opening = androidx.compose.runtime.mutableIntStateOf(0)
    /** When the live line to the server last answered (0 = not working: fall back to the 8-second check). */
    val liveAt = mutableLongStateOf(0L)
    var toast by mutableStateOf<String?>(null)
    /** Set when the Apple ID sign-in expired: a banner on every screen offers "Sign in again". */
    var reconnect by mutableStateOf<String?>(null)
    var signIn: (String?) -> Unit = {}
    fun changed() { tick++ }
    init { sync.onLocalChange = { tick++ } }
    fun hurry() { fastUntil.longValue = System.currentTimeMillis() + 90_000; nextPoll.longValue = System.currentTimeMillis() + 2_000 }
}

/** Work started from a screen runs in the app's own scope, not the screen's: a form closes the moment Save is
 *  pressed (and a new record's page opens), which used to cancel the screen's scope while the save was still
 *  running. The save itself finished, but the refresh after it was skipped and the error box said
 *  "The coroutine scope left the composition" (seen in the emulator, 10 Dec 2026). */
private val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)

/** Opens an attachment anywhere outside chat: "Opening…" shows while it is fetched and unlocked. */
@Suppress("UNUSED_PARAMETER")
fun AppState.openFile(scope: kotlinx.coroutines.CoroutineScope, ctx: android.content.Context, att: Att) {
    opening.intValue++
    // The app's own scope: the file still opens if the screen that asked was left meanwhile.
    appScope.launch {
        try {
            val f = withContext(Dispatchers.IO) { Media.load(ctx, sync.cloudKit, att) }
            Media.open(ctx, f, att)
        } catch (e: Exception) { toast = e.message ?: tr("Couldn't open that file") }
        finally { opening.intValue = (opening.intValue - 1).coerceAtLeast(0) }
    }
}

/** Runs [block] off the main thread and shows any error. It always runs to the end ([scope] is kept for the callers). */
@Suppress("UNUSED_PARAMETER")
fun AppState.run(scope: kotlinx.coroutines.CoroutineScope, block: suspend () -> Unit) {
    appScope.launch {
        try { withContext(Dispatchers.IO) { block() }; changed() }
        catch (e: AuthNeeded) { reconnect = e.redirectURL; toast = if (BuildConfig.RELAY) "Signed out — tap “Sign in again” at the top" else "Apple ID sign-in expired — tap “Sign in again” at the top" }
        catch (e: Exception) { toast = e.message ?: "Something went wrong" }
    }
}

@Composable
fun App(store: Store, openConv: MutableState<String?>, pastedInvite: MutableState<String?>, signInTick: MutableIntState, openSignIn: MutableState<Boolean>) {
    val cloud = remember { newCloud(store) }
    val sync = remember { Sync(store, cloud) }
    val app = remember { LawPro.load(store); AppState(store, sync) }
    LaunchedEffect(store.me) { if (store.me.isNotEmpty()) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { CrashReport.sendPending(store, cloud) } }
    // Once this phone has its key, chats open straight away — even before iCloud reconnects.
    var signedIn by remember { mutableStateOf(store.me.isNotEmpty() && store.identity != null) }
    var authURL by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle

    if (!cloud.configured) {
        Centered(tr("This build has no CloudKit token yet.\n\nAdd the CK_API_TOKEN secret on GitHub and run the Android APK workflow again.")); return
    }
    // Sign-in opens in the real browser (Apple blocks it inside web views); the app reopens with the token.
    LaunchedEffect(authURL) {
        authURL?.let { u -> if (u.isNotEmpty()) ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u))) }
    }
    val scope0 = rememberCoroutineScope()
    // Opens Apple's sign-in page; if we don't have a link (or it's stale), ask CloudKit for a fresh one.
    app.signIn = { url ->
        if (!url.isNullOrEmpty()) authURL = url
        else scope0.launch {
            val fresh = withContext(Dispatchers.IO) { runCatching { cloud.signInURL() }.getOrDefault("") }
            if (fresh.isNotEmpty()) authURL = fresh else app.toast = "Couldn't reach Apple. Check the internet and try again."
        }
    }
    if (BuildConfig.RELAY) app.signIn = { _ ->
        scope0.launch {
            try {
                val t = googleIdToken(ctx as android.app.Activity)
                withContext(Dispatchers.IO) { RelayCloud(store).login(t) }
                app.reconnect = null; error = null; app.nextPoll.longValue = 0; app.tick++
            } catch (e: Exception) { app.toast = e.message ?: "Google sign-in didn't finish" }
        }
    }
    LaunchedEffect(signInTick.intValue) {
        if (signInTick.intValue > 0) { authURL = null; app.reconnect = null; error = null; app.nextPoll.longValue = 0; app.tick++ }
    }
    LaunchedEffect(Unit) { if (openSignIn.value) { openSignIn.value = false; app.signIn(null) } }
    if (authURL != null) {
        Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(); Spacer(Modifier.height(16.dp))
            Text(tr("Sign in with your Apple ID in the browser that just opened. You'll come back here automatically."), textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Button({ authURL?.let { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(it))) } }) { Text(tr("Open sign-in again")) }
            TextButton({ authURL = null; app.tick++ }) { Text(tr("Cancel")) }
        }
        return
    }
    if (!signedIn) {
        SignInScreen(store, sync, onAuth = { authURL = it }, onDone = { signedIn = true; Push.register(ctx); app.nextPoll.longValue = 0; app.tick++ }, tick = app.tick); return
    }
    if (store.me.isNotEmpty() && store.me in app.rooms.banned) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🚫", style = MaterialTheme.typography.displayMedium)
            Text(tr("Your iTeam account is suspended"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text(app.rooms.banReasons[store.me]?.ifEmpty { null } ?: "It broke iTeam's rules.")
            Spacer(Modifier.height(10.dp))
            Text(tr("If you think this is a mistake, write to deven86@me.com."), style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    var mustUpdate by remember { mutableStateOf(false) }
    val ctxP = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppVersion.newer(); runCatching { app.rooms.loadBans() } }
        mustUpdate = AppVersion.mustUpdate
        if (mustUpdate) PlayUpdate.start(ctxP)   // Play installs: Google's full-screen update straight away
    }
    if (mustUpdate && !Probe.on) {
        val ctxU = androidx.compose.ui.platform.LocalContext.current
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("⬆️", style = MaterialTheme.typography.displayMedium)
            Text(tr("Please update iTeam"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(tr("This version is too old to keep chatting safely. Your chats stay after updating."))
            Spacer(Modifier.height(16.dp))
            Button({ if (!PlayUpdate.start(ctxU)) ctxU.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(AppVersion.updateUrl))) }) { Text(tr(if (BuildConfig.PLAY) "Update on Google Play" else "Download the update")) }
        }
        return
    }
    var setupDone by remember { mutableStateOf(store.pref("onboard.done", "") == "1") }
    if (!setupDone) { WelcomeSetup(store) { store.setPref("onboard.done", "1"); setupDone = true }; return }

    // Live line (iTeam Next): one request stays open on the server and returns the moment a message arrives,
    // so it shows in under a second instead of waiting for the next timed check.
    LaunchedEffect(signedIn) {
        if (!signedIn || !BuildConfig.RELAY) return@LaunchedEffect
        val relay = sync.cloudKit as? RelayCloud ?: return@LaunchedEffect
        var lastSeq = -1L; var stuck = 0
        while (true) {
            if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) || store.me.isEmpty()) { delay(1000); continue }
            val got = try { withContext(Dispatchers.IO) { relay.waitForNew(50) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { delay(6000); null }
            if (got != null) app.liveAt.longValue = System.currentTimeMillis()
            if (got == true) {
                // The same message announced again and again means the check could not fetch it: slow down.
                if (relay.cursor == lastSeq) { stuck++; if (stuck >= 3) { delay(10_000); stuck = 0 } } else { stuck = 0; lastSeq = relay.cursor }
                app.nextPoll.longValue = 0
                // Give the check a moment to fetch it, so this loop does not ask again for the same message.
                var n = 0; while (app.nextPoll.longValue == 0L && n < 80) { delay(50); n++ }
                delay(50)   // the check has fetched it, so the next wait starts after it (this pause was 300 ms)
            }
        }
    }

    // Checks the mailbox only while the app is on screen: every 3 s just after you chat, otherwise every 8 s.
    // In the background Android's worker checks every 15 minutes.
    LaunchedEffect(signedIn) {
        var wasActive = false
        var roomsAt = 0L
        var lastTick = 0L
        var shownError: String? = null
        withContext(Dispatchers.IO) { app.rooms.loadBans(); runCatching { LookState.checkLoom(store) }; runCatching { store.pruneAttPhotos() } }
        while (true) {
            val active = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            val now = System.currentTimeMillis()
            if (active && (!wasActive || now >= app.nextPoll.longValue)) {
                val wait = try {
                    val n = withContext(Dispatchers.IO) { sync.poll() }
                    // Business Autopilot (20 Dec 2026): answers and follow-ups while iTeam is open, at most once a minute.
                    if (Autopilot.on(store) && System.currentTimeMillis() - Autopilot.lastRun > 45_000)
                        Thread { runCatching { if (Autopilot.run(sync) > 0) app.nextPoll.longValue = 0 } }.start()
                    Notify.show(ctx, n)
                    if (sync.changed) app.tick++
                    // 20 Dec 2026: the widget and the reminders are brought up to date after the screen has the new
                    // message, not before (every arriving message used to wait for both).
                    withContext(Dispatchers.IO) { runCatching { ITeamWidget.update(ctx) }; runCatching { Reminders.reschedule(ctx) } }
                    if (now - roomsAt > 30_000) { roomsAt = now; if (withContext(Dispatchers.IO) { runCatching { app.rooms.pollDMs() }.getOrDefault(0) } > 0) app.tick++ }
                    error = null; app.reconnect = null
                    // With the live line open the timer is only a safety net; without it, as before.
                    // The check stopped early because a lot is waiting: go on at once.
                    if (sync.cloudKit.moreWaiting) 400L
                    else if (System.currentTimeMillis() < app.fastUntil.longValue) 3_000L else if (System.currentTimeMillis() - app.liveAt.longValue < 90_000) 25_000L else 8_000L
                } catch (e: AuthNeeded) { app.reconnect = e.redirectURL; 60_000L
                } catch (e: Exception) { error = e.message ?: "No connection"; 15_000L }
                // A message that arrived during this check asks for the next one at once.
                app.nextPoll.longValue = System.currentTimeMillis() + wait
                // Every tick makes each open screen read its lists again (the stutter). When the check brought nothing
                // new there is nothing to redraw; once a minute is enough for times shown on screen.
                val nowT = System.currentTimeMillis()
                if (error != shownError || nowT - lastTick > 60_000) { shownError = error; lastTick = nowT; app.tick++ }
            }
            wasActive = active
            // Up to a quarter of a second, but at once when the live line says something arrived (it sets nextPoll
            // to 0): a new message used to wait out the rest of the quarter second first.
            var waited = 0
            while (waited < 5 && !(active && app.nextPoll.longValue == 0L)) { delay(50); waited++ }
        }
    }

    val status = StatusInfo(null, error, store.lastSync, { url -> app.signIn(url) }, waiting = remember(app.tick, error) { store.outbox.size + (java.io.File(store.dir, "outbox").list()?.size ?: 0) })
    Column(Modifier.fillMaxSize()) {
        app.reconnect?.takeIf { !Probe.on }?.let { r ->      // (not in the emulator walk-through: it has no account)
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (BuildConfig.RELAY) "Signed out — messages are paused." else "Apple ID sign-in expired — messages are paused.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Button({ app.signIn(r) }) { Text(tr("Sign in again")) }
                }
            }
        }
        Box(Modifier.weight(1f)) { Home(app, status, openConv, pastedInvite) }
    }
    InAppShareDialog(app)
    // A file is being fetched and opened (15 Dec 2026): say so, instead of nothing happening for a few seconds.
    if (app.opening.intValue > 0) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 8.dp) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.inverseOnSurface)
                Text(tr("Opening…"), color = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
    app.toast?.let { msg ->
        LaunchedEffect(msg) { delay((3500L + msg.length * 45L).coerceAtMost(10_000L)); app.toast = null }      // a long note stays long enough to read
        Box(Modifier.fillMaxSize().padding(bottom = 96.dp), contentAlignment = Alignment.BottomCenter) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 6.dp) {
                Text(msg, color = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }
}

/** Screens on top of the tabs. */
sealed class Page {
    data class Chat(val id: String) : Page()
    data class Task(val id: String) : Page()
    data class Salaries(val company: String) : Page()
    object CrushPage : Page()
    data class GroupInfo(val id: String) : Page()
    data class Room(val room: Rooms.Room) : Page()
    data class RoomDM(val room: String, val other: String) : Page()
    object NewGroup : Page()
    object Broadcast : Page()
    object Nearby : Page()
    object Profile : Page()
    object Modules : Page()
    data class BizModule(val module: String) : Page()
    data class BizParent(val module: String, val id: String) : Page()
    object Builder : Page()
    object Stock : Page()
    object HR : Page()
    object Roster : Page()
    object Archive : Page()
    object LawDiary : Page()
    object Portfolio : Page()
    data class HRFile(val company: String, val member: String, val staff: Boolean) : Page()
    data class Req(val id: String) : Page()
    object Companies : Page()
    data class CompanyProfile(val id: String) : Page()
    data class Kiosk(val id: String) : Page()
    data class BuildProject(val id: String) : Page()
    data class BuildRec(val id: String) : Page()
    object FSI : Page()
    object Rewards : Page()
    object ModuleStore : Page()
    object Attendance : Page()
    data class AttCompany(val id: String) : Page()
    object Finance : Page()
    object CRM : Page()
    object Views : Page()
    data class MeetingPage(val id: String) : Page()
    object Meetings : Page()
    object Doctor : Page()
    object Survey : Page()
    data class Album(val owner: String, val conv: String, val title: String) : Page()
    object Wallet : Page()
    object Mind : Page()
    object MyDay : Page()
    object Today : Page()
    data class EventDetail(val id: String) : Page()
    object Events : Page()
    object Safety : Page()
    object Care : Page()
    object Fight : Page()
    data class Lead(val id: String) : Page()
    object Societies : Page()
    data class Society(val id: String) : Page()
    object Gym : Page()
    object NutritionPage : Page()
    data class GymMember(val id: String) : Page()
    object TasksPage : Page()
    object RoomsPage : Page()
    object Appearance : Page()
    object BottomBar : Page()
    object Privacy : Page()
    object BubbleColor : Page()
    object Help : Page()
    object BackupPage : Page()
    object PrivateServerPage : Page()
    object AiPage : Page()
    object UserStatsPage : Page()
    object EmailBox : Page()
    object Desk : Page()
    object DeskKiosk : Page()
    object ModuleRequest : Page()
    object Approvals : Page()
    object MyDash : Page()
}

@Composable
fun Home(app: AppState, status: StatusInfo, openConv: MutableState<String?>, pastedInvite: MutableState<String?>) {
    // Recovery PIN: asked once after sign-in, then again every 7 days until it is set (Settings → Recovery PIN).
    var pinNudge by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (BuildConfig.RELAY && app.store.me.isNotEmpty() && app.store.pref("keybox.set") != "1") {
            val last = app.store.pref("keybox.asked").toLongOrNull() ?: 0L
            if (System.currentTimeMillis() - last > 7L * 86_400_000) {
                val set = withContext(Dispatchers.IO) { runCatching { app.sync.recoveryPinSet() }.getOrDefault(false) }
                if (!set) { app.store.setPref("keybox.asked", System.currentTimeMillis().toString()); pinNudge = true }
            }
        }
    }
    if (pinNudge) RecoveryPinDialog(app) { pinNudge = false }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val stack = remember { mutableStateListOf<Page>().apply {
        // Dedicated kiosk device: open straight into the company's kiosk.
        app.store.pref("kiosk.lock").takeIf { it.isNotEmpty() && app.store.attRec(it) != null }?.let { add(Page.Kiosk(it)) }
    } }
    fun push(p: Page) {
        CrashReport.crumb(p.toString().take(60)); stack.add(p)
        when (p) { Page.TasksPage -> "tasks"; Page.Views -> "views"; Page.Meetings -> "meetings"; Page.Wallet -> "wallet"; Page.Events -> "events"
            Page.Safety -> "safety"; Page.Care -> "care"; Page.RoomsPage -> "rooms"; Page.Builder -> "build"; Page.Attendance -> "attendance"
            Page.Finance -> "finance"; Page.CRM -> "crm"; Page.Societies -> "society"; Page.Gym -> "gym"; Page.Nearby -> "nearby"; Page.MyDay -> "myday"; Page.Stock -> "stock"; else -> null
        }?.let { Usage.record(app.store, it) }
    }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.size - 1) }

    // Test builds only: the emulator walk-through makes sample records, then opens every screen in turn (see Probe).
    if (Probe.on) LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { Probe.seed(app) }
        app.tick++
        // One screen asked for by name: open it and stay, the script outside presses its buttons.
        Probe.pageToOpen()?.let { stack.clear(); push(it); Probe.mark(0, "page " + Probe.page); return@LaunchedEffect }
        if (Probe.page == "hub") { tab = 3; Probe.mark(0, "page hub"); return@LaunchedEffect }                              // the Modules tab
        if (Probe.page == "tips" || Probe.page == "chatlist") { Probe.mark(0, "page tips"); return@LaunchedEffect }      // stays on the chat list
        if (Probe.page.startsWith("wonder") || Probe.page.startsWith("festive")) {                // Wonders of the World: Home with it on, or one scene / the preview on top
            app.tick++
            Probe.mark(0, "page " + Probe.page); return@LaunchedEffect
        }
        val steps = Probe.steps(app)
        for (i in Probe.from until steps.size) {
            val (name, page) = steps[i]
            Probe.mark(i, name)
            stack.clear()
            if (page != null) push(page) else tab = name.removePrefix("tab").toIntOrNull() ?: 0
            delay(1500)
            var waited = 0
            while (!Probe.pictured(i) && waited < 40) { delay(200); waited++ }     // the script outside takes its picture
        }
        Probe.note("store at end: " + Probe.counts(app.store))
        Probe.mark(steps.size, "END")
    }

    LaunchedEffect(openConv.value) { openConv.value?.let {
        if (it == "@approvals") { stack.clear(); stack.add(Page.Approvals) }
        else if (it.startsWith("@link:")) {
            // Opens only what this phone holds: a task of a chat I am in, a requirement of my store or company.
            val page = linkPage(app, it.removePrefix("@link:"))
            if (page != null) { stack.clear(); stack.add(page) } else app.toast = tr("You are not a member") + " — " + tr("this belongs to a store, site or company you are not part of, or it was deleted.")
        }
        else if (app.store.conv(it) != null) { stack.clear(); stack.add(Page.Chat(it)) }
        openConv.value = null } }

    // Pages slide in from the right and slide back out; the tabs fade in underneath. `nav` remembers how deep we were,
    // to tell "opened a page" from "went back".
    val depth = stack.size
    val nav = remember { IntArray(1) }
    val forward = depth >= nav[0]
    SideEffect { nav[0] = depth }
    AnimatedContent(targetState = stack.lastOrNull(), transitionSpec = { pageMove(forward, depth) }, label = "page", modifier = Modifier.fillMaxSize()) { top ->
    if (top != null) {
        BackHandler { pop() }
        val modId = ModuleLinks.idOf(top)
        Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
        // Each screen gets its own state. Without this, going straight from one screen to another of the same kind
        // (module to module through "Connected to", chat to chat from a notification) kept the first one's state:
        // the new module showed the old module's list, and a half-typed message stayed in the box of the next chat.
        key(top) { when (top) {
            is Page.Chat -> ChatScreen(app, top.id, onBack = { pop() }, open = { push(it) })
            is Page.Task -> TaskScreen(app, top.id, onBack = { pop() }, open = { push(it) })
            is Page.GroupInfo -> GroupInfoScreen(app, top.id, onBack = { pop() })
            is Page.Room -> RoomScreen(app, top.room, onBack = { pop() }, open = { push(it) })
            is Page.RoomDM -> RoomDMScreen(app, top.room, top.other, onBack = { pop() })
            Page.NewGroup -> NewGroupScreen(app, onBack = { pop() }, created = { pop(); push(Page.Chat(it)) })
            Page.Broadcast -> BroadcastScreen(app, onBack = { pop() })
            Page.Nearby -> NearbyScreen(app, onBack = { pop() }, open = { push(it) })
            Page.Profile -> MyDetailsScreen(app, onBack = { pop() })
            Page.TasksPage -> Column { TopBack("Tasks") { pop() }; TasksTab(app, open = { push(it) }) }
            Page.RoomsPage -> Column { TopBack("Rooms") { pop() }; RoomsTab(app, open = { push(it) }) }
            Page.Attendance -> AttendanceHome(app, onBack = { pop() }, open = { push(it) })
            is Page.AttCompany -> AttCompanyScreen(app, top.id, onBack = { pop() })
            Page.Finance -> FinanceHome(app, onBack = { pop() })
            Page.Views -> ViewsScreen(app, onBack = { pop() })
            Page.Events -> EventsScreen(app, onBack = { pop() }, open = { push(it) })
            is Page.MeetingPage -> MeetingScreen(app, top.id, onBack = { pop() })
            Page.Meetings -> MeetingsScreen(app, onBack = { pop() }, open = { push(it) })
            Page.Doctor -> if (PlayCut.medical) LaunchedEffect(Unit) { pop() } else DoctorScreen(app, onBack = { pop() })
            Page.Survey -> SurveyScreen(app, onBack = { pop() })
            is Page.Album -> AlbumScreen(app, top.owner, top.conv, top.title, onBack = { pop() })
            Page.Wallet -> WalletScreen(app, onBack = { pop() })
            Page.Mind -> MindScreen(app, onBack = { pop() })
            Page.MyDay -> MyDayScreen(app, onBack = { pop() }, open = { push(it) })
            Page.Today -> TodayScreen(app, onBack = { pop() }, open = { push(it) })
            is Page.EventDetail -> EventDetailScreen(app, top.id, onBack = { pop() }, open = { push(it) })
            Page.Safety -> SafetyScreen(app, onBack = { pop() })
            Page.Care -> if (PlayCut.medical) LaunchedEffect(Unit) { pop() } else CareScreen(app, onBack = { pop() })
            Page.Fight -> FightPractice(onBack = { pop() })
            Page.CRM -> CRMHome(app, onBack = { pop() }, open = { push(it) })
            is Page.Lead -> LeadScreen(app, top.id, onBack = { pop() })
            Page.Societies -> SocietyHome(app, onBack = { pop() }, open = { push(it) })
            is Page.Society -> SocietyScreen(app, top.id, onBack = { pop() })
            Page.Gym -> GymHome(app, onBack = { pop() }, open = { push(it) })
            Page.NutritionPage -> NutritionScreen(app, onBack = { pop() })
            is Page.GymMember -> GymMemberScreen(app, top.id, onBack = { pop() })
            Page.ModuleStore -> ModuleStoreScreen(app, onBack = { pop() }, open = { push(it) })
            Page.Appearance -> AppearanceScreen(app, onBack = { pop() })
            Page.BottomBar -> BottomBarScreen(app, onBack = { pop() })
            Page.Privacy -> PrivacyScreen(app, onBack = { pop() })
            Page.BubbleColor -> BubbleColorScreen(app, onBack = { pop() })
            Page.Help -> HelpScreen(app, onBack = { pop() })
            Page.BackupPage -> BackupScreen(app, onBack = { pop() })
            Page.PrivateServerPage -> PrivateServerScreen(app, onBack = { pop() })
            Page.AiPage -> AiSettingsScreen(app, onBack = { pop() })
            Page.UserStatsPage -> UserStatsScreen(app, onBack = { pop() })
            Page.EmailBox -> EmailDraftsScreen(app, onBack = { pop() })
            Page.Desk -> CompanyDeskScreen(app, onBack = { pop() }, openDesk = { push(Page.DeskKiosk) })
            Page.DeskKiosk -> DeskKioskScreen(app, onLeave = { pop() }, openChat = { push(Page.Chat(it)) })
            Page.ModuleRequest -> ModuleRequestScreen(app, onBack = { pop() })
            Page.Approvals -> ApprovalsScreen(app, onBack = { pop() }, open = { push(it) })
            Page.MyDash -> DashboardScreen(app, onBack = { pop() })
            Page.Modules -> ModulesHub(app, onBack = { pop() }, open = { push(it) })
            is Page.BizModule -> if (PlayCut.hides(top.module)) LaunchedEffect(Unit) { pop() } else BizModuleScreen(app, top.module, onBack = { pop() }, open = { push(it) })
            is Page.BizParent -> BizParentScreen(app, top.module, top.id, onBack = { pop() }, open = { push(it) })
            Page.Builder -> BuilderHome(app, onBack = { pop() }, open = { push(it) })
            Page.Stock -> StockHome(app, onBack = { pop() }, open = { push(it) })
            Page.HR -> HRHome(app, onBack = { pop() }, open = { push(it) })
            Page.Roster -> RosterHome(app, onBack = { pop() }, open = { push(it) })
            Page.Archive -> ArchiveScreen(app, onBack = { pop() })
            Page.LawDiary -> LawDiaryScreen(app, onBack = { pop() }, open = { push(it) })
            Page.Portfolio -> PortfolioScreen(app, onBack = { pop() }, open = { push(it) })
            is Page.HRFile -> HRFileScreen(app, top.company, top.member, top.staff, onBack = { pop() }, open = { push(it) })
            is Page.Salaries -> SalaryScreen(app, top.company, onBack = { pop() })
            is Page.CrushPage -> CrushScreen(app, onBack = { pop() })
            is Page.Req -> ReqScreen(app, top.id, onBack = { pop() })
            Page.Companies -> CompaniesScreen(app, onBack = { pop() }, open = { push(it) })
            is Page.CompanyProfile -> CompanyProfileScreen(app, top.id, onBack = { pop() }, open = { push(it) })
            is Page.Kiosk -> KioskScreen(app, top.id, onExit = { app.store.setPref("kiosk.lock", null); pop() })
            is Page.BuildProject -> BuildProjectScreen(app, top.id, onBack = { pop() }, open = { push(it) })
            is Page.BuildRec -> BuildRecScreen(app, top.id, onBack = { pop() }, open = { push(it) })
            Page.FSI -> FSIScreen(onBack = { pop() })
            Page.Rewards -> RewardsScreen(app, onBack = { pop() })
        } }
        }
        if (modId != null) ConnectedStrip(app, modId) { p -> push(p) }
        }
        return@AnimatedContent
    }
    LaunchedEffect(Unit) {
        // Rooms now sits next to Chats; free its bottom-bar slot once.
        if (!app.store.prefBool("roomsMoved", false)) {
            val p = app.store.prefList("pinned", listOf("tasks", "views"))
            if ("rooms" in p) app.store.setPref("pinned", p.map { if (it == "rooms") (if ("views" in p) "events" else "views") else it })
            app.store.setPref("roomsMoved", true); app.changed()
        }
        if (Usage.autoArrange(app.store)) app.changed()
    }
    val pinned = remember(app.tick) { app.store.prefList("pinned", listOf("tasks", "views")).mapNotNull { id -> tabOptions.firstOrNull { it.id == id } } }
    val tabs = listOf(TabOption("chats", "Chats", Icons.Default.Chat)) + pinned + listOf(TabOption("modules", "Modules", Icons.Default.GridView), TabOption("settings", "Settings", Icons.Default.Settings))
    if (tab >= tabs.size) tab = 0
    Scaffold(bottomBar = {
        // Floating rounded bar, like the reference designs.
        // Apple-style tab bar: plain white (black in dark mode), hairline on top, no extra space above or below.
        val darkBar = MaterialTheme.colorScheme.background.let { (it.red + it.green + it.blue) / 3f < 0.5f }
        Surface(Modifier.fillMaxWidth(), color = if (LookState.design.isNotEmpty()) MaterialTheme.colorScheme.surfaceContainer else if (darkBar) Color(0xFF0B0B0D) else Color.White, shadowElevation = 0.dp) {
          Column {
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp, modifier = Modifier.navigationBarsPadding().height(58.dp),
                windowInsets = WindowInsets(0, 0, 0, 0)) {
                val unread = remember(app.tick) { app.store.unreadTotal() }
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(tab == i, { tab = i; Usage.record(app.store, t.id) }, {
                        if (t.id == "chats") BadgedBox({ if (unread > 0) Badge(containerColor = Brand) { Text("$unread", color = Color.White) } }) { Icon(t.icon, null) } else Icon(t.icon, null)
                    }, label = { Text(t.title, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                    colors = NavigationBarItemDefaults.colors(selectedIconColor = Brand, indicatorColor = Color.Transparent,
                        selectedTextColor = Brand, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant))
                }
            }
          }
        }
    }) { pad ->
        Box(Modifier.padding(pad)) {
            val go: (Page) -> Unit = { push(it) }
            when (val id = tabs[tab].id) {
                // The festive theme's night sky is dark: the chat list takes the dark look over it, or its titles could not be read.
                "chats" -> if (Festive.active() && app.store.prefBool(Festive.PREF, true) && Festive.tone() < 0.42 && MaterialTheme.colorScheme.background.luminance() >= 0.3f)
                    MaterialTheme(colorScheme = LookState.scheme(true)) {
                        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) { ChatList(app, status, pastedInvite, open = go) }
                    }
                    else ChatList(app, status, pastedInvite, open = go)
                "tasks" -> TasksTab(app, open = go)
                "approvals" -> ApprovalsScreen(app, onBack = null, open = go)
                "dashboard" -> DashboardScreen(app, onBack = null)
                "rooms" -> RoomsTab(app, open = go)
                "nearby" -> NearbyScreen(app, onBack = { tab = 0 }, open = go)
                "build" -> BuilderHome(app, onBack = null, open = go)
                "stock" -> StockHome(app, onBack = null, open = go)
                "attendance" -> AttendanceHome(app, onBack = null, open = go)
                "finance" -> FinanceHome(app, onBack = null)
                "crm" -> CRMHome(app, onBack = null, open = go)
                "views" -> ViewsScreen(app, onBack = null)
                "events" -> EventsScreen(app, onBack = null, open = go)
                "myday" -> MyDayScreen(app, onBack = null, open = go)
                "meetings" -> MeetingsScreen(app, onBack = null, open = go)
                "wallet" -> WalletScreen(app, onBack = null)
                "safety" -> SafetyScreen(app, onBack = null)
                "care" -> CareScreen(app, onBack = null)
                "society" -> SocietyHome(app, onBack = null, open = go)
                "gym" -> GymHome(app, onBack = null, open = go)
                "modules" -> ModulesHub(app, onBack = null, open = go)
                "settings" -> SettingsTab(app, open = go)
                else -> BizModuleScreen(app, id, onBack = null, open = go)
            }
        }
    }
    }   // AnimatedContent
}

/** How one page replaces another: a short slide with a fade (forward from the right, back to the right). */
private fun pageMove(forward: Boolean, depth: Int): ContentTransform {
    val move = tween<androidx.compose.ui.unit.IntOffset>(250, easing = FastOutSlowInEasing)
    val enter = slideInHorizontally(move) { if (forward) it / 5 else -it / 12 } + fadeIn(tween(210))
    val exit = slideOutHorizontally(move) { if (forward) -it / 12 else it / 5 } + fadeOut(tween(150))
    return ContentTransform(enter, exit, targetContentZIndex = depth.toFloat(), sizeTransform = null)
}

class StatusInfo(val reconnect: String?, val error: String?, val lastSync: Long, val signIn: (String) -> Unit, val waiting: Int = 0)

@Composable
fun StatusBar(s: StatusInfo) {
    when {
        s.reconnect != null -> Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("iCloud sign-in expired — new messages are paused."), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton({ s.signIn(s.reconnect) }) { Text(tr("Reconnect")) }
            }
        }
        s.waiting > 0 -> Surface(color = Color(0xFFF57C00), modifier = Modifier.fillMaxWidth()) {
            Text("⏳ " + tr("Saved on this phone") + " · ${s.waiting} " + tr("waiting to send"), color = Color.White, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        s.error != null -> Text("Offline — retrying: ${s.error}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        s.lastSync > 0 -> Text("Up to date · ${time(s.lastSync)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
        else -> Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp))
            Text(tr("Connecting…"), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun Centered(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { Text(text, textAlign = TextAlign.Center) }
}

@Composable
fun Logo(size: Int = 72) {
    Box(Modifier.size(size.dp).background(Brush.linearGradient(listOf(Brand, Teal)), RoundedCornerShape((size / 4).dp)), contentAlignment = Alignment.Center) {
        Text(tr("iT"), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
    }
}

fun time(ms: Long): String {
    val today = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
    val d = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(ms))
    return SimpleDateFormat(if (d == today) "HH:mm" else "d MMM", Locale.getDefault()).format(Date(ms))
}

fun dateText(ms: Long): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))

@Composable
fun SignInScreen(store: Store, sync: Sync, onAuth: (String) -> Unit, onDone: () -> Unit, tick: Int) {
    var name by remember { mutableStateOf(store.myName) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var conflict by remember { mutableStateOf(false) }
    var moveCode by remember { mutableStateOf("") }
    var pinAsk by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var pinMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val activity = androidx.compose.ui.platform.LocalContext.current as android.app.Activity
    fun go(replace: Boolean) {
        busy = true; msg = null
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { sync.connect(name, replace) }
                if (r == "pin") pinAsk = true else if (r == "conflict") conflict = true else onDone()
            } catch (e: AuthNeeded) { onAuth(e.redirectURL) } catch (e: Exception) { msg = e.message }
            busy = false
        }
    }
    // iTeam Next: Sign in with Google, then the same connect step.
    fun google() {
        busy = true; msg = null
        scope.launch {
            try {
                val t = googleIdToken(activity)
                withContext(Dispatchers.IO) { RelayCloud(store).login(t, moveCode.ifBlank { null }) }
                busy = false; go(false); return@launch
            } catch (e: Exception) { msg = e.message ?: "Google sign-in didn't finish" }
            busy = false
        }
    }
    LaunchedEffect(tick) { if (store.webToken.isNotEmpty() && !busy) go(false) }
    // First: choose the language (English / हिन्दी / मराठी) — the app restarts in it.
    val actLang = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    val langChosen = remember { actLang?.getSharedPreferences("iteam.ui", android.content.Context.MODE_PRIVATE)?.contains("lang") == true }
    if (!langChosen) {
        Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr("Choose your language"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("भाषा चुनें · भाषा निवडा", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            L10n.languages.forEach { (code, name) ->
                OutlinedButton({
                    actLang?.getSharedPreferences("iteam.ui", android.content.Context.MODE_PRIVATE)?.edit()?.putString("lang", code)?.apply()
                    actLang?.recreate()
                }, Modifier.fillMaxWidth().padding(vertical = 6.dp).height(54.dp), shape = RoundedCornerShape(16.dp)) { Text(name, style = MaterialTheme.typography.titleMedium) }
            }
            Spacer(Modifier.height(12.dp))
            Text(tr("Hindi & Marathi: fully translated."), style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(132.dp).clip(CircleShape).background(Brand.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { Logo(84) }
        Spacer(Modifier.height(22.dp))
        Text(tr("Connect with your team"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(tr("easily & privately"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Brand, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(tr("Chat, tasks and business tools in one app — end-to-end encrypted, and works with iPhone users too."),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(name, { name = it }, label = { Text(tr("Your name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        if (BuildConfig.RELAY) {
            OutlinedTextField(moveCode, { moveCode = it }, label = { Text(tr("Move code from your old phone (optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Button({ google() }, enabled = !busy && name.isNotBlank(), modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(27.dp)) { Text(if (busy) "Connecting…" else "Continue with Google") }
            Text(tr("Google only confirms it's you. Messages are end-to-end encrypted — Google and iTeam can't read them."),
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            // 19 Dec 2026: use the account of an iPhone that already has iTeam (scan a QR code with it).
            var linking by remember { mutableStateOf(false) }
            TextButton({ linking = true }, enabled = !busy, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Link with my iPhone instead")) }
            if (linking) LinkWithIPhoneDialog(store, { linking = false }) { linking = false; onDone() }
        } else Button({ go(false) }, enabled = !busy && name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Connecting…" else "Continue with Apple ID") }
        if (!BuildConfig.RELAY) Text(tr("An Apple ID is needed because messages travel through Apple's iCloud. Any Apple ID works — create one free at appleid.apple.com."),
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
        msg?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
    }
    if (pinAsk) AlertDialog(onDismissRequest = {},
        title = { Text(tr("Enter your recovery PIN")) },
        text = { Column {
            Text(tr("This account has a recovery PIN. Enter it to get your same security key back, so your chats and company data keep working."))
            OutlinedTextField(pin, { pin = it; pinMsg = null }, label = { Text(tr("Recovery PIN")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            pinMsg?.let { Text(tr(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (busy) Text(tr("Checking… this takes a few seconds."), style = MaterialTheme.typography.bodySmall)
        } },
        confirmButton = { TextButton({
            busy = true; pinMsg = null
            scope.launch {
                val p = pin
                val r = try { withContext(Dispatchers.IO) { sync.connectWithPin(name, p) } } catch (e: AuthNeeded) { busy = false; pinAsk = false; onAuth(e.redirectURL); return@launch } catch (e: Exception) { e.message ?: "Couldn't check the PIN" }
                busy = false
                if (r == null) { pinAsk = false; pin = ""; onDone() } else pinMsg = r
            }
        }, enabled = pin.length >= 6 && !busy) { Text(tr("Unlock")) } },
        dismissButton = { TextButton({ pinAsk = false; pin = ""; conflict = true }, enabled = !busy) { Text(tr("I forgot my PIN")) } })
    if (conflict) AlertDialog(onDismissRequest = { conflict = false },
        title = { Text(if (BuildConfig.RELAY) "This account has a key on another phone" else "Apple ID already used on an iPhone") },
        text = { Text(if (BuildConfig.RELAY) "This account already has iTeam on another phone. Using it here gives it a new security key, and the other phone stops reading new messages. To keep both, use a Move code from the old phone instead." else "This Apple ID already has iTeam on an iPhone or iPad. Using it here gives it a new security key, and that iPhone would stop reading new messages. Best: sign in here with a different Apple ID.") },
        confirmButton = { TextButton({ conflict = false; go(true) }) { Text(tr("Use here anyway")) } },
        dismissButton = { TextButton({ conflict = false; store.signOut() }) { Text(if (BuildConfig.RELAY) "Cancel" else "Use another Apple ID") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBack(title: String, onBack: () -> Unit) {
    TopAppBar(title = { Text(title) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
}


/** After first sign-in: pick a look, then learn how to add people. */
@Composable
fun WelcomeSetup(store: Store, onFinish: () -> Unit) {
    var intro by remember { mutableStateOf(store.pref("onboard.mode", "").isEmpty()) }
    if (intro) { WelcomeIntro(store) { intro = false }; return }
    var page by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp).systemBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(20.dp))
        if (page == 0) {
            Text(tr("Make it yours"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(tr("Choose a style. You can change it any time in Settings → Appearance."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LookState.looks.forEach { l ->
                val sel = LookState.look.id == l.id
                Card(onClick = { LookState.look = l; store.setPref("look", l.id) }, shape = RoundedCornerShape(20.dp),
                    border = if (sel) androidx.compose.foundation.BorderStroke(2.dp, l.primary) else null, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(l.primary, l.secondary))))
                        Spacer(Modifier.width(14.dp))
                        Text(l.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (sel) Text("✓", color = l.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to "Auto", "light" to "Light", "dark" to "Dark").forEach { (id, n) ->
                    FilterChip(selected = LookState.mode == id, onClick = { LookState.mode = id; store.setPref("mode", id) }, label = { Text(n) })
                }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { page = 1 }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text(tr("Continue")) }
        } else if (page == 1) {
            Text(tr("Add your people"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(tr("iTeam works between Android and iPhone."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(
                        "🔳  Show your QR code — they scan it in iTeam (Chats → ＋)",
                        "🔗  Or share your invite link on WhatsApp, SMS or email",
                        "📷  Scan their QR, or paste the link they sent you",
                        "👤  Recommend a contact to a friend from any chat",
                        "👥  Create a group from Chats → ＋ → New group",
                        "🍏  iPhone friends: they turn on Settings → Talk to Android users",
                    ).forEach { Text(it) }
                }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { page = 2 }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text(tr("Continue")) }
            TextButton(onClick = { page = 0 }, modifier = Modifier.fillMaxWidth()) { Text(tr("Back")) }
        }
        if (page == 2) {
            Text(tr("How iTeam uses permissions"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            PermissionsList(Modifier.weight(1f))
            Button(onClick = onFinish, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text(tr("Start using iTeam")) }
        }
    }
}


/** All phone permissions with the reason for each; asked only when the person taps Allow. */
@Composable
fun PermissionsList(modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val items = buildList {
        if (android.os.Build.VERSION.SDK_INT >= 33) add(Triple(android.Manifest.permission.POST_NOTIFICATIONS, "Notifications", "New messages, tasks, reminders and approvals."))
        add(Triple(android.Manifest.permission.CAMERA, "Camera", "Scan QR codes, attendance selfies, photos and documents."))
        add(Triple(android.Manifest.permission.RECORD_AUDIO, "Microphone", "Voice notes."))
        add(Triple(android.Manifest.permission.ACCESS_COARSE_LOCATION, "Location", "Attendance at the office and Nearby."))
    }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { tick++ }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        key(tick) {
            items.forEach { (perm, title, why) ->
                val granted = androidx.core.content.ContextCompat.checkSelfPermission(ctx, perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
                Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(title, fontWeight = FontWeight.SemiBold)
                            Text(why, style = MaterialTheme.typography.bodySmall)
                        }
                        if (granted) Text("✓", color = Color(0xFF2E7D32), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                        else Button({ launcher.launch(perm) }) { Text(tr("Continue")) }
                    }
                }
            }
        }
        TextButton({ ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", ctx.packageName, null))) }) {
            Text(tr("Open phone settings for iTeam"))
        }
    }
}


/** An iTeam link or code → the page to open, or null when this phone does not hold it (also used by the Scan button). */
fun linkPage(app: AppState, u: String): Page? = when {
    u.startsWith("iteam://task/") -> u.removePrefix("iteam://task/").substringBefore('?').takeIf { canOpenTask(app, it) }?.let { Page.Task(it) }
    u.startsWith("iteam://item/build/") -> scanPage(app, "iteam-build:" + u.removePrefix("iteam://item/build/").substringBefore('?'))
    u.startsWith("iteam://item/biz/") -> u.removePrefix("iteam://item/biz/").split("/").takeIf { p -> p.size >= 2 && app.store.bizRec(p[1]) != null }?.let { p -> Page.BizParent(p[0], p[1]) }
    u.startsWith("iteam://item/fin/") -> u.removePrefix("iteam://item/fin/").split("/").takeIf { it.size >= 2 }?.let { (book, id) ->
        val r = app.store.finList().firstOrNull { it.id == id && !it.deleted && it.s("book") == book }
        val ok = r != null && (book == "personal" || app.sync.finBooks().any { it.first == book })
        if (!ok) null else { FinLink.pendingEntry.value = id; FinLink.pending.value = FinLink(book, app.store.me, FinPeriod(r!!.finDate, r.finDate), "both"); Page.Finance }
    }
    u.startsWith("iteam://open/finance?") -> FinLink.parse(u)?.takeIf { FinLink.mine(app, it) }?.let { FinLink.pending.value = it; Page.Finance }
    u.startsWith("iteam://open/") -> u.removePrefix("iteam://open/").substringBefore('?').let { m -> ModuleLinks.page(m) ?: if (BizSpecs.spec(m) != null) Page.BizModule(m) else null }
    else -> scanPage(app, u)
}

/** A scanned task opens only for the people of it (16 Dec 2026): its creator, its assignees, or a member of the chat
 *  it belongs to who has not left or been removed. Anyone else is told they are not a member. */
fun canOpenTask(app: AppState, id: String): Boolean {
    val me = app.store.me
    val t = app.store.task(id) ?: return false
    if (t.createdBy == me || me in t.assignees) return true
    val c = t.conv?.let { app.store.conv(it) } ?: return false
    if (c.left) return false
    return !c.isGroup || c.members.isEmpty() || me in c.members
}
