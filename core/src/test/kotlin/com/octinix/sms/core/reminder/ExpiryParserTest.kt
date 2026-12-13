package com.octinix.sms.core.reminder

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ExpiryParserTest {
    private val received = LocalDate.of(2026, 12, 12)

    @Test fun bsnlPrepaid() {
        val e = ExpiryParser.parse("Your BSNL plan validity for 94XXXXXX12 expires on 20/12/2026. Recharge now to continue services.", received)
        assertNotNull(e)
        assertEquals(ExpiryKind.PREPAID, e.kind)
        assertEquals(LocalDate.of(2026, 12, 20), e.date)
        assertEquals("12", e.ref)
    }

    @Test fun broadband() {
        val e = ExpiryParser.parse("Your Airtel Xstream Fiber plan will expire on 18-Dec-2026. Pay Rs 1,178 to continue.", received)
        assertNotNull(e)
        assertEquals(ExpiryKind.BROADBAND, e.kind)
        assertEquals(LocalDate.of(2026, 12, 18), e.date)
        assertNull(e.ref)
    }

    @Test fun expiresToday() {
        val e = ExpiryParser.parse("Your pack expires today. Recharge to avoid disruption.", received)
        assertNotNull(e)
        assertEquals(ExpiryKind.PREPAID, e.kind)
        assertEquals(received, e.date)
    }

    @Test fun rechargeSuccess() {
        val e = ExpiryParser.parse("Recharge of Rs 299 successful for 94XXXXXX12. Validity till 15-01-2027.", received)
        assertNotNull(e)
        assertEquals(ExpiryKind.PREPAID, e.kind)
        assertEquals(LocalDate.of(2027, 1, 15), e.date)
        assertEquals("12", e.ref)
    }

    @Test fun rejects() {
        assertNull(ExpiryParser.parse("Offer expires on 20-12-2026! Get 30% off on recharges.", received))
        assertNull(ExpiryParser.parse("Your OTP is 482913. It expires in 10 minutes.", received))
    }

    @Test fun cardAndPointsRejected() {
        assertNull(ExpiryParser.parse("Your SHOPCO Bank Credit Card XX1234 will expire on 31-12-2026. A new card will be sent.", received))
        assertNull(ExpiryParser.parse("Your 1,200 reward points expire on 31-12-2026.", received))
    }

    @Test fun offersWordAloneIsFine() {
        val e = ExpiryParser.parse("Your plan will expire on 20-12-2026. Recharge now with exciting offers.", received)
        assertEquals(LocalDate.of(2026, 12, 20), e?.date)
    }

    @Test fun expiresTomorrow() {
        val e = ExpiryParser.parse("Your pack expires tomorrow. Recharge now.", received)
        assertEquals(ExpiryKind.PREPAID, e?.kind)
        assertEquals(LocalDate.of(2026, 12, 13), e?.date)
    }

    @Test fun simCardPlanIsKept() {
        val e = ExpiryParser.parse("Your BSNL SIM card plan validity expires on 20/12/2026. Recharge now.", received)
        assertEquals(ExpiryKind.PREPAID, e?.kind)
        assertEquals(LocalDate.of(2026, 12, 20), e?.date)
    }

    @Test fun dateWithoutYearRollsForward() {
        val dec25 = LocalDate.of(2026, 12, 25)
        assertEquals(LocalDate.of(2027, 1, 20), ExpiryParser.parse("Your Airtel prepaid plan expires on 20 Jan. Recharge now.", dec25)?.date)
        assertEquals(LocalDate.of(2026, 12, 28), ExpiryParser.parse("Your Airtel prepaid plan expires on 28 Dec. Recharge now.", dec25)?.date)
    }
}
