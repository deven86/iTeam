package com.jondhale.iteam

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Same events as the iPhone app (Swift Codable JSON). Dates are seconds since 1 Jan 2001. */
object SwiftDate {
    private const val REF = 978307200.0
    fun now(): Double = System.currentTimeMillis() / 1000.0 - REF
    fun toMillis(d: Double): Long = ((d + REF) * 1000).toLong()
    fun from(ms: Long): Double = ms / 1000.0 - REF
}

/** Swift enum case with one unnamed value: {"case": {"_0": payload}}. */
fun ev(case: String, payload: JSONObject) = JSONObject().put(case, JSONObject().put("_0", payload))
/** Swift enum case with named values: {"case": {...}}. */
fun evNamed(case: String, values: JSONObject) = JSONObject().put(case, values)
fun newID() = UUID.randomUUID().toString().uppercase()

/** One check of the server at a time in this app (the screen's loop, the live line and a push could overlap and handle
 *  the same messages twice). */
private val pollLock = Any()
@Volatile private var lastBulkAt = 0L

class Sync(internal val store: Store, private val cloud: CloudKit = newCloud(store)) {
    /** link: "req/<id>" or "fin/<id>" when the alert can carry a one-tap Approve. */
    data class Notice(val conv: String, val title: String, val text: String, val link: String? = null, val approval: Boolean = false)

    val me get() = store.me
    val cloudKit get() = cloud

    fun directID(a: String, b: String) = "d_" + listOf(a, b).sorted().joinToString("|")
    private fun peer(conv: String): String? = if (conv.startsWith("d_")) conv.drop(2).split("|").firstOrNull { it != me } else null
    fun peerOf(conv: String) = peer(conv)

    /** Sign-in step: who am I, and is this Apple ID already used on an iPhone with another key? */
    fun connect(name: String, replaceIfConflict: Boolean): String? {
        val id = cloud.me(); store.me = id
        if (name.isNotBlank()) store.myName = name.trim()
        val remote = cloud.profile(id)
        if (store.identity == null) {
            // A reinstall or a new phone: the same key comes back with the recovery PIN, if one was set.
            if (remote != null && !replaceIfConflict && runCatching { (cloud as? RelayCloud)?.keyboxSet() }.getOrNull() == true) return "pin"
            if (remote != null && !replaceIfConflict) return "conflict"
            store.identity = E2E.newIdentity()
            // A brand-new key: a locked copy of the old one would bring the wrong key back next time.
            if (remote != null) { runCatching { (cloud as? RelayCloud)?.keyboxDelete() }; store.setPref("keybox.set", "") }
        }
        if (remote == null || remote.pubkey != store.myPublicKey) {
            if (remote != null && !replaceIfConflict) return "conflict"
            cloud.saveProfile(id, store.myName.ifBlank { "Android user" }, store.myPublicKey, replace = true)
        } else if (name.isNotBlank() && remote.name != store.myName) {
            cloud.saveProfile(id, store.myName, store.myPublicKey, replace = false)
        }
        if (store.myName.isBlank() && remote != null) store.myName = remote.name
        store.save()
        return null
    }

    /** Sign-in with the recovery PIN: brings back the same security key. Returns null when done, else what went wrong. */
    fun connectWithPin(name: String, pin: String): String? {
        val relay = cloud as? RelayCloud ?: return "Not available"
        val id = cloud.me()
        val (key, tag) = KeyBox.derive(pin, id)
        val box = try { relay.keyboxOpen(tag) } catch (e: CloudError) {
            return when (e.message) { "wrong" -> "Wrong PIN"; "locked" -> "Too many wrong tries. Try again tomorrow, or choose “I forgot my PIN”."; else -> e.message ?: "Couldn't check the PIN" }
        }
        val identity = KeyBox.open(box, key) ?: return "Wrong PIN"
        store.identity = identity
        store.setPref("keybox.set", "1")
        // If the saved key is older than the one in my profile, the profile follows the key I now hold.
        connect(name, replaceIfConflict = true)
        return null
    }

    /** Saves (or changes) the recovery PIN: locks my key with it and stores the locked copy on the server. */
    fun setRecoveryPin(pin: String) {
        val relay = cloud as? RelayCloud ?: throw CloudError("Not available on this version")
        val identity = store.identity ?: throw CloudError("No key on this phone yet")
        val (key, tag) = KeyBox.derive(pin, me)
        relay.keyboxPut(KeyBox.lock(identity, key), tag)
        store.setPref("keybox.set", "1")
    }
    fun recoveryPinSet(): Boolean = store.pref("keybox.set") == "1" ||
        (runCatching { (cloud as? RelayCloud)?.keyboxSet() }.getOrNull() == true).also { if (it) store.setPref("keybox.set", "1") }

    fun rename(name: String) {
        store.myName = name.trim()
        cloud.saveProfile(me, store.myName, store.myPublicKey, replace = false)
    }

    private fun directs() = synchronized(store) { store.convs.values.filter { it.id.startsWith("d_") && !it.left && peer(it.id) != null }.map { it.id } }

    /** Saves my details; the name goes on my public profile, the photo to people I chat with (or everyone). */
    fun saveMyDetails(first: String, last: String, photo: ByteArray?, photoChanged: Boolean) {
        val name = listOf(first.trim(), last.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        if (name.isNotEmpty()) store.myName = name
        val everyone = !store.prefBool("photoContactsOnly", true)
        cloud.saveProfile(me, store.myName, store.myPublicKey, replace = false,
            pic = if (everyone && photoChanged) photo else null, clearPic = photoChanged && (photo == null || !everyone))
        if (photoChanged) sendPhotoToContacts()
    }

    fun sendPhotoToContacts() {
        val b64 = store.pref("photo")
        val body = JSONObject().put("photo", if (b64.isEmpty()) JSONObject() else JSONObject().put("_0", b64))
        for (c in directs()) runCatching { send(c, body) }
    }

    fun sendAbout() {
        val text = if (store.prefBool("aboutContacts", true)) store.pref("about") else ""
        for (c in directs()) runCatching { send(c, JSONObject().put("about", JSONObject().put("_0", text))) }
    }

    /** Shares a contact in a chat (same text as the iPhone), and tells that person they were recommended. */
    fun recommend(contactID: String, convID: String, ctx: android.content.Context? = null) {
        val c = store.contacts[contactID] ?: return
        fun safe(s: String) = s.replace('+', '-').replace('/', '_').trimEnd('=')
        val link = "iteam://add?u=${c.userID}&k=${safe(c.pubkey)}&n=" + java.net.URLEncoder.encode(c.name, "UTF-8").replace("+", "%20") + "&r=1"
        // QR only — no link to forward. The person scans it (camera, or Add contact → Scan from a photo).
        val card = ctx?.let { runCatching { Media.bitmap(it, Media.qrCard(link, "Scan to add ${c.name}"), "QR – ${c.name}.jpg") }.getOrNull() }
        if (card != null) sendText(convID, "👤 I recommend ${c.name} — scan the QR to add them", atts = listOf(card.att), files = mapOf(card.blob))
        else sendText(convID, "👤 I recommend ${c.name} — tap to add: $link")
        val direct = directID(me, contactID)
        if (store.convs.containsKey(direct)) runCatching { sendText(direct, "📣 I recommended you to ${store.conv(convID)?.title ?: "a chat"}") }
    }

    fun inviteLink(): String {
        fun safe(s: String) = s.replace('+', '-').replace('/', '_').trimEnd('=')
        return "iteam://add?u=${me}&k=${safe(store.myPublicKey)}&n=" + java.net.URLEncoder.encode(store.myName, "UTF-8").replace("+", "%20")
    }

    /** Adds a contact from an "iteam://add?…" link; the key is checked against their iCloud profile. */
    fun addContact(text: String): String {
        // Accepts iteam://add?u=… and the web/iPhone share links (…?u=… or …&u=…).
        val u = Regex("[?&]u=([^&\\s]+)").find(text)?.groupValues?.get(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") }
            ?: throw IllegalArgumentException("Paste or scan an iTeam invite link")
        return addContactID(u)
    }

    /** Adds someone by iTeam ID (Nearby, Rooms reveal, group members). */
    fun addContactID(u: String): String {
        val p = cloud.profile(u) ?: throw IllegalArgumentException(
            if (BuildConfig.RELAY && !u.startsWith("u_")) "This iPhone user hasn't turned on Android chat yet. Ask them: iTeam Settings → Talk to Android users → Turn on."
            else "That person isn't on iTeam yet")
        return synchronized(store) {
            val oldKey = store.contacts[u]?.pubkey
            store.contacts[u] = Contact(u, p.name, p.pubkey, p.pic, store.contacts[u]?.about ?: "")
            val conv = directID(me, u)
            // They reinstalled (new key): forget the old chat key so new messages use the new one.
            if (oldKey != null && oldKey != p.pubkey) store.setSecret("conv.$conv.0", null)
            store.convs.getOrPut(conv) { Conv(conv, p.name, listOf(me, u), updated = System.currentTimeMillis()) }
            store.save()
            conv
        }.also { conv ->
            if (store.pref("photo").isNotEmpty()) runCatching { send(conv, JSONObject().put("photo", JSONObject().put("_0", store.pref("photo")))) }
            if (store.prefBool("aboutContacts", true) && store.pref("about").isNotEmpty()) runCatching { send(conv, JSONObject().put("about", JSONObject().put("_0", store.pref("about")))) }
        }
    }

    /** 19 Dec 2026: the profile of someone new is fetched here, before the store is locked. It used to be fetched inside
     *  the lock while their message was handled, and every screen waited on the network meanwhile. */
    private fun prefetchContacts(part: List<CloudKit.Incoming>) {
        val unknown = part.map { it.from }.distinct().filter { it != me && it.isNotEmpty() && synchronized(store) { store.contacts[it] == null } }
        for (id in unknown.take(10)) {
            val p = runCatching { cloud.profile(id) }.getOrNull() ?: continue
            synchronized(store) { if (store.contacts[id] == null) store.contacts[id] = Contact(id, p.name, p.pubkey) }
        }
    }

    private fun contact(id: String): Contact {
        store.contacts[id]?.let { return it }
        val p = cloud.profile(id) ?: throw CloudError(tr("unknown user"))
        return Contact(id, p.name, p.pubkey).also { store.contacts[id] = it }
    }

    private val keyChecked = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** After a reinstall a person has a new key. Re-reads it (at most every 10 minutes per person); true when it changed. */
    fun refreshKeyIfChanged(user: String): Boolean {
        val now = System.currentTimeMillis()
        if (now - (keyChecked[user] ?: 0L) < 600_000L) return false
        keyChecked[user] = now
        val c = store.contacts[user] ?: return false
        val p = runCatching { cloud.profile(user) }.getOrNull() ?: return false
        if (p.pubkey.isEmpty() || p.pubkey == c.pubkey) return false
        c.pubkey = p.pubkey
        store.setSecret("conv.${directID(me, user)}.0", null)
        store.save()
        // Deven's Web Network: a reinstalled teammate gets everything we share back, without asking.
        Thread { runCatching { webAnswer(user) } }.start()
        return true
    }

    private val sendKeyChecked = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun key(conv: String, version: Int): ByteArray? {
        if (conv.startsWith("g_")) return store.convKey(conv, version)
        val saved = store.convKey(conv, 0)
        val other = if (conv.startsWith("s_")) me else peer(conv) ?: return saved
        val pub = if (other == me) store.myPublicKey else (runCatching { contact(other).pubkey }.getOrNull() ?: return saved)
        // 14 Dec 2026 (same as the iPhone): the saved key of a one-to-one chat is only good for the public key it was
        // made from. It used to be kept for ever, so one that outlived a restore or a new set-up locked every message.
        // Every 6 hours per person, in the background: has their key changed on the server? (Until now a sender only
        // found out when a message FROM them would not open, which never happens if their messages are not arriving.)
        if (other != me && System.currentTimeMillis() - (sendKeyChecked[other] ?: 0L) > 6 * 3_600_000L) {
            sendKeyChecked[other] = System.currentTimeMillis()
            Thread { runCatching { refreshKeyIfChanged(other) } }.start()
        }
        if (saved != null && store.pref("convpub.$conv") == pub) return saved
        val fresh = E2E.pairwiseKey(store.identity ?: return saved, pub, conv)
        store.setConvKey(conv, 0, fresh); store.setPref("convpub.$conv", pub)
        if (saved != null && other != me && !saved.contentEquals(fresh)) {
            CrashReport.crumb("chat key replaced (it did not match the person's current key)")
            Thread { runCatching { webAnswer(other) } }.start()      // send again what we share, now readable
        }
        return fresh
    }

    // MARK: Send

    /** Encrypts and sends one event to everyone in the chat, uploading [files] (blob name → encrypted bytes) first,
     *  then applies it here too. */
    /** Relax for [minutes] (0 = end). In a direct chat the other person can't message me meanwhile. */
    fun relax(convID: String, minutes: Int) =
        send(convID, evNamed("relax", JSONObject().put("until", SwiftDate.now() + minutes * 60)), loud = minutes > 0, hintText = if (minutes > 0) "😌 Relaxing for $minutes min" else null)

    /** (until ms, who) when someone is relaxing in this chat right now. */
    fun relaxing(convID: String): Pair<Long, String>? = store.prefs.optJSONObject("relax.$convID")?.let { o ->
        o.optLong("u").takeIf { it > System.currentTimeMillis() }?.let { it to o.optString("by") } }

    /** Events this device sent: their echo (the copy for my other devices) is not applied here a second time. */
    private val sentHere = java.util.Collections.synchronizedSet(object : LinkedHashSet<String>() {
        override fun add(element: String): Boolean { if (size > 3000) iterator().let { it.next(); it.remove() }; return super.add(element) } })

    /** Called (on the sending thread) when a change of mine is shown before it has been sent — a photo while it uploads. */
    @Volatile var onLocalChange: (() -> Unit)? = null

    fun send(convID: String, body: JSONObject, loud: Boolean = false, hintText: String? = null, files: Map<String, ByteArray> = emptyMap(), only: Set<String>? = null, also: Set<String> = emptySet()) {
        val event = JSONObject().put("id", newID()).put("conv", convID).put("from", me).put("at", SwiftDate.now()).put("body", body)
        sentHere.add(event.getString("id"))
        val (sealed, hint, to) = synchronized(store) {
            val conv = store.convs[convID] ?: throw CloudError(tr("Unknown chat"))
            val version = if (conv.isGroup) conv.keyVersion else 0
            val k = key(convID, version) ?: throw CloudError(tr("No key for this chat yet — wait a moment and try again"))
            val sealedBody = E2E.sealVersioned(event.toString().toByteArray(), k, version)
            val h = if (loud && hintText != null) {
                val j = JSONObject().put("n", store.myName).put("b", hintText.take(140)).put("k", body.keys().next())
                if (conv.isGroup) j.put("t", conv.title)
                E2E.b64(E2E.sealVersioned(j.toString().toByteArray(), k, version))
            } else null
            // `also`: people the record itself names (a store's team, admins, owner): this phone's member list of the chat may be behind.
            Triple(sealedBody, h, (conv.members + also.filter { it.isNotEmpty() && it !in conv.members }).filter { it != me && (only == null || it in only) })
        }
        // 19 Dec 2026: with a photo or file, my own copy shows at once (like WhatsApp); the upload and the sending
        // follow. Anything the server can't take now waits in the outbox and goes by itself later.
        var shown = false
        if (files.isNotEmpty()) {
            if (files.values.any { it.size > 100 * 1_048_576 }) throw CloudError(tr("File too large (100 MB max)"))
            synchronized(store) { apply(event, me, convID, mutableListOf()); store.save() }
            shown = true
            runCatching { onLocalChange?.invoke() }
        }
        // Offline: the change is saved on this phone and sent automatically when the network is back.
        // 20 Dec 2026: the photos and files of one message go up three at a time. They went one after another, so a
        // message with ten photos took ten times as long as a message with one before anyone received it.
        var offline = false
        val obDir = java.io.File(store.dir, "outbox")
        val errors: List<Pair<String, Throwable?>> = when {
            files.isEmpty() -> emptyList()
            files.size == 1 -> files.map { (name, bytes) -> name to runCatching { cloud.uploadBlob(name, bytes) }.exceptionOrNull() }
            else -> {
                val pool = java.util.concurrent.Executors.newFixedThreadPool(minOf(3, files.size))
                try {
                    files.map { (name, bytes) -> name to pool.submit(java.util.concurrent.Callable<Throwable?> { runCatching { cloud.uploadBlob(name, bytes) }.exceptionOrNull() }) }
                        .map { (name, f) -> name to runCatching { f.get() }.getOrElse { it } }
                } finally { pool.shutdown() }
            }
        }
        for ((name, e) in errors) {
            if (e == null) continue
            if (e is AuthNeeded || (e !is java.io.IOException && !shown)) throw e
            // Could not go now: kept on this phone and sent by itself when the network is back.
            offline = true; obDir.mkdirs(); java.io.File(obDir, name).writeBytes(files.getValue(name))
        }
        // 19 Dec 2026: a copy for my other devices too (the PC and the phone of one person), like the iPhone has always
        // done — a message sent from the PC never reached the sender's own phone. Quiet: you don't get a notification
        // for your own message.
        val echo = cloud.envelope(me, me, convID, 0, false, sealed, null)
        if (offline && to.isNotEmpty()) {
            synchronized(store) { to.forEach { store.outbox += cloud.envelope(it, me, convID, 0, loud, sealed, hint) }; store.outbox += echo; if (!shown) apply(event, me, convID, mutableListOf()); store.save() }
            return
        }
        // A group where one member can't be reached used to throw before saving my own copy, so the sender
        // never saw their message (and kept resending it). Now: delivered to anyone → shown in my chat.
        var partial: PartialDelivery? = null
        val ops = to.map { cloud.envelope(it, me, convID, 0, loud, sealed, hint) }
        if (ops.isNotEmpty()) try { cloud.modify(ops + echo) } catch (e: PartialDelivery) { partial = e } catch (e: Exception) {
            if (e is AuthNeeded || (e !is java.io.IOException && !shown)) throw e
            synchronized(store) { store.outbox += ops; store.outbox += echo; if (!shown) apply(event, me, convID, mutableListOf()); store.save() }
            return
        }
        synchronized(store) {
            if (!shown) apply(event, me, convID, mutableListOf())
            store.save()
        }
        partial?.let { throw it }
    }

    /** Sends a group key to members (kind 1, sealed with each person's pairwise key). */
    /** Sends a group's current key to one person again (restore after their reinstall). */
    fun shareCurrentKey(conv: String, user: String): Boolean {
        val c = store.convs[conv] ?: return false
        val k = store.convKey(conv, c.keyVersion) ?: return false
        runCatching { shareKey(conv, c.keyVersion, k, listOf(user)) }.onFailure { return false }
        return true
    }

    private fun shareKey(conv: String, version: Int, key: ByteArray, to: List<String>) {
        val plain = JSONObject().put("conv", conv).put("version", version).put("key", E2E.b64(key)).toString().toByteArray()
        val ops = to.filter { it != me }.map { u ->
            val pk = E2E.pairwiseKey(store.identity!!, contact(u).pubkey, "key:$conv")
            cloud.envelope(u, me, conv, 1, false, E2E.sealVersioned(plain, pk, 0), null)
        }
        if (ops.isNotEmpty()) cloud.modify(ops)
    }

    private fun groupPayload(c: Conv, members: List<String>, version: Int): JSONObject {
        val arr = JSONArray(members.map { id ->
            JSONObject().put("id", id).put("name", if (id == me) store.myName else store.name(id))
                .put("role", if (id == c.owner) "owner" else if (c.admins.contains(id)) "admin" else "member")
        })
        return JSONObject().put("title", c.title).put("members", arr).put("keyVersion", version).put("reply", c.replyRule.ifEmpty { "all" })
            .put("off", JSONArray(c.toolsOff))
    }

    /** Group setting (17 Dec 2026, creator only): the chat tools members may not use. */
    fun setToolsOff(convID: String, off: List<String>) {
        val c = store.conv(convID) ?: return
        if (c.owner != me || c.left) return
        synchronized(store) { c.toolsOff = off; store.save() }
        send(convID, ev("group", groupPayload(c, c.members, c.keyVersion)), loud = false)
    }

    /** Group setting: who can send ("all", "admins" = admins and creator, "owner" = creator only). */
    fun setReplyRule(convID: String, rule: String) {
        val c = store.conv(convID) ?: return
        if (!c.canManage(me)) return
        synchronized(store) { c.replyRule = if (rule == "all") "" else rule }
        send(convID, ev("group", groupPayload(c, c.members, c.keyVersion)), loud = false)
    }

    /** Creator and admins rename a group (same "group" event the phones send). */
    fun renameGroup(convID: String, title: String) {
        val c = store.conv(convID) ?: return
        if (!c.canManage(me) || c.left || title.isBlank()) return
        synchronized(store) { store.convs[convID]?.title = title.trim(); store.save() }
        val now = store.conv(convID) ?: return
        send(convID, ev("group", groupPayload(now, now.members, now.keyVersion)), loud = false)
    }

    fun createGroup(title: String, people: List<String>): String {
        val id = "g_" + newID()
        val key = E2E.newKey()
        val members = listOf(me) + people.distinct().filter { it != me }.take(255)
        synchronized(store) {
            store.setConvKey(id, 1, key)
            store.convs[id] = Conv(id, title, members, keyVersion = 1, updated = System.currentTimeMillis(), owner = me)
            store.save()
        }
        shareKey(id, 1, key, members)
        val c = store.conv(id)!!
        send(id, ev("group", groupPayload(c, members, 1)), loud = true, hintText = "${store.myName} added you to “$title”")
        return id
    }

    /** Owner and admins remove a member (same as iPhone): a new group key goes to the others only, and the change is
     *  sent with the old key so the removed person also learns it. The owner cannot be removed. */
    fun removeMember(convID: String, user: String) {
        val c = store.conv(convID) ?: return
        if (!c.canManage(me) || c.left || user == c.owner || user == me || user !in c.members) return
        val remaining = c.members - user
        val newV = c.keyVersion + 1
        val key = E2E.newKey()
        store.setConvKey(convID, newV, key)
        shareKey(convID, newV, key, remaining)
        send(convID, ev("group", groupPayload(c.copy(admins = c.admins - user), remaining, newV)), loud = false)
        synchronized(store) { store.convs[convID]?.let { it.members = remaining; it.admins = it.admins - user; it.keyVersion = maxOf(it.keyVersion, newV) }; store.save() }
    }

    /** Make a member an admin, or take it back (owner and admins only; the owner stays owner). Same event as iPhone. */
    fun setAdmin(convID: String, user: String, admin: Boolean) {
        val c = store.conv(convID) ?: return
        if (!c.canManage(me) || c.left || user == c.owner || user !in c.members) return
        val admins = (if (admin) c.admins + user else c.admins - user).distinct()
        synchronized(store) { store.convs[convID]?.admins = admins; store.save() }
        val now = store.conv(convID) ?: return
        send(convID, ev("group", groupPayload(now, now.members, now.keyVersion)), loud = false)
    }

    fun addMembers(convID: String, people: List<String>) {
        val c = store.conv(convID) ?: return
        val new = people.filter { !c.members.contains(it) }.take((256 - c.members.size).coerceAtLeast(0))
        if (new.isEmpty()) return
        val key = store.convKey(convID, c.keyVersion) ?: throw CloudError(tr("No group key yet"))
        shareKey(convID, c.keyVersion, key, new)
        val all = c.members + new
        synchronized(store) { store.convs[convID]?.members = all }
        send(convID, ev("group", groupPayload(c, all, c.keyVersion)), loud = true,
            hintText = "${store.myName} added ${new.joinToString { store.name(it) }}")
    }

    fun leave(convID: String) {
        send(convID, JSONObject().put("leave", JSONObject()))
        synchronized(store) { store.convs[convID]?.left = true; store.save() }
    }

    fun sendText(convID: String, text: String, replyTo: String? = null, atts: List<Att> = emptyList(), files: Map<String, ByteArray> = emptyMap(),
                 once: Boolean = false, showAt: Long? = null) {
        val p = JSONObject().put("id", newID()).put("text", text).put("attachments", JSONArray(atts.map { it.json() }))
        if (replyTo != null) p.put("replyTo", replyTo)
        if (once) p.put("once", true)
        if (showAt != null) p.put("at", SwiftDate.from(showAt))
        store.conv(convID)?.timer?.takeIf { it > 0 }?.let { p.put("ttl", it) }
        val preview = text.ifBlank {
            when (atts.firstOrNull()?.kind) { "image" -> "📷 Photo"; "video" -> "🎬 Video"; "audio" -> "🎤 Voice note"; null -> ""; else -> "📎 File" }
        }
        send(convID, ev("message", p), loud = showAt == null, hintText = if (once) "👁 View-once photo" else preview, files = files)
    }

    fun setTimer(convID: String, seconds: Int) = send(convID, evNamed("chatTimer", JSONObject().put("seconds", seconds)))
    fun markOpened(msgID: String) = synchronized(store) { store.msgs.byId(msgID)?.opened = true; store.save() }

    fun react(convID: String, msgID: String, emoji: String?) {
        val v = JSONObject().put("id", msgID); if (emoji != null) v.put("emoji", emoji)
        send(convID, evNamed("react", v))
    }
    fun unsend(convID: String, msgID: String) = send(convID, evNamed("unsend", JSONObject().put("id", msgID)))

    /** "Delete for everyone": 15 minutes after sending — the sender, or a group owner/admin. */
    fun canUnsend(m: Msg): Boolean {
        if (m.deleted || System.currentTimeMillis() - m.at > 15 * 60_000L) return false
        if (m.from == me) return true
        return store.conv(m.conv)?.let { it.isGroup && it.canManage(me) } ?: false
    }

    /** Deletes a chat and everything in it from this phone (direct chat: the contact too). Groups are left first. */
    fun deleteChatAndData(convID: String) {
        val c = store.conv(convID)
        if (c != null && c.isGroup && !c.left) runCatching { leave(convID) }
        val peer = if (c != null && !c.isGroup) peer(convID) else null
        synchronized(store) {
            store.msgs.removeAll { it.conv == convID }
            store.tasks.entries.removeAll { it.value.conv == convID }
            store.convs.remove(convID)
            if (peer != null && store.convs.values.none { it.isGroup && peer in it.members }) store.contacts.remove(peer)
            store.save()
        }
    }

    /** "Delete for me": removes it from this phone only (sent or received, any time). */
    fun deleteForMe(m: Msg) { synchronized(store) { store.msgs.removeAll { it.id == m.id }; store.save() } }
    fun edit(convID: String, msgID: String, text: String) = send(convID, evNamed("edit", JSONObject().put("id", msgID).put("text", text)))

    /** Read receipt up to the newest message from others (iPhone shows blue ticks). */
    fun readReceipt(convID: String) {
        val newest = synchronized(store) { store.msgs.ofConv(convID).lastOrNull { it.from != me && !it.system }?.at } ?: return
        val t = SwiftDate.from(newest)
        val key = "rr.$convID"
        if ((store.secret(key)?.toDoubleOrNull() ?: 0.0) >= t) return
        store.setSecret(key, t.toString())
        val read = store.prefBool("readReceipts", true)
        runCatching { send(convID, evNamed("receipt", JSONObject().put("delivered", t).put("read", if (read) t else 0.0))) }
    }

    // MARK: Tasks

    private val taskFields = listOf("title", "notes", "status", "priority", "dueAt", "policy", "assignees", "repeat", "followUp")

    fun createTask(convID: String, title: String, notes: String, assignees: List<String>, due: Long?, priority: Int, everyone: Boolean, followUp: JSONObject? = null,
                   policy: String = "any", personSteps: Map<String, List<String>> = emptyMap(), taskID: String = "") {
        val now = SwiftDate.now()
        val stamps = JSONObject(); taskFields.forEach { stamps.put(it, now) }
        val p = JSONObject().put("id", taskID.ifEmpty { newID() }).put("title", title).put("notes", notes).put("status", "open").put("priority", priority)
            .put("policy", policy).put("assignees", JSONArray(assignees)).put("createdBy", me).put("createdAt", now)
            .put("stamps", stamps).put("repeatRule", "none")
        if (due != null) p.put("dueAt", SwiftDate.from(due))
        if (followUp != null) p.put("followUp", followUp.toString())   // iPhone sends it as a JSON string
        if (assignees.any { it != me } && !everyone) p.put("needsAcceptance", true)
        val who = if (assignees.isEmpty()) "the group" else assignees.joinToString { store.name(it) }
        send(convID, ev("task", p), loud = true, hintText = "📋 New task for $who: $title")
        // Group task "each a checklist": every person's own steps.
        var pos = 0.0
        for ((person, steps) in personSteps.toSortedMap()) if (person in assignees) for (step in steps.map { it.trim() }.filter { it.isNotEmpty() }) {
            checklistSave(p.getString("id"), convID, null, step, false, pos, assignee = person); pos += 1
        }
    }

    /** Changes fields of a task (last change wins per field, like the iPhone). */
    fun updateTask(id: String, change: String, loud: Boolean = false, mutate: (JSONObject) -> List<String>) {
        val (convID, p) = synchronized(store) {
            val t = store.tasks[id] ?: return
            val p = JSONObject(t.p.toString())
            val fields = mutate(p)
            val st = p.optJSONObject("stamps") ?: JSONObject()
            val now = SwiftDate.now()
            fields.forEach { st.put(it, now) }
            p.put("stamps", st).put("change", change)
            Pair(t.conv, p)
        }
        if (convID == null) return
        send(convID, ev("task", p), loud = loud, hintText = "📋 ${p.optString("title")}: $change")
    }

    fun setTaskStatus(id: String, status: String) = updateTask(id, if (status == "done") "completed it" else "set it to ${if (status == "inProgress") "In progress" else "To do"}", loud = status == "done") { p ->
        p.put("status", status)
        if (status == "done") p.put("completedAt", SwiftDate.now()).put("completedBy", me) else { p.remove("completedAt"); p.remove("completedBy") }
        listOf("status")
    }.also { if (status == "done") spawnNext(id) }

    /** "Everyone must finish" tasks: when every assignee finished their part, the task is done (same rule as iPhone; repairs stuck ones). */
    fun settleGroupTasks() {
        for (t in store.tasks.values) {
            if (t.deleted || t.p.optString("policy") != "all" || t.status == "done") continue
            val people = t.assignees; if (people.isEmpty() || !people.all { t.doneBy.containsKey(it) }) continue
            val last = people.mapNotNull { t.doneBy[it] }.maxOrNull() ?: SwiftDate.now()
            t.p.put("status", "done").put("completedAt", last).put("completedBy", people.maxByOrNull { t.doneBy[it] ?: 0.0 })
            val st = t.p.optJSONObject("stamps") ?: JSONObject()
            st.put("status", maxOf(st.optDouble("status", 0.0), last)); t.p.put("stamps", st)
            t.updated = System.currentTimeMillis()
        }
    }

    /** Recurring task finished → the person who finished it creates the next one (same as iPhone). */
    private fun spawnNext(id: String) {
        val t = store.task(id) ?: return
        val rule = t.p.optString("repeatRule", "none"); if (rule == "none") return
        val c = java.util.Calendar.getInstance().apply { timeInMillis = t.due ?: System.currentTimeMillis() }
        fun step() = when (rule) { "daily" -> c.add(java.util.Calendar.DAY_OF_YEAR, 1); "weekly" -> c.add(java.util.Calendar.WEEK_OF_YEAR, 1)
            "monthly" -> c.add(java.util.Calendar.MONTH, 1); "yearly" -> c.add(java.util.Calendar.YEAR, 1); else -> {} }
        step(); while (c.timeInMillis < System.currentTimeMillis()) step()
        runCatching {
            createTask(t.conv ?: return, t.title, t.p.optString("notes"), t.assignees, if (t.due != null) c.timeInMillis else null, t.p.optInt("priority", 1), t.assignees.isEmpty())
            val newest = store.taskList().filter { it.title == t.title && it.id != id }.maxByOrNull { it.updated }
            if (newest != null) {
                updateTask(newest.id, "set it to repeat") { p -> p.put("repeatRule", rule); listOf("repeat") }
                store.setPref("task.remind.${newest.id}", store.prefList("task.remind.$id", emptyList()))
            }
        }
    }

    /** An assignee's reason for missing the deadline (23 Dec 2026). */
    fun taskCause(id: String, text: String) {
        val t = store.task(id) ?: return; val conv = t.conv ?: return
        if (text.isBlank()) return
        send(conv, ev("taskLate", JSONObject().put("taskID", id).put("kind", "cause").put("text", text.trim())), loud = true, hintText = "gave the reason for a missed deadline")
    }

    /** The owner's decision on a missed deadline: extended (with the new deadline), accepted or rejected. */
    fun taskReview(id: String, action: String, note: String, newDue: Long? = null) {
        val t = store.task(id) ?: return; val conv = t.conv ?: return
        if (t.createdBy != me) return
        val p = JSONObject().put("taskID", id).put("kind", "action").put("text", note.trim()).put("action", action)
        if (action == "extended" && newDue != null) p.put("newDue", SwiftDate.from(newDue))
        send(conv, ev("taskLate", p), loud = true, hintText = "reviewed a missed deadline")
    }

    fun answerTask(id: String, accept: Boolean, note: String) {
        val conv = store.task(id)?.conv ?: return
        send(conv, evNamed("taskAccept", JSONObject().put("taskID", id).put("accept", accept).put("note", note)), loud = true,
            hintText = "${if (accept) "accepted" else "declined"} a task")
    }

    fun taskPart(id: String, done: Boolean) {
        val conv = store.task(id)?.conv ?: return
        send(conv, evNamed("taskPart", JSONObject().put("taskID", id).put("done", done)), loud = done)
        synchronized(store) { settleGroupTasks(); store.save() }
    }

    fun comment(id: String, text: String) {
        val conv = store.task(id)?.conv ?: return
        send(conv, ev("comment", JSONObject().put("id", newID()).put("taskID", id).put("body", text)), loud = true, hintText = "💬 $text")
    }

    fun deleteTask(id: String) {
        val conv = store.task(id)?.conv ?: return
        send(conv, evNamed("taskDelete", JSONObject().put("id", id)), loud = store.task(id)?.assignees?.any { it != me } == true)
    }

    // MARK: X and O

    fun gameInvite(convID: String, opponent: String) {
        val p = JSONObject().put("id", "xo_" + newID()).put("kind", "xo").put("xPlayer", me).put("oPlayer", opponent)
            .put("board", "---------").put("action", "invite").put("at", SwiftDate.now())
        send(convID, ev("game", p), loud = true, hintText = "🎮 ${store.myName} challenged you to X and O")
    }

    fun gameAct(id: String, action: String, cell: Int? = null) {
        val g = store.game(id) ?: return
        val p = JSONObject().put("id", g.id).put("kind", "xo").put("xPlayer", g.x).put("oPlayer", g.o).put("board", g.board)
            .put("action", action).put("at", SwiftDate.now())
        if (cell != null) p.put("cell", cell)
        send(g.conv, ev("game", p), loud = true, hintText = "🎮 X and O: your move")
    }

    // MARK: Receive

    var changed = false
        private set

    /** Sends what was saved while offline (files first, then the messages), oldest first. */
    fun flushOutbox() {
        val obDir = java.io.File(store.dir, "outbox")
        obDir.listFiles()?.sortedBy { it.lastModified() }?.forEach { f ->
            try { cloud.uploadBlob(f.name, f.readBytes()) }
            catch (e: java.io.IOException) { throw e }          // no network, or the server is busy: everything waits
            catch (e: AuthNeeded) { throw e }                   // signed out: everything waits
            catch (e: Throwable) {
                // The server refused this file (too big, or this account's file space on the server is used up): it can
                // never go, and must not hold up everything behind it. 20 Dec 2026: the sender is told in the chat. It
                // used to be dropped without a word, and the message went out with a file nobody could open.
                runCatching { fileRefused(f.name, e.message.orEmpty()) }
            }
            f.renameTo(java.io.File(store.dir, "outbox-sent.tmp"))
        }
        while (true) {
            val batch = synchronized(store) { store.outbox.take(200).toList() }
            if (batch.isEmpty()) return
            try { cloud.modify(batch) } catch (e: PartialDelivery) { /* someone can't be reached: don't block the rest */ }
            synchronized(store) { repeat(batch.size) { if (store.outbox.isNotEmpty()) store.outbox.removeAt(0) }; store.save() }
        }
    }

    /** A line in the chat, on this device only, saying which file of my message did not go and why. */
    private fun fileRefused(blob: String, why: String) {
        synchronized(store) {
            val m = store.msgs.lastOrNull { it.from == me && it.atts.any { a -> a.blob == blob } } ?: return
            val name = m.atts.firstOrNull { it.blob == blob }?.name.orEmpty()
            val now = System.currentTimeMillis()
            store.msgs += Msg(newID(), m.conv, me, "⚠️ " + tr("Not sent") + (if (name.isEmpty()) "" else " — $name") + ": " +
                why.ifEmpty { tr("the server did not accept this file") } + ". " + tr("Send it again later."), now, system = true)
            store.convs[m.conv]?.let { it.updated = maxOf(it.updated, now) }
            store.save()
        }
        runCatching { onLocalChange?.invoke() }
    }

    fun poll(): List<Notice> = synchronized(pollLock) { pollOnce() }

    private fun pollOnce(): List<Notice> {
        runCatching { flushOutbox() }
        // Network first, outside the lock, so the screen never waits on it.
        val fresh = cloud.inbox(me, store.since)
        val mark = cloud.inboxMark()
        val out = pollInPieces(fresh).toMutableList()
        // Only once these are written to the phone's disk is the server told they were collected.
        if (fresh.isNotEmpty()) store.onSaved { cloud.inboxCommit(mark) }
        // Bulk data (repairs, replays, history): at most every 30 s, a few MB at a time, after the live items (19 Dec 2026).
        if (cloud.lanesOn && System.currentTimeMillis() - lastBulkAt > 30_000) {
            lastBulkAt = System.currentTimeMillis()
            runCatching {
                val bulk = cloud.inboxBulk(); val bm = cloud.bulkMark()
                if (bulk.isNotEmpty()) { out += pollInPieces(bulk); store.onSaved { cloud.bulkCommit(bm) } }
            }
        }
        // Deven's Web Network: ask newly learned people while recovering; once a day compare company data with the other owner / admins.
        runCatching { webAskEveryone(); webDailyCheck() }
        runCatching { bResendRecentOnce() }
        runCatching { reqRepairStock() }
        return out
    }

    /** Applies what arrived a few entries at a time. The store's lock is let go between the pieces, so the screen —
     *  which reads the store while it draws — never waits for a whole catch-up (16 Dec 2026: it all ran under one
     *  lock, and a phone catching up on thousands of entries stopped answering). */
    private fun pollInPieces(fresh: List<CloudKit.Incoming>): List<Notice> {
        val notices = mutableListOf<Notice>()
        val incoming = synchronized(store) {
            val retry = store.pending.toList()
            val names = retry.mapTo(HashSet()) { it.name }
            store.lastSync = System.currentTimeMillis()
            val all = retry + fresh.filter { it.name !in names }
            if (all.isNotEmpty()) store.pending.clear()
            all
        }
        if (incoming.isEmpty()) { changed = false; return notices }
        for (part in incoming.chunked(20)) {
            prefetchContacts(part)
            synchronized(store) {
                for (inc in part) {
                    if (inc.created > store.since) store.since = inc.created
                    if (inc.creator.isNotEmpty() && inc.creator != inc.from) continue
                    val ok = runCatching { process(inc, notices) }.getOrDefault(true)
                    if (!ok && System.currentTimeMillis() - inc.created < 7L * 86_400_000) store.pending += inc
                }
            }
            Thread.yield()
        }
        synchronized(store) { settleGroupTasks(); store.save() }
        changed = true
        return notices
    }

    /** false = keep for later (key not here yet). */
    private fun process(inc: CloudKit.Incoming, notices: MutableList<Notice>): Boolean {
        val (version, sealed) = E2E.split(inc.body) ?: return true
        if (inc.kind == 1) {
            val pub = if (inc.from == me) store.myPublicKey else contact(inc.from).pubkey
            val pk = E2E.pairwiseKey(store.identity ?: return false, pub, "key:" + inc.conv)
            val share = JSONObject(String(E2E.open(sealed, pk)))
            if (share.getString("conv") != inc.conv) return true
            store.setConvKey(inc.conv, share.getInt("version"), E2E.unb64(share.getString("key")))
            store.convs[inc.conv]?.let { if (share.getInt("version") > it.keyVersion) it.keyVersion = share.getInt("version") }
            return true
        }
        val k = key(inc.conv, version) ?: return false
        var plain = runCatching { E2E.open(sealed, k) }.getOrNull()
        // A direct chat that can't be opened: the other person may have reinstalled (new key). Re-read their key once.
        if (plain == null && inc.conv.startsWith("d_") && inc.from != me && refreshKeyIfChanged(inc.from))
            plain = key(inc.conv, version)?.let { k2 -> runCatching { E2E.open(sealed, k2) }.getOrNull() }
        if (plain == null) return false
        val e = runCatching { JSONObject(String(plain)) }.getOrNull() ?: return true
        if (inc.from == me && e.optString("id") in sentHere) return true   // my own echo, already applied when I sent it
        apply(e, inc.from, inc.conv, notices)
        return true
    }

    /** The direct chat with someone, made if needed. */
    fun ensureDirect(user: String): String { val id = directID(me, user); synchronized(store) { ensureConv(id, user) }; store.save(); return id }

    private fun ensureConv(id: String, from: String): Conv = store.convs.getOrPut(id) {
        val p = peer(id)
        Conv(id, if (p != null) contact(p).name else "Group", if (p != null) listOf(me, p) else listOf(me, from))
    }

    /** True while earlier events are being put back ("send all data again"): no unread counts, alerts, change lines or auto-replies. */
    private var replaying = false

    private fun apply(e: JSONObject, from: String, convID: String, notices: MutableList<Notice>) {
        val body = e.optJSONObject("body") ?: return
        val case = body.keys().asSequence().firstOrNull() ?: return
        val v = body.optJSONObject(case) ?: JSONObject()
        val p = v.optJSONObject("_0")
        // "Send all data again" (same rules as the iPhone): earlier events of this chat with their original author and time.
        // Honoured from the other person of a direct chat or the group's owner / admin; anyone else may only re-send their own.
        // Deven's Web Network: quiet messages between phones.
        if (case == "web") {
            if (from == me || replaying || p == null || from in store.prefList("blocked", emptyList())) return
            when (p.optString("kind")) {
                "ask" -> if (SwiftDate.toMillis(e.optDouble("at", SwiftDate.now())) > System.currentTimeMillis() - 7 * 86_400_000L) Thread { runCatching { webAnswer(from) } }.start()
                "sent" -> { val h = Web.helpers(store); h.put(from, h.optInt(from) + p.optInt("n")); store.setPrefQuiet("web.helpers", h.toString()) }
                "digest" -> Thread { runCatching { webCompare(p, from) } }.start()
                "ids" -> Thread { runCatching { webFill(p, from) } }.start()
                "want" -> Thread { runCatching { webGive(p, from) } }.start()
            }
            return
        }
        if (case == "replay") {
            if (replaying) return
            // History from my own iPhone for this newly linked device (19 Dec 2026): always trusted, and the chat is
            // made if this device does not have it yet. Any other replay of my own is my own copy of what I sent.
            val mine = from == me && p?.optBoolean("mine") == true
            if (from == me && !mine) return
            val c = store.convs[convID] ?: if (mine) ensureConv(convID, from) else return
            if (c.isGroup && from !in c.members && !mine) return
            // While I am getting my data back (I asked, 48 hours) any member of this chat may put history back;
            // otherwise a person can only re-send what they wrote themselves.
            val trusted = mine || Web.recovering(store) || (p?.optBoolean("share") == true && mayShareHistory(from, c))
            val unread = c.unread
            replaying = true
            try {
                p?.optJSONArray("items")?.forEachObj { item ->
                    val author = item.optString("from")
                    val inner = item.optJSONObject("body")?.keys()?.asSequence()?.firstOrNull()
                    if (inner == null || inner == "replay" || author.isEmpty()) return@forEachObj
                    if (!trusted && author != from) return@forEachObj
                    runCatching { apply(item, author, convID, mutableListOf()) }
                    if (trusted) store.setPrefQuiet("web.received", (Web.received(store) + Web.size(item)).toString())
                }
            } finally { replaying = false }
            c.unread = unread
            return
        }
        val atSwift = e.optDouble("at", SwiftDate.now())
        val at = SwiftDate.toMillis(atSwift)
        val conv = ensureConv(convID, from)
        val who = if (from == me) "You" else store.name(from)
        val quick: String? = runCatching {
            val items = p?.optJSONArray("items")
            when (case) {
                "build" -> (0 until (items?.length() ?: 0)).map { items!!.getJSONObject(it) }.firstOrNull { it.optString("kind") == "req" }?.let { "req/" + it.optString("id") }
                "finance" -> (0 until (items?.length() ?: 0)).map { items!!.getJSONObject(it) }.firstOrNull { it.optString("status") == "pending" }?.let { "fin/" + it.optString("id") }
                else -> null
            }
        }.getOrNull()
        // Something waiting for my decision: the alert opens the Approvals inbox.
        val decision: Boolean = quick != null || runCatching {
            val items = p?.optJSONArray("items")
            val list = (0 until (items?.length() ?: 0)).map { items!!.getJSONObject(it) }
            when (case) {
                "approval" -> true
                "attendance" -> list.any { !it.optBoolean("deleted") && (it.optString("status") == "pending" || it.optString("status") == "waiting") }
                "society" -> list.any { it.optString("kind") == "visitor" && it.optString("status") == "waiting" || it.optString("kind") == "bill" && it.optString("status") == "verifying" }
                "biz" -> p?.optString("status") == "Claimed"
                else -> false
            }
        }.getOrDefault(false)
        fun line(text: String, system: Boolean, id: String = newID(), atts: List<Att> = emptyList(), replyTo: String? = null, card: String? = null, notify: Boolean = true) {
            if (store.msgs.has(id)) return
            if (replaying && system) return   // no change lines for history that is being put back
            store.msgs += Msg(id, convID, from, text, at, system, atts = atts, replyTo = replyTo, card = card)
            conv.updated = maxOf(conv.updated, at)
            if (from != me && notify && !replaying) {
                conv.unread += 1
                notices += Notice(convID, if (conv.isGroup) "${store.name(from)} · ${conv.title}" else store.name(from), text, quick, decision)
            }
        }
        // Blocked people: their messages are dropped (they aren't told).
        if (case == "message" && from != me && from in store.prefList("blocked", emptyList())) return
        when (case) {
            "message" -> if (p != null && (from == me || conv.canReply(from))) {
                val atts = Att.list(p.optJSONArray("attachments"))
                val showAt = p.optDoubleOrNull("at")?.let { SwiftDate.toMillis(it) }?.takeIf { it > System.currentTimeMillis() }
                val ttl = p.optInt("ttl", 0)
                line(p.optString("text"), false, p.getString("id"), atts, p.optStringOrNull("replyTo"), notify = showAt == null || from == me)
                val i = store.msgs.indexOfLast { it.id == p.getString("id") }
                if (i >= 0) store.msgs[i] = store.msgs[i].copy(once = p.optBoolean("once"), expires = if (ttl > 0) at + ttl * 1000L else null, showAt = showAt)
                // Someone who reinstalled asks for their company data again ("Restore my company data").
                if (from != me && !replaying && !conv.isGroup && p.optString("text").startsWith(RESTORE_ASK) && at > System.currentTimeMillis() - 7 * 86_400_000L) {
                    Thread { runCatching { attRestore(from) } }.start()
                }
                // 🛎️ Company desk: welcome, auto-answers, informant (only when the desk is on, on this device).
                if (from != me && !replaying && !conv.isGroup && CompanyDesk.on(store)) {
                    val (cid, txt, t) = Triple(convID, p.optString("text"), at)
                    Thread { runCatching { CompanyDesk.incoming(this, cid, from, txt, t) } }.start()
                }
            }
            "edit" -> store.msgs.byId(v.optString("id"))?.takeIf { it.from == from }?.let { it.text = v.optString("text"); it.edited = true }
            "unsend" -> {
                // The sender, or a group owner/admin removing it for everyone.
                val byAdmin = conv.isGroup && conv.canManage(from)
                store.msgs.byId(v.optString("id"))?.takeIf { it.from == from || byAdmin }?.let { it.text = "This message was deleted"; it.deleted = true }
            }
            "react" -> store.msgs.byId(v.optString("id"))?.let { m ->
                val emoji = v.optStringOrNull("emoji")
                if (emoji == null) m.reactions.remove(from) else m.reactions[from] = emoji
            }
            "receipt" -> conv.receipts[from] = doubleArrayOf(v.optDouble("delivered", 0.0).let { if (it.isNaN()) 0.0 else it },
                v.optDouble("read", 0.0).let { if (it.isNaN()) 0.0 else it })
            "group" -> if (p != null) {
                conv.title = p.optString("title", conv.title)
                val m = p.optJSONArray("members") ?: JSONArray()
                val ids = mutableListOf<String>(); val admins = mutableListOf<String>()
                m.forEachObj { o ->
                    val id = o.getString("id"); ids += id
                    if (id != me && store.contacts[id] == null) runCatching { contact(id) }
                    if (store.contacts[id] != null && o.optString("name").isNotEmpty() && id != me) store.contacts[id]!!.name = store.contacts[id]!!.name.ifEmpty { o.optString("name") }
                    when (o.optString("role")) { "owner" -> conv.owner = id; "admin" -> admins += id }
                }
                val added = ids.filter { !conv.members.contains(it) }
                val removed = conv.members.filter { it !in ids && it != me }
                conv.members = ids; conv.admins = admins
                if (removed.isNotEmpty() && ids.contains(me)) line("$who removed ${removed.joinToString { store.name(it) }}", true, notify = false)
                conv.keyVersion = maxOf(conv.keyVersion, p.optInt("keyVersion"))
                if (p.has("reply")) {
                    val rule = p.optString("reply").let { if (it == "all") "" else it }
                    if (rule != conv.replyRule) {
                        conv.replyRule = rule
                        line("$who set who can reply: " + (if (rule == "admins") "only admins and the creator" else if (rule == "owner") "only the creator" else "everyone"), true, notify = false)
                    }
                }
                if (p.has("off")) {
                    val off = p.optJSONArray("off")?.strings() ?: emptyList()
                    if (off != conv.toolsOff) {
                        conv.toolsOff = off
                        line(if (off.isEmpty()) "$who allowed every chat tool for members" else "$who changed what members can use in this chat", true, notify = false)
                    }
                }
                if (!ids.contains(me)) { conv.left = true; line("You were removed from this group", true, notify = false) }
                else if (added.isNotEmpty() && added.size < ids.size) line("$who added ${added.joinToString { store.name(it) }}", true, notify = false)
                else if (added.size == ids.size) line("$who created the group “${conv.title}”", true, notify = from != me)
            }
            "leave" -> { conv.members = conv.members - from; line("${store.name(from)} left", true, notify = false) }
            "task" -> if (p != null) applyTask(p, from, convID, ::line)
            "taskDelete" -> store.tasks[v.optString("id")]?.let { t ->
                if (t.createdBy == from) { t.deleted = true; t.updated = System.currentTimeMillis(); line("🗑 $who deleted the task “${t.title}”", true, notify = false); taskHist(t.id, "🗑 $who deleted the task") }
            }
            "taskAccept" -> store.tasks[v.optString("taskID")]?.let { t ->
                if (!t.assignees.contains(from)) return@let
                val accept = v.optBoolean("accept"); val note = v.optString("note")
                t.acceptance[from] = (if (accept) "accepted" else "declined") + if (note.isEmpty()) "" else "|$note"
                t.updated = System.currentTimeMillis()
                line("${if (accept) "🤝" else "✋"} $who ${if (accept) "accepted" else "declined"} the task “${t.title}”${if (note.isEmpty()) "" else " — $note"}", true)
                taskHist(t.id, "${if (accept) "🤝" else "✋"} $who ${if (accept) "accepted" else "declined"} the task${if (note.isEmpty()) "" else " — $note"}")
            }
            "taskLate" -> if (p != null) store.tasks[p.optString("taskID")]?.let { t ->
                val text = p.optString("text")
                if (p.optString("kind") == "cause") {
                    if (!t.answerable.contains(from) || text.isEmpty()) return@let
                    val causes = t.late.optJSONObject("causes") ?: JSONObject().also { t.late.put("causes", it) }
                    if ((causes.optJSONObject(from)?.optDouble("at", 0.0) ?: 0.0) > atSwift) return@let
                    causes.put(from, JSONObject().put("text", text).put("at", atSwift))
                    t.updated = System.currentTimeMillis()
                    line("🔴 $who gave the reason for the missed deadline of “${t.title}”: ${text.take(200)}", true)
                    taskHist(t.id, "🔴 $who gave the reason for the missed deadline: $text")
                } else {
                    // Only the owner of the task decides.
                    val a = p.optString("action")
                    if (from != t.createdBy || a !in listOf("extended", "accepted", "rejected")) return@let
                    if (t.late.optDouble("at", 0.0) > atSwift) return@let
                    t.late.put("action", a).put("note", text).put("by", from).put("at", atSwift)
                    val newDue = p.optDoubleOrNull("newDue")
                    if (a == "extended" && newDue != null) {
                        val stamps = t.p.optJSONObject("stamps") ?: JSONObject().also { t.p.put("stamps", it) }
                        if (stamps.optDouble("dueAt", 0.0) <= atSwift) { t.p.put("dueAt", newDue); stamps.put("dueAt", atSwift) }
                    }
                    t.updated = System.currentTimeMillis()
                    val what = when (a) { "extended" -> "extended the deadline" + (newDue?.let { " to " + java.text.SimpleDateFormat("d MMM yyyy, h:mm a", java.util.Locale.getDefault()).format(java.util.Date(SwiftDate.toMillis(it))) } ?: ""); "accepted" -> "accepted the reason"; else -> "did not accept the reason" }
                    line("🔴 $who $what — “${t.title}”" + (if (text.isEmpty()) "" else ": ${text.take(200)}"), true)
                    taskHist(t.id, "🔴 $who $what" + (if (text.isEmpty()) "" else ": $text"))
                }
            }
            "taskPart" -> store.tasks[v.optString("taskID")]?.let { t ->
                val done = v.optBoolean("done")
                if (done) t.doneBy[from] = atSwift else t.doneBy.remove(from)
                t.updated = System.currentTimeMillis()
                line("${if (done) "✅" else "↩︎"} $who marked their part ${if (done) "done" else "not done"} — “${t.title}”", true)
                taskHist(t.id, "${if (done) "✅" else "↩︎"} $who marked their part ${if (done) "done" else "not done"}")
            }
            "comment" -> if (p != null) store.tasks[p.optString("taskID")]?.let { t ->
                if (t.comments.none { it.optString("id") == p.optString("id") }) {
                    t.comments += JSONObject(p.toString()).put("from", from).put("at", at)
                    t.updated = System.currentTimeMillis()
                    line("💬 $who on “${t.title}”: ${p.optString("body").take(140)}", true)
                    taskHist(t.id, "💬 $who: ${p.optString("body").take(300)}")
                }
            }
            "game" -> if (p != null && p.optString("kind", "xo") == "xo") applyGame(p, from, convID, atSwift, ::line)
            "biz" -> if (p != null) applyBiz(p, from, convID) { t -> line(t, true, notify = from != me) }
            "build" -> if (p != null) applyBuild(p, from, convID) { t -> line(t, true, notify = from != me) }
            "attendance" -> if (p != null) applyAttendance(p, from, convID, atSwift) { t -> line(t, true, notify = from != me) }
            "finance" -> if (p != null) applyFinance(p, from, convID) { t -> line(t, true, notify = from != me) }
            "photo" -> if (from != me) store.contacts[from]?.photo = v.optString("_0")
            "about" -> if (from != me) store.contacts[from]?.about = v.optString("_0")
            "post", "postReact", "postComment", "invite", "rsvp", "checkIn", "care", "medicine", "dose" -> applyMisc(case, v, p, from, convID, atSwift) { t, n -> line(t, true, notify = n && from != me) }
            "crmGroup", "crmLead", "crmActivity", "crmQuoteAnswer", "society", "gymMember", "gymTrainerAnswer", "gymPlan", "gymSession", "gymPayment", "gymPhoto" ->
                applyPhase3b(case, v, p, from, convID, atSwift) { t -> line(t, true, notify = from != me) }
            "relax" -> {
                val until = v.optDouble("until", 0.0); val on = SwiftDate.toMillis(until) > System.currentTimeMillis()
                synchronized(store) { store.prefs.put("relax.$convID", JSONObject().put("u", if (on) SwiftDate.toMillis(until) else 0L).put("by", from)) }
                val verb = if (from == me) "are" else "is"
                line(if (on) "😌 $who $verb relaxing till ${java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(SwiftDate.toMillis(until)))} — messages paused" else "😊 $who ended relax", true, notify = false)
            }
            "chatTimer" -> { conv.timer = v.optInt("seconds"); val s = conv.timer
                line(if (s == 0) "⏱ $who turned off disappearing messages" else "⏱ $who turned on disappearing messages — new messages disappear after ${timerName(s)}", true, notify = false) }
            "doc", "checklist", "taskFile", "expense", "approval", "decision", "poll", "vote", "meeting", "meetingVote", "meetingAttend", "prescription", "rxAnswer", "vault", "healthEvent", "survey", "album" ->
                applyExtras(case, v, p, from, convID, atSwift) { t, card, n -> line(t, card == null, card = card, notify = n && from != me) }
            "postSeen", "facetime", "nowPlaying" -> {}
            else -> {}
        }
    }

    private fun applyTask(p: JSONObject, from: String, convID: String, line: (String, Boolean, String, List<Att>, String?, String?, Boolean) -> Unit) {
        val id = p.getString("id")
        val who = if (from == me) "You" else store.name(from)
        val existing = store.tasks[id]
        if (existing == null) {
            store.tasks[id] = TaskRec(id, if (convID.startsWith("s_")) null else convID, p, updated = System.currentTimeMillis())
            val assignees = p.optJSONArray("assignees")?.strings() ?: emptyList()
            val text = if (assignees.contains(me) && from != me) "📋 $who assigned you “${p.optString("title")}”${if (p.optBoolean("needsAcceptance")) " — accept or decline" else ""}"
                else "📋 $who created the task “${p.optString("title")}”"
            line(text, true, "task.$id", emptyList(), null, "task:$id", true)
            taskHist(id, "📋 $who created the task" + (if (assignees.isEmpty()) "" else " for " + assignees.joinToString { store.name(it) }))
            return
        }
        // Last writer wins per field.
        val mine = existing.p.optJSONObject("stamps") ?: JSONObject()
        val theirs = p.optJSONObject("stamps") ?: JSONObject()
        val created = p.optDouble("createdAt", 0.0)
        var changed = false
        for (f in taskFields) {
            val t = theirs.optDouble(f, created); val o = mine.optDouble(f, -1e12)
            if (t <= o) continue
            mine.put(f, t)
            val key = if (f == "repeat") "repeatRule" else f
            if (f == "status") { listOf("completedAt", "completedBy").forEach { k -> if (p.has(k)) existing.p.put(k, p.get(k)) else existing.p.remove(k) } }
            if (f == "followUp" && !p.has("followUp")) continue
            if (p.has(key)) existing.p.put(key, p.get(key)) else existing.p.remove(key)
            changed = true
        }
        existing.p.put("stamps", mine)
        if (changed) {
            existing.updated = System.currentTimeMillis()
            line("📋 $who ${p.optString("change").ifEmpty { "updated" }} — “${existing.title}”", true, newID(), emptyList(), null, null, from != me)
            taskHist(id, "📋 $who ${p.optString("change").ifEmpty { "updated the task" }}")
        }
    }

    private fun applyGame(p: JSONObject, from: String, convID: String, at: Double, line: (String, Boolean, String, List<Att>, String?, String?, Boolean) -> Unit) {
        val id = p.getString("id")
        var g = store.games[id]
        val who = if (from == me) "You" else store.name(from)
        if (g == null) {
            if (p.optString("action") != "invite" || (from != p.optString("xPlayer") && from != p.optString("oPlayer"))) return
            g = Game(id, convID, p.optString("xPlayer"), p.optString("oPlayer"), createdBy = from)
            store.games[id] = g
        }
        if (from != g.x && from != g.o || at < g.updated) return
        val other = if (from == g.x) g.o else g.x
        val otherName = if (other == me) "you" else store.name(other)
        var text = ""
        when (p.optString("action")) {
            "invite" -> text = "🎮 $who challenged $otherName to X and O"
            "accept" -> { if (g.status != "invite" || from == g.createdBy) return; g.status = "playing"; text = "🎮 $who accepted — ${if (g.turn == me) "your" else store.name(g.turn) + "'s"} move" }
            "decline" -> { if (g.status != "invite") return; g.status = "declined"; text = "🎮 $who declined the X and O game" }
            "move" -> {
                val c = p.optInt("cell", -1)
                if (g.status != "playing" || c !in 0..8 || g.turn != from || g.board[c] != '-') return
                val b = g.board.toCharArray(); b[c] = g.mark(from); g.board = String(b)
                val w = winner(g.board)
                if (w != null) { g.status = "won"; g.winner = if (w == 'X') g.x else g.o; text = "🏆 $who won X and O against $otherName!" }
                else if (!g.board.contains('-')) { g.status = "draw"; text = "🤝 X and O ended in a draw" }
            }
            "resign" -> { if (g.status != "playing") return; g.status = "won"; g.winner = other; text = "🏳️ $who resigned — ${if (other == me) "you win" else store.name(other) + " wins"}" }
            else -> return
        }
        g.updated = at
        if (text.isNotEmpty()) line(text, true, newID(), emptyList(), null, "game:$id", true)
    }

    companion object {
        private val lines = listOf(listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8), listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8), listOf(0, 4, 8), listOf(2, 4, 6))
        fun winner(b: String): Char? = lines.firstOrNull { l -> b[l[0]] != '-' && b[l[0]] == b[l[1]] && b[l[1]] == b[l[2]] }?.let { b[it[0]] }
    }
}
