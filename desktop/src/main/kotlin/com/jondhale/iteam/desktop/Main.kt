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
import java.io.File
import javax.swing.JFileChooser

// iTeam for Windows — step 1 (18 Dec 2026): the app installs, opens and shows the glass look.
// Sign-in, chats and modules come in the next steps (design/windows.md).

fun main() = application {
    val state = rememberWindowState(size = DpSize(1100.dp, 740.dp))
    val icon = remember { BitmapPainter(useResource("icon.png", ::loadImageBitmap)) }
    Window(onCloseRequest = ::exitApplication, title = "iTeam", state = state, icon = icon) {
        MaterialTheme(colorScheme = Glass.colors) { Welcome() }
    }
}

@Composable
fun Welcome() {
    var note by remember { mutableStateOf("") }
    GlassBackground {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            GlassCard(Modifier.width(460.dp)) {
                Column(Modifier.padding(28.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Logo()
                    Spacer(Modifier.height(14.dp))
                    Text("iTeam Chat", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Glass.ink)
                    Text("for Windows", fontSize = 15.sp, color = Glass.soft)
                    Spacer(Modifier.height(22.dp))
                    Button({ note = "Google sign-in arrives in the next build." }, Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp)) {
                        Text("Continue with Google")
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton({ note = "Apple sign-in arrives after Google sign-in." }, Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp)) {
                        Text("Continue with Apple")
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton({ note = "Kiosk mode arrives with Attendance." }, Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp)) {
                        Text("Use this PC as a kiosk")
                    }
                    if (note.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Text(note, color = Glass.accent, fontSize = 14.sp, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("Test build ${Pc.version}. Sign-in and chats come in the next builds.",
                        color = Glass.soft, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.height(16.dp))
            StorageCard()
        }
    }
}

/** Where iTeam keeps its data. C: is often small, so the drive is the user's choice. */
@Composable
private fun StorageCard() {
    var dir by remember { mutableStateOf(Pc.dataDir) }
    var drives by remember { mutableStateOf(Pc.drives()) }
    var error by remember { mutableStateOf("") }
    GlassCard(Modifier.width(460.dp)) {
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
            OutlinedButton({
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

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.width(150.dp), color = Glass.soft, fontSize = 13.sp)
        Text(value, Modifier.weight(1f), color = Glass.ink, fontSize = 13.sp)
    }
}

@Composable
private fun Logo() {
    Box(Modifier.size(72.dp).clip(RoundedCornerShape(20.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF5B5BF7), Color(0xFF00B4D8))))
        .border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
        Text("iT", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
    }
}
