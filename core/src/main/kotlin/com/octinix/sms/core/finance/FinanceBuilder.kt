package com.octinix.sms.core.finance

import com.octinix.sms.core.classify.Direction
import com.octinix.sms.core.classify.Transaction
import com.octinix.sms.core.classify.TransactionParser
import com.octinix.sms.core.reminder.FastagKind
import com.octinix.sms.core.reminder.FastagParser
import com.octinix.sms.core.sender.SenderCategory
import com.octinix.sms.core.sender.SenderDirectory
import java.math.BigDecimal
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

enum class InstrumentType { ACCOUNT, DEBIT_CARD, CREDIT_CARD, WALLET, FASTAG }

/** One SMS handed to [FinanceBuilder]. [date] is epoch millis. */
data class FinanceInput(
    val uid: Long,
    val senderKey: String,
    val senderName: String,
    val date: Long,
    val body: String,
)

data class FinanceTransaction(
    val uid: Long,
    val date: Long,
    val direction: Direction,
    val amount: BigDecimal,
    val counterparty: String?,
)

/** [balanceDate] is epoch millis. [statement] comes from the newest bill and is set for credit cards only. */
data class Instrument(
    val key: String,
    val type: InstrumentType,
    val bank: String,
    val last4: String?,
    val balance: BigDecimal?,
    val balanceDate: Long?,
    val statement: CardStatement?,
    val statementDate: Long?,
    val transactions: List<FinanceTransaction>,
)

data class FinanceSummary(
    val instruments: List<Instrument>,
    val spentThisMonth: BigDecimal,
    val receivedThisMonth: BigDecimal,
)

object FinanceBuilder {
    private val walletRx = Regex("wallet|amazon\\s*pay\\s*balance", RegexOption.IGNORE_CASE)
    private val walletBrandRx = Regex("paytm|phonepe|amazon\\s*pay", RegexOption.IGNORE_CASE)
    private val creditRx = Regex("credit\\s*card", RegexOption.IGNORE_CASE)
    private val debitRx = Regex("debit\\s*card", RegexOption.IGNORE_CASE)

    private class Item(
        val input: FinanceInput,
        val type: InstrumentType,
        val statement: CardStatement?,
        val tx: Transaction?,
        val balance: BigDecimal?,
    )

    /** [now] and message dates are epoch millis; the current month is taken in [zone]. */
    fun build(
        messages: List<FinanceInput>,
        directory: SenderDirectory,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): FinanceSummary {
        val groups = LinkedHashMap<String, MutableList<Item>>()
        val meta = HashMap<String, Pair<String, String?>>()
        val fastagEvents = ArrayList<Pair<FinanceInput, com.octinix.sms.core.reminder.FastagEvent>>()
        val plain = ArrayList<FinanceInput>()
        for (m in messages) {
            val fe = FastagParser.parse(m.body)
            if (fe != null) fastagEvents.add(m to fe) else plain.add(m)
        }
        // A pass crossing carries no bank and a recharge no vehicle: borrow them from the sender's other events.
        val bankBySender = fastagEvents.mapNotNull { (m, e) -> e.bank?.let { m.senderKey to it } }.toMap()
        fun issuer(m: FinanceInput, e: com.octinix.sms.core.reminder.FastagEvent) =
            e.bank ?: bankBySender[m.senderKey] ?: directory.lookup(m.senderKey)?.name ?: m.senderName
        val vehiclesByIssuer = fastagEvents.mapNotNull { (m, e) -> e.vehicle?.let { issuer(m, e) to it } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
        val fastag = LinkedHashMap<String, MutableList<Pair<FinanceInput, com.octinix.sms.core.reminder.FastagEvent>>>()
        for ((m, e) in fastagEvents) {
            val iss = issuer(m, e)
            val vehicle = e.vehicle ?: vehiclesByIssuer[iss]?.singleOrNull() ?: ""
            fastag.getOrPut("fastag|$iss|$vehicle") { mutableListOf() }.add(m to e)
        }
        for (m in plain) {
            val entry = directory.lookup(m.senderKey)
            val bank = entry?.name ?: m.senderName
            val parsed = CardStatementParser.parse(m.body)
            val tx = TransactionParser.parse(m.body)
            val reading = TransactionParser.readBalance(m.body)
            val last4 = parsed?.last4 ?: tx?.account?.drop(1) ?: reading?.account?.drop(1)
                ?: TransactionParser.accountLast4(m.body)
            val type = typeOf(m, entry?.category, last4, parsed)
            // A bill only counts as a card statement for a credit card; the link only from a bank or card sender.
            val statement = if (type == InstrumentType.CREDIT_CARD) parsed?.let { st ->
                val trusted = entry?.category == SenderCategory.BANK || entry?.category == SenderCategory.CARD
                st.copy(payLink = st.payLink?.takeIf { trusted && it.startsWith("https://", ignoreCase = true) })
            } else null
            val key = when {
                last4 != null -> "$bank|$last4"
                type == InstrumentType.WALLET -> "$bank|wallet"
                else -> continue
            }
            if (tx == null && reading == null && statement == null) continue
            meta[key] = bank to last4
            groups.getOrPut(key) { mutableListOf() }.add(Item(m, type, statement, tx, reading?.balance ?: tx?.balance))
        }

        val instruments = groups.map { (key, items) ->
            val newest = items.sortedByDescending { it.input.date }
            val type = newest.minOf { it.type.priority() }.let { p -> InstrumentType.values().first { it.priority() == p } }
            val bal = newest.firstOrNull { it.balance != null }
            val bills = newest.filter { it.statement != null }
            val bill = bills.firstOrNull()
            val statement = bill?.statement?.let { b ->
                CardStatement(
                    totalDue = bills.firstNotNullOfOrNull { it.statement!!.totalDue },
                    minDue = bills.firstNotNullOfOrNull { it.statement!!.minDue },
                    dueDate = bills.firstNotNullOfOrNull { it.statement!!.dueDate },
                    availableLimit = bills.firstNotNullOfOrNull { it.statement!!.availableLimit },
                    creditLimit = bills.firstNotNullOfOrNull { it.statement!!.creditLimit },
                    last4 = b.last4,
                    payLink = bills.firstNotNullOfOrNull { it.statement!!.payLink },
                )
            }
            val (bank, last4) = meta.getValue(key)
            Instrument(
                key = key,
                type = type,
                bank = bank,
                last4 = last4,
                balance = bal?.balance,
                balanceDate = bal?.input?.date,
                statement = if (type == InstrumentType.CREDIT_CARD) statement else null,
                statementDate = if (type == InstrumentType.CREDIT_CARD) bill?.input?.date else null,
                transactions = newest.mapNotNull { i ->
                    i.tx?.let { FinanceTransaction(i.input.uid, i.input.date, it.direction, it.amount, it.counterparty) }
                },
            )
        } + fastag.map { (key, list) ->
            val newest = list.sortedByDescending { it.first.date }
            val bal = newest.firstOrNull { it.second.balance != null }
            Instrument(
                key = key,
                type = InstrumentType.FASTAG,
                bank = key.split('|')[1],
                last4 = null,
                balance = bal?.second?.balance,
                balanceDate = bal?.first?.date,
                statement = null,
                statementDate = null,
                transactions = newest.filter { it.second.kind != FastagKind.LOW_BALANCE }.map { (m, e) ->
                    when (e.kind) {
                        FastagKind.TOLL -> FinanceTransaction(m.uid, m.date, Direction.DEBIT, e.amount ?: BigDecimal.ZERO, e.plaza)
                        FastagKind.RECHARGE -> FinanceTransaction(m.uid, m.date, Direction.CREDIT, e.amount ?: BigDecimal.ZERO, e.plaza)
                        FastagKind.PASS_CROSSING -> FinanceTransaction(m.uid, m.date, Direction.DEBIT, BigDecimal.ZERO, "Annual Pass")
                        FastagKind.LOW_BALANCE -> error("filtered above")
                    }
                },
            )
        }
        val sorted = instruments.sortedWith(compareBy({ it.type.ordinal }, { it.bank }, { it.last4 ?: "" }))

        val month = YearMonth.from(Instant.ofEpochMilli(now).atZone(zone))
        var spent = BigDecimal.ZERO
        var received = BigDecimal.ZERO
        for (i in sorted) {
            if (i.type == InstrumentType.WALLET || i.type == InstrumentType.FASTAG) continue
            for (t in i.transactions) {
                if (YearMonth.from(Instant.ofEpochMilli(t.date).atZone(zone)) != month) continue
                if (t.direction == Direction.DEBIT) spent += t.amount else received += t.amount
            }
        }
        return FinanceSummary(sorted, spent, received)
    }

    /** Lower is higher priority: credit card, debit card, wallet, account. */
    private fun InstrumentType.priority() = when (this) {
        InstrumentType.CREDIT_CARD -> 0
        InstrumentType.DEBIT_CARD -> 1
        InstrumentType.WALLET -> 2
        InstrumentType.ACCOUNT -> 3
        InstrumentType.FASTAG -> 4
    }

    private fun typeOf(m: FinanceInput, category: SenderCategory?, last4: String?, statement: CardStatement?): InstrumentType = when {
        category == SenderCategory.CARD || creditRx.containsMatchIn(m.body) || statement?.minDue != null -> InstrumentType.CREDIT_CARD
        debitRx.containsMatchIn(m.body) -> InstrumentType.DEBIT_CARD
        walletRx.containsMatchIn(m.body) ||
            (last4 == null && (walletBrandRx.containsMatchIn(m.senderKey) || walletBrandRx.containsMatchIn(m.senderName))) -> InstrumentType.WALLET
        else -> InstrumentType.ACCOUNT
    }
}
