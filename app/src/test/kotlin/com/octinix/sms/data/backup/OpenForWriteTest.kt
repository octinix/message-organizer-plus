package com.octinix.sms.data.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

/** A provider that records the open modes and refuses "wt" the way [refuseWt] says. */
class ModeProvider : ContentProvider() {
    val modes = ArrayList<String>()
    var refuseWt: Exception? = null
    var failAll = false
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        modes += mode
        if (failAll || (mode == "wt" && refuseWt != null)) throw refuseWt ?: java.io.FileNotFoundException("no")
        val file = File.createTempFile("ofw", ".bin").also { it.deleteOnExit() }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_WRITE_ONLY)
    }
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun getType(u: Uri): String? = null
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OpenForWriteTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val resolver = context.contentResolver
    private val uri = Uri.parse("content://modes/doc")
    private val provider = ModeProvider()

    @Before fun setUp() {
        provider.attachInfo(context, android.content.pm.ProviderInfo().apply { authority = "modes" })
        ShadowContentResolver.registerProviderInternal("modes", provider)
    }

    @Test fun truncatingModeIsTriedFirstAndKept() {
        assertNotNull(openForWrite(resolver, uri))
        assertEquals(listOf("wt"), provider.modes)
    }

    @Test fun fallsBackToPlainWriteWhenTheProviderRefusesWt() {
        for (e in listOf(IllegalArgumentException("Invalid mode"), UnsupportedOperationException("mode"), java.io.FileNotFoundException("mode"))) {
            provider.modes.clear()
            provider.refuseWt = e
            assertNotNull(e.toString(), openForWrite(resolver, uri))
            assertEquals(e.toString(), listOf("wt", "w"), provider.modes)
        }
    }

    @Test fun otherErrorsAreNotSwallowed() {
        provider.refuseWt = SecurityException("lost")
        try {
            openForWrite(resolver, uri)
            throw AssertionError("expected SecurityException")
        } catch (e: SecurityException) {
            assertEquals(listOf("wt"), provider.modes)
        }
    }

    @Test fun failsWhenNeitherModeOpens() {
        provider.failAll = true
        // No file: either a null stream or the provider's FileNotFoundException, both reported as "refused" by the runner.
        val result = try { openForWrite(resolver, uri) } catch (e: java.io.FileNotFoundException) { null }
        assertNull(result)
        assertEquals(listOf("wt", "w"), provider.modes)
    }
}
