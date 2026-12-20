package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*

// Task badges, module badges, the people leaderboard and a group's task ranks on the PC (20 Dec 2026), from the
// phones' shared rules (BadgesCore.kt): 3 tasks, then every 10 / 100 / 1,000 up to 1 lakh, with the same tier names.

@Composable
fun PcMedal(level: TaskBadges.Level?, size: Int = 18) {
    Box(Modifier.size((size * 1.5).dp), contentAlignment = Alignment.Center) {
        if (level == null) Box(Modifier.size(size.dp).border(1.5.dp, Look.soft, CircleShape), contentAlignment = Alignment.Center) { Text("☆", color = Look.soft, fontSize = (size * 0.55).sp) }
        else {
            val t = TaskBadges.tier(level.tier)
            for (i in 0 until level.rings) Box(Modifier.size((size * (1.0 + (i + 1) * 0.16)).dp).border((size * 0.06).dp, TaskBadges.ringColors[i], CircleShape))
            Box(Modifier.size(size.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(t.c1), Color(t.c2)))), contentAlignment = Alignment.Center) {
                Text(if (level.tier == 0) "★" else "🎖", color = Color.White, fontSize = (size * 0.5).sp) }
        }
    }
}

@Composable
fun BadgesSheet(onClose: () -> Unit) {
    val tick by Engine.tick
    val store = Engine.store
    val counts = remember(tick) { TaskBadges.counts(store) }
    val done = counts[store.me] ?: 0
    val cur = TaskBadges.level(done); val nxt = TaskBadges.next(done)
    val modules = remember(tick) { runCatching { ModuleBadges.rows(store) }.getOrDefault(emptyList()) }
    val people = remember(tick) { counts.filter { it.value > 0 }.toList().sortedByDescending { it.second }.take(30) }
    Sheet("Badges and leaderboard", onClose, 720) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Look.t.card).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            PcMedal(cur, 44); Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(cur?.let { TaskBadges.tier(it.tier).name } ?: "No badge yet", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("$done tasks done" + (nxt?.let { " · ${it.threshold - done} to the next level" } ?: ""), color = Look.soft, fontSize = 13.sp)
                nxt?.let { n -> val from = cur?.threshold ?: 0
                    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(Look.accTint)) {
                        Box(Modifier.fillMaxWidth(((done - from).toFloat() / (n.threshold - from).coerceAtLeast(1)).coerceIn(0f, 1f)).fillMaxHeight().background(Look.acc)) } }
                cur?.let { Text(TaskBadges.tier(it.tier).motto, color = Look.accText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
            }
        }
        if (modules.isNotEmpty()) {
            Spacer(Modifier.height(16.dp)); Text("Module badges", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            modules.forEach { r -> Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                PcMedal(TaskBadges.level(r.count), 22); Spacer(Modifier.width(10.dp))
                Text(r.title, Modifier.weight(1f), color = Look.ink, fontSize = 14.sp); Text("${r.count} done", color = Look.soft, fontSize = 12.sp) } }
        }
        Spacer(Modifier.height(16.dp)); Text("Leaderboard — tasks done (people in your chats)", color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text("A roster duty done counts like a task. Only what this PC has received is counted.", color = Look.soft, fontSize = 12.sp)
        if (people.isEmpty()) Text("No finished tasks yet.", color = Look.soft, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        people.forEachIndexed { i, (u, n) ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(if (u == store.me) Look.accTint else Color.Transparent).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (i < 3) listOf("🥇", "🥈", "🥉")[i] else "#${i + 1}", Modifier.width(40.dp), fontSize = 16.sp, color = Look.ink)
                PcMedal(TaskBadges.level(n), 18); Spacer(Modifier.width(8.dp))
                Text(if (u == store.me) (store.myName.ifBlank { "Me" } + " (you)") else store.name(u), Modifier.weight(1f), color = Look.ink, fontSize = 14.sp)
                Text("$n done", color = Look.soft, fontSize = 13.sp)
            }
        }
    }
}

/** In Group info: the group's badge (tasks done together) and its members' task ranks, as on the iPhone. */
@Composable
fun GroupRanks(convID: String) {
    val tick by Engine.tick
    val store = Engine.store
    val ranks = remember(tick, convID) {
        val m = mutableMapOf<String, Int>()
        for (t in store.taskList()) {
            if (t.conv != convID || t.status != "done") continue
            val who = t.doneBy.keys.toMutableSet(); t.p.optString("completedBy").takeIf { it.isNotEmpty() }?.let { who += it }
            who.forEach { m[it] = (m[it] ?: 0) + 1 }
        }
        m.toList().sortedByDescending { it.second }
    }
    val total = remember(tick, convID) { store.taskList().count { it.conv == convID && it.status == "done" } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PcMedal(TaskBadges.level(total), 26); Spacer(Modifier.width(10.dp))
        Column { Text("Group badge: " + (TaskBadges.level(total)?.let { TaskBadges.tier(it.tier).name } ?: "none yet"), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("$total tasks completed together", color = Look.soft, fontSize = 12.sp) }
    }
    if (ranks.isEmpty()) Text("No finished tasks in this group yet.", color = Look.soft, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    ranks.take(20).forEachIndexed { i, (u, n) ->
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("#${i + 1}", Modifier.width(36.dp), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            PcMedal(TaskBadges.level(n), 16); Spacer(Modifier.width(8.dp))
            Text(if (u == store.me) "You" else store.name(u), Modifier.weight(1f), color = Look.ink, fontSize = 14.sp)
            Text("$n done", color = Look.soft, fontSize = 12.sp)
        }
    }
}
