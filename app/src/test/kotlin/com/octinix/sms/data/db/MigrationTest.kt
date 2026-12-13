package com.octinix.sms.data.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.sender.SenderKind
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun schemaSql(version: Int): List<String> {
        val dir = File("schemas").takeIf { it.exists() } ?: File("app/schemas")
        val json = JSONObject(File(dir, "com.octinix.sms.data.db.AppDatabase/$version.json").readText())
        val db = json.getJSONObject("database")
        val out = mutableListOf<String>()
        val entities = db.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            out += e.getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName"))
            val idx = e.optJSONArray("indices")
            for (j in 0 until (idx?.length() ?: 0)) {
                out += idx!!.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName"))
            }
        }
        val setup = db.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) out += setup.getString(i)
        return out
    }

    private fun tables(db: SupportSQLiteDatabase): Set<String> =
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }

    @Test fun migratesV1ToV2KeepingData() {
        val name = "migration-test.db"
        context.deleteDatabase(name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        schemaSql(1).forEach { db.execSQL(it) }
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                }).build(),
        )
        helper.writableDatabase.use { db ->
            db.execSQL("INSERT INTO sender_prefs (senderKey, customName, overrideTab, blocked) VALUES ('KEEP', 'Kept', NULL, 0)")
        }
        helper.close()

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4).allowMainThreadQueries().build()
        try {
            runBlocking {
                val dao = room.reminders()
                dao.upsertState(ReminderState("k", "PAID", null, 1L))
                val id = dao.insertManual(ManualReminder(title = "Pay rent", dueAt = 5L, note = null, doneAt = null, snoozeUntil = null, createdAt = 1L))
                assertEquals(1, dao.statesOnce().size)
                assertEquals(id, dao.manualOnce().single().id)
                assertEquals("Kept", room.userState().prefs("KEEP")!!.customName)
            }
            assertEquals(true, tables(room.openHelper.writableDatabase).containsAll(listOf("reminder_state", "manual_reminder", "message")))
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun migratesV2ToV3KeepingData() {
        val name = "migration-test-3.db"
        context.deleteDatabase(name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        schemaSql(2).forEach { db.execSQL(it) }
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                }).build(),
        )
        helper.writableDatabase.use { db ->
            db.execSQL("INSERT INTO sender_prefs (senderKey, customName, overrideTab, blocked) VALUES ('KEEP', 'Kept', NULL, 0)")
            db.execSQL("INSERT INTO reminder_state (`key`, state, snoozeUntil, updatedAt) VALUES ('k', 'PAID', NULL, 1)")
        }
        helper.close()

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4).allowMainThreadQueries().build()
        try {
            runBlocking {
                assertEquals("Kept", room.userState().prefs("KEEP")!!.customName)
                assertEquals(1, room.reminders().statesOnce().size)
                room.money().upsertOverride(CategoryOverride("ZOMATO", "FOOD", 1))
                room.money().upsertBudget(Budget("FOOD", "100", 1))
                room.money().markAlert(BudgetAlert("FOOD", "2026-12", 80))
                assertEquals(true, room.money().alertSent("FOOD", "2026-12", 80))
                assertEquals(false, room.money().alertSent("FOOD", "2026-12", 100))
            }
            assertEquals(true, tables(room.openHelper.writableDatabase).containsAll(listOf("category_override", "budget", "budget_alert")))
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun migratesV3ToV4KeepingData() {
        val name = "migration-test-4.db"
        context.deleteDatabase(name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        schemaSql(3).forEach { db.execSQL(it) }
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                }).build(),
        )
        helper.writableDatabase.use { db ->
            db.execSQL("INSERT INTO sender_prefs (senderKey, customName, overrideTab, blocked) VALUES ('KEEP', 'Kept', NULL, 0)")
            db.execSQL("INSERT INTO budget (category, monthlyLimit, updatedAt) VALUES ('FOOD', '100', 1)")
        }
        helper.close()

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_3_4).allowMainThreadQueries().build()
        try {
            runBlocking {
                assertEquals("Kept", room.userState().prefs("KEEP")!!.customName)
                assertEquals(1, room.money().budgetsOnce().size)
                val id = room.scheduled().insert(ScheduledMessage(address = "1", body = "b", subId = 1, sendAt = 5, createdAt = 1, state = "WAITING"))
                assertEquals("b", room.scheduled().byId(id)!!.body)
            }
            assertEquals(true, tables(room.openHelper.writableDatabase).contains("scheduled_message"))
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }
}
