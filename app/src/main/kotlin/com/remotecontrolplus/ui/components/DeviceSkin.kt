package com.remotecontrolplus.ui.components

import androidx.compose.ui.graphics.vector.ImageVector
import com.remotecontrolplus.core.DeviceType

/**
 * Per-device glyphs so the remote resembles the one the device shipped with:
 * the Siri Remote's chevron and TV button, Samsung's return arrow, and
 * Google Home's arrow and house for everything Google.
 */
data class DeviceSkin(
    val backIcon: ImageVector,
    val backLabel: String,
    val homeIcon: ImageVector,
    val homeLabel: String,
    val assistantLabel: String = "Assistant",
)

fun DeviceType.skin(): DeviceSkin = when (this) {
    DeviceType.APPLE_TV -> DeviceSkin(com.remotecontrolplus.ui.theme.FrostIcons.ChevronLeft, "Back", com.remotecontrolplus.ui.theme.FrostIcons.Tv, "TV", "Siri")
    DeviceType.SAMSUNG -> DeviceSkin(com.remotecontrolplus.ui.theme.FrostIcons.Return, "Return", com.remotecontrolplus.ui.theme.FrostIcons.Home, "Home")
    else -> DeviceSkin(com.remotecontrolplus.ui.theme.FrostIcons.Back, "Back", com.remotecontrolplus.ui.theme.FrostIcons.Home, "Home")
}
