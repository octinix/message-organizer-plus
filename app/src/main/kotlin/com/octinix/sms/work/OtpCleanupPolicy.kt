package com.octinix.sms.work

import com.octinix.sms.data.OtpAutoDelete
import com.octinix.sms.data.db.MessageEntity

object OtpCleanupPolicy {
    private const val BOX_INBOX = 1

    /** Uids of received messages with an OTP that are older than the setting's age and not starred. None when OFF. */
    fun expired(messages: List<MessageEntity>, starredUids: Set<String>, setting: OtpAutoDelete, nowMs: Long): List<String> {
        val age = setting.ageMs ?: return emptyList()
        return messages
            .filter { it.box == BOX_INBOX && it.otp != null && it.uid !in starredUids && it.date <= nowMs - age }
            .map { it.uid }
    }
}
