package com.jondhale.iteam

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Gym & Training: steps, weight and workouts from Health Connect, and saving my own gym sessions as workouts. */
@Composable
fun HealthConnectCard(app: AppState) {
    val ctx = LocalContext.current
    val state = remember { runCatching { HealthLink.state(ctx) }.getOrDefault("none") }
    var granted by remember { mutableStateOf<Set<String>>(emptySet()) }
    var sum by remember { mutableStateOf<HealthLink.Summary?>(null) }
    var write by remember { mutableStateOf(app.store.prefBool("hc.write", true)) }
    var refresh by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { g -> granted = g; refresh++ }
    LaunchedEffect(refresh) {
        if (state == "ready") {
            granted = withContext(Dispatchers.IO) { HealthLink.granted(ctx) }
            if (granted.isNotEmpty()) sum = withContext(Dispatchers.IO) { runCatching { HealthLink.summary(ctx) }.getOrNull() }
        }
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text("❤️ " + tr("Health Connect"), fontWeight = FontWeight.Bold)
            Text(tr("Steps, weight and workouts from Google Fit, Samsung Health, Fitbit and watch apps — read on this phone only."),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                state == "none" -> Text(tr("This phone doesn't have Health Connect."), Modifier.padding(top = 6.dp))
                state == "update" -> {
                    Text(tr("Install or update Health Connect from the Play Store first."), Modifier.padding(top = 6.dp))
                    TextButton({ runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))) } }) { Text(tr("Open Play Store")) }
                }
                granted.isEmpty() -> Button({ runCatching { ask.launch(HealthLink.perms) } }, Modifier.padding(top = 6.dp)) { Text(tr("Connect")) }
                else -> {
                    val s = sum
                    if (s == null) Text(tr("Reading…"), Modifier.padding(top = 6.dp))
                    else {
                        Text("👟 ${"%,d".format(s.stepsToday)} " + tr("steps today") + " · ${"%,d".format(s.steps7)} " + tr("in 7 days"), Modifier.padding(top = 6.dp))
                        s.weightKg?.let { kg -> Text("⚖️ ${"%.1f".format(kg)} kg" + (s.weightAt?.let { " · " + dateText(it) } ?: "")) }
                        s.workouts.take(3).forEach { (at, title, min) -> Text("🏋️ ${dateText(at)} · $title · $min min", fontSize = 13.sp) }
                        if (s.workouts.isEmpty()) Text(tr("No workouts in the last 14 days."), fontSize = 13.sp)
                    }
                    Row(Modifier.padding(top = 6.dp)) {
                        Text(tr("Save my own gym sessions as workouts"), Modifier.weight(1f).padding(top = 12.dp), fontSize = 13.sp)
                        Switch(write, { write = it; app.store.setPref("hc.write", it) })
                    }
                }
            }
        }
    }
}
