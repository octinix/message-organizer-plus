package com.octinix.sms.core.reminder

import java.math.BigDecimal

data class PaymentReceived(val amount: BigDecimal, val ref: String?)

/** Reads "we received your payment" confirmations for a card, policy or connection. */
object PaymentParser {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val paymentWord = Regex("\\b(?:payment|repayment|premium)\\b", opts)
    private val receiptWord = Regex(
        "\\b(?:received|credited|successful(?:ly)?|processed|realised|thank you for (?:your|the) (?:re)?payment)\\b", opts,
    )
    private val blocked = Regex(
        "\\b(?:failed|declined|otp|refund|reversal|cashback|reward|payable|pay by|ignore if|reminder|spent|using your|fastag|pnr)\\b" +
            "|(?<!next )\\bdue (?:on|by|date)\\b|\\bto\\s+[\\w.-]+@[a-z]+", opts,
    )
    private val upi = Regex("\\bupi\\b", opts)
    private val paidBefore = Regex("\\b(?:payment of|repayment of|received|paid)[^\\d]{0,25}$", opts)
    private val paidAfter = Regex("^\\s*(?:has been |was |is |successfully )?(?:(?:re)?payment )?(?:received|paid|credited|successful)", opts)
    private val notPaid = Regex("(?:outstanding|total due|amount due|due|available|avl|balance|bal|limit)\\W{0,12}(?:of |is |now )?\\W*$", opts)
    private val bankAccount = Regex(
        "\\b(?:in|to|into) (?:your )?(?:savings |current )?(?:a/c|acct|account)\\b|\\ba/c\\s*\\S*\\s*(?:is )?credited", opts,
    )

    /** The amount next to a paid word on either side; amounts that follow outstanding, due, balance or limit are a last resort. */
    private fun pickAmount(body: String): java.math.BigDecimal? {
        val all = SmsFields.amounts(body)
        fun before(r: IntRange) = body.substring(maxOf(0, r.first - 40), r.first)
        fun after(r: IntRange) = body.substring(r.last + 1, minOf(body.length, r.last + 1 + 30))
        all.firstOrNull { (r, _) -> paidBefore.containsMatchIn(before(r)) || paidAfter.containsMatchIn(after(r)) }?.let { return it.second }
        return (all.firstOrNull { (r, _) -> !notPaid.containsMatchIn(before(r)) } ?: all.firstOrNull())?.second
    }

    fun parse(body: String): PaymentReceived? {
        if (!paymentWord.containsMatchIn(body) || !receiptWord.containsMatchIn(body)) return null
        if (blocked.containsMatchIn(body) || bankAccount.containsMatchIn(body)) return null
        val ref = SmsFields.refDigits(body)
        if (ref == null && upi.containsMatchIn(body)) return null
        val amount = pickAmount(body) ?: return null
        return PaymentReceived(amount, ref)
    }
}
