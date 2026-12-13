package com.octinix.sms.work

import com.octinix.sms.data.backup.AutoBackup
import com.octinix.sms.data.backup.AutoBackupOutcome
import com.octinix.sms.data.backup.BackupFiles
import com.octinix.sms.data.backup.BackupFolder
import com.octinix.sms.data.backup.ExportResult
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupTest {
    private class FakeFolder(var access: Boolean = true) : BackupFolder {
        val files = linkedMapOf<String, Pair<String, Long>>() // id -> name, modified
        var clock = 1000L
        override fun hasAccess() = access
        override fun list() = files.map { (id, v) -> BackupFolder.Entry(id, v.first, v.second) }
        override fun create(name: String): BackupFolder.NewFile {
            val id = "id-$name"
            files[id] = name to clock++
            return BackupFolder.NewFile(id, ByteArrayOutputStream())
        }
        override fun delete(id: String) { files.remove(id) }
    }

    @Test fun intervalIsNotScheduledWithoutFolder() {
        assertEquals(com.octinix.sms.data.AutoBackupInterval.OFF, AutoBackupWorker.effectiveInterval(com.octinix.sms.data.AutoBackupInterval.DAILY, null))
        assertEquals(com.octinix.sms.data.AutoBackupInterval.WEEKLY, AutoBackupWorker.effectiveInterval(com.octinix.sms.data.AutoBackupInterval.WEEKLY, "content://tree/x"))
        assertEquals(com.octinix.sms.data.AutoBackupInterval.OFF, AutoBackupWorker.effectiveInterval(com.octinix.sms.data.AutoBackupInterval.OFF, "content://tree/x"))
    }

    private val ok: suspend (java.io.OutputStream) -> ExportResult = { ExportResult(3) }

    @Test fun keepsFiveNewestAndLeavesOtherFilesAlone() = runBlocking {
        val folder = FakeFolder()
        repeat(7) { folder.create("sms-backup-2026010${it + 1}-0900.zip") }
        folder.create("holiday.jpg")
        folder.create("sms-backup-notes.txt")

        val outcome = AutoBackup(folder, ok, clock = { 1_800_000_000_000L }).run()

        assertEquals(AutoBackupOutcome.Done(3), outcome)
        val names = folder.files.values.map { it.first }
        val backups = names.filter(BackupFiles::isBackupName)
        assertEquals(5, backups.size)
        assertTrue("sms-backup-20260101-0900.zip" !in names)
        assertTrue("sms-backup-20260102-0900.zip" !in names)
        assertTrue("sms-backup-20260103-0900.zip" !in names)
        assertTrue(BackupFiles.fileName(1_800_000_000_000L) in names)
        assertTrue("holiday.jpg" in names)
        assertTrue("sms-backup-notes.txt" in names)
    }

    @Test fun lostFolderAccessWritesNothing() = runBlocking {
        val folder = FakeFolder(access = false)
        assertEquals(AutoBackupOutcome.FolderLost, AutoBackup(folder, ok).run())
        assertTrue(folder.files.isEmpty())
        assertEquals(AutoBackupOutcome.FolderLost, AutoBackup(null, ok).run())
    }

    @Test fun failedExportRemovesThePartialFile() = runBlocking {
        val folder = FakeFolder()
        val outcome = AutoBackup(folder, { throw java.io.IOException("disk full") }).run()
        assertEquals(AutoBackupOutcome.Failed("disk full"), outcome)
        assertTrue(folder.files.isEmpty())
    }

    @Test fun fileNameFormat() {
        assertTrue(Regex("sms-backup-\\d{8}-\\d{4}\\.zip").matches(BackupFiles.fileName(0L)))
    }
}
