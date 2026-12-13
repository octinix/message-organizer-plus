package com.octinix.sms.core.classify

object OtpExtractor {
    private val keyword = Regex(
        "\\b(otp|one[ -]time[ -]password|verification code|passcode|security code|auth code)\\b|\\bcode\\s*(is|:)",
        RegexOption.IGNORE_CASE,
    )
    private val digitRun = Regex("\\d+")
    private const val MONTH = "(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\.?"
    private val badPrefix = Regex(
        "(\\b(rs|inr|a/c|acct|account|ending( in| with)?|card|ref|txn|pnr|call|dial|helpline)\\.?" +
            "(\\s*(no|number|id)\\b\\.?)?[\\s:#.-]*|₹\\s*)$",
        RegexOption.IGNORE_CASE,
    )
    private val monthBefore = Regex("\\b$MONTH\\s*(\\d{1,2}(st|nd|rd|th)?,?\\s*)?$", RegexOption.IGNORE_CASE)
    private val monthAfter = Regex("^\\s*[,-]?\\s*$MONTH\\b|^\\s*[-/]\\d", RegexOption.IGNORE_CASE)
    private val phoneGroupBefore = Regex("\\d{3,4}\\s\\z")
    private val phoneGroupAfter = Regex("^\\s\\d{3,4}(\\D|\\z)")

    /** Returns the OTP digits, or null when the message has no OTP keyword or no plausible code. */
    fun extract(body: String): String? {
        val keywords = keyword.findAll(body).toList()
        if (keywords.isEmpty()) return null
        return digitRun.findAll(body)
            .filter { it.value.length in 4..8 && isPlausible(body, it) }
            .minByOrNull { c -> keywords.minOf { distance(c.range, it.range) } }
            ?.value
    }

    private fun isPlausible(body: String, m: MatchResult): Boolean {
        val start = m.range.first
        val end = m.range.last
        val before = body.getOrNull(start - 1)
        val after = body.getOrNull(end + 1)
        val head = body.substring(0, start)
        val tail = body.substring(end + 1)
        // Glued to a letter or a mask, so not a standalone code.
        if (before != null && (before.isLetter() || before == '*')) return false
        if (after != null && after.isLetter()) return false
        // Separator with a digit on the other side: a date, decimal or amount.
        if (before != null && before in "-/.," && body.getOrNull(start - 2)?.isDigit() == true) return false
        if (after != null && after in "-/.," && body.getOrNull(end + 2)?.isDigit() == true) return false
        // Years next to a month name or a date, and phone-number groups.
        if (m.value.length == 4 && (m.value.startsWith("19") || m.value.startsWith("20")) &&
            (monthBefore.containsMatchIn(head) || monthAfter.containsMatchIn(tail))
        ) return false
        if (phoneGroupBefore.containsMatchIn(head)) return false
        if (phoneGroupAfter.containsMatchIn(tail)) return false
        return !badPrefix.containsMatchIn(head)
    }

    private fun distance(a: IntRange, b: IntRange): Int = when {
        a.last < b.first -> b.first - a.last
        b.last < a.first -> a.first - b.last
        else -> 0
    }
}
