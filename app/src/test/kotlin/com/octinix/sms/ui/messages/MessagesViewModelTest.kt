package com.octinix.sms.ui.messages

import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.DirectoryEntry
import com.octinix.sms.core.sender.SenderCategory
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MessageFlags
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.sync.ImportProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MessagesViewModelTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = LocalDateTime.of(2026, 12, 10, 15, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var vm: MessagesViewModel
    private var next = 1L

    @Before fun setUp() {
        com.octinix.sms.notify.MessageNotifications.resetForTest()
        db = AppDatabase.create(ApplicationProvider.getApplicationContext(), inMemory = true)
        scope = CoroutineScope(Dispatchers.Default)
        val directory = SenderDirectory(listOf(DirectoryEntry("IDFCFB", "IDFC FIRST Bank", SenderCategory.BANK)))
        vm = MessagesViewModel(
            dao = db.messages(),
            userState = db.userState(),
            names = DisplayNames(directory, db, ContactsRepository.None),
            actions = com.octinix.sms.data.MessageActions(ApplicationProvider.getApplicationContext(), db),
            progress = MutableStateFlow(ImportProgress(0, 0, false)),
            scope = scope,
            clock = { now },
            zone = zone,
        )
    }

    @After fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun at(day: Int, month: Int = 12, year: Int = 2026, hour: Int = 10, minute: Int = 42) =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun msg(key: String, tab: Tab, date: Long, read: Boolean = false, body: String = "hello"): MessageEntity {
        val id = next++
        return MessageEntity(
            uid = "sms:$id", kind = MsgKind.SMS, systemId = id, senderKey = key,
            senderKind = SenderKind.BUSINESS, canReply = false, address = key, box = 1,
            date = date, body = body, autoTab = tab, tab = tab, protectedMask = 0, otp = null,
            read = read, subId = -1, hasAttachment = false,
        )
    }

    private suspend fun rowsWhere(predicate: (List<ConversationUi>) -> Boolean) =
        withTimeout(10_000) { vm.rows.first(predicate) }

    private fun vmWith(sims: List<com.octinix.sms.telephony.Sim>) = MessagesViewModel(
        dao = db.messages(),
        userState = db.userState(),
        names = DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None),
        actions = com.octinix.sms.data.MessageActions(ApplicationProvider.getApplicationContext(), db),
        progress = MutableStateFlow(ImportProgress(0, 0, false)),
        scope = scope,
        clock = { now },
        zone = zone,
        sims = { sims },
    )

    @Test fun rowsCarryTheSimSlotOfTheLatestMessage() = runBlocking {
        db.messages().upsert(
            listOf(
                msg("9876543210", Tab.PERSONAL, at(9)).copy(subId = 11),
                msg("9876543210", Tab.PERSONAL, at(10)).copy(subId = 22),
                msg("9123456789", Tab.PERSONAL, at(8)).copy(subId = 99),
            ),
        )
        val two = listOf(com.octinix.sms.telephony.Sim(11, "A", 0), com.octinix.sms.telephony.Sim(22, "B", 1))
        val rows = withTimeout(10_000) { vmWith(two).rows.first { it.size == 2 } }
        assertEquals(1, rows.first { it.senderKey == "9876543210" }.simIndex)
        assertEquals(null, rows.first { it.senderKey == "9123456789" }.simIndex)
        val single = withTimeout(10_000) { vmWith(two.take(1)).rows.first { it.size == 2 } }
        assertEquals(listOf(null, null), single.map { it.simIndex })
    }

    @Test fun simIndexIsPositionNotSlot() {
        val sims = listOf(com.octinix.sms.telephony.Sim(11, "A", 1), com.octinix.sms.telephony.Sim(22, "B", 2))
        assertEquals(0, simIndexOf(sims, 11))
        assertEquals(1, simIndexOf(sims.reversed(), 22))
        assertEquals(null, simIndexOf(sims, 99))
        assertEquals(null, simIndexOf(sims.take(1), 11))
    }

    @Test fun rowsRefreshWhenSimsChange() = runBlocking {
        db.messages().upsert(listOf(msg("9876543210", Tab.PERSONAL, at(10)).copy(subId = 22)))
        var current = emptyList<com.octinix.sms.telephony.Sim>()
        val changes = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
        val model = MessagesViewModel(
            dao = db.messages(),
            userState = db.userState(),
            names = DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None),
            actions = com.octinix.sms.data.MessageActions(ApplicationProvider.getApplicationContext(), db),
            progress = MutableStateFlow(ImportProgress(0, 0, false)),
            scope = scope,
            clock = { now },
            zone = zone,
            sims = { current },
            simChanges = changes,
        )
        withTimeout(10_000) { model.rows.first { it.size == 1 && it[0].simIndex == null } }
        current = listOf(com.octinix.sms.telephony.Sim(11, "A", 0), com.octinix.sms.telephony.Sim(22, "B", 1))
        changes.emit(Unit)
        val rows = withTimeout(10_000) { model.rows.first { it.firstOrNull()?.simIndex == 1 } }
        assertEquals(1, rows[0].simIndex)
    }

    @Test fun defaultTabIsPersonal() {
        assertEquals(HomeTab.PERSONAL, vm.selectedTab.value)
    }

    @Test fun selectingTransactionsEmitsItsRows() = runBlocking {
        db.messages().upsert(
            listOf(
                msg("IDFCFB", Tab.TRANSACTIONS, at(10), body = "Rs 5000 debited"),
                msg("9876543210", Tab.PERSONAL, at(10)),
            ),
        )
        vm.select(HomeTab.TRANSACTIONS)
        val rows = rowsWhere { it.isNotEmpty() && it[0].senderKey == "IDFCFB" }
        assertEquals(1, rows.size)
        assertEquals("IDFC FIRST Bank", rows[0].name)
        assertEquals("IF", rows[0].initials)
        assertEquals("Rs 5000 debited", rows[0].preview)
        assertEquals(1, rows[0].unread)
    }

    @Test fun tabBadgesCountConversationsWithUnread() = runBlocking {
        val star = msg("IDFCFB", Tab.TRANSACTIONS, at(10))
        db.messages().upsert(
            listOf(
                star, msg("IDFCFB", Tab.TRANSACTIONS, at(11)), msg("HDFCBK", Tab.TRANSACTIONS, at(10)),
                msg("OFFERS", Tab.PROMOTIONS, at(10), read = true),
                msg("9876543210", Tab.PERSONAL, at(10)),
            ),
        )
        db.userState().upsertFlags(MessageFlags(star.uid, starred = true))
        val badges = withTimeout(10_000) { vm.tabBadges.first { it[HomeTab.STARRED] == 1 && it.size >= 3 } }
        assertEquals(1, badges[HomeTab.PERSONAL])
        assertEquals(2, badges[HomeTab.TRANSACTIONS])
        assertEquals(null, badges[HomeTab.PROMOTIONS])
    }

    @Test fun unreadOnlyHidesReadConversationsAndKeepsAcrossTabs() = runBlocking {
        db.messages().upsert(
            listOf(
                msg("A", Tab.PERSONAL, at(10)), msg("B", Tab.PERSONAL, at(9), read = true),
                msg("C", Tab.PROMOTIONS, at(10)), msg("D", Tab.PROMOTIONS, at(9), read = true),
            ),
        )
        rowsWhere { it.size == 2 }
        assertEquals(TabCounts(2, 1), withTimeout(10_000) { vm.counts.first { it.conversations == 2 } })
        vm.setUnreadOnly(true)
        assertEquals(listOf("A"), rowsWhere { it.size == 1 }.map { it.senderKey })
        vm.select(HomeTab.PROMOTIONS)
        assertEquals(listOf("C"), rowsWhere { it.map { r -> r.senderKey } == listOf("C") }.map { it.senderKey })
        assertEquals(true, vm.unreadOnly.value)
    }

    @Test fun unreadOnlyTurnsOffWhenShownTabHasNoUnread() = runBlocking {
        db.messages().upsert(listOf(msg("A", Tab.PERSONAL, at(10)), msg("B", Tab.PROMOTIONS, at(10), read = true)))
        rowsWhere { it.size == 1 }
        vm.setUnreadOnly(true)
        vm.select(HomeTab.PROMOTIONS)
        withTimeout(10_000) { vm.unreadOnly.first { !it } }
        assertEquals(listOf("B"), rowsWhere { it.map { r -> r.senderKey } == listOf("B") }.map { it.senderKey })
    }

    @Test fun unreadOnlyTurnsOffWhenLastUnreadIsRead() = runBlocking {
        db.messages().upsert(listOf(msg("A", Tab.PERSONAL, at(10)), msg("B", Tab.PERSONAL, at(9), read = true)))
        rowsWhere { it.size == 2 }
        vm.setUnreadOnly(true)
        rowsWhere { it.size == 1 }
        vm.toggleRead("A")
        withTimeout(10_000) { vm.unreadOnly.first { !it } }
        assertEquals(2, rowsWhere { it.size == 2 }.size)
    }

    @Test fun unreadOnlyStaysOffWhenTabHasNoUnread() = runBlocking {
        db.messages().upsert(listOf(msg("A", Tab.PERSONAL, at(10), read = true)))
        rowsWhere { it.size == 1 }
        vm.setUnreadOnly(true)
        assertEquals(false, vm.unreadOnly.value)
    }

    @Test fun starredCountsAreDistinctSenders() = runBlocking {
        val a = msg("IDFCFB", Tab.TRANSACTIONS, at(10))
        val b = msg("IDFCFB", Tab.TRANSACTIONS, at(11))
        val c = msg("HDFCBK", Tab.TRANSACTIONS, at(12), read = true)
        db.messages().upsert(listOf(a, b, c))
        for (m in listOf(a, b, c)) db.userState().upsertFlags(MessageFlags(m.uid, starred = true))
        vm.select(HomeTab.STARRED)
        assertEquals(TabCounts(2, 1), withTimeout(10_000) { vm.counts.first { it.conversations == 2 } })
    }

    @Test fun starredTabListsStarredMessages() = runBlocking {
        val m = msg("IDFCFB", Tab.TRANSACTIONS, at(10), body = "keep me")
        db.messages().upsert(listOf(m, msg("IDFCFB", Tab.TRANSACTIONS, at(10), body = "other")))
        db.userState().upsertFlags(MessageFlags(m.uid, starred = true))
        vm.select(HomeTab.STARRED)
        val rows = rowsWhere { it.isNotEmpty() && it[0].preview == "keep me" }
        assertEquals(1, rows.size)
        assertEquals("IDFC FIRST Bank", rows[0].name)
    }

    @Test fun identicalStarredMessagesGetDistinctIds() = runBlocking {
        val a = msg("IDFCFB", Tab.TRANSACTIONS, at(10), body = "same")
        val b = msg("IDFCFB", Tab.TRANSACTIONS, at(10), body = "same")
        db.messages().upsert(listOf(a, b))
        db.userState().upsertFlags(MessageFlags(a.uid, starred = true))
        db.userState().upsertFlags(MessageFlags(b.uid, starred = true))
        vm.select(HomeTab.STARRED)
        val rows = rowsWhere { it.size == 2 }
        assertEquals(setOf(a.uid, b.uid), rows.map { it.id }.toSet())
    }

    @Test fun markUnreadPicksNewestInboxMessageNotSentOne() = runBlocking {
        val received = msg("9876543210", Tab.PERSONAL, at(9), read = true)
        val sent = msg("9876543210", Tab.PERSONAL, at(10), read = true).copy(box = 2)
        db.messages().upsert(listOf(received, sent))
        vm.toggleRead("9876543210")
        withTimeout(10_000) { while (db.messages().byUid(received.uid)!!.read) kotlinx.coroutines.delay(20) }
        assertEquals(true, db.messages().byUid(sent.uid)!!.read)
    }

    @Test fun markingReadFromTheListCancelsNotificationsAndSummary() = runBlocking {
        val ctx: android.content.Context = ApplicationProvider.getApplicationContext()
        val m = msg("HDFCBK", Tab.TRANSACTIONS, at(10))
        db.messages().upsert(listOf(m))
        com.octinix.sms.notify.Notifier(ctx, db, DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None)).onIncoming(m.uid)
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        assertEquals(2, nm.activeNotifications.size)
        vm.toggleRead("HDFCBK")
        withTimeout(10_000) { while (nm.activeNotifications.isNotEmpty()) kotlinx.coroutines.delay(20) }
    }

    @Test fun rowsCarryTheCustomNameOnly() = runBlocking {
        db.messages().upsert(listOf(msg("IDFCFB", Tab.PERSONAL, at(10))))
        db.userState().upsertPrefs(com.octinix.sms.data.db.SenderPrefs("IDFCFB"))
        assertEquals(null, rowsWhere { it.isNotEmpty() }[0].customName)
        db.userState().upsertPrefs(com.octinix.sms.data.db.SenderPrefs("IDFCFB", customName = "My bank"))
        assertEquals("My bank", rowsWhere { it.firstOrNull()?.customName != null }[0].customName)
    }

    @Test fun timeFormats() {
        assertEquals("10:42", formatTime(at(10), now, zone))
        assertEquals("Yesterday", formatTime(at(9), now, zone))
        assertEquals("1 Dec", formatTime(at(1), now, zone))
        assertEquals("10 Dec 25", formatTime(at(10, year = 2025), now, zone))
    }

    private fun reportVm(setting: kotlinx.coroutines.flow.Flow<Boolean>, reporter: com.octinix.sms.data.SpamReporter?) = MessagesViewModel(
        dao = db.messages(),
        userState = db.userState(),
        names = DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None),
        actions = com.octinix.sms.data.MessageActions(ApplicationProvider.getApplicationContext(), db),
        progress = MutableStateFlow(ImportProgress(0, 0, false)),
        scope = scope,
        clock = { now },
        zone = zone,
        spamReporter = reporter,
        reportSpam = setting,
    )

    private fun waitFor(cond: () -> Boolean) = kotlinx.coroutines.runBlocking { withTimeout(10_000) { while (!cond()) kotlinx.coroutines.delay(10) } }

    @Test fun hiddenWhenOff() {
        assertFalse(reportVm(kotlinx.coroutines.flow.flowOf(false), null).canReport.value)
        val on = reportVm(kotlinx.coroutines.flow.flowOf(true), null)
        waitFor { on.canReport.value }
    }

    @Test fun sendReportPassesBlockChoice() {
        val sentTo = mutableListOf<String>()
        val blocked = mutableListOf<String>()
        val reporter = com.octinix.sms.data.SpamReporter(db.messages(), { emptyList() }, { -1 }, { a, _, _ -> sentTo += a }, { blocked += it }, { now }, zone)
        val model = reportVm(kotlinx.coroutines.flow.flowOf(true), reporter)
        model.sendReport(com.octinix.sms.data.SpamReport("txt", -1, null, "VM-ABCSHP-P"), true)
        waitFor { blocked.isNotEmpty() }
        assertEquals(listOf("VM-ABCSHP-P"), blocked)
        assertEquals(listOf("1909"), sentTo)
    }
}
