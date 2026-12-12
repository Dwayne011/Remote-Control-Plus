package com.remotecontrolplus.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Atrium Remote's theme: the Frost look (see Frost.kt), light or dark with the phone, with
 * Material You's colours from the wallpaper. Material's own components (dialogs, sheets,
 * buttons, fields) are given the same colours, type and corners, so they match the cards.
 */
@Composable
fun AtriumRemoteTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val frost = frostColors(dark)
    SideEffect { Frost.colors = frost }
    if (Frost.colors == null) Frost.colors = frost
    val base = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val scheme = base.copy(
        primary = frost.accent,
        onPrimary = frost.onAccent,
        primaryContainer = frost.selected,
        onPrimaryContainer = frost.accent,
        secondaryContainer = frost.tile,
        onSecondaryContainer = frost.text,
        tertiaryContainer = frost.tile,
        onTertiaryContainer = frost.text,
        background = Color.Transparent,
        onBackground = frost.text,
        surface = frost.sheet,
        onSurface = frost.text,
        surfaceVariant = frost.tile,
        onSurfaceVariant = frost.textTertiary,
        surfaceContainerLowest = frost.sheet,
        surfaceContainerLow = frost.sheet,
        surfaceContainer = frost.sheet,
        surfaceContainerHigh = frost.sheet,
        surfaceContainerHighest = frost.tile,
        outline = frost.textMuted,
        outlineVariant = frost.border,
        error = frost.down,
    )
    val type = androidx.compose.material3.Typography(
        displaySmall = FrostType.display,
        headlineSmall = FrostType.titleLg,
        titleLarge = FrostType.title,
        titleMedium = FrostType.titleSm,
        titleSmall = FrostType.bodyStrong,
        bodyLarge = FrostType.input,
        bodyMedium = FrostType.body,
        bodySmall = FrostType.small,
        labelLarge = FrostType.label,
        labelMedium = FrostType.caption,
        labelSmall = FrostType.small,
    )
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(12.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(18.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )
    MaterialTheme(colorScheme = scheme, typography = type, shapes = shapes) {
        CompositionLocalProvider(LocalContentColor provides frost.text, content = content)
    }
}
