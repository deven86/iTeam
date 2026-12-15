package com.jondhale.iteam

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import org.json.JSONObject

/** Attendance → Rules & settings (same fields as iPhone): name, duty hours, grace, half day, weekly off, how staff punch
 *  (own phone, QR, selfie, location + office radius), kiosk, leave types, QR key, close company. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AttRulesDialog(app: AppState, comp: Rec, onDone: () -> Unit) {
    val c = comp.d
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(c.optString("name")) }
    var start by remember { mutableIntStateOf(c.optInt("dutyStart", 570)) }
    var end by remember { mutableIntStateOf(c.optInt("dutyEnd", 1110)) }
    var grace by remember { mutableIntStateOf(c.optInt("grace", 15)) }
    var half by remember { mutableIntStateOf(c.optInt("halfDayAfter", 60)) }
    val off = remember { mutableStateListOf<Int>().apply { c.optJSONArray("weeklyOff")?.let { a -> for (i in 0 until a.length()) add(a.optInt(i)) } } }
    var selfPunch by remember { mutableStateOf(c.optBoolean("selfPunch", true)) }
    var needQR by remember { mutableStateOf(c.optBoolean("needQR")) }
    var qrMode by remember { mutableStateOf(c.optString("qrMode", "")) }
    var needPhoto by remember { mutableStateOf(c.optBoolean("needPhoto")) }
    var watchPunch by remember { mutableStateOf(c.optBoolean("watchPunch")) }
    var faceCheck by remember { mutableStateOf(c.optString("faceCheck").ifEmpty { "face" }) }
    var photoDays by remember { mutableIntStateOf(c.optInt("photoDays", 60).takeIf { it > 0 } ?: 60) }
    var needGeo by remember { mutableStateOf(c.optBoolean("needGeo")) }
    var lat by remember { mutableDoubleStateOf(c.optDouble("lat", 0.0)) }
    var lon by remember { mutableDoubleStateOf(c.optDouble("lon", 0.0)) }
    var radius by remember { mutableDoubleStateOf(c.optDouble("radius", 200.0).takeIf { it > 0 } ?: 200.0) }
    var kiosk by remember { mutableStateOf(c.optBoolean("kiosk", true)) }
    var rosterPhotos by remember { mutableStateOf(c.optBoolean("rosterPhotos")) }
    var visitingSelfie by remember { mutableStateOf(c.optBoolean("visitingSelfie", true)) }
    var types by remember { mutableStateOf((c.optJSONArray("leaveTypes")?.strings() ?: listOf("Casual", "Sick", "Earned")).joinToString(", ")) }
    var newKey by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var timeFor by remember { mutableStateOf<String?>(null) }

    fun save(deleted: Boolean = false) {
        val d = JSONObject(c.toString()).put("name", name.trim().ifEmpty { c.optString("name") })
            .put("dutyStart", start).put("dutyEnd", end).put("grace", grace).put("halfDayAfter", maxOf(half, grace))
            .put("weeklyOff", JSONArray(off.sorted())).put("selfPunch", selfPunch).put("needQR", needQR).put("needPhoto", needPhoto).apply { if (watchPunch) put("watchPunch", true) else remove("watchPunch"); if (faceCheck == "face") remove("faceCheck") else put("faceCheck", faceCheck) }
            .put("photoDays", photoDays).put("needGeo", needGeo).put("lat", lat).put("lon", lon).put("radius", radius).put("kiosk", kiosk)
            .put("leaveTypes", JSONArray(types.split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("Casual") }))
        if (qrMode.isEmpty()) d.remove("qrMode") else d.put("qrMode", qrMode)
        if (rosterPhotos) d.put("rosterPhotos", true) else d.remove("rosterPhotos")
        if (visitingSelfie) d.remove("visitingSelfie") else d.put("visitingSelfie", false)
        if (newKey) d.put("qrSecret", E2E.b64(E2E.newKey()))
        app.run(scope) { app.sync.attSaveCompany(comp, d, deleted) }
        app.toast = if (deleted) tr("Company closed — kept in the archive") else tr("Rules saved")
        onDone()
    }

    @Composable fun Box(title: String, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
        Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr(title), fontWeight = FontWeight.SemiBold); content()
                footer?.let { Text(tr(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
    @Composable fun Sw(label: String, v: Boolean, set: (Boolean) -> Unit) =
        Row(verticalAlignment = Alignment.CenterVertically) { Text(tr(label), Modifier.weight(1f)); Switch(v, set) }
    @Composable fun Step(label: String, v: Int, step: Int, range: IntRange, set: (Int) -> Unit) =
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            OutlinedButton({ set((v - step).coerceIn(range)) }) { Text("−") }; Spacer(Modifier.width(6.dp))
            OutlinedButton({ set((v + step).coerceIn(range)) }) { Text("+") }
        }

    FullPage(onDone, look = null) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column {
                PremiumTopBar(tr("Attendance") + " · " + tr("Rules & settings"), onDone) { TextButton({ save() }) { Text(tr("Save"), color = androidx.compose.ui.graphics.Color.White) } }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
                    Box("Company") { OutlinedTextField(name, { name = it }, label = { Text(tr("Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    Box("Duty hours", "Late after the grace time; half day when later than “half day after”.") {
                        Row(verticalAlignment = Alignment.CenterVertically) { Text(tr("Duty starts"), Modifier.weight(1f)); OutlinedButton({ timeFor = "start" }) { Text(AttData.clock(start)) } }
                        Row(verticalAlignment = Alignment.CenterVertically) { Text(tr("Duty ends"), Modifier.weight(1f)); OutlinedButton({ timeFor = "end" }) { Text(AttData.clock(end)) } }
                        Step(tr("Grace") + ": $grace min", grace, 5, 0..120) { grace = it; if (half < it) half = it }
                        Step(tr("Half day after") + ": $half min", half, 15, maxOf(grace, 5)..300) { half = it }
                    }
                    Box("Weekly off") {
                        FlowRow { listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEachIndexed { i, dn ->
                            FilterChip(i + 1 in off, { if (i + 1 in off) off.remove(i + 1) else off.add(i + 1) }, { Text(tr(dn)) }, Modifier.padding(end = 4.dp)) } }
                    }
                    Box("How staff punch", "With none of QR, selfie or location, a tap is enough. You and admins can always mark anyone.") {
                        Sw("Employees punch on their own phone", selfPunch) { selfPunch = it }
                        if (selfPunch) {
                            Sw("Require QR scan (rotating code)", needQR) { needQR = it }
                            if (needQR) Row(Modifier.horizontalScroll(rememberScrollState())) {
                                listOf("" to "Live + Today's", "live" to "Live 30 s only", "daily" to "Today's only").forEach { (k, n) -> FilterChip(qrMode == k, { qrMode = k }, { Text(tr(n)) }, Modifier.padding(end = 4.dp)) }
                            }
                            Sw("Require selfie (geo-tagged)", needPhoto) { needPhoto = it }
                            if (needPhoto) {
                                Text(tr("Selfie check"), style = MaterialTheme.typography.labelLarge)
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    listOf("off" to "Off", "face" to "One clear face", "blink" to "Face + blink (live camera)").forEach { (k, n) ->
                                        FilterChip(faceCheck == k, { faceCheck = k }, { Text(tr(n)) }, Modifier.padding(end = 6.dp)) }
                                }
                            }
                            if (needPhoto) Sw("Allow Apple Watch punch without selfie", watchPunch) { watchPunch = it }
                            if (needPhoto) Row(Modifier.horizontalScroll(rememberScrollState())) {
                                listOf(15, 30, 60, 90, 180, 365).forEach { n -> FilterChip(photoDays == n, { photoDays = n }, { Text("$n d") }, Modifier.padding(end = 4.dp)) }
                            }
                            Sw("Require location (geo-fence)", needGeo) { needGeo = it }
                        }
                        Sw("Kiosk on owner/admin phone", kiosk) { kiosk = it }
                        Sw("Roster: photo at the start and end of each work", rosterPhotos) { rosterPhotos = it }
                        Sw("Visiting staff: selfie at punch in and out", visitingSelfie) { visitingSelfie = it }
                    }
                    Box("Office location", "Punches farther than the allowed distance ask the person to confirm, and are flagged ⚠️ for you. Indoors a phone's location is often 30–100 m off, so 200–300 m works best.") {
                        Text(if (lat == 0.0 && lon == 0.0) tr("Not set") else String.format(java.util.Locale.US, "%.5f, %.5f", lat, lon), style = MaterialTheme.typography.bodyMedium)
                        Button({
                            locating = true
                            app.run(scope) {
                                val l = Nearby.locate(ctx, precise = true)
                                if (l != null) { lat = l.latitude; lon = l.longitude } else app.toast = tr("Couldn't get your location. Turn on Location for iTeam and try again.")
                                locating = false
                            }
                        }, enabled = !locating) { Text(tr(if (locating) "Getting location…" else "Use my current location as the office")) }
                        var mapOpen by remember { mutableStateOf(false) }
                        OutlinedButton({ mapOpen = true }) { Text("📍 " + tr("Choose the office on a map")) }
                        if (mapOpen) OfficePinPicker(lat, lon, radius, onPick = { a, b -> lat = a; lon = b; mapOpen = false }, onCancel = { mapOpen = false })
                        Step(tr("Allowed distance") + ": ${radius.toInt()} m", radius.toInt(), 50, 50..2000) { radius = it.toDouble() }
                        if (radius < 150) Text(tr("Under 150 m, staff inside the building may be shown as away. 200–300 m is safer."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Box("Leave types (comma separated)") { OutlinedTextField(types, { types = it }, placeholder = { Text("Casual, Sick, Earned") }, modifier = Modifier.fillMaxWidth()) }
                    Box("QR key", "Changing the QR key makes old printed or photographed codes useless.") {
                        Sw("Change the QR key when I save", newKey) { newKey = it }
                    }
                    Box("Close company", "Everything stays readable and exportable in the archive.") {
                        OutlinedButton({ confirmClose = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(tr("Close this company")) }
                    }
                }
            }
        }
    }
    timeFor?.let { which ->
        val cur = if (which == "start") start else end
        val st = rememberTimePickerState(cur / 60, cur % 60)
        AlertDialog({ timeFor = null }, title = { Text(tr(if (which == "start") "Duty starts" else "Duty ends")) }, text = { TimePicker(st) },
            confirmButton = { TextButton({ val m = st.hour * 60 + st.minute; if (which == "start") start = m else end = m; timeFor = null }) { Text(tr("OK")) } },
            dismissButton = { TextButton({ timeFor = null }) { Text(tr("Cancel")) } })
    }
    if (confirmClose) AlertDialog({ confirmClose = false }, title = { Text(tr("Close “%s”?").replace("%s", name)) },
        confirmButton = { DangerButton({ confirmClose = false; save(deleted = true) }) { Text(tr("Close company")) } },
        dismissButton = { TextButton({ confirmClose = false }) { Text(tr("Cancel")) } })
}
