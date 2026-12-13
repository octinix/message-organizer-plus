package com.octinix.sms.work

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.octinix.sms.R
import com.octinix.sms.SmsApp
import com.octinix.sms.data.AutoBackupInterval
import com.octinix.sms.data.backup.AutoBackup
import com.octinix.sms.data.backup.AutoBackupOutcome
import com.octinix.sms.data.backup.TreeBackupFolder
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Writes a backup file into the chosen folder on the chosen schedule, and keeps the newest few. */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = (applicationContext as SmsApp).graph
        try {
            graph.userStateSync.export()
        } catch (e: java.io.IOException) {
            // The Google backup file is a bonus; the folder backup below still runs.
        }
        val uri = graph.settings.backupFolderUri.first()
        val folder = uri?.let { TreeBackupFolder(applicationContext.contentResolver, Uri.parse(it)) }
        val outcome = AutoBackup(folder, { out -> graph.backup.export(out) { _, _ -> } }).run()
        val text = when (outcome) {
            is AutoBackupOutcome.Done -> applicationContext.getString(R.string.backup_auto_result_ok, outcome.messages)
            AutoBackupOutcome.FolderLost -> applicationContext.getString(R.string.backup_folder_lost)
            is AutoBackupOutcome.Failed -> applicationContext.getString(R.string.backup_auto_result_failed)
        }
        graph.settings.recordAutoBackup(System.currentTimeMillis(), text)
        // A lost folder will not come back by itself, so do not retry; the next period tries again.
        return if (outcome is AutoBackupOutcome.Done) Result.success() else Result.failure()
    }

    companion object {
        const val UNIQUE_NAME = "auto-backup"

        /** The interval that is actually scheduled: nothing runs until a folder has been chosen. */
        fun effectiveInterval(interval: AutoBackupInterval, folderUri: String?): AutoBackupInterval =
            if (folderUri == null) AutoBackupInterval.OFF else interval

        /** Schedules the backup for the interval, or cancels it when the interval is OFF. */
        fun apply(context: Context, interval: AutoBackupInterval) {
            val work = WorkManager.getInstance(context)
            val days = interval.days
            if (days == null) {
                work.cancelUniqueWork(UNIQUE_NAME)
            } else {
                val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(days, TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build()
                work.enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
            }
        }
    }
}
