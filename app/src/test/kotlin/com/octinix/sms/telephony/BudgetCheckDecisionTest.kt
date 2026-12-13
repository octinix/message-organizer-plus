package com.octinix.sms.telephony

import com.octinix.sms.telephony.SmsDeliverReceiver.Companion.shouldCheckBudgets

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetCheckDecisionTest {
    private val debit = "Rs 500.00 debited from A/c XX1234 on 10-Dec-26 to Corner Shop. Avl Bal Rs 9,500.00"
    private val credit = "Rs 500.00 credited to A/c XX1234 on 10-Dec-26 from Sample Employer. Avl Bal Rs 9,500.00"

    @Test fun debitWithBudgetsChecks() = assertTrue(SmsDeliverReceiver.shouldCheckBudgets(debit, hasBudgets = true))
    @Test fun noBudgetsSkips() = assertFalse(SmsDeliverReceiver.shouldCheckBudgets(debit, hasBudgets = false))
    @Test fun creditSkips() = assertFalse(SmsDeliverReceiver.shouldCheckBudgets(credit, hasBudgets = true))
    @Test fun plainTextSkips() = assertFalse(SmsDeliverReceiver.shouldCheckBudgets("See you at 5", hasBudgets = true))
}
