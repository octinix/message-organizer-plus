package com.octinix.sms.ui.conversation

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.octinix.sms.core.classify.Tab
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import com.octinix.sms.ui.components.SmsTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.core.classify.Money
import com.octinix.sms.data.SpamReport
import com.octinix.sms.data.db.ScheduledMessage
import com.octinix.sms.core.text.LinkSpan
import com.octinix.sms.core.text.LinkType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(viewModel: ConversationViewModel, onBack: () -> Unit, initialBody: String? = null, focusUid: String? = null, showBalance: Boolean = true, quickReplies: List<String> = emptyList(), askExact: Boolean = false, onExactAsked: () -> Unit = {}) {
    val context = LocalContext.current
    val items by viewModel.items.collectAsState()
    val title by viewModel.title.collectAsState()
    val showAll by viewModel.showAll.collectAsState()
    val selectedSim by viewModel.selectedSim.collectAsState()
    val balances by viewModel.balances.collectAsState()
    val scheduled by viewModel.scheduledRows.collectAsState()
    val error by viewModel.error.collectAsState()
    var openScheduled by remember { mutableStateOf<ScheduledMessage?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(error) {
        error?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show(); viewModel.clearError() }
    }

    // A search hit opens the list at its message once; after that, new messages scroll to the end as usual.
    var focusPending by rememberSaveable { mutableStateOf(focusUid != null) }
    LaunchedEffect(items.size, scheduled.size) {
        if (items.isEmpty() && scheduled.isEmpty()) return@LaunchedEffect
        val target = if (focusPending) items.indexOfFirst { it is ConversationItem.Bubble && it.uid == focusUid } else -1
        focusPending = false
        listState.scrollToItem(if (target >= 0) target else items.size + scheduled.size - 1)
    }

    Scaffold(
        topBar = {
            SmsTopBar(
                title,
                onBack = onBack,
                actions = {
                    if (viewModel.hasTabFilter) {
                        Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.show_all_messages), style = MaterialTheme.typography.labelMedium)
                            Switch(checked = showAll, onCheckedChange = { viewModel.toggleShowAll() }, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (viewModel.canReply) {
                Composer(viewModel.sims, selectedSim, viewModel::selectSim, viewModel::send, initialText = initialBody.orEmpty(), quickReplies = quickReplies,
                    onSchedule = viewModel::schedule, askExact = askExact, onExactAsked = onExactAsked,
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxWidth()) {
        if (showBalance && balances.isNotEmpty()) BalanceStrip(balances)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
            items(items, key = { if (it is ConversationItem.Bubble) it.uid else "day:" + (it as ConversationItem.DateHeader).label }) { item ->
                when (item) {
                    is ConversationItem.DateHeader -> Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(item.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    is ConversationItem.Bubble -> Box {
                        var menuOpen by remember { mutableStateOf(false) }
                        MessageBubble(
                            bubble = item,
                            onLink = { openLink(context, it) },
                            onCopyOtp = { viewModel.copyOtp(item.uid) },
                            onRetry = { viewModel.retry(item.uid) },
                            onLongClick = { menuOpen = true },
                        )
                        MessageMenu(item, menuOpen, { menuOpen = false }, viewModel)
                    }
                }
            }
            items(scheduled, key = { "sched:" + it.id }) { row ->
                ScheduledBubble(row, onClick = { openScheduled = row })
            }
        }
        }
    }
    openScheduled?.let { row ->
        ScheduledActionsDialog(
            row = row,
            onEdit = { body, at -> viewModel.editScheduled(row.id, body, at) },
            onSendNow = { viewModel.sendScheduledNow(row.id) },
            onCancel = { viewModel.cancelScheduled(row.id) },
            onDismiss = { openScheduled = null },
        )
    }
}

@Composable
private fun BalanceStrip(balances: List<AccountBalance>) {
    val dayFormat = remember { DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        for (b in balances) {
            val day = dayFormat.format(Instant.ofEpochMilli(b.date).atZone(ZoneId.systemDefault()))
            val amount = Money.formatInr(b.balance)
            Text(
                if (b.last4 == null) stringResource(R.string.chat_balance_line_no_account, amount, day)
                else stringResource(R.string.chat_balance_line, amount, b.last4, day),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MessageMenu(bubble: ConversationItem.Bubble, expanded: Boolean, onDismiss: () -> Unit, viewModel: ConversationViewModel) {
    val context = LocalContext.current
    var moving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val canReport by viewModel.canReport.collectAsState()
    var report by remember { mutableStateOf<SpamReport?>(null) }
    var reporting by remember { mutableStateOf<SpamReport?>(null) }
    LaunchedEffect(expanded, canReport) {
        report = if (expanded && canReport && !bubble.outgoing) viewModel.reportFor(bubble.uid) else null
    }
    val targets = listOf(
        Tab.PERSONAL to R.string.tab_personal,
        Tab.TRANSACTIONS to R.string.tab_transactions,
        Tab.PROMOTIONS to R.string.tab_promotions,
    ).filter { (tab, _) -> tab != bubble.tab && (tab != Tab.PROMOTIONS || bubble.canMoveToPromotions) }

    DropdownMenu(expanded = expanded, onDismissRequest = { onDismiss(); moving = false }) {
        if (moving) {
            targets.forEach { (tab, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = { viewModel.moveMessage(bubble.uid, tab); moving = false; onDismiss() },
                )
            }
        } else {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_copy)) },
                onClick = {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Message", bubble.body))
                    Toast.makeText(context, R.string.message_copied, Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (bubble.starred) R.string.action_unstar else R.string.action_star)) },
                onClick = { viewModel.toggleStar(bubble.uid, !bubble.starred); onDismiss() },
            )
            if (targets.isNotEmpty()) {
                DropdownMenuItem(text = { Text(stringResource(R.string.action_move_to_tab)) }, onClick = { moving = true })
            }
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
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_message_title)) },
            text = { Text(stringResource(R.string.delete_cannot_undo)) },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteMessage(bubble.uid); deleting = false }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private fun openLink(context: Context, span: LinkSpan) {
    when (span.type) {
        LinkType.URL -> launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(span.value)))
        LinkType.PHONE -> launch(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + span.value)))
        LinkType.AMOUNT -> {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Amount", span.value))
            Toast.makeText(context, R.string.amount_copied, Toast.LENGTH_SHORT).show()
        }
    }
}

private fun launch(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
    }
}
