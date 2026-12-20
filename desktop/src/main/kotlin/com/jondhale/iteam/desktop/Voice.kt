package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.sound.sampled.*

/**
 * Voice notes on the PC (20 Dec 2026), the same 🎤 notes as the phones.
 *
 * Recording uses the PC's microphone through Java Sound and keeps a WAV file (16 kHz, mono, about 2 MB a minute):
 * the iPhone (AVAudioPlayer) and Android (MediaPlayer) both play WAV. Playing: the phones record AAC (.m4a), which
 * Java can't decode by itself, so JavaFX Media plays those inside iTeam. WAV plays through Java Sound. If neither can
 * start, the file opens in the PC's own player, so a voice note always plays.
 */
object Voice {
    private val fmt = AudioFormat(16000f, 16, 1, true, false)
    private var line: TargetDataLine? = null
    private var pcm = ByteArrayOutputStream()
    @Volatile private var recording = false

    /** When the recording started (0 = not recording) and which chat it is for. */
    var startedAt by mutableStateOf(0L); private set
    var forChat by mutableStateOf<String?>(null); private set

    /** Starts the microphone for [convID]. Null when it started; otherwise a sentence saying why not. */
    fun start(convID: String): String? = try {
        val info = DataLine.Info(TargetDataLine::class.java, fmt)
        if (!AudioSystem.isLineSupported(info)) "No microphone was found on this PC."
        else {
            val l = AudioSystem.getLine(info) as TargetDataLine
            l.open(fmt); l.start()
            val out = ByteArrayOutputStream()
            line = l; pcm = out; recording = true
            startedAt = System.currentTimeMillis(); forChat = convID
            Thread({
                val b = ByteArray(3200)
                while (recording) { val n = l.read(b, 0, b.size); if (n > 0) synchronized(out) { out.write(b, 0, n) } }
            }, "voice-record").apply { isDaemon = true }.start()
            null
        }
    } catch (e: Exception) {
        "The microphone couldn't start (${e.message ?: "it may be in use"}). Check Windows Settings → Privacy & security → Microphone."
    }

    /** Stops. With [keep], returns the WAV file and its length in seconds (null when shorter than a second). */
    fun stop(keep: Boolean): Pair<File, Double>? {
        recording = false; startedAt = 0L; forChat = null
        line?.let { runCatching { it.stop(); it.close() } }; line = null
        if (!keep) return null
        val out = pcm
        val bytes = synchronized(out) { out.toByteArray() }
        val secs = bytes.size / 32000.0
        if (secs < 1.0) return null
        val f = File.createTempFile("iteam-voice", ".wav").apply { deleteOnExit() }
        AudioSystem.write(AudioInputStream(ByteArrayInputStream(bytes), fmt, bytes.size / 2L), AudioFileFormat.Type.WAVE, f)
        return f to secs
    }

    /** Sends a recorded note into [convID] as a voice note (kind "audio", like the phones). */
    fun send(convID: String, f: File, secs: Double) {
        val plain = f.readBytes()
        val key = E2E.newKey(); val blob = "B" + newID()
        val att = Att(newID(), blob, E2E.b64(key), "Voice note.wav", "audio/wav", plain.size, "audio", duration = secs)
        Engine.sync.sendText(convID, "", atts = listOf(att), files = mapOf(blob to E2E.seal(plain, key)))
        runCatching { f.delete() }
    }

    fun clock(secs: Double?): String { val s = (secs ?: 0.0).toInt(); return "%d:%02d".format(s / 60, s % 60) }
}

/** Plays one voice note at a time; tapping the playing one stops it. */
object VoicePlayer {
    var playing by mutableStateOf<String?>(null); private set
    var progress by mutableStateOf(0f); private set
    private var clip: Clip? = null
    private var fxp: javafx.scene.media.MediaPlayer? = null
    private var fxOk: Boolean? = null

    fun toggle(att: Att) {
        val id = att.id
        if (playing == id) { stop(); return }
        stop(); playing = id; progress = 0f
        bg {
            val f = runCatching { Files.local(att) }.getOrNull()
            when {
                f == null -> { if (playing == id) playing = null; Toast.show("Couldn't fetch the voice note. Try again in a moment.", ok = false) }
                f.extension.equals("wav", true) && playClip(f, id) -> {}
                startFx() -> playFx(f, id)
                else -> { if (playing == id) playing = null; java.awt.Desktop.getDesktop().open(f) }
            }
        }
    }

    fun stop() {
        playing = null; progress = 0f
        clip?.let { c -> runCatching { c.stop(); c.close() } }; clip = null
        fxp?.let { p -> runCatching { javafx.application.Platform.runLater { runCatching { p.stop(); p.dispose() } } } }; fxp = null
    }

    private fun playClip(f: File, id: String): Boolean = runCatching {
        val c = AudioSystem.getClip()
        c.open(AudioSystem.getAudioInputStream(f))
        c.addLineListener { e -> if (e.type == LineEvent.Type.STOP && playing == id && clip === c) stop() }
        clip = c; c.start()
        Thread({
            while (playing == id && clip === c) { if (c.frameLength > 0) progress = (c.framePosition.toFloat() / c.frameLength).coerceIn(0f, 1f); Thread.sleep(150) }
        }, "voice-progress").apply { isDaemon = true }.start()
        true
    }.getOrDefault(false)

    /** JavaFX starts once, the first time a phone's .m4a note is played. */
    private fun startFx(): Boolean {
        fxOk?.let { return it }
        val ok = runCatching {
            javafx.application.Platform.setImplicitExit(false)
            try { javafx.application.Platform.startup {} } catch (_: IllegalStateException) { /* already running */ }
            true
        }.getOrDefault(false)
        fxOk = ok
        return ok
    }

    private fun playFx(f: File, id: String) = runCatching {
        javafx.application.Platform.runLater {
            val p = runCatching { javafx.scene.media.MediaPlayer(javafx.scene.media.Media(f.toURI().toString())) }.getOrNull()
            if (p == null) { if (playing == id) { playing = null; outside(f) }; return@runLater }
            if (playing != id) { p.dispose(); return@runLater }
            p.setOnEndOfMedia { if (playing == id) stop() }
            p.setOnError { if (playing == id) { stop(); outside(f) } }
            p.currentTimeProperty().addListener { _, _, t ->
                val d = p.totalDuration?.toMillis() ?: 0.0
                if (playing == id && d > 0) progress = (t.toMillis() / d).toFloat().coerceIn(0f, 1f)
            }
            fxp = p; p.play()
        }
    }.onFailure { if (playing == id) { playing = null; outside(f) } }

    private fun outside(f: File) = bg { java.awt.Desktop.getDesktop().open(f) }
}

/** A voice note in a message: play / stop, how far it has played, and its length. */
@Composable
fun VoiceBubble(att: Att, ink: Color) {
    val on = VoicePlayer.playing == att.id
    Row(Modifier.padding(bottom = 4.dp).width(260.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(ink.copy(alpha = 0.16f)).androidxClick { VoicePlayer.toggle(att) }, contentAlignment = Alignment.Center) {
            Text(if (on) "■" else "▶", color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(ink.copy(alpha = 0.22f))) {
                Box(Modifier.fillMaxWidth(if (on) VoicePlayer.progress else 0f).fillMaxHeight().background(ink))
            }
            Spacer(Modifier.height(5.dp))
            Text("🎤 Voice note · " + Voice.clock(att.duration), color = ink.copy(alpha = 0.85f), fontSize = 11.sp)
        }
    }
}

/** The bar that replaces the message box while a voice note is being recorded. */
@Composable
fun RecordingBar(convID: String) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Voice.startedAt) { while (Voice.startedAt > 0) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(250) } }
    val secs = if (Voice.startedAt > 0) (now - Voice.startedAt) / 1000.0 else 0.0
    Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp, 16.dp, 14.dp).clip(RoundedCornerShape(14.dp)).background(Look.accTint).padding(14.dp, 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("●", color = Color(0xFFE53935), fontSize = 16.sp); Spacer(Modifier.width(8.dp))
        Text("Recording a voice note · " + Voice.clock(secs), Modifier.weight(1f), color = Look.ink, fontWeight = FontWeight.SemiBold)
        SoftBtn("Cancel") { Voice.stop(false) }
        Spacer(Modifier.width(8.dp))
        Btn("Send") {
            val r = Voice.stop(true)
            if (r == null) Toast.show("Too short — hold on for at least a second.", ok = false)
            else bg { Voice.send(convID, r.first, r.second); Toast.show("Voice note sent") }
        }
    }
}
