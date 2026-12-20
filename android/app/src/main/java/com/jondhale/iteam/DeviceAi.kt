package com.jondhale.iteam

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.runBlocking

/**
 * The phone's own AI on Android (20 Dec 2026): Google's Gemini Nano through ML Kit's Prompt API, on the phones that
 * have it (Samsung Galaxy S25/S26 and Z Fold7, Pixel 9/10 and others). This is also what powers Galaxy AI's on-device
 * text features; Bixby itself offers no AI to other apps. Free, on-device, nothing leaves the phone.
 * Plugged into the shared [AiDevice] at start-up; every call is made off the screen thread.
 */
object DeviceAi {
    @Volatile private var state = "checking"
    private val model by lazy { Generation.getClient() }

    fun install() {
        AiDevice.status = { state }
        AiDevice.download = { Thread({ download() }, "ai-download").start() }
        AiDevice.complete = { prompt -> runBlocking { model.generateContent(prompt).candidates.firstOrNull()?.text.orEmpty() } }
        Thread({ refresh() }, "ai-check").start()
    }

    private fun refresh() {
        state = runCatching {
            runBlocking {
                when (model.checkStatus()) {
                    FeatureStatus.AVAILABLE -> "available"
                    FeatureStatus.DOWNLOADABLE -> "downloadable"
                    FeatureStatus.DOWNLOADING -> "downloading"
                    else -> "unavailable"
                }
            }
        }.getOrElse { "unavailable:" + (it.message ?: "not supported").take(80) }
    }

    private fun download() {
        state = "downloading"
        runCatching {
            runBlocking {
                model.download().collect { s ->
                    when (s) {
                        is DownloadStatus.DownloadCompleted -> state = "available"
                        is DownloadStatus.DownloadFailed -> state = "unavailable:download failed"
                        else -> state = "downloading"
                    }
                }
            }
        }.onFailure { state = "unavailable:" + (it.message ?: "download failed").take(80) }
        if (state == "downloading") refresh()
    }
}
