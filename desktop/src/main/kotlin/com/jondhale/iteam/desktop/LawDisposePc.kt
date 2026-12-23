package com.jondhale.iteam.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.LawDispose
import com.jondhale.iteam.Rec
import com.jondhale.iteam.extra
import com.jondhale.iteam.lawDispose
import com.jondhale.iteam.lawReopen

/** Law on the PC: "Matter disposed of" closes the matter; a closed matter shows how it ended and can be reopened (24 Dec 2026). */
@Composable
fun LawDisposePc(m: Rec, hearings: List<Rec>, canClose: Boolean) {
    if (m.deleted) return
    var closing by remember(m.id) { mutableStateOf(false) }
    var day by remember(m.id) { mutableStateOf("") }
    var how by remember(m.id) { mutableStateOf(LawDispose.results[0]) }
    var note by remember(m.id) { mutableStateOf("") }
    Spacer(Modifier.height(10.dp))
    if (m.status == "Disposed") {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("✓ Matter disposed of — closed", color = Look.greenText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                LawDispose.line(m).let { if (it.isNotEmpty()) Text(it, color = Look.ink, fontSize = 14.sp) }
                m.extra(LawDispose.NOTE).let { if (it.isNotEmpty()) Text(it, color = Look.ink, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
                Text("A closed matter is off the next-date board and the cause list. Its hearings, papers and fees stay as they are.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                if (canClose) { Spacer(Modifier.height(8.dp)); SoftBtn("Reopen the matter (restored, remanded, taken up again)") { bg { Engine.sync.lawReopen(m) }; Toast.show("Matter reopened") } }
            }
        }
    } else if (canClose) {
        if (!closing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { SoftBtn("✓ Matter disposed of — close the matter") { closing = true } }
        else GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                CardTitle("Matter disposed of")
                Spacer(Modifier.height(8.dp))
                Field(day, { day = it }, "Disposed on, e.g. 24/12/2026 (empty = today)", Modifier.width(340.dp))
                Spacer(Modifier.height(8.dp))
                Text("How it ended", color = Look.soft, fontSize = 12.sp)
                LawDispose.results.chunked(5).forEach { row ->
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        row.forEach { r -> if (how == r) Btn(r) { } else SoftBtn(r) { how = r }; Spacer(Modifier.width(6.dp)) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Field(note, { note = it }, "Note — the order in short (optional)", Modifier.fillMaxWidth(), singleLine = false, minHeight = 70)
                Text("The matter is closed for everyone on the case. Dates still ahead are marked as not needed. You can reopen it later.", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.padding(top = 10.dp)) {
                    Btn("Close matter", color = Look.green) {
                        val on = if (day.isBlank()) System.currentTimeMillis() else parseDay(day)
                        if (on == null || on > System.currentTimeMillis() + 86_400_000L) { Toast.show("Enter the date of disposal (today or earlier)"); return@Btn }
                        val h = how; val n = note
                        bg { Engine.sync.lawDispose(m, hearings, on, h, n) }; closing = false; Toast.show("Matter closed")
                    }
                    Spacer(Modifier.width(8.dp)); SoftBtn("Cancel") { closing = false }
                }
            }
        }
    }
}
