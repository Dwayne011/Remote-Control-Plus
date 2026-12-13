package com.remotecontrolplus.ui.components

import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.remotecontrolplus.data.RemoteManager

/**
 * Hold to talk. The first press asks for microphone access; after that,
 * holding streams the phone microphone (Google TV) or holds Siri (Apple TV)
 * until the finger lifts.
 */
@Composable
fun AssistantButton(
    remote: RemoteManager,
    label: String,
    enabled: Boolean,
    listening: Boolean,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var askedForMic by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) remote.message("Microphone allowed. Hold the button and speak.")
        else remote.message("Without the microphone the button only opens the assistant on the TV")
    }
    // Listening switches on the quick spring: tapped and held often.
    val container by androidx.compose.animation.animateColorAsState(
        if (listening) MaterialTheme.colorScheme.primary else com.remotecontrolplus.ui.theme.Frost.current.selected,
        com.remotecontrolplus.ui.theme.AtriumMotion.snappy(),
        label = "assistant",
    )
    val content by androidx.compose.animation.animateColorAsState(
        when {
            listening -> MaterialTheme.colorScheme.onPrimary
            enabled -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        com.remotecontrolplus.ui.theme.AtriumMotion.snappy(),
        label = "assistant content",
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(container)
            .border(1.dp, if (listening) androidx.compose.ui.graphics.Color.Transparent else com.remotecontrolplus.ui.theme.Frost.current.selectedBorder, shape)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (!granted && !askedForMic && remote.wantsMicrophone()) {
                        askedForMic = true
                        permission.launch(Manifest.permission.RECORD_AUDIO)
                        return@detectTapGestures
                    }
                    remote.assistantPressed(micAllowed = granted)
                    tryAwaitRelease()
                    remote.assistantReleased()
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(com.remotecontrolplus.ui.theme.FrostIcons.Mic, contentDescription = if (listening) "Listening" else "Hold to talk to $label", tint = content, modifier = Modifier.size(18.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
            Text(label, color = content, style = com.remotecontrolplus.ui.theme.FrostType.label, maxLines = 1)
        }
    }
}
