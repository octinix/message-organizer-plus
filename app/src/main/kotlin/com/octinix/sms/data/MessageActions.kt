package com.octinix.sms.data

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import android.provider.Telephony
import android.util.Log
import com.octinix.sms.core.classify.Classifier
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.classify.protectedFromMask
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.core.sender.SenderParser
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MessageFlags
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.db.SenderPrefs
import com.octinix.sms.notify.MessageNotifications
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Everything the user can do to a message or a sender. Choices go to the user-state tables so an
 * index rebuild keeps them; the provider is touched only for delete and read state.
 */
class MessageActions(private val context: Context, private val db: AppDatabase) {
    suspend fun star(uid: String, on: Boolean) {
        val state = db.userState()
        state.upsertFlags((state.flags(uid) ?: MessageFlags(uid)).copy(starred = on))
    }

    suspend fun delete(uids: List<String>) {
        if (uids.isEmpty()) return
        deleteRows(db.messages().byUids(uids))
    }

    suspend fun deleteConversation(senderKey: String) {
        deleteRows(db.messages().bySender(senderKey))
    }

    private suspend fun deleteRows(rows: List<MessageEntity>) {
        if (rows.isEmpty()) return
        withContext(Dispatchers.IO) {
            for (m in rows) {
                try {
                    context.contentResolver.delete(providerUri(m), null, null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Could not delete ${m.uid} from the provider", e)
                }
            }
        }
        db.messages().deleteByUids(rows.map { it.uid })
        MessageNotifications.cancelMessages(context, rows.map { it.uid })
    }

    /** Marks read or unread in Room and in the system provider (read, and seen when reading). Runs off the main thread. */
    suspend fun setRead(uids: List<String>, read: Boolean) {
        if (uids.isEmpty()) return
        withContext(Dispatchers.IO) {
            val rows = uids.chunked(DB_CHUNK).flatMap { db.messages().byUids(it) }
            for (chunk in uids.chunked(DB_CHUNK)) {
                if (read) db.messages().markRead(chunk) else db.messages().markUnread(chunk)
            }
            if (read) MessageNotifications.cancelMessages(context, rows.map { it.uid })
            val values = ContentValues().apply {
                put(Telephony.Sms.READ, if (read) 1 else 0)
                if (read) put(Telephony.Sms.SEEN, 1)
            }
            // One provider call per batch instead of one per row.
            for ((authority, group) in rows.groupBy { providerUri(it).authority.orEmpty() }) {
                for (batch in group.chunked(PROVIDER_BATCH)) {
                    try {
                        val ops = ArrayList(batch.map { ContentProviderOperation.newUpdate(providerUri(it)).withValues(values).build() })
                        context.contentResolver.applyBatch(authority, ops)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not update read state of ${batch.size} messages in the provider", e)
                    }
                }
            }
        }
    }

    /** Marks every unread, non-blocked message of one tab read, across all senders. */
    suspend fun markTabRead(tab: Tab) = withContext(Dispatchers.IO) {
        setRead(db.messages().unreadUidsInTab(tab), true)
    }

    /** Marks read every message that currently has a notification, then clears them and the summary. */
    suspend fun markNotifiedRead() = withContext(Dispatchers.IO) {
        val keys = MessageNotifications.notifiedKeys(context)
        setRead(keys, true)
        // Also clears notifications of messages that were never stored.
        MessageNotifications.cancelMessages(context, keys)
    }

    /** False, and nothing changes, when the message is protected and the target is Promotions. */
    suspend fun moveMessage(uid: String, to: Tab): Boolean {
        val m = db.messages().byUid(uid) ?: return false
        val protected = protectedFromMask(m.protectedMask)
        if (!Classifier.canMoveTo(protected, to)) return false
        val state = db.userState()
        val flags = (state.flags(uid) ?: MessageFlags(uid)).copy(manualTab = to)
        state.upsertFlags(flags)
        db.messages().setTab(uid, Classifier.resolve(m.autoTab, protected, state.prefs(m.senderKey)?.overrideTab, to))
        return true
    }

    /** Protected messages stay in Transactions, and a message the user moved by hand keeps its own tab. */
    suspend fun moveSender(senderKey: String, to: Tab) {
        val state = db.userState()
        state.upsertPrefs((state.prefs(senderKey) ?: SenderPrefs(senderKey)).copy(overrideTab = to))
        for (m in db.messages().bySender(senderKey)) {
            val tab = Classifier.resolve(m.autoTab, protectedFromMask(m.protectedMask), to, state.flags(m.uid)?.manualTab)
            if (tab != m.tab) db.messages().setTab(m.uid, tab)
        }
    }

    /** A blank or null name clears the custom name. */
    suspend fun rename(senderKey: String, name: String?) {
        val state = db.userState()
        state.upsertPrefs((state.prefs(senderKey) ?: SenderPrefs(senderKey)).copy(customName = name?.trim()?.ifEmpty { null }))
    }

    /** Messages are never deleted. A person's number also goes to the system block list, when the system allows it. */
    suspend fun block(senderKey: String, on: Boolean) {
        val state = db.userState()
        state.upsertPrefs((state.prefs(senderKey) ?: SenderPrefs(senderKey)).copy(blocked = on))
        if (on) MessageNotifications.cancelSender(context, senderKey)
        if (SenderParser.parse(senderKey).kind == SenderKind.PERSON) setSystemBlock(senderKey, on)
    }

    /** Only the default SMS app may write the block list, and some devices throw anyway, so failures are logged. */
    private suspend fun setSystemBlock(number: String, on: Boolean) = withContext(Dispatchers.IO) {
        try {
            if (on) {
                val values = ContentValues().apply { put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number) }
                context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values)
            } else {
                BlockedNumberContract.unblock(context, number)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not update the system block list", e)
        }
        Unit
    }

    private fun providerUri(m: MessageEntity) =
        ContentUris.withAppendedId(if (m.kind == MsgKind.SMS) Telephony.Sms.CONTENT_URI else Telephony.Mms.CONTENT_URI, m.systemId)

    private companion object {
        const val TAG = "MessageActions"
        const val DB_CHUNK = 500
        const val PROVIDER_BATCH = 200
    }
}
