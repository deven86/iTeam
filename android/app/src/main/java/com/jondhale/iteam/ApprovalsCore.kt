package com.jondhale.iteam

import org.json.JSONObject

// Moved out of Approvals.kt (20 Dec 2026): the PC shows the same one Approvals inbox from the same rules.

/** Where a row opens: each app turns it into its own screen. */
sealed class Go {
    data class Chat(val conv: String) : Go()
    data class Company(val id: String) : Go()
    object Roster : Go()
    data class Req(val id: String) : Go()
    object Finance : Go()
    data class Task(val id: String) : Go()
    data class Society(val id: String) : Go()
    data class Matter(val id: String) : Go()     // Law Pro matter (Today)
    object Meetings : Go()
    object Events : Go()
}

/**
 * One Approvals inbox (same as the iPhone): everything waiting on me from every module — leave and duty swaps,
 * attendance changes, holidays, roster duties, company invitations, stock requirements, payments, refunds/claims,
 * core approvals, task acceptances, society visitors and payment checks. Approve or reject in the row, or open the item.
 */
data class InboxItem(
    val id: String, val module: String, val color: Long, val title: String, val detail: String,
    val amount: Double? = null, val since: Long, val company: String = "", val quick: Boolean = true,
    val approveTitle: String = "Approve", val rejectTitle: String = "Reject",
    val approve: (() -> Unit)? = null, val reject: ((String) -> Unit)? = null, val open: Go? = null,
) {
    val waitingDays get() = ((System.currentTimeMillis() - since) / 86_400_000L).toInt().coerceAtLeast(0)
}

private fun Sync.memberLabel(m: Rec?): String =
    m?.let { it.memberName.ifEmpty { it.d.optString("name") }.ifEmpty { store.name(it.d.optString("userID")) } } ?: ""

/** (waiting on me, raised by me and still waiting on others) */
fun Sync.inbox(): Pair<List<InboxItem>, List<InboxItem>> {
    val forMe = mutableListOf<InboxItem>(); val mine = mutableListOf<InboxItem>()
    runCatching { inboxApprovals(forMe, mine) }
    runCatching { inboxAttendance(forMe, mine) }
    runCatching { inboxStock(forMe, mine) }
    runCatching { inboxFinance(forMe, mine) }
    runCatching { inboxLedger(forMe, mine) }
    runCatching { inboxTasks(forMe, mine) }
    runCatching { inboxSociety(forMe) }
    return forMe.sortedBy { it.since } to mine.sortedByDescending { it.since }
}

private fun Sync.inboxApprovals(forMe: MutableList<InboxItem>, mine: MutableList<InboxItem>) {
    for (a in store.miscList("appr")) {
        if (a.deleted) continue
        val approvers = a.p.optJSONArray("approvers")?.strings() ?: emptyList()
        val d = a.p.optJSONObject("decisions") ?: JSONObject()
        val rejected = approvers.any { d.optJSONObject(it)?.optBoolean("approved") == false }
        val left = approvers.filter { d.optJSONObject(it) == null }
        if (rejected || left.isEmpty()) continue
        val amount = a.p.optDoubleOrNull("amount")
        if (me in left && a.owner != me) {
            forMe += InboxItem("apr:" + a.id, "Approvals", 0xFFFF9500, a.s("title"), "Asked by ${store.name(a.owner)}", amount, a.created,
                approve = { decide(a, true, "", amount) }, reject = { n -> decide(a, false, n, null) }, open = Go.Chat(a.conv))
        } else if (a.owner == me) {
            mine += InboxItem("apr:" + a.id, "Approvals", 0xFFFF9500, a.s("title"), "Waiting for " + left.joinToString(", ") { store.name(it) }, amount, a.created, open = Go.Chat(a.conv))
        }
    }
}

private fun Sync.inboxAttendance(forMe: MutableList<InboxItem>, mine: MutableList<InboxItem>) {
    val all = store.attList()
    val yesterday = AttData.key(System.currentTimeMillis() - 86_400_000L)
    for (r in all) {
        if (r.deleted || (r.status != "pending" && r.status != "waiting")) continue
        val company = store.attRec(r.s("companyID")) ?: continue
        if (company.deleted) continue
        val c = company.d; val cname = c.optString("name")
        val member = store.attRec(r.s("memberID"))
        val who = memberLabel(member)
        val open = Go.Company(company.id)
        when (r.ak) {
            "leave" -> {
                val l = r.d
                val from = l.dateMs("from") ?: r.created; val to = l.dateMs("to") ?: from
                val span = if (AttData.key(from) == AttData.key(to)) dateText(from) else dateText(from) + " – " + dateText(to)
                val theirs = member?.d?.optString("userID").orEmpty()
                if (isStaff(c, me) && theirs != me) {
                    val swapWaiting = leaveSwapCover(r)?.status == "waiting"
                    val overCasual = casualState(company, r)?.over == true
                    val paid = if (l.optBoolean("late") || overCasual) false else l.optBoolean("paid", true)
                    forMe += InboxItem("att:" + r.id, "Leave", 0xFF5856D6, "$who — ${l.optString("type")} leave",
                        span + if (swapWaiting) " · colleague hasn't agreed to the duty swap yet" else l.optString("reason").let { if (it.isEmpty()) "" else " · $it" } + (if (overCasual) " · over the casual leave limit, will be unpaid" else ""),
                        since = r.created, company = cname, quick = !swapWaiting,
                        approve = if (swapWaiting) null else ({ attDecideLeave(r, true, paid) }),
                        reject = { _ -> attDecideLeave(r, false, l.optBoolean("paid", true)) }, open = open)
                } else if (theirs == me) {
                    mine += InboxItem("att:" + r.id, "Leave", 0xFF5856D6, "My ${l.optString("type")} leave", "$span · waiting for $cname", since = r.created, company = cname, open = open)
                }
            }
            "visit" -> {
                val v = r.d; val theirs = member?.d?.optString("userID").orEmpty()
                val whenT = (v.dateMs("from")?.let { dateText(it) + " " + AttData.clock(AttData.minutes(it)) } ?: "") + (v.dateMs("to")?.let { " – " + AttData.clock(AttData.minutes(it)) } ?: "")
                if (isStaff(c, me) && theirs != me) {
                    forMe += InboxItem("att:" + r.id, "Visits", 0xFF34AADC, "$who — visit to ${v.optString("place")}", whenT + v.optString("purpose").let { if (it.isEmpty()) "" else " · $it" },
                        since = r.created, company = cname, approve = { attDecideVisit(r, true, "") }, reject = { n -> attDecideVisit(r, false, n) }, open = open)
                } else if (theirs == me) {
                    mine += InboxItem("att:" + r.id, "Visits", 0xFF34AADC, "My visit to ${v.optString("place")}", "$whenT · waiting for $cname", since = r.created, company = cname, open = open)
                }
            }
            "change" -> if (c.optString("ownerID") == me && r.by != me) {
                forMe += InboxItem("att:" + r.id, "Attendance", 0xFFFF9500, "Attendance change for $who", dateText(AttData.date(r.s("day"))) +
                    r.d.optString("reason").let { if (it.isEmpty()) "" else " · $it" }, since = r.created, company = cname,
                    approve = { attDecideChange(r, true) }, reject = { _ -> attDecideChange(r, false) }, open = open)
            } else if (r.by == me) {
                mine += InboxItem("att:" + r.id, "Attendance", 0xFFFF9500, "Attendance change for $who", "Waiting for the owner", since = r.created, company = cname, open = open)
            }
            "holiday" -> if (c.optString("ownerID") == me && r.by != me) {
                val name = r.d.optString("name")
                forMe += InboxItem("att:" + r.id, "Holidays", 0xFF007AFF, "Holiday “$name”", dateText(AttData.date(r.s("day"))) + " · proposed by ${store.name(r.by)}",
                    since = r.created, company = cname,
                    approve = { attSaveHoliday(company, AttData.date(r.s("day")), name, r, "approved") },
                    reject = { _ -> attSaveHoliday(company, AttData.date(r.s("day")), name, r, "rejected") }, open = open)
            }
            "roster" -> {
                val d = r.d; val type = d.optString("type", "work")
                if (type == "close") continue
                fun answer(accept: Int, reason: String) {
                    val n = JSONObject(d.toString()).put("accept", accept).put("quiet", false).put("batch", "")
                    if (accept == 2) n.put("reason", reason.ifEmpty { "Not possible" })
                    rosterSave(company, r.s("memberID"), r.s("day"), r, n, loud = type == "cover")
                }
                if (type == "cover" && d.optString("toUser") == me) {
                    forMe += InboxItem("att:" + r.id, "Roster", 0xFF34C759, "Take charge for ${d.optString("name")}?", d.optString("notes").ifEmpty { "Handover" },
                        since = r.created, company = cname, approveTitle = "Accept", rejectTitle = "Decline",
                        approve = { answer(1, "") }, reject = { n -> answer(2, n) }, open = Go.Roster)
                } else if (type == "work" && d.optString("userID") == me && r.s("day") >= yesterday) {
                    forMe += InboxItem("att:" + r.id, "Roster", 0xFF34C759, d.optString("title").ifEmpty { "New duty" },
                        dateText(AttData.date(r.s("day"))) + " · " + AttData.clock(d.optInt("start", 570)) + " – " + AttData.clock(d.optInt("end", 600)),
                        since = r.created, company = cname, approveTitle = "Accept", rejectTitle = "Decline",
                        approve = { answer(1, "") }, reject = { n -> answer(2, n) }, open = Go.Roster)
                } else if (type == "cover" && d.optString("userID") == me) {
                    mine += InboxItem("att:" + r.id, "Roster", 0xFF34C759, "Handover to ${d.optString("toName")}", "Waiting for ${d.optString("toName")} to agree",
                        since = r.created, company = cname, open = Go.Roster)
                }
            }
        }
    }
    // Company invitations to me not answered yet.
    for (m in all) {
        if (m.ak != "member" || m.deleted || m.d.optString("userID") != me || m.d.has("accepted") && !m.d.isNull("accepted")) continue
        val c = store.attRec(m.s("companyID"))?.takeIf { !it.deleted }?.d ?: continue
        if (isStaff(c, me)) continue
        forMe += InboxItem("att:" + m.id, "Company", 0xFF8E8E93, "Join ${c.optString("name")}?", "Invitation to the team", since = m.created,
            company = c.optString("name"), approveTitle = "Join", rejectTitle = "Decline",
            approve = { attAnswerInvite(m, true) }, reject = { _ -> attAnswerInvite(m, false) }, open = Go.Company(m.s("companyID")))
    }
}

private fun Sync.inboxStock(forMe: MutableList<InboxItem>, mine: MutableList<InboxItem>) {
    for (r in store.buildList()) {
        if (r.bkind != "req" || r.deleted || !ReqFlow.isOpen(r)) continue
        val i = ReqFlow.index(r.status)
        val owner = reqOwner(r)
        val comp = attCompany(r.companyID)
        val cname = comp?.optString("name").orEmpty()
        val onMe = owner == me || (owner.isEmpty() && comp != null && isStaff(comp, me))
        val title = listOf(r.f("code"), r.f("name"), listOf(r.f("qty"), r.f("unit")).filter { it.isNotEmpty() }.joinToString(" ")).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "Requirement" }
        val amount = r.f("amount").toDoubleOrNull()?.takeIf { it > 0 }
        if (onMe) {
            forMe += InboxItem("req:" + r.id, "Stock", 0xFFAF52DE, title, "Step: ${r.status} · raised by ${r.f("an_r")}", amount, ReqFlow.since(r), cname, quick = i == 0,
                approve = if (i == 0) ({ reqAdvance(r, JSONObject(r.d.toString()).fset("pnote", "Approved from Approvals")) }) else null,
                reject = { n -> bSave("req", r, r.companyID, r.projectID, "", ReqFlow.cancelled,
                    JSONObject(r.d.toString()).fset("cancelReason", n.ifEmpty { "Rejected" }).fset("cancelledBy", store.myName), loud = true) },
                open = Go.Req(r.id))
        } else if (r.f("a_r") == me) {
            mine += InboxItem("req:" + r.id, "Stock", 0xFFAF52DE, title, "At ${r.status}" + if (owner.isEmpty()) "" else " · with ${store.name(owner)}", amount, ReqFlow.since(r), cname, open = Go.Req(r.id))
        }
    }
}

private fun Sync.inboxFinance(forMe: MutableList<InboxItem>, mine: MutableList<InboxItem>) {
    for (r in store.finList()) {
        if (r.deleted || r.status != "pending") continue
        val book = r.s("book")
        val comp = if (book == "personal") null else attCompany(book)
        val cname = comp?.optString("name") ?: "Personal"
        val what = r.d.optString("title").ifEmpty { if (r.s("direction") == "in") "Money in" else "Payment" }
        if (r.by != me && comp != null && comp.optString("ownerID") == me) {
            forMe += InboxItem("fin:" + r.id, "Finance", 0xFF30B0C7, what, "Asked by ${store.name(r.by)}" + r.d.optString("party").let { if (it.isEmpty()) "" else " · $it" },
                r.amount, r.created, cname, approve = { finDecide(r, true, "") }, reject = { n -> finDecide(r, false, n) }, open = Go.Finance)
        } else if (r.by == me) {
            mine += InboxItem("fin:" + r.id, "Finance", 0xFF30B0C7, what, "Waiting for the owner", r.amount, r.created, cname, open = Go.Finance)
        }
    }
}

private fun Sync.inboxLedger(forMe: MutableList<InboxItem>, mine: MutableList<InboxItem>) {
    for (r in store.bizList()) {
        if (r.deleted || (r.status != "Claimed" && r.status != "Owner approved")) continue
        val k = Trail.kind(r.kind) ?: continue
        val company = r.extra("company")
        val cname = attCompany(company)?.optString("name").orEmpty()
        val needsOwner = ledgerNeedsOwner(r)
        val detail = "${k.title} · entered by ${r.extra("byName").ifEmpty { store.name(r.owner) }}"
        val since = r.created
        if (company.isNotEmpty() && needsOwner && ledgerIsOwner(company, me)) {
            forMe += InboxItem("led:" + r.id, "Refunds", 0xFFFF2D55, r.title, "$detail · above the refund limit", r.amount, since, cname,
                approve = { ledgerDecide(r, "Owner approved") }, reject = { _ -> ledgerDecide(r, "Rejected") })
        } else if (company.isNotEmpty() && !needsOwner && r.owner != me && ledgerCanConfirm(company, me)) {
            forMe += InboxItem("led:" + r.id, "Accounts", 0xFFFF2D55, r.title, detail, r.amount, since, cname, approveTitle = "Confirm",
                approve = { ledgerDecide(r, "Confirmed") }, reject = { _ -> ledgerDecide(r, "Rejected") })
        } else if (r.owner == me) {
            mine += InboxItem("led:" + r.id, "Accounts", 0xFFFF2D55, r.title, if (needsOwner) "Waiting for the owner" else "Waiting for accounts to confirm", r.amount, since, cname)
        }
    }
}

private fun Sync.inboxTasks(forMe: MutableList<InboxItem>, mine: MutableList<InboxItem>) {
    for (t in store.taskList()) {
        if (!t.needsAcceptance || t.status == "done") continue
        val pending = t.assignees.filter { it != t.createdBy && t.answer(it) == null }
        val since = t.p.optDoubleOrNull("createdAt")?.let { SwiftDate.toMillis(it) } ?: System.currentTimeMillis()
        if (me in pending) {
            forMe += InboxItem("task:" + t.id, "Tasks", 0xFF007AFF, t.title, "Assigned by ${store.name(t.createdBy)}", since = since,
                approveTitle = "Accept", rejectTitle = "Decline",
                approve = { answerTask(t.id, true, "") }, reject = { n -> answerTask(t.id, false, n) }, open = Go.Task(t.id))
        } else if (t.createdBy == me && pending.isNotEmpty()) {
            mine += InboxItem("task:" + t.id, "Tasks", 0xFF007AFF, t.title, "Waiting for " + pending.joinToString(", ") { store.name(it) } + " to accept", since = since, open = Go.Task(t.id))
        }
    }
}

private fun Sync.inboxSociety(forMe: MutableList<InboxItem>) {
    val recent = System.currentTimeMillis() - 12 * 3_600_000L
    for (r in store.miscList("soc")) {
        if (r.deleted) continue
        val kind = r.s("kind"); val status = r.status
        if (kind == "visitor" && status == "waiting" && r.created > recent) {
            val unit = misc("soc", r.s("unitID")) ?: continue
            if (unit.d.optString("ownerUserID") != me) continue
            val s = misc("soc", r.s("societyID"))?.d ?: continue
            val v = r.d
            forMe += InboxItem("soc:" + r.id, "Society", 0xFF5AC8FA, "${v.optString("purpose")}: ${v.optString("name")} at the gate",
                s.optString("name") + v.optString("vehicle").let { if (it.isEmpty()) "" else " · $it" }, since = r.created, company = s.optString("name"),
                approveTitle = "Let in", rejectTitle = "Deny",
                approve = { socAnswerVisitor(r, "approved") }, reject = { _ -> socAnswerVisitor(r, "denied") }, open = Go.Society(r.s("societyID")))
        } else if (kind == "bill" && status == "verifying") {
            val s = misc("soc", r.s("societyID"))?.d ?: continue
            if (!isCommittee(s, me)) continue
            forMe += InboxItem("soc:" + r.id, "Society", 0xFF5AC8FA, "Check payment — flat ${misc("soc", r.s("unitID"))?.unitLabel ?: ""}", s.optString("name"),
                r.d.optDoubleOrNull("amount"), r.created, s.optString("name"), approveTitle = "Received", rejectTitle = "Not received",
                approve = { socVerifyBill(r, true) }, reject = { _ -> socVerifyBill(r, false) }, open = Go.Society(r.s("societyID")))
        }
    }
}
