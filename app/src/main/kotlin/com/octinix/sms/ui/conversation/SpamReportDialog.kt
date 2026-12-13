package com.octinix.sms.ui.conversation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.data.SpamReport

/** Preview of the complaint sent to 1909, with the choice to also block the sender. */
@Composable
fun SpamReportDialog(report: SpamReport, onSend: (alsoBlock: Boolean) -> Unit, onDismiss: () -> Unit) {
    var alsoBlock by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_trai_title)) },
        text = {
            Column {
                Text(
                    if (report.simLabel != null) stringResource(R.string.report_trai_sends_from, report.simLabel) else stringResource(R.string.report_trai_sends),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    report.text,
                    modifier = Modifier.padding(vertical = 12.dp).heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = alsoBlock, onCheckedChange = { alsoBlock = it })
                    Text(stringResource(R.string.report_trai_also_block))
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSend(alsoBlock) }) { Text(stringResource(R.string.action_send)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
