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
    var allowed: [String] { teacherFields ?? SchoolKeys.defaultTeacherFields }
    init() {}
    init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        func s(_ k: CodingKeys) -> String { (try? c.decodeIfPresent(String.self, forKey: k)) ?? "" }
        type = s(.type); board = s(.board); university = s(.university); examBody = s(.examBody); affiliation = s(.affiliation)
        address = s(.address); principal = s(.principal); phone = s(.phone); year = s(.year)
        teacherFields = try? c.decodeIfPresent([String].self, forKey: .teacherFields)
        classes = (try? c.decodeIfPresent([SchoolClass].self, forKey: .classes)) ?? []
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
                ForEach(School.extras, id: \.self) { x in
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
