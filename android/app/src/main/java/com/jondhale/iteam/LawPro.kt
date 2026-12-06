package com.jondhale.iteam

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Law Pro → Cause list & diary: every hearing still to come (or not yet written up) and every open deadline,
// across all matters I own or share, by day; PDF to print or send.

class LawLine(val id: String, val matterID: String, val ms: Long, val deadline: Boolean, val matter: String, val court: String,
              val caseNo: String, val purpose: String, val advocate: String)

object LawRead {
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
                    Card(Modifier.fillMaxWidth().clickable { open(Page.BizParent("legal", l.matterID)) }, shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(dateText(l.ms) + "  ·  " + l.matter, fontWeight = FontWeight.SemiBold)
                            Text((if (l.deadline) "⏰ " + tr("Deadline") + " · " else "") + l.purpose, fontSize = 13.sp,
                                color = if (l.deadline) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
                            val foot = listOf(l.court, l.caseNo, l.advocate).filter { it.isNotEmpty() }.joinToString(" · ")
                            if (foot.isNotEmpty()) Text(foot, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
