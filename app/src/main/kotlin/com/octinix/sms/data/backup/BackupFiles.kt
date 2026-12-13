package com.octinix.sms.data.backup

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Naming and retention rules for backup files, shared by manual and automatic backups. */
object BackupFiles {
    const val KEEP = 5
    private val NAME = Regex("sms-backup-.*\\.zip")

    fun fileName(timeMs: Long): String =
        "sms-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(timeMs)) + ".zip"

    fun isBackupName(name: String): Boolean = NAME.matches(name)

    /** Ids of the files to delete so that only the [keep] newest backup files remain. Other files are never listed. */
    fun toDelete(files: List<BackupFolder.Entry>, keep: Int = KEEP): List<BackupFolder.Entry> =
        files.filter { isBackupName(it.name) }
            .sortedWith(compareByDescending<BackupFolder.Entry> { it.modified }.thenByDescending { it.name })
            .drop(keep)
}
