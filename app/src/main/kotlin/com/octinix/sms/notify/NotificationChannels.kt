package com.octinix.sms.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.octinix.sms.R
import com.octinix.sms.core.notify.Channel

object NotificationChannels {
    const val REMINDERS = "reminders"
    const val BUDGETS = "budgets"
    const val SCHEDULED = "scheduled"

    fun idOf(channel: Channel): String = when (channel) {
        Channel.PERSONAL -> "personal"
        Channel.TRANSACTIONS -> "transactions"
        Channel.OTP -> "otp"
        Channel.PROMOTIONS -> "promotions"
    }

    /** Creates the five channels. Safe to call repeatedly. */
    fun ensure(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        fun make(channel: Channel, nameRes: Int, importance: Int, vibrate: Boolean = false) {
            val c = NotificationChannel(idOf(channel), context.getString(nameRes), importance)
            if (vibrate) c.enableVibration(true)
            if (importance == NotificationManager.IMPORTANCE_LOW) {
                c.setSound(null, null)
                c.enableVibration(false)
            }
            nm.createNotificationChannel(c)
        }
        make(Channel.PERSONAL, R.string.channel_personal, NotificationManager.IMPORTANCE_HIGH)
        make(Channel.TRANSACTIONS, R.string.channel_transactions, NotificationManager.IMPORTANCE_DEFAULT)
        make(Channel.OTP, R.string.channel_otp, NotificationManager.IMPORTANCE_HIGH, vibrate = true)
        make(Channel.PROMOTIONS, R.string.channel_promotions, NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(
            NotificationChannel(REMINDERS, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH),
        )
        nm.createNotificationChannel(
            NotificationChannel(BUDGETS, context.getString(R.string.channel_budgets), NotificationManager.IMPORTANCE_DEFAULT),
        )
        nm.createNotificationChannel(
            NotificationChannel(SCHEDULED, context.getString(R.string.channel_scheduled), NotificationManager.IMPORTANCE_HIGH),
        )
    }
}
