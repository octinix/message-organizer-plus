package com.octinix.sms.core.reminder

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PaymentParserTest {
    private fun check(body: String, amount: String, ref: String?) {
        val p = PaymentParser.parse(body)
        assertNotNull(p, body)
        assertEquals(BigDecimal(amount), p.amount, body)
        assertEquals(ref, p.ref, body)
    }

    @Test fun payments() {
        check("We have received payment of Rs.2,716.00 via BBPS & the same has been credited to your SBI Credit Card.", "2716.00", null)
        check("Online Payment of Rs.3900 was credited to your card ending 5521 on 02-11-25.", "3900", "5521")
        check("Payment of INR 100 has been received towards your Axis Bank Credit Card XX7310.", "100", "7310")
        check("Yay! We've received your payment of ₹2,000.00 towards your Scapia Federal credit card.", "2000.00", null)
        check("Thank you for your payment of Rs. 1,063.82 for Airtel mobile 98XXXXXX21.", "1063.82", "21")
        check("Premium of Rs. 12450 received for policy XXXXX6789. Thank you.", "12450", "6789")
        check("Payment of Rs. 2,180.00 received for Connection No. 1234567890. Thank you.", "2180.00", "7890")
        check("Thank you! We have received your repayment of Rs. 2,354.11.", "2354.11", null)
    }

    @Test fun moreSuccessWording() {
        check("Your bill payment of Rs.2,716.00 for SBI Credit Card XX4821 is successful.", "2716.00", "4821")
        check("Your payment of Rs 3,900 towards HDFC Bank Credit Card XX5521 has been successfully processed.", "3900", "5521")
        check("Payment of Rs 5,000 received towards your credit card XX7310. Total due now Rs 0.00", "5000", "7310")
    }

    @Test fun notPayments() {
        listOf(
            "Rs 1200.00 credited to A/c XXXXXXX9343 on 11-12-26. Bal Rs 8,400.00",
            "Payment of Rs 2,300 received in A/c XXXXX889343 on 09-12-26.",
            "Payment of Rs 500 received from RAHUL via UPI in your a/c XX2201",
            "Your payment of Rs 500 to SHOPCO failed.",
            "Payment of Rs 1,063.82 is due on 07-12-26.",
            "Your OTP for payment of Rs 2,716 is 482913.",
            "Your Airtel bill of Rs 1,063.82 for 98XXXXXX21 is generated. Pay by 07-12-26. Ignore if payment already made. Thank you",
            "Premium payment reminder: Rs 12450 for policy XXXXX6789 payable by 28-12-26. Thank you.",
            "Your A/c XX1234 is credited with Rs 500.00 on 11-12-26 by UPI payment from RAHUL.",
            "Payment of Rs 2,300 received in your Savings Account XX9343 from RAHUL.",
            "Refund of Rs 500 for your payment at SHOPCO has been credited to your card ending 7310.",
            "Cashback of Rs 50 credited to your Axis Bank Credit Card XX7310 for your bill payment.",
            "Thank you for the payment of Rs 499 to NETFLIX using your credit card XX7310.",
            "Thank you! Payment of Rs.500 received for your Federal Bank FASTag MH12XY0001.",
        ).forEach { assertNull(PaymentParser.parse(it), it) }
    }

    @Test fun pnrUpiAndNextDue() {
        assertNull(PaymentParser.parse("Payment of Rs 2,345.50 successful for PNR 4512345678, TRN 12004, DOJ 15-12-26, CC, NDLS-LKO"))
        assertNull(PaymentParser.parse("UPI payment of Rs 200 to grocer@okbank successful. UPI Ref 612345678901"))
        check("Thank you for your payment of Rs 5,000 towards Credit Card XX1234. Next due date 05-01-2027.", "5000", "1234")
    }

    @Test fun paymentAmountPreferredOverOutstanding() {
        check("Outstanding Rs 20,000.00. Payment of Rs 5,000.00 received towards your credit card XX7310.", "5000.00", "7310")
        check("Outstanding Rs 20,000.00. Payment received: Rs 5,000.00 towards your credit card XX7310.", "5000.00", "7310")
    }

    @Test fun upiReceiptNeedsCard() {
        assertNull(PaymentParser.parse("Your payment of Rs 4,922 to SHOPCO via UPI is successful."))
        check("Your UPI payment of Rs 4,922 towards credit card XX7310 is successful.", "4922", "7310")
    }

    @Test fun amountBeforePaidWordWinsOverOutstanding() {
        check("Rs 5,000.00 payment received towards your credit card XX7310. Outstanding Rs 15,000.00", "5000.00", "7310")
        check("Outstanding Rs 15,000.00. Rs 5,000.00 payment received towards your credit card XX7310.", "5000.00", "7310")
        check("Total due Rs 15,000.00. Payment of Rs 5,000.00 received towards your credit card XX7310.", "5000.00", "7310")
    }
}
