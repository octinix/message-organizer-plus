package com.octinix.sms.notify

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.reminder.Bill
import com.octinix.sms.core.reminder.BillKind
import com.octinix.sms.core.reminder.Reminder
import com.octinix.sms.core.reminder.ReminderKind
import com.octinix.sms.core.reminder.ReminderStatus
import com.octinix.sms.core.reminder.TrainStatus
import com.octinix.sms.core.reminder.TrainTicket
import com.octinix.sms.data.reminder.ReminderItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderNotifierTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val nm = context.getSystemService(NotificationManager::class.java)
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 11)
    private val now = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
    private val notifier = ReminderNotifier(context, zone)

    private fun reminder(kind: ReminderKind, key: String, due: LocalDate?, bill: Bill? = null, train: TrainTicket? = null, link: String? = null) =
        ReminderItem(
            Reminder(
                key = key, kind = kind, issuer = "Airtel", status = ReminderStatus.UPCOMING, dueDate = due, overdueDays = 0,
                bill = bill, train = train, payLink = link, sourceUids = emptyList(), alerts = emptyList(), lastUpdated = 0L,
            ),
            null, ReminderStatus.UPCOMING, null, null,
        )

    private fun billItem() = reminder(
        ReminderKind.BILL, "bill:airtel", today.plusDays(3),
        bill = Bill(BillKind.MOBILE, totalDue = BigDecimal(499), dueDate = today.plusDays(3)), link = "https://pay.example.test/x",
    )

    private fun trainItem() = reminder(
        ReminderKind.TRAIN, "train:4521987630", today,
        train = TrainTicket(
            pnr = "4521987630", train = "12345", date = today, departure = LocalTime.of(12, 0), from = "NDLS", to = "LKO",
            travelClass = "3A", berths = listOf("B2 34"), status = TrainStatus.BOOKED,
        ),
    )

    private fun posted(item: ReminderItem): Notification =
        shadowOf(nm).getNotification("reminder", item.reminder!!.key.hashCode())!!

    private fun titles(n: Notification) = n.actions.orEmpty().map { it.title.toString() }

    @Test fun billNotificationHasPayAndMarkPaid() {
        val item = billItem()
        notifier.post(item, now)
        val n = posted(item)
        assertEquals("Airtel bill ₹ 499 due in 3 days", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(listOf("Pay now", "Mark paid"), titles(n))
    }

    @Test fun trainNotificationHasStatusAndCab() {
        val item = trainItem()
        notifier.post(item, now)
        val n = posted(item)
        assertEquals("Train 12345 departs in 3 h", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertTrue(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString().startsWith("NDLS → LKO"))
        assertEquals(listOf("Train status", "Book cab"), titles(n))
        assertFalse(titles(n).contains("Mark paid"))
    }

    @Test fun channelIsReminders() {
        val item = billItem()
        notifier.post(item, now)
        assertEquals("reminders", posted(item).channelId)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, nm.getNotificationChannel("reminders").importance)
    }
}
