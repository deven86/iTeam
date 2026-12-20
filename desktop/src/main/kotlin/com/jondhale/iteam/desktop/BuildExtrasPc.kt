package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*

// Construction extras on the PC (20 Dec 2026), the same as Android's Builder.kt: stock on hand for each material
// and the FSI calculator (Maharashtra UDCPR-2020, or any country's plot ratio).

/** Stock on hand for a material record (same sum as the phones: Records.kt bStock), with its unit. */
internal fun buildStockLine(r: Rec): String {
    val unit = r.d.optJSONObject("f")?.optString("unit").orEmpty()
    return "In stock: ${qty(Engine.sync.bStock(r))}${if (unit.isEmpty()) "" else " $unit"}"
}

/** True when the material is at or below its reorder level. */
internal fun buildNeedsReorder(r: Rec): Boolean {
    val reorder = r.d.optJSONObject("f")?.optString("reorder")?.replace(",", "")?.toDoubleOrNull() ?: 0.0
    return reorder > 0 && Engine.sync.bStock(r) <= reorder
}

private fun qty(v: Double): String = if (v == Math.floor(v)) "%,.0f".format(v) else "%,.2f".format(v)
private fun num(s: String) = s.replace(",", "").trim().toDoubleOrNull() ?: 0.0

private data class FsiRow(val upTo: Double, val label: String, val basic: Double, val premium: Double, val tdr: Double)
private val mcNon = listOf(FsiRow(9.0, "Below 9 m", 1.10, 0.0, 0.0), FsiRow(12.0, "9 m to below 12 m", 1.10, 0.50, 0.40), FsiRow(15.0, "12 m to below 15 m", 1.10, 0.50, 0.65),
    FsiRow(24.0, "15 m to below 24 m", 1.10, 0.50, 0.90), FsiRow(30.0, "24 m to below 30 m", 1.10, 0.50, 1.15), FsiRow(Double.MAX_VALUE, "30 m and above", 1.10, 0.50, 1.40))
private val otherNon = listOf(FsiRow(9.0, "Below 9 m", 1.10, 0.0, 0.0), FsiRow(12.0, "9 m to below 12 m", 1.10, 0.30, 0.30), FsiRow(15.0, "12 m to below 15 m", 1.10, 0.30, 0.60),
    FsiRow(24.0, "15 m to below 24 m", 1.10, 0.30, 0.70), FsiRow(30.0, "24 m to below 30 m", 1.10, 0.30, 0.90), FsiRow(Double.MAX_VALUE, "30 m and above", 1.10, 0.30, 1.10))
private val mcCong = listOf(FsiRow(9.0, "Below 9 m", 1.50, 0.0, 0.0), FsiRow(18.0, "9 m to below 18 m", 2.00, 0.30, 0.30), FsiRow(30.0, "18 m to below 30 m", 2.00, 0.30, 0.50),
    FsiRow(Double.MAX_VALUE, "30 m and above", 2.00, 0.30, 0.70))
private val otherCong = listOf(FsiRow(9.0, "Below 9 m", 1.50, 0.0, 0.0), FsiRow(18.0, "9 m to below 18 m", 2.00, 0.30, 0.10), FsiRow(30.0, "18 m to below 30 m", 2.00, 0.30, 0.20),
    FsiRow(Double.MAX_VALUE, "30 m and above", 2.00, 0.30, 0.20))

/** FSI calculator, the same tables and sums as Android's FSIScreen. */
@Composable
fun FsiSheet(onClose: () -> Unit) {
    var world by remember { mutableStateOf(false) }
    var sqft by remember { mutableStateOf(false) }
    var corp by remember { mutableStateOf(true) }
    var congested by remember { mutableStateOf(false) }
    var residential by remember { mutableStateOf(true) }
    var plot by remember { mutableStateOf("") }
    var ded by remember { mutableStateOf("") }
    var road by remember { mutableStateOf(12f) }
    var asr by remember { mutableStateOf("") }
    var ratio by remember { mutableStateOf("") }
    var bonus by remember { mutableStateOf("") }
    var coverage by remember { mutableStateOf("") }
    val toSqm = if (sqft) 1 / 10.7639 else 1.0
    val unit = if (sqft) "sq ft" else "m²"
    val back = 1 / toSqm
    Sheet("FSI calculator", onClose, 640) {
        Choice(listOf(false to "Maharashtra UDCPR", true to "Any country"), world) { world = it }
        Spacer(Modifier.height(8.dp))
        Choice(listOf(false to "Square metres", true to "Square feet"), sqft) { sqft = it }
        Spacer(Modifier.height(10.dp))
        Field(plot, { plot = it }, "", Modifier.fillMaxWidth(), label = "Plot area ($unit)")
        if (!world) {
            Field(ded, { ded = it }, "", Modifier.fillMaxWidth(), label = "Less road widening / reservation / amenity ($unit)")
            Text("Road in front: ${qty(road.toDouble())} m", Modifier.padding(top = 10.dp), color = Look.ink, fontWeight = FontWeight.SemiBold)
            Slider(road, { road = (it * 2).toInt() / 2f }, valueRange = 3f..45f)
            Choice(listOf(true to "Municipal Corp. / CIDCO", false to "Council / other"), corp) { corp = it }
            Spacer(Modifier.height(6.dp))
            Choice(listOf(false to "Non-congested", true to "Congested (gaothan)"), congested) { congested = it }
            Spacer(Modifier.height(6.dp))
            Choice(listOf(true to "Residential", false to "Non-residential"), residential) { residential = it }
            Field(asr, { asr = it }, "", Modifier.fillMaxWidth(), label = "ASR land rate per m² (optional, for premium cost)")
            val table = if (corp) (if (congested) mcCong else mcNon) else (if (congested) otherCong else otherNon)
            val row = table.firstOrNull { road < it.upTo } ?: table.last()
            val gross = maxOf(0.0, num(plot) * toSqm); val net = maxOf(0.0, gross - num(ded) * toSqm)
            val basic = net * row.basic; val premium = gross * row.premium; val tdr = gross * row.tdr
            val potential = basic + premium + tdr; val anc = potential * if (residential) 0.60 else 0.80
            val total = potential + anc
            Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(Look.t.card).padding(14.dp)) {
                Text("Road ${row.label}: basic ${row.basic} · premium ${row.premium} · TDR ${row.tdr}", color = Look.soft, fontSize = 12.sp)
                listOf("Basic FSI (on net plot)" to basic, "Premium FSI" to premium, "TDR" to tdr, "Ancillary (${if (residential) 60 else 80}%)" to anc).forEach { (l, v) ->
                    Row { Text(l, Modifier.weight(1f), color = Look.ink); Text("${qty(v * back)} $unit", color = Look.ink) }
                }
                Row(Modifier.padding(top = 6.dp)) { Text("Total built-up allowed", Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.Bold); Text("${qty(total * back)} $unit", color = Look.ink, fontWeight = FontWeight.Bold) }
                if (gross > 0) Text("Effective FSI ${"%.2f".format(total / gross)}", color = Look.soft, fontSize = 12.sp)
                if (num(asr) > 0) Text("Premium FSI cost ≈ ${inr(premium * num(asr) * 0.35)} (35% of ASR)", color = Look.soft, fontSize = 12.sp)
            }
            Text("UDCPR-2020 Table 6-G / 6-A, residential zone. Not for Greater Mumbai (DCPR-2034). Confirm with your architect and the planning authority.",
                Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 11.sp)
        } else {
            Field(ratio, { ratio = it }, "", Modifier.fillMaxWidth(), label = "FAR / plot ratio from your zoning")
            Field(bonus, { bonus = it }, "", Modifier.fillMaxWidth(), label = "Bonus % (optional)")
            Field(coverage, { coverage = it }, "", Modifier.fillMaxWidth(), label = "Site coverage % (optional)")
            val p = maxOf(0.0, num(plot)); val gfa = p * maxOf(0.0, num(ratio)) * (1 + maxOf(0.0, num(bonus)) / 100)
            val foot = if (num(coverage) > 0) p * num(coverage) / 100 else 0.0
            Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(Look.t.card).padding(14.dp)) {
                Row { Text("Gross floor area", Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.Bold); Text("${qty(gfa)} $unit", color = Look.ink, fontWeight = FontWeight.Bold) }
                if (foot > 0) {
                    Row { Text("Footprint", Modifier.weight(1f), color = Look.ink); Text("${qty(foot)} $unit", color = Look.ink) }
                    Row { Text("Floors (approx.)", Modifier.weight(1f), color = Look.ink); Text("${kotlin.math.ceil(gfa / foot).toInt()}", color = Look.ink) }
                }
            }
            Text("The ratio comes from your local zoning plan (US FAR, UK plot ratio, Dubai affection plan, Singapore GPR, Japan 容積率…).",
                Modifier.padding(top = 8.dp), color = Look.soft, fontSize = 11.sp)
        }
        ButtonBar { Btn("Done") { onClose() } }
    }
}
