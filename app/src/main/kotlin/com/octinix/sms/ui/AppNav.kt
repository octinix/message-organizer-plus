package com.octinix.sms.ui

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.octinix.sms.AppGraph
import com.octinix.sms.ComposeIntent
import com.octinix.sms.ComposeRequest
import com.octinix.sms.R
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.sender.SenderParser
import com.octinix.sms.notify.NotificationActionReceiver
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.telephony.Sim
import com.octinix.sms.telephony.SimRepository
import com.octinix.sms.telephony.SmsSender
import com.octinix.sms.ui.backup.BackupScreen
import com.octinix.sms.ui.blocked.BlockedScreen
import com.octinix.sms.ui.blocked.BlockedViewModel
import com.octinix.sms.ui.compose.NewMessageScreen
import com.octinix.sms.ui.compose.NewMessageViewModel
import com.octinix.sms.ui.conversation.ConversationScreen
import com.octinix.sms.ui.conversation.ConversationViewModel
import com.octinix.sms.ui.conversation.DayLabels
import com.octinix.sms.ui.finance.FinanceDetailScreen
import com.octinix.sms.ui.finance.FinanceScreen
import com.octinix.sms.ui.finance.FinanceViewModel
import com.octinix.sms.ui.messages.MessagesScreen
import com.octinix.sms.ui.reminders.RemindersScreen
import com.octinix.sms.ui.reminders.RemindersViewModel
import com.octinix.sms.ui.messages.MessagesViewModel
import com.octinix.sms.ui.scheduled.ScheduledScreen
import com.octinix.sms.ui.scheduled.ScheduledViewModel
import com.octinix.sms.ui.search.SearchScreen
import com.octinix.sms.ui.search.SearchViewModel
import com.octinix.sms.ui.settings.QuickRepliesScreen
import com.octinix.sms.ui.settings.SettingsScreen

object Routes {
    const val MESSAGES = "messages"
    const val REMINDERS = "reminders"
    const val FINANCE = "finance"
    const val BUDGETS = "budgets"
    const val FINANCE_DETAIL = "finance/detail/{key}?today={today}"
    const val NEW_MESSAGE = "new"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val BLOCKED = "blocked"
    const val SCHEDULED = "scheduled"
    const val QUICK_REPLIES = "settings/quick-replies"
    const val BACKUP = "backup"
    const val NEW_MESSAGE_PATTERN = "new?to={to}&body={body}"
    const val CONVERSATION = "conversation/{senderKey}?tab={tab}&body={body}&focus={focus}"

    fun financeDetail(key: String, today: Boolean = false): String =
        "finance/detail/${Uri.encode(key)}" + if (today) "?today=true" else ""

    fun conversation(senderKey: String, tab: String? = null, body: String? = null, focus: String? = null): String {
        val args = listOfNotNull(
            tab?.let { "tab=${Uri.encode(it)}" },
            body?.takeIf { it.isNotBlank() }?.let { "body=${Uri.encode(it)}" },
            focus?.takeIf { it.isNotBlank() }?.let { "focus=${Uri.encode(it)}" },
        )
        return "conversation/${Uri.encode(senderKey)}" + if (args.isEmpty()) "" else "?" + args.joinToString("&")
    }

    fun newMessage(addresses: List<String>, body: String?): String {
        val args = listOfNotNull(
            addresses.takeIf { it.isNotEmpty() }?.let { "to=${Uri.encode(it.joinToString(","))}" },
            body?.takeIf { it.isNotBlank() }?.let { "body=${Uri.encode(it)}" },
        )
        return NEW_MESSAGE + if (args.isEmpty()) "" else "?" + args.joinToString("&")
    }
}

/** A conversation to open, from a notification tap. */
data class OpenRequest(val senderKey: String, val tab: String?)

private data class BottomItem(val route: String, val label: Int, val icon: ImageVector)

private val BOTTOM_ITEMS = listOf(
    BottomItem(Routes.MESSAGES, R.string.nav_messages, Icons.Default.Home),
    BottomItem(Routes.REMINDERS, R.string.nav_reminders, Icons.Default.Notifications),
    BottomItem(Routes.FINANCE, R.string.nav_finance, Icons.Default.AccountBox),
)

@Composable
fun AppNav(
    graph: AppGraph,
    openRequest: OpenRequest?,
    onOpenHandled: () -> Unit,
    composeRequest: ComposeRequest? = null,
    onComposeHandled: () -> Unit = {},
    routeRequest: String? = null,
    onRouteHandled: () -> Unit = {},
) {
    val nav = rememberNavController()
    val backEntry by nav.currentBackStackEntryAsState()
    val current = backEntry?.destination?.route

    // backEntry stays null until NavHost has set its graph, so a cold start waits for it.
    LaunchedEffect(openRequest, backEntry) {
        if (openRequest != null && backEntry != null) {
            nav.navigate(Routes.conversation(openRequest.senderKey, openRequest.tab))
            onOpenHandled()
        }
    }

    LaunchedEffect(routeRequest, backEntry) {
        if (routeRequest != null && backEntry != null) {
            if (routeRequest == Routes.REMINDERS) nav.navigate(Routes.REMINDERS) {
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            else if (routeRequest == Routes.FINANCE || routeRequest.startsWith("finance/detail/")) {
                nav.navigate(Routes.FINANCE) {
                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
                if (routeRequest != Routes.FINANCE) nav.navigate(routeRequest)
            }
            if (routeRequest == Routes.SCHEDULED) nav.navigate(Routes.SCHEDULED) { launchSingleTop = true }
            onRouteHandled()
        }
    }

    LaunchedEffect(composeRequest, backEntry) {
        if (composeRequest != null && backEntry != null) {
            val only = composeRequest.addresses.singleOrNull()
            // One recipient goes straight to that conversation; none or several fill the New message screen.
            if (only != null) {
                nav.navigate(Routes.conversation(SenderParser.parse(ComposeIntent.cleanAddress(only)).key, body = composeRequest.body))
            } else {
                nav.navigate(Routes.newMessage(composeRequest.addresses, composeRequest.body))
            }
            onComposeHandled()
        }
    }

    Scaffold(
        bottomBar = {
            if (BOTTOM_ITEMS.any { it.route == current }) {
                NavigationBar {
                    BOTTOM_ITEMS.forEach { item ->
                        NavigationBarItem(
                            selected = current == item.route,
                            onClick = {
                                nav.navigate(item.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(stringResource(item.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Routes.MESSAGES, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable(Routes.MESSAGES) {
                val appContext = LocalContext.current.applicationContext
                val simRepo = remember { SimRepository(appContext) }
                val vm: MessagesViewModel = viewModel(
                    factory = MessagesViewModel.Factory(graph.db.messages(), graph.db.userState(), graph.displayNames, graph.actions, graph.syncEngine.progress, { simRepo.active() }, simRepo.changes(), graph.spamReporter, graph.settings.reportSpam),
                )
                MessagesScreen(
                    viewModel = vm,
                    onOpenConversation = { nav.navigate(Routes.conversation(it)) },
                    onNewMessage = { nav.navigate(Routes.NEW_MESSAGE) },
                    onSearch = { nav.navigate(Routes.SEARCH) },
                    onBlocked = { nav.navigate(Routes.BLOCKED) },
                    onSettings = { nav.navigate(Routes.SETTINGS) },
                    onScheduled = { nav.navigate(Routes.SCHEDULED) },
                )
            }
            composable(Routes.REMINDERS) { entry ->
                val vm: RemindersViewModel = viewModel(entry, factory = RemindersViewModel.Factory(graph.reminderRepository))
                RemindersScreen(vm, onOpenMessage = { nav.navigate(Routes.conversation(it.senderKey, focus = it.uid)) })
            }
            composable(Routes.FINANCE) { entry ->
                val vm: FinanceViewModel = viewModel(entry, factory = graph.financeViewModelFactory())
                FinanceScreen(vm, onOpenInstrument = { nav.navigate(Routes.financeDetail(it)) }, onOpenBudgets = { nav.navigate(Routes.BUDGETS) })
            }
            composable(Routes.BUDGETS) {
                val owner = remember(it) { runCatching { nav.getBackStackEntry(Routes.FINANCE) }.getOrDefault(it) }
                val vm: FinanceViewModel = viewModel(owner, factory = graph.financeViewModelFactory())
                com.octinix.sms.ui.finance.BudgetsScreen(vm, onBack = { nav.popBackStack() })
            }
            composable(
                Routes.FINANCE_DETAIL,
                arguments = listOf(
                    navArgument("key") { type = NavType.StringType },
                    navArgument("today") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                // Shares the overview's view model, so the data is not rebuilt and Show/Hide is one state.
                val owner = remember(entry) { runCatching { nav.getBackStackEntry(Routes.FINANCE) }.getOrDefault(entry) }
                val vm: FinanceViewModel = viewModel(owner, factory = graph.financeViewModelFactory())
                FinanceDetailScreen(
                    vm,
                    key = entry.arguments?.getString("key").orEmpty(),
                    todayOnly = entry.arguments?.getBoolean("today") ?: false,
                    onBack = { nav.popBackStack() },
                    onOpenTransaction = { senderKey, uid -> nav.navigate(Routes.conversation(senderKey, focus = uid)) },
                )
            }
            composable(
                Routes.NEW_MESSAGE_PATTERN,
                arguments = listOf(
                    navArgument("to") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("body") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) { entry ->
                val to = entry.arguments?.getString("to")?.split(',')?.filter { it.isNotBlank() }.orEmpty()
                val initialBody = entry.arguments?.getString("body").orEmpty()
                val context = LocalContext.current.applicationContext
                val sims = remember { SimRepository(context) }
                val sender = remember { SmsSender(context, graph.db, graph.indexer, graph.providerSource) }
                // Read each time the route is entered so a SIM change or a new default is picked up.
                val simChoice = rememberSimChoice(entry, sims, graph.settings) ?: return@composable
                val activeSims = simChoice.active
                val defaultSubId = simChoice.preferredSubId
                val vm: NewMessageViewModel = viewModel(
                    factory = NewMessageViewModel.Factory(
                        contacts = graph.contacts,
                        sendSms = { address, text, subId -> sender.send(address, text, subId) },
                        defaultSubId = defaultSubId,
                        sims = activeSims,
                        initialAddresses = to,
                        initialBody = initialBody,
                        schedule = { address, text, subId, at -> graph.scheduledRepository.schedule(address, text, subId, at) },
                    ),
                )
                val askedExact by graph.settings.askedExactForScheduled.collectAsState(initial = true)
                val exactScope = rememberCoroutineScope()
                NewMessageScreen(
                    vm,
                    askExact = !askedExact && !graph.scheduledScheduler.canScheduleExact(),
                    onExactAsked = { exactScope.launch { graph.settings.setAskedExactForScheduled() } },
                    onBack = { nav.popBackStack() },
                    onOpenConversation = { key, body ->
                        nav.navigate(Routes.conversation(key, body = body)) { popUpTo(Routes.MESSAGES) }
                    },
                    onSent = { nav.popBackStack(Routes.MESSAGES, inclusive = false) },
                )
            }
            composable(Routes.SEARCH) {
                val vm: SearchViewModel = viewModel(factory = SearchViewModel.Factory(graph.db.messages(), graph.db.userState(), graph.displayNames))
                SearchScreen(
                    vm,
                    onBack = { nav.popBackStack() },
                    onOpenHit = { hit -> nav.navigate(Routes.conversation(hit.senderKey, focus = hit.uid)) },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    graph.settings,
                    onBack = { nav.popBackStack() },
                    onBlocked = { nav.navigate(Routes.BLOCKED) },
                    onBackup = { nav.navigate(Routes.BACKUP) },
                    onQuickReplies = { nav.navigate(Routes.QUICK_REPLIES) },
                    onRemindersChanged = graph::onRemindersChanged,
                )
            }
            composable(Routes.QUICK_REPLIES) {
                QuickRepliesScreen(graph.settings, onBack = { nav.popBackStack() })
            }
            composable(Routes.BACKUP) {
                BackupScreen(graph.backupRunner, graph.settings, onBack = { nav.popBackStack() })
            }
            composable(Routes.SCHEDULED) {
                val vm: ScheduledViewModel = viewModel(factory = ScheduledViewModel.Factory(graph.scheduledRepository, graph.displayNames))
                ScheduledScreen(vm, onBack = { nav.popBackStack() })
            }
            composable(Routes.BLOCKED) {
                val vm: BlockedViewModel = viewModel(
                    factory = BlockedViewModel.Factory(graph.db.messages(), graph.db.userState(), graph.displayNames, graph.actions),
                )
                BlockedScreen(vm, onBack = { nav.popBackStack() }, onOpenConversation = { nav.navigate(Routes.conversation(it)) })
            }
            composable(
                Routes.CONVERSATION,
                arguments = listOf(
                    navArgument("senderKey") { type = NavType.StringType },
                    navArgument("tab") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("body") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("focus") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) { entry ->
                val focus = entry.arguments?.getString("focus")?.takeIf { it.isNotBlank() }
                val prefill = entry.arguments?.getString("body")
                val senderKey = entry.arguments?.getString("senderKey").orEmpty()
                val tab = entry.arguments?.getString("tab")?.let { name -> Tab.entries.firstOrNull { it.name == name } }
                val context = LocalContext.current.applicationContext
                val sims = remember { SimRepository(context) }
                val sender = remember { SmsSender(context, graph.db, graph.indexer, graph.providerSource) }
                val simChoice = rememberSimChoice(entry, sims, graph.settings) ?: return@composable
                val activeSims = simChoice.active
                val defaultSubId = simChoice.preferredSubId
                val vm: ConversationViewModel = viewModel(
                    key = "conversation:$senderKey:$tab:$focus",
                    factory = ConversationViewModel.Factory(
                        senderKey = senderKey,
                        openedFromTab = tab,
                        dao = graph.db.messages(),
                        names = graph.displayNames,
                        sims = activeSims,
                        defaultSubId = defaultSubId,
                        actions = graph.actions,
                        sendSms = { address, text, subId -> sender.send(address, text, subId) },
                        cancelNotification = graph.notifier::cancel,
                        copyToClipboard = { otp ->
                            NotificationActionReceiver.copySensitive(context, otp)
                            Toast.makeText(context, R.string.otp_copied, Toast.LENGTH_SHORT).show()
                        },
                        dayLabels = DayLabels(context.getString(R.string.date_today), context.getString(R.string.date_yesterday)),
                        scheduled = graph.scheduledRepository,
                        spamReporter = graph.spamReporter,
                        reportSpam = graph.settings.reportSpam,
                    ),
                )
                val showBalance by graph.settings.showChatBalance.collectAsState(initial = true)
                val quickReplies by graph.settings.quickReplies.collectAsState(initial = emptyList())
                val askedExact by graph.settings.askedExactForScheduled.collectAsState(initial = true)
                val exactScope = rememberCoroutineScope()
                ConversationScreen(
                    vm, onBack = { nav.popBackStack() }, initialBody = prefill, focusUid = focus, showBalance = showBalance, quickReplies = quickReplies,
                    askExact = !askedExact && !graph.scheduledScheduler.canScheduleExact(),
                    onExactAsked = { exactScope.launch { graph.settings.setAskedExactForScheduled() } },
                )
            }
        }
    }
}

private class SimChoice(val active: List<Sim>, val preferredSubId: Int)

/**
 * The active SIMs and the one a send uses by default, read each time [key] (the route entry) is entered.
 * Null until the saved default has loaded, so nothing is created with a stale default and nothing blocks.
 */
@Composable
private fun rememberSimChoice(key: Any, sims: SimRepository, settings: SettingsStore): SimChoice? {
    val saved by settings.defaultSimSubId.collectAsState(initial = null)
    val value = saved ?: return null
    return remember(key, value) { SimChoice(sims.active(), sims.preferredSubId(value)) }
}
