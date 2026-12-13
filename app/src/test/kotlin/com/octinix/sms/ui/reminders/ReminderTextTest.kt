package com.octinix.sms.ui.reminders

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.reminder.Bill
import com.octinix.sms.core.reminder.BillKind
import com.octinix.sms.core.reminder.Reminder
import com.octinix.sms.core.reminder.ReminderKind
import com.octinix.sms.core.reminder.ReminderStatus
import com.octinix.sms.core.reminder.TrainStatus
import com.octinix.sms.core.reminder.TrainTicket
import com.octinix.sms.data.db.ManualReminder
import com.octinix.sms.data.reminder.ReminderItem
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderTextTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 11)

    private fun built(
        kind: ReminderKind = ReminderKind.BILL,
        due: LocalDate? = null,
        bill: Bill? = null,
        train: TrainTicket? = null,
    ) = Reminder(
        key = "k", kind = kind, issuer = "Airtel", status = ReminderStatus.UPCOMING, dueDate = due, overdueDays = 0,
        bill = bill, train = train, sourceUids = listOf(1L), alerts = emptyList(), lastUpdated = 0L,
    )

    private fun item(r: Reminder, status: ReminderStatus = ReminderStatus.UPCOMING, snooze: Long? = null) =
        ReminderItem(r, null, status, snooze, null)

    private fun chip(i: ReminderItem) = ReminderText.dueChip(i, today, context, zone)

    @Test
    fun dueChipWordings() {
        assertEquals("Due in 3 days", chip(item(built(due = today.plusDays(3)))))
        assertEquals("Due tomorrow", chip(item(built(due = today.plusDays(1)))))
        assertEquals("Due today", chip(item(built(due = today), ReminderStatus.DUE_TODAY)))
        assertEquals("Overdue by 1 day", chip(item(built(due = today.minusDays(1)), ReminderStatus.OVERDUE)))
        assertEquals("Overdue by 2 days", chip(item(built(due = today.minusDays(2)), ReminderStatus.OVERDUE)))
        assertEquals("Paid", chip(item(built(due = today), ReminderStatus.PAID)))
        val manual = ManualReminder(1, "Rent", 0L, null, 5L, null, 0L)
        assertEquals("Done", chip(ReminderItem(null, manual, ReminderStatus.DONE, null, null)))
        assertEquals("", chip(item(built(due = null))))
    }

    @Test
    fun snoozedChip() {
        val until = LocalDate.of(2026, 12, 11).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals("Snoozed till 11 Dec, 09:00", chip(item(built(due = today), snooze = until)))
    }

    @Test
    fun billDetail() {
        val bill = Bill(kind = BillKind.MOBILE, totalDue = BigDecimal("499"), dueDate = LocalDate.of(2026, 12, 14))
        val i = item(built(due = LocalDate.of(2026, 12, 14), bill = bill))
        assertEquals("Airtel bill", ReminderText.title(i, context))
        assertEquals("₹ 499 · Due 14 Dec", ReminderText.detail(i, context, zone))
    }

    @Test
    fun trainDetailSkipsNulls() {
        val full = TrainTicket("4521987630", "12345", LocalDate.of(2026, 12, 14), LocalTime.of(6, 10), "NDLS", "LKO", "3A", listOf("B2,34"), TrainStatus.BOOKED)
        val r = built(ReminderKind.TRAIN, train = full)
        assertEquals("NDLS → LKO · 14 Dec 06:10 · 3A B2 34 · CNF", ReminderText.detail(item(r), context, zone))
        assertEquals("Train 12345", ReminderText.title(item(r), context))
        val sparse = full.copy(train = null, date = null, departure = null, travelClass = null, berths = emptyList(), from = "NDLS", to = null)
        assertEquals("CNF", ReminderText.detail(item(built(ReminderKind.TRAIN, train = sparse)), context, zone))
        assertEquals("Train 4521987630", ReminderText.title(item(built(ReminderKind.TRAIN, train = sparse)), context))
    }
}
