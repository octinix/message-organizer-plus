package com.octinix.sms.data.sync

import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageFlags
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.db.SenderPrefs
import com.octinix.sms.data.provider.ProviderSource
import com.octinix.sms.data.provider.RawMessage
import kotlinx.coroutines.runBlocking
import org.junit.After
import com.octinix.sms.core.sender.SenderKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class FakeProviderSource : ProviderSource {
    val rows = sortedMapOf<Long, RawMessage>()
    var failAllIds = false

    fun add(id: Long, address: String?, body: String, read: Boolean = false) {
        rows[id] = RawMessage(MsgKind.SMS, id, address, body, 1, 1_000L + id, read, -1, false)
    }

    override fun allIds(kind: MsgKind): LongArray {
        check(!failAllIds) { "provider unavailable" }
        return rows.keys.toLongArray()
    }
    override fun readSince(kind: MsgKind, afterId: Long, limit: Int) =
        rows.values.filter { it.systemId > afterId }.take(limit)
    override fun readNewestFirst(kind: MsgKind, beforeId: Long, limit: Int) =
        rows.values.filter { it.systemId < beforeId }.sortedByDescending { it.systemId }.take(limit)
    override fun readOne(kind: MsgKind, id: Long) = rows[id]
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncEngineTest {
    private lateinit var db: AppDatabase
    private val source = FakeProviderSource()
    private lateinit var engine: SyncEngine

    @Before fun setUp() {
        db = AppDatabase.create(ApplicationProvider.getApplicationContext(), inMemory = true)
        engine = SyncEngine(source, MessageIndexer(db), db)
    }

    @After fun tearDown() = db.close()

    @Test fun firstImportIndexesNewestFirstAndReportsProgress() = runBlocking {
        for (i in 1L..1200L) source.add(i, "9876543210", "hello $i")
        engine.firstImport()
        assertEquals(ImportProgress(1200, 1200, true), engine.progress.value)
        assertEquals(1200, db.messages().allUids().size)
    }

    @Test fun syncAddsNewAndRemovesDeleted() = runBlocking {
        for (i in 1L..5L) source.add(i, "9876543210", "m$i")
        engine.firstImport()
        source.rows.remove(2L)
        source.add(6L, "9876543210", "m6")
        engine.sync()
        val uids = db.messages().allUids().toSet()
        assertEquals(setOf("sms:1", "sms:3", "sms:4", "sms:5", "sms:6"), uids)
    }

    @Test fun syncAbortsWithoutDeletingWhenProviderUnavailable() = runBlocking {
        for (i in 1L..3L) source.add(i, "9876543210", "m$i")
        engine.firstImport()
        source.failAllIds = true
        val failed = runCatching { engine.sync() }.isFailure
        assertTrue(failed)
        assertEquals(3, db.messages().allUids().size)
    }

    @Test fun syncRefreshesReadFlag() = runBlocking {
        source.add(1L, "9876543210", "m1", read = false)
        engine.firstImport()
        source.add(1L, "9876543210", "m1", read = true)
        engine.sync()
        assertTrue(db.messages().byUid("sms:1")!!.read)
    }

    @Test fun userStateSurvivesReindex() = runBlocking {
        source.add(1L, "AX-SHOPCO", "big sale today")
        engine.firstImport()
        db.userState().upsertFlags(MessageFlags("sms:1", starred = true))
        db.userState().upsertPrefs(SenderPrefs("SHOPCO", overrideTab = Tab.PROMOTIONS))
        db.openHelper.writableDatabase.execSQL("DELETE FROM message")
        assertTrue(db.messages().allUids().isEmpty())
        engine.firstImport()
        assertTrue(db.userState().flags("sms:1")!!.starred)
        assertEquals(Tab.PROMOTIONS, db.messages().byUid("sms:1")!!.tab)
    }

    @Test fun protectedMessageIgnoresPromotionsOverride() = runBlocking {
        db.userState().upsertPrefs(SenderPrefs("SHOPCO", overrideTab = Tab.PROMOTIONS))
        source.add(1L, "SHOPCO", "Big sale, 50% off! Visit https://shop.example.com now. OTP 482913 for login.")
        engine.firstImport()
        val m = db.messages().byUid("sms:1")!!
        assertEquals(Tab.TRANSACTIONS, m.tab)
        assertTrue(m.protectedMask != 0)
    }

    @Test fun nullAddressIndexesAsUnknownBusiness() = runBlocking {
        source.add(1L, null, "no sender")
        engine.firstImport()
        val m = db.messages().byUid("sms:1")
        assertNotNull(m)
        assertEquals("UNKNOWN", m!!.senderKey)
        assertEquals("", m.address)
        assertEquals(SenderKind.BUSINESS, m.senderKind)
        assertFalse(m.canReply)
        assertNull(db.userState().prefs("UNKNOWN"))
    }
}
