package com.jondhale.iteam

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

// HR module (owner and admins) and My portfolio (every person). Same data and rules as iPhone (HRViews.swift).
// Files attached to documents are added on iPhone for now; Android shows their names.

private val Warn = Color(0xFFF57C00)
private val Bad = Color(0xFFD32F2F)
private fun memberName(app: AppState, m: Rec) = m.memberName.ifEmpty { app.store.name(m.d.optString("userID")) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HRHome(app: AppState, onBack: (() -> Unit)?, open: (Page) -> Unit) {
    val me = app.store.me
    val companies = remember(app.tick) { app.store.attList().filter { it.ak == "company" && !it.deleted && isStaff(it.d, me) }.sortedBy { it.d.optString("name") } }
    var companyID by remember { mutableStateOf(app.store.pref("activeCompanyID")) }
    val company = companies.firstOrNull { it.id == companyID } ?: companies.firstOrNull()
    var terms by remember { mutableStateOf(false) }
    Scaffold(topBar = { PremiumTopBar(tr("HR"), onBack) }) { pad ->
        if (company == null) {
            Column(Modifier.padding(pad).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("HR is for owners and admins"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(tr("Create a company in Attendance, or ask the owner to make you an admin. Your own file is in My portfolio."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ open(Page.Portfolio) }, Modifier.padding(top = 12.dp)) { Text(tr("Open my portfolio")) }
            }
        } else {
            val members = remember(app.tick, company.id) { app.sync.attAll("member", company.id).filter { !it.deleted && it.d.optString("userID").isNotEmpty() && it.d.optBoolean("active", true) && (!it.d.has("accepted") || it.d.optBoolean("accepted")) }.sortedBy { memberName(app, it) } }
            val items = remember(app.tick, company.id) { app.sync.attAll("hr", company.id).filter { !it.deleted } }
            val by = items.groupBy { it.s("memberID") }
            LazyColumn(Modifier.padding(pad)) {
                if (companies.size > 1) item {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                        companies.forEach { c -> FilterChip(company.id == c.id, { companyID = c.id; app.store.setPref("activeCompanyID", c.id) }, { Text(c.d.optString("name")) }, Modifier.padding(end = 6.dp)) }
                    }
                }
                item {
                    StatTiles("${members.size}" to "People", "${members.sumOf { HR.warnings(by[it.id] ?: emptyList()) }}" to "Warnings in force",
                        "${members.sumOf { m -> (by[m.id] ?: emptyList()).let { l -> l.count { it.d.optString("type") == "request" && HR.overdue(it, l) } } }}" to "Overdue documents")
                    ActionRow("") {
                        ActionPill(Icons.Default.Description, tr("Company terms") + " (v${company.d.optInt("termsVer", 1)})") { terms = true }
                        ActionPill(Icons.Default.Badge, "My portfolio") { open(Page.Portfolio) }
                        ActionPill(Icons.Default.Payments, "Salaries") { open(Page.Salaries(company.id)) }
                    }
                }
                val pendingTerms = members.count { !HR.termsOK(it, company.d) }
                if (pendingTerms > 0) item { NoteCard("$pendingTerms " + tr("not accepted the current terms yet"), warn = true) }
                item { SectionHeader(tr("People in") + " " + company.d.optString("name")) }
                if (members.isEmpty()) item { Empty(tr("No iTeam users in this company yet. Add people in Attendance → People.")) }
                items(members, key = { it.id }) { m ->
                    val l = by[m.id] ?: emptyList()
                    val w = HR.warnings(l); val od = l.count { it.d.optString("type") == "request" && HR.overdue(it, l) }
                    ListItem(headlineContent = { Text(memberName(app, m), fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text(listOfNotNull(m.d.optString("designation").ifEmpty { null }, if (w > 0) "⚠️ $w" else null, if (od > 0) "📥 $od overdue" else null,
                            if (!HR.termsOK(m, company.d)) "Terms pending" else null).joinToString(" · "), color = if (od > 0) Bad else MaterialTheme.colorScheme.onSurfaceVariant) },
                        modifier = Modifier.clickable { open(Page.HRFile(company.id, m.id, true)) })
                }
                item {
                    NoteCard(tr("Only the owner and admins of this company see this. To make someone HR, make them an admin in Attendance → People and give them the role “HR officer”."), modifier = Modifier.padding(top = 8.dp))
                }
            }
            if (terms) HRTermsEdit(app, company) { terms = false }
        }
    }
}

@Composable
private fun HRTile(value: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(value, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = color); Text(label, fontSize = 11.sp) }
}

@Composable
private fun HRTermsEdit(app: AppState, company: Rec, onClose: () -> Unit) {
    var text by remember { mutableStateOf(company.d.optString("terms")) }
    val owner = company.d.optString("ownerID") == app.store.me
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Company terms")) }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            Text(tr("Standard terms (always included)"), fontWeight = FontWeight.Bold)
            HR.standardTerms.forEachIndexed { i, t -> Text("${i + 1}. $t", fontSize = 12.sp) }
            OutlinedTextField(text, { text = it }, label = { Text(tr("Your company's own rules (optional)")) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 3)
            Text(tr("Publishing a new version asks every person to accept again. Only the owner can publish."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({
        val d = JSONObject(company.d.toString()).put("terms", text.trim()).put("termsVer", company.d.optInt("termsVer", 1) + 1)
        app.bg { app.sync.attSaveCompany(company, d) }; onClose()
    }, enabled = owner) { Text(tr("Publish new version")) } }, dismissButton = { TextButton(onClose) { Text(tr("Close")) } })
}

@Composable
fun HRFileScreen(app: AppState, companyID: String, memberID: String, staff: Boolean, onBack: () -> Unit, open: (Page) -> Unit) {
    val company = app.store.attRec(companyID); val m = app.store.attRec(memberID)
    if (company == null || m == null) { Scaffold(topBar = { PremiumTopBar(tr("File"), onBack) }) { Text(tr("Not available"), Modifier.padding(it).padding(24.dp)) }; return }
    val items = remember(app.tick) { app.sync.hrItems(companyID, memberID) }
    var issuing by remember { mutableStateOf<String?>(null) }
    var addDoc by remember { mutableStateOf<String?>(null) }
    val uid = m.d.optString("userID")
    fun of(vararg t: String) = items.filter { it.d.optString("type") in t }
    val ctxFile = androidx.compose.ui.platform.LocalContext.current
    Scaffold(topBar = { PremiumTopBar(memberName(app, m), onBack) {
        IconButton({ runCatching { Reports.share(ctxFile, "HR & Portfolio", memberName(app, m) + " — " + company.d.optString("name"), hrFileLines(app, company, m, items, staff)) } }) {
            Text("PDF", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
    } }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            item {
                Text(listOf(m.d.optString("designation"), m.d.optString("department"), company.d.optString("name")).filter { it.isNotEmpty() }.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (HR.termsOK(m, company.d)) Text("✅ " + tr("Terms accepted") + (m.d.dateMs("termsAt")?.let { " · ${dateText(it)}" } ?: ""), color = Color(0xFF2E7D32), fontSize = 12.sp)
                else Text("📄 " + tr("Has not accepted the current terms") + " (v${company.d.optInt("termsVer", 1)})", color = Warn, fontSize = 12.sp)
            }
            if (staff) item {
                SectionHeader(tr("Work in") + " " + company.d.optString("name"))
                val month = AttData.key(System.currentTimeMillis()).take(7)
                val days = remember(app.tick) { app.sync.attAll("entry", companyID).count { !it.deleted && it.s("memberID") == memberID && it.s("day").startsWith(month) } }
                val reqs = remember(app.tick) { app.store.buildList().filter { it.bkind == "req" && !it.deleted && it.companyID == companyID } }
                val tasks = remember(app.tick) { app.store.taskList().filter { uid in it.assignees && it.status != "done" } }
                Row(Modifier.padding(top = 6.dp)) {
                    MiniFact("Days this month", "$days", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
                    MiniFact("Badge points", "${app.sync.stockPoints(reqs).firstOrNull { it.first == uid }?.third ?: 0}", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
                    MiniFact("Requirements", "${reqs.count { it.f("a_r") == uid }}", Modifier.weight(1f))
                }
                Text(tr("Tasks working on") + " (${tasks.size})", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                tasks.take(12).forEach { t -> Text("• " + t.title, Modifier.clickable { open(Page.Task(t.id)) }.padding(vertical = 2.dp), fontSize = 13.sp) }
                if (tasks.isEmpty()) Text(tr("No open tasks in the chats you share."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item { PayFileSection(app, company, m, staff) }
            item { SectionHeader(tr("Warnings, memos & action")) }
            val disc = of("warning", "memo", "disciplinary")
            if (disc.isEmpty()) item { Text(tr(if (staff) "Nothing on record." else "No warnings. Keep it up."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(disc, key = { it.id }) { r -> HRItemRow(app, r, company, m, staff, revoke = true) }
            if (staff) item {
                val live = disc.filter { it.status != "revoked" }.map { it.d.optString("type") }
                val next = if ("memo" in live) "disciplinary" else if ("warning" in live) "memo" else "warning"
                Row { Button({ issuing = next }) { Text(tr("Issue a") + " " + HR.label(next).lowercase()) }
                    if (next != "warning") TextButton({ issuing = "warning" }) { Text(tr("Warning instead")) } }
            }
            item { SectionHeader(tr("Suggestions from HR")) }
            items(of("suggestion"), key = { it.id }) { r -> HRItemRow(app, r, company, m, staff, revoke = false) }
            if (staff) item { Row(Modifier.padding(top = 4.dp)) { ActionPill(Icons.Default.Lightbulb, "Suggest a change") { issuing = "suggestion" } } }
            item { SectionHeader(tr("Documents HR asked for")) }
            items(of("request"), key = { it.id }) { r ->
                val done = HR.done(r, items); val late = HR.overdue(r, items)
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Row { Text(r.d.optString("title"), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(if (done) tr("Uploaded") else if (late) tr("OVERDUE") else (r.d.dateMs("due")?.let { tr("Due") + " " + dateText(it) } ?: tr("Requested")),
                            color = if (done) Color(0xFF2E7D32) else if (late) Bad else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    if (r.d.optString("notes").isNotEmpty()) Text(r.d.optString("notes"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!done) Row {
                        if (staff) {
                            TextButton({ app.bg {
                                val d = JSONObject(r.d.toString()); d.put("notes", (d.optString("notes").let { n -> if (n.isEmpty()) "" else n + "\n" }) + "Reminder sent " + dateText(System.currentTimeMillis()))
                                app.sync.hrSave(company, m, r, d, r.status)
                                app.sync.sendText(app.sync.directID(app.store.me, uid), "📥 Reminder from HR (${company.d.optString("name")}): please upload “${r.d.optString("title")}”.")
                            } }) { Text(tr("Send reminder")) }
                            if (late) TextButton({ issuing = "warning" }) { Text(tr("Issue warning"), color = Bad) }
                            TextButton({ app.bg { app.sync.hrSave(company, m, r, r.d, r.status, deleted = true) } }) { Text(tr("Delete")) }
                        } else Button({ addDoc = r.id }) { Text(tr("Add it now")) }
                    }
                }
            }
            if (staff) item { Row(Modifier.padding(top = 4.dp)) { ActionPill(Icons.Default.Inbox, "Ask for a document") { issuing = "request" } } }
            item { SectionHeader(tr("Certificates, biodata & reports")) }
            val docs = of("doc")
            if (docs.isEmpty()) item { Text(tr("No documents yet."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            HR.docCats.filter { c -> docs.any { it.d.optString("category") == c } }.forEach { cat ->
                item { Text(cat, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
                items(docs.filter { it.d.optString("category") == cat }, key = { it.id }) { r -> HRItemRow(app, r, company, m, staff || r.s("by").ifEmpty { r.owner } == app.store.me, revoke = false) }
            }
            item {
                Row(Modifier.padding(top = 4.dp)) { ActionPill(Icons.Default.UploadFile, if (staff) "Add a document for company records" else "Add a certificate, biodata or report") { addDoc = "-" } }
                Text(tr("Visible to the owner and HR of this company and to the person only."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("🕒 " + tr(FileKeep.short), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            if (staff) of("history").firstOrNull()?.d?.optString("notes")?.takeIf { it.isNotEmpty() }?.let { h ->
                item { SectionHeader(tr("Warnings from other companies")); h.split("\n").forEach { Text(it, fontSize = 12.sp) } }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
    issuing?.let { t -> HRIssueDialog(app, company, m, t) { issuing = null } }
    addDoc?.let { rid -> HRDocDialog(app, company, m, staff, if (rid == "-") "" else rid, items.firstOrNull { it.id == rid }?.d?.optString("title").orEmpty()) { addDoc = null } }
}

@Composable
private fun HRItemRow(app: AppState, r: Rec, company: Rec, m: Rec, canChange: Boolean, revoke: Boolean) {
    val h = r.d; val revoked = r.status == "revoked"
    val ctx = androidx.compose.ui.platform.LocalContext.current; val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row { Text(HR.icon(h.optString("type")) + " " + HR.label(h.optString("type")) + if (revoked) " · REVOKED" else "", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = if (revoked) MaterialTheme.colorScheme.onSurfaceVariant else if (h.optString("type") == "warning") Warn else if (h.optString("type") in HR.levels) Bad else MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            Text(dateText(r.created), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(h.optString("title"), fontWeight = FontWeight.SemiBold)
        if (h.optString("notes").isNotEmpty()) Text(h.optString("notes"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(tr("By") + " " + h.optString("byName").ifEmpty { app.store.name(r.s("by").ifEmpty { r.owner }) }, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Att.list(h.optJSONArray("files")).forEach { att ->
            Text("📎 " + att.name, Modifier.clickable { app.run(scope) { val f = Media.load(ctx, app.sync.cloudKit, att); Media.open(ctx, f, att) } }.padding(vertical = 3.dp),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        }
        if (canChange) Row {
            if (revoke && !revoked) TextButton({ app.bg { app.sync.hrSave(company, m, r, JSONObject(h.toString()).put("revokedBy", app.store.myName), "revoked") } }) { Text(tr("Revoke")) }
            TextButton({ app.bg { app.sync.hrSave(company, m, r, h, r.status, deleted = true) } }) { Text(tr("Delete")) }
        }
    }
}

@Composable
private fun HRIssueDialog(app: AppState, company: Rec, m: Rec, type: String, onClose: () -> Unit) {
    var title by remember { mutableStateOf("") }; var notes by remember { mutableStateOf("") }; var days by remember { mutableStateOf(7) }
    AlertDialog(onDismissRequest = onClose, title = { Text(HR.label(type)) }, text = {
        Column {
            OutlinedTextField(title, { title = it }, label = { Text(tr(if (type == "request") "Which document? (e.g. Health certificate)" else if (type == "suggestion") "What should change?" else "Reason")) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(notes, { notes = it }, label = { Text(tr("Details (optional)")) }, modifier = Modifier.fillMaxWidth())
            if (type == "request") {
                Text(tr("Time limit"), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) { listOf(0, 3, 7, 15, 30).forEach { n -> FilterChip(days == n, { days = n }, { Text(if (n == 0) tr("None") else "$n " + tr("days")) }, Modifier.padding(end = 6.dp)) } }
            }
            Text(tr(when (type) { "warning" -> "The person is told at once and it is noted in their portfolio."; "memo" -> "A memo is the step after a warning that was not listened to."
                "disciplinary" -> "This also files a grievance for the company's grievance officer to take disciplinary action."
                "request" -> "After the date it turns red and you can send a reminder or issue a warning."; else -> "A friendly suggestion — it is not a warning." }),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({
        val d = JSONObject().put("type", type).put("title", title.trim()).put("notes", notes.trim())
        if (type == "request" && days > 0) d.put("due", SwiftDate.now() + days * 86_400.0)
        val nm = m.memberName.ifEmpty { app.store.name(m.d.optString("userID")) }
        app.bg {
            app.sync.hrSave(company, m, null, d)
            if (type == "disciplinary") app.sync.voiceFile(company, "grievance", "Disciplinary action requested against $nm: ${title.trim()}" + (if (notes.isBlank()) "" else "\n${notes.trim()}"), nm, null, app.store.myName + " (HR)", app.store.me, "hr")
        }
        onClose()
    }, enabled = title.isNotBlank()) { Text(tr(if (type == "request") "Send" else "Issue")) } }, dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}

@Composable
private fun HRDocDialog(app: AppState, company: Rec, m: Rec, staff: Boolean, reqID: String, reqTitle: String, onClose: () -> Unit) {
    var title by remember { mutableStateOf(reqTitle) }; var notes by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(if (reqTitle.contains("health", true)) "Health reports" else if (staff && reqID.isEmpty()) "Company records" else HR.docCats[0]) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var picked by remember { mutableStateOf<android.net.Uri?>(null) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { u -> if (u != null) picked = u }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Add document")) }, text = {
        Column {
            OutlinedTextField(title, { title = it }, label = { Text(tr("Title (e.g. B.Com certificate)")) }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState())) { HR.docCats.forEach { c -> FilterChip(cat == c, { cat = c }, { Text(c) }, Modifier.padding(end = 6.dp)) } }
            OutlinedTextField(notes, { notes = it }, label = { Text(tr("Details: number, issued by, date…")) }, modifier = Modifier.fillMaxWidth())
            TextButton({ pick.launch("*/*") }) { Text(if (picked == null) "📎 " + tr("Attach the file (photo, PDF…)") else "📎 " + tr("File chosen — tap to change")) }
            Text("🕒 " + tr(FileKeep.short), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({
        val uri = picked
        app.bg {
            val d = JSONObject().put("type", "doc").put("title", title.trim()).put("notes", notes.trim()).put("category", cat).put("reqID", reqID)
            if (uri != null) {
                // Encrypted on this phone, uploaded once; the record carries only the key and the name.
                val pr = Media.file(ctx, uri)
                app.sync.cloudKit.uploadBlob(pr.blob.first, pr.blob.second)
                d.put("files", org.json.JSONArray().put(pr.att.json()))
            }
            app.sync.hrSave(company, m, null, d)
        }
        onClose()
    }, enabled = title.isNotBlank()) { Text(tr("Save")) } }, dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}

@Composable
fun PortfolioScreen(app: AppState, onBack: () -> Unit, open: (Page) -> Unit) {
    val me = app.store.me
    val mine = remember(app.tick) { app.store.attList().filter { it.ak == "member" && !it.deleted && it.d.optString("userID") == me && (!it.d.has("accepted") || it.d.optBoolean("accepted")) } }
    var reading by remember { mutableStateOf<Rec?>(null) }
    LaunchedEffect(Unit) { app.bg { app.sync.hrShareHistory() } }
    Scaffold(topBar = { PremiumTopBar(tr("My portfolio"), onBack) }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            if (mine.isEmpty()) item { Box(Modifier.padding(top = 10.dp)) { EmptyCard(tr("When a company adds you, its terms and your file appear here.")) } }
            items(mine, key = { it.id }) { m ->
                val c = app.store.attRec(m.s("companyID")) ?: return@items
                val l = app.sync.hrItems(c.id, m.id)
                val ok = HR.termsOK(m, c.d); val od = l.count { it.d.optString("type") == "request" && HR.overdue(it, l) }
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp)) {
                    Text(c.d.optString("name"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    TextButton({ reading = m }) { Text(if (ok) "✅ " + tr("Terms accepted — read again") else "📄 " + tr("Read and accept the terms") + " (v${c.d.optInt("termsVer", 1)})", color = if (ok) Color(0xFF2E7D32) else Warn) }
                    Column(Modifier.fillMaxWidth().clickable { open(Page.HRFile(c.id, m.id, false)) }.padding(vertical = 4.dp)) {
                        Text(tr("My file") + "  ›", fontWeight = FontWeight.SemiBold)
                        Text("${HR.warnings(l)} " + tr("warnings in force") + " · ${l.count { it.d.optString("type") == "request" && !HR.done(it, l) }} " + tr("documents to upload") + if (od > 0) " · $od OVERDUE" else "",
                            fontSize = 12.sp, color = if (od > 0) Bad else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { Text(tr("Your portfolio is yours. Each company sees only the part for that company. Warnings that are not revoked are summarised for HR of a company you join later — that is part of the terms you accept."),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
        }
    }
    reading?.let { m -> app.store.attRec(m.s("companyID"))?.let { c -> HRTermsDialog(app, c, m) { reading = null } } }
}

@Composable
fun HRTermsDialog(app: AppState, company: Rec, m: Rec, onClose: () -> Unit) {
    val ok = HR.termsOK(m, company.d)
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Terms") + " — " + company.d.optString("name")) }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            HR.standardTerms.forEachIndexed { i, t -> Text("${i + 1}. $t", fontSize = 13.sp, modifier = Modifier.padding(bottom = 4.dp)) }
            company.d.optString("terms").takeIf { it.isNotEmpty() }?.let { Text(tr("The company's own terms"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)); Text(it, fontSize = 13.sp) }
            Text(tr("Version") + " ${company.d.optInt("termsVer", 1)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { if (!ok) TextButton({ app.bg { app.sync.hrAcceptTerms(company, m) }; onClose() }) { Text(tr("I have read and I accept")) } },
        dismissButton = { TextButton(onClose) { Text(tr("Close")) } })
}

/** A person's file as plain lines for the PDF. The person's own copy leaves out what only HR sees. */
private fun hrFileLines(app: AppState, company: Rec, m: Rec, items: List<Rec>, staff: Boolean): List<String> {
    val out = mutableListOf<String>()
    out += listOf(m.d.optString("designation"), m.d.optString("department"), company.d.optString("name")).filter { it.isNotEmpty() }.joinToString(" · ")
    out += if (HR.termsOK(m, company.d)) "Terms accepted" + (m.d.dateMs("termsAt")?.let { " on " + dateText(it) } ?: "") else "Current terms NOT accepted (version " + company.d.optInt("termsVer", 1) + ")"
    fun block(title: String, types: List<String>) {
        val l = items.filter { it.d.optString("type") in types }
        out += ""; out += title.uppercase() + " (" + l.size + ")"
        if (l.isEmpty()) out += "  None"
        for (r in l) {
            val h = r.d
            val state = if (r.status == "revoked") "  [REVOKED]" else if (h.optString("type") == "request") (if (HR.done(r, items)) "  [uploaded]" else if (HR.overdue(r, items)) "  [OVERDUE]" else "  [waiting]") else ""
            out += "  " + dateText(r.created) + "  ·  " + HR.label(h.optString("type")) + "  ·  " + h.optString("title") + state
            if (h.optString("notes").isNotEmpty()) h.optString("notes").split("\n").forEach { out += "      " + it }
            val files = Att.list(h.optJSONArray("files"))
            if (files.isNotEmpty()) out += "      Files: " + files.joinToString(", ") { it.name }
            out += "      By " + h.optString("byName").ifEmpty { app.store.name(r.s("by").ifEmpty { r.owner }) }
        }
    }
    block("Warnings, memos & action", listOf("warning", "memo", "disciplinary"))
    block("Suggestions from HR", listOf("suggestion"))
    block("Documents HR asked for", listOf("request"))
    block("Certificates, biodata & reports", listOf("doc"))
    if (staff) items.firstOrNull { it.d.optString("type") == "history" }?.d?.optString("notes")?.takeIf { it.isNotEmpty() }?.let { h ->
        out += ""; out += "WARNINGS FROM OTHER COMPANIES"; h.split("\n").forEach { out += "  " + it }
    }
    return out
}
