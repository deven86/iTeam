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

// Gym & Training on the PC — the same members, plans, sessions and payments as the phones (all in the member's chat).

@Composable
fun GymTab(onBack: () -> Unit) {
    val tick by Engine.tick
    val members = remember(tick) { Engine.store.miscList("gymm").filter { !it.p.optBoolean("deleted") }.sortedBy { it.s("name") } }
    var open by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(ShotStart.form == "gym") }
    var act by remember { mutableStateOf<String?>(null) }
    val m = members.firstOrNull { it.id == open }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(360.dp).fillMaxHeight().background(Look.t.list).verticalScroll(rememberScrollState()).padding(18.dp)) {
            SoftBtn("‹ Modules") { onBack() }; Title("Gym & Training")
            ButtonBar { Btn("Add member") { adding = true } }
            members.forEach { x -> Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(if (x.id == open) Look.accTint else Look.t.card).androidxClick { open = x.id }.padding(10.dp)) {
                Text(x.s("name"), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(listOf(x.s("relation"), x.s("goal"), x.s("trainer").let { if (it.isEmpty()) "" else "Trainer $it" }).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft, fontSize = 12.sp) } }
            if (members.isEmpty()) Text("No members yet. Add yourself or a client.", color = Look.soft, fontSize = 13.sp)
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Look.line))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(22.dp)) {
            if (m == null) Text("Pick a member.", color = Look.soft) else {
                fun list(t: String) = Engine.store.miscList(t).filter { it.s("memberID") == m.id && !it.p.optBoolean("deleted") }
                val plans = list("gymplan"); val sess = list("gymsess").sortedByDescending { it.p.optDouble("date", 0.0) }; val pays = list("gympay").sortedByDescending { it.p.optDouble("date", 0.0) }
                Title(m.s("name"))
                Text(listOf(m.s("phone"), m.s("goal"), "Fee " + inr(m.p.optDouble("fee", 0.0))).filter { it.isNotEmpty() }.joinToString(" · "), color = Look.soft)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Sessions", "${sess.size}", Look.accText, Modifier.weight(1f), 0) { act = "session" }
                    StatTile("Paid", inr(pays.sumOf { it.p.optDouble("amount", 0.0) }), Look.green, Modifier.weight(1f), 50) { act = "pay" }
                    StatTile("Plan ends", plans.maxByOrNull { it.p.optDouble("end", 0.0) }?.let { dateText(SwiftDate.toMillis(it.p.optDouble("end"))) } ?: "—", Look.orange, Modifier.weight(1f), 100) { act = "plan" }
                }
                ButtonBar { SoftBtn("+ Session") { act = "session" }; SoftBtn("+ Payment") { act = "pay" }; SoftBtn("+ Membership") { act = "plan" }; SoftBtn("Open chat") { Nav.openChat(m.s("convID")) } }
                CardTitle("Memberships"); plans.forEach { p -> Text("${p.s("gymName")} · ${p.s("planName")} · ${dateText(SwiftDate.toMillis(p.p.optDouble("start")))} → ${dateText(SwiftDate.toMillis(p.p.optDouble("end")))} · ${inr(p.p.optDouble("fee", 0.0))}", color = Look.ink, fontSize = 13.sp) }
                Spacer(Modifier.height(10.dp)); CardTitle("Sessions"); sess.take(40).forEach { s -> Text("${dateText(SwiftDate.toMillis(s.p.optDouble("date")))} · ${s.s("workout")}" + (if (s.s("notes").isEmpty()) "" else " — " + s.s("notes")), color = Look.ink, fontSize = 13.sp) }
                Spacer(Modifier.height(10.dp)); CardTitle("Payments"); pays.forEach { p -> Text("${dateText(SwiftDate.toMillis(p.p.optDouble("date")))} · ${gymPayKinds.firstOrNull { it.first == p.s("kind") }?.second ?: p.s("kind")} · ${inr(p.p.optDouble("amount", 0.0))} · ${p.s("method")}", color = Look.ink, fontSize = 13.sp) }
                GymTransformation(m)
            }
        }
    }
    if (adding) { var name by remember { mutableStateOf("") }; var phone by remember { mutableStateOf("") }; var goal by remember { mutableStateOf("") }; var fee by remember { mutableStateOf("") }
        var who by remember { mutableStateOf("") }; var pick by remember { mutableStateOf(false) }
        Sheet("Add member", { adding = false }, 500) {
            Field(name, { name = it }, "Name", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp)); Field(phone, { phone = it }, "Phone", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
            Field(goal, { goal = it }, "Goal (fat loss, strength…)", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp)); Field(fee, { fee = it.filter { c -> c.isDigit() || c == '.' } }, "Monthly fee (₹)", Modifier.fillMaxWidth())
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text("Chat: " + if (who.isEmpty()) "Notes to self (just me)" else Engine.store.name(who), Modifier.weight(1f), color = Look.ink, fontSize = 13.sp); SoftBtn("Pick a person") { pick = true } }
            ButtonBar { SoftBtn("Cancel") { adding = false }; Btn("Add", enabled = name.isNotBlank()) { val c = if (who.isEmpty()) "s_" + Engine.store.me else Engine.sync.ensureDirect(who)
                val n = name.trim(); val ph = phone.trim(); val g = goal.trim(); val f = num(fee); bg { Engine.sync.gymSaveMember(c, null, n, if (who.isEmpty()) "Self" else "Client", ph, g, "", f, null) }; adding = false } } }
        if (pick) ContactPicker("Member on iTeam", false, { pick = false }) { who = it.firstOrNull() ?: ""; pick = false } }
    if (m != null) act?.let { k -> var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var c by remember { mutableStateOf(if (k == "pay") "membership" else "") }
        Sheet(when (k) { "session" -> "Training session"; "pay" -> "Payment"; else -> "Membership" } + " — " + m.s("name"), { act = null }, 500) {
            when (k) {
                "session" -> { Field(a, { a = it }, "Workout (e.g. Legs + core)", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp)); Field(b, { b = it }, "Notes", Modifier.fillMaxWidth()) }
                "pay" -> { Choice(gymPayKinds, c) { c = it }; Field(a, { a = it.filter { ch -> ch.isDigit() || ch == '.' } }, "Amount (₹)", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp)); Field(b, { b = it }, "Mode (UPI, cash…)", Modifier.fillMaxWidth()) }
                else -> { Field(a, { a = it }, "Gym name", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp)); Field(b, { b = it }, "Plan (3 months…)", Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
                    Field(c, { c = it.filter { ch -> ch.isDigit() } }, "Months", Modifier.fillMaxWidth()) }
            }
            ButtonBar { SoftBtn("Cancel") { act = null }; Btn("Save", enabled = a.isNotBlank()) { val x = a.trim(); val y = b.trim(); val z = c
                bg { when (k) { "session" -> Engine.sync.gymSession(m, System.currentTimeMillis(), x, y); "pay" -> Engine.sync.gymPayment(m, z, num(x), y, 0, "")
                    else -> { val mo = z.toIntOrNull() ?: 1; val end = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MONTH, mo) }.timeInMillis
                        Engine.sync.gymPlan(m, x, y, System.currentTimeMillis(), end, m.p.optDouble("fee", 0.0) * mo) } } }; act = null } } } }
}
