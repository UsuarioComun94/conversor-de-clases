package com.conversor.clases

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import java.util.ArrayDeque

/** SAF intake for a durable queue. No network API, credentials, or raw filesystem paths. */
internal class QueueDocumentImporter(
    private val resolver: ContentResolver,
    private val queue: PersistentJobQueue
) {
    data class Rejection(val uri: String, val reason: String)
    data class Result(val added: List<PersistentJobQueue.Job>, val rejected: List<Rejection>, val duplicates: Int)

    companion object {
        private const val MAX_FILES = 1000
        private const val MAX_DOCUMENTS = 10000
        private val extensions = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus")
        fun filePicker() = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "audio/*"))
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        fun folderPicker() = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
    }

    fun importFiles(data: Intent, mode: PersistentJobQueue.Mode): Result {
        val selected = linkedSetOf<Uri>()
        data.data?.let(selected::add)
        data.clipData?.let { clip ->
            require(clip.itemCount <= MAX_FILES) { "Demasiados archivos seleccionados" }
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(selected::add)
        }
        require(selected.size <= MAX_FILES)
        val accepted = mutableListOf<PersistentJobQueue.Source>()
        val rejected = mutableListOf<Rejection>()
        for (uri in selected) {
            try {
                require(uri.scheme == ContentResolver.SCHEME_CONTENT) { "Documento no compatible" }
                persist(uri)
                val title = name(uri)
                require(supported(resolver.getType(uri), title)) { "Formato no compatible" }
                accepted += PersistentJobQueue.Source(uri.toString(), title, mode)
            } catch (e: Exception) {
                rejected += Rejection(uri.toString(), e.message ?: "No se pudo importar")
            }
        }
        val added = queue.enqueue(accepted)
        return Result(added, rejected, accepted.size - added.size)
    }

    fun importFolder(tree: Uri, mode: PersistentJobQueue.Mode, cancelled: () -> Boolean = { false }): Result {
        require(tree.scheme == ContentResolver.SCHEME_CONTENT && DocumentsContract.isTreeUri(tree))
        persist(tree)
        val accepted = mutableListOf<PersistentJobQueue.Source>()
        val rejected = mutableListOf<Rejection>()
        val pending = ArrayDeque<String>()
        val visited = mutableSetOf<String>()
        val seenFiles = mutableSetOf<String>()
        val root = DocumentsContract.getTreeDocumentId(tree)
        pending.add(root)
        var documents = 0
        val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        while (pending.isNotEmpty()) {
            check(!cancelled()) { "Importación cancelada" }
            val parent = pending.removeFirst()
            if (!visited.add(parent)) continue
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            try {
                resolver.query(children, projection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        check(!cancelled()) { "Importación cancelada" }
                        check(++documents <= MAX_DOCUMENTS) { "Carpeta demasiado grande" }
                        val id = cursor.getString(0) ?: continue
                        val title = cursor.getString(1)?.take(512)?.ifBlank { "Archivo" } ?: "Archivo"
                        val mime = cursor.getString(2)
                        if (mime == Document.MIME_TYPE_DIR) {
                            if (id !in visited) pending.add(id)
                        } else if (supported(mime, title) && seenFiles.add(id)) {
                            check(accepted.size < MAX_FILES) { "Demasiados archivos compatibles" }
                            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                            accepted += PersistentJobQueue.Source(uri.toString(), title, mode)
                        }
                    }
                } ?: error("No se pudo leer la carpeta")
            } catch (e: SecurityException) {
                rejected += Rejection(children.toString(), "Permiso de carpeta denegado")
            }
        }
        check(!cancelled()) { "Importación cancelada" }
        val added = queue.enqueue(accepted)
        return Result(added, rejected, accepted.size - added.size)
    }

    private fun persist(uri: Uri) {
        if (resolver.persistedUriPermissions.none { it.uri == uri && it.isReadPermission }) {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        check(resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }) {
            "No se pudo conservar el permiso de lectura"
        }
    }

    private fun name(uri: Uri): String =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.take(512)?.ifBlank { "Archivo" } else null
        } ?: "Archivo"

    private fun supported(mime: String?, name: String): Boolean =
        mime?.startsWith("video/") == true || mime?.startsWith("audio/") == true ||
            ((mime == null || mime == "application/octet-stream") && name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in extensions)
}
