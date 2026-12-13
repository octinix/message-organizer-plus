package com.octinix.sms.ui.scheduled

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.data.db.ScheduledMessage
import com.octinix.sms.ui.components.SmsTopBar
import com.octinix.sms.ui.conversation.ScheduledActionsDialog
import com.octinix.sms.ui.conversation.scheduleLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduledScreen(vm: ScheduledViewModel, onBack: () -> Unit) {
    val rows by vm.rows.collectAsState()
    val error by vm.error.collectAsState()
    val context = LocalContext.current
    var open by remember { mutableStateOf<ScheduledMessage?>(null) }

    LaunchedEffect(error) {
        error?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show(); vm.clearError() }
    }

    Scaffold(topBar = { SmsTopBar(stringResource(R.string.menu_scheduled), onBack = onBack) }) { padding ->
        if (rows.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.sched_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(rows, key = { it.message.id }) { row ->
                    Column(Modifier.fillMaxWidth().clickable { open = row.message }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(row.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(row.message.body, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                        Text(
                            scheduleLabel(row.message),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    open?.let { m ->
        ScheduledActionsDialog(
            row = m,
            onEdit = { body, at -> vm.edit(m.id, body, at) },
            onSendNow = { vm.sendNow(m.id) },
            onCancel = { vm.cancel(m.id) },
            onDismiss = { open = null },
        )
    }
}
