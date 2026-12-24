package com.jondhale.iteam

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Attendance and Finance — same records, permissions and routing as the iPhone.

// MARK: - Attendance data (full objects: the iPhone needs every key)

object AttData {
    fun company(name: String, owner: String) = JSONObject().put("name", name).put("ownerID", owner).put("adminConvID", "").put("admins", JSONArray())
        .put("dutyStart", 570).put("dutyEnd", 1110).put("grace", 15).put("halfDayAfter", 60).put("weeklyOff", JSONArray().put(1))
        .put("selfPunch", true).put("needPhoto", false).put("needGeo", false).put("needQR", false).put("kiosk", true)
        .put("lat", 0.0).put("lon", 0.0).put("radius", 200.0).put("qrSecret", "").put("leaveTypes", JSONArray(listOf("Casual", "Sick", "Earned")))
    fun member(userID: String, first: String, last: String, mobile: String) = JSONObject().put("userID", userID).put("first", first).put("last", last)
        .put("sex", "").put("department", "").put("designation", "").put("mobile", mobile).put("email", "").put("fields", JSONArray())
        .put("pinHash", "").put("active", true)
    fun entry() = JSONObject().put("method", "manual").put("qrIn", "").put("qrOut", "").put("note", "").put("markedBy", "")
    fun leave(from: Long, to: Long, half: Boolean, type: String, paid: Boolean, reason: String) = JSONObject()
        .put("from", SwiftDate.from(from)).put("to", SwiftDate.from(to)).put("halfDay", half).put("type", type).put("paid", paid)
        .put("reason", reason).put("files", JSONArray()).put("decidedBy", "").put("note", "")
    fun holiday(name: String) = JSONObject().put("name", name).put("type", "govt")

    val statuses = listOf("present", "grace", "late", "halfday", "absent", "leave", "unpaid", "holiday", "off")
    fun label(s: String) = when (s) {
        "present" -> "Present"; "grace" -> "Present (grace)"; "late" -> "Late"; "halfday" -> "Half day"; "absent" -> "Absent"
        "leave" -> "Paid leave"; "unpaid" -> "Unpaid leave"; "holiday" -> "Holiday"; "off" -> "Weekly off"; "open" -> "Not marked yet"
        else -> s.replaceFirstChar { it.uppercase() }
    }
    fun code(s: String) = when (s) { "present" -> "P"; "grace" -> "G"; "late" -> "L"; "halfday" -> "H"; "absent" -> "A"; "leave" -> "PL"; "unpaid" -> "UL"; "holiday" -> "HO"; "off" -> "WO"; else -> "·" }
    fun color(s: String): Long = when (s) {
        "present" -> 0xFF34C759; "grace" -> 0xFF30B0C7; "late" -> 0xFFFF9500; "halfday" -> 0xFFFFCC00; "absent" -> 0xFFFF3B30
        "leave" -> 0xFF5856D6; "unpaid" -> 0xFFAF52DE; "holiday" -> 0xFF007AFF; "off" -> 0xFF8E8E93; else -> 0xFFC7C7CC
    }
    private fun fmt() = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    fun key(ms: Long): String = fmt().format(Date(ms))
    fun date(key: String): Long = runCatching { fmt().parse(key)!!.time }.getOrDefault(System.currentTimeMillis())
    fun minutes(ms: Long): Int { val c = Calendar.getInstance().apply { timeInMillis = ms }; return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE) }
    fun clock(min: Int) = "%d:%02d %s".format(((min / 60) + 11) % 12 + 1, min % 60, if (min < 720) "AM" else "PM")
    fun auto(inAt: Long, start: Int, c: JSONObject): String {
        val m = minutes(inAt)
        return when {
            m <= start -> "present"
            m <= start + c.optInt("grace", 15) -> "grace"
            m <= start + c.optInt("halfDayAfter", 60) -> "late"
            else -> "halfday"
        }
    }
}

val Rec.ak get() = s("kind")
/** Visiting staff: paid by the hour, kept apart from regular employees. */
val Rec.isVisiting get() = d.optBoolean("visiting")

/** Every in–out pair of the day (ms), the first one included. */
fun attPairs(d: JSONObject): List<Pair<Long, Long?>> {
    val p = mutableListOf<Pair<Long, Long?>>()
    d.optDoubleOrNull("inAt")?.let { p += SwiftDate.toMillis(it) to d.optDoubleOrNull("outAt")?.let { o -> SwiftDate.toMillis(o) } }
    d.optJSONArray("more")?.let { a -> for (i in 0 until a.length()) { val x = a.getJSONObject(i)
        x.optDoubleOrNull("inAt")?.let { p += SwiftDate.toMillis(it) to x.optDoubleOrNull("outAt")?.let { o -> SwiftDate.toMillis(o) } } } }
    return p
}
/** Minutes worked: only closed pairs count — a missing punch-out is never guessed. */
fun attWorked(d: JSONObject): Int = attPairs(d).sumOf { (a, b) -> if (b == null) 0 else maxOf(0, ((b - a) / 60_000).toInt()) }
fun attOpen(d: JSONObject): Boolean = attPairs(d).lastOrNull()?.second == null && attPairs(d).isNotEmpty()
fun Rec.dutyStart(c: JSONObject) = if (d.has("dutyStart") && !d.isNull("dutyStart")) d.optInt("dutyStart") else c.optInt("dutyStart", 570)
fun Rec.dutyEnd(c: JSONObject) = if (d.has("dutyEnd") && !d.isNull("dutyEnd")) d.optInt("dutyEnd") else c.optInt("dutyEnd", 1110)
val Rec.memberName: String get() = listOf(d.optString("first"), d.optString("last")).filter { it.isNotEmpty() }.joinToString(" ")
/** Employees (not admins) allowed to show the office QR — only while they are at the office. */
fun canShowQR(c: JSONObject, user: String) = user.isNotEmpty() && (c.optJSONArray("qrShowers")?.strings()?.contains(user) ?: false)
/** The punch rules for one person: the company's rules, changed by that person's own settings. */
fun attRules(c: JSONObject, m: JSONObject): JSONObject {
    val keys = listOf("needQR", "needPhoto", "needGeo").filter { m.has(it) && !m.isNull(it) }
    if (keys.isEmpty()) return c
    return JSONObject(c.toString()).also { r -> keys.forEach { r.put(it, m.optBoolean(it)) } }
}
fun isStaff(c: JSONObject, user: String) = user == c.optString("ownerID") || (c.optJSONArray("admins")?.strings()?.contains(user) ?: false)
fun JSONObject.dateMs(k: String): Long? = optDoubleOrNull(k)?.let { SwiftDate.toMillis(it) }

/** The day's status for one member, like the iPhone's Att.status. */
fun attStatus(member: Rec, c: JSONObject, day: Long, entry: Rec?, leaves: List<Rec>, holidays: List<Rec>): String {
    if (entry != null && !entry.deleted) {
        if (entry.status.isNotEmpty()) return entry.status
        entry.d.dateMs("inAt")?.let { return AttData.auto(it, member.dutyStart(c), c) }
    }
    val k = AttData.key(day)
    val dayStart = AttData.date(k)
    leaves.firstOrNull { l -> l.s("memberID") == member.id && l.status == "approved" && !l.deleted &&
        AttData.key(l.d.dateMs("from") ?: 0) <= k && k <= AttData.key(l.d.dateMs("to") ?: 0) }?.let { return if (it.d.optBoolean("paid", true)) "leave" else "unpaid" }
    if (holidays.any { it.s("day") == k && it.status == "approved" && !it.deleted }) return "holiday"
    val wd = Calendar.getInstance().apply { timeInMillis = day }.get(Calendar.DAY_OF_WEEK)
    if (c.optJSONArray("weeklyOff")?.let { a -> (0 until a.length()).any { a.optInt(it) == wd } } == true) return "off"
    member.d.dateMs("joined")?.let { if (dayStart < AttData.date(AttData.key(it))) return "none" }
    val today = AttData.key(System.currentTimeMillis())
    if (k == today) return if (AttData.minutes(System.currentTimeMillis()) > member.dutyEnd(c)) "absent" else "open"
    return if (k < today) "absent" else "none"
}

private fun attItem(id: String, kind: String, company: String, member: String = "", day: String = "", status: String = "", deleted: Boolean = false, data: JSONObject, by: String) =
    JSONObject().put("id", id).put("kind", kind).put("companyID", company).put("memberID", member).put("day", day).put("status", status)
        .put("deleted", deleted).put("at", SwiftDate.now()).put("data", E2E.b64(data.toString().toByteArray())).put("by", by)

private fun Rec.attItem(): JSONObject = attItem(id, ak, s("companyID"), s("memberID"), s("day"), status, deleted, d, s("by").ifEmpty { owner })

/** Splits records into messages by SIZE, not count (same as iPhone): a message must stay well under the 1 MB cloud limit,
 *  and punch selfies travel inside the records. */
fun attBatches(items: List<JSONObject>, limit: Int = 300_000): List<List<JSONObject>> {
    val out = mutableListOf<List<JSONObject>>(); var cur = mutableListOf<JSONObject>(); var size = 0
    for (it in items) {
        val n = it.optString("data").length + 300
        if (cur.isNotEmpty() && (size + n > limit || cur.size >= 100)) { out += cur; cur = mutableListOf(); size = 0 }
        cur += it; size += n
    }
    if (cur.isNotEmpty()) out += cur
    return out
}

private fun forEmployee(items: List<JSONObject>) = items.map { it ->
    if (it.optString("kind") != "company") it else {
        val d = JSONObject(String(E2E.unb64(it.getString("data")))).put("qrSecret", "")
        JSONObject(it.toString()).put("data", E2E.b64(d.toString().toByteArray()))
    }
}

fun Sync.attCompany(id: String): JSONObject? = store.attRec(id)?.d
fun Sync.attAll(kind: String, company: String) = store.attList().filter { it.ak == kind && it.s("companyID") == company }

private fun Sync.ensureDirect(user: String): String {
    val id = directID(me, user)
    synchronized(store) { store.convs.getOrPut(id) { Conv(id, store.name(user), listOf(me, user), updated = System.currentTimeMillis()) } }
    return id
}

private fun Sync.sendLocal(items: List<JSONObject>) = synchronized(store) {
    applyAttendance(JSONObject().put("items", JSONArray(items)), me, "", SwiftDate.now()) {}
    store.save()
}

/** Staff → the admins' group (+ the employee's direct chat); employee → direct chats with the owner and admins. */
fun Sync.attSend(items: List<JSONObject>, c: JSONObject, about: String = "", loud: Boolean = false, preview: String? = null, files: Map<String, ByteArray> = emptyMap()) {
    val body = { list: List<JSONObject> -> ev("attendance", JSONObject().put("items", JSONArray(list))) }
    if (isStaff(c, me)) {
        val g = store.conv(c.optString("adminConvID"))
        var viaGroup = false
        if (g != null && !g.left) viaGroup = runCatching { send(g.id, body(items), loud, preview, files = files) }.isSuccess
        if (!viaGroup) {
            // No admins' group on this phone (or it failed): send straight to the owner, so it isn't kept only here.
            sendLocal(items)
            val owner = c.optString("ownerID")
            if (owner.isNotEmpty() && owner != me) send(ensureDirect(owner), body(items), loud, preview, files = files)
        }
        if (about.isNotEmpty() && about != me && !isStaff(c, about) && store.contacts[about] != null)
            runCatching { send(ensureDirect(about), body(forEmployee(items)), loud, preview) }
    } else {
        var sent = false
        var why: Throwable? = null
        for (staff in listOf(c.optString("ownerID")) + (c.optJSONArray("admins")?.strings() ?: emptyList())) {
            if (staff == me || staff.isEmpty()) continue
            runCatching { send(ensureDirect(staff), body(items), loud, preview, files = if (sent) emptyMap() else files); sent = true }.onFailure { why = it }
        }
        if (!sent) {
            sendLocal(items)
            // Used to fail silently (the leave stayed on this phone only). Say so.
            throw CloudError("Saved on this phone, but it couldn't reach the owner: " + (why?.message ?: "they aren't in your contacts"))
        }
    }
}

fun Sync.attCreateCompany(name: String, dutyStart: Int, dutyEnd: Int, weeklyOff: List<Int>): String {
    val id = "attc_" + newID()
    val d = AttData.company(name, me).put("dutyStart", dutyStart).put("dutyEnd", dutyEnd).put("weeklyOff", JSONArray(weeklyOff))
        .put("qrSecret", E2E.b64(E2E.newKey()))
    attSend(listOf(attItem(id, "company", id, data = d, by = me)), d)
    return id
}

fun Sync.attSaveCompany(rec: Rec, d: JSONObject, deleted: Boolean = false) {
    val item = attItem(rec.id, "company", rec.id, deleted = deleted, data = d, by = me)
    attSend(listOf(item), d)
    for (m in attAll("member", rec.id)) {
        val u = m.d.optString("userID")
        if (m.deleted || u.isEmpty() || isStaff(d, u) || store.contacts[u] == null) continue
        // An employee allowed to show the office QR gets the QR key; everyone else gets the record without it.
        runCatching { send(ensureDirect(u), ev("attendance", JSONObject().put("items", JSONArray(if (canShowQR(d, u)) listOf(item) else forEmployee(listOf(item)))))) }
    }
}

/** Files a grievance / complaint or feedback in a company. It reaches the owner and admins only. */
fun Sync.voiceFile(company: Rec, type: String, text: String, about: String, rating: Int?, name: String, userID: String, via: String) {
    val d = JSONObject().put("type", type).put("text", text).put("about", about).put("name", name).put("userID", userID).put("via", via).put("reply", "").put("handledBy", "")
    if (rating != null) d.put("rating", rating)
    val label = if (type == "feedback") "feedback" else "grievance"
    attSend(listOf(attItem("attv_" + newID(), "voice", company.id, status = "Open", data = d, by = me)), company.d, loud = true, preview = "📣 New $label in “${company.d.optString("name")}”")
}
fun Sync.voiceUpdate(r: Rec, status: String, reply: String) {
    val comp = store.attRec(r.s("companyID")) ?: return
    val d = JSONObject(r.d.toString()).put("reply", reply).put("handledBy", store.myName)
    attSend(listOf(attItem(r.id, "voice", comp.id, status = status, data = d, by = me)), comp.d)
}

/** A role given to an iTeam user is an invitation. "" = accepted (or not an iTeam user), "waiting", "declined". */
fun Sync.roleState(role: JSONObject, company: String): String {
    val u = role.optString("userID"); val c = store.attRec(company)?.d ?: return ""
    if (u.isEmpty() || isStaff(c, u)) return ""
    val m = attAll("member", company).firstOrNull { !it.deleted && it.d.optString("userID") == u } ?: return ""
    return if (!m.d.has("accepted") || m.d.isNull("accepted")) "waiting" else if (m.d.optBoolean("accepted")) "" else "declined"
}
fun Sync.roleInvite(role: JSONObject, company: Rec) {
    val u = role.optString("userID")
    if (u.isEmpty() || u == me || isStaff(company.d, u)) return
    if (attAll("member", company.id).none { !it.deleted && it.d.optString("userID") == u }) {
        val parts = role.optString("name").trim().split(" ", limit = 2)
        attSaveMember(company, null, AttData.member(u, parts.firstOrNull().orEmpty(), parts.getOrNull(1).orEmpty(), "").put("designation", role.optString("title")))
    }
    if (store.contacts[u] != null) runCatching { sendText(ensureDirect(u), "🏢 You're invited as ${role.optString("title")} in “${company.d.optString("name")}”. Open Attendance and tap Accept to start.") }
}

/** A removed record for the same person in this company (the oldest keeps the most history). */
fun Sync.attEarlierMember(company: String, user: String, except: String): Rec? =
    if (user.isEmpty()) null else store.attList().filter { it.ak == "member" && it.deleted && it.s("companyID") == company && it.d.optString("userID") == user && it.id != except }
        .minByOrNull { it.created }

/** Owner: joins a person's earlier (removed) record with the new one, like the iPhone. Returns how many records moved. */
fun Sync.attMergeMember(company: Rec, old: Rec, into: Rec): Int {
    if (company.d.optString("ownerID") != me) return 0
    val user = into.d.optString("userID")
    val revive = attItem(old.id, "member", company.id, status = into.status.ifEmpty { "employee" }, deleted = false, data = JSONObject(into.d.toString()), by = me)
    val moved = store.attList().filter { it.s("companyID") == company.id && it.s("memberID") == into.id && it.ak != "member" && !it.deleted }
        .map { it.attItem().put("memberID", old.id) }
    val gone = attItem(into.id, "member", company.id, status = into.status, deleted = true, data = JSONObject(into.d.toString()), by = me)
    attBatches(listOf(revive) + moved + listOf(gone)).forEach { attSend(it, company.d, about = user) }
    runCatching { attRestore(user) }
    return moved.size
}

/** Someone's key changed (reinstall / new phone): if I run a company they belong to, send their data again (max every 6 h). */
fun Sync.attAutoRestore(user: String) {
    if (user.isEmpty() || user == me) return
    val member = store.attList().any { m -> m.ak == "member" && !m.deleted && m.d.optString("userID") == user &&
        store.attRec(m.s("companyID"))?.let { !it.deleted && isStaff(it.d, me) } == true }
    if (!member) return
    val k = "autoRestore.$user"
    val last = store.pref(k).toLongOrNull() ?: 0L
    if (System.currentTimeMillis() - last < 6 * 3_600_000L) return
    store.setPref(k, System.currentTimeMillis().toString())
    runCatching { attRestore(user) }
}

fun Sync.attSaveMember(company: Rec, existing: Rec?, d: JSONObject) {
    val c = company.d
    val user = d.optString("userID")
    // Same person added again after being removed: bring the old record back (history stays together), like the iPhone.
    if (existing == null && user.isNotEmpty() && user != me) attEarlierMember(company.id, user, "")?.let { old ->
        val nd = JSONObject(d.toString()).put("joined", old.d.opt("joined") ?: SwiftDate.now())
        if (old.d.has("accepted")) nd.put("accepted", old.d.opt("accepted")) else nd.remove("accepted")
        attSend(listOf(attItem(old.id, "member", company.id, status = old.status.ifEmpty { "employee" }, deleted = false, data = nd, by = me)), c, about = user)
        runCatching { attRestore(user) }
        return
    }
    val id = existing?.id ?: ("attm_" + newID())
    if (existing == null) {
        if (!d.has("joined")) d.put("joined", SwiftDate.now())
        if (user.isNotEmpty() && user != me) d.remove("accepted") else d.put("accepted", true)
    }
    // A person first added without iTeam is linked to their iTeam account later: same record, history stays (like the iPhone).
    val linkedNow = existing != null && existing.d.optString("userID").isEmpty() && user.isNotEmpty() && user != me
    if (linkedNow) d.remove("accepted")
    val item = attItem(id, "member", company.id, status = existing?.status ?: "employee", data = d, by = me)
    if ((existing == null || linkedNow) && user.isNotEmpty() && user != me) {
        attSend(listOf(item), c)
        if (linkedNow) runCatching { attRestore(user, quiet = true) }
        if (c.optString("ownerID") == me && store.contacts[user] != null) {
            val holidays = attAll("holiday", company.id).filter { it.status == "approved" && !it.deleted }.map { it.attItem() }
            val bundle = forEmployee(listOf(company.attItem())) + item + holidays
            send(ensureDirect(user), ev("attendance", JSONObject().put("items", JSONArray(bundle))), loud = true,
                hintText = "🏢 ${store.myName} added you to “${c.optString("name")}” attendance — tap to accept")
        }
    } else attSend(listOf(item), c, about = user)
}

/** Owner only: admins share a group chat with the owner where all attendance travels. */
fun Sync.attSetAdmin(company: Rec, m: Rec, on: Boolean) {
    val c = JSONObject(company.d.toString())
    val user = m.d.optString("userID")
    if (c.optString("ownerID") != me || user.isEmpty()) return
    val admins = (c.optJSONArray("admins")?.strings() ?: emptyList()).toMutableList()
    if (on) {
        if (user !in admins) admins += user
        val g = store.conv(c.optString("adminConvID"))
        if (g != null && !g.left) addMembers(g.id, listOf(user)) else c.put("adminConvID", createGroup("${c.optString("name")} · Attendance", listOf(user)))
    } else admins.remove(user)
    c.put("admins", JSONArray(admins))
    attSaveCompany(company, c)
    val memItem = attItem(m.id, "member", company.id, status = if (on) "admin" else "employee", data = m.d, by = me)
    attSend(listOf(memItem), c)
    if (on) {
        val all = store.attList().filter { it.s("companyID") == company.id && it.ak != "company" }
        val ordered = listOf(attItem(company.id, "company", company.id, data = c, by = me)) + all.filter { it.ak == "member" }.map { it.attItem() } + all.filter { it.ak != "member" }.map { it.attItem() }
        attBatches(ordered).forEach { send(ensureDirect(user), ev("attendance", JSONObject().put("items", JSONArray(it)).put("bulk", true))) }
        // 16 Dec 2026: and the rest of the company's past — finance, stock and procurement, and the history of the
        // groups we are both in — so a new admin starts with everything (same as iPhone).
        runCatching { webSendCompanyData(user, share = true) }
        runCatching { resendShared(user, share = true) }
    }
}

/** Who may hand me old data (replay with "share"): in a group its owner or an admin; in a direct chat an owner or admin of a
 *  company I belong to (owner, admin or employee). Same rule as iPhone. */
fun Sync.mayShareHistory(from: String, conv: Conv): Boolean {
    if (from.isEmpty() || from == me) return false
    if (conv.isGroup) return from == conv.owner || from in conv.admins
    return store.attList().filter { it.ak == "company" && !it.deleted && isStaff(it.d, from) }.any { c ->
        isStaff(c.d, me) || attAll("member", c.id).any { !it.deleted && it.d.optString("userID") == me }
    }
}

fun Sync.attAnswerInvite(m: Rec, accept: Boolean) {
    val c = attCompany(m.s("companyID")) ?: return
    val d = JSONObject(m.d.toString()).put("accepted", accept)
    // Joining is accepting the company's terms as they stand now.
    if (accept) d.put("termsVer", c.optInt("termsVer", 1)).put("termsAt", SwiftDate.now())
    attSend(listOf(attItem(m.id, "member", m.s("companyID"), status = m.status, data = d, by = me)), c, loud = true,
        preview = if (accept) "✅ ${store.myName} joined “${c.optString("name")}” attendance" else null)
}

fun Sync.attTodayEntry(member: Rec, day: Long = System.currentTimeMillis()): Rec? {
    val k = AttData.key(day)
    return store.attList().firstOrNull { it.ak == "entry" && it.s("memberID") == member.id && it.s("day") == k && !it.deleted }
}

/** Office QR codes — same format as the iPhone: "iTeamAtt|company|slot|sig". A live code changes every
 *  30 s; a daily code (negative slot = day number) is valid all day and can be printed for the door. */
object AttQR {
    private fun slot(ms: Long) = (ms / 1000 / 30).toInt()
    fun dayIndex(ms: Long) = ((ms / 1000 + java.util.TimeZone.getDefault().getOffset(ms) / 1000) / 86400).toInt()
    private fun sign(cid: String, slot: Int, secret: String): String {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256").apply { init(javax.crypto.spec.SecretKeySpec(secret.toByteArray(), "HmacSHA256")) }
        return mac.doFinal("$cid|$slot".toByteArray()).take(5).joinToString("") { "%02x".format(it) }
    }
    fun live(cid: String, secret: String, ms: Long = System.currentTimeMillis()) = slot(ms).let { "iTeamAtt|$cid|$it|${sign(cid, it, secret)}" }
    fun daily(cid: String, secret: String, ms: Long = System.currentTimeMillis()) = (-dayIndex(ms)).let { "iTeamAtt|$cid|$it|${sign(cid, it, secret)}" }
    fun company(token: String): String? = token.split("|").takeIf { it.size == 4 && it[0] == "iTeamAtt" }?.get(1)
    fun secondsLeft(ms: Long = System.currentTimeMillis()) = 30 - (ms / 1000 % 30).toInt()
}

/** Punch in, or out if already in. qr = scanned office code, photo = selfie (base64 JPEG).
 *  23 Dec 2026: [photoRef] + [files] = the selfie as a FILE (uploaded once; the record carries only its reference),
 *  used when the company's owner switched "punch photos as files" on. Then [photo] is "has a photo" only. */
fun Sync.attPunch(member: Rec, company: Rec, qr: String = "", photo: String = "", lat: Double? = null, lon: Double? = null, distance: Double? = null,
                  photoRef: JSONObject? = null, files: Map<String, ByteArray> = emptyMap()): String {
    fun JSONObject.photo(side: String) { if (photoRef != null) put("photo${side}Ref", photoRef) else if (photo.isNotEmpty()) put("photo$side", photo) }
    val hasPhoto = photo.isNotEmpty() || photoRef != null
    val day = AttData.key(System.currentTimeMillis())
    val existing = attTodayEntry(member)
    val d = existing?.d?.let { JSONObject(it.toString()) } ?: AttData.entry()
    val what = when {
        !d.has("inAt") -> { d.put("inAt", SwiftDate.now()).put("method", if (qr.isNotEmpty()) "qr" else if (hasPhoto) "photo" else if (lat != null) "geo" else "self").put("markedBy", me)
            if (qr.isNotEmpty()) d.put("qrIn", qr); d.photo("In"); "in" }
        !d.has("outAt") -> {
            // Out within a minute of in is a second tap, or a second try made while the first was still finding the
            // place: it closed the day at once ("In 08:44 · Out 08:44", a user's phone, 10 Dec 2026) and Punch out was gone.
            if (SwiftDate.now() - d.optDouble("inAt") < 60) return "soon"
            d.put("outAt", SwiftDate.now()); if (qr.isNotEmpty()) d.put("qrOut", qr); d.photo("Out"); "out" }
        member.isVisiting -> {
            // Visiting staff: a new in–out pair, or closing the open one (same as the iPhone).
            val more = d.optJSONArray("more") ?: JSONArray()
            val last = if (more.length() > 0) more.getJSONObject(more.length() - 1) else null
            if (last != null && !last.has("outAt") && SwiftDate.now() - last.optDouble("inAt") < 60) return "soon"
            val w = if (last != null && !last.has("outAt")) { last.put("outAt", SwiftDate.now()); last.photo("Out"); "out" }
                else { more.put(JSONObject().put("inAt", SwiftDate.now()).also { it.photo("In") }); "in" }
            d.put("more", more); w
        }
        else -> return "done"
    }.also {
        if (lat != null && lon != null) { d.put("lat", lat).put("lon", lon); if (distance != null) d.put("distance", distance) }
    }
    val id = existing?.id ?: "atte_${member.id}_${day}_${newID().take(6)}"
    attSend(listOf(attItem(id, "entry", company.id, member.id, day, existing?.status ?: "", data = d, by = me)), company.d, about = member.d.optString("userID"), files = files)
    return what
}

/** Owner saves straight away; an admin's edit of an existing day becomes a change request for the owner. */
fun Sync.attSaveEntry(company: Rec, member: Rec, existing: Rec?, day: Long, status: String, delete: Boolean = false) {
    val c = company.d
    val key = AttData.key(day)
    val data = existing?.d?.let { JSONObject(it.toString()) } ?: AttData.entry().put("method", "edit").put("markedBy", me)
    val user = member.d.optString("userID")
    if (c.optString("ownerID") == me || existing == null && !delete) {
        val id = existing?.id ?: "atte_${member.id}_${key}_${newID().take(6)}"
        if (c.optString("ownerID") != me) data.put("method", "manual")
        attSend(listOf(attItem(id, "entry", company.id, member.id, key, status, delete, data, me)), c, about = user)
    } else {
        val ch = JSONObject().put("entryID", existing?.id ?: "").put("proposed", data).put("proposedStatus", status).put("reason", "")
            .put("deleteEntry", delete).put("decidedBy", "").put("note", "")
        attSend(listOf(attItem("attx_" + newID(), "change", company.id, member.id, key, "pending", data = ch, by = me)), c, loud = true,
            preview = "✏️ Change request for ${member.memberName} — ${dateText(day)}")
    }
}

fun Sync.attDecideChange(x: Rec, approve: Boolean) {
    val company = store.attRec(x.s("companyID")) ?: return
    val member = store.attRec(x.s("memberID")) ?: return
    val ch = JSONObject(x.d.toString()).put("decidedBy", me)
    attSend(listOf(attItem(x.id, "change", x.s("companyID"), x.s("memberID"), x.s("day"), if (approve) "approved" else "rejected", data = ch, by = me)), company.d)
    if (approve) attSaveEntry(company, member, store.attRec(ch.optString("entryID")), AttData.date(x.s("day")), ch.optString("proposedStatus"), ch.optBoolean("deleteEntry"))
}

/** Going out during work hours: reaches the owner and every admin (like leave). Same as the iPhone. */
fun Sync.attSaveVisit(company: Rec, member: Rec, existing: Rec?, d: JSONObject, status: String, deleted: Boolean = false) {
    val id = existing?.id ?: ("attv_" + newID())
    val item = attItem(id, "visit", company.id, member.id, AttData.key(d.dateMs("from") ?: System.currentTimeMillis()), status, deleted, d, existing?.by?.ifEmpty { null } ?: me)
    val isRequest = status == "pending" && existing == null
    attSend(listOf(item), company.d, about = member.d.optString("userID"), loud = isRequest || (existing?.status == "pending" && status != "pending"),
        preview = if (isRequest) "🚗 ${member.memberName.ifEmpty { store.myName }} asked to visit ${d.optString("place")}" else null)
}
fun Sync.attDecideVisit(r: Rec, approve: Boolean, note: String) {
    val company = store.attRec(r.s("companyID")) ?: return
    val member = store.attRec(r.s("memberID")) ?: return
    attSaveVisit(company, member, r, JSONObject(r.d.toString()).put("decidedBy", me).put("note", note), if (approve) "approved" else "rejected")
}

fun Sync.attSaveLeave(company: Rec, member: Rec, existing: Rec?, d: JSONObject, status: String, deleted: Boolean = false): String {
    val id = existing?.id ?: ("attl_" + newID())
    val item = attItem(id, "leave", company.id, member.id, AttData.key(d.dateMs("from") ?: System.currentTimeMillis()), status, deleted, d, me)
    val isRequest = status == "pending" && existing == null
    attSend(listOf(item), company.d, about = member.d.optString("userID"), loud = isRequest || (existing?.status == "pending" && status != "pending"),
        preview = if (isRequest) "🌴 ${member.memberName.ifEmpty { store.myName }} applied for leave" else null)
    return id
}

private fun Sync.mName(m: Rec) = m.memberName.ifEmpty { m.d.optString("name") }.ifEmpty { store.name(m.d.optString("userID")) }

/** Sends one person everything we share again (same as the iPhone): the messages, tasks and record-style module records of our
 *  direct chat and of every group we are both in, with the original author and time, in bundles of about 300 KB. */
fun Sync.resendShared(user: String, only: Set<String>? = null, share: Boolean = false): Pair<Int, Int> {
    if (user == me) return 0 to 0
    val convs = synchronized(store) { store.convs.values.filter { (it.isGroup && !it.left && user in it.members && me in it.members) || (only == null && it.id == directID(me, user)) }
        .map { it.id }.filter { only == null || it in only } }
    var nMsg = 0; var nRec = 0
    for (cid in convs) {
        val events = mutableListOf<JSONObject>()
        fun add(id: String, from: String, at: Double, body: JSONObject) { if (from.isNotEmpty()) events += JSONObject().put("id", id).put("conv", cid).put("from", from).put("at", at).put("body", body) }
        val msgs = synchronized(store) { store.msgs.filter { it.conv == cid && !it.system && !it.deleted && !it.once && it.expires == null && it.showAt == null }.sortedBy { it.at } }
        msgs.forEach { m ->
            val p = JSONObject().put("id", m.id).put("text", m.text).put("attachments", JSONArray(m.atts.map { it.json() }))
            m.replyTo?.let { p.put("replyTo", it) }
            add(m.id, m.from, SwiftDate.from(m.at), ev("message", p))
        }
        nMsg += msgs.size
        val tasks = store.taskList().filter { it.conv == cid }
        tasks.forEach { t -> add(newID(), t.createdBy, SwiftDate.from(if (t.updated > 0) t.updated else System.currentTimeMillis()), ev("task", t.p)) }
        val recs = store.bizList().filter { it.conv == cid && !it.deleted && !it.id.startsWith("tlog_") }
        (recs.filter { it.s("parentID").isEmpty() } + recs.filter { it.s("parentID").isNotEmpty() }).forEach { r ->
            add(newID(), r.owner, if (r.updated > 0) r.updated else SwiftDate.now(), ev("biz", r.p))
        }
        nRec += tasks.size + recs.size
        var batch = mutableListOf<JSONObject>(); var size = 0
        fun flush() { if (batch.isNotEmpty()) { runCatching { send(cid, ev("replay", JSONObject().put("items", JSONArray(batch)).apply { if (share) put("share", true) }), only = setOf(user)) }; batch = mutableListOf(); size = 0 } }
        for (e in events) {
            val n = e.toString().length + 50
            if (n > 600_000) continue
            if (batch.isNotEmpty() && (size + n > 300_000 || batch.size >= 200)) flush()
            batch += e; size += n
        }
        flush()
    }
    return nMsg to nRec
}

const val RESTORE_ASK = "🔄 iTeam restore: please send my company data again"

/** Owner/admin side (same as the iPhone): re-sends, for every company I run where they are a member, the company, their member record,
 *  holidays, their days, leaves and roster — and the current key of every group we share. */
fun Sync.attRestore(user: String, quiet: Boolean = false): Int {
    if (user == me) return 0
    val dm = directID(me, user)
    var total = 0
    val companies = store.attList().filter { it.ak == "company" && !it.deleted && isStaff(it.d, me) }
    for (company in companies) {
        val all = store.attList().filter { it.s("companyID") == company.id }
        val m = all.firstOrNull { it.ak == "member" && !it.deleted && it.d.optString("userID") == user } ?: continue
        val isAdmin = isStaff(company.d, user)
        if (quiet && isAdmin) continue      // the Web Network sends an owner / admin the whole company itself
        val items = mutableListOf<JSONObject>()
        items += attItem(company.id, "company", company.id, data = JSONObject(company.d.toString()).also { if (!isAdmin) it.put("qrSecret", "") }, by = company.s("by").ifEmpty { company.owner })
        for (r in all) {
            if (r.ak == "company") continue
            val theirs = r.s("memberID") == m.id || r.id == m.id || (r.ak == "roster" && (r.d.optString("toUser") == user || r.d.optString("userID") == user))
            if (isAdmin || theirs || (r.ak == "holiday" && r.status == "approved")) items += r.attItem()
        }
        total += items.size
        attBatches(items).forEach { ch -> send(dm, ev("attendance", JSONObject().put("items", JSONArray(ch)))) }
    }
    var groups = 0
    synchronized(store) { store.convs.values.filter { it.id.startsWith("g_") && !it.left && user in it.members }.toList() }.forEach { g ->
        if (shareCurrentKey(g.id, user)) groups++
    }
    // Everything else we share: chat messages, tasks and module records of our direct chat and shared groups.
    val more = runCatching { resendShared(user) }.getOrDefault(0 to 0)
    if (quiet) return total + more.first + more.second      // the Web Network answers without a line in the chat
    runCatching { sendText(dm, "✅ Sent your data again: $total attendance records, ${more.first} messages, ${more.second} tasks and records, and the keys of $groups shared group${if (groups == 1) "" else "s"}. Photos and files older than 45 days can't be sent again.") }
    return total
}

/** The roster "cover" made for a leave with a mutual duty swap (same as the iPhone). */
fun Sync.leaveSwapCover(l: Rec): Rec? = store.attList().firstOrNull { it.ak == "roster" && !it.deleted && it.s("companyID") == l.s("companyID") && it.d.optString("leaveID") == l.id }

fun Sync.leaveAskSwap(company: Rec, member: Rec, leaveID: String, d: JSONObject, toUser: String, toName: String, toMember: String) {
    val from = d.dateMs("from") ?: System.currentTimeMillis(); val to = d.dateMs("to") ?: from
    val days = if (AttData.key(from) == AttData.key(to)) AttData.key(from) else AttData.key(from) + " to " + AttData.key(to)
    val r = JSONObject().put("type", "cover").put("userID", member.d.optString("userID")).put("name", mName(member).ifEmpty { store.myName })
        .put("toUser", toUser).put("toName", toName).put("toMember", toMember).put("toDay", AttData.key(to)).put("accept", 0).put("leaveID", leaveID)
        .put("notes", "Leave (${d.optString("type")}) $days — mutual duty swap. When you accept, the request goes to the admin; when approved, this person's roster work moves to you.")
    rosterSave(company, member.id, AttData.key(from), null, r, loud = true)
}

/** Approved leave with an agreed swap: the person's roster work on those days moves to the colleague. */
fun Sync.leaveMoveDuty(l: Rec, cover: Rec): Int {
    val company = store.attRec(l.s("companyID")) ?: return 0
    val c = cover.d
    val to = c.optString("toMember").takeIf { it.isNotEmpty() }?.let { store.attRec(it) }
        ?: store.attList().firstOrNull { it.ak == "member" && !it.deleted && it.s("companyID") == l.s("companyID") && it.d.optString("userID") == c.optString("toUser") } ?: return 0
    val first = AttData.key(l.d.dateMs("from") ?: return 0); val last = AttData.key(l.d.dateMs("to") ?: l.d.dateMs("from")!!)
    val fromName = store.attRec(l.s("memberID"))?.let { mName(it) } ?: c.optString("name")
    var moved = 0
    store.attList().filter { it.ak == "roster" && !it.deleted && it.s("companyID") == l.s("companyID") && it.s("memberID") == l.s("memberID") &&
        it.d.optString("type", "work") == "work" && it.s("day") >= first && it.s("day") <= last }.forEach { w ->
        val n = JSONObject(w.d.toString()).put("userID", to.d.optString("userID")).put("name", mName(to)).put("accept", 1).put("done", false)
            .put("notes", (w.d.optString("notes").let { if (it.isEmpty()) "" else it + "\n" }) + "Covering for $fromName (leave, mutual swap)")
        rosterSave(company, to.id, w.s("day"), null, n)
        rosterSave(company, w.s("memberID"), w.s("day"), w, w.d, deleted = true)
        moved++
    }
    company.d.optString("adminConvID").takeIf { it.isNotEmpty() && store.conv(it) != null }?.let {
        runCatching { sendText(it, "🤝 $fromName's leave approved — $moved roster item${if (moved == 1) "" else "s"} moved to ${mName(to)}") }
    }
    return moved
}

/** Sick leave cannot be planned: exempt from the notice rule, but needs the medical certificate attached (same as the iPhone). */
fun leaveIsSick(type: String): Boolean = type.lowercase().let { "sick" in it || "medical" in it || "illness" in it }

/** Whole days between two moments, by this phone's calendar days. */
private fun dayGap(fromMs: Long, toMs: Long): Long {
    val z = java.time.ZoneId.systemDefault()
    return java.time.temporal.ChronoUnit.DAYS.between(java.time.Instant.ofEpochMilli(fromMs).atZone(z).toLocalDate(), java.time.Instant.ofEpochMilli(toMs).atZone(z).toLocalDate())
}

/** Is leave starting on [fromMs], asked on [askedMs], later than the company's notice rule allows? */
fun leaveIsLate(comp: JSONObject, fromMs: Long, askedMs: Long = System.currentTimeMillis()): Boolean {
    val n = comp.optInt("leaveNoticeDays", 0)
    return n > 0 && dayGap(askedMs, fromMs) < n
}

/** What the OWNER'S / ADMIN'S phone makes of a request, from its own copy of the rule and the day it was made —
 *  whatever the employee's phone sent (15 Dec 2026: a phone without the rule sent a late leave as "paid"). */
fun leaveLateForStaff(comp: JSONObject, r: Rec): Boolean {
    if (leaveIsSick(r.d.optString("type"))) return false
    return r.d.optBoolean("late") || leaveIsLate(comp, SwiftDate.toMillis(r.d.optDouble("from")), r.created)
}

/** Casual leave limit (24 Dec 2026), same as the iPhone: paid casual days a person has in a calendar year. */
class CasualState(val limit: Double, val used: Double, val asks: Double) {
    val left get() = (limit - used).coerceAtLeast(0.0)
    val over get() = asks > left
    private fun n(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()
    val leftText get() = "${n(left)} of ${n(limit)} days"
    val staffText get() = "Casual leave this year: ${n(used)} of ${n(limit)} days used, this asks for ${n(asks)}."
}
fun leaveIsCasual(type: String): Boolean = type.lowercase().trim().let { "casual" in it || it == "cl" }

/** Null when the company has no limit or this is not casual leave. [waiting]: count requests not decided yet (for the person asking). */
fun Sync.casualState(comp: Rec, memberID: String, type: String, fromMs: Long, toMs: Long, half: Boolean, except: String = "", waiting: Boolean): CasualState? {
    val n = comp.d.optInt("casualPerYear", 0)
    if (n <= 0 || !leaveIsCasual(type)) return null
    val z = java.time.ZoneId.systemDefault()
    fun year(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(z).year
    fun days(a: Long, b: Long, h: Boolean): Double = if (h) 0.5 else (dayGap(a, b) + 1).coerceAtLeast(1).toDouble()
    val used = attAll("leave", comp.id).filter { it.s("memberID") == memberID && it.id != except && !it.deleted && (it.status == "approved" || (waiting && it.status == "pending")) }
        .filter { leaveIsCasual(it.d.optString("type")) && it.d.optBoolean("paid", true) && !it.d.optBoolean("late") }
        .sumOf { val f = SwiftDate.toMillis(it.d.optDouble("from")); if (year(f) != year(fromMs)) 0.0 else days(f, SwiftDate.toMillis(it.d.optDouble("to")), it.d.optBoolean("halfDay")) }
    return CasualState(n.toDouble(), used, days(fromMs, toMs, half))
}
/** For the owner / admin deciding on a request. */
fun Sync.casualState(comp: Rec, r: Rec): CasualState? = casualState(comp, r.s("memberID"), r.d.optString("type"), SwiftDate.toMillis(r.d.optDouble("from")), SwiftDate.toMillis(r.d.optDouble("to")), r.d.optBoolean("halfDay"), r.id, false)

fun Sync.attDecideLeave(l: Rec, approve: Boolean, paid: Boolean) {
    val company = store.attRec(l.s("companyID")) ?: return
    val member = store.attRec(l.s("memberID")) ?: return
    attSaveLeave(company, member, l, JSONObject(l.d.toString()).put("decidedBy", me).put("paid", paid), if (approve) "approved" else "rejected")
    // Mutual duty swap: approved + agreed → the work moves; rejected → the colleague's handover is withdrawn.
    leaveSwapCover(l)?.let { cv ->
        if (approve && cv.status == "accepted") leaveMoveDuty(l, cv)
        else if (!approve) rosterSave(company, cv.s("memberID"), cv.s("day"), cv, cv.d, deleted = true)
    }
}

fun Sync.attSaveHoliday(company: Rec, date: Long, name: String, existing: Rec? = null, status: String? = null, deleted: Boolean = false) {
    val c = company.d
    val st = status ?: if (c.optString("ownerID") == me) "approved" else "pending"
    val item = attItem(existing?.id ?: ("atth_" + newID()), "holiday", company.id, day = AttData.key(date), status = st, deleted = deleted, data = AttData.holiday(name), by = me)
    attSend(listOf(item), c, loud = st == "pending", preview = if (st == "pending") "🎌 Holiday “$name” needs your approval" else null)
    if (st == "approved" || deleted) for (m in attAll("member", company.id)) {
        val u = m.d.optString("userID")
        if (m.deleted || u.isEmpty() || isStaff(c, u) || store.contacts[u] == null) continue
        runCatching { send(ensureDirect(u), ev("attendance", JSONObject().put("items", JSONArray().put(item)))) }
    }
}

fun Sync.attDelete(r: Rec) {
    val c = attCompany(r.s("companyID")) ?: return
    val user = if (r.ak == "member") r.d.optString("userID") else store.attRec(r.s("memberID"))?.d?.optString("userID") ?: ""
    attSend(listOf(attItem(r.id, r.ak, r.s("companyID"), r.s("memberID"), r.s("day"), r.status, true, r.d, me)), c, about = user)
}

// MARK: - Apply (permission checks as on the iPhone)

internal fun Sync.applyAttendance(payload: JSONObject, from: String, convID: String, eventAt: Double, sys: (String) -> Unit) {
    val arr = payload.optJSONArray("items") ?: return
    val bulk = payload.optBoolean("bulk")
    val personal = convID.isEmpty() || convID.startsWith("s_")
    var count = 0
    val toGroup = mutableListOf<JSONObject>()
    val toUser = mutableMapOf<String, MutableList<JSONObject>>()
    var relay: JSONObject? = null
    for (i in 0 until arr.length()) {
        val it = arr.optJSONObject(i) ?: continue
        val id = it.optString("id")
        val kind = it.optString("kind")
        val existing = store.att[id]
        if (existing != null && (existing.ak != kind || it.optDouble("at") < existing.updated)) continue
        val oldStatus = existing?.status
        val oldEntry = if (existing?.ak == "entry") existing.d else null
        val oldRoster = if (existing?.ak == "roster") existing.d else null
        val wasDeleted = existing?.deleted ?: false
        val r = attWrite(it, existing, from, eventAt) ?: continue
        count++
        val comp = if (kind == "company") r.d else store.att[it.optString("companyID")]?.d ?: JSONObject()
        if (!bulk && !personal) attLine(r, existing == null, oldStatus, oldEntry, wasDeleted, from, comp, oldRoster).takeIf { it.isNotEmpty() }?.let(sys)
        if (from != me && comp.optString("ownerID") == me && !bulk) {
            relay = comp
            val user = if (r.ak == "member") r.d.optString("userID") else store.att[r.s("memberID")]?.d?.optString("userID") ?: ""
            val adminConv = comp.optString("adminConvID")
            if (!isStaff(comp, from) && adminConv.isNotEmpty() && convID != adminConv) toGroup += r.attItem()
            if (comp.optJSONArray("admins")?.strings()?.contains(from) == true && user.isNotEmpty() && !isStaff(comp, user) && r.ak in listOf("entry", "leave", "member"))
                toUser.getOrPut(user) { mutableListOf() } += r.attItem()
        }
    }
    if (bulk && count > 0 && !personal) sys("📋 Attendance records shared with ${if (from == me) "them" else "you"} ($count)")
    val c = relay
    if (c != null && (toGroup.isNotEmpty() || toUser.isNotEmpty())) {
        Thread {
            runCatching {
                store.conv(c.optString("adminConvID"))?.takeIf { !it.left && toGroup.isNotEmpty() }?.let { g -> send(g.id, ev("attendance", JSONObject().put("items", JSONArray(toGroup)))) }
                toUser.forEach { (u, items) -> if (store.contacts[u] != null || runCatching { addContactID(u) }.isSuccess) send(ensureDirect(u), ev("attendance", JSONObject().put("items", JSONArray(forEmployee(items))))) }
            }
        }.start()
    }
}

private fun Sync.attWrite(it: JSONObject, existing: Rec?, from: String, eventAt: Double): Rec? {
    val kind = it.optString("kind")
    val c = if (kind == "company") existing?.d else store.att[it.optString("companyID")]?.d
    var data = runCatching { JSONObject(String(E2E.unb64(it.optString("data")))) }.getOrNull() ?: return null
    var status = it.optString("status")
    var deleted = it.optBoolean("deleted")
    val atMs = SwiftDate.toMillis(eventAt)
    when (kind) {
        "company" -> {
            if (existing != null) { if (existing.d.optString("ownerID") != from || data.optString("ownerID") != from) return null }
            else if (data.optString("ownerID") != from) return null
            if (data.optString("qrSecret").isEmpty() && existing != null) data.put("qrSecret", existing.d.optString("qrSecret"))
            if (!isStaff(data, me) && !canShowQR(data, me)) data.put("qrSecret", "")
        }
        "member" -> {
            c ?: return null
            when {
                from == c.optString("ownerID") -> {}
                c.optJSONArray("admins")?.strings()?.contains(from) == true -> { if (status != "employee" || (existing != null && existing.status != "employee")) return null }
                existing != null && existing.d.optString("userID") == from && from.isNotEmpty() -> {
                    val d = JSONObject(existing.d.toString())
                    if (data.has("accepted")) d.put("accepted", data.get("accepted")) else d.remove("accepted")
                    // Their own kiosk PIN and their acceptance of the company's terms are theirs to set too.
                    for (k in listOf("pinHash", "termsVer", "termsAt")) if (data.has(k)) d.put(k, data.get(k))
                    data = d; status = existing.status; deleted = existing.deleted
                }
                else -> return null
            }
        }
        "entry" -> {
            c ?: return null
            val m = store.att[it.optString("memberID")] ?: return null
            if (from != c.optString("ownerID")) {
                val isSelf = m.d.optString("userID") == from && from.isNotEmpty()
                val canPunch = m.d.optBoolean("active", true) && (m.d.optString("userID").isEmpty() || m.d.optBoolean("accepted", false))
                val admin = c.optJSONArray("admins")?.strings()?.contains(from) == true
                if (!(admin || (isSelf && canPunch))) return null
                if (deleted) return null
                if (!admin) {
                    val near = listOf(-1, 0, 1).map { AttData.key(atMs + it * 86_400_000L) }
                    if (it.optString("day") !in near || status.isNotEmpty()) return null
                }
                if (existing != null) {
                    val old = existing.d
                    if (existing.deleted || old.has("outAt") || old.optDouble("inAt") != data.optDouble("inAt") || existing.status != status) return null
                }
            }
        }
        "leave", "visit" -> {
            c ?: return null
            val m = store.att[it.optString("memberID")] ?: return null
            if (!isStaff(c, from)) {
                if (m.d.optString("userID") != from || from.isEmpty()) return null
                if (existing != null) { if (existing.status != "pending" || status != "pending") return null }
                else if (status != "pending" || deleted) return null
            }
        }
        "holiday" -> {
            c ?: return null
            if (from != c.optString("ownerID")) {
                if (c.optJSONArray("admins")?.strings()?.contains(from) != true || deleted) return null
                if (existing != null && existing.status != "pending") return null
                status = "pending"
            }
        }
        "change" -> {
            c ?: return null
            if (from != c.optString("ownerID") && (c.optJSONArray("admins")?.strings()?.contains(from) != true || existing != null || status != "pending")) return null
        }
        "voice" -> {
            // Anyone connected to the company files one; only the owner and admins change its status or reply.
            c ?: return null
            if (!isStaff(c, from) && (existing != null || deleted)) return null
        }
        "hr" -> {
            // Owner and admins (HR) write anything. The person adds only their own documents and history,
            // and changes or removes only what they added themselves.
            c ?: return null
            if (!isStaff(c, from)) {
                val m = store.att[it.optString("memberID")] ?: return null
                if (m.d.optString("userID") != from || data.optString("type") !in listOf("doc", "history")) return null
                if (existing != null && existing.s("by").ifEmpty { existing.owner } != from) return null
            }
        }
        "pay" -> {
            // Salary, salary day and promotion reviews (12 Dec 2026): only the owner and admins write them.
            c ?: return null
            if (!isStaff(c, from)) return null
        }
        "roster" -> {
            // Owner and admins write anything. A person adds their own work, answers and finishes work given to them
            // (without changing it), and hands over or takes charge. Same rules as iPhone.
            c ?: return null
            if (!isStaff(c, from)) {
                if (from.isEmpty()) return null
                when (data.optString("type", "work").ifEmpty { "work" }) {
                    "work" -> {
                        if (data.optString("userID") != from) return null
                        if (existing != null) {
                            val old = existing.d
                            if (old.optString("userID") != from) return null
                            if (existing.s("by").ifEmpty { existing.owner } != from &&
                                (deleted || old.optInt("start") != data.optInt("start") || old.optInt("end") != data.optInt("end") ||
                                    old.optString("title") != data.optString("title") || existing.s("day") != it.optString("day"))) return null
                        }
                    }
                    "cover" -> {
                        if (data.optString("userID") != from && data.optString("toUser") != from) return null
                        if (existing != null && existing.d.optString("userID") != from && existing.d.optString("toUser") != from) return null
                    }
                    else -> return null
                }
            }
            status = Roster.status(data)
        }
        else -> return null
    }
    val p = JSONObject().put("id", it.optString("id")).put("kind", kind).put("companyID", if (kind == "company") it.optString("id") else it.optString("companyID"))
        .put("memberID", it.optString("memberID")).put("day", it.optString("day")).put("status", status).put("deleted", if (kind == "member" && !deleted && existing?.deleted == true && c != null && isStaff(c, from)) false else existing?.deleted == true || deleted)
        .put("by", it.optString("by").ifEmpty { from }).put("d", data)
    val r = existing ?: Rec(it.optString("id"), "", from, from, System.currentTimeMillis(), p)
    r.p = p; r.updated = it.optDouble("at")
    if (deleted && existing?.deleted != true) r.deletedBy = from
    store.att[r.id] = r
    return r
}

private fun Sync.attName(memberID: String): String {
    val m = store.att[memberID] ?: return "someone"
    return m.memberName.ifEmpty { m.d.optString("userID").takeIf { it.isNotEmpty() }?.let { store.name(it) } ?: "someone" }
}

private fun Sync.attLine(r: Rec, isNew: Boolean, oldStatus: String?, oldEntry: JSONObject?, wasDeleted: Boolean, from: String, c: JSONObject, oldRoster: JSONObject? = null): String {
    val who = if (from == me) "You" else store.name(from)
    val name = c.optString("name")
    val dayText = if (r.s("day").isEmpty()) "" else dateText(AttData.date(r.s("day")))
    if (r.deleted && !wasDeleted) return when (r.ak) {
        "company" -> "🏢 $who closed attendance for “$name”"
        "member" -> "👤 $who removed ${attName(r.id)} from “$name” attendance"
        "entry" -> "🗑 $who deleted ${attName(r.s("memberID"))}'s attendance for $dayText"
        "leave" -> "🌴 $who cancelled ${attName(r.s("memberID"))}'s leave request"
        "visit" -> "🚗 $who cancelled ${attName(r.s("memberID"))}'s visit request"
        "holiday" -> "🎌 $who removed the holiday “${r.d.optString("name")}”"
        "roster" -> { val d = r.d
            if (d.optBoolean("quiet") || d.optString("type") == "close") "" else if (d.optString("type") == "cover") "🤝 $who cancelled the handover of ${d.optString("name")}'s charge"
            else "🗑 $who removed “${d.optString("title")}” from ${d.optString("name")}'s roster ($dayText)" }
        "hr" -> if (r.d.optString("type") == "history") "" else "🗑 $who removed the ${HR.label(r.d.optString("type")).lowercase()} “${r.d.optString("title")}” from ${attName(r.s("memberID"))}'s file"
        else -> ""
    }
    if (r.deleted) return ""
    return when (r.ak) {
        "pay" -> { val p = r.d
            when (p.optString("type")) {
                "slip" -> if (r.status == "paid" && (isNew || oldStatus != "paid")) "💰 $who paid ${p.optString("name")}'s salary for ${Pay.monthName(p.optString("month"))} — ${money(p.optDouble("net"))}" else ""
                "rules" -> if (p.optInt("salaryDay") > 0) "📅 $who set the salary day to the ${p.optInt("salaryDay")} of every month" else ""
                "review" -> if (isStaff(c, me)) "⭐ $who reviewed ${p.optString("name")} for promotion — ${if (p.optString("decision") == "promote") "promote" else "not yet"} (score ${p.optInt("score")})" else ""
                else -> ""
            } }
        "roster" -> rosterLine(r, isNew, oldStatus, who, dayText, oldRoster)
        "hr" -> { val h = r.d; val nm = attName(r.s("memberID")); val t = h.optString("title")
            if (r.status == "revoked" && oldStatus != "revoked") "↩︎ $who revoked the ${HR.label(h.optString("type")).lowercase()} “$t” — $nm"
            else if (!isNew) "" else when (h.optString("type")) {
                "warning" -> "⚠️ $who issued a warning to $nm — $t"
                "memo" -> "📄 $who issued a memo to $nm — $t"
                "disciplinary" -> "⚖️ $who referred $nm for disciplinary action — $t"
                "suggestion" -> "💡 $who suggested to $nm: $t"
                "request" -> "📥 $who asked $nm to upload “$t”" + (h.dateMs("due")?.let { " by ${dateText(it)}" } ?: "")
                "doc" -> "📎 $who added “$t” to $nm's portfolio (${h.optString("category")})"
                else -> ""
            } }
        "voice" -> { val l = if (r.d.optString("type") == "feedback") "feedback" else "grievance"
            if (isNew) "📣 New $l in “$name”" + r.d.optString("name").let { n -> if (n.isEmpty()) "" else " from $n" } else "📣 $who marked a $l ${r.status.lowercase()}" }
        "company" -> if (isNew) "🏢 $who set up attendance for “$name”" else "🏢 $who updated the attendance settings of “$name”"
        "member" -> {
            val u = r.d.optString("userID")
            when {
                !isNew && oldStatus == r.status && u.isNotEmpty() && u == from -> if (r.d.optBoolean("accepted")) "✅ ${attName(r.id)} joined “$name” attendance" else "❌ ${attName(r.id)} declined “$name” attendance"
                !isNew && oldStatus != r.status && r.status == "admin" -> "⭐ $who made ${attName(r.id)} an attendance admin of “$name”"
                !isNew && oldStatus == "admin" && r.status == "employee" -> "👤 ${attName(r.id)} is no longer an attendance admin"
                isNew -> "👤 $who added ${attName(r.id)} to “$name” attendance${if (u.isNotEmpty()) " — waiting for them to accept" else ""}"
                else -> "👤 $who updated ${attName(r.id)}'s attendance profile"
            }
        }
        "entry" -> {
            val e = r.d; val nm = attName(r.s("memberID"))
            val inAt = e.dateMs("inAt"); val outAt = e.dateMs("outAt")
            val via = when (e.optString("method")) { "manual", "edit", "" -> ""; "qr" -> " · via QR"; else -> " · via ${e.optString("method")}" }
            if (oldEntry?.has("inAt") != true && inAt != null && (outAt == null || isNew)) {
                val m = store.att[r.s("memberID")]
                val st = r.status.ifEmpty { m?.let { AttData.auto(inAt, it.dutyStart(c), c) } ?: "present" }
                "🕘 $nm punched in ${time(inAt)} · ${AttData.label(st)}$via"
            } else if (oldEntry?.has("outAt") != true && outAt != null && inAt != null && oldEntry?.optDouble("inAt") == e.optDouble("inAt")) {
                val mins = ((outAt - inAt) / 60000).toInt()
                "🕕 $nm punched out ${time(outAt)} · ${mins / 60} h ${mins % 60} m"
            } else "✏️ $who changed $nm's attendance for $dayText${if (r.status.isEmpty()) "" else " — " + AttData.label(r.status)}"
        }
        "leave" -> {
            val l = r.d; val half = l.optBoolean("halfDay"); val paid = l.optBoolean("paid", true)
            val from0 = l.dateMs("from") ?: 0; val to0 = l.dateMs("to") ?: from0
            val days = if (half) 0.5 else ((AttData.date(AttData.key(to0)) - AttData.date(AttData.key(from0))) / 86_400_000L + 1).coerceAtLeast(1).toDouble()
            val span = if (half) "half day" else "${fmtQty(days)} day${if (days == 1.0) "" else "s"}"
            val dates = dateText(from0) + if (days > 1) "–" + dateText(to0) else ""
            when (r.status) {
                "approved" -> if (isNew || oldStatus == "approved") "🌴 $who recorded $span ${if (paid) "paid" else "unpaid"} leave for ${attName(r.s("memberID"))} ($dates)"
                    else "✅ $who approved ${attName(r.s("memberID"))}'s leave ($dates, ${if (paid) "paid" else "unpaid"})"
                "rejected" -> "❌ $who rejected ${attName(r.s("memberID"))}'s leave ($dates)"
                else -> "🌴 ${attName(r.s("memberID"))} applied for $span ${l.optString("type")} leave ($dates)"
            }
        }
        "visit" -> {
            val v = r.d; val place = v.optString("place"); val nm = attName(r.s("memberID"))
            val whenT = (v.dateMs("from")?.let { dateText(it) + " " + AttData.clock(AttData.minutes(it)) } ?: "") + (v.dateMs("to")?.let { " – " + AttData.clock(AttData.minutes(it)) } ?: "")
            when (r.status) {
                "approved" -> "✅ $who approved $nm's visit to $place ($whenT)"
                "rejected" -> "❌ $who rejected $nm's visit to $place" + v.optString("note").let { if (it.isEmpty()) "" else " — $it" }
                else -> "🚗 $nm asked to visit $place ($whenT)" + v.optString("purpose").let { if (it.isEmpty()) "" else " — $it" }
            }
        }
        "holiday" -> {
            val h = r.d.optString("name")
            when { r.status == "pending" -> "🎌 $who proposed the holiday “$h” on $dayText — waiting for the owner"
                r.status == "rejected" -> "🎌 $who rejected the holiday “$h”"
                oldStatus == "pending" -> "🎌 $who approved the holiday “$h” on $dayText"
                else -> "🎌 $who set $dayText as a holiday — “$h”" }
        }
        "change" -> {
            val nm = attName(r.s("memberID"))
            when (r.status) { "approved" -> "✅ $who approved the change to $nm's attendance for $dayText"
                "rejected" -> "❌ $who rejected the change to $nm's attendance for $dayText"
                else -> "✏️ $who asked to change $nm's attendance for $dayText — waiting for the owner" }
        }
        else -> ""
    }
}

// MARK: - Finance

object Fin {
    val incomeCategories = listOf("Sales", "Fees", "Salary", "Rent received", "Interest", "Refund", "Other income")
    val expenseCategories = listOf("Salary & wages", "Rent", "Electricity", "Phone & internet", "Fuel & travel", "Food", "Office supplies",
        "Professional fees", "Taxes & GST", "Bank charges", "Repairs", "Purchase", "Medical", "Education", "Savings", "Other")
    val modes = listOf("Cash", "UPI", "Bank", "Cheque", "Card", "RTGS", "NEFT")
    val repeats = listOf("none", "weekly", "monthly", "quarterly", "yearly")
    fun data(title: String = "", party: String = "", note: String = "", mode: String = "Cash", repeat: String = "none") = JSONObject()
        .put("title", title).put("party", party).put("note", note).put("mode", mode).put("reference", "").put("chequeNo", "").put("chequeBank", "")
        .put("chequeStatus", "").put("repeatRule", repeat).put("files", JSONArray()).put("approver", "").put("decidedBy", "").put("decisionNote", "")
        .put("bankMatched", false).put("target", 0.0).put("goalID", "")
    fun next(ms: Long, rule: String): Long {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        when (rule) { "weekly" -> c.add(Calendar.DAY_OF_MONTH, 7); "monthly" -> c.add(Calendar.MONTH, 1); "quarterly" -> c.add(Calendar.MONTH, 3); "yearly" -> c.add(Calendar.YEAR, 1) }
        return c.timeInMillis
    }
}

val Rec.isIn get() = s("direction") == "in" || s("direction") == "refundIn"
val Rec.finDate: Long get() = p.optDoubleOrNull("date")?.let { SwiftDate.toMillis(it) } ?: created

/** Companies (from Attendance) where I'm owner or admin — they become Finance books. */
fun Sync.finBooks(): List<Pair<String, String>> = listOf("personal" to "Personal") +
    store.attList().filter { it.ak == "company" && !it.deleted && isStaff(it.d, me) }.map { it.id to it.d.optString("name") }

/** [files]: the encrypted bytes of attachments just added (blob name → bytes); their references are already in data.files. */
fun Sync.finSave(existing: Rec?, book: String, date: Long, amount: Double, direction: String, status: String, category: String, data: JSONObject,
                 deleted: Boolean = false, kind: String = "entry", id: String? = null, files: Map<String, ByteArray> = emptyMap()) {
    val item = JSONObject().put("id", existing?.id ?: id ?: ("fin_" + newID())).put("kind", kind).put("book", book).put("date", SwiftDate.from(date))
        .put("amount", amount).put("direction", direction).put("status", status).put("category", category).put("deleted", deleted)
        .put("at", SwiftDate.now()).put("data", E2E.b64(data.toString().toByteArray()))
    val ask = status == "pending" && existing?.status != "pending"
    val body = ev("finance", JSONObject().put("items", JSONArray().put(item)))
    val g = if (book != "personal") attCompany(book)?.optString("adminConvID")?.let { store.conv(it) } else null
    if (g != null && !g.left) send(g.id, body, loud = ask, hintText = if (ask) "💸 Approval needed: ${money(amount)} — ${data.optString("title").ifEmpty { category }}" else null, files = files)
    else {
        // Personal book: nobody to send to, but the files still go up so my other devices and a restore can open them.
        // Offline: kept in the outbox folder and uploaded by the next check, like chat files.
        files.forEach { (name, bytes) ->
            try { cloudKit.uploadBlob(name, bytes) } catch (e: java.io.IOException) { java.io.File(store.dir, "outbox").apply { mkdirs() }.let { java.io.File(it, name).writeBytes(bytes) } }
        }
        synchronized(store) { applyFinance(JSONObject().put("items", JSONArray().put(item)), me, "") {}; store.save() }
    }
}

fun Sync.finDelete(r: Rec) = finSave(r, r.s("book"), r.finDate, r.amount, r.s("direction"), r.status, r.s("category"), JSONObject(r.d.toString()), deleted = true, kind = r.s("kind"))
fun Sync.finDecide(r: Rec, approve: Boolean, note: String) =
    finSave(r, r.s("book"), r.finDate, r.amount, r.s("direction"), if (approve) (if (r.finDate > System.currentTimeMillis()) "due" else "paid") else "rejected",
        r.s("category"), JSONObject(r.d.toString()).put("decidedBy", me).put("decisionNote", note))
fun Sync.finMarkPaid(r: Rec) {
    val d = r.d
    val rule = d.optString("repeatRule", "none")
    if (rule != "none") {
        finSave(null, r.s("book"), System.currentTimeMillis(), r.amount, r.s("direction"), "paid", r.s("category"), JSONObject(d.toString()).put("repeatRule", "none"))
        finSave(r, r.s("book"), Fin.next(r.finDate, rule), r.amount, r.s("direction"), "due", r.s("category"), JSONObject(d.toString()))
    } else finSave(r, r.s("book"), System.currentTimeMillis(), r.amount, r.s("direction"), "paid", r.s("category"), JSONObject(d.toString()))
}

internal fun Sync.applyFinance(payload: JSONObject, from: String, convID: String, sys: (String) -> Unit) {
    val arr = payload.optJSONArray("items") ?: return
    val personal = convID.isEmpty() || convID.startsWith("s_")
    // An import sends many entries at once: one summary line in the company's chat instead of one per entry (18 Dec 2026).
    val firstBook = arr.optJSONObject(0)?.optString("book") ?: "personal"
    val bulk = arr.length() > 1 && firstBook != "personal" && convID.isNotEmpty() && store.att[firstBook]?.d?.optString("adminConvID") == convID
    var added = 0; var addIn = 0.0; var addOut = 0.0
    for (i in 0 until arr.length()) {
        val it = arr.optJSONObject(i) ?: continue
        val id = it.optString("id")
        val ex = store.fin[id]
        if (ex != null && it.optDouble("at") < ex.updated) continue
        val book = it.optString("book")
        if (book == "personal") { if (from != me) continue } else {
            val comp = store.att[book]?.d ?: continue
            if (!isStaff(comp, from)) continue
            if (ex != null && ex.status == "pending" && it.optString("status") != "pending" && from != comp.optString("ownerID")) continue
            if (it.optBoolean("deleted") && from != comp.optString("ownerID") && ex?.by != from) continue
        }
        val data = runCatching { JSONObject(String(E2E.unb64(it.optString("data")))) }.getOrElse { Fin.data() }
        val wasPending = ex?.status == "pending"
        // A receipt / voucher once issued is locked (19 Dec 2026): its number and details, and the amount and direction of
        // its entry, stay as they were — whoever sends a change. Payment papers must never be renumbered or altered.
        val exD = ex?.d
        val locked = exD != null && exD.optString("voucherNo").isNotEmpty()
        if (locked) VoucherNo.keys.forEach { k -> if (exD!!.has(k)) data.put(k, exD.get(k)) }
        // Only the company's owner issues originals: a number arriving from anyone else is not accepted.
        if (!locked && data.optString("voucherNo").isNotEmpty() && book != "personal" && from != store.att[book]?.d?.optString("ownerID"))
            VoucherNo.keys.forEach { k -> data.remove(k) }
        val p = JSONObject(it.toString()).apply { remove("data"); put("d", data); if (ex?.deleted == true) put("deleted", true)
            if (locked) { put("amount", ex!!.p.optDouble("amount")); put("direction", ex.s("direction")) } }
        val r = ex ?: Rec(id, "", from, from, System.currentTimeMillis(), p)
        r.p = p; r.updated = it.optDouble("at")
        if (it.optBoolean("deleted") && ex?.deleted != true) r.deletedBy = from
        store.fin[id] = r
        val quiet = bulk && ex == null && !r.deleted && it.optString("status") != "pending"
        if (quiet) { added++; if (r.isIn) addIn += r.amount else addOut += r.amount }
        if (!personal && book != "personal" && !quiet) {
            val who = if (from == me) "You" else store.name(from)
            val what = "${money(r.amount)} ${if (r.isIn) "income" else "expense"} — ${data.optString("title").ifEmpty { r.s("category") }}"
            val st = it.optString("status")
            sys(when {
                r.deleted -> "🗑 $who deleted $what"
                st == "pending" -> "💸 $who asked approval for $what"
                wasPending && (st == "paid" || st == "due") -> "✅ $who approved $what"
                st == "rejected" -> "❌ $who rejected $what"
                ex == null -> "💰 $who added $what"
                else -> "💰 $who updated $what"
            })
        }
    }
    if (added > 0 && !personal) sys("📥 ${if (from == me) "You" else store.name(from)} imported $added entries — ${money(addIn)} in, ${money(addOut)} out")
}


/** Rolling clean-up, once a day: punch selfies older than the company's limit (default 60 days) are removed from this phone. */
fun Store.pruneAttPhotos() {
    val today = AttData.key(System.currentTimeMillis())
    if (pref("att.photoPrune", "") == today) return
    setPref("att.photoPrune", today)
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    var changed = false
    synchronized(this) {
        val limits = att.values.filter { it.ak == "company" }.associate { it.id to (it.d.optInt("photoDays", 0).takeIf { d -> d > 0 } ?: 60) }
        for (r in att.values) {
            if (r.ak != "entry") continue
            val dd = r.p.optJSONObject("d") ?: continue
            if (!dd.has("photoIn") && !dd.has("photoOut") && !dd.has("photoInRef") && !dd.has("photoOutRef")) continue
            val day = runCatching { fmt.parse(r.s("day"))?.time }.getOrNull() ?: continue
            if (System.currentTimeMillis() - day > (limits[r.s("companyID")] ?: 60) * 86_400_000L) { dd.remove("photoIn"); dd.remove("photoOut"); dd.remove("photoInRef"); dd.remove("photoOutRef"); changed = true }
        }
    }
    if (changed) save()
}


/** Employee resigns: stops attendance (answers "no") and leaves the company's admin group. */
fun Sync.attResign(m: Rec, company: Rec) {
    attAnswerInvite(m, false)
    val g = company.d.optString("adminConvID")
    if (g.isNotEmpty() && store.convs[g]?.left == false) runCatching { leave(g) }
    val owner = company.d.optString("ownerID")
    runCatching { sendText(addContactID(owner), "👋 I have resigned from “${company.d.optString("name")}”.") }
}

/** Owner: remove from attendance and from the company's admin group. */
fun Sync.attRemoveEverywhere(company: Rec, m: Rec) {
    val u = m.d.optString("userID")
    attDelete(m)
    if (u.isNotEmpty() && company.d.optJSONArray("admins")?.strings()?.contains(u) == true) runCatching { attSetAdmin(company, m, false) }
}

fun Sync.attArchive(company: Rec, on: Boolean) {
    val d = JSONObject(company.d.toString())
    if (on) d.put("archived", true) else d.remove("archived")
    attSaveCompany(company, d)
}


// ---------------------------------------------------------------- HR file (AttRecord kind "hr"), same rules as iPhone

object HR {
    val levels = listOf("warning", "memo", "disciplinary")
    val docCats = listOf("Certificates", "Biodata & resume", "Health reports", "Achievements", "Company records", "Other")
    fun label(t: String) = when (t) { "warning" -> "Warning"; "memo" -> "Memo"; "disciplinary" -> "Disciplinary action"; "suggestion" -> "Suggestion"
        "request" -> "Document request"; "doc" -> "Document"; else -> "Note" }
    fun icon(t: String) = when (t) { "warning" -> "⚠️"; "memo" -> "📄"; "disciplinary" -> "⚖️"; "suggestion" -> "💡"; "request" -> "📥"; else -> "📎" }
    val standardTerms = listOf(
        "Your attendance (time, and location or photo when the company asks for it at punch-in) is recorded for this company.",
        "Tasks, requirements and other work you do in this company's chats and modules are visible to the company.",
        "Your badge points from work in this company are visible to the owner and HR.",
        "The owner and HR can issue warnings, memos and disciplinary action. These are noted in your portfolio and you can see them.",
        "HR can ask you to upload documents (for example a health certificate) by a date. A request not answered in time can lead to a warning.",
        "Documents you add to your portfolio for this company (certificates, biodata, health reports) are visible to its owner and HR only.",
        "Warnings that are not revoked stay in your portfolio. When you join another company on iTeam and accept its terms, its HR can see a summary of them.",
        "The owner and HR see only data connected to this company — not your personal chats or your work in other companies.",
        "You can leave the company at any time from Attendance. Records already shared with the company stay with the company.")
    fun termsOK(m: Rec, c: JSONObject) = m.d.optInt("termsVer", 0) >= c.optInt("termsVer", 1)
    fun done(req: Rec, items: List<Rec>) = items.any { it.d.optString("type") == "doc" && it.d.optString("reqID") == req.id }
    fun overdue(req: Rec, items: List<Rec>): Boolean { val due = req.d.dateMs("due") ?: return false; return !done(req, items) && due < AttData.date(AttData.key(System.currentTimeMillis())) }
    fun warnings(items: List<Rec>) = items.count { it.d.optString("type") in levels && it.status != "revoked" }
}

fun Sync.hrItems(company: String, member: String) = attAll("hr", company).filter { it.s("memberID") == member && !it.deleted }.sortedByDescending { it.created }

fun Sync.hrSave(company: Rec, member: Rec, existing: Rec?, data: JSONObject, status: String = "", deleted: Boolean = false) {
    val d = JSONObject(data.toString())
    if (d.optString("byName").isEmpty()) d.put("byName", store.myName)
    d.put("userID", member.d.optString("userID"))
    for (k in listOf("title", "notes", "category", "reqID", "revokedBy")) if (!d.has(k)) d.put(k, "")
    if (!d.has("files")) d.put("files", JSONArray())
    val item = attItem(existing?.id ?: ("atthr_" + newID()), "hr", company.id, member.id, existing?.s("day") ?: AttData.key(System.currentTimeMillis()), status, deleted, d,
        existing?.s("by")?.ifEmpty { existing.owner } ?: me)
    val isNew = existing == null && d.optString("type") != "history"
    attSend(listOf(item), company.d, about = member.d.optString("userID"), loud = isNew,
        preview = if (isNew) "${HR.label(d.optString("type"))}: ${d.optString("title")} — ${member.memberName.ifEmpty { store.name(member.d.optString("userID")) }}" else null)
}

fun Sync.hrAcceptTerms(company: Rec, member: Rec) {
    val d = JSONObject(member.d.toString()).put("termsVer", company.d.optInt("termsVer", 1)).put("termsAt", SwiftDate.now())
    attSaveMember(company, member, d)
    hrShareHistory()
}

/** My warnings travel with me: each company whose terms I accepted gets a short summary of warnings from my other companies. */
fun Sync.hrShareHistory() {
    val mine = store.attList().filter { it.ak == "member" && !it.deleted && it.d.optString("userID") == me && it.d.optBoolean("accepted") }
    for (m in mine) {
        val c = store.attRec(m.s("companyID")) ?: continue
        if (c.deleted || !m.d.has("termsVer") || isStaff(c.d, me)) continue
        val lines = mutableListOf<String>()
        for (o in mine) if (o.s("companyID") != m.s("companyID")) {
            val cname = store.attRec(o.s("companyID"))?.d?.optString("name") ?: "another company"
            hrItems(o.s("companyID"), o.id).filter { it.d.optString("type") in HR.levels && it.status != "revoked" }
                .forEach { w -> lines += "${dateText(w.created)} · ${HR.label(w.d.optString("type"))} · ${w.d.optString("title")} · $cname" }
        }
        val text = lines.sorted().joinToString("\n")
        val old = attAll("hr", m.s("companyID")).firstOrNull { it.s("memberID") == m.id && it.d.optString("type") == "history" && !it.deleted && it.s("by").ifEmpty { it.owner } == me }
        if (text == (old?.d?.optString("notes") ?: "")) continue
        hrSave(c, m, old, JSONObject().put("type", "history").put("title", "Warnings from other companies").put("notes", text))
    }
}


// ---------------------------------------------------------------- Roster (AttRecord kind "roster"), same data and rules as iPhone

object Roster {
    val tags = listOf("Work", "Shift", "Duty", "Meeting", "Field", "Training", "On call", "Break", "Holiday duty")
    fun time(m: Int): String {
        val h = (m / 60) % 24; val mm = m % 60
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "$h12:${if (mm < 10) "0" else ""}$mm ${if (h < 12) "AM" else "PM"}"
    }
    fun span(a: Int, b: Int) = time(a) + " – " + time(b)
    fun hours(minutes: Int) = if (minutes % 60 == 0) "${minutes / 60} h" else "${minutes / 60}.5 h"
    fun status(d: JSONObject): String {
        val type = d.optString("type", "work").ifEmpty { "work" }
        if (type == "close") return "closed"
        return when (d.optInt("accept", 1)) { 0 -> "waiting"; 2 -> "declined"; else -> if (type == "work" && d.optBoolean("done")) "done" else "accepted" }
    }
    /** A complete record body, so the iPhone reads every field. */
    fun data(type: String = "work") = JSONObject().put("type", type).put("userID", "").put("name", "").put("start", 570).put("end", 600).put("title", "")
        .put("tag", "Work").put("notes", "").put("byName", "").put("accept", 1).put("reason", "").put("done", false).put("doneBy", "")
        .put("link", "").put("linkTitle", "").put("toUser", "").put("toName", "").put("toMember", "").put("toDay", "").put("leaveID", "")
        .put("quiet", false).put("batch", "")

    class Part(val start: Int, val end: Int, val title: String, val tag: String)
    class Template(val id: String, val name: String, val about: String, val parts: List<Part>)
    val templates = listOf(
        Template("office", "Office day", "9:30 AM – 6:00 PM with lunch", listOf(Part(570, 780, "Desk work", "Work"), Part(780, 810, "Lunch", "Break"), Part(810, 1080, "Desk work", "Work"))),
        Template("morning", "Morning shift", "6:00 AM – 2:00 PM", listOf(Part(360, 600, "Morning shift", "Shift"), Part(600, 630, "Break", "Break"), Part(630, 840, "Morning shift", "Shift"))),
        Template("evening", "Evening shift", "2:00 PM – 10:00 PM", listOf(Part(840, 1080, "Evening shift", "Shift"), Part(1080, 1110, "Break", "Break"), Part(1110, 1320, "Evening shift", "Shift"))),
        Template("night", "Night shift", "10:00 PM – midnight; add the morning part on the next day", listOf(Part(1320, 1440, "Night shift", "Shift"))),
        Template("hospital", "Hospital / clinic duty", "8:00 AM – 8:00 PM: rounds, OPD, ward", listOf(Part(480, 570, "Ward rounds", "Duty"), Part(570, 780, "OPD", "Duty"),
            Part(780, 810, "Lunch", "Break"), Part(810, 1020, "Ward duty", "Duty"), Part(1020, 1200, "Emergency on call", "On call"))),
        Template("school", "School / college day", "8:00 AM – 3:00 PM: periods and duties", listOf(Part(480, 510, "Assembly duty", "Duty"), Part(510, 660, "Teaching periods", "Work"),
            Part(660, 690, "Recess duty", "Duty"), Part(690, 810, "Teaching periods", "Work"), Part(810, 840, "Lunch", "Break"), Part(840, 900, "Corrections and preparation", "Work"))),
        Template("security", "Security — 12 hours", "8:00 AM – 8:00 PM at the gate", listOf(Part(480, 780, "Gate duty", "Duty"), Part(780, 810, "Meal break", "Break"), Part(810, 1200, "Gate duty and rounds", "Duty"))),
        Template("shop", "Shop / counter", "10:00 AM – 9:00 PM", listOf(Part(600, 630, "Open and clean", "Work"), Part(630, 840, "Counter", "Work"), Part(840, 870, "Lunch", "Break"),
            Part(870, 1230, "Counter", "Work"), Part(1230, 1260, "Cash and closing", "Work"))),
        Template("site", "Site work", "8:00 AM – 5:00 PM on site", listOf(Part(480, 510, "Toolbox talk and attendance", "Meeting"), Part(510, 780, "Site work", "Field"),
            Part(780, 810, "Lunch", "Break"), Part(810, 1020, "Site work", "Field"))),
        Template("court", "Court day (advocate)", "10:00 AM – 6:30 PM: court, clients, drafting", listOf(Part(600, 660, "Board and file check", "Work"), Part(660, 840, "Court hearings", "Field"),
            Part(840, 870, "Lunch", "Break"), Part(870, 990, "Client meetings", "Meeting"), Part(990, 1110, "Drafting", "Work"))),
    )
}

private fun rosterShort(key: String): String = java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault()).format(java.util.Date(AttData.date(key)))

private fun rosterLine(r: Rec, isNew: Boolean, oldStatus: String?, who: String, dayText: String, old: JSONObject? = null): String {
    val d = r.d
    // Punch in / punch out on the work, with the photos taken then (asked 10 Dec 2026).
    fun photos(k: String): String { val n = d.optJSONArray(k)?.length() ?: 0; return if (n == 0) "" else " · $n photo" + (if (n == 1) "" else "s") }
    if (d.optBoolean("quiet")) return ""
    val name = d.optString("name"); val title = d.optString("title"); val toName = d.optString("toName"); val reason = d.optString("reason")
    val whenText = dayText + " · " + Roster.span(d.optInt("start"), d.optInt("end"))
    return when (d.optString("type", "work").ifEmpty { "work" }) {
        "close" -> if (isNew) "🔒 $who closed the roster for $dayText" + (if (d.optString("notes").isEmpty()) "" else " — " + d.optString("notes")) else ""
        "cover" -> {
            val toDay = d.optString("toDay")
            val days = if (toDay.isEmpty() || toDay == r.s("day")) dayText else dayText + "–" + rosterShort(toDay)
            if (isNew) "🤝 $who asked $toName to take charge for $name ($days) — waiting for them to accept"
            else if (oldStatus == r.status) "🤝 $who changed who takes charge for $name ($days) — now $toName"
            else when (r.status) {
                "accepted" -> "✅ $toName took charge for $name ($days)"
                "declined" -> "❌ $toName cannot take charge for $name ($days)" + (if (reason.isEmpty()) "" else " — $reason") + " — an admin has to assign someone"
                else -> "🤝 $who asked $toName to take charge for $name ($days)"
            }
        }
        else -> if (isNew) {
            if (d.optString("batch").isNotEmpty()) "🗓 $who ${d.optString("batch")}"
            else if (d.optInt("accept", 1) == 0) "🗓 $who gave $name work: “$title” ($whenText) — waiting for them to accept"
            else "🗓 $who added “$title” to $name's roster ($whenText)"
        } else if (old != null && !old.has("inAt") && d.has("inAt")) "📸 $name punched in on “$title” ($whenText)" + photos("photosIn")
        else if (old != null && !old.has("outAt") && d.has("outAt")) "📸 $name punched out of “$title” ($whenText)" + photos("photosOut")
        else if (oldStatus == r.status) "" else when (r.status) {
            "accepted" -> if (oldStatus == "done") "↩︎ $who marked “$title” as not done ($whenText)" else "✅ $name accepted “$title” ($whenText)"
            "declined" -> "❌ $name declined “$title” ($whenText)" + (if (reason.isEmpty()) "" else " — $reason")
            "done" -> "✔️ ${d.optString("doneBy").ifEmpty { name }} marked “$title” done ($whenText)"
            else -> ""
        }
    }
}

/** Roster records go to the admins (their group) and straight to every person they concern. */
fun Sync.rosterSend(items: List<JSONObject>, c: JSONObject, people: List<String>, loud: Boolean = false, preview: String? = null, files: Map<String, ByteArray> = emptyMap()) {
    if (items.isEmpty()) return
    val body = { ev("attendance", JSONObject().put("items", JSONArray(items))) }
    val direct = people.filter { it.isNotEmpty() && it != me }.toMutableSet()
    var sent = false
    if (isStaff(c, me)) {
        val g = store.conv(c.optString("adminConvID"))
        val viaGroup = g != null && !g.left && runCatching { send(g.id, body(), loud, preview, files) }.isSuccess
        sent = viaGroup
        if (viaGroup) direct.removeAll { isStaff(c, it) }
        else { val owner = c.optString("ownerID"); if (owner.isNotEmpty() && owner != me) direct.add(owner) }
    } else {
        for (staff in listOf(c.optString("ownerID")) + (c.optJSONArray("admins")?.strings() ?: emptyList())) if (staff.isNotEmpty() && staff != me) direct.add(staff)
    }
    for (u in direct.sorted()) {
        if (store.contacts[u] == null) continue
        if (runCatching { send(ensureDirect(u), body(), loud, preview, if (sent) emptyMap() else files) }.isSuccess) sent = true   // files go up once
    }
    if (!sent) sendLocal(items)
}

fun Sync.rosterItem(company: String, memberID: String, day: String, existing: Rec?, data: JSONObject, deleted: Boolean = false): JSONObject {
    val d = JSONObject(data.toString())
    if (d.optString("byName").isEmpty()) d.put("byName", store.myName)
    val id = existing?.id ?: if (d.optString("type") == "close") "attros_close_${company}_$day" else "attros_" + newID()
    return attItem(id, "roster", company, memberID, day, Roster.status(d), deleted, d, existing?.s("by")?.ifEmpty { existing.owner } ?: me)
}

fun Sync.rosterSave(company: Rec, memberID: String, day: String, existing: Rec?, data: JSONObject, deleted: Boolean = false, loud: Boolean = false, files: Map<String, ByteArray> = emptyMap()) {
    val item = rosterItem(company.id, memberID, day, existing, data, deleted)
    val text = if (!loud) null else if (data.optString("type") == "cover") when (data.optInt("accept")) {
            1 -> "🤝 ${data.optString("toName")} agreed to take charge for ${data.optString("name")}" + (if (data.optString("leaveID").isNotEmpty()) " — leave ready for approval" else "")
            2 -> "🤝 ${data.optString("toName")} can't take charge for ${data.optString("name")}"
            else -> "🤝 Take charge for ${data.optString("name")}?" }
        else "🗓 ${data.optString("title")} — ${Roster.span(data.optInt("start"), data.optInt("end"))}"
    rosterSend(listOf(item), company.d, listOf(data.optString("userID"), data.optString("toUser")), loud, text, files)
}


// =====================================================================================================================
// Deven's Web Network — the phones protect each other (same rules as the iPhone: iTeam/Sync/WebNetwork.swift).
//  1. A phone that lost its data asks the people it knows with a quiet web(ask); their phones answer with everything
//     they share with that person. For 48 hours the asking phone accepts those copies from any teammate.
//  2. When a person's security key changes, every phone that knows them answers without being asked.
//  3. Once a day the owner's and admins' phones compare what they hold for each company and send only what is missing.
// =====================================================================================================================
object Web {
    fun recoverUntil(s: Store): Long = s.pref("web.recoverUntil", "0").toLongOrNull() ?: 0L
    fun recovering(s: Store): Boolean = recoverUntil(s) > System.currentTimeMillis()
    fun asked(s: Store): Set<String> = s.prefList("web.asked", emptyList()).toSet()
    fun received(s: Store): Int = s.pref("web.received", "0").toIntOrNull() ?: 0
    fun helpers(s: Store): JSONObject = runCatching { JSONObject(s.pref("web.helpers", "{}")) }.getOrDefault(JSONObject())
    /** The same number on iPhone and Android for the same set of ids (order does not matter). */
    fun hash(ids: List<String>): Long {
        var x = 0
        for (id in ids) {
            var h = -2128831035                     // 2166136261 as a 32-bit number
            for (b in id.toByteArray(Charsets.UTF_8)) { h = h xor (b.toInt() and 0xff); h *= 16777619 }
            x = x xor h
        }
        return x.toLong() and 0xffffffffL
    }
    /** How many records an event carries (for "items put back"). */
    fun size(item: JSONObject): Int {
        val body = item.optJSONObject("body") ?: return 1
        val case = body.keys().asSequence().firstOrNull() ?: return 1
        return if (case in listOf("attendance", "build", "finance")) body.optJSONObject(case)?.optJSONObject("_0")?.optJSONArray("items")?.length() ?: 1 else 1
    }
}

private fun Sync.webSend(user: String, p: JSONObject) { runCatching { send(ensureDirect(user), ev("web", p), only = setOf(user)) } }

fun Sync.webStartRecovery() {
    store.setPref("web.asked", emptyList<String>()); store.setPref("web.received", "0"); store.setPref("web.helpers", "{}")
    store.setPref("web.recoverUntil", (System.currentTimeMillis() + 48 * 3600_000L).toString())
}
fun Sync.webStopRecovery() { store.setPref("web.recoverUntil", "0") }

/** While recovering: asks every person this phone knows, once (60 a round). People appear as their messages and groups come back. */
fun Sync.webAskEveryone() {
    if (!Web.recovering(store)) return
    val asked = Web.asked(store).toMutableSet()
    val blocked = store.prefList("blocked", emptyList())
    val people = synchronized(store) { store.contacts.filter { it.value.pubkey.isNotEmpty() }.keys.toList() }
        .filter { it.isNotEmpty() && it != me && it !in asked && it !in blocked && !it.startsWith("demo_") && !it.startsWith("probe") }
    var n = 0
    for (u in people) {
        if (asked.size >= 400 || n >= 60) break
        webSend(u, JSONObject().put("kind", "ask")); asked += u; n++
    }
    if (n > 0) store.setPref("web.asked", asked.toList())
}

/** A teammate's phone asks for its data (or their key changed): send back everything we share. At most once in 6 hours per person. */
fun Sync.webAnswer(user: String, force: Boolean = false) {
    if (user == me || user.isEmpty() || user in store.prefList("blocked", emptyList())) return
    val k = "web.answered.$user"; val now = System.currentTimeMillis()
    // At most once a day per person (19 Dec 2026: was 12 hours; these answers were most of the server's traffic).
    if (!force && now - (store.pref(k, "0").toLongOrNull() ?: 0L) < 24 * 3600_000L) return
    store.setPref(k, now.toString())
    val n = attRestore(user, quiet = true) + webSendCompanyData(user)
    webSend(user, JSONObject().put("kind", "sent").put("n", n))
}

private fun finItemOf(r: Rec): JSONObject = JSONObject().put("id", r.id).put("kind", r.s("kind").ifEmpty { "entry" }).put("book", r.s("book"))
    .put("date", r.p.optDouble("date", SwiftDate.now())).put("amount", r.p.optDouble("amount", 0.0)).put("direction", r.s("direction")).put("status", r.s("status"))
    .put("category", r.s("category")).put("deleted", r.deleted).put("at", if (r.updated > 0) r.updated else SwiftDate.now())
    .put("data", E2E.b64(r.d.toString().toByteArray()))

/** Company data for a person who may see all of it (owner / admin), plus stock and builder records of the stores and projects they
 *  belong to — as copies in the name of each record's owner, which only a phone that is getting its data back accepts. */
fun Sync.webSendCompanyData(user: String, share: Boolean = false): Int {
    val dm = runCatching { ensureDirect(user) }.getOrNull() ?: return 0
    val events = mutableListOf<JSONObject>(); var count = 0
    fun event(from: String, body: JSONObject) = JSONObject().put("id", newID()).put("conv", dm).put("from", from).put("at", SwiftDate.now()).put("body", body)
    val att = store.attList()
    for (c in att.filter { it.ak == "company" && isStaff(it.d, user) }) {
        val owner = c.d.optString("ownerID"); if (owner.isEmpty()) continue
        val rest = att.filter { it.s("companyID") == c.id && it.ak != "company" }
        val items = listOf(attItem(c.id, "company", c.id, deleted = c.deleted, data = JSONObject(c.d.toString()), by = c.s("by").ifEmpty { c.owner })) +
            rest.filter { it.ak == "member" }.map { it.attItem() } + rest.filter { it.ak != "member" }.map { it.attItem() }
        attBatches(items).forEach { ch -> events += event(owner, ev("attendance", JSONObject().put("items", JSONArray(ch)).put("bulk", true))) }
        val fin = store.finList().filter { it.s("book") == c.id }
        fin.chunked(100).forEach { ch -> events += event(owner, ev("finance", JSONObject().put("items", JSONArray(ch.map { finItemOf(it) })))) }
        count += items.size + fin.size
    }
    // Stock & Builder: stores / projects they own, run or work in — and anything else they own. Each record in its owner's name.
    val builds = store.buildList()
    val mine = mutableListOf<Rec>(); val seen = mutableSetOf<String>()
    builds.filter { it.bkind == "project" || it.bkind == "store" }.forEach { p ->
        if (p.ownerID == user || user in p.admins || user in p.team) (listOf(p) + builds.filter { it.projectID == p.id && it.id != p.id }).forEach { if (seen.add(it.id)) mine += it }
    }
    builds.filter { it.ownerID == user }.forEach { if (seen.add(it.id)) mine += it }
    val places = setOf("project", "store", "company")
    val byOwner = (mine.filter { it.bkind in places } + mine.filter { it.bkind !in places }).filter { it.ownerID.isNotEmpty() }.groupBy { it.ownerID }
    for (o in byOwner.keys.sortedBy { if (it == user) 0 else 1 }) {
        val list = byOwner[o].orEmpty().map { r ->
            JSONObject().put("id", r.id).put("kind", r.bkind).put("companyID", r.companyID).put("projectID", r.projectID).put("parentID", r.s("parentID"))
                .put("status", r.s("status")).put("ownerID", r.ownerID).put("deleted", r.deleted)
                .put("data", E2E.b64(BuildData.fill(JSONObject(r.d.toString())).toString().toByteArray())).put("at", if (r.updated > 0) r.updated else SwiftDate.now())
        }
        attBatches(list).forEach { ch -> events += event(o, ev("build", JSONObject().put("items", JSONArray(ch)))) }
        count += list.size
    }
    var bundle = mutableListOf<JSONObject>(); var size = 0
    fun flush() { if (bundle.isNotEmpty()) { runCatching { send(dm, ev("replay", JSONObject().put("items", JSONArray(bundle)).apply { if (share) put("share", true) }), only = setOf(user)) }; bundle = mutableListOf(); size = 0 } }
    for (e in events) {
        val n = e.toString().length + 50
        if (n > 700_000) continue
        if (bundle.isNotEmpty() && size + n > 300_000) flush()
        bundle += e; size += n
    }
    flush()
    return count
}

/** Part name → ids of everything this phone holds for a company (attendance days split by month). Same names as the iPhone. */
fun Sync.webParts(company: String): Map<String, List<String>> {
    val out = sortedMapOf<String, MutableList<String>>()
    store.attList().filter { it.s("companyID") == company && it.ak != "company" }.forEach { r ->
        val day = r.s("day")
        out.getOrPut(if (day.length >= 7) "att.${r.ak}.${day.take(7)}" else "att.${r.ak}") { mutableListOf() } += r.id
    }
    val fin = store.finList().filter { it.s("book") == company }.map { it.id }
    if (fin.isNotEmpty()) out["fin"] = fin.toMutableList()
    return out
}

/** Once a day: tell the other owner / admins of each company what this phone holds. */
fun Sync.webDailyCheck(force: Boolean = false) {
    val now = System.currentTimeMillis()
    if (!force && now - (store.pref("web.lastCheck", "0").toLongOrNull() ?: 0L) < 20 * 3600_000L) return
    store.setPref("web.lastCheck", now.toString())
    val blocked = store.prefList("blocked", emptyList())
    store.attList().filter { it.ak == "company" && !it.deleted && isStaff(it.d, me) }.forEach { c ->
        val others = (listOf(c.d.optString("ownerID")) + (c.d.optJSONArray("admins")?.strings() ?: emptyList())).filter { it.isNotEmpty() && it != me && it !in blocked }.toSet()
        if (others.isEmpty()) return@forEach
        val sums = JSONObject()
        webParts(c.id).forEach { (k, ids) -> sums.put(k, JSONArray().put(ids.size).put(Web.hash(ids))) }
        // 23 Dec 2026: one owner / admin a day, in turn (it was every one of them every day).
        val turn = others.filter { u -> synchronized(store) { store.contacts[u] } != null }.sorted()
        if (turn.isNotEmpty()) webSend(turn[((now / 86_400_000L) % turn.size).toInt()], JSONObject().put("kind", "digest").put("company", c.id).put("sums", sums))
    }
}

private fun Sync.webStaffPair(company: String, other: String): Rec? {
    val c = store.attRec(company) ?: return null
    return if (!c.deleted && isStaff(c.d, me) && isStaff(c.d, other)) c else null
}

/** Lists of ids in messages of about 250 KB; a part is never split across two messages. */
private fun Sync.webSendLists(kind: String, lists: JSONObject, company: String, user: String) {
    var part = JSONObject(); var size = 0
    for (k in lists.keys().asSequence().toList().sorted()) {
        val ids = lists.optJSONArray(k) ?: continue
        val n = ids.toString().length + k.length + 8
        if (n > 500_000) continue
        if (part.length() > 0 && size + n > 250_000) { webSend(user, JSONObject().put("kind", kind).put("company", company).put("ids", part)); part = JSONObject(); size = 0 }
        part.put(k, ids); size += n
    }
    if (part.length() > 0) webSend(user, JSONObject().put("kind", kind).put("company", company).put("ids", part))
}

/** Another owner / admin told me what they hold: for the parts where we differ, send my list of ids. */
fun Sync.webCompare(p: JSONObject, from: String) {
    val cid = p.optString("company"); webStaffPair(cid, from) ?: return
    val theirs = p.optJSONObject("sums") ?: return
    val key = "web.compared.$cid.$from"; val now = System.currentTimeMillis()
    if (now - (store.pref(key, "0").toLongOrNull() ?: 0L) < 20 * 3600_000L) return
    val mine = webParts(cid)
    val differ = JSONObject()
    (mine.keys + theirs.keys().asSequence().toList()).toSet().forEach { k ->
        val m = mine[k] ?: emptyList()
        val t = theirs.optJSONArray(k)
        val same = if (t == null) m.isEmpty() else t.optLong(0) == m.size.toLong() && t.optLong(1) == Web.hash(m)
        if (!same) differ.put(k, JSONArray(m))
    }
    if (differ.length() == 0) return
    store.setPref(key, now.toString())
    webSendLists("ids", differ, cid, from)
}

/** They sent their ids for the parts that differ: send them what they lack, and ask for what I lack. */
fun Sync.webFill(p: JSONObject, from: String) {
    val cid = p.optString("company"); val c = webStaffPair(cid, from) ?: return
    val theirs = p.optJSONObject("ids") ?: return
    val mine = webParts(cid)
    val give = mutableSetOf<String>(); val want = JSONObject()
    theirs.keys().asSequence().toList().forEach { k ->
        val t = theirs.optJSONArray(k)?.strings()?.toSet() ?: emptySet()
        val m = (mine[k] ?: emptyList()).toSet()
        give += m - t
        val w = t - m
        if (w.isNotEmpty()) want.put(k, JSONArray(w.toList()))
    }
    webSendRecords(give, c, from)
    if (want.length() > 0) webSendLists("want", want, cid, from)
}

/** They asked for records by id. */
fun Sync.webGive(p: JSONObject, user: String) {
    val cid = p.optString("company"); val c = webStaffPair(cid, user) ?: return
    val lists = p.optJSONObject("ids") ?: return
    val ids = lists.keys().asSequence().toList().flatMap { lists.optJSONArray(it)?.strings() ?: emptyList() }.toSet()
    webSendRecords(ids, c, user)
}

/** Normal catch-up messages (in my own name, as an owner / admin) for the chosen records. */
private fun Sync.webSendRecords(ids0: Set<String>, c: Rec, user: String) {
    if (ids0.isEmpty()) return
    // 23 Dec 2026: at most 400 records a day leave this device as self-check copies; the rest go on the following days.
    val day = (System.currentTimeMillis() / 86_400_000L).toString()
    if (store.pref("web.capDay", "") != day) { store.setPref("web.capDay", day); store.setPref("web.capUsed", "0") }
    val allowance = 400 - (store.pref("web.capUsed", "0").toIntOrNull() ?: 0)
    if (allowance <= 0) return
    val ids = if (ids0.size > allowance) ids0.sorted().take(allowance).toSet() else ids0
    // The same records as last time means the other phone did not keep them: wait three days before sending the same
    // ones again, instead of every day.
    val gaveKey = "web.gave.${c.id}.$user"
    val gaveAt = store.pref("$gaveKey.at", "0").toLongOrNull() ?: 0L
    if (System.currentTimeMillis() - gaveAt < 3 * 86_400_000L && store.prefList(gaveKey, emptyList()).toSet().containsAll(ids)) return
    store.setPref(gaveKey, ids.take(2000))
    store.setPref("$gaveKey.at", System.currentTimeMillis().toString())
    val dm = runCatching { ensureDirect(user) }.getOrNull() ?: return
    val recs = store.attList().filter { it.s("companyID") == c.id && it.ak != "company" && it.id in ids }
    val items = recs.filter { it.ak == "member" }.map { it.attItem() } + recs.filter { it.ak != "member" }.map { it.attItem() }
    attBatches(items).forEach { ch -> runCatching { send(dm, ev("attendance", JSONObject().put("items", JSONArray(ch)).put("bulk", true)), only = setOf(user)) } }
    val fin = store.finList().filter { it.s("book") == c.id && it.id in ids }
    fin.chunked(100).forEach { ch -> runCatching { send(dm, ev("finance", JSONObject().put("items", JSONArray(ch.map { finItemOf(it) }))), only = setOf(user)) } }
    store.setPref("web.lastHealed", (items.size + fin.size).toString())
    store.setPref("web.capUsed", ((store.pref("web.capUsed", "0").toIntOrNull() ?: 0) + items.size + fin.size).toString())
}


// MARK: Receipt & voucher numbers (19 Dec 2026)
//
// A receipt (money received) or payment voucher (money paid) is always tied to its Finance entry, which every member of
// the book has. Its number is given once, written into that entry, and from then on can't be changed or removed by
// anyone (see the lock in applyFinance). Making the PDF again gives the same number, marked "Duplicate copy". A receipt
// filled in by hand first becomes a Finance entry, so nothing is issued without a record. Same rules on iPhone and PC.

object VoucherNo {
    val keys = listOf("voucherNo", "voucherKind", "voucherAt", "voucherBy", "voucherParty", "voucherMode", "voucherRef", "voucherPurpose", "voucherPreparedBy")
    fun of(r: Rec?): String = r?.d?.optString("voucherNo").orEmpty()
    fun prefix(receipt: Boolean) = if (receipt) "R" else "PV"
}

/** The next free number for this book and kind this year: past every number already issued in the book (from any
 *  device of any member) and every number this device gave. */
/** Who may issue the original receipt / voucher in this book: the company's owner (or me, in my personal book). */
fun Sync.voucherOwner(book: String): String = if (book == "personal") me else store.att[book]?.d?.optString("ownerID").orEmpty()
fun Sync.canIssueVoucher(book: String): Boolean = voucherOwner(book) == me

/** The next number shown before issuing (a preview; the real one comes from the server when issued). */
fun Sync.voucherNext(receipt: Boolean, book: String, year: Int = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)): String =
    "${VoucherNo.prefix(receipt)}-$year-" + (voucherFloor(receipt, book, year) + 1).toString().padStart(4, '0')

private fun Sync.voucherFloor(receipt: Boolean, book: String, year: Int): Int {
    val pre = "${VoucherNo.prefix(receipt)}-$year-"
    val used = synchronized(store) { store.fin.values.filter { it.s("book") == book }.mapNotNull { r ->
        r.d.optString("voucherNo").takeIf { it.startsWith(pre) }?.removePrefix(pre)?.toIntOrNull() } }.maxOrNull() ?: 0
    val local = store.pref("voucher.${if (receipt) "receipt" else "payment"}.$book.$year").toIntOrNull() ?: 0
    return maxOf(used, local)
}

class VoucherRefused(msg: String) : Exception(msg)

/** A document number (receipt, voucher, shop bill) from our server, handed out once: a company's counter is shared by
 *  everyone issuing in it, so two papers in a company never carry the same number. floor = the highest number already
 *  known here, so numbers from before are never reused. Without the server (classic builds) it counts on this device. */
fun Sync.docNumber(book: String, series: String, floor: Long): Long {
    val relay = cloudKit as? RelayCloud
    if (relay == null || !relay.configured) return floor + 1
    val safe = book.replace(Regex("[^A-Za-z0-9._:-]"), "_")
    val name = ((if (book == "personal") "personal" else "co|$safe") + "|" + series).take(120)
    return runCatching { relay.nextNumber(name, floor) }.getOrElse { throw VoucherRefused("Couldn't reach the iTeam server to get the number. Check the internet and try again — nothing was issued.") }
}

/** Issues the receipt / voucher: returns the saved entry and true when it had been issued before (a duplicate copy).
 *  19 Dec 2026: only the owner issues originals, and the number comes from our server, which hands each number out
 *  once — so no two papers in a company can ever carry the same number, even from the owner's phone and PC at once.
 *  Throws VoucherRefused (not the owner / no internet). */
fun Sync.issueVoucher(entry: Rec?, book: String, receipt: Boolean, date: Long, party: String, amount: Double, mode: String,
                      ref: String, purpose: String, preparedBy: String): Pair<Rec, Boolean> {
    if (entry != null && VoucherNo.of(entry).isNotEmpty()) return entry to true
    if (!canIssueVoucher(book)) throw VoucherRefused("Only the owner (${store.name(voucherOwner(book)).ifEmpty { "the company owner" }}) can issue the original. You can make a copy once it is issued.")
    val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    val floor = voucherFloor(receipt, book, year)
    val n = docNumber(book, VoucherNo.prefix(receipt) + "|" + year, floor.toLong())
    val no = "${VoucherNo.prefix(receipt)}-$year-" + n.toString().padStart(4, '0')
    store.setPref("voucher.${if (receipt) "receipt" else "payment"}.$book.$year", n.toString())
    val d = JSONObject((entry?.d ?: Fin.data(title = purpose, party = party, mode = mode)).toString())
    if (entry == null && ref.isNotBlank()) d.put("reference", ref)
    d.put("voucherNo", no).put("voucherKind", if (receipt) "receipt" else "payment").put("voucherAt", System.currentTimeMillis()).put("voucherBy", me)
        .put("voucherParty", party.trim()).put("voucherMode", mode).put("voucherRef", ref.trim()).put("voucherPurpose", purpose.trim()).put("voucherPreparedBy", preparedBy.trim())
    val id = entry?.id ?: ("fin_" + newID())
    finSave(entry, book, entry?.finDate ?: date, entry?.amount ?: amount, entry?.s("direction") ?: (if (receipt) "in" else "out"),
        entry?.status ?: "paid", entry?.s("category") ?: (if (receipt) "Receipt" else "Payment voucher"), d, id = id)
    return (store.fin[id] ?: entry ?: Rec(id, "", me, me, System.currentTimeMillis(), JSONObject().put("d", d))) to false
}
