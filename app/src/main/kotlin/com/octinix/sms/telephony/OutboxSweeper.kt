package com.octinix.sms.telephony

import android.content.Context
import android.provider.Telephony
import android.util.Log
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.provider.ProviderSource
import com.octinix.sms.data.sync.MessageIndexer

/** Fails sends the process never heard back about (it died mid-send), so they do not sit in the outbox forever. */
object OutboxSweeper {
    const val STALE_MS = 10 * 60 * 1000L

    /** Marks outbox and queued rows older than [STALE_MS] as failed and re-indexes them. Returns how many. */
    suspend fun sweep(
        context: Context,
        nowMs: Long,
        provider: ProviderSource,
        indexer: MessageIndexer,
        db: AppDatabase,
    ): Int {
        val ids = ArrayList<Long>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf("_id"),
            "type IN (${Telephony.Sms.MESSAGE_TYPE_OUTBOX}, ${Telephony.Sms.MESSAGE_TYPE_QUEUED}) AND date < ?",
            arrayOf((nowMs - STALE_MS).toString()),
            null,
        )?.use { c -> while (c.moveToNext()) ids.add(c.getLong(0)) }
        for (id in ids) {
            SmsStatusReceiver.settle(
                context, MessageIndexer.uidOf(com.octinix.sms.data.db.MsgKind.SMS, id), id,
                Telephony.Sms.MESSAGE_TYPE_FAILED, provider, indexer, db,
            )
        }
        if (ids.isNotEmpty()) Log.i("OutboxSweeper", "Failed ${ids.size} stale unsent message(s)")
        return ids.size
    }
}
