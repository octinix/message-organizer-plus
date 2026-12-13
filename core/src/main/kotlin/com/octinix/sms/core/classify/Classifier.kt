package com.octinix.sms.core.classify

import com.octinix.sms.core.sender.DltSuffix
import com.octinix.sms.core.sender.Sender
import com.octinix.sms.core.sender.SenderKind

enum class Tab { PERSONAL, TRANSACTIONS, PROMOTIONS }

data class Classification(val autoTab: Tab, val protected: Set<Protected>, val otp: String?)

object Classifier {
    fun classify(sender: Sender, body: String): Classification {
        val protected = ProtectedDetector.detect(body)
        val otp = OtpExtractor.extract(body)
        if (sender.kind == SenderKind.PERSON) return Classification(Tab.PERSONAL, protected, otp)

        val strongPromo = PromoDetector.isStrong(body)
        val start = when (sender.suffix) {
            DltSuffix.P -> Tab.PROMOTIONS
            DltSuffix.S, DltSuffix.T, DltSuffix.G -> Tab.TRANSACTIONS
            null -> if (strongPromo) Tab.PROMOTIONS else Tab.TRANSACTIONS
        }
        val tab = when {
            protected.isNotEmpty() && start == Tab.PROMOTIONS -> Tab.TRANSACTIONS
            protected.isEmpty() && strongPromo && sender.suffix != DltSuffix.P -> Tab.PROMOTIONS
            else -> start
        }
        return Classification(tab, protected, otp)
    }

    fun resolve(autoTab: Tab, protected: Set<Protected>, senderOverride: Tab?, manualTab: Tab?): Tab {
        val picked = manualTab ?: senderOverride ?: autoTab
        return if (picked == Tab.PROMOTIONS && protected.isNotEmpty()) Tab.TRANSACTIONS else picked
    }

    fun canMoveTo(protected: Set<Protected>, target: Tab): Boolean =
        !(target == Tab.PROMOTIONS && protected.isNotEmpty())
}
