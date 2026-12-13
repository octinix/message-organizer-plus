package com.octinix.sms.ui.reminders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.octinix.sms.data.reminder.ReminderItem
import com.octinix.sms.data.reminder.ReminderRepository
import com.octinix.sms.data.reminder.RemindersData
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId

/** [data] is null until the first build finishes. */
class RemindersViewModel(private val repo: ReminderRepository) : ViewModel() {
    val data: StateFlow<RemindersData?> = repo.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun tomorrowNine(): Long =
        java.time.LocalDate.now().plusDays(1).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun markPaid(item: ReminderItem) = item.reminder?.let { r -> viewModelScope.launch { repo.markPaid(r.key) } }
    fun dismiss(item: ReminderItem) = item.reminder?.let { r -> viewModelScope.launch { repo.dismiss(r.key) } }
    fun restore(item: ReminderItem) = item.reminder?.let { r -> viewModelScope.launch { repo.restore(r.key) } }

    fun snoozeOneDay(item: ReminderItem) {
        val until = tomorrowNine()
        viewModelScope.launch {
            item.reminder?.let { repo.snooze(it.key, until) }
            item.manual?.let { repo.snoozeManual(it.id, until) }
        }
    }

    fun markManualDone(item: ReminderItem) = item.manual?.let { m -> viewModelScope.launch { repo.markManualDone(m.id) } }
    fun deleteManual(item: ReminderItem) = item.manual?.let { m -> viewModelScope.launch { repo.deleteManual(m.id) } }
    fun addManual(title: String, dueAt: Long, note: String?) {
        viewModelScope.launch { repo.addManual(title.trim(), dueAt, note?.trim()?.takeIf { it.isNotEmpty() }) }
    }

    class Factory(private val repo: ReminderRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = RemindersViewModel(repo) as T
    }
}
