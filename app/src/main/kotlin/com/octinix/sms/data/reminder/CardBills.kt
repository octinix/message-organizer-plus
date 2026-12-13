package com.octinix.sms.data.reminder

import com.octinix.sms.core.finance.Instrument
import com.octinix.sms.core.reminder.BillKind
import com.octinix.sms.core.reminder.Reminder
import com.octinix.sms.core.reminder.ReminderKind
import com.octinix.sms.core.reminder.ReminderStatus

private val OPEN = setOf(ReminderStatus.UPCOMING, ReminderStatus.DUE_TODAY, ReminderStatus.OVERDUE)

private fun matching(instrument: Instrument, reminders: List<Reminder>, statuses: Set<ReminderStatus>): List<Reminder> {
    val ofIssuer = reminders.filter {
        it.kind == ReminderKind.BILL && it.bill?.kind == BillKind.CREDIT_CARD && it.status in statuses &&
            it.issuer.equals(instrument.bank, ignoreCase = true)
    }
    val last4 = instrument.last4
    val byRef = if (last4 == null) emptyList() else ofIssuer.filter { it.bill?.ref?.endsWith(last4) == true }
    // A bill whose ref names other digits belongs to another card; only a bill with no card digits may fall back.
    val unnamed = ofIssuer.filter { r -> r.bill?.ref?.any { it.isDigit() } != true }
    return when {
        byRef.isNotEmpty() -> byRef
        unnamed.size == 1 && ofIssuer.size == 1 -> unnamed
        else -> emptyList()
    }
}

/**
 * The key of the open BILL reminder for this card: same issuer and a ref ending with the card's last4, else the
 * only open BILL reminder of that issuer. [reminders] carry the user's choices (PAID counts as not open).
 */
fun billReminderKeyFor(instrument: Instrument, reminders: List<Reminder>): String? =
    matching(instrument, reminders, OPEN).firstOrNull()?.key

/** True when the card's current statement bill was marked paid and no open bill for it remains. */
fun cardBillPaid(instrument: Instrument, reminders: List<Reminder>): Boolean {
    if (billReminderKeyFor(instrument, reminders) != null) return false
    val due = instrument.statement?.dueDate
    return matching(instrument, reminders, setOf(ReminderStatus.PAID)).any { due == null || it.dueDate == due }
}
