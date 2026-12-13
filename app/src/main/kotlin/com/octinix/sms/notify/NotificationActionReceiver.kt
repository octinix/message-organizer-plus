package com.octinix.sms.notify

import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.provider.Telephony
import android.util.Log
import android.widget.Toast
import com.octinix.sms.R
import com.octinix.sms.SmsApp
import com.octinix.sms.data.MessageActions
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.provider.ProviderSource
import com.octinix.sms.data.reminder.ReminderRepository
import com.octinix.sms.data.sync.MessageIndexer
import com.octinix.sms.telephony.SimRepository
import com.octinix.sms.telephony.SmsSender
import androidx.core.app.RemoteInput
import com.octinix.sms.core.classify.Money
import com.octinix.sms.core.classify.TransactionParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Handles the buttons on message notifications. Not exported; only our own PendingIntents reach it. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val graph = (context.applicationContext as SmsApp).graph
        val pending = goAsync()
        scope.launch {
            try {
                if (intent.action == ACTION_REMINDER_PAID) {
                    handleReminderPaid(context, intent, graph.reminderRepository)
                    return@launch
                }
                handle(context, intent, graph.db, graph.indexer, graph.providerSource)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Notification action failed", e)
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        const val ACTION_COPY_OTP = "com.octinix.sms.action.COPY_OTP"
        const val ACTION_MARK_READ = "com.octinix.sms.action.MARK_READ"
        const val ACTION_MARK_ALL_READ = "com.octinix.sms.action.MARK_ALL_READ"
        const val ACTION_DISMISSED = "com.octinix.sms.action.DISMISSED"
        const val ACTION_BALANCE = "com.octinix.sms.action.BALANCE"
        const val ACTION_DELETE = "com.octinix.sms.action.DELETE"
        const val ACTION_REPLY = "com.octinix.sms.action.REPLY"
        const val ACTION_MARK_FASTAG_READ = "com.octinix.sms.action.MARK_FASTAG_READ"
        const val EXTRA_SINCE = "since"
        const val ACTION_REMINDER_PAID = "com.octinix.sms.action.REMINDER_PAID"
        const val EXTRA_REMINDER_KEY = "reminderKey"
        const val KEY_REPLY = "reply_text"
        const val EXTRA_OTP = "otp"
        const val EXTRA_UID = "uid"
        private const val TAG = "NotifActionReceiver"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Marks the bill paid and clears its alert. The repository's onChanged reschedules. */
        suspend fun handleReminderPaid(context: Context, intent: Intent, repo: ReminderRepository) {
            val key = intent.getStringExtra(EXTRA_REMINDER_KEY) ?: return
            repo.markPaid(key)
            ReminderNotifier(context).cancel(key)
        }

        suspend fun handle(
            context: Context,
            intent: Intent,
            db: AppDatabase,
            indexer: MessageIndexer,
            provider: ProviderSource,
        ) {
            if (intent.action == ACTION_MARK_ALL_READ) {
                MessageActions(context, db).markNotifiedRead()
                return
            }
            val senderKey = intent.getStringExtra(Notifier.EXTRA_SENDER_KEY) ?: return
            val uid = intent.getStringExtra(EXTRA_UID)
            if (intent.action == ACTION_DISMISSED) {
                if (uid != null) MessageNotifications.onDismissed(context, uid)
                return
            }
            if (intent.action == ACTION_BALANCE) {
                if (uid != null) showBalance(context, senderKey, uid, db)
                return
            }
            val actions = MessageActions(context, db)
            if (intent.action == ACTION_MARK_FASTAG_READ) {
                // The trip summary stands for every FASTag message of the day, so all of them are read.
                val since = intent.getLongExtra(EXTRA_SINCE, 0L)
                actions.setRead(db.messages().bySenderSince(senderKey, since).map { it.uid }, true)
                if (uid != null) MessageNotifications.cancelMessages(context, listOf(uid))
                return
            }
            if (intent.action == ACTION_DELETE) {
                // Deleting also cancels the message's notification.
                if (uid != null) actions.delete(listOf(uid))
                return
            }
            when (intent.action) {
                ACTION_COPY_OTP -> {
                    val otp = intent.getStringExtra(EXTRA_OTP) ?: return
                    copySensitive(context, otp)
                    if (uid != null) actions.setRead(listOf(uid), true)
                }
                ACTION_MARK_READ ->
                    if (uid != null) actions.setRead(listOf(uid), true)
                    else actions.setRead(db.messages().unreadBySender(senderKey).map { it.uid }, true)
                ACTION_REPLY -> reply(context, intent, senderKey, db, indexer, provider)
                else -> return
            }
            // Copy OTP and Mark as read act on one message; a reply settles the whole conversation.
            if (intent.action == ACTION_REPLY || uid == null) MessageNotifications.cancelSender(context, senderKey)
            else MessageNotifications.cancelMessages(context, listOf(uid))
            if (intent.action == ACTION_COPY_OTP) toastCopied(context)
        }

        /** Re-posts a transaction notification (same tag and id, silently) with the account's latest known balance. */
        private suspend fun showBalance(context: Context, senderKey: String, uid: String, db: AppDatabase) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val current = nm.activeNotifications
                .firstOrNull { it.tag == MessageNotifications.tagOf(uid) && it.id == MessageNotifications.idOf(uid) }
                ?.notification ?: return
            val ex = current.extras
            val body = db.messages().byUid(uid)?.body ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
            val account = TransactionParser.parse(body)?.account ?: TransactionParser.readBalance(body)?.account
            val found = db.messages().bySender(senderKey).asReversed().firstNotNullOfOrNull { m ->
                val r = TransactionParser.readBalance(m.body) ?: return@firstNotNullOfOrNull null
                if (account != null && r.account != account) null else r to m.date
            }
            val text = if (found == null) context.getString(R.string.balance_unavailable) else {
                val date = SimpleDateFormat(context.getString(R.string.balance_date_format), Locale.getDefault()).format(Date(found.second))
                context.getString(R.string.balance_text, Money.formatInr(found.first.balance), date)
            }
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)
            val cards = listOfNotNull(current.contentView, current.bigContentView, current.headsUpContentView)
            val rebuilt = if (cards.any { it.layoutId == R.layout.notif_txn }) {
                // The transaction card keeps its coloured amount; only its detail line changes to the balance.
                for (card in cards) card.setTextViewText(R.id.txn_detail, text)
                Notification.Builder.recoverBuilder(context, current).setContentText(text).setOnlyAlertOnce(true).build()
            } else {
                Notification.Builder.recoverBuilder(context, current)
                    .setContentText(text)
                    .setStyle(Notification.BigTextStyle().bigText(body).setBigContentTitle(title).setSummaryText(text))
                    .setOnlyAlertOnce(true)
                    .build()
            }
            MessageNotifications.post(
                context, uid, senderKey, ex.getString(MessageNotifications.EXTRA_LINE).orEmpty(),
                ex.getString(MessageNotifications.EXTRA_CHANNEL) ?: current.channelId, current.`when`, rebuilt,
            )
        }

        /** Sends the typed text to the sender, then marks the conversation read. The caller cancels the notification. */
        private suspend fun reply(
            context: Context,
            intent: Intent,
            senderKey: String,
            db: AppDatabase,
            indexer: MessageIndexer,
            provider: ProviderSource,
        ) {
            val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY)?.toString()?.trim()
            if (text.isNullOrEmpty()) return
            val history = db.messages().bySender(senderKey)
            val last = history.lastOrNull { it.box == Telephony.Sms.MESSAGE_TYPE_INBOX } ?: history.lastOrNull()
            val sims = SimRepository(context)
            val active = sims.active()
            val subId = last?.subId?.takeIf { id -> active.any { it.subId == id } }
                ?: sims.preferredSubId(SettingsStore(context).defaultSimSubId.first())
            try {
                SmsSender(context, db, indexer, provider).send(last?.address ?: senderKey, text, subId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // SmsSender has already posted "Not sent". Not rethrown so the notification still cancels and the spinner ends.
                Log.w(TAG, "Reply could not be sent", e)
            }
            MessageActions(context, db).setRead(db.messages().unreadBySender(senderKey).map { it.uid }, true)
        }

        /** Toasts need a Looper thread; handle() runs on IO, so post to the main looper. */
        private fun toastCopied(context: Context) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, R.string.otp_copied, Toast.LENGTH_SHORT).show()
            }
        }

        internal fun copySensitive(context: Context, otp: String) {
            val clip = ClipData.newPlainText("OTP", otp)
            if (Build.VERSION.SDK_INT >= 33) {
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
        }
    }
}
