package com.octinix.sms.ui.reminders

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TravelLinksTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun statusUri() {
        assertEquals("https://www.google.com/search?q=12345+running+status", TravelLinks.trainStatusUri("12345").toString())
    }

    @Test
    fun cabFallsBackToWeb() {
        val intent = TravelLinks.cabIntent(context)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://m.uber.com", intent.dataString)
    }
}
