package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondhale.iteam.Conv
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Small shared pieces for the PC screens.

/** Runs [work] off the screen thread, then refreshes every screen. */
fun bg(work: () -> Unit) { Thread { runCatching(work).onFailure { Engine.status.value = it.message ?: "Something went wrong" }; Engine.tick.intValue++ }.start() }

fun day(ms: Long): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))
fun hm(ms: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))

fun chatTitle(c: Conv): String {
    if (c.title.isNotBlank()) return c.title
    if (c.id.startsWith("s_")) return "Notes to self"
    val other = Engine.sync.peerOf(c.id) ?: return "Chat"
    return Engine.store.name(other)
}

/** One number with its label, on a coloured glass tile (every module opens on these). */
@Composable
fun StatTile(label: String, value: String, color: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.16f))
        .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier).padding(14.dp)) {
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 12.sp, color = Glass.soft)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50)).background(if (selected) Glass.accent else Color.White.copy(alpha = 0.7f))
        .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (selected) Color.White else Glass.ink, fontSize = 13.sp)
    }
}

@Composable
fun Pill(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

val Green = Color(0xFF2EB872)
val Orange = Color(0xFFE8890C)
val Red = Color(0xFFD9443C)
val Blue = Color(0xFF3A7BFF)
