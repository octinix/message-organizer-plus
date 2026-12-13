package com.octinix.sms.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Android requires this receiver for the SMS role. MMS is not handled in phase 1. */
class MmsWapPushReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
