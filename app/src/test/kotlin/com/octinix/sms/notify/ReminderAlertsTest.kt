package com.octinix.sms.notify

import com.octinix.sms.core.reminder.Reminder
import com.octinix.sms.core.reminder.ReminderKind
import com.octinix.sms.core.reminder.ReminderStatus
import com.octinix.sms.data.db.ManualReminder
import com.octinix.sms.data.reminder.ReminderItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderAlertsTest {
    private val hour = 3_600_000L
    private val now = 1_800_000_000_000L

    private fun bill(key: String, alerts: List<Long>, snooze: Long? = null) = ReminderItem(
        Reminder(
            key = key, kind = ReminderKind.BILL, issuer = "Airtel", status = ReminderStatus.UPCOMING, dueDate = null,
            overdueDays = 0, sourceUids = emptyList(), alerts = alerts, lastUpdated = 0L,
        ),
        null, ReminderStatus.UPCOMING, snooze, null,
    )

    private fun manual(id: Long, dueAt: Long, snooze: Long? = null) = ReminderItem(
        null, ManualReminder(id, "Pay rent", dueAt, null, null, snooze, 0L), ReminderStatus.UPCOMING, snooze, null,
    )

    private fun times(r: List<Pair<ReminderItem, Long>>) = r.map { it.second }

    @Test fun firesAlertsInWindow() {
        val item = bill("a", listOf(now - 2 * hour, now - hour, now + hour))
        assertEquals(listOf(now - hour), times(ReminderAlerts.due(listOf(item), now - 90 * 60_000L, now)))
    }

    @Test fun alertAlreadyFiredIsNotRepeated() {
        val item = bill("a", listOf(now - hour))
        assertTrue(ReminderAlerts.due(listOf(item), now - hour, now).isEmpty())
        assertEquals(1, ReminderAlerts.due(listOf(item), now - hour - 1, now).size)
    }

    @Test fun snoozeReplacesEarlierAlerts() {
        val item = bill("a", listOf(now - 3 * hour, now + 5 * hour), snooze = now - hour)
        assertEquals(listOf(now - hour), times(ReminderAlerts.due(listOf(item), now - 4 * hour, now)))
        assertEquals(now - hour, ReminderAlerts.next(listOf(item), now - 2 * hour))
        assertEquals(now + 5 * hour, ReminderAlerts.next(listOf(item), now))
    }

    @Test fun manualFiresAtDueAt() {
        val item = manual(7, now - hour)
        assertEquals(listOf(now - hour), times(ReminderAlerts.due(listOf(item), now - 2 * hour, now)))
        val snoozed = manual(8, now - 5 * hour, snooze = now - hour)
        assertEquals(listOf(now - hour), times(ReminderAlerts.due(listOf(snoozed), now - 6 * hour, now)))
    }

    @Test fun staleAlertsCollapseToOne() {
        val item = bill("a", listOf(now - 40 * hour, now - 30 * hour, now - 20 * hour))
        assertEquals(listOf(now - 20 * hour), times(ReminderAlerts.due(listOf(item), 0L, now)))
    }

    @Test fun nextPicksEarliestFuture() {
        val a = bill("a", listOf(now - hour, now + 3 * hour, now + 9 * hour))
        val b = manual(1, now + 2 * hour)
        assertEquals(now + 2 * hour, ReminderAlerts.next(listOf(a, b), now))
        assertNull(ReminderAlerts.next(listOf(bill("c", listOf(now - hour))), now))
    }

    @Test fun paidOrDismissedNeverFire() {
        // The repository puts them in history, so they never reach due().
        assertTrue(ReminderAlerts.due(emptyList(), 0L, now).isEmpty())
        assertNull(ReminderAlerts.next(emptyList(), now))
    }
}
