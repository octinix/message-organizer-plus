package com.octinix.sms.data.provider

import com.octinix.sms.data.db.MsgKind

/** One row as read from the system provider, before any parsing or classification. */
data class RawMessage(
    val kind: MsgKind,
    val systemId: Long,
    val address: String?,
    val body: String,
    val box: Int,
    val dateMs: Long,
    val read: Boolean,
    val subId: Int,
    val hasAttachment: Boolean,
    /** Provider `status` column: 0 delivered, 32 pending, 64 failed, -1 none. */
    val deliveryStatus: Int = -1,
)
