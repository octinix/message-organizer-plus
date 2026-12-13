package com.octinix.sms.data

import com.octinix.sms.data.db.ScheduledDao
import com.octinix.sms.data.db.ScheduledMessage
import com.octinix.sms.notify.ScheduledScheduler
import kotlinx.coroutines.flow.Flow

/** The scheduled messages the user made. Every change re-arms the alarm. */
class ScheduledRepository(
    private val dao: ScheduledDao,
    private val scheduler: ScheduledScheduler,
    /** Sends one row right now, ignoring the missed window. Does not touch the table. */
    private val sendNow: suspend (ScheduledMessage) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Called after any change, for example to nudge the backup export. */
    private val onChanged: () -> Unit = {},
) {
    fun forAddress(address: String): Flow<List<ScheduledMessage>> = dao.forAddress(address)

    fun all(): Flow<List<ScheduledMessage>> = dao.all()

    /** Stores a waiting message and returns its id. [sendAt] must be in the future. */
    suspend fun schedule(address: String, body: String, subId: Int, sendAt: Long): Long {
        val now = clock()
        require(sendAt > now) { "Scheduled time is in the past" }
        val id = dao.insert(ScheduledMessage(address = address, body = body, subId = subId, sendAt = sendAt, createdAt = now, state = STATE_WAITING))
        changed()
        return id
    }

    /** Changes text and time, and makes the row WAITING again. [sendAt] must be in the future. */
    suspend fun edit(id: Long, body: String, sendAt: Long) {
        require(sendAt > clock()) { "Scheduled time is in the past" }
        val row = dao.byId(id) ?: return
        dao.update(row.copy(body = body, sendAt = sendAt, state = STATE_WAITING))
        scheduler.clearNotice(id)
        changed()
    }

    suspend fun cancel(id: Long) {
        dao.delete(id)
        scheduler.clearNotice(id)
        changed()
    }

    /** Sends now, whatever the time or state, then removes the row. */
    suspend fun sendNow(id: Long) {
        val row = dao.byId(id) ?: return
        try {
            sendNow(row)
        } finally {
            dao.delete(id)
            scheduler.clearNotice(id)
            changed()
        }
    }

    /**
     * Adds rows from a backup. A WAITING row whose time has passed comes back MISSED (with the notice),
     * never sent. Rows already stored (same address, text and time) are skipped.
     */
    suspend fun importRows(rows: List<ScheduledMessage>) {
        val now = clock()
        val have = dao.allOnce().mapTo(HashSet()) { Triple(it.address, it.body, it.sendAt) }
        for (r in rows) {
            if (!have.add(Triple(r.address, r.body, r.sendAt))) continue
            val missed = r.state == STATE_MISSED || r.sendAt <= now
            val id = dao.insert(r.copy(id = 0, state = if (missed) STATE_MISSED else STATE_WAITING))
            if (missed && r.state == STATE_WAITING) dao.byId(id)?.let { scheduler.notifyMissed(it) }
        }
        changed()
    }

    private suspend fun changed() {
        scheduler.reschedule()
        onChanged()
    }

    companion object {
        const val STATE_WAITING = "WAITING"
        const val STATE_MISSED = "MISSED"
    }
}
