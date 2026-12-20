package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

// Sales (CRM) on the PC — the same leads and activities as the phones: a pipeline board by stage, each lead with its
// calls, meetings, notes and quotes. School enquiries can be turned into an admission registration in one click.

private val stageNames = mapOf("new" to "New", "contacted" to "Contacted", "proposal" to "Proposal", "negotiation" to "Negotiation", "won" to "Won", "lost" to "Lost")

@Composable
fun SalesTab() {
    val tick by Engine.tick
    val companies = remember(tick) { runCatching { Engine.sync.crmCompanies() }.getOrDefault(emptyList()) }
    var company by remember { mutableStateOf(Engine.store.pref("activeCompanyID")) }
    val leads = remember(tick) { Engine.store.miscList("crml").filter { !it.p.optBoolean("deleted") && !it.p.optBoolean("clientCopy") } }
    val shown = leads.filter { company == "*" || it.s("companyID") == company }
    var open by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Sales & enquiries", Modifier.weight(1f))
            SoftBtn("Report PDF") { salesReport(shown) }; Spacer(Modifier.width(8.dp))
            Btn("New lead / enquiry") { adding = true }
        }
        Spacer(Modifier.height(10.dp))
        Pick("Company", listOf("*" to "All companies", "" to "Personal") + companies, company, Modifier.width(360.dp)) { company = it; if (it != "*") Engine.store.setPref("activeCompanyID", it) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Open leads", "${shown.count { it.s("stage") !in listOf("won", "lost") }}", Look.accText, Modifier.weight(1f), 0)
            StatTile("Pipeline value", inr(shown.filter { it.s("stage") !in listOf("won", "lost") }.sumOf { it.p.optDouble("dealValue", 0.0) }), Look.orange, Modifier.weight(1f), 50)
            StatTile("Won", inr(shown.filter { it.s("stage") == "won" }.sumOf { it.p.optDouble("dealValue", 0.0) }), Look.green, Modifier.weight(1f), 100)
            StatTile("Win rate", shown.count { it.s("stage") in listOf("won", "lost") }.let { c -> if (c == 0) "—" else "${shown.count { it.s("stage") == "won" } * 100 / c}%" }, Look.blue, Modifier.weight(1f), 150)
        }
        Spacer(Modifier.height(10.dp))
        Field(query, { query = it }, "Search name, company, phone", Modifier.width(420.dp))
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxSize()) {
            Row(Modifier.weight(if (open == null) 1f else 1.3f).fillMaxHeight().horizontalScroll(rememberScrollState())) {
                crmStages.forEach { st ->
                    val col = shown.filter { it.s("stage") == st && (query.isBlank() || listOf(it.s("name"), it.s("company"), it.s("phone")).any { v -> v.contains(query, true) }) }
                    Column(Modifier.width(230.dp).fillMaxHeight().padding(end = 10.dp).clip(RoundedCornerShape(16.dp)).background(Look.t.card).padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.foundation.layout.Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(crmStageColor(st))))
                            Text(" " + (stageNames[st] ?: st) + " · ${col.size}", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Text(inr(col.sumOf { it.p.optDouble("dealValue", 0.0) }), color = Look.soft, fontSize = 11.sp)
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            col.sortedByDescending { it.p.optDouble("at", 0.0) }.forEach { l ->
                                Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (open == l.id) Look.accTint else Look.t.win).androidxClick { open = l.id }.padding(10.dp)) {
                                    Text(l.s("name"), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(listOf(l.s("company"), l.s("source")).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 11.sp, maxLines = 1)
                                    if (l.p.optDouble("dealValue", 0.0) > 0) Text(inr(l.p.optDouble("dealValue", 0.0)), color = Look.accText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
            open?.let { id -> leads.firstOrNull { it.id == id } }?.let { l -> Spacer(Modifier.width(12.dp)); Box(Modifier.weight(1f).fillMaxHeight()) { LeadPane(l, tick) { open = null } } }
        }
    }
    if (adding) LeadSheet(null, if (company == "*") "" else company) { adding = false }
}

@Composable
private fun LeadPane(l: Rec, tick: Int, onClose: () -> Unit) {
    val acts = remember(tick, l.id) { Engine.store.miscList("crma").filter { it.s("leadID") == l.id && !it.p.optBoolean("deleted") }.sortedByDescending { it.p.optDouble("date", 0.0) } }
    var act by remember(l.id) { mutableStateOf<String?>(null) }
    var edit by remember(l.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(Look.t.pane).verticalScroll(rememberScrollState()).padding(18.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) { Text(l.s("name"), color = Look.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(listOf(l.s("company"), l.s("phone"), l.s("email")).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 13.sp) }
            SoftBtn("Edit") { edit = true }; Spacer(Modifier.width(6.dp)); SoftBtn("Close") { onClose() }
        }
        Spacer(Modifier.height(8.dp))
        Text("Stage", color = Look.soft, fontSize = 12.sp)
        Choice(crmStages.map { it to (stageNames[it] ?: it) }, l.s("stage")) { s -> bg { Engine.sync.crmSetStage(l, s) }; Toast.show("Moved to ${stageNames[s]}") }
        Text("Deal ${inr(l.p.optDouble("dealValue", 0.0))} · ${l.p.optInt("probability")}% likely" + (if (l.s("source").isNotEmpty()) " · from ${l.s("source")}" else "") +
            (l.p.optDoubleOrNull("nextFollowUp")?.let { " · 📅 follow up " + dateText(SwiftDate.toMillis(it)) } ?: "") +
            (l.s("groupConvID").takeIf { it.isNotEmpty() }?.let { g -> Engine.sync.xs("crmg").firstOrNull { it.s("convID") == g }?.s("name")?.let { " · 👥 $it" } } ?: ""), color = Look.ink, fontSize = 13.sp)
        if (l.s("notes").isNotEmpty()) Text(l.s("notes"), Modifier.padding(top = 6.dp), color = Look.ink, fontSize = 13.sp)
        ButtonBar {
            listOf("note" to "📝 Note", "call" to "📞 Call", "meeting" to "👥 Meeting", "quote" to "🧾 Quote").forEach { (k, t) -> SoftBtn(t) { act = k } }
            Btn("🎓 Register as admission") {
                val p = Biz.new("admissions", "applicant", "").put("title", l.s("name")).put("phone", l.s("phone")).put("status", "Registered")
                    .put("notes", l.s("notes")).put("date", SwiftDate.now())
                    .put("extra", JSONObject().put("Source (walk-in, website, referral)", l.s("source").ifEmpty { "Sales enquiry" }).put("Parent email", l.s("email")).apply { if (l.s("companyID").isNotEmpty()) put("company", l.s("companyID")) })
                bg { Engine.sync.saveBiz(p, ""); Engine.sync.crmSetStage(l, "won") }; Toast.show("Registered in Admissions & School")
            }
        }
        Spacer(Modifier.height(10.dp)); CardTitle("Activity (${acts.size})")
        if (acts.isEmpty()) Text("No calls, meetings or quotes yet.", color = Look.soft, fontSize = 13.sp)
        acts.forEach { a -> Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).padding(10.dp)) {
            Text(a.s("kind").replaceFirstChar { it.uppercase() } + " · " + a.s("title") + (if (a.p.optDouble("amount", 0.0) > 0) " · " + inr(a.p.optDouble("amount", 0.0)) else ""), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(listOf(a.p.optDouble("date", 0.0).takeIf { it > 0 }?.let { dateText(SwiftDate.toMillis(it)) } ?: "", a.s("detail"), a.s("acceptance").let { if (it.isEmpty()) "" else "Client: $it" }).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp)
            // 🧾 A quote as a branded PDF (20 Dec 2026): the company's logo, the client, what is offered and the amount.
            if (a.s("kind") == "quote") Row(Modifier.padding(top = 6.dp)) { SoftBtn("📄 Quote PDF") { quotePdf(l, a) } }
        } }
    }
    act?.let { k ->
        var title by remember { mutableStateOf("") }; var detail by remember { mutableStateOf("") }; var amount by remember { mutableStateOf("") }
        Sheet(k.replaceFirstChar { it.uppercase() } + " — " + l.s("name"), { act = null }, 500) {
            Field(title, { title = it }, "Title", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
            Field(detail, { detail = it }, "Details", Modifier.fillMaxWidth(), singleLine = false, minHeight = 70)
            if (k == "quote") { Spacer(Modifier.height(6.dp)); Field(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, "Amount (₹)", Modifier.fillMaxWidth())
                Text("A linked client gets the quote to accept or decline.", color = Look.soft, fontSize = 12.sp) }
            ButtonBar { SoftBtn("Cancel") { act = null }
                Btn("Save", enabled = title.isNotBlank() || detail.isNotBlank()) { val t = title.trim(); val d = detail.trim(); val a = num(amount); bg { Engine.sync.crmSaveActivity(l, k, t, d, a) }; act = null } }
        }
    }
    if (edit) LeadSheet(l, l.s("companyID")) { edit = false }
}

@Composable
private fun LeadSheet(l: Rec?, company: String, onClose: () -> Unit) {
    val p0 = remember { l?.let { Engine.sync.crmLeadPayload(it) } ?: newLead(company, "") }
    var name by remember { mutableStateOf(p0.optString("name")) }; var co by remember { mutableStateOf(p0.optString("company")) }
    var phone by remember { mutableStateOf(p0.optString("phone")) }; var email by remember { mutableStateOf(p0.optString("email")) }
    var source by remember { mutableStateOf(p0.optString("source")) }; var notes by remember { mutableStateOf(p0.optString("notes")) }
    var value by remember { mutableStateOf(p0.optDouble("dealValue", 0.0).let { if (it == 0.0) "" else "%.0f".format(it) }) }
    var prob by remember { mutableStateOf(p0.optInt("probability", 20)) }
    var client by remember { mutableStateOf(p0.optString("clientID")) }
    var pick by remember { mutableStateOf(false) }
    // Follow-up date and the company's sales team group (20 Dec 2026), as on the phones.
    var follow by remember { mutableStateOf(p0.optDoubleOrNull("nextFollowUp")?.let { java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.getDefault()).format(java.util.Date(SwiftDate.toMillis(it))) } ?: "") }
    var group by remember { mutableStateOf(p0.optString("groupConvID")) }
    val groups = remember { Engine.sync.xs("crmg").filter { !it.deleted } }
    var newGroup by remember { mutableStateOf(false) }
    Sheet(if (l == null) "New lead / enquiry" else "Edit lead", onClose, 560) {
        ScanButtonPc(remember { ScanSpec("Scan a visiting card or enquiry", "a visiting card, letterhead or enquiry form", listOf(ScanField("name", "Name"),
            ScanField("company", "Company"), ScanField("phone", "Phone", ScanType.PHONE), ScanField("email", "Email", ScanType.EMAIL), ScanField("notes", "Requirement / notes", ScanType.LONG))) }) { o ->
            o.str("name")?.let { name = it }; o.str("company")?.let { co = it }; o.str("phone")?.let { phone = it }; o.str("email")?.let { email = it }; o.str("notes")?.let { notes = it }
        }
        FormSection("1  The person") {
            Field(name, { name = it }, "", Modifier.fillMaxWidth(), label = "Name (person or student)")
            Spacer(Modifier.height(14.dp))
            Row { Field(co, { co = it }, "", Modifier.weight(1f), label = "Company / parent / school"); Spacer(Modifier.width(16.dp)); Field(phone, { phone = it }, "", Modifier.weight(1f), label = "Phone") }
            Spacer(Modifier.height(14.dp)); Field(email, { email = it }, "", Modifier.fillMaxWidth(), label = "Email")
        }
        FormSection("2  Where it came from, and its value") {
            Text("Came from", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(4.dp))
            Choice(listOf("Walk-in", "Phone call", "Website", "Instagram", "Facebook", "WhatsApp", "Referral", "Newspaper", "Event", "Other").map { it to it }, source) { source = it }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.Bottom) { Field(value, { value = it.filter { c -> c.isDigit() || c == '.' } }, "0", Modifier.weight(1f), label = "Deal value (₹)"); Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) { Text("How likely", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(4.dp)); Choice(listOf(10, 20, 50, 80).map { it to "$it%" }, prob) { prob = it } } }
        }
        FormSection("Follow-up and team") {
            Row(verticalAlignment = Alignment.Bottom) {
                Field(follow, { follow = it }, "dd-mm-yyyy", Modifier.width(200.dp), label = "Follow up on")
                Spacer(Modifier.width(10.dp))
                listOf(1 to "Tomorrow", 3 to "In 3 days", 7 to "Next week").forEach { (d, t) -> SoftBtn(t) { follow = java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.getDefault()).format(java.util.Date(System.currentTimeMillis() + d * 86_400_000L)) }; Spacer(Modifier.width(6.dp)) }
                if (follow.isNotEmpty()) SoftBtn("None") { follow = "" }
            }
            Text("You're reminded on this PC that day; Autopilot (if on) can write the follow-up to a linked client.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(12.dp))
            Text("Sales team group", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(4.dp))
            Choice(listOf("" to "Just me") + groups.map { it.s("convID") to it.s("name") }, group) { group = it }
            SoftBtn("+ New team group") { newGroup = true }
        }
        FormSection("3  Notes and client") {
        Field(notes, { notes = it }, "Interested in, course, budget…", Modifier.fillMaxWidth(), singleLine = false, minHeight = 80, label = "Notes")
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Client on iTeam: " + if (client.isEmpty()) "not linked" else Engine.store.name(client), Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
            SoftBtn(if (client.isEmpty()) "Link" else "Change") { pick = true } }
        }
        ButtonBar {
            if (l != null && l.s("ownerID") == Engine.store.me) SoftBtn("Delete", color = Look.redText) { bg { Engine.sync.crmSaveLead(Engine.sync.crmLeadPayload(l).put("deleted", true)) }; onClose() }
            SoftBtn("Cancel") { onClose() }
            Btn("Save", enabled = name.isNotBlank()) {
                val p = JSONObject(p0.toString()).put("name", name.trim()).put("company", co.trim()).put("phone", phone.trim()).put("email", email.trim()).put("source", source)
                    .put("notes", notes.trim()).put("dealValue", num(value)).put("probability", prob).put("clientID", client).put("groupConvID", group)
                groups.firstOrNull { it.s("convID") == group }?.let { p.put("companyID", it.s("companyID")) }
                val fu = follow.trim().takeIf { it.isNotEmpty() }?.let { runCatching { java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.getDefault()).apply { isLenient = false }.parse(it)!!.time }.getOrNull() }
                if (follow.isNotBlank() && fu == null) { Toast.show("Write the follow-up date like 25-12-2026", ok = false); return@Btn }
                if (fu != null) p.put("nextFollowUp", SwiftDate.from(fu + 9 * 3_600_000L)) else p.remove("nextFollowUp")
                bg { Engine.sync.crmSaveLead(p) }; onClose()
            } }
    }
    if (pick) ContactPicker("Link a client", false, { pick = false }) { client = it.firstOrNull() ?: ""; pick = false }
    if (newGroup) NewCrmGroupSheet(p0.optString("companyID")) { id -> newGroup = false; if (id != null) group = id }
}

/** A company's sales team group (the phones' "CRM team group"): its leads and every change live in that group chat. */
@Composable
private fun NewCrmGroupSheet(company0: String, onDone: (String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var company by remember { mutableStateOf(company0) }
    var people by remember { mutableStateOf<List<String>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }
    val companies = remember { runCatching { Engine.sync.crmCompanies() }.getOrDefault(emptyList()) }
    Sheet("New sales team group", { onDone(null) }, 560) {
        Field(name, { name = it }, "e.g. Pune sales", Modifier.fillMaxWidth(), label = "Group name")
        if (companies.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Text("Company", color = Look.soft, fontSize = 12.sp); Choice(listOf("" to "None") + companies, company) { company = it } }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (people.isEmpty()) "No members yet" else people.joinToString(", ") { Engine.store.name(it) }, Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
            SoftBtn("Choose people") { picking = true }
        }
        ButtonBar {
            SoftBtn("Cancel") { onDone(null) }
            Btn("Create", enabled = name.isNotBlank() && people.isNotEmpty()) {
                val n = name.trim(); val c = company; val ps = people
                Thread { val id = runCatching { Engine.sync.crmCreateGroup(n, c, ps) }.getOrNull(); Engine.tick.intValue++
                    if (id == null) Toast.show("Couldn't make the group", ok = false) else Toast.show("Team group made") ; onDone(id) }.start()
            }
        }
    }
    if (picking) ContactPicker("Team members", true, { picking = false }) { ids -> people = ids; picking = false }
}

private fun salesReport(leads: List<Rec>) {
    val rows = leads.sortedBy { crmStages.indexOf(it.s("stage")) }.map { listOf(it.s("name"), it.s("company"), stageNames[it.s("stage")] ?: it.s("stage"), inr(it.p.optDouble("dealValue", 0.0)), "${it.p.optInt("probability")}%", it.s("source")) }
    val t = PdfTable("Leads", listOf("Name", "Company", "Stage", "Value", "Likely", "Source"), rows, listOf(2.6f, 2.2f, 1.3f, 1.3f, 0.8f, 1.4f), size = 9f, centre = false,
        cellFill = { _, c, v -> if (c == 2 && v == "Won") java.awt.Color(0xD4, 0xF3, 0xDC) else if (c == 2 && v == "Lost") java.awt.Color(0xFF, 0xD0, 0xCC) else null })
    val ch = listOf(ChartData(ChartData.Kind.BAR, "Value by stage", crmStages.map { stageNames[it] ?: it }, crmStages.map { s -> leads.filter { it.s("stage") == s }.sumOf { it.p.optDouble("dealValue", 0.0) } }),
        ChartData(ChartData.Kind.PIE, "Leads by source", leads.map { it.s("source").ifEmpty { "Not set" } }.distinct(), leads.map { it.s("source").ifEmpty { "Not set" } }.distinct().map { s -> leads.count { it.s("source").ifEmpty { "Not set" } == s }.toDouble() }))
    bg { val f = PdfMaker.make("Sales", "Sales pipeline", emptyList(), ch, AColorOf(Look.acc), tables = listOf(t), landscape = true); Toast.show("PDF saved: ${f.name}") }
}

// ───────────────────────── Work: meetings, polls, approvals ─────────────────────────

@Composable
fun WorkTab() {
    val tick by Engine.tick
    val me = Engine.store.me
    var view by remember { mutableStateOf("meetings") }
    val meets = remember(tick) { Engine.store.miscList("meet").filter { !it.p.optBoolean("deleted") }.sortedByDescending { it.p.optDouble("start", 0.0) } }
    val polls = remember(tick) { Engine.store.miscList("poll").sortedByDescending { it.created } }
    val apprs = remember(tick) { Engine.store.miscList("appr").sortedByDescending { it.created } }
    var newMeet by remember { mutableStateOf(false) }; var newPoll by remember { mutableStateOf(false) }; var newAppr by remember { mutableStateOf(false) }
    val waitingMe = apprs.filter { a -> a.p.optJSONArray("approvers")?.let { ar -> (0 until ar.length()).any { ar.optString(it) == me } } == true && a.p.optJSONObject("decisions")?.has(me) != true }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Title("Meetings, polls & approvals", Modifier.weight(1f))
            when (view) { "meetings" -> Btn("New meeting") { newMeet = true }; "polls" -> Btn("New poll") { newPoll = true }; else -> Btn("Ask for approval") { newAppr = true } } }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Upcoming meetings", "${meets.count { it.p.optDouble("start", 0.0).let { s -> SwiftDate.toMillis(s) > System.currentTimeMillis() } }}", Look.accText, Modifier.weight(1f), 0) { view = "meetings" }
            StatTile("Polls", "${polls.size}", Look.blue, Modifier.weight(1f), 50) { view = "polls" }
            StatTile("Waiting for my approval", "${waitingMe.size}", Look.orange, Modifier.weight(1f), 100) { view = "approvals" }
        }
        Spacer(Modifier.height(10.dp))
        Choice(listOf("meetings" to "Meetings", "polls" to "Polls", "approvals" to "Approvals"), view) { view = it }
        Spacer(Modifier.height(10.dp))
        when (view) {
            "meetings" -> { if (meets.isEmpty()) Text("No meetings yet.", color = Look.soft)
                meets.forEach { m -> val st = SwiftDate.toMillis(m.p.optDouble("start", 0.0))
                    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.s("title"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(dateText(st) + " " + hm(st) + " · " + (if (m.p.optBoolean("online")) "Online" else m.s("place").ifEmpty { "—" }) + " · in " + (Engine.store.conv(m.conv)?.let { chatTitle(it) } ?: "chat") +
                                " · ${m.p.optJSONArray("attended")?.length() ?: 0} joined", color = Look.soft, fontSize = 12.sp)
                            m.p.optJSONArray("agenda")?.let { a -> if (a.length() > 0) Text("Agenda: " + (0 until a.length()).joinToString(" · ") { a.optString(it) }, color = Look.ink, fontSize = 12.sp) }
                            if (m.s("minutes").isNotEmpty()) Text("Minutes: " + m.s("minutes"), color = Look.ink, fontSize = 12.sp)
                        }
                        if (m.s("link").isNotEmpty()) { SoftBtn("Join link") { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(m.s("link"))) } }; Spacer(Modifier.width(6.dp)) }
                        SoftBtn("I'm here") { bg { Engine.sync.attendMeeting(m) }; Toast.show("Marked as joined") }
                        Spacer(Modifier.width(6.dp)); SoftBtn("Open chat") { Nav.openChat(m.conv) }
                    } } } }
            "polls" -> { if (polls.isEmpty()) Text("No polls yet.", color = Look.soft)
                polls.forEach { pl -> val opts = pl.p.optJSONArray("options")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
                    val votes = pl.p.optJSONObject("votes") ?: JSONObject()
                    val counts = opts.associate { o -> o.optString("id") to votes.keys().asSequence().count { u -> votes.optJSONObject(u)?.optJSONArray("options")?.let { a -> (0 until a.length()).any { a.optString(it) == o.optString("id") } } == true } }
                    val total = counts.values.sum().coerceAtLeast(1)
                    val mine = votes.optJSONObject(me)?.optJSONArray("options")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
                    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(14.dp)) {
                        Text(pl.s("question"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("in " + (Engine.store.conv(pl.conv)?.let { chatTitle(it) } ?: "chat") + " · ${votes.length()} voted" + if (pl.p.optBoolean("multiple")) " · several answers allowed" else "", color = Look.soft, fontSize = 12.sp)
                        opts.forEach { o -> val n = counts[o.optString("id")] ?: 0
                            Row(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).androidxClick {
                                val pick = if (pl.p.optBoolean("multiple")) (if (o.optString("id") in mine) mine - o.optString("id") else mine + o.optString("id")) else listOf(o.optString("id"))
                                bg { Engine.sync.vote(pl, pick) } }.background(if (o.optString("id") in mine) Look.accTint else Look.t.card).padding(10.dp)) {
                                Text(o.optString("text"), Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                                Text("$n · ${n * 100 / total}%", color = Look.accText, fontSize = 12.sp, fontWeight = FontWeight.Bold) } }
                    } } } }
            else -> { if (apprs.isEmpty()) Text("No approvals yet.", color = Look.soft)
                apprs.forEach { a -> val dec = a.p.optJSONObject("decisions") ?: JSONObject()
                    val approvers = a.p.optJSONArray("approvers")?.let { ar -> (0 until ar.length()).map { ar.optString(it) } } ?: emptyList()
                    var note by remember(a.id) { mutableStateOf("") }
                    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(14.dp)) {
                        Text(a.s("title") + (if (a.p.has("amount")) " · " + inr(a.p.optDouble("amount", 0.0)) else ""), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        if (a.s("details").isNotEmpty()) Text(a.s("details"), color = Look.ink, fontSize = 13.sp)
                        Text("Asked by " + Engine.store.name(a.owner) + " · " + approvers.joinToString { u -> Engine.store.name(u) + (dec.optJSONObject(u)?.let { if (it.optBoolean("approved")) " ✓" else " ✗" } ?: " (waiting)") }, color = Look.soft, fontSize = 12.sp)
                        if (me in approvers && !dec.has(me)) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Field(note, { note = it }, "Note (optional)", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
                            SoftBtn("Reject", color = Look.redText) { bg { Engine.sync.decide(a, false, note, null) } }; Spacer(Modifier.width(6.dp))
                            Btn("Approve", color = Look.green) { bg { Engine.sync.decide(a, true, note, null) } } }
                    } } } }
        }
    }
    if (newMeet) MeetingSheet { newMeet = false }
    if (newPoll) PollSheet { newPoll = false }
    if (newAppr) ApprovalSheet { newAppr = false }
}

@Composable
internal fun ChatPick(conv: String, onPick: (String) -> Unit) {
    val convs = remember { Engine.store.convList().filter { !it.left }.take(60) }
    var q by remember { mutableStateOf("") }
    Text("In which chat", color = Look.soft, fontSize = 12.sp)
    Field(q, { q = it }, "Search chats", Modifier.fillMaxWidth())
    Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
        convs.filter { q.isBlank() || chatTitle(it).contains(q, true) }.forEach { c ->
            Text(chatTitle(c), Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (c.id == conv) Look.accTint else Color.Transparent).androidxClick { onPick(c.id) }.padding(8.dp), color = Look.ink, fontSize = 13.sp) }
    }
}

@Composable
private fun MeetingSheet(onClose: () -> Unit) {
    var conv by remember { mutableStateOf("") }; var title by remember { mutableStateOf("") }; var date by remember { mutableStateOf(SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date())) }
    var time by remember { mutableStateOf("11:00") }; var mins by remember { mutableIntStateOf(60) }; var online by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }; var place by remember { mutableStateOf("") }; var agenda by remember { mutableStateOf("") }; var err by remember { mutableStateOf("") }
    Sheet("New meeting", onClose, 580) {
        Field(title, { title = it }, "Title (PTM, review, site meeting…)", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
        Row { Field(date, { date = it }, "Date dd-mm-yyyy", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(time, { time = it }, "Time 24h", Modifier.weight(1f)) }
        Choice(listOf(30 to "30 min", 60 to "1 hour", 90 to "1.5 h", 120 to "2 hours"), mins) { mins = it }
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(online, { online = it }); Text("Online (FaceTime / Meet / Zoom link)", color = Look.ink) }
        if (online) Field(link, { link = it }, "Link", Modifier.fillMaxWidth()) else Field(place, { place = it }, "Place", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp)); Field(agenda, { agenda = it }, "Agenda — one point per line", Modifier.fillMaxWidth(), singleLine = false, minHeight = 60)
        Spacer(Modifier.height(6.dp)); ChatPick(conv) { conv = it }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Create", enabled = title.isNotBlank() && conv.isNotEmpty()) {
                val d = parseDay(date); val p = time.split(":"); val h = p.getOrNull(0)?.toIntOrNull(); val m = p.getOrNull(1)?.toIntOrNull() ?: 0
                if (d == null || h == null) { err = "Write the date like 25-12-2026 and time like 14:30."; return@Btn }
                val start = startOfDay(d) + (h * 60 + m) * 60_000L
                val mt = newMeeting(title.trim(), start, start + mins * 60_000L, online, link.trim(), place.trim(), agenda.lines().map { it.trim() }.filter { it.isNotEmpty() }, emptyList())
                val c = conv; bg { Engine.sync.saveMeeting(c, mt) }; Toast.show("Meeting created"); onClose()
            } }
    }
}

@Composable
private fun PollSheet(onClose: () -> Unit) {
    var conv by remember { mutableStateOf("") }; var q by remember { mutableStateOf("") }; var opts by remember { mutableStateOf("Yes\nNo") }; var multi by remember { mutableStateOf(false) }
    Sheet("New poll", onClose, 520) {
        Field(q, { q = it }, "Question", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
        Field(opts, { opts = it }, "Answers — one per line", Modifier.fillMaxWidth(), singleLine = false, minHeight = 90)
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(multi, { multi = it }); Text("Several answers allowed", color = Look.ink) }
        ChatPick(conv) { conv = it }
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Send poll", enabled = q.isNotBlank() && conv.isNotEmpty() && opts.lines().count { it.isNotBlank() } >= 2) {
                val c = conv; val qq = q.trim(); val o = opts.lines().map { it.trim() }.filter { it.isNotEmpty() }; val m = multi
                bg { Engine.sync.createPoll(c, qq, o, m) }; Toast.show("Poll sent"); onClose() } }
    }
}

@Composable
private fun ApprovalSheet(onClose: () -> Unit) {
    var conv by remember { mutableStateOf("") }; var title by remember { mutableStateOf("") }; var details by remember { mutableStateOf("") }; var amount by remember { mutableStateOf("") }
    var who by remember { mutableStateOf(setOf<String>()) }
    val members = Engine.store.conv(conv)?.members?.filter { it.isNotEmpty() && it != Engine.store.me } ?: emptyList()
    Sheet("Ask for approval", onClose, 560) {
        Field(title, { title = it }, "What needs approval", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
        Field(details, { details = it }, "Details", Modifier.fillMaxWidth(), singleLine = false, minHeight = 60); Spacer(Modifier.height(6.dp))
        Field(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, "Amount ₹ (optional)", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
        ChatPick(conv) { conv = it; who = emptySet() }
        if (members.isNotEmpty()) { Text("Approvers", color = Look.soft, fontSize = 12.sp)
            members.forEach { u -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(u in who, { who = if (it) who + u else who - u }); Text(Engine.store.name(u), color = Look.ink) } } }
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Send", enabled = title.isNotBlank() && conv.isNotEmpty() && who.isNotEmpty()) {
                val c = conv; val t = title.trim(); val d = details.trim(); val a = amount.toDoubleOrNull(); val w = who.toList()
                bg { Engine.sync.askApproval(c, t, d, a, w) }; Toast.show("Sent for approval"); onClose() } }
    }
}

/** The quote as a PDF with the lead's company logo and name (or the iTeam logo), ready to send. */
private fun quotePdf(l: Rec, a: Rec) {
    val amount = a.p.optDouble("amount", 0.0).let { if (it.isNaN()) 0.0 else it }
    val lines = listOfNotNull(
        "To: " + l.s("name") + (if (l.s("company").isNotEmpty()) ", " + l.s("company") else ""),
        l.s("phone").takeIf { it.isNotEmpty() }?.let { "Phone: $it" }, l.s("email").takeIf { it.isNotEmpty() }?.let { "Email: $it" },
        "Date: " + dateText(a.p.optDouble("date", 0.0).takeIf { it > 0 }?.let { SwiftDate.toMillis(it) } ?: a.created), "",
        "## " + a.s("title").ifEmpty { "Quotation" }, a.s("detail").takeIf { it.isNotEmpty() }, "",
        if (amount > 0) "Amount: " + money(amount) else null,
        a.s("acceptance").takeIf { it.isNotEmpty() }?.let { "Client's answer: $it" }, "",
        "From: " + Engine.store.myName)
    bg { PdfMaker.make("CRM", "Quotation — " + l.s("name"), lines, company = l.s("companyID").ifEmpty { null }) }
}
