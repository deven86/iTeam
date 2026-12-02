package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.pow

/** Loan & EMI calculator (same maths as iPhone): EMI = P·r·(1+r)^n / ((1+r)^n − 1). */
object EMIMath {
    fun emi(p: Double, yearly: Double, n: Int): Double {
        if (p <= 0 || n <= 0) return 0.0
        val r = yearly / 12 / 100
        if (r == 0.0) return p / n
        val f = (1 + r).pow(n); return p * r * f / (f - 1)
    }
    data class Row(val no: Int, val date: Long, val emi: Double, val principal: Double, val interest: Double, val balance: Double)
    fun schedule(p: Double, yearly: Double, n: Int, start: Long): List<Row> {
        val e = emi(p, yearly, n); val r = yearly / 12 / 100; var bal = p
        return (0 until n.coerceAtMost(600)).map { i ->
            val interest = bal * r; val pr = minOf(bal, e - interest); bal = maxOf(0.0, bal - pr)
            Row(i + 1, Calendar.getInstance().apply { timeInMillis = start; add(Calendar.MONTH, i) }.timeInMillis, e, pr, interest, bal)
        }
    }
}

@Composable
fun EMICalculator(app: AppState, book: String?, onClose: () -> Unit) {
    var title by remember { mutableStateOf("Loan EMI") }
    var amount by remember { mutableStateOf("1000000") }
    var rate by remember { mutableStateOf("9.5") }
    var tenure by remember { mutableStateOf("5") }
    var years by remember { mutableStateOf(true) }
    var added by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val p = amount.toDoubleOrNull() ?: 0.0; val r = rate.toDoubleOrNull() ?: 0.0
    val n = (tenure.toIntOrNull() ?: 0).let { if (years) it * 12 else it }
    val start = remember { System.currentTimeMillis() }
    val e = EMIMath.emi(p, r, n); val total = e * n; val interest = maxOf(0.0, total - p)
    val rows = remember(p, r, n) { EMIMath.schedule(p, r, n, start) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Loan & EMI"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClose) { Text(tr("Done")) }
                    }
                }
                item {
                    Card(shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text(tr("Loan name")) }, shape = RoundedCornerShape(14.dp))
                        OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, Modifier.fillMaxWidth(), label = { Text(tr("Amount")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(rate, { rate = it.filter { c -> c.isDigit() || c == '.' } }, Modifier.weight(1f), label = { Text(tr("Interest % a year")) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(14.dp))
                            OutlinedTextField(tenure, { tenure = it.filter(Char::isDigit) }, Modifier.weight(1f), label = { Text(tr(if (years) "Years" else "Months")) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(14.dp))
                        }
                        Row { FilterChip(years, { years = true }, { Text(tr("Years")) }); Spacer(Modifier.width(8.dp)); FilterChip(!years, { years = false }, { Text(tr("Months")) }) }
                    } }
                }
                item {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(Color(0xFF0BA360), Color(0xFF3CBA92)))).padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(tr("Monthly EMI"), color = Color.White.copy(alpha = 0.85f))
                                Text(money(e), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
                                Text("${tr("Total interest")} ${money(interest)}", color = Color.White)
                                Text("${tr("Total payment")} ${money(total)} · $n EMIs", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall)
                            }
                            // Principal vs interest ring.
                            androidx.compose.foundation.Canvas(Modifier.size(84.dp)) {
                                val sum = (p + interest).takeIf { it > 0 } ?: 1.0
                                val sweep = (p / sum * 360).toFloat()
                                drawArc(Color.White, -90f, sweep, false, style = Stroke(16f), size = Size(size.width - 16f, size.height - 16f), topLeft = Offset(8f, 8f))
                                drawArc(Color(0xFFFAC775), -90f + sweep, 360f - sweep, false, style = Stroke(16f), size = Size(size.width - 16f, size.height - 16f), topLeft = Offset(8f, 8f))
                            }
                        }
                    }
                }
                if (book != null) item {
                    Button({
                        app.run(scope) { rows.forEach { row ->
                            app.sync.finSave(null, book, row.date, Math.round(row.emi * 100) / 100.0, "out", "due", "EMI",
                                JSONObject().put("title", "$title · EMI ${row.no}/$n").put("note", "Principal ${money(row.principal)} · Interest ${money(row.interest)} · Balance ${money(row.balance)}"))
                        } }
                        added = true
                    }, Modifier.fillMaxWidth(), enabled = !added && e > 0, shape = RoundedCornerShape(16.dp)) {
                        Text(if (added) tr("Added to Finance ✓") else tr("Add the EMIs to Finance (to pay, monthly)"))
                    }
                }
                item { Text(tr("Schedule"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(rows.take(120)) { row ->
                    Card(shape = RoundedCornerShape(16.dp)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("EMI ${row.no} · ${dateText(row.date)}", fontWeight = FontWeight.SemiBold)
                                Text("${tr("Principal")} ${money(row.principal)} · ${tr("Interest")} ${money(row.interest)}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(money(row.balance), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
