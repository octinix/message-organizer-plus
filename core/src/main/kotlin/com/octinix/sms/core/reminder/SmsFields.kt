package com.octinix.sms.core.reminder

import java.math.BigDecimal
import java.time.DateTimeException
import java.time.LocalDate

data class FoundDate(val date: LocalDate, val range: IntRange)

/** Small readers shared by the reminder parsers. All of them tolerate noisy SMS text. */
object SmsFields {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private val iso = Regex("(?<!\\d)(\\d{4})-(\\d{2})-(\\d{2})(?!\\d)")
    private val numeric = Regex("(?<!\\d)(\\d{1,2})[-/](\\d{1,2})[-/](\\d{4}|\\d{2})(?!\\d)")
    private val dayName = Regex("(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?[-/ ]*([A-Za-z]{3,9})\\.?[-/ ,]*(\\d{4}|\\d{2})(?!\\d)(?!\\s?(?:[:]|(?i:[ap]m)\\b))")
    private val nameDay = Regex("(?<![A-Za-z])([A-Za-z]{3,9})\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?,?\\s+(\\d{4})(?!\\d)")

    fun dates(text: String): List<FoundDate> {
        val all = mutableListOf<FoundDate>()
        iso.findAll(text).forEach { m ->
            make(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3])?.let { all += FoundDate(it, m.range) }
        }
        numeric.findAll(text).forEach { m ->
            make(m.groupValues[3], m.groupValues[2].toInt(), m.groupValues[1])?.let { all += FoundDate(it, m.range) }
        }
        dayName.findAll(text).forEach { m ->
            make(m.groupValues[3], month(m.groupValues[2]), m.groupValues[1])?.let { all += FoundDate(it, m.range) }
        }
        nameDay.findAll(text).forEach { m ->
            make(m.groupValues[3], month(m.groupValues[1]), m.groupValues[2])?.let { all += FoundDate(it, m.range) }
        }
        val result = mutableListOf<FoundDate>()
        for (d in all.sortedBy { it.range.first }) {
            if (result.isEmpty() || d.range.first > result.last().range.last) result += d
        }
        return result
    }

    fun dateAfter(text: String, label: Regex, window: Int = 40): LocalDate? {
        val found = dates(text)
        for (m in label.findAll(text)) {
            val from = m.range.last + 1
            found.firstOrNull { it.range.first >= from && it.range.first <= from + window }?.let { return it.date }
        }
        return null
    }

    private val noYear = Regex("(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?[-/ ]+([A-Za-z]{3,9})(?![A-Za-z0-9])", opts)

    /** A "20 Dec" style date after [label]: the next such date on or after [received]. */
    fun dateNoYearAfter(text: String, label: Regex, received: LocalDate, window: Int = 40): LocalDate? {
        for (m in label.findAll(text)) {
            val seg = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 1 + window))
            for (d in noYear.findAll(seg)) {
                val mo = month(d.groupValues[2]) ?: continue
                val day = d.groupValues[1].toInt()
                for (year in received.year..received.year + 1) {
                    val c = try { LocalDate.of(year, mo, day) } catch (e: DateTimeException) { null } ?: continue
                    if (!c.isBefore(received)) return c
                }
            }
        }
        return null
    }

    private val marked = Regex(
        "(?:(?<![A-Za-z])(?:rs|inr)\\.?(?:\\s*dr\\.?)?|₹)\\s*\\**\\s*(\\d[\\d,]*(?:\\.\\d+)?)", opts,
    )
    private val bare = Regex("^\\s*(?:is|:|-)*\\s*(\\d[\\d,]*(?:\\.\\d+)?)", opts)

    fun amountAfter(text: String, label: Regex, window: Int = 40): BigDecimal? {
        for (m in label.findAll(text)) {
            val seg = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 1 + window))
            val digits = marked.find(seg)?.groupValues?.get(1) ?: bare.find(seg)?.groupValues?.get(1) ?: continue
            digits.replace(",", "").trimEnd('.').toBigDecimalOrNull()?.let { return it }
        }
        return null
    }

    /** Every currency-marked amount with the range it occupies in [text]. */
    fun amounts(text: String): List<Pair<IntRange, BigDecimal>> = marked.findAll(text).mapNotNull { m ->
        m.groupValues[1].replace(",", "").trimEnd('.').toBigDecimalOrNull()?.let { m.range to it }
    }.toList()

    /** The first currency-marked amount in the text (Rs, INR or the rupee sign). */
    fun firstAmount(text: String): BigDecimal? =
        marked.findAll(text).firstNotNullOfOrNull { it.groupValues[1].replace(",", "").trimEnd('.').toBigDecimalOrNull() }

    private val refLabel = Regex(
        "(?<![A-Za-z])(?:card|a/c|acct|account|policy|connection|consumer|mobile|bill for|कनेक्शन)" +
            "(?:\\s*(?:no\\.?|number))?(?:\\s*ending(?:\\s+(?:with|in))?)?\\s*[:.]*\\s*\\(?\\s*([xX*]*\\s?\\d[xX*\\d]*)",
        opts,
    )
    private val trailingDigits = Regex("(\\d+)$")

    fun refDigits(text: String): String? {
        for (m in refLabel.findAll(text)) {
            val tail = trailingDigits.find(m.groupValues[1])?.value ?: continue
            return tail.takeLast(4)
        }
        return null
    }

    private val https = Regex("https:/{0,2}([A-Za-z0-9][^\\s]*)", opts)

    fun httpsLink(text: String): String? =
        https.find(text)?.let { "https://" + it.groupValues[1].trimEnd('.', ',', ')', ';') }

    private fun month(s: String): Int? = months.indexOf(s.take(3).lowercase()).takeIf { it >= 0 }?.plus(1)

    private fun make(y: String, m: Int?, d: String): LocalDate? {
        if (m == null) return null
        val year = y.toInt().let { if (y.length <= 2) 2000 + it else it }
        return try { LocalDate.of(year, m, d.toInt()) } catch (e: DateTimeException) { null }
    }
}
