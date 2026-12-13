package com.octinix.sms.core.reminder

import com.octinix.sms.core.finance.FinanceInput
import com.octinix.sms.core.sender.SenderDirectory
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderBuilderTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val dir = SenderDirectory.bundled()

    private fun at(s: String): Long = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun msg(uid: Long, key: String, name: String, at: String, body: String) =
        FinanceInput(uid, key, name, at(at), body)
    private fun build(now: String, vararg m: FinanceInput) = ReminderBuilder.build(m.toList(), dir, at(now), zone)
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    private val sbiDue = "Dear Cardholder, outstanding of Rs. 54,320.00 on your credit card ending 4821 is due on 06-OCT-26. Min. Amount Due: Rs. 2,716.00. Pay now via https://sbicard.com/quickpaynet"
    private val sbiPaid = "We have received payment of Rs.2,716.00 via BBPS & the same has been credited to your SBI Credit Card."
    private val airtel = "Your bill for 98XXXXXX21 dated 27-NOV-2026 is ready. Amount due: Rs 1,063.82 Due by: 07-DEC-2026 If you pay after the due date: Rs 1,181.82. Pay now via Airtel app: i.airtel.in/bill_landing"
    private val hdfc = "HDFC Bank Credit Card XX5521 Statement: Total due: Rs.23,410.00 Min.due: Rs.1,180.00 Pay by 04-11-2025 Pay: https:hdfcbk.io/k/Ab12Cd"
    private val booked = "PNR:4512345678,TRN:12004,DOJ:15-12-26,CC,NDLS-LKO,DP:06:10,Boarding at NDLS only,\nP1-C3,45"
    private val chart = "PNR 4512345678, Train 12004, Dt 15-12-26, CC, Chart prepared. P1-C3,45"
    private val cancel = "Your PNR 4512345678 for Train 12004 on 15-12-26 has been cancelled. Refund of Rs 1,240 will be credited."
    private val tollLow = "Rs.460.0 paid for Kheri Plaza-KM 214 on 25-Oct-2026 21:29:26 for MH12XY0001 via Federal Bank FASTag. Bal Rs.140.0"
    private val recharge = "Your Federal Bank FASTag is credited with Rs.200 on 25-10-2026 through BBPS. Avl. Bal is 600"

    @Test fun statementAndDueSoonMerge() {
        val r = build(
            "2026-11-06T10:00",
            msg(1, "FEDSCP", "Scapia", "2026-10-20T10:00", "Your Scapia Federal credit card statement for OCTOBER-2026 is here. Total due Rs 8,240.50, pay by 08-11-2026."),
            msg(2, "FEDSCP", "Scapia", "2026-11-06T09:00", "Your Scapia Federal credit card bill is due in 2 days! Click here to pay - https://scapia.club/p/xy12"),
        )
        assertEquals(1, r.size)
        val x = r[0]
        assertEquals(ReminderKind.BILL, x.kind)
        assertEquals(d(2026, 11, 8), x.dueDate)
        assertEquals(BigDecimal("8240.50"), x.bill?.totalDue)
        assertEquals(listOf(2L, 1L), x.sourceUids)
        assertEquals(ReminderStatus.UPCOMING, x.status)
        assertEquals(listOf(at("2026-11-08T09:00")), x.alerts)
    }

    @Test fun paymentMarksPaid() {
        val r = build("2026-10-02T10:00", msg(1, "SBICRD", "SBI", "2026-09-20T10:00", sbiDue), msg(2, "SBICRD", "SBI", "2026-10-01T10:00", sbiPaid))
        assertEquals(1, r.size)
        assertEquals(ReminderStatus.PAID, r[0].status)
        assertEquals(BigDecimal("2716.00"), r[0].paidAmount)
        assertEquals(2L, r[0].paidUid)
        assertTrue(r[0].alerts.isEmpty())
    }

    @Test fun otherCardPaymentDoesNotMatch() {
        val r = build(
            "2026-07-21T10:00",
            msg(1, "AXISBK", "Axis", "2026-07-12T10:00", "Your statement for Axis Bank Credit Card no. XX7310 is generated. Due on: 30-07-26 Total amt: INR Dr. 98,450.71 Min amt due: INR Dr. 4,922.00 Pay at axis.bank.in/ccpaynow"),
            msg(2, "AXISBK", "Axis", "2026-07-20T10:00", "Payment of INR 4,922 has been received towards your Axis Bank Credit Card XX9999."),
        )
        assertEquals(1, r.size)
        assertEquals(ReminderStatus.UPCOMING, r[0].status)
    }

    @Test fun paymentIsNotABill() {
        assertTrue(build("2026-10-02T10:00", msg(1, "SBICRD", "SBI", "2026-10-01T10:00", sbiPaid)).isEmpty())
    }

    @Test fun overdueDays() {
        val r = build("2026-12-10T12:00", msg(1, "AIRTEL", "Airtel", "2026-11-27T10:00", airtel))
        assertEquals(ReminderStatus.OVERDUE, r[0].status)
        assertEquals(3, r[0].overdueDays)
        assertTrue(r[0].alerts.isEmpty())
    }

    @Test fun supersededBillIsDone() {
        val r = build(
            "2025-12-01T10:00",
            msg(1, "HDFCBK", "HDFC", "2025-10-15T10:00", hdfc),
            msg(2, "HDFCBK", "HDFC", "2025-11-15T10:00", hdfc.replace("04-11-2025", "04-12-2025")),
        )
        assertEquals(2, r.size)
        assertEquals(d(2025, 12, 4), r[0].dueDate)
        assertEquals(ReminderStatus.UPCOMING, r[0].status)
        assertEquals(d(2025, 11, 4), r[1].dueDate)
        assertEquals(ReminderStatus.DONE, r[1].status)
    }

    @Test fun uppclHindiKeepsDisconnectDate() {
        val r = build("2026-12-01T10:00", msg(1, "UPPCLT", "UPPCL", "2026-11-28T10:00", "कनेक्शन 1234567890 कुल बकाया: ₹ 2,180.00 देय तिथि: 06-12-26 विच्छेदन तिथि: 13-12-26"))
        assertEquals(d(2026, 12, 6), r[0].dueDate)
        assertEquals(d(2026, 12, 13), r[0].bill?.disconnectDate)
        assertNull(r[0].payLink)
    }

    @Test fun trainAlertAndUpdates() {
        val a = msg(1, "IRCTCI", "IRCTC", "2026-12-01T10:00", booked)
        val b = msg(2, "IRCTCI", "IRCTC", "2026-12-14T20:00", chart)
        val r = build("2026-12-14T21:00", a, b)
        assertEquals(1, r.size)
        assertEquals(ReminderKind.TRAIN, r[0].kind)
        assertEquals(TrainStatus.CHART_PREPARED, r[0].train?.status)
        assertEquals(LocalTime.of(6, 10), r[0].train?.departure)
        assertEquals(listOf(at("2026-12-15T03:10")), r[0].alerts)
        val c = msg(3, "IRCTCI", "IRCTC", "2026-12-14T22:00", cancel)
        assertEquals(ReminderStatus.DONE, build("2026-12-14T23:00", a, b, c)[0].status)
    }

    @Test fun deliveryDoneWhenDelivered() {
        val r = build(
            "2026-12-12T18:00",
            msg(1, "57575022", "Amazon", "2026-12-10T10:00", "Shipped: Your package with Steel Water Bottle will be delivered by Sun, 14 Dec. Track: https://amzn.example/t/1"),
            msg(2, "57575022", "Amazon", "2026-12-12T15:00", "Delivered: Your package with Steel Water Bottle was delivered."),
        )
        assertEquals(1, r.size)
        assertEquals(ReminderKind.DELIVERY, r[0].kind)
        assertEquals(ReminderStatus.DONE, r[0].status)
    }

    @Test fun fastagLowThenRecharged() {
        val a = msg(1, "FEDBNK", "Federal Bank", "2026-10-25T21:29", tollLow)
        val r = build("2026-10-25T22:00", a)
        assertEquals(1, r.size)
        assertEquals(ReminderKind.FASTAG_LOW, r[0].kind)
        assertEquals(BigDecimal("140.0"), r[0].fastag?.balance)
        assertEquals(ReminderStatus.UPCOMING, r[0].status)
        assertNull(r[0].dueDate)
        assertTrue(build("2026-10-26T12:00", a, msg(2, "FEDBNK", "Federal Bank", "2026-10-26T10:00", recharge)).none { it.kind == ReminderKind.FASTAG_LOW })
    }

    @Test fun personalNumbersIgnored() {
        assertTrue(build("2026-12-10T12:00", msg(1, "+919800000001", "Friend", "2026-11-27T10:00", airtel)).isEmpty())
        assertTrue(build("2026-12-10T12:00", msg(1, "9800000001", "Friend", "2026-11-27T10:00", airtel)).isEmpty())
    }

    @Test fun openBeforeClosed() {
        val r = build(
            "2026-12-10T12:00",
            msg(1, "SBICRD", "SBI", "2026-09-20T10:00", sbiDue),
            msg(2, "SBICRD", "SBI", "2026-10-01T10:00", sbiPaid),
            msg(3, "AIRTEL", "Airtel", "2026-11-27T10:00", airtel),
        )
        assertEquals(2, r.size)
        assertEquals(ReminderStatus.OVERDUE, r[0].status)
        assertEquals(ReminderStatus.PAID, r[1].status)
        assertNotNull(r[1].paidUid)
    }

    @Test fun shoppingSenderGivesNoBill() {
        assertTrue(build("2026-12-12T10:00", msg(1, "FLPKRT", "Flipkart", "2026-12-12T09:00",
            "Your order with Blue Kettle will be delivered today. Amount due: Rs 499 (Cash on Delivery).")).none { it.kind == ReminderKind.BILL })
        assertTrue(build("2026-12-12T10:00", msg(1, "FLPKRT", "Flipkart", "2026-12-12T09:00",
            "Your package with Blue Kettle was delivered. Payment of Rs 499 received in cash.")).none { it.kind == ReminderKind.BILL })
    }

    @Test fun billWithoutDueDateClosesAfter45Days() {
        val m = msg(1, "AIRTEL", "Airtel", "2026-10-01T10:00", "Your Airtel bill of Rs 700 is overdue. Total amount due: Rs 700")
        assertEquals(ReminderStatus.OVERDUE, build("2026-10-20T10:00", m)[0].status)
        assertEquals(ReminderStatus.DONE, build("2026-11-20T10:00", m)[0].status)
    }

    @Test fun pnrPaymentGivesTrain() {
        val r = build("2026-12-10T10:00", msg(1, "IRCTCI", "IRCTC", "2026-12-09T10:00",
            "Payment of Rs 2,345.50 successful for PNR 4512345678, TRN 12004, DOJ 15-12-26, CC, NDLS-LKO"))
        assertEquals(1, r.size)
        assertEquals(ReminderKind.TRAIN, r[0].kind)
    }

    @Test fun prepaidGivesPlanExpiry() {
        val r = build("2026-12-10T10:00", msg(1, "AIRTEL", "Airtel", "2026-12-09T10:00",
            "Your Airtel prepaid pack expires on 20-12-2026. Last date to recharge: 20-12-2026."))
        assertEquals(1, r.size)
        assertEquals(ReminderKind.PLAN_EXPIRY, r[0].kind)
    }

    @Test fun fastagRechargeClearsLowByIssuer() {
        val low = "Rs.460.0 paid for Kheri Plaza-KM 214 on 25-Oct-2026 21:29:26 for MH12XY0001 via SHOPCO Bank FASTag. Bal Rs.140.0"
        val a = msg(1, "FEDBNK", "Federal Bank", "2026-10-25T21:29", low)
        assertEquals(1, build("2026-10-25T22:00", a).size)
        val rc = msg(2, "FEDBNK", "Federal Bank", "2026-10-26T10:00", "Your SHOPCO Bank FASTag is recharged with Rs.500")
        assertTrue(build("2026-10-26T12:00", a, rc).none { it.kind == ReminderKind.FASTAG_LOW })
        val rc2 = msg(2, "FEDBNK", "Federal Bank", "2026-10-26T10:00", "Your SHOPCO Bank FASTag is credited with Rs.500. Avl. Bal is 640")
        assertTrue(build("2026-10-26T12:00", a, rc2).none { it.kind == ReminderKind.FASTAG_LOW })
    }

    @Test fun deliveryItemOnlyMergesWithTracking() {
        val r = build("2026-12-12T18:00",
            msg(1, "57575022", "Amazon", "2026-12-10T10:00", "Shipped: Your package with Blue Kettle will be delivered by Sun, 14 Dec. AWB 123456789"),
            msg(2, "57575022", "Amazon", "2026-12-12T15:00", "Delivered: Your package with Blue Kettle was delivered."))
        assertEquals(1, r.size)
        assertEquals(ReminderStatus.DONE, r[0].status)
    }

    private val axisStmt = "Your statement for Axis Bank Credit Card no. XX7310 is generated. Due on: 30-07-26 Total amt: INR Dr. 98,450.71 Min amt due: INR Dr. 4,922.00 Pay at axis.bank.in/ccpaynow"

    @Test fun statementWithCardAndReminderWithoutJoinOneBill() {
        val r = build(
            "2026-07-25T10:00",
            msg(1, "AXISBK", "Axis", "2026-07-12T10:00", axisStmt),
            msg(2, "AXISBK", "Axis", "2026-07-24T10:00", "Reminder: Your Axis Bank Credit Card bill of INR 98,450.71 is due on 30-07-26. Pay now to avoid late fee."),
        )
        assertEquals(1, r.size)
        assertEquals(listOf(2L, 1L), r[0].sourceUids)
        assertEquals("7310", r[0].bill?.ref)
    }

    @Test fun refLessReminderStaysApartWhenTwoCardsOpen() {
        val r = build(
            "2026-07-25T10:00",
            msg(1, "AXISBK", "Axis", "2026-07-12T10:00", axisStmt),
            msg(2, "AXISBK", "Axis", "2026-07-13T10:00", axisStmt.replace("XX7310", "XX9999")),
            msg(3, "AXISBK", "Axis", "2026-07-24T10:00", "Reminder: Your Axis Bank Credit Card bill of INR 1,000.00 is due on 31-07-26. Pay now to avoid late fee."),
        )
        assertEquals(3, r.size)
        assertTrue(r.any { it.sourceUids == listOf(3L) })
    }

    @Test fun planExpiryMaskedAndRenewalWithoutNumberJoin() {
        val r = build(
            "2026-12-12T10:00",
            msg(1, "AIRTEL", "Airtel", "2026-12-10T10:00", "Your Airtel prepaid plan for 98XXXXXX21 expires on 20-12-2026. Recharge now."),
            msg(2, "AIRTEL", "Airtel", "2026-12-11T10:00", "Your Airtel prepaid plan expires on 20-12-2026. Renew today."),
        )
        assertEquals(1, r.size)
        assertEquals(listOf(2L, 1L), r[0].sourceUids)
    }

    @Test fun dueInDaysOneDayOffJoinsStatement() {
        val r = build(
            "2026-11-06T10:00",
            msg(1, "FEDSCP", "Scapia", "2026-10-20T10:00", "Your Scapia Federal credit card statement for OCTOBER-2026 is here. Total due Rs 8,240.50, pay by 08-11-2026."),
            msg(2, "FEDSCP", "Scapia", "2026-11-06T09:00", "Your Scapia Federal credit card bill is due in 3 days! Click here to pay - https://scapia.club/p/xy12"),
        )
        assertEquals(1, r.size)
        assertEquals(d(2026, 11, 8), r[0].dueDate)
        assertEquals(2, r[0].sourceUids.size)
    }

    @Test fun billSilentSixtyDaysAfterDueIsDone() {
        val m = msg(1, "AXISBK", "Axis", "2026-07-12T10:00", axisStmt)
        assertEquals(ReminderStatus.OVERDUE, build("2026-09-20T10:00", m)[0].status)
        val r = build("2026-10-01T10:00", m)
        assertEquals(ReminderStatus.DONE, r[0].status)
        assertEquals(0, r[0].overdueDays)
        val later = msg(2, "AXISBK", "Axis", "2026-08-05T10:00", "Reminder: Your Axis Bank Credit Card XX7310 payment of INR 98,450.71 was due on 30-07-26 and is overdue.")
        assertEquals(ReminderStatus.OVERDUE, build("2026-10-01T10:00", m, later)[0].status)
    }

    @Test fun shoppingSenderCardBillIsRead() {
        val r = build("2026-12-20T10:00", msg(1, "57575022", "Amazon", "2026-12-15T09:00",
            "Your Amazon Pay ICICI credit card statement is ready. Total due Rs 3,200.00, due on 05-01-2027. Card ending 4455."))
        assertEquals(1, r.size)
        assertEquals(ReminderKind.BILL, r[0].kind)
        assertEquals(BigDecimal("3200.00"), r[0].bill?.totalDue)
    }

    @Test fun merchantUpiWithoutVpaDoesNotMarkPaid() {
        val r = build("2026-07-21T10:00",
            msg(1, "AXISBK", "Axis", "2026-07-12T10:00", axisStmt),
            msg(2, "AXISBK", "Axis", "2026-07-20T10:00", "Your payment of Rs 4,922 to SHOPCO via UPI is successful."))
        assertEquals(1, r.size)
        assertEquals(ReminderStatus.UPCOMING, r[0].status)
    }

    @Test fun fastagLowBalanceAloneGivesReminder() {
        val r = build("2026-10-25T22:00", msg(1, "FEDBNK", "Federal Bank", "2026-10-25T21:29",
            "Your Federal Bank FASTag balance is low. Bal Rs.140.0. Please recharge."))
        assertEquals(1, r.size)
        assertEquals(ReminderKind.FASTAG_LOW, r[0].kind)
        assertEquals(BigDecimal("140.0"), r[0].fastag?.balance)
        assertTrue(build("2026-10-25T22:00", msg(1, "FEDBNK", "Federal Bank", "2026-10-25T21:29",
            "Your Federal Bank FASTag balance is low. Bal Rs.900.0. Please recharge.")).isEmpty())
    }

    @Test fun billStillRemindedAtNinetyDaysIsOverdue() {
        val m = msg(1, "AXISBK", "Axis", "2026-07-12T10:00", axisStmt)
        val late = msg(2, "AXISBK", "Axis", "2026-10-25T10:00", "Reminder: Your Axis Bank Credit Card XX7310 payment of INR 98,450.71 was due on 30-07-26 and is overdue.")
        val r = build("2026-11-05T10:00", m, late)
        assertEquals(ReminderStatus.OVERDUE, r[0].status)
        assertEquals(ReminderStatus.DONE, build("2026-11-05T10:00", m)[0].status)
    }

    @Test fun shoppingSenderCardWordWithoutBillWordIsNotABill() {
        assertTrue(build("2026-12-12T10:00", msg(1, "FLPKRT", "Flipkart", "2026-12-12T09:00",
            "Order placed! No cost EMI available on your credit card. Pay Rs 499 at delivery.")).none { it.kind == ReminderKind.BILL })
        assertTrue(build("2026-12-12T10:00", msg(1, "FLPKRT", "Flipkart", "2026-12-12T09:00",
            "Thanks for ordering. Pay with credit card at delivery and save Rs 50.")).none { it.kind == ReminderKind.BILL })
    }
}
