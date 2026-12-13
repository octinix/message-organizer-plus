package com.octinix.sms.notify

import android.app.Notification
import android.app.NotificationManager
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import com.octinix.sms.R
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.contacts.Contact
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.db.SenderPrefs
import com.octinix.sms.telephony.IncomingSms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.robolectric.shadows.ShadowToast
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotifierTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val nm = context.getSystemService(NotificationManager::class.java)
    private lateinit var db: AppDatabase
    private lateinit var notifier: Notifier

    private val contacts = FakeContacts()

    private class FakeContacts : ContactsRepository {
        val byNumber = mutableMapOf<String, Contact>()
        override suspend fun lookup(number: String): Contact? = byNumber[number]
        override suspend fun search(query: String): List<Contact> = emptyList()
    }

    private val store = com.octinix.sms.telephony.RowStoreProvider()

    private var promos = true

    @Before fun setUp() {
        MessageNotifications.resetForTest()
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("sms", store)
        db = AppDatabase.create(context, inMemory = true)
        notifier = Notifier(context, db, DisplayNames(SenderDirectory.bundled(), db, contacts)) { promos }
    }

    @After fun tearDown() = db.close()

    private fun msg(
        uid: String,
        key: String,
        tab: Tab,
        body: String,
        otp: String? = null,
        canReply: Boolean = false,
        read: Boolean = false,
        date: Long = 1000L,
    ) = MessageEntity(
        uid = uid, kind = MsgKind.SMS, systemId = uid.removePrefix("sms:").toLong(), senderKey = key,
        senderKind = if (canReply) SenderKind.PERSON else SenderKind.BUSINESS, canReply = canReply,
        address = key, box = 1, date = date, body = body, autoTab = tab, tab = tab, protectedMask = 0,
        otp = otp, read = read, subId = 1, hasAttachment = false,
    )

    private fun posted(uid: String): Notification? =
        shadowOf(nm).getNotification(MessageNotifications.tagOf(uid), MessageNotifications.idOf(uid))

    private fun summary(): Notification? = shadowOf(nm).getNotification(MessageNotifications.SUMMARY_TAG, MessageNotifications.SUMMARY_ID)

    private fun messageCount() = nm.activeNotifications.count { it.tag != MessageNotifications.SUMMARY_TAG }

    private suspend fun markRead(uid: String, key: String) = NotificationActionReceiver.handle(
        context,
        Intent(context, NotificationActionReceiver::class.java).setAction(NotificationActionReceiver.ACTION_MARK_READ)
            .putExtra(Notifier.EXTRA_SENDER_KEY, key).putExtra(NotificationActionReceiver.EXTRA_UID, uid),
        db, com.octinix.sms.data.sync.MessageIndexer(db), store.source,
    )

    private fun titles(n: Notification) = n.actions.orEmpty().map { it.title.toString() }

    private fun otpCard(n: Notification): android.view.View? =
        n.contentView?.takeIf { it.layoutId == R.layout.notif_otp }?.apply(context, android.widget.FrameLayout(context))

    private fun text(v: android.view.View, id: Int) = v.findViewById<android.widget.TextView>(id).text.toString()

    @Test fun otpPostsOnOtpChannelAsBigCodeCard() = runBlocking {
        db.messages().upsert(listOf(msg("sms:1", "HDFCBK", Tab.TRANSACTIONS, "123456 is your OTP", otp = "123456")))
        notifier.onIncoming("sms:1")
        val n = posted("sms:1")!!
        assertEquals("otp", n.channelId)
        val card = otpCard(n)!!
        assertEquals("123456", text(card, R.id.otp_code))
        assertEquals("OTP from HDFC Bank", text(card, R.id.otp_from))
        assertEquals(android.view.View.VISIBLE, card.findViewById<android.view.View>(R.id.otp_delete).visibility)
        assertEquals(emptyList<String>(), titles(n))
        assertEquals(true, nm.getNotificationChannel("otp").shouldVibrate())
    }

    @Test fun deleteFromOtpCardDeletesMessageAndNotification() = runBlocking {
        db.messages().upsert(listOf(msg("sms:1", "HDFCBK", Tab.TRANSACTIONS, "123456 is your OTP", otp = "123456")))
        notifier.onIncoming("sms:1")
        NotificationActionReceiver.handle(
            context,
            Intent(context, NotificationActionReceiver::class.java).setAction(NotificationActionReceiver.ACTION_DELETE)
                .putExtra(Notifier.EXTRA_SENDER_KEY, "HDFCBK").putExtra(NotificationActionReceiver.EXTRA_UID, "sms:1"),
            db, com.octinix.sms.data.sync.MessageIndexer(db), store.source,
        )
        assertNull(db.messages().byUid("sms:1"))
        assertNull(posted("sms:1"))
    }

    private fun balanceClick(uid: String, key: String) = runBlocking {
        NotificationActionReceiver.handle(
            context,
            Intent(context, NotificationActionReceiver::class.java).setAction(NotificationActionReceiver.ACTION_BALANCE)
                .putExtra(Notifier.EXTRA_SENDER_KEY, key).putExtra(NotificationActionReceiver.EXTRA_UID, uid),
            db, com.octinix.sms.data.sync.MessageIndexer(db), store.source,
        )
    }

    private val federal = "Debited Rs 3296.23 from a/c X2684 on 10Dec26 20:44 via UPI to KAPIL DEV VY. Ref 671004437033.Bal Rs 4903.33. Not you?Call 18004251199 -Federal Bank"

    @Test fun federalDebitShowsAmountTitleAndDetailLine() = runBlocking {
        db.messages().upsert(listOf(msg("sms:30", "FEDBNK", Tab.TRANSACTIONS, federal)))
        notifier.onIncoming("sms:30")
        val n = posted("sms:30")!!
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)!!
        assertEquals(Notifier.DEBIT_MARK + "- ₹ 3,296.23 DEBIT", title.toString())
        val span = (title as android.text.Spanned).getSpans(0, title.length, android.text.style.ForegroundColorSpan::class.java).single()
        assertEquals(0xFFC62828.toInt(), span.foregroundColor)
        assertEquals((Notifier.DEBIT_MARK + "- ₹ 3,296.23").length, title.getSpanEnd(span))
        assertEquals("To KAPIL DEV VY · Federal Bank X2684", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(listOf("Mark as read", "Balance", "Statement"), titles(n))
        assertNull(n.getLargeIcon())
    }

    @Test fun transactionCardColoursAmountAndShowsBalance() = runBlocking {
        db.messages().upsert(listOf(msg("sms:32", "FEDBNK", Tab.TRANSACTIONS, federal)))
        notifier.onIncoming("sms:32")
        val n = posted("sms:32")!!
        for (rv in listOf(n.contentView, n.bigContentView)) assertEquals(R.layout.notif_txn, rv!!.layoutId)
        val small = n.contentView!!.apply(context, android.widget.FrameLayout(context))
        val amount = small.findViewById<android.widget.TextView>(R.id.txn_amount)
        assertEquals("- ₹ 3,296.23", amount.text.toString())
        assertEquals(0xFFC62828.toInt(), amount.currentTextColor)
        assertEquals("Bal ₹ 4,903.33", text(small, R.id.txn_balance))
        assertEquals("To KAPIL DEV VY · Federal Bank X2684", text(small, R.id.txn_detail))
        assertEquals(android.view.View.GONE, small.findViewById<android.view.View>(R.id.txn_body).visibility)
        val big = n.bigContentView!!.apply(context, android.widget.FrameLayout(context))
        assertEquals(federal, text(big, R.id.txn_body))
        assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility)
    }

    @Test fun otpHidesCodeOnLockScreen() = runBlocking {
        db.messages().upsert(listOf(msg("sms:33", "HDFCBK", Tab.TRANSACTIONS, "123456 is your OTP", otp = "123456")))
        notifier.onIncoming("sms:33")
        val n = posted("sms:33")!!
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        val shown = n.publicVersion!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        assertEquals(true, shown.startsWith("OTP from "))
        assertEquals(false, shown.contains("123456"))
    }

    @Test fun otpShownOnLockScreenWhenToggleOff() = runBlocking {
        val open = Notifier(context, db, DisplayNames(SenderDirectory.bundled(), db, contacts), otpLockHidden = { false })
        db.messages().upsert(listOf(msg("sms:34", "HDFCBK", Tab.TRANSACTIONS, "123456 is your OTP", otp = "123456")))
        open.onIncoming("sms:34")
        val n = posted("sms:34")!!
        assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility)
        assertEquals(null, n.publicVersion)
    }

    @Test fun linkGetsOwnOpenLinkChipInPlaceOfSystemOne() = runBlocking {
        val body = "Dear Customer, your pack ends on 15/12/2026. Recharge at https://www.example.com/r1. Ignore if done."
        db.messages().upsert(listOf(msg("sms:40", "BSNLIN", Tab.TRANSACTIONS, body)))
        notifier.onIncoming("sms:40")
        val n = posted("sms:40")!!
        val link = n.actions.single { it.title.toString() == "Open example.com" }
        assertEquals(true, link.isContextual)
        assertEquals(false, n.allowSystemGeneratedContextualActions)
        val view = org.robolectric.Shadows.shadowOf(link.actionIntent).savedIntent
        assertEquals("https://www.example.com/r1", view.dataString)
    }

    @Test fun messageWithoutLinkKeepsSystemChips() = runBlocking {
        db.messages().upsert(listOf(msg("sms:41", "BSNLIN", Tab.TRANSACTIONS, "Your pack ends on 15/12/2026.")))
        notifier.onIncoming("sms:41")
        val n = posted("sms:41")!!
        assertEquals(false, titles(n).any { it.startsWith("Open ") })
        assertEquals(true, n.allowSystemGeneratedContextualActions)
    }

    @Test fun creditIsGreenWithPlus() = runBlocking {
        db.messages().upsert(listOf(msg("sms:31", "FEDBNK", Tab.TRANSACTIONS, "Credit Alert! Rs.1,23,456.00 credited to a/c XX1234 on 10-12-26")))
        notifier.onIncoming("sms:31")
        val n = posted("sms:31")!!
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)!!
        assertEquals(Notifier.CREDIT_MARK + "+ ₹ 1,23,456 CREDIT 🎉", title.toString())
        val span = (title as android.text.Spanned).getSpans(0, title.length, android.text.style.ForegroundColorSpan::class.java).single()
        assertEquals(0xFF2E7D32.toInt(), span.foregroundColor)
        assertEquals((Notifier.CREDIT_MARK + "+ ₹ 1,23,456").length, title.getSpanEnd(span))
        assertEquals("To Federal Bank X1234", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        val card = n.contentView!!.apply(context, android.widget.FrameLayout(context))
        val amount = card.findViewById<android.widget.TextView>(R.id.txn_amount)
        assertEquals("+ ₹ 1,23,456", amount.text.toString())
        assertEquals(0xFF2E7D32.toInt(), amount.currentTextColor)
        assertEquals(" CREDIT 🎉", text(card, R.id.txn_label))
    }

    @Test fun debitWithoutVendorSaysFromBank() = runBlocking {
        db.messages().upsert(listOf(msg("sms:34", "FEDBNK", Tab.TRANSACTIONS, "Debited Rs 10 from a/c X2684 on 10Dec26. Ref 1")))
        notifier.onIncoming("sms:34")
        assertEquals("From Federal Bank X2684", posted("sms:34")!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test fun creditWithPayerShowsFromPayerThenToBank() = runBlocking {
        db.messages().upsert(listOf(msg("sms:35", "FEDBNK", Tab.TRANSACTIONS, "Received Rs.300.00 in your Kotak Bank AC X5678 from vikas@paytm on 10-12-26.")))
        notifier.onIncoming("sms:35")
        assertEquals("From vikas · To Federal Bank X5678", posted("sms:35")!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test fun lineOmitsUnknownAccount() = runBlocking {
        db.messages().upsert(listOf(msg("sms:33", "FEDBNK", Tab.TRANSACTIONS, "Paid Rs.120 to CHAI POINT from Paytm Balance")))
        notifier.onIncoming("sms:33")
        assertEquals("To CHAI POINT · Federal Bank", posted("sms:33")!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test fun balanceActionRepostsWithBalanceFromNewestMatchingMessage() {
        runBlocking {
            db.messages().upsert(listOf(
                msg("sms:40", "FEDBNK", Tab.TRANSACTIONS, "Avl Bal Rs 9,999.00 in a/c X9999", date = 500L),
                msg("sms:41", "FEDBNK", Tab.TRANSACTIONS, federal, date = 1000L),
                msg("sms:42", "FEDBNK", Tab.TRANSACTIONS, "Your a/c X9999 balance is Rs 1.00", date = 2000L),
            ))
            notifier.onIncoming("sms:41")
        }
        balanceClick("sms:41", "FEDBNK")
        val n = posted("sms:41")!!
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(text, text.startsWith("Balance ₹ 4,903.33 as of "))
        assertEquals(Notifier.DEBIT_MARK + "- ₹ 3,296.23 DEBIT", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(listOf("Mark as read", "Balance", "Statement"), titles(n))
        val big = n.bigContentView!!.apply(context, android.widget.FrameLayout(context))
        assertTrue(text(big, R.id.txn_detail).startsWith("Balance ₹ 4,903.33 as of "))
        assertEquals(federal, text(big, R.id.txn_body))
        assertEquals(0xFFC62828.toInt(), big.findViewById<android.widget.TextView>(R.id.txn_amount).currentTextColor)
    }

    @Test fun balanceActionWithNoBalanceSaysUnavailable() {
        runBlocking {
            db.messages().upsert(listOf(msg("sms:43", "FEDBNK", Tab.TRANSACTIONS, "Debited Rs 10 from a/c X2684 to SHOP. Ref 1")))
            notifier.onIncoming("sms:43")
        }
        balanceClick("sms:43", "FEDBNK")
        assertEquals("Balance not available", posted("sms:43")!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test fun unparsedTransactionKeepsSenderTitle() = runBlocking {
        db.messages().upsert(listOf(msg("sms:32", "HDFCBK", Tab.TRANSACTIONS, "Your statement is ready. Avl Bal Rs 500")))
        notifier.onIncoming("sms:32")
        val n = posted("sms:32")!!
        assertEquals("HDFC Bank", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("Your statement is ready. Avl Bal Rs 500", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test fun promotionPostsOnSilentChannel() = runBlocking {
        db.messages().upsert(listOf(msg("sms:2", "SHOPCO", Tab.PROMOTIONS, "50% off today")))
        notifier.onIncoming("sms:2")
        assertEquals("promotions", posted("sms:2")!!.channelId)
        assertEquals(NotificationManager.IMPORTANCE_LOW, nm.getNotificationChannel("promotions").importance)
    }

    @Test fun promotionPostsNothingWhenSettingOff() = runBlocking {
        promos = false
        db.messages().upsert(listOf(msg("sms:20", "SHOPCO", Tab.PROMOTIONS, "50% off today")))
        notifier.onIncoming("sms:20")
        assertNull(posted("sms:20"))
    }

    @Test fun otpInPromotionTabStillPostsWhenSettingOff() = runBlocking {
        promos = false
        db.messages().upsert(listOf(msg("sms:21", "SHOPCO", Tab.PROMOTIONS, "123456 is your code", otp = "123456")))
        notifier.onIncoming("sms:21")
        assertEquals("otp", posted("sms:21")!!.channelId)
    }

    @Test fun blockedSenderPostsNothing() = runBlocking {
        db.userState().upsertPrefs(SenderPrefs("SPAMCO", blocked = true))
        db.messages().upsert(listOf(msg("sms:3", "SPAMCO", Tab.PROMOTIONS, "buy now")))
        notifier.onIncoming("sms:3")
        assertNull(posted("sms:3"))
    }

    @Test fun personalPostsOnPersonalChannelWithReplyAndMarkRead() = runBlocking {
        db.messages().upsert(listOf(msg("sms:4", "9876543210", Tab.PERSONAL, "hello", canReply = true)))
        notifier.onIncoming("sms:4")
        val n = posted("sms:4")!!
        assertEquals("personal", n.channelId)
        assertEquals(listOf("Reply", "Mark as read"), titles(n))
    }

    @Test fun unstoredMessageStillNotifies() = runBlocking {
        notifier.onIncomingUnstored(IncomingSms("9876543210", "hi there", 5L, 1))
        assertEquals("personal", posted("unstored:9876543210:5")!!.channelId)
    }

    @Test fun copyOtpActionPutsCodeOnClipboardAsSensitive() = runBlocking {
        db.messages().upsert(listOf(msg("sms:1", "HDFCBK", Tab.TRANSACTIONS, "123456 is your OTP", otp = "123456")))
        notifier.onIncoming("sms:1")
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(NotificationActionReceiver.ACTION_COPY_OTP)
            .putExtra(Notifier.EXTRA_SENDER_KEY, "HDFCBK")
            .putExtra(NotificationActionReceiver.EXTRA_UID, "sms:1")
            .putExtra(NotificationActionReceiver.EXTRA_OTP, "123456")
        withContext(Dispatchers.IO) { NotificationActionReceiver.handle(context, intent, db, com.octinix.sms.data.sync.MessageIndexer(db), store.source) }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("OTP copied", ShadowToast.getTextOfLatestToast())
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals("123456", clip.getItemAt(0).text.toString())
        assertEquals(true, clip.description.extras!!.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
        assertTrue(db.messages().byUid("sms:1")!!.read)
        assertNull(posted("sms:1"))
    }

    @Test fun replyActionSendsToSender() = runBlocking {
        org.robolectric.shadows.ShadowSubscriptionManager.setDefaultSmsSubscriptionId(3)
        shadowOf(context.getSystemService(android.telephony.SubscriptionManager::class.java)).setActiveSubscriptionInfos(
            org.robolectric.shadows.ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder().setId(3).setSimSlotIndex(0).buildSubscriptionInfo(),
        )
        db.messages().upsert(listOf(msg("sms:7", "9876543210", Tab.PERSONAL, "hello", canReply = true)))
        notifier.onIncoming("sms:7")
        val reply = posted("sms:7")!!.actions.first { it.title.toString() == "Reply" }
        assertTrue(reply.actionIntent.let { shadowOf(it).savedIntent.action } == NotificationActionReceiver.ACTION_REPLY)
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(NotificationActionReceiver.ACTION_REPLY)
            .putExtra(Notifier.EXTRA_SENDER_KEY, "9876543210")
        val results = android.os.Bundle().apply { putCharSequence(NotificationActionReceiver.KEY_REPLY, "on my way") }
        androidx.core.app.RemoteInput.addResultsToIntent(
            arrayOf(androidx.core.app.RemoteInput.Builder(NotificationActionReceiver.KEY_REPLY).build()), intent, results,
        )
        NotificationActionReceiver.handle(context, intent, db, com.octinix.sms.data.sync.MessageIndexer(db), store.source)
        val sent = shadowOf(android.telephony.SmsManager.getSmsManagerForSubscriptionId(3)).lastSentMultipartTextMessageParams!!
        assertEquals("9876543210", sent.destinationAddress)
        assertEquals(listOf("on my way"), sent.parts)
        assertEquals("on my way", store.rows.getValue(1L).getAsString("body"))
        assertTrue(db.messages().unreadBySender("9876543210").isEmpty())
        assertNull(posted("sms:7"))
    }

    @Test fun summaryChannelFollowsMostImportantChild() {
        val otp = NotificationChannels.idOf(com.octinix.sms.core.notify.Channel.OTP)
        val tx = NotificationChannels.idOf(com.octinix.sms.core.notify.Channel.TRANSACTIONS)
        val promo = NotificationChannels.idOf(com.octinix.sms.core.notify.Channel.PROMOTIONS)
        assertEquals(otp, MessageNotifications.summaryChannel(listOf(promo, tx, otp)))
        assertEquals(tx, MessageNotifications.summaryChannel(listOf(promo, tx)))
        assertEquals(promo, MessageNotifications.summaryChannel(listOf(promo)))
    }

    @Test fun summaryMarkAllReadMarksNotifiedAndClears() = runBlocking {
        db.messages().upsert(listOf(msg("sms:30", "HDFCBK", Tab.TRANSACTIONS, "a"), msg("sms:31", "SBIBNK", Tab.TRANSACTIONS, "b"), msg("sms:32", "ICICIB", Tab.TRANSACTIONS, "c")))
        notifier.onIncoming("sms:30")
        notifier.onIncoming("sms:31")
        val action = summary()!!.actions.single { it.title == "Mark all as read" }
        assertEquals(NotificationActionReceiver.ACTION_MARK_ALL_READ, shadowOf(action.actionIntent).savedIntent.action)
        val intent = Intent(context, NotificationActionReceiver::class.java).setAction(NotificationActionReceiver.ACTION_MARK_ALL_READ)
        NotificationActionReceiver.handle(context, intent, db, com.octinix.sms.data.sync.MessageIndexer(db), store.source)
        assertEquals(listOf("sms:32"), db.messages().unreadUidsInTab(Tab.TRANSACTIONS))
        assertNull(posted("sms:30"))
        assertNull(posted("sms:31"))
        assertNull(summary())
    }

    @Test fun markReadActionMarksOnlyThatMessage() = runBlocking {
        db.messages().upsert(listOf(msg("sms:5", "HDFCBK", Tab.TRANSACTIONS, "a"), msg("sms:6", "HDFCBK", Tab.TRANSACTIONS, "b")))
        notifier.onIncoming("sms:5")
        notifier.onIncoming("sms:6")
        markRead("sms:5", "HDFCBK")
        assertEquals(listOf("sms:6"), db.messages().unreadBySender("HDFCBK").map { it.uid })
        assertNull(posted("sms:5"))
        assertNotNull(posted("sms:6"))
        assertNotNull(summary())
    }

    @Test fun twoMessagesFromOneSenderPostTwoNotificationsAndOneSummary() = runBlocking {
        db.messages().upsert(
            listOf(
                msg("sms:5", "HDFCBK", Tab.TRANSACTIONS, "Alert one", date = 1000L),
                msg("sms:6", "HDFCBK", Tab.TRANSACTIONS, "Alert two", date = 2000L),
            ),
        )
        notifier.onIncoming("sms:5")
        notifier.onIncoming("sms:6")
        assertEquals(2, messageCount())
        val first = posted("sms:5")!!
        assertEquals("Alert one", first.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals("Alert one", first.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString())
        assertEquals(1000L, first.`when`)
        assertEquals(MessageNotifications.GROUP_KEY, first.group)
        val s = summary()!!
        assertTrue(s.flags and Notification.FLAG_GROUP_SUMMARY != 0)
        assertEquals(MessageNotifications.GROUP_KEY, s.group)
        assertEquals("2 new messages", s.extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT).toString())
        assertEquals(2, nm.activeNotifications.size - 1)
    }

    @Test fun openingConversationCancelsAllOfThatSendersNotificationsAndSummary() = runBlocking {
        db.messages().upsert(
            listOf(msg("sms:5", "HDFCBK", Tab.TRANSACTIONS, "a"), msg("sms:6", "HDFCBK", Tab.TRANSACTIONS, "b"), msg("sms:8", "AXISBK", Tab.TRANSACTIONS, "c")),
        )
        listOf("sms:5", "sms:6", "sms:8").forEach { notifier.onIncoming(it) }
        notifier.cancel("HDFCBK")
        assertNull(posted("sms:5"))
        assertNull(posted("sms:6"))
        assertNotNull(posted("sms:8"))
        assertNotNull(summary())
        notifier.cancel("AXISBK")
        assertEquals(0, nm.activeNotifications.size)
        assertNull(summary())
    }

    @Test fun otpActionsStayOnTheOtpNotification() = runBlocking {
        db.messages().upsert(
            listOf(
                msg("sms:1", "HDFCBK", Tab.TRANSACTIONS, "123456 is your OTP", otp = "123456"),
                msg("sms:2", "HDFCBK", Tab.TRANSACTIONS, "Rs 5 debited"),
            ),
        )
        notifier.onIncoming("sms:1")
        notifier.onIncoming("sms:2")
        assertNotNull(otpCard(posted("sms:1")!!))
        assertNull(otpCard(posted("sms:2")!!))
    }

    @Test fun cancellingTheLastChildCancelsSummaryAndNothingReposts() = runBlocking {
        db.messages().upsert(listOf(msg("sms:5", "HDFCBK", Tab.TRANSACTIONS, "a"), msg("sms:6", "HDFCBK", Tab.TRANSACTIONS, "b")))
        notifier.onIncoming("sms:5")
        notifier.onIncoming("sms:6")
        MessageNotifications.cancelMessages(context, listOf("sms:5"))
        assertEquals("1 new message", summary()!!.extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT).toString())
        MessageNotifications.cancelMessages(context, listOf("sms:6"))
        assertNull(summary())
        assertEquals(0, nm.activeNotifications.size)
    }

    @Test fun markReadOnAMessageThatWasNeverStoredStillCancelsItsNotification() = runBlocking {
        notifier.onIncomingUnstored(IncomingSms("9876543210", "hi there", 5L, 1))
        val uid = "unstored:9876543210:5"
        assertNotNull(posted(uid))
        markRead(uid, "9876543210")
        assertNull(posted(uid))
        assertEquals(0, nm.activeNotifications.size)
    }

    @Test fun summarySafetyNetDropsSwipedEntriesOnlyAfterTheGraceWindow() = runBlocking {
        var now = 100_000L
        MessageNotifications.nowMs = { now }
        db.messages().upsert(listOf(
            msg("sms:5", "HDFCBK", Tab.TRANSACTIONS, "a"), msg("sms:6", "HDFCBK", Tab.TRANSACTIONS, "b"),
            msg("sms:7", "HDFCBK", Tab.TRANSACTIONS, "c"), msg("sms:8", "HDFCBK", Tab.TRANSACTIONS, "d"),
        ))
        notifier.onIncoming("sms:5")
        notifier.onIncoming("sms:6")
        // The system drops sms:5 without our delete intent reaching us.
        nm.cancel(MessageNotifications.tagOf("sms:5"), MessageNotifications.idOf("sms:5"))
        now += MessageNotifications.RECENT_MS - 1
        notifier.onIncoming("sms:7")
        assertEquals("3 new messages", summary()!!.extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT).toString())
        now += 2
        notifier.onIncoming("sms:8")
        assertEquals("3 new messages", summary()!!.extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT).toString())
        assertEquals(3, messageCount())
    }

    @Test fun dismissingChildrenViaDeleteIntentUpdatesAndRemovesSummary() = runBlocking {
        db.messages().upsert(listOf(msg("sms:5", "HDFCBK", Tab.TRANSACTIONS, "a"), msg("sms:6", "HDFCBK", Tab.TRANSACTIONS, "b")))
        notifier.onIncoming("sms:5")
        notifier.onIncoming("sms:6")
        val delete = posted("sms:5")!!.deleteIntent
        assertEquals(NotificationActionReceiver.ACTION_DISMISSED, shadowOf(delete).savedIntent.action)
        fun swipe(uid: String) {
            // The system removes the child, then fires its delete intent.
            nm.cancel(MessageNotifications.tagOf(uid), MessageNotifications.idOf(uid))
            runBlocking {
                NotificationActionReceiver.handle(
                    context,
                    Intent(context, NotificationActionReceiver::class.java).setAction(NotificationActionReceiver.ACTION_DISMISSED)
                        .putExtra(Notifier.EXTRA_SENDER_KEY, "HDFCBK").putExtra(NotificationActionReceiver.EXTRA_UID, uid),
                    db, com.octinix.sms.data.sync.MessageIndexer(db), store.source,
                )
            }
        }
        swipe("sms:5")
        assertEquals("1 new message", summary()!!.extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT).toString())
        swipe("sms:6")
        assertNull(summary())
        assertEquals(0, nm.activeNotifications.size)
        assertTrue(db.messages().unreadBySender("HDFCBK").size == 2)
    }

    @Test fun deletingAMessageCancelsItsNotification() = runBlocking {
        db.messages().upsert(listOf(msg("sms:5", "HDFCBK", Tab.TRANSACTIONS, "a")))
        notifier.onIncoming("sms:5")
        com.octinix.sms.data.MessageActions(context, db).delete(listOf("sms:5"))
        assertNull(posted("sms:5"))
        assertNull(summary())
    }

    @Test fun savedContactNameIsTheTitle() = runBlocking {
        contacts.byNumber["9415226838"] = Contact("Asha Rao", "9415226838", null)
        db.messages().upsert(listOf(msg("sms:9", "9415226838", Tab.PERSONAL, "hi", canReply = true)))
        notifier.onIncoming("sms:9")
        assertEquals("Asha Rao", posted("sms:9")!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
    }

    @Test fun unknownPersonTitleIsFormattedNumber() = runBlocking {
        db.messages().upsert(listOf(msg("sms:9", "9415226838", Tab.PERSONAL, "hi", canReply = true)))
        notifier.onIncoming("sms:9")
        assertEquals("+91 94152 26838", posted("sms:9")!!.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
    }
}
