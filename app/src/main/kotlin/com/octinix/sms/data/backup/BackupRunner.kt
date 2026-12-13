package com.octinix.sms.data.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

sealed interface BackupState {
    data object Idle : BackupState
    data class Running(val restoring: Boolean, val done: Int, val total: Int) : BackupState
    data class Exported(val messages: Int) : BackupState
    data class Restored(val result: RestoreResult) : BackupState
    data class Failed(val restoring: Boolean, val reason: BackupFailure) : BackupState
}

/** Known causes of a failed backup or restore; the screen maps each to its own text. */
enum class BackupFailure { FOLDER_LOST, NO_SPACE, FILE_REFUSED, NOT_A_BACKUP, NOT_DEFAULT, DAMAGED, NO_MESSAGES, NO_PERMISSION, GENERIC }

internal fun failureOf(e: Throwable): BackupFailure = when {
    e is SecurityException -> BackupFailure.FOLDER_LOST
    e is java.io.FileNotFoundException || e is IllegalArgumentException || e is UnsupportedOperationException -> BackupFailure.FILE_REFUSED
    e is IOException && e.message?.contains("ENOSPC") == true -> BackupFailure.NO_SPACE
    e is IOException && e.message?.contains("No space left", ignoreCase = true) == true -> BackupFailure.NO_SPACE
    e is IOException && e.message == OPEN_FAILED -> BackupFailure.FILE_REFUSED
    else -> BackupFailure.GENERIC
}

/** Cause of a failure while the engine ran, after the file was opened: only then is "refused" not the reason. */
internal fun restoreRunFailureOf(e: Throwable): BackupFailure = when (e) {
    is SecurityException -> BackupFailure.NO_PERMISSION
    else -> BackupFailure.GENERIC
}

internal fun restoreFailureOf(error: String): BackupFailure = when (error) {
    BackupEngine.ERR_NOT_DEFAULT -> BackupFailure.NOT_DEFAULT
    BackupEngine.ERR_NOT_BACKUP -> BackupFailure.NOT_A_BACKUP
    BackupEngine.ERR_DAMAGED -> BackupFailure.DAMAGED
    BackupEngine.ERR_NO_MESSAGES -> BackupFailure.NO_MESSAGES
    BackupEngine.ERR_NO_PERMISSION -> BackupFailure.NO_PERMISSION
    else -> BackupFailure.GENERIC
}

private const val OPEN_FAILED = "Could not open the file"

/**
 * Runs one manual export or restore at a time in the app scope, so it carries on when the screen is
 * left. The screen watches [state], which is how it shows the progress again when reopened.
 */
class BackupRunner(
    private val resolver: ContentResolver,
    private val engine: BackupEngine,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<BackupState>(BackupState.Idle)
    val state: StateFlow<BackupState> = _state.asStateFlow()

    /** Starts writing a backup to [target]. False when another job is running. */
    fun startExport(target: Uri): Boolean {
        if (!begin(restoring = false)) return false
        scope.launch {
            _state.value = try {
                val result = openForWrite(resolver, target)?.use { out ->
                    engine.export(out) { done, total -> _state.value = BackupState.Running(false, done, total) }
                } ?: throw IOException(OPEN_FAILED)
                BackupState.Exported(result.messages)
            } catch (e: CancellationException) {
                deletePartial(target)
                throw e
            } catch (e: Exception) {
                deletePartial(target)
                Log.w(TAG, "Backup failed", e)
                BackupState.Failed(false, failureOf(e))
            }
        }
        return true
    }

    /** Starts restoring from [source]. False when another job is running. */
    fun startRestore(source: Uri): Boolean {
        if (!begin(restoring = true)) return false
        scope.launch {
            val input = try {
                resolver.openInputStream(source)
            } catch (e: Exception) {
                Log.w(TAG, "Restore could not open the file", e)
                _state.value = BackupState.Failed(true, failureOf(e))
                return@launch
            }
            if (input == null) {
                _state.value = BackupState.Failed(true, BackupFailure.FILE_REFUSED)
                return@launch
            }
            _state.value = try {
                val result = input.use {
                    engine.restore(it) { done, total -> _state.value = BackupState.Running(true, done, total) }
                }
                if (result.error != null) BackupState.Failed(true, restoreFailureOf(result.error)) else BackupState.Restored(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Restore failed", e)
                BackupState.Failed(true, restoreRunFailureOf(e))
            }
        }
        return true
    }

    /** Clears a finished result. A running job is left alone. */
    fun dismiss() {
        _state.update { if (it is BackupState.Running) it else BackupState.Idle }
    }

    /** Removes the half-written file left at [target] by a failed export; failures here are ignored. */
    private fun deletePartial(target: Uri) {
        try {
            DocumentsContract.deleteDocument(resolver, target)
        } catch (e: Exception) {
            // Not a document uri, or the provider refuses; the file stays and the export is still reported failed.
        }
    }

    private companion object {
        const val TAG = "BackupRunner"
    }

    private fun begin(restoring: Boolean): Boolean {
        while (true) {
            val current = _state.value
            if (current is BackupState.Running) return false
            if (_state.compareAndSet(current, BackupState.Running(restoring, 0, 0))) return true
        }
    }
}
