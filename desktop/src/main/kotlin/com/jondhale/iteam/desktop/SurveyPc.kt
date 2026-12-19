package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

// Survey and Family Safety (Check In) on the PC — the same "survey" and "checkIn" events as the phones.
// Surveys: ready-made or own questions, send to a chat or keep for yourself, answer, results with counts, PDF and CSV.
// Check In: start "I'm going to X, there by 7:30", mark arrived or end; everyone in the chat sees it live.

@Composable
fun SurveySafetyTab(onBack: () -> Unit) {
    var view by remember { mutableStateOf("survey") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftBtn("‹ Modules") { onBack() }; Spacer(Modifier.width(12.dp))
            Choice(listOf("survey" to "Survey", "safety" to "Family Safety"), view) { view = it } }
        if (view == "survey") SurveyPane() else SafetyPane()
    }
}

private val qTypes = listOf("text" to "Text", "number" to "Number", "choice" to "One choice", "multi" to "Several", "yesno" to "Yes / No", "rating" to "Rating 1–5", "date" to "Date")
private fun q(t: String, k: String, o: List<String> = emptyList(), r: Boolean = false) = JSONObject().put("id", newID()).put("type", k).put("text", t).put("options", JSONArray(o)).put("required", r)
private fun template(type: String): List<JSONObject> = when (type) {
    "land" -> listOf(q("Survey / Gat / CTS no.", "text", r = true), q("Owner name", "text"), q("Area", "number"), q("Land use", "choice", listOf("Agricultural", "Residential", "Commercial", "Open", "Other")), q("Encroachment seen?", "yesno"), q("Notes", "text"))
    "building" -> listOf(q("Building / flat", "text", r = true), q("Floors", "number"), q("Structure condition", "rating"), q("Cracks / leakage", "multi", listOf("None", "Cracks", "Leakage", "Seepage", "Rusted steel")), q("Occupancy", "choice", listOf("Owner", "Tenant", "Vacant")), q("Notes", "text"))
    "school" -> listOf(q("Student / parent name", "text"), q("Teaching quality", "rating", r = true), q("Facilities", "rating"), q("Would you recommend us?", "yesno"), q("Suggestions", "text"))
    "poll" -> listOf(q("Your choice", "choice", listOf("Option A", "Option B", "Option C"), true))
    else -> listOf(q("Your name", "text"), q("How satisfied are you?", "rating", r = true), q("Comments", "text"))
}
private fun Rec.questions() = d.optJSONArray("questions")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
private fun answerText(a: JSONObject?): String = a?.let { listOfNotNull(it.optString("text").ifEmpty { null }, it.optDoubleOrNull("number")?.let { n -> fmtQty(n) },
    it.optJSONArray("choices")?.strings()?.joinToString()?.ifEmpty { null }, it.optDoubleOrNull("lat")?.let { la -> "📍 %.5f, %.5f".format(la, it.optDouble("lon")) },
    it.optDoubleOrNull("date")?.let { d -> dateText(SwiftDate.toMillis(d)) }).joinToString(" ") }?.ifEmpty { null } ?: "—"

@Composable
private fun SurveyPane() {
    val tick by Engine.tick
    val me = Engine.store.me
    val all = remember(tick) { Engine.sync.xs("sv").filter { !it.deleted } }
    val surveys = all.filter { it.s("kind") == "survey" }.sortedByDescending { it.created }
    fun resp(s: Rec) = all.filter { it.s("kind") == "response" && it.s("surveyID") == s.id }
    var create by remember { mutableStateOf(false) }; var answer by remember { mutableStateOf<Rec?>(null) }; var open by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Title("Survey", Modifier.weight(1f)); Btn("New survey") { create = true } }
        Text("Land, building, school feedback, online or poll surveys — send to a chat or group, or keep one just for yourself for field entries.", color = Look.soft, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("My surveys", "${surveys.count { it.s("ownerID") == me }}", Look.accText, Modifier.weight(1f), 0) {}
            StatTile("Responses received", "${surveys.filter { it.s("ownerID") == me }.sumOf { resp(it).size }}", Look.blue, Modifier.weight(1f), 50) {}
            StatTile("Waiting for my answer", "${surveys.count { it.s("ownerID") != me && it.d.optBoolean("open", true) && resp(it).none { r -> r.by == me } }}", Look.orange, Modifier.weight(1f), 100) {}
        }
        Spacer(Modifier.height(10.dp))
        if (surveys.isEmpty()) Text("No surveys yet.", color = Look.soft)
        surveys.forEach { s -> val rs = resp(s); val mineOwn = s.s("ownerID") == me; val answered = rs.any { it.by == me }; val isOpen = s.d.optBoolean("open", true)
            GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).androidxClick { open = if (open == s.id) null else s.id }) {
                        Text(s.d.optString("title"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${s.d.optString("type").replaceFirstChar { it.uppercase() }} · ${s.questions().size} questions · ${rs.size} responses · by ${Engine.store.name(s.s("ownerID"))}" +
                            (if (s.conv.isEmpty()) " · just me" else " · in " + (Engine.store.conv(s.conv)?.let { chatTitle(it) } ?: "chat")) + if (!isOpen) " · closed" else "", color = Look.soft, fontSize = 12.sp) }
                    if (isOpen && (!answered || mineOwn)) { Btn(if (mineOwn) "Add entry" else "Answer") { answer = s }; Spacer(Modifier.width(6.dp)) }
                    if (mineOwn) { SoftBtn(if (open == s.id) "Hide results" else "Results") { open = if (open == s.id) null else s.id }; Spacer(Modifier.width(6.dp))
                        SoftBtn("PDF") { surveyPdf(s, rs) }; Spacer(Modifier.width(6.dp)); SoftBtn("CSV") { surveyCsv(s, rs) }; Spacer(Modifier.width(6.dp))
                        SoftBtn(if (isOpen) "Stop answers" else "Reopen") { val d = JSONObject(s.d.toString()).put("open", !isOpen); bg { Engine.sync.surveySave(s, "survey", "", d, s.conv) } } }
                }
                if (open == s.id) SurveyResults(s, rs)
            } }
        }
    }
    if (create) NewSurveySheet { create = false }
    answer?.let { s -> AnswerSheet(s) { answer = null } }
}

@Composable
private fun SurveyResults(s: Rec, rs: List<Rec>) {
    s.questions().forEach { qq -> val id = qq.optString("id"); val type = qq.optString("type")
        Text(qq.optString("text"), color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
        when (type) {
            "choice", "multi", "yesno", "rating" -> { val opts = when (type) { "yesno" -> listOf("Yes", "No"); "rating" -> listOf("1", "2", "3", "4", "5"); else -> qq.optJSONArray("options")?.strings() ?: emptyList() }
                val picks = rs.flatMap { r -> r.d.optJSONObject("answers")?.optJSONObject(id)?.optJSONArray("choices")?.strings() ?: emptyList() }
                val tot = picks.size.coerceAtLeast(1)
                opts.forEach { o -> val n = picks.count { it == o }
                    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(o, color = Look.ink, fontSize = 12.sp, modifier = Modifier.width(160.dp))
                        Box(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Look.t.card)) {
                            Box(Modifier.fillMaxWidth(n.toFloat() / tot).fillMaxHeight().clip(RoundedCornerShape(7.dp)).background(Look.acc)) }
                        Text("  $n · ${n * 100 / tot}%", color = Look.accText, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(90.dp)) } }
                if (type == "rating" && picks.isNotEmpty()) Text("Average: %.1f / 5".format(picks.mapNotNull { it.toDoubleOrNull() }.average()), color = Look.soft, fontSize = 12.sp) }
            "number" -> { val ns = rs.mapNotNull { it.d.optJSONObject("answers")?.optJSONObject(id)?.optDoubleOrNull("number") }
                Text(if (ns.isEmpty()) "—" else "Total ${fmtQty(ns.sum())} · average ${fmtQty(ns.average())} · min ${fmtQty(ns.min())} · max ${fmtQty(ns.max())}", color = Look.soft, fontSize = 12.sp) }
            else -> rs.forEach { r -> Text("• " + Engine.store.name(r.by) + ": " + answerText(r.d.optJSONObject("answers")?.optJSONObject(id)), color = Look.ink, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun NewSurveySheet(onClose: () -> Unit) {
    var title by remember { mutableStateOf("") }; var type by remember { mutableStateOf("online") }; var conv by remember { mutableStateOf("") }
    val qs = remember { mutableStateListOf<JSONObject>().apply { addAll(template("online")) } }
    var tick by remember { mutableIntStateOf(0) }
    Sheet("New survey", onClose, 680) {
        Field(title, { title = it }, "Title", Modifier.fillMaxWidth())
        Choice(listOf("online" to "Feedback", "school" to "School feedback", "land" to "Land", "building" to "Building", "poll" to "Poll", "other" to "Blank"), type) { type = it; qs.clear(); if (it != "other") qs.addAll(template(it)); tick++ }
        Text("Questions", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        if (tick >= 0) qs.toList().forEachIndexed { i, qq ->
            Column(Modifier.padding(vertical = 3.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Look.t.card).padding(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Field(qq.optString("text"), { qq.put("text", it); tick++ }, "Question ${i + 1}", Modifier.weight(1f)); Spacer(Modifier.width(6.dp))
                    Checkbox(qq.optBoolean("required"), { qq.put("required", it); tick++ }); Text("Must", color = Look.soft, fontSize = 11.sp)
                    SoftBtn("✕", color = Look.redText) { qs.removeAt(i); tick++ } }
                Choice(qTypes, qq.optString("type")) { qq.put("type", it); tick++ }
                if (qq.optString("type") in listOf("choice", "multi"))
                    Field((qq.optJSONArray("options")?.strings() ?: emptyList()).joinToString(", "), { v -> qq.put("options", JSONArray(v.split(",").map { it.trim() }.filter { it.isNotEmpty() })); tick++ }, "Options, comma separated", Modifier.fillMaxWidth())
            } }
        SoftBtn("+ Add question") { qs.add(q("", "text")); tick++ }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(conv == "", { if (it) conv = "" }); Text("Just me (field survey / my own entries)", color = Look.ink, fontSize = 13.sp) }
        ChatPick(conv) { conv = it }
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn(if (conv.isEmpty()) "Create" else "Send", enabled = title.isNotBlank() && qs.any { it.optString("text").isNotBlank() }) {
                val list = qs.filter { it.optString("text").isNotBlank() }
                val d = JSONObject().put("title", title.trim()).put("type", type).put("about", "").put("questions", JSONArray(list)).put("open", true)
                val c = conv; bg { Engine.sync.surveySave(null, "survey", "", d, c) }; Toast.show("Survey created"); onClose() } }
    }
}

@Composable
private fun AnswerSheet(s: Rec, onClose: () -> Unit) {
    val qs = s.questions()
    val ans = remember { mutableStateMapOf<String, JSONObject>() }
    var tick by remember { mutableIntStateOf(0) }
    fun a(id: String) = ans.getOrPut(id) { JSONObject().put("text", "").put("choices", JSONArray()).put("files", JSONArray()) }
    val ok = qs.filter { it.optBoolean("required") }.all { qq -> ans[qq.optString("id")]?.let { it.optString("text").isNotEmpty() || it.has("number") || (it.optJSONArray("choices")?.length() ?: 0) > 0 || it.has("date") } == true }
    Sheet(s.d.optString("title"), onClose, 620) {
        if (tick >= 0) qs.forEach { qq -> val id = qq.optString("id"); val opts = qq.optJSONArray("options")?.strings() ?: emptyList()
            Text(qq.optString("text") + if (qq.optBoolean("required")) " *" else "", color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            when (qq.optString("type")) {
                "number" -> Field(ans[id]?.optDoubleOrNull("number")?.let { fmtQty(it) } ?: "", { v -> if (v.isBlank()) a(id).remove("number") else a(id).put("number", num(v)); tick++ }, "Number", Modifier.fillMaxWidth())
                "choice", "yesno", "rating" -> { val o = when (qq.optString("type")) { "yesno" -> listOf("Yes", "No"); "rating" -> listOf("1", "2", "3", "4", "5"); else -> opts }
                    Choice(o.map { it to it }, a(id).optJSONArray("choices")?.strings()?.firstOrNull() ?: "") { c -> a(id).put("choices", JSONArray(listOf(c))); tick++ } }
                "multi" -> Row { opts.forEach { c -> val cur = a(id).optJSONArray("choices")?.strings() ?: emptyList()
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(c in cur, { a(id).put("choices", JSONArray(if (c in cur) cur - c else cur + c)); tick++ }); Text(c, color = Look.ink, fontSize = 12.sp) } } }
                "date" -> Field(ans[id]?.optDoubleOrNull("date")?.let { SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(java.util.Date(SwiftDate.toMillis(it))) } ?: "",
                    { v -> parseDay(v)?.let { a(id).put("date", SwiftDate.from(it)) } ?: a(id).remove("date"); tick++ }, "dd-mm-yyyy", Modifier.fillMaxWidth())
                "location", "photo", "video" -> Text("Answer this one on the phone (needs GPS or camera).", color = Look.soft, fontSize = 12.sp)
                else -> Field(ans[id]?.optString("text") ?: "", { a(id).put("text", it); tick++ }, "Answer", Modifier.fillMaxWidth())
            } }
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Submit", enabled = ok) {
                val d = JSONObject().put("respondent", Engine.store.myName).put("answers", JSONObject(ans.mapValues { it.value } as Map<*, *>))
                bg { Engine.sync.surveySave(null, "response", s.id, d, s.conv) }; Toast.show("Answer sent"); onClose() } }
    }
}

private fun surveyRows(s: Rec, rs: List<Rec>): Pair<List<String>, List<List<String>>> {
    val qs = s.questions()
    return (listOf("Who", "Date") + qs.map { it.optString("text") }) to rs.sortedBy { it.created }.map { r ->
        listOf(Engine.store.name(r.by), dateText(r.created)) + qs.map { answerText(r.d.optJSONObject("answers")?.optJSONObject(it.optString("id"))) } }
}

private fun surveyCsv(s: Rec, rs: List<Rec>) {
    val (h, rows) = surveyRows(s, rs)
    val csv = (listOf(h) + rows).joinToString("\r\n") { r -> r.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" } }
    val f = java.io.File(java.io.File(Pc.dataDir, "Exports").apply { mkdirs() }, "${s.d.optString("title")} ${SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(java.util.Date())}.csv".replace(Regex("[\\\\/:*?\"<>|]"), "-"))
    f.writeText("\uFEFF" + csv); runCatching { java.awt.Desktop.getDesktop().open(f) }; Toast.show("Saved: ${f.name}")
}

private fun surveyPdf(s: Rec, rs: List<Rec>) {
    val qs = s.questions()
    val (h, rows) = surveyRows(s, rs)
    val cols = h.size
    val t = PdfTable("Responses (${rs.size})", h, rows, List(cols) { if (it < 2) 1.2f else 2f }, size = if (cols > 6) 7.5f else 9f, centre = false)
    val charts = qs.filter { it.optString("type") in listOf("choice", "multi", "yesno", "rating") }.take(4).map { qq -> val id = qq.optString("id")
        val opts = when (qq.optString("type")) { "yesno" -> listOf("Yes", "No"); "rating" -> listOf("1", "2", "3", "4", "5"); else -> qq.optJSONArray("options")?.strings() ?: emptyList() }
        val picks = rs.flatMap { r -> r.d.optJSONObject("answers")?.optJSONObject(id)?.optJSONArray("choices")?.strings() ?: emptyList() }
        ChartData(if (qq.optString("type") == "rating") ChartData.Kind.BAR else ChartData.Kind.PIE, qq.optString("text").take(40), opts, opts.map { o -> picks.count { it == o }.toDouble() }) }
    bg { val f = PdfMaker.make("Survey", s.d.optString("title"), emptyList(), charts, AColorOf(Look.acc), tables = listOf(t), landscape = cols > 5); Toast.show("PDF saved: ${f.name}") }
}

// MARK: Family Safety — Check In

@Composable
private fun SafetyPane() {
    val tick by Engine.tick
    val me = Engine.store.me
    val all = remember(tick) { Engine.store.miscList("checkin").sortedByDescending { it.p.optDouble("at", 0.0) } }
    val live = all.filter { it.s("status") !in listOf("arrived", "ended") }
    val done = all.filter { it !in live }
    var start by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Title("Family Safety", Modifier.weight(1f)); Btn("Start a Check In") { start = true } }
        Text("Tell family or the team where you're going and by when. They see it in the chat; mark Arrived when you reach. Live location sharing and SOS work from the phone.", color = Look.soft, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("On the way now", "${live.size}", Look.accText, Modifier.weight(1f), 0) {}
            StatTile("Late (past ETA)", "${live.count { SwiftDate.toMillis(it.p.optDouble("eta", 0.0)) < now }}", Look.redText, Modifier.weight(1f), 50) {}
            StatTile("Arrived safely", "${done.count { it.s("status") == "arrived" }}", Look.green, Modifier.weight(1f), 100) {}
        }
        Spacer(Modifier.height(10.dp))
        if (all.isEmpty()) Text("No Check Ins yet.", color = Look.soft)
        (live + done.take(30)).forEach { c -> val eta = SwiftDate.toMillis(c.p.optDouble("eta", 0.0)); val late = c in live && eta < now
            GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(when { c.s("status") == "arrived" -> "✅"; c.s("status") == "ended" -> "⏹"; late -> "⚠️"; else -> "📍" }, fontSize = 22.sp); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(Engine.store.name(c.owner) + " → " + c.s("place"), color = Look.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(when (c.s("status")) { "arrived" -> "Arrived"; "ended" -> "Ended"; else -> if (late) "Late — expected by ${hm(eta)}" else "Expected by ${hm(eta)}" } +
                        " · " + dateText(SwiftDate.toMillis(c.p.optDouble("at", 0.0))) + " · in " + (Engine.store.conv(c.conv)?.let { chatTitle(it) } ?: "chat"), color = if (late) Look.redText else Look.soft, fontSize = 12.sp) }
                if (c.owner == me && c in live) {
                    Btn("I've arrived", color = Look.green) { bg { Engine.sync.checkIn(c.conv, c, c.s("place"), c.p.optDouble("lat", 0.0), c.p.optDouble("lon", 0.0), eta, "arrived") }; Toast.show("Marked arrived") }
                    Spacer(Modifier.width(6.dp)); SoftBtn("End") { bg { Engine.sync.checkIn(c.conv, c, c.s("place"), c.p.optDouble("lat", 0.0), c.p.optDouble("lon", 0.0), eta, "ended") } }
                    Spacer(Modifier.width(6.dp)) }
                SoftBtn("Chat") { Nav.openChat(c.conv) }
            } } }
    }
    if (start) CheckInSheet { start = false }
}

@Composable
private fun CheckInSheet(onClose: () -> Unit) {
    var place by remember { mutableStateOf("") }; var conv by remember { mutableStateOf("") }; var mins by remember { mutableIntStateOf(30) }
    Sheet("Start a Check In", onClose, 520) {
        Field(place, { place = it }, "Going to (Home, Office, Court…)", Modifier.fillMaxWidth())
        Text("I'll be there in", color = Look.soft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        Choice(listOf(15 to "15 min", 30 to "30 min", 60 to "1 hour", 120 to "2 hours", 240 to "4 hours"), mins) { mins = it }
        Spacer(Modifier.height(6.dp)); ChatPick(conv) { conv = it }
        ButtonBar { SoftBtn("Cancel") { onClose() }
            Btn("Start", enabled = place.isNotBlank() && conv.isNotEmpty()) {
                val p = place.trim(); val c = conv; val eta = System.currentTimeMillis() + mins * 60_000L
                bg { Engine.sync.checkIn(c, null, p, 0.0, 0.0, eta, "active") }; Toast.show("Check In started"); onClose() } }
    }
}
