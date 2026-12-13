package com.octinix.sms.ui.finance

import androidx.annotation.StringRes
import com.octinix.sms.R
import com.octinix.sms.core.finance.SpendCategory

@StringRes
fun SpendCategory.labelRes(): Int = when (this) {
    SpendCategory.FOOD -> R.string.category_food
    SpendCategory.GROCERIES -> R.string.category_groceries
    SpendCategory.SHOPPING -> R.string.category_shopping
    SpendCategory.TRAVEL -> R.string.category_travel
    SpendCategory.FUEL -> R.string.category_fuel
    SpendCategory.BILLS -> R.string.category_bills
    SpendCategory.ENTERTAINMENT -> R.string.category_entertainment
    SpendCategory.HEALTH -> R.string.category_health
    SpendCategory.TRANSFERS -> R.string.category_transfers
    SpendCategory.CASH -> R.string.category_cash
    SpendCategory.OTHER -> R.string.category_other
}
