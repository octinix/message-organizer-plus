package com.octinix.sms.notify

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.core.app.NotificationCompat
import com.octinix.sms.MainActivity
import com.octinix.sms.R
import com.octinix.sms.data.db.ScheduledMessage
import com.octinix.sms.ui.Routes

/** Posts "Not sent: scheduled for ..." with Send now and Cancel for a message that missed its time. */
class ScheduledNotifier(private val context: Context) : ScheduledNotices {
    private val nm = context.getSystemService(NotificationManager::class.java)

    init {
        NotificationChannels.ensure(context)
    }

    override fun post(m: ScheduledMessage) {
        val whenText = DateUtils.formatDateTime(
            context, m.sendAt,
            DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY,
        )
        val id = m.id.toInt()
        val notification = NotificationCompat.Builder(context, NotificationChannels.SCHEDULED)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(context.getString(R.string.sched_missed_title, whenText))
            .setContentText(m.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(id))
            .addAction(0, context.getString(R.string.sched_send_now), action(ScheduledAlarmReceiver.ACTION_SEND_NOW, m.id))
            .addAction(0, context.getString(R.string.sched_cancel), action(ScheduledAlarmReceiver.ACTION_CANCEL, m.id))
            .build()
        nm.notify(TAG, id, notification)
    }

    override fun cancel(id: Long) = nm.cancel(TAG, id.toInt())

    private fun openApp(id: Int): PendingIntent = PendingIntent.getActivity(
        context, id,
        Intent(context, MainActivity::class.java)
            .putExtra(ReminderNotifier.EXTRA_ROUTE, Routes.SCHEDULED)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        IMMUTABLE_UPDATE,
    )

    private fun action(name: String, id: Long): PendingIntent = PendingIntent.getBroadcast(
        context, id.toInt(),
        Intent(context, ScheduledAlarmReceiver::class.java)
            .setAction(name)
            .setData(Uri.fromParts("scheduled", id.toString(), name))
            .putExtra(ScheduledAlarmReceiver.EXTRA_ID, id),
        IMMUTABLE_UPDATE,
    )

    private companion object {
        const val TAG = "scheduled"
        const val IMMUTABLE_UPDATE = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
