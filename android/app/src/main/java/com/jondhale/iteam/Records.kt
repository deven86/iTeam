package com.jondhale.iteam

import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale

// Business modules (shared record engine) and Builder & Infra — same events and rules as the iPhone.

fun money(v: Double): String = Currency.money(v)
fun num(s: String): Double = s.replace(",", "").trim().toDoubleOrNull() ?: 0.0

// MARK: - Biz records

val Rec.module get() = s("module")
val Rec.kind get() = s("kind")
val Rec.parentID get() = s("parentID")
val Rec.subjectID get() = s("subjectID")
val Rec.title get() = s("title")
val Rec.status get() = s("status")
val Rec.amount get() = p.optDouble("amount", 0.0).let { if (it.isNaN()) 0.0 else it }
val Rec.date: Long? get() = p.optDoubleOrNull("date")?.let { SwiftDate.toMillis(it) }
val Rec.due: Long? get() = p.optDoubleOrNull("due")?.let { SwiftDate.toMillis(it) }
fun Rec.extra(k: String) = p.optJSONObject("extra")?.optString(k) ?: ""

object Biz {
    fun new(module: String, kind: String, parent: String = ""): JSONObject = JSONObject()
        .put("id", "biz_" + newID()).put("module", module).put("kind", kind).put("parentID", parent).put("subjectID", "")
        .put("title", "").put("subtitle", "").put("phone", "").put("amount", 0.0).put("status", "").put("notes", "")
        .put("deleted", false).put("at", SwiftDate.now())

    fun logLine(p: JSONObject, who: String, isNew: Boolean): String {
        if (p.optString("module") == "talk") return if (p.optBoolean("deleted")) "💬 $who removed a comment on ${p.optString("subtitle")}" else "💬 $who on ${p.optString("subtitle")}: ${p.optString("title")}"
        if (p.optString("module") == "trail") return if (p.optBoolean("deleted")) (if (p.optJSONObject("extra")?.optString("cut") == "1") "🔗 $who disconnected ${p.optString("title")}" else "🔗 $who removed the connection ${p.optString("title")}") else "🔗 $who connected ${p.optString("title")}"
        if (p.optString("module") == "ledger") {
            val what = "${Trail.kind(p.optString("kind"))?.title ?: p.optString("kind")} ${money(p.optDouble("amount", 0.0))} — ${p.optString("title")}"
            if (p.optBoolean("deleted")) return "🗑 $who deleted the money entry (kept in Deleted entries): $what"
            if (p.optJSONObject("extra")?.has("restoredBy") == true && !isNew) return "↩️ $who restored the money entry: $what"
            return when (p.optString("status")) {
                "Confirmed" -> "✅ $who confirmed: $what"
                "Owner approved" -> "👑 $who approved the refund: $what — waiting for Accounts"
                "Rejected" -> "❌ $who rejected: $what"
                else -> if (p.optBoolean("deleted")) "🗑 $who removed: $what" else "💰 $who entered: $what — waiting for Accounts"
            }
        }
        val kind = BizSpecs.spec(p.optString("module"))?.kind(p.optString("kind"))
        val what = kind?.label ?: p.optString("kind")
        val amt = p.optDouble("amount", 0.0)
        var detail = listOf(p.optString("title"), if (amt != 0.0 && !amt.isNaN()) money(amt) else "", p.optString("status")).filter { it.isNotEmpty() }.joinToString(" · ")
        (p.optDoubleOrNull("date") ?: p.optDoubleOrNull("due"))?.let { detail += (if (detail.isEmpty()) "" else " · ") + dateText(SwiftDate.toMillis(it)) }
        val verb = if (p.optBoolean("deleted")) "deleted" else if (isNew) "added" else "updated"
        return "📒 $who $verb ${what.lowercase()}${if (detail.isEmpty()) "" else " — $detail"}"
    }

    /** What the linked person owes (or has spent) on this parent. */
    fun balance(spec: BizSpec, children: List<Rec>): Double = children.filter { !it.deleted }.sumOf { r ->
        val k = spec.kind(r.kind) ?: return@sumOf 0.0
        if (k.sign == 0) 0.0 else if (k.countWhen != null && r.status != k.countWhen) 0.0 else r.amount * k.sign
    }
}

private fun Sync.isAdmin(conv: Conv?, who: String, default: Boolean) = conv?.let { it.owner == who || it.admins.contains(who) } ?: default

/** Saves a record: in the linked person's direct chat (they see their own records), or only on this phone. */
fun Sync.saveBiz(p: JSONObject, convID0: String) {
    p.put("at", SwiftDate.now())
    val existing = store.bizRec(p.getString("id"))
    val isNew = existing == null
    // Legal: a "Team only" comment never goes into a chat the client is in — it stays on this phone.
    val subject = p.optString("subjectID")
    val staffOnly = (p.optString("module") == "legal" && p.optString("kind") == "comment" && p.optString("subtitle") == LegalMoney.TEAM_ONLY) ||
        (p.optString("module") == "admissions" && p.optString("kind") == "teachernote" && p.optString("subtitle") == School.STAFF_ONLY)
    val convID = if (staffOnly &&
        subject.isNotEmpty() && store.conv(convID0)?.members?.contains(subject) == true) "" else convID0
    if (convID.isNotEmpty() && store.conv(convID) != null) {
        val answer = BizSpecs.spec(p.optString("module"))?.kind(p.optString("kind"))?.clientAnswers == true
        val mention = p.optString("kind") == "comment" && isNew && p.optString("title").contains("@")
        val loud = (isNew || answer) && !p.optBoolean("deleted")
        send(convID, ev("biz", p), loud = loud, hintText = if (mention) "💬 ${store.myName}: ${p.optString("title").take(120)}" else if (loud) Biz.logLine(p, store.myName, isNew) else null)
    } else synchronized(store) {
        applyBiz(p, me, "") {}
        store.save()
    }
    runCatching { procBridge(p) }
    runCatching { legalBridge(p) }
    runCatching { schoolBridge(p, existing) }
    runCatching { schoolMirror(p, convID) }
    runCatching { schoolStudentChanged(p, existing) }
    // Rent: a payment settles the oldest due charges.
    // School: a fee payment settles the oldest due fees too.
    if (isNew && p.optString("module") in listOf("rent", "admissions") && p.optString("kind") == "payment" && !p.optBoolean("deleted")) {
        var left = p.optDouble("amount", 0.0)
        store.bizList(p.optString("module")).filter { it.parentID == p.optString("parentID") && !it.deleted && it.kind in listOf("charge", "fee") && it.status == "Due" }
            .sortedBy { it.due ?: it.created }.forEach { c ->
                if (c.amount <= left + 0.5) {
                    left -= c.amount
                    val q = JSONObject(c.p.toString()).put("status", "Paid").put("notes", (if (c.s("notes").isEmpty()) "" else c.s("notes") + " · ") + "settled by payment")
                    saveBiz(q, c.conv)
                }
            }
    }
}

fun Sync.deleteBiz(r: Rec) = saveBiz(JSONObject(r.p.toString()).put("deleted", true), r.conv)

internal fun Sync.applyBiz(incoming: JSONObject, from: String, convID: String, sys: (String) -> Unit) {
    var p = incoming
    val isMirror = incoming.optBoolean("mirror")
    val id = p.optString("id")
    if (id.isEmpty()) return
    val personal = convID.isEmpty() || convID.startsWith("s_")
    val conv = if (personal) null else store.convs[convID]
    val at = p.optDouble("at", SwiftDate.now())
    val existing = store.biz[id]
    // 19 Dec 2026: a leaving certificate, once numbered, keeps its number and details — nobody's later edit changes them.
    existing?.p?.optJSONObject("extra")?.takeIf { it.optString(SchoolDocs.LC_NO).isNotEmpty() }?.let { old ->
        val nx = JSONObject((p.optJSONObject("extra") ?: JSONObject()).toString())
        (listOf(SchoolDocs.LC_NO, SchoolDocs.LC_DATE) + SchoolDocs.lcFields).forEach { k -> if (old.has(k)) nx.put(k, old.opt(k)) else nx.remove(k) }
        p = JSONObject(p.toString()).put("extra", nx)
    }
    // Only the school's owner gives a new certificate number; one from anyone else is dropped.
    if (existing?.p?.optJSONObject("extra")?.optString(SchoolDocs.LC_NO).isNullOrEmpty()) p.optJSONObject("extra")?.takeIf { it.optString(SchoolDocs.LC_NO).isNotEmpty() }?.let { nx0 ->
        val owner = attCompany(nx0.optString("company"))?.optString("ownerID").orEmpty()
        if (owner.isNotEmpty() && from != owner) { val nx = JSONObject(nx0.toString()); nx.remove(SchoolDocs.LC_NO); nx.remove(SchoolDocs.LC_DATE); p = JSONObject(p.toString()).put("extra", nx) }
    }
    val r: Rec
    if (existing != null) {
        if (at <= existing.updated) return
        val kind = BizSpecs.spec(existing.module)?.kind(existing.kind)
        val parentOwner = store.biz[existing.parentID]?.owner
        val isOwner = existing.owner == from || parentOwner == from
        val team = conv?.isGroup == true && conv.members.contains(from) && existing.conv == conv.id && !p.optBoolean("deleted")
        val client = existing.subjectID.isNotEmpty() && existing.subjectID == from && !isOwner && (kind?.clientAnswers == true || existing.status == "Reverting")
        // School: a copy for the family. On their phones it comes from the school (they are the linked person or in the family list).
        val famCopy = isMirror && existing.module == "admissions" && from != me && (existing.subjectID == me || SchoolSetup.family(existing).contains(me))
        // One trail connection taken away: also by the owner of either thing it joins, or an admin of its group.
        val cut = existing.module == "trail" && p.optBoolean("deleted") && trailCanCut(existing, from)
        if (!(isOwner || team || client || cut || famCopy)) return
        if (existing.module == "ledger" && p.optString("status") != existing.status) {
            val company = existing.extra("company")
            val allowed = company.isEmpty() || (if (p.optString("status") == "Owner approved") ledgerIsOwner(company, from) else ledgerCanConfirm(company, from))
            if (!allowed) return
        }
        if (client) {
            val keep = JSONObject(existing.p.toString())
            keep.put("status", if (existing.status == "Reverting") (if (p.optString("status") == "Due") "Due" else "Paid") else p.optString("status"))
            if (kind?.clientAnswers == true && p.optString("notes").isNotEmpty()) keep.put("notes", p.optString("notes"))
            keep.put("at", at)
            p = keep
        }
        val st = p.optString("status")
        if (existing.status == "Paid" && st == "Due" && !client) {
            if ((existing.subjectID.isNotEmpty() && existing.subjectID != from) || (conv?.isGroup == true && !isAdmin(conv, from, true))) p.put("status", "Reverting")
        }
        if (existing.module == "bills" && conv?.isGroup == true && !client) {
            val admin = isAdmin(conv, from, false)
            if (!admin && p.optString("status") == "Paid" && existing.status != "Paid") p.put("status", "Approving")
            if (!admin && existing.status == "Approving" && p.optString("status") != "Approving") p.put("status", "Approving")
        }
        if (existing.status == "Reverting" && !client && p.optString("status") == "Due") {
            if (existing.subjectID.isNotEmpty() || (conv?.isGroup == true && !isAdmin(conv, from, true))) p.put("status", "Reverting")
        }
        r = existing
    } else {
        r = Rec(id, if (personal) "" else convID, from, from, System.currentTimeMillis(), p)
        store.biz[id] = r
    }
    // School: a family copy (or a parent's answer in a direct chat) never moves a student's record out of its class group.
    val keepConv = existing != null && existing.module == "admissions" && existing.conv.isNotEmpty() && conv != null && existing.conv != conv.id &&
        (isMirror || (store.conv(existing.conv)?.isGroup == true && !conv.isGroup))
    if (!personal && conv != null && !keepConv) r.conv = conv.id
    p.remove("mirror")
    val wasDeleted = r.deleted
    val old = r.p
    val merged = JSONObject(p.toString())
    if (!merged.has("files") && old.has("files")) merged.put("files", old.get("files"))
    if (!merged.has("extra") && old.has("extra")) merged.put("extra", old.get("extra"))
    // Deleted stays deleted, except when the owner restores it (same as the iPhone).
    if (wasDeleted && !(from == r.owner && !p.optBoolean("deleted"))) merged.put("deleted", true)
    if (wasDeleted && !merged.optBoolean("deleted")) r.deletedBy = ""
    r.p = merged
    r.updated = at
    if (merged.optBoolean("deleted") && !wasDeleted) r.deletedBy = from
    if (!personal && conv != null && !keepConv && !isMirror) {
        val who = if (from == me) "You" else store.name(from)
        val title = merged.optString("title"); val amt = merged.optDouble("amount", 0.0)
        sys(when {
            merged.optString("status") == "Reverting" && existing?.status != "Reverting" -> "↩️ $who wants to move “$title” back to Due — needs approval"
            merged.optString("status") == "Approving" && existing?.status != "Approving" -> "💸 $who paid “$title”${if (amt > 0) " (${money(amt)})" else ""} — waiting for a group admin to approve"
            else -> Biz.logLine(merged, who, existing == null)
        })
        if (merged.optString("module") == "ledger" && from != me) runCatching { store.bizRec(merged.optString("id"))?.let { ledgerFollow(it) } }
        // Trail links, money and comments on a task also go into that task's history.
        if (merged.optString("module") in listOf("trail", "ledger", "talk"))
            listOf(merged.optString("parentID"), merged.optString("subtitle")).filter { it.startsWith("task:") }.forEach { taskHist(it.removePrefix("task:"), Biz.logLine(merged, who, existing == null)) }
    }
}

// MARK: - Builder & Infra

/** BuildData: the f-map plus team, admins, project chat and the person it's about. */
val Rec.d: JSONObject get() = p.optJSONObject("d") ?: JSONObject()
fun Rec.f(k: String): String {
    val v = d.optJSONObject("f")?.optString(k) ?: ""
    // A unit that is only a number ("2" typed in the Unit box of a requirement) is a mistake, not a unit:
    // it showed stock as "2 2". Shown as no unit everywhere (16 Dec 2026).
    if (k == "unit" && (bkind == "material" || bkind == "req") && v.isNotEmpty() && v.trim().toDoubleOrNull() != null) return ""
    return v
}
fun Rec.fnum(k: String) = num(f(k))
val Rec.bkind get() = s("kind")
val Rec.projectID get() = s("projectID")
val Rec.companyID get() = s("companyID")
val Rec.ownerID get() = s("ownerID")
val Rec.team: List<String> get() = d.optJSONArray("team")?.strings() ?: emptyList()
val Rec.admins: List<String> get() = d.optJSONArray("admins")?.strings() ?: emptyList()
val Rec.btitle: String get() = BuildData.title(bkind, d)

object BuildData {
    fun new(f: Map<String, String> = emptyMap()): JSONObject = JSONObject().put("f", JSONObject(f.filterValues { it.isNotEmpty() }))
        .put("files", JSONArray()).put("team", JSONArray()).put("admins", JSONArray()).put("convID", "").put("subjectID", "")
    fun fill(d: JSONObject): JSONObject {
        if (!d.has("f")) d.put("f", JSONObject())
        for (k in listOf("files", "team", "admins")) if (!d.has(k)) d.put(k, JSONArray())
        for (k in listOf("convID", "subjectID")) if (!d.has(k)) d.put(k, "")
        return d
    }
    fun title(kind: String, d: JSONObject): String {
        val f = d.optJSONObject("f") ?: JSONObject()
        fun g(k: String) = f.optString(k)
        return when (kind) {
            "unit" -> listOf(g("wing"), g("number")).filter { it.isNotEmpty() }.joinToString("-")
            "sale" -> g("buyer")
            "payment", "demand", "move", "log" -> g("title").ifEmpty { g("type") }
            else -> g("name")
        }
    }
    fun date(s: String): Long? = s.toDoubleOrNull()?.let { (it * 1000).toLong() }
    fun dateString(ms: Long) = (ms / 1000).toString()
}

/** Turns a stored record back into the iPhone's BuildItem JSON. */
private fun Rec.item(at: Double = p.optDouble("at", SwiftDate.now())): JSONObject = JSONObject()
    .put("id", id).put("kind", bkind).put("companyID", companyID).put("projectID", projectID).put("parentID", s("parentID"))
    .put("status", s("status")).put("ownerID", ownerID).put("deleted", deleted)
    .put("data", E2E.b64(BuildData.fill(JSONObject(d.toString())).toString().toByteArray())).put("at", at)

private fun buildItem(id: String, kind: String, company: String, project: String, parent: String, status: String, owner: String, data: JSONObject, deleted: Boolean = false) =
    JSONObject().put("id", id).put("kind", kind).put("companyID", company).put("projectID", project).put("parentID", parent)
        .put("status", status).put("ownerID", owner).put("deleted", deleted)
        .put("data", E2E.b64(BuildData.fill(data).toString().toByteArray())).put("at", SwiftDate.now())

fun Sync.bChildren(parent: String, kind: String? = null) = store.buildList().filter { it.s("parentID") == parent && !it.deleted && (kind == null || it.bkind == kind) }
fun Sync.bIsAdmin(project: Rec?) = project == null || project.ownerID == me || project.admins.contains(me)

const val REQ_MOVE = "bmov_req_"
const val REQ_ITEM = "bmat_req_"
const val REQ_ASSET = "bass_req_"

fun Sync.bStock(material: Rec): Double {
    val moves = bChildren(material.id, "move")
    // A stock entry the owner's phone made again for a delivered requirement (see reqRepairStock) does not count
    // where the first entry for that requirement is present too.
    val firsts = moves.filter { !it.id.startsWith(REQ_MOVE) }.map { it.f("title") }.toSet()
    return moves.filter { !(it.id.startsWith(REQ_MOVE) && it.f("title") in firsts) }.sumOf { m ->
        val q = m.fnum("qty")
        when (m.f("type")) { "Received", "Returned", "Count correction" -> q; else -> -q }
    }
}

private fun Sync.bSubject(it: JSONObject, data: JSONObject): String {
    data.optString("subjectID").takeIf { it.isNotEmpty() }?.let { return it }
    val p = store.buildRec(it.optString("parentID"))
    return if (p != null && p.bkind in listOf("sale", "party")) p.d.optString("subjectID") else ""
}

/** Team chat (or only this phone for private kinds); the buyer / partner / rehab tenant gets their own copy. */
fun Sync.bSend(items: List<JSONObject>, loud: Boolean = false, preview: String? = null) {
    val first = items.firstOrNull() ?: return
    val data = JSONObject(String(E2E.unb64(first.getString("data"))))
    val kind = first.getString("kind")
    val isProj = kind == "project" || kind == "store"
    val prec = if (isProj) null else store.buildRec(first.optString("projectID"))
    val project = if (isProj) data else prec?.d
    val body = ev("build", JSONObject().put("items", JSONArray(items)))
    val conv = project?.optString("convID").orEmpty()
    val f = data.optJSONObject("f") ?: JSONObject()
    val private = BuildKinds.of(kind).privateKind || (kind == "party" && f.optString("role") in BuildKinds.money)
    val group = store.conv(conv)
    if (private || project == null || conv.isEmpty() || group == null || group.left) {
        synchronized(store) { applyBuild(JSONObject().put("items", JSONArray(items)), me, "") {}; store.save() }
    } else {
        // Everyone the store / project names gets it, whatever this phone's copy of the chat's member list says.
        val named = (project.optJSONArray("team")?.strings().orEmpty() + project.optJSONArray("admins")?.strings().orEmpty() +
            listOf(if (isProj) first.optString("ownerID") else prec?.ownerID.orEmpty())).toSet()
        send(conv, body, loud = loud, hintText = preview, also = named)
    }

    val subject = bSubject(first, data)
    if (subject.isEmpty() || subject == me || kind == "vault" || kind == "company" || store.contacts[subject] == null) return
    val bundle = mutableListOf<JSONObject>()
    store.buildRec(first.optString("projectID"))?.takeIf { kind != "project" }?.let { p ->
        val safe = JSONObject(p.d.toString()).put("team", JSONArray()).put("admins", JSONArray()).put("convID", "").put("files", JSONArray())
        safe.optJSONObject("f")?.remove("budget")
        bundle += buildItem(p.id, "project", p.companyID, p.id, "", p.status, p.ownerID, safe)
    }
    var chain = store.buildRec(first.optString("parentID"))
    while (chain != null && bundle.size < 4) { bundle += chain.item(); chain = store.buildRec(chain.s("parentID")) }
    bundle += items
    val direct = directID(me, subject)
    synchronized(store) { store.convs.getOrPut(direct) { Conv(direct, store.name(subject), listOf(me, subject), updated = System.currentTimeMillis()) } }
    send(direct, ev("build", JSONObject().put("items", JSONArray(bundle))), loud = loud,
        hintText = if (loud) preview ?: "🏗️ ${store.myName} updated your ${BuildKinds.of(kind).label.lowercase()}" else null)
}

/** [id]: a record that must be the same on every phone that may write it (stock added from a requirement). */
fun Sync.bSave(kind: String, existing: Rec?, company: String, project: String, parent: String = "", status: String, data: JSONObject, loud: Boolean = false, id: String? = null): String {
    val fixed = id
    val id = existing?.id ?: fixed ?: ("b${kind.take(3)}_" + newID())
    val owner = existing?.ownerID ?: store.buildRec(project)?.ownerID ?: me
    val it = buildItem(id, kind, company, project, parent, status, owner, data)
    val isNew = existing == null
    bSend(listOf(it), loud = loud || isNew && kind in listOf("sale", "payment", "demand", "test", "approval", "dispute", "inspection"),
        preview = if (isNew) "🏗️ ${BuildKinds.of(kind).label}: ${BuildData.title(kind, data)}" else null)
    return id
}

fun Sync.bDelete(r: Rec) {
    bSend(listOf(buildItem(r.id, r.bkind, r.companyID, r.projectID, r.s("parentID"), r.status, r.ownerID, JSONObject(r.d.toString()), deleted = true)))
    for (c in bChildren(r.id)) if (c.bkind in listOf("move", "log", "payment", "demand")) bDelete(c)
}

fun Sync.bSetStatus(r: Rec, status: String) = bSave(r.bkind, r, r.companyID, r.projectID, r.s("parentID"), status, JSONObject(r.d.toString()))

fun Sync.bCreateCompany(f: Map<String, String>): String {
    val id = "bcom_" + newID()
    synchronized(store) {
        applyBuild(JSONObject().put("items", JSONArray().put(buildItem(id, "company", id, "", "", "", me, BuildData.new(f)))), me, "") {}
        store.save()
    }
    return id
}

fun Sync.bCreateProject(company: String, f: Map<String, String>, team: List<String>, admins: List<String>): String {
    val d = BuildData.new(f).put("team", JSONArray(team)).put("admins", JSONArray(admins))
    if (team.isNotEmpty()) d.put("convID", createGroup("${f["name"]} · Project", team))
    return bSave("project", null, company, "", "", "Planning", d, loud = true)
}

fun Sync.bSaveProject(r: Rec, f: Map<String, String>, team: List<String>, admins: List<String>, status: String) {
    val d = JSONObject(r.d.toString()).put("f", JSONObject(f.filterValues { it.isNotEmpty() })).put("team", JSONArray(team)).put("admins", JSONArray(admins))
    val g = store.conv(d.optString("convID"))
    if (g != null) { val add = team.filter { it !in g.members }; if (add.isNotEmpty()) addMembers(g.id, add) }
    else if (team.isNotEmpty()) d.put("convID", createGroup("${f["name"]} · Project", team))
    bSave("project", r, r.companyID, "", "", status, d)
}

/** Units for every wing × floor of a building. */
fun Sync.bGenerateUnits(b: Rec, perFloor: Int, type: String, carpet: String, price: String, fromFloor: Int, toFloor: Int, names: List<String> = emptyList()) {
    val wings = b.f("wings").split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("") }
    val existing = bChildren(b.id, "unit").map { it.btitle }.toSet()
    val items = mutableListOf<JSONObject>()
    // My own names: one unit per name in each wing (no floor numbering).
    if (names.isNotEmpty()) for (w in wings) for (name in names) {
        val d = BuildData.new(mapOf("wing" to w, "number" to name, "type" to type, "carpet" to carpet, "price" to price))
        if (BuildData.title("unit", d) in existing) continue
        items += buildItem("bun_" + newID(), "unit", b.companyID, b.projectID, b.id, "Available", b.ownerID, d)
    }
    if (names.isEmpty()) for (w in wings) for (fl in fromFloor..maxOf(fromFloor, toFloor)) for (n in 1..maxOf(1, perFloor)) {
        val number = if (fl == 0) "G0$n" else "$fl${"%02d".format(n)}"
        val d = BuildData.new(mapOf("wing" to w, "floor" to "$fl", "number" to number, "type" to type, "carpet" to carpet, "price" to price))
        if (BuildData.title("unit", d) in existing) continue
        items += buildItem("bun_" + newID(), "unit", b.companyID, b.projectID, b.id, "Available", b.ownerID, d)
    }
    items.chunked(40).forEach { bSend(it) }
}

/** Instalments for a sale from the payment-plan stages. */
fun Sync.bAddPlan(sale: Rec, stages: List<Pair<String, Double>>) {
    val value = sale.fnum("value")
    if (value <= 0) return
    val items = stages.map { (t, pct) ->
        buildItem("bdem_" + newID(), "demand", sale.companyID, sale.projectID, sale.id, "Due", sale.ownerID,
            BuildData.new(mapOf("title" to t, "percent" to "$pct", "amount" to "%.0f".format(value * pct / 100))))
    }
    bSend(items, loud = true, preview = "🧾 Payment schedule for unit ${store.buildRec(sale.s("parentID"))?.btitle ?: ""}")
}

internal fun Sync.applyBuild(payload: JSONObject, from: String, convID: String, sys: (String) -> Unit) {
    val arr = payload.optJSONArray("items") ?: return
    val items = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.sortedBy { if (it.optString("kind") in listOf("project", "store")) 0 else 1 }
    val local = convID.isEmpty() || convID.startsWith("s_")
    for (it in items) {
        val id = it.optString("id")
        if (id.isEmpty()) continue
        val at = it.optDouble("at", 0.0)
        val existing = store.build[id]
        if (existing != null && at <= existing.updated) continue
        if (existing != null && existing.ownerID.isNotEmpty() && existing.ownerID != it.optString("ownerID")) continue
        val incoming = runCatching { JSONObject(String(E2E.unb64(it.optString("data")))) }.getOrElse { JSONObject() }
        val kind = it.optString("kind")
        // 14 Dec 2026, same as the iPhone: a store is a project too (its admins may change it), and whoever is in the
        // store's / project's own team chat is in its team even where this phone's copy of the team list is behind.
        val isProj = kind == "project" || kind == "store"
        val project = if (isProj) (existing?.d ?: incoming) else store.build[it.optString("projectID")]?.d
        val isOwner = from == it.optString("ownerID")
        val isAdmin = isOwner || (project?.optJSONArray("admins")?.strings()?.contains(from) ?: false)
        val teamChat = project?.optString("convID").orEmpty()
        val inTeamChat = teamChat.isNotEmpty() && teamChat == convID && store.convs[convID]?.members?.contains(from) == true
        val isTeam = isAdmin || (project?.optJSONArray("team")?.strings()?.contains(from) ?: false) || inTeamChat
        val allowed = when {
            isProj -> if (existing == null) isOwner else isAdmin
            it.optString("projectID").isEmpty() -> isOwner
            else -> if (BuildKinds.adminOnly(kind)) isAdmin else isTeam
        }
        if (!allowed) continue
        val oldStatus = existing?.status
        val wasDeleted = existing?.deleted ?: false
        val p = JSONObject(it.toString()).apply { remove("data"); put("d", BuildData.fill(incoming)) }
        val r = existing ?: Rec(id, if (local) "" else convID, it.optString("ownerID"), from, System.currentTimeMillis(), p)
        store.build[id] = r
        r.p = p; r.owner = it.optString("ownerID"); r.updated = at
        if (!local) buildLine(r, existing == null, oldStatus, wasDeleted, from)?.let(sys)
    }
}

private fun Sync.buildLine(r: Rec, isNew: Boolean, oldStatus: String?, wasDeleted: Boolean, from: String): String? {
    val who = if (from == me) "You" else store.name(from)
    val k = BuildKinds.of(r.bkind)
    val t = r.btitle
    if (r.deleted) return if (wasDeleted) null else "🗑️ $who deleted ${k.label.lowercase()} “$t”"
    val parent = store.build[r.s("parentID")]
    val pt = parent?.btitle ?: ""
    val changed = oldStatus != r.status
    return when (r.bkind) {
        "company" -> null
        "project" -> if (isNew) "🏗️ $who set up project “$t”" else if (changed) "🏗️ “$t” is now ${r.status}" else null
        "unit" -> if (!isNew && changed) "🏠 Unit $t: ${r.status}" else null
        "sale" -> if (isNew) "🤝 $who booked unit $pt for $t" else if (changed) "🤝 $t · unit $pt: ${r.status}" else null
        "payment" -> { val amt = money(r.fnum("amount")); if (isNew) "💰 $who recorded $amt from $pt — ${r.f("title")}" else if (changed) "💰 Payment $amt ${r.status.lowercase()}" else null }
        "demand" -> if (isNew) "🧾 Demand: ${r.f("title")} ${money(r.fnum("amount"))} for $pt" else if (changed) "🧾 ${r.f("title")} marked ${r.status}" else null
        "move" -> if (isNew) "📦 $who: ${r.f("type")} ${r.f("qty")} ${parent?.f("unit") ?: ""} $pt${if (r.f("where").isEmpty()) "" else " → ${r.f("where")}"}" else null
        "log" -> if (isNew) "🚜 $who logged $pt: ${r.f("title")}" else null
        "test" -> if (isNew) "🧪 $who added test “$t” (${r.f("where")})" else if (changed) (if (r.status == "Fail") "❌ Test failed: $t — ${r.f("where")}" else "🧪 $t: ${r.status}") else null
        "approval" -> if (isNew) "📜 $who added approval “$t” — ${r.status}" else if (changed) (if (r.status == "Approved") "✅ Approved: $t" else "📜 $t: ${r.status}") else null
        "progress" -> if (isNew) "📸 Site report by $who: $t" else null
        else -> if (isNew) "${if (r.bkind == "dispute") "⚠️" else "➕"} $who added ${k.label.lowercase()} “$t”" else if (changed && r.status.isNotEmpty()) "✏️ “$t”: ${r.status}" else null
    }
}

/** Once per phone after the 14 Dec 2026 fix: sends again, with their original times, the stock / builder records of the
 *  last 45 days that this phone holds, so entries other phones refused before the fix now arrive. A phone that already
 *  has a record ignores the copy. */
fun Sync.bResendRecentOnce() {
    if (store.pref("build.resent.1") == "1") return
    store.setPref("build.resent.1", "1")
    val since = SwiftDate.now() - 45 * 86_400.0
    val all = store.buildList()
    var sent = 0
    for (p in all.filter { (it.bkind == "project" || it.bkind == "store") && !it.deleted }) {
        val conv = p.d.optString("convID")
        val group = store.conv(conv)
        if (conv.isEmpty() || group == null || group.left) continue
        val named = (p.d.optJSONArray("team")?.strings().orEmpty() + p.d.optJSONArray("admins")?.strings().orEmpty() + listOf(p.ownerID)).toSet()
        val batch = mutableListOf<JSONObject>(); var size = 0
        fun flush() {
            if (batch.isEmpty()) return
            runCatching { send(conv, ev("build", JSONObject().put("items", JSONArray(batch.toList()))), also = named) }
            sent += batch.size; batch.clear(); size = 0
        }
        for (r in all.filter { it.projectID == p.id && it.id != p.id && it.updated > since && !BuildKinds.of(it.bkind).privateKind }) {
            val it = r.item(r.updated); val n = it.optString("data").length + 300
            if (size + n > 200_000 || batch.size >= 40) flush()
            batch += it; size += n
        }
        flush()
    }
    if (sent > 0) CrashReport.crumb("stock/builder: sent $sent recent records again")
}


/**
 * School & college (same as the iPhone's School.bridge): a fee payment goes into the school's Finance (received);
 * a result of Passed / Promoted moves the student to the next standard or year (or Passed out); "Promoted with KT"
 * adds the KT subjects to follow up.
 */
fun Sync.schoolBridge(p: JSONObject, existing: Rec?) {
    if (p.optString("module") != "admissions") return
    val student = store.bizRec(p.optString("parentID")) ?: return
    when (p.optString("kind")) {
        "payment" -> {
            var book = student.extra("company")
            if (book.isEmpty() || attCompany(book)?.let { isStaff(it, me) } != true) book = "personal"
            val id = "fin_sf_" + p.optString("id")
            val old = store.finList().firstOrNull { it.id == id }
            val amount = p.optDouble("amount", 0.0).let { if (it.isNaN()) 0.0 else it }
            val d = old?.d?.let { JSONObject(it.toString()) } ?: JSONObject()
            d.put("title", "Fees — " + student.title).put("party", student.title).put("reference", p.optString("notes"))
            p.optString("subtitle").takeIf { it.isNotEmpty() }?.let { d.put("mode", it) }
            val date = p.optDoubleOrNull("date")?.let { SwiftDate.toMillis(it) } ?: System.currentTimeMillis()
            finSave(old, book, date, amount, "in", "paid", "Fees received", d, deleted = p.optBoolean("deleted") || amount == 0.0, id = id)
        }
        // 19 Dec 2026: a fee still to be paid (class fees put on at admission, or added by hand) shows in the school's
        // Finance as money due in; once it is Paid (the payment itself goes in as received) or deleted, the due line goes.
        "fee" -> {
            var book = student.extra("company")
            if (book.isEmpty() || attCompany(book)?.let { isStaff(it, me) } != true) book = "personal"
            val id = "fin_sfd_" + p.optString("id")
            val old = store.finList().firstOrNull { it.id == id }
            val amount = p.optDouble("amount", 0.0).let { if (it.isNaN()) 0.0 else it }
            val open = p.optString("status") == "Due" && !p.optBoolean("deleted") && amount > 0
            if (!open && old == null) return
            val d = old?.d?.let { JSONObject(it.toString()) } ?: JSONObject()
            d.put("title", "Fees due — " + student.title + p.optString("subtitle").let { if (it.isEmpty()) "" else " ($it)" }).put("party", student.title)
                .put("reference", p.optString("title"))
            val date = (p.optDoubleOrNull("due") ?: p.optDoubleOrNull("date"))?.let { SwiftDate.toMillis(it) } ?: System.currentTimeMillis()
            finSave(old, book, date, amount, "in", "due", "Fees", d, deleted = !open, id = id)
        }
        "result" -> {
            val st = p.optString("status")
            if (p.optBoolean("deleted") || existing?.status == st) return
            if (st !in School.movesUp && st != "Passed out") return
            val type = student.s("subtitle")
            val now = student.extra("Standard / year").ifEmpty { p.optString("title") }
            val next = if (st == "Passed out") "" else School.next(type, now)
            val sp = JSONObject(student.p.toString())
            val x = sp.optJSONObject("extra") ?: JSONObject()
            if (next.isEmpty()) sp.put("status", "Passed out") else { x.put("Standard / year", next); if (student.status !in listOf("Studying", "Admitted")) sp.put("status", "Studying") }
            sp.put("extra", x)
            saveBiz(sp, student.conv)
            if (st == "Promoted with KT (ATKT)") p.optJSONObject("extra")?.optString("KT subjects").orEmpty().split(",", ";", "\n").map { it.trim() }.filter { it.isNotEmpty() }.forEach { sub ->
                saveBiz(Biz.new("admissions", "kt", student.id).put("subjectID", student.subjectID).put("title", sub).put("subtitle", now).put("status", "Pending"), student.conv)
            }
        }
    }
}
/** Mark sheet and fee statement as plain lines (Android PDF); the PC draws them as tables. */
object SchoolPaper {
    fun head(s: Rec) = listOf(s.title, listOf(s.s("subtitle"), s.extra("Standard / year"), s.extra("Division").let { if (it.isEmpty()) "" else "Div $it" }).filter { it.isNotEmpty() }.joinToString(" · "),
        listOf("GR no. " + s.extra("GR no."), "Roll no. " + s.extra("Roll no."), s.extra("Academic year")).filter { !it.endsWith(" ") && it.isNotEmpty() }.joinToString(" · "),
        listOf(s.extra("Board / university"), s.extra("Examining body")).filter { it.isNotEmpty() }.joinToString(" · "), "")
    fun marksheet(s: Rec, kids: List<Rec>): List<String> {
        val marks = kids.filter { it.kind == "marks" && !it.deleted }
        val out = head(s).toMutableList()
        if (marks.isEmpty()) out += "No marks entered yet."
        for ((exam, list) in marks.groupBy { it.title.ifEmpty { "Exam" } }) {
            out += "## $exam"
            var got = 0.0; var max = 0.0
            list.sortedBy { it.s("subtitle") }.forEach { m ->
                val outOf = num(m.extra("Out of")); got += m.amount; max += outOf
                out += "${m.s("subtitle").ifEmpty { "Subject" }}: ${fmtMarks(m.amount)}" + (if (outOf > 0) " / ${fmtMarks(outOf)}" else "") +
                    (if (m.extra("Grade").isNotEmpty()) "  · Grade ${m.extra("Grade")}" else "") + (if (m.status.isNotEmpty()) "  · ${m.status}" else "")
            }
            out += "Total: ${fmtMarks(got)}" + (if (max > 0) " / ${fmtMarks(max)}  (" + "%.1f".format(got * 100 / max) + "%)" else "")
        }
        kids.filter { it.kind == "result" && !it.deleted }.sortedBy { it.date ?: it.created }.forEach { r ->
            out += ""; out += "Result ${r.title}: ${r.status}" + r.extra("Percentage / CGPA").let { if (it.isEmpty()) "" else " · $it" } + r.extra("KT subjects").let { if (it.isEmpty()) "" else " · KT: $it" }
        }
        out += ""; out += "Class teacher: ______________     Principal: ______________"
        return out
    }
    fun fees(s: Rec, kids: List<Rec>): List<String> {
        val fees = kids.filter { it.kind == "fee" && !it.deleted }; val pays = kids.filter { it.kind == "payment" && !it.deleted }
        val out = head(s).toMutableList()
        out += "## Fees"
        fees.sortedBy { it.due ?: it.created }.forEach { f -> out += "${f.s("subtitle")} ${f.title}: ${money(f.amount)} · ${f.status}" + (f.due?.let { " · due ${dateText(it)}" } ?: "") }
        out += "## Payments"
        pays.sortedBy { it.date ?: it.created }.forEach { p -> out += "${p.date?.let { dateText(it) } ?: ""}: ${money(p.amount)} · ${p.s("subtitle")}" + (if (p.s("notes").isEmpty()) "" else " · Receipt ${p.s("notes")}") }
        out += ""; out += "Total fees ${money(fees.sumOf { it.amount })} · Paid ${money(pays.sumOf { it.amount })} · Due ${money(fees.filter { it.status == "Due" }.sumOf { it.amount })}"
        return out
    }
    fun fmtMarks(v: Double) = if (v % 1.0 == 0.0) "%.0f".format(v) else "%.1f".format(v)
}


// MARK: Law — matter disposed of = the matter is closed (24 Dec 2026), same as the iPhone.

object LawDispose {
    val results = listOf("Allowed", "Partly allowed", "Dismissed", "Decreed", "Withdrawn", "Settled / compromise", "Disposed with directions", "Transferred", "Abated", "Other")
    const val ON = "Disposed on"; const val HOW = "Disposal"; const val NOTE = "Disposal note"
    private fun iso() = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    fun isoDay(ms: Long): String = iso().format(java.util.Date(ms))
    fun day(s: String): String = runCatching { java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(iso().parse(s)!!) }.getOrDefault(s)
    /** "Allowed · 24 Dec 2026" */
    fun line(m: Rec): String = listOf(m.extra(HOW), m.extra(ON).let { if (it.isEmpty()) "" else day(it) }).filter { it.isNotEmpty() }.joinToString(" · ")
}

/** Closes the matter: stage Disposed with the date, how it ended and a note; dates still ahead are marked not needed. */
fun Sync.lawDispose(m: Rec, hearings: List<Rec>, onMs: Long, how: String, note: String) {
    val p = JSONObject(m.p.toString()).put("status", "Disposed")
    val x = p.optJSONObject("extra") ?: JSONObject().also { p.put("extra", it) }
    x.put(LawDispose.ON, LawDispose.isoDay(onMs)).put(LawDispose.HOW, how)
    if (note.isBlank()) x.remove(LawDispose.NOTE) else x.put(LawDispose.NOTE, note.trim())
    saveBiz(p, m.conv)
    val today = System.currentTimeMillis() - System.currentTimeMillis() % 86_400_000L - 86_400_000L
    hearings.filter { it.status == "Upcoming" && !it.deleted && ((it.due ?: it.date) ?: 0L) >= today }.forEach { h ->
        val n = h.s("notes")
        saveBiz(JSONObject(h.p.toString()).put("status", "Done").put("notes", (if (n.isEmpty()) "" else n + "\n") + "Not needed — matter disposed of."), h.conv)
    }
}

/** A matter that is restored, remanded or taken up again: back to Pending; the earlier disposal stays in the notes. */
fun Sync.lawReopen(m: Rec) {
    val p = JSONObject(m.p.toString()).put("status", "Pending")
    val was = LawDispose.line(m)
    if (was.isNotEmpty()) { val n = m.s("notes"); p.put("notes", (if (n.isEmpty()) "" else n + "\n") + "Earlier disposed of: $was. Reopened " + LawDispose.day(LawDispose.isoDay(System.currentTimeMillis())) + ".") }
    p.optJSONObject("extra")?.let { it.remove(LawDispose.ON); it.remove(LawDispose.HOW); it.remove(LawDispose.NOTE) }
    saveBiz(p, m.conv)
}
