package com.octinix.sms.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.octinix.sms.SmsApp
import com.octinix.sms.data.OtpAutoDelete
import com.octinix.sms.telephony.DefaultSmsRole
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Hourly sweep that deletes expired OTP messages, through the same path as a manual delete. */
class OtpCleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Without the SMS role, deleting would only drop Room rows that the next sync brings back.
        if (!DefaultSmsRole.isHeld(applicationContext)) return Result.success()
        val graph = (applicationContext as SmsApp).graph
        val setting = graph.settings.otpAutoDelete.first()
        val expired = OtpCleanupPolicy.expired(
            graph.db.messages().inboxOtps(),
            graph.db.userState().starredUids().toSet(),
            setting,
            System.currentTimeMillis(),
        )
        graph.actions.delete(expired)
        return Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "otp-cleanup"

        /** Schedules the sweep while the setting is on, and cancels it when the setting is OFF. */
        fun apply(context: Context, setting: OtpAutoDelete) {
            val work = WorkManager.getInstance(context)
            if (setting == OtpAutoDelete.OFF) {
                work.cancelUniqueWork(UNIQUE_NAME)
            } else {
                work.enqueueUniquePeriodicWork(
                    UNIQUE_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<OtpCleanupWorker>(1, TimeUnit.HOURS).build(),
                )
            }
        }
    }
}
