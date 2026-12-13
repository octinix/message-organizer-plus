package com.octinix.sms.core.notify

import com.octinix.sms.core.classify.Tab.PERSONAL
import com.octinix.sms.core.classify.Tab.PROMOTIONS
import com.octinix.sms.core.classify.Tab.TRANSACTIONS
import com.octinix.sms.core.notify.NotifAction.COPY_OTP
import com.octinix.sms.core.notify.NotifAction.MARK_READ
import com.octinix.sms.core.notify.NotifAction.REPLY
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NotificationPlannerTest {
    @Test fun blockedGivesNull() = assertNull(NotificationPlanner.plan(PERSONAL, "123456", true, true))

    @Test fun otpChannel() {
        val p = NotificationPlanner.plan(PERSONAL, "123456", false, true)!!
        assertEquals(Channel.OTP, p.channel)
        assertEquals(setOf(COPY_OTP, MARK_READ), p.actions)
    }

    @Test fun personal() {
        val p = NotificationPlanner.plan(PERSONAL, null, false, false)!!
        assertEquals(Channel.PERSONAL, p.channel)
        assertEquals(setOf(MARK_READ), p.actions)
    }

    @Test fun personalCanReply() =
        assertEquals(setOf(REPLY, MARK_READ), NotificationPlanner.plan(PERSONAL, null, false, true)!!.actions)

    @Test fun transactions() {
        val p = NotificationPlanner.plan(TRANSACTIONS, null, false, true)!!
        assertEquals(Channel.TRANSACTIONS, p.channel)
        assertEquals(setOf(MARK_READ), p.actions)
    }

    @Test fun promotions() {
        val p = NotificationPlanner.plan(PROMOTIONS, null, false, true)!!
        assertEquals(Channel.PROMOTIONS, p.channel)
        assertEquals(setOf(MARK_READ), p.actions)
    }

    @Test fun otpMixedWithAdvertStillAlerts() =
        assertEquals(Channel.OTP, NotificationPlanner.plan(TRANSACTIONS, "482913", false, false)!!.channel)
}
