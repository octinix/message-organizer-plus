package com.octinix.sms.data

import android.net.Uri
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.SenderPrefs
import kotlinx.coroutines.flow.StateFlow

/** Turns a sender key into what the user sees: custom name, directory name, contact name, then the key. */
class DisplayNames(
    private val directory: SenderDirectory,
    private val db: AppDatabase,
    private val contacts: ContactsRepository,
) {
    /** Changes when the contacts data may have changed; lists re-resolve names on it. */
    val contactsVersion: StateFlow<Int> get() = contacts.version

    suspend fun resolve(senderKey: String, kind: SenderKind): String =
        resolve(senderKey, kind, db.userState().prefs(senderKey))

    /** Same as [resolve] with the sender's prefs already loaded, so a list does one query, not one per row. */
    suspend fun resolve(senderKey: String, kind: SenderKind, prefs: SenderPrefs?): String {
        prefs?.customName?.takeIf { it.isNotBlank() }?.let { return it }
        directory.lookup(senderKey)?.let { return it.name }
        if (kind == SenderKind.PERSON) {
            contacts.lookup(senderKey)?.name?.takeIf { it.isNotBlank() }?.let { return it }
            return formatNumber(senderKey)
        }
        return senderKey
    }

    /** The saved contact's photo, for people only. */
    suspend fun photoUri(senderKey: String, kind: SenderKind): Uri? =
        if (kind == SenderKind.PERSON) contacts.lookup(senderKey)?.photoUri else null
}

/** Ten-digit Indian mobiles become "+91 98765 43210"; anything else is shown as stored. */
internal fun formatNumber(key: String): String =
    if (key.length == 10 && key.all { it.isDigit() }) "+91 ${key.substring(0, 5)} ${key.substring(5)}" else key

/** At most two letters, from the first letters of the first two words; "#" when the name has no letters. */
fun initials(name: String): String {
    val letters = name.split(Regex("\\s+"))
        .mapNotNull { word -> word.firstOrNull { it.isLetter() } }
        .take(2)
    return if (letters.isEmpty()) "#" else letters.joinToString("").uppercase()
}
