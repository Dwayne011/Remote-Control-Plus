package com.remotecontrolplus.ui.discover

import com.remotecontrolplus.ui.theme.frost
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.remotecontrolplus.ui.MainViewModel
import com.remotecontrolplus.ui.PairingUiState
import com.remotecontrolplus.ui.components.PairingDialog
import com.remotecontrolplus.ui.components.icon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
) {
    val discovered by viewModel.discovered.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val saved by viewModel.devices.collectAsStateWithLifecycle()
    val pairing by viewModel.pairing.collectAsStateWithLifecycle()
    val pairingDevice by viewModel.pairingDevice.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.startScan() }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    scrolledContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
                title = { Text("Find TVs", style = com.remotecontrolplus.ui.theme.FrostType.title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(com.remotecontrolplus.ui.theme.FrostIcons.Back, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.startScan() }, enabled = !scanning) {
                        Icon(com.remotecontrolplus.ui.theme.FrostIcons.Refresh, contentDescription = "Scan again")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (scanning) {
                com.remotecontrolplus.ui.theme.WorkingLine(
                    words = "Looking on your Wi-Fi for Samsung, LG, Roku, Apple TV, Google TV and Chromecast devices" +
                        if (discovered.isEmpty()) "…" else " · ${discovered.size} found so far",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else {
                Text(
                    "Make sure the TV is on and on the same Wi-Fi, then scan again if it is missing.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            if (discovered.isEmpty() && !scanning) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("No TVs found", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    FilledTonalButton(onClick = { viewModel.startScan() }) { Text("Scan again") }
                }
            }
            if (discovered.isNotEmpty()) LazyColumn(
                Modifier.padding(horizontal = 14.dp).frost(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 10.dp),
            ) {
                items(discovered, key = { it.id }) { device ->
                    val alreadySaved = saved.any { it.id == device.id }
                    ListItem(
                        modifier = Modifier.animateItem(
                            fadeInSpec = com.remotecontrolplus.ui.theme.AtriumMotion.smooth(),
                            placementSpec = com.remotecontrolplus.ui.theme.AtriumMotion.snappy(),
                            fadeOutSpec = com.remotecontrolplus.ui.theme.AtriumMotion.interactive(),
                        ).clickable(enabled = !alreadySaved) { viewModel.addDevice(device) },
                        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        headlineContent = { Text(device.name) },
                        supportingContent = {
                            Text(device.type.label)
                        },
                        leadingContent = { Icon(device.type.icon(), contentDescription = null) },
                        trailingContent = {
                            if (alreadySaved) {
                                Icon(com.remotecontrolplus.ui.theme.FrostIcons.Check, contentDescription = "Already added", tint = MaterialTheme.colorScheme.primary)
                            } else {
                                FilledTonalButton(onClick = { viewModel.addDevice(device) }) { Text("Add") }
                            }
                        },
                    )
                }
            }
        }
    }

    val pd = pairingDevice
    if (pd != null && pairing != PairingUiState.Idle) {
        PairingDialog(
            device = pd,
            state = pairing,
            onSubmitPin = viewModel::submitPin,
            onRetry = viewModel::retryPairing,
            onDismiss = {
                val done = pairing == PairingUiState.Done
                viewModel.cancelPairing()
                if (done) onBack()
            },
        )
    }
}
