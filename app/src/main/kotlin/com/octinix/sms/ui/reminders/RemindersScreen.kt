package com.octinix.sms.ui.reminders

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.octinix.sms.R
import com.octinix.sms.data.TxOrigin
import com.octinix.sms.data.reminder.ReminderItem
import com.octinix.sms.ui.components.SmsTabs
import com.octinix.sms.ui.components.SmsTopBar

private enum class RemindersTab { UPCOMING, HISTORY }

private fun exactAlarmsBlocked(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 31 &&
        !(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

@Composable
fun RemindersScreen(vm: RemindersViewModel, onOpenMessage: (TxOrigin) -> Unit) {
    val data by vm.data.collectAsState()
    var tab by remember { mutableStateOf(RemindersTab.UPCOMING) }
    var adding by remember { mutableStateOf(false) }
    val context = LocalContext.current

    // Re-check on resume so the banner goes away once the user allows it.
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val blocked = remember(tick) { exactAlarmsBlocked(context) }

    val actions = remember(vm, onOpenMessage) {
        ReminderActions(vm::markPaid.asUnit(), vm::snoozeOneDay.asUnit(), vm::dismiss.asUnit(), vm::markManualDone.asUnit(), vm::restore.asUnit(), vm::deleteManual.asUnit(), onOpenMessage)
    }

    Scaffold(
        topBar = { SmsTopBar(title = stringResource(R.string.nav_reminders)) },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.rem_add))
            }
        },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (blocked) ExactAlarmBanner(context)
            SmsTabs(
                tabs = RemindersTab.entries,
                selected = tab,
                label = { stringResource(if (it == RemindersTab.UPCOMING) R.string.rem_tab_upcoming else R.string.rem_tab_history) },
                icon = { if (it == RemindersTab.UPCOMING) Icons.Default.Notifications else Icons.Default.DateRange },
                badge = { if (it == RemindersTab.UPCOMING) data?.upcoming?.size ?: 0 else 0 },
                onSelect = { tab = it },
            )
            val history = tab == RemindersTab.HISTORY
            val list = data?.let { if (history) it.history else it.upcoming }
            when {
                list == null -> Unit
                list.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(if (history) R.string.rem_empty_history else R.string.rem_empty_upcoming),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(list, key = { itemKey(it) }) { ReminderCard(it, history, actions) }
                }
            }
        }
    }

    if (adding) {
        ManualReminderDialog(
            onDismiss = { adding = false },
            onAdd = { title, at, note -> vm.addManual(title, at, note); adding = false },
        )
    }
}

private fun itemKey(i: ReminderItem): String = i.reminder?.key ?: "manual:${i.manual?.id}"

private fun <T> ((T) -> Any?).asUnit(): (T) -> Unit = { this(it) }

@Composable
private fun ExactAlarmBanner(context: Context) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.rem_exact_banner), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton({
                if (Build.VERSION.SDK_INT >= 31) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }) { Text(stringResource(R.string.rem_exact_allow)) }
        }
    }
}
