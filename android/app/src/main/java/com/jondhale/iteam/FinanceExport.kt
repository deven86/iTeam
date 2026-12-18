package com.jondhale.iteam

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.util.Calendar
import org.json.JSONObject

// Finance, 16 Dec 2026 (pipeline A75, same as iPhone FinanceExtras.swift): export a chosen period and kind, a QR on the
// PDF that opens the same view later (members of the book only), a month wheel, and a bank-style list of every entry.

/** Start of the month that holds [ms]. */
fun monthStart(ms: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ms; set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis
fun monthAdd(ms: Long, n: Int): Long = Calendar.getInstance().apply { timeInMillis = monthStart(ms); add(Calendar.MONTH, n) }.timeInMillis
fun monthTitle(ms: Long): String = java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(ms))
private fun monthKey(ms: Long?): String = ms?.let { java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.US).format(java.util.Date(it)) } ?: ""
private fun monthOf(k: String): Long? = k.split("-").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }?.let { (y, m) ->
    Calendar.getInstance().apply { clear(); set(y, m - 1, 1) }.timeInMillis
}

/** "both", "income", "expenses". */
fun finKeeps(what: String, r: Rec) = what == "both" || (what == "income") == r.isIn

/** Whole months, both ends included; null ends = all data. */
data class FinPeriod(val from: Long?, val to: Long?) {
    fun contains(ms: Long) = (from == null || ms >= monthStart(from)) && (to == null || ms < monthAdd(to, 1))
    val label: String get() = when {
        from == null && to == null -> tr("All data")
        from != null && to != null && monthStart(from) == monthStart(to) -> monthTitle(from)
        from != null && to != null -> monthTitle(from) + " – " + monthTitle(to)
        from != null -> tr("From") + " " + monthTitle(from)
        else -> tr("Until") + " " + monthTitle(to!!)
    }
}

/** What a Finance QR asks to show (same link as iPhone): iteam://open/finance?book=&owner=&from=yyyy-MM&to=yyyy-MM&what= */
data class FinLink(val book: String, val owner: String, val period: FinPeriod, val what: String) {
    val url: String get() {
        fun e(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
        return "iteam://open/finance?book=${e(book)}&owner=${e(owner)}&from=${monthKey(period.from)}&to=${monthKey(period.to)}&what=$what"
    }
    companion object {
        /** Set by a scan or link; FinanceHome opens it. */
        val pending = mutableStateOf<FinLink?>(null)
        /** A scanned receipt / voucher: the entry FinanceHome opens after switching to its book. */
        val pendingEntry = mutableStateOf<String?>(null)
        fun parse(u: String): FinLink? {
            val q = android.net.Uri.parse(u)
            val book = q.getQueryParameter("book")?.takeIf { it.isNotEmpty() } ?: return null
            return FinLink(book, q.getQueryParameter("owner") ?: "", FinPeriod(monthOf(q.getQueryParameter("from") ?: ""), monthOf(q.getQueryParameter("to") ?: "")),
                (q.getQueryParameter("what") ?: "both").takeIf { it in listOf("both", "income", "expenses") } ?: "both")
        }
        /** Only the people of that book: its owner / admins (a company book), or the owner himself (a personal book). */
        fun mine(app: AppState, l: FinLink) = if (l.book == "personal") l.owner == app.store.me else app.sync.finBooks().any { it.first == l.book }
    }
}

/** Apple-style wheels (month and year) to jump straight to any month. */
@Composable
fun MonthWheelDialog(month: Long, allowFuture: Boolean = false, onPick: (Long) -> Unit, onDone: () -> Unit) {
    val c = Calendar.getInstance().apply { timeInMillis = month }
    var m by remember { mutableIntStateOf(c.get(Calendar.MONTH)) }
    var y by remember { mutableIntStateOf(c.get(Calendar.YEAR)) }
    val nowYear = Calendar.getInstance().get(Calendar.YEAR)
    val names = java.text.DateFormatSymbols.getInstance().months.take(12).toTypedArray()
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Choose month")) },
        text = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                AndroidView({ ctx -> android.widget.NumberPicker(ctx).apply {
                    minValue = 0; maxValue = 11; displayedValues = names; value = m; wrapSelectorWheel = true
                    setOnValueChangedListener { _, _, v -> m = v }
                } }, Modifier.weight(1f))
                AndroidView({ ctx -> android.widget.NumberPicker(ctx).apply {
                    minValue = nowYear - 25; maxValue = nowYear + (if (allowFuture) 5 else 0); value = y; wrapSelectorWheel = false
                    setOnValueChangedListener { _, _, v -> y = v }
                } }, Modifier.width(110.dp))
            }
        },
        confirmButton = { TextButton({
            var t = Calendar.getInstance().apply { clear(); set(y, m, 1) }.timeInMillis
            if (!allowFuture && t > System.currentTimeMillis()) t = monthStart(System.currentTimeMillis())
            onPick(t); onDone()
        }) { Text(tr("Done")) } },
        dismissButton = { TextButton({ onPick(monthStart(System.currentTimeMillis())); onDone() }) { Text(tr("This month")) } })
}

/** ← month → bar; tap the month for the wheels. */
@Composable
fun MonthBar(month: Long, onChange: (Long) -> Unit) {
    var wheel by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onChange(monthAdd(month, -1)) }) { Icon(Icons.Default.ChevronLeft, tr("Previous month")) }
        Row(Modifier.weight(1f).clickable { wheel = true }.padding(8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(monthTitle(month), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            Icon(Icons.Default.UnfoldMore, tr("Choose month"), Modifier.size(18.dp))
        }
        IconButton({ onChange(monthAdd(month, 1)) }, enabled = monthStart(month) < monthStart(System.currentTimeMillis())) {
            Icon(Icons.Default.ChevronRight, tr("Next month"))
        }
    }
    if (wheel) MonthWheelDialog(month, onPick = onChange) { wheel = false }
}

/** Export: period (this month / choose months / all) × income / expenses / both, as PDF (with QR), CSV or Tally. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FinExportDialog(app: AppState, all: List<Rec>, book: String, bookName: String, month: Long, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var span by remember { mutableIntStateOf(0) }
    var from by remember { mutableLongStateOf(month) }
    var to by remember { mutableLongStateOf(month) }
    var what by remember { mutableStateOf("both") }
    var wheel by remember { mutableIntStateOf(-1) }
    val period = when (span) { 0 -> FinPeriod(month, month); 1 -> FinPeriod(minOf(from, to), maxOf(from, to)); else -> FinPeriod(null, null) }
    val chosen = all.filter { it.s("kind") == "entry" && period.contains(it.finDate) && finKeeps(what, it) }.sortedBy { it.finDate }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Export")) },
        text = { Column {
            Text(tr("Period"), fontWeight = FontWeight.SemiBold)
            FlowRow { listOf(tr("This month"), tr("Choose months"), tr("All data")).forEachIndexed { i, t -> FilterChip(span == i, { span = i }, { Text(t) }, Modifier.padding(end = 6.dp)) } }
            if (span == 0) Text(monthTitle(month), style = MaterialTheme.typography.bodySmall)
            if (span == 1) Row {
                TextButton({ wheel = 0 }) { Text(tr("From") + ": " + monthTitle(from)) }
                TextButton({ wheel = 1 }) { Text(tr("To") + ": " + monthTitle(to)) }
            }
            Text(tr("Entries"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            FlowRow { listOf("both" to "Both", "income" to "Income only", "expenses" to "Expenses only").forEach { (k, t) -> FilterChip(what == k, { what = k }, { Text(tr(t)) }, Modifier.padding(end = 6.dp)) } }
            Text(if (chosen.isEmpty()) tr("Nothing in this period.") else "${chosen.size} · ${period.label}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 8.dp)) {
                Button({
                    val link = FinLink(book, app.store.me, period, what)
                    val kind = when (what) { "income" -> " · " + tr("Income"); "expenses" -> " · " + tr("Expenses"); else -> "" }
                    // 18 Dec: the logo and name on the PDF are those of the company this book belongs to.
                    val keep = app.store.pref("activeCompanyID")
                    if (book != "personal") app.store.setPref("activeCompanyID", book)
                    runCatching { Reports.share(ctx, "Finance", "$bookName — ${period.label}$kind", finReportLines(chosen), colors = listOf(0xFF0BA360, 0xFF3CBA92),
                        charts = ModuleCharts.finance(app, book), qr = link.url) }.onFailure { app.toast = it.message }
                    app.store.setPref("activeCompanyID", keep)
                    onDone()
                }, enabled = chosen.isNotEmpty()) { Text("PDF") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton({ shareFinCsv(ctx, chosen, "Finance $bookName ${period.label}"); onDone() }, enabled = chosen.isNotEmpty()) { Text("CSV") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton({ FinPro.shareTallyList(ctx, chosen.filter { it.status == "paid" }, bookName); onDone() }, enabled = chosen.any { it.status == "paid" }) { Text("Tally") }
            }
        } },
        confirmButton = { TextButton(onDone) { Text(tr("Close")) } })
    if (wheel >= 0) MonthWheelDialog(if (wheel == 0) from else to, onPick = { if (wheel == 0) from = it else to = it }) { wheel = -1 }
}

/** Report lines: totals, then every entry oldest first with the running balance of paid money. */
fun finReportLines(rows: List<Rec>): List<String> {
    val paid = rows.filter { it.status == "paid" }
    val inc = paid.filter { it.isIn }.sumOf { it.amount }; val exp = paid.filter { !it.isIn }.sumOf { it.amount }
    val out = mutableListOf("## " + tr("Summary"), "${tr("Income")} ${money(inc)} · ${tr("Expenses")} ${money(exp)} · ${tr("Net")} ${money(inc - exp)}", "## " + tr("Entries"))
    var bal = 0.0
    rows.sortedBy { it.finDate }.forEach { r ->
        if (r.status == "paid") bal += if (r.isIn) r.amount else -r.amount
        out += listOf(dateText(r.finDate), (if (r.isIn) "+" else "−") + money(r.amount), r.s("category"), r.d.optString("title"), r.d.optString("party"),
            if (r.status == "paid") tr("Bal") + " " + money(bal) else r.status).filter { it.isNotEmpty() }.joinToString(" · ")
    }
    return out
}

fun shareFinCsv(ctx: android.content.Context, rows: List<Rec>, name: String) {
    fun c(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
    val f = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    val csv = (listOf("Date,Type,Amount,Status,Category,What,Party,Mode,Reference,Cheque") + rows.map { r ->
        listOf(f.format(java.util.Date(r.finDate)), if (r.isIn) "Income" else "Expense", String.format(java.util.Locale.US, "%.2f", r.amount), r.status,
            c(r.s("category")), c(r.d.optString("title")), c(r.d.optString("party")), c(r.d.optString("mode")), c(r.d.optString("reference")), c(r.d.optString("chequeNo"))).joinToString(",")
    }).joinToString("\n")
    val dir = java.io.File(ctx.cacheDir, "open").apply { mkdirs() }
    val file = java.io.File(dir, name.replace("/", "-") + ".csv").apply { writeText(csv) }
    InAppShare.offer(file, "text/csv", "Finance CSV")
}

/** Every entry of the book, newest first, like a bank statement: date headers, party, mode, amount and balance. */
fun LazyListScope.finAllEntries(all: List<Rec>, what: String, onWhat: (String) -> Unit, search: String, onSearch: (String) -> Unit,
                                shown: Int, onMore: () -> Unit, open: (Rec) -> Unit) {
    val entries = all.filter { it.s("kind") == "entry" }
    val bal = HashMap<String, Double>().also { m -> var b = 0.0; entries.sortedBy { it.finDate }.forEach { r -> if (r.status == "paid") { b += if (r.isIn) r.amount else -r.amount; m[r.id] = b } } }
    val q = search.trim().lowercase()
    val list = entries.filter { finKeeps(what, it) && (q.isEmpty() || listOf(it.d.optString("title"), it.d.optString("party"), it.s("category"), it.d.optString("mode"), it.d.optString("reference"))
        .joinToString(" ").lowercase().contains(q)) }.sortedByDescending { it.finDate }
    item(key = "allHead") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(tr("All entries") + " (${list.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Row { listOf("both" to "Both", "income" to "Income only", "expenses" to "Expenses only").forEach { (k, t) -> FilterChip(what == k, { onWhat(k) }, { Text(tr(t)) }, Modifier.padding(end = 6.dp)) } }
            OutlinedTextField(search, onSearch, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(tr("Search party, what, category…")) })
        }
    }
    val page = list.take(shown)
    itemsIndexed(page, key = { _, r -> "all" + r.id }) { i, r -> Column {
        if (i == 0 || dateText(page[i - 1].finDate) != dateText(r.finDate))
            Text(dateText(r.finDate), Modifier.padding(start = 16.dp, top = 10.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().clickable { open(r) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.d.optString("party").ifEmpty { r.d.optString("title").ifEmpty { r.s("category") } }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(if (r.d.optString("party").isEmpty()) "" else r.d.optString("title"), r.d.optString("mode"), if (r.status == "paid") "" else tr(r.status))
                    .filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text((if (r.isIn) "+" else "−") + money(r.amount), fontWeight = FontWeight.Bold, color = if (r.isIn) Color(0xFF16A34A) else Color(0xFFDC2626))
                bal[r.id]?.let { Text(tr("Bal") + " " + money(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    } }
    if (list.size > shown) item(key = "allMore") { TextButton(onMore, Modifier.padding(horizontal = 8.dp)) { Text(tr("Show more")) } }
}


/** Old data for a new admin or employee (16 Dec 2026, pipeline A73, same as iPhone): the owner or an admin ticks what to hand on. */
@Composable
fun OldDataDialog(app: AppState, comp: Rec, user: String, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val me = app.store.me
    val isAdmin = isStaff(comp.d, user)
    var attendance by remember { mutableStateOf(true) }
    var stock by remember { mutableStateOf(true) }
    val shared = remember { app.store.convList().filter { it.isGroup && !it.left && user in it.members && (it.owner == me || me in it.admins) }.sortedBy { it.title } }
    val groups = remember { mutableStateListOf<String>() }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Send old data")) },
        text = { Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(attendance, { attendance = it }); Text(tr("Attendance (their days, leaves, holidays)")) }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(stock, { stock = it }); Text(tr(if (isAdmin) "Company: finance, stock and procurement" else "Stock and procurement of their stores")) }
            Text(tr(if (isAdmin) "They are an admin, so they get the whole company." else "Only what belongs to their own work: never other people's salary, HR or private records."),
                style = MaterialTheme.typography.labelSmall)
            if (shared.isNotEmpty()) {
                Text(tr("Past messages and tasks of groups"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                shared.forEach { c -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(c.id in groups, { if (it) groups += c.id else groups -= c.id }); Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } }
            }
        } },
        confirmButton = { TextButton({
            val pick = groups.toSet()
            onDone()
            app.run(scope) {
                var n = 0
                if (attendance) n += app.sync.attRestore(user, quiet = true)
                if (stock) n += app.sync.webSendCompanyData(user, share = true)
                if (pick.isNotEmpty()) app.sync.resendShared(user, only = pick, share = true).let { n += it.first + it.second }
                app.toast = if (n > 0) tr("Sent %d items. They arrive when their phone syncs.").replace("%d", n.toString()) else tr("Nothing to send — add them as a contact first.")
            }
        }, enabled = attendance || stock || groups.isNotEmpty()) { Text(tr("Send")) } },
        dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
}

/** Someone resigns or moves (16 Dec 2026, same as iPhone): their open tasks go to the person who takes over, who also gets the
 *  past messages and tasks of those groups. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HandOverDialog(app: AppState, comp: Rec, leaver: String, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val me = app.store.me
    val tasks = remember { app.store.taskList().filter { t ->
        !t.deleted && t.status != "done" && leaver in t.assignees &&
            (t.createdBy == me || t.conv?.let { app.store.conv(it) }?.let { it.owner == me || me in it.admins } == true)
    } }
    val people = remember { app.sync.attAll("member", comp.id).filter { !it.deleted && it.d.optString("userID").let { u -> u.isNotEmpty() && u != leaver } }.map { it.d.optString("userID") }.distinct() }
    var to by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Hand over work")) },
        text = { Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            Text(tr("Who takes over"), fontWeight = FontWeight.SemiBold)
            FlowRow { people.forEach { u -> FilterChip(to == u, { to = u }, { Text(if (u == me) tr("Me") else app.store.name(u)) }, Modifier.padding(end = 4.dp)) } }
            Text(tr("%d open tasks move to them, with their history. They also get the past messages and tasks of those groups.").replace("%d", tasks.size.toString()),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            tasks.take(30).forEach { Text("• " + it.title, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
        } },
        confirmButton = { TextButton({
            val who = to
            onDone()
            app.run(scope) {
                val convs = mutableSetOf<String>()
                for (t in tasks) {
                    t.conv?.let { convs += it }
                    app.sync.updateTask(t.id, "handed over from ${app.store.name(leaver)} to ${if (who == me) app.store.myName else app.store.name(who)}", loud = true) { p ->
                        p.put("assignees", org.json.JSONArray((t.assignees.filter { it != leaver } + who).distinct())); listOf("assignees") }
                }
                if (who != me && convs.isNotEmpty()) app.sync.resendShared(who, only = convs, share = true)
                app.toast = tr("%d tasks handed over.").replace("%d", tasks.size.toString())
            }
        }, enabled = to.isNotEmpty() && tasks.isNotEmpty()) { Text(tr("Hand over")) } },
        dismissButton = { TextButton(onDone) { Text(tr("Cancel")) } })
}


/** Transfer a grievance (17 Dec 2026, same as iPhone): to another person, who gets it with its notes and files to handle, or
 *  to another company's list. The original keeps "Transferred to …" so whoever raised it sees where it went. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GrievanceTransfer(app: AppState, r: Rec, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val people = remember { app.store.contactList().filter { it.userID != app.store.me } }
    val companies = remember { listOf("" to tr("Personal")) + app.sync.crmCompanies() }
    var person by remember { mutableStateOf("") }
    var company by remember { mutableStateOf<String?>(null) }
    fun note(t: String) = (if (r.s("notes").isEmpty()) "" else r.s("notes") + "\n") + t + " — " + dateText(System.currentTimeMillis())
    Column(Modifier.padding(bottom = 12.dp)) {
        Text(tr("Transfer"), fontWeight = FontWeight.SemiBold)
        Text(tr("To a person"), style = MaterialTheme.typography.labelMedium)
        FlowRow { people.take(40).forEach { c -> FilterChip(person == c.userID, { person = c.userID }, { Text(c.name) }, Modifier.padding(end = 4.dp)) } }
        Button({
            val name = app.store.name(person); val who = person
            onDone()
            app.run(scope) {
                val ex = JSONObject((r.p.optJSONObject("extra") ?: JSONObject()).toString())
                val copy = JSONObject(r.p.toString()).put("id", "g" + newID())
                    .put("extra", JSONObject(ex.toString()).put("Handled by", name).put("Transferred from", app.store.myName))
                    .put("notes", note("Transferred by ${app.store.myName} to $name"))
                if (r.status !in listOf("Resolved", "Not upheld", "Closed")) copy.put("status", "Under review")
                app.sync.saveBiz(copy, app.sync.ensureDirect(who))
                app.sync.saveBiz(JSONObject(r.p.toString()).put("extra", ex.put("Handled by", name)).put("notes", note("Transferred to $name")), r.conv)
                app.toast = tr("Transferred to %@").replace("%@", name)
            }
        }, enabled = person.isNotEmpty()) { Text(tr("Transfer to this person")) }
        Text(tr("To a company"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
        FlowRow { companies.forEach { (id, n) -> FilterChip(company == id, { company = id }, { Text(n) }, Modifier.padding(end = 4.dp)) } }
        OutlinedButton({
            val id = company ?: return@OutlinedButton
            val name = companies.firstOrNull { it.first == id }?.second ?: ""
            onDone()
            app.run(scope) {
                val ex = JSONObject((r.p.optJSONObject("extra") ?: JSONObject()).toString()).put("company", id)
                app.sync.saveBiz(JSONObject(r.p.toString()).put("extra", ex).put("notes", note("Moved to $name")), r.conv)
                app.toast = tr("Moved to %@").replace("%@", name)
            }
        }, enabled = company != null && company != r.extra("company")) { Text(tr("Move to this company")) }
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}
