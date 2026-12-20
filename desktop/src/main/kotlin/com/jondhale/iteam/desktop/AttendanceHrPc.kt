package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import org.json.JSONArray
import org.json.JSONObject

// Attendance extras on the PC (20 Dec 2026), the same data and rules as the phones: custom fields on a person,
// the promotion review score (shared SalaryCore.kt), and the company's terms that every person accepts.

/** A person's own fields ("Blood group: B+", "PF no.: …"), stored like the iPhone: fields = [{id, label, value}]. */
internal fun customFields(d: JSONObject): List<Pair<String, String>> = d.optJSONArray("fields")?.let { a ->
    (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { it.optString("label") to it.optString("value") } }.filter { it.first.isNotBlank() || it.second.isNotBlank() }
} ?: emptyList()

internal fun customFieldsJson(rows: List<Pair<String, String>>): JSONArray = JSONArray().apply {
    rows.filter { it.first.isNotBlank() || it.second.isNotBlank() }.forEach { (l, v) -> put(JSONObject().put("id", java.util.UUID.randomUUID().toString().uppercase()).put("label", l.trim()).put("value", v.trim())) }
}

/** The editor part: label / value rows, add and remove. */
@Composable
internal fun CustomFieldsEditor(rows: List<Pair<String, String>>, onChange: (List<Pair<String, String>>) -> Unit) {
    rows.forEachIndexed { i, (l, v) ->
        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(l, { x -> onChange(rows.mapIndexed { j, p -> if (j == i) x to p.second else p }) }, "Label", Modifier.width(180.dp))
            Spacer(Modifier.width(10.dp))
            Field(v, { x -> onChange(rows.mapIndexed { j, p -> if (j == i) p.first to x else p }) }, "Value", Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            SoftBtn("✕") { onChange(rows.filterIndexed { j, _ -> j != i }) }
        }
    }
    SoftBtn("+ Add field") { onChange(rows + ("" to "")) }
}

/** Custom fields and, for the owner and admins, the promotion review — shown on a person's page. */
@Composable
internal fun MemberHrExtras(company: Rec, m: Rec) {
    val fields = customFields(m.d)
    if (fields.isNotEmpty()) {
        Spacer(Modifier.height(10.dp)); CardTitle("Details")
        fields.forEach { (l, v) -> Row(Modifier.padding(vertical = 2.dp)) { Text(l, Modifier.width(160.dp), color = Look.soft, fontSize = 13.sp); Text(v, color = Look.ink, fontSize = 13.sp) } }
    }
    val me = Engine.store.me
    if (!isStaff(company.d, me)) return
    val tick by Engine.tick
    val res = remember(tick, m.id) { runCatching { Engine.sync.promotionScore(company, m) }.getOrNull() } ?: return
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        CardTitle("Promotion review · last 3 months"); Spacer(Modifier.weight(1f))
        val c = if (res.first >= 80) Look.green else if (res.first >= 60) Look.orange else Look.redText
        Text("${res.first} / 100", color = c, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
    res.second.forEach { Text(it, color = Look.ink, fontSize = 13.sp, modifier = Modifier.padding(vertical = 1.dp)) }
    Text("Attendance, punctuality, tasks, meetings, approvals, sales work and conduct — the same score the phones show.", color = Look.soft, fontSize = 11.sp)
}

/** The owner writes the company's own rules and publishes a new version; every person is asked to accept it. */
@Composable
internal fun CompanyTermsCard(company: Rec) {
    val owner = company.d.optString("ownerID") == Engine.store.me
    var text by remember(company.id) { mutableStateOf(company.d.optString("terms")) }
    val ver = company.d.optInt("termsVer", 1)
    val people = remember(Engine.tick.value, company.id) { Engine.store.attList().filter { it.ak == "member" && it.s("companyID") == company.id && !it.deleted && it.d.optBoolean("active", true) } }
    val accepted = people.count { HR.termsOK(it, company.d) }
    Section("Company terms · version $ver", { Text("$accepted of ${people.size} accepted", color = Look.soft, fontSize = 12.sp) }) {
        Text("Standard terms (always included)", color = Look.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        HR.standardTerms.forEachIndexed { i, t -> Text("${i + 1}. $t", color = Look.soft, fontSize = 12.sp) }
        Spacer(Modifier.height(8.dp))
        Field(text, { if (owner) text = it }, "", Modifier.fillMaxWidth(), label = "Your company's own rules (optional)", singleLine = false, minHeight = 90)
        Text("Publishing a new version asks every person to accept again. Only the owner can publish.", color = Look.soft, fontSize = 12.sp)
        if (owner) ButtonBar {
            Btn("Publish new version", enabled = text.trim() != company.d.optString("terms").trim()) {
                val d = JSONObject(company.d.toString()).put("terms", text.trim()).put("termsVer", ver + 1)
                bg { Engine.sync.attSaveCompany(company, d) }; Toast.show("Version ${ver + 1} published — everyone is asked to accept it")
            }
        }
    }
}

/** For a person (not the owner) who hasn't accepted the latest terms: a banner, then the terms with "I accept". */
@Composable
internal fun TermsBanner(company: Rec, mine: Rec?) {
    if (mine == null || company.d.optString("ownerID") == Engine.store.me || HR.termsOK(mine, company.d)) return
    var open by remember(company.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(Look.accTint).padding(14.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("📜 ${company.d.optString("name")} asks you to read and accept its terms (version ${company.d.optInt("termsVer", 1)}).", Modifier.weight(1f), color = Look.ink)
        Btn("Read the terms") { open = true }
    }
    if (open) Sheet("Terms — ${company.d.optString("name")}", { open = false }, 640) {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            HR.standardTerms.forEachIndexed { i, t -> Text("${i + 1}. $t", color = Look.ink, fontSize = 13.sp, modifier = Modifier.padding(bottom = 4.dp)) }
            company.d.optString("terms").takeIf { it.isNotEmpty() }?.let {
                Text("The company's own terms", Modifier.padding(top = 6.dp), color = Look.ink, fontWeight = FontWeight.Bold)
                Text(it, color = Look.ink, fontSize = 13.sp)
            }
            Text("Version ${company.d.optInt("termsVer", 1)}", color = Look.soft, fontSize = 11.sp)
        }
        ButtonBar {
            SoftBtn("Close") { open = false }
            Btn("I have read and I accept") { bg { Engine.sync.hrAcceptTerms(company, mine) }; Toast.show("Terms accepted"); open = false }
        }
    }
}
