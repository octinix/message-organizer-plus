package com.octinix.sms.core.reminder

import com.octinix.sms.core.classify.OtpExtractor
import com.octinix.sms.core.sender.SenderCategory
import java.math.BigDecimal
import java.time.LocalDate

enum class BillKind { CREDIT_CARD, PAY_LATER, EMI, INSURANCE, MOBILE, ELECTRICITY, OTHER }

data class Bill(
    val kind: BillKind,
    val totalDue: BigDecimal? = null,
    val minDue: BigDecimal? = null,
    val dueDate: LocalDate? = null,
    val disconnectDate: LocalDate? = null,
    val lateAmount: BigDecimal? = null,
    val ref: String? = null,
    val payLink: String? = null,
    val autoPay: Boolean = false,
    val overdue: Boolean = false,
    val dueInDays: Int? = null,
    val statementReady: Boolean = false,
)

object BillParser {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private fun rx(p: String) = Regex(p, opts)

    private val reject = rx(
        "received (your )?payment|payment .{0,30}(received|credited)|thank you for (your )?payment|" +
            "spent|purchase|declined|failed|pre-?approved|loan of|maintenance|unavailable|" +
            "has been debited|was debited|debited from|is debited|received premium|premium .{0,30}received|" +
            "refund|cash on delivery|\\bcod\\b|(?<!be )(?<!auto[- ])debited (?:on|towards)",
    )
    private val successRx = rx("successful(?:ly)?")
    private val willDebitRx = rx("will be debited")
    private val prepaidRx = rx("prepaid|recharge")
    private val billWordRx = rx("\\bbill\\b|postpaid")
    private val softReject = rx("cashback|credit limit|activated")
    private val dueLabel = rx(
        "(?<!over)due on|(?<!over)due by|due date|due dt\\.?|pay by|pay before|pay on or before|payable by|" +
            "last date(?: for payment)?|payment due|discount on payment till|" +
            "auto-paid on|(?:will|to) be (?:auto[- ]?)?debited on|देय तिथि",
    )
    private val bareDue = rx("due:")
    private val disconnectLabel = rx("disconnected .{0,80}by|विच्छेदन तिथि")
    private val minLabel = rx("min(?:imum)?\\.? ?(?:amount|amt)? ?due(?: of)?")
    private val totalLabel = rx(
        "total ?(?:(?:amt|amount) ?(?:due|payable)?|due|payable|outstanding)|outstanding of|amount due|arrears-?|statement of|premium due|" +
            "premium of|emi of|bill(?! payment)(?=(?: amount)?(?: for \\w+)?(?: is)?\\s*(?:of|:|-)?\\s*(?:rs|inr|\u20B9))|amount of|कुल बकाया",
    )
    private val lateLabel = rx("after the due date:?")
    private val overdueRx = rx("overdue(?! (?:charges?|interest|fees?|penalty))|arrears|unpaid|past due")
    private val avoidRx = rx("avoid[^.]{0,40}")
    private val inDays = rx("due in (\\d+) days?")
    private val autoPayRx = rx(
        "will be auto[- ]?(?:paid|debited)|will be debited on|scheduled to be (?:auto[- ]?)?debited|auto[- ]?debit(?:ed)?|" +
            "(?<!enable )(?<!activate )(?<!set up )(?<!to )auto-?pay",
    )
    private val readyRx = rx("statement (?:is )?(?:ready|here|generated)")

    fun parse(body: String, category: SenderCategory?): Bill? {
        if (OtpExtractor.extract(body) != null) return null
        if (reject.containsMatchIn(body)) return null
        if (successRx.containsMatchIn(body) && !willDebitRx.containsMatchIn(body)) return null
        if (prepaidRx.containsMatchIn(body) && !billWordRx.containsMatchIn(body)) return null

        val min = SmsFields.amountAfter(body, minLabel)
        val blanked = minLabel.replace(body) { " ".repeat(it.value.length) }
        val total = SmsFields.amountAfter(blanked, totalLabel)
        val due = SmsFields.dateAfter(body, dueLabel) ?: SmsFields.dateAfter(body, bareDue, 5)
        val disconnect = SmsFields.dateAfter(body, disconnectLabel, 5)
        if (due == null && softReject.containsMatchIn(body)) return null
        val days = inDays.find(body)?.groupValues?.get(1)?.toIntOrNull()
        val k = kind(body, category)
        val ready = total == null && min == null && readyRx.containsMatchIn(body) &&
            (k == BillKind.CREDIT_CARD || k == BillKind.PAY_LATER)
        if (total == null && min == null && due == null && disconnect == null && days == null && !ready) return null

        return Bill(
            kind = k,
            totalDue = total,
            minDue = min,
            dueDate = due,
            disconnectDate = disconnect,
            lateAmount = SmsFields.amountAfter(body, lateLabel),
            ref = SmsFields.refDigits(body),
            payLink = SmsFields.httpsLink(body),
            autoPay = autoPayRx.containsMatchIn(body),
            overdue = overdueRx.containsMatchIn(avoidRx.replace(body, " ")),
            dueInDays = days,
            statementReady = ready,
        )
    }

    private fun kind(body: String, category: SenderCategory?): BillKind {
        val t = body.lowercase()
        return when {
            category == SenderCategory.TELECOM -> BillKind.MOBILE
            category == SenderCategory.UTILITY -> BillKind.ELECTRICITY
            category == SenderCategory.CARD || "credit card" in t -> BillKind.CREDIT_CARD
            Regex("\\bemi\\b").containsMatchIn(t) -> BillKind.EMI
            Regex("lazypay|pay later|\\bsimpl\\b").containsMatchIn(t) -> BillKind.PAY_LATER
            Regex("policy|premium").containsMatchIn(t) -> BillKind.INSURANCE
            Regex("connection|कनेक्शन|electricity|bijli").containsMatchIn(t) ||
                category == SenderCategory.UTILITY -> BillKind.ELECTRICITY
            category == SenderCategory.TELECOM || Regex("bill for|mobile bill|postpaid").containsMatchIn(t) -> BillKind.MOBILE
            else -> BillKind.OTHER
        }
    }
}
