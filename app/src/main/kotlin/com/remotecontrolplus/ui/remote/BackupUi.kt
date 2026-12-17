package com.remotecontrolplus.ui.remote

import com.remotecontrolplus.ui.theme.dialogPanel
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.remotecontrolplus.ui.BackupState
import com.remotecontrolplus.ui.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Which backup step is in progress, started from the TV list. */
enum class BackupAction { BACKUP, RESTORE }

/**
 * Back up: choose a password, then where to save the file. Restore: choose the file, then
 * enter its password. Then a working line while it runs, and what it did.
 */
@Composable
fun BackupFlow(action: BackupAction?, viewModel: MainViewModel, onFinished: () -> Unit) {
    var password by remember(action) { mutableStateOf<CharArray?>(null) }
    var restoreUri by remember(action) { mutableStateOf<Uri?>(null) }
    val state by viewModel.backupState.collectAsStateWithLifecycle()

    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pw = password
        if (uri != null && pw != null) viewModel.writeBackup(uri, pw) else onFinished()
    }
    val openFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) restoreUri = uri else onFinished()
    }

    when {
        state !is BackupState.Idle -> BackupStatusDialog(state) { viewModel.clearBackupState(); onFinished() }
        action == BackupAction.BACKUP && password == null -> PasswordDialog(
            title = "Back up TVs and pairings",
            text = "Choose a password for the backup. You'll need it to restore. It can't be recovered if forgotten.",
            confirm = true,
            onCancel = onFinished,
        ) { pw ->
            password = pw
            val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(Date())
            saveTo.launch("atrium-remote-backup-$stamp.rcpbackup")
        }
        action == BackupAction.RESTORE && restoreUri == null -> {
            androidx.compose.runtime.LaunchedEffect(action) { openFrom.launch(arrayOf("*/*")) }
        }
        action == BackupAction.RESTORE && restoreUri != null -> PasswordDialog(
            title = "Restore from a backup",
            text = "Enter the password the backup was made with. Its TVs and pairings are added to this app; TVs already here with the same identity are replaced.",
            confirm = false,
            onCancel = onFinished,
        ) { pw -> viewModel.restoreBackup(restoreUri!!, pw) }
    }
}

@Composable
private fun PasswordDialog(title: String, text: String, confirm: Boolean, onCancel: () -> Unit, onOk: (CharArray) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val tooShort = first.length < 6
    val mismatch = confirm && second.isNotEmpty() && second != first
    val ready = !tooShort && (!confirm || second == first)
    AlertDialog(
        modifier = androidx.compose.ui.Modifier.dialogPanel(),
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = first,
                    onValueChange = { first = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = { if (confirm) Text("At least 6 characters") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (confirm) OutlinedTextField(
                    value = second,
                    onValueChange = { second = it },
                    label = { Text("Password again") },
                    singleLine = true,
                    isError = mismatch,
                    supportingText = { if (mismatch) Text("The passwords don't match") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onOk(first.toCharArray()) }, enabled = ready) { Text(if (confirm) "Choose where to save" else "Restore") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun BackupStatusDialog(state: BackupState, onClose: () -> Unit) {
    AlertDialog(
        modifier = androidx.compose.ui.Modifier.dialogPanel(),
        onDismissRequest = { if (state !is BackupState.Working) onClose() },
        title = {
            Text(
                when (state) {
                    is BackupState.Working -> "Working…"
                    is BackupState.Done -> "Done"
                    is BackupState.Failed -> "Didn't work"
                    BackupState.Idle -> ""
                },
            )
        },
        text = {
            when (state) {
                is BackupState.Working -> com.remotecontrolplus.ui.theme.WorkingLine(state.words, step = state.step, of = state.of)
                is BackupState.Done -> Text(state.message)
                is BackupState.Failed -> Text(state.message, color = MaterialTheme.colorScheme.error)
                BackupState.Idle -> Unit
            }
        },
        confirmButton = { if (state !is BackupState.Working) TextButton(onClick = onClose) { Text("OK") } },
    )
}
