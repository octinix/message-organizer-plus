package com.octinix.sms.telephony

import android.app.Activity
import android.app.PendingIntent
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.provider.ProviderSource
import com.octinix.sms.data.provider.RawMessage
import com.octinix.sms.data.sync.MessageIndexer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/** Keeps inserted rows and applies updates, so tests can see what the sender and receivers wrote. */
class RowStoreProvider : ContentProvider() {
    val rows = sortedMapOf<Long, ContentValues>()
    override fun onCreate() = true
    override fun insert(uri: Uri, values: ContentValues?): Uri {
        val id = rows.size + 1L
        rows[id] = ContentValues(values)
        return ContentUris.withAppendedId(uri, id)
    }
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int {
        rows[ContentUris.parseId(u)]?.putAll(v ?: return 0) ?: return 0
        return 1
    }
    /** Answers only the sweeper's query: ids of outbox and queued rows older than args[0]. */
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? {
        val cursor = android.database.MatrixCursor(arrayOf("_id"))
        val cutoff = a?.firstOrNull()?.toLong() ?: return cursor
        rows.filter { (_, v) -> v.getAsInteger("type") in listOf(4, 6) && v.getAsLong("date") < cutoff }
            .keys.forEach { cursor.addRow(arrayOf(it)) }
        return cursor
    }
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun getType(u: Uri): String? = null

    val source = object : ProviderSource {
        override fun allIds(kind: MsgKind) = rows.keys.toLongArray()
        override fun readSince(kind: MsgKind, afterId: Long, limit: Int) = emptyList<RawMessage>()
        override fun readNewestFirst(kind: MsgKind, beforeId: Long, limit: Int) = emptyList<RawMessage>()
        override fun readOne(kind: MsgKind, id: Long): RawMessage? = rows[id]?.let {
            RawMessage(
                MsgKind.SMS, id, it.getAsString("address"), it.getAsString("body"), it.getAsInteger("type"),
                it.getAsLong("date"), true, it.getAsInteger("sub_id"), false, it.getAsInteger("status") ?: -1,
            )
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@Suppress("DEPRECATION")
class SmsSenderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = RowStoreProvider()
    private lateinit var db: AppDatabase
    private lateinit var indexer: MessageIndexer
    private lateinit var sender: SmsSender

    private val source get() = store.source

    @Before fun setUp() {
        ShadowContentResolver.registerProviderInternal("sms", store)
        db = AppDatabase.create(context, inMemory = true)
        indexer = MessageIndexer(db)
        sender = SmsSender(context, db, indexer, source)
    }

    @After fun tearDown() = db.close()

    private fun params(subId: Int? = null) = shadowOf(
        if (subId == null) SmsManager.getDefault() else SmsManager.getSmsManagerForSubscriptionId(subId),
    ).lastSentMultipartTextMessageParams

    /** Fires the PendingIntent the way the system would, minus the broadcast: the receiver is called directly. */
    private fun intentOf(pi: PendingIntent): Intent = shadowOf(pi).savedIntent

    private suspend fun reportSent(pis: List<PendingIntent>, codes: List<Int>) {
        pis.forEachIndexed { i, pi ->
            SmsStatusReceiver.handle(context, intentOf(pi), codes[i], db, indexer, source)
        }
    }

    private suspend fun reportDelivery(pis: List<PendingIntent>, statuses: List<Int>) {
        pis.forEachIndexed { i, pi -> SmsDeliveryReceiver.handle(context, intentOf(pi), statuses[i], indexer, source) }
    }

    private val longText = "word ".repeat(100)

    @Test fun sendWritesOutboxThenSends() = runBlocking {
        val uid = sender.send("9876543210", "hello", 1)
        assertEquals("sms:1", uid)
        val row = store.rows.getValue(1L)
        assertEquals(Telephony.Sms.MESSAGE_TYPE_OUTBOX, row.getAsInteger("type"))
        assertEquals("hello", row.getAsString("body"))
        assertEquals(Telephony.Sms.STATUS_PENDING, row.getAsInteger("status"))
        assertEquals(4, db.messages().byUid(uid)!!.box)
        val p = params(1)!!
        assertEquals("9876543210", p.destinationAddress)
        assertEquals(listOf("hello"), p.parts)
    }

    @Test fun allPartsOkMarksSent() = runBlocking {
        val uid = sender.send("9876543210", longText, 1)
        val p = params(1)!!
        assertTrue(p.parts.size > 1)
        reportSent(p.sentIntents, p.sentIntents.map { Activity.RESULT_OK })
        assertEquals(Telephony.Sms.MESSAGE_TYPE_SENT, store.rows.getValue(1L).getAsInteger("type"))
        assertEquals(2, db.messages().byUid(uid)!!.box)
    }

    @Test fun anyPartFailedMarksFailed() = runBlocking {
        val uid = sender.send("9876543210", longText, 1)
        val p = params(1)!!
        reportSent(p.sentIntents, p.sentIntents.mapIndexed { i, _ -> if (i == 1) SmsManager.RESULT_ERROR_GENERIC_FAILURE else Activity.RESULT_OK })
        assertEquals(Telephony.Sms.MESSAGE_TYPE_FAILED, store.rows.getValue(1L).getAsInteger("type"))
        assertEquals(5, db.messages().byUid(uid)!!.box)
        assertEquals(Telephony.Sms.STATUS_FAILED, store.rows.getValue(1L).getAsInteger("status"))
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        val n = shadowOf(nm).allNotifications.single()
        assertEquals("personal", n.channelId)
        assertEquals("Not sent, tap to retry", n.extras.getString(android.app.Notification.EXTRA_TITLE))
    }

    @Test fun partialReportsDoNotSettleEarly() = runBlocking {
        sender.send("9876543210", longText, 1)
        val p = params(1)!!
        SmsStatusReceiver.handle(context, intentOf(p.sentIntents[0]), Activity.RESULT_OK, db, indexer, source)
        assertEquals(Telephony.Sms.MESSAGE_TYPE_OUTBOX, store.rows.getValue(1L).getAsInteger("type"))
    }

    @Test fun longTextSplitsIntoParts() = runBlocking {
        sender.send("9876543210", longText, 1)
        val p = params(1)!!
        assertTrue(p.parts.size > 1)
        assertEquals(p.parts.size, p.sentIntents.size)
        assertEquals(p.parts.size, p.deliveryIntents.size)
        assertEquals(longText, p.parts.joinToString(""))
        assertEquals(p.parts.size, p.sentIntents.map { intentOf(it).data }.toSet().size)
    }

    @Test fun usesChosenSubscription() = runBlocking {
        sender.send("9876543210", "hi", 5)
        assertNotNull(params(5))
        assertNull(params(1))
        assertEquals(5, store.rows.getValue(1L).getAsInteger("sub_id"))
    }

    @Test fun allPartsDeliveredMarksDelivered() = runBlocking {
        sender.send("9876543210", longText, 1)
        val p = params(1)!!
        reportDelivery(p.deliveryIntents, p.deliveryIntents.map { 0 })
        assertEquals(Telephony.Sms.STATUS_COMPLETE, store.rows.getValue(1L).getAsInteger("status"))
    }

    @Test fun anyPartNotDeliveredMarksDeliveryFailed() = runBlocking {
        val uid = sender.send("9876543210", longText, 1)
        val p = params(1)!!
        // A pending report (0x20) is ignored; the part's final report then decides.
        SmsDeliveryReceiver.handle(context, intentOf(p.deliveryIntents[0]), 0x20, indexer, source)
        assertEquals(Telephony.Sms.STATUS_PENDING, store.rows.getValue(1L).getAsInteger("status"))
        reportDelivery(p.deliveryIntents, p.deliveryIntents.mapIndexed { i, _ -> if (i == 0) 0x40 else 0 })
        assertEquals(Telephony.Sms.STATUS_FAILED, store.rows.getValue(1L).getAsInteger("status"))
        assertEquals(Telephony.Sms.STATUS_FAILED, db.messages().byUid(uid)!!.deliveryStatus)
    }

    private fun statusReportIntent(st: String, format: String = "3gpp") = Intent()
        .putExtra("pdu", run {
            ("0006" + "01" + "0A81" + "8967452301" + "42102030405000" + "42102030405000" + st).chunked(2)
                .map { it.toInt(16).toByte() }.toByteArray()
        })
        .putExtra("format", format)

    @Test fun tpStatusParsesRealStatusReportPdus() {
        assertEquals(0, SmsDeliveryReceiver.tpStatus(statusReportIntent("00")))
        assertEquals(0x20, SmsDeliveryReceiver.tpStatus(statusReportIntent("20")))
        assertEquals(0x40, SmsDeliveryReceiver.tpStatus(statusReportIntent("40")))
        assertNull(SmsDeliveryReceiver.tpStatus(Intent()))
    }

    @Test fun deliveryIntentsAreMutableAndSentIntentsImmutable() = runBlocking {
        sender.send("9876543210", "hi", 1)
        val p = params(1)!!
        assertTrue(p.deliveryIntents.all { shadowOf(it).flags and PendingIntent.FLAG_MUTABLE != 0 })
        assertTrue(p.sentIntents.all { shadowOf(it).flags and PendingIntent.FLAG_IMMUTABLE != 0 })
    }

    @Test fun deliveryReportsOffSendsNoDeliveryIntents() = runBlocking {
        SmsSender(context, db, indexer, source) { false }.send("9876543210", "hi", 1)
        val p = params(1)!!
        assertTrue(p.deliveryIntents.isNullOrEmpty())
        assertEquals(1, p.sentIntents.size)
    }

    @Test fun deliveryReportsAreReadOnEverySend() = runBlocking {
        var on = false
        val toggled = SmsSender(context, db, indexer, source) { on }
        toggled.send("9876543210", "one", 1)
        assertTrue(params(1)!!.deliveryIntents.isNullOrEmpty())
        on = true
        toggled.send("9876543210", "two", 1)
        assertEquals(1, params(1)!!.deliveryIntents.size)
    }

    @Test fun sweepFailsStaleOutboxRowsOnly() = runBlocking {
        sender.send("9876543210", "old", 1)
        sender.send("9876543210", "fresh", 1)
        store.rows.getValue(1L).put("date", 1_000L)
        val n = OutboxSweeper.sweep(context, 1_000L + OutboxSweeper.STALE_MS + 1, source, indexer, db)
        assertEquals(1, n)
        assertEquals(Telephony.Sms.MESSAGE_TYPE_FAILED, store.rows.getValue(1L).getAsInteger("type"))
        assertEquals(Telephony.Sms.STATUS_FAILED, store.rows.getValue(1L).getAsInteger("status"))
        assertEquals(5, db.messages().byUid("sms:1")!!.box)
        assertEquals(Telephony.Sms.MESSAGE_TYPE_OUTBOX, store.rows.getValue(2L).getAsInteger("type"))
    }
}
