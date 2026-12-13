package com.octinix.sms.data.userstate

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class FlagEntry(val fp: String, val starred: Boolean, val manualTab: String?, val pendingSince: Long?)
data class PrefEntry(val senderKey: String, val customName: String?, val overrideTab: String?, val blocked: Boolean)
data class StateEntry(val key: String, val state: String, val snoozeUntil: Long?, val updatedAt: Long)
data class ManualEntry(
    val title: String,
    val dueAt: Long,
    val note: String?,
    val doneAt: Long?,
    val snoozeUntil: Long?,
    val createdAt: Long,
)

data class OverrideEntry(val counterparty: String, val category: String, val updatedAt: Long)
data class BudgetEntry(val category: String, val monthlyLimit: String, val updatedAt: Long)

data class ScheduledEntry(
    val address: String,
    val body: String,
    val subId: Int,
    val sendAt: Long,
    val createdAt: Long,
    val state: String,
) {
    fun toJson(): JSONObject = JSONObject().put("address", address).put("body", body).put("subId", subId)
        .put("sendAt", sendAt).put("createdAt", createdAt).put("state", state)

    companion object {
        fun fromJson(o: JSONObject): ScheduledEntry? {
            val address = o.optString("address").ifEmpty { return null }
            if (!o.has("sendAt")) return null
            return ScheduledEntry(
                address, o.optString("body"), o.optInt("subId", -1), o.getLong("sendAt"), o.optLong("createdAt"),
                if (o.optString("state") == "MISSED") "MISSED" else "WAITING",
            )
        }
    }
}

data class AlertEntry(val category: String, val month: String, val level: Int)

/** The user-state file that Android's automatic backup carries to a new phone. */
data class UserStateFile(
    val installId: String,
    val writtenAt: Long,
    val settings: JSONObject,
    val senderPrefs: List<PrefEntry>,
    val flags: List<FlagEntry>,
    val reminderStates: List<StateEntry>,
    val manualReminders: List<ManualEntry>,
    val categoryOverrides: List<OverrideEntry> = emptyList(),
    val budgets: List<BudgetEntry> = emptyList(),
    val budgetAlerts: List<AlertEntry> = emptyList(),
    val quickReplies: List<String>? = null,
    val scheduled: List<ScheduledEntry> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("v", VERSION)
        put("installId", installId)
        put("writtenAt", writtenAt)
        put("settings", settings)
        put("senderPrefs", JSONArray(senderPrefs.map {
            JSONObject().put("senderKey", it.senderKey).put("customName", it.customName ?: JSONObject.NULL)
                .put("overrideTab", it.overrideTab ?: JSONObject.NULL).put("blocked", it.blocked)
        }))
        put("flags", JSONArray(flags.map {
            JSONObject().put("fp", it.fp).put("starred", it.starred).put("manualTab", it.manualTab ?: JSONObject.NULL)
                .put("pendingSince", it.pendingSince ?: JSONObject.NULL)
        }))
        put("reminderStates", JSONArray(reminderStates.map {
            JSONObject().put("key", it.key).put("state", it.state)
                .put("snoozeUntil", it.snoozeUntil ?: JSONObject.NULL).put("updatedAt", it.updatedAt)
        }))
        put("manualReminders", JSONArray(manualReminders.map {
            JSONObject().put("title", it.title).put("dueAt", it.dueAt).put("note", it.note ?: JSONObject.NULL)
                .put("doneAt", it.doneAt ?: JSONObject.NULL).put("snoozeUntil", it.snoozeUntil ?: JSONObject.NULL)
                .put("createdAt", it.createdAt)
        }))
        put("categoryOverrides", JSONArray(categoryOverrides.map {
            JSONObject().put("counterparty", it.counterparty).put("category", it.category).put("updatedAt", it.updatedAt)
        }))
        put("budgets", JSONArray(budgets.map {
            JSONObject().put("category", it.category).put("monthlyLimit", it.monthlyLimit).put("updatedAt", it.updatedAt)
        }))
        put("budgetAlerts", JSONArray(budgetAlerts.map {
            JSONObject().put("category", it.category).put("month", it.month).put("level", it.level)
        }))
        quickReplies?.let { put("quickReplies", JSONArray(it)) }
        put("scheduled", JSONArray(scheduled.map { it.toJson() }))
    }

    companion object {
        const val VERSION = 1

        fun parse(text: String): UserStateFile? = try {
            val o = JSONObject(text)
            if (o.optInt("v", 0) != VERSION) {
                null
            } else {
                UserStateFile(
                    installId = o.getString("installId"),
                    writtenAt = o.optLong("writtenAt", 0),
                    settings = o.optJSONObject("settings") ?: JSONObject(),
                    senderPrefs = o.objects("senderPrefs").map {
                        PrefEntry(it.getString("senderKey"), it.str("customName"), it.str("overrideTab"), it.optBoolean("blocked"))
                    },
                    flags = o.objects("flags").map {
                        FlagEntry(it.getString("fp"), it.optBoolean("starred"), it.str("manualTab"), it.lng("pendingSince"))
                    },
                    reminderStates = o.objects("reminderStates").map {
                        StateEntry(it.getString("key"), it.getString("state"), it.lng("snoozeUntil"), it.optLong("updatedAt"))
                    },
                    manualReminders = o.objects("manualReminders").map {
                        ManualEntry(
                            it.getString("title"), it.getLong("dueAt"), it.str("note"), it.lng("doneAt"),
                            it.lng("snoozeUntil"), it.optLong("createdAt"),
                        )
                    },
                    categoryOverrides = o.objects("categoryOverrides").map {
                        OverrideEntry(it.getString("counterparty"), it.getString("category"), it.optLong("updatedAt"))
                    },
                    budgets = o.objects("budgets").map {
                        BudgetEntry(it.getString("category"), it.getString("monthlyLimit"), it.optLong("updatedAt"))
                    },
                    budgetAlerts = o.objects("budgetAlerts").map {
                        AlertEntry(it.getString("category"), it.getString("month"), it.getInt("level"))
                    },
                    quickReplies = o.optJSONArray("quickReplies")?.let { a -> (0 until a.length()).map { i -> a.getString(i) } },
                    scheduled = o.objects("scheduled").mapNotNull { ScheduledEntry.fromJson(it) },
                )
            }
        } catch (e: org.json.JSONException) {
            null
        }

        fun read(file: File): UserStateFile? = try {
            if (file.exists()) parse(file.readText()) else null
        } catch (e: java.io.IOException) {
            null
        }

        /** Writes to a temp file next to [file], then moves it over, so a crash never leaves half a file. */
        fun write(file: File, state: UserStateFile) {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(state.toJson().toString())
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }

        private fun JSONObject.objects(name: String): List<JSONObject> {
            val a = optJSONArray(name) ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
        }

        private fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name)
        private fun JSONObject.lng(name: String): Long? = if (isNull(name)) null else optLong(name)
    }
}
