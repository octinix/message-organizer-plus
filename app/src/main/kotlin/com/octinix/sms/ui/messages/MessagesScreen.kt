package com.octinix.sms.ui.messages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.octinix.sms.data.SpamReport
import com.octinix.sms.ui.conversation.SpamReportDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.ui.components.SmsConversationRow
import com.octinix.sms.ui.components.SmsTabs
import com.octinix.sms.ui.components.SmsTopBar
import com.octinix.sms.ui.theme.LocalSmsDesign
import com.octinix.sms.ui.theme.TopBarVariant

private fun HomeTab.label(): Int = when (this) {
    HomeTab.PERSONAL -> R.string.tab_personal
    HomeTab.TRANSACTIONS -> R.string.tab_transactions
    HomeTab.PROMOTIONS -> R.string.tab_promotions
    HomeTab.STARRED -> R.string.tab_starred
}

private fun HomeTab.icon(): ImageVector = when (this) {
    HomeTab.PERSONAL -> Icons.Default.Person
    HomeTab.TRANSACTIONS -> Icons.Default.AccountBox
    HomeTab.PROMOTIONS -> Icons.Default.ShoppingCart
    HomeTab.STARRED -> Icons.Default.Star
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessagesScreen(
    viewModel: MessagesViewModel,
    onOpenConversation: (senderKey: String) -> Unit,
    onNewMessage: () -> Unit,
    onSearch: () -> Unit,
    onBlocked: () -> Unit,
    onSettings: () -> Unit,
    onScheduled: () -> Unit = {},
) {
    val tab by viewModel.selectedTab.collectAsState()
    val rows by viewModel.rows.collectAsState()
    val badges by viewModel.tabBadges.collectAsState()
    val counts by viewModel.counts.collectAsState()
    val unreadOnly by viewModel.unreadOnly.collectAsState()
    val progress by viewModel.importProgress.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            SmsTopBar(
                stringResource(R.string.app_name),
                onSearch = onSearch,
                actions = {
                    if (LocalSmsDesign.current.topBarVariant != TopBarVariant.SEARCH) {
                        IconButton(onClick = onSearch) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.action_search))
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (tab != HomeTab.STARRED) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_mark_all_read)) },
                                    onClick = { menuOpen = false; viewModel.markTabRead() },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_scheduled)) },
                                onClick = { menuOpen = false; onScheduled() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_blocked)) },
                                onClick = { menuOpen = false; onBlocked() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_settings)) },
                                onClick = { menuOpen = false; onSettings() },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onNewMessage) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.action_new_message))
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SmsTabs(
                tabs = HomeTab.entries,
                selected = tab,
                label = { stringResource(it.label()) },
                icon = { it.icon() },
                badge = { badges[it] ?: 0 },
                onSelect = viewModel::select,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (unreadOnly) {
                        stringResource(R.string.inbox_showing_unread, counts.unread)
                    } else {
                        stringResource(
                            R.string.inbox_summary,
                            pluralStringResource(R.plurals.inbox_conversations, counts.conversations, counts.conversations),
                            counts.unread,
                        )
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilterChip(
                    selected = unreadOnly,
                    onClick = { viewModel.setUnreadOnly(!unreadOnly) },
                    label = { Text(stringResource(R.string.inbox_unread_only)) },
                    leadingIcon = if (unreadOnly) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else {
                        null
                    },
                )
            }
            if (!progress.finished && progress.total > 0) {
                LinearProgressIndicator(
                    progress = { progress.done.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
            if (rows.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.messages_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(rows, key = { it.id }) { item ->
                        Box {
                            var open by remember { mutableStateOf(false) }
                            SmsConversationRow(
                                item,
                                onClick = { onOpenConversation(item.senderKey) },
                                onLongClick = { open = true },
                            )
                            if (tab == HomeTab.STARRED) {
                                StarredMenu(item, expanded = open, onDismiss = { open = false }, viewModel = viewModel)
                            } else {
                                ConversationMenu(item, expanded = open, onDismiss = { open = false }, viewModel = viewModel)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val MOVE_TARGETS = listOf(
    Tab.PERSONAL to R.string.tab_personal,
    Tab.TRANSACTIONS to R.string.tab_transactions,
    Tab.PROMOTIONS to R.string.tab_promotions,
)

/** The long-press menu of a starred row: the row is one message, so it can be unstarred or deleted. */
@Composable
private fun StarredMenu(item: ConversationUi, expanded: Boolean, onDismiss: () -> Unit, viewModel: MessagesViewModel) {
    var deleting by remember { mutableStateOf(false) }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text(stringResource(R.string.action_unstar)) }, onClick = { viewModel.unstar(item.id); onDismiss() })
        DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { deleting = true; onDismiss() })
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_message_title)) },
            text = { Text(stringResource(R.string.delete_cannot_undo)) },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteMessage(item.id); deleting = false }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** The long-press menu of a conversation row, with the rename and delete dialogs it opens. */
@Composable
private fun ConversationMenu(item: ConversationUi, expanded: Boolean, onDismiss: () -> Unit, viewModel: MessagesViewModel) {
    var moving by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val canReport by viewModel.canReport.collectAsState()
    var report by remember { mutableStateOf<SpamReport?>(null) }
    var reporting by remember { mutableStateOf<SpamReport?>(null) }
    LaunchedEffect(expanded, canReport) {
        report = if (expanded && canReport) viewModel.reportFor(item.senderKey) else null
    }

    DropdownMenu(expanded = expanded, onDismissRequest = { onDismiss(); moving = false }) {
        if (moving) {
            MOVE_TARGETS.forEach { (target, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = { viewModel.moveSender(item.senderKey, target); moving = false; onDismiss() },
                )
            }
        } else {
            DropdownMenuItem(
                text = { Text(stringResource(if (item.unread > 0) R.string.action_mark_read else R.string.action_mark_unread)) },
                onClick = { viewModel.toggleRead(item.senderKey); onDismiss() },
            )
            DropdownMenuItem(text = { Text(stringResource(R.string.action_move_sender)) }, onClick = { moving = true })
            DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, onClick = { renaming = true; onDismiss() })
            DropdownMenuItem(text = { Text(stringResource(R.string.action_block)) }, onClick = { viewModel.block(item.senderKey); onDismiss() })
            report?.let { r ->
                DropdownMenuItem(text = { Text(stringResource(R.string.action_report_trai)) }, onClick = { reporting = r; onDismiss() })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { deleting = true; onDismiss() })
        }
    }
    reporting?.let { r ->
        SpamReportDialog(
            report = r,
            onSend = { alsoBlock ->
                viewModel.sendReport(r, alsoBlock)
                Toast.makeText(context, R.string.report_trai_done, Toast.LENGTH_SHORT).show()
                reporting = null
            },
            onDismiss = { reporting = null },
        )
    }
    if (renaming) {
        var text by remember { mutableStateOf(item.customName.orEmpty()) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.rename_title)) },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(stringResource(R.string.rename_hint)) }) },
            confirmButton = {
                TextButton(onClick = { viewModel.rename(item.senderKey, text); renaming = false }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_conversation_title)) },
            text = { Text(stringResource(R.string.delete_cannot_undo)) },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteConversation(item.senderKey); deleting = false }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
