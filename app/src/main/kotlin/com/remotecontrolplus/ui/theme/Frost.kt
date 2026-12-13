package com.remotecontrolplus.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/*
 * The Atrium "Frost" look, copied from Atrium Launcher's settings (pixel-launcher-plus,
 * glance/src/main/java/com/ataglanceplus/ui/Frost.kt) until the apps share one design library.
 * Drawn over the wallpaper with a veil; see-through cards with a hairline; Material You colours,
 * light or dark with the phone; Google Sans where the phone has it.
 */

/** The look's colours for the phone's theme now. */
@Immutable
data class FrostColors(
    val dark: Boolean,
    val accent: Color,
    val onAccent: Color,
    /** The cards' see-through fill. */
    val fill: Color,
    /** Sheets and dialogs: the panel colour, almost solid, so what is behind does not show through. */
    val sheet: Color,
    val border: Color,
    val divider: Color,
    /** Over the wallpaper, under everything. */
    val veil: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textMuted: Color,
    /** A row's icon tile, and the fill of small controls. */
    val tile: Color,
    val trackOff: Color,
    val thumbOff: Color,
    val up: Color,
    val down: Color,
) {
    val selected: Color get() = accent.copy(alpha = if (dark) 0.18f else 0.14f)
    val selectedBorder: Color get() = accent.copy(alpha = 0.40f)
}

/** The colours in use, set by [AtriumRemoteTheme], for code that draws outside a composable. */
object Frost {
    var colors by mutableStateOf<FrostColors?>(null)
    val current: FrostColors get() = colors ?: error("No AtriumRemoteTheme")
}

@Composable
fun frostColors(dark: Boolean): FrostColors {
    @Composable fun c(id: Int) = colorResource(id)
    return if (dark) FrostColors(
        dark = true,
        accent = c(android.R.color.system_accent1_200), onAccent = c(android.R.color.system_accent1_800),
        fill = c(android.R.color.system_neutral1_900).copy(alpha = 0.80f),
        sheet = c(android.R.color.system_neutral1_900).copy(alpha = 0.97f),
        border = Color.White.copy(alpha = 0.10f), divider = Color.White.copy(alpha = 0.06f),
        veil = Color(0xFF06080F).copy(alpha = 0.35f),
        text = c(android.R.color.system_neutral1_50), textSecondary = c(android.R.color.system_neutral1_100),
        textTertiary = c(android.R.color.system_neutral2_300), textMuted = c(android.R.color.system_neutral2_400),
        tile = Color.White.copy(alpha = 0.10f), trackOff = Color.White.copy(alpha = 0.18f), thumbOff = c(android.R.color.system_neutral2_300),
        up = Color(0xFFC8F0D8), down = Color(0xFFFFD9DD),
    ) else FrostColors(
        dark = false,
        accent = c(android.R.color.system_accent1_600), onAccent = Color.White,
        fill = c(android.R.color.system_neutral1_10).copy(alpha = 0.86f),
        sheet = c(android.R.color.system_neutral1_10).copy(alpha = 0.97f),
        border = Color.Black.copy(alpha = 0.08f), divider = Color.Black.copy(alpha = 0.07f),
        veil = Color.White.copy(alpha = 0.30f),
        text = c(android.R.color.system_neutral1_900), textSecondary = c(android.R.color.system_neutral1_800),
        textTertiary = c(android.R.color.system_neutral2_600), textMuted = c(android.R.color.system_neutral2_500),
        tile = c(android.R.color.system_accent1_100).copy(alpha = 0.55f), trackOff = Color.Black.copy(alpha = 0.16f), thumbOff = Color.White,
        up = Color(0xFF1E7A46), down = Color(0xFFB3261E),
    )
}

/** Google Sans where the phone has it (Pixel), the system sans elsewhere. */
val FrostFont: FontFamily = runCatching {
    FontFamily(
        Font(DeviceFontFamilyName("google-sans"), FontWeight.Normal),
        Font(DeviceFontFamilyName("google-sans-medium"), FontWeight.SemiBold),
        Font(DeviceFontFamilyName("google-sans-medium"), FontWeight.Bold),
        Font(DeviceFontFamilyName("google-sans-bold"), FontWeight.ExtraBold),
    )
}.getOrDefault(FontFamily.Default)

/** The launcher's type styles. */
object FrostType {
    val display = TextStyle(fontFamily = FrostFont, fontSize = 36.sp, fontWeight = FontWeight.SemiBold, lineHeight = 43.sp)
    val titleLg = TextStyle(fontFamily = FrostFont, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 31.sp)
    val title = TextStyle(fontFamily = FrostFont, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 26.sp)
    val titleSm = TextStyle(fontFamily = FrostFont, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 22.sp)
    val bodyStrong = TextStyle(fontFamily = FrostFont, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 18.sp)
    val body = TextStyle(fontFamily = FrostFont, fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 18.sp)
    val input = TextStyle(fontFamily = FrostFont, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
    val label = TextStyle(fontFamily = FrostFont, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 18.sp)
    val caption = TextStyle(fontFamily = FrostFont, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 15.sp)
    val small = TextStyle(fontFamily = FrostFont, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp)
    /** Section labels: written in capitals by the caller. */
    val overline = TextStyle(fontFamily = FrostFont, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 14.sp, letterSpacing = 0.06.em)
}

object FrostShapes {
    val card = RoundedCornerShape(28.dp)
    val inner = RoundedCornerShape(18.dp)
    val icon = RoundedCornerShape(12.dp)
    val tile = RoundedCornerShape(14.dp)
    val sheet = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
    val pill = CircleShape
}

/** The frost material: see-through fill and a 1 dp hairline, in [shape]. */
fun Modifier.frost(shape: Shape = FrostShapes.card, fill: Color = Frost.current.fill): Modifier =
    clip(shape).background(fill).border(1.dp, Frost.current.border, shape)

/** The wallpaper (shown through the window) under the look's veil. */
@Composable
fun FrostBackdrop(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Frost.current.veil), content = content)
}

/** The launcher's switch: 40 × 22 dp track, 16 dp thumb 3 dp in, on in the accent colour. */
@Composable
fun FrostToggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val frost = Frost.current
    val track by animateColorAsState(if (checked) frost.accent else frost.trackOff, AtriumMotion.snappy(), label = "track")
    val thumb by animateColorAsState(if (checked) frost.onAccent else frost.thumbOff, AtriumMotion.snappy(), label = "thumb")
    val x by animateDpAsState(if (checked) 21.dp else 3.dp, AtriumMotion.snappy(), label = "x")
    Box(
        Modifier.size(width = 40.dp, height = 22.dp).background(track, CircleShape)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange),
    ) {
        Box(
            Modifier.offset { IntOffset(x.roundToPx(), 3.dp.roundToPx()) }.size(16.dp).background(thumb, CircleShape)
                .then(if (!frost.dark && !checked) Modifier.border(1.dp, Color.Black.copy(alpha = 0.10f), CircleShape) else Modifier),
        )
    }
}

/**
 * The launcher's line icons (24-unit grid, 2 dp lines, round ends), as ImageVectors so any
 * Icon() can draw them in its tint. The first group is the launcher's own set; the second is
 * drawn to match for controls the set has no icon for.
 */
object FrostIcons {
    private fun line(name: String, path: String): ImageVector {
        val nodes = PathParser().parsePathString(path).toNodes()
        val width = if (path.contains("h.01")) 3f else 2f
        return ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(nodes, stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            .build()
    }

    // From the launcher.
    val ChevronLeft = line("ChevronLeft", "M15 6l-6 6 6 6")
    val ChevronRight = line("ChevronRight", "M9 6l6 6-6 6")
    val Close = line("Close", "M6 6l12 12 M18 6L6 18")
    val Home = line("Home", "M4 11l8-7 8 7v9H4z M10 20v-6h4v6")
    val Refresh = line("Refresh", "M4 12a8 8 0 0 1 14-5.3 M20 12a8 8 0 0 1-14 5.3 M18 3v4h-4 M6 21v-4h4")
    val Plus = line("Plus", "M12 5v14 M5 12h14")
    val Share = line("Share", "M12 15V3 M7 8l5-5 5 5 M5 13v7h14v-7")
    val Play = line("Play", "M7 5l12 7-12 7z")
    val Check = line("Check", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M8 12l3 3 5-6")
    val Trash = line("Trash", "M5 7h14 M9 7V4h6v3 M7 7l1 13h8l1-13")
    val Bug = line("Bug", "M8 8h8v9a4 4 0 0 1-8 0z M12 4v4 M4 12h4 M16 12h4 M5 18l3-2 M19 18l-3-2")
    val Down = line("Down", "M12 4v14 M6 12l6 6 6-6")

    // Drawn to match.
    val Back = line("Back", "M20 12H5 M11 6l-6 6 6 6")
    val ExpandMore = line("ExpandMore", "M6 9l6 6 6-6")
    val ArrowUp = line("ArrowUp", "M6 15l6-6 6 6")
    val ArrowDown = line("ArrowDown", "M6 9l6 6 6-6")
    val ArrowLeft = line("ArrowLeft", "M15 6l-6 6 6 6")
    val ArrowRight = line("ArrowRight", "M9 6l6 6-6 6")
    val Power = line("Power", "M12 3v9 M7 6.5a8 8 0 1 0 10 0")
    val Pause = line("Pause", "M8 5v14 M16 5v14")
    val PlayPause = line("PlayPause", "M4 6l9 6-9 6z M16 6v12 M20 6v12")
    val Previous = line("Previous", "M6 5v14 M19 5l-9 7 9 7z")
    val Next = line("Next", "M18 5v14 M5 5l9 7-9 7z")
    val Mute = line("Mute", "M4 9h4l5-4v14l-5-4H4z M17 9l4 6 M21 9l-4 6")
    val VolumeDown = line("VolumeDown", "M4 9h4l5-4v14l-5-4H4z M17 12h4")
    val VolumeUp = line("VolumeUp", "M4 9h4l5-4v14l-5-4H4z M17 12h4 M19 10v4")
    val Minus = line("Minus", "M5 12h14")
    val Mic = line("Mic", "M9 4h6v9a3 3 0 0 1-6 0z M5 11a7 7 0 0 0 14 0 M12 18v3")
    val Keyboard = line("Keyboard", "M3 7h18v11H3z M7 11h.01 M11 11h.01 M15 11h.01 M8 15h8")
    val Send = line("Send", "M4 12l16-8-6 16-3-7z M11 13l9-9")
    val Return = line("Return", "M19 5v7H6 M10 8l-4 4 4 4")
    val Tv = line("Tv", "M3 6h18v11H3z M8 21h8 M12 17v4")
    val Cast = line("Cast", "M3 9V6h18v12h-6 M3 13a5 5 0 0 1 5 5 M3 17a1 1 0 0 1 1 1")
    val Edit = line("Edit", "M14.5 5.5l4 4L9 19H5v-4z")
    val Backup = line("Backup", "M12 19V9 M8 13l4-4 4 4 M7 19H6a4 4 0 0 1-.5-8A6 6 0 0 1 17 9.5a4.5 4.5 0 0 1 1 8.9")
    val Restore = line("Restore", "M4 12a8 8 0 1 0 2.3-5.7 M4 4v4h4 M12 8v4l3 2")
    val Expand = line("Expand", "M14 4h6v6 M10 20H4v-6 M20 4l-7 7 M4 20l7-7")
    val Swipe = line("Swipe", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z")
    val Dpad = line("Dpad", "M9 3h6v6h6v6h-6v6H9v-6H3V9h6z")
}
