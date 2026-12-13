package com.octinix.sms.data.reminder

import com.octinix.sms.core.reminder.Reminder
import com.octinix.sms.core.reminder.ReminderKind
import com.octinix.sms.core.reminder.ReminderStatus
import com.octinix.sms.data.TxOrigin
import com.octinix.sms.data.db.ManualReminder
import com.octinix.sms.data.db.ReminderState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ReminderOverlayTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = LocalDate.of(2026, 12, 11).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private val origins = mapOf(0L to TxOrigin("HDFCBK", "sms:1"), 3L to TxOrigin("HDFCBK", "sms:4"))

    private fun rem(key: String, due: LocalDate?, status: ReminderStatus = ReminderStatus.UPCOMING, updated: Long = 1L, uids: List<Long> = listOf(3L, 0L)) =
        Reminder(
            key = key, kind = ReminderKind.BILL, issuer = "Test Bank", status = status, dueDate = due, overdueDays = 0,
            sourceUids = uids, alerts = emptyList(), lastUpdated = updated,
        )

    private fun state(key: String, state: String, snooze: Long? = null) = ReminderState(key, state, snooze, 0L)

    private fun manual(id: Long, dueAt: Long, doneAt: Long? = null) =
        ManualReminder(id, "Pay rent", dueAt, null, doneAt, null, 0L)

    private fun apply(built: List<Reminder>, states: List<ReminderState> = emptyList(), manual: List<ManualReminder> = emptyList()) =
        ReminderOverlay.apply(built, states, manual, origins, now, zone)

    @Test fun paidStateMovesBillToHistory() {
        val d = apply(listOf(rem("a", LocalDate.of(2026, 12, 15))), listOf(state("a", "PAID")))
        assertTrue(d.upcoming.isEmpty())
        assertEquals(ReminderStatus.PAID, d.history.single().effectiveStatus)
    }

    @Test fun dismissedGoesToHistory() {
        val d = apply(listOf(rem("a", LocalDate.of(2026, 12, 15))), listOf(state("a", "DISMISSED")))
        assertTrue(d.upcoming.isEmpty())
        assertEquals(ReminderStatus.UPCOMING, d.history.single().effectiveStatus)
    }

    @Test fun snoozedStaysUpcomingWithTime() {
        val until = now + 3_600_000
        val d = apply(listOf(rem("a", LocalDate.of(2026, 12, 15))), listOf(state("a", "ACTIVE", until)))
        assertEquals(until, d.upcoming.single().snoozeUntil)
        assertEquals(TxOrigin("HDFCBK", "sms:1"), d.upcoming.single().origin)
        val past = apply(listOf(rem("a", LocalDate.of(2026, 12, 15))), listOf(state("a", "ACTIVE", now - 1)))
        assertNull(past.upcoming.single().snoozeUntil)
    }

    @Test fun orphanStateIgnored() {
        val d = apply(listOf(rem("a", LocalDate.of(2026, 12, 15))), listOf(state("gone", "PAID"), state("a", "ACTIVE", null)))
        assertEquals(listOf("a"), d.upcoming.map { it.reminder!!.key })
        assertTrue(d.history.isEmpty())
    }

    @Test fun manualDueTodayAndOverdue() {
        val today = LocalDate.of(2026, 12, 11).atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        val earlier = LocalDate.of(2026, 12, 10).atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
        val later = LocalDate.of(2026, 12, 12).atTime(0, 1).atZone(zone).toInstant().toEpochMilli()
        val d = apply(emptyList(), manual = listOf(manual(1, today), manual(2, earlier), manual(3, later)))
        val byId = d.upcoming.associate { it.manual!!.id to it.effectiveStatus }
        assertEquals(ReminderStatus.DUE_TODAY, byId[1])
        assertEquals(ReminderStatus.OVERDUE, byId[2])
        assertEquals(ReminderStatus.UPCOMING, byId[3])
    }

    @Test fun manualDoneInHistory() {
        val d = apply(emptyList(), manual = listOf(manual(1, now, doneAt = now - 5)))
        assertTrue(d.upcoming.isEmpty())
        assertEquals(ReminderStatus.DONE, d.history.single().effectiveStatus)
    }

    @Test fun upcomingSortedByDueDateNullLast() {
        val d = apply(
            listOf(rem("n", null), rem("b", LocalDate.of(2026, 12, 20)), rem("a", LocalDate.of(2026, 12, 20)), rem("c", LocalDate.of(2026, 12, 12))),
        )
        assertEquals(listOf("c", "a", "b", "n"), d.upcoming.map { it.reminder!!.key })
    }
}
