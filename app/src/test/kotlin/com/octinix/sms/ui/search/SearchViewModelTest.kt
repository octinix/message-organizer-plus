package com.octinix.sms.ui.search

import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.DirectoryEntry
import com.octinix.sms.core.sender.SenderCategory
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MessageFlags
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.db.SenderPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
class SearchViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var vm: SearchViewModel
    private var next = 1L

    @Before fun setUp() {
        db = AppDatabase.create(ApplicationProvider.getApplicationContext(), inMemory = true)
        scope = CoroutineScope(Dispatchers.Default)
        val directory = SenderDirectory(listOf(DirectoryEntry("IDFCFB", "IDFC FIRST Bank", SenderCategory.BANK)))
        vm = SearchViewModel(db.messages(), db.userState(), DisplayNames(directory, db, ContactsRepository.None), scope)
    }

    @After fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun msg(key: String, body: String): MessageEntity {
        val id = next++
        return MessageEntity(
            uid = "sms:$id", kind = MsgKind.SMS, systemId = id, senderKey = key,
            senderKind = SenderKind.BUSINESS, canReply = false, address = key, box = 1,
            date = 1_800_000_000_000L + id, body = body, autoTab = Tab.TRANSACTIONS, tab = Tab.TRANSACTIONS,
            protectedMask = 0, otp = null, read = true, subId = -1, hasAttachment = false,
        )
    }

    @Test fun oneCharacterGivesNoResults() = runBlocking {
        db.messages().upsert(listOf(msg("IDFCFB", "Rs 5000 debited")))
        vm.setQuery("d")
        delay(600)
        assertTrue(vm.results.value.isEmpty())
    }

    @Test fun debitFindsDebitedMessagesWithNames() = runBlocking {
        val hit = msg("IDFCFB", "Rs 5000 debited from your account")
        db.messages().upsert(listOf(hit, msg("IDFCFB", "Your OTP is 1234")))
        vm.setQuery("debit")
        val results = withTimeout(10_000) { vm.results.first { it.isNotEmpty() } }
        assertEquals(1, results.size)
        assertEquals(hit.uid, results[0].uid)
        assertEquals("IDFCFB", results[0].senderKey)
        assertEquals("IDFC FIRST Bank", results[0].name)
        assertEquals("Rs 5000 debited from your account", results[0].snippet)
    }

    @Test fun blockedSendersAreLeftOut() = runBlocking {
        db.messages().upsert(listOf(msg("IDFCFB", "debited one"), msg("OFFERS", "debited two")))
        db.userState().upsertPrefs(SenderPrefs("OFFERS", blocked = true))
        vm.setQuery("debited")
        val results = withTimeout(10_000) { vm.results.first { it.isNotEmpty() } }
        assertEquals(listOf("IDFCFB"), results.map { it.senderKey })
    }

    @Test fun blockedSendersAreLeftOutOfStarred() = runBlocking {
        val a = msg("IDFCFB", "one")
        val b = msg("OFFERS", "two")
        db.messages().upsert(listOf(a, b))
        db.userState().upsertFlags(MessageFlags(a.uid, starred = true))
        db.userState().upsertFlags(MessageFlags(b.uid, starred = true))
        db.userState().upsertPrefs(SenderPrefs("OFFERS", blocked = true))
        assertEquals(listOf(a.uid), db.messages().starred().first().map { it.uid })
    }
}
