package com.octinix.sms.ui.reminders

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.octinix.sms.R
import com.octinix.sms.core.reminder.ReminderKind
import com.octinix.sms.core.reminder.ReminderStatus
import com.octinix.sms.data.TxOrigin
import com.octinix.sms.data.reminder.ReminderItem
import com.octinix.sms.ui.components.SmsCard
import java.time.LocalDate

private fun kindIcon(item: ReminderItem): ImageVector = when (item.reminder?.kind) {
    ReminderKind.BILL -> Icons.Default.AccountBox
    ReminderKind.TRAIN -> Icons.Default.LocationOn
    ReminderKind.DELIVERY -> Icons.Default.ShoppingCart
    ReminderKind.PLAN_EXPIRY -> Icons.Default.DateRange
    ReminderKind.FASTAG_LOW -> Icons.Default.Warning
    null -> Icons.Default.Notifications
}

private fun launch(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.rem_no_app, Toast.LENGTH_SHORT).show()
    }
}

class ReminderActions(
    val onMarkPaid: (ReminderItem) -> Unit,
    val onSnooze: (ReminderItem) -> Unit,
    val onDismiss: (ReminderItem) -> Unit,
    val onMarkDone: (ReminderItem) -> Unit,
    val onRestore: (ReminderItem) -> Unit,
    val onDelete: (ReminderItem) -> Unit,
    val onOpenMessage: (TxOrigin) -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderCard(item: ReminderItem, history: Boolean, actions: ReminderActions, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val chip = ReminderText.dueChip(item, LocalDate.now(), context)
    val chipColor: Color = when {
        history || item.snoozeUntil != null -> scheme.onSurfaceVariant
        item.effectiveStatus == ReminderStatus.OVERDUE -> scheme.error
        item.effectiveStatus == ReminderStatus.DUE_TODAY -> scheme.primary
        else -> scheme.onSurfaceVariant
    }
    val r = item.reminder
    SmsCard(modifier = modifier) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(kindIcon(item), contentDescription = null, tint = scheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(ReminderText.title(item, context), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val detail = ReminderText.detail(item, context)
                    if (detail.isNotEmpty()) {
                        Text(detail, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (chip.isNotEmpty()) Text(chip, style = MaterialTheme.typography.labelMedium, color = chipColor)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!history) {
                    r?.payLink?.let { link ->
                        TextButton({ launch(context, Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                            Text(stringResource(R.string.rem_pay_now))
                        }
                    }
                    if (r?.kind == ReminderKind.BILL) {
                        TextButton({ actions.onMarkPaid(item) }) { Text(stringResource(R.string.rem_mark_paid)) }
                    }
                    if (item.manual != null) {
                        TextButton({ actions.onMarkDone(item) }) { Text(stringResource(R.string.rem_mark_done)) }
                    }
                    TextButton({ actions.onSnooze(item) }) { Text(stringResource(R.string.rem_snooze_day)) }
                    if (r != null) TextButton({ actions.onDismiss(item) }) { Text(stringResource(R.string.rem_dismiss)) }
                }
                item.origin?.let { o -> TextButton({ actions.onOpenMessage(o) }) { Text(stringResource(R.string.rem_open_message)) } }
                if (r?.kind == ReminderKind.TRAIN) {
                    r.train?.train?.let { train ->
                        TextButton({ launch(context, Intent(Intent.ACTION_VIEW, TravelLinks.trainStatusUri(train)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                            Text(stringResource(R.string.rem_train_status))
                        }
                    }
                    TextButton({ launch(context, TravelLinks.cabIntent(context)) }) { Text(stringResource(R.string.rem_book_cab)) }
                }
                if (history) {
                    if (r != null) TextButton({ actions.onRestore(item) }) { Text(stringResource(R.string.rem_restore)) }
                    if (item.manual != null) TextButton({ actions.onDelete(item) }) { Text(stringResource(R.string.rem_delete)) }
                }
            }
        }
    }
}
