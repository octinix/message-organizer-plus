package com.octinix.sms.core.finance

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BudgetCheckTest {
    private val limit = BigDecimal("1000")

    @Test fun belowEightyPercentIsNull() = assertNull(BudgetCheck.crossed(BigDecimal("790"), limit))
    @Test fun eightyPercentIsEighty() = assertEquals(80, BudgetCheck.crossed(BigDecimal("800"), limit))
    @Test fun justUnderLimitIsEighty() = assertEquals(80, BudgetCheck.crossed(BigDecimal("999.99"), limit))
    @Test fun atLimitIsHundred() = assertEquals(100, BudgetCheck.crossed(BigDecimal("1000"), limit))
    @Test fun overLimitIsHundred() = assertEquals(100, BudgetCheck.crossed(BigDecimal("1300"), limit))
    @Test fun zeroLimitIsNull() = assertNull(BudgetCheck.crossed(BigDecimal("50"), BigDecimal.ZERO))
}
