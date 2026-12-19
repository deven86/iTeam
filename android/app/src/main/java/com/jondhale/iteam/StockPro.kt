package com.jondhale.iteam

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** 📦 Stock Pro requirements — same records and flow as iPhone (StockPro.swift): Raised → Procurement → Vendor & supply →
 *  Accounts → Delivery → Check & add to stock → Completed, with follow-ups, waiting time and points. */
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
private fun JSONObject.fget(k: String) = optJSONObject("f")?.optString(k).orEmpty()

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

// MARK: - UI

/** Runs a sync action off the screen thread (sending touches the network), then refreshes the screen. */
fun AppState.bg(block: () -> Unit) {
    Thread {
        runCatching(block).onFailure { e -> android.os.Handler(android.os.Looper.getMainLooper()).post { toast = e.message ?: "Could not save" } }
        android.os.Handler(android.os.Looper.getMainLooper()).post { tick++ }
    }.start()
}

@Composable
fun ReqTracker(r: Rec, app: AppState, compact: Boolean = false) {
    val cur = ReqFlow.index(r.status); val cancelled = r.status == ReqFlow.cancelled
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(true, false, compact)
            ReqFlow.stages.forEachIndexed { i, _ ->
                Box(Modifier.weight(1f).height(3.dp).background(if (i <= cur && !cancelled) Color(0xFF2EB872) else Color.Gray.copy(alpha = .3f)))
                Dot(i < cur, i == cur && !cancelled, compact)
            }
        }
        if (!compact) Row { (listOf("Raised") + ReqFlow.stages).forEach { Text(it.removeSuffix(" to stock"), Modifier.weight(1f), fontSize = 9.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2) } }
        val days = ReqFlow.waitingDays(r); val owner = app.sync.reqOwner(r)
        Text(when {
            cancelled -> "Cancelled: ${r.f("cancelReason")}"
            ReqFlow.isOpen(r) -> "Waiting at ${r.status}${if (owner.isEmpty()) "" else " · " + app.store.name(owner)} · ${if (days == 0) "today" else "$days day${if (days == 1) "" else "s"}"}"
            else -> "Delivered and added to stock"
        }, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = when { cancelled || days >= 2 && ReqFlow.isOpen(r) -> Color(0xFFE53935); ReqFlow.isOpen(r) -> Color(0xFFFB8C00); else -> Color(0xFF2EB872) })
    }
}

@Composable
private fun Dot(done: Boolean, current: Boolean, compact: Boolean) {
    Box(Modifier.size(if (compact) 16.dp else 24.dp).clip(CircleShape).background(if (done) Color(0xFF2EB872) else if (current) Color(0xFFFB8C00) else Color.Gray.copy(alpha = .3f)), contentAlignment = Alignment.Center) {
        if (done) Text("✓", color = Color.White, fontSize = if (compact) 9.sp else 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** Requirements card in Stock Pro for one store. */
@Composable
fun ReqSection(app: AppState, place: Rec, open: (Page) -> Unit) {
    val reqs = remember(app.tick, place.id) { app.store.buildList().filter { it.bkind == "req" && !it.deleted && it.projectID == place.id }.sortedByDescending { it.created } }
    var raise by remember { mutableStateOf(false) }
    val openReqs = reqs.filter { ReqFlow.isOpen(it) }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Requirements") + " · ${openReqs.size} " + tr("open"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button({ raise = true }) { Text(tr("Raise")) }
        }
        var shown by remember { mutableIntStateOf(30) }
        reqs.take(shown).forEach { r ->
            Column(Modifier.fillMaxWidth().padding(top = 10.dp).clickable { open(Page.Req(r.id)) }) {
                Row { Text(r.btitle, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Text("${r.f("qty")} ${r.f("unit")}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                ReqTracker(r, app, compact = true)
            }
        }
        if (reqs.size > shown) {
            TextButton({ shown += 30 }, Modifier.fillMaxWidth()) { Text(tr("Show older") + " (${reqs.size - shown})") }
        }
        val pts = app.sync.stockPoints(reqs).take(5)
        if (pts.isNotEmpty()) {
            Text(tr("Points"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            pts.forEachIndexed { n, p -> Row { Text(listOf("🥇", "🥈", "🥉", "4.", "5.")[n] + " " + p.second, Modifier.weight(1f)); Text("${p.third} pts", color = Color(0xFFFB8C00), fontWeight = FontWeight.Bold) } }
        }
    }
    if (raise) ReqRaiseDialog(app, place) { raise = false }
}

@Composable
fun ReqRaiseDialog(app: AppState, store0: Rec, actor: String? = null, actorName: String? = null, prefill: Rec? = null, onDone: () -> Unit) {
    val items = remember(app.tick) { app.store.buildList().filter { it.bkind == "material" && !it.deleted && it.projectID == store0.id }.sortedBy { it.btitle } }
    // Opened from a "finishing" alert: item, unit and the usual quantity are filled in.
    val usual = prefill?.let { if (it.fnum("usual") > 0) it.fnum("usual") else it.fnum("reorder") * 2 } ?: 0.0
    var itemID by remember { mutableStateOf(prefill?.id.orEmpty()) }
    var name by remember { mutableStateOf("") }; var unit by remember { mutableStateOf(prefill?.f("unit").orEmpty()) }
    var qty by remember { mutableStateOf(if (usual > 0) (if (usual % 1.0 == 0.0) usual.toLong().toString() else usual.toString()) else "") }
    var priority by remember { mutableStateOf(if (prefill != null && app.sync.stockRisk(prefill) == 2) "Urgent" else "Normal") }; var notes by remember { mutableStateOf("") }
    // Voice entry: "50 bags cement" fills quantity, unit and item (Marathi, Hindi or English — the phone's own speech recognition).
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { res ->
        val said = res.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        if (said.isNotEmpty()) {
            val (n, q, u) = voiceRequirement(said)
            val m = items.firstOrNull { n.isNotEmpty() && it.btitle.contains(n, ignoreCase = true) }
            if (m != null) itemID = m.id else if (n.isNotEmpty()) { itemID = ""; name = n }
            if (q.isNotEmpty()) qty = q
            if (u.isNotEmpty()) unit = u
        }
    }
    // Photos and papers attached while raising (a sample, the old part, a quotation…): filed in the requirement's Documents.
    val ctxR = LocalContext.current
    val attach = remember { mutableStateListOf<android.net.Uri>() }
    var shot by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickFiles = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { u -> if (u !in attach && attach.size < 10) attach.add(u) }
    }
    val takeShot = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok ->
        val u = shot; shot = null
        if (ok && u != null && attach.size < 10) attach.add(u)
    }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Raise requirement")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedButton({
                runCatching { voice.launch(Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "50 bags cement")) }
            }) { Text("🎙 " + tr("Fill by voice")) }
            Text(tr("From stock list"), fontWeight = FontWeight.SemiBold)
            Row(Modifier.horizontalScrollSafe()) {
                FilterChip(itemID.isEmpty(), { itemID = "" }, { Text(tr("New item")) }, Modifier.padding(end = 6.dp))
                items.forEach { m -> FilterChip(itemID == m.id, { itemID = m.id }, { Text(m.btitle) }, Modifier.padding(end = 6.dp)) }
            }
            if (itemID.isEmpty()) {
                OutlinedTextField(name, { name = it }, label = { Text(tr("Item name")) }, singleLine = true)
                // Picked, not typed: a number typed here used to become the unit ("2 2 in stock").
                Text(tr("Unit") + ": " + unit.ifEmpty { tr("No unit") }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    (listOf("") + (if (unit.isNotEmpty() && unit !in BuildCatalog.units) listOf(unit) else emptyList()) + BuildCatalog.units).forEach { u ->
                        FilterChip(unit == u, { unit = u }, { Text(u.ifEmpty { tr("No unit") }) }, Modifier.padding(end = 6.dp))
                    }
                }
            }
            OutlinedTextField(qty, { qty = it }, label = { Text(tr("Quantity needed")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Row { listOf("Normal", "Urgent", "Critical").forEach { p -> FilterChip(priority == p, { priority = p }, { Text(tr(p)) }, Modifier.padding(end = 6.dp)) } }
            OutlinedTextField(notes, { notes = it }, label = { Text(tr("Notes (size, brand, spec…)")) })
            Text(tr("Attach photos or papers"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            Row {
                OutlinedButton({
                    runCatching {
                        val f = java.io.File(java.io.File(ctxR.cacheDir, "open").apply { mkdirs() }, "req-" + System.currentTimeMillis() + ".jpg")
                        val u = androidx.core.content.FileProvider.getUriForFile(ctxR, ctxR.packageName + ".files", f)
                        shot = u; takeShot.launch(u)
                    }
                }, enabled = attach.size < 10, modifier = Modifier.padding(end = 8.dp)) { Text("📷 " + tr("Take photo")) }
                OutlinedButton({ runCatching { pickFiles.launch(arrayOf("*/*")) } }, enabled = attach.size < 10) { Text("📎 " + tr("Choose files")) }
            }
            attach.forEachIndexed { n, u ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(reqAttachName(ctxR, u, n), fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    TextButton({ attach.remove(u) }) { Text(tr("Remove")) }
                }
            }
            if (attach.isNotEmpty()) Text(tr("They are filed in this requirement's Documents for everyone in the flow."), fontSize = 12.sp)
        }
    }, confirmButton = {
        TextButton({
            val d = BuildData.new(mapOf("name" to name.trim(), "unit" to (if (unit.trim().toDoubleOrNull() != null) "" else unit), "qty" to qty, "priority" to priority, "notes" to notes,
                "needBy" to BuildData.dateString(System.currentTimeMillis() + 7 * 86_400_000L)))
            val it0 = items.firstOrNull { it.id == itemID }; val a = actor ?: app.sync.me; val an = actorName ?: app.store.myName
            val files = attach.toList(); val appCtx = ctxR.applicationContext
            app.bg {
                val id = app.sync.reqRaise(store0, it0, d, a, an)
                val rec = app.store.buildRec(id)
                if (rec != null) files.forEachIndexed { n, u ->
                    runCatching {
                        val image = appCtx.contentResolver.getType(u)?.startsWith("image/") == true
                        val pr = Media.file(appCtx, u)
                        app.sync.docSave("stock", rec.id, rec.owner, rec.conv, reqAttachName(appCtx, u, n).substringBeforeLast('.'), if (image) "Photos" else "Quotations",
                            System.currentTimeMillis(), "", pr.att, files = mapOf(pr.blob))
                    }
                }
            }
            onDone()
        }, enabled = num(qty) > 0 && (itemID.isNotEmpty() || name.isNotBlank())) { Text(tr("Raise")) }
    }, dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
}

/** The name shown for a file being attached to a new requirement: its own name, or "Photo 2" for a camera shot. */
private fun reqAttachName(ctx: android.content.Context, u: android.net.Uri, n: Int): String {
    val name = runCatching { ctx.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull().orEmpty()
    return if (name.isEmpty() || name.startsWith("req-")) "Photo ${n + 1}.jpg" else name
}

@Composable
private fun Modifier.horizontalScrollSafe(): Modifier = this.then(Modifier.horizontalScroll(rememberScrollState()))

@Composable
fun ReqActDialog(app: AppState, r: Rec, actor: String? = null, actorName: String? = null, onDone: () -> Unit) {
    val i = ReqFlow.index(r.status)
    val d = remember { JSONObject(r.d.toString()) }
    val fields = when (i) {
        0 -> listOf("po" to "PO / indent number (optional)", "pnote" to "Note")
        1 -> listOf("vendor" to "Vendor / supplier", "rate" to "Rate per ${r.f("unit")}", "eta" to "Expected delivery (days)")
        2 -> listOf("amount" to "Amount paid", "mode" to "Mode (Bank, Cash, UPI, Cheque…)", "ref" to "Reference / cheque no.")
        3 -> listOf("challan" to "Challan / invoice no.", "vehicle" to "Vehicle / courier")
        else -> listOf("recvQty" to "Quantity received in good condition", "recvNote" to "Remarks (short, damaged…)")
    }
    if (i == 2 && d.fget("amount").isEmpty() && r.fnum("rate") > 0) d.fset("amount", (r.fnum("rate") * r.fnum("qty")).toString())
    if (i == 4 && d.fget("recvQty").isEmpty()) d.fset("recvQty", r.f("qty"))
    val values = remember { mutableStateMapOf<String, String>().apply { fields.forEach { put(it.first, d.fget(it.first)) } } }
    var asAsset by remember { mutableStateOf(d.fget("asAsset") == "Yes") }
    AlertDialog(onDismissRequest = onDone, title = { Text(r.status) }, text = {
        Column {
            Text("${r.btitle} · ${r.f("qty")} ${r.f("unit")}", fontWeight = FontWeight.SemiBold)
            fields.forEach { (k, label) -> OutlinedTextField(values[k] ?: "", { values[k] = it }, label = { Text(tr(label)) }, singleLine = true) }
            if (i == 2) Text(tr("This payment is added to the company's Finance book as a purchase."), fontSize = 12.sp)
            if (i == 4) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(asAsset, { asAsset = it })
                    Text(tr("This is a fixed asset"))
                }
                Text(tr(if (asAsset) "It is added to this store's fixed assets, in your custody, with its own QR sticker. It is not counted as stock to issue."
                        else "The received quantity is added to this store's stock, in your custody, with a QR sticker."), fontSize = 12.sp)
            }
        }
    }, confirmButton = {
        TextButton({
            values.forEach { (k, v) -> d.fset(k, v) }
            if (i == 4) d.fset("asAsset", if (asAsset) "Yes" else "")
            if (i == 1 && num(d.fget("rate")) > 0 && d.fget("amount").isEmpty()) d.fset("amount", (num(d.fget("rate")) * r.fnum("qty")).toString())
            val a = actor ?: app.sync.me; val an = actorName ?: app.store.myName; app.bg { app.sync.reqAdvance(r, d, a, an) }; onDone()
        }) { Text(tr("Done")) }
    }, dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
}

@Composable
fun ReqScreen(app: AppState, id: String, onBack: () -> Unit) {
    val r = remember(app.tick) { app.store.buildRec(id) } ?: run { Empty(tr("Not found")); return }
    var act by remember { mutableStateOf(false) }
    var cancel by remember { mutableStateOf(false) }
    Scaffold(topBar = { PremiumTopBar(tr("Requirement"), onBack) }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(16.dp)) {
            item {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text(r.btitle, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("${r.f("qty")} ${r.f("unit")} · ${r.f("priority").ifEmpty { "Normal" }}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(r.f("code"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    QrImage("iteam:req:${r.id}", 84)
                }
                Spacer(Modifier.height(12.dp)); ReqTracker(r, app)
            }
            if (ReqFlow.isOpen(r)) item {
                Row(Modifier.padding(vertical = 12.dp)) {
                    if (app.sync.reqCanAct(r)) Button({ act = true }, Modifier.padding(end = 8.dp)) { Text(tr(ReqFlow.actions[ReqFlow.index(r.status)])) }
                    OutlinedButton({ app.bg { app.sync.reqFollowUp(r) }; app.toast = tr("Follow-up sent") }) { Text(tr("Follow up") + (r.f("fu").takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: "")) }
                }
            }
            item { Text(tr("Progress"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
            items(listOf("r" to "Raised") + ReqFlow.stages.mapIndexed { i, s -> "$i" to s }) { (k, s) ->
                val t = BuildData.date(r.f("t_$k"))
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text(if (t == null) "○" else "✅", Modifier.width(28.dp))
                    Column { Text(tr(s)); if (t != null) Text("${r.f("an_$k")} · ${java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(t))} · +${ReqFlow.points} pt", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            item {
                Text(tr("Details"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
                listOf("vendor" to "Vendor", "rate" to "Rate", "amount" to "Amount", "po" to "PO no.", "mode" to "Payment", "challan" to "Challan / invoice", "recvQty" to "Received", "notes" to "Notes")
                    .filter { r.f(it.first).isNotEmpty() }.forEach { (k, l) -> Row { Text(tr(l), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(r.f(k)) } }
            }
            // 9 Dec redesign: what to do now and the progress come first; talk, papers, money and links follow.
            item {
                TalkBlock(app, "req:${r.id}", "${r.f("code")} ${r.btitle}", r.conv)
                // Quotes, bills, challans and photos for this requirement (same as the iPhone).
                DocumentsSection(app, "stock", r, canAdd = true)
                LedgerBlock(app, "req:${r.id}", "${r.f("code")} ${r.btitle}", r.conv, r.companyID, cancelled = r.status == ReqFlow.cancelled, choose = false)
                TrailBlock(app, "req:${r.id}", "${r.f("code")} ${r.btitle}", r.conv, null)
                val ctxA = LocalContext.current
                TextButton({
                    val t = buildString {
                        appendLine("Audit trail — requirement ${r.f("code")}"); appendLine("${r.btitle} · ${r.f("qty")} ${r.f("unit")} · ${r.f("priority").ifEmpty { "Normal" }}")
                        appendLine("Company: ${app.sync.attCompany(r.companyID)?.optString("name") ?: "—"} · Store: ${app.store.buildRec(r.projectID)?.btitle ?: "—"}"); appendLine("Status: ${r.status}"); appendLine()
                        (listOf("Raised" to "r") + ReqFlow.stages.mapIndexed { i, s -> s to "$i" }).forEach { (title, k) ->
                            val at = r.f("t_$k")
                            appendLine(if (at.isEmpty()) "○ $title — pending" else "✓ $title — ${r.f("an_$k")} — $at")
                        }
                        appendLine()
                        listOf("Vendor" to "vendor", "Rate" to "rate", "Amount" to "amount", "PO no." to "po", "Payment mode" to "mode", "Payment ref" to "ref", "Challan / invoice" to "challan", "Received" to "recvQty",
                            "Follow-ups sent" to "fu", "Cancelled by" to "cancelledBy", "Cancel reason" to "cancelReason", "Notes" to "notes").forEach { (l, k) -> if (r.f(k).isNotEmpty()) appendLine("$l: ${r.f(k)}") }
                        appendLine(); append("Generated ${dateText(System.currentTimeMillis())} by ${app.store.myName}")
                    }
                    ctxA.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), tr("Audit trail")))
                }) { Text("📄 " + tr("Share audit trail")) }
            }
            // 13 Dec redesign: cancelling sits at the end, quiet, not next to the main action.
            if (ReqFlow.isOpen(r) && (app.sync.bIsAdmin(app.store.buildRec(r.projectID)) || r.f("a_r") == app.sync.me)) item {
                TextButton({ cancel = true }, Modifier.padding(top = 4.dp, bottom = 24.dp)) { Text(tr("Cancel this requirement…"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
            }
        }
    }
    if (act) ReqActDialog(app, r) { act = false }
    if (cancel) {
        var reason by remember { mutableStateOf("") }
        AlertDialog({ cancel = false }, title = { Text(tr("Cancel requirement?")) }, text = { OutlinedTextField(reason, { reason = it }, label = { Text(tr("Reason")) }) },
            confirmButton = { TextButton({ val cd = JSONObject(r.d.toString()).fset("cancelReason", reason).fset("cancelledBy", app.store.myName); app.bg { app.sync.bSave("req", r, r.companyID, r.projectID, "", ReqFlow.cancelled, cd, loud = true) }; cancel = false }) { Text(tr("Cancel it")) } },
            dismissButton = { TextButton({ cancel = false }) { Text(tr("Keep")) } })
    }
}

@Composable
fun QrImage(text: String, size: Int) {
    val bmp = remember(text) { runCatching { com.journeyapps.barcodescanner.BarcodeEncoder().encodeBitmap(text, com.google.zxing.BarcodeFormat.QR_CODE, size * 3, size * 3) }.getOrNull() }
    if (bmp != null) androidx.compose.foundation.Image(bmp.asImageBitmap(), null, Modifier.size(size.dp).background(Color.White))
}

// MARK: - Companies, roles, report & Kiosk Pro

@Composable
fun CompaniesScreen(app: AppState, onBack: () -> Unit, open: (Page) -> Unit) {
    val me = app.sync.me
    val companies = remember(app.tick) {
        app.store.attList().filter { it.ak == "company" && !it.deleted && it.d.optBoolean("archived") != true &&
            (isStaff(it.d, me) || it.d.roles().any { r -> r.optString("userID") == me }) }.sortedBy { it.d.optString("name") }
    }
    Scaffold(topBar = { PremiumTopBar(tr("Companies"), onBack) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            if (companies.isEmpty()) item { Empty(tr("Create a company in Attendance — it is shared by Stock Pro, Finance, Builder, CRM and the kiosk.")) }
            items(companies, key = { it.id }) { c ->
                val roles = c.d.roles().filter { it.optString("userID") == me }.map { it.optString("title") }
                ListItem(modifier = Modifier.clickable { open(Page.CompanyProfile(c.id)) }, headlineContent = { Text(c.d.optString("name"), fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text(((if (c.d.optString("ownerID") == me) listOf("Owner") else if (isStaff(c.d, me)) listOf("Admin") else emptyList()) + roles).joinToString(" · ").ifEmpty { "Member" }) })
            }
        }
    }
}

@Composable
fun CompanyProfileScreen(app: AppState, id: String, onBack: () -> Unit, open: (Page) -> Unit) {
    val ctx = LocalContext.current
    val rec = remember(app.tick) { app.store.attRec(id) } ?: run { Empty(tr("Not found")); return }
    val c = rec.d; val me = app.sync.me; val canEdit = isStaff(c, me)
    val build = remember(app.tick) { app.store.buildList().filter { !it.deleted && it.companyID == id } }
    val stores = build.filter { it.bkind == "store" }; val reqs = build.filter { it.bkind == "req" }
    val members = remember(app.tick) { app.sync.attAll("member", id).filter { !it.deleted } }
    var editRole by remember { mutableStateOf<JSONObject?>(null) }
    fun save(d: JSONObject) { app.bg { app.sync.attSaveCompany(rec, d) } }
    val mods = c.optJSONArray("kioskModules")?.strings() ?: listOf("attendance", "stockreq", "track", "grievance", "feedback")
    Scaffold(topBar = { PremiumTopBar(c.optString("name"), onBack) }) { pad ->
        var hours by remember { mutableStateOf(false) }
        if (hours) AttHoursScreen(app, rec) { hours = false }
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            item {
                Text(tr("Owner") + ": " + app.store.name(c.optString("ownerID")), color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Owner and admins only: hours per person, regular and visiting kept apart.
                if (canEdit) OutlinedButton({ hours = true }, Modifier.padding(top = 6.dp)) { Text("🕘 " + tr("Working hours per person")) }
                SectionTitle(tr("People & roles"), c.roles().size, if (canEdit) tr("+ Assign") else null) { editRole = JSONObject().put("id", newID()) }
            }
            items(c.roles()) { r ->
                val name = r.optString("userID").takeIf { it.isNotEmpty() }?.let { app.store.name(it) } ?: r.optString("name")
                PersonThemed(app, r.optString("userID")) { ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent), modifier = Modifier.clickable(enabled = canEdit) { editRole = r }, headlineContent = { Text(name) },
                    supportingContent = {
                        val st = remember(app.tick, r.toString()) { app.sync.roleState(r, id) }
                        Text(r.optString("title") + (if (r.optString("userID").isEmpty()) " · " + tr("not on iTeam") else "") +
                            (if (st == "waiting") " · " + tr("Invited — waiting for them to accept") else if (st == "declined") " · " + tr("Declined") else ""))
                    }) }
            }
            item {
                SectionTitle(tr("Connected modules"))
                Text("Attendance: ${members.size} people\nStock Pro: ${stores.size} stores · ${reqs.count { ReqFlow.isOpen(it) }} open requirements\nBuilder & Infra: ${build.count { it.bkind == "project" }} projects")
                if (canEdit) Row(verticalAlignment = Alignment.CenterVertically) {
                    val linked = c.optJSONArray("links")?.strings()?.contains("admissions") == true
                    Text(tr("Admissions linked"), Modifier.weight(1f))
                    Switch(linked, { on -> val l = (c.optJSONArray("links")?.strings() ?: emptyList()).toMutableSet(); if (on) l += "admissions" else l -= "admissions"; save(JSONObject(c.toString()).put("links", JSONArray(l.toList()))) })
                }
                val stuck = reqs.filter { ReqFlow.isOpen(it) && ReqFlow.waitingDays(it) >= 2 }
                stuck.take(5).forEach { r -> Text("⚠️ ${r.btitle} stuck at ${r.status} · ${ReqFlow.waitingDays(r)} days", color = Color(0xFFE53935), modifier = Modifier.clickable { open(Page.Req(r.id)) }.padding(vertical = 4.dp)) }
                val pts = app.sync.stockPoints(reqs).take(5)
                if (pts.isNotEmpty()) { SectionTitle(tr("Points")); pts.forEach { Text("${it.second}: ${it.third} pts") } }
                OutlinedButton({
                    val t = buildString {
                        appendLine("${c.optString("name")} — company report"); appendLine()
                        c.roles().forEach { appendLine("• ${it.optString("title")}: ${it.optString("userID").takeIf { u -> u.isNotEmpty() }?.let { u -> app.store.name(u) } ?: it.optString("name")}") }
                        appendLine(); appendLine("Attendance: ${members.size} people"); appendLine("Stock Pro: ${stores.size} stores, ${reqs.count { ReqFlow.isOpen(it) }} open, ${reqs.count { it.status == ReqFlow.done }} delivered")
                        reqs.filter { ReqFlow.isOpen(it) }.forEach { appendLine("  – ${it.f("code")} ${it.btitle}: waiting at ${it.status} for ${ReqFlow.waitingDays(it)} days") }
                    }
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), tr("Company report")))
                }, Modifier.padding(vertical = 8.dp)) { Text(tr("Share company report")) }
            }
            if (canEdit) item {
                SectionTitle(tr("Leave notice"))
                val cur = c.optInt("leaveNoticeDays", 0)
                Row(Modifier.horizontalScrollSafe()) {
                    listOf(0, 1, 3, 7, 15, 30).forEach { n ->
                        FilterChip(cur == n, { val nd = JSONObject(c.toString()); if (n == 0) nd.remove("leaveNoticeDays") else nd.put("leaveNoticeDays", n); app.bg { app.sync.attSaveCompany(rec, nd) } },
                            { Text(if (n == 0) tr("No rule") else "$n " + tr("days")) }, Modifier.padding(end = 6.dp))
                    }
                    FilterChip(cur !in listOf(0, 1, 3, 7, 15, 30), { val nd = JSONObject(c.toString()).put("leaveNoticeDays", if (cur in listOf(0, 1, 3, 7, 15, 30)) 2 else cur + 1); app.bg { app.sync.attSaveCompany(rec, nd) } },
                        { Text(if (cur !in listOf(0, 1, 3, 7, 15, 30)) "$cur " + tr("days") + " (+)" else tr("Custom")) })
                }
                if (cur > 0) {
                    val block = c.optBoolean("leaveLateBlock")
                    Row(Modifier.horizontalScrollSafe().padding(top = 4.dp)) {
                        FilterChip(!block, { val nd = JSONObject(c.toString()); nd.remove("leaveLateBlock"); app.bg { app.sync.attSaveCompany(rec, nd) } }, { Text(tr("Late: allowed, but unpaid")) }, Modifier.padding(end = 6.dp))
                        FilterChip(block, { val nd = JSONObject(c.toString()).put("leaveLateBlock", true); app.bg { app.sync.attSaveCompany(rec, nd) } }, { Text(tr("Late: not allowed")) })
                    }
                }
                Text(tr("Sick leave is exempt, but needs the medical certificate attached. The owner or an admin can approve a late request as paid when they decide to."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (canEdit) item {
                SectionTitle(tr("Money rules"))
                val lim = c.optDouble("refundLimit", 0.0).let { if (it.isNaN()) 0.0 else it }
                Text(tr("Refunds above this need the owner first"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.horizontalScrollSafe()) {
                    listOf(0, 1000, 5000, 10000, 25000, 50000, 100000).forEach { n ->
                        FilterChip(lim == n.toDouble(), { val nd = JSONObject(c.toString()); if (n == 0) nd.remove("refundLimit") else nd.put("refundLimit", n.toDouble()); app.bg { app.sync.attSaveCompany(rec, nd) } },
                            { Text(if (n == 0) tr("No limit") else money(n.toDouble())) }, Modifier.padding(end = 6.dp))
                    }
                }
                val pct = c.optDouble("cancelPct", 0.0).let { if (it.isNaN()) 0.0 else it }
                Text(tr("Usual cancellation charge"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.horizontalScrollSafe()) {
                    listOf(0, 5, 10, 15, 20, 25, 50).forEach { n ->
                        FilterChip(pct == n.toDouble(), { val nd = JSONObject(c.toString()); if (n == 0) nd.remove("cancelPct") else nd.put("cancelPct", n.toDouble()); app.bg { app.sync.attSaveCompany(rec, nd) } },
                            { Text(if (n == 0) tr("None") else "$n%") }, Modifier.padding(end = 6.dp))
                    }
                }
            }
            item { VoiceSection(app, rec, canEdit) }
            if (canEdit) item {
                SectionTitle(tr("Kiosk Pro"))
                kioskModules.forEach { (mid, title) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr(title), Modifier.weight(1f))
                        Switch(mid in mods, { on -> val l = mods.toMutableList(); if (on) { if (mid !in l) l += mid } else l -= mid; save(JSONObject(c.toString()).put("kioskModules", JSONArray(l))) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    var locked by remember { mutableStateOf(app.store.pref("kiosk.lock") == id) }
                    Column(Modifier.weight(1f)) { Text(tr("Dedicated kiosk device")); Text(tr("This phone always opens straight into the kiosk, even after a restart.") + " " +
                        (if (app.store.secret("backup.uri") == null) tr("Set up daily backup in Settings → Backup so everything on this device (all companies, modules and chats) is kept safe.") else tr("Daily backup is on for everything on this device.")),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Switch(locked, { on -> locked = on; app.store.setPref("kiosk.lock", if (on) id else null); if (on) open(Page.Kiosk(id)) })
                }
                Button({ open(Page.Kiosk(id)) }, Modifier.padding(vertical = 8.dp)) { Text(tr("Start Kiosk Pro on this device")) }
                Text(tr("Staff tap their name, enter their kiosk PIN (set in Attendance → person) and see only these modules. Logged out after 45 seconds."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(40.dp))
            }
        }
    }
    editRole?.let { r ->
        var title by remember(r) { mutableStateOf(r.optString("title")) }
        var user by remember(r) { mutableStateOf(r.optString("userID")) }
        var name by remember(r) { mutableStateOf(r.optString("name")) }
        var phone by remember(r) { mutableStateOf(r.optString("phone")) }
        val contacts = remember { app.store.contacts.values.sortedBy { it.name } }
        AlertDialog({ editRole = null }, title = { Text(tr("Role")) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, label = { Text(tr("Role title")) }, singleLine = true)
                Row(Modifier.horizontalScrollSafe()) { companyRolePresets.forEach { p -> FilterChip(title == p, { title = p }, { Text(tr(p)) }, Modifier.padding(end = 6.dp)) } }
                Text(tr("Person"), fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScrollSafe()) {
                    FilterChip(user.isEmpty(), { user = "" }, { Text(tr("Not on iTeam")) }, Modifier.padding(end = 6.dp))
                    contacts.forEach { ct -> FilterChip(user == ct.userID, { user = ct.userID }, { Text(ct.name) }, Modifier.padding(end = 6.dp)) }
                }
                if (user.isEmpty()) { OutlinedTextField(name, { name = it }, label = { Text(tr("Name")) }, singleLine = true); OutlinedTextField(phone, { phone = it }, label = { Text(tr("Phone")) }, singleLine = true) }
            }
        }, confirmButton = {
            TextButton({
                val list = c.roles().filter { it.optString("id") != r.optString("id") }.toMutableList()
                list += JSONObject().put("id", r.optString("id").ifEmpty { newID() }).put("title", title.trim()).put("userID", user)
                    .put("name", if (user.isEmpty()) name.trim() else app.store.contacts[user]?.name ?: name).put("phone", phone)
                val nd = JSONObject(c.toString()).put("roles", JSONArray(list)); val u = user; val joins = u.isNotEmpty() && title in ReqFlow.roleFor
                val invited = list.last()
                app.bg {
                    app.sync.attSaveCompany(rec, nd)
                    // An iTeam user gets an invitation; the role starts when they accept.
                    app.sync.roleInvite(invited, rec)
                    if (joins) stores.filter { it.ownerID == me && u !in it.team }.forEach { s ->
                        val sd = JSONObject(s.d.toString()); sd.put("team", JSONArray(s.team + u)); app.sync.bSave("store", s, s.companyID, "", "", s.status, sd)
                    }
                }
                editRole = null
            }, enabled = title.isNotBlank() && (user.isNotEmpty() || name.isNotBlank())) { Text(tr("Save")) }
        }, dismissButton = {
            Row {
                if (r.has("title")) TextButton({ save(JSONObject(c.toString()).put("roles", JSONArray(c.roles().filter { it.optString("id") != r.optString("id") }))); editRole = null }) { Text(tr("Remove"), color = MaterialTheme.colorScheme.error) }
                TextButton({ editRole = null }) { Text(tr("Cancel")) }
            }
        })
    }
}

val kioskModules = listOf("attendance" to "Punch in / out", "stockreq" to "Raise stock requirement", "stockcheck" to "My requirement steps", "track" to "Track my requirements",
    "grievance" to "File a grievance / complaint", "feedback" to "Give feedback")

val voiceTopics = listOf("Work / tasks", "Payment / salary", "Behaviour", "Safety", "Facilities", "Process", "Other")
val voiceStatuses = listOf("Open", "Under review", "Resolved", "Closed")

/** The grievance / feedback form: used in the kiosk (name pre-filled) and the company profile. */
@Composable
fun VoiceDialog(app: AppState, company: Rec, type: String, name: String, userID: String, via: String, close: () -> Unit, done: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    var about by remember { mutableStateOf(voiceTopics[0]) }
    var rating by remember { mutableIntStateOf(5) }
    var anon by remember { mutableStateOf(false) }
    val fb = type == "feedback"
    AlertDialog(close, title = { Text(tr(if (fb) "Give feedback" else "File a grievance / complaint")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (fb) Row { (1..5).forEach { i -> Text(if (i <= rating) "★" else "☆", fontSize = 34.sp, color = Color(0xFFFFB300), modifier = Modifier.clickable { rating = i }.padding(end = 6.dp)) } }
            else Row(Modifier.horizontalScrollSafe()) { voiceTopics.forEach { t -> FilterChip(about == t, { about = t }, { Text(tr(t)) }, Modifier.padding(end = 6.dp)) } }
            OutlinedTextField(text, { text = it }, label = { Text(tr(if (fb) "Your feedback" else "What happened, and what would fix it")) }, minLines = 4, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(anon, { anon = it }); Text(tr("Don't show my name")) }
            Text(tr("It goes only to the owner and admins."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = {
        TextButton({
            val t = text.trim(); val a = if (fb) "" else about; val rt = if (fb) rating else null; val n = if (anon) "" else name; val u = if (anon) "" else userID
            app.bg { app.sync.voiceFile(company, type, t, a, rt, n, u, via) }
            close(); done(tr(if (fb) "Thank you — feedback sent" else "Grievance filed — the company will look into it"))
        }, enabled = text.isNotBlank()) { Text(tr("Send")) }
    }, dismissButton = { TextButton(close) { Text(tr("Cancel")) } })
}

/** In the company profile: buttons to file, and (owner and admins) the company's own list with status and reply. */
@Composable
fun VoiceSection(app: AppState, company: Rec, staff: Boolean) {
    val ctx = LocalContext.current
    val items = remember(app.tick) { app.sync.attAll("voice", company.id).filter { !it.deleted }.sortedByDescending { it.created } }
    var filing by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Rec?>(null) }
    Column {
        SectionTitle(tr("Grievances & feedback"))
        Row {
            OutlinedButton({ filing = "grievance" }, Modifier.padding(end = 8.dp)) { Text(tr("File a grievance")) }
            OutlinedButton({ filing = "feedback" }) { Text(tr("Give feedback")) }
        }
        if (staff) {
            val openCount = items.count { it.d.optString("type") != "feedback" && it.status in listOf("Open", "Under review") }
            val stars = items.filter { it.d.has("rating") }.map { it.d.optInt("rating") }
            if (items.isNotEmpty()) Text("$openCount open" + (if (stars.isEmpty()) "" else " · feedback ${"%.1f".format(stars.average())}★ from ${stars.size}"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            items.take(30).forEach { r ->
                val fb = r.d.optString("type") == "feedback"
                Column(Modifier.fillMaxWidth().clickable { open = r }.padding(vertical = 6.dp)) {
                    Text((if (fb) "⭐ " else "❗ ") + r.d.optString("text"), maxLines = 2)
                    Text(listOf(if (fb) "Feedback" else "Grievance", if (fb) "${r.d.optInt("rating")}★" else r.d.optString("about"), r.d.optString("name").ifEmpty { "Anonymous" }, dateText(r.created), if (fb) "" else r.status)
                        .filter { it.isNotEmpty() }.joinToString(" · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(tr("Only the owner and admins see these. Make your Grievance / complaint officer an admin in Attendance so they receive them too."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    filing?.let { t -> VoiceDialog(app, company, t, app.store.myName, app.sync.me, "app", { filing = null }) { msg -> android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show() } }
    open?.let { r ->
        var status by remember(r.id) { mutableStateOf(r.status.ifEmpty { "Open" }) }
        var reply by remember(r.id) { mutableStateOf(r.d.optString("reply")) }
        AlertDialog({ open = null }, title = { Text(tr(if (r.d.optString("type") == "feedback") "Feedback" else "Grievance")) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(r.d.optString("text"))
                Text(tr("From") + ": " + r.d.optString("name").ifEmpty { "Anonymous" } + (if (r.d.optString("via") == "kiosk") " · kiosk" else ""), fontSize = 12.sp)
                Row(Modifier.horizontalScrollSafe()) { voiceStatuses.forEach { st -> FilterChip(status == st, { status = st }, { Text(tr(st)) }, Modifier.padding(end = 6.dp)) } }
                OutlinedTextField(reply, { reply = it }, label = { Text(tr("Reply / resolution")) }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
        }, confirmButton = { TextButton({ val st = status; val rp = reply; app.bg { app.sync.voiceUpdate(r, st, rp) }; open = null }) { Text(tr("Save")) } },
            dismissButton = { TextButton({ open = null }) { Text(tr("Close")) } })
    }
}

fun kioskPinHash(pin: String) = if (pin.isEmpty()) "" else MessageDigest.getInstance("SHA-256").digest(("att.pin.$pin").toByteArray()).joinToString("") { "%02x".format(it) }

/** Kiosk Pro on Android: same rules as iPhone — PIN, owner-chosen modules, 45-second logout, 5 wrong PINs lock for 15 minutes. */
@Composable
fun KioskScreen(app: AppState, companyID: String, onExit: () -> Unit) {
    val startID = companyID
    // This device only: wallpaper, the other companies people may choose here, and the language.
    var wall by remember { mutableStateOf(app.store.pref("kiosk.wall")) }
    var wallVer by remember { mutableIntStateOf(0) }
    var extraPref by remember { mutableStateOf(app.store.pref("kiosk.companies")) }
    var langCode by remember { mutableStateOf(L10n.lang) }
    var settingsOpen by remember { mutableStateOf(false) }
    var langOpen by remember { mutableStateOf(false) }
    val meID = app.store.me
    val companies = remember(app.tick, extraPref) {
        val extra = extraPref.split(",").filter { it.isNotEmpty() }
        app.store.attList().filter { it.ak == "company" && !it.deleted && (it.id == startID || (it.id in extra && isStaff(it.d, meID))) }.sortedBy { it.d.optString("name").lowercase() }
    }
    var current by remember { mutableStateOf(startID) }
    if (companies.none { it.id == current }) current = startID
    val companyID = current
    val rec = remember(app.tick, companyID) { app.store.attRec(companyID) } ?: run { onExit(); return }
    val c = rec.d
    val members = remember(app.tick, companyID) { app.sync.attAll("member", companyID).filter { !it.deleted }.sortedBy { mName(app, it) } }
    val stores = remember(app.tick, companyID) { app.store.buildList().filter { it.bkind == "store" && !it.deleted && it.companyID == companyID } }
    val mods = c.optJSONArray("kioskModules")?.strings() ?: listOf("attendance", "stockreq", "track", "grievance", "feedback")
    var member by remember { mutableStateOf<Rec?>(null) }
    var pinFor by remember { mutableStateOf<Rec?>(null) }
    var pin by remember { mutableStateOf("") }
    val fails = remember { mutableStateMapOf<String, Pair<Int, Long>>() }
    var last by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var banner by remember { mutableStateOf<String?>(null) }
    var raiseIn by remember { mutableStateOf<Rec?>(null) }
    var actOn by remember { mutableStateOf<Rec?>(null) }
    var voiceType by remember { mutableStateOf<String?>(null) }
    var visitor by remember { mutableStateOf(false) }
    var vName by remember { mutableStateOf("") }; var vPhone by remember { mutableStateOf("") }; var vType by remember { mutableStateOf<String?>(null) }
    var exit by remember { mutableStateOf(false) }
    var setPinFor by remember { mutableStateOf<Rec?>(null) }
    var newPin by remember { mutableStateOf("") }
    val act0 = LocalContext.current as? androidx.fragment.app.FragmentActivity
    fun deviceAuthFirst(done: (Boolean) -> Unit) {
        val a = act0 ?: return done(true)
        val prompt = androidx.biometric.BiometricPrompt(a, androidx.core.content.ContextCompat.getMainExecutor(a),
            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) { done(true) }
            })
        val info = androidx.biometric.BiometricPrompt.PromptInfo.Builder().setTitle("Owner: allow setting a kiosk PIN")
            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
        runCatching { prompt.authenticate(info) }.onFailure { done(true) }
    }
    fun logout() { member = null; pin = "" }
    fun done(s: String) { banner = s; logout() }
    LaunchedEffect(member) { while (member != null) { delay(5000); if (raiseIn == null && actOn == null && voiceType == null && System.currentTimeMillis() - last > 45_000) logout() } }
    LaunchedEffect(banner) { if (banner != null) { delay(3000); banner = null } }
    androidx.activity.compose.BackHandler { exit = true }
    val ctxK = LocalContext.current
    val wallBitmap = remember(wall, wallVer) { if (wall == "photo") runCatching { android.graphics.BitmapFactory.decodeFile(java.io.File(ctxK.filesDir, "kiosk_wall.jpg").path) }.getOrNull() else null }
    val wallBrush = KioskWalls.gradients.firstOrNull { "grad:" + it.first == wall }?.let { g -> androidx.compose.ui.graphics.Brush.linearGradient(g.second.map { Color(it) }) }
    val hasWall = wallBitmap != null || wallBrush != null
    Box(Modifier.fillMaxSize().then(if (wallBrush != null) Modifier.background(wallBrush) else Modifier)) {
    if (wallBitmap != null) androidx.compose.foundation.Image(wallBitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
    key(langCode) {
    Scaffold(containerColor = if (hasWall) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = { PremiumTopBar(c.optString("name") + " · " + tr("Kiosk"), { exit = true }) {
            Box {
                TextButton({ langOpen = true }) { Text("🌐") }
                DropdownMenu(langOpen, { langOpen = false }) {
                    L10n.languages.forEach { (code, name) -> DropdownMenuItem({ Text((if (L10n.lang == code) "✓ " else "") + name) }, {
                        langOpen = false
                        ctxK.getSharedPreferences("iteam.ui", android.content.Context.MODE_PRIVATE).edit().putString("lang", code).apply()
                        L10n.load(ctxK, code); langCode = code
                    }) }
                }
            }
            TextButton({ deviceAuthFirst { ok -> if (ok) settingsOpen = true } }) { Text("⚙️") }
        } }) { pad ->
        Column(Modifier.padding(pad).padding(if (hasWall) 10.dp else 0.dp).clip(RoundedCornerShape(if (hasWall) 22.dp else 0.dp))
            .background(if (hasWall) MaterialTheme.colorScheme.surface.copy(alpha = 0.88f) else Color.Transparent).padding(16.dp).fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial); last = System.currentTimeMillis() } } }) {
            banner?.let { Text(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF2EB872)).padding(14.dp), color = Color.White, fontWeight = FontWeight.Bold) }
            val m = member
            if (m == null) {
                if (companies.size > 1) {
                    Text(tr("Choose your company"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp)) {
                        companies.forEach { co -> FilterChip(co.id == companyID, { current = co.id; pin = "" }, { Text(co.d.optString("name")) }, Modifier.padding(end = 6.dp)) }
                    }
                }
                Text(tr("Tap your name"), fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(vertical = 10.dp))
                TextButton({ vName = ""; vPhone = ""; visitor = true }) { Text("🙋 " + tr("Not a member? Log in as a visitor")) }
                Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    QrImage("https://iteamchat.in/get.html", 72); Spacer(Modifier.width(10.dp))
                    Text(tr("Scan to download iTeam for Android or iPhone, to track your record and connect with us."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyVerticalGrid(GridCells.Adaptive(120.dp)) {
                    items(members, key = { it.id }) { mm ->
                        Column(Modifier.padding(6.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable {
                            val f = fails[mm.id]
                            when {
                                f != null && f.first >= 5 && f.second > System.currentTimeMillis() -> banner = tr("Locked — try again later")
                                mm.d.optString("pinHash").isEmpty() -> deviceAuthFirst { ok -> if (ok) { newPin = ""; setPinFor = mm } }
                                else -> { pin = ""; pinFor = mm }
                            }
                        }.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Avatar(mName(app, mm), 56); PersonThemed(app, mm.d.optString("userID")) { Text(mName(app, mm), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) }
                        }
                    }
                }
            } else {
                val me = mActor(m)
                val myRoles = c.roles().filter { r -> if (r.optString("userID").isEmpty()) r.optString("name") == mName(app, m) else r.optString("userID") == m.d.optString("userID") }.map { it.optString("title") }
                val all = app.store.buildList().filter { it.bkind == "req" && !it.deleted && it.companyID == companyID }
                val mine = all.filter { it.f("a_r") == me }
                val steps = all.filter { r -> ReqFlow.isOpen(r) && (r.f("o_${ReqFlow.index(r.status)}") == me || ReqFlow.roleFor.getOrNull(ReqFlow.index(r.status)) in myRoles) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(tr("Hello") + ", " + mName(app, m), fontWeight = FontWeight.Bold, fontSize = 20.sp); Text(myRoles.joinToString(" · ").ifEmpty { tr("Staff") }) }
                    Button({ logout() }) { Text(tr("Done")) }
                }
                LazyColumn {
                    if ("attendance" in mods) item { KTile("🕘 " + tr("Punch in / out")) { val nm = mName(app, m); app.bg { app.sync.attPunch(m, rec) }; done("$nm — " + tr("punch recorded")) } }
                    if ("stockreq" in mods) items(stores) { s -> KTile("🛒 " + tr("Requirement") + " · " + s.btitle) { last = System.currentTimeMillis(); raiseIn = s } }
                    if ("grievance" in mods) item { KTile("❗ " + tr("Grievance / complaint")) { last = System.currentTimeMillis(); voiceType = "grievance" } }
                    if ("feedback" in mods) item { KTile("⭐ " + tr("Give feedback")) { last = System.currentTimeMillis(); voiceType = "feedback" } }
                    if ("stockcheck" in mods && steps.isNotEmpty()) {
                        item { Text(tr("Waiting for you"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp)) }
                        items(steps) { r -> Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { actOn = r }) { Text("${r.btitle} · ${r.f("qty")} ${r.f("unit")} — ${r.status}", fontWeight = FontWeight.SemiBold); ReqTracker(r, app, true) } }
                    }
                    if ("track" in mods) {
                        item { Text(tr("My requirements"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp)) }
                        items(mine.sortedByDescending { it.created }.take(10)) { r -> Column(Modifier.padding(vertical = 6.dp)) { Text("${r.btitle} · ${r.f("qty")} ${r.f("unit")}", fontWeight = FontWeight.SemiBold); ReqTracker(r, app) } }
                    }
                    item { Text(tr("You'll be logged out after 45 seconds without a touch."), fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp)) }
                }
            }
        }
    }
    }
    }
    if (settingsOpen) KioskSettingsDialog(app, startID, wall, { w -> wall = w; wallVer++; app.store.setPref("kiosk.wall", w) }, extraPref, { e -> extraPref = e; app.store.setPref("kiosk.companies", e) }) { settingsOpen = false }
    pinFor?.let { mm ->
        AlertDialog({ pinFor = null }, title = { Text(mName(app, mm)) }, text = {
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6) }, label = { Text(tr("Kiosk PIN")) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        }, confirmButton = {
            TextButton({
                if (kioskPinHash(pin) == mm.d.optString("pinHash")) { fails.remove(mm.id); pinFor = null; member = mm; last = System.currentTimeMillis() }
                else { val n = (fails[mm.id]?.first ?: 0) + 1; fails[mm.id] = n to System.currentTimeMillis() + 15 * 60_000; pin = ""
                    if (n >= 5) { pinFor = null; banner = tr("Too many wrong PINs — locked for 15 minutes") } }
            }) { Text("OK") }
        }, dismissButton = { TextButton({ pinFor = null }) { Text(tr("Cancel")) } })
    }
    setPinFor?.let { mm ->
        AlertDialog({ setPinFor = null }, title = { Text(tr("Set kiosk PIN") + " · " + mName(app, mm)) }, text = {
            OutlinedTextField(newPin, { newPin = it.filter(Char::isDigit).take(6) }, label = { Text(tr("New 6-digit PIN")) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        }, confirmButton = {
            TextButton({
                val d = JSONObject(mm.d.toString()).put("pinHash", kioskPinHash(newPin))
                app.bg { app.sync.attSaveMember(rec, mm, d) }; setPinFor = null; banner = tr("PIN set — tap your name again")
            }, enabled = newPin.length == 6) { Text(tr("Save")) }
        }, dismissButton = { TextButton({ setPinFor = null }) { Text(tr("Cancel")) } })
    }
    if (visitor) AlertDialog(onDismissRequest = { visitor = false }, title = { Text(tr("Visitor")) }, text = {
        Column {
            OutlinedTextField(vName, { vName = it }, label = { Text(tr("Your name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(vPhone, { vPhone = it.filter { ch -> ch.isDigit() || ch == '+' }.take(15) }, label = { Text(tr("Phone number")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(tr("Your name and number go with what you send, so the company can reply."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ visitor = false; vType = "feedback" }, enabled = vName.isNotBlank()) { Text("⭐ " + tr("Give feedback")) }
            TextButton({ visitor = false; vType = "grievance" }, enabled = vName.isNotBlank()) { Text("❗ " + tr("Grievance / complaint")) }
        }
    }, confirmButton = { PlainButton({ visitor = false }) { Text(tr("Cancel")) } })
    vType?.let { t -> VoiceDialog(app, rec, t, vName.trim() + " (visitor" + (if (vPhone.isEmpty()) "" else " · $vPhone") + ")", "", "kiosk", { vType = null }) { msg -> vType = null; banner = msg } }
    voiceType?.let { t -> member?.let { mm -> VoiceDialog(app, rec, t, mName(app, mm), mm.d.optString("userID"), "kiosk", { voiceType = null }) { msg -> done(msg) } } }
    raiseIn?.let { s -> ReqRaiseDialog(app, s, member?.let { mActor(it) }, member?.let { mName(app, it) + " (via kiosk)" }) { raiseIn = null; done(tr("Requirement raised")) } }
    actOn?.let { r -> ReqActDialog(app, r, member?.let { mActor(it) }, member?.let { mName(app, it) + " (via kiosk)" }) { actOn = null; done(tr("Step done — thank you")) } }
    val activity = LocalContext.current as? androidx.fragment.app.FragmentActivity
    fun deviceAuth(done: (Boolean) -> Unit) {
        val a = activity ?: return done(true)
        val prompt = androidx.biometric.BiometricPrompt(a, androidx.core.content.ContextCompat.getMainExecutor(a),
            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) { done(true) }
            })
        val info = androidx.biometric.BiometricPrompt.PromptInfo.Builder().setTitle("Exit Kiosk Pro")
            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
        runCatching { prompt.authenticate(info) }.onFailure { done(true) }
    }
    if (exit) {
        AlertDialog({ exit = false }, title = { Text(tr("Exit kiosk")) }, text = {
            Column { Text(tr("Owner or admin: confirm with your phone screen lock.")) }
        }, confirmButton = { TextButton({ exit = false; deviceAuth { ok -> if (ok) onExit() } }) { Text(tr("Exit")) } },
            dismissButton = { TextButton({ exit = false }) { Text(tr("Stay")) } })
    }
}

private fun mName(app: AppState, m: Rec): String {
    // The name on the member's own record first. On a shared kiosk "You" (whoever set the tablet up) and "Someone"
    // (a member this tablet has no chat with) are not names anyone can find and tap.
    val own = m.memberName
    if (own.isNotEmpty()) return own
    val u = m.d.optString("userID")
    return when {
        u.isEmpty() -> ""
        u == app.store.me -> app.store.myName.ifBlank { app.store.name(u) }
        else -> app.store.name(u)
    }
}
private fun mActor(m: Rec) = m.d.optString("userID").ifEmpty { "name:" + "${m.d.optString("first")} ${m.d.optString("last")}".trim() }

@Composable
private fun KTile(title: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onClick).padding(22.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** Stock requirements waiting at given stages — shown in Procurement (0), Vendors (1, 3) and Finance (2). */
@Composable
fun ReqInbox(app: AppState, stages: List<Int>, title: String, open: ((Page) -> Unit)? = null, company: String = "") {
    val reqs = remember(app.tick, company) { app.store.buildList().filter { it.bkind == "req" && !it.deleted && ReqFlow.isOpen(it) && ReqFlow.index(it.status) in stages && (company.isEmpty() || it.companyID == company) }.sortedByDescending { it.created } }
    if (reqs.isEmpty()) return
    var act by remember { mutableStateOf<Rec?>(null) }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f)).padding(14.dp)) {
        Text(tr(title) + " · ${reqs.size}", fontWeight = FontWeight.Bold)
        reqs.take(30).forEach { r ->
            Column(Modifier.fillMaxWidth().padding(top = 10.dp).clickable { if (open != null) open(Page.Req(r.id)) else if (app.sync.reqCanAct(r)) act = r }) {
                Row { Text(r.btitle, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Text("${r.f("qty")} ${r.f("unit")}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("${app.store.buildRec(r.projectID)?.btitle ?: "Store"} · raised by ${r.f("an_r")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ReqTracker(r, app, compact = true)
            }
        }
    }
    act?.let { r -> ReqActDialog(app, r) { act = null } }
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


// ---------------------------------------------------------------- Kiosk: wallpaper and companies (this device only)

object KioskWalls {
    val gradients: List<Pair<String, List<Long>>> = listOf(
        "Violet" to listOf(0xFF4B2FBF, 0xFFB06AB3), "Ocean" to listOf(0xFF0F9B8E, 0xFF3A7BD5), "Sunrise" to listOf(0xFFF7971E, 0xFFFFD200),
        "Forest" to listOf(0xFF11998E, 0xFF38EF7D), "Rose" to listOf(0xFFF0567A, 0xFF7B3FE4), "Night" to listOf(0xFF0F2027, 0xFF2C5364))

    /** Saves the chosen picture, scaled down, as this device's kiosk wallpaper. */
    fun savePhoto(ctx: android.content.Context, uri: android.net.Uri): Boolean = runCatching {
        val src = ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) } ?: return false
        val scale = minOf(1f, 2000f / maxOf(src.width, src.height))
        val bmp = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
        java.io.File(ctx.filesDir, "kiosk_wall.jpg").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        true
    }.getOrDefault(false)
}

@Composable
private fun KioskSettingsDialog(app: AppState, startID: String, wall: String, setWall: (String) -> Unit, extraPref: String, setExtra: (String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val me = app.store.me
    val mine = remember(app.tick) { app.store.attList().filter { it.ak == "company" && !it.deleted && isStaff(it.d, me) }.sortedBy { it.d.optString("name").lowercase() } }
    val extra = extraPref.split(",").filter { it.isNotEmpty() }.toSet()
    val hasPhoto = java.io.File(ctx.filesDir, "kiosk_wall.jpg").exists()
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && KioskWalls.savePhoto(ctx, uri)) setWall("photo")
    }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Kiosk settings")) }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            Text(tr("Wallpaper behind the kiosk"), fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().clickable { setWall("") }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(wall.isEmpty(), null); Spacer(Modifier.width(8.dp)); Text(tr("App look")) }
            KioskWalls.gradients.forEach { (name, colors) ->
                Row(Modifier.fillMaxWidth().clickable { setWall("grad:$name") }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(wall == "grad:$name", null); Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(width = 44.dp, height = 26.dp).clip(RoundedCornerShape(6.dp)).background(androidx.compose.ui.graphics.Brush.linearGradient(colors.map { Color(it) })))
                    Spacer(Modifier.width(10.dp)); Text(tr(name))
                }
            }
            if (hasPhoto) Row(Modifier.fillMaxWidth().clickable { setWall("photo") }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(wall == "photo", null); Spacer(Modifier.width(8.dp)); Text(tr("Your photo")) }
            TextButton({ pick.launch("image/*") }) { Text("🖼 " + tr("Choose a photo (logo wall, shop front…)")) }
            Text(tr("Companies on this kiosk"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
            mine.forEach { co ->
                val fixed = co.id == startID
                Row(Modifier.fillMaxWidth().clickable(enabled = !fixed) { setExtra((if (co.id in extra) extra - co.id else extra + co.id).sorted().joinToString(",")) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(fixed || co.id in extra, null, enabled = !fixed); Spacer(Modifier.width(8.dp)); Text(co.d.optString("name"))
                }
            }
            Text(tr("With more than one company switched on, people first choose their company, then tap their name. Only companies where you are the owner or an admin can be added."),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(tr("Anyone can also change the language from the globe button on the kiosk."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }, confirmButton = { TextButton(onClose) { Text(tr("Done")) } })
}
