package com.octinix.sms.ui.conversation

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One quick choice in the schedule sheet. [label] is a string resource. */
data class QuickTime(val label: Int, val at: LocalDateTime)

private val TONIGHT_CUTOFF = LocalTime.of(20, 30)

/** In 1 hour, Tonight 9:00 pm (only before 8:30 pm), and Tomorrow 9:00 am. */
fun quickTimes(now: LocalDateTime): List<QuickTime> = buildList {
    add(QuickTime(R.string.sched_in_hour, now.plusHours(1)))
    if (now.toLocalTime().isBefore(TONIGHT_CUTOFF)) add(QuickTime(R.string.sched_tonight, now.toLocalDate().atTime(21, 0)))
    add(QuickTime(R.string.sched_tomorrow, now.toLocalDate().plusDays(1).atTime(9, 0)))
}

fun LocalDateTime.toEpochMs(zone: ZoneId = ZoneId.systemDefault()): Long = atZone(zone).toInstant().toEpochMilli()

private val NEAR_FORMAT = DateTimeFormatter.ofPattern("EEE h:mm a", Locale.ENGLISH)
private val FAR_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM h:mm a", Locale.ENGLISH)

/** "Tue 9:00 am", with the date added when it is more than six days away or in the past week. */
fun formatSchedule(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val t = Instant.ofEpochMilli(at).atZone(zone)
    val days = java.time.temporal.ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), t.toLocalDate())
    val f = if (days in -6..6) NEAR_FORMAT else FAR_FORMAT
    return f.format(t).replace("AM", "am").replace("PM", "pm")
}

/** Quick choices plus "Pick date and time". Calls [onPick] with epoch ms, always in the future. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleSheet(onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val choices = remember { quickTimes(LocalDateTime.now()) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(stringResource(R.string.sched_sheet_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            choices.forEach { q ->
                ListItem(
                    headlineContent = { Text(stringResource(q.label)) },
                    modifier = Modifier.clickable { onPick(q.at.toEpochMs()) },
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.sched_pick)) },
                modifier = Modifier.clickable { picking = true },
            )
        }
    }
    if (picking) {
        DateTimePicker(
            initial = LocalDateTime.now().plusHours(1).withSecond(0).withNano(0),
            onDismiss = { picking = false },
            onPicked = { picking = false; onPick(it) },
            onPast = { Toast.makeText(context, R.string.sched_past_error, Toast.LENGTH_SHORT).show() },
        )
    }
}

/** A date dialog, then a time dialog. A time that is not in the future calls [onPast] and keeps the dialog open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateTimePicker(initial: LocalDateTime, onDismiss: () -> Unit, onPicked: (Long) -> Unit, onPast: () -> Unit) {
    var date by remember { mutableStateOf<LocalDate?>(null) }
    val picked = date
    if (picked == null) {
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                }) { Text(stringResource(R.string.rem_ok)) }
            },
            dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        ) { DatePicker(state) }
    } else {
        val time = rememberTimePickerState(initial.hour, initial.minute, is24Hour = false)
        AlertDialog(
            onDismissRequest = onDismiss,
            text = { TimePicker(time) },
            confirmButton = {
                TextButton({
                    val at = picked.atTime(time.hour, time.minute).toEpochMs()
                    if (at > System.currentTimeMillis()) onPicked(at) else onPast()
                }) { Text(stringResource(R.string.rem_ok)) }
            },
            dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** Explains exact timing once. Allow opens the same Settings page as Reminders; either choice calls [onAnswered]. */
@Composable
fun ExactAlarmDialog(onAnswered: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onAnswered,
        title = { Text(stringResource(R.string.sched_exact_title)) },
        text = { Text(stringResource(R.string.sched_exact_text)) },
        confirmButton = {
            TextButton({
                if (Build.VERSION.SDK_INT >= 31) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                onAnswered()
            }) { Text(stringResource(R.string.sched_exact_allow)) }
        },
        dismissButton = { TextButton(onAnswered) { Text(stringResource(R.string.sched_exact_later)) } },
    )
}
