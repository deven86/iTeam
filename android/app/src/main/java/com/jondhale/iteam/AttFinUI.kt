package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

// MARK: - Attendance

private fun monthDays(): List<Long> {
    val c = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0) }
    val n = c.getActualMaximum(Calendar.DAY_OF_MONTH)
    return (0 until n).map { c.timeInMillis + it * 86_400_000L }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttendanceHome(app: AppState, onBack: (() -> Unit)?, open: (Page) -> Unit) {
    var visitFor by remember { mutableStateOf<Rec?>(null) }
    visitFor?.let { comp -> VisitDialog(app, comp) { visitFor = null } }
    val me = app.store.me
    val all = remember(app.tick) { app.store.attList() }
    val companies = all.filter { it.ak == "company" && !it.deleted }
    val staffOf = companies.filter { isStaff(it.d, me) && !it.d.optBoolean("archived") }
    val archivedMine = companies.filter { it.d.optString("ownerID") == me && it.d.optBoolean("archived") }
    var showArchived by remember { mutableStateOf(false) }
    val scopeA = rememberCoroutineScope()
    if (showArchived) AlertDialog({ showArchived = false }, confirmButton = { TextButton({ showArchived = false }) { Text(tr("Done")) } }, title = { Text(tr("Archived companies")) }, text = {
        Column { if (archivedMine.isEmpty()) Text(tr("No archived companies."))
            archivedMine.forEach { c -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.d.optString("name"), Modifier.weight(1f))
                TextButton({ val sc = c; app.run(scopeA) { app.sync.attArchive(sc, false) } }) { Text(tr("Restore")) }
            } } }
    })
    val memberships = all.filter { it.ak == "member" && !it.deleted && it.d.optString("userID") == me }
        .filter { m -> companies.any { it.id == m.s("companyID") && !it.d.optBoolean("archived") } }   // admins punch too
        .filter { m -> !(m.d.has("accepted") && !m.d.optBoolean("accepted")) }
    var newCompany by remember { mutableStateOf(false) }
    var leaveFor by remember { mutableStateOf<Rec?>(null) }
    var showQR by remember { mutableStateOf<Rec?>(null) }
    var showMyQR by remember { mutableStateOf<Rec?>(null) }
    val scope = rememberCoroutineScope()
    // Punch flow: scan office QR (if required) → selfie (if required) → punch.
    var pending by remember { mutableStateOf<Pair<Rec, Rec>?>(null) }
    var scanned by remember { mutableStateOf("") }
    var punching by remember { mutableStateOf(false) }      // a punch is being recorded (its place is being found)
    val ctxP = androidx.compose.ui.platform.LocalContext.current
    var afterPerm by remember { mutableStateOf<(() -> Unit)?>(null) }
    val locPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {
        val next = afterPerm; afterPerm = null; next?.invoke()
    }
    fun finish(photo: String, known: android.location.Location? = null) {
        val (m, comp) = pending ?: return
        val qr = scanned
        punching = true      // finding the place can take 10–20 s: the button waits, so a second press cannot punch out
        app.run(scope) { try {
            // Location: always for a selfie geo-tag; required (and checked against the office radius) when the company asks.
            val c = attRules(comp.d, m.d)
            val loc = known ?: if (c.optBoolean("needGeo")) runCatching { Nearby.locate(ctxP, precise = true) }.getOrNull() else null
            if (c.optBoolean("needGeo") && loc == null) { app.toast = "Couldn't get your location. Turn on Location for iTeam and try again."; return@run }
            val oLat = c.optDouble("lat", 0.0); val oLon = c.optDouble("lon", 0.0)
            val dist = if (loc != null && (oLat != 0.0 || oLon != 0.0)) FloatArray(1).also { android.location.Location.distanceBetween(loc.latitude, loc.longitude, oLat, oLon, it) }[0].toDouble() else null
            val radius = c.optDouble("radius", 200.0).takeIf { it > 0 } ?: 200.0
            if (c.optBoolean("needGeo") && dist != null && dist > radius) { app.toast = "You're ${dist.toInt()} m from the office (allowed ${radius.toInt()} m). Move closer and try again."; return@run }
            // 23 Dec 2026: the company sends punch photos as files — the selfie is uploaded once, not carried in the record.
            val pr = if (comp.d.optBoolean("photoFiles") && photo.isNotEmpty()) runCatching { Media.punch(ctxP.applicationContext, android.util.Base64.decode(photo, android.util.Base64.DEFAULT)) }.getOrNull() else null
            val w = if (pr != null) app.sync.attPunch(m, comp, qr, "", loc?.latitude, loc?.longitude, dist, photoRef = pr.att.json(), files = mapOf(pr.blob))
                else app.sync.attPunch(m, comp, qr, photo, loc?.latitude, loc?.longitude, dist)
            app.toast = if (w == "in") "✅ Punched in" else if (w == "out") "✅ Punched out" else if (w == "soon") tr("You punched in just now. Punch out is possible after a minute.") else "Already punched out today"
        } finally { punching = false } }
        pending = null; scanned = ""
    }
    // Selfie at full quality (a file), then a geo-tag strip: map, place, address, lat/long, date and time.
    val ctxS = androidx.compose.ui.platform.LocalContext.current
    val selfieFile = remember { java.io.File(ctxS.cacheDir, "open").apply { mkdirs() }.let { java.io.File(it, "punch-selfie.jpg") } }
    // live: null = normal camera, true = blink seen on the live camera, false = blink skipped (stamped on the selfie).
    fun gotSelfie(ok: Boolean, live: Boolean?) {
        if (!ok || !selfieFile.exists()) { app.toast = "A selfie is needed to punch"; pending = null; return }
        val (m, _) = pending ?: return
        val label = (if (app.sync.attTodayEntry(m)?.d?.let { attOpen(it) } == true) "Punch out" else "Punch in") +
            (if (live == null) "" else if (live) " · Blink ✓" else " · Blink skipped")
        app.run(scope) {
            val bmp = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(selfieFile)) { d, info, _ ->
                val big = maxOf(info.size.width, info.size.height); if (big > 1600) d.setTargetSampleSize(big / 1600); d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE }
            val comp = pending?.second
            if (comp != null && comp.d.optString("faceCheck") != "off") {
                val why = FaceCheck.problem(bmp)
                if (why != null) { selfieFile.delete(); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { app.toast = tr(why); pending = null }; return@run }
            }
            val loc = runCatching { Nearby.locate(ctxS) }.getOrNull()
            val stamped = GeoStamp.make(ctxS, bmp, loc, label)
            // 14 Dec 2026: a day's record carries the in-photo AND the out-photo. Two full-size selfies went over the
            // server's size limit for one message, so the punch OUT could not be sent. Each photo is now kept under ~110 KB.
            val side = maxOf(stamped.width, stamped.height)
            // 23 Dec 2026: 800 px and ~55 KB (it was 1100 px and 110 KB): days with two photos were ~190 KB each.
            val small = if (side > 800) android.graphics.Bitmap.createScaledBitmap(stamped, stamped.width * 800 / side, stamped.height * 800 / side, true) else stamped
            var out = java.io.ByteArrayOutputStream(); var q = 55
            small.compress(android.graphics.Bitmap.CompressFormat.JPEG, q, out)
            while (out.size() > 55_000 && q > 25) { q -= 10; out = java.io.ByteArrayOutputStream(); small.compress(android.graphics.Bitmap.CompressFormat.JPEG, q, out) }
            selfieFile.delete()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { finish(E2E.b64(out.toByteArray()), loc) }
        }
    }
    val selfie = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok -> gotSelfie(ok, null) }
    var blinkOpen by remember { mutableStateOf(false) }
    if (blinkOpen) BlinkCameraScreen(onShot = { bmp, live ->
        blinkOpen = false
        runCatching { selfieFile.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } }
        gotSelfie(true, live)
    }, onCancel = { blinkOpen = false; pending = null })
    // Selfie: the app declares CAMERA, so Android refuses the camera unless that permission is granted (crashed on Samsung).
    var afterCam by remember { mutableStateOf<(() -> Unit)?>(null) }
    val camPerm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        val next = afterCam; afterCam = null
        if (ok) next?.invoke() else { app.toast = tr("Allow the camera for iTeam to take the punch selfie."); pending = null }
    }
    fun takeSelfie() {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(ctxS, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) { afterCam = { takeSelfie() }; camPerm.launch(android.Manifest.permission.CAMERA); return }
        if (pending?.second?.d?.optString("faceCheck") == "blink") { blinkOpen = true; return }
        runCatching { selfie.launch(androidx.core.content.FileProvider.getUriForFile(ctxS, ctxS.packageName + ".files", selfieFile)) }
            .onFailure { app.toast = tr("Couldn't open the camera."); pending = null }
    }
    val scanQR = androidx.activity.compose.rememberLauncherForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
        val (_, comp) = pending ?: return@rememberLauncherForActivityResult
        val code = r.contents ?: run { pending = null; return@rememberLauncherForActivityResult }
        if (AttQR.company(code) != comp.id) { app.toast = "That's not this company's attendance QR"; pending = null; return@rememberLauncherForActivityResult }
        val isDaily = code.split("|").getOrNull(2)?.startsWith("-") == true
        when (comp.d.optString("qrMode", "")) {
            "live" -> if (isDaily) { app.toast = "Scan the live QR on the admin's phone (printed QR is off)"; pending = null; return@rememberLauncherForActivityResult }
            "daily" -> if (!isDaily) { app.toast = "Scan today's printed QR"; pending = null; return@rememberLauncherForActivityResult }
        }
        scanned = code
        if (attRules(comp.d, pending?.first?.d ?: JSONObject()).optBoolean("needPhoto") || (pending?.first?.isVisiting == true && comp.d.optBoolean("visitingSelfie", true))) takeSelfie() else finish("")
    }
    fun startPunch(m: Rec, comp: Rec) {
        if (punching) return
        pending = m to comp; scanned = ""
        // Geo-fence needs precise location (approximate is ~2 km off, so the office check always failed): ask first, then continue.
        val rules = attRules(comp.d, m.d)
        val visSelfie = m.isVisiting && comp.d.optBoolean("visitingSelfie", true)   // A25: owner/admin rule, on by default
        val needLoc = rules.optBoolean("needGeo") || rules.optBoolean("needPhoto") || visSelfie
        val hasFine = androidx.core.content.ContextCompat.checkSelfPermission(ctxP, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (needLoc && !hasFine && afterPerm == null) {
            afterPerm = { startPunch(m, comp) }
            locPerm.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
            return
        }
        when {
            rules.optBoolean("needQR") -> scanQR.launch(com.journeyapps.barcodescanner.ScanOptions().setPrompt("Scan the office attendance QR").setBeepEnabled(false).setOrientationLocked(false))
            rules.optBoolean("needPhoto") || visSelfie -> takeSelfie()   // visiting staff punch with a selfie unless the rule is off
            else -> finish("")
        }
    }
    Scaffold(topBar = { PremiumTopBar(tr("Attendance"), onBack) },
        floatingActionButton = { Column(horizontalAlignment = Alignment.End) {
            if (archivedMine.isNotEmpty()) SmallFloatingActionButton({ showArchived = true }) { Icon(Icons.Default.Archive, "Archived companies") }
            ExtendedFloatingActionButton(onClick = { newCompany = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(tr("New company")) }, modifier = Modifier.semantics { contentDescription = tr("New company") }) } }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item { ModuleGuides.Top(app, "attendance", "Attendance", listOf(Color(0xFF4A00E0), Color(0xFF00B4DB)), Icons.Default.Fingerprint, hasData = all.any { it.ak == "company" && !it.deleted }) }
            if (memberships.isNotEmpty()) item { SectionHeader(tr("My attendance")) }
            items(memberships, key = { it.id }) { m ->
                val comp = companies.first { it.id == m.s("companyID") }
                val c = comp.d
                val today = app.sync.attTodayEntry(m)
                val st = attStatus(m, c, System.currentTimeMillis(), today, all.filter { it.ak == "leave" }, all.filter { it.ak == "holiday" })
                Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.optString("name"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tr("Duty") + " ${AttData.clock(m.dutyStart(c))}–${AttData.clock(m.dutyEnd(c))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusChip(if (st == "none") "Not in yet" else AttData.label(st), Color(AttData.color(if (st == "none") "off" else st)))
                        }
                        if (!m.d.has("accepted")) Text(tr("By joining you accept the company's terms: attendance and work in this company are visible to it, the owner and HR can issue warnings noted in your portfolio and ask for documents. Read all of them in Settings → My portfolio."), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                        if (!m.d.has("accepted")) Row(Modifier.padding(top = 8.dp)) {
                            Button({ app.run(scope) { app.sync.attAnswerInvite(m, true) } }) { Text(tr("Accept terms & join")) }; Spacer(Modifier.width(8.dp))
                            OutlinedButton({ app.run(scope) { app.sync.attAnswerInvite(m, false) } }) { Text(tr("Decline")) }
                        } else if (m.d.optBoolean("accepted")) {
                            val inAt = today?.d?.optDoubleOrNull("inAt"); val outAt = today?.d?.optDoubleOrNull("outAt")
                            Row(Modifier.padding(top = 12.dp)) {
                                MiniFact("In", inAt?.let { time(SwiftDate.toMillis(it)) } ?: "—", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
                                MiniFact("Out", outAt?.let { time(SwiftDate.toMillis(it)) } ?: "—", Modifier.weight(1f))
                            }
                            if (m.isVisiting && today != null) Text("🕘 " + tr("Visiting") + " · " + attPairs(today.d).joinToString(", ") { (a, b) -> time(a) + "–" + (b?.let { time(it) } ?: tr("in now")) } + " · " + AttHoursK.hm(attWorked(today.d)),
                                style = MaterialTheme.typography.bodySmall)
                            val special = listOf("needPhoto", "needQR", "needGeo").filter { c.optBoolean(it) }
                            // The one thing to do here, big; everything else as named pills under it.
                            val open = today?.d?.let { attOpen(it) } == true
                            if (!c.optBoolean("selfPunch", true) && !m.isVisiting) NoteCard(tr("Your admin marks attendance for you."), modifier = Modifier.padding(top = 6.dp), inset = false)
                            else if (outAt == null || m.isVisiting) {
                                val out = if (m.isVisiting) open else inAt != null
                                BigAction(if (punching) "Please wait…" else if (out) "Punch out" else "Punch in",
                                    if (c.optBoolean("needQR")) Icons.Default.QrCodeScanner else if (c.optBoolean("needPhoto")) Icons.Default.PhotoCamera else Icons.Default.Fingerprint,
                                    if (out) Color(0xFF0E9F6E) else Brand, Modifier.padding(top = 12.dp).semantics { contentDescription = tr(if (out) "Punch out" else "Punch in") }) { startPunch(m, comp) }
                            }
                            Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState())) {
                                ActionPill(Icons.Default.EventBusy, "Apply leave") { leaveFor = m }
                                ActionPill(Icons.Default.DirectionsCar, "Request a visit") { visitFor = comp }
                                if (canShowQR(comp.d, me) && !isStaff(comp.d, me)) ActionPill(Icons.Default.QrCode, "Show the office QR") { showMyQR = comp }
                            }
                            MonthStrip(app, m, c, all)
                            var confirmResign by remember { mutableStateOf(false) }
                            // Kept out of the way (it sat right under the punch button): a quiet link at the end of the card.
                            Text(tr("Resign from this company…"), Modifier.padding(top = 10.dp).align(Alignment.End).clip(RoundedCornerShape(50)).clickable { confirmResign = true }.padding(horizontal = 6.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (confirmResign) AlertDialog({ confirmResign = false }, title = { Text("Resign from ${c.optString("name")}?") },
                                text = { Text(tr("You stop punching here and leave the company's chats. Your past records stay.")) },
                                confirmButton = { DangerButton({ confirmResign = false; app.run(scope) { app.sync.attResign(m, comp) } }) { Text(tr("Resign")) } },
                                dismissButton = { TextButton({ confirmResign = false }) { Text(tr("Cancel")) } })
                        }
                    }
                }
            }
            item { SectionTitle(tr("Companies I manage"), staffOf.size.takeIf { it > 0 }) }
            if (staffOf.isEmpty()) item { Empty(tr("Set up a company to mark attendance for your team — staff on iTeam punch in from their phones, others you mark yourself.")) }
            items(staffOf, key = { it.id }) { comp ->
                // Dashboard per company: today's numbers, 7-day trend, QR for the door.
                val members = all.filter { it.ak == "member" && it.s("companyID") == comp.id && !it.deleted && it.d.optBoolean("active", true) }
                val entries = all.filter { it.ak == "entry" && it.s("companyID") == comp.id && !it.deleted }
                val leaves = all.filter { it.ak == "leave" }; val hol = all.filter { it.ak == "holiday" }
                val now = System.currentTimeMillis(); val todayKey = AttData.key(now)
                val st = members.map { m -> attStatus(m, comp.d, now, entries.firstOrNull { it.s("memberID") == m.id && it.s("day") == todayKey }, leaves, hol) }
                val present = st.count { it == "present" || it == "grace" || it == "late" || it == "open" }
                val late = st.count { it == "late" }; val onLeave = st.count { it == "leave" || it == "unpaid" }
                val days = lastDays(7)
                val trend = days.map { (_, d) -> val k = AttData.key(d); entries.count { it.s("day") == k && it.d.has("inAt") }.toFloat() }
                Column(Modifier.padding(vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { open(Page.AttCompany(comp.id)) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(comp.d.optString("name"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${members.size} " + tr("people") + " · " + tr(if (comp.d.optString("ownerID") == me) "Owner" else "Admin"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Default.ChevronRight, tr("Open"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton({ showQR = comp }) { Icon(Icons.Default.QrCode, null); Spacer(Modifier.width(6.dp)); Text(tr("QR")) }
                    }
                    StatRow(Triple("Present today", "$present/${members.size}", { open(Page.AttCompany(comp.id)) }), Triple("Late", "$late", null), Triple("On leave", "$onLeave", null))
                    LineChartCard("Check-ins, last 7 days", "${trend.last().toInt()} today", days.map { it.first }, trend)
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }
    if (newCompany) NewCompanyDialog(app) { newCompany = false }
    showQR?.let { comp -> AttQRDialog(comp) { showQR = null } }
    showMyQR?.let { comp -> AttQRDialog(comp, onSite = true) { showMyQR = null } }
    leaveFor?.let { m -> LeaveDialog(app, m) { leaveFor = null } }
}

/** 13 Dec 2026 redesign: the month as a small calendar (weeks in rows, Sun–Sat), each day coloured by its status,
 *  today ringed, and a legend with this month's counts. The sideways strip hid today off-screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthStrip(app: AppState, m: Rec, c: JSONObject, all: List<Rec>) {
    val entries = all.filter { it.ak == "entry" && it.s("memberID") == m.id && !it.deleted }.associateBy { it.s("day") }
    val leaves = all.filter { it.ak == "leave" }; val hol = all.filter { it.ak == "holiday" }
    val today = AttData.key(System.currentTimeMillis())
    val days = monthDays()
    val status = days.associateWith { d -> val k = AttData.key(d); if (k > today) "none" else attStatus(m, c, d, entries[k], leaves, hol) }
    val counts = status.values.groupingBy { it }.eachCount()
    val first = Calendar.getInstance().apply { timeInMillis = days.first() }.get(Calendar.DAY_OF_WEEK) - 1
    Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(10.dp)) {
        Text(java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(days.first())), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.padding(top = 6.dp)) { listOf("S", "M", "T", "W", "T", "F", "S").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        val cells: List<Long?> = List(first) { null } + days
        cells.chunked(7).forEach { week ->
            Row(Modifier.padding(top = 3.dp)) {
                (0 until 7).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).padding(1.5.dp).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (d != null) {
                            val k = AttData.key(d); val st = status[d] ?: "none"
                            val blank = st == "none" || st == "open"
                            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)).background(if (blank) MaterialTheme.colorScheme.surfaceContainerHighest else Color(AttData.color(st)).copy(alpha = 0.88f))
                                .then(if (k == today) Modifier.border(2.dp, Brand, RoundedCornerShape(9.dp)) else Modifier), contentAlignment = Alignment.Center) {
                                Text(k.takeLast(2).trimStart('0'), style = MaterialTheme.typography.labelSmall, fontWeight = if (k == today) FontWeight.Bold else FontWeight.Medium,
                                    color = if (blank) MaterialTheme.colorScheme.onSurfaceVariant else Color.White)
                            }
                        }
                    }
                }
            }
        }
        val present = (counts["present"] ?: 0) + (counts["grace"] ?: 0) + (counts["late"] ?: 0)
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(Triple("present", tr("Present"), present), Triple("late", tr("Late"), counts["late"] ?: 0), Triple("halfday", tr("Half day"), counts["halfday"] ?: 0),
                Triple("absent", tr("Absent"), counts["absent"] ?: 0), Triple("leave", tr("Leave"), (counts["leave"] ?: 0) + (counts["unpaid"] ?: 0))).forEach { (k, l, n) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(AttData.color(k)).copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(Color(AttData.color(k))))
                    Text(" $l $n", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewCompanyDialog(app: AppState, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var start by remember { mutableStateOf("9:30") }
    var end by remember { mutableStateOf("18:30") }
    val off = remember { mutableStateListOf(1) }
    val scope = rememberCoroutineScope()
    fun mins(s: String) = s.split(":").let { (it.getOrNull(0)?.toIntOrNull() ?: 9) * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("New company")) }, text = {
        Column {
            OutlinedTextField(name, { name = it }, label = { Text(tr("Company / team name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row { OutlinedTextField(start, { start = it }, label = { Text(tr("Duty from (24h)")) }, singleLine = true, modifier = Modifier.weight(1f)); Spacer(Modifier.width(6.dp))
                OutlinedTextField(end, { end = it }, label = { Text(tr("Duty to (24h)")) }, singleLine = true, modifier = Modifier.weight(1f)) }
            Text(tr("Weekly off"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
            FlowRow { listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEachIndexed { i, d ->
                FilterChip(i + 1 in off, { if (i + 1 in off) off.remove(i + 1) else off.add(i + 1) }, label = { Text(d) }, modifier = Modifier.padding(end = 4.dp)) } }
        }
    }, confirmButton = { TextButton({ app.run(scope) { app.sync.attCreateCompany(name.trim(), mins(start), mins(end), off.toList()) }; app.toast = tr("Company created — open it and tap “Rules & settings” to set grace, QR, selfie and location."); onDone() }, enabled = name.isNotBlank()) { Text(tr("Create")) } },
        dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LeaveDialog(app: AppState, m: Rec, onDone: () -> Unit) {
    val comp = app.store.attRec(m.s("companyID")) ?: return
    val types = comp.d.optJSONArray("leaveTypes")?.strings()?.filter { it.isNotBlank() }?.ifEmpty { null } ?: listOf("Casual", "Sick", "Earned")
    var type by remember { mutableStateOf(types.first()) }
    var from by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var to by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var half by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    var pick by remember { mutableIntStateOf(0) }
    val staff = isStaff(comp.d, app.store.me)
    val scope = rememberCoroutineScope()
    // Mutual duty swap: colleagues I can see in the company, else my iTeam contacts.
    var swapOn by remember { mutableStateOf(false) }
    var swapTo by remember { mutableStateOf("") }
    val swapChoices = remember(app.tick) {
        val me = app.store.me
        val ms = app.store.attList().filter { it.ak == "member" && !it.deleted && it.s("companyID") == comp.id && it.d.optString("userID").let { u -> u.isNotEmpty() && u != me } }
            .map { Triple("m:" + it.id, it.d.optString("userID"), it.memberName.ifEmpty { app.store.name(it.d.optString("userID")) }) }
        ms.ifEmpty { app.store.contactList().filter { it.userID != me }.map { Triple("u:" + it.userID, it.userID, it.name) } }
    }
    // Company rule: apply at least N days before; later = unpaid even if approved (not applied when staff record leave).
    val notice = comp.d.optInt("leaveNoticeDays", 0)
    val sick = leaveIsSick(type)
    val late = !staff && !sick && leaveIsLate(comp.d, from)
    // The company may not accept late requests at all; sick leave is exempt but needs the medical certificate.
    val casual = remember(app.tick, type, from, to, half) { app.sync.casualState(comp, m.id, type, from, if (half) from else maxOf(from, to), half, waiting = true) }
    val casualOver = !staff && casual?.over == true
    val blocked = (late && comp.d.optBoolean("leaveLateBlock"))
    val casualBlocked = casualOver && comp.d.optBoolean("casualBlock")
    val ctxL = androidx.compose.ui.platform.LocalContext.current
    val papers = remember { mutableStateListOf<android.net.Uri>() }
    var shotL by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickPapers = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { u -> if (u !in papers && papers.size < 5) papers.add(u) }
    }
    val takePaper = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok ->
        val u = shotL; shotL = null
        if (ok && u != null && papers.size < 5) papers.add(u)
    }
    val needsCertificate = !staff && sick && papers.isEmpty()
    AlertDialog(onDismissRequest = onDone, title = { Text(if (staff) "Record leave — ${m.memberName}" else "Apply for leave") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (blocked) NoteCard(tr("Too late to apply: the company needs %d days' notice. Pick a later date, or speak to your admin.").replace("%d", notice.toString()), warn = true, inset = false)
            else if (late) NoteCard(tr("Applied late — this leave will be unpaid, unless the owner or an admin makes an exception."), warn = true, inset = false)
            else if (notice > 0) NoteCard(tr("Company rule: apply for leave at least %d days before it starts. Leave applied later is unpaid, even if it is approved.").replace("%d", notice.toString()))
            FormLabel("Type of leave")
            FlowRow { types.forEach { t -> FilterChip(type == t, { type = t }, label = { Text(t) }, modifier = Modifier.padding(end = 4.dp)) } }
            if (casual != null) {
                Text(tr("Casual leave left this year") + ": " + casual.leftText, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                if (casualBlocked) NoteCard(tr("This is more than the casual leave left. Make it shorter, choose another type, or speak to your admin."), warn = true, inset = false)
                else if (casual.over) NoteCard(tr("More than the casual leave left — this leave will be unpaid. To keep the days you have paid, ask for them separately."), warn = true, inset = false)
            }
            FormLabel("When")
            PickRow(if (half) "Date" else "From", dateText(from)) { pick = 1 }
            if (!half) PickRow("To", dateText(to)) { pick = 2 }
            SwitchRow("Half day", half) { half = it }
            OutlinedTextField(reason, { reason = it }, label = { Text(tr("Reason")) }, modifier = Modifier.fillMaxWidth().padding(top = 3.dp))
            FormLabel("Attachments (medical certificate, letter…)")
            papers.forEachIndexed { n, u ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📎 " + finAttachName(ctxL, u, n), Modifier.weight(1f), maxLines = 1)
                    TextButton({ papers.remove(u) }) { Text(tr("Remove")) }
                }
            }
            val camGateL = rememberCameraGate()
            Row {
                OutlinedButton({ camGateL {
                    runCatching {
                        val f = java.io.File(java.io.File(ctxL.cacheDir, "open").apply { mkdirs() }, "fin-" + System.currentTimeMillis() + ".jpg")
                        val u = androidx.core.content.FileProvider.getUriForFile(ctxL, ctxL.packageName + ".files", f)
                        shotL = u; takePaper.launch(u)
                    } }
                }, enabled = papers.size < 5, modifier = Modifier.padding(end = 8.dp)) { Text("📷 " + tr("Take photo")) }
                OutlinedButton({ runCatching { pickPapers.launch(arrayOf("*/*")) } }, enabled = papers.size < 5) { Text("📎 " + tr("Choose files")) }
            }
            if (needsCertificate) NoteCard(tr("Sick leave needs the medical certificate attached before you can send it."), warn = true, inset = false)
            if (!staff) {
                FormLabel("Ask a colleague to take my duty")
                SwitchRow("Assign my duty (mutual agreement)", swapOn) { swapOn = it }
                if (swapOn) {
                    FormLabel("Colleague who takes my work")
                    FlowRow { swapChoices.forEach { c -> FilterChip(swapTo == c.first, { swapTo = c.first }, label = { Text(c.third) }, modifier = Modifier.padding(end = 4.dp)) } }
                    Text(tr("Your colleague is asked first. When they agree, the request goes to the admin (or the owner). When it is approved, your roster work on these days moves to them."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }, confirmButton = { TextButton(enabled = (!swapOn || swapTo.isNotEmpty()) && !blocked && !casualBlocked && !needsCertificate, onClick = {
        val files = papers.toList(); val appCtx = ctxL.applicationContext
        app.run(scope) {
            val sw = if (!staff && swapOn) swapChoices.firstOrNull { it.first == swapTo } else null
            val lv = AttData.leave(from, if (half) from else maxOf(from, to), half, type, !late && casual?.over != true, reason.trim()).also { if (late) it.put("late", true) }
            // Papers are encrypted here and uploaded once; the request carries their references (same as the iPhone).
            if (files.isNotEmpty()) {
                val refs = JSONArray()
                files.forEachIndexed { n, u -> val pr = Media.file(appCtx, u); app.sync.cloudKit.uploadBlob(pr.blob.first, pr.blob.second); refs.put(pr.att.json().put("name", finAttachName(appCtx, u, n))) }
                lv.put("files", refs)
            }
            if (sw != null) lv.put("swapUser", sw.second).put("swapName", sw.third)
            val lid = app.sync.attSaveLeave(comp, m, null, lv, if (staff && (comp.d.optString("ownerID") == app.store.me || m.d.optString("userID") != app.store.me)) "approved" else "pending")
            if (sw != null) app.sync.leaveAskSwap(comp, m, lid, lv, sw.second, sw.third, if (sw.first.startsWith("m:")) sw.first.removePrefix("m:") else "")
        }
        onDone()
    }) { Text(if (staff) "Save" else "Send request") } }, dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
    if (pick != 0) {
        val state = rememberDatePickerState(initialSelectedDateMillis = if (pick == 1) from else to)
        DatePickerDialog(onDismissRequest = { pick = 0 }, confirmButton = { TextButton({ state.selectedDateMillis?.let { v -> if (pick == 1) from = v + 43_200_000L else to = v + 43_200_000L }; pick = 0 }) { Text(tr("OK")) } }) { DatePicker(state) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AttCompanyScreen(app: AppState, id: String, onBack: () -> Unit) {
    var detailFor by remember { mutableStateOf<Rec?>(null) }
    val me = app.store.me
    val all = remember(app.tick) { app.store.attList().filter { it.s("companyID") == id } }
    val comp = all.firstOrNull { it.id == id } ?: run { Centered(tr("Not found")); return }
    val c = comp.d
    val owner = c.optString("ownerID") == me
    var rules by remember { mutableStateOf(false) }
    // Regular employees only — visiting (hourly) staff are never mixed in (own list, hours and payout).
    val members = all.filter { it.ak == "member" && !it.deleted && !it.isVisiting }.sortedBy { it.memberName.lowercase() }
    val visitors = all.filter { it.ak == "member" && !it.deleted && it.isVisiting }.sortedBy { it.memberName.lowercase() }
    var hoursOpen by remember { mutableStateOf(false) }
    var boardOpen by remember { mutableStateOf(false) }
    val leaves = all.filter { it.ak == "leave" }; val hol = all.filter { it.ak == "holiday" }
    var day by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val dk = AttData.key(day)
    val entries = all.filter { it.ak == "entry" && it.s("day") == dk && !it.deleted }.associateBy { it.s("memberID") }
    val statusOf = members.associate { it.id to attStatus(it, c, day, entries[it.id], leaves, hol) }
    val pending = all.filter { !it.deleted && it.status == "pending" && (it.ak == "leave" || it.ak == "visit" || (owner && it.ak in listOf("change", "holiday"))) }
    var marking by remember { mutableStateOf<Rec?>(null) }
    var linking by remember { mutableStateOf<Rec?>(null) }
    var oldData by remember { mutableStateOf<String?>(null) }
    var handOver by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var holiday by remember { mutableStateOf(false) }
    var pickDay by remember { mutableStateOf(false) }
    var leaveFor by remember { mutableStateOf<Rec?>(null) }
    val scope = rememberCoroutineScope()
    val ctxA = androidx.compose.ui.platform.LocalContext.current
    Scaffold(topBar = {
        // 9 Dec redesign: the bar keeps the name on one line and one button (PDF). The six bare icons that squeezed the
        // name into "Sunris / e / Trader" are now named buttons under the numbers.
        PremiumTopBar(c.optString("name"), onBack, colors = ModuleLook.colors("attendance")) {
                PdfButton("Attendance", "${c.optString("name")} — ${java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.ENGLISH).format(java.util.Date())}") {
                    val days = (1..java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH)).map { d -> java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_MONTH, d); set(java.util.Calendar.HOUR_OF_DAY, 12) }.timeInMillis }
                    val ents = all.filter { it.ak == "entry" && !it.deleted }
                    listOf("## Monthly register (P present · L late · H half · A absent · PL/UL leave · HO holiday · WO off)") + members.map { m ->
                        val codes = days.map { d -> AttData.code(attStatus(m, c, d, ents.firstOrNull { it.s("memberID") == m.id && it.s("day") == AttData.key(d) }, leaves, hol)) }
                        "${m.memberName}: " + codes.joinToString(" ") + "  — present ${codes.count { it in listOf("P", "G", "L") }}, absent ${codes.count { it == "A" }}"
                    }
                }
        }
        if (rules) AttRulesDialog(app, comp) { rules = false }
        if (hoursOpen) AttHoursScreen(app, comp) { hoursOpen = false }
        if (boardOpen) LeaderboardScreen(app, comp) { boardOpen = false }
    }, floatingActionButton = { ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Default.PersonAdd, null) }, text = { Text(tr("Add person")) }, modifier = Modifier.semantics { contentDescription = tr("Add person") }) }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item {
                val v = statusOf.values
                StatTiles("${v.count { it in listOf("present", "grace", "late", "halfday") }}" to "Present", "${v.count { it == "absent" }}" to "Absent", "${v.count { it == "leave" || it == "unpaid" }}" to "On leave")
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ day -= 86_400_000L }) { Icon(Icons.Default.ChevronLeft, "Previous day") }
                    TextButton({ pickDay = true }) { Text(dateText(day), fontWeight = FontWeight.Bold) }
                    IconButton({ day += 86_400_000L }, enabled = dk < AttData.key(System.currentTimeMillis())) { Icon(Icons.Default.ChevronRight, "Next day") }
                    Text("Duty ${AttData.clock(c.optInt("dutyStart", 570))}–${AttData.clock(c.optInt("dutyEnd", 1110))}", style = MaterialTheme.typography.labelSmall)
                }
                Row(Modifier.padding(start = 14.dp, top = 2.dp, bottom = 6.dp).horizontalScroll(rememberScrollState())) {
                    if (owner) ActionPill(Icons.Default.Tune, "Rules & settings") { rules = true }
                    ActionPill(Icons.Default.Schedule, "Working hours") { hoursOpen = true }
                    ActionPill(Icons.Default.EmojiEvents, "Leaderboard") { boardOpen = true }
                    ActionPill(Icons.Default.Celebration, "Holiday") { holiday = true }
                    if (owner) ActionPill(if (comp.d.optBoolean("archived")) Icons.Default.Unarchive else Icons.Default.Archive, if (comp.d.optBoolean("archived")) "Restore company" else "Archive company") {
                        app.run(scope) { app.sync.attArchive(comp, !comp.d.optBoolean("archived")) }; app.toast = if (comp.d.optBoolean("archived")) "Company restored" else "Company archived"
                    }
                }
            }
            if (pending.isNotEmpty()) {
                item { SectionHeader(tr("Needs your approval")) }
                items(pending, key = { "p" + it.id }) { r ->
                    val who = members.firstOrNull { it.id == r.s("memberID") }?.memberName ?: ""
                    val text = when (r.ak) {
                        "leave" -> "🌴 $who · ${r.d.optString("type")} leave ${dateText(SwiftDate.toMillis(r.d.optDouble("from")))}${if (r.d.optBoolean("halfDay")) " (half)" else " – " + dateText(SwiftDate.toMillis(r.d.optDouble("to")))}"
                        "holiday" -> "🎌 Holiday “${r.d.optString("name")}” on ${dateText(AttData.date(r.s("day")))}"
                        "visit" -> "🚗 $who · visit to ${r.d.optString("place")} · " + (r.d.dateMs("from")?.let { dateText(it) + " " + AttData.clock(AttData.minutes(it)) } ?: "") +
                            (r.d.dateMs("to")?.let { " – " + AttData.clock(AttData.minutes(it)) } ?: "") + r.d.optString("purpose").let { if (it.isEmpty()) "" else "\n$it" }
                        else -> "✏️ $who · ${dateText(AttData.date(r.s("day")))} → ${AttData.label(r.d.optString("proposedStatus").ifEmpty { "present" })}"
                    }
                    ListItem(headlineContent = { Text(text) }, supportingContent = { if (r.ak == "leave") Column {
                            if (r.d.optString("reason").isNotEmpty()) Text(r.d.optString("reason"))
                            // This phone decides from its own rule and the day the request was made.
                            val lateNow = leaveLateForStaff(comp.d, r)
                            if (lateNow) {
                                Text("⚠️ " + tr(if (comp.d.optBoolean("leaveLateBlock")) "Asked later than the company's notice rule, which does not allow late requests. Reject it, or approve it as an exception."
                                                else "Asked later than the company's notice rule — unpaid unless you approve it as paid."), color = Color(0xFFF57C00))
                                Text(tr("Approve as paid (exception)"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { app.run(scope) { app.sync.attDecideLeave(r, true, true) } }.padding(vertical = 4.dp))
                            }
                            app.sync.casualState(comp, r)?.let { q ->
                                Text((if (q.over) "⚠️ " else "") + q.staffText + (if (q.over) " " + tr("Over the limit — unpaid unless you approve it as paid.") else ""), color = if (q.over) Color(0xFFF57C00) else Color.Unspecified)
                                if (q.over && !lateNow) Text(tr("Approve as paid (exception)"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { app.run(scope) { app.sync.attDecideLeave(r, true, true) } }.padding(vertical = 4.dp))
                            }
                            // Comments between the owner and admins about this request (same thread as on the iPhone).
                            val adminConv = comp.d.optString("adminConvID")
                            if (adminConv.isNotEmpty()) {
                                var talk by remember(r.id) { mutableStateOf(false) }
                                val n = remember(app.tick, r.id) { app.store.bizList("talk").count { it.parentID == "att:${r.id}" && !it.deleted } }
                                Text("💬 " + tr("Comments") + (if (n > 0) " ($n)" else ""), color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { talk = !talk }.padding(vertical = 3.dp))
                                if (talk) TalkBlock(app, "att:${r.id}", "Leave · $who", adminConv)
                            }
                            val docs = r.d.optJSONArray("files")
                            if (docs != null) for (i in 0 until docs.length()) docs.optJSONObject(i)?.let { o ->
                                val att = Att.from(o)
                                Text("📎 " + att.name, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { app.openFile(scope, ctxA, att) }.padding(vertical = 3.dp))
                            }
                            if (leaveIsSick(r.d.optString("type")) && (docs == null || docs.length() == 0))
                                Text("🩺 " + tr("Sick leave with no medical certificate attached. Ask for it before approving."), color = MaterialTheme.colorScheme.error)
                            app.sync.leaveSwapCover(r)?.let { cv -> Text("🤝 " + when (cv.status) {
                                "accepted" -> "${cv.d.optString("toName")} agreed to take the work"
                                "declined" -> "${cv.d.optString("toName")} declined the duty swap"
                                else -> "Waiting for ${cv.d.optString("toName")} to agree to the duty swap" }, color = if (cv.status == "waiting") Color(0xFFF57C00) else Color.Unspecified) }
                        } },
                        trailingContent = { Row {
                            IconButton(enabled = !(r.ak == "leave" && app.sync.leaveSwapCover(r)?.status == "waiting"), onClick = { app.run(scope) { when (r.ak) { "leave" -> app.sync.attDecideLeave(r, true, !leaveLateForStaff(comp.d, r) && app.sync.casualState(comp, r)?.over != true && r.d.optBoolean("paid", true)); "visit" -> app.sync.attDecideVisit(r, true, ""); "holiday" -> app.sync.attSaveHoliday(comp, AttData.date(r.s("day")), r.d.optString("name"), r, "approved"); else -> app.sync.attDecideChange(r, true) } } }) { Icon(Icons.Default.Check, "Approve", tint = Color(0xFF34C759)) }
                            IconButton({ app.run(scope) { when (r.ak) { "leave" -> app.sync.attDecideLeave(r, false, true); "visit" -> app.sync.attDecideVisit(r, false, ""); "holiday" -> app.sync.attSaveHoliday(comp, AttData.date(r.s("day")), r.d.optString("name"), r, "rejected"); else -> app.sync.attDecideChange(r, false) } } }) { Icon(Icons.Default.Close, "Reject", tint = Color(0xFFFF3B30)) }
                        } })
                }
            }
            if (visitors.isNotEmpty()) {
                // Visiting staff: their own list, never mixed with the regular people below.
                item { SectionHeader(tr("Visiting staff") + " (${visitors.size})") }
                items(visitors, key = { "v" + it.id }) { m ->
                    val e = all.firstOrNull { it.ak == "entry" && !it.deleted && it.s("memberID") == m.id && it.s("day") == dk }
                    val pairs = e?.let { attPairs(it.d) }.orEmpty()
                    ListItem(headlineContent = { Text(m.memberName.ifEmpty { app.store.name(m.d.optString("userID")) } + " · " + tr("Visiting")) },
                        supportingContent = { Text(if (pairs.isEmpty()) tr("Not punched in") else pairs.joinToString(", ") { (a, b) -> time(a) + "–" + (b?.let { time(it) } ?: tr("in now")) }) },
                        trailingContent = { Text(AttHoursK.hm(e?.let { attWorked(it.d) } ?: 0), fontWeight = FontWeight.Bold) },
                        modifier = Modifier.clickable { detailFor = m })
                }
            }
            item { SectionHeader("People (${members.size})") }
            if (members.isEmpty()) item { Empty(tr("Add your team — people on iTeam get an invitation; others you mark yourself.")) }
            items(members, key = { it.id }) { m ->
                val st = statusOf[m.id] ?: "none"
                val e = entries[m.id]?.d
                val waiting = m.d.optString("userID").isNotEmpty() && !m.d.has("accepted")
                PersonThemed(app, m.d.optString("userID")) { ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent), modifier = Modifier.clickable { detailFor = m },
                    leadingContent = { Avatar(m.memberName.ifEmpty { "?" }, 40, photo = app.store.photoOf(m.d.optString("userID"))) },
                    headlineContent = { Text(m.memberName + if (m.status == "admin") " ⭐" else "") },
                    supportingContent = { Text(when { waiting -> "Invitation sent"; m.d.has("accepted") && !m.d.optBoolean("accepted") && m.d.optString("userID").isNotEmpty() -> "Declined"
                        // 13 Dec redesign: role, in/out times and how late, in one line ("Not punched yet" instead of an empty line).
                        else -> listOfNotNull(m.d.optString("designation").ifEmpty { null },
                            e?.optDoubleOrNull("inAt")?.let { val ms = SwiftDate.toMillis(it); val lateBy = AttData.minutes(ms) - m.dutyStart(comp.d)
                                "In ${time(ms)}" + (if (st == "late" && lateBy > 0) " (" + tr("late") + " ${lateBy} min)" else "") },
                            e?.optDoubleOrNull("outAt")?.let { "Out ${time(SwiftDate.toMillis(it))}" },
                            if (e?.has("inAt") != true && (st == "none" || st == "open" || st == "absent")) tr("Not punched yet") else null).joinToString(" · ") },
                        color = if (st == "late") Color(AttData.color("late")) else MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailingContent = { StatusChip(if (st == "none" || st == "open") "Not marked" else AttData.label(st), Color(AttData.color(if (st == "none") "off" else st))) }) }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }
    detailFor?.let { m -> MemberDetail(app, comp, m, onMark = { detailFor = null; marking = m }) { detailFor = null } }
    oldData?.let { u -> OldDataDialog(app, comp, u) { oldData = null } }
    handOver?.let { u -> HandOverDialog(app, comp, u) { handOver = null } }
    linking?.let { m ->
        PersonPicker(app) { picked ->
            linking = null
            if (!picked.isNullOrEmpty()) app.run(scope) {
                app.sync.attSaveMember(comp, m, JSONObject(m.d.toString()).put("userID", picked))
                app.toast = tr("Invitation sent. Their attendance shows here once they accept.")
            }
        }
    }
    marking?.let { m ->
        AlertDialog(onDismissRequest = { marking = null }, title = { Text("${m.memberName} · ${dateText(day)}") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FlowRow { AttData.statuses.forEach { s -> FilterChip(statusOf[m.id] == s, { app.run(scope) { app.sync.attSaveEntry(comp, m, entries[m.id], day, s) }; marking = null },
                    label = { Text(AttData.label(s)) }, modifier = Modifier.padding(end = 4.dp)) } }
                if (!owner && entries[m.id] != null) Text(tr("Changing a marked day goes to the owner for approval."), style = MaterialTheme.typography.labelSmall)
                TextButton({ leaveFor = m; marking = null }) { Text(tr("Record leave…")) }
                val u = m.d.optString("userID")
                if (owner && u.isNotEmpty() && m.d.optBoolean("accepted")) TextButton({ app.run(scope) { app.sync.attSetAdmin(comp, m, m.status != "admin") }; marking = null }) { Text(if (m.status == "admin") "Remove as admin" else "Make admin") }
                // Added without iTeam, now on iTeam: link the same record to their account (history stays).
                if (owner && u.isEmpty()) TextButton({ linking = m; marking = null }) { Text(tr("Link to their iTeam account")) }
                // Send their company data again (reinstall / new phone).
                if (u.isNotEmpty() && u != app.store.me && (owner || isStaff(comp.d, app.store.me))) {
                    TextButton({ oldData = u; marking = null }) { Text(tr("Send old data to their phone…")) }
                    TextButton({ handOver = u; marking = null }) { Text(tr("Hand over their work…")) }
                }
                // An earlier (removed) record of the same person: join it back so the history stays together.
                val old = if (owner) app.sync.attEarlierMember(comp.id, u, m.id) else null
                if (old != null) TextButton({ app.run(scope) { val n = app.sync.attMergeMember(comp, old, m); app.toast = "Joined — old history back, $n recent records moved" }; marking = null }) { Text(tr("Bring back old history")) }
                if (owner) TextButton({ app.run(scope) { app.sync.attDelete(m) }; marking = null }) { Text(tr("Remove from attendance"), color = MaterialTheme.colorScheme.error) }
                if (owner) TextButton({ app.run(scope) { app.sync.attRemoveEverywhere(comp, m) }; marking = null }) { Text(tr("Remove from all modules"), color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = { PlainButton({ marking = null }) { Text(tr("Close")) } })
    }
    if (adding) AddMemberDialog(app, comp) { adding = false }
    leaveFor?.let { m -> LeaveDialog(app, m) { leaveFor = null } }
    if (holiday) {
        var name by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { holiday = false }, title = { Text("Holiday on ${dateText(day)}") },
            text = { OutlinedTextField(name, { name = it }, label = { Text(tr("Name (e.g. Diwali)")) }, singleLine = true) },
            confirmButton = { TextButton({ app.run(scope) { app.sync.attSaveHoliday(comp, day, name.trim()) }; holiday = false }, enabled = name.isNotBlank()) { Text(tr("Save")) } },
            dismissButton = { TextButton({ holiday = false }) { Text(tr("Cancel")) } })
    }
    if (pickDay) {
        val state = rememberDatePickerState(initialSelectedDateMillis = day)
        DatePickerDialog(onDismissRequest = { pickDay = false }, confirmButton = { TextButton({ state.selectedDateMillis?.let { day = it + 43_200_000L }; pickDay = false }) { Text(tr("OK")) } }) { DatePicker(state) }
    }
}

@Composable
private fun AddMemberDialog(app: AppState, comp: Rec, onDone: () -> Unit) {
    var user by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var pick by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Add person")) }, text = {
        Column {
            OutlinedButton({ pick = true }, Modifier.fillMaxWidth()) { Text(if (user.isEmpty()) "Pick an iTeam contact (they punch in themselves)" else "iTeam: ${app.store.name(user)}") }
            Text(tr("…or someone without iTeam:"), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
            OutlinedTextField(first, { first = it }, label = { Text(tr("First name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(last, { last = it }, label = { Text(tr("Last name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(mobile, { mobile = it }, label = { Text(tr("Mobile")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
        }
    }, confirmButton = { TextButton({
        val f = first.trim().ifEmpty { app.store.name(user).substringBefore(" ") }
        val l = last.trim().ifEmpty { if (user.isNotEmpty()) app.store.name(user).substringAfter(" ", "") else "" }
        app.run(scope) { app.sync.attSaveMember(comp, null, AttData.member(user, f, l, mobile.trim())) }
        onDone()
    }, enabled = user.isNotEmpty() || first.isNotBlank()) { Text(tr("Add")) } }, dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
    if (pick) PersonPicker(app) { user = it ?: ""; pick = false }
}

// MARK: - Finance

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceHome(app: AppState, onBack: (() -> Unit)?) {
    val books = remember(app.tick) { app.sync.finBooks() }
    var book by remember { mutableStateOf("personal") }
    // Month shown (16 Dec 2026: ← month → with wheels), export choices, and the all-entries list.
    var month by remember { mutableLongStateOf(monthStart(System.currentTimeMillis())) }
    var what by remember { mutableStateOf("both") }
    var search by remember { mutableStateOf("") }
    var shown by remember { mutableIntStateOf(100) }
    var exporting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Rec?>(null) }
    // A scanned Finance QR: same book, month and income / expenses — only for the people of that book.
    FinLink.pending.value?.let { l ->
        LaunchedEffect(l) {
            FinLink.pending.value = null
            if (FinLink.mine(app, l)) {
                book = l.book; (l.period.to ?: l.period.from)?.let { month = monthStart(it) }; what = l.what
                FinLink.pendingEntry.value?.let { e -> FinLink.pendingEntry.value = null; app.store.finList().firstOrNull { it.id == e && !it.deleted }?.let { editing = it } }
            }
            else app.toast = tr("You are not a member") + " — " + tr("this report belongs to a company book you are not part of, or to someone else's personal finance.")
        }
    }
    val all = remember(app.tick, book) { app.store.finList().filter { it.s("book") == book && !it.deleted && it.s("kind") != "goal" } }
    val paidMonth = all.filter { it.status == "paid" && it.finDate >= month && it.finDate < monthAdd(month, 1) }
    val income = paidMonth.filter { it.isIn }.sumOf { it.amount }
    val expense = paidMonth.filter { !it.isIn }.sumOf { it.amount }
    val attention = all.filter { it.status == "due" || it.status == "pending" }.sortedBy { it.finDate }
    var adding by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    val comp = if (book == "personal") null else app.sync.attCompany(book)
    val isOwner = comp == null || comp.optString("ownerID") == app.store.me
    val moduleLines = remember(app.tick) { moduleMoney(app) }
    var emi by remember { mutableStateOf(false) }
    if (emi) EMICalculator(app, if (isOwner) book else null) { emi = false }
    var pro by remember { mutableStateOf(false) }
    var voucher by remember { mutableStateOf(false) }
    if (voucher) VoucherDialog(app, book, null) { voucher = false }
    if (pro) FinanceProTools(app, book, books.firstOrNull { it.first == book }?.second ?: "Finance", isOwner) { pro = false }
    var importing by remember { mutableStateOf(false) }
    if (importing) FinImportPage(app, book, books.firstOrNull { it.first == book }?.second ?: "Personal") { importing = false }
    Scaffold(topBar = { PremiumTopBar(tr("Finance"), onBack) { IconButton({ pro = true }) { Icon(Icons.Default.WorkspacePremium, tr("Finance Pro")) }
            IconButton({ emi = true }) { Icon(Icons.Default.Percent, tr("Loan & EMI calculator")) }
            IconButton({ voucher = true }) { Icon(Icons.Default.Receipt, tr("New receipt / voucher")) }
            IconButton({ importing = true }) { Icon(Icons.Default.UploadFile, tr("Import from Excel / Tally")) }
            IconButton({ exporting = true }) { Icon(Icons.Default.PictureAsPdf, tr("Export")) } } },
        floatingActionButton = { Row {
            ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Default.ArrowDownward, null) }, text = { Text(tr("Income")) },
                containerColor = Color(0xFFD7F5DD), contentColor = Color(0xFF0B5D2A), modifier = Modifier.semantics { contentDescription = tr("Income") })     // dark text: in dark mode it was white on pale green
            Spacer(Modifier.width(8.dp))
            ExtendedFloatingActionButton(onClick = { adding = false }, icon = { Icon(Icons.Default.ArrowUpward, null) }, text = { Text(tr("Expense")) },
                containerColor = Color(0xFFFFDDD9), contentColor = Color(0xFF8A1F14), modifier = Modifier.semantics { contentDescription = tr("Expense") })
        } }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item { ModuleGuides.Top(app, "finance", "Finance", listOf(Color(0xFF11998E), Color(0xFF38EF7D)), Icons.Default.AccountBalanceWallet, hasData = all.isNotEmpty()) }
            item { ReqInbox(app, listOf(2), "Stock requirements to pay") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                    books.forEach { (id, name) -> FilterChip(book == id, { book = id }, label = { Text(name) }, modifier = Modifier.padding(end = 6.dp)) }
                }
                MonthBar(month) { month = it }
                StatRow(Triple("Net", money(income - expense), null), Triple("Income", money(income), null), Triple("Spent", money(expense), null))
            }
            if (attention.isNotEmpty()) {
                item { SectionHeader(tr("Due & waiting approval")) }
                items(attention, key = { "a" + it.id }) { r ->
                    FinRow(r) { editing = r }
                    Row(Modifier.padding(start = 16.dp)) {
                        if (r.status == "due") TextButton({ app.run(scope) { app.sync.finMarkPaid(r) } }) { Text(tr("Mark paid")) }
                        if (r.status == "pending" && isOwner) {
                            TextButton({ app.run(scope) { app.sync.finDecide(r, true, "") } }) { Text(tr("Approve")) }
                            TextButton({ app.run(scope) { app.sync.finDecide(r, false, "") } }) { Text(tr("Reject")) }
                        }
                    }
                }
            }
            // 13 Dec redesign: what is due and the latest entries come first; the charts follow, then every entry.
            val list = all.filter { (it.status == "paid" || it.status == "rejected") && it.finDate >= month && it.finDate < monthAdd(month, 1) }.sortedByDescending { it.finDate }
            item { SectionHeader(monthTitle(month)) }
            if (list.isEmpty()) item { Empty(tr("No money recorded this month. Add income or an expense.")) }
            items(list.take(150), key = { "l" + it.id }) { r -> FinRow(r) { editing = r } }
            item {
                val days = lastDays(7)
                val spent = days.map { (_, start) -> all.filter { !it.isIn && it.status == "paid" && it.finDate >= start && it.finDate < start + 86_400_000 }.sumOf { it.amount }.toFloat() }
                BarChartCard("Spending · last 7 days", money(spent.sum().toDouble()), days.map { it.first }, spent)
            }
            items(ModuleCharts.finance(app, book), key = { "ch" + it.title }) { ChartCard(it) }
            finAllEntries(all, what, { what = it }, search, { search = it }, shown, { shown += 100 }) { editing = it }
            if (book == "personal") {
                val lines = moduleLines
                if (lines.isNotEmpty()) {
                    item { SectionHeader(tr("From your modules")) }
                    items(lines.take(60), key = { "m" + it.first.id }) { (r, isIn) ->
                        ListItem(headlineContent = { Text(r.title.ifEmpty { BizSpecs.spec(r.module)?.kind(r.kind)?.label ?: "" }) },
                            supportingContent = { Text("${BizSpecs.spec(r.module)?.title ?: ""} · ${r.status}") },
                            trailingContent = { Text((if (isIn) "+" else "−") + money(kotlin.math.abs(r.amount)), color = if (isIn) Color(0xFF2E7D32) else Color(0xFFC62828)) })
                    }
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }
    if (exporting) FinExportDialog(app, all, book, books.firstOrNull { it.first == book }?.second ?: "Finance", month) { exporting = false }
    adding?.let { isIn -> FinEditor(app, null, book, isIn, isOwner) { adding = null } }
    editing?.let { r -> FinEditor(app, r, book, r.isIn, isOwner) { editing = null } }
}

/** Money recorded in record modules (read-through, like the iPhone). */
private fun moduleMoney(app: AppState): List<Pair<Rec, Boolean>> = app.store.bizList().filter { !it.deleted && it.amount != 0.0 && it.owner == app.store.me && (it.parentID.isNotEmpty() || it.module == "bills") }.mapNotNull { r ->
    val isIn = when (r.module to r.kind) {
        "khata" to "got", "rent" to "payment", "khata" to "gave", "tuition" to "fee", "legal" to "fee", "clinic" to "bill" -> true
        "rent" to "charge" -> if (r.status != "Paid") true else null
        "bills" to "bill", "kids" to "fee", "travel" to "booking", "travel" to "expense", "petcare" to "vet", "petcare" to "grooming" -> false
        else -> null
    } ?: return@mapNotNull null
    r to isIn
}.sortedByDescending { it.first.due ?: it.first.date ?: it.first.created }

@Composable
private fun FinRow(r: Rec, onClick: () -> Unit) {
    // 13 Dec redesign: money in / out at a glance — a green ↓ or red ↑ tile, the amount large on the right.
    val c = if (r.isIn) Color(0xFF16A34A) else Color(0xFFDC2626)
    RowCard(onClick) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
            Icon(if (r.isIn) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward, null, tint = c, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(r.d.optString("title").ifEmpty { r.s("category") }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(dateText(r.finDate), r.s("category"), r.d.optString("party")).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (r.status != "paid") Row(Modifier.padding(top = 3.dp)) { StatusPill(tr(r.status), false, warn = r.status == "rejected") }
        }
        Text((if (r.isIn) "+" else "−") + money(r.amount), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = c, modifier = Modifier.padding(start = 8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FinEditor(app: AppState, existing: Rec?, from: String, isIn: Boolean, ownerOfFrom: Boolean, onDone: () -> Unit) {
    // The book the screen was opened from; the person can change it below.
    var book by remember { mutableStateOf(from) }
    val books = remember { app.sync.finBooks() }
    val canMove = existing == null || ownerOfFrom || existing.s("by").ifEmpty { existing.owner } == app.sync.me
    val isOwner = if (book == from) ownerOfFrom else (book == "personal" || app.store.attRec(book)?.d?.optString("ownerID") == app.sync.me)
    val d0 = existing?.d
    var amount by remember { mutableStateOf(existing?.amount?.let { fmtQty(it) } ?: "") }
    var title by remember { mutableStateOf(d0?.optString("title") ?: "") }
    var party by remember { mutableStateOf(d0?.optString("party") ?: "") }
    var category by remember { mutableStateOf(existing?.s("category") ?: (if (isIn) Fin.incomeCategories else Fin.expenseCategories).first()) }
    var mode by remember { mutableStateOf(d0?.optString("mode") ?: "Cash") }
    var repeat by remember { mutableStateOf(d0?.optString("repeatRule") ?: "none") }
    var chequeNo by remember { mutableStateOf(d0?.optString("chequeNo") ?: "") }
    var chequeBank by remember { mutableStateOf(d0?.optString("chequeBank") ?: "") }
    var date by remember { mutableLongStateOf(existing?.finDate ?: System.currentTimeMillis()) }
    var due by remember { mutableStateOf(existing?.status == "due") }
    var pick by remember { mutableStateOf(false) }
    var voucher by remember { mutableStateOf(false) }
    if (voucher && existing != null) VoucherDialog(app, book, existing) { voucher = false }
    val scope = rememberCoroutineScope()
    val ctxF = androidx.compose.ui.platform.LocalContext.current
    val kept = remember { mutableStateListOf<JSONObject>().apply { d0?.optJSONArray("files")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { add(it) } } } }
    val added = remember { mutableStateListOf<android.net.Uri>() }
    var shot by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickFiles = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { u -> if (u !in added && kept.size + added.size < 10) added.add(u) }
    }
    val takeShot = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok ->
        val u = shot; shot = null
        if (ok && u != null && kept.size + added.size < 10) added.add(u)
    }
    val camGateF = rememberCameraGate()
    AlertDialog(onDismissRequest = onDone, title = { Text((if (existing == null) "New " else "Edit ") + if (isIn) "income" else "expense") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            ScanButton(app, remember { ScanSpec("Scan a bill or receipt", "a bill, invoice, receipt or payment slip", listOf(ScanField("title", "What it is for"),
                ScanField("party", if (isIn) "Received from" else "Paid to"), ScanField("amount", "Total amount", ScanType.MONEY), ScanField("date", "Date", ScanType.DATE),
                ScanField("chequeNo", "Cheque number"))) }) { o ->
                o.str("title")?.let { title = it }; o.str("party")?.let { party = it }; o.amountText("amount")?.let { amount = it }
                o.date("date")?.let { date = it }; o.str("chequeNo")?.let { chequeNo = it }
            }
            if (canMove && books.size > 1) {
                FormLabel("Book")
                Row(Modifier.horizontalScroll(rememberScrollState())) { books.forEach { b -> FilterChip(book == b.first, { book = b.first }, label = { Text(b.second) }, modifier = Modifier.padding(end = 4.dp)) } }
                if (existing != null && book != from) Text(tr("Saving moves this entry out of the old book and into this one."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedTextField(amount, { amount = it }, label = { Text(Currency.label("Amount")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, color = if (isIn) Color(0xFF0E9F6E) else Color(0xFFD64545)),
                prefix = { Text(Currency.symbol.trim() + " ", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) })
            OutlinedTextField(title, { title = it }, label = { Text(tr("What for")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            OutlinedTextField(party, { party = it }, label = { Text(if (isIn) "From" else "Paid to") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            FormLabel("Category")
            FlowRow { (if (isIn) Fin.incomeCategories else Fin.expenseCategories).forEach { c -> FilterChip(category == c, { category = c }, label = { Text(c) }, modifier = Modifier.padding(end = 4.dp)) } }
            FormLabel("Mode")
            FlowRow { Fin.modes.forEach { c -> FilterChip(mode == c, { mode = c }, label = { Text(c) }, modifier = Modifier.padding(end = 4.dp)) } }
            if (mode == "Cheque") {
                OutlinedTextField(chequeNo, { chequeNo = it }, label = { Text(tr("Cheque no.")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                OutlinedTextField(chequeBank, { chequeBank = it }, label = { Text(tr("Bank")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            }
            FormLabel("When")
            PickRow("Date", dateText(date)) { pick = true }
            SwitchRow("Not paid yet (due)", due) { due = it }
            FormLabel("Repeats")
            FlowRow { Fin.repeats.forEach { c -> FilterChip(repeat == c, { repeat = c }, label = { Text(if (c == "none") "Once" else c.replaceFirstChar { it.uppercase() }) }, modifier = Modifier.padding(end = 4.dp)) } }
            // Receipt, bill, invoice (15 Dec 2026): photos and papers on the entry, same as the iPhone.
            FormLabel("Receipt, bill, invoice")
            kept.forEach { o ->
                val att = Att.from(o)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📎 " + att.name, Modifier.weight(1f).clickable { app.openFile(scope, ctxF, att) }.padding(vertical = 6.dp),
                        color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    TextButton({ kept.remove(o) }) { Text(tr("Remove")) }
                }
            }
            added.forEachIndexed { n, u ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📎 " + finAttachName(ctxF, u, n), Modifier.weight(1f), maxLines = 1)
                    TextButton({ added.remove(u) }) { Text(tr("Remove")) }
                }
            }
            Row {
                OutlinedButton({ camGateF {
                    runCatching {
                        val f = java.io.File(java.io.File(ctxF.cacheDir, "open").apply { mkdirs() }, "fin-" + System.currentTimeMillis() + ".jpg")
                        val u = androidx.core.content.FileProvider.getUriForFile(ctxF, ctxF.packageName + ".files", f)
                        shot = u; takeShot.launch(u)
                    } }
                }, enabled = kept.size + added.size < 10, modifier = Modifier.padding(end = 8.dp)) { Text("📷 " + tr("Take photo")) }
                OutlinedButton({ runCatching { pickFiles.launch(arrayOf("*/*")) } }, enabled = kept.size + added.size < 10) { Text("📎 " + tr("Choose files")) }
            }
            if (!isOwner) NoteCard(tr("Company money you add goes to the owner for approval."), inset = false)
            if (existing != null) FilledTonalButton({ voucher = true }, Modifier.padding(top = 8.dp)) { Text(tr(if (isIn) "Receipt (PDF)" else "Payment voucher (PDF)")) }
            // What this money was for: connect the task, meeting, case or order it belongs to (15 Dec 2026).
            if (existing != null) TrailBlock(app, "fin:${existing.id}", existing.d.optString("title").ifEmpty { existing.s("category") },
                if (book == "personal") "" else app.store.attList().firstOrNull { it.id == book }?.d?.optString("adminConvID").orEmpty(), null)
            // Comments: seen by the company's owner and admins (the people who share this book).
            if (existing != null && book != "personal") app.store.attList().firstOrNull { it.id == book }?.d?.optString("adminConvID")?.takeIf { it.isNotEmpty() }?.let { g ->
                TalkBlock(app, "fin:${existing.id}", existing.d.optString("title"), g)
            }
        }
    }, confirmButton = { TextButton({
        val data = (d0?.let { JSONObject(it.toString()) } ?: Fin.data()).put("title", title.trim()).put("party", party.trim()).put("mode", mode).put("repeatRule", repeat)
            .apply { if (mode == "Cheque") { put("chequeNo", chequeNo.trim()).put("chequeBank", chequeBank.trim()); if (optString("chequeStatus").isEmpty()) put("chequeStatus", "issued") } }
        val status = if (!isOwner && existing == null) "pending" else if (due) "due" else "paid"
        val to = book
        val keep = kept.toList(); val fresh = added.toList(); val appCtx = ctxF.applicationContext
        app.run(scope) {
            // New photos and papers are encrypted here and uploaded once; the entry carries their references.
            val blobs = HashMap<String, ByteArray>()
            val refs = JSONArray(); keep.forEach { refs.put(it) }
            fresh.forEachIndexed { n, u ->
                val pr = Media.file(appCtx, u)
                refs.put(pr.att.json().put("name", finAttachName(appCtx, u, n))); blobs[pr.blob.first] = pr.blob.second
            }
            data.put("files", refs)
            if (existing != null && to != from) { app.sync.finDelete(existing); app.sync.finSave(null, to, date, num(amount), if (isIn) "in" else "out", status, category, data, files = blobs) }
            else app.sync.finSave(existing, to, date, num(amount), if (isIn) "in" else "out", status, category, data, files = blobs)
        }
        onDone()
    }, enabled = num(amount) > 0) { Text(tr("Save")) } }, dismissButton = { Row {
        if (existing != null) TextButton({ app.run(scope) { app.sync.finDelete(existing) }; onDone() }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) }
        TextButton(onDone) { Text(tr("Cancel")) }
    } })
    if (pick) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date)
        DatePickerDialog(onDismissRequest = { pick = false }, confirmButton = { TextButton({ state.selectedDateMillis?.let { date = it + 43_200_000L }; pick = false }) { Text(tr("OK")) } }) { DatePicker(state) }
    }
}


/** Office QR for managers: live code (changes every 30 s) or today's code to print/share for the door. */
@Composable
fun AttQRDialog(comp: Rec, onSite: Boolean = false, onDone: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // onSite: an employee with "Can show the office QR" — the code appears only while this phone is at the office (re-checked every 30 s).
    var gate by remember { mutableStateOf(if (onSite) "Checking that you are at the office…" else "") }
    if (onSite) LaunchedEffect(comp.id) {
        while (true) {
            val c = comp.d; val oLat = c.optDouble("lat", 0.0); val oLon = c.optDouble("lon", 0.0); val radius = c.optDouble("radius", 200.0).takeIf { it > 0 } ?: 200.0
            gate = if (oLat == 0.0 && oLon == 0.0) "The office location is not set yet. Ask the owner to set it in Attendance → Rules & settings."
            else {
                val l = runCatching { Nearby.locate(ctx, precise = true) }.getOrNull()
                if (l == null) "Couldn't get your location. Turn on Location for iTeam and try again."
                else { val dist = FloatArray(1).also { android.location.Location.distanceBetween(l.latitude, l.longitude, oLat, oLon, it) }[0]
                    if (dist <= radius) "" else "You are about ${dist.toInt()} m from the office (allowed ${radius.toInt()} m). The QR appears when you are at the office." }
            }
            kotlinx.coroutines.delay(30_000)
        }
    }
    val secret = comp.d.optString("qrSecret")
    val qrMode = comp.d.optString("qrMode", "")
    var daily by remember { mutableStateOf(qrMode == "daily") }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); now = System.currentTimeMillis() } }
    val token = if (secret.isEmpty()) "" else if (daily) AttQR.daily(comp.id, secret, now) else AttQR.live(comp.id, secret, now)
    val bmp = remember(token) { if (token.isEmpty()) null else runCatching { com.journeyapps.barcodescanner.BarcodeEncoder().encodeBitmap(token, com.google.zxing.BarcodeFormat.QR_CODE, 700, 700) }.getOrNull() }
    AlertDialog(onDone, confirmButton = { TextButton(onDone) { Text(tr("Done")) } },
        dismissButton = if (daily && bmp != null && !onSite) { {
            TextButton({
                val f = java.io.File(ctx.cacheDir, "attendance-qr.png"); f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/png")
                    .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share or print today's QR"))
            }) { Text(tr("Share / print")) }
        } } else null,
        title = { Text(comp.d.optString("name")) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (gate.isNotEmpty()) { Text(tr(gate)); return@Column }
                if (qrMode.isEmpty() && !onSite) Row { FilterChip(!daily, { daily = false }, { Text(tr("Live (30 s)")) }); Spacer(Modifier.width(8.dp)); FilterChip(daily, { daily = true }, { Text(tr("Today's QR")) }) }
                Spacer(Modifier.height(10.dp))
                if (bmp == null) Text(tr("This phone hasn't received the company's QR key yet. Pull to refresh, or ask the owner."))
                else androidx.compose.foundation.Image(bmp.asImageBitmap(), "Attendance QR", Modifier.size(260.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(10.dp))
                Spacer(Modifier.height(8.dp))
                Text(if (daily) "Valid all day today — print it for the door. A new code is made every day." else "New code in ${AttQR.secondsLeft(now)} s — a photo of it can't be reused later.",
                    style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        })
}


/** One employee: month calendar, totals, and every day with in/out times, method and both punch selfies (like iPhone). */
@Composable
private fun MemberDetail(app: AppState, comp: Rec, m: Rec, onMark: () -> Unit, onDone: () -> Unit) {
    val all = remember(app.tick) { app.store.attList().filter { it.s("companyID") == comp.id } }
    val c = comp.d
    val entries = all.filter { it.ak == "entry" && it.s("memberID") == m.id && !it.deleted }.sortedByDescending { it.s("day") }
    val leaves = all.filter { it.ak == "leave" && it.s("memberID") == m.id && !it.deleted }
    var photo by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    fun bmp(b64: String): android.graphics.Bitmap? = runCatching {
        val raw = android.util.Base64.decode(b64, android.util.Base64.DEFAULT); android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.size)
    }.getOrNull()
    FullPage(onDone, look = "attendance") {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            LazyColumn(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) {
                item {
                    PersonThemed(app, m.d.optString("userID")) { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                        IconButton(onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                        Avatar(m.memberName.ifEmpty { "?" }, 44, photo = app.store.photoOf(m.d.optString("userID")))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.memberName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(if (m.status == "admin") "Admin" else "Employee", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onMark) { Text(tr("Mark today")) }
                    } }
                }
                if (isStaff(c, app.store.me)) item {
                    // Punch rules for this person: company rule, or required / not required just for them.
                    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) { Column(Modifier.padding(12.dp)) {
                        Text(tr("Punch rules for this person"), fontWeight = FontWeight.SemiBold)
                        listOf("needQR" to "QR scan", "needPhoto" to "Selfie", "needGeo" to "Location").forEach { (k, n) ->
                            var v by remember(m.id, k) { mutableStateOf(if (m.d.has(k) && !m.d.isNull(k)) (if (m.d.optBoolean(k)) 1 else 2) else 0) }
                            Text(tr(n), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                listOf(0 to tr("Company rule") + " (" + tr(if (c.optBoolean(k)) "required" else "not required") + ")", 1 to tr("Required"), 2 to tr("Not required")).forEach { (i, label) ->
                                    FilterChip(v == i, { v = i; app.bg { app.sync.attSaveMember(comp, m, JSONObject(m.d.toString()).apply { if (i == 0) remove(k) else put(k, i == 1) }) } }, { Text(label) }, Modifier.padding(end = 6.dp))
                                }
                            }
                        }
                        val u = m.d.optString("userID")
                        if (u.isNotEmpty() && !isStaff(c, u) && c.optString("ownerID") == app.store.me) {
                            var shows by remember(m.id) { mutableStateOf(canShowQR(c, u)) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("Can show the office QR to others"), Modifier.weight(1f))
                                Switch(shows, { on -> shows = on; app.bg {
                                    val list = (c.optJSONArray("qrShowers")?.strings() ?: emptyList()).filter { it != u } + (if (on) listOf(u) else emptyList())
                                    app.sync.attSaveCompany(comp, JSONObject(c.toString()).apply { if (list.isEmpty()) remove("qrShowers") else put("qrShowers", org.json.JSONArray(list)) })
                                } })
                            }
                        }
                        Text(tr("Use this for someone who arrives before the admin: turn off QR scan for them, or let them show the office QR — it appears on their phone only while they are at the office."), style = MaterialTheme.typography.bodySmall)
                    } }
                    // Visiting staff: paid by the hour, kept apart from regular employees.
                    var vis by remember(m.id) { mutableStateOf(m.isVisiting) }
                    var rate by remember(m.id) { mutableStateOf(m.d.optDouble("hourlyRate", 0.0).let { if (it.isNaN() || it == 0.0) "" else it.toString() }) }
                    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) { Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("Visiting staff (paid by the hour)"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            Switch(vis, { vis = it; app.bg { app.sync.attSaveMember(comp, m, JSONObject(m.d.toString()).apply { if (it) put("visiting", true) else remove("visiting") }) } })
                        }
                        if (vis) Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(rate, { rate = it.filter { ch -> ch.isDigit() || ch == '.' } }, Modifier.weight(1f), label = { Text(Currency.label("Rate per hour")) }, singleLine = true)
                            TextButton({ val v = rate.toDoubleOrNull() ?: 0.0; app.bg { app.sync.attSaveMember(comp, m, JSONObject(m.d.toString()).apply { if (v > 0) put("hourlyRate", v) else remove("hourlyRate") }) }; app.toast = tr("Saved") }) { Text(tr("Save")) }
                        }
                        Text(tr("Visiting staff are kept apart from regular employees: own list, own hours and payout, not in late marks, leave or payable days. They punch in and out with a selfie, as many times a day as needed."),
                            style = MaterialTheme.typography.bodySmall)
                    } }
                }
                item { Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) { MonthStrip(app, m, c, all) } } }
                item {
                    val withIn = entries.filter { it.d.has("inAt") }
                    val late = entries.count { it.d.optString("status") == "late" }
                    StatRow(Triple("Days punched", "${withIn.size}", null), Triple("Late", "$late", null), Triple("Leaves", "${leaves.size}", null))
                }
                item { SectionTitle(tr("Day by day")) }
                if (entries.isEmpty()) item { Text(tr("No attendance yet."), modifier = Modifier.padding(8.dp)) }
                items(entries, key = { it.id }) { e ->
                    val d = e.d
                    val inT = d.optDoubleOrNull("inAt")?.let { time(SwiftDate.toMillis(it)) }
                    val outT = d.optDoubleOrNull("outAt")?.let { time(SwiftDate.toMillis(it)) }
                    val st = d.optString("status").ifEmpty { if (inT != null) "present" else "none" }
                    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.background(Color(AttData.color(st)), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp)) { Text(AttData.code(st), color = Color.White, fontWeight = FontWeight.Bold) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.s("day"), fontWeight = FontWeight.SemiBold)
                                if (d.has("more")) Text(attPairs(d).joinToString(", ") { (a, b) -> time(a) + "–" + (b?.let { time(it) } ?: "?") } + " · " + AttHoursK.hm(attWorked(d)),
                                    style = MaterialTheme.typography.bodySmall)
                                Text(listOfNotNull(inT?.let { "In $it" }, outT?.let { "Out $it" }, d.optString("method").takeIf { it.isNotEmpty() }?.let { "by $it" },
                                    d.optString("markedBy").takeIf { it.isNotEmpty() && it != m.d.optString("userID") }?.let { "marked by ${app.store.name(it)}" }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall)
                                d.optString("note").takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                            listOf("photoInRef", "photoOutRef").forEach { k -> d.optJSONObject(k)?.let { j -> PunchRefImage(app, j) { photo = it } } }
                            listOf("photoIn", "photoOut").forEach { k ->
                                d.optString(k).takeIf { it.isNotEmpty() }?.let { b ->
                                    val img = remember(b) { bmp(b) }
                                    if (img != null) androidx.compose.foundation.Image(img.asImageBitmap(), k, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        modifier = Modifier.padding(start = 6.dp).size(40.dp).clip(CircleShape).clickable { photo = img })
                                }
                            }
                        }
                    }
                }
                if (leaves.isNotEmpty()) {
                    item { SectionTitle(tr("Leaves")) }
                    items(leaves, key = { it.id }) { l -> Text("${l.d.optString("type")} · ${l.d.optDoubleOrNull("from")?.let { dateText(SwiftDate.toMillis(it)) } ?: ""} → ${l.d.optDoubleOrNull("to")?.let { dateText(SwiftDate.toMillis(it)) } ?: ""} · ${l.status}", modifier = Modifier.padding(vertical = 4.dp)) }
                }
                item { Spacer(Modifier.height(40.dp)) }
            }
        }
    }
    photo?.let { b -> androidx.compose.ui.window.Dialog({ photo = null }) {
        androidx.compose.foundation.Image(b.asImageBitmap(), "Punch photo", Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { photo = null })
    } }
}


/** Going out during work hours: the employee asks; the owner approves or rejects (an Approval in their chat). */
/** "2:00 PM", "2 pm", "14:30" → today at that time. */
private fun visitTime(t: String): Long? {
    val x = t.trim().uppercase().replace(".", "")
    if (x.isEmpty()) return null
    for (f in listOf("h:mm a", "h:mma", "h a", "ha", "H:mm")) {
        val p = runCatching { java.text.SimpleDateFormat(f, java.util.Locale.US).apply { isLenient = false }.parse(x) }.getOrNull() ?: continue
        val src = java.util.Calendar.getInstance().apply { time = p }
        return java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, src.get(java.util.Calendar.HOUR_OF_DAY)); set(java.util.Calendar.MINUTE, src.get(java.util.Calendar.MINUTE))
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    return null
}

@Composable
private fun VisitDialog(app: AppState, comp: Rec, onDone: () -> Unit) {
    var place by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf("") }
    var leave by remember { mutableStateOf("") }
    var back by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val owner = comp.d.optString("ownerID")
    AlertDialog(onDone, title = { Text(tr("Request a visit")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(place, { place = it }, label = { Text(tr("Where (client, site, office…)")) }, singleLine = true)
            OutlinedTextField(purpose, { purpose = it }, label = { Text(tr("Purpose")) })
            Row { OutlinedTextField(leave, { leave = it }, label = { Text(tr("Leave at")) }, placeholder = { Text(tr("2:00 PM")) }, singleLine = true, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp)); OutlinedTextField(back, { back = it }, label = { Text(tr("Back by")) }, placeholder = { Text(tr("4:00 PM")) }, singleLine = true, modifier = Modifier.weight(1f)) }
            Text(tr("Goes to the owner and admins for approval."), style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton({
        // Sent through the company (like leave): the owner and every admin get it, on iPhone and Android, and it shows in Approvals.
        val member = app.store.attList().firstOrNull { it.ak == "member" && !it.deleted && it.s("companyID") == comp.id && it.d.optString("userID") == app.store.me }
        if (member == null) { app.toast = tr("You're not a member of this company"); onDone(); return@TextButton }
        val now = System.currentTimeMillis()
        val fromMs = visitTime(leave) ?: now
        val toMs = (visitTime(back) ?: (fromMs + 2 * 3_600_000L)).coerceAtLeast(fromMs)
        val d = org.json.JSONObject().put("place", place.trim()).put("purpose", purpose.trim())
            .put("from", SwiftDate.from(fromMs)).put("to", SwiftDate.from(toMs)).put("decidedBy", "").put("note", "")
        app.run(scope) {
            app.sync.attSaveVisit(comp, member, null, d, "pending")
            app.toast = tr("Visit request sent")
        }
        onDone()
    }, enabled = place.isNotBlank()) { Text(tr("Send")) } }, dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
}


private fun finAttachName(ctx: android.content.Context, u: android.net.Uri, n: Int): String {
    val name = runCatching { ctx.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull().orEmpty()
    return if (name.isEmpty() || name.startsWith("fin-")) "Photo ${n + 1}.jpg" else name
}


/** 23 Dec 2026: a punch photo that came as a file. It is fetched once and kept on this phone; tap shows it large. */
@Composable
fun PunchRefImage(app: AppState, ref: JSONObject, onOpen: (android.graphics.Bitmap) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val att = remember(ref.optString("id")) { runCatching { Att.from(ref) }.getOrNull() } ?: return
    var img by remember(att.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(att.id) {
        img = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { android.graphics.BitmapFactory.decodeFile(Media.load(ctx, app.sync.cloudKit, att).path) }.getOrNull()
        }
    }
    val b = img
    if (b != null) androidx.compose.foundation.Image(b.asImageBitmap(), "punch photo", contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = Modifier.padding(start = 6.dp).size(40.dp).clip(CircleShape).clickable { onOpen(b) })
    else Box(Modifier.padding(start = 6.dp).size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
}
