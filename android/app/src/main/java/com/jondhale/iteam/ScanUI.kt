package com.jondhale.iteam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ✨ Scan & fill on Android (20 Dec 2026): the phone reads the paper itself (ML Kit text recognition, English and
// Devanagari — Hindi and Marathi), then AI (or simple rules) puts the values into the form. Nothing is saved until
// the person taps Save on the form.

object ScanReader {
    /** The text in these pictures, read on the phone. Blocking. */
    fun read(bitmaps: List<Bitmap>): String {
        val latin = com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS)
        val deva = runCatching { com.google.mlkit.vision.text.TextRecognition.getClient(com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions.Builder().build()) }.getOrNull()
        val sb = StringBuilder(); var failure: Throwable? = null
        try {
            for (b in bitmaps) {
                val img = com.google.mlkit.vision.common.InputImage.fromBitmap(b, 0)
                val l = runCatching { com.google.android.gms.tasks.Tasks.await(latin.process(img)).text }.onFailure { failure = it }.getOrDefault("")
                val d = deva?.let { r -> runCatching { com.google.android.gms.tasks.Tasks.await(r.process(img)).text }.getOrDefault("") }.orEmpty()
                // Hindi or Marathi on the page → the Devanagari reader (it reads English letters too).
                val useDeva = d.any { it in '\u0900'..'\u097F' } && d.length >= l.length / 2
                sb.append(if (useDeva) d else l).append("\n\n")
            }
        } finally { runCatching { latin.close() }; runCatching { deva?.close() } }
        val text = sb.toString().trim()
        if (text.isEmpty() && failure != null) throw Exception("The phone's text reader isn't ready yet (Google Play services downloads it once). Try again in a minute. (" + (failure?.message ?: "") + ")")
        return text
    }

    private fun scaled(o: BitmapFactory.Options, max: Int): Int { var s = 1; while (maxOf(o.outWidth, o.outHeight) / s > max) s *= 2; return s }

    fun fromImage(ctx: Context, uri: Uri): List<Bitmap> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        val opts = BitmapFactory.Options().apply { inSampleSize = scaled(o, 2400) }
        val b = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: throw Exception("Couldn't open that picture.")
        return listOf(b)
    }

    fun fromPdf(ctx: Context, uri: Uri, maxPages: Int = 5): List<Bitmap> {
        val fd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: throw Exception("Couldn't open that PDF.")
        fd.use { pfd ->
            android.graphics.pdf.PdfRenderer(pfd).use { r ->
                return (0 until minOf(r.pageCount, maxPages)).map { i ->
                    r.openPage(i).use { page ->
                        val k = minOf(2f, 2000f / maxOf(page.width, page.height))
                        val bmp = Bitmap.createBitmap((page.width * k).toInt().coerceAtLeast(1), (page.height * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }
    }
}

/** The ✨ button for a form: hidden unless AI is on and "Scan & fill" is allowed in Settings → AI (as on the iPhone). */
@Composable
fun ScanButton(app: AppState, spec: ScanSpec, onApply: (ScanOutput) -> Unit) {
    if (!ScanFill.allowed(app.store)) return
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Column { Text("✨ " + tr(spec.title)); Text(tr("Camera, photo or PDF — you check before saving"), fontSize = 11.sp) }
    }
    if (open) ScanDialog(app, spec, { open = false }, onApply)
}

@Composable
private fun ScanDialog(app: AppState, spec: ScanSpec, onClose: () -> Unit, onApply: (ScanOutput) -> Unit) {
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ScanFill.Result?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun go(load: () -> List<Bitmap>) {
        busy = true; err = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { ScanFill.fill(app.store, ScanReader.read(load()), spec) } }
            busy = false
            r.fold({ result = it }, { err = it.message ?: tr("Couldn't read it.") })
        }
    }
    val camUri = remember {
        val f = java.io.File(java.io.File(ctx.cacheDir, "open").apply { mkdirs() }, "scan-" + System.currentTimeMillis() + ".jpg")
        androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) go { ScanReader.fromImage(ctx, camUri) } }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) runCatching { camera.launch(camUri) } else err = tr("iTeam needs the camera to take the photo. You can pick a photo instead.") }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) go { ScanReader.fromImage(ctx, u) } }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) go { ScanReader.fromPdf(ctx, u) } }
    AlertDialog(onDismissRequest = onClose, title = { Text("✨ " + tr(spec.title)) }, text = {
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
            val r = result
            if (r == null) {
                Text(tr("Take a photo of the paper, or pick a photo or PDF. The phone reads it; nothing is saved until you save the form."), fontSize = 13.sp)
                Row(Modifier.padding(top = 8.dp)) {
                    TextButton({
                        val granted = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        if (granted) runCatching { camera.launch(camUri) } else camPerm.launch(android.Manifest.permission.CAMERA)
                    }, enabled = !busy) { Text("📷 " + tr("Camera")) }
                    TextButton({ photo.launch("image/*") }, enabled = !busy) { Text("🖼 " + tr("Photo")) }
                    TextButton({ pdf.launch("application/pdf") }, enabled = !busy) { Text("📄 PDF") }
                }
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(18.dp)); Text("  " + tr("Reading the paper…")) }
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
                if (!ScanFill.aiReady(app.store)) Text(tr("AI isn't ready, so simple rules fill dates, amounts and phone numbers. Set up AI in Settings → AI for better results."),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            } else {
                r.note?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                Text(tr(if (r.usedAI) "Read with AI — check each value:" else "Read on the phone — check each value:"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                val shown = spec.fields.filter { r.out.values[it.key].orEmpty().isNotBlank() }
                if (shown.isEmpty()) Text(tr("Nothing on the paper matched this form. Try a clearer photo."), fontSize = 13.sp)
                shown.forEach { f -> Text(f.label + ": " + r.out.values[f.key].orEmpty().take(300), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
                Text(tr("AI can be wrong — check before saving."), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }, confirmButton = { if (result != null) TextButton({ onApply(result!!.out); onClose() }) { Text(tr("Fill the form")) } },
        dismissButton = { Row { if (result != null) TextButton({ result = null }) { Text(tr("Scan again")) }; TextButton(onClose) { Text(tr("Cancel")) } } })
}

/** iTeam declares the CAMERA permission, so Android opens the camera for it only once that permission is granted
 *  (without it the camera button did nothing). Asks first, then runs [open]. */
@Composable
fun rememberCameraGate(): ((() -> Unit) -> Unit) {
    val ctx = LocalContext.current
    var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val a = after; after = null
        if (ok) a?.invoke() else android.widget.Toast.makeText(ctx, tr("iTeam needs the camera to take the photo. You can pick a file instead."), android.widget.Toast.LENGTH_LONG).show()
    }
    return { open ->
        if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) open()
        else { after = open; perm.launch(android.Manifest.permission.CAMERA) }
    }
}
