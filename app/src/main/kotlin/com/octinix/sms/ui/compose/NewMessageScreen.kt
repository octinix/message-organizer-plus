package com.octinix.sms.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.octinix.sms.ui.components.SmsTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.octinix.sms.ui.conversation.ExactAlarmDialog
import com.octinix.sms.ui.conversation.ScheduleSheet
import com.octinix.sms.ui.conversation.SendButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.data.initials
import com.octinix.sms.ui.common.Avatar
import com.octinix.sms.ui.common.SimPicker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewMessageScreen(
    viewModel: NewMessageViewModel,
    onBack: () -> Unit,
    onOpenConversation: (senderKey: String, body: String) -> Unit,
    onSent: () -> Unit,
    askExact: Boolean = false,
    onExactAsked: () -> Unit = {},
) {
    val context = LocalContext.current
    val error by viewModel.error.collectAsState()
    var scheduling by remember { mutableStateOf(false) }
    var explainExact by remember { mutableStateOf(false) }
    LaunchedEffect(error) {
        error?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show(); viewModel.clearError() }
    }
    val recipients by viewModel.recipients.collectAsState()
    val query by viewModel.query.collectAsState()
    val suggestions by viewModel.suggestions.collectAsState()
    val body by viewModel.body.collectAsState()
    val sending by viewModel.sending.collectAsState()
    val selectedSim by viewModel.selectedSim.collectAsState()

    Scaffold(
        topBar = {
            SmsTopBar(stringResource(R.string.action_new_message), onBack = onBack)
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SimPicker(viewModel.sims, selectedSim, viewModel::selectSim)
                    OutlinedTextField(
                        value = body,
                        onValueChange = viewModel::setBody,
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.composer_hint)) },
                        maxLines = 5,
                    )
                    if (recipients.size == 1) {
                        // One recipient: carry on in their conversation, which has the SIM picker.
                        IconButton(onClick = { onOpenConversation(recipients.first().key, body.trim()) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(R.string.action_next))
                        }
                    } else {
                        SendButton(
                            enabled = body.isNotBlank() && recipients.isNotEmpty() && !sending,
                            onClick = { viewModel.send(onSent) },
                            onLongClick = { scheduling = true },
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (scheduling) {
            ScheduleSheet(
                onDismiss = { scheduling = false },
                onPick = { at ->
                    scheduling = false
                    viewModel.schedule(at) {
                        Toast.makeText(context, R.string.sched_scheduled, Toast.LENGTH_SHORT).show()
                        if (askExact) explainExact = true else onSent()
                    }
                },
            )
        }
        if (explainExact) ExactAlarmDialog(onAnswered = { explainExact = false; onExactAsked(); onSent() })
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (recipients.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    recipients.forEach { r ->
                        InputChip(
                            selected = false,
                            onClick = { viewModel.remove(r) },
                            label = { Text(r.label, maxLines = 1) },
                            trailingIcon = { Text(stringResource(R.string.remove_recipient_mark)) },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::setQuery,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                label = { Text(stringResource(R.string.recipient_label)) },
                supportingText = if (recipients.isEmpty()) ({ Text(stringResource(R.string.recipient_needed)) }) else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { viewModel.commitQuery() }),
            )
            LazyColumn(Modifier.fillMaxWidth()) {
                items(suggestions, key = { it.name + it.number }) { contact ->
                    Row(
                        Modifier.fillMaxWidth().clickable { viewModel.addContact(contact) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Avatar(contact.number, initials(contact.name), photoUri = contact.photoUri)
                        Column {
                            Text(contact.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(contact.number, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
