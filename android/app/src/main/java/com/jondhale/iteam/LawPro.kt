package com.jondhale.iteam

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

// Law Pro → Cause list & diary: every hearing still to come (or not yet written up) and every open deadline,
// across all matters I own or share, by day; PDF to print or send.

class LawLine(val id: String, val matterID: String, val ms: Long, val deadline: Boolean, val matter: String, val court: String,
              val caseNo: String, val purpose: String, val advocate: String)

object LawRead {
    /** What a hearing is usually listed for: quick picks under "Purpose" (same list as the iPhone). */
    val purposes = listOf("Arguments", "Evidence", "Cross-examination", "Filing reply", "Framing of issues", "Orders", "Judgment", "Admission", "Interim application", "Mediation", "Compliance")

    /** Other upcoming hearings of mine on the same day, in a different matter: "Matter — Court" (the clash warning). */
    fun sameDay(store: Store, dayMs: Long, notMatter: String): List<String> {
        val z = java.time.ZoneId.systemDefault()
        fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(z).toLocalDate()
        val want = day(dayMs)
        val all = store.bizList("legal")
        return all.filter { it.kind == "hearing" && !it.deleted && it.status == "Upcoming" && it.parentID != notMatter && it.date != null && day(it.date!!) == want }
            .mapNotNull { h -> all.firstOrNull { it.id == h.parentID && !it.deleted }?.let { m -> court(m).let { c -> if (c.isEmpty()) m.title else "${m.title} — $c" } } }
            .distinct().sorted()
    }

    fun court(m: Rec): String = m.extra("Court / bench").ifEmpty { m.s("subtitle").substringBefore(",").trim() }

    fun diary(app: AppState): List<LawLine> {
        val all = app.store.bizList("legal").filter { !it.deleted }
        val matters = all.filter { it.parentID.isEmpty() }.associateBy { it.id }
        return all.filter { it.kind == "hearing" || it.kind == "deadline" }.mapNotNull { r ->
            val m = matters[r.parentID] ?: return@mapNotNull null
            // Someone else's matter is listed only when I am on its case team (its chat is a group) — not when I am
            // the client it is shared with. The same rule as on iPhone.
            if (m.owner != app.store.me && app.store.conv(m.conv)?.isGroup != true) return@mapNotNull null
            val deadline = r.kind == "deadline"
            val st = r.s("status")
            if (if (deadline) st == "Done" else st in listOf("Done", "Adjourned")) return@mapNotNull null
            val ms = r.p.optDoubleOrNull(if (deadline) "due" else "date")?.let { SwiftDate.toMillis(it) } ?: return@mapNotNull null
            LawLine(r.id, m.id, ms, deadline, m.s("title"), court(m), m.extra("Case number"), r.s("title"), m.extra("Advocate in charge"))
        }.sortedBy { it.ms }
    }

    /** 0 date passed · 1 today · 2 tomorrow · 3 this week · 4 later */
    fun bucket(ms: Long): Int {
        val day = 86_400_000L
        val today = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
        val diff = Math.floorDiv(ms - today, day)
        return when { diff < 0 -> 0; diff == 0L -> 1; diff == 1L -> 2; diff <= 7 -> 3; else -> 4 }
    }
    val buckets = listOf("Date passed — write what happened", "Today", "Tomorrow", "This week", "Later")

    fun lines(list: List<LawLine>): List<String> {
        val out = mutableListOf<String>()
        for ((day, l) in list.groupBy { dateText(it.ms) }) {
            out += ""; out += day.uppercase()
            for (x in l.sortedBy { it.court + it.matter }) {
                out += "  " + listOf(x.court, x.caseNo).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "—" }
                out += "      " + x.matter + "  —  " + (if (x.deadline) "DEADLINE: " else "") + x.purpose + (if (x.advocate.isNotEmpty()) "  ·  " + x.advocate else "")
                out += "      Outcome / next date: ______________________"
            }
        }
        if (out.isEmpty()) out += "Nothing listed."
        return out
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LawDiaryScreen(app: AppState, onBack: () -> Unit, open: (Page) -> Unit) {
    val ctx = LocalContext.current
    var range by remember { mutableStateOf(3) }
    var calendar by remember { mutableStateOf(true) }      // the month calendar first (20 Dec 2026); the list is one tap away
    val all = remember(app.tick) { LawRead.diary(app) }
    val shown = all.filter { LawRead.bucket(it.ms) <= range }
    Scaffold(topBar = { PremiumTopBar(tr("Cause list & diary"), onBack) {
        IconButton({ runCatching {
            val title = "Cause list — " + listOf("", "today", "today and tomorrow", "this week", "all dates")[range]
            Reports.share(ctx, "Law Pro", title, LawRead.lines(shown), listOf(0xFF232526, 0xFF414345))
        } }) { Text("PDF", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
    } }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(calendar, { calendar = true }, { Text(tr("Calendar"), fontSize = 12.sp) })
                    FilterChip(!calendar, { calendar = false }, { Text(tr("Cause list"), fontSize = 12.sp) })
                }
            }
            if (calendar) {
                item { Column { LawCalendar(all) { open(Page.BizParent("legal", it)) } } }
                item { Spacer(Modifier.height(24.dp)) }
                return@LazyColumn
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "Today", 2 to "+ Tomorrow", 3 to "This week", 4 to "All").forEach { (v, label) ->
                        FilterChip(range == v, { range = v }, { Text(tr(label), fontSize = 12.sp) })
                    }
                }
            }
            if (shown.isEmpty()) item { Text(tr("Nothing listed. Add the next hearing date on a matter and it appears here."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            for (b in LawRead.buckets.indices) {
                val part = shown.filter { LawRead.bucket(it.ms) == b }
                if (part.isEmpty()) continue
                item { Text(tr(LawRead.buckets[b]), Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold, color = if (b == 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
                items(part.size) { i ->
                    val l = part[i]
                    // 13 Dec 2026 redesign: a diary card — the date as a block on the left (red when gone by), matter and purpose,
                    // court · case no. · advocate underneath, and "Today / Tomorrow / in 3 days".
                    val accent = if (l.deadline) Color(0xFFEA580C) else if (b == 0) Color(0xFFDC2626) else Color(0xFF4F46E5)
                    Card(Modifier.fillMaxWidth().clickable { open(Page.BizParent("legal", l.matterID)) }, shape = RoundedCornerShape(18.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.width(54.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.12f)).padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(java.text.SimpleDateFormat("d", java.util.Locale.getDefault()).format(java.util.Date(l.ms)), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = accent)
                                Text(java.text.SimpleDateFormat("MMM", java.util.Locale.getDefault()).format(java.util.Date(l.ms)), fontSize = 11.sp, color = accent)
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(l.matter, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text((if (l.deadline) "⏰ " + tr("Deadline") + " · " else "") + l.purpose, fontSize = 13.sp,
                                    color = if (l.deadline) accent else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                val foot = listOf(l.court, l.caseNo, l.advocate).filter { it.isNotEmpty() }.joinToString(" · ")
                                if (foot.isNotEmpty()) Text(foot, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                Row(Modifier.padding(top = 4.dp)) { DayChip(l.ms) }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

// ---- Share a matter's update: what happened on the latest date and the next date (same as iPhone) ----------------
object LawUpdate {
    private fun endOfToday(): Long = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        add(java.util.Calendar.DAY_OF_YEAR, 1) }.timeInMillis
    private fun sameDay(a: Long, b: Long): Boolean { val f = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US); return f.format(java.util.Date(a)) == f.format(java.util.Date(b)) }
    private fun day(ms: Long) = if (sameDay(ms, System.currentTimeMillis())) tr("Today") + " (" + dateText(ms) + ")" else dateText(ms)

    fun lines(m: Rec, kids: List<Rec>): List<String> {
        val live = kids.filter { !it.deleted }
        val hearings = live.filter { it.kind == "hearing" && it.date != null }
        val cut = endOfToday()
        val last = hearings.filter { it.date!! < cut }.maxByOrNull { it.date!! }
        val next = hearings.filter { it.date!! >= cut }.minByOrNull { it.date!! }
        val on = last?.date ?: System.currentTimeMillis()
        val orders = live.filter { it.kind == "order" && sameDay(it.date ?: it.created, on) }
        val out = mutableListOf("⚖️ " + m.title)
        val court = listOf(m.extra("Court / bench"), m.extra("Case number")).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { m.s("subtitle") }
        if (court.isNotBlank()) out += court
        out += ""
        if (last != null) {
            out += day(last.date!!) + ": " + last.title + (if (last.status.isEmpty()) "" else " — " + last.status)
            if (last.s("notes").isNotBlank()) out += last.s("notes")
        } else out += tr("No hearing recorded yet.")
        orders.forEach { o -> out += tr("Order") + ": " + o.title + (if (o.status.isEmpty()) "" else " (" + o.status + ")") }
        out += ""
        out += if (next != null) tr("Next date") + ": " + java.text.SimpleDateFormat("EEEE, d MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(next.date!!)) +
            (if (next.title.isEmpty()) "" else " — " + next.title) else tr("Next date") + ": " + tr("not fixed yet")
        return out
    }
    fun text(m: Rec, kids: List<Rec>) = lines(m, kids).joinToString("\n")
}

/** On a matter: share today's update — in an iTeam chat, outside (WhatsApp, Mail…), copy, or as a PDF. */
@Composable
fun LawShareCard(app: AppState, m: Rec, kids: List<Rec>) {
    val ctx = LocalContext.current
    var pick by remember { mutableStateOf(false) }
    var askAi by remember { mutableStateOf(false) }
    if (askAi) AskMatterDialog(app, m.id) { askAi = false }
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(tr("Share today's update"), fontWeight = FontWeight.Bold)
            Text(tr("What happened on the latest date and the next date."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ pick = true }) { Text(tr("iTeam chat")) }
                if (AiSettings.enabled(app.store)) FilledTonalButton({ askAi = true }) { Text("✨ " + tr("Ask AI")) }
                FilledTonalButton({
                    ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(android.content.Intent.EXTRA_TEXT, LawUpdate.text(m, kids)), tr("Share")))
                }) { Text(tr("Share…")) }
                FilledTonalButton({
                    (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("update", LawUpdate.text(m, kids)))
                    app.toast = tr("Copied")
                }) { Text(tr("Copy")) }
                FilledTonalButton({ runCatching { Reports.share(ctx, if (LawPro.on) "Law Pro" else "Legal", m.title + " — " + tr("update"), LawUpdate.lines(m, kids), listOf(0xFF232526, 0xFF414345)) } }) { Text("PDF") }
            }
        }
    }
    if (pick) {
        val convs = remember(app.tick) { app.store.convList().filter { !it.left }.sortedByDescending { it.updated }.take(60) }
        var picked by remember { mutableStateOf(setOf<String>()) }
        var search by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { pick = false }, title = { Text(tr("Send in an iTeam chat")) }, text = {
            Column(Modifier.heightIn(max = 460.dp)) {
                OutlinedTextField(search, { search = it }, label = { Text(tr("Search chats")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(convs.filter { search.isBlank() || it.title.contains(search.trim(), ignoreCase = true) }, key = { it.id }) { c ->
                        Row(Modifier.fillMaxWidth().clickable { picked = if (c.id in picked) picked - c.id else picked + c.id }.padding(vertical = 4.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(c.id in picked, null); Spacer(Modifier.width(8.dp)); Text(c.title, maxLines = 1)
                        }
                    }
                }
            }
        }, confirmButton = {
            TextButton({
                val ids = picked.toList(); val t = LawUpdate.text(m, kids); pick = false
                app.bg { var ok = 0; ids.forEach { id -> runCatching { app.sync.sendText(id, t); ok++ } }; if (ok > 0) { app.toast = tr("Sent"); app.hurry(); app.changed() } }
            }, enabled = picked.isNotEmpty()) { Text(tr("Send") + if (picked.isEmpty()) "" else " (${picked.size})") }
        }, dismissButton = { TextButton({ pick = false }) { Text(tr("Cancel")) } })
    }
}

// ---- Case team (same as iPhone): the matter moves to a group chat with the people picked; more can be added later ----
object LawTeam {
    /** The matter and everything under it, sent into the team chat (people only receive what is sent after they join). */
    private fun sendAll(app: AppState, m: Rec, conv: String, clearClient: Boolean) {
        val all = listOf(m) + app.store.bizList(m.s("module")).filter { it.parentID == m.id && !it.deleted }
        all.forEach { r ->
            val p = JSONObject(r.p.toString())
            if (clearClient) p.put("subjectID", "")
            app.sync.saveBiz(p, conv)
        }
    }
    fun make(app: AppState, m: Rec, people: List<String>) {
        val conv = app.sync.createGroup("⚖️ " + m.title.take(40), people)
        sendAll(app, m, conv, clearClient = true)
    }
    fun add(app: AppState, m: Rec, people: List<String>) {
        app.sync.addMembers(m.conv, people)
        sendAll(app, m, m.conv, clearClient = false)
    }
}

@Composable
fun LawTeamCard(app: AppState, m: Rec, open: (Page) -> Unit) {
    val group = app.store.conv(m.conv)?.takeIf { it.members.size > 2 || it.id.startsWith("g_") }
    val mine = m.owner == app.store.me
    if (group == null && !mine) return
    var pick by remember { mutableStateOf(false) }
    var optOut by remember { mutableStateOf(false) }
    if (optOut && group != null) AlertDialog(onDismissRequest = { optOut = false }, title = { Text(tr("Opt out of this case?")) },
        text = { Text(tr("You stop getting anything new from this case, and the team is told. What you already have stays on this phone. The owner can add you again.")) },
        confirmButton = { TextButton({
            optOut = false
            app.bg { runCatching { app.sync.sendText(group.id, "↩️ ${app.store.myName} opted out of the case “${m.title}”.") }; app.sync.leave(group.id) }
        }) { Text(tr("Opt out"), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ optOut = false }) { Text(tr("Cancel")) } })
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(tr("Case team"), fontWeight = FontWeight.Bold)
            if (group != null) {
                group.members.forEach { u -> Text("• " + (if (u == app.store.me) tr("You") else app.store.name(u)) + (if (u == group.owner) "  (" + tr("Owner") + ")" else ""), fontSize = 14.sp) }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({ open(Page.Chat(group.id)) }) { Text(tr("Team chat")) }
                    if (mine || group.owner == app.store.me) FilledTonalButton({ pick = true }) { Text(tr("Add people")) }
                }
                // A member who no longer works on the case removes themselves (15 Dec 2026). The owner cannot opt out.
                if (group.owner != app.store.me && app.store.me in group.members && !group.left) TextButton({ optOut = true }) { Text(tr("Opt out of this case"), color = MaterialTheme.colorScheme.error) }
                Text(tr("Everyone here sees the whole matter and can add hearings, orders, deadlines and papers. People you add later get the matter and everything in it."),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(tr("Pick one or more people. They get the whole matter and work on it with you."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FilledTonalButton({ pick = true }, Modifier.padding(top = 8.dp)) { Text(tr("Add a team (iTeam users)")) }
            }
        }
    }
    if (pick) {
        val inside = group?.members?.toSet() ?: emptySet()
        val people = remember { app.store.contactList().filter { it.userID != app.store.me && it.userID !in inside && !it.userID.startsWith("demo_") }.distinctBy { it.userID } }
        var chosen by remember { mutableStateOf(setOf<String>()) }
        var search by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { pick = false }, title = { Text(tr(if (group == null) "Case team" else "Add to the team")) }, text = {
            Column(Modifier.heightIn(max = 460.dp)) {
                if (people.isEmpty()) Text(tr("No iTeam contacts yet. Add people in Chats first."))
                else OutlinedTextField(search, { search = it }, label = { Text(tr("Search people")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(people.filter { search.isBlank() || it.name.contains(search.trim(), true) }, key = { it.userID }) { c ->
                        Row(Modifier.fillMaxWidth().clickable { chosen = if (c.userID in chosen) chosen - c.userID else chosen + c.userID }.padding(vertical = 4.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(c.userID in chosen, null); Spacer(Modifier.width(8.dp)); Text(app.store.name(c.userID), maxLines = 1)
                        }
                    }
                }
            }
        }, confirmButton = {
            TextButton({
                val ids = chosen.toList(); pick = false
                app.bg { runCatching { if (group == null) LawTeam.make(app, m, ids) else LawTeam.add(app, m, ids) }
                    .onSuccess { app.toast = tr("Done"); app.hurry(); app.changed() }.onFailure { app.toast = it.message ?: tr("Couldn't do that") } }
            }, enabled = chosen.isNotEmpty()) { Text(tr(if (group == null) "Make team" else "Add") + if (chosen.isEmpty()) "" else " (${chosen.size})") }
        }, dismissButton = { TextButton({ pick = false }) { Text(tr("Cancel")) } })
    }
}


/** In the matter form: pick the court from the list for a country, from my own saved courts, or type it (same as the iPhone). */
@Composable
fun CourtPickDialog(app: AppState, current: String, onPick: (String) -> Unit, onDone: () -> Unit) {
    var mine by remember { mutableStateOf(app.store.pref("law.myCourts", "").split("\n").filter { it.isNotBlank() }) }
    var country by remember { mutableStateOf(app.store.pref("law.country", LawCourts.countries.first().first)) }
    val typed = current.trim()
    fun saveMine(list: List<String>) { mine = list; app.store.setPref("law.myCourts", list.joinToString("\n")) }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Pick the court")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    LawCourts.countries.forEach { (name, _) -> FilterChip(country == name, { country = name; app.store.setPref("law.country", name) }, { Text(tr(name)) }, Modifier.padding(end = 6.dp)) }
                }
                if (typed.isNotEmpty() && typed !in mine) TextButton({ saveMine(mine + typed) }) { Text("☆ " + tr("Save to My courts") + ": " + typed) }
                if (mine.isNotEmpty()) {
                    Text(tr("My courts"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    mine.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c, Modifier.weight(1f).clickable { onPick(c); onDone() }.padding(vertical = 8.dp))
                            TextButton({ saveMine(mine - c) }) { Text("✕") }
                        }
                    }
                }
                LawCourts.countries.firstOrNull { it.first == country }?.second?.forEach { (title, courts) ->
                    Text(tr(title), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                    courts.forEach { c -> Text(c.trimEnd(',', ' '), Modifier.fillMaxWidth().clickable { onPick(c); onDone() }.padding(vertical = 8.dp)) }
                }
                Text(tr("Picking fills the court box below; a court that ends with a comma waits for the place (type it after the comma). Any court can simply be typed, and saved to My courts for next time."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
            }
        },
        confirmButton = { TextButton(onDone) { Text(tr("Close")) } })
}
