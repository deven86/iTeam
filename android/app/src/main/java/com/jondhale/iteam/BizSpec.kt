package com.jondhale.iteam

// Generated from the iPhone's BizSpecs.swift — the shared record engine (Khata, Tuition, Rent, Legal, Clinic, Bills, Kids, Travel, Pet Care, Admissions, Vendors, Procurement, My Home, Research, Farm, Lost & Found, Grievances).

enum class BK { title, subtitle, phone, amount, date, due, status, notes }

/** Field. `label` is shown translated (tr); the English text stays the key. */
class BF(val key: BK, label: String, val options: List<String> = emptyList()) { private val en = label; val label: String get() = tr(en) }

class BizKind(val id: String, label: String, plural: String, val icon: String, val fields: List<BF>,
                   val statuses: List<String> = emptyList(), val doneStatuses: List<String> = emptyList(), val linkable: Boolean = false,
                   val sign: Int = 0, val countWhen: String? = null, val clientCanAdd: Boolean = false, val clientAnswers: Boolean = false,
                   val extras: List<String> = emptyList()) {
    private val enLabel = label; private val enPlural = plural
    val label: String get() = tr(enLabel)
    val plural: String get() = tr(enPlural)
    fun has(k: BK) = fields.any { it.key == k }
    fun label(k: BK) = fields.firstOrNull { it.key == k }?.label
    fun withFields(f: List<BF>) = BizKind(id, enLabel, enPlural, icon, f, statuses, doneStatuses, linkable, sign, countWhen, clientCanAdd, clientAnswers, extras)
    fun withExtras(x: List<String>) = BizKind(id, enLabel, enPlural, icon, fields, statuses, doneStatuses, linkable, sign, countWhen, clientCanAdd, clientAnswers, x)
}

/** Law Pro: a switch on the Legal home. Off = the simple module; on = matter sheet, deadlines, orders, cause list, company view. */
object LawPro {
    @Volatile var on = false
    val sheet = listOf("Case type", "Case number", "CNR number", "Court / bench", "Judge", "Petitioner / plaintiff", "Respondent / defendant",
        "We appear for", "Opposite advocate", "Acts & sections", "Filing date", "Advocate in charge", ON_RECORD)
    /** 21 Dec 2026: the advocate on record or counsel, on a matter I keep as the CLIENT. Fee receipts are in this name. */
    const val ON_RECORD = "Advocate on record / counsel"
    /** I keep this matter myself but I am the client in it: its fee receipts are in the advocate's name, not mine. */
    fun ownClient(store: Store, m: Rec) = m.owner == store.me && (m.subjectID.isEmpty() || m.subjectID == store.me) &&
        (m.extra(ON_RECORD).isNotEmpty() || store.pref("biz.role.legal") == "client")
    fun advocateOf(m: Rec) = m.extra(ON_RECORD).ifEmpty { m.extra("Advocate in charge") }.ifEmpty { "______________________" }
    fun load(store: Store) { on = store.pref("legal.pro") == "1" }
    fun set(store: Store, v: Boolean) { on = v; store.setPref("legal.pro", if (v) "1" else "0") }
}

class BizSpec(val module: String, val tab: String, title: String, val icon: String, val colors: List<Long>, val parent: BizKind?,
                   children: List<BizKind>, balanceLabel: String, clientWord: String, val paid: Boolean = true) {
    /** Every module with a parent record gets Comments as its last section (owner, team and the linked client can comment). */
    val children: List<BizKind> = if (parent == null || children.any { it.id == "comment" }) children else children + BizKind(id = "comment", label = "Comment", plural = "Comments", icon = "bubble.left.and.bubble.right",
        fields = listOf(BF(key = BK.title, label = "Comment"), BF(key = BK.date, label = "Date")), clientCanAdd = true)
    private val enTitle = title; private val enBalance = balanceLabel; private val enClient = clientWord
    val title: String get() = tr(enTitle)
    val balanceLabel: String get() = tr(enBalance)
    val clientWord: String get() = tr(enClient)
    fun kind(id: String) = if (parent?.id == id) parent else children.firstOrNull { it.id == id }
    /** The same module with another title, parent kind and child kinds (Law Pro). */
    fun variant(title: String, parent: BizKind, kids: List<BizKind>) = BizSpec(module, tab, title, icon, colors, parent, kids, enBalance, enClient, paid)
    val flat: BizKind? get() = if (parent == null) children.firstOrNull() else null
}

private fun longListOf(vararg v: Long) = v.toList()

/** Google Play version only (26 Dec 2026): Google wants medical apps under an Organization account, so this version has
 *  no Clinic Desk, Care, Doctor & Patient, medicines, prescriptions or children's vaccinations. The website version,
 *  iPhone and PC keep all of them. Records that arrive or are already on the phone stay saved, only not shown. */
object PlayCut {
    val medical: Boolean get() = BuildConfig.PLAY
    val ids = setOf("care", "doctor", "clinic")
    fun hides(id: String) = medical && id in ids
}

object BizSpecs {
    val khata = BizSpec(
        module = "khata", tab = "khata", title = "Shop & Khata", icon = "indianrupeesign.circle.fill", colors = longListOf(0xFFF7971E, 0xFFFFD200),
        parent = BizKind(id = "customer", label = "Customer", plural = "Customers", icon = "person.crop.circle",
                        fields = listOf(BF(key = BK.title, label = "Name"), BF(key = BK.phone, label = "Phone"), BF(key = BK.notes, label = "Notes")),
                        linkable = true),
        children = listOf(
            BizKind(id = "gave", label = "You gave (credit)", plural = "Credit", icon = "arrow.up.circle.fill",
                    fields = listOf(BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Date"), BF(key = BK.notes, label = "Items / note")), sign = 1),
            BizKind(id = "got", label = "You got (payment)", plural = "Payments", icon = "arrow.down.circle.fill",
                    fields = listOf(BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Date"), BF(key = BK.subtitle, label = "Mode", options = listOf("Cash", "UPI", "Card", "Bank")), BF(key = BK.notes, label = "Note")), sign = -1),
        ),
        balanceLabel = "To collect", clientWord = "customer")

    val tuition = BizSpec(
        module = "tuition", tab = "tuition", title = "Tuition & Classes", icon = "graduationcap.fill", colors = longListOf(0xFF00C9FF, 0xFF92FE9D),
        parent = BizKind(id = "student", label = "Student", plural = "Students", icon = "person.crop.circle",
                        fields = listOf(BF(key = BK.title, label = "Student name"), BF(key = BK.subtitle, label = "Class / batch"), BF(key = BK.phone, label = "Parent phone"), BF(key = BK.notes, label = "Notes")),
                        linkable = true),
        children = listOf(
            BizKind(id = "attendance", label = "Attendance", plural = "Attendance", icon = "checkmark.circle",
                    fields = listOf(BF(key = BK.date, label = "Date"), BF(key = BK.status, label = "Status")), statuses = listOf("Present", "Absent", "Late")),
            BizKind(id = "fee", label = "Fee", plural = "Fees", icon = "indianrupeesign.circle",
                    fields = listOf(BF(key = BK.title, label = "For (e.g. November)"), BF(key = BK.amount, label = "Amount"), BF(key = BK.due, label = "Due date"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Due", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Due"),
            BizKind(id = "homework", label = "Homework", plural = "Homework", icon = "book.closed",
                    fields = listOf(BF(key = BK.title, label = "Homework"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Details")),
                    statuses = listOf("Assigned", "Done"), doneStatuses = listOf("Done"), clientAnswers = true),
            BizKind(id = "progress", label = "Test / progress", plural = "Progress", icon = "chart.line.uptrend.xyaxis",
                    fields = listOf(BF(key = BK.title, label = "Test / topic"), BF(key = BK.subtitle, label = "Marks"), BF(key = BK.date, label = "Date"), BF(key = BK.notes, label = "Remarks"))),
        ),
        balanceLabel = "Fees due", clientWord = "parent")

    val rent = BizSpec(
        module = "rent", tab = "rent", title = "Property & Rent", icon = "house.and.flag.fill", colors = longListOf(0xFF8E2DE2, 0xFF4A00E0),
        parent = BizKind(id = "tenant", label = "Tenant", plural = "Tenants", icon = "person.crop.circle",
                        fields = listOf(BF(key = BK.title, label = "Tenant name"), BF(key = BK.subtitle, label = "Property / flat"), BF(key = BK.amount, label = "Monthly rent"),
                                 BF(key = BK.due, label = "Next rent due"), BF(key = BK.date, label = "Agreement start"), BF(key = BK.phone, label = "Phone"),
                                 BF(key = BK.notes, label = "Deposit, agreement…")),
                        linkable = true, extras = listOf("Yearly raise %")),
        children = listOf(
            BizKind(id = "charge", label = "Rent / charge", plural = "Charges", icon = "doc.text",
                    fields = listOf(BF(key = BK.title, label = "For (e.g. Rent Dec)"), BF(key = BK.amount, label = "Amount"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Due", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Due"),
            BizKind(id = "payment", label = "Payment received", plural = "Payments", icon = "arrow.down.circle.fill",
                    fields = listOf(BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Date"), BF(key = BK.subtitle, label = "Mode", options = listOf("Cash", "UPI", "Bank", "Cheque")), BF(key = BK.notes, label = "Note"))),
            BizKind(id = "issue", label = "Maintenance / damage / complaint", plural = "Maintenance, damage & complaints", icon = "wrench.and.screwdriver",
                    fields = listOf(BF(key = BK.title, label = "Problem"), BF(key = BK.subtitle, label = "Type", options = listOf("Maintenance", "Damage", "Complaint")),
                             BF(key = BK.date, label = "Reported"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Details")),
                    statuses = listOf("Open", "In progress", "Fixed"), doneStatuses = listOf("Fixed"), clientCanAdd = true),
            BizKind(id = "agreement", label = "Agreement / document", plural = "Agreements & documents", icon = "doc.text.magnifyingglass",
                    fields = listOf(BF(key = BK.title, label = "Document"), BF(key = BK.date, label = "Date"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Notes")),
                    statuses = listOf("Waiting for tenant", "Accepted", "Declined"), doneStatuses = listOf("Accepted"), clientAnswers = true),
        ),
        balanceLabel = "Rent due", clientWord = "tenant")

    val legalBase = BizSpec(
        module = "legal", tab = "legal", title = "Legal Matters", icon = "building.columns.fill", colors = longListOf(0xFF232526, 0xFF414345),
        parent = BizKind(id = "case", label = "Matter", plural = "Matters", icon = "folder.fill",
                        fields = listOf(BF(key = BK.title, label = "Matter / parties"), BF(key = BK.subtitle, label = "Court & case no."), BF(key = BK.phone, label = "Client phone"),
                                 BF(key = BK.status, label = "Stage"), BF(key = BK.notes, label = "Facts / notes")),
                        statuses = listOf("Filing", "Pending", "Arguments", "Reserved", "Disposed"), doneStatuses = listOf("Disposed"), linkable = true),
        children = listOf(
            BizKind(id = "hearing", label = "Hearing", plural = "Hearings", icon = "calendar",
                    fields = listOf(BF(key = BK.date, label = "Date"), BF(key = BK.title, label = "Purpose"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "What happened / next step")),
                    statuses = listOf("Upcoming", "Done", "Adjourned"), doneStatuses = listOf("Done", "Adjourned")),
            BizKind(id = "update", label = "Client update", plural = "Updates", icon = "text.bubble",
                    fields = listOf(BF(key = BK.title, label = "Update"), BF(key = BK.date, label = "Date"), BF(key = BK.notes, label = "Details"))),
            BizKind(id = "question", label = "Client question", plural = "Client questions", icon = "questionmark.bubble",
                    fields = listOf(BF(key = BK.title, label = "Question"), BF(key = BK.date, label = "Asked"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Answer")),
                    statuses = listOf("Open", "Answered"), doneStatuses = listOf("Answered"), clientCanAdd = true),
            BizKind(id = "approval", label = "Client approval", plural = "Approvals from client", icon = "checkmark.seal",
                    fields = listOf(BF(key = BK.title, label = "What needs the client's OK"), BF(key = BK.date, label = "Asked"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Details")),
                    statuses = listOf("Waiting for client", "Approved", "Rejected"), doneStatuses = listOf("Approved", "Rejected"), clientAnswers = true),
            BizKind(id = "vakalat", label = "e-Vakalatnama", plural = "e-Vakalatnama", icon = "signature",
                    fields = listOf(BF(key = BK.title, label = "Court & matter"), BF(key = BK.date, label = "Requested"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Advocate(s) / terms")),
                    statuses = listOf("Waiting for client", "Signed", "Declined"), doneStatuses = listOf("Signed", "Declined"), clientAnswers = true),
            BizKind(id = "fee", label = "Fee", plural = "Fees", icon = "indianrupeesign.circle",
                    fields = listOf(BF(key = BK.title, label = "For"), BF(key = BK.amount, label = "Amount"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Due", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Due"),
            // Case expenses — separate from fees (same as the iPhone).
            BizKind(id = "expense", label = "Case expense", plural = "Case expenses", icon = "receipt",
                    fields = listOf(BF(key = BK.subtitle, label = "Type", options = LegalMoney.expenseTypes),
                             BF(key = BK.title, label = "What for"), BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Date"),
                             BF(key = BK.status, label = "Recover from client?"), BF(key = BK.notes, label = "Note (receipt photo goes in Fees & receipts)")),
                    statuses = listOf("To recover", "Recovered", "Not recoverable"), doneStatuses = listOf("Recovered", "Not recoverable"), sign = 1, countWhen = "To recover",
                    extras = listOf("Paid by (advocate / client / firm)", "Payment mode")),
            BizKind(id = "comment", label = "Comment", plural = "Comments", icon = "bubble.left.and.bubble.right",
                    fields = listOf(BF(key = BK.title, label = "Comment (use @name to notify someone)"),
                             BF(key = BK.subtitle, label = "Who can see it", options = listOf("Everyone on this matter", LegalMoney.TEAM_ONLY)),
                             BF(key = BK.date, label = "Date")), clientCanAdd = true),
        ),
        balanceLabel = "Due from client", clientWord = "client")

    val clinic = BizSpec(
        module = "clinic", tab = "clinic", title = "Clinic Desk", icon = "cross.case.fill", colors = longListOf(0xFF11998E, 0xFF38EF7D),
        parent = BizKind(id = "patient", label = "Patient", plural = "Patients", icon = "person.crop.circle",
                        fields = listOf(BF(key = BK.title, label = "Patient name"), BF(key = BK.subtitle, label = "Age / gender"), BF(key = BK.phone, label = "Phone"), BF(key = BK.notes, label = "History, allergies")),
                        linkable = true),
        children = listOf(
            BizKind(id = "appointment", label = "Appointment", plural = "Appointments", icon = "calendar.badge.clock",
                    fields = listOf(BF(key = BK.date, label = "Date & time"), BF(key = BK.title, label = "Reason"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Booked", "Arrived", "Done", "Missed", "Cancelled"), doneStatuses = listOf("Done", "Missed", "Cancelled")),
            BizKind(id = "visit", label = "Visit note", plural = "Visit notes", icon = "note.text",
                    fields = listOf(BF(key = BK.date, label = "Date"), BF(key = BK.title, label = "Complaint"), BF(key = BK.notes, label = "Findings & advice"))),
            BizKind(id = "bill", label = "Bill", plural = "Bills", icon = "indianrupeesign.circle",
                    fields = listOf(BF(key = BK.title, label = "For"), BF(key = BK.amount, label = "Amount"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Due", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Due"),
        ),
        balanceLabel = "Bills due", clientWord = "patient")

    val bills = BizSpec(
        module = "bills", tab = "bills", title = "Bills & Renewals", icon = "calendar.badge.exclamationmark", colors = longListOf(0xFFFF512F, 0xFFDD2476),
        parent = null,
        children = listOf(
            BizKind(id = "bill", label = "Bill / renewal", plural = "Bills", icon = "doc.text",
                    fields = listOf(BF(key = BK.title, label = "What (electricity, insurance, PUC…)"), BF(key = BK.amount, label = "Amount"), BF(key = BK.due, label = "Due date"),
                             BF(key = BK.subtitle, label = "Repeats", options = listOf("Once", "Monthly", "Every 3 months", "Yearly")), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Account no., notes")),
                    statuses = listOf("Due", "Approving", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Due"),
        ),
        balanceLabel = "Due", clientWord = "", paid = false)

    val kids = BizSpec(
        module = "kids", tab = "kids", title = "Kids", icon = "figure.and.child.holdinghands", colors = longListOf(0xFFFDC830, 0xFFF37335),
        parent = BizKind(id = "child", label = "Child", plural = "Children", icon = "face.smiling",
                        fields = listOf(BF(key = BK.title, label = "Name"), BF(key = BK.date, label = "Birth date"), BF(key = BK.subtitle, label = "School & class"),
                                 BF(key = BK.phone, label = "School / teacher phone"), BF(key = BK.notes, label = "Allergies, blood group, notes")),
                        linkable = true),
        children = listOf(
            BizKind(id = "vaccine", label = "Vaccination", plural = "Vaccinations", icon = "syringe",
                    fields = listOf(BF(key = BK.title, label = "Vaccine"), BF(key = BK.due, label = "Due date"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Doctor / notes")),
                    statuses = listOf("Due", "Done"), doneStatuses = listOf("Done")),
            BizKind(id = "event", label = "School event", plural = "School events", icon = "calendar",
                    fields = listOf(BF(key = BK.title, label = "What (PTM, exam, trip…)"), BF(key = BK.date, label = "Date & time"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Notes")),
                    statuses = listOf("Upcoming", "Done"), doneStatuses = listOf("Done")),
            BizKind(id = "fee", label = "School fee", plural = "Fees", icon = "indianrupeesign.circle",
                    fields = listOf(BF(key = BK.title, label = "For"), BF(key = BK.amount, label = "Amount"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Due", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Due"),
            BizKind(id = "timetable", label = "Timetable / class", plural = "Timetable", icon = "clock",
                    fields = listOf(BF(key = BK.title, label = "Class / activity"), BF(key = BK.subtitle, label = "Day", options = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")),
                             BF(key = BK.notes, label = "Time, teacher, place"))),
        ),
        balanceLabel = "Fees due", clientWord = "family member", paid = false)

    val travel = BizSpec(
        module = "travel", tab = "travel", title = "Travel Planner", icon = "airplane.departure", colors = longListOf(0xFF2193B0, 0xFF6DD5ED),
        parent = BizKind(id = "trip", label = "Trip", plural = "Trips", icon = "suitcase.rolling.fill",
                        fields = listOf(BF(key = BK.title, label = "Destination / trip name"), BF(key = BK.date, label = "Start"), BF(key = BK.due, label = "End"),
                                 BF(key = BK.subtitle, label = "Who's going"), BF(key = BK.amount, label = "Budget"), BF(key = BK.notes, label = "Notes")),
                        linkable = true),
        children = listOf(
            BizKind(id = "day", label = "Day plan", plural = "Itinerary", icon = "map",
                    fields = listOf(BF(key = BK.date, label = "Day"), BF(key = BK.title, label = "Plan (places, activities)"), BF(key = BK.notes, label = "Details, timings"))),
            BizKind(id = "booking", label = "Booking", plural = "Bookings", icon = "ticket",
                    fields = listOf(BF(key = BK.subtitle, label = "Type", options = listOf("Flight", "Train", "Bus", "Hotel", "Cab", "Activity", "Other")),
                             BF(key = BK.title, label = "Details (PNR, hotel name…)"), BF(key = BK.date, label = "Date & time"),
                             BF(key = BK.phone, label = "Confirmation / PNR no."), BF(key = BK.amount, label = "Cost"), BF(key = BK.notes, label = "Notes")), sign = 1),
            BizKind(id = "packing", label = "Packing item", plural = "Packing list", icon = "checklist",
                    fields = listOf(BF(key = BK.title, label = "Item"), BF(key = BK.subtitle, label = "Who packs it"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("To pack", "Packed"), doneStatuses = listOf("Packed")),
            BizKind(id = "expense", label = "Expense", plural = "Expenses", icon = "indianrupeesign.circle",
                    fields = listOf(BF(key = BK.title, label = "For"), BF(key = BK.amount, label = "Amount"), BF(key = BK.subtitle, label = "Paid by"), BF(key = BK.date, label = "Date")), sign = 1),
        ),
        balanceLabel = "Spent", clientWord = "travel group", paid = false)

    val petcare = BizSpec(
        module = "petcare", tab = "petcare", title = "Pet Care", icon = "pawprint.fill", colors = longListOf(0xFFEA580C, 0xFFF59E0B),
        parent = BizKind(id = "pet", label = "Pet", plural = "Pets", icon = "pawprint.circle.fill",
                        fields = listOf(BF(key = BK.title, label = "Pet name"), BF(key = BK.subtitle, label = "Species", options = listOf("Dog", "Cat", "Bird", "Rabbit", "Fish", "Other")),
                                 BF(key = BK.date, label = "Birth date"), BF(key = BK.phone, label = "Vet phone"), BF(key = BK.notes, label = "Notes, allergies, diet")),
                        linkable = true, extras = listOf("Breed", "Weight (kg)", "Microchip / tag ID")),
        children = listOf(
            BizKind(id = "vaccine", label = "Vaccination", plural = "Vaccinations", icon = "syringe",
                    fields = listOf(BF(key = BK.title, label = "Vaccine"), BF(key = BK.date, label = "Given on"), BF(key = BK.due, label = "Next booster"),
                             BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Batch / vet")),
                    statuses = listOf("Due", "Done"), doneStatuses = listOf("Done")),
            BizKind(id = "deworming", label = "Deworming / tick & flea", plural = "Deworming", icon = "pills",
                    fields = listOf(BF(key = BK.title, label = "Treatment"), BF(key = BK.date, label = "Given on"), BF(key = BK.due, label = "Next due"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Due", "Done"), doneStatuses = listOf("Done")),
            BizKind(id = "medication", label = "Medicine", plural = "Medicines", icon = "pills.fill",
                    fields = listOf(BF(key = BK.title, label = "Medicine"), BF(key = BK.subtitle, label = "Dose"), BF(key = BK.date, label = "Daily time"), BF(key = BK.notes, label = "Instructions"))),
            BizKind(id = "feeding", label = "Feeding", plural = "Feeding", icon = "fork.knife",
                    fields = listOf(BF(key = BK.title, label = "Meal (e.g. Breakfast)"), BF(key = BK.subtitle, label = "Food & quantity"), BF(key = BK.date, label = "Daily time"))),
            BizKind(id = "vet", label = "Vet visit", plural = "Vet visits", icon = "cross.case",
                    fields = listOf(BF(key = BK.date, label = "Date"), BF(key = BK.title, label = "Reason"), BF(key = BK.amount, label = "Cost"), BF(key = BK.notes, label = "Diagnosis / advice"))),
            BizKind(id = "grooming", label = "Grooming / training", plural = "Grooming & training", icon = "scissors",
                    fields = listOf(BF(key = BK.date, label = "Date"), BF(key = BK.title, label = "What"), BF(key = BK.amount, label = "Cost"), BF(key = BK.notes, label = "Notes"))),
            BizKind(id = "weight", label = "Weight", plural = "Weight log", icon = "scalemass",
                    fields = listOf(BF(key = BK.date, label = "Date"), BF(key = BK.title, label = "Weight (kg)"))),
        ),
        balanceLabel = "Spent", clientWord = "pet parent")



    // School & college (18 Dec 2026, his list): every kind of institution, full student file, parents and emergency
    // contact, fees linked to the company's Finance, attendance, homework, marks & mark sheet, results with promotion
    // (pass / promoted / KT / fail), teacher notes, notices, meetings, grievances and feedback. Same keys as the iPhone.
    val admissions = BizSpec(
        module = "admissions", tab = "admissions", title = "Admissions & School", icon = "graduationcap.circle.fill", colors = longListOf(0xFF00B4DB, 0xFF0083B0),
        parent = BizKind(id = "applicant", label = "Student", plural = "Students", icon = "person.crop.circle.badge.plus",
                        fields = listOf(BF(key = BK.title, label = "Student name"), BF(key = BK.subtitle, label = "Institution / course", options = School.types),
                                 BF(key = BK.phone, label = "Parent / student phone"), BF(key = BK.date, label = "Enquiry / registration date"),
                                 BF(key = BK.status, label = "Stage"), BF(key = BK.notes, label = "Notes")),
                        statuses = listOf("Enquiry", "Registered", "Applied", "Documents pending", "Test / interview", "Selected", "Waitlisted", "Admitted", "Studying",
                            "Passed out", "Left / TC issued", "Rejected", "Withdrawn"),
                        doneStatuses = listOf("Passed out", "Left / TC issued", "Rejected", "Withdrawn"), linkable = true,
                        extras = School.extras),
        children = listOf(
            BizKind(id = "followup", label = "Enquiry follow-up", plural = "Enquiry follow-ups", icon = "phone.arrow.up.right",
                    fields = listOf(BF(key = BK.date, label = "Date & time"), BF(key = BK.title, label = "Call / visit about"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Outcome")),
                    statuses = listOf("Planned", "Done", "No answer"), doneStatuses = listOf("Done", "No answer")),
            BizKind(id = "test", label = "Entrance test / interview", plural = "Tests & interviews", icon = "pencil.and.list.clipboard",
                    fields = listOf(BF(key = BK.date, label = "Date & time"), BF(key = BK.title, label = "Test / interview"), BF(key = BK.status, label = "Result"), BF(key = BK.notes, label = "Marks, remarks")),
                    statuses = listOf("Scheduled", "Passed", "Failed", "Absent"), doneStatuses = listOf("Passed", "Failed", "Absent")),
            BizKind(id = "document", label = "Document", plural = "Documents checklist", icon = "doc.badge.ellipsis",
                    fields = listOf(BF(key = BK.title, label = "Document (LC / TC, marksheet, birth certificate, Aadhaar, photos…)"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Notes")),
                    statuses = listOf("Pending", "Received", "Verified"), doneStatuses = listOf("Verified"), clientCanAdd = true),
            BizKind(id = "fee", label = "Fee", plural = "Fees", icon = "indianrupeesign.circle",
                    fields = listOf(BF(key = BK.subtitle, label = "Fee head", options = School.feeHeads), BF(key = BK.title, label = "For (term 1, year 2026-27…)"),
                             BF(key = BK.amount, label = "Amount"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Notes / concession")),
                    statuses = listOf("Due", "Paid", "Waived"), doneStatuses = listOf("Paid", "Waived"), sign = 1, countWhen = "Due"),
            BizKind(id = "payment", label = "Payment received", plural = "Payments", icon = "arrow.down.circle.fill",
                    fields = listOf(BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Date"), BF(key = BK.subtitle, label = "Mode", options = listOf("Cash", "UPI", "Bank", "Cheque", "DD")), BF(key = BK.notes, label = "Receipt no."))),
            BizKind(id = "attendance", label = "Attendance", plural = "Attendance", icon = "checkmark.circle",
                    fields = listOf(BF(key = BK.date, label = "Date"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Note")),
                    statuses = listOf("Present", "Absent", "Late", "Leave"), doneStatuses = listOf("Present", "Absent", "Late", "Leave")),
            BizKind(id = "homework", label = "Homework", plural = "Homework", icon = "book.closed",
                    fields = listOf(BF(key = BK.title, label = "Homework"), BF(key = BK.subtitle, label = "Subject"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Details")),
                    statuses = listOf("Assigned", "Submitted", "Checked", "Not done"), doneStatuses = listOf("Checked", "Not done"), clientAnswers = true),
            BizKind(id = "marks", label = "Marks", plural = "Marks", icon = "chart.bar.doc.horizontal",
                    fields = listOf(BF(key = BK.title, label = "Exam (unit test 1, term 1, semester 1, final…)"), BF(key = BK.subtitle, label = "Subject"),
                             BF(key = BK.amount, label = "Marks obtained"), BF(key = BK.date, label = "Date"), BF(key = BK.status, label = "Result"), BF(key = BK.notes, label = "Remarks")),
                    statuses = listOf("Pass", "Fail", "Absent"), doneStatuses = listOf("Pass", "Fail", "Absent"), extras = listOf("Out of", "Grade")),
            BizKind(id = "result", label = "Year result", plural = "Results & promotion", icon = "rosette",
                    fields = listOf(BF(key = BK.title, label = "Standard / year (e.g. 8th, FY B.Pharm)"), BF(key = BK.date, label = "Result date"),
                             BF(key = BK.status, label = "Result"), BF(key = BK.notes, label = "Remarks")),
                    statuses = School.results, doneStatuses = School.results, extras = listOf("Percentage / CGPA", "KT subjects", "Next standard / year")),
            BizKind(id = "kt", label = "KT / backlog subject", plural = "KT / backlog", icon = "exclamationmark.triangle",
                    fields = listOf(BF(key = BK.title, label = "Subject"), BF(key = BK.subtitle, label = "Semester / year"), BF(key = BK.due, label = "Re-exam date"),
                             BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Notes")),
                    statuses = listOf("Pending", "Appeared", "Cleared"), doneStatuses = listOf("Cleared")),
            BizKind(id = "teachernote", label = "Teacher's note", plural = "Teachers' notes", icon = "note.text",
                    fields = listOf(BF(key = BK.title, label = "Note"), BF(key = BK.subtitle, label = "Who can see it", options = listOf("Parent can see", School.STAFF_ONLY)),
                             BF(key = BK.date, label = "Date"), BF(key = BK.notes, label = "Details"))),
            BizKind(id = "notice", label = "Notice", plural = "Notices", icon = "megaphone",
                    fields = listOf(BF(key = BK.title, label = "Notice"), BF(key = BK.date, label = "Date"), BF(key = BK.notes, label = "Details"))),
            BizKind(id = "meeting", label = "Parent meeting", plural = "Parent meetings", icon = "person.2",
                    fields = listOf(BF(key = BK.title, label = "About (PTM, counselling…)"), BF(key = BK.date, label = "Date & time"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "What was discussed")),
                    statuses = listOf("Scheduled", "Done", "Missed"), doneStatuses = listOf("Done", "Missed"), clientAnswers = true),
            BizKind(id = "grievance", label = "Grievance", plural = "Grievances", icon = "exclamationmark.bubble",
                    fields = listOf(BF(key = BK.title, label = "Grievance"), BF(key = BK.date, label = "Raised"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Details and action taken")),
                    statuses = listOf("Open", "Under review", "Resolved", "Closed"), doneStatuses = listOf("Resolved", "Closed"), clientCanAdd = true),
            BizKind(id = "feedback", label = "Feedback", plural = "Feedback", icon = "star.bubble",
                    fields = listOf(BF(key = BK.title, label = "Feedback"), BF(key = BK.subtitle, label = "Rating", options = listOf("5 — Excellent", "4 — Good", "3 — Okay", "2 — Poor", "1 — Very poor")),
                             BF(key = BK.date, label = "Date"), BF(key = BK.notes, label = "Details")), clientCanAdd = true),
        ),
        balanceLabel = "Fees due", clientWord = "parent")

    val vendors = BizSpec(
        module = "vendors", tab = "vendors", title = "Vendors & Contracts", icon = "shippingbox.and.arrow.backward.fill", colors = longListOf(0xFF614385, 0xFF516395),
        parent = BizKind(id = "vendor", label = "Vendor", plural = "Vendors", icon = "building.2",
                        fields = listOf(BF(key = BK.title, label = "Vendor / supplier name"),
                                 BF(key = BK.subtitle, label = "Type", options = listOf("Supplier", "AMC / service", "Contractor", "Consultant", "Transporter", "Other")),
                                 BF(key = BK.phone, label = "Phone"), BF(key = BK.notes, label = "Address, bank (last 4 digits), notes")),
                        linkable = true, extras = listOf("Contact person", "Email", "GSTIN", "PAN", "Rating (1–5)")),
        children = listOf(
            BizKind(id = "rate", label = "Rate card / quotation", plural = "Rate cards & quotations", icon = "list.bullet.rectangle",
                    fields = listOf(BF(key = BK.title, label = "Item / service"), BF(key = BK.amount, label = "Rate"), BF(key = BK.date, label = "Valid from"), BF(key = BK.due, label = "Valid till"), BF(key = BK.notes, label = "Unit, terms"))),
            BizKind(id = "contract", label = "Contract / AMC", plural = "Contracts & AMCs", icon = "doc.text.fill",
                    fields = listOf(BF(key = BK.title, label = "Contract / AMC"), BF(key = BK.amount, label = "Value"), BF(key = BK.date, label = "Start"), BF(key = BK.due, label = "Expiry / renewal"),
                             BF(key = BK.subtitle, label = "Renews", options = listOf("Yearly", "Every 6 months", "Monthly", "Once")), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Scope, rate revision clause")),
                    statuses = listOf("Active", "Renewal due", "Renewed", "Expired", "Cancelled"), doneStatuses = listOf("Renewed", "Expired", "Cancelled")),
            BizKind(id = "wo", label = "Work / purchase order", plural = "Work orders", icon = "doc.plaintext",
                    fields = listOf(BF(key = BK.title, label = "WO / PO no. & what"), BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Issued"), BF(key = BK.due, label = "Deliver / finish by"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Issued", "In progress", "Delivered", "Cancelled"), doneStatuses = listOf("Delivered", "Cancelled")),
            BizKind(id = "challan", label = "Delivery challan", plural = "Delivery challans", icon = "shippingbox",
                    fields = listOf(BF(key = BK.title, label = "Challan no. & items"), BF(key = BK.date, label = "Received on"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Short / damaged items")),
                    statuses = listOf("Received OK", "Short", "Damaged", "Rejected"), doneStatuses = listOf("Received OK", "Short", "Damaged", "Rejected")),
            BizKind(id = "bill", label = "Vendor bill", plural = "Bills", icon = "doc.text",
                    fields = listOf(BF(key = BK.title, label = "Bill no. & for"), BF(key = BK.amount, label = "Amount"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Due", "Approving", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Due"),
            BizKind(id = "payment", label = "Payment made", plural = "Payments", icon = "arrow.up.circle.fill",
                    fields = listOf(BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Date"), BF(key = BK.subtitle, label = "Mode", options = listOf("UPI", "Bank / RTGS", "Cheque", "Cash")), BF(key = BK.notes, label = "UTR / cheque no."))),
        ),
        balanceLabel = "Payable", clientWord = "vendor")

    val procurement = BizSpec(
        module = "procurement", tab = "procurement", title = "Procurement", icon = "cart.fill.badge.plus", colors = longListOf(0xFF1D976C, 0xFF93F9B9),
        parent = BizKind(id = "request", label = "Purchase requisition", plural = "Requisitions", icon = "doc.badge.plus",
                        fields = listOf(BF(key = BK.title, label = "What is needed"), BF(key = BK.subtitle, label = "Department / site"), BF(key = BK.amount, label = "Budget"),
                                 BF(key = BK.due, label = "Needed by"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Specs, quantity, reason")),
                        statuses = listOf("Draft", "Waiting for approval", "Approved", "Rejected", "Ordered", "Partly delivered", "Delivered", "Closed"),
                        doneStatuses = listOf("Rejected", "Delivered", "Closed"), linkable = true, extras = listOf("Quantity", "Requested by", "Project / cost centre")),
        children = listOf(
            BizKind(id = "quote", label = "Supplier quotation", plural = "Quotations", icon = "list.bullet.rectangle.portrait",
                    fields = listOf(BF(key = BK.title, label = "Supplier"), BF(key = BK.amount, label = "Quoted amount"), BF(key = BK.date, label = "Received"), BF(key = BK.due, label = "Valid till"),
                             BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Delivery days, warranty, terms")),
                    statuses = listOf("Received", "Selected", "Rejected"), doneStatuses = listOf("Selected", "Rejected")),
            BizKind(id = "approval", label = "Approval", plural = "Approvals", icon = "checkmark.seal",
                    fields = listOf(BF(key = BK.title, label = "What needs approval"), BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Asked"), BF(key = BK.status, label = "Decision"), BF(key = BK.notes, label = "Approver's note")),
                    statuses = listOf("Waiting", "Approved", "Rejected"), doneStatuses = listOf("Approved", "Rejected"), clientAnswers = true),
            BizKind(id = "po", label = "Purchase order", plural = "Purchase orders", icon = "doc.plaintext.fill",
                    fields = listOf(BF(key = BK.title, label = "PO no. & supplier"), BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Issued"), BF(key = BK.due, label = "Delivery by"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Issued", "Partly delivered", "Delivered", "Cancelled"), doneStatuses = listOf("Delivered", "Cancelled")),
            BizKind(id = "delivery", label = "Delivery / GRN", plural = "Deliveries", icon = "shippingbox",
                    fields = listOf(BF(key = BK.title, label = "Challan / GRN no."), BF(key = BK.date, label = "Received"), BF(key = BK.status, label = "Condition"), BF(key = BK.notes, label = "Short / damaged items")),
                    statuses = listOf("Received OK", "Short", "Damaged", "Rejected"), doneStatuses = listOf("Received OK", "Short", "Damaged", "Rejected")),
            BizKind(id = "bill", label = "Supplier bill", plural = "Bills", icon = "doc.text",
                    fields = listOf(BF(key = BK.title, label = "Bill no."), BF(key = BK.amount, label = "Amount"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Due", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Due"),
            BizKind(id = "rating", label = "Supplier rating", plural = "Supplier performance", icon = "star.leadinghalf.filled",
                    fields = listOf(BF(key = BK.title, label = "Supplier"), BF(key = BK.subtitle, label = "Rating", options = listOf("★★★★★ Excellent", "★★★★ Good", "★★★ OK", "★★ Poor", "★ Bad")),
                             BF(key = BK.notes, label = "On time? Quality? Price?"))),
        ),
        balanceLabel = "To pay", clientWord = "requester")

    val home = BizSpec(
        module = "home", tab = "home", title = "My Home", icon = "house.fill", colors = longListOf(0xFFF7971E, 0xFFFFD200),
        parent = BizKind(id = "house", label = "Home", plural = "Homes", icon = "house",
                        fields = listOf(BF(key = BK.title, label = "Home (e.g. Dadar flat)"), BF(key = BK.subtitle, label = "Address"), BF(key = BK.notes, label = "Notes")),
                        linkable = true),
        children = listOf(
            BizKind(id = "utility", label = "Utility bill", plural = "Electricity, water, gas & internet", icon = "bolt.fill",
                    fields = listOf(BF(key = BK.subtitle, label = "Type", options = listOf("Electricity", "Water", "Gas", "Internet", "Mobile", "DTH / OTT", "Property tax", "Other")),
                             BF(key = BK.title, label = "Month / account"), BF(key = BK.amount, label = "Amount"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Due", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Due"),
            BizKind(id = "maintenance", label = "Society maintenance", plural = "Society maintenance", icon = "building.2",
                    fields = listOf(BF(key = BK.title, label = "Month / period"), BF(key = BK.amount, label = "Amount"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Due", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Due"),
            BizKind(id = "appliance", label = "Appliance & warranty", plural = "Appliances & warranties", icon = "washer",
                    fields = listOf(BF(key = BK.title, label = "Appliance"), BF(key = BK.subtitle, label = "Brand / model / serial"), BF(key = BK.date, label = "Bought on"),
                             BF(key = BK.due, label = "Warranty / AMC till"), BF(key = BK.amount, label = "Price"), BF(key = BK.notes, label = "Service centre, invoice no."))),
            BizKind(id = "repair", label = "Repair / service", plural = "Repairs & services", icon = "wrench.and.screwdriver",
                    fields = listOf(BF(key = BK.title, label = "What needs fixing"), BF(key = BK.subtitle, label = "Type", options = listOf("Plumbing", "Electrical", "Carpentry", "Appliance", "Painting", "Pest control", "Cleaning", "Other")),
                             BF(key = BK.date, label = "Reported / done"), BF(key = BK.due, label = "Next service"), BF(key = BK.amount, label = "Cost"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Who fixed it, phone")),
                    statuses = listOf("Requested", "Scheduled", "Done"), doneStatuses = listOf("Done")),
            BizKind(id = "laundry", label = "Laundry", plural = "Laundry & dry cleaning", icon = "washer.fill",
                    fields = listOf(BF(key = BK.title, label = "Items (e.g. 5 shirts, 2 sarees)"), BF(key = BK.subtitle, label = "Type", options = listOf("Wash & fold", "Wash & iron", "Iron only", "Dry clean", "Shoes", "Curtains / bedsheets", "Other")),
                             BF(key = BK.date, label = "Given on"), BF(key = BK.due, label = "Ready by"), BF(key = BK.amount, label = "Charges"), BF(key = BK.status, label = "Status"),
                             BF(key = BK.notes, label = "Laundry / dhobi name, phone, receipt no.")),
                    statuses = listOf("Given", "Ready", "Collected", "Paid"), doneStatuses = listOf("Collected", "Paid"), sign = 1, countWhen = "Given"),
            BizKind(id = "policy", label = "Insurance / property paper", plural = "Insurance & property papers", icon = "doc.text.magnifyingglass",
                    fields = listOf(BF(key = BK.title, label = "Policy / document"), BF(key = BK.subtitle, label = "Type", options = listOf("Home insurance", "Sale deed", "Agreement", "Share certificate", "Tax receipt", "Other")),
                             BF(key = BK.amount, label = "Premium / value"), BF(key = BK.due, label = "Renew by"), BF(key = BK.notes, label = "Policy no., insurer"))),
        ),
        balanceLabel = "Bills due", clientWord = "family member", paid = false)

    val research = BizSpec(
        module = "research", tab = "research", title = "Research", icon = "magnifyingglass.circle.fill", colors = longListOf(0xFF4776E6, 0xFF8E54E9),
        parent = BizKind(id = "project", label = "Research project", plural = "Research projects", icon = "books.vertical.fill",
                        fields = listOf(BF(key = BK.title, label = "Topic / question"), BF(key = BK.subtitle, label = "Type", options = listOf("Legal research", "Market research", "Academic / thesis", "Product", "Investment", "Medical", "Other")),
                                 BF(key = BK.due, label = "Deadline"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Aim, scope, what I need to find out")),
                        statuses = listOf("Planning", "Researching", "Writing", "Done"), doneStatuses = listOf("Done"), linkable = true),
        children = listOf(
            BizKind(id = "source", label = "Source", plural = "Sources & references", icon = "link",
                    fields = listOf(BF(key = BK.title, label = "Title"), BF(key = BK.subtitle, label = "Kind", options = listOf("Article", "Book", "Judgment / case law", "Website", "Paper", "Report", "Interview", "Data", "Other")),
                             BF(key = BK.date, label = "Published / read on"), BF(key = BK.notes, label = "Link, author, citation, page no."), BF(key = BK.status, label = "Status")),
                    statuses = listOf("To read", "Read", "Cited"), doneStatuses = listOf("Read", "Cited"), clientCanAdd = true),
            BizKind(id = "finding", label = "Finding / note", plural = "Findings & notes", icon = "lightbulb.fill",
                    fields = listOf(BF(key = BK.title, label = "Finding"), BF(key = BK.notes, label = "Details, quotes, how sure"), BF(key = BK.date, label = "Date")), clientCanAdd = true),
            BizKind(id = "question", label = "Open question", plural = "Open questions", icon = "questionmark.circle",
                    fields = listOf(BF(key = BK.title, label = "Question"), BF(key = BK.notes, label = "Ideas, who to ask"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Open", "Answered"), doneStatuses = listOf("Answered"), clientCanAdd = true),
            BizKind(id = "milestone", label = "Milestone", plural = "Milestones", icon = "flag.fill",
                    fields = listOf(BF(key = BK.title, label = "Milestone"), BF(key = BK.due, label = "Due"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("To do", "Done"), doneStatuses = listOf("Done")),
        ),
        balanceLabel = "", clientWord = "co-researcher", paid = false)

    val farm = BizSpec(
        module = "farm", tab = "farm", title = "Farm", icon = "leaf.fill", colors = longListOf(0xFF56AB2F, 0xFFA8E063),
        parent = BizKind(id = "farmunit", label = "Farm", plural = "Farms", icon = "house.lodge.fill",
                        fields = listOf(BF(key = BK.title, label = "Farm name"), BF(key = BK.subtitle, label = "Type", options = listOf("Dairy", "Poultry", "Goat / sheep", "Crops", "Fishery", "Mixed", "Other")),
                                 BF(key = BK.phone, label = "Manager phone"), BF(key = BK.notes, label = "Village, area (acres), notes"), BF(key = BK.status, label = "Status")),
                        statuses = listOf("Active", "Closed"), doneStatuses = listOf("Closed"), linkable = true),
        children = listOf(
            BizKind(id = "animals", label = "Animal batch", plural = "Animals", icon = "pawprint.fill",
                    fields = listOf(BF(key = BK.title, label = "How many (e.g. 100 chickens, 12 buffaloes)"), BF(key = BK.subtitle, label = "Animal", options = listOf("Cow", "Buffalo", "Goat", "Sheep", "Chicken", "Duck", "Pig", "Fish", "Horse", "Other")),
                             BF(key = BK.date, label = "Bought / born on"), BF(key = BK.amount, label = "Value"), BF(key = BK.status, label = "Status"),
                             BF(key = BK.notes, label = "Breed, tag / QR numbers (1–100), vaccinations, photos in Documents")),
                    statuses = listOf("Healthy", "Sick", "Sold", "Died"), doneStatuses = listOf("Sold", "Died"), clientCanAdd = true),
            BizKind(id = "produce", label = "Milk / eggs / wool", plural = "Milk, eggs & produce", icon = "drop.fill",
                    fields = listOf(BF(key = BK.title, label = "Quantity (e.g. 24 L, 180 eggs, 5 kg wool)"), BF(key = BK.subtitle, label = "What", options = listOf("Cow milk", "Buffalo milk", "Goat milk", "Eggs", "Wool / fur", "Honey", "Manure", "Other")),
                             BF(key = BK.date, label = "Date"), BF(key = BK.amount, label = "Value"), BF(key = BK.notes, label = "Collected by, fat % / grade, shed")), clientCanAdd = true),
            BizKind(id = "crop", label = "Crop", plural = "Crops", icon = "leaf.circle.fill",
                    fields = listOf(BF(key = BK.title, label = "Crop & variety"), BF(key = BK.subtitle, label = "Season", options = listOf("Kharif", "Rabi", "Zaid", "All year", "Perennial")),
                             BF(key = BK.date, label = "Sown on"), BF(key = BK.due, label = "Expected harvest"), BF(key = BK.amount, label = "Expected price (per kg / quintal / ton)"),
                             BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Area, seed, times a year, expected output (kg / quintal / ton)")),
                    statuses = listOf("Sown", "Growing", "Harvested", "Sold"), doneStatuses = listOf("Harvested", "Sold"), clientCanAdd = true),
            BizKind(id = "harvest", label = "Harvest / output", plural = "Harvests", icon = "scalemass.fill",
                    fields = listOf(BF(key = BK.title, label = "Output (e.g. 12 quintal wheat)"), BF(key = BK.subtitle, label = "Unit", options = listOf("kg", "quintal", "ton", "litre", "dozen", "piece", "bag")),
                             BF(key = BK.date, label = "Date"), BF(key = BK.amount, label = "Value"), BF(key = BK.notes, label = "Grade, moisture, weights")), clientCanAdd = true),
            BizKind(id = "sale", label = "Sale", plural = "Sales", icon = "indianrupeesign.circle.fill",
                    fields = listOf(BF(key = BK.title, label = "What & how much (e.g. 50 kg tomatoes, 2 goats)"), BF(key = BK.subtitle, label = "Unit", options = listOf("kg", "quintal", "ton", "litre", "dozen", "piece", "animal", "bag")),
                             BF(key = BK.date, label = "Sold on"), BF(key = BK.amount, label = "Price received"), BF(key = BK.status, label = "Payment"),
                             BF(key = BK.notes, label = "Buyer, sold by (employee), rate per unit")),
                    statuses = listOf("Payment due", "Paid"), doneStatuses = listOf("Paid"), sign = 1, countWhen = "Payment due", clientCanAdd = true),
            BizKind(id = "expense", label = "Expense", plural = "Expenses", icon = "cart.fill",
                    fields = listOf(BF(key = BK.title, label = "Feed, fertiliser, seed, labour, vet…"), BF(key = BK.date, label = "Date"), BF(key = BK.amount, label = "Amount"), BF(key = BK.notes, label = "Paid to, bill no.")), clientCanAdd = true),
            BizKind(id = "work", label = "Daily work", plural = "Daily work", icon = "figure.walk",
                    fields = listOf(BF(key = BK.title, label = "Work done"), BF(key = BK.subtitle, label = "Type", options = listOf("Feeding", "Milking", "Cleaning", "Watering", "Spraying", "Harvesting", "Vaccination", "Other")),
                             BF(key = BK.date, label = "Date"), BF(key = BK.notes, label = "Done by, notes")), clientCanAdd = true),
            BizKind(id = "contract", label = "Buyer contract", plural = "Contracts", icon = "signature",
                    fields = listOf(BF(key = BK.title, label = "Buyer (restaurant chain, retailer, processor, exporter…)"), BF(key = BK.subtitle, label = "Product"),
                             BF(key = BK.date, label = "From"), BF(key = BK.due, label = "Until"), BF(key = BK.amount, label = "Rate"), BF(key = BK.status, label = "Status"),
                             BF(key = BK.notes, label = "Quantity, quality terms, delivery")),
                    statuses = listOf("Draft", "Active", "Completed"), doneStatuses = listOf("Completed")),
        ),
        balanceLabel = "Payments due", clientWord = "farm team member", paid = false)

    val lostfound = BizSpec(
        module = "lostfound", tab = "lostfound", title = "Lost & Found", icon = "magnifyingglass.circle.fill", colors = longListOf(0xFFEB3349, 0xFFF45C43),
        parent = null,
        children = listOf(
            BizKind(id = "item", label = "Lost or found item", plural = "Lost & found", icon = "questionmark.diamond",
                    fields = listOf(BF(key = BK.subtitle, label = "Lost or found?", options = listOf("Lost", "Found")), BF(key = BK.title, label = "What (phone, wallet, pet, document…)"),
                             BF(key = BK.date, label = "When"), BF(key = BK.notes, label = "Where & how it looks"), BF(key = BK.phone, label = "Contact phone"),
                             BF(key = BK.amount, label = "Reward (optional)"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Searching", "Found / returned", "Closed"), doneStatuses = listOf("Found / returned", "Closed")),
        ),
        balanceLabel = "", clientWord = "", paid = false)

    val grievance = BizSpec(
        module = "grievance", tab = "grievance", title = "Grievances", icon = "exclamationmark.bubble.fill", colors = longListOf(0xFFC04848, 0xFF480048),
        parent = null,
        children = listOf(
            BizKind(id = "grievance", label = "Grievance", plural = "Grievances", icon = "exclamationmark.bubble",
                    fields = listOf(BF(key = BK.title, label = "Subject"),
                             BF(key = BK.subtitle, label = "About", options = listOf("A member", "An admin", "Work / tasks", "Payment / salary", "Behaviour", "Process", "Other")),
                             BF(key = BK.date, label = "Raised"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "What happened, and what would fix it")),
                    statuses = listOf("Open", "Under review", "Resolved", "Not upheld", "Closed"), doneStatuses = listOf("Resolved", "Not upheld", "Closed"), clientAnswers = true,
                    extras = listOf("Group", "Handled by", "Resolution")),
        ),
        balanceLabel = "", clientWord = "handler", paid = false)

    /** Law Pro: the same records as Legal, with the matter sheet, deadlines and orders. */
    val legalPro: BizSpec by lazy {
        val kids = legalBase.children.toMutableList()
        kids.addAll(kids.indexOfFirst { it.id == "hearing" } + 1, listOf(
            BizKind(id = "deadline", label = "Deadline", plural = "Deadlines & limitation", icon = "alarm",
                fields = listOf(BF(key = BK.title, label = "What is due (reply, limitation, compliance)"), BF(key = BK.due, label = "Due date"),
                    BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Details")),
                statuses = listOf("Open", "Done"), doneStatuses = listOf("Done")),
            BizKind(id = "order", label = "Order", plural = "Orders", icon = "doc.text.magnifyingglass",
                fields = listOf(BF(key = BK.date, label = "Order date"), BF(key = BK.title, label = "Gist of the order"),
                    BF(key = BK.status, label = "Type"), BF(key = BK.notes, label = "Directions / what to comply with")),
                statuses = listOf("Interim", "Stay", "Final", "Other"), doneStatuses = listOf("Interim", "Stay", "Final", "Other"))))
        legalBase.variant("Law Pro", legalBase.parent!!.withExtras(LawPro.sheet), kids)
    }
    val legal: BizSpec get() = if (LawPro.on) legalPro else legalBase

    // Marketing — campaigns & offers, leads & follow-ups, social media planner, spend & results (same as the iPhone).
    val marketing = BizSpec(
        module = "marketing", tab = "marketing", title = "Marketing", icon = "megaphone.fill", colors = longListOf(0xFFFF512F, 0xFFDD2476),
        parent = BizKind(id = "campaign", label = "Campaign", plural = "Campaigns", icon = "megaphone",
                        fields = listOf(BF(key = BK.title, label = "Campaign / offer name"),
                                 BF(key = BK.subtitle, label = "Channel", options = listOf("Instagram", "Facebook", "WhatsApp", "Google", "YouTube", "Newspaper", "Flyers / hoardings", "Event / stall", "Referral", "Email / SMS", "Mixed")),
                                 BF(key = BK.amount, label = "Budget"), BF(key = BK.date, label = "Starts"), BF(key = BK.due, label = "Ends"),
                                 BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Offer, target customers, goal (e.g. 100 leads, 20 sales)")),
                        statuses = listOf("Planned", "Running", "Paused", "Completed"), doneStatuses = listOf("Completed"), linkable = true,
                        extras = listOf("Offer / discount code", "Target leads", "Target sales", "Landing page / link")),
        children = listOf(
            BizKind(id = "offer", label = "Offer", plural = "Offers", icon = "tag.fill",
                    fields = listOf(BF(key = BK.title, label = "Offer (e.g. 20% off, buy 1 get 1)"), BF(key = BK.date, label = "Valid from"), BF(key = BK.due, label = "Valid until"),
                             BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Code, terms, who can use it")),
                    statuses = listOf("Active", "Ended"), doneStatuses = listOf("Ended")),
            BizKind(id = "lead", label = "Lead", plural = "Leads & follow-ups", icon = "person.crop.circle.badge.plus",
                    fields = listOf(BF(key = BK.title, label = "Name"), BF(key = BK.phone, label = "Phone"),
                             BF(key = BK.subtitle, label = "Came from", options = listOf("Instagram", "Facebook", "WhatsApp", "Google", "Walk-in", "Call", "Referral", "Event", "Website", "Other")),
                             BF(key = BK.due, label = "Next follow-up"), BF(key = BK.amount, label = "Deal value"), BF(key = BK.status, label = "Stage"),
                             BF(key = BK.notes, label = "Interested in, what was said")),
                    statuses = listOf("New", "Contacted", "Follow-up", "Interested", "Won", "Lost"), doneStatuses = listOf("Won", "Lost"), countWhen = "Follow-up", clientCanAdd = true),
            BizKind(id = "post", label = "Social media post", plural = "Social media planner", icon = "calendar.badge.clock",
                    fields = listOf(BF(key = BK.title, label = "Post idea / caption"),
                             BF(key = BK.subtitle, label = "Platform", options = listOf("Instagram", "Facebook", "WhatsApp status", "YouTube", "LinkedIn", "X / Twitter", "Google Business")),
                             BF(key = BK.due, label = "Post on"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Hashtags, design notes, who makes it")),
                    statuses = listOf("Idea", "Designing", "Scheduled", "Posted"), doneStatuses = listOf("Posted"), clientCanAdd = true),
            BizKind(id = "spend", label = "Spend", plural = "Spend", icon = "indianrupeesign.circle",
                    fields = listOf(BF(key = BK.title, label = "What (ads, printing, influencer…)"), BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Date"),
                             BF(key = BK.subtitle, label = "Paid by", options = listOf("UPI", "Card", "Bank", "Cash")), BF(key = BK.notes, label = "Bill / invoice no.")), sign = 1),
            BizKind(id = "result", label = "Result", plural = "Results", icon = "chart.line.uptrend.xyaxis",
                    fields = listOf(BF(key = BK.title, label = "Result (e.g. 12 leads, 3 sales, 5,000 reach)"), BF(key = BK.amount, label = "Sales value"), BF(key = BK.date, label = "Date"),
                             BF(key = BK.notes, label = "Reach, clicks, calls, what worked"))),
        ),
        balanceLabel = "Spent", clientWord = "team member", paid = false)

    // Library — catalogue, issue / return, fines, reservations (same as the iPhone).
    val library = BizSpec(
        module = "library", tab = "library", title = "Library", icon = "books.vertical.fill", colors = longListOf(0xFF8E2DE2, 0xFF4A00E0),
        parent = BizKind(id = "book", label = "Book", plural = "Books", icon = "book.closed.fill",
                        fields = listOf(BF(key = BK.title, label = "Title"), BF(key = BK.subtitle, label = "Author"),
                                 BF(key = BK.amount, label = "Price"), BF(key = BK.date, label = "Added on"),
                                 BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Publisher, edition, notes")),
                        statuses = listOf("Available", "Issued", "Reference only", "Lost", "Damaged"), doneStatuses = listOf("Lost", "Damaged"),
                        extras = listOf("ISBN", "Category / subject", "Shelf / rack", "Copies", "Accession no.")),
        children = listOf(
            BizKind(id = "loan", label = "Issue (loan)", plural = "Issued to", icon = "arrow.up.right.square",
                    fields = listOf(BF(key = BK.title, label = "Issued to (name)"), BF(key = BK.phone, label = "Phone"), BF(key = BK.subtitle, label = "Class / department / ID"),
                             BF(key = BK.date, label = "Issued on"), BF(key = BK.due, label = "Return by"), BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Condition, remarks")),
                    statuses = listOf("Issued", "Returned", "Lost"), doneStatuses = listOf("Returned", "Lost")),
            BizKind(id = "fine", label = "Fine", plural = "Fines", icon = "indianrupeesign.circle",
                    fields = listOf(BF(key = BK.title, label = "Who"), BF(key = BK.amount, label = "Amount"), BF(key = BK.date, label = "Date"),
                             BF(key = BK.status, label = "Status"), BF(key = BK.notes, label = "Reason (late, lost, damaged)")),
                    statuses = listOf("Due", "Paid", "Waived"), doneStatuses = listOf("Paid", "Waived"), sign = 1, countWhen = "Due"),
            BizKind(id = "reserve", label = "Reservation", plural = "Reservations", icon = "bookmark.fill",
                    fields = listOf(BF(key = BK.title, label = "Reserved for"), BF(key = BK.phone, label = "Phone"), BF(key = BK.date, label = "Asked on"), BF(key = BK.status, label = "Status")),
                    statuses = listOf("Waiting", "Given", "Cancelled"), doneStatuses = listOf("Given", "Cancelled"), clientCanAdd = true),
        ),
        balanceLabel = "Fines due", clientWord = "member", paid = false)

    private val allBase by lazy { listOf(khata, tuition, rent, legalBase, clinic, bills, kids, travel, petcare,
        admissions, vendors, procurement, home, research, farm, lostfound, grievance, marketing, library)
        .filter { !PlayCut.hides(it.module) }.map { if (PlayCut.medical && it.module == "kids") kidsNoMedical else it } }
    private val kidsNoMedical: BizSpec by lazy { kids.variant("Kids",
        kids.parent!!.withFields(kids.parent.fields.map { if (it.key == BK.notes) BF(key = BK.notes, label = "Notes") else it }),
        kids.children.filter { it.id != "vaccine" }) }
    private val allPro by lazy { allBase.map { if (it.module == "legal") legalPro else it } }
    val all: List<BizSpec> get() = if (LawPro.on) allPro else allBase
    fun spec(module: String) = all.firstOrNull { it.module == module }
}


/** School & college lists and rules, the same on iPhone, Android and the PC. */
object School {
    const val STAFF_ONLY = "Staff only (not the parent)"
    val types = listOf("School — State board (SSC)", "School — CBSE", "School — ICSE", "International school (IB / IGCSE / Cambridge)", "Junior college (11th–12th)",
        "Engineering (B.E. / B.Tech)", "Polytechnic (Diploma)", "Law — 3 years (LL.B.)", "Law — 5 years (B.A. / B.B.A. LL.B.)", "B.Pharm", "D.Pharm", "Other college / course")
    val branches = listOf("Artificial Intelligence & ML", "Computer", "Information Technology", "Civil", "Mechanical", "Electrical", "Electronics & Telecommunication",
        "Electronics", "Chemical", "Data Science", "Automobile")
    val streams = listOf("Science", "Commerce", "Arts", "Vocational (MCVC)")
    val feeHeads = listOf("Admission", "Tuition", "Term", "Exam", "Development", "Library", "Laboratory", "Transport", "Hostel", "Uniform & books", "Activity", "Other")
    val results = listOf("Passed", "Promoted", "Promoted with KT (ATKT)", "Failed", "Detained / year down", "Passed out")
    /** Results that move the student up to the next standard or year. */
    val movesUp = setOf("Passed", "Promoted", "Promoted with KT (ATKT)")
    val extras = listOf("Standard / year", "Division", "Roll no.", "GR no.", "Govt ID (APAAR / PEN / Saral)", "Branch / stream", "Custom branch / course",
        "Board / university", "Affiliated to", "Examining body", "Academic year", "Date of birth", "Gender", "Blood group", "Address",
        "Father's name", "Father's phone", "Mother's name", "Mother's phone", "Parent / guardian", "Parent email", "Parent occupation",
        "Emergency contact name", "Emergency contact phone", "Emergency relation", "Previous school / college", "Marks / %", "Category",
        "Source (walk-in, website, referral)", "Special notes (medical, allergy)", "Transport (bus route)")

    /** How many years a course runs (0 = school standards). */
    fun years(type: String): Int = when {
        type.startsWith("Engineering") || type == "B.Pharm" -> 4
        type.startsWith("Polytechnic") || type.startsWith("Law — 3") -> 3
        type.startsWith("Law — 5") -> 5
        type == "D.Pharm" || type.startsWith("Junior college") -> 2
        type.startsWith("Other college") -> 3
        else -> 0
    }
    private val school = listOf("Nursery", "Jr. KG", "Sr. KG", "1st", "2nd", "3rd", "4th", "5th", "6th", "7th", "8th", "9th", "10th")
    private val eng = listOf("FE", "SE", "TE", "BE")
    fun yearName(n: Int) = when (n) { 1 -> "1st year"; 2 -> "2nd year"; 3 -> "3rd year"; else -> "${n}th year" }
    /** Standards / years to pick from for this kind of institution. */
    fun grades(type: String): List<String> = when {
        type.startsWith("Junior college") -> listOf("11th", "12th")
        years(type) > 0 -> (1..years(type)).map { yearName(it) }
        type.startsWith("International") -> school + listOf("11th (IB DP 1)", "12th (IB DP 2)")
        else -> school
    }
    /**
     * The next standard or year after a pass / promotion; "" = the course is over (passed out).
     * Understands "8th", "Std 8", "FE/SE/TE/BE", "2nd year", "Jr. KG".
     */
    fun next(type: String, current: String): String {
        val c = current.trim()
        eng.indexOfFirst { c.equals(it, true) }.takeIf { it >= 0 }?.let { return eng.getOrNull(it + 1) ?: "" }
        school.indexOfFirst { c.equals(it, true) }.takeIf { it >= 0 }?.let { i ->
            return if (i + 1 < school.size) school[i + 1] else if (type.startsWith("International")) "11th (IB DP 1)" else ""
        }
        val n = Regex("\\d+").find(c)?.value?.toIntOrNull() ?: return ""
        val max = if (years(type) > 0) years(type) else if (type.startsWith("International")) 12 else 10
        val last = if (type.startsWith("Junior college")) 12 else max
        if (n >= last) return ""
        return if (c.contains("year", true) || years(type) > 0 && !type.startsWith("Junior")) yearName(n + 1)
            else { val m = n + 1; m.toString() + when { m % 100 in 11..13 -> "th"; m % 10 == 1 -> "st"; m % 10 == 2 -> "nd"; m % 10 == 3 -> "rd"; else -> "th" } }
    }
}