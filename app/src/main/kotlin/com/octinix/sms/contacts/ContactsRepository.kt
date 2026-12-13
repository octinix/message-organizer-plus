package com.octinix.sms.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.util.Log
import androidx.core.content.ContextCompat
import com.octinix.sms.core.sender.SenderParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class Contact(val name: String, val number: String, val photoUri: Uri?)

/** Saved contacts by phone number or name. Never throws: without READ_CONTACTS it finds nothing. */
interface ContactsRepository {
    /** The contact for a phone number or sender key, or null. */
    suspend fun lookup(number: String): Contact?

    suspend fun search(query: String): List<Contact>

    /** Bumped whenever the contact data may have changed, so lists showing names can re-map. */
    val version: StateFlow<Int> get() = NO_VERSION

    /** Call after a permission dialog or on resume; does nothing unless READ_CONTACTS access changed. */
    fun onPermissionChanged() {}

    companion object {
        private val NO_VERSION: StateFlow<Int> = MutableStateFlow(0)

        /** A repository with no contacts, for callers that do not need them. */
        val None: ContactsRepository = object : ContactsRepository {
            override suspend fun lookup(number: String): Contact? = null
            override suspend fun search(query: String): List<Contact> = emptyList()
        }
    }
}

/** Digits only, and the last 10 of them for long numbers (drops +91 and a leading 0); shorter numbers keep all digits. */
internal fun normalizeNumber(number: String): String {
    val digits = number.filter { it.isDigit() }
    return if (digits.length > 10) digits.takeLast(10) else digits
}

/** Reads the ContactsContract provider into one in-memory map, rebuilt lazily after contacts change. */
class ProviderContactsRepository(context: Context) : ContactsRepository {
    private val context = context.applicationContext
    private val resolver = this.context.contentResolver

    @Volatile private var byNumber: Map<String, Contact>? = null
    // The map is fresh while builtGeneration == generation; a change landing during a load bumps generation.
    private val generation = AtomicInteger(1)
    @Volatile private var builtGeneration = 0
    @Volatile private var lastPermitted: Boolean? = null
    private val rebuildLock = Mutex()
    private val observing = AtomicBoolean(false)
    private val _version = MutableStateFlow(0)
    override val version: StateFlow<Int> = _version.asStateFlow()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = markChanged()
    }

    private fun markChanged() {
        generation.incrementAndGet()
        _version.update { it + 1 }
    }

    private fun permitted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    override fun onPermissionChanged() {
        val now = permitted()
        val before = lastPermitted ?: false
        lastPermitted = now
        if (now == before) return
        if (now) observeOnce()
        markChanged()
    }

    override suspend fun lookup(number: String): Contact? {
        if (number.isBlank()) return null
        val now = permitted()
        if (lastPermitted == null) lastPermitted = now
        if (!now) return null
        return currentMap()?.get(normalizeNumber(number))
    }

    private fun isFresh() = builtGeneration == generation.get()

    /** The map, rebuilt once per staleness; null when the load failed (nothing is cached then). */
    private suspend fun currentMap(): Map<String, Contact>? {
        val ready = byNumber
        if (ready != null && isFresh()) return ready
        return rebuildLock.withLock {
            val again = byNumber
            if (again != null && isFresh()) return@withLock again
            observeOnce()
            val startGeneration = generation.get()
            val built = withContext(Dispatchers.IO) { loadAll() } ?: return@withLock null
            byNumber = built
            builtGeneration = startGeneration
            _version.update { it + 1 }
            built
        }
    }

    private fun loadAll(): Map<String, Contact>? = guarded {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
        )
        val out = HashMap<String, Contact>()
        val cursor = resolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, projection, null, null, null)
        // A null cursor means the provider is unavailable, not that there are no contacts.
        cursor?.use { c ->
            while (c.moveToNext()) {
                val contact = toContact(c.getString(0), c.getString(1), c.getString(2)) ?: continue
                val key = normalizeNumber(contact.number)
                if (key.isNotEmpty()) out.putIfAbsent(key, contact)
            }
        }
        if (cursor == null) null else out
    }

    override suspend fun search(query: String): List<Contact> {
        val q = query.trim()
        if (q.isEmpty() || !permitted()) return emptyList()
        observeOnce()
        return withContext(Dispatchers.IO) { queryByText(q) }
    }

    private fun queryByText(q: String): List<Contact> = guarded {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
        )
        val like = "%$q%"
        val out = ArrayList<Contact>()
        resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?",
            arrayOf(like, like),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} COLLATE NOCASE ASC",
        )?.use { c ->
            while (c.moveToNext() && out.size < MAX_RESULTS) {
                val contact = toContact(c.getString(0), c.getString(1), c.getString(2)) ?: continue
                // The same number can be stored twice in different formats.
                if (out.none { SenderParser.parse(it.number).key == SenderParser.parse(contact.number).key }) out += contact
            }
        }
        out
    } ?: emptyList()

    private fun toContact(name: String?, number: String?, photo: String?): Contact? {
        if (name.isNullOrBlank() || number.isNullOrBlank()) return null
        return Contact(name, number, photo?.let(Uri::parse))
    }

    private fun observeOnce() {
        if (!observing.compareAndSet(false, true)) return
        try {
            resolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
        } catch (e: Exception) {
            Log.w(TAG, "Could not watch contacts", e)
        }
    }

    private inline fun <T> guarded(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Contacts query failed", e)
        null
    }

    private companion object {
        const val TAG = "Contacts"
        const val MAX_RESULTS = 20
    }
}
