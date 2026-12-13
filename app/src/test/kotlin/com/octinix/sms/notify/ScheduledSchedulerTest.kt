package com.octinix.sms.notify

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.data.ScheduledRepository
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.ScheduledMessage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
class ScheduledSchedulerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var scheduler: ScheduledScheduler
    private lateinit var repo: ScheduledRepository
    private val sent = mutableListOf<ScheduledMessage>()
    private val missed = mutableListOf<ScheduledMessage>()
    private var now = T0
    private var simPresent = true
    private var inService = true

    private val notices = object : ScheduledNotices {
        override fun post(m: ScheduledMessage) { missed += m }
        override fun cancel(id: Long) {}
    }

    @Before fun setUp() {
        db = AppDatabase.create(context, inMemory = true)
        scheduler = ScheduledScheduler(
            context, db.scheduled(), { sent += it }, notices, { simPresent }, { inService }, { now },
        )
        repo = ScheduledRepository(db.scheduled(), scheduler, { sent += it }, { now })
    }

    @After fun tearDown() = db.close()

    private fun nextAlarm(): Long? =
        shadowOf(context.getSystemService(AlarmManager::class.java)).nextScheduledAlarm?.triggerAtTime

    private fun row(sendAt: Long, subId: Int = 1) =
        ScheduledMessage(address = "9876543210", body = "hi $sendAt", subId = subId, sendAt = sendAt, createdAt = T0 - 1, state = "WAITING")

    private fun add(vararg times: Long) = runBlocking { times.forEach { db.scheduled().insert(row(it)) } }

    @Test fun decideTable() {
        assertEquals(Outcome.WAIT, decide(T0 - 1, T0, true, true))
        assertEquals(Outcome.SEND, decide(T0, T0, true, true))
        assertEquals(Outcome.SEND, decide(T0 + SCHEDULE_GRACE_MS, T0, true, true))
        assertEquals(Outcome.MISS, decide(T0 + SCHEDULE_GRACE_MS + 1, T0, true, true))
        assertEquals(Outcome.MISS, decide(T0, T0, false, true))
        assertEquals(Outcome.MISS, decide(T0, T0, true, false))
    }

    @Test fun fireHandlesAllDueAndRearmsNext() = runBlocking {
        add(T0, T0, T0 + HOUR)
        scheduler.fire(T0)
        assertEquals(2, sent.size)
        assertEquals(listOf(T0 + HOUR), db.scheduled().allOnce().map { it.sendAt })
        assertEquals(T0 + HOUR, nextAlarm())
    }

    @Test fun bootAfterWindowMarksMissed() = runBlocking {
        add(T0)
        scheduler.fire(T0 + 11 * 60_000L)
        assertTrue(sent.isEmpty())
        assertEquals("MISSED", db.scheduled().allOnce().single().state)
        assertEquals(1, missed.size)
        assertEquals(T0, missed.single().sendAt)
        assertNull(nextAlarm())
    }

    @Test fun missedWhenSimGone() = runBlocking {
        add(T0)
        simPresent = false
        scheduler.fire(T0)
        assertTrue(sent.isEmpty())
        assertEquals("MISSED", db.scheduled().allOnce().single().state)
    }

    @Test fun editMovesAlarm() = runBlocking {
        val id = repo.schedule("9876543210", "hi", 1, T0 + HOUR)
        assertEquals(T0 + HOUR, nextAlarm())
        repo.edit(id, "hello", T0 + 2 * HOUR)
        assertEquals(T0 + 2 * HOUR, nextAlarm())
        assertEquals("hello", db.scheduled().byId(id)!!.body)
    }

    @Test fun editBringsMissedBackToWaiting() = runBlocking {
        val id = db.scheduled().insert(row(T0 - HOUR).copy(state = "MISSED"))
        repo.edit(id, "again", T0 + HOUR)
        assertEquals("WAITING", db.scheduled().byId(id)!!.state)
        assertEquals(T0 + HOUR, nextAlarm())
    }

    @Test fun cancelledRowNeverSends() = runBlocking {
        val id = repo.schedule("9876543210", "hi", 1, T0 + HOUR)
        repo.cancel(id)
        scheduler.fire(T0 + HOUR)
        assertTrue(sent.isEmpty())
        assertNull(nextAlarm())
        assertTrue(db.scheduled().all().first().isEmpty())
    }

    @Test fun sendNowIgnoresWindowAndDeletes() = runBlocking {
        val id = db.scheduled().insert(row(T0 - HOUR).copy(state = "MISSED"))
        repo.sendNow(id)
        assertEquals(1, sent.size)
        assertTrue(db.scheduled().allOnce().isEmpty())
    }

    @Test fun forAddressFiltersRows() = runBlocking {
        add(T0 + 1)
        db.scheduled().insert(row(T0 + 2).copy(address = "111"))
        assertEquals(1, db.scheduled().forAddress("111").first().size)
    }

    private companion object {
        const val T0 = 1_800_000_000_000L
        const val HOUR = 3_600_000L
    }
}
