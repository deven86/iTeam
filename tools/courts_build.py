"""Builds the court lists for Law (iPhone LawCourts.swift, Android LawCourts.kt) from one table, so both apps show the same.
Sources: India High Courts and benches as listed on en.wikipedia.org/wiki/Indian_high_courts (25, the count on sci.gov.in);
USA federal courts per uscourts.gov (Supreme Court, 13 courts of appeals, 94 district courts and the special courts);
England & Wales per judiciary.uk "Courts & Tribunals". Subordinate courts and tribunals are given as kinds: the place is typed.
Run: python3 tools/courts_build.py"""
HC = """Allahabad High Court | Prayagraj | Lucknow
Andhra Pradesh High Court | Amaravati |
Bombay High Court | Mumbai | Aurangabad, Nagpur, Panaji (Goa), Kolhapur
Calcutta High Court | Kolkata | Port Blair, Jalpaiguri
Chhattisgarh High Court | Bilaspur |
Delhi High Court | New Delhi |
Gauhati High Court | Guwahati | Aizawl, Itanagar, Kohima
Gujarat High Court | Ahmedabad |
Himachal Pradesh High Court | Shimla |
Jammu & Kashmir and Ladakh High Court | Srinagar / Jammu |
Jharkhand High Court | Ranchi |
Karnataka High Court | Bengaluru | Dharwad, Kalaburagi
Kerala High Court | Kochi |
Madhya Pradesh High Court | Jabalpur | Gwalior, Indore
Madras High Court | Chennai | Madurai
Manipur High Court | Imphal |
Meghalaya High Court | Shillong |
Orissa High Court | Cuttack |
Patna High Court | Patna |
Punjab and Haryana High Court | Chandigarh |
Rajasthan High Court | Jodhpur | Jaipur
Sikkim High Court | Gangtok |
Telangana High Court | Hyderabad |
Tripura High Court | Agartala |
Uttarakhand High Court | Nainital |"""
high = []
for line in HC.splitlines():
    name, seat, benches = [x.strip() for x in line.split("|")]
    high.append(f"{name}, {seat}")
    for b in [x.strip() for x in benches.split(",") if x.strip()]:
        high.append(f"{name}, {b} Bench")
assert len(HC.splitlines()) == 25
DATA = [
 ("India", [
  ("Supreme Court", ["Supreme Court of India"]),
  ("High Courts", high),
  ("District & subordinate courts (add the place)", ["District & Sessions Court, ", "Sessions Court, ", "City Civil Court, ", "Court of Small Causes, ",
     "Civil Judge (Senior Division), ", "Civil Judge (Junior Division), ", "Chief Judicial Magistrate, ", "Judicial Magistrate First Class, ",
     "Metropolitan Magistrate, ", "Family Court, ", "Commercial Court, ", "Motor Accident Claims Tribunal, ", "Labour Court, ", "Industrial Tribunal, ",
     "Special Court, ", "Juvenile Justice Board, ", "Lok Adalat, "]),
  ("Tribunals & commissions (add the bench / place)", ["National Company Law Tribunal (NCLT), ", "National Company Law Appellate Tribunal (NCLAT), ",
     "Debts Recovery Tribunal (DRT), ", "Debts Recovery Appellate Tribunal (DRAT), ", "Income Tax Appellate Tribunal (ITAT), ",
     "Customs, Excise and Service Tax Appellate Tribunal (CESTAT), ", "Central Administrative Tribunal (CAT), ", "Armed Forces Tribunal, ",
     "National Green Tribunal (NGT), ", "Securities Appellate Tribunal (SAT), ", "Appellate Tribunal for Electricity (APTEL)",
     "Telecom Disputes Settlement and Appellate Tribunal (TDSAT)", "Railway Claims Tribunal, ",
     "National Consumer Disputes Redressal Commission (NCDRC)", "State Consumer Disputes Redressal Commission, ", "District Consumer Disputes Redressal Commission, ",
     "Real Estate Regulatory Authority (RERA), ", "Real Estate Appellate Tribunal, ", "Co-operative Court, ", "Charity Commissioner, ",
     "Revenue Court (Tahsildar / SDO / Collector), ", "Arbitral Tribunal"]),
 ]),
 ("United States", [
  ("Federal — Supreme Court & appeals", ["Supreme Court of the United States"] + [f"U.S. Court of Appeals for the {c} Circuit" for c in
     ["First", "Second", "Third", "Fourth", "Fifth", "Sixth", "Seventh", "Eighth", "Ninth", "Tenth", "Eleventh", "District of Columbia", "Federal"]]),
  ("Federal — trial & special courts (add the district)", ["U.S. District Court, ", "U.S. Bankruptcy Court, ", "U.S. Tax Court", "U.S. Court of Federal Claims",
     "U.S. Court of International Trade", "U.S. Court of Appeals for Veterans Claims", "U.S. Court of Appeals for the Armed Forces"]),
  ("State courts (add the state / county)", ["State Supreme Court, ", "State Court of Appeals, ", "Superior Court, ", "Circuit Court, ", "District Court, ",
     "Family Court, ", "Probate Court, ", "Small Claims Court, ", "Municipal Court, "]),
 ]),
 ("United Kingdom (England & Wales)", [
  ("Senior courts", ["UK Supreme Court", "Court of Appeal (Civil Division)", "Court of Appeal (Criminal Division)", "High Court, King's Bench Division",
     "High Court, Chancery Division", "High Court, Family Division", "Administrative Court", "Commercial Court", "Technology and Construction Court",
     "Court of Protection"]),
  ("Other courts (add the place)", ["Crown Court, ", "County Court, ", "Family Court, ", "Magistrates' Court, ", "Coroner's Court, "]),
  ("Tribunals", ["First-tier Tribunal, ", "Upper Tribunal, ", "Employment Tribunal, ", "Employment Appeal Tribunal"]),
 ]),
 ("Another country", [
  ("Kinds of court (add the name / place)", ["Supreme Court, ", "Constitutional Court, ", "Court of Appeal, ", "High Court, ", "District Court, ", "Court of First Instance, ",
     "Family Court, ", "Commercial Court, ", "Labour Court, ", "Tribunal, ", "Arbitral Tribunal"]),
 ]),
]
def q(s): return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'
sw = "// Generated by tools/courts_build.py — edit the table there, not this file.\n\n/// Courts to pick from in a matter, by country. Kinds that end in a comma wait for the place to be typed.\nenum LawCourts {\n    struct Group { let title: String; let courts: [String] }\n    struct Country { let name: String; let groups: [Group] }\n\n    static let countries: [Country] = [\n"
kt = "package com.jondhale.iteam\n\n// Generated by tools/courts_build.py — edit the table there, not this file.\n\n/** Courts to pick from in a matter, by country. Kinds that end in a comma wait for the place to be typed. */\nobject LawCourts {\n    val countries: List<Pair<String, List<Pair<String, List<String>>>>> = listOf(\n"
for country, groups in DATA:
    sw += f"        Country(name: {q(country)}, groups: [\n"; kt += f"        {q(country)} to listOf(\n"
    for title, courts in groups:
        sw += f"            Group(title: {q(title)}, courts: [" + ", ".join(q(c) for c in courts) + "]),\n"
        kt += f"            {q(title)} to listOf(" + ", ".join(q(c).replace('$', '\\$') for c in courts) + "),\n"
    sw += "        ]),\n"; kt += "        ),\n"
sw += "    ]\n}\n"; kt += "    )\n}\n"
open("iTeam/Features/Biz/LawCourts.swift", "w").write(sw)
open("android/app/src/main/java/com/jondhale/iteam/LawCourts.kt", "w").write(kt)
print(sum(len(c) for _, g in DATA for _, c in g), "courts")
