package com.jondhale.iteam

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A file in a message: the same fields as the iPhone's AttachmentRef. */
data class Att(
    val id: String, val blob: String, val key: String, val name: String, val mime: String, val size: Int, val kind: String,
    val width: Double? = null, val height: Double? = null, val thumb: String? = null, val duration: Double? = null,
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("blob", blob).put("key", key).put("name", name).put("mime", mime)
        .put("size", size).put("kind", kind).also { o ->
            width?.let { o.put("width", it) }; height?.let { o.put("height", it) }
            thumb?.let { o.put("thumb", it) }; duration?.let { o.put("duration", it) }
        }

    companion object {
        fun from(o: JSONObject) = Att(o.optString("id"), o.optString("blob"), o.optString("key"), o.optString("name"), o.optString("mime"),
            o.optInt("size"), o.optString("kind", "file"), o.optDoubleOrNull("width"), o.optDoubleOrNull("height"),
            o.optString("thumb").ifEmpty { null }, o.optDoubleOrNull("duration"))
        fun list(a: JSONArray?): List<Att> = if (a == null) emptyList() else (0 until a.length()).map { from(a.getJSONObject(it)) }
    }
}

fun JSONObject.optDoubleOrNull(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null
fun JSONObject.optStringOrNull(k: String): String? = if (has(k) && !isNull(k)) optString(k) else null

data class Contact(val userID: String, var name: String, var pubkey: String, var photo: String = "", var about: String = "",
                   /** My private name for them (never sent). */ var nick: String = "",
                   /** My private tags, comma separated. */ var tags: String = "") {
    val tagList get() = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    fun matches(q: String): Boolean { val t = q.trim(); return t.isEmpty() || name.contains(t, true) || nick.contains(t, true) || tags.contains(t, true) }
}

data class Conv(
    val id: String, var title: String, var members: List<String>, var keyVersion: Int = 0, var updated: Long = 0, var unread: Int = 0,
    var owner: String = "", var admins: List<String> = emptyList(), var left: Boolean = false,
    /** member → [delivered, read] (iPhone time: seconds since 2001). */
    var receipts: MutableMap<String, DoubleArray> = mutableMapOf(),
    /** Disappearing messages for this chat, seconds (0 = off). */
    var timer: Int = 0,
    /** Who can send in this group: "" = everyone, "admins", "owner". */
    var replyRule: String = "",
    /** Chat tools members may NOT use (GroupTools ids, same as iPhone). Creator and admins keep every tool. */
    var toolsOff: List<String> = emptyList(),
) {
    val isGroup get() = id.startsWith("g_")
    fun canManage(me: String) = owner == me || admins.contains(me)
    fun mayUse(tool: String, user: String) = !isGroup || toolsOff.isEmpty() || canManage(user) || tool !in toolsOff
    fun canReply(user: String) = !isGroup || when (replyRule) { "admins" -> canManage(user); "owner" -> user == owner; else -> true }
}

/**
 * Every message on this device, in the order it arrived, with two look-ups kept beside the list (20 Dec 2026): a
 * message by its id, and the messages of one chat. Before, each of these walked the whole list — every message of
 * every chat — once for each message that arrived, each edit, reaction and read receipt, and each time a chat or the
 * chat list was drawn. The more history a phone had, the slower all of it became.
 *
 * Adding at the end (what arriving messages do) keeps the look-ups up to date at once. Anything else — a removal, a
 * replacement, a sort — only marks them stale; they are built again, once, the next time one is asked for.
 * Used under the store's lock, like the list it replaces.
 */
class MsgList : AbstractMutableList<Msg>(), RandomAccess {
    private val list = ArrayList<Msg>()
    private val ids = HashMap<String, Msg>()
    private val convs = HashMap<String, ArrayList<Msg>>()
    private var stale = false

    override val size: Int get() = list.size
    override fun get(index: Int): Msg = list[index]
    override fun add(index: Int, element: Msg) {
        val atEnd = index == list.size
        list.add(index, element)
        if (atEnd && !stale) { ids[element.id] = element; convs.getOrPut(element.conv) { ArrayList() }.add(element) } else stale = true
    }
    override fun removeAt(index: Int): Msg { stale = true; return list.removeAt(index) }
    override fun set(index: Int, element: Msg): Msg { stale = true; return list.set(index, element) }
    override fun clear() { list.clear(); ids.clear(); convs.clear(); stale = false }

    private fun fresh() {
        if (!stale) return
        ids.clear(); convs.clear()
        for (m in list) { ids[m.id] = m; convs.getOrPut(m.conv) { ArrayList() }.add(m) }
        stale = false
    }
    /** The message with this id, or null. */
    fun byId(id: String): Msg? { fresh(); return ids[id] }
    fun has(id: String): Boolean = byId(id) != null
    /** The messages of one chat, in the order they arrived. Do not change the returned list. */
    fun ofConv(conv: String): List<Msg> { fresh(); return convs[conv] ?: emptyList() }
    /** The newest message of every chat. */
    fun lastPerConv(): Map<String, Msg> { fresh(); val out = HashMap<String, Msg>(convs.size * 2); for ((c, l) in convs) if (l.isNotEmpty()) out[c] = l[l.size - 1]; return out }
}

data class Msg(
    val id: String, val conv: String, val from: String, var text: String, val at: Long, val system: Boolean = false, var deleted: Boolean = false,
    val atts: List<Att> = emptyList(), val replyTo: String? = null, var reactions: MutableMap<String, String> = mutableMapOf(),
    /** "task:<id>" or "game:<id>" for cards in the chat. */
    val card: String? = null, var edited: Boolean = false,
    /** View-once media; disappearing time (ms); Magic moment: hidden until (ms). */
    val once: Boolean = false, val expires: Long? = null, val showAt: Long? = null, var opened: Boolean = false,
)

/** Business Tasks: the iPhone's TaskPayload kept as JSON, plus acceptance, parts and comments. */
data class TaskRec(
    val id: String, var conv: String?, var p: JSONObject,
    var acceptance: MutableMap<String, String> = mutableMapOf(),
    var doneBy: MutableMap<String, Double> = mutableMapOf(),
    var comments: MutableList<JSONObject> = mutableListOf(),
    var deleted: Boolean = false, var updated: Long = 0,
    /** Missed-deadline reasons and the owner's review (23 Dec 2026):
     *  {"causes": {user: {"text", "at"}}, "action": extended|accepted|rejected, "note", "by", "at"} — times as on the iPhone. */
    var late: JSONObject = JSONObject(),
) {
    val completedMs: Long? get() = p.optDoubleOrNull("completedAt")?.let { SwiftDate.toMillis(it) }
    /** Still open after its deadline, or finished after it. */
    val missedDeadline: Boolean get() { val d = due ?: return false; return if (status == "done") (completedMs ?: updated) > d else d < System.currentTimeMillis() }
    /** Finished, but after the deadline: no badge point. */
    val noPoint get() = status == "done" && missedDeadline
    /** The people who owe a reason: the assignees, or the creator of a task with nobody assigned. */
    val answerable: List<String> get() = assignees.ifEmpty { listOf(createdBy) }
    /** A reason counts for the deadline it was given after. Returns text and time. */
    fun cause(user: String): Pair<String, Long>? {
        val d = due ?: return null
        val c = late.optJSONObject("causes")?.optJSONObject(user) ?: return null
        val at = SwiftDate.toMillis(c.optDouble("at", 0.0))
        return if (at >= d) c.optString("text") to at else null
    }
    fun owesCause(user: String) = missedDeadline && answerable.contains(user) && cause(user) == null
    /** The owner's decision on this missed deadline: action, note, by, time. */
    val review: JSONObject? get() {
        val d = due ?: return null
        if (late.optString("action").isEmpty()) return null
        return if (SwiftDate.toMillis(late.optDouble("at", 0.0)) >= d) late else null
    }
    val awaitsReview get() = missedDeadline && review == null
    val title get() = p.optString("title")
    val status get() = p.optString("status", "open")
    val assignees: List<String> get() = p.optJSONArray("assignees")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
    val createdBy get() = p.optString("createdBy")
    val due: Long? get() = p.optDoubleOrNull("dueAt")?.let { SwiftDate.toMillis(it) }
    val needsAcceptance get() = p.optBoolean("needsAcceptance")
    fun answer(user: String): String? = acceptance[user]?.substringBefore("|")
}

data class Game(
    val id: String, val conv: String, val x: String, val o: String, var board: String = "---------", var status: String = "invite",
    var winner: String = "", val createdBy: String, var updated: Double = 0.0,
) {
    val moves get() = board.count { it != '-' }
    val turn get() = if (moves % 2 == 0) x else o
    fun mark(u: String) = if (u == x) 'X' else 'O'
}

/** A business-module or Builder record: the iPhone's payload kept as JSON, plus where it lives and who made it.
 *  [conv] = "" means only on this phone. */
data class Rec(val id: String, var conv: String, var owner: String, var by: String, val created: Long, var p: JSONObject, var updated: Double = 0.0, var deletedBy: String = "") {
    fun s(k: String) = p.optString(k)
    val deleted get() = p.optBoolean("deleted")
    fun copyDeep() = copy(p = JsonCopy.obj(p))
}

/** A separate copy of a JSON value, made by walking it.
 *
 *  Screens ask the store for copies of its records, and each copy used to be made by writing the record as text and
 *  reading that text back. With tens of thousands of records that kept the store busy for seconds, many times over,
 *  and whatever else needed the store (the screen, a save) waited behind it (16 Dec 2026, large-store check).
 *  The result is the same as the text way gave, numbers included: a whole number comes out as Int or Long. */
object JsonCopy {
    fun obj(o: JSONObject): JSONObject {
        val n = JSONObject()
        val keys = o.keys()
        while (keys.hasNext()) { val k = keys.next(); n.put(k, value(o.opt(k))) }
        return n
    }
    fun arr(a: org.json.JSONArray): org.json.JSONArray {
        val n = org.json.JSONArray()
        for (i in 0 until a.length()) n.put(value(a.opt(i)))
        return n
    }
    private fun value(v: Any?): Any = when {
        v is JSONObject -> obj(v)
        v is org.json.JSONArray -> arr(v)
        v is String || v is Boolean -> v
        v is Number -> number(v)
        v == null || v === JSONObject.NULL -> JSONObject.NULL
        else -> v.toString()
    }
    private fun number(v: Number): Number {
        val d = v.toDouble(); val l = v.toLong()
        if (d == l.toDouble()) return if (l >= Int.MIN_VALUE && l <= Int.MAX_VALUE) l.toInt() else l
        return if (v is Double) v else (v.toString().toDoubleOrNull() ?: d)
    }
}

/** Local data: chats in a private file, keys in Android's encrypted storage (Keystore-backed). */
class Store private constructor(private val ctx: Context) {
    companion object {
        @Volatile private var inst: Store? = null
        fun get(ctx: Context) = inst ?: synchronized(this) { inst ?: Store(ctx.applicationContext).also { inst = it; runCatching { Currency.load(it) } } }
        /** The store if it is already open (never opens it). */
        fun opened(): Store? = inst
    }

    val dir: File = ctx.filesDir
    val cacheDir: File = ctx.cacheDir
    // Android's key store sometimes is not ready right after the phone starts: tried three times before giving up
    // (one failure used to close the app at once).
    private val secure: android.content.SharedPreferences = run {
        var last: Throwable? = null
        for (n in 1..3) {
            try {
                return@run EncryptedSharedPreferences.create(ctx, "iteam.keys",
                    MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
            } catch (e: Throwable) { last = e; runCatching { Thread.sleep(400L * n) } }
        }
        throw last ?: IllegalStateException("key store")
    }
    private val file = File(ctx.filesDir, "data.json")
    // Copies kept next to the data file: the one before the last write, and one per day. Before, a file that couldn't be
    // read (too big for memory, a half-written field) left an empty store that was then saved over the real data —
    // everything looked wiped after a restart or an update.
    private val prevFile = File(ctx.filesDir, "data.prev.json")
    private val dayFile = File(ctx.filesDir, "data.day.json")
    /** True when the data file was there but none of the copies could be read: nothing is written over it. */
    @Volatile var loadFailed = false


    // Encrypted storage is slow to read, so values are kept in memory after the first read.
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun secret(k: String): String? = cache[k] ?: secure.getString(k, null)?.also { cache[k] = it }
    fun setSecret(k: String, v: String?) {
        if (v == null) cache.remove(k) else cache[k] = v
        secure.edit().putString(k, v).apply()
    }

    /** All keys and settings, for an encrypted backup (session tokens are left out; you sign in again after restoring). */
    fun exportSecrets(): Map<String, String> = secure.all.mapNotNull { (k, v) ->
        if (k == "ck.web" || k.startsWith("relay.") || k.startsWith("backup.")) null else (v as? String)?.let { k to it } }.toMap()
    fun importSecrets(m: Map<String, String>) { cache.clear(); secure.edit().apply { m.forEach { (k, v) -> putString(k, v) } }.commit() }

    var webToken: String
        get() = secret("ck.web") ?: ""
        set(v) { setSecret("ck.web", v) }
    var me: String
        get() = secret("me") ?: ""
        set(v) { setSecret("me", v) }
    var myName: String
        get() = secret("name") ?: ""
        set(v) { setSecret("name", v) }
    var identity: ByteArray?
        get() = secret("identity.v1")?.let { E2E.unb64(it) }
        set(v) { setSecret("identity.v1", v?.let { E2E.b64(it) }); pubCache = null }
    @Volatile private var pubCache: String? = null
    val myPublicKey: String get() = pubCache ?: (identity?.let { E2E.publicKey(it) } ?: "").also { if (it.isNotEmpty()) pubCache = it }

    fun convKey(conv: String, version: Int): ByteArray? = secret("conv.$conv.$version")?.let { E2E.unb64(it) }
    fun setConvKey(conv: String, version: Int, key: ByteArray) { setSecret("conv.$conv.$version", E2E.b64(key)) }

    val contacts = mutableMapOf<String, Contact>()
    val convs = mutableMapOf<String, Conv>()
    val msgs = MsgList()
    val tasks = mutableMapOf<String, TaskRec>()
    val games = mutableMapOf<String, Game>()
    val biz = mutableMapOf<String, Rec>()
    val build = mutableMapOf<String, Rec>()
    val att = mutableMapOf<String, Rec>()
    val fin = mutableMapOf<String, Rec>()
    /** Views posts, events, Check Ins, Care profiles, medicines and doses — p["t"] says which. */
    val misc = mutableMapOf<String, Rec>()
    var since: Long = 0
    /** Envelopes whose group key hasn't arrived yet. */
    val pending = mutableListOf<CloudKit.Incoming>()
    /** Changes saved on this phone while offline: envelope operations waiting to send (file blobs wait in files/outbox). */
    val outbox = mutableListOf<JSONObject>()
    /** Rooms state (personas, joined rooms, private threads) as JSON — see Rooms.kt. */
    var rooms: JSONObject = JSONObject()
    /** My details and app settings (name parts, age, sex, mobile, email, photo, about, privacy, look, bottom bar, modules). */
    var prefs: JSONObject = JSONObject()
    @Volatile var lastSync: Long = 0

    /** How long reading the data file took at this start. */
    @Volatile var loadMs = 0L
    init { val t0 = android.os.SystemClock.elapsedRealtime(); load(); loadMs = android.os.SystemClock.elapsedRealtime() - t0 }

    @Synchronized fun load() {
        if (!file.exists() && !prevFile.exists() && !dayFile.exists()) return
        for (f in listOf(file, prevFile, dayFile)) {
            if (!f.exists() || f.length() == 0L) continue
            val ok = runCatching { parseFile(f); true }.getOrElse { clearAll(); false }
            if (ok) {
                if (f != file) runCatching { f.copyTo(file, overwrite = true) }   // the good copy becomes the data file again
                return
            }
            // Keep the unreadable file for support instead of overwriting it.
            runCatching { f.copyTo(File(ctx.filesDir, "data.bad-${System.currentTimeMillis()}.json"), overwrite = true) }
        }
        loadFailed = true
    }

    /** Entries of the data file that could not be read and were left out at the last start (0 = all read). */
    @Volatile var loadSkipped = 0

    /** Reads the data file piece by piece (16 Dec 2026). It used to be read as one text and then one tree — about three
     *  times the file's size in memory at once — and with a lot of data iTeam took 20 seconds to open, or could not
     *  read its own file at all. The file's format is unchanged. One entry that cannot be read is left out; it no
     *  longer makes the whole file count as unreadable. */
    @Synchronized private fun parseFile(f: File) {
        outbox.clear(); loadSkipped = 0
        android.util.JsonReader(java.io.InputStreamReader(java.io.BufferedInputStream(java.io.FileInputStream(f), 1 shl 16), Charsets.UTF_8)).use { r ->
            r.beginObject()
            while (r.hasNext()) {
                val key = r.nextName()
                when {
                    key == "since" -> since = (jsonValue(r) as? Number)?.toLong() ?: 0L
                    key == "rooms" -> rooms = jsonValue(r) as? JSONObject ?: JSONObject()
                    key == "prefs" -> prefs = jsonValue(r) as? JSONObject ?: JSONObject()
                    r.peek() == android.util.JsonToken.BEGIN_ARRAY -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            val v = jsonValue(r)
                            if (v is JSONObject) runCatching { element(key, v) }.onFailure { loadSkipped++ }
                        }
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }
    }

    /** One JSON value from the stream, as the same kinds of object org.json makes (JSONObject, JSONArray, String, Int / Long / Double, Boolean, NULL). */
    private fun jsonValue(r: android.util.JsonReader): Any = when (r.peek()) {
        android.util.JsonToken.BEGIN_OBJECT -> { val o = JSONObject(); r.beginObject(); while (r.hasNext()) { val k = r.nextName(); o.put(k, jsonValue(r)) }; r.endObject(); o }
        android.util.JsonToken.BEGIN_ARRAY -> { val a = JSONArray(); r.beginArray(); while (r.hasNext()) a.put(jsonValue(r)); r.endArray(); a }
        android.util.JsonToken.STRING -> r.nextString()
        android.util.JsonToken.NUMBER -> {
            val t = r.nextString()
            val whole = if (t.indexOf('.') < 0 && t.indexOf('e') < 0 && t.indexOf('E') < 0) t.toLongOrNull() else null
            if (whole != null) { if (whole >= Int.MIN_VALUE && whole <= Int.MAX_VALUE) whole.toInt() else whole } else t.toDouble()
        }
        android.util.JsonToken.BOOLEAN -> r.nextBoolean()
        android.util.JsonToken.NULL -> { r.nextNull(); JSONObject.NULL }
        else -> throw IllegalStateException("unexpected JSON")
    }

    @Synchronized private fun clearAll() {
        contacts.clear(); convs.clear(); msgs.clear(); tasks.clear(); games.clear(); outbox.clear(); pending.clear()
        biz.clear(); build.clear(); att.clear(); fin.clear(); misc.clear(); rooms = JSONObject(); prefs = JSONObject(); since = 0
    }

    /** One saved entry of the list [key] put back into memory. */
    private fun element(key: String, c: JSONObject) {
        when (key) {
            "contacts" -> contacts[c.getString("u")] = Contact(c.getString("u"), c.getString("n"), c.getString("k"), c.optString("p"), c.optString("ab"), c.optString("nk"), c.optString("tg"))
            "convs" -> {
                val rec = mutableMapOf<String, DoubleArray>()
                c.optJSONObject("rc")?.let { r -> r.keys().forEach { k -> r.optJSONArray(k)?.let { a -> rec[k] = doubleArrayOf(a.optDouble(0, 0.0), a.optDouble(1, 0.0)) } } }
                convs[c.getString("id")] = Conv(c.getString("id"), c.getString("t"), c.getJSONArray("m").strings(), c.optInt("v"), c.optLong("up"), c.optInt("un"),
                    c.optString("o"), c.optJSONArray("a")?.strings() ?: emptyList(), c.optBoolean("l"), rec, c.optInt("tm"), c.optString("rr"), c.optJSONArray("to")?.strings() ?: emptyList())
            }
            "msgs" -> {
                val m = c
                val r = mutableMapOf<String, String>()
                m.optJSONObject("r")?.let { x -> x.keys().forEach { k -> r[k] = x.getString(k) } }
                msgs += Msg(m.getString("id"), m.getString("c"), m.getString("f"), m.getString("t"), m.getLong("at"), m.optBoolean("s"), m.optBoolean("d"),
                    Att.list(m.optJSONArray("a")), m.optStringOrNull("re"), r, m.optStringOrNull("card"), m.optBoolean("e"),
                    m.optBoolean("o1"), if (m.has("x")) m.optLong("x") else null, if (m.has("sa")) m.optLong("sa") else null, m.optBoolean("op"))
            }
            "tasks" -> {
                val t = c
                val acc = mutableMapOf<String, String>(); t.optJSONObject("acc")?.let { x -> x.keys().forEach { acc[it] = x.getString(it) } }
                val parts = mutableMapOf<String, Double>(); t.optJSONObject("parts")?.let { x -> x.keys().forEach { parts[it] = x.getDouble(it) } }
                val com = mutableListOf<JSONObject>(); t.optJSONArray("com")?.forEachObj { com += it }
                tasks[t.getString("id")] = TaskRec(t.getString("id"), t.optStringOrNull("conv"), t.getJSONObject("p"), acc, parts, com, t.optBoolean("del"), t.optLong("up"), t.optJSONObject("late") ?: JSONObject())
            }
            "games" -> {
                val g = c
                games[g.getString("id")] = Game(g.getString("id"), g.getString("c"), g.getString("x"), g.getString("o"), g.getString("b"), g.getString("s"),
                    g.optString("w"), g.optString("by"), g.optDouble("up", 0.0))
            }
            "outbox" -> outbox += c
            "pending" -> pending += CloudKit.Incoming(c.getString("n"), c.getString("f"), c.getString("cr"), c.getString("c"), c.getInt("k"), E2E.unb64(c.getString("b")), c.getLong("at"))
            "biz", "build", "att", "fin", "misc" -> {
                val into = when (key) { "biz" -> biz; "build" -> build; "att" -> att; "fin" -> fin; else -> misc }
                into[c.getString("id")] = Rec(c.getString("id"), c.optString("c"), c.optString("o"), c.optString("by"), c.optLong("cr"), c.getJSONObject("p"), c.optDouble("up", 0.0), c.optString("db"))
            }
        }
    }

    // ---- Writing to disk -----------------------------------------------------------------------------------------
    // The whole store is one file, rewritten in full. That used to happen wherever save() was called — also on the
    // screen's thread (every tab change records usage, every setting) and with the lock held that every screen read
    // waits on, so with a lot of data the app stuttered or stopped answering. Now save() only notes that something
    // changed: one background thread writes a moment later (many changes in a row make one write) and holds the lock
    // only while the text is built, not while it goes to disk. flush() writes at once: when the app leaves the screen,
    // when background work ends, before a backup.
    private val changed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val writeLock = Any()
    /** After "delete everything" or a restore nothing may be written again until the app restarts. */
    @Volatile private var frozen = false
    private val saver = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "iteam-store").apply { isDaemon = true } }

    /** Notes that the store changed; it is written to disk a moment later. Never blocks, safe from any thread. */
    fun save() {
        if (frozen) return
        // A big store takes longer to write: wait about three times that long, so a run of changes (a hundred
        // messages arriving) makes a few writes, not a hundred. Never more than 5 seconds; leaving the app writes at once.
        if (changed.compareAndSet(false, true)) later((lastWriteMs * 3).coerceIn(300L, 5000L))
    }
    /** How long the last write of the data file took. */
    @Volatile private var lastWriteMs = 0L

    private val afterSave = mutableListOf<() -> Unit>()
    /** Runs [f] once the store, as it is now, is safely on disk (after its next write). Used to tell the server
     *  "collected" only for messages that can no longer be lost on this phone. */
    fun onSaved(f: () -> Unit) { synchronized(afterSave) { afterSave += f }; save() }
    private fun later(ms: Long) { saver.schedule({ runCatching { flush() } }, ms, java.util.concurrent.TimeUnit.MILLISECONDS) }

    /** Writes the store to disk now. Never call it while holding the store's lock (inside synchronized(store)). */
    fun flush() {
        synchronized(writeLock) {
            if (frozen) return
            // The data file was there but unreadable: never write an empty store over it.
            if (loadFailed && contacts.isEmpty() && convs.isEmpty() && att.isEmpty()) return
            changed.set(false)                    // a change made from here on asks for its own write
            val waiting = synchronized(afterSave) { afterSave.toList().also { afterSave.clear() } }
            try {
                val t0 = android.os.SystemClock.elapsedRealtime()
                val tmp = File(file.path + ".tmp")
                // Written straight to the file, a piece at a time (it used to be built as one text in memory first).
                java.io.FileOutputStream(tmp).use { fo ->
                    val w = java.io.BufferedWriter(java.io.OutputStreamWriter(fo, Charsets.UTF_8), 1 shl 16)
                    snapshotTo(w); w.flush()
                    runCatching { fo.fd.sync() }          // on the disk before it replaces the old file
                }
                lastWriteMs = android.os.SystemClock.elapsedRealtime() - t0
                // Keep the last good file, and one copy a day, before replacing it.
                if (file.exists() && file.length() > 0) {
                    if (!dayFile.exists() || System.currentTimeMillis() - dayFile.lastModified() > 86_400_000L) runCatching { file.copyTo(dayFile, overwrite = true) }
                    prevFile.delete(); file.renameTo(prevFile)
                }
                if (!tmp.renameTo(file)) throw java.io.IOException("Couldn't replace the data file")
                waiting.forEach { runCatching(it) }
            } catch (e: Throwable) {
                // A full phone or a busy file must not lose the change (it used to crash whoever asked for the save):
                // it stays waiting and is tried again shortly.
                synchronized(afterSave) { afterSave.addAll(0, waiting) }
                changed.set(true); later(5000)
                throw e
            }
        }
    }
    /** Writes only if something is waiting (background work ending, a crash). Waits for the write. */
    fun flushIfChanged() { if (changed.get()) runCatching { flush() } }
    /** The same without waiting, for the screen's thread (the app leaving the screen): written on the background thread now. */
    fun flushSoon() { if (changed.get()) saver.execute { runCatching { flush() } } }

    /** Stops all writing for the rest of this run: the file on disk now belongs to a restore, or must stay deleted. */
    fun freeze() { synchronized(writeLock) { frozen = true; changed.set(false) } }

    /** Writes the whole store as JSON text to [w]. It takes the store's lock only for short pieces (a few hundred
     *  records at a time): it used to hold the lock for the whole text, and on a large store the screen, which reads the
     *  store while it draws, waited for seconds — a frozen screen that Android closed (ANR, 16 Dec 2026: Approvals bell
     *  on Chats while a push was saving). A change that lands between two pieces is in the next save, which that change
     *  asks for. */
    private fun snapshotTo(w: java.io.Writer) {
        /** One list as a JSON array, [each] turned to text under the lock, 300 at a time. */
        fun <T> arr(name: String, items: List<T>, each: (T) -> JSONObject) {
            w.write(",\""); w.write(name); w.write("\":[")
            var first = true
            for (part in items.chunked(300)) {
                val text = synchronized(this) { part.joinToString(",") { each(it).toString() } }
                if (text.isNotEmpty()) { if (!first) w.write(","); w.write(text); first = false }
                Thread.yield()          // let a waiting reader (the screen) in between two pieces
            }
            w.write("]")
        }
        fun recs(name: String, m: Map<String, Rec>) = arr(name, synchronized(this) { m.values.toList() }) { r ->
            JSONObject().put("id", r.id).put("c", r.conv).put("o", r.owner).put("by", r.by).put("cr", r.created).put("p", r.p).put("up", r.updated).put("db", r.deletedBy)
        }
        val head = synchronized(this) {
            val nowMs = System.currentTimeMillis()
            msgs.removeAll { it.expires != null && it.expires < nowMs }
            JSONObject().put("since", since).put("outbox", JSONArray(outbox.takeLast(10_000))).put("rooms", rooms).put("prefs", prefs).toString()
        }
        w.write(head, 0, head.length - 1)               // without the closing brace: the lists follow
        arr("contacts", synchronized(this) { contacts.values.toList() }) { JSONObject().put("u", it.userID).put("n", it.name).put("k", it.pubkey).put("p", it.photo).put("ab", it.about).put("nk", it.nick).put("tg", it.tags) }
        arr("convs", synchronized(this) { convs.values.toList() }) { c ->
            val rc = JSONObject(); c.receipts.forEach { (k, v) -> rc.put(k, JSONArray().put(v[0]).put(v[1])) }
            JSONObject().put("id", c.id).put("t", c.title).put("m", JSONArray(c.members)).put("v", c.keyVersion).put("up", c.updated)
                .put("un", c.unread).put("o", c.owner).put("a", JSONArray(c.admins)).put("l", c.left).put("rc", rc).put("tm", c.timer).put("rr", c.replyRule).put("to", JSONArray(c.toolsOff))
        }
        arr("msgs", synchronized(this) { msgs.takeLast(8000) }) { m ->
            val j = JSONObject().put("id", m.id).put("c", m.conv).put("f", m.from).put("t", m.text).put("at", m.at).put("s", m.system).put("d", m.deleted)
            if (m.atts.isNotEmpty()) j.put("a", JSONArray(m.atts.map { it.json() }))
            m.replyTo?.let { j.put("re", it) }; m.card?.let { j.put("card", it) }
            if (m.reactions.isNotEmpty()) j.put("r", JSONObject(m.reactions as Map<*, *>))
            if (m.edited) j.put("e", true)
            if (m.once) j.put("o1", true); m.expires?.let { j.put("x", it) }; m.showAt?.let { j.put("sa", it) }; if (m.opened) j.put("op", true)
            j
        }
        arr("tasks", synchronized(this) { tasks.values.toList() }) { t ->
            JSONObject().put("id", t.id).put("conv", t.conv).put("p", t.p).put("acc", JSONObject(t.acceptance as Map<*, *>))
                .put("parts", JSONObject(t.doneBy as Map<*, *>)).put("com", JSONArray(t.comments)).put("del", t.deleted).put("up", t.updated).put("late", t.late)
        }
        arr("games", synchronized(this) { games.values.toList() }) { g ->
            JSONObject().put("id", g.id).put("c", g.conv).put("x", g.x).put("o", g.o).put("b", g.board).put("s", g.status).put("w", g.winner).put("by", g.createdBy).put("up", g.updated)
        }
        arr("pending", synchronized(this) { pending.takeLast(500) }) { JSONObject().put("n", it.name).put("f", it.from).put("cr", it.creator).put("c", it.conv).put("k", it.kind).put("b", E2E.b64(it.body)).put("at", it.created) }
        recs("biz", biz); recs("build", build); recs("att", att); recs("fin", fin); recs("misc", misc)
        w.write("}")
    }

    /** Deletes everything iTeam keeps on this phone (data, keys, sign-in). */
    fun wipe() {
        // First stop all writing: a save arriving after the delete used to put the whole file back.
        freeze()
        synchronized(this) {
            cache.clear(); secure.edit().clear().commit()
            file.delete(); File(file.path + ".tmp").delete(); prevFile.delete(); dayFile.delete()
            File(ctx.filesDir, "wallet").deleteRecursively()
        }
    }

    fun signOut() { cache.remove("ck.web"); secure.edit().remove("ck.web").apply() }

    /** "Link with my iPhone" (19 Dec 2026): this device becomes part of that account. Everything of the account it used
     *  before leaves this device (its data stays on the server and on its other devices); the new account's sign-in and
     *  security key are kept. iTeam then starts again on the new account. */
    fun switchAccount(user: String, name: String, identity: ByteArray, token: String, deviceID: String) {
        val push = secret("relay.push")
        synchronized(this) {
            clearAll()
            cache.clear(); secure.edit().clear().commit()
        }
        push?.let { setSecret("relay.push", it) }
        setSecret("ck.web", token); setSecret("relay.device", deviceID); setSecret("relay.user", user)
        me = user; myName = name; this.identity = identity
        setSecret("linked.at", System.currentTimeMillis().toString())
        save()
    }
    fun name(of: String): String = if (of == me) "You" else contacts[of]?.name ?: "Someone"

    /** Safe copies for the screen while the background check may be writing. */
    /** Emulator check only (Probe): how many times each whole-list read ran, and how long the store was held for it. */
    @Volatile var profile = false
    val readStats = java.util.concurrent.ConcurrentHashMap<String, LongArray>()
    inline fun <T> timed(name: String, f: () -> T): T {
        if (!profile) return f()
        val t0 = System.nanoTime()
        try { return f() } finally { val a = readStats.getOrPut(name) { LongArray(2) }; synchronized(a) { a[0]++; a[1] += System.nanoTime() - t0 } }
    }
    fun readStatsLine(): String = readStats.entries.sortedByDescending { it.value[1] }.joinToString("  ") { "${it.key} x${it.value[0]} ${it.value[1] / 1_000_000}ms" }

    @Synchronized fun convList(): List<Conv> = timed("convList") { convs.values.filter { !it.left || it.isGroup }.map { it.copy() }.sortedByDescending { it.updated } }
    @Synchronized fun lastMessages(): Map<String, Msg> = timed("lastMessages") { msgs.lastPerConv() }
    @Synchronized fun messages(conv: String): List<Msg> = timed("messages") { System.currentTimeMillis().let { now -> msgs.ofConv(conv).filter { (it.expires == null || it.expires > now) && (it.showAt == null || it.showAt <= now || it.from == me) } }.sortedBy { it.at }.map { it.copy(reactions = it.reactions.toMutableMap()) } }
    @Synchronized fun message(id: String): Msg? = msgs.byId(id)?.copy()
    @Synchronized fun conv(id: String): Conv? = convs[id]?.copy()
    @Synchronized fun markRead(id: String) { convs[id]?.let { if (it.unread > 0) { it.unread = 0; save() } } }
    @Synchronized fun taskList(): List<TaskRec> = timed("taskList") { tasks.values.filter { !it.deleted }.map { it.copy(p = JsonCopy.obj(it.p)) } }
    @Synchronized fun task(id: String): TaskRec? = tasks[id]?.let { it.copy(p = JsonCopy.obj(it.p), comments = it.comments.toMutableList()) }
    @Synchronized fun game(id: String): Game? = games[id]?.copy()
    @Synchronized fun contactList(): List<Contact> = timed("contactList") { contacts.values.map { it.copy() }.sortedBy { it.name.lowercase() } }
    @Synchronized fun bizList(module: String? = null): List<Rec> = timed("bizList") { biz.values.filter { module == null || it.s("module") == module }.map { it.copyDeep() } }
    @Synchronized fun bizRec(id: String): Rec? = biz[id]?.copyDeep()
    @Synchronized fun attList(): List<Rec> = timed("attList") { att.values.map { it.copyDeep() } }
    @Synchronized fun attRec(id: String): Rec? = att[id]?.copyDeep()
    @Synchronized fun finList(): List<Rec> = timed("finList") { fin.values.map { it.copyDeep() } }
    @Synchronized fun miscList(t: String): List<Rec> = timed("miscList") { misc.values.filter { it.s("t") == t }.map { it.copyDeep() } }
    @Synchronized fun buildList(): List<Rec> = timed("buildList") { build.values.map { it.copyDeep() } }
    @Synchronized fun buildRec(id: String): Rec? = build[id]?.copyDeep()
    @Synchronized fun pref(k: String, def: String = ""): String = prefs.optString(k, def)
    @Synchronized fun prefBool(k: String, def: Boolean): Boolean = if (prefs.has(k)) prefs.optBoolean(k) else def
    @Synchronized fun prefList(k: String, def: List<String>): List<String> = prefs.optJSONArray(k)?.strings() ?: def
    /** Set without writing the file now (the next save carries it) — for things changed many times during a sync. */
    @Synchronized fun setPrefQuiet(k: String, v: String) { prefs.put(k, v) }
    @Synchronized fun setPref(k: String, v: Any?) { if (v == null) prefs.remove(k) else prefs.put(k, if (v is List<*>) JSONArray(v) else v); save() }
    @Synchronized fun photoOf(user: String): String = if (user == me) pref("photo") else contacts[user]?.photo ?: ""
    @Synchronized fun unreadTotal(): Int = convs.values.sumOf { it.unread }
}

inline fun JSONArray.forEachObj(f: (JSONObject) -> Unit) { for (i in 0 until length()) optJSONObject(i)?.let(f) }
fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }


/** The chat tools a group's creator can switch off for members (same ids as iPhone GroupTools). */
object GroupTools {
    val all = listOf("camera" to "Camera", "photos" to "Photos & videos", "document" to "Document", "once" to "View once", "link" to "Link",
        "voice" to "Voice notes", "task" to "New task", "poll" to "Poll", "meeting" to "Meeting", "approval" to "Approval", "grievance" to "Grievance",
        "recommend" to "Recommend", "games" to "Games", "relax" to "Relax", "event" to "Event", "magic" to "Magic moment")
}
