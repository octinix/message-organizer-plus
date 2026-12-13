package com.octinix.sms.core.finance

import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CardStatementParserTest {
    @Test fun dueDateFormats() {
        for (f in listOf("18-Dec-26", "18/12/2026", "18 Dec 2026")) {
            val st = assertNotNull(CardStatementParser.parse("Card XX1111 total due Rs 100, due date $f"))
            assertEquals(LocalDate.of(2026, 12, 18), st.dueDate, f)
        }
        assertEquals(LocalDate.of(2026, 12, 18), CardStatementParser.parse("Card XX1111 total due Rs 100, pay by Dec 18, 2026")!!.dueDate)
        assertNull(CardStatementParser.parse("Rs 50 debited from A/c XX1111"))
    }

    @Test fun outstandingAloneIsNotABill() {
        assertNull(CardStatementParser.parse("Rs 50 spent on Card XX1111. Total outstanding Rs 5,000"))
    }

    @Test fun availableCreditLimitIsNotTheCreditLimit() {
        for (label in listOf("Avail. credit limit", "Available credit limit")) {
            val st = assertNotNull(CardStatementParser.parse("Card XX1111 min due Rs 100. $label Rs 40,000"))
            assertEquals(BigDecimal("40000"), st.availableLimit, label)
            assertNull(st.creditLimit, label)
        }
    }
}
