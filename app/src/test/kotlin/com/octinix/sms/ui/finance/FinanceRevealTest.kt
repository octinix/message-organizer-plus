package com.octinix.sms.ui.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class FinanceRevealTest {
    @Test fun hiddenByDefault() {
        assertFalse(FinanceReveal().shown.value)
    }

    @Test fun shownAfterSuccessfulAuthAndHiddenOnStop() {
        val reveal = FinanceReveal()
        reveal.toggle { onSuccess -> onSuccess() }
        assertTrue(reveal.shown.value)
        reveal.hide()
        assertFalse(reveal.shown.value)
    }

    @Test fun stayHiddenWhenAuthDoesNotSucceed() {
        val reveal = FinanceReveal()
        reveal.toggle { /* user cancelled: callback never runs */ }
        assertFalse(reveal.shown.value)
    }

    @Test fun toggleWhileShownHidesWithoutAsking() {
        val reveal = FinanceReveal()
        reveal.toggle { it() }
        var asked = false
        reveal.toggle { asked = true }
        assertFalse(reveal.shown.value)
        assertFalse(asked)
    }

    @Test fun rupeesUseIndianGrouping() {
        assertEquals("₹ 12,34,567", formatRupees(BigDecimal("1234567")))
        assertEquals("₹ 950.50", formatRupees(BigDecimal("950.5")))
        assertEquals("₹ 0", formatRupees(BigDecimal.ZERO))
    }

    @Test fun dueChipStates() {
        val today = LocalDate.of(2026, 12, 10)
        val owed = BigDecimal("1000")
        assertEquals(Due.NoDues, dueOf(null, today, today))
        assertEquals(Due.NoDues, dueOf(BigDecimal.ZERO, today, today))
        assertEquals(Due.Today, dueOf(owed, today, today))
        assertEquals(Due.Overdue, dueOf(owed, today.minusDays(1), today))
        assertEquals(Due.InDays(5), dueOf(owed, today.plusDays(5), today))
    }
}
