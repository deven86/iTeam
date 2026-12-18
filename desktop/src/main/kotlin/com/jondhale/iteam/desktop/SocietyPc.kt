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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONObject

// Society & apartments on the PC — same records as the phones: flats and owners, monthly maintenance bills
// (pay / verify), complaints, gate visitors (owner approves) and notices to every owner.

@Composable
fun SocietyTab(onBack: () -> Unit) {
    val tick by Engine.tick
    val me = Engine.store.me
    val all = remember(tick) { Engine.store.miscList("soc").filter { !it.deleted } }
    val socs = all.filter { it.s("kind") == "society" }
    var sid by remember { mutableStateOf(Engine.store.pref("soc.active")) }
    val soc = socs.firstOrNull { it.id == sid } ?: socs.firstOrNull()
    var view by remember { mutableStateOf("flats") }
    var dialog by remember { mutableStateOf<String?>(null) }
    var editUnit by remember { mutableStateOf<Rec?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { SoftBtn("‹ Modules") { onBack() }; Spacer(Modifier.width(10.dp)); Title("Society & apartments", Modifier.weight(1f))
            Btn("New society") { dialog = "new" } }
        if (soc == null) { Text("No society yet. Create one — flats, maintenance, complaints, visitors and notices.", Modifier.padding(top = 12.dp), color = Look.soft) }
        else {
            val s = soc.d; val committee = isCommittee(s, me)
            val items = all.filter { it.s("societyID") == soc.id }
            val units = items.filter { it.s("kind") == "unit" }.sortedBy { it.unitLabel }
            val bills = items.filter { it.s("kind") == "bill" }; val comps = items.filter { it.s("kind") == "complaint" }
            val visitors = items.filter { it.s("kind") == "visitor" }.sortedByDescending { it.created }; val notices = items.filter { it.s("kind") == "notice" }.sortedByDescending { it.created }
            Spacer(Modifier.height(8.dp))
            if (socs.size > 1) Choice(socs.map { it.id to it.d.optString("name") }, soc.id) { sid = it; Engine.store.setPref("soc.active", it) }
            Text(s.optString("name") + " · " + s.optString("address") + if (committee) " · you are on the committee" else "", color = Look.soft, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Flats", "${units.size}", Look.accText, Modifier.weight(1f), 0) { view = "flats" }
                StatTile("Maintenance due", inr(bills.filter { it.status != "paid" }.sumOf { it.d.optDouble("amount", 0.0) }), Look.orange, Modifier.weight(1f), 50) { view = "bills" }
                StatTile("Open complaints", "${comps.count { it.status !in listOf("resolved", "closed") }}", Look.red, Modifier.weight(1f), 100) { view = "complaints" }
                StatTile("Visitors waiting", "${visitors.count { it.status == "waiting" }}", Look.blue, Modifier.weight(1f), 150) { view = "visitors" }
            }
            Spacer(Modifier.height(10.dp))
            Choice(listOf("flats" to "Flats", "bills" to "Maintenance", "complaints" to "Complaints", "visitors" to "Visitors", "notices" to "Notices"), view) { view = it }
            Spacer(Modifier.height(10.dp))
            when (view) {
                "flats" -> { if (committee) ButtonBar { Btn("Add flat") { editUnit = null; dialog = "unit" } }
                    units.forEach { u -> val due = bills.filter { it.s("unitID") == u.id && it.status != "paid" }.sumOf { it.d.optDouble("amount", 0.0) }
                        SRow(u.unitLabel + " · " + u.d.optString("ownerName").ifEmpty { "No owner" }, listOf(u.d.optString("type"), u.d.optString("phone"), if (u.d.optString("ownerUserID").isNotEmpty()) "🔗 on iTeam" else "",
                            "Maintenance " + inr(u.d.optDouble("maintenance", 0.0).takeIf { it > 0 } ?: s.optDouble("defaultMaintenance", 0.0))).filter { it.isNotEmpty() }.joinToString(" · "),
                            if (due > 0) "Due " + inr(due) else "") { if (committee) { editUnit = u; dialog = "unit" } } } }
                "bills" -> { if (committee) ButtonBar { Btn("Make this month's bills") { bg { Engine.sync.socGenerateBills(soc) }; Toast.show("Bills made for every flat") } }
                    bills.sortedWith(compareBy({ it.status == "paid" }, { it.d.optDouble("due", 0.0) })).forEach { b -> val u = units.firstOrNull { it.id == b.s("unitID") }
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text((u?.unitLabel ?: "Flat") + " · " + b.d.optString("title"), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(inr(b.d.optDouble("amount", 0.0)) + " · due " + dateText(SwiftDate.toMillis(b.d.optDouble("due", 0.0))) + (if (b.d.optString("method").isNotEmpty()) " · paid by " + b.d.optString("method") + " " + b.d.optString("reference") else ""), color = Look.soft, fontSize = 12.sp) }
                            Pill(b.status.replaceFirstChar { it.uppercase() }, if (b.status == "paid") Look.greenText else Look.orangeText); Spacer(Modifier.width(8.dp))
                            if (committee && b.status == "due") SoftBtn("Received") { bg { Engine.sync.socPayBill(b, "Cash / bank", "") } }
                            if (committee && b.status == "verifying") { SoftBtn("Confirm", color = Look.greenText) { bg { Engine.sync.socVerifyBill(b, true) } }; Spacer(Modifier.width(4.dp)); SoftBtn("Not found", color = Look.redText) { bg { Engine.sync.socVerifyBill(b, false) } } }
                        } } }
                "complaints" -> { ButtonBar { Btn("New complaint") { dialog = "complaint" } }
                    comps.sortedByDescending { it.created }.forEach { c -> val u = units.firstOrNull { it.id == c.s("unitID") }
                        var reply by remember(c.id) { mutableStateOf(c.d.optString("reply")) }
                        GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(12.dp)) {
                            Text((u?.unitLabel ?: "") + " · " + c.d.optString("title") + " · " + c.d.optString("category"), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            if (c.d.optString("detail").isNotEmpty()) Text(c.d.optString("detail"), color = Look.ink, fontSize = 12.sp)
                            Text("Status: " + c.status, color = Look.soft, fontSize = 12.sp)
                            if (committee) Row(verticalAlignment = Alignment.CenterVertically) { Field(reply, { reply = it }, "Reply / action taken", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
                                Choice(listOf("open", "in progress", "resolved", "closed").map { it to it.replaceFirstChar { c -> c.uppercase() } }, c.status) { st -> val r = reply; bg { Engine.sync.socUpdateComplaint(c, st, r) } } }
                        } } } }
                "visitors" -> { ButtonBar { Btn("Visitor at the gate") { dialog = "visitor" } }
                    visitors.take(60).forEach { v -> val u = units.firstOrNull { it.id == v.s("unitID") }
                        SRow(v.d.optString("name") + " → " + (u?.unitLabel ?: ""), listOf(v.d.optString("purpose"), v.d.optString("vehicle"), dateText(v.created) + " " + hm(v.created)).filter { it.isNotEmpty() }.joinToString(" · "), v.status.replaceFirstChar { it.uppercase() }) {}
                        if (v.status == "waiting" && (committee || u?.d?.optString("ownerUserID") == me)) Row(Modifier.padding(start = 12.dp)) {
                            SoftBtn("Approve", color = Look.greenText) { bg { Engine.sync.socAnswerVisitor(v, "approved") } }; Spacer(Modifier.width(6.dp)); SoftBtn("Deny", color = Look.redText) { bg { Engine.sync.socAnswerVisitor(v, "denied") } } }
                        else if (v.status == "approved" && committee) Row(Modifier.padding(start = 12.dp)) { SoftBtn("Left") { bg { Engine.sync.socAnswerVisitor(v, "left") } } } } }
                else -> { if (committee) ButtonBar { Btn("New notice to every owner") { dialog = "notice" } }
                    notices.forEach { n -> GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(12.dp)) {
                        Text("📢 " + n.d.optString("title"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp); Text(n.d.optString("body"), color = Look.ink, fontSize = 13.sp)
                        Text(dateText(n.created), color = Look.soft, fontSize = 11.sp) } } } }
            }
        }
    }
    when (dialog) {
        "new" -> { var name by remember { mutableStateOf("") }; var addr by remember { mutableStateOf("") }; var maint by remember { mutableStateOf("") }
            Sheet("New society", { dialog = null }, 500) {
                Field(name, { name = it }, "Society name", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp)); Field(addr, { addr = it }, "Address", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
                Field(maint, { maint = it.filter { c -> c.isDigit() || c == '.' } }, "Monthly maintenance per flat (₹)", Modifier.fillMaxWidth())
                Text("You are the first committee member. Staff attendance is set up as a company in Attendance.", color = Look.soft, fontSize = 12.sp)
                ButtonBar { SoftBtn("Cancel") { dialog = null }; Btn("Create", enabled = name.isNotBlank()) { val n = name.trim(); val a = addr.trim(); val m = num(maint)
                    bg { val id = Engine.sync.socCreate(n, a, emptyList(), m); Engine.store.setPref("soc.active", id) }; dialog = null } } } }
        "unit" -> if (soc != null) { val u0 = editUnit
            var wing by remember { mutableStateOf(u0?.d?.optString("wing") ?: "") }; var flat by remember { mutableStateOf(u0?.d?.optString("flat") ?: "") }
            var owner by remember { mutableStateOf(u0?.d?.optString("ownerName") ?: "") }; var phone by remember { mutableStateOf(u0?.d?.optString("phone") ?: "") }
            var maint by remember { mutableStateOf(u0?.d?.optDouble("maintenance", 0.0)?.takeIf { it > 0 }?.let { "%.0f".format(it) } ?: "") }
            var user by remember { mutableStateOf(u0?.d?.optString("ownerUserID") ?: "") }; var pick by remember { mutableStateOf(false) }
            Sheet(if (u0 == null) "Add flat" else "Flat " + u0.unitLabel, { dialog = null }, 520) {
                Row { Field(wing, { wing = it }, "Wing", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(flat, { flat = it }, "Flat no.", Modifier.weight(1f)) }
                Spacer(Modifier.height(6.dp)); Row { Field(owner, { owner = it }, "Owner name", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Field(phone, { phone = it }, "Phone", Modifier.weight(1f)) }
                Spacer(Modifier.height(6.dp)); Field(maint, { maint = it.filter { c -> c.isDigit() || c == '.' } }, "Maintenance (empty = society default)", Modifier.fillMaxWidth())
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text("Owner on iTeam: " + if (user.isEmpty()) "not linked" else Engine.store.name(user), Modifier.weight(1f), color = Look.ink, fontSize = 13.sp)
                    SoftBtn("Link") { pick = true } }
                ButtonBar { if (u0 != null) SoftBtn("Remove", color = Look.redText) { bg { Engine.sync.socDelete(u0) }; dialog = null }
                    SoftBtn("Cancel") { dialog = null }
                    Btn("Save", enabled = flat.isNotBlank()) { val d = (u0?.d?.let { JSONObject(it.toString()) } ?: unitData(wing, flat, user, owner, phone, num(maint)))
                        d.put("wing", wing.trim()).put("flat", flat.trim()).put("ownerName", owner.trim()).put("phone", phone.trim()).put("maintenance", num(maint)).put("ownerUserID", user)
                        bg { Engine.sync.socSaveUnit(soc, u0, d) }; dialog = null } } }
            if (pick) ContactPicker("Link the owner", false, { pick = false }) { user = it.firstOrNull() ?: ""; pick = false } }
        "complaint", "visitor" -> if (soc != null) { val units = all.filter { it.s("societyID") == soc.id && it.s("kind") == "unit" }.sortedBy { it.unitLabel }
            var unit by remember { mutableStateOf(units.firstOrNull { it.d.optString("ownerUserID") == me }?.id ?: units.firstOrNull()?.id ?: "") }
            var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var c by remember { mutableStateOf("") }
            Sheet(if (dialog == "complaint") "New complaint" else "Visitor at the gate", { dialog = null }, 520) {
                Text("Flat", color = Look.soft, fontSize = 12.sp); Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState())) { Choice(units.map { it.id to it.unitLabel }, unit) { unit = it } }
                if (dialog == "complaint") { Field(a, { a = it }, "Complaint", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
                    Choice(listOf("Plumbing", "Electrical", "Lift", "Cleaning", "Security", "Parking", "Noise", "Other").map { it to it }, b) { b = it }
                    Field(c, { c = it }, "Details", Modifier.fillMaxWidth()) }
                else { Field(a, { a = it }, "Visitor name", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp)); Choice(listOf("Guest", "Delivery", "Cab", "Service / repair", "Other").map { it to it }, b) { b = it }
                    Field(c, { c = it }, "Vehicle no. (optional)", Modifier.fillMaxWidth()); Text("The flat owner gets it on their phone to approve or deny.", color = Look.soft, fontSize = 12.sp) }
                ButtonBar { SoftBtn("Cancel") { dialog = null }; Btn("Send", enabled = a.isNotBlank() && unit.isNotEmpty()) { val x = a.trim(); val y = b; val z = c.trim(); val u = unit; val k = dialog
                    bg { if (k == "complaint") Engine.sync.socComplaint(soc, u, x, y, z) else Engine.sync.socVisitor(soc, u, x, y.ifEmpty { "Guest" }, z) }; dialog = null } } } }
        "notice" -> if (soc != null) { var t by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }
            Sheet("Notice to every owner", { dialog = null }, 520) { Field(t, { t = it }, "Title", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
                Field(b, { b = it }, "Notice", Modifier.fillMaxWidth(), singleLine = false, minHeight = 90)
                ButtonBar { SoftBtn("Cancel") { dialog = null }; Btn("Send", enabled = t.isNotBlank()) { val x = t.trim(); val y = b.trim(); bg { Engine.sync.socNotice(soc, x, y) }; dialog = null } } } }
    }
}

@Composable
private fun SRow(title: String, sub: String, right: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).androidxClick(onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp); if (sub.isNotEmpty()) Text(sub, color = Look.soft, fontSize = 12.sp) }
        if (right.isNotEmpty()) Text(right, color = Look.accText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
