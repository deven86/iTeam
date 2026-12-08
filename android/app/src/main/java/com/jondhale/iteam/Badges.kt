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

/** Task badges — the same levels and names as the iPhone (3 tasks, then every 10 / 100 / 1,000 up to 1 lakh). */
object TaskBadges {
    data class Tier(val name: String, val c1: Long, val c2: Long, val motto: String)
    data class Level(val id: Int, val threshold: Int, val tier: Int, val rings: Int)
    val tiers = listOf(
        Tier("Simple", 0xFF9AA5B1, 0xFFCBD2D9, "Good start — keep going!"),
        Tier("Metal", 0xFF5D6D7E, 0xFFAEB6BF, "Solid and steady."),
        Tier("Bronze", 0xFF8C5A2B, 0xFFCD7F32, "You get things done."),
        Tier("Silver", 0xFF8E9EAB, 0xFFEEF2F3, "Reliable every week."),
        Tier("Gold", 0xFFB8860B, 0xFFFFD700, "A real finisher."),
        Tier("Platinum", 0xFF8E9EAB, 0xFFE5E4E2, "Top performer."),
        Tier("Diamond", 0xFF56CCF2, 0xFFB9F2FF, "Brilliant consistency."),
        Tier("Ruby", 0xFF9B111E, 0xFFE0115F, "Unstoppable."),
        Tier("Sapphire", 0xFF0F52BA, 0xFF4F86F7, "Deep focus."),
        Tier("Emerald", 0xFF046307, 0xFF50C878, "Growth every day."),
        Tier("Topaz", 0xFFD4A017, 0xFFFFC87C, "Bright and steady."),
        Tier("Amethyst", 0xFF5B2C83, 0xFF9966CC, "Calm and strong."),
        Tier("Opal", 0xFFA8C3BC, 0xFFE8F0F2, "Many talents."),
        Tier("Pearl", 0xFFD6D0C4, 0xFFFDEEF4, "Polished work."),
        Tier("Jade", 0xFF00A86B, 0xFF7CD8A4, "Balanced and wise."),
        Tier("Onyx", 0xFF1C1C1C, 0xFF555555, "Unshakable."),
        Tier("Garnet", 0xFF733635, 0xFFB22222, "Passion in action."),
        Tier("Obsidian", 0xFF0B1215, 0xFF3D3D3D, "Sharp and focused."),
        Tier("Cobalt", 0xFF0047AB, 0xFF4682B4, "Cool under pressure."),
        Tier("Titanium", 0xFF434B4D, 0xFF878681, "Strong as steel."),
        Tier("Achiever", 0xFFF2994A, 0xFFF2C94C, "You set the pace."),
        Tier("Pathfinder", 0xFF11998E, 0xFF38EF7D, "Showing the way."),
        Tier("Trailblazer", 0xFFFF512F, 0xFFF09819, "Opening new roads."),
        Tier("Pioneer", 0xFF4776E6, 0xFF8E54E9, "First to go further."),
        Tier("Navigator", 0xFF0F2027, 0xFF2C5364, "Always on course."),
        Tier("Strategist", 0xFF373B44, 0xFF4286F4, "Thinks ahead."),
        Tier("Captain", 0xFF1D2B64, 0xFFF8CDDA, "Leads the crew."),
        Tier("Commander", 0xFF232526, 0xFF414345, "Calls the shots."),
        Tier("Champion", 0xFFF7971E, 0xFFFFD200, "Leading by example."),
        Tier("Vanguard", 0xFF8E2DE2, 0xFF4A00E0, "Always in front."),
        Tier("Master", 0xFF6C3EF4, 0xFFB794F6, "Mastery of work."),
        Tier("Grandmaster", 0xFF4A00E0, 0xFF8E2DE2, "Few reach here."),
        Tier("Virtuoso", 0xFFC33764, 0xFF1D2671, "Skill beyond measure."),
        Tier("Maestro", 0xFFDA4453, 0xFF89216B, "Conducts the team."),
        Tier("Sage", 0xFF3CA55C, 0xFFB5AC49, "Wisdom in work."),
        Tier("Mentor", 0xFF2193B0, 0xFF6DD5ED, "Lifts others up."),
        Tier("Guardian", 0xFF134E5E, 0xFF71B280, "Protects the team."),
        Tier("Sentinel", 0xFF485563, 0xFF29323C, "Never misses a beat."),
        Tier("Paladin", 0xFFE6DADA, 0xFF274046, "Noble effort."),
        Tier("Knight", 0xFF3A6073, 0xFF16222A, "Honour in every task."),
        Tier("Hero", 0xFFEB5757, 0xFFF2994A, "Your team counts on you."),
        Tier("Superstar", 0xFFFFD200, 0xFFF7971E, "Everyone notices."),
        Tier("Icon", 0xFF11998E, 0xFF38EF7D, "An inspiration."),
        Tier("Legend", 0xFFC31432, 0xFF240B36, "People talk about you."),
        Tier("Myth", 0xFF0F2027, 0xFF2C5364, "Beyond the ordinary."),
        Tier("Titan", 0xFF232526, 0xFF414345, "Giant of getting it done."),
        Tier("Colossus", 0xFF5D4157, 0xFFA8CABA, "Larger than life."),
        Tier("Phoenix", 0xFFF12711, 0xFFF5AF19, "Rises every time."),
        Tier("Dragon", 0xFF870000, 0xFF190A05, "Fierce and fearless."),
        Tier("Griffin", 0xFFC79081, 0xFFDFA579, "Power and grace."),
        Tier("Comet", 0xFF00C6FF, 0xFF0072FF, "Blazing fast."),
        Tier("Meteor", 0xFFFF7E5F, 0xFFFEB47B, "Impact everywhere."),
        Tier("Nova", 0xFFFC466B, 0xFF3F5EFB, "Shining bright."),
        Tier("Supernova", 0xFFF953C6, 0xFFB91D73, "An explosion of work."),
        Tier("Pulsar", 0xFF654EA3, 0xFFEAAFC8, "Steady signal."),
        Tier("Quasar", 0xFF1A2980, 0xFF26D0CE, "Brightest in the sky."),
        Tier("Nebula", 0xFF8360C3, 0xFF2EBF91, "Where stars are born."),
        Tier("Galaxy", 0xFF41295A, 0xFF2F0743, "Out of this world."),
        Tier("Cosmos", 0xFF000046, 0xFF1CB5E0, "Limitless."),
        Tier("Universe", 0xFF0F0C29, 0xFF302B63, "Everything, everywhere."),
        Tier("Sunrise", 0xFFFF512F, 0xFFDD2476, "A new day of wins."),
        Tier("Summit", 0xFF3E5151, 0xFFDECBA4, "Top of the mountain."),
        Tier("Everest", 0xFF83A4D4, 0xFFB6FBFF, "Highest peak."),
        Tier("Horizon", 0xFFFF5F6D, 0xFFFFC371, "Always further."),
        Tier("Zenith", 0xFFDA22FF, 0xFF9733EE, "At the very top."),
        Tier("Apex", 0xFF1F4037, 0xFF99F2C8, "Nothing above."),
        Tier("Pinnacle", 0xFFFDC830, 0xFFF37335, "Peak performance."),
        Tier("Crown", 0xFFF2C94C, 0xFFF2994A, "Royal effort."),
        Tier("Emperor", 0xFF3C1053, 0xFFAD5389, "Rules the board."),
        Tier("Monarch", 0xFF0B486B, 0xFFF56217, "A reign of results."),
        Tier("Immortal", 0xFF8E0E00, 0xFF1F1C18, "Your work lives on."),
        Tier("Eternal", 0xFF4B79A1, 0xFF283E51, "Forever remembered."),
        Tier("Infinite", 0xFF000000, 0xFF434343, "No limit."),
        Tier("Celestial", 0xFFC33764, 0xFF1D2671, "Heavenly work."),
        Tier("Divine", 0xFFFFAFBD, 0xFFFFC3A0, "Pure excellence."),
        Tier("Radiant", 0xFFF7FF00, 0xFFDB36A4, "Lighting the way."),
        Tier("Luminary", 0xFFFCEABB, 0xFFF8B500, "Guiding light."),
        Tier("Paragon", 0xFF00B4DB, 0xFF0083B0, "The perfect example."),
        Tier("Lakh Legend", 0xFFFFD700, 0xFFB8860B, "One lakh tasks. Historic.")
    )
    fun tier(i: Int) = tiers[i.coerceIn(0, tiers.size - 1)]
    val ringColors = listOf(Color(0xFFCD7F32), Color(0xFFC0C0C0), Color(0xFFFFD700))
    val levels: List<Level> by lazy {
        val out = mutableListOf(Level(0, 3, 0, 0)); var step = 0
        fun add(t: Int) { out += Level(out.size, t, step / 3, step % 3 + 1); step++ }
        for (t in 10..500 step 10) add(t)
        for (t in 600..10_000 step 100) add(t)
        for (t in 11_000..100_000 step 1_000) add(t)
        out
    }
    fun level(done: Int): Level? = levels.lastOrNull { it.threshold <= done }
    fun next(done: Int): Level? = levels.firstOrNull { it.threshold > done }
    /** Tasks a person has completed (or finished their part of). */
    fun completed(store: Store, user: String): Int = store.taskList().count { t ->
        t.status == "done" && (t.p.optString("completedBy") == user || t.doneBy.containsKey(user))
    } + rosterDone(store).count { it == user }
    /** Roster duties finished, one entry per duty (the person's user id) — each counts like a task, same as the iPhone. */
    private fun rosterDone(store: Store): List<String> = store.attList().filter { it.s("kind") == "roster" && !it.deleted && it.status == "done" }
        .map { it.d.optString("userID") }.filter { it.isNotEmpty() }
    /** Everyone's counts at once (one pass over tasks). */
    fun counts(store: Store): Map<String, Int> {
        val m = mutableMapOf<String, Int>()
        for (t in store.taskList()) {
            if (t.status != "done") continue
            val who = t.doneBy.keys.toMutableSet(); t.p.optString("completedBy").takeIf { it.isNotEmpty() }?.let { who += it }
            who.forEach { m[it] = (m[it] ?: 0) + 1 }
        }
        rosterDone(store).forEach { m[it] = (m[it] ?: 0) + 1 }
        return m
    }
}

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

/** Module badges (same rule as iPhone): records I own whose status reached "done" in a module — hearings held, classes taken,
 *  visits closed — not money entries, not backdated (date no more than 2 days before it was entered). */
object ModuleBadges {
    data class Row(val module: String, val title: String, val count: Int)
    fun rows(store: Store): List<Row> {
        val recs = store.bizList().filter { !it.deleted && it.owner == store.me }
        return BizSpecs.all.mapNotNull { spec ->
            val kinds = spec.children.filter { it.sign == 0 && it.doneStatuses.isNotEmpty() }.associateBy { it.id }
            if (kinds.isEmpty()) return@mapNotNull null
            val n = recs.count { r -> r.module == spec.module && kinds[r.kind]?.doneStatuses?.contains(r.status) == true &&
                (r.date ?: r.created) >= r.created - 2 * 86_400_000L }
            if (n == 0) null else Row(spec.module, spec.title, n)
        } + listOfNotNull(
            store.miscList("gymsess").count { !it.deleted && (it.by == store.me || it.s("by") == store.me) }.takeIf { it > 0 }?.let { Row("gym", "Gym — sessions taken", it) },
            store.miscList("crml").count { !it.deleted && (it.owner == store.me || it.s("ownerID") == store.me) && it.s("stage") == "won" }.takeIf { it > 0 }?.let { Row("crm", "CRM — deals won", it) },
            store.attList().filter { it.ak == "entry" && !it.deleted && (it.by == store.me || it.s("by") == store.me) }.map { it.s("day") }.toSet().size.takeIf { it > 0 }?.let { Row("attendance", "Attendance — days present", it) },
        ).sortedByDescending { it.count }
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
