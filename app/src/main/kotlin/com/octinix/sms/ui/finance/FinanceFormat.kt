package com.octinix.sms.ui.finance

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private const val RUPEE = "₹"

/** Rupees with Indian grouping (12,34,567), paise only when there are some. */
fun formatRupees(amount: BigDecimal): String {
    val scaled = amount.abs().setScale(2, RoundingMode.HALF_UP)
    val whole = scaled.toBigInteger().toString()
    val paise = scaled.remainder(BigDecimal.ONE).movePointRight(2).toInt()
    val grouped = if (whole.length <= 3) whole else {
        val head = whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        "$head,${whole.takeLast(3)}"
    }
    val sign = if (amount.signum() < 0) "-" else ""
    return "$sign$RUPEE $grouped" + if (paise == 0) "" else ".%02d".format(paise)
}

sealed interface Due {
    data object NoDues : Due
    data object Overdue : Due
    data object Today : Due
    data class InDays(val days: Int) : Due
}

/** The due chip for a card: no dues when nothing is owed or no date is known. */
fun dueOf(totalDue: BigDecimal?, dueDate: LocalDate?, today: LocalDate): Due {
    if (totalDue == null || totalDue.signum() <= 0 || dueDate == null) return Due.NoDues
    val days = ChronoUnit.DAYS.between(today, dueDate).toInt()
    return when {
        days < 0 -> Due.Overdue
        days == 0 -> Due.Today
        else -> Due.InDays(days)
    }
}

/** [dueOf] for a card, but no dues once its bill reminder was marked paid. */
fun cardDue(i: com.octinix.sms.core.finance.Instrument, reminders: List<com.octinix.sms.core.reminder.Reminder>, today: LocalDate): Due {
    if (com.octinix.sms.data.reminder.cardBillPaid(i, reminders)) return Due.NoDues
    val st = i.statement
    return dueOf(st?.totalDue, st?.dueDate, today)
}

/** Share of the credit limit in use, 0..1, when both the limit and the available part are known. */
fun limitUsage(creditLimit: BigDecimal?, availableLimit: BigDecimal?): Float? {
    if (creditLimit == null || availableLimit == null || creditLimit.signum() <= 0) return null
    val used = creditLimit.subtract(availableLimit).divide(creditLimit, 4, RoundingMode.HALF_UP).toFloat()
    return used.coerceIn(0f, 1f)
}
