package com.jondhale.iteam

import org.json.JSONArray
import org.json.JSONObject

// Stock Pro's rules, shared by Android and the PC (20 Dec 2026: moved out of StockPro.kt, which mixed them with
// Android screens, so the PC runs the same requirement flow, stock checks and dead stock register as the phones).

object ReqFlow {
    val stages = listOf("Procurement", "Vendor & supply", "Accounts", "Delivery", "Check & add to stock")
    const val done = "Completed"; const val cancelled = "Cancelled"; const val points = 1
    val roleFor = listOf("Procurement officer", "Vendor & supply manager", "Accounts officer", "Vendor & supply manager", "Stockist")
    val actions = listOf("Approve for purchase", "Vendor finalised", "Payment done", "Delivered at store", "Check & add to stock")
    fun index(status: String) = if (status == done) stages.size else stages.indexOf(status).coerceAtLeast(0)
    fun isOpen(r: Rec) = r.status != done && r.status != cancelled
    fun since(r: Rec): Long { val i = index(r.status); return BuildData.date(r.f(if (i == 0) "t_r" else "t_${i - 1}")) ?: r.created }
    fun waitingDays(r: Rec) = ((System.currentTimeMillis() - since(r)) / 86_400_000L).toInt().coerceAtLeast(0)
}

val companyRolePresets = listOf("CEO", "Owner", "Director", "Manager", "Accounts officer", "Stockist", "Procurement officer", "Vendor & supply manager",
    "Librarian", "Engineer", "Doctor", "Sales person", "Admission officer", "HR", "Pet caretaker", "Grievance / complaint officer", "Backup accounts officer", "HR officer")

private val voiceUnits = setOf("bag", "bags", "kg", "kilo", "kilos", "gram", "grams", "litre", "litres", "liter", "liters", "nos", "piece", "pieces", "box", "boxes", "packet", "packets",
    "ton", "tons", "tonne", "metre", "meter", "meters", "feet", "foot", "dozen", "bundle", "bundles", "roll", "rolls", "bottle", "bottles", "truck", "brass",
    "पोती", "पोते", "बॅग", "बैग", "किलो", "लिटर", "लीटर", "नग", "डझन", "दर्जन", "पेटी", "बॉक्स", "पाकीट", "पैकेट", "टन", "मीटर", "फूट", "बंडल", "बाटली", "बोतल", "ब्रास")
private val voiceDrop = setOf("of", "need", "needed", "want", "please", "require", "required", "received", "हवे", "हवी", "हवा", "पाहिजे", "चाहिए", "चाहिये")

/** "50 bags cement" / "सिमेंट 50 पोती" → (item, quantity, unit). */
fun voiceRequirement(text: String): Triple<String, String, String> {
    val clean = text.map { c -> if (c in '०'..'९') ('0' + (c - '०')) else c }.joinToString("")
    val words = clean.split(" ").filter { it.isNotBlank() }.toMutableList()
    var qty = ""; var unit = ""
    words.indexOfFirst { it.replace(",", "").toDoubleOrNull() != null }.takeIf { it >= 0 }?.let { qty = words[it].replace(",", ""); words.removeAt(it) }
    words.indexOfFirst { it.lowercase() in voiceUnits }.takeIf { it >= 0 }?.let { unit = words[it].lowercase(); words.removeAt(it) }
    val name = words.filter { it.lowercase() !in voiceDrop }.joinToString(" ").replaceFirstChar { it.uppercase() }
    return Triple(name, qty, unit)
}

fun JSONObject.roles(): List<JSONObject> = optJSONArray("roles")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()

internal fun JSONObject.fset(k: String, v: String): JSONObject { if (!has("f")) put("f", JSONObject()); getJSONObject("f").put(k, v); return this }
internal fun JSONObject.fget(k: String) = optJSONObject("f")?.optString(k).orEmpty()

fun Sync.reqOwner(r: Rec): String {
    val i = ReqFlow.index(r.status)
    r.f("o_$i").takeIf { it.isNotEmpty() }?.let { return it }
    val role = ReqFlow.roleFor.getOrNull(i) ?: return ""
    // A role counts only once the person has accepted it.
    return attCompany(r.companyID)?.roles()?.firstOrNull { it.optString("title") == role && it.optString("userID").isNotEmpty() && roleState(it, r.companyID).isEmpty() }?.optString("userID").orEmpty()
}
fun Sync.reqCanAct(r: Rec): Boolean {
    if (!ReqFlow.isOpen(r)) return false
    val o = reqOwner(r)
    return o.isEmpty() || o == me || bIsAdmin(store.buildRec(r.projectID)) || (attCompany(r.companyID)?.let { isStaff(it, me) } ?: false)
}

fun Sync.reqRaise(store0: Rec, item: Rec?, d: JSONObject, actor: String = me, actorName: String = store.myName): String {
    if (item != null) { d.fset("itemID", item.id); if (d.fget("name").isEmpty()) d.fset("name", item.btitle); if (d.fget("unit").isEmpty()) d.fset("unit", item.f("unit")) }
    d.fset("t_r", BuildData.dateString(System.currentTimeMillis())).fset("a_r", actor).fset("an_r", actorName)
        .fset("code", "REQ-" + ((System.currentTimeMillis() / 1000) % 1_000_000))
    // Stage role holders join the store team so the requirement reaches Procurement, Vendors and Finance on their phones.
    if (bIsAdmin(store0)) {
        val holders = attCompany(store0.companyID)?.roles()?.filter { it.optString("title") in ReqFlow.roleFor && it.optString("userID").isNotEmpty() }?.map { it.optString("userID") }?.toSet() ?: emptySet()
        val missing = holders - store0.team.toSet() - me
        if (missing.isNotEmpty()) { val sd = JSONObject(store0.d.toString()); sd.put("team", JSONArray(store0.team + missing)); bSave("store", store0, store0.companyID, "", "", store0.status, sd) }
    }
    return bSave("req", null, store0.companyID, store0.id, "", ReqFlow.stages[0], d, loud = true)
}

/** 5.0 → "5", 2.5 → "2.5". */
fun plainQty(v: Double): String = if (v == Math.rint(v)) v.toLong().toString() else v.toString()
/** 22 Dec 2026: part of the order has come and the requirement stays open for the rest. */
fun reqIsPart(r: Rec) = ReqFlow.isOpen(r) && r.f("part") == "Yes" && r.fnum("recvQty") > 0
fun reqPartLabel(r: Rec): String? = if (reqIsPart(r)) "Partly delivered · ${r.f("recvQty")} of ${r.f("qty")} ${r.f("unit")}".trim() else null

/**
 * Part of the order arrived. d["recvQty"] is the TOTAL received so far, [now] what came this time. The stock entry of a
 * requirement is one record holding the total, so it is written again with the new total: nothing is counted twice.
 * The requirement stays at "Check & add to stock" until the rest comes. Same as the iPhone.
 */
fun Sync.reqPartReceive(r: Rec, d: JSONObject, now: String, actor: String = me, actorName: String = store.myName) {
    if (ReqFlow.index(r.status) != ReqFlow.stages.size - 1) return
    val line = "$now ${d.fget("unit")} on ${java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date())} by $actorName"
    d.fset("part", "Yes").fset("an_4", actorName).fset("a_4", actor)
        .fset("recvLog", d.fget("recvLog").let { if (it.isEmpty()) line else "$it; $line" })
    reqStockIn(r, d)
    bSave("req", r, r.companyID, r.projectID, "", r.status, d, loud = true)
}

fun Sync.reqAdvance(r: Rec, d: JSONObject, actor: String = me, actorName: String = store.myName) {
    val i = ReqFlow.index(r.status); if (i >= ReqFlow.stages.size) return
    d.fset("t_$i", BuildData.dateString(System.currentTimeMillis())).fset("a_$i", actor).fset("an_$i", actorName)
    if (i == 2) {
        d.fset("paid", "Yes")
        val amt = num(d.fget("amount"))
        if (amt > 0 && r.companyID.isNotEmpty()) runCatching {
            finSave(null, r.companyID, System.currentTimeMillis(), amt, "out", "paid", "Purchase",
                JSONObject().put("title", "Stock ${d.fget("code")}: ${d.fget("qty")} ${d.fget("unit")} ${d.fget("name")}").put("party", d.fget("vendor"))
                    .put("mode", d.fget("mode").ifEmpty { "Bank" }).put("reference", d.fget("ref")))
        }
    }
    if (i == ReqFlow.stages.size - 1) { reqStockIn(r, d); store.setPref("req.stocked." + r.id, "1") }
    val next = if (i + 1 < ReqFlow.stages.size) ReqFlow.stages[i + 1] else ReqFlow.done
    bSave("req", r, r.companyID, r.projectID, "", next, d, loud = true)
}

/**
 * The stockist's check: what was received goes into the store (15 Dec 2026: delivered requirements did not show in the
 * store on the owner's phone). The entries have ids made from the requirement, so every phone that writes them writes
 * the SAME records: nothing is added twice, and the owner's phone can write them again when the first ones never
 * arrived ([reqRepairStock]). "Fixed asset" → an asset in the store, in the receiver's custody. Otherwise an item with
 * a "Received" entry. Same as the iPhone.
 */
fun Sync.reqStockIn(r: Rec, d: JSONObject) {
    val qty = d.fget("recvQty").ifEmpty { d.fget("qty") }
    if (num(qty) <= 0) return
    val code = d.fget("code"); val raiser = d.fget("an_r"); val receiver = d.fget("an_4").ifEmpty { raiser }
    val today = BuildData.dateString(System.currentTimeMillis())
    if (d.fget("asAsset") == "Yes") {
        val id = REQ_ASSET + r.id
        val old = store.buildRec(id)
        val a = old?.let { JSONObject(it.d.toString()) } ?: BuildData.new()
        val total = if (num(d.fget("amount")) > 0) num(d.fget("amount")) else num(d.fget("rate")) * num(qty)
        a.fset("name", d.fget("name")).fset("serial", code).fset("holder", receiver).fset("raisedBy", raiser)
            .fset("where", store.buildRec(r.projectID)?.btitle.orEmpty()).fset("bought", today)
            .fset("qty", "$qty ${d.fget("unit")}".trim()).fset("req", code)
        if (total > 0) a.fset("value", total.toString())
        if (a.fget("category").isEmpty()) a.fset("category", "Other")
        bSave("asset", old, r.companyID, r.projectID, "", old?.status ?: "In store", a, id = id)
        return
    }
    var itemID = d.fget("itemID")
    if (itemID.isEmpty() || store.buildRec(itemID) == null) {
        // Same name already in this store: the stock goes there, not into a second item of that name.
        val name = d.fget("name").trim().lowercase()
        val same = store.buildList().firstOrNull { it.bkind == "material" && it.projectID == r.projectID && !it.deleted && it.btitle.trim().lowercase() == name }
        itemID = same?.id ?: bSave("material", store.buildRec(REQ_ITEM + r.id), r.companyID, r.projectID, "", "",
            BuildData.new(mapOf("name" to d.fget("name"), "unit" to d.fget("unit").let { if (it.trim().toDoubleOrNull() != null) "" else it }, "rate" to d.fget("rate"), "holder" to receiver, "raisedBy" to raiser)), id = REQ_ITEM + r.id)
    }
    store.buildRec(itemID)?.let { it0 ->
        if (it0.f("holder").isEmpty() && receiver.isNotEmpty()) {
            val m = JSONObject(it0.d.toString()).fset("holder", receiver)
            if (it0.f("raisedBy").isEmpty()) m.fset("raisedBy", raiser)
            bSave(it0.bkind, it0, it0.companyID, it0.projectID, it0.s("parentID"), it0.status, m)
        }
    }
    val moveID = REQ_MOVE + r.id
    val old = store.buildRec(moveID)
    val mv = old?.let { JSONObject(it.d.toString()) } ?: BuildData.new()
    mv.fset("type", "Received").fset("qty", qty).fset("rate", d.fget("rate")).fset("party", d.fget("vendor")).fset("challan", d.fget("challan"))
        .fset("title", "Requirement $code").fset("req", code).fset("by", receiver)
    if (mv.fget("date").isEmpty()) mv.fset("date", d.fget("t_4").ifEmpty { today })
    bSave("move", old, r.companyID, r.projectID, itemID, "", mv, id = moveID)
}

/** The store owner's phone writes the stock of delivered requirements that never reached it (once per requirement,
 *  10 minutes after delivery, so the normal entries can arrive first). Same as the iPhone. */
fun Sync.reqRepairStock() {
    val now = System.currentTimeMillis()
    // Every 30 minutes (was 5): it copies every build record each time.
    if (now - (store.pref("req.repairAt").toLongOrNull() ?: 0L) < 1_800_000) return
    store.setPrefQuiet("req.repairAt", now.toString())
    val all = store.buildList()
    for (r in all) {
        if (r.bkind != "req" || r.deleted || r.status != ReqFlow.done || store.pref("req.stocked." + r.id) == "1") continue
        val place = store.buildRec(r.projectID) ?: continue
        if (place.ownerID != me) continue
        val done = BuildData.date(r.f("t_4")) ?: continue
        if (now - done < 600_000) continue
        val title = "Requirement ${r.f("code")}"
        val have = store.buildRec(REQ_MOVE + r.id) != null || store.buildRec(REQ_ASSET + r.id) != null ||
            all.any { it.bkind == "move" && it.projectID == r.projectID && !it.deleted && it.f("title") == title }
        if (!have) runCatching { reqStockIn(r, JSONObject(r.d.toString())) }.onFailure { return }
        store.setPref("req.stocked." + r.id, "1")
    }
}

// MARK: Dead stock register

val deadReasons = listOf("Damaged / broken", "Obsolete / no more in use", "Consumed", "Expired", "Lost / stolen", "Sold / scrapped", "Other")

/** Moves an item to the dead stock register (it leaves the store's list), or brings it back when [reason] is null. */
fun Sync.stockSetDead(r: Rec, reason: String?, note: String = "") {
    val d = JSONObject(r.d.toString())
    if (reason != null) {
        d.fset("dead", "Yes").fset("deadReason", reason).fset("deadNote", note).fset("deadOn", BuildData.dateString(System.currentTimeMillis())).fset("deadBy", store.myName)
            .fset("deadQty", if (r.bkind == "material") "${fmtQty(bStock(r))} ${r.f("unit")}".trim() else r.f("qty"))
    } else listOf("dead", "deadReason", "deadNote", "deadOn", "deadBy", "deadQty").forEach { d.fset(it, "") }
    bSave(r.bkind, r, r.companyID, r.projectID, r.s("parentID"), r.status, d, loud = reason != null)
}

/** Why an item is in the dead stock register, or null when it is live stock (same rules as the iPhone). */
fun Sync.stockDeadWhy(r: Rec): String? {
    if (r.f("dead") == "Yes") return r.f("deadReason").ifEmpty { "Dead stock" }
    if (r.bkind == "asset") return r.status.takeIf { it == "Lost" || it == "Disposed" }
    if (r.bkind != "material" || r.f("always") == "Yes") return null
    val got = bChildren(r.id, "move").any { it.f("type") in listOf("Received", "Returned") && it.fnum("qty") > 0 }
    return if (got && bStock(r) <= 0) "Consumed (stock finished)" else null
}

fun Sync.reqFollowUp(r: Rec) {
    val owner = reqOwner(r)
    val who = if (owner.isEmpty()) ReqFlow.roleFor.getOrNull(ReqFlow.index(r.status)) ?: "team" else store.name(owner)
    val days = ReqFlow.waitingDays(r)
    store.buildRec(r.projectID)?.d?.optString("convID")?.takeIf { it.isNotEmpty() }?.let { conv ->
        runCatching { sendText(conv, "🔔 Follow-up: requirement ${r.f("code")} “${r.btitle}” (${r.f("qty")} ${r.f("unit")}) is waiting at ${r.status} for ${if (days == 0) "less than a day" else "$days day${if (days == 1) "" else "s"}"}. $who, please act.") }
    }
    val d = JSONObject(r.d.toString()).fset("fu", ((r.f("fu").toIntOrNull() ?: 0) + 1).toString()).fset("fuAt", BuildData.dateString(System.currentTimeMillis()))
    bSave("req", r, r.companyID, r.projectID, "", r.status, d)
}

fun Sync.stockPoints(reqs: List<Rec>): List<Triple<String, String, Int>> {
    val pts = linkedMapOf<String, Pair<String, Int>>()
    for (r in reqs) for (k in listOf("r") + ReqFlow.stages.indices.map { "$it" }) {
        val a = r.f("a_$k"); if (a.isEmpty()) continue
        val cur = pts[a] ?: (r.f("an_$k").ifEmpty { store.name(a) } to 0)
        pts[a] = cur.first to cur.second + ReqFlow.points
    }
    return pts.map { Triple(it.key, it.value.first, it.value.second) }.sortedByDescending { it.third }
}


// ---- Never run out: "Always in stock" items, delivery time and a days-left forecast (same rules as iPhone).

/** 0 = fine, 1 = about to finish, 2 = finished. */
fun Sync.stockRisk(m: Rec): Int {
    if (m.bkind != "material") return 0
    if ((store.pref("stockSnooze." + m.id).toLongOrNull() ?: 0L) > System.currentTimeMillis()) return 0   // "Remind tomorrow" / "Not needed" on this phone
    val stock = bStock(m); val always = m.f("always") == "Yes"; val reorder = m.fnum("reorder")
    val per = stockUsePerDay(m)
    if (stock <= 0) return if (always || reorder > 0 || per > 0) 2 else 0
    if (reorder > 0 && stock <= reorder) return 1
    if (BuildData.date(m.f("expiry"))?.let { it - System.currentTimeMillis() < 15L * 86_400_000L } == true) return 1
    if (per > 0) {
        val left = stock / per; val lead = m.fnum("lead")
        if (if (lead > 0) left <= lead + 2 else (always && left <= 7)) return 1
    }
    return 0
}
/** Average use per day over the last 30 days. */
fun Sync.stockUsePerDay(m: Rec): Double {
    val since = System.currentTimeMillis() - 30L * 86_400_000L
    return bChildren(m.id, "move").filter { it.created >= since && it.f("type") !in listOf("Received", "Returned", "Count correction") }.sumOf { it.fnum("qty") } / 30.0
}
fun Sync.stockExpiryText(m: Rec): String {
    val e = BuildData.date(m.f("expiry")) ?: return ""
    if (bStock(m) <= 0) return ""
    val days = Math.ceil((e - System.currentTimeMillis()) / 86_400_000.0).toInt()
    return if (days > 15) "" else if (days <= 0) "Expired ${dateText(e)}" else "Expires in $days days"
}
fun Sync.stockRiskText(m: Rec): String = listOf(stockExpiryText(m), stockLevelText(m)).filter { it.isNotEmpty() }.joinToString(" · ")
private fun Sync.stockLevelText(m: Rec): String {
    val lead = m.fnum("lead").toInt()
    return when (stockRisk(m)) {
        2 -> "Finished" + if (lead > 0) " · delivery takes $lead days" else ""
        1 -> { val per = stockUsePerDay(m); if (per > 0) "About ${Math.round(bStock(m) / per)} days left" + (if (lead > 0) " · delivery $lead days" else "") else if (stockExpiryText(m).isEmpty()) "Below re-order level" else "" }
        else -> ""
    }
}
/** An open requirement already raised for this item (so nobody raises it twice). */
fun Sync.stockOpenReq(m: Rec): Rec? = store.buildList().firstOrNull {
    it.bkind == "req" && !it.deleted && ReqFlow.isOpen(it) && (it.f("itemID") == m.id || (it.projectID == m.projectID && it.btitle.equals(m.btitle, true)))
}
