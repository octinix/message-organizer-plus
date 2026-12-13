package com.octinix.sms.data.provider

import android.content.ContentResolver
import android.database.Cursor
import android.provider.Telephony
import com.octinix.sms.data.db.MsgKind

/** Reads SMS rows from the system provider. MMS is not read in phase 1. */
class TelephonyProviderSource(private val resolver: ContentResolver) : ProviderSource {
    private val uri = Telephony.Sms.CONTENT_URI
    private val columns = arrayOf("_id", "address", "body", "date", "type", "read", "sub_id", "status")

    override fun allIds(kind: MsgKind): LongArray {
        if (kind != MsgKind.SMS) return LongArray(0)
        resolver.query(uri, arrayOf("_id"), null, null, null).orUnavailable().use { c ->
            val ids = LongArray(c.count)
            var i = 0
            while (c.moveToNext()) ids[i++] = c.getLong(0)
            return ids
        }
    }

    override fun readSince(kind: MsgKind, afterId: Long, limit: Int): List<RawMessage> =
        query(kind, "_id > ?", afterId, "_id ASC", limit)

    override fun readNewestFirst(kind: MsgKind, beforeId: Long, limit: Int): List<RawMessage> =
        query(kind, "_id < ?", beforeId, "_id DESC", limit)

    override fun readOne(kind: MsgKind, id: Long): RawMessage? {
        if (kind != MsgKind.SMS) return null
        return resolver.query(uri, columns, "_id = ?", arrayOf(id.toString()), null).orUnavailable().use { c ->
            if (c.moveToFirst()) c.toRaw() else null
        }
    }

    private fun query(kind: MsgKind, selection: String, arg: Long, order: String, limit: Int): List<RawMessage> {
        if (kind != MsgKind.SMS) return emptyList()
        // No LIMIT in the sort order: stop reading after [limit] rows and close the cursor instead.
        resolver.query(uri, columns, selection, arrayOf(arg.toString()), order).orUnavailable().use { c ->
            val out = ArrayList<RawMessage>(minOf(c.count, limit))
            while (out.size < limit && c.moveToNext()) out.add(c.toRaw())
            return out
        }
    }

    /** A null cursor means the provider is unavailable; fail so callers never mistake it for "no messages". */
    private fun Cursor?.orUnavailable(): Cursor = this ?: throw IllegalStateException("SMS provider unavailable")

    private fun Cursor.toRaw(): RawMessage {
        val subIdx = getColumnIndex("sub_id")
        val statusIdx = getColumnIndex("status")
        return RawMessage(
            kind = MsgKind.SMS,
            systemId = getLong(getColumnIndexOrThrow("_id")),
            address = getString(getColumnIndexOrThrow("address")),
            body = getString(getColumnIndexOrThrow("body")) ?: "",
            box = getInt(getColumnIndexOrThrow("type")),
            dateMs = getLong(getColumnIndexOrThrow("date")),
            read = getInt(getColumnIndexOrThrow("read")) != 0,
            subId = if (subIdx >= 0 && !isNull(subIdx)) getInt(subIdx) else -1,
            hasAttachment = false,
            deliveryStatus = if (statusIdx >= 0 && !isNull(statusIdx)) getInt(statusIdx) else -1,
        )
    }
}
