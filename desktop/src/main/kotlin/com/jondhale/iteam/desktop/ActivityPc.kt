package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import java.text.SimpleDateFormat
import java.util.Locale

// Activity on the PC (20 Dec 2026): every change line written into any chat — tasks done, hearings added, stock
// received, leave approved, photos added — newest first, by day. "For me" keeps the ones that name me or say "you".
// A click opens the chat where it happened. (The phones keep the same lines in each chat.)

/** The user guide PDF (same file as the phones), opened in the PC's PDF reader. */
fun openGuide() = bg {
    val f = java.io.File(Pc.dataDir, "iTeamGuide.pdf")
    val res = object {}.javaClass.getResourceAsStream("/guide/iTeamGuide.pdf") ?: throw Exception("The guide isn't in this build.")
    res.use { input -> f.outputStream().use { input.copyTo(it) } }
    java.awt.Desktop.getDesktop().open(f)
}

@Composable
fun ActivityTab(onBack: () -> Unit) {
    val tick by Engine.tick
    var forMe by remember { mutableStateOf(false) }
    var days by remember { mutableStateOf(7) }
    val me = Engine.store.me
    val first = Engine.store.myName.substringBefore(' ').trim()
    val items = remember(tick, days) {
        val since = System.currentTimeMillis() - days * 86_400_000L
        // One pass over all messages (not one per chat): fast on a PC with years of chats.
        synchronized(Engine.store) {
            val convs = Engine.store.convs
            Engine.store.msgs.filter { it.system && it.at >= since && it.text.isNotBlank() && !it.deleted }.sortedByDescending { it.at }.take(800)
                .mapNotNull { m -> convs[m.conv]?.copy()?.let { it to m.copy() } }
        }
    }
    fun mine(t: String) = Regex("\\byou\\b", RegexOption.IGNORE_CASE).containsMatchIn(t) || (first.length > 1 && t.contains(first, ignoreCase = true))
    val shown = if (forMe) items.filter { mine(it.second.text) } else items
    val dayFmt = remember { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp)) {
        SoftBtn("‹ Modules") { onBack() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Activity", Modifier.weight(1f))
            Choice(listOf(false to "Everything", true to "For me"), forMe) { forMe = it }
            Spacer(Modifier.width(10.dp))
            Choice(listOf(1 to "Today", 7 to "7 days", 30 to "30 days"), days) { days = it }
        }
        Text("Every change written in your chats — tasks, hearings, stock, leave, money, photos — newest first. Click one to open its chat.", color = Look.soft, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        if (shown.isEmpty()) Text(if (forMe) "Nothing for you in this period." else "No changes in this period.", color = Look.soft)
        var lastDay = ""
        shown.forEach { (c, m) ->
            val d = dayFmt.format(java.util.Date(m.at))
            if (d != lastDay) { lastDay = d; Text(d, Modifier.padding(top = 14.dp, bottom = 4.dp), color = Look.ink, fontWeight = FontWeight.Bold) }
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).androidxClick { Nav.openChat(c.id) }.padding(12.dp, 9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(m.text, color = Look.ink, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(chatTitle(c), color = Look.soft, fontSize = 11.sp, maxLines = 1)
                }
                Text(clock(m.at), color = Look.soft, fontSize = 11.sp)
            }
        }
        if (me.isEmpty()) Text("Sign in to see activity.", color = Look.soft)
    }
}
