package com.octinix.sms.data.sync

import android.content.ContentResolver
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Calls [SyncEngine.sync] 500 ms after the last change to the system message provider. */
class ProviderObserver(
    private val resolver: ContentResolver,
    private val engine: SyncEngine,
    private val scope: CoroutineScope,
) {
    private var pending: Job? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            pending?.cancel()
            pending = scope.launch {
                delay(DEBOUNCE_MS)
                try {
                    engine.sync()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecurityException) {
                    Log.i(TAG, "READ_SMS not granted; skipping sync")
                } catch (e: Exception) {
                    Log.w(TAG, "Sync failed", e)
                }
            }
        }
    }

    fun start() {
        resolver.registerContentObserver(Uri.parse("content://mms-sms/"), true, observer)
    }

    fun stop() {
        resolver.unregisterContentObserver(observer)
        pending?.cancel()
    }

    private companion object {
        const val DEBOUNCE_MS = 500L
        const val TAG = "ProviderObserver"
    }
}
