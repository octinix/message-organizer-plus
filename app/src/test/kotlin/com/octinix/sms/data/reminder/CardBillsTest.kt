package com.octinix.sms.data.reminder

import com.octinix.sms.core.finance.CardStatement
import com.octinix.sms.core.finance.Instrument
import com.octinix.sms.core.finance.InstrumentType
import com.octinix.sms.core.reminder.Bill
import com.octinix.sms.core.reminder.BillKind
import com.octinix.sms.core.reminder.Reminder
import com.octinix.sms.core.reminder.ReminderKind
import com.octinix.sms.core.reminder.ReminderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class CardBillsTest {
    private val due = LocalDate.of(2026, 12, 20)

    private fun card(last4: String = "1234", bank: String = "Test Bank") = Instrument(
        key = "$bank|$last4", type = InstrumentType.CREDIT_CARD, bank = bank, last4 = last4, balance = null, balanceDate = null,
        statement = CardStatement(totalDue = BigDecimal("500"), minDue = null, dueDate = due, creditLimit = null, availableLimit = null, payLink = null),
        statementDate = null, transactions = emptyList(),
    )

    private fun bill(key: String, ref: String?, issuer: String = "Test Bank", status: ReminderStatus = ReminderStatus.UPCOMING, kind: ReminderKind = ReminderKind.BILL, d: LocalDate = due, billKind: BillKind = BillKind.CREDIT_CARD) =
        Reminder(
            key = key, kind = kind, issuer = issuer, status = status, dueDate = d, overdueDays = 0,
            bill = Bill(kind = billKind, ref = ref), sourceUids = listOf(0L), alerts = emptyList(), lastUpdated = 1L,
        )

    @Test fun billReminderKeyForMatchesCardLast4() {
        val rs = listOf(bill("a", "XX9999"), bill("b", "XX1234"))
        assertEquals("b", billReminderKeyFor(card("1234"), rs))
    }

    @Test fun billReminderKeyForFallsBackToSingleOpenOfIssuer() {
        assertEquals("a", billReminderKeyFor(card("1234", "TEST BANK"), listOf(bill("a", null), bill("z", null, issuer = "Other"))))
        assertNull(billReminderKeyFor(card("1234"), listOf(bill("a", "XX1"), bill("b", "XX2"))))
    }

    @Test fun billReminderKeyForNeverTakesAnotherCardsOrALoanBill() {
        assertNull(billReminderKeyFor(card("1234"), listOf(bill("other", "XX5678"))))
        assertNull(billReminderKeyFor(card("1234"), listOf(bill("emi", null, billKind = BillKind.EMI))))
    }

    @Test fun billReminderKeyForNullWhenNoOpenBill() {
        assertNull(billReminderKeyFor(card(), listOf(bill("a", "XX1234", status = ReminderStatus.PAID))))
        assertNull(billReminderKeyFor(card(), listOf(bill("a", "XX1234", kind = ReminderKind.TRAIN))))
        assertNull(billReminderKeyFor(card(), emptyList()))
    }

    @Test fun cardBillPaidOnceMatchingReminderIsPaid() {
        val open = listOf(bill("a", "XX1234"))
        assertFalse(cardBillPaid(card(), open))
        val paid = listOf(bill("a", "XX1234", status = ReminderStatus.PAID))
        assertTrue(cardBillPaid(card(), paid))
        // an older cycle's paid bill does not mark the new statement paid
        assertFalse(cardBillPaid(card(), listOf(bill("a", "XX1234", status = ReminderStatus.PAID, d = due.minusMonths(1)))))
    }

    @Test fun paidCardShowsNoDuesChip() {
        val c = card()
        val paid = listOf(bill("a", "XX1234", status = ReminderStatus.PAID))
        assertEquals(com.octinix.sms.ui.finance.Due.NoDues, com.octinix.sms.ui.finance.cardDue(c, paid, due.minusDays(2)))
        assertEquals(com.octinix.sms.ui.finance.Due.InDays(2), com.octinix.sms.ui.finance.cardDue(c, emptyList(), due.minusDays(2)))
    }
}
