package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jondhale.iteam.*
import kotlinx.coroutines.delay
import java.security.MessageDigest

// Attendance on the PC: punch in/out for myself, today's board for owners/admins, and the kiosk (staff punch with their PIN).
// Same records as the phones (Sync.attPunch, attSaveMember), so a punch here shows on every phone of the company.

/** Same hash as the phones (android/…/StockPro.kt kioskPinHash): the member's PIN is never stored as it is. */
fun kioskPinHash(pin: String) = if (pin.isEmpty()) "" else MessageDigest.getInstance("SHA-256").digest("att.pin.$pin".toByteArray()).joinToString("") { "%02x".format(it) }

private fun companies(): List<Rec> {
    val me = Engine.store.me
    val all = Engine.store.attList()
    val mine = all.filter { it.ak == "member" && !it.deleted && it.d.optString("userID") == me }.map { it.s("companyID") }.toSet()
    return all.filter { it.ak == "company" && !it.deleted && (isStaff(it.d, me) || it.id in mine) }.sortedBy { it.d.optString("name").lowercase() }
}

private fun members(company: String) = Engine.sync.attAll("member", company).filter { !it.deleted && it.d.optBoolean("active", true) }
    .sortedBy { name(it).lowercase() }

fun name(m: Rec): String = m.memberName.ifBlank { m.d.optString("userID").takeIf { it.isNotEmpty() }?.let { Engine.store.name(it) } ?: "Member" }

/** "In 9:02 AM · Out 6:10 PM", or "Not in yet". */
private fun todayLine(m: Rec): Pair<String, Color> {
    val e = Engine.sync.attTodayEntry(m) ?: return "Not in yet" to Glass.soft
    val pairs = attPairs(e.d)
    if (pairs.isEmpty()) return (AttData.label(e.status).ifBlank { "Marked" }) to Blue
    val (a, b) = pairs.last()
    return if (b == null) "In since ${hm(a)}" to Green else "In ${hm(pairs.first().first)} · Out ${hm(b)}" to Glass.ink
}

private fun punchResult(r: String, who: String) = when (r) {
    "in" -> "$who — punched in at ${hm(System.currentTimeMillis())}"
    "out" -> "$who — punched out at ${hm(System.currentTimeMillis())}"
    "soon" -> "$who — you just punched. Wait a minute before punching out."
    "done" -> "$who — already punched in and out today."
    else -> r
}

@Composable
fun AttendanceTab() {
    val tick by Engine.tick
    val me = Engine.store.me
    val list = remember(tick) { companies() }
    var cid by remember { mutableStateOf(Engine.store.pref("pc.attCompany")) }
    if (list.isNotEmpty() && list.none { it.id == cid }) cid = list.first().id
    val company = list.firstOrNull { it.id == cid }
    var banner by remember { mutableStateOf("") }
    var pinFor by remember { mutableStateOf<Rec?>(null) }
    var kioskAsk by remember { mutableStateOf(false) }
    LaunchedEffect(banner) { if (banner.isNotEmpty()) { delay(5000); banner = "" } }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        if (company == null) {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("You're not in any company yet. A company is made on the phone (Attendance → Set up my company); it appears here by itself.",
                    Modifier.padding(20.dp), color = Glass.soft)
            }
            return@Column
        }
        val c = company.d
        val staff = isStaff(c, me)
        val people = remember(tick, company.id) { members(company.id) }
        val mine = people.firstOrNull { it.d.optString("userID") == me }
        val entries = remember(tick, company.id) { people.associate { it.id to Engine.sync.attTodayEntry(it) } }
        val inNow = entries.values.count { it != null && attOpen(it.d) }
        val came = entries.values.count { it != null && attPairs(it.d).isNotEmpty() }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Attendance", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Glass.ink)
            Spacer(Modifier.width(16.dp))
            list.forEach { co -> Chip(co.d.optString("name"), co.id == company.id) { cid = co.id; Engine.store.setPref("pc.attCompany", co.id) } }
            Spacer(Modifier.weight(1f))
            if (staff && c.optBoolean("kiosk", true)) Button({ kioskAsk = true }, shape = RoundedCornerShape(14.dp)) { Text("Start kiosk on this PC") }
        }
        if (banner.isNotEmpty()) Text(banner, Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Green).padding(12.dp), color = Color.White, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Row {
            StatTile("Team", "${people.size}", Glass.accent, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            StatTile("Came today", "$came", Green, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            StatTile("In now", "$inNow", Blue, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            StatTile("Not in yet", "${people.size - came}", Orange, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))

        // My own punch
        if (mine != null) GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Me — ${name(mine)}", fontWeight = FontWeight.SemiBold, color = Glass.ink)
                    val (t, col) = todayLine(mine); Text(t, color = col, fontSize = 13.sp)
                }
                val rules = attRules(c, mine.d)
                val blocked = listOfNotNull(
                    "a selfie".takeIf { rules.optBoolean("needPhoto") }, "the office QR".takeIf { rules.optBoolean("needQR") },
                    "your location".takeIf { rules.optBoolean("needGeo") }, "permission to punch yourself".takeIf { !rules.optBoolean("selfPunch", true) })
                if (blocked.isEmpty()) Button({
                    val who = name(mine)
                    Thread { val r = runCatching { Engine.sync.attPunch(mine, company) }.getOrElse { it.message ?: "Not saved" }; banner = punchResult(r, who); Engine.tick.intValue++ }.start()
                }, shape = RoundedCornerShape(14.dp)) { Text(if (entries[mine.id]?.let { attOpen(it.d) } == true) "Punch out" else "Punch in") }
                else Text("Your company needs ${blocked.joinToString(" and ")} to punch — use your phone or the kiosk.",
                    Modifier.width(320.dp), color = Glass.soft, fontSize = 12.sp, textAlign = TextAlign.End)
            }
        }

        if (staff) {
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Today", fontWeight = FontWeight.SemiBold, color = Glass.ink, fontSize = 17.sp)
                    LazyColumn {
                        items(people, key = { it.id }) { m ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(name(m), Modifier.weight(1f), color = Glass.ink)
                                val (t, col) = todayLine(m)
                                Text(t, Modifier.width(260.dp), color = col, fontSize = 13.sp)
                                TextButton({ pinFor = m }) { Text(if (m.d.optString("pinHash").isEmpty()) "Set kiosk PIN" else "Change kiosk PIN") }
                            }
                        }
                    }
                }
            }
        }
    }

    pinFor?.let { m -> SetPinDialog(m, company!!) { ok -> pinFor = null; if (ok) banner = "Kiosk PIN saved for ${name(m)}" } }
    if (kioskAsk && company != null) StartKioskDialog(company) { kioskAsk = false }
}

@Composable
private fun SetPinDialog(m: Rec, company: Rec, onDone: (Boolean) -> Unit) {
    var pin by remember { mutableStateOf("") }
    Dialog(onCloseRequest = { onDone(false) }) {
        Column(Modifier.width(380.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(22.dp)) {
            Text("Kiosk PIN · ${name(m)}", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Glass.ink)
            Text("6 digits. ${name(m)} types it at the kiosk to punch.", color = Glass.soft, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6) }, label = { Text("New PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row(Modifier.padding(top = 12.dp)) {
                Spacer(Modifier.weight(1f)); TextButton({ onDone(false) }) { Text("Cancel") }
                Button({ val d = org.json.JSONObject(m.d.toString()).put("pinHash", kioskPinHash(pin)); bg { Engine.sync.attSaveMember(company, m, d) }; onDone(true) },
                    enabled = pin.length == 6) { Text("Save") }
            }
        }
    }
}

@Composable
private fun StartKioskDialog(company: Rec, onClose: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    Dialog(onCloseRequest = onClose) {
        Column(Modifier.width(420.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(22.dp)) {
            Text("Kiosk for ${company.d.optString("name")}", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Glass.ink)
            Text("This PC becomes the punch-in screen: full screen, staff tap their name and type their own PIN. " +
                "Set an exit PIN now — it's needed to leave the kiosk.", color = Glass.soft, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("Exit PIN (4–8 digits)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row(Modifier.padding(top = 12.dp)) {
                Spacer(Modifier.weight(1f)); TextButton(onClose) { Text("Cancel") }
                Button({
                    Engine.store.setSecret("pc.kioskExit", kioskPinHash(pin))
                    Engine.store.setPref("pc.kiosk", company.id)
                    Engine.kiosk.value = company.id
                    onClose()
                }, enabled = pin.length >= 4) { Text("Start kiosk") }
            }
        }
    }
}

/** Full-screen punch screen. Stays on the PC across restarts until the exit PIN is typed. */
@Composable
fun KioskScreen(companyID: String) {
    val tick by Engine.tick
    val company = remember(tick, companyID) { Engine.store.attRec(companyID) }
    var clock by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); clock = System.currentTimeMillis() } }
    var who by remember { mutableStateOf<Rec?>(null) }
    var pin by remember { mutableStateOf("") }
    var banner by remember { mutableStateOf("") }
    var bannerOk by remember { mutableStateOf(true) }
    var exit by remember { mutableStateOf(false) }
    var exitPin by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    val fails = remember { mutableStateMapOf<String, Pair<Int, Long>>() }
    LaunchedEffect(banner) { if (banner.isNotEmpty()) { delay(4000); banner = "" } }
    LaunchedEffect(who) { if (who != null) { delay(30_000); who = null; pin = "" } }   // walked away mid-PIN
    if (company == null) { Engine.kiosk.value = null; return }
    val people = remember(tick, companyID) { members(companyID) }

    GlassBackground {
        Column(Modifier.fillMaxSize().padding(28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(company.d.optString("name"), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Glass.ink)
                    Text("Tap your name, then type your PIN to punch in or out", color = Glass.soft, fontSize = 16.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(hm(clock), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Glass.accent)
                    Text(day(clock), color = Glass.soft)
                }
                Spacer(Modifier.width(16.dp))
                TextButton({ exit = true; exitPin = "" }) { Text("Exit", color = Glass.soft) }
            }
            if (banner.isNotEmpty()) Text(banner, Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(if (bannerOk) Green else Red).padding(16.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(query, { query = it }, placeholder = { Text("Find your name") }, singleLine = true, modifier = Modifier.width(360.dp))
            Spacer(Modifier.height(14.dp))
            LazyVerticalGrid(GridCells.Adaptive(200.dp), Modifier.fillMaxSize()) {
                items(people.filter { query.isBlank() || name(it).contains(query, true) }, key = { it.id }) { m ->
                    val (t, col) = todayLine(m)
                    Column(Modifier.padding(6.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.75f))
                        .clickable {
                            when {
                                m.d.optString("pinHash").isEmpty() -> { bannerOk = false; banner = "${name(m)} has no kiosk PIN yet — ask the admin to set one." }
                                (fails[m.id]?.second ?: 0) > System.currentTimeMillis() && (fails[m.id]?.first ?: 0) >= 5 -> { bannerOk = false; banner = "Too many wrong PINs — try again in 15 minutes." }
                                else -> { who = m; pin = "" }
                            }
                        }.padding(16.dp)) {
                        Text(name(m), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Glass.ink)
                        Text(t, color = col, fontSize = 13.sp)
                    }
                }
            }
        }
    }

    who?.let { m ->
        Dialog(onCloseRequest = { who = null }) {
            Column(Modifier.width(380.dp).clip(RoundedCornerShape(22.dp)).background(Color.White).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(name(m), fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Glass.ink)
                Text("Type your PIN", color = Glass.soft)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(pin, { p ->
                    pin = p.filter(Char::isDigit).take(6)
                    if (pin.length == 6) {
                        if (kioskPinHash(pin) == m.d.optString("pinHash")) {
                            fails.remove(m.id); who = null; pin = ""
                            val nm = name(m)
                            Thread {
                                val r = runCatching { Engine.sync.attPunch(m, company) }.getOrElse { it.message ?: "Not saved — try again" }
                                bannerOk = r in listOf("in", "out"); banner = punchResult(r, nm); Engine.tick.intValue++
                            }.start()
                        } else {
                            val n = (fails[m.id]?.first ?: 0) + 1
                            fails[m.id] = n to System.currentTimeMillis() + 15 * 60_000
                            pin = ""
                            if (n >= 5) { who = null; bannerOk = false; banner = "Too many wrong PINs — locked for 15 minutes." }
                        }
                    }
                }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.width(200.dp))
                TextButton({ who = null }) { Text("Cancel") }
            }
        }
    }
    if (exit) Dialog(onCloseRequest = { exit = false }) {
        Column(Modifier.width(360.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(22.dp)) {
            Text("Leave the kiosk", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Glass.ink)
            OutlinedTextField(exitPin, { exitPin = it.filter(Char::isDigit).take(8) }, label = { Text("Exit PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row(Modifier.padding(top = 12.dp)) {
                Spacer(Modifier.weight(1f)); TextButton({ exit = false }) { Text("Cancel") }
                Button({
                    if (kioskPinHash(exitPin) == Engine.store.secret("pc.kioskExit")) { Engine.store.setPref("pc.kiosk", null); Engine.kiosk.value = null; exit = false }
                    else exitPin = ""
                }) { Text("Leave") }
            }
        }
    }
}
