package com.octinix.sms.data.reminder

import com.octinix.sms.core.reminder.Reminder
import com.octinix.sms.core.reminder.ReminderStatus
import com.octinix.sms.data.TxOrigin
import com.octinix.sms.data.db.ManualReminder
import com.octinix.sms.data.db.ReminderState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Exactly one of [reminder] or [manual] is set. [origin] is the newest source message of a built reminder. */
data class ReminderItem(
    val reminder: Reminder?,
    val manual: ManualReminder?,
    val effectiveStatus: ReminderStatus,
    val snoozeUntil: Long?,
    val origin: TxOrigin?,
)

data class RemindersData(val upcoming: List<ReminderItem>, val history: List<ReminderItem>)

/** Lays the user's choices (paid, dismissed, snoozed) and manual reminders over what [com.octinix.sms.core.reminder.ReminderBuilder] built. */
object ReminderOverlay {
    const val PAID = "PAID"
    const val DISMISSED = "DISMISSED"
    const val ACTIVE = "ACTIVE"

    private val open = setOf(ReminderStatus.UPCOMING, ReminderStatus.DUE_TODAY, ReminderStatus.OVERDUE)

    /** [origins] maps the ids the builder saw to messages; a lower id is a newer message. */
    fun apply(
        built: List<Reminder>,
        states: List<ReminderState>,
        manual: List<ManualReminder>,
        origins: Map<Long, TxOrigin>,
        now: Long,
        zone: ZoneId,
    ): RemindersData {
        val byKey = states.associateBy { it.key }
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val upcoming = mutableListOf<Pair<ReminderItem, Pair<LocalDate?, String>>>()
        val history = mutableListOf<Pair<ReminderItem, Long>>()

        for (r in built) {
            val st = byKey[r.key]
            val origin = r.sourceUids.minOrNull()?.let { origins[it] }
            val isOpen = r.status in open
            var status = r.status
            var dismissed = false
            var snooze: Long? = null
            if (isOpen && st != null) {
                when (st.state) {
                    PAID -> status = ReminderStatus.PAID
                    DISMISSED -> dismissed = true
                    ACTIVE -> snooze = st.snoozeUntil?.takeIf { it > now }
                }
            }
            val item = ReminderItem(r, null, status, snooze, origin)
            if (status in open && !dismissed) upcoming += item to (r.dueDate to r.key)
            else history += item to r.lastUpdated
        }

        for (m in manual) {
            val dueDay = Instant.ofEpochMilli(m.dueAt).atZone(zone).toLocalDate()
            if (m.doneAt != null) {
                history += ReminderItem(null, m, ReminderStatus.DONE, null, null) to m.doneAt
            } else {
                val status = when {
                    dueDay == today -> ReminderStatus.DUE_TODAY
                    dueDay.isBefore(today) -> ReminderStatus.OVERDUE
                    else -> ReminderStatus.UPCOMING
                }
                val snooze = m.snoozeUntil?.takeIf { it > now }
                upcoming += ReminderItem(null, m, status, snooze, null) to (dueDay to "manual:${m.id.toString().padStart(19, '0')}")
            }
        }

        return RemindersData(
            upcoming = upcoming.sortedWith(
                compareBy<Pair<ReminderItem, Pair<LocalDate?, String>>, LocalDate?>(nullsLast()) { it.second.first }.thenBy { it.second.second },
            ).map { it.first },
            history = history.sortedByDescending { it.second }.map { it.first },
        )
    }
}
