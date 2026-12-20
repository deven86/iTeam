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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// One Approvals inbox on the PC (20 Dec 2026): the same rules as the phones (shared ApprovalsCore.kt) — leave, visits,
// attendance changes, holidays, roster duties, company invitations, stock requirements, payments, refunds and
// accounts, approvals, task acceptances and society checks. Approve or reject in the row, or open the item.

/** Opens the place a row belongs to, in the PC's own screens. */
fun pcGo(g: Go) {
    when (g) {
        is Go.Chat -> Nav.openChat(g.conv)
        is Go.Company -> Nav.goTab("attendance")
        Go.Roster -> Nav.goTab("roster")
        is Go.Req -> { Nav.module = "stockpro"; Nav.moduleKey++; Nav.goTab("modules") }
        Go.Finance -> Nav.goTab("finance")
        is Go.Task -> Nav.goTab("tasks")
        is Go.Society -> { Nav.module = "society"; Nav.moduleKey++; Nav.goTab("modules") }
        is Go.Matter -> Nav.goTab("law")
        Go.Meetings -> { Nav.module = "work"; Nav.moduleKey++; Nav.goTab("modules") }
        Go.Events -> { Nav.module = "life"; Nav.moduleKey++; Nav.goTab("modules") }
    }
}

/** How many things wait on me (counted off the screen's thread). */
@Composable
fun rememberInboxCount(): Int {
    val tick by Engine.tick
    val n by produceState(0, tick) { value = withContext(Dispatchers.Default) { runCatching { Engine.sync.inbox().first.size }.getOrDefault(0) } }
    return n
}

@Composable
fun ApprovalsTab(onBack: () -> Unit) {
    val tick by Engine.tick
    var data by remember { mutableStateOf<Pair<List<InboxItem>, List<InboxItem>>?>(null) }
    LaunchedEffect(tick) { data = withContext(Dispatchers.Default) { runCatching { Engine.sync.inbox() }.getOrDefault(emptyList<InboxItem>() to emptyList()) } }
    var tab by remember { mutableIntStateOf(0) }
    var module by remember { mutableStateOf("") }
    var company by remember { mutableStateOf("") }
    var rejecting by remember { mutableStateOf<InboxItem?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    val d = data
    val source = if (d == null) emptyList() else if (tab == 0) d.first else d.second
    val items = source.filter { (module.isEmpty() || it.module == module) && (company.isEmpty() || it.company == company) }
    val quick = if (tab == 0) items.filter { it.quick && it.approve != null } else emptyList()
    fun act(f: () -> Unit) = bg { f(); Engine.tick.intValue++ }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp)) {
        SoftBtn("‹ Modules") { onBack() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Approvals", Modifier.weight(1f))
            if (quick.size > 1) Btn("Approve all (${quick.size})", color = Look.green) { confirmAll = true }
        }
        Text("Everything waiting on you from every module — leave, payments, requirements, duties, refunds, approvals and task acceptances.", color = Look.soft, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Choice(listOf(0 to "For me (${d?.first?.size ?: 0})", 1 to "Waiting on others (${d?.second?.size ?: 0})"), tab) { tab = it; module = ""; company = "" }
        val modules = source.map { it.module }.distinct().sorted()
        val companies = source.map { it.company }.filter { it.isNotEmpty() }.distinct().sorted()
        if (modules.size > 1) { Spacer(Modifier.height(8.dp)); Choice(listOf("" to "All") + modules.map { it to it }, module) { module = it } }
        if (companies.size > 1) { Spacer(Modifier.height(8.dp)); Choice(listOf("" to "All companies") + companies.map { it to it }, company) { company = it } }
        Spacer(Modifier.height(12.dp))
        if (d == null) Text("Looking…", color = Look.soft)
        else if (items.isEmpty()) Text(if (tab == 0) "Nothing waiting on you." else "Nothing you raised is waiting on others.", color = Look.soft, fontSize = 14.sp)
        items.forEach { it ->
            val late = it.waitingDays >= 1
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Look.t.card).padding(14.dp)) {
                Row(Modifier.fillMaxWidth().androidxClick { it.open?.let { g -> pcGo(g) } }, verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(it.color)), contentAlignment = Alignment.Center) { Text("✓", color = Color.White, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(it.title, color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2)
                        Text(it.detail, color = Look.soft, fontSize = 12.sp, maxLines = 3)
                        val wait = when (it.waitingDays) { 0 -> "today"; 1 -> "waiting 1 day"; else -> "waiting ${it.waitingDays} days" }
                        Text(listOf(it.module, it.company, wait).filter { s -> s.isNotEmpty() }.joinToString(" · "), color = if (late) Look.redText else Look.soft,
                            fontSize = 11.sp, fontWeight = if (late) FontWeight.Bold else FontWeight.Normal)
                    }
                    it.amount?.let { a -> Text(inr(a), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                }
                if (tab == 0 && (it.approve != null || it.reject != null || it.open != null)) Row(Modifier.padding(top = 8.dp)) {
                    if (it.approve != null && it.quick) Btn(it.approveTitle, color = Look.green) { val x = it; act { x.approve?.invoke() } }
                    else if (it.open != null) Btn("Open to decide") { it.open?.let { g -> pcGo(g) } }
                    if (it.reject != null) { Spacer(Modifier.width(8.dp)); SoftBtn(it.rejectTitle, color = Look.redText) { rejecting = it } }
                }
            }
        }
    }
    rejecting?.let { x ->
        var reason by remember(x.id) { mutableStateOf("") }
        Sheet(x.rejectTitle + " — " + x.title, { rejecting = null }, 520) {
            Field(reason, { reason = it }, "Why? (optional)", Modifier.fillMaxWidth(), label = "Reason")
            ButtonBar { SoftBtn("Cancel") { rejecting = null }; Btn("Send", color = Look.red) { val r = reason.trim(); rejecting = null; act { x.reject?.invoke(r) } } }
        }
    }
    if (confirmAll) Sheet("Approve all ${quick.size}?", { confirmAll = false }, 460) {
        Text("Only items that need no form are approved. Others stay in the list.", color = Look.ink, fontSize = 14.sp)
        ButtonBar { SoftBtn("Cancel") { confirmAll = false }; Btn("Approve all", color = Look.green) { confirmAll = false; val list = quick; act { list.forEach { x -> runCatching { x.approve?.invoke() } } } } }
    }
}
