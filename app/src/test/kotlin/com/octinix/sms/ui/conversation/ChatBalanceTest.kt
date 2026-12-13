package com.octinix.sms.ui.conversation

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatBalanceTest {
    @Test fun newestPerAccount() {
        val r = ChatBalance.latest(
            listOf(
                1000L to "Rs. 200 credited to A/c XX1234. Available balance Rs. 9,000.00",
                3000L to "INR 500.00 debited from A/C XX1234 on 11-DEC-26. Your new balance is INR 15,218.50.",
                2000L to "A/c XX5678 debited by Rs. 75.00. New bal: Rs. 70,526.02",
            ),
        )
        assertEquals(listOf("X1234", "X5678"), r.map { it.last4 })
        assertEquals(BigDecimal("15218.50"), r[0].balance)
        assertEquals(3000L, r[0].date)
        assertEquals(BigDecimal("70526.02"), r[1].balance)
    }

    @Test fun noBalanceGivesEmpty() {
        assertEquals(emptyList<AccountBalance>(), ChatBalance.latest(listOf(1L to "Your statement is ready.")))
    }

    @Test fun atMostTwo() {
        val r = ChatBalance.latest(
            listOf(
                1L to "A/c XX1111 debited by Rs. 75.00. New bal: Rs. 100.00",
                2L to "A/c XX2222 debited by Rs. 75.00. New bal: Rs. 200.00",
                3L to "A/c XX3333 debited by Rs. 75.00. New bal: Rs. 300.00",
            ),
        )
        assertEquals(listOf("X3333", "X2222"), r.map { it.last4 })
    }
}
