package com.octinix.sms.ui.conversation

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.octinix.sms.core.classify.Classifier
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.classify.protectedFromMask
import com.octinix.sms.core.sender.SenderParser
import com.octinix.sms.core.text.LinkSpan
import com.octinix.sms.core.text.TextLinks
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.R
import com.octinix.sms.data.MessageActions
import com.octinix.sms.data.ScheduledRepository
import com.octinix.sms.data.SpamReport
import com.octinix.sms.data.SpamReporter
import com.octinix.sms.data.db.ScheduledMessage
import com.octinix.sms.data.db.MessageDao
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.telephony.Sim
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DayLabels(val today: String, val yesterday: String)

enum class SendStatus { NONE, SENDING, SENT, DELIVERED, FAILED }

sealed interface ConversationItem {
    data class DateHeader(val label: String) : ConversationItem

    data class Bubble(
        val uid: String,
        val body: String,
        val outgoing: Boolean,
        val time: String,
        val simLabel: String?,
        val otp: String?,
        val links: List<LinkSpan>,
        val status: SendStatus,
        val hasAttachment: Boolean,
        val starred: Boolean = false,
        val tab: Tab = Tab.PERSONAL,
        val canMoveToPromotions: Boolean = true,
    ) : ConversationItem
}

private const val BOX_INBOX = 1
private const val BOX_SENT = 2
private const val BOX_OUTBOX = 4
private const val BOX_FAILED = 5
private const val BOX_QUEUED = 6

/** Provider type and status to what the bubble shows. Status 0 is delivered; 32 (pending) and 64 (failed) keep one tick. */
internal fun sendStatusOf(box: Int, deliveryStatus: Int): SendStatus = when (box) {
    BOX_OUTBOX, BOX_QUEUED -> SendStatus.SENDING
    BOX_FAILED -> SendStatus.FAILED
    BOX_SENT -> if (deliveryStatus == 0) SendStatus.DELIVERED else SendStatus.SENT
    else -> SendStatus.NONE
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationViewModel(
    val senderKey: String,
    private val openedFromTab: Tab?,
    private val dao: MessageDao,
    private val names: DisplayNames,
    val sims: List<Sim>,
    private val defaultSubId: Int,
    private val sendSms: suspend (address: String, text: String, subId: Int) -> Unit,
    private val actions: MessageActions,
    private val cancelNotification: (String) -> Unit,
    private val copyToClipboard: (String) -> Unit,
    private val dayLabels: DayLabels = DayLabels("Today", "Yesterday"),
    scope: CoroutineScope? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val scheduled: ScheduledRepository? = null,
    private val spamReporter: SpamReporter? = null,
    reportSpam: Flow<Boolean> = flowOf(false),
) : ViewModel() {
    private val scope: CoroutineScope = scope ?: viewModelScope

    val canReply: Boolean = SenderParser.parse(senderKey).canReply

    /** The "Report spam to TRAI" setting; the menu entry shows only while it is on. */
    val canReport: StateFlow<Boolean> = reportSpam.stateIn(this.scope, SharingStarted.Eagerly, false)

    /** The complaint for this message, or null when it cannot be reported (outgoing, too old, no reporter). */
    suspend fun reportFor(uid: String): SpamReport? = spamReporter?.forMessage(uid)

    fun sendReport(report: SpamReport, alsoBlock: Boolean) {
        val reporter = spamReporter ?: return
        scope.launch {
            try {
                reporter.send(report, alsoBlock)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Spam report failed", e)
            }
        }
    }

    private val _showAll = MutableStateFlow(false)
    val showAll: StateFlow<Boolean> = _showAll.asStateFlow()

    /** True when the screen came from a tab, so the "show all" toggle makes sense. */
    val hasTabFilter: Boolean = openedFromTab != null

    private val _selectedSim = MutableStateFlow(defaultSubId)
    val selectedSim: StateFlow<Int> = _selectedSim.asStateFlow()
    private var simChosen = false

    private val _title = MutableStateFlow(senderKey)
    val title: StateFlow<String> = _title.asStateFlow()

    private val visible = _showAll.flatMapLatest { all -> dao.messages(senderKey, if (all) null else openedFromTab) }

    val items: StateFlow<List<ConversationItem>> = combine(visible, dao.starredUids().map { it.toSet() }) { list, starred ->
        toItems(list, starred)
    }
        .stateIn(this.scope, SharingStarted.Eagerly, emptyList())

    /** Latest balance per account in this conversation's inbox messages. */
    val balances: StateFlow<List<AccountBalance>> = dao.messages(senderKey, null)
        .map { list -> ChatBalance.latest(list.filter { it.box == BOX_INBOX }.map { it.date to it.body }) }
        .stateIn(this.scope, SharingStarted.Eagerly, emptyList())

    /** Waiting and missed scheduled messages for this chat, soonest first. */
    val scheduledRows: StateFlow<List<ScheduledMessage>> = (scheduled?.let { repo ->
        flow { emit(replyAddress()) }.flatMapLatest { repo.forAddress(it) }.map { list -> list.sortedBy { it.sendAt } }
    } ?: flowOf(emptyList()))
        .stateIn(this.scope, SharingStarted.Eagerly, emptyList())

    private val _error = MutableStateFlow<Int?>(null)

    /** A string resource to show once, such as a refused time. */
    val error: StateFlow<Int?> = _error.asStateFlow()

    fun clearError() {
        _error.value = null
    }

    init {
        cancelNotification(senderKey)
        this.scope.launch { _title.value = names.resolve(senderKey, SenderParser.parse(senderKey).kind) }
        this.scope.launch {
            visible.collect { list ->
                val unread = list.filter { !it.read }
                if (unread.isNotEmpty()) {
                    actions.setRead(unread.map { it.uid }, true)
                    cancelNotification(senderKey)
                }
            }
        }
        this.scope.launch {
            val lastIncoming = dao.bySender(senderKey).lastOrNull { it.box == BOX_INBOX }
            val subId = lastIncoming?.subId
            if (!simChosen && subId != null && sims.any { it.subId == subId }) _selectedSim.value = subId
        }
    }

    fun toggleShowAll() {
        _showAll.value = !_showAll.value
    }

    fun selectSim(subId: Int) {
        simChosen = true
        _selectedSim.value = subId
    }

    fun send(text: String) {
        val body = text.trim()
        if (!canReply || body.isEmpty()) return
        val subId = _selectedSim.value
        scope.launch {
            val last = dao.bySender(senderKey).let { all -> all.lastOrNull { it.box == BOX_INBOX } ?: all.lastOrNull() }
            deliver(last?.address ?: senderKey, body, subId)
        }
    }

    private suspend fun replyAddress(): String {
        val last = dao.bySender(senderKey).let { all -> all.lastOrNull { it.box == BOX_INBOX } ?: all.lastOrNull() }
        return last?.address?.ifBlank { null } ?: senderKey
    }

    /** Holds [text] until [sendAt] (epoch ms) on the selected SIM. A time that is not in the future is refused. */
    fun schedule(text: String, sendAt: Long) {
        val body = text.trim()
        val repo = scheduled
        if (!canReply || body.isEmpty() || repo == null) return
        if (sendAt <= clock()) {
            _error.value = R.string.sched_past_error
            return
        }
        val subId = _selectedSim.value
        scope.launch { repo.schedule(replyAddress(), body, subId, sendAt) }
    }

    fun editScheduled(id: Long, text: String, sendAt: Long) {
        val repo = scheduled ?: return
        if (sendAt <= clock()) {
            _error.value = R.string.sched_past_error
            return
        }
        scope.launch { repo.edit(id, text.trim(), sendAt) }
    }

    fun sendScheduledNow(id: Long) {
        scheduled?.let { scope.launch { it.sendNow(id) } }
    }

    fun cancelScheduled(id: Long) {
        scheduled?.let { scope.launch { it.cancel(id) } }
    }

    /** Resends a failed bubble's body on the selected SIM, then removes the failed row. One send per uid at a time. */
    fun retry(uid: String) {
        if (!retrying.add(uid)) return
        val subId = _selectedSim.value
        scope.launch {
            try {
                val m = dao.byUid(uid) ?: return@launch
                if (sendStatusOf(m.box, m.deliveryStatus) != SendStatus.FAILED) return@launch
                if (deliver(m.address.ifBlank { senderKey }, m.body, subId)) actions.delete(listOf(m.uid))
            } finally {
                retrying.remove(uid)
            }
        }
    }

    private val retrying = java.util.Collections.synchronizedSet(HashSet<String>())

    fun copyOtp(uid: String) {
        scope.launch {
            dao.byUid(uid)?.otp?.let(copyToClipboard)
        }
    }

    fun toggleStar(uid: String, on: Boolean) {
        scope.launch { actions.star(uid, on) }
    }

    fun moveMessage(uid: String, to: Tab) {
        scope.launch { actions.moveMessage(uid, to) }
    }

    fun deleteMessage(uid: String) {
        scope.launch { actions.delete(listOf(uid)) }
    }

    private suspend fun deliver(address: String, text: String, subId: Int): Boolean {
        try {
            sendSms(address, text, subId)
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // SmsSender has already posted "Not sent"; the failed row shows in the list.
            Log.w(TAG, "Send failed", e)
            return false
        }
    }

    private fun toItems(list: List<MessageEntity>, starred: Set<String>): List<ConversationItem> {
        val now = clock()
        val multiSim = sims.size > 1
        val out = ArrayList<ConversationItem>(list.size + 4)
        var lastDay: java.time.LocalDate? = null
        for (m in list) {
            val at = Instant.ofEpochMilli(m.date).atZone(zone)
            if (at.toLocalDate() != lastDay) {
                lastDay = at.toLocalDate()
                out += ConversationItem.DateHeader(dayLabel(m.date, now, zone, dayLabels))
            }
            out += ConversationItem.Bubble(
                uid = m.uid,
                body = m.body,
                outgoing = m.box != BOX_INBOX,
                time = TIME_FORMAT.format(at),
                simLabel = if (multiSim) sims.firstOrNull { it.subId == m.subId }?.label else null,
                otp = m.otp,
                links = TextLinks.find(m.body),
                status = sendStatusOf(m.box, m.deliveryStatus),
                hasAttachment = m.hasAttachment,
                starred = m.uid in starred,
                tab = m.tab,
                canMoveToPromotions = Classifier.canMoveTo(protectedFromMask(m.protectedMask), Tab.PROMOTIONS),
            )
        }
        return out
    }

    class Factory(
        private val senderKey: String,
        private val openedFromTab: Tab?,
        private val dao: MessageDao,
        private val names: DisplayNames,
        private val sims: List<Sim>,
        private val defaultSubId: Int,
        private val sendSms: suspend (String, String, Int) -> Unit,
        private val actions: MessageActions,
        private val cancelNotification: (String) -> Unit,
        private val copyToClipboard: (String) -> Unit,
        private val dayLabels: DayLabels,
        private val scheduled: ScheduledRepository? = null,
        private val spamReporter: SpamReporter? = null,
        private val reportSpam: Flow<Boolean> = flowOf(false),
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ConversationViewModel(
            senderKey, openedFromTab, dao, names, sims, defaultSubId,
            sendSms, actions, cancelNotification, copyToClipboard, dayLabels,
            scheduled = scheduled, spamReporter = spamReporter, reportSpam = reportSpam,
        ) as T
    }

    private companion object {
        const val TAG = "ConversationVM"
        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    }
}

private val DAY_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val YEAR_FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** "Today", "Yesterday", "10 Dec", and "10 Dec 2025" for an earlier year. */
internal fun dayLabel(date: Long, now: Long, zone: ZoneId, labels: DayLabels): String {
    val day = Instant.ofEpochMilli(date).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when {
        day.toLocalDate() == today -> labels.today
        day.toLocalDate() == today.minusDays(1) -> labels.yesterday
        day.year == today.year -> DAY_FORMAT.format(day)
        else -> YEAR_FORMAT.format(day)
    }
}
