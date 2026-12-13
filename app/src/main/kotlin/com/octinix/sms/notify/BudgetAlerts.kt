package com.octinix.sms.notify

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.octinix.sms.MainActivity
import com.octinix.sms.R
import com.octinix.sms.core.classify.Money
import com.octinix.sms.core.finance.BudgetCheck
import com.octinix.sms.core.finance.SpendCategory
import com.octinix.sms.data.db.BudgetAlert
import com.octinix.sms.data.db.MoneyDao
import com.octinix.sms.ui.finance.labelRes
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.time.YearMonth

/**
 * Posts a notification when a category's spend this month reaches 80 or 100 percent of its budget.
 * Each category and level is sent once per calendar month; the record lives in `budget_alert`, so a restart
 * or a resync never repeats it. [spendOf] gives the month's debits per category, [enabled] the settings switch.
 */
class BudgetAlerts(
    private val context: Context,
    private val money: MoneyDao,
    private val spendOf: suspend (YearMonth) -> List<Pair<SpendCategory, BigDecimal>>,
    private val enabled: suspend () -> Boolean,
) {
    private val nm = context.getSystemService(NotificationManager::class.java)

    suspend fun check(month: YearMonth) = lock.withLock {
        if (!enabled()) return@withLock
        val budgets = money.budgetsOnce()
        if (budgets.isEmpty()) return@withLock
        val spend = spendOf(month).toMap()
        val key = month.toString()
        for (b in budgets) {
            val category = SpendCategory.entries.firstOrNull { it.name == b.category } ?: continue
            val limit = b.monthlyLimit.toBigDecimalOrNull() ?: continue
            val spent = spend[category] ?: continue
            val level = BudgetCheck.crossed(spent, limit) ?: continue
            if (money.alertSent(b.category, key, level)) continue
            // Reaching 100 also settles 80, so a late 80 alert never follows it.
            if (level == 100) money.markAlert(BudgetAlert(b.category, key, 80))
            money.markAlert(BudgetAlert(b.category, key, level))
            post(category, level, spent, limit, key)
        }
    }

    /**
     * Forgets the sent levels of [month] that the budgets no longer reach (a limit raised, or removed), so
     * crossing them again later alerts again. Posts nothing.
     */
    suspend fun rearm(month: YearMonth) = lock.withLock {
        val key = month.toString()
        val sent = money.alertsIn(key)
        if (sent.isEmpty()) return@withLock
        val limits = money.budgetsOnce().associate { it.category to it.monthlyLimit.toBigDecimalOrNull() }
        val spend = spendOf(month).associate { it.first.name to it.second }
        for (a in sent) {
            val limit = limits[a.category]
            val reached = if (limit == null) null else BudgetCheck.crossed(spend[a.category] ?: BigDecimal.ZERO, limit)
            if (reached == null || reached < a.level) money.deleteAlert(a.category, key, a.level)
        }
    }

    private fun post(category: SpendCategory, level: Int, spent: BigDecimal, limit: BigDecimal, month: String) {
        NotificationChannels.ensure(context)
        val name = context.getString(category.labelRes())
        val id = "${category.name}:$month:$level".hashCode()
        val text = context.getString(R.string.budget_alert_text, Money.formatInr(spent), Money.formatInr(limit))
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java)
                .putExtra(ReminderNotifier.EXTRA_ROUTE, ROUTE_FINANCE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, NotificationChannels.BUDGETS)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(context.getString(R.string.budget_alert_title, name, level))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(open)
            // Amounts stay off the lock screen; it shows only the title.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, NotificationChannels.BUDGETS)
                    .setSmallIcon(R.drawable.ic_stat_message)
                    .setContentTitle(context.getString(R.string.budget_alert_title, name, level))
                    .build(),
            )
            .build()
        nm.notify(TAG, id, n)
    }

    companion object {
        /** Two messages arriving together must not both pass the sent check before either records it. */
        private val lock = Mutex()
        const val TAG = "budget"
        const val ROUTE_FINANCE = "finance"
    }
}
