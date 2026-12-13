package com.octinix.sms.ui.reminders

import android.content.Context
import com.octinix.sms.R
import com.octinix.sms.core.classify.Money
import com.octinix.sms.core.reminder.DeliveryStatus
import com.octinix.sms.core.reminder.ReminderKind
import com.octinix.sms.core.reminder.ReminderStatus
import com.octinix.sms.core.reminder.TrainStatus
import com.octinix.sms.data.reminder.ReminderItem
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Wording for a reminder, shared by the screen and the alert notifications. All text comes from strings.xml. */
object ReminderText {
    private fun fmt(context: Context, res: Int): DateTimeFormatter =
        DateTimeFormatter.ofPattern(context.getString(res), Locale.getDefault())

    private fun date(context: Context, d: LocalDate): String = fmt(context, R.string.rem_date_format).format(d)

    private fun money(context: Context, v: BigDecimal): String = context.getString(R.string.rem_amount, Money.formatInr(v))

    private fun dueDate(item: ReminderItem, zone: ZoneId): LocalDate? =
        item.reminder?.dueDate ?: item.manual?.let { Instant.ofEpochMilli(it.dueAt).atZone(zone).toLocalDate() }

    fun dueChip(item: ReminderItem, today: LocalDate, context: Context, zone: ZoneId = ZoneId.systemDefault()): String {
        when (item.effectiveStatus) {
            ReminderStatus.PAID -> return context.getString(R.string.rem_paid)
            ReminderStatus.DONE -> return context.getString(R.string.rem_done)
            else -> Unit
        }
        item.snoozeUntil?.let {
            val text = fmt(context, R.string.rem_datetime_format).format(Instant.ofEpochMilli(it).atZone(zone))
            return context.getString(R.string.rem_snoozed_till, text)
        }
        val due = dueDate(item, zone) ?: return ""
        val days = ChronoUnit.DAYS.between(today, due).toInt()
        return when {
            days > 1 -> context.getString(R.string.rem_due_days, days)
            days == 1 -> context.getString(R.string.rem_due_tomorrow)
            days == 0 -> context.getString(R.string.rem_due_today)
            days == -1 -> context.getString(R.string.rem_overdue_one)
            else -> context.getString(R.string.rem_overdue_days, -days)
        }
    }

    fun title(item: ReminderItem, context: Context): String {
        item.manual?.let { return it.title }
        val r = item.reminder ?: return ""
        return when (r.kind) {
            ReminderKind.BILL -> context.getString(R.string.rem_title_bill, r.issuer)
            ReminderKind.TRAIN -> context.getString(R.string.rem_title_train, r.train?.train ?: r.train?.pnr.orEmpty())
            ReminderKind.DELIVERY -> context.getString(R.string.rem_title_delivery, r.issuer)
            ReminderKind.PLAN_EXPIRY -> context.getString(R.string.rem_title_plan, r.issuer)
            ReminderKind.FASTAG_LOW -> context.getString(R.string.rem_title_fastag, r.issuer)
        }
    }

    fun detail(item: ReminderItem, context: Context, zone: ZoneId = ZoneId.systemDefault()): String {
        item.manual?.let { return it.note.orEmpty() }
        val r = item.reminder ?: return ""
        val parts = mutableListOf<String>()
        when (r.kind) {
            ReminderKind.BILL -> {
                r.bill?.let { b -> (b.totalDue ?: b.minDue)?.let { parts += money(context, it) } }
                (r.bill?.dueDate ?: r.dueDate)?.let { parts += context.getString(R.string.rem_bill_due, date(context, it)) }
            }
            ReminderKind.TRAIN -> r.train?.let { t ->
                if (t.from != null && t.to != null) parts += context.getString(R.string.rem_route, t.from, t.to)
                val day = t.date?.let { date(context, it) }
                val time = t.departure?.let { DateTimeFormatter.ofPattern("HH:mm").format(it) }
                listOfNotNull(day, time).takeIf { it.isNotEmpty() }?.let { parts += it.joinToString(" ") }
                val seat = listOfNotNull(t.travelClass, t.berths.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.replace(',', ' ') })
                if (seat.isNotEmpty()) parts += seat.joinToString(" ")
                parts += context.getString(
                    when (t.status) {
                        TrainStatus.BOOKED -> R.string.rem_train_cnf
                        TrainStatus.CHART_PREPARED -> R.string.rem_train_chart
                        TrainStatus.CANCELLED -> R.string.rem_train_cancelled
                    },
                )
            }
            ReminderKind.DELIVERY -> r.delivery?.let {
                parts += context.getString(
                    when (it.status) {
                        DeliveryStatus.SHIPPED -> R.string.rem_delivery_shipped
                        DeliveryStatus.OUT_FOR_DELIVERY -> R.string.rem_delivery_out
                        DeliveryStatus.DELIVERED -> R.string.rem_delivery_delivered
                        DeliveryStatus.RETURN_PICKUP -> R.string.rem_delivery_return
                        DeliveryStatus.PICKED_UP -> R.string.rem_delivery_picked_up
                    },
                )
            }
            ReminderKind.PLAN_EXPIRY -> r.expiry?.let { parts += context.getString(R.string.rem_expires, date(context, it.date)) }
            ReminderKind.FASTAG_LOW -> r.fastag?.balance?.let { parts += context.getString(R.string.rem_fastag_balance, Money.formatInr(it)) }
        }
        return parts.joinToString(" · ")
    }
}
