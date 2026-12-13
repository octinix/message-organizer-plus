package com.octinix.sms.data

import com.octinix.sms.core.text.TRAI_SHORT_CODE
import com.octinix.sms.core.text.TraiComplaint
import com.octinix.sms.data.db.MessageDao
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.telephony.Sim
import java.time.ZoneId

data class SpamReport(val text: String, val subId: Int, val simLabel: String?, val senderKey: String)

/** Turns a stored message into a TRAI complaint and sends it to 1909 from the SIM that received it. */
class SpamReporter(
    private val dao: MessageDao,
    private val sims: () -> List<Sim>,
    private val defaultSubId: () -> Int,
    private val send: suspend (address: String, text: String, subId: Int) -> Unit,
    private val block: suspend (senderKey: String) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    suspend fun forMessage(uid: String): SpamReport? = dao.byUid(uid)?.let(::build)

    suspend fun forSender(senderKey: String): SpamReport? =
        dao.bySender(senderKey).filter { it.box == 1 }.maxByOrNull { it.date }?.let(::build)

    suspend fun send(report: SpamReport, alsoBlock: Boolean) {
        send(TRAI_SHORT_CODE, report.text, report.subId)
        if (alsoBlock) block(report.senderKey)
    }

    private fun build(m: MessageEntity): SpamReport? {
        if (!TraiComplaint.reportable(m.box, m.date, clock())) return null
        val active = sims()
        val subId = if (active.any { it.subId == m.subId }) m.subId else defaultSubId()
        val label = active.firstOrNull { it.subId == subId }?.label
        return SpamReport(TraiComplaint.text(m.body, m.address, m.date, zone), subId, label, m.senderKey)
    }
}
