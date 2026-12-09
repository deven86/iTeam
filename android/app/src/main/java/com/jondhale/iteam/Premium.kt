package com.jondhale.iteam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The Task-module look for every screen: gradient header with curved bottom, rows in curved cards. */
object ModuleLook {
    fun colors(title: String): List<Color> {
        val t = title.lowercase()
        val pair: Pair<Long, Long> = when {
            "attend" in t -> 0xFF4F46E5 to 0xFF06B6D4
            "finance" in t || "money" in t -> 0xFF0BA360 to 0xFF3CBA92
            "crm" in t || "lead" in t -> 0xFFF7971E to 0xFFFF6A88
            "societ" in t || "flat" in t -> 0xFF6A11CB to 0xFF2575FC
            "gym" in t || "train" in t -> 0xFFFF416C to 0xFFFF4B2B
            "meeting" in t -> 0xFF4776E6 to 0xFF8E54E9
            "care" in t || "health" in t -> 0xFF11998E to 0xFF38EF7D
            "doctor" in t || "prescri" in t -> 0xFF00B4DB to 0xFF0083B0
            "event" in t -> 0xFFFC466B to 0xFF3F5EFB
            "survey" in t -> 0xFF8E2DE2 to 0xFF4A00E0
            "wallet" in t -> 0xFF232526 to 0xFF414345
            "mind" in t -> 0xFF667EEA to 0xFF764BA2
            "safety" in t || "sos" in t -> 0xFFEB3349 to 0xFFF45C43
            "album" in t || "photo" in t -> 0xFFF953C6 to 0xFFB91D73
            "day" in t -> 0xFFF7B733 to 0xFFFC4A1A
            "views" in t || "mini" in t -> 0xFFFF5F6D to 0xFFFFC371
            "build" in t || "fsi" in t || "project" in t -> 0xFF1D2B64 to 0xFFF8CDDA
            "room" in t || "nearby" in t -> 0xFF7F7FD5 to 0xFF86A8E7
            "group" in t || "broadcast" in t -> 0xFF7B3FE4 to 0xFFF0567A
            else -> 0xFF7B3FE4 to 0xFFF0567A
        }
        return listOf(Color(pair.first), Color(pair.second))
    }
}

/** Gradient header with a curved bottom edge — replaces the plain top bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PremiumTopBar(title: String, onBack: (() -> Unit)?, colors: List<Color>? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val c = colors ?: ModuleLook.colors(title)
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)).background(Brush.linearGradient(c))) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            // One line always: with many buttons a long name used to break into "Sunris / e / Trader".
            TopAppBar(title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                navigationIcon = { onBack?.let { b -> IconButton(b) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } } },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, titleContentColor = Color.White,
                    navigationIconContentColor = Color.White, actionIconContentColor = Color.White))
        }
    }
}

/** Every list row sits in its own curved card (shadows Material's ListItem inside this app's package). */
@Composable
fun ListItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors? = null,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp), shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        androidx.compose.material3.ListItem(headlineContent = headlineContent, modifier = modifier, overlineContent = overlineContent,
            supportingContent = supportingContent, leadingContent = leadingContent, trailingContent = trailingContent,
            colors = colors ?: ListItemDefaults.colors(containerColor = Color.Transparent), tonalElevation = tonalElevation, shadowElevation = shadowElevation)
    }
}

/** The main action button of a screen: solid, so it stays readable over the list behind it
 *  (the see-through one let "120 bags" show through "New item"). Shadows Material's inside this app's package. */
@Composable
fun ExtendedFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    text: @Composable () -> Unit,
    containerColor: Color = Brand,
    contentColor: Color = Color.White,
) {
    androidx.compose.material3.ExtendedFloatingActionButton(text = text, icon = icon, onClick = onClick, modifier = modifier,
        shape = RoundedCornerShape(50), containerColor = containerColor, contentColor = contentColor,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp, pressedElevation = 2.dp))
}
