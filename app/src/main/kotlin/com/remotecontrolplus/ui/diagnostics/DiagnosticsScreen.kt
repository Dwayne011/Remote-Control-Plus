package com.remotecontrolplus.ui.diagnostics

import com.remotecontrolplus.ui.theme.animateScrollToEnd
import com.remotecontrolplus.ui.theme.frost
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.remotecontrolplus.core.Diagnostics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The diagnostics log, with a share action so it can be sent as text. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val all by Diagnostics.entries.collectAsStateWithLifecycle()
    var wire by rememberSaveable { mutableStateOf(false) }
    val entries = if (wire) all else all.filterNot(Diagnostics::isWireDetail)
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) listState.animateScrollToEnd(entries.size - 1)
    }

    val frost = com.remotecontrolplus.ui.theme.Frost.current
    fun share() {
        // Shared as a text file: long logs pasted as text get cut off.
        val text = Diagnostics.export(includeWire = wire)
        val send = runCatching {
            val dir = java.io.File(context.cacheDir, "logs").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.UK).format(java.util.Date())
            val file = java.io.File(dir, "atrium-remote-log-$stamp.txt").apply { writeText(text) }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Atrium Remote diagnostics")
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newRawUri("log", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }.getOrElse {
            Diagnostics.log("app", "could not write the log file; sharing as text", it)
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Atrium Remote diagnostics")
                putExtra(Intent.EXTRA_TEXT, text)
            }
        }
        context.startActivity(Intent.createChooser(send, "Share diagnostics"))
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    scrolledContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
                title = { Text("Diagnostics", style = com.remotecontrolplus.ui.theme.FrostType.title) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(com.remotecontrolplus.ui.theme.FrostIcons.Back, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { Diagnostics.clear() }) {
                        Icon(com.remotecontrolplus.ui.theme.FrostIcons.Trash, contentDescription = "Clear log")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp).padding(bottom = 12.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            // Wire detail: a row with the launcher's switch, in its own card.
            androidx.compose.foundation.layout.Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().frost()
                    .clickable { wire = !wire }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(38.dp).clip(com.remotecontrolplus.ui.theme.FrostShapes.icon).background(frost.tile),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) { Icon(com.remotecontrolplus.ui.theme.FrostIcons.Bug, contentDescription = null, tint = frost.textSecondary, modifier = Modifier.size(18.dp)) }
                Text("Wire detail", style = com.remotecontrolplus.ui.theme.FrostType.bodyStrong, modifier = Modifier.weight(1f))
                com.remotecontrolplus.ui.theme.FrostToggle(checked = wire, onChange = { wire = it })
            }

            androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxWidth().frost()) {
                if (entries.isEmpty()) {
                    Text(
                        "Nothing logged yet. Scan for TVs, pair or press a button, then come back here.",
                        modifier = Modifier.padding(20.dp),
                        color = frost.textTertiary,
                    )
                } else LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    itemsIndexed(entries) { _, e ->
                        Column(Modifier.padding(vertical = 4.dp)) {
                            Text(
                                "${fmt.format(Date(e.time))}  ${e.tag}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (e.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                            Text(e.message, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = frost.textSecondary)
                            e.error?.let {
                                Text(
                                    it.lineSequence().take(4).joinToString("\n"),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            androidx.compose.material3.Button(
                onClick = { share() },
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(com.remotecontrolplus.ui.theme.FrostIcons.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                Text("Share log", style = com.remotecontrolplus.ui.theme.FrostType.bodyStrong)
            }
        }
    }
}
