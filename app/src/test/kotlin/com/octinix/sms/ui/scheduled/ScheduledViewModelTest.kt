package com.octinix.sms.ui.scheduled

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.ScheduledRepository
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.ScheduledMessage
import com.octinix.sms.notify.ScheduledNotices
import com.octinix.sms.notify.ScheduledScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScheduledViewModelTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = 1_800_000_000_000L
    private lateinit var db: AppDatabase
    private lateinit var repo: ScheduledRepository
    private lateinit var scope: CoroutineScope
    private val sent = mutableListOf<ScheduledMessage>()

    @Before fun setUp() {
        db = AppDatabase.create(context, inMemory = true)
        scope = CoroutineScope(Dispatchers.Default)
        val notices = object : ScheduledNotices {
            override fun post(m: ScheduledMessage) {}
            override fun cancel(id: Long) {}
        }
        val scheduler = ScheduledScheduler(context, db.scheduled(), {}, notices, { true }, { true }, { now })
        repo = ScheduledRepository(db.scheduled(), scheduler, { sent += it }, { now })
    }

    @After fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun vm() = ScheduledViewModel(repo, DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None), scope, { now })

    private fun rows(vm: ScheduledViewModel, n: Int) =
        runBlocking { withTimeout(10_000) { vm.rows.first { it.size == n } } }

    @Test fun listsSoonestFirstIncludingMissed() = runBlocking {
        repo.schedule("9876543210", "later", 1, now + 7_200_000)
        repo.schedule("9876543211", "sooner", 1, now + 3_600_000)
        db.scheduled().insert(ScheduledMessage(address = "9876543212", body = "gone", subId = 1, sendAt = now - 1000, createdAt = 1, state = ScheduledRepository.STATE_MISSED))
        val list = rows(vm(), 3)
        assertEquals(listOf("gone", "sooner", "later"), list.map { it.message.body })
    }

    @Test fun sendNowAndCancelGoToTheRepository() = runBlocking {
        val a = repo.schedule("9876543210", "a", 1, now + 3_600_000)
        val b = repo.schedule("9876543211", "b", 1, now + 7_200_000)
        val vm = vm()
        rows(vm, 2)
        vm.sendNow(a)
        vm.cancel(b)
        rows(vm, 0)
        assertEquals(listOf("a"), sent.map { it.body })
    }

    @Test fun editInThePastIsRefused() = runBlocking {
        val id = repo.schedule("9876543210", "a", 1, now + 3_600_000)
        val vm = vm()
        rows(vm, 1)
        vm.edit(id, "b", now - 1)
        assertEquals(com.octinix.sms.R.string.sched_past_error, vm.error.value)
        assertEquals("a", db.scheduled().byId(id)!!.body)
    }
}
