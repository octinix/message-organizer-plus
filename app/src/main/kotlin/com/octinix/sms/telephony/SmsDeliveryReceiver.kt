package com.octinix.sms.telephony

import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import android.util.Log
import com.octinix.sms.SmsApp
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.provider.ProviderSource
import com.octinix.sms.data.sync.MessageIndexer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Collects per-part delivery reports and settles the row's delivery status. Not exported. */
class SmsDeliveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val graph = (context.applicationContext as SmsApp).graph
        val status = tpStatus(intent) ?: return
        val pending = goAsync()
        scope.launch {
            try {
                handle(context, intent, status, graph.indexer, graph.providerSource)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Delivery report handling failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DELIVERED = "com.octinix.sms.action.SMS_DELIVERED"
        private const val TAG = "SmsDeliveryReceiver"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        // Final results per message so far; in memory only, like the sent results.
        private val results = HashMap<String, MutableMap<Int, Boolean>>()

        /** The TP-Status of the status report in [intent], or null if it cannot be read. */
        fun tpStatus(intent: Intent): Int? {
            val pdu = intent.getByteArrayExtra("pdu") ?: return null
            val format = intent.getStringExtra("format")
            return try {
                // The 0x20/0x40 thresholds are 3GPP TP-Status; 3GPP2 reports carry it shifted left 16.
                SmsMessage.createFromPdu(pdu, format)?.status?.let { if (format == "3gpp2") it shr 16 else it }
            } catch (e: Exception) {
                Log.w(TAG, "Unreadable status report", e)
                null
            }
        }

        /** Records a final report for one part; once all parts have one, writes the row's delivery status. */
        suspend fun handle(
            context: Context,
            intent: Intent,
            tpStatus: Int,
            indexer: MessageIndexer,
            provider: ProviderSource,
        ) {
            // 0x20..0x3F means the network is still trying: wait for the next report.
            if (tpStatus in 0x20..0x3F) return
            val uid = intent.getStringExtra(SmsStatusReceiver.EXTRA_UID) ?: return
            val part = intent.getIntExtra(SmsStatusReceiver.EXTRA_PART, 0)
            val count = intent.getIntExtra(SmsStatusReceiver.EXTRA_PART_COUNT, 1)
            val done = synchronized(results) {
                val map = results.getOrPut(uid) { HashMap() }
                map[part] = tpStatus < 0x20
                if (map.size >= count) results.remove(uid) else null
            } ?: return
            val id = uid.removePrefix("sms:").toLongOrNull() ?: return
            val status = if (done.values.all { it }) Telephony.Sms.STATUS_COMPLETE else Telephony.Sms.STATUS_FAILED
            try {
                val values = ContentValues().apply { put(Telephony.Sms.STATUS, status) }
                context.contentResolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, id), values, null, null)
            } catch (e: Exception) {
                Log.w(TAG, "Could not update delivery status of $uid", e)
            }
            provider.readOne(MsgKind.SMS, id)?.let { indexer.index(listOf(it)) }
        }
    }
}
