package com.jondhale.iteam

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Settings → AI → 🤖 Business Autopilot on Android (20 Dec 2026), the iPhone's choices (AutopilotSettingsView).

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutopilotSection(app: AppState) {
    val store = app.store
    var on by remember { mutableStateOf(Autopilot.on(store)) }
    var mods by remember { mutableStateOf(Autopilot.modulesOn(store)) }
    var off by remember { mutableStateOf(Autopilot.companyOff(store)) }
    var follow by remember { mutableStateOf(Autopilot.followUps(store)) }
    var ask by remember { mutableStateOf(false) }
    val ready = AiSettings.enabled(store) && AiSettings.ready(store)
    val name = store.myName.ifBlank { "you" }
    Text("🤖 " + tr("Business Autopilot"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tr(if (on) "On — answering clients & sending follow-ups" else "Answer clients and follow up automatically"), Modifier.weight(1f))
        Switch(on, { v -> if (v) ask = true else { on = false; Autopilot.setOn(store, false) } }, enabled = ready || on)
    }
    Text(tr("Clients' questions in chats linked to the modules below are answered from that module's records, and follow-ups go out. Every reply starts with “🤖 $name's assistant” so people always know. Anything that needs your judgement is passed to you."),
        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!ready) Text(tr("Turn on AI above first."), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
    if (ask) AlertDialog({ ask = false }, title = { Text(tr("Turn on Autopilot?")) }, text = {
        Text(tr("This phone will reply to clients by itself while iTeam is open, using your AI. Replies are marked as your assistant and stay within the records of each chat. Turn it on on one device only, so clients don't get two answers."))
    }, confirmButton = { TextButton({ ask = false; on = true; Autopilot.setOn(store, true) }) { Text(tr("Turn on")) } },
        dismissButton = { TextButton({ ask = false }) { Text(tr("Cancel")) } })
    Spacer(Modifier.height(8.dp))
    Text(tr("Modules on autopilot"), fontWeight = FontWeight.SemiBold)
    FlowRow {
        Autopilot.modules.forEach { (id, title) ->
            FilterChip(id in mods, { val v = id !in mods; Autopilot.setModule(store, id, v); mods = Autopilot.modulesOn(store) }, { Text(tr(title)) }, Modifier.padding(end = 6.dp))
        }
    }
    Text(tr("Core modules (chats, tasks, care, attendance, finance) are never answered automatically."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val companies = remember { listOf("personal" to tr("Personal")) + runCatching { app.sync.crmCompanies() }.getOrDefault(emptyList()) }
    if (companies.size > 1) {
        Text(tr("Companies"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
        FlowRow {
            companies.forEach { (id, title) ->
                FilterChip(id !in off, { val v = id in off; Autopilot.setCompany(store, id, v); off = Autopilot.companyOff(store) }, { Text(title) }, Modifier.padding(end = 6.dp))
            }
        }
        Text(tr("CRM leads and builder projects follow their company's switch."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        Text(tr("Send follow-ups"), Modifier.weight(1f)); Switch(follow, { follow = it; Autopilot.setFollowUps(store, it) })
    }
    Text(tr("CRM: a written follow-up to the client when the follow-up date arrives. Fees, rent and bills: a polite reminder to the linked client every 3 days while due."),
        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(tr("It answers while iTeam is open on this phone. For answers all day, keep it open on a PC or a spare phone on a charger — on one device only."),
        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    val log = remember(app.tick) { Autopilot.log(store) }
    Text(tr("Recent automatic replies"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
    if (log.isEmpty()) Text(tr("Nothing yet."), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    log.take(20).forEach { l ->
        Column(Modifier.padding(vertical = 5.dp)) {
            Text("${l.chat} · ${l.module} · ${dateText(l.at)} ${time(l.at)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Q: " + l.asked.take(200), fontSize = 12.sp)
            Text("A: " + l.answer.take(400), fontSize = 13.sp)
        }
    }
}
