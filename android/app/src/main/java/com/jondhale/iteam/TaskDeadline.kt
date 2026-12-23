package com.jondhale.iteam

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Deadline, missed-deadline reasons and the owner's review (23 Dec 2026), same rules as the iPhone:
// not finished by the deadline → red, the owner reviews and the assignees give the reason; finished late → no badge point.

private fun whenText(ms: Long) = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(ms))
fun taskActionTitle(a: String) = when (a) { "extended" -> "Deadline extended"; "accepted" -> "Reason accepted"; "rejected" -> "Reason not accepted"; else -> "" }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDeadlineCard(app: AppState, t: TaskRec) {
    val due = t.due ?: return
    if (!t.missedDeadline) return
    val me = app.store.me
    val scope = rememberCoroutineScope()
    val red = MaterialTheme.colorScheme.error
    var reason by remember(t.id) { mutableStateOf("") }
    var reviewing by remember { mutableStateOf(false) }
    PremiumCard {
        Text("⚠ " + (if (t.status == "done") tr("Finished after the deadline") else tr("Deadline missed")) + " — " + whenText(due), color = red, fontWeight = FontWeight.Bold)
        if (t.noPoint) Text(tr("No badge point — the work was not completed within the deadline."), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall)
        t.answerable.forEach { u ->
            val c = t.cause(u)
            if (c != null) {
                Text((if (u == me) tr("Your reason") else app.store.name(u) + " — " + tr("reason")), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(c.first)
                Text(whenText(c.second), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (u != me) Text("⏳ " + app.store.name(u) + " " + tr("has not given a reason yet"), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall)
        }
        if (t.owesCause(me)) {
            OutlinedTextField(reason, { reason = it }, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text(tr("Why was it not completed in time? (required)")) }, minLines = 2)
            Button({ val text = reason.trim(); reason = ""; app.run(scope) { app.sync.taskCause(t.id, text) } }, Modifier.padding(top = 8.dp), enabled = reason.isNotBlank()) { Text(tr("Send reason")) }
        }
        t.review?.let { r ->
            val a = r.optString("action")
            Text((if (a == "rejected") "✗ " else "✓ ") + tr(taskActionTitle(a)), Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold, color = if (a == "rejected") red else MaterialTheme.colorScheme.primary)
            if (r.optString("note").isNotEmpty()) Text(r.optString("note"))
            Text(app.store.name(r.optString("by")) + " · " + whenText(SwiftDate.toMillis(r.optDouble("at", 0.0))), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (t.createdBy == me) {
            Button({ reviewing = true }, Modifier.padding(top = 10.dp)) { Text(tr(if (t.review == null) "Review deadline" else "Review again")) }
            if (t.awaitsReview) Text(tr("Read the reasons, then extend the deadline or take action."), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (reviewing) {
        var action by remember { mutableStateOf("extended") }
        var note by remember { mutableStateOf("") }
        var newDue by remember { mutableStateOf(System.currentTimeMillis() + 86_400_000L) }
        var pick by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { reviewing = false },
            title = { Text(tr("Review deadline")) },
            text = {
                Column {
                    t.answerable.forEach { u ->
                        Text(app.store.name(u), fontWeight = FontWeight.Bold)
                        Text(t.cause(u)?.first ?: tr("No reason given yet"), Modifier.padding(bottom = 6.dp))
                    }
                    listOf("extended" to "Extend the deadline", "accepted" to "Accept the reason", "rejected" to "Do not accept the reason").forEach { (k, label) ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { RadioButton(action == k, { action = k }); Text(tr(label)) }
                    }
                    if (action == "extended") TextButton({ pick = true }) { Text(tr("New deadline") + ": " + whenText(newDue)) }
                    OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text(tr("Note to the team (optional)")) })
                    Text(tr(if (action == "extended") "Finished within the new deadline, the task earns its badge point." else "The task stays marked as late and earns no badge point."),
                        Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton({ reviewing = false; val a = action; val n = note; val d = newDue; app.run(scope) { app.sync.taskReview(t.id, a, n, if (a == "extended") d else null) } }) { Text(tr("Save")) } },
            dismissButton = { TextButton({ reviewing = false }) { Text(tr("Cancel")) } })
        if (pick) {
            val state = rememberDatePickerState(initialSelectedDateMillis = newDue)
            DatePickerDialog(onDismissRequest = { pick = false },
                confirmButton = { TextButton({ state.selectedDateMillis?.let { newDue = it + 18 * 3_600_000L }; pick = false }) { Text(tr("OK")) } }) { DatePicker(state) }
        }
    }
}
