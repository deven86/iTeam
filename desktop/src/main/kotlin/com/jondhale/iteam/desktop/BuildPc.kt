package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

// Construction (Build) on the PC — the same companies, projects and records as the phones (BuildSpec.kt, shared):
// buildings, units, sales with demands and payments, people, materials and stock, machines, tests, approvals,
// inspections, disputes, site reports, land, requirements. Every kind uses its own fields from the spec.

private val projectKinds = listOf("building", "unit", "sale", "demand", "payment", "party", "material", "move", "equipment", "log", "asset", "test", "approval",
    "inspection", "dispute", "progress", "land", "req")
/** Which kind a record hangs under (picked in the form). */
private val parentOf = mapOf("unit" to "building", "sale" to "unit", "demand" to "sale", "payment" to "sale", "move" to "material", "log" to "equipment")
private fun bf(r: Rec, k: String) = r.d.optJSONObject("f")?.optString(k).orEmpty()
private fun fmtField(f: F, v: String): String = when (f.type) {
    BT.date -> BuildData.date(v)?.let { dateText(it) } ?: v
    BT.money -> v.toDoubleOrNull()?.let { inr(it) } ?: v
    BT.percent -> if (v.isEmpty()) v else "$v%"
    else -> v
}

@Composable
fun BuildTab(onBack: () -> Unit) {
    val tick by Engine.tick
    val all = remember(tick) { Engine.store.buildList().filter { !it.deleted } }
    val companies = all.filter { it.bkind == "company" }
    var companyID by remember { mutableStateOf(Engine.store.pref("build.company")) }
    val company = companies.firstOrNull { it.id == companyID } ?: companies.firstOrNull()
    val projects = all.filter { it.bkind == "project" && (company == null || it.companyID == company.id) }
    var projectID by remember { mutableStateOf<String?>(null) }
    var kind by remember { mutableStateOf("building") }
    var editing by remember { mutableStateOf<Pair<String, Rec?>?>(null) }
    var newCompany by remember { mutableStateOf(false) }
    var fsi by remember { mutableStateOf(false) }
    if (fsi) FsiSheet { fsi = false }
    val project = projects.firstOrNull { it.id == projectID }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(320.dp).fillMaxHeight().background(Look.t.list).verticalScroll(rememberScrollState()).padding(18.dp)) {
            SoftBtn("‹ Modules") { onBack() }
            Title("Construction")
            Spacer(Modifier.height(8.dp))
            if (companies.isEmpty()) Text("No construction company yet.", color = Look.soft, fontSize = 13.sp)
            if (companies.isNotEmpty()) Pick("Company", companies.map { it.id to it.btitle }, company?.id ?: "", Modifier.fillMaxWidth().padding(bottom = 10.dp)) { companyID = it; Engine.store.setPref("build.company", it); projectID = null }
            Row { SoftBtn("+ Company") { newCompany = true }; Spacer(Modifier.width(6.dp)); if (company != null) Btn("+ Project") { editing = "project" to null } }
            Spacer(Modifier.height(6.dp)); SoftBtn("🧮 FSI calculator") { fsi = true }
            Spacer(Modifier.height(12.dp)); CardTitle("Projects (${projects.size})")
            projects.forEach { p ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(if (p.id == projectID) Look.accTint else Look.t.card).androidxClick { projectID = p.id }.padding(10.dp)) {
                    Text(p.btitle, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(listOf(bf(p, "type"), bf(p, "city"), p.status).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp)
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(22.dp)) {
            if (project == null) {
                Text(if (company == null) "Create a company, then a project." else "Pick a project on the left.", color = Look.soft)
                if (company != null) { Spacer(Modifier.height(12.dp)); BuildSummary(all.filter { it.companyID == company.id }) }
            } else {
                val inP = all.filter { it.projectID == project.id }
                val photo = remember(bf(project, "photo")) { bf(project, "photo").takeIf { it.isNotEmpty() }?.let { PcLogo.decode(it) } }
                photo?.let { androidx.compose.foundation.Image(it, "Project photo", Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(22.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    Spacer(Modifier.height(10.dp)) }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(Color(0xFF283C86), Color(0xFF45A247)))).padding(20.dp)) {
                    Row { Column(Modifier.weight(1f)) { Text(project.btitle, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(listOf(bf(project, "type"), bf(project, "address"), bf(project, "rera").let { if (it.isEmpty()) "" else "RERA $it" }).filter { it.isNotEmpty() }.joinToString(" · "), color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp) }
                        Text("Edit", Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f)).androidxClick { editing = "project" to project }.padding(12.dp, 6.dp), color = Color.White, fontSize = 12.sp) }
                    Text("Status: ${project.status}", Modifier.padding(top = 6.dp), color = Color.White, fontSize = 13.sp)
                }
                Spacer(Modifier.height(12.dp)); BuildSummary(inP)
                Spacer(Modifier.height(12.dp))
                Choice(projectKinds.map { k -> k to (BuildKinds.of(k).plural + " · " + inP.count { it.bkind == k }) }, kind) { kind = it }
                Spacer(Modifier.height(8.dp))
                val bk = BuildKinds.of(kind)
                Row(verticalAlignment = Alignment.CenterVertically) { CardTitle(bk.plural); Spacer(Modifier.weight(1f))
                    SoftBtn("PDF") { buildPdf(project, bk, inP.filter { it.bkind == kind }) }; Spacer(Modifier.width(6.dp)); Btn("+ " + bk.label) { editing = kind to null } }
                val rows = inP.filter { it.bkind == kind }.sortedByDescending { it.created }
                if (rows.isEmpty()) Text("No ${bk.plural.lowercase()} yet.", color = Look.soft, fontSize = 13.sp)
                rows.forEach { r ->
                    val parent = r.s("parentID").takeIf { it.isNotEmpty() }?.let { id -> all.firstOrNull { it.id == id } }
                    val shown = bk.fields.filter { it.type != BT.long }.mapNotNull { f -> bf(r, f.key).takeIf { it.isNotEmpty() }?.let { f to it } }.drop(1).take(5)
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).androidxClick { editing = kind to r }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.btitle.ifEmpty { bk.label }, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text((listOfNotNull(parent?.let { BuildKinds.of(it.bkind).label + " " + it.btitle }) + shown.map { (f, v) -> f.label.substringBefore(" (") + ": " + fmtField(f, v) }).joinToString(" · "),
                                color = Look.soft, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            // 20 Dec 2026: stock on hand, like the phones (receipts in, issues and transfers out).
                            if (r.bkind == "material") Text(buildStockLine(r), color = Look.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (r.bkind == "material" && buildNeedsReorder(r)) { Pill("Reorder", Look.orangeText); Spacer(Modifier.width(6.dp)) }
                        if (r.status.isNotEmpty()) Pill(r.status, Look.accText)
                    }
                }
            }
        }
    }
    if (newCompany) BuildForm(BuildKinds.company, null, "", "", all) { newCompany = false }
    editing?.let { (k, r) -> BuildForm(BuildKinds.of(k), r, company?.id ?: "", project?.id ?: "", all) { editing = null } }
}

@Composable
private fun BuildSummary(rs: List<Rec>) {
    fun money(kind: String, key: String, st: String? = null) = rs.filter { it.bkind == kind && (st == null || it.status == st) }.sumOf { bf(it, key).toDoubleOrNull() ?: 0.0 }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("Units", "${rs.count { it.bkind == "unit" }}", Look.accText, Modifier.weight(1f), 0)
        StatTile("Sold", "${rs.count { it.bkind == "unit" && it.status !in listOf("Available", "Hold", "Not for sale", "") }}", Look.green, Modifier.weight(1f), 40)
        StatTile("Sales value", inr(money("sale", "value")), Look.blue, Modifier.weight(1f), 80)
        StatTile("Received", inr(money("payment", "amount")), Look.green, Modifier.weight(1f), 120)
        StatTile("Demands due", inr(money("demand", "amount", "Due")), Look.orange, Modifier.weight(1f), 160)
    }
}

@Composable
internal fun BuildForm(bk: BKind, existing: Rec?, company: String, project: String, all: List<Rec>, presetParent: String = "", onClose: () -> Unit) {
    val vals = remember { mutableStateMapOf<String, String>().apply { bk.fields.forEach { f -> put(f.key, existing?.let { r -> bf(r, f.key).let { v -> if (f.type == BT.date) BuildData.date(v)?.let { SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date(it)) } ?: "" else v } } ?: "") } } }
    var status by remember { mutableStateOf(existing?.status ?: bk.statuses.firstOrNull() ?: "") }
    val pk = parentOf[bk.id]
    var parent by remember { mutableStateOf(existing?.s("parentID") ?: presetParent) }
    var err by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var photo by remember { mutableStateOf(existing?.let { bf(it, "photo") } ?: "") }
    Sheet((if (existing == null) "New " else "Edit ") + bk.label.lowercase(), onClose, 720) {
        if (bk.id == "project") {
            val img = remember(photo) { photo.takeIf { it.isNotEmpty() }?.let { PcLogo.decode(it) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                img?.let { androidx.compose.foundation.Image(it, "Project photo", Modifier.size(160.dp, 100.dp).clip(RoundedCornerShape(12.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop); Spacer(Modifier.width(12.dp)) }
                SoftBtn(if (img == null) "Add a project photo…" else "Change photo…") {
                    val f = Files.pick("Project photo").firstOrNull() ?: return@SoftBtn
                    PcPhoto.shrink(f, 900)?.let { photo = it } ?: Toast.show("That file isn't a picture iTeam can read", ok = false) }
                if (img != null) { Spacer(Modifier.width(6.dp)); SoftBtn("Remove", color = Look.redText) { photo = "" } }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (pk != null) { Text(BuildKinds.of(pk).label + " it belongs to", color = Look.soft, fontSize = 12.sp)
            Column(Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState())) { Choice(all.filter { it.bkind == pk && it.projectID == project }.map { it.id to it.btitle.ifEmpty { "(no name)" } }, parent) { parent = it } } }
        if (bk.statuses.isNotEmpty()) { Text("Status", color = Look.soft, fontSize = 12.sp); Choice(bk.statuses.map { it to it }, status) { status = it } }
        var section = ""
        bk.fields.forEach { f ->
            if (f.section.isNotEmpty() && f.section != section) { section = f.section; Text(section, Modifier.padding(top = 10.dp), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            Text(f.label + if (f.type == BT.date) " (dd-mm-yyyy)" else "", Modifier.padding(top = 4.dp), color = Look.soft, fontSize = 12.sp)
            if (f.type == BT.choice) Choice(f.options.map { it to it }, vals[f.key] ?: "") { vals[f.key] = it }
            else Field(vals[f.key] ?: "", { v -> vals[f.key] = if (f.type in listOf(BT.money, BT.number, BT.percent, BT.area)) v.filter { c -> c.isDigit() || c == '.' } else v },
                if (f.type == BT.date) f.label + " (dd-mm-yyyy)" else f.label, Modifier.fillMaxWidth(),
                singleLine = f.type != BT.long, minHeight = if (f.type == BT.long) 60 else 40)
        }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar {
            if (existing != null && bk.id != "company") { if (!confirm) SoftBtn("Delete", color = Look.redText) { confirm = true } else Btn("Yes, delete", color = Look.red) { bg { Engine.sync.bDelete(existing) }; onClose() } }
            SoftBtn("Cancel") { onClose() }
            Btn("Save", enabled = pk == null || parent.isNotEmpty() || existing != null) {
                val f = mutableMapOf<String, String>()
                for (fd in bk.fields) { val v = (vals[fd.key] ?: "").trim()
                    f[fd.key] = if (fd.type == BT.date && v.isNotEmpty()) (parseDay(v)?.let { BuildData.dateString(it + 10 * 3_600_000L) } ?: run { err = "Write dates like 25-12-2026."; return@Btn }) else v }
                if (bk.id == "project") f["photo"] = photo
                bg {
                    when {
                        bk.id == "company" && existing == null -> Engine.sync.bCreateCompany(f)
                        bk.id == "project" && existing == null -> Engine.sync.bCreateProject(company, f, emptyList(), emptyList())
                        bk.id == "project" -> Engine.sync.bSaveProject(existing!!, f, existing.team, existing.admins, status)
                        else -> { val d = (existing?.d?.let { JSONObject(it.toString()) } ?: BuildData.new()).put("f", JSONObject(f.filterValues { it.isNotEmpty() }))
                            Engine.sync.bSave(bk.id, existing, existing?.companyID ?: company, existing?.projectID ?: project, parent, status, d) }
                    }
                }
                Toast.show("Saved"); onClose()
            }
        }
    }
}

private fun buildPdf(project: Rec, bk: BKind, rows: List<Rec>) {
    val cols = bk.fields.filter { it.type != BT.long }.take(7)
    val t = PdfTable(bk.plural, cols.map { it.label.substringBefore(" (") } + "Status", rows.map { r -> cols.map { fmtField(it, bf(r, it.key)) } + r.status },
        cols.map { 1.4f } + 1f, size = 8f, centre = false)
    bg { val f = PdfMaker.make("Construction", project.btitle + " — " + bk.plural, emptyList(), color = java.awt.Color(0x28, 0x3C, 0x86), tables = listOf(t), landscape = true,
            summary = listOf(bk.plural to "${rows.size}")); Toast.show("PDF saved: ${f.name}") }
}
