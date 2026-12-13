package com.octinix.sms.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.octinix.sms.data.ScheduledRepository
import com.octinix.sms.data.db.ScheduledDao
import com.octinix.sms.data.db.ScheduledMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A scheduled message goes out only if the alarm runs no later than its time plus this. */
const val SCHEDULE_GRACE_MS = 10 * 60_000L

enum class Outcome { WAIT, SEND, MISS }

/** What to do with a row at [now]: wait for its time, send it, or hold it as missed. */
fun decide(now: Long, sendAt: Long, simPresent: Boolean, inService: Boolean): Outcome = when {
    now < sendAt -> Outcome.WAIT
    now > sendAt + SCHEDULE_GRACE_MS -> Outcome.MISS
    !simPresent || !inService -> Outcome.MISS
    else -> Outcome.SEND
}

/** The notice for a message that could not go out in time. */
interface ScheduledNotices {
    fun post(m: ScheduledMessage)
    fun cancel(id: Long)
}

/** Keeps one alarm set for the soonest waiting scheduled message, and sends or holds the ones that come due. */
class ScheduledScheduler(
    private val context: Context,
    private val dao: ScheduledDao,
    /** Hands a due row to the SMS sender. */
    private val send: suspend (ScheduledMessage) -> Unit,
    private val notices: ScheduledNotices,
    private val simPresent: (subId: Int) -> Boolean,
    private val inService: (subId: Int) -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val lock = Mutex()

    /** Cancels the alarm and sets one at the soonest WAITING time, if any. */
    suspend fun reschedule() = lock.withLock { schedule() }

    /** Sends every due row, holds the missed ones, then sets the next alarm. */
    suspend fun fire(now: Long = clock()) = lock.withLock {
        for (m in dao.waitingOnce()) {
            when (decide(now, m.sendAt, simPresent(m.subId), inService(m.subId))) {
                Outcome.WAIT -> Unit
                Outcome.SEND -> {
                    try {
                        send(m)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // SmsSender has already left a failed message with its own notice.
                        Log.w(TAG, "Scheduled message could not be sent", e)
                    }
                    dao.delete(m.id)
                }
                Outcome.MISS -> {
                    dao.update(m.copy(state = ScheduledRepository.STATE_MISSED))
                    notices.post(m)
                }
            }
        }
        schedule()
    }

    fun notifyMissed(m: ScheduledMessage) = notices.post(m)

    fun clearNotice(id: Long) = notices.cancel(id)

    private suspend fun schedule() {
        val pi = alarmIntent()
        alarms.cancel(pi)
        val next = dao.waitingOnce().minOfOrNull { it.sendAt } ?: return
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
        Intent(context, ScheduledAlarmReceiver::class.java).setAction(ScheduledAlarmReceiver.ACTION_ALARM),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val TAG = "ScheduledScheduler"
    }
}
