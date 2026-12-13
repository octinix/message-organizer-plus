package com.octinix.sms.data.backup

import kotlinx.coroutines.CancellationException
import java.io.OutputStream

sealed interface AutoBackupOutcome {
    data class Done(val messages: Int) : AutoBackupOutcome
    data object FolderLost : AutoBackupOutcome
    data class Failed(val reason: String?) : AutoBackupOutcome
}

/** One run of the automatic backup: write a new file into the folder, then keep only the newest few of ours. */
class AutoBackup(
    private val folder: BackupFolder?,
    private val export: suspend (OutputStream) -> ExportResult,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun run(): AutoBackupOutcome {
        if (folder == null) return AutoBackupOutcome.FolderLost
        var created: BackupFolder.NewFile? = null
        try {
            if (!folder.hasAccess()) return AutoBackupOutcome.FolderLost
            val file = folder.create(BackupFiles.fileName(clock()))
            created = file
            val result = file.out.use { export(it) }
            created = null
            prune(file.id)
            return AutoBackupOutcome.Done(result.messages)
        } catch (e: CancellationException) {
            discard(created)
            throw e
        } catch (e: SecurityException) {
            discard(created)
            return AutoBackupOutcome.FolderLost
        } catch (e: Exception) {
            discard(created)
            return AutoBackupOutcome.Failed(e.message)
        }
    }

    /** The file just written always stays; older files beyond the limit go. A failed delete is not a failed backup. */
    private fun prune(newId: String) {
        try {
            val entries = folder!!.list()
            val keepOthers = BackupFiles.KEEP - 1
            val others = entries.filter { it.id != newId }
            BackupFiles.toDelete(others, keepOthers).forEach { folder.delete(it.id) }
        } catch (e: Exception) {
            // Leave the old files; the next run tries again.
        }
    }

    private fun discard(file: BackupFolder.NewFile?) {
        if (file == null) return
        try {
            file.out.close()
            folder?.delete(file.id)
        } catch (e: Exception) {
            // Best effort: a half-written file is all that remains.
        }
    }
}
