package com.octinix.sms.data

import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.finance.SpendCategory
import com.octinix.sms.core.sender.DirectoryEntry
import com.octinix.sms.core.sender.SenderCategory
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.db.SenderPrefs
import kotlinx.coroutines.cancel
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
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FinanceRepositoryTest {
    private val zone = ZoneId.systemDefault()
    private val now = LocalDateTime.of(2026, 12, 10, 15, 0).atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: AppDatabase
    private lateinit var repo: FinanceRepository
    private var next = 1L

    @Before fun setUp() {
        com.octinix.sms.notify.MessageNotifications.resetForTest()
        db = AppDatabase.create(ApplicationProvider.getApplicationContext(), inMemory = true)
        val directory = SenderDirectory(
            listOf(
                DirectoryEntry("TESTBK", "Test Bank", SenderCategory.BANK),
                DirectoryEntry("TESTCC", "Test Card", SenderCategory.CARD),
                DirectoryEntry("SHOPCO", "Shop Co", SenderCategory.SHOPPING),
            ),
        )
        repo = FinanceRepository(db.messages(), directory, DisplayNames(directory, db, ContactsRepository.None), money = db.money()) { now }
    }

    @After fun tearDown() = db.close()

    private fun msg(key: String, tab: Tab, body: String, kind: SenderKind = SenderKind.BUSINESS, box: Int = 1): MessageEntity {
        val id = next++
        return MessageEntity(
            uid = "sms:$id", kind = MsgKind.SMS, systemId = id, senderKey = key, senderKind = kind,
            canReply = false, address = key, box = box, date = now - id * 1000, body = body,
            autoTab = tab, tab = tab, protectedMask = 0, otp = null, read = true, subId = -1, hasAttachment = false,
        )
    }

    private val debit = "Rs 500.00 debited from A/c XX1234 on 10-Dec-26 to Corner Shop. Avl Bal Rs 9,500.00"

    private suspend fun load() = withTimeout(10_000) { repo.observe().first() }

    @Test fun transactionsTabMessageIsIncluded() = runBlocking {
        db.messages().upsert(listOf(msg("UNKNOWN", Tab.TRANSACTIONS, debit)))
        val data = load()
        assertEquals(1, data.summary.instruments.size)
        assertEquals("sms:1", data.origins.values.single().uid)
    }

    @Test fun bankSenderOutsideTransactionsTabIsIncluded() = runBlocking {
        db.messages().upsert(listOf(msg("TESTBK", Tab.PERSONAL, debit)))
        assertEquals(1, load().summary.instruments.size)
    }

    @Test fun personalTabNonBankSenderStaysOut() = runBlocking {
        db.messages().upsert(
            listOf(
                msg("SHOPCO", Tab.PERSONAL, debit),
                msg("9876543210", Tab.PERSONAL, debit, SenderKind.PERSON),
            ),
        )
        assertTrue(load().summary.instruments.isEmpty())
    }

    @Test fun blockedSenderStaysOut() = runBlocking {
        db.messages().upsert(listOf(msg("TESTBK", Tab.TRANSACTIONS, debit)))
        db.userState().upsertPrefs(SenderPrefs("TESTBK", blocked = true))
        assertTrue(load().summary.instruments.isEmpty())
    }

    @Test fun sentMessagesStayOut() = runBlocking {
        db.messages().upsert(listOf(msg("TESTBK", Tab.TRANSACTIONS, debit, box = 2)))
        assertTrue(load().summary.instruments.isEmpty())
    }

    @Test fun deletedMessageStaysOut() = runBlocking {
        db.messages().upsert(listOf(msg("TESTBK", Tab.TRANSACTIONS, debit)))
        db.messages().deleteByUids(listOf("sms:1"))
        assertTrue(load().summary.instruments.isEmpty())
    }

    @Test fun secondCollectorGetsTheCachedBuildWithoutRebuilding() = runBlocking {
        val builds = java.util.concurrent.atomic.AtomicInteger()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        try {
            val directory = SenderDirectory(listOf(DirectoryEntry("TESTBK", "Test Bank", SenderCategory.BANK)))
            val shared = FinanceRepository(
                db.messages(), directory, DisplayNames(directory, db, ContactsRepository.None),
                scope = scope, clock = { builds.incrementAndGet(); now },
            )
            db.messages().upsert(listOf(msg("TESTBK", Tab.TRANSACTIONS, debit)))
            val first = withTimeout(10_000) { shared.observe().first() }
            val second = withTimeout(10_000) { shared.observe().first() }
            assertEquals(first, second)
            assertEquals(1, builds.get())
            assertEquals(first, shared.cached())
        } finally {
            scope.cancel()
        }
    }

    @Test fun categorySpendSumsDebitsAndAppliesOverrideToPastDebits() = runBlocking {
        db.messages().upsert(
            listOf(
                msg("TESTBK", Tab.TRANSACTIONS, debit),
                msg("TESTBK", Tab.TRANSACTIONS, "Rs 400.00 debited from A/c XX1234 on 09-Dec-26 to ZOMATO. Avl Bal Rs 9,200.00"),
                msg("TESTBK", Tab.TRANSACTIONS, "Rs 200.00 debited from A/c XX1234 on 08-Dec-26 to Zomato. Avl Bal Rs 9,000.00"),
            ),
        )
        val month = java.time.YearMonth.of(2026, 12)
        val before = withTimeout(10_000) { repo.categorySpend(month).first() }
        assertEquals(listOf(SpendCategory.FOOD, SpendCategory.OTHER), before.map { it.first })
        assertEquals(java.math.BigDecimal("600.00"), before[0].second)
        assertEquals(java.math.BigDecimal("500.00"), before[1].second)

        repo.setCategory("ZOMATO", SpendCategory.SHOPPING)
        val after = withTimeout(10_000) { repo.categorySpend(month).first() }
        assertEquals(SpendCategory.SHOPPING, after.first { it.second.compareTo(java.math.BigDecimal("600")) == 0 }.first)
        assertEquals(java.math.BigDecimal("500.00"), after.first { it.first == SpendCategory.OTHER }.second)
    }

    @Test fun categorySpendLeavesOutFastagLikeMonthlySpent() = runBlocking {
        db.messages().upsert(
            listOf(
                msg("TESTBK", Tab.TRANSACTIONS, debit),
                msg("TESTBK", Tab.TRANSACTIONS, "Rs.85.0 paid for Sample Plaza KM 12 on 09-Dec-2026 10:15:00 for KA01AB0002 via Test Bank FASTag. Bal Rs.915.0"),
            ),
        )
        val spend = withTimeout(10_000) { repo.categorySpend(java.time.YearMonth.of(2026, 12)).first() }
        assertEquals(java.math.BigDecimal("500.00"), spend.fold(java.math.BigDecimal.ZERO) { a, p -> a + p.second })
    }

    @Test fun setBudgetSavesAndEmptyClears() = runBlocking {
        repo.setBudget(SpendCategory.FOOD, java.math.BigDecimal("1500"))
        assertEquals(java.math.BigDecimal("1500"), withTimeout(10_000) { repo.budgets().first() }[SpendCategory.FOOD])
        repo.setBudget(SpendCategory.FOOD, null)
        assertTrue(withTimeout(10_000) { repo.budgets().first() }.isEmpty())
    }

    @Test fun overrideSavedBeforeNameMergeStillApplies() = runBlocking {
        db.messages().upsert(
            listOf(msg("TESTBK", Tab.TRANSACTIONS, "Rs 400.00 debited from A/c XX1234 on 09-Dec-26 to ZOMATO. Avl Bal Rs 9,200.00")),
        )
        db.money().upsertOverride(com.octinix.sms.data.db.CategoryOverride("ZOMATO LTD", SpendCategory.SHOPPING.name, 1L))
        val spend = withTimeout(10_000) { repo.categorySpend(java.time.YearMonth.of(2026, 12)).first() }
        assertEquals(listOf(SpendCategory.SHOPPING), spend.map { it.first })
    }
}
