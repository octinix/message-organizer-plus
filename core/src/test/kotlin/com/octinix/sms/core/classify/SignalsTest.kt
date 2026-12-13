package com.octinix.sms.core.classify

import com.octinix.sms.core.classify.Protected.BILL
import com.octinix.sms.core.classify.Protected.DELIVERY
import com.octinix.sms.core.classify.Protected.MONEY
import com.octinix.sms.core.classify.Protected.OTP
import com.octinix.sms.core.classify.Protected.SECURITY
import com.octinix.sms.core.classify.Protected.TRAVEL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignalsTest {
    @Test fun beneficiaryAlertIsSecurity() = assertTrue(SECURITY in ProtectedDetector.detect(BENEFICIARY))
    @Test fun debitIsMoney() = assertEquals(setOf(MONEY), ProtectedDetector.detect(
        "Rs 5000.00 debited from A/c XX9343 on 10-12-26 to VPA shop@upi. UPI Ref 634512345678."))
    @Test fun debitWithOtpWarningIsMoneyNotOtp() = assertEquals(setOf(MONEY), ProtectedDetector.detect(
        "Rs 5000.00 debited from A/c XX9343 on 10-12-26. Do not share OTP, CVV with anyone."))
    @Test fun otpIsProtected() = assertTrue(OTP in ProtectedDetector.detect("123456 is your OTP for login to Amazon."))
    @Test fun pnrIsTravel() = assertTrue(TRAVEL in ProtectedDetector.detect("PNR 4512345678, Train 12004, Dt 15-12-26, CC, Chart prepared."))
    @Test fun billIsBill() = assertTrue(BILL in ProtectedDetector.detect("Electricity bill of Rs 1,240 for conn 1234567890 is due on 20-12-2026."))
    @Test fun deliveryIsDelivery() = assertTrue(DELIVERY in ProtectedDetector.detect("Your shipment AWB 81234567890 is out for delivery today."))
    @Test fun irctcAdvertIsNotProtected() = assertEquals(emptySet(), ProtectedDetector.detect(IRCTC_AD))
    @Test fun irctcAdvertIsStrongPromo() = assertTrue(PromoDetector.isStrong(IRCTC_AD))
    @Test fun plainAlertIsNotPromo() = assertFalse(PromoDetector.isStrong("Rs 5000.00 debited from A/c XX9343 on 10-12-26."))
    @Test fun maskRoundTrips() {
        val all = Protected.values().toSet()
        assertEquals(all, protectedFromMask(all.toMask()))
        assertEquals(emptySet(), protectedFromMask(emptySet<Protected>().toMask()))
        assertEquals(setOf(OTP, BILL), protectedFromMask(setOf(OTP, BILL).toMask()))
    }
    companion object {
        const val BENEFICIARY = "Beneficiary RAHUL K has been added to your SBI YONO account on 10-12-26. If not done by you, call 1800 1234."
        const val IRCTC_AD = "Unable to get a train ticket? Please visit https://www.irctctourism.com to book packages"
    }
}
