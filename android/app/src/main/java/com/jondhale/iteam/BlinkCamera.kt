package com.jondhale.iteam

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/** Live selfie camera for punches (same as iPhone): the app takes the photo only after it sees a blink
 *  or a small head turn. After 10 seconds the person may take it without (the selfie is stamped "Blink skipped"). */
@Composable
@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
fun BlinkCameraScreen(onShot: (Bitmap, Boolean) -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf("Look at the camera and blink\n(or turn your head left and right)") }
    var canSkip by remember { mutableStateOf(false) }
    val wantShot = remember { AtomicBoolean(false) }
    val finished = remember { AtomicBoolean(false) }
    val exec = remember { Executors.newSingleThreadExecutor() }
    // Google's face check can answer after the screen closed and the thread above is stopped: then the answer runs
    // here instead of crashing the app (crash report 16 Dec 2026, Android 10, RejectedExecutionException).
    val safe = remember { java.util.concurrent.Executor { r -> if (exec.isShutdown) runCatching { r.run() } else runCatching { exec.execute(r) }.onFailure { runCatching { r.run() } } } }
    val main = remember { ContextCompat.getMainExecutor(ctx) }
    val detector = remember {
        FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL).setMinFaceSize(0.15f).build())
    }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(10_000); canSkip = true }
    DisposableEffect(Unit) {
        onDispose {
            finished.set(true)
            runCatching { ProcessCameraProvider.getInstance(ctx).get().unbindAll() }
            runCatching { detector.close() }; exec.shutdown()
        }
    }

    androidx.compose.ui.window.Dialog(onCancel, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(factory = { c ->
                val view = PreviewView(c)
                val future = ProcessCameraProvider.getInstance(c)
                future.addListener({
                    val provider = future.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    var closedSeen = false; var turned = false; var live = false; var liveAt = 0L
                    analysis.setAnalyzer(exec) { proxy ->
                        val media = proxy.image
                        if (media == null || finished.get()) { proxy.close(); return@setAnalyzer }
                        val rot = proxy.imageInfo.rotationDegrees
                        detector.process(InputImage.fromMediaImage(media, rot))
                            .addOnSuccessListener(safe) { faces ->
                                if (finished.get()) return@addOnSuccessListener
                                fun shoot(isLive: Boolean) {
                                    if (!finished.compareAndSet(false, true)) return
                                    val raw = proxy.toBitmap()
                                    val m = Matrix().apply { postRotate(rot.toFloat()); postScale(-1f, 1f) }   // upright, mirrored like a selfie
                                    val bmp = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                                    main.execute { onShot(bmp, isLive) }
                                }
                                if (faces.size != 1) {
                                    val t = if (faces.isEmpty()) "No face seen — face the camera in good light" else "Only you should be in the photo"
                                    main.execute { status = t }
                                    return@addOnSuccessListener
                                }
                                if (wantShot.get()) { shoot(false); return@addOnSuccessListener }
                                val f = faces[0]
                                val open = minOf(f.leftEyeOpenProbability ?: 1f, f.rightEyeOpenProbability ?: 1f)
                                val yaw = abs(f.headEulerAngleY)
                                if (!live) {
                                    if (open < 0.25f) closedSeen = true else if (closedSeen && open > 0.7f) live = true
                                    if (yaw > 20f) turned = true else if (turned && yaw < 8f) live = true
                                    if (live) { liveAt = System.currentTimeMillis(); main.execute { status = "Good — hold still" } }
                                } else if (System.currentTimeMillis() - liveAt > 350 && open > 0.7f && yaw < 12f) shoot(true)
                            }
                            .addOnCompleteListener(safe) { proxy.close() }
                    }
                    runCatching {
                        provider.unbindAll()
                        provider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
                    }.onFailure { status = "The front camera is not available." }
                }, ContextCompat.getMainExecutor(c))
                view
            }, modifier = Modifier.fillMaxSize())
            TextButton(onCancel, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)) { Text(tr("Cancel"), color = Color.White, fontWeight = FontWeight.SemiBold) }
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr(status), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(14.dp))
                if (canSkip) TextButton({ wantShot.set(true) }) { Text(tr("Not detecting? Take photo without blink"), color = Color.White, textAlign = TextAlign.Center) }
            }
        }
    }
}
