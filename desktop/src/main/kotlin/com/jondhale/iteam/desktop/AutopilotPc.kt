package com.jondhale.iteam.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*

// Settings → AI assistant → 🤖 Business Autopilot on the PC (20 Dec 2026). A PC that stays on is a good Autopilot station.

@Composable
fun AutopilotCardPc() {
    val store = Engine.store
    var on by remember { mutableStateOf(Autopilot.on(store)) }
    var mods by remember { mutableStateOf(Autopilot.modulesOn(store)) }
    var off by remember { mutableStateOf(Autopilot.companyOff(store)) }
    var follow by remember { mutableStateOf(Autopilot.followUps(store)) }
    var ask by remember { mutableStateOf(false) }
    val tick by Engine.tick
    val ready = AiSettings.enabled(store) && AiSettings.ready(store)
    val name = store.myName.ifBlank { "you" }
    Group("🤖 Business Autopilot", "Clients' questions in chats linked to the modules below are answered from that module's records, and follow-ups go out. Every reply starts with “🤖 $name's assistant”, and anything that needs your judgement is passed to you.") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (on) "On — answering clients and sending follow-ups while iTeam is open on this PC" else "Off", Modifier.weight(1f), color = if (on) Look.greenText else Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (on) SoftBtn("Turn off", color = Look.redText) { on = false; Autopilot.setOn(store, false) } else Btn("Turn on", enabled = ready) { ask = true }
        }
        if (!ready) Text("Turn on AI above first (your own ChatGPT, Claude or Gemini key).", color = Look.orangeText, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Text("Modules on autopilot", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(4.dp))
        Choice(Autopilot.modules.map { it.first to ((if (it.first in mods) "✓ " else "") + it.second) }, "") { id ->
            Autopilot.setModule(store, id, id !in mods); mods = Autopilot.modulesOn(store) }
        Text("Core modules (chats, tasks, care, attendance, finance) are never answered automatically.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        val companies = remember(tick) { listOf("personal" to "Personal") + runCatching { Engine.sync.crmCompanies() }.getOrDefault(emptyList()) }
        if (companies.size > 1) {
            Spacer(Modifier.height(10.dp)); Text("Companies", color = Look.soft, fontSize = 12.sp); Spacer(Modifier.height(4.dp))
            Choice(companies.map { it.first to ((if (it.first !in off) "✓ " else "") + it.second) }, "") { id ->
                Autopilot.setCompany(store, id, id in off); off = Autopilot.companyOff(store) }
            Text("CRM leads and builder projects follow their company's switch.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Checkbox(follow, { follow = it; Autopilot.setFollowUps(store, it) })
            Text("Send follow-ups: a CRM follow-up when its date comes; a polite reminder for fees, rent and bills to the linked client every 3 days while due.", color = Look.ink, fontSize = 13.sp)
        }
        val log = remember(tick) { Autopilot.log(store) }
        Spacer(Modifier.height(10.dp)); Text("Recent automatic replies", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        if (log.isEmpty()) Text("Nothing yet.", color = Look.soft, fontSize = 13.sp)
        log.take(25).forEach { l ->
            Column(Modifier.padding(vertical = 5.dp)) {
                Text("${l.chat} · ${l.module} · ${dateText(l.at)} ${hm(l.at)}", color = Look.soft, fontSize = 12.sp)
                Text("Q: " + l.asked.take(200), color = Look.ink, fontSize = 12.sp)
                Text("A: " + l.answer.take(400), color = Look.ink, fontSize = 13.sp)
            }
        }
    }
    if (ask) Sheet("Turn on Autopilot?", { ask = false }, 520) {
        Text("This PC will reply to clients by itself while iTeam is open, using your AI. Replies are marked as your assistant and stay within the records of each chat.", color = Look.ink, fontSize = 14.sp)
        Text("Turn it on on one device only (this PC or one phone), so clients don't get two answers.", color = Look.orangeText, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        ButtonBar { SoftBtn("Cancel") { ask = false }; Btn("Turn on") { ask = false; on = true; Autopilot.setOn(store, true) } }
    }
}
