package com.jondhale.iteam

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * First-install welcome (same as the iPhone's WelcomeTour):
 * "Business / job" → what do you do → the matching modules explained; "Personal chat" → the fun chat features.
 * Both end on the premium chat themes.
 */
object Welcome {
    class Card(val emoji: String, val title: String, val text: String, val bullets: List<String> = emptyList(), val colors: List<Long> = listOf(0xFF28BEE6, 0xFF3A5BD9))
    class Job(val id: String, val title: String, val emoji: String, val modules: List<String>, val cards: List<Card>)

    private fun m(e: String, t: String, x: String, b: List<String>, c: List<Long>) = Card(e, t, x, b, c)
    private val legal = m("⚖️", "Legal", "Your matters, hearings, clients and case papers in one place.",
        listOf("Next dates and today's hearings", "Case documents filed in folders", "Share the case status with the client"), listOf(0xFF6C3EF4, 0xFF3A5BD9))
    private val tuition = m("🎓", "Tuition & Classes", "Students, batches, attendance and fees.", listOf("Fee reminders", "Parents see their child's records"), listOf(0xFF2EA06E, 0xFF1E7A55))
    private val gym = m("💪", "Gym & Training", "Clients, sessions, plans and payments.", listOf("Workout plans for each client", "Progress photos"), listOf(0xFFFF6B6B, 0xFFD63031))
    private val clinic = m("🩺", "Clinic Desk", "Patients, visits, prescriptions and fees.", listOf("Prescriptions as PDF", "Patients get their own records"), listOf(0xFF28BEE6, 0xFF0984E3))
    private val khata = m("🧾", "Shop & Khata", "Customer credit (udhaar), payments and balances.", listOf("Who owes what, at a glance", "Payment reminders"), listOf(0xFFF2994A, 0xFFE17055))
    private val rent = m("🏠", "Property & Rent", "Tenants, rent, deposits and dues.", listOf("Rent reminders", "Receipts as PDF"), listOf(0xFF00B894, 0xFF00897B))
    private val build = m("🏗️", "Builder", "Projects, units, sales, stock and site work.", listOf("Stock in and out with entries", "Reports with your company logo"), listOf(0xFFF2C94C, 0xFFF2994A))
    private val att = m("🕘", "Attendance", "Your company, team, check-in and pay days.", listOf("Free for life", "Monthly reports as PDF"), listOf(0xFF2EA06E, 0xFF1E7A55))
    private val fin = m("💰", "Finance", "Income and expenses — personal or per company.", listOf("Free for life", "Receipts and payment vouchers as PDF"), listOf(0xFF56CCF2, 0xFF2F80ED))
    private val crm = m("🤝", "CRM", "Leads, follow-ups and deals for your company.", listOf("Follow-up reminders", "Leads shared with your sales group"), listOf(0xFF8E54E9, 0xFF4776E6))
    private val society = m("🏢", "Society", "Flats, maintenance, gate and visitors.", listOf("Maintenance dues", "Visitor approvals to the flat owner"), listOf(0xFF6C5CE7, 0xFF4834D4))
    private val vendors = m("📦", "Purchase & Vendors", "Vendors, purchase requests and orders.", listOf("Approvals before buying", "Every entry in the PDF"), listOf(0xFFF2994A, 0xFFE17055))

    val jobs = listOf(
        Job("advocate", "Advocate / legal", "⚖️", listOf("legal"), listOf(legal)),
        Job("teacher", "Teacher / tutor", "🎓", listOf("tuition"), listOf(tuition)),
        Job("trainer", "Gym / fitness trainer", "💪", listOf("gym"), listOf(gym)),
        Job("doctor", "Doctor / clinic", "🩺", listOf("clinic"), listOf(clinic)),
        Job("shop", "Shop owner / trader", "🧾", listOf("khata", "finance"), listOf(khata, fin)),
        Job("landlord", "Landlord / property", "🏠", listOf("rent"), listOf(rent)),
        Job("business", "Business owner / employer", "💼", listOf("attendance", "finance"), listOf(att, fin)),
        Job("builder", "Builder / construction", "🏗️", listOf("build"), listOf(build)),
        Job("hr", "HR / office admin", "🧑‍💼", listOf("attendance"), listOf(att)),
        Job("purchase", "Purchase / vendors", "📦", listOf("procurement", "vendors"), listOf(vendors)),
        Job("sales", "Sales / leads", "🤝", listOf("crm"), listOf(crm)),
        Job("marketing", "Marketing / promotions", "📣", listOf("marketing"), listOf(m("📣", "Marketing", "Campaigns and offers, leads and follow-ups, a social media planner, and what you spent vs what came back.",
            listOf("Leads with follow-up reminders", "Plan posts: idea → design → posted", "Spend vs results per campaign"), listOf(0xFFFF512F, 0xFFDD2476)))),
        Job("society", "Society / apartment", "🏢", listOf("society"), listOf(society)),
        Job("pets", "Pet parent / vet", "🐾", listOf("petcare"), emptyList()),
        Job("family", "Family / personal use", "🏡", emptyList(), emptyList()),
        Job("student", "Student", "📚", emptyList(), emptyList()),
    ).filter { it.id != "doctor" || !PlayCut.medical }

    val businessBasics = listOf(
        Card("✅", "Turn talk into work", "Long-press any message → Create Business Task. Assign people, set deadlines and follow up — open tasks show at the top of the chat.",
            listOf("Approvals, meetings and polls from the + in any chat", "Every change is written into the chat, so nobody misses it")),
        Card("🏢", "Your company, once", "Create your company one time — Attendance, Finance, Stock, Tasks and every other module use the same company and team.",
            listOf("Attendance and Finance are free for life", "Every PDF report carries your company logo"), listOf(0xFF2EA06E, 0xFF1E7A55)),
        Card("🛍️", "The Module Store", "Settings → Module Store lists every module. Professional modules are free for your first year — no card needed.",
            listOf("Add or remove modules any time — your data stays", "Pin your two favourites to the bottom bar"), listOf(0xFF8E54E9, 0xFF4776E6)),
    )

    val personal = listOf(
        Card("💬", "Private chats", "End-to-end encrypted chats and groups with voice notes, photos, view-once media and FaceTime calls.",
            listOf("Only the people in the chat can read it", "Tap + in any chat for polls, events and games")),
        Card("✨", "✨ Magic moments", "Write a message now and let it arrive later — a birthday wish at midnight, a reminder in the morning.", colors = listOf(0xFFF2C94C, 0xFFF2994A)),
        Card("🍃", "Relax", "Tap Relax in a chat for a calm 15-minute pause together — no pings, just breathe.", colors = listOf(0xFF5DCAA5, 0xFF2E9C7E)),
        Card("🎮", "Games: X and O, Fluffy Fight", "Play X and O or Fluffy Fight right inside your chats — turn by turn, with friends and family.", colors = listOf(0xFFBB6BD9, 0xFF6C3EF4)),
        Card("🚪", "Rooms", "Rooms are open spaces for a topic — a trip, a hobby, a family plan — that people can drop into.", colors = listOf(0xFF56CCF2, 0xFF2F80ED)),
        Card("🌀", "Minis and Views", "Share short moments with Minis, and post your news and achievements on Views for the people you choose.", colors = listOf(0xFFFD79A8, 0xFFE84393)),
        Card("❤️", if (PlayCut.medical) "Gym & Training" else "Gym & health", (if (PlayCut.medical) "" else "iLife Care keeps medicines, doctor visits and family health in one place. ") + "Gym & Training tracks workouts, your trainer and progress photos.", colors = listOf(0xFFFF6B6B, 0xFFD63031)),
    )

    val showcase = listOf("marble", "jetsunset", "champagne", "yacht", "ruby", "goldbars", "marinedrive", "moonlake")
}

private fun grad(c: List<Long>) = Brush.linearGradient(c.map { Color(it) })

@Composable
fun WelcomeIntro(store: Store, onDone: () -> Unit) {
    // A36: first, where the person is based (sets the currency), unless chosen already.
    var page by remember { mutableStateOf(if (store.pref("app.currency").isEmpty()) "region" else "kind") }
    var mode by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var step by remember { mutableIntStateOf(0) }
    val cards = if (mode == "personal") Welcome.personal
        else Welcome.jobs.filter { it.id in picked }.flatMap { it.cards }.distinctBy { it.title } + Welcome.businessBasics
    fun finish() { store.setPref("onboard.mode", mode.ifEmpty { "skipped" }); onDone() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp).systemBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth()) { Spacer(Modifier.weight(1f)); TextButton({ finish() }) { Text(tr("Skip")) } }
        when (page) {
            "region" -> Box(Modifier.weight(1f)) { CurrencyPicker(store) { page = "kind" } }
            "kind" -> {
                Spacer(Modifier.weight(1f))
                Text(tr("How will you use iTeam?"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(tr("We'll set up the app for you. You can use both — this only decides what we show first."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                KindCard("💼", "Business / job", "Tasks, attendance, finance, stock, clients and more for your work.", listOf(0xFF28BEE6, 0xFF3A5BD9)) {
                    mode = "business"; step = 0; page = "job"
                }
                KindCard("💗", "Personal chat", "Private chats with family and friends, games, magic moments and health.", listOf(0xFFFD79A8, 0xFFE84393)) {
                    mode = "personal"; step = 0; page = "cards"
                }
                Spacer(Modifier.weight(1f))
            }
            "job" -> {
                Text(tr("What do you do?"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(tr("We'll add the tools for your work. Pick any that fit — you can change this later in the Module Store."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Welcome.jobs.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { j ->
                                val sel = j.id in picked
                                Card(onClick = { picked = if (sel) picked - j.id else picked + j.id }, shape = RoundedCornerShape(16.dp),
                                    border = if (sel) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                                    modifier = Modifier.weight(1f).heightIn(min = 84.dp)) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(j.emoji, style = MaterialTheme.typography.headlineSmall)
                                        Text(tr(j.title), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Button(onClick = {
                    val add = Welcome.jobs.filter { it.id in picked }.flatMap { it.modules }
                    if (add.isNotEmpty()) store.setPref("modules", (store.prefList("modules", emptyList()) + add).distinct())
                    step = 0; page = "cards"
                }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text(tr("Continue")) }
                TextButton({ page = "kind" }, Modifier.fillMaxWidth()) { Text(tr("Back")) }
            }
            "cards" -> {
                val i = step.coerceIn(0, cards.size - 1)
                val c = cards[i]
                Spacer(Modifier.weight(1f))
                Box(Modifier.align(Alignment.CenterHorizontally).size(96.dp).clip(RoundedCornerShape(26.dp)).background(grad(c.colors)), contentAlignment = Alignment.Center) {
                    Text(c.emoji, style = MaterialTheme.typography.displaySmall)
                }
                Text(tr(c.title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Text(tr(c.text), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (c.bullets.isNotEmpty()) Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { c.bullets.forEach { Text("✓  " + tr(it)) } }
                }
                Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cards.indices.forEach { j -> Box(Modifier.size(8.dp).clip(CircleShape).background(if (j == i) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.3f))) }
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { if (step < cards.size - 1) step++ else page = "themes" },
                    modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text(tr("Next")) }
                TextButton({ if (step > 0) step-- else page = if (mode == "business") "job" else "kind" }, Modifier.fillMaxWidth()) { Text(tr("Back")) }
            }
            else -> {
                Text(tr("Make your chats beautiful"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(tr("Premium chat themes — buy once, yours forever on all your devices. Everyone sees your theme on your chat card."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Welcome.showcase.mapNotNull { s -> PaidThemes.all.firstOrNull { it.slug == s } }.forEach { th ->
                        val lux = th.tier?.luxury == true
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ThemeScene(th, Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(18.dp))
                                .then(if (lux) Modifier.border(2.dp, Color(0xFFC99A3E), RoundedCornerShape(18.dp)) else Modifier))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(th.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                th.tier?.let { t -> Text("${tr(t.title)} · ${t.price}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall,
                                    color = if (t.luxury) Color(0xFFC99A3E) else Color(0xFF2EA06E)) }
                            }
                        }
                    }
                    if (!PaidThemes.selling) Text(tr("On Android, buying themes is coming soon. Find them any time in Settings → Rewards and themes."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { finish() }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text(tr("Continue")) }
            }
        }
    }
}

@Composable
private fun KindCard(emoji: String, title: String, text: String, colors: List<Long>, onClick: () -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(grad(colors)), contentAlignment = Alignment.Center) {
                Text(emoji, style = MaterialTheme.typography.headlineSmall)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(tr(title), fontWeight = FontWeight.Bold)
                Text(tr(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineSmall)
        }
    }
}
