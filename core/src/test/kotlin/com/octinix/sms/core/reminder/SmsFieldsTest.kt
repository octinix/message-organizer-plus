package com.octinix.sms.core.reminder

import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SmsFieldsTest {
    @Test fun dateFormats() {
        val cases = mapOf(
            "25-10-2026" to LocalDate.of(2026, 10, 25),
            "06-OCT-26" to LocalDate.of(2026, 10, 6),
            "25-Oct-2026" to LocalDate.of(2026, 10, 25),
            "18/12/2026" to LocalDate.of(2026, 12, 18),
            "07/11/25" to LocalDate.of(2025, 11, 7),
            "18 Dec 2026" to LocalDate.of(2026, 12, 18),
            "Dec 18, 2026" to LocalDate.of(2026, 12, 18),
            "3rd September, 2026" to LocalDate.of(2026, 9, 3),
            "3rd Oct, 2026" to LocalDate.of(2026, 10, 3),
            "Jun 15, 2026" to LocalDate.of(2026, 6, 15),
            "2026-10-03" to LocalDate.of(2026, 10, 3),
            "18Nov26" to LocalDate.of(2026, 11, 18),
            "27-NOV-2026" to LocalDate.of(2026, 11, 27),
        )
        for ((text, expected) in cases) {
            val found = SmsFields.dates(text)
            assertEquals(1, found.size, text)
            assertEquals(expected, found[0].date, text)
        }
    }

    @Test fun nonDates() {
        for (t in listOf("OCTOBER-2026", "12:36:57", "Rs. 8354.11", "31-02-2026")) {
            assertTrue(SmsFields.dates(t).isEmpty(), t)
        }
    }

    @Test fun datesInTextOrder() {
        val d = SmsFields.dates("from 01-01-2026 to Dec 18, 2026")
        assertEquals(listOf(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 18)), d.map { it.date })
    }

    @Test fun amountAfterLabel() {
        assertEquals(BigDecimal("98450.71"), SmsFields.amountAfter("Total amt: INR Dr. 98,450.71", Regex("total amt", RegexOption.IGNORE_CASE)))
        assertEquals(BigDecimal("12450.00"), SmsFields.amountAfter("Premium due Rs. ****12450.00", Regex("premium due", RegexOption.IGNORE_CASE)))
        assertEquals(BigDecimal("2180.00"), SmsFields.amountAfter("कुल बकाया: ₹ 2,180.00", Regex("कुल बकाया")))
        assertEquals(BigDecimal("600"), SmsFields.amountAfter("Avl. Bal is 600", Regex("avl\\. bal", RegexOption.IGNORE_CASE)))
    }

    @Test fun dateAfterLabel() {
        assertEquals(LocalDate.of(2026, 12, 7), SmsFields.dateAfter("dated 27-NOV-2026. Due by: 07-DEC-2026", Regex("due by", RegexOption.IGNORE_CASE)))
        assertNull(SmsFields.dateAfter("due by soon", Regex("due by")))
    }

    @Test fun refDigitsReads() {
        val cases = mapOf(
            "credit card ending 4821" to "4821",
            "Card no. XX7310" to "7310",
            "Credit Card (xxxx58)" to "58",
            "Policy No.123456789" to "6789",
            "policy XXXXX6789" to "6789",
            "Connection No. 1234567890" to "7890",
            "कनेक्शन 1234567890" to "7890",
            "bill for 98XXXXXX21" to "21",
            "Credit Card number ending 4821" to "4821",
            "credit card ending with 4821" to "4821",
            "Credit Card XX 7310" to "7310",
        )
        for ((t, e) in cases) assertEquals(e, SmsFields.refDigits(t), t)
    }

    @Test fun httpsLinks() {
        assertEquals("https://hdfcbk.io/k/Ab12Cd", SmsFields.httpsLink("Pay: https:hdfcbk.io/k/Ab12Cd"))
        assertEquals("https://ccm.axis.bank.in/pay", SmsFields.httpsLink("at https://ccm.axis.bank.in/pay to avoid"))
        assertNull(SmsFields.httpsLink("Pay now http://digital.licindia.in/LICIND/g9Pn"))
        assertEquals("https://x.io/p", SmsFields.httpsLink("Pay: https:/x.io/p"))
        assertNull(SmsFields.httpsLink("Pay at axis.bank.in/ccpaynow"))
    }

    @Test fun firstAmountReadsFirstMarkedAmount() {
        assertEquals(BigDecimal("2354.11"), SmsFields.firstAmount("repayment of Rs. 2,354.11. Bal Rs 5"))
        assertEquals(BigDecimal("2000.00"), SmsFields.firstAmount("payment of \u20b92,000.00 towards"))
        assertNull(SmsFields.firstAmount("no money here 1234"))
    }

    @Test fun consumerNumberRef() {
        assertEquals("3456", SmsFields.refDigits("payment of Rs.1,234 for Consumer No 123456"))
    }

    @Test fun timeIsNotAYear() {
        assertEquals(emptyList(), SmsFields.dates("delivered by 14 Dec, 10 AM"))
        assertEquals(emptyList(), SmsFields.dates("delivered by 14 Dec 10:30"))
    }
}
