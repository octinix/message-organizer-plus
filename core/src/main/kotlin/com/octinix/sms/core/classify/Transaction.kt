package com.octinix.sms.core.classify

import java.math.BigDecimal
import java.math.RoundingMode

enum class Direction { DEBIT, CREDIT }

/** A bank or card transaction read from an SMS. [account] is "X" plus the last four digits. */
data class Transaction(
    val direction: Direction,
    val amount: BigDecimal,
    val account: String?,
    val counterparty: String?,
    val balance: BigDecimal? = null,
)

/** A balance read from an SMS, with the account it belongs to when the message names one. */
data class BalanceReading(val account: String?, val balance: BigDecimal)

object Money {
    /** Indian digit grouping without a currency symbol: 123456.5 -> "1,23,456.50"; whole amounts drop ".00". */
    fun formatInr(amount: BigDecimal): String {
        val s = amount.abs().setScale(2, RoundingMode.HALF_UP).toPlainString()
        val whole = s.substringBefore('.')
        val frac = s.substringAfter('.')
        val grouped = if (whole.length <= 3) whole else {
            val head = whole.dropLast(3)
            val parts = head.reversed().chunked(2).map { it.reversed() }.reversed()
            parts.joinToString(",") + "," + whole.takeLast(3)
        }
        return if (frac == "00") grouped else "$grouped.$frac"
    }
}

object TransactionParser {
    private const val VERB_WINDOW = 40
    private const val MAX_PAYEE = 24

    private val amountRx = Regex("(?<![A-Za-z])(?:rs|inr)\\.?\\s*(\\d[\\d,]*(?:\\.\\d+)?)|₹\\s*(\\d[\\d,]*(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
    private val balanceBefore = Regex("(bal(ance)?|avl|avail(able)?|limit|lmt|outstanding|minimum)\\b[^.]{0,25}$", RegexOption.IGNORE_CASE)
    private val debitVerb = Regex("\\b(debited|spent|sent|paid|withdrawn|withdrawal|purchase[d]?)\\b", RegexOption.IGNORE_CASE)
    private val creditVerb = Regex("\\b(credited|received|deposited|refund(ed)?)\\b", RegexOption.IGNORE_CASE)
    /** Card spend wordings with no debit verb ("txn of Rs X at SHOP was successful", "payment of Rs X for txn T1 on Shop was successful" but not "payment towards card", "card was used for Rs X"); used only when no other verb is found. */
    private val weakDebit = Regex("\\b(?:txn|transaction|payment)\\s+of\\b(?!.{0,60}?\\btowards\\b)(?=.*\\b(?:successful(?:ly)?|done|completed)\\b)|\\b(?:was|been)\\s+used\\s+(?:for|at)\\b", RegexOption.IGNORE_CASE)
    private val reject = Regex(
        "\\b(due|overdue|cashback|offers?|pre-?approved|eligible|congratulations|voucher|coupon|apply|failed|declined|unsuccessful|insufficient|reminder|mandate|requested?)\\b" +
            "|not\\s+(been\\s+)?(successful|completed|done)|could\\s+not|can\\s+be\\s+used" +
            "|loan\\s+(of|up\\s*to|offer)|personal\\s+loan|\\bget\\s+(upto\\s+)?(rs|inr|₹)" +
            "|(will|to)\\s+be\\s+(debited|credited)|not\\s+(been\\s+)?(debited|credited)|\\botp\\b",
        RegexOption.IGNORE_CASE,
    )
    private val accountRx = Regex(
        "\\b(?:a/c|ac|acct|account|card)\\b\\s*(?:no\\.?|number|ending(?:\\s+(?:in|with))?)?\\s*[:.\\-]?\\s*[xX*]*\\s*(\\d{3,})",
        RegexOption.IGNORE_CASE,
    )
    private val balanceRx = Regex(
        "\\b(?:avl\\.?\\s*|available\\s+|updated\\s+|total\\s+|clear\\s+)?bal(?:ance)?\\b[^₹\\n]{0,30}?(?:(?<![A-Za-z])(?:rs|inr)\\.?|₹)\\s*(\\d[\\d,]*(?:\\.\\d+)?)",
        RegexOption.IGNORE_CASE,
    )
    private val regionEnd = Regex("not\\s+you|if\\s+not|to\\s+dispute|\\bcall\\b|\\bbal\\b|\\bbalance\\b|\\bavl\\b|\\bavailable\\b|\\bupdated\\b", RegexOption.IGNORE_CASE)
    private val debitPartyRx = Regex("\\b(?:to|at|towards)\\s+(?:VPA\\s+)?", RegexOption.IGNORE_CASE)
    private val creditPartyRx = Regex("\\bfrom\\s+(?:VPA\\s+)?", RegexOption.IGNORE_CASE)
    private val stopWord = Regex(
        "\\s+(on|via|ref\\w*|txn|upi|bal|avl|not|if|call|using|from|dated|info|thru|through|by|for|has|is|and|with|in)\\b|\\.(\\s|$)|\\s-\\s|\\s*\\(",
        RegexOption.IGNORE_CASE,
    )
    private val partyChars = Regex("^[A-Za-z0-9@._&' -]{1,60}")
    private val badPartyStart = Regex("^(a/c|ac|acct|account|your|the|you|my|self|vpa)\\b", RegexOption.IGNORE_CASE)

    fun parse(body: String): Transaction? {
        if (reject.containsMatchIn(body) || OtpExtractor.extract(body) != null) return null
        val credits = creditVerb.findAll(body).map { it.range }.toList()
        val debits = debitVerb.findAll(body).map { it.range }.toList()
            .ifEmpty { if (credits.isEmpty()) weakDebit.findAll(body).map { it.range }.toList() else emptyList() }
        if (debits.isEmpty() && credits.isEmpty()) return null

        for (m in amountRx.findAll(body)) {
            if (balanceBefore.containsMatchIn(body.substring(maxOf(0, m.range.first - 40), m.range.first))) continue
            val digits = (m.groups[1] ?: m.groups[2])!!.value.replace(",", "")
            val amount = digits.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: continue
            val dd = nearest(debits, m.range)
            val cd = nearest(credits, m.range)
            val direction = when {
                dd > VERB_WINDOW && cd > VERB_WINDOW -> continue
                dd == cd -> return null
                dd < cd -> Direction.DEBIT
                else -> Direction.CREDIT
            }
            return Transaction(direction, amount, account(body), counterparty(body, m.range.last + 1, direction), balance(body))
        }
        return null
    }

    private fun balance(body: String): BigDecimal? =
        balanceRx.find(body)?.groupValues?.get(1)?.replace(",", "")?.toBigDecimalOrNull()

    /** The balance in [body], from a transaction alert or a balance-only message; null when there is none. */
    fun readBalance(body: String): BalanceReading? {
        if (OtpExtractor.extract(body) != null) return null
        val bal = balance(body) ?: return null
        return BalanceReading(account(body), bal)
    }

    private fun nearest(verbs: List<IntRange>, amount: IntRange): Int =
        verbs.minOfOrNull { v -> if (v.last < amount.first) amount.first - v.last else v.first - amount.last } ?: Int.MAX_VALUE

    /** The last four digits of the account or card number the message names, or null. */
    fun accountLast4(body: String): String? =
        accountRx.find(body)?.groupValues?.get(1)?.takeLast(4)

    private fun account(body: String): String? {
        val digits = accountRx.find(body)?.groupValues?.get(1) ?: return null
        return "X" + digits.takeLast(4)
    }

    private val upiInfoRx = Regex("info-?:?\\s*upi/[A-Za-z0-9]+/\\d+/([A-Za-z0-9 &._@-]+)", RegexOption.IGNORE_CASE)
    private val dateTimeThenMerchant = Regex("\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4}\\s+\\d{1,2}:\\d{2}(?::\\d{2})?\\s+([A-Z][A-Za-z0-9 &'.]*)")
    private val onMerchant = Regex("\\bon\\s+([A-Z][A-Z0-9&'.-]{2,}(?:\\s+[A-Z0-9&'.-]+)*)")
    private val byEmployer = Regex("\\bby\\s+([A-Z][A-Z0-9&'.-]{2,}(?:\\s+[A-Z0-9&'.-]+)*)")
    /** "on Zomato": one capitalised word, tried after the all-caps form. */
    private val onTitleMerchant = Regex("\\bon\\s+([A-Z][A-Za-z0-9&'.-]{2,})\\b")
    private val notMerchant = Regex(
        "^(a/c|ac|acct|account|card|bank|your|the|ist|upi|rs|inr|neft|imps|rtgs" +
            "|jan(uary)?|feb(ruary)?|march|april|may|june|july|aug(ust)?|sept?(ember)?|oct(ober)?|nov(ember)?|dec(ember)?" +
            "|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val trailingNoise = Regex("\\s+(salary|sal|payroll)$", RegexOption.IGNORE_CASE)

    private fun counterparty(body: String, from: Int, direction: Direction): String? {
        var region = body.substring(from)
        regionEnd.find(region)?.let { region = region.substring(0, it.range.first) }
        val rx = if (direction == Direction.DEBIT) debitPartyRx else creditPartyRx
        for (m in rx.findAll(region)) {
            val raw = partyChars.find(region.substring(m.range.last + 1))?.value ?: continue
            clean(raw, requireCaps = true)?.let { return it }
        }
        val fallbacks = if (direction == Direction.DEBIT) listOf(upiInfoRx, dateTimeThenMerchant, onMerchant, onTitleMerchant) else listOf(byEmployer)
        for (rx2 in fallbacks) {
            for (m in rx2.findAll(region)) {
                clean(m.groupValues[1], requireCaps = false)?.let { return it }
            }
        }
        return null
    }

    /** Cuts a captured party at the first stop word, drops a UPI domain and noise, and shortens it. Null when not confident. */
    private fun clean(raw: String, requireCaps: Boolean): String? {
        val cut = stopWord.find(raw)?.range?.first ?: raw.length
        var name = raw.substring(0, cut).trim(' ', '.', ',', '-', ':', ';')
        if (name.length < 2 || badPartyStart.containsMatchIn(name) || notMerchant.containsMatchIn(name)) return null
        if (name.first().isDigit() || name.none { it.isLetter() }) return null
        if (requireCaps && !name.first().isUpperCase() && '@' !in name) return null
        if ('@' in name) name = name.substringBefore('@')
        name = name.replace(trailingNoise, "").trim(' ', '.', ',', '-')
        if (name.length < 2 || name.none { it.isLetter() }) return null
        return if (name.length > MAX_PAYEE) name.take(MAX_PAYEE - 1).trimEnd(' ', '.', ',', '-') + "\u2026" else name
    }
}
