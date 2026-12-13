package com.octinix.sms.core.classify

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TransactionParserTest {
    private fun t(body: String, dir: Direction, amount: String, account: String?, who: String?) =
        assertEquals(Transaction(dir, BigDecimal(amount), account, who), TransactionParser.parse(body)?.copy(balance = null), body)

    private fun none(body: String) = assertNull(TransactionParser.parse(body), body)

    @Test fun federalUpiDebit() = t(
        "Debited Rs 3296.23 from a/c X2684 on 10Dec26 20:44 via UPI to KAPIL DEV VY. Ref 671004437033.Bal Rs 4903.33. Not you?Call 18004251199 -Federal Bank",
        Direction.DEBIT, "3296.23", "X2684", "KAPIL DEV VY",
    )

    @Test fun hdfcUpiSent() = t(
        "Sent Rs.500.00 From HDFC Bank A/C *1234 To SWIGGY On 10/12/26 Ref 634512345678 Not You? Call 18002586161",
        Direction.DEBIT, "500.00", "X1234", "SWIGGY",
    )

    @Test fun hdfcCreditViaVpa() = t(
        "Credit Alert! Rs.1,250.00 credited to HDFC Bank A/c XX1234 on 10-12-26 from VPA rahul@okhdfc (UPI 634512345678)",
        Direction.CREDIT, "1250.00", "X1234", "rahul",
    )

    @Test fun sbiDebitTransfer() = t(
        "Dear Customer, your A/c X1234 debited by Rs.2,000 on 10Dec26 trf to RAMESH KUMAR Refno 634512345678. If not you, call 1800111109",
        Direction.DEBIT, "2000", "X1234", "RAMESH KUMAR",
    )

    @Test fun sbiCreditTransfer() = t(
        "Your A/c X1234 credited by Rs.15000.50 on 10Dec26 by transfer from SURESH RAO (Ref no 634512345678)",
        Direction.CREDIT, "15000.50", "X1234", "SURESH RAO",
    )

    @Test fun iciciDebitNoPayee() = t(
        "ICICI Bank Acct XX123456 debited for Rs 500.00 on 10-Dec-26; KAPIL credited. UPI:634512345678. Call 18002662 for dispute.",
        Direction.DEBIT, "500.00", "X3456", null,
    )

    @Test fun iciciCardSpend() = t(
        "INR 1,499.00 spent using ICICI Bank Card XX4321 on 10-Dec-26 on AMAZON. Avl Limit: INR 48,501.00.",
        Direction.DEBIT, "1499.00", "X4321", "AMAZON",
    )

    @Test fun axisDebitInfo() = t(
        "INR 750.00 debited from A/c no. XX9876 on 10-12-26 10:15:00 IST. Info- UPI/P2M/634512345678/ZOMATO. Avl Bal INR 12,345.67",
        Direction.DEBIT, "750.00", "X9876", "ZOMATO",
    )

    @Test fun kotakSent() = t(
        "Sent Rs.300.00 from Kotak Bank AC X5678 to anita@ybl on 10-12-26.UPI Ref 634512345678.",
        Direction.DEBIT, "300.00", "X5678", "anita",
    )

    @Test fun kotakReceived() = t(
        "Received Rs.300.00 in your Kotak Bank AC X5678 from vikas@paytm on 10-12-26.UPI Ref 634512345678.",
        Direction.CREDIT, "300.00", "X5678", "vikas",
    )

    @Test fun paytmPaid() = t(
        "Paid Rs.120 to CHAI POINT from Paytm Balance. Updated Balance: Rs.880",
        Direction.DEBIT, "120", null, "CHAI POINT",
    )

    @Test fun creditCardSpendAt() = t(
        "Rs 2,350.00 spent on your SBI Credit Card ending 4455 at BIGBASKET on 10/12/26. Available limit Rs 80,000",
        Direction.DEBIT, "2350.00", "X4455", "BIGBASKET",
    )

    @Test fun salaryCredit() = t(
        "Your A/c XX1234 is credited with INR 1,23,456.50 on 01-Dec-26 by ACME LTD SALARY. Avl Bal INR 1,50,000.00",
        Direction.CREDIT, "123456.50", "X1234", "ACME LTD",
    )

    @Test fun rupeeSymbolAndWithdrawal() = t(
        "₹5,000 withdrawn from A/c ending 7788 at SBI ATM ANDHERI on 10-12-26. Avl Bal ₹20,000",
        Direction.DEBIT, "5000", "X7788", "SBI ATM ANDHERI",
    )

    @Test fun hasBeenDebitedWithAccountNumber() = t(
        "Dear Customer, Rs. 899.00 has been debited from your account 123456789012 towards NETFLIX on 10-12-26.",
        Direction.DEBIT, "899.00", "X9012", "NETFLIX",
    )

    @Test fun refundCredit() = t(
        "Refund of Rs 450.00 for your order has been credited to a/c XX1234 on 10-12-26.",
        Direction.CREDIT, "450.00", "X1234", null,
    )

    @Test fun payeeIsCappedAt24() = assertEquals(
        "ABCDEFGHIJ KLMNOPQRST U\u2026",
        TransactionParser.parse("Debited Rs 10 from a/c X1234 to ABCDEFGHIJ KLMNOPQRST UVWXYZ ABCD. Ref 1")!!.counterparty,
    )

    @Test fun axisCardTrailingMerchant() = t(
        "Spent Card no. XX1234 INR 500 11-12-26 10:00:00 SWIGGY Avl Lmt INR 5000",
        Direction.DEBIT, "500", "X1234", "SWIGGY",
    )

    @Test fun vpaDomainDropped() = t(
        "Sent Rs.80.00 from Kotak Bank AC X5678 to blinkit@ybl on 10-12-26.UPI Ref 634512345678.",
        Direction.DEBIT, "80.00", "X5678", "blinkit",
    )

    @Test fun balanceOnlyAlert() = none("Available balance in a/c XX1234 is Rs. 5,000.00 as on 10-12-26.")
    @Test fun avlBalOnly() = none("Avl Bal Rs 4903.33 in a/c X2684. -Federal Bank")
    @Test fun otpMessage() = none("123456 is your OTP for txn of Rs 500 at AMAZON. Rs 500 will be debited from a/c X1234")
    @Test fun cashbackOffer() = none("Get Rs 500 cashback on your next UPI payment. Use code SAVE500. T&C apply")
    @Test fun loanPromo() = none("Pre-approved personal loan of Rs 5,00,000 for you. Apply now at hdfc.com")
    @Test fun emiDueReminder() = none("Your EMI of Rs 5,432 is due on 15-12-26. Please maintain balance in a/c XX1234.")
    @Test fun willBeDebited() = none("Rs 999 will be debited from your a/c XX1234 on 12-12-26 for autopay mandate.")
    @Test fun failedTransaction() = none("Your transaction of Rs 500 could not be completed; amount not debited from a/c XX1234.")
    @Test fun noVerbNoDirection() = none("Txn of Rs 500 on card XX1234 at AMAZON on 10-12-26.")
    @Test fun nothingNumeric() = none("Your account has been debited. Thank you for banking with us.")

    private fun bal(body: String) = TransactionParser.parse(body)?.balance

    @Test fun balanceBalRs() = assertEquals(BigDecimal("4903.33"), bal("Debited Rs 3296.23 from a/c X2684 on 10Dec26 20:44 via UPI to KAPIL DEV VY. Ref 671004437033.Bal Rs 4903.33. Not you?"))
    @Test fun balanceAvlBalInr() = assertEquals(BigDecimal("12345.67"), bal("INR 750.00 debited from A/c no. XX9876 on 10-12-26. Avl Bal INR 12,345.67"))
    @Test fun balanceAvlDotBal() = assertEquals(BigDecimal("880"), bal("Rs.120 debited from a/c XX1234. Avl. Bal: Rs.880"))
    @Test fun balanceRupeeSymbol() = assertEquals(BigDecimal("20000"), bal("₹5,000 withdrawn from A/c ending 7788 at SBI ATM. Avl Bal ₹20,000"))
    @Test fun balanceAvailableBalance() = assertEquals(BigDecimal("1500.25"), bal("Rs 500 credited to a/c XX1234. Available balance: Rs 1,500.25"))
    @Test fun balanceColonForm() = assertEquals(BigDecimal("880"), bal("Paid Rs.120 to CHAI POINT from Paytm Balance. Updated Balance: Rs.880"))
    @Test fun noBalanceIsNull() = assertNull(bal("Debited Rs 10 from a/c X1234 to SHOP. Ref 1"))

    @Test fun balanceOnlyReading() {
        val r = TransactionParser.readBalance("Available balance in a/c XX1234 is Rs. 5,000.00 as on 10-12-26.")!!
        assertEquals(BigDecimal("5000.00"), r.balance)
        assertEquals("X1234", r.account)
    }

    @Test fun readingFromTransaction() = assertEquals(
        BigDecimal("4903.33"),
        TransactionParser.readBalance("Debited Rs 3296.23 from a/c X2684 on 10Dec26. Bal Rs 4903.33.")!!.balance,
    )

    @Test fun readsBalanceInIdfcStyleWordings() {
        for ((body, bal) in listOf(
            "INR 500.00 debited from A/C XX1234 on 11-DEC-26. Your new balance is INR 15,218.50." to "15218.50",
            "Rs. 200 credited to A/c XX1234. Available balance Rs. 60,996.02" to "60996.02",
            "A/c XX1234 debited by Rs. 75.00. New bal: Rs. 70,526.02" to "70526.02",
        )) assertEquals(java.math.BigDecimal(bal), TransactionParser.readBalance(body)?.balance, body)
    }

    @Test fun readingNoneForPlainText() = assertNull(TransactionParser.readBalance("Your statement is ready."))

    @Test fun formatIndianGrouping() {
        assertEquals("1,23,456.50", Money.formatInr(BigDecimal("123456.5")))
        assertEquals("3,296.23", Money.formatInr(BigDecimal("3296.23")))
        assertEquals("500", Money.formatInr(BigDecimal("500.00")))
        assertEquals("12,00,00,000", Money.formatInr(BigDecimal("120000000")))
        assertEquals("0.50", Money.formatInr(BigDecimal("0.5")))
    }

    @Test fun cardTxnOfWithoutDebitWord() = t(
        "Hi! Your txn of ₹1,499.00 at Bluefin* Music Plan on your Zenith Visa credit card was successful. Not you? Go to Zenith support on the app.- Example Bank",
        Direction.DEBIT, "1499.00", null, "Bluefin",
    )

    @Test fun cardUsedAt() = t(
        "Your card ending 5678 was used for Rs 320.00 at CITYMART on 11-12-26. Not you? Call 18001234567",
        Direction.DEBIT, "320.00", "X5678", "CITYMART",
    )

    @Test fun transactionOfCreditedStaysCredit() = t(
        "Transaction of Rs 750.00 has been credited to your a/c X4321 on 11-12-26.",
        Direction.CREDIT, "750.00", "X4321", null,
    )

    @Test fun txnNotSuccessful() = none("Your txn of Rs 1,499.00 at Bluefin on your Zenith credit card was not successful. Please try again.")
    @Test fun transactionCouldNotComplete() = none("Transaction of INR 500.00 at CITYMART could not be completed, but done attempts are logged.")
    @Test fun cardCanBeUsedPromo() = none("Your Zenith card can be used for Rs 5,000 of shopping at partner stores this weekend.")

    @Test fun payLaterPaymentOfOnMerchant() = t(
        "Dear PayLite Customer, your payment of Rs. 75.00 for txn TXN123456789 on Swiggy was successful. Pay by 5th January, 2027 using https://pay.example.in/r/AB12",
        Direction.DEBIT, "75.00", null, "Swiggy",
    )
    @Test fun cardBillPaymentOfTowardsStaysUnread() = none("Your payment of Rs 5,000.00 towards Zenith card XX1234 was successful.")
}
