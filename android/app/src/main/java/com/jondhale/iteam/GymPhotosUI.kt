package com.jondhale.iteam

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Gym progress photos on Android (20 Dec 2026), the iPhone's Transformation page: front, side and back photos with
 * weight and a note, before / after for each pose. Sent end-to-end encrypted in the member's chat only.
 */
@Composable
fun GymTransformationCard(app: AppState, m: Rec) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val all = remember(app.tick, m.id) { app.store.miscList("gymphoto").filter { it.s("memberID") == m.id && !it.deleted }.sortedByDescending { it.p.optDouble("date", 0.0) } }
    var pose by remember { mutableStateOf("Front") }
    var picked by remember { mutableStateOf<android.net.Uri?>(null) }
    var removing by remember { mutableStateOf<Rec?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) picked = u }
    val shown = all.filter { it.s("pose") == pose }
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📸 " + tr("Transformation") + " · ${all.size}", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                TextButton({ pick.launch("image/*") }) { Text(tr("+ Photo")) }
            }
            Row { listOf("Front", "Side", "Back").forEach { p -> FilterChip(pose == p, { pose = p }, { Text(tr(p) + " · ${all.count { it.s("pose") == p }}") }, Modifier.padding(end = 6.dp)) } }
            if (shown.isEmpty()) Text(tr("No photos for this pose yet. Add one now and another in a few weeks to see the change."), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (shown.size >= 2) {
                val w0 = shown.last().p.optDouble("weight", 0.0); val w1 = shown.first().p.optDouble("weight", 0.0)
                Text(tr("Before / after") + if (w0 > 0 && w1 > 0) " · ${"%+.1f".format(w1 - w0)} kg" else "", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                Row { PhotoTile(app, shown.last(), 150) { removing = it }; Spacer(Modifier.width(8.dp)); PhotoTile(app, shown.first(), 150) { removing = it } }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp)) { shown.take(12).forEach { PhotoTile(app, it, 100) { r -> removing = r }; Spacer(Modifier.width(6.dp)) } }
        }
    }
    picked?.let { u ->
        var weight by remember(u) { mutableStateOf("") }
        var note by remember(u) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { picked = null }, title = { Text(tr(pose) + " — " + m.s("name")) }, text = {
            Column {
                OutlinedTextField(weight, { weight = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text(tr("Weight today (kg, optional)")) }, singleLine = true)
                OutlinedTextField(note, { note = it }, label = { Text(tr("Note (optional)")) })
                Text(tr("Shared only in this person's chat, end-to-end encrypted."), fontSize = 12.sp)
            }
        }, confirmButton = { TextButton({
            val w = weight.toDoubleOrNull() ?: 0.0; val n = note.trim(); val ps = pose; val uri = u; picked = null
            app.run(scope) { val pr = Media.file(ctx.applicationContext, uri); app.sync.gymPhotoAdd(m, ps, pr.att, pr.blob, n, w) }
        }) { Text(tr("Save")) } }, dismissButton = { TextButton({ picked = null }) { Text(tr("Cancel")) } })
    }
    removing?.let { r ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text(tr("Delete this photo?")) }, text = { Text(tr("It is removed for everyone in this person's chat.")) },
            confirmButton = { TextButton({ removing = null; app.run(scope) { app.sync.gymPhotoDelete(r) } }) { Text(tr("Delete")) } },
            dismissButton = { TextButton({ removing = null }) { Text(tr("Keep")) } })
    }
}

/** One photo: the small preview at once, the full photo when downloaded; tap opens it, long text "Delete" removes it. */
@Composable
private fun PhotoTile(app: AppState, r: Rec, size: Int, onDelete: (Rec) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val att = remember(r.id) { r.p.optJSONObject("photo")?.let { Att.from(it) } }
    var img by remember(r.id) { mutableStateOf(att?.thumb?.let { t -> runCatching { android.util.Base64.decode(t, android.util.Base64.DEFAULT).let { b -> BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() } }.getOrNull() }) }
    if (att != null) LaunchedEffect(r.id) {
        withContext(Dispatchers.IO) { runCatching { val f = Media.load(ctx, app.sync.cloudKit, att); val o = BitmapFactory.Options().apply { inSampleSize = 4 }; BitmapFactory.decodeFile(f.path, o)?.asImageBitmap() }.getOrNull() }?.let { img = it }
    }
    val mine = r.owner == app.store.me || app.store.misc["gymm:" + r.s("memberID")]?.owner == app.store.me
    Column(Modifier.width(size.dp)) {
        Box(Modifier.size(size.dp, (size * 4 / 3).dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { att?.let { a -> scope.launch { runCatching { val f = withContext(Dispatchers.IO) { Media.load(ctx, app.sync.cloudKit, a) }; Media.open(ctx, f, a) } } } },
            contentAlignment = Alignment.Center) {
            img?.let { Image(it, r.s("pose"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Text("📷", fontSize = 24.sp)
        }
        val w = r.p.optDouble("weight", 0.0)
        Text(dateText(SwiftDate.toMillis(r.p.optDouble("date", 0.0))) + if (w > 0) " · ${"%.1f".format(w)} kg" else "", fontSize = 11.sp)
        if (mine) Text(tr("Delete"), Modifier.clickable { onDelete(r) }, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
    }
}
