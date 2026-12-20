package com.jondhale.iteam.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*

// Event albums on the PC (20 Dec 2026), the same shared albums as the phones (Extras2.kt "album" events): everyone
// invited adds photos, each sent once, end-to-end encrypted in the event's chat; the person who added one can remove it.

@Composable
fun AlbumSheet(owner: String, conv: String, title: String, onClose: () -> Unit) {
    val tick by Engine.tick
    val items = remember(tick, owner) { Engine.sync.xs("album").filter { it.s("owner") == owner && !it.deleted }.sortedByDescending { it.created } }
    Sheet("Album · $title", onClose, 860) {
        ButtonBar {
            Btn("+ Add photos") {
                val files = Files.pick("Photos for “$title”").filter { it.extension.lowercase() in listOf("jpg", "jpeg", "png", "gif", "webp") }.take(20)
                if (files.isNotEmpty()) { Toast.show("Adding ${files.size} photo${if (files.size == 1) "" else "s"}…")
                    bg { files.forEach { f -> val p = Files.prepare(f); Engine.sync.albumAdd(owner, conv, p.att, mapOf(p.blob)) }; Toast.show("Added to the album") } }
            }
            SoftBtn("Done") { onClose() }
        }
        if (items.isEmpty()) Text("No photos yet. Everyone in the event can add theirs.", color = Look.soft)
        Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
            items.chunked(4).forEach { row ->
                Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { r -> AlbumTile(r) }
                }
            }
        }
    }
}

@Composable
private fun AlbumTile(r: Rec) {
    val att = remember(r.id) { r.p.optJSONObject("ref")?.let { Att.from(it) } }
    var img by remember(r.id) { mutableStateOf<ImageBitmap?>(att?.thumb?.let { t -> runCatching { org.jetbrains.skia.Image.makeFromEncoded(E2E.unb64(t)).toComposeImageBitmap() }.getOrNull() }) }
    if (att != null) LaunchedEffect(r.id) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { org.jetbrains.skia.Image.makeFromEncoded(Files.local(att).readBytes()).toComposeImageBitmap() }.getOrNull() }?.let { img = it }
    }
    Column(Modifier.width(190.dp)) {
        Box(Modifier.size(190.dp, 150.dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).androidxClick { att?.let { Files.open(it) } }, contentAlignment = Alignment.Center) {
            img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Text("📷", fontSize = 24.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Engine.store.name(r.owner).substringBefore(' ') + " · " + dateText(r.created), Modifier.weight(1f), color = Look.soft, fontSize = 11.sp)
            if (r.owner == Engine.store.me) Text("Remove", Modifier.androidxClick { bg { Engine.sync.albumRemove(r) } }, color = Look.orangeText, fontSize = 11.sp)
        }
    }
}
