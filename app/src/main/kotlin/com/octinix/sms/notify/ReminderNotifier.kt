package com.octinix.sms.notify

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.octinix.sms.MainActivity
import com.octinix.sms.R
import com.octinix.sms.core.classify.Money
import com.octinix.sms.core.reminder.ReminderKind
import com.octinix.sms.data.reminder.ReminderItem
import com.octinix.sms.ui.reminders.ReminderText
import com.octinix.sms.ui.reminders.TravelLinks
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** Posts one alert notification per reminder on the Reminders channel. A repeat alert replaces the earlier one. */
class ReminderNotifier(
    private val context: Context,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val nm = context.getSystemService(NotificationManager::class.java)

    init {
        NotificationChannels.ensure(context)
    }

    fun post(item: ReminderItem, now: Long = System.currentTimeMillis()) {
        val (tag, id) = tagAndId(item)
        val title = title(item, now)
        val text = ReminderText.detail(item, context, zone).ifEmpty { ReminderText.dueChip(item, today(now), context, zone) }
        val builder = NotificationCompat.Builder(context, NotificationChannels.REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openReminders(id))
        val r = item.reminder
        when {
            r?.kind == ReminderKind.BILL -> {
                r.payLink?.let { link ->
                    builder.addAction(0, context.getString(R.string.rem_pay_now), view(Uri.parse(link), id))
                }
                builder.addAction(0, context.getString(R.string.rem_mark_paid), markPaid(r.key, id))
            }
            r?.kind == ReminderKind.TRAIN -> {
                r.train?.train?.let { train ->
                    builder.addAction(0, context.getString(R.string.rem_train_status), view(TravelLinks.trainStatusUri(train), id))
                }
                builder.addAction(0, context.getString(R.string.rem_book_cab), cab(id))
            }
            else -> builder.addAction(0, context.getString(R.string.rem_open), openReminders(id))
        }
        nm.notify(tag, id, builder.build())
    }

    fun cancel(key: String) = nm.cancel(TAG, key.hashCode())

    private fun today(now: Long) = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    private fun title(item: ReminderItem, now: Long): String {
        val name = ReminderText.title(item, context)
        val r = item.reminder
        if (r?.kind == ReminderKind.TRAIN) departs(item, now)?.let { return it }
        val chip = ReminderText.dueChip(item, today(now), context, zone).replaceFirstChar { it.lowercase() }
        if (r?.kind == ReminderKind.BILL) {
            val due = r.bill?.let { it.totalDue ?: it.minDue }
            if (due != null) {
                val amount = context.getString(R.string.rem_amount, Money.formatInr(due))
                return context.getString(R.string.rem_notif_bill_amount, name, amount, chip)
            }
        }
        // A manual reminder fires at its time, so its title stands alone.
        if (item.manual != null || chip.isEmpty()) return name
        return context.getString(R.string.rem_notif_title, name, chip)
    }

    private fun departs(item: ReminderItem, now: Long): String? {
        val t = item.reminder?.train ?: return null
        val train = t.train ?: t.pnr
        val date = t.date ?: return null
        val time = t.departure ?: return null
        val at = ZonedDateTime.of(date, time, zone)
        val minutes = Duration.between(Instant.ofEpochMilli(now), at.toInstant()).toMinutes()
        return when {
            minutes <= 0 -> context.getString(R.string.rem_notif_departs_now, train)
            minutes < 60 -> context.getString(R.string.rem_notif_departs_min, train, minutes.toInt())
            else -> context.getString(R.string.rem_notif_departs_h, train, ((minutes + 30) / 60).toInt())
        }
    }

    private fun openReminders(id: Int): PendingIntent = PendingIntent.getActivity(
        context, id,
        Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_ROUTE, ROUTE_REMINDERS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        IMMUTABLE_UPDATE,
    )

    private fun view(uri: Uri, id: Int): PendingIntent = PendingIntent.getActivity(
        context, id, Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), IMMUTABLE_UPDATE,
    )

    private fun cab(id: Int): PendingIntent = PendingIntent.getActivity(context, id, TravelLinks.cabIntent(context), IMMUTABLE_UPDATE)

    private fun markPaid(key: String, id: Int): PendingIntent = PendingIntent.getBroadcast(
        context, id,
        Intent(context, NotificationActionReceiver::class.java)
            .setAction(NotificationActionReceiver.ACTION_REMINDER_PAID)
            .setData(Uri.fromParts("reminder", key, "paid"))
            .putExtra(NotificationActionReceiver.EXTRA_REMINDER_KEY, key),
        IMMUTABLE_UPDATE,
    )

    companion object {
        const val TAG = "reminder"
        const val TAG_MANUAL = "manual"
        const val EXTRA_ROUTE = "route"
        const val ROUTE_REMINDERS = "reminders"
        private const val IMMUTABLE_UPDATE = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        fun tagAndId(item: ReminderItem): Pair<String, Int> =
            item.manual?.let { TAG_MANUAL to it.id.toInt() } ?: (TAG to item.reminder!!.key.hashCode())
    }
}
