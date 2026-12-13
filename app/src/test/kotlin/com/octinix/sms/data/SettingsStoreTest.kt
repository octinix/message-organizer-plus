package com.octinix.sms.data

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsStoreTest {
    private val store = SettingsStore(ApplicationProvider.getApplicationContext())

    /** The DataStore file outlives a test, so put the defaults back for the tests that read them. */
    @After fun resetDefaults() = runBlocking {
        store.setOtpAutoDelete(OtpAutoDelete.OFF)
        store.setDeliveryReports(true)
        store.setDefaultSimSubId(-1)
        store.setAutoBackupInterval(AutoBackupInterval.OFF)
        store.setBackupFolderUri(null)
        store.setDarkMode(DarkMode.SYSTEM)
        store.setThemeId("classic")
        store.resetQuickReplies()
    }

    @Test fun defaults() = runBlocking {
        assertEquals(OtpAutoDelete.OFF, store.otpAutoDelete.first())
        assertTrue(store.deliveryReports.first())
        assertEquals(-1, store.defaultSimSubId.first())
    }

    @Test fun valuesRoundTrip() = runBlocking {
        store.setOtpAutoDelete(OtpAutoDelete.HOURS_24)
        store.setDeliveryReports(false)
        assertEquals(OtpAutoDelete.HOURS_24, store.otpAutoDelete.first())
        assertEquals(false, store.deliveryReports.first())
    }

    @Test fun appearanceDefaultsAndRoundTrip() = runBlocking {
        assertEquals(DarkMode.SYSTEM, store.darkMode.first())
        assertEquals("classic", store.themeId.first())
        store.setDarkMode(DarkMode.DARK)
        store.setThemeId("other")
        assertEquals(DarkMode.DARK, store.darkMode.first())
        assertEquals("other", store.themeId.first())
    }

    @Test fun defaultSimRoundTrips() = runBlocking {
        store.setDefaultSimSubId(3)
        assertEquals(3, store.defaultSimSubId.first())
    }

    @Test fun autoBackupSettingsRoundTrip() = runBlocking {
        assertEquals(AutoBackupInterval.OFF, store.autoBackupInterval.first())
        assertEquals(null, store.backupFolderUri.first())
        store.setAutoBackupInterval(AutoBackupInterval.WEEKLY)
        store.setBackupFolderUri("content://tree/x")
        store.recordAutoBackup(42L, "Saved 3 messages")
        assertEquals(AutoBackupInterval.WEEKLY, store.autoBackupInterval.first())
        assertEquals("content://tree/x", store.backupFolderUri.first())
        assertEquals(42L, store.lastAutoBackupAt.first())
        assertEquals("Saved 3 messages", store.lastAutoBackupResult.first())
        store.setBackupFolderUri(null)
        assertEquals(null, store.backupFolderUri.first())
    }

    @Test fun defaultsWhenUnset() = runBlocking {
        assertEquals(DEFAULT_QUICK_REPLIES, store.quickReplies.first())
        assertEquals(listOf("Ok", "On my way", "Call you later", "Thanks", "Busy now, will call back"), DEFAULT_QUICK_REPLIES)
    }

    @Test fun roundTripKeepsOrder() = runBlocking {
        store.setQuickReplies(listOf("B", "A"))
        assertEquals(listOf("B", "A"), store.quickReplies.first())
        store.setQuickReplies(emptyList())
        assertEquals(emptyList<String>(), store.quickReplies.first())
    }
}
