package com.octinix.sms

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import com.octinix.sms.data.userstate.UserStateSync
import android.content.Context
import android.telephony.ServiceState
import android.telephony.TelephonyManager
import android.util.Log
import com.octinix.sms.data.ScheduledRepository
import com.octinix.sms.data.SpamReporter
import com.octinix.sms.notify.ScheduledNotifier
import com.octinix.sms.notify.ScheduledScheduler
import com.octinix.sms.telephony.SimRepository
import com.octinix.sms.telephony.SmsSender
import com.octinix.sms.notify.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.contacts.ProviderContactsRepository
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.FinanceRepository
import com.octinix.sms.data.reminder.ReminderRepository
import com.octinix.sms.data.MessageActions
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.data.backup.BackupEngine
import com.octinix.sms.data.backup.BackupRunner
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.provider.ProviderSource
import com.octinix.sms.data.provider.TelephonyProviderSource
import com.octinix.sms.data.sync.MessageIndexer
import com.octinix.sms.data.sync.SyncEngine
import com.octinix.sms.notify.BudgetAlerts
import com.octinix.sms.notify.Notifier
import com.octinix.sms.telephony.DefaultSmsRole
import com.octinix.sms.ui.finance.FinanceReveal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds app-wide singletons. Later tasks add theirs here. */
class AppGraph(
    val context: Context,
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    val db: AppDatabase by lazy { AppDatabase.create(context) }
    val settings: SettingsStore by lazy { SettingsStore(context) }
    val providerSource: ProviderSource by lazy { TelephonyProviderSource(context.contentResolver) }
    val indexer: MessageIndexer by lazy { MessageIndexer(db) }
    val syncEngine: SyncEngine by lazy { SyncEngine(providerSource, indexer, db) }
    val actions: MessageActions by lazy { MessageActions(context, db) }
    val directory: SenderDirectory by lazy { SenderDirectory.bundled() }
    val contacts: ContactsRepository by lazy { ProviderContactsRepository(context) }
    val displayNames: DisplayNames by lazy { DisplayNames(directory, db, contacts) }
    val financeRepository: FinanceRepository by lazy { FinanceRepository(db.messages(), directory, displayNames, money = db.money(), scope = scope) }
    val budgetAlerts: BudgetAlerts by lazy {
        BudgetAlerts(context, db.money(), { financeRepository.categorySpendNow(it) }, { settings.budgetAlerts.first() })
    }
    /** Leaving Budgets re-arms and checks alerts, in the app scope so a screen exit cannot cancel it. */
    fun financeViewModelFactory() = com.octinix.sms.ui.finance.FinanceViewModel.Factory(
        financeRepository, financeReveal, reminderRepository,
        // Re-arm and check once on leaving, with the final limits: clearing a field and retyping the same amount repeats nothing.
        afterBudgetsLeft = { java.time.YearMonth.now().let { budgetAlerts.rearm(it); budgetAlerts.check(it) } },
        appScope = scope,
    )
    val reminderRepository: ReminderRepository by lazy {
        ReminderRepository(db, directory, displayNames, scope = scope, onChanged = ::onRemindersChanged)
    }
    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(context, reminderRepository, settings) }
    /** Whether Finance amounts are shown; in memory only, hidden again when the activity stops. */
    val financeReveal: FinanceReveal by lazy { FinanceReveal() }
    val simRepository: SimRepository by lazy { SimRepository(context) }
    private val smsSender: SmsSender by lazy { SmsSender(context, db, indexer, providerSource) }
    private fun simPresent(subId: Int) = subId < 0 || simRepository.active().any { it.subId == subId }
    private fun inService(subId: Int): Boolean = try {
        val tm = context.getSystemService(TelephonyManager::class.java)
        val t = if (subId >= 0) tm.createForSubscriptionId(subId) else tm
        t.serviceState?.state?.let { it == ServiceState.STATE_IN_SERVICE } ?: true
    } catch (e: SecurityException) {
        true
    }
    val scheduledScheduler: ScheduledScheduler by lazy {
        ScheduledScheduler(
            context, db.scheduled(), { smsSender.send(it.address, it.body, it.subId) },
            ScheduledNotifier(context), ::simPresent, ::inService,
        )
    }
    val spamReporter: SpamReporter by lazy {
        SpamReporter(
            db.messages(), { simRepository.active() }, { simRepository.defaultSmsSubId() },
            { a, t, s -> smsSender.send(a, t, s) }, { key -> actions.block(key, true) },
        )
    }
    val scheduledRepository: ScheduledRepository by lazy {
        ScheduledRepository(
            db.scheduled(), scheduledScheduler,
            { m -> smsSender.send(m.address, m.body, if (simPresent(m.subId)) m.subId else simRepository.defaultSmsSubId()) },
            onChanged = ::requestExport,
        )
    }
    val userStateSync: UserStateSync by lazy { UserStateSync(context, db, settings, scheduled = scheduledRepository) }
    /** Nudges the debounced user-state export in SmsApp. */
    val exportRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    fun requestExport() {
        exportRequests.tryEmit(Unit)
    }

    /** Called after anything that can move a reminder alert; resets the alarm. */
    fun onRemindersChanged() {
        requestExport()
        scope.launch {
            try {
                reminderScheduler.reschedule()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AppGraph", "Reminder reschedule failed", e)
            }
        }
    }

    val notifier: Notifier by lazy { Notifier(context, db, displayNames, { settings.themeId.first() }, { settings.otpLockHidden.first() }, { settings.fastagLowBalance.first() }) { settings.notifyPromotions.first() } }
    val backup: BackupEngine by lazy {
        BackupEngine(context.contentResolver, db, settings, syncEngine, { DefaultSmsRole.isHeld(context) }, scheduled = scheduledRepository)
    }
    val backupRunner: BackupRunner by lazy { BackupRunner(context.contentResolver, backup, scope) }
}
