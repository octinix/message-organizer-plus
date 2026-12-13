package com.octinix.sms.data.reminder

import com.octinix.sms.core.finance.FinanceInput
import com.octinix.sms.core.reminder.Reminder
import com.octinix.sms.core.reminder.ReminderBuilder
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.TxOrigin
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.ManualReminder
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.ReminderState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * Builds the reminder list from inbox business messages of the last 400 days, then lays the user's state and manual
 * reminders over it. Shared on [scope] like FinanceRepository. Every write calls [onChanged].
 */
class ReminderRepository(
    private val db: AppDatabase,
    private val directory: SenderDirectory,
    private val names: DisplayNames,
    scope: CoroutineScope? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val onChanged: () -> Unit = {},
) {
    private class Inputs(val inputs: List<FinanceInput>, val origins: Map<Long, TxOrigin>)

    private val shared: SharedFlow<RemindersData>? = scope?.let {
        build().shareIn(it, SharingStarted.WhileSubscribed(stopTimeoutMillis = KEEP_BUILDING_MS), replay = 1)
    }

    fun observe(): Flow<RemindersData> = shared ?: build()

    private fun since(): Long = clock() - WINDOW_MS

    private suspend fun toInputs(kept: List<MessageEntity>): Inputs {
        val origins = HashMap<Long, TxOrigin>()
        val resolved = HashMap<String, String>()
        val inputs = kept.mapIndexed { i, m ->
            val id = i.toLong()
            origins[id] = TxOrigin(m.senderKey, m.uid)
            val name = resolved.getOrPut(m.senderKey) { names.resolve(m.senderKey, m.senderKind) }
            FinanceInput(id, m.senderKey, name, m.date, m.body)
        }
        return Inputs(inputs, origins)
    }

    private fun build(): Flow<RemindersData> {
        val messages = db.messages().reminderCandidates(SenderKind.BUSINESS, since())
            .map { toInputs(it) }
            .distinctUntilChanged { a, b -> a.inputs == b.inputs }
        val dao = db.reminders()
        return combine(messages, dao.states(), dao.manual()) { m, states, manual ->
            val now = clock()
            val built = ReminderBuilder.build(m.inputs, directory, now, zone)
            ReminderOverlay.apply(built, states, manual, m.origins, now, zone)
        }.flowOn(Dispatchers.IO)
    }

    /** The built reminders without the user's state, for scheduling alarms. */
    suspend fun builtOnce(): List<Reminder> = withContext(Dispatchers.IO) {
        val m = toInputs(db.messages().reminderCandidatesOnce(SenderKind.BUSINESS, since()))
        ReminderBuilder.build(m.inputs, directory, clock(), zone)
    }

    /**
     * The overlaid lists, computed once. [now] defaults to the clock; the alarm code passes the last fired
     * time so the builder still returns the alerts that have passed since.
     */
    suspend fun dataOnce(now: Long = clock()): RemindersData = withContext(Dispatchers.IO) {
        val m = toInputs(db.messages().reminderCandidatesOnce(SenderKind.BUSINESS, now - WINDOW_MS))
        val built = ReminderBuilder.build(m.inputs, directory, now, zone)
        val dao = db.reminders()
        ReminderOverlay.apply(built, dao.statesOnce(), dao.manualOnce(), m.origins, now, zone)
    }

    private suspend fun setState(key: String, state: String, snoozeUntil: Long? = null) {
        db.reminders().upsertState(ReminderState(key, state, snoozeUntil, clock()))
        onChanged()
    }

    suspend fun markPaid(key: String) = setState(key, ReminderOverlay.PAID)

    suspend fun dismiss(key: String) = setState(key, ReminderOverlay.DISMISSED)

    suspend fun snooze(key: String, untilMs: Long) = setState(key, ReminderOverlay.ACTIVE, untilMs)

    /** Forgets what the user did with [key], so it shows as built. */
    suspend fun restore(key: String) {
        db.reminders().deleteState(key)
        onChanged()
    }

    suspend fun snoozeManual(id: Long, untilMs: Long) {
        val dao = db.reminders()
        dao.manualOnce().firstOrNull { it.id == id }?.let { dao.updateManual(it.copy(snoozeUntil = untilMs)) }
        onChanged()
    }

    suspend fun addManual(title: String, dueAt: Long, note: String?): Long {
        val id = db.reminders().insertManual(
            ManualReminder(title = title, dueAt = dueAt, note = note, doneAt = null, snoozeUntil = null, createdAt = clock()),
        )
        onChanged()
        return id
    }

    suspend fun markManualDone(id: Long) {
        val dao = db.reminders()
        dao.manualOnce().firstOrNull { it.id == id }?.let { dao.updateManual(it.copy(doneAt = clock())) }
        onChanged()
    }

    suspend fun deleteManual(id: Long) {
        db.reminders().deleteManual(id)
        onChanged()
    }

    private companion object {
        const val WINDOW_MS = 400L * 24 * 60 * 60 * 1000
        const val KEEP_BUILDING_MS = 5 * 60_000L
    }
}
