package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/** Android's screen for an inbox row's place. */
fun Go.page(): Page = when (this) {
    is Go.Chat -> Page.Chat(conv); is Go.Company -> Page.AttCompany(id); Go.Roster -> Page.Roster; is Go.Req -> Page.Req(id)
    Go.Finance -> Page.Finance; is Go.Task -> Page.Task(id); is Go.Society -> Page.Society(id)
    is Go.Matter -> Page.BizParent("legal", id); Go.Meetings -> Page.Meetings; Go.Events -> Page.Events
}

// MARK: - Screen

@Composable
fun ApprovalsScreen(app: AppState, onBack: (() -> Unit)?, open: (Page) -> Unit) {
    val scope = rememberCoroutineScope()
    val data = remember(app.tick) { app.sync.inbox() }
    var tab by remember { mutableIntStateOf(0) }
    var module by remember { mutableStateOf("") }
    var company by remember { mutableStateOf("") }
    var rejecting by remember { mutableStateOf<InboxItem?>(null) }
    var reason by remember { mutableStateOf("") }
    var confirmAll by remember { mutableStateOf(false) }
    val source = if (tab == 0) data.first else data.second
    val items = source.filter { (module.isEmpty() || it.module == module) && (company.isEmpty() || it.company == company) }
    val quick = if (tab == 0) items.filter { it.quick && it.approve != null } else emptyList()
    fun act(f: () -> Unit) = app.run(scope) { f(); app.changed() }

    Scaffold(topBar = {
        PremiumTopBar(tr("Approvals"), onBack, actions = {
            if (quick.size > 1) TextButton({ confirmAll = true }) { Text(tr("Approve all") + " (${quick.size})") }
        })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(Modifier.fillMaxWidth()) {
                    FilterChip(tab == 0, { tab = 0 }, label = { Text(tr("For me") + " (${data.first.size})") }); Spacer(Modifier.width(8.dp))
                    FilterChip(tab == 1, { tab = 1 }, label = { Text(tr("Waiting on others") + " (${data.second.size})") })
                }
                val modules = source.map { it.module }.distinct().sorted()
                val companies = source.map { it.company }.filter { it.isNotEmpty() }.distinct().sorted()
                if (modules.size > 1 || companies.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp)) {
                    if (companies.size > 1) {
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            AssistChip({ menu = true }, label = { Text(company.ifEmpty { tr("All companies") }) }, leadingIcon = { Icon(Icons.Default.Business, null) })
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text(tr("All companies")) }, { company = ""; menu = false })
                                companies.forEach { c -> DropdownMenuItem({ Text(c) }, { company = c; menu = false }) }
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    FilterChip(module.isEmpty(), { module = "" }, label = { Text(tr("All")) }); Spacer(Modifier.width(6.dp))
                    modules.forEach { m -> FilterChip(module == m, { module = if (module == m) "" else m }, label = { Text(tr(m)) }); Spacer(Modifier.width(6.dp)) }
                }
            }
            if (items.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (tab == 0) Icons.Default.Verified else Icons.Default.HourglassEmpty, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(tr(if (tab == 0) "Nothing waiting on you" else "Nothing waiting on others"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    Text(tr(if (tab == 0) "Leave, payments, requirements, duties and approvals from every module appear here." else "Requests you raised that are still pending appear here."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(items, key = { it.id }) { it ->
                InboxRow(it, tab == 0, onOpen = { p -> open(p) }, onApprove = { act { it.approve?.invoke() } }, onReject = { reason = ""; rejecting = it })
            }
        }
    }
    rejecting?.let { it ->
        AlertDialog(onDismissRequest = { rejecting = null }, title = { Text(tr(it.rejectTitle)) },
            text = { OutlinedTextField(reason, { reason = it }, label = { Text(tr("Why? (optional)")) }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton({ val r = reason.trim(); val x = it; rejecting = null; act { x.reject?.invoke(r) } }) { Text(tr("Send")) } },
            dismissButton = { TextButton({ rejecting = null }) { Text(tr("Cancel")) } })
    }
    if (confirmAll) AlertDialog(onDismissRequest = { confirmAll = false }, title = { Text(tr("Approve all") + " ${quick.size}?") },
        text = { Text(tr("Only items that need no form are approved. Others stay in the list.")) },
        confirmButton = { TextButton({ confirmAll = false; val list = quick; act { list.forEach { x -> runCatching { x.approve?.invoke() } } } }) { Text(tr("Approve all")) } },
        dismissButton = { TextButton({ confirmAll = false }) { Text(tr("Cancel")) } })
}

@Composable
private fun InboxRow(it: InboxItem, forMe: Boolean, onOpen: (Page) -> Unit, onApprove: () -> Unit, onReject: () -> Unit) {
    val overdue = it.waitingDays >= 1
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth().clickable(enabled = it.open != null) { it.open?.let { g -> onOpen(g.page()) } }, verticalAlignment = Alignment.Top) {
                Box(Modifier.size(38.dp).background(Color(it.color), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Verified, null, tint = Color.White)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(it.title, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    Text(it.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
                    val wait = when (it.waitingDays) { 0 -> tr("today"); 1 -> tr("waiting 1 day"); else -> "waiting ${it.waitingDays} days" }
                    Text(listOf(tr(it.module), it.company, wait).filter { s -> s.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall,
                        color = if (overdue) Color(0xFFFF3B30) else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (overdue) FontWeight.Bold else null)
                }
                it.amount?.let { a -> Text(money(a), fontWeight = FontWeight.SemiBold) }
            }
            if (forMe && (it.approve != null || it.reject != null || it.open != null)) Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                if (it.approve != null && it.quick) Button(onApprove, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34C759))) { Text(tr(it.approveTitle)) }
                else if (it.open != null) Button({ onOpen(it.open.page()) }, Modifier.weight(1f)) { Text(tr("Open to decide")) }
                if (it.reject != null) { Spacer(Modifier.width(8.dp)); OutlinedButton(onReject, Modifier.weight(1f)) { Text(tr(it.rejectTitle)) } }
            }
        }
    }
}

/** Bell with the count of things waiting on me (top of Chats). */
@Composable
fun ApprovalsBell(app: AppState, open: (Page) -> Unit, modifier: Modifier = Modifier) {
    // Counted off the screen's thread: it reads every company, requirement and task, and on a large store the Chats
    // screen froze while it waited (16 Dec 2026).
    val n by produceState(0, app.tick) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { app.sync.inbox().first.size }.getOrDefault(0) } }
    BadgedBox(badge = { if (n > 0) Badge { Text("$n") } }) {
        IconButton({ open(Page.Approvals) }, modifier) { Icon(if (n > 0) Icons.Default.Verified else Icons.Default.TaskAlt, tr("Approvals"), tint = Brand) }
    }
}
