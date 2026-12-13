package com.octinix.sms.core.finance

import java.math.BigDecimal

object BudgetCheck {
    /** The highest alert level [spent] has reached against [limit]: 100, 80, or null below 80 percent. */
    fun crossed(spent: BigDecimal, limit: BigDecimal): Int? {
        if (limit.signum() <= 0) return null
        val pct = spent.multiply(BigDecimal(100))
        return when {
            pct >= limit.multiply(BigDecimal(100)) -> 100
            pct >= limit.multiply(BigDecimal(80)) -> 80
            else -> null
        }
    }
}
