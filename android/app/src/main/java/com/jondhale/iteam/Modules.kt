package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

// Modules hub + the shared record engine screens (Khata, Tuition, Rent, Legal, Clinic, Bills, Kids, Travel, Pet Care).

fun specColors(s: BizSpec) = s.colors.map { Color(it) }

/** Small material icon for a module (the iPhone uses SF Symbols). */
fun moduleIcon(module: String) = when (module) {
    "khata" -> Icons.Default.CurrencyRupee
    "tuition" -> Icons.Default.School
    "rent" -> Icons.Default.House
    "legal" -> Icons.Default.Gavel
    "clinic" -> Icons.Default.LocalHospital
    "bills" -> Icons.Default.Receipt
    "kids" -> Icons.Default.ChildCare
    "travel" -> Icons.Default.Flight
    "petcare" -> Icons.Default.Pets
    "build" -> Icons.Default.Apartment
    "admissions" -> Icons.Default.HowToReg
    "vendors" -> Icons.Default.LocalShipping
    "procurement" -> Icons.Default.ShoppingCart
    "home" -> Icons.Default.Home
    "research" -> Icons.Default.Science
    "farm" -> Icons.Default.Agriculture
    "marketing" -> Icons.Default.Campaign
    "library" -> Icons.Default.MenuBook
    "lostfound" -> Icons.Default.TravelExplore
    "grievance" -> Icons.Default.ReportProblem
    else -> Icons.Default.Apps
}

@Composable
fun ModuleTile(title: String, sub: String, colors: List<Color>, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    ListItem(modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            Box(Modifier.size(44.dp).background(Brush.linearGradient(colors), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White)
            }
        },
        headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
        supportingContent = { Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis) })
}

@Composable
fun StatTiles(vararg tiles: Pair<String, String>) {
    // Violet card tiles (Dashboard.kt) — the first tile is highlighted.
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.forEachIndexed { i, (v, l) -> StatTile(l, v, Modifier.weight(1f).fillMaxHeight(), highlight = i == 0) }
    }
}

@Composable
fun SectionHeader(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) FilledTonalButton(onAction, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(tr(action)) }
    }
}

// MARK: - Hub

/** One tile on the Modules screen. */
private class HubTile(val title: String, val sub: String, val colors: List<Color>, val icon: androidx.compose.ui.graphics.vector.ImageVector, val go: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModulesHub(app: AppState, onBack: (() -> Unit)?, open: (Page) -> Unit) {
    val counts = remember(app.tick) { app.store.bizList().filter { !it.deleted }.groupingBy { it.module }.eachCount() }
    val projects = remember(app.tick) { app.store.buildList().count { it.bkind == "project" && !it.deleted } }
    val shown = remember(app.tick) { visibleModules(app.store) }
    Scaffold(topBar = { PremiumTopBar(tr("Modules"), onBack) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item {
                Text(tr("All modules are free on Android. They sync with iPhone and iPad through your chats."), Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Shortcuts first; then every module in alphabetical order (15 Dec 2026). Approvals, mini and Rooms
                // have no tile here: they are on the Chats screen already.
                ModuleTile(tr("My Dashboard"), "Your own numbers, lists and charts in one place", listOf(Color(0xFF5B5BF7), Color(0xFF00B4D8)), Icons.Default.Dashboard) { open(Page.MyDash) }
                ModuleTile(tr("Module Store"), if (PlayCut.medical) "Add Builder, Khata, Tuition, Rent, Legal and more — free" else "Add Builder, Khata, Tuition, Rent, Legal, Clinic and more — free", listOf(Color(0xFF5B5BF7), Color(0xFF00B4D8)), Icons.Default.Storefront) { open(Page.ModuleStore) }
                ModuleTile(tr("My Day"), "Everything due today in one list", listOf(Color(0xFFF7971E), Color(0xFFFFD200)), Icons.Default.WbSunny) { open(Page.MyDay) }
            }
            item {
                val tiles = ArrayList<HubTile>()
                tiles += HubTile(tr("Meetings"), "Agenda, attendance, polls, minutes", listOf(Color(0xFF3D6AE0), Color(0xFF00B4D8)), Icons.Default.Groups) { open(Page.Meetings) }
                if (!PlayCut.medical) tiles += HubTile(tr("Doctor & Patient"), "Prescriptions the patient accepts into Care", listOf(Color(0xFF11998E), Color(0xFF38EF7D)), Icons.Default.LocalHospital) { open(Page.Doctor) }
                tiles += HubTile(tr("Survey"), "Land, building, online and poll surveys", listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)), Icons.Default.Assignment) { open(Page.Survey) }
                tiles += HubTile(tr("Wallet"), "Your documents, only on this phone", listOf(Color(0xFF232526), Color(0xFF414345)), Icons.Default.Wallet) { open(Page.Wallet) }
                tiles += HubTile(tr("Mindfulness"), "Breathing timer and mindful minutes", listOf(Color(0xFF9C7CF4), Color(0xFF4F7A68)), Icons.Default.SelfImprovement) { open(Page.Mind) }
                tiles += HubTile(tr("Events"), "Invite, RSVP Going / Maybe / Can't", listOf(Color(0xFFFDC830), Color(0xFFF37335)), Icons.Default.Celebration) { open(Page.Events) }
                tiles += HubTile(tr("Family Safety"), "SOS with location, I'm safe, Check In", listOf(Color(0xFFFF416C), Color(0xFFB31217)), Icons.Default.Sos) { open(Page.Safety) }
                if (!PlayCut.medical) tiles += HubTile(tr("Care"), "Family medicines, Taken / Skip", listOf(Color(0xFF11998E), Color(0xFF38EF7D)), Icons.Default.MedicalServices) { open(Page.Care) }
                tiles += HubTile(tr("Fluffy Fight"), "Practice against the computer", listOf(Color(0xFF8E2DE2), Color(0xFFE0507F)), Icons.Default.SportsMma) { open(Page.Fight) }
                tiles += HubTile(tr("Business Tasks"), "Assign, accept, track", listOf(Color(0xFF11998E), Color(0xFF38EF7D)), Icons.Default.Checklist) { open(Page.TasksPage) }
                tiles += HubTile(tr("Nearby"), "People & businesses near you", listOf(Color(0xFF2193B0), Color(0xFF6DD5ED)), Icons.Default.NearMe) { open(Page.Nearby) }
                if ("attendance" in shown) tiles += HubTile(tr("Attendance"), "Punch in/out, leave, team register", listOf(Color(0xFF11998E), Color(0xFF38EF7D)), Icons.Default.Fingerprint) { open(Page.Attendance) }
                if ("finance" in shown) tiles += HubTile(tr("Finance"), "Income, expenses, dues, approvals", listOf(Color(0xFF2193B0), Color(0xFF6DD5ED)), Icons.Default.AccountBalanceWallet) { open(Page.Finance) }
                if ("crm" in shown) tiles += HubTile(tr("CRM"), "Leads, pipeline, quotes", listOf(Color(0xFFFF512F), Color(0xFFDD2476)), Icons.Default.Handshake) { open(Page.CRM) }
                if ("society" in shown) tiles += HubTile(tr("Society"), "Flats, bills, complaints, visitors", listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)), Icons.Default.Apartment) { open(Page.Societies) }
                if ("gym" in shown) tiles += HubTile(tr("Gym & Training"), "Sessions, memberships, payments", listOf(Color(0xFFF7971E), Color(0xFFFFD200)), Icons.Default.FitnessCenter) { open(Page.Gym) }
                if ("build" in shown) tiles += HubTile(tr("Builder & Infra"), if (projects > 0) "$projects projects" else "Projects, units, sales, stock, approvals, FSI", listOf(Color(0xFFF7971E), Color(0xFF8E2DE2)), moduleIcon("build")) { open(Page.Builder) }
                tiles += HubTile(tr("Stock & Inventory"), "Items, QR stickers, receive / issue, low stock", listOf(Color(0xFF1D976C), Color(0xFF93F9B9)), Icons.Default.Inventory2) { open(Page.Stock) }
                tiles += HubTile(tr("HR & Portfolio"), "People's files: terms, warnings, documents, tasks and attendance", listOf(Color(0xFF4568DC), Color(0xFFB06AB3)), Icons.Default.Badge) { open(Page.HR) }
                tiles += HubTile(tr("Roster"), "Half-hour work plan: day, week, month, year; accept, done, handover, close", listOf(Color(0xFF0F9B8E), Color(0xFF3A7BD5)), Icons.Default.DateRange) { open(Page.Roster) }
                BizSpecs.all.filter { it.module in shown }.forEach { s ->
                    val n = counts[s.module] ?: 0
                    tiles += HubTile(tr(s.title), if (n > 0) "$n records" else (s.parent?.plural ?: s.children.first().plural), specColors(s), moduleIcon(s.module)) { open(Page.BizModule(s.module)) }
                }
                val order = java.text.Collator.getInstance().apply { strength = java.text.Collator.PRIMARY }
                tiles.sortedWith { a, b -> order.compare(a.title, b.title) }.forEach { t -> ModuleTile(t.title, t.sub, t.colors, t.icon, t.go) }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

// MARK: - Module home (dashboard first)

private fun Rec.whenMs(): Long? = due ?: date
private fun isDone(spec: BizSpec, r: Rec) = spec.kind(r.kind)?.doneStatuses?.contains(r.status) == true

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BizModuleScreen(app: AppState, module: String, onBack: (() -> Unit)?, open: (Page) -> Unit) {
    val spec = BizSpecs.spec(module) ?: return
    val me = app.store.me
    val all = remember(app.tick) { app.store.bizList(module).filter { !it.deleted } }
    // Procurement and Vendors are kept per company, like CRM and Attendance.
    var lawPro by remember { mutableStateOf(LawPro.on) }
    // Legal (Law Pro) can show one company's matters, or every matter as before.
    var lawAll by remember { mutableStateOf(app.store.pref("biz.allCompanies.$module", "1") == "1") }
    var showInstitutes by remember { mutableStateOf(false) }
    // School: all companies by default (records made before 18 Dec 2026 have no company), or one school's students.
    val byCompany = module in listOf("procurement", "vendors", "grievance") || ((module == "legal" && lawPro || module == "admissions") && !lawAll)
    var companyID by remember { mutableStateOf(app.store.pref("activeCompanyID")) }
    val companies = remember(app.tick) { app.sync.crmCompanies() }
    var moving by remember { mutableStateOf<Rec?>(null) }
    val here = if (byCompany) all.filter { it.parentID.isEmpty() && it.extra("company") == companyID }.map { it.id }.toSet() else emptySet()
    val mine = all.filter { it.subjectID != me || it.owner == me }.filter { !byCompany || (if (it.parentID.isEmpty()) it.id else it.parentID) in here }
    val shared = all.filter { it.subjectID == me && it.owner != me }
    val parents = if (spec.parent != null) mine.filter { it.kind == spec.parent.id } else emptyList()
    val now = System.currentTimeMillis()
    val week = now + 7 * 86_400_000L
    val upcoming = mine.filter { r -> r.kind != spec.parent?.id && !isDone(spec, r) && (r.whenMs()?.let { it < week } ?: false) }.sortedBy { it.whenMs() }
    val balance = if (spec.parent != null) parents.sumOf { p -> Biz.balance(spec, mine.filter { it.parentID == p.id }) } else Biz.balance(spec, mine)
    var adding by remember { mutableStateOf<BizKind?>(null) }
    var editing by remember { mutableStateOf<Rec?>(null) }
    // Law (17 Dec 2026): a hearing closed from "Next 7 days" — 0 next date, 1 order passed + next date, 2 order passed + case closed.
    var hearingAct by remember { mutableStateOf<Triple<Rec, Rec, Int>?>(null) }
    var orderFor by remember { mutableStateOf<Pair<Rec, Rec>?>(null) }
    // Library: the ISBN just scanned (starts the new-book form), and the shelf whose label was scanned.
    var newISBN by remember { mutableStateOf("") }
    var libShelf by remember { mutableStateOf("") }
    val words = BizRole.both[module]
    var role by remember { mutableStateOf(app.store.pref("biz.role.$module", "")) }
    fun setRole(r: String) { role = r; app.store.setPref("biz.role.$module", r) }

    Scaffold(topBar = { TopAppBar(title = { Text(spec.title) }, navigationIcon = { onBack?.let { b -> IconButton(b) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } } },
        // A module that shows one company reports and charts that company only (they used to cover every company,
        // so the numbers did not match the list on the screen).
        actions = { PdfButton(spec.title, "${spec.title} report", charts = { ModuleCharts.biz(app, spec, if (byCompany) mine else null) }, qr = "iteam://open/" + spec.tab) { ReportText.biz(app, spec, if (byCompany) mine else null) } }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { newISBN = ""; adding = spec.parent ?: spec.flat }, icon = { Icon(Icons.Default.Add, null) },
                text = { Text("New ${(spec.parent ?: spec.flat)?.label?.lowercase() ?: "entry"}") }, modifier = Modifier.semantics { contentDescription = "New ${(spec.parent ?: spec.flat)?.label?.lowercase() ?: "entry"}" })
        }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            // Order (9 Dec redesign): what needs attention first, then the list; set-up choices sit at the end once made.
            item {
                // Hero card in the module's colours (same feel as Tasks): big curves, white stats.
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(specColors(spec))).padding(18.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                                Icon(moduleIcon(spec.module), null, tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(tr(ModuleGuides.tagline[module] ?: spec.title), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall, lineHeight = 16.sp)
                                Text(if (upcoming.isEmpty()) tr("All clear for the next 7 days") else "${upcoming.size} " + tr(if (upcoming.size == 1) "needs attention this week" else "need attention this week"),
                                    color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf((if (spec.parent != null) "${parents.size}" else "${mine.size}") to (spec.parent?.plural ?: spec.flat?.plural ?: "Entries"),
                                money(balance) to spec.balanceLabel,
                                (if (spec.module == "legal") money(mine.filter { it.kind == "expense" && it.status == "To recover" && !it.deleted }.sumOf { it.amount }) else "") to (if (spec.module == "legal") tr("Expenses to recover") else ""),
                                "${upcoming.size}" to tr("Next 7 days"))
                                .filter { it.second.isNotEmpty() }      // a module without money (Lost & Found, Grievances) showed a bare "₹0"
                                .forEach { (v, l) ->
                                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.18f)).padding(10.dp)) {
                                    Text(v, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    // Two lines: "Due from client" and "Expenses to recover" were cut to "Due from" and "Expenses to".
                                    Text(tr(l), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelSmall, maxLines = 2, lineHeight = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
            if (byCompany || (module == "legal" && lawPro) || module == "admissions") item {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp).horizontalScroll(rememberScrollState())) {
                    if (module == "legal" || module == "admissions") FilterChip(lawAll, { lawAll = true; app.store.setPref("biz.allCompanies.$module", "1") }, { Text(tr("All companies")) }, Modifier.padding(end = 6.dp))
                    (listOf("" to tr("Personal")) + companies).forEach { (id, name) ->
                        FilterChip((module !in listOf("legal", "admissions") || !lawAll) && companyID == id, {
                            companyID = id; app.store.setPref("activeCompanyID", id)
                            if (module == "legal" || module == "admissions") { lawAll = false; app.store.setPref("biz.allCompanies.$module", "0") }
                        }, { Text(name) }, Modifier.padding(end = 6.dp))
                    }
                }
            }
            if (module == "admissions") item {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton({ showInstitutes = true }) { Text("🏫 " + tr("Schools & institutes")) }
                    Spacer(Modifier.width(8.dp)); Text(tr("Classes, fees, class teacher, roster"), style = MaterialTheme.typography.bodySmall) }
            }
            if (words != null && role.isEmpty() && mine.isEmpty()) item {
                // "Who are you here?" — both-sides modules (advocate / client, landlord / tenant…). Change any time.
                Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(if (role.isEmpty()) tr("Who are you here?") else tr("I'm here as"), fontWeight = FontWeight.SemiBold)
                        // Wraps to a second line: with long words ("Teacher / classes", "School / college") the last
                        // choice was squeezed into a sliver with one letter per line.
                        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("pro" to words.first, "client" to words.second, "self" to "Just me").forEach { (tag, label) ->
                                FilterChip(role == tag, { setRole(tag) }, { Text(tr(label)) })
                            }
                        }
                        if (role == "client") Text(tr("Records managed for you are at the top. You can still add your own hearings, documents and notes."),
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            if (module == "legal" && role != "client" && !lawPro) item {
                // Law Pro switch: the simple module stays as it is until this is on.
                Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("⚖️ " + tr("Law Pro"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Switch(lawPro, { LawPro.set(app.store, it); lawPro = it; app.tick++ })
                        }
                        Text(tr(if (lawPro) "On: full matter sheet, deadlines & limitation, orders, cause list, companies and analysis."
                                else "Turn on for the full matter sheet (case no., CNR, bench, parties, sections), deadlines & limitation, orders and the daily cause list."),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (lawPro) TextButton({ open(Page.LawDiary) }) { Text("📅 " + tr("Cause list & diary")) }
                    }
                }
            }
            item { GuideCard(app, module, ModuleGuides.steps[module].orEmpty(), hasData = mine.isNotEmpty()) }
            if (module == "library") item {
                LibraryScanCard(app, parents, libShelf, { libShelf = it }, open) { isbn -> newISBN = isbn; adding = spec.parent }
            }
            if (module == "khata" && role != "client") item {
                var bill by remember { mutableStateOf(false) }
                FilledTonalButton({ bill = true }, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(50)) { Text("🛒 " + tr("Counter sale (new bill)")) }
                if (bill) QuickBillScreen(app, parents.filter { !it.deleted }) { bill = false }
            }
            // Law Pro: today's cause list is one tap away (it used to sit inside the settings card).
            if (module == "legal" && lawPro && role != "client") item {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) { ActionPill(Icons.Default.CalendarMonth, "Cause list & diary") { open(Page.LawDiary) } }
            }
            if (module == "procurement") item { ReqInbox(app, listOf(0), "Stock requirements to approve", open, companyID) }
            if (module == "vendors") item { ReqInbox(app, listOf(1, 3), "Stock requirements: vendor & delivery", open, companyID) }
            if (upcoming.isNotEmpty() && module == "legal") {
                // Law: grouped like a diary — dates gone by (need the next date), today, tomorrow, later this week.
                val groups = upcoming.groupBy { r -> r.whenMs()?.let { dayDiff(it) }?.let { d -> when { d < 0 -> 0; d == 0 -> 1; d == 1 -> 2; else -> 3 } } ?: 3 }
                listOf(0 to "Date passed — add the next date", 1 to "Today", 2 to "Tomorrow", 3 to "Later this week").forEach { (g, label) ->
                    val list = groups[g].orEmpty()
                    if (list.isNotEmpty()) {
                        item(key = "lg$g") { SectionHeader(tr(label) + " (${list.size})") }
                        items(list.take(8), key = { "u" + it.id }) { r ->
                            val parent = mine.firstOrNull { it.id == r.parentID }
                            if (r.kind == "hearing" && parent != null)
                                HearingSwipe({ hearingAct = Triple(r, parent, 0) }, { orderFor = r to parent }) { BizRow(spec, r, parent.title) { open(Page.BizParent(module, parent.id)) } }
                            else BizRow(spec, r, parent?.title) { if (parent != null) open(Page.BizParent(module, parent.id)) else editing = r }
                        }
                    }
                }
            } else if (upcoming.isNotEmpty()) {
                item { SectionHeader(tr("Needs attention")) }
                items(upcoming.take(8), key = { "u" + it.id }) { r ->
                    val parent = mine.firstOrNull { it.id == r.parentID }
                    BizRow(spec, r, parent?.title) { if (parent != null) open(Page.BizParent(module, parent.id)) else editing = r }
                }
            }
            if (spec.parent != null) {
                // Trips as swipe cards with their display picture (21 Dec 2026).
                if (module == "travel" && parents.isNotEmpty()) item(key = "tripdeck") {
                    val covers = remember(app.tick) { app.sync.albumCovers() }
                    val trips = parents.sortedByDescending { it.whenMs() ?: it.created }
                    SwipeDeck(trips, 300) { p -> TripCoverCard(app, spec, p, mine.filter { it.parentID == p.id }, covers[p.id], Modifier.fillMaxSize()) { open(Page.BizParent(module, p.id)) } }
                }
                item { SectionHeader(spec.parent.plural) }
                if (parents.isEmpty()) item {
                    Column {
                        Empty("No ${spec.parent.plural.lowercase()} yet. Tap New to add one.")
                        val sc = rememberCoroutineScope()
                        OutlinedButton({ app.run(sc) { BizDemo.create(app.sync, spec) } }, Modifier.padding(horizontal = 16.dp)) { Text(tr("Try a demo")) }
                    }
                }
                items(parents.filter { libShelf.isEmpty() || it.extra(LibraryQR.SHELF_KEY).trim() == libShelf }.sortedBy { it.title.lowercase() }, key = { it.id }) { p ->
                    val bal = Biz.balance(spec, mine.filter { it.parentID == p.id })
                    val kidsOf = mine.count { it.parentID == p.id }
                    RowCard({ open(Page.BizParent(module, p.id)) }) {
                        Avatar(p.title.ifEmpty { "?" }, 44, photo = if (p.subjectID.isNotEmpty()) app.store.photoOf(p.subjectID) else "")
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.title.ifEmpty { "(no name)" }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(p.s("subtitle"), if (p.subjectID.isNotEmpty()) "🔗 ${app.store.name(p.subjectID)}" else "", if (kidsOf > 0) "$kidsOf " + tr("entries") else "")
                                .filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            if (p.status.isNotEmpty()) Row(Modifier.padding(top = 3.dp)) { StatusPill(tr(p.status), spec.parent.doneStatuses.contains(p.status)) }
                        }
                        if (bal != 0.0) Text(money(bal), fontWeight = FontWeight.Bold)
                        if (byCompany) IconButton({ moving = p }) { Icon(Icons.Default.Business, tr("Move to company"), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                item { SectionHeader(spec.flat?.plural ?: "Entries") }
                if (mine.isEmpty()) item { Empty(tr("Nothing here yet. Tap New to add one.")) }
                items(mine.sortedWith(compareBy({ isDone(spec, it) }, { it.whenMs() ?: Long.MAX_VALUE })), key = { it.id }) { r -> BizRow(spec, r, null) { editing = r } }
            }
            items(ModuleCharts.biz(app, spec, if (byCompany) mine else null), key = { "ch" + it.title }) { ChartCard(it) }
            if (shared.isNotEmpty()) {
                item { SectionHeader(tr("Shared with me")) }
                val tops = shared.filter { it.parentID.isEmpty() || shared.none { s -> s.id == it.parentID } }
                items(tops, key = { "s" + it.id }) { r ->
                    ListItem(modifier = Modifier.clickable { open(Page.BizParent(module, if (r.kind == spec.parent?.id) r.id else r.parentID.ifEmpty { r.id })) },
                        headlineContent = { Text(r.title.ifEmpty { spec.kind(r.kind)?.label ?: "" }) },
                        supportingContent = { Text("Managed by ${app.store.name(r.owner)}") })
                }
            }
            if ((words != null && role.isNotEmpty()) || (module == "legal" && lawPro && role != "client")) item { SectionHeader(tr("Settings for this module")) }
            if (words != null && role.isNotEmpty()) item {
                // "Who are you here?" — both-sides modules (advocate / client, landlord / tenant…). Change any time.
                Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(if (role.isEmpty()) tr("Who are you here?") else tr("I'm here as"), fontWeight = FontWeight.SemiBold)
                        // Wraps to a second line: with long words ("Teacher / classes", "School / college") the last
                        // choice was squeezed into a sliver with one letter per line.
                        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("pro" to words.first, "client" to words.second, "self" to "Just me").forEach { (tag, label) ->
                                FilterChip(role == tag, { setRole(tag) }, { Text(tr(label)) })
                            }
                        }
                        if (role == "client") Text(tr("Records managed for you are at the top. You can still add your own hearings, documents and notes."),
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            if (module == "legal" && role != "client" && lawPro) item {
                // Law Pro switch: the simple module stays as it is until this is on.
                Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("⚖️ " + tr("Law Pro"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Switch(lawPro, { LawPro.set(app.store, it); lawPro = it; app.tick++ })
                        }
                        Text(tr(if (lawPro) "On: full matter sheet, deadlines & limitation, orders, cause list, companies and analysis."
                                else "Turn on for the full matter sheet (case no., CNR, bench, parties, sections), deadlines & limitation, orders and the daily cause list."),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (lawPro) TextButton({ open(Page.LawDiary) }) { Text("📅 " + tr("Cause list & diary")) }
                    }
                }
            }
            // "Who are you here?" once the module has records: a small row at the end, not a big card on top.
            if (words != null && role.isEmpty() && mine.isNotEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(tr("Who are you here?"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("pro" to words.first, "client" to words.second, "self" to "Just me").forEach { (tag, label) -> FilterChip(false, { setRole(tag) }, { Text(tr(label)) }) }
                    }
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }
    // A new matter, customer, supplier… opens straight away, ready for its first entry.
    if (showInstitutes) SchoolInstitutesDialog(app) { showInstitutes = false }
    adding?.let { k -> BizEditor(app, spec, k, null, null, onSaved = { id -> if (k.id == spec.parent?.id && id.isNotEmpty()) open(Page.BizParent(module, id)) },
        presetExtra = if (newISBN.isEmpty()) emptyMap() else mapOf("ISBN" to newISBN)) { adding = null } }
    moving?.let { r ->
        AlertDialog(onDismissRequest = { moving = null }, title = { Text(tr("Move to company")) }, text = {
            Column { (listOf("" to tr("Personal")) + companies).forEach { (id, name) ->
                TextButton({
                    val np = JSONObject(r.p.toString()); np.put("extra", (np.optJSONObject("extra") ?: JSONObject()).put("company", id)).put("at", SwiftDate.now())
                    moving = null; app.bg { app.sync.saveBiz(np, r.conv) }
                }) { Text((if (r.extra("company") == id) "✓ " else "") + name) }
            } }
        }, confirmButton = { PlainButton({ moving = null }) { Text(tr("Cancel")) } })
    }
    editing?.let { r -> BizEditor(app, spec, spec.kind(r.kind) ?: return@let, r, null) { editing = null } }
    orderFor?.let { (r, p) ->
        AlertDialog(onDismissRequest = { orderFor = null }, title = { Text(tr("Order passed")) },
            text = { Text(tr("Attach the order (and any other documents) on the next screen.")) },
            confirmButton = { TextButton({ orderFor = null; hearingAct = Triple(r, p, 1) }) { Text(tr("Next date")) } },
            dismissButton = { TextButton({ orderFor = null; hearingAct = Triple(r, p, 2) }) { Text(tr("Case closed"), color = MaterialTheme.colorScheme.error) } })
    }
    hearingAct?.let { (r, p, mode) ->
        BizEditor(app, spec, spec.kind("hearing") ?: return@let, r, p, presetStatus = "Done",
            presetNotes = when (mode) { 0 -> "Today: "; 1 -> "Order passed: "; else -> "Order passed — case closed: " }, closesParent = mode == 2) { hearingAct = null }
    }
}

@Composable
fun Empty(text: String) = EmptyCard(text)

@Composable
private fun BizRow(spec: BizSpec, r: Rec, parentTitle: String?, onClick: () -> Unit) {
    val k = spec.kind(r.kind)
    val whenMs = r.due ?: r.date
    val done = isDone(spec, r)
    val overdue = !done && whenMs != null && whenMs < System.currentTimeMillis() && r.due != null
    // 13 Dec 2026 (Android redesign, Law Pro first): each kind has its own icon and colour, like the iPhone.
    val kc = kindLook(spec.module, r.kind)
    // A hearing whose date has gone by but is still "Upcoming": it needs its next date.
    val passed = !done && whenMs != null && r.due == null && dayDiff(whenMs) < 0 && spec.module == "legal" && r.kind == "hearing"
    RowCard(onClick) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(kc?.let { listOf(it.second, it.second.copy(alpha = 0.75f)) } ?: specColors(spec).map { it.copy(alpha = 0.9f) })), contentAlignment = Alignment.Center) {
            Icon(kc?.first ?: moduleIcon(spec.module), null, Modifier.size(20.dp), tint = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(listOfNotNull(k?.label, parentTitle).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(r.title.ifEmpty { r.s("notes").ifEmpty { k?.label ?: "" } }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.kind == "comment") Text(Store.opened()?.name(r.owner).orEmpty() + (if (r.s("subtitle") == LegalMoney.TEAM_ONLY) " · " + tr("Team only") else ""),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                whenMs?.let { Text((if (overdue || passed) "⚠️ " else "📅 ") + dateText(it), style = MaterialTheme.typography.labelSmall,
                    color = if (overdue || passed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(6.dp))
                    if (!done) { DayChip(it); Spacer(Modifier.width(6.dp)) } }
                if (passed) StatusPill(tr("Add next date"), false, warn = true)
                else if (r.status.isNotEmpty()) StatusPill(tr(r.status), done)
            }
        }
        if (r.amount != 0.0) Text(money(r.amount), fontWeight = FontWeight.Bold, color = if (r.amount < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}

/** A rounded, lightly raised row used across the record modules. */
@Composable
fun RowCard(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    // Rows rise in once and press down under the finger.
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val appearP = appearProgress()
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp).appear(appearP).pressScale(source).clip(RoundedCornerShape(20.dp))
        .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), onClick = onClick),
        shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** Icon and colour for a kind of entry (hearing, deadline, order, fee…). Null = the module's own. */
fun kindLook(module: String, kind: String): Pair<androidx.compose.ui.graphics.vector.ImageVector, Color>? = when (kind) {
    "hearing" -> Icons.Default.Gavel to Color(0xFF4F46E5)
    "deadline" -> Icons.Default.HourglassTop to Color(0xFFEA580C)
    "order" -> Icons.Default.Description to Color(0xFF0D9488)
    "fee", "payment", "paid", "received" -> Icons.Default.CurrencyRupee to Color(0xFF16A34A)
    "expense", "bill" -> Icons.Default.ReceiptLong to Color(0xFFDC2626)
    "comment", "note" -> Icons.Default.ChatBubble to Color(0xFF64748B)
    // Procurement and Vendors (13 Dec redesign)
    "quote", "rate" -> Icons.Default.RequestQuote to Color(0xFF2563EB)
    "approval" -> Icons.Default.Verified to Color(0xFF7C3AED)
    "po", "wo" -> Icons.Default.ShoppingCart to Color(0xFF0891B2)
    "delivery", "challan" -> Icons.Default.LocalShipping to Color(0xFFD97706)
    "contract" -> Icons.Default.Handshake to Color(0xFF4F46E5)
    "rating" -> Icons.Default.Star to Color(0xFFEAB308)
    "request" -> Icons.Default.Assignment to Color(0xFF0D9488)
    // Tuition and Clinic (13 Dec redesign)
    "attendance" -> Icons.Default.CheckCircle to Color(0xFF0D9488)
    "homework" -> Icons.Default.MenuBook to Color(0xFF7C3AED)
    "appointment" -> Icons.Default.Event to Color(0xFF2563EB)
    "visit", "visitnote", "note_visit" -> Icons.Default.MedicalServices to Color(0xFF0D9488)
    "prescription", "rx" -> Icons.Default.Medication to Color(0xFFDB2777)
    "test", "report", "lab" -> Icons.Default.Science to Color(0xFF7C3AED)
    "doc", "document" -> Icons.Default.AttachFile to Color(0xFF7C3AED)
    else -> null
}

/** Whole days from today to that date (negative = gone by). */
fun dayDiff(ms: Long): Int {
    val c = java.util.Calendar.getInstance()
    fun start(t: Long) = c.apply { timeInMillis = t; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
    return Math.round((start(ms) - start(System.currentTimeMillis())) / 86_400_000.0).toInt()
}

/** "Today", "Tomorrow", "In 3 days", "2 days ago", coloured by how near it is. */
@Composable
fun DayChip(ms: Long) {
    val d = dayDiff(ms)
    val (t, c) = when {
        d == 0 -> tr("Today") to Color(0xFFDC2626)
        d == 1 -> tr("Tomorrow") to Color(0xFFEA580C)
        d in 2..6 -> tr("In") + " $d " + tr("days") to Color(0xFF2563EB)
        d < 0 -> "${-d} " + tr(if (d == -1) "day ago" else "days ago") to Color(0xFF64748B)
        else -> return
    }
    Text(t, Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 1.dp),
        color = c, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
}

@Composable
fun StatusPill(text: String, done: Boolean, warn: Boolean = false) {
    val c = if (warn) Color(0xFFDC2626) else if (done) Color(0xFF22C55E) else Brand
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.13f)).padding(horizontal = 8.dp, vertical = 2.dp),
        color = c, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

// MARK: - Parent detail (customer, student, tenant, matter, patient, child, trip, pet)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BizParentScreen(app: AppState, module: String, id: String, onBack: () -> Unit, open: (Page) -> Unit = {}) {
    val spec = BizSpecs.spec(module) ?: return
    val me = app.store.me
    val parent = remember(app.tick) { app.store.bizRec(id) }
    val kids = remember(app.tick) { app.store.bizList(module).filter { it.parentID == id && !it.deleted } }
    val owner = parent == null || parent.owner == me
    var adding by remember { mutableStateOf<BizKind?>(null) }
    var editing by remember { mutableStateOf<Rec?>(null) }
    var editParent by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Scaffold(topBar = {
        TopAppBar(title = { Text(tr(spec.parent?.label ?: spec.title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { onBack?.let { b -> IconButton(b) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } } },
            actions = {
                if (owner && parent != null) {
                    IconButton({ editParent = true }) { Icon(Icons.Default.Edit, "Edit") }
                    IconButton({ confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete") }
                }
            })
    }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            // A trip opens with its display picture; "Change picture" puts a photo in its album (21 Dec 2026).
            if (parent != null && module == "travel") item(key = "tripcover") {
                val cover = remember(app.tick) { app.sync.albumCovers()[id] }
                if (cover != null) TripCoverCard(app, spec, parent, kids, cover, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).height(220.dp), null)
                CoverActions(app, id, parent.conv, parent.title, open)
                WhoseRow(app, parent.extra("company"), parent.owner == app.store.me && !parent.deleted) { c ->
                    val np = JSONObject(parent.p.toString()); np.put("extra", (np.optJSONObject("extra") ?: JSONObject()).put("company", c)).put("at", SwiftDate.now())
                    app.bg { app.sync.saveBiz(np, parent.conv) }
                }
            }
            if (parent != null) item {
                // Hero card in the module's colours.
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(specColors(spec))).padding(18.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(parent.title.ifEmpty { "?" }, 52, photo = if (parent.subjectID.isNotEmpty()) app.store.photoOf(parent.subjectID) else "")
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(parent.title, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                listOf(parent.s("subtitle"), parent.s("phone")).filter { it.isNotEmpty() }.forEach { Text(it, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (parent.status.isNotEmpty()) HeroPill(tr(parent.status))
                            parent.whenMs()?.let { Spacer(Modifier.width(6.dp)); HeroPill("📅 " + dateText(it)) }
                            val bal = Biz.balance(spec, kids)
                            if (bal != 0.0) { Spacer(Modifier.width(6.dp)); HeroPill("${spec.balanceLabel}: ${money(bal)}") }
                        }
                        if (parent.s("notes").isNotEmpty()) Text(parent.s("notes"), Modifier.padding(top = 8.dp), color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodySmall)
                        // Sheet details as a tidy two-column grid (label · value), not loose "Label: value" lines.
                        val facts = spec.parent?.extras.orEmpty().mapNotNull { x -> parent.extra(x).takeIf { it.isNotEmpty() }?.let { x to it } }
                        if (facts.isNotEmpty()) Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.12f)).padding(10.dp)) {
                            facts.forEach { (k, v) -> Row(Modifier.padding(vertical = 2.dp)) {
                                Text(tr(k), Modifier.weight(0.42f), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
                                Text(v, Modifier.weight(0.58f), color = Color.White, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            } }
                        }
                        if (!owner) Text(tr("Managed by") + " " + app.store.name(parent.owner), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                        else if (parent.subjectID.isNotEmpty()) Text("🔗 " + tr("Shared with") + " ${app.store.name(parent.subjectID)} — " + tr("they see only their own records"), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            // Law: the next date in court, or a clear nudge when there is none (13 Dec 2026 redesign).
            if (parent != null && module == "legal" && !parent.deleted) item(key = "disposed") {
                LawDisposeCard(app, parent, kids.filter { it.kind == "hearing" }, owner)
            }
            if (parent != null && module == "legal" && !parent.deleted && parent.status != "Disposed") item(key = "nextdate") {
                val hearings = kids.filter { it.kind == "hearing" && !it.deleted }
                val next = hearings.filter { (it.whenMs() ?: 0L) >= System.currentTimeMillis() - 86_400_000L && dayDiff(it.whenMs() ?: 0L) >= 0 }.minByOrNull { it.whenMs() ?: Long.MAX_VALUE }
                val last = hearings.filter { (it.whenMs() ?: 0L) > 0 && dayDiff(it.whenMs()!!) < 0 }.maxByOrNull { it.whenMs() ?: 0L }
                val c = if (next != null) Color(0xFF4F46E5) else Color(0xFFDC2626)
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(c.copy(alpha = 0.10f))
                    .clickable { if (next != null) editing = next else adding = spec.children.firstOrNull { it.id == "hearing" } }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Gavel, null, tint = c)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(if (next != null) tr("Next date") + ": " + dateText(next.whenMs()!!) else tr("Next date awaited"), fontWeight = FontWeight.Bold, color = c)
                        Text(if (next != null) next.title.ifEmpty { tr("Hearing") } else last?.let { tr("Last date") + " " + dateText(it.whenMs()!!) + " — " + tr("tap to add the next date") } ?: tr("Tap to add the first hearing"),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    next?.whenMs()?.let { DayChip(it) }
                }
                // Every date of the matter on one sheet, oldest first: for the client or a senior (15 Dec 2026).
                if (hearings.isNotEmpty()) Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Hearing history (PDF)"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    PdfButton(spec.title, tr("Hearing history") + " — " + parent.title) {
                        listOf(parent.title, listOf(parent.s("subtitle"), parent.extra("Case number"), parent.extra("CNR"), parent.extra("Court / bench")).filter { it.isNotEmpty() }.joinToString(" · "), "") +
                            hearings.sortedBy { it.whenMs() ?: 0L }.map { h ->
                                "• " + listOf(h.whenMs()?.let { dateText(it) } ?: "—", h.title.ifEmpty { tr("Hearing") }, tr(h.status), h.s("notes")).filter { it.isNotEmpty() }.joinToString("  ·  ")
                            }
                    }
                }
            }
            // School (18 Dec 2026): class, GR no., parents and emergency contact at a glance; mark sheet and fee statement as PDFs.
            if (parent != null && module == "admissions" && !parent.deleted) item(key = "school") { StudentPortalCard(app, parent, kids) }
            // Order (9 Dec redesign): the entries of the record first; money, sharing, team, papers and links after them.
            if (parent != null && module == "procurement" && !parent.deleted && (owner || parent.subjectID != me)) item(key = "procitems") { ProcItemsCard(app, parent, kids, owner) }
            if (parent != null && module == "procurement") item { QuoteCompareCard(app, kids.filter { it.kind == "quote" && !it.deleted }, parent.owner == app.store.me) }
            // One row to add anything (hearing, fee, bill, quotation): kinds with nothing in them are no longer listed as empty sections.
            if (parent != null && !parent.deleted) item(key = "addrow") {
                val can = spec.children.filter { owner || it.clientCanAdd }
                if (can.isNotEmpty()) Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    Text(tr("Add to this record"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp, bottom = 6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState())) { can.forEach { k -> ActionPill(Icons.Default.Add, k.label) { adding = k } } }
                }
            }
            spec.children.forEach { k ->
                val isClient = parent != null && parent.subjectID == me && parent.owner != me
                val list = kids.filter { it.kind == k.id && (!isClient || module != "legal" || LegalMoney.clientCanSee(it)) }.sortedByDescending { it.whenMs() ?: it.created }
                val canAdd = owner || k.clientCanAdd
                if (list.isNotEmpty()) {
                    item(key = "h" + k.id) { SectionHeader(tr(k.plural) + " (${list.size})", if (canAdd) "Add" else null) { adding = k } }
                    items(list, key = { it.id }) { r -> BizRow(spec, r, null) { editing = r }; RecFiles(app, r) }
                }
            }
            if (parent != null && module == "legal" && !parent.deleted) item(key = "legalmoney") {
                LegalMoneyCard(if (parent.subjectID == me && parent.owner != me) kids.filter { LegalMoney.clientCanSee(it) } else kids, app, if (parent.owner == me) parent else null)
                (parent.subjectID == me && parent.owner != me).let { cl -> LegalPapersCard(app, parent, if (cl) kids.filter { LegalMoney.clientCanSee(it) } else kids, isClient = cl) }
            }
            if (parent != null && module == "legal") item { LawShareCard(app, parent, kids) }
            if (parent != null && module == "legal" && !parent.deleted) item { LawTeamCard(app, parent, open) }
            // Case file: documents in folders, visible to the owner, team and the linked client.
            if (parent != null) item(key = "docs") { DocumentsSection(app, module, parent, canAdd = true) }
            if (parent != null) item(key = "trail") {
                TrailBlock(app, "biz:$id", parent.title, parent.conv, null)
                LedgerBlock(app, "biz:$id", parent.title, parent.conv, if (module in listOf("procurement", "vendors", "legal", "grievance", "travel")) parent.extra("company") else "", cancelled = parent.status.contains("cancel", true))
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
    adding?.let { k -> BizEditor(app, spec, k, null, parent) { adding = null } }
    editing?.let { r ->
        val k = spec.kind(r.kind)
        if (k != null) {
            if (r.owner == me || owner) BizEditor(app, spec, k, r, parent) { editing = null }
            else ClientAnswer(app, k, r) { editing = null }
        }
    }
    if (editParent && parent != null && spec.parent != null) BizEditor(app, spec, spec.parent, parent, null) { editParent = false }
    if (confirmDelete && parent != null) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Delete “${parent.title}”?") },
        text = { Text(tr("It stays visible as deleted to anyone it was shared with.")) },
        confirmButton = { TextButton({ confirmDelete = false; app.run(scope) { app.sync.deleteBiz(parent) }; onBack() }) { Text(tr("Delete")) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text(tr("Cancel")) } })
}

/** The linked client answers (approval, e-vakalatnama, homework, agreement) — or just views it. */
@Composable
private fun ClientAnswer(app: AppState, k: BizKind, r: Rec, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDone, title = { Text(r.title.ifEmpty { k.label }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(k.label, style = MaterialTheme.typography.labelMedium)
                if (r.amount != 0.0) Text(money(r.amount), fontWeight = FontWeight.Bold)
                r.whenMs()?.let { Text(dateText(it)) }
                if (r.status.isNotEmpty()) Text(tr("Status") + ": " + tr(r.status))
                if (r.s("notes").isNotEmpty()) Text(r.s("notes"), Modifier.padding(top = 6.dp))
                Text("Managed by ${app.store.name(r.owner)}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
                if (k.clientAnswers) {
                    OutlinedTextField(note, { note = it }, label = { Text(tr("Note (optional)")) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    k.statuses.drop(1).forEach { s ->
                        Button({ app.run(scope) { app.sync.saveBiz(JSONObject(r.p.toString()).put("status", s).put("notes", note.ifBlank { r.s("notes") }), r.conv) }; onDone() },
                            Modifier.fillMaxWidth().padding(top = 6.dp), enabled = r.status != s) { Text(tr(s)) }
                    }
                }
            }
        },
        confirmButton = { PlainButton(onDone) { Text(tr("Close")) } })
}

// MARK: - Editor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BizEditor(app: AppState, spec: BizSpec, kind: BizKind, existing: Rec?, parent: Rec?, onSaved: (String) -> Unit = {}, presetExtra: Map<String, String> = emptyMap(),
              presetStatus: String? = null, presetNotes: String = "", closesParent: Boolean = false, onDone: () -> Unit) {
    val p0 = remember { existing?.p?.let { JSONObject(it.toString()) } ?: Biz.new(spec.module, kind.id, parent?.id ?: "") }
    val values = remember { mutableStateMapOf<BK, String>().apply {
        BK.values().forEach { k -> put(k, if (k == BK.amount) p0.optDouble("amount", 0.0).let { if (it == 0.0 || it.isNaN()) "" else (if (it % 1.0 == 0.0) "%.0f".format(it) else "$it") } else p0.optString(k.name)) }
        if (get(BK.status).isNullOrEmpty() && kind.statuses.isNotEmpty()) put(BK.status, kind.statuses.first())
        // Law (17 Dec 2026): closing a hearing from "Next 7 days" — Done, and the notes start with what it is.
        if (presetStatus != null) put(BK.status, presetStatus)
        if (presetNotes.isNotEmpty()) put(BK.notes, presetNotes + (get(BK.notes).orEmpty().let { if (it.isEmpty()) "" else "\n" + it }))
    } }
    // Law: a hearing closed with "Order passed" takes the order and other documents (filed under the case's Documents).
    val hearingPapers = spec.module == "legal" && kind.id == "hearing" && presetNotes.isNotEmpty() && parent != null
    val orderPapers = remember { mutableStateListOf<android.net.Uri>() }
    var nextExact by remember { mutableStateOf<Long?>(null) }
    var pickNext by remember { mutableStateOf(false) }
    val dates = remember { mutableStateMapOf<BK, Long?>().apply { put(BK.date, p0.optDoubleOrNull("date")?.let { SwiftDate.toMillis(it) }); put(BK.due, p0.optDoubleOrNull("due")?.let { SwiftDate.toMillis(it) }) } }
    // 19 Dec 2026: the school's own extra student details and fee details (Set up → custom fields) show on these forms.
    fun customFor(companyID: String): List<String> = if (spec.module != "admissions") emptyList() else SchoolSetup.of(app.sync.attCompany(companyID)).let { sc ->
        when (kind.id) { "applicant" -> SchoolDocs.studentFields(sc); "fee", "payment" -> SchoolDocs.feeFields(sc); else -> emptyList() } }.filter { it !in kind.extras }
    val extras = remember { mutableStateMapOf<String, String>().apply {
        val cid = p0.optJSONObject("extra")?.optString("company").orEmpty().ifEmpty { parent?.extra("company").orEmpty() }
        (kind.extras + customFor(cid)).forEach { x -> put(x, p0.optJSONObject("extra")?.optString(x)?.takeIf { it.isNotEmpty() } ?: presetExtra[x] ?: "") } } }
    fun formX(): List<String> = kind.extras + customFor(if (kind.id == "applicant") extras["company"].orEmpty() else parent?.extra("company").orEmpty())
    var subject by remember { mutableStateOf(p0.optString("subjectID")) }
    // School: a class teacher (not the owner or an admin) fills only the details the school chose.
    val isStudent = spec.module == "admissions" && kind.id == "applicant"
    val canAll = !isStudent || app.sync.schoolCanEditAll(existing)
    val teacherFields = remember { SchoolSetup.teacherFields(SchoolSetup.of(app.sync.attCompany(existing?.extra("company") ?: ""))) }
    if (isStudent) remember { listOf("company", SchoolSetup.CLASS_ID, SchoolSetup.CLASS_TEACHER).forEach { k -> if (extras[k] == null) extras[k] = p0.optJSONObject("extra")?.optString(k) ?: "" }; 0 }
    var pickDate by remember { mutableStateOf<BK?>(null) }
    var pickPerson by remember { mutableStateOf(false) }
    // Law: the court from the list for a country, my own saved courts, or typed.
    var pickCourt by remember { mutableStateOf(false) }
    val courtInExtra = "Court / bench" in kind.extras
    // Law: the paper of a new Order — filed under Documents → "Orders & judgments" on Save, which tells the case team.
    val orderPaper = spec.module == "legal" && kind.id == "order" && existing == null && parent != null
    val papers = remember { mutableStateListOf<android.net.Uri>() }
    val ctxE = androidx.compose.ui.platform.LocalContext.current
    val pickPapers = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris -> papers.addAll(uris.take(10 - papers.size)) }
    val pickOrder = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris -> orderPapers.addAll(uris.take(10 - orderPapers.size)) }
    // Legal: marking a hearing Done / Adjourned offers the next date and adds the next hearing with the last outcome.
    var nextDays by remember { mutableIntStateOf(if (closesParent) 0 else 14) }
    val wasClosed = existing?.status in listOf("Done", "Adjourned")
    val hearingDone = spec.module == "legal" && kind.id == "hearing" && values[BK.status] in listOf("Done", "Adjourned") && !wasClosed
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = onDone, title = { Text((if (existing == null) "New " else "Edit ") + kind.label.lowercase()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                // ✨ Scan & fill (20 Dec 2026): a paper's title, amount, dates, status, notes and extra details into this form.
                ScanButton(app, remember(kind.id) { ScanFill.bizSpec(spec, kind) }) { o ->
                    o.str("title")?.let { values[BK.title] = it }; o.str("subtitle")?.let { values[BK.subtitle] = it }; o.str("phone")?.let { values[BK.phone] = it }
                    o.amountText("amount")?.let { values[BK.amount] = it }; o.str("status")?.let { values[BK.status] = it }; o.str("notes")?.let { values[BK.notes] = it }
                    o.date("date")?.let { dates[BK.date] = it }; o.date("due")?.let { dates[BK.due] = it }
                    kind.extras.forEach { x -> o.str("x:$x")?.let { extras[x] = it } }
                }
                if (spec.module == "grievance" && existing != null && !existing.deleted) GrievanceTransfer(app, existing, onDone)
                if (hearingDone) {
                    FormLabel("Next hearing")
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        listOf(0 to "None", 7 to "+7 days", 14 to "+14 days", 21 to "+21 days", 30 to "+30 days", 60 to "+60 days").forEach { (d, l) ->
                            FilterChip(nextDays == d && nextExact == null, { nextDays = d; nextExact = null }, { Text(tr(l)) }, Modifier.padding(end = 6.dp)) }
                        FilterChip(nextExact != null, { pickNext = true }, { Text(nextExact?.let { dateText(it) } ?: tr("Pick a date")) })
                    }
                    if (nextDays > 0) Text(dateText(System.currentTimeMillis() + nextDays * 86_400_000L) + " — " + tr("you can change the exact date in the new hearing"), style = MaterialTheme.typography.bodySmall)
                }
                if (spec.module == "legal" && kind.id == "case") OutlinedButton({ pickCourt = true }, Modifier.padding(bottom = 4.dp)) { Text("🏛️ " + tr("Pick the court")) }
                if (spec.module == "library" && kind.id == "book") BookScanBlock(values, extras, if (existing == null) presetExtra["ISBN"] ?: "" else "")
                if (isStudent && canAll) StudentPlacement(app, extras, values, existing == null)
                if (!canAll) Text(tr("You are the class teacher: you can fill the details the school chose for teachers."), style = MaterialTheme.typography.bodySmall)
                kind.fields.filter { canAll }.forEach { f ->
                    when (f.key) {
                        BK.date, BK.due -> PickRow(f.label, dates[f.key]?.let { dateText(it) } ?: tr("No date")) { pickDate = f.key }
                        BK.status -> if (kind.statuses.isNotEmpty()) {
                            FormLabel(f.label)
                            FlowRow { kind.statuses.forEach { s -> FilterChip(values[BK.status] == s, { values[BK.status] = s }, label = { Text(tr(s)) }, modifier = Modifier.padding(end = 4.dp)) } }
                        } else OutlinedTextField(values[f.key] ?: "", { values[f.key] = it }, label = { Text(f.label) }, modifier = Modifier.fillMaxWidth())
                        else -> if (f.options.isNotEmpty()) {
                            FormLabel(f.label)
                            FlowRow { f.options.forEach { o -> FilterChip(values[f.key] == o, { values[f.key] = o }, label = { Text(tr(o)) }, modifier = Modifier.padding(end = 4.dp)) } }
                        } else OutlinedTextField(values[f.key] ?: "", { values[f.key] = it }, label = { Text(f.label) },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), singleLine = f.key != BK.notes, maxLines = if (f.key == BK.notes) 5 else 1,
                            keyboardOptions = if (f.key == BK.amount) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                                else if (f.key == BK.phone) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
                                else androidx.compose.foundation.text.KeyboardOptions.Default)
                    }
                    // Law: what the date is for, one tap (15 Dec 2026). Typing something else still works.
                    if (f.key == BK.title && spec.module == "legal" && kind.id == "hearing") {
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            LawRead.purposes.forEach { pz -> FilterChip(values[BK.title] == pz, { values[BK.title] = pz }, label = { Text(tr(pz)) }, modifier = Modifier.padding(end = 4.dp)) }
                        }
                    }
                    if (f.key == BK.date && spec.module == "legal" && kind.id == "hearing" && values[BK.status] == "Upcoming") {
                        val others = dates[BK.date]?.let { LawRead.sameDay(app.store, it, parent?.id ?: existing?.parentID ?: "") } ?: emptyList()
                        if (others.isNotEmpty()) NoteCard("⚠️ " + tr("You also have other hearings on this day:") + "\n" + others.joinToString("\n"), warn = true, inset = false)
                    }
                }
                formX().filter { canAll || it in teacherFields }.forEach { x -> OutlinedTextField(extras[x] ?: "", { extras[x] = it }, label = { Text(x) }, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), singleLine = true) }
                if (hearingPapers) {
                    OutlinedButton({ runCatching { pickOrder.launch(arrayOf("*/*")) } }, Modifier.padding(top = 6.dp)) { Text("📎 " + tr("Attach the order") + (if (orderPapers.isEmpty()) "" else " (${orderPapers.size})")) }
                    OutlinedButton({ runCatching { pickPapers.launch(arrayOf("*/*")) } }) { Text("📎 " + tr("Other documents") + (if (papers.isEmpty()) "" else " (${papers.size})")) }
                    Text(tr("Filed under the case's Documents, and everyone on the case is told."), style = MaterialTheme.typography.bodySmall)
                }
                if (orderPaper) {
                    OutlinedButton({ runCatching { pickPapers.launch(arrayOf("*/*")) } }, Modifier.padding(top = 6.dp)) { Text("📎 " + tr("Attach the order paper") + (if (papers.isEmpty()) "" else " (${papers.size})")) }
                    Text(tr("On Save it is also filed under Documents → Orders & judgments, and everyone on the case is told."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (kind.linkable && parent == null && canAll)
                    PickRow("Link to an iTeam contact", if (subject.isEmpty()) tr("Not linked — they would see their own records") else app.store.name(subject), icon = Icons.Default.Link) { pickPerson = true }
            }
        },
        confirmButton = {
            TextButton({
                val p = p0
                BK.values().forEach { k ->
                    when (k) {
                        BK.amount -> p.put("amount", num(values[k] ?: ""))
                        BK.date, BK.due -> { val d = dates[k]; if (d != null) p.put(k.name, SwiftDate.from(d)) else p.remove(k.name) }
                        else -> p.put(k.name, (values[k] ?: "").trim())
                    }
                }
                if (formX().isNotEmpty()) {
                    // Only this form's own boxes are rewritten: whatever else is kept there (the company, the person it is
                    // filed under) stays. Replacing the whole thing took an edited vendor or matter out of its company.
                    val x = p.optJSONObject("extra") ?: JSONObject()
                    (if (isStudent) formX() + listOf("company", SchoolSetup.CLASS_ID, SchoolSetup.CLASS_TEACHER) else formX()).filter { canAll || it in teacherFields }
                        .forEach { k -> val v = (extras[k] ?: "").trim(); if (v.isEmpty()) x.remove(k) else x.put(k, v) }
                    p.put("extra", x)
                }
                // A new vendor or purchase belongs to the company chosen at the top of the module. So does a new matter
                // when Law Pro shows one company (with "All companies" showing it starts without one, as on iPhone).
                val ownCompany = spec.module in listOf("procurement", "vendors", "grievance") ||
                    (spec.module == "admissions" && app.store.pref("biz.allCompanies.admissions", "1") != "1") ||
                    (spec.module == "legal" && LawPro.on && app.store.pref("biz.allCompanies.legal", "1") != "1")
                if (existing == null && parent == null && ownCompany && p.optJSONObject("extra")?.optString("company").isNullOrEmpty())
                    p.put("extra", (p.optJSONObject("extra") ?: JSONObject()).put("company", app.store.pref("activeCompanyID")))
                val conv: String
                if (parent != null) { p.put("subjectID", parent.subjectID); conv = parent.conv }
                else { if (canAll) p.put("subjectID", subject); val fb = if (subject.isNotEmpty() && canAll) app.sync.directID(app.store.me, subject) else existing?.conv ?: ""
                    conv = if (spec.module == "admissions") app.sync.schoolConv(p, fb) else fb }
                val nextAt = nextExact ?: (System.currentTimeMillis() + nextDays * 86_400_000L)
                val next = if (hearingDone && (nextDays > 0 || nextExact != null) && !closesParent) Biz.new(spec.module, kind.id, p.optString("parentID")).put("subjectID", p.optString("subjectID"))
                    .put("title", p.optString("title")).put("status", "Upcoming").put("date", SwiftDate.from(nextAt))
                    .put("notes", "Last hearing " + (dates[BK.date]?.let { dateText(it) } ?: "") + " (" + (values[BK.status] ?: "") + ")" + (values[BK.notes].orEmpty().trim().let { if (it.isEmpty()) "" else ": $it" })) else null
                val toFile = if (orderPaper || hearingPapers) papers.toList() else emptyList()
                val orders = if (hearingPapers) orderPapers.toList() else emptyList()
                val closeCase = if (closesParent && parent != null) spec.parent?.doneStatuses?.firstOrNull()?.takeIf { it != parent.status } else null
                val orderName = "Order " + (dates[BK.date]?.let { dateText(it) } ?: "") + (p.optString("title").let { if (it.isEmpty()) "" else " — $it" })
                val orderDate = dates[BK.date]; val orderNotes = p.optString("notes")
                app.run(scope) {
                    app.sync.saveBiz(p, conv); if (next != null) app.sync.saveBiz(next, conv)
                    if (closeCase != null && parent != null) app.sync.saveBiz(JSONObject(parent.p.toString()).put("status", closeCase), parent.conv)
                    orders.forEachIndexed { i, u ->
                        val pr = Media.file(ctxE.applicationContext, u)
                        app.sync.docSave("legal", parent!!.id, parent.owner, parent.conv, if (orders.size > 1) "$orderName (${i + 1})" else orderName, "Orders & judgments", orderDate, orderNotes, pr.att, files = mapOf(pr.blob))
                    }
                    toFile.forEachIndexed { i, u ->
                        val pr = Media.file(ctxE.applicationContext, u)
                        app.sync.docSave("legal", parent!!.id, parent.owner, parent.conv, (if (hearingPapers) "Hearing papers " + (orderDate?.let { dateText(it) } ?: "") else orderName) + (if (toFile.size > 1) " (${i + 1})" else ""),
                            if (hearingPapers) "Other" else "Orders & judgments", orderDate, orderNotes, pr.att, files = mapOf(pr.blob))
                    }
                }
                onDone()
                if (existing == null) onSaved(p.optString("id"))
            }, enabled = kind.fields.none { it.key == BK.title } || !values[BK.title].isNullOrBlank() || !values[BK.amount].isNullOrBlank()) { Text(tr("Save")) }
        },
        dismissButton = {
            Row {
                if (existing != null && existing.owner == app.store.me) TextButton({ app.run(scope) { app.sync.deleteBiz(existing) }; onDone() }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) }
                TextButton(onDone) { Text(tr("Cancel")) }
            }
        })
    if (pickNext) {
        val st = rememberDatePickerState(initialSelectedDateMillis = nextExact ?: (System.currentTimeMillis() + 14 * 86_400_000L))
        DatePickerDialog(onDismissRequest = { pickNext = false },
            confirmButton = { TextButton({ nextExact = st.selectedDateMillis?.let { it + 9 * 3_600_000L }; pickNext = false }) { Text(tr("OK")) } }) { DatePicker(st) }
    }
    pickDate?.let { k ->
        val state = rememberDatePickerState(initialSelectedDateMillis = dates[k] ?: System.currentTimeMillis())
        DatePickerDialog(onDismissRequest = { pickDate = null },
            confirmButton = { TextButton({ dates[k] = state.selectedDateMillis?.let { it + 9 * 3_600_000L }; pickDate = null }) { Text(tr("OK")) } },
            dismissButton = { TextButton({ dates[k] = null; pickDate = null }) { Text(tr("No date")) } }) { DatePicker(state) }
    }
    if (pickPerson) PersonPicker(app, onPick = { subject = it ?: ""; pickPerson = false })
    if (pickCourt) CourtPickDialog(app, if (courtInExtra) extras["Court / bench"] ?: "" else values[BK.subtitle] ?: "",
        { c -> if (courtInExtra) extras["Court / bench"] = c else values[BK.subtitle] = c }) { pickCourt = false }
}

/** Pick one contact (or none). */
@Composable
fun PersonPicker(app: AppState, onPick: (String?) -> Unit) {
    val contacts = remember(app.tick) { app.store.contactList().filter { it.userID != app.store.me } }
    AlertDialog(onDismissRequest = { onPick(null) }, title = { Text(tr("Link to a contact")) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (contacts.isEmpty()) item { Text(tr("No contacts yet — add people from Chats first.")) }
                items(contacts, key = { it.userID }) { c -> ListItem(modifier = Modifier.clickable { onPick(c.userID) }, leadingContent = { Avatar(c.name, 36) }, headlineContent = { Text(c.name) }) }
            }
        },
        confirmButton = { TextButton({ onPick(null) }) { Text(tr("Not linked")) } })
}


@Composable
fun HeroPill(text: String) {
    Text(text, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f)).padding(horizontal = 10.dp, vertical = 4.dp),
        color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

/** Modules used from both sides (same list as iPhone). */
object BizRole {
    val both = mapOf(
        "legal" to ("Advocate" to "Client"), "clinic" to ("Doctor / clinic" to "Patient"), "tuition" to ("Teacher / classes" to "Student / parent"),
        "rent" to ("Landlord" to "Tenant"), "khata" to ("Shop owner" to "Customer"), "admissions" to ("School / college" to "Parent / student"),
        "vendors" to ("Buyer company" to "Vendor"), "procurement" to ("Buyer company" to "Vendor"), "grievance" to ("Admin" to "Member raising it"))
}

/** "Try a demo": one sample record with a couple of entries, kept on this phone (Notes to self) — delete it any time. */
object BizDemo {
    fun create(sync: Sync, spec: BizSpec) {
        val parentKind = spec.parent ?: return
        val p = Biz.new(spec.module, parentKind.id).put("title", "Demo — " + parentKind.label).put("subtitle", "Sample to try the module")
            .put("status", parentKind.statuses.firstOrNull() ?: "")
        // In a module that shows one company the sample belongs to that company — without this, "Try a demo" made a
        // record that the list on the screen did not show.
        val s = sync.store
        if (spec.module in listOf("procurement", "vendors") || (spec.module == "legal" && LawPro.on && s.pref("biz.allCompanies.legal", "1") != "1"))
            p.put("extra", JSONObject().put("company", s.pref("activeCompanyID")))
        sync.saveBiz(p, "")
        val day = 86_400.0
        spec.children.filter { it.sign == 0 }.take(2).forEachIndexed { i, k ->
            val c = Biz.new(spec.module, k.id, p.getString("id")).put("title", "Sample " + k.label.lowercase())
                .put("status", k.statuses.firstOrNull() ?: "").put("date", SwiftDate.now() + (i + 1) * 2 * day)
            sync.saveBiz(c, "")
        }
    }
}


/** Procurement: supplier quotations side by side, lowest first (same as iPhone). */
@Composable
fun QuoteCompareCard(app: AppState, quotes: List<Rec>, canPick: Boolean) {
    val list = quotes.filter { it.amount > 0 }.sortedBy { it.amount }
    if (list.size < 2) return
    val low = list.first()
    var confirm by remember { mutableStateOf<Rec?>(null) }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(tr("Compare quotations") + " (${list.size})", fontWeight = FontWeight.Bold)
            list.forEach { q ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(q.title + (if (q.id == low.id) "  · " + tr("Lowest") else "") + (if (q.status == "Selected") "  ✓ " + tr("Selected") else if (q.status == "Rejected") "  · " + tr("Rejected") else ""),
                            fontWeight = FontWeight.SemiBold, color = if (q.id == low.id) Color(0xFF2E9E5B) else Color.Unspecified)
                        if (q.s("notes").isNotEmpty()) Text(q.s("notes"), style = MaterialTheme.typography.bodySmall, maxLines = 3)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(money(q.amount), fontWeight = FontWeight.Bold)
                        if (q.id != low.id) Text("+" + money(q.amount - low.amount), style = MaterialTheme.typography.labelSmall, color = Color(0xFFFF9500))
                        if (canPick && q.status != "Selected") TextButton({ confirm = q }) { Text(tr("Select")) }
                    }
                }
            }
            Text(tr("Lowest first. Selecting one marks the others Rejected.") + " " + tr("Savings against the highest:") + " " + money(list.last().amount - low.amount),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    confirm?.let { pick ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text(tr("Select") + " " + pick.title + "?") }, text = { Text(tr("The other quotations will be marked Rejected.")) },
            confirmButton = { TextButton({
                confirm = null
                app.bg { list.forEach { q -> val st = if (q.id == pick.id) "Selected" else "Rejected"; if (q.status != st) app.sync.saveBiz(JSONObject(q.p.toString()).put("status", st), q.conv) } }
            }) { Text(tr("Select this quotation")) } },
            dismissButton = { TextButton({ confirm = null }) { Text(tr("Cancel")) } })
    }
}


/** Law (17 Dec 2026): swipe a hearing right for "Next date", left for "Order passed". The row stays; a form opens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HearingSwipe(onNext: () -> Unit, onOrder: () -> Unit, content: @Composable () -> Unit) {
    val st = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) { SwipeToDismissBoxValue.StartToEnd -> onNext(); SwipeToDismissBoxValue.EndToStart -> onOrder(); else -> {} }
        false
    })
    SwipeToDismissBox(st, backgroundContent = {
        // Only while a finger is moving the row: at rest the purple showed around every card (26 Dec 2026).
        if (st.dismissDirection == SwipeToDismissBoxValue.Settled) return@SwipeToDismissBox
        val right = st.dismissDirection == SwipeToDismissBoxValue.StartToEnd
        Row(Modifier.fillMaxSize().background(if (right) androidx.compose.ui.graphics.Color(0xFF2563EB) else androidx.compose.ui.graphics.Color(0xFF7C3AED)).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (right) Arrangement.Start else Arrangement.End) {
            Text(tr(if (right) "Next date" else "Order passed"), color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
        }
    }) { content() }
}


/** Student at a glance: standard, GR no., parents, emergency contact; attendance %, fees due; mark sheet & fee statement PDFs. */
@Composable
fun SchoolCard(app: AppState, s: Rec, kids: List<Rec>) {
    val att = kids.filter { it.kind == "attendance" && !it.deleted }
    val present = att.count { it.status in listOf("Present", "Late") }
    val due = kids.filter { it.kind == "fee" && it.status == "Due" && !it.deleted }.sumOf { it.amount }
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(listOf(s.s("subtitle"), s.extra("Standard / year"), s.extra("Division").let { if (it.isEmpty()) "" else "Div $it" }, s.extra("Branch / stream")).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { tr("Student") },
                fontWeight = FontWeight.Bold)
            listOf("GR no." to s.extra("GR no."), "Roll no." to s.extra("Roll no."), "Govt ID" to s.extra("Govt ID (APAAR / PEN / Saral)"), "Board / university" to s.extra("Board / university"),
                "Father" to listOf(s.extra("Father's name"), s.extra("Father's phone")).filter { it.isNotEmpty() }.joinToString(" · "),
                "Mother" to listOf(s.extra("Mother's name"), s.extra("Mother's phone")).filter { it.isNotEmpty() }.joinToString(" · "),
                "Emergency" to listOf(s.extra("Emergency contact name"), s.extra("Emergency relation"), s.extra("Emergency contact phone")).filter { it.isNotEmpty() }.joinToString(" · "),
                "Special notes" to s.extra("Special notes (medical, allergy)")).filter { it.second.isNotEmpty() }.forEach { (k, v) ->
                Row { Text(tr(k), Modifier.weight(0.4f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(v, Modifier.weight(0.6f), style = MaterialTheme.typography.bodySmall) }
            }
            Text((if (att.isEmpty()) "" else tr("Attendance") + " ${present * 100 / att.size}% ($present/${att.size}) · ") + tr("Fees due") + " " + money(due), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Mark sheet (PDF)"), Modifier.weight(1f), fontSize = 13.sp)
                PdfButton("Admissions", tr("Mark sheet") + " — " + s.title) { SchoolPaper.marksheet(s, kids) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Fee statement (PDF)"), Modifier.weight(1f), fontSize = 13.sp)
                PdfButton("Admissions", tr("Fee statement") + " — " + s.title) { SchoolPaper.fees(s, kids) }
            }
        }
    }
}


/** 23 Dec 2026: a record's own attachments (a fee's receipt photos, a bill…), each opens on tap. Android did not show
 *  them at all: photos added on an iPhone could not be seen here. */
@Composable
fun RecFiles(app: AppState, r: Rec) {
    val files = remember(r.id, r.p.optJSONArray("files")?.length() ?: 0) { Att.list(r.p.optJSONArray("files")) }
    if (files.isEmpty()) return
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.padding(start = 20.dp, bottom = 4.dp)) {
        files.forEach { att ->
            Text("📎 " + att.name, Modifier.clickable { app.openFile(scope, ctx, att) }.padding(vertical = 3.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        }
    }
}
