package com.jondhale.iteam

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** iTeam Next builds talk to our own relay (relay.iteamchat.in); classic builds use CloudKit. */
fun newCloud(store: Store): CloudKit = if (BuildConfig.RELAY) RelayCloud(store) else CloudKit(store)

/** What this device tells the server it is. The Windows app sets "windows". */
@Volatile var relayPlatform = "android"

/**
 * The relay mailbox, with the same calls the rest of the app already uses for CloudKit.
 * Everything that travels is already end-to-end encrypted on this phone; the relay only stores
 * it until every device of the recipient has it.
 */
class RelayCloud(private val store: Store) : CloudKit(store) {
    companion object {
        /** For the held-open request: it must outlive the server's wait. */
        private val waitHttp: OkHttpClient by lazy { CloudKit.http.newBuilder().readTimeout(75, java.util.concurrent.TimeUnit.SECONDS).build() }
    }
    private val base = BuildConfig.RELAY_URL.trimEnd('/')
    init { runCatching { PlusUsers.start(store) } }
    private val json = "application/json".toMediaType()

    override val configured get() = base.isNotEmpty()
    override val icloudSignedIn get() = false

    private var deviceID: String
        get() = store.secret("relay.device") ?: newID().also { store.setSecret("relay.device", it) }
        set(v) { store.setSecret("relay.device", v) }
    private var seq: Long
        get() = store.secret("relay.seq")?.toLongOrNull() ?: 0
        set(v) { store.setSecret("relay.seq", v.toString()) }
    private var acked: Long
        get() = store.secret("relay.acked")?.toLongOrNull() ?: 0
        set(v) { store.setSecret("relay.acked", v.toString()) }
    // Lanes (19 Dec 2026): bulk data has its own place in the server's queue, so live items never wait behind it.
    private var bulkSeq: Long
        get() = store.secret("relay.bulkSeq")?.toLongOrNull() ?: 0
        set(v) { store.setSecret("relay.bulkSeq", v.toString()) }
    private var bulkAcked: Long
        get() = store.secret("relay.bulkAcked")?.toLongOrNull() ?: 0
        set(v) { store.setSecret("relay.bulkAcked", v.toString()) }
    private var lanes: Boolean
        get() = store.secret("relay.lanes") == "1"
        set(v) { store.setSecret("relay.lanes", if (v) "1" else "0") }
    override val lanesOn: Boolean get() = lanes

    /** Delete my account on the relay (and everything it holds). */
    fun deleteMe() { runCatching { call("DELETE", "/v1/me") } }

    /** Owner only: every account on the server, with counts by phone, region and app version. */
    fun adminStats(): JSONObject = call("GET", "/v1/admin/stats")

    /** Crush (A29): my count, sent hearts and matches; or confirm 18+ / send / withdraw a heart. */
    /** The next document number for one of my counters (receipts, vouchers): handed out once by the server. */
    fun nextNumber(name: String, floor: Long): Long = call("POST", "/v1/me/number", JSONObject().put("name", name).put("floor", floor)).getLong("number")
    fun crush(body: JSONObject? = null): JSONObject = if (body == null) call("GET", "/v1/crush") else call("POST", "/v1/crush", body)

    /** 20 Dec 2026: true when this signed-in account is iTeam's owner. Only the owner may keep files on iTeam's own
     *  server (the server refuses everyone else); other companies connect their own server. */
    fun isServerOwner(): Boolean = runCatching { call("POST", "/v1/pub/query", JSONObject().put("recordType", "Nearby").put("limit", 1)).optBoolean("owner") }.getOrDefault(false)

    /** Owner only: makes a space on iTeam's server and returns its server line. The server answers 403 for anyone else. */
    fun makeOwnerVault(name: String): String {
        val o = call("POST", "/v1/vault/new", JSONObject().put("name", name))
        return "iteam-vault:" + base.removePrefix("https://").removePrefix("http://") + "/" + o.getString("vault") + "#" + o.getString("access")
    }

    private fun call(method: String, path: String, body: Any? = null, auth: Boolean = true): JSONObject {
        val b = Request.Builder().url(base + path)
        // App version and the phone's region setting (IN, US…), for the owner's user counts. Nothing personal.
        b.header("X-iTeam-Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        java.util.Locale.getDefault().country.takeIf { it.length == 2 }?.let { b.header("X-iTeam-Region", it.uppercase()) }
        if (auth) {
            if (store.webToken.isEmpty()) throw AuthNeeded("")
            b.header("Authorization", "Bearer " + store.webToken)
        }
        val rb = when (body) {
            null -> null
            is ByteArray -> body.toRequestBody("application/octet-stream".toMediaType())
            else -> body.toString().toRequestBody(json)
        }
        b.method(method, rb ?: if (method == "POST" || method == "PUT") "{}".toRequestBody(json) else null)
        CloudKit.http.newCall(b.build()).execute().use { r ->
            val text = r.body?.string() ?: ""
            val o = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            if (r.code == 401 && auth) { store.webToken = ""; throw AuthNeeded("") }
            if (r.code >= 500 || r.code == 429) throw ServerBusy(tr("The iTeam server is busy. It will be tried again by itself."))
            if (!r.isSuccessful) throw CloudError(o.optString("error").ifEmpty { "Server error ${r.code}" })
            return o
        }
    }

    /** Signs in with a Google ID token (or a "Move my account" code) and keeps the session token. */
    fun login(idToken: String, linkCode: String? = null) {
        val dev = JSONObject().put("id", deviceID).put("platform", relayPlatform).put("pushToken", store.secret("relay.push") ?: "")
        val req = JSONObject().put("provider", "google").put("idToken", idToken).put("device", dev)
        if (!linkCode.isNullOrBlank()) req.put("linkCode", linkCode.trim().uppercase())
        val o = call("POST", "/v1/login", req, auth = false)
        store.webToken = o.getString("token")
        deviceID = o.getString("deviceID")
        store.setSecret("relay.user", o.getString("userID"))
    }

    // Recovery PIN: the locked copy of my security key (see KeyBox).
    fun keyboxSet(): Boolean = call("GET", "/v1/me/keybox").optBoolean("set")
    fun keyboxPut(box: String, tag: String) { call("PUT", "/v1/me/keybox", JSONObject().put("box", box).put("tag", tag)) }
    /** The locked copy, or a CloudError saying "wrong", "locked" or "none". */
    fun keyboxOpen(tag: String): String = call("POST", "/v1/me/keybox/open", JSONObject().put("tag", tag)).getString("box")
    fun keyboxDelete() { call("DELETE", "/v1/me/keybox") }

    /** A one-time code (valid 10 minutes) to move this account to another phone. */
    fun moveCode(): String = call("POST", "/v1/link").getString("code")

    fun setPushToken(token: String) { call("PUT", "/v1/me/device", JSONObject().put("pushToken", token)) }

    /** Last-seen times (epoch ms) for these people; only those who share it. */
    fun seen(ids: List<String>): Map<String, Long> {
        if (ids.isEmpty() || store.webToken.isEmpty()) return emptyMap()
        val list = call("POST", "/v1/profiles", JSONObject().put("ids", JSONArray(ids)).put("seenOnly", true)).optJSONArray("profiles") ?: return emptyMap()
        val out = mutableMapOf<String, Long>(); val plus = mutableSetOf<String>()
        list.forEachObj { p ->
            p.optString("seen").takeIf { it.isNotEmpty() }?.let { runCatching { out[p.getString("userID")] = java.time.Instant.parse(it).toEpochMilli() } }
            if (p.optBoolean("plus")) plus += p.optString("userID")
        }
        PlusUsers.note(store, ids, plus)
        return out
    }

    /** Shares "online now" (the server stamps its own time). */
    fun touchSeen() { call("PUT", "/v1/me/seen", JSONObject().put("seen", java.time.Instant.now().toString())) }

    override fun signInURL(): String = ""

    override fun me(): String {
        if (store.webToken.isEmpty()) throw AuthNeeded("")
        return store.secret("relay.user") ?: throw AuthNeeded("")
    }

    // App-wide settings (bans with reasons, minimum version) live in iCloud's public database:
    // read them with the app's read-only token. Everything else goes through the relay.
    // Room identities (rm-…) of iPhone people are there too, Android people's are on the relay.
    override fun lookup(names: List<String>, keys: List<String>?): Map<String, JSONObject> {
        val out = runCatching { super.lookup(names, keys) }.getOrDefault(emptyMap()).toMutableMap()
        val missing = names.filter { it !in out && it.startsWith("rm-") }.toSet()
        if (missing.isNotEmpty()) runCatching {
            val a = call("POST", "/v1/pub/query", JSONObject().put("recordType", "RoomMember").put("limit", 500)).optJSONArray("records")
            if (a != null) for (i in 0 until a.length()) { val r = a.getJSONObject(i); val n = r.optString("recordName"); if (n in missing) out[n] = r }
        }
        return out
    }

    override fun profile(userID: String): Profile? {
        val list = call("POST", "/v1/profiles", JSONObject().put("ids", JSONArray().put(userID))).optJSONArray("profiles") ?: return null
        if (list.length() == 0) return null
        val p = list.getJSONObject(0)
        PlusUsers.note(store, listOf(userID), if (p.optBoolean("plus")) setOf(p.optString("userID")) else emptySet())
        return Profile(p.getString("userID"), p.optString("name"), p.optString("pubkey"), p.optString("qr"), p.optString("pic"))
    }

    override fun saveProfile(userID: String, name: String, pubkey: String, replace: Boolean, pic: ByteArray?, clearPic: Boolean) {
        val o = JSONObject().put("name", name)
        if (replace) o.put("pubkey", pubkey)
        if (pic != null) o.put("pic", E2E.b64(pic)) else if (clearPic) o.put("pic", "")
        call("PUT", "/v1/me/profile", o)
    }

    override fun envelope(to: String, from: String, conv: String, kind: Int, loud: Boolean, body: ByteArray, hint: String?): JSONObject {
        // hold: if this person has not connected to the server yet (an iPhone that has not tapped Turn on), the
        // server keeps the message for them instead of refusing it (server version of 16 Dec 2026 and later).
        val e = JSONObject().put("id", "E" + newID()).put("rcpt", to).put("conv", conv).put("kind", kind)
            .put("loud", loud).put("body", E2E.b64(body)).put("hold", true)
        if (hint != null) e.put("hint", E2E.b64(hint.toByteArray()))
        return JSONObject().put("relayEnvelope", e)
    }

    /** Only envelopes travel through the relay; other CloudKit record types are not available here. */
    override fun modify(ops: List<JSONObject>) {
        val envs = ops.mapNotNull { it.optJSONObject("relayEnvelope") }
        // Nearby, rooms, crash reports…: public records kept by the relay (iPhones read them there too).
        val pubs = ops.filter { !it.has("relayEnvelope") }
        pubs.chunked(200).forEach { call("POST", "/v1/pub/save", JSONObject().put("operations", JSONArray(it))) }
        // Every piece is sent before anything is reported (the first refusal used to stop the pieces after it).
        var refused: String? = null
        envs.chunked(300).forEach { chunk ->
            val o = call("POST", "/v1/send", JSONObject().put("envelopes", JSONArray(chunk)))
            // Kept on the server for someone who has not connected yet: said once a day per person, not on every message.
            o.optJSONArray("held")?.let { h ->
                val ids = (0 until h.length()).map { h.optString(it) }.toSet()
                val day = (System.currentTimeMillis() / 86_400_000L).toString()
                val who = chunk.filter { it.optString("id") in ids }.map { it.optString("rcpt") }.distinct().filter { store.pref("held.note.$it", "") != day }
                if (who.isNotEmpty() && refused == null) {
                    who.forEach { store.setPref("held.note.$it", day) }
                    refused = who.take(3).joinToString(", ") { id -> runCatching { store.name(id) }.getOrDefault(tr("someone")) } + (if (who.size > 3) " +${who.size - 3}" else "") + " — " +
                        tr("has not connected iTeam to the server yet. They will get this when they do (on iPhone: Chats → Turn on).")
                }
            }
            val failed = o.optJSONObject("failed")
            if (failed != null && failed.length() > 0 && refused == null) {
                // Say who missed it and why, in words a person can act on ("Not delivered: unknown recipient" told nobody
                // anything, 16 Dec 2026). "unknown recipient" = that person's phone has never connected to the iTeam server.
                val missed = chunk.filter { failed.has(it.optString("id")) }
                val names = missed.map { it.optString("rcpt") }.distinct().map { id -> runCatching { store.name(id) }.getOrDefault(tr("someone")) }.distinct()
                val unknown = failed.keys().asSequence().all { failed.optString(it) == "unknown recipient" }
                refused = if (unknown) tr("Not delivered to") + " " + names.take(3).joinToString(", ") + (if (names.size > 3) " +${names.size - 3}" else "") + ": " +
                        tr("their iTeam has not connected to the server yet. Ask them to update iTeam and open it (on iPhone: Chats → Turn on).")
                    else tr("Not delivered: ") + failed.getString(failed.keys().next())
            }
        }
        // The server refused it for someone: sending the same thing again cannot help, so it counts as sent — it stays
        // in my own chat and records, with a note about who missed it. (When everyone was refused it used to be thrown
        // away as an error: my own task or record was not saved either, and a waiting message blocked the ones behind it.)
        refused?.let { throw PartialDelivery(it) }
    }

    /** iPhone records from iCloud (read-only token) + Android records from the relay, newest first. */
    override fun query(type: String, filters: JSONArray, keys: List<String>?, sortByCreated: Boolean, limit: Int): List<JSONObject> {
        val eq = JSONObject(); var since = 0L; var before = 0L
        for (i in 0 until filters.length()) {
            val f = filters.getJSONObject(i)
            if (f.optString("comparator") == "EQUALS" && f.has("fieldName")) eq.put(f.getString("fieldName"), f.getJSONObject("fieldValue").get("value"))
            if (f.optString("systemFieldName") == "createdTimestamp") {
                if (f.optString("comparator") == "LESS_THAN") before = f.getJSONObject("fieldValue").optLong("value")
                else since = f.getJSONObject("fieldValue").optLong("value")
            }
        }
        val relay = call("POST", "/v1/pub/query", JSONObject().put("recordType", type).put("eq", eq).put("since", since).put("before", before).put("limit", limit))
            .optJSONArray("records")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
        val icloud = if (type == "Crash") emptyList() else runCatching { super.query(type, filters, keys, sortByCreated, limit) }.getOrDefault(emptyList())
        val seen = HashSet<String>()
        val all = (relay + icloud).filter { seen.add(it.optString("recordName")) }
        val ts = { r: JSONObject -> r.optJSONObject("created")?.optLong("timestamp") ?: 0L }
        return (if (sortByCreated) all.sortedBy(ts) else all.sortedByDescending(ts)).take(limit)
    }

    /** Files over 4 MB go up in 2 MB pieces (19 Dec 2026): after a dropped connection the upload carries on from what
     *  the server already has instead of starting again (like Signal and Telegram). An older server: in one go. */
    override fun uploadBlob(name: String, sealed: ByteArray) {
        if (sealed.size <= 4 * 1_048_576) { call("PUT", "/v1/blobs/$name", sealed); return }
        val have = runCatching { call("GET", "/v1/blobs/$name/r") }.getOrElse { call("PUT", "/v1/blobs/$name", sealed); return }
        if (have.optBoolean("done")) return
        var at = have.optLong("have").coerceIn(0, sealed.size.toLong()).toInt()
        val piece = 2 * 1_048_576
        var fails = 0
        while (true) {
            val end = minOf(at + piece, sealed.size)
            val last = end == sealed.size
            try {
                val o = call("PUT", "/v1/blobs/$name/r?offset=$at" + (if (last) "&last=1" else ""), sealed.copyOfRange(at, end))
                if (o.optBoolean("done")) return
                at = o.optLong("have", end.toLong()).toInt()
                fails = 0
            } catch (e: Exception) {
                if (++fails > 4) throw e
                Thread.sleep(1500L * fails)
                // Ask the server how much arrived, then carry on from there.
                at = runCatching { call("GET", "/v1/blobs/$name/r").let { if (it.optBoolean("done")) return; it.optLong("have").toInt() } }.getOrDefault(at)
            }
        }
    }

    override fun downloadBlob(name: String): ByteArray {
        if (store.webToken.isEmpty()) throw AuthNeeded("")
        val req = Request.Builder().url("$base/v1/blobs/$name").header("Authorization", "Bearer " + store.webToken).build()
        return CloudKit.http.newCall(req).execute().use { r ->
            if (r.code == 404) throw CloudError(tr("File not found (files are kept 45 days)"))
            if (!r.isSuccessful) throw CloudError("download ${r.code}")
            r.body?.bytes() ?: ByteArray(0)
        }
    }

    /**
     * Instant delivery (15 Dec 2026): keeps one request open on the server for up to [seconds]. The server answers
     * the moment something arrives for me, or with nothing when the time is up. Fetches nothing itself — the
     * normal check does that — so it cannot lose or repeat a message. True = something is waiting.
     */
    /** How far this phone has read its mailbox (in this run; see [inbox] for what is kept across runs). */
    val cursor: Long get() = maxOf(seq, fetched)

    fun waitForNew(seconds: Int = 50): Boolean {
        if (store.webToken.isEmpty()) throw AuthNeeded("")
        // Only live items wake it (lanes): a big catch-up arriving never keeps the live line busy.
        val req = Request.Builder().url("$base/v1/inbox?after=${maxOf(seq, fetched)}&limit=1&wait=$seconds&lanes=1&lane=live")
            .header("Authorization", "Bearer " + store.webToken)
            .header("X-iTeam-Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})").build()
        waitHttp.newCall(req).execute().use { r ->
            if (r.code == 401) throw AuthNeeded("")
            if (!r.isSuccessful) throw CloudError("Server error ${r.code}")
            val o = runCatching { JSONObject(r.body?.string() ?: "") }.getOrElse { JSONObject() }
            return (o.optJSONArray("envelopes")?.length() ?: 0) > 0
        }
    }

    /** How far [inbox] has read in this run. Not yet kept: see below. */
    @Volatile private var fetched = 0L
    @Volatile private var more = false
    override val moreWaiting: Boolean get() = more
    override fun inboxMark(): Long = fetched
    override fun inboxCommit(mark: Long) { if (mark > seq) seq = mark }

    /**
     * New envelopes since the last call.
     *
     * 16 Dec 2026: the place in the queue that is KEPT ([seq]) moves only when the app says the messages are safely
     * on this phone ([inboxCommit], after the store is written). It used to move as each message was read from the
     * network: when Android closed iTeam in the middle of a long catch-up, everything read but not yet saved was
     * told to the server as collected and was gone for good. Now such messages are simply fetched again.
     * One call brings at most about 24 MB (it used to hold up to 2,000 messages in memory at once); [moreWaiting]
     * says to call again.
     */
    private fun ackIfDue() {
        // The places are noted before the request: they can move while it is on its way, and a newer place must not
        // be marked as told (it was — the last messages then stayed on the server until the next one arrived).
        val upTo = seq; val bulkTo = bulkSeq
        if (upTo > acked || (lanes && bulkTo > bulkAcked)) {
            val o = JSONObject().put("upTo", upTo)
            if (lanes) o.put("bulk", bulkTo).put("lanes", true)
            call("POST", "/v1/ack", o); acked = upTo; bulkAcked = bulkTo
        }
    }

    private val ackBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    /** The same, without making anyone wait for it: one at a time, on its own thread. A failure is tried next time. */
    private fun ackSoon() {
        if (!(seq > acked || (lanes && bulkSeq > bulkAcked)) || !ackBusy.compareAndSet(false, true)) return
        Thread({ try { runCatching { ackIfDue() } } finally { ackBusy.set(false) } }, "iteam-ack").apply { isDaemon = true; start() }
    }

    /** Reads one answer's envelopes into [out]; returns the highest place seen and the bytes read. */
    private fun readEnvelopes(list: JSONArray, out: MutableList<Incoming>, start: Long): Pair<Long, Long> {
        var at = start; var bytes = 0L
        list.forEachObj { e ->
            at = maxOf(at, e.optLong("seq"))
            // One entry that cannot be read is passed over; it must not stop everything behind it.
            runCatching {
                val from = e.getString("sndr")
                val created = runCatching { java.time.Instant.parse(e.getString("created")).toEpochMilli() }.getOrDefault(System.currentTimeMillis())
                val body = E2E.unb64(e.getString("body")); bytes += body.size
                out += Incoming(e.getString("id"), from, from, e.optString("conv"), e.optInt("kind"), body, created)
            }
        }
        return at to bytes
    }

    override fun inbox(me: String, sinceMs: Long): List<Incoming> {
        val out = mutableListOf<Incoming>()
        var at = maxOf(seq, fetched); var bytes = 0L; var again: Boolean
        do {
            val o = call("GET", "/v1/inbox?lanes=1&lane=live&after=$at&limit=200")
            val l = o.optBoolean("lanes")
            if (l != lanes) { if (l && bulkSeq < seq) { bulkSeq = seq; bulkAcked = 0 }; lanes = l }
            val list = o.optJSONArray("envelopes") ?: JSONArray()
            val (a, b) = readEnvelopes(list, out, at); at = a; bytes += b
            again = o.optBoolean("more") && list.length() > 0
        } while (again && out.size < 2000 && bytes < 24L * 1_048_576)
        fetched = at; more = again
        // 20 Dec 2026: "I have the earlier ones" is told to the server beside the fetch, not before it. It used to
        // go first, so every arriving message waited for one more trip to the server before it was even asked for.
        // The fetch names its own place (after=…), so it never depended on this. A failure here is tried next time.
        ackSoon()
        return out
    }

    @Volatile private var bulkFetched = 0L
    @Volatile private var bulkMore = false
    override val bulkWaiting: Boolean get() = bulkMore
    override fun bulkMark(): Long = bulkFetched
    override fun bulkCommit(mark: Long) { if (mark > bulkSeq) bulkSeq = mark }

    /** Bulk data (repairs, replays, history), at most about 8 MB a call, after the live items. */
    override fun inboxBulk(): List<Incoming> {
        if (!lanes) return emptyList()
        ackIfDue()
        val out = mutableListOf<Incoming>()
        var at = maxOf(bulkSeq, bulkFetched); var bytes = 0L; var again: Boolean
        do {
            val o = call("GET", "/v1/inbox?lanes=1&lane=bulk&after=$seq&bulk=$at&limit=200")
            val list = o.optJSONArray("envelopes") ?: JSONArray()
            val (a, b) = readEnvelopes(list, out, at); at = a; bytes += b
            again = o.optBoolean("bulkMore") && list.length() > 0
        } while (again && out.size < 2000 && bytes < 8L * 1_048_576)
        bulkFetched = at; bulkMore = again
        return out
    }
}

/** People with the iTeam Plus ✓ (a supporter badge bought on the iPhone), as last heard from the server with "seen". */
object PlusUsers {
    @Volatile var ids: Set<String> = emptySet(); private set
    @Volatile private var loaded = false
    private fun load(store: Store) { if (!loaded) { loaded = true; ids = store.pref("plus.users").split(",").filter { it.isNotEmpty() }.toSet() } }
    fun has(user: String?): Boolean = !user.isNullOrEmpty() && user in ids
    fun note(store: Store, asked: Collection<String>, plus: Set<String>) {
        load(store)
        val next = (ids - asked.toSet()) + plus
        if (next != ids) { ids = next; store.setPref("plus.users", next.joinToString(",")) }
    }
    fun start(store: Store) = load(store)
}
