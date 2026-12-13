package com.octinix.sms.ui.conversation

import com.octinix.sms.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ScheduleSheetTest {
    private fun at(h: Int, m: Int) = LocalDateTime.of(2026, 12, 13, h, m)

    @Test fun morningOffersAllThree() {
        val t = quickTimes(at(10, 0))
        assertEquals(listOf(R.string.sched_in_hour, R.string.sched_tonight, R.string.sched_tomorrow), t.map { it.label })
        assertEquals(listOf(at(11, 0), at(21, 0), LocalDateTime.of(2026, 12, 14, 9, 0)), t.map { it.at })
    }

    @Test fun tonightShownUntilTwentyThirty() {
        assertTrue(quickTimes(at(20, 29)).any { it.label == R.string.sched_tonight })
        assertTrue(quickTimes(at(20, 30)).none { it.label == R.string.sched_tonight })
    }

    @Test fun lateNightRollsIntoTomorrow() {
        val t = quickTimes(at(23, 30))
        assertEquals(LocalDateTime.of(2026, 12, 14, 0, 30), t.first { it.label == R.string.sched_in_hour }.at)
        assertEquals(LocalDateTime.of(2026, 12, 14, 9, 0), t.first { it.label == R.string.sched_tomorrow }.at)
    }
}
