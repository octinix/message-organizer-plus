package com.octinix.sms.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.octinix.sms.SmsApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun runFire(context: Context, pending: BroadcastReceiver.PendingResult?, tag: String, scheduled: Boolean = false) {
    val graph = (context.applicationContext as SmsApp).graph
    receiverScope.launch {
        try {
            graph.reminderScheduler.fire()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(tag, "Reminder alarm failed", e)
        }
        try {
            // After a reboot or clock change: re-arm scheduled messages, and hold or send the ones that came due.
            if (scheduled) graph.scheduledScheduler.fire()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(tag, "Scheduled message fire failed", e)
        } finally {
            pending?.finish()
        }
    }
}

/** The alarm set by [ReminderScheduler]. Not exported; only our own PendingIntent reaches it. */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_ALARM) return
        runFire(context, goAsync(), "ReminderAlarm")
    }

    companion object {
        const val ACTION_ALARM = "com.octinix.sms.action.REMINDER_ALARM"
    }
}

/**
 * Re-sets the alarm after a reboot or a clock or zone change. Exported for those system broadcasts only,
 * so any other action is ignored. A fire also catches up on alerts that passed while the phone was off.
 */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED) return
        runFire(context, goAsync(), "ReminderBoot", scheduled = true)
    }

    private companion object {
        val HANDLED = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
    }
}
