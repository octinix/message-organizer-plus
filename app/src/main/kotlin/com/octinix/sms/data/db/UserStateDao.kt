package com.octinix.sms.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UserStateDao {
    @Query("SELECT * FROM message_flags WHERE uid = :uid")
    suspend fun flags(uid: String): MessageFlags?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFlags(f: MessageFlags)

    @Query("SELECT * FROM sender_prefs WHERE senderKey = :key")
    suspend fun prefs(key: String): SenderPrefs?

    @Query("SELECT * FROM sender_prefs WHERE senderKey = :key")
    fun prefsFlow(key: String): Flow<SenderPrefs?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrefs(p: SenderPrefs)

    @Query("SELECT uid FROM message_flags WHERE starred = 1")
    suspend fun starredUids(): List<String>

    @Query("SELECT * FROM sender_prefs")
    fun allPrefs(): Flow<List<SenderPrefs>>

    @Query("SELECT * FROM sender_prefs")
    suspend fun allPrefsOnce(): List<SenderPrefs>

    @Query("SELECT * FROM message_flags WHERE starred = 1 OR manualTab IS NOT NULL")
    fun nonDefaultFlagsFlow(): Flow<List<MessageFlags>>

    /** Flags that carry user intent: starred or moved to a tab by hand. */
    @Query("SELECT * FROM message_flags WHERE starred = 1 OR manualTab IS NOT NULL")
    suspend fun nonDefaultFlags(): List<MessageFlags>
}
