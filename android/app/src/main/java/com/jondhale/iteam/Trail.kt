package com.jondhale.iteam

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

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

/** The trail strip + "Connect to…" for one record. Put it in a Column or a LazyColumn item. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrailBlock(app: AppState, key: String, title: String, convID: String, open: ((Page) -> Unit)?) {
    val links = remember(app.tick) { app.store.bizList("trail").filter { !it.deleted }.sortedBy { it.created } }
    val chain = remember(links, key) {
        val seen = mutableSetOf(key); val out = mutableListOf<Rec>(); var grew = true
        while (grew) { grew = false
            for (l in links) if (out.none { it.id == l.id } && (l.parentID in seen || l.s("subtitle") in seen)) { out += l; seen += l.parentID; seen += l.s("subtitle"); grew = true } }
        out.sortedBy { it.created }
    }
    val nodes = remember(chain) {
        val titles = LinkedHashMap<String, String>(); val kids = mutableMapOf<String, MutableList<String>>(); val hasParent = mutableSetOf<String>()
        chain.forEach { l -> titles[l.parentID] = l.extra("fromTitle"); titles[l.s("subtitle")] = l.extra("toTitle"); kids.getOrPut(l.parentID) { mutableListOf() }.add(l.s("subtitle")); hasParent += l.s("subtitle") }
        val out = mutableListOf<Pair<String, String>>(); val seen = mutableSetOf<String>()
        val stack = ArrayDeque(titles.keys.filter { it !in hasParent }.reversed())
        while (stack.isNotEmpty()) { val k = stack.removeLast(); if (!seen.add(k)) continue; out += k to titles[k].orEmpty(); (kids[k] ?: emptyList<String>()).reversed().forEach { stack.addLast(it) } }
        titles.keys.filter { it !in seen }.forEach { out += it to titles[it].orEmpty() }
        out
    }
    val isLine = remember(chain) { chain.groupBy { it.parentID }.values.none { it.size > 1 } && chain.groupBy { it.s("subtitle") }.values.none { it.size > 1 } }
    var menuFor by remember { mutableStateOf<String?>(null) }
    fun rewrite(order: List<Pair<String, String>>) {
        val old = chain.toList()
        app.bg {
            old.forEach { l -> app.sync.saveBiz(JSONObject(l.p.toString()).put("deleted", true).put("at", SwiftDate.now()), l.conv) }
            for (i in 1 until order.size) { val x = order[i - 1]; val y = order[i]
                app.sync.trailConnect(x.first, if (x.first == key) title else x.second, y.first, if (y.first == key) title else y.second, convID) }
        }
    }
    var picking by remember { mutableStateOf(false) }
    var making by remember { mutableStateOf(false) }
    var cutting by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<Rec?>(null) }
    // Connections that were disconnected (not the ones replaced when steps are re-ordered) and touch this trail.
    val cut = remember(app.tick, chain, key) {
        val ids = mutableSetOf(key); chain.forEach { ids += it.parentID; ids += it.s("subtitle") }
        app.store.bizList("trail").filter { it.deleted && it.extra("cut") == "1" && (it.parentID in ids || it.s("subtitle") in ids) }
            .sortedByDescending { it.extra("cutAt").toDoubleOrNull() ?: 0.0 }
    }
    fun cutLine(l: Rec): String {
        val who = if (l.extra("cutBy") == app.sync.me) tr("you") else l.extra("cutByName")
        val at = l.extra("cutAt").toDoubleOrNull()?.let { dateText(SwiftDate.toMillis(it)) } ?: ""
        return tr("Disconnected by") + " $who · $at"
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(tr("Trail"), fontWeight = FontWeight.Bold)
        if (nodes.isEmpty()) Text(tr("Connect what led to this and what came out of it: meeting —— task —— matter."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
            nodes.forEachIndexed { i, (k, t) ->
                val here = k == key; val visible = here || app.sync.trailExists(k)
                if (i > 0) Text(" —— ", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                Column(Modifier.width(92.dp).combinedClickable(onLongClick = { menuFor = k }) {
                    if (visible && !here && open != null)
                    when (Trail.type(k)) {
                        "task" -> open?.invoke(Page.Task(Trail.id(k)))
                        "meeting" -> open?.invoke(Page.MeetingPage(Trail.id(k)))
                        "req" -> open?.invoke(Page.Req(Trail.id(k)))
                        "build" -> open?.invoke(Page.BuildRec(Trail.id(k)))
                        "crm" -> open?.invoke(Page.Lead(Trail.id(k)))
                        "gym" -> open?.invoke(Page.GymMember(Trail.id(k)))
                        "fin" -> open?.invoke(Page.Finance)
                        else -> app.store.bizRec(Trail.id(k))?.let { open?.invoke(Page.BizParent(it.module, it.id)) }
                    }
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (visible) Trail.icon(k) else "🔒", fontSize = 20.sp)
                    Text(tr(if (visible) Trail.label(k) else "Private"), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (here) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (visible) (if (here) title else t) else tr("Private step"), fontSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center)
                    DropdownMenu(menuFor == k, { menuFor = null }) {
                        if (isLine) {
                            if (i > 0) DropdownMenuItem({ Text("← " + tr("Move left (earlier)")) }, { menuFor = null; rewrite(nodes.toMutableList().apply { add(i - 1, removeAt(i)) }) })
                            if (i < nodes.size - 1) DropdownMenuItem({ Text("→ " + tr("Move right (later)")) }, { menuFor = null; rewrite(nodes.toMutableList().apply { add(i + 1, removeAt(i)) }) })
                            DropdownMenuItem({ Text(tr("Remove from this trail")) }, { menuFor = null; rewrite(nodes.filter { it.first != k }) })
                        } else DropdownMenuItem({ Text(tr("This trail has branches — it can't be re-ordered.")) }, { menuFor = null })
                    }
                }
            }
        }
        val branches = remember(chain, key) {
            val kids = mutableMapOf<String, MutableList<String>>(); val titles = sortedMapOf<String, String>(); val hasParent = mutableSetOf<String>()
            chain.forEach { l -> kids.getOrPut(l.parentID) { mutableListOf() }.add(l.s("subtitle")); hasParent += l.s("subtitle"); titles[l.parentID] = l.extra("fromTitle"); titles[l.s("subtitle")] = l.extra("toTitle") }
            val out = mutableListOf<String>()
            if (kids.values.any { it.size > 1 }) {
                val seen = mutableSetOf<String>()
                val stack = ArrayDeque(titles.keys.filter { it !in hasParent }.reversed().map { it to 0 })
                while (stack.isNotEmpty()) {
                    val (k, depth) = stack.removeLast()
                    if (!seen.add(k)) continue
                    val name = if (k == key) title else if (app.sync.trailExists(k)) titles[k].orEmpty() else "Private step"
                    out += "      ".repeat(depth) + (if (depth > 0) "└ " else "● ") + name + if (k == key) "  ◀ this one" else ""
                    (kids[k] ?: emptyList<String>()).reversed().forEach { stack.addLast(it to depth + 1) }
                }
            }
            out
        }
        if (branches.isNotEmpty()) { Text(tr("Branches"), fontSize = 12.sp, fontWeight = FontWeight.Bold); branches.forEach { Text(it, fontSize = 12.sp) } }
        if (nodes.size > 1 && isLine) Text(tr("Wrong order? Press and hold a step, then choose Move left or Move right."), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        chain.forEach { l -> Text("• ${l.title} — ${l.extra("byName")} · ${dateText(l.created)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (nodes.isNotEmpty()) {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            var busy by remember { mutableStateOf(false) }
            TextButton({ busy = true; WorkflowPdf.share(app, ctx, nodes.map { if (it.first == key) key to title else it }, title) { busy = false } }, enabled = !busy) {
                Text("📄 " + tr(if (busy) "Making the PDF…" else "Whole workflow (PDF, with attachments)"))
            }
        }
        if (cut.isNotEmpty()) {
            Text(tr("Disconnected"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            cut.take(6).forEach { Text("${it.title} — ${cutLine(it)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (chain.isNotEmpty()) TextButton({ cutting = true }) { Text("✂️ " + tr("Disconnect a connection…")) }
        TextButton({ picking = true }) { Text("🔗 " + tr("Connect to a meeting, task, record…")) }
        if (convID.isNotEmpty()) TextButton({ making = true }) { Text("➕ " + tr("Create a task from this")) }
    }
    // Every connection of this trail with a plain "Disconnect" (asked 10 Dec 2026).
    if (cutting) AlertDialog(onDismissRequest = { cutting = false }, title = { Text(tr("Disconnect")) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            chain.forEach { l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.title, fontSize = 14.sp)
                        Text("${l.extra("byName")} · ${dateText(l.created)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (app.sync.trailCanCut(l, app.sync.me)) OutlinedButton({ asking = l }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(tr("Disconnect")) }
                    else Text("🔒")
                }
            }
            if (cut.isNotEmpty()) {
                Text(tr("Disconnected"), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                cut.forEach { Text("${it.title} — ${cutLine(it)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text(tr("Disconnecting removes only that connection. Both items stay as they are, and everyone in the chat sees who disconnected it. A connection can be disconnected by the person who made it, the owner of either item, or an admin of the group."), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        } },
        confirmButton = { PlainButton({ cutting = false }) { Text(tr("Close")) } })
    asking?.let { l ->
        AlertDialog(onDismissRequest = { asking = null }, title = { Text(tr("Disconnect this connection?")) },
            text = { Text("“${l.extra("fromTitle")}” → “${l.extra("toTitle")}”\n" + tr("Both stay as they are. Only the connection between them is removed.")) },
            confirmButton = { DangerButton({ asking = null; if (chain.size <= 1) cutting = false; app.bg { app.sync.trailCut(l) } }) { Text(tr("Disconnect")) } },
            dismissButton = { TextButton({ asking = null }) { Text(tr("Cancel")) } })
    }
    if (making) AlertDialog(onDismissRequest = { making = false }, title = { Text(tr("Create a task from this?")) },
        text = { Text(tr("A task with the same name is created in the same chat and connected as the next step. You can rename and assign it in Tasks.")) },
        confirmButton = { TextButton({
            making = false
            val tid = newID()
            app.bg {
                app.sync.createTask(convID, title, "From: ${Trail.label(key)} “$title”", emptyList(), null, 1, true, taskID = tid)
                app.sync.trailConnect(key, title, "task:$tid", title, convID)
            }
        }) { Text(tr("Create")) } },
        dismissButton = { TextButton({ making = false }) { Text(tr("Cancel")) } })
    if (picking) {
        var tab by remember { mutableIntStateOf(0) }
        var search by remember { mutableStateOf("") }
        var next by remember { mutableStateOf(true) }
        val options: List<Pair<String, String>> = remember(tab, search, app.tick) {
            when (tab) {
                0 -> app.store.taskList().sortedByDescending { it.p.optDouble("createdAt", 0.0) }.map { "task:${it.id}" to it.title }
                1 -> app.sync.xs("meet").filter { !it.deleted }.sortedByDescending { it.p.optDouble("start", 0.0) }.map { "meeting:${it.id}" to it.s("title") }
                2 -> app.store.bizList().filter { it.parentID.isEmpty() && !it.deleted && it.module !in listOf("trail", "ledger", "talk") }.sortedByDescending { it.created }.map { "biz:${it.id}" to it.title }
                3 -> app.store.buildList().filter { it.bkind == "req" && !it.deleted }.sortedByDescending { it.created }.map { "req:${it.id}" to "${it.f("code")} ${it.btitle}" }
                else -> app.store.buildList().filter { it.bkind != "req" && !it.deleted }.sortedByDescending { it.created }.map { "build:${it.id}" to it.btitle }
            }.filter { it.first != key && (search.isBlank() || it.second.contains(search.trim(), true)) }.take(60)
        }
        AlertDialog(onDismissRequest = { picking = false }, title = { Text(tr("Connect to…")) }, text = {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState())) { listOf("Tasks", "Meetings", "Records", "Stock", "Builder").forEachIndexed { i, l -> FilterChip(tab == i, { tab = i }, { Text(tr(l)) }, Modifier.padding(end = 6.dp)) } }
                Row { FilterChip(next, { next = true }, { Text(tr("Next step")) }, Modifier.padding(end = 6.dp)); FilterChip(!next, { next = false }, { Text(tr("Earlier step")) }) }
                OutlinedTextField(search, { search = it }, placeholder = { Text(tr("Search")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    options.forEach { (k, t) ->
                        Text(Trail.icon(k) + " " + t, Modifier.fillMaxWidth().clickable {
                            picking = false
                            app.bg { if (next) app.sync.trailConnect(key, title, k, t, convID) else app.sync.trailConnect(k, t, key, title, convID) }
                        }.padding(vertical = 10.dp))
                    }
                    if (options.isEmpty()) Text(tr("None"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }, confirmButton = { PlainButton({ picking = false }) { Text(tr("Cancel")) } })
    }
}

/** Money against one record: claims, confirmations, refunds both ways.
 * [choose]: the record does not belong to one company (pet, gym, task…), so each entry asks Personal or a company. */
@Composable
fun LedgerBlock(app: AppState, key: String, title: String, convID: String, company: String, cancelled: Boolean = false, choose: Boolean = true) {
    val entries = remember(app.tick) { app.store.bizList("ledger").filter { it.parentID == key && !it.deleted }.sortedBy { it.created } }
    val gone = remember(app.tick) { app.store.bizList("ledger").filter { it.parentID == key && it.deleted }.sortedBy { it.created } }
    var showGone by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Rec?>(null) }
    val me = app.sync.me
    var adding by remember { mutableStateOf(false) }
    var deciding by remember { mutableStateOf<Rec?>(null) }
    val confirmed = entries.filter { it.status == "Confirmed" }
    val out = confirmed.filter { (Trail.kind(it.kind)?.sign ?: 0) < 0 }.sumOf { it.amount }
    val inn = confirmed.filter { (Trail.kind(it.kind)?.sign ?: 0) > 0 }.sumOf { it.amount }
    val waiting = entries.count { it.status in listOf("Claimed", "Owner approved") }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(tr("Money"), fontWeight = FontWeight.Bold)
        if (entries.isNotEmpty()) Text("${tr("Paid out")} ${money(out)} · ${tr("Received")} ${money(inn)} · ${tr("Net")} ${money(inn - out)}", fontWeight = FontWeight.SemiBold)
        if (waiting > 0) Text("⏳ $waiting " + tr("waiting for Accounts — not counted yet"), color = Color(0xFFF57C00), fontSize = 12.sp)
        if (cancelled) {
            val settled = entries.filter { it.status != "Rejected" && it.kind in listOf("cancelFee", "credit") }.sumOf { it.amount }
            val open = kotlin.math.abs(inn - out) - settled
            if (open > 0.5) Text("⚠️ " + tr("Cancelled, but") + " ${money(open)} " + tr(if (out > inn) "is still paid out. Enter “Refund received back”, a cancellation charge, or keep it as credit." else "is still held. Enter “Refund paid back”, a cancellation charge, or keep it as credit."),
                color = MaterialTheme.colorScheme.error, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        entries.forEach { r ->
            val k = Trail.kind(r.kind)
            Column(Modifier.fillMaxWidth().clickable(enabled = r.status in listOf("Claimed", "Owner approved")) { deciding = r }.padding(vertical = 6.dp)) {
                Text("${k?.title ?: r.kind} · ${money(r.amount)}")
                Text(listOf(r.extra("mode"), r.extra("ref"), dateText(r.created), "by " + r.extra("byName")).filter { it.isNotEmpty() }.joinToString(" · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(when (r.status) {
                    "Confirmed" -> "✅ Confirmed by ${r.extra("confirmedBy")} · ${r.extra("confirmedAt")}" + r.extra("proof").let { if (it.isEmpty()) "" else " · $it" }
                    "Rejected" -> "❌ Rejected by ${r.extra("rejectedBy")}"
                    "Owner approved" -> "👑 Owner approved — waiting for Accounts"
                    else -> if (app.sync.ledgerNeedsOwner(r)) "Above the refund limit — waiting for the owner" else "Claimed — waiting for Accounts"
                }, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (r.status == "Confirmed") Color(0xFF2E7D32) else if (r.status == "Rejected") MaterialTheme.colorScheme.error else Color(0xFFF57C00))
                Text(tr("Delete"), fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.clickable {
                    val why = app.sync.ledgerDeleteBlock(r); if (why != null) app.toast = tr(why) else deleting = r
                }.padding(top = 2.dp))
            }
        }
        if (gone.isNotEmpty()) {
            TextButton({ showGone = !showGone }) { Text(tr("Deleted entries") + " (${gone.size})") }
            if (showGone) gone.forEach { r ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("${Trail.kind(r.kind)?.title ?: r.kind} · ${money(r.amount)}", color = MaterialTheme.colorScheme.onSurfaceVariant, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)
                    Text(tr("Deleted by") + " ${r.extra("deletedBy").ifEmpty { app.store.name(r.owner) }} · ${r.extra("deletedAt")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (r.owner == me) Text(tr("Restore"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { app.bg { app.sync.ledgerRestore(r) } })
                }
            }
        }
        TextButton({ adding = true }) { Text("💰 " + tr("Advance, payment, refund or cancellation…")) }
    }
    if (adding) {
        var kind by remember { mutableStateOf("advanceOut") }; var amount by remember { mutableStateOf("") }
        var mode by remember { mutableStateOf("Cash") }; var ref by remember { mutableStateOf("") }; var note by remember { mutableStateOf("") }
        var whose by remember { mutableStateOf(if (choose) (entries.lastOrNull()?.extra("company") ?: company) else company) }
        val books = remember { app.sync.crmCompanies() }
        AlertDialog(onDismissRequest = { adding = false }, title = { Text(tr("Money entry")) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (choose) {
                    Text(tr("Whose money"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        FilterChip(whose.isEmpty(), { whose = "" }, { Text(tr("Personal")) }, Modifier.padding(end = 6.dp))
                        books.forEach { b -> FilterChip(whose == b.first, { whose = b.first }, { Text(b.second) }, Modifier.padding(end = 6.dp)) }
                    }
                    Text(tr(if (whose.isEmpty()) "Goes to your Personal book in Finance." else "Goes to this company's book in Finance, after its Accounts confirm it."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Trail.kinds.forEach { k -> Row(Modifier.fillMaxWidth().clickable { kind = k.id }, verticalAlignment = Alignment.CenterVertically) { RadioButton(kind == k.id, { kind = k.id }); Text(tr(k.title)) } }
                OutlinedTextField(amount, { amount = it }, label = { Text(tr("Amount")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState())) { Trail.modes.forEach { m -> FilterChip(mode == m, { mode = m }, { Text(m) }, Modifier.padding(end = 6.dp)) } }
                OutlinedTextField(ref, { ref = it }, label = { Text(tr("Reference (UTR, cheque no.)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text(tr("Note")) }, modifier = Modifier.fillMaxWidth())
                Text(tr("It is only a claim until Accounts confirms it. Confirmed money goes to Finance."), fontSize = 12.sp)
            }
        }, confirmButton = { TextButton({
            val a = amount.replace(",", "").toDoubleOrNull() ?: 0.0; val k = kind; val m = mode; val rf = ref; val n = note
            adding = false
            val w = whose
            app.bg { app.sync.ledgerAdd(key, title, convID, w, k, a, m, rf, n) }
        }, enabled = (amount.replace(",", "").toDoubleOrNull() ?: 0.0) > 0) { Text(tr("Save")) } }, dismissButton = { TextButton({ adding = false }) { Text(tr("Cancel")) } })
    }
    deleting?.let { r ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(tr("Delete this money entry?")) },
            text = { Text(tr("It leaves the totals and moves to “Deleted entries” here, with your name and the time. If it was confirmed, it leaves Finance too. You can restore it.")) },
            confirmButton = { TextButton({ deleting = null; app.bg { app.sync.ledgerDelete(r) } }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ deleting = null }) { Text(tr("Cancel")) } })
    }
    deciding?.let { r ->
        val comp = r.extra("company")
        val needsOwner = app.sync.ledgerNeedsOwner(r)
        val isOwner = if (comp.isEmpty()) r.owner == me else app.sync.ledgerIsOwner(comp, me)
        val canConfirm = comp.isEmpty() || app.sync.ledgerCanConfirm(comp, me)
        var proof by remember(r.id) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { deciding = null }, title = { Text(tr("Confirm money")) }, text = {
            Column {
                Text("${Trail.kind(r.kind)?.title ?: r.kind} · ${money(r.amount)}", fontWeight = FontWeight.Bold)
                Text(r.title); Text(tr("Entered by") + " " + r.extra("byName"), fontSize = 12.sp)
                if (needsOwner && !isOwner) Text("🔒 " + tr("This refund is above the company limit. The owner must approve it first."))
                else if (!needsOwner && canConfirm) OutlinedTextField(proof, { proof = it }, label = { Text(tr("Proof: UTR / cheque no. / receipt no.")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                else if (!needsOwner) Text("🔒 " + tr("Only Accounts (or the owner) can confirm this."))
            }
        }, confirmButton = {
            if (needsOwner && isOwner) TextButton({ deciding = null; app.bg { app.sync.ledgerDecide(r, "Owner approved") } }) { Text(tr("Approve refund")) }
            else if (!needsOwner && canConfirm) TextButton({ val pf = proof; deciding = null; app.bg { app.sync.ledgerDecide(r, "Confirmed", pf) } }) { Text(tr("Confirm")) }
        }, dismissButton = {
            Row {
                if ((needsOwner && isOwner) || (!needsOwner && canConfirm)) TextButton({ deciding = null; app.bg { app.sync.ledgerDecide(r, "Rejected") } }) { Text(tr("Reject"), color = MaterialTheme.colorScheme.error) }
                TextButton({ deciding = null }) { Text(tr("Close")) }
            }
        })
    }
}


/** 💬 Comments on any record (module "talk"), shared in the record's chat. */
@Composable
fun TalkBlock(app: AppState, key: String, title: String, convID: String) {
    val items = remember(app.tick) { app.store.bizList("talk").filter { it.parentID == key && !it.deleted }.sortedBy { it.created } }
    var text by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(tr("Comments"), fontWeight = FontWeight.Bold)
        items.forEach { c ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(c.title)
                Text("${c.extra("byName")} · ${dateText(c.created)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, placeholder = { Text(tr("Add a comment")) }, modifier = Modifier.weight(1f))
            TextButton({
                val t = text.trim(); text = ""
                app.bg {
                    app.sync.saveBiz(Biz.new("talk", "comment", key).put("id", "tlk_" + newID()).put("title", t).put("subtitle", title)
                        .put("date", SwiftDate.now()).put("extra", JSONObject().put("byName", app.store.myName)), convID)
                }
            }, enabled = text.isNotBlank()) { Text(tr("Send")) }
        }
    }
}

/** Settings → My kiosk PIN: set or change my own PIN for each company kiosk. */
@Composable
fun MyKioskPinDialog(app: AppState, onClose: () -> Unit) {
    val me = app.store.me
    val mine = remember(app.tick) { app.store.attList().filter { it.ak == "member" && !it.deleted && it.d.optString("userID") == me } }
    var pick by remember { mutableStateOf(mine.firstOrNull()?.id ?: "") }
    var pin by remember { mutableStateOf("") }
    val mm = mine.firstOrNull { it.id == pick }
    val comp = mm?.let { app.store.attRec(it.s("companyID")) }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("My kiosk PIN")) }, text = {
        Column {
            if (mine.isEmpty()) Text(tr("You are not a member of any company yet."))
            else {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    mine.forEach { m -> FilterChip(pick == m.id, { pick = m.id }, { Text(app.store.attRec(m.s("companyID"))?.d?.optString("name").orEmpty().ifEmpty { tr("Company") }) }, Modifier.padding(end = 6.dp)) }
                }
                Text(tr(if (mm?.d?.optString("pinHash").isNullOrEmpty()) "No PIN set yet." else "A PIN is set. Enter a new one to change it."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6) }, label = { Text(tr("New 6-digit PIN")) }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword))
                Text(tr("Only you should know it. You use it on the company kiosk."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }, confirmButton = {
        TextButton({
            if (mm != null && comp != null) { val d = JSONObject(mm.d.toString()).put("pinHash", kioskPinHash(pin)); app.bg { app.sync.attSaveMember(comp, mm, d) } }
            onClose()
        }, enabled = pin.length == 6 && mm != null && comp != null) { Text(tr("Save")) }
    }, dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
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

@Composable
fun TaskHistoryDialog(app: AppState, taskID: String, title: String, onClose: () -> Unit) {
    val lines = remember(app.tick) {
        val a = runCatching { org.json.JSONArray(app.store.pref("tasklog.$taskID", "[]")) }.getOrDefault(org.json.JSONArray())
        (0 until a.length()).map { a.getJSONObject(it) }.reversed()
    }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("History") + " — " + title) }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            if (lines.isEmpty()) Text(tr("Nothing recorded yet. Changes made from this version onwards are kept here."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            lines.forEach { l ->
                Column(Modifier.padding(vertical = 5.dp)) {
                    Text(l.optString("t"), fontSize = 14.sp)
                    Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(l.optLong("at"))), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }, confirmButton = { PlainButton(onClose) { Text(tr("Close")) } })
}

/** Whole workflow (PDF): every connected step with its details, entries, money and documents, then the attached files as pages. Same as the iPhone's WorkflowPDF. */
object WorkflowPdf {
    private fun day(ms: Long?) = ms?.let { dateText(it) } ?: ""
    private fun kv(k: String, v: String) = if (v.isBlank()) null else "$k: $v"

    fun build(app: AppState, nodes: List<Pair<String, String>>): Pair<List<String>, List<Pair<String, Att>>> {
        val lines = mutableListOf<String>()
        val files = mutableListOf<Pair<String, Att>>()
        lines += "${nodes.size} connected steps: " + nodes.joinToString(" → ") { Trail.label(it.first) + " · " + it.second }
        nodes.forEachIndexed { i, (key, title) ->
            val type = Trail.type(key); val id = Trail.id(key)
            val head = "${i + 1}. $title"
            lines += "## ${i + 1}. ${Trail.label(key)} — $title"
            val refs = mutableListOf<Att>()
            when (type) {
                "task" -> app.store.taskList().firstOrNull { it.id == id }?.let { t ->
                    lines += listOfNotNull(kv("Status", t.status), kv("Due", day(t.due)), kv("Assigned to", t.assignees.joinToString(", ") { app.store.name(it) }),
                        kv("Created by", app.store.name(t.createdBy)), kv("Notes", t.p.optString("notes")))
                    app.sync.xs("taskFile").filter { it.s("taskID") == id && !it.deleted }.forEach { f ->
                        f.p.optJSONObject("attachment")?.let { refs += Att.from(it) } ?: f.s("url").takeIf { it.isNotEmpty() }?.let { lines += "🔗 ${f.s("title")}: $it" }
                    }
                } ?: run { lines += "Not on this phone." }
                "meeting" -> app.sync.xs("meet").firstOrNull { it.id == id }?.let { m ->
                    lines += listOfNotNull(kv("When", m.p.optDoubleOrNull("start")?.let { dateText(SwiftDate.toMillis(it)) } ?: ""),
                        kv("Where", if (m.p.optBoolean("online")) m.s("link") else m.s("place")), kv("Status", m.s("status")))
                    m.p.optJSONArray("agenda")?.let { a -> if (a.length() > 0) { lines += "Agenda:"; (0 until a.length()).forEach { lines += "  ${it + 1}. ${a.optString(it)}" } } }
                    kv("Notes", m.s("notes"))?.let { lines += it }
                    kv("Minutes", m.s("minutes"))?.let { lines += it }
                } ?: run { lines += "Not on this phone." }
                "req", "build" -> app.store.buildList().firstOrNull { it.id == id && !it.deleted }?.let { r ->
                    kv("Status", r.s("status"))?.let { lines += it }
                    r.d.optJSONObject("f")?.let { f -> f.keys().asSequence().sorted().forEach { k -> kv(k.replaceFirstChar { it.uppercase() }, f.optString(k))?.let { lines += it } } }
                    refs += Att.list(r.d.optJSONArray("files"))
                    val kids = app.sync.bChildren(id).sortedBy { it.created }
                    if (kids.isNotEmpty()) { lines += "Entries (${kids.size}):"; kids.forEach { c -> lines += "  ${dateText(c.created)} · ${c.btitle} · ${c.s("status")}"; refs += Att.list(c.d.optJSONArray("files")) } }
                } ?: run { lines += "Not on this phone." }
                "crm", "gym", "event" -> lines += "Open it in iTeam for full details."
                else -> app.store.bizRec(id)?.let { r ->
                    lines += listOfNotNull(kv("Module", BizSpecs.all.firstOrNull { it.module == r.module }?.title ?: r.module), kv("Details", r.s("subtitle")),
                        kv("Status", r.s("status")), kv("Date", day(r.date)), kv("Due", day(r.due)), kv("Amount", if (r.amount != 0.0) money(r.amount) else ""), kv("Phone", r.s("phone")))
                    r.p.optJSONObject("extra")?.let { e -> e.keys().asSequence().sorted().filter { it !in listOf("byName", "fromTitle", "toTitle") }.forEach { k -> kv(k.replaceFirstChar { it.uppercase() }, e.optString(k))?.let { lines += it } } }
                    kv("Notes", r.s("notes"))?.let { lines += it }
                    refs += Att.list(r.p.optJSONArray("files"))
                    val kids = app.store.bizList(r.module).filter { it.parentID == id && !it.deleted }.sortedBy { it.date ?: it.created }
                    if (kids.isNotEmpty()) { lines += "Entries (${kids.size}):"; kids.forEach { c ->
                        lines += "  ${day(c.date ?: c.created)} · ${c.s("kind")} · ${c.title} · ${c.s("status")}" + if (c.amount != 0.0) " · ${money(c.amount)}" else ""
                        refs += Att.list(c.p.optJSONArray("files")) } }
                } ?: run { lines += "Not on this phone." }
            }
            val ledger = app.store.bizList("ledger").filter { it.parentID == key && !it.deleted }.sortedBy { it.date ?: it.created }
            if (ledger.isNotEmpty()) { lines += "Money:"; ledger.forEach { l ->
                lines += "  ${day(l.date ?: l.created)} · ${Trail.kind(l.s("kind"))?.title ?: l.s("kind")} · ${money(l.amount)} · ${l.s("status")}"; refs += Att.list(l.p.optJSONArray("files")) } }
            val docs = app.sync.xs("doc").filter { it.s("recordID") == id && !it.deleted }.sortedBy { it.created }
            if (docs.isNotEmpty()) { lines += "Documents (${docs.size}):"; docs.forEachIndexed { j, d ->
                lines += "  D-${j + 1} · ${d.s("title")} · ${d.s("folder")}"; d.p.optJSONObject("ref")?.let { o -> runCatching { refs += Att.from(o) } } } }
            refs.distinctBy { it.id }.filter { a -> files.none { it.second.id == a.id } }.forEach { files += head to it }
        }
        if (files.isNotEmpty()) { lines += "## Attachments (${files.size})"; files.forEachIndexed { j, (h, a) -> lines += "A-${j + 1} · ${a.name} — $h" }; lines += "PDFs and photos follow as pages after this report." }
        return lines to files
    }

    /** Downloads the files (off the main thread), then makes the PDF and offers to share it. */
    fun share(app: AppState, ctx: android.content.Context, nodes: List<Pair<String, String>>, title: String, done: () -> Unit) {
        Thread {
            val (lines, files) = runCatching { build(app, nodes) }.getOrElse { listOf("Couldn't read the workflow: ${it.message}") to emptyList() }
            val got = files.mapNotNull { (_, a) ->
                val m = a.mime.lowercase(); val n = a.name.lowercase()
                if (!(m.contains("pdf") || m.startsWith("image") || n.endsWith(".pdf") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png"))) null
                else runCatching { Media.load(ctx, app.sync.cloudKit, a) to a.name }.getOrNull()
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                runCatching { Reports.share(ctx, "Workflow", title.ifBlank { "Whole workflow" }, lines, listOf(0xFF6C3EF4, 0xFF28BEE6), extras = got) }
                done()
            }
        }.start()
    }
}
