package com.octinix.sms.data.backup

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentValues
import android.provider.Telephony
import android.util.Log
import com.octinix.sms.core.classify.Classifier
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.classify.protectedFromMask
import com.octinix.sms.data.OtpAutoDelete
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageFlags
import com.octinix.sms.data.db.ScheduledMessage
import com.octinix.sms.data.db.SenderPrefs
import com.octinix.sms.data.ScheduledRepository
import com.octinix.sms.data.userstate.ScheduledEntry
import com.octinix.sms.data.sync.SyncEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ExportResult(val messages: Int)

/**
 * [error] is set when the restore was refused or the file is unreadable; nothing is changed then
 * (or, for a file that breaks halfway, only what was inserted before is kept).
 */
data class RestoreResult(
    val added: Int,
    val skipped: Int,
    val failed: Int,
    val error: String? = null,
)

/**
 * Writes and restores the backup file: a zip with `sms.xml` (messages) and `app.json` (sender
 * preferences, starred or moved messages, settings). Messages stream through, never held whole.
 * Restore needs the default SMS role, never deletes, and skips messages already on the phone.
 */
class BackupEngine(
    private val resolver: ContentResolver,
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val syncEngine: SyncEngine,
    private val isDefaultSmsApp: () -> Boolean,
    /** Where scheduled messages from a backup go; when null they are not restored. */
    private val scheduled: ScheduledRepository? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val smsUri = Telephony.Sms.CONTENT_URI

    /** Exports inbox, sent, outbox, failed and queued messages. Drafts (type 3) are left out. */
    suspend fun export(out: OutputStream, progress: (done: Int, total: Int) -> Unit): ExportResult =
        withContext(Dispatchers.IO) {
            val zip = ZipOutputStream(out)
            zip.putNextEntry(ZipEntry(APP_ENTRY))
            zip.write(buildAppJson().toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(SMS_ENTRY))
            var done = 0
            val cursor = resolver.query(smsUri, EXPORT_COLUMNS, "type IN (1, 2, 4, 5, 6)", null, "_id ASC")
                ?: throw IllegalStateException("SMS provider unavailable")
            cursor.use { c ->
                val total = c.count
                val writer = SmsXml.Writer(zip, total)
                progress(0, total)
                val iAddress = c.getColumnIndexOrThrow("address")
                val iBody = c.getColumnIndexOrThrow("body")
                val iDate = c.getColumnIndexOrThrow("date")
                val iType = c.getColumnIndexOrThrow("type")
                val iRead = c.getColumnIndexOrThrow("read")
                val iSent = c.getColumnIndexOrThrow("date_sent")
                val iSub = c.getColumnIndexOrThrow("sub_id")
                val iStatus = c.getColumnIndexOrThrow("status")
                while (c.moveToNext()) {
                    ensureActive()
                    writer.write(
                        XmlSms(
                            address = c.getString(iAddress) ?: "",
                            date = c.getLong(iDate),
                            type = c.getInt(iType),
                            body = c.getString(iBody) ?: "",
                            read = c.getInt(iRead),
                            dateSent = if (c.isNull(iSent)) null else c.getLong(iSent),
                            subId = if (c.isNull(iSub)) null else c.getInt(iSub),
                            status = if (c.isNull(iStatus)) null else c.getInt(iStatus),
                        ),
                    )
                    done++
                    if (done % PROGRESS_EVERY == 0) progress(done, total)
                }
                writer.finish()
                progress(done, total)
            }
            zip.closeEntry()
            zip.finish()
            out.flush()
            ExportResult(done)
        }

    private suspend fun buildAppJson(): JSONObject {
        val state = db.userState()
        val prefs = JSONArray()
        for (p in state.allPrefsOnce()) {
            prefs.put(
                JSONObject()
                    .put("senderKey", p.senderKey)
                    .put("customName", p.customName ?: JSONObject.NULL)
                    .put("overrideTab", p.overrideTab?.name ?: JSONObject.NULL)
                    .put("blocked", p.blocked),
            )
        }
        val flags = JSONArray()
        for (f in state.nonDefaultFlags()) {
            val m = db.messages().byUid(f.uid) ?: continue
            flags.put(
                JSONObject()
                    .put("fingerprint", fingerprint(m.address, m.date, m.box, m.body))
                    .put("starred", f.starred)
                    .put("manualTab", f.manualTab?.name ?: JSONObject.NULL),
            )
        }
        val settingsJson = JSONObject()
            .put("otpAutoDelete", settings.otpAutoDelete.first().name)
            .put("deliveryReports", settings.deliveryReports.first())
            .put("quickReplies", JSONArray(settings.quickReplies.first()))
        return JSONObject()
            .put("format", FORMAT)
            .put("app", "com.octinix.sms")
            .put("exportedAt", clock())
            .put("senderPrefs", prefs)
            .put("flags", flags)
            .put("settings", settingsJson)
            .put("scheduled", JSONArray(db.scheduled().allOnce().map {
                ScheduledEntry(it.address, it.body, it.subId, it.sendAt, it.createdAt, it.state).toJson()
            }))
    }

    /** Accepts this app's zip or a bare `sms.xml` in the same layout. */
    suspend fun restore(input: InputStream, progress: (done: Int, total: Int) -> Unit): RestoreResult =
        withContext(Dispatchers.IO) {
            if (!isDefaultSmsApp()) {
                return@withContext RestoreResult(0, 0, 0, ERR_NOT_DEFAULT)
            }
            val run = RestoreRun(progress)
            try {
                val buffered = BufferedInputStream(input)
                buffered.mark(2)
                val isZip = buffered.read() == 'P'.code && buffered.read() == 'K'.code
                buffered.reset()
                if (isZip) {
                    var entries = 0
                    ZipInputStream(buffered).use { zip ->
                        while (true) {
                            val entry = zip.nextEntry ?: break
                            entries++
                            when (entry.name) {
                                APP_ENTRY -> {
                                    run.appJson = parseAppJson(zip.readBytes().toString(Charsets.UTF_8))
                                    run.applyPrefs()
                                }
                                SMS_ENTRY -> run.restoreXml(zip)
                            }
                        }
                    }
                    // A zip that yields no entry at all is unreadable; one with entries but no sms.xml has no messages.
                    if (entries == 0) return@withContext RestoreResult(0, 0, 0, ERR_DAMAGED)
                    if (!run.sawSms) return@withContext RestoreResult(0, 0, 0, ERR_NO_MESSAGES)
                } else {
                    run.restoreXml(buffered)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                return@withContext RestoreResult(run.added, run.skipped, run.failed, ERR_NOT_BACKUP)
            } catch (e: org.xmlpull.v1.XmlPullParserException) {
                run.flush()
                return@withContext RestoreResult(run.added, run.skipped, run.failed, ERR_DAMAGED)
            } catch (e: java.util.zip.ZipException) {
                run.flush()
                return@withContext RestoreResult(run.added, run.skipped, run.failed, ERR_DAMAGED)
            } catch (e: IllegalStateException) {
                return@withContext RestoreResult(run.added, run.skipped, run.failed, ERR_DB_UNAVAILABLE)
            } catch (e: SecurityException) {
                return@withContext RestoreResult(run.added, run.skipped, run.failed, ERR_NO_PERMISSION)
            } catch (e: java.io.IOException) {
                run.flush()
                return@withContext RestoreResult(run.added, run.skipped, run.failed, ERR_UNREADABLE)
            }
            run.finish()
        }

    private class AppData(
        val prefs: List<SenderPrefs>,
        val flags: List<FlagEntry>,
        val settings: JSONObject?,
        val scheduled: List<ScheduledEntry> = emptyList(),
    )

    private class FlagEntry(val fingerprint: String, val starred: Boolean, val manualTab: Tab?)

    private fun parseAppJson(text: String): AppData? = try {
        val root = JSONObject(text)
        val prefs = root.optJSONArray("senderPrefs").objects().mapNotNull { o ->
            val key = o.optString("senderKey").ifEmpty { return@mapNotNull null }
            SenderPrefs(
                senderKey = key,
                customName = o.optStringOrNull("customName"),
                overrideTab = tabOf(o.optStringOrNull("overrideTab")),
                blocked = o.optBoolean("blocked", false),
            )
        }
        val flags = root.optJSONArray("flags").objects().mapNotNull { o ->
            val fp = o.optString("fingerprint").ifEmpty { return@mapNotNull null }
            FlagEntry(fp, o.optBoolean("starred", false), tabOf(o.optStringOrNull("manualTab")))
        }
        val scheduled = root.optJSONArray("scheduled").objects().mapNotNull { ScheduledEntry.fromJson(it) }
        AppData(prefs, flags, root.optJSONObject("settings"), scheduled)
    } catch (e: org.json.JSONException) {
        Log.w(TAG, "app.json unreadable, restoring messages only", e)
        null
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONObject.optStringOrNull(name: String): String? = if (isNull(name)) null else optString(name)

    private fun tabOf(name: String?): Tab? = Tab.entries.firstOrNull { it.name == name }

    /** State of one restore: counters, the fingerprints already on the phone, and the pending insert batch. */
    private inner class RestoreRun(val progress: (Int, Int) -> Unit) {
        var appJson: AppData? = null
        var added = 0
        var skipped = 0
        var failed = 0
        var sawSms = false
        private var total = 0
        private var seen = 0
        private val known: HashSet<String> by lazy { loadKnown() }
        private val batch = ArrayList<ContentValues>(BATCH)

        /** Sender choices go in before the new rows are indexed so they are tabbed correctly at once. */
        suspend fun applyPrefs() {
            appJson?.prefs?.forEach { db.userState().upsertPrefs(it) }
        }

        suspend fun restoreXml(stream: InputStream) {
            sawSms = true
            SmsXml.read(stream, onCount = { total = it }) { raw ->
                currentCoroutineContext().ensureActive()
                val m = if (raw.type in VALID_TYPES) raw.copy(type = restoredType(raw.type)) else raw
                seen++
                if (m.type !in VALID_TYPES) {
                    failed++
                } else if (!known.add(fingerprint(m.address, m.date, restoredType(m.type), m.body))) {
                    skipped++
                } else {
                    batch += m.toValues()
                    if (batch.size >= BATCH) flush()
                }
                if (seen % PROGRESS_EVERY == 0) progress(seen, maxOf(total, seen))
            }
        }

        /** Inserts the pending batch in one provider call; if that fails, row by row so one bad row costs one. */
        fun flush() {
            if (batch.isEmpty()) return
            val ops = batch.map { ContentProviderOperation.newInsert(smsUri).withValues(it).build() }
            try {
                val results = resolver.applyBatch(Telephony.Sms.CONTENT_URI.authority!!, ArrayList(ops))
                added += results.size
            } catch (e: Exception) {
                // applyBatch is not transactional: rows before the failing one are already in. Insert
                // only rows that are not visible yet, so nothing is added twice.
                Log.w(TAG, "Batch insert failed, retrying row by row", e)
                for (v in batch) {
                    if (existsInProvider(v)) {
                        added++
                        continue
                    }
                    val uri = try { resolver.insert(smsUri, v) } catch (e2: Exception) { null }
                    if (uri != null) added++ else failed++
                }
            }
            batch.clear()
        }

        suspend fun finish(): RestoreResult {
            flush()
            progress(seen, maxOf(total, seen))
            if (added > 0) syncEngine.sync()
            appJson?.let { applyAfterSync(it) }
            return RestoreResult(added, skipped, failed)
        }

        private fun existsInProvider(v: ContentValues): Boolean {
            val address = v.getAsString("address") ?: ""
            val date = v.getAsLong("date")
            val type = v.getAsInteger("type")
            val want = fingerprint(address, date, type, v.getAsString("body") ?: "")
            resolver.query(
                smsUri, arrayOf("address", "date", "type", "body"),
                "address = ? AND date = ? AND type = ?", arrayOf(address, date.toString(), type.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    if (fingerprint(c.getString(0) ?: "", c.getLong(1), c.getInt(2), c.getString(3) ?: "") == want) return true
                }
            }
            return false
        }

        private fun loadKnown(): HashSet<String> {
            val set = HashSet<String>()
            resolver.query(smsUri, arrayOf("address", "date", "type", "body"), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    // Unsent rows on the phone (outbox, queued) count as the failed row a restore would add.
                    set += fingerprint(c.getString(0) ?: "", c.getLong(1), restoredType(c.getInt(2)), c.getString(3) ?: "")
                }
            } ?: throw IllegalStateException("SMS provider unavailable")
            return set
        }

        private fun XmlSms.toValues() = ContentValues().apply {
            put("address", address)
            put("body", body)
            put("date", date)
            put("type", type)
            put("read", read)
            if (read != 0) put("seen", 1)
            dateSent?.let { put("date_sent", it) }
            subId?.let { put("sub_id", it) }
            status?.let { put("status", it) }
        }
    }

    private suspend fun applyAfterSync(app: AppData) {
        scheduled?.importRows(
            app.scheduled.map { ScheduledMessage(0, it.address, it.body, it.subId, it.sendAt, it.createdAt, it.state) },
        )
        val state = db.userState()
        for (p in app.prefs) {
            if (p.overrideTab == null) continue
            for (m in db.messages().bySender(p.senderKey)) {
                val tab = Classifier.resolve(m.autoTab, protectedFromMask(m.protectedMask), p.overrideTab, state.flags(m.uid)?.manualTab)
                if (tab != m.tab) db.messages().setTab(m.uid, tab)
            }
        }
        for (f in app.flags) {
            val p = splitFingerprint(f.fingerprint) ?: continue
            // An unsent message may be outbox, queued or failed on this phone, whatever it was when exported.
            val types = if (p.type in UNSENT_TYPES) UNSENT_TYPES else listOf(p.type)
            val uid = types.firstNotNullOfOrNull { type ->
                db.messages().candidates(p.address, p.date, type)
                    .firstOrNull { fingerprint(p.address, p.date, p.type, it.body) == f.fingerprint }?.uid
            } ?: continue
            state.upsertFlags(MessageFlags(uid, f.starred, f.manualTab))
            val m = db.messages().byUid(uid) ?: continue
            val tab = Classifier.resolve(m.autoTab, protectedFromMask(m.protectedMask), state.prefs(m.senderKey)?.overrideTab, f.manualTab)
            if (tab != m.tab) db.messages().setTab(uid, tab)
        }
        app.settings?.let { s ->
            OtpAutoDelete.entries.firstOrNull { it.name == s.optString("otpAutoDelete") }
                ?.let { settings.setOtpAutoDelete(it) }
            if (s.has("deliveryReports")) settings.setDeliveryReports(s.optBoolean("deliveryReports", true))
            s.optJSONArray("quickReplies")?.let { a -> settings.setQuickReplies((0 until a.length()).map { a.getString(it) }) }
        }
    }

    private data class Parts(val address: String, val date: Long, val type: Int, val hash: String)

    /** The address may hold a pipe, so split from the right. */
    private fun splitFingerprint(fp: String): Parts? {
        val parts = fp.split('|')
        if (parts.size < 4) return null
        val n = parts.size
        return Parts(
            parts.subList(0, n - 3).joinToString("|"),
            parts[n - 3].toLongOrNull() ?: return null,
            parts[n - 2].toIntOrNull() ?: return null,
            parts[n - 1],
        )
    }

    companion object {
        const val FORMAT = 1
        const val APP_ENTRY = "app.json"
        const val SMS_ENTRY = "sms.xml"
        const val BATCH = 200
        const val PROGRESS_EVERY = 100
        const val TAG = "BackupEngine"
        const val ERR_NOT_DEFAULT = "Set this app as the default SMS app to restore messages."
        const val ERR_NOT_BACKUP = "This is not a backup file."
        const val ERR_DAMAGED = "The backup file is damaged."
        const val ERR_NO_MESSAGES = "This file has no messages in it."
        const val ERR_NO_PERMISSION = "No permission to read or write messages."
        const val ERR_DB_UNAVAILABLE = "The messages database is not available."
        const val ERR_UNREADABLE = "The backup file could not be read."
        val VALID_TYPES = 1..6
        private val UNSENT_TYPES = listOf(4, 5, 6)

        /** Unsent rows (outbox, queued) come back as failed so the outbox sweeper never re-sends or alerts for them. */
        fun restoredType(type: Int): Int = if (type == 4 || type == 6) 5 else type
        val EXPORT_COLUMNS = arrayOf("_id", "address", "body", "date", "type", "read", "date_sent", "sub_id", "status")
    }
}
