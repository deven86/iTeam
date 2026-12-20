package com.jondhale.iteam.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// 20 Dec 2026, as on the phones: report someone (blocks them and tells the iTeam team), raise a problem or grievance
// and see the team's answers (Android: Help & grievances), and invite people with my QR or link.

private fun fileComplaint(cat: String, text: String) {
    val cloud = Engine.sync.cloudKit
    cloud.modify(listOf(cloud.create("Complaint", null, JSONObject().put("user", cloud.v(Engine.store.me)).put("name", cloud.v(Engine.store.myName))
        .put("cat", cloud.v(cat)).put("text", cloud.v(text)))))
}

@Composable
fun ReportSheet(userID: String, name: String, onClose: () -> Unit) {
    var reason by remember { mutableStateOf("") }
    Sheet("Report $name", onClose, 520) {
        Text("$name is blocked on this PC, and the iTeam team gets your report (it isn't end-to-end encrypted, so the team can read it). $name isn't told.", color = Look.ink, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        Field(reason, { reason = it }, "What happened?", Modifier.fillMaxWidth(), singleLine = false, minHeight = 100, label = "Reason")
        ButtonBar {
            SoftBtn("Cancel") { onClose() }
            Btn("Report and block", color = Look.red, enabled = reason.isNotBlank()) {
                val r = reason.trim()
                Engine.store.setPref("blocked", (Engine.store.prefList("blocked", emptyList()) + userID).distinct()); Engine.tick.intValue++
                bg { fileComplaint("Abuse / safety", "Reported $name ($userID) from a chat: $r") }
                Toast.show("Reported and blocked"); onClose()
            }
        }
    }
}

@Composable
fun GrievancesGroup() {
    var list by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var notes by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var raising by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        withContext(Dispatchers.IO) { runCatching {
            val cloud = Engine.sync.cloudKit
            list = cloud.query("Complaint", JSONArray().put(cloud.eq("user", Engine.store.me)), sortByCreated = true)
            notes = list.flatMap { c -> runCatching { cloud.query("ComplaintNote", JSONArray().put(cloud.eq("complaint", c.optString("recordName")))) }.getOrDefault(emptyList()) }
        } }
    }
    Group("Help & grievances", "Goes to the iTeam team. We acknowledge within 24 hours and aim to resolve within 15 days. Grievance Officer: Devendra Jondhale · deven86@me.com") {
        ButtonBar { Btn("Raise a problem or grievance") { raising = true } }
        Text("My grievances", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        if (list.isEmpty()) Text("None yet.", color = Look.soft, fontSize = 13.sp)
        list.forEach { c ->
            val ns = notes.filter { it.fstr("complaint") == c.optString("recordName") }
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Look.accTint.copy(alpha = 0.35f)).padding(12.dp)) {
                Text("${c.fstr("cat")}: ${c.fstr("text")}", color = Look.ink, fontSize = 13.sp)
                Text(ns.lastOrNull()?.fstr("status")?.ifEmpty { null } ?: "Received", color = Look.accText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                ns.forEach { n -> if (n.fstr("note").isNotEmpty()) Text("↳ " + n.fstr("note"), color = Look.soft, fontSize = 12.sp) }
            }
        }
    }
    if (raising) {
        var cat by remember { mutableStateOf("Bug / not working") }; var text by remember { mutableStateOf("") }
        Sheet("Raise a grievance", { raising = false }, 560) {
            Choice(listOf("Bug / not working", "Payment / subscription", "Privacy / data", "Abuse / safety", "Account", "Other").map { it to it }, cat) { cat = it }
            Spacer(Modifier.height(10.dp))
            Field(text, { text = it }, "Describe the problem", Modifier.fillMaxWidth(), singleLine = false, minHeight = 120, label = "Describe the problem")
            Text("Grievances are stored where the iTeam team can read them (not end-to-end encrypted).", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            ButtonBar {
                SoftBtn("Cancel") { raising = false }
                Btn("Send", enabled = text.isNotBlank()) { val c = cat; val t = text.trim(); raising = false
                    bg { fileComplaint(c, t); tick++ }; Toast.show("Sent — the answer appears here") }
            }
        }
    }
}

/** My QR and invite link: someone scans it with iTeam on a phone, or pastes the link, to add me. */
@Composable
fun InviteGroup() {
    val link = remember { runCatching { Engine.sync.inviteLink() }.getOrDefault("") }
    val qr = remember(link) { if (link.isEmpty()) null else runCatching {
        val m = com.google.zxing.qrcode.QRCodeWriter().encode(link, com.google.zxing.BarcodeFormat.QR_CODE, 360, 360)
        val bi = java.awt.image.BufferedImage(m.width, m.height, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (x in 0 until m.width) for (y in 0 until m.height) bi.setRGB(x, y, if (m.get(x, y)) 0 else 0xFFFFFF)
        bi.toComposeImageBitmap() }.getOrNull() }
    Group("Invite people", "Someone scans this with iTeam on their phone (Add contact → Scan), or pastes the link, to add you.") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            qr?.let { Image(it, "My iTeam QR", Modifier.size(180.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(6.dp)) }
            Spacer(Modifier.width(16.dp))
            Column {
                SoftBtn("Copy my invite link") { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(link), null); Toast.show("Invite link copied") }
                Text("Share it only with people you want to add you.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}
