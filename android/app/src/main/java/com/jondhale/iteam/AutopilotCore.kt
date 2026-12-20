package com.jondhale.iteam

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 🤖 Business Autopilot and group AI reports on Android and the PC (20 Dec 2026), with the iPhone's rules
// (iTeam/Features/AI/Autopilot.swift, AIViews.swift AIContext.groupReport). Shared by the Android app and the PC.
//
// Autopilot, when the owner switches it on: questions in chats linked to professional modules (Legal, CRM, Gym,
// Society, Builder, Clinic desk, Tuition, Property, Khata, Pet care) are answered by AI from that module's own records,
// and follow-ups go out (CRM follow-up dates, dues to linked clients).
// • Every reply starts "🤖 <name>'s assistant:" — it never pretends to be a person.
// • It answers only from the records of that chat; anything needing the owner's judgement is passed to the owner.
// • It runs on this device while iTeam is open (a PC that stays on makes a good "Autopilot station").

object Autopilot {
    val modules = listOf("legal" to "Legal Matters", "crm" to "CRM", "gym" to "Gym & Training", "society" to "Society",
        "build" to "Builder & Infra", "clinic" to "Clinic Desk (non-medical only)", "tuition" to "Tuition & Classes",
        "rent" to "Property & Rent", "khata" to "Shop & Khata", "petcare" to "Pet Care")

    fun on(store: Store) = store.prefBool("ap.on", false)
    fun setOn(store: Store, v: Boolean) {
        if (v && !on(store)) store.setPref("ap.since", System.currentTimeMillis().toString())
        store.setPref("ap.on", v)
    }
    private fun since(store: Store) = store.pref("ap.since", "0").toLongOrNull() ?: 0L
    fun modulesOn(store: Store): Set<String> = store.pref("ap.modules", "*").let { v ->
        if (v == "*") modules.map { it.first }.toSet() else v.split(",").filter { it.isNotEmpty() }.toSet() }
    fun setModule(store: Store, id: String, on: Boolean) {
        val s = modulesOn(store).toMutableSet(); if (on) s += id else s -= id
        store.setPref("ap.modules", s.joinToString(","))
    }
    /** Companies switched OFF (new companies start on). "personal" = records without a company. */
    fun companyOff(store: Store): Set<String> = store.pref("ap.companiesOff").split(",").filter { it.isNotEmpty() }.toSet()
    fun setCompany(store: Store, id: String, on: Boolean) {
        val s = companyOff(store).toMutableSet(); if (on) s -= id else s += id
        store.setPref("ap.companiesOff", s.joinToString(","))
    }
    fun followUps(store: Store) = store.prefBool("ap.followups", true)
    fun setFollowUps(store: Store, v: Boolean) = store.setPref("ap.followups", v)

    class LogLine(val at: Long, val chat: String, val asked: String, val answer: String, val module: String)
    fun log(store: Store): List<LogLine> = runCatching {
        val a = JSONArray(store.pref("ap.log", "[]").ifBlank { "[]" })
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { LogLine(it.optLong("at"), it.optString("chat"), it.optString("asked"), it.optString("answer"), it.optString("module")) }
    }.getOrDefault(emptyList())
    private fun remember(store: Store, l: LogLine) {
        val a = JSONArray().put(JSONObject().put("at", l.at).put("chat", l.chat).put("asked", l.asked.take(400)).put("answer", l.answer.take(800)).put("module", l.module))
        log(store).take(79).forEach { o -> a.put(JSONObject().put("at", o.at).put("chat", o.chat).put("asked", o.asked).put("answer", o.answer).put("module", o.module)) }
        store.setPref("ap.log", a.toString())
    }

    @Volatile var lastRun = 0L; private set
    @Volatile private var running = false
    private fun day(ms: Long = System.currentTimeMillis()) = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))
    private fun dateText(ms: Long) = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))

    /** "Sent once" memory for follow-ups and the daily reply count (pruned after 40 days). */
    private fun marks(store: Store): JSONObject = runCatching { JSONObject(store.pref("ap.marks", "{}").ifBlank { "{}" }) }.getOrDefault(JSONObject())
    private fun saveMarks(store: Store, m: JSONObject) {
        val cut = System.currentTimeMillis() - 40 * 86_400_000L
        val keep = JSONObject(); m.keys().forEach { k -> val o = m.optJSONObject(k); if (o != null && o.optLong("at") > cut) keep.put(k, o) }
        store.setPref("ap.marks", keep.toString())
    }

    /** Quick rules before any AI: only questions or requests in words can need an answer. */
    fun mightNeedAnswer(t: String): Boolean {
        val s = t.trim(); val low = s.lowercase()
        if (s.length < 4) return false
        val skip = listOf("iteam://", "i recommend", "tap to add", "recommended", "📢", "🎮", "📊", "👤", "join me on iteam", "iteamchat.in", "challenged you", "invite")
        if (skip.any { low.contains(it) }) return false
        // Only a link (any site) → nothing to answer.
        val linkLen = Regex("https?://\\S+|www\\.\\S+").findAll(s).sumOf { it.value.length }
        if (linkLen > s.length * 0.6) return false
        return s.contains("?") || listOf("what", "when", "where", "which", "how", "status", "date", "next", "fees", "fee", "due", "send", "share", "please", "kindly",
            "update", "hearing", "kab", "kya", "kitna", "कब", "क्या", "कितना", "केव्हा", "काय", "किती").any { low.contains(it) }
    }

    /** One pass: answers, then follow-ups. Blocking (AI calls): run it off the screen thread. Returns how many went out. */
    fun run(sync: Sync): Int {
        val store = sync.store
        val now = System.currentTimeMillis()
        if (!on(store) || running || now - lastRun < 45_000 || sync.me.isEmpty() || !AiSettings.enabled(store) || !AiSettings.ready(store)) return 0
        running = true
        try {
            var sent = sync.apAnswer()
            if (followUps(store)) { sent += sync.apDues(); sent += sync.apCrm() }
            return sent
        } finally { running = false; lastRun = System.currentTimeMillis() }
    }

    // MARK: Answers

    private fun Sync.apAnswer(): Int {
        val meId = me; val myName = store.myName.ifBlank { "the owner" }
        val start = maxOf(since(store), System.currentTimeMillis() - 48 * 3_600_000L)
        val msgs = synchronized(store) { store.msgs.filter { it.at > start && !it.deleted && !it.system && it.card == null }.toList() }.sortedBy { it.at }
        if (msgs.isEmpty()) return 0
        val done = store.pref("ap.handled").split(",").filter { it.isNotEmpty() }.toMutableList()
        val doneSet = done.toMutableSet(); val before = done.size
        val m = marks(store); var marksChanged = false
        var sent = 0
        for ((cid, list) in msgs.groupBy { it.conv }) {
            if (sent >= 8) break
            val conv = store.conv(cid) ?: continue
            if (conv.left) continue
            val last = list.last()
            // Someone (me or my assistant) already spoke after their message → nothing to do.
            if (last.from == meId || last.id in doneSet || last.text.startsWith("🤖")) continue
            val fresh = list.filter { it.from == last.from && it.id !in doneSet && it.text.isNotEmpty() }
            list.forEach { if (doneSet.add(it.id)) done += it.id }
            val countKey = "count.$cid.${day()}"
            if (fresh.isEmpty() || (m.optJSONObject(countKey)?.optInt("n") ?: 0) >= 12) continue
            val c = apContext(conv, last.from) ?: continue
            if (c.module !in modulesOn(store) || c.company in companyOff(store)) continue
            // 1) Never answer things that aren't a question to me.
            val newest = fresh.joinToString("\n") { it.text }
            if (!mightNeedAnswer(newest)) continue
            // 2) Ask the AI first whether the message is really about these records.
            val check = "RECORDS ARE ABOUT: ${c.title} (${c.module} module).\nMESSAGE: $newest\n\nIs this message a question or request that these records can answer " +
                "(for example a date, status, amount, document or next step)? A contact recommendation, invite, link, greeting, news, joke, personal chat or anything about another subject is NOT. Answer only YES or NO."
            val verdict = runCatching { Ai.complete(store, check, "You decide if an assistant should answer. Answer only YES or NO.") }.getOrNull() ?: continue
            if (!verdict.trim().uppercase().startsWith("YES")) continue
            val asker = store.name(last.from)
            val history = list.takeLast(10).joinToString("\n") { (if (it.from == meId) myName else store.name(it.from)) + ": " + it.text }
            val rules = """
                You are the automatic assistant of $myName for ${c.title}. You reply in chat to $asker on $myName's behalf.
                Answer the newest message using ONLY the records below. Be brief (under 80 words), polite and in the same language as the message. Plain sentences, no bullet points.
                If the answer is not in the records, or it needs $myName's own judgement (legal or medical advice, prices or promises not in the records, complaints, disputes), say you have passed it to $myName, who will reply personally soon.
                Never invent dates, amounts or facts. Never share information about other clients or people.
                ${if (conv.isGroup) "This is a group chat: reply only if the message is a question or request for $myName or about these records; otherwise output exactly SKIP." else ""}
                If the message needs no reply (thanks, ok, emoji, a greeting already answered), output exactly SKIP.
                ${c.extra}
            """.trimIndent()
            val prompt = "RECORDS (${c.title}):\n${c.text}\n\nRECENT CHAT:\n$history\n\nNEWEST MESSAGE from $asker:\n$newest"
            val out = runCatching { Ai.complete(store, prompt, rules) }.getOrNull()?.trim().orEmpty()
            if (out.isEmpty() || out.uppercase().startsWith("SKIP")) continue
            // Another of my devices (or I) may have answered while the AI was thinking.
            if (store.messages(cid).any { it.at > last.at && it.from == meId }) continue
            if (runCatching { sendText(cid, "🤖 $myName's assistant: $out", replyTo = last.id) }.isFailure) continue
            m.put(countKey, JSONObject().put("at", System.currentTimeMillis()).put("n", (m.optJSONObject(countKey)?.optInt("n") ?: 0) + 1)); marksChanged = true
            remember(store, LogLine(System.currentTimeMillis(), conv.title, fresh.joinToString(" / ") { it.text }, out, c.title))
            sent++
        }
        if (done.size != before) store.setPref("ap.handled", done.takeLast(1500).joinToString(","))
        if (marksChanged) saveMarks(store, m)
        return sent
    }

    // MARK: Which records belong to this chat

    class Ctx(val module: String, val company: String, val title: String, val text: String, val extra: String = "")

    private val dateKeys = setOf("date", "due", "dueAt", "start", "end", "nextFollowUp", "at", "from", "to", "nextHearing", "hearing", "paidAt")
    private val skipKeys = setOf("t", "id", "deleted", "files", "ref", "convID", "groupConvID", "assignees", "clientID", "ownerID", "subjectID", "parentID",
        "createdBy", "trainerID", "memberID", "leadID", "societyID", "unitID", "companyID", "projectID", "team", "admins", "acceptance", "needsAcceptance", "clientCopy", "pic", "photo")

    /** A record as one line the AI can read: its fields, dates as dates, no internal ids. */
    private fun line(o: JSONObject, prefix: String = ""): String {
        val bits = mutableListOf<String>()
        o.keys().forEach { k ->
            if (k in skipKeys || k.startsWith("_")) return@forEach
            when (val v = o.opt(k)) {
                null, JSONObject.NULL -> {}
                is JSONObject -> if (k == "f" || k == "d" || k == "extra") line(v).takeIf { it.isNotEmpty() }?.let { bits += it }
                is JSONArray -> {}
                is Number -> if (k in dateKeys && v.toDouble() > 100_000_000) bits += "$k ${dateText(SwiftDate.toMillis(v.toDouble()))}" else if (v.toDouble() != 0.0) bits += "$k $v"
                is Boolean -> if (v) bits += k
                else -> v.toString().trim().takeIf { it.isNotEmpty() }?.let { bits += "$k: " + it.take(400) }
            }
        }
        return prefix + bits.joinToString(" · ")
    }

    fun bizText(r: Rec, kids: List<Rec>, spec: BizSpec): String {
        fun one(x: Rec): String {
            val bits = mutableListOf("[" + (spec.kind(x.kind)?.label ?: x.kind) + "] " + x.title)
            x.s("subtitle").takeIf { it.isNotEmpty() }?.let { bits += it }
            if (x.amount != 0.0) bits += money(x.amount)
            x.date?.let { bits += "date " + dateText(it) }
            x.due?.let { bits += "due " + dateText(it) }
            if (x.status.isNotEmpty()) bits += x.status
            x.s("notes").takeIf { it.isNotEmpty() }?.let { bits += "notes: " + it.take(400) }
            return bits.joinToString(" · ")
        }
        val sorted = kids.sortedBy { it.date ?: it.due ?: it.created }.takeLast(30)
        return "Today: ${dateText(System.currentTimeMillis())}\n" + one(r) + "\n" + sorted.joinToString("\n") { "  " + one(it) }
    }

    private fun Sync.apContext(conv: Conv, sender: String): Ctx? {
        val meId = me; val cid = conv.id
        // BizRecord modules (Legal, Clinic, Tuition, Property, Khata, Pet care…): records kept in this chat.
        val allBiz = store.bizList().filter { !it.deleted }
        val biz = allBiz.filter { it.conv == cid && it.parentID.isEmpty() && (it.owner == meId || conv.isGroup) }
        val first = biz.firstOrNull()
        val spec = first?.let { BizSpecs.spec(it.module) }
        if (first != null && spec != null) {
            val text = biz.filter { it.module == first.module }.take(5).joinToString("\n\n") { r -> bizText(r, allBiz.filter { it.parentID == r.id }, spec) }
            val extra = when (first.module) {
                "legal" -> "For case questions give the facts from the records: next hearing date, stage, last update, fees due. Never give legal opinions or predict outcomes."
                "clinic" -> "Only appointments, timings and bills. Never answer medical questions, symptoms or medicines — pass those to the doctor."
                else -> ""
            }
            return Ctx(first.module, "personal", spec.title, text, extra)
        }
        // CRM: the lead's team group, or the client's direct chat.
        val lead = xs("crml").firstOrNull { l -> !l.deleted && !l.p.optBoolean("clientCopy") && (l.s("groupConvID") == cid ||
            (!conv.isGroup && l.s("clientID").isNotEmpty() && l.s("clientID") == sender && (l.s("ownerID") == meId || l.p.optJSONArray("assignees")?.strings()?.contains(meId) == true))) }
        if (lead != null) {
            val acts = xs("crma").filter { !it.deleted && it.s("leadID") == lead.id }.sortedBy { it.created }.takeLast(20)
            val text = "Today: ${dateText(System.currentTimeMillis())}\n" + line(lead.p, "Lead: ") + "\n" + acts.joinToString("\n") { line(it.p, "  activity: ") }
            return Ctx("crm", lead.s("companyID").ifEmpty { "personal" }, "CRM", text, "Share quotes, stage and next steps from the records only. Don't offer discounts or new prices.")
        }
        // Gym: the member's chat (I'm the owner or the accepted trainer).
        val gm = xs("gymm").firstOrNull { !it.deleted && (it.conv == cid || it.s("convID") == cid) && (it.owner == meId || (it.s("trainerID") == meId && it.s("trainerStatus") == "accepted")) }
        if (gm != null) {
            fun of(t: String) = xs(t).filter { !it.deleted && it.s("memberID") == gm.id }.sortedBy { it.created }
            val text = "Today: ${dateText(System.currentTimeMillis())}\n" + line(gm.p, "Member: ") + "\n" +
                of("gymplan").takeLast(5).joinToString("\n") { line(it.p, "  plan: ") } + "\n" +
                of("gymsess").takeLast(30).joinToString("\n") { line(it.p, "  session: ") } + "\n" +
                of("gympay").takeLast(15).joinToString("\n") { line(it.p, "  payment: ") }
            return Ctx("gym", "personal", "Gym & Training", text, "Sessions, timings, plan and payments only. No medical advice.")
        }
        // Builder: the project's team chat, or a buyer / partner asking about their own records.
        val builds = store.buildList().filter { !it.deleted }
        val project = builds.firstOrNull { it.bkind == "project" && it.d.optString("convID") == cid }
        if (project != null) {
            val recs = builds.filter { it.projectID == project.id }.take(60)
            return Ctx("build", project.companyID.ifEmpty { "personal" }, "Builder · " + project.btitle,
                "Today: ${dateText(System.currentTimeMillis())}\nProject: " + project.btitle + " · " + project.status + "\n" + recs.joinToString("\n") { "[${it.bkind}] ${it.btitle} · ${it.status} · " + line(it.d) },
                "Dates stored as numbers are seconds since 1970.")
        }
        if (!conv.isGroup) {
            val theirs = builds.filter { it.d.optString("subjectID") == sender && it.ownerID == meId }
            if (theirs.isNotEmpty()) return Ctx("build", theirs.first().companyID.ifEmpty { "personal" }, "Builder",
                theirs.take(20).joinToString("\n") { "[${it.bkind}] ${it.btitle} · ${it.status} · " + line(it.d) },
                "Answer only about this buyer's / partner's own unit, schedule and payments. Dates stored as numbers are seconds since 1970.")
        }
        // Society: a flat owner asking the committee in a direct chat.
        if (!conv.isGroup) {
            val soc = xs("soc").filter { !it.deleted }
            val unit = soc.firstOrNull { it.s("kind") == "unit" && it.d.optString("ownerUserID") == sender }
            val s = unit?.let { u -> soc.firstOrNull { it.s("kind") == "society" && it.id == u.s("societyID") } }
            if (unit != null && s != null && isCommittee(s.d, meId)) {
                val bills = soc.filter { it.s("kind") == "bill" && it.s("unitID") == unit.id }.sortedByDescending { it.created }.take(6)
                val comps = soc.filter { it.s("kind") == "complaint" && it.by == sender }.take(6)
                val notes = soc.filter { it.s("kind") == "notice" && it.s("societyID") == s.id }.sortedByDescending { it.created }.take(5)
                val t = "Society: ${s.d.optString("name")}\nFlat: ${unit.d.optString("wing")} ${unit.d.optString("flat")}\nBills:\n" +
                    bills.joinToString("\n") { line(it.d, "- ") + " · " + it.status } + "\nTheir complaints:\n" + comps.joinToString("\n") { line(it.d, "- ") + " · " + it.status } +
                    "\nRecent notices:\n" + notes.joinToString("\n") { "- " + it.d.optString("title") + ": " + it.d.optString("body").take(200) }
                return Ctx("society", "personal", "Society · " + s.d.optString("name"), t)
            }
        }
        return null
    }

    // MARK: Follow-ups

    /** Dues to linked clients (fees, rent, bills): a polite reminder in their chat every 3 days while due. */
    private fun Sync.apDues(): Int {
        val meId = me; val myName = store.myName.ifBlank { "the owner" }
        val now = System.currentTimeMillis(); val soon = now + 86_400_000L
        val all = store.bizList().filter { !it.deleted && it.owner == meId }
        val parents = all.filter { it.parentID.isEmpty() }.associateBy { it.id }
        val bucket = now / (3 * 86_400_000L)
        val on = modulesOn(store); val m = marks(store); var sent = 0; var changed = false
        for (r in all) {
            if (sent >= 10) break
            if (r.module !in on) continue
            val spec = BizSpecs.spec(r.module) ?: continue; val k = spec.kind(r.kind) ?: continue; val whenSt = k.countWhen ?: continue
            val due = r.due ?: continue
            if (r.status != whenSt || due >= soon) continue
            val p = parents[r.parentID] ?: continue
            if (p.subjectID.isEmpty()) continue
            val conv = store.conv(p.conv) ?: continue
            if (conv.left) continue
            val key = "fu.${r.id}.$bucket"
            if (m.has(key)) continue
            val what = r.title.ifEmpty { k.label }
            // Another device of mine may have sent this reminder already.
            changed = true
            if (store.messages(conv.id).any { it.from == meId && it.at > now - 3 * 86_400_000L && it.text.startsWith("🤖") && it.text.contains(what) }) { m.put(key, JSONObject().put("at", now)); continue }
            m.put(key, JSONObject().put("at", now))
            val text = "🤖 $myName's assistant: A gentle reminder — $what of ${money(r.amount)} ${if (due < now) "was due on" else "is due on"} ${dateText(due)}. Please ignore if already paid. 🙏"
            if (runCatching { sendText(conv.id, text) }.isFailure) continue
            remember(store, LogLine(now, conv.title, "(follow-up)", text, spec.title)); sent++
        }
        if (changed) saveMarks(store, m)
        return sent
    }

    /** CRM leads whose follow-up date has come: an AI-written follow-up to the client, once per follow-up date. */
    private fun Sync.apCrm(): Int {
        if ("crm" !in modulesOn(store)) return 0
        val meId = me; val myName = store.myName.ifBlank { "the owner" }; val now = System.currentTimeMillis()
        val off = companyOff(store)
        val leads = xs("crml").filter { l ->
            !l.deleted && !l.p.optBoolean("clientCopy") && l.s("clientID").isNotEmpty() && l.s("stage") !in listOf("won", "lost") &&
                (l.s("ownerID") == meId || l.p.optJSONArray("assignees")?.strings()?.contains(meId) == true) && l.s("companyID").ifEmpty { "personal" } !in off &&
                (l.p.optDoubleOrNull("nextFollowUp")?.let { SwiftDate.toMillis(it) <= now } == true)
        }
        if (leads.isEmpty()) return 0
        val m = marks(store); var sent = 0; var changed = false
        for (l in leads.take(5)) {
            val fu = l.p.optDouble("nextFollowUp")
            val key = "crm.${l.id}.${fu.toLong()}"
            if (m.has(key)) continue
            val conv = store.conv(directID(meId, l.s("clientID"))) ?: continue
            if (conv.left) continue
            m.put(key, JSONObject().put("at", now)); changed = true
            if (store.messages(conv.id).any { it.from == meId && it.text.startsWith("🤖") && it.at >= SwiftDate.toMillis(fu) }) continue
            val acts = xs("crma").filter { !it.deleted && it.s("leadID") == l.id }.sortedBy { it.created }.takeLast(10)
            val out = runCatching {
                Ai.complete(store, line(l.p, "Lead: ") + "\n" + acts.joinToString("\n") { line(it.p, "  activity: ") },
                    "Write one short, warm follow-up message (under 60 words) from $myName's assistant to this client, based on the stage and last activity. No new prices, discounts or promises. Same language as earlier messages if known. Plain sentences.")
            }.getOrNull()?.trim().orEmpty()
            if (out.isEmpty()) continue
            val text = "🤖 $myName's assistant: $out"
            if (runCatching { sendText(conv.id, text) }.isFailure) continue
            remember(store, LogLine(now, conv.title, "(CRM follow-up)", text, "CRM")); sent++
        }
        if (changed) saveMarks(store, m)
        return sent
    }
}

/** Group AI reports: a group whose AI runs on this device (my own AI; no key is shared), as on the iPhone. */
object GroupAi {
    fun groups(store: Store): Set<String> = store.pref("ai.groups").split(",").filter { it.isNotEmpty() }.toSet()
    fun isOn(store: Store, conv: String) = conv in groups(store)
    /** Turns it on or off; turning on tells the group (blocking: sends a message). */
    fun set(sync: Sync, conv: String, on: Boolean) {
        val s = groups(sync.store).toMutableSet(); if (on) s += conv else s -= conv
        sync.store.setPref("ai.groups", s.joinToString(","))
        if (on) { val n = sync.store.myName.ifBlank { "Someone" }; runCatching { sync.sendText(conv, "🤖 $n turned on AI reports for this group. They run on $n's device with their own AI — no key is shared.") } }
    }

    /** The weekly report: progress, completed and by whom, overdue, next priorities (blocking). */
    fun report(store: Store, convID: String): String {
        val conv = store.conv(convID) ?: throw Exception("This chat isn't on this device.")
        val fmt = SimpleDateFormat("d MMM HH:mm", Locale.getDefault())
        val now = System.currentTimeMillis(); val weekAgo = now - 7 * 86_400_000L
        val tasks = store.taskList().filter { it.conv == convID }
        fun who(u: String) = if (u == store.me) store.myName.ifBlank { "Me" } else store.name(u)
        val out = mutableListOf("Group: ${conv.title}. Members: " + conv.members.joinToString(", ") { who(it) })
        out += "Open tasks:\n" + tasks.filter { it.status != "done" }.take(40).joinToString("\n") { t ->
            "- ${t.title} [${t.status}${if ((t.due ?: Long.MAX_VALUE) < now) ", OVERDUE" else ""}] due ${t.due?.let { fmt.format(Date(it)) } ?: "no date"}" +
                (if (t.assignees.isNotEmpty()) " · for " + t.assignees.joinToString(", ") { who(it) } else "")
        }
        out += "Completed in the last 7 days:\n" + tasks.filter { t -> t.status == "done" && (t.p.optDoubleOrNull("completedAt")?.let { SwiftDate.toMillis(it) } ?: 0L) >= weekAgo }
            .joinToString("\n") { "- ${it.title} by ${who(it.p.optString("completedBy"))}" }
        val msgs = store.messages(convID).filter { !it.deleted && it.at >= weekAgo && (it.text.isNotBlank() || it.system) }.takeLast(80)
        if (msgs.isNotEmpty()) out += "Chat this week:\n" + msgs.joinToString("\n") { m -> "${fmt.format(Date(m.at))} ${if (m.system) "" else who(m.from) + ": "}${m.text.take(300)}" }
        return Ai.complete(store, out.joinToString("\n\n"),
            "Write a short weekly report for the whole group: progress, what was completed and by whom, what's overdue, spending, and the next 3 priorities. Neutral and encouraging.")
    }
}
