package com.octinix.sms.ui.messages

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.data.DisplayNames
import com.octinix.sms.data.MessageActions
import com.octinix.sms.data.SpamReport
import com.octinix.sms.data.SpamReporter
import com.octinix.sms.data.db.MessageDao
import com.octinix.sms.data.db.UserStateDao
import com.octinix.sms.data.initials
import com.octinix.sms.data.sync.ImportProgress
import com.octinix.sms.telephony.Sim
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val BOX_INBOX = 1

enum class HomeTab { PERSONAL, TRANSACTIONS, PROMOTIONS, STARRED }

/** [id] is unique per list row: the message uid for starred rows, the sender key for conversations. */
data class ConversationUi(
    val id: String,
    val senderKey: String,
    val name: String,
    val initials: String,
    val preview: String,
    val time: String,
    val unread: Int,
    val photoUri: Uri? = null,
    /** The user's own name for the sender, blank when none; the rename dialog starts from it. */
    val customName: String? = null,
    /** 0-based slot of the SIM the thread's latest message used; null when unknown or only one SIM is active. */
    val simIndex: Int? = null,
)

data class TabCounts(val conversations: Int, val unread: Int)

@OptIn(ExperimentalCoroutinesApi::class)
class MessagesViewModel(
    private val dao: MessageDao,
    private val userState: UserStateDao,
    private val names: DisplayNames,
    private val actions: MessageActions,
    progress: StateFlow<ImportProgress>,
    scope: CoroutineScope? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    /** The active SIMs; empty when unknown. */
    private val sims: () -> List<Sim> = { emptyList() },
    /** Emits when the active SIMs may have changed; the rows re-read [sims]. */
    private val simChanges: Flow<Unit> = flowOf(Unit),
    private val spamReporter: SpamReporter? = null,
    reportSpam: Flow<Boolean> = flowOf(false),
) : ViewModel() {
    private val scope: CoroutineScope = scope ?: viewModelScope

    /** The "Report spam to TRAI" setting; the menu entry shows only while it is on. */
    val canReport: StateFlow<Boolean> = reportSpam.stateIn(this.scope, SharingStarted.Eagerly, false)

    /** The complaint for the newest received message of this sender, or null when there is none to report. */
    suspend fun reportFor(senderKey: String): SpamReport? = spamReporter?.forSender(senderKey)

    fun sendReport(report: SpamReport, alsoBlock: Boolean) {
        val reporter = spamReporter ?: return
        scope.launch {
            try {
                reporter.send(report, alsoBlock)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MessagesVM", "Spam report failed", e)
            }
        }
    }

    private val _selectedTab = MutableStateFlow(HomeTab.PERSONAL)
    val selectedTab: StateFlow<HomeTab> = _selectedTab.asStateFlow()

    val importProgress: StateFlow<ImportProgress> = progress

    private val _unreadOnly = MutableStateFlow(false)

    /** Hide conversations with nothing unread. Per session, kept across tab switches. */
    val unreadOnly: StateFlow<Boolean> = _unreadOnly.asStateFlow()

    private val tabRows: StateFlow<List<ConversationUi>> = _selectedTab
        .flatMapLatest { tab ->
            when (tab) {
                HomeTab.STARRED -> combine(dao.starred(), userState.allPrefs(), names.contactsVersion, simChanges) { list, prefs, _, _ ->
                    val byKey = prefs.associateBy { it.senderKey }
                    val active = sims()
                    list.map { m ->
                        val name = names.resolve(m.senderKey, m.senderKind, byKey[m.senderKey])
                        ConversationUi(m.uid, m.senderKey, name, initials(name), m.body, formatTime(m.date, clock(), zone), if (m.read) 0 else 1, names.photoUri(m.senderKey, m.senderKind), byKey[m.senderKey]?.customName, simIndexOf(active, m.subId))
                    }
                }
                else -> combine(dao.conversations(tab.toTab()), userState.allPrefs(), names.contactsVersion, simChanges) { list, prefs, _, _ ->
                    val byKey = prefs.associateBy { it.senderKey }
                    val active = sims()
                    list.map { c ->
                        val name = names.resolve(c.senderKey, c.senderKind, byKey[c.senderKey])
                        ConversationUi(c.senderKey, c.senderKey, name, initials(name), c.preview, formatTime(c.lastDate, clock(), zone), c.unread, names.photoUri(c.senderKey, c.senderKind), byKey[c.senderKey]?.customName, simIndexOf(active, c.subId))
                    }
                }
            }
        }
        .stateIn(this.scope, SharingStarted.Eagerly, emptyList())

    /** The shown tab's rows, without the read ones while [unreadOnly] is on. */
    val rows: StateFlow<List<ConversationUi>> = combine(tabRows, _unreadOnly) { list, only ->
        if (only) list.filter { it.unread > 0 } else list
    }.stateIn(this.scope, SharingStarted.Eagerly, emptyList())

    /** Conversation (distinct sender) and unread-conversation counts of the shown tab, before the filter. */
    val counts: StateFlow<TabCounts> = tabRows
        .map { list -> TabCounts(list.distinctBy { it.senderKey }.size, list.filter { it.unread > 0 }.distinctBy { it.senderKey }.size) }
        .stateIn(this.scope, SharingStarted.Eagerly, TabCounts(0, 0))

    /** Per tab, the number of conversations with an unread message. */
    val tabBadges: StateFlow<Map<HomeTab, Int>> = combine(dao.unreadByTab(), dao.starredUnreadConversations()) { byTab, starred ->
        byTab.mapKeys { it.key.toHomeTab() } + (HomeTab.STARRED to starred)
    }.stateIn(this.scope, SharingStarted.Eagerly, emptyMap())

    init {
        // The filter turns itself off once the shown tab has nothing unread left.
        this.scope.launch {
            counts.collect { if (it.unread == 0) _unreadOnly.value = false }
        }
    }

    fun setUnreadOnly(on: Boolean) {
        // Nothing to show when the tab has no unread conversation, so the filter stays off.
        _unreadOnly.value = on && counts.value.unread > 0
    }

    fun select(tab: HomeTab) {
        _selectedTab.value = tab
    }

    /** Reads every unread message of the sender; for an all-read conversation, marks the newest received message unread (the newest message if none was received). */
    fun toggleRead(senderKey: String) {
        scope.launch {
            val unread = dao.unreadBySender(senderKey)
            if (unread.isNotEmpty()) {
                actions.setRead(unread.map { it.uid }, true)
            } else {
                val all = dao.bySender(senderKey)
                // Prefer the newest received message: marking a message you sent as unread makes no sense.
                (all.lastOrNull { it.box == BOX_INBOX } ?: all.lastOrNull())?.let { actions.setRead(listOf(it.uid), false) }
            }
        }
    }

    /** Marks every unread message in the shown tab read. Not for Starred, which is not a classifier tab. */
    fun markTabRead() {
        val tab = _selectedTab.value
        if (tab == HomeTab.STARRED) return
        scope.launch { actions.markTabRead(tab.toTab()) }
    }

    fun unstar(uid: String) {
        scope.launch { actions.star(uid, false) }
    }

    fun deleteMessage(uid: String) {
        scope.launch { actions.delete(listOf(uid)) }
    }

    fun moveSender(senderKey: String, to: Tab) {
        scope.launch { actions.moveSender(senderKey, to) }
    }

    fun rename(senderKey: String, name: String?) {
        scope.launch { actions.rename(senderKey, name) }
    }

    fun block(senderKey: String) {
        scope.launch { actions.block(senderKey, true) }
    }

    fun deleteConversation(senderKey: String) {
        scope.launch { actions.deleteConversation(senderKey) }
    }

    class Factory(
        private val dao: MessageDao,
        private val userState: UserStateDao,
        private val names: DisplayNames,
        private val actions: MessageActions,
        private val progress: StateFlow<ImportProgress>,
        private val sims: () -> List<Sim> = { emptyList() },
        private val simChanges: Flow<Unit> = flowOf(Unit),
        private val spamReporter: SpamReporter? = null,
        private val reportSpam: Flow<Boolean> = flowOf(false),
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = MessagesViewModel(dao, userState, names, actions, progress, sims = sims, simChanges = simChanges, spamReporter = spamReporter, reportSpam = reportSpam) as T
    }
}

/** Position (0 based, by slot) of the SIM with this subscription, or null when it is unknown or fewer than two SIMs are active (no point marking the SIM). */
internal fun simIndexOf(active: List<Sim>, subId: Int): Int? =
    if (active.size < 2) null else active.sortedBy { it.slot }.indexOfFirst { it.subId == subId }.takeIf { it >= 0 }

private fun HomeTab.toTab(): Tab = when (this) {
    HomeTab.PERSONAL -> Tab.PERSONAL
    HomeTab.TRANSACTIONS -> Tab.TRANSACTIONS
    HomeTab.PROMOTIONS -> Tab.PROMOTIONS
    HomeTab.STARRED -> error("Starred is not a classifier tab")
}

private fun Tab.toHomeTab(): HomeTab = when (this) {
    Tab.PERSONAL -> HomeTab.PERSONAL
    Tab.TRANSACTIONS -> HomeTab.TRANSACTIONS
    Tab.PROMOTIONS -> HomeTab.PROMOTIONS
}

private val CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val DAY_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val YEAR_FORMAT = DateTimeFormatter.ofPattern("d MMM yy", Locale.ENGLISH)

/** "10:42" for today, "Yesterday", "10 Dec", and "10 Dec 25" for an earlier year. */
internal fun formatTime(date: Long, now: Long, zone: ZoneId): String {
    val day = Instant.ofEpochMilli(date).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when {
        day.toLocalDate() == today -> CLOCK_FORMAT.format(day)
        day.toLocalDate() == today.minusDays(1) -> "Yesterday"
        day.year == today.year -> DAY_FORMAT.format(day)
        else -> YEAR_FORMAT.format(day)
    }
}
