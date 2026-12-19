package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.Pairing
import com.jondhale.iteam.newID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "Link with my iPhone" (19 Dec 2026), like WhatsApp Web: this PC shows a QR code; the iPhone scans it in Settings →
 *  Link a computer or phone. The PC then uses the iPhone's account — the same chats, matters and meetings. */
@Composable
fun LinkWithIPhone(ink: Color, soft: Color, onLinked: () -> Unit) {
    var qr by remember { mutableStateOf<ImageBitmap?>(null) }
    var note by remember { mutableStateOf("Getting a code…") }
    var round by remember { mutableIntStateOf(0) }
    var waiting by remember { mutableStateOf(true) }
    LaunchedEffect(round) {
        qr = null; waiting = true
        val dev = Engine.store.secret("relay.device") ?: newID()
        val pairing = Pairing("windows", dev)
        val started = withContext(Dispatchers.IO) { runCatching { pairing.start() } }
        if (started.isFailure) { note = "Couldn't reach iTeam's server: ${started.exceptionOrNull()?.message ?: "no connection"}"; waiting = false; return@LaunchedEffect }
        qr = withContext(Dispatchers.Default) { qrImage(pairing.qrText) }
        note = "On your iPhone open iTeam → Settings → Link a computer or phone, and point the camera at this code."
        val until = System.currentTimeMillis() + 290_000
        while (System.currentTimeMillis() < until) {
            val r = withContext(Dispatchers.IO) { runCatching { pairing.poll() } }
            r.exceptionOrNull()?.let { note = it.message ?: "Linking stopped."; qr = null; waiting = false; return@LaunchedEffect }
            val res = r.getOrNull() ?: continue
            qr = null
            note = "Linked to ${res.name.ifEmpty { "your iPhone" }}. Your chats and records are on their way from the iPhone."
            withContext(Dispatchers.IO) { Engine.store.switchAccount(res.userID, res.name, res.identity, res.token, res.deviceID) }
            waiting = false
            onLinked()
            return@LaunchedEffect
        }
        note = "The code expired."; qr = null; waiting = false
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        qr?.let { androidx.compose.foundation.Image(it, "QR code for your iPhone", Modifier.size(240.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(10.dp)) }
        Spacer(Modifier.height(12.dp))
        Text(note, color = ink, fontSize = 14.sp, textAlign = TextAlign.Center)
        if (!waiting) { Spacer(Modifier.height(10.dp)); Btn("Show a new code") { round++ } }
        Spacer(Modifier.height(8.dp))
        Text("Your iPhone hands this PC the account's security key, sealed so only this PC can open it. iTeam's server never sees it.",
            color = soft, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

private fun qrImage(text: String): ImageBitmap {
    val m = com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 480, 480)
    val bi = java.awt.image.BufferedImage(m.width, m.height, java.awt.image.BufferedImage.TYPE_INT_RGB)
    for (x in 0 until m.width) for (y in 0 until m.height) bi.setRGB(x, y, if (m.get(x, y)) 0 else 0xFFFFFF)
    return bi.toComposeImageBitmap()
}

/** Settings → "Use my iPhone's account on this PC". */
@Composable
fun LinkSettingsGroup() {
    var open by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    Group("Use my iPhone's account on this PC", "Like WhatsApp Web. This PC then shows the same chats, matters and meetings as your iPhone, and you can edit them here.") {
        when {
            done -> {
                Text("Linked. Close iTeam and open it again to finish.", color = Look.ink, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp)); Btn("Close iTeam") { Engine.stop(); kotlin.system.exitProcess(0) }
            }
            open -> LinkWithIPhone(Look.ink, Look.soft) { Engine.stop(); done = true }
            else -> {
                Text("This PC is signed in as ${Engine.store.myName.ifEmpty { "an iTeam account" }} (${Engine.store.me}). Linking switches it to your iPhone's account. " +
                    "The chats and records of the account it uses now stay on the server and on its other devices, but leave this PC.", color = Look.soft, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp)); Btn("Link with my iPhone") { open = true }
            }
        }
    }
}
