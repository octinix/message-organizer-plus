package com.octinix.sms.core.reminder

import java.time.LocalDate

enum class ExpiryKind { PREPAID, BROADBAND }

data class PlanExpiry(val kind: ExpiryKind, val date: LocalDate, val ref: String?)

object ExpiryParser {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val needs = Regex("expire|validity|valid till", opts)
    private val reject = Regex("offer\\s+(?:expires|valid|ends)|% off|\\botp\\b|credit card|debit card|card\\s+(?:no\\.?\\s*)?[x*]+\\d|card\\s+ending|reward points|cashback|voucher|coupon|policy|insurance|membership|subscription", opts)
    private val broadband = Regex("broadband|fiber|fibre|ftth|wifi", opts)
    private val label = Regex("expires?|validity|valid till", opts)
    private val today = Regex("\\btoday\\b", opts)
    private val tomorrow = Regex("\\btomorrow\\b", opts)
    private val masked = Regex("(?<!\\d)\\d{2,}[Xx*]+(\\d{2,})(?!\\d)")

    fun parse(body: String, received: LocalDate): PlanExpiry? {
        if (!needs.containsMatchIn(body) || reject.containsMatchIn(body)) return null
        val date = SmsFields.dateAfter(body, label)
            ?: SmsFields.dateNoYearAfter(body, label, received)
            ?: SmsFields.dates(body).firstOrNull()?.date
            ?: received.takeIf { today.containsMatchIn(body) }
            ?: received.plusDays(1).takeIf { tomorrow.containsMatchIn(body) }
            ?: return null
        val ref = masked.find(body)?.groupValues?.get(1)?.takeLast(4) ?: SmsFields.refDigits(body)
        val kind = if (broadband.containsMatchIn(body)) ExpiryKind.BROADBAND else ExpiryKind.PREPAID
        return PlanExpiry(kind, date, ref)
    }
}
