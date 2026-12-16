package com.jondhale.iteam

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import org.json.JSONObject

// Builder & Infra on Android: projects, buildings → units, sales → payments / demands, stock, machines, approvals, tests,
// disputes, parties… Same records and permissions as the iPhone (owner, admins, team).

/** Project-level kinds shown as sections on a project. */
private val projectSections = listOf("building", "material", "equipment", "party", "approval", "inspection", "test", "progress", "dispute", "land", "asset", "reward", "vault")
/** Which kinds hang under which record. */
private fun childKinds(kind: String) = when (kind) {
    "building" -> listOf("unit")
    "unit" -> listOf("sale")
    "sale" -> listOf("demand", "payment")
    "party" -> listOf("payment")
    "material" -> listOf("move")
    "equipment" -> listOf("log")
    else -> emptyList()
}

fun statusColor(s: String) = when (s) {
    "Available" -> Color(0xFF2E7D32)
    "Hold" -> Color(0xFFF9A825)
    "Booked", "Agreement done" -> Color(0xFF1565C0)
    "Registered", "Possession given" -> Color(0xFF6A1B9A)
    "Rehab" -> Color(0xFF00838F)
    else -> Color.Gray
}

// MARK: - Home

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuilderHome(app: AppState, onBack: (() -> Unit)?, open: (Page) -> Unit) {
    val me = app.store.me
    val all = remember(app.tick) { app.store.buildList().filter { !it.deleted } }
    val projects = all.filter { it.bkind == "project" && (it.ownerID == me || me in it.team || me in it.admins) }
    val units = all.filter { it.bkind == "unit" && projects.any { p -> p.id == it.projectID } }
    val sold = units.count { it.status in listOf("Booked", "Agreement done", "Registered", "Possession given") }
    val dues = all.filter { it.bkind == "demand" && it.status == "Due" && projects.any { p -> p.id == it.projectID } }.sumOf { it.fnum("amount") }
    val myHomes = all.filter { it.bkind == "sale" && it.d.optString("subjectID") == me && it.ownerID != me }
    var newProject by remember { mutableStateOf(false) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        r.contents?.let { t -> scanPage(app, t)?.let(open) ?: run { app.toast = tr("Not found on this phone") } }
    }
    Scaffold(topBar = {
        PremiumTopBar(tr("Builder & Infra"), onBack, actions = {
                IconButton({ scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Scan a stock / machine / asset QR").setBeepEnabled(false)) }) { Icon(Icons.Default.QrCodeScanner, "Scan") }
                IconButton({ open(Page.FSI) }) { Icon(Icons.Default.Calculate, "FSI calculator") }
            })
    }, floatingActionButton = { ExtendedFloatingActionButton(onClick = { newProject = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(tr("New project")) }, modifier = Modifier.semantics { contentDescription = tr("New project") }) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item { StatTiles("${projects.size}" to "Projects", "$sold / ${units.size}" to "Units sold", money(dues) to "Instalments due") }
            item { SectionHeader(tr("Projects")) }
            if (projects.isEmpty()) item { Empty(tr("No projects yet. Tap New project — add your team and a project chat is created for them.")) }
            items(projects.sortedByDescending { it.updated }, key = { it.id }) { p ->
                ListItem(modifier = Modifier.clickable { open(Page.BuildProject(p.id)) },
                    leadingContent = {
                        val bm = remember(p.f("photo")) { projectPhotoBitmap(p.f("photo")) }
                        if (bm != null) androidx.compose.foundation.Image(bm.asImageBitmap(), null, Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        else Icon(Icons.Default.Apartment, null)
                    },
                    headlineContent = { Text(p.btitle) },
                    supportingContent = { Text(listOf(p.f("type"), p.f("city"), p.status).filter { it.isNotEmpty() }.joinToString(" · ")) },
                    trailingContent = { if (p.ownerID != me) Text(tr("Team"), style = MaterialTheme.typography.labelSmall) })
            }
            if (myHomes.isNotEmpty()) {
                item { SectionHeader(tr("My properties")) }
                items(myHomes, key = { "h" + it.id }) { s ->
                    val unit = app.store.buildRec(s.s("parentID"))
                    val proj = app.store.buildRec(s.projectID)
                    ListItem(modifier = Modifier.clickable { open(Page.BuildRec(s.id)) },
                        leadingContent = { Icon(Icons.Default.Home, null) },
                        headlineContent = { Text("Unit ${unit?.btitle ?: ""} · ${proj?.btitle ?: ""}") },
                        supportingContent = { Text("${s.status} · Managed by ${app.store.name(s.ownerID)}") })
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }
    if (newProject) ProjectEditor(app, null) { id -> newProject = false; id?.let { open(Page.BuildProject(it)) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectEditor(app: AppState, existing: Rec?, onDone: (String?) -> Unit) {
    val kind = BuildKinds.project
    val values = remember { mutableStateMapOf<String, String>().apply { kind.fields.forEach { put(it.key, existing?.f(it.key) ?: "") }; put("photo", existing?.f("photo") ?: "") } }
    val ctxP = androidx.compose.ui.platform.LocalContext.current
    val pickPhoto = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching { values["photo"] = projectPhotoEncode(ctxP, uri) }.onFailure { app.toast = tr("Couldn't read that photo") }
    }
    val team = remember { mutableStateListOf<String>().apply { existing?.team?.let { addAll(it) } } }
    val admins = remember { mutableStateListOf<String>().apply { existing?.admins?.let { addAll(it) } } }
    var status by remember { mutableStateOf(existing?.status ?: "Planning") }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { onDone(null) }, title = { Text(if (existing == null) "New project" else "Edit project") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(tr("Project photo"), style = MaterialTheme.typography.labelMedium)
                projectPhotoBitmap(values["photo"].orEmpty())?.let { bm ->
                    androidx.compose.foundation.Image(bm.asImageBitmap(), null, Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(12.dp)),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                }
                Row {
                    TextButton({ pickPhoto.launch("image/*") }) { Text(tr(if (values["photo"].isNullOrEmpty()) "Add project photo" else "Change photo")) }
                    if (!values["photo"].isNullOrEmpty()) TextButton({ values["photo"] = "" }) { Text(tr("Remove photo")) }
                }
                FieldInputs(kind, values)
                if (existing != null) {
                    Text(tr("Status"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                    FlowRow { kind.statuses.forEach { s -> FilterChip(status == s, { status = s }, label = { Text(s) }, modifier = Modifier.padding(end = 4.dp)) } }
                }
                Text(tr("Team (gets the project chat; can add site entries)"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 10.dp))
                app.store.contactList().filter { it.userID != app.store.me }.forEach { c ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(c.userID in team, { if (it) team.add(c.userID) else { team.remove(c.userID); admins.remove(c.userID) } })
                        Text(c.name, Modifier.weight(1f))
                        if (c.userID in team) FilterChip(c.userID in admins, { if (c.userID in admins) admins.remove(c.userID) else admins.add(c.userID) }, label = { Text(tr("Admin")) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                app.run(scope) {
                    val f = values.toMap()
                    val id = if (existing == null) app.sync.bCreateProject("", f, team.toList(), admins.toList())
                    else { app.sync.bSaveProject(existing, f, team.toList(), admins.toList(), status); existing.id }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onDone(id) }
                }
            }, enabled = !values["name"].isNullOrBlank() && !busy) { Text(if (busy) "Saving…" else "Save") }
        },
        dismissButton = { TextButton({ onDone(null) }) { Text(tr("Cancel")) } })
}

// MARK: - Project

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildProjectScreen(app: AppState, id: String, onBack: () -> Unit, open: (Page) -> Unit) {
    val p = remember(app.tick) { app.store.buildRec(id) } ?: run { Centered(tr("Project not found")); return }
    val all = remember(app.tick) { app.store.buildList().filter { it.projectID == id && !it.deleted && it.id != id } }
    val admin = app.sync.bIsAdmin(p)
    val team = admin || app.store.me in p.team
    var adding by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    val sales = all.filter { it.bkind == "sale" }
    val units = all.filter { it.bkind == "unit" }
    val received = all.filter { it.bkind == "payment" && it.status != "Bounced" && app.store.buildRec(it.s("parentID"))?.bkind == "sale" }.sumOf { it.fnum("amount") }
    Scaffold(topBar = {
        TopAppBar(title = { Text(p.btitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = { onBack?.let { b -> IconButton(b) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } } }, actions = {
                p.d.optString("convID").takeIf { it.isNotEmpty() && app.store.conv(it) != null }?.let { c -> IconButton({ open(Page.Chat(c)) }) { Icon(Icons.Default.Chat, "Project chat") } }
                PdfButton("Builder & Infra", p.btitle, charts = { ModuleCharts.build(app, p.id) }, cover = { projectPhotoBitmap(p.f("photo")) }) { ReportText.build(app, p.id) }
                if (admin) IconButton({ editing = true }) { Icon(Icons.Default.Edit, "Edit") }
            })
    }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            projectPhotoBitmap(p.f("photo"))?.let { bm -> item(key = "photo") {
                androidx.compose.foundation.Image(bm.asImageBitmap(), null, Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 10.dp).height(180.dp).clip(RoundedCornerShape(24.dp)),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            } }
            item {
                // Hero card: project, place, status, team photos.
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF8A5A2B), Color(0xFFD08C3C), Color(0xFFF2C46D)))).padding(18.dp)) {
                    Column {
                        Text(p.btitle, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(listOf(p.f("type"), p.f("city"), p.f("authority")).filter { it.isNotEmpty() }.joinToString(" · "), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (p.status.isNotEmpty()) HeroPill(p.status)
                            Spacer(Modifier.weight(1f))
                            p.team.take(5).forEachIndexed { i, u ->
                                Box(Modifier.offset(x = (-8 * i).dp).border(2.dp, Color.White, CircleShape)) { Avatar(app.store.name(u), 28, photo = app.store.photoOf(u)) }
                            }
                            if (p.team.size > 5) Text("+${p.team.size - 5}", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                StatTiles("${units.count { it.status == "Available" }} / ${units.size}" to "Units available", "${sales.size}" to "Sales", money(received) to "Received")
            }
            if (sales.isNotEmpty()) {
                item { SectionHeader(tr("Sales")) }
                items(sales.sortedByDescending { it.updated }, key = { it.id }) { s -> RecRow(app, s) { open(Page.BuildRec(s.id)) } }
            }
            // One row to add anything; kinds with nothing in them are no longer listed as empty headings.
            val addable = projectSections.filter { k -> if (BuildKinds.adminOnly(k)) admin else team }
            if (addable.isNotEmpty()) item(key = "addrow") {
                ActionRow("Add to this project") { addable.forEach { k -> ActionPill(Icons.Default.Add, BuildKinds.of(k).label) { adding = k } } }
            }
            var anything = sales.isNotEmpty()
            projectSections.forEach { k ->
                val kind = BuildKinds.of(k)
                val list = all.filter { it.bkind == k && it.s("parentID").isEmpty() }
                if (list.isNotEmpty()) {
                    anything = true
                    item(key = "h$k") { SectionHeader("${kind.plural} (${list.size})", if (k in addable) "Add" else null) { adding = k } }
                    items(list.sortedByDescending { it.updated }.take(30), key = { it.id }) { r -> RecRow(app, r) { open(Page.BuildRec(r.id)) } }
                }
            }
            if (!anything) item { Empty(tr("Nothing in this project yet. Use the buttons above to add a building, people, materials or a site report.")) }
            items(ModuleCharts.build(app, p.id), key = { "ch" + it.title }) { ChartCard(it) }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
    adding?.let { k -> BuildEditor(app, k, null, p.companyID, p.id, "") { adding = null } }
    if (editing) ProjectEditor(app, p) { editing = false }
}

@Composable
private fun RecRow(app: AppState, r: Rec, onClick: () -> Unit) {
    val sub = when (r.bkind) {
        "material" -> "${fmtQty(app.sync.bStock(r))} ${r.f("unit")} in stock"
        "sale" -> listOf("Unit ${app.store.buildRec(r.s("parentID"))?.btitle ?: ""}", money(r.fnum("value"))).joinToString(" · ")
        "payment", "demand" -> money(r.fnum("amount"))
        "party" -> r.f("role")
        "approval", "inspection" -> r.f("authority")
        else -> r.f("type")
    }
    RowCard(onClick) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFFD08C3C), Color(0xFF8A5A2B)))), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Apartment, null, Modifier.size(20.dp), tint = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(BuildKinds.of(r.bkind).label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(r.btitle.ifEmpty { BuildKinds.of(r.bkind).label }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (sub.isNotEmpty()) { Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1); Spacer(Modifier.width(6.dp)) }
                if (r.status.isNotEmpty()) StatusPill(r.status, r.status in listOf("Done", "Completed", "Paid", "Approved", "Registered", "Passed", "Received"))
            }
        }
        if (r.bkind == "material" && r.fnum("reorder") > 0 && app.sync.bStock(r) <= r.fnum("reorder")) Text(tr("Reorder"), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun fmtQty(v: Double) = if (v % 1.0 == 0.0) "%.0f".format(v) else "%.2f".format(v)

// MARK: - Any record

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BuildRecScreen(app: AppState, id: String, onBack: () -> Unit, open: (Page) -> Unit) {
    val r = remember(app.tick) { app.store.buildRec(id) } ?: run { Centered(tr("Not found")); return }
    val project = remember(app.tick) { app.store.buildRec(r.projectID) }
    val kind = BuildKinds.of(r.bkind)
    val admin = app.sync.bIsAdmin(project) || r.ownerID == app.store.me
    val canEdit = if (BuildKinds.adminOnly(r.bkind)) admin else admin || app.store.me in (project?.team ?: emptyList())
    val children = remember(app.tick) { app.sync.bChildren(id) }
    var editing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf<String?>(null) }
    var showQR by remember { mutableStateOf(false) }
    var generate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Scaffold(topBar = {
        TopAppBar(title = { Text(r.btitle.ifEmpty { kind.label }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { onBack?.let { b -> IconButton(b) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } } },
            actions = {
                if (kind.qr) IconButton({ showQR = true }) { Icon(Icons.Default.QrCode, "QR sticker") }
                if (canEdit) {
                    IconButton({ editing = true }) { Icon(Icons.Default.Edit, "Edit") }
                    IconButton({ confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete") }
                }
            })
    }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item {
                // Head of the page: what it is, the number that matters now, then its facts.
                val pills = buildList {
                    if (r.bkind == "material") {
                        add(tr("In stock") + ": ${fmtQty(app.sync.bStock(r))} ${r.f("unit")}")
                        app.sync.stockRiskText(r).takeIf { it.isNotEmpty() }?.let { add(it) }
                    }
                    if (r.bkind == "sale") add(tr("Received") + " ${money(children.filter { it.bkind == "payment" && it.status != "Bounced" }.sumOf { it.fnum("amount") })} / ${money(r.fnum("value"))}")
                    if (r.status.isNotEmpty() && kind.statuses.isEmpty()) add(r.status)
                }
                val skip = setOf("name", "photo")
                RecordHero(if (r.bkind in listOf("material", "move", "store", "req")) listOf(Color(0xFFF7971E), Color(0xFFFF5E62)) else listOf(Color(0xFF8A5A2B), Color(0xFFD08C3C)),
                    kind.label + (project?.let { " · ${it.btitle}" } ?: ""), r.btitle.ifEmpty { kind.label }, pills = pills,
                    facts = kind.fields.filter { it.key !in skip && r.f(it.key).isNotEmpty() }.map { it.label to showValue(it, r.f(it.key)) },
                    footer = if (r.ownerID != app.store.me && r.d.optString("subjectID") == app.store.me) tr("Managed by") + " " + app.store.name(r.ownerID) else null)
            }
            if (kind.statuses.isNotEmpty()) item {
                Text(tr("Status"), Modifier.padding(start = 16.dp, top = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(Modifier.padding(horizontal = 12.dp)) {
                    kind.statuses.forEach { s -> FilterChip(r.status == s, { if (canEdit && r.status != s) app.run(scope) { app.sync.bSetStatus(r, s) } }, label = { Text(s) }, enabled = canEdit || r.status == s, modifier = Modifier.padding(end = 4.dp)) }
                }
            }
            if (r.bkind == "building") item {
                val units = children.filter { it.bkind == "unit" }
                SectionHeader("Units (${units.size})", if (admin) "Generate" else null) { generate = true }
                UnitsGrid(units) { open(Page.BuildRec(it.id)) }
            }
            val kinds = childKinds(r.bkind).filter { r.bkind != "building" }
            fun canAddKind(ck: String) = (if (BuildKinds.adminOnly(ck)) admin else canEdit || app.store.me in (project?.team ?: emptyList())) && !(ck == "sale" && children.any { it.bkind == "sale" })
            if (kinds.any { canAddKind(it) }) item(key = "addrow") {
                ActionRow("Add to this record") { kinds.filter { canAddKind(it) }.forEach { ck -> ActionPill(Icons.Default.Add, BuildKinds.of(ck).label) { adding = ck } } }
            }
            kinds.forEach { ck ->
                val list = children.filter { it.bkind == ck }
                item(key = "h$ck") {
                    if (list.isNotEmpty()) SectionHeader("${BuildKinds.of(ck).plural} (${list.size})", if (canAddKind(ck)) "Add" else null) { adding = ck }
                    if (ck == "demand" && list.isEmpty() && admin && r.fnum("value") > 0)
                        OutlinedButton({ app.run(scope) { app.sync.bAddPlan(r, BuildCatalog.clpStages) } }, Modifier.padding(horizontal = 16.dp)) { Text(tr("Add construction-linked payment plan")) }
                }
                items(list.sortedByDescending { it.updated }, key = { it.id }) { c -> RecRow(app, c) { open(Page.BuildRec(c.id)) } }
            }
            item(key = "trail") {
                val chat = r.conv.ifEmpty { project?.conv.orEmpty() }
                TrailBlock(app, "build:${r.id}", r.btitle, chat, open)
                LedgerBlock(app, "build:${r.id}", r.btitle, chat, r.companyID, cancelled = r.status.contains("cancel", true), choose = false)
                TalkBlock(app, "build:${r.id}", r.btitle, chat)
                DocumentsSection(app, "build", r, canAdd = canEdit)
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
    if (editing) BuildEditor(app, r.bkind, r, r.companyID, r.projectID, r.s("parentID")) { editing = false }
    adding?.let { k -> BuildEditor(app, k, null, r.companyID, r.projectID.ifEmpty { r.id }, r.id) { adding = null } }
    if (generate) GenerateUnits(app, r) { generate = false }
    if (showQR) {
        val qr = remember { runCatching { BarcodeEncoder().encodeBitmap("iteam-build:${r.id}", BarcodeFormat.QR_CODE, 640, 640) }.getOrNull() }
        AlertDialog(onDismissRequest = { showQR = false }, title = { Text(r.btitle) },
            text = { Column(horizontalAlignment = Alignment.CenterHorizontally) {
                qr?.let { Image(it.asImageBitmap(), "QR", Modifier.size(240.dp).background(Color.White)) }
                Text("Print and stick it on the ${kind.label.lowercase()}. Scan it in Builder & Infra to open this record.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            } },
            confirmButton = { TextButton({ showQR = false }) { Text(tr("Done")) } })
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Delete “${r.btitle}”?") },
        confirmButton = { TextButton({ confirmDelete = false; app.run(scope) { app.sync.bDelete(r) }; onBack() }) { Text(tr("Delete")) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text(tr("Cancel")) } })
}

private fun showValue(f: F, v: String) = when (f.type) {
    BT.date -> BuildData.date(v)?.let { dateText(it) } ?: v
    BT.money -> money(num(v))
    BT.percent -> "$v%"
    else -> v
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnitsGrid(units: List<Rec>, onClick: (Rec) -> Unit) {
    if (units.isEmpty()) { Empty(tr("No units yet — tap Generate to create them for every wing and floor.")); return }
    val sorted = units.sortedWith(compareBy({ it.f("wing") }, { -(it.f("floor").toIntOrNull() ?: 0) }, { it.f("number") }))
    FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        sorted.forEach { u ->
            Box(Modifier.size(width = 64.dp, height = 44.dp).border(2.dp, statusColor(u.status), RoundedCornerShape(8.dp))
                .background(statusColor(u.status).copy(alpha = 0.12f), RoundedCornerShape(8.dp)).clickable { onClick(u) }, contentAlignment = Alignment.Center) {
                Text(u.btitle, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
    Text(tr("Green available · yellow hold · blue booked · purple registered"), Modifier.padding(16.dp), style = MaterialTheme.typography.labelSmall)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenerateUnits(app: AppState, b: Rec, onDone: () -> Unit) {
    var perFloor by remember { mutableStateOf("4") }
    var from by remember { mutableStateOf("1") }
    var to by remember { mutableStateOf(b.f("floors").ifEmpty { "7" }) }
    var type by remember { mutableStateOf("2 BHK") }
    var carpet by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var ownNames by remember { mutableStateOf(false) }
    var namesText by remember { mutableStateOf("") }
    var customType by remember { mutableStateOf("") }
    val names = namesText.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }
    val finalType = if (type == "Custom…") customType.trim() else type
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Generate units")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Wings: ${b.f("wings").ifEmpty { "(one wing)" }}", style = MaterialTheme.typography.bodySmall)
                val nk = KeyboardOptions(keyboardType = KeyboardType.Number)
                Text(tr("Unit names"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                Row { FilterChip(!ownNames, { ownNames = false }, label = { Text(tr("Floor numbers")) }); Spacer(Modifier.width(6.dp))
                    FilterChip(ownNames, { ownNames = true }, label = { Text(tr("My own names")) }) }
                if (ownNames) {
                    OutlinedTextField(namesText, { namesText = it }, label = { Text(tr("Your unit names")) }, placeholder = { Text("Shop 1, Shop 2, Office G-1…") },
                        minLines = 3, modifier = Modifier.fillMaxWidth())
                    Text(tr("One per line or separated by commas."), style = MaterialTheme.typography.labelSmall)
                } else {
                    Row { OutlinedTextField(from, { from = it }, label = { Text(tr("From floor")) }, keyboardOptions = nk, modifier = Modifier.weight(1f)); Spacer(Modifier.width(6.dp))
                        OutlinedTextField(to, { to = it }, label = { Text(tr("To floor")) }, keyboardOptions = nk, modifier = Modifier.weight(1f)) }
                    OutlinedTextField(perFloor, { perFloor = it }, label = { Text(tr("Units per floor")) }, keyboardOptions = nk, modifier = Modifier.fillMaxWidth())
                }
                Text(tr("Type"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                FlowRow { (BuildKinds.unitTypes.take(10) + "Custom…").forEach { t -> FilterChip(type == t, { type = t }, label = { Text(tr(t)) }, modifier = Modifier.padding(end = 4.dp)) } }
                if (type == "Custom…") OutlinedTextField(customType, { customType = it }, label = { Text(tr("Your unit type (e.g. Studio, Kiosk)")) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(carpet, { carpet = it }, label = { Text(tr("Carpet area (sq ft)")) }, keyboardOptions = nk, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(price, { price = it }, label = { Text(tr("Price")) }, keyboardOptions = nk, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton({
            if ((ownNames && names.isEmpty()) || finalType.isEmpty()) { app.toast = tr("Add at least one name and a type."); return@TextButton }
            app.run(scope) { app.sync.bGenerateUnits(b, perFloor.toIntOrNull() ?: 4, finalType, carpet, price, from.toIntOrNull() ?: 1, to.toIntOrNull() ?: 1, if (ownNames) names else emptyList()) }
            onDone()
        }) { Text(tr("Generate")) } },
        dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
}

// MARK: - Editor (fields come from the shared spec)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BuildEditor(app: AppState, kindID: String, existing: Rec?, company: String, project: String, parent: String, onDone: () -> Unit) {
    val kind = BuildKinds.of(kindID)
    val values = remember { mutableStateMapOf<String, String>().apply { kind.fields.forEach { put(it.key, existing?.f(it.key) ?: "") } } }
    var status by remember { mutableStateOf(existing?.status ?: kind.statuses.firstOrNull() ?: "") }
    var subject by remember { mutableStateOf(existing?.d?.optString("subjectID") ?: "") }
    var pickPerson by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // A stock entry that takes out (Issued, Transferred, Wastage…) more than the item holds: what is there, else null.
    // Stock went to "-2" before this (16 Dec 2026).
    val adds = listOf("Received", "Returned", "Count correction")
    val overIssue: Double? = run {
        val type = values["type"].orEmpty()
        if (kindID != "move" || type.isEmpty() || type in adds) return@run null
        val item = app.store.buildRec(existing?.s("parentID") ?: parent)?.takeIf { it.bkind == "material" } ?: return@run null
        var have = app.sync.bStock(item)
        // Editing an entry that already took stock out: that quantity is available again.
        if (existing != null && existing.f("type") !in adds) have += existing.fnum("qty")
        val q = values["qty"].orEmpty().replace(",", "").trim().toDoubleOrNull() ?: 0.0
        if (q > have + 0.0001) maxOf(have, 0.0) else null
    }
    AlertDialog(onDismissRequest = onDone, title = { Text((if (existing == null) "New " else "Edit ") + kind.label.lowercase()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (overIssue != null) Text("⚠️ " + tr("Only") + " " + fmtQty(overIssue) + " " + tr("in stock. You cannot take out more than the store holds. Receive the stock first, or lower the quantity."),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                FieldInputs(kind, values)
                if (kind.statuses.isNotEmpty()) {
                    FormLabel("Status")
                    FlowRow { kind.statuses.forEach { s -> FilterChip(status == s, { status = s }, label = { Text(s) }, modifier = Modifier.padding(end = 4.dp)) } }
                }
                if (kindID in listOf("sale", "party"))
                    PickRow("Link to their iTeam", if (subject.isEmpty()) tr("Not linked — they would get their own copy") else app.store.name(subject), icon = Icons.Default.Link) { pickPerson = true }
            }
        },
        confirmButton = { TextButton({
            val d = existing?.d?.let { JSONObject(it.toString()) } ?: BuildData.new()
            d.put("f", JSONObject(values.toMap().filterValues { it.isNotBlank() }.mapValues { it.value.trim() } as Map<*, *>))
            d.put("subjectID", subject)
            app.run(scope) {
                app.sync.bSave(kindID, existing, company, project, parent, status, d)
                // Booking a unit marks the unit as booked.
                if (existing == null && kindID == "sale") app.store.buildRec(parent)?.let { u -> if (u.status == "Available" || u.status == "Hold") app.sync.bSetStatus(u, "Booked") }
            }
            onDone()
        }, enabled = values.values.any { it.isNotBlank() } && overIssue == null) { Text(tr("Save")) } },
        dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
    if (pickPerson) PersonPicker(app) { subject = it ?: ""; pickPerson = false }
}

/** Inputs for a spec's fields: text, numbers, dates and choices; section titles; role-specific fields. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FieldInputs(kind: BKind, values: MutableMap<String, String>) {
    var pickDate by remember { mutableStateOf<String?>(null) }
    var lastSection = ""
    val selector = values["role"].orEmpty().ifEmpty { values["type"].orEmpty() }
    kind.fields.filter { it.roles == null || selector in it.roles }.forEach { f ->
        if (f.section.isNotEmpty() && f.section != lastSection) {
            lastSection = f.section
            Text(f.section, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Brand, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
        }
        when (f.type) {
            BT.date -> PickRow(f.label, values[f.key]?.let { BuildData.date(it) }?.let { dateText(it) } ?: tr("No date")) { pickDate = f.key }
            BT.choice -> ChoiceField(f, values[f.key] ?: "") { values[f.key] = it }
            else -> OutlinedTextField(values[f.key] ?: "", { values[f.key] = it }, label = { Text(f.label + if (f.type == BT.percent) " (%)" else "") },
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), singleLine = f.type != BT.long, maxLines = if (f.type == BT.long) 5 else 1,
                keyboardOptions = when (f.type) {
                    BT.number, BT.money, BT.area, BT.percent -> KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    BT.phone -> KeyboardOptions(keyboardType = KeyboardType.Phone)
                    BT.email -> KeyboardOptions(keyboardType = KeyboardType.Email)
                    else -> KeyboardOptions.Default
                })
        }
    }
    pickDate?.let { k ->
        val state = rememberDatePickerState(initialSelectedDateMillis = values[k]?.let { BuildData.date(it) } ?: System.currentTimeMillis())
        DatePickerDialog(onDismissRequest = { pickDate = null },
            confirmButton = { TextButton({ values[k] = state.selectedDateMillis?.let { BuildData.dateString(it + 9 * 3_600_000L) } ?: ""; pickDate = null }) { Text(tr("OK")) } },
            dismissButton = { TextButton({ values[k] = ""; pickDate = null }) { Text(tr("No date")) } }) { DatePicker(state) }
    }
}

@Composable
private fun ChoiceField(f: F, value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    Box {
        PickRow(f.label, value.ifEmpty { tr("Choose") }, icon = Icons.Default.Checklist) { open = true }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 360.dp)) {
            DropdownMenuItem({ Text("—") }, { onChange(""); typing = false; open = false })
            f.options.forEach { o -> DropdownMenuItem({ Text(o) }, { onChange(o); typing = false; open = false }) }
            DropdownMenuItem({ Text(tr("Custom…")) }, { typing = true; if (value in f.options) onChange(""); open = false })
        }
    }
    if (typing || (value.isNotEmpty() && value !in f.options))
        OutlinedTextField(value, onChange, label = { Text(tr("Your own") + " " + f.label.lowercase()) }, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp))
}

// MARK: - FSI calculator (Maharashtra UDCPR-2020 or any country's ratio)

private data class FsiRow(val upTo: Double, val label: String, val basic: Double, val premium: Double, val tdr: Double)
private val mcNon = listOf(FsiRow(9.0, "Below 9 m", 1.10, 0.0, 0.0), FsiRow(12.0, "9 m to below 12 m", 1.10, 0.50, 0.40), FsiRow(15.0, "12 m to below 15 m", 1.10, 0.50, 0.65),
    FsiRow(24.0, "15 m to below 24 m", 1.10, 0.50, 0.90), FsiRow(30.0, "24 m to below 30 m", 1.10, 0.50, 1.15), FsiRow(Double.MAX_VALUE, "30 m and above", 1.10, 0.50, 1.40))
private val otherNon = listOf(FsiRow(9.0, "Below 9 m", 1.10, 0.0, 0.0), FsiRow(12.0, "9 m to below 12 m", 1.10, 0.30, 0.30), FsiRow(15.0, "12 m to below 15 m", 1.10, 0.30, 0.60),
    FsiRow(24.0, "15 m to below 24 m", 1.10, 0.30, 0.70), FsiRow(30.0, "24 m to below 30 m", 1.10, 0.30, 0.90), FsiRow(Double.MAX_VALUE, "30 m and above", 1.10, 0.30, 1.10))
private val mcCong = listOf(FsiRow(9.0, "Below 9 m", 1.50, 0.0, 0.0), FsiRow(18.0, "9 m to below 18 m", 2.00, 0.30, 0.30), FsiRow(30.0, "18 m to below 30 m", 2.00, 0.30, 0.50), FsiRow(Double.MAX_VALUE, "30 m and above", 2.00, 0.30, 0.70))
private val otherCong = listOf(FsiRow(9.0, "Below 9 m", 1.50, 0.0, 0.0), FsiRow(18.0, "9 m to below 18 m", 2.00, 0.30, 0.10), FsiRow(30.0, "18 m to below 30 m", 2.00, 0.30, 0.20), FsiRow(Double.MAX_VALUE, "30 m and above", 2.00, 0.30, 0.20))

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FSIScreen(onBack: () -> Unit) {
    var world by remember { mutableStateOf(false) }
    var sqft by remember { mutableStateOf(false) }
    var corp by remember { mutableStateOf(true) }
    var congested by remember { mutableStateOf(false) }
    var residential by remember { mutableStateOf(true) }
    var plot by remember { mutableStateOf("") }
    var ded by remember { mutableStateOf("") }
    var road by remember { mutableFloatStateOf(12f) }
    var asr by remember { mutableStateOf("") }
    var ratio by remember { mutableStateOf("") }
    var bonus by remember { mutableStateOf("") }
    var coverage by remember { mutableStateOf("") }
    val toSqm = if (sqft) 1 / 10.7639 else 1.0
    val unit = if (sqft) "sq ft" else "m²"
    val back = 1 / toSqm
    Scaffold(topBar = { PremiumTopBar(tr("FSI calculator"), onBack) }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState())) {
            Row { FilterChip(!world, { world = false }, { Text(tr("Maharashtra UDCPR")) }); Spacer(Modifier.width(6.dp)); FilterChip(world, { world = true }, { Text(tr("Any country")) }) }
            Row { FilterChip(!sqft, { sqft = false }, { Text(tr("Square metres")) }); Spacer(Modifier.width(6.dp)); FilterChip(sqft, { sqft = true }, { Text(tr("Square feet")) }) }
            val dk = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            OutlinedTextField(plot, { plot = it }, label = { Text("Plot area ($unit)") }, keyboardOptions = dk, modifier = Modifier.fillMaxWidth())
            if (!world) {
                OutlinedTextField(ded, { ded = it }, label = { Text("Less road widening / reservation / amenity ($unit)") }, keyboardOptions = dk, modifier = Modifier.fillMaxWidth())
                Text("Road in front: ${fmtQty(road.toDouble())} m", Modifier.padding(top = 10.dp), fontWeight = FontWeight.SemiBold)
                Slider(road, { road = (it * 2).toInt() / 2f }, valueRange = 3f..45f)
                FlowRow { listOf(corp to "Municipal Corp. / CIDCO", !corp to "Council / other").forEachIndexed { i, (sel, l) -> FilterChip(sel, { corp = i == 0 }, { Text(l) }, Modifier.padding(end = 4.dp)) } }
                FlowRow { listOf(!congested to "Non-congested", congested to "Congested (gaothan)").forEachIndexed { i, (sel, l) -> FilterChip(sel, { congested = i == 1 }, { Text(l) }, Modifier.padding(end = 4.dp)) } }
                FlowRow { listOf(residential to "Residential", !residential to "Non-residential").forEachIndexed { i, (sel, l) -> FilterChip(sel, { residential = i == 0 }, { Text(l) }, Modifier.padding(end = 4.dp)) } }
                OutlinedTextField(asr, { asr = it }, label = { Text(tr("ASR land rate per m² (optional, for premium cost)")) }, keyboardOptions = dk, modifier = Modifier.fillMaxWidth())
                val table = if (corp) (if (congested) mcCong else mcNon) else (if (congested) otherCong else otherNon)
                val row = table.firstOrNull { road < it.upTo } ?: table.last()
                val gross = maxOf(0.0, num(plot) * toSqm); val net = maxOf(0.0, gross - num(ded) * toSqm)
                val basic = net * row.basic; val premium = gross * row.premium; val tdr = gross * row.tdr
                val potential = basic + premium + tdr; val anc = potential * if (residential) 0.60 else 0.80
                val total = potential + anc
                Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Road ${row.label}: basic ${row.basic} · premium ${row.premium} · TDR ${row.tdr}", style = MaterialTheme.typography.labelMedium)
                        listOf("Basic FSI (on net plot)" to basic, "Premium FSI" to premium, "TDR" to tdr, "Ancillary (${if (residential) 60 else 80}%)" to anc).forEach { (l, v) ->
                            Row { Text(l, Modifier.weight(1f)); Text("${fmtQty(v * back)} $unit") }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        Row { Text(tr("Total built-up allowed"), Modifier.weight(1f), fontWeight = FontWeight.Bold); Text("${fmtQty(total * back)} $unit", fontWeight = FontWeight.Bold) }
                        if (gross > 0) Text("Effective FSI ${"%.2f".format(total / gross)}", style = MaterialTheme.typography.bodySmall)
                        if (num(asr) > 0) Text("Premium FSI cost ≈ ${money(premium * num(asr) * 0.35)} (35% of ASR)", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(tr("UDCPR-2020 Table 6-G / 6-A, residential zone. Not for Greater Mumbai (DCPR-2034). Confirm with your architect and the planning authority."),
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall)
            } else {
                OutlinedTextField(ratio, { ratio = it }, label = { Text(tr("FAR / plot ratio from your zoning")) }, keyboardOptions = dk, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(bonus, { bonus = it }, label = { Text(tr("Bonus % (optional)")) }, keyboardOptions = dk, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(coverage, { coverage = it }, label = { Text(tr("Site coverage % (optional)")) }, keyboardOptions = dk, modifier = Modifier.fillMaxWidth())
                val p = maxOf(0.0, num(plot)); val gfa = p * maxOf(0.0, num(ratio)) * (1 + maxOf(0.0, num(bonus)) / 100)
                val foot = if (num(coverage) > 0) p * num(coverage) / 100 else 0.0
                Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row { Text(tr("Gross floor area"), Modifier.weight(1f), fontWeight = FontWeight.Bold); Text("${fmtQty(gfa)} $unit", fontWeight = FontWeight.Bold) }
                        if (foot > 0) { Row { Text(tr("Footprint"), Modifier.weight(1f)); Text("${fmtQty(foot)} $unit") }; Row { Text(tr("Floors (approx.)"), Modifier.weight(1f)); Text("${kotlin.math.ceil(gfa / foot).toInt()}") } }
                    }
                }
                Text(tr("The ratio comes from your local zoning plan (US FAR, UK plot ratio, Dubai affection plan, Singapore GPR, Japan 容積率…)."),
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}


/** A scanned iTeam code → the page to open: requirement QR ("iteam:req:<id>") or a Builder / Stock sticker ("iteam-build:<id>"). */
fun scanPage(app: AppState, text: String): Page? {
    val t = text.trim()
    val id = when {
        t.startsWith("iteam:req:") -> t.removePrefix("iteam:req:")
        t.startsWith("iteam-build:") -> t.removePrefix("iteam-build:")
        else -> return null
    }
    val r = app.store.buildRec(id)?.takeIf { !it.deleted } ?: return null
    if (!canOpenBuild(app, r)) return null
    return if (r.bkind == "req") Page.Req(id) else Page.BuildRec(id)
}

/** A scanned stock / requirement / site code opens only for the people of its store or site (16 Dec 2026): the
 *  record's owner, the store's owner, team or admins, or a member of its team chat who has not left or been removed.
 *  A record sent to me on its own (as a buyer or tenant, with no team chat on this phone) stays mine to open. */
fun canOpenBuild(app: AppState, r: Rec): Boolean {
    val me = app.store.me
    if (r.ownerID == me) return true
    val project = (if (r.projectID.isEmpty() || r.projectID == r.id) r else app.store.buildRec(r.projectID)) ?: return true
    if (project.ownerID == me) return true
    fun list(k: String) = project.d.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
    if (me in list("team") || me in list("admins")) return true
    val c = project.d.optString("convID").takeIf { it.isNotEmpty() }?.let { app.store.conv(it) } ?: return true
    return !c.left && (c.members.isEmpty() || me in c.members)
}


/** Project cover photo: a small JPEG (about 900 px wide) kept with the project, like the iPhone. */
fun projectPhotoEncode(ctx: android.content.Context, uri: android.net.Uri): String {
    val src = ctx.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it) } ?: error("no image")
    val scale = minOf(1f, 900f / src.width.coerceAtLeast(1))
    val bm = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
    val out = java.io.ByteArrayOutputStream(); bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, out)
    return android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
}
fun projectPhotoBitmap(b64: String): android.graphics.Bitmap? = if (b64.isEmpty()) null else runCatching {
    val b = android.util.Base64.decode(b64, android.util.Base64.DEFAULT); android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)
}.getOrNull()
