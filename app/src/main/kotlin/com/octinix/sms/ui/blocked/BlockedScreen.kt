package com.octinix.sms.ui.blocked

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.octinix.sms.R
import com.octinix.sms.ui.components.SmsConversationRow
import com.octinix.sms.ui.components.SmsTopBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedScreen(viewModel: BlockedViewModel, onBack: () -> Unit, onOpenConversation: (senderKey: String) -> Unit) {
    val rows by viewModel.rows.collectAsState()
    Scaffold(
        topBar = {
            SmsTopBar(stringResource(R.string.menu_blocked), onBack = onBack)
        },
    ) { padding ->
        if (rows.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.blocked_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(rows, key = { it.id }) { item ->
                    SmsConversationRow(
                        item,
                        onClick = { onOpenConversation(item.senderKey) },
                        trailing = {
                            TextButton(onClick = { viewModel.unblock(item.senderKey) }) { Text(stringResource(R.string.action_unblock)) }
                        },
                    )
                }
            }
        }
    }
}
