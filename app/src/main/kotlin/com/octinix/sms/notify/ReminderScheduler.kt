package com.octinix.sms.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.data.reminder.ReminderRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keeps one alarm set for the earliest pending reminder alert, and posts the alerts that come due. */
class ReminderScheduler(
    private val context: Context,
    private val repo: ReminderRepository,
    private val settings: SettingsStore,
    private val notifier: ReminderNotifier = ReminderNotifier(context),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val lock = Mutex()

    /** Cancels the alarm and, when alerts are on, sets one at the next alert time. */
    suspend fun reschedule() = lock.withLock { schedule() }

    /** Posts the alerts due up to [now], stores [now] as the last fired time, then reschedules. */
    suspend fun fire(now: Long = clock()) = lock.withLock {
        if (!settings.reminderAlerts.first()) {
            settings.setReminderLastFired(now)
            schedule()
            return@withLock
        }
        val last = settings.reminderLastFired.first()
        // The first run only sets the baseline, so old reminders do not flood in.
        if (last > 0L) {
            // Built as of the last fired time, because the builder drops alerts that are already past.
            val items = repo.dataOnce(last).upcoming
            for ((item, _) in ReminderAlerts.due(items, last, now)) notifier.post(item, now)
        }
        settings.setReminderLastFired(now)
        schedule()
    }

    private suspend fun schedule() {
        val pi = alarmIntent()
        alarms.cancel(pi)
        val now = clock()
        if (!settings.reminderAlerts.first()) {
            // Alerts that pass while off are never posted later.
            settings.setReminderLastFired(now)
            return
        }
        if (settings.reminderLastFired.first() == 0L) settings.setReminderLastFired(now)
        val next = ReminderAlerts.next(repo.dataOnce(now).upcoming, now) ?: return
        if (canScheduleExact()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
                return
            } catch (e: SecurityException) {
                Log.w(TAG, "Exact alarm not allowed, using an inexact one", e)
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
    }

    fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, ReminderAlarmReceiver::class.java).setAction(ReminderAlarmReceiver.ACTION_ALARM),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val TAG = "ReminderScheduler"
    }
}
