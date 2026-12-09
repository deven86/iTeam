package com.jondhale.iteam

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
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

// MARK: - Forms: every add / edit box in the app

/** Where a button sits inside a form sheet: the main action is drawn solid, the rest stay quiet. */
internal enum class SheetSlot { None, Confirm, Dismiss }
internal val LocalSheetSlot = compositionLocalOf { SheetSlot.None }

/** True inside a form sheet: text boxes there fill the width and sit on a soft tint. */
internal val LocalInSheet = compositionLocalOf { false }

/** Every form and question in the app: a sheet that slides up from the bottom edge, with a bold title, the fields,
 *  and the main action as a solid button (shadows Material's AlertDialog inside this app's package, so all the old
 *  small centre boxes became sheets without touching them one by one).
 *  The window covers the screen and the sheet keeps itself above the keyboard and the system bars: with a wide
 *  dialog Android does not do that by itself (seen in the emulator: "Save" sat behind the keyboard). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    Dialog(onDismissRequest, DialogProperties(dismissOnBackPress = properties.dismissOnBackPress, dismissOnClickOutside = false,
        securePolicy = properties.securePolicy, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.run { setWindowAnimations(R.style.SheetAnimation); setDimAmount(0.42f) } }
        // The way in: rises from the bottom edge and fades in (its size is fixed from the first frame, so nothing jumps).
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(260, easing = FastOutSlowInEasing)) }
        val outside = remember { MutableInteractionSource() }
        CompositionLocalProvider(LocalSheetSlot provides SheetSlot.None, LocalInSheet provides true) {
            // A tap on the dimmed part closes the sheet, as a tap outside a dialog did.
            Box(Modifier.fillMaxSize().clickable(interactionSource = outside, indication = null, enabled = properties.dismissOnClickOutside, onClick = onDismissRequest)
                .systemBarsPadding().imePadding(), contentAlignment = Alignment.BottomCenter) {
                Surface(modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 8.dp).widthIn(max = 640.dp)
                    .graphicsLayer { translationY = (1f - rise.value) * size.height * 0.45f; alpha = rise.value }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},      // taps on the sheet stay on the sheet
                    shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 0.dp, shadowElevation = 10.dp) {
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 14.dp)) {
                        Box(Modifier.align(Alignment.CenterHorizontally).size(width = 38.dp, height = 4.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), CircleShape))
                        if (icon != null) Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp)) {
                            CompositionLocalProvider(LocalContentColor provides Brand) { icon() }
                        }
                        if (title != null) Box(Modifier.padding(top = 14.dp, bottom = if (text != null) 10.dp else 16.dp)) {
                            ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) { title() }
                        }
                        if (text != null) Box(Modifier.weight(1f, fill = false).padding(top = if (title == null) 14.dp else 0.dp, bottom = 14.dp)) {
                            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                                ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() }
                            }
                        }
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalArrangement = Arrangement.Center) {
                            if (dismissButton != null) CompositionLocalProvider(LocalSheetSlot provides SheetSlot.Dismiss) { dismissButton() }
                            CompositionLocalProvider(LocalSheetSlot provides SheetSlot.Confirm) { confirmButton() }
                        }
                    }
                }
            }
        }
    }
}

/** A text button; as the main action of a form sheet it is drawn solid so the eye finds "Save" at once. */
@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalSheetSlot.current == SheetSlot.Confirm) {
        CompositionLocalProvider(LocalSheetSlot provides SheetSlot.None) {
            Button(onClick, modifier.heightIn(min = 46.dp), enabled, RoundedCornerShape(50),
                ButtonDefaults.buttonColors(containerColor = Brand, contentColor = Color.White), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                interactionSource = interactionSource, content = content)
        }
    } else androidx.compose.material3.TextButton(onClick, if (LocalSheetSlot.current == SheetSlot.Dismiss) modifier.heightIn(min = 46.dp) else modifier,
        enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)
}

/** "Cancel" or "Close" as the only button of a sheet: quiet, never the solid main button. */
@Composable
fun PlainButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    androidx.compose.material3.TextButton(onClick, modifier.heightIn(min = 46.dp), enabled, content = content)
}

/** The main action of a form sheet when it removes something: solid red. */
@Composable
fun DangerButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    CompositionLocalProvider(LocalSheetSlot provides SheetSlot.None) {
        Button(onClick, modifier.heightIn(min = 46.dp), enabled, RoundedCornerShape(50),
            ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp), content = content)
    }
}

/** Every text box in the app: a soft rounded box with its label inside and a brand-coloured ring while typing
 *  (shadows Material's outlined box inside this app's package). */
@Composable
fun OutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape? = null,
    colors: TextFieldColors? = null,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val box = shape ?: RoundedCornerShape(16.dp)
    val inSheet = LocalInSheet.current
    // On a page the box is white with a hairline (it must show on the grey page and inside a white card alike);
    // in a sheet it is a soft tint. While typing: a brand-coloured ring.
    val ring by animateColorAsState(when { isError -> MaterialTheme.colorScheme.error; focused -> Brand; inSheet -> Color.Transparent; else -> MaterialTheme.colorScheme.outlineVariant },
        tween(180), label = "ring")
    val soft = if (inSheet) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.055f) else MaterialTheme.colorScheme.surfaceContainerHigh
    // In a sheet a box with no width of its own fills the sheet (the old small dialogs were exactly as wide as a box).
    TextField(value, onValueChange, (if (inSheet) modifier.fillMaxWidth() else modifier).border(if (focused || isError) 1.5.dp else 1.dp, ring, box), enabled, readOnly, textStyle, label, placeholder, leadingIcon, trailingIcon,
        prefix, suffix, supportingText, isError, visualTransformation, keyboardOptions, keyboardActions, singleLine, maxLines, minLines, source, box,
        colors ?: TextFieldDefaults.colors(focusedContainerColor = if (inSheet) Brand.copy(alpha = 0.06f) else soft, unfocusedContainerColor = soft, disabledContainerColor = soft.copy(alpha = 0.5f),
            errorContainerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.06f),
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent,
            focusedLabelColor = Brand, cursorColor = Brand))
}
