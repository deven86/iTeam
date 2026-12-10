package com.jondhale.iteam

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Small pop-up suggestions now and then (asked 10 Dec 2026, same as the iPhone): "Play X and O with a contact", and
 *  "Did you know…?" about one feature each, with Yes / Not now; Yes explains it in a few steps and opens the place.
 *  Rules: at most one a day; only on the chat list with nothing else open; not on the first day and not soon after the
 *  "Recommend iTeam" popup; each one once, and again only after three weeks if it was not answered Yes; a switch in
 *  Settings. Every pop-up carries the share line, which opens the invite popup that already exists (the theme and the
 *  badge point are given when a friend joins with the person's reference code, as before). */
object Tips {
    data class Tip(val id: String, val icon: String, val title: String, val text: String, val steps: List<String>, val goLabel: String, val go: String)
    const val shareLine = "Share iTeam: get a beautiful theme behind your chats and 1 badge point"

    val all = listOf(
        Tip("xo", "❌⭕", "Play X and O with a friend", "Challenge someone from your contacts to a quick game, right inside your chat.",
            listOf("Pick one of your contacts.", "Tap their name to send the challenge.", "When they accept, you take turns in the chat. The result is written in the chat."),
            "Pick a contact", "xo"),
        Tip("company", "🏢", "Did you know? You can set up your own company", "Attendance, tasks and your team in one place. Do you want to know how?",
            listOf("Open Attendance.", "Tap New company and give it a name.", "Add your people. Those on iTeam punch in from their own phones; the others you mark yourself.",
                "The same company then appears in Tasks, Finance, Stock and the other company modules."),
            "Open Attendance", "attendance"),
        Tip("magic", "✨", "Did you know? A message can be sent later", "Magic moment sends it at the day and time you choose. Do you want to know how?",
            listOf("Open a chat and type your message.", "Tap the attach button and choose ✨ Magic moment.", "Pick the day and time. It appears for them at that moment."),
            "OK", ""),
        Tip("trail", "🔗", "Did you know? You can connect a meeting, a task and a record", "The Trail keeps the whole story in one line. Do you want to know how?",
            listOf("Open any task, meeting or record.", "Under Trail, tap Connect to a meeting, task, record…", "Pick what it led to. Everyone in that chat sees the connection, and one PDF can hold the whole workflow."),
            "OK", ""),
    )

    private fun seen(store: Store, id: String) = store.pref("tips.seen.$id", "0").toLongOrNull() ?: 0L

    /** The one to show now, or null. Marks nothing. */
    fun due(store: Store): Tip? {
        if (!store.prefBool("tips.on", true) || store.me.isEmpty()) return null
        val now = System.currentTimeMillis()
        val first = store.pref("tips.firstSeen", "0").toLongOrNull() ?: 0L
        if (first == 0L) { store.setPref("tips.firstSeen", now.toString()); return null }
        if (now - first < 12 * 3_600_000L) return null                                              // not on the first day
        if (now - (store.pref("tips.lastShown", "0").toLongOrNull() ?: 0L) < 20 * 3_600_000L) return null   // one a day
        if (now - (store.pref("invite.shownAt", "0").toLongOrNull() ?: 0L) < 2 * 3_600_000L) return null    // not after the invite popup
        all.firstOrNull { seen(store, it.id) == 0L }?.let { return it }
        return all.filter { store.pref("tips.yes.${it.id}", "") != "1" && now - seen(store, it.id) > 21L * 86_400_000L }.minByOrNull { seen(store, it.id) }
    }
    fun markShown(store: Store, t: Tip) { val now = System.currentTimeMillis().toString(); store.setPref("tips.lastShown", now); store.setPref("tips.seen.${t.id}", now) }
    fun markYes(store: Store, t: Tip) = store.setPref("tips.yes.${t.id}", "1")
}

/** Lives on the chat list (so never over a form or another page). */
@Composable
fun TipsHost(app: AppState, open: (Page) -> Unit) {
    var showing by remember { mutableStateOf<Tips.Tip?>(null) }
    var explaining by remember { mutableStateOf<Tips.Tip?>(null) }
    var picking by remember { mutableStateOf(false) }
    var invite by remember { mutableStateOf(false) }
    val sheets = LocalSheetHost.current
    LaunchedEffect(app.store.me) {
        if (app.store.me.isEmpty()) return@LaunchedEffect
        if (Probe.on) {                                    // the emulator check: `--es page tips` shows the first one at once
            if (Probe.page == "tips") { kotlinx.coroutines.delay(1500); showing = Tips.all.first() }
            return@LaunchedEffect
        }
        // A quiet moment: some time after the list is shown, and only while no sheet or page is open over it.
        repeat(6) {
            kotlinx.coroutines.delay(45_000)
            if (showing != null || explaining != null || invite) return@LaunchedEffect
            if (sheets?.list?.isEmpty() != false) {
                val t = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Tips.due(app.store) }
                if (t != null) { Tips.markShown(app.store, t); showing = t }
                return@LaunchedEffect
            }
        }
    }
    @Composable fun ShareLine(onTap: () -> Unit) {
        Row(Modifier.padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).clickable { onTap() }.padding(vertical = 8.dp, horizontal = 4.dp)) {
            Text("🎁  " + tr(Tips.shareLine) + "  ›", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    showing?.let { t ->
        AlertDialog(onDismissRequest = { showing = null },
            title = { Text(t.icon + "  " + tr(t.title)) },
            text = { Column { Text(tr(t.text)); ShareLine { showing = null; invite = true } } },
            confirmButton = { TextButton({ showing = null; Tips.markYes(app.store, t); explaining = t }) { Text(tr("Yes, show me")) } },
            dismissButton = { PlainButton({ showing = null }) { Text(tr("Not now")) } })
    }
    explaining?.let { t ->
        AlertDialog(onDismissRequest = { explaining = null },
            title = { Text(tr(t.title)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                t.steps.forEachIndexed { i, s -> Row(Modifier.padding(vertical = 4.dp)) { Text("${i + 1}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(26.dp)); Text(tr(s)) } }
                ShareLine { explaining = null; invite = true }
                Text(tr("Suggestions like this can be switched off in Settings: Tips and suggestions."), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            } },
            confirmButton = { TextButton({
                explaining = null
                when (t.go) { "xo" -> picking = true; "attendance" -> open(Page.Attendance) }
            }) { Text(tr(t.goLabel)) } },
            dismissButton = if (t.go.isEmpty()) null else ({ PlainButton({ explaining = null }) { Text(tr("Close")) } }))
    }
    if (picking) {
        val people = remember { app.store.contactList().filter { it.userID != app.store.me && !it.userID.startsWith("demo_") && !it.userID.startsWith("probe_") } }
        val scope = rememberCoroutineScope()
        AlertDialog(onDismissRequest = { picking = false },
            title = { Text(tr("Play X and O with…")) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                if (people.isEmpty()) Text(tr("No contacts yet. Add someone in Chats first, then challenge them."))
                people.forEach { c ->
                    Text(c.name.ifEmpty { c.userID }, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                        picking = false
                        app.run(scope) {
                            val conv = app.sync.ensureDirect(c.userID)
                            app.sync.gameInvite(conv, c.userID)
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { open(Page.Chat(conv)) }
                        }
                    }.padding(vertical = 12.dp, horizontal = 6.dp))
                }
            } },
            confirmButton = { PlainButton({ picking = false }) { Text(tr("Close")) } })
    }
    if (invite) InvitePopup(app) { invite = false }
}
