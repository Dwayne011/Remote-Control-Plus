package com.remotecontrolplus.ui.components

import androidx.compose.ui.graphics.vector.ImageVector
import com.remotecontrolplus.core.DeviceType

fun DeviceType.icon(): ImageVector = when (this) {
    DeviceType.SAMSUNG -> com.remotecontrolplus.ui.theme.FrostIcons.Tv
    DeviceType.LG -> com.remotecontrolplus.ui.theme.FrostIcons.Tv
    DeviceType.ROKU -> com.remotecontrolplus.ui.theme.FrostIcons.Tv
    DeviceType.APPLE_TV -> com.remotecontrolplus.ui.theme.FrostIcons.Tv
    DeviceType.GOOGLE_TV -> com.remotecontrolplus.ui.theme.FrostIcons.Tv
    DeviceType.CHROMECAST -> com.remotecontrolplus.ui.theme.FrostIcons.Cast
}
