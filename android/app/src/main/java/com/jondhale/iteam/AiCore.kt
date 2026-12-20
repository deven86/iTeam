package com.jondhale.iteam

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * AI in iTeam on Android and the PC (20 Dec 2026), the same design as the iPhone's AI.swift — no server, no cost to iTeam:
 *  • the phone's own on-device AI where it has one (Google's Gemini Nano through ML Kit: Samsung Galaxy S25/S26, Pixel…),
 *    free and private, set up by Android at start-up through [AiDevice];
 *  • or the user's own OpenAI (ChatGPT), Anthropic (Claude) or Google Gemini account: the key is kept only in this
 *    device's encrypted store and sent only to that company.
 * Bixby gives other apps no AI to call, so "the phone's AI" on Samsung phones is the on-device Gemini Nano.
 * Every use is switched on by the user in Settings → AI.
 */
enum class AiProvider(val id: String, val title: String, val short: String, val keyHint: String) {
    DEVICE("device", "This phone's AI (free, on-device)", "Phone AI", ""),
    OPENAI("openai", "OpenAI (ChatGPT)", "ChatGPT", "sk-…  (platform.openai.com → API keys)"),
    ANTHROPIC("anthropic", "Anthropic (Claude)", "Claude", "sk-ant-…  (console.anthropic.com → API keys)"),
    GEMINI("gemini", "Google Gemini", "Gemini", "AIza…  (aistudio.google.com → Get API key)");
    val needsKey get() = this != DEVICE
    companion object { fun of(id: String) = entries.firstOrNull { it.id == id } }
}

/** Where AI may be used; the same switches as the iPhone (each can be turned off in Settings → AI). */
enum class AiFeature(val id: String, val title: String) {
    MY_DAY("myDay", "My Day brief"),
    CHAT_SUMMARY("chatSummary", "Chat summaries (“What did I miss?”)"),
    LAW("law", "Questions about a court matter"),
    ASK("advisor", "Ask iTeam about my work"),
    GROUP("groupReports", "Group reports I post from this device"),
    SCAN("scan", "✨ Scan & fill (camera, photo, PDF → form)");
}

/** The phone's own AI, plugged in by Android (ML Kit GenAI). Not available on the PC. */
object AiDevice {
    /** "available", "downloadable", "downloading" or "unavailable" (with a reason). */
    @Volatile var status: () -> String = { "unavailable" }
    @Volatile var download: () -> Unit = {}
    @Volatile var complete: (String) -> String = { throw Exception("This device has no built-in AI. Add your own AI account instead.") }
}

object AiSettings {
    fun enabled(store: Store) = store.prefBool("ai.enabled", false)
    fun setEnabled(store: Store, on: Boolean) = store.setPref("ai.enabled", on)
    fun provider(store: Store) = AiProvider.of(store.pref("ai.provider")) ?: if (AiDevice.status() == "unavailable") AiProvider.GEMINI else AiProvider.DEVICE
    fun setProvider(store: Store, p: AiProvider) = store.setPref("ai.provider", p.id)
    fun model(store: Store, p: AiProvider = provider(store)) = store.pref("ai.model.${p.id}")
    fun setModel(store: Store, p: AiProvider, m: String) = store.setPref("ai.model.${p.id}", m)
    fun key(store: Store, p: AiProvider) = store.secret("ai.key.${p.id}").orEmpty()
    fun setKey(store: Store, p: AiProvider, k: String) = store.setSecret("ai.key.${p.id}", k.trim().ifEmpty { null })
    fun featureOn(store: Store, f: AiFeature) = store.prefBool("ai.f.${f.id}", true)
    fun setFeature(store: Store, f: AiFeature, on: Boolean) = store.setPref("ai.f.${f.id}", on)
    fun ready(store: Store): Boolean {
        val p = provider(store)
        return if (p == AiProvider.DEVICE) AiDevice.status() == "available" else key(store, p).isNotEmpty() && model(store, p).isNotEmpty()
    }
    fun allows(store: Store, f: AiFeature) = enabled(store) && featureOn(store, f) && ready(store)
    fun statusText(store: Store): String {
        if (!enabled(store)) return "Off"
        val p = provider(store)
        if (p == AiProvider.DEVICE) return when (val s = AiDevice.status()) {
            "available" -> "This phone's AI"; "downloadable" -> "This phone's AI — download it first"; "downloading" -> "This phone's AI is downloading…"; "checking" -> "Checking this phone's AI…"
            else -> "This phone has no built-in AI" + if (s.startsWith("unavailable:")) " (" + s.removePrefix("unavailable:") + ")" else ""
        }
        if (key(store, p).isEmpty()) return "Add your ${p.short} key"
        if (model(store, p).isEmpty()) return "Pick a model"
        return "${p.short} · ${model(store, p)}"
    }
}

object Ai {
    const val houseRules = "You are the assistant inside iTeam, a private chat and work app. Be brief, practical and friendly. " +
        "Use short bullet points. Use the people's names as given. Never invent tasks, numbers or facts that are not in the data. " +
        "Dates and times are local to the user. If something needs a decision, say so plainly. Answer in the language the user writes in."

    /** One answer from the chosen AI. Blocking: call it off the screen thread. */
    fun complete(store: Store, prompt: String, instructions: String = ""): String {
        val p = AiSettings.provider(store)
        val system = houseRules + if (instructions.isEmpty()) "" else "\n\n$instructions"
        if (p == AiProvider.DEVICE) {
            if (AiDevice.status() != "available") throw Exception(AiSettings.statusText(store) + ". Open Settings → AI.")
            // The on-device model has a small window (about 4,000 tokens with the answer): keep the newest part of long inputs.
            val trimmed = if (prompt.length > 7000) prompt.takeLast(7000) else prompt
            return AiDevice.complete("$system\n\n$trimmed").trim().ifEmpty { throw Exception("The AI returned nothing. Try again.") }
        }
        val key = AiSettings.key(store, p); val model = AiSettings.model(store, p)
        if (key.isEmpty() || model.isEmpty()) throw Exception("AI isn't set up. Open Settings → AI.")
        return remote(p, key, model, system, prompt)
    }

    private fun post(url: String, headers: Map<String, String>, body: JSONObject): JSONObject {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 20_000; readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json"); headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = runCatching { (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().readText() }.getOrDefault("")
            val o = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
            if (code !in 200..299) throw Exception("The AI service answered $code: " + (o.optJSONObject("error")?.optString("message") ?: text.take(200)))
            return o
        } finally { c.disconnect() }
    }

    /** A picture and a question, for ChatGPT, Claude or Gemini (all three read pictures). Blocking. Used by Scan & fill on the PC. */
    fun vision(store: Store, prompt: String, instructions: String, jpeg: ByteArray): String {
        val p = AiSettings.provider(store)
        if (p == AiProvider.DEVICE) throw Exception("Reading pictures needs ChatGPT, Claude or Gemini (Settings → AI).")
        val key = AiSettings.key(store, p); val model = AiSettings.model(store, p)
        if (key.isEmpty() || model.isEmpty()) throw Exception("AI isn't set up. Open Settings → AI.")
        val system = houseRules + "\n\n" + instructions
        val b64 = java.util.Base64.getEncoder().encodeToString(jpeg)
        val text = when (p) {
            AiProvider.OPENAI -> post("https://api.openai.com/v1/chat/completions", mapOf("Authorization" to "Bearer $key"),
                JSONObject().put("model", model).put("messages", JSONArray().put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", JSONArray().put(JSONObject().put("type", "text").put("text", prompt))
                        .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")))))))
                .optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
            AiProvider.ANTHROPIC -> post("https://api.anthropic.com/v1/messages", mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"),
                JSONObject().put("model", model).put("max_tokens", 2000).put("system", system).put("messages", JSONArray().put(JSONObject().put("role", "user").put("content",
                    JSONArray().put(JSONObject().put("type", "image").put("source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", b64)))
                        .put(JSONObject().put("type", "text").put("text", prompt))))))
                .optJSONArray("content")?.let { a -> (0 until a.length()).joinToString("") { a.optJSONObject(it)?.optString("text").orEmpty() } }.orEmpty()
            AiProvider.GEMINI -> {
                val name = if (model.startsWith("models/")) model else "models/$model"
                post("https://generativelanguage.googleapis.com/v1beta/$name:generateContent", mapOf("x-goog-api-key" to key),
                    JSONObject().put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                        .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray()
                            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64))).put(JSONObject().put("text", prompt))))))
                    .optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                    ?.let { a -> (0 until a.length()).joinToString("") { a.optJSONObject(it)?.optString("text").orEmpty() } }.orEmpty()
            }
            AiProvider.DEVICE -> ""
        }
        return text.trim().ifEmpty { throw Exception("The AI returned nothing. Try again.") }
    }

    private fun remote(p: AiProvider, key: String, model: String, system: String, prompt: String): String {
        val text = when (p) {
            AiProvider.OPENAI -> post("https://api.openai.com/v1/chat/completions", mapOf("Authorization" to "Bearer $key"),
                JSONObject().put("model", model).put("messages", JSONArray().put(JSONObject().put("role", "system").put("content", system)).put(JSONObject().put("role", "user").put("content", prompt))))
                .optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
            AiProvider.ANTHROPIC -> post("https://api.anthropic.com/v1/messages", mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"),
                JSONObject().put("model", model).put("max_tokens", 1500).put("system", system).put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt))))
                .optJSONArray("content")?.let { a -> (0 until a.length()).joinToString("") { a.optJSONObject(it)?.optString("text").orEmpty() } }.orEmpty()
            AiProvider.GEMINI -> {
                val name = if (model.startsWith("models/")) model else "models/$model"
                post("https://generativelanguage.googleapis.com/v1beta/$name:generateContent", mapOf("x-goog-api-key" to key),
                    JSONObject().put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                        .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt))))))
                    .optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                    ?.let { a -> (0 until a.length()).joinToString("") { a.optJSONObject(it)?.optString("text").orEmpty() } }.orEmpty()
            }
            AiProvider.DEVICE -> ""
        }
        return text.trim().ifEmpty { throw Exception("The AI returned nothing. Try again.") }
    }

    /** The models this key can use, straight from the company (same filters as the iPhone). */
    fun models(p: AiProvider, key: String): List<String> {
        if (p == AiProvider.DEVICE) return listOf("on-device")
        val (url, headers) = when (p) {
            AiProvider.OPENAI -> "https://api.openai.com/v1/models" to mapOf("Authorization" to "Bearer $key")
            AiProvider.ANTHROPIC -> "https://api.anthropic.com/v1/models?limit=100" to mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")
            else -> "https://generativelanguage.googleapis.com/v1beta/models?pageSize=200" to mapOf("x-goog-api-key" to key)
        }
        val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 30_000; headers.forEach { (k, v) -> setRequestProperty(k, v) } }
        try {
            val code = c.responseCode
            val o = runCatching { JSONObject((if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()) }.getOrDefault(JSONObject())
            if (code !in 200..299) throw Exception(o.optJSONObject("error")?.optString("message")?.ifEmpty { null } ?: "Check the key.")
            return when (p) {
                AiProvider.OPENAI -> {
                    val skip = listOf("embedding", "tts", "whisper", "dall-e", "moderation", "transcribe", "audio", "realtime", "image", "search", "babbage", "davinci")
                    o.optJSONArray("data")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("id") } }.orEmpty().filter { id -> skip.none { id.contains(it) } }.sortedDescending()
                }
                AiProvider.ANTHROPIC -> o.optJSONArray("data")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("id") } }.orEmpty()
                else -> o.optJSONArray("models")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
                    .filter { m -> m.optJSONArray("supportedGenerationMethods")?.let { s -> (0 until s.length()).any { s.optString(it) == "generateContent" } } == true }
                    .map { it.optString("name").removePrefix("models/") }
            }
        } finally { c.disconnect() }
    }

    // ---- What the features send (only what the feature needs, never keys or other chats) -----------------------

    /** "What did I miss?": the chat's newest messages (up to 120), with names and times. */
    fun chatSummary(store: Store, convID: String): String {
        val msgs = store.messages(convID).filter { !it.deleted && (it.text.isNotBlank() || it.atts.isNotEmpty()) }.takeLast(120)
        if (msgs.isEmpty()) return "There are no messages to summarise yet."
        val fmt = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault())
        val lines = msgs.joinToString("\n") { m ->
            val who = if (m.system) "iTeam" else if (m.from == store.me) "Me" else store.name(m.from)
            val att = if (m.atts.isEmpty()) "" else " [" + m.atts.joinToString { a -> if (a.kind == "audio") "voice note" else a.kind } + "]"
            "${fmt.format(java.util.Date(m.at))} $who: ${m.text.take(400)}$att"
        }
        return complete(store, "Chat “${store.conv(convID)?.title ?: ""}”:\n$lines",
            "Summarise what happened in this chat for someone who missed it: decisions, requests to me, dates and numbers, what is still open. At most 8 bullets.")
    }

    /** My Day: tasks due and overdue, my open tasks, today's and this week's hearings. */
    fun myDay(store: Store): String {
        val me = store.me; val now = System.currentTimeMillis(); val day = 86_400_000L
        val fmt = java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault())
        val tasks = store.taskList().filter { it.status != "done" && (me in it.assignees || it.p.optString("createdBy") == me) }
            .sortedBy { it.due ?: Long.MAX_VALUE }.take(60)
        val t = tasks.joinToString("\n") { k -> "- ${k.title}" + (k.due?.let { d -> " · due ${fmt.format(java.util.Date(d))}" + if (d < now) " (OVERDUE)" else "" } ?: "") }
        val hearings = store.bizList("legal").filter { !it.deleted && it.kind == "hearing" && (it.date ?: 0L) in (now - day)..(now + 7 * day) }
            .sortedBy { it.date ?: 0L }.take(40)
        val h = hearings.joinToString("\n") { r -> "- ${fmt.format(java.util.Date(r.date ?: 0L))}: ${r.title}" + (store.bizList("legal").firstOrNull { it.id == r.parentID }?.let { " — ${it.title}" } ?: "") }
        return complete(store, "Today is ${fmt.format(java.util.Date(now))}.\nMy open tasks:\n${t.ifEmpty { "none" }}\n\nHearings in the next 7 days:\n${h.ifEmpty { "none" }}",
            "Give me a short morning brief: what is overdue, what is due today, which hearings are coming, and the 3 most important things to do first.")
    }

    /** A question about one court matter, with its hearings, deadlines, fees and orders. */
    fun matterQuestion(store: Store, matterID: String, question: String): String {
        val all = store.bizList("legal").filter { !it.deleted }
        val m = all.firstOrNull { it.id == matterID } ?: throw Exception("Matter not found")
        val fmt = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault())
        val kids = all.filter { it.parentID == matterID }.sortedBy { it.date ?: it.created }
        val facts = buildString {
            appendLine("Matter: ${m.title}${if (m.s("subtitle").isNotEmpty()) " — " + m.s("subtitle") else ""}. Status: ${m.status}.")
            m.p.optJSONObject("extra")?.let { ex -> ex.keys().forEach { k -> ex.optString(k).takeIf { it.isNotBlank() }?.let { v -> appendLine("$k: $v") } } }
            if (m.s("notes").isNotBlank()) appendLine("Notes: ${m.s("notes").take(1500)}")
            kids.take(150).forEach { r -> appendLine("- ${r.kind}" + (r.date?.let { " ${fmt.format(java.util.Date(it))}" } ?: "") + ": ${r.title}" +
                (if (r.amount != 0.0) " · ${money(r.amount)}" else "") + (if (r.status.isNotEmpty()) " · ${r.status}" else "") + (if (r.s("notes").isNotBlank()) " · ${r.s("notes").take(300)}" else "")) }
        }
        return complete(store, "$facts\nQuestion: $question", "Answer only from this matter's records. If the records don't say, say so.")
    }
}
