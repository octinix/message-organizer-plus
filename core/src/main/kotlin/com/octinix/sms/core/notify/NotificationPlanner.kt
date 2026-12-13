package com.octinix.sms.core.notify

import com.octinix.sms.core.classify.Tab

enum class Channel { PERSONAL, TRANSACTIONS, OTP, PROMOTIONS }

enum class NotifAction { COPY_OTP, REPLY, MARK_READ }

data class NotificationPlan(val channel: Channel, val actions: Set<NotifAction>)

object NotificationPlanner {
    fun plan(tab: Tab, otp: String?, blocked: Boolean, canReply: Boolean): NotificationPlan? {
        if (blocked) return null
        if (otp != null) return NotificationPlan(Channel.OTP, setOf(NotifAction.COPY_OTP, NotifAction.MARK_READ))
        return when (tab) {
            Tab.PERSONAL -> NotificationPlan(
                Channel.PERSONAL,
                if (canReply) setOf(NotifAction.REPLY, NotifAction.MARK_READ) else setOf(NotifAction.MARK_READ),
            )
            Tab.TRANSACTIONS -> NotificationPlan(Channel.TRANSACTIONS, setOf(NotifAction.MARK_READ))
            Tab.PROMOTIONS -> NotificationPlan(Channel.PROMOTIONS, setOf(NotifAction.MARK_READ))
        }
    }
}
