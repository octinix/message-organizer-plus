package com.octinix.sms.core.classify

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OtpExtractorTest {
    private fun x(s: String) = OtpExtractor.extract(s)
    @Test fun codeBeforeKeyword() = assertEquals("123456", x("123456 is your OTP for login to Amazon. Do not share it with anyone."))
    @Test fun codeAfterAmountAndMask() = assertEquals("482913",
        x("Your OTP for txn of Rs 1,499.00 at AMAZON on card XX1234 is 482913. Valid for 10 mins."))
    @Test fun verificationCode() = assertEquals("8841", x("Use verification code 8841 to verify your number."))
    @Test fun oneTimePassword() = assertEquals("90312", x("One Time Password for your IRCTC account is 90312."))
    @Test fun codeWithDashStyle() = assertEquals("771204", x("<#> 771204 is your Paytm verification code. FA+9qCX9VSu"))
    @Test fun debitAlertHasNoOtp() = assertNull(x("Rs 5000.00 debited from A/c XX9343 on 10-12-26. UPI Ref 634512345678. Not you? Call 18004194332"))
    @Test fun billHasNoOtp() = assertNull(x("Dear customer, your bill of Rs 499 is due on 15-12-2026. Pay at https://pay.example/x"))
    @Test fun pnrIsNotOtp() = assertNull(x("PNR 4512345678, Train 12004, Dt 15-12-26, CC, Chart prepared."))
    @Test fun phoneNumberIsNotOtp() = assertNull(x("Your code was requested. Call 9876543210 if this was not you."))

    @Test fun amountWithOtpKeywordIsSkipped() = assertEquals("557788",
        x("OTP 557788 to pay Rs 2500.00 to SHOP. Ref 123456."))
    @Test fun rupeeSignAmountIsSkipped() = assertEquals("3344", x("₹4500 payment needs OTP 3344"))
    @Test fun maskedAccountIsSkipped() = assertEquals("654321", x("OTP is 654321 for a/c ****9343"))
    @Test fun dateWithKeywordIsSkipped() = assertNull(x("Your OTP is valid till 12-2026"))
    @Test fun passcodeKeyword() = assertEquals("2468", x("Your passcode: 2468"))

    @Test fun dashPrefixedCode() = assertEquals("123456", x("G-123456 is your Google verification code"))
    @Test fun shortDashPrefixedCode() = assertEquals("12345", x("FB-12345 is your Facebook code: do not share"))
    @Test fun doNotShareOtpDebitAlertIsNull() =
        assertNull(x("Rs 5000.00 debited from A/c 9343 on 10-12-26. Do not share OTP/CVV with anyone."))
    @Test fun accountBeforeOtp() = assertEquals("654321", x("a/c 9343 OTP is 654321"))
    @Test fun endingDigitsAreNotOtp() = assertNull(x("Card ending 9343 used. Never share your OTP."))
    @Test fun yearWithMonthIsNotOtp() = assertNull(x("Your OTP request on 10 Dec 2026 failed."))
    @Test fun tollFreeIsNotOtp() = assertNull(x("Never share OTP. Call 1800 123 4567 for help."))
    @Test fun txnRefIsNotOtp() = assertEquals("4455", x("OTP 4455. Txn ref: 778899 for Rs 10"))
}
