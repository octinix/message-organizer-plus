package com.octinix.sms.work

import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.OtpAutoDelete
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MsgKind
import org.junit.Assert.assertEquals
import org.junit.Test

class OtpCleanupTest {
    private val now = 1_000_000_000_000L
    private val hour = 3_600_000L

    private fun msg(uid: String, ageHours: Long, otp: String? = "123456", box: Int = 1) = MessageEntity(
        uid = uid, kind = MsgKind.SMS, systemId = uid.hashCode().toLong(), senderKey = "IDFCFB",
        senderKind = SenderKind.BUSINESS, canReply = false, address = "IDFCFB", box = box,
        date = now - ageHours * hour, body = "code", autoTab = Tab.TRANSACTIONS, tab = Tab.TRANSACTIONS,
        protectedMask = 0, otp = otp, read = true, subId = -1, hasAttachment = false,
    )

    @Test fun offSelectsNone() {
        assertEquals(emptyList<String>(), OtpCleanupPolicy.expired(listOf(msg("a", 1000)), emptySet(), OtpAutoDelete.OFF, now))
    }

    @Test fun twentyFourHoursSelectsOldAndKeepsRecent() {
        val list = listOf(msg("old", 25), msg("recent", 23))
        assertEquals(listOf("old"), OtpCleanupPolicy.expired(list, emptySet(), OtpAutoDelete.HOURS_24, now))
    }

    @Test fun starredOtpIsKept() {
        assertEquals(emptyList<String>(), OtpCleanupPolicy.expired(listOf(msg("a", 30)), setOf("a"), OtpAutoDelete.HOURS_24, now))
    }

    @Test fun nonOtpIsKept() {
        assertEquals(emptyList<String>(), OtpCleanupPolicy.expired(listOf(msg("a", 30, otp = null)), emptySet(), OtpAutoDelete.HOURS_24, now))
    }

    @Test fun sentMessageIsKept() {
        assertEquals(emptyList<String>(), OtpCleanupPolicy.expired(listOf(msg("a", 30, box = 2)), emptySet(), OtpAutoDelete.HOURS_24, now))
    }

    @Test fun otherSettingsUseTheirOwnAge() {
        val list = listOf(msg("a", 2), msg("b", 24 * 8))
        assertEquals(listOf("a", "b"), OtpCleanupPolicy.expired(list, emptySet(), OtpAutoDelete.HOUR_1, now))
        assertEquals(listOf("b"), OtpCleanupPolicy.expired(list, emptySet(), OtpAutoDelete.DAYS_7, now))
    }
}
