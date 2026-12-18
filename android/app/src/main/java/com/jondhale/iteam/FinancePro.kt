package com.jondhale.iteam

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/** Finance Pro on Android (same data as iPhone): cheques and bounces, savings goals, Tally export, bank-statement matching. */
@Composable
fun FinanceProTools(app: AppState, book: String, bookName: String, isOwner: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val all = remember(app.tick, book) { app.store.finList().filter { it.s("book") == book && !it.deleted } }
    val cheques = all.filter { it.s("kind") != "goal" && it.d.optString("mode") == "Cheque" }.sortedByDescending { it.finDate }
    val goals = all.filter { it.s("kind") == "goal" }
    var tab by remember { mutableStateOf(0) }
    var goalName by remember { mutableStateOf("") }; var goalTarget by remember { mutableStateOf("") }
    var addTo by remember { mutableStateOf<Rec?>(null) }; var addAmt by remember { mutableStateOf("") }
    var bankResult by remember { mutableStateOf<String?>(null) }
    val pickCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        bankResult = tr("Matching…")
        app.run(scope) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().readText() }.getOrDefault("")
            bankResult = FinPro.matchBank(app, book, all, text)
        }
    }
    FullPage(onClose, look = null) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column {
                PremiumTopBar(tr("Finance Pro") + " · " + bookName, onClose) {
                    PdfButton("Finance Pro", tr("Finance Pro") + " — " + bookName, charts = {
                        val by = cheques.groupBy { it.d.optString("chequeStatus").ifEmpty { "issued" } }
                        listOf(Chart(Chart.Kind.PIE, tr("Cheques by status"), by.keys.toList(), by.values.map { l -> l.sumOf { it.amount } }))
                    }) {
                        listOf("## " + tr("Cheques") + " (${cheques.size})") + cheques.map { r ->
                            "${dateText(r.finDate)} · ${money(r.amount)} · ${r.d.optString("title").ifEmpty { r.s("category") }} · No. ${r.d.optString("chequeNo").ifEmpty { "—" }} · ${r.d.optString("chequeBank")} · ${r.d.optString("chequeStatus").ifEmpty { "issued" }}"
                        } + listOf("## " + tr("Savings goals")) + goals.map { g -> "${g.d.optString("title").ifEmpty { g.s("category") }} · ${money(g.amount)}" } +
                        ReportText.finance(app, book)
                    }
                }
                ScrollableTabRow(tab, edgePadding = 12.dp) {
                    listOf("Cheques", "Savings goals", "Tally & bank").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(tr(t)) }) }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
                    when (tab) {
                        0 -> {
                            if (cheques.isEmpty()) item { Empty(tr("No cheques yet. Choose “Cheque” as the mode when you add income or an expense.")) }
                            items(cheques, key = { it.id }) { r ->
                                val st = r.d.optString("chequeStatus").ifEmpty { "issued" }
                                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), shape = RoundedCornerShape(18.dp)) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text("${money(r.amount)} · ${r.d.optString("title").ifEmpty { r.s("category") }}", fontWeight = FontWeight.SemiBold)
                                        Text("No. ${r.d.optString("chequeNo").ifEmpty { "—" }} · ${r.d.optString("chequeBank")} · ${dateText(r.finDate)} · ${if (r.isIn) tr("received") else tr("issued")}",
                                            style = MaterialTheme.typography.bodySmall)
                                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf("issued", "deposited", "cleared", "bounced").forEach { s ->
                                                FilterChip(st == s, {
                                                    if (isOwner) app.run(scope) {
                                                        val d = JSONObject(r.d.toString()).put("chequeStatus", s)
                                                        app.sync.finSave(r, book, r.finDate, r.amount, r.s("direction"), if (s == "bounced") "due" else r.status, r.s("category"), d)
                                                    }
                                                }, { Text(tr(s.replaceFirstChar { it.uppercase() })) })
                                            }
                                        }
                                        if (st == "bounced") Text(tr("Bounced — moved back to due. Follow up with the party."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        1 -> {
                            items(goals, key = { it.id }) { g ->
                                val target = g.d.optDouble("target", 0.0)
                                val saved = all.filter { it.s("kind") == "entry" && it.d.optString("goalID") == g.id && it.status == "paid" }.sumOf { it.amount }
                                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), shape = RoundedCornerShape(18.dp)) {
                                    Column(Modifier.padding(12.dp)) {
                                        Row { Text(g.d.optString("title"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold); Text("${money(saved)} / ${money(target)}") }
                                        LinearProgressIndicator({ if (target > 0) (saved / target).toFloat().coerceIn(0f, 1f) else 0f }, Modifier.fillMaxWidth().padding(top = 6.dp))
                                        TextButton({ addTo = g; addAmt = "" }) { Text(tr("Add savings")) }
                                    }
                                }
                            }
                            item {
                                Card(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(18.dp)) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(tr("New goal"), fontWeight = FontWeight.SemiBold)
                                        OutlinedTextField(goalName, { goalName = it }, label = { Text(tr("Goal (e.g. New car)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                        OutlinedTextField(goalTarget, { goalTarget = it }, label = { Text(Currency.label("Target")) }, singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                                        Button({
                                            app.run(scope) { app.sync.finSave(null, book, System.currentTimeMillis(), 0.0, "out", "paid", "Savings",
                                                Fin.data(title = goalName.trim()).put("target", num(goalTarget)), kind = "goal") }
                                            goalName = ""; goalTarget = ""
                                        }, enabled = goalName.isNotBlank() && num(goalTarget) > 0, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Add goal")) }
                                    }
                                }
                            }
                        }
                        else -> {
                            item {
                                Card(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(18.dp)) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(tr("Export to Tally (XML)"), fontWeight = FontWeight.SemiBold)
                                        Text(tr("This month's paid entries as Tally vouchers (Receipt / Payment). In Tally: Import → Vouchers."), style = MaterialTheme.typography.bodySmall)
                                        Button({ FinPro.shareTally(ctx, all, bookName) }) { Text(tr("Export this month")) }
                                    }
                                }
                                Card(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(18.dp)) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(tr("Match a bank statement (CSV)"), fontWeight = FontWeight.SemiBold)
                                        Text(tr("Date, description, amount (− for money out). Matching entries (same amount, within 3 days) are ticked as matched; the rest are added as new paid entries."),
                                            style = MaterialTheme.typography.bodySmall)
                                        Button({ pickCsv.launch(arrayOf("text/*", "text/csv", "application/vnd.ms-excel", "*/*")) }, enabled = isOwner) { Text(tr("Choose CSV file")) }
                                        bankResult?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    addTo?.let { g ->
        AlertDialog(onDismissRequest = { addTo = null }, title = { Text(tr("Add savings") + " — " + g.d.optString("title")) },
            text = { OutlinedTextField(addAmt, { addAmt = it }, label = { Text(Currency.label("Amount")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)) },
            confirmButton = { TextButton({
                app.run(scope) { app.sync.finSave(null, book, System.currentTimeMillis(), num(addAmt), "out", "paid", "Savings",
                    Fin.data(title = "Savings — " + g.d.optString("title")).put("goalID", g.id)) }
                addTo = null
            }, enabled = num(addAmt) > 0) { Text(tr("Save")) } },
            dismissButton = { TextButton({ addTo = null }) { Text(tr("Cancel")) } })
    }
}

object FinPro {
    private fun x(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun shareTally(ctx: android.content.Context, all: List<Rec>, company: String) {
        val cal = java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0) }
        val from = cal.timeInMillis
        shareTallyList(ctx, all.filter { it.s("kind") == "entry" && it.status == "paid" && it.finDate >= from }, company)
    }

    /** These entries (already chosen) as Tally vouchers. */
    fun shareTallyList(ctx: android.content.Context, rows: List<Rec>, company: String) {
        val f = SimpleDateFormat("yyyyMMdd", Locale.US)
        val v = StringBuilder()
        rows.forEach { l ->
            val type = if (l.isIn) "Receipt" else "Payment"
            val ledger = x(l.d.optString("party").ifEmpty { l.s("category") })
            val cashBank = if (l.d.optString("mode", "Cash") == "Cash") "Cash" else "Bank"
            val amt = String.format(Locale.US, "%.2f", l.amount)
            v.append("""<TALLYMESSAGE xmlns:UDF="TallyUDF"><VOUCHER VCHTYPE="$type" ACTION="Create"><DATE>${f.format(java.util.Date(l.finDate))}</DATE><VOUCHERTYPENAME>$type</VOUCHERTYPENAME><NARRATION>${x(l.d.optString("title"))}</NARRATION>""")
            v.append("""<ALLLEDGERENTRIES.LIST><LEDGERNAME>$ledger</LEDGERNAME><ISDEEMEDPOSITIVE>${if (l.isIn) "No" else "Yes"}</ISDEEMEDPOSITIVE><AMOUNT>${if (l.isIn) amt else "-$amt"}</AMOUNT></ALLLEDGERENTRIES.LIST>""")
            v.append("""<ALLLEDGERENTRIES.LIST><LEDGERNAME>$cashBank</LEDGERNAME><ISDEEMEDPOSITIVE>${if (l.isIn) "Yes" else "No"}</ISDEEMEDPOSITIVE><AMOUNT>${if (l.isIn) "-$amt" else amt}</AMOUNT></ALLLEDGERENTRIES.LIST></VOUCHER></TALLYMESSAGE>""").append('\n')
        }
        val xml = """<ENVELOPE><HEADER><TALLYREQUEST>Import Data</TALLYREQUEST></HEADER><BODY><IMPORTDATA><REQUESTDESC><REPORTNAME>Vouchers</REPORTNAME><STATICVARIABLES><SVCURRENTCOMPANY>${x(company)}</SVCURRENTCOMPANY></STATICVARIABLES></REQUESTDESC><REQUESTDATA>
$v</REQUESTDATA></IMPORTDATA></BODY></ENVELOPE>"""
        val dir = java.io.File(ctx.cacheDir, "open").apply { mkdirs() }
        val file = java.io.File(dir, "Tally $company.xml").apply { writeText(xml) }
        InAppShare.offer(file, "text/xml", "Tally export")
    }

    /** Reads date, description, amount from each CSV line; matches entries by amount within 3 days, adds the rest. */
    fun matchBank(app: AppState, book: String, all: List<Rec>, csv: String): String {
        val fmts = listOf("dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "dd/MM/yy", "dd-MMM-yyyy", "dd MMM yyyy").map { SimpleDateFormat(it, Locale.US).apply { isLenient = false } }
        fun date(s: String): Long? = fmts.firstNotNullOfOrNull { f -> runCatching { f.parse(s.trim())?.time }.getOrNull() }
        var matched = 0; var added = 0
        val used = mutableSetOf<String>()
        // 18 Dec 2026: statements with a header (Debit / Credit columns, quoted text with commas) go through FinImport, which reads them
        // correctly; headerless "date, description, amount" lines keep the old reading below.
        val table = FinImport.csv(csv)
        val known = FinImport.parse(table).rows
        val lines: List<Triple<Long, String, Double>> = if (known.isNotEmpty()) known.map { Triple(it.date, it.note.ifEmpty { it.title }, if (it.isIn) it.amount else -it.amount) }
        else table.mapNotNull { cols ->
            if (cols.size < 3) return@mapNotNull null
            val d = cols.firstNotNullOfOrNull { date(it) } ?: return@mapNotNull null
            val amt = cols.reversed().firstNotNullOfOrNull { Currency.strip(it).toDoubleOrNull()?.takeIf { v -> v != 0.0 } } ?: return@mapNotNull null
            Triple(d, cols.firstOrNull { c -> date(c) == null && c.replace(",", "").toDoubleOrNull() == null && c.isNotBlank() } ?: "Bank entry", amt)
        }
        for ((d, desc, amt) in lines) {
            val inFlow = amt > 0
            val hit = all.firstOrNull { r -> r.id !in used && r.s("kind") == "entry" && kotlin.math.abs(r.amount - kotlin.math.abs(amt)) < 0.01 &&
                r.isIn == inFlow && kotlin.math.abs(r.finDate - d) <= 3 * 86_400_000L }
            if (hit != null) {
                used += hit.id; matched++
                if (!hit.d.optBoolean("bankMatched")) app.sync.finSave(hit, book, hit.finDate, hit.amount, hit.s("direction"), "paid", hit.s("category"), JSONObject(hit.d.toString()).put("bankMatched", true))
            } else {
                added++
                app.sync.finSave(null, book, d, kotlin.math.abs(amt), if (inFlow) "in" else "out", "paid", if (inFlow) "Other income" else "Bank charges",
                    Fin.data(title = desc.take(60), mode = "Bank").put("bankMatched", true))
            }
        }
        return "✅ $matched matched · $added added from the statement"
    }
}
