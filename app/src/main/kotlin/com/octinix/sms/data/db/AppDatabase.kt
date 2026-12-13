package com.octinix.sms.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [MessageEntity::class, MessageFts::class, MessageFlags::class, SenderPrefs::class, ReminderState::class, ManualReminder::class, CategoryOverride::class, Budget::class, BudgetAlert::class, ScheduledMessage::class],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messages(): MessageDao
    abstract fun userState(): UserStateDao
    abstract fun reminders(): ReminderDao
    abstract fun money(): MoneyDao
    abstract fun scheduled(): ScheduledDao

    companion object {
        /** Adds the reminder tables. Existing tables and rows are untouched. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_1_2_SQL.forEach { db.execSQL(it) }
            }
        }

        /** Adds the category override, budget and budget alert tables. Existing tables and rows are untouched. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_2_3_SQL.forEach { db.execSQL(it) }
            }
        }

        /** Adds the scheduled message table. Existing tables and rows are untouched. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_3_4_SQL.forEach { db.execSQL(it) }
            }
        }

        fun create(context: Context, inMemory: Boolean = false): AppDatabase {
            val app = context.applicationContext
            val builder = if (inMemory) {
                Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries()
            } else {
                Room.databaseBuilder(app, AppDatabase::class.java, "sms-index.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            }
            return builder.build()
        }
    }
}

private val MIGRATION_1_2_SQL: List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS `reminder_state` (`key` TEXT NOT NULL, `state` TEXT NOT NULL, `snoozeUntil` INTEGER, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
    "CREATE TABLE IF NOT EXISTS `manual_reminder` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `dueAt` INTEGER NOT NULL, `note` TEXT, `doneAt` INTEGER, `snoozeUntil` INTEGER, `createdAt` INTEGER NOT NULL)",
)

private val MIGRATION_2_3_SQL: List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS `category_override` (`counterparty` TEXT NOT NULL, `category` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`counterparty`))",
    "CREATE TABLE IF NOT EXISTS `budget` (`category` TEXT NOT NULL, `monthlyLimit` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`category`))",
    "CREATE TABLE IF NOT EXISTS `budget_alert` (`category` TEXT NOT NULL, `month` TEXT NOT NULL, `level` INTEGER NOT NULL, PRIMARY KEY(`category`, `month`, `level`))",
)

private val MIGRATION_3_4_SQL: List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS `scheduled_message` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `address` TEXT NOT NULL, `body` TEXT NOT NULL, `subId` INTEGER NOT NULL, `sendAt` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `state` TEXT NOT NULL)",
)
