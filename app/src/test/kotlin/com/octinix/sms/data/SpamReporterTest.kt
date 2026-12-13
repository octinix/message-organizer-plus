package com.octinix.sms.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.core.text.REPORT_WINDOW_MS
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.telephony.Sim
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SpamReporterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private val now = 1_800_000_000_000L
    private val sent = mutableListOf<Triple<String, String, Int>>()
    private val blocked = mutableListOf<String>()
    private var active = listOf(Sim(2, "Airtel", 0), Sim(5, "Jio", 1))
    private lateinit var reporter: SpamReporter
    private var next = 1L

    @Before fun setUp() {
        db = AppDatabase.create(context, inMemory = true)
        reporter = SpamReporter(
            db.messages(), { active }, { 5 },
            { a, t, s -> sent += Triple(a, t, s) }, { blocked += it }, { now }, ZoneId.of("Asia/Kolkata"),
        )
    }

    @After fun tearDown() = db.close()

    private fun msg(key: String, date: Long, box: Int = 1, subId: Int = 2, body: String = "spam"): MessageEntity {
        val id = next++
        return MessageEntity(
            uid = "sms:$id", kind = MsgKind.SMS, systemId = id, senderKey = key,
            senderKind = SenderKind.BUSINESS, canReply = false, address = key, box = box,
            date = date, body = body, autoTab = Tab.PROMOTIONS, tab = Tab.PROMOTIONS, protectedMask = 0, otp = null,
            read = true, subId = subId, hasAttachment = false,
        )
    }

    @Test fun buildsReportOnReceivingSim() = runBlocking {
        val m = msg("VM-ABCSHP-P", now - 1000)
        db.messages().upsert(listOf(m))
        val r = reporter.forMessage(m.uid)!!
        assertEquals(2, r.subId)
        assertEquals("Airtel", r.simLabel)
        assertEquals("VM-ABCSHP-P", r.senderKey)
        assertEquals(true, r.text.startsWith("spam, VM-ABCSHP-P, "))
    }

    @Test fun fallsBackToDefaultSim() = runBlocking {
        val m = msg("X", now - 1000, subId = 9)
        db.messages().upsert(listOf(m))
        val r = reporter.forMessage(m.uid)!!
        assertEquals(5, r.subId)
        assertEquals("Jio", r.simLabel)
    }

    @Test fun oldOrSentGivesNull() = runBlocking {
        val old = msg("X", now - 8 * 24 * 60 * 60_000L)
        val out = msg("X", now - 3_600_000L, box = 2)
        db.messages().upsert(listOf(old, out))
        assertNull(reporter.forMessage(old.uid))
        assertNull(reporter.forMessage(out.uid))
        assertNull(reporter.forMessage("gone"))
    }

    @Test fun inboxPicksNewestReceived() = runBlocking {
        db.messages().upsert(
            listOf(
                msg("A", now - 3 * 3_600_000L, body = "older"),
                msg("A", now - 2 * 3_600_000L, body = "newer"),
                msg("A", now - 3_600_000L, box = 2, body = "mine"),
                msg("B", now - 3_600_000L, box = 2),
            ),
        )
        assertEquals(true, reporter.forSender("A")!!.text.startsWith("newer, A, "))
        assertNull(reporter.forSender("B"))
        assertNull(reporter.forSender("none"))
        assertEquals(7 * 24 * 60 * 60_000L, REPORT_WINDOW_MS)
    }

    @Test fun sendsTo1909AndBlocksOnlyWhenAsked() = runBlocking {
        val r = SpamReport("t", 2, "Airtel", "K")
        reporter.send(r, false)
        assertEquals(listOf(Triple("1909", "t", 2)), sent)
        assertEquals(emptyList<String>(), blocked)
        reporter.send(r, true)
        assertEquals(listOf("K"), blocked)
    }
}
