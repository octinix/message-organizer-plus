package com.octinix.sms.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduledDao {
    @Query("SELECT * FROM scheduled_message WHERE address = :address ORDER BY sendAt ASC, id ASC")
    fun forAddress(address: String): Flow<List<ScheduledMessage>>

    @Query("SELECT * FROM scheduled_message ORDER BY sendAt ASC, id ASC")
    fun all(): Flow<List<ScheduledMessage>>

    @Query("SELECT * FROM scheduled_message WHERE state = 'WAITING' ORDER BY sendAt ASC, id ASC")
    suspend fun waitingOnce(): List<ScheduledMessage>

    @Query("SELECT * FROM scheduled_message ORDER BY sendAt ASC, id ASC")
    suspend fun allOnce(): List<ScheduledMessage>

    @Query("SELECT * FROM scheduled_message WHERE id = :id")
    suspend fun byId(id: Long): ScheduledMessage?

    @Insert
    suspend fun insert(m: ScheduledMessage): Long

    @Update
    suspend fun update(m: ScheduledMessage)

    @Query("DELETE FROM scheduled_message WHERE id = :id")
    suspend fun delete(id: Long)
}
