package com.remotecontrolplus

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import com.remotecontrolplus.core.Diagnostics
import com.remotecontrolplus.ui.mini.MiniRemote
import com.remotecontrolplus.ui.theme.AtriumRemoteTheme

/**
 * The pop-up remote launched from the Quick Settings tile: a translucent
 * activity with a full-width card at the bottom over whatever was on
 * screen. Tap outside, swipe down, or press back to dismiss.
 */
class QuickRemoteActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val app = application as RemoteControlPlusApp
        Diagnostics.log("tile", "quick remote opened")
        app.remote.ensureConnected("quick remote")
        lifecycleScope.launch {
            app.remote.voicePairingNeeded.collect {
                android.widget.Toast.makeText(this@QuickRemoteActivity, "Open the full remote to set up Siri voice", android.widget.Toast.LENGTH_LONG).show()
            }
        }

        setContent {
            AtriumRemoteTheme {
                // Rises in from the bottom edge on smooth and leaves the same way on interactive
                // (Atrium spec 3.3); the window itself does not animate.
                val motion = com.remotecontrolplus.ui.theme.rememberPanelMotion(rise = null)
                val close: () -> Unit = { motion.leave { finish() } }
                androidx.activity.compose.BackHandler { close() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = motion.progress }
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { close() },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier
                            .then(motion.modifier)
                            .navigationBarsPadding()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { /* swallow taps so they do not dismiss */ },
                    ) {
                        MiniRemote(
                            remote = app.remote,
                            onOpenFull = {
                                startActivity(
                                    Intent(this@QuickRemoteActivity, MainActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                                )
                                close()
                            },
                            onDismiss = close,
                        )
                    }
                }
            }
        }
    }

    override fun finish() {
        super.finish()
        // The panel has already left (see setContent); no window animation on top of it.
        overridePendingTransition(0, 0)
    }

}
