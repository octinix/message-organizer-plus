package com.octinix.sms.data.db

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.SenderKind

enum class MsgKind { SMS, MMS }

/** Rebuildable index of a row in the system SMS/MMS provider. */
@Entity(
    tableName = "message",
    indices = [Index("senderKey"), Index("tab", "date")],
)
data class MessageEntity(
    @PrimaryKey val uid: String,
    val kind: MsgKind,
    val systemId: Long,
    val senderKey: String,
    val senderKind: SenderKind,
    val canReply: Boolean,
    val address: String,
    val box: Int,
    val date: Long,
    val body: String,
    val autoTab: Tab,
    val tab: Tab,
    val protectedMask: Int,
    val otp: String?,
    val read: Boolean,
    val subId: Int,
    val hasAttachment: Boolean,
    val deliveryStatus: Int = -1,
)

@Fts4(contentEntity = MessageEntity::class)
@Entity(tableName = "message_fts")
data class MessageFts(val body: String)

/** User state per message. Lives apart from the index so a rebuild keeps it. */
@Entity(tableName = "message_flags")
data class MessageFlags(
    @PrimaryKey val uid: String,
    val starred: Boolean = false,
    val manualTab: Tab? = null,
)

/** User state per sender. Lives apart from the index so a rebuild keeps it. */
@Entity(tableName = "sender_prefs")
data class SenderPrefs(
    @PrimaryKey val senderKey: String,
    val customName: String? = null,
    val overrideTab: Tab? = null,
    val blocked: Boolean = false,
)

data class ConversationRow(
    val senderKey: String,
    val lastDate: Long,
    val unread: Int,
    val preview: String,
    val lastAddress: String,
    val senderKind: SenderKind,
    val subId: Int = -1,
)

data class TabUnread(val tab: Tab, val unread: Int)

/** What the user did with a built reminder, keyed by the reminder key. Lives apart from the index so a rebuild keeps it. */
@Entity(tableName = "reminder_state")
data class ReminderState(
    @PrimaryKey val key: String,
    /** "PAID", "DISMISSED" or "ACTIVE". */
    val state: String,
    val snoozeUntil: Long?,
    val updatedAt: Long,
)

/** A reminder the user typed in. */
@Entity(tableName = "manual_reminder")
data class ManualReminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueAt: Long,
    val note: String?,
    val doneAt: Long?,
    val snoozeUntil: Long?,
    val createdAt: Long,
)

/** The category the user chose for a merchant. [counterparty] is the normalised key from `Categorizer.normalise`. */
@Entity(tableName = "category_override")
data class CategoryOverride(
    @PrimaryKey val counterparty: String,
    val category: String,
    val updatedAt: Long,
)

/** A monthly spending limit for one category. [monthlyLimit] is a plain decimal string. */
@Entity(tableName = "budget")
data class Budget(
    @PrimaryKey val category: String,
    val monthlyLimit: String,
    val updatedAt: Long,
)

/** Remembers that a budget alert was sent, so it is not sent again in the same [month] (yyyy-MM). */
@Entity(tableName = "budget_alert", primaryKeys = ["category", "month", "level"])
data class BudgetAlert(
    val category: String,
    val month: String,
    val level: Int,
)

/** A message waiting to be sent at [sendAt] (epoch ms). [state] is "WAITING", or "MISSED" when it could not go out in time. */
@Entity(tableName = "scheduled_message")
data class ScheduledMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val address: String,
    val body: String,
    val subId: Int,
    val sendAt: Long,
    val createdAt: Long,
    val state: String,
)
