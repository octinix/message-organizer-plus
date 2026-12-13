package com.octinix.sms.telephony

import android.app.Activity
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import androidx.core.app.NotificationCompat
import com.octinix.sms.MainActivity
import com.octinix.sms.R
import com.octinix.sms.SmsApp
import com.octinix.sms.core.notify.Channel
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.provider.ProviderSource
import com.octinix.sms.data.sync.MessageIndexer
import com.octinix.sms.notify.NotificationChannels
import com.octinix.sms.notify.Notifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Collects the per-part send results and settles the outbox row as sent or failed. Not exported. */
class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val graph = (context.applicationContext as SmsApp).graph
        val code = resultCode
        val pending = goAsync()
        scope.launch {
            try {
                handle(context, intent, code, graph.db, graph.indexer, graph.providerSource)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Send status handling failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_SENT = "com.octinix.sms.action.SMS_SENT"
        const val EXTRA_UID = "uid"
        const val EXTRA_PART = "part"
        const val EXTRA_PART_COUNT = "partCount"
        private const val TAG = "SmsStatusReceiver"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        // Results per message so far. In memory only: if the process dies mid-send the row stays in the outbox.
        private val results = HashMap<String, MutableMap<Int, Boolean>>()

        /** Records one part's result; once all parts reported, settles the row. */
        suspend fun handle(
            context: Context,
            intent: Intent,
            resultCode: Int,
            db: AppDatabase,
            indexer: MessageIndexer,
            provider: ProviderSource,
        ) {
            val uid = intent.getStringExtra(EXTRA_UID) ?: return
            val part = intent.getIntExtra(EXTRA_PART, 0)
            val count = intent.getIntExtra(EXTRA_PART_COUNT, 1)
            val done = synchronized(results) {
                val map = results.getOrPut(uid) { HashMap() }
                map[part] = resultCode == Activity.RESULT_OK
                if (map.size >= count) results.remove(uid) else null
            } ?: return
            val type = if (done.values.all { it }) Telephony.Sms.MESSAGE_TYPE_SENT else Telephony.Sms.MESSAGE_TYPE_FAILED
            val id = uid.removePrefix("sms:").toLongOrNull() ?: return
            settle(context, uid, id, type, provider, indexer, db)
        }

        /** Writes the final type to the provider row, re-indexes it, and warns when it failed. */
        suspend fun settle(
            context: Context,
            uid: String,
            id: Long,
            type: Int,
            provider: ProviderSource,
            indexer: MessageIndexer,
            db: AppDatabase,
        ) {
            try {
                val values = ContentValues().apply {
                    put(Telephony.Sms.TYPE, type)
                    // A failed send will never get a delivery report, so do not leave it pending.
                    if (type == Telephony.Sms.MESSAGE_TYPE_FAILED) put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_FAILED)
                }
                context.contentResolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, id), values, null, null)
            } catch (e: Exception) {
                Log.w(TAG, "Could not update $uid in the provider", e)
            }
            try {
                provider.readOne(MsgKind.SMS, id)?.let { indexer.index(listOf(it)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Re-indexing $uid failed", e)
            }
            if (type == Telephony.Sms.MESSAGE_TYPE_FAILED) notifyFailed(context, db, uid)
        }

        private suspend fun notifyFailed(context: Context, db: AppDatabase, uid: String) {
            val row = db.messages().byUid(uid)
            notifyUnsent(context, row?.senderKey, row?.body, uid.hashCode())
        }

        /** Posts "Not sent, tap to retry" on the personal channel; the tap opens the conversation. */
        fun notifyUnsent(context: Context, senderKey: String?, text: String?, notificationId: Int) {
            NotificationChannels.ensure(context)
            val open = PendingIntent.getActivity(
                context,
                notificationId,
                Intent(context, MainActivity::class.java)
                    .putExtra(Notifier.EXTRA_SENDER_KEY, senderKey)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, NotificationChannels.idOf(Channel.PERSONAL))
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(context.getString(R.string.send_failed))
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            context.getSystemService(NotificationManager::class.java).notify(notificationId, n)
        }
    }
}
