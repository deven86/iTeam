package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.BizSpecs

/** "Connected to" on the PC (19 Dec 2026), the same map as the phones: the core modules a module's data also lives
 *  in, one click away, at the bottom of each module. */
object PcLinks {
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

    fun links(id: String): List<String> =
        (own(id) + listOf("tasks", "meetings", "finance", "attendance")).distinct().filter { it != id && target(it) != null }

    /** Where a link opens on the PC: a tab of its own, or a module inside the Modules tab. */
    fun target(id: String): Pair<String, String?>? = when (id) {
        "tasks" -> "tasks" to null
        "attendance" -> "attendance" to null
        "finance" -> "finance" to null
        "legal" -> "law" to null
        "meetings" -> "modules" to "work"
        "crm" -> "modules" to "sales"
        "build" -> "modules" to "build"
        "stock" -> "modules" to "stockpro"
        "society" -> "modules" to "society"
        "gym" -> "modules" to "gym"
        "care", "doctor", "events" -> "modules" to "life"
        "survey" -> "modules" to "survey"
        else -> if (BizSpecs.spec(id) != null) "modules" to id else null
    }

    fun title(id: String): String = BizSpecs.spec(id)?.title ?: when (id) {
        "tasks" -> "Tasks"; "meetings" -> "Meetings"; "finance" -> "Finance"; "attendance" -> "Attendance"; "crm" -> "CRM"
        "build" -> "Construction"; "stock" -> "Stock"; "society" -> "Society"; "gym" -> "Gym"; "care" -> "iLife Care"
        "doctor" -> "Doctor"; "events" -> "Events"; "survey" -> "Survey"; "legal" -> "Law"
        else -> id.replaceFirstChar { it.uppercase() }
    }

    fun open(id: String) {
        val (tab, module) = target(id) ?: return
        if (module != null) { Nav.module = module; Nav.moduleKey++ }
        Nav.goTab(tab)
    }
}

@Composable
fun ConnectedBar(id: String) {
    val ls = remember(id) { PcLinks.links(id) }
    if (ls.isEmpty()) return
    Row(Modifier.fillMaxWidth().background(if (Look.skin != null) androidx.compose.ui.graphics.Color.Transparent else Look.line.copy(alpha = 0.35f)).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Connected to", fontSize = 12.sp, color = Look.soft)
        ls.forEach { l ->
            Text(PcLinks.title(l), Modifier.clip(RoundedCornerShape(50)).background(Look.acc.copy(alpha = 0.14f)).clickable { PcLinks.open(l) }
                .padding(horizontal = 12.dp, vertical = 5.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Look.accText)
        }
    }
}

/** A module screen with its "Connected to" bar underneath. */
@Composable
fun WithConnected(id: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) { content() }
        ConnectedBar(id)
    }
}
