package com.octinix.sms.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.db.MessageDao
import com.octinix.sms.data.db.UserStateDao
import com.octinix.sms.ui.messages.formatTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId

data class SearchHit(val uid: String, val senderKey: String, val name: String, val snippet: String, val time: String)

private const val MIN_QUERY_LENGTH = 2
private const val DEBOUNCE_MS = 250L

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SearchViewModel(
    dao: MessageDao,
    userState: UserStateDao,
    names: DisplayNames,
    scope: CoroutineScope? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    private val scope: CoroutineScope = scope ?: viewModelScope

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    fun setQuery(value: String) {
        _query.value = value
    }

    val results: StateFlow<List<SearchHit>> = _query
        .debounce(DEBOUNCE_MS)
        .flatMapLatest { raw ->
            val text = raw.trim()
            if (text.length < MIN_QUERY_LENGTH) {
                flowOf(emptyList())
            } else {
                combine(dao.search(text), userState.allPrefs()) { found, prefs ->
                    val byKey = prefs.associateBy { it.senderKey }
                    found.map { m ->
                        SearchHit(
                            uid = m.uid,
                            senderKey = m.senderKey,
                            name = names.resolve(m.senderKey, m.senderKind, byKey[m.senderKey]),
                            snippet = m.body.replace(Regex("\\s+"), " ").trim(),
                            time = formatTime(m.date, clock(), zone),
                        )
                    }
                }
            }
        }
        .stateIn(this.scope, SharingStarted.Eagerly, emptyList())

    class Factory(
        private val dao: MessageDao,
        private val userState: UserStateDao,
        private val names: DisplayNames,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SearchViewModel(dao, userState, names) as T
    }
}
