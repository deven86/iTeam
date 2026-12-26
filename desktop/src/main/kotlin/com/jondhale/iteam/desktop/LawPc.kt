package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

// Law (Legal Matters / Law Pro) on the PC — the same records, rules and events as the phones (BizSpec "legal").
// Left: matters, what needs attention, search. Right: the office dashboard (cause list, no-next-date matters, charts)
// or one matter with everything on it.

private val LawInk = Color(0xFF3A3F55)
private fun dmyL(ms: Long) = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date(ms))
private fun Rec.whenMs(): Long? = due ?: date
private fun spec() = BizSpecs.legal
private fun isDone(r: Rec) = spec().kind(r.kind)?.doneStatuses?.contains(r.status) == true
private fun dayDiff(ms: Long) = Math.floorDiv(startOfDay(ms) - startOfDay(System.currentTimeMillis()), 86_400_000L).toInt()
private fun whenWord(ms: Long) = dayDiff(ms).let { d -> when { d < -1 -> "${-d} days ago"; d == -1 -> "Yesterday"; d == 0 -> "Today"; d == 1 -> "Tomorrow"; else -> "in $d days" } }

/** Matters with no next date (A78): no upcoming hearing and the matter is not disposed — they get lost otherwise. */
private fun noNextDate(matters: List<Rec>, kids: List<Rec>): List<Pair<Rec, Rec?>> {
    val now = startOfDay(System.currentTimeMillis())
    return matters.filter { !isDone(it) }.mapNotNull { m ->
        val hs = kids.filter { it.parentID == m.id && it.kind == "hearing" }
        if (hs.any { (it.date ?: 0) >= now && it.status == "Upcoming" }) null
        else m to hs.filter { it.date != null }.maxByOrNull { it.date!! }
    }
}

@Composable
fun LawTab() {
    val tick by Engine.tick
    val me = Engine.store.me
    var pro by remember { mutableStateOf(run { LawPro.load(Engine.store); LawPro.on }) }
    val sp = remember(pro) { spec() }
    val all = remember(tick, pro) { Engine.store.bizList("legal").filter { !it.deleted } }
    var lawAll by remember { mutableStateOf(Engine.store.pref("biz.allCompanies.legal", "1") == "1") }
    var companyID by remember { mutableStateOf(Engine.store.pref("activeCompanyID")) }
    val companies = remember(tick) { runCatching { Engine.sync.crmCompanies() }.getOrDefault(emptyList()) }
    val byCompany = pro && !lawAll
    val here = if (byCompany) all.filter { it.parentID.isEmpty() && it.extra("company") == companyID }.map { it.id }.toSet() else emptySet()
    val mine = all.filter { it.subjectID != me || it.owner == me }.filter { !byCompany || (if (it.parentID.isEmpty()) it.id else it.parentID) in here }
    val shared = all.filter { it.subjectID == me && it.owner != me && it.parentID.isEmpty() }
    val matters = mine.filter { it.kind == "case" }
    val kids = mine.filter { it.parentID.isNotEmpty() }
    var open by remember { mutableStateOf(ShotStart.matter) }
    var query by remember { mutableStateOf("") }
    var stage by remember { mutableStateOf("Active") }
    var newMatter by remember { mutableStateOf(false) }
    var diary by remember { mutableStateOf(ShotStart.sub == "lawdiary") }
    var ledger by remember { mutableStateOf(false) }
    if (ledger) FeeLedgerSheet(matters, kids) { ledger = false }
    val now = System.currentTimeMillis()
    val week = now + 7 * 86_400_000L
    val upcoming = kids.filter { !isDone(it) && (it.whenMs()?.let { w -> w < week } ?: false) && it.kind in listOf("hearing", "deadline", "fee", "approval", "vakalat", "question") }
        .sortedBy { it.whenMs() }
    val due = matters.sumOf { m -> Biz.balance(sp, kids.filter { it.parentID == m.id }) }
    val toRecover = kids.filter { it.kind == "expense" && it.status == "To recover" }.sumOf { it.amount }
    val lost = noNextDate(matters, kids)
    val stages = listOf("Active", "All") + (sp.parent?.statuses ?: emptyList())
    val shown = (matters + shared).filter { m -> when (stage) { "Active" -> !isDone(m); "All" -> true; else -> m.status == stage } }
        .filter { m -> query.isBlank() || listOf(m.title, m.s("subtitle"), m.extra("Case number"), m.extra("CNR number"), m.extra("Court / bench"), m.extra("Petitioner / plaintiff"), m.extra("Respondent / defendant"))
            .any { it.contains(query, true) } }
        .sortedBy { m -> kids.filter { it.parentID == m.id && it.kind == "hearing" && it.status == "Upcoming" }.mapNotNull { it.date }.minOrNull() ?: Long.MAX_VALUE }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(520.dp).fillMaxHeight().background(Look.t.list).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Title(if (pro) "Law Pro" else "Legal Matters", Modifier.weight(1f)); Btn("New matter") { newMatter = true } }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SoftBtn("Cause list") { diary = true; open = null }
                Spacer(Modifier.width(8.dp))
                SoftBtn("Report PDF") { lawReport(matters, kids) }
                Spacer(Modifier.width(8.dp))
                SoftBtn("💰 Fee ledger") { ledger = true }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("Matters", "${matters.count { !isDone(it) }}", Look.accText, Modifier.weight(1f), 0) { stage = "Active" }
                StatTile("Next 7 days", "${upcoming.size}", Look.orange, Modifier.weight(1f), 50) { diary = true; open = null }
                StatTile("No next date", "${lost.size}", Look.red, Modifier.weight(1f), 100) { diary = false; open = null }
                StatTile("Due from clients", inr(due + toRecover), Look.green, Modifier.weight(1f), 150)
            }
            if (pro) {
                Spacer(Modifier.height(10.dp))
                Pick("Company", listOf("*" to "All companies", "" to "Personal") + companies, if (lawAll) "*" else companyID, Modifier.fillMaxWidth()) { id ->
                    if (id == "*") { lawAll = true; Engine.store.setPref("biz.allCompanies.legal", "1") }
                    else { lawAll = false; companyID = id; Engine.store.setPref("activeCompanyID", id); Engine.store.setPref("biz.allCompanies.legal", "0") }
                }
            }
            Spacer(Modifier.height(10.dp))
            Field(query, { query = it }, "Search matter, party, case no., CNR, court", Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Choice(stages.map { it to it }, stage) { stage = it }
            Spacer(Modifier.height(6.dp))
            if (shown.isEmpty()) Column(Modifier.padding(8.dp)) {
                Text(if (matters.isEmpty()) "No matters yet. Click New matter to add the first one — or link a client so they see their own case." else "No matters here.", color = Look.soft, fontSize = 13.sp)
            }
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(shown, key = { it.id }) { m -> MatterRow(m, kids.filter { it.parentID == m.id }, m.id == open) { open = m.id; diary = false } }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val m = open?.let { id -> (matters + shared).firstOrNull { it.id == id } ?: Engine.store.bizRec(id)?.takeIf { !it.deleted } }
            when {
                m != null -> MatterDetail(m, tick) { open = null }
                diary -> CauseList(tick) { id -> open = id; diary = false }
                else -> LawDashboard(matters, kids, upcoming, lost, pro, { pro = it }) { id -> open = id }
            }
        }
    }
    if (newMatter) BizSheet(sp.parent!!, null, null) { id -> newMatter = false; if (id != null) open = id }
}

@Composable
private fun MatterRow(m: Rec, kids: List<Rec>, selected: Boolean, onClick: () -> Unit) {
    val next = kids.filter { it.kind == "hearing" && it.status == "Upcoming" && it.date != null && dayDiff(it.date!!) >= 0 }.minByOrNull { it.date!! }
    val shared = m.owner != Engine.store.me
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (selected) Look.accTint else Look.t.card).androidxClick(onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(m.title.ifEmpty { "(no title)" }, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(LawRead.court(m), m.extra("Case number"), if (m.subjectID.isNotEmpty() && !shared) "🔗 " + Engine.store.name(m.subjectID) else "", if (shared) "Managed by " + Engine.store.name(m.owner) else "")
                .filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (m.status.isNotEmpty()) { Pill(m.status, if (isDone(m)) Look.greenText else Look.accText); Spacer(Modifier.width(6.dp)) }
                if (next != null) Text("Next: " + dateText(next.date!!) + " · " + whenWord(next.date!!), color = if (dayDiff(next.date!!) <= 1) Look.orangeText else Look.soft, fontSize = 12.sp)
                else if (!isDone(m)) Text("⚠ No next date — take action", color = Look.redText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        val bal = Biz.balance(spec(), kids)
        if (bal > 0) Text(inr(bal), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

// ───────────────────────── Dashboard ─────────────────────────

@Composable
private fun LawDashboard(matters: List<Rec>, kids: List<Rec>, upcoming: List<Rec>, lost: List<Pair<Rec, Rec?>>, pro: Boolean, setPro: (Boolean) -> Unit, open: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        GlassCard(Modifier.fillMaxWidth()) { Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("⚖️ Law Pro", fontWeight = FontWeight.Bold, color = Look.ink, fontSize = 15.sp)
                Text(if (pro) "On: full matter sheet (case no., CNR, bench, parties, sections), deadlines & limitation, orders, companies."
                    else "Turn on for the full matter sheet, deadlines & limitation, orders and companies. Same switch as on your phone.", color = Look.soft, fontSize = 12.sp)
            }
            androidx.compose.material3.Switch(pro, { LawPro.set(Engine.store, it); setPro(it); Engine.tick.intValue++ })
        } }
        if (lost.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
                CardTitle("Take action — no next date (${lost.size})")
                Text("These matters have no upcoming hearing. Add the next date (or mark the matter disposed) so no case gets lost.", color = Look.soft, fontSize = 12.sp)
                lost.take(12).forEach { (m, last) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(10.dp)).androidxClick { open(m.id) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("⚠", color = Look.redText, fontSize = 16.sp); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) { Text(m.title, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(last?.let { "Last date " + dateText(it.date!!) + (if (it.status.isNotEmpty()) " · " + it.status else "") } ?: "No hearing recorded yet", color = Look.soft, fontSize = 12.sp) }
                        Text("Open ›", color = Look.accText, fontSize = 13.sp)
                    }
                }
            } }
        }
        Spacer(Modifier.height(14.dp))
        GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
            CardTitle("Next 7 days (${upcoming.size})")
            if (upcoming.isEmpty()) Text("All clear for the next 7 days.", color = Look.soft, fontSize = 13.sp)
            val groups = upcoming.groupBy { r -> r.whenMs()?.let { dayDiff(it) }?.let { d -> when { d < 0 -> 0; d == 0 -> 1; d == 1 -> 2; else -> 3 } } ?: 3 }
            listOf(0 to "Date passed — add the next date", 1 to "Today", 2 to "Tomorrow", 3 to "Later this week").forEach { (g, label) ->
                val list = groups[g].orEmpty()
                if (list.isNotEmpty()) {
                    Text("$label (${list.size})", Modifier.padding(top = 8.dp), color = if (g == 0) Look.redText else Look.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    list.forEach { r -> val m = matters.firstOrNull { it.id == r.parentID }
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp)).androidxClick { m?.let { open(it.id) } }.padding(6.dp)) {
                            Text(r.whenMs()?.let { dateText(it) } ?: "", Modifier.width(110.dp), color = Look.soft, fontSize = 12.sp)
                            Text((spec().kind(r.kind)?.label ?: r.kind) + " · " + r.title.ifEmpty { "—" }, Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                            Text(m?.title ?: "", Modifier.width(220.dp), color = Look.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        } }
        Spacer(Modifier.height(14.dp))
        val charts = lawCharts(matters, kids)
        charts.chunked(2).forEachIndexed { i, row -> Row { row.forEachIndexed { j, ch -> if (j > 0) Spacer(Modifier.width(14.dp)); ChartCard(ch, Modifier.weight(1f), 120 * (i * 2 + j), 190) }
            if (row.size == 1) { Spacer(Modifier.width(14.dp)); Spacer(Modifier.weight(1f)) } }; Spacer(Modifier.height(14.dp)) }
    }
}

private fun lawCharts(matters: List<Rec>, kids: List<Rec>): List<ChartData> {
    val stages = spec().parent?.statuses ?: emptyList()
    val now = System.currentTimeMillis()
    val months = (5 downTo 0).map { back -> java.util.Calendar.getInstance().apply { add(java.util.Calendar.MONTH, -back); set(java.util.Calendar.DAY_OF_MONTH, 1) } }
    val mName = SimpleDateFormat("MMM", Locale.getDefault())
    val courts = matters.filter { !isDone(it) }.groupBy { LawRead.court(it).ifEmpty { "Not set" } }.entries.sortedByDescending { it.value.size }.take(7)
    val fees = kids.filter { it.kind == "fee" }
    return listOf(
        ChartData(ChartData.Kind.PIE, "Matters by stage", stages, stages.map { s -> matters.count { it.status == s }.toDouble() }),
        ChartData(ChartData.Kind.BAR, "Hearings per month", months.map { mName.format(it.time) }, months.map { c ->
            val y = c.get(java.util.Calendar.YEAR); val mo = c.get(java.util.Calendar.MONTH)
            kids.count { h -> h.kind == "hearing" && h.date?.let { d -> java.util.Calendar.getInstance().apply { timeInMillis = d }.let { it.get(java.util.Calendar.YEAR) == y && it.get(java.util.Calendar.MONTH) == mo } } == true }.toDouble() }),
        ChartData(ChartData.Kind.BAR, "Active matters by court", courts.map { it.key.take(14) }, courts.map { it.value.size.toDouble() }),
        ChartData(ChartData.Kind.PIE, "Fees", listOf("Paid", "Due", "Overdue"), listOf(fees.filter { it.status == "Paid" }.sumOf { it.amount },
            fees.filter { it.status != "Paid" && (it.due ?: Long.MAX_VALUE) >= now }.sumOf { it.amount }, fees.filter { it.status != "Paid" && (it.due ?: Long.MAX_VALUE) < now }.sumOf { it.amount })),
    ).filter { it.usable }
}

private fun lawReport(matters: List<Rec>, kids: List<Rec>) {
    val now = System.currentTimeMillis()
    val rows = matters.sortedBy { it.title.lowercase() }.map { m ->
        val ks = kids.filter { it.parentID == m.id }
        val next = ks.filter { it.kind == "hearing" && it.status == "Upcoming" && (it.date ?: 0) >= startOfDay(now) }.minByOrNull { it.date!! }
        listOf(m.title, LawRead.court(m), m.extra("Case number"), m.status, next?.let { dateText(it.date!!) } ?: "None — take action", inr(Biz.balance(spec(), ks)))
    }
    val t = PdfTable("All matters", listOf("Matter", "Court", "Case no.", "Stage", "Next date", "Due"), rows, listOf(3.2f, 2.2f, 1.4f, 1.1f, 1.6f, 1.1f), size = 8.5f, centre = false,
        cellFill = { _, c, v -> if (c == 4 && v.startsWith("None")) java.awt.Color(0xFF, 0xD0, 0xCC) else null })
    val diary = LawRead.diary(Engine.store).filter { it.ms < now + 14 * 86_400_000L }
    val t2 = PdfTable("Next 14 days", listOf("Date", "Court", "Matter", "For"), diary.map { listOf(dateText(it.ms), it.court, it.matter, (if (it.deadline) "Deadline: " else "") + it.purpose) },
        listOf(1.3f, 2.2f, 3f, 2.5f), size = 8.5f, centre = false)
    val active = matters.count { !isDone(it) }
    bg { val f = PdfMaker.make(if (LawPro.on) "Law Pro" else "Legal", "Matters report", emptyList(), lawCharts(matters, kids), java.awt.Color(0x41, 0x43, 0x45), qr = "iteam://open/legal",
            tables = listOf(t, t2), landscape = true,
            summary = listOf("Matters" to "${matters.size}", "Active" to "$active", "Disposed" to "${matters.size - active}", "Next 14 days" to "${diary.size}",
                "No next date" to "${noNextDate(matters, kids).size}", "Due from clients" to inr(matters.sumOf { m -> Biz.balance(spec(), kids.filter { it.parentID == m.id }) })))
        Toast.show("PDF saved: ${f.name}") }
}

// ───────────────────────── Cause list & diary ─────────────────────────

@Composable
private fun CauseList(tick: Int, open: (String) -> Unit) {
    val lines = remember(tick) { LawRead.diary(Engine.store) }
    var calendar by remember { mutableStateOf(true) }     // the month calendar first (20 Dec 2026)
    var range by remember { mutableStateOf(1) }
    val cut = when (range) { 0 -> startOfDay(System.currentTimeMillis()) + 86_400_000L; 1 -> System.currentTimeMillis() + 7 * 86_400_000L; else -> Long.MAX_VALUE }
    val shown = lines.filter { it.ms < cut }
    var act by remember { mutableStateOf<Triple<String, String, Int>?>(null) }
    act?.let { (hid, mid, mode) ->
        val h = Engine.store.bizRec(hid); val m = Engine.store.bizRec(mid); val sp = spec()
        if (h == null || m == null || sp.kind("hearing") == null) act = null
        else BizSheet(sp.kind("hearing")!!, h, m, presetStatus = "Done", presetNotes = if (mode == 1) "Order passed: " else "Order passed — case closed: ", closesCase = mode == 2) { act = null }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Cause list & diary", Modifier.weight(1f))
            Btn("Print cause list (PDF)") {
                val t = PdfTable("", listOf("Date", "Court", "Case no.", "Matter", "For", "Outcome / next date"),
                    shown.map { listOf(dateText(it.ms), it.court, it.caseNo, it.matter, (if (it.deadline) "DEADLINE: " else "") + it.purpose + (if (it.advocate.isNotEmpty()) " · " + it.advocate else ""), "") },
                    listOf(1.2f, 2f, 1.2f, 2.6f, 2.2f, 2.4f), size = 8.5f, centre = false,
                    cellFill = { _, c, v -> if (c == 4 && v.startsWith("DEADLINE")) java.awt.Color(0xFF, 0xE3, 0xBF) else null })
                bg { val f = PdfMaker.make(if (LawPro.on) "Law Pro" else "Legal", "Cause list — " + listOf("today", "next 7 days", "everything ahead")[range], emptyList(),
                        color = java.awt.Color(0x41, 0x43, 0x45), qr = "iteam://open/legal", tables = listOf(t), landscape = true,
                        summary = listOf("Hearings" to "${shown.count { !it.deadline }}", "Deadlines" to "${shown.count { it.deadline }}", "Date passed" to "${shown.count { LawRead.bucket(it.ms) == 0 }}"))
                    Toast.show("PDF saved: ${f.name}") }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row { Chip("Calendar", calendar) { calendar = true }; Chip("Cause list", !calendar) { calendar = false } }
        Spacer(Modifier.height(10.dp))
        if (calendar) { LawCalendarPc(lines, open); return@Column }
        Choice(listOf(0 to "Today", 1 to "Next 7 days", 2 to "Everything ahead"), range) { range = it }
        Text("Every hearing still to come (or not yet written up) and every open deadline, across your matters and case teams.", color = Look.soft, fontSize = 12.sp)
        if (shown.isEmpty()) Text("Nothing listed.", Modifier.padding(top = 16.dp), color = Look.soft)
        shown.groupBy { LawRead.bucket(it.ms) }.toSortedMap().forEach { (b, list) ->
            Spacer(Modifier.height(14.dp))
            Text(LawRead.buckets[b] + " (${list.size})", color = if (b == 0) Look.redText else Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            list.forEach { x ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Look.t.card).androidxClick { open(x.matterID) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(64.dp).clip(RoundedCornerShape(10.dp)).background(if (b == 0) Look.red.copy(alpha = 0.15f) else Look.accTint).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(SimpleDateFormat("d", Locale.getDefault()).format(java.util.Date(x.ms)), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (b == 0) Look.redText else Look.accText)
                        Text(SimpleDateFormat("MMM", Locale.getDefault()).format(java.util.Date(x.ms)), fontSize = 11.sp, color = Look.soft)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(x.matter, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text((if (x.deadline) "Deadline: " else "") + x.purpose.ifEmpty { "Hearing" }, color = if (x.deadline) Look.orangeText else Look.accText, fontSize = 13.sp)
                        Text(listOf(x.court, x.caseNo, x.advocate).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp)
                    }
                    Text(whenWord(x.ms), color = if (b == 0) Look.redText else Look.soft, fontSize = 12.sp)
                    // 19 Dec 2026: the phones' one-tap "Next date" / "Order passed" on the PC too.
                    if (!x.deadline && x.ms < System.currentTimeMillis() + 86_400_000L) {
                        Spacer(Modifier.width(12.dp))
                        Btn("Write outcome") { act = Triple(x.id, x.matterID, 1) }
                        Spacer(Modifier.width(8.dp))
                        SoftBtn("Case closed") { act = Triple(x.id, x.matterID, 2) }
                    }
                }
            }
        }
    }
}

// ───────────────────────── One matter ─────────────────────────

@Composable
private fun MatterDetail(m: Rec, tick: Int, onClose: () -> Unit) {
    val me = Engine.store.me
    val sp = spec()
    val owner = m.owner == me
    val isClient = m.subjectID == me && !owner
    val kids = remember(tick, m.id) { Engine.store.bizList("legal").filter { it.parentID == m.id && !it.deleted }.filter { !isClient || LegalMoney.clientCanSee(it) } }
    var adding by remember(m.id) { mutableStateOf<BizKind?>(null) }
    var editing by remember(m.id) { mutableStateOf<Rec?>(null) }
    var editMatter by remember(m.id) { mutableStateOf(false) }
    var confirmDelete by remember(m.id) { mutableStateOf(false) }
    var closingHearing by remember(m.id) { mutableStateOf<Rec?>(null) }
    var closingCase by remember(m.id) { mutableStateOf<Rec?>(null) }
    var askAi by remember(m.id) { mutableStateOf(false) }
    if (askAi) AskMatterSheet(m.id) { askAi = false }
    val hearings = kids.filter { it.kind == "hearing" }
    val next = hearings.filter { it.status == "Upcoming" && it.date != null && dayDiff(it.date!!) >= 0 }.minByOrNull { it.date!! }
    val last = hearings.filter { it.date != null && dayDiff(it.date!!) < 0 }.maxByOrNull { it.date!! }
    val passedOpen = hearings.filter { it.status == "Upcoming" && it.date != null && dayDiff(it.date!!) < 0 }

    Column(Modifier.fillMaxSize().slideIn(m.id).verticalScroll(rememberScrollState()).padding(24.dp)) {
        // Header in the module's dark colours, with the sheet as a tidy two-column grid.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF232526), Color(0xFF414345)))).padding(20.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(m.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    listOf(m.s("subtitle"), m.s("phone")).filter { it.isNotEmpty() }.forEach { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp) }
                }
                if (AiSettings.allows(Engine.store, AiFeature.LAW)) { HeaderBtn("✨ Ask AI") { askAi = true }; Spacer(Modifier.width(6.dp)) }
                if (owner) { HeaderBtn("Edit") { editMatter = true }; Spacer(Modifier.width(6.dp)); HeaderBtn("Delete") { confirmDelete = true }; Spacer(Modifier.width(6.dp)) }
                HeaderBtn("Close") { onClose() }
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (m.status.isNotEmpty()) HeroPill(m.status)
                val bal = Biz.balance(sp, kids); if (bal != 0.0) { Spacer(Modifier.width(6.dp)); HeroPill("${sp.balanceLabel}: ${inr(bal)}") }
                if (m.extra("company").isNotEmpty()) { Spacer(Modifier.width(6.dp)); HeroPill("🏢 " + (Engine.store.attRec(m.extra("company"))?.d?.optString("name") ?: "Company")) }
            }
            if (m.s("notes").isNotEmpty()) Text(m.s("notes"), Modifier.padding(top = 10.dp), color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
            val facts = (sp.parent?.extras.orEmpty()).mapNotNull { x -> m.extra(x).takeIf { it.isNotEmpty() }?.let { x to it } }
            if (facts.isNotEmpty()) Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.1f)).padding(12.dp)) {
                facts.chunked(2).forEach { row -> Row(Modifier.padding(vertical = 3.dp)) { row.forEach { (k, v) ->
                    Text(k, Modifier.weight(0.7f), color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp); Text(v, Modifier.weight(1f), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium) } } }
            }
            Text(if (!owner) "Managed by " + Engine.store.name(m.owner) else if (m.subjectID.isNotEmpty()) "🔗 Shared with ${Engine.store.name(m.subjectID)} — they see only their own records" else "Only on your devices (not linked to a client)",
                Modifier.padding(top = 10.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
        }

        // Next date, or a clear nudge when there is none (A78).
        Spacer(Modifier.height(12.dp))
        val c = if (next != null) Color(0xFF4F46E5) else Color(0xFFDC2626)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.copy(alpha = 0.10f))
            .androidxClick { if (next != null) editing = next else adding = sp.kind("hearing") }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("⚖", fontSize = 20.sp, color = c); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (next != null) "Next date: " + dateText(next.date!!) + " · " + whenWord(next.date!!) else if (isDone(m)) "Matter ${m.status.lowercase()}" else "No next date — take action", fontWeight = FontWeight.Bold, color = c)
                Text(if (next != null) next.title.ifEmpty { "Hearing" } else last?.let { "Last date " + dateText(it.date!!) + " — click to add the next date" } ?: "Click to add the first hearing", color = Look.soft, fontSize = 12.sp)
            }
            if (next == null && !isDone(m) && !m.deleted) { Btn(if (last != null) "Add next date" else "Add first hearing") { adding = sp.kind("hearing") }; Spacer(Modifier.width(8.dp)) }
            if (hearings.isNotEmpty()) SoftBtn("Hearing history PDF") { hearingHistory(m, hearings) }
        }
        LawDisposePc(m, hearings, owner)
        passedOpen.forEach { h ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).background(Look.orange.copy(alpha = 0.12f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Date passed: " + dateText(h.date!!) + " — " + h.title.ifEmpty { "Hearing" }, color = Look.orangeText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Write what happened and set the next date.", color = Look.soft, fontSize = 12.sp) }
                if (owner) { Btn("Write outcome") { closingHearing = h }; Spacer(Modifier.width(8.dp)); SoftBtn("Case closed") { closingCase = h } }
            }
        }

        // Add anything to the matter.
        val can = sp.children.filter { owner || it.clientCanAdd }
        if (can.isNotEmpty() && !m.deleted) {
            Spacer(Modifier.height(14.dp)); Text("Add to this matter", color = Look.soft, fontSize = 12.sp)
            Choice(can.map { it.id to "+ " + it.label }, "") { id -> adding = sp.kind(id) }
        }
        sp.children.forEach { k ->
            val list = kids.filter { it.kind == k.id }.sortedByDescending { it.whenMs() ?: it.created }
            if (list.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) { CardTitle("${k.plural} (${list.size})"); Spacer(Modifier.weight(1f)); if (owner || k.clientCanAdd) SoftBtn("Add") { adding = k } }
                list.forEach { r ->
                    // 19 Dec 2026: "Write outcome" on every open hearing (what happened, the order, the next date).
                    val outcome = owner && k.id == "hearing" && !k.doneStatuses.contains(r.status)
                    KidRow(k, r, if (outcome) ({ closingHearing = r }) else null) { editing = r }
                    RecFilesPc(r)
                }
            }
        }

        // Money, bills & receipts, sharing, team, documents.
        val t = LegalMoney.totals(kids)
        if (t.feesDue + t.feesPaid + t.spent > 0) {
            Spacer(Modifier.height(16.dp))
            GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
                CardTitle("Money on this matter")
                listOf("Fees due" to t.feesDue, "Expenses to recover" to t.toRecover, "Total due from client" to t.totalDue, "Received (fees + expenses)" to t.feesPaid + t.recovered, "All case expenses" to t.spent).forEach { (l, v) ->
                    Row(Modifier.padding(vertical = 2.dp)) { Text(l, Modifier.weight(1f), color = Look.ink, fontSize = 13.sp, fontWeight = if (l.startsWith("Total")) FontWeight.Bold else null)
                        Text(inr(v), color = Look.ink, fontSize = 13.sp, fontWeight = if (l.startsWith("Total")) FontWeight.Bold else null) } }
                if (owner && t.totalDue > 0 && m.subjectID.isNotEmpty()) {
                    val parts = listOfNotNull(if (t.feesDue > 0) "fees " + money(t.feesDue) else null, if (t.toRecover > 0) "case expenses " + money(t.toRecover) else null)
                    val text = "Reminder: " + money(t.totalDue) + " is due on \"" + m.title + "\"" + (if (parts.isEmpty()) "" else " (" + parts.joinToString(", ") + ")") + ". Kindly arrange the payment. — " + Engine.store.myName
                    ButtonBar { SoftBtn("🔔 Remind the client in chat") { bg { Engine.sync.sendText(Engine.sync.directID(me, m.subjectID), text) }; Toast.show("Reminder sent") } }
                }
                val papers = kids.filter { it.kind in listOf("fee", "expense") && it.amount > 0 && it.status != "Not recoverable" }.sortedByDescending { it.created }
                if (papers.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp)); Text("Bills, receipts and vouchers", color = Look.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    papers.forEach { pr -> Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((pr.title.ifEmpty { if (pr.kind == "fee") "Fee" else "Case expense" }) + " · " + inr(pr.amount) + " · " + LegalPaper.name(pr, isClient) + " · " + pr.status, Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                        SoftBtn("PDF") { legalPaperPdf(m, pr, isClient) } } }
                }
            } }
        }
        Spacer(Modifier.height(14.dp))
        ShareUpdateCard(m, kids)
        if (owner || Engine.store.conv(m.conv)?.isGroup == true) { Spacer(Modifier.height(14.dp)); TeamCard(m) }
        Spacer(Modifier.height(14.dp))
        DocumentsCard(m, tick)
        Spacer(Modifier.height(30.dp))
    }
    adding?.let { k -> BizSheet(k, null, m) { adding = null } }
    editing?.let { r -> val k = sp.kind(r.kind); if (k != null) { if (r.owner == me || owner) BizSheet(k, r, m) { editing = null } else ClientAnswerSheet(k, r) { editing = null } } }
    closingHearing?.let { h -> BizSheet(sp.kind("hearing")!!, h, m, presetStatus = "Done", presetNotes = "Order passed: ") { closingHearing = null } }
    closingCase?.let { h -> BizSheet(sp.kind("hearing")!!, h, m, presetStatus = "Done", presetNotes = "Order passed — case closed: ", closesCase = true) { closingCase = null } }
    if (editMatter) BizSheet(sp.parent!!, m, null) { editMatter = false }
    if (confirmDelete) Sheet("Delete “${m.title}”?", { confirmDelete = false }, 460) {
        Text("It stays visible as deleted to anyone it was shared with.", color = Look.ink, fontSize = 14.sp)
        ButtonBar { SoftBtn("Cancel") { confirmDelete = false }; Btn("Delete", color = Look.red) { bg { Engine.sync.deleteBiz(m) }; confirmDelete = false; onClose() } }
    }
}

@Composable private fun HeaderBtn(text: String, onClick: () -> Unit) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f)).androidxClick(onClick).padding(12.dp, 6.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}
@Composable private fun HeroPill(text: String) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f)).padding(10.dp, 4.dp), color = Color.White, fontSize = 12.sp)
}

@Composable
private fun KidRow(k: BizKind, r: Rec, onOutcome: (() -> Unit)? = null, onClick: () -> Unit) {
    val done = k.doneStatuses.contains(r.status)
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).androidxClick(onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(r.title.ifEmpty { k.label }, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOf(r.whenMs()?.let { dateText(it) + (if (!done && k.statuses.isNotEmpty()) " · " + whenWord(it) else "") } ?: "", r.s("subtitle"), r.s("notes").take(120)).filter { it.isNotEmpty() }.joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, color = Look.soft, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (r.amount != 0.0) { Text(inr(r.amount), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp); Spacer(Modifier.width(8.dp)) }
        if (r.status.isNotEmpty()) Pill(r.status, if (done) Look.greenText else if ((r.whenMs() ?: Long.MAX_VALUE) < startOfDay(System.currentTimeMillis())) Look.redText else Look.accText)
        if (onOutcome != null) { Spacer(Modifier.width(8.dp)); SoftBtn("Write outcome") { onOutcome() } }
    }
}

private fun hearingHistory(m: Rec, hearings: List<Rec>) {
    val t = PdfTable("Hearing history", listOf("Date", "Purpose", "Status", "What happened / next step"),
        hearings.sortedBy { it.date ?: 0L }.map { h -> listOf(h.date?.let { dateText(it) } ?: "—", h.title.ifEmpty { "Hearing" }, h.status, h.s("notes").replace("\n", " ")) },
        listOf(1.2f, 1.8f, 1.1f, 4f), size = 9f, centre = false, statusColumn = 2)
    bg { val f = PdfMaker.make(if (LawPro.on) "Law Pro" else "Legal", "Hearing history — " + m.title,
            listOf("## " + m.title, listOf(m.s("subtitle"), m.extra("Case number"), m.extra("CNR number"), m.extra("Court / bench")).filter { it.isNotEmpty() }.joinToString(" · ")),
            color = java.awt.Color(0x41, 0x43, 0x45), tables = listOf(t), company = m.extra("company").ifEmpty { null }); Toast.show("PDF saved: ${f.name}") }
}

private fun legalPaperPdf(m: Rec, c: Rec, isClient: Boolean) {
    val own = LawPro.ownClient(Engine.store, m)
    val payer = runCatching { Engine.sync.crmCompanies() }.getOrDefault(emptyList()).firstOrNull { it.first == m.extra("company") }?.second ?: ""
    val rows = LegalPaper.rows(Engine.store, m, c, isClient, payer)
    val t = PdfTable("", listOf("", ""), rows.map { listOf(it.first, it.second) }, listOf(1.4f, 4f), size = 11f, centre = false)
    bg { val f = PdfMaker.make(if (LawPro.on) "Law Pro" else "Legal", LegalPaper.name(c, isClient) + " L-" + c.id.takeLast(6).uppercase(),
            listOf("", "", (if (own && LegalPaper.paid(c)) "Advocate's signature" else "Signature") + ": ______________________", "", "Made from the matter's records in iTeam. Not a tax invoice."), color = java.awt.Color(0x41, 0x43, 0x45),
            tables = listOf(t), company = m.extra("company").ifEmpty { null }); Toast.show("PDF saved: ${f.name}") }
}

/** The linked client answers (approval, e-vakalatnama) or just views a record. */
@Composable
private fun ClientAnswerSheet(k: BizKind, r: Rec, onDone: () -> Unit) {
    var note by remember { mutableStateOf("") }
    Sheet(r.title.ifEmpty { k.label }, onDone, 500) {
        Text(k.label, color = Look.soft, fontSize = 12.sp)
        if (r.amount != 0.0) Text(inr(r.amount), color = Look.ink, fontWeight = FontWeight.Bold)
        r.whenMs()?.let { Text(dateText(it), color = Look.ink) }
        if (r.status.isNotEmpty()) Text("Status: " + r.status, color = Look.ink)
        if (r.s("notes").isNotEmpty()) Text(r.s("notes"), Modifier.padding(top = 6.dp), color = Look.ink)
        Text("Managed by ${Engine.store.name(r.owner)}", Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 12.sp)
        // 19 Dec 2026: no "Write outcome" here because this PC is not the matter's owner. Say so plainly.
        if (k.id == "hearing" && r.subjectID != Engine.store.me) {
            val same = Engine.store.name(r.owner).trim().equals(Engine.store.myName.trim(), ignoreCase = true)
            Text("Only the account that made this matter can write the outcome or set the next date. " +
                (if (same) "This PC is signed in with a different iTeam account (your Google sign-in) from the one that made it — iTeam treats them as two people."
                 else "This PC is signed in as another iTeam account, so it can only view this hearing."),
                Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Look.orange.copy(alpha = 0.12f)).padding(10.dp), color = Look.orangeText, fontSize = 12.sp)
        }
        if (k.clientAnswers) {
            Spacer(Modifier.height(8.dp)); Field(note, { note = it }, "Note (optional)", Modifier.fillMaxWidth())
            ButtonBar { k.statuses.drop(1).forEach { s -> Btn(s, enabled = r.status != s) { bg { Engine.sync.saveBiz(JSONObject(r.p.toString()).put("status", s).put("notes", note.ifBlank { r.s("notes") }), r.conv) }; onDone() } } }
        } else ButtonBar { SoftBtn("Close") { onDone() } }
    }
}

// ───────────────────────── Editor (any record kind) ─────────────────────────

/**
 * New or edit for any legal record (matter, hearing, deadline, order, fee, expense…). Marking a hearing Done or Adjourned
 * offers the next date and adds it, like the phones. A new order can take its paper, filed under Documents.
 */
@Composable
fun BizSheet(kind: BizKind, existing: Rec?, parent: Rec?, presetStatus: String? = null, presetNotes: String = "", sp: BizSpec = spec(), closesCase: Boolean = false, onDone: (String?) -> Unit) {
    val p0 = remember { existing?.p?.let { JSONObject(it.toString()) } ?: Biz.new(sp.module, kind.id, parent?.id ?: "") }
    val values = remember { mutableStateMapOf<BK, String>().apply {
        BK.values().forEach { k -> put(k, if (k == BK.amount) p0.optDouble("amount", 0.0).let { if (it == 0.0 || it.isNaN()) "" else if (it % 1.0 == 0.0) "%.0f".format(it) else "$it" }
            else if (k == BK.date || k == BK.due) p0.optDoubleOrNull(k.name)?.let { dmyL(SwiftDate.toMillis(it)) } ?: "" else p0.optString(k.name)) }
        if (get(BK.status).isNullOrEmpty() && kind.statuses.isNotEmpty()) put(BK.status, kind.statuses.first())
        if (presetStatus != null) put(BK.status, presetStatus)
        if (presetNotes.isNotEmpty()) put(BK.notes, presetNotes + (get(BK.notes).orEmpty().let { if (it.isEmpty()) "" else "\n" + it }))
        if (existing == null && kind.id == "hearing" && get(BK.date).isNullOrEmpty()) put(BK.date, dmyL(System.currentTimeMillis() + 14 * 86_400_000L))
    } }
    // 19 Dec 2026: the school's own extra student / fee details (its set-up → custom fields) show on these forms.
    fun customFor(cid: String): List<String> = if (sp.module != "admissions") emptyList() else SchoolSetup.of(Engine.sync.attCompany(cid)).let { sc ->
        when (kind.id) { "applicant" -> SchoolDocs.studentFields(sc); "fee", "payment" -> SchoolDocs.feeFields(sc); else -> emptyList() } }.filter { it !in kind.extras }
    val extras = remember { mutableStateMapOf<String, String>().apply {
        val cid = p0.optJSONObject("extra")?.optString("company").orEmpty().ifEmpty { parent?.extra("company").orEmpty() }
        (kind.extras + customFor(cid)).forEach { x -> put(x, p0.optJSONObject("extra")?.optString(x) ?: "") } } }
    fun formX(): List<String> = kind.extras + customFor(if (kind.id == "applicant") extras["company"].orEmpty() else parent?.extra("company").orEmpty())
    var subject by remember { mutableStateOf(p0.optString("subjectID")) }
    var pickPerson by remember { mutableStateOf(false) }
    var pickCourt by remember { mutableStateOf(false) }
    var nextDays by remember { mutableIntStateOf(if (closesCase || existing?.status in listOf("Done", "Adjourned")) 0 else 14) }
    var nextExact by remember { mutableStateOf("") }
    var papers by remember { mutableStateOf<List<java.io.File>>(emptyList()) }
    var err by remember { mutableStateOf("") }
    val wasClosed = existing?.status in listOf("Done", "Adjourned")
    // 21 Dec 2026: a hearing already written up could not be given a next date on the PC. If its matter has no
    // upcoming hearing, the "Next hearing" choice shows again (starting at "None", so nothing is added by accident).
    val noUpcoming = remember { existing != null && parent != null && Engine.store.bizList(sp.module).none { it.parentID == parent.id && it.kind == "hearing" && !it.deleted && it.status == "Upcoming" && it.id != existing.id } }
    val hearingDone = kind.id == "hearing" && values[BK.status] in listOf("Done", "Adjourned") && (!wasClosed || noUpcoming)
    val orderPaper = kind.id == "order" && existing == null && parent != null
    val hearingPapers = kind.id == "hearing" && presetNotes.isNotEmpty() && parent != null
    val courtInExtra = "Court / bench" in kind.extras
    // School: a class teacher (not the owner or an admin) fills only the details the school chose.
    val isStudent = sp.module == "admissions" && kind.id == "applicant"
    val canAll = !isStudent || Engine.sync.schoolCanEditAll(existing)
    val teacherFields = remember { SchoolSetup.teacherFields(SchoolSetup.of(Engine.sync.attCompany(existing?.extra("company") ?: ""))) }
    LaunchedEffect(Unit) { if (sp.module == "admissions" && kind.id == "applicant") (p0.optJSONObject("extra") ?: JSONObject()).let { x ->
        listOf("company", SchoolSetup.CLASS_ID, SchoolSetup.CLASS_TEACHER, SchoolSetup.FAMILY, SchoolSetup.LEAD).forEach { k -> if (extras[k] == null) extras[k] = x.optString(k) } } }
    Sheet((if (existing == null) "New " else "Edit ") + kind.label.lowercase() + (parent?.let { " — " + it.title } ?: ""), { onDone(null) }, 640) {
        // ✨ Scan & fill (20 Dec 2026): a paper's title, amount, dates, status, notes and extra details into this form.
        ScanButtonPc(remember(kind.id) { ScanFill.bizSpec(sp, kind) }) { o ->
            o.str("title")?.let { values[BK.title] = it }; o.str("subtitle")?.let { values[BK.subtitle] = it }; o.str("phone")?.let { values[BK.phone] = it }
            o.amountText("amount")?.let { values[BK.amount] = it }; o.str("status")?.let { values[BK.status] = it }; o.str("notes")?.let { values[BK.notes] = it }
            o.date("date")?.let { values[BK.date] = dmyL(it) }; o.date("due")?.let { values[BK.due] = dmyL(it) }
            kind.extras.forEach { x -> o.str("x:$x")?.let { extras[x] = it } }
        }
        if (kind.id == "case") { SoftBtn("🏛 Pick the court") { pickCourt = true }; Spacer(Modifier.height(6.dp)) }
        if (isStudent) StudentForm(values, extras, canAll, teacherFields, existing == null)
        kind.fields.filter { canAll && !isStudent }.forEach { f ->
            when (f.key) {
                BK.status -> if (kind.statuses.isNotEmpty()) { Text(f.label, color = Look.soft, fontSize = 12.sp); Choice(kind.statuses.map { it to it }, values[BK.status] ?: "") { values[BK.status] = it } }
                    else LabeledField(f.label, values[f.key] ?: "") { values[f.key] = it }
                BK.date, BK.due -> LabeledField(f.label + " (like 05-01-2027 or 5/1/27)", values[f.key] ?: "") { values[f.key] = it }
                else -> if (f.options.isNotEmpty()) { Text(f.label, color = Look.soft, fontSize = 12.sp); Choice(f.options.map { it to it }, values[f.key] ?: "") { values[f.key] = it } }
                    else LabeledField(f.label, values[f.key] ?: "", multi = f.key == BK.notes) { values[f.key] = if (f.key == BK.amount) it.filter { c -> c.isDigit() || c == '.' } else it }
            }
            if (f.key == BK.title && kind.id == "hearing") Choice(LawRead.purposes.map { it to it }, values[BK.title] ?: "") { values[BK.title] = it }
            if (f.key == BK.date && kind.id == "hearing" && values[BK.status] == "Upcoming") {
                val others = parseDay(values[BK.date] ?: "")?.let { LawRead.sameDay(Engine.store, it, parent?.id ?: existing?.parentID ?: "") } ?: emptyList()
                if (others.isNotEmpty()) Text("⚠ You also have other hearings on this day:\n" + others.joinToString("\n"), Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                    .background(Look.orange.copy(alpha = 0.12f)).padding(10.dp), color = Look.orangeText, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
        }
        if (hearingDone) {
            Text("Next hearing", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Choice(listOf(0 to "None (case over)", 7 to "+7 days", 14 to "+14 days", 21 to "+21 days", 30 to "+30 days", 60 to "+60 days"), if (nextExact.isBlank()) nextDays else -1) { nextDays = it; nextExact = "" }
            LabeledField("Or exact next date (like 05-01-2027 or 5/1/27)", nextExact) { nextExact = it }
            Spacer(Modifier.height(6.dp))
        }
        if (formX().isNotEmpty() && !isStudent) {
            Text(if (kind.id == "case") "Matter sheet (Law Pro)" else if (kind.id == "applicant") "Student file — class, IDs, parents, emergency contact" else "More details", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            if (sp.module == "admissions" && kind.id == "applicant" && canAll) StudentPlacement(extras, values, existing == null)
            if (sp.module == "admissions" && kind.id == "applicant" && canAll) {
                Text("Standard / year", color = Look.soft, fontSize = 12.sp)
                Choice(School.grades(values[BK.subtitle] ?: "").map { it to it }, extras["Standard / year"] ?: "") { extras["Standard / year"] = it }
                val br = if ((values[BK.subtitle] ?: "").let { it.startsWith("Engineering") || it.startsWith("Polytechnic") }) School.branches
                    else if ((values[BK.subtitle] ?: "").startsWith("Junior")) School.streams else emptyList()
                if (br.isNotEmpty()) { Text("Branch / stream (or type a custom one below)", color = Look.soft, fontSize = 12.sp)
                    Choice(br.map { it to it }, extras["Branch / stream"] ?: "") { extras["Branch / stream"] = it } }
                Spacer(Modifier.height(6.dp))
            }
            if (!canAll) Text("You are the class teacher: you can fill the details the school chose for teachers.", color = Look.soft, fontSize = 12.sp)
            formX().filter { canAll || it in teacherFields }.chunked(2).forEach { row -> Row { row.forEachIndexed { i, x -> if (i > 0) Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) { LabeledField(x, extras[x] ?: "") { extras[x] = it } } }; if (row.size == 1) { Spacer(Modifier.width(10.dp)); Spacer(Modifier.weight(1f)) } } }
        }
        if (orderPaper || hearingPapers) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftBtn("📎 " + (if (orderPaper) "Attach the order paper" else "Attach the order / papers") + (if (papers.isEmpty()) "" else " (${papers.size})")) { papers = (papers + Files.pick("Order and papers")).take(10) }
                Spacer(Modifier.width(8.dp)); Text("Filed under Documents → Orders & judgments; everyone on the case is told.", color = Look.soft, fontSize = 12.sp)
            }
        }
        if (kind.linkable && parent == null && canAll) { if (isStudent) Text("Parent or student on iTeam", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Look.ink, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sp.clientWord.replaceFirstChar { it.uppercase() }.ifEmpty { "Person" } + " on iTeam: " + (if (subject.isEmpty()) "not linked" else Engine.store.name(subject)), Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                SoftBtn(if (subject.isEmpty()) "Link a contact" else "Change") { pickPerson = true }
                if (subject.isNotEmpty()) { Spacer(Modifier.width(6.dp)); SoftBtn("Unlink") { subject = "" } }
            }
            Text(if (sp.module == "legal") "A linked client sees only their own matter (not team-only comments or unrecoverable expenses)."
                else "A linked ${sp.clientWord} sees only their own records (“Managed by you”).", color = Look.soft, fontSize = 12.sp)
        }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar {
            if (existing != null && existing.owner == Engine.store.me) SoftBtn("Delete", color = Look.redText) { bg { Engine.sync.deleteBiz(existing) }; onDone(null) }
            SoftBtn("Cancel") { onDone(null) }
            Btn("Save", enabled = kind.fields.none { it.key == BK.title } || !values[BK.title].isNullOrBlank() || !values[BK.amount].isNullOrBlank()) {
                val p = p0
                for (k in BK.values()) when (k) {
                    BK.amount -> p.put("amount", num(values[k] ?: ""))
                    BK.date, BK.due -> { val raw = values[k].orEmpty(); if (raw.isBlank()) p.remove(k.name) else { val d = parseDay(raw) ?: run { err = "Write dates like 25-12-2026."; return@Btn }
                        p.put(k.name, SwiftDate.from(d + 10 * 3_600_000L)) } }
                    else -> p.put(k.name, (values[k] ?: "").trim())
                }
                if (formX().isNotEmpty()) { val x = p.optJSONObject("extra") ?: JSONObject()
                    val keys = if (sp.module == "admissions" && kind.id == "applicant") formX() + listOf("company", SchoolSetup.CLASS_ID, SchoolSetup.CLASS_TEACHER) else formX()
                    keys.filter { canAll || it in teacherFields }.forEach { k -> val v = (extras[k] ?: "").trim(); if (v.isEmpty()) x.remove(k) else x.put(k, v) }; p.put("extra", x) }
                val ownCompany = if (sp.module == "legal") LawPro.on && Engine.store.pref("biz.allCompanies.legal", "1") != "1"
                    else sp.module in BizPc.byCompany && Engine.store.pref("biz.allCompanies." + sp.module, "1") != "1"
                if (existing == null && parent == null && ownCompany && p.optJSONObject("extra")?.optString("company").isNullOrEmpty())
                    p.put("extra", (p.optJSONObject("extra") ?: JSONObject()).put("company", Engine.store.pref("activeCompanyID")))
                val conv: String
                if (parent != null) { p.put("subjectID", parent.subjectID); conv = parent.conv }
                else { if (canAll) p.put("subjectID", subject); val fb = if (subject.isNotEmpty() && canAll) Engine.sync.directID(Engine.store.me, subject) else existing?.conv ?: ""
                    conv = if (sp.module == "admissions") Engine.sync.schoolConv(p, fb) else fb }
                val exact = nextExact.takeIf { it.isNotBlank() }?.let { parseDay(it) ?: run { err = "Write the next date like 25-12-2026."; return@Btn } }
                val nextAt = exact ?: (System.currentTimeMillis() + nextDays * 86_400_000L)
                val next = if (hearingDone && (nextDays > 0 || exact != null)) Biz.new(sp.module, "hearing", p.optString("parentID")).put("subjectID", p.optString("subjectID"))
                    .put("title", p.optString("title")).put("status", "Upcoming").put("date", SwiftDate.from(startOfDay(nextAt) + 10 * 3_600_000L))
                    .put("notes", "Last hearing " + (p.optDoubleOrNull("date")?.let { dateText(SwiftDate.toMillis(it)) } ?: "") + " (" + (values[BK.status] ?: "") + ")" + (values[BK.notes].orEmpty().trim().let { if (it.isEmpty()) "" else ": $it" })) else null
                val closeCase = if (hearingDone && !wasClosed && nextDays == 0 && exact == null && parent != null) sp.parent?.doneStatuses?.firstOrNull()?.takeIf { it != parent.status } else null
                val toFile = papers; val orderDate = p.optDoubleOrNull("date")?.let { SwiftDate.toMillis(it) }
                val orderName = "Order " + (orderDate?.let { dateText(it) } ?: "") + (p.optString("title").let { if (it.isEmpty() || kind.id == "hearing") "" else " — $it" })
                bg {
                    Engine.sync.saveBiz(p, conv); if (next != null) Engine.sync.saveBiz(next, conv)
                    if (closeCase != null && parent != null) Engine.sync.saveBiz(JSONObject(parent.p.toString()).put("status", closeCase), parent.conv)
                    toFile.forEachIndexed { i, f -> val pr = Files.prepare(f)
                        Engine.sync.docSave("legal", parent!!.id, parent.owner, parent.conv, if (toFile.size > 1) "$orderName (${i + 1})" else orderName, "Orders & judgments", orderDate, p.optString("notes"), pr.att, files = mapOf(pr.blob)) }
                }
                Toast.show(if (next != null) "Saved — next date " + dateText(nextAt) + " added" else "Saved")
                onDone(if (existing == null) p.optString("id") else null)
            }
        }
    }
    if (pickPerson) ContactPicker("Link a ${sp.clientWord.ifEmpty { "person" }}", multi = false, { pickPerson = false }) { subject = it.firstOrNull() ?: ""; pickPerson = false }
    if (pickCourt) CourtPicker({ pickCourt = false }) { c -> if (courtInExtra) extras["Court / bench"] = c else values[BK.subtitle] = c; pickCourt = false }
}

@Composable
private fun LabeledField(label: String, value: String, multi: Boolean = false, onChange: (String) -> Unit) {
    Field(value, onChange, "", Modifier.fillMaxWidth().padding(bottom = 14.dp), singleLine = !multi, minHeight = if (multi) 90 else 48, label = label)
}

@Composable
private fun CourtPicker(onClose: () -> Unit, onPick: (String) -> Unit) {
    var country by remember { mutableStateOf(LawCourts.countries.first().first) }
    var q by remember { mutableStateOf("") }
    var place by remember { mutableStateOf("") }
    var stem by remember { mutableStateOf<String?>(null) }
    Sheet("Pick the court", onClose, 640) {
        Choice(LawCourts.countries.map { it.first to it.first }, country) { country = it }
        Spacer(Modifier.height(6.dp)); Field(q, { q = it }, "Search courts", Modifier.fillMaxWidth())
        stem?.let { s -> Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(s, color = Look.ink, fontSize = 13.sp); Field(place, { place = it }, "Place / bench", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
            Btn("Use", enabled = place.isNotBlank()) { onPick(s + place.trim()) } } }
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            LawCourts.countries.firstOrNull { it.first == country }?.second?.forEach { (group, list) ->
                val f = list.filter { q.isBlank() || it.contains(q, true) }
                if (f.isNotEmpty()) { Text(group, Modifier.padding(top = 10.dp), color = Look.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    f.forEach { c -> Text(c, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).androidxClick { if (c.endsWith(", ")) stem = c else onPick(c) }.padding(8.dp), color = Look.ink, fontSize = 13.sp) } }
            }
        }
    }
}

/** Pick iTeam contacts (one or several). */
@Composable
fun ContactPicker(title: String, multi: Boolean, onClose: () -> Unit, onPick: (List<String>) -> Unit) {
    val contacts = remember { Engine.store.contactList().filter { it.userID != Engine.store.me && it.name.isNotEmpty() } }
    var q by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(setOf<String>()) }
    Sheet(title, onClose, 480) {
        Field(q, { q = it }, "Search contacts", Modifier.fillMaxWidth())
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
            if (contacts.isEmpty()) Text("No contacts yet — chat with people first.", color = Look.soft)
            contacts.filter { q.isBlank() || it.name.contains(q, true) }.forEach { c ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (c.userID in picked) Look.accTint else Color.Transparent)
                    .androidxClick { if (multi) picked = if (c.userID in picked) picked - c.userID else picked + c.userID else onPick(listOf(c.userID)) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.name, 28); Spacer(Modifier.width(10.dp)); Text(c.name, color = Look.ink) }
            }
        }
        if (multi) ButtonBar { SoftBtn("Cancel") { onClose() }; Btn("Add (${picked.size})", enabled = picked.isNotEmpty()) { onPick(picked.toList()) } }
    }
}

// ───────────────────────── Share, team, documents ─────────────────────────

@Composable
private fun ShareUpdateCard(m: Rec, kids: List<Rec>) {
    var pick by remember(m.id) { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
        CardTitle("Share today's update")
        Text("What happened on the latest date and the next date.", color = Look.soft, fontSize = 12.sp)
        Text(LawUpdate.text(m, kids), Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Look.t.card).padding(10.dp), color = Look.ink, fontSize = 12.sp)
        ButtonBar {
            SoftBtn("Copy") { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(LawUpdate.text(m, kids)), null); Toast.show("Copied") }
            SoftBtn("PDF") { bg { val f = PdfMaker.make(if (LawPro.on) "Law Pro" else "Legal", m.title + " — update", LawUpdate.lines(m, kids), color = java.awt.Color(0x41, 0x43, 0x45)); Toast.show("PDF saved: ${f.name}") } }
            Btn("Send in iTeam chat") { pick = true }
        }
    } }
    if (pick) {
        val convs = remember { Engine.store.convList().filter { !it.left }.take(80) }
        var picked by remember { mutableStateOf(setOf<String>()) }
        var q by remember { mutableStateOf("") }
        Sheet("Send in an iTeam chat", { pick = false }, 480) {
            Field(q, { q = it }, "Search chats", Modifier.fillMaxWidth())
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
                convs.filter { q.isBlank() || chatTitle(it).contains(q, true) }.forEach { c ->
                    Row(Modifier.fillMaxWidth().androidxClick { picked = if (c.id in picked) picked - c.id else picked + c.id }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(c.id in picked, { picked = if (it) picked + c.id else picked - c.id }); Text(chatTitle(c), color = Look.ink) }
                }
            }
            ButtonBar { SoftBtn("Cancel") { pick = false }
                Btn("Send (${picked.size})", enabled = picked.isNotEmpty()) { val ids = picked.toList(); val t = LawUpdate.text(m, kids); pick = false
                    bg { ids.forEach { runCatching { Engine.sync.sendText(it, t) } }; Toast.show("Sent") } } }
        }
    }
}

@Composable
private fun TeamCard(m: Rec) {
    val conv = Engine.store.conv(m.conv)
    val group = conv?.takeIf { it.isGroup }
    val mine = m.owner == Engine.store.me
    var picking by remember(m.id) { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
        CardTitle("Case team")
        if (group == null) Text("Work on this matter with juniors or a senior: it moves to a new group chat with the people you pick. The client link is removed (they keep what they already have).", color = Look.soft, fontSize = 12.sp)
        else Text("In “${chatTitle(group)}” · " + group.members.filter { it.isNotEmpty() }.joinToString { Engine.store.name(it) }, color = Look.ink, fontSize = 13.sp)
        ButtonBar {
            if (group != null) SoftBtn("Open team chat") { Nav.openChat(group.id) }
            if (mine) Btn(if (group == null) "Make a case team" else "Add people") { picking = true }
        }
    } }
    if (picking) ContactPicker(if (group == null) "Case team for “${m.title}”" else "Add to the case team", multi = true, { picking = false }) { people ->
        picking = false; bg { if (group == null) LawTeam.make(Engine.sync, m, people) else LawTeam.add(Engine.sync, m, people) }; Toast.show(if (group == null) "Case team made" else "Added")
    }
}

@Composable
fun DocumentsCard(m: Rec, tick: Int, module: String = "legal") {
    val docs = remember(tick, m.id) { Engine.sync.docs(module, m.id).filter { !it.deleted } }
    var folder by remember(m.id) { mutableStateOf("") }
    var adding by remember(m.id) { mutableStateOf(false) }
    val folders = (DocFolders.defaults(module) + docs.map { it.s("folder") }).distinct()
    val numbered = docs.sortedBy { it.p.optDoubleOrNull("date")?.let { d -> SwiftDate.toMillis(d) } ?: it.created }.mapIndexed { i, d -> "D-${i + 1}" to d }
    GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { CardTitle("Documents (${docs.size})"); Spacer(Modifier.weight(1f))
            if (docs.isNotEmpty()) { SoftBtn("Index (PDF)") {
                val t = PdfTable("Index of documents", listOf("No.", "Document", "Folder", "Date", "Notes"),
                    numbered.map { (n, d) -> listOf(n, d.s("title"), d.s("folder"), d.p.optDoubleOrNull("date")?.let { dateText(SwiftDate.toMillis(it)) } ?: "", d.s("notes")) }, listOf(0.7f, 3f, 2f, 1.2f, 2.5f), size = 9f, centre = false)
                bg { val f = PdfMaker.make(if (module != "legal") (BizSpecs.spec(module)?.title ?: "Documents") else if (LawPro.on) "Law Pro" else "Legal", "Documents — " + m.title, emptyList(), color = java.awt.Color(0x41, 0x43, 0x45), tables = listOf(t)); Toast.show("PDF saved: ${f.name}") } }
                Spacer(Modifier.width(8.dp)) }
            Btn("Add documents") { adding = true } }
        Choice(listOf("" to "All") + folders.filter { f -> docs.any { it.s("folder") == f } }.map { it to it }, folder) { folder = it }
        if (docs.isEmpty()) Text("No documents yet. One paper per item, in folders, numbered D-1, D-2…", color = Look.soft, fontSize = 12.sp)
        numbered.filter { folder.isEmpty() || it.second.s("folder") == folder }.forEach { (n, d) ->
            val att = d.p.optJSONObject("ref")?.let { Att.from(it) }
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp)).background(Look.t.card).androidxClick { att?.let { Files.open(it) } }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(n, Modifier.width(44.dp), color = Look.accText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Column(Modifier.weight(1f)) { Text(d.s("title"), color = Look.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(listOf(d.s("folder"), d.p.optDoubleOrNull("date")?.let { dateText(SwiftDate.toMillis(it)) } ?: "", att?.let { Files.size(it.size) } ?: "", d.s("notes")).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 11.sp) }
                Text("Open", color = Look.accText, fontSize = 12.sp)
            }
        }
    } }
    if (adding) {
        var files by remember { mutableStateOf<List<java.io.File>>(emptyList()) }
        var fold by remember { mutableStateOf(folder.ifEmpty { DocFolders.defaults(module).first() }) }
        var date by remember { mutableStateOf(dmyL(System.currentTimeMillis())) }
        var notes by remember { mutableStateOf("") }
        Sheet("Add documents — ${m.title}", { adding = false }, 600) {
            Row(verticalAlignment = Alignment.CenterVertically) { SoftBtn("Choose files") { files = (files + Files.pick("Documents for ${m.title}")).take(20) }; Spacer(Modifier.width(10.dp))
                Text(if (files.isEmpty()) "No files chosen" else files.joinToString { it.name }, color = Look.ink, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(8.dp)); Text("Folder", color = Look.soft, fontSize = 12.sp); Choice(folders.map { it to it }, fold) { fold = it }
            LabeledField("Document date (dd-mm-yyyy)", date) { date = it }
            LabeledField("Notes (page nos., exhibit no.)", notes) { notes = it }
            Text("Each file becomes one document. Everyone on the matter (team and linked client) gets it.", color = Look.soft, fontSize = 12.sp)
            ButtonBar { SoftBtn("Cancel") { adding = false }
                Btn("Add ${files.size}", enabled = files.isNotEmpty()) { val fs = files; val fo = fold; val dm = parseDay(date); val n = notes.trim(); adding = false
                    Toast.show("Uploading ${fs.size}…")
                    bg { fs.forEach { f -> val pr = Files.prepare(f); Engine.sync.docSave(module, m.id, m.owner, m.conv, f.nameWithoutExtension, fo, dm, n, pr.att, files = mapOf(pr.blob)) }; Toast.show("Documents added") } } }
        }
    }
}

/** ₹47.4K · ₹3.2L · ₹1.1Cr — fits a tile (the full amount is in the matter and the report). */
fun shortMoney(v: Double): String = when {
    v >= 1e7 -> "₹%.1fCr".format(v / 1e7); v >= 1e5 -> "₹%.1fL".format(v / 1e5); v >= 1e3 -> "₹%.1fK".format(v / 1e3); else -> inr(v)
}.replace(".0", "")


/** The student form in parts — school & class, student, parents, emergency & health, course — with room around every box. */
@Composable
private fun StudentForm(values: MutableMap<BK, String>, extras: MutableMap<String, String>, canAll: Boolean, teacherFields: List<String>, isNew: Boolean) {
    fun ok(k: String) = canAll || k in teacherFields
    @Composable fun grid(keys: List<String>) = FieldGrid(keys.filter { ok(it) }, 2, { extras[it] ?: "" }) { k, v -> extras[k] = v }
    if (!canAll) Text("You are the class teacher: you can fill the details the school chose for teachers.", Modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp))
        .background(Look.accTint).padding(14.dp), color = Look.accText, fontSize = 14.sp)
    if (canAll) FormSection("School & class", "Pick the school and class — its details, fees and class teacher come with it.") {
        StudentPlacement(extras, values, isNew)
        if ((extras["company"] ?: "").isEmpty() || SchoolSetup.of(Engine.sync.attCompany(extras["company"] ?: "")) == null) {
            Pick("Institution type", School.types.map { it to it }, values[BK.subtitle] ?: "", Modifier.width(420.dp).padding(bottom = 12.dp)) { values[BK.subtitle] = it } }
        if ((extras[SchoolSetup.CLASS_ID] ?: "").isEmpty()) {
            Text("Or choose the standard / year", color = Look.soft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
            Choice(School.grades(values[BK.subtitle] ?: "").map { it to it }, extras["Standard / year"] ?: "") { extras["Standard / year"] = it }
        }
        val br = (values[BK.subtitle] ?: "").let { if (it.startsWith("Engineering") || it.startsWith("Polytechnic")) School.branches else if (it.startsWith("Junior")) School.streams else emptyList() }
        if (br.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Text("Branch / stream", color = Look.soft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
            Choice(br.map { it to it }, extras["Branch / stream"] ?: "") { extras["Branch / stream"] = it } }
        if (!isNew) { Spacer(Modifier.height(12.dp)); Pick("Stage", BizSpecs.spec("admissions")!!.parent!!.statuses.map { it to it }, values[BK.status] ?: "", Modifier.width(320.dp)) { values[BK.status] = it } }
    }
    FormSection("Student") {
        if (canAll) Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Field(values[BK.title] ?: "", { values[BK.title] = it }, "Full name", Modifier.weight(1f), label = "Student's name *")
            Field(values[BK.phone] ?: "", { values[BK.phone] = it }, "Mobile number", Modifier.weight(1f), label = "Phone")
        }
        grid(listOf("Roll no.", "GR no.", "Date of birth", "Gender", "Blood group", "Category", "Govt ID (APAAR / PEN / Saral)", "Previous school / college", "Marks / %", "Source (walk-in, website, referral)"))
        if (ok("Address")) Field(extras["Address"] ?: "", { extras["Address"] = it }, "", Modifier.fillMaxWidth().padding(bottom = 6.dp), singleLine = false, minHeight = 80, label = "Address")
    }
    FormSection("Parents") { grid(listOf("Father's name", "Father's phone", "Mother's name", "Mother's phone", "Parent / guardian", "Parent email", "Parent occupation")) }
    FormSection("Emergency & health") {
        grid(listOf("Emergency contact name", "Emergency contact phone", "Emergency relation", "Transport (bus route)"))
        if (ok("Special notes (medical, allergy)")) Field(extras["Special notes (medical, allergy)"] ?: "", { extras["Special notes (medical, allergy)"] = it }, "Allergies, medicines, anything staff must know",
            Modifier.fillMaxWidth(), singleLine = false, minHeight = 80, label = "Special notes (medical, allergy)")
    }
    val fromClass = (extras[SchoolSetup.CLASS_ID] ?: "").isNotEmpty()
    FormSection("Course details", if (fromClass) "Filled from the school and class — change only if this student is different." else "") {
        grid(listOf("Standard / year", "Division", "Branch / stream", "Custom branch / course", "Board / university", "Affiliated to", "Examining body", "Academic year"))
    }
    val custom = SchoolDocs.studentFields(SchoolSetup.of(Engine.sync.attCompany(extras["company"].orEmpty())))
    if (custom.isNotEmpty()) FormSection("School's own fields", "Added by the school in its set-up.") { grid(custom) }
    if (canAll) FormSection("Notes") {
        Field(values[BK.notes] ?: "", { values[BK.notes] = it }, "Anything else about this admission", Modifier.fillMaxWidth(), singleLine = false, minHeight = 90)
    }
}

/** ✨ A question about one court matter, answered only from its records (Android: AskMatterDialog). */
@Composable
private fun AskMatterSheet(matterID: String, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var go by remember { mutableStateOf<String?>(null) }
    go?.let { question -> AiAnswerSheet("About this matter", { Ai.matterQuestion(Engine.store, matterID, question) }) { go = null; onClose() }; return }
    Sheet("✨ Ask AI about this matter", onClose, 600) {
        Field(q, { q = it }, "Next date? Fees due? What happened last time?", Modifier.fillMaxWidth(), singleLine = false, minHeight = 80, label = "Question")
        Spacer(Modifier.height(8.dp))
        Choice(listOf("What is the next date and its purpose?", "What fees are due?", "Summarise this matter").map { it to it }, q) { q = it }
        Text("Only this matter's records are sent, to the AI you chose in Settings → AI assistant. AI can be wrong — check before acting.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        ButtonBar { SoftBtn("Cancel") { onClose() }; Btn("Ask", enabled = q.isNotBlank()) { go = q.trim() } }
    }
}

/** 💰 Fee ledger across all matters (20 Dec 2026): what each client owes (fees and case expenses to recover) and what
 *  has come in, with totals and a PDF — the per-matter "Money on this matter", for the whole practice. */
@Composable
private fun FeeLedgerSheet(matters: List<Rec>, kids: List<Rec>, onClose: () -> Unit) {
    var dueOnly by remember { mutableStateOf(true) }
    val rows = remember(matters, kids) {
        val byParent = kids.groupBy { it.parentID }
        matters.map { m -> m to LegalMoney.totals(byParent[m.id] ?: emptyList()) }.filter { (_, t) -> t.feesDue + t.feesPaid + t.spent > 0 }
            .sortedByDescending { it.second.totalDue }
    }
    val shown = if (dueOnly) rows.filter { it.second.totalDue > 0 } else rows
    val due = rows.sumOf { it.second.totalDue }; val got = rows.sumOf { it.second.feesPaid + it.second.recovered }; val spent = rows.sumOf { it.second.spent }
    Sheet("Fee ledger — all matters", onClose, 900) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Due from clients", inr(due), Look.red, Modifier.weight(1f), 0)
            StatTile("Received", inr(got), Look.green, Modifier.weight(1f), 50)
            StatTile("Case expenses", inr(spent), Look.orange, Modifier.weight(1f), 100)
        }
        Spacer(Modifier.height(12.dp))
        Choice(listOf(true to "Only with money due", false to "All matters with money"), dueOnly) { dueOnly = it }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            listOf("Matter" to 3f, "Fees due" to 1.2f, "Expenses to recover" to 1.4f, "Received" to 1.2f, "Total due" to 1.2f).forEach { (h, w) ->
                Text(h, Modifier.weight(w), color = Look.soft, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
        if (shown.isEmpty()) Text(if (dueOnly) "Nothing due. 🎉" else "No fees or expenses entered yet.", color = Look.soft, fontSize = 13.sp)
        shown.forEach { (m, t) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(3f)) { Text(m.title, color = Look.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    m.subjectID.takeIf { it.isNotEmpty() }?.let { Text(Engine.store.name(it), color = Look.soft, fontSize = 11.sp) } }
                Text(inr(t.feesDue), Modifier.weight(1.2f), color = Look.ink, fontSize = 13.sp)
                Text(inr(t.toRecover), Modifier.weight(1.4f), color = Look.ink, fontSize = 13.sp)
                Text(inr(t.feesPaid + t.recovered), Modifier.weight(1.2f), color = Look.greenText, fontSize = 13.sp)
                Text(inr(t.totalDue), Modifier.weight(1.2f), color = if (t.totalDue > 0) Look.redText else Look.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        ButtonBar {
            SoftBtn("Close") { onClose() }
            Btn("📄 PDF") {
                val lines = mutableListOf("Due from clients: ${money(due)} · Received: ${money(got)} · Case expenses: ${money(spent)}", "")
                shown.forEach { (m, t) -> lines += "• ${m.title}" + (m.subjectID.takeIf { it.isNotEmpty() }?.let { " (" + Engine.store.name(it) + ")" } ?: "") +
                    " — fees due ${money(t.feesDue)}, expenses to recover ${money(t.toRecover)}, received ${money(t.feesPaid + t.recovered)}, total due ${money(t.totalDue)}" }
                bg { PdfMaker.make("Legal", "Fee ledger", lines) }
            }
        }
    }
}
