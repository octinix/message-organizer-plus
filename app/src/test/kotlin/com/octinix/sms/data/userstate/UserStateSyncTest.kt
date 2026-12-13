package com.octinix.sms.data.userstate

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.DarkMode
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.ManualReminder
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MessageFlags
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.db.ReminderState
import com.octinix.sms.data.db.SenderPrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UserStateSyncTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = SettingsStore(context)
    private val stateFile = File(context.filesDir, "userstate/state.json")
    private var now = 1_000_000L
    private lateinit var dbA: AppDatabase
    private lateinit var dbB: AppDatabase

    @Before fun setUp() {
        stateFile.delete()
        dbA = AppDatabase.create(context, inMemory = true)
        dbB = AppDatabase.create(context, inMemory = true)
    }

    @After fun tearDown() = runBlocking {
        dbA.close()
        dbB.close()
        stateFile.delete()
        settings.setDarkMode(DarkMode.SYSTEM)
        settings.setThemeId("classic")
        settings.setDefaultSimSubId(-1)
        settings.setBackupFolderUri(null)
        settings.resetQuickReplies()
    }

    private fun msg(id: Long, date: Long, body: String, address: String = "VM-SAMPLEB-S") = MessageEntity(
        uid = "sms:$id", kind = MsgKind.SMS, systemId = id, senderKey = "SAMPLEB", senderKind = SenderKind.BUSINESS,
        canReply = false, address = address, box = 1, date = date, body = body, autoTab = Tab.TRANSACTIONS,
        tab = Tab.TRANSACTIONS, protectedMask = 0, otp = null, read = false, subId = -1, hasAttachment = false,
    )

    private fun sync(db: AppDatabase) = UserStateSync(context, db, settings) { now }

    private suspend fun asInstall(id: String) = settings.setInstallId(id)

    @Test fun fingerprintStableAcrossUid() {
        val a = MessageFingerprint.of("VM-SAMPLEB-S", 1700L, "Rs 10 debited")
        val b = MessageFingerprint.of("VM-SAMPLEB-S", 1700L, "Rs 10 debited")
        assertEquals(a, b)
        assertTrue(a.startsWith("VM-SAMPLEB-S|1700|"))
        assertEquals(32, a.substringAfterLast('|').length)
        assertNotEquals(a, MessageFingerprint.of("VM-SAMPLEB-S", 1700L, "Rs 11 debited"))
        assertEquals("VM-SAMPLEB-S" to 1700L, MessageFingerprint.parts(a))
    }

    @Test fun exportImportRoundTripOnNewInstall() = runBlocking {
        asInstall("install-a")
        dbA.messages().upsert(listOf(msg(1, 500, "Rs 10 debited"), msg(2, 600, "Hello")))
        dbA.userState().upsertFlags(MessageFlags("sms:1", starred = true))
        dbA.userState().upsertFlags(MessageFlags("sms:2", manualTab = Tab.PERSONAL))
        dbA.userState().upsertPrefs(SenderPrefs("SAMPLEB", customName = "Sample Bank", overrideTab = Tab.TRANSACTIONS, blocked = false))
        dbA.reminders().upsertState(ReminderState("bill:SAMPLEB:1", "PAID", null, 42))
        dbA.reminders().insertManual(ManualReminder(title = "Rent", dueAt = 9000, note = "flat", doneAt = null, snoozeUntil = null, createdAt = 1))
        settings.setThemeId("clay")
        settings.setDarkMode(DarkMode.DARK)
        sync(dbA).export()

        asInstall("install-b")
        dbB.messages().upsert(listOf(msg(77, 500, "Rs 10 debited"), msg(78, 600, "Hello")))
        assertTrue(sync(dbB).importIfForeign())

        assertTrue(dbB.userState().flags("sms:77")!!.starred)
        assertEquals(Tab.PERSONAL, dbB.userState().flags("sms:78")!!.manualTab)
        assertNull(dbB.userState().flags("sms:1"))
        assertEquals("Sample Bank", dbB.userState().prefs("SAMPLEB")!!.customName)
        assertEquals("PAID", dbB.reminders().statesOnce().single().state)
        assertEquals("Rent", dbB.reminders().manualOnce().single().title)
        assertEquals("clay", settings.themeId.first())
        assertEquals(DarkMode.DARK, settings.darkMode.first())
    }

    @Test fun overridesAndBudgetsRoundTripAndNewerWins() = runBlocking {
        asInstall("install-a")
        dbA.money().upsertOverride(com.octinix.sms.data.db.CategoryOverride("ZOMATO LTD", "FOOD", 500))
        dbA.money().upsertOverride(com.octinix.sms.data.db.CategoryOverride("CORNER SHOP", "GROCERIES", 100))
        dbA.money().upsertBudget(com.octinix.sms.data.db.Budget("FOOD", "3000", 500))
        sync(dbA).export()
        val file = UserStateFile.read(stateFile)!!
        assertEquals(2, file.categoryOverrides.size)
        assertEquals("3000", file.budgets.single().monthlyLimit)

        asInstall("install-b")
        dbB.money().upsertOverride(com.octinix.sms.data.db.CategoryOverride("CORNER SHOP", "FUEL", 900))
        dbB.money().upsertBudget(com.octinix.sms.data.db.Budget("FOOD", "1000", 200))
        assertTrue(sync(dbB).importIfForeign())
        val ov = dbB.money().overridesOnce().associate { it.counterparty to it.category }
        assertEquals("FOOD", ov["ZOMATO LTD"])
        assertEquals("FUEL", ov["CORNER SHOP"])
        assertEquals("3000", dbB.money().budgetsOnce().single().monthlyLimit)
    }

    @Test fun fileWithoutOverridesOrBudgetsStillImports() = runBlocking {
        val old = """{"v":1,"installId":"install-old","writtenAt":1,"settings":{},"senderPrefs":[],"flags":[],"reminderStates":[],"manualReminders":[]}"""
        stateFile.parentFile!!.mkdirs()
        stateFile.writeText(old)
        asInstall("install-b")
        assertTrue(sync(dbB).importIfForeign())
        assertTrue(dbB.money().overridesOnce().isEmpty())
        assertTrue(dbB.money().budgetsOnce().isEmpty())
        assertTrue(dbB.money().alertsOnce().isEmpty())
    }

    @Test fun budgetAlertsRoundTripAndImportNeverRemoves() = runBlocking {
        asInstall("install-a")
        dbA.money().markAlert(com.octinix.sms.data.db.BudgetAlert("FOOD", "2026-12", 80))
        sync(dbA).export()
        assertEquals(1, UserStateFile.read(stateFile)!!.budgetAlerts.size)

        asInstall("install-b")
        dbB.money().markAlert(com.octinix.sms.data.db.BudgetAlert("FUEL", "2026-12", 100))
        assertTrue(sync(dbB).importIfForeign())
        val have = dbB.money().alertsOnce().map { Triple(it.category, it.month, it.level) }.toSet()
        assertEquals(setOf(Triple("FOOD", "2026-12", 80), Triple("FUEL", "2026-12", 100)), have)
    }

    @Test fun sameInstallDoesNotReimport() = runBlocking {
        asInstall("install-a")
        dbA.userState().upsertPrefs(SenderPrefs("SAMPLEB", customName = "Sample Bank"))
        sync(dbA).export()
        dbA.userState().upsertPrefs(SenderPrefs("SAMPLEB", customName = "Renamed later"))
        assertFalse(sync(dbA).importIfForeign())
        assertEquals("Renamed later", dbA.userState().prefs("SAMPLEB")!!.customName)
    }

    @Test fun pendingFlagsApplyAfterSync() = runBlocking {
        asInstall("install-a")
        dbA.messages().upsert(listOf(msg(1, 500, "Rs 10 debited")))
        dbA.userState().upsertFlags(MessageFlags("sms:1", starred = true))
        sync(dbA).export()

        asInstall("install-b")
        val s = sync(dbB)
        assertTrue(s.importIfForeign())
        assertTrue(dbB.userState().nonDefaultFlags().isEmpty())

        dbB.messages().upsert(listOf(msg(90, 500, "Rs 10 debited")))
        s.retryPending()
        assertTrue(dbB.userState().flags("sms:90")!!.starred)
        // Applied, so it is no longer pending in the file.
        assertTrue(UserStateFile.read(stateFile)!!.flags.none { it.pendingSince != null })
    }

    @Test fun pendingFlagsExpireAfter30Days() = runBlocking {
        asInstall("install-a")
        dbA.messages().upsert(listOf(msg(1, 500, "Rs 10 debited")))
        dbA.userState().upsertFlags(MessageFlags("sms:1", starred = true))
        sync(dbA).export()

        asInstall("install-b")
        val s = sync(dbB)
        s.importIfForeign()
        assertEquals(1, UserStateFile.read(stateFile)!!.flags.size)

        now += 31L * 24 * 60 * 60 * 1000
        s.retryPending()
        assertTrue(UserStateFile.read(stateFile)!!.flags.isEmpty())
        dbB.messages().upsert(listOf(msg(90, 500, "Rs 10 debited")))
        s.retryPending()
        assertNull(dbB.userState().flags("sms:90"))
    }

    @Test fun perPhoneSettingsNotExported() = runBlocking {
        asInstall("install-a")
        settings.setDefaultSimSubId(3)
        settings.setBackupFolderUri("content://tree/backups")
        settings.setImported()
        settings.setThemeId("swiss")
        sync(dbA).export()
        val text = stateFile.readText()
        listOf("default_sim_sub_id", "backup_folder_uri", "imported", "install_id", "auto_backup_interval", "reminder_last_fired")
            .forEach { assertFalse(it, text.contains("\"$it\"")) }
        assertTrue(text.contains("\"theme_id\":\"swiss\""))
        assertEquals("install-a", UserStateFile.read(stateFile)!!.installId)
    }

    @Test fun stateFileQuickReplies() = runBlocking {
        val base = UserStateFile("i", 1, org.json.JSONObject(), emptyList(), emptyList(), emptyList(), emptyList())
        val back = UserStateFile.parse(base.copy(quickReplies = listOf("X")).toJson().toString())!!
        assertEquals(listOf("X"), back.quickReplies)
        val without = """{"v":1,"installId":"i","writtenAt":1,"settings":{},"senderPrefs":[],"flags":[],"reminderStates":[],"manualReminders":[]}"""
        assertNull(UserStateFile.parse(without)!!.quickReplies)
    }

    @Test fun quickRepliesTravelToNewInstall() = runBlocking {
        asInstall("install-a")
        settings.setQuickReplies(listOf("Q1", "Q2"))
        sync(dbA).export()
        assertEquals(listOf("Q1", "Q2"), UserStateFile.read(stateFile)!!.quickReplies)
        settings.resetQuickReplies()
        asInstall("install-b")
        assertTrue(sync(dbB).importIfForeign())
        assertEquals(listOf("Q1", "Q2"), settings.quickReplies.first())
    }
}
