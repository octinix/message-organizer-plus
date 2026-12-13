package com.octinix.sms.telephony

import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import com.octinix.sms.core.sender.SenderParser
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.provider.ProviderSource
import com.octinix.sms.data.provider.TelephonyProviderSource
import com.octinix.sms.data.sync.MessageIndexer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Sends SMS: outbox row first, then the radio, then the status receiver settles the row. */
class SmsSender(
    private val context: Context,
    private val db: AppDatabase,
    private val indexer: MessageIndexer,
    private val provider: ProviderSource = TelephonyProviderSource(context.contentResolver),
    /** Read on every send, so the settings switch applies to the next message. */
    private val deliveryReports: suspend () -> Boolean = { SettingsStore(context).deliveryReports.first() },
) {
    /** Returns the uid of the outbox row. Throws if the row cannot be written or the send is refused. */
    suspend fun send(address: String, text: String, subId: Int): String = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, address)
            put(Telephony.Sms.BODY, text)
            put(Telephony.Sms.DATE, System.currentTimeMillis())
            put(Telephony.Sms.READ, 1)
            put(Telephony.Sms.SEEN, 1)
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
            put(Telephony.Sms.SUBSCRIPTION_ID, subId)
            put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_PENDING)
        }
        val rowUri = try {
            context.contentResolver.insert(Telephony.Sms.Outbox.CONTENT_URI, values) ?: error("Could not write the outbox row")
        } catch (e: Exception) {
            // Nothing was stored or sent: tell the user so the text is not lost silently.
            SmsStatusReceiver.notifyUnsent(context, SenderParser.parse(address).key, text, "unsent:$address:$text".hashCode())
            throw e
        }
        val id = ContentUris.parseId(rowUri)
        val uid = MessageIndexer.uidOf(MsgKind.SMS, id)
        // A failed index is not fatal: the row exists in the provider and is re-indexed when it settles.
        reindex(id)

        try {
            val wantReports = deliveryReports()
            val manager = smsManager(subId)
            val parts = manager.divideMessage(text)
            val sent = ArrayList<PendingIntent>(parts.size)
            val delivered = if (wantReports) ArrayList<PendingIntent>(parts.size) else null
            for (i in parts.indices) {
                sent.add(partIntent(SmsStatusReceiver::class.java, SmsStatusReceiver.ACTION_SENT, "sms-sent", uid, i, parts.size, mutable = false))
                // Mutable: the telephony stack fills the status report PDU into the intent. Explicit, so allowed.
                delivered?.add(partIntent(SmsDeliveryReceiver::class.java, SmsDeliveryReceiver.ACTION_DELIVERED, "sms-delivered", uid, i, parts.size, mutable = true))
            }
            manager.sendMultipartTextMessage(address, null, parts, sent, delivered)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SmsStatusReceiver.settle(context, uid, id, Telephony.Sms.MESSAGE_TYPE_FAILED, provider, indexer, db)
            throw e
        }
        uid
    }

    private suspend fun reindex(id: Long) {
        try {
            indexer.index(listOf(provider.readOne(MsgKind.SMS, id) ?: return))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Indexing the outbox row failed", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun smsManager(subId: Int): SmsManager =
        if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            SmsManager.getDefault()
        } else {
            SmsManager.getSmsManagerForSubscriptionId(subId)
        }

    private fun partIntent(receiver: Class<*>, action: String, scheme: String, uid: String, part: Int, count: Int, mutable: Boolean): PendingIntent {
        val intent = Intent(context, receiver)
            .setAction(action)
            // Unique data per part keeps the PendingIntents apart.
            .setData(Uri.fromParts(scheme, uid, "part$part"))
            .putExtra(SmsStatusReceiver.EXTRA_UID, uid)
            .putExtra(SmsStatusReceiver.EXTRA_PART, part)
            .putExtra(SmsStatusReceiver.EXTRA_PART_COUNT, count)
        val flag = if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, 0, intent, flag or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private companion object {
        const val TAG = "SmsSender"
    }
}
