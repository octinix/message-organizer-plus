package com.octinix.sms.notify

import com.octinix.sms.data.reminder.ReminderItem

/** Picks which reminder alerts are due. Pure, so the alarm logic can be tested without Android. */
object ReminderAlerts {
    /** An alert later than this is stale; only the newest alert of an item survives, once. */
    const val STALE_MS = 12L * 60 * 60 * 1000

    /**
     * Alert times of [item]. A snooze stands in for every alert before it; a manual reminder
     * alerts at its due time.
     */
    fun times(item: ReminderItem): List<Long> {
        val base = item.reminder?.alerts ?: item.manual?.let { listOf(it.dueAt) } ?: emptyList()
        val snooze = item.snoozeUntil ?: return base.sorted()
        return (base.filter { it > snooze } + snooze).sorted()
    }

    /** The alerts in `(lastFired, now]`, each with its item. [items] must be the upcoming ones only. */
    fun due(items: List<ReminderItem>, lastFired: Long, now: Long): List<Pair<ReminderItem, Long>> {
        val out = mutableListOf<Pair<ReminderItem, Long>>()
        for (item in items) {
            val hits = times(item).filter { it > lastFired && it <= now }
            if (hits.isEmpty()) continue
            val newest = hits.last()
            hits.filter { it >= now - STALE_MS || it == newest }.forEach { out += item to it }
        }
        return out.sortedBy { it.second }
    }

    /** The earliest alert after [now], or null. */
    fun next(items: List<ReminderItem>, now: Long): Long? =
        items.flatMap { times(it) }.filter { it > now }.minOrNull()
}
