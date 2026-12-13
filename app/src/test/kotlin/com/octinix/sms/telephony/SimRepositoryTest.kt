package com.octinix.sms.telephony

import android.telephony.SubscriptionManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SimRepositoryTest {
    private val bsnl = Sim(3, "BSNL", 0)
    private val airtel = Sim(2, "Airtel", 1)
    private val both = listOf(bsnl, airtel)

    @Test fun savedActiveSimWins() {
        assertEquals(3, SimRepository.resolvePreferred(3, both, 2))
    }

    @Test fun savedSimThatIsGoneFallsBackToPhoneDefault() {
        assertEquals(2, SimRepository.resolvePreferred(9, both, 2))
    }

    @Test fun phoneDefaultAskEveryTimeUsesFirstActiveSim() {
        assertEquals(3, SimRepository.resolvePreferred(-1, both, -1))
    }

    @Test fun noSimsIsInvalid() {
        assertEquals(SubscriptionManager.INVALID_SUBSCRIPTION_ID, SimRepository.resolvePreferred(3, emptyList(), 2))
    }
}
