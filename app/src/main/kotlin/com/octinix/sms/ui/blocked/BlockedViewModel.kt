package com.octinix.sms.ui.blocked

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.MessageActions
import com.octinix.sms.data.db.MessageDao
import com.octinix.sms.data.db.UserStateDao
import com.octinix.sms.data.initials
import com.octinix.sms.ui.messages.ConversationUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BlockedViewModel(
    dao: MessageDao,
    userState: UserStateDao,
    names: DisplayNames,
    private val actions: MessageActions,
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val scope: CoroutineScope = scope ?: viewModelScope

    val rows: StateFlow<List<ConversationUi>> = combine(dao.blockedConversations(), userState.allPrefs()) { list, prefs ->
        val byKey = prefs.associateBy { it.senderKey }
        list.map { c ->
            val name = names.resolve(c.senderKey, c.senderKind, byKey[c.senderKey])
            ConversationUi(c.senderKey, c.senderKey, name, initials(name), c.preview, "", 0, names.photoUri(c.senderKey, c.senderKind))
        }
    }.stateIn(this.scope, SharingStarted.Eagerly, emptyList())

    fun unblock(senderKey: String) {
        scope.launch { actions.block(senderKey, false) }
    }

    class Factory(
        private val dao: MessageDao,
        private val userState: UserStateDao,
        private val names: DisplayNames,
        private val actions: MessageActions,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = BlockedViewModel(dao, userState, names, actions) as T
    }
}
