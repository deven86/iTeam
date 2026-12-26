package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** "Connected to": the core modules a module's data also lives in, one tap away (same map as iPhone). */
object ModuleLinks {
    fun idOf(p: Page): String? = when (p) {
        Page.TasksPage -> "tasks"; Page.Attendance -> "attendance"; Page.Finance -> "finance"; Page.CRM -> "crm"; Page.Societies -> "society"
        Page.Gym -> "gym"; Page.Care -> "care"; Page.Doctor -> "doctor"; Page.Events -> "events"; Page.Meetings -> "meetings"; Page.Builder -> "build"
        Page.Survey -> "survey"; Page.Stock -> "stock"; is Page.BizModule -> p.module; else -> null
    }
    /** Every module reaches the core modules, and the core modules reach each other (same rule as iPhone). */
    fun links(id: String): List<String> = (own(id) + listOf("tasks", "meetings", "finance", "attendance")).distinct().filter { it != id }
    private fun own(id: String): List<String> = when (id) {
        "tasks" -> listOf("finance", "meetings", "attendance")
        "gym" -> listOf("care", "finance", "bills")
        "legal" -> listOf("tasks", "meetings", "finance", "bills")
        "clinic" -> listOf("care", "finance", "bills")
        "doctor" -> listOf("care")
        "tuition" -> listOf("finance", "bills", "attendance")
        "rent", "home" -> listOf("bills", "finance")
        "khata" -> listOf("finance")
        "kids" -> listOf("care", "bills", "finance")
        "petcare" -> listOf("care", "bills")
        "travel" -> listOf("finance", "tasks")
        "attendance" -> listOf("finance", "tasks")
        "finance" -> listOf("bills", "tasks", "attendance")
        "crm" -> listOf("finance", "tasks", "meetings")
        "society" -> listOf("bills", "finance", "attendance", "meetings")
        "build" -> listOf("finance", "attendance", "tasks", "stock")
        "stock" -> listOf("finance", "build")
        "care" -> listOf("doctor", "gym", "bills")
        "events" -> listOf("finance", "meetings")
        "meetings", "survey", "grievance" -> listOf("tasks")
        "bills" -> listOf("finance")
        "admissions" -> listOf("finance", "tuition")
        "vendors", "procurement", "farm" -> listOf("finance", "bills")
        "marketing" -> listOf("finance", "crm")
        else -> emptyList()
    }
    fun page(id: String): Page? = if (PlayCut.hides(id)) null else when (id) {
        "tasks" -> Page.TasksPage; "attendance" -> Page.Attendance; "finance" -> Page.Finance; "crm" -> Page.CRM; "society" -> Page.Societies
        "gym" -> Page.Gym; "care" -> Page.Care; "doctor" -> Page.Doctor; "events" -> Page.Events; "meetings" -> Page.Meetings; "build" -> Page.Builder
        "survey" -> Page.Survey; "stock" -> Page.Stock
        else -> if (BizSpecs.spec(id) != null) Page.BizModule(id) else null
    }
    fun title(id: String): String = BizSpecs.spec(id)?.title ?: tabOptions.firstOrNull { it.id == id }?.title?.let { tr(it) } ?: when (id) {
        "doctor" -> tr("Doctor"); "survey" -> tr("Survey"); else -> id.replaceFirstChar { it.uppercase() } }
}

@Composable
fun ConnectedStrip(app: AppState, id: String, open: (Page) -> Unit) {
    val ls = ModuleLinks.links(id).filter { it != id && ModuleLinks.page(it) != null }
    if (ls.isEmpty()) return
    // Dark mode needs a lighter violet: the dark one was hard to read on a near-black strip.
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ink = if (dark) Color(0xFFCDB8FF) else Color(0xFF5B2DB8)
    Surface(tonalElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Connected to"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ls.forEach { l ->
                Text(ModuleLinks.title(l), Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF7B3FE4).copy(alpha = if (dark) 0.30f else 0.12f))
                    .clickable { ModuleLinks.page(l)?.let(open) }.padding(horizontal = 12.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ink)
            }
        }
    }
}
