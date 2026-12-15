package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Gym → Nutrition & diet (same as the iPhone): what I ate today by meal, calories and protein against my goals, water.
 *  Like on the iPhone it is a private diary: kept on this phone only (and in its backup), never sent to anyone. */
object Nutrition {
    /** Meal ids are the iPhone's, so a diary can move between the two later. */
    val meals = listOf("earlyMorning" to "Early Morning", "breakfast" to "Breakfast", "preWorkout" to "Pre-Workout", "postWorkout" to "Post-Workout",
        "lunch" to "Lunch", "snacks" to "Snacks", "dinner" to "Dinner", "drinks" to "Drinks & Beverages", "other" to "Other")
    fun mealTitle(id: String) = meals.firstOrNull { it.first == id }?.second ?: "Other"

    /** The meal a food logged now belongs to (same hours as the iPhone). */
    fun suggested(ms: Long = System.currentTimeMillis()): String = when (Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.HOUR_OF_DAY)) {
        in 4..6 -> "earlyMorning"; in 7..10 -> "breakfast"; in 11..14 -> "lunch"; in 15..18 -> "snacks"; in 19..23 -> "dinner"; else -> "other"
    }

    fun dayStart(ms: Long): Long = Calendar.getInstance().apply { timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private fun dayKey(ms: Long) = (dayStart(ms) / 1000).toString()

    private fun arr(store: Store, key: String): JSONArray = runCatching { JSONArray(store.pref(key, "[]")) }.getOrDefault(JSONArray())
    fun foods(store: Store): List<JSONObject> = arr(store, "nutri.foods").let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }
    fun myFoods(store: Store): List<FoodPreset> = arr(store, "nutri.myFoods").let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }
        .map { FoodPreset(it.optString("name"), it.optString("serving"), it.optDouble("kcal", 0.0), it.optDouble("p", 0.0), it.optDouble("c", 0.0), it.optDouble("f", 0.0), "My Foods") }

    private fun saveFoods(store: Store, list: List<JSONObject>) {
        // A diary of about 13 months; older days are dropped so the phone's store stays small.
        val cut = System.currentTimeMillis() - 400L * 86_400_000L
        store.setPref("nutri.foods", JSONArray(list.filter { it.optLong("date") >= cut }).toString())
    }

    fun log(store: Store, f: FoodPreset, meal: String, servings: Double, at: Long) {
        val e = JSONObject().put("id", java.util.UUID.randomUUID().toString()).put("name", f.name).put("meal", meal).put("kcal", f.kcal * servings).put("p", f.p * servings)
            .put("c", f.c * servings).put("f", f.f * servings).put("qty", (if (servings == 1.0) "" else trim(servings) + " × ") + f.serving).put("date", at)
        saveFoods(store, foods(store) + e)
    }
    fun update(store: Store, e: JSONObject) = saveFoods(store, foods(store).map { if (it.optString("id") == e.optString("id")) e else it })
    fun delete(store: Store, id: String) = saveFoods(store, foods(store).filter { it.optString("id") != id })

    fun addMyFood(store: Store, f: FoodPreset) {
        val list = arr(store, "nutri.myFoods")
        list.put(JSONObject().put("name", f.name).put("serving", f.serving).put("kcal", f.kcal).put("p", f.p).put("c", f.c).put("f", f.f))
        store.setPref("nutri.myFoods", list.toString())
    }

    fun waterMl(store: Store, day: Long): Double = runCatching { JSONObject(store.pref("nutri.water", "{}")).optDouble(dayKey(day), 0.0) }.getOrDefault(0.0)
    fun addWater(store: Store, day: Long, ml: Double) {
        val o = runCatching { JSONObject(store.pref("nutri.water", "{}")) }.getOrDefault(JSONObject())
        o.put(dayKey(day), maxOf(0.0, o.optDouble(dayKey(day), 0.0) + ml))
        store.setPref("nutri.water", o.toString())
    }

    fun goal(store: Store, k: String): Double = store.pref("nutri.goal.$k", "").toDoubleOrNull() ?: when (k) { "kcal" -> 2200.0; "protein" -> 120.0; else -> 3.0 }
    fun trim(v: Double) = if (v == Math.rint(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutritionScreen(app: AppState, onBack: () -> Unit) {
    val store = app.store
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }       // bumps after every change to the diary
    var day by remember { mutableStateOf(Nutrition.dayStart(System.currentTimeMillis())) }
    val isToday = day == Nutrition.dayStart(System.currentTimeMillis())
    val all = remember(version) { Nutrition.foods(store) }
    val dayFoods = all.filter { it.optLong("date") >= day && it.optLong("date") < day + 86_400_000L }.sortedBy { it.optLong("date") }
    val waterL = remember(version, day) { Nutrition.waterMl(store, day) } / 1000
    val kcalGoal = remember(version) { Nutrition.goal(store, "kcal") }; val proteinGoal = remember(version) { Nutrition.goal(store, "protein") }; val waterGoal = remember(version) { Nutrition.goal(store, "water") }
    var addMeal by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var goals by remember { mutableStateOf(false) }
    val kcal = dayFoods.sumOf { it.optDouble("kcal", 0.0) }
    val p = dayFoods.sumOf { it.optDouble("p", 0.0) }; val c = dayFoods.sumOf { it.optDouble("c", 0.0) }; val f = dayFoods.sumOf { it.optDouble("f", 0.0) }
    val macro = maxOf(p * 4 + c * 4 + f * 9, 1.0)

    fun shareText(): String {
        val sb = StringBuilder(tr("Nutrition") + " · " + dateText(day) + "\n" + "${kcal.toInt()} / ${kcalGoal.toInt()} kcal · " + tr("Protein") + " ${p.toInt()} / ${proteinGoal.toInt()} g · " + tr("Water") + " " + String.format("%.1f", waterL) + " L\n")
        Nutrition.meals.forEach { (id, title) ->
            val items = dayFoods.filter { it.optString("meal") == id }
            if (items.isNotEmpty()) { sb.append("\n" + tr(title) + "\n"); items.forEach { sb.append("• ${it.optString("name")} — ${it.optDouble("kcal", 0.0).toInt()} kcal\n") } }
        }
        return sb.toString()
    }

    Scaffold(topBar = { TopAppBar(title = { Text(tr("Nutrition & Diet")) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        actions = {
            IconButton({ goals = true }) { Icon(Icons.Default.Tune, tr("My goals")) }
            IconButton({ ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, shareText()), null)) }) { Icon(Icons.Default.Share, tr("Share")) }
        }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { addMeal = if (isToday) Nutrition.suggested() else "other" }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(tr("Log Food")) }) }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ day -= 86_400_000L }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tr("Previous day")) }
                    Text(if (isToday) tr("Today") else dateText(day), Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton({ day = Nutrition.dayStart(day + 26 * 3_600_000L) }, enabled = !isToday) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr("Next day")) }
                }
            }
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row { Text(tr("Nutrition Breakdown"), Modifier.weight(1f), fontWeight = FontWeight.Bold); Text("${kcal.toInt()} / ${kcalGoal.toInt()} kcal", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        LinearProgressIndicator(progress = { (kcal / maxOf(kcalGoal, 1.0)).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                        Text("${(kcal / maxOf(kcalGoal, 1.0) * 100).toInt()}% " + tr("of goal"), style = MaterialTheme.typography.bodySmall)
                        // Where the calories came from, as one bar.
                        if (kcal > 0) Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(12.dp).clip(RoundedCornerShape(6.dp))) {
                            listOf(p * 4 / macro to Color(0xFF26C6DA), c * 4 / macro to Color(0xFFFFCA28), f * 9 / macro to Color(0xFFEC407A)).forEach { (share, col) ->
                                if (share > 0.001) Box(Modifier.weight(share.toFloat()).fillMaxHeight().background(col))
                            }
                        }
                        Row(Modifier.padding(top = 8.dp)) {
                            listOf(Triple("Protein", p * 4 / macro, Color(0xFF26C6DA)), Triple("Carbs", c * 4 / macro, Color(0xFFFFCA28)), Triple("Fats", f * 9 / macro, Color(0xFFEC407A))).forEach { (name, share, col) ->
                                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(col)); Spacer(Modifier.width(6.dp))
                                    Text(tr(name) + " " + (if (kcal > 0) "${(share * 100).toInt()}%" else "–"), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Text(tr("Protein") + " ${p.toInt()} / ${proteinGoal.toInt()} g", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row { Text(tr("Hydration"), Modifier.weight(1f), fontWeight = FontWeight.Bold); Text(String.format("%.1f / %.1f L", waterL, waterGoal), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        LinearProgressIndicator(progress = { (waterL / maxOf(waterGoal, 0.1)).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Color(0xFF42A5F5))
                        Row {
                            listOf(150.0, 250.0, 500.0).forEach { ml -> OutlinedButton({ Nutrition.addWater(store, day, ml); version++ }, Modifier.padding(end = 6.dp), contentPadding = PaddingValues(horizontal = 10.dp)) { Text("+${ml.toInt()} ml") } }
                            if (waterL > 0) TextButton({ Nutrition.addWater(store, day, -250.0); version++ }) { Text("−250") }
                        }
                    }
                }
            }
            // Meals that have food, and the usual ones, each with its own "+".
            val shown = Nutrition.meals.filter { (id, _) -> id in listOf("breakfast", "lunch", "snacks", "dinner") || dayFoods.any { it.optString("meal") == id } }
            items(shown, key = { "m" + it.first }) { (id, title) ->
                val list = dayFoods.filter { it.optString("meal") == id }
                Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Row(Modifier.fillMaxWidth().clickable { addMeal = id }, verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(title), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Text("${list.sumOf { it.optDouble("kcal", 0.0) }.toInt()} kcal", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Icon(Icons.Default.Add, tr("Log Food"), Modifier.padding(start = 8.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        list.forEach { e ->
                            Row(Modifier.fillMaxWidth().clickable { editing = e }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(e.optString("name"))
                                    Text(time(e.optLong("date")) + " · P ${e.optDouble("p", 0.0).toInt()}g · C ${e.optDouble("c", 0.0).toInt()}g · F ${e.optDouble("f", 0.0).toInt()}g" + e.optString("qty").let { if (it.isEmpty()) "" else " · $it" },
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("${e.optDouble("kcal", 0.0).toInt()}", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            item { Text(tr("Your food diary stays on this phone (and in its backup). It is not sent to your trainer or anyone else."), Modifier.padding(horizontal = 18.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    addMeal?.let { m -> AddFoodDialog(app, m, day, isToday, all, { version++ }) { addMeal = null } }
    editing?.let { e -> EditFoodDialog(app, e, { version++ }) { editing = null } }
    if (goals) {
        var k by remember { mutableStateOf(Nutrition.trim(kcalGoal)) }; var pr by remember { mutableStateOf(Nutrition.trim(proteinGoal)) }; var w by remember { mutableStateOf(Nutrition.trim(waterGoal)) }
        val num = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        AlertDialog(onDismissRequest = { goals = false }, title = { Text(tr("My goals")) },
            text = {
                Column {
                    OutlinedTextField(k, { k = it }, label = { Text(tr("Calories a day (kcal)")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(pr, { pr = it }, label = { Text(tr("Protein a day (g)")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(w, { w = it }, label = { Text(tr("Water a day (litres)")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton({
                listOf("kcal" to k, "protein" to pr, "water" to w).forEach { (key, v) -> v.replace(",", ".").toDoubleOrNull()?.takeIf { it > 0 }?.let { store.setPref("nutri.goal.$key", it.toString()) } }
                version++; goals = false
            }) { Text(tr("Save")) } },
            dismissButton = { TextButton({ goals = false }) { Text(tr("Cancel")) } })
    }
}

/** Pick a food from the list (or my own foods, or what I ate lately) and log it; or type a food of my own. */
@Composable
private fun AddFoodDialog(app: AppState, meal0: String, day: Long, isToday: Boolean, history: List<JSONObject>, changed: () -> Unit, onDone: () -> Unit) {
    val store = app.store
    var meal by remember { mutableStateOf(meal0) }
    var search by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("All") }
    var servings by remember { mutableDoubleStateOf(1.0) }
    var custom by remember { mutableStateOf(false) }
    var mine by remember { mutableStateOf(Nutrition.myFoods(store)) }
    val allFoods = mine + FoodLibrary.items
    val recent = remember(history, mine) {
        val seen = mutableSetOf<String>()
        history.sortedByDescending { it.optLong("date") }.take(80).mapNotNull { e ->
            val n = e.optString("name"); if (!seen.add(n.lowercase())) return@mapNotNull null
            allFoods.firstOrNull { it.name.equals(n, true) } ?: FoodPreset(n, e.optString("qty").ifEmpty { "1 serving" }, e.optDouble("kcal", 0.0), e.optDouble("p", 0.0), e.optDouble("c", 0.0), e.optDouble("f", 0.0), "Recent")
        }.take(15)
    }
    val base = when (category) { "All" -> allFoods; "Recent" -> recent; else -> allFoods.filter { it.category == category } }
    val shown = (if (search.isBlank()) base else base.filter { it.name.contains(search.trim(), true) }).take(80)
    // A food logged on another day gets that day with the time it is now.
    val at = if (isToday) System.currentTimeMillis() else day + (System.currentTimeMillis() - Nutrition.dayStart(System.currentTimeMillis()))
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Log Food")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Nutrition.meals.forEach { (id, title) -> FilterChip(meal == id, { meal = id }, { Text(tr(title)) }, Modifier.padding(end = 6.dp)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Servings") + ": " + Nutrition.trim(servings), Modifier.weight(1f))
                    OutlinedButton({ servings = maxOf(0.25, servings - 0.25) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(40.dp)) { Text("−") }
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton({ servings = minOf(10.0, servings + 0.25) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(40.dp)) { Text("+") }
                }
                OutlinedTextField(search, { search = it }, label = { Text(tr("Search food")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    (listOf("All", "Recent", "My Foods") + FoodLibrary.categories).forEach { ch -> FilterChip(category == ch, { category = ch }, { Text(tr(ch)) }, Modifier.padding(end = 6.dp)) }
                }
                TextButton({ custom = true }) { Text("+ " + tr("A food that is not in the list")) }
                if (shown.isEmpty()) Text(tr("Nothing found. Add it as your own food."), style = MaterialTheme.typography.bodySmall)
                shown.forEach { f ->
                    Row(Modifier.fillMaxWidth().clickable { Nutrition.log(store, f, meal, servings, at); changed(); onDone() }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name)
                            Text(f.serving + " · P ${Nutrition.trim(f.p)} · C ${Nutrition.trim(f.c)} · F ${Nutrition.trim(f.f)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("${(f.kcal * servings).toInt()} kcal", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = { TextButton(onDone) { Text(tr("Close")) } })
    if (custom) {
        var name by remember { mutableStateOf(search.trim()) }; var serving by remember { mutableStateOf("1 serving") }
        var k by remember { mutableStateOf("") }; var p by remember { mutableStateOf("") }; var c by remember { mutableStateOf("") }; var f by remember { mutableStateOf("") }
        var keep by remember { mutableStateOf(true) }
        val num = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        fun n(s: String) = s.replace(",", ".").trim().toDoubleOrNull() ?: 0.0
        AlertDialog(onDismissRequest = { custom = false }, title = { Text(tr("My own food")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(name, { name = it }, label = { Text(tr("Food name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(serving, { serving = it }, label = { Text(tr("Serving (e.g. 1 bowl, 100 g)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(k, { k = it }, label = { Text(tr("Calories (kcal)")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.fillMaxWidth())
                    Row {
                        OutlinedTextField(p, { p = it }, label = { Text(tr("Protein g")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        OutlinedTextField(c, { c = it }, label = { Text(tr("Carbs g")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        OutlinedTextField(f, { f = it }, label = { Text(tr("Fat g")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(keep, { keep = it }); Text(tr("Keep it in My Foods for next time")) }
                }
            },
            confirmButton = { TextButton({
                val food = FoodPreset(name.trim(), serving.trim().ifEmpty { "1 serving" }, n(k), n(p), n(c), n(f), "My Foods")
                if (keep && mine.none { it.name.equals(food.name, true) }) { Nutrition.addMyFood(store, food); mine = Nutrition.myFoods(store) }
                Nutrition.log(store, food, meal, servings, at); changed(); custom = false; onDone()
            }, enabled = name.isNotBlank()) { Text(tr("Log it")) } },
            dismissButton = { TextButton({ custom = false }) { Text(tr("Cancel")) } })
    }
}

@Composable
private fun EditFoodDialog(app: AppState, e: JSONObject, changed: () -> Unit, onDone: () -> Unit) {
    val store = app.store
    var name by remember { mutableStateOf(e.optString("name")) }
    var meal by remember { mutableStateOf(e.optString("meal")) }
    var k by remember { mutableStateOf(Nutrition.trim(e.optDouble("kcal", 0.0))) }; var p by remember { mutableStateOf(Nutrition.trim(e.optDouble("p", 0.0))) }
    var c by remember { mutableStateOf(Nutrition.trim(e.optDouble("c", 0.0))) }; var f by remember { mutableStateOf(Nutrition.trim(e.optDouble("f", 0.0))) }
    val num = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    fun n(s: String) = s.replace(",", ".").trim().toDoubleOrNull() ?: 0.0
    AlertDialog(onDismissRequest = onDone, title = { Text(tr("Edit food")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text(tr("Food name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Nutrition.meals.forEach { (id, title) -> FilterChip(meal == id, { meal = id }, { Text(tr(title)) }, Modifier.padding(end = 6.dp)) }
                }
                OutlinedTextField(k, { k = it }, label = { Text(tr("Calories (kcal)")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.fillMaxWidth())
                Row {
                    OutlinedTextField(p, { p = it }, label = { Text(tr("Protein g")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    OutlinedTextField(c, { c = it }, label = { Text(tr("Carbs g")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    OutlinedTextField(f, { f = it }, label = { Text(tr("Fat g")) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = { TextButton({
            Nutrition.update(store, JSONObject(e.toString()).put("name", name.trim()).put("meal", meal).put("kcal", n(k)).put("p", n(p)).put("c", n(c)).put("f", n(f)))
            changed(); onDone()
        }, enabled = name.isNotBlank()) { Text(tr("Save")) } },
        dismissButton = { Row {
            TextButton({ Nutrition.delete(store, e.optString("id")); changed(); onDone() }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) }
            TextButton(onDone) { Text(tr("Cancel")) }
        } })
}
