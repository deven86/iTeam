package com.jondhale.iteam

import android.app.Activity
import android.content.pm.ApplicationInfo
import android.util.Log
import org.json.JSONObject
import java.io.File

/** Emulator walk-through for checking a build before it goes to people (see ci/android_probe.sh).
 *
 *  Only a test build can start it (a debuggable app launched with `--ez probe true`); the app people install ignores it.
 *  It signs a pretend person in on that device only, with no internet, makes sample records and then opens every screen
 *  in turn. The script outside takes a picture at each step and keeps the crash log, so a screen that crashes or draws
 *  wrongly on Android is seen before a person meets it. */
object Probe {
    var on = false; private set
    var from = 0; private set
    /** "Open this screen and stay there" (the script outside then presses its buttons): `--es page legal`. */
    var page = ""; private set
    /** Design check: only these steps (names with _ for spaces, comma-separated): `--es only module_legal,finance`. */
    private var only: Set<String> = emptySet()
    private var dir: File? = null

    fun start(a: Activity, store: Store) {
        val debuggable = (a.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!debuggable || a.intent?.getBooleanExtra("probe", false) != true) return
        on = true; from = a.intent.getIntExtra("from", 0); page = a.intent.getStringExtra("page") ?: ""; dir = a.filesDir
        only = (a.intent.getStringExtra("only") ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        // Pictures are taken in the light look whatever the emulator's clock says (pass --ez dark true to see the dark one).
        val dark = a.intent.getBooleanExtra("dark", false)
        store.setPref("nightDark", dark); store.setPref("mode", if (dark) "dark" else "light"); LookState.mode = if (dark) "dark" else "light"
        if (store.me.isEmpty()) { store.me = "probe_me"; store.myName = "Asha Probe" }
        if (store.identity == null) store.identity = E2E.newIdentity()
        store.setPref("onboard.done", "1")
        if (page.startsWith("festive:")) runCatching {                               // "festive:2026-12-25T21:30:00": the theme on that clock
            Festive.shift = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).parse(page.removePrefix("festive:"))!!.time - System.currentTimeMillis()
        }
        if (a.intent.getBooleanExtra("pretty", false)) {                             // pictures for the store listing
            store.myName = "Asha"; Currency.set(store, Currency.places.first()); store.setPref("restore.banner.done", true)
            runCatching { Festive.shift = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).parse("2027-01-20T10:00:00")!!.time - System.currentTimeMillis() }
        }
        if (page.startsWith("wonder")) store.setPref("homeScene", Wonders.SLUG)      // the chat list with the new theme behind it
        a.intent.getStringExtra("look")?.let { l -> if (l == "loom") Chairman.id = store.me; store.setPref("look", l) }     // the looks' check: --es look shape
        note("start from $from")
        note("store at start: " + counts(store))
        note("store opened in ${store.loadMs} ms, entries left out: ${store.loadSkipped}")
        // Which whole-list reads the screens make, and how long each holds the store: said every 5 s for half a minute.
        store.profile = true
        Thread { repeat(6) { runCatching { Thread.sleep(5000) }; note("READS after ${(it + 1) * 5} s: " + store.readStatsLine()) } }.start()
        if (a.intent.getIntExtra("heavy", 0) > 0) heavy(a, store)
    }

    /** `--ei heavy 1`: fills the store with about as much as a busy company's phone holds (contacts with photos,
     *  8,000 messages, 30,000 attendance records…), saves it, and times the save and the old way of reading the file.
     *  The script then closes the app and opens it again: "store opened in … ms" is the new way of reading it. */
    private fun heavy(a: Activity, s: Store) {
        Thread {
            runCatching {
                if (synchronized(s) { s.att.size } < 20_000) {
                    val photo = "QUJD".repeat(5_000)                    // 20 KB, like a small profile picture
                    val thumb = "RkdI".repeat(1_000)                    // 4 KB, like a picture's preview
                    val words = "Site visit done, material received and counted. कृपया पुष्टि करें. "
                    synchronized(s) {
                        for (i in 0 until 600) s.contacts["hv_c$i"] = Contact("hv_c$i", "Person $i", "k$i", photo)
                        for (i in 0 until 120) s.convs["g_hv$i"] = Conv("g_hv$i", "Team $i", (0 until 12).map { "hv_c${(i + it) % 600}" } + s.me)
                        for (i in 0 until 8_000) s.msgs += Msg("hv_m$i", "g_hv${i % 120}", "hv_c${i % 600}", words + i, 1_780_000_000_000L + i * 60_000L,
                            atts = if (i % 6 == 0) listOf(Att("a$i", "b$i", "k", "photo$i.jpg", "image/jpeg", 250_000, "image", 800.0, 600.0, thumb, null)) else emptyList())
                        fun rec(i: Int, kind: String) = JSONObject().put("kind", kind).put("title", "Entry $i").put("notes", words).put("amount", i * 10.5).put("date", 8.1e8 + i)
                            .put("extra", JSONObject().put("company", "hv_co").put("ref", "R-$i")).put("deleted", false)
                        for (i in 0 until 30_000) s.att["hv_a$i"] = Rec("hv_a$i", "", s.me, s.me, 1_780_000_000_000L + i, rec(i, "punch"), 8.1e8 + i)
                        for (i in 0 until 10_000) s.biz["hv_b$i"] = Rec("hv_b$i", "g_hv${i % 120}", s.me, s.me, 1_780_000_000_000L + i, rec(i, "case"), 8.1e8 + i)
                        for (i in 0 until 6_000) s.build["hv_u$i"] = Rec("hv_u$i", "", s.me, s.me, 1_780_000_000_000L + i, rec(i, "material"), 8.1e8 + i)
                        for (i in 0 until 6_000) s.fin["hv_f$i"] = Rec("hv_f$i", "", s.me, s.me, 1_780_000_000_000L + i, rec(i, "entry"), 8.1e8 + i)
                    }
                }
                val t0 = android.os.SystemClock.elapsedRealtime(); s.flush(); val saveMs = android.os.SystemClock.elapsedRealtime() - t0
                val f = File(a.filesDir, "data.json")
                val t1 = android.os.SystemClock.elapsedRealtime()
                val old = runCatching { JSONObject(f.readText()).length().toString() }.getOrElse { "FAILED " + it.javaClass.simpleName }
                val oldMs = android.os.SystemClock.elapsedRealtime() - t1
                // Copies for the screen: the old way (as text and back) against the new one, and whether they agree.
                val all = synchronized(s) { s.att.values.toList() + s.biz.values + s.build.values + s.fin.values + s.misc.values }
                val t2 = android.os.SystemClock.elapsedRealtime(); val oldCopies = all.map { JSONObject(it.p.toString()) }; val oldCopyMs = android.os.SystemClock.elapsedRealtime() - t2
                val t3 = android.os.SystemClock.elapsedRealtime(); val newCopies = all.map { JsonCopy.obj(it.p) }; val newCopyMs = android.os.SystemClock.elapsedRealtime() - t3
                fun shape(v: Any?): String = when (v) {
                    is JSONObject -> v.keys().asSequence().joinToString(",", "{", "}") { it + ":" + shape(v.opt(it)) }
                    is org.json.JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { shape(v.opt(it)) }
                    null -> "null"
                    else -> v.javaClass.simpleName + "=" + v
                }
                var differ = 0; var firstDiff = ""
                for (i in all.indices) if (shape(oldCopies[i]) != shape(newCopies[i])) { differ++; if (firstDiff.isEmpty()) firstDiff = shape(oldCopies[i]).take(200) + " <> " + shape(newCopies[i]).take(200) }
                val t4 = android.os.SystemClock.elapsedRealtime(); s.setPref("probe.touch", t4.toString()); s.flush(); val save2Ms = android.os.SystemClock.elapsedRealtime() - t4
                val line = "HEAVY file=${f.length() / 1_048_576}MB save=${saveMs}ms save_again=${save2Ms}ms old_way_of_reading=${oldMs}ms($old) ${counts(s)} messages=${synchronized(s) { s.msgs.size }}" +
                    " | copies of ${all.size} records: old=${oldCopyMs}ms new=${newCopyMs}ms differ=$differ $firstDiff | reads so far: " + s.readStatsLine()
                note(line); File(dir, "probe_heavy.txt").writeText(line)
            }.onFailure { note("HEAVY FAIL $it"); runCatching { File(dir, "probe_heavy.txt").writeText("HEAVY FAIL $it") } }
        }.start()
    }

    /** How much is in the store: compared before the app is closed and after it is opened again. */
    fun counts(s: Store): String = synchronized(s) { "records=${s.biz.size} attendance=${s.att.size} tasks=${s.tasks.size} chats=${s.convs.size}" }

    fun note(s: String) { Log.i("PROBE", s) }
    fun mark(i: Int, name: String) { note("STEP $i $name"); runCatching { File(dir, "probe_step.txt").writeText("$i $name") } }
    /** True once the script outside has taken its picture of step [i]. */
    fun pictured(i: Int): Boolean = runCatching { File(dir, "probe_ack.txt").readText().trim().toInt() >= i }.getOrDefault(false)

    /** Sample records, made with the app's own saving code (so that code is exercised too). Once per install. */
    fun seed(app: AppState) {
        this.app = app
        val s = app.store; val sync = app.sync
        if (s.pref("probe.seeded") == "1") return
        fun part(name: String, f: () -> Unit) { runCatching(f).onFailure { note("SEED FAIL $name: $it") }.onSuccess { note("seed ok $name") } }
        val day = 86_400.0
        part("law pro on") { LawPro.set(s, true) }
        part("demo records") { BizSpecs.all.forEach { spec -> runCatching { BizDemo.create(sync, spec) }.onFailure { note("SEED FAIL demo ${spec.module}: $it") } } }
        part("law") {
            fun add(kind: String, parent: String, title: String, status: String, f: JSONObject.() -> Unit = {}): String {
                val p = Biz.new("legal", kind, parent).put("title", title).put("status", status).apply(f)
                sync.saveBiz(p, ""); return p.getString("id")
            }
            val m = add("case", "", "Patil vs. Shinde", "Pending") {
                put("subtitle", "Civil Court Thane, RCS 123/2025")
                put("extra", JSONObject().put("Case number", "RCS 123/2025").put("Court / bench", "Civil Court, Thane").put("Advocate in charge", "Adv. Kulkarni").put("We appear for", "Plaintiff"))
            }
            add("hearing", m, "Evidence", "Upcoming") { put("date", SwiftDate.now() + day) }
            add("hearing", m, "Framing of issues", "Upcoming") { put("date", SwiftDate.now() - 2 * day) }
            add("deadline", m, "File written statement", "Open") { put("due", SwiftDate.now() + 3 * day) }
            add("order", m, "Interim stay granted", "Stay") { put("date", SwiftDate.now() - 10 * day) }
            add("fee", m, "Appearance fee", "Due") { put("amount", 5000.0); put("due", SwiftDate.now() + 7 * day) }
            val d = add("case", "", "Old matter (closed)", "Disposed") { put("subtitle", "High Court, WP 77/2023") }
            add("hearing", d, "Final arguments", "Done") { put("date", SwiftDate.now() - 200 * day) }
        }
        part("company") {
            val id = sync.attCreateCompany("Sunrise Traders", 570, 1110, listOf(1))
            val c = s.attRec(id) ?: error("company not saved")
            sync.attSaveMember(c, null, AttData.member(s.me, "Asha", "Probe", ""))
            sync.attSaveMember(c, null, AttData.member("", "Meera", "Joshi", "9800000001"))
            sync.attSaveMember(c, null, AttData.member("", "Ravi", "Kulkarni", "9800000002"))
            s.setPref("activeCompanyID", id)
        }
        part("task") {
            val self = "s_" + s.me
            synchronized(s) { s.convs.getOrPut(self) { Conv(self, "Notes to self", listOf(s.me)) } }
            sync.createTask(self, "Call the supplier", "Ask for the revised quote", emptyList(), System.currentTimeMillis() + 86_400_000L, 1, false)
            sync.createTask(self, "File GST return", "", emptyList(), System.currentTimeMillis() - 86_400_000L, 2, false)
        }
        // Samples for the design check: a store with items and a requirement, money entries, today's attendance.
        part("stock") {
            val sid = sync.bSave("store", null, "", "", "", "Active", BuildData.new(mapOf("name" to "Main godown")))
            fun item(name: String, unit: String, rate: String, qty: String, min: String) {
                val id = sync.bSave("material", null, "", sid, "", "", BuildData.new(mapOf("name" to name, "unit" to unit, "rate" to rate, "min" to min)))
                sync.bSave("move", null, "", sid, id, "", BuildData.new(mapOf("type" to "Received", "qty" to qty, "rate" to rate)))
            }
            item("Cement (OPC 53)", "bags", "380", "120", "50"); item("TMT steel 12 mm", "kg", "62", "40", "200"); item("River sand", "brass", "5200", "6", "2")
            s.buildList().firstOrNull { it.id == sid }?.let { st ->
                sync.reqRaise(st, null, BuildData.new(mapOf("name" to "Wall putty", "qty" to "25", "unit" to "bags", "priority" to "Urgent", "note" to "For the 3rd floor")))
            }
        }
        part("finance") {
            val now = System.currentTimeMillis(); val d = 86_400_000L
            sync.finSave(null, "personal", now - 2 * d, 45000.0, "in", "paid", "Salary", Fin.data(title = "Salary", party = "Sunrise Traders", note = "", mode = "Bank"))
            sync.finSave(null, "personal", now - d, 1800.0, "out", "paid", "Fuel", Fin.data(title = "Petrol", party = "HP pump", note = "", mode = "UPI"))
            sync.finSave(null, "personal", now, 12500.0, "out", "due", "Rent", Fin.data(title = "Office rent", party = "Mr. Desai", note = "", mode = "Bank"))
            sync.finSave(null, "personal", now, 3200.0, "in", "paid", "Sales", Fin.data(title = "Sale · bill 12", party = "Walk-in", note = "", mode = "Cash"))
        }
        part("attendance day") {
            val c = s.attList().firstOrNull { it.ak == "company" && !it.deleted } ?: error("no company")
            val people = s.attList().filter { it.ak == "member" && it.s("companyID") == c.id && !it.deleted }
            people.getOrNull(0)?.let { sync.attSaveEntry(c, it, null, System.currentTimeMillis(), "present") }
            people.getOrNull(1)?.let { sync.attSaveEntry(c, it, null, System.currentTimeMillis(), "late") }
        }
        // Samples for the remaining modules, so their screens are seen with content (and photographed for the guide).
        val self = "s_" + s.me
        val now = System.currentTimeMillis(); val dms = 86_400_000L
        part("people and chats") {
            fun person(id: String, name: String) { synchronized(s) { s.contacts[id] = Contact(id, name, E2E.publicKey(E2E.newIdentity())) } }
            person("probe_rahul", "Rahul Patil"); person("probe_meera", "Meera Joshi")
            val d = sync.directID(s.me, "probe_rahul")
            synchronized(s) {
                s.convs[d] = Conv(d, "Rahul Patil", listOf(s.me, "probe_rahul"), updated = now)
                listOf("probe_rahul" to "Good morning. Cement for the 3rd floor reached the site.", s.me to "Good. Send me the delivery challan photo.",
                    "probe_rahul" to "Sent. 120 bags, checked and stacked.", s.me to "Thanks 👍 I have updated the stock.").forEachIndexed { i, (from, text) ->
                    s.msgs.add(Msg("probe_m$i", d, from, text, now - (40 - i * 9) * 60_000L)) }
            }
            val g = "g_probe_team"          // made on this phone only (the real "new group" needs the internet)
            synchronized(s) {
                s.setConvKey(g, 1, E2E.newKey())
                s.convs[g] = Conv(g, "Sunrise team", listOf(s.me, "probe_rahul", "probe_meera"), keyVersion = 1, updated = now - 15 * 60_000L, owner = s.me)
                s.msgs.add(Msg("probe_g1", g, "probe_meera", "Attendance sheet for November is ready.", now - 15 * 60_000L))
                s.msgs.add(Msg("probe_g2", g, s.me, "Thanks Meera. Please share the PDF here.", now - 12 * 60_000L))
            }
        }
        part("crm") {
            fun lead(name: String, company: String, value: Double, stage: String, source: String) =
                newLead("", "").put("name", name).put("company", company).put("phone", "9800000011").put("dealValue", value).put("stage", stage).put("source", source)
                    .put("nextFollowUp", SwiftDate.from(now + 2 * dms)).also { sync.crmSaveLead(it) }.getString("id")
            val first = lead("Sharma Builders", "Sharma Builders Pvt Ltd", 250000.0, "proposal", "Referral")
            lead("Green Valley School", "Green Valley Trust", 80000.0, "new", "Website"); lead("Dr. Kulkarni Clinic", "Kulkarni Clinic", 45000.0, "contacted", "Walk-in")
            sync.misc("crml", first)?.let { l -> sync.crmSaveActivity(l, "call", "Intro call", "Wants a quote for 40 chairs and 10 tables", 0.0); sync.crmSaveActivity(l, "quote", "Quote 1", "40 chairs, 10 tables", 250000.0) }
        }
        part("society") {
            val id = sync.socCreate("Sunrise Heights", "Dombivli East", emptyList(), 2500.0, personal = true)
            sync.misc("soc", id)?.let { soc ->
                sync.socSaveUnit(soc, null, unitData("A", "101", "", "Mr. Joshi", "9800000021", 2500.0))
                sync.socSaveUnit(soc, null, unitData("A", "102", "", "Mrs. Naik", "9800000022", 2500.0))
                sync.socSaveUnit(soc, null, unitData("B", "201", "", "Mr. Shaikh", "9800000023", 3000.0))
                sync.socNotice(soc, "Water tank cleaning on Sunday", "No water from 10 am to 1 pm.")
                s.miscList("soc").firstOrNull { it.s("kind") == "unit" && !it.deleted }?.let { u -> sync.socComplaint(soc, u.id, "Lift not working", "Lift", "Stuck on the 2nd floor since morning") }
                sync.socGenerateBills(soc)
            }
        }
        part("gym") {
            synchronized(s) { s.convs.getOrPut(self) { Conv(self, "Notes to self", listOf(s.me)) } }
            sync.gymSaveMember(self, null, "Asha Probe", "Me", "", "Run 5 km without stopping", "Coach Raj", 1500.0, null)
            s.miscList("gymm").firstOrNull { !it.deleted }?.let { m ->
                sync.gymSession(m, now - dms, "Legs + 20 min run", "Felt strong"); sync.gymSession(m, now - 3 * dms, "Upper body", "")
                sync.gymPayment(m, "Monthly fee", 1500.0, "UPI", 0, ""); sync.gymPlan(m, "Fit Zone", "3 months", now - 10 * dms, now + 80 * dms, 4500.0)
            }
        }
        part("builder") {
            val pid = sync.bCreateProject("", mapOf("name" to "Skyline Residency", "city" to "Kalyan West", "address" to "Near the station, Kalyan West"), emptyList(), emptyList())
            runCatching { sync.bSave("building", null, "", pid, "", "", BuildData.new(mapOf("name" to "Wing A", "floors" to "7"))) }
            runCatching { sync.bSave("party", null, "", pid, "", "", BuildData.new(mapOf("name" to "Shree Steel Traders", "phone" to "9800000031"))) }
        }
        part("care") {
            sync.saveCareProfile(self, null, "Aai", "Mother", "", "", "", "Asha · 9800000001", "")
            s.miscList("care").firstOrNull { !it.deleted }?.let { sync.saveMedicine(it, null, "Vitamin D", "1 tablet", "Tablet", listOf(9 * 60), "After breakfast") }
        }
        part("meeting and event") {
            sync.saveMeeting(self, newMeeting("Weekly review", now + dms, now + dms + 3_600_000L, false, "", "Office, 2nd floor", listOf("Sales this week", "Stock position", "Pending approvals"), listOf(s.me)))
            sync.saveEvent(self, null, "Team lunch", "Hotel Sai, Dombivli", now + 3 * dms, now + 3 * dms + 7_200_000L, "Everyone is invited")
        }
        // Samples for the three things added on 10 Dec 2026: a trail connection (to disconnect) and a work of mine
        // on today's roster (to punch in on).
        part("trail and roster") {
            val ts = s.taskList()
            if (ts.size >= 2) sync.trailConnect("task:" + ts[0].id, ts[0].title, "task:" + ts[1].id, ts[1].title, ts[0].conv.orEmpty())
            val c = s.attList().firstOrNull { it.ak == "company" && !it.deleted } ?: error("no company")
            val me = s.attList().firstOrNull { it.ak == "member" && it.s("companyID") == c.id && it.d.optString("userID") == s.me && !it.deleted } ?: error("no member")
            sync.rosterSave(c, me.id, AttData.key(System.currentTimeMillis()), null,
                Roster.data().put("userID", s.me).put("name", "Asha Probe").put("start", 600).put("end", 720).put("title", "Site visit Kalyan").put("tag", "Field").put("byName", "Asha Probe"))
        }
        s.setPref("probe.seeded", "1")
    }

    fun pageToOpen(): Page? = when (page) {
        "legal" -> Page.BizModule("legal"); "lawdiary" -> Page.LawDiary; "finance" -> Page.Finance; "tasks" -> Page.TasksPage
        "khata" -> Page.BizModule("khata"); "archive" -> Page.Archive
        "attendance" -> Page.Attendance; "stock" -> Page.Stock; "crm" -> Page.CRM; "societies" -> Page.Societies; "builder" -> Page.Builder
        "gym" -> Page.Gym; "meetings" -> Page.Meetings; "events" -> Page.Events; "care" -> Page.Care; "hr" -> Page.HR; "roster" -> Page.Roster
        "procurement" -> Page.BizModule("procurement"); "vendors" -> Page.BizModule("vendors"); "profile" -> Page.Profile; "chats" -> null
        "company" -> app?.store?.attList()?.firstOrNull { it.ak == "company" && !it.deleted }?.let { Page.AttCompany(it.id) }
        // Rooms with a sample person (26 Dec 2026): the rules, report and block, and the Play Store pictures.
        "room" -> { app?.let { seedRoom(it.store) }; Page.Room(Rooms.countryRooms.first()) }
        "roomdm" -> { app?.let { seedRoom(it.store) }; Page.RoomDM("country-in", "rp_kiran") }
        "roomlist" -> { app?.let { seedRoom(it.store) }; Page.RoomsPage }
        "store" -> Page.ModuleStore; "myday" -> Page.MyDay; "hub" -> null; "kids" -> Page.BizModule("kids"); "clinic" -> Page.BizModule("clinic"); "doctor" -> Page.Doctor
        "team" -> Page.Chat("g_probe_team"); "today" -> Page.Today; "appearance" -> Page.Appearance
        "chat" -> app?.store?.let { st -> st.convs[app!!.sync.directID(st.me, "probe_rahul")]?.let { Page.Chat(it.id) } }
        else -> null
    }
    private var app: AppState? = null

    /** Sample people for one room, made on this phone only. */
    private fun seedRoom(s: Store) = synchronized(s) {
        fun o(k: String) = s.rooms.optJSONObject(k) ?: JSONObject().also { s.rooms.put(k, it) }
        val r = "country-in"
        if (!o("joined").has(r)) o("joined").put(r, JSONObject().put("id", "rp_me").put("alias", "Blue Kite").put("gender", "Female"))
        Rooms.countryRooms.first().let { o("rooms").put(r, JSONObject().put("name", it.name).put("about", it.about).put("owner", "")) }
        listOf("rp_kiran" to "River Song", "rp_dev" to "Morning Tea", "rp_me" to "Blue Kite").forEach { (id, n) ->
            o("members").put(id, JSONObject().put("room", r).put("alias", n).put("gender", if (id == "rp_dev") "Male" else "Female").put("key", E2E.publicKey(E2E.newIdentity()))) }
        val now = System.currentTimeMillis()
        o("dms").put("$r|rp_kiran", org.json.JSONArray().put(JSONObject().put("id", "rd1").put("s", "rp_kiran").put("r", "rp_me").put("k", 0).put("t", "Hello! Which city are you from?").put("at", now - 60_000)))
        s.save()
    }
    val roomSample: List<Rooms.RMsg> get() { val now = System.currentTimeMillis()
        return listOf("rp_dev" to "Good morning everyone ☀️", "rp_kiran" to "Morning! Has anyone tried the new metro line?", "rp_me" to "Yes, it saves me 40 minutes every day.", "rp_dev" to "Same here, very clean too.")
            .mapIndexed { i, (who, t) -> Rooms.RMsg("rs$i", "country-in", who, "all", 0, t, now - (5 - i) * 60_000L, if (who == "rp_me") "probe_me" else "u_$who") } }

    /** Every screen that can be opened without a second person: name → screen (null = the tabs). */
    fun steps(app: AppState): List<Pair<String, Page?>> {
        val s = app.store
        val out = mutableListOf<Pair<String, Page?>>()
        (0..4).forEach { out += "tab$it" to null }
        out += listOf("modules" to Page.Modules, "tasks" to Page.TasksPage, "attendance" to Page.Attendance, "finance" to Page.Finance,
            "views" to Page.Views, "events" to Page.Events, "meetings" to Page.Meetings, "doctor" to Page.Doctor, "survey" to Page.Survey,
            "wallet" to Page.Wallet, "mind" to Page.Mind, "myday" to Page.MyDay, "safety" to Page.Safety, "care" to Page.Care, "crm" to Page.CRM,
            "societies" to Page.Societies, "gym" to Page.Gym, "module store" to Page.ModuleStore, "builder" to Page.Builder, "stock" to Page.Stock,
            "hr" to Page.HR, "roster" to Page.Roster, "archive" to Page.Archive, "law diary" to Page.LawDiary, "portfolio" to Page.Portfolio,
            "companies" to Page.Companies, "fsi" to Page.FSI, "rewards" to Page.Rewards, "rooms" to Page.RoomsPage, "profile" to Page.Profile,
            "new group" to Page.NewGroup, "broadcast" to Page.Broadcast, "appearance" to Page.Appearance, "bottom bar" to Page.BottomBar,
            "privacy" to Page.Privacy, "bubble colour" to Page.BubbleColor, "help" to Page.Help, "backup" to Page.BackupPage,
            "module request" to Page.ModuleRequest, "fight" to Page.Fight, "nearby" to Page.Nearby, "today" to Page.Today, "album" to Page.Album("probe-album", "", "Sample"))
        BizSpecs.all.forEach { spec ->
            out += ("module " + spec.module) to Page.BizModule(spec.module)
            s.bizList(spec.module).filter { it.parentID.isEmpty() && !it.deleted }.maxByOrNull { it.created }?.let { out += ("record " + spec.module) to Page.BizParent(spec.module, it.id) }
        }
        s.bizList("legal").firstOrNull { it.s("title") == "Patil vs. Shinde" }?.let { out += "law matter" to Page.BizParent("legal", it.id) }
        s.attList().firstOrNull { it.ak == "company" && !it.deleted }?.let { c ->
            out += "attendance company" to Page.AttCompany(c.id)
            out += "company profile" to Page.CompanyProfile(c.id)
            s.attList().firstOrNull { it.ak == "member" && it.s("companyID") == c.id && !it.deleted }?.let { m -> out += "hr file" to Page.HRFile(c.id, m.id, true) }
            out += "kiosk" to Page.Kiosk(c.id)
        }
        s.buildList().firstOrNull { it.s("kind") == "req" && !it.deleted }?.let { out += "requirement" to Page.Req(it.id) }
        s.taskList().firstOrNull()?.let { out += "task" to Page.Task(it.id) }
        (s.convs[app.sync.directID(s.me, "probe_rahul")] ?: s.convList().firstOrNull())?.let { out += "chat" to Page.Chat(it.id) }
        s.convList().firstOrNull { it.isGroup }?.let { out += "group info" to Page.GroupInfo(it.id) }
        s.miscList("crml").filter { !it.deleted }.maxByOrNull { it.p.optDouble("dealValue", 0.0) }?.let { out += "crm lead" to Page.Lead(it.id) }
        s.miscList("soc").firstOrNull { it.s("kind") == "society" && !it.deleted }?.let { out += "society" to Page.Society(it.id) }
        s.miscList("gymm").firstOrNull { !it.deleted }?.let { out += "gym person" to Page.GymMember(it.id) }
        s.buildList().firstOrNull { it.s("kind") == "project" && !it.deleted }?.let { out += "building project" to Page.BuildProject(it.id) }
        s.miscList("meet").firstOrNull { !it.deleted }?.let { out += "meeting" to Page.MeetingPage(it.id) }
        if (only.isNotEmpty()) return out.filter { it.first.replace(' ', '_') in only }
        return out
    }
}
