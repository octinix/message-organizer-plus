package com.octinix.sms.ui.finance

import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth

class MonthTickerTest {
    @Test fun emitsNowThenNextMonthAfterWaitingUntilItStarts() = runBlocking {
        var now = LocalDateTime.of(2026, 12, 31, 23, 0)
        val waits = mutableListOf<Long>()
        val months = monthTicker({ now }) { ms ->
            waits += ms
            now = now.plusNanos(ms * 1_000_000)
        }.take(3).toList()
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2027, 1), YearMonth.of(2027, 2)), months)
        assertEquals(3_600_000L, waits[0])
    }
}
