package com.octinix.sms.telephony

import android.content.Context
import android.os.Build
import android.telephony.SubscriptionManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

data class Sim(val subId: Int, val label: String, val slot: Int)

/** Reads the active SIMs. Without READ_PHONE_STATE the list is empty. */
class SimRepository(private val context: Context) {
    private val manager: SubscriptionManager? = context.getSystemService(SubscriptionManager::class.java)

    fun active(): List<Sim> {
        val infos = try {
            manager?.activeSubscriptionInfoList
        } catch (e: SecurityException) {
            Log.i(TAG, "READ_PHONE_STATE not granted; no SIM list")
            null
        }
        return infos.orEmpty().map { info ->
            val label = info.displayName?.toString()?.takeIf { it.isNotBlank() }
                ?: info.carrierName?.toString()?.takeIf { it.isNotBlank() }
                ?: "SIM ${info.simSlotIndex + 1}"
            Sim(info.subscriptionId, label, info.simSlotIndex)
        }.sortedBy { it.slot }
    }

    /** Emits once at start, then whenever the subscriptions change (SIM added, removed or swapped). */
    fun changes(): Flow<Unit> = callbackFlow {
        trySend(Unit)
        val sm = manager
        if (sm == null) {
            awaitClose { }
            return@callbackFlow
        }
        // Built and registered on the main thread: on Android 10 the listener binds to the looper it is created on.
        val listener = withContext(Dispatchers.Main) {
            val l = object : SubscriptionManager.OnSubscriptionsChangedListener() {
                override fun onSubscriptionsChanged() {
                    trySend(Unit)
                }
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    sm.addOnSubscriptionsChangedListener(context.mainExecutor, l)
                } else {
                    @Suppress("DEPRECATION")
                    sm.addOnSubscriptionsChangedListener(l)
                }
                l
            } catch (e: SecurityException) {
                Log.i(TAG, "READ_PHONE_STATE not granted; no SIM change updates")
                null
            }
        }
        awaitClose { listener?.let { sm.removeOnSubscriptionsChangedListener(it) } }
    }

    fun label(subId: Int): String? = active().firstOrNull { it.subId == subId }?.label

    fun defaultSmsSubId(): Int = SubscriptionManager.getDefaultSmsSubscriptionId()

    /** The SIM a send uses when nobody chose one for this message. See [resolvePreferred]. */
    fun preferredSubId(saved: Int): Int = resolvePreferred(saved, active(), defaultSmsSubId())

    companion object {
        private const val TAG = "SimRepository"

        /** [SettingsStore] value meaning "follow the phone's default SIM". */
        const val PHONE_DEFAULT = -1

        /** Saved choice if that SIM is active, else the phone default if active, else the first active SIM, else INVALID. */
        fun resolvePreferred(saved: Int, active: List<Sim>, phoneDefault: Int): Int =
            active.firstOrNull { it.subId == saved }?.subId
                ?: active.firstOrNull { it.subId == phoneDefault }?.subId
                ?: active.firstOrNull()?.subId
                ?: SubscriptionManager.INVALID_SUBSCRIPTION_ID
    }
}
