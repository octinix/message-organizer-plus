package com.octinix.sms.telephony

import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SubscriptionManager
import android.util.Log
import com.octinix.sms.SmsApp
import com.octinix.sms.core.classify.Direction
import com.octinix.sms.core.classify.TransactionParser
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.provider.ProviderSource
import com.octinix.sms.data.sync.MessageIndexer
import com.octinix.sms.notify.Notifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Receives incoming SMS while this app is the default. The provider write comes first, then indexing. */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val graph = (context.applicationContext as SmsApp).graph
        val stored = store(context, intent) ?: return
        val pending = goAsync()
        scope.launch {
            try {
                process(stored, graph.providerSource, graph.indexer, { sms, uid -> notifyIncoming(graph.notifier, sms, uid) })
                // A new debit may push a category over its budget.
                try {
                    if (shouldCheckBudgets(stored.sms.body, graph.db.money().budgetsOnce().isNotEmpty())) {
                        graph.budgetAlerts.check(java.time.YearMonth.now())
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Budget check failed", e)
                }
                // A new bill or ticket may add an alert.
                try {
                    graph.reminderScheduler.reschedule()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Reminder reschedule failed", e)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SmsDeliverReceiver"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Only a debit can push a budget over its limit, so anything else skips the Finance rebuild. */
        fun shouldCheckBudgets(body: String, hasBudgets: Boolean): Boolean =
            hasBudgets && TransactionParser.parse(body)?.direction == Direction.DEBIT

        class Stored(val sms: IncomingSms, val rowId: Long?)

        /** Parses the intent and writes the message to the provider. Returns null if it carries no SMS. */
        fun store(context: Context, intent: Intent, nowMs: Long = System.currentTimeMillis()): Stored? {
            val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            if (parts.isNullOrEmpty()) return null
            val subId = intent.getIntExtra(
                SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
                SubscriptionManager.INVALID_SUBSCRIPTION_ID,
            )
            val sms = IncomingSmsWriter.fromPdus(parts, subId)
            val rowId = try {
                IncomingSmsWriter.insert(context.contentResolver, sms, nowMs)?.let { ContentUris.parseId(it) }
            } catch (e: Exception) {
                Log.w(TAG, "Could not write incoming SMS to provider", e)
                null
            }
            return Stored(sms, rowId)
        }

        /** Indexes the stored row and notifies. Failures are logged, never thrown. */
        suspend fun process(
            stored: Stored,
            provider: ProviderSource,
            indexer: MessageIndexer,
            onIncoming: suspend (IncomingSms, String?) -> Unit,
        ) {
            var uid: String? = null
            try {
                val raw = stored.rowId?.let { provider.readOne(MsgKind.SMS, it) }
                if (raw != null) {
                    indexer.index(listOf(raw))
                    uid = MessageIndexer.uidOf(raw.kind, raw.systemId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Indexing incoming SMS failed; the provider row is kept", e)
            }
            // Notified even when the write or indexing failed, so the user still sees the message.
            try {
                onIncoming(stored.sms, uid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Notifying incoming SMS failed", e)
            }
        }

        /** Whole receiver logic in one call: store, then index and notify. */
        suspend fun handleDeliver(
            context: Context,
            intent: Intent,
            provider: ProviderSource,
            indexer: MessageIndexer,
            onIncoming: suspend (IncomingSms, String?) -> Unit,
        ) {
            val stored = store(context, intent) ?: return
            process(stored, provider, indexer, onIncoming)
        }

        /** Notifies from the indexed row when there is one, else straight from the received SMS. */
        private suspend fun notifyIncoming(notifier: Notifier, sms: IncomingSms, uid: String?) {
            if (uid != null) notifier.onIncoming(uid) else notifier.onIncomingUnstored(sms)
        }
    }
}
