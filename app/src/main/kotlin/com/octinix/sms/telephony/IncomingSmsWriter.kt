package com.octinix.sms.telephony

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsMessage

data class IncomingSms(val address: String, val body: String, val sentAtMs: Long, val subId: Int)

/** Builds an incoming SMS from its PDUs and writes it to the system inbox. */
object IncomingSmsWriter {
    /** Joins the part bodies in array order; address and timestamp come from the first part. */
    fun fromPdus(messages: Array<SmsMessage>, subId: Int): IncomingSms {
        val first = messages.first()
        return IncomingSms(
            address = first.originatingAddress ?: "",
            body = messages.joinToString("") { it.messageBody ?: "" },
            sentAtMs = first.timestampMillis,
            subId = subId,
        )
    }

    fun insert(resolver: ContentResolver, sms: IncomingSms, nowMs: Long): Uri? {
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, sms.address)
            put(Telephony.Sms.BODY, sms.body)
            put(Telephony.Sms.DATE, nowMs)
            put(Telephony.Sms.DATE_SENT, sms.sentAtMs)
            put(Telephony.Sms.READ, 0)
            put(Telephony.Sms.SEEN, 0)
            put(Telephony.Sms.SUBSCRIPTION_ID, sms.subId)
        }
        return resolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
    }
}
