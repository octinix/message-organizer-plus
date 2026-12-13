package com.octinix.sms.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "settings")

val DEFAULT_QUICK_REPLIES: List<String> =
    listOf("Ok", "On my way", "Call you later", "Thanks", "Busy now, will call back")

class SettingsStore(private val context: Context) {
    private val importedKey = booleanPreferencesKey("imported")

    val imported: Flow<Boolean> = context.dataStore.data.map { it[importedKey] ?: false }

    suspend fun setImported() {
        context.dataStore.edit { it[importedKey] = true }
    }

    private val otpKey = stringPreferencesKey("otp_auto_delete")
    private val deliveryReportsKey = booleanPreferencesKey("delivery_reports")

    val otpAutoDelete: Flow<OtpAutoDelete> = context.dataStore.data.map { prefs ->
        OtpAutoDelete.entries.firstOrNull { it.name == prefs[otpKey] } ?: OtpAutoDelete.OFF
    }

    suspend fun setOtpAutoDelete(v: OtpAutoDelete) {
        context.dataStore.edit { it[otpKey] = v.name }
    }

    /** Whether sent messages ask the carrier for a delivery report. On by default. */
    val deliveryReports: Flow<Boolean> = context.dataStore.data.map { it[deliveryReportsKey] ?: true }

    suspend fun setDeliveryReports(on: Boolean) {
        context.dataStore.edit { it[deliveryReportsKey] = on }
    }

    private val notifyPromotionsKey = booleanPreferencesKey("notify_promotions")

    /** Whether promotional messages raise a (silent) notification. Off by default. */
    val notifyPromotions: Flow<Boolean> = context.dataStore.data.map { it[notifyPromotionsKey] ?: false }

    suspend fun setNotifyPromotions(on: Boolean) {
        context.dataStore.edit { it[notifyPromotionsKey] = on }
    }

    private val defaultSimKey = intPreferencesKey("default_sim_sub_id")

    /** Subscription id chosen as the default SIM for sending, or -1 to follow the phone default. */
    val defaultSimSubId: Flow<Int> = context.dataStore.data.map { it[defaultSimKey] ?: -1 }

    suspend fun setDefaultSimSubId(subId: Int) {
        context.dataStore.edit { it[defaultSimKey] = subId }
    }

    private val autoBackupKey = stringPreferencesKey("auto_backup_interval")
    private val backupFolderKey = stringPreferencesKey("backup_folder_uri")
    private val lastBackupAtKey = longPreferencesKey("last_auto_backup_at")
    private val lastBackupResultKey = stringPreferencesKey("last_auto_backup_result")

    val autoBackupInterval: Flow<AutoBackupInterval> = context.dataStore.data.map { prefs ->
        AutoBackupInterval.entries.firstOrNull { it.name == prefs[autoBackupKey] } ?: AutoBackupInterval.OFF
    }

    suspend fun setAutoBackupInterval(v: AutoBackupInterval) {
        context.dataStore.edit { it[autoBackupKey] = v.name }
    }

    /** Tree URI of the folder automatic backups go to, or null when none is chosen. */
    val backupFolderUri: Flow<String?> = context.dataStore.data.map { it[backupFolderKey] }

    suspend fun setBackupFolderUri(uri: String?) {
        context.dataStore.edit { if (uri == null) it.remove(backupFolderKey) else it[backupFolderKey] = uri }
    }

    /** Time (ms) of the last automatic backup run, or null if none ran yet. */
    val lastAutoBackupAt: Flow<Long?> = context.dataStore.data.map { it[lastBackupAtKey] }

    val lastAutoBackupResult: Flow<String?> = context.dataStore.data.map { it[lastBackupResultKey] }

    suspend fun recordAutoBackup(at: Long, result: String) {
        context.dataStore.edit {
            it[lastBackupAtKey] = at
            it[lastBackupResultKey] = result
        }
    }

    private val darkModeKey = stringPreferencesKey("dark_mode")
    private val themeIdKey = stringPreferencesKey("theme_id")

    val darkMode: Flow<DarkMode> = context.dataStore.data.map { prefs ->
        DarkMode.entries.firstOrNull { it.name == prefs[darkModeKey] } ?: DarkMode.SYSTEM
    }

    suspend fun setDarkMode(v: DarkMode) {
        context.dataStore.edit { it[darkModeKey] = v.name }
    }

    /** Id of the chosen theme; an id no longer registered resolves to Classic in `Designs.byId`. */
    val themeId: Flow<String> = context.dataStore.data.map { it[themeIdKey] ?: "classic" }

    suspend fun setThemeId(id: String) {
        context.dataStore.edit { it[themeIdKey] = id }
    }

    private val showChatBalanceKey = booleanPreferencesKey("show_chat_balance")
    private val otpLockHiddenKey = booleanPreferencesKey("otp_lock_hidden")
    private val reminderAlertsKey = booleanPreferencesKey("reminder_alerts")
    private val reminderLastFiredKey = longPreferencesKey("reminder_last_fired")
    private val budgetAlertsKey = booleanPreferencesKey("budget_alerts")
    private val reportSpamKey = booleanPreferencesKey("report_spam")
    private val fastagLowBalanceKey = intPreferencesKey("fastag_low_balance")

    /** Whether a conversation shows the latest account balance under the top bar. On by default. */
    val showChatBalance: Flow<Boolean> = context.dataStore.data.map { it[showChatBalanceKey] ?: true }

    suspend fun setShowChatBalance(on: Boolean) {
        context.dataStore.edit { it[showChatBalanceKey] = on }
    }

    /** Whether an OTP notification hides the code on the lock screen. On by default. */
    val otpLockHidden: Flow<Boolean> = context.dataStore.data.map { it[otpLockHiddenKey] ?: true }

    suspend fun setOtpLockHidden(on: Boolean) {
        context.dataStore.edit { it[otpLockHiddenKey] = on }
    }

    /** Whether bill and recharge reminders raise alerts. On by default. */
    val reminderAlerts: Flow<Boolean> = context.dataStore.data.map { it[reminderAlertsKey] ?: true }

    suspend fun setReminderAlerts(on: Boolean) {
        context.dataStore.edit { it[reminderAlertsKey] = on }
    }

    /** Whether a category reaching 80 or 100 percent of its budget raises an alert. On by default. */
    val budgetAlerts: Flow<Boolean> = context.dataStore.data.map { it[budgetAlertsKey] ?: true }

    suspend fun setBudgetAlerts(on: Boolean) {
        context.dataStore.edit { it[budgetAlertsKey] = on }
    }

    /** Whether received texts of the last 7 days can be reported to TRAI (1909). Off by default. */
    val reportSpam: Flow<Boolean> = context.dataStore.data.map { it[reportSpamKey] ?: false }

    suspend fun setReportSpam(on: Boolean) {
        context.dataStore.edit { it[reportSpamKey] = on }
    }

    /** Epoch millis up to which reminder alerts have been posted; 0 until the first schedule. */
    val reminderLastFired: Flow<Long> = context.dataStore.data.map { it[reminderLastFiredKey] ?: 0L }

    suspend fun setReminderLastFired(at: Long) {
        context.dataStore.edit { it[reminderLastFiredKey] = at }
    }

    /** FASTag balance (rupees) under which a low balance line shows. */
    val fastagLowBalance: Flow<Int> = context.dataStore.data.map { it[fastagLowBalanceKey] ?: 200 }

    suspend fun setFastagLowBalance(rupees: Int) {
        context.dataStore.edit { it[fastagLowBalanceKey] = rupees }
    }

    private val quickRepliesKey = stringPreferencesKey("quick_replies")

    private fun decodeReplies(raw: String?): List<String>? = raw?.let {
        try {
            val a = JSONArray(it)
            (0 until a.length()).map { i -> a.getString(i) }
        } catch (e: org.json.JSONException) {
            null
        }
    }

    /** Canned replies shown above the composer, as a JSON array string. Defaults until the owner edits them. */
    val quickReplies: Flow<List<String>> = context.dataStore.data.map { decodeReplies(it[quickRepliesKey]) ?: DEFAULT_QUICK_REPLIES }

    suspend fun setQuickReplies(list: List<String>) {
        context.dataStore.edit { it[quickRepliesKey] = JSONArray(list).toString() }
    }

    /** The saved list, or null while the owner has never edited it. */
    suspend fun quickRepliesIfSet(): List<String>? = decodeReplies(context.dataStore.data.first()[quickRepliesKey])

    /** Back to the defaults. */
    internal suspend fun resetQuickReplies() {
        context.dataStore.edit { it.remove(quickRepliesKey) }
    }

    private val askedExactForScheduledKey = booleanPreferencesKey("asked_exact_for_scheduled")

    /** True once the exact alarm explanation was shown for scheduled messages, so it asks only once. */
    val askedExactForScheduled: Flow<Boolean> = context.dataStore.data.map { it[askedExactForScheduledKey] ?: false }

    suspend fun setAskedExactForScheduled() {
        context.dataStore.edit { it[askedExactForScheduledKey] = true }
    }

    private val installIdKey = stringPreferencesKey("install_id")

    /** Random id of this install, created on first read. Never exported: it tells a foreign state file apart. */
    suspend fun installId(): String {
        context.dataStore.data.first()[installIdKey]?.let { return it }
        var id = ""
        context.dataStore.edit { prefs ->
            id = prefs[installIdKey] ?: UUID.randomUUID().toString().also { prefs[installIdKey] = it }
        }
        return id
    }

    /** Overrides the install id; for tests that play a second phone. */
    internal suspend fun setInstallId(id: String) {
        context.dataStore.edit { it[installIdKey] = id }
    }

    /**
     * The keys that follow the user to a new phone. Per-phone keys (`imported`, `default_sim_sub_id`,
     * `backup_folder_uri`, `auto_backup_interval`, the last-backup pair, `reminder_last_fired`, `install_id`)
     * are left out on purpose. Only keys that were set are exported.
     */
    private val stringSyncKeys = listOf(themeIdKey, darkModeKey, otpKey)
    private val boolSyncKeys = listOf(deliveryReportsKey, notifyPromotionsKey, showChatBalanceKey, otpLockHiddenKey, reminderAlertsKey, budgetAlertsKey, reportSpamKey)

    suspend fun exportSyncable(): JSONObject = syncableOf(context.dataStore.data.first())

    /** The exported settings as text, changing whenever one of them does; for change detection. */
    val syncableText: Flow<String> = context.dataStore.data.map { syncableOf(it).toString() }

    private fun syncableOf(prefs: androidx.datastore.preferences.core.Preferences): JSONObject = JSONObject().apply {
        stringSyncKeys.forEach { k -> prefs[k]?.let { put(k.name, it) } }
        boolSyncKeys.forEach { k -> prefs[k]?.let { put(k.name, it) } }
        prefs[fastagLowBalanceKey]?.let { put(fastagLowBalanceKey.name, it) }
    }

    suspend fun importSyncable(json: JSONObject) {
        context.dataStore.edit { prefs ->
            stringSyncKeys.forEach { k -> (json.opt(k.name) as? String)?.let { prefs[k] = it } }
            boolSyncKeys.forEach { k -> (json.opt(k.name) as? Boolean)?.let { prefs[k] = it } }
            (json.opt(fastagLowBalanceKey.name) as? Number)?.let { prefs[fastagLowBalanceKey] = it.toInt() }
        }
    }
}
