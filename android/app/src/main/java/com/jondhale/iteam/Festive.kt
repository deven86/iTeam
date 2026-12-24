package com.jondhale.iteam

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import java.util.Calendar

/**
 * Christmas and New Year on the Home screen (24 Dec 2026 – 15 Jan 2027), shared by Android and the PC; same as the iPhone.
 * Free for everyone and on by itself until 15 January; then every Home screen goes back to what its owner had.
 * Christmas until 30 December (Santa flies at night), the countdown on the 31st, then fireworks and a plane pulling
 * the day's message. The drawing is in FestiveScene.kt.
 */
object Festive {
    const val SLUG = "festive"; const val PREF = "festive.on"
    /** The emulator check only: moves this theme's clock. */
    @Volatile var shift = 0L
    @Volatile var frontShown = false
    fun now() = System.currentTimeMillis() + shift
    private fun day(y: Int, m: Int, d: Int): Long = Calendar.getInstance().apply { clear(); set(y, m - 1, d, 0, 0, 0) }.timeInMillis
    val newYear: Long get() = day(2027, 1, 1)
    /** 24 December 2026 to the end of 15 January 2027, on this device's clock. */
    fun active(): Boolean { val n = now(); return n >= day(2026, 12, 24) && n < day(2027, 1, 16) }
    val messages = listOf("Happy New Year! This year is yours", "Small steps every day. Big wins ahead", "Start now. Perfect can wait", "You are stronger than you think",
        "Dream big. Work hard. Stay kind", "One good day at a time", "Your effort today is your pride tomorrow", "Keep going. You are closer than you know",
        "Focus on progress, not perfection", "Believe in yourself and begin", "Good teams make great years", "Turn your plans into action today",
        "Every sunrise is a fresh start", "Be proud of how far you have come", "Make this the year you never gave up")
    fun words(): List<String> = messages[(((now() - newYear) / 86_400_000L).toInt().coerceAtLeast(0)) % messages.size].split(" ")
    fun hour(): Double { val c = Calendar.getInstance().apply { timeInMillis = now() }; return c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60.0 }
    /** Seconds to midnight on 31 December; negative once the New Year has begun. */
    fun left(): Double = (newYear - now()) / 1000.0
    fun tone(): Double { val h = hour(); return if (h < 5.5 || h >= 19) 0.1 else if (h < 7.5) 0.1 + 0.35 * (h - 5.5) else if (h < 17) 0.8 else 0.8 - 0.35 * (h - 17) }
}

private fun DrawScope.festive(tm: TextMeasurer, t: Double) {
    val w = size.width.toDouble(); val h = size.height.toDouble(); val left = Festive.left(); val hr = Festive.hour()
    if (left > 86_400) { FestivePainter(this, tm).christmas(w, h, t, hr); return }
    val s = kotlin.math.ceil(left).toInt().coerceAtLeast(0)
    FestivePainter(this, tm, Festive.words(), "%02d:%02d:%02d".format(java.util.Locale.US, s / 3600, s / 60 % 60, s % 60), "2027").newYear(w, h, t, hr, if (left > 0) 1.0 else 0.0, 2027.0)
}

@Composable
fun FestiveBackdrop(modifier: Modifier = Modifier, dark: Boolean, still: Boolean = false) {
    val tm = rememberTextMeasurer(48)
    val clock = if (still) remember { mutableDoubleStateOf(8.0) } else rememberWonderClock()
    Canvas(modifier) {
        festive(tm, clock.value)
        // Only a light touch behind the title, gone before the scene begins.
        val tone = Festive.tone(); val c = if (!dark && tone < 0.42) Color.White else if (dark && tone > 0.55) Color.Black else null
        if (c != null) drawRect(Brush.verticalGradient(0f to c.copy(alpha = 0.42f), 0.12f to c.copy(alpha = 0.25f), 0.3f to c.copy(alpha = 0f)))
    }
}

/** In front of the chats, never in the way of a tap: Santa or the banner plane once when the app is opened, and at midnight on 31 December the last ten seconds and the fireworks. */
@Composable
fun FestiveFront(modifier: Modifier = Modifier) {
    var pass by remember { mutableStateOf(false) }
    var midnight by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val left = Festive.left(); val h = Festive.hour()
        // Santa only at night; on the 31st the countdown has the screen to itself.
        if (!Festive.frontShown && (left <= 0 || (left > 86_400 && (h >= 18.5 || h < 5.5)))) {
            kotlinx.coroutines.delay(1200)
            Festive.frontShown = true; pass = true; kotlinx.coroutines.delay(24_000); pass = false
        }
    }
    LaunchedEffect(Unit) {
        val left = Festive.left()
        if (left > -5 && left < 86_400) {
            // Looks at the clock each second near the time: a phone that slept does not come late.
            while (Festive.left() > 10) kotlinx.coroutines.delay(((Festive.left() - 10) * 1000).toLong().coerceIn(50, 20_000))
            val now = Festive.left()
            if (now > -20) { pass = false; midnight = true; kotlinx.coroutines.delay(((now + 24) * 1000).toLong().coerceAtLeast(0)); midnight = false }
        }
    }
    if (!pass && !midnight) return
    val tm = rememberTextMeasurer(48)
    val clock = rememberWonderClock()
    Canvas(modifier) {
        val w = size.width.toDouble(); val h = size.height.toDouble(); val t = clock.value; val left = Festive.left()
        if (midnight) FestivePainter(this, tm, yr = "2027", ten = "" + kotlin.math.ceil(left).toInt().coerceAtLeast(1)).midnight(w, h, 40 - left, left)
        else FestivePainter(this, tm, Festive.words()).frontPass(w, h, t, if (left > 0) 0.0 else 1.0)
    }
}
