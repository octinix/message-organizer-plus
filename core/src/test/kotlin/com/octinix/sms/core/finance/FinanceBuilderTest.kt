package com.octinix.sms.core.finance

import com.octinix.sms.core.classify.Direction
import com.octinix.sms.core.sender.SenderDirectory
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class FinanceBuilderTest {
    private val dir = SenderDirectory.bundled()
    private val zone = ZoneOffset.UTC

    private fun ms(y: Int, mo: Int, d: Int, h: Int = 10) =
        LocalDateTime.of(y, mo, d, h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private val now = ms(2026, 12, 11)
    private fun build(vararg m: FinanceInput) = FinanceBuilder.build(m.toList(), dir, now, zone)
    private fun msg(uid: Long, key: String, date: Long, body: String) = FinanceInput(uid, key, key, date, body)

    @Test fun idfcVariantsMergeIntoOneAccount() {
        val s = build(
            msg(1, "IDFCFB", ms(2026, 12, 1), "Rs 500.00 debited from A/c XX9343 to ASHA STORES on 01-12-26. Bal Rs 9,500.00"),
            msg(2, "IDFCFB", ms(2026, 12, 3), "Rs 200.00 debited from A/c XXXXXXX9343 to RAVI KUMAR. Bal Rs 9,300.00"),
            msg(3, "IDFCFB", ms(2026, 12, 5), "Rs 1,000.00 credited to A/c XXXXX889343 from MEERA. Bal Rs 10,300.00"),
        )
        assertEquals(1, s.instruments.size)
        val i = s.instruments[0]
        assertEquals(InstrumentType.ACCOUNT, i.type)
        assertEquals("IDFC FIRST Bank", i.bank)
        assertEquals("9343", i.last4)
        assertEquals(BigDecimal("10300.00"), i.balance)
        assertEquals(ms(2026, 12, 5), i.balanceDate)
        assertEquals(listOf(3L, 2L, 1L), i.transactions.map { it.uid })
    }

    @Test fun twoSenderIdsOfOneBankGiveOneCard() {
        val s = build(
            msg(1, "FEDBNK", ms(2026, 12, 2), "Rs 450.00 spent on your Federal Bank Credit Card ending 8035 at CAFE ONE on 02-12-26."),
            msg(2, "FEDFIB", ms(2026, 12, 4), "Your Credit Card XX8035 bill: Total Amt Due Rs.3,210.00, Minimum Amt Due Rs.160.00, due date 18-Dec-26."),
            msg(3, "HDFCBK", ms(2026, 12, 3), "Rs 100.00 spent on your HDFC Bank Credit Card ending 9782 at SHOP ONE on 03-12-26."),
            msg(4, "HDFCBN", ms(2026, 12, 5), "Rs 250.00 spent on your HDFC Bank Credit Card ending 9782 at SHOP TWO on 05-12-26."),
        )
        assertEquals(listOf("Federal Bank" to "8035", "HDFC Bank" to "9782"), s.instruments.map { it.bank to it.last4 })
        val federal = s.instruments.first()
        assertEquals(listOf(1L), federal.transactions.map { it.uid })
        assertEquals(BigDecimal("3210.00"), federal.statement?.totalDue)
        assertEquals(listOf(4L, 3L), s.instruments.last().transactions.map { it.uid })
    }

    @Test fun sameLastFourAtTwoBanksStaysTwoCards() {
        val s = build(
            msg(1, "FEDBNK", ms(2026, 12, 2), "Rs 450.00 spent on your Federal Bank Credit Card ending 8035 at CAFE ONE on 02-12-26."),
            msg(2, "HDFCBK", ms(2026, 12, 3), "Rs 100.00 spent on your HDFC Bank Credit Card ending 8035 at SHOP ONE on 03-12-26."),
        )
        assertEquals(2, s.instruments.size)
    }

    @Test fun everyKnownSenderIdOfABankResolvesToItsName() {
        assertEquals("Federal Bank", dir.lookup("FEDFIB")?.name)
        assertEquals("HDFC Bank", dir.lookup("HDFCBN")?.name)
        assertEquals("Bandhan Bank", dir.lookup("BDNSMS")?.name)
    }

    @Test fun federalDebitCardWithBalance() {
        val s = build(
            msg(1, "FEDBNK", ms(2026, 12, 2), "Rs 450.00 spent on your Federal Bank Debit Card ending 1234 at CAFE ONE on 02-12-26. Avl Bal Rs 5,000.00"),
        )
        val i = s.instruments.single()
        assertEquals(InstrumentType.DEBIT_CARD, i.type)
        assertEquals("1234", i.last4)
        assertEquals(BigDecimal("5000.00"), i.balance)
        assertEquals(Direction.DEBIT, i.transactions.single().direction)
    }

    @Test fun creditCardBillFields() {
        val s = build(
            msg(1, "FEDSCP", ms(2026, 12, 6), "Your Credit Card XX4321 bill: Total Amt Due Rs.12,345.60, Minimum Amt Due Rs.617.28, due date 18-Dec-26. Available credit limit Rs 87,654.40, credit limit Rs 1,00,000. Pay now https://pay.example.com/x1."),
        )
        val i = s.instruments.single()
        assertEquals(InstrumentType.CREDIT_CARD, i.type)
        assertEquals("4321", i.last4)
        val st = assertNotNull(i.statement)
        assertEquals(BigDecimal("12345.60"), st.totalDue)
        assertEquals(BigDecimal("617.28"), st.minDue)
        assertEquals(LocalDate.of(2026, 12, 18), st.dueDate)
        assertEquals(BigDecimal("87654.40"), st.availableLimit)
        assertEquals(BigDecimal("100000"), st.creditLimit)
        assertEquals("https://pay.example.com/x1", st.payLink)
    }

    @Test fun walletFormsOnePerSender() {
        val s = build(
            msg(1, "AMZNPY", ms(2026, 12, 4), "Rs 120.00 paid from your Amazon Pay wallet to FRESH MART. Wallet balance Rs 800.00"),
            msg(2, "AMZNPY", ms(2026, 12, 5), "Rs 80.00 paid from your Amazon Pay wallet to BOOKSHOP. Wallet balance Rs 720.00"),
        )
        val i = s.instruments.single()
        assertEquals(InstrumentType.WALLET, i.type)
        assertNull(i.last4)
        assertEquals(BigDecimal("720.00"), i.balance)
        assertEquals(2, i.transactions.size)
        assertEquals(BigDecimal.ZERO, s.spentThisMonth)
    }

    @Test fun monthTotalsIgnoreOtherMonths() {
        val s = build(
            msg(1, "IDFCFB", ms(2026, 11, 30, 23), "Rs 999.00 debited from A/c XX9343 to OLD SHOP."),
            msg(2, "IDFCFB", ms(2026, 12, 2), "Rs 300.00 debited from A/c XX9343 to NEW SHOP."),
            msg(3, "IDFCFB", ms(2026, 12, 3), "Rs 700.00 credited to A/c XX9343 from MEERA."),
        )
        assertEquals(BigDecimal("300.00"), s.spentThisMonth)
        assertEquals(BigDecimal("700.00"), s.receivedThisMonth)
    }

    @Test fun mixedMessagesPickHighestPriorityTypeAndKeepStatement() {
        val s = build(
            msg(1, "FEDBNK", ms(2026, 12, 2), "Rs 450.00 spent on your Bank Card XX4321 at CAFE ONE on 02-12-26."),
            msg(2, "FEDBNK", ms(2026, 12, 4), "Rs 90.00 spent on your Bank Card XX4321 at BOOKSHOP on 04-12-26."),
            msg(3, "FEDBNK", ms(2026, 12, 6), "Your Credit Card XX4321 bill: Total Amt Due Rs.2,000, Minimum Amt Due Rs.100, due date 18-Dec-26."),
        )
        val i = s.instruments.single()
        assertEquals(InstrumentType.CREDIT_CARD, i.type)
        assertEquals(BigDecimal("100"), i.statement?.minDue)
        assertEquals(2, i.transactions.size)
    }

    @Test fun cardSenderIsCreditCard() {
        val s = build(msg(1, "FEDSCP", ms(2026, 12, 2), "Rs 450.00 spent on your Card XX7777 at CAFE ONE on 02-12-26."))
        assertEquals(InstrumentType.CREDIT_CARD, s.instruments.single().type)
    }

    @Test fun spendAlertWithOutstandingDoesNotReplaceBill() {
        val s = build(
            msg(1, "FEDSCP", ms(2026, 12, 6), "Credit Card XX4321: Total Amt Due Rs.2,000, Minimum Amt Due Rs.100, due date 18-Dec-26. Credit limit Rs 50,000."),
            msg(2, "FEDSCP", ms(2026, 12, 8), "Rs 300.00 spent on Card XX4321 at SHOP ONE. Total outstanding Rs 5,000"),
            msg(3, "FEDSCP", ms(2026, 12, 9), "Card XX4321 reminder: Minimum Amt Due Rs.120."),
        )
        val st = assertNotNull(s.instruments.single().statement)
        assertEquals(BigDecimal("120"), st.minDue)
        assertEquals(LocalDate.of(2026, 12, 18), st.dueDate)
        assertEquals(BigDecimal("2000"), st.totalDue)
        assertEquals(BigDecimal("50000"), st.creditLimit)
    }

    @Test fun upiToPaytmHandleStaysAccount() {
        val s = build(
            msg(1, "IDFCFB", ms(2026, 12, 2), "Rs 250.00 debited from A/c XX9343 to paytmqr12ab@paytm via UPI."),
        )
        assertEquals(InstrumentType.ACCOUNT, s.instruments.single().type)
        assertEquals(BigDecimal("250.00"), s.spentThisMonth)
    }

    @Test fun postpaidBillIsNotACreditCard() {
        val s = build(
            msg(1, "AIRTEL", ms(2026, 12, 6), "Your Airtel postpaid bill for A/c XX1234 is Rs.799.00, due on 20-Dec-26. Pay at https://pay.airtel.example/b"),
        )
        assertEquals(emptyList(), s.instruments.filter { it.type == InstrumentType.CREDIT_CARD })
    }

    @Test fun emiReminderIsNotACreditCardAndKeepsAccount() {
        val s = build(
            msg(1, "IDFCFB", ms(2026, 12, 1), "Rs 500.00 debited from A/c XX1234 to ASHA STORES. Bal Rs 9,500.00"),
            msg(2, "IDFCFB", ms(2026, 12, 6), "Your EMI of Rs.2,500.00 is due on 05-Jan-27 for A/c XX1234. Keep funds ready."),
        )
        val i = s.instruments.single()
        assertEquals(InstrumentType.ACCOUNT, i.type)
        assertNull(i.statement)
    }

    @Test fun paymentLinkOnlyFromBankOrCardSender() {
        val body = "Your Credit Card XX4321 bill: Minimum Amt Due Rs.100, due date 18-Dec-26. Pay https://pay.example.com/x1"
        val outside = build(msg(1, "UNKNWN", ms(2026, 12, 6), body)).instruments.single()
        assertNull(outside.statement?.payLink)
        val card = build(msg(1, "FEDSCP", ms(2026, 12, 6), body)).instruments.single()
        assertEquals("https://pay.example.com/x1", card.statement?.payLink)
        val http = build(msg(1, "FEDSCP", ms(2026, 12, 6), body.replace("https", "http"))).instruments.single()
        assertNull(http.statement?.payLink)
    }

    private val tollBody = "Rs.460.0 paid for Kheri Plaza KM 214 on 11-Dec-2026 21:29:26 for MH12XY0001 via Federal Bank FASTag. Bal Rs.1140.0"
    private val rechargeBody = "Your Federal Bank FASTag is credited with Rs.200 on 11-12-2026 through BBPS. Avl. Bal is 1340"
    private val passBody = "Your vehicle MH12XY0001 crossed Rampur Toll Plaza on 11-Dec-2026 at 12:36:57 under your Annual Pass."

    @Test fun fastagBecomesOwnInstrument() {
        val s = build(
            msg(1, "FEDFST", ms(2026, 12, 11, 9), tollBody),
            msg(2, "FEDFST", ms(2026, 12, 11, 10), rechargeBody),
            msg(3, "FEDFST", ms(2026, 12, 11, 8), passBody),
        )
        assertEquals(1, s.instruments.size)
        val i = s.instruments[0]
        assertEquals("fastag|Federal Bank|MH12XY0001", i.key)
        assertEquals(InstrumentType.FASTAG, i.type)
        assertEquals("Federal Bank", i.bank)
        assertNull(i.last4)
        assertEquals(BigDecimal("1340"), i.balance)
        assertEquals(listOf(2L, 1L, 3L), i.transactions.map { it.uid })
        val byUid = i.transactions.associateBy { it.uid }
        assertEquals(Direction.DEBIT, byUid.getValue(1).direction)
        assertEquals(BigDecimal("460.0"), byUid.getValue(1).amount)
        assertEquals("Kheri Plaza KM 214", byUid.getValue(1).counterparty)
        assertEquals(Direction.CREDIT, byUid.getValue(2).direction)
        assertEquals(Direction.DEBIT, byUid.getValue(3).direction)
        assertEquals(0, BigDecimal.ZERO.compareTo(byUid.getValue(3).amount))
        assertEquals("Annual Pass", byUid.getValue(3).counterparty)
    }

    @Test fun fastagNotInMonthlyTotals() {
        val s = build(
            msg(1, "FEDFST", ms(2026, 12, 11, 9), tollBody),
            msg(2, "FEDFST", ms(2026, 12, 11, 10), rechargeBody),
        )
        assertEquals(1, s.instruments.size)
        assertEquals(0, BigDecimal.ZERO.compareTo(s.spentThisMonth))
        assertEquals(0, BigDecimal.ZERO.compareTo(s.receivedThisMonth))
    }

    @Test fun fastagNotAlsoBankTxn() {
        val s = build(msg(1, "FEDFST", ms(2026, 12, 11, 9), tollBody))
        assertEquals(listOf(InstrumentType.FASTAG), s.instruments.map { it.type })
        assertEquals(1, s.instruments[0].transactions.size)
    }

    @Test fun fastagLowBalanceIsNotATransaction() {
        val s = build(
            msg(1, "FEDFST", ms(2026, 12, 11, 9), tollBody),
            msg(2, "FEDFST", ms(2026, 12, 11, 10), "Your Federal Bank FASTag balance is low. Bal Rs.90.0. Please recharge."),
        )
        val i = s.instruments.single()
        assertEquals(listOf(1L), i.transactions.map { it.uid })
        assertEquals(BigDecimal("90.0"), i.balance)
    }
}
