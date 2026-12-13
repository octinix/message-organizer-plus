package com.octinix.sms.data.userstate

import android.content.Context
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.data.ScheduledRepository
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.Budget
import com.octinix.sms.data.db.BudgetAlert
import com.octinix.sms.data.db.CategoryOverride
import com.octinix.sms.data.db.ManualReminder
import com.octinix.sms.data.db.MessageFlags
import com.octinix.sms.data.db.ReminderState
import com.octinix.sms.data.db.ScheduledMessage
import com.octinix.sms.data.db.SenderPrefs
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Keeps `files/userstate/state.json` in step with the user's choices, so Android's automatic backup
 * can carry them to a new phone, and applies a file written by another install.
 */
class UserStateSync(
    context: Context,
    private val db: AppDatabase,
    private val settings: SettingsStore,
    /** Where scheduled messages from another install go; when null they are not applied. */
    private val scheduled: ScheduledRepository? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val file = File(context.filesDir, "userstate/state.json")
    private val lock = Mutex()

    suspend fun export() = lock.withLock { exportLocked(readFile()?.pendingOnly().orEmpty()) }

    /** Applies a file from another install. Returns true if it did. */
    suspend fun importIfForeign(): Boolean = lock.withLock {
        val saved = readFile() ?: return false
        if (saved.installId == settings.installId()) return false
        settings.importSyncable(saved.settings)
        saved.quickReplies?.let { settings.setQuickReplies(it) }
        saved.senderPrefs.forEach {
            db.userState().upsertPrefs(SenderPrefs(it.senderKey, it.customName, it.overrideTab.toTab(), it.blocked))
        }
        saved.reminderStates.forEach {
            db.reminders().upsertState(ReminderState(it.key, it.state, it.snoozeUntil, it.updatedAt))
        }
        val money = db.money()
        val haveOverrides = money.overridesOnce().associateBy { it.counterparty }
        saved.categoryOverrides.forEach {
            if ((haveOverrides[it.counterparty]?.updatedAt ?: Long.MIN_VALUE) < it.updatedAt) {
                money.upsertOverride(CategoryOverride(it.counterparty, it.category, it.updatedAt))
            }
        }
        val haveBudgets = money.budgetsOnce().associateBy { it.category }
        saved.budgets.forEach {
            if ((haveBudgets[it.category]?.updatedAt ?: Long.MIN_VALUE) < it.updatedAt) {
                money.upsertBudget(Budget(it.category, it.monthlyLimit, it.updatedAt))
            }
        }
        saved.budgetAlerts.forEach { money.markAlert(BudgetAlert(it.category, it.month, it.level)) }
        val have = db.reminders().manualOnce().mapTo(HashSet()) { it.title to it.dueAt }
        saved.manualReminders.forEach {
            if (have.add(it.title to it.dueAt)) {
                db.reminders().insertManual(
                    ManualReminder(
                        title = it.title, dueAt = it.dueAt, note = it.note, doneAt = it.doneAt,
                        snoozeUntil = it.snoozeUntil, createdAt = it.createdAt,
                    ),
                )
            }
        }
        scheduled?.importRows(
            saved.scheduled.map { ScheduledMessage(0, it.address, it.body, it.subId, it.sendAt, it.createdAt, it.state) },
        )
        val now = clock()
        val pending = saved.flags.mapNotNull { f ->
            if (applyFlag(f)) null else f.copy(pendingSince = f.pendingSince ?: now)
        }
        exportLocked(pending)
        true
    }

    /** Applies pending flags whose message has arrived and drops those older than 30 days. */
    suspend fun retryPending() = lock.withLock {
        val saved = readFile() ?: return
        val pending = saved.pendingOnly()
        if (pending.isEmpty()) return
        val now = clock()
        val keep = pending.filter { f ->
            val since = f.pendingSince ?: now
            when {
                applyFlag(f) -> false
                now - since > EXPIRY_MS -> false
                else -> true
            }
        }
        exportLocked(keep)
    }

    private fun readFile(): UserStateFile? = UserStateFile.read(file)

    private fun UserStateFile.pendingOnly(): List<FlagEntry> = flags.filter { it.pendingSince != null }

    private suspend fun exportLocked(pending: List<FlagEntry>) {
        val flags = db.userState().nonDefaultFlags()
        val messages = db.messages().byUids(flags.map { it.uid }).associateBy { it.uid }
        val live = flags.mapNotNull { f ->
            val m = messages[f.uid] ?: return@mapNotNull null
            FlagEntry(MessageFingerprint.of(m.address, m.date, m.body), f.starred, f.manualTab?.name, null)
        }
        val liveFps = live.mapTo(HashSet()) { it.fp }
        val state = UserStateFile(
            installId = settings.installId(),
            writtenAt = clock(),
            settings = settings.exportSyncable(),
            senderPrefs = db.userState().allPrefsOnce().map { PrefEntry(it.senderKey, it.customName, it.overrideTab?.name, it.blocked) },
            flags = live + pending.filter { it.fp !in liveFps },
            reminderStates = db.reminders().statesOnce().map { StateEntry(it.key, it.state, it.snoozeUntil, it.updatedAt) },
            manualReminders = db.reminders().manualOnce().map {
                ManualEntry(it.title, it.dueAt, it.note, it.doneAt, it.snoozeUntil, it.createdAt)
            },
            categoryOverrides = db.money().overridesOnce().map { OverrideEntry(it.counterparty, it.category, it.updatedAt) },
            budgets = db.money().budgetsOnce().map { BudgetEntry(it.category, it.monthlyLimit, it.updatedAt) },
            budgetAlerts = db.money().alertsOnce().map { AlertEntry(it.category, it.month, it.level) },
            quickReplies = settings.quickRepliesIfSet(),
            scheduled = db.scheduled().allOnce().map { ScheduledEntry(it.address, it.body, it.subId, it.sendAt, it.createdAt, it.state) },
        )
        UserStateFile.write(file, state)
    }

    /** Applies a flag if its message is in the table; false when it is not there yet. */
    private suspend fun applyFlag(f: FlagEntry): Boolean {
        val (address, date) = MessageFingerprint.parts(f.fp) ?: return true // malformed: drop it
        val uid = db.messages().byAddressDate(address, date)
            .firstOrNull { MessageFingerprint.of(address, date, it.body) == f.fp }?.uid ?: return false
        val old = db.userState().flags(uid) ?: MessageFlags(uid)
        db.userState().upsertFlags(old.copy(starred = old.starred || f.starred, manualTab = f.manualTab.toTab() ?: old.manualTab))
        return true
    }

    private fun String?.toTab(): Tab? = this?.let { n -> Tab.entries.firstOrNull { it.name == n } }

    private companion object {
        const val EXPIRY_MS = 30L * 24 * 60 * 60 * 1000
    }
}
