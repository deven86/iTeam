package com.jondhale.iteam.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// The company profile on the PC (20 Dec 2026), as on the phones (android/…/StockPro.kt CompanyProfileScreen): logo,
// people & roles (an iTeam user gets an invitation), connected modules, leave notice, money rules, grievances &
// feedback, Kiosk Pro modules and the company report.

private val pcVoiceTopics = listOf("Work / tasks", "Payment / salary", "Behaviour", "Safety", "Facilities", "Process", "Other")
private val pcVoiceStatuses = listOf("Open", "Under review", "Resolved", "Closed")
private val pcKioskModules = listOf("attendance" to "Punch in / out", "stockreq" to "Raise stock requirement", "stockcheck" to "My requirement steps",
    "track" to "Track my requirements", "grievance" to "File a grievance / complaint", "feedback" to "Give feedback")

object PcLogo {
    fun decode(b64: String): ImageBitmap? = runCatching {
        org.jetbrains.skia.Image.makeFromEncoded(java.util.Base64.getMimeDecoder().decode(b64)).toComposeImageBitmap() }.getOrNull()

    /** As the iPhone shares it: at most 256 px, JPEG, Base64 (a few KB, sent with the company to everyone in it). */
    fun shareable(f: File): String? {
        val src = runCatching { javax.imageio.ImageIO.read(f) }.getOrNull() ?: return null
        val k = minOf(1.0, 256.0 / maxOf(src.width, src.height))
        val w = maxOf(1, (src.width * k).toInt()); val h = maxOf(1, (src.height * k).toInt())
        val out = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.color = java.awt.Color.WHITE; g.fillRect(0, 0, w, h)
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.drawImage(src, 0, 0, w, h, null); g.dispose()
        return runCatching {
            val bos = java.io.ByteArrayOutputStream()
            val wr = javax.imageio.ImageIO.getImageWritersByFormatName("jpg").next()
            val p = wr.defaultWriteParam; p.compressionMode = javax.imageio.ImageWriteParam.MODE_EXPLICIT; p.compressionQuality = 0.8f
            javax.imageio.ImageIO.createImageOutputStream(bos).use { ios -> wr.output = ios; wr.write(null, javax.imageio.IIOImage(out, null, null), p) }
            wr.dispose()
            java.util.Base64.getEncoder().encodeToString(bos.toByteArray())
        }.getOrNull()
    }
}

private fun JSONArray?.strs(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }

@Composable
fun CompanyProfileSheet(companyID: String, onClose: () -> Unit) {
    val tick by Engine.tick
    val rec = remember(tick, companyID) { Engine.store.attRec(companyID) }
    val me = Engine.store.me
    var editRole by remember { mutableStateOf<JSONObject?>(null) }
    var filing by remember { mutableStateOf<String?>(null) }
    var openVoice by remember { mutableStateOf<Rec?>(null) }
    Sheet((rec?.d?.optString("name") ?: "Company") + " · profile", onClose, 940) {
        if (rec == null) { Text("This company isn't on this PC any more.", color = Look.soft); return@Sheet }
        val c = rec.d; val staff = isStaff(c, me)
        fun save(d: JSONObject) { bg { Engine.sync.attSaveCompany(rec, d) } }
        val build = remember(tick) { Engine.store.buildList().filter { !it.deleted && it.companyID == companyID } }
        val stores = build.filter { it.bkind == "store" }; val reqs = build.filter { it.bkind == "req" }
        val members = remember(tick) { Engine.sync.attAll("member", companyID).filter { !it.deleted } }
        val roles = c.roles()
        // Logo and owner
        Row(verticalAlignment = Alignment.CenterVertically) {
            val logo = remember(c.optString("logo")) { c.optString("logo").takeIf { it.isNotEmpty() }?.let { PcLogo.decode(it) } }
            Box(Modifier.size(88.dp).clip(RoundedCornerShape(18.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                if (logo != null) Image(logo, "Logo", Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit) else Text("🏢", fontSize = 36.sp) }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(c.optString("name"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                val mine = roles.filter { it.optString("userID") == me }.map { it.optString("title") }
                Text("Owner: " + Engine.store.name(c.optString("ownerID")) + " · you: " +
                    ((if (c.optString("ownerID") == me) listOf("Owner") else if (staff) listOf("Admin") else emptyList()) + mine).joinToString(" · ").ifEmpty { "Member" }, color = Look.soft, fontSize = 13.sp)
                Text("The logo goes on this company's PDFs (receipts, vouchers, reports) for everyone in it.", color = Look.soft, fontSize = 12.sp)
            }
            if (staff) Column(horizontalAlignment = Alignment.End) {
                SoftBtn(if (logo == null) "Add logo…" else "Change logo…") {
                    val f = Files.pick("Company logo (PNG or JPG)").firstOrNull() ?: return@SoftBtn
                    val b64 = PcLogo.shareable(f)
                    if (b64 == null) Toast.show("That file isn't a picture iTeam can read", ok = false) else { save(JSONObject(c.toString()).put("logo", b64)); Toast.show("Logo saved — everyone in the company gets it") }
                }
                if (logo != null) SoftBtn("Remove logo", color = Look.redText) { val nd = JSONObject(c.toString()); nd.remove("logo"); save(nd); Toast.show("Logo removed") }
            }
        }
        Spacer(Modifier.height(18.dp))
        Group("People & roles (${roles.size})", "Who does what: CEO, accounts officer, stockist… A role given to someone on iTeam starts when they accept.") {
            if (roles.isEmpty()) Text("No roles yet.", color = Look.soft, fontSize = 13.sp)
            roles.forEach { r ->
                val st = remember(tick, r.toString()) { Engine.sync.roleState(r, companyID) }
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.optString("userID").takeIf { it.isNotEmpty() }?.let { Engine.store.name(it) } ?: r.optString("name"), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(r.optString("title") + (if (r.optString("userID").isEmpty()) " · not on iTeam" else "") +
                            (if (st == "waiting") " · invited — waiting for them to accept" else if (st == "declined") " · declined" else ""), color = if (st == "declined") Look.redText else Look.soft, fontSize = 12.sp)
                    }
                    if (staff) SoftBtn("Edit") { editRole = r }
                }
            }
            if (staff) ButtonBar { Btn("+ Assign a role") { editRole = JSONObject().put("id", newID()) } }
        }
        Group("Connected modules") {
            Text("Attendance: ${members.size} people\nStock Pro: ${stores.size} stores · ${reqs.count { ReqFlow.isOpen(it) }} open requirements\nBuilder & Infra: ${build.count { it.bkind == "project" }} projects",
                color = Look.ink, fontSize = 14.sp)
            reqs.filter { ReqFlow.isOpen(it) && ReqFlow.waitingDays(it) >= 2 }.take(5).forEach { r ->
                Text("⚠️ ${r.btitle} stuck at ${r.status} · ${ReqFlow.waitingDays(r)} days", color = Look.redText, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
            val pts = remember(tick) { runCatching { Engine.sync.stockPoints(reqs).take(5) }.getOrDefault(emptyList()) }
            if (pts.isNotEmpty()) Text("Points: " + pts.joinToString(" · ") { "${it.second} ${it.third}" }, color = Look.soft, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            if (staff) Row(verticalAlignment = Alignment.CenterVertically) {
                val linked = c.optJSONArray("links").strs().contains("admissions")
                Checkbox(linked, { on -> val l = c.optJSONArray("links").strs().toMutableSet(); if (on) l += "admissions" else l -= "admissions"; save(JSONObject(c.toString()).put("links", JSONArray(l.toList()))) })
                Text("Admissions linked", color = Look.ink, fontSize = 13.sp)
            }
        }
        if (staff) Group("Casual leave limit", "Paid casual leave for each person, January to December. Everyone sees the days left when they apply. You can still approve more as an exception.") {
            val lim = c.optInt("casualPerYear", 0)
            fun setLim(n: Int) { val nd = JSONObject(c.toString()); if (n <= 0) { nd.remove("casualPerYear"); nd.remove("casualBlock") } else nd.put("casualPerYear", n); save(nd) }
            Choice((listOf(0, 6, 8, 10, 12, 15) + lim).distinct().sorted().map { it to (if (it == 0) "No limit" else "$it days") }, lim) { n -> setLim(n) }
            if (lim > 0) {
                Spacer(Modifier.height(8.dp))
                Row { SoftBtn("− 1 day") { setLim(maxOf(1, lim - 1)) }; Spacer(Modifier.width(8.dp)); SoftBtn("+ 1 day") { setLim(minOf(60, lim + 1)) } }
                Spacer(Modifier.height(8.dp))
                Choice(listOf(false to "More: allowed, but unpaid", true to "More: not allowed"), c.optBoolean("casualBlock")) { b ->
                    val nd = JSONObject(c.toString()); if (b) nd.put("casualBlock", true) else nd.remove("casualBlock"); save(nd) }
            }
        }
        if (staff) Group("Leave notice", "How many days ahead people must ask for leave. Sick leave is exempt but needs the medical certificate.") {
            val cur = c.optInt("leaveNoticeDays", 0)
            Choice(listOf(0 to "No rule", 1 to "1 day", 3 to "3 days", 7 to "7 days", 15 to "15 days", 30 to "30 days"), cur) { n ->
                val nd = JSONObject(c.toString()); if (n == 0) nd.remove("leaveNoticeDays") else nd.put("leaveNoticeDays", n); save(nd) }
            if (cur > 0) { Spacer(Modifier.height(8.dp))
                val block = c.optBoolean("leaveLateBlock")
                Choice(listOf(false to "Late: allowed, but unpaid", true to "Late: not allowed"), block) { b ->
                    val nd = JSONObject(c.toString()); if (b) nd.put("leaveLateBlock", true) else nd.remove("leaveLateBlock"); save(nd) } }
        }
        if (staff) Group("Money rules") {
            val lim = c.optDouble("refundLimit", 0.0).let { if (it.isNaN()) 0.0 else it }
            Text("Refunds above this need the owner first", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(6.dp))
            Choice(listOf(0, 1000, 5000, 10000, 25000, 50000, 100000).map { it.toDouble() to (if (it == 0) "No limit" else inr(it.toDouble())) }, lim) { n ->
                val nd = JSONObject(c.toString()); if (n == 0.0) nd.remove("refundLimit") else nd.put("refundLimit", n); save(nd) }
            Spacer(Modifier.height(10.dp))
            val pct = c.optDouble("cancelPct", 0.0).let { if (it.isNaN()) 0.0 else it }
            Text("Usual cancellation charge", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(6.dp))
            Choice(listOf(0, 5, 10, 15, 20, 25, 50).map { it.toDouble() to (if (it == 0) "None" else "$it%") }, pct) { n ->
                val nd = JSONObject(c.toString()); if (n == 0.0) nd.remove("cancelPct") else nd.put("cancelPct", n); save(nd) }
        }
        Group("Grievances & feedback", if (staff) "Only the owner and admins see these. Make your grievance officer an admin in Attendance so they get them too." else "It goes only to the owner and admins.") {
            Row { SoftBtn("❗ File a grievance") { filing = "grievance" }; Spacer(Modifier.width(10.dp)); SoftBtn("⭐ Give feedback") { filing = "feedback" } }
            if (staff) {
                val items = remember(tick) { Engine.sync.attAll("voice", companyID).filter { !it.deleted }.sortedByDescending { it.created } }
                val openCount = items.count { it.d.optString("type") != "feedback" && it.status in listOf("Open", "Under review") }
                val stars = items.filter { it.d.has("rating") }.map { it.d.optInt("rating") }
                if (items.isNotEmpty()) Text("$openCount open" + (if (stars.isEmpty()) "" else " · feedback ${"%.1f".format(stars.average())}★ from ${stars.size}"), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                items.take(40).forEach { r ->
                    val fb = r.d.optString("type") == "feedback"
                    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).androidxClick { openVoice = r }) {
                        Text((if (fb) "⭐ " else "❗ ") + r.d.optString("text"), color = Look.ink, fontSize = 13.sp, maxLines = 2)
                        Text(listOf(if (fb) "Feedback" else "Grievance", if (fb) "${r.d.optInt("rating")}★" else r.d.optString("about"), r.d.optString("name").ifEmpty { "Anonymous" },
                            r.status.ifEmpty { "Open" }, dateText(r.created)).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp)
                    }
                }
            }
        }
        if (staff) Group("Kiosk Pro", "What staff see at the kiosk (a PC, tablet or phone at the door).") {
            val mods = c.optJSONArray("kioskModules")?.strs() ?: listOf("attendance", "stockreq", "track", "grievance", "feedback")
            pcKioskModules.forEach { (mid, title) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(mid in mods, { on -> val l = mods.toMutableList(); if (on) { if (mid !in l) l += mid } else l -= mid; save(JSONObject(c.toString()).put("kioskModules", JSONArray(l))) })
                    Text(title, color = Look.ink, fontSize = 13.sp) }
            }
        }
        ButtonBar {
            Btn("📄 Company report (PDF)") {
                val lines = mutableListOf<String>()
                roles.forEach { lines += "• ${it.optString("title")}: ${it.optString("userID").takeIf { u -> u.isNotEmpty() }?.let { u -> Engine.store.name(u) } ?: it.optString("name")}" }
                lines += ""; lines += "Attendance: ${members.size} people"
                lines += "Stock Pro: ${stores.size} stores, ${reqs.count { ReqFlow.isOpen(it) }} open, ${reqs.count { it.status == ReqFlow.done }} delivered"
                reqs.filter { ReqFlow.isOpen(it) }.forEach { lines += "  – ${it.f("code")} ${it.btitle}: waiting at ${it.status} for ${ReqFlow.waitingDays(it)} days" }
                bg { PdfMaker.make("Company", c.optString("name") + " — company report", lines, company = companyID) }
            }
        }
    }
    editRole?.let { r -> rec?.let { RoleSheet(it, r) { editRole = null } } }
    filing?.let { t -> rec?.let { VoiceFileSheet(it, t) { filing = null } } }
    openVoice?.let { r -> VoiceReplySheet(r) { openVoice = null } }
}

@Composable
private fun RoleSheet(rec: Rec, r: JSONObject, onClose: () -> Unit) {
    val c = rec.d; val me = Engine.store.me
    var title by remember { mutableStateOf(r.optString("title")) }
    var user by remember { mutableStateOf(r.optString("userID")) }
    var name by remember { mutableStateOf(r.optString("name")) }
    var phone by remember { mutableStateOf(r.optString("phone")) }
    val contacts = remember { Engine.store.contacts.values.sortedBy { it.name.lowercase() } }
    Sheet(if (r.has("title")) "Role" else "Assign a role", onClose, 640) {
        Field(title, { title = it }, "Role title", Modifier.fillMaxWidth(), label = "Role title"); Spacer(Modifier.height(8.dp))
        Choice(companyRolePresets.map { it to it }, title) { title = it }
        Spacer(Modifier.height(14.dp))
        Pick("Person", listOf("" to "Not on iTeam") + contacts.map { it.userID to it.name }, user, Modifier.fillMaxWidth()) { user = it }
        if (user.isEmpty()) { Spacer(Modifier.height(8.dp))
            Row { Field(name, { name = it }, "Name", Modifier.weight(1f), label = "Name"); Spacer(Modifier.width(10.dp)); Field(phone, { phone = it }, "Phone", Modifier.weight(1f), label = "Phone") } }
        Text("Someone on iTeam gets an invitation in chat; the role starts when they accept it in Attendance.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        ButtonBar {
            if (r.has("title")) SoftBtn("Remove", color = Look.redText) {
                val nd = JSONObject(c.toString()).put("roles", JSONArray(c.roles().filter { it.optString("id") != r.optString("id") }))
                bg { Engine.sync.attSaveCompany(rec, nd) }; onClose() }
            Btn("Save", enabled = title.isNotBlank() && (user.isNotEmpty() || name.isNotBlank())) {
                val list = c.roles().filter { it.optString("id") != r.optString("id") }.toMutableList()
                val role = JSONObject().put("id", r.optString("id").ifEmpty { newID() }).put("title", title.trim()).put("userID", user)
                    .put("name", if (user.isEmpty()) name.trim() else Engine.store.contacts[user]?.name ?: name).put("phone", phone)
                list += role
                val nd = JSONObject(c.toString()).put("roles", JSONArray(list)); val u = user; val joins = u.isNotEmpty() && title.trim() in ReqFlow.roleFor
                bg {
                    Engine.sync.attSaveCompany(rec, nd)
                    Engine.sync.roleInvite(role, rec)
                    // Store roles join the company's stores, as on the phones.
                    if (joins) Engine.store.buildList().filter { !it.deleted && it.companyID == rec.id && it.bkind == "store" && it.ownerID == me && u !in it.team }.forEach { s ->
                        val sd = JSONObject(s.d.toString()); sd.put("team", JSONArray(s.team + u)); Engine.sync.bSave("store", s, s.companyID, "", "", s.status, sd) }
                }
                Toast.show(if (u.isNotEmpty()) "Role saved — invitation sent" else "Role saved"); onClose()
            }
        }
    }
}

@Composable
private fun VoiceFileSheet(rec: Rec, type: String, onClose: () -> Unit) {
    val fb = type == "feedback"
    var text by remember { mutableStateOf("") }
    var about by remember { mutableStateOf(pcVoiceTopics[0]) }
    var rating by remember { mutableIntStateOf(5) }
    var anon by remember { mutableStateOf(false) }
    Sheet(if (fb) "Give feedback" else "File a grievance / complaint", onClose, 620) {
        if (fb) Row { (1..5).forEach { i -> Text(if (i <= rating) "★" else "☆", fontSize = 34.sp, color = Color(0xFFFFB300), modifier = Modifier.androidxClick { rating = i }.padding(end = 6.dp)) } }
        else Choice(pcVoiceTopics.map { it to it }, about) { about = it }
        Spacer(Modifier.height(10.dp))
        Field(text, { text = it }, if (fb) "Your feedback" else "What happened, and what would fix it", Modifier.fillMaxWidth(), singleLine = false, minHeight = 130)
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(anon, { anon = it }); Text("Don't show my name", color = Look.ink, fontSize = 13.sp) }
        Text("It goes only to the owner and admins.", color = Look.soft, fontSize = 12.sp)
        ButtonBar {
            SoftBtn("Cancel") { onClose() }
            Btn("Send", enabled = text.isNotBlank()) {
                val t = text.trim(); val a = if (fb) "" else about; val rt = if (fb) rating else null
                val n = if (anon) "" else Engine.store.myName; val u = if (anon) "" else Engine.store.me
                bg { Engine.sync.voiceFile(rec, type, t, a, rt, n, u, "app") }
                Toast.show(if (fb) "Thank you — feedback sent" else "Grievance filed — the company will look into it"); onClose()
            }
        }
    }
}

@Composable
private fun VoiceReplySheet(r: Rec, onClose: () -> Unit) {
    var status by remember(r.id) { mutableStateOf(r.status.ifEmpty { "Open" }) }
    var reply by remember(r.id) { mutableStateOf(r.d.optString("reply")) }
    Sheet(if (r.d.optString("type") == "feedback") "Feedback" else "Grievance", onClose, 620) {
        Text(r.d.optString("text"), color = Look.ink, fontSize = 15.sp)
        Text("From: " + r.d.optString("name").ifEmpty { "Anonymous" } + (if (r.d.optString("via") == "kiosk") " · kiosk" else "") + " · " + dateText(r.created), color = Look.soft, fontSize = 12.sp,
            modifier = Modifier.padding(vertical = 8.dp))
        Choice(pcVoiceStatuses.map { it to it }, status) { status = it }
        Spacer(Modifier.height(10.dp))
        Field(reply, { reply = it }, "Reply / resolution", Modifier.fillMaxWidth(), singleLine = false, minHeight = 100)
        ButtonBar { SoftBtn("Close") { onClose() }; Btn("Save") { val st = status; val rp = reply; bg { Engine.sync.voiceUpdate(r, st, rp) }; Toast.show("Saved"); onClose() } }
    }
}

/** A photo made small enough to travel inside a record (as the phones do for project photos): JPEG, Base64. */
object PcPhoto {
    fun shrink(f: File, maxSide: Int): String? {
        val src = runCatching { javax.imageio.ImageIO.read(f) }.getOrNull() ?: return null
        val k = minOf(1.0, maxSide.toDouble() / maxOf(src.width, src.height))
        val w = maxOf(1, (src.width * k).toInt()); val h = maxOf(1, (src.height * k).toInt())
        val out = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics(); g.color = java.awt.Color.WHITE; g.fillRect(0, 0, w, h)
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC); g.drawImage(src, 0, 0, w, h, null); g.dispose()
        return runCatching {
            val bos = java.io.ByteArrayOutputStream()
            val wr = javax.imageio.ImageIO.getImageWritersByFormatName("jpg").next()
            val p = wr.defaultWriteParam; p.compressionMode = javax.imageio.ImageWriteParam.MODE_EXPLICIT; p.compressionQuality = 0.8f
            javax.imageio.ImageIO.createImageOutputStream(bos).use { ios -> wr.output = ios; wr.write(null, javax.imageio.IIOImage(out, null, null), p) }
            wr.dispose(); java.util.Base64.getEncoder().encodeToString(bos.toByteArray())
        }.getOrNull()
    }
}
