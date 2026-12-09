package com.jondhale.iteam

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Punch selfie check, on the phone (same rule as iPhone): exactly one clear face. */
object FaceCheck {
    /** Why the selfie can't be used; null = fine. If the check itself fails, the punch is not blocked. */
    suspend fun problem(bmp: Bitmap): String? = suspendCancellableCoroutine { cont ->
        runCatching {
            val det = FaceDetection.getClient(FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE).setMinFaceSize(0.08f).build())
            det.process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener { faces ->
                    det.close()
                    val area = bmp.width.toFloat() * bmp.height
                    val why = when {
                        faces.isEmpty() -> "No face seen in the selfie. Retake it facing the camera, in good light."
                        faces.size > 1 -> "More than one face in the selfie. Only you should be in the photo — retake it."
                        faces[0].boundingBox.width().toFloat() * faces[0].boundingBox.height() / area < 0.02f -> "Your face is too far away. Hold the phone closer and retake."
                        else -> null
                    }
                    if (cont.isActive) cont.resume(why)
                }
                .addOnFailureListener { det.close(); if (cont.isActive) cont.resume(null) }
        }.onFailure { if (cont.isActive) cont.resume(null) }
    }
}
