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

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** The alarm set by [ScheduledScheduler], and the Send now and Cancel buttons on the missed notice. Not exported. */
class ScheduledAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val graph = (context.applicationContext as SmsApp).graph
        val action = intent.action
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (action != ACTION_ALARM && id < 0) return
        val pending = goAsync()
        scope.launch {
            try {
                when (action) {
                    ACTION_ALARM -> graph.scheduledScheduler.fire()
                    ACTION_SEND_NOW -> graph.scheduledRepository.sendNow(id)
                    ACTION_CANCEL -> graph.scheduledRepository.cancel(id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Scheduled action failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "ScheduledAlarm"
        const val ACTION_ALARM = "com.octinix.sms.action.SCHEDULED_ALARM"
        const val ACTION_SEND_NOW = "com.octinix.sms.action.SCHEDULED_SEND_NOW"
        const val ACTION_CANCEL = "com.octinix.sms.action.SCHEDULED_CANCEL"
        const val EXTRA_ID = "scheduledId"
    }
}
