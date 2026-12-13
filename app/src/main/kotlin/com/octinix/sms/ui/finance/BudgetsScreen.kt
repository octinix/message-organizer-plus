package com.octinix.sms.ui.finance

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.core.finance.SpendCategory
import com.octinix.sms.ui.components.SmsTopBar

/** One amount field per category; every edit is saved, and an empty field clears that budget. */
@Composable
fun BudgetsScreen(vm: FinanceViewModel, onBack: () -> Unit) {
    val saved by vm.budgets.collectAsState()
    DisposableEffect(Unit) { onDispose { vm.budgetsLeft() } }
    Column(Modifier.fillMaxSize()) {
        SmsTopBar(title = stringResource(R.string.budgets_title), onBack = onBack)
        Text(
            stringResource(R.string.budgets_hint),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(SpendCategory.entries.toList(), key = { it.name }) { category ->
                var text by remember(category) { mutableStateOf(saved[category]?.toPlainString().orEmpty()) }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(category.labelRes()), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { v ->
                            val clean = v.filter { it.isDigit() || it == '.' }.take(10)
                            if (clean.count { it == '.' } <= 1) {
                                text = clean
                                // A lone "." is half typed: keep the saved budget until it parses or the field is empty.
                                val amount = clean.toBigDecimalOrNull()
                                if (amount != null || clean.isEmpty()) vm.setBudget(category, amount)
                            }
                        },
                        label = { Text(stringResource(R.string.budgets_limit_label)) },
                        prefix = { Text("₹") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.width(150.dp),
                    )
                }
            }
        }
    }
}
