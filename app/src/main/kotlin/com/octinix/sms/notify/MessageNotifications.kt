package com.octinix.sms.notify

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.octinix.sms.MainActivity
import com.octinix.sms.R
import com.octinix.sms.core.notify.Channel

/**
 * Bookkeeping for the one-notification-per-message model. Each message is posted under its own tag,
 * all share [GROUP_KEY], and one summary notification bundles them. What is posted is read back from
 * the system's active notifications, so nothing is lost when the process dies.
 */
object MessageNotifications {
    const val GROUP_KEY = "com.octinix.sms.MESSAGES"
    const val SUMMARY_TAG = "summary"
    const val SUMMARY_ID = 1

    private const val TAG_PREFIX = "msg:"
    private const val EXTRA_SENDER = "com.octinix.sms.notif.sender"
    private const val EXTRA_KEY = "com.octinix.sms.notif.key"
    internal const val EXTRA_LINE = "com.octinix.sms.notif.line"
    internal const val EXTRA_CHANNEL = "com.octinix.sms.notif.channel"
    private const val MAX_SUMMARY_LINES = 5
    internal const val RECENT_MS = 5_000L

    /** The clock the safety net reads; tests move it. */
    internal var nowMs: () -> Long = System::currentTimeMillis

    fun tagOf(key: String) = TAG_PREFIX + key
    fun idOf(key: String) = key.hashCode()

    fun extras(senderKey: String, key: String, line: String, channelId: String) = android.os.Bundle().apply {
        putString(EXTRA_SENDER, senderKey)
        putString(EXTRA_KEY, key)
        putString(EXTRA_LINE, line)
        putString(EXTRA_CHANNEL, channelId)
    }

    private fun nm(context: Context) = context.getSystemService(NotificationManager::class.java)

    private class Entry(val senderKey: String, val line: String, val channelId: String, val whenMs: Long, val postedAt: Long)

    /**
     * What this process has posted, keyed by message key. Notification posts and cancels are
     * asynchronous in the system, so the summary is built from this model, never from a read-back.
     * Seeded once from the active notifications (after process death) per NotificationManager.
     */
    private val model = LinkedHashMap<String, Entry>()
    private var seeded = false

    /** Forgets the model so the next call seeds again. For tests, which share one process. */
    @Synchronized
    internal fun resetForTest() {
        model.clear()
        seeded = false
        nowMs = System::currentTimeMillis
    }

    private fun model(manager: NotificationManager): LinkedHashMap<String, Entry> {
        if (!seeded) {
            seeded = true
            manager.activeNotifications.filter { it.tag?.startsWith(TAG_PREFIX) == true }.forEach { sbn ->
                val x = sbn.notification.extras
                val key = x.getString(EXTRA_KEY) ?: return@forEach
                model[key] = Entry(
                    x.getString(EXTRA_SENDER).orEmpty(), x.getString(EXTRA_LINE).orEmpty(),
                    x.getString(EXTRA_CHANNEL).orEmpty(), sbn.notification.`when`, nowMs(),
                )
            }
        }
        return model
    }

    /** Posts a message's notification and refreshes the summary. */
    @Synchronized
    fun post(context: Context, key: String, senderKey: String, line: String, channelId: String, whenMs: Long, notification: Notification) {
        val manager = nm(context)
        model(manager)[key] = Entry(senderKey, line, channelId, whenMs, nowMs())
        manager.notify(tagOf(key), idOf(key), notification)
        publishSummary(context, manager)
    }

    /** Cancels every notification of one sender, then fixes up the summary. */
    @Synchronized
    fun cancelSender(context: Context, senderKey: String) {
        val manager = nm(context)
        val m = model(manager)
        m.filterValues { it.senderKey == senderKey }.keys.forEach { manager.cancel(tagOf(it), idOf(it)); m.remove(it) }
        publishSummary(context, manager)
    }

    /** Cancels the notifications of specific messages (by key), then fixes up the summary. */
    @Synchronized
    fun cancelMessages(context: Context, keys: Collection<String>) {
        if (keys.isEmpty()) return
        val manager = nm(context)
        val m = model(manager)
        // Only messages that actually have a notification cost a binder call.
        val notified = keys.filter { it in m }
        if (notified.isEmpty()) return
        notified.forEach { manager.cancel(tagOf(it), idOf(it)); m.remove(it) }
        publishSummary(context, manager)
    }

    /** Keys of every message that currently has a notification. */
    @Synchronized
    fun notifiedKeys(context: Context): List<String> = model(nm(context)).keys.toList()

    /** A child was dismissed by the user: forget it and fix up the summary. It is already gone from the system. */
    @Synchronized
    fun onDismissed(context: Context, key: String) {
        val manager = nm(context)
        model(manager).remove(key)
        publishSummary(context, manager)
    }

    /** The summary sits in the most important channel among its children, so a promotion never buries an OTP. */
    internal fun summaryChannel(channelIds: List<String>): String {
        val rank = listOf(Channel.OTP, Channel.PERSONAL, Channel.TRANSACTIONS, Channel.PROMOTIONS).map { NotificationChannels.idOf(it) }
        return channelIds.minByOrNull { rank.indexOf(it).let { i -> if (i < 0) rank.size else i } } ?: ""
    }

    private fun publishSummary(context: Context, manager: NotificationManager) {
        // Safety net: drop entries the system no longer shows (swiped away, cleared), unless just posted.
        val live = manager.activeNotifications.mapNotNull { it.tag }.toSet()
        val cutoff = nowMs() - RECENT_MS
        model(manager).entries.removeAll { (k, e) -> tagOf(k) !in live && e.postedAt < cutoff }
        val kids = model(manager).values.sortedByDescending { it.whenMs }
        if (kids.isEmpty()) {
            manager.cancel(SUMMARY_TAG, SUMMARY_ID)
            return
        }
        val channel = summaryChannel(kids.map { it.channelId }).ifEmpty { NotificationChannels.idOf(Channel.TRANSACTIONS) }
        val count = context.resources.getQuantityString(R.plurals.notification_summary_count, kids.size, kids.size)
        val inbox = NotificationCompat.InboxStyle().setSummaryText(count)
        kids.take(MAX_SUMMARY_LINES).forEach { inbox.addLine(it.line) }
        val open = PendingIntent.getActivity(
            context, SUMMARY_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val summary = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(count)
            .setStyle(inbox)
            .setGroup(GROUP_KEY)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setContentIntent(open)
            .addAction(
                0, context.getString(R.string.action_mark_all_read),
                PendingIntent.getBroadcast(
                    context, SUMMARY_ID,
                    Intent(context, NotificationActionReceiver::class.java)
                        .setAction(NotificationActionReceiver.ACTION_MARK_ALL_READ)
                        .setData(android.net.Uri.fromParts("sms-notif", "summary", NotificationActionReceiver.ACTION_MARK_ALL_READ)),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        manager.notify(SUMMARY_TAG, SUMMARY_ID, summary)
    }
}
