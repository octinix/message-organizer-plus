package com.octinix.sms.ui.compose

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.octinix.sms.ComposeIntent
import com.octinix.sms.R
import com.octinix.sms.contacts.Contact
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.core.sender.SenderParser
import com.octinix.sms.telephony.Sim
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** [address] is what gets dialled, [key] is the sender key of the conversation, [label] is what the chip shows. */
data class Recipient(val address: String, val key: String, val label: String)

class NewMessageViewModel(
    private val contacts: ContactsRepository,
    private val sendSms: suspend (address: String, text: String, subId: Int) -> Unit,
    private val defaultSubId: Int,
    initialAddresses: List<String> = emptyList(),
    initialBody: String = "",
    scope: CoroutineScope? = null,
    /** Active SIMs, for the picker. The picker only shows with two or more. */
    val sims: List<Sim> = emptyList(),
    /** Stores a scheduled message; null turns scheduling off. */
    private val schedule: (suspend (address: String, text: String, subId: Int, sendAt: Long) -> Unit)? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val scope: CoroutineScope = scope ?: viewModelScope

    private val _recipients = MutableStateFlow(initialAddresses.mapNotNull(::typed).distinctBy { it.key })
    val recipients: StateFlow<List<Recipient>> = _recipients.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _suggestions = MutableStateFlow<List<Contact>>(emptyList())
    val suggestions: StateFlow<List<Contact>> = _suggestions.asStateFlow()

    private val _body = MutableStateFlow(initialBody)
    val body: StateFlow<String> = _body.asStateFlow()

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    private val _selectedSim = MutableStateFlow(defaultSubId)
    val selectedSim: StateFlow<Int> = _selectedSim.asStateFlow()

    fun selectSim(subId: Int) {
        _selectedSim.value = subId
    }

    private var searchJob: Job? = null

    init {
        // Recipients from an intent show as numbers first, then as contact names once looked up.
        _recipients.value.forEach { r ->
            this.scope.launch {
                val name = contacts.lookup(r.address)?.name ?: return@launch
                _recipients.value = _recipients.value.map { if (it.key == r.key) it.copy(label = name) else it }
            }
        }
    }

    fun setQuery(text: String) {
        _query.value = text
        searchJob?.cancel()
        searchJob = scope.launch { _suggestions.value = contacts.search(text) }
    }

    fun setBody(text: String) {
        _body.value = text
    }

    fun addContact(contact: Contact) {
        val address = ComposeIntent.cleanAddress(contact.number)
        add(Recipient(address, SenderParser.parse(address).key, contact.name))
    }

    /** Adds what was typed in the To field as a number. False when it is not a number a message can go to. */
    fun commitQuery(): Boolean {
        val recipient = typed(_query.value) ?: return false
        add(recipient)
        return true
    }

    fun remove(recipient: Recipient) {
        _recipients.value = _recipients.value.filterNot { it.key == recipient.key }
    }

    /** Sends the body to every recipient as its own message, then calls [onDone]. */
    fun send(onDone: () -> Unit) {
        val text = _body.value.trim()
        val targets = _recipients.value
        if (text.isEmpty() || targets.isEmpty() || _sending.value) return
        _sending.value = true
        scope.launch {
            try {
                for (r in targets) {
                    try {
                        sendSms(r.address, text, _selectedSim.value)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // SmsSender has already posted "Not sent"; carry on with the others.
                        Log.w(TAG, "Send failed", e)
                    }
                }
            } finally {
                _sending.value = false
            }
            onDone()
        }
    }

    private val _error = MutableStateFlow<Int?>(null)

    /** A string resource to show once, such as a refused time. */
    val error: StateFlow<Int?> = _error.asStateFlow()

    fun clearError() {
        _error.value = null
    }

    /** Holds the body for every recipient until [sendAt] on the selected SIM, then calls [onDone]. A time not in the future is refused. */
    fun schedule(sendAt: Long, onDone: () -> Unit) {
        val store = schedule ?: return
        val text = _body.value.trim()
        val targets = _recipients.value
        if (text.isEmpty() || targets.isEmpty() || _sending.value) return
        if (sendAt <= clock()) {
            _error.value = R.string.sched_past_error
            return
        }
        val subId = _selectedSim.value
        _sending.value = true
        scope.launch {
            try {
                for (r in targets) store(r.address, text, subId, sendAt)
            } finally {
                _sending.value = false
            }
            onDone()
        }
    }

    private fun add(recipient: Recipient) {
        if (_recipients.value.none { it.key == recipient.key }) _recipients.value = _recipients.value + recipient
        _query.value = ""
        _suggestions.value = emptyList()
    }

    private fun typed(text: String): Recipient? {
        val raw = ComposeIntent.cleanAddress(text)
        if (!NUMBER.matches(raw)) return null
        val sender = SenderParser.parse(raw)
        return if (sender.canReply) Recipient(raw, sender.key, raw) else null
    }

    class Factory(
        private val contacts: ContactsRepository,
        private val sendSms: suspend (String, String, Int) -> Unit,
        private val defaultSubId: Int,
        private val initialAddresses: List<String>,
        private val initialBody: String,
        private val sims: List<Sim> = emptyList(),
        private val schedule: (suspend (String, String, Int, Long) -> Unit)? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            NewMessageViewModel(contacts, sendSms, defaultSubId, initialAddresses, initialBody, sims = sims, schedule = schedule) as T
    }

    private companion object {
        const val TAG = "NewMessageVM"
        val NUMBER = Regex("^\\+?\\d{3,}$")
    }
}
