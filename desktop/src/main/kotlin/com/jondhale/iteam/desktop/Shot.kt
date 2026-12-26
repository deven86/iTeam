package com.jondhale.iteam.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Pictures of the PC screens with sample data, made on GitHub (no Windows needed) so the look can be checked before an
 * installer goes out: gradle shots (pictures in build/shots). Never runs in the installed app.
 */
fun main(args: Array<String>) {
    // The pictures are of a working afternoon wherever the machine is: its clock is moved to about half past one.
    val off = 13 - java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).get(java.util.Calendar.HOUR_OF_DAY)
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("GMT" + (if (off < 0) "-" else "+") + kotlin.math.abs(off)))
    val out = File(args.firstOrNull() ?: "build/shots").apply { mkdirs() }
    val tmp = kotlin.io.path.createTempDirectory("iteam-shot").toFile()
    Pc.chooseDataDir(tmp)
    seed()
    Toast.text.value = ""
    // Loom: the owner has it. Moving pictures, taken a few seconds in, day and night.
    com.jondhale.iteam.Chairman.id = "me"; LoomPass.check()
    // A stuck picture says where it is stuck.
    val painterThread = Thread.currentThread(); val alive = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis()); shotAlive = { alive.set(System.currentTimeMillis()) }
    Thread { while (true) { Thread.sleep(5000); if (System.currentTimeMillis() - alive.get() > 60_000) { println("STUCK"); Thread.getAllStackTraces().forEach { (t, st) -> if (st.any { "jondhale" in it.className }) println("  at THREAD ${t.name} ${t.state}\n" + st.take(30).joinToString("\n") { "  at $it" }) }; Runtime.getRuntime().halt(3) } } }.apply { isDaemon = true; start() }
    for ((n, th) in listOf("day" to "loom", "night" to "loomnight")) {
        shot(out, "70-loom-today-$n", "today", Triple(th, "blue", "aurora"), moving = true) {}
        shot(out, "71-loom-chats-$n", "chats", Triple(th, "blue", "aurora"), moving = true) {}
        shot(out, "72-loom-tasks-$n", "tasks", Triple(th, "blue", "aurora"), moving = true) {}
        shot(out, "73-loom-settings-$n", "settings", Triple(th, "blue", "aurora"), moving = true) { ShotStart.sub = "look" }
        ShotStart.sub = null
        shot(out, "74-loom-finance-$n", "finance", Triple(th, "blue", "aurora"), moving = true) {}
        shot(out, "75-loom-law-$n", "law", Triple(th, "blue", "aurora"), moving = true) {}
        shot(out, "76-loom-modules-$n", "modules", Triple(th, "blue", "aurora"), moving = true) {}
        shot(out, "77-loom-attendance-$n", "attendance", Triple(th, "blue", "aurora"), moving = true) {}
    }
    shot(out, "78-loom-task-open", "tasks", Triple("loom", "blue", "aurora"), moving = true) { ShotStart.task = "t2" }
    ShotStart.task = null
    for (tab in listOf("today", "chats", "tasks", "settings")) shot(out, "82-loom-long-$tab", tab, Triple("loom", "blue", "aurora"), moving = true, frames = 160) { ShotStart.sub = if (tab == "settings") "look" else null }
    ShotStart.sub = null
    for (id in listOf("living", "shape", "calm")) for (nt in listOf("", "night")) {
        val th = Triple(id + nt, "blue", "aurora"); val k = id + (if (nt.isEmpty()) "-day" else "-night")
        shot(out, "90-$k-today", "today", th, moving = true) {}
        shot(out, "91-$k-chats", "chats", th, moving = true) {}
        shot(out, "92-$k-tasks", "tasks", th, moving = true) {}
        shot(out, "93-$k-finance", "finance", th, moving = true) {}
        shot(out, "94-$k-settings", "settings", th, moving = true) { ShotStart.sub = "look" }
        ShotStart.sub = null
        shot(out, "95-$k-law", "law", th, moving = true) {}
    }
    shot(out, "96-calm-find", "today", Triple("calm", "blue", "aurora"), moving = true) { ShotStart.sub = "find" }
    ShotStart.sub = null
    shot(out, "97-living-small", "today", Triple("living", "blue", "aurora"), moving = true, size = 1100 to 740) {}
    shot(out, "97-shape-small", "today", Triple("shape", "blue", "aurora"), moving = true, size = 1100 to 740) {}
    shot(out, "79-loom-calm", "today", Triple("loom", "blue", "aurora")) {}
    shot(out, "80-loom-small-window", "today", Triple("loom", "blue", "aurora"), moving = true, size = 1100 to 740) {}
    com.jondhale.iteam.Chairman.id = "someone"; LoomPass.check()
    shot(out, "81-loom-price", "settings", Triple("glass", "blue", "aurora")) { ShotStart.sub = "look" }
    ShotStart.sub = null; com.jondhale.iteam.Chairman.id = ""
    shotAlive = {}; alive.set(Long.MAX_VALUE)
    if (System.getenv("ONLY_LOOM") == "yes") kotlin.system.exitProcess(0)
    val shots = listOf(
        Triple("1-chats-glass", "chats", Triple("glass", "blue", "aurora")),
        Triple("2-tasks-glass", "tasks", Triple("glass", "blue", "aurora")),
        Triple("3-attendance-glass", "attendance", Triple("glass", "violet", "lavender")),
        Triple("4-finance-glass", "finance", Triple("glass", "teal", "ocean")),
        Triple("5-settings-midnight", "settings", Triple("midnight", "violet", "sunset")),
        Triple("6-chats-midnight", "chats", Triple("midnight", "teal", "ocean")),
        Triple("7-finance-fluent", "finance", Triple("fluent", "blue", "graphite")),
        Triple("8-attendance-midnight", "attendance", Triple("midnight", "green", "forest")),
    )
    val extra = listOf("10-att-leaves" to "leaves", "11-att-reports" to "reports", "12-att-members" to "members", "13-att-rules" to "rules")
    for ((name, view) in extra) shot(out, name, "attendance", Triple("glass", "blue", "aurora")) { ShotStart.attView = view }
    ShotStart.attView = "today"
    shot(out, "20-home-wonders", "chats", Triple("glass", "blue", "aurora")) { Look.chooseScene("wonders"); Look.chooseChatScene("box:peacock") }
    shot(out, "21-home-india-dark", "tasks", Triple("midnight", "violet", "aurora")) { Look.chooseScene("india"); Look.chooseChatScene("") }
    shot(out, "22-chat-wonders2", "chats", Triple("glass", "teal", "aurora")) { Look.chooseScene(""); Look.chooseChatScene("wall:wonders2") }
    Look.chooseScene(""); Look.chooseChatScene("")
    // Christmas and New Year (Festive.kt): day, Santa's night, the plane, in the light and the dark look.
    fun clock(s: String) { com.jondhale.iteam.Festive.shift = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).parse(s)!!.time - System.currentTimeMillis() }
    shot(out, "60-festive-day", "chats", Triple("glass", "blue", "aurora")) { clock("2026-12-25 11:00"); Look.chooseScene("festive"); Look.chooseChatScene("") }
    shot(out, "61-festive-night-light", "tasks", Triple("glass", "blue", "aurora")) { clock("2026-12-25 21:30") }
    shot(out, "62-festive-night-dark", "chats", Triple("midnight", "violet", "aurora")) { clock("2026-12-25 21:30") }
    shot(out, "63-festive-newyear", "today", Triple("glass", "blue", "aurora")) { clock("2027-01-02 11:00") }
    com.jondhale.iteam.Festive.shift = 0; Look.chooseScene("")
    shot(out, "23-modules", "modules", Triple("glass", "blue", "aurora")) {}
    shot(out, "24-school", "modules", Triple("glass", "blue", "aurora")) { ShotStart.module = "admissions" }
    shot(out, "25-student", "modules", Triple("glass", "blue", "aurora")) { ShotStart.module = "admissions"; ShotStart.record = "st1" }
    shot(out, "26-sales", "modules", Triple("glass", "teal", "aurora")) { ShotStart.module = "sales"; ShotStart.record = null }
    shot(out, "27-work", "modules", Triple("glass", "violet", "aurora")) { ShotStart.module = "work" }
    shot(out, "28-life", "modules", Triple("glass", "pink", "aurora")) { ShotStart.module = "life" }
    shot(out, "29-survey", "modules", Triple("glass", "teal", "aurora")) { ShotStart.module = "survey" }
    shot(out, "30-settings", "settings", Triple("glass", "blue", "aurora")) { ShotStart.module = null; ShotStart.sub = "notify" }
    shot(out, "31-myday", "modules", Triple("glass", "orange", "aurora")) { ShotStart.module = "personal"; ShotStart.sub = "day" }
    shot(out, "32-wallet", "modules", Triple("glass", "blue", "aurora")) { ShotStart.module = "personal"; ShotStart.sub = "wallet" }
    shot(out, "33-mind", "modules", Triple("glass", "violet", "aurora")) { ShotStart.module = "personal"; ShotStart.sub = "mind" }
    shot(out, "34-games", "modules", Triple("glass", "violet", "aurora")) { ShotStart.module = "rooms"; ShotStart.sub = "games" }
    shot(out, "41-fight", "modules", Triple("glass", "violet", "aurora")) { ShotStart.module = "rooms"; ShotStart.sub = "fight" }
    shot(out, "42-settings-tools", "settings", Triple("glass", "blue", "aurora")) { ShotStart.module = null; ShotStart.sub = "tools" }
    shot(out, "43-settings-ai", "settings", Triple("glass", "violet", "aurora")) { ShotStart.sub = "ai" }
    shot(out, "44-settings-storage", "settings", Triple("glass", "teal", "ocean")) { ShotStart.sub = "storage" }
    ShotStart.module = null; ShotStart.record = null
    shot(out, "35-form-task", "tasks", Triple("glass", "blue", "aurora")) { ShotStart.sub = null; ShotStart.form = "task" }
    shot(out, "36-form-finance", "finance", Triple("glass", "teal", "ocean")) { ShotStart.form = "fin" }
    shot(out, "37-form-gym", "modules", Triple("glass", "orange", "aurora")) { ShotStart.module = "gym"; ShotStart.form = "gym" }
    shot(out, "38-finance-pro", "finance", Triple("glass", "teal", "ocean")) { ShotStart.module = null; ShotStart.form = "finpro" }
    shot(out, "39-quick-bill", "modules", Triple("glass", "orange", "aurora")) { ShotStart.module = "khata"; ShotStart.form = "qbill" }
    ShotStart.form = null; ShotStart.module = null
    shot(out, "40-salaries", "attendance", Triple("glass", "blue", "aurora")) { ShotStart.attView = "salaries" }
    ShotStart.attView = "today"
    shot(out, "16-law-home", "law", Triple("glass", "blue", "aurora")) {}
    shot(out, "17-law-matter", "law", Triple("glass", "blue", "aurora")) { ShotStart.matter = "lm1" }
    ShotStart.matter = null
    shot(out, "18-roster-day", "roster", Triple("glass", "teal", "ocean")) { ShotStart.rosterMode = "day" }
    shot(out, "19-roster-week", "roster", Triple("midnight", "violet", "sunset")) { ShotStart.rosterMode = "week" }
    ShotStart.rosterMode = null
    shot(out, "14-task-detail", "tasks", Triple("glass", "violet", "lavender")) { ShotStart.task = "t2" }
    ShotStart.task = null
    shot(out, "50-today", "today", Triple("glass", "blue", "aurora")) {}
    shot(out, "51-today-midnight", "today", Triple("midnight", "teal", "ocean")) {}
    shot(out, "52-law-calendar", "law", Triple("glass", "blue", "aurora")) { ShotStart.sub = "lawdiary" }
    shot(out, "53-tasks-cards-midnight", "tasks", Triple("midnight", "violet", "sunset")) { ShotStart.sub = null; ShotStart.task = "t2" }
    ShotStart.task = null
    for ((name, tab, look) in shots) {
        Look.setTheme(look.first); Look.setAccent(look.second); Look.setWall(look.third); Look.chooseCalm(true)
        val scene = ImageComposeScene(1440, 900, Density(1f), ShotLoop) {
            MaterialTheme(colorScheme = Look.colors) { GlassBackground { Shell(tab, "g_acc") } }
        }
        repeat(6) { ShotLoop.drain(); scene.render(it * 200_000_000L) }
        val img = scene.render(2_000_000_000L)
        File(out, "$name.png").writeBytes(img.encodeToData()!!.bytes)
        scene.close()
        println("shot $name")
    }
    // A sample Finance PDF, first page as a picture.
    runCatching {
        val rows = Engine.store.finList().filter { it.s("book") == "c1" }
        val lines = listOf("## Summary", "Income and expenses of the sample book") + rows.take(20).map { day(it.finDate) + " · " + (if (it.isIn) "+" else "−") + inr(it.amount) + " · " + it.s("category") }
        val charts = listOf(ChartData(ChartData.Kind.PIE, "Income and expenses", listOf("Income", "Expenses"), listOf(470000.0, 938850.0)),
            ChartData(ChartData.Kind.BAR, "Last 6 months", listOf("Jul", "Aug", "Sep", "Oct", "Nov", "Dec"), listOf(7.9, 7.3, 6.6, 6.0, 5.3, 4.7), listOf(4.1, 4.3, 4.2, 4.0, 4.4, 9.4), "Income" to "Expenses"),
            ChartData(ChartData.Kind.LINE, "Balance", (1..18).map { "$it" }, (1..18).map { (it * 13 % 7).toDouble() }))
        val f = PdfMaker.make("Finance", "SAS Enterprises — December 2026", lines, charts, qr = "iteam://open/finance", company = "c1", open = false)
        org.apache.pdfbox.Loader.loadPDF(f).use { doc ->
            val img = org.apache.pdfbox.rendering.PDFRenderer(doc).renderImageWithDPI(0, 100f)
            javax.imageio.ImageIO.write(img, "png", File(out, "9-finance-pdf.png"))
        }
        println("shot 9-finance-pdf")
    }.onFailure { it.printStackTrace() }
    // The attendance month report: every page as a picture.
    runCatching {
        val c = Engine.store.attRec("c1")!!; val cal = java.util.Calendar.getInstance()
        monthReport(c, members("c1"), cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH))
        Thread.sleep(6000)
        val f = File(Pc.dataDir, "PDF").listFiles()!!.first { it.name.startsWith("Attendance") }
        org.apache.pdfbox.Loader.loadPDF(f).use { doc -> for (i in 0 until doc.numberOfPages) {
            javax.imageio.ImageIO.write(org.apache.pdfbox.rendering.PDFRenderer(doc).renderImageWithDPI(i, 90f), "png", File(out, "15-att-pdf-p${i + 1}.png")) } }
        println("shot att pdf")
    }.onFailure { it.printStackTrace() }
    kotlin.system.exitProcess(0)
}

/** The pictures' own small event loop: everything a screen starts runs on this one thread, between two frames. */
private object ShotLoop : kotlinx.coroutines.CoroutineDispatcher() {
    private val work = java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
    override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { work.add(block) }
    fun drain() { var n = 0; while (n++ < 5000) (work.poll() ?: break).run() }
}
private var shotAlive: () -> Unit = {}
private fun shot(out: File, name: String, tab: String, look: Triple<String, String, String>, moving: Boolean = false, frames: Int = 28, size: Pair<Int, Int> = 1440 to 900, prep: () -> Unit) {
    prep()
    Look.setTheme(look.first); Look.setAccent(look.second); Look.setWall(look.third); Look.chooseCalm(!moving)
    val scene = ImageComposeScene(size.first, size.second, Density(1f), ShotLoop) { MaterialTheme(colorScheme = Look.colors, typography = Look.type) { GlassBackground { Shell(tab, "g_acc") } } }
    val began = System.currentTimeMillis()
    if (moving) repeat(frames) { shotAlive(); ShotLoop.drain(); scene.render(it * 100_000_000L); if (it < 6) Thread.sleep(250) } else repeat(6) { ShotLoop.drain(); scene.render(it * 200_000_000L) }
    File(out, "$name.png").writeBytes(scene.render(if (moving) frames * 100_000_000L else 2_000_000_000L).encodeToData()!!.bytes)
    scene.close(); println("shot $name ${System.currentTimeMillis() - began} ms")
}

/** Where the screen pictures start (only the picture maker changes these). */
object ShotStart { var form: String? = null; var sub: String? = null; var attView = "today"; var task: String? = null; var matter: String? = null; var rosterMode: String? = null; var module: String? = null; var record: String? = null }

private fun seed() {
    val s = Engine.store
    s.me = "me"; s.myName = "Devendra Jondhale"
    val people = listOf("u1" to "Sudha Patil", "u2" to "Neha Joshi", "u3" to "Rahul Kale", "u4" to "Amit Deshmukh", "u5" to "Kavita More", "u6" to "Sachin Pawar")
    people.forEach { (id, n) -> s.contacts[id] = Contact(id, n, "") }
    val now = System.currentTimeMillis(); val h = 3_600_000L; val d = 86_400_000L
    fun conv(id: String, title: String, members: List<String>, unread: Int, upd: Long) { s.convs[id] = Conv(id, title, members, updated = upd, unread = unread, owner = "me") }
    conv("g_acc", "Accounts team", listOf("me", "u1", "u2", "u4"), 0, now)
    conv("d_u2", "", listOf("me", "u2"), 0, now - h)
    conv("g_site", "Site — Vrindavan", listOf("me", "u3", "u6", "u4"), 12, now - 2 * h)
    conv("d_u4", "", listOf("me", "u4"), 0, now - 3 * h)
    conv("g_lib", "Library committee", listOf("me", "u5", "u1"), 2, now - 5 * h)
    var n = 0
    fun msg(c: String, from: String, text: String, at: Long) { s.msgs += Msg("m${n++}", c, from, text, at) }
    msg("g_acc", "u1", "Sir, the cheque for Vrindavan site is ready. Should I prepare the voucher?", now - 40 * 60_000)
    msg("g_acc", "me", "Yes, prepare it in SAS Enterprises book. ₹5,00,000 by cheque.", now - 36 * 60_000)
    msg("g_acc", "u1", "Done. Voucher PV-2026-0004 is in Finance, waiting for your approval.", now - 20 * 60_000)
    msg("g_acc", "me", "Approved. Please send the PDF to accounts.", now - 10 * 60_000)
    msg("d_u2", "u2", "Good evening sir, leaving for the day.", now - h)
    msg("g_site", "u3", "Slab casting of the 3rd floor finished at 4 PM.", now - 2 * h)
    msg("d_u4", "u4", "Okay sir, will send the cement quotation by evening.", now - 3 * h)
    msg("g_lib", "u5", "Please vote on the new library timings before Monday.", now - 5 * h)
    fun task(id: String, conv: String, title: String, due: Long?, status: String, pr: Int, who: List<String>, doneAt: Long? = null) {
        val p = JSONObject().put("id", id).put("title", title).put("status", status).put("priority", pr).put("assignees", JSONArray(who)).put("createdBy", "me")
            .put("createdAt", SwiftDate.from(now - 5 * d)).put("notes", "")
        due?.let { p.put("dueAt", SwiftDate.from(it)) }; doneAt?.let { p.put("completedAt", SwiftDate.from(it)) }
        s.tasks[id] = TaskRec(id, conv, p, updated = doneAt ?: now)
    }
    task("t1", "g_acc", "Approve voucher PV-2026-0004", now + 2 * h, "open", 2, listOf("me"))
    task("t2", "g_acc", "Bank reconciliation for November", now + 2 * d, "inProgress", 1, listOf("u1"))
    task("t3", "g_site", "Slab casting checklist, 3rd floor", now - d, "open", 3, listOf("u3"))
    task("t4", "g_lib", "Library timings poll results", now + 4 * d, "open", 0, emptyList())
    task("t5", "d_u4", "Cement quotation from 3 vendors", now + d, "open", 1, listOf("u4"))
    (1..9).forEach { i -> task("td$i", "g_acc", "Closed task $i", now - i * d, "done", 1, listOf("me"), now - (i % 7) * d) }
    // A company with members and today's punches
    fun att(id: String, kind: String, company: String, data: JSONObject, member: String = "", day: String = "", status: String = "") {
        s.att[id] = Rec(id, "", "me", "me", now, JSONObject().put("kind", kind).put("companyID", company).put("memberID", member).put("day", day).put("status", status).put("d", data))
    }
    att("c1", "company", "c1", AttData.company("SAS Enterprises", "me").put("adminConvID", "g_acc").put("qrSecret", E2E.b64(ByteArray(32) { it.toByte() })))
    att("c2", "company", "c2", AttData.company("Vaishalitai Jondhale English School", "me").put("adminConvID", "g_acc").put("school", SchoolSetup.newSchool("School — State board (SSC)")
        .put("board", "Maharashtra State Board").put("year", "2026-27").put("principal", "Mrs. Kulkarni").put("phone", "0251 244 1100").put("address", "Dombivli (E)")
        .put("classes", org.json.JSONArray().put(SchoolSetup.newClass("8th", "A").put("id", "cl8a").put("teacherID", "u2").put("teacherName", "Neha Joshi").put("room", "204").put("subjects", "Maths, Science, English, Marathi, Hindi, History")
            .put("roster", "Mon–Fri 8:00 Assembly · 8:20 Maths · 9:00 Science · 9:40 English · 10:20 Break · 10:40 Marathi · 11:20 History")
            .put("fees", org.json.JSONArray().put(JSONObject().put("head", "Tuition").put("amount", 36000.0).put("due", "")).put(JSONObject().put("head", "Exam").put("amount", 2000.0).put("due", ""))))
            .put(SchoolSetup.newClass("9th", "A").put("id", "cl9a").put("teacherName", "Sudha Patil")))))
    att("mme", "member", "c1", AttData.member("me", "Devendra", "Jondhale", "").put("accepted", true).put("joined", SwiftDate.from(now - 60 * d)))
    people.forEachIndexed { i, (u, nm) -> att("m$u", "member", "c1", AttData.member(u, nm.substringBefore(' '), nm.substringAfter(' '), "").put("accepted", true).put("joined", SwiftDate.from(now - 60 * d))
        .put("pinHash", if (i % 2 == 0) "x" else "")) }
    val cal = java.util.Calendar.getInstance()
    for (back in 0 until cal.get(java.util.Calendar.DAY_OF_MONTH)) {
        val dayMs = now - back * d
        people.forEachIndexed { i, (u, _) ->
            if ((back + i) % 9 == 4) return@forEachIndexed
            val inAt = java.util.Calendar.getInstance().apply { timeInMillis = dayMs; set(java.util.Calendar.HOUR_OF_DAY, 9); set(java.util.Calendar.MINUTE, (i * 7 + back * 3) % 50) }.timeInMillis
            val e = AttData.entry().put("inAt", SwiftDate.from(inAt)).put("method", "self")
            if (back > 0 || i < 2) e.put("outAt", SwiftDate.from(inAt + 8 * h + i * 600_000L))
            att("e$u$back", "entry", "c1", e, "m$u", AttData.key(dayMs))
        }
    }
    att("lv1", "leave", "c1", JSONObject().put("from", SwiftDate.from(now + 2 * d)).put("to", SwiftDate.from(now + 3 * d)).put("type", "Casual").put("reason", "Family function"), "mu5", AttData.key(now + 2 * d), "pending")
    att("lv2", "leave", "c1", AttData.leave(now - 9 * d, now - 8 * d, false, "Sick", true, "Fever"), "mu2", AttData.key(now - 9 * d), "approved")
    att("h1", "holiday", "c1", AttData.holiday("Christmas"), day = AttData.key(now + 7 * d), status = "approved")
    att("v1", "visit", "c1", JSONObject().put("place", "Shinde Builders office").put("purpose", "Agreement signing").put("from", SwiftDate.from(now - 3 * h)).put("to", SwiftDate.from(now - h)), "mu3", AttData.key(now), "pending")
    s.tasks["t2"]!!.p.put("notes", "Match every November bank entry with the books; list the differences.").put("repeatRule", "monthly")
        .put("followUp", JSONObject().put("times", JSONArray(listOf(600, 1020))).put("weekdays", JSONArray(listOf(2, 3, 4, 5, 6))).put("wholeGroup", false).toString())
    run { val sd = SwiftDate.from(now + 3 * 86_400_000L)
        s.misc["event:e1"] = Rec("e1", "g_acc", "u1", "u1", now, JSONObject().put("t", "event").put("id", "e1").put("title", "Annual day rehearsal").put("place", "School hall").put("start", sd).put("end", sd + 7200).put("notes", "Bring costumes").put("at", SwiftDate.from(now))
            .put("rsvps", JSONObject().put("u1", "going").put("u2", "maybe")))
        s.misc["care:cp1"] = Rec("cp1", "g_acc", "me", "me", now, JSONObject().put("t", "care").put("id", "cp1").put("name", "Aai").put("relation", "Mother").put("bloodGroup", "B+").put("emergencyContact", "98200 00000"))
        s.misc["med:md1"] = Rec("md1", "g_acc", "me", "me", now, JSONObject().put("t", "med").put("id", "md1").put("profileID", "cp1").put("name", "Metformin").put("dose", "500 mg").put("form", "tablet").put("times", org.json.JSONArray(listOf(540, 1260))).put("instructions", "After food").put("active", true)) }
    run { val qs = org.json.JSONArray().put(JSONObject().put("id", "q1").put("type", "rating").put("text", "Teaching quality").put("required", true)).put(JSONObject().put("id", "q2").put("type", "yesno").put("text", "Would you recommend us?")).put(JSONObject().put("id", "q3").put("type", "text").put("text", "Suggestions"))
        s.misc["sv:sv1"] = Rec("sv1", "g_acc", "me", "me", now, JSONObject().put("t", "sv").put("id", "sv1").put("kind", "survey").put("surveyID", "sv1").put("ownerID", "me").put("d", JSONObject().put("title", "Parent feedback — Term 1").put("type", "school").put("open", true).put("questions", qs)))
        listOf(Triple("u1", "5", "Yes"), Triple("u2", "4", "Yes"), Triple("u3", "3", "No")).forEachIndexed { i, (u, r, y) ->
            s.misc["sv:r$i"] = Rec("r$i", "g_acc", u, u, now, JSONObject().put("t", "sv").put("id", "r$i").put("kind", "response").put("surveyID", "sv1").put("ownerID", "me")
                .put("d", JSONObject().put("answers", JSONObject().put("q1", JSONObject().put("choices", org.json.JSONArray().put(r))).put("q2", JSONObject().put("choices", org.json.JSONArray().put(y))).put("q3", JSONObject().put("text", if (i == 0) "More sports" else ""))))) } }
    run { val now2 = System.currentTimeMillis()
        s.prefs.put("wallet", org.json.JSONArray().put(JSONObject().put("id", "w1").put("title", "Aadhaar — Devendra").put("kind", "Aadhaar").put("number", "123456789012").put("expires", 0L))
            .put(JSONObject().put("id", "w2").put("title", "Passport").put("kind", "Passport").put("number", "Z1234567").put("expires", now2 + 40 * 86_400_000L))
            .put(JSONObject().put("id", "w3").put("title", "Driving licence").put("kind", "Licence").put("number", "MH05 2011 0012345").put("expires", now2 + 900 * 86_400_000L)))
        s.prefs.put("mind", org.json.JSONArray().put(JSONObject().put("t", "Box breathing").put("m", 5).put("at", now2 - 86_400_000L)).put(JSONObject().put("t", "Calm focus").put("m", 10).put("at", now2 - 3 * 86_400_000L)))
        s.games["xo1"] = Game("xo1", "g_acc", "me", "u1", "XO-X-O---", "playing", "", "u1", 0.0) }
    s.misc["chk:k1"] = Rec("k1", "g_acc", "me", "me", now, JSONObject().put("t", "chk").put("taskID", "t2").put("id", "k1").put("title", "Download HDFC statement").put("done", true).put("position", 0.0))
    s.misc["chk:k2"] = Rec("k2", "g_acc", "me", "me", now, JSONObject().put("t", "chk").put("taskID", "t2").put("id", "k2").put("title", "Match cheques").put("done", false).put("position", 1.0))
    s.misc["exp:x1"] = Rec("x1", "g_acc", "u1", "u1", now, JSONObject().put("t", "exp").put("taskID", "t2").put("id", "x1").put("title", "Bank statement charges").put("amount", 590.0).put("category", "Fees").put("paidBy", "u1").put("date", SwiftDate.from(now)))
    // Finance: personal + the company book, six months
    var k = 0
    fun fin(book: String, at: Long, amt: Double, dir: String, cat: String, title: String, party: String, mode: String, status: String = "paid") {
        val id = "f${k++}"
        s.fin[id] = Rec(id, "", "me", "me", at, JSONObject().put("kind", "entry").put("book", book).put("date", SwiftDate.from(at)).put("amount", amt).put("direction", dir)
            .put("status", status).put("category", cat).put("d", Fin.data(title, party, "", mode)))
    }
    for (m in 0..5) {
        val base = now - m * 30 * d
        fin("c1", base - 2 * d, 350000.0 + m * 41000, "in", "Sales", "Flat booking", "Flat ${300 + m}", "RTGS")
        fin("c1", base - 5 * d, 120000.0 + m * 23000, "in", "Fees", "Consultancy", "Shinde Builders", "NEFT")
        fin("c1", base - 3 * d, 372000.0 - m * 15000, "out", "Salary & wages", "Salaries", "14 staff", "Bank")
        fin("c1", base - 7 * d, 48200.0 + m * 9000, "out", "Purchase", "Lab chemicals", "VJCOP Store", "UPI")
        fin("c1", base - 9 * d, 18650.0, "out", "Electricity", "Electricity bill", "MSEDCL", "Bank")
    }
    fin("c1", now - d, 500000.0, "out", "Purchase", "Development of Vrindavan Bunglow", "Sharad Gaikwad", "Cheque")
    fin("c1", now + 3 * d, 65000.0, "out", "Rent", "Office rent", "Landlord", "Bank", "due")
    fin("c1", now, 22000.0, "out", "Repairs", "Gate repair", "Khoni workshop", "Cash", "pending")
    s.setPref("pc.finBook", "c1"); s.setPref("pc.attCompany", "c1"); s.setPref("activeCompanyID", "c1"); s.setPref("legal.pro", "1")
    // Law: matters with hearings, a passed date, fees, an order; one matter with no next date.
    fun biz(id: String, kind: String, parent: String, title: String, sub: String = "", status: String = "", date: Long? = null, due: Long? = null, amount: Double = 0.0,
            notes: String = "", extra: JSONObject? = null, subject: String = "") {
        val p = Biz.new("legal", kind, parent).put("id", id).put("title", title).put("subtitle", sub).put("status", status).put("amount", amount).put("notes", notes).put("subjectID", subject)
        date?.let { p.put("date", SwiftDate.from(it)) }; due?.let { p.put("due", SwiftDate.from(it)) }; extra?.let { p.put("extra", it) }
        s.biz[id] = Rec(id, "", "me", "me", now - 20 * d, p)
    }
    biz("lm1", "case", "", "Samarth Samaj v. Charity Commissioner", "Bombay High Court", "Arguments", notes = "Appeal against the change report order.", subject = "u2",
        extra = JSONObject().put("Case type", "Writ Petition").put("Case number", "WP 4512/2025").put("CNR number", "HCBM010045122025").put("Court / bench", "Bombay High Court, Mumbai")
            .put("Judge", "Court No. 12").put("We appear for", "Petitioner").put("Advocate in charge", "Adv. Anukul"))
    biz("lh1", "hearing", "lm1", "Arguments", status = "Done", date = now - 14 * d, notes = "Part heard; respondent to file reply.")
    biz("lh2", "hearing", "lm1", "Filing reply", status = "Upcoming", date = now + d)
    biz("lo1", "order", "lm1", "Respondent to file reply in 2 weeks", status = "Interim", date = now - 14 * d)
    biz("lf1", "fee", "lm1", "Drafting & appearance", status = "Due", due = now + 5 * d, amount = 45000.0)
    biz("lf2", "fee", "lm1", "Advance", status = "Paid", amount = 25000.0, date = now - 30 * d)
    biz("le1", "expense", "lm1", "Certified copy", sub = "Certified copies", status = "To recover", amount = 1200.0, date = now - 10 * d)
    biz("lm2", "case", "", "Jondhale — Will probate", "City Civil Court, Mumbai", "Pending", extra = JSONObject().put("Case number", "TS 118/2024").put("Court / bench", "City Civil Court, Mumbai"))
    biz("lh3", "hearing", "lm2", "Evidence", status = "Upcoming", date = now - 2 * d)
    biz("lm3", "case", "", "Kashi Pawan — Recovery suit", "Kalyan Civil Court", "Pending", extra = JSONObject().put("Case number", "RCS 77/2023").put("Court / bench", "Civil Judge (Senior Division), Kalyan"))
    biz("lh4", "hearing", "lm3", "Framing of issues", status = "Adjourned", date = now - 40 * d)
    biz("lm4", "case", "", "BCI — Law college affiliation", "Bar Council of India", "Filing", extra = JSONObject().put("Court / bench", "Bar Council of India, New Delhi"))
    biz("lh5", "hearing", "lm4", "Admission", status = "Upcoming", date = now + 4 * d)
    biz("ld1", "deadline", "lm4", "File compliance affidavit", status = "Open", due = now + 3 * d)
    // School: students with fees, attendance, marks.
    fun stu(id: String, name: String, type: String, grade: String, div: String, roll: String, gr: String, father: String) {
        val p = Biz.new("admissions", "applicant", "").put("id", id).put("title", name).put("subtitle", type).put("status", "Studying").put("phone", "98200 1" + roll + "45")
            .put("extra", JSONObject().put("Standard / year", grade).put("Division", div).put("Roll no.", roll).put("GR no.", gr).put("Father's name", father).put("Father's phone", "98200 11" + roll)
                .put("Mother's name", "Sunita").put("Emergency contact name", "Ramesh (uncle)").put("Emergency contact phone", "98190 22110").put("Emergency relation", "Uncle")
                .put("Board / university", if (type.startsWith("School")) "Maharashtra State Board" else "University of Mumbai").put("Academic year", "2026-27").put("Blood group", "B+").put("company", "c2").put(SchoolSetup.CLASS_ID, "cl8a").put(SchoolSetup.CLASS_TEACHER, "Neha Joshi"))
        s.biz[id] = Rec(id, "", "me", "me", now - 90 * d, p)
    }
    fun sk(id: String, parent: String, kind: String, title: String, status: String = "", sub: String = "", amount: Double = 0.0, date: Long? = null, due: Long? = null, extra: JSONObject? = null) {
        val p = Biz.new("admissions", kind, parent).put("id", id).put("title", title).put("status", status).put("subtitle", sub).put("amount", amount)
        date?.let { p.put("date", SwiftDate.from(it)) }; due?.let { p.put("due", SwiftDate.from(it)) }; extra?.let { p.put("extra", it) }
        s.biz[id] = Rec(id, "", "me", "me", now - d, p)
    }
    stu("st1", "Aarav Jondhale", "School — State board (SSC)", "8th", "A", "12", "GR-2041", "Devendra Jondhale")
    stu("st2", "Ishita Patil", "School — State board (SSC)", "8th", "A", "14", "GR-2043", "Prashant Patil")
    stu("st3", "Rohan Kale", "Engineering (B.E. / B.Tech)", "SE", "B", "31", "EN-5521", "Rahul Kale")
    stu("st4", "Sneha More", "B.Pharm", "2nd year", "", "7", "PH-1102", "Kavita More")
    s.biz["st5"] = Rec("st5", "", "me", "me", now, Biz.new("admissions", "applicant", "").put("id", "st5").put("title", "Kabir Shah").put("subtitle", "Law — 5 years (B.A. / B.B.A. LL.B.)").put("status", "Enquiry"))
    sk("sf1", "st1", "fee", "Term 1 2026-27", "Paid", "Tuition", 18000.0, due = now - 60 * d); sk("sf2", "st1", "fee", "Term 2 2026-27", "Due", "Tuition", 18000.0, due = now + 5 * d)
    sk("sp1", "st1", "payment", "", "", "UPI", 18000.0, date = now - 62 * d)
    for (i in 0 until 12) { sk("sa$i", "st1", "attendance", "", if (i % 6 == 3) "Absent" else "Present", date = now - i * d) }
    listOf("English" to 72.0, "Marathi" to 81.0, "Mathematics" to 88.0, "Science" to 76.0, "Social science" to 69.0).forEachIndexed { i, (sub, m) ->
        sk("sm$i", "st1", "marks", "Term 1", "Pass", sub, m, date = now - 30 * d, extra = JSONObject().put("Out of", "100").put("Grade", if (m >= 80) "A" else "B")) }
    sk("sh1", "st1", "homework", "Exercise 4.2 — algebra", "Assigned", "Mathematics", due = now + d)
    sk("sk1", "st3", "kt", "Engineering Mathematics III", "Pending", "Sem 3", due = now + 20 * d)
    // Sales: a few leads.
    listOf(Triple("Kabir Shah (parent)", "new", 45000.0), Triple("Vrindavan Bunglow — Sharad Gaikwad", "proposal", 2500000.0), Triple("Shinde Builders", "negotiation", 800000.0),
        Triple("Meera Nair (B.Pharm enquiry)", "contacted", 95000.0), Triple("Library furniture", "won", 120000.0)).forEachIndexed { i, (n, st, v) ->
        val p = newLead("c1", "").put("id", "crm$i").put("name", n).put("stage", st).put("dealValue", v).put("source", listOf("Walk-in", "Referral", "Website", "Instagram", "Phone call")[i]).put("t", "crml")
        s.misc["crml:crm$i"] = Rec("crm$i", "", "me", "me", now - i * d, p) }
    // Roster: today's plan for the team.
    val dk = AttData.key(now)
    val plan = listOf(Triple("u1", 570 to 780, "Accounts — vouchers"), Triple("u1", 810 to 1110, "Bank reconciliation"), Triple("u2", 600 to 840, "Front desk"),
        Triple("u3", 480 to 1020, "Site — Vrindavan"), Triple("u4", 570 to 720, "Cement quotations"), Triple("u4", 780 to 1080, "Site supervision"), Triple("u5", 600 to 900, "Library counter"),
        Triple("u2", 840 to 870, "Lunch"))
    plan.forEachIndexed { i, (u, t, title) -> val nm = people.first { it.first == u }.second
        att("ro$i", "roster", "c1", Roster.data("work").put("userID", u).put("name", nm).put("start", t.first).put("end", t.second).put("title", title).put("tag", if (title == "Lunch") "Break" else "Work")
            .put("accept", if (i == 6) 0 else 1).put("done", i == 0).put("byName", "Devendra Jondhale"), "m$u", dk, if (i == 6) "waiting" else if (i == 0) "done" else "accepted") }
}
