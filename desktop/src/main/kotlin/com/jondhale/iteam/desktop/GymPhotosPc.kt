package com.jondhale.iteam.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*

// Gym progress photos on the PC (20 Dec 2026): the iPhone's Transformation page — front, side and back photos with
// weight and a note, before / after for each pose. Photos travel end-to-end encrypted in the member's chat only.

private val poses = listOf("Front", "Side", "Back")

@Composable
fun GymTransformation(m: Rec) {
    val tick by Engine.tick
    val all = remember(tick, m.id) { Engine.store.miscList("gymphoto").filter { it.s("memberID") == m.id && !it.deleted }.sortedByDescending { it.p.optDouble("date", 0.0) } }
    var pose by remember(m.id) { mutableStateOf("Front") }
    var adding by remember { mutableStateOf<java.io.File?>(null) }
    var removing by remember { mutableStateOf<Rec?>(null) }
    val shown = all.filter { it.s("pose") == pose }
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        CardTitle("Transformation · ${all.size} photo${if (all.size == 1) "" else "s"}"); Spacer(Modifier.weight(1f))
        SoftBtn("📷 Add a progress photo") {
            Files.pick("Progress photo — $pose").firstOrNull()?.let { f ->
                if (f.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp")) adding = f else Toast.show("Pick a JPG or PNG photo.", ok = false)
            }
        }
    }
    Choice(poses.map { p -> p to "$p · ${all.count { it.s("pose") == p }}" }, pose) { pose = it }
    Spacer(Modifier.height(8.dp))
    if (shown.isEmpty()) Text("No $pose photos yet. Add one now and another in a few weeks to see the change.", color = Look.soft, fontSize = 13.sp)
    if (shown.size >= 2) {
        val before = shown.last(); val after = shown.first()
        val w0 = before.p.optDouble("weight", 0.0); val w1 = after.p.optDouble("weight", 0.0)
        Text("Before / after" + if (w0 > 0 && w1 > 0) " · ${"%+.1f".format(w1 - w0)} kg" else "", color = Look.ink, fontWeight = FontWeight.SemiBold)
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { PhotoCard(before, 240) { removing = it }; PhotoCard(after, 240) { removing = it } }
    }
    Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { shown.take(6).forEach { PhotoCard(it, 150) { r -> removing = r } } }
    if (shown.size > 6) Text("…and ${shown.size - 6} older $pose photos", color = Look.soft, fontSize = 12.sp)

    adding?.let { f ->
        var weight by remember(f) { mutableStateOf("") }
        var note by remember(f) { mutableStateOf("") }
        Sheet("$pose photo — ${m.s("name")}", { adding = null }, 480) {
            Text(f.name, color = Look.soft, fontSize = 12.sp)
            Field(weight, { weight = it.filter { c -> c.isDigit() || c == '.' } }, "", Modifier.fillMaxWidth(), label = "Weight today (kg, optional)")
            Field(note, { note = it }, "", Modifier.fillMaxWidth(), label = "Note (optional)")
            Text("Shared only in ${m.s("name")}'s chat, end-to-end encrypted.", color = Look.soft, fontSize = 12.sp)
            ButtonBar {
                SoftBtn("Cancel") { adding = null }
                Btn("Save") {
                    val w = weight.toDoubleOrNull() ?: 0.0; val n = note.trim(); val ps = pose
                    bg { val p = Files.prepare(f); Engine.sync.gymPhotoAdd(m, ps, p.att, p.blob, n, w); Toast.show("Progress photo saved") }
                    adding = null
                }
            }
        }
    }
    removing?.let { r ->
        Sheet("Delete this photo?", { removing = null }, 420) {
            Text("It is removed for everyone in ${m.s("name")}'s chat.", color = Look.ink)
            ButtonBar { SoftBtn("Keep") { removing = null }; Btn("Delete") { bg { Engine.sync.gymPhotoDelete(r) }; removing = null } }
        }
    }
}

/** One photo: the small preview at once, the full photo when it has downloaded; date and weight under it. */
@Composable
private fun PhotoCard(r: Rec, size: Int, onDelete: (Rec) -> Unit) {
    val att = remember(r.id) { r.p.optJSONObject("photo")?.let { Att.from(it) } }
    var img by remember(r.id) { mutableStateOf<ImageBitmap?>(att?.thumb?.let { t -> runCatching { org.jetbrains.skia.Image.makeFromEncoded(E2E.unb64(t)).toComposeImageBitmap() }.getOrNull() }) }
    if (att != null) LaunchedEffect(r.id) {
        val full = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { org.jetbrains.skia.Image.makeFromEncoded(Files.local(att).readBytes()).toComposeImageBitmap() }.getOrNull()
        }
        if (full != null) img = full
    }
    val mine = r.owner == Engine.store.me || Engine.store.misc["gymm:" + r.s("memberID")]?.owner == Engine.store.me
    Column(Modifier.width(size.dp)) {
        Box(Modifier.size(size.dp, (size * 4 / 3).dp).clip(RoundedCornerShape(12.dp)).background(Look.t.card).androidxClick { att?.let { Files.open(it) } }, contentAlignment = Alignment.Center) {
            img?.let { Image(it, r.s("pose"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Text("📷", fontSize = 28.sp)
        }
        val w = r.p.optDouble("weight", 0.0)
        Text(dateText(SwiftDate.toMillis(r.p.optDouble("date", 0.0))) + if (w > 0) " · ${"%.1f".format(w)} kg" else "", color = Look.ink, fontSize = 12.sp)
        if (r.s("note").isNotEmpty()) Text(r.s("note"), color = Look.soft, fontSize = 11.sp, maxLines = 2)
        if (mine) Text("Delete", Modifier.androidxClick { onDelete(r) }, color = Look.orangeText, fontSize = 11.sp)
    }
}
