package com.jondhale.iteam

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Law: "Matter disposed of" closes the matter; a closed matter shows how it ended and can be reopened (24 Dec 2026). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LawDisposeCard(app: AppState, m: Rec, hearings: List<Rec>, canClose: Boolean) {
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    var reopening by remember { mutableStateOf(false) }
    if (m.status == "Disposed") {
        PremiumCard {
            Text("✓ " + tr("Matter disposed of — closed"), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            LawDispose.line(m).let { if (it.isNotEmpty()) Text(it, style = MaterialTheme.typography.bodyMedium) }
            m.extra(LawDispose.NOTE).let { if (it.isNotEmpty()) Text(it, Modifier.padding(top = 4.dp)) }
            Text(tr("A closed matter is off the next-date board and the cause list. Its hearings, papers and fees stay as they are."),
                Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (canClose) OutlinedButton({ reopening = true }, Modifier.padding(top = 8.dp)) { Text(tr("Reopen the matter")) }
        }
    } else if (canClose) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp), horizontalArrangement = Arrangement.End) {
            OutlinedButton({ closing = true }) { Text("✓ " + tr("Matter disposed of")) }
        }
    }
    if (reopening) AlertDialog(onDismissRequest = { reopening = false }, title = { Text(tr("Reopen this matter?")) },
        text = { Text(tr("For a matter that is restored, remanded or taken up again. It goes back to Pending and asks for the next date.")) },
        confirmButton = { TextButton({ reopening = false; app.run(scope) { app.sync.lawReopen(m) } }) { Text(tr("Reopen")) } },
        dismissButton = { TextButton({ reopening = false }) { Text(tr("Cancel")) } })
    if (closing) {
        var on by remember { mutableStateOf(System.currentTimeMillis()) }
        var how by remember { mutableStateOf(LawDispose.results[0]) }
        var note by remember { mutableStateOf("") }
        var pick by remember { mutableStateOf(false) }
        var menu by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { closing = false }, title = { Text(tr("Matter disposed of")) },
            text = {
                Column {
                    TextButton({ pick = true }) { Text(tr("Disposed on") + ": " + dateText(on)) }
                    Box {
                        TextButton({ menu = true }) { Text(tr("How it ended") + ": " + tr(how)) }
                        DropdownMenu(menu, { menu = false }) { LawDispose.results.forEach { r -> DropdownMenuItem({ Text(tr(r)) }, { how = r; menu = false }) } }
                    }
                    OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text(tr("Note — the order in short (optional)")) }, minLines = 2)
                    Text(tr("The matter is closed for everyone on the case. Dates still ahead are marked as not needed. You can reopen it later."),
                        Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton({ closing = false; val o = on; val h = how; val n = note; app.run(scope) { app.sync.lawDispose(m, hearings, o, h, n) } }) { Text(tr("Close matter")) } },
            dismissButton = { TextButton({ closing = false }) { Text(tr("Cancel")) } })
        if (pick) {
            val state = rememberDatePickerState(initialSelectedDateMillis = on)
            DatePickerDialog(onDismissRequest = { pick = false },
                confirmButton = { TextButton({ state.selectedDateMillis?.let { on = it }; pick = false }) { Text(tr("OK")) } }) { DatePicker(state) }
        }
    }
}
