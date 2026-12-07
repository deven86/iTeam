package com.jondhale.iteam

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Email drafts written in iTeam and sent through Gmail (the same as iPhone). Gmail on Android takes the address,
 *  subject, message and attachments all at once. */
object EmailDrafts {
    fun dir(ctx: Context) = File(ctx.filesDir, "email_drafts").apply { mkdirs() }
    fun all(s: Store): List<JSONObject> = runCatching { JSONArray(s.pref("email.drafts").ifBlank { "[]" }).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }.getOrDefault(emptyList())
        .sortedByDescending { it.optLong("updated") }
    fun save(s: Store, d: JSONObject) {
        d.put("updated", System.currentTimeMillis())
        val rest = all(s).filter { it.optString("id") != d.optString("id") }
        s.setPref("email.drafts", JSONArray(listOf(d) + rest).toString())
    }
    fun delete(ctx: Context, s: Store, d: JSONObject) {
        d.optJSONArray("files")?.let { a -> (0 until a.length()).forEach { File(dir(ctx), a.getString(it)).delete() } }
        s.setPref("email.drafts", JSONArray(all(s).filter { it.optString("id") != d.optString("id") }).toString())
    }
    fun keep(ctx: Context, f: File): String? = runCatching {
        val name = java.util.UUID.randomUUID().toString().take(6) + "-" + f.name
        f.copyTo(File(dir(ctx), name)); name
    }.getOrNull()
    fun display(n: String) = n.substringAfter('-')

    fun sendGmail(ctx: Context, d: JSONObject) {
        val files = d.optJSONArray("files")?.let { a -> (0 until a.length()).map { File(dir(ctx), a.getString(it)) } }?.filter { it.exists() } ?: emptyList()
        val uris = ArrayList(files.map { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", it) })
        fun list(k: String) = d.optString(k).split(",").map { it.trim() }.filter { it.isNotEmpty() }.toTypedArray()
        val i = Intent(if (uris.size > 1) Intent.ACTION_SEND_MULTIPLE else if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SENDTO).apply {
            if (uris.isEmpty()) data = Uri.parse("mailto:") else type = "message/rfc822"
            putExtra(Intent.EXTRA_EMAIL, list("to")); putExtra(Intent.EXTRA_CC, list("cc"))
            putExtra(Intent.EXTRA_SUBJECT, d.optString("subject")); putExtra(Intent.EXTRA_TEXT, d.optString("body"))
            if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris[0]) else if (uris.size > 1) putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val gmail = Intent(i).setPackage("com.google.android.gm")
        runCatching { ctx.startActivity(gmail) }.recoverCatching { ctx.startActivity(Intent.createChooser(i, tr("Send email")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

@Composable
fun EmailDraftDialog(app: AppState, start: JSONObject, attach: List<File> = emptyList(), onDone: () -> Unit) {
    val ctx = LocalContext.current
    val d = remember { JSONObject(start.toString()).apply {
        if (optString("id").isEmpty()) put("id", java.util.UUID.randomUUID().toString())
        if (!has("files")) put("files", JSONArray())
        attach.forEach { f -> EmailDrafts.keep(ctx, f)?.let { getJSONArray("files").put(it) } }
        if (optString("subject").isEmpty() && attach.isNotEmpty()) put("subject", attach.first().nameWithoutExtension)
    } }
    var to by remember { mutableStateOf(d.optString("to")) }
    var cc by remember { mutableStateOf(d.optString("cc")) }
    var subject by remember { mutableStateOf(d.optString("subject")) }
    var body by remember { mutableStateOf(d.optString("body")) }
    var files by remember { mutableStateOf(d.getJSONArray("files").let { a -> (0 until a.length()).map { a.getString(it) } }) }
    fun current() = d.put("to", to.trim()).put("cc", cc.trim()).put("subject", subject).put("body", body).put("files", JSONArray(files))
    AlertDialog(onDismissRequest = { EmailDrafts.save(app.store, current()); onDone() }, title = { Text(tr("Email")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(to, { to = it }, label = { Text(tr("To (email addresses, separated by commas)")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(cc, { cc = it }, label = { Text("Cc") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(subject, { subject = it }, label = { Text(tr("Subject")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(body, { body = it }, label = { Text(tr("Message")) }, minLines = 5, modifier = Modifier.fillMaxWidth())
            files.forEach { f -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("📎 " + EmailDrafts.display(f), fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton({ files = files - f }) { Text(tr("Remove")) } } }
        }
    }, confirmButton = { TextButton({ val c = current(); c.put("sentVia", "Gmail"); EmailDrafts.save(app.store, c); EmailDrafts.sendGmail(ctx, c); onDone() }) { Text(tr("Send via Gmail")) } },
    dismissButton = { TextButton({ EmailDrafts.save(app.store, current()); app.toast = tr("Saved"); onDone() }) { Text(tr("Save draft")) } })
}

@Composable
fun EmailDraftsScreen(app: AppState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(EmailDrafts.all(app.store)) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    editing?.let { e -> EmailDraftDialog(app, e) { editing = null; list = EmailDrafts.all(app.store) } }
    Scaffold(topBar = { PremiumTopBar(tr("Email drafts"), onBack) },
        floatingActionButton = { FloatingActionButton({ editing = JSONObject() }) { Icon(Icons.Default.Add, tr("New email")) } }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            if (list.isEmpty()) item { Text(tr("No drafts. Write an email here, attach PDFs from any module, and send it through Gmail when it’s ready."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, key = { it.optString("id") }) { d ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { editing = d }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(d.optString("subject").ifBlank { tr("(no subject)") }, fontWeight = FontWeight.Bold)
                        Text(d.optString("to").ifBlank { tr("No recipient yet") }, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row { Text(dateText(d.optLong("updated")) + (d.optJSONArray("files")?.length()?.takeIf { it > 0 }?.let { "  ·  📎 $it" } ?: "") +
                            (if (d.optString("sentVia").isNotEmpty()) "  ·  " + tr("Sent via") + " " + d.optString("sentVia") else ""), fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton({ EmailDrafts.delete(ctx, app.store, d); list = EmailDrafts.all(app.store) }) { Text(tr("Delete")) } }
                    }
                }
            }
        }
    }
}
