package com.octinix.sms.ui.conversation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.octinix.sms.R
import com.octinix.sms.data.ScheduledRepository
import com.octinix.sms.data.db.ScheduledMessage
import com.octinix.sms.ui.theme.LocalSmsDark
import com.octinix.sms.ui.theme.LocalSmsDesign
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** "Scheduled for Tue 9:00 am", or "Not sent: was due Tue 9:00 am" when the time was missed. */
@Composable
fun scheduleLabel(row: ScheduledMessage): String {
    val whenText = formatSchedule(row.sendAt, System.currentTimeMillis())
    return stringResource(if (row.state == ScheduledRepository.STATE_MISSED) R.string.sched_bubble_missed else R.string.sched_bubble_waiting, whenText)
}

/** A waiting or missed message at the bottom of a chat: outgoing style, dimmed. */
@Composable
fun ScheduledBubble(row: ScheduledMessage, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val design = LocalSmsDesign.current
    val dark = LocalSmsDark.current
    val missed = row.state == ScheduledRepository.STATE_MISSED
    Column(modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp), horizontalAlignment = Alignment.End) {
        Surface(
            shape = RoundedCornerShape(design.bubbleRadius),
            color = design.bubbleOut(dark),
            contentColor = design.onBubbleOut(dark),
            modifier = Modifier.widthIn(max = 320.dp).alpha(0.65f).clickable(onClick = onClick),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(row.body, style = MaterialTheme.typography.bodyLarge)
                Text(
                    scheduleLabel(row),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (missed) androidx.compose.ui.text.font.FontWeight.Bold else null,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}

/** Edit (text and time), Send now and Cancel for one scheduled message. [onEdit] gets the new text and epoch ms. */
@Composable
fun ScheduledActionsDialog(
    row: ScheduledMessage,
    onEdit: (String, Long) -> Unit,
    onSendNow: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    var body by remember { mutableStateOf(row.body) }
    var at by remember { mutableStateOf(row.sendAt) }
    var picking by remember { mutableStateOf(false) }

    if (!editing) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(scheduleLabel(row)) },
            text = { Text(row.body) },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton({ editing = true }) { Text(stringResource(R.string.sched_edit)) }
                    TextButton({ onSendNow(); onDismiss() }) { Text(stringResource(R.string.sched_send_now)) }
                    TextButton({ onCancel(); onDismiss() }) { Text(stringResource(R.string.sched_cancel)) }
                }
            },
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.sched_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(body, { body = it }, modifier = Modifier.fillMaxWidth(), maxLines = 5)
                    OutlinedButton({ picking = true }, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.sched_bubble_waiting, formatSchedule(at, System.currentTimeMillis())))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = body.isNotBlank(),
                    onClick = {
                        if (at > System.currentTimeMillis()) { onEdit(body.trim(), at); onDismiss() }
                        else Toast.makeText(context, R.string.sched_past_error, Toast.LENGTH_SHORT).show()
                    },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        )
        if (picking) {
            val start = LocalDateTime.ofInstant(Instant.ofEpochMilli(maxOf(at, System.currentTimeMillis())), ZoneId.systemDefault())
            DateTimePicker(
                initial = start,
                onDismiss = { picking = false },
                onPicked = { at = it; picking = false },
                onPast = { Toast.makeText(context, R.string.sched_past_error, Toast.LENGTH_SHORT).show() },
            )
        }
    }
}
