package com.jondhale.iteam

import org.json.JSONArray
import org.json.JSONObject

/*
 * Schools & institutes (19 Dec 2026, same rules on iPhone, Android and PC).
 *
 * A school / college is a company with a "school" block in its profile (any existing company can be turned into one):
 *   school = { type, board, university, examBody, affiliation, address, principal, phone, year,
 *              teacherFields: [student details a class teacher may fill],
 *              classes: [ { id, name (8th, FE, 2nd year…), div, teacherID, teacherName, convID (owner + class teacher group),
 *                           room, capacity, subjects, roster (text timetable), fees: [ { head, amount, due (dd-mm-yyyy or "") } ] } ] }
 *
 * A student is an Admissions record whose extras carry "company" (the institute), "Class ID", "Standard / year" and "Division".
 *  - Enquiry: also a lead in Sales (CRM) for that company.
 *  - Admitted: the class fees become Due fee records, the class teacher is set, and the records move into the class group,
 *    so the class teacher sees and fills them.
 *  - Parents / guardians / the student on iTeam ("Family (iTeam)" + the linked person) get a copy in their direct chat
 *    ("mirror"); only the linked person can answer (homework, documents) — staff-only teacher notes never go to them.
 */
object SchoolSetup {
    const val CLASS_ID = "Class ID"
    const val CLASS_TEACHER = "Class teacher"
    const val FAMILY = "Family (iTeam)"
    const val LEAD = "CRM lead"
    const val CLASS_FEE = "Class fee"
    val instituteTypes = School.types
    val defaultTeacherFields = listOf("Roll no.", "Division", "Blood group", "Special notes (medical, allergy)", "Emergency contact name",
        "Emergency contact phone", "Emergency relation", "Transport (bus route)")

    fun of(company: JSONObject?): JSONObject? = company?.optJSONObject("school")
    fun classes(s: JSONObject?): List<JSONObject> = s?.optJSONArray("classes")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
    fun cls(s: JSONObject?, id: String): JSONObject? = classes(s).firstOrNull { it.optString("id") == id }
    fun label(c: JSONObject) = c.optString("name") + c.optString("div").let { if (it.isBlank()) "" else " – $it" }
    fun fees(c: JSONObject?): List<JSONObject> = c?.optJSONArray("fees")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
    fun total(c: JSONObject?) = fees(c).sumOf { it.optDouble("amount", 0.0).let { v -> if (v.isNaN()) 0.0 else v } }
    fun teacherFields(s: JSONObject?): List<String> = s?.optJSONArray("teacherFields")?.strings()?.takeIf { s.has("teacherFields") } ?: defaultTeacherFields
    fun newClass(name: String, div: String) = JSONObject().put("id", "cl_" + newID()).put("name", name).put("div", div).put("teacherID", "").put("teacherName", "")
        .put("convID", "").put("room", "").put("capacity", "").put("subjects", "").put("roster", "").put("fees", JSONArray())
    fun newSchool(type: String) = JSONObject().put("type", type).put("board", "").put("university", "").put("examBody", "").put("affiliation", "")
        .put("address", "").put("principal", "").put("phone", "").put("year", "").put("teacherFields", JSONArray(defaultTeacherFields)).put("classes", JSONArray())
    fun family(r: Rec): List<String> = (r.extra(FAMILY).split(",").map { it.trim() } + r.subjectID).filter { it.isNotEmpty() }.distinct()
    /** "Name, Name" for the people's ids. */
    fun familyNames(store: Store, r: Rec) = family(r).joinToString { store.name(it) }
}

/** Companies that are schools or institutes: (company record, its school block). */
fun Sync.schoolInstitutes(): List<Pair<Rec, JSONObject>> =
    store.attList().filter { it.ak == "company" && !it.deleted && it.d.optBoolean("archived") != true }.mapNotNull { c -> SchoolSetup.of(c.d)?.let { c to it } }.sortedBy { it.first.d.optString("name") }

/** Owner or admin of the school (they fill everything; a class teacher only fills the chosen details). */
fun Sync.schoolIsAdmin(companyID: String): Boolean = companyID.isEmpty() || attCompany(companyID)?.let { isStaff(it, me) } == true

/** May I change every detail of this student (else only the teacher fields)? */
fun Sync.schoolCanEditAll(student: Rec?): Boolean = student == null || student.owner == me || schoolIsAdmin(student.extra("company"))

/** Saves a school's set-up into its company (turning a company into a school), and makes a group for each class with
 *  its class teacher so the students' records reach them. */
fun Sync.schoolSaveSetup(company: Rec, school: JSONObject) {
    val d = JSONObject(company.d.toString())
    val classes = SchoolSetup.classes(school)
    classes.forEach { c ->
        val t = c.optString("teacherID")
        if (t.isEmpty() || t == me) return@forEach
        val g = store.conv(c.optString("convID"))
        if (g == null || g.left) {
            val admins = (listOf(d.optString("ownerID")) + (d.optJSONArray("admins")?.strings() ?: emptyList())).filter { it.isNotEmpty() && it != me }
            c.put("convID", runCatching { createGroup("${SchoolSetup.label(c)} · ${d.optString("name")}", listOf(t) + admins) }.getOrDefault(""))
        } else if (t !in g.members && g.canManage(me)) runCatching { addMembers(g.id, listOf(t)) }
    }
    d.put("school", JSONObject(school.toString()).put("classes", JSONArray(classes)))
    val links = (d.optJSONArray("links")?.strings() ?: emptyList()).toMutableSet().apply { add("admissions") }
    d.put("links", JSONArray(links.toList()))
    attSaveCompany(company, d)
}

/** A new school, college or institute (a new company with the school block). */
fun Sync.schoolCreate(name: String, school: JSONObject): String {
    val id = attCreateCompany(name, 9 * 60, 17 * 60, listOf(1))
    store.attRec(id)?.let { schoolSaveSetup(it, school) }
    return id
}

/** The chat a student's records live in: their class group when the class has one, else the linked person's direct chat. */
fun Sync.schoolConv(student: JSONObject, fallback: String): String {
    val x = student.optJSONObject("extra") ?: return fallback
    val cls = SchoolSetup.cls(SchoolSetup.of(attCompany(x.optString("company"))), x.optString(SchoolSetup.CLASS_ID))
    val g = cls?.optString("convID")?.let { store.conv(it) }
    return if (g != null && !g.left) g.id else fallback
}

/** Copies of a student's record go to the family's direct chats (never a staff-only teacher's note). */
internal fun Sync.schoolMirror(p: JSONObject, convID: String) {
    if (p.optString("module") != "admissions" || p.optBoolean("mirror")) return
    if (p.optString("kind") == "teachernote" && p.optString("subtitle") == School.STAFF_ONLY) return
    val c = store.conv(convID) ?: return
    if (!c.isGroup) return
    val student = if (p.optString("parentID").isEmpty()) store.bizRec(p.optString("id")) else store.bizRec(p.optString("parentID"))
    val fam = student?.let { SchoolSetup.family(it) } ?: return
    val q = JSONObject(p.toString()).put("mirror", true)
    fam.filter { it != me && it !in c.members && store.contacts[it] != null }.forEach { u ->
        val d = directID(me, u)
        synchronized(store) { store.convs.getOrPut(d) { Conv(d, store.name(u), listOf(me, u), updated = System.currentTimeMillis()) } }
        runCatching { send(d, ev("biz", q), loud = false) }
    }
}

/** When a student is admitted: the class fees become Due fees, the class teacher is noted, and the record moves into the
 *  class group. An enquiry also becomes a lead in Sales (CRM). */
internal fun Sync.schoolStudentChanged(p: JSONObject, existing: Rec?) {
    if (p.optString("module") != "admissions" || p.optString("kind") != "applicant" || p.optBoolean("deleted") || p.optBoolean("mirror")) return
    val x = p.optJSONObject("extra") ?: JSONObject()
    val companyID = x.optString("company")
    val school = SchoolSetup.of(attCompany(companyID))
    val student = store.bizRec(p.optString("id")) ?: return
    // Enquiry → a lead in Sales for the same company (once).
    if (p.optString("status") == "Enquiry" && existing == null && x.optString(SchoolSetup.LEAD).isEmpty() && companyID.isNotEmpty() && schoolIsAdmin(companyID)) {
        val lead = newLead(companyID, "").put("name", p.optString("title")).put("phone", p.optString("phone")).put("source", x.optString("Source (walk-in, website, referral)").ifEmpty { "Admission enquiry" })
            .put("notes", "Admission enquiry — " + listOf(x.optString("Standard / year"), p.optString("subtitle")).filter { it.isNotEmpty() }.joinToString(" · "))
        runCatching { crmSaveLead(lead) }
        val q = JSONObject(student.p.toString()); q.put("extra", (q.optJSONObject("extra") ?: JSONObject()).put(SchoolSetup.LEAD, lead.optString("id")))
        saveBiz(q, student.conv)
        return
    }
    val admittedNow = p.optString("status") in listOf("Admitted", "Studying") && existing?.status !in listOf("Admitted", "Studying")
    if (!admittedNow || school == null || !schoolIsAdmin(companyID)) return
    val cls = SchoolSetup.cls(school, x.optString(SchoolSetup.CLASS_ID))
    // The CRM lead is won.
    x.optString(SchoolSetup.LEAD).takeIf { it.isNotEmpty() }?.let { l -> store.miscList("crml").firstOrNull { it.id == l }?.let { runCatching { crmSetStage(it, "won") } } }
    if (cls == null) return
    val conv = cls.optString("convID").let { store.conv(it) }?.takeIf { !it.left }?.id ?: student.conv
    val q = JSONObject(student.p.toString())
    val qx = (q.optJSONObject("extra") ?: JSONObject()).put(SchoolSetup.CLASS_TEACHER, cls.optString("teacherName"))
    if (qx.optString("Standard / year").isEmpty()) qx.put("Standard / year", cls.optString("name"))
    if (qx.optString("Division").isEmpty() && cls.optString("div").isNotEmpty()) qx.put("Division", cls.optString("div"))
    listOf("board" to "Board / university", "affiliation" to "Affiliated to", "examBody" to "Examining body", "year" to "Academic year").forEach { (k, e) ->
        if (qx.optString(e).isEmpty() && school.optString(k).isNotEmpty()) qx.put(e, school.optString(k)) }
    q.put("extra", qx)
    val moved = conv != student.conv
    saveBiz(q, conv)
    val kids = store.bizList("admissions").filter { it.parentID == student.id && !it.deleted }
    if (moved) kids.forEach { k -> saveBiz(JSONObject(k.p.toString()), conv) }
    if (kids.none { it.kind == "fee" && it.s("notes").contains(SchoolSetup.CLASS_FEE) }) SchoolSetup.fees(cls).forEach { f ->
        val amt = f.optDouble("amount", 0.0); if (amt.isNaN() || amt <= 0) return@forEach
        val due = f.optString("due").let { s -> runCatching { java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).apply { isLenient = false }.parse(s)?.time }.getOrNull() } ?: System.currentTimeMillis()
        val fee = Biz.new("admissions", "fee", student.id).put("subjectID", student.subjectID).put("subtitle", f.optString("head")).put("title", (school.optString("year").ifEmpty { SchoolSetup.label(cls) }))
            .put("amount", amt).put("due", SwiftDate.from(due)).put("status", "Due").put("notes", SchoolSetup.CLASS_FEE + " · " + SchoolSetup.label(cls))
        saveBiz(fee, conv)
    }
}

/*
 * 19 Dec 2026 — leaving certificate, ID card and custom fields (same rules on iPhone, Android and PC).
 *  - Custom fields: the school adds its own student details ("studentFields") and fee details ("feeFields") in its
 *    set-up; they show on every student / fee form and are kept in the record's extras under that name.
 *  - Leaving certificate: numbered by the iTeam server (series "LC", one counter per school, never repeated), issued
 *    once by the owner; the number, date and details are kept on the student and locked. Anyone else (and the owner
 *    again) prints a DUPLICATE COPY. The student's status becomes "Left / TC issued".
 */
object SchoolDocs {
    const val LC_NO = "LC no."
    const val LC_DATE = "LC date"
    val lcFields = listOf("Date of leaving", "Reason for leaving", "Progress", "Conduct", "Last class attended", "Whether qualified for promotion", "Remarks")
    val idFields = listOf("Standard / year", "Division", "Roll no.", "GR no.", "Date of birth", "Blood group", "Father's phone", "Mother's phone", "Address", "Transport (bus route)")
    fun studentFields(s: JSONObject?): List<String> = s?.optJSONArray("studentFields")?.strings()?.filter { it.isNotBlank() } ?: emptyList()
    fun feeFields(s: JSONObject?): List<String> = s?.optJSONArray("feeFields")?.strings()?.filter { it.isNotBlank() } ?: emptyList()
    fun lines(text: String): List<String> = text.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** The leaving certificate as label → value rows (for the PDF on every platform). */
    fun lcRows(student: Rec, schoolName: String): List<Pair<String, String>> {
        val x = { k: String -> student.extra(k) }
        return listOf("Name of the student" to student.title, "Mother's name" to x("Mother's name"), "Father's name" to x("Father's name"),
            "GR no." to x("GR no."), "Govt ID (APAAR / PEN / Saral)" to x("Govt ID (APAAR / PEN / Saral)"), "Date of birth" to x("Date of birth"),
            "Gender" to x("Gender"), "Category" to x("Category"), "Previous school / college" to x("Previous school / college"),
            "Board / university" to x("Board / university"), "Last class attended" to x("Last class attended").ifEmpty { x("Standard / year") },
            "Date of leaving" to x("Date of leaving"), "Reason for leaving" to x("Reason for leaving"), "Progress" to x("Progress"),
            "Conduct" to x("Conduct"), "Whether qualified for promotion" to x("Whether qualified for promotion"), "Remarks" to x("Remarks"))
            .filter { it.second.isNotBlank() } + listOf("Certified that the above information is in accordance with the school register of $schoolName." to "")
    }
}

/** Who issues originals for this student: the school's owner. */
fun Sync.schoolOwner(student: Rec): String = attCompany(student.extra("company"))?.optString("ownerID").orEmpty().ifEmpty { student.owner }

/** Issues the leaving certificate (or returns the one issued before, as a duplicate): Pair(saved student, duplicate).
 *  Throws VoucherRefused when I am not the owner or the server can't be reached. */
fun Sync.issueLC(student: Rec, details: Map<String, String>): Pair<Rec, Boolean> {
    if (student.extra(SchoolDocs.LC_NO).isNotEmpty()) return student to true
    if (schoolOwner(student) != me) throw VoucherRefused("Only the school's owner (${store.name(schoolOwner(student))}) can issue the original leaving certificate. Once it is issued, you can print a copy.")
    val company = student.extra("company").ifEmpty { "personal" }
    val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    val floor = store.bizList("admissions").filter { it.extra("company") == student.extra("company") }
        .mapNotNull { it.extra(SchoolDocs.LC_NO).substringAfterLast('-').toIntOrNull() }.maxOrNull() ?: 0
    val n = docNumber(company, "LC|$year", floor.toLong())
    val no = "LC-$year-" + n.toString().padStart(4, '0')
    val q = JSONObject(student.p.toString())
    val x = q.optJSONObject("extra") ?: JSONObject()
    details.forEach { (k, v) -> if (v.isNotBlank()) x.put(k, v.trim()) }
    x.put(SchoolDocs.LC_NO, no).put(SchoolDocs.LC_DATE, java.text.SimpleDateFormat("dd-MM-yyyy", java.util.Locale.US).format(java.util.Date()))
    q.put("extra", x).put("status", "Left / TC issued")
    saveBiz(q, student.conv)
    return (store.bizRec(student.id) ?: student) to false
}
