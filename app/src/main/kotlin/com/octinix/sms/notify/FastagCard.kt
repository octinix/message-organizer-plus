package com.octinix.sms.notify

import com.octinix.sms.core.classify.Money
import com.octinix.sms.core.finance.Instrument
import com.octinix.sms.core.finance.InstrumentType
import com.octinix.sms.core.reminder.FastagEvent
import com.octinix.sms.core.reminder.FastagKind
import com.octinix.sms.ui.Routes
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** [lines] is one per crossing, oldest first. [balance] is the newest balance any of the events reported. */
data class TripSummary(val count: Int, val paidTotal: BigDecimal, val lines: List<String>, val balance: BigDecimal?)

/** Pure helpers behind the FASTag notification: the day's trip summary and the Finance deep link. */
object FastagCard {
    const val EXTRA_OPEN = "fastagOpen"
    const val EXTRA_VEHICLE = "fastagVehicle"
    const val EXTRA_TODAY = "fastagToday"

    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * [events] are one vehicle's crossings for the day, oldest first, as (epoch millis, event).
     * A line reads `12:36  Rampur Toll Plaza  Annual Pass` or `21:29  Kheri Plaza KM 214  - ₹ 460`.
     */
    fun summary(
        events: List<Pair<Long, FastagEvent>>,
        passLabel: String = "Annual Pass",
        debit: (BigDecimal) -> String = { "- ₹ " + Money.formatInr(it) },
        zone: ZoneId = ZoneId.systemDefault(),
    ): TripSummary {
        var total = BigDecimal.ZERO
        val lines = events.map { (at, e) ->
            val tail = when (e.kind) {
                FastagKind.PASS_CROSSING -> passLabel
                FastagKind.LOW_BALANCE -> null
                else -> e.amount?.also { total += it }?.let(debit)
            }
            listOfNotNull(timeFormat.format(Instant.ofEpochMilli(at).atZone(zone)), e.plaza, tail).joinToString("  ")
        }
        return TripSummary(events.size, total, lines, events.lastNotNullOfOrNull { it.second.balance })
    }

    private inline fun <T, R : Any> List<T>.lastNotNullOfOrNull(f: (T) -> R?): R? {
        for (i in indices.reversed()) f(this[i])?.let { return it }
        return null
    }

    /**
     * The Finance route for a tap on the notification. The instrument key is `fastag|<issuer>|<vehicle>` and the issuer
     * can come from other SMS, so it is found here by vehicle (or the first FASTag when no vehicle is known). No FASTag opens the tab.
     */
    fun route(instruments: List<Instrument>, vehicle: String?, today: Boolean): String {
        val tags = instruments.filter { it.type == InstrumentType.FASTAG }
        val found = if (vehicle != null) tags.firstOrNull { it.key.endsWith("|$vehicle") } else tags.firstOrNull()
        return if (found == null) Routes.FINANCE else Routes.financeDetail(found.key, today)
    }
}
