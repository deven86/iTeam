package com.jondhale.iteam.desktop

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.jondhale.iteam.AuthNeeded
import com.jondhale.iteam.CloudError
import com.jondhale.iteam.RelayCloud
import com.jondhale.iteam.Store
import com.jondhale.iteam.Sync
import com.jondhale.iteam.relayPlatform
import com.sun.net.httpserver.HttpServer
import java.awt.Desktop
import java.io.File
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** The iTeam engine on this PC: the Android app's own Store and Sync, kept in the chosen data folder. */
object Engine {
    val store: Store by lazy { Store.get(Context(Pc.dataDir, File(Pc.dataDir, "cache").also { it.mkdirs() })) }
    val sync: Sync by lazy { Sync(store).also { it.onLocalChange = { tick.intValue++ } } }

    /** Bumped after every change the screens should show. */
    val tick = mutableIntStateOf(0)
    val status = mutableStateOf("")
    /** The company whose kiosk this PC is showing (kept across restarts). */
    val kiosk = mutableStateOf<String?>(null)
    @Volatile private var running = false
    /** Shows a Windows notification (set by the window's tray icon). */
    @Volatile var notify: (String, String) -> Unit = { _, _ -> }
    /** True while the iTeam window is in front: no pop-ups then. */
    @Volatile var focused = true

    val signedIn: Boolean get() = store.webToken.isNotEmpty() && store.me.isNotEmpty() && store.identity != null

    /** Collects new messages while iTeam is open: a check, then one held-open request that returns when something arrives. */
    fun startSync() {
        if (running) return
        running = true
        Thread({
            while (running) {
                try {
                    val before = unreadNow()
                    val notices = sync.poll()
                    status.value = ""
                    // Screens recompute only when something actually changed (19 Dec 2026: every check redrew them all).
                    if (sync.changed) tick.intValue++
                    val after = unreadNow()
                    // Who wrote and what (19 Dec 2026), as the phones show it; Settings → Notifications can turn it off.
                    if (after > before && !focused && PcPrefs.on("notify.messages")) {
                        // A locked chat never shows who wrote or what (20 Dec 2026).
                        val lockedSet = runCatching { store.prefList("chats.locked", emptyList()).toSet() }.getOrDefault(emptySet())
                        val n = notices.lastOrNull()?.takeIf { it.conv !in lockedSet }
                        if (n != null && notices.size == 1) notify(n.title, if (PcPrefs.on("notify.preview")) n.text.take(160) else "New message")
                        else notify("iTeam", "${after - before} new message${if (after - before == 1) "" else "s"}" + (n?.let { " · latest from ${it.title}" } ?: ""))
                    }
                    Reminders.check()
                    PcAutoBackup.tick()
                    // Business Autopilot (20 Dec 2026): answers and follow-ups while iTeam is open, at most once a minute.
                    if (com.jondhale.iteam.Autopilot.on(store) && System.currentTimeMillis() - com.jondhale.iteam.Autopilot.lastRun > 45_000)
                        Thread { runCatching { if (com.jondhale.iteam.Autopilot.run(sync) > 0) refreshNow() } }.start()
                    (sync.cloudKit as? RelayCloud)?.waitForNew(50)
                } catch (e: AuthNeeded) {
                    status.value = "Signed out by the server. Sign in again."
                    running = false
                } catch (e: Exception) {
                    status.value = "Offline — retrying… (${e.message ?: e.javaClass.simpleName})"
                    Thread.sleep(8000)
                }
            }
        }, "iteam-sync").apply { isDaemon = true; start() }
    }

    fun stop() { running = false }

    // Muted chats (same list as the phones) never ring.
    private fun unreadNow() = runCatching { val muted = store.prefList("chats.muted", emptyList()).toSet(); synchronized(store) { store.convs.values.filter { it.id !in muted }.sumOf { it.unread } } }.getOrDefault(0)

    fun refreshNow() { Thread { runCatching { sync.poll(); tick.intValue++ } }.start() }

    // MARK: Google sign-in through the browser

    private const val PAGE = "https://iteamchat.in/pc-signin.html"

    /**
     * Opens the browser on iTeam's sign-in page, which hands the Google ID token back to this PC
     * on a one-time local address (127.0.0.1 only). Returns the token.
     */
    fun googleToken(): String {
        val state = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val got = CompletableFuture<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/done") { ex ->
            val q = (ex.requestURI.rawQuery ?: "").split("&").associate {
                it.substringBefore("=") to URLDecoder.decode(it.substringAfter("=", ""), "UTF-8")
            }
            val ok = q["state"] == state && !q["t"].isNullOrBlank()
            val html = if (ok) "<html><body style='font-family:Segoe UI;text-align:center;padding-top:80px'><h2>Signed in</h2><p>You can close this tab and go back to iTeam.</p></body></html>"
                       else "<html><body style='font-family:Segoe UI;text-align:center;padding-top:80px'><h2>That didn't work</h2><p>Go back to iTeam and try again.</p></body></html>"
            val b = html.toByteArray()
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, b.size.toLong()); ex.responseBody.use { it.write(b) }
            if (ok) got.complete(q["t"]!!)
        }
        server.start()
        try {
            Desktop.getDesktop().browse(URI("$PAGE?port=${server.address.port}&state=$state"))
            return got.get(5, TimeUnit.MINUTES)
        } catch (e: java.util.concurrent.TimeoutException) {
            throw CloudError("Sign-in took too long. Try again.")
        } finally { server.stop(0) }
    }

    /** Signs this PC in to the relay. Until the server knows "windows" devices, it signs in as an Android device. */
    fun login(token: String) {
        val relay = RelayCloud(store)
        relayPlatform = "windows"
        try { relay.login(token) } catch (e: CloudError) {
            if (e.message?.contains("platform") != true) throw e
            relayPlatform = "android"; relay.login(token)
        }
    }
}
