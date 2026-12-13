package com.octinix.sms.data.provider

import com.octinix.sms.data.db.MsgKind

/** Read access to the system message provider, the source of truth for the index. */
interface ProviderSource {
    fun allIds(kind: MsgKind): LongArray

    /** Messages with an id above [afterId], ascending by id. */
    fun readSince(kind: MsgKind, afterId: Long, limit: Int): List<RawMessage>

    /** Messages with an id below [beforeId], newest id first. */
    fun readNewestFirst(kind: MsgKind, beforeId: Long, limit: Int): List<RawMessage>

    fun readOne(kind: MsgKind, id: Long): RawMessage?
}
