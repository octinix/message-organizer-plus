package com.octinix.sms

import android.app.Application
import android.util.Log
import com.octinix.sms.data.sync.ProviderObserver
import com.octinix.sms.telephony.OutboxSweeper
import com.octinix.sms.work.AutoBackupWorker
import com.octinix.sms.work.OtpCleanupWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class SmsApp : Application() {
    lateinit var graph: AppGraph
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncing = AtomicBoolean(false)
    private val exportStarted = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this, scope)
        ProviderObserver(contentResolver, graph.syncEngine, scope).start()
        scope.launch {
            graph.settings.otpAutoDelete.distinctUntilChanged().collect {
                try {
                    OtpCleanupWorker.apply(this@SmsApp, it)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "OTP cleanup scheduling failed", e)
                }
            }
        }
        scope.launch {
            combine(graph.settings.autoBackupInterval, graph.settings.backupFolderUri) { interval, folder ->
                AutoBackupWorker.effectiveInterval(interval, folder)
            }.distinctUntilChanged().collect {
                try {
                    AutoBackupWorker.apply(this@SmsApp, it)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Auto backup scheduling failed", e)
                }
            }
        }
        scope.launch {
            try {
                OutboxSweeper.sweep(this@SmsApp, System.currentTimeMillis(), graph.providerSource, graph.indexer, graph.db)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Outbox sweep failed", e)
            }
        }
        scope.launch {
            try {
                // Posts anything that came due while the app was not running, then sets the next alarm.
                graph.reminderScheduler.fire()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Reminder scheduling failed", e)
            }
            try {
                // After an app update the alarm is gone: re-arm, and hold or send what came due meanwhile.
                graph.scheduledScheduler.fire()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Scheduled message scheduling failed", e)
            }
        }
        syncNow()
    }

    /**
     * Runs the first import, or a catch-up sync once imported. Called at start, when the default role
     * is granted and on every return to the app, so messages that arrived while another app was default
     * show up. A call while one is running is dropped.
     */
    fun syncNow() {
        if (!syncing.compareAndSet(false, true)) return
        scope.launch {
            // Without READ_SMS the provider throws; the next call retries.
            try {
                if (graph.settings.imported.first()) {
                    graph.syncEngine.sync()
                } else {
                    graph.syncEngine.firstImport()
                    graph.settings.setImported()
                }
                afterSync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                Log.i(TAG, "READ_SMS not granted yet; will retry when the app is default")
            } catch (e: Exception) {
                Log.w(TAG, "Sync failed", e)
            } finally {
                syncing.set(false)
            }
        }
    }

    /**
     * Runs after every successful sync. The first time, a state file from another install is applied
     * (before anything is exported, so the restored file is never overwritten), then the debounced
     * export starts. Later syncs only retry flags whose messages had not arrived.
     */
    private suspend fun afterSync() {
        try {
            if (!exportStarted.getAndSet(true)) {
                graph.userStateSync.importIfForeign()
                startExport()
            } else {
                graph.userStateSync.retryPending()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "User state backup step failed", e)
        }
    }

    /** Exports 2 s after the last change to settings, flags, sender prefs or reminders. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun startExport() {
        val state = graph.db.userState()
        val reminders = graph.db.reminders()
        val money = graph.db.money()
        val moneyChanges = combine(money.overridesFlow(), money.budgetsFlow()) { _, _ -> Unit }
        scope.launch {
            combine(
                graph.settings.syncableText,
                state.nonDefaultFlagsFlow(),
                state.allPrefs(),
                reminders.states(),
                reminders.manual(),
            ) { _, _, _, _, _ -> Unit }
                .let { merge(it, moneyChanges, graph.exportRequests) }
                .debounce(2000)
                .collect {
                    try {
                        graph.userStateSync.export()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "User state export failed", e)
                    }
                }
        }
    }

    private companion object {
        const val TAG = "SmsApp"
    }
}
