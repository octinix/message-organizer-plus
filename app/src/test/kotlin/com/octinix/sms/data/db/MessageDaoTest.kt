package com.octinix.sms.data.db

import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.SenderKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MessageDaoTest {
    private lateinit var db: AppDatabase
    private val dao get() = db.messages()

    @Before fun setUp() {
        db = AppDatabase.create(ApplicationProvider.getApplicationContext(), inMemory = true)
    }

    @After fun tearDown() = db.close()

    private var next = 1L

    private fun msg(
        key: String,
        tab: Tab,
        date: Long,
        body: String = "hello",
        address: String = key,
        read: Boolean = false,
    ): MessageEntity {
        val id = next++
        return MessageEntity(
            uid = "sms:$id", kind = MsgKind.SMS, systemId = id, senderKey = key,
            senderKind = SenderKind.BUSINESS, canReply = false, address = address, box = 1,
            date = date, body = body, autoTab = tab, tab = tab, protectedMask = 0, otp = null,
            read = read, subId = -1, hasAttachment = false,
        )
    }

    @Test fun sixIdfcHeadersMakeOneConversation() = runBlocking {
        val addrs = listOf("AD-IDFCFB-S", "AX-IDFCFB-S", "VM-IDFCFB-T", "VK-IDFCFB-P", "JD-IDFCFB-G", "CP-IDFCFB-S")
        dao.upsert(addrs.mapIndexed { i, a -> msg("IDFCFB", Tab.TRANSACTIONS, 100L + i, "txn $i", a) })
        val rows = dao.conversations(Tab.TRANSACTIONS).first()
        assertEquals(1, rows.size)
        assertEquals(6, rows[0].unread)
        assertEquals("txn 5", rows[0].preview)
        assertEquals(105L, rows[0].lastDate)
        assertEquals("CP-IDFCFB-S", rows[0].lastAddress)
    }

    @Test fun conversationAppearsInEachTabItHasMessagesIn() = runBlocking {
        dao.upsert(
            listOf(
                msg("IRCTCI", Tab.PROMOTIONS, 200, "offer"),
                msg("IRCTCI", Tab.TRANSACTIONS, 100, "ticket booked"),
            ),
        )
        val promo = dao.conversations(Tab.PROMOTIONS).first()
        val txn = dao.conversations(Tab.TRANSACTIONS).first()
        assertEquals("offer", promo.single().preview)
        assertEquals("ticket booked", txn.single().preview)
    }

    @Test fun blockedSenderHiddenFromTabsShownInBlocked() = runBlocking {
        dao.upsert(listOf(msg("SPAM", Tab.PROMOTIONS, 1), msg("BANK", Tab.PROMOTIONS, 2)))
        db.userState().upsertPrefs(SenderPrefs("SPAM", blocked = true))
        assertEquals(listOf("BANK"), dao.conversations(Tab.PROMOTIONS).first().map { it.senderKey })
        assertEquals(listOf("SPAM"), dao.blockedConversations().first().map { it.senderKey })
        assertEquals(1, dao.unreadByTab().first()[Tab.PROMOTIONS])
    }

    @Test fun unreadByTabCountsPerTab() = runBlocking {
        dao.upsert(
            listOf(
                msg("A", Tab.PERSONAL, 1), msg("A", Tab.PERSONAL, 2, read = true),
                msg("B", Tab.TRANSACTIONS, 3), msg("C", Tab.TRANSACTIONS, 4),
            ),
        )
        val m = dao.unreadByTab().first()
        assertEquals(1, m[Tab.PERSONAL])
        assertEquals(2, m[Tab.TRANSACTIONS])
        assertTrue(Tab.PROMOTIONS !in m)
    }

    @Test fun messagesFilteredByTabOrAll() = runBlocking {
        dao.upsert(
            listOf(
                msg("X", Tab.PROMOTIONS, 20, "later"),
                msg("X", Tab.TRANSACTIONS, 10, "earlier"),
            ),
        )
        assertEquals(listOf("earlier", "later"), dao.messages("X", null).first().map { it.body })
        assertEquals(listOf("later"), dao.messages("X", Tab.PROMOTIONS).first().map { it.body })
    }

    @Test fun searchFindsWordPrefix() = runBlocking {
        dao.upsert(listOf(msg("A", Tab.TRANSACTIONS, 1, "Rs 500 debited from a/c"), msg("B", Tab.PERSONAL, 2, "lunch?")))
        assertEquals(listOf("A"), dao.search("debit").first().map { it.senderKey })
        assertTrue(dao.search("\"").first().isEmpty())
    }

    @Test fun userStateSurvivesIndexDelete() = runBlocking {
        val m = msg("A", Tab.PERSONAL, 1)
        dao.upsert(listOf(m))
        db.userState().upsertFlags(MessageFlags(m.uid, starred = true))
        dao.deleteByUids(dao.allUids())
        assertTrue(db.userState().flags(m.uid)!!.starred)
    }
}
