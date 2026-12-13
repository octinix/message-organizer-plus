package com.octinix.sms.core.finance

import com.octinix.sms.core.classify.TransactionParser
import java.math.BigDecimal
import java.time.LocalDate

/** Fields read from a credit card bill SMS. Any field may be missing. */
data class CardStatement(
    val totalDue: BigDecimal? = null,
    val minDue: BigDecimal? = null,
    val dueDate: LocalDate? = null,
    val availableLimit: BigDecimal? = null,
    val creditLimit: BigDecimal? = null,
    val last4: String? = null,
    val payLink: String? = null,
)

object CardStatementParser {
    private const val AMT = "[^.\\n]{0,40}?(?:(?<![A-Za-z])(?:rs|inr)\\.?|\u20B9)\\s*(\\d[\\d,]*(?:\\.\\d+)?)"
    private val opts = setOf(RegexOption.IGNORE_CASE)

    private val minLabel = Regex("(?:minimum|min\\.?)\\s*(?:amount|amt)?\\s*(?:due|payable)", opts)
    private val minRx = Regex("(?:minimum|min\\.?)\\s*(?:amount|amt)?\\s*(?:due|payable)$AMT", opts)
    private val totalRx = Regex(
        "(?:total\\s+(?:(?:amount|amt)\\s+)?(?:due|payable)|total\\s+outstanding|(?:amount|amt)\\s+due|outstanding)$AMT", opts,
    )
    private val availRx = Regex("(?:avl|avail(?:able)?)\\.?\\s*(?:credit\\s*|cr\\.?\\s*)?(?:limit|lmt)$AMT", opts)
    private val limitRx = Regex(
        "(?<!available\\s)(?<!avail\\s)(?<!avl\\s)(?<!avl\\.\\s)(?<!avail\\.\\s)credit\\s+(?:limit|lmt)$AMT", opts,
    )

    private const val DMY = "(\\d{1,2})[-/ ]([A-Za-z]{3,9}|\\d{1,2})[-/ ,]+(\\d{2,4})"
    private const val MDY = "([A-Za-z]{3,9})\\s+(\\d{1,2}),?\\s+(\\d{4})"
    private const val DUE_LEAD = "(?:due\\s*(?:date)?|pay(?:able)?\\s+by)\\s*(?:is|on|by|:|-)*\\s*"
    private val dueDmy = Regex(DUE_LEAD + DMY, opts)
    private val dueMdy = Regex(DUE_LEAD + MDY, opts)
    private val link = Regex("https://[^\\s]+", opts)
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun parse(body: String): CardStatement? {
        val min = amount(minRx, body)
        val blanked = minLabel.replace(body) { " ".repeat(it.value.length) }
        val total = amount(totalRx, blanked)
        val due = dueDate(body)
        if (min == null && due == null) return null
        return CardStatement(
            totalDue = total,
            minDue = min,
            dueDate = due,
            availableLimit = amount(availRx, body),
            creditLimit = amount(limitRx, body),
            last4 = TransactionParser.accountLast4(body),
            payLink = link.find(body)?.value?.trimEnd('.', ',', ')', ';'),
        )
    }

    private fun amount(rx: Regex, body: String): BigDecimal? =
        rx.find(body)?.groupValues?.get(1)?.replace(",", "")?.toBigDecimalOrNull()

    private fun dueDate(body: String): LocalDate? {
        dueDmy.find(body)?.let { m ->
            val (d, mo, y) = m.destructured
            date(y, month(mo), d)?.let { return it }
        }
        dueMdy.find(body)?.let { m ->
            val (mo, d, y) = m.destructured
            date(y, month(mo), d)?.let { return it }
        }
        return null
    }

    private fun month(s: String): Int? =
        s.toIntOrNull() ?: months.indexOf(s.take(3).lowercase()).takeIf { it >= 0 }?.plus(1)

    private fun date(y: String, m: Int?, d: String): LocalDate? {
        if (m == null) return null
        val year = y.toInt().let { if (y.length <= 2) 2000 + it else it }
        return try { LocalDate.of(year, m, d.toInt()) } catch (e: java.time.DateTimeException) { null }
    }
}
