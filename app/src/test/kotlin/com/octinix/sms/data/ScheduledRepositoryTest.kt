package com.octinix.sms.data

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.ScheduledMessage
import com.octinix.sms.notify.ScheduledNotices
import com.octinix.sms.notify.ScheduledScheduler
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScheduledRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var repo: ScheduledRepository
    private val missed = mutableListOf<ScheduledMessage>()
    private val now = 1_800_000_000_000L

    @Before fun setUp() {
        db = AppDatabase.create(context, inMemory = true)
        val notices = object : ScheduledNotices {
            override fun post(m: ScheduledMessage) { missed += m }
            override fun cancel(id: Long) {}
        }
        val scheduler = ScheduledScheduler(context, db.scheduled(), {}, notices, { true }, { true }, { now })
        repo = ScheduledRepository(db.scheduled(), scheduler, {}, { now })
    }

    @After fun tearDown() = db.close()

    @Test fun scheduleRefusesPast() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.schedule("1", "x", 1, now) }
        }
    }

    @Test fun restorePastRowIsMissed() = runBlocking {
        val past = ScheduledMessage(address = "1", body = "old", subId = 1, sendAt = now - 3_600_000L, createdAt = 1, state = "WAITING")
        val future = past.copy(body = "new", sendAt = now + 3_600_000L)
        repo.importRows(listOf(past, future))
        val rows = db.scheduled().allOnce().associateBy { it.body }
        assertEquals("MISSED", rows.getValue("old").state)
        assertEquals("WAITING", rows.getValue("new").state)
        assertEquals(listOf("old"), missed.map { it.body })
        val alarm = shadowOf(context.getSystemService(AlarmManager::class.java)).nextScheduledAlarm
        assertEquals(now + 3_600_000L, alarm!!.triggerAtTime)
    }

    @Test fun importingTwiceDoesNotDuplicate() = runBlocking {
        val r = ScheduledMessage(address = "1", body = "x", subId = 1, sendAt = now + 1000, createdAt = 1, state = "WAITING")
        repo.importRows(listOf(r))
        repo.importRows(listOf(r))
        assertEquals(1, db.scheduled().allOnce().size)
    }
}
