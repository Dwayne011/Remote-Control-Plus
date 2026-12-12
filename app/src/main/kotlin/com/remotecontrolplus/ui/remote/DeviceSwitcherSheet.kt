package com.remotecontrolplus.ui.remote

import com.remotecontrolplus.ui.theme.dialogPanel
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.remotecontrolplus.core.Haptics
import com.remotecontrolplus.core.TvDevice
import com.remotecontrolplus.ui.components.icon

/** The "which TV am I controlling" picker, as a Material 3 modal bottom sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceSwitcherSheet(
    devices: List<TvDevice>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onForget: (String) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
    onBackup: () -> Unit = {},
    onRestore: () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState()
    var confirmForget by remember { mutableStateOf<TvDevice?>(null) }
    var renaming by remember { mutableStateOf<TvDevice?>(null) }

    val frost = com.remotecontrolplus.ui.theme.Frost.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = com.remotecontrolplus.ui.theme.FrostShapes.sheet,
        containerColor = frost.sheet,
    ) {
        Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            Overline("YOUR TVS")
            devices.forEachIndexed { index, device ->
                val selected = device.id == selectedId
                if (index > 0 && !selected && devices[index - 1].id != selectedId) Hairline()
                FrostRow(
                    icon = device.type.icon(),
                    title = device.name,
                    caption = device.type.label,
                    selected = selected,
                    onClick = { onSelect(device.id) },
                ) {
                    IconButton(onClick = { Haptics.click(); renaming = device }) {
                        Icon(com.remotecontrolplus.ui.theme.FrostIcons.Edit, contentDescription = "Rename ${device.name}", tint = frost.textMuted, modifier = Modifier.size(18.dp))
                    }
                    if (selected) {
                        Box(
                            Modifier.padding(horizontal = 16.dp).size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(frost.accent)
                                .semantics { contentDescription = "Selected" },
                        )
                    } else {
                        IconButton(onClick = { Haptics.click(); confirmForget = device }) {
                            Icon(com.remotecontrolplus.ui.theme.FrostIcons.Trash, contentDescription = "Forget ${device.name}", tint = frost.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Overline("MORE")
            FrostRow(com.remotecontrolplus.ui.theme.FrostIcons.Plus, "Add a TV", null, false, { Haptics.click(); onAdd() }) { Chevron() }
            Hairline()
            FrostRow(com.remotecontrolplus.ui.theme.FrostIcons.Backup, "Back up TVs and pairings", null, false, { Haptics.click(); onBackup() }) { Chevron() }
            Hairline()
            FrostRow(com.remotecontrolplus.ui.theme.FrostIcons.Restore, "Restore from a backup", null, false, { Haptics.click(); onRestore() }) { Chevron() }
        }
    }

    renaming?.let { device ->
        var name by remember(device.id) { mutableStateOf(device.name) }
        AlertDialog(
            modifier = androidx.compose.ui.Modifier.dialogPanel(),
            onDismissRequest = { renaming = null },
            title = { Text("Rename TV") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onRename(device.id, name.trim()); renaming = null },
                    enabled = name.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }

    confirmForget?.let { device ->
        AlertDialog(
            modifier = androidx.compose.ui.Modifier.dialogPanel(),
            onDismissRequest = { confirmForget = null },
            title = { Text("Forget ${device.name}?") },
            text = { Text("Its pairing will be removed. You can find and pair it again later.") },
            confirmButton = {
                TextButton(onClick = { onForget(device.id); confirmForget = null }) { Text("Forget") }
            },
            dismissButton = { TextButton(onClick = { confirmForget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Overline(text: String) {
    Text(
        text,
        style = com.remotecontrolplus.ui.theme.FrostType.overline,
        color = com.remotecontrolplus.ui.theme.Frost.current.accent,
        modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 6.dp),
    )
}

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(1.dp).background(com.remotecontrolplus.ui.theme.Frost.current.divider))
}

@Composable
private fun Chevron() {
    Icon(
        com.remotecontrolplus.ui.theme.FrostIcons.ChevronRight,
        contentDescription = null,
        tint = com.remotecontrolplus.ui.theme.Frost.current.textMuted,
        modifier = Modifier.padding(end = 10.dp).size(16.dp),
    )
}

/** The launcher's row: a 38 dp icon tile, title and caption, then trailing controls; the chosen one highlighted. */
@Composable
private fun FrostRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    caption: String?,
    selected: Boolean,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    val frost = com.remotecontrolplus.ui.theme.Frost.current
    val shape = com.remotecontrolplus.ui.theme.FrostShapes.inner
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape)
            .then(if (selected) Modifier.background(frost.selected).border(1.dp, frost.selectedBorder, shape) else Modifier)
            .clickable(onClick = onClick).padding(start = 10.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Box(Modifier.size(38.dp).clip(com.remotecontrolplus.ui.theme.FrostShapes.icon).background(frost.tile), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = if (selected) frost.accent else frost.textSecondary, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = com.remotecontrolplus.ui.theme.FrostType.bodyStrong, color = frost.text, maxLines = 1)
            if (caption != null) Text(caption, style = com.remotecontrolplus.ui.theme.FrostType.small, color = frost.textTertiary)
        }
        trailing()
    }
}
