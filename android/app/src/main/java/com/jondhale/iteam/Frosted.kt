package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Apple-like "frosted glass": soft colour washes behind, see-through light cards with a hairline border on top. */
private val darkNow: Boolean @Composable get() = MaterialTheme.colorScheme.background.let { (it.red + it.green + it.blue) / 3f < 0.5f }

fun Modifier.frostedBackdrop(): Modifier = composed {
    val dark = darkNow
    val base = MaterialTheme.colorScheme.background
    val a = if (dark) 0.16f else 0.10f
    this.background(base)
        .background(Brush.radialGradient(listOf(LookState.primary.copy(alpha = a), Color.Transparent), center = Offset(0f, 0f), radius = 1100f))
        .background(Brush.radialGradient(listOf(LookState.secondary.copy(alpha = a), Color.Transparent), center = Offset(1400f, 900f), radius = 1200f))
}

fun Modifier.frostedCard(corner: Int, shape: Shape = RoundedCornerShape(corner.dp), border: Boolean = true): Modifier = composed {
    val dark = darkNow
    val design = designNow
    val fill = if (LookState.design == "loom") loomNow.card else if (design != null) design.card else if (dark) Color(0xFF1C1C1E).copy(alpha = 0.92f) else Color.White.copy(alpha = 0.94f)
    val edge = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    var m = this.clip(shape).background(fill, shape)
    if (border) m = m.border(0.75.dp, edge, shape)
    m
}

fun Modifier.frostedCircle(): Modifier = frostedCard(0, CircleShape)
