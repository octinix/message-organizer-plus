package com.octinix.sms.core.reminder

import com.octinix.sms.core.sender.SenderCategory
import com.octinix.sms.core.sender.SenderCategory.*
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BillParserTest {
    private fun bill(body: String, c: SenderCategory?) = assertNotNull(BillParser.parse(body, c), body)
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test fun sbiCardDue() {
        val b = bill("Dear Cardholder, outstanding of Rs. 54,320.00 on your credit card ending 4821 is due on 06-OCT-26. Min. Amount Due: Rs. 2,716.00. Pay now via https://sbicard.com/quickpaynet", CARD)
        assertEquals(BillKind.CREDIT_CARD, b.kind)
        assertEquals(BigDecimal("54320.00"), b.totalDue)
        assertEquals(BigDecimal("2716.00"), b.minDue)
        assertEquals(d(2026, 10, 6), b.dueDate)
        assertEquals("4821", b.ref)
        assertEquals("https://sbicard.com/quickpaynet", b.payLink)
    }

    @Test fun axisStatement() {
        val b = bill("Your statement for Axis Bank Credit Card no. XX7310 is generated. Due on: 30-07-26 Total amt: INR Dr. 98,450.71 Min amt due: INR Dr. 4,922.00 Pay at axis.bank.in/ccpaynow", BANK)
        assertEquals(BillKind.CREDIT_CARD, b.kind)
        assertEquals(BigDecimal("98450.71"), b.totalDue)
        assertEquals(BigDecimal("4922.00"), b.minDue)
        assertEquals(d(2026, 7, 30), b.dueDate)
        assertEquals("7310", b.ref)
        assertNull(b.payLink)
    }

    @Test fun axisOverdue() {
        val b = bill("Your Axis Bank Credit Card XX7310 payment is overdue. Pay the min due of INR 4922.00 at https://ccm.axis.bank.in/pay to avoid charges.", BANK)
        assertEquals(BillKind.CREDIT_CARD, b.kind)
        assertEquals(BigDecimal("4922.00"), b.minDue)
        assertTrue(b.overdue)
        assertEquals("7310", b.ref)
        assertNull(b.dueDate)
    }

    @Test fun rblDue() {
        val b = bill("Total amt of Rs.12,480 is due by 07/11/25 on RBL Bank Credit Card (xxxx58). Pls Pay at https://resu.io/RBLCRD/abc123", CARD)
        assertEquals(BillKind.CREDIT_CARD, b.kind)
        assertEquals(BigDecimal("12480"), b.totalDue)
        assertEquals(d(2025, 11, 7), b.dueDate)
        assertEquals("58", b.ref)
    }

    @Test fun rblOverdue() {
        val b = bill("Amount of Rs.11,200 is overdue on your RBL Bank Credit Card (xxxx58). Pay now at https://resu.io/RBLCRD/def456", CARD)
        assertEquals(BigDecimal("11200"), b.totalDue)
        assertTrue(b.overdue)
        assertEquals("58", b.ref)
    }

    @Test fun hdfcStatement() {
        val b = bill("HDFC Bank Credit Card XX5521 Statement: Total due: Rs.23,410.00 Min.due: Rs.1,180.00 Pay by 04-11-2025 Pay: https:hdfcbk.io/k/Ab12Cd", BANK)
        assertEquals(BigDecimal("23410.00"), b.totalDue)
        assertEquals(BigDecimal("1180.00"), b.minDue)
        assertEquals(d(2025, 11, 4), b.dueDate)
        assertEquals("5521", b.ref)
        assertEquals("https://hdfcbk.io/k/Ab12Cd", b.payLink)
    }

    @Test fun hdfcStatementGenerated() {
        val b = bill("Statement Generated: HDFC Bank Credit Card XX5521. Check the statement sent to your registered Email ID. Pay: https://1.hdfc.bank.in/x/Qw12", BANK)
        assertEquals(BillKind.CREDIT_CARD, b.kind)
        assertTrue(b.statementReady)
        assertEquals("5521", b.ref)
        assertNull(b.totalDue)
        assertNull(b.minDue)
        assertNull(b.dueDate)
    }

    @Test fun scapiaStatement() {
        val b = bill("Your Scapia Federal credit card statement for OCTOBER-2026 is here. Total due Rs 8,240.50, pay by 08-11-2026.", CARD)
        assertEquals(BigDecimal("8240.50"), b.totalDue)
        assertEquals(d(2026, 11, 8), b.dueDate)
    }

    @Test fun scapiaDueInDays() {
        val b = bill("Your Scapia Federal credit card bill is due in 2 days! Click here to pay - https://scapia.club/p/xy12", CARD)
        assertEquals(BillKind.CREDIT_CARD, b.kind)
        assertEquals(2, b.dueInDays)
        assertNull(b.dueDate)
    }

    @Test fun lazyPayStatement() {
        val b = bill("Your LazyPay statement of Rs. 2,354.11 for September is due on 3rd Oct, 2026. Pay now: https://app.pyfn.in/EI12/repay", FINANCE)
        assertEquals(BillKind.PAY_LATER, b.kind)
        assertEquals(BigDecimal("2354.11"), b.totalDue)
        assertEquals(d(2026, 10, 3), b.dueDate)
    }

    @Test fun lazyPayEmiAutoPay() {
        val b = bill("Your XpressCash EMI of Rs. 1,250.00 will be auto-paid on 2026-10-03. Keep balance ready.", FINANCE)
        assertEquals(BillKind.EMI, b.kind)
        assertEquals(BigDecimal("1250.00"), b.totalDue)
        assertEquals(d(2026, 10, 3), b.dueDate)
        assertTrue(b.autoPay)
    }

    @Test fun licPremiumDue() {
        val b = bill("Policy No.123456789 Premium due Rs. ****12450.00 pay on or before 28/12/2026.Click&Pay https://ebiz.licindia.in/spy", FINANCE)
        assertEquals(BillKind.INSURANCE, b.kind)
        assertEquals(BigDecimal("12450.00"), b.totalDue)
        assertEquals(d(2026, 12, 28), b.dueDate)
        assertEquals("6789", b.ref)
    }

    @Test fun licPremiumUnpaid() {
        val b = bill("Premium of Rs. 12450 for your policy XXXXX6789 due on 28-Dec-2025 is unpaid. Pay now http://digital.licindia.in/LICIND/g9Pn", FINANCE)
        assertEquals(BillKind.INSURANCE, b.kind)
        assertEquals(BigDecimal("12450"), b.totalDue)
        assertEquals(d(2025, 12, 28), b.dueDate)
        assertTrue(b.overdue)
        assertEquals("6789", b.ref)
        assertNull(b.payLink)
    }

    @Test fun airtelMobileBill() {
        val b = bill("Your bill for 98XXXXXX21 dated 27-NOV-2026 is ready. Amount due: Rs 1,063.82 Due by: 07-DEC-2026 If you pay after the due date: Rs 1,181.82. Pay now via Airtel app: i.airtel.in/bill_landing", TELECOM)
        assertEquals(BillKind.MOBILE, b.kind)
        assertEquals(BigDecimal("1063.82"), b.totalDue)
        assertEquals(d(2026, 12, 7), b.dueDate)
        assertEquals(BigDecimal("1181.82"), b.lateAmount)
        assertEquals("21", b.ref)
    }

    @Test fun uppclArrears() {
        val b = bill("Connection No. 1234567890 Arrears- Rs. 3,450.00. Connection will be disconnected if payment is not made on https://rtxp.in/UPPCLT/ab12 by 24-07-26", UTILITY)
        assertEquals(BillKind.ELECTRICITY, b.kind)
        assertEquals(BigDecimal("3450.00"), b.totalDue)
        assertEquals(d(2026, 7, 24), b.disconnectDate)
        assertNull(b.dueDate)
        assertTrue(b.overdue)
        assertEquals("7890", b.ref)
        assertEquals("https://rtxp.in/UPPCLT/ab12", b.payLink)
    }

    @Test fun uppclBill() {
        val b = bill("Connection No. 1234567890 Bill Rs. 2,180.00 Rs. 0.00 discount on payment till 05-11-26. Pay at https://rtxp.in/UPPCLT/cd34", UTILITY)
        assertEquals(BillKind.ELECTRICITY, b.kind)
        assertEquals(BigDecimal("2180.00"), b.totalDue)
        assertEquals(d(2026, 11, 5), b.dueDate)
        assertEquals("7890", b.ref)
    }

    @Test fun uppclHindi() {
        val b = bill("कनेक्शन 1234567890 कुल बकाया: ₹ 2,180.00 देय तिथि: 06-12-26 विच्छेदन तिथि: 13-12-26", UTILITY)
        assertEquals(BillKind.ELECTRICITY, b.kind)
        assertEquals(BigDecimal("2180.00"), b.totalDue)
        assertEquals(d(2026, 12, 6), b.dueDate)
        assertEquals(d(2026, 12, 13), b.disconnectDate)
        assertEquals("7890", b.ref)
    }

    @Test fun notBills() {
        val cases = listOf(
            "We have received payment of Rs.2,716.00 via BBPS & the same has been credited to your SBI Credit Card." to CARD,
            "Rs 500.00 spent on Axis Bank Credit Card XX7310 at SHOPCO on 12-07-26. Avl limit Rs 40,000." to BANK,
            "Rs. 349.00 spent at FOODCO via LazyPay. Pay by 3rd September, 2026 using https://app.pyfn.in/EI12/repay" to FINANCE,
            "Transaction of INR 2,000 on your Axis Bank Credit Card XX7310 was declined." to BANK,
            "Your OTP for SBI Card payment of Rs 2,716 is 482913." to CARD,
            "Get a pre-approved loan of Rs 5,00,000 today. Apply now." to BANK,
            "Axis Bank Credit Card services will be unavailable on 14-12-26 from 1 AM to 4 AM for maintenance." to BANK,
            "Your bill payment of Rs.2,716.00 for SBI Credit Card XX4821 is successful." to BANK,
            "An amount of Rs.1,250.00 has been debited from your HDFC Bank Credit Card XX5521 towards SHOPCO." to BANK,
            "Your Axis Bank Credit Card XX7310 is activated. Total credit limit: Rs 2,00,000" to BANK,
            "Pay your credit card bill using PAYCO and get Rs 100 cashback" to BANK,
            "Received premium of Rs. 12450.00 for policy XXXXX6789 on 20-12-2026. Thank you." to FINANCE,
            "EMI of Rs.1,250.00 for loan a/c XX1234 has been debited on 05-10-26." to BANK,
            "Your savings account statement is ready and sent to your email." to BANK,
        )
        for ((body, c) in cases) assertNull(BillParser.parse(body, c), body)
    }

    @Test fun dueDtLabel() {
        val b = bill("Credit Card XX7310 statement: Total Amt Due: Rs 5,000.00 Min Amt Due: Rs 250.00 Stmt Dt: 15-12-26 Due Dt: 04-01-27", CARD)
        assertEquals(d(2027, 1, 4), b.dueDate)
        assertEquals(BigDecimal("5000.00"), b.totalDue)
        assertEquals(BigDecimal("250.00"), b.minDue)
        assertEquals("7310", b.ref)
    }

    @Test fun dueByAfterBillDate() {
        val b = bill("Amount due: Rs 1,063.82 for bill dated 27-NOV-2026. Due by 07-DEC-2026", TELECOM)
        assertEquals(d(2026, 12, 7), b.dueDate)
        assertEquals(BigDecimal("1063.82"), b.totalDue)
    }

    @Test fun payBefore() {
        val b = bill("Total amount due Rs.1,23,456.00 on Credit Card number ending 4821. Pay before 05-01-2027", CARD)
        assertEquals(BigDecimal("123456.00"), b.totalDue)
        assertEquals(d(2027, 1, 5), b.dueDate)
        assertEquals("4821", b.ref)
    }

    @Test fun overdueChargesAndAutoPayAdvertAreNotFlags() {
        val b = bill("Your Scapia Federal credit card statement is here. Total due Rs 8,240.50, pay by 08-11-2026 to avoid overdue charges. Enable AutoPay at https://x.io/a.", CARD)
        assertEquals(false, b.overdue)
        assertEquals(false, b.autoPay)
        assertEquals(d(2026, 11, 8), b.dueDate)
        assertEquals("https://x.io/a", b.payLink)
    }

    @Test fun telecomCategoryBeatsConnectionKeyword() {
        val b = bill("Bill of Rs 499.00 for your postpaid connection 98XXXXXX21 is due on 10-12-26", TELECOM)
        assertEquals(BillKind.MOBILE, b.kind)
        assertEquals(BigDecimal("499.00"), b.totalDue)
        assertEquals(d(2026, 12, 10), b.dueDate)
        assertEquals("21", b.ref)
    }

    @Test fun futureDebitIsAutoPayDue() {
        val b = bill("Your EMI of Rs.1,250.00 will be debited on 05-10-26", FINANCE)
        assertEquals(BillKind.EMI, b.kind)
        assertEquals(BigDecimal("1250.00"), b.totalDue)
        assertEquals(d(2026, 10, 5), b.dueDate)
        assertTrue(b.autoPay)
    }

    @Test fun softRejectsOnlyWithoutDueDate() {
        val a = bill("Total due Rs 5,000, due on 05-01-27. Credit limit Rs 1,00,000", CARD)
        assertEquals(BigDecimal("5000"), a.totalDue)
        assertEquals(d(2027, 1, 5), a.dueDate)
        val b = bill("Total due Rs 2,400 Pay by 10-12-26 and get 5% cashback", CARD)
        assertEquals(BigDecimal("2400"), b.totalDue)
        assertEquals(d(2026, 12, 10), b.dueDate)
    }

    @Test fun billLabelVariants() {
        assertEquals(BigDecimal("499.00"), bill("Bill amount Rs 499.00 due on 10-12-26", TELECOM).totalDue)
        assertEquals(BigDecimal("1200"), bill("Your electricity bill for Nov is Rs 1,200", UTILITY).totalDue)
    }

    @Test fun simplyIsNotPayLater() {
        assertNotEquals(BillKind.PAY_LATER, bill("Your bill is simply Rs 300, due on 10-12-26", null).kind)
    }

    @Test fun refundAndCodAreNotBills() {
        assertNull(BillParser.parse("Refund amount of Rs 200 for your order will be credited by 15-12-2026.", null))
        assertNull(BillParser.parse("Your order will be delivered today. Amount due: Rs 499 (Cash on Delivery).", null))
        assertNull(BillParser.parse("Pay Rs 499 COD, amount due: Rs 499, last date 15-12-2026.", null))
    }

    @Test fun prepaidIsNotABill() {
        assertNull(BillParser.parse("Your Airtel prepaid pack expires on 20-12-2026. Last date to recharge: 20-12-2026.", TELECOM))
        assertNotNull(BillParser.parse("Your postpaid bill of Rs 500 is due on 20-12-2026. Recharge not needed.", TELECOM))
    }

    @Test fun pastDebitIsNotABill() {
        assertNull(BillParser.parse("EMI of Rs 2,000 for loan a/c XX4321 debited on 05-12-2026.", null))
        assertNotNull(BillParser.parse("EMI of Rs 2,000 for loan a/c XX4321 will be debited on 05-12-2026.", null))
    }

    @Test fun autopayRegisteredStillABill() {
        val b = bill("Autopay successfully registered. EMI of Rs 1,250 will be debited on 05-12-2026.", null)
        assertEquals(true, b.autoPay)
        assertEquals(d(2026, 12, 5), b.dueDate)
    }

    @Test fun upcomingAutoDebitsAreBills() {
        listOf(
            "Your bill of Rs 500 will be auto-debited on 05-12-2026.",
            "Your bill of Rs 500 is scheduled to be debited on 05-12-2026.",
            "Rs 500 will be auto debited on 05-12-2026 for your bill",
        ).forEach { assertEquals(d(2026, 12, 5), bill(it, null).dueDate, it) }
        assertEquals(true, bill("Your bill of Rs 500 will be auto-debited on 05-12-2026.", null).autoPay)
    }

    @Test fun autoPayWordings() {
        listOf(
            "Your Acme Finance EMI of Rs 1,200.00 is scheduled to be debited on 05-01-2027. Total due Rs 1,200.00.",
            "Your Acme Finance EMI of Rs 1,200.00 will be auto debited on 05-01-2027. Total due Rs 1,200.00.",
            "Your Acme Finance EMI of Rs 1,200.00 will be auto-debited on 05-01-2027. Total due Rs 1,200.00.",
            "Autopay is on for your credit card ending 4821. Total due Rs 900.00, due on 05-01-2027.",
        ).forEach { assertTrue(bill(it, null).autoPay, it) }
        assertFalse(bill("Your credit card ending 4821 total due Rs 900.00, due on 05-01-2027. Enable autopay to never miss a bill.", null).autoPay)
    }
}
