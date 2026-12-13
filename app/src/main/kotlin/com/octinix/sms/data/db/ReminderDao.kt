package com.octinix.sms.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminder_state")
    fun states(): Flow<List<ReminderState>>

    @Query("SELECT * FROM reminder_state")
    suspend fun statesOnce(): List<ReminderState>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertState(s: ReminderState)

    @Query("DELETE FROM reminder_state WHERE `key` = :key")
    suspend fun deleteState(key: String)

    @Query("SELECT * FROM manual_reminder ORDER BY dueAt ASC, id ASC")
    fun manual(): Flow<List<ManualReminder>>

    @Query("SELECT * FROM manual_reminder ORDER BY dueAt ASC, id ASC")
    suspend fun manualOnce(): List<ManualReminder>

    @Insert
    suspend fun insertManual(m: ManualReminder): Long

    @Update
    suspend fun updateManual(m: ManualReminder)

    @Query("DELETE FROM manual_reminder WHERE id = :id")
    suspend fun deleteManual(id: Long)
}
