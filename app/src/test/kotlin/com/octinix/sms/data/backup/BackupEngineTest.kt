package com.octinix.sms.data.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.data.SettingsStore
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageFlags
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.db.SenderPrefs
import com.octinix.sms.data.provider.TelephonyProviderSource
import com.octinix.sms.data.sync.MessageIndexer
import com.octinix.sms.data.sync.SyncEngine
import com.octinix.sms.ui.backup.messageRes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** A tiny stand-in for content://sms backed by SQLite, so selections and ids behave like the real one. */
class SqliteSmsProvider : ContentProvider() {
    val sql: SQLiteDatabase = SQLiteDatabase.create(null).also {
        it.execSQL(
            "CREATE TABLE sms (_id INTEGER PRIMARY KEY AUTOINCREMENT, address TEXT, body TEXT, date INTEGER, " +
                "type INTEGER, read INTEGER DEFAULT 0, seen INTEGER DEFAULT 0, date_sent INTEGER, sub_id INTEGER, status INTEGER)",
        )
    }
    override fun onCreate() = true
    var failBody: String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        if (failBody != null && values?.getAsString("body") == failBody) {
            throw android.database.sqlite.SQLiteException("rejected")
        }
        val id = sql.insertOrThrow("sms", null, values)
        return Uri.parse("content://sms/$id")
    }
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor =
        sql.query("sms", p, s, a, null, null, o)
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = sql.update("sms", v, s, a)
    override fun delete(u: Uri, s: String?, a: Array<String>?) = sql.delete("sms", s, a)
    override fun getType(u: Uri): String? = null
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupEngineTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val provider = SqliteSmsProvider()
    private lateinit var db: AppDatabase
    private lateinit var sync: SyncEngine
    private lateinit var engine: BackupEngine
    private var role = true

    @Before fun setUp() {
        ShadowContentResolver.registerProviderInternal("sms", provider)
        db = AppDatabase.create(context, inMemory = true)
        sync = SyncEngine(TelephonyProviderSource(context.contentResolver), MessageIndexer(db), db)
        engine = BackupEngine(context.contentResolver, db, SettingsStore(context), sync, { role })
    }

    @After fun tearDown() {
        runBlocking { SettingsStore(context).resetQuickReplies() }
        db.close()
        provider.sql.close()
    }

    private fun add(address: String, body: String, date: Long, type: Int = 1): Long =
        provider.sql.insert(
            "sms", null,
            ContentValues().apply {
                put("address", address); put("body", body); put("date", date); put("type", type); put("read", 1)
            },
        )

    private fun rows(): List<String> {
        provider.sql.rawQuery("SELECT address, date, type, body FROM sms ORDER BY date", null).use { c ->
            val out = ArrayList<String>()
            while (c.moveToNext()) out += "${c.getString(0)}|${c.getLong(1)}|${c.getInt(2)}|${c.getString(3)}"
            return out
        }
    }

    private fun export(): ByteArray {
        val out = ByteArrayOutputStream()
        runBlocking { engine.export(out) { _, _ -> } }
        return out.toByteArray()
    }

    private fun restore(bytes: ByteArray) = runBlocking { engine.restore(ByteArrayInputStream(bytes)) { _, _ -> } }

    private val tricky = "Hi \"you\" <b>&amp;</b> 'x'\nline two\ttab \uD83D\uDE00 \u0928\u092E\u0938\u094D\u0924\u0947 100%"

    @Test fun roundTripKeepsSpecialText() {
        add("+919876543210", tricky, 1_000, 1)
        add("HDFCBK", "plain", 2_000, 2)
        add("", "empty address", 3_000, 1)
        val before = rows()
        val zip = export()
        provider.sql.execSQL("DELETE FROM sms")
        val r = restore(zip)
        assertEquals(RestoreResult(3, 0, 0), r)
        assertEquals(before, rows())
        runBlocking { assertEquals(3, db.messages().allUids().size) }
    }

    @Test fun exportHasBothEntriesAndSkipsDrafts() {
        add("A", "one", 1_000, 1)
        add("A", "draft", 2_000, 3)
        val names = ArrayList<String>()
        val zip = export()
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            while (true) names += (z.nextEntry ?: break).name
        }
        assertEquals(listOf("app.json", "sms.xml"), names)
        provider.sql.execSQL("DELETE FROM sms")
        assertEquals(1, restore(zip).added)
        assertEquals(listOf("A|1000|1|one"), rows())
    }

    @Test fun duplicatesAreSkipped() {
        add("A", "one", 1_000)
        add("B", "two", 2_000)
        val zip = export()
        val r = restore(zip)
        assertEquals(RestoreResult(0, 2, 0), r)
        assertEquals(2, rows().size)
        provider.sql.execSQL("DELETE FROM sms WHERE address = 'B'")
        assertEquals(RestoreResult(1, 1, 0), restore(zip))
    }

    @Test fun bareXmlWithoutAppJsonRestores() {
        val out = ByteArrayOutputStream()
        SmsXml.Writer(out, 2).apply {
            write(XmlSms("+1555", 5_000, 1, "from other app", read = 0, dateSent = 4_000, subId = 2))
            write(XmlSms("+1555", 6_000, 2, "reply"))
            finish()
        }
        val r = restore(out.toByteArray())
        assertEquals(RestoreResult(2, 0, 0), r)
        provider.sql.rawQuery("SELECT read, date_sent, sub_id FROM sms WHERE date = 5000", null).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
            assertEquals(4_000L, c.getLong(1))
            assertEquals(2, c.getInt(2))
        }
    }

    @Test fun flagsAndPrefsMapByFingerprint() = runBlocking {
        val id = add("HDFCBK", "starred one", 1_000)
        add("HDFCBK", "plain", 2_000)
        sync.sync()
        val oldUid = MessageIndexer.uidOf(MsgKind.SMS, id)
        db.userState().upsertFlags(MessageFlags(oldUid, starred = true, manualTab = Tab.PROMOTIONS))
        db.userState().upsertPrefs(SenderPrefs("HDFCBK", customName = "My bank", blocked = true))
        val zip = export()

        // New phone: empty provider, fresh index, no user state.
        provider.sql.execSQL("DELETE FROM sms")
        db.clearAllTables()
        val r = restore(zip)
        assertEquals(RestoreResult(2, 0, 0), r)

        val newRow = db.messages().bySender("HDFCBK").first { it.body == "starred one" }
        assertTrue(newRow.uid != oldUid)
        val f = db.userState().flags(newRow.uid)
        assertNotNull(f)
        assertTrue(f!!.starred)
        assertEquals(Tab.PROMOTIONS, f.manualTab)
        assertEquals(Tab.PROMOTIONS, newRow.tab)
        assertNull(db.userState().flags(db.messages().bySender("HDFCBK").first { it.body == "plain" }.uid))
        val p = db.userState().prefs("HDFCBK")!!
        assertEquals("My bank", p.customName)
        assertTrue(p.blocked)
    }

    @Test fun refusedWithoutDefaultRole() {
        add("A", "one", 1_000)
        val zip = export()
        provider.sql.execSQL("DELETE FROM sms")
        role = false
        val r = restore(zip)
        assertNotNull(r.error)
        assertEquals(0, r.added)
        assertFalse(rows().isNotEmpty())
    }

    @Test fun garbageIsReportedNotCrashed() {
        val r = restore("hello world".toByteArray())
        assertNotNull(r.error)
    }

    @Test fun partialBatchFailureNeverDuplicates() {
        val out = ByteArrayOutputStream()
        SmsXml.Writer(out, 5).apply {
            for (i in 1..5) write(XmlSms("A", i * 1_000L, 1, if (i == 3) "bad" else "m$i"))
            finish()
        }
        provider.failBody = "bad"
        val r = restore(out.toByteArray())
        assertEquals(RestoreResult(4, 0, 1), r)
        assertEquals(listOf("A|1000|1|m1", "A|2000|1|m2", "A|4000|1|m4", "A|5000|1|m5"), rows())
    }

    @Test fun invalidXmlCharactersAreCleanedNotFatal() {
        val bodies = listOf("a\uD83D", "x\uDE00y", "p\uFFFEq", "ctl\u0001z", "ok \uD83D\uDE00 end")
        val out = ByteArrayOutputStream()
        SmsXml.Writer(out, bodies.size).apply {
            bodies.forEachIndexed { i, b -> write(XmlSms("A", 1_000L + i, 1, b)) }
            finish()
        }
        assertEquals(RestoreResult(5, 0, 0), restore(out.toByteArray()))
        assertEquals(
            listOf("a", "xy", "pq", "ctlz", "ok \uD83D\uDE00 end"),
            rows().map { it.substringAfterLast('|') },
        )
    }

    @Test fun unsentRowsRestoreAsFailed() {
        val out = ByteArrayOutputStream()
        SmsXml.Writer(out, 3).apply {
            write(XmlSms("A", 1_000L, 4, "outbox"))
            write(XmlSms("A", 2_000L, 6, "queued"))
            write(XmlSms("A", 3_000L, 2, "sent"))
            finish()
        }
        assertEquals(RestoreResult(3, 0, 0), restore(out.toByteArray()))
        assertEquals(listOf("A|1000|5|outbox", "A|2000|5|queued", "A|3000|2|sent"), rows())
        provider.sql.rawQuery("SELECT count(*) FROM sms WHERE type IN (4, 6)", null).use { c ->
            c.moveToFirst()
            assertEquals(0, c.getInt(0))
        }
    }

    @Test fun failureCausesMapToReasons() {
        assertEquals(BackupFailure.FOLDER_LOST, failureOf(SecurityException("x")))
        assertEquals(BackupFailure.FILE_REFUSED, failureOf(java.io.FileNotFoundException("x")))
        assertEquals(BackupFailure.NO_SPACE, failureOf(java.io.IOException("write failed: ENOSPC (No space left on device)")))
        assertEquals(BackupFailure.GENERIC, failureOf(RuntimeException("secret detail")))
        assertEquals(BackupFailure.NOT_DEFAULT, restoreFailureOf(BackupEngine.ERR_NOT_DEFAULT))
        assertEquals(BackupFailure.NOT_A_BACKUP, restoreFailureOf(BackupEngine.ERR_NOT_BACKUP))
    }

    private fun xmlOf(vararg rows: XmlSms): ByteArray {
        val out = ByteArrayOutputStream()
        SmsXml.Writer(out, rows.size).apply { rows.forEach { write(it) }; finish() }
        return out.toByteArray()
    }

    private fun zipOf(entry: String?, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry(entry ?: "app.json"))
            z.write(content)
            z.closeEntry()
        }
        return out.toByteArray()
    }

    @Test fun unsentRowsOnThePhoneAreNotDuplicated() {
        add("A", "out", 1_000, 4)
        add("A", "queued", 2_000, 6)
        add("A", "failed", 3_000, 5)
        val zip = xmlOf(XmlSms("A", 1_000, 4, "out"), XmlSms("A", 2_000, 6, "queued"), XmlSms("A", 3_000, 5, "failed"))
        assertEquals(RestoreResult(0, 3, 0), restore(zip))
        assertEquals(3, rows().size)
    }

    @Test fun flagsOnUnsentMessagesRestoreOntoMatchingPhoneRow() = runBlocking {
        val id = add("A", "queued", 2_000, 6)
        sync.sync()
        val uid = MessageIndexer.uidOf(MsgKind.SMS, id)
        db.userState().upsertFlags(MessageFlags(uid, starred = true, manualTab = Tab.PROMOTIONS))
        val zip = export()
        db.userState().upsertFlags(MessageFlags(uid, starred = false, manualTab = null))
        assertEquals(RestoreResult(0, 1, 0), restore(zip))
        val f = db.userState().flags(uid)
        assertNotNull(f)
        assertTrue(f!!.starred)
        assertEquals(Tab.PROMOTIONS, f.manualTab)
    }

    @Test fun flagsOnUnsentMessagesRestoreOntoNewFailedRow() = runBlocking {
        val id = add("A", "outbox", 2_000, 4)
        sync.sync()
        db.userState().upsertFlags(MessageFlags(MessageIndexer.uidOf(MsgKind.SMS, id), starred = true, manualTab = null))
        val zip = export()
        provider.sql.execSQL("DELETE FROM sms")
        db.clearAllTables()
        assertEquals(RestoreResult(1, 0, 0), restore(zip))
        val row = db.messages().bySender("A").single()
        assertEquals(5, row.box)
        assertTrue(db.userState().flags(row.uid)!!.starred)
    }

    @Test fun damagedFileGetsItsOwnReason() {
        val damaged = restore(zipOf("sms.xml", "<smses count=\"1\"><sms address=\"A\" ".toByteArray()))
        assertEquals(BackupEngine.ERR_DAMAGED, damaged.error)
        assertEquals(BackupFailure.DAMAGED, restoreFailureOf(damaged.error!!))
        val garbageZip = restore("PK\u0003\u0004 not really a zip".toByteArray())
        assertEquals(BackupFailure.DAMAGED, restoreFailureOf(garbageZip.error!!))
    }

    @Test fun zipWithoutMessagesGetsItsOwnReason() {
        val r = restore(zipOf("app.json", "{}".toByteArray()))
        assertEquals(BackupEngine.ERR_NO_MESSAGES, r.error)
        assertEquals(BackupFailure.NO_MESSAGES, restoreFailureOf(r.error!!))
    }

    @Test fun lostPermissionGetsItsOwnReason() {
        assertEquals(BackupFailure.NO_PERMISSION, restoreFailureOf(BackupEngine.ERR_NO_PERMISSION))
        assertEquals(BackupFailure.NO_PERMISSION, restoreRunFailureOf(SecurityException("x")))
        assertEquals(BackupFailure.NOT_DEFAULT, restoreFailureOf(BackupEngine.ERR_NOT_DEFAULT))
    }

    @Test fun refusedLabelOnlyFollowsErrorsFromOpeningTheFile() {
        assertEquals(BackupFailure.FILE_REFUSED, failureOf(java.io.FileNotFoundException("x")))
        assertEquals(BackupFailure.GENERIC, restoreRunFailureOf(java.io.FileNotFoundException("x")))
        assertEquals(BackupFailure.GENERIC, restoreRunFailureOf(IllegalArgumentException("x")))
    }

    @Test fun everyFailureHasItsOwnText() {
        val ids = BackupFailure.entries.map { it.messageRes() }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun cleanedBodyStillMatchesItself() {
        add("A", "ctl\u0001z", 1_000)
        val zip = export()
        assertEquals(RestoreResult(0, 1, 0), restore(zip))
    }

    private fun zipWithApp(appJson: String): ByteArray {
        val out = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("app.json")); z.write(appJson.toByteArray()); z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("sms.xml")); z.write(xmlOf()); z.closeEntry()
        }
        return out.toByteArray()
    }

    @Test fun appJsonHoldsQuickRepliesAndRestoreAppliesThem() {
        val store = SettingsStore(context)
        runBlocking { store.setQuickReplies(listOf("Z")) }
        val zip = export()
        val appJson = ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            generateSequence { z.nextEntry }.first { it.name == "app.json" }.let { String(z.readBytes()) }
        }
        assertEquals("Z", org.json.JSONObject(appJson).getJSONObject("settings").getJSONArray("quickReplies").getString(0))
        runBlocking { store.setQuickReplies(listOf("other")) }
        val withY = """{"format":"${BackupEngine.FORMAT}","app":"com.octinix.sms","exportedAt":1,"settings":{"quickReplies":["Y"]}}"""
        restore(zipWithApp(withY))
        assertEquals(listOf("Y"), runBlocking { store.quickReplies.first() })
        val without = """{"format":"${BackupEngine.FORMAT}","app":"com.octinix.sms","exportedAt":1,"settings":{}}"""
        restore(zipWithApp(without))
        assertEquals(listOf("Y"), runBlocking { store.quickReplies.first() })
    }
}
