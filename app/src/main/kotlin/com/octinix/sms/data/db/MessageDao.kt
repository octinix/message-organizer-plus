package com.octinix.sms.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.SenderKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

private const val NOT_BLOCKED =
    "m.senderKey NOT IN (SELECT senderKey FROM sender_prefs WHERE blocked = 1)"

// SQLite returns the bare columns of the row that holds max(date), which gives the newest preview.
private const val CONVERSATION_COLUMNS =
    "m.senderKey AS senderKey, max(m.date) AS lastDate, sum(CASE WHEN m.read = 0 THEN 1 ELSE 0 END) AS unread, " +
        "m.body AS preview, m.address AS lastAddress, m.senderKind AS senderKind, m.subId AS subId"

data class UidBody(val uid: String, val body: String)

@Dao
abstract class MessageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(list: List<MessageEntity>)

    @Query("DELETE FROM message WHERE uid IN (:uids)")
    abstract suspend fun deleteByUids(uids: List<String>)

    @Query("SELECT uid FROM message")
    abstract suspend fun allUids(): List<String>

    @Query("SELECT max(systemId) FROM message WHERE kind = :kind")
    abstract suspend fun maxSystemId(kind: MsgKind): Long?

    @Query(
        "SELECT $CONVERSATION_COLUMNS FROM message m WHERE m.tab = :tab AND $NOT_BLOCKED " +
            "GROUP BY m.senderKey ORDER BY lastDate DESC",
    )
    abstract fun conversations(tab: Tab): Flow<List<ConversationRow>>

    @Query(
        "SELECT m.tab AS tab, count(DISTINCT m.senderKey) AS unread FROM message m WHERE m.read = 0 AND $NOT_BLOCKED GROUP BY m.tab",
    )
    protected abstract fun unreadCounts(): Flow<List<TabUnread>>

    /** Per tab, the number of conversations with at least one unread message. */
    fun unreadByTab(): Flow<Map<Tab, Int>> = unreadCounts().map { rows -> rows.associate { it.tab to it.unread } }

    /** The number of senders with an unread starred message. */
    @Query(
        "SELECT count(DISTINCT m.senderKey) FROM message m JOIN message_flags f ON f.uid = m.uid " +
            "WHERE f.starred = 1 AND m.read = 0 AND $NOT_BLOCKED",
    )
    abstract fun starredUnreadConversations(): Flow<Int>

    @Query(
        "SELECT * FROM message WHERE senderKey = :senderKey AND (:tab IS NULL OR tab = :tab) ORDER BY date ASC",
    )
    abstract fun messages(senderKey: String, tab: Tab?): Flow<List<MessageEntity>>

    @Query(
        "SELECT m.* FROM message m JOIN message_flags f ON f.uid = m.uid WHERE f.starred = 1 AND $NOT_BLOCKED " +
            "ORDER BY m.date DESC",
    )
    abstract fun starred(): Flow<List<MessageEntity>>

    /** Every starred uid, blocked senders included, so a conversation shows its stars. */
    @Query("SELECT uid FROM message_flags WHERE starred = 1")
    abstract fun starredUids(): Flow<List<String>>

    /**
     * Inbox messages Finance may read: the Transactions tab, plus business senders whose upper-case key is in [keys] (the BANK and CARD ones).
     * Blocked senders are left out; deleted messages are not in the table.
     */
    @Query(
        "SELECT m.* FROM message m WHERE m.box = 1 AND (m.tab = :tab OR (m.senderKind = :kind AND UPPER(m.senderKey) IN (:keys))) AND $NOT_BLOCKED " +
            "ORDER BY m.date DESC",
    )
    abstract fun financeCandidates(tab: Tab, kind: SenderKind, keys: List<String>): Flow<List<MessageEntity>>

    /** Inbox business messages since [since] that Reminders may read, newest first. Blocked senders are left out. */
    @Query(
        "SELECT m.* FROM message m WHERE m.box = 1 AND m.senderKind = :kind AND m.date >= :since AND $NOT_BLOCKED " +
            "ORDER BY m.date DESC",
    )
    abstract fun reminderCandidates(kind: SenderKind, since: Long): Flow<List<MessageEntity>>

    @Query(
        "SELECT m.* FROM message m WHERE m.box = 1 AND m.senderKind = :kind AND m.date >= :since AND $NOT_BLOCKED " +
            "ORDER BY m.date DESC",
    )
    abstract suspend fun reminderCandidatesOnce(kind: SenderKind, since: Long): List<MessageEntity>

    /** Inbox messages that carry an OTP, for the auto-delete sweep. */
    @Query("SELECT * FROM message WHERE box = 1 AND otp IS NOT NULL")
    abstract suspend fun inboxOtps(): List<MessageEntity>

    @Query(
        "SELECT $CONVERSATION_COLUMNS FROM message m " +
            "WHERE m.senderKey IN (SELECT senderKey FROM sender_prefs WHERE blocked = 1) " +
            "GROUP BY m.senderKey ORDER BY lastDate DESC",
    )
    abstract fun blockedConversations(): Flow<List<ConversationRow>>

    /** Each word of [query] matches as a prefix, so "debit" finds "debited". */
    fun search(query: String): Flow<List<MessageEntity>> {
        val match = toPrefixMatch(query) ?: return flowOf(emptyList())
        return searchMatch(match)
    }

    @Query(
        "SELECT m.* FROM message m WHERE m.rowid IN (SELECT rowid FROM message_fts WHERE message_fts MATCH :match) " +
            "AND $NOT_BLOCKED ORDER BY m.date DESC",
    )
    protected abstract fun searchMatch(match: String): Flow<List<MessageEntity>>

    @Query("UPDATE message SET read = 1 WHERE uid IN (:uids)")
    abstract suspend fun markRead(uids: List<String>)

    @Query("UPDATE message SET read = 0 WHERE uid IN (:uids)")
    abstract suspend fun markUnread(uids: List<String>)

    @Query("SELECT * FROM message WHERE uid IN (:uids)")
    abstract suspend fun byUids(uids: List<String>): List<MessageEntity>

    @Query("UPDATE message SET tab = :tab WHERE uid = :uid")
    abstract suspend fun setTab(uid: String, tab: Tab)

    @Query("SELECT * FROM message WHERE senderKey = :senderKey ORDER BY date ASC")
    abstract suspend fun bySender(senderKey: String): List<MessageEntity>

    @Query("SELECT m.uid FROM message m WHERE m.read = 0 AND m.tab = :tab AND $NOT_BLOCKED")
    abstract suspend fun unreadUidsInTab(tab: Tab): List<String>

    @Query("SELECT * FROM message WHERE senderKey = :senderKey AND read = 0 ORDER BY date ASC")
    abstract suspend fun unreadBySender(senderKey: String): List<MessageEntity>

    /** A sender's received messages from [since] (epoch millis) on, oldest first. */
    @Query("SELECT * FROM message WHERE senderKey = :senderKey AND box = 1 AND date >= :since ORDER BY date ASC")
    abstract suspend fun bySenderSince(senderKey: String, since: Long): List<MessageEntity>

    @Query("SELECT * FROM message WHERE uid = :uid")
    abstract suspend fun byUid(uid: String): MessageEntity?

    /** Rows that may match a user-state fingerprint; the caller compares the body. */
    @Query("SELECT uid, body FROM message WHERE address = :address AND date = :date")
    abstract suspend fun byAddressDate(address: String, date: Long): List<UidBody>

    /** Rows that may match a backup fingerprint; the caller compares the body. */
    @Query("SELECT uid, body FROM message WHERE address = :address AND date = :date AND box = :box")
    abstract suspend fun candidates(address: String, date: Long, box: Int): List<UidBody>
}

/** Keeps only letters and digits of each word so FTS syntax in user input is harmless; null when no word is left. */
internal fun toPrefixMatch(query: String): String? {
    val words = query.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    return if (words.isEmpty()) null else words.joinToString(" ") { "$it*" }
}
