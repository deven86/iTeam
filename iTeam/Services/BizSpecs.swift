import Foundation
import SwiftUI

/// Field slots every business record has. Each module decides what they mean.
enum BizKey: String { case title, subtitle, phone, amount, date, due, status, notes }

struct BizField {
    let key: BizKey
    let label: String
    var options: [String] = []
}

/// Law Pro: a switch on the Legal home. Off = the simple module; on = matter sheet, deadlines, orders, cause list,
/// case team, company view and analysis.
enum LawPro {
    static let key = "legal.pro"
    static var on: Bool { UserDefaults.standard.bool(forKey: key) }
    /// The matter sheet (kept as extra fields on the matter).
    static let sheet = ["Case type", "Case number", "CNR number", "Court / bench", "Judge", "Petitioner / plaintiff", "Respondent / defendant",
                        "We appear for", "Opposite advocate", "Acts & sections", "Filing date", "Advocate in charge", LawPro.onRecord]
    /// 21 Dec 2026: the advocate on record or counsel, on a matter I keep as the CLIENT. Fee receipts are in this name.
    static let onRecord = "Advocate on record / counsel"
}

/// A kind of record inside a module (customer, payment, student, attendance…).
struct BizKind {
    let id: String
    let label: String
    let plural: String
    let icon: String
    let fields: [BizField]
    var statuses: [String] = []
    /// Statuses that mean "finished" (no reminder, not owed).
    var doneStatuses: [String] = []
    /// A person or thing that can be linked to an iTeam contact (they then see their own records).
    var linkable = false
    /// +1 adds to what the client owes, -1 reduces it, 0 = not money.
    var sign: Double = 0
    /// Only counts while in this status (e.g. a fee counts while "Due").
    var countWhen: String? = nil
    /// The linked client/parent/tenant can add this kind (a question, a complaint).
    var clientCanAdd = false
    /// The linked client answers this kind by changing its status (approval, e-vakalatnama, homework done).
    var clientAnswers = false
    /// Extra text fields kept in `extra` (label = key).
    var extras: [String] = []
}

struct BizSpec {
    let module: String
    let tab: Router.TabID
    let title: String
    let icon: String
    let colors: [UInt32]
    /// Top-level kind (customers, students…); nil = a flat list (Bills).
    let parent: BizKind?
    let children: [BizKind]
    let balanceLabel: String
    let clientWord: String
    var paid = true

    /// Every module with a parent record (matter, customer, tenant, patient…) gets Comments as its last section:
    /// the owner, the team in a shared group and the linked client can all comment.
    static let comment = BizKind(id: "comment", label: bizL("Comment"), plural: bizL("Comments"), icon: "bubble.left.and.bubble.right",
                                 fields: [.init(key: .title, label: bizL("Comment")), .init(key: .date, label: bizL("Date"))], clientCanAdd: true)

    init(module: String, tab: Router.TabID, title: String, icon: String, colors: [UInt32], parent: BizKind?, children: [BizKind],
         balanceLabel: String, clientWord: String, paid: Bool = true) {
        self.module = module; self.tab = tab; self.title = title; self.icon = icon; self.colors = colors; self.parent = parent
        // A module can bring its own Comments kind (Legal: team-only notes); otherwise the shared one is added.
        self.children = parent == nil || children.contains(where: { $0.id == "comment" }) ? children : children + [BizSpec.comment]
        self.balanceLabel = balanceLabel; self.clientWord = clientWord; self.paid = paid
    }

    func kind(_ id: String) -> BizKind? { parent?.id == id ? parent : children.first { $0.id == id } }
    var flat: BizKind? { parent == nil ? children.first : nil }
}

/// Display text for the record engine, in the app's language (the English stays the key; statuses and options are stored in English).
func bizL(_ en: String) -> String { String(localized: String.LocalizationValue(en)) }

enum BizSpecs {
    static let khata = BizSpec(
        module: "khata", tab: .khata, title: bizL("Shop & Khata"), icon: Currency.icon(".circle.fill"), colors: [0xF7971E, 0xFFD200],
        parent: BizKind(id: "customer", label: bizL("Customer"), plural: bizL("Customers"), icon: "person.crop.circle",
                        fields: [.init(key: .title, label: bizL("Name")), .init(key: .phone, label: bizL("Phone")), .init(key: .notes, label: bizL("Notes"))],
                        linkable: true),
        children: [
            BizKind(id: "gave", label: bizL("You gave (credit)"), plural: bizL("Credit"), icon: "arrow.up.circle.fill",
                    fields: [.init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Date")), .init(key: .notes, label: bizL("Items / note"))], sign: 1),
            BizKind(id: "got", label: bizL("You got (payment)"), plural: bizL("Payments"), icon: "arrow.down.circle.fill",
                    fields: [.init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Date")), .init(key: .subtitle, label: bizL("Mode"), options: ["Cash", "UPI", "Card", "Bank"]), .init(key: .notes, label: bizL("Note"))], sign: -1),
        ],
        balanceLabel: bizL("To collect"), clientWord: bizL("customer"))

    static let tuition = BizSpec(
        module: "tuition", tab: .tuition, title: bizL("Tuition & Classes"), icon: "graduationcap.fill", colors: [0x00C9FF, 0x92FE9D],
        parent: BizKind(id: "student", label: bizL("Student"), plural: bizL("Students"), icon: "person.crop.circle",
                        fields: [.init(key: .title, label: bizL("Student name")), .init(key: .subtitle, label: bizL("Class / batch")), .init(key: .phone, label: bizL("Parent phone")), .init(key: .notes, label: bizL("Notes"))],
                        linkable: true),
        children: [
            BizKind(id: "attendance", label: bizL("Attendance"), plural: bizL("Attendance"), icon: "checkmark.circle",
                    fields: [.init(key: .date, label: bizL("Date")), .init(key: .status, label: bizL("Status"))], statuses: ["Present", "Absent", "Late"]),
            BizKind(id: "fee", label: bizL("Fee"), plural: bizL("Fees"), icon: Currency.icon(".circle"),
                    fields: [.init(key: .title, label: bizL("For (e.g. November)")), .init(key: .amount, label: bizL("Amount")), .init(key: .due, label: bizL("Due date")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Due", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Due"),
            BizKind(id: "homework", label: bizL("Homework"), plural: bizL("Homework"), icon: "book.closed",
                    fields: [.init(key: .title, label: bizL("Homework")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Details"))],
                    statuses: ["Assigned", "Done"], doneStatuses: ["Done"], clientAnswers: true),
            BizKind(id: "progress", label: bizL("Test / progress"), plural: bizL("Progress"), icon: "chart.line.uptrend.xyaxis",
                    fields: [.init(key: .title, label: bizL("Test / topic")), .init(key: .subtitle, label: bizL("Marks")), .init(key: .date, label: bizL("Date")), .init(key: .notes, label: bizL("Remarks"))]),
        ],
        balanceLabel: bizL("Fees due"), clientWord: bizL("parent"))

    static let rent = BizSpec(
        module: "rent", tab: .rent, title: bizL("Property & Rent"), icon: "house.and.flag.fill", colors: [0x8E2DE2, 0x4A00E0],
        parent: BizKind(id: "tenant", label: bizL("Tenant"), plural: bizL("Tenants"), icon: "person.crop.circle",
                        fields: [.init(key: .title, label: bizL("Tenant name")), .init(key: .subtitle, label: bizL("Property / flat")), .init(key: .amount, label: bizL("Monthly rent")),
                                 .init(key: .due, label: bizL("Next rent due")), .init(key: .date, label: bizL("Agreement start")), .init(key: .phone, label: bizL("Phone")),
                                 .init(key: .notes, label: bizL("Deposit, agreement…"))],
                        linkable: true, extras: ["Yearly raise %"]),
        children: [
            BizKind(id: "charge", label: bizL("Rent / charge"), plural: bizL("Charges"), icon: "doc.text",
                    fields: [.init(key: .title, label: bizL("For (e.g. Rent Dec)")), .init(key: .amount, label: bizL("Amount")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Due", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Due"),
            BizKind(id: "payment", label: bizL("Payment received"), plural: bizL("Payments"), icon: "arrow.down.circle.fill",
                    fields: [.init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Date")), .init(key: .subtitle, label: bizL("Mode"), options: ["Cash", "UPI", "Bank", "Cheque"]), .init(key: .notes, label: bizL("Note"))]),
            BizKind(id: "issue", label: bizL("Maintenance / damage / complaint"), plural: bizL("Maintenance, damage & complaints"), icon: "wrench.and.screwdriver",
                    fields: [.init(key: .title, label: bizL("Problem")), .init(key: .subtitle, label: bizL("Type"), options: ["Maintenance", "Damage", "Complaint"]),
                             .init(key: .date, label: bizL("Reported")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Details"))],
                    statuses: ["Open", "In progress", "Fixed"], doneStatuses: ["Fixed"], clientCanAdd: true),
            BizKind(id: "agreement", label: bizL("Agreement / document"), plural: bizL("Agreements & documents"), icon: "doc.text.magnifyingglass",
                    fields: [.init(key: .title, label: bizL("Document")), .init(key: .date, label: bizL("Date")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Notes"))],
                    statuses: ["Waiting for tenant", "Accepted", "Declined"], doneStatuses: ["Accepted"], clientAnswers: true),
        ],
        balanceLabel: bizL("Rent due"), clientWord: bizL("tenant"))

    static let legalBase = BizSpec(
        module: "legal", tab: .legal, title: bizL("Legal Matters"), icon: "building.columns.fill", colors: [0x232526, 0x414345],
        parent: BizKind(id: "case", label: bizL("Matter"), plural: bizL("Matters"), icon: "folder.fill",
                        fields: [.init(key: .title, label: bizL("Matter / parties")), .init(key: .subtitle, label: bizL("Court & case no.")), .init(key: .phone, label: bizL("Client phone")),
                                 .init(key: .status, label: bizL("Stage")), .init(key: .notes, label: bizL("Facts / notes"))],
                        statuses: ["Filing", "Pending", "Arguments", "Reserved", "Disposed"], doneStatuses: ["Disposed"], linkable: true),
        children: [
            BizKind(id: "hearing", label: bizL("Hearing"), plural: bizL("Hearings"), icon: "calendar",
                    fields: [.init(key: .date, label: bizL("Date")), .init(key: .title, label: bizL("Purpose")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("What happened / next step"))],
                    statuses: ["Upcoming", "Done", "Adjourned"], doneStatuses: ["Done", "Adjourned"]),
            BizKind(id: "update", label: bizL("Client update"), plural: bizL("Updates"), icon: "text.bubble",
                    fields: [.init(key: .title, label: bizL("Update")), .init(key: .date, label: bizL("Date")), .init(key: .notes, label: bizL("Details"))]),
            BizKind(id: "question", label: bizL("Client question"), plural: bizL("Client questions"), icon: "questionmark.bubble",
                    fields: [.init(key: .title, label: bizL("Question")), .init(key: .date, label: bizL("Asked")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Answer"))],
                    statuses: ["Open", "Answered"], doneStatuses: ["Answered"], clientCanAdd: true),
            BizKind(id: "approval", label: bizL("Client approval"), plural: bizL("Approvals from client"), icon: "checkmark.seal",
                    fields: [.init(key: .title, label: bizL("What needs the client's OK")), .init(key: .date, label: bizL("Asked")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Details"))],
                    statuses: ["Waiting for client", "Approved", "Rejected"], doneStatuses: ["Approved", "Rejected"], clientAnswers: true),
            BizKind(id: "vakalat", label: bizL("e-Vakalatnama"), plural: bizL("e-Vakalatnama"), icon: "signature",
                    fields: [.init(key: .title, label: bizL("Court & matter")), .init(key: .date, label: bizL("Requested")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Advocate(s) / terms"))],
                    statuses: ["Waiting for client", "Signed", "Declined"], doneStatuses: ["Signed", "Declined"], clientAnswers: true),
            BizKind(id: "fee", label: bizL("Fee"), plural: bizL("Fees"), icon: Currency.icon(".circle"),
                    fields: [.init(key: .title, label: bizL("For")), .init(key: .amount, label: bizL("Amount")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Due", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Due"),
            // Case expenses — separate from fees. "To recover" counts in what the client owes; written into Finance.
            BizKind(id: "expense", label: bizL("Case expense"), plural: bizL("Case expenses"), icon: "receipt",
                    fields: [.init(key: .subtitle, label: bizL("Type"), options: LegalMoney.expenseTypes),
                             .init(key: .title, label: bizL("What for")), .init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Date")),
                             .init(key: .status, label: bizL("Recover from client?")), .init(key: .notes, label: bizL("Note (receipt photo goes in Fees & receipts)"))],
                    statuses: ["To recover", "Recovered", "Not recoverable"], doneStatuses: ["Recovered", "Not recoverable"], sign: 1, countWhen: "To recover",
                    extras: ["Paid by (advocate / client / firm)", "Payment mode"]),
            BizKind(id: "comment", label: bizL("Comment"), plural: bizL("Comments"), icon: "bubble.left.and.bubble.right",
                    fields: [.init(key: .title, label: bizL("Comment (use @name to notify someone)")),
                             .init(key: .subtitle, label: bizL("Who can see it"), options: ["Everyone on this matter", "Team only (not the client)"]),
                             .init(key: .date, label: bizL("Date"))], clientCanAdd: true),
        ],
        balanceLabel: bizL("Due from client"), clientWord: bizL("client"))

    /// Law Pro (a switch on the Legal home): the full matter sheet, deadlines and orders on top of the simple module.
    /// The same records, so a matter made with Pro still opens on a phone where Pro is off (the extra parts are hidden).
    static let legalPro: BizSpec = {
        let b = legalBase
        var matter = b.parent!
        matter.extras = LawPro.sheet
        var kids = b.children
        let deadline = BizKind(id: "deadline", label: bizL("Deadline"), plural: bizL("Deadlines & limitation"), icon: "alarm",
                               fields: [.init(key: .title, label: bizL("What is due (reply, limitation, compliance)")), .init(key: .due, label: bizL("Due date")),
                                        .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Details"))],
                               statuses: ["Open", "Done"], doneStatuses: ["Done"])
        let order = BizKind(id: "order", label: bizL("Order"), plural: bizL("Orders"), icon: "doc.text.magnifyingglass",
                            fields: [.init(key: .date, label: bizL("Order date")), .init(key: .title, label: bizL("Gist of the order")),
                                     .init(key: .status, label: bizL("Type")), .init(key: .notes, label: bizL("Directions / what to comply with"))],
                            statuses: ["Interim", "Stay", "Final", "Other"], doneStatuses: ["Interim", "Stay", "Final", "Other"])
        let at = (kids.firstIndex { $0.id == "hearing" } ?? -1) + 1
        kids.insert(contentsOf: [deadline, order], at: at)
        return BizSpec(module: b.module, tab: b.tab, title: bizL("Law Pro"), icon: b.icon, colors: b.colors, parent: matter, children: kids,
                       balanceLabel: b.balanceLabel, clientWord: b.clientWord)
    }()
    static var legal: BizSpec { LawPro.on ? legalPro : legalBase }

    static let clinic = BizSpec(
        module: "clinic", tab: .clinic, title: bizL("Clinic Desk"), icon: "cross.case.fill", colors: [0x11998E, 0x38EF7D],
        parent: BizKind(id: "patient", label: bizL("Patient"), plural: bizL("Patients"), icon: "person.crop.circle",
                        fields: [.init(key: .title, label: bizL("Patient name")), .init(key: .subtitle, label: bizL("Age / gender")), .init(key: .phone, label: bizL("Phone")), .init(key: .notes, label: bizL("History, allergies"))],
                        linkable: true),
        children: [
            BizKind(id: "appointment", label: bizL("Appointment"), plural: bizL("Appointments"), icon: "calendar.badge.clock",
                    fields: [.init(key: .date, label: bizL("Date & time")), .init(key: .title, label: bizL("Reason")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Booked", "Arrived", "Done", "Missed", "Cancelled"], doneStatuses: ["Done", "Missed", "Cancelled"]),
            BizKind(id: "visit", label: bizL("Visit note"), plural: bizL("Visit notes"), icon: "note.text",
                    fields: [.init(key: .date, label: bizL("Date")), .init(key: .title, label: bizL("Complaint")), .init(key: .notes, label: bizL("Findings & advice"))]),
            BizKind(id: "bill", label: bizL("Bill"), plural: bizL("Bills"), icon: Currency.icon(".circle"),
                    fields: [.init(key: .title, label: bizL("For")), .init(key: .amount, label: bizL("Amount")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Due", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Due"),
        ],
        balanceLabel: bizL("Bills due"), clientWord: bizL("patient"))

    static let bills = BizSpec(
        module: "bills", tab: .bills, title: bizL("Bills & Renewals"), icon: "calendar.badge.exclamationmark", colors: [0xFF512F, 0xDD2476],
        parent: nil,
        children: [
            BizKind(id: "bill", label: bizL("Bill / renewal"), plural: bizL("Bills"), icon: "doc.text",
                    fields: [.init(key: .title, label: bizL("What (electricity, insurance, PUC…)")), .init(key: .amount, label: bizL("Amount")), .init(key: .due, label: bizL("Due date")),
                             .init(key: .subtitle, label: bizL("Repeats"), options: ["Once", "Monthly", "Every 3 months", "Yearly"]), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Account no., notes"))],
                    statuses: ["Due", "Approving", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Due"),
        ],
        balanceLabel: bizL("Due"), clientWord: bizL(""), paid: false)

    static let kids = BizSpec(
        module: "kids", tab: .kids, title: bizL("Kids"), icon: "figure.and.child.holdinghands", colors: [0xFDC830, 0xF37335],
        parent: BizKind(id: "child", label: bizL("Child"), plural: bizL("Children"), icon: "face.smiling",
                        fields: [.init(key: .title, label: bizL("Name")), .init(key: .date, label: bizL("Birth date")), .init(key: .subtitle, label: bizL("School & class")),
                                 .init(key: .phone, label: bizL("School / teacher phone")), .init(key: .notes, label: bizL("Allergies, blood group, notes"))],
                        linkable: true),
        children: [
            BizKind(id: "vaccine", label: bizL("Vaccination"), plural: bizL("Vaccinations"), icon: "syringe",
                    fields: [.init(key: .title, label: bizL("Vaccine")), .init(key: .due, label: bizL("Due date")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Doctor / notes"))],
                    statuses: ["Due", "Done"], doneStatuses: ["Done"]),
            BizKind(id: "event", label: bizL("School event"), plural: bizL("School events"), icon: "calendar",
                    fields: [.init(key: .title, label: bizL("What (PTM, exam, trip…)")), .init(key: .date, label: bizL("Date & time")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Notes"))],
                    statuses: ["Upcoming", "Done"], doneStatuses: ["Done"]),
            BizKind(id: "fee", label: bizL("School fee"), plural: bizL("Fees"), icon: Currency.icon(".circle"),
                    fields: [.init(key: .title, label: bizL("For")), .init(key: .amount, label: bizL("Amount")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Due", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Due"),
            BizKind(id: "timetable", label: bizL("Timetable / class"), plural: bizL("Timetable"), icon: "clock",
                    fields: [.init(key: .title, label: bizL("Class / activity")), .init(key: .subtitle, label: bizL("Day"), options: ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]),
                             .init(key: .notes, label: bizL("Time, teacher, place"))]),
        ],
        balanceLabel: bizL("Fees due"), clientWord: bizL("family member"), paid: false)

    static let travel = BizSpec(
        module: "travel", tab: .travel, title: bizL("Travel Planner"), icon: "airplane.departure", colors: [0x2193B0, 0x6DD5ED],
        parent: BizKind(id: "trip", label: bizL("Trip"), plural: bizL("Trips"), icon: "suitcase.rolling.fill",
                        fields: [.init(key: .title, label: bizL("Destination / trip name")), .init(key: .date, label: bizL("Start")), .init(key: .due, label: bizL("End")),
                                 .init(key: .subtitle, label: bizL("Who's going")), .init(key: .amount, label: bizL("Budget")), .init(key: .notes, label: bizL("Notes"))],
                        linkable: true),
        children: [
            BizKind(id: "day", label: bizL("Day plan"), plural: bizL("Itinerary"), icon: "map",
                    fields: [.init(key: .date, label: bizL("Day")), .init(key: .title, label: bizL("Plan (places, activities)")), .init(key: .notes, label: bizL("Details, timings"))]),
            BizKind(id: "booking", label: bizL("Booking"), plural: bizL("Bookings"), icon: "ticket",
                    fields: [.init(key: .subtitle, label: bizL("Type"), options: ["Flight", "Train", "Bus", "Hotel", "Cab", "Activity", "Other"]),
                             .init(key: .title, label: bizL("Details (PNR, hotel name…)")), .init(key: .date, label: bizL("Date & time")),
                             .init(key: .phone, label: bizL("Confirmation / PNR no.")), .init(key: .amount, label: bizL("Cost")), .init(key: .notes, label: bizL("Notes"))], sign: 1),
            BizKind(id: "packing", label: bizL("Packing item"), plural: bizL("Packing list"), icon: "checklist",
                    fields: [.init(key: .title, label: bizL("Item")), .init(key: .subtitle, label: bizL("Who packs it")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["To pack", "Packed"], doneStatuses: ["Packed"]),
            BizKind(id: "expense", label: bizL("Expense"), plural: bizL("Expenses"), icon: Currency.icon(".circle"),
                    fields: [.init(key: .title, label: bizL("For")), .init(key: .amount, label: bizL("Amount")), .init(key: .subtitle, label: bizL("Paid by")), .init(key: .date, label: bizL("Date"))], sign: 1),
        ],
        balanceLabel: bizL("Spent"), clientWord: bizL("travel group"), paid: false)

    static let petcare = BizSpec(
        module: "petcare", tab: .petcare, title: bizL("Pet Care"), icon: "pawprint.fill", colors: [0xEA580C, 0xF59E0B],
        parent: BizKind(id: "pet", label: bizL("Pet"), plural: bizL("Pets"), icon: "pawprint.circle.fill",
                        fields: [.init(key: .title, label: bizL("Pet name")), .init(key: .subtitle, label: bizL("Species"), options: ["Dog", "Cat", "Bird", "Rabbit", "Fish", "Other"]),
                                 .init(key: .date, label: bizL("Birth date")), .init(key: .phone, label: bizL("Vet phone")), .init(key: .notes, label: bizL("Notes, allergies, diet"))],
                        linkable: true, extras: ["Breed", "Weight (kg)", "Microchip / tag ID"]),
        children: [
            BizKind(id: "vaccine", label: bizL("Vaccination"), plural: bizL("Vaccinations"), icon: "syringe",
                    fields: [.init(key: .title, label: bizL("Vaccine")), .init(key: .date, label: bizL("Given on")), .init(key: .due, label: bizL("Next booster")),
                             .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Batch / vet"))],
                    statuses: ["Due", "Done"], doneStatuses: ["Done"]),
            BizKind(id: "deworming", label: bizL("Deworming / tick & flea"), plural: bizL("Deworming"), icon: "pills",
                    fields: [.init(key: .title, label: bizL("Treatment")), .init(key: .date, label: bizL("Given on")), .init(key: .due, label: bizL("Next due")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Due", "Done"], doneStatuses: ["Done"]),
            BizKind(id: "medication", label: bizL("Medicine"), plural: bizL("Medicines"), icon: "pills.fill",
                    fields: [.init(key: .title, label: bizL("Medicine")), .init(key: .subtitle, label: bizL("Dose")), .init(key: .date, label: bizL("Daily time")), .init(key: .notes, label: bizL("Instructions"))]),
            BizKind(id: "feeding", label: bizL("Feeding"), plural: bizL("Feeding"), icon: "fork.knife",
                    fields: [.init(key: .title, label: bizL("Meal (e.g. Breakfast)")), .init(key: .subtitle, label: bizL("Food & quantity")), .init(key: .date, label: bizL("Daily time"))]),
            BizKind(id: "vet", label: bizL("Vet visit"), plural: bizL("Vet visits"), icon: "cross.case",
                    fields: [.init(key: .date, label: bizL("Date")), .init(key: .title, label: bizL("Reason")), .init(key: .amount, label: bizL("Cost")), .init(key: .notes, label: bizL("Diagnosis / advice"))]),
            BizKind(id: "grooming", label: bizL("Grooming / training"), plural: bizL("Grooming & training"), icon: "scissors",
                    fields: [.init(key: .date, label: bizL("Date")), .init(key: .title, label: bizL("What")), .init(key: .amount, label: bizL("Cost")), .init(key: .notes, label: bizL("Notes"))]),
            BizKind(id: "weight", label: bizL("Weight"), plural: bizL("Weight log"), icon: "scalemass",
                    fields: [.init(key: .date, label: bizL("Date")), .init(key: .title, label: bizL("Weight (kg)"))]),
        ],
        balanceLabel: bizL("Spent"), clientWord: bizL("pet parent"))

    // MARK: Admissions (schools & colleges)
    // School & college (18 Dec 2026, same keys as Android/PC): every kind of institution, full student file, parents and
    // emergency contact, fees into the company's Finance, attendance, homework, marks & mark sheet, results with promotion
    // (pass / promoted / KT / fail), teacher notes, notices, meetings, grievances and feedback.
    static let admissions = BizSpec(
        module: "admissions", tab: .admissions, title: bizL("Admissions & School"), icon: "graduationcap.circle.fill", colors: [0x00B4DB, 0x0083B0],
        parent: BizKind(id: "applicant", label: bizL("Student"), plural: bizL("Students"), icon: "person.crop.circle.badge.plus",
                        fields: [.init(key: .title, label: bizL("Student name")), .init(key: .subtitle, label: bizL("Institution / course"), options: School.types),
                                 .init(key: .phone, label: bizL("Parent / student phone")), .init(key: .date, label: bizL("Enquiry / registration date")),
                                 .init(key: .status, label: bizL("Stage")), .init(key: .notes, label: bizL("Notes"))],
                        statuses: ["Enquiry", "Registered", "Applied", "Documents pending", "Test / interview", "Selected", "Waitlisted", "Admitted", "Studying",
                                   "Passed out", "Left / TC issued", "Rejected", "Withdrawn"],
                        doneStatuses: ["Passed out", "Left / TC issued", "Rejected", "Withdrawn"], linkable: true,
                        extras: School.extras),
        children: [
            BizKind(id: "followup", label: bizL("Enquiry follow-up"), plural: bizL("Enquiry follow-ups"), icon: "phone.arrow.up.right",
                    fields: [.init(key: .date, label: bizL("Date & time")), .init(key: .title, label: bizL("Call / visit about")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Outcome"))],
                    statuses: ["Planned", "Done", "No answer"], doneStatuses: ["Done", "No answer"]),
            BizKind(id: "test", label: bizL("Entrance test / interview"), plural: bizL("Tests & interviews"), icon: "pencil.and.list.clipboard",
                    fields: [.init(key: .date, label: bizL("Date & time")), .init(key: .title, label: bizL("Test / interview")), .init(key: .status, label: bizL("Result")), .init(key: .notes, label: bizL("Marks, remarks"))],
                    statuses: ["Scheduled", "Passed", "Failed", "Absent"], doneStatuses: ["Passed", "Failed", "Absent"]),
            BizKind(id: "document", label: bizL("Document"), plural: bizL("Documents checklist"), icon: "doc.badge.ellipsis",
                    fields: [.init(key: .title, label: bizL("Document (LC / TC, marksheet, birth certificate, Aadhaar, photos…)")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Notes"))],
                    statuses: ["Pending", "Received", "Verified"], doneStatuses: ["Verified"], clientCanAdd: true),
            BizKind(id: "fee", label: bizL("Fee"), plural: bizL("Fees"), icon: Currency.icon(".circle"),
                    fields: [.init(key: .subtitle, label: bizL("Fee head"), options: School.feeHeads), .init(key: .title, label: bizL("For (term 1, year 2026-27…)")),
                             .init(key: .amount, label: bizL("Amount")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Notes / concession"))],
                    statuses: ["Due", "Paid", "Waived"], doneStatuses: ["Paid", "Waived"], sign: 1, countWhen: "Due"),
            BizKind(id: "payment", label: bizL("Payment received"), plural: bizL("Payments"), icon: "arrow.down.circle.fill",
                    fields: [.init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Date")), .init(key: .subtitle, label: bizL("Mode"), options: ["Cash", "UPI", "Bank", "Cheque", "DD"]), .init(key: .notes, label: bizL("Receipt no."))]),
            BizKind(id: "attendance", label: bizL("Attendance"), plural: bizL("Attendance"), icon: "checkmark.circle",
                    fields: [.init(key: .date, label: bizL("Date")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Note"))],
                    statuses: ["Present", "Absent", "Late", "Leave"], doneStatuses: ["Present", "Absent", "Late", "Leave"]),
            BizKind(id: "homework", label: bizL("Homework"), plural: bizL("Homework"), icon: "book.closed",
                    fields: [.init(key: .title, label: bizL("Homework")), .init(key: .subtitle, label: bizL("Subject")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Details"))],
                    statuses: ["Assigned", "Submitted", "Checked", "Not done"], doneStatuses: ["Checked", "Not done"], clientAnswers: true),
            BizKind(id: "marks", label: bizL("Marks"), plural: bizL("Marks"), icon: "chart.bar.doc.horizontal",
                    fields: [.init(key: .title, label: bizL("Exam (unit test 1, term 1, semester 1, final…)")), .init(key: .subtitle, label: bizL("Subject")),
                             .init(key: .amount, label: bizL("Marks obtained")), .init(key: .date, label: bizL("Date")), .init(key: .status, label: bizL("Result")), .init(key: .notes, label: bizL("Remarks"))],
                    statuses: ["Pass", "Fail", "Absent"], doneStatuses: ["Pass", "Fail", "Absent"], extras: ["Out of", "Grade"]),
            BizKind(id: "result", label: bizL("Year result"), plural: bizL("Results & promotion"), icon: "rosette",
                    fields: [.init(key: .title, label: bizL("Standard / year (e.g. 8th, FY B.Pharm)")), .init(key: .date, label: bizL("Result date")),
                             .init(key: .status, label: bizL("Result")), .init(key: .notes, label: bizL("Remarks"))],
                    statuses: School.results, doneStatuses: School.results, extras: ["Percentage / CGPA", "KT subjects", "Next standard / year"]),
            BizKind(id: "kt", label: bizL("KT / backlog subject"), plural: bizL("KT / backlog"), icon: "exclamationmark.triangle",
                    fields: [.init(key: .title, label: bizL("Subject")), .init(key: .subtitle, label: bizL("Semester / year")), .init(key: .due, label: bizL("Re-exam date")),
                             .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Notes"))],
                    statuses: ["Pending", "Appeared", "Cleared"], doneStatuses: ["Cleared"]),
            BizKind(id: "teachernote", label: bizL("Teacher's note"), plural: bizL("Teachers' notes"), icon: "note.text",
                    fields: [.init(key: .title, label: bizL("Note")), .init(key: .subtitle, label: bizL("Who can see it"), options: ["Parent can see", School.staffOnly]),
                             .init(key: .date, label: bizL("Date")), .init(key: .notes, label: bizL("Details"))]),
            BizKind(id: "notice", label: bizL("Notice"), plural: bizL("Notices"), icon: "megaphone",
                    fields: [.init(key: .title, label: bizL("Notice")), .init(key: .date, label: bizL("Date")), .init(key: .notes, label: bizL("Details"))]),
            BizKind(id: "meeting", label: bizL("Parent meeting"), plural: bizL("Parent meetings"), icon: "person.2",
                    fields: [.init(key: .title, label: bizL("About (PTM, counselling…)")), .init(key: .date, label: bizL("Date & time")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("What was discussed"))],
                    statuses: ["Scheduled", "Done", "Missed"], doneStatuses: ["Done", "Missed"], clientAnswers: true),
            BizKind(id: "grievance", label: bizL("Grievance"), plural: bizL("Grievances"), icon: "exclamationmark.bubble",
                    fields: [.init(key: .title, label: bizL("Grievance")), .init(key: .date, label: bizL("Raised")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Details and action taken"))],
                    statuses: ["Open", "Under review", "Resolved", "Closed"], doneStatuses: ["Resolved", "Closed"], clientCanAdd: true),
            BizKind(id: "feedback", label: bizL("Feedback"), plural: bizL("Feedback"), icon: "star.bubble",
                    fields: [.init(key: .title, label: bizL("Feedback")), .init(key: .subtitle, label: bizL("Rating"), options: ["5 — Excellent", "4 — Good", "3 — Okay", "2 — Poor", "1 — Very poor"]),
                             .init(key: .date, label: bizL("Date")), .init(key: .notes, label: bizL("Details"))], clientCanAdd: true),
        ],
        balanceLabel: bizL("Fees due"), clientWord: bizL("parent"))

    // MARK: Vendors, suppliers & contracts
    static let vendors = BizSpec(
        module: "vendors", tab: .vendors, title: bizL("Vendors & Contracts"), icon: "shippingbox.and.arrow.backward.fill", colors: [0x614385, 0x516395],
        parent: BizKind(id: "vendor", label: bizL("Vendor"), plural: bizL("Vendors"), icon: "building.2",
                        fields: [.init(key: .title, label: bizL("Vendor / supplier name")),
                                 .init(key: .subtitle, label: bizL("Type"), options: ["Supplier", "AMC / service", "Contractor", "Consultant", "Transporter", "Other"]),
                                 .init(key: .phone, label: bizL("Phone")), .init(key: .notes, label: bizL("Address, bank (last 4 digits), notes"))],
                        linkable: true, extras: ["Contact person", "Email", "GSTIN", "PAN", "Rating (1–5)"]),
        children: [
            BizKind(id: "rate", label: bizL("Rate card / quotation"), plural: bizL("Rate cards & quotations"), icon: "list.bullet.rectangle",
                    fields: [.init(key: .title, label: bizL("Item / service")), .init(key: .amount, label: bizL("Rate")), .init(key: .date, label: bizL("Valid from")), .init(key: .due, label: bizL("Valid till")), .init(key: .notes, label: bizL("Unit, terms"))]),
            BizKind(id: "contract", label: bizL("Contract / AMC"), plural: bizL("Contracts & AMCs"), icon: "doc.text.fill",
                    fields: [.init(key: .title, label: bizL("Contract / AMC")), .init(key: .amount, label: bizL("Value")), .init(key: .date, label: bizL("Start")), .init(key: .due, label: bizL("Expiry / renewal")),
                             .init(key: .subtitle, label: bizL("Renews"), options: ["Yearly", "Every 6 months", "Monthly", "Once"]), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Scope, rate revision clause"))],
                    statuses: ["Active", "Renewal due", "Renewed", "Expired", "Cancelled"], doneStatuses: ["Renewed", "Expired", "Cancelled"]),
            BizKind(id: "wo", label: bizL("Work / purchase order"), plural: bizL("Work orders"), icon: "doc.plaintext",
                    fields: [.init(key: .title, label: bizL("WO / PO no. & what")), .init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Issued")), .init(key: .due, label: bizL("Deliver / finish by")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Issued", "In progress", "Delivered", "Cancelled"], doneStatuses: ["Delivered", "Cancelled"]),
            BizKind(id: "challan", label: bizL("Delivery challan"), plural: bizL("Delivery challans"), icon: "shippingbox",
                    fields: [.init(key: .title, label: bizL("Challan no. & items")), .init(key: .date, label: bizL("Received on")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Short / damaged items"))],
                    statuses: ["Received OK", "Short", "Damaged", "Rejected"], doneStatuses: ["Received OK", "Short", "Damaged", "Rejected"]),
            BizKind(id: "bill", label: bizL("Vendor bill"), plural: bizL("Bills"), icon: "doc.text",
                    fields: [.init(key: .title, label: bizL("Bill no. & for")), .init(key: .amount, label: bizL("Amount")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Due", "Approving", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Due"),
            BizKind(id: "payment", label: bizL("Payment made"), plural: bizL("Payments"), icon: "arrow.up.circle.fill",
                    fields: [.init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Date")), .init(key: .subtitle, label: bizL("Mode"), options: ["UPI", "Bank / RTGS", "Cheque", "Cash"]), .init(key: .notes, label: bizL("UTR / cheque no."))]),
        ],
        balanceLabel: bizL("Payable"), clientWord: bizL("vendor"))

    // MARK: My Home
    static let home = BizSpec(
        module: "home", tab: .home, title: bizL("My Home"), icon: "house.fill", colors: [0xF7971E, 0xFFD200],
        parent: BizKind(id: "house", label: bizL("Home"), plural: bizL("Homes"), icon: "house",
                        fields: [.init(key: .title, label: bizL("Home (e.g. Dadar flat)")), .init(key: .subtitle, label: bizL("Address")), .init(key: .notes, label: bizL("Notes"))],
                        linkable: true),
        children: [
            BizKind(id: "utility", label: bizL("Utility bill"), plural: bizL("Electricity, water, gas & internet"), icon: "bolt.fill",
                    fields: [.init(key: .subtitle, label: bizL("Type"), options: ["Electricity", "Water", "Gas", "Internet", "Mobile", "DTH / OTT", "Property tax", "Other"]),
                             .init(key: .title, label: bizL("Month / account")), .init(key: .amount, label: bizL("Amount")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Due", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Due"),
            BizKind(id: "maintenance", label: bizL("Society maintenance"), plural: bizL("Society maintenance"), icon: "building.2",
                    fields: [.init(key: .title, label: bizL("Month / period")), .init(key: .amount, label: bizL("Amount")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Due", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Due"),
            BizKind(id: "appliance", label: bizL("Appliance & warranty"), plural: bizL("Appliances & warranties"), icon: "washer",
                    fields: [.init(key: .title, label: bizL("Appliance")), .init(key: .subtitle, label: bizL("Brand / model / serial")), .init(key: .date, label: bizL("Bought on")),
                             .init(key: .due, label: bizL("Warranty / AMC till")), .init(key: .amount, label: bizL("Price")), .init(key: .notes, label: bizL("Service centre, invoice no."))]),
            BizKind(id: "repair", label: bizL("Repair / service"), plural: bizL("Repairs & services"), icon: "wrench.and.screwdriver",
                    fields: [.init(key: .title, label: bizL("What needs fixing")), .init(key: .subtitle, label: bizL("Type"), options: ["Plumbing", "Electrical", "Carpentry", "Appliance", "Painting", "Pest control", "Cleaning", "Other"]),
                             .init(key: .date, label: bizL("Reported / done")), .init(key: .due, label: bizL("Next service")), .init(key: .amount, label: bizL("Cost")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Who fixed it, phone"))],
                    statuses: ["Requested", "Scheduled", "Done"], doneStatuses: ["Done"]),
            BizKind(id: "laundry", label: bizL("Laundry"), plural: bizL("Laundry & dry cleaning"), icon: "washer.fill",
                    fields: [.init(key: .title, label: bizL("Items (e.g. 5 shirts, 2 sarees)")), .init(key: .subtitle, label: bizL("Type"), options: ["Wash & fold", "Wash & iron", "Iron only", "Dry clean", "Shoes", "Curtains / bedsheets", "Other"]),
                             .init(key: .date, label: bizL("Given on")), .init(key: .due, label: bizL("Ready by")), .init(key: .amount, label: bizL("Charges")), .init(key: .status, label: bizL("Status")),
                             .init(key: .notes, label: bizL("Laundry / dhobi name, phone, receipt no."))],
                    statuses: ["Given", "Ready", "Collected", "Paid"], doneStatuses: ["Collected", "Paid"], sign: 1, countWhen: "Given"),
            BizKind(id: "policy", label: bizL("Insurance / property paper"), plural: bizL("Insurance & property papers"), icon: "doc.text.magnifyingglass",
                    fields: [.init(key: .title, label: bizL("Policy / document")), .init(key: .subtitle, label: bizL("Type"), options: ["Home insurance", "Sale deed", "Agreement", "Share certificate", "Tax receipt", "Other"]),
                             .init(key: .amount, label: bizL("Premium / value")), .init(key: .due, label: bizL("Renew by")), .init(key: .notes, label: bizL("Policy no., insurer"))]),
        ],
        balanceLabel: bizL("Bills due"), clientWord: bizL("family member"), paid: false)

    // MARK: Lost & Found
    static let lostfound = BizSpec(
        module: "lostfound", tab: .lostfound, title: bizL("Lost & Found"), icon: "magnifyingglass.circle.fill", colors: [0xEB3349, 0xF45C43],
        parent: nil,
        children: [
            BizKind(id: "item", label: bizL("Lost or found item"), plural: bizL("Lost & found"), icon: "questionmark.diamond",
                    fields: [.init(key: .subtitle, label: bizL("Lost or found?"), options: ["Lost", "Found"]), .init(key: .title, label: bizL("What (phone, wallet, pet, document…)")),
                             .init(key: .date, label: bizL("When")), .init(key: .notes, label: bizL("Where & how it looks")), .init(key: .phone, label: bizL("Contact phone")),
                             .init(key: .amount, label: bizL("Reward (optional)")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Searching", "Found / returned", "Closed"], doneStatuses: ["Found / returned", "Closed"]),
        ],
        balanceLabel: bizL(""), clientWord: bizL(""), paid: false)

    // MARK: Procurement
    static let procurement = BizSpec(
        module: "procurement", tab: .procurement, title: bizL("Procurement"), icon: "cart.fill.badge.plus", colors: [0x1D976C, 0x93F9B9],
        parent: BizKind(id: "request", label: bizL("Purchase requisition"), plural: bizL("Requisitions"), icon: "doc.badge.plus",
                        fields: [.init(key: .title, label: bizL("What is needed")), .init(key: .subtitle, label: bizL("Department / site")), .init(key: .amount, label: bizL("Budget")),
                                 .init(key: .due, label: bizL("Needed by")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Specs, quantity, reason"))],
                        statuses: ["Draft", "Waiting for approval", "Approved", "Rejected", "Ordered", "Partly delivered", "Delivered", "Closed"],
                        doneStatuses: ["Rejected", "Delivered", "Closed"], linkable: true, extras: ["Quantity", "Requested by", "Project / cost centre"]),
        children: [
            BizKind(id: "quote", label: bizL("Supplier quotation"), plural: bizL("Quotations"), icon: "list.bullet.rectangle.portrait",
                    fields: [.init(key: .title, label: bizL("Supplier")), .init(key: .amount, label: bizL("Quoted amount")), .init(key: .date, label: bizL("Received")), .init(key: .due, label: bizL("Valid till")),
                             .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Delivery days, warranty, terms"))],
                    statuses: ["Received", "Selected", "Rejected"], doneStatuses: ["Selected", "Rejected"]),
            BizKind(id: "approval", label: bizL("Approval"), plural: bizL("Approvals"), icon: "checkmark.seal",
                    fields: [.init(key: .title, label: bizL("What needs approval")), .init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Asked")), .init(key: .status, label: bizL("Decision")), .init(key: .notes, label: bizL("Approver's note"))],
                    statuses: ["Waiting", "Approved", "Rejected"], doneStatuses: ["Approved", "Rejected"], clientAnswers: true),
            BizKind(id: "po", label: bizL("Purchase order"), plural: bizL("Purchase orders"), icon: "doc.plaintext.fill",
                    fields: [.init(key: .title, label: bizL("PO no. & supplier")), .init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Issued")), .init(key: .due, label: bizL("Delivery by")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Issued", "Partly delivered", "Delivered", "Cancelled"], doneStatuses: ["Delivered", "Cancelled"]),
            BizKind(id: "delivery", label: bizL("Delivery / GRN"), plural: bizL("Deliveries"), icon: "shippingbox",
                    fields: [.init(key: .title, label: bizL("Challan / GRN no.")), .init(key: .date, label: bizL("Received")), .init(key: .status, label: bizL("Condition")), .init(key: .notes, label: bizL("Short / damaged items"))],
                    statuses: ["Received OK", "Short", "Damaged", "Rejected"], doneStatuses: ["Received OK", "Short", "Damaged", "Rejected"]),
            BizKind(id: "bill", label: bizL("Supplier bill"), plural: bizL("Bills"), icon: "doc.text",
                    fields: [.init(key: .title, label: bizL("Bill no.")), .init(key: .amount, label: bizL("Amount")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Due", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Due"),
            BizKind(id: "rating", label: bizL("Supplier rating"), plural: bizL("Supplier performance"), icon: "star.leadinghalf.filled",
                    fields: [.init(key: .title, label: bizL("Supplier")), .init(key: .subtitle, label: bizL("Rating"), options: ["★★★★★ Excellent", "★★★★ Good", "★★★ OK", "★★ Poor", "★ Bad"]),
                             .init(key: .notes, label: bizL("On time? Quality? Price?"))]),
        ],
        balanceLabel: bizL("To pay"), clientWord: bizL("requester"))

    // MARK: Grievances (private: raiser ↔ admin, or owner when it's about an admin)
    static let grievance = BizSpec(
        module: "grievance", tab: .grievance, title: bizL("Grievances"), icon: "exclamationmark.bubble.fill", colors: [0xC04848, 0x480048],
        parent: nil,
        children: [
            BizKind(id: "grievance", label: bizL("Grievance"), plural: bizL("Grievances"), icon: "exclamationmark.bubble",
                    fields: [.init(key: .title, label: bizL("Subject")),
                             .init(key: .subtitle, label: bizL("About"), options: ["A member", "An admin", "Work / tasks", "Payment / salary", "Behaviour", "Process", "Other"]),
                             .init(key: .date, label: bizL("Raised")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("What happened, and what would fix it"))],
                    statuses: ["Open", "Under review", "Resolved", "Not upheld", "Closed"], doneStatuses: ["Resolved", "Not upheld", "Closed"], clientAnswers: true,
                    extras: ["Group", "Handled by", "Resolution"]),
        ],
        balanceLabel: bizL(""), clientWord: bizL("handler"), paid: false)

    // MARK: Research
    static let research = BizSpec(
        module: "research", tab: .research, title: bizL("Research"), icon: "magnifyingglass.circle.fill", colors: [0x4776E6, 0x8E54E9],
        parent: BizKind(id: "project", label: bizL("Research project"), plural: bizL("Research projects"), icon: "books.vertical.fill",
                        fields: [.init(key: .title, label: bizL("Topic / question")), .init(key: .subtitle, label: bizL("Type"), options: ["Legal research", "Market research", "Academic / thesis", "Product", "Investment", "Medical", "Other"]),
                                 .init(key: .due, label: bizL("Deadline")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Aim, scope, what I need to find out"))],
                        statuses: ["Planning", "Researching", "Writing", "Done"], doneStatuses: ["Done"], linkable: true),
        children: [
            BizKind(id: "source", label: bizL("Source"), plural: bizL("Sources & references"), icon: "link",
                    fields: [.init(key: .title, label: bizL("Title")), .init(key: .subtitle, label: bizL("Kind"), options: ["Article", "Book", "Judgment / case law", "Website", "Paper", "Report", "Interview", "Data", "Other"]),
                             .init(key: .date, label: bizL("Published / read on")), .init(key: .notes, label: bizL("Link, author, citation, page no.")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["To read", "Read", "Cited"], doneStatuses: ["Read", "Cited"], clientCanAdd: true),
            BizKind(id: "finding", label: bizL("Finding / note"), plural: bizL("Findings & notes"), icon: "lightbulb.fill",
                    fields: [.init(key: .title, label: bizL("Finding")), .init(key: .notes, label: bizL("Details, quotes, how sure")), .init(key: .date, label: bizL("Date"))], clientCanAdd: true),
            BizKind(id: "question", label: bizL("Open question"), plural: bizL("Open questions"), icon: "questionmark.circle",
                    fields: [.init(key: .title, label: bizL("Question")), .init(key: .notes, label: bizL("Ideas, who to ask")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Open", "Answered"], doneStatuses: ["Answered"], clientCanAdd: true),
            BizKind(id: "milestone", label: bizL("Milestone"), plural: bizL("Milestones"), icon: "flag.fill",
                    fields: [.init(key: .title, label: bizL("Milestone")), .init(key: .due, label: bizL("Due")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["To do", "Done"], doneStatuses: ["Done"]),
        ],
        balanceLabel: bizL(""), clientWord: bizL("co-researcher"), paid: false)

    // MARK: Farm (animals, dairy, poultry, crops)
    static let farm = BizSpec(
        module: "farm", tab: .farm, title: bizL("Farm"), icon: "leaf.fill", colors: [0x56AB2F, 0xA8E063],
        parent: BizKind(id: "farmunit", label: bizL("Farm"), plural: bizL("Farms"), icon: "house.lodge.fill",
                        fields: [.init(key: .title, label: bizL("Farm name")), .init(key: .subtitle, label: bizL("Type"), options: ["Dairy", "Poultry", "Goat / sheep", "Crops", "Fishery", "Mixed", "Other"]),
                                 .init(key: .phone, label: bizL("Manager phone")), .init(key: .notes, label: bizL("Village, area (acres), notes")), .init(key: .status, label: bizL("Status"))],
                        statuses: ["Active", "Closed"], doneStatuses: ["Closed"], linkable: true),
        children: [
            BizKind(id: "animals", label: bizL("Animal batch"), plural: bizL("Animals"), icon: "pawprint.fill",
                    fields: [.init(key: .title, label: bizL("How many (e.g. 100 chickens, 12 buffaloes)")), .init(key: .subtitle, label: bizL("Animal"), options: ["Cow", "Buffalo", "Goat", "Sheep", "Chicken", "Duck", "Pig", "Fish", "Horse", "Other"]),
                             .init(key: .date, label: bizL("Bought / born on")), .init(key: .amount, label: bizL("Value")), .init(key: .status, label: bizL("Status")),
                             .init(key: .notes, label: bizL("Breed, tag / QR numbers (1–100), vaccinations, photos in Documents"))],
                    statuses: ["Healthy", "Sick", "Sold", "Died"], doneStatuses: ["Sold", "Died"], clientCanAdd: true),
            BizKind(id: "produce", label: bizL("Milk / eggs / wool"), plural: bizL("Milk, eggs & produce"), icon: "drop.fill",
                    fields: [.init(key: .title, label: bizL("Quantity (e.g. 24 L, 180 eggs, 5 kg wool)")), .init(key: .subtitle, label: bizL("What"), options: ["Cow milk", "Buffalo milk", "Goat milk", "Eggs", "Wool / fur", "Honey", "Manure", "Other"]),
                             .init(key: .date, label: bizL("Date")), .init(key: .amount, label: bizL("Value")), .init(key: .notes, label: bizL("Collected by, fat % / grade, shed"))], clientCanAdd: true),
            BizKind(id: "crop", label: bizL("Crop"), plural: bizL("Crops"), icon: "leaf.circle.fill",
                    fields: [.init(key: .title, label: bizL("Crop & variety")), .init(key: .subtitle, label: bizL("Season"), options: ["Kharif", "Rabi", "Zaid", "All year", "Perennial"]),
                             .init(key: .date, label: bizL("Sown on")), .init(key: .due, label: bizL("Expected harvest")), .init(key: .amount, label: bizL("Expected price (per kg / quintal / ton)")),
                             .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Area, seed, times a year, expected output (kg / quintal / ton)"))],
                    statuses: ["Sown", "Growing", "Harvested", "Sold"], doneStatuses: ["Harvested", "Sold"], clientCanAdd: true),
            BizKind(id: "harvest", label: bizL("Harvest / output"), plural: bizL("Harvests"), icon: "scalemass.fill",
                    fields: [.init(key: .title, label: bizL("Output (e.g. 12 quintal wheat)")), .init(key: .subtitle, label: bizL("Unit"), options: ["kg", "quintal", "ton", "litre", "dozen", "piece", "bag"]),
                             .init(key: .date, label: bizL("Date")), .init(key: .amount, label: bizL("Value")), .init(key: .notes, label: bizL("Grade, moisture, weights"))], clientCanAdd: true),
            BizKind(id: "sale", label: bizL("Sale"), plural: bizL("Sales"), icon: Currency.icon(".circle.fill"),
                    fields: [.init(key: .title, label: bizL("What & how much (e.g. 50 kg tomatoes, 2 goats)")), .init(key: .subtitle, label: bizL("Unit"), options: ["kg", "quintal", "ton", "litre", "dozen", "piece", "animal", "bag"]),
                             .init(key: .date, label: bizL("Sold on")), .init(key: .amount, label: bizL("Price received")), .init(key: .status, label: bizL("Payment")),
                             .init(key: .notes, label: bizL("Buyer, sold by (employee), rate per unit"))],
                    statuses: ["Payment due", "Paid"], doneStatuses: ["Paid"], sign: 1, countWhen: "Payment due", clientCanAdd: true),
            BizKind(id: "expense", label: bizL("Expense"), plural: bizL("Expenses"), icon: "cart.fill",
                    fields: [.init(key: .title, label: bizL("Feed, fertiliser, seed, labour, vet…")), .init(key: .date, label: bizL("Date")), .init(key: .amount, label: bizL("Amount")), .init(key: .notes, label: bizL("Paid to, bill no."))], clientCanAdd: true),
            BizKind(id: "work", label: bizL("Daily work"), plural: bizL("Daily work"), icon: "figure.walk",
                    fields: [.init(key: .title, label: bizL("Work done")), .init(key: .subtitle, label: bizL("Type"), options: ["Feeding", "Milking", "Cleaning", "Watering", "Spraying", "Harvesting", "Vaccination", "Other"]),
                             .init(key: .date, label: bizL("Date")), .init(key: .notes, label: bizL("Done by, notes"))], clientCanAdd: true),
            BizKind(id: "contract", label: bizL("Buyer contract"), plural: bizL("Contracts"), icon: "signature",
                    fields: [.init(key: .title, label: bizL("Buyer (restaurant chain, retailer, processor, exporter…)")), .init(key: .subtitle, label: bizL("Product")),
                             .init(key: .date, label: bizL("From")), .init(key: .due, label: bizL("Until")), .init(key: .amount, label: bizL("Rate")), .init(key: .status, label: bizL("Status")),
                             .init(key: .notes, label: bizL("Quantity, quality terms, delivery"))],
                    statuses: ["Draft", "Active", "Completed"], doneStatuses: ["Completed"]),
        ],
        balanceLabel: bizL("Payments due"), clientWord: bizL("farm team member"), paid: false)

    // MARK: Marketing — campaigns & offers, leads & follow-ups, social media planner, spend & results
    static let marketing = BizSpec(
        module: "marketing", tab: .marketing, title: bizL("Marketing"), icon: "megaphone.fill", colors: [0xFF512F, 0xDD2476],
        parent: BizKind(id: "campaign", label: bizL("Campaign"), plural: bizL("Campaigns"), icon: "megaphone",
                        fields: [.init(key: .title, label: bizL("Campaign / offer name")),
                                 .init(key: .subtitle, label: bizL("Channel"), options: ["Instagram", "Facebook", "WhatsApp", "Google", "YouTube", "Newspaper", "Flyers / hoardings", "Event / stall", "Referral", "Email / SMS", "Mixed"]),
                                 .init(key: .amount, label: bizL("Budget")), .init(key: .date, label: bizL("Starts")), .init(key: .due, label: bizL("Ends")),
                                 .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Offer, target customers, goal (e.g. 100 leads, 20 sales)"))],
                        statuses: ["Planned", "Running", "Paused", "Completed"], doneStatuses: ["Completed"], linkable: true,
                        extras: ["Offer / discount code", "Target leads", "Target sales", "Landing page / link"]),
        children: [
            BizKind(id: "offer", label: bizL("Offer"), plural: bizL("Offers"), icon: "tag.fill",
                    fields: [.init(key: .title, label: bizL("Offer (e.g. 20% off, buy 1 get 1)")), .init(key: .date, label: bizL("Valid from")), .init(key: .due, label: bizL("Valid until")),
                             .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Code, terms, who can use it"))],
                    statuses: ["Active", "Ended"], doneStatuses: ["Ended"]),
            BizKind(id: "lead", label: bizL("Lead"), plural: bizL("Leads & follow-ups"), icon: "person.crop.circle.badge.plus",
                    fields: [.init(key: .title, label: bizL("Name")), .init(key: .phone, label: bizL("Phone")),
                             .init(key: .subtitle, label: bizL("Came from"), options: ["Instagram", "Facebook", "WhatsApp", "Google", "Walk-in", "Call", "Referral", "Event", "Website", "Other"]),
                             .init(key: .due, label: bizL("Next follow-up")), .init(key: .amount, label: bizL("Deal value")), .init(key: .status, label: bizL("Stage")),
                             .init(key: .notes, label: bizL("Interested in, what was said"))],
                    statuses: ["New", "Contacted", "Follow-up", "Interested", "Won", "Lost"], doneStatuses: ["Won", "Lost"], countWhen: "Follow-up", clientCanAdd: true),
            BizKind(id: "post", label: bizL("Social media post"), plural: bizL("Social media planner"), icon: "calendar.badge.clock",
                    fields: [.init(key: .title, label: bizL("Post idea / caption")),
                             .init(key: .subtitle, label: bizL("Platform"), options: ["Instagram", "Facebook", "WhatsApp status", "YouTube", "LinkedIn", "X / Twitter", "Google Business"]),
                             .init(key: .due, label: bizL("Post on")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Hashtags, design notes, who makes it"))],
                    statuses: ["Idea", "Designing", "Scheduled", "Posted"], doneStatuses: ["Posted"], clientCanAdd: true),
            BizKind(id: "spend", label: bizL("Spend"), plural: bizL("Spend"), icon: Currency.icon(".circle"),
                    fields: [.init(key: .title, label: bizL("What (ads, printing, influencer…)")), .init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Date")),
                             .init(key: .subtitle, label: bizL("Paid by"), options: ["UPI", "Card", "Bank", "Cash"]), .init(key: .notes, label: bizL("Bill / invoice no."))], sign: 1),
            BizKind(id: "result", label: bizL("Result"), plural: bizL("Results"), icon: "chart.line.uptrend.xyaxis",
                    fields: [.init(key: .title, label: bizL("Result (e.g. 12 leads, 3 sales, 5,000 reach)")), .init(key: .amount, label: bizL("Sales value")), .init(key: .date, label: bizL("Date")),
                             .init(key: .notes, label: bizL("Reach, clicks, calls, what worked"))]),
        ],
        balanceLabel: bizL("Spent"), clientWord: bizL("team member"), paid: false)

    /// Library: catalogue, issue / return with due dates, fines, e-books in Documents.
    static let library = BizSpec(
        module: "library", tab: .library, title: bizL("Library"), icon: "books.vertical.fill", colors: [0x8E2DE2, 0x4A00E0],
        parent: BizKind(id: "book", label: bizL("Book"), plural: bizL("Books"), icon: "book.closed.fill",
                        fields: [.init(key: .title, label: bizL("Title")), .init(key: .subtitle, label: bizL("Author")),
                                 .init(key: .amount, label: bizL("Price")), .init(key: .date, label: bizL("Added on")),
                                 .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Publisher, edition, notes"))],
                        statuses: ["Available", "Issued", "Reference only", "Lost", "Damaged"], doneStatuses: ["Lost", "Damaged"],
                        extras: ["ISBN", "Category / subject", "Shelf / rack", "Copies", "Accession no."]),
        children: [
            BizKind(id: "loan", label: bizL("Issue (loan)"), plural: bizL("Issued to"), icon: "arrow.up.right.square",
                    fields: [.init(key: .title, label: bizL("Issued to (name)")), .init(key: .phone, label: bizL("Phone")), .init(key: .subtitle, label: bizL("Class / department / ID")),
                             .init(key: .date, label: bizL("Issued on")), .init(key: .due, label: bizL("Return by")), .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Condition, remarks"))],
                    statuses: ["Issued", "Returned", "Lost"], doneStatuses: ["Returned", "Lost"]),
            BizKind(id: "fine", label: bizL("Fine"), plural: bizL("Fines"), icon: Currency.icon(".circle"),
                    fields: [.init(key: .title, label: bizL("Who")), .init(key: .amount, label: bizL("Amount")), .init(key: .date, label: bizL("Date")),
                             .init(key: .status, label: bizL("Status")), .init(key: .notes, label: bizL("Reason (late, lost, damaged)"))],
                    statuses: ["Due", "Paid", "Waived"], doneStatuses: ["Paid", "Waived"], sign: 1, countWhen: "Due"),
            BizKind(id: "reserve", label: bizL("Reservation"), plural: bizL("Reservations"), icon: "bookmark.fill",
                    fields: [.init(key: .title, label: bizL("Reserved for")), .init(key: .phone, label: bizL("Phone")), .init(key: .date, label: bizL("Asked on")), .init(key: .status, label: bizL("Status"))],
                    statuses: ["Waiting", "Given", "Cancelled"], doneStatuses: ["Given", "Cancelled"], clientCanAdd: true),
        ],
        balanceLabel: bizL("Fines due"), clientWord: bizL("member"), paid: false)

    private static let allBase: [BizSpec] = [khata, tuition, rent, legalBase, clinic, bills, kids, travel, petcare, admissions, vendors, home, lostfound, procurement, grievance, research, farm, marketing, library]
    private static let allPro: [BizSpec] = allBase.map { $0.module == "legal" ? legalPro : $0 }
    static var all: [BizSpec] { LawPro.on ? allPro : allBase }
    static func spec(_ module: String) -> BizSpec? { all.first { $0.module == module } }

    static func money(_ v: Double) -> String {
        // Thousands separated (₹1,25,000), and safe: an amount that is not a number, or has more digits than a whole
        // number can hold (a slip of the finger, a long number read by the scanner), used to crash every screen that showed it.
        Currency.money(v)
    }

    /// The change-log line written into the chat.
    static func logLine(_ p: BizPayload, who: String, isNew: Bool) -> String {
        if p.module == "talk" { return p.deleted ? "💬 \(who) removed a comment on \(p.subtitle)" : "💬 \(who) on \(p.subtitle): \(p.title)" }
        if p.module == "trail" {
            if p.deleted { return p.extra?["cut"] == "1" ? "🔗 \(who) disconnected \(p.title)" : "🔗 \(who) removed the connection \(p.title)" }
            return "🔗 \(who) connected \(p.title)"
        }
        if p.module == "ledger" {
            let k = Ledger.kind(p.kind)?.title ?? p.kind
            let what = "\(k) \(money(p.amount)) — \(p.title)"
            if p.deleted { return "🗑 \(who) deleted the money entry (kept in Deleted entries): \(what)" }
            if p.extra?["restoredBy"] != nil, !isNew { return "↩️ \(who) restored the money entry: \(what)" }
            switch p.status {
            case "Confirmed": return "✅ \(who) confirmed: \(what)"
            case "Owner approved": return "👑 \(who) approved the refund: \(what) — waiting for Accounts"
            case "Rejected": return "❌ \(who) rejected: \(what)"
            default: return p.deleted ? "🗑 \(who) removed: \(what)" : "💰 \(who) entered: \(what) — waiting for Accounts"
            }
        }
        let kind = spec(p.module)?.kind(p.kind)
        let what = kind?.label ?? p.kind
        var detail = [p.title, p.amount != 0 ? money(p.amount) : "", p.status].filter { !$0.isEmpty }.joined(separator: " · ")
        if let d = p.date ?? p.due { detail += (detail.isEmpty ? "" : " · ") + d.formatted(date: .abbreviated, time: .omitted) }
        let verb = p.deleted ? "deleted" : isNew ? "added" : "updated"
        return "📒 \(who) \(verb) \(what.lowercased())\(detail.isEmpty ? "" : " — " + detail)"
    }
}

extension Double {
    /// A whole number as text, for boxes and labels. Converting straight to a whole-number type crashes when the value
    /// is not a number or is too large (20 digits typed or scanned by mistake): this never does.
    var wholeText: String {
        guard isFinite else { return "0" }
        return abs(self) < 9e18 ? String(Int(self)) : String(format: "%.0f", self)
    }
}


/// School & college lists and rules — the same on iPhone, Android and the PC (android/…/BizSpec.kt `School`).
enum School {
    static let staffOnly = "Staff only (not the parent)"
    static let types = ["School — State board (SSC)", "School — CBSE", "School — ICSE", "International school (IB / IGCSE / Cambridge)", "Junior college (11th–12th)",
        "Engineering (B.E. / B.Tech)", "Polytechnic (Diploma)", "Law — 3 years (LL.B.)", "Law — 5 years (B.A. / B.B.A. LL.B.)", "B.Pharm", "D.Pharm", "Other college / course"]
    static let branches = ["Artificial Intelligence & ML", "Computer", "Information Technology", "Civil", "Mechanical", "Electrical", "Electronics & Telecommunication",
        "Electronics", "Chemical", "Data Science", "Automobile"]
    static let feeHeads = ["Admission", "Tuition", "Term", "Exam", "Development", "Library", "Laboratory", "Transport", "Hostel", "Uniform & books", "Activity", "Other"]
    static let results = ["Passed", "Promoted", "Promoted with KT (ATKT)", "Failed", "Detained / year down", "Passed out"]
    static let movesUp: Set<String> = ["Passed", "Promoted", "Promoted with KT (ATKT)"]
    static let extras = ["Standard / year", "Division", "Roll no.", "GR no.", "Govt ID (APAAR / PEN / Saral)", "Branch / stream", "Custom branch / course",
        "Board / university", "Affiliated to", "Examining body", "Academic year", "Date of birth", "Gender", "Blood group", "Address",
        "Father's name", "Father's phone", "Mother's name", "Mother's phone", "Parent / guardian", "Parent email", "Parent occupation",
        "Emergency contact name", "Emergency contact phone", "Emergency relation", "Previous school / college", "Marks / %", "Category",
        "Source (walk-in, website, referral)", "Special notes (medical, allergy)", "Transport (bus route)"]

    static func years(_ type: String) -> Int {
        if type.hasPrefix("Engineering") || type == "B.Pharm" { return 4 }
        if type.hasPrefix("Polytechnic") || type.hasPrefix("Law — 3") { return 3 }
        if type.hasPrefix("Law — 5") { return 5 }
        if type == "D.Pharm" || type.hasPrefix("Junior college") { return 2 }
        if type.hasPrefix("Other college") { return 3 }
        return 0
    }
    private static let school = ["Nursery", "Jr. KG", "Sr. KG", "1st", "2nd", "3rd", "4th", "5th", "6th", "7th", "8th", "9th", "10th"]
    private static let eng = ["FE", "SE", "TE", "BE"]
    static func yearName(_ n: Int) -> String { n == 1 ? "1st year" : n == 2 ? "2nd year" : n == 3 ? "3rd year" : "\(n)th year" }
    private static func ordinal(_ m: Int) -> String {
        let suf = (11...13).contains(m % 100) ? "th" : m % 10 == 1 ? "st" : m % 10 == 2 ? "nd" : m % 10 == 3 ? "rd" : "th"
        return "\(m)\(suf)"
    }
    /// The next standard or year after a pass / promotion; "" = the course is over (passed out).
    static func next(_ type: String, _ current: String) -> String {
        let c = current.trimmingCharacters(in: .whitespaces)
        if let i = eng.firstIndex(where: { $0.caseInsensitiveCompare(c) == .orderedSame }) { return i + 1 < eng.count ? eng[i + 1] : "" }
        if let i = school.firstIndex(where: { $0.caseInsensitiveCompare(c) == .orderedSame }) {
            return i + 1 < school.count ? school[i + 1] : (type.hasPrefix("International") ? "11th (IB DP 1)" : "")
        }
        guard let r = c.range(of: "\\d+", options: .regularExpression), let n = Int(c[r]) else { return "" }
        let max = years(type) > 0 ? years(type) : (type.hasPrefix("International") ? 12 : 10)
        let last = type.hasPrefix("Junior college") ? 12 : max
        if n >= last { return "" }
        if c.localizedCaseInsensitiveContains("year") || (years(type) > 0 && !type.hasPrefix("Junior")) { return yearName(n + 1) }
        return ordinal(n + 1)
    }
}