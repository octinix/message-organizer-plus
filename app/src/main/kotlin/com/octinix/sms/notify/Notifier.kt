package com.octinix.sms.notify

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.content.res.Configuration
import android.text.style.ForegroundColorSpan
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.octinix.sms.MainActivity
import com.octinix.sms.R
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.DisplayNames
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.octinix.sms.ui.theme.hasMode
import com.octinix.sms.ui.theme.notificationColor
import com.octinix.sms.ui.theme.Designs
import com.octinix.sms.ui.theme.SmsDesign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.octinix.sms.core.classify.Classifier
import com.octinix.sms.core.classify.Direction
import com.octinix.sms.core.classify.Money
import com.octinix.sms.core.classify.OtpExtractor
import com.octinix.sms.core.classify.Transaction
import com.octinix.sms.core.reminder.FastagEvent
import com.octinix.sms.core.reminder.FastagKind
import com.octinix.sms.core.reminder.FastagParser
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import com.octinix.sms.core.classify.TransactionParser
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.notify.Channel
import com.octinix.sms.core.notify.NotifAction
import com.octinix.sms.core.notify.NotificationPlanner
import com.octinix.sms.core.sender.SenderParser
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.telephony.IncomingSms

/**
 * Posts one notification per incoming message, all bundled under one group summary and shaped by
 * [NotificationPlanner]. Opening a conversation or marking it read cancels that sender's notifications.
 */
class Notifier(
    private val context: Context,
    private val db: AppDatabase,
    private val names: DisplayNames,
    /** Id of the chosen theme, read from settings; an unknown id gives Classic. */
    private val themeId: suspend () -> String = { Designs.CLASSIC.id },
    /** Whether an OTP shows only its sender on the lock screen. */
    private val otpLockHidden: suspend () -> Boolean = { true },
    /** Rupees under which a FASTag balance gets the low balance line. */
    private val fastagLowBalance: suspend () -> Int = { 200 },
    private val notifyPromotions: suspend () -> Boolean = { true },
) {
    private val nm = context.getSystemService(NotificationManager::class.java)

    init {
        NotificationChannels.ensure(context)
    }

    /** Notifies for a message that is already indexed. Unknown uids are ignored. */
    suspend fun onIncoming(uid: String) {
        val m = db.messages().byUid(uid) ?: return
        post(m.senderKey, m.senderKind, m.tab, m.otp, m.canReply, uid, m.body, m.date)
    }

    /** Notifies straight from the received SMS, for when it could not be stored or indexed. */
    suspend fun onIncomingUnstored(sms: IncomingSms) {
        val sender = SenderParser.parse(sms.address)
        val cls = Classifier.classify(sender, sms.body)
        val prefs = db.userState().prefs(sender.key)
        val tab = Classifier.resolve(cls.autoTab, cls.protected, prefs?.overrideTab, null)
        post(
            sender.key, sender.kind, tab, cls.otp ?: OtpExtractor.extract(sms.body), sender.canReply,
            "$UNSTORED_PREFIX${sender.key}:${sms.sentAtMs}", sms.body, sms.sentAtMs,
        )
    }

    /** Cancels all notifications of one sender, and the summary when none remain. */
    fun cancel(senderKey: String) = MessageNotifications.cancelSender(context, senderKey)

    private suspend fun post(
        senderKey: String,
        kind: SenderKind,
        tab: Tab,
        otp: String?,
        canReply: Boolean,
        key: String,
        body: String,
        date: Long,
    ) {
        val prefs = db.userState().prefs(senderKey)
        val plan = NotificationPlanner.plan(tab, otp, prefs?.blocked == true, canReply) ?: return
        // An OTP is planned onto its own channel first, so only real promotions are held back here.
        if (plan.channel == Channel.PROMOTIONS && !withContext(Dispatchers.IO) { notifyPromotions() }) return
        val title = names.resolve(senderKey, kind, prefs)
        val channelId = NotificationChannels.idOf(plan.channel)
        if (plan.channel == Channel.TRANSACTIONS && otp == null) {
            FastagParser.parse(body)?.let { postFastag(senderKey, title, channelId, key, body, date, it); return }
        }
        val id = MessageNotifications.idOf(key)

        fun openApp(requestCode: Int) = PendingIntent.getActivity(
            context,
            requestCode,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_SENDER_KEY, senderKey)
                .putExtra(EXTRA_TAB, tab.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = openApp(id)
        val txn = if (tab == Tab.TRANSACTIONS && plan.channel == Channel.TRANSACTIONS) TransactionParser.parse(body) else null
        val shownTitle: CharSequence = txn?.let { amountTitle(it, creditColor(), context.getColor(R.color.txn_debit)) } ?: title
        val shownText = txn?.let { detailLine(title, it) } ?: body
        val bigStyle = NotificationCompat.BigTextStyle().bigText(body)
        if (txn != null) bigStyle.setBigContentTitle(shownTitle).setSummaryText(shownText)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(shownTitle)
            .setContentText(shownText)
            .setStyle(bigStyle)
            .setWhen(date)
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setGroup(MessageNotifications.GROUP_KEY)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    context, id,
                    actionIntent(NotificationActionReceiver.ACTION_DISMISSED, senderKey, key),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .setOnlyAlertOnce(true) // each message is a new notification; a re-post must not buzz again
            .addExtras(MessageNotifications.extras(senderKey, key, "$title: $body", channelId))
        // An OTP gets the big-code card with Copy and Delete in place of the usual action row.
        val otpCard = otp != null && NotifAction.COPY_OTP in plan.actions
        if (otpCard) {
            val view = otpView(otp!!, title, senderKey, key, accentColor())
            builder.setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(view)
                .setCustomHeadsUpContentView(view)
                .setCustomBigContentView(view)
        } else if (txn == null) {
            loadPhoto(senderKey, kind)?.let(builder::setLargeIcon)
        } else {
            val credit = creditColor()
            builder.setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(txnView(txn, shownText, null, credit))
                .setCustomHeadsUpContentView(txnView(txn, shownText, null, credit))
                .setCustomBigContentView(txnView(txn, shownText, body, credit))
        }
        // Messages show in full on the lock screen. An OTP shows only who sent it until the phone is unlocked.
        if (otp != null && otpLockHidden()) {
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(
                NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.drawable.ic_stat_message)
                    .setContentTitle(context.getString(R.string.otp_hidden, title))
                    .setWhen(date)
                    .setShowWhen(true)
                    .build(),
            )
        } else {
            builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        }

        if (NotifAction.REPLY in plan.actions) {
            val remoteInput = RemoteInput.Builder(NotificationActionReceiver.KEY_REPLY)
                .setLabel(context.getString(R.string.reply_hint))
                .build()
            val intent = actionIntent(NotificationActionReceiver.ACTION_REPLY, senderKey, key)
            // RemoteInput fills the typed text into the intent, so this one PendingIntent must be mutable.
            val action = NotificationCompat.Action.Builder(0, context.getString(R.string.action_reply), broadcast(intent, mutable = true))
                .addRemoteInput(remoteInput)
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                .setShowsUserInterface(false)
                .build()
            builder.addAction(action)
        }
        if (NotifAction.MARK_READ in plan.actions && !otpCard) {
            val intent = actionIntent(NotificationActionReceiver.ACTION_MARK_READ, senderKey, key)
            builder.addAction(0, context.getString(R.string.action_mark_read), broadcast(intent))
        }
        if (txn != null) {
            val balanceIntent = actionIntent(NotificationActionReceiver.ACTION_BALANCE, senderKey, key)
            builder.addAction(0, context.getString(R.string.action_balance), broadcast(balanceIntent, requestCode = id * 3 + 1))
            builder.addAction(0, context.getString(R.string.action_statement), openApp(id * 3 + 2))
        }
        if (!otpCard) firstUrl(body)?.let { url ->
            builder.addAction(openLinkAction(context, url, requestCode = id))
            builder.setAllowSystemGeneratedContextualActions(false)
        }
        MessageNotifications.post(context, key, senderKey, "$title: $body", channelId, date, builder.build())
    }

    /** What one FASTag card shows. [prefix] is plain text before the amount; [amount] is coloured by [amountColor]. */
    private class FastagCardModel(
        val title: String,
        val prefix: String?,
        val amount: String?,
        val amountColor: Int,
        val label: String?,
        val balance: BigDecimal?,
        val detail: String,
        val body: String,
        val lowAlert: String? = null,
    )

    /**
     * Posts the FASTag card: one notification per vehicle and day, so a later crossing replaces it and, from the
     * second one, it turns into the day's trip summary. Pass crossings are silent.
     */
    private suspend fun postFastag(senderKey: String, sender: String, channelId: String, uid: String, body: String, date: Long, event: FastagEvent) {
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(date).atZone(zone).toLocalDate()
        val since = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val until = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val issuer = event.bank ?: sender
        val key = "fastag:${event.vehicle ?: issuer}|$day"
        val id = MessageNotifications.idOf(key)
        val debitColor = context.getColor(R.color.txn_debit)

        // Today's crossings of this vehicle, from the stored inbox plus this message when it is not stored yet.
        val stored = withContext(Dispatchers.IO) { db.messages().bySenderSince(senderKey, since) }.filter { it.date < until }
        val sameVehicle = { e: FastagEvent -> (event.kind == FastagKind.RECHARGE && event.vehicle == null) || e.vehicle == event.vehicle }
        val crossings = stored.mapNotNull { m ->
            FastagParser.parse(m.body)?.takeIf { it.kind.isTrip() && sameVehicle(it) }?.let { m.date to it }
        }.toMutableList()
        if (event.kind.isTrip() && stored.none { it.uid == uid }) crossings.add(date to event)
        crossings.sortBy { it.first }
        val trips = FastagCard.summary(
            crossings,
            passLabel = context.getString(R.string.fastag_pass_label),
            debit = { context.getString(R.string.txn_amount_debit, Money.formatInr(it)) },
            zone = zone,
        )

        val lowAlert = event.balance?.takeIf { it < BigDecimal(fastagLowBalance()) }
            ?.let { context.getString(R.string.fastag_low_alert, Money.formatInr(it)) }
        val model = fastagModel(event, trips, issuer, body, lowAlert, debitColor, creditColor())

        fun openFinance(today: Boolean, requestCode: Int) = PendingIntent.getActivity(
            context, requestCode,
            Intent(context, MainActivity::class.java)
                .putExtra(FastagCard.EXTRA_OPEN, true)
                .putExtra(FastagCard.EXTRA_VEHICLE, event.vehicle)
                .putExtra(FastagCard.EXTRA_TODAY, today)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_SENDER_KEY, senderKey)
                .putExtra(EXTRA_TAB, Tab.TRANSACTIONS.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val silent = event.kind == FastagKind.PASS_CROSSING
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(model.title)
            .setContentText(model.detail)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(fastagView(model, false))
            .setCustomHeadsUpContentView(fastagView(model, false))
            .setCustomBigContentView(fastagView(model, true))
            .setWhen(date)
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setGroup(MessageNotifications.GROUP_KEY)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    context, id,
                    actionIntent(NotificationActionReceiver.ACTION_DISMISSED, senderKey, key),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .setOnlyAlertOnce(true) // a later crossing replaces this card without buzzing again
            .setSilent(silent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addExtras(MessageNotifications.extras(senderKey, key, "$sender: ${model.title}", channelId))
        val markRead = actionIntent(NotificationActionReceiver.ACTION_MARK_FASTAG_READ, senderKey, key)
            .putExtra(NotificationActionReceiver.EXTRA_SINCE, since)
        builder.addAction(0, context.getString(R.string.action_mark_read), broadcast(markRead))
        if (crossings.isNotEmpty()) builder.addAction(0, context.getString(R.string.action_todays_tolls), openFinance(true, id * 3 + 1))
        builder.addAction(0, context.getString(R.string.action_statement), openFinance(false, id * 3 + 2))
        MessageNotifications.post(context, key, senderKey, "$sender: ${model.title}", channelId, date, builder.build())
    }

    private fun FastagKind.isTrip() = this == FastagKind.TOLL || this == FastagKind.PASS_CROSSING

    private fun fastagModel(
        event: FastagEvent, trips: TripSummary, issuer: String, smsBody: String, lowAlert: String?, debitColor: Int, creditColor: Int,
    ): FastagCardModel {
        val where = listOfNotNull(event.plaza, event.vehicle).joinToString(context.getString(R.string.txn_separator)).ifEmpty { issuer }
        fun money(format: Int, v: BigDecimal) = context.getString(format, Money.formatInr(v))
        if (event.kind.isTrip() && trips.count >= 2) {
            val paid = trips.paidTotal.signum() > 0
            val prefix = context.getString(if (paid) R.string.fastag_trips_today_total else R.string.fastag_trips_today, trips.count)
            val amount = if (paid) money(R.string.txn_amount_debit, trips.paidTotal) else null
            val who = event.vehicle ?: issuer
            val footer = trips.balance?.let { context.getString(R.string.fastag_vehicle_balance, who, Money.formatInr(it)) } ?: who
            return FastagCardModel(
                (if (paid) DEBIT_MARK else "") + prefix + amount.orEmpty(), prefix, amount, debitColor, null, trips.balance, where,
                (trips.lines + footer).joinToString("\n"), lowAlert,
            )
        }
        return when (event.kind) {
            FastagKind.PASS_CROSSING -> {
                val t = context.getString(R.string.fastag_pass_crossed)
                FastagCardModel(t, t, null, 0, null, event.balance, where, smsBody, lowAlert)
            }
            FastagKind.RECHARGE -> {
                val label = context.getString(R.string.fastag_label_recharge)
                val amount = event.amount?.let { money(R.string.txn_amount_credit, it) }
                FastagCardModel(
                    (amount?.let { CREDIT_MARK + it } ?: "") + label, if (amount == null) label.trim() else null, amount, creditColor,
                    if (amount == null) null else label, event.balance, issuer, smsBody, lowAlert,
                )
            }
            FastagKind.LOW_BALANCE -> {
                val t = context.getString(R.string.fastag_low_balance_title)
                FastagCardModel(t, t, null, 0, null, event.balance, issuer, smsBody, null)
            }
            FastagKind.TOLL -> {
                val label = context.getString(R.string.fastag_label_toll)
                val amount = event.amount?.let { money(R.string.txn_amount_debit, it) }
                val paid = context.getString(R.string.fastag_toll_paid)
                FastagCardModel(
                    if (amount == null) paid else DEBIT_MARK + amount + label, if (amount == null) paid else null, amount, debitColor,
                    if (amount == null) null else label, event.balance, where, smsBody, lowAlert,
                )
            }
        }
    }

    private fun fastagView(m: FastagCardModel, big: Boolean): RemoteViews {
        val view = RemoteViews(context.packageName, R.layout.notif_txn)
        if (m.prefix != null) {
            view.setTextViewText(R.id.txn_prefix, m.prefix)
            view.setViewVisibility(R.id.txn_prefix, android.view.View.VISIBLE)
        }
        if (m.amount != null) {
            view.setTextViewText(R.id.txn_amount, m.amount)
            view.setTextColor(R.id.txn_amount, m.amountColor)
        } else {
            view.setViewVisibility(R.id.txn_amount, android.view.View.GONE)
        }
        if (m.label != null) view.setTextViewText(R.id.txn_label, m.label) else view.setViewVisibility(R.id.txn_label, android.view.View.GONE)
        m.balance?.let { view.setTextViewText(R.id.txn_balance, context.getString(R.string.txn_balance, Money.formatInr(it))) }
            ?: view.setViewVisibility(R.id.txn_balance, android.view.View.GONE)
        view.setTextViewText(R.id.txn_detail, m.detail)
        if (m.lowAlert != null) {
            view.setTextViewText(R.id.txn_alert, m.lowAlert)
            view.setTextColor(R.id.txn_alert, context.getColor(R.color.fastag_low))
            view.setViewVisibility(R.id.txn_alert, android.view.View.VISIBLE)
        }
        if (big && m.body.isNotEmpty()) {
            view.setTextViewText(R.id.txn_body, m.body)
            view.setViewVisibility(R.id.txn_body, android.view.View.VISIBLE)
        }
        return view
    }

    private fun otpView(otp: String, sender: String, senderKey: String, key: String, accent: Int): RemoteViews {
        val view = RemoteViews(context.packageName, R.layout.notif_otp)
        for (id in intArrayOf(R.id.otp_copy_label, R.id.otp_delete_label)) view.setTextColor(id, accent)
        for (id in intArrayOf(R.id.otp_copy_icon, R.id.otp_delete_icon)) view.setInt(id, "setColorFilter", accent)
        view.setTextViewText(R.id.otp_code, otp)
        view.setTextViewText(R.id.otp_from, context.getString(R.string.otp_from, sender))
        val copy = actionIntent(NotificationActionReceiver.ACTION_COPY_OTP, senderKey, key)
            .putExtra(NotificationActionReceiver.EXTRA_OTP, otp)
        view.setOnClickPendingIntent(R.id.otp_copy, broadcast(copy))
        view.setContentDescription(R.id.otp_copy, context.getString(R.string.action_copy_otp))
        if (key.startsWith(UNSTORED_PREFIX)) {
            // Nothing stored to delete yet.
            view.setViewVisibility(R.id.otp_delete, android.view.View.GONE)
        } else {
            view.setOnClickPendingIntent(R.id.otp_delete, broadcast(actionIntent(NotificationActionReceiver.ACTION_DELETE, senderKey, key)))
            view.setContentDescription(R.id.otp_delete, context.getString(R.string.action_delete))
        }
        return view
    }

    /** The amount in red or green, the balance beside it, and the detail line; [body] is set for the expanded view only. */
    private fun txnView(t: Transaction, detail: String, body: String?, creditColor: Int): RemoteViews {
        val debit = t.direction == Direction.DEBIT
        val view = RemoteViews(context.packageName, R.layout.notif_txn)
        view.setTextViewText(
            R.id.txn_amount,
            context.getString(if (debit) R.string.txn_amount_debit else R.string.txn_amount_credit, Money.formatInr(t.amount)),
        )
        view.setTextColor(R.id.txn_amount, if (debit) context.getColor(R.color.txn_debit) else creditColor)
        view.setTextViewText(R.id.txn_label, context.getString(if (debit) R.string.txn_label_debit else R.string.txn_label_credit))
        t.balance?.let { view.setTextViewText(R.id.txn_balance, context.getString(R.string.txn_balance, Money.formatInr(it))) }
            ?: view.setViewVisibility(R.id.txn_balance, android.view.View.GONE)
        view.setTextViewText(R.id.txn_detail, detail)
        if (body != null) {
            view.setTextViewText(R.id.txn_body, body)
            view.setViewVisibility(R.id.txn_body, android.view.View.VISIBLE)
        }
        return view
    }

    private suspend fun design(): SmsDesign = Designs.byId(withContext(Dispatchers.IO) { themeId() })

    /** The shade follows the system's night mode, whatever design the app uses. */
    private fun systemNight(): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** The chosen design's credit colour when it reads on the shade, otherwise the resource colour for the system mode. */
    private suspend fun creditColor(): Int {
        val fallback = context.getColor(R.color.txn_credit)
        return try {
            val night = systemNight()
            design().let { notificationColor(it.credit(night), it.hasMode(night), Color(fallback), night).toArgb() }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            fallback
        }
    }

    /** The chosen design's accent (its primary) when it reads on the shade, otherwise the resource colour for the system mode. */
    private suspend fun accentColor(): Int {
        val fallback = context.getColor(R.color.notif_action)
        return try {
            val night = systemNight()
            design().let { notificationColor(it.colors(night).primary, it.hasMode(night), Color(fallback), night).toArgb() }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            fallback
        }
    }

    private fun amountTitle(t: Transaction, creditColor: Int, debitColor: Int): CharSequence {
        val debit = t.direction == Direction.DEBIT
        val amount = context.getString(if (debit) R.string.txn_amount_debit else R.string.txn_amount_credit, Money.formatInr(t.amount))
        val label = context.getString(if (debit) R.string.txn_label_debit else R.string.txn_label_credit)
        return SpannableStringBuilder(if (debit) DEBIT_MARK else CREDIT_MARK).apply {
            val start = length
            append(amount)
            // Money out is red and money in is green, so the shade tells them apart at a glance.
            setSpan(ForegroundColorSpan(if (debit) debitColor else creditColor), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            append(label)
        }
    }

    private fun detailLine(bank: String, t: Transaction): String {
        val debit = t.direction == Direction.DEBIT
        val acct = t.account
        val party = t.counterparty
        val bankAcct = if (acct == null) bank else context.getString(R.string.txn_bank_account, bank, acct)
        val sep = context.getString(R.string.txn_separator)
        return when {
            debit && party != null -> context.getString(R.string.txn_to, party) + sep + bankAcct
            debit -> context.getString(R.string.txn_from, bankAcct)
            party != null -> context.getString(R.string.txn_from, party) + sep + context.getString(R.string.txn_to, bankAcct)
            else -> context.getString(R.string.txn_to, bankAcct)
        }
    }

    /** The saved contact's photo as a bitmap, or null (businesses and unreadable photos get none). */
    private suspend fun loadPhoto(senderKey: String, kind: SenderKind): Bitmap? {
        val uri = names.photoUri(senderKey, kind) ?: return null
        return withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it)?.let(::downscale) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    private fun actionIntent(action: String, senderKey: String, key: String) =
        Intent(context, NotificationActionReceiver::class.java).setAction(action)
            // Unique data keeps each message's PendingIntents apart.
            .setData(Uri.fromParts("sms-notif", key, action))
            .putExtra(EXTRA_SENDER_KEY, senderKey)
            .putExtra(NotificationActionReceiver.EXTRA_UID, key)

    private fun broadcast(intent: Intent, mutable: Boolean = false, requestCode: Int = 0): PendingIntent {
        val flag = if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, requestCode, intent, flag or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun downscale(b: Bitmap): Bitmap {
        val longest = maxOf(b.width, b.height)
        if (longest <= MAX_PHOTO_PX) return b
        val f = MAX_PHOTO_PX.toFloat() / longest
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt().coerceAtLeast(1), (b.height * f).toInt().coerceAtLeast(1), true)
    }

    companion object {
        /**
         * Marks money out and in at the start of a title. The collapsed group in the shade draws
         * titles as plain text (SystemUI calls toString), so colour spans never show there; an
         * emoji keeps its colour.
         */
        const val DEBIT_MARK = "\uD83D\uDD34 "
        const val CREDIT_MARK = "\uD83D\uDFE2 "

        private const val MAX_PHOTO_PX = 256
        private const val UNSTORED_PREFIX = "unstored:"
        const val EXTRA_SENDER_KEY = "senderKey"
        const val EXTRA_TAB = "tab"
    }
}
