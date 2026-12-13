package com.octinix.sms.notify

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.MainActivity
import com.octinix.sms.R
import com.octinix.sms.contacts.Contact
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.finance.Instrument
import com.octinix.sms.core.finance.InstrumentType
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MsgKind
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class FastagNotifierTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val nm = context.getSystemService(NotificationManager::class.java)
    private lateinit var db: AppDatabase
    private lateinit var notifier: Notifier
    private val store = com.octinix.sms.telephony.RowStoreProvider()
    private val contacts = object : ContactsRepository {
        override suspend fun lookup(number: String): Contact? = null
        override suspend fun search(query: String): List<Contact> = emptyList()
    }
    private val amber = 0xFFB26A00.toInt()
    private val red = 0xFFC62828.toInt()

    @Before fun setUp() {
        MessageNotifications.resetForTest()
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("sms", store)
        db = AppDatabase.create(context, inMemory = true)
        notifier = Notifier(context, db, DisplayNames(SenderDirectory.bundled(), db, contacts), fastagLowBalance = { 200 }) { true }
    }

    @After fun tearDown() = db.close()

    private fun at(h: Int, m: Int) = LocalDateTime.of(2026, 10, 25, h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun msg(uid: String, body: String, date: Long) = MessageEntity(
        uid = uid, kind = MsgKind.SMS, systemId = uid.removePrefix("sms:").toLong(), senderKey = "FEDBNK",
        senderKind = SenderKind.BUSINESS, canReply = false, address = "FEDBNK", box = 1, date = date, body = body,
        autoTab = Tab.TRANSACTIONS, tab = Tab.TRANSACTIONS, protectedMask = 0, otp = null, read = false, subId = 1,
        hasAttachment = false,
    )

    private fun toll(amount: String, bal: String?, plaza: String = "Kheri Plaza KM 214") =
        "Rs.$amount paid for $plaza on 25-Oct-2026 21:29:26 for MH12XY0001 via Federal Bank FASTag." + (bal?.let { " Bal Rs.$it" } ?: "")

    private val pass = "Your vehicle MH12XY0001 crossed Rampur Toll Plaza on 25-Oct-2026 at 12:36:57 under your Annual Pass."
    private val recharge = "Your Federal Bank FASTag is credited with Rs.200 on 25-10-2026 through BBPS. Avl. Bal is 600"

    private fun post(uid: String, body: String, date: Long): Notification {
        runBlocking {
            db.messages().upsert(listOf(msg(uid, body, date)))
            notifier.onIncoming(uid)
        }
        return nm.activeNotifications.filter { it.tag?.startsWith("msg:fastag") == true }.maxByOrNull { it.postTime }!!.notification
    }

    private fun small(n: Notification) = n.contentView!!.apply(context, FrameLayout(context))
    private fun big(n: Notification) = n.bigContentView!!.apply(context, FrameLayout(context))
    private fun tv(v: View, id: Int) = v.findViewById<TextView>(id)
    private fun fastagNotifications() = nm.activeNotifications.filter { it.tag?.startsWith("msg:fastag") == true }
    private fun title(n: Notification) = n.extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    @Test fun tollCardRedWithBalance() {
        val n = post("sms:1", toll("460", "1140"), at(21, 29))
        assertEquals("transactions", n.channelId)
        val v = small(n)
        assertEquals("- ₹ 460", tv(v, R.id.txn_amount).text.toString())
        assertEquals(red, tv(v, R.id.txn_amount).currentTextColor)
        assertEquals(" TOLL", tv(v, R.id.txn_label).text.toString())
        assertEquals("Bal ₹ 1,140", tv(v, R.id.txn_balance).text.toString())
        assertEquals("Kheri Plaza KM 214 · MH12XY0001", tv(v, R.id.txn_detail).text.toString())
        assertEquals(View.GONE, v.findViewById<View>(R.id.txn_alert).visibility)
        assertEquals(Notifier.DEBIT_MARK + "- ₹ 460 TOLL", title(n))
        assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility)
        assertEquals(toll("460", "1140"), tv(big(n), R.id.txn_body).text.toString())
    }

    @Test fun passCrossingIsSilent() {
        val n = post("sms:2", pass, at(12, 36))
        val v = small(n)
        assertEquals("Toll crossed · Annual Pass", title(n))
        assertEquals("Toll crossed · Annual Pass", tv(v, R.id.txn_prefix).text.toString())
        assertEquals(View.GONE, v.findViewById<View>(R.id.txn_amount).visibility)
        assertEquals("Rampur Toll Plaza · MH12XY0001", tv(v, R.id.txn_detail).text.toString())
        assertEquals(Notification.GROUP_ALERT_SUMMARY, n.groupAlertBehavior)
    }

    @Test fun rechargeGreen() {
        val n = post("sms:3", recharge, at(10, 0))
        val v = small(n)
        assertEquals("+ ₹ 200", tv(v, R.id.txn_amount).text.toString())
        assertEquals(context.getColor(R.color.txn_credit), tv(v, R.id.txn_amount).currentTextColor)
        assertEquals(" RECHARGE", tv(v, R.id.txn_label).text.toString())
        assertEquals("Federal Bank", tv(v, R.id.txn_detail).text.toString())
        assertEquals("Bal ₹ 600", tv(v, R.id.txn_balance).text.toString())
        assertEquals(Notification.GROUP_ALERT_CHILDREN, n.groupAlertBehavior)
        assertEquals(listOf("Mark as read", "Statement"), n.actions.map { it.title.toString() })
    }

    @Test fun lowBalanceAmberLineUnderThreshold() {
        val n = post("sms:4", toll("460", "140"), at(21, 29))
        val alert = tv(small(n), R.id.txn_alert)
        assertEquals(View.VISIBLE, alert.visibility)
        assertEquals("Low balance ₹ 140 · Recharge before the next toll", alert.text.toString())
        assertEquals(amber, alert.currentTextColor)
        assertNotEquals(red, alert.currentTextColor)
        assertEquals(View.VISIBLE, tv(big(n), R.id.txn_alert).visibility)
    }

    @Test fun noLowBalanceAtThreshold() {
        val n = post("sms:5", toll("460", "200"), at(21, 29))
        assertEquals(View.GONE, small(n).findViewById<View>(R.id.txn_alert).visibility)
    }

    @Test fun secondTollSameDayUpdatesOneNotification() {
        val first = post("sms:6", toll("460", "1140"), at(9, 0))
        assertEquals(Notifier.DEBIT_MARK + "- ₹ 460 TOLL", title(first))
        val second = post("sms:7", toll("460", "680", "Rampur Toll Plaza"), at(21, 29))
        val all = fastagNotifications()
        assertEquals(1, all.size)
        assertEquals(Notifier.DEBIT_MARK + "2 tolls today · - ₹ 920", title(second))
        val v = small(second)
        assertEquals("2 tolls today · ", tv(v, R.id.txn_prefix).text.toString())
        assertEquals("- ₹ 920", tv(v, R.id.txn_amount).text.toString())
        assertEquals(red, tv(v, R.id.txn_amount).currentTextColor)
        val body = tv(big(second), R.id.txn_body).text.toString()
        assertEquals(
            "09:00  Kheri Plaza KM 214  - ₹ 460\n21:29  Rampur Toll Plaza  - ₹ 460\nMH12XY0001 · Balance ₹ 680",
            body,
        )
        assertTrue(all.single().tag.startsWith("msg:fastag"))
    }

    @Test fun tollWithoutBalanceOrVehicle() {
        val n = post("sms:8", "Rs.95 paid for Sitapur Toll Plaza on 25-Oct-2026 21:29:26 via FASTag.", at(21, 29))
        val v = small(n)
        assertEquals(View.GONE, v.findViewById<View>(R.id.txn_balance).visibility)
        assertEquals("Sitapur Toll Plaza", tv(v, R.id.txn_detail).text.toString())
        assertFalse(title(n).contains("null"))
        assertFalse(tv(v, R.id.txn_detail).text.contains("null"))
        assertEquals(View.GONE, v.findViewById<View>(R.id.txn_alert).visibility)
    }

    @Test fun actionsPresent() {
        val n = post("sms:9", toll("460", "1140"), at(21, 29))
        assertEquals(listOf("Mark as read", "Today's tolls", "Statement"), n.actions.map { it.title.toString() })
        val today = shadowOf(n.actions[1].actionIntent).savedIntent
        assertEquals(MainActivity::class.java.name, today.component!!.className)
        assertEquals("MH12XY0001", today.getStringExtra(FastagCard.EXTRA_VEHICLE))
        assertTrue(today.getBooleanExtra(FastagCard.EXTRA_TODAY, false))
        assertTrue(today.getBooleanExtra(FastagCard.EXTRA_OPEN, false))
        val statement = shadowOf(n.actions[2].actionIntent).savedIntent
        assertFalse(statement.getBooleanExtra(FastagCard.EXTRA_TODAY, true))
        assertEquals("MH12XY0001", statement.getStringExtra(FastagCard.EXTRA_VEHICLE))
        assertNull(statement.getStringExtra(Notifier.EXTRA_SENDER_KEY))
    }

    @Test fun markReadMarksAllOfTodaysMessages() = runBlocking {
        post("sms:10", toll("460", "1140"), at(9, 0))
        val n = post("sms:11", toll("460", "680"), at(21, 29))
        db.messages().upsert(listOf(msg("sms:12", "Older toll", at(9, 0) - 3 * 86_400_000L)))
        val intent = shadowOf(n.actions[0].actionIntent).savedIntent
        assertEquals(NotificationActionReceiver.ACTION_MARK_FASTAG_READ, intent.action)
        NotificationActionReceiver.handle(context, intent, db, com.octinix.sms.data.sync.MessageIndexer(db), store.source)
        assertTrue(db.messages().byUid("sms:10")!!.read)
        assertTrue(db.messages().byUid("sms:11")!!.read)
        assertFalse(db.messages().byUid("sms:12")!!.read)
        assertEquals(0, fastagNotifications().size)
    }

    @Test fun routeResolvesInstrumentByVehicle() {
        fun inst(key: String, type: InstrumentType) = Instrument(key, type, "Federal Bank", null, null, null, null, null, emptyList())
        val list = listOf(
            inst("account|Federal Bank|1234", InstrumentType.ACCOUNT),
            inst("fastag|Federal Bank|MH12XY0001", InstrumentType.FASTAG),
            inst("fastag|Federal Bank|MH14AB0002", InstrumentType.FASTAG),
        )
        assertEquals(
            com.octinix.sms.ui.Routes.financeDetail("fastag|Federal Bank|MH14AB0002", true),
            FastagCard.route(list, "MH14AB0002", true),
        )
        assertEquals(
            com.octinix.sms.ui.Routes.financeDetail("fastag|Federal Bank|MH12XY0001", false),
            FastagCard.route(list, null, false),
        )
        assertEquals(com.octinix.sms.ui.Routes.FINANCE, FastagCard.route(list.take(1), null, true))
    }

    @Test fun lowBalanceHasOwnTitleAndIsNotATrip() {
        post("sms:20", toll("460", "1140"), at(9, 0))
        val n = post("sms:21", "Your Federal Bank FASTag balance is low. Bal Rs.140.0. Please recharge.", at(21, 29))
        val v = small(n)
        assertEquals("Low FASTag balance", title(n))
        assertEquals("Bal ₹ 140", tv(v, R.id.txn_balance).text.toString())
        assertEquals(View.GONE, v.findViewById<View>(R.id.txn_amount).visibility)
        assertFalse(title(n).contains("toll", ignoreCase = true))
        post("sms:22", toll("460", "680", "Rampur Toll Plaza"), at(22, 0))
        val titles = fastagNotifications().map { title(it.notification) }
        assertTrue(titles.toString(), titles.contains(Notifier.DEBIT_MARK + "2 tolls today · - ₹ 920"))
    }
}
