package com.jondhale.iteam.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.SwiftDate
import com.jondhale.iteam.TaskRec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Deadline, missed-deadline reasons and the owner's review (23 Dec 2026), same rules as the phones.

private fun whenPc(ms: Long) = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(ms))
private fun actionTitlePc(a: String) = when (a) { "extended" -> "Deadline extended"; "accepted" -> "Reason accepted"; "rejected" -> "Reason not accepted"; else -> "" }

@Composable
fun TaskDeadlinePc(t: TaskRec) {
    val due = t.due ?: return
    if (!t.missedDeadline) return
    val me = Engine.store.me
    var reason by remember(t.id) { mutableStateOf("") }
    var action by remember(t.id) { mutableStateOf("extended") }
    var note by remember(t.id) { mutableStateOf("") }
    var newDay by remember(t.id) { mutableStateOf("") }
    var reviewing by remember(t.id) { mutableStateOf(false) }
    Spacer(Modifier.height(14.dp))
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("⚠ " + (if (t.status == "done") "Finished after the deadline" else "Deadline missed") + " — " + whenPc(due), color = Look.redText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (t.noPoint) Text("No badge point — the work was not completed within the deadline.", color = Look.soft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            t.answerable.forEach { u ->
                val c = t.cause(u)
                Spacer(Modifier.height(10.dp))
                if (c != null) {
                    Text(if (u == me) "Your reason" else Engine.store.name(u) + " — reason", color = Look.soft, fontSize = 12.sp)
                    Text(c.first, color = Look.ink, fontSize = 14.sp)
                    Text(whenPc(c.second), color = Look.soft, fontSize = 11.sp)
                } else if (u != me) Text("⏳ " + Engine.store.name(u) + " has not given a reason yet", color = Look.soft, fontSize = 13.sp)
            }
            if (t.owesCause(me)) {
                Spacer(Modifier.height(10.dp))
                Field(reason, { reason = it }, "Why was it not completed in time? (required)", Modifier.fillMaxWidth(), singleLine = false, minHeight = 80)
                Spacer(Modifier.height(8.dp))
                Btn("Send reason", enabled = reason.isNotBlank()) { val text = reason.trim(); reason = ""; bg { Engine.sync.taskCause(t.id, text) }; Toast.show("Reason sent") }
            }
            t.review?.let { r ->
                val a = r.optString("action")
                Spacer(Modifier.height(10.dp))
                Text((if (a == "rejected") "✗ " else "✓ ") + actionTitlePc(a), color = if (a == "rejected") Look.redText else Look.green, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                if (r.optString("note").isNotEmpty()) Text(r.optString("note"), color = Look.ink, fontSize = 14.sp)
                Text(Engine.store.name(r.optString("by")) + " · " + whenPc(SwiftDate.toMillis(r.optDouble("at", 0.0))), color = Look.soft, fontSize = 11.sp)
            }
            if (t.createdBy == me) {
                Spacer(Modifier.height(12.dp))
                if (!reviewing) {
                    Btn(if (t.review == null) "Review deadline" else "Review again") { reviewing = true }
                    if (t.awaitsReview) Text("Read the reasons, then extend the deadline or take action.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                } else {
                    CardTitle("Your action")
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf("extended" to "Extend the deadline", "accepted" to "Accept the reason", "rejected" to "Do not accept the reason").forEach { (k, label) ->
                            if (action == k) Btn(label) { } else SoftBtn(label) { action = k }
                            Spacer(Modifier.width(8.dp))
                        }
                    }
                    if (action == "extended") {
                        Spacer(Modifier.height(8.dp))
                        Field(newDay, { newDay = it }, "New deadline, e.g. 5/1/2027", Modifier.width(280.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Field(note, { note = it }, "Note to the team (optional)", Modifier.fillMaxWidth())
                    Text(if (action == "extended") "Finished within the new deadline, the task earns its badge point." else "The task stays marked as late and earns no badge point.",
                        color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.padding(top = 10.dp)) {
                        Btn("Save", color = Look.green) {
                            // The end of the chosen day, so "5/1/2027" means all of that day.
                            val d = if (action == "extended") parseDay(newDay)?.let { it + 18 * 3_600_000L } else null
                            if (action == "extended" && (d == null || d < System.currentTimeMillis())) { Toast.show("Enter a new deadline in the future"); return@Btn }
                            val a = action; val n = note
                            bg { Engine.sync.taskReview(t.id, a, n, d) }; reviewing = false; note = ""; Toast.show("Saved")
                        }
                        Spacer(Modifier.width(8.dp))
                        SoftBtn("Cancel") { reviewing = false }
                    }
                }
            }
        }
    }
}
