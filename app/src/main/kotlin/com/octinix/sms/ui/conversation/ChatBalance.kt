package com.octinix.sms.ui.conversation

import com.octinix.sms.core.classify.TransactionParser
import java.math.BigDecimal

data class AccountBalance(val last4: String?, val balance: BigDecimal, val date: Long)

object ChatBalance {
    /** The newest balance reading per account in (date, body) pairs, newest first, at most two. */
    fun latest(messages: List<Pair<Long, String>>): List<AccountBalance> {
        val newest = LinkedHashMap<String?, AccountBalance>()
        for ((date, body) in messages.sortedByDescending { it.first }) {
            val r = TransactionParser.readBalance(body) ?: continue
            newest.putIfAbsent(r.account, AccountBalance(r.account, r.balance, date))
        }
        return newest.values.take(2)
    }
}
