package com.octinix.sms.ui.finance

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.core.classify.Direction
import com.octinix.sms.core.finance.FinanceTransaction
import com.octinix.sms.core.finance.SpendCategory
import com.octinix.sms.core.finance.Instrument
import com.octinix.sms.core.finance.InstrumentType
import com.octinix.sms.data.TxOrigin
import com.octinix.sms.data.initials
import com.octinix.sms.data.reminder.billReminderKeyFor
import com.octinix.sms.ui.common.Avatar
import com.octinix.sms.ui.components.SmsTopBar
import com.octinix.sms.ui.components.AmountText
import com.octinix.sms.ui.components.amountStyle
import com.octinix.sms.ui.components.tnumStyle
import com.octinix.sms.ui.theme.LocalSmsDark
import com.octinix.sms.ui.theme.LocalSmsDesign
import java.math.BigDecimal
import java.time.Instant
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Today's date, refreshed at each midnight so Today/Yesterday labels never go stale. */
@Composable
private fun todayState(zone: ZoneId): State<LocalDate> = produceState(LocalDate.now(zone), zone) {
    while (true) {
        val now = ZonedDateTime.now(zone)
        delay(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(zone)).toMillis() + 1_000)
        value = LocalDate.now(zone)
    }
}

private enum class TxFilter { ALL, SPENT, RECEIVED, TODAY }

@Composable
fun FinanceDetailScreen(
    vm: FinanceViewModel,
    key: String,
    todayOnly: Boolean = false,
    onBack: () -> Unit,
    onOpenTransaction: (senderKey: String, uid: String) -> Unit,
) {
    val data by vm.data.collectAsState()
    val shown by vm.reveal.shown.collectAsState()
    val instrument = data?.summary?.instruments?.firstOrNull { it.key == key }
    Column(Modifier.fillMaxSize()) {
        SmsTopBar(title = instrument?.bank.orEmpty(), onBack = onBack, actions = { RevealAction(vm.reveal) })
        if (data != null && instrument == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.finance_not_found), style = MaterialTheme.typography.bodyLarge)
            }
        } else if (instrument != null) {
            val reminders by vm.reminders.collectAsState()
            val billKey = billReminderKeyFor(instrument, reminders)
            val categories by vm.categories.collectAsState()
            Detail(instrument, billKey, { billKey?.let(vm::markPaid) }, data?.origins.orEmpty(), categories, vm::setCategory, shown, todayOnly, onOpenTransaction)
        } else {
            FinanceLoading()
        }
    }
}

@Composable
private fun Detail(
    i: Instrument,
    billKey: String?,
    onMarkPaid: () -> Unit,
    origins: Map<Long, TxOrigin>,
    categories: Map<Long, SpendCategory>,
    onSetCategory: (String, SpendCategory) -> Unit,
    shown: Boolean,
    todayOnly: Boolean,
    onOpen: (String, String) -> Unit,
) {
    var picking by remember { mutableStateOf<FinanceTransaction?>(null) }
    var filter by rememberSaveable { mutableStateOf(if (todayOnly) TxFilter.TODAY else TxFilter.ALL) }
    val zone = remember { ZoneId.systemDefault() }
    val today by todayState(zone)
    val visible = remember(i, filter, today) {
        i.transactions.filter {
            when (filter) {
                TxFilter.ALL -> true
                TxFilter.SPENT -> it.direction == Direction.DEBIT
                TxFilter.RECEIVED -> it.direction == Direction.CREDIT
                TxFilter.TODAY -> Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate() == today
            }
        }
    }
    val byDay = remember(visible) { visible.groupBy { Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate() } }
    picking?.let { tx ->
        val current = categories[tx.uid]
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { Text(stringResource(R.string.finance_category_for, tx.counterparty.orEmpty())) },
            text = {
                Column {
                    Text(stringResource(R.string.finance_category_applies), style = MaterialTheme.typography.bodySmall)
                    SpendCategory.entries.forEach { c ->
                        Text(
                            stringResource(c.labelRes()),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (c == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { tx.counterparty?.let { onSetCategory(it, c) }; picking = null }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Header(i, billKey != null, onMarkPaid, shown) }
        item { WeekChart(i.transactions, today, zone, shown) }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (i.type == InstrumentType.FASTAG) {
                    FilterChip(filter == TxFilter.TODAY, { filter = TxFilter.TODAY }, label = { Text(stringResource(R.string.finance_filter_today)) })
                }
                FilterChip(filter == TxFilter.ALL, { filter = TxFilter.ALL }, label = { Text(stringResource(R.string.finance_filter_all)) })
                FilterChip(filter == TxFilter.SPENT, { filter = TxFilter.SPENT }, label = { Text(stringResource(R.string.finance_filter_spent)) })
                FilterChip(filter == TxFilter.RECEIVED, { filter = TxFilter.RECEIVED }, label = { Text(stringResource(R.string.finance_filter_received)) })
            }
        }
        if (visible.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.finance_no_transactions),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        byDay.forEach { (day, list) ->
            item(key = "day:$day") { DayHeader(day, today, list, shown) }
            items(list.size, key = { idx -> "tx:${list[idx].uid}" }) { idx ->
                val t = list[idx]
                val category = categories[t.uid]?.takeIf { t.counterparty != null && t.direction == Direction.DEBIT }
                TxRow(t, zone, shown, category, onPickCategory = { picking = t }, onClick = origins[t.uid]?.let { o -> { onOpen(o.senderKey, o.uid) } })
            }
        }
    }
}

@Composable
private fun Header(i: Instrument, canMarkPaid: Boolean, onMarkPaid: () -> Unit, shown: Boolean) {
    val bg = LocalSmsDesign.current.bankColor(i.bank)
    val fg = contentOn(bg)
    val st = i.statement
    val context = LocalContext.current
    val dateFmt = stringResource(R.string.finance_date_format)
    val asOf = (if (i.type == InstrumentType.CREDIT_CARD) i.statementDate else i.balanceDate) ?: i.balanceDate
    Column(
        Modifier.fillMaxWidth().background(bg).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val sub = if (i.type == InstrumentType.FASTAG) "${i.bank} · ${fastagLabel(i)}"
        else i.last4?.let { stringResource(R.string.finance_bank_last4, i.bank, it) } ?: i.bank
        Text(sub, style = MaterialTheme.typography.titleMedium, color = fg)
        if (i.type == InstrumentType.CREDIT_CARD && st != null) {
            Text(stringResource(R.string.finance_amount_due), style = MaterialTheme.typography.labelLarge, color = fg)
            AmountText(amountText(shown, st.totalDue), LocalSmsDesign.current.amountStyle(MaterialTheme.typography.headlineMedium), color = fg)
            st.minDue?.let { Text("${stringResource(R.string.finance_min_due)}: ${amountText(shown, it)}", style = LocalSmsDesign.current.tnumStyle(LocalTextStyle.current), color = fg) }
            st.dueDate?.let {
                Text("${stringResource(R.string.finance_due_date)}: ${it.format(java.time.format.DateTimeFormatter.ofPattern(dateFmt))}", color = fg)
            }
            if (canMarkPaid) {
                TextButton(onClick = onMarkPaid) { Text(stringResource(R.string.finance_mark_paid), color = fg) }
            }
            st.availableLimit?.let { Text("${stringResource(R.string.finance_available_limit)}: ${amountText(shown, it)}", style = LocalSmsDesign.current.tnumStyle(LocalTextStyle.current), color = fg) }
            st.payLink?.let { link ->
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) {
                    val host = remember(link) { runCatching { Uri.parse(link).host }.getOrNull().orEmpty() }
                    Text(stringResource(R.string.finance_pay_at, host), color = fg)
                }
            }
        } else {
            Text(stringResource(R.string.finance_balance), style = MaterialTheme.typography.labelLarge, color = fg)
            AmountText(amountText(shown, i.balance), LocalSmsDesign.current.amountStyle(MaterialTheme.typography.headlineMedium), color = fg)
        }
        if (asOf != null) {
            Text(stringResource(R.string.finance_as_of, formatMillis(asOf, dateFmt)), style = MaterialTheme.typography.bodySmall, color = fg)
        }
    }
}

@Composable
private fun WeekChart(txs: List<FinanceTransaction>, today: LocalDate, zone: ZoneId, shown: Boolean) {
    val days = remember(txs, today) { (6 downTo 0).map { today.minusDays(it.toLong()) } }
    val spent = remember(txs, today) {
        days.map { d ->
            txs.filter { it.direction == Direction.DEBIT && Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate() == d }
                .fold(BigDecimal.ZERO) { a, t -> a + t.amount }
        }
    }
    val max = spent.maxOrNull()?.takeIf { it.signum() > 0 }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.finance_last_7_days), style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            spent.forEach { v ->
                val fraction = if (!shown) 0.5f else if (max == null) 0.04f else (v.toFloat() / max.toFloat()).coerceAtLeast(0.04f)
                Box(
                    Modifier.width(24.dp).height((96 * fraction).dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEach { d ->
                Text(
                    d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.width(24.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun DayHeader(day: LocalDate, today: LocalDate, list: List<FinanceTransaction>, shown: Boolean) {
    val label = when (day) {
        today -> stringResource(R.string.date_today)
        today.minusDays(1) -> stringResource(R.string.date_yesterday)
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern(stringResource(R.string.finance_day_format)))
    }
    val net = list.fold(BigDecimal.ZERO) { a, t -> if (t.direction == Direction.CREDIT) a + t.amount else a - t.amount }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text(amountText(shown, net), style = LocalSmsDesign.current.amountStyle(MaterialTheme.typography.labelLarge), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TxRow(t: FinanceTransaction, zone: ZoneId, shown: Boolean, category: SpendCategory?, onPickCategory: () -> Unit, onClick: (() -> Unit)?) {
    val design = LocalSmsDesign.current
    val name = t.counterparty ?: stringResource(R.string.finance_bank_transfer)
    val credit = t.direction == Direction.CREDIT
    val pass = t.counterparty == "Annual Pass" && t.amount.signum() == 0
    val amount = if (pass) stringResource(R.string.finance_annual_pass) else amountText(shown, t.amount)
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = design.density.rowHorizontal, vertical = design.density.rowVertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(key = name, initials = initials(name), size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                formatMillis(t.date, stringResource(R.string.finance_time_format), zone),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (category != null) {
                Text(
                    stringResource(category.labelRes()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onPickCategory).padding(top = 2.dp, bottom = 2.dp),
                )
            }
        }
        Text(
            when {
                pass || !shown -> amount
                credit -> stringResource(R.string.finance_signed_credit, amount)
                else -> stringResource(R.string.finance_signed_debit, amount)
            },
            style = design.amountStyle(MaterialTheme.typography.bodyLarge),
            color = if (credit) design.credit(LocalSmsDark.current) else MaterialTheme.colorScheme.onSurface,
        )
    }
}
