package com.octinix.sms.core.finance

enum class SpendCategory { FOOD, GROCERIES, SHOPPING, TRAVEL, FUEL, BILLS, ENTERTAINMENT, HEALTH, TRANSFERS, CASH, OTHER }

object Categorizer {
    private val table: List<Pair<SpendCategory, Regex>> = listOf(
        SpendCategory.GROCERIES to rx("BLINKIT|BIGBASKET|BIG BASKET|ZEPTO|DMART|GROFERS|JIOMART|GROCER"),
        SpendCategory.FOOD to rx("ZOMATO|SWIGGY|DOMINO|PIZZA|MCDONALD|KFC|STARBUCKS|BURGER|RESTAURANT|CAFE|BAKERY"),
        SpendCategory.SHOPPING to rx("AMAZON|FLIPKART|MYNTRA|AJIO|MEESHO|NYKAA"),
        SpendCategory.TRAVEL to rx("IRCTC|UBER|OLA|RAPIDO|REDBUS|MAKEMYTRIP|IXIGO|FASTAG|TOLL|AIRLINES|INDIGO|RAILWAY"),
        SpendCategory.FUEL to rx("PETROL|FUEL|DIESEL|IOCL|BPCL|HPCL|INDIANOIL|SHELL"),
        SpendCategory.BILLS to rx("AIRTEL|JIO|VODAFONE|VI PREPAID|BSNL|ELECTRICITY|POWER|BESCOM|TATA POWER|RECHARGE|BROADBAND|INSURANCE|LIC"),
        SpendCategory.ENTERTAINMENT to rx("NETFLIX|SPOTIFY|HOTSTAR|PRIME VIDEO|BOOKMYSHOW|YOUTUBE|PVR|INOX"),
        SpendCategory.HEALTH to rx("PHARMACY|APOLLO|HOSPITAL|CLINIC|MEDPLUS|PHARMEASY|1MG|DIAGNOSTIC"),
        SpendCategory.CASH to rx("ATM|CASH WITHDRAWAL"),
    )
    private val bodyTable: List<Pair<SpendCategory, Regex>> = listOf(
        SpendCategory.TRAVEL to rx("FASTAG"),
        SpendCategory.CASH to rx("ATM|CASH WITHDRAWAL"),
        SpendCategory.FUEL to rx("PETROL|FUEL|DIESEL"),
    )

    private fun rx(words: String) = Regex("\\b(?:$words)\\b")

    private val companyWords = setOf("LTD", "LIMITED", "PVT", "PRIVATE", "IN", "CO", "INC", "LLP")

    /** Upper case, single spaces, and trailing company words (LTD, PVT...) dropped; INDIA stays, it is part of names like AIR INDIA; never returns an emptied name. */
    fun normalise(counterparty: String): String {
        val spaced = counterparty.trim().uppercase().replace(Regex("\\s+"), " ")
        val words = spaced.split(' ').toMutableList()
        while (words.size > 1 && words.last().trim('.') in companyWords) words.removeAt(words.size - 1)
        val kept = words.joinToString(" ").trimEnd('.').trim()
        return if (kept.isEmpty() || kept in companyWords) spaced.trimEnd('.').ifEmpty { spaced } else kept
    }

    fun guess(counterparty: String?, body: String): SpendCategory {
        val cp = counterparty?.let { normalise(it) }.orEmpty()
        if (cp.isNotEmpty()) {
            table.firstOrNull { it.second.containsMatchIn(cp) }?.let { return it.first }
        }
        val b = normalise(body)
        bodyTable.firstOrNull { it.second.containsMatchIn(b) }?.let { return it.first }
        if (cp.contains('@')) return SpendCategory.TRANSFERS
        return SpendCategory.OTHER
    }

    fun resolve(counterparty: String?, body: String, overrides: Map<String, SpendCategory>): SpendCategory {
        val key = counterparty?.takeIf { it.isNotBlank() }?.let { normalise(it) }
        return key?.let { overrides[it] } ?: guess(counterparty, body)
    }
}
