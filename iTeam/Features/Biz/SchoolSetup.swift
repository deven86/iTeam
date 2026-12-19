import SwiftUI
import SwiftData

// Schools & institutes (19 Dec 2026) — the same data and rules as Android and the PC (android …/SchoolSetup.kt):
// a company with a "school" block (any existing company can be turned into one) holds the classes, each class's fees,
// class teacher (with a group of owner + teacher where its students' records live) and roster.
// Enquiry → also a lead in Sales (CRM). Admitted → class fees become Due fees, class teacher noted, records move to the class group.
// Parents / guardians / the student ("Family (iTeam)" + the linked person) get a copy in their direct chat ("mirror").

struct SchoolFee: Codable, Hashable {
    var head = "Tuition"
    var amount = 0.0
    var due = ""
    init(head: String = "Tuition", amount: Double = 0, due: String = "") { self.head = head; self.amount = amount; self.due = due }
    init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        head = (try? c.decodeIfPresent(String.self, forKey: .head)) ?? ""
        amount = (try? c.decodeIfPresent(Double.self, forKey: .amount)) ?? 0
        due = (try? c.decodeIfPresent(String.self, forKey: .due)) ?? ""
    }
}

struct SchoolClass: Codable, Hashable, Identifiable {
    var id = "cl_" + UUID().uuidString
    var name = ""
    var div = ""
    var teacherID = ""
    var teacherName = ""
    var convID = ""
    var room = ""
    var capacity = ""
    var subjects = ""
    var roster = ""
    var fees: [SchoolFee] = []
    var label: String { name + (div.trimmingCharacters(in: .whitespaces).isEmpty ? "" : " – " + div) }
    var total: Double { fees.reduce(0) { $0 + $1.amount } }
    init(name: String, div: String) { self.name = name; self.div = div }
    init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        func s(_ k: CodingKeys) -> String { (try? c.decodeIfPresent(String.self, forKey: k)) ?? "" }
        id = s(.id); name = s(.name); div = s(.div); teacherID = s(.teacherID); teacherName = s(.teacherName); convID = s(.convID)
        room = s(.room); capacity = s(.capacity); subjects = s(.subjects); roster = s(.roster)
        fees = (try? c.decodeIfPresent([SchoolFee].self, forKey: .fees)) ?? []
    }
}

struct SchoolSetupData: Codable, Hashable {
    var type = School.types[0]
    var board = "", university = "", examBody = "", affiliation = "", address = "", principal = "", phone = "", year = ""
    var teacherFields: [String]? = SchoolKeys.defaultTeacherFields
    var classes: [SchoolClass] = []
    /// 19 Dec 2026: the school's own extra student details and fee details (custom fields).
    var studentFields: [String]? = nil
    var feeFields: [String]? = nil
    var allowed: [String] { teacherFields ?? SchoolKeys.defaultTeacherFields }
    init() {}
    init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        func s(_ k: CodingKeys) -> String { (try? c.decodeIfPresent(String.self, forKey: k)) ?? "" }
        type = s(.type); board = s(.board); university = s(.university); examBody = s(.examBody); affiliation = s(.affiliation)
        address = s(.address); principal = s(.principal); phone = s(.phone); year = s(.year)
        teacherFields = try? c.decodeIfPresent([String].self, forKey: .teacherFields)
        classes = (try? c.decodeIfPresent([SchoolClass].self, forKey: .classes)) ?? []
        studentFields = try? c.decodeIfPresent([String].self, forKey: .studentFields)
        feeFields = try? c.decodeIfPresent([String].self, forKey: .feeFields)
    }
}

enum SchoolKeys {
    static let classID = "Class ID", classTeacher = "Class teacher", family = "Family (iTeam)", lead = "CRM lead", classFee = "Class fee"
    static let defaultTeacherFields = ["Roll no.", "Division", "Blood group", "Special notes (medical, allergy)", "Emergency contact name",
                                       "Emergency contact phone", "Emergency relation", "Transport (bus route)"]
    static func family(_ r: BizRecord) -> [String] {
        var out: [String] = []
        for u in (r.extra[family] ?? "").split(separator: ",").map({ $0.trimmingCharacters(in: .whitespaces) }) + [r.subjectID] where !u.isEmpty && !out.contains(u) { out.append(u) }
        return out
    }
}

@MainActor
extension SyncEngine {
    func schoolInstitutes() -> [(rec: AttRecord, school: SchoolSetupData)] {
        let all = (try? context.fetch(FetchDescriptor<AttRecord>(predicate: #Predicate { $0.kind == "company" && !$0.deleted }))) ?? []
        return all.compactMap { r in r.company.archived == true ? nil : r.company.school.map { (r, $0) } }.sorted { $0.rec.company.name < $1.rec.company.name }
    }
    func schoolIsAdmin(_ companyID: String) -> Bool { companyID.isEmpty || attRecord(companyID)?.company.isStaff(me) == true }
    func schoolCanEditAll(_ s: BizRecord?) -> Bool { guard let s else { return true }; return s.ownerID == me || schoolIsAdmin(s.extra["company"] ?? "") }
    func schoolOf(_ s: BizRecord) -> (SchoolSetupData?, SchoolClass?) {
        let sc = attRecord(s.extra["company"] ?? "")?.company.school
        return (sc, sc?.classes.first { $0.id == (s.extra[SchoolKeys.classID] ?? "") })
    }

    /// Saves a school's set-up into its company and makes a group (owner + admins + class teacher) for each class.
    func schoolSaveSetup(_ rec: AttRecord, _ school: SchoolSetupData) {
        var d = rec.company
        var sc = school
        for i in sc.classes.indices {
            let t = sc.classes[i].teacherID
            guard !t.isEmpty, t != me, let teacher = contact(t) else { continue }
            if let g = conversation(sc.classes[i].convID), !g.left {
                if !g.isMember(t) { addMembers(g, [teacher]) }
            } else {
                let admins = ([d.ownerID] + d.admins).filter { !$0.isEmpty && $0 != me }.compactMap { contact($0) }
                let g = createGroup(title: "\(sc.classes[i].label) · \(d.name)", members: [teacher] + admins, avatar: nil)
                sc.classes[i].convID = g.id
            }
        }
        d.school = sc
        var l = Set(d.links ?? []); l.insert("admissions"); d.links = Array(l)
        attSaveCompany(rec, d)
    }

    @discardableResult
    func schoolCreate(name: String, _ school: SchoolSetupData) -> String {
        let id = attCreateCompany(name: name)
        if let r = attRecord(id) { schoolSaveSetup(r, school) }
        return id
    }

    /// The chat a student's records live in: their class group when the class has one, else the fallback.
    func schoolConv(_ extra: [String: String]?, fallback: String) -> String {
        guard let x = extra, let cl = attRecord(x["company"] ?? "")?.company.school?.classes.first(where: { $0.id == (x[SchoolKeys.classID] ?? "") }),
              let g = conversation(cl.convID), !g.left else { return fallback }
        return g.id
    }

    /// Copies go to the family's direct chats (never a staff-only teacher's note).
    func schoolMirror(_ p: BizPayload, convID: String) {
        guard p.module == "admissions", p.mirror != true, !(p.kind == "teachernote" && p.subtitle == School.staffOnly),
              let conv = conversation(convID), conv.isGroup else { return }
        let sid = p.parentID.isEmpty ? p.id : p.parentID
        guard let student = try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == sid })).first else { return }
        var q = p; q.mirror = true
        for u in SchoolKeys.family(student) where u != me && !conv.isMember(u) {
            guard let c = contact(u), !c.blocked else { continue }
            send(.biz(q), in: directConversation(with: c), loud: false)
        }
    }

    /// Enquiry → a lead in Sales; Admitted → class fees, class teacher, the class group.
    func schoolStudentChanged(_ p: BizPayload, oldStatus: String?, isNew: Bool) {
        guard p.module == "admissions", p.kind == "applicant", !p.deleted, p.mirror != true else { return }
        let x = p.extra ?? [:]
        let companyID = x["company"] ?? ""
        let pid = p.id
        guard let student = try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.id == pid })).first else { return }
        let school = attRecord(companyID)?.company.school
        if p.status == "Enquiry", isNew, (x[SchoolKeys.lead] ?? "").isEmpty, !companyID.isEmpty, schoolIsAdmin(companyID) {
            let lead = CRMLeadPayload(id: "crm_" + UUID().uuidString, companyID: companyID, groupConvID: "", ownerID: me, assignees: [], clientID: "", name: p.title,
                                      company: "", phone: p.phone, email: "", source: (x["Source (walk-in, website, referral)"] ?? "").isEmpty ? "Admission enquiry" : (x["Source (walk-in, website, referral)"] ?? ""),
                                      stage: "new", dealValue: 0, probability: 20, nextFollowUp: nil,
                                      notes: "Admission enquiry — " + [x["Standard / year"] ?? "", p.subtitle].filter { !$0.isEmpty }.joined(separator: " · "), deleted: false, at: .now)
            _ = crmSaveLead(lead)
            var q = BizPayload(student); var e = student.extra; e[SchoolKeys.lead] = lead.id; q.extra = e; q.at = .now
            saveBiz(q, convID: student.convID)
            return
        }
        let admitted = ["Admitted", "Studying"]
        guard admitted.contains(p.status), !admitted.contains(oldStatus ?? ""), let school, schoolIsAdmin(companyID) else { return }
        if let l = x[SchoolKeys.lead], !l.isEmpty, let lead = crmLead(l) { crmSetStage(lead, .won) }
        guard let cl = school.classes.first(where: { $0.id == (x[SchoolKeys.classID] ?? "") }) else { return }
        let conv = conversation(cl.convID).flatMap { $0.left ? nil : $0.id } ?? student.convID
        var q = BizPayload(student); var e = student.extra
        e[SchoolKeys.classTeacher] = cl.teacherName
        if (e["Standard / year"] ?? "").isEmpty { e["Standard / year"] = cl.name }
        if (e["Division"] ?? "").isEmpty, !cl.div.isEmpty { e["Division"] = cl.div }
        for (v, k) in [(school.board, "Board / university"), (school.affiliation, "Affiliated to"), (school.examBody, "Examining body"), (school.year, "Academic year")] where (e[k] ?? "").isEmpty && !v.isEmpty { e[k] = v }
        q.extra = e; q.at = .now
        let moved = conv != student.convID
        saveBiz(q, convID: conv)
        let sid = student.id
        let kids = (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.parentID == sid && !$0.deleted }))) ?? []
        if moved { for k in kids { var kp = BizPayload(k); kp.at = .now; saveBiz(kp, convID: conv) } }
        guard !kids.contains(where: { $0.kind == "fee" && $0.notes.contains(SchoolKeys.classFee) }) else { return }
        let fmt = DateFormatter(); fmt.dateFormat = "dd-MM-yyyy"; fmt.locale = Locale(identifier: "en_US_POSIX")
        for f in cl.fees where f.amount > 0 {
            var fee = BizPayload(BizRecord(id: "a_" + UUID().uuidString))
            fee.module = "admissions"; fee.kind = "fee"; fee.parentID = student.id; fee.subjectID = student.subjectID
            fee.subtitle = f.head; fee.title = school.year.isEmpty ? cl.label : school.year; fee.amount = f.amount
            fee.due = fmt.date(from: f.due) ?? .now; fee.status = "Due"; fee.notes = SchoolKeys.classFee + " · " + cl.label; fee.at = .now
            saveBiz(fee, convID: conv)
        }
    }
}

// MARK: - Views

/// Schools & institutes: list, new school, turn a company into a school.
struct SchoolInstitutesView: View {
    @EnvironmentObject var engine: SyncEngine
    @Query(filter: #Predicate<AttRecord> { $0.kind == "company" && !$0.deleted }) private var companies: [AttRecord]
    @State private var newOne = false
    var body: some View {
        List {
            Section {
                let schools = companies.filter { $0.company.school != nil }
                if schools.isEmpty { Text("No school or institute yet.").foregroundStyle(.secondary) }
                ForEach(schools) { c in
                    let s = c.company.school ?? SchoolSetupData()
                    NavigationLink { SchoolSetupView(rec: c) } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("🏫 " + c.company.name).font(.headline)
                            Text([s.type, s.board, s.year].filter { !$0.isEmpty }.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
                            Text("\(s.classes.count) classes · " + s.classes.map(\.label).joined(separator: ", ")).font(.caption).lineLimit(2)
                        }
                    }.disabled(!engine.schoolIsAdmin(c.id))
                }
            } footer: { Text("Classes, fees for each class, class teacher and roster. Students admitted to a class get its fees; the class teacher fills their details.") }
            let others = companies.filter { $0.company.school == nil && engine.schoolIsAdmin($0.id) && $0.company.archived != true }
            if !others.isEmpty {
                Section("Turn a company into a school") {
                    ForEach(others) { c in NavigationLink(c.company.name) { SchoolSetupView(rec: c) } }
                }
            }
        }
        .navigationTitle("Schools & institutes")
        .toolbar { Button { newOne = true } label: { Label("New school / institute", systemImage: "plus") } }
        .sheet(isPresented: $newOne) { NavigationStack { SchoolSetupView(rec: nil) } }
        .lookScreen()
    }
}

struct SchoolSetupView: View {
    let rec: AttRecord?
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var s = SchoolSetupData()
    @State private var loaded = false
    @State private var div = "A"
    @State private var teacherFor: String?
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    var body: some View {
        Form {
            if rec == nil { Section { TextField("Name of the school / college / institute", text: $name) } }
            Section("Institute") {
                Picker("Type", selection: $s.type) { ForEach(School.types, id: \.self) { Text($0).tag($0) } }
                TextField("Board (SSC, CBSE, ICSE, IB…)", text: $s.board)
                TextField("University (if college)", text: $s.university)
                TextField("Examining body", text: $s.examBody)
                TextField("Affiliation / UDISE no.", text: $s.affiliation)
                TextField("Principal / head", text: $s.principal)
                TextField("Office phone", text: $s.phone).keyboardType(.phonePad)
                TextField("Address", text: $s.address)
                TextField("Academic year (2026-27)", text: $s.year)
            }
            Section {
                TextField("Division for new classes", text: $div)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack { ForEach(School.grades(s.type), id: \.self) { g in Button("+ " + g) { s.classes.append(SchoolClass(name: g, div: div.trimmingCharacters(in: .whitespaces))) }.buttonStyle(.bordered) } }
                }
                ForEach($s.classes) { $c in
                    DisclosureGroup {
                        Picker("Class teacher", selection: Binding(get: { c.teacherID }, set: { id in c.teacherID = id; c.teacherName = id.isEmpty ? "" : engine.name(of: id) })) {
                            Text("Not set").tag("")
                            ForEach(contacts.filter { !$0.userID.hasPrefix("demo_") }, id: \.userID) { ct in Text(ct.name).tag(ct.userID) }
                        }
                        TextField("Division", text: $c.div)
                        TextField("Room", text: $c.room)
                        TextField("Seats", text: $c.capacity).keyboardType(.numberPad)
                        TextField("Subjects", text: $c.subjects)
                        TextField("Class roster / timetable", text: $c.roster, axis: .vertical).lineLimit(2...6)
                        ForEach(c.fees.indices, id: \.self) { i in
                            HStack { Text(c.fees[i].head); Spacer(); Text(BizSpecs.money(c.fees[i].amount)).bold(); Text(c.fees[i].due.isEmpty ? "on admission" : c.fees[i].due).font(.caption).foregroundStyle(.secondary) }
                                .swipeActions { Button("Remove", role: .destructive) { c.fees.remove(at: i) } }
                        }
                        FeeAdderRow { c.fees.append($0) }
                        Text("Total for the year: " + BizSpecs.money(c.total)).font(.caption.bold())
                    } label: {
                        VStack(alignment: .leading) {
                            Text(c.label).font(.headline)
                            Text("Teacher: \(c.teacherName.isEmpty ? "—" : c.teacherName) · fees \(BizSpecs.money(c.total))").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
                .onDelete { s.classes.remove(atOffsets: $0) }
            } header: { Text("Classes / years") } footer: { Text("Set each class's fees once — every student admitted to it gets them. The class teacher gets a group with you where the class's students are.") }
            Section {
                TextField("Extra student details — one per line", text: Binding(get: { (s.studentFields ?? []).joined(separator: "\n") },
                                                                                set: { s.studentFields = SchoolDocs.lines($0, keepLast: true) }), axis: .vertical).lineLimit(2...6)
                TextField("Extra fee details — one per line", text: Binding(get: { (s.feeFields ?? []).joined(separator: "\n") },
                                                                            set: { s.feeFields = SchoolDocs.lines($0, keepLast: true) }), axis: .vertical).lineLimit(2...6)
            } header: { Text("Your own fields") } footer: { Text("When rules change or you need something new (Aadhaar no., house, concession…), add it here — it appears on every student or fee form.") }
            Section {
                ForEach(School.extras + (s.studentFields ?? []).filter { !$0.isEmpty }, id: \.self) { x in
                    Toggle(x, isOn: Binding(get: { s.allowed.contains(x) }, set: { on in var a = s.allowed; if on { if !a.contains(x) { a.append(x) } } else { a.removeAll { $0 == x } }; s.teacherFields = a }))
                }
            } header: { Text("What a class teacher can fill") } footer: { Text("The owner and admins fill everything; a class teacher fills only these (and adds attendance, homework, marks, notes and notices).") }
        }
        .navigationTitle(rec?.company.name ?? "New school / institute")
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Save") {
                    if let rec { engine.schoolSaveSetup(rec, s) } else { engine.schoolCreate(name: name.trimmingCharacters(in: .whitespaces), s) }
                    Haptics.success(); dismiss()
                }.disabled(rec == nil && name.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            if rec == nil { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
        .onAppear { if !loaded { loaded = true; if let r = rec?.company.school { s = r } } }
        .lookScreen()
    }
}

private struct FeeAdderRow: View {
    let add: (SchoolFee) -> Void
    @State private var head = "Tuition"
    @State private var amount = ""
    @State private var due = ""
    var body: some View {
        Picker("Fee head", selection: $head) { ForEach(School.feeHeads, id: \.self) { Text($0).tag($0) } }
        HStack {
            TextField("Amount", text: $amount).keyboardType(.decimalPad)
            TextField("Due dd-mm-yyyy", text: $due)
            Button("Add") { add(SchoolFee(head: head, amount: Double(amount.replacingOccurrences(of: ",", with: "")) ?? 0, due: due.trimmingCharacters(in: .whitespaces))); amount = ""; due = "" }
                .disabled((Double(amount.replacingOccurrences(of: ",", with: "")) ?? 0) <= 0)
        }
    }
}

/// Student form: which institute and class, and interested or admitted.
struct StudentPlacementSection: View {
    @Binding var extra: [String: String]
    @Binding var subtitle: String
    @Binding var status: String
    let isNew: Bool
    @EnvironmentObject var engine: SyncEngine
    var body: some View {
        let list = engine.schoolInstitutes()
        if !list.isEmpty {
            Section {
                Picker("School / institute", selection: Binding(get: { extra["company"] ?? "" }, set: { id in
                    extra["company"] = id; extra[SchoolKeys.classID] = ""
                    if let s = list.first(where: { $0.rec.id == id })?.school { subtitle = s.type }
                })) {
                    Text("Not set").tag("")
                    ForEach(list, id: \.rec.id) { Text($0.rec.company.name).tag($0.rec.id) }
                }
                if let s = list.first(where: { $0.rec.id == (extra["company"] ?? "") })?.school {
                    Text([s.type, s.board, s.principal.isEmpty ? "" : "Principal " + s.principal, s.year].filter { !$0.isEmpty }.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
                    Picker("Class", selection: Binding(get: { extra[SchoolKeys.classID] ?? "" }, set: { id in
                        extra[SchoolKeys.classID] = id
                        if let c = s.classes.first(where: { $0.id == id }) { extra["Standard / year"] = c.name; extra["Division"] = c.div; extra[SchoolKeys.classTeacher] = c.teacherName }
                    })) {
                        Text("Not set").tag("")
                        ForEach(s.classes) { Text($0.label).tag($0.id) }
                    }
                    if let c = s.classes.first(where: { $0.id == (extra[SchoolKeys.classID] ?? "") }) {
                        Text("Class teacher: \(c.teacherName.isEmpty ? "—" : c.teacherName) · fees \(BizSpecs.money(c.total))").font(.caption)
                    }
                }
                if isNew {
                    Picker("Student is", selection: $status) { Text("Interested (enquiry)").tag("Enquiry"); Text("Admitted").tag("Admitted") }.pickerStyle(.segmented)
                }
            } header: { Text("School / institute") } footer: { Text("An enquiry is also added to Sales (CRM). On admission the class fees and class teacher are applied.") }
        } else {
            Section { NavigationLink("Set up your school (classes, fees, class teacher)") { SchoolInstitutesView() } }
        }
    }
}

/// The top of a student's page — like a student ID card.
struct StudentPortalHeader: View {
    let student: BizRecord
    let kids: [BizRecord]
    @EnvironmentObject var engine: SyncEngine
    @State private var addFamily = false
    @State private var receipts = false
    @State private var lc = false
    @State private var share: ShareItems?
    @Query(filter: #Predicate<Contact> { $0.saved && !$0.blocked }, sort: \Contact.name) private var contacts: [Contact]
    var body: some View {
        let x = student.extra
        let (_, cl) = engine.schoolOf(student)
        let company = engine.attRecord(x["company"] ?? "")?.company.name ?? ""
        let att = kids.filter { $0.kind == "attendance" && !$0.deleted }
        let present = att.filter { ["Present", "Late"].contains($0.status) }.count
        let due = kids.filter { $0.kind == "fee" && $0.status == "Due" && !$0.deleted }.reduce(0) { $0 + $1.amount }
        let hw = kids.filter { $0.kind == "homework" && ["Assigned", "Submitted"].contains($0.status) && !$0.deleted }.count
        let result = kids.filter { $0.kind == "result" && !$0.deleted }.max { ($0.date ?? $0.createdAt) < ($1.date ?? $1.createdAt) }
        let all = engine.schoolCanEditAll(student)
        Section {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 12) {
                    Text(student.title.split(separator: " ").prefix(2).map { String($0.prefix(1)).uppercased() }.joined())
                        .font(.title2.bold()).foregroundStyle(.white).frame(width: 60, height: 60).background(.white.opacity(0.18), in: Circle())
                        .overlay(Circle().stroke(.white.opacity(0.7), lineWidth: 2))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(student.title).font(.title3.bold()).foregroundStyle(.white)
                        Text([x["Standard / year"] ?? "", (x["Division"] ?? "").isEmpty ? "" : "Div " + (x["Division"] ?? ""), (x["Roll no."] ?? "").isEmpty ? "" : "Roll " + (x["Roll no."] ?? "")]
                            .filter { !$0.isEmpty }.joined(separator: " · ")).font(.subheadline).foregroundStyle(.white.opacity(0.92))
                        Text([company, (x["GR no."] ?? "").isEmpty ? "" : "GR " + (x["GR no."] ?? "")].filter { !$0.isEmpty }.joined(separator: " · ")).font(.caption).foregroundStyle(.white.opacity(0.8))
                    }
                }
                HStack(spacing: 6) {
                    pill(student.status == "Enquiry" ? "Interested" : student.status)
                    if let t = x[SchoolKeys.classTeacher], !t.isEmpty { pill("👩‍🏫 " + t) }
                    if let m = x["Special notes (medical, allergy)"], !m.isEmpty { pill("⚕ " + String(m.prefix(30))) }
                }
                HStack(spacing: 6) {
                    tile(att.isEmpty ? "—" : "\(present * 100 / att.count)%", "Attendance")
                    tile(BizSpecs.money(due), "Fees due")
                    tile("\(hw)", "Homework")
                    tile(result?.status ?? "—", "Result")
                }
                if all && ["Enquiry", "Registered", "Applied", "Selected", "Waitlisted", "Documents pending", "Test / interview"].contains(student.status) {
                    Text(cl == nil ? "Pick the institute and class (Edit), then admit." : "Admit to \(cl!.label): \(BizSpecs.money(cl!.total)) fees and the class teacher are applied.")
                        .font(.caption).foregroundStyle(.white)
                    Button("Admit") { var p = BizPayload(student); p.status = "Admitted"; p.at = .now; engine.saveBiz(p, convID: student.convID); Haptics.success() }
                        .buttonStyle(.borderedProminent).tint(.white).foregroundStyle(.black)
                }
                if let r = cl?.roster, !r.isEmpty { Text("🗓 " + r).font(.caption).foregroundStyle(.white.opacity(0.9)) }
                HStack(spacing: 8) {
                    let pays = kids.filter { $0.kind == "payment" && !$0.deleted && $0.amount > 0 }
                    if !pays.isEmpty { Button("🧾 Fee receipts (\(pays.count))") { receipts = true }.buttonStyle(.bordered).tint(.white) }
                    if all { Button("📜 " + ((student.extra[SchoolDocs.lcNo] ?? "").isEmpty ? "Leaving cert." : (student.extra[SchoolDocs.lcNo] ?? ""))) { lc = true }.buttonStyle(.bordered).tint(.white) }
                    Button("🪪 ID card") { if let u = engine.idCardPDF(student) { share = ShareItems(items: [u]) } }.buttonStyle(.bordered).tint(.white)
                }.font(.caption)
                let fam = SchoolKeys.family(student).map { engine.name(of: $0) }.joined(separator: ", ")
                if !fam.isEmpty { Text("On iTeam: " + fam).font(.caption).foregroundStyle(.white.opacity(0.85)) }
            }
            .padding(16)
            .background(LinearGradient(colors: [Color(red: 0.06, green: 0.13, blue: 0.15), Color(red: 0.17, green: 0.33, blue: 0.39), Color(red: 0, green: 0.71, blue: 0.86)], startPoint: .topLeading, endPoint: .bottomTrailing),
                        in: RoundedRectangle(cornerRadius: 22))
            .listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
            if all {
                Menu {
                    ForEach(contacts.filter { !$0.userID.hasPrefix("demo_") && $0.userID != engine.me }, id: \.userID) { c in Button(c.name) { link(c.userID) } }
                } label: { Label("Add parent / guardian / student on iTeam", systemImage: "person.2.badge.plus") }
            }
        }
        .sheet(isPresented: $receipts) { NavigationStack { FeeReceiptsView(payments: kids.filter { $0.kind == "payment" && !$0.deleted && $0.amount > 0 }.sorted { ($0.date ?? $0.createdAt) > ($1.date ?? $1.createdAt) }) } }
        .sheet(isPresented: $lc) { NavigationStack { LeavingCertificateView(s: student) } }
        .sheet(item: $share) { ShareSheet(items: $0.items) }
    }
    private func link(_ u: String) {
        var p = BizPayload(student); var e = student.extra
        var cur = (e[SchoolKeys.family] ?? "").split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        if !cur.contains(u) { cur.append(u) }
        e[SchoolKeys.family] = cur.joined(separator: ","); p.extra = e
        if p.subjectID.isEmpty { p.subjectID = u }
        p.at = .now
        engine.saveBiz(p, convID: engine.schoolConv(e, fallback: student.convID)); Haptics.success()
    }
    private func pill(_ t: String) -> some View { Text(t).font(.caption).foregroundStyle(.white).padding(.horizontal, 10).padding(.vertical, 4).background(.white.opacity(0.18), in: Capsule()) }
    private func tile(_ v: String, _ l: String) -> some View {
        VStack(alignment: .leading, spacing: 2) { Text(v).font(.subheadline.bold()).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.6); Text(l).font(.caption2).foregroundStyle(.white.opacity(0.8)) }
            .frame(maxWidth: .infinity, alignment: .leading).padding(8).background(.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 12))
    }
}

extension School {
    /// Standards / years to pick from for this kind of institution (same lists as Android and the PC).
    static func grades(_ type: String) -> [String] {
        let school = ["Nursery", "Jr. KG", "Sr. KG", "1st", "2nd", "3rd", "4th", "5th", "6th", "7th", "8th", "9th", "10th"]
        if type.hasPrefix("Junior college") { return ["11th", "12th"] }
        if years(type) > 0 { return (1...years(type)).map { yearName($0) } }
        if type.hasPrefix("International") { return school + ["11th (IB DP 1)", "12th (IB DP 2)"] }
        return school
    }
}


// MARK: - 19 Dec 2026: leaving certificate, ID card, fee receipts (same rules as Android and the PC)

enum SchoolDocs {
    static let lcNo = "LC no.", lcDate = "LC date"
    static let lcFields = ["Date of leaving", "Reason for leaving", "Progress", "Conduct", "Last class attended", "Whether qualified for promotion", "Remarks"]
    static let idFields = ["Standard / year", "Division", "Roll no.", "GR no.", "Date of birth", "Blood group", "Father's phone", "Mother's phone", "Address", "Transport (bus route)"]
    /// One per line (or comma); `keepLast` keeps an empty last line while typing.
    static func lines(_ t: String, keepLast: Bool = false) -> [String] {
        var out = t.split(separator: "\n", omittingEmptySubsequences: false).map { $0.trimmingCharacters(in: .whitespaces) }
        if !keepLast { out = out.filter { !$0.isEmpty } }
        return out
    }
    static func rows(_ s: BizRecord, school: String) -> [(String, String)] {
        let x = s.extra
        let r: [(String, String)] = [("Name of the student", s.title), ("Mother's name", x["Mother's name"] ?? ""), ("Father's name", x["Father's name"] ?? ""),
            ("GR no.", x["GR no."] ?? ""), ("Govt ID (APAAR / PEN / Saral)", x["Govt ID (APAAR / PEN / Saral)"] ?? ""), ("Date of birth", x["Date of birth"] ?? ""),
            ("Gender", x["Gender"] ?? ""), ("Category", x["Category"] ?? ""), ("Previous school / college", x["Previous school / college"] ?? ""),
            ("Board / university", x["Board / university"] ?? ""), ("Last class attended", (x["Last class attended"] ?? "").isEmpty ? (x["Standard / year"] ?? "") : (x["Last class attended"] ?? "")),
            ("Date of leaving", x["Date of leaving"] ?? ""), ("Reason for leaving", x["Reason for leaving"] ?? ""), ("Progress", x["Progress"] ?? ""),
            ("Conduct", x["Conduct"] ?? ""), ("Whether qualified for promotion", x["Whether qualified for promotion"] ?? ""), ("Remarks", x["Remarks"] ?? "")]
        return r.filter { !$0.1.isEmpty }
    }
}

@MainActor
extension SyncEngine {
    func schoolOwner(_ s: BizRecord) -> String { let o = attRecord(s.extra["company"] ?? "")?.company.ownerID ?? ""; return o.isEmpty ? s.ownerID : o }

    /// Issues the leaving certificate once (server number, owner only) or returns it as a duplicate.
    func issueLC(_ s: BizRecord, details: [String: String]) async throws -> (BizRecord, Bool) {
        if !(s.extra[SchoolDocs.lcNo] ?? "").isEmpty { return (s, true) }
        guard schoolOwner(s) == me else { throw VoucherError.notOwner(name(of: schoolOwner(s))) }
        let company = s.extra["company"] ?? ""
        let year = Calendar.current.component(.year, from: .now)
        let all = (try? context.fetch(FetchDescriptor<BizRecord>(predicate: #Predicate { $0.module == "admissions" }))) ?? []
        let floor = all.filter { ($0.extra["company"] ?? "") == company }.compactMap { Int(($0.extra[SchoolDocs.lcNo] ?? "").split(separator: "-").last ?? "") }.max() ?? 0
        let n = try await docNumber(book: company.isEmpty ? "personal" : company, series: "LC|\(year)", floor: floor)
        var p = BizPayload(s); var x = s.extra
        for (k, v) in details where !v.trimmingCharacters(in: .whitespaces).isEmpty { x[k] = v.trimmingCharacters(in: .whitespaces) }
        x[SchoolDocs.lcNo] = "LC-\(year)-" + String(format: "%04d", n)
        x[SchoolDocs.lcDate] = Date.now.formatted(.dateTime.day(.twoDigits).month(.twoDigits).year()).replacingOccurrences(of: "/", with: "-")
        p.extra = x; p.status = "Left / TC issued"; p.at = .now
        saveBiz(p, convID: s.convID)
        return (s, false)
    }

    func lcPDF(_ s: BizRecord, duplicate: Bool) -> URL? {
        let co = attRecord(s.extra["company"] ?? "")?.company
        let school = co?.name ?? myName
        let sc = co?.school
        var h = duplicate ? "<div style='border:2px solid #c00;color:#c00;text-align:center;font-weight:bold;letter-spacing:4px;padding:4px;margin-bottom:10px'>DUPLICATE COPY</div>" : ""
        h += "<div style='border:2px solid #222;border-radius:10px;padding:18px'>"
        h += "<div style='text-align:center'><div style='font-size:20px;font-weight:bold'>\(PDFMaker.esc(school))</div>"
        h += "<div style='font-size:11px;color:#555'>\(PDFMaker.esc([sc?.address ?? "", sc?.board ?? "", sc?.affiliation ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")))</div>"
        h += "<div style='font-size:17px;font-weight:bold;letter-spacing:3px;margin-top:12px'>LEAVING CERTIFICATE</div></div>"
        h += "<table style='width:100%;margin:8px 0'><tr><td><b>No.</b> \(PDFMaker.esc(s.extra[SchoolDocs.lcNo] ?? ""))</td><td style='text-align:right'><b>Date</b> \(PDFMaker.esc(s.extra[SchoolDocs.lcDate] ?? ""))</td></tr></table>"
        h += "<table style='width:100%;border-collapse:collapse'>"
        for (k, v) in SchoolDocs.rows(s, school: school) { h += "<tr><td style='padding:5px;border-bottom:1px solid #ddd;width:42%;color:#444'>\(PDFMaker.esc(k))</td><td style='padding:5px;border-bottom:1px solid #ddd'><b>\(PDFMaker.esc(v))</b></td></tr>" }
        h += "</table><p style='font-size:11px;margin-top:12px'>Certified that the above information is in accordance with the school register of \(PDFMaker.esc(school)).</p>"
        h += "<table style='width:100%;margin-top:40px;font-size:11px'><tr><td>Class teacher</td><td style='text-align:center'>Clerk</td><td style='text-align:right'>Principal / Head</td></tr></table></div>"
        return PDFMaker.make(title: "Leaving certificate \(s.extra[SchoolDocs.lcNo] ?? "")\(duplicate ? " (duplicate)" : "")", bodyHTML: h,
                             fileName: "Leaving certificate \(s.title)", module: "Admissions", icon: "graduationcap", colors: [0x0F2027, 0x00B4DB], qr: "iteam://item/biz/\(s.id)")
    }

    /// The ID card (front and back, CR80 size) on an A4 page to print and cut.
    func idCardPDF(_ s: BizRecord) -> URL? {
        let co = attRecord(s.extra["company"] ?? "")?.company
        let front = ImageRenderer(content: IDCardFront(s: s, school: co?.name ?? myName, year: co?.school?.year ?? "", logo: CompanyBrand.current?.0))
        front.scale = 4
        let back = ImageRenderer(content: IDCardBack(s: s, school: co?.name ?? myName, sc: co?.school))
        back.scale = 4
        guard let f = front.uiImage, let b = back.uiImage else { return nil }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("ID card \(s.title.filter { $0.isLetter || $0.isNumber || $0 == " " }).pdf")
        let page = CGRect(x: 0, y: 0, width: 595, height: 842)
        let data = UIGraphicsPDFRenderer(bounds: page).pdfData { ctx in
            ctx.beginPage()
            f.draw(in: CGRect(x: 40, y: 60, width: 243, height: 153)); b.draw(in: CGRect(x: 307, y: 60, width: 243, height: 153))
            PDFMaker.drawText("Print at 100% and cut along the edges. Front (left) and back (right).", at: CGPoint(x: 40, y: 228), font: .systemFont(ofSize: 8), color: .gray)
        }
        try? data.write(to: url)
        return url
    }
}

struct IDCardFront: View {
    let s: BizRecord; let school: String; let year: String; let logo: UIImage?
    var body: some View {
        let x = s.extra
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 6) {
                if let logo { Image(uiImage: logo).resizable().scaledToFit().frame(width: 26, height: 26) }
                VStack(alignment: .leading, spacing: 1) { Text(school).font(.system(size: 9.5, weight: .bold)).lineLimit(1); Text("STUDENT IDENTITY CARD").font(.system(size: 6.5)) }
                Spacer()
            }.foregroundStyle(.white).padding(.horizontal, 8).frame(height: 34)
            .background(LinearGradient(colors: [Color(red: 0.06, green: 0.13, blue: 0.15), Color(red: 0, green: 0.71, blue: 0.86)], startPoint: .leading, endPoint: .trailing))
            HStack(alignment: .top, spacing: 8) {
                Text(s.title.split(separator: " ").prefix(2).map { String($0.prefix(1)).uppercased() }.joined()).font(.system(size: 20, weight: .bold))
                    .foregroundStyle(Color(red: 0.17, green: 0.33, blue: 0.39)).frame(width: 54, height: 66).background(Color(red: 0.91, green: 0.96, blue: 0.97), in: RoundedRectangle(cornerRadius: 6))
                VStack(alignment: .leading, spacing: 2) {
                    Text(s.title).font(.system(size: 10.5, weight: .bold)).lineLimit(1)
                    ForEach(SchoolDocs.idFields.filter { !(x[$0] ?? "").isEmpty }.prefix(6), id: \.self) { k in
                        Text("\(k == "Standard / year" ? "Class" : k.hasSuffix("'s phone") ? "Parent ph." : k == "Transport (bus route)" ? "Bus" : k): \(x[k] ?? "")").font(.system(size: 7.2)).lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
            }.padding(8)
            Spacer(minLength: 0)
            HStack { Text(year.isEmpty ? "" : "Year \(year)").font(.system(size: 7)); Spacer()
                if let q = QRCode.image("iteam://item/biz/\(s.id)") { Image(uiImage: q).interpolation(.none).resizable().frame(width: 40, height: 40) } }.padding(.horizontal, 8).padding(.bottom, 6)
        }
        .foregroundStyle(.black).frame(width: 243, height: 153).background(.white).clipShape(RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.gray.opacity(0.5), lineWidth: 0.8))
    }
}

struct IDCardBack: View {
    let s: BizRecord; let school: String; let sc: SchoolSetupData?
    var body: some View {
        let x = s.extra
        VStack(alignment: .leading, spacing: 3) {
            Text(school).font(.system(size: 9.5, weight: .bold)).lineLimit(1)
            ForEach([sc?.address ?? "", (sc?.phone ?? "").isEmpty ? "" : "Office: \(sc?.phone ?? "")", (sc?.principal ?? "").isEmpty ? "" : "Principal: \(sc?.principal ?? "")"].filter { !$0.isEmpty }, id: \.self) {
                Text($0).font(.system(size: 7.2)).lineLimit(3) }
            let em = [x["Emergency contact name"] ?? "", x["Emergency contact phone"] ?? ""].filter { !$0.isEmpty }.joined(separator: " ")
            if !em.isEmpty { Text("Emergency: " + em).font(.system(size: 7.2)).padding(.top, 4) }
            if let a = x["Address"], !a.isEmpty { Text("Address: " + a).font(.system(size: 7.2)).lineLimit(2) }
            Spacer(minLength: 0)
            Text("If found, please return to the school.").font(.system(size: 7))
            HStack { Spacer(); VStack(spacing: 1) { Rectangle().frame(width: 80, height: 0.6); Text("Principal").font(.system(size: 7)) } }
        }
        .foregroundStyle(.black).padding(10).frame(width: 243, height: 153, alignment: .topLeading).background(.white).clipShape(RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(Color.gray.opacity(0.5), lineWidth: 0.8))
    }
}

/// The leaving certificate: the owner fills the details and issues it once; afterwards it prints as a duplicate.
struct LeavingCertificateView: View {
    let s: BizRecord
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var vals: [String: String] = [:]
    @State private var busy = false
    @State private var problem: String?
    @State private var share: ShareItems?
    var body: some View {
        let issued = s.extra[SchoolDocs.lcNo] ?? ""
        let owner = engine.schoolOwner(s) == engine.me
        Form {
            Section { Text(!issued.isEmpty ? "Issued on \(s.extra[SchoolDocs.lcDate] ?? ""). Its number and details can't be changed; this prints a DUPLICATE COPY."
                           : !owner ? "Only the school's owner issues the original leaving certificate."
                           : "The number comes from the iTeam server when you issue it, is never repeated in this school, and can't be changed afterwards.").font(.footnote) }
            if let problem { Text(problem).font(.footnote).foregroundStyle(.red) }
            Section("Details") {
                ForEach(SchoolDocs.lcFields, id: \.self) { k in
                    TextField(k, text: Binding(get: { vals[k] ?? "" }, set: { vals[k] = $0 })).disabled(!issued.isEmpty)
                }
            }
            Section {
                Button(busy ? "Getting the number…" : issued.isEmpty ? "Issue leaving certificate" : "Print duplicate copy") {
                    busy = true
                    Task { defer { busy = false }
                        do { let (st, dup) = try await engine.issueLC(s, details: vals)
                            if let u = engine.lcPDF(st, duplicate: dup) { share = ShareItems(items: [u]); Haptics.success() }
                        } catch { problem = error.localizedDescription; Haptics.warning() } }
                }.disabled(busy || (issued.isEmpty && !owner))
            }
        }
        .navigationTitle("Leaving certificate" + (issued.isEmpty ? "" : " · " + issued))
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        .sheet(item: $share) { ShareSheet(items: $0.items) }
        .onAppear {
            for k in SchoolDocs.lcFields { vals[k] = s.extra[k] ?? "" }
            if (vals["Last class attended"] ?? "").isEmpty { vals["Last class attended"] = s.extra["Standard / year"] ?? "" }
            if (vals["Date of leaving"] ?? "").isEmpty { vals["Date of leaving"] = Date.now.formatted(.dateTime.day(.twoDigits).month(.twoDigits).year()).replacingOccurrences(of: "/", with: "-") }
        }
    }
}

/// Each fee payment's receipt, issued on its Finance entry (server number, owner original, duplicates, QR).
struct FeeReceiptsView: View {
    let payments: [BizRecord]
    @EnvironmentObject var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @Query private var fin: [FinRecord]
    var body: some View {
        List {
            Section { Text("The owner issues the original (its number comes from the iTeam server and is never repeated); everyone else prints a duplicate copy.").font(.footnote) }
            ForEach(payments) { pmt in
                let r = fin.first { $0.id == "fin_sf_" + pmt.id && !$0.deleted }
                if let r {
                    NavigationLink { VoucherEditor(v: VoucherEditor.from(r, engine: engine), locked: Voucher.issued(r) != nil) } label: {
                        VStack(alignment: .leading) { Text(BizSpecs.money(pmt.amount) + " · " + (pmt.date ?? pmt.createdAt).formatted(date: .abbreviated, time: .omitted))
                            Text(r.d.voucherNo.map { "Receipt \($0)" } ?? "No receipt yet — tap to issue").font(.caption).foregroundStyle(.secondary) }
                    }
                } else {
                    VStack(alignment: .leading) { Text(BizSpecs.money(pmt.amount)); Text("Not in the school's Finance (recorded by someone outside the school staff)").font(.caption).foregroundStyle(.secondary) }
                }
            }
        }
        .navigationTitle("Fee receipts")
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
    }
}
