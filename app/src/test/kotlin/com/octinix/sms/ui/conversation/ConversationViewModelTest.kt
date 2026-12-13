package com.octinix.sms.ui.conversation

import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.telephony.Sim
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConversationViewModelTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = LocalDateTime.of(2026, 12, 10, 15, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private var next = 1L
    private val sent = mutableListOf<Triple<String, String, Int>>()
    private val cancelled = mutableListOf<String>()
    private val copied = mutableListOf<String>()
    private val twoSims = listOf(Sim(11, "Jio", 0), Sim(22, "Airtel", 1))

    @Before fun setUp() {
        db = AppDatabase.create(ApplicationProvider.getApplicationContext(), inMemory = true)
        scope = CoroutineScope(Dispatchers.Default)
    }

    @After fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun vm(key: String, tab: Tab? = null, sims: List<Sim> = emptyList(), defaultSub: Int = -1) = ConversationViewModel(
        senderKey = key,
        openedFromTab = tab,
        dao = db.messages(),
        names = DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None),
        sims = sims,
        defaultSubId = defaultSub,
        sendSms = { a, t, s -> sent += Triple(a, t, s) },
        actions = com.octinix.sms.data.MessageActions(ApplicationProvider.getApplicationContext(), db),
        cancelNotification = { cancelled += it },
        copyToClipboard = { copied += it },
        scope = scope,
        clock = { now },
        zone = zone,
    )

    private fun at(day: Int, hour: Int = 10) =
        LocalDateTime.of(2026, 12, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun msg(
        key: String, tab: Tab, date: Long, box: Int = 1, read: Boolean = true, subId: Int = -1,
        delivery: Int = -1, otp: String? = null, body: String = "hello",
    ): MessageEntity {
        val id = next++
        return MessageEntity(
            uid = "sms:$id", kind = MsgKind.SMS, systemId = id, senderKey = key,
            senderKind = SenderKind.BUSINESS, canReply = false, address = key, box = box,
            date = date, body = body, autoTab = tab, tab = tab, protectedMask = 0, otp = otp,
            read = read, subId = subId, hasAttachment = false, deliveryStatus = delivery,
        )
    }

    private fun bubbles(vm: ConversationViewModel, count: Int): List<ConversationItem.Bubble> = runBlocking {
        withTimeout(10_000) { vm.items.first { l -> l.count { it is ConversationItem.Bubble } == count } }
            .filterIsInstance<ConversationItem.Bubble>()
    }

    @Test fun openedFromPromotionsShowsOnlyPromotions() = runBlocking {
        db.messages().upsert(listOf(msg("AMZN", Tab.PROMOTIONS, at(9), body = "sale"), msg("AMZN", Tab.TRANSACTIONS, at(9), body = "order")))
        val v = vm("AMZN", Tab.PROMOTIONS)
        assertEquals(listOf("sale"), bubbles(v, 1).map { it.body })
    }

    @Test fun toggleShowAllShowsEverything() = runBlocking {
        db.messages().upsert(listOf(msg("AMZN", Tab.PROMOTIONS, at(9), body = "sale"), msg("AMZN", Tab.TRANSACTIONS, at(9), body = "order")))
        val v = vm("AMZN", Tab.PROMOTIONS)
        assertFalse(v.showAll.value)
        bubbles(v, 1)
        v.toggleShowAll()
        assertTrue(v.showAll.value)
        assertEquals(2, bubbles(v, 2).size)
    }

    @Test fun dateHeadersBetweenDays() = runBlocking {
        db.messages().upsert(listOf(msg("AMZN", Tab.PROMOTIONS, at(8)), msg("AMZN", Tab.PROMOTIONS, at(9, 9)), msg("AMZN", Tab.PROMOTIONS, at(9, 11)), msg("AMZN", Tab.PROMOTIONS, at(10))))
        val v = vm("AMZN")
        bubbles(v, 4)
        val labels = v.items.value.filterIsInstance<ConversationItem.DateHeader>().map { it.label }
        assertEquals(listOf("8 Dec", "Yesterday", "Today"), labels)
    }

    @Test fun businessHeaderHasNoComposer() {
        assertFalse(vm("HDFCBK").canReply)
    }

    @Test fun shortCodeHasComposer() {
        assertTrue(vm("56161").canReply)
        assertTrue(vm("9876543210").canReply)
    }

    @Test fun defaultSimIsLastIncomingSim() = runBlocking {
        db.messages().upsert(listOf(msg("9876543210", Tab.PERSONAL, at(8), subId = 11), msg("9876543210", Tab.PERSONAL, at(9), subId = 22)))
        val v = vm("9876543210", sims = twoSims, defaultSub = 11)
        withTimeout(10_000) { v.selectedSim.first { it == 22 } }
        assertEquals("Airtel", bubbles(v, 2).last().simLabel)
    }

    @Test fun defaultSimFallsBackToSystemDefault() = runBlocking {
        db.messages().upsert(listOf(msg("9876543210", Tab.PERSONAL, at(9), subId = 99)))
        val v = vm("9876543210", sims = twoSims, defaultSub = 11)
        bubbles(v, 1)
        assertEquals(11, v.selectedSim.value)
    }

    @Test fun openingMarksVisibleRead() = runBlocking {
        val promo = msg("AMZN", Tab.PROMOTIONS, at(9), read = false)
        val other = msg("AMZN", Tab.TRANSACTIONS, at(9), read = false)
        db.messages().upsert(listOf(promo, other))
        val v = vm("AMZN", Tab.PROMOTIONS)
        withTimeout(10_000) {
            while (db.messages().byUid(promo.uid)!!.read.not()) kotlinx.coroutines.delay(20)
        }
        assertFalse(db.messages().byUid(other.uid)!!.read)
        assertTrue(cancelled.isNotEmpty() && cancelled.all { it == "AMZN" })
        assertEquals("AMZN", v.title.value)
    }

    @Test fun failedSendShowsFailed() = runBlocking {
        db.messages().upsert(listOf(
            msg("9876543210", Tab.PERSONAL, at(9), box = 5),
            msg("9876543210", Tab.PERSONAL, at(9), box = 4),
            msg("9876543210", Tab.PERSONAL, at(9), box = 2, delivery = 0),
            msg("9876543210", Tab.PERSONAL, at(9), box = 2, delivery = 64),
            msg("9876543210", Tab.PERSONAL, at(9), box = 2, delivery = 32),
        ))
        val statuses = bubbles(vm("9876543210"), 5).map { it.status }.toSet()
        assertEquals(setOf(SendStatus.FAILED, SendStatus.SENDING, SendStatus.DELIVERED, SendStatus.SENT), statuses)
    }

    @Test fun retryResendsFailedBodyOnSelectedSim() = runBlocking {
        val failed = msg("9876543210", Tab.PERSONAL, at(9), box = 5, body = "hi there")
        val ok = msg("9876543210", Tab.PERSONAL, at(9), box = 2, body = "fine")
        db.messages().upsert(listOf(failed, ok))
        val v = vm("9876543210", sims = twoSims, defaultSub = 22)
        bubbles(v, 2)
        v.retry(ok.uid)
        v.retry(failed.uid)
        withTimeout(10_000) { while (sent.isEmpty()) kotlinx.coroutines.delay(20) }
        assertEquals(listOf(Triple("9876543210", "hi there", 22)), sent)
        withTimeout(10_000) { v.items.first { l -> l.filterIsInstance<ConversationItem.Bubble>().none { it.status == SendStatus.FAILED } } }
        Unit
    }

    @Test fun quickDoubleRetrySendsOnce() = runBlocking {
        val failed = msg("9876543210", Tab.PERSONAL, at(9), box = 5, body = "hi")
        db.messages().upsert(listOf(failed))
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val v = ConversationViewModel(
            "9876543210", null, db.messages(),
            DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None),
            emptyList(), -1,
            { a, t, s -> sent += Triple(a, t, s); gate.await() },
            com.octinix.sms.data.MessageActions(ApplicationProvider.getApplicationContext(), db), { }, { },
            scope = scope, clock = { now }, zone = zone,
        )
        bubbles(v, 1)
        v.retry(failed.uid)
        v.retry(failed.uid)
        withTimeout(10_000) { while (sent.isEmpty()) kotlinx.coroutines.delay(20) }
        kotlinx.coroutines.delay(200)
        gate.complete(Unit)
        withTimeout(10_000) { v.items.first { it.none { i -> i is ConversationItem.Bubble } } }
        assertEquals(1, sent.size)
    }

    @Test fun sendStatusMapping() {
        assertEquals(SendStatus.DELIVERED, sendStatusOf(2, 0))
        assertEquals(SendStatus.SENT, sendStatusOf(2, 32))
        assertEquals(SendStatus.SENT, sendStatusOf(2, 64))
        assertEquals(SendStatus.SENT, sendStatusOf(2, -1))
        for (st in listOf(-1, 0, 64)) {
            assertEquals(SendStatus.SENDING, sendStatusOf(4, st))
            assertEquals(SendStatus.SENDING, sendStatusOf(6, st))
            assertEquals(SendStatus.FAILED, sendStatusOf(5, st))
        }
    }

    @Test fun copyOtpCopiesTheCode() = runBlocking {
        val m = msg("HDFCBK", Tab.TRANSACTIONS, at(9), otp = "482913")
        db.messages().upsert(listOf(m))
        val v = vm("HDFCBK")
        bubbles(v, 1)
        v.copyOtp(m.uid)
        withTimeout(10_000) { while (copied.isEmpty()) kotlinx.coroutines.delay(20) }
        assertEquals(listOf("482913"), copied)
    }

    private val scheduledNow get() = now

    private fun scheduledRepo(): com.octinix.sms.data.ScheduledRepository {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val notices = object : com.octinix.sms.notify.ScheduledNotices {
            override fun post(m: com.octinix.sms.data.db.ScheduledMessage) {}
            override fun cancel(id: Long) {}
        }
        val scheduler = com.octinix.sms.notify.ScheduledScheduler(ctx, db.scheduled(), {}, notices, { true }, { true }, { scheduledNow })
        return com.octinix.sms.data.ScheduledRepository(db.scheduled(), scheduler, {}, { scheduledNow })
    }

    private fun scheduledVm(repo: com.octinix.sms.data.ScheduledRepository) = ConversationViewModel(
        senderKey = "9876543210", openedFromTab = null, dao = db.messages(),
        names = DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None),
        sims = twoSims, defaultSubId = 11,
        sendSms = { a, t, s -> sent += Triple(a, t, s) },
        actions = com.octinix.sms.data.MessageActions(ApplicationProvider.getApplicationContext(), db),
        cancelNotification = {}, copyToClipboard = {},
        scope = scope, clock = { now }, zone = zone, scheduled = repo,
    )

    @Test fun scheduleUsesTheSelectedSim() = runBlocking {
        val vm = scheduledVm(scheduledRepo())
        vm.selectSim(22)
        vm.schedule("  see you  ", now + 3_600_000)
        val rows = withTimeout(10_000) { vm.scheduledRows.first { it.isNotEmpty() } }
        assertEquals("see you", rows.single().body)
        assertEquals(22, rows.single().subId)
        assertEquals(null, vm.error.value)
    }

    @Test fun schedulingInThePastIsRefusedAndNothingStored() = runBlocking {
        val vm = scheduledVm(scheduledRepo())
        vm.schedule("hi", now)
        assertEquals(com.octinix.sms.R.string.sched_past_error, vm.error.value)
        assertTrue(db.scheduled().allOnce().isEmpty())
    }

    private fun reportVm(setting: kotlinx.coroutines.flow.Flow<Boolean>, reporter: com.octinix.sms.data.SpamReporter?) = ConversationViewModel(
        senderKey = "VM-ABCSHP-P", openedFromTab = null, dao = db.messages(),
        names = DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None),
        sims = emptyList(), defaultSubId = -1, sendSms = { _, _, _ -> },
        actions = com.octinix.sms.data.MessageActions(ApplicationProvider.getApplicationContext(), db),
        cancelNotification = {}, copyToClipboard = {}, scope = scope, clock = { now }, zone = zone,
        spamReporter = reporter, reportSpam = setting,
    )

    private fun waitFor(cond: () -> Boolean) = runBlocking { withTimeout(10_000) { while (!cond()) kotlinx.coroutines.delay(10) } }

    @Test fun hiddenWhenOff() {
        assertFalse(reportVm(kotlinx.coroutines.flow.flowOf(false), null).canReport.value)
        val on = reportVm(kotlinx.coroutines.flow.flowOf(true), null)
        waitFor { on.canReport.value }
    }

    @Test fun sendReportPassesBlockChoice() {
        val sentTo = mutableListOf<Triple<String, String, Int>>()
        val blocked = mutableListOf<String>()
        val reporter = com.octinix.sms.data.SpamReporter(db.messages(), { emptyList() }, { -1 }, { a, t, s -> sentTo += Triple(a, t, s) }, { blocked += it }, { now }, zone)
        val model = reportVm(kotlinx.coroutines.flow.flowOf(true), reporter)
        model.sendReport(com.octinix.sms.data.SpamReport("txt", -1, null, "VM-ABCSHP-P"), true)
        waitFor { blocked.isNotEmpty() }
        assertEquals(listOf("VM-ABCSHP-P"), blocked)
        assertEquals("1909", sentTo.single().first)
    }
}
