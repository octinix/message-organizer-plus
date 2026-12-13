package com.octinix.sms.core.classify

enum class Protected { OTP, SECURITY, MONEY, BILL, TRAVEL, DELIVERY }

private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

private val AMOUNT = rx("(\\brs\\.?|\\binr|₹)\\s*\\d[\\d,]*(\\.\\d+)?")

object ProtectedDetector {
    private val security = listOf(
        rx("\\bbeneficiary\\b.{0,80}\\b(added|registered)\\b|\\b(added|registered)\\b.{0,40}\\bbeneficiary\\b"),
        rx("\\bnew (device|login)\\b|\\blogin\\b.{0,30}\\bnew device\\b|\\b(new|unrecognized|unknown) device\\b"),
        rx("\\b(password|pin|mpin|upi pin)\\b.{0,40}\\b(changed|reset|updated)\\b"),
        rx("\\bcard\\b.{0,40}\\b(blocked|hotlisted)\\b|\\b(blocked|hotlisted)\\b.{0,40}\\bcard\\b"),
        rx("\\bnot done by you\\b|\\bif not you\\b|\\bnot initiated by you\\b"),
    )
    private val moneyWord = rx("\\b(debited|credited|refund(ed)?|withdrawn|spent)\\b")
    private val moneyWithAmount = rx("\\b(received|txn of|transaction of)\\b")
    private val paymentOf = rx("\\bpayment of\\b")
    private val successful = rx("\\bsuccessful(ly)?\\b")
    private val due = rx("\\b(due|due date|overdue)\\b")
    private val bill = listOf(
        rx("\\bpremium\\b.{0,30}\\bdue\\b|\\bdue\\b.{0,30}\\bpremium\\b"),
        rx("\\bplan\\b.{0,40}\\bexpir(y|es|ed)\\b|\\bexpir(y|es|ed)\\b.{0,40}\\bplan\\b"),
        rx("\\brecharge\\b.{0,40}\\b(due|expir\\w*|pending)\\b"),
        rx("\\bbill\\b.{0,15}\\bgenerated\\b"),
    )
    private val travel = listOf(
        rx("\\bPNR[:\\s-]*\\d{10}\\b"),
        rx("\\btrain\\s*(no\\.?|number)?\\s*:?\\s*\\d{5}\\b"),
        rx("\\bflight\\s*(no\\.?|number)?\\s*:?\\s*[A-Z0-9]{2}\\s?-?\\d{2,4}\\b.{0,80}\\d{1,2}[-/ ](\\d{1,2}|[a-z]{3})[-/ ]\\d{2,4}"),
        rx("\\bboarding pass\\b"),
        rx("\\bbooking (is )?confirmed\\b"),
    )
    private val delivery = listOf(
        rx("\\b(shipped|out for delivery|delivered|dispatched)\\b"),
        rx("\\bAWB\\b|\\btracking (no\\.?|number|id)\\b"),
    )

    fun detect(body: String): Set<Protected> {
        val found = mutableSetOf<Protected>()
        if (OtpExtractor.extract(body) != null) found += Protected.OTP
        val hasAmount = AMOUNT.containsMatchIn(body)
        if (security.any { it.containsMatchIn(body) }) found += Protected.SECURITY
        if (moneyWord.containsMatchIn(body) ||
            (hasAmount && moneyWithAmount.containsMatchIn(body)) ||
            (hasAmount && paymentOf.containsMatchIn(body) && successful.containsMatchIn(body))
        ) found += Protected.MONEY
        if ((hasAmount && due.containsMatchIn(body)) || bill.any { it.containsMatchIn(body) }) found += Protected.BILL
        if (travel.any { it.containsMatchIn(body) }) found += Protected.TRAVEL
        if (delivery.any { it.containsMatchIn(body) }) found += Protected.DELIVERY
        return found
    }
}

object PromoDetector {
    const val STRONG = 2

    private val url = rx("https?://|\\bwww\\.|\\b[a-z0-9-]+\\.(com|in|co|net|org|ly)/")
    private val callToAction = rx("\\b(visit|book now|shop|buy|apply now|click|grab|hurry|download|register now)\\b")
    private val offer = rx("\\b(offers?|discounts?|sale|cashback|deals|packages|pre-approved|upto|free|limited period)\\b|%\\s*off")

    fun score(body: String): Int =
        listOf(url, callToAction, offer).count { it.containsMatchIn(body) }

    fun isStrong(body: String): Boolean = score(body) >= STRONG
}

fun Set<Protected>.toMask(): Int = fold(0) { acc, p -> acc or (1 shl p.ordinal) }

fun protectedFromMask(mask: Int): Set<Protected> =
    Protected.values().filter { mask and (1 shl it.ordinal) != 0 }.toSet()
