package com.jondhale.iteam

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "Link with my iPhone" (19 Dec 2026), like WhatsApp Web: this phone shows a QR code; the iPhone scans it in Settings →
 *  Link a computer or phone. This phone then uses the iPhone's account — the same chats, matters and meetings. */
@Composable
fun LinkWithIPhoneDialog(store: Store, onClose: () -> Unit, onLinked: () -> Unit) {
    var qr by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var note by remember { mutableStateOf(tr("Getting a code…")) }
    var round by remember { mutableIntStateOf(0) }
    var waiting by remember { mutableStateOf(true) }
    LaunchedEffect(round) {
        qr = null; waiting = true
        val pairing = Pairing("android", store.secret("relay.device") ?: newID())
        val started = withContext(Dispatchers.IO) { runCatching { pairing.start() } }
        if (started.isFailure) { note = tr("Couldn't reach iTeam's server.") + " " + (started.exceptionOrNull()?.message ?: ""); waiting = false; return@LaunchedEffect }
        qr = withContext(Dispatchers.Default) { runCatching { com.journeyapps.barcodescanner.BarcodeEncoder().encodeBitmap(pairing.qrText, com.google.zxing.BarcodeFormat.QR_CODE, 600, 600) }.getOrNull() }
        note = tr("On your iPhone open iTeam → Settings → Link a computer or phone, and point the camera at this code.")
        val until = System.currentTimeMillis() + 290_000
        while (System.currentTimeMillis() < until) {
            val r = withContext(Dispatchers.IO) { runCatching { pairing.poll() } }
            r.exceptionOrNull()?.let { note = it.message ?: tr("Linking stopped."); qr = null; waiting = false; return@LaunchedEffect }
            val res = r.getOrNull() ?: continue
            qr = null
            note = tr("Linked. Your chats and records are on their way from the iPhone.")
            withContext(Dispatchers.IO) { store.switchAccount(res.userID, res.name, res.identity, res.token, res.deviceID) }
            waiting = false
            onLinked()
            return@LaunchedEffect
        }
        note = tr("The code expired."); qr = null; waiting = false
    }
    AlertDialog(onDismissRequest = onClose, title = { Text(tr("Link with my iPhone")) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                qr?.let { Image(it.asImageBitmap(), tr("QR code for your iPhone"), Modifier.size(240.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(8.dp)) }
                Spacer(Modifier.height(10.dp))
                Text(note, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(tr("Your iPhone hands this phone the account's security key, sealed so only this phone can open it. iTeam's server never sees it."),
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
        },
        confirmButton = { if (!waiting) TextButton({ round++ }) { Text(tr("Show a new code")) } },
        dismissButton = { TextButton(onClose) { Text(tr("Close")) } })
}
