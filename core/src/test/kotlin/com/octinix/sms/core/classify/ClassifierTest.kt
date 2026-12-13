package com.octinix.sms.core.classify

import com.octinix.sms.core.classify.Protected.OTP
import com.octinix.sms.core.classify.Protected.SECURITY
import com.octinix.sms.core.classify.Tab.PERSONAL
import com.octinix.sms.core.classify.Tab.PROMOTIONS
import com.octinix.sms.core.classify.Tab.TRANSACTIONS
import com.octinix.sms.core.sender.SenderParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClassifierTest {
    private fun c(addr: String, body: String) = Classifier.classify(SenderParser.parse(addr), body)
    @Test fun personGoesToPersonal() = assertEquals(PERSONAL, c("+919876543210", "Reached home, call me").autoTab)
    @Test fun promoSuffix() = assertEquals(PROMOTIONS, c("BG-BIKBRY-P", "Flat 20% off on all sweets this week, order now").autoTab)
    @Test fun serviceSuffix() = assertEquals(TRANSACTIONS, c("VM-AIRTEL-S", "Your Airtel bill is generated.").autoTab)
    @Test fun governmentSuffix() = assertEquals(TRANSACTIONS, c("JD-GSTIND-G", "GSTR-3B for Nov 2026 has been filed.").autoTab)
    @Test fun beneficiaryAlertStaysInTransactions() = assertEquals(TRANSACTIONS, c("JX-SBYONO-S", SignalsTest.BENEFICIARY).autoTab)
    @Test fun irctcAdvertOnServiceHeaderGoesToPromotions() = assertEquals(PROMOTIONS, c("AX-IRCTCi-S", SignalsTest.IRCTC_AD).autoTab)
    @Test fun irctcPnrStaysInTransactions() = assertEquals(TRANSACTIONS, c("AX-IRCTCi-S", "PNR 4512345678, Train 12004, Dt 15-12-26, CC, Chart prepared.").autoTab)
    @Test fun otpOnPromoHeaderIsRescued() = assertEquals(TRANSACTIONS, c("AD-SHOPZY-P", "Your OTP is 553201. Valid 5 mins.").autoTab)
    @Test fun otpPlusAdvertStaysInTransactions() {
        val r = c("VM-PYTMPS-S", "Your OTP is 482913. Get 10% cashback, shop now at https://p.example/x")
        assertEquals(TRANSACTIONS, r.autoTab); assertEquals("482913", r.otp)
    }
    @Test fun noSuffixAdvertGoesToPromotions() = assertEquals(PROMOTIONS,
        c("AD-HDFCBK", "Get a pre-approved personal loan upto Rs 5 lakh. Apply now at https://hdfc.example/pl").autoTab)
    @Test fun noSuffixDebitStaysInTransactions() = assertEquals(TRANSACTIONS, c("AD-HDFCBK", "Rs 250.00 debited from A/c XX1111 on 10-12-26.").autoTab)
    @Test fun amazonShortCodeOtp() { val r = c("57575022", "123456 is your Amazon OTP. Do not share it."); assertEquals(TRANSACTIONS, r.autoTab); assertEquals("123456", r.otp) }
    @Test fun overrideToPromotionsIgnoredWhenProtected() = assertEquals(TRANSACTIONS, Classifier.resolve(TRANSACTIONS, setOf(SECURITY), PROMOTIONS, null))
    @Test fun overrideAppliesWhenNotProtected() = assertEquals(PROMOTIONS, Classifier.resolve(TRANSACTIONS, emptySet(), PROMOTIONS, null))
    @Test fun manualBeatsOverride() = assertEquals(TRANSACTIONS, Classifier.resolve(PROMOTIONS, emptySet(), PROMOTIONS, TRANSACTIONS))
    @Test fun cannotMoveProtectedToPromotions() { assertFalse(Classifier.canMoveTo(setOf(OTP), PROMOTIONS)); assertTrue(Classifier.canMoveTo(setOf(OTP), PERSONAL)) }
}
