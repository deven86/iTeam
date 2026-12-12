package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale

/** A36 (13 Dec 2026): the app's money sign, chosen at the start ("Where are you based?") and in Settings — same list as iPhone. */
object Currency {
    data class Place(val id: String, val country: String, val flag: String, val code: String)
    val places = listOf(
        Place("IN", "India", "🇮🇳", "INR"), Place("US", "United States", "🇺🇸", "USD"), Place("AE", "United Arab Emirates", "🇦🇪", "AED"),
        Place("GB", "United Kingdom", "🇬🇧", "GBP"), Place("SA", "Saudi Arabia", "🇸🇦", "SAR"), Place("QA", "Qatar", "🇶🇦", "QAR"),
        Place("OM", "Oman", "🇴🇲", "OMR"), Place("KW", "Kuwait", "🇰🇼", "KWD"), Place("BH", "Bahrain", "🇧🇭", "BHD"),
        Place("CA", "Canada", "🇨🇦", "CAD"), Place("AU", "Australia", "🇦🇺", "AUD"), Place("NZ", "New Zealand", "🇳🇿", "NZD"),
        Place("SG", "Singapore", "🇸🇬", "SGD"), Place("MY", "Malaysia", "🇲🇾", "MYR"), Place("NP", "Nepal", "🇳🇵", "NPR"),
        Place("BD", "Bangladesh", "🇧🇩", "BDT"), Place("LK", "Sri Lanka", "🇱🇰", "LKR"), Place("PK", "Pakistan", "🇵🇰", "PKR"),
        Place("DE", "Germany", "🇩🇪", "EUR"), Place("FR", "France", "🇫🇷", "EUR"), Place("IT", "Italy", "🇮🇹", "EUR"),
        Place("ES", "Spain", "🇪🇸", "EUR"), Place("NL", "Netherlands", "🇳🇱", "EUR"), Place("IE", "Ireland", "🇮🇪", "EUR"),
        Place("ZA", "South Africa", "🇿🇦", "ZAR"), Place("KE", "Kenya", "🇰🇪", "KES"), Place("NG", "Nigeria", "🇳🇬", "NGN"),
        Place("JP", "Japan", "🇯🇵", "JPY"), Place("CN", "China", "🇨🇳", "CNY"), Place("HK", "Hong Kong", "🇭🇰", "HKD"),
        Place("TH", "Thailand", "🇹🇭", "THB"), Place("ID", "Indonesia", "🇮🇩", "IDR"), Place("PH", "Philippines", "🇵🇭", "PHP"),
        Place("BR", "Brazil", "🇧🇷", "BRL"), Place("MX", "Mexico", "🇲🇽", "MXN"), Place("CH", "Switzerland", "🇨🇭", "CHF"))
    val signs = mapOf("INR" to "₹", "USD" to "$", "GBP" to "£", "EUR" to "€", "JPY" to "¥", "CNY" to "¥", "AUD" to "A$", "CAD" to "C$",
        "NZD" to "NZ$", "SGD" to "S$", "HKD" to "HK$", "PHP" to "₱", "THB" to "฿", "NGN" to "₦", "BRL" to "R$", "MXN" to "MX$", "ZAR" to "R")

    @Volatile var code: String = defaultCode(); private set
    @Volatile var region: String = Locale.getDefault().country.ifEmpty { "IN" }; private set
    private fun defaultCode() = runCatching { java.util.Currency.getInstance(Locale.getDefault()).currencyCode }.getOrNull() ?: "INR"

    fun load(store: Store) {
        store.pref("app.currency").takeIf { it.isNotEmpty() }?.let { code = it }
        store.pref("app.currency.region").takeIf { it.isNotEmpty() }?.let { region = it }
    }
    fun set(store: Store, p: Place) { code = p.code; region = p.id; store.setPref("app.currency", p.code); store.setPref("app.currency.region", p.id) }
    val chosen get() = places.any { it.id == region }
    val symbol: String get() = signs[code] ?: "$code "
    val isIndia get() = code == "INR"

    fun number(v: Double, decimals: Int = 0): String =
        NumberFormat.getNumberInstance(if (isIndia) Locale("en", "IN") else Locale.US).apply { maximumFractionDigits = decimals }.format(kotlin.math.abs(v))
    fun money(v: Double, decimals: Int = 0): String = if (!v.isFinite()) symbol + "0" else (if (v < 0) "-" else "") + symbol + number(v, decimals)
    /** "Amount (₹)" → "Amount ($)" — the words translated, the sign from the chosen currency. */
    fun label(words: String) = tr(words) + " (" + symbol.trim() + ")"
    fun strip(s: String): String { var t = s.replace(",", ""); (signs.values + listOf(code, "₹", "Rs.", "Rs", "INR")).forEach { t = t.replace(it, "") }; return t.trim() }
}

@Composable
fun CurrencyPicker(store: Store, onDone: (() -> Unit)? = null) {
    var picked by remember { mutableStateOf(Currency.region) }
    var q by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Where are you based?"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(tr("Money in iTeam is shown in your currency. You can change it later in Settings."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(q, { q = it }, label = { Text(tr("Search country")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(Currency.places.filter { q.isBlank() || it.country.contains(q, true) || it.code.contains(q, true) }, key = { it.id }) { p ->
                val sel = picked == p.id
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { picked = p.id; Currency.set(store, p) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(p.flag, style = MaterialTheme.typography.titleLarge)
                    Text(p.country, Modifier.weight(1f).padding(start = 10.dp))
                    Text("${Currency.signs[p.code] ?: p.code} · ${p.code}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    if (sel) Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        if (onDone != null) Button({
            if (store.pref("app.currency").isEmpty()) Currency.places.firstOrNull { it.id == picked }?.let { Currency.set(store, it) }
            onDone()
        }, Modifier.fillMaxWidth()) { Text(tr("Continue")) }
    }
}
