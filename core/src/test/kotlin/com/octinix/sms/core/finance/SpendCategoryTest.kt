package com.octinix.sms.core.finance

import kotlin.test.Test
import kotlin.test.assertEquals

class SpendCategoryTest {
    private fun g(cp: String?, body: String = "Rs 100 debited") = Categorizer.guess(cp, body)

    @Test fun foodMerchants() {
        assertEquals(SpendCategory.FOOD, g("ZOMATO"))
        assertEquals(SpendCategory.FOOD, g("SWIGGY"))
    }

    @Test fun groceriesShoppingAndMore() {
        assertEquals(SpendCategory.GROCERIES, g("BLINKIT"))
        assertEquals(SpendCategory.GROCERIES, g("BIGBASKET"))
        assertEquals(SpendCategory.SHOPPING, g("AMAZON"))
        assertEquals(SpendCategory.SHOPPING, g("FLIPKART INTERNET"))
        assertEquals(SpendCategory.TRAVEL, g("IRCTC"))
        assertEquals(SpendCategory.BILLS, g("AIRTEL"))
        assertEquals(SpendCategory.ENTERTAINMENT, g("NETFLIX"))
        assertEquals(SpendCategory.HEALTH, g("APOLLO PHARMACY"))
    }

    @Test fun bodyHints() {
        assertEquals(SpendCategory.TRAVEL, g("Plaza 7", "FASTag toll Rs 80 debited"))
        assertEquals(SpendCategory.FUEL, g("IOCL PUMP", "IOCL petrol Rs 500"))
        assertEquals(SpendCategory.FUEL, g(null, "Paid at HP petrol pump"))
        assertEquals(SpendCategory.CASH, g(null, "ATM withdrawal of Rs 2000"))
    }

    @Test fun vpaAndUnknown() {
        assertEquals(SpendCategory.TRANSFERS, g("ravi.k@okbank"))
        assertEquals(SpendCategory.OTHER, g("CORNER SHOP"))
        assertEquals(SpendCategory.OTHER, g(null))
    }

    @Test fun normaliseCollapsesCaseAndSpaces() {
        assertEquals(Categorizer.normalise("ZOMATO LTD"), Categorizer.normalise("Zomato  Ltd "))
    }

    @Test fun resolveHonoursOverride() {
        val ov = mapOf(Categorizer.normalise("Zomato  Ltd") to SpendCategory.SHOPPING)
        assertEquals(SpendCategory.SHOPPING, Categorizer.resolve("ZOMATO LTD", "x", ov))
        assertEquals(SpendCategory.FOOD, Categorizer.resolve("ZOMATO LTD", "x", emptyMap()))
    }

    @Test fun normaliseDropsTrailingCompanyWords() {
        assertEquals("ZOMATO", Categorizer.normalise("ZOMATO PVT LTD"))
        assertEquals("ZOMATO", Categorizer.normalise("Zomato Ltd."))
        assertEquals("ZOMATO", Categorizer.normalise("Zomato Private Limited"))
        assertEquals("AIR INDIA", Categorizer.normalise("Air India Ltd"))
        assertEquals("BIG BASKET", Categorizer.normalise("Big Basket Co. Inc"))
    }

    @Test fun normaliseNeverEmptiesAName() {
        assertEquals("PVT LTD", Categorizer.normalise("Pvt Ltd"))
        assertEquals("LTD", Categorizer.normalise("ltd."))
    }

    @Test fun normaliseKeepsCompanyWordsInTheMiddle() {
        assertEquals("INDIA GATE FOODS", Categorizer.normalise("India Gate Foods"))
    }
}
