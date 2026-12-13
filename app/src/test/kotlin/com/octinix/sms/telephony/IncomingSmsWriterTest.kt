package com.octinix.sms.telephony

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsMessage
import android.telephony.SubscriptionManager
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.provider.ProviderSource
import com.octinix.sms.data.sync.FakeProviderSource
import com.octinix.sms.data.sync.MessageIndexer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

class FakeSmsProvider : ContentProvider() {
    val inserted = mutableListOf<ContentValues>()
    override fun onCreate() = true
    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        inserted += ContentValues(values)
        return ContentUris.withAppendedId(uri, inserted.size.toLong())
    }
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun getType(u: Uri): String? = null
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IncomingSmsWriterTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val provider = FakeSmsProvider()

    @Before fun setUp() {
        ShadowContentResolver.registerProviderInternal("sms", provider)
    }

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** SMS-DELIVER PDU from "9876543210", UCS2 text, timestamp 2024-01-02 03:04:05 +0. */
    private fun pdu(text: String): ByteArray {
        val ud = text.toByteArray(Charsets.UTF_16BE)
        val ts = hex("42102030405000")
        return hex("00040A818967452301") + hex("0008") + ts + byteArrayOf(ud.size.toByte()) + ud
    }

    private fun parts(vararg t: String) = t.map { SmsMessage.createFromPdu(pdu(it), "3gpp")!! }.toTypedArray()

    @Test fun multipartBodiesJoinInOrder() {
        val sms = IncomingSmsWriter.fromPdus(parts("one ", "two ", "three"), 3)
        assertEquals("one two three", sms.body)
        assertEquals("9876543210", sms.address)
        assertEquals(3, sms.subId)
    }

    @Test fun insertWritesInboxRowWithSubId() {
        val sms = IncomingSms("9876543210", "hi", 500L, 7)
        val uri = IncomingSmsWriter.insert(context.contentResolver, sms, 900L)
        assertNotNull(uri)
        val v = provider.inserted.single()
        assertEquals("9876543210", v.getAsString("address"))
        assertEquals("hi", v.getAsString("body"))
        assertEquals(900L, v.getAsLong("date"))
        assertEquals(500L, v.getAsLong("date_sent"))
        assertEquals(0, v.getAsInteger("read"))
        assertEquals(0, v.getAsInteger("seen"))
        assertEquals(7, v.getAsInteger("sub_id"))
    }

    @Test fun indexingFailureDoesNotLoseMessage() = runBlocking {
        val db = AppDatabase.create(context, inMemory = true)
        val indexer = MessageIndexer(db)
        db.openHelper.writableDatabase.execSQL("DROP TABLE message_flags") // indexing now throws
        val source: ProviderSource = FakeProviderSource().also { it.add(1L, "9876543210", "hi") }
        val notified = mutableListOf<IncomingSms>()
        val intent = Intent(Telephony.Sms.Intents.SMS_DELIVER_ACTION)
            .putExtra("pdus", arrayOf<Any>(pdu("hi")))
            .putExtra("format", "3gpp")
            .putExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, 2)
        SmsDeliverReceiver.handleDeliver(context, intent, source, indexer) { sms, _ -> notified += sms }
        assertEquals(1, provider.inserted.size)
        assertEquals(2, provider.inserted.single().getAsInteger("sub_id"))
        assertEquals(1, notified.size)
        db.close()
    }
}
