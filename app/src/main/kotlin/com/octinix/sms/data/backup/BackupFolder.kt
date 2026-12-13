package com.octinix.sms.data.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException
import java.io.OutputStream

/** A folder the automatic backup writes into. */
interface BackupFolder {
    class Entry(val id: String, val name: String, val modified: Long)

    class NewFile(val id: String, val out: OutputStream)

    /** False when the permission to use the folder has been lost. */
    fun hasAccess(): Boolean

    fun list(): List<Entry>

    fun create(name: String): NewFile

    fun delete(id: String)
}

/**
 * Opens [uri] for writing, truncating; some providers (Drive among them) refuse the "wt" mode, so retry with "w".
 * ContentResolver turns a provider's FileNotFoundException into a null stream, so null retries too.
 */
fun openForWrite(resolver: ContentResolver, uri: Uri): java.io.OutputStream? {
    val truncating = try {
        resolver.openOutputStream(uri, "wt")
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: java.io.FileNotFoundException) {
        null
    } catch (e: UnsupportedOperationException) {
        null
    }
    return truncating ?: resolver.openOutputStream(uri, "w")
}

/** A folder picked with the system folder picker, reached through its persisted tree URI. */
class TreeBackupFolder(private val resolver: ContentResolver, private val tree: Uri) : BackupFolder {
    private val rootId = DocumentsContract.getTreeDocumentId(tree)

    override fun hasAccess(): Boolean =
        resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && it.isWritePermission }

    override fun list(): List<BackupFolder.Entry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val out = ArrayList<BackupFolder.Entry>()
        resolver.query(children, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                out += BackupFolder.Entry(c.getString(0), c.getString(1).orEmpty(), if (c.isNull(2)) 0L else c.getLong(2))
            }
        }
        return out
    }

    override fun create(name: String): BackupFolder.NewFile {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
        val doc = DocumentsContract.createDocument(resolver, parent, "application/zip", name)
            ?: throw IOException("Could not create $name")
        val out = openForWrite(resolver, doc) ?: throw IOException("Could not open $name")
        return BackupFolder.NewFile(DocumentsContract.getDocumentId(doc), out)
    }

    override fun delete(id: String) {
        DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id))
    }
}
