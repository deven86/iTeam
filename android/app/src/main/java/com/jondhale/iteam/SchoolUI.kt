package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

// Schools & institutes on Android (19 Dec 2026) — same data and rules as the iPhone and PC (see SchoolSetup.kt).

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SchoolInstitutesDialog(app: AppState, onDone: () -> Unit) {
    val list = remember(app.tick) { app.sync.schoolInstitutes() }
    val others = remember(app.tick) { app.store.attList().filter { it.ak == "company" && !it.deleted && SchoolSetup.of(it.d) == null && app.sync.schoolIsAdmin(it.id) } }
    var edit by remember { mutableStateOf<Pair<Rec?, Boolean>?>(null) }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Schools & institutes")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(tr("Classes, fees for each class, class teacher and roster. Students admitted to a class get its fees; the class teacher fills their details."), style = MaterialTheme.typography.bodySmall)
            list.forEach { (c, s) -> val cls = SchoolSetup.classes(s)
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(enabled = app.sync.schoolIsAdmin(c.id)) { edit = c to false }, shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("🏫 " + c.d.optString("name"), fontWeight = FontWeight.Bold)
                        Text(listOf(s.optString("type"), s.optString("board"), s.optString("year")).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        Text("${cls.size} " + tr("classes") + " · " + cls.joinToString { SchoolSetup.label(it) }.take(80), style = MaterialTheme.typography.bodySmall)
                    } } }
            if (others.isNotEmpty()) { FormLabel("Turn a company into a school")
                FlowRow { others.forEach { c -> AssistChip({ edit = c to false }, { Text(c.d.optString("name")) }, Modifier.padding(end = 4.dp)) } } }
        }
    }, confirmButton = { TextButton({ edit = null to true }) { Text(tr("New school / institute")) } }, dismissButton = { TextButton(onDone) { Text(tr("Close")) } })
    edit?.let { (c, _) -> SchoolSetupDialog(app, c) { edit = null } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SchoolSetupDialog(app: AppState, company: Rec?, onDone: () -> Unit) {
    val s0 = remember { SchoolSetup.of(company?.d)?.let { JSONObject(it.toString()) } ?: SchoolSetup.newSchool(School.types.first()) }
    var name by remember { mutableStateOf("") }
    val vals = remember { mutableStateMapOf<String, String>().apply { listOf("type", "board", "university", "examBody", "affiliation", "address", "principal", "phone", "year").forEach { put(it, s0.optString(it)) } } }
    val classes = remember { mutableStateListOf<JSONObject>().apply { addAll(SchoolSetup.classes(s0).map { JSONObject(it.toString()) }) } }
    var tFields by remember { mutableStateOf(SchoolSetup.teacherFields(s0).toSet()) }
    var stuFields by remember { mutableStateOf(SchoolDocs.studentFields(s0).joinToString("\n")) }
    var feeFields by remember { mutableStateOf(SchoolDocs.feeFields(s0).joinToString("\n")) }
    var tick by remember { mutableIntStateOf(0) }
    var openID by remember { mutableStateOf("") }
    var teacherFor by remember { mutableStateOf<JSONObject?>(null) }
    var div by remember { mutableStateOf("A") }
    AlertDialog(onDismissRequest = onDone, title = { Text(if (company == null) tr("New school / institute") else company.d.optString("name")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (company == null) OutlinedTextField(name, { name = it }, label = { Text(tr("Name")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            FormLabel("Type")
            FlowRow { School.types.forEach { t -> FilterChip(vals["type"] == t, { vals["type"] = t }, { Text(t.substringBefore(" (")) }, Modifier.padding(end = 4.dp)) } }
            listOf("board" to "Board (SSC, CBSE, ICSE, IB…)", "university" to "University (if college)", "examBody" to "Examining body", "affiliation" to "Affiliation / UDISE no.",
                "principal" to "Principal / head", "phone" to "Office phone", "address" to "Address", "year" to "Academic year (2026-27)").forEach { (k, l) ->
                OutlinedTextField(vals[k] ?: "", { vals[k] = it }, label = { Text(tr(l)) }, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), singleLine = true) }
            FormLabel("Classes / years")
            OutlinedTextField(div, { div = it }, label = { Text(tr("Division for new classes")) }, modifier = Modifier.width(180.dp), singleLine = true)
            Row(Modifier.horizontalScroll(rememberScrollState())) { School.grades(vals["type"] ?: "").forEach { g ->
                AssistChip({ classes.add(SchoolSetup.newClass(g, div.trim())); tick++ }, { Text("+ $g") }, Modifier.padding(end = 4.dp)) } }
            if (tick >= 0) classes.toList().forEachIndexed { i, c ->
                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp), shape = RoundedCornerShape(14.dp)) { Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { openID = if (openID == c.optString("id")) "" else c.optString("id") }) {
                            Text(SchoolSetup.label(c), fontWeight = FontWeight.Bold)
                            Text(tr("Teacher") + ": " + c.optString("teacherName").ifEmpty { "—" } + " · " + tr("fees") + " " + money(SchoolSetup.total(c)), style = MaterialTheme.typography.bodySmall) }
                        TextButton({ classes.removeAt(i); tick++ }) { Text("✕") } }
                    if (openID == c.optString("id")) {
                        OutlinedButton({ teacherFor = c }) { Text(if (c.optString("teacherID").isEmpty()) tr("Pick class teacher") else tr("Change class teacher")) }
                        listOf("div" to "Division", "room" to "Room", "capacity" to "Seats", "subjects" to "Subjects").forEach { (k, l) ->
                            OutlinedTextField(c.optString(k), { c.put(k, it); tick++ }, label = { Text(tr(l)) }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                        OutlinedTextField(c.optString("roster"), { c.put("roster", it); tick++ }, label = { Text(tr("Class roster / timetable")) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                        FormLabel("Fees for this class")
                        SchoolSetup.fees(c).forEachIndexed { fi, f -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(f.optString("head") + " · " + money(f.optDouble("amount", 0.0)) + " · " + f.optString("due").ifEmpty { tr("on admission") }, Modifier.weight(1f), fontSize = 13.sp)
                            TextButton({ c.optJSONArray("fees")?.remove(fi); tick++ }) { Text("✕") } } }
                        FeeAdder { head, amt, due -> (c.optJSONArray("fees") ?: JSONArray().also { c.put("fees", it) }).put(JSONObject().put("head", head).put("amount", amt).put("due", due)); tick++ }
                    }
                } } }
            FormLabel("Your own fields")
            OutlinedTextField(stuFields, { stuFields = it }, label = { Text(tr("Extra student details — one per line (e.g. Aadhaar no., House)")) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            OutlinedTextField(feeFields, { feeFields = it }, label = { Text(tr("Extra fee details — one per line (e.g. Receipt book no., Concession)")) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            Text(tr("When rules change, add the new field here; it appears on every student or fee form."), style = MaterialTheme.typography.bodySmall)
            FormLabel("What a class teacher can fill")
            FlowRow { (School.extras + SchoolDocs.lines(stuFields)).forEach { x -> FilterChip(x in tFields, { tFields = if (x in tFields) tFields - x else tFields + x }, { Text(x, fontSize = 11.sp) }, Modifier.padding(end = 4.dp)) } }
        }
    }, confirmButton = { TextButton({
        val s = JSONObject(s0.toString()); vals.forEach { (k, v) -> s.put(k, v.trim()) }
        s.put("teacherFields", JSONArray((School.extras + SchoolDocs.lines(stuFields)).filter { it in tFields }))
        s.put("studentFields", JSONArray(SchoolDocs.lines(stuFields))); s.put("feeFields", JSONArray(SchoolDocs.lines(feeFields))); s.put("classes", JSONArray(classes.map { JSONObject(it.toString()) }))
        val n = name.trim()
        app.bg { if (company == null) app.sync.schoolCreate(n, s) else app.sync.schoolSaveSetup(company, s) }; app.toast = tr("Saved"); onDone()
    }, enabled = company != null || name.isNotBlank()) { Text(tr("Save")) } }, dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
    teacherFor?.let { c -> PersonPicker(app, onPick = { u -> if (u != null) { c.put("teacherID", u).put("teacherName", app.store.name(u)); tick++ }; teacherFor = null }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeeAdder(add: (String, Double, String) -> Unit) {
    var head by remember { mutableStateOf("Tuition") }; var amt by remember { mutableStateOf("") }; var due by remember { mutableStateOf("") }
    // 19 Dec 2026: the due date is picked on a calendar (typing still works).
    var pickDue by remember { mutableStateOf(false) }
    val dmy = remember { java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC"); isLenient = false } }
    if (pickDue) {
        val st = rememberDatePickerState(initialSelectedDateMillis = runCatching { dmy.parse(due.trim())?.time }.getOrNull())
        DatePickerDialog(onDismissRequest = { pickDue = false },
            confirmButton = { TextButton({ st.selectedDateMillis?.let { due = dmy.format(java.util.Date(it)) }; pickDue = false }) { Text(tr("OK")) } },
            dismissButton = { TextButton({ due = ""; pickDue = false }) { Text(tr("No date")) } }) { DatePicker(st) }
    }
    Row(Modifier.horizontalScroll(rememberScrollState())) { School.feeHeads.forEach { h -> FilterChip(head == h, { head = h }, { Text(h) }, Modifier.padding(end = 4.dp)) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(amt, { amt = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("₹") }, modifier = Modifier.weight(1f), singleLine = true)
        Spacer(Modifier.width(6.dp))
        OutlinedTextField(due, { due = it }, label = { Text(tr("Due dd-mm-yyyy")) }, modifier = Modifier.weight(1.3f), singleLine = true,
            trailingIcon = { IconButton({ pickDue = true }) { Icon(Icons.Default.DateRange, tr("Pick a date")) } })
        TextButton({ add(head, num(amt), due.trim()); amt = ""; due = "" }, enabled = num(amt) > 0) { Text(tr("Add")) }
    }
}

/** Student form: which institute and class, and interested or admitted. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudentPlacement(app: AppState, extras: MutableMap<String, String>, values: MutableMap<BK, String>, isNew: Boolean) {
    val list = remember { app.sync.schoolInstitutes() }
    if (list.isEmpty()) { Text(tr("Tip: set up your school in “Schools & institutes” to pick the class here and apply its fees."), style = MaterialTheme.typography.bodySmall); return }
    FormLabel("School / institute")
    FlowRow { list.forEach { (c, s) -> FilterChip(extras["company"] == c.id, { extras["company"] = c.id; extras[SchoolSetup.CLASS_ID] = ""; values[BK.subtitle] = s.optString("type") },
        { Text(c.d.optString("name")) }, Modifier.padding(end = 4.dp)) } }
    val s = list.firstOrNull { it.first.id == extras["company"] }?.second ?: return
    Text(listOf(s.optString("type"), s.optString("board"), s.optString("principal").let { if (it.isEmpty()) "" else "Principal $it" }, s.optString("year")).filter { it.isNotEmpty() }.joinToString(" · "),
        style = MaterialTheme.typography.bodySmall)
    FormLabel("Class")
    FlowRow { SchoolSetup.classes(s).forEach { c -> FilterChip(extras[SchoolSetup.CLASS_ID] == c.optString("id"), {
        extras[SchoolSetup.CLASS_ID] = c.optString("id"); extras["Standard / year"] = c.optString("name"); extras["Division"] = c.optString("div"); extras[SchoolSetup.CLASS_TEACHER] = c.optString("teacherName") },
        { Text(SchoolSetup.label(c)) }, Modifier.padding(end = 4.dp)) } }
    SchoolSetup.cls(s, extras[SchoolSetup.CLASS_ID] ?: "")?.let { c -> Text(tr("Class teacher") + ": " + c.optString("teacherName").ifEmpty { "—" } + " · " + tr("fees") + " " + money(SchoolSetup.total(c)), style = MaterialTheme.typography.bodySmall) }
    if (isNew) { FormLabel("Student is")
        Row { FilterChip(values[BK.status] == "Enquiry", { values[BK.status] = "Enquiry" }, { Text(tr("Interested (enquiry)")) }, Modifier.padding(end = 4.dp))
            FilterChip(values[BK.status] == "Admitted", { values[BK.status] = "Admitted" }, { Text(tr("Admitted")) }) } }
}

/** The top of a student's page — like a student ID card, with attendance, fees, homework and result at a glance. */
@Composable
fun StudentPortalCard(app: AppState, s: Rec, kids: List<Rec>) {
    val me = app.store.me
    val all = app.sync.schoolCanEditAll(s)
    val company = app.sync.attCompany(s.extra("company"))
    val cls = SchoolSetup.cls(SchoolSetup.of(company), s.extra(SchoolSetup.CLASS_ID))
    val att = kids.filter { it.kind == "attendance" && !it.deleted }; val present = att.count { it.status in listOf("Present", "Late") }
    val due = kids.filter { it.kind == "fee" && it.status == "Due" && !it.deleted }.sumOf { it.amount }
    val hw = kids.count { it.kind == "homework" && it.status in listOf("Assigned", "Submitted") && !it.deleted }
    val result = kids.filter { it.kind == "result" && !it.deleted }.maxByOrNull { it.date ?: it.created }
    var family by remember { mutableStateOf(false) }
    var receipts by remember { mutableStateOf(false) }
    var lc by remember { mutableStateOf(false) }
    var receiptFor by remember { mutableStateOf<Rec?>(null) }
    val ctxS = androidx.compose.ui.platform.LocalContext.current
    if (receipts) AlertDialog(onDismissRequest = { receipts = false }, title = { Text(tr("Fee receipts") + " — " + s.title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            kids.filter { it.kind == "payment" && !it.deleted && it.amount > 0 }.sortedByDescending { it.date ?: it.created }.forEach { pmt ->
                val fin = app.store.finList().firstOrNull { it.id == "fin_sf_" + pmt.id && !it.deleted }
                val no = fin?.let { VoucherNo.of(it) }.orEmpty()
                ListItem(headlineContent = { Text(money(pmt.amount) + " · " + (pmt.date?.let { dateText(it) } ?: dateText(pmt.created))) },
                    supportingContent = { Text(if (fin == null) tr("Not in the school's Finance (recorded by someone outside the school staff)") else if (no.isNotEmpty()) tr("Receipt") + " $no" else tr("No receipt yet")) },
                    trailingContent = { if (fin != null) TextButton({ receiptFor = fin }) { Text(if (no.isNotEmpty()) tr("Copy") else tr("Issue")) } })
            }
        } }, confirmButton = { TextButton({ receipts = false }) { Text(tr("Close")) } })
    receiptFor?.let { f -> VoucherDialog(app, f.s("book"), f) { receiptFor = null } }
    if (lc) LeavingCertificateDialog(app, s) { lc = false }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(22.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF0F2027), Color(0xFF2C5364), Color(0xFF00B4DB)))).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(60.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape), contentAlignment = Alignment.Center) {
                Text(s.title.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(listOf(s.extra("Standard / year"), s.extra("Division").let { if (it.isEmpty()) "" else "Div $it" }, s.extra("Roll no.").let { if (it.isEmpty()) "" else "Roll $it" }).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { s.s("subtitle") },
                    color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp)
                Text(listOf(company?.optString("name") ?: "", s.extra("GR no.").let { if (it.isEmpty()) "" else "GR $it" }).filter { it.isNotEmpty() }.joinToString(" · "), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
            }
        }
        Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState())) {
            listOf(if (s.status == "Enquiry") tr("Interested") else tr(s.status), s.extra(SchoolSetup.CLASS_TEACHER).let { if (it.isEmpty()) "" else "👩‍🏫 $it" },
                s.extra("Special notes (medical, allergy)").let { if (it.isEmpty()) "" else "⚕ " + it.take(30) }).filter { it.isNotEmpty() }.forEach {
                Text(it, Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 4.dp), color = Color.White, fontSize = 12.sp) }
        }
        Row(Modifier.padding(top = 10.dp)) {
            listOf((if (att.isEmpty()) "—" else "${present * 100 / att.size}%") to tr("Attendance"), money(due) to tr("Fees due"), "$hw" to tr("Homework"), (result?.status ?: "—") to tr("Result")).forEach { (v, l) ->
                Column(Modifier.weight(1f).padding(end = 6.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f)).padding(8.dp)) {
                    Text(v, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1); Text(l, color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp) } }
        }
        if (all && s.status in listOf("Enquiry", "Registered", "Applied", "Selected", "Waitlisted", "Documents pending", "Test / interview")) {
            Text(if (cls == null) tr("Pick the institute and class (Edit), then admit.") else tr("Admit to") + " ${SchoolSetup.label(cls)}: ${money(SchoolSetup.total(cls))} " + tr("fees and the class teacher are applied."),
                Modifier.padding(top = 8.dp), color = Color.White, fontSize = 12.sp)
            Button({ app.bg { app.sync.saveBiz(JSONObject(s.p.toString()).put("status", "Admitted"), s.conv) }; app.toast = tr("Admitted") }, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0F2027))) { Text(tr("Admit")) }
        }
        cls?.optString("roster")?.takeIf { it.isNotBlank() }?.let { Text("🗓 " + it, Modifier.padding(top = 8.dp), color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp) }
        Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            PdfButton("Admissions", tr("Mark sheet") + " — " + s.title) { SchoolPaper.marksheet(s, kids) }
            Text(tr("Mark sheet"), color = Color.White, fontSize = 12.sp); Spacer(Modifier.width(10.dp))
            PdfButton("Admissions", tr("Fee statement") + " — " + s.title) { SchoolPaper.fees(s, kids) }
            Text(tr("Fee statement"), color = Color.White, fontSize = 12.sp); Spacer(Modifier.width(10.dp))
            if (all) TextButton({ family = true }) { Text("👪 " + tr("Parents & guardians"), color = Color.White) }
        }
        // 19 Dec 2026: fee receipts (numbered by the server, owner original / duplicates), leaving certificate, ID card.
        val payments = kids.filter { it.kind == "payment" && !it.deleted && it.amount > 0 }.sortedByDescending { it.date ?: it.created }
        Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            if (payments.isNotEmpty()) TextButton({ receipts = true }) { Text("🧾 " + tr("Fee receipts") + " (${payments.size})", color = Color.White) }
            if (all) TextButton({ lc = true }) { Text("📜 " + (if (s.extra(SchoolDocs.LC_NO).isNotEmpty()) tr("Leaving certificate") + " " + s.extra(SchoolDocs.LC_NO) else tr("Leaving certificate")), color = Color.White) }
            TextButton({ app.bg { SchoolCards.idCard(ctxS, app, s) } }) { Text("🪪 " + tr("ID card"), color = Color.White) }
        }
        val fam = SchoolSetup.familyNames(app.store, s)
        if (fam.isNotEmpty()) Text(tr("On iTeam") + ": " + fam, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
    }
    if (family) PersonPicker(app, onPick = { u -> family = false; if (u != null && u != me) {
        val x = JSONObject(s.p.toString()); val e = x.optJSONObject("extra") ?: JSONObject()
        e.put(SchoolSetup.FAMILY, (s.extra(SchoolSetup.FAMILY).split(",").map { it.trim() }.filter { it.isNotEmpty() } + u).distinct().joinToString(",")); x.put("extra", e)
        if (x.optString("subjectID").isEmpty()) x.put("subjectID", u)
        app.bg { app.sync.saveBiz(x, app.sync.schoolConv(x, s.conv)) }; app.toast = tr("Connected") } })
}


/** Leaving certificate: the owner fills the details and issues the original once (number from the server, locked);
 *  afterwards anyone with the student prints a DUPLICATE COPY. */
@Composable
fun LeavingCertificateDialog(app: AppState, s: Rec, onDone: () -> Unit) {
    val issued = s.extra(SchoolDocs.LC_NO)
    val owner = app.sync.schoolOwner(s) == app.store.me
    val vals = remember { mutableStateMapOf<String, String>().apply { SchoolDocs.lcFields.forEach { put(it, s.extra(it)) }
        if (get("Last class attended").isNullOrEmpty()) put("Last class attended", s.extra("Standard / year"))
        if (get("Date of leaving").isNullOrEmpty()) put("Date of leaving", java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).format(java.util.Date())) } }
    var busy by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Leaving certificate") + if (issued.isNotEmpty()) " · $issued" else "") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(if (issued.isNotEmpty()) tr("Already issued on") + " ${s.extra(SchoolDocs.LC_DATE)}. " + tr("Its number and details can't be changed; this prints a DUPLICATE COPY.")
                else if (!owner) tr("Only the school's owner issues the original leaving certificate.") else tr("The number comes from the iTeam server when you issue it, is never repeated in this school, and can't be changed afterwards."),
                style = MaterialTheme.typography.bodySmall)
            SchoolDocs.lcFields.forEach { k -> OutlinedTextField(vals[k] ?: "", { if (issued.isEmpty()) vals[k] = it }, label = { Text(tr(k)) }, enabled = issued.isEmpty(),
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), singleLine = k != "Remarks") }
        }
    }, confirmButton = { TextButton({
        busy = true
        app.bg {
            val r = runCatching { app.sync.issueLC(s, vals.toMap()) }
            busy = false
            r.onSuccess { (st, dup) -> SchoolCards.lcPdf(ctx, app, st, dup); onDone() }.onFailure { app.toast = it.message ?: tr("Couldn't issue — try again") }
        }
    }, enabled = !busy && (issued.isNotEmpty() || owner)) { Text(if (issued.isNotEmpty()) tr("Print duplicate copy") else tr("Issue leaving certificate")) } },
        dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
}

/** The leaving certificate PDF and the student ID card. */
object SchoolCards {
    private fun schoolName(app: AppState, s: Rec) = app.sync.attCompany(s.extra("company"))?.optString("name").orEmpty().ifEmpty { app.store.myName }

    fun lcPdf(ctx: android.content.Context, app: AppState, s: Rec, duplicate: Boolean) {
        val school = schoolName(app, s)
        val sc = SchoolSetup.of(app.sync.attCompany(s.extra("company")))
        val lines = mutableListOf<String>()
        if (duplicate) lines += "*** DUPLICATE COPY ***"
        lines += "## LEAVING CERTIFICATE"
        lines += "No. ${s.extra(SchoolDocs.LC_NO)} · Date ${s.extra(SchoolDocs.LC_DATE)}"
        lines += listOf(school, sc?.optString("address").orEmpty(), listOf(sc?.optString("board").orEmpty(), sc?.optString("affiliation").orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")).filter { it.isNotEmpty() }
        lines += ""
        SchoolDocs.lcRows(s, school).forEach { (k, v) -> lines += if (v.isEmpty()) k else "$k: $v" }
        lines += ""; lines += "Class teacher                    Clerk                    Principal / Head"
        val keep = app.store.pref("activeCompanyID"); app.store.setPref("activeCompanyID", s.extra("company"))
        runCatching { Reports.share(ctx, "Admissions", "Leaving certificate ${s.extra(SchoolDocs.LC_NO)}" + if (duplicate) " (duplicate)" else "", lines, qr = "iteam://item/biz/${s.id}") }
        app.store.setPref("activeCompanyID", keep)
    }

    /** A CR80 ID card (85.6 × 54 mm), front and back, on an A4 page to print and cut. */
    fun idCard(ctx: android.content.Context, app: AppState, s: Rec) {
        val doc = android.graphics.pdf.PdfDocument()
        val page = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        val cw = 243f; val ch = 153f; val x0 = 40f; val y0 = 60f
        val company = app.sync.attCompany(s.extra("company"))
        val school = schoolName(app, s)
        val bold = android.graphics.Paint().apply { isAntiAlias = true; typeface = android.graphics.Typeface.DEFAULT_BOLD; color = 0xFF111111.toInt() }
        val body = android.graphics.Paint().apply { isAntiAlias = true; color = 0xFF333333.toInt() }
        val white = android.graphics.Paint(bold).apply { color = android.graphics.Color.WHITE }
        fun card(x: Float) { val r = android.graphics.RectF(x, y0, x + cw, y0 + ch)
            c.drawRoundRect(r, 10f, 10f, android.graphics.Paint().apply { color = android.graphics.Color.WHITE })
            c.drawRoundRect(r, 10f, 10f, android.graphics.Paint().apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 0.8f; color = 0xFFBBBBBB.toInt() }) }
        // Front
        card(x0)
        c.save(); c.clipRect(x0, y0, x0 + cw, y0 + 34f)
        c.drawRoundRect(android.graphics.RectF(x0, y0, x0 + cw, y0 + 44f), 10f, 10f, android.graphics.Paint().apply { shader = android.graphics.LinearGradient(x0, y0, x0 + cw, y0, 0xFF0F2027.toInt(), 0xFF00B4DB.toInt(), android.graphics.Shader.TileMode.CLAMP) })
        c.restore()
        val logo = runCatching { company?.optString("logo")?.takeIf { it.isNotEmpty() }?.let { android.util.Base64.decode(it, android.util.Base64.DEFAULT) }?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull()
        var tx = x0 + 8f
        logo?.let { val k = minOf(26f / it.width, 26f / it.height); c.drawBitmap(it, null, android.graphics.RectF(x0 + 6, y0 + 4, x0 + 6 + it.width * k, y0 + 4 + it.height * k), android.graphics.Paint().apply { isFilterBitmap = true }); tx = x0 + 10 + it.width * k }
        c.drawText(school.take(34), tx, y0 + 15f, android.graphics.Paint(white).apply { textSize = 9.5f })
        c.drawText("STUDENT IDENTITY CARD", tx, y0 + 27f, android.graphics.Paint(white).apply { textSize = 6.5f; typeface = android.graphics.Typeface.DEFAULT })
        // Photo box with initials
        val pr = android.graphics.RectF(x0 + 8, y0 + 42, x0 + 62, y0 + 108)
        c.drawRoundRect(pr, 6f, 6f, android.graphics.Paint().apply { color = 0xFFE8F4F8.toInt() })
        c.drawText(s.title.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }, pr.left + 12, pr.centerY() + 7, android.graphics.Paint(bold).apply { textSize = 20f; color = 0xFF2C5364.toInt() })
        var y = y0 + 50f
        c.drawText(s.title.take(30), x0 + 70, y, android.graphics.Paint(bold).apply { textSize = 10.5f }); y += 13
        SchoolDocs.idFields.filter { s.extra(it).isNotEmpty() }.take(6).forEach { k ->
            val label = when (k) { "Standard / year" -> "Class"; "Father's phone", "Mother's phone" -> "Parent ph."; "Transport (bus route)" -> "Bus"; else -> k }
            c.drawText("$label: " + s.extra(k).take(26), x0 + 70, y, android.graphics.Paint(body).apply { textSize = 7.2f }); y += 10 }
        runCatching { com.journeyapps.barcodescanner.BarcodeEncoder().encodeBitmap("iteam://item/biz/${s.id}", com.google.zxing.BarcodeFormat.QR_CODE, 160, 160) }.getOrNull()?.let {
            c.drawBitmap(it, null, android.graphics.RectF(x0 + cw - 50, y0 + ch - 50, x0 + cw - 6, y0 + ch - 6), null) }
        c.drawText(app.sync.attCompany(s.extra("company"))?.optJSONObject("school")?.optString("year").orEmpty().let { if (it.isEmpty()) "" else "Year $it" }, x0 + 8, y0 + ch - 10, android.graphics.Paint(body).apply { textSize = 7f })
        // Back
        val bx = x0 + cw + 24
        card(bx)
        val sc = SchoolSetup.of(company)
        var by = y0 + 22f
        c.drawText(school.take(36), bx + 10, by, android.graphics.Paint(bold).apply { textSize = 9.5f }); by += 13
        listOf(sc?.optString("address").orEmpty(), sc?.optString("phone").orEmpty().let { if (it.isEmpty()) "" else "Office: $it" }, sc?.optString("principal").orEmpty().let { if (it.isEmpty()) "" else "Principal: $it" })
            .filter { it.isNotEmpty() }.forEach { line -> line.chunked(46).take(3).forEach { c.drawText(it, bx + 10, by, android.graphics.Paint(body).apply { textSize = 7.2f }); by += 10 } }
        by += 6
        listOf("Emergency: " + s.extra("Emergency contact name") + " " + s.extra("Emergency contact phone"), "Address: " + s.extra("Address"))
            .filter { !it.trim().endsWith(":") }.forEach { line -> line.chunked(48).take(2).forEach { c.drawText(it, bx + 10, by, android.graphics.Paint(body).apply { textSize = 7.2f }); by += 10 } }
        c.drawText("If found, please return to the school.", bx + 10, y0 + ch - 24, android.graphics.Paint(body).apply { textSize = 7f })
        c.drawLine(bx + cw - 90, y0 + ch - 16, bx + cw - 10, y0 + ch - 16, android.graphics.Paint().apply { color = 0xFF999999.toInt() })
        c.drawText("Principal", bx + cw - 70, y0 + ch - 7, android.graphics.Paint(body).apply { textSize = 7f })
        c.drawText("Print at 100% and cut along the edges. Front (left) and back (right).", x0, y0 + ch + 24, android.graphics.Paint(body).apply { textSize = 8f; color = 0xFF888888.toInt() })
        doc.finishPage(page)
        val dir = java.io.File(ctx.cacheDir, "open").apply { mkdirs() }
        val f = java.io.File(dir, "ID card ${s.title.replace(Regex("[^A-Za-z0-9 ._-]"), "")}.pdf")
        f.outputStream().use { doc.writeTo(it) }; doc.close()
        InAppShare.offer(f, "application/pdf", "ID card — ${s.title}")
    }
}
