package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The medal: tier colours with up to three rings. */
@Composable
fun BadgeMedal(level: TaskBadges.Level?, size: Int = 18) {
    Box(Modifier.size((size * 1.5).dp), contentAlignment = Alignment.Center) {
        if (level == null) {
            Box(Modifier.size(size.dp).border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Star, null, Modifier.size((size * 0.55).dp), tint = MaterialTheme.colorScheme.outline)
            }
        } else {
            val t = TaskBadges.tier(level.tier)
            for (i in 0 until level.rings) Box(Modifier.size((size * (1.0 + (i + 1) * 0.16)).dp).border((size * 0.06).dp, TaskBadges.ringColors[i], CircleShape))
            Box(Modifier.size(size.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(t.c1), Color(t.c2)))), contentAlignment = Alignment.Center) {
                Icon(if (level.tier == 0) Icons.Default.Star else Icons.Default.MilitaryTech, null, Modifier.size((size * 0.6).dp), tint = Color.White)
            }
        }
    }
}

/** Small badge next to a name. */
@Composable
fun NameMedal(counts: Map<String, Int>, user: String) {
    val l = TaskBadges.level(counts[user] ?: 0) ?: return
    BadgeMedal(l, 12)
}

/** My badge card: current level, next level and progress. */
@Composable
fun MyBadgeCard(store: Store, openRewards: (() -> Unit)? = null) {
    // People who joined with my reference code count like completed tasks.
    val done = TaskBadges.completed(store, store.me) + Rewards.referrals
    val cur = TaskBadges.level(done); val nxt = TaskBadges.next(done)
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            BadgeMedal(cur, 34)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(cur?.let { TaskBadges.tier(it.tier).name } ?: "No badge yet", style = MaterialTheme.typography.titleMedium)
                    if (openRewards != null) { Spacer(Modifier.width(8.dp)); RewardPill(openRewards) }
                }
                Text("$done tasks done" + (nxt?.let { " · ${it.threshold - done} to next level" } ?: ""), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                nxt?.let { n ->
                    val from = cur?.threshold ?: 0
                    LinearProgressIndicator({ ((done - from).toFloat() / (n.threshold - from).coerceAtLeast(1)).coerceIn(0f, 1f) },
                        Modifier.fillMaxWidth().padding(top = 6.dp).height(6.dp).clip(CircleShape))
                }
                cur?.let { Text(TaskBadges.tier(it.tier).motto, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
    }
}

@Composable
fun ModuleBadgesCard(store: Store) {
    val rows = remember { ModuleBadges.rows(store) }
    if (rows.isEmpty()) return
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(14.dp)) {
            Text(tr("Module badges"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            rows.forEach { r ->
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BadgeMedal(TaskBadges.level(r.count), 24); Spacer(Modifier.width(10.dp))
                    Text(r.title, Modifier.weight(1f)); Text("${r.count} " + tr("done"), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
