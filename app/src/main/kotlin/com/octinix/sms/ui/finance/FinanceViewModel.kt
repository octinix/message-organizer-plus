package com.octinix.sms.ui.finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.octinix.sms.data.FinanceData
import com.octinix.sms.data.FinanceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import com.octinix.sms.core.reminder.Reminder
import com.octinix.sms.data.reminder.ReminderRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.octinix.sms.core.finance.SpendCategory
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The current month now, and again each time a new month starts, so a screen left open past midnight rolls over. */
fun monthTicker(
    now: () -> LocalDateTime = { LocalDateTime.now() },
    wait: suspend (Long) -> Unit = { delay(it) },
): Flow<YearMonth> = flow {
    while (true) {
        val t = now()
        val month = YearMonth.from(t)
        emit(month)
        val next = month.plusMonths(1).atDay(1).atStartOfDay()
        wait(java.time.Duration.between(t, next).toMillis().coerceAtLeast(1))
    }
}

/** [data] starts from the repository's last build, so it is null only before the very first one finishes. */
class FinanceViewModel(
    private val repository: FinanceRepository,
    val reveal: FinanceReveal,
    private val reminderRepository: ReminderRepository? = null,
    scope: CoroutineScope? = null,
    /** Runs after a budget is saved (re-arms its alerts) and when Budgets is left (checks them); both in [appScope]. */
    private val afterBudgetSaved: suspend () -> Unit = {},
    private val afterBudgetsLeft: suspend () -> Unit = {},
    private val appScope: CoroutineScope? = null,
) : ViewModel() {
    private val work = scope ?: viewModelScope

    val data: StateFlow<FinanceData?> = repository.observe()
        .stateIn(scope ?: viewModelScope, SharingStarted.WhileSubscribed(5_000), repository.cached())

    /** Built reminders with the user's paid choice applied to each status. */
    val reminders: StateFlow<List<Reminder>> = (reminderRepository?.observe() ?: flowOf(null))
        .map { d -> d?.let { it.upcoming + it.history }.orEmpty().mapNotNull { item -> item.reminder?.copy(status = item.effectiveStatus) } }
        .stateIn(work, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Category of every debit by transaction uid, with the user's per-merchant choices applied. */
    val categories: StateFlow<Map<Long, SpendCategory>> = repository.categories()
        .stateIn(work, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** This month's debits per category, largest first. */
    val categorySpend: StateFlow<List<Pair<SpendCategory, BigDecimal>>> = monthTicker().distinctUntilChanged().flatMapLatest { repository.categorySpend(it) }
        .stateIn(work, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Monthly limit per category that has a budget. */
    val budgets: StateFlow<Map<SpendCategory, BigDecimal>> = repository.budgets()
        .stateIn(work, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Saves the limit; an empty or zero [limit] clears the category's budget. */
    fun setBudget(category: SpendCategory, limit: BigDecimal?) {
        (appScope ?: work).launch {
            // One at a time, so quick edits are saved in the order they were typed.
            budgetLock.withLock {
                repository.setBudget(category, limit)
                afterBudgetSaved()
            }
        }
    }

    /** Called when the Budgets screen is left: alerts are only checked now, never while typing. */
    fun budgetsLeft() {
        (appScope ?: work).launch { afterBudgetsLeft() }
    }

    private val budgetLock = Mutex()

    fun setCategory(counterparty: String, category: SpendCategory) {
        work.launch { repository.setCategory(counterparty, category) }
    }

    fun markPaid(key: String) {
        val repo = reminderRepository ?: return
        work.launch { repo.markPaid(key) }
    }

    class Factory(
        private val repository: FinanceRepository,
        private val reveal: FinanceReveal,
        private val reminderRepository: ReminderRepository? = null,
        private val afterBudgetSaved: suspend () -> Unit = {},
        private val afterBudgetsLeft: suspend () -> Unit = {},
        private val appScope: CoroutineScope? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            FinanceViewModel(repository, reveal, reminderRepository, null, afterBudgetSaved, afterBudgetsLeft, appScope) as T
    }
}
