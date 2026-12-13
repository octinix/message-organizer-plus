package com.octinix.sms.core.reminder

import java.math.BigDecimal

enum class FastagKind { TOLL, PASS_CROSSING, RECHARGE, LOW_BALANCE }

data class FastagEvent(
    val kind: FastagKind,
    val amount: BigDecimal?,
    val plaza: String?,
    val vehicle: String?,
    val balance: BigDecimal?,
    val bank: String?,
)

object FastagParser {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val marker = Regex("fastag|toll plaza|annual pass", opts)
    private val promo = Regex("cashback|offer|get rs|\\bbuy\\b|activated|valid till", opts)
    private val bankAccount = Regex("\\b(?:a/c|acct)\\b|\\b(?:savings|current) account\\b", opts)
    private val pass = Regex("annual pass", opts)
    private val crossing = Regex("\\b(?:crossed|passed|crossing)\\b", opts)
    private val recharge = Regex("\\b(?:credited|recharged|added|received|successful)\\b|recharge of", opts)
    private val toll = Regex("\\b(?:paid|deducted|debited)\\b", opts)
    private val lowBalance = Regex("\\b(?:low|insufficient) (?:fastag )?bal(?:ance)?\\b|\\bbal(?:ance)? (?:is |running |getting )?(?:low|insufficient)\\b|below minimum", opts)
    private val vehicle = Regex("\\b[A-Z]{2}\\d{1,2}[A-Z]{0,3}\\d{4}\\b")
    private val paidFor = Regex("paid for (.+?) on ", opts)
    private val crossedAt = Regex("\\b(?:crossed|passed|at) (.+?)(?: on | for | via | from | at |\\.|,)", opts)
    private val timeStart = Regex("^\\d{1,2}:\\d{2}")
    private val balLabel = Regex("\\bbal(?:ance)?\\b", opts)
    private val bank = Regex("(?i:via|your)\\s+((?:[A-Z][A-Za-z&]*\\s+)*?Bank)\\s+(?i:FASTag)")

    fun parse(body: String): FastagEvent? {
        if (!marker.containsMatchIn(body) || promo.containsMatchIn(body) || bankAccount.containsMatchIn(body)) return null
        val kind = when {
            pass.containsMatchIn(body) && crossing.containsMatchIn(body) -> FastagKind.PASS_CROSSING
            recharge.containsMatchIn(body) -> FastagKind.RECHARGE
            toll.containsMatchIn(body) -> FastagKind.TOLL
            lowBalance.containsMatchIn(body) && SmsFields.amountAfter(body, balLabel) != null -> FastagKind.LOW_BALANCE
            else -> return null
        }
        val plaza = paidFor.find(body)?.groupValues?.get(1)?.trim() ?: run {
            val cands = crossedAt.findAll(body).map { it.groupValues[1].trim() }.filter { !timeStart.containsMatchIn(it) }.toList()
            cands.firstOrNull { it.endsWith("Plaza", ignoreCase = true) } ?: cands.firstOrNull()
        }
        return FastagEvent(
            kind = kind,
            amount = if (kind == FastagKind.LOW_BALANCE) null else SmsFields.firstAmount(body),
            plaza = plaza,
            vehicle = vehicle.find(body)?.value,
            balance = SmsFields.amountAfter(body, balLabel),
            bank = bank.find(body)?.groupValues?.get(1),
        )
    }
}
