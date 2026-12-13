package com.octinix.sms.ui.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.core.finance.Instrument
import com.octinix.sms.core.finance.InstrumentType
import com.octinix.sms.ui.components.SmsCard
import com.octinix.sms.ui.components.SmsMoneySummary
import com.octinix.sms.ui.components.AmountText
import com.octinix.sms.ui.components.amountStyle
import com.octinix.sms.ui.components.tnumStyle
import com.octinix.sms.ui.components.SmsTopBar
import com.octinix.sms.ui.theme.CardStyle
import com.octinix.sms.ui.theme.LocalSmsDesign
import java.math.BigDecimal
import java.time.LocalDate

@Composable
fun FinanceScreen(vm: FinanceViewModel, onOpenInstrument: (String) -> Unit, onOpenBudgets: () -> Unit = {}) {
    val data by vm.data.collectAsState()
    val shown by vm.reveal.shown.collectAsState()
    Column(Modifier.fillMaxSize()) {
        SmsTopBar(title = stringResource(R.string.nav_finance), actions = { RevealAction(vm.reveal) })
        val summary = data?.summary
        when {
            summary == null -> FinanceLoading()
            summary.instruments.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.finance_empty), style = MaterialTheme.typography.bodyLarge)
            }
            else -> Overview(summary.instruments, vm.reminders.collectAsState().value, summary.spentThisMonth, summary.receivedThisMonth, vm.categorySpend.collectAsState().value, vm.budgets.collectAsState().value, shown, onOpenInstrument, onOpenBudgets)
        }
    }
}

@Composable
private fun Overview(
    instruments: List<Instrument>,
    reminders: List<com.octinix.sms.core.reminder.Reminder>,
    spent: BigDecimal,
    received: BigDecimal,
    categorySpend: List<Pair<com.octinix.sms.core.finance.SpendCategory, BigDecimal>>,
    budgets: Map<com.octinix.sms.core.finance.SpendCategory, BigDecimal>,
    shown: Boolean,
    onOpen: (String) -> Unit,
    onOpenBudgets: () -> Unit,
) {
    val accounts = instruments.filter { it.type == InstrumentType.ACCOUNT }
    val credit = instruments.filter { it.type == InstrumentType.CREDIT_CARD }
    val small = instruments.filter { it.type == InstrumentType.DEBIT_CARD || it.type == InstrumentType.WALLET || it.type == InstrumentType.FASTAG }
    val total = accounts.mapNotNull { it.balance }.fold(BigDecimal.ZERO, BigDecimal::add)
    val month = formatMillis(System.currentTimeMillis(), stringResource(R.string.finance_month_format))
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            SmsMoneySummary(
                label = stringResource(R.string.finance_total_balance),
                total = amountText(shown, total),
                detail = stringResource(R.string.finance_spent_received, amountText(shown, spent), amountText(shown, received), month),
            )
        }
        if (categorySpend.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.finance_by_category)) }
            items(categorySpend, key = { "cat:${it.first.name}" }) { (category, amount) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(category.labelRes()), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(amountText(shown, amount), style = LocalSmsDesign.current.amountStyle(MaterialTheme.typography.bodyMedium))
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.budgets_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                androidx.compose.material3.TextButton(onClick = onOpenBudgets) { Text(stringResource(R.string.budgets_manage)) }
            }
        }
        items(budgets.entries.sortedBy { it.key.ordinal }, key = { "bud:${it.key.name}" }) { (category, limit) ->
            val spentIn = categorySpend.firstOrNull { it.first == category }?.second ?: BigDecimal.ZERO
            BudgetBar(stringResource(category.labelRes()), spentIn, limit, shown)
        }
        if (accounts.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.finance_accounts)) }
            item {
                // Clay draws a 4dp shadow outside the card on all sides; leave room so the row does not clip it.
                val clay = LocalSmsDesign.current.cardStyle == CardStyle.CLAY
                val shadow = if (clay) 4.dp else 0.dp
                LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp + shadow, end = 16.dp + shadow, top = shadow, bottom = shadow), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(accounts, key = { it.key }) { AccountCard(it, shown, onOpen) }
                }
            }
        }
        if (credit.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.finance_credit_cards)) }
            items(credit, key = { it.key }) { CreditCardRow(it, reminders, shown, onOpen) }
        }
        if (small.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.finance_debit_cards_wallets)) }
            items(small.chunked(2), key = { row -> row.first().key }) { pair ->
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { Tile(it, shown, onOpen, Modifier.weight(1f)) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item {
            Text(
                stringResource(R.string.finance_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

/** Spent of limit for one category; the bar and the amounts turn red once the limit is passed. */
@Composable
private fun BudgetBar(name: String, spent: BigDecimal, limit: BigDecimal, shown: Boolean) {
    val over = spent > limit
    val color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val fraction = if (limit.signum() <= 0) 0f else spent.divide(limit, 4, java.math.RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.budgets_bar_of, amountText(shown, spent), amountText(shown, limit)),
                style = LocalSmsDesign.current.amountStyle(MaterialTheme.typography.bodyMedium),
                color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = color)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
}

@Composable
private fun last4Text(i: Instrument): String = if (i.type == InstrumentType.FASTAG) fastagLabel(i) else i.last4?.let { stringResource(R.string.finance_last4, it) } ?: stringResource(R.string.finance_wallet)

@Composable
internal fun fastagLabel(i: Instrument): String {
    val vehicle = i.key.substringAfterLast('|')
    return if (vehicle.isEmpty()) stringResource(R.string.finance_fastag) else stringResource(R.string.finance_fastag_vehicle, vehicle)
}

@Composable
private fun AccountCard(i: Instrument, shown: Boolean, onOpen: (String) -> Unit) {
    val bg = LocalSmsDesign.current.bankColor(i.bank)
    val fg = contentOn(bg)
    SmsCard(
        onClick = { onOpen(i.key) },
        containerColor = bg,
        contentColor = fg,
        modifier = Modifier.width(200.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(i.bank, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(last4Text(i), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            AmountText(amountText(shown, i.balance), LocalSmsDesign.current.amountStyle(MaterialTheme.typography.titleLarge))
        }
    }
}

@Composable
private fun CreditCardRow(i: Instrument, reminders: List<com.octinix.sms.core.reminder.Reminder>, shown: Boolean, onOpen: (String) -> Unit) {
    val st = i.statement
    val due = cardDue(i, reminders, LocalDate.now())
    SmsCard(
        onClick = { onOpen(i.key) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(i.bank, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(last4Text(i), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DueChip(due)
            }
            if (st?.totalDue != null) {
                AmountText(amountText(shown, st.totalDue), LocalSmsDesign.current.amountStyle(MaterialTheme.typography.titleLarge))
            }
            if (st?.creditLimit != null) {
                Text(
                    stringResource(R.string.finance_of_limit, amountText(shown, st.creditLimit)),
                    style = LocalSmsDesign.current.tnumStyle(MaterialTheme.typography.bodySmall),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (shown) {
                    limitUsage(st.creditLimit, st.availableLimit)?.let {
                        LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
internal fun DueChip(due: Due) {
    val (text, color) = when (due) {
        Due.NoDues -> stringResource(R.string.finance_no_dues) to LocalSmsDesign.current.credit(com.octinix.sms.ui.theme.LocalSmsDark.current)
        Due.Overdue -> stringResource(R.string.finance_overdue) to MaterialTheme.colorScheme.error
        Due.Today -> stringResource(R.string.finance_due_today) to MaterialTheme.colorScheme.error
        is Due.InDays -> (if (due.days == 1) stringResource(R.string.finance_due_in_one_day) else stringResource(R.string.finance_due_in_days, due.days)) to MaterialTheme.colorScheme.error
    }
    Text(text, color = color, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun Tile(i: Instrument, shown: Boolean, onOpen: (String) -> Unit, modifier: Modifier) {
    val bg = LocalSmsDesign.current.bankColor(i.bank)
    SmsCard(
        onClick = { onOpen(i.key) },
        containerColor = bg,
        contentColor = contentOn(bg),
        modifier = modifier,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(i.bank, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (i.type == InstrumentType.WALLET) stringResource(R.string.finance_wallet) else last4Text(i),
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(6.dp))
            AmountText(amountText(shown, i.balance), LocalSmsDesign.current.amountStyle(MaterialTheme.typography.titleMedium))
        }
    }
}
