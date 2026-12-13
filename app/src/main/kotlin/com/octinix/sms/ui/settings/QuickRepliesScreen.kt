package com.octinix.sms.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.ui.components.SmsTopBar
import kotlinx.coroutines.launch

private const val MAX_LEN = 100

/** The index being edited, -1 for a new entry, null when no dialog is open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickRepliesScreen(settings: SettingsStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val replies by settings.quickReplies.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Int?>(null) }

    fun save(list: List<String>) {
        scope.launch { settings.setQuickReplies(list) }
    }

    Scaffold(
        topBar = {
            SmsTopBar(
                stringResource(R.string.settings_quick_replies),
                onBack = onBack,
                actions = {
                    IconButton(onClick = { editing = -1 }) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.quick_replies_add))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (replies.isEmpty()) {
                Text(
                    stringResource(R.string.quick_replies_empty),
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LazyColumn {
                itemsIndexed(replies) { i, text ->
                    Row(
                        Modifier.fillMaxWidth().clickable { editing = i }.padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text, Modifier.weight(1f).padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                        IconButton(
                            enabled = i > 0,
                            onClick = { save(replies.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) },
                        ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.quick_replies_move_up)) }
                        IconButton(
                            enabled = i < replies.lastIndex,
                            onClick = { save(replies.toMutableList().also { it.add(i + 1, it.removeAt(i)) }) },
                        ) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.quick_replies_move_down)) }
                        IconButton(onClick = { save(replies.filterIndexed { j, _ -> j != i }) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.quick_replies_remove))
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    editing?.let { index ->
        var draft by remember(index) { mutableStateOf(replies.getOrNull(index).orEmpty()) }
        val clean = draft.trim()
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (index < 0) R.string.quick_replies_new else R.string.quick_replies_edit)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(MAX_LEN) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = clean.isNotEmpty(),
                    onClick = {
                        save(if (index < 0) replies + clean else replies.toMutableList().also { it[index] = clean })
                        editing = null
                    },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
