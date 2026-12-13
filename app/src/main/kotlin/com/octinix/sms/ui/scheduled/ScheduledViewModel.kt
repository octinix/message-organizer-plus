package com.octinix.sms.ui.scheduled

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.octinix.sms.R
import com.octinix.sms.core.sender.SenderParser
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.ScheduledRepository
import com.octinix.sms.data.db.ScheduledMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ScheduledRow(val message: ScheduledMessage, val name: String)

/** Every waiting or missed scheduled message across chats, soonest first. */
class ScheduledViewModel(
    private val repo: ScheduledRepository,
    private val names: DisplayNames,
    scope: CoroutineScope? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val scope: CoroutineScope = scope ?: viewModelScope

    val rows: StateFlow<List<ScheduledRow>> = repo.all()
        .map { list ->
            list.sortedBy { it.sendAt }.map { m ->
                ScheduledRow(m, names.resolve(m.address, SenderParser.parse(m.address).kind))
            }
        }
        .stateIn(this.scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _error = MutableStateFlow<Int?>(null)
    val error: StateFlow<Int?> = _error.asStateFlow()

    fun clearError() {
        _error.value = null
    }

    fun sendNow(id: Long) {
        scope.launch { repo.sendNow(id) }
    }

    fun cancel(id: Long) {
        scope.launch { repo.cancel(id) }
    }

    fun edit(id: Long, body: String, sendAt: Long) {
        if (sendAt <= clock()) {
            _error.value = R.string.sched_past_error
            return
        }
        scope.launch { repo.edit(id, body.trim(), sendAt) }
    }

    class Factory(private val repo: ScheduledRepository, private val names: DisplayNames) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ScheduledViewModel(repo, names) as T
    }
}
