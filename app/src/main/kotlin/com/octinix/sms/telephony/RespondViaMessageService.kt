package com.octinix.sms.telephony

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.octinix.sms.SmsApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Quick-reply-to-call target required for the SMS role: sends the given text to the number in the intent data. */
class RespondViaMessageService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val address = intent?.data?.schemeSpecificPart?.substringBefore('?')?.takeIf { it.isNotBlank() }
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
        if (address == null || text == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val graph = (applicationContext as SmsApp).graph
        scope.launch {
            try {
                val sender = SmsSender(applicationContext, graph.db, graph.indexer, graph.providerSource)
                sender.send(address, text, SimRepository(applicationContext).preferredSubId(graph.settings.defaultSimSubId.first()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Quick reply failed", e)
            } finally {
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "RespondViaMessage"
    }
}
