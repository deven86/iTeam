package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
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

// Every record module from the phones on the PC (18 Dec 2026): Admissions & School, Shop & Khata, Tuition, Property &
// Rent, Clinic, Bills, Kids, Travel, Pet Care, Vendors, Procurement, My Home, Research, Farm, Lost & Found, Grievances,
// Marketing and Library — the same BizSpec records and events, so a change here shows on the phones and back.

object BizPc {
    /** Modules kept per company (as on the phones). */
    val byCompany = setOf("procurement", "vendors", "grievance", "admissions")
    fun color(sp: BizSpec) = sp.colors.map { Color(it) }
}

private fun Rec.whenMs(): Long? = due ?: date
private fun isDoneIn(sp: BizSpec, r: Rec) = sp.kind(r.kind)?.doneStatuses?.contains(r.status) == true
private fun dDiff(ms: Long) = Math.floorDiv(startOfDay(ms) - startOfDay(System.currentTimeMillis()), 86_400_000L).toInt()
private fun whenSay(ms: Long) = dDiff(ms).let { d -> when { d < -1 -> "${-d} days ago"; d == -1 -> "Yesterday"; d == 0 -> "Today"; d == 1 -> "Tomorrow"; else -> "in $d days" } }

/** The hub: every record module as a tile. */
@Composable
fun ModulesTab() {
    var open by remember { mutableStateOf(Nav.module ?: ShotStart.module) }
    // "Connected to" from another module opens one here.
    LaunchedEffect(Nav.moduleKey) { Nav.module?.let { open = it; Nav.module = null } }
    val tick by Engine.tick
    if (open == "sales") { WithConnected("crm") { Column { Row(Modifier.padding(start = 20.dp, top = 12.dp)) { SoftBtn("‹ Modules") { open = null } }; SalesTab() } }; return }
    if (open == "build") { WithConnected("build") { BuildTab { open = null } }; return }
    if (open == "stockpro") { WithConnected("stock") { StockTab { open = null } }; return }
    if (open == "activity") { ActivityTab { open = null }; return }
    if (open == "approvals") { ApprovalsTab { open = null }; return }
    if (open == "society") { WithConnected("society") { SocietyTab { open = null } }; return }
    if (open == "gym") { WithConnected("gym") { GymTab { open = null } }; return }
    if (open == "life") { WithConnected("care") { LifeTab { open = null } }; return }
    if (open == "survey") { WithConnected("survey") { SurveySafetyTab { open = null } }; return }
    if (open == "rooms") { RoomsGamesTab { open = null }; return }
    if (open == "personal") { PersonalTab { open = null }; return }
    if (open == "work") { WithConnected("meetings") { Column { Row(Modifier.padding(start = 20.dp, top = 12.dp)) { SoftBtn("‹ Modules") { open = null } }; WorkTab() } }; return }
    val sp = open?.let { BizSpecs.spec(it) }
    if (sp != null) { WithConnected(sp.module) { BizModuleTab(sp) { open = null } }; return }
    val counts = remember(tick) { Engine.store.bizList().filter { !it.deleted && it.parentID.isEmpty() }.groupBy { it.module }.mapValues { it.value.size } }
    var q by remember { mutableStateOf("") }
    val inboxN = rememberInboxCount()
    data class Tile(val id: String, val title: String, val sub: String, val icon: String, val colors: List<Color>)
    val specials = listOf(
        Tile("sales", "Sales & enquiries", "Leads, pipeline, quotes", "📈", listOf(Color(0xFF11998E), Color(0xFF38EF7D))),
        Tile("activity", "Activity", "Every change in your chats", "🔔", listOf(Color(0xFF654EA3), Color(0xFFEAAFC8))),
        Tile("approvals", "Approvals", if (inboxN > 0) "$inboxN waiting for you" else "Everything waiting on you", "✅", listOf(Color(0xFF11998E), Color(0xFF38EF7D))),
        Tile("work", "Meetings, polls & approvals", "Across all your chats", "🗳️", listOf(Color(0xFF4568DC), Color(0xFFB06AB3))),
        Tile("build", "Construction", "Projects, units, bookings, stock", "🏗️", listOf(Color(0xFF283C86), Color(0xFF45A247))),
        Tile("stockpro", "Stock Pro", "Stores, items, requirements, dead stock", "📦", listOf(Color(0xFFF7971E), Color(0xFFFF5E62))),
        Tile("society", "Society & apartments", "Flats, maintenance, visitors", "🏢", listOf(Color(0xFFDA4453), Color(0xFF89216B))),
        Tile("gym", "Gym & Training", "Members, plans, sessions", "🏋️", listOf(Color(0xFFF7971E), Color(0xFFFF5F6D))),
        Tile("life", "Events, Views & iLife Care", "Invites, posts, medicines", "🎉", listOf(Color(0xFFEE0979), Color(0xFFFF6A00))),
        Tile("survey", "Survey & Family Safety", "Surveys · Check In", "📋", listOf(Color(0xFF1D976C), Color(0xFF2F80ED))),
        Tile("rooms", "Rooms & Games", "Public rooms · X and O · Fluffy Fight", "💬", listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0))),
        Tile("personal", "My Day, Wallet & Mindfulness", "Today · documents · breathing", "☀️", listOf(Color(0xFFFFB75E), Color(0xFFED8F03))))
    val icons = mapOf("admissions" to "🎓", "bills" to "🧾", "clinic" to "🩺", "farm" to "🌾", "grievance" to "📣", "kids" to "🧒", "library" to "📚", "lostfound" to "🔎",
        "marketing" to "📢", "home" to "🏠", "petcare" to "🐾", "procurement" to "🛒", "rent" to "🔑", "research" to "🔬", "khata" to "🏪", "travel" to "✈️", "vendors" to "🤝",
        "tuition" to "✏️", "ledger" to "📒", "stock" to "📦", "hr" to "🧑‍💼")
    val tiles = specials + BizSpecs.all.filter { it.module != "legal" }.sortedBy { if (it.module == "admissions") "" else it.title }.map { s ->
        Tile(s.module, s.title, (s.parent?.plural ?: s.flat?.plural ?: "Entries") + " · ${counts[s.module] ?: 0}", icons[s.module] ?: "🧩", BizPc.color(s)) }
    val hiddenMods = PcPrefs.hiddenModules
    val shown = tiles.filter { it.id !in hiddenMods }.filter { q.isBlank() || it.title.contains(q, true) || it.sub.contains(q, true) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).enter(0)) {
                Title("Modules")
                Text("Everything from your phone's Module Store — free on the PC, and shared with your phones.", color = Look.soft, fontSize = 14.sp)
            }
            Field(q, { q = it }, "🔍  Find a module", Modifier.width(340.dp).enter(80))
        }
        Spacer(Modifier.height(24.dp))
        BoxWithConstraints {
            val cols = when { maxWidth > 1500.dp -> 5; maxWidth > 1100.dp -> 4; maxWidth > 760.dp -> 3; else -> 2 }
            Column {
                shown.chunked(cols).forEachIndexed { ri, row ->
                    Row(Modifier.padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        row.forEachIndexed { ci, t -> val src = remember(t.id) { MutableInteractionSource() }
                            Box(Modifier.weight(1f).height(150.dp).enter((ri * cols + ci) * 45).lift(src).background(Brush.linearGradient(t.colors))
                                .clickable(src, null) { open = t.id }.padding(20.dp)) {
                                Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.24f)), contentAlignment = Alignment.Center) { Text(t.icon, fontSize = 26.sp) }
                                Column(Modifier.align(Alignment.BottomStart)) {
                                    Text(t.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text(t.sub, color = Color.White.copy(alpha = 0.88f), fontSize = 12.5.sp, maxLines = 1)
                                }
                                Text("›", Modifier.align(Alignment.TopEnd), color = Color.White.copy(alpha = 0.8f), fontSize = 26.sp)
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (shown.isEmpty()) Text("No module matches “$q”.", color = Look.soft)
            }
        }
    }
}

@Composable
fun BizModuleTab(sp: BizSpec, onBack: () -> Unit) {
    val tick by Engine.tick
    val me = Engine.store.me
    val module = sp.module
    val all = remember(tick, module) { Engine.store.bizList(module).filter { !it.deleted } }
    val byCompany = module in BizPc.byCompany
    var allCos by remember(module) { mutableStateOf(Engine.store.pref("biz.allCompanies.$module", "1") == "1") }
    var companyID by remember { mutableStateOf(Engine.store.pref("activeCompanyID")) }
    val companies = remember(tick) { runCatching { Engine.sync.crmCompanies() }.getOrDefault(emptyList()) }
    val here = if (byCompany && !allCos) all.filter { it.parentID.isEmpty() && it.extra("company") == companyID }.map { it.id }.toSet() else null
    val mine = all.filter { it.subjectID != me || it.owner == me }.filter { here == null || (if (it.parentID.isEmpty()) it.id else it.parentID) in here }
    val shared = all.filter { it.subjectID == me && it.owner != me && it.parentID.isEmpty() }
    val parents = if (sp.parent != null) mine.filter { it.kind == sp.parent!!.id } else emptyList()
    val kids = mine.filter { it.parentID.isNotEmpty() }
    var open by remember(module) { mutableStateOf(ShotStart.record) }
    var query by remember(module) { mutableStateOf("") }
    var stage by remember(module) { mutableStateOf("Active") }
    var adding by remember(module) { mutableStateOf<BizKind?>(null) }
    var editing by remember(module) { mutableStateOf<Rec?>(null) }
    var classAct by remember(module) { mutableStateOf<String?>(null) }
    var institutes by remember(module) { mutableStateOf(false) }
    var quickBill by remember(module) { mutableStateOf(ShotStart.form == "qbill") }
    if (quickBill) QuickBillSheet(parents.filter { !it.deleted }) { quickBill = false }
    var grade by remember(module) { mutableStateOf("") }
    val now = System.currentTimeMillis()
    val upcoming = mine.filter { r -> r.kind != sp.parent?.id && sp.kind(r.kind)?.statuses?.isNotEmpty() == true && !isDoneIn(sp, r) && (r.whenMs()?.let { it < now + 7 * 86_400_000L } ?: false) }.sortedBy { it.whenMs() }
    val balance = if (sp.parent != null) parents.sumOf { p -> Biz.balance(sp, kids.filter { it.parentID == p.id }) } else Biz.balance(sp, mine)
    val school = module == "admissions"
    val grades = if (school) parents.map { it.extra("Standard / year") }.filter { it.isNotEmpty() }.distinct().sorted() else emptyList()
    val list = (if (sp.parent != null) parents + shared else mine).filter { r -> when (stage) { "Active" -> !isDoneIn(sp, r); "All" -> true; else -> r.status == stage } }
        .filter { grade.isEmpty() || it.extra("Standard / year") == grade }
        .filter { r -> query.isBlank() || listOf(r.title, r.s("subtitle"), r.s("phone"), r.s("notes"), r.extra("GR no."), r.extra("Roll no."), r.extra("Father's name"), r.extra("Mother's name"))
            .any { it.contains(query, true) } }
        .sortedWith(compareBy<Rec>({ isDoneIn(sp, it) }, { it.title.lowercase() }))

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(500.dp).fillMaxHeight().background(Look.t.list).padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { SoftBtn("‹ Modules") { onBack() }; Spacer(Modifier.width(10.dp)); Title(sp.title, Modifier.weight(1f)) }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SoftBtn("Report PDF") { bizReport(sp, if (sp.parent != null) parents else mine, kids) }
                Spacer(Modifier.width(8.dp)); SoftBtn("Excel (CSV)") { bizCsv(sp, mine, parents) }
                Spacer(Modifier.weight(1f))
                if (module == "khata") { Btn("🧾 Quick Bill") { quickBill = true }; Spacer(Modifier.width(8.dp)) }
                Btn("New " + ((sp.parent ?: sp.flat)?.label?.lowercase() ?: "entry")) { adding = sp.parent ?: sp.flat }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(sp.parent?.plural ?: sp.flat?.plural ?: "Entries", "${if (sp.parent != null) parents.count { !isDoneIn(sp, it) } else mine.size}", Look.accText, Modifier.weight(1f), 0) { stage = "Active" }
                StatTile("Next 7 days", "${upcoming.size}", Look.orange, Modifier.weight(1f), 50) { open = null }
                if (sp.balanceLabel.isNotEmpty()) StatTile(sp.balanceLabel, inr(balance), Look.green, Modifier.weight(1f), 100)
                if (school) StatTile("Enquiries", "${parents.count { it.status in listOf("Enquiry", "Registered", "Applied") }}", Look.red, Modifier.weight(1f), 150) { stage = "Enquiry" }
            }
            if (school) { Spacer(Modifier.height(14.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("🏫 Schools", Modifier.weight(1f)) { institutes = true }
                Pick("", listOf("" to "👥 Whole class…", "attendance" to "✓ Class attendance", "notice" to "📣 Notice", "homework" to "📚 Homework", "fee" to "₹ Fees", "promote" to "🎓 Results & promotion"), "",
                    Modifier.weight(1f)) { if (it.isNotEmpty()) classAct = it } } }
            Spacer(Modifier.height(14.dp))
            // 21 Dec 2026: trips as picture cards; click one to open it.
            if (module == "travel" && parents.isNotEmpty()) TripDeckPc(sp, parents.filter { !isDoneIn(sp, it) }.ifEmpty { parents }, kids) { open = it }
            Field(query, { query = it }, if (school) "🔍  Search name, GR no., roll no., parent" else "🔍  Search", Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            val sts = (sp.parent ?: sp.flat)?.statuses.orEmpty()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (byCompany) Pick("Company", listOf("*" to "All companies", "" to "Personal") + companies, if (allCos) "*" else companyID, Modifier.weight(1f)) { id ->
                    if (id == "*") { allCos = true; Engine.store.setPref("biz.allCompanies.$module", "1") }
                    else { allCos = false; companyID = id; Engine.store.setPref("activeCompanyID", id); Engine.store.setPref("biz.allCompanies.$module", "0") } }
                Pick("Status", (listOf("Active", "All") + sts).map { it to it }, stage, Modifier.weight(1f)) { stage = it }
                if (grades.isNotEmpty()) Pick("Class", (listOf("" to "All classes") + grades.map { it to it }), grade, Modifier.weight(1f)) { grade = it }
            }
            Spacer(Modifier.height(12.dp))
            if (list.isEmpty()) Text(if (all.isEmpty()) "Nothing here yet. Click New to add the first one." else "Nothing matches.", Modifier.padding(8.dp), color = Look.soft, fontSize = 13.sp)
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(list, key = { _, it -> it.id }) { i, r -> Box(Modifier.enter(minOf(i, 12) * 40)) { BizRow(sp, r, kids.filter { it.parentID == r.id }, r.id == open) { if (sp.parent != null) open = r.id else editing = r } } }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val r = open?.let { id -> (parents + shared).firstOrNull { it.id == id } ?: Engine.store.bizRec(id)?.takeIf { !it.deleted } }
            if (r != null && sp.parent != null) RecordDetail(sp, r, tick) { open = null }
            else BizDashboard(sp, mine, parents, kids, upcoming) { id -> if (sp.parent != null) open = id else editing = mine.firstOrNull { it.id == id } }
        }
    }
    adding?.let { k -> BizSheet(k, null, null, sp = sp) { id -> adding = null; if (id != null && k.id == sp.parent?.id) open = id } }
    editing?.let { r -> sp.kind(r.kind)?.let { k -> BizSheet(k, r, null, sp = sp) { editing = null } } }
    classAct?.let { a -> ClassSheet(sp, a, parents, kids, grade) { classAct = null } }
    if (institutes) InstitutesSheet { institutes = false }
}

@Composable
private fun BizRow(sp: BizSpec, r: Rec, kids: List<Rec>, selected: Boolean, onClick: () -> Unit) {
    val shared = r.owner != Engine.store.me
    val school = sp.module == "admissions"
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (selected) Look.accTint else Look.t.card).androidxClick(onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(r.title.ifEmpty { "?" }, 38); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(r.title.ifEmpty { sp.kind(r.kind)?.label ?: "(no name)" }, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = if (school) listOf(r.extra("Standard / year"), r.extra("Division").let { if (it.isEmpty()) "" else "Div $it" }, r.extra("Branch / stream"), r.extra("GR no.").let { if (it.isEmpty()) "" else "GR $it" }, r.s("subtitle").substringBefore(" (").substringBefore(" —"))
                else listOf(r.s("subtitle"), r.whenMs()?.let { dateText(it) } ?: "")
            Text((sub + listOf(if (r.subjectID.isNotEmpty() && !shared) "🔗 " + Engine.store.name(r.subjectID) else "", if (shared) "Managed by " + Engine.store.name(r.owner) else ""))
                .filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.status.isNotEmpty()) Row(Modifier.padding(top = 4.dp)) { Pill(r.status, if (isDoneIn(sp, r)) Look.greenText else Look.accText) }
        }
        val bal = if (sp.parent != null) Biz.balance(sp, kids) else if (r.amount != 0.0) r.amount else 0.0
        if (bal != 0.0) Text(inr(bal), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun BizDashboard(sp: BizSpec, mine: List<Rec>, parents: List<Rec>, kids: List<Rec>, upcoming: List<Rec>, open: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(BizPc.color(sp))).padding(20.dp)) {
            Text(sp.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(if (upcoming.isEmpty()) "All clear for the next 7 days" else "${upcoming.size} need attention this week", color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
        }
        Spacer(Modifier.height(14.dp))
        GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
            CardTitle("Needs attention — next 7 days (${upcoming.size})")
            if (upcoming.isEmpty()) Text("Nothing due.", color = Look.soft, fontSize = 13.sp)
            upcoming.take(30).forEach { r -> val p = parents.firstOrNull { it.id == r.parentID }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp)).androidxClick { open(p?.id ?: r.id) }.padding(6.dp)) {
                    Text(r.whenMs()?.let { dateText(it) + " · " + whenSay(it) } ?: "", Modifier.width(190.dp), color = if ((r.whenMs() ?: 0) < startOfDay(System.currentTimeMillis())) Look.redText else Look.soft, fontSize = 12.sp)
                    Text((sp.kind(r.kind)?.label ?: r.kind) + " · " + r.title.ifEmpty { "—" } + (if (r.amount != 0.0) " · " + inr(r.amount) else ""), Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                    Text(p?.title ?: "", Modifier.width(200.dp), color = Look.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } }
        } }
        Spacer(Modifier.height(14.dp))
        val charts = bizCharts(sp, mine, parents, kids)
        charts.chunked(2).forEachIndexed { i, row -> Row { row.forEachIndexed { j, ch -> if (j > 0) Spacer(Modifier.width(14.dp)); ChartCard(ch, Modifier.weight(1f), 100 * (i * 2 + j), 190) }
            if (row.size == 1) { Spacer(Modifier.width(14.dp)); Spacer(Modifier.weight(1f)) } }; Spacer(Modifier.height(14.dp)) }
    }
}

private fun bizCharts(sp: BizSpec, mine: List<Rec>, parents: List<Rec>, kids: List<Rec>): List<ChartData> {
    val out = mutableListOf<ChartData>()
    val main = sp.parent ?: sp.flat
    if (main != null && main.statuses.isNotEmpty()) { val base = if (sp.parent != null) parents else mine
        val used = main.statuses.filter { s -> base.any { it.status == s } }
        out += ChartData(ChartData.Kind.PIE, "${main.plural} by status", used, used.map { s -> base.count { it.status == s }.toDouble() }) }
    val months = (5 downTo 0).map { back -> java.util.Calendar.getInstance().apply { add(java.util.Calendar.MONTH, -back) } }
    val mName = SimpleDateFormat("MMM", Locale.getDefault())
    fun inMonth(ms: Long?, c: java.util.Calendar) = ms != null && java.util.Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(java.util.Calendar.YEAR) == c.get(java.util.Calendar.YEAR) && it.get(java.util.Calendar.MONTH) == c.get(java.util.Calendar.MONTH) }
    val money = (kids + mine).filter { sp.kind(it.kind)?.sign == 1 }
    if (money.isNotEmpty()) out += ChartData(ChartData.Kind.BAR, "Billed per month", months.map { mName.format(it.time) }, months.map { c -> money.filter { inMonth(it.whenMs() ?: it.created, c) }.sumOf { it.amount } })
    if (sp.module == "admissions") {
        val pays = kids.filter { it.kind == "payment" }
        out += ChartData(ChartData.Kind.BAR, "Fees received per month", months.map { mName.format(it.time) }, months.map { c -> pays.filter { inMonth(it.date ?: it.created, c) }.sumOf { it.amount } })
        val byClass = parents.filter { !isDoneIn(sp, it) }.groupBy { it.extra("Standard / year").ifEmpty { "Not set" } }.entries.sortedBy { it.key }.take(12)
        out += ChartData(ChartData.Kind.BAR, "Students by standard / year", byClass.map { it.key }, byClass.map { it.value.size.toDouble() })
        val att = kids.filter { it.kind == "attendance" }
        out += ChartData(ChartData.Kind.PIE, "Attendance (all records)", listOf("Present", "Absent", "Late", "Leave"), listOf("Present", "Absent", "Late", "Leave").map { s -> att.count { it.status == s }.toDouble() },
            colors = listOf(0xFF34C759, 0xFFFF3B30, 0xFFFF9500, 0xFF5856D6))
    }
    return out.filter { it.usable }
}

private fun bizReport(sp: BizSpec, parents: List<Rec>, kids: List<Rec>) {
    val school = sp.module == "admissions"
    val rows = parents.sortedBy { it.title.lowercase() }.map { p -> val ks = kids.filter { it.parentID == p.id }
        if (school) listOf(p.title, p.extra("Standard / year"), p.extra("Division"), p.extra("GR no."), p.status, listOf(p.extra("Father's name"), p.s("phone")).filter { it.isNotEmpty() }.joinToString(" · "), inr(Biz.balance(sp, ks)))
        else listOf(p.title, p.s("subtitle"), p.status, p.whenMs()?.let { dateText(it) } ?: "", inr(Biz.balance(sp, ks))) }
    val t = if (school) PdfTable(sp.parent?.plural ?: "Records", listOf("Name", "Std / year", "Div", "GR no.", "Stage", "Parent", "Fees due"), rows, listOf(3f, 1.3f, 0.7f, 1.1f, 1.4f, 3f, 1.2f), size = 8.5f, centre = false)
        else PdfTable(sp.parent?.plural ?: sp.flat?.plural ?: "Records", listOf("Name", "Details", "Status", "Date", sp.balanceLabel.ifEmpty { "Amount" }), rows, listOf(3f, 2.5f, 1.4f, 1.4f, 1.3f), size = 8.5f, centre = false)
    bg { val f = PdfMaker.make(sp.title, sp.title + " report", emptyList(), bizCharts(sp, parents, parents, kids), AColorOf(BizPc.color(sp).first()), qr = "iteam://open/" + sp.tab,
            tables = listOf(t), landscape = true, summary = listOf((sp.parent?.plural ?: "Records") to "${parents.size}", sp.balanceLabel.ifEmpty { "Total" } to inr(parents.sumOf { p -> Biz.balance(sp, kids.filter { it.parentID == p.id }) })))
        Toast.show("PDF saved: ${f.name}") }
}

private fun bizCsv(sp: BizSpec, mine: List<Rec>, parents: List<Rec>) {
    val main = sp.parent ?: sp.flat ?: return
    val extras = main.extras
    val rows = listOf(listOf("Name", "Details", "Phone", "Status", "Date", "Due", "Amount", "Notes") + extras) +
        (if (sp.parent != null) parents else mine).map { r -> listOf(r.title, r.s("subtitle"), r.s("phone"), r.status, r.date?.let { dateText(it) } ?: "", r.due?.let { dateText(it) } ?: "",
            if (r.amount != 0.0) r.amount.toString() else "", r.s("notes")) + extras.map { r.extra(it) } }
    val csv = rows.joinToString("\r\n") { r -> r.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" } }
    val f = java.io.File(java.io.File(Pc.dataDir, "Exports").apply { mkdirs() }, "${sp.title} ${SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(java.util.Date())}.csv".replace(Regex("[\\\\/:*?\"<>|]"), "-"))
    f.writeText("\uFEFF" + csv); runCatching { java.awt.Desktop.getDesktop().open(f) }; Toast.show("Saved: ${f.name}")
}

// ───────────────────────── One record ─────────────────────────

@Composable
private fun RecordDetail(sp: BizSpec, r: Rec, tick: Int, onClose: () -> Unit) {
    val me = Engine.store.me
    val owner = r.owner == me
    val kids = remember(tick, r.id) { Engine.store.bizList(sp.module).filter { it.parentID == r.id && !it.deleted } }
    var adding by remember(r.id) { mutableStateOf<BizKind?>(null) }
    var editing by remember(r.id) { mutableStateOf<Rec?>(null) }
    var editParent by remember(r.id) { mutableStateOf(false) }
    var confirmDelete by remember(r.id) { mutableStateOf(false) }
    val school = sp.module == "admissions"
    if (school) { Column(Modifier.fillMaxSize().slideIn(r.id).verticalScroll(rememberScrollState()).padding(24.dp)) {
        StudentPortal(sp, r, kids, { editParent = true }, onClose, { confirmDelete = true }, { k -> adding = sp.kind(k) }) { c -> editing = c }
        Spacer(Modifier.height(14.dp)); DocumentsCard(r, tick, sp.module); Spacer(Modifier.height(30.dp)) } }
    else Column(Modifier.fillMaxSize().slideIn(r.id).verticalScroll(rememberScrollState()).padding(24.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(BizPc.color(sp))).padding(20.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(r.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    listOf(r.s("subtitle"), r.s("phone")).filter { it.isNotEmpty() }.forEach { Text(it, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp) }
                }
                if (owner) { WBtn("Edit") { editParent = true }; Spacer(Modifier.width(6.dp)); WBtn("Delete") { confirmDelete = true }; Spacer(Modifier.width(6.dp)) }
                WBtn("Close") { onClose() }
            }
            Row(Modifier.padding(top = 10.dp)) {
                if (r.status.isNotEmpty()) WPill(r.status)
                val bal = Biz.balance(sp, kids); if (bal != 0.0) { Spacer(Modifier.width(6.dp)); WPill("${sp.balanceLabel}: ${inr(bal)}") }
                r.whenMs()?.let { Spacer(Modifier.width(6.dp)); WPill("📅 " + dateText(it)) }
            }
            if (r.s("notes").isNotEmpty()) Text(r.s("notes"), Modifier.padding(top = 8.dp), color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp)
            val facts = sp.parent?.extras.orEmpty().mapNotNull { x -> r.extra(x).takeIf { it.isNotEmpty() }?.let { x to it } }
            if (facts.isNotEmpty()) Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.14f)).padding(12.dp)) {
                facts.chunked(2).forEach { row -> Row(Modifier.padding(vertical = 3.dp)) { row.forEach { (k, v) ->
                    Text(k, Modifier.weight(0.75f), color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp); Text(v, Modifier.weight(1f), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                    if (row.size == 1) Spacer(Modifier.weight(1.75f)) } }
            }
            Text(if (!owner) "Managed by " + Engine.store.name(r.owner) else if (r.subjectID.isNotEmpty()) "🔗 Shared with ${Engine.store.name(r.subjectID)} — they see only their own records"
                else "Only on your devices — link the ${sp.clientWord.ifEmpty { "person" }} (Edit) to share with them", Modifier.padding(top = 10.dp), color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
        }
        if (school) { Spacer(Modifier.height(12.dp)); StudentPanel(sp, r, kids, owner) { k -> adding = sp.kind(k) } }
        // 21 Dec 2026: a trip belongs to me (Personal) or to one of my companies.
        if (sp.module == "travel") { Spacer(Modifier.height(12.dp)); WhosePc(r.extra("company"), owner && !r.deleted) { c ->
            val np = org.json.JSONObject(r.p.toString()); np.put("extra", (np.optJSONObject("extra") ?: org.json.JSONObject()).put("company", c)).put("at", SwiftDate.now())
            bg { Engine.sync.saveBiz(np, r.conv) } } }
        val can = sp.children.filter { owner || it.clientCanAdd }
        if (can.isNotEmpty() && !r.deleted) { Spacer(Modifier.height(14.dp)); Text("Add to this record", color = Look.soft, fontSize = 12.sp)
            Choice(can.map { it.id to "+ " + it.label }, "") { id -> adding = sp.kind(id) } }
        sp.children.forEach { k ->
            val list = kids.filter { it.kind == k.id }.filter { !(sp.module == "admissions" && it.kind == "teachernote" && !owner && it.s("subtitle") == School.STAFF_ONLY) }
                .sortedByDescending { it.whenMs() ?: it.created }
            if (list.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) { CardTitle("${k.plural} (${list.size})"); Spacer(Modifier.weight(1f)); if (owner || k.clientCanAdd) SoftBtn("Add") { adding = k } }
                list.take(if (k.id == "attendance") 20 else 200).forEach { c -> KindRow(k, c) { editing = c }; RecFilesPc(c) }
                if (k.id == "attendance" && list.size > 20) Text("…and ${list.size - 20} older days (see the Report PDF).", color = Look.soft, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        DocumentsCard(r, tick, sp.module)
        Spacer(Modifier.height(30.dp))
    }
    adding?.let { k -> BizSheet(k, null, r, sp = sp) { adding = null } }
    editing?.let { c -> sp.kind(c.kind)?.let { k -> BizSheet(k, c, r, sp = sp) { editing = null } } }
    if (editParent && sp.parent != null) BizSheet(sp.parent!!, r, null, sp = sp) { editParent = false }
    if (confirmDelete) Sheet("Delete “${r.title}”?", { confirmDelete = false }, 460) {
        Text("It stays visible as deleted to anyone it was shared with.", color = Look.ink)
        ButtonBar { SoftBtn("Cancel") { confirmDelete = false }; Btn("Delete", color = Look.red) { bg { Engine.sync.deleteBiz(r) }; confirmDelete = false; onClose() } }
    }
}

@Composable private fun WBtn(text: String, onClick: () -> Unit) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f)).androidxClick(onClick).padding(12.dp, 6.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}
@Composable private fun WPill(text: String) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f)).padding(10.dp, 4.dp), color = Color.White, fontSize = 12.sp)
}

@Composable
internal fun KindRow(k: BizKind, c: Rec, onClick: () -> Unit) {
    val done = k.doneStatuses.contains(c.status)
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).androidxClick(onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(c.title.ifEmpty { c.s("subtitle").ifEmpty { k.label } }, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOf(c.whenMs()?.let { dateText(it) + (if (!done && k.statuses.isNotEmpty()) " · " + whenSay(it) else "") } ?: "", if (c.title.isNotEmpty()) c.s("subtitle") else "",
                if (k.id == "marks") c.extra("Out of").let { if (it.isEmpty()) "" else "out of $it" } else "", c.s("notes").take(140)).filter { it.isNotEmpty() }.joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, color = Look.soft, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (c.amount != 0.0) { Text(if (k.id == "marks") SchoolPaper.fmtMarks(c.amount) else inr(c.amount), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp); Spacer(Modifier.width(8.dp)) }
        if (c.status.isNotEmpty()) Pill(c.status, when { c.status in listOf("Absent", "Fail", "Failed", "Not done") -> Look.redText; done -> Look.greenText
            (c.whenMs() ?: Long.MAX_VALUE) < startOfDay(System.currentTimeMillis()) -> Look.redText; else -> Look.accText })
    }
}

// ───────────────────────── School ─────────────────────────

/** Student at a glance with quick actions: register, attendance %, fees, mark sheet & fee statement, parent connect. */
@Composable
private fun StudentPanel(sp: BizSpec, s: Rec, kids: List<Rec>, owner: Boolean, add: (String) -> Unit) {
    val att = kids.filter { it.kind == "attendance" }
    val present = att.count { it.status in listOf("Present", "Late") }
    val fees = kids.filter { it.kind == "fee" }; val pays = kids.filter { it.kind == "payment" }
    val due = fees.filter { it.status == "Due" }.sumOf { it.amount }
    val kt = kids.count { it.kind == "kt" && it.status != "Cleared" }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("Attendance", if (att.isEmpty()) "—" else "${present * 100 / att.size}%", if (att.isNotEmpty() && present * 100 / att.size < 75) Look.red else Look.green, Modifier.weight(1f), 0) { add("attendance") }
        StatTile("Fees due", inr(due), if (due > 0) Look.orange else Look.green, Modifier.weight(1f), 50) { add("payment") }
        StatTile("Paid", inr(pays.sumOf { it.amount }), Look.accText, Modifier.weight(1f), 100)
        StatTile("KT pending", "$kt", if (kt > 0) Look.red else Look.soft, Modifier.weight(1f), 150)
    }
    Spacer(Modifier.height(10.dp))
    GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
        CardTitle("Student file")
        val x = { k: String -> s.extra(k) }
        listOf("Class" to listOf(s.s("subtitle"), x("Standard / year"), x("Division").let { if (it.isEmpty()) "" else "Div $it" }, x("Branch / stream"), x("Custom branch / course")).filter { it.isNotEmpty() }.joinToString(" · "),
            "GR no. · Roll no." to listOf(x("GR no."), x("Roll no.")).filter { it.isNotEmpty() }.joinToString(" · "), "Govt ID" to x("Govt ID (APAAR / PEN / Saral)"),
            "Board / university · affiliated · examining body" to listOf(x("Board / university"), x("Affiliated to"), x("Examining body")).filter { it.isNotEmpty() }.joinToString(" · "),
            "Father" to listOf(x("Father's name"), x("Father's phone")).filter { it.isNotEmpty() }.joinToString(" · "),
            "Mother" to listOf(x("Mother's name"), x("Mother's phone")).filter { it.isNotEmpty() }.joinToString(" · "),
            "Emergency contact" to listOf(x("Emergency contact name"), x("Emergency relation"), x("Emergency contact phone")).filter { it.isNotEmpty() }.joinToString(" · "),
            "Special notes" to x("Special notes (medical, allergy)")).filter { it.second.isNotEmpty() }.forEach { (k, v) ->
            Row(Modifier.padding(vertical = 2.dp)) { Text(k, Modifier.width(260.dp), color = Look.soft, fontSize = 12.sp); Text(v, color = if (k == "Special notes") Look.redText else Look.ink, fontSize = 13.sp) } }
        ButtonBar {
            if (owner && s.status in listOf("Enquiry", "Applied", "Selected", "Waitlisted", "Documents pending", "Test / interview"))
                Btn(if (s.status == "Enquiry") "Register the student" else "Admit") { bg { Engine.sync.saveBiz(JSONObject(s.p.toString()).put("status", if (s.status == "Enquiry") "Registered" else "Admitted"), s.conv) }; Toast.show("Saved") }
            if (owner && s.status == "Admitted") SoftBtn("Mark studying") { bg { Engine.sync.saveBiz(JSONObject(s.p.toString()).put("status", "Studying"), s.conv) } }
            SoftBtn("Mark sheet (PDF)") { markSheetPdf(s, kids) }
            SoftBtn("Fee statement (PDF)") { feeStatementPdf(s, kids) }
            if (s.subjectID.isNotEmpty()) SoftBtn("💬 Parent chat") { Nav.openChat(Engine.sync.directID(Engine.store.me, s.subjectID)) }
            if (owner) SoftBtn("🎓 Result / promote") { add("result") }
        }
        if (s.subjectID.isEmpty() && owner) Text("Connect a parent: Edit → link a contact. They then see attendance, homework, marks, fees and notices, and can raise grievances or feedback.",
            color = Look.soft, fontSize = 12.sp)
    } }
}

internal fun markSheetPdf(s: Rec, kids: List<Rec>) {
    val marks = kids.filter { it.kind == "marks" }
    val tables = marks.groupBy { it.title.ifEmpty { "Exam" } }.map { (exam, list) ->
        var got = 0.0; var max = 0.0
        val rows = list.sortedBy { it.s("subtitle") }.map { m -> val o = num(m.extra("Out of")); got += m.amount; max += o
            listOf(m.s("subtitle").ifEmpty { "Subject" }, SchoolPaper.fmtMarks(m.amount), if (o > 0) SchoolPaper.fmtMarks(o) else "", m.extra("Grade"), m.status) }
        PdfTable(exam, listOf("Subject", "Marks", "Out of", "Grade", "Result"), rows + listOf(listOf("Total", SchoolPaper.fmtMarks(got), if (max > 0) SchoolPaper.fmtMarks(max) else "",
            if (max > 0) "%.1f%%".format(got * 100 / max) else "", "")), listOf(3f, 1f, 1f, 1f, 1f), size = 10f, boldLast = true, statusColumn = 4,
            cellFill = { _, c, v -> if (c == 4 && v == "Fail") java.awt.Color(0xFF, 0xD0, 0xCC) else null })
    }
    val res = kids.filter { it.kind == "result" }.sortedBy { it.date ?: it.created }
    val resT = if (res.isEmpty()) emptyList() else listOf(PdfTable("Results", listOf("Standard / year", "Result", "Percentage / CGPA", "KT subjects", "Date"),
        res.map { listOf(it.title, it.status, it.extra("Percentage / CGPA"), it.extra("KT subjects"), it.date?.let { d -> dateText(d) } ?: "") }, listOf(1.6f, 1.6f, 1.2f, 2f, 1.2f), size = 10f))
    val head = SchoolPaper.head(s).filter { it.isNotBlank() }.drop(1)
    bg { val f = PdfMaker.make("Admissions", "Mark sheet — " + s.title, head + listOf("", "", "Class teacher: ______________          Principal: ______________"),
            color = java.awt.Color(0x00, 0x83, 0xB0), tables = tables + resT, company = s.extra("company").ifEmpty { null }); Toast.show("PDF saved: ${f.name}") }
}

internal fun feeStatementPdf(s: Rec, kids: List<Rec>) {
    val fees = kids.filter { it.kind == "fee" }.sortedBy { it.due ?: it.created }; val pays = kids.filter { it.kind == "payment" }.sortedBy { it.date ?: it.created }
    val t1 = PdfTable("Fees", listOf("Head", "For", "Amount", "Due", "Status"), fees.map { listOf(it.s("subtitle"), it.title, inr(it.amount), it.due?.let { d -> dateText(d) } ?: "", it.status) },
        listOf(1.4f, 2.4f, 1.2f, 1.2f, 1f), size = 10f, statusColumn = 4)
    val t2 = PdfTable("Payments", listOf("Date", "Amount", "Mode", "Receipt no."), pays.map { listOf((it.date ?: it.created).let { d -> dateText(d) }, inr(it.amount), it.s("subtitle"), it.s("notes")) },
        listOf(1.2f, 1.2f, 1f, 2f), size = 10f)
    val due = fees.filter { it.status == "Due" }.sumOf { it.amount }
    bg { val f = PdfMaker.make("Admissions", "Fee statement — " + s.title, SchoolPaper.head(s).filter { it.isNotBlank() }.drop(1), color = java.awt.Color(0x00, 0x83, 0xB0),
            tables = listOf(t1, t2), company = s.extra("company").ifEmpty { null },
            summary = listOf("Total fees" to inr(fees.sumOf { it.amount }), "Paid" to inr(pays.sumOf { it.amount }), "Due" to inr(due))); Toast.show("PDF saved: ${f.name}") }
}

/**
 * Whole-class actions: mark attendance for a class (admin or teacher), send a notice or homework to every student,
 * add a fee for the class, or enter results and promote everyone who passed.
 */
@Composable
private fun ClassSheet(sp: BizSpec, act: String, parents: List<Rec>, kids: List<Rec>, grade0: String, onClose: () -> Unit) {
    val students0 = parents.filter { !isDoneIn(sp, it) && it.status in listOf("Admitted", "Studying", "Registered") || it.status == "" }
    val grades = students0.map { it.extra("Standard / year") }.filter { it.isNotEmpty() }.distinct().sorted()
    var grade by remember { mutableStateOf(grade0) }
    val divs = students0.filter { grade.isEmpty() || it.extra("Standard / year") == grade }.map { it.extra("Division") }.filter { it.isNotEmpty() }.distinct().sorted()
    var div by remember { mutableStateOf("") }
    val students = students0.filter { (grade.isEmpty() || it.extra("Standard / year") == grade) && (div.isEmpty() || it.extra("Division") == div) }
        .sortedWith(compareBy({ it.extra("Roll no.").toIntOrNull() ?: Int.MAX_VALUE }, { it.title }))
    var date by remember { mutableStateOf(SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date())) }
    val marks = remember { mutableStateMapOf<String, String>() }
    var title by remember { mutableStateOf("") }; var subject by remember { mutableStateOf("") }; var notes by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }; var head by remember { mutableStateOf("Tuition") }
    var err by remember { mutableStateOf("") }
    val names = mapOf("attendance" to "Class attendance", "notice" to "Notice to the class", "homework" to "Homework for the class", "fee" to "Fee for the class", "promote" to "Results & promotion")
    Sheet(names[act] ?: "Class", onClose, 760) {
        Text("Class", color = Look.soft, fontSize = 12.sp); Choice(listOf("" to "All") + grades.map { it to it }, grade) { grade = it; div = "" }
        if (divs.isNotEmpty()) { Text("Division", color = Look.soft, fontSize = 12.sp); Choice(listOf("" to "All") + divs.map { it to it }, div) { div = it } }
        Text("${students.size} students", Modifier.padding(vertical = 6.dp), color = Look.ink, fontWeight = FontWeight.SemiBold)
        when (act) {
            "attendance" -> {
                Field(date, { date = it }, "Date dd-mm-yyyy", Modifier.width(200.dp))
                val day = parseDay(date)
                LaunchedEffect(grade, div, date) { students.forEach { st -> if (marks[st.id] == null) marks[st.id] = day?.let { d -> kids.firstOrNull { it.parentID == st.id && it.kind == "attendance" && it.date?.let { x -> startOfDay(x) } == startOfDay(d) }?.status } ?: "Present" } }
                Row { SoftBtn("All present") { students.forEach { marks[it.id] = "Present" } } }
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    students.forEach { st -> Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(st.extra("Roll no.").ifEmpty { "–" }, Modifier.width(40.dp), color = Look.soft, fontSize = 12.sp)
                        Text(st.title, Modifier.width(220.dp), color = Look.ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Choice(listOf("Present", "Absent", "Late", "Leave").map { it to it }, marks[st.id] ?: "Present") { marks[st.id] = it } } }
                }
            }
            "notice", "homework" -> {
                Field(title, { title = it }, if (act == "notice") "Notice (e.g. School closed on Monday)" else "Homework (e.g. Exercise 4.2)", Modifier.fillMaxWidth())
                if (act == "homework") { Spacer(Modifier.height(6.dp)); Field(subject, { subject = it }, "Subject", Modifier.fillMaxWidth()) }
                Spacer(Modifier.height(6.dp)); Field(date, { date = it }, if (act == "notice") "Date dd-mm-yyyy" else "Due dd-mm-yyyy", Modifier.width(200.dp))
                Spacer(Modifier.height(6.dp)); Field(notes, { notes = it }, "Details", Modifier.fillMaxWidth(), singleLine = false, minHeight = 70)
                Text("Each student gets it; a linked parent sees it in their app.", color = Look.soft, fontSize = 12.sp)
            }
            "fee" -> {
                Text("Fee head", color = Look.soft, fontSize = 12.sp); Choice(School.feeHeads.map { it to it }, head) { head = it }
                Field(title, { title = it }, "For (term 1, year 2026-27…)", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
                Row { Field(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, "Amount (₹) per student", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(date, { date = it }, "Due dd-mm-yyyy", Modifier.width(200.dp)) }
                Text("Added as Due for every student in the class. Payments received go into the school's Finance.", color = Look.soft, fontSize = 12.sp)
            }
            "promote" -> {
                Field(title, { title = it }, "Exam / year (e.g. Annual 2026-27)", Modifier.fillMaxWidth())
                Text("Pick each student's result. Passed / Promoted (and Promoted with KT) move them to the next standard or year automatically; the last year becomes Passed out.", color = Look.soft, fontSize = 12.sp)
                LaunchedEffect(grade, div) { students.forEach { if (marks[it.id] == null) marks[it.id] = "Promoted" } }
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    students.forEach { st -> Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(st.title, Modifier.width(200.dp), color = Look.ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(st.extra("Standard / year") + " → " + (School.next(st.s("subtitle"), st.extra("Standard / year")).ifEmpty { "Passed out" }), Modifier.width(150.dp), color = Look.soft, fontSize = 11.sp)
                        Choice(listOf("Promoted", "Promoted with KT (ATKT)", "Failed", "Detained / year down").map { it to it.substringBefore(" (") }, marks[st.id] ?: "Promoted") { marks[st.id] = it } } }
                }
            }
        }
        if (err.isNotEmpty()) Text(err, color = Look.redText, fontSize = 13.sp)
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Save for ${students.size}", enabled = students.isNotEmpty() && (act in listOf("attendance", "promote") || title.isNotBlank())) {
                val d = parseDay(date)
                if (d == null && act != "promote") { err = "Write the date like 25-12-2026."; return@Btn }
                if (act == "fee" && num(amount) <= 0) { err = "Enter the amount."; return@Btn }
                val list = students.toList(); val m = marks.toMap(); val t = title.trim(); val sub = subject.trim(); val n = notes.trim(); val a = num(amount); val h = head
                bg { list.forEach { st ->
                    val p = Biz.new("admissions", if (act == "promote") "result" else act, st.id).put("subjectID", st.subjectID)
                    when (act) {
                        "attendance" -> { val ex = kids.firstOrNull { it.parentID == st.id && it.kind == "attendance" && it.date?.let { x -> startOfDay(x) } == startOfDay(d!!) }
                            val q = ex?.p?.let { JSONObject(it.toString()) } ?: p.put("date", SwiftDate.from(d!! + 10 * 3_600_000L))
                            q.put("status", m[st.id] ?: "Present"); if (ex == null || ex.status != q.optString("status")) Engine.sync.saveBiz(q, st.conv) }
                        "notice" -> Engine.sync.saveBiz(p.put("title", t).put("date", SwiftDate.from(d!! + 10 * 3_600_000L)).put("notes", n), st.conv)
                        "homework" -> Engine.sync.saveBiz(p.put("title", t).put("subtitle", sub).put("due", SwiftDate.from(d!! + 10 * 3_600_000L)).put("status", "Assigned").put("notes", n), st.conv)
                        "fee" -> Engine.sync.saveBiz(p.put("subtitle", h).put("title", t).put("amount", a).put("due", SwiftDate.from(d!! + 10 * 3_600_000L)).put("status", "Due"), st.conv)
                        "promote" -> Engine.sync.saveBiz(p.put("title", st.extra("Standard / year").ifEmpty { t }).put("status", m[st.id] ?: "Promoted").put("notes", t)
                            .put("date", SwiftDate.now()).put("extra", JSONObject().put("Next standard / year", School.next(st.s("subtitle"), st.extra("Standard / year")))), st.conv)
                    } }
                    Toast.show("Saved for ${list.size} students") }
                onClose()
            } }
    }
}


/** 23 Dec 2026: a record's own attachments (a fee's receipt photos, a bill…), each opens on click. The PC did not
 *  show them at all. */
@Composable
fun RecFilesPc(r: com.jondhale.iteam.Rec) {
    val files = remember(r.id, r.p.optJSONArray("files")?.length() ?: 0) { com.jondhale.iteam.Att.list(r.p.optJSONArray("files")) }
    if (files.isEmpty()) return
    Column(Modifier.padding(start = 16.dp, bottom = 4.dp)) {
        files.forEach { att -> Text("📎 " + att.name, Modifier.androidxClick { Files.open(att) }.padding(vertical = 3.dp), color = Look.accText, fontSize = 13.sp) }
    }
}
