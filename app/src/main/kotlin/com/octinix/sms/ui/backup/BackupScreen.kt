package com.octinix.sms.ui.backup

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.data.AutoBackupInterval
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.ui.components.SmsTopBar
import com.octinix.sms.data.backup.BackupFailure
import com.octinix.sms.data.backup.BackupFiles
import com.octinix.sms.data.backup.BackupRunner
import com.octinix.sms.data.backup.BackupState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun AutoBackupInterval.label(): Int = when (this) {
    AutoBackupInterval.OFF -> R.string.backup_auto_off
    AutoBackupInterval.DAILY -> R.string.backup_auto_daily
    AutoBackupInterval.WEEKLY -> R.string.backup_auto_weekly
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(runner: BackupRunner, settings: SettingsStore, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by runner.state.collectAsState()
    val interval by settings.autoBackupInterval.collectAsState(initial = AutoBackupInterval.OFF)
    val folderUri by settings.backupFolderUri.collectAsState(initial = null)
    val lastAt by settings.lastAutoBackupAt.collectAsState(initial = null)
    val lastResult by settings.lastAutoBackupResult.collectAsState(initial = null)
    var pickingInterval by rememberSaveable { mutableStateOf(false) }
    var pendingRestore by rememberSaveable { mutableStateOf<Uri?>(null) }
    var needFolderFirst by rememberSaveable { mutableStateOf(false) }
    // The interval chosen while no folder is set; saved only once a folder is, so cancelling keeps the old one.
    var pendingInterval by rememberSaveable { mutableStateOf<AutoBackupInterval?>(null) }
    var folderDenied by rememberSaveable { mutableStateOf(false) }
    var resumeCount by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeCount++ }
    val running = state is BackupState.Running

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) runner.startExport(uri)
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestore = uri
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(uri, flags)
            } catch (e: SecurityException) {
                folderDenied = true
                pendingInterval = null
                return@rememberLauncherForActivityResult
            }
            folderDenied = false
            val old = folderUri?.let(Uri::parse)
            if (old != null && old != uri) {
                try {
                    context.contentResolver.releasePersistableUriPermission(old, flags)
                } catch (e: SecurityException) {
                    // Already gone.
                }
            }
            val chosen = pendingInterval
            pendingInterval = null
            scope.launch {
                settings.setBackupFolderUri(uri.toString())
                if (chosen != null) settings.setAutoBackupInterval(chosen)
            }
        } else {
            pendingInterval = null
        }
    }

    val folder = folderUri?.let(Uri::parse)
    val folderLost by produceState(false, folderUri, resumeCount) {
        value = withContext(Dispatchers.IO) {
            folder != null && context.contentResolver.persistedUriPermissions.none {
                it.uri == folder && it.isReadPermission && it.isWritePermission
            }
        }
    }

    Scaffold(
        topBar = {
            SmsTopBar(stringResource(R.string.backup_title), onBack = onBack)
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            StatusBlock(state, onDismiss = runner::dismiss)
            Text(
                stringResource(R.string.backup_google_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            )
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !running) { createLauncher.launch(BackupFiles.fileName(System.currentTimeMillis())) }.padding(16.dp),
            ) { RowText(stringResource(R.string.backup_now), stringResource(R.string.backup_now_note), enabled = !running) }
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !running) { openLauncher.launch(RESTORE_TYPES) }.padding(16.dp),
            ) { RowText(stringResource(R.string.backup_restore), stringResource(R.string.backup_restore_note), enabled = !running) }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().clickable { pickingInterval = true }.padding(16.dp)) {
                RowText(
                    stringResource(R.string.backup_auto_title),
                    stringResource(R.string.backup_auto_summary, stringResource(interval.label()), stringResource(R.string.backup_auto_note)),
                )
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().clickable { folderLauncher.launch(null) }.padding(16.dp)) {
                RowText(
                    stringResource(R.string.backup_folder_choose),
                    when {
                        folderDenied -> stringResource(R.string.backup_folder_denied)
                        folderLost -> stringResource(R.string.backup_folder_lost)
                        folder != null -> Uri.decode(folder.lastPathSegment.orEmpty())
                        else -> stringResource(R.string.backup_folder_none)
                    },
                    error = folderLost || folderDenied,
                )
            }
            HorizontalDivider()
            val at = lastAt
            Row(Modifier.fillMaxWidth().padding(16.dp)) {
                RowText(
                    stringResource(R.string.backup_last_title),
                    if (at == null) {
                        stringResource(R.string.backup_last_never)
                    } else {
                        stringResource(
                            R.string.backup_last_value,
                            DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH),
                            lastResult.orEmpty(),
                        )
                    },
                    error = folderLost,
                )
            }
        }
    }

    pendingRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = { Text(stringResource(R.string.backup_restore_confirm_body)) },
            confirmButton = {
                TextButton(onClick = { runner.startRestore(uri); pendingRestore = null }) {
                    Text(stringResource(R.string.backup_restore_confirm_button))
                }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (needFolderFirst) {
        AlertDialog(
            onDismissRequest = { needFolderFirst = false; pendingInterval = null },
            title = { Text(stringResource(R.string.backup_folder_first_title)) },
            text = { Text(stringResource(R.string.backup_folder_first_body)) },
            confirmButton = {
                TextButton(onClick = { needFolderFirst = false; folderLauncher.launch(null) }) {
                    Text(stringResource(R.string.backup_folder_first_button))
                }
            },
            dismissButton = { TextButton(onClick = { needFolderFirst = false; pendingInterval = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (pickingInterval) {
        AlertDialog(
            onDismissRequest = { pickingInterval = false },
            title = { Text(stringResource(R.string.backup_auto_title)) },
            text = {
                Column {
                    AutoBackupInterval.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().selectable(
                                selected = option == interval,
                                role = Role.RadioButton,
                                onClick = {
                                    pickingInterval = false
                                    if (option != AutoBackupInterval.OFF && folder == null) {
                                        pendingInterval = option
                                        needFolderFirst = true
                                    } else {
                                        scope.launch { settings.setAutoBackupInterval(option) }
                                    }
                                },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option == interval, onClick = null)
                            Text(stringResource(option.label()), Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickingInterval = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

internal fun BackupFailure.messageRes(): Int = when (this) {
    BackupFailure.FOLDER_LOST -> R.string.backup_reason_folder_lost
    BackupFailure.NO_SPACE -> R.string.backup_reason_no_space
    BackupFailure.FILE_REFUSED -> R.string.backup_reason_refused
    BackupFailure.NOT_A_BACKUP -> R.string.backup_reason_not_backup
    BackupFailure.NOT_DEFAULT -> R.string.backup_reason_not_default
    BackupFailure.DAMAGED -> R.string.backup_reason_damaged
    BackupFailure.NO_MESSAGES -> R.string.backup_reason_no_messages
    BackupFailure.NO_PERMISSION -> R.string.backup_reason_no_permission
    BackupFailure.GENERIC -> R.string.backup_reason_generic
}

private val RESTORE_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "text/xml", "application/xml", "application/octet-stream")

@Composable
private fun StatusBlock(state: BackupState, onDismiss: () -> Unit) {
    when (state) {
        BackupState.Idle -> Unit
        is BackupState.Running -> Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(stringResource(if (state.restoring) R.string.backup_running_restore else R.string.backup_running_export))
            if (state.total > 0) {
                LinearProgressIndicator(progress = { state.done.toFloat() / state.total }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Text(stringResource(R.string.backup_progress, state.done, state.total), style = MaterialTheme.typography.bodySmall)
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        is BackupState.Exported -> Result(stringResource(R.string.backup_exported, state.messages), onDismiss)
        is BackupState.Restored -> Result(
            stringResource(R.string.backup_restored, state.result.added, state.result.skipped, state.result.failed),
            onDismiss,
        )
        is BackupState.Failed -> Result(
            stringResource(
                R.string.backup_failed_with_reason,
                stringResource(if (state.restoring) R.string.backup_failed_restore else R.string.backup_failed_export),
                stringResource(state.reason.messageRes()),
            ),
            onDismiss,
            error = true,
        )
    }
    if (state != BackupState.Idle) HorizontalDivider()
}

@Composable
private fun Result(text: String, onDismiss: () -> Unit, error: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            Modifier.weight(1f),
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.backup_dismiss)) }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.RowText(title: String, subtitle: String, enabled: Boolean = true, error: Boolean = false) {
    Column(Modifier.weight(1f)) {
        val alpha = if (enabled) 1f else 0.5f
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
        )
    }
}
