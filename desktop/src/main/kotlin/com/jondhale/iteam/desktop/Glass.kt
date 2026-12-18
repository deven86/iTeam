package com.jondhale.iteam.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The Prism Glass look of the iPhone app, drawn by iTeam itself so it looks the same on Windows 10 and 11. */
object Glass {
    val ink = Color(0xFF14142B)
    val soft = Color(0xFF5C5C7A)
    val accent = Color(0xFF5B5BF7)
    val colors = lightColorScheme(primary = accent, secondary = Color(0xFF00B4D8), surface = Color.White, onSurface = ink)
}

/** Soft colour pools behind everything, like the iPhone's glass theme. */
@Composable
fun GlassBackground(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xFFF1F2FB))) {
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0x665B5BF7), Color.Transparent), center = Offset(180f, 140f), radius = 700f)))
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0x5500B4D8), Color.Transparent), center = Offset(1500f, 300f), radius = 800f)))
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0x44F472B6), Color.Transparent), center = Offset(900f, 1200f), radius = 800f)))
        content()
    }
}

/** A frosted card: see-through white with a bright edge. */
@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(modifier.clip(shape).background(Color.White.copy(alpha = 0.62f)).border(1.dp, Color.White.copy(alpha = 0.9f), shape)) { content() }
}
