package com.octinix.sms.ui.settings

import android.content.ActivityNotFoundException
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.octinix.sms.ui.components.SmsTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.octinix.sms.BuildConfig
import com.octinix.sms.R
import com.octinix.sms.data.DarkMode
import com.octinix.sms.data.OtpAutoDelete
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.telephony.DefaultSmsRole
import com.octinix.sms.telephony.SimRepository
import com.octinix.sms.ui.theme.Designs
import com.octinix.sms.ui.theme.resolveDark
import kotlinx.coroutines.launch

private fun DarkMode.label(): Int = when (this) {
    DarkMode.SYSTEM -> R.string.settings_dark_mode_system
    DarkMode.LIGHT -> R.string.settings_dark_mode_light
    DarkMode.DARK -> R.string.settings_dark_mode_dark
}

private fun OtpAutoDelete.label(): Int = when (this) {
    OtpAutoDelete.OFF -> R.string.settings_otp_off
    OtpAutoDelete.HOUR_1 -> R.string.settings_otp_hour_1
    OtpAutoDelete.HOURS_24 -> R.string.settings_otp_hours_24
    OtpAutoDelete.DAYS_7 -> R.string.settings_otp_days_7
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: SettingsStore, onBack: () -> Unit, onBlocked: () -> Unit, onBackup: () -> Unit, onQuickReplies: () -> Unit = {}, onRemindersChanged: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val otp by settings.otpAutoDelete.collectAsState(initial = OtpAutoDelete.OFF)
    val reports by settings.deliveryReports.collectAsState(initial = true)
    val notifyPromos by settings.notifyPromotions.collectAsState(initial = false)
    val otpLockHidden by settings.otpLockHidden.collectAsState(initial = true)
    val reminderAlerts by settings.reminderAlerts.collectAsState(initial = true)
    val budgetAlerts by settings.budgetAlerts.collectAsState(initial = true)
    val reportSpam by settings.reportSpam.collectAsState(initial = false)
    val fastagLow by settings.fastagLowBalance.collectAsState(initial = 200)
    val chatBalance by settings.showChatBalance.collectAsState(initial = true)
    var pickingFastag by remember { mutableStateOf(false) }
    val darkMode by settings.darkMode.collectAsState(initial = DarkMode.SYSTEM)
    val themeId by settings.themeId.collectAsState(initial = Designs.CLASSIC.id)
    var pickingDarkMode by remember { mutableStateOf(false) }
    var pickingTheme by remember { mutableStateOf(false) }
    var pickingOtp by remember { mutableStateOf(false) }
    var pickingSim by remember { mutableStateOf(false) }
    val sims = remember { SimRepository(context).active() }
    val savedSim by settings.defaultSimSubId.collectAsState(initial = SimRepository.PHONE_DEFAULT)
    val simChoice = sims.firstOrNull { it.subId == savedSim }
    val isDefault = remember { DefaultSmsRole.isHeld(context) }
    var missing by remember { mutableStateOf(missingPermissions(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { missing = missingPermissions(context) }
    val missingNames = missing.map { stringResource(it) }.joinToString(", ")

    Scaffold(
        topBar = {
            SmsTopBar(stringResource(R.string.menu_settings), onBack = onBack)
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(R.string.settings_appearance),
                modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            SettingRow(
                title = stringResource(R.string.settings_dark_mode),
                subtitle = stringResource(darkMode.label()),
                modifier = Modifier.clickable { pickingDarkMode = true },
            )
            if (Designs.all.size > 1) {
                SettingRow(
                    title = stringResource(R.string.settings_theme),
                    subtitle = stringResource(Designs.byId(themeId).nameRes),
                    modifier = Modifier.clickable { pickingTheme = true },
                )
            }
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_otp_title),
                subtitle = stringResource(otp.label()) + ". " + stringResource(R.string.settings_otp_note),
                modifier = Modifier.clickable { pickingOtp = true },
            )
            HorizontalDivider()
            if (sims.size >= 2) {
                SettingRow(
                    title = stringResource(R.string.settings_default_sim),
                    subtitle = (simChoice?.label ?: stringResource(R.string.settings_default_sim_phone)) + ". " + stringResource(R.string.settings_default_sim_note),
                    modifier = Modifier.clickable { pickingSim = true },
                )
                HorizontalDivider()
            }
            SettingRow(
                title = stringResource(R.string.settings_delivery_reports),
                subtitle = stringResource(R.string.settings_delivery_reports_note),
                modifier = Modifier.toggleable(value = reports, role = Role.Switch, onValueChange = { scope.launch { settings.setDeliveryReports(it) } }),
                trailing = { Switch(checked = reports, onCheckedChange = null) },
            )
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_notify_promotions),
                subtitle = stringResource(R.string.settings_notify_promotions_note),
                modifier = Modifier.toggleable(value = notifyPromos, role = Role.Switch, onValueChange = { scope.launch { settings.setNotifyPromotions(it) } }),
                trailing = { Switch(checked = notifyPromos, onCheckedChange = null) },
            )
            HorizontalDivider()
            Text(
                stringResource(R.string.settings_section_notifications),
                modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            SettingRow(
                title = stringResource(R.string.settings_otp_lock_hidden),
                subtitle = stringResource(R.string.settings_otp_lock_hidden_note),
                modifier = Modifier.toggleable(value = otpLockHidden, role = Role.Switch, onValueChange = { scope.launch { settings.setOtpLockHidden(it) } }),
                trailing = { Switch(checked = otpLockHidden, onCheckedChange = null) },
            )
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_reminder_alerts),
                subtitle = stringResource(R.string.settings_reminder_alerts_note),
                modifier = Modifier.toggleable(value = reminderAlerts, role = Role.Switch, onValueChange = { scope.launch { settings.setReminderAlerts(it); onRemindersChanged() } }),
                trailing = { Switch(checked = reminderAlerts, onCheckedChange = null) },
            )
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_budget_alerts),
                subtitle = stringResource(R.string.settings_budget_alerts_note),
                modifier = Modifier.toggleable(value = budgetAlerts, role = Role.Switch, onValueChange = { scope.launch { settings.setBudgetAlerts(it) } }),
                trailing = { Switch(checked = budgetAlerts, onCheckedChange = null) },
            )
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_report_spam),
                subtitle = stringResource(R.string.settings_report_spam_note),
                modifier = Modifier.toggleable(value = reportSpam, role = Role.Switch, onValueChange = { scope.launch { settings.setReportSpam(it) } }),
                trailing = { Switch(checked = reportSpam, onCheckedChange = null) },
            )
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_fastag_low),
                subtitle = stringResource(R.string.settings_fastag_low_note, fastagLow),
                modifier = Modifier.clickable { pickingFastag = true },
            )
            HorizontalDivider()
            Text(
                stringResource(R.string.settings_section_conversations),
                modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            SettingRow(
                title = stringResource(R.string.settings_chat_balance),
                subtitle = stringResource(R.string.settings_chat_balance_note),
                modifier = Modifier.toggleable(value = chatBalance, role = Role.Switch, onValueChange = { scope.launch { settings.setShowChatBalance(it) } }),
                trailing = { Switch(checked = chatBalance, onCheckedChange = null) },
            )
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_notifications),
                subtitle = stringResource(R.string.settings_notifications_note),
                modifier = Modifier.clickable { openNotificationSettings(context) },
            )
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_permissions),
                subtitle = if (missing.isEmpty()) {
                    stringResource(R.string.settings_permissions_all)
                } else {
                    stringResource(R.string.settings_permissions_missing, missingNames)
                },
                modifier = Modifier.clickable { openAppSettings(context) },
            )
            HorizontalDivider()
            SettingRow(title = stringResource(R.string.settings_blocked), subtitle = null, modifier = Modifier.clickable(onClick = onBlocked))
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_quick_replies),
                subtitle = stringResource(R.string.settings_quick_replies_note),
                modifier = Modifier.clickable(onClick = onQuickReplies),
            )
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_backup),
                subtitle = stringResource(R.string.settings_backup_note),
                modifier = Modifier.clickable(onClick = onBackup),
            )
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_default_sms),
                subtitle = stringResource(if (isDefault) R.string.settings_default_sms_yes else R.string.settings_default_sms_no),
                modifier = Modifier,
            )
            HorizontalDivider()
            SettingRow(
                title = stringResource(R.string.settings_about),
                subtitle = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                modifier = Modifier,
            )
        }
    }

    if (pickingSim) {
        val options: List<Pair<Int, String>> =
            listOf(SimRepository.PHONE_DEFAULT to stringResource(R.string.settings_default_sim_phone)) + sims.map { it.subId to it.label }
        val current = simChoice?.subId ?: SimRepository.PHONE_DEFAULT
        AlertDialog(
            onDismissRequest = { pickingSim = false },
            title = { Text(stringResource(R.string.settings_default_sim)) },
            text = {
                Column {
                    options.forEach { (subId, label) ->
                        Row(
                            Modifier.fillMaxWidth().selectable(
                                selected = subId == current,
                                role = Role.RadioButton,
                                onClick = { scope.launch { settings.setDefaultSimSubId(subId) }; pickingSim = false },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = subId == current, onClick = null)
                            Text(label, Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickingSim = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (pickingDarkMode) {
        ChoiceDialog(
            title = stringResource(R.string.settings_dark_mode),
            options = DarkMode.entries,
            selected = darkMode,
            label = { stringResource(it.label()) },
            onPick = { scope.launch { settings.setDarkMode(it) }; pickingDarkMode = false },
            onDismiss = { pickingDarkMode = false },
        )
    }
    if (pickingTheme) {
        ChoiceDialog(
            title = stringResource(R.string.settings_theme),
            options = Designs.all,
            selected = Designs.byId(themeId),
            label = { stringResource(it.nameRes) },
            leading = { design -> ThemePreview(design, resolveDark(darkMode, design.supportedModes, isSystemInDarkTheme())) },
            onPick = { scope.launch { settings.setThemeId(it.id) }; pickingTheme = false },
            onDismiss = { pickingTheme = false },
        )
    }
    if (pickingFastag) {
        ChoiceDialog(
            title = stringResource(R.string.settings_fastag_low),
            options = listOf(100, 200, 500, 1000),
            selected = fastagLow,
            label = { "₹$it" },
            onPick = { scope.launch { settings.setFastagLowBalance(it) }; pickingFastag = false },
            onDismiss = { pickingFastag = false },
        )
    }
    if (pickingOtp) {
        AlertDialog(
            onDismissRequest = { pickingOtp = false },
            title = { Text(stringResource(R.string.settings_otp_title)) },
            text = {
                Column {
                    OtpAutoDelete.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().selectable(
                                selected = option == otp,
                                role = Role.RadioButton,
                                onClick = { scope.launch { settings.setOtpAutoDelete(option) }; pickingOtp = false },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option == otp, onClick = null)
                            Text(stringResource(option.label()), Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickingOtp = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    leading: (@Composable (T) -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = option == selected, role = Role.RadioButton, onClick = { onPick(option) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(label(option), Modifier.weight(1f).padding(start = 12.dp, top = 12.dp, bottom = 12.dp))
                        leading?.invoke(option)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun SettingRow(title: String, subtitle: String?, modifier: Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.invoke()
    }
}

private fun openNotificationSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // No settings app to show the channels; nothing else to offer.
    }
}

/** Labels of the optional permissions the user has not granted. */
private fun missingPermissions(context: android.content.Context): List<Int> {
    fun denied(permission: String) = ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
    return buildList {
        if (denied(Manifest.permission.READ_CONTACTS)) add(R.string.settings_permission_contacts)
        if (Build.VERSION.SDK_INT >= 33 && denied(Manifest.permission.POST_NOTIFICATIONS)) add(R.string.settings_permission_notifications)
        if (denied(Manifest.permission.READ_PHONE_STATE)) add(R.string.settings_permission_phone)
    }
}

private fun openAppSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // No settings app to show; nothing else to offer.
    }
}
