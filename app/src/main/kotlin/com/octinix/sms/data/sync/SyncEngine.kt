package com.octinix.sms.data.sync

import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.provider.ProviderSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ImportProgress(val done: Int, val total: Int, val finished: Boolean)

class SyncEngine(
    private val source: ProviderSource,
    private val indexer: MessageIndexer,
    private val db: AppDatabase,
) {
    private val lock = Mutex()
    private val _progress = MutableStateFlow(ImportProgress(0, 0, false))
    val progress: StateFlow<ImportProgress> = _progress.asStateFlow()

    /** Indexes everything, newest first, so the newest conversations show up early. */
    suspend fun firstImport() = lock.withLock {
        val total = source.allIds(MsgKind.SMS).size
        _progress.value = ImportProgress(0, total, false)
        var done = 0
        var before = Long.MAX_VALUE
        while (true) {
            val batch = source.readNewestFirst(MsgKind.SMS, before, BATCH)
            if (batch.isEmpty()) break
            indexer.index(batch)
            done += batch.size
            before = batch.minOf { it.systemId }
            _progress.value = ImportProgress(done, maxOf(total, done), false)
        }
        _progress.value = ImportProgress(done, maxOf(total, done), true)
    }

    /** Adds new rows, drops rows gone from the provider, and refreshes the read flag of the latest ones. */
    suspend fun sync() = lock.withLock {
        var after = db.messages().maxSystemId(MsgKind.SMS) ?: 0L
        while (true) {
            val batch = source.readSince(MsgKind.SMS, after, BATCH)
            if (batch.isEmpty()) break
            indexer.index(batch)
            after = batch.maxOf { it.systemId }
        }

        val live = source.allIds(MsgKind.SMS).mapTo(HashSet()) { MessageIndexer.uidOf(MsgKind.SMS, it) }
        val gone = db.messages().allUids().filter { it.startsWith("sms:") && it !in live }
        gone.chunked(DELETE_CHUNK).forEach { db.messages().deleteByUids(it) }

        indexer.index(source.readNewestFirst(MsgKind.SMS, Long.MAX_VALUE, RECENT))
    }

    private companion object {
        const val BATCH = 500
        const val RECENT = 200
        const val DELETE_CHUNK = 500
    }
}
