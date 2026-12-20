package com.jondhale.iteam

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Settings → AI on Android (20 Dec 2026), same choices as the iPhone: the phone's own AI (Gemini Nano on supported
// Samsung Galaxy and Pixel phones, free and on-device) or the user's own ChatGPT, Claude or Gemini account.

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiSettingsScreen(app: AppState, onBack: () -> Unit) {
    val store = app.store
    var on by remember { mutableStateOf(AiSettings.enabled(store)) }
    var provider by remember { mutableStateOf(AiSettings.provider(store)) }
    var key by remember(provider) { mutableStateOf(AiSettings.key(store, provider)) }
    var model by remember(provider) { mutableStateOf(AiSettings.model(store, provider)) }
    var models by remember(provider) { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var deviceStatus by remember { mutableStateOf(AiDevice.status()) }
    var tick by remember { mutableIntStateOf(0) }
    var ask by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<Pair<String, () -> String>?>(null) }
    LaunchedEffect(tick) { kotlinx.coroutines.delay(1500); deviceStatus = AiDevice.status(); if (deviceStatus == "downloading" || deviceStatus == "checking") tick++ }
    answer?.let { (t, run) -> AiAnswerDialog(t, run) { answer = null } }
    Scaffold(topBar = { PremiumTopBar(tr("AI"), onBack) }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState())) {
            Row { Text(tr("Use AI in iTeam"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold); Switch(on, { on = it; AiSettings.setEnabled(store, it) }) }
            Text(tr("Nothing is sent anywhere until you switch this on. Your key stays only on this phone, locked."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Text(tr("Which AI"), fontWeight = FontWeight.SemiBold)
            FlowRow {
                AiProvider.entries.forEach { p ->
                    FilterChip(provider == p, { provider = p; AiSettings.setProvider(store, p) }, { Text(p.title) }, Modifier.padding(end = 6.dp))
                }
            }
            if (provider == AiProvider.DEVICE) {
                Text(when {
                    deviceStatus == "available" -> tr("Ready: this phone's built-in AI (Gemini Nano). Free and private — nothing leaves the phone.")
                    deviceStatus == "downloadable" -> tr("This phone can run Gemini Nano. Download it once (Wi-Fi recommended).")
                    deviceStatus == "downloading" -> tr("Downloading this phone's AI…")
                    deviceStatus == "checking" -> tr("Checking this phone…")
                    else -> tr("This phone has no built-in AI that apps can use (it needs a recent Samsung Galaxy S, Z Fold or Pixel phone). Bixby doesn't offer its AI to other apps. Use your own AI account below instead.")
                }, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                if (deviceStatus == "downloadable") Button({ AiDevice.download(); deviceStatus = "downloading"; tick++ }) { Text(tr("Download the phone's AI")) }
                Text(tr("The phone's AI is small: long chats are cut to their newest part, and answers in Indian languages may be weaker than with ChatGPT, Claude or Gemini."),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            } else {
                OutlinedTextField(key, { key = it }, label = { Text(tr("Your ${provider.short} key")) }, placeholder = { Text(provider.keyHint) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                Row {
                    TextButton({
                        val k = key.trim(); AiSettings.setKey(store, provider, k); busy = tr("Checking the key…")
                        val p = provider
                        Thread { val r = runCatching { Ai.models(p, k) }; android.os.Handler(android.os.Looper.getMainLooper()).post { busy = null; r.fold({ models = it; if (model.isEmpty()) it.firstOrNull()?.let { m -> model = m; AiSettings.setModel(store, p, m) } }, { app.toast = it.message ?: "Check the key" }) } }.start()
                    }, enabled = key.isNotBlank()) { Text(tr("Save key & load models")) }
                    if (AiSettings.key(store, provider).isNotEmpty()) TextButton({ AiSettings.setKey(store, provider, ""); key = ""; models = emptyList() }) { Text(tr("Remove key")) }
                }
                if (models.isNotEmpty()) {
                    Text(tr("Model"), fontWeight = FontWeight.SemiBold)
                    FlowRow { models.take(24).forEach { m -> FilterChip(model == m, { model = m; AiSettings.setModel(store, provider, m) }, { Text(m) }, Modifier.padding(end = 6.dp)) } }
                } else if (model.isNotEmpty()) Text(tr("Model") + ": $model", fontSize = 13.sp)
                Text(tr("You pay that company for what you use; iTeam charges nothing and never sees the key."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            busy?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.height(12.dp))
            Text(tr("Where AI may help"), fontWeight = FontWeight.SemiBold)
            AiFeature.entries.forEach { f ->
                var fOn by remember(f) { mutableStateOf(AiSettings.featureOn(store, f)) }
                Row { Text(tr(f.title), Modifier.weight(1f).padding(top = 12.dp)); Switch(fOn, { fOn = it; AiSettings.setFeature(store, f, it) }) }
            }
            Spacer(Modifier.height(12.dp))
            Text(tr("Status") + ": " + AiSettings.statusText(store), fontSize = 13.sp)
            Row(Modifier.padding(top = 8.dp)) {
                Button({ answer = tr("My Day") to { Ai.myDay(store) } }, enabled = on) { Text(tr("☀️ My Day brief")) }
            }
            OutlinedTextField(ask, { ask = it }, label = { Text(tr("Ask iTeam about my work")) }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), minLines = 2)
            TextButton({ val q = ask.trim(); answer = tr("Answer") to { Ai.complete(store, q, "Answer briefly.") } }, enabled = on && ask.isNotBlank()) { Text(tr("Ask")) }
            Spacer(Modifier.height(16.dp))
            AutopilotSection(app)
        }
    }
}

/** Runs an AI request off the screen thread and shows the answer (copyable), or what went wrong. */
@Composable
fun AiAnswerDialog(title: String, run: () -> String, onPost: ((String) -> Unit)? = null, onClose: () -> Unit) {
    var text by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching(run) }
        r.fold({ text = it }, { err = it.message ?: "The AI didn't answer." })
    }
    val clip = LocalClipboardManager.current
    AlertDialog(onDismissRequest = onClose, title = { Text("✨ $title") }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            when {
                err != null -> Text(err!!, color = MaterialTheme.colorScheme.error)
                text == null -> Row { CircularProgressIndicator(Modifier.size(20.dp)); Text("  " + tr("Thinking…")) }
                else -> SelectionContainer { Text(text!!) }
            }
            Text(tr("AI can be wrong — check before acting."), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }, confirmButton = { Row {
            if (text != null && onPost != null) TextButton({ onPost(text!!); onClose() }) { Text(tr("Post to the group")) }
            TextButton(onClose) { Text(tr("Done")) } } },
        dismissButton = { if (text != null) TextButton({ clip.setText(AnnotatedString(text!!)) }) { Text(tr("Copy")) } })
}

/** A question about one court matter, answered only from its records. */
@Composable
fun AskMatterDialog(app: AppState, matterID: String, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var go by remember { mutableStateOf<String?>(null) }
    go?.let { question -> AiAnswerDialog(tr("About this matter"), { Ai.matterQuestion(app.store, matterID, question) }) { go = null; onClose() }; return }
    AlertDialog(onDismissRequest = onClose, title = { Text("✨ " + tr("Ask AI about this matter")) }, text = {
        Column {
            OutlinedTextField(q, { q = it }, label = { Text(tr("Question")) }, placeholder = { Text(tr("Next date? Fees due? What happened last time?")) }, minLines = 2)
            Row(Modifier.padding(top = 6.dp)) {
                listOf("What is the next date and its purpose?", "What fees are due?", "Summarise this matter").forEach { s ->
                    AssistChip({ q = s }, { Text(tr(s), fontSize = 11.sp) }, Modifier.padding(end = 4.dp))
                }
            }
            Text(tr("Only this matter's records are sent, to the AI you chose in Settings → AI."), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({ go = q.trim() }, enabled = q.isNotBlank() && AiSettings.enabled(app.store)) { Text(tr("Ask")) } },
        dismissButton = { TextButton(onClose) { Text(tr("Cancel")) } })
}
