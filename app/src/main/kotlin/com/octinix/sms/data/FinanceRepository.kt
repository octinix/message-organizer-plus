package com.octinix.sms.data

import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.finance.FinanceBuilder
import com.octinix.sms.core.finance.FinanceInput
import com.octinix.sms.core.finance.FinanceSummary
import com.octinix.sms.core.sender.SenderCategory
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.core.classify.Direction
import com.octinix.sms.core.finance.Categorizer
import com.octinix.sms.core.finance.InstrumentType
import com.octinix.sms.core.finance.SpendCategory
import com.octinix.sms.data.db.Budget
import com.octinix.sms.data.db.CategoryOverride
import com.octinix.sms.data.db.MessageDao
import com.octinix.sms.data.db.MoneyDao
import java.math.BigDecimal
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Where a finance transaction came from, so a tap can open its conversation. */
data class TxOrigin(val senderKey: String, val uid: String)

/** [origins] is keyed by the uid that [FinanceBuilder] reports on each transaction. */
data class FinanceData(
    val summary: FinanceSummary,
    val origins: Map<Long, TxOrigin>,
    /** Message text by the same uid, used to guess a category. */
    val bodies: Map<Long, String> = emptyMap(),
)

/**
 * Reads the inbox messages Finance may use (Transactions tab, plus BANK or CARD senders), never blocked ones,
 * and builds the summary on IO. Nothing is stored on disk.
 *
 * With a [scope] the result is shared: one build serves every collector and the last result is kept (replay 1),
 * so coming back to Finance shows it at once and refreshes in the background. The build only reruns when the
 * texts Finance reads change, not when a message is merely marked read. Without a scope each [observe] builds on its own.
 */
class FinanceRepository(
    private val dao: MessageDao,
    private val directory: SenderDirectory,
    private val names: DisplayNames,
    private val money: MoneyDao? = null,
    scope: CoroutineScope? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val bankKeys by lazy { directory.keysIn(SenderCategory.BANK, SenderCategory.CARD) }

    private val shared: SharedFlow<FinanceData>? = scope?.let {
        build().shareIn(it, SharingStarted.WhileSubscribed(stopTimeoutMillis = KEEP_BUILDING_MS), replay = 1)
    }

    fun observe(): Flow<FinanceData> = shared ?: build()

    /** The last built result, or null before the first build (or without a scope). */
    fun cached(): FinanceData? = shared?.replayCache?.firstOrNull()

    /** Category of every debit (by transaction uid) with the user's per-merchant choices applied. */
    fun categories(): Flow<Map<Long, SpendCategory>> = combine(observe(), overrides()) { data, ov -> categorise(data, ov) }
        .flowOn(Dispatchers.Default)

    /** Debits in [month] summed per category, largest first, zero rows left out. */
    fun categorySpend(month: YearMonth, zone: ZoneId = ZoneId.systemDefault()): Flow<List<Pair<SpendCategory, BigDecimal>>> =
        combine(observe(), overrides()) { data, ov -> spendIn(data, ov, month, zone) }.flowOn(Dispatchers.Default)

    /** Same as [categorySpend] but built from the messages as they are now, never from a kept result. */
    suspend fun categorySpendNow(month: YearMonth, zone: ZoneId = ZoneId.systemDefault()): List<Pair<SpendCategory, BigDecimal>> =
        combine(build(), overrides()) { data, ov -> spendIn(data, ov, month, zone) }.first()

    private fun spendIn(data: FinanceData, ov: Map<String, SpendCategory>, month: YearMonth, zone: ZoneId): List<Pair<SpendCategory, BigDecimal>> {
        val cats = categorise(data, ov)
        val totals = HashMap<SpendCategory, BigDecimal>()
        for (inst in data.summary.instruments) for (t in inst.transactions) {
            // Same rule as the month's Spent: wallet and FASTag money was already counted when it left the bank or card.
            if (inst.type == InstrumentType.WALLET || inst.type == InstrumentType.FASTAG) continue
            if (t.direction != Direction.DEBIT) continue
            if (YearMonth.from(Instant.ofEpochMilli(t.date).atZone(zone)) != month) continue
            val c = cats[t.uid] ?: SpendCategory.OTHER
            totals[c] = (totals[c] ?: BigDecimal.ZERO) + t.amount
        }
        return totals.entries.filter { it.value.signum() > 0 }.sortedByDescending { it.value }.map { it.key to it.value }
    }

    /** The budget limit per category. */
    fun budgets(): Flow<Map<SpendCategory, BigDecimal>> = (money?.budgetsFlow() ?: flowOf(emptyList())).map { list ->
        list.mapNotNull { b ->
            val cat = SpendCategory.entries.firstOrNull { it.name == b.category } ?: return@mapNotNull null
            b.monthlyLimit.toBigDecimalOrNull()?.let { cat to it }
        }.toMap()
    }

    /** Saves the monthly [limit] for [category]; a null or non-positive limit removes the budget. */
    suspend fun setBudget(category: SpendCategory, limit: BigDecimal?) {
        val dao = money ?: return
        if (limit == null || limit.signum() <= 0) dao.deleteBudget(category.name)
        else dao.upsertBudget(Budget(category.name, limit.stripTrailingZeros().toPlainString(), clock()))
    }

    /** Saves [category] for [counterparty]; it applies to that merchant's past and future debits. */
    suspend fun setCategory(counterparty: String, category: SpendCategory) {
        money?.upsertOverride(CategoryOverride(Categorizer.normalise(counterparty), category.name, clock()))
    }

    private fun overrides(): Flow<Map<String, SpendCategory>> = (money?.overridesFlow() ?: flowOf(emptyList())).map { list ->
        list.mapNotNull { o -> SpendCategory.entries.firstOrNull { it.name == o.category }?.let { Categorizer.normalise(o.counterparty) to it } }.toMap()
    }

    private fun categorise(data: FinanceData, ov: Map<String, SpendCategory>): Map<Long, SpendCategory> {
        val out = HashMap<Long, SpendCategory>()
        for (inst in data.summary.instruments) for (t in inst.transactions) {
            if (t.direction != Direction.DEBIT) continue
            val body = if (inst.type == InstrumentType.FASTAG) "FASTag toll" else data.bodies[t.uid].orEmpty()
            out[t.uid] = Categorizer.resolve(t.counterparty, body, ov)
        }
        return out
    }

    private fun build(): Flow<FinanceData> = dao.financeCandidates(Tab.TRANSACTIONS, SenderKind.BUSINESS, bankKeys)
        .map { kept ->
            val origins = HashMap<Long, TxOrigin>()
            val bodies = HashMap<Long, String>()
            val resolved = HashMap<String, String>()
            val inputs = kept.mapIndexed { i, m ->
                val id = i.toLong()
                origins[id] = TxOrigin(m.senderKey, m.uid)
                bodies[id] = m.body
                val name = resolved.getOrPut(m.senderKey) { names.resolve(m.senderKey, m.senderKind) }
                FinanceInput(id, m.senderKey, name, m.date, m.body)
            }
            Triple(inputs, origins, bodies)
        }
        .distinctUntilChanged { a, b -> a.first == b.first && a.second == b.second }
        .map { (inputs, origins, bodies) -> FinanceData(FinanceBuilder.build(inputs, directory, clock()), origins, bodies) }
        .flowOn(Dispatchers.IO)

    private companion object {
        /** How long the build keeps following the messages after the last screen stopped watching. */
        const val KEEP_BUILDING_MS = 5 * 60_000L
    }
}
