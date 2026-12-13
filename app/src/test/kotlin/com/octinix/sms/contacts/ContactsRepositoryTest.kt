package com.octinix.sms.contacts

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ContentProviderController
import org.robolectric.annotation.Config

private class FakeContacts : ContentProvider() {
    var queries = 0
    var onQuery: (() -> Unit)? = null
    var asha = "+91 98765 43210"
    override fun onCreate() = true
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
        queries++
        onQuery?.invoke()
        val cursor = MatrixCursor(arrayOf("display_name", "number", "photo_thumb_uri"))
        cursor.addRow(arrayOf("Asha", asha, "content://photo/1"))
        cursor.addRow(arrayOf("Asha", "9876543210", null))
        cursor.addRow(arrayOf("Ravi", "098-111-22233", null))
        cursor.addRow(arrayOf("Bank desk", "1800", null))
        return cursor
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ContactsRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var provider: FakeContacts

    @Before fun setUp() {
        provider = ContentProviderController.of(FakeContacts()).create(ContactsContract.AUTHORITY).get()
        shadowOf(context).grantPermissions(android.Manifest.permission.READ_CONTACTS)
    }

    @Test fun normalizesNumbers() {
        assertEquals("9876543210", normalizeNumber("+91 98765 43210"))
        assertEquals("9876543210", normalizeNumber("09876543210"))
        assertEquals("9876543210", normalizeNumber("98765-43210"))
        assertEquals("9876543210", normalizeNumber("(987) 654 3210"))
        assertEquals("1800", normalizeNumber("1800"))
    }

    @Test fun lookupHitsTheMapAndLoadsOnce() = runBlocking {
        val repo = ProviderContactsRepository(context)
        assertEquals("Asha", repo.lookup("+919876543210")?.name)
        assertEquals("Ravi", repo.lookup("9811122233")?.name)
        assertEquals("Bank desk", repo.lookup("1800")?.name)
        assertNull(repo.lookup("9000000000"))
        assertEquals(1, provider.queries)
    }

    @Test fun concurrentFirstLookupsBuildOnce() = runBlocking {
        val repo = ProviderContactsRepository(context)
        (1..50).map { async(Dispatchers.Default) { repo.lookup("9876543210") } }.awaitAll()
        assertEquals(1, provider.queries)
    }

    @Test fun contactChangeMakesTheMapStaleAndBumpsVersion() = runBlocking {
        val repo = ProviderContactsRepository(context)
        repo.lookup("9876543210")
        val after = provider.queries
        val v = repo.version.value
        context.contentResolver.notifyChange(ContactsContract.Contacts.CONTENT_URI, null)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(repo.version.value > v)
        assertEquals(after, provider.queries)
        repo.lookup("9876543210")
        assertEquals(after + 1, provider.queries)
    }

    @Test fun grantAfterADeniedLookupBuildsTheMap() = runBlocking {
        shadowOf(context).denyPermissions(android.Manifest.permission.READ_CONTACTS)
        val repo = ProviderContactsRepository(context)
        assertNull(repo.lookup("9876543210"))
        shadowOf(context).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        assertEquals("Asha", repo.lookup("9876543210")?.name)
    }

    @Test fun permissionGrantBumpsVersionWithoutALookup() = runBlocking {
        shadowOf(context).denyPermissions(android.Manifest.permission.READ_CONTACTS)
        val repo = ProviderContactsRepository(context)
        assertNull(repo.lookup("9876543210"))
        val v = repo.version.value
        repo.onPermissionChanged()
        assertEquals(v, repo.version.value)
        shadowOf(context).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        repo.onPermissionChanged()
        assertTrue(repo.version.value > v)
        val v2 = repo.version.value
        repo.onPermissionChanged()
        assertEquals(v2, repo.version.value)
        assertEquals("Asha", repo.lookup("9876543210")?.name)
    }

    @Test fun cancelledRebuildLeavesTheMapStale() = runBlocking {
        val repo = ProviderContactsRepository(context)
        repo.lookup("9876543210")
        context.contentResolver.notifyChange(ContactsContract.Contacts.CONTENT_URI, null)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val before = provider.queries
        lateinit var job: Job
        provider.onQuery = { job.cancel() }
        job = launch(Dispatchers.Default) { repo.lookup("9876543210") }
        job.join()
        provider.onQuery = null
        assertEquals(before + 1, provider.queries)
        assertEquals("Asha", repo.lookup("9876543210")?.name)
        assertEquals(before + 2, provider.queries)
    }

    @Test fun searchMergesTheSameNumber() = runBlocking {
        assertEquals(1, ProviderContactsRepository(context).search("asha").count { it.name == "Asha" })
    }

    @Test fun withoutPermissionNothingIsFound() = runBlocking {
        shadowOf(context).denyPermissions(android.Manifest.permission.READ_CONTACTS)
        val repo = ProviderContactsRepository(context)
        assertNull(repo.lookup("9876543210"))
        assertEquals(emptyList<Contact>(), repo.search("asha"))
        assertEquals(0, provider.queries)
    }
}
