@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject

// Schools & institutes on the PC (19 Dec 2026): set up a school (new, or an existing company turned into one) with its
// classes, fees per class, class teacher and roster; the student page looks like a student portal.

// ───────────────────────── Institutes list ─────────────────────────

@Composable
fun InstitutesSheet(onClose: () -> Unit) {
    val tick by Engine.tick
    val list = remember(tick) { Engine.sync.schoolInstitutes() }
    val others = remember(tick) { Engine.store.attList().filter { it.ak == "company" && !it.deleted && SchoolSetup.of(it.d) == null && Engine.sync.schoolIsAdmin(it.id) } }
    val students = remember(tick) { Engine.store.bizList("admissions").filter { !it.deleted && it.parentID.isEmpty() } }
    var edit by remember { mutableStateOf<Pair<Rec?, String>?>(null) }   // (company or null for new, name)
    Sheet("Schools & institutes", onClose, 760) {
        Text("A school, college or institute has its classes (standard / year and division), fees for each class, a class teacher and the class roster. " +
            "Students admitted to a class get its fees, and the class teacher fills their details.", color = Look.soft, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        if (list.isEmpty()) Text("No school or institute yet.", color = Look.soft)
        list.forEach { (c, s) -> val cls = SchoolSetup.classes(s); val st = students.filter { it.extra("company") == c.id }
            GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Color(0xFF00B4DB), Color(0xFF0083B0)))), contentAlignment = Alignment.Center) {
                    Text("🏫", fontSize = 22.sp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.d.optString("name"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(listOf(s.optString("type"), s.optString("board"), s.optString("university"), s.optString("year")).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp)
                    Text("${cls.size} classes · ${st.count { it.status in listOf("Admitted", "Studying") }} students · ${st.count { it.status == "Enquiry" }} enquiries · fees set for ${cls.count { SchoolSetup.total(it) > 0 }} classes",
                        color = Look.ink, fontSize = 12.sp) }
                if (Engine.sync.schoolIsAdmin(c.id)) Btn("Set up") { edit = c to c.d.optString("name") }
            } } }
        Spacer(Modifier.height(10.dp))
        ButtonBar {
            if (others.isNotEmpty()) Text("Turn a company into a school:", color = Look.soft, fontSize = 12.sp)
            others.take(6).forEach { c -> SoftBtn("🏫 " + c.d.optString("name")) { edit = c to c.d.optString("name") } }
            Btn("New school / institute") { edit = null to "" }
        }
    }
    edit?.let { (c, n) -> SchoolSetupSheet(c, n) { edit = null } }
}

// ───────────────────────── Set-up ─────────────────────────

@Composable
fun SchoolSetupSheet(company: Rec?, name0: String, onClose: () -> Unit) {
    val s0 = remember { SchoolSetup.of(company?.d)?.let { JSONObject(it.toString()) } ?: SchoolSetup.newSchool(School.types.first()) }
    var name by remember { mutableStateOf(name0) }
    val vals = remember { mutableStateMapOf<String, String>().apply { listOf("type", "board", "university", "examBody", "affiliation", "address", "principal", "phone", "year").forEach { put(it, s0.optString(it)) } } }
    val classes = remember { mutableStateListOf<JSONObject>().apply { addAll(SchoolSetup.classes(s0).map { JSONObject(it.toString()) }) } }
    var tFields by remember { mutableStateOf(SchoolSetup.teacherFields(s0).toSet()) }
    var stuFields by remember { mutableStateOf(SchoolDocs.studentFields(s0).joinToString("\n")) }
    var feeFields by remember { mutableStateOf(SchoolDocs.feeFields(s0).joinToString("\n")) }
    var tick by remember { mutableIntStateOf(0) }
    var pickTeacherFor by remember { mutableStateOf<JSONObject?>(null) }
    var newDiv by remember { mutableStateOf("A") }
    var err by remember { mutableStateOf("") }
    val type = vals["type"] ?: ""
    Sheet(if (company == null) "New school / institute" else "Set up — " + name0, onClose, 820) {
        FormSection("1 · The institute") {
            if (company == null) Field(name, { name = it }, "e.g. Vaishalitai Jondhale English School", Modifier.fillMaxWidth().padding(bottom = 14.dp), label = "Name *")
            Pick("Type", School.types.map { it to it }, type, Modifier.width(480.dp).padding(bottom = 14.dp)) { vals["type"] = it }
            val labels = listOf("board" to "Board (SSC, CBSE, ICSE, IB…)", "university" to "University (if college)", "examBody" to "Examining body", "affiliation" to "Affiliation / UDISE no.",
                "principal" to "Principal / head", "phone" to "Office phone", "year" to "Academic year (2026-27)", "address" to "Address")
            FieldGrid(labels.map { it.second }, 2, { l -> vals[labels.first { it.second == l }.first] ?: "" }) { l, v -> vals[labels.first { it.second == l }.first] = v }
        }
        FormSection("2 · Classes / years", "Add each standard or year with its division. Set its fees once — every student admitted to it gets them.") {
            Row(verticalAlignment = Alignment.Bottom) { Field(newDiv, { newDiv = it }, "A", Modifier.width(140.dp), label = "Division") }
            Spacer(Modifier.height(12.dp))
            Text("Tap a class to add it", color = Look.soft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
            Choice(School.grades(type).map { it to "+ $it" }, "") { g -> classes.add(SchoolSetup.newClass(g, newDiv.trim())); tick++ }
            Spacer(Modifier.height(10.dp))
            if (classes.isEmpty()) Text("No classes yet.", color = Look.soft, fontSize = 14.sp)
            if (tick >= 0) classes.toList().forEachIndexed { i, c -> ClassEditor(c, onTeacher = { pickTeacherFor = c }, onRemove = { classes.removeAt(i); tick++ }) { tick++ } }
        }
        FormSection("3 · Your own fields", "When rules change or you need something new, add it here — it appears on every student or fee form. One per line.") {
            Row { Field(stuFields, { stuFields = it }, "Aadhaar no.\nHouse", Modifier.weight(1f), singleLine = false, minHeight = 100, label = "Extra student details")
                Spacer(Modifier.width(16.dp))
                Field(feeFields, { feeFields = it }, "Receipt book no.\nConcession", Modifier.weight(1f), singleLine = false, minHeight = 100, label = "Extra fee details") }
        }
        FormSection("4 · What a class teacher can fill", "The owner and admins fill everything. A class teacher fills only these (and adds attendance, homework, marks, notes and notices).") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { (School.extras + SchoolDocs.lines(stuFields)).forEach { x ->
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(x in tFields, { tFields = if (it) tFields + x else tFields - x }); Text(x, color = Look.ink, fontSize = 14.sp) } } }
        }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn(if (company == null) "Create" else "Save set-up", enabled = company != null || name.isNotBlank()) {
                val s = JSONObject(s0.toString()); vals.forEach { (k, v) -> s.put(k, v.trim()) }
                s.put("teacherFields", JSONArray((School.extras + SchoolDocs.lines(stuFields)).filter { it in tFields }))
                s.put("studentFields", JSONArray(SchoolDocs.lines(stuFields))); s.put("feeFields", JSONArray(SchoolDocs.lines(feeFields))); s.put("classes", JSONArray(classes.map { JSONObject(it.toString()) }))
                val n = name.trim()
                bg { if (company == null) Engine.sync.schoolCreate(n, s) else Engine.sync.schoolSaveSetup(company, s) }
                Toast.show(if (company == null) "School created" else "Set-up saved"); onClose() } }
    }
    pickTeacherFor?.let { c -> ContactPicker("Class teacher for " + SchoolSetup.label(c), multi = false, { pickTeacherFor = null }) { ids ->
        val u = ids.firstOrNull() ?: ""; c.put("teacherID", u).put("teacherName", if (u.isEmpty()) "" else Engine.store.name(u)); pickTeacherFor = null; tick++ } }
}

@Composable
private fun ClassEditor(c: JSONObject, onTeacher: () -> Unit, onRemove: () -> Unit, changed: () -> Unit) {
    var open by remember(c.optString("id")) { mutableStateOf(SchoolSetup.fees(c).isEmpty()) }
    var head by remember { mutableStateOf(School.feeHeads[1]) }; var amt by remember { mutableStateOf("") }; var due by remember { mutableStateOf("") }
    // 19 Dec 2026 fix: the boxes showed the class's saved text, which Compose doesn't watch, so typing never appeared.
    // Each box now keeps its own text and writes it into the class as you type.
    var div by remember(c) { mutableStateOf(c.optString("div")) }
    var room by remember(c) { mutableStateOf(c.optString("room")) }
    var seats by remember(c) { mutableStateOf(c.optString("capacity")) }
    var subjects by remember(c) { mutableStateOf(c.optString("subjects")) }
    var roster by remember(c) { mutableStateOf(c.optString("roster")) }
    Column(Modifier.padding(vertical = 6.dp).fillMaxWidth().enter(0).clip(RoundedCornerShape(18.dp)).background(Look.t.card).border(1.dp, Look.t.cardLine, RoundedCornerShape(18.dp)).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Look.accTint), contentAlignment = Alignment.Center) { Text(c.optString("name").take(4), color = Look.accText, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(SchoolSetup.label(c), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Class teacher: " + c.optString("teacherName").ifEmpty { "not set" } + "   ·   Fees " + inr(SchoolSetup.total(c)), color = Look.soft, fontSize = 13.sp) }
            SoftBtn(if (c.optString("teacherID").isEmpty()) "Pick class teacher" else "Change teacher") { onTeacher() }; Spacer(Modifier.width(8.dp))
            Btn(if (open) "Done" else "Fees & details") { open = !open }; Spacer(Modifier.width(8.dp))
            SoftBtn("Remove", color = Look.redText) { onRemove() } }
        androidx.compose.animation.AnimatedVisibility(open) { Column(Modifier.padding(top = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Field(div, { div = it; c.put("div", it); changed() }, "A", Modifier.weight(1f), label = "Division")
                Field(room, { room = it; c.put("room", it); changed() }, "e.g. 204", Modifier.weight(1f), label = "Room")
                Field(seats, { seats = it.filter { ch -> ch.isDigit() }; c.put("capacity", seats); changed() }, "e.g. 40", Modifier.weight(1f), label = "Seats") }
            Field(subjects, { subjects = it; c.put("subjects", it); changed() }, "Maths, Science, English…", Modifier.fillMaxWidth().padding(bottom = 14.dp), label = "Subjects")
            Field(roster, { roster = it; c.put("roster", it); changed() }, "Mon 9:00 Maths (Mrs. Patil)\nMon 9:40 Science…", Modifier.fillMaxWidth().padding(bottom = 18.dp), singleLine = false, minHeight = 100, label = "Class roster / timetable")
            Text("Fees for this class", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Look.ink, modifier = Modifier.padding(bottom = 8.dp))
            if (SchoolSetup.fees(c).isEmpty()) Text("No fees yet — add each fee below.", color = Look.soft, fontSize = 13.sp)
            SchoolSetup.fees(c).forEachIndexed { i, f -> Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Look.accTint.copy(alpha = 0.5f)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(f.optString("head"), color = Look.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(200.dp)); Text(inr(f.optDouble("amount", 0.0)), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.width(140.dp))
                Text(f.optString("due").ifEmpty { "Due on admission" }, color = Look.soft, fontSize = 13.sp, modifier = Modifier.weight(1f))
                SoftBtn("Remove", color = Look.redText) { val a = c.optJSONArray("fees") ?: JSONArray(); a.remove(i); changed() } } }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                Pick("Fee", School.feeHeads.map { it to it }, head, Modifier.weight(1f)) { head = it }
                Field(amt, { amt = it.filter { ch -> ch.isDigit() || ch == '.' } }, "e.g. 36000", Modifier.weight(1f), label = "Amount ₹")
                Field(due, { due = it }, "dd-mm-yyyy (blank = on admission)", Modifier.weight(1.3f), label = "Due date")
                Btn("+ Add fee", Modifier.padding(bottom = 2.dp), enabled = num(amt) > 0 && (due.isBlank() || parseDay(due) != null)) {
                    (c.optJSONArray("fees") ?: JSONArray().also { c.put("fees", it) }).put(JSONObject().put("head", head).put("amount", num(amt)).put("due", due.trim())); amt = ""; due = ""; changed() } }
            Text("Total for the year: " + inr(SchoolSetup.total(c)), color = Look.accText, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp))
        } }
    }
}

// ───────────────────────── Student form: institute & class ─────────────────────────

/** In the student form: pick the institute and class (shows the institute's details) and whether they're just interested or admitted. */
@Composable
fun StudentPlacement(extras: MutableMap<String, String>, values: MutableMap<BK, String>, isNew: Boolean) {
    val list = remember { Engine.sync.schoolInstitutes() }
    if (list.isEmpty()) { Text("Tip: set up your school in “Schools & institutes” to pick the class here and apply its fees automatically.", color = Look.soft, fontSize = 12.sp); return }
    val comp = extras["company"] ?: ""
    val s = list.firstOrNull { it.first.id == comp }?.second
    val cls = SchoolSetup.classes(s)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Pick("School / institute", list.map { it.first.id to it.first.d.optString("name") }, comp, Modifier.weight(1f)) { id -> extras["company"] = id; extras[SchoolSetup.CLASS_ID] = ""
            list.firstOrNull { it.first.id == id }?.second?.let { sc -> values[BK.subtitle] = sc.optString("type") } }
        Pick("Class", cls.map { it.optString("id") to SchoolSetup.label(it) }, extras[SchoolSetup.CLASS_ID] ?: "", Modifier.weight(1f)) { id -> extras[SchoolSetup.CLASS_ID] = id
            cls.firstOrNull { it.optString("id") == id }?.let { c -> extras["Standard / year"] = c.optString("name"); extras["Division"] = c.optString("div"); extras[SchoolSetup.CLASS_TEACHER] = c.optString("teacherName") } }
    }
    if (s != null) {
        val c = SchoolSetup.cls(s, extras[SchoolSetup.CLASS_ID] ?: "")
        Column(Modifier.padding(vertical = 12.dp).fillMaxWidth().enter(0).clip(RoundedCornerShape(14.dp)).background(Look.t.card).padding(16.dp)) {
            Text(listOf(s.optString("type"), s.optString("board"), s.optString("university")).filter { it.isNotEmpty() }.joinToString("  ·  "), color = Look.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(listOf(s.optString("principal").let { if (it.isEmpty()) "" else "Principal $it" }, s.optString("phone"), s.optString("year")).filter { it.isNotEmpty() }.joinToString("  ·  "), color = Look.soft, fontSize = 13.sp)
            if (cls.isEmpty()) Text("This institute has no classes yet — add them in Schools & institutes.", color = Look.orangeText, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            if (c != null) Text("Class teacher: ${c.optString("teacherName").ifEmpty { "not set" }}   ·   Fees ${inr(SchoolSetup.total(c))}" +
                (if (SchoolSetup.fees(c).isEmpty()) "  (no fees set for this class yet)" else "  (" + SchoolSetup.fees(c).joinToString { it.optString("head") } + ")"), color = Look.accText, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
    if (isNew) { Text("Student is", color = Look.soft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
        Choice(listOf("Enquiry" to "🙋 Interested (enquiry — also in Sales)", "Admitted" to "🎓 Admitted (fees & class teacher applied)"), values[BK.status] ?: "") { values[BK.status] = it } }
    Spacer(Modifier.height(4.dp))
}

// ───────────────────────── Student portal ─────────────────────────

private val portalTabs = listOf("overview" to "Overview", "fees" to "Fees", "attendance" to "Attendance", "academics" to "Academics", "homework" to "Homework",
    "notes" to "Notes & notices", "admission" to "Admission", "family" to "Family")
private val tabKinds = mapOf("fees" to listOf("fee", "payment"), "attendance" to listOf("attendance"), "academics" to listOf("marks", "result", "kt", "test"),
    "homework" to listOf("homework"), "notes" to listOf("teachernote", "notice", "meeting", "grievance", "feedback"), "admission" to listOf("followup", "document"))

@Composable
fun StudentPortal(sp: BizSpec, s: Rec, kids: List<Rec>, onEdit: () -> Unit, onClose: () -> Unit, onDelete: () -> Unit, add: (String) -> Unit, editKid: (Rec) -> Unit) {
    val me = Engine.store.me
    val all = Engine.sync.schoolCanEditAll(s)
    val owner = s.owner == me
    var tab by remember(s.id) { mutableStateOf("overview") }
    var linkFamily by remember(s.id) { mutableStateOf(false) }
    var lcOpen by remember(s.id) { mutableStateOf(false) }
    if (lcOpen) LeavingCertificateSheet(s) { lcOpen = false }
    val company = Engine.sync.attCompany(s.extra("company"))
    val school = SchoolSetup.of(company); val cls = SchoolSetup.cls(school, s.extra(SchoolSetup.CLASS_ID))
    val att = kids.filter { it.kind == "attendance" }; val present = att.count { it.status in listOf("Present", "Late") }
    val pct = if (att.isEmpty()) -1 else present * 100 / att.size
    val fees = kids.filter { it.kind == "fee" }; val pays = kids.filter { it.kind == "payment" }
    val due = fees.filter { it.status == "Due" }.sumOf { it.amount }
    val hw = kids.count { it.kind == "homework" && it.status in listOf("Assigned", "Submitted") }
    val lastResult = kids.filter { it.kind == "result" }.maxByOrNull { it.date ?: it.created }
    val visible = kids.filter { !(it.kind == "teachernote" && it.s("subtitle") == School.STAFF_ONLY && s.subjectID == me && !owner) }
    val teacherKinds = setOf("attendance", "homework", "marks", "teachernote", "notice", "meeting", "test", "document", "followup")
    fun canAdd(k: BizKind) = all || (k.id in teacherKinds && s.subjectID != me) || k.clientCanAdd
    // Header — like a student ID card.
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFF0F2027), Color(0xFF2C5364), Color(0xFF00B4DB)))).padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(78.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape), contentAlignment = Alignment.Center) {
                Text(s.title.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(listOf(s.extra("Standard / year"), s.extra("Division").let { if (it.isEmpty()) "" else "Div $it" }, s.extra("Branch / stream"), s.extra("Roll no.").let { if (it.isEmpty()) "" else "Roll $it" })
                    .filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { s.s("subtitle") }, color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp)
                Text(listOf(company?.optString("name") ?: "", s.extra("GR no.").let { if (it.isEmpty()) "" else "GR $it" }, s.extra("Academic year")).filter { it.isNotEmpty() }.joinToString(" · "),
                    color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                Row(Modifier.padding(top = 8.dp)) {
                    PortalPill(when (s.status) { "Enquiry" -> "Interested"; else -> s.status }); Spacer(Modifier.width(6.dp))
                    s.extra(SchoolSetup.CLASS_TEACHER).takeIf { it.isNotEmpty() }?.let { PortalPill("👩‍🏫 $it"); Spacer(Modifier.width(6.dp)) }
                    if (s.extra("Special notes (medical, allergy)").isNotEmpty()) PortalPill("⚕ " + s.extra("Special notes (medical, allergy)").take(40))
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Row { if (all || (s.subjectID != me && me !in SchoolSetup.family(s))) { PortalBtn("Edit") { onEdit() }; Spacer(Modifier.width(6.dp)) }
                    if (owner) { PortalBtn("Delete") { onDelete() }; Spacer(Modifier.width(6.dp)) }; PortalBtn("Close") { onClose() } }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("Attendance", if (pct < 0) "—" else "$pct%", if (pct in 0..74) Look.red else Look.green, Modifier.weight(1f), 0) { tab = "attendance" }
        StatTile("Fees due", inr(due), if (due > 0) Look.orange else Look.green, Modifier.weight(1f), 50) { tab = "fees" }
        StatTile("Homework open", "$hw", Look.blue, Modifier.weight(1f), 100) { tab = "homework" }
        StatTile("Last result", lastResult?.status ?: "—", Look.accText, Modifier.weight(1f), 150) { tab = "academics" }
    }
    Spacer(Modifier.height(10.dp))
    Choice(portalTabs, tab) { tab = it }
    Spacer(Modifier.height(10.dp))
    when (tab) {
        "overview" -> {
            if (all && s.status in listOf("Enquiry", "Registered", "Applied", "Selected", "Waitlisted", "Documents pending", "Test / interview")) GlassCard(Modifier.fillMaxWidth()) { Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (cls == null) "Pick the institute and class (Edit), then admit — the class fees and class teacher are applied." else "Admit to ${SchoolSetup.label(cls)}: ${SchoolSetup.fees(cls).size} fees (${inr(SchoolSetup.total(cls))}) and class teacher ${cls.optString("teacherName").ifEmpty { "—" }} are applied.",
                    Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                if (s.status == "Enquiry") { SoftBtn("Register") { bg { Engine.sync.saveBiz(JSONObject(s.p.toString()).put("status", "Registered"), s.conv) } }; Spacer(Modifier.width(6.dp)) }
                Btn("Admit", color = Look.green) { bg { Engine.sync.saveBiz(JSONObject(s.p.toString()).put("status", "Admitted"), s.conv) }; Toast.show("Admitted — fees applied") } } }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PortalCard("Student", Modifier.weight(1f), listOf("Date of birth", "Gender", "Blood group", "Govt ID (APAAR / PEN / Saral)", "Category", "Address", "Transport (bus route)", "Previous school / college", "Marks / %").map { it to s.extra(it) } + ("Phone" to s.s("phone")))
                PortalCard("Class & institute", Modifier.weight(1f), listOf("Institute" to (company?.optString("name") ?: ""), "Type" to s.s("subtitle"), "Standard / year" to s.extra("Standard / year"), "Division" to s.extra("Division"),
                    "Class teacher" to s.extra(SchoolSetup.CLASS_TEACHER), "Room" to (cls?.optString("room") ?: ""), "Subjects" to (cls?.optString("subjects") ?: ""), "Board / university" to s.extra("Board / university"),
                    "Affiliated to" to s.extra("Affiliated to"), "Examining body" to s.extra("Examining body")))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PortalCard("Parents", Modifier.weight(1f), listOf("Father" to listOf(s.extra("Father's name"), s.extra("Father's phone")).filter { it.isNotEmpty() }.joinToString(" · "),
                    "Mother" to listOf(s.extra("Mother's name"), s.extra("Mother's phone")).filter { it.isNotEmpty() }.joinToString(" · "), "Guardian" to s.extra("Parent / guardian"),
                    "Email" to s.extra("Parent email"), "Occupation" to s.extra("Parent occupation"), "On iTeam" to SchoolSetup.familyNames(Engine.store, s)))
                PortalCard("Emergency & notes", Modifier.weight(1f), listOf("Contact" to s.extra("Emergency contact name"), "Relation" to s.extra("Emergency relation"), "Phone" to s.extra("Emergency contact phone"),
                    "Medical / allergy" to s.extra("Special notes (medical, allergy)"), "Notes" to s.s("notes")))
            }
            cls?.optString("roster")?.takeIf { it.isNotBlank() }?.let { r -> Spacer(Modifier.height(10.dp)); GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                CardTitle("Class roster — " + SchoolSetup.label(cls)); Text(r, color = Look.ink, fontSize = 13.sp) } } }
            ButtonBar { SoftBtn("Mark sheet (PDF)") { markSheetPdf(s, kids) }; SoftBtn("Fee statement (PDF)") { feeStatementPdf(s, kids) }
                SoftBtn("🪪 ID card") { idCardPng(s) }
                if (all) SoftBtn("📜 Leaving certificate" + s.extra(SchoolDocs.LC_NO).let { if (it.isEmpty()) "" else " $it" }) { lcOpen = true }
                if (s.conv.isNotEmpty()) SoftBtn("💬 Class chat") { Nav.openChat(s.conv) }
                if (s.subjectID.isNotEmpty() && s.subjectID != me) SoftBtn("💬 Parent chat") { Nav.openChat(Engine.sync.directID(me, s.subjectID)) }
                if (all) SoftBtn("🎓 Result / promote") { add("result") } }
        }
        "family" -> GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
            CardTitle("Parents, guardians & the student on iTeam")
            Text("They see this student's page — attendance, homework, marks, fees and notices — never staff-only notes. The main contact can also answer homework and send documents.", color = Look.soft, fontSize = 12.sp)
            if (s.subjectID.isNotEmpty()) Text("Main contact: " + Engine.store.name(s.subjectID), color = Look.ink, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            s.extra(SchoolSetup.FAMILY).split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { u -> Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Engine.store.name(u), color = Look.ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (all) SoftBtn("Remove", color = Look.redText) { val x = JSONObject(s.p.toString()); val e = x.optJSONObject("extra") ?: JSONObject()
                    e.put(SchoolSetup.FAMILY, s.extra(SchoolSetup.FAMILY).split(",").map { it.trim() }.filter { it.isNotEmpty() && it != u }.joinToString(",")); x.put("extra", e); bg { Engine.sync.saveBiz(x, s.conv) } } } }
            if (all) ButtonBar { Btn("Add parent / guardian / student") { linkFamily = true } }
        } }
        else -> {
            val ks = tabKinds[tab].orEmpty().mapNotNull { sp.kind(it) }
            if (tab == "fees") GlassCard(Modifier.fillMaxWidth()) { Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Total ${inr(fees.sumOf { it.amount })} · paid ${inr(pays.sumOf { it.amount })} · due ${inr(due)}. Payments go into ${company?.optString("name") ?: "your"} Finance as fees received.", Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                SoftBtn("Fee statement (PDF)") { feeStatementPdf(s, kids) } } }
            if (tab == "fees") FeeReceiptsCard(pays)
            if (tab == "attendance" && att.isNotEmpty()) GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                Text("Present ${att.count { it.status == "Present" }} · Late ${att.count { it.status == "Late" }} · Absent ${att.count { it.status == "Absent" }} · Leave ${att.count { it.status == "Leave" }}", color = Look.ink, fontSize = 13.sp)
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    att.sortedBy { it.date ?: it.created }.takeLast(60).forEach { a -> Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(when (a.status) {
                        "Present" -> Look.green; "Late" -> Look.orange; "Absent" -> Look.red; else -> Look.blue }.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) {
                        Text((a.date ?: a.created).let { java.text.SimpleDateFormat("d", java.util.Locale.US).format(java.util.Date(it)) }, color = Color.White, fontSize = 9.sp) } } }
            } }
            if (tab == "academics") ButtonBar { SoftBtn("Mark sheet (PDF)") { markSheetPdf(s, kids) } }
            ks.forEach { k -> val list = visible.filter { it.kind == k.id }.sortedByDescending { it.date ?: it.due ?: it.created }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) { CardTitle("${k.plural} (${list.size})"); Spacer(Modifier.weight(1f)); if (canAdd(k)) SoftBtn("+ Add") { add(k.id) } }
                if (list.isEmpty()) Text("None yet.", color = Look.soft, fontSize = 12.sp)
                list.take(if (k.id == "attendance") 30 else 200).forEach { c -> KindRow(k, c) { editKid(c) } }
            }
        }
    }
    if (linkFamily) ContactPicker("Parents, guardians or the student", multi = true, { linkFamily = false }) { ids ->
        val x = JSONObject(s.p.toString()); val e = x.optJSONObject("extra") ?: JSONObject()
        val cur = s.extra(SchoolSetup.FAMILY).split(",").map { it.trim() }.filter { it.isNotEmpty() }
        e.put(SchoolSetup.FAMILY, (cur + ids).distinct().joinToString(",")); x.put("extra", e)
        if (x.optString("subjectID").isEmpty()) ids.firstOrNull()?.let { x.put("subjectID", it) }
        bg { Engine.sync.saveBiz(x, Engine.sync.schoolConv(x, s.conv)) }; Toast.show("Connected — they now see this student's page"); linkFamily = false }
}

@Composable private fun PortalPill(t: String) = Text(t, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f)).padding(10.dp, 4.dp), color = Color.White, fontSize = 12.sp)
@Composable private fun PortalBtn(t: String, onClick: () -> Unit) = Text(t, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f)).androidxClick(onClick).padding(12.dp, 6.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun PortalCard(title: String, modifier: Modifier, rows: List<Pair<String, String>>) {
    GlassCard(modifier) { Column(Modifier.padding(14.dp)) {
        CardTitle(title); Spacer(Modifier.height(6.dp))
        val shown = rows.filter { it.second.isNotBlank() }
        if (shown.isEmpty()) Text("Not filled yet.", color = Look.soft, fontSize = 12.sp)
        shown.forEach { (k, v) -> Row(Modifier.padding(vertical = 2.dp)) { Text(k, Modifier.width(130.dp), color = Look.soft, fontSize = 12.sp); Text(v, color = if (k == "Medical / allergy") Look.redText else Look.ink, fontSize = 13.sp) } }
    } }
}


// ───────────── 19 Dec 2026: fee receipts, leaving certificate, ID card (same rules as the phones) ─────────────

/** Each payment's receipt: issued on its Finance entry (server number, owner original, duplicates, QR). */
@Composable
private fun FeeReceiptsCard(pays: List<Rec>) {
    val tick by Engine.tick
    if (pays.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
        CardTitle("Fee receipts")
        Text("The owner issues the original (its number comes from the iTeam server and is never repeated); everyone else prints a duplicate copy.", color = Look.soft, fontSize = 12.sp)
        pays.filter { !it.deleted && it.amount > 0 }.sortedByDescending { it.date ?: it.created }.forEach { pmt ->
            val fin = remember(tick, pmt.id) { Engine.store.finList().firstOrNull { it.id == "fin_sf_" + pmt.id && !it.deleted } }
            val no = fin?.let { VoucherNo.of(it) }.orEmpty()
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(inr(pmt.amount) + " · " + day(pmt.date ?: pmt.created) + (if (no.isNotEmpty()) " · Receipt $no" else ""), Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                if (fin == null) Text("not in the school's Finance", color = Look.soft, fontSize = 12.sp)
                else SoftBtn(if (no.isNotEmpty()) "Duplicate PDF" else "Issue receipt") { voucherPdf(fin, fin.s("book")) }
            }
        }
    } }
}

@Composable
private fun LeavingCertificateSheet(s: Rec, onClose: () -> Unit) {
    val issued = s.extra(SchoolDocs.LC_NO)
    val owner = Engine.sync.schoolOwner(s) == Engine.store.me
    val vals = remember { mutableStateMapOf<String, String>().apply { SchoolDocs.lcFields.forEach { put(it, s.extra(it)) }
        if (get("Last class attended").isNullOrEmpty()) put("Last class attended", s.extra("Standard / year"))
        if (get("Date of leaving").isNullOrEmpty()) put("Date of leaving", java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).format(java.util.Date())) } }
    var busy by remember { mutableStateOf(false) }
    Sheet("Leaving certificate — " + s.title + if (issued.isNotEmpty()) " · $issued" else "", onClose, 760) {
        Text(if (issued.isNotEmpty()) "Issued on ${s.extra(SchoolDocs.LC_DATE)}. Its number and details can't be changed; this prints a DUPLICATE COPY."
            else if (!owner) "Only the school's owner issues the original leaving certificate." else "The number comes from the iTeam server when you issue it, is never repeated in this school, and can't be changed afterwards. The student becomes “Left / TC issued”.",
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Look.accTint).padding(12.dp), color = Look.ink, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        SchoolDocs.lcFields.chunked(2).forEach { row -> Row { row.forEachIndexed { i, k -> if (i > 0) Spacer(Modifier.width(16.dp))
            Field(vals[k] ?: "", { if (issued.isEmpty()) vals[k] = it }, "", Modifier.weight(1f), label = k) }; if (row.size == 1) { Spacer(Modifier.width(16.dp)); Spacer(Modifier.weight(1f)) } } }
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn(if (busy) "Getting the number…" else if (issued.isNotEmpty()) "Print duplicate copy" else "Issue leaving certificate", enabled = !busy && (issued.isNotEmpty() || owner)) {
                busy = true; val v = vals.toMap()
                bg { val r = runCatching { Engine.sync.issueLC(s, v) }
                    busy = false
                    r.onSuccess { (st, dup) -> lcPdf(st, dup); Engine.tick.intValue++ }.onFailure { Toast.show(it.message ?: "Couldn't issue — try again", ok = false) } }
                if (issued.isNotEmpty()) onClose()
            } }
    }
}

private fun lcPdf(s: Rec, duplicate: Boolean) {
    val company = Engine.sync.attCompany(s.extra("company")); val sc = SchoolSetup.of(company)
    val school = company?.optString("name").orEmpty().ifEmpty { Engine.store.myName }
    val lines = mutableListOf<String>()
    if (duplicate) lines += "*** DUPLICATE COPY ***"
    lines += "LEAVING CERTIFICATE"
    lines += "No. ${s.extra(SchoolDocs.LC_NO)} · Date ${s.extra(SchoolDocs.LC_DATE)}"
    lines += listOf(school, sc?.optString("address").orEmpty(), listOf(sc?.optString("board").orEmpty(), sc?.optString("affiliation").orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")).filter { it.isNotEmpty() }
    lines += ""
    SchoolDocs.lcRows(s, school).forEach { (k, v) -> lines += if (v.isEmpty()) k else "$k: $v" }
    lines += ""; lines += "Class teacher                    Clerk                    Principal / Head"
    val f = PdfMaker.make("Admissions", "Leaving certificate ${s.extra(SchoolDocs.LC_NO)}" + if (duplicate) " (duplicate)" else "", lines, qr = "iteam://item/biz/${s.id}", company = s.extra("company"))
    Toast.show("PDF saved: ${f.name}")
}

/** The student ID card, front and back, as a print-ready picture (85.6 × 54 mm at 300 dpi each side). */
private fun idCardPng(s: Rec) = bg {
    val company = Engine.sync.attCompany(s.extra("company")); val sc = SchoolSetup.of(company)
    val school = company?.optString("name").orEmpty().ifEmpty { Engine.store.myName }
    val cw = 1011; val ch = 638; val gap = 80
    val img = java.awt.image.BufferedImage(cw * 2 + gap * 3, ch + gap * 2, java.awt.image.BufferedImage.TYPE_INT_RGB)
    val g = img.createGraphics()
    g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
    g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    g.color = java.awt.Color.WHITE; g.fillRect(0, 0, img.width, img.height)
    fun card(x: Int) { g.color = java.awt.Color.WHITE; g.fillRoundRect(x, gap, cw, ch, 40, 40); g.color = java.awt.Color(0xBB, 0xBB, 0xBB); g.stroke = java.awt.BasicStroke(3f); g.drawRoundRect(x, gap, cw, ch, 40, 40) }
    fun font(size: Int, bold: Boolean = false) = java.awt.Font("SansSerif", if (bold) java.awt.Font.BOLD else java.awt.Font.PLAIN, size)
    val x0 = gap
    card(x0)
    val clip = g.clip
    g.clip = java.awt.geom.RoundRectangle2D.Float(x0.toFloat(), gap.toFloat(), cw.toFloat(), ch.toFloat(), 40f, 40f)
    g.paint = java.awt.GradientPaint(x0.toFloat(), 0f, java.awt.Color(0x0F, 0x20, 0x27), (x0 + cw).toFloat(), 0f, java.awt.Color(0x00, 0xB4, 0xDB)); g.fillRect(x0, gap, cw, 140)
    g.clip = clip
    var tx = x0 + 30
    runCatching { company?.optString("logo")?.takeIf { it.isNotEmpty() }?.let { javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(java.util.Base64.getMimeDecoder().decode(it))) } }.getOrNull()?.let { lg ->
        val k = minOf(110.0 / lg.width, 110.0 / lg.height); g.drawImage(lg, x0 + 20, gap + 15, (lg.width * k).toInt(), (lg.height * k).toInt(), null); tx = x0 + 40 + (lg.width * k).toInt() }
    g.color = java.awt.Color.WHITE; g.font = font(40, true); g.drawString(school.take(30), tx, gap + 65)
    g.font = font(26); g.drawString("STUDENT IDENTITY CARD", tx, gap + 108)
    g.color = java.awt.Color(0xE8, 0xF4, 0xF8); g.fillRoundRect(x0 + 30, gap + 170, 220, 270, 24, 24)
    g.color = java.awt.Color(0x2C, 0x53, 0x64); g.font = font(84, true)
    g.drawString(s.title.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }, x0 + 70, gap + 340)
    g.color = java.awt.Color(0x11, 0x11, 0x11); g.font = font(44, true); g.drawString(s.title.take(26), x0 + 280, gap + 210)
    g.font = font(28); var y = gap + 260
    SchoolDocs.idFields.filter { s.extra(it).isNotEmpty() }.take(6).forEach { k ->
        val label = when (k) { "Standard / year" -> "Class"; "Father's phone", "Mother's phone" -> "Parent ph."; "Transport (bus route)" -> "Bus"; else -> k }
        g.drawString("$label: " + s.extra(k).take(28), x0 + 280, y); y += 42 }
    runCatching { val m = com.google.zxing.qrcode.QRCodeWriter().encode("iteam://item/biz/${s.id}", com.google.zxing.BarcodeFormat.QR_CODE, 190, 190)
        for (i in 0 until 190) for (j in 0 until 190) if (m.get(i, j)) { g.color = java.awt.Color.BLACK; g.fillRect(x0 + cw - 220 + i, gap + ch - 220 + j, 1, 1) } }
    sc?.optString("year")?.takeIf { it.isNotEmpty() }?.let { g.font = font(24); g.color = java.awt.Color.DARK_GRAY; g.drawString("Year $it", x0 + 30, gap + ch - 40) }
    val bx = x0 + cw + gap
    card(bx)
    g.color = java.awt.Color(0x11, 0x11, 0x11); g.font = font(38, true); g.drawString(school.take(32), bx + 40, gap + 80)
    g.font = font(26); g.color = java.awt.Color(0x33, 0x33, 0x33); var by = gap + 130
    (listOf(sc?.optString("address").orEmpty(), sc?.optString("phone").orEmpty().let { if (it.isEmpty()) "" else "Office: $it" }, sc?.optString("principal").orEmpty().let { if (it.isEmpty()) "" else "Principal: $it" }, "",
        "Emergency: " + listOf(s.extra("Emergency contact name"), s.extra("Emergency contact phone")).filter { it.isNotEmpty() }.joinToString(" "), "Address: " + s.extra("Address")))
        .filter { !it.trim().endsWith(":") }.forEach { line -> line.chunked(56).take(3).forEach { g.drawString(it, bx + 40, by); by += 38 } }
    g.drawString("If found, please return to the school.", bx + 40, gap + ch - 90)
    g.drawLine(bx + cw - 330, gap + ch - 70, bx + cw - 40, gap + ch - 70); g.drawString("Principal", bx + cw - 240, gap + ch - 35)
    g.dispose()
    val f = java.io.File(java.io.File(Pc.dataDir, "Exports").apply { mkdirs() }, "ID card ${s.title.replace(Regex("[^A-Za-z0-9 ._-]"), "")}.png")
    javax.imageio.ImageIO.write(img, "png", f)
    Toast.show("ID card saved: ${f.name} (print at 300 dpi)"); runCatching { java.awt.Desktop.getDesktop().open(f) }
}
