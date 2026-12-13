package com.octinix.sms.core.reminder

import java.time.LocalDate
import java.time.LocalTime

enum class TrainStatus { BOOKED, CHART_PREPARED, CANCELLED }

data class TrainTicket(
    val pnr: String,
    val train: String?,
    val date: LocalDate?,
    val departure: LocalTime?,
    val from: String?,
    val to: String?,
    val travelClass: String?,
    val berths: List<String>,
    val status: TrainStatus,
)

object TrainParser {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val pnr = Regex("PNR(?:\\s*No\\.?)?\\W{0,3}(\\d{10})(?!\\d)", opts)
    private val train = Regex("(?:TRN|Train)(?:\\s*No\\.?)?\\W{0,3}(\\d{4,5})(?!\\d)", opts)
    private val dateLabel = Regex("\\b(?:DOJ|Dt|Date of Journey)\\b", opts)
    private val onLabel = Regex("\\bon\\b", opts)
    private val departure = Regex("DP:(\\d{2}:\\d{2})", opts)
    private val route = Regex("\\b([A-Z]{2,5})-([A-Z]{2,5})\\b")
    private val travelClass = Regex("\\b(1A|2A|3A|3E|SL|CC|EC|2S|FC)\\b")
    private val berth = Regex("P\\d+-((?:WL|RAC)\\s?\\d+|[A-Z0-9]+,\\d+)")
    private val bareQueue = Regex("(?<![A-Za-z])((?:WL|RAC)\\s?\\d+)(?!\\d)")
    private val cancel = Regex("cancel|refund|\\bTDR\\b", opts)
    private val chart = Regex("chart prepared", opts)

    fun parse(body: String): TrainTicket? {
        val pnrNo = pnr.find(body)?.groupValues?.get(1) ?: return null
        val r = route.find(body)
        val status = when {
            cancel.containsMatchIn(body) -> TrainStatus.CANCELLED
            chart.containsMatchIn(body) -> TrainStatus.CHART_PREPARED
            else -> TrainStatus.BOOKED
        }
        return TrainTicket(
            pnr = pnrNo,
            train = train.find(body)?.groupValues?.get(1),
            date = SmsFields.dateAfter(body, dateLabel) ?: SmsFields.dateAfter(body, onLabel),
            departure = departure.find(body)?.groupValues?.get(1)?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
            from = r?.groupValues?.get(1),
            to = r?.groupValues?.get(2),
            travelClass = travelClass.find(body)?.groupValues?.get(1),
            berths = berth.findAll(body).map { it.groupValues[1] }.toList()
                .ifEmpty { bareQueue.findAll(body).map { it.groupValues[1] }.distinct().toList() },
            status = status,
        )
    }
}
