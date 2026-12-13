package com.octinix.sms.ui.finance

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether Finance amounts are shown. Hidden by default, kept in memory only (never saved, so it does not survive
 * process death) and shared by the overview and detail screens. The activity hides it again when it stops.
 */
class FinanceReveal {
    private val _shown = MutableStateFlow(false)
    val shown: StateFlow<Boolean> = _shown.asStateFlow()

    /** Hides when shown. Otherwise asks [authenticate] and shows only once it calls its callback. */
    fun toggle(authenticate: (onSuccess: () -> Unit) -> Unit) {
        if (_shown.value) {
            _shown.value = false
        } else {
            authenticate { _shown.value = true }
        }
    }

    fun hide() {
        _shown.value = false
    }
}
