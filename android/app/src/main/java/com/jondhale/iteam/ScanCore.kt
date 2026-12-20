package com.jondhale.iteam

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ✨ Scan & fill on Android and the PC (20 Dec 2026), the iPhone's rules (iTeam/Features/AI/AIScan.swift):
// the paper's text (read on the phone, or by the user's own AI on the PC) is turned into form values by AI,
// or — without AI — by simple rules (labelled lines, dates, amounts, phones, emails). The person checks before saving.

enum class ScanType { TEXT, LONG, NUMBER, MONEY, DATE, PHONE, EMAIL, CHOICE }

class ScanField(val key: String, val label: String, val type: ScanType = ScanType.TEXT, val options: List<String> = emptyList())

/** [title] is shown on the button ("Scan a court paper"); [what] tells the AI what the paper usually is. */
class ScanSpec(val title: String, val what: String, val fields: List<ScanField>, val hint: String = "")

class ScanOutput(val values: MutableMap<String, String> = mutableMapOf(), val text: String = "") {
    fun str(k: String): String? = values[k]?.trim()?.takeIf { it.isNotEmpty() }
    fun number(k: String): Double? = str(k)?.let { ScanFill.number(it) }
    /** Epoch ms, or null. */
    fun date(k: String): Long? = str(k)?.let { ScanFill.date(it) }
    fun amountText(k: String): String? = number(k)?.let { if (it % 1.0 == 0.0) "%.0f".format(it) else it.toString() }
}

object ScanFill {
    fun allowed(store: Store) = AiSettings.enabled(store) && AiSettings.featureOn(store, AiFeature.SCAN)
    fun aiReady(store: Store) = AiSettings.enabled(store) && AiSettings.ready(store)

    private const val rules = "You turn the text of a scanned paper into form values. Reply with ONE JSON object and nothing else. " +
        "Copy values exactly as written on the paper; never guess or invent. Use \"\" when a value isn't on the paper."

    private fun describe(f: ScanField): String {
        val t = when (f.type) {
            ScanType.DATE -> "date as YYYY-MM-DD (add HH:mm if a time is written)"
            ScanType.NUMBER, ScanType.MONEY -> "number, digits only, no commas or currency"
            ScanType.PHONE -> "phone number"
            ScanType.EMAIL -> "email"
            ScanType.LONG -> "text, may be several lines"
            ScanType.CHOICE -> "one of: " + f.options.joinToString(" / ")
            ScanType.TEXT -> "short text"
        }
        return "\"${f.key}\": ${f.label} — $t"
    }

    fun prompt(text: String?, spec: ScanSpec): String {
        var p = "The paper is ${spec.what}.\n"
        if (spec.hint.isNotEmpty()) p += spec.hint + "\n"
        p += "JSON keys:\n" + spec.fields.joinToString("\n") { describe(it) }
        if (text == null) return "$p\n\nThe paper is in the picture."
        val body = if (text.length > 6500) text.take(6500) else text
        return "$p\n\nTEXT OF THE PAPER:\n\"\"\"\n$body\n\"\"\""
    }

    fun json(raw: String): JSONObject? {
        val a = raw.indexOf('{'); val b = raw.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        return runCatching { JSONObject(raw.substring(a, b + 1)) }.getOrNull()
    }

    private fun clean(v: Any?, f: ScanField): String {
        var s = when (v) { null, JSONObject.NULL -> ""; is JSONArray -> (0 until v.length()).joinToString(", ") { v.opt(it).toString() }; else -> v.toString() }.trim()
        if (s.lowercase() in listOf("null", "n/a", "na", "none", "-")) s = ""
        return when (f.type) {
            ScanType.NUMBER, ScanType.MONEY -> number(s)?.let { if (it % 1.0 == 0.0) "%.0f".format(it) else it.toString() } ?: ""
            ScanType.CHOICE -> f.options.firstOrNull { it.equals(s, true) } ?: f.options.firstOrNull { s.isNotEmpty() && (it.lowercase().contains(s.lowercase()) || s.lowercase().contains(it.lowercase())) } ?: ""
            else -> s
        }
    }

    class Result(val out: ScanOutput, val usedAI: Boolean, val note: String?)

    /** Text of the paper → values (blocking: AI may be called). */
    fun fill(store: Store, text: String, spec: ScanSpec): Result {
        if (text.isBlank()) return Result(ScanOutput(text = text), false, "Couldn't read any text. Try a sharper, well-lit photo.")
        if (aiReady(store)) {
            try {
                val raw = Ai.complete(store, prompt(text, spec), rules)
                val o = json(raw)
                if (o != null) { val out = ScanOutput(text = text); spec.fields.forEach { out.values[it.key] = clean(o.opt(it.key), it) }; return Result(out, true, null) }
            } catch (e: Exception) {
                return Result(heuristics(text, spec), false, "AI couldn't help this time (${e.message}). Filled what could be read.")
            }
        }
        return Result(heuristics(text, spec), false, if (aiReady(store)) "AI gave no usable answer. Filled what could be read." else null)
    }

    /** The PC: the picture itself goes to the user's own AI (it reads and fills in one step). Blocking. */
    fun fillImage(store: Store, jpeg: ByteArray, spec: ScanSpec): Result {
        if (!aiReady(store)) throw Exception("Scanning a picture on this computer needs AI: turn it on in Settings → AI assistant (your own ChatGPT, Claude or Gemini key).")
        val raw = Ai.vision(store, prompt(null, spec) + "\nAlso put everything written on the paper, as plain text, under the key \"_text\".", rules, jpeg)
        val o = json(raw) ?: throw Exception("The AI didn't return the form values. Try a clearer picture.")
        val out = ScanOutput(text = o.optString("_text"))
        spec.fields.forEach { out.values[it.key] = clean(o.opt(it.key), it) }
        return Result(out, true, null)
    }

    // MARK: Without AI

    fun heuristics(text: String, spec: ScanSpec): ScanOutput {
        val out = ScanOutput(text = text)
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val dates = findDates(text)
        val phones = Regex("(?:\\+91[\\s-]?)?[6-9]\\d{4}[\\s-]?\\d{5}|\\+?\\d[\\d\\s-]{8,14}\\d").findAll(text).map { it.value.trim() }.toList()
        var usedDate = 0
        for (f in spec.fields) {
            var v = labelled(f.label, lines) ?: ""
            when (f.type) {
                ScanType.DATE -> v = date(v)?.let { iso(it) } ?: if (usedDate < dates.size) iso(dates[usedDate++]) else ""
                ScanType.MONEY, ScanType.NUMBER -> {
                    val n = number(v) ?: if (f.type == ScanType.MONEY) bestAmount(lines) else null
                    v = n?.let { if (it % 1.0 == 0.0) "%.0f".format(it) else it.toString() } ?: ""
                }
                ScanType.PHONE -> if (v.isEmpty()) v = phones.firstOrNull() ?: ""
                ScanType.EMAIL -> if (v.isEmpty()) v = Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE).find(text)?.value ?: ""
                ScanType.CHOICE -> v = f.options.firstOrNull { o -> text.lowercase().contains(o.lowercase()) } ?: ""
                ScanType.LONG -> if (v.isEmpty() && f.key == spec.fields.lastOrNull { it.type == ScanType.LONG }?.key) v = text.take(1500)
                ScanType.TEXT -> if (v.isEmpty() && f.key == spec.fields.firstOrNull()?.key) v = lines.firstOrNull() ?: ""
            }
            out.values[f.key] = v
        }
        return out
    }

    /** "Label: value" or "Label - value" on the same line. */
    private fun labelled(label: String, lines: List<String>): String? {
        val key = label.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).firstOrNull { it.length > 2 } ?: return null
        for (l in lines) {
            if (!l.lowercase().contains(key)) continue
            val sep = l.indexOfFirst { it == ':' || it == '-' || it == '–' }
            if (sep < 0) continue
            val v = l.substring(sep + 1).trim()
            if (v.isNotEmpty()) return v
        }
        return null
    }

    private fun bestAmount(lines: List<String>): Double? {
        val keyed = lines.filter { l -> listOf("total", "amount", "grand", "net", "₹", "rs", "inr", "payable").any { l.lowercase().contains(it) } }
        return (keyed.ifEmpty { lines }).flatMap { numbers(it) }.maxOrNull()
    }
    private fun numbers(l: String): List<Double> = Regex("\\d[\\d,]*(\\.\\d{1,2})?").findAll(l).mapNotNull { number(it.value) }.toList()

    fun number(s: String): Double? {
        val t = s.replace(",", "").replace(Currency.symbol.trim(), "").replace("₹", "").replace("Rs.", "").replace("Rs", "").replace("INR", "").trim()
        t.toDoubleOrNull()?.let { return it }
        return Regex("-?\\d+(\\.\\d+)?").find(t)?.value?.toDoubleOrNull()
    }

    private val formats = listOf("yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy", "dd.MM.yyyy", "dd/MM/yy", "dd-MM-yy",
        "dd-MMM-yyyy", "dd MMM yyyy", "d MMM yyyy", "d MMMM yyyy", "dd MMMM yyyy", "MMMM d, yyyy", "MMM d, yyyy")
    /** Epoch ms, or null. */
    fun date(s: String): Long? {
        val t = s.trim().replace(Regex("(\\d)(st|nd|rd|th)\\b"), "$1")
        if (t.isEmpty()) return null
        for (f in formats) {
            val df = SimpleDateFormat(f, Locale.ENGLISH).apply { isLenient = false }
            val d = runCatching { df.parse(t) }.getOrNull() ?: continue
            val y = Calendar.getInstance().apply { time = d }.get(Calendar.YEAR)
            if (y in 1900..2200) return d.time
        }
        return findDates(t).firstOrNull()
    }
    private fun findDates(text: String): List<Long> {
        val re = Regex("\\b\\d{4}-\\d{2}-\\d{2}\\b|\\b\\d{1,2}[./-]\\d{1,2}[./-]\\d{2,4}\\b|\\b\\d{1,2}(?:st|nd|rd|th)?[ -](?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*[ -,]*\\d{4}\\b", RegexOption.IGNORE_CASE)
        return re.findAll(text).mapNotNull { m ->
            val v = m.value.replace(Regex("(\\d)(st|nd|rd|th)"), "$1").replace("Sept", "Sep")
            formats.firstNotNullOfOrNull { f -> runCatching { SimpleDateFormat(f, Locale.ENGLISH).apply { isLenient = false }.parse(v) }.getOrNull()?.time }
        }.toList()
    }
    fun iso(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        val f = if (c.get(Calendar.HOUR_OF_DAY) == 0 && c.get(Calendar.MINUTE) == 0) "yyyy-MM-dd" else "yyyy-MM-dd HH:mm"
        return SimpleDateFormat(f, Locale.US).format(Date(ms))
    }

    /** The record forms' fields (title, amount, dates, status, notes and the module's extra details) as scan fields. */
    fun bizSpec(spec: BizSpec, kind: BizKind): ScanSpec {
        val fields = mutableListOf<ScanField>()
        kind.fields.forEach { f ->
            fields += when (f.key) {
                BK.title -> ScanField("title", f.label); BK.subtitle -> ScanField("subtitle", f.label)
                BK.phone -> ScanField("phone", f.label, ScanType.PHONE); BK.amount -> ScanField("amount", f.label, ScanType.MONEY)
                BK.date -> ScanField("date", f.label, ScanType.DATE); BK.due -> ScanField("due", f.label, ScanType.DATE)
                BK.status -> ScanField("status", f.label, ScanType.CHOICE, kind.statuses); BK.notes -> ScanField("notes", f.label, ScanType.LONG)
            }
        }
        kind.extras.forEach { x -> fields += ScanField("x:$x", x) }
        val what = when (spec.module) {
            "legal" -> "an Indian court or legal paper: petition, order, notice, cause list or vakalatnama"
            "clinic" -> "a clinic paper: appointment slip, bill or prescription"
            "rent" -> "a rent agreement, receipt or bill"
            "khata" -> "a shop bill or receipt"
            "tuition", "admissions" -> "a school or tuition form, receipt or fee slip"
            else -> "a paper about this ${kind.label.lowercase()} (form, bill, receipt or letter)"
        }
        return ScanSpec("Scan a paper to fill this ${kind.label.lowercase()}", what, fields)
    }
}
