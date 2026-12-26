package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.Tray
import java.io.File
import javax.swing.JFileChooser

// iTeam for Windows — step 1 (18 Dec 2026): the app installs, opens and shows the glass look.
// Sign-in, chats and modules come in the next steps (design/windows.md).

fun main() = application {
    val state = rememberWindowState(size = DpSize(1100.dp, 740.dp))
    val icon = remember { BitmapPainter(useResource("icon.png", ::loadImageBitmap)) }
    val kiosk by Engine.kiosk
    // Tray icon: Windows notifications for new messages and task reminders while the window is in the back.
    val tray = androidx.compose.ui.window.rememberTrayState()
    Tray(icon = icon, state = tray, tooltip = "iTeam")
    LaunchedEffect(Unit) { Engine.notify = { t, m -> tray.sendNotification(androidx.compose.ui.window.Notification(t, m)) }; Reminders }
    // In kiosk mode the window can't be closed from its corner: leaving needs the exit PIN.
    Window(onCloseRequest = { if (Engine.kiosk.value == null) exitApplication() }, title = "iTeam", state = state, icon = icon, alwaysOnTop = kiosk != null) {
        LaunchedEffect(window) {
            window.addWindowFocusListener(object : java.awt.event.WindowFocusListener {
                override fun windowGainedFocus(e: java.awt.event.WindowEvent?) { Engine.focused = true }
                override fun windowLostFocus(e: java.awt.event.WindowEvent?) { Engine.focused = false }
            })
        }
        MaterialTheme(colorScheme = Look.colors, typography = Look.type) {
            var signedIn by remember { mutableStateOf(runCatching { Engine.signedIn }.getOrDefault(false)) }
            LaunchedEffect(signedIn) {
                if (signedIn) {
                    LoomPass.check(); LoomPass.refresh()
                    Engine.startSync()
                    Engine.store.pref("pc.kiosk").takeIf { it.isNotEmpty() }?.let { Engine.kiosk.value = it }
                }
            }
            LaunchedEffect(kiosk) { state.placement = if (kiosk != null) WindowPlacement.Fullscreen else WindowPlacement.Floating }
            val k = kiosk
            if (signedIn && k != null) KioskScreen(k)
            else if (signedIn) GlassBackground { Shell() } else Welcome { signedIn = true }
        }
    }
}

@Composable
fun Welcome(onDone: () -> Unit) {
    GlassBackground {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            SignInFlow(onDone)
            Spacer(Modifier.height(16.dp))
            StorageCard()
        }
    }
}

/** Where iTeam keeps its data. C: is often small, so the drive is the user's choice. */
@Composable
fun StorageCard(canMove: Boolean = true) {
    var dir by remember { mutableStateOf(Pc.dataDir) }
    var drives by remember { mutableStateOf(Pc.drives()) }
    var error by remember { mutableStateOf("") }
    GlassCard(if (canMove) Modifier.width(460.dp) else Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp).fillMaxWidth()) {
            Text("This PC", fontWeight = FontWeight.SemiBold, color = Glass.ink)
            Spacer(Modifier.height(6.dp))
            InfoRow("Windows", Pc.os)
            InfoRow("iTeam data folder", dir.absolutePath.replace("\\", "\\\u200B"))
            InfoRow("Free space there", Pc.size(dir.usableSpace))
            Spacer(Modifier.height(10.dp))
            Text("Drives (iTeam keeps chats, files and backups on the one you choose)", color = Glass.soft, fontSize = 12.sp)
            drives.forEach { (path, free) -> InfoRow(path, Pc.size(free) + " free") }
            Spacer(Modifier.height(10.dp))
            // 21 Dec 2026: the data folder can be moved after sign-in (copied, checked, then the old copy removed).
            if (!canMove) MoveDataButton()
            if (canMove) OutlinedButton({
                val chooser = JFileChooser().apply {
                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                    dialogTitle = "Choose the drive or folder for iTeam data"
                }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    val err = Pc.chooseDataDir(chooser.selectedFile as File)
                    error = err ?: ""
                    dir = Pc.dataDir
                    drives = Pc.drives()
                }
            }, Modifier.fillMaxWidth().height(42.dp), shape = RoundedCornerShape(14.dp)) { Text("Choose another drive or folder") }
            if (error.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Text(error, color = Color(0xFFD32F2F), fontSize = 13.sp) }
        }
    }
}

/** "Move iTeam data to another drive or folder": asks first, copies with progress, then starts iTeam again. */
@Composable
private fun MoveDataButton() {
    var picked by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    val used = remember { Pc.folderSize(Pc.dataDir) }
    Text("iTeam uses ${Pc.size(used)} here. You can move it to another drive or folder: iTeam copies everything, checks the copy, removes the old one and starts again.", color = Glass.soft, fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
    OutlinedButton({
        val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; dialogTitle = "Choose the drive or folder for iTeam data" }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) { picked = chooser.selectedFile; error = "" }
    }, Modifier.fillMaxWidth().height(42.dp), enabled = busy == null, shape = RoundedCornerShape(14.dp)) { Text("Move iTeam data to another drive or folder…") }
    busy?.let { Spacer(Modifier.height(6.dp)); Text(it, color = Glass.ink, fontSize = 13.sp) }
    if (error.isNotEmpty()) { Spacer(Modifier.height(6.dp)); Text(error, color = Color(0xFFD32F2F), fontSize = 13.sp) }
    picked?.let { p ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { picked = null },
            title = { Text("Move iTeam data?") },
            text = { Text("From ${Pc.dataDir.absolutePath}\nTo ${File(p, "iTeam Data").absolutePath}\n\n${Pc.size(used)} is copied and checked first; the old copy is removed only after that. iTeam closes and opens again when it is done. Don't turn the PC off while it moves.") },
            confirmButton = { androidx.compose.material3.TextButton({
                picked = null; busy = "Moving… 0%"
                bg {
                    val err = Pc.moveDataDir(p, stopWriting = { runCatching { Engine.store.flush() }; Engine.store.freeze() }) { f -> busy = "Moving… ${(f * 100).toInt()}%" }
                    if (err == null) { busy = "Done. Starting iTeam again…"; Thread.sleep(800); Pc.restart() }
                    else { busy = null; error = err; if (err.startsWith("Moving stopped")) Pc.restart() }
                }
            }) { Text("Move") } },
            dismissButton = { androidx.compose.material3.TextButton({ picked = null }) { Text("Cancel") } })
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.width(150.dp), color = Glass.soft, fontSize = 13.sp)
        Text(value, Modifier.weight(1f), color = Glass.ink, fontSize = 13.sp)
    }
}

@Composable
fun Logo(size: Int = 72) {
    // The iTeam glass logo (his icon.png, 18 Dec 2026): window icon, installer, rail, sign-in and PDFs all use it.
    val img = remember { BitmapPainter(useResource("logo.png", ::loadImageBitmap)) }
    androidx.compose.foundation.Image(img, "iTeam", Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.24f).dp)))
}
