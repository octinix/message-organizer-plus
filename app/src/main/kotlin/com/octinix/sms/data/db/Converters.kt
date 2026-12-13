package com.octinix.sms.data.db

import androidx.room.TypeConverter
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.SenderKind

/** Enums are stored by name, so reordering them never corrupts stored rows. */
class Converters {
    @TypeConverter fun tabToString(v: Tab?): String? = v?.name
    @TypeConverter fun stringToTab(v: String?): Tab? = v?.let { Tab.valueOf(it) }
    @TypeConverter fun senderKindToString(v: SenderKind?): String? = v?.name
    @TypeConverter fun stringToSenderKind(v: String?): SenderKind? = v?.let { SenderKind.valueOf(it) }
    @TypeConverter fun msgKindToString(v: MsgKind?): String? = v?.name
    @TypeConverter fun stringToMsgKind(v: String?): MsgKind? = v?.let { MsgKind.valueOf(it) }
}
