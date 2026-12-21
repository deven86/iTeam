package com.jondhale.iteam

import org.json.JSONObject

// Legal rules for the PC, the same as android/…/LegalMoney.kt and LawPro.kt (those files mix rules with phone screens,
// so the rules are kept here; keep them in step).

object LegalMoney {
    val expenseTypes = listOf("Court fee stamps", "Filing & process fees", "Typing & xerox", "Certified copies", "Notary & affidavit",
        "Travel", "Courier & postage", "Clerk charges", "Counsel / senior advocate fees", "Other")
    const val TEAM_ONLY = "Team only (not the client)"

    data class Totals(val feesDue: Double, val feesPaid: Double, val toRecover: Double, val recovered: Double, val spent: Double) { val totalDue get() = feesDue + toRecover }
    fun totals(kids: List<Rec>): Totals {
        val live = kids.filter { !it.deleted }
        val fees = live.filter { it.kind == "fee" }; val ex = live.filter { it.kind == "expense" }
        return Totals(fees.filter { it.status != "Paid" }.sumOf { it.amount }, fees.filter { it.status == "Paid" }.sumOf { it.amount },
            ex.filter { it.status == "To recover" }.sumOf { it.amount }, ex.filter { it.status == "Recovered" }.sumOf { it.amount }, ex.sumOf { it.amount })
    }
    fun clientCanSee(c: Rec): Boolean = when (c.kind) {
        "expense" -> c.status != "Not recoverable"
        "comment" -> c.s("subtitle") != TEAM_ONLY
        else -> true
    }
}

/** Legal expense → Finance (spent), and its recovery → Finance (received back). Called after saveBiz. */
fun Sync.legalBridge(p: JSONObject) {
    if (p.optString("module") != "legal" || p.optString("kind") != "expense") return
    val matter = store.bizRec(p.optString("parentID"))
    var book = matter?.extra("company").orEmpty()
    if (book.isEmpty() || attCompany(book)?.let { c -> c.optString("ownerID") == me || (c.optJSONArray("admins")?.let { a -> (0 until a.length()).any { a.optString(it) == me } } == true) } != true) book = "personal"
    val ex = p.optJSONObject("extra") ?: JSONObject()
    val byClient = ex.optString("Paid by (advocate / client / firm)").contains("client", true)
    val amount = p.optDouble("amount", 0.0).let { if (it.isNaN()) 0.0 else it }
    val date = p.optDoubleOrNull("date")?.let { SwiftDate.toMillis(it) } ?: System.currentTimeMillis()
    val caseName = matter?.title.orEmpty(); val type = p.optString("subtitle")
    fun put(id: String, dir: String, cat: String, title: String, on: Boolean) {
        val existing = store.finList().firstOrNull { it.id == id }
        if (!on && existing == null) return
        val d = existing?.d?.let { JSONObject(it.toString()) } ?: JSONObject()
        d.put("title", title).put("party", caseName).put("reference", type)
        ex.optString("Payment mode").takeIf { it.isNotEmpty() }?.let { d.put("mode", it) }
        finSave(existing, book, date, amount, dir, "paid", cat, d, deleted = p.optBoolean("deleted") || !on || amount == 0.0, id = id)
    }
    put("fin_le_" + p.optString("id"), "out", "Legal expenses", "Case expense: $type — $caseName", !byClient)
    put("fin_lr_" + p.optString("id"), "in", "Reimbursements", "Expense recovered: $type — $caseName", p.optString("status") == "Recovered" && !byClient)
}

/** A one-page paper for a fee or case expense: Bill while due, Receipt once paid (Payment voucher for the client). */
object LegalPaper {
    fun paid(c: Rec) = c.status in listOf("Paid", "Recovered")
    fun name(c: Rec, isClient: Boolean) = if (paid(c)) (if (isClient) "Payment voucher" else "Receipt") else "Bill"
    fun rows(store: Store, matter: Rec, c: Rec, isClient: Boolean, payer: String = ""): List<Pair<String, String>> {
        val me = store.me
        val own = LawPro.ownClient(store, matter)
        val isClient = isClient && !own
        val advocate = if (own) LawPro.advocateOf(matter) else if (matter.owner == me) store.myName else store.name(matter.owner)
        val client = if (own) payer.ifEmpty { store.myName } else matter.subjectID.let { if (it.isEmpty()) "" else if (it == me) store.myName else store.name(it) }
        val court = listOf(matter.s("subtitle"), matter.extra("Case number"), matter.extra("CNR number")).filter { it.isNotEmpty() }.joinToString(" · ")
        val what = (if (c.kind == "fee") "Professional fee" else "Case expense" + c.s("subtitle").let { if (it.isEmpty()) "" else " — $it" }) + c.title.let { if (it.isEmpty()) "" else ": $it" }
        val whenMs = if (paid(c)) (c.date ?: c.created) else (c.due ?: c.date ?: c.created)
        return listOf("Number" to "L-" + c.id.takeLast(6).uppercase(), "Matter" to matter.title, "Court / case no." to court,
            (if (paid(c)) (if (isClient) "Paid to" else "Received by") else "From") to advocate,
            (if (paid(c)) (if (isClient) "Paid by" else "Received from") else "To") to client,
            "For" to what, "Amount" to money(c.amount), (if (paid(c)) "Date" else "Due by") to dateText(whenMs), "Status" to c.status, "Note" to c.s("notes"))
            .filter { it.second.isNotEmpty() }
    }
}

class LawLine(val id: String, val matterID: String, val ms: Long, val deadline: Boolean, val matter: String, val court: String,
              val caseNo: String, val purpose: String, val advocate: String)

object LawRead {
    val purposes = listOf("Arguments", "Evidence", "Cross-examination", "Filing reply", "Framing of issues", "Orders", "Judgment", "Admission", "Interim application", "Mediation", "Compliance")
    fun court(m: Rec): String = m.extra("Court / bench").ifEmpty { m.s("subtitle").substringBefore(",").trim() }

    /** Other upcoming hearings on the same day in another matter (the clash warning). */
    fun sameDay(store: Store, dayMs: Long, notMatter: String): List<String> {
        val z = java.time.ZoneId.systemDefault()
        fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(z).toLocalDate()
        val want = day(dayMs); val all = store.bizList("legal")
        return all.filter { it.kind == "hearing" && !it.deleted && it.status == "Upcoming" && it.parentID != notMatter && it.date != null && day(it.date!!) == want }
            .mapNotNull { h -> all.firstOrNull { it.id == h.parentID && !it.deleted }?.let { m -> court(m).let { c -> if (c.isEmpty()) m.title else "${m.title} — $c" } } }.distinct().sorted()
    }

    /** Every hearing still to come (or not written up) and every open deadline, across my matters and my case teams. */
    fun diary(store: Store): List<LawLine> {
        val all = store.bizList("legal").filter { !it.deleted }
        val matters = all.filter { it.parentID.isEmpty() }.associateBy { it.id }
        return all.filter { it.kind == "hearing" || it.kind == "deadline" }.mapNotNull { r ->
            val m = matters[r.parentID] ?: return@mapNotNull null
            if (m.owner != store.me && store.conv(m.conv)?.isGroup != true) return@mapNotNull null
            val deadline = r.kind == "deadline"; val st = r.s("status")
            if (if (deadline) st == "Done" else st in listOf("Done", "Adjourned")) return@mapNotNull null
            val ms = r.p.optDoubleOrNull(if (deadline) "due" else "date")?.let { SwiftDate.toMillis(it) } ?: return@mapNotNull null
            LawLine(r.id, m.id, ms, deadline, m.s("title"), court(m), m.extra("Case number"), r.s("title"), m.extra("Advocate in charge"))
        }.sortedBy { it.ms }
    }

    /** 0 date passed · 1 today · 2 tomorrow · 3 this week · 4 later */
    fun bucket(ms: Long): Int {
        val today = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        val diff = Math.floorDiv(ms - today, 86_400_000L)
        return when { diff < 0 -> 0; diff == 0L -> 1; diff == 1L -> 2; diff <= 7 -> 3; else -> 4 }
    }
    val buckets = listOf("Date passed — write what happened", "Today", "Tomorrow", "This week", "Later")
}

/** What happened on the latest date and the next date — to send to the client (same text as the phones). */
object LawUpdate {
    private fun endOfToday(): Long = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        add(java.util.Calendar.DAY_OF_YEAR, 1) }.timeInMillis
    private fun sameDay(a: Long, b: Long): Boolean { val f = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US); return f.format(java.util.Date(a)) == f.format(java.util.Date(b)) }
    private fun day(ms: Long) = if (sameDay(ms, System.currentTimeMillis())) "Today (" + dateText(ms) + ")" else dateText(ms)
    fun lines(m: Rec, kids: List<Rec>): List<String> {
        val live = kids.filter { !it.deleted }
        val hearings = live.filter { it.kind == "hearing" && it.date != null }
        val cut = endOfToday()
        val last = hearings.filter { it.date!! < cut }.maxByOrNull { it.date!! }
        val next = hearings.filter { it.date!! >= cut }.minByOrNull { it.date!! }
        val on = last?.date ?: System.currentTimeMillis()
        val orders = live.filter { it.kind == "order" && sameDay(it.date ?: it.created, on) }
        val out = mutableListOf("⚖️ " + m.title)
        val court = listOf(m.extra("Court / bench"), m.extra("Case number")).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { m.s("subtitle") }
        if (court.isNotBlank()) out += court
        out += ""
        if (last != null) { out += day(last.date!!) + ": " + last.title + (if (last.status.isEmpty()) "" else " — " + last.status); if (last.s("notes").isNotBlank()) out += last.s("notes") }
        else out += "No hearing recorded yet."
        orders.forEach { o -> out += "Order: " + o.title + (if (o.status.isEmpty()) "" else " (" + o.status + ")") }
        out += ""
        out += if (next != null) "Next date: " + java.text.SimpleDateFormat("EEEE, d MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(next.date!!)) +
            (if (next.title.isEmpty()) "" else " — " + next.title) else "Next date: not fixed yet"
        return out
    }
    fun text(m: Rec, kids: List<Rec>) = lines(m, kids).joinToString("\n")
}

/** Case team: the matter moves to a group chat with the people picked; more can be added later (same as the phones). */
object LawTeam {
    private fun sendAll(sync: Sync, m: Rec, conv: String, clearClient: Boolean) {
        (listOf(m) + sync.store.bizList(m.s("module")).filter { it.parentID == m.id && !it.deleted }).forEach { r ->
            val p = JSONObject(r.p.toString()); if (clearClient) p.put("subjectID", ""); sync.saveBiz(p, conv)
        }
    }
    fun make(sync: Sync, m: Rec, people: List<String>) { val conv = sync.createGroup("⚖️ " + m.title.take(40), people); sendAll(sync, m, conv, clearClient = true) }
    fun add(sync: Sync, m: Rec, people: List<String>) { sync.addMembers(m.conv, people); sendAll(sync, m, m.conv, clearClient = false) }
}

// Case file: one document = one item, in folders (same `doc` event as the phones).
object DocFolders {
    fun defaults(module: String): List<String> = when (module) {
        "legal" -> listOf("Pleadings & petitions", "Orders & judgments", "FIR & charge sheet", "Evidence & exhibits", "Applications",
            "Affidavits", "Notices & correspondence", "Vakalatnama & authority", "Drafts", "Fees & receipts", "Other")
        "admissions" -> listOf("Admission form", "Birth certificate", "Leaving / transfer certificate", "Mark sheets", "ID proofs (Aadhaar, APAAR)", "Caste / category certificate",
            "Photos", "Medical", "Fee receipts", "Other")
        else -> listOf("Documents", "Photos", "Receipts", "Other")
    }
}
fun Sync.docs(module: String, recordID: String) = xs("doc").filter { it.s("module") == module && it.s("recordID") == recordID }
fun Sync.docSave(module: String, recordID: String, recordOwner: String, conv: String, title: String, folder: String, dateMs: Long?,
                 notes: String, att: Att, id: String = newID(), deleted: Boolean = false, files: Map<String, ByteArray> = emptyMap()) {
    val p = JSONObject().put("id", id).put("module", module).put("recordID", recordID).put("recordOwner", recordOwner)
        .put("title", title).put("folder", folder).put("notes", notes).put("ref", att.json()).put("deleted", deleted).put("at", SwiftDate.now())
    dateMs?.let { p.put("date", SwiftDate.from(it)) }
    send(conv.ifEmpty { "s_" + me }, ev("doc", p), files = files)
}
