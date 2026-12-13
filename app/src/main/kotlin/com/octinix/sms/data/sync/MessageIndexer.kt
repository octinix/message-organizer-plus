package com.octinix.sms.data.sync

import com.octinix.sms.core.classify.Classifier
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.classify.toMask
import com.octinix.sms.core.sender.SenderParser
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.provider.RawMessage

/** Turns provider rows into index rows. Reads user state, never writes it. */
class MessageIndexer(private val db: AppDatabase) {
    suspend fun index(raws: List<RawMessage>) {
        if (raws.isEmpty()) return
        val state = db.userState()
        val overrides = HashMap<String, Tab?>()
        val entities = raws.map { raw ->
            val sender = SenderParser.parse(raw.address)
            val cls = Classifier.classify(sender, raw.body)
            val uid = uidOf(raw.kind, raw.systemId)
            val override = overrides.getOrPut(sender.key) { state.prefs(sender.key)?.overrideTab }
            val tab = Classifier.resolve(cls.autoTab, cls.protected, override, state.flags(uid)?.manualTab)
            MessageEntity(
                uid = uid,
                kind = raw.kind,
                systemId = raw.systemId,
                senderKey = sender.key,
                senderKind = sender.kind,
                canReply = sender.canReply,
                address = raw.address ?: "",
                box = raw.box,
                date = raw.dateMs,
                body = raw.body,
                autoTab = cls.autoTab,
                tab = tab,
                protectedMask = cls.protected.toMask(),
                otp = cls.otp,
                read = raw.read,
                subId = raw.subId,
                hasAttachment = raw.hasAttachment,
                deliveryStatus = raw.deliveryStatus,
            )
        }
        db.messages().upsert(entities)
    }

    companion object {
        fun uidOf(kind: MsgKind, systemId: Long): String =
            (if (kind == MsgKind.SMS) "sms:" else "mms:") + systemId
    }
}
