package com.jondhale.iteam.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*

// AI on the PC (20 Dec 2026): the user's own ChatGPT, Claude or Gemini account (shared AiCore.kt, same as the phones).
// A PC has no built-in AI for apps, so there is no "device" choice here. The key stays on this PC, locked.

@Composable
fun AiCard() {
    val store = Engine.store
    var on by remember { mutableStateOf(AiSettings.enabled(store)) }
    var provider by remember { mutableStateOf(AiSettings.provider(store).let { if (it == AiProvider.DEVICE) AiProvider.GEMINI else it }) }
    var key by remember(provider) { mutableStateOf(AiSettings.key(store, provider)) }
    var model by remember(provider) { mutableStateOf(AiSettings.model(store, provider)) }
    var models by remember(provider) { mutableStateOf(listOf<String>()) }
    var note by remember { mutableStateOf("") }
    var brief by remember { mutableStateOf(false) }
    if (brief) AiAnswerSheet("My Day", { Ai.myDay(store) }) { brief = false }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            CardTitle("AI — your own account")
            Text("Use your own ChatGPT, Claude or Gemini account for “What did I miss?”, the My Day brief, group reports, ✨ Scan & fill and Autopilot. The key stays on this PC, locked; iTeam never sees it, and you pay that company for what you use.",
                color = Look.soft, fontSize = 12.sp)
            Choice(listOf(false to "Off", true to "On"), on) { on = it; AiSettings.setEnabled(store, it); if (it && AiSettings.provider(store) == AiProvider.DEVICE) AiSettings.setProvider(store, provider) }
            Spacer(Modifier.height(6.dp))
            Choice(listOf(AiProvider.OPENAI, AiProvider.ANTHROPIC, AiProvider.GEMINI).map { it to it.title }, provider) { provider = it; AiSettings.setProvider(store, it) }
            OutlinedTextField(key, { key = it }, label = { Text("Your ${provider.short} key") }, placeholder = { Text(provider.keyHint) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            ButtonBar {
                Btn("Save key & load models", enabled = key.isNotBlank()) {
                    val p = provider; val k = key.trim(); AiSettings.setKey(store, p, k); AiSettings.setProvider(store, p); note = "Checking the key…"
                    bg { runCatching { Ai.models(p, k) }.fold({ models = it; note = "${it.size} models"; if (model.isEmpty()) it.firstOrNull()?.let { m -> model = m; AiSettings.setModel(store, p, m) } },
                        { note = it.message ?: "Check the key." }) }
                }
                if (AiSettings.key(store, provider).isNotEmpty()) SoftBtn("Remove key") { AiSettings.setKey(store, provider, ""); key = ""; models = emptyList() }
                if (on) SoftBtn("☀️ My Day brief") { brief = true }
            }
            if (models.isNotEmpty()) Column(Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState())) {
                Choice(models.take(30).map { it to it }, model) { model = it; AiSettings.setModel(store, provider, it) }
            }
            Text("Status: " + AiSettings.statusText(store) + if (note.isEmpty()) "" else " · $note", color = Look.ink, fontSize = 12.sp)
        }
    }
}

/** Runs an AI request in the background and shows the answer (selectable), or what went wrong. */
@Composable
fun AiAnswerSheet(title: String, run: () -> String, onPost: ((String) -> Unit)? = null, onClose: () -> Unit) {
    var text by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching(run) }
        r.fold({ text = it }, { err = it.message ?: "The AI didn't answer." })
    }
    Sheet("✨ $title", onClose, 640) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            when {
                err != null -> Text(err!!, color = Look.redText)
                text == null -> Text("Thinking…", color = Look.soft)
                else -> SelectionContainer { Text(text!!, color = Look.ink, fontSize = 14.sp) }
            }
        }
        Text("AI can be wrong — check before acting.", color = Look.soft, fontSize = 11.sp)
        ButtonBar {
            if (text != null) SoftBtn("Copy") { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text!!), null); Toast.show("Copied") }
            if (text != null && onPost != null) SoftBtn("Post to the group") { onPost(text!!); Toast.show("Posted"); onClose() }
            Btn("Done") { onClose() }
        }
    }
}
