package com.jondhale.iteam

import org.json.JSONObject

// Moved out of Trail.kt (20 Dec 2026) so the PC shares the same Trail, money-ledger and task-history rules.

/**
 * 🔗 Trail and 💰 Money ledger on any record (same data and rules as the iPhone, Trail.swift).
 * Trail: meeting —— task —— legal matter. Ledger: advance / payment / refund (both ways) / cancellation charge / credit;
 * an entry is only a claim until Accounts (or the owner) confirms it. Both ride on the shared record engine
 * (module "trail" / "ledger"), synced in the chat of the record they belong to.
 */
object Trail {
    fun type(key: String) = key.substringBefore(":")
    fun id(key: String) = key.substringAfter(":")
    fun label(key: String) = when (type(key)) { "task" -> "Task"; "meeting" -> "Meeting"; "req" -> "Requirement"; "build" -> "Builder"; "crm" -> "Lead"; "gym" -> "Gym member"; "fin" -> "Money entry"; else -> "Record" }
    fun icon(key: String) = when (type(key)) { "task" -> "☑️"; "meeting" -> "👥"; "req" -> "📦"; "build" -> "🏗️"; "crm" -> "🤝"; "gym" -> "🏋️"; "fin" -> "💰"; else -> "📁" }

    data class Kind(val id: String, val title: String, val sign: Int, val category: String)
    val kinds = listOf(
        Kind("advanceOut", "Advance paid", -1, "Advance"), Kind("payOut", "Payment made", -1, "Payment"),
        Kind("refundIn", "Refund received back", 1, "Refund"), Kind("advanceIn", "Advance received", 1, "Advance"),
        Kind("payIn", "Payment received", 1, "Payment"), Kind("refundOut", "Refund paid back", -1, "Refund"),
        Kind("cancelFee", "Cancellation charge", 0, "Cancellation"), Kind("credit", "Kept as credit (no refund)", 0, "Credit"))
    fun kind(id: String) = kinds.firstOrNull { it.id == id }
    val modes = listOf("Cash", "UPI", "Bank", "Cheque", "Card", "RTGS", "NEFT")
}

fun Sync.trailExists(key: String): Boolean = when (Trail.type(key)) {
    "task" -> store.task(Trail.id(key)) != null
    "meeting" -> runCatching { x("meet", Trail.id(key)) != null }.getOrDefault(false)
    "req", "build" -> store.buildRec(Trail.id(key)) != null
    "crm" -> runCatching { misc("crml", Trail.id(key)) != null }.getOrDefault(false)
    "gym" -> runCatching { misc("gymm", Trail.id(key)) != null }.getOrDefault(false)
    "fin" -> store.finList().any { it.id == Trail.id(key) && !it.deleted }
    else -> store.bizRec(Trail.id(key)) != null
}

fun Sync.trailConnect(from: String, fromTitle: String, to: String, toTitle: String, convID: String) {
    if (from == to) return
    val p = Biz.new("trail", "link", from).put("id", "trl_" + newID()).put("subtitle", to).put("title", "$fromTitle → $toTitle")
        .put("date", SwiftDate.now()).put("extra", JSONObject().put("fromTitle", fromTitle).put("toTitle", toTitle).put("byName", store.myName))
    saveBiz(p, convID)
}

/** Who made the thing behind a trail key ("" when it is not on this phone, or has no single owner). */
fun Sync.trailOwner(key: String): String = when (Trail.type(key)) {
    "task" -> store.task(Trail.id(key))?.p?.optString("createdBy") ?: ""
    "meeting" -> runCatching { x("meet", Trail.id(key))?.owner }.getOrNull() ?: ""
    "req", "build" -> store.buildRec(Trail.id(key))?.owner ?: ""
    "crm" -> runCatching { misc("crml", Trail.id(key))?.owner }.getOrNull() ?: ""
    "gym" -> ""
    "fin" -> store.finList().firstOrNull { it.id == Trail.id(key) }?.let { it.s("by").ifEmpty { it.owner } } ?: ""
    else -> store.bizRec(Trail.id(key))?.owner ?: ""
}

/** May this person take this one connection away? The person who made it, the owner of either thing it joins, or an
 *  admin of the group it lives in (same rule as the iPhone; checked on every phone that receives the change). */
fun Sync.trailCanCut(link: Rec, user: String): Boolean {
    if (link.owner == user) return true
    if (trailOwner(link.s("parentID")) == user || trailOwner(link.s("subtitle")) == user) return true
    val c = store.convs[link.conv] ?: return false
    return c.isGroup && (c.owner == user || c.admins.contains(user))
}

/** Takes ONE connection away; it stays listed as "Disconnected by … · date" for everyone in that chat. */
fun Sync.trailCut(link: Rec) {
    val p = JSONObject(link.p.toString()).put("deleted", true).put("at", SwiftDate.now())
    val x = p.optJSONObject("extra") ?: JSONObject()
    x.put("cut", "1").put("cutBy", me).put("cutByName", store.myName).put("cutAt", SwiftDate.now().toString())
    saveBiz(p.put("extra", x), link.conv)
}

fun Sync.ledgerCanConfirm(company: String, user: String): Boolean {
    val c = store.attRec(company)?.d ?: return true
    if (isStaff(c, user)) return true
    return c.roles().any { it.optString("userID") == user && it.optString("title").contains("account", true) && roleState(it, company).isEmpty() }
}
fun Sync.ledgerIsOwner(company: String, user: String) = store.attRec(company)?.d?.optString("ownerID") == user
fun Sync.ledgerNeedsOwner(r: Rec): Boolean {
    if (r.kind !in listOf("refundOut", "refundIn") || r.status != "Claimed") return false
    val limit = store.attRec(r.extra("company"))?.d?.optDouble("refundLimit", 0.0) ?: 0.0
    return !limit.isNaN() && limit > 0 && r.amount > limit
}

fun Sync.ledgerAdd(key: String, title: String, convID: String, company: String, kind: String, amount: Double, mode: String, ref: String, note: String) {
    val p = Biz.new("ledger", kind, key).put("id", "ldg_" + newID()).put("title", title).put("amount", amount).put("date", SwiftDate.now())
        .put("status", "Claimed").put("notes", note)
        .put("extra", JSONObject().put("company", company).put("mode", mode).put("ref", ref).put("byName", store.myName))
    saveBiz(p, convID)
}

fun Sync.ledgerDecide(r: Rec, status: String, proof: String = "") {
    val p = JSONObject(r.p.toString())
    val x = p.optJSONObject("extra") ?: JSONObject()
    when (status) {
        "Confirmed" -> { x.put("confirmedBy", store.myName).put("confirmedAt", dateText(System.currentTimeMillis())); if (proof.isNotEmpty()) x.put("proof", proof) }
        "Owner approved" -> x.put("approvedBy", store.myName)
        "Rejected" -> x.put("rejectedBy", store.myName)
    }
    p.put("extra", x).put("status", status)
    saveBiz(p, r.conv)
    val k = Trail.kind(r.kind) ?: return
    if (status != "Confirmed" || k.sign == 0) return
    val company = x.optString("company")
    val d = JSONObject().put("title", "${k.title} — ${r.title}").put("party", "").put("note", r.s("notes")).put("mode", x.optString("mode", "Cash"))
        .put("reference", listOf(x.optString("ref"), proof).filter { it.isNotEmpty() }.joinToString(" · ")).put("chequeNo", "").put("chequeBank", "").put("chequeStatus", "")
        .put("repeatRule", "none").put("files", org.json.JSONArray()).put("approver", "").put("decidedBy", me).put("decisionNote", "").put("bankMatched", false).put("target", 0).put("goalID", "")
    // Same id as the iPhone ("fin_" + the entry's id), so deleting the entry can find its Finance entry.
    finSave(null, company.ifEmpty { "personal" }, System.currentTimeMillis(), r.amount, if (k.sign > 0) "in" else "out", "paid", k.category, d, id = "fin_" + r.id)
}

// ---- Delete a money entry: kept in the record's archive (15 Dec 2026), same rules as the iPhone

private fun Sync.ledgerFinance(id: String): Rec? = store.finList().firstOrNull { it.id == "fin_$id" }
private fun Sync.finMine(f: Rec): Boolean = f.s("by").ifEmpty { f.owner } == me || f.s("book") == "personal" || store.attRec(f.s("book"))?.d?.optString("ownerID") == me

/** Why this entry cannot be deleted here, or null when it can. */
fun Sync.ledgerDeleteBlock(r: Rec): String? {
    if (r.owner != me) return "Only ${r.extra("byName").ifEmpty { store.name(r.owner) }}, who entered it, can delete it."
    val f = ledgerFinance(r.id)
    if (r.status == "Confirmed" && f != null && !f.deleted && !finMine(f)) return "It is already confirmed and in Finance. Ask Accounts or the owner to delete it in Finance first."
    return null
}

/** Nothing is erased: the entry moves to "Deleted entries" under the record, with who and when, and can be restored. */
fun Sync.ledgerDelete(r: Rec) {
    if (ledgerDeleteBlock(r) != null) return
    val p = JSONObject(r.p.toString())
    val x = p.optJSONObject("extra") ?: JSONObject()
    x.put("deletedBy", store.myName).put("deletedAt", dateText(System.currentTimeMillis()))
    p.put("extra", x).put("deleted", true).put("at", SwiftDate.now())
    saveBiz(p, r.conv)
    ledgerFinance(r.id)?.let { f -> if (!f.deleted && finMine(f)) finDelete(f) }
}

fun Sync.ledgerRestore(r: Rec) {
    if (r.owner != me) return
    val p = JSONObject(r.p.toString())
    val x = p.optJSONObject("extra") ?: JSONObject()
    x.remove("deletedBy"); x.remove("deletedAt"); x.put("restoredBy", store.myName)
    p.put("extra", x).put("deleted", false).put("at", SwiftDate.now())
    saveBiz(p, r.conv)
    if (r.status == "Confirmed") ledgerFinance(r.id)?.let { f -> if (f.deleted && finMine(f)) finUndelete(f) }
}

private fun Sync.finUndelete(f: Rec) = finSave(f, f.s("book"), f.finDate, f.amount, f.s("direction"), f.status, f.s("category"), JSONObject(f.d.toString()), deleted = false, kind = f.s("kind"))

/** A deleted (or restored) money entry arrived from its author: the phone that put it into Finance follows. */
fun Sync.ledgerFollow(r: Rec) {
    if (r.module != "ledger" || r.status != "Confirmed") return
    val f = ledgerFinance(r.id) ?: return
    if (f.s("by").ifEmpty { f.owner } != me) return
    if (r.deleted && !f.deleted) finDelete(f) else if (!r.deleted && f.deleted) finUndelete(f)
}

/** One line in a task's own history (kept on this phone; every phone builds the same history from the same events). */
fun Sync.taskHist(taskID: String, text: String, at: Long = System.currentTimeMillis()) {
    if (taskID.isEmpty()) return
    val k = "tasklog.$taskID"
    val arr = runCatching { org.json.JSONArray(store.pref(k, "[]")) }.getOrDefault(org.json.JSONArray())
    arr.put(JSONObject().put("t", text.replace(" You ", " ${store.myName} ")).put("at", at))
    while (arr.length() > 400) arr.remove(0)
    store.setPrefQuiet(k, arr.toString())
}
