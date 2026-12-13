package com.octinix.sms.core.reminder

import java.time.DateTimeException
import java.time.LocalDate

enum class DeliveryStatus { SHIPPED, OUT_FOR_DELIVERY, DELIVERED, RETURN_PICKUP, PICKED_UP }

data class Delivery(val status: DeliveryStatus, val tracking: String?, val item: String?, val expected: LocalDate?)

object DeliveryParser {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val reject = Regex("% off|free delivery|\\bsale\\b|\\boffer|not be delivered|undelivered|attempt", opts)
    private val item = Regex("(?:package|return) (?:with|of) (.+?)\\s+(?:will|was|is|has)\\b", opts)
    private val awb = Regex("AWB\\s*(\\d{8,})", opts)
    private val subject = Regex("package|order|shipment", opts)
    private val today = Regex("\\btoday\\b", opts)
    private val tomorrow = Regex("\\btomorrow\\b", opts)
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val dayMonth = Regex("(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?\\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\b", opts)

    private val statuses = listOf(
        Regex("(?<!be )delivered\\.|was delivered|has been delivered", opts) to DeliveryStatus.DELIVERED,
        Regex("out for delivery", opts) to DeliveryStatus.OUT_FOR_DELIVERY,
        Regex("pickup .{0,40}return|return .{0,30}pickup", opts) to DeliveryStatus.RETURN_PICKUP,
        Regex("picked up", opts) to DeliveryStatus.PICKED_UP,
        Regex("shipped|will be delivered|arriving", opts) to DeliveryStatus.SHIPPED,
    )

    fun parse(body: String, received: LocalDate): Delivery? {
        if (reject.containsMatchIn(body)) return null
        val status = statuses.firstOrNull { it.first.containsMatchIn(body) }?.second ?: return null
        val expected = SmsFields.dates(body).firstOrNull()?.date ?: yearless(body, received) ?: when {
            today.containsMatchIn(body) -> received
            tomorrow.containsMatchIn(body) -> received.plusDays(1)
            else -> null
        }
        val tracking = awb.find(body)?.groupValues?.get(1)
        val itemName = item.find(body)?.groupValues?.get(1)?.trim()
        if (itemName == null && tracking == null && !subject.containsMatchIn(body)) return null
        return Delivery(status = status, tracking = tracking, item = itemName, expected = expected)
    }

    /** First day-month date on or after (received minus 7 days). */
    private fun yearless(body: String, received: LocalDate): LocalDate? {
        val m = dayMonth.find(body) ?: return null
        val day = m.groupValues[1].toInt()
        val month = months.indexOf(m.groupValues[2].lowercase()) + 1
        val floor = received.minusDays(7)
        return (received.year - 1..received.year + 1).firstNotNullOfOrNull { y ->
            try { LocalDate.of(y, month, day).takeIf { !it.isBefore(floor) } } catch (e: DateTimeException) { null }
        }
    }
}
